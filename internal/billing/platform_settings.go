package billing

import (
	"context"
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"math"
	"net/http"
	"net/url"
	"regexp"
	"slices"
	"strings"
	"time"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/netsafe"
	"github.com/useopendesk/opendesk/internal/plan"
)

type PlatformStripeSettings struct {
	Enabled       bool   `json:"enabled"`
	SecretKey     string `json:"secret_key,omitempty" writeOnly:"true"`
	WebhookSecret string `json:"webhook_secret,omitempty" writeOnly:"true"`
	ProMonth      string `json:"pro_month" maxLength:"128"`
	ProYear       string `json:"pro_year" maxLength:"128"`
	PremiumMonth  string `json:"premium_month" maxLength:"128"`
	PremiumYear   string `json:"premium_year" maxLength:"128"`
	TopUp         string `json:"top_up" maxLength:"128"`
	TrialDays     int    `json:"trial_days,omitempty" minimum:"0" maximum:"730" doc:"Number of free trial days for eligible Stripe subscriptions; zero disables trials"`
}
type PlatformWeChatSettings struct {
	Enabled     bool   `json:"enabled"`
	AppID       string `json:"app_id" maxLength:"128"`
	MerchantID  string `json:"merchant_id" maxLength:"128"`
	Serial      string `json:"serial" maxLength:"128"`
	PrivateKey  string `json:"private_key,omitempty" writeOnly:"true"`
	APIv3Key    string `json:"api_v3_key,omitempty" writeOnly:"true"`
	PublicKeyID string `json:"public_key_id" maxLength:"128"`
	PublicKey   string `json:"public_key,omitempty" writeOnly:"true"`
}
type PlatformAlipaySettings struct {
	Enabled    bool   `json:"enabled"`
	AppID      string `json:"app_id" maxLength:"128"`
	SellerID   string `json:"seller_id" maxLength:"128"`
	PrivateKey string `json:"private_key,omitempty" writeOnly:"true"`
	PublicKey  string `json:"public_key,omitempty" writeOnly:"true"`
	Sandbox    bool   `json:"sandbox"`
}

type PlatformEPaySettings struct {
	Enabled    bool                    `json:"enabled"`
	GatewayURL string                  `json:"gateway_url" maxLength:"2000"`
	MerchantID string                  `json:"merchant_id" maxLength:"32"`
	Key        string                  `json:"merchant_key,omitempty" maxLength:"512" writeOnly:"true"`
	PayType    string                  `json:"pay_type,omitempty" enum:"alipay,wxpay,qqpay"`
	TopUp      *config.EPayTopUpConfig `json:"top_up,omitempty"`
}
type PlatformCNYPrices struct {
	ProMonth     int64 `json:"pro_month"`
	ProYear      int64 `json:"pro_year"`
	PremiumMonth int64 `json:"premium_month"`
	PremiumYear  int64 `json:"premium_year"`
}

// PlatformBillingSettings is the operator input. Omitted credentials keep the saved values.
type PlatformBillingSettings struct {
	Stripe    PlatformStripeSettings          `json:"stripe"`
	WeChat    PlatformWeChatSettings          `json:"wechat"`
	Alipay    PlatformAlipaySettings          `json:"alipay"`
	EPay      *PlatformEPaySettings           `json:"epay,omitempty"`
	CNYPrices PlatformCNYPrices               `json:"cny_prices"`
	Catalog   map[string]plan.CatalogOverride `json:"catalog"`
}

func (s PlatformBillingSettings) epaySettings() PlatformEPaySettings {
	if s.EPay == nil {
		return PlatformEPaySettings{PayType: "alipay"}
	}
	return *s.EPay
}

type PlatformBillingUpdate struct {
	Revision int64                   `json:"revision" minimum:"0"`
	Settings PlatformBillingSettings `json:"settings"`
}

type platformBillingSnapshot struct {
	PlatformBillingSettings
	PreviousStripeWebhook string    `json:"previous_stripe_webhook,omitempty"`
	PreviousStripeUntil   time.Time `json:"previous_stripe_until,omitempty"`
}

