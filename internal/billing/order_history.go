package billing

import (
	"context"
	"encoding/json"
	"net/http"
	"regexp"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/stripe/stripe-go/v87"
	"golang.org/x/sync/errgroup"

	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
)

const (
	historyInvoices     = "invoices"
	historyCheckout     = "checkout"
	historyInvoiceLimit = 20
	historySessionLimit = 50
)

var (
	historyStripeID = regexp.MustCompile(`^[A-Za-z0-9_]{1,120}$`)
	historyCurrency = regexp.MustCompile(`^[A-Za-z]{3}$`)
)

type StripeOrderHistoryPage struct {
	Imported   int     `json:"imported"`
	NextCursor *string `json:"next_cursor"`
}

type stripeOrderHistoryPosition struct {
	Workspace    uuid.UUID `json:"workspace"`
	Customer     string    `json:"customer"`
	Phase        string    `json:"phase"`
	After        string    `json:"after,omitempty"`
	Subscription string    `json:"-"`
}

type historicalStripeOrder struct {
	id, kind, currency, intent string
	amount, refunded           int64
	created, paid              int64
}

// ImportStripeOrderHistory records settled orders for the workspace's linked Stripe
// customer. Provider reads run before the write transaction. The order records and
// the operator audit row commit together.
func ImportStripeOrderHistory(ctx context.Context, d *deps.Deps, wid uuid.UUID, cursor string, audit func(pgx.Tx, int) error) (StripeOrderHistoryPage, error) {
	var out StripeOrderHistoryPage
	s := newSvc(d)
	if !s.enabled() {
		return out, errDisabled()
	}
	var customer, subscription string
	err := d.DB.Pool.QueryRow(ctx, `SELECT COALESCE(s.stripe_customer_id, ''), COALESCE(s.stripe_subscription_id, '')
		FROM workspaces w LEFT JOIN subscriptions s ON s.workspace_id = w.id WHERE w.id = $1`, wid).Scan(&customer, &subscription)
	if db.IsNotFound(err) {
		return out, httpx.E(http.StatusNotFound, "workspace_missing", "This workspace does not exist.")
	}
	if err != nil {
		return out, err
	}
	if customer == "" {
		return out, httpx.E(http.StatusConflict, "stripe_customer_missing", "This workspace has no linked Stripe customer.")
	}
	pos, err := decodeStripeOrderHistoryPosition(cursor, wid, customer)
	if err != nil {
		return out, err
	}
	pos.Subscription = subscription
	providerCtx, cancel := context.WithTimeout(ctx, 20*time.Second)
	defer cancel()
	orders, next, err := s.readStripeOrderHistory(providerCtx, pos)
	if err != nil {
		return out, err
	}
	err = d.DB.Tx(ctx, func(tx pgx.Tx) error {
		for _, o := range orders {
			changed, err := putStripeOrder(ctx, tx, wid, o.id, o.kind, "paid", o.amount, o.currency, customer, o.intent, o.created, o.paid)
			if err != nil {
				return err
			}
			if changed {
				out.Imported++
			}
			if o.refunded > 0 {
				_, err := tx.Exec(ctx, `UPDATE billing_stripe_orders SET refunded_minor = GREATEST(refunded_minor, $1)
					WHERE id = $2 AND workspace_id = $3 AND customer_id = $4 AND status = 'paid'
					AND amount_minor = $5 AND currency = $6`, o.refunded, o.id, wid, customer, o.amount, strings.ToUpper(o.currency))
				if err != nil {
					return err
				}
			}
		}
		// The webhook also writes the order before locking the subscription row.
		var current string
		err := tx.QueryRow(ctx, `SELECT COALESCE(stripe_customer_id, '') FROM subscriptions
			WHERE workspace_id = $1 FOR SHARE`, wid).Scan(&current)
		if err != nil && !db.IsNotFound(err) {
			return err
		}
		if current != customer {
			return httpx.E(http.StatusConflict, "stripe_customer_changed", "The workspace’s Stripe customer changed. Restart the import.")
		}
		return audit(tx, out.Imported)
	})
	if err != nil {
		return StripeOrderHistoryPage{}, err
	}
	out.NextCursor = next
	return out, nil
}

