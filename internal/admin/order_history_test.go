package admin

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"slices"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/google/uuid"
)

func TestAdminStripeOrderHistory(t *testing.T) {
	e := newEnv(t)
	owner := e.person("historical-orders")
	first := owner.app.do("POST", "/v1/workspaces", map[string]any{"name": "Original workspace"})
	second := owner.app.do("POST", "/v1/workspaces", map[string]any{"name": "Other workspace"})
	want(t, "workspace", first, 201)
	want(t, "other workspace", second, 201)
	wid, other := first.str("id"), second.str("id")
	t.Cleanup(func() {
		if _, err := e.d.DB.Pool.Exec(context.Background(), `UPDATE subscriptions SET stripe_customer_id = NULL,
			stripe_subscription_id = NULL WHERE workspace_id IN ($1,$2)`, wid, other); err != nil {
			t.Error(err)
		}
		if _, err := e.d.DB.Pool.Exec(context.Background(), `DELETE FROM billing_stripe_orders WHERE workspace_id = $1`, wid); err != nil {
			t.Error(err)
		}
	})
	suffix := strings.ReplaceAll(uuid.NewString(), "-", "")
	customer, unrelated := "cus_"+suffix, "cus_unrelated_"+suffix
	invoiceID, foreignID, autoID := "in_sub_"+suffix, "in_foreign_"+suffix, "in_auto_"+suffix
	receiptID, outOfBandID := "in_checkout_"+suffix, "in_offstripe_"+suffix
	legacyID, legacySub, unlinkedID := "in_legacy_"+suffix, "sub_legacy_"+suffix, "in_unlinked_"+suffix
	checkoutID, openSession := "cs_top_"+suffix, "cs_open_"+suffix
	chargeID := uuid.NewString()
	txContext := t.Context()
	link := func(workspace, customer string) {
		t.Helper()
		if _, err := e.d.DB.Pool.Exec(txContext, `INSERT INTO subscriptions (workspace_id, stripe_customer_id)
			VALUES ($1, $2) ON CONFLICT (workspace_id) DO UPDATE SET stripe_customer_id = EXCLUDED.stripe_customer_id`, workspace, customer); err != nil {
			t.Fatal(err)
		}
	}
	link(wid, customer)
	if _, err := e.d.DB.Pool.Exec(txContext, `UPDATE subscriptions SET stripe_subscription_id = $1 WHERE workspace_id = $2`, legacySub, wid); err != nil {
		t.Fatal(err)
	}
	if _, err := e.d.DB.Pool.Exec(txContext, `INSERT INTO billing_stripe_orders
		(id, workspace_id, kind, status, amount_minor, currency, customer_id, created_at)
		VALUES ($1,$2,'subscription','failed',1800,'USD',$3,now())`, invoiceID, wid, customer); err != nil {
		t.Fatal(err)
	}

	var calls, refundAmount atomic.Int64
	refundAmount.Store(450)
	list := func(more bool, items ...map[string]any) map[string]any {
		return map[string]any{"object": "list", "has_more": more, "data": items}
	}
	hasExpansion := func(query url.Values, path string) bool {
		for key, values := range query {
			if strings.HasPrefix(key, "expand[") && slices.Contains(values, path) {
				return true
			}
		}
		return false
	}
	const created = 1_700_000_000
	invoice := func(id, cus string, meta map[string]string, amount, paidOutside int64) map[string]any {
		return map[string]any{"id": id, "customer": cus, "status": "paid", "metadata": meta, "created": created,
			"amount_paid": amount, "amount_paid_off_stripe": paidOutside, "currency": "usd",
			"status_transitions": map[string]any{"paid_at": created + 100}}
	}
	subscription := invoice(invoiceID, customer, nil, 1800, 300)
	subscription["parent"] = map[string]any{"type": "subscription_details", "subscription_details": map[string]any{
		"subscription": "sub_orderhistory", "metadata": map[string]string{"workspace_id": wid}}}
	foreign := invoice(foreignID, unrelated, nil, 1700, 0)
	foreign["parent"] = subscription["parent"]
	unlinked := invoice(unlinkedID, customer, nil, 1900, 0)
	unlinked["subscription"] = "sub_unlinked"
	legacy := invoice(legacyID, customer, nil, 1800, 0)
	legacy["subscription"] = legacySub
	receipt := invoice(receiptID, customer, map[string]string{"workspace_id": wid, "kind": "top_up"}, 500, 0)
	offstripe := invoice(outOfBandID, customer, nil, 1000, 1000)
	offstripe["parent"] = subscription["parent"]
	recharge := invoice(autoID, customer, map[string]string{"workspace_id": wid, "kind": "auto_recharge", "charge_id": chargeID}, 2500, 0)
	charge := func(id, intent string, amount, refunded int64) map[string]any {
		return map[string]any{"id": id, "customer": customer, "amount": amount, "amount_captured": amount, "amount_refunded": refunded,
			"currency": "usd", "paid": true, "captured": true, "payment_intent": intent, "created": created + 300}
	}
	stripeAPI := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls.Add(1)
		w.Header().Set("Content-Type", "application/json")
		query := r.URL.Query()
		var body map[string]any
		switch r.Method + " " + r.URL.Path {
		case "GET /v1/invoices":
			if query.Get("customer") != customer || query.Get("status") != "paid" || query.Get("limit") != "20" {
				t.Error("invoice scan must use the linked customer, paid filter and bounded page")
			}
			switch query.Get("starting_after") {
			case "":
				body = list(true, subscription, foreign, unlinked, receipt, offstripe)
			case outOfBandID:
				body = list(false, recharge, legacy)
			default:
				t.Error("invoice cursor should advance past rows excluded by the import")
			}
		case "GET /v1/invoice_payments":
			if query.Get("status") != "paid" || query.Get("limit") != "2" ||
				!hasExpansion(query, "data.payment.payment_intent.latest_charge") ||
				!hasExpansion(query, "data.payment.charge") {
				t.Error("invoice payment scan must fetch only the necessary paid payment details")
			}
			switch query.Get("invoice") {
			case invoiceID:
				const intent = "pi_orderhistory"
				body = list(false, map[string]any{"id": "inpay_orderhistory", "invoice": invoiceID, "status": "paid",
					"amount_paid": 1500, "currency": "usd", "payment": map[string]any{"type": "payment_intent",
						"payment_intent": map[string]any{"id": intent, "latest_charge": charge("ch_subscription", intent, 1500, refundAmount.Load())}}})
			case autoID:
				w.WriteHeader(http.StatusServiceUnavailable)
				_ = json.NewEncoder(w).Encode(map[string]any{"error": map[string]string{"type": "api_error", "message": "fixture failure"}})
				return
			case legacyID:
				body = list(false, map[string]any{"id": "inpay_legacy_orderhistory", "invoice": legacyID, "status": "paid",
					"amount_paid": 1800, "currency": "usd", "payment": map[string]any{"type": "charge", "charge": charge("ch_legacy", "", 1800, 200)}})
			default:
				t.Error("refund details must be fetched only for eligible invoices")
			}
		case "GET /v1/checkout/sessions":
			if query.Get("customer") != customer || query.Get("status") != "complete" || query.Get("limit") != "50" ||
				!hasExpansion(query, "data.payment_intent.latest_charge") {
				t.Error("Checkout scan must use the linked customer, completed filter and bounded page")
			}
			const intent = "pi_checkouthistory"
			metadata := map[string]any{"workspace_id": wid, "kind": "top_up", "micro_usd": "5000000"}
			body = list(false,
				map[string]any{"id": checkoutID, "customer": customer, "status": "complete", "payment_status": "paid", "mode": "payment",
					"currency": "usd", "amount_total": 500, "created": created, "metadata": metadata, "client_reference_id": wid,
					"payment_intent": map[string]any{"id": intent, "latest_charge": charge("ch_checkouthistory", intent, 500, 500)}},
				map[string]any{"id": openSession, "customer": customer, "status": "complete", "payment_status": "unpaid", "mode": "payment",
					"currency": "usd", "amount_total": 500, "created": created, "metadata": metadata, "client_reference_id": wid})
		default:
			t.Errorf("unexpected Stripe request %s %s", r.Method, r.URL.Path)
		}
		_ = json.NewEncoder(w).Encode(body)
	}))
	defer stripeAPI.Close()
	e.d.Cfg.StripeAPIURL = stripeAPI.URL

	super, viewer := e.signInAs(t, RoleSuper), e.signInAs(t, RoleViewer)
	const path = "/v1/admin/orders/import"
	request := func(workspace, cursor string) map[string]string {
		return map[string]string{"workspace_id": workspace, "cursor": cursor}
	}
	want(t, "viewer cannot import", viewer.do("POST", path, request(wid, "")), 403)
	want(t, "missing Stripe customer", super.do("POST", path, request(other, "")), 409, "stripe_customer_missing")
	want(t, "missing workspace", super.do("POST", path, request(uuid.NewString(), "")), 404, "workspace_missing")
	if calls.Load() != 0 {
		t.Fatal("ineligible imports must never read Stripe")
	}
	link(other, unrelated)

	page := func(cursor string, imported float64) resp {
		t.Helper()
		r := super.do("POST", path, request(wid, cursor))
		want(t, "history page", r, 200)
		if r.Body["imported"] != imported {
			t.Fatalf("imported = %v, want %v", r.Body["imported"], imported)
		}
		return r
	}
	firstPage := page("", 1)
	if firstPage.str("next_cursor") == "" || calls.Load() != 2 {
		t.Fatalf("expected one invoice page and its eligible payment lookup, got %d calls", calls.Load())
	}
	want(t, "cursor cannot cross workspaces", super.do("POST", path, request(other, firstPage.str("next_cursor"))), 400)
	if calls.Load() != 2 {
		t.Fatal("a mismatched cursor must never read Stripe")
	}
	secondPage := page(firstPage.str("next_cursor"), 2)
	if secondPage.str("next_cursor") == "" {
		t.Fatal("expected Checkout continuation after invoice history")
	}
	thirdPage := page(secondPage.str("next_cursor"), 1)
	if cursor, ok := thirdPage.Body["next_cursor"]; !ok || cursor != nil {
		t.Fatalf("expected final null cursor: %s", thirdPage.Raw)
	}
	refundAmount.Store(125)
	page("", 0)

	type amounts struct{ paid, refunded int64 }
	orders := map[string]amounts{}
	rows, err := e.d.DB.Pool.Query(txContext, `SELECT id, amount_minor, refunded_minor FROM billing_stripe_orders
		WHERE workspace_id = $1 AND customer_id = $2 AND status = 'paid'`, wid, customer)
	if err != nil {
		t.Fatal(err)
	}
	defer rows.Close()
	for rows.Next() {
		var id string
		var a amounts
		if err := rows.Scan(&id, &a.paid, &a.refunded); err != nil {
			t.Fatal(err)
		}
		orders[id] = a
	}
	if err := rows.Err(); err != nil {
		t.Fatal(err)
	}
	if len(orders) != 4 || orders[invoiceID] != (amounts{1500, 450}) || orders[autoID] != (amounts{2500, 0}) ||
		orders[legacyID] != (amounts{1800, 200}) || orders[checkoutID] != (amounts{500, 500}) {
		t.Fatalf("unexpected retained paid/refund amounts: %v", orders)
	}
	var audits int
	if err := e.d.DB.Pool.QueryRow(txContext, `SELECT count(*) FROM admin_audit_logs
		WHERE action = 'billing.order_history_imported' AND target_id = $1`, wid).Scan(&audits); err != nil || audits != 4 {
		t.Fatalf("expected one audit per successful request, got %d: %v", audits, err)
	}
}