type PlatformBillingView struct {
	Revision         int64                   `json:"revision"`
	ActiveRevision   int64                   `json:"active_revision"`
	BillingEnabled   bool                    `json:"billing_enabled"`
	ActiveProviders  []string                `json:"active_providers"`
	Settings         PlatformBillingSettings `json:"settings"`
	CredentialStatus map[string]bool         `json:"credential_status"`
	DefaultCatalog   map[string]plan.Offer   `json:"default_catalog"`
	WebhookURLs      map[string]string       `json:"webhook_urls"`
}

func snapshotFromConfig(cfg *config.Config) (platformBillingSnapshot, error) {
	out := platformBillingSnapshot{PlatformBillingSettings: PlatformBillingSettings{
		Stripe: PlatformStripeSettings{Enabled: cfg.StripeSecretKey != "", SecretKey: cfg.StripeSecretKey, WebhookSecret: cfg.StripeWebhookSecret,
			ProMonth: cfg.StripePricePro, ProYear: cfg.StripePriceProYear, PremiumMonth: cfg.StripePricePremium,
			PremiumYear: cfg.StripePricePremiumYear, TopUp: cfg.StripePriceTopUp, TrialDays: cfg.StripeTrialDays},
		Catalog: map[string]plan.CatalogOverride{},
	}, PreviousStripeWebhook: cfg.StripePreviousWebhookSecret, PreviousStripeUntil: cfg.StripePreviousWebhookUntil}
	if cfg.BillingPlanCatalog != "" {
		if err := json.Unmarshal([]byte(cfg.BillingPlanCatalog), &out.Catalog); err != nil {
			return out, errors.New("invalid deployment billing catalog")
		}
	}
	domestic := cfg.DomesticPayments
	if c := domestic.Wechat; c != nil {
		out.WeChat = PlatformWeChatSettings{Enabled: true, AppID: c.AppID, MerchantID: c.MerchantID, Serial: c.Serial, APIv3Key: c.APIv3Key,
			PrivateKey: encodePrivate(c.PrivateKey), PublicKeyID: c.PublicKeyID, PublicKey: encodePublic(c.PublicKey)}
	}
	if c := domestic.Alipay; c != nil {
		out.Alipay = PlatformAlipaySettings{Enabled: true, AppID: c.AppID, SellerID: c.SellerID, PrivateKey: encodePrivate(c.PrivateKey),
			PublicKey: encodePublic(c.PublicKey), Sandbox: c.Sandbox}
	}
	if c := domestic.EPay; c != nil {
		topUp := c.TopUp
		out.EPay = &PlatformEPaySettings{Enabled: true, GatewayURL: c.GatewayURL, MerchantID: c.MerchantID, Key: c.Key, PayType: c.PayType, TopUp: &topUp}
	}
	for _, p := range domestic.Prices {
		switch p.Plan + "_" + p.Interval {
		case "pro_month":
			out.CNYPrices.ProMonth = p.Fen
		case "pro_year":
			out.CNYPrices.ProYear = p.Fen
		case "premium_month":
			out.CNYPrices.PremiumMonth = p.Fen
		case "premium_year":
			out.CNYPrices.PremiumYear = p.Fen
		}
	}
	return out, nil
}

func encodePrivate(key *rsa.PrivateKey) string {
	if key == nil {
		return ""
	}
	return base64.StdEncoding.EncodeToString(x509.MarshalPKCS1PrivateKey(key))
}

func encodePublic(key *rsa.PublicKey) string {
	if key == nil {
		return ""
	}
	return base64.StdEncoding.EncodeToString(x509.MarshalPKCS1PublicKey(key))
}

func loadPlatformBilling(ctx context.Context, q db.Querier, box *crypto.Box, cfg *config.Config) (platformBillingSnapshot, int64, error) {
	var revision int64
	var enc []byte
	err := q.QueryRow(ctx, `SELECT revision, ciphertext FROM platform_billing_settings WHERE id = 1`).Scan(&revision, &enc)
	if db.IsNotFound(err) {
		prior, err := snapshotFromConfig(cfg)
		return prior, 0, err
	}
	if err != nil {
		return platformBillingSnapshot{}, 0, err
	}
	var snapshot platformBillingSnapshot
	if err := box.OpenJSON(enc, &snapshot); err != nil {
		return platformBillingSnapshot{}, 0, errors.New("cannot decrypt platform billing settings")
	}
	if snapshot.Catalog == nil {
		snapshot.Catalog = map[string]plan.CatalogOverride{}
	}
	return snapshot, revision, nil
}

