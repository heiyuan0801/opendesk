package billing

import (
	"context"
	"crypto"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"slices"
	"strconv"
	"strings"
	"time"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type alipayGateway struct {
	cfg       *config.AlipayConfig
	gateway   string
	notifyURL string
	returnURL string
	http      *http.Client
}

func newAlipay(cfg *config.AlipayConfig, apiURL, appURL string) *alipayGateway {
	gateway := "https://openapi.alipay.com/gateway.do"
	if cfg.Sandbox {
		gateway = "https://openapi-sandbox.dl.alipaydev.com/gateway.do"
	}
	return &alipayGateway{cfg: cfg, gateway: gateway, http: domesticHTTPClient(),
		notifyURL: strings.TrimRight(apiURL, "/") + alipayHook, returnURL: strings.TrimRight(appURL, "/") + "/settings/billing"}
}

func domesticDescription(o domesticOrder) string {
	if o.Kind == topUpKind {
		return "AI usage top-up"
	}
	return fmt.Sprintf("Workspace %s (%d months)", strings.ToUpper(o.Plan), o.TermMonths)
}

func (g *alipayGateway) parameters(method string, biz any, page bool) (url.Values, error) {
	content, err := json.Marshal(biz)
	if err != nil {
		return nil, err
	}
	params := url.Values{
		"app_id": {g.cfg.AppID}, "method": {method},
		"charset": {"utf-8"}, "format": {"JSON"}, "version": {"1.0"}, "sign_type": {"RSA2"},
		"timestamp":   {time.Now().In(time.FixedZone("CST", 8*60*60)).Format("2006-01-02 15:04:05")},
		"biz_content": {string(content)},
	}
	if page {
		params.Set("notify_url", g.notifyURL)
		params.Set("return_url", g.returnURL)
	}
	digest := sha256.Sum256([]byte(canonicalPaymentForm(params, false)))
	signature, err := rsa.SignPKCS1v15(rand.Reader, g.cfg.PrivateKey, crypto.SHA256, digest[:])
	if err != nil {
		return nil, err
	}
	params.Set("sign", base64.StdEncoding.EncodeToString(signature))
	return params, nil
}

func (g *alipayGateway) checkout(_ context.Context, order domesticOrder) (domesticCheckout, error) {
	biz := map[string]string{
		"out_trade_no": order.ID, "product_code": "FAST_INSTANT_TRADE_PAY",
		"subject": domesticDescription(order), "total_amount": fmt.Sprintf("%d.%02d", order.AmountFen/100, order.AmountFen%100),
		"time_expire": order.ExpiresAt.In(time.FixedZone("CST", 8*60*60)).Format("2006-01-02 15:04:05"),
	}
	params, err := g.parameters("alipay.trade.page.pay", biz, true)
	if err != nil {
		return domesticCheckout{}, err
	}
	return domesticCheckout{URL: g.gateway + "?" + params.Encode(), Mode: checkoutRedirect}, nil
}

func canonicalPaymentForm(params url.Values, omitSignType bool) string {
	fields := make([]string, 0, len(params))
	for name, values := range params {
		if name == "sign" || (omitSignType && name == "sign_type") || len(values) == 0 || values[0] == "" {
			continue
		}
		fields = append(fields, name)
	}
	slices.Sort(fields)
	var result strings.Builder
	for i, name := range fields {
		if i > 0 {
			result.WriteByte('&')
		}
		result.WriteString(name)
		result.WriteByte('=')
		result.WriteString(params.Get(name))
	}
	return result.String()
}

func verifyAlipay(key *rsa.PublicKey, signed []byte, sign string) error {
	signature, err := base64.StdEncoding.DecodeString(sign)
	if err != nil || len(signature) == 0 {
		return errDomesticPayment
	}
	digest := sha256.Sum256(signed)
	return rsa.VerifyPKCS1v15(key, crypto.SHA256, digest[:], signature)
}

func cnyFen(raw string) (int64, error) {
	whole, fraction, decimal := strings.Cut(raw, ".")
	if len(whole) == 0 || len(whole) > 8 || !decimalDigits(whole) ||
		(decimal && (len(fraction) == 0 || len(fraction) > 2 || !decimalDigits(fraction))) {
		return 0, errDomesticPayment
	}
	fraction += strings.Repeat("0", 2-len(fraction))
	fen, err := strconv.ParseInt(whole+fraction, 10, 32)
	if err != nil || fen <= 0 {
		return 0, errDomesticPayment
	}
	return fen, nil
}

func decimalDigits(text string) bool {
	for _, c := range text {
		if c < '0' || c > '9' {
			return false
		}
	}
	return true
}

type alipayOrderResult struct {
	Code    string `json:"code"`
	SubCode string `json:"sub_code"`
	Order   string `json:"out_trade_no"`
	Txn     string `json:"trade_no"`
	Status  string `json:"trade_status"`
	Total   string `json:"total_amount"`
}

func (g *alipayGateway) trade(ctx context.Context, method, orderID string) (alipayOrderResult, error) {
	var trade alipayOrderResult
	params, err := g.parameters(method, map[string]string{"out_trade_no": orderID}, false)
	if err != nil {
		return trade, err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, g.gateway, strings.NewReader(params.Encode()))
	if err != nil {
		return trade, err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
	resp, err := g.http.Do(req)
	if err != nil {
		return trade, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return trade, errDomesticPayment
	}
	var envelope map[string]json.RawMessage
	if err := json.NewDecoder(io.LimitReader(resp.Body, webhookMaxBody)).Decode(&envelope); err != nil {
		return trade, err
	}
	var signature string
	if err := json.Unmarshal(envelope["sign"], &signature); err != nil {
		return trade, err
	}
	result := envelope[strings.ReplaceAll(method, ".", "_")+"_response"]
	if err := verifyAlipay(g.cfg.PublicKey, result, signature); err != nil {
		return trade, err
	}
	err = json.Unmarshal(result, &trade)
	if err == nil && trade.Code == "10000" && trade.Order != orderID {
		err = errDomesticPayment
	}
	return trade, err
}

func (g *alipayGateway) check(ctx context.Context, orderID string, closeUnpaid bool) (*domesticPayment, bool, error) {
	trade, err := g.trade(ctx, "alipay.trade.query", orderID)
	if err != nil {
		return nil, false, err
	}
	if trade.SubCode == "ACQ.TRADE_NOT_EXIST" {
		return nil, closeUnpaid, nil
	}
	if trade.Code != "10000" {
		return nil, false, errDomesticPayment
	}
	switch trade.Status {
	case "TRADE_SUCCESS", "TRADE_FINISHED":
		fen, err := cnyFen(trade.Total)
		if err != nil {
			return nil, false, err
		}
		return &domesticPayment{orderID: trade.Order, provider: alipay, txn: trade.Txn, amountFen: fen}, false, nil
	case "TRADE_CLOSED":
		return nil, true, nil
	case "WAIT_BUYER_PAY":
		if closeUnpaid {
			closed, err := g.trade(ctx, "alipay.trade.close", orderID)
			if err == nil && closed.Code == "10000" {
				return nil, true, nil
			}
			return g.check(ctx, orderID, false)
		}
	}
	return nil, false, nil
}

func (g *alipayGateway) parseNotification(r *http.Request, w http.ResponseWriter) (*domesticPayment, error) {
	r.Body = http.MaxBytesReader(w, r.Body, webhookMaxBody)
	if err := r.ParseForm(); err != nil {
		return nil, errDomesticPayment
	}
	params := r.PostForm
	for _, values := range params {
		if len(values) != 1 {
			return nil, errDomesticPayment
		}
	}
	if params.Get("sign_type") != "RSA2" ||
		verifyAlipay(g.cfg.PublicKey, []byte(canonicalPaymentForm(params, true)), params.Get("sign")) != nil ||
		params.Get("app_id") != g.cfg.AppID || params.Get("seller_id") != g.cfg.SellerID {
		return nil, errDomesticPayment
	}
	status := params.Get("trade_status")
	if status != "TRADE_SUCCESS" && status != "TRADE_FINISHED" {
		return nil, nil
	}
	fen, err := cnyFen(params.Get("total_amount"))
	if err != nil {
		return nil, err
	}
	return &domesticPayment{orderID: params.Get("out_trade_no"), provider: alipay, txn: params.Get("trade_no"), amountFen: fen}, nil
}

func (d *domesticService) alipayNotification(g *alipayGateway) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		payment, err := g.parseNotification(r, w)
		if err == nil && payment != nil {
			err = d.settle(r.Context(), *payment)
		}
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		if err != nil {
			if !errors.Is(err, errDomesticPayment) {
				d.d.Log.Error("Alipay settlement failed", "request_id", httpx.RequestIDFrom(r.Context()))
			}
			_, _ = io.WriteString(w, "failure")
			return
		}
		_, _ = io.WriteString(w, "success")
	}
}