func decodeStripeOrderHistoryPosition(cursor string, wid uuid.UUID, customer string) (stripeOrderHistoryPosition, error) {
	pos := stripeOrderHistoryPosition{Workspace: wid, Customer: customer, Phase: historyInvoices}
	if cursor == "" {
		return pos, nil
	}
	if len(cursor) > 512 {
		return pos, httpx.BadRequest("invalid cursor")
	}
	var decoded stripeOrderHistoryPosition
	if err := httpx.DecodeCursor(cursor, &decoded); err != nil {
		return pos, err
	}
	if decoded.Workspace != wid || decoded.Customer != customer {
		return pos, httpx.BadRequest("invalid cursor")
	}
	pos.Phase, pos.After = decoded.Phase, decoded.After
	switch pos.Phase {
	case historyInvoices:
		if validHistoryOrderID(pos.After, "in_") {
			return pos, nil
		}
	case historyCheckout:
		if pos.After == "" || validHistoryOrderID(pos.After, "cs_") {
			return pos, nil
		}
	}
	return pos, httpx.BadRequest("invalid cursor")
}

func validHistoryOrderID(id, prefix string) bool {
	return len(id) > len(prefix) && strings.HasPrefix(id, prefix) && historyStripeID.MatchString(id)
}

func historyUnavailable() error {
	return httpx.E(http.StatusBadGateway, "billing_unavailable", "The billing provider is unavailable. Try again in a moment.")
}

func (s *svc) readStripeOrderHistory(ctx context.Context, pos stripeOrderHistoryPosition) ([]historicalStripeOrder, *string, error) {
	var orders []historicalStripeOrder
	var last, prefix string
	var more bool
	if pos.Phase == historyInvoices {
		prefix = "in_"
		params := &stripe.InvoiceListParams{Customer: stripe.String(pos.Customer), Status: stripe.String(string(stripe.InvoiceStatusPaid))}
		params.Limit, params.Single = stripe.Int64(historyInvoiceLimit), true
		if pos.After != "" {
			params.StartingAfter = stripe.String(pos.After)
		}
		page := s.sc.V1Invoices.List(ctx, params)
		if page.Err() != nil || len(page.Data()) > historyInvoiceLimit {
			return nil, nil, historyUnavailable()
		}
		for _, invoice := range page.Data() {
			if invoice != nil {
				last = invoice.ID
				if order, ok := historicalInvoice(invoice, pos); ok {
					orders = append(orders, order)
				}
			}
		}
		more = page.Meta().HasMore
		s.readHistoryInvoiceRefunds(ctx, pos.Customer, orders)
	} else {
		prefix = "cs_"
		params := &stripe.CheckoutSessionListParams{Customer: stripe.String(pos.Customer), Status: stripe.String(string(stripe.CheckoutSessionStatusComplete))}
		params.Limit, params.Single = stripe.Int64(historySessionLimit), true
		params.AddExpand("data.payment_intent.latest_charge")
		if pos.After != "" {
			params.StartingAfter = stripe.String(pos.After)
		}
		page := s.sc.V1CheckoutSessions.List(ctx, params)
		if page.Err() != nil || len(page.Data()) > historySessionLimit {
			return nil, nil, historyUnavailable()
		}
		for _, session := range page.Data() {
			if session != nil {
				last = session.ID
				if order, ok := historicalCheckout(session, pos); ok {
					orders = append(orders, order)
				}
			}
		}
		more = page.Meta().HasMore
	}
	if more {
		if last == pos.After || !validHistoryOrderID(last, prefix) {
			return nil, nil, historyUnavailable()
		}
		pos.After = last
	} else if pos.Phase == historyInvoices {
		pos.Phase, pos.After = historyCheckout, ""
	} else {
		return orders, nil, nil
	}
	next := httpx.EncodeCursor(pos)
	return orders, &next, nil
}

func historicalInvoice(inv *stripe.Invoice, pos stripeOrderHistoryPosition) (historicalStripeOrder, bool) {
	if inv.Customer == nil || inv.Customer.ID != pos.Customer || inv.Status != stripe.InvoiceStatusPaid ||
		!validHistoryOrderID(inv.ID, "in_") || !historyCurrency.MatchString(string(inv.Currency)) ||
		inv.AmountPaidOffStripe < 0 || inv.AmountPaid <= inv.AmountPaidOffStripe || inv.Created <= 0 {
		return historicalStripeOrder{}, false
	}
	wid, invoiceWorkspace := pos.Workspace.String(), inv.Metadata["workspace_id"]
	if invoiceWorkspace != "" && invoiceWorkspace != wid {
		return historicalStripeOrder{}, false
	}

	kind := inv.Metadata["kind"]
	if kind == topUpKind || kind == rechargeKind {
		// Checkout has its own order. Its receipt invoice has no charge_id.
		chargeID, err := uuid.Parse(inv.Metadata["charge_id"])
		if err != nil || chargeID == uuid.Nil || invoiceWorkspace != wid {
			return historicalStripeOrder{}, false
		}
	} else {
		var raw json.RawMessage
		if inv.LastResponse != nil {
			raw = inv.LastResponse.RawJSON
		}
		sub, metadata := invoiceSubscription(inv, raw)
		subscriptionWorkspace := metadata["workspace_id"]
		if sub == "" || (subscriptionWorkspace != "" && subscriptionWorkspace != wid) ||
			(subscriptionWorkspace != wid && invoiceWorkspace != wid && sub != pos.Subscription) {
			return historicalStripeOrder{}, false
		}
		kind = "subscription"
	}
	order := historicalStripeOrder{id: inv.ID, kind: kind, amount: inv.AmountPaid - inv.AmountPaidOffStripe,
		currency: string(inv.Currency), created: inv.Created}
	if inv.StatusTransitions != nil {
		order.paid = inv.StatusTransitions.PaidAt
	}
	return order, true
}