// ApplyPlatformSettings resolves the saved revision before the API and worker construct
// their Stripe clients, payment gateways and entitlement service.
func ApplyPlatformSettings(ctx context.Context, cfg *config.Config, q db.Querier, box *crypto.Box) error {
	snapshot, revision, err := loadPlatformBilling(ctx, q, box, cfg)
	if err != nil || revision == 0 {
		return err
	}
	updated, err := snapshot.runtimeConfig(cfg)
	if err != nil {
		return err
	}
	updated.PlatformBillingRevision = revision
	if cfg.BillingEnabled() != updated.BillingEnabled() {
		if err := updated.RefreshBillingNotificationPacing(); err != nil {
			return err
		}
	}
	*cfg = updated
	return nil
}

func ReadPlatformSettings(ctx context.Context, d *deps.Deps) (PlatformBillingView, error) {
	snapshot, revision, err := loadPlatformBilling(ctx, d.DB.Pool, d.Box, d.Cfg)
	if err != nil {
		return PlatformBillingView{}, err
	}
	return platformBillingView(d.Cfg, snapshot, revision), nil
}

func platformBillingView(cfg *config.Config, snapshot platformBillingSnapshot, revision int64) PlatformBillingView {
	settings := snapshot.PlatformBillingSettings
	e := settings.epaySettings()
	if e.TopUp == nil {
		e.TopUp = &config.EPayTopUpConfig{}
	}
	settings.EPay = &e
	status := map[string]bool{}
	for key, field := range settings.secretFields() {
		status[key] = *field != ""
		*field = ""
	}
	active := []string{}
	if cfg.StripeSecretKey != "" {
		active = append(active, "stripe")
	}
	if cfg.DomesticPayments.Wechat != nil {
		active = append(active, "wechat")
	}
	if cfg.DomesticPayments.Alipay != nil {
		active = append(active, "alipay")
	}
	if cfg.DomesticPayments.EPay != nil {
		active = append(active, epay)
	}
	api := strings.TrimRight(cfg.APIURL, "/")
	return PlatformBillingView{Revision: revision, ActiveRevision: cfg.PlatformBillingRevision, BillingEnabled: cfg.BillingEnabled(),
		ActiveProviders: active, Settings: settings, CredentialStatus: status, DefaultCatalog: plan.DefaultOffers(),
		WebhookURLs: map[string]string{"stripe": api + WebhookPath, "wechat": api + wechatHook, "alipay": api + alipayHook, epay: api + epayHook}}
}

func (s *PlatformBillingSettings) secretFields() map[string]*string {
	fields := map[string]*string{
		"stripe_secret_key": &s.Stripe.SecretKey, "stripe_webhook_secret": &s.Stripe.WebhookSecret,
		"wechat_private_key": &s.WeChat.PrivateKey, "wechat_api_v3_key": &s.WeChat.APIv3Key, "wechat_public_key": &s.WeChat.PublicKey,
		"alipay_private_key": &s.Alipay.PrivateKey, "alipay_public_key": &s.Alipay.PublicKey,
	}
	if s.EPay != nil {
		fields["epay_merchant_key"] = &s.EPay.Key
	}
	return fields
}

func (s *PlatformBillingSettings) normalize() {
	for _, field := range []*string{
		&s.Stripe.SecretKey, &s.Stripe.WebhookSecret, &s.Stripe.ProMonth, &s.Stripe.ProYear, &s.Stripe.PremiumMonth, &s.Stripe.PremiumYear, &s.Stripe.TopUp,
		&s.WeChat.AppID, &s.WeChat.MerchantID, &s.WeChat.Serial, &s.WeChat.PrivateKey, &s.WeChat.APIv3Key, &s.WeChat.PublicKeyID, &s.WeChat.PublicKey,
		&s.Alipay.AppID, &s.Alipay.SellerID, &s.Alipay.PrivateKey, &s.Alipay.PublicKey,
	} {
		*field = strings.TrimSpace(*field)
	}
	if s.Catalog == nil {
		s.Catalog = map[string]plan.CatalogOverride{}
	}
	if e := s.EPay; e != nil {
		e.GatewayURL, e.MerchantID, e.Key = strings.TrimSpace(e.GatewayURL), strings.TrimSpace(e.MerchantID), strings.TrimSpace(e.Key)
		if e.PayType == "" {
			e.PayType = "alipay"
		}
	}
}

