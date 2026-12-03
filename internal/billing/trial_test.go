package billing_test

import (
	"context"
	"sync"
	"testing"

	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/billing"
	"github.com/useopendesk/opendesk/internal/config"
)

func TestStripeTrialCheckoutLifecycle(t *testing.T) {
	e := newEnvWithConfig(t, true, func(cfg *config.Config) { cfg.StripeTrialDays = 14 })
	owner := e.signup("trialowner")
	wid := owner.newWorkspace("Trial workspace")
	const checkout = "/v1/billing/checkout"
	const billingInfo = "/v1/billing"
	request := map[string]any{"trial": true}
	initial := owner.do("GET", billingInfo, nil)
	if initial.num("stripe_trial_days") != 14 || initial.str("plan") != "free" {
		t.Fatalf("initial trial availability: %s", initial.Raw)
	}

	e.fake.mu.Lock()
	e.fake.failCheckoutOnce = true
	e.fake.mu.Unlock()
	expect(t, owner.do("POST", checkout, request), 502, "billing_unavailable")
	first := owner.do("POST", checkout, request)
	expect(t, first, 200, "")
	if retry := owner.do("POST", checkout, request); retry.Status != 200 || retry.str("url") != first.str("url") {
		t.Fatalf("trial retry did not reuse checkout: %s", retry.Raw)
	}
	expect(t, owner.do("POST", checkout, nil), 409, "billing_checkout_pending")
	form := e.fake.lastSession()
	for key, want := range map[string]string{
		"subscription_data[trial_period_days]": "14", "payment_method_collection": "always",
		"subscription_data[trial_settings][end_behavior][missing_payment_method]": "cancel",
	} {
		if got := form.Get(key); got != want {
			t.Errorf("Stripe Checkout %s = %q; want %q", key, got, want)
		}
	}
	if used := e.count(`SELECT count(*) FROM subscriptions WHERE workspace_id = $1 AND stripe_trial_used_at IS NOT NULL`, wid); used != 0 {
		t.Fatal("an uncompleted checkout consumed the trial")
	}
	sessionID := e.scalar(`SELECT session_id FROM billing_checkout_reservations WHERE workspace_id = $1`, wid).(string)
	if _, err := e.d.DB.Pool.Exec(context.Background(), `UPDATE billing_checkout_reservations SET expires_at = now() WHERE workspace_id = $1`, wid); err != nil {
		t.Fatal(err)
	}
	e.fake.mu.Lock()
	e.fake.checkouts[sessionID]["status"] = "expired"
	e.fake.mu.Unlock()
	second := owner.do("POST", checkout, request)
	expect(t, second, 200, "")
	if second.str("url") == first.str("url") {
		t.Fatal("the expired trial session was reused")
	}

	sessionID = e.scalar(`SELECT session_id FROM billing_checkout_reservations WHERE workspace_id = $1`, wid).(string)
	customerID := e.scalar(`SELECT stripe_customer_id FROM subscriptions WHERE workspace_id = $1`, wid).(string)
	sub := e.fake.addSub(customerID, wid.String(), 1)
	e.fake.setStatus(sub.ID, "trialing")
	expect(t, e.event("trial-completed", "checkout.session.completed", map[string]any{
		"id": sessionID, "object": "checkout.session", "mode": "subscription", "payment_status": "no_payment_required",
		"customer": customerID, "subscription": sub.ID, "client_reference_id": wid.String(),
	}), 200, "")
	active := owner.do("GET", billingInfo, nil)
	if active.str("status") != "trialing" || active.str("plan") != "pro" || active.num("stripe_trial_days") != 0 {
		t.Fatalf("trial subscription not reflected in billing: %s", active.Raw)
	}
	if used := e.count(`SELECT count(*) FROM subscriptions WHERE workspace_id = $1 AND stripe_trial_used_at IS NOT NULL`, wid); used != 1 {
		t.Fatal("a confirmed Stripe trial did not set one-time eligibility")
	}
	if n := e.count(`SELECT count(*) FROM billing_checkout_reservations WHERE workspace_id = $1`, wid); n != 0 {
		t.Fatal("the completed trial Checkout still reserves the workspace")
	}
	e.fake.setStatus(sub.ID, "canceled")
	canceled := e.fake.sub(sub.ID)
	expect(t, e.event("trial-canceled", "customer.subscription.deleted", canceled.json()), 200, "")
	if state := owner.do("GET", billingInfo, nil); state.num("stripe_trial_days") != 0 || state.str("plan") != "free" {
		t.Fatalf("canceled workspace regained eligibility: %s", state.Raw)
	}
	expect(t, owner.do("POST", checkout, request), 409, "stripe_trial_unavailable")
	expect(t, owner.do("POST", checkout, nil), 200, "")
	if got := e.fake.lastSession().Get("subscription_data[trial_period_days]"); got != "" {
		t.Fatalf("a regular checkout added trial days: %q", got)
	}
}

func TestStripeTrialCheckoutConcurrentIntent(t *testing.T) {
	e := newEnvWithConfig(t, true, func(cfg *config.Config) { cfg.StripeTrialDays = 7 })
	owner := e.signup("trialconcurrent")
	owner.newWorkspace("Concurrent workspace")
	var wg sync.WaitGroup
	responses := make(chan resp, 2)
	for _, input := range []any{nil, map[string]any{"trial": true}} {
		wg.Go(func() { responses <- owner.do("POST", "/v1/billing/checkout", input) })
	}
	wg.Wait()
	close(responses)
	statuses := map[int]int{}
	for response := range responses {
		statuses[response.Status]++
	}
	e.fake.mu.Lock()
	sessions := len(e.fake.sessions)
	e.fake.mu.Unlock()
	if statuses[200] != 1 || statuses[409] != 1 || sessions != 1 {
		t.Fatalf("concurrent trial and normal checkout: statuses=%v, sessions=%d", statuses, sessions)
	}
}

func TestAdminStripeTrialPolicyPersistence(t *testing.T) {
	e := newEnv(t, true)
	ctx := context.Background()
	view, err := billing.ReadPlatformSettings(ctx, e.d)
	if err != nil {
		t.Fatal(err)
	}
	view.Settings.Stripe.TrialDays = 14
	tx, err := e.d.DB.Pool.BeginTx(ctx, pgx.TxOptions{})
	if err != nil {
		t.Fatal(err)
	}
	defer tx.Rollback(ctx)
	if _, err := billing.SavePlatformSettings(ctx, tx, e.d, billing.PlatformBillingUpdate{Revision: view.Revision, Settings: view.Settings}); err != nil {
		t.Fatal(err)
	}
	active := *e.d.Cfg
	if err := billing.ApplyPlatformSettings(ctx, &active, tx, e.d.Box); err != nil {
		t.Fatal(err)
	}
	if active.StripeTrialDays != 14 || active.BillingEnabled() != e.d.Cfg.BillingEnabled() {
		t.Fatal("trial policy should persist while preserving the active payment provider")
	}
}
