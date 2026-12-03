package billing_test

import (
	"context"
	"crypto"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"slices"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/billing"
	"github.com/useopendesk/opendesk/internal/config"
)

func TestDomesticPayments(t *testing.T) {
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	var keyMaterial [24]byte
	if _, err := rand.Read(keyMaterial[:]); err != nil {
		t.Fatal(err)
	}
	v3Key := base64.RawURLEncoding.EncodeToString(keyMaterial[:])
	const wxPublicKeyID = "PUB_KEY_ID_0111111111111"
	e := newEnvWithConfig(t, false, func(cfg *config.Config) {
		cfg.DomesticPayments = config.DomesticPaymentsConfig{
			Alipay: &config.AlipayConfig{AppID: "the-app", SellerID: "the-seller", PrivateKey: key, PublicKey: &key.PublicKey},
			Wechat: &config.WechatPayConfig{AppID: "wx-app", MerchantID: "wx-merchant", Serial: "test-serial", APIv3Key: v3Key,
				PrivateKey: key, PublicKey: &key.PublicKey, PublicKeyID: wxPublicKeyID},
			Prices: []config.DomesticPrice{{Plan: "pro", Interval: "month", Fen: 9900}, {Plan: "premium", Interval: "year", Fen: 15000}},
		}
	})
	owner := e.signup("domestic")
	wid := owner.newWorkspace("Domestic billing")
	referrer := e.signup("domestic-referrer").newWorkspace("Referrer")
	campaign, link := uuid.New(), uuid.New()
	ctx := context.Background()
	if _, err := e.d.DB.Pool.Exec(ctx, `INSERT INTO growth_campaigns(id, name, reward_bps, enabled)
		VALUES($1,'Domestic test',2000,true)`, campaign); err != nil {
		t.Fatal(err)
	}
	if _, err := e.d.DB.Pool.Exec(ctx, `INSERT INTO growth_referral_links(id, campaign_id, referrer_workspace_id)
		VALUES($1,$2,$3)`, link, campaign, referrer); err != nil {
		t.Fatal(err)
	}
	if _, err := e.d.DB.Pool.Exec(ctx, `INSERT INTO growth_attributions(buyer_workspace_id, link_id, reward_bps, stripe_promotion_code)
		VALUES($1,$2,2000,'')`, wid, link); err != nil {
		t.Fatal(err)
	}
	b := owner.do("GET", "/v1/billing", nil)
	expect(t, b, 200, "")
	if b.str("plan") != "free" || b.Body["stripe_enabled"] != false {
		t.Fatalf("domestic-only billing: %s", b.Raw)
	}
	expect(t, owner.do("POST", "/v1/billing/checkout", nil), 404, "billing_disabled")
	offer := owner.do("POST", "/v1/billing/domestic/orders", map[string]any{"provider": "alipay", "plan": "pro", "interval": "month"})
	expect(t, offer, 200, "")
	alipayID := offer.str("id")
	u, err := url.Parse(offer.str("checkout_url"))
	if err != nil || len(alipayID) != 32 || u.Host != "openapi.alipay.com" {
		t.Fatalf("checkout: %s", offer.Raw)
	}
	params := u.Query()
	wantNotify := "http://api.test/v1/billing/domestic/alipay/webhook"
	if params.Get("method") != "alipay.trade.page.pay" || params.Get("notify_url") != wantNotify {
		t.Fatalf("checkout settings: %q %q", params.Get("method"), params.Get("notify_url"))
	}
	verify := sha256.Sum256([]byte(alipayMessage(params, false)))
	sign, err := base64.StdEncoding.DecodeString(params.Get("sign"))
	if err != nil || rsa.VerifyPKCS1v15(&key.PublicKey, crypto.SHA256, verify[:], sign) != nil {
		t.Fatal("Alipay checkout signature does not validate")
	}
	notify := func(fee, seller string, tamper bool) resp {
		values := url.Values{
			"app_id": {"the-app"}, "seller_id": {seller}, "trade_no": {"trade-" + alipayID}, "out_trade_no": {alipayID},
			"trade_status": {"TRADE_SUCCESS"}, "total_amount": {fee}, "sign_type": {"RSA2"},
		}
		values.Set("sign", domesticSign(t, key, alipayMessage(values, true)))
		if tamper {
			values.Set("total_amount", "99.00")
		}
		req, err := http.NewRequest("POST", e.srv.URL+"/v1/billing/domestic/alipay/webhook", strings.NewReader(values.Encode()))
		if err != nil {
			t.Fatal(err)
		}
		req.Header.Set("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
		return e.send(req)
	}
	for _, malformed := range []resp{notify("98.00", "the-seller", false), notify("99.00", "another-seller", false), notify("98.00", "the-seller", true)} {
		if got := string(malformed.Raw); got != "failure" {
			t.Errorf("invalid notify: %d %s", malformed.Status, got)
		}
	}
	for range 2 {
		if got := notify("99.00", "the-seller", false); got.Status != 200 || string(got.Raw) != "success" {
			t.Fatalf("valid notify: %d %s", got.Status, got.Raw)
		}
	}
	if n := e.count(`SELECT count(*) FROM audit_logs WHERE workspace_id = $1 AND action = 'billing.prepaid_purchased'`, wid); n != 1 {
		t.Fatalf("duplicate Alipay term: audit count %d", n)
	}
	if b := owner.do("GET", "/v1/billing", nil); b.str("plan") != "pro" || b.num("ai", "monthly_usd") != 10 {
		t.Fatalf("prepaid Pro not activated: %s", b.Raw)
	}

	wxID := strings.ReplaceAll(wid.String(), "-", "")
	_, err = e.d.DB.Pool.Exec(context.Background(), `INSERT INTO domestic_billing_orders
		(id, workspace_id, provider, plan, term_months, amount_fen, expires_at)
		VALUES($1,$2,'wechat_pay','premium',12,15000,now()+interval '15 minutes')`, wxID, wid)
	if err != nil {
		t.Fatal(err)
	}
	gcmCipher, err := aes.NewCipher([]byte(v3Key))
	if err != nil {
		t.Fatal(err)
	}
	gcm, err := cipher.NewGCM(gcmCipher)
	if err != nil {
		t.Fatal(err)
	}
	notifyWX := func(fen int64) resp {
		transaction, _ := json.Marshal(map[string]any{
			"appid": "wx-app", "mchid": "wx-merchant", "out_trade_no": wxID, "transaction_id": "trade-" + wxID,
			"trade_type": "NATIVE", "trade_state": "SUCCESS", "amount": map[string]any{"total": fen, "currency": "CNY"},
		})
		nonce, aad := "123456789abc", "transaction"
		resource := map[string]string{"algorithm": "AEAD_AES_256_GCM", "nonce": nonce,
			"associated_data": aad, "original_type": "transaction",
			"ciphertext": base64.StdEncoding.EncodeToString(gcm.Seal(nil, []byte(nonce), transaction, []byte(aad)))}
		payload, _ := json.Marshal(map[string]any{"event_type": "TRANSACTION.SUCCESS", "resource_type": "encrypt-resource", "resource": resource})
		req, err := http.NewRequest("POST", e.srv.URL+"/v1/billing/domestic/wechat-pay/webhook", strings.NewReader(string(payload)))
		if err != nil {
			t.Fatal(err)
		}
		now := strconv.FormatInt(time.Now().Unix(), 10)
		req.Header.Set("Wechatpay-Timestamp", now)
		req.Header.Set("Wechatpay-Nonce", nonce)
		req.Header.Set("Wechatpay-Serial", wxPublicKeyID)
		req.Header.Set("Wechatpay-Signature", domesticSign(t, key, fmt.Sprintf("%s\n%s\n%s\n", now, nonce, payload)))
		return e.send(req)
	}
	expect(t, notifyWX(14900), 400, "")
	expect(t, notifyWX(15000), 204, "")
	expect(t, notifyWX(15000), 204, "")
	b = owner.do("GET", "/v1/billing", nil)
	if b.str("plan") != "premium" || b.num("ai", "monthly_usd") != 15 {
		t.Fatalf("signed WeChat callback did not activate Premium: %s", b.Raw)
	}
	if n := e.count(`SELECT count(*) FROM audit_logs WHERE workspace_id = $1 AND action = 'billing.prepaid_purchased'`, wid); n != 2 {
		t.Fatalf("dedup audit count %d", n)
	}

	var rewardCents int64
	var currency, recordedID string
	if err := e.d.DB.Pool.QueryRow(ctx, `SELECT reward_minor, currency, payment_id FROM growth_rewards
		WHERE buyer_workspace_id = $1 AND referrer_workspace_id = $2`, wid, referrer).
		Scan(&rewardCents, &currency, &recordedID); err != nil {
		t.Fatal(err)
	}
	if rewardCents != 1980 || currency != "CNY" || recordedID != alipayID {
		t.Fatalf("expected first confirmed order to earn CNY 19.80, got %d %s order %s", rewardCents, currency, recordedID)
	}

	otherOwner := e.signup("elsewhere")
	otherOwner.newWorkspace("Another workspace")
	expect(t, otherOwner.do("POST", "/v1/billing/domestic/orders/"+alipayID+"/check", nil), 404, "payment_not_found")
}

func alipayMessage(values url.Values, callback bool) string {
	var pairs []string
	for field, vs := range values {
		if field != "sign" && !(callback && field == "sign_type") && vs[0] != "" {
			pairs = append(pairs, field+"="+vs[0])
		}
	}
	slices.Sort(pairs)
	return strings.Join(pairs, "&")
}

func domesticSign(t *testing.T, key *rsa.PrivateKey, message string) string {
	t.Helper()
	digest := sha256.Sum256([]byte(message))
	sig, err := rsa.SignPKCS1v15(rand.Reader, key, crypto.SHA256, digest[:])
	if err != nil {
		t.Fatal(err)
	}
	return base64.StdEncoding.EncodeToString(sig)
}

func TestDomesticAndStripeCheckoutReservations(t *testing.T) {
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	var alipayPaid atomic.Bool
	billing.SetDomesticTransport(domesticTestTransport(func(req *http.Request) (*http.Response, error) {
		if req.Method != http.MethodPost || req.URL.Host != "openapi.alipay.com" {
			return nil, fmt.Errorf("unexpected domestic request")
		}
		if err := req.ParseForm(); err != nil {
			return nil, err
		}
		var biz struct {
			OrderID string `json:"out_trade_no"`
		}
		if err := json.Unmarshal([]byte(req.PostForm.Get("biz_content")), &biz); err != nil {
			return nil, err
		}
		if req.PostForm.Get("method") != "alipay.trade.query" {
			return nil, fmt.Errorf("unexpected Alipay command")
		}
		status := "TRADE_CLOSED"
		if alipayPaid.Load() {
			status = "TRADE_SUCCESS"
		}
		content, err := json.Marshal(map[string]string{"code": "10000", "out_trade_no": biz.OrderID, "trade_status": status,
			"trade_no": "trade-" + biz.OrderID, "total_amount": "99.00"})
		if err != nil {
			return nil, err
		}
		response := fmt.Sprintf(`{"alipay_trade_query_response":%s,"sign":%q}`, content, domesticSign(t, key, string(content)))
		return &http.Response{StatusCode: 200, Body: io.NopCloser(strings.NewReader(response)), Header: http.Header{}}, nil
	}))
	t.Cleanup(func() { billing.SetDomesticTransport(nil) })
	e := newEnvWithConfig(t, true, func(cfg *config.Config) {
		cfg.DomesticPayments = config.DomesticPaymentsConfig{
			Alipay: &config.AlipayConfig{AppID: "alipay-app", SellerID: "alipay-seller", PrivateKey: key, PublicKey: &key.PublicKey},
			Prices: []config.DomesticPrice{{Plan: "pro", Interval: "month", Fen: 9900}},
		}
	})
	owner := e.signup("bothpayments")
	wid := owner.newWorkspace("Both payment routes")
	ctx := context.Background()
	stripeStart := func() resp { return owner.do("POST", "/v1/billing/checkout", map[string]any{"interval": "month"}) }
	alipayStart := func() resp {
		return owner.do("POST", "/v1/billing/domestic/orders", map[string]any{"provider": "alipay", "plan": "pro", "interval": "month"})
	}

	first := alipayStart()
	expect(t, first, 200, "")
	expect(t, stripeStart(), 409, "domestic_billing_active")
	expect(t, alipayStart(), 409, "billing_checkout_pending")
	_, err = e.d.DB.Pool.Exec(ctx, `UPDATE domestic_billing_orders SET expires_at = now() WHERE workspace_id = $1`, wid)
	if err != nil {
		t.Fatal(err)
	}
	e.fake.mu.Lock()
	e.fake.failCheckoutOnce = true
	e.fake.mu.Unlock()
	expect(t, stripeStart(), 502, "billing_unavailable")
	expect(t, alipayStart(), 409, "billing_checkout_pending")
	first = stripeStart()
	expect(t, first, 200, "")
	reuse := stripeStart()
	expect(t, reuse, 200, "")
	if first.str("url") != reuse.str("url") {
		t.Errorf("pending Stripe session was not reused: %s and %s", first.Raw, reuse.Raw)
	}
	expect(t, alipayStart(), 409, "billing_checkout_pending")
	_, err = e.d.DB.Pool.Exec(ctx, `UPDATE billing_checkout_reservations SET expires_at = now() WHERE workspace_id = $1`, wid)
	if err != nil {
		t.Fatal(err)
	}
	sessionID := e.scalar(`SELECT session_id FROM billing_checkout_reservations WHERE workspace_id = $1`, wid).(string)
	e.fake.mu.Lock()
	sessions := len(e.fake.sessions)
	e.fake.checkouts[sessionID]["status"] = "complete"
	e.fake.checkouts[sessionID]["payment_status"] = "paid"
	e.fake.mu.Unlock()
	if sessions != 1 {
		t.Fatal("retry created a second Stripe session")
	}
	expect(t, alipayStart(), 409, "billing_checkout_pending")

	customerID := e.scalar(`SELECT stripe_customer_id FROM subscriptions WHERE workspace_id = $1`, wid).(string)
	sub := e.fake.addSub(customerID, wid.String(), 1)
	expect(t, e.event("mixed_checkout", "checkout.session.completed", map[string]any{
		"id": sessionID, "object": "checkout.session", "mode": "subscription", "payment_status": "paid",
		"customer": customerID, "subscription": sub.ID, "client_reference_id": wid.String(),
	}), 200, "")
	if n := e.count(`SELECT count(*) FROM billing_checkout_reservations WHERE workspace_id = $1`, wid); n != 0 {
		t.Fatal("verified Stripe completion left a stale reservation")
	}
	expect(t, alipayStart(), 409, "stripe_subscription_active")
	e.fake.setStatus(sub.ID, "canceled")
	canceled := e.fake.sub(sub.ID)
	expect(t, e.event("mixed_cancel", "customer.subscription.deleted", canceled.json()), 200, "")

	late := alipayStart()
	expect(t, late, 200, "")
	_, err = e.d.DB.Pool.Exec(ctx, `UPDATE domestic_billing_orders SET expires_at = now() WHERE id = $1`, late.str("id"))
	if err != nil {
		t.Fatal(err)
	}
	alipayPaid.Store(true)
	expect(t, stripeStart(), 409, "domestic_billing_active")
	if n := e.count(`SELECT count(*) FROM domestic_billing_orders WHERE id = $1 AND paid_at IS NOT NULL`, late.str("id")); n != 1 {
		t.Fatal("Stripe checkout did not reconcile a late domestic payment")
	}

	_, err = e.d.DB.Pool.Exec(ctx, `UPDATE domestic_billing_terms SET expires_at = now() WHERE workspace_id = $1`, wid)
	if err != nil {
		t.Fatal(err)
	}
	_, err = e.d.DB.Pool.Exec(ctx, `INSERT INTO domestic_billing_terms(workspace_id, plan, expires_at)
		VALUES($1,'premium',now()+interval '1 month')`, wid)
	if err != nil {
		t.Fatal(err)
	}
	expect(t, stripeStart(), 409, "domestic_billing_active")
	expect(t, alipayStart(), 409, "prepaid_plan_active")
}

type domesticTestTransport func(*http.Request) (*http.Response, error)

func (f domesticTestTransport) RoundTrip(req *http.Request) (*http.Response, error) { return f(req) }

func TestPendingMerchantCutoverKeepsOldCheckoutFromCreatingNewReferences(t *testing.T) {
	key, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	e := newEnvWithConfig(t, true, func(cfg *config.Config) {
		cfg.DomesticPayments = config.DomesticPaymentsConfig{
			Alipay: &config.AlipayConfig{AppID: "alipay-app", SellerID: "current-seller", PrivateKey: key, PublicKey: &key.PublicKey},
			Prices: []config.DomesticPrice{{Plan: "pro", Interval: "month", Fen: 9900}},
		}
	})
	owner := e.signup("pending-cutover")
	wid := owner.newWorkspace("Pending payment cutover")
	ctx := context.Background()

	// This process still uses revision 0. Another instance operator has saved a
	// revision that disables Stripe and moves prepaid orders to another seller.
	draft := billing.PlatformBillingSettings{Alipay: billing.PlatformAlipaySettings{
		Enabled: true, AppID: "alipay-app", SellerID: "new-seller",
	}}
	enc, err := e.d.Box.SealJSON(draft)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := e.d.DB.Pool.Exec(ctx, `INSERT INTO platform_billing_settings(id, revision, ciphertext) VALUES(1,1,$1)`, enc); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() {
		if _, err := e.d.DB.Pool.Exec(ctx, `DELETE FROM platform_billing_settings WHERE id = 1`); err != nil {
			t.Error(err)
		}
	})
	expect(t, owner.do("POST", "/v1/billing/checkout", nil), 409, "billing_configuration_pending")
	expect(t, owner.do("POST", "/v1/billing/payment-method", nil), 409, "billing_configuration_pending")
	expect(t, owner.do("POST", "/v1/billing/domestic/orders", map[string]any{
		"provider": "alipay", "plan": "pro", "interval": "month",
	}), 409, "billing_configuration_pending")
	e.fake.mu.Lock()
	stripeHandles := len(e.fake.customers) + len(e.fake.sessions)
	e.fake.mu.Unlock()
	if stripeHandles != 0 || e.count(`SELECT count(*) FROM domestic_billing_orders WHERE workspace_id = $1`, wid) != 0 {
		t.Fatal("a stale checkout created a provider reference after the cutover was saved")
	}
}
