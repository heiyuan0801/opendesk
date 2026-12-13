package billing

import (
	"context"
	"crypto/md5"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"strings"
	"time"
	"unicode"

	"github.com/useopendesk/opendesk/internal/auth"
	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/netsafe"
)

type epayGateway struct {
	cfg       *config.EPayConfig
	guard     netsafe.Guard
	http      *http.Client
	notifyURL string
	returnURL string
}

func newEPay(cfg *config.EPayConfig, apiURL, appURL string, dev bool) *epayGateway {
	guard := netsafe.Guard{Dev: dev}
	dialer := &net.Dialer{Timeout: 5 * time.Second}
	client := domesticHTTPClient()
	client.Transport = &http.Transport{
		DialContext:         guard.DialContext(dialer),
		TLSHandshakeTimeout: 5 * time.Second,
		IdleConnTimeout:     30 * time.Second,
	}
	return &epayGateway{cfg: cfg, guard: guard, http: client, notifyURL: strings.TrimRight(apiURL, "/") + epayHook,
		returnURL: strings.TrimRight(appURL, "/") + "/settings/billing"}
}

// EPay V1 uses this signature format. Settlement also requires a matching
// merchant-authenticated order query.
func epayDigest(params url.Values, key string) [md5.Size]byte {
	return md5.Sum([]byte(canonicalPaymentForm(params, true) + key))
}

func (g *epayGateway) checkout(ctx context.Context, order domesticOrder) (domesticCheckout, error) {
	p := auth.FromContext(ctx)
	if p == nil {
		return domesticCheckout{}, errDomesticPayment
	}
	ip, err := netip.ParseAddr(p.IP)
	if err != nil || ip.Zone() != "" {
		return domesticCheckout{}, errDomesticPayment
	}
	method := g.cfg.PayType
	if order.PayType != "" {
		method = order.PayType
	}
	params := url.Values{
		"pid": {g.cfg.MerchantID}, "type": {method}, "out_trade_no": {order.ID},
		"name": {domesticDescription(order)}, "money": {fmt.Sprintf("%d.%02d", order.AmountFen/100, order.AmountFen%100)},
		"notify_url": {g.notifyURL}, "return_url": {g.returnURL}, "clientip": {ip.Unmap().String()}, "device": {"jump"},
		"sign_type": {"MD5"},
	}
	digest := epayDigest(params, g.cfg.Key)
	params.Set("sign", hex.EncodeToString(digest[:]))
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, g.cfg.GatewayURL+"/mapi.php", strings.NewReader(params.Encode()))
	if err != nil {
		return domesticCheckout{}, errDomesticPayment
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	var result struct {
		Code      json.Number `json:"code"`
		PayURL    string      `json:"payurl"`
		QRCode    string      `json:"qrcode"`
		URLScheme string      `json:"urlscheme"`
	}
	if err := g.readJSON(req, &result); err != nil || result.Code.String() != "1" {
		return domesticCheckout{}, errDomesticPayment
	}
	switch {
	case result.PayURL != "":
		target, err := g.guard.ValidateURL(ctx, result.PayURL)
		if err != nil {
			return domesticCheckout{}, errDomesticPayment
		}
		return domesticCheckout{URL: target, Mode: checkoutRedirect}, nil
	case result.QRCode != "":
		if wallet := epayWalletURL(result.QRCode); wallet != "" {
			return domesticCheckout{URL: wallet, Mode: checkoutQR}, nil
		}
		if target, err := g.guard.ValidateURL(ctx, result.QRCode); err == nil {
			return domesticCheckout{URL: target, Mode: checkoutQR}, nil
		}
	case result.URLScheme != "":
		if wallet := epayWalletURL(result.URLScheme); wallet != "" {
			return domesticCheckout{URL: wallet, Mode: checkoutRedirect}, nil
		}
	}
	return domesticCheckout{}, errDomesticPayment
}

func epayWalletURL(raw string) string {
	if len(raw) > 2000 || strings.Contains(raw, "\\") ||
		strings.IndexFunc(raw, func(r rune) bool { return unicode.IsControl(r) || unicode.IsSpace(r) }) >= 0 {
		return ""
	}
	u, err := url.Parse(raw)
	if err != nil || u.Host == "" || u.User != nil || u.Opaque != "" {
		return ""
	}
	switch u.Scheme {
	case "weixin", "alipays", "mqqapi":
		return u.String()
	}
	return ""
}

// Gateway query errors may contain the request URL. Return a fixed error so merchant
// credentials stay out of logs and client responses.
func (g *epayGateway) readJSON(req *http.Request, out any) error {
	req.Header.Set("Accept", "application/json")
	resp, err := g.http.Do(req)
	if err != nil {
		return errDomesticPayment
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return errDomesticPayment
	}
	raw, err := io.ReadAll(io.LimitReader(resp.Body, webhookMaxBody+1))
	if err != nil || len(raw) > webhookMaxBody || json.Unmarshal(raw, out) != nil {
		return errDomesticPayment
	}
	return nil
}

