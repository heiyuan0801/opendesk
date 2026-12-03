package config

import (
	"crypto/rsa"
	"crypto/x509"
	"encoding/base64"
	"encoding/pem"
	"errors"
	"fmt"
	"net/url"
	"strconv"
	"strings"
)

// DomesticPaymentsConfig contains instance-level merchant credentials and prices in CNY fen.
type DomesticPaymentsConfig struct {
	Wechat *WechatPayConfig
	Alipay *AlipayConfig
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

type DomesticPrice struct {
	Plan     string
	Interval string
	Fen      int64
}

func (c *Config) DomesticPaymentsEnabled() bool {
	return (c.DomesticPayments.Wechat != nil || c.DomesticPayments.Alipay != nil) && len(c.DomesticPayments.Prices) > 0
}

func loadDomesticPayments(apiURL string) (DomesticPaymentsConfig, error) {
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
	merchantConfigured := c.Wechat != nil || c.Alipay != nil
	if merchantConfigured != (len(c.Prices) > 0) {
		return c, errors.New("domestic billing requires both a payment provider and a BILLING_CNY_* price")
	}
	if merchantConfigured {
		origin, err := url.Parse(apiURL)
		if err != nil || origin.Scheme != "https" || origin.Host == "" {
			return c, errors.New("domestic billing requires an HTTPS API_URL for payment notifications")
		}
	}
	return c, nil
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