func (s PlatformStripeSettings) prices() map[string]string {
	return map[string]string{"pro_month": s.ProMonth, "pro_year": s.ProYear, "premium_month": s.PremiumMonth, "premium_year": s.PremiumYear, "top_up": s.TopUp}
}

var (
	stripePriceID       = regexp.MustCompile(`^price_[A-Za-z0-9_]+$`)
	stripeSecretKey     = regexp.MustCompile(`^(sk|rk)_(live|test)_[A-Za-z0-9_]{1,240}$`)
	stripeWebhookSecret = regexp.MustCompile(`^whsec_[A-Za-z0-9_]{1,248}$`)
)

func (s platformBillingSnapshot) runtimeConfig(fallback *config.Config) (config.Config, error) {
	cfg := *fallback
	raw, err := json.Marshal(s.Catalog)
	if err != nil {
		return cfg, httpx.Validation("The plan catalog contains an invalid value.")
	}
	if err := plan.New(false, 1).ConfigureCatalog(string(raw)); err != nil {
		return cfg, httpx.Validation(err.Error())
	}
	cfg.BillingPlanCatalog = string(raw)
	if s.Stripe.TrialDays < 0 || s.Stripe.TrialDays > maxStripeTrialDays {
		return cfg, httpx.Validation("Stripe trial length must be between 0 and 730 days.")
	}
	cfg.StripeTrialDays = s.Stripe.TrialDays
	cfg.StripeSecretKey, cfg.StripeWebhookSecret = "", ""
	cfg.StripePreviousWebhookSecret, cfg.StripePreviousWebhookUntil = "", time.Time{}
	cfg.StripePricePro, cfg.StripePriceProYear = s.Stripe.ProMonth, s.Stripe.ProYear
	cfg.StripePricePremium, cfg.StripePricePremiumYear, cfg.StripePriceTopUp = s.Stripe.PremiumMonth, s.Stripe.PremiumYear, s.Stripe.TopUp
	if s.Stripe.Enabled {
		if s.Stripe.SecretKey == "" || s.Stripe.WebhookSecret == "" || s.Stripe.ProMonth == "" {
			return cfg, httpx.Validation("Stripe requires a secret key, webhook signing secret and Pro monthly price.")
		}
		cfg.StripeSecretKey, cfg.StripeWebhookSecret = s.Stripe.SecretKey, s.Stripe.WebhookSecret
		cfg.StripePreviousWebhookSecret, cfg.StripePreviousWebhookUntil = s.PreviousStripeWebhook, s.PreviousStripeUntil
	}
	var prices []config.DomesticPrice
	for _, price := range []config.DomesticPrice{
		{Plan: plan.Pro, Interval: "month", Fen: s.CNYPrices.ProMonth}, {Plan: plan.Pro, Interval: "year", Fen: s.CNYPrices.ProYear},
		{Plan: plan.Premium, Interval: "month", Fen: s.CNYPrices.PremiumMonth}, {Plan: plan.Premium, Interval: "year", Fen: s.CNYPrices.PremiumYear},
	} {
		if price.Fen < 0 || price.Fen > math.MaxInt32 {
			return cfg, httpx.Validation("Prepaid amounts must be between 0 and 2147483647 CNY fen.")
		}
		if price.Fen != 0 {
			prices = append(prices, price)
		}
	}
	cfg.DomesticPayments = config.DomesticPaymentsConfig{Prices: prices}
	if s.WeChat.Enabled || s.Alipay.Enabled {
		if len(prices) == 0 {
			return cfg, httpx.Validation("Set at least one CNY prepaid price before enabling WeChat Pay or Alipay.")
		}
		api, err := url.Parse(cfg.APIURL)
		if err != nil || api.Scheme != "https" || api.Host == "" {
			return cfg, httpx.Validation("WeChat Pay and Alipay require an HTTPS API address for payment notifications.")
		}
	}
	if w := s.WeChat; w.Enabled {
		if slices.Contains([]string{w.AppID, w.MerchantID, w.Serial, w.PrivateKey, w.APIv3Key, w.PublicKeyID, w.PublicKey}, "") {
			return cfg, httpx.Validation("Complete all WeChat Pay merchant credentials.")
		}
		cfg.DomesticPayments.Wechat, err = config.ParseWechatPayConfig(w.AppID, w.MerchantID, w.Serial, w.PrivateKey, w.APIv3Key, w.PublicKeyID, w.PublicKey)
		if err != nil {
			return cfg, httpx.Validation(err.Error())
		}
	}
	if a := s.Alipay; a.Enabled {
		if slices.Contains([]string{a.AppID, a.SellerID, a.PrivateKey, a.PublicKey}, "") {
			return cfg, httpx.Validation("Complete all Alipay merchant credentials.")
		}
		cfg.DomesticPayments.Alipay, err = config.ParseAlipayConfig(a.AppID, a.SellerID, a.PrivateKey, a.PublicKey, a.Sandbox)
		if err != nil {
			return cfg, httpx.Validation(err.Error())
		}
	}
	e := s.epaySettings()
	var topUp config.EPayTopUpConfig
	if e.TopUp != nil {
		topUp = *e.TopUp
		if topUp.CNYFenPerUSD < 0 || topUp.CNYFenPerUSD > config.MaxEPayTopUpFenPerUSD {
			return cfg, httpx.Validation("Enter a valid EPay AI top-up price in CNY fen per US dollar.")
		}
		if (topUp.Alipay || topUp.WeChat) && topUp.CNYFenPerUSD == 0 {
			return cfg, httpx.Validation("Set a CNY price for AI usage before enabling an EPay top-up method.")
		}
	}
	if e.Enabled {
		if len(prices) == 0 && !topUp.Enabled() {
			return cfg, httpx.Validation("Set a CNY prepaid price or enable an AI top-up method before enabling EPay.")
		}
		dev := !cfg.IsProduction()
		if !config.ValidEPayCallbackURL(cfg.APIURL, dev) {
			return cfg, httpx.Validation("EPay requires a public HTTPS API address for payment notifications.")
		}
		cfg.DomesticPayments.EPay, err = config.ParseEPayConfig(e.GatewayURL, e.MerchantID, e.Key, e.PayType, dev)
		if err != nil {
			return cfg, httpx.Validation(err.Error())
		}
		cfg.DomesticPayments.EPay.TopUp = topUp
	}
	return cfg, nil
}