func (g *epayGateway) check(ctx context.Context, orderID string, _ bool) (*domesticPayment, bool, error) {
	params := url.Values{"act": {"order"}, "pid": {g.cfg.MerchantID}, "key": {g.cfg.Key}, "out_trade_no": {orderID}}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, g.cfg.GatewayURL+"/api.php?"+params.Encode(), nil)
	if err != nil {
		return nil, false, errDomesticPayment
	}
	var order struct {
		Code        json.Number `json:"code"`
		Merchant    json.Number `json:"pid"`
		Status      json.Number `json:"status"`
		TradeStatus string      `json:"trade_status"`
		ID          string      `json:"out_trade_no"`
		Txn         string      `json:"trade_no"`
		Money       json.Number `json:"money"`
		PayType     string      `json:"type"`
	}
	if err := g.readJSON(req, &order); err != nil || order.Code.String() != "1" ||
		order.ID != orderID || order.Merchant.String() != g.cfg.MerchantID {
		return nil, false, errDomesticPayment
	}
	switch order.Status.String() {
	case "0":
		// V1 queries normally report only unpaid or paid. A stale local timer is
		// not confirmation that a payment can no longer be made.
		return nil, order.TradeStatus == "TRADE_CLOSED", nil
	case "1":
		fen, err := cnyFen(order.Money.String())
		if err != nil || order.Txn == "" || len(order.Txn) > 64 {
			return nil, false, errDomesticPayment
		}
		return &domesticPayment{orderID: order.ID, provider: epay, txn: order.Txn, amountFen: fen, payType: order.PayType}, false, nil
	}
	return nil, false, errDomesticPayment
}

func (g *epayGateway) parseNotification(w http.ResponseWriter, r *http.Request) (*domesticPayment, error) {
	if len(r.URL.RawQuery) > webhookMaxBody {
		return nil, errDomesticPayment
	}
	r.Body = http.MaxBytesReader(w, r.Body, webhookMaxBody)
	if err := r.ParseForm(); err != nil {
		return nil, errDomesticPayment
	}
	params := r.Form
	for _, values := range params {
		if len(values) != 1 {
			return nil, errDomesticPayment
		}
	}
	expected := epayDigest(params, g.cfg.Key)
	actual, err := hex.DecodeString(params.Get("sign"))
	if params.Get("sign_type") != "MD5" || err != nil || subtle.ConstantTimeCompare(expected[:], actual) != 1 ||
		params.Get("pid") != g.cfg.MerchantID {
		return nil, errDomesticPayment
	}
	if params.Get("trade_status") != "TRADE_SUCCESS" {
		return nil, nil
	}
	id, txn := params.Get("out_trade_no"), params.Get("trade_no")
	fen, err := cnyFen(params.Get("money"))
	if err != nil || !merchantOrderID.MatchString(id) || txn == "" || len(txn) > 64 {
		return nil, errDomesticPayment
	}
	return &domesticPayment{orderID: id, provider: epay, txn: txn, amountFen: fen, payType: params.Get("type")}, nil
}

func (d *domesticService) confirmEPay(ctx context.Context, g *epayGateway, paid domesticPayment) error {
	o, err := scanDomestic(d.d.DB.Pool.QueryRow(ctx, `SELECT `+domesticColumns+` FROM domestic_billing_orders WHERE id = $1`, paid.orderID))
	if db.IsNotFound(err) {
		return errDomesticPayment
	}
	if err != nil {
		return err
	}
	if !o.matchesPayment(paid) {
		return errDomesticPayment
	}
	if o.txn != nil {
		if *o.txn == paid.txn {
			return nil
		}
		return errDomesticPayment
	}
	upstream, _, err := g.check(ctx, o.ID, false)
	if err != nil || upstream == nil || !o.matchesPayment(*upstream) || upstream.txn != paid.txn {
		return errDomesticPayment
	}
	return d.settle(ctx, paid)
}

func (d *domesticService) epayNotification(g *epayGateway) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		payment, err := g.parseNotification(w, r)
		if err == nil && payment != nil {
			err = d.confirmEPay(r.Context(), g, *payment)
		}
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		if err != nil {
			if !errors.Is(err, errDomesticPayment) {
				d.d.Log.Error("EPay settlement failed", "request_id", httpx.RequestIDFrom(r.Context()))
			}
			_, _ = io.WriteString(w, "failure")
			return
		}
		_, _ = io.WriteString(w, "success")
	}
}
