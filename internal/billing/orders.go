package billing

import (
	"context"
	"net/http"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/stripe/stripe-go/v87"

	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/plan"
)

type OrderWorkspace struct {
	ID   uuid.UUID `json:"id"`
	Name string    `json:"name"`
}

type PaymentOrder struct {
	ID                string         `json:"id"`
	Workspace         OrderWorkspace `json:"workspace"`
	Provider          string         `json:"provider" enum:"stripe,wechat_pay,alipay,epay"`
	Kind              string         `json:"kind" enum:"subscription,top_up,auto_recharge,prepaid"`
	Status            string         `json:"status" enum:"pending,paid,failed,expired,partially_refunded,refunded,refund_pending"`
	Currency          string         `json:"currency"`
	AmountMinor       int64          `json:"amount_minor"`
	RefundedMinor     int64          `json:"refunded_minor"`
	CreatedAt         time.Time      `json:"created_at"`
	PaidAt            *time.Time     `json:"paid_at"`
	ProviderReference string         `json:"provider_reference,omitempty"`
	PayType           string         `json:"pay_type,omitempty" enum:"alipay,wxpay"`
	AIUSD             float64        `json:"ai_usd,omitempty"`
	Refundable        bool           `json:"refundable"`
}

const paymentOrders = `WITH stripe_amounts AS (
	SELECT s.*, GREATEST(s.refunded_minor, COALESCE((SELECT max(t.refunded_minor) FROM billing_stripe_refund_totals t
		WHERE t.reference IN (s.id, s.payment_intent_id) AND t.amount_minor = s.amount_minor AND t.currency = s.currency), 0)) AS confirmed_refunded
	FROM billing_stripe_orders s
), orders AS (
	SELECT s.id, s.workspace_id, 'stripe' AS provider, s.kind, s.currency, s.amount_minor, s.confirmed_refunded AS refunded_minor,
		CASE WHEN s.confirmed_refunded = s.amount_minor THEN 'refunded'
			WHEN EXISTS(SELECT 1 FROM billing_stripe_refunds r WHERE r.order_id = s.id AND r.status IN ('pending','requested')) THEN 'refund_pending'
			WHEN s.confirmed_refunded > 0 THEN 'partially_refunded' ELSE s.status END AS status,
		s.created_at, s.paid_at, COALESCE(NULLIF(s.payment_intent_id, ''), s.id) AS provider_reference,
		''::text AS pay_type, 0::bigint AS ai_micro_usd
	FROM stripe_amounts s
	UNION ALL
	SELECT id, workspace_id, provider, kind, 'CNY', amount_fen, 0::bigint,
		CASE WHEN paid_at IS NOT NULL THEN 'paid'
			WHEN closed_at IS NOT NULL OR (expires_at <= now() AND (provider <> 'epay' OR checkout_url IS NULL)) THEN 'expired'
			ELSE 'pending' END,
		created_at, paid_at, COALESCE(transaction_id, ''), pay_type, ai_micro_usd
	FROM domestic_billing_orders
)
SELECT o.id, o.workspace_id, COALESCE(w.name, ''), o.provider, o.kind, o.status, o.currency,
	o.amount_minor, o.refunded_minor, o.created_at, o.paid_at, o.provider_reference, o.pay_type, o.ai_micro_usd
FROM orders o LEFT JOIN workspaces w ON w.id = o.workspace_id`

type orderPosition struct {
	At time.Time `json:"at"`
	ID string    `json:"id"`
}

func scanOrder(r pgx.Row, stripeEnabled bool) (PaymentOrder, error) {
	var o PaymentOrder
	var usage plan.Micro
	err := r.Scan(&o.ID, &o.Workspace.ID, &o.Workspace.Name, &o.Provider, &o.Kind, &o.Status,
		&o.Currency, &o.AmountMinor, &o.RefundedMinor, &o.CreatedAt, &o.PaidAt, &o.ProviderReference, &o.PayType, &usage)
	o.AIUSD = usage.USD()
	o.Refundable = stripeEnabled && o.Provider == "stripe" && o.Kind == "subscription" &&
		(o.Status == "paid" || o.Status == "partially_refunded")
	return o, err
}

func ListPaymentOrders(ctx context.Context, d *deps.Deps, cursor, provider, status string, limit int) (httpx.Page[PaymentOrder], error) {
	var pos orderPosition
	if err := httpx.DecodeCursor(cursor, &pos); err != nil {
		return httpx.Page[PaymentOrder]{}, err
	}
	if pos.At.IsZero() {
		pos.At = time.Now().Add(time.Hour)
	}
	rows, err := d.DB.Pool.Query(ctx, paymentOrders+`
		WHERE (o.created_at, o.id) < ($1, $2) AND ($3 = '' OR o.provider = $3) AND ($4 = '' OR o.status = $4)
		ORDER BY o.created_at DESC, o.id DESC LIMIT $5`, pos.At, pos.ID, provider, status, limit+1)
	if err != nil {
		return httpx.Page[PaymentOrder]{}, err
	}
	list, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (PaymentOrder, error) {
		return scanOrder(row, d.Cfg.StripeSecretKey != "")
	})
	if err != nil {
		return httpx.Page[PaymentOrder]{}, err
	}
	return httpx.NewPage(list, limit, func(o PaymentOrder) any { return orderPosition{At: o.CreatedAt, ID: o.ID} }), nil
}