// A settings save takes this lock exclusively before checking existing orders.
// New merchant handles take it in shared mode until their local reference commits.
const platformBillingLock = "platform_billing_settings"

func protectCheckoutCutover(ctx context.Context, q db.Querier, d *deps.Deps, provider string) error {
	if _, err := q.Exec(ctx, `SELECT pg_advisory_xact_lock_shared(hashtext($1))`, platformBillingLock); err != nil {
		return err
	}
	// The same or an older revision is already loaded. Only a pending revision
	// can make the current process unsafe for new merchant references.
	var revision int64
	var enc []byte
	err := q.QueryRow(ctx, `SELECT revision, ciphertext FROM platform_billing_settings WHERE id = 1`).Scan(&revision, &enc)
	if db.IsNotFound(err) || (err == nil && revision <= d.Cfg.PlatformBillingRevision) {
		return nil
	}
	if err != nil {
		return err
	}
	var pending platformBillingSnapshot
	if err := d.Box.OpenJSON(enc, &pending); err != nil {
		return errors.New("cannot decrypt pending platform billing settings")
	}

	var changing bool
	switch provider {
	case "stripe":
		changing = !pending.Stripe.Enabled || pending.Stripe.SecretKey != d.Cfg.StripeSecretKey
	case wechatPay:
		if active := d.Cfg.DomesticPayments.Wechat; active != nil {
			changing = weChatMerchantChanged(PlatformWeChatSettings{Enabled: true, MerchantID: active.MerchantID,
				AppID: active.AppID, APIv3Key: active.APIv3Key, PublicKeyID: active.PublicKeyID,
				PublicKey: encodePublic(active.PublicKey)}, pending.WeChat)
		}
	case alipay:
		if active := d.Cfg.DomesticPayments.Alipay; active != nil {
			changing = alipayMerchantChanged(PlatformAlipaySettings{Enabled: true, SellerID: active.SellerID,
				AppID: active.AppID, Sandbox: active.Sandbox, PublicKey: encodePublic(active.PublicKey)}, pending.Alipay)
		}
	case epay:
		if active := d.Cfg.DomesticPayments.EPay; active != nil {
			changing = epayMerchantChanged(PlatformEPaySettings{
				Enabled: true, GatewayURL: active.GatewayURL, MerchantID: active.MerchantID, Key: active.Key,
			}, pending.epaySettings())
		}
	}
	if changing {
		return httpx.E(http.StatusConflict, "billing_configuration_pending", "This payment method is changing. Try again after the billing settings are applied.")
	}
	return nil
}

