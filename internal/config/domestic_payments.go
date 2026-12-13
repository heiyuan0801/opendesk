package config

import (
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/pem"
	"errors"
	"fmt"
	"net/netip"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"unicode"

	"github.com/useopendesk/opendesk/internal/netsafe"
)

// DomesticPaymentsConfig contains instance-level merchant credentials and prices in CNY fen.
type DomesticPaymentsConfig struct {
	Wechat *WechatPayConfig
	Alipay *AlipayConfig
	EPay   *EPayConfig
	Prices []DomesticPrice
}

type WechatPayConfig struct {
	AppID       string
	MerchantID  string
	Serial      string
	PrivateKey  *rsa.PrivateKey
	APIv3Key    string
	PublicKeyID string
	PublicKey   *rsa.PublicKey
}

type AlipayConfig struct {
	AppID      string
	SellerID   string
	PrivateKey *rsa.PrivateKey
	PublicKey  *rsa.PublicKey
	Sandbox    bool
}

type EPayConfig struct {
	GatewayURL string
	MerchantID string
	Key        string
	PayType    string
	TopUp      EPayTopUpConfig
}

// MaxEPayTopUpFenPerUSD keeps the largest supported top-up ($5,000) within a CNY order's amount limit.
const MaxEPayTopUpFenPerUSD = (1<<31 - 1) / 5_000

type EPayTopUpConfig struct {
	CNYFenPerUSD int64 `json:"cny_fen_per_usd" minimum:"0" maximum:"429496"`
	Alipay       bool  `json:"alipay"`
	WeChat       bool  `json:"wxpay"`
}

func (c EPayTopUpConfig) Enabled() bool {
	return c.CNYFenPerUSD > 0 && (c.Alipay || c.WeChat)
}

type DomesticPrice struct {
	Plan     string
	Interval string
	Fen      int64
}

func (c *Config) DomesticPaymentsEnabled() bool {
	domestic := c.DomesticPayments
	if domestic.EPay != nil && domestic.EPay.TopUp.Enabled() {
		return true
	}
	return (domestic.Wechat != nil || domestic.Alipay != nil || domestic.EPay != nil) && len(domestic.Prices) > 0
}

func loadDomesticPayments(apiURL string, dev bool) (DomesticPaymentsConfig, error) {
	var c DomesticPaymentsConfig
	var err error
	c.Wechat, err = loadWechatPay()
	if err != nil {
		return c, err
	}
	c.Alipay, err = loadAlipay()
	if err != nil {
		return c, err
	}
	if values, err := merchantValues([]string{"EPAY_GATEWAY_URL", "EPAY_MERCHANT_ID", "EPAY_MERCHANT_KEY"}); err != nil {
		return c, err
	} else if values != nil {
		c.EPay, err = ParseEPayConfig(values[0], values[1], values[2], env("EPAY_PAY_TYPE", ""), dev)
		if err != nil {
			return c, err
		}
	}
	for _, entry := range []struct {
		variable, plan, interval string
	}{
		{"BILLING_CNY_PRO_MONTH", "pro", "month"},
		{"BILLING_CNY_PRO_YEAR", "pro", "year"},
		{"BILLING_CNY_PREMIUM_MONTH", "premium", "month"},
		{"BILLING_CNY_PREMIUM_YEAR", "premium", "year"},
	} {
		raw := env(entry.variable, "")
		if raw == "" {
			continue
		}
		fen, err := strconv.ParseInt(raw, 10, 32)
		if err != nil || fen <= 0 {
			return c, fmt.Errorf("%s must be a positive integer amount in CNY fen", entry.variable)
		}
		c.Prices = append(c.Prices, DomesticPrice{Plan: entry.plan, Interval: entry.interval, Fen: fen})
	}
	merchantConfigured := c.Wechat != nil || c.Alipay != nil || c.EPay != nil
	if merchantConfigured != (len(c.Prices) > 0) {
		return c, errors.New("domestic billing requires both a payment provider and a BILLING_CNY_* price")
	}
	if c.Wechat != nil || c.Alipay != nil {
		origin, err := url.Parse(apiURL)
		if err != nil || origin.Scheme != "https" || origin.Host == "" {
			return c, errors.New("domestic billing requires an HTTPS API_URL for payment notifications")
		}
	}
	if c.EPay != nil && epayURL(apiURL, dev) == nil {
		return c, errors.New("EPay requires a public HTTPS API_URL for payment notifications")
	}
	return c, nil
}

