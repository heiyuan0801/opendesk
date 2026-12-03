package admin

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/billing"
	"github.com/useopendesk/opendesk/internal/httpx"
)

func TestAdminPaymentOrdersAndRefunds(t *testing.T) {
	e := newEnv(t)
	owner := e.person("order-owner")
	ws := owner.app.do("POST", "/v1/workspaces", map[string]any{"name": "Payment orders fixture"})
	want(t, "workspace", ws, 201)
	wid := ws.str("id")
	invoiceID, domesticID := "in_"+uuid.NewString(), strings.ReplaceAll(uuid.NewString(), "-", "")
	if _, err := e.d.DB.Pool.Exec(t.Context(), `INSERT INTO billing_stripe_orders
		(id, workspace_id, kind, status, amount_minor, currency, customer_id, created_at, paid_at)
		VALUES ($1, $2, 'subscription', 'paid', 1500, 'USD', 'cus_orders', now(), now())`, invoiceID, wid); err != nil {
		t.Fatal(err)
	}
	if _, err := e.d.DB.Pool.Exec(t.Context(), `INSERT INTO domestic_billing_orders
		(id, workspace_id, provider, plan, term_months, amount_fen, expires_at, created_at)
		VALUES ($1, $2, 'alipay', 'pro', 1, 9900, now() + interval '1 hour', now() - interval '1 second')`, domesticID, wid); err != nil {
		t.Fatal(err)
	}
	var calls, refunded atomic.Int64
	first, second := uuid.NewString(), uuid.NewString()
	stripeAPI := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		var body any
		switch r.Method + " " + r.URL.Path {
		case "GET /v1/invoice_payments":
			if r.URL.Query().Get("invoice") != invoiceID || r.URL.Query().Get("status") != "paid" {
				t.Error("payment lookup not tied to the paid invoice")
			}
			body = map[string]any{"object": "list", "data": []any{map[string]any{"id": "inpay_order", "invoice": invoiceID,
				"status": "paid", "amount_paid": 1500, "currency": "usd", "payment": map[string]any{"type": "charge", "charge": "ch_orders"}}}}
		case "GET /v1/charges/ch_orders":
			body = map[string]any{"id": "ch_orders", "amount": 1500, "amount_captured": 1500, "paid": true, "captured": true,
				"amount_refunded": refunded.Load(), "currency": "usd", "customer": "cus_orders"}
		case "POST /v1/refunds":
			_ = r.ParseForm()
			requestID := r.Form.Get("metadata[opendesk_refund_request]")
			if r.Form.Get("charge") != "ch_orders" || r.Header.Get("Idempotency-Key") != "od-refund-"+requestID {
				t.Error("refund target or idempotency key differs from its reservation")
			}
			status, amount := "succeeded", int64(350)
			switch calls.Add(1) {
			case 1:
				if r.Form.Get("amount") != "350" || requestID != first {
					t.Error("wrong partial refund")
				}
				refunded.Store(350)
			case 2:
				if r.Form.Get("amount") != "1150" || requestID != second {
					t.Error("full refund didn't use the remaining amount")
				}
				status, amount = "pending", 1150
			default:
				t.Error("duplicate Stripe refund")
			}
			body = map[string]any{"id": "re_" + requestID, "charge": "ch_orders", "amount": amount, "status": status}
		default:
			t.Errorf("unexpected Stripe request %s %s", r.Method, r.URL.Path)
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		_ = json.NewEncoder(w).Encode(body)
	}))
	defer stripeAPI.Close()
	e.d.Cfg.StripeAPIURL = stripeAPI.URL

	viewer, super := e.signInAs(t, RoleViewer), e.signInAs(t, RoleSuper)
	const endpoint = "/v1/admin/orders"
	want(t, "unauthenticated", e.client(panelOrigin).do("GET", endpoint, nil), 401)
	refundPath := endpoint + "/" + invoiceID + "/refund"
	want(t, "viewers cannot refund", viewer.do("POST", refundPath, map[string]any{"request_id": first, "amount_minor": 350}), 403)
	want(t, "domestic refund requires separate payment rail", super.do("POST", endpoint+"/"+domesticID+"/refund", map[string]any{"request_id": uuid.NewString()}), 409)
	read := func(path string) httpx.Page[billing.PaymentOrder] {
		t.Helper()
		r := viewer.do("GET", path, nil)
		want(t, "list orders", r, 200)
		var list httpx.Page[billing.PaymentOrder]
		if err := json.Unmarshal(r.Raw, &list); err != nil {
			t.Fatal(err)
		}
		return list
	}
	firstPage := read(endpoint + "?limit=1")
	if len(firstPage.Data) != 1 || firstPage.NextCursor == nil || firstPage.Data[0].ID != invoiceID || firstPage.Data[0].Workspace.ID.String() != wid {
		t.Fatalf("unexpected first page: %+v", firstPage)
	}
	secondPage := read(endpoint + "?provider=alipay&status=pending&cursor=" + *firstPage.NextCursor)
	if len(secondPage.Data) != 1 || secondPage.Data[0].ID != domesticID || secondPage.Data[0].Currency != "CNY" {
		t.Fatalf("unexpected filtered page: %+v", secondPage)
	}
	partial := map[string]any{"request_id": first, "amount_minor": 350}
	r := super.do("POST", refundPath, partial)
	want(t, "partial refund", r, 200)
	if r.str("status") != "partially_refunded" || r.Body["refunded_minor"] != 350.0 {
		t.Fatalf("partial refund response: %s", r.Raw)
	}
	want(t, "idempotent reply", super.do("POST", refundPath, partial), 200)
	want(t, "reject amount change on retry", super.do("POST", refundPath, map[string]any{"request_id": first, "amount_minor": 351}), 409)
	want(t, "reject amount above remaining", super.do("POST", refundPath, map[string]any{"request_id": uuid.NewString(), "amount_minor": 1151}), 409)
	r = super.do("POST", refundPath, map[string]any{"request_id": second})
	want(t, "remaining refund pending", r, 200)
	if r.str("status") != "refund_pending" || r.Body["refunded_minor"] != 350.0 {
		t.Fatalf("pending refund response: %s", r.Raw)
	}
	want(t, "refund already pending", super.do("POST", refundPath, map[string]any{"request_id": uuid.NewString()}), 409)
	var audits int
	if err := e.d.DB.Pool.QueryRow(t.Context(), `SELECT count(*) FROM admin_audit_logs WHERE action = 'billing.refund_requested' AND target_id = $1`, wid).Scan(&audits); err != nil || audits != 2 || calls.Load() != 2 {
		t.Fatalf("refund audit %d requests %d: %v", audits, calls.Load(), err)
	}
}