func SavePlatformSettings(ctx context.Context, q db.Querier, d *deps.Deps, in PlatformBillingUpdate) (PlatformBillingView, error) {
	if _, err := q.Exec(ctx, `SELECT pg_advisory_xact_lock(hashtext($1))`, platformBillingLock); err != nil {
		return PlatformBillingView{}, err
	}
	prior, revision, err := loadPlatformBilling(ctx, q, d.Box, d.Cfg)
	if err != nil {
		return PlatformBillingView{}, err
	}
	if in.Revision != revision {
		return PlatformBillingView{}, httpx.E(http.StatusConflict, "billing_settings_changed", "Another administrator changed billing settings. Refresh before editing.")
	}
	next := platformBillingSnapshot{PlatformBillingSettings: in.Settings, PreviousStripeWebhook: prior.PreviousStripeWebhook,
		PreviousStripeUntil: prior.PreviousStripeUntil}
	priorEPay := prior.epaySettings()
	prior.EPay = &priorEPay
	if next.EPay == nil {
		// Older panel clients omit the EPay field when editing other settings.
		unchanged := priorEPay
		next.EPay = &unchanged
	}
	if next.EPay.TopUp == nil {
		next.EPay.TopUp = priorEPay.TopUp
	}
	next.normalize()
	if base, err := config.NormalizeEPayGateway(next.EPay.GatewayURL, !d.Cfg.IsProduction()); err == nil {
		next.EPay.GatewayURL = base
	}
	for _, field := range next.secretFields() {
		if len(*field) > 16384 {
			return PlatformBillingView{}, httpx.Validation("A payment credential is too long.")
		}
	}
	if (next.Stripe.SecretKey != "" && !stripeSecretKey.MatchString(next.Stripe.SecretKey)) ||
		(next.Stripe.WebhookSecret != "" && !stripeWebhookSecret.MatchString(next.Stripe.WebhookSecret)) {
		return PlatformBillingView{}, httpx.Validation("Enter a Stripe API secret key and a webhook signing secret.")
	}
	oldSecrets := prior.secretFields()
	for key, field := range next.secretFields() {
		if key == "epay_merchant_key" && (next.EPay.GatewayURL != priorEPay.GatewayURL || next.EPay.MerchantID != priorEPay.MerchantID) {
			continue
		}
		if *field == "" {
			*field = *oldSecrets[key]
		}
	}
	if next.Stripe.Enabled && d.Cfg.StripeWebhookSecret != "" && d.Cfg.StripeWebhookSecret != next.Stripe.WebhookSecret {
		next.PreviousStripeWebhook = d.Cfg.StripeWebhookSecret
		next.PreviousStripeUntil = time.Now().UTC().Add(72 * time.Hour)
	}
	preview, err := next.runtimeConfig(d.Cfg)
	if err != nil {
		return PlatformBillingView{}, err
	}
	if e := preview.DomesticPayments.EPay; e != nil && (!priorEPay.Enabled || e.GatewayURL != priorEPay.GatewayURL) {
		guard := netsafe.Guard{Dev: !d.Cfg.IsProduction()}
		checkCtx, cancel := context.WithTimeout(ctx, 5*time.Second)
		defer cancel()
		if _, err := guard.ValidateURL(checkCtx, e.GatewayURL); err != nil {
			return PlatformBillingView{}, httpx.Validation(err.Error())
		}
	}
	// Keys have one stored representation, so comparing a pending snapshot to
	// the running provider treats equivalent PEM and base64 input equally.
	if c := preview.DomesticPayments.Wechat; c != nil {
		next.WeChat.PublicKey = encodePublic(c.PublicKey)
	}
	if c := preview.DomesticPayments.Alipay; c != nil {
		next.Alipay.PublicKey = encodePublic(c.PublicKey)
	}
	if err := protectBillingHistory(ctx, q, d, prior, next, &preview); err != nil {
		return PlatformBillingView{}, err
	}
	enc, err := d.Box.SealJSON(next)
	if err != nil {
		return PlatformBillingView{}, err
	}
	revision++
	_, err = q.Exec(ctx, `INSERT INTO platform_billing_settings (id, revision, ciphertext) VALUES (1, $1, $2)
		ON CONFLICT (id) DO UPDATE SET revision = EXCLUDED.revision, ciphertext = EXCLUDED.ciphertext, updated_at = now()`, revision, enc)
	if err != nil {
		return PlatformBillingView{}, err
	}
	return platformBillingView(d.Cfg, next, revision), nil
}