func paymentOrder(ctx context.Context, d *deps.Deps, id string) (PaymentOrder, error) {
	o, err := scanOrder(d.DB.Pool.QueryRow(ctx, paymentOrders+` WHERE o.id = $1`, id), d.Cfg.StripeSecretKey != "")
	if db.IsNotFound(err) {
		return o, httpx.E(http.StatusNotFound, "order_missing", "This payment order does not exist.")
	}
	return o, err
}

func recordStripePayment(ctx context.Context, tx pgx.Tx, wid uuid.UUID, ev *stripe.Event, in *eventInput) error {
	if cs := in.session; cs != nil && cs.Mode == stripe.CheckoutSessionModePayment && cs.Metadata["kind"] == topUpKind &&
		cs.PaymentStatus == stripe.CheckoutSessionPaymentStatusPaid {
		var intent string
		if cs.PaymentIntent != nil {
			intent = cs.PaymentIntent.ID
		}
		_, err := putStripeOrder(ctx, tx, wid, cs.ID, topUpKind, "paid", cs.AmountTotal, string(cs.Currency), in.customerID, intent, cs.Created, ev.Created)
		return err
	}
	inv := in.invoice
	if inv == nil || (in.sub == nil && in.charge == nil) {
		return nil
	}
	kind := "subscription"
	if in.charge != nil {
		kind = topUpKind
		if inv.Metadata["kind"] == rechargeKind {
			kind = rechargeKind
		}
	}
	paid, amount, at := "failed", inv.AmountDue, int64(0)
	if ev.Type == "invoice.paid" {
		paid, amount, at = "paid", inv.AmountPaid-inv.AmountPaidOffStripe, ev.Created
		if inv.StatusTransitions != nil && inv.StatusTransitions.PaidAt > 0 {
			at = inv.StatusTransitions.PaidAt
		}
	}
	_, err := putStripeOrder(ctx, tx, wid, inv.ID, kind, paid, amount, string(inv.Currency), in.customerID, "", inv.Created, at)
	return err
}

func putStripeOrder(ctx context.Context, tx pgx.Tx, wid uuid.UUID, id, kind, status string, amount int64, currency, customer, intent string, created, paid int64) (bool, error) {
	if id == "" || amount <= 0 || len(currency) != 3 {
		return false, nil
	}
	now := time.Now().UTC()
	if created > 0 {
		now = time.Unix(created, 0).UTC()
	}
	var paidAt *time.Time
	if status == "paid" {
		at := now
		if paid > 0 {
			at = time.Unix(paid, 0).UTC()
		}
		paidAt = &at
	}
	tag, err := tx.Exec(ctx, `INSERT INTO billing_stripe_orders
		(id, workspace_id, kind, status, amount_minor, currency, customer_id, payment_intent_id, created_at, paid_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10)
		ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status, amount_minor = EXCLUDED.amount_minor,
			currency = EXCLUDED.currency, customer_id = EXCLUDED.customer_id, payment_intent_id = EXCLUDED.payment_intent_id,
			paid_at = EXCLUDED.paid_at
		WHERE billing_stripe_orders.status <> 'paid' AND billing_stripe_orders.workspace_id = EXCLUDED.workspace_id`,
		id, wid, kind, status, amount, strings.ToUpper(currency), customer, intent, now, paidAt)
	return tag.RowsAffected() != 0, err
}

func recordRefundedCharge(ctx context.Context, tx pgx.Tx, charge *stripe.Charge, invoices []string) error {
	if charge == nil || charge.AmountRefunded <= 0 || charge.PaymentIntent == nil {
		return nil
	}
	currency := strings.ToUpper(string(charge.Currency))
	_, err := tx.Exec(ctx, `UPDATE billing_stripe_orders
		SET refunded_minor = GREATEST(refunded_minor, LEAST(amount_minor, $1))
		WHERE status = 'paid' AND amount_minor = $2 AND currency = $3 AND
			(payment_intent_id = $4 OR id = ANY($5))`, charge.AmountRefunded, charge.Amount, currency,
		charge.PaymentIntent.ID, invoices)
	if err != nil || charge.Customer == nil || charge.Customer.ID == "" || charge.Amount <= 0 || len(currency) != 3 {
		return err
	}
	// The charge event can arrive before the invoice or checkout event. Keep the
	// observed total for linked customers so the order can pick it up later.
	refs := append([]string{charge.PaymentIntent.ID}, invoices...)
	_, err = tx.Exec(ctx, `INSERT INTO billing_stripe_refund_totals (reference, amount_minor, currency, refunded_minor)
		SELECT DISTINCT ref, $2::bigint, $3::text, LEAST($2::bigint, $4::bigint) FROM unnest($1::text[]) AS refs(ref)
		WHERE EXISTS (SELECT 1 FROM subscriptions WHERE stripe_customer_id = $5)
		ON CONFLICT (reference, amount_minor, currency) DO UPDATE
		SET refunded_minor = GREATEST(billing_stripe_refund_totals.refunded_minor, EXCLUDED.refunded_minor)`,
		refs, charge.Amount, currency, charge.AmountRefunded, charge.Customer.ID)
	return err
}
