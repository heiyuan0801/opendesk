package billing

import (
	"context"
	"errors"
	"net/http"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/stripe/stripe-go/v87"

	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
)

const refundRequestMetadata = "opendesk_refund_request"
const refundRetryWindow = 20 * time.Hour

var (
	errRefundUnavailable = httpx.E(http.StatusConflict, "refund_unavailable", "This payment cannot be refunded here.")
	errRefundInProgress  = httpx.E(http.StatusConflict, "refund_in_progress", "A refund for this order is already in progress.")
	errRefundAmount      = httpx.E(http.StatusConflict, "refund_amount_invalid", "The refund amount exceeds the remaining payment.")
	errRefundRequest     = httpx.E(http.StatusConflict, "refund_request_conflict", "This refund request has already been used for another payment or amount.")
	errRefundFailed      = httpx.E(http.StatusBadGateway, "stripe_refund_failed", "Stripe rejected the refund. Check the payment in Stripe before trying again.")
	errRefundUnconfirmed = httpx.E(http.StatusBadGateway, "stripe_refund_unconfirmed", "Stripe has not confirmed the refund. Retry the same request or check its status in Stripe.")
)

type refundOperation struct {
	OrderID, ChargeID, Status string
	Amount, PriorRefunded     int64
	CreatedAt                 time.Time
}

func loadRefundOperation(ctx context.Context, q db.Querier, id uuid.UUID) (refundOperation, error) {
	var op refundOperation
	err := q.QueryRow(ctx, `SELECT order_id, charge_id, status, amount_minor, prior_refunded_minor, created_at
		FROM billing_stripe_refunds WHERE request_id = $1`, id).
		Scan(&op.OrderID, &op.ChargeID, &op.Status, &op.Amount, &op.PriorRefunded, &op.CreatedAt)
	return op, err
}

// RefundPaymentOrder reserves and audits an exact amount before contacting Stripe. A
// repeated request uses the same charge, amount and idempotency key.
func RefundPaymentOrder(ctx context.Context, d *deps.Deps, id string, requestID uuid.UUID, amount *int64,
	audit func(pgx.Tx, PaymentOrder, int64) error) (PaymentOrder, error) {
	s := newSvc(d)
	if !s.enabled() {
		return PaymentOrder{}, errDisabled()
	}
	order, err := paymentOrder(ctx, d, id)
	if err != nil {
		return order, err
	}
	op, err := loadRefundOperation(ctx, d.DB.Pool, requestID)
	if db.IsNotFound(err) {
		if !order.Refundable {
			if order.Status == "refund_pending" {
				return order, errRefundInProgress
			}
			return order, errRefundUnavailable
		}
		charge, chargeErr := s.refundableCharge(ctx, order)
		if chargeErr != nil {
			return order, chargeErr
		}
		err = d.DB.Tx(ctx, func(tx pgx.Tx) error {
			var refunded int64
			if err := tx.QueryRow(ctx, `SELECT refunded_minor FROM billing_stripe_orders WHERE id = $1 FOR UPDATE`, id).Scan(&refunded); err != nil {
				return err
			}
			prior, err := loadRefundOperation(ctx, tx, requestID)
			if err == nil {
				op = prior
				return nil
			}
			if !db.IsNotFound(err) {
				return err
			}
			refunded = max(refunded, charge.AmountRefunded)
			remaining := order.AmountMinor - refunded
			requested := remaining
			if amount != nil {
				requested = *amount
			}
			if requested <= 0 || requested > remaining {
				return errRefundAmount
			}
			op = refundOperation{OrderID: id, ChargeID: charge.ID, Amount: requested, PriorRefunded: refunded, Status: "requested"}
			insert := tx.QueryRow(ctx, `INSERT INTO billing_stripe_refunds
				(request_id, order_id, charge_id, status, amount_minor, prior_refunded_minor)
				VALUES ($1,$2,$3,'requested',$4,$5) ON CONFLICT DO NOTHING RETURNING created_at`,
				requestID, id, charge.ID, requested, refunded)
			if err := insert.Scan(&op.CreatedAt); err != nil {
				if !db.IsNotFound(err) {
					return err
				}
				prior, err := loadRefundOperation(ctx, tx, requestID)
				if db.IsNotFound(err) {
					return errRefundInProgress
				}
				op = prior
				return err
			}
			return audit(tx, order, requested)
		})
	}
	if err != nil {
		return order, err
	}
	if op.OrderID != id || (amount != nil && op.Amount != *amount) {
		return order, errRefundRequest
	}
	switch op.Status {
	case "succeeded", "pending":
		return paymentOrder(ctx, d, id)
	case "failed":
		return order, errRefundFailed
	}
	// The provider may prune an idempotency key after 24 hours. Only a Stripe event
	// can settle a still-unconfirmed request once the safe retry window closes.
	if time.Since(op.CreatedAt) >= refundRetryWindow {
		return order, errRefundUnconfirmed
	}
	params := &stripe.RefundCreateParams{Charge: stripe.String(op.ChargeID), Amount: stripe.Int64(op.Amount),
		Metadata: map[string]string{refundRequestMetadata: requestID.String()}}
	params.SetIdempotencyKey("od-refund-" + requestID.String())
	refund, err := s.sc.V1Refunds.Create(ctx, params)
	if err != nil {
		var se *stripe.Error
		if errors.As(err, &se) && se.Type == stripe.ErrorTypeInvalidRequest && se.HTTPStatusCode == http.StatusBadRequest {
			if _, err := d.DB.Pool.Exec(ctx, `UPDATE billing_stripe_refunds SET status = 'failed' WHERE request_id = $1 AND status = 'requested'`, requestID); err != nil {
				return order, err
			}
			return order, errRefundFailed
		}
		return order, errRefundUnconfirmed
	}
	if err := d.DB.Tx(ctx, func(tx pgx.Tx) error { return applyRefundObservation(ctx, tx, requestID, refund) }); err != nil {
		return order, err
	}
	if refund.Status == stripe.RefundStatusFailed || refund.Status == stripe.RefundStatusCanceled {
		return order, errRefundFailed
	}
	return paymentOrder(ctx, d, id)
}

