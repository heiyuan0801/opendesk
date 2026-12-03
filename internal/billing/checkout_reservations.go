package billing

import (
	"context"
	"fmt"
	"net/http"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/stripe/stripe-go/v87"

	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/plan"
)

const maxStripeTrialDays = 730

// Checkout creation in each payment system is serialized by the workspace row.
func lockBillingWorkspace(ctx context.Context, tx pgx.Tx, wid uuid.UUID) error {
	var id uuid.UUID
	return tx.QueryRow(ctx, `SELECT id FROM workspaces WHERE id = $1 FOR UPDATE`, wid).Scan(&id)
}

func rejectPrepaidStripeCheckout(ctx context.Context, q db.Querier, wid uuid.UUID) error {
	var prepaid bool
	err := q.QueryRow(ctx, `SELECT EXISTS(
			SELECT 1 FROM domestic_billing_terms WHERE workspace_id = $1 AND expires_at > now()
			UNION ALL
			SELECT 1 FROM domestic_billing_orders WHERE workspace_id = $1 AND paid_at IS NULL AND closed_at IS NULL
				AND (expires_at > now() OR checkout_url IS NOT NULL)
		)`, wid).Scan(&prepaid)
	if err != nil {
		return err
	}
	if prepaid {
		return httpx.E(http.StatusConflict, "domestic_billing_active", "Finish or wait for the prepaid payment or term to expire before starting a card subscription.")
	}
	return nil
}

func rejectDomesticCheckout(ctx context.Context, tx pgx.Tx, wid uuid.UUID, planName string) error {
	var status string
	var stripePending, domesticPending, differentTerm bool
	err := tx.QueryRow(ctx, `SELECT
		COALESCE((SELECT status FROM subscriptions WHERE workspace_id = $1 AND stripe_subscription_id IS NOT NULL), ''),
		EXISTS (SELECT 1 FROM billing_checkout_reservations WHERE workspace_id = $1 AND (expires_at > now() OR checkout_url IS NOT NULL)),
		EXISTS (SELECT 1 FROM domestic_billing_orders WHERE workspace_id = $1 AND paid_at IS NULL AND closed_at IS NULL
			AND (expires_at > now() OR checkout_url IS NOT NULL)),
		EXISTS (SELECT 1 FROM domestic_billing_terms WHERE workspace_id = $1 AND plan <> $2 AND expires_at > now())`,
		wid, planName).Scan(&status, &stripePending, &domesticPending, &differentTerm)
	if err != nil {
		return err
	}
	if plan.Paid(status) || status == "incomplete" || status == "paused" || status == "unpaid" {
		return httpx.E(http.StatusConflict, "stripe_subscription_active", "End the card subscription before switching to prepaid billing.")
	}
	if stripePending || domesticPending {
		return httpx.E(http.StatusConflict, "billing_checkout_pending", "Finish the pending payment or wait for it to expire before starting another.")
	}
	if differentTerm {
		return httpx.E(http.StatusConflict, "prepaid_plan_active", "Wait for the current prepaid plan to end before switching plans.")
	}
	return nil
}

type stripeCheckoutReservation struct {
	ExpiresAt time.Time
	URL       string
	PriceID   string
	TrialDays int
	KeyID     *uuid.UUID
}