func protectBillingHistory(ctx context.Context, q db.Querier, d *deps.Deps, prior, next platformBillingSnapshot, preview *config.Config) error {
	active, err := snapshotFromConfig(d.Cfg)
	if err != nil {
		return err
	}
	// Existing Stripe plans keep their original price role, including after replacing a price.
	for _, stripeSettings := range []PlatformStripeSettings{active.Stripe, prior.Stripe, next.Stripe} {
		for role, id := range stripeSettings.prices() {
			if id == "" {
				continue
			}
			if !stripePriceID.MatchString(id) {
				return httpx.Validation("Stripe prices must be price_ IDs.")
			}
			var original string
			err := q.QueryRow(ctx, `INSERT INTO platform_stripe_price_roles (price_id, role) VALUES ($1, $2)
				ON CONFLICT (price_id) DO UPDATE SET role = platform_stripe_price_roles.role RETURNING role`, id, role).Scan(&original)
			if err != nil {
				return err
			}
			if original != role {
				return httpx.Validation("Use a different Stripe price for each plan and billing interval.")
			}
		}
	}

	var customer string
	var stripeHistory bool
	err = q.QueryRow(ctx, `SELECT COALESCE((SELECT stripe_customer_id FROM subscriptions WHERE stripe_customer_id IS NOT NULL LIMIT 1), ''),
		EXISTS(SELECT 1 FROM subscriptions WHERE stripe_customer_id IS NOT NULL OR stripe_subscription_id IS NOT NULL
			UNION ALL SELECT 1 FROM billing_checkout_reservations)`).Scan(&customer, &stripeHistory)
	if err != nil {
		return err
	}
	if stripeHistory && !next.Stripe.Enabled {
		return httpx.E(http.StatusConflict, "stripe_in_use", "Stripe is servicing existing customers or checkout sessions.")
	}
	if next.Stripe.Enabled && stripePriceInputsChanged(prior.Stripe, next.Stripe) {
		if err := verifyStripeSettings(ctx, preview, next.Stripe, active.Stripe, customer, stripeHistory); err != nil {
			return err
		}
	}
	if active.Stripe.ProMonth != next.Stripe.ProMonth || active.Stripe.ProYear != next.Stripe.ProYear ||
		active.Stripe.PremiumMonth != next.Stripe.PremiumMonth || active.Stripe.PremiumYear != next.Stripe.PremiumYear {
		var pending bool
		if err := q.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM billing_checkout_reservations
			WHERE checkout_url IS NULL AND stripe_price_id IS NULL AND expires_at > now())`).Scan(&pending); err != nil {
			return err
		}
		if pending {
			return httpx.E(http.StatusConflict, "billing_checkout_pending", "A Stripe checkout is being prepared. Wait for it to settle before changing recurring prices.")
		}
	}

	for _, merchant := range []struct {
		provider                      string
		originalChanged, savedChanged bool
	}{
		{wechatPay, weChatMerchantChanged(active.WeChat, next.WeChat), weChatMerchantChanged(prior.WeChat, next.WeChat)},
		{alipay, alipayMerchantChanged(active.Alipay, next.Alipay), alipayMerchantChanged(prior.Alipay, next.Alipay)},
	} {
		if !merchant.originalChanged && !merchant.savedChanged {
			continue
		}
		var hasHistory bool
		if err := q.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM domestic_billing_orders WHERE provider = $1)`, merchant.provider).Scan(&hasHistory); err != nil {
			return err
		}
		if hasHistory {
			return httpx.E(http.StatusConflict, "payment_merchant_in_use", "Existing prepaid orders must remain with their original merchant and callback credentials.")
		}
	}
	if epayMerchantChanged(active.epaySettings(), next.epaySettings()) || epayMerchantChanged(prior.epaySettings(), next.epaySettings()) {
		var pending bool
		if err := q.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM domestic_billing_orders WHERE provider = $1
			AND paid_at IS NULL AND closed_at IS NULL AND (checkout_url IS NOT NULL OR expires_at > now()))`, epay).Scan(&pending); err != nil {
			return err
		}
		if pending {
			return httpx.E(http.StatusConflict, "payment_merchant_in_use", "Settle the pending EPay orders before changing the gateway or merchant credentials.")
		}
	}
	return nil
}

func weChatMerchantChanged(a, b PlatformWeChatSettings) bool {
	return a.Enabled && (!b.Enabled || a.MerchantID != b.MerchantID || a.AppID != b.AppID || a.APIv3Key != b.APIv3Key || a.PublicKeyID != b.PublicKeyID || a.PublicKey != b.PublicKey)
}

func alipayMerchantChanged(a, b PlatformAlipaySettings) bool {
	return a.Enabled && (!b.Enabled || a.AppID != b.AppID || a.SellerID != b.SellerID || a.Sandbox != b.Sandbox || a.PublicKey != b.PublicKey)
}

func epayMerchantChanged(a, b PlatformEPaySettings) bool {
	return a.Enabled && (!b.Enabled || a.GatewayURL != b.GatewayURL || a.MerchantID != b.MerchantID || a.Key != b.Key)
}

func stripePriceInputsChanged(before, after PlatformStripeSettings) bool {
	return !before.Enabled || before.SecretKey != after.SecretKey ||
		before.ProMonth != after.ProMonth || before.ProYear != after.ProYear ||
		before.PremiumMonth != after.PremiumMonth || before.PremiumYear != after.PremiumYear ||
		before.TopUp != after.TopUp
}

func verifyStripeSettings(ctx context.Context, preview *config.Config, desired, active PlatformStripeSettings, customer string, hasHistory bool) error {
	ctx, cancel := context.WithTimeout(ctx, 12*time.Second)
	defer cancel()
	client := newStripeClient(preview)
	fail := func(detail string) error {
		return httpx.E(http.StatusUnprocessableEntity, "stripe_settings_invalid", detail)
	}
	if hasHistory && active.SecretKey != desired.SecretKey {
		if customer == "" {
			return fail("A Stripe checkout is pending. Wait for it to settle before changing the API key.")
		}
		c, err := client.V1Customers.Retrieve(ctx, customer, nil)
		if err != nil || c == nil || c.ID != customer || c.Deleted {
			return fail("Stripe could not verify the new key against an existing customer. Use the original account and mode.")
		}
	}
	for role, id := range desired.prices() {
		if id == "" {
			continue
		}
		p, err := client.V1Prices.Retrieve(ctx, id, nil)
		if err != nil || p == nil || p.ID != id || !p.Active || p.UnitAmount <= 0 {
			return fail(fmt.Sprintf("Stripe could not verify the active price for %s.", role))
		}
		if role == "top_up" {
			if p.Recurring != nil || p.Product == nil || p.Product.ID == "" {
				return fail("The Stripe AI top-up requires a one-time price tied to a product.")
			}
			continue
		}
		_, interval, _ := strings.Cut(role, "_")
		if p.Recurring == nil || string(p.Recurring.Interval) != interval || p.Recurring.IntervalCount != 1 || p.Recurring.UsageType == "metered" {
			return fail(fmt.Sprintf("Stripe price %s must recur per seat every %s.", role, interval))
		}
	}
	return nil
}