func historicalCheckout(cs *stripe.CheckoutSession, pos stripeOrderHistoryPosition) (historicalStripeOrder, bool) {
	if cs.Customer == nil || cs.Customer.ID != pos.Customer || cs.Mode != stripe.CheckoutSessionModePayment ||
		cs.Status != stripe.CheckoutSessionStatusComplete || cs.PaymentStatus != stripe.CheckoutSessionPaymentStatusPaid ||
		cs.Metadata["kind"] != topUpKind || !validHistoryOrderID(cs.ID, "cs_") ||
		!historyCurrency.MatchString(string(cs.Currency)) || cs.AmountTotal <= 0 || cs.Created <= 0 {
		return historicalStripeOrder{}, false
	}
	wid, workspace := pos.Workspace.String(), cs.Metadata["workspace_id"]
	if (workspace != "" && workspace != wid) || (cs.ClientReferenceID != "" && cs.ClientReferenceID != wid) ||
		(workspace == "" && cs.ClientReferenceID == "") {
		return historicalStripeOrder{}, false
	}
	if _, err := checkoutUSD(cs.Metadata); err != nil {
		return historicalStripeOrder{}, false
	}
	order := historicalStripeOrder{id: cs.ID, kind: topUpKind, amount: cs.AmountTotal, currency: string(cs.Currency), created: cs.Created}
	if intent := cs.PaymentIntent; intent != nil && validHistoryOrderID(intent.ID, "pi_") {
		order.intent = intent.ID
		if charge := intent.LatestCharge; historyChargeMatches(charge, order, pos.Customer, intent.ID) {
			order.paid = charge.Created
			order.refunded = min(charge.AmountRefunded, order.amount)
		}
	}
	return order, true
}

func historyChargeMatches(charge *stripe.Charge, order historicalStripeOrder, customer, intent string) bool {
	return charge != nil && charge.ID != "" && charge.Paid && charge.Captured &&
		charge.Amount == order.amount && charge.AmountCaptured == order.amount &&
		strings.EqualFold(string(charge.Currency), order.currency) && charge.Customer != nil && charge.Customer.ID == customer &&
		(intent == "" || (charge.PaymentIntent != nil && charge.PaymentIntent.ID == intent))
}

// An invoice may share a payment or have multiple payments. Only a single, exact
// charge can supply the order's refund amount. Unavailable details can be retried.
func (s *svc) readHistoryInvoiceRefunds(ctx context.Context, customer string, orders []historicalStripeOrder) {
	ctx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()
	var group errgroup.Group
	group.SetLimit(4)
	for i := range orders {
		if ctx.Err() != nil {
			break
		}
		group.Go(func() error {
			orders[i].refunded = s.historyInvoiceRefund(ctx, customer, orders[i])
			return nil
		})
	}
	_ = group.Wait()
}

func (s *svc) historyInvoiceRefund(ctx context.Context, customer string, order historicalStripeOrder) int64 {
	params := &stripe.InvoicePaymentListParams{Invoice: stripe.String(order.id), Status: stripe.String("paid")}
	params.Limit, params.Single = stripe.Int64(2), true
	params.AddExpand("data.payment.charge")
	params.AddExpand("data.payment.payment_intent.latest_charge")
	page := s.sc.V1InvoicePayments.List(ctx, params)
	if page.Err() != nil || len(page.Data()) != 1 || page.Meta().HasMore {
		return 0
	}
	p := page.Data()[0]
	if p == nil || p.Status != "paid" || p.Invoice == nil || p.Invoice.ID != order.id || p.Payment == nil ||
		p.AmountPaid != order.amount || !strings.EqualFold(string(p.Currency), order.currency) {
		return 0
	}
	charge, intent := p.Payment.Charge, ""
	if pi := p.Payment.PaymentIntent; pi != nil && validHistoryOrderID(pi.ID, "pi_") {
		charge, intent = pi.LatestCharge, pi.ID
	}
	if !historyChargeMatches(charge, order, customer, intent) {
		return 0
	}
	return min(charge.AmountRefunded, order.amount)
}