var epayMerchantID = regexp.MustCompile(`^[1-9][0-9]{0,31}$`)

func validEPayType(kind string) bool {
	return kind == "alipay" || kind == "wxpay" || kind == "qqpay"
}

// NormalizeEPayGateway accepts the merchant's API root or the documented PHP entry point.
func NormalizeEPayGateway(raw string, dev bool) (string, error) {
	u := epayURL(raw, dev)
	if u == nil || u.RawPath != "" {
		return "", errors.New("Enter a public HTTPS EPay gateway URL without a query, fragment or credentials.")
	}
	u.Path = strings.TrimRight(u.Path, "/")
	for _, entry := range []string{"/submit.php", "/mapi.php", "/api.php"} {
		u.Path = strings.TrimSuffix(u.Path, entry)
	}
	return strings.TrimRight(u.String(), "/"), nil
}

// EPAY configuration supplied over the admin API and environment uses the same validation.
func ParseEPayConfig(gateway, merchantID, key, kind string, dev bool) (*EPayConfig, error) {
	base, err := NormalizeEPayGateway(gateway, dev)
	if err != nil {
		return nil, err
	}
	if !epayMerchantID.MatchString(merchantID) || key == "" || len(key) > 512 ||
		strings.IndexFunc(key, func(r rune) bool { return r <= ' ' || r >= 0x7f }) >= 0 {
		return nil, errors.New("Enter the EPay merchant ID and merchant key.")
	}
	kind = strings.TrimSpace(kind)
	if kind == "" {
		kind = "alipay"
	}
	if !validEPayType(kind) {
		return nil, errors.New("Choose Alipay, WeChat Pay, or QQ Wallet for EPay.")
	}
	return &EPayConfig{GatewayURL: base, MerchantID: merchantID, Key: key, PayType: kind}, nil
}

func ValidEPayCallbackURL(raw string, dev bool) bool { return epayURL(raw, dev) != nil }

func epayURL(raw string, dev bool) *url.URL {
	if len(raw) > 2000 || strings.ContainsAny(raw, `\?#`) ||
		strings.IndexFunc(raw, func(r rune) bool { return unicode.IsControl(r) || unicode.IsSpace(r) }) >= 0 {
		return nil
	}
	u, err := url.Parse(raw)
	if err != nil || u.Hostname() == "" || u.User != nil || u.Opaque != "" {
		return nil
	}
	host := strings.ToLower(strings.TrimSuffix(u.Hostname(), "."))
	if netsafe.IsLoopbackHost(host) {
		if dev && (u.Scheme == "https" || u.Scheme == "http") {
			return u
		}
		return nil
	}
	if u.Scheme != "https" || strings.HasSuffix(host, ".internal") {
		return nil
	}
	if ip, err := netip.ParseAddr(host); err == nil && !netsafe.IsPublicIP(ip) {
		return nil
	}
	return u
}

func loadWechatPay() (*WechatPayConfig, error) {
	names := []string{"WECHAT_PAY_APP_ID", "WECHAT_PAY_MERCHANT_ID", "WECHAT_PAY_MERCHANT_SERIAL",
		"WECHAT_PAY_MERCHANT_PRIVATE_KEY", "WECHAT_PAY_API_V3_KEY", "WECHAT_PAY_PUBLIC_KEY_ID", "WECHAT_PAY_PUBLIC_KEY"}
	values, err := merchantValues(names)
	if values == nil || err != nil {
		return nil, err
	}
	return ParseWechatPayConfig(values[0], values[1], values[2], values[3], values[4], values[5], values[6])
}

