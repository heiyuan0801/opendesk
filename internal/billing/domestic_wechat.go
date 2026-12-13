package billing

import (
	"context"
	"errors"
	"net/http"
	"net/url"
	"strings"
	"time"

	wx "github.com/wechatpay-apiv3/wechatpay-go/core"
	"github.com/wechatpay-apiv3/wechatpay-go/core/auth/verifiers"
	"github.com/wechatpay-apiv3/wechatpay-go/core/notify"
	"github.com/wechatpay-apiv3/wechatpay-go/core/option"
	"github.com/wechatpay-apiv3/wechatpay-go/services/payments"
	"github.com/wechatpay-apiv3/wechatpay-go/services/payments/native"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type wechatGateway struct {
	cfg       *config.WechatPayConfig
	notifyURL string
	notify    *notify.Handler
	native    *native.NativeApiService
	initErr   error
}

func newWechatPay(cfg *config.WechatPayConfig, apiURL string) *wechatGateway {
	out := &wechatGateway{cfg: cfg, notifyURL: strings.TrimRight(apiURL, "/") + wechatHook}
	verifier := verifiers.NewSHA256WithRSAPubkeyVerifier(cfg.PublicKeyID, *cfg.PublicKey)
	out.notify, out.initErr = notify.NewRSANotifyHandler(cfg.APIv3Key, verifier)
	if out.initErr != nil {
		return out
	}
	client, err := wx.NewClient(context.Background(),
		option.WithWechatPayPublicKeyAuthCipher(cfg.MerchantID, cfg.Serial, cfg.PrivateKey, cfg.PublicKeyID, cfg.PublicKey),
		option.WithHTTPClient(domesticHTTPClient()))
	out.initErr = err
	out.native = &native.NativeApiService{Client: client}
	return out
}

var domesticTransport http.RoundTripper

func domesticHTTPClient() *http.Client {
	return &http.Client{Timeout: 12 * time.Second, Transport: domesticTransport, CheckRedirect: func(*http.Request, []*http.Request) error {
		return http.ErrUseLastResponse
	}}
}

func (g *wechatGateway) checkout(ctx context.Context, order domesticOrder) (domesticCheckout, error) {
	if g.initErr != nil {
		return domesticCheckout{}, g.initErr
	}
	resp, _, err := g.native.Prepay(ctx, native.PrepayRequest{
		Appid: wx.String(g.cfg.AppID), Mchid: wx.String(g.cfg.MerchantID),
		Description: wx.String(domesticDescription(order)), OutTradeNo: wx.String(order.ID),
		TimeExpire: wx.Time(order.ExpiresAt), NotifyUrl: wx.String(g.notifyURL),
		Amount: &native.Amount{Total: wx.Int64(order.AmountFen), Currency: wx.String("CNY")},
	})
	if err != nil {
		return domesticCheckout{}, err
	}
	if resp == nil || resp.CodeUrl == nil {
		return domesticCheckout{}, errDomesticPayment
	}
	u, err := url.Parse(*resp.CodeUrl)
	if err != nil || u.Scheme != "weixin" || u.Host != "wxpay" || u.Path != "/bizpayurl" || u.RawQuery == "" {
		return domesticCheckout{}, errDomesticPayment
	}
	return domesticCheckout{URL: u.String(), Mode: checkoutQR}, nil
}

func (g *wechatGateway) check(ctx context.Context, orderID string, closeUnpaid bool) (*domesticPayment, bool, error) {
	if g.initErr != nil {
		return nil, false, g.initErr
	}
	resp, _, err := g.native.QueryOrderByOutTradeNo(ctx, native.QueryOrderByOutTradeNoRequest{
		OutTradeNo: wx.String(orderID), Mchid: wx.String(g.cfg.MerchantID),
	})
	if wx.IsAPIError(err, "ORDER_NOT_EXIST") {
		return nil, closeUnpaid, nil
	}
	if err != nil {
		return nil, false, err
	}
	if resp == nil || resp.TradeState == nil || resp.OutTradeNo == nil || *resp.OutTradeNo != orderID {
		return nil, false, errDomesticPayment
	}
	switch *resp.TradeState {
	case "SUCCESS":
		p, err := g.payment(resp)
		return p, false, err
	case "CLOSED":
		return nil, true, nil
	case "NOTPAY":
		if closeUnpaid {
			_, err := g.native.CloseOrder(ctx, native.CloseOrderRequest{
				OutTradeNo: wx.String(orderID), Mchid: wx.String(g.cfg.MerchantID),
			})
			if err == nil {
				return nil, true, nil
			}
			// The buyer can pay between query and close. The status is authoritative.
			return g.check(ctx, orderID, false)
		}
	}
	return nil, false, nil
}

func (g *wechatGateway) payment(p *payments.Transaction) (*domesticPayment, error) {
	if p.TradeState == nil || *p.TradeState != "SUCCESS" ||
		p.TradeType == nil || *p.TradeType != "NATIVE" ||
		p.Mchid == nil || *p.Mchid != g.cfg.MerchantID ||
		p.Appid == nil || *p.Appid != g.cfg.AppID ||
		p.Amount == nil || p.Amount.Total == nil || p.Amount.Currency == nil || *p.Amount.Currency != "CNY" ||
		p.OutTradeNo == nil || p.TransactionId == nil {
		return nil, errDomesticPayment
	}
	return &domesticPayment{orderID: *p.OutTradeNo, provider: wechatPay, txn: *p.TransactionId, amountFen: *p.Amount.Total}, nil
}

func (d *domesticService) wechatNotification(g *wechatGateway) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if g.initErr != nil {
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		r.Body = http.MaxBytesReader(w, r.Body, webhookMaxBody)
		var tx payments.Transaction
		n, err := g.notify.ParseNotifyRequest(r.Context(), r, &tx)
		if err != nil {
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		if n.EventType != "TRANSACTION.SUCCESS" {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		payment, err := g.payment(&tx)
		if err == nil {
			err = d.settle(r.Context(), *payment)
		}
		if errors.Is(err, errDomesticPayment) {
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		if err != nil {
			d.d.Log.Error("WeChat Pay settlement failed", "request_id", httpx.RequestIDFrom(r.Context()))
			w.WriteHeader(http.StatusInternalServerError)
			return
		}
		w.WriteHeader(http.StatusNoContent)
	}
}