func (s *svc) refundableCharge(ctx context.Context, order PaymentOrder) (*stripe.Charge, error) {
	var customerID string
	if err := s.d.DB.Pool.QueryRow(ctx, `SELECT customer_id FROM billing_stripe_orders WHERE id = $1`, order.ID).Scan(&customerID); err != nil {
		return nil, err
	}
	params := &stripe.InvoicePaymentListParams{Invoice: stripe.String(order.ID), Status: stripe.String("paid")}
	params.Limit, params.Single = stripe.Int64(2), true
	var charge, intent string
	for payment, err := range s.sc.V1InvoicePayments.List(ctx, params).All(ctx) {
		if err != nil {
			return nil, s.wrapStripe(err)
		}
		if charge != "" || intent != "" || payment.Payment == nil || payment.AmountPaid != order.AmountMinor ||
			!strings.EqualFold(string(payment.Currency), order.Currency) || payment.Invoice == nil || payment.Invoice.ID != order.ID {
			return nil, errRefundUnavailable
		}
		switch {
		case payment.Payment.Charge != nil:
			charge = payment.Payment.Charge.ID
		case payment.Payment.PaymentIntent != nil:
			intent = payment.Payment.PaymentIntent.ID
		default:
			return nil, errRefundUnavailable
		}
	}
	if intent != "" {
		pi, err := s.sc.V1PaymentIntents.Retrieve(ctx, intent, nil)
		if err != nil {
			return nil, s.wrapStripe(err)
		}
		if pi.LatestCharge != nil {
			charge = pi.LatestCharge.ID
		}
	}
	if charge == "" {
		return nil, errRefundUnavailable
	}
	c, err := s.sc.V1Charges.Retrieve(ctx, charge, nil)
	if err != nil {
		return nil, s.wrapStripe(err)
	}
	if c.ID != charge || !c.Paid || !c.Captured || c.AmountCaptured != order.AmountMinor || !strings.EqualFold(string(c.Currency), order.Currency) {
		return nil, errRefundUnavailable
	}
	if customerID != "" && (c.Customer == nil || c.Customer.ID != customerID) {
		return nil, errRefundUnavailable
	}
	return c, nil
}