// ParseWechatPayConfig validates merchant credentials from any configuration source.
func ParseWechatPayConfig(appID, merchantID, serial, privatePEM, apiV3Key, publicID, publicPEM string) (*WechatPayConfig, error) {
	privateKey, err := merchantPrivateKey(privatePEM)
	if err != nil {
		return nil, errors.New("WECHAT_PAY_MERCHANT_PRIVATE_KEY must contain an RSA private key")
	}
	publicKey, err := merchantPublicKey(publicPEM)
	if err != nil {
		return nil, errors.New("WECHAT_PAY_PUBLIC_KEY must contain the WeChat Pay RSA public key")
	}
	if len(apiV3Key) != 32 {
		return nil, errors.New("WECHAT_PAY_API_V3_KEY must contain exactly 32 bytes")
	}
	return &WechatPayConfig{AppID: appID, MerchantID: merchantID, Serial: serial, PrivateKey: privateKey,
		APIv3Key: apiV3Key, PublicKeyID: publicID, PublicKey: publicKey}, nil
}

func loadAlipay() (*AlipayConfig, error) {
	names := []string{"ALIPAY_APP_ID", "ALIPAY_SELLER_ID", "ALIPAY_PRIVATE_KEY", "ALIPAY_PUBLIC_KEY"}
	values, err := merchantValues(names)
	if values == nil || err != nil {
		return nil, err
	}
	return ParseAlipayConfig(values[0], values[1], values[2], values[3], envBool("ALIPAY_SANDBOX", false))
}

// ParseAlipayConfig validates merchant credentials from any configuration source.
func ParseAlipayConfig(appID, sellerID, privatePEM, publicPEM string, sandbox bool) (*AlipayConfig, error) {
	privateKey, err := merchantPrivateKey(privatePEM)
	if err != nil {
		return nil, errors.New("ALIPAY_PRIVATE_KEY must contain an RSA private key")
	}
	publicKey, err := merchantPublicKey(publicPEM)
	if err != nil {
		return nil, errors.New("ALIPAY_PUBLIC_KEY must contain the Alipay RSA public key")
	}
	return &AlipayConfig{AppID: appID, SellerID: sellerID, PrivateKey: privateKey, PublicKey: publicKey, Sandbox: sandbox}, nil
}

func merchantValues(names []string) ([]string, error) {
	values := make([]string, len(names))
	configured := false
	for i, name := range names {
		values[i] = strings.TrimSpace(env(name, ""))
		configured = configured || values[i] != ""
	}
	if !configured {
		return nil, nil
	}
	for i, value := range values {
		if value == "" {
			return nil, fmt.Errorf("%s is required for the configured payment provider", names[i])
		}
	}
	return values, nil
}

func keyBytes(value string) []byte {
	value = strings.ReplaceAll(value, `\n`, "\n")
	if block, rest := pem.Decode([]byte(value)); block != nil && len(strings.TrimSpace(string(rest))) == 0 {
		return block.Bytes
	}
	raw, _ := base64.StdEncoding.DecodeString(strings.Join(strings.Fields(value), ""))
	return raw
}

func merchantPrivateKey(value string) (*rsa.PrivateKey, error) {
	raw := keyBytes(value)
	if key, err := x509.ParsePKCS1PrivateKey(raw); err == nil && key.N.BitLen() >= 2048 {
		return key, nil
	}
	if anyKey, err := x509.ParsePKCS8PrivateKey(raw); err == nil {
		if key, ok := anyKey.(*rsa.PrivateKey); ok && key.N.BitLen() >= 2048 {
			return key, nil
		}
	}
	return nil, errors.New("invalid RSA private key")
}

func merchantPublicKey(value string) (*rsa.PublicKey, error) {
	raw := keyBytes(value)
	if key, err := x509.ParsePKCS1PublicKey(raw); err == nil && key.N.BitLen() >= 2048 {
		return key, nil
	}
	if anyKey, err := x509.ParsePKIXPublicKey(raw); err == nil {
		if key, ok := anyKey.(*rsa.PublicKey); ok && key.N.BitLen() >= 2048 {
			return key, nil
		}
	}
	return nil, errors.New("invalid RSA public key")
}