func (s *svc) reserveStripeCheckout(ctx context.Context, wid uuid.UUID, planName, interval, priceID string, wantsTrial bool) (stripeCheckoutReservation, error) {
	reservation := stripeCheckoutReservation{PriceID: priceID}
	if s.domestic != nil {
		if err := s.domestic.reconcileExpiredOrders(ctx, wid); err != nil {
			return reservation, err
		}
	}
	if err := s.reconcileStripeReservation(ctx, wid); err != nil {
		return reservation, err
	}
	err := s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
		if err := lockBillingWorkspace(ctx, tx, wid); err != nil {
			return err
		}
		if err := rejectPrepaidStripeCheckout(ctx, tx, wid); err != nil {
			return err
		}
		var pendingPlan, pendingInterval, pendingPrice string
		err := tx.QueryRow(ctx, `SELECT plan, interval, expires_at, COALESCE(checkout_url, ''), COALESCE(stripe_price_id, ''), trial_days, checkout_key
			FROM billing_checkout_reservations WHERE workspace_id = $1 AND (expires_at > now() OR checkout_url IS NOT NULL)`, wid).
			Scan(&pendingPlan, &pendingInterval, &reservation.ExpiresAt, &reservation.URL, &pendingPrice, &reservation.TrialDays, &reservation.KeyID)
		if err == nil {
			if pendingPlan != planName || pendingInterval != interval || wantsTrial != (reservation.TrialDays > 0) || !reservation.ExpiresAt.After(time.Now()) {
				return httpx.E(http.StatusConflict, "billing_checkout_pending", "Finish the pending payment or wait for it to expire before starting another.")
			}
			if pendingPrice != "" {
				reservation.PriceID = pendingPrice
			}
			return nil
		}
		if !db.IsNotFound(err) {
			return err
		}
		if !wantsTrial && s.d.Cfg.StripeTrialDays == 0 && !s.d.Cfg.DomesticPaymentsEnabled() {
			return nil
		}
		// A checkout can complete between the initial API status check and the reservation.
		if err := protectCheckoutCutover(ctx, tx, s.d, "stripe"); err != nil {
			return err
		}
		var status string
		var firstSubscription bool
		if err := tx.QueryRow(ctx, `SELECT status, stripe_subscription_id IS NULL AND stripe_trial_used_at IS NULL
			FROM subscriptions WHERE workspace_id = $1 FOR UPDATE`, wid).Scan(&status, &firstSubscription); err != nil {
			return err
		}
		if plan.Paid(status) || status == "incomplete" || status == "paused" || status == "unpaid" {
			return httpx.E(http.StatusConflict, "already_subscribed", "This workspace already has a card subscription.")
		}
		if wantsTrial {
			if s.d.Cfg.StripeTrialDays == 0 || !firstSubscription {
				return httpx.E(http.StatusConflict, "stripe_trial_unavailable", "This workspace is not eligible for a free trial.")
			}
			reservation.TrialDays = s.d.Cfg.StripeTrialDays
		}
		// Stripe requires the expiry to be at least 30 minutes after the session is created.
		reservation.ExpiresAt = time.Now().UTC().Truncate(time.Second).Add(31 * time.Minute)
		key := uuid.New()
		reservation.KeyID = &key
		_, err = tx.Exec(ctx, `INSERT INTO billing_checkout_reservations(workspace_id, plan, interval, expires_at, stripe_price_id, trial_days, checkout_key)
			VALUES ($1, $2, $3, $4, $5, $6, $7)
			ON CONFLICT (workspace_id) DO UPDATE
			SET plan = $2, interval = $3, expires_at = $4, stripe_price_id = $5, trial_days = $6, checkout_key = $7, checkout_url = NULL, session_id = NULL`,
			wid, planName, interval, reservation.ExpiresAt, reservation.PriceID, reservation.TrialDays, reservation.KeyID)
		return err
	})
	return reservation, err
}

// A confirmed session is closed by Stripe, or its subscription is already
// recorded and ended. An open or unsettled session still reserves the workspace.
func (s *svc) reconcileStripeReservation(ctx context.Context, wid uuid.UUID) error {
	var sessionID string
	err := s.d.DB.Pool.QueryRow(ctx, `SELECT COALESCE(session_id, '')
		FROM billing_checkout_reservations
		WHERE workspace_id = $1 AND expires_at <= now() AND checkout_url IS NOT NULL`, wid).Scan(&sessionID)
	if db.IsNotFound(err) {
		return nil
	}
	if err != nil {
		return err
	}
	if !s.enabled() || sessionID == "" {
		return domesticCheckoutError()
	}
	session, err := s.sc.V1CheckoutSessions.Retrieve(ctx, sessionID, nil)
	if err != nil || session == nil || session.ID != sessionID {
		return domesticCheckoutError()
	}
	closed := session.Status == stripe.CheckoutSessionStatusExpired && session.PaymentStatus == stripe.CheckoutSessionPaymentStatusUnpaid
	if session.Status == stripe.CheckoutSessionStatusComplete && session.Subscription != nil && session.Subscription.ID != "" {
		err = s.d.DB.Pool.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM subscriptions
			WHERE workspace_id = $1 AND stripe_subscription_id = $2 AND status IN ('canceled', 'incomplete_expired'))`,
			wid, session.Subscription.ID).Scan(&closed)
		if err != nil {
			return err
		}
	}
	if !closed {
		return httpx.E(http.StatusConflict, "billing_checkout_pending", "We are still confirming the previous Stripe checkout.")
	}
	_, err = s.d.DB.Pool.Exec(ctx, `DELETE FROM billing_checkout_reservations
		WHERE workspace_id = $1 AND session_id = $2 AND expires_at <= now()`, wid, sessionID)
	return err
}

func (s *svc) stripeCheckoutResult(ctx context.Context, wid uuid.UUID, reservation stripeCheckoutReservation, session *stripe.CheckoutSession) error {
	if reservation.ExpiresAt.IsZero() {
		return nil
	}
	tag, err := s.d.DB.Pool.Exec(ctx, `UPDATE billing_checkout_reservations SET checkout_url = $3, session_id = $4
		WHERE workspace_id = $1 AND expires_at = $2 AND checkout_key IS NOT DISTINCT FROM $5`,
		wid, reservation.ExpiresAt, session.URL, session.ID, reservation.KeyID)
	if err == nil && tag.RowsAffected() == 0 {
		err = httpx.E(http.StatusConflict, "billing_checkout_pending", "This checkout expired. Try again.")
	}
	return err
}

func (r stripeCheckoutReservation) idempotencyKey(wid uuid.UUID) string {
	if r.KeyID != nil {
		return "od-checkout-" + wid.String() + "-" + r.KeyID.String()
	}
	// Pending reservations created before checkout keys keep their original identity.
	return fmt.Sprintf("od-checkout-%s-%d", wid, r.ExpiresAt.Unix())
}