func (s *svc) reconcileRefunds(ctx context.Context) error {
	type unsettled struct {
		RequestID uuid.UUID `db:"request_id"`
		StripeID  string    `db:"stripe_id"`
		ChargeID  string    `db:"charge_id"`
		CreatedAt time.Time `db:"created_at"`
	}
	rows, err := s.d.DB.Pool.Query(ctx, `SELECT request_id, COALESCE(stripe_id, '') AS stripe_id, charge_id, created_at
		FROM billing_stripe_refunds WHERE status IN ('requested','pending')
		ORDER BY checked_at NULLS FIRST, created_at LIMIT 20`)
	if err != nil {
		return err
	}
	list, err := pgx.CollectRows(rows, pgx.RowToStructByName[unsettled])
	if err != nil {
		return err
	}
	checksCtx, stopChecks := context.WithTimeout(ctx, 15*time.Second)
	defer stopChecks()
	for _, op := range list {
		if checksCtx.Err() != nil {
			break
		}
		lookupCtx, cancel := context.WithTimeout(checksCtx, 5*time.Second)
		refund, err := s.lookupRefund(lookupCtx, op.RequestID, op.StripeID, op.ChargeID, op.CreatedAt)
		cancel()
		if err != nil {
			s.d.Log.Warn("stripe refund lookup failed", "request_id", op.RequestID)
		}
		if err := s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
			if refund != nil {
				if err := applyRefundObservation(ctx, tx, op.RequestID, refund); err != nil {
					return err
				}
			}
			if refund == nil && err == nil && op.StripeID == "" && time.Since(op.CreatedAt) >= refundRetryWindow {
				_, err := tx.Exec(ctx, `UPDATE billing_stripe_refunds SET status = 'failed', checked_at = now()
					WHERE request_id = $1 AND status = 'requested' AND stripe_id IS NULL`, op.RequestID)
				return err
			}
			_, err := tx.Exec(ctx, `UPDATE billing_stripe_refunds SET checked_at = now() WHERE request_id = $1`, op.RequestID)
			return err
		}); err != nil {
			return err
		}
	}
	return nil
}

func (s *svc) lookupRefund(ctx context.Context, requestID uuid.UUID, stripeID, chargeID string, created time.Time) (*stripe.Refund, error) {
	if stripeID != "" {
		return s.sc.V1Refunds.Retrieve(ctx, stripeID, nil)
	}
	params := &stripe.RefundListParams{Charge: stripe.String(chargeID),
		CreatedRange: &stripe.RangeQueryParams{GreaterThanOrEqual: created.Add(-time.Minute).Unix()}}
	for refund, err := range s.sc.V1Refunds.List(ctx, params).All(ctx) {
		if err != nil {
			return nil, err
		}
		if refund.Metadata[refundRequestMetadata] == requestID.String() {
			return refund, nil
		}
	}
	return nil, nil
}

func applyRefundObservation(ctx context.Context, tx pgx.Tx, requestID uuid.UUID, refund *stripe.Refund) error {
	if refund.ID == "" || refund.Charge == nil {
		return nil
	}
	status := "pending"
	switch refund.Status {
	case stripe.RefundStatusSucceeded:
		status = "succeeded"
	case stripe.RefundStatusFailed, stripe.RefundStatusCanceled:
		status = "failed"
	}
	var orderID string
	err := tx.QueryRow(ctx, `SELECT o.id FROM billing_stripe_orders o JOIN billing_stripe_refunds r ON r.order_id = o.id
		WHERE r.request_id = $1 FOR UPDATE OF o`, requestID).Scan(&orderID)
	if db.IsNotFound(err) {
		return nil
	}
	if err != nil {
		return err
	}
	var op refundOperation
	err = tx.QueryRow(ctx, `UPDATE billing_stripe_refunds SET stripe_id = $2, status = $3
		WHERE request_id = $1 AND charge_id = $4 AND amount_minor = $5 AND (stripe_id IS NULL OR stripe_id = $2)
		AND status IN ('requested','pending') RETURNING order_id, amount_minor, prior_refunded_minor`,
		requestID, refund.ID, status, refund.Charge.ID, refund.Amount).Scan(&op.OrderID, &op.Amount, &op.PriorRefunded)
	if db.IsNotFound(err) {
		return nil
	}
	if err != nil || status != "succeeded" {
		return err
	}
	_, err = tx.Exec(ctx, `UPDATE billing_stripe_orders SET refunded_minor = GREATEST(refunded_minor, $2) WHERE id = $1`,
		op.OrderID, op.PriorRefunded+op.Amount)
	return err
}
