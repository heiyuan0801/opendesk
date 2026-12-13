package billing_test

import (
	"crypto/md5"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"net/url"
	"strings"
	"sync"
	"sync/atomic"
	"testing"

	"github.com/useopendesk/opendesk/internal/billing"
	"github.com/useopendesk/opendesk/internal/config"
)

func TestEPayPayments(t *testing.T) {
	const key = "synthetic-epay-merchant-key"
	const merchant = "1001"
	const hook = "/v1/billing/domestic/epay/webhook"
	var paid, useQR atomic.Bool
	sign := func(v url.Values) string {
		digest := md5.Sum([]byte(alipayMessage(v, true) + key))
		return hex.EncodeToString(digest[:])
	}
	gateway := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		switch r.Method + " " + r.URL.Path {
		case "POST /mapi.php":
			if err := r.ParseForm(); err != nil {
				w.WriteHeader(http.StatusBadRequest)
				return
			}
			form := r.PostForm
			_, ipErr := netip.ParseAddr(form.Get("clientip"))
			if form.Get("pid") != merchant || form.Get("type") != "wxpay" || form.Get("money") != "99.00" ||
				form.Get("notify_url") != "http://api.test"+hook || form.Get("return_url") != "http://app.test/settings/billing" ||
				form.Get("sign_type") != "MD5" || form.Get("sign") != sign(form) || form.Has("key") || ipErr != nil {
				t.Error("checkout request did not match EPay V1")
				w.WriteHeader(http.StatusBadRequest)
				return
			}
			if useQR.Load() {
				_ = json.NewEncoder(w).Encode(map[string]string{"code": "1", "qrcode": "weixin://wxpay/bizpayurl?pr=synthetic"})
				return
			}
			_ = json.NewEncoder(w).Encode(map[string]any{"code": 1, "payurl": "http://" + r.Host + "/cashier"})
		case "GET /api.php":
			query := r.URL.Query()
			if query.Get("act") != "order" || query.Get("pid") != merchant || query.Get("key") != key {
				t.Error("invalid EPay query credentials")
				w.WriteHeader(http.StatusUnauthorized)
				return
			}
			status := "0"
			if paid.Load() {
				status = "1"
			}
			id := query.Get("out_trade_no")
			_ = json.NewEncoder(w).Encode(map[string]any{"code": "1", "pid": 1001, "status": status, "money": "99.00",
				"out_trade_no": id, "trade_no": "ep-" + id})
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer gateway.Close()
	e := newEnvWithConfig(t, false, func(cfg *config.Config) {
		cfg.DomesticPayments = config.DomesticPaymentsConfig{
			EPay:   &config.EPayConfig{GatewayURL: gateway.URL, MerchantID: merchant, Key: key, PayType: "wxpay"},
			Prices: []config.DomesticPrice{{Plan: "pro", Interval: "month", Fen: 9900}},
		}
	})
	owner := e.signup("epay")
	wid := owner.newWorkspace("EPay prepaid")
	const createPath = "/v1/billing/domestic/orders"
	choice := map[string]string{"provider": "epay", "plan": "pro", "interval": "month"}
	providers := owner.do("GET", "/v1/billing/domestic", nil)
	expect(t, providers, 200, "")
	if !strings.Contains(string(providers.Raw), `"providers":["epay"]`) {
		t.Fatalf("EPay was not advertised: %s", providers.Raw)
	}
	order := owner.do("POST", createPath, choice)
	expect(t, order, 200, "")
	id := order.str("id")
	if order.str("checkout_url") != gateway.URL+"/cashier" || order.str("checkout_mode") != "redirect" || strings.Contains(string(order.Raw), key) {
		t.Fatalf("unexpected EPay checkout: %s", order.Raw)
	}
	notify := func(method, pid, money, txn string, tamper bool) string {
		values := url.Values{"pid": {pid}, "type": {"wxpay"}, "out_trade_no": {id}, "money": {money}, "trade_no": {txn},
			"trade_status": {"TRADE_SUCCESS"}, "sign_type": {"MD5"}}
		values.Set("sign", sign(values))
		if tamper {
			values.Set("money", "99.00")
		}
		path, body := e.srv.URL+hook, ""
		if method == http.MethodGet {
			path += "?" + values.Encode()
		} else {
			body = values.Encode()
		}
		req, err := http.NewRequest(method, path, strings.NewReader(body))
		if err != nil {
			t.Fatal(err)
		}
		if method == http.MethodPost {
			req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
		}
		return string(e.send(req).Raw)
	}
	txn := "ep-" + id
	if notify("GET", merchant, "99.00", txn, false) != "failure" {
		t.Fatal("a signed notification cannot settle an unpaid provider order")
	}
	paid.Store(true)
	if notify("GET", "1002", "99.00", txn, false) != "failure" || notify("GET", merchant, "98.00", txn, false) != "failure" ||
		notify("GET", merchant, "98.00", txn, true) != "failure" || notify("GET", merchant, "99.00", "different-txn", false) != "failure" {
		t.Fatal("invalid EPay payment accepted")
	}
	if notify("GET", merchant, "99.00", txn, false) != "success" || notify("POST", merchant, "99.00", txn, false) != "success" {
		t.Fatal("verified EPay payment or its replay was refused")
	}
	if b := owner.do("GET", "/v1/billing", nil); b.str("plan") != "pro" {
		t.Fatalf("EPay did not activate Pro: %s", b.Raw)
	}
	if n := e.count(`SELECT count(*) FROM audit_logs WHERE workspace_id = $1 AND action = 'billing.prepaid_purchased'`, wid); n != 1 {
		t.Fatalf("EPay replay extended the term, audit count %d", n)
	}

	paid.Store(false)
	useQR.Store(true)
	qrOrder := owner.do("POST", createPath, choice)
	expect(t, qrOrder, 200, "")
	if qrOrder.str("checkout_mode") != "qr" || !strings.HasPrefix(qrOrder.str("checkout_url"), "weixin://wxpay/") {
		t.Fatalf("invalid EPay QR: %s", qrOrder.Raw)
	}
	qrID := qrOrder.str("id")
	if _, err := e.d.DB.Pool.Exec(t.Context(), `UPDATE domestic_billing_orders SET expires_at = now() - interval '1 minute' WHERE id = $1`, qrID); err != nil {
		t.Fatal(err)
	}
	expect(t, owner.do("POST", createPath, choice), 409, "billing_checkout_pending")
	paid.Store(true)
	checked := owner.do("POST", createPath+"/"+qrID+"/check", nil)
	expect(t, checked, 200, "")
	if checked.Body["paid_at"] == nil {
		t.Fatal("a confirmed late EPay order should settle from the merchant query")
	}
}

func TestEPayAITopUps(t *testing.T) {
	const key = "synthetic-epay-top-up-key"
	const merchant = "1001"
	const topUpPath = "/v1/billing/domestic/top-up"
	const orderPath = "/v1/billing/domestic/orders"
	const hook = "/v1/billing/domestic/epay/webhook"
	var mu sync.Mutex
	type payment struct {
		method, amount string
		paid           bool
	}
	orders := map[string]payment{}
	sign := func(v url.Values) string {
		digest := md5.Sum([]byte(alipayMessage(v, true) + key))
		return hex.EncodeToString(digest[:])
	}
	gateway := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		mu.Lock()
		defer mu.Unlock()
		switch r.Method + " " + r.URL.Path {
		case "POST /mapi.php":
			if err := r.ParseForm(); err != nil || r.Form.Get("pid") != merchant || r.Form.Get("sign") != sign(r.Form) {
				w.WriteHeader(http.StatusBadRequest)
				return
			}
			id, method, amount := r.Form.Get("out_trade_no"), r.Form.Get("type"), r.Form.Get("money")
			if _, exists := orders[id]; exists {
				t.Error("checkout created twice for one merchant order")
			}
			if amount != "99.00" && r.Form.Get("name") != "AI usage top-up" {
				t.Error("an AI top-up needs a checkout description")
			}
			orders[id] = payment{method: method, amount: amount}
			if method == "wxpay" {
				_ = json.NewEncoder(w).Encode(map[string]any{"code": 1, "qrcode": "weixin://wxpay/bizpayurl?pr=top-up"})
				return
			}
			_ = json.NewEncoder(w).Encode(map[string]any{"code": 1, "payurl": "http://" + r.Host + "/cashier"})
		case "GET /api.php":
			query := r.URL.Query()
			id := query.Get("out_trade_no")
			p, found := orders[id]
			if !found || query.Get("act") != "order" || query.Get("key") != key || query.Get("pid") != merchant {
				w.WriteHeader(http.StatusBadRequest)
				return
			}
			status := 0
			if p.paid {
				status = 1
			}
			_ = json.NewEncoder(w).Encode(map[string]any{"code": 1, "pid": merchant, "status": status, "type": p.method,
				"out_trade_no": id, "trade_no": "top-up-" + id, "money": p.amount})
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer gateway.Close()
	markPaid := func(id, method string) {
		mu.Lock()
		defer mu.Unlock()
		p := orders[id]
		p.paid, p.method = true, method
		orders[id] = p
	}
	e := newEnvWithConfig(t, true, func(cfg *config.Config) {
		cfg.DomesticPayments = config.DomesticPaymentsConfig{
			EPay: &config.EPayConfig{GatewayURL: gateway.URL, MerchantID: merchant, Key: key, PayType: "qqpay",
				TopUp: config.EPayTopUpConfig{CNYFenPerUSD: 721, Alipay: true, WeChat: true}},
			Prices: []config.DomesticPrice{{Plan: "pro", Interval: "month", Fen: 9900}},
		}
	})
	owner := e.signup("epay-ai")
	wid := owner.newWorkspace("EPay AI balance")
	other := e.signup("other-epay-ai")
	other.newWorkspace("Another AI workspace")
	info := owner.do("GET", "/v1/billing/domestic", nil)
	expect(t, info, 200, "")
	if info.num("ai_top_up", "cny_fen_per_usd") != 721 || !strings.Contains(string(info.Raw), `"pay_types":["alipay","wxpay"]`) {
		t.Fatal("both EPay AI payment methods should be advertised")
	}
	choice := func(method string, cents, fen int) map[string]any {
		return map[string]any{"pay_type": method, "amount_usd_cents": cents, "expected_amount_fen": fen}
	}
	expect(t, owner.do("POST", topUpPath, choice("alipay", 499, 3600)), 422, "")
	expect(t, owner.do("POST", topUpPath, choice("qqpay", 501, 3613)), 422, "")
	expect(t, owner.do("POST", topUpPath, choice("alipay", 501, 3612)), 409, "top_up_price_changed")
	aliOrder := owner.do("POST", topUpPath, choice("alipay", 501, 3613))
	expect(t, aliOrder, 200, "")
	aliID := aliOrder.str("id")
	if aliOrder.str("kind") != "top_up" || aliOrder.str("pay_type") != "alipay" || aliOrder.str("checkout_mode") != "redirect" ||
		aliOrder.num("amount_fen") != 3613 || aliOrder.num("ai_usd") != 5.01 || aliOrder.Body["plan"] != nil || aliOrder.Body["term_months"] != nil {
		t.Fatalf("the Alipay quote or AI entitlement was incorrect: %s", aliOrder.Raw)
	}
	retry := owner.do("POST", topUpPath, choice("alipay", 501, 3613))
	expect(t, retry, 200, "")
	if retry.str("id") != aliID {
		t.Fatal("identical pending top-up must resume its checkout")
	}
	wxOrder := owner.do("POST", topUpPath, choice("wxpay", 1000, 7210))
	expect(t, wxOrder, 200, "")
	wxID := wxOrder.str("id")
	if wxOrder.str("checkout_mode") != "qr" || !strings.HasPrefix(wxOrder.str("checkout_url"), "weixin://") || wxID == aliID {
		t.Fatalf("invalid WeChat QR or order: %s", wxOrder.Raw)
	}
	expect(t, other.do("POST", orderPath+"/"+aliID+"/check", nil), 404, "payment_not_found")
	expect(t, other.do("POST", topUpPath, choice("alipay", 501, 3613)), 200, "")
	expect(t, other.do("POST", "/v1/billing/checkout", map[string]string{"interval": "month"}), 200, "")
	expect(t, owner.do("POST", orderPath, map[string]string{"provider": "epay", "plan": "pro", "interval": "month"}), 200, "")

	notify := func(method, money string) string {
		values := url.Values{"pid": {merchant}, "type": {method}, "out_trade_no": {aliID}, "money": {money}, "trade_no": {"top-up-" + aliID},
			"trade_status": {"TRADE_SUCCESS"}, "sign_type": {"MD5"}}
		values.Set("sign", sign(values))
		r, err := http.NewRequest(http.MethodGet, e.srv.URL+hook+"?"+values.Encode(), nil)
		if err != nil {
			t.Fatal(err)
		}
		return string(e.send(r).Raw)
	}
	if notify("alipay", "36.13") != "failure" {
		t.Fatal("signed callback cannot settle an unpaid upstream order")
	}
	markPaid(aliID, "wxpay")
	if notify("alipay", "36.13") != "failure" {
		t.Fatal("gateway must confirm the order's payment method")
	}
	markPaid(aliID, "alipay")
	if notify("wxpay", "36.13") != "failure" || notify("alipay", "36.12") != "failure" {
		t.Fatal("callback must match the order's method and amount")
	}
	if n := e.count(`SELECT count(*) FROM ai_balance_grants WHERE workspace_id = $1`, wid); n != 0 {
		t.Fatalf("unconfirmed orders granted AI usage %d times", n)
	}
	if notify("alipay", "36.13") != "success" || notify("alipay", "36.13") != "success" {
		t.Fatal("confirmed payment or repeated notification was refused")
	}
	if _, err := e.d.DB.Pool.Exec(t.Context(), `UPDATE domestic_billing_orders SET expires_at = now() - interval '1 minute' WHERE id = $1`, wxID); err != nil {
		t.Fatal(err)
	}
	markPaid(wxID, "wxpay")
	expect(t, owner.do("POST", orderPath+"/"+wxID+"/check", nil), 200, "")
	b := owner.do("GET", "/v1/billing", nil)
	if b.str("plan") != "free" || b.num("ai", "purchased_usd") != 15.01 {
		t.Fatalf("both purchases must add AI balance without changing the plan: %s", b.Raw)
	}
	if n := e.count(`SELECT count(*) FROM ai_balance_grants WHERE workspace_id = $1 AND source = 'epay_top_up'`, wid); n != 2 {
		t.Fatalf("expected exactly two top-up grants, got %d", n)
	}
	if n := e.count(`SELECT count(*) FROM domestic_billing_terms WHERE workspace_id = $1`, wid); n != 0 {
		t.Fatal("top-up settlement must leave the subscription terms independent")
	}
	page, err := billing.ListPaymentOrders(t.Context(), e.d, "", "epay", "paid", 20)
	if err != nil {
		t.Fatal(err)
	}
	for _, order := range page.Data {
		if order.ID == aliID && order.Kind == "top_up" && order.AIUSD == 5.01 && order.PayType == "alipay" && order.Currency == "CNY" && order.AmountMinor == 3613 && !order.Refundable {
			return
		}
	}
	t.Fatal("the paid Alipay top-up was missing from order management")
}
