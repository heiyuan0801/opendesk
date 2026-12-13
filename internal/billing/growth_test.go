package billing_test

import (
	"context"
	"net/url"
	"testing"

	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/billing"
)

func TestCampaignStripeCheckoutAndRefund(t *testing.T) {
	e := newEnv(t, true)
	referrer := e.signup("referrer")
	referrerID := referrer.newWorkspace("Referrer")
	campaign := uuid.New()
	if _, err := e.d.DB.Pool.Exec(context.Background(), `INSERT INTO growth_campaigns
		(id, name, reward_bps, stripe_promotion_code, enabled) VALUES ($1, 'Launch', 1250, 'promo_launch', true)`, campaign); err != nil {
		t.Fatal(err)
	}
	link := referrer.do("POST", "/v1/referrals/"+campaign.String()+"/link", nil)
	expect(t, link, 200, "")
	u, err := url.Parse(link.str("url"))
	if err != nil || u.Path != "/register" || u.Query().Get("ref") == "" {
		t.Fatalf("referral link: %s, %v", link.Raw, err)
	}
	buyer := &client{e: e, email: uuid.NewString() + "@example.com"}
	signup := buyer.do("POST", "/v1/auth/register", map[string]any{
		"name": "New customer", "email": buyer.email, "password": "correct horse battery staple 42", "referral_code": u.Query().Get("ref"),
	})
	expect(t, signup, 200, "")
	buyer.token = signup.str("access_token")
	wid := buyer.newWorkspace("New customer")
	expect(t, buyer.do("POST", "/v1/billing/checkout", nil), 200, "")
	checkout := e.fake.lastSession()
	promo := checkout.Get("metadata[campaign_promotion_code]")
	if promo != "promo_launch" || checkout.Get("discounts[0][promotion_code]") != promo || checkout.Has("allow_promotion_codes") {
		t.Fatalf("campaign failed to apply its promotion: %v", checkout)
	}
	cus := e.scalar(`SELECT stripe_customer_id FROM subscriptions WHERE workspace_id = $1`, wid).(string)
	sessionID := e.scalar(`SELECT session_id FROM billing_checkout_reservations WHERE workspace_id = $1`, wid).(string)
	trial := e.fake.addSub(cus, wid.String(), 1)
	zeroInvoice := map[string]any{"id": "in_" + uuid.NewString(), "object": "invoice", "customer": cus, "subscription": trial.ID, "currency": "usd", "amount_paid": 0}
	expect(t, e.event("evt_campaign_zero_invoice", "invoice.paid", zeroInvoice), 200, "")
	expect(t, e.event("evt_campaign_zero_checkout", "checkout.session.completed", map[string]any{
		"id": sessionID, "object": "checkout.session", "mode": "subscription", "payment_status": "no_payment_required",
		"customer": cus, "subscription": trial.ID, "metadata": map[string]any{"workspace_id": wid.String(), "campaign_promotion_code": promo},
	}), 200, "")
	if credited := e.count(`SELECT count(*) FROM growth_rewards WHERE buyer_workspace_id = $1`, wid); credited != 0 {
		t.Fatalf("zero invoice qualified for %d commission entries", credited)
	}
	e.fake.setStatus(trial.ID, "canceled")
	canceled := e.fake.sub(trial.ID)
	expect(t, e.event("evt_campaign_cancel", "customer.subscription.deleted", canceled.json()), 200, "")
	expect(t, buyer.do("POST", "/v1/billing/checkout", nil), 200, "")
	if next := e.fake.lastSession(); next.Has("discounts[0][promotion_code]") || next.Has("metadata[campaign_promotion_code]") || next.Get("allow_promotion_codes") != "true" {
		t.Fatalf("replacement checkout reused the automatic promotion: %v", next)
	}

	sub := e.fake.addSub(cus, wid.String(), 1)
	invoiceID, intentID := "in_"+uuid.NewString(), "pi_"+uuid.NewString()
	invoice := map[string]any{"id": invoiceID, "object": "invoice", "customer": cus, "subscription": sub.ID, "currency": "usd", "amount_paid": 1_600}
	expect(t, e.event("evt_campaign_paid", "invoice.paid", invoice), 200, "")
	expect(t, e.event("evt_campaign_paid_retry", "invoice.paid", invoice), 200, "")
	if earned := e.scalar(`SELECT reward_minor FROM growth_rewards WHERE referrer_workspace_id = $1`, referrerID); earned != int64(200) {
		t.Fatalf("earnings = %v", earned)
	}
	e.fake.mu.Lock()
	e.fake.invoicePayments[intentID] = []any{map[string]any{"id": "inpay_1", "object": "invoice_payment", "invoice": invoice, "amount_paid": 1_600, "status": "paid"}}
	e.fake.mu.Unlock()
	charge := map[string]any{"id": "ch_" + uuid.NewString(), "object": "charge", "payment_intent": intentID, "amount": 1_600,
		"currency": "usd", "customer": cus, "amount_refunded": 400, "refunded": false}
	expect(t, e.event("evt_campaign_partial_refund", "charge.refunded", charge), 200, "")
	if got := e.scalar(`SELECT refunded_minor FROM billing_stripe_orders WHERE id = $1`, invoiceID); got != int64(400) {
		t.Fatalf("partial invoice refund = %v", got)
	}
	if reversed := e.scalar(`SELECT reversed_at IS NOT NULL FROM growth_rewards WHERE referrer_workspace_id = $1`, referrerID); reversed != false {
		t.Fatalf("partial refund reversed the full affiliate purchase: %v", reversed)
	}
	charge["refunded"], charge["amount_refunded"] = true, 1_600
	expect(t, e.event("evt_campaign_refund", "charge.refunded", charge), 200, "")
	charge["refunded"], charge["amount_refunded"] = false, 400
	expect(t, e.event("evt_campaign_stale_partial_refund", "charge.refunded", charge), 200, "")
	if got := e.scalar(`SELECT refunded_minor FROM billing_stripe_orders WHERE id = $1`, invoiceID); got != int64(1_600) {
		t.Fatalf("full refunded invoice = %v", got)
	}
	if reversed := e.scalar(`SELECT reversed_at IS NOT NULL FROM growth_rewards WHERE referrer_workspace_id = $1`, referrerID); reversed != true {
		t.Fatalf("reversed = %v", reversed)
	}

	// The charge notification can be delivered before the corresponding paid order.
	lateInvoice, lateIntent := "in_"+uuid.NewString(), "pi_"+uuid.NewString()
	late := map[string]any{"id": lateInvoice, "object": "invoice", "customer": cus, "subscription": sub.ID, "currency": "usd", "amount_paid": 1_600}
	e.fake.mu.Lock()
	e.fake.invoicePayments[lateIntent] = []any{map[string]any{"id": "inpay_late", "invoice": late, "amount_paid": 1_600, "status": "paid"}}
	e.fake.mu.Unlock()
	charge["payment_intent"] = lateIntent
	expect(t, e.event("evt_order_refund_first", "charge.refunded", charge), 200, "")
	expect(t, e.event("evt_order_paid_second", "invoice.paid", late), 200, "")
	orders, err := billing.ListPaymentOrders(t.Context(), e.d, "", "stripe", "partially_refunded", 100)
	if err != nil {
		t.Fatal(err)
	}
	for _, order := range orders.Data {
		if order.ID == lateInvoice && order.RefundedMinor == 400 {
			return
		}
	}
	t.Fatal("out-of-order Stripe refund was missing from the newly recorded order")
}
