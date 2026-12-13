package billing

import (
	"context"
	"net/http"
	"slices"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/audit"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/plan"
)

const (
	epayWeChat     = "wxpay"
	microPerUSCent = 10_000
)

type domesticTopUpOffer struct {
	CNYFenPerUSD int64    `json:"cny_fen_per_usd"`
	PayTypes     []string `json:"pay_types"`
}

type domesticTopUpInput struct {
	PayType           string `json:"pay_type" enum:"alipay,wxpay"`
	AmountUSDCents    int64  `json:"amount_usd_cents" minimum:"500" maximum:"500000"`
	ExpectedAmountFen int64  `json:"expected_amount_fen" minimum:"1" maximum:"2147483647"`
}

func (d *domesticService) registerTopUp(api huma.API, tags []string) {
	huma.Register(api, huma.Operation{OperationID: "create-domestic-ai-top-up", Method: http.MethodPost,
		Path: "/v1/billing/domestic/top-up", Summary: "Start a CNY AI top-up through EPay", Tags: tags},
		func(ctx context.Context, in *struct{ Body domesticTopUpInput }) (*domesticOrderResponse, error) {
			p, err := requireBillingAdmin(ctx)
			if err != nil {
				return nil, err
			}
			if !d.d.Limiter.Allow("billing:domestic:create:"+p.WorkspaceID.String(), 20, time.Hour) {
				return nil, httpx.E(http.StatusTooManyRequests, "rate_limited", "Too many orders. Try again later.")
			}
			o, err := d.createTopUp(ctx, p.WorkspaceID, in.Body)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &domesticOrderResponse{o}, nil
		})
}

func (d *domesticService) topUpOffer() *domesticTopUpOffer {
	cfg := d.d.Cfg.DomesticPayments.EPay
	if d.gateways[epay] == nil || cfg == nil || !cfg.TopUp.Enabled() {
		return nil
	}
	offer := &domesticTopUpOffer{CNYFenPerUSD: cfg.TopUp.CNYFenPerUSD}
	if cfg.TopUp.Alipay {
		offer.PayTypes = append(offer.PayTypes, alipay)
	}
	if cfg.TopUp.WeChat {
		offer.PayTypes = append(offer.PayTypes, epayWeChat)
	}
	return offer
}

func (d *domesticService) createTopUp(ctx context.Context, wid uuid.UUID, in domesticTopUpInput) (domesticOrder, error) {
	offer := d.topUpOffer()
	if offer == nil {
		return domesticOrder{}, errTopUpUnavailable()
	}
	if !slices.Contains(offer.PayTypes, in.PayType) {
		return domesticOrder{}, httpx.E(http.StatusUnprocessableEntity, "payment_method_unavailable", "This payment method is unavailable.")
	}
	if in.AmountUSDCents < int64(MinTopUp)/microPerUSCent || in.AmountUSDCents > int64(MaxTopUp)/microPerUSCent {
		return domesticOrder{}, httpx.Validation("The AI top-up must be from 5 to 5000 US dollars.")
	}
	// Charge whole fen, rounding up when the selected US cents cost a fraction of a fen.
	fen := (in.AmountUSDCents*offer.CNYFenPerUSD + 99) / 100
	if fen != in.ExpectedAmountFen {
		return domesticOrder{}, httpx.E(http.StatusConflict, "top_up_price_changed", "The CNY price has changed. Review it and try again.")
	}
	return d.startCheckout(ctx, d.gateways[epay], domesticOrder{Provider: epay, Kind: topUpKind, PayType: in.PayType,
		workspace: wid, AmountFen: fen, aiMicroUSD: plan.Micro(in.AmountUSDCents * microPerUSCent)})
}

// The workspace lock serializes reservations. The same method and quote resume the current
// checkout within its window. Another method or a later attempt can open a new top-up order.
func pendingDomesticTopUp(ctx context.Context, tx pgx.Tx, o domesticOrder) (domesticOrder, error) {
	pending, err := scanDomestic(tx.QueryRow(ctx, `SELECT `+domesticColumns+` FROM domestic_billing_orders
		WHERE workspace_id = $1 AND kind = 'top_up' AND pay_type = $2 AND ai_micro_usd = $3 AND amount_fen = $4
			AND paid_at IS NULL AND closed_at IS NULL AND expires_at > now()
		ORDER BY created_at DESC, id DESC LIMIT 1`, o.workspace, o.PayType, o.aiMicroUSD, o.AmountFen))
	if db.IsNotFound(err) {
		return domesticOrder{}, nil
	}
	if err == nil && pending.CheckoutURL == "" {
		return domesticOrder{}, httpx.E(http.StatusConflict, "billing_checkout_pending", "This checkout is being prepared. Try again in a moment.")
	}
	return pending, err
}

func settleDomesticTopUp(ctx context.Context, tx pgx.Tx, o domesticOrder) error {
	granted, err := plan.Grant(ctx, tx, o.workspace, o.aiMicroUSD, "epay_top_up", "epay:"+o.ID)
	if err != nil || !granted {
		return err
	}
	if err := rearmNotices(ctx, tx, o.workspace); err != nil {
		return err
	}
	return audit.Log(ctx, tx, nil, o.workspace, "billing.ai_top_up_purchased", "workspace", &o.workspace,
		map[string]any{"usd": o.AIUSD, "amount_fen": o.AmountFen, "provider": o.Provider, "pay_type": o.PayType, "order_id": o.ID})
}
