// Package growth attributes new workspaces to a campaign and records referral commissions.
package growth

import (
	"context"
	"strings"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/db"
)

// URL is the public sign-up entry for a campaign link.
func URL(appURL string, linkID uuid.UUID) string {
	return strings.TrimRight(appURL, "/") + "/register?ref=" + linkID.String()
}

// RecordSignup saves a valid, active campaign at sign-up. Invalid or expired links still
// allow registration. The campaign terms are snapshotted for the new customer.
func RecordSignup(ctx context.Context, tx pgx.Tx, userID uuid.UUID, code string) error {
	linkID, err := uuid.Parse(code)
	if err != nil {
		return nil
	}
	_, err = tx.Exec(ctx, `INSERT INTO growth_signup_referrals (user_id, link_id, reward_bps, stripe_promotion_code)
		SELECT $1, l.id, CASE WHEN l.referrer_workspace_id IS NULL THEN 0 ELSE c.reward_bps END, c.stripe_promotion_code
		FROM growth_referral_links l
		JOIN growth_campaigns c ON c.id = l.campaign_id
		LEFT JOIN workspaces w ON w.id = l.referrer_workspace_id AND w.suspended_at IS NULL
		WHERE l.id = $2 AND c.enabled AND c.starts_at <= now() AND (c.ends_at IS NULL OR c.ends_at > now())
		AND (l.referrer_workspace_id IS NULL OR w.id IS NOT NULL)
		ON CONFLICT DO NOTHING`, userID, linkID)
	return err
}

// AssignWorkspace consumes the sign-up attribution in the first workspace creation transaction.
func AssignWorkspace(ctx context.Context, tx pgx.Tx, userID, workspaceID uuid.UUID) error {
	_, err := tx.Exec(ctx, `WITH claimed AS (
		DELETE FROM growth_signup_referrals WHERE user_id = $1
		RETURNING link_id, reward_bps, stripe_promotion_code
	)
	INSERT INTO growth_attributions (buyer_workspace_id, link_id, reward_bps, stripe_promotion_code)
	SELECT $2, claimed.link_id, claimed.reward_bps, claimed.stripe_promotion_code FROM claimed
	JOIN growth_referral_links l ON l.id = claimed.link_id
	WHERE l.referrer_workspace_id IS DISTINCT FROM $2
	AND NOT EXISTS (SELECT 1 FROM members WHERE user_id = $1 AND workspace_id = l.referrer_workspace_id AND role = 'owner')`, userID, workspaceID)
	return err
}

// StripePromotion returns the campaign's active code for the buyer's initial paid checkout.
func StripePromotion(ctx context.Context, q db.Querier, workspaceID uuid.UUID) (string, error) {
	var promo string
	err := q.QueryRow(ctx, `SELECT a.stripe_promotion_code FROM growth_attributions a
		JOIN growth_referral_links l ON l.id = a.link_id
		JOIN growth_campaigns c ON c.id = l.campaign_id AND c.enabled AND c.starts_at <= now()
			AND (c.ends_at IS NULL OR c.ends_at > now())
		WHERE a.buyer_workspace_id = $1 AND a.stripe_promotion_code <> ''
		AND a.stripe_promotion_used_at IS NULL
		AND NOT EXISTS (SELECT 1 FROM growth_rewards WHERE buyer_workspace_id = a.buyer_workspace_id)`, workspaceID).Scan(&promo)
	if db.IsNotFound(err) {
		return "", nil
	}
	return promo, err
}

// ConsumeStripePromotion keeps a completed discounted Checkout from being offered again,
// including a Checkout that needed no payment. Commission is still recorded by settlement.
func ConsumeStripePromotion(ctx context.Context, tx pgx.Tx, workspaceID uuid.UUID, promotion string) error {
	_, err := tx.Exec(ctx, `UPDATE growth_attributions SET stripe_promotion_used_at = now()
		WHERE buyer_workspace_id = $1 AND stripe_promotion_code = $2 AND stripe_promotion_used_at IS NULL`, workspaceID, promotion)
	return err
}

type Purchase struct {
	WorkspaceID uuid.UUID
	Provider    string
	PaymentID   string
	AmountMinor int64
	Currency    string
}

// RecordPurchase records the first qualified paid subscription in the same transaction as
// settlement. Provider and PaymentID identify an immutable verified payment, including retries.
func RecordPurchase(ctx context.Context, tx pgx.Tx, p Purchase) error {
	currency := strings.ToUpper(p.Currency)
	if p.WorkspaceID == uuid.Nil || p.Provider == "" || p.PaymentID == "" || p.AmountMinor <= 0 || len(currency) != 3 {
		return nil
	}
	if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock(hashtext($1), hashtext($2))`, "growth:"+p.Provider, p.PaymentID); err != nil {
		return err
	}
	_, err := tx.Exec(ctx, `INSERT INTO growth_rewards
		(buyer_workspace_id, campaign_id, referrer_workspace_id, provider, payment_id, payment_minor, reward_minor, currency, reversed_at)
		SELECT a.buyer_workspace_id, l.campaign_id, l.referrer_workspace_id, $2, $3, $4::bigint,
			($4::bigint / 10000) * a.reward_bps + (($4::bigint % 10000) * a.reward_bps) / 10000, $5, r.reversed_at
		FROM growth_attributions a JOIN growth_referral_links l ON l.id = a.link_id
		LEFT JOIN growth_payment_reversals r ON r.provider = $2 AND r.payment_id = $3
		WHERE a.buyer_workspace_id = $1 ON CONFLICT DO NOTHING`, p.WorkspaceID, p.Provider, p.PaymentID, p.AmountMinor, currency)
	return err
}

// ReversePurchase records a verified full refund, including one received before settlement.
func ReversePurchase(ctx context.Context, tx pgx.Tx, provider, paymentID string) error {
	if provider == "" || paymentID == "" {
		return nil
	}
	if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock(hashtext($1), hashtext($2))`, "growth:"+provider, paymentID); err != nil {
		return err
	}
	if _, err := tx.Exec(ctx, `INSERT INTO growth_payment_reversals (provider, payment_id) VALUES ($1, $2)
		ON CONFLICT DO NOTHING`, provider, paymentID); err != nil {
		return err
	}
	_, err := tx.Exec(ctx, `UPDATE growth_rewards SET reversed_at = now()
		WHERE provider = $1 AND payment_id = $2 AND reversed_at IS NULL`, provider, paymentID)
	return err
}
