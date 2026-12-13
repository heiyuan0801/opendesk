package admin

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/useopendesk/opendesk/internal/billing"
	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/plan"
)

func TestPlatformBillingSettings(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	t.Cleanup(func() {
		for _, table := range []string{"platform_billing_settings", "platform_stripe_price_roles"} {
			if _, err := e.d.DB.Pool.Exec(ctx, "DELETE FROM "+table); err != nil {
				t.Error(err)
			}
		}
	})
	const path = "/v1/admin/platform-billing"
	const key = "sk_test_platform_settings"
	const hook = "whsec_platform_fixture"
	const epayKey = "synthetic-epay-platform-settings"
	var providerReads atomic.Int32
	var rejectRequests atomic.Bool
	stripe := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		providerReads.Add(1)
		if r.Method != http.MethodGet || r.Header.Get("Authorization") != "Bearer "+key {
			t.Errorf("invalid Stripe verification request %s %s", r.Method, r.URL.Path)
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		if rejectRequests.Load() {
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		id := strings.TrimPrefix(r.URL.Path, "/v1/prices/")
		interval := "month"
		if id == "price_annual" {
			interval = "year"
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"object": "price", "id": id, "active": true, "currency": "usd", "unit_amount": 1800,
			"recurring": map[string]any{"interval": interval, "interval_count": 1, "usage_type": "licensed"},
		})
	}))
	defer stripe.Close()
	e.d.Cfg.StripeSecretKey = ""
	e.d.Cfg.APIURL = "https://api.example.test"
	e.d.Cfg.StripeAPIURL = stripe.URL
	e.d.Cfg.BillingPlanCatalog = `{"free":{"max_members":17}}`
	super := e.signInAs(t, RoleSuper)
	viewer := e.signInAs(t, RoleViewer)
	want(t, "unauthenticated billing settings", e.client(panelOrigin).do("GET", path, nil), 401)
	want(t, "viewer billing settings", viewer.do("GET", path, nil), 403)

	start := super.do("GET", path, nil)
	want(t, "deployment defaults", start, 200)
	var view billing.PlatformBillingView
	if err := json.Unmarshal(start.Raw, &view); err != nil || view.Revision != 0 ||
		view.Settings.Catalog["free"].MaxMembers == nil || *view.Settings.Catalog["free"].MaxMembers != 17 {
		t.Fatalf("settings did not load environment fallback: %s", start.Raw)
	}
	settings := view.Settings
	settings.Stripe = billing.PlatformStripeSettings{Enabled: true, SecretKey: key, WebhookSecret: hook, ProMonth: "price_annual"}
	update := billing.PlatformBillingUpdate{Revision: 0, Settings: settings}
	want(t, "bad Stripe interval", super.do("PUT", path, update), 422)
	settings.Stripe.ProMonth = "price_monthly"
	settings.Stripe.ProYear = "price_annual"
	settings.CNYPrices.PremiumMonth = 19900
	settings.EPay = &billing.PlatformEPaySettings{Enabled: true, GatewayURL: stripe.URL + "/epay/submit.php", MerchantID: "1001",
		Key: epayKey, PayType: "wxpay", TopUp: &config.EPayTopUpConfig{Alipay: true, WeChat: true}}
	update.Settings = settings
	want(t, "EPay top-up methods need a price", super.do("PUT", path, update), 422)
	settings.EPay.TopUp.CNYFenPerUSD = 721
	want(t, "viewer cannot save", viewer.do("PUT", path, update), 403)
	saved := super.do("PUT", path, update)
	want(t, "save billing draft", saved, 200)
	view = billing.PlatformBillingView{}
	if err := json.Unmarshal(saved.Raw, &view); err != nil {
		t.Fatal(err)
	}
	if view.Revision != 1 || view.ActiveRevision != 0 || view.BillingEnabled || !view.CredentialStatus["stripe_secret_key"] ||
		!view.CredentialStatus["stripe_webhook_secret"] || view.Settings.Stripe.SecretKey != "" || view.Settings.Stripe.WebhookSecret != "" ||
		view.Settings.EPay == nil || view.Settings.EPay.GatewayURL != stripe.URL+"/epay" || !view.CredentialStatus["epay_merchant_key"] ||
		view.Settings.EPay.Key != "" || view.Settings.EPay.TopUp == nil || *view.Settings.EPay.TopUp != *settings.EPay.TopUp ||
		view.WebhookURLs["epay"] != "https://api.example.test/v1/billing/domestic/epay/webhook" {
		t.Fatalf("invalid saved view: %s", saved.Raw)
	}
	var stored []byte
	if err := e.d.DB.Pool.QueryRow(ctx, `SELECT ciphertext FROM platform_billing_settings WHERE id = 1`).Scan(&stored); err != nil {
		t.Fatal(err)
	}
	if len(stored) == 0 || bytes.Contains(stored, []byte(key)) || bytes.Contains(stored, []byte(hook)) || bytes.Contains(stored, []byte(epayKey)) {
		t.Fatal("provider credentials were not encrypted")
	}
	want(t, "reject outdated revision", super.do("PUT", path, update), 409)

	// Catalog-only updates keep credentials and work when Stripe is unavailable.
	rejectRequests.Store(true)
	verified := providerReads.Load()
	n := 9
	view.Settings.Catalog["free"] = plan.CatalogOverride{MaxMembers: &n}
	view.Settings.EPay.TopUp = nil // An older client can still edit EPay and plans.
	view.Settings.CNYPrices = billing.PlatformCNYPrices{}
	saved = super.do("PUT", path, billing.PlatformBillingUpdate{Revision: 1, Settings: view.Settings})
	want(t, "save only the plan while Stripe is unavailable", saved, 200)
	if providerReads.Load() != verified || bytes.Contains(saved.Raw, []byte(key)) || bytes.Contains(saved.Raw, []byte(hook)) {
		t.Fatal("catalog-only save contacted Stripe or disclosed credentials")
	}
	active := *e.d.Cfg
	if err := billing.ApplyPlatformSettings(ctx, &active, e.d.DB.Pool, e.d.Box); err != nil {
		t.Fatal(err)
	}
	if active.PlatformBillingRevision != 2 || !active.BillingEnabled() ||
		active.StripePricePro != "price_monthly" || active.StripePriceProYear != "price_annual" ||
		active.StripeSecretKey != key || active.StripeWebhookSecret != hook ||
		len(active.DomesticPayments.Prices) != 0 || !active.DomesticPaymentsEnabled() || active.DomesticPayments.EPay == nil ||
		active.DomesticPayments.EPay.Key != epayKey || active.DomesticPayments.EPay.PayType != "wxpay" ||
		active.DomesticPayments.EPay.TopUp != *settings.EPay.TopUp {
		t.Fatal("boot did not atomically load billing settings")
	}
	view.Settings.EPay = &billing.PlatformEPaySettings{Enabled: true, GatewayURL: stripe.URL + "/different", MerchantID: "1001", PayType: "wxpay"}
	want(t, "changing the gateway requires a new EPay key", super.do("PUT", path, billing.PlatformBillingUpdate{Revision: 2, Settings: view.Settings}), 422)
	plans := plan.New(true, 1)
	if err := plans.ConfigureCatalog(active.BillingPlanCatalog); err != nil || plans.Offers()["free"].MaxMembers != n {
		t.Fatal("the saved plan limits did not reach enforcement")
	}
	audit := super.do("GET", "/v1/admin/audit?target_id=platform-billing&limit=20", nil)
	if !bytes.Contains(audit.Raw, []byte("platform_billing.updated")) ||
		bytes.Contains(audit.Raw, []byte(key)) || bytes.Contains(audit.Raw, []byte(hook)) {
		t.Fatal("save did not record a redacted audit event")
	}

	resp, err := http.Get(e.srv.URL + "/v1/openapi.json")
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	spec, err := io.ReadAll(resp.Body)
	if err != nil || bytes.Contains(spec, []byte(path)) {
		t.Fatal("admin billing endpoint must stay out of the public OpenAPI spec")
	}
}
