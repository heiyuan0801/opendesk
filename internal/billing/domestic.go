package billing

import (
	"context"
	"errors"
	"net/http"
	"regexp"
	"strings"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/go-chi/chi/v5"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/audit"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/growth"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/plan"
)

const (
	wechatPay        = "wechat_pay"
	alipay           = "alipay"
	epay             = "epay"
	prepaidKind      = "prepaid"
	orderTTL         = 15 * time.Minute
	alipayHook       = "/v1/billing/domestic/alipay/webhook"
	wechatHook       = "/v1/billing/domestic/wechat-pay/webhook"
	epayHook         = "/v1/billing/domestic/epay/webhook"
	checkoutRedirect = "redirect"
	checkoutQR       = "qr"
)

var merchantOrderID = regexp.MustCompile(`^[a-f0-9]{32}$`)

type domesticGateway interface {
	checkout(context.Context, domesticOrder) (domesticCheckout, error)
	check(context.Context, string, bool) (*domesticPayment, bool, error)
}

type domesticCheckout struct{ URL, Mode string }

type domesticService struct {
	*svc
	gateways map[string]domesticGateway
}

type domesticOffer struct {
	Plan      string `json:"plan" enum:"pro,premium"`
	Interval  string `json:"interval" enum:"month,year"`
	AmountFen int64  `json:"amount_fen"`
}

type domesticOrder struct {
	ID           string     `json:"id"`
	Provider     string     `json:"provider" enum:"wechat_pay,alipay,epay"`
	Kind         string     `json:"kind" enum:"prepaid,top_up"`
	Plan         string     `json:"plan,omitempty" enum:"pro,premium"`
	TermMonths   int        `json:"term_months,omitempty"`
	PayType      string     `json:"pay_type,omitempty" enum:"alipay,wxpay"`
	AIUSD        float64    `json:"ai_usd,omitempty"`
	AmountFen    int64      `json:"amount_fen"`
	CheckoutURL  string     `json:"checkout_url,omitempty"`
	CheckoutMode string     `json:"checkout_mode,omitempty" enum:"redirect,qr"`
	ExpiresAt    time.Time  `json:"expires_at"`
	PaidAt       *time.Time `json:"paid_at"`
	ClosedAt     *time.Time `json:"closed_at"`
	workspace    uuid.UUID
	txn          *string
	aiMicroUSD   plan.Micro
}

type domesticPayment struct {
	orderID, provider, txn, payType string
	amountFen                       int64
}

func (o domesticOrder) matchesPayment(p domesticPayment) bool {
	return o.ID == p.orderID && o.Provider == p.provider && o.AmountFen == p.amountFen &&
		(o.PayType == "" || o.PayType == p.payType)
}

type domesticTerm struct {
	Plan      string    `json:"plan" enum:"pro,premium"`
	ExpiresAt time.Time `json:"expires_at"`
}

type domesticOffers struct {
	Providers []string            `json:"providers"`
	Offers    []domesticOffer     `json:"offers"`
	Terms     []domesticTerm      `json:"terms"`
	Orders    []domesticOrder     `json:"orders"`
	AITopUp   *domesticTopUpOffer `json:"ai_top_up,omitempty"`
}

type domesticOrderResponse struct{ Body domesticOrder }

func (s *svc) registerDomestic(api huma.API, r chi.Router) {
	d := &domesticService{svc: s, gateways: map[string]domesticGateway{}}
	s.domestic = d
	cfg := s.d.Cfg
	if cfg.DomesticPaymentsEnabled() {
		if a := cfg.DomesticPayments.Alipay; a != nil {
			p := newAlipay(a, cfg.APIURL, cfg.AppURL)
			d.gateways[alipay] = p
			r.Post(alipayHook, d.alipayNotification(p))
		}
		if w := cfg.DomesticPayments.Wechat; w != nil {
			p := newWechatPay(w, cfg.APIURL)
			d.gateways[wechatPay] = p
			r.Post(wechatHook, d.wechatNotification(p))
		}
		if e := cfg.DomesticPayments.EPay; e != nil {
			p := newEPay(e, cfg.APIURL, cfg.AppURL, !cfg.IsProduction())
			d.gateways[epay] = p
			r.Get(epayHook, d.epayNotification(p))
			r.Post(epayHook, d.epayNotification(p))
		}
	}

	tags := []string{"Billing"}
	huma.Register(api, huma.Operation{OperationID: "domestic-billing-offers", Method: http.MethodGet,
		Path: "/v1/billing/domestic", Summary: "List CNY billing offers and recent orders", Tags: tags},
		func(ctx context.Context, _ *struct{}) (*struct{ Body domesticOffers }, error) {
			p, err := requireBillingAdmin(ctx)
			if err != nil {
				return nil, err
			}
			offers, err := d.offers(ctx, p.WorkspaceID)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body domesticOffers }{offers}, nil
		})
	huma.Register(api, huma.Operation{OperationID: "create-domestic-billing-order", Method: http.MethodPost,
		Path: "/v1/billing/domestic/orders", Summary: "Start a prepaid CNY order", Tags: tags},
		func(ctx context.Context, in *struct {
			Body struct {
				Provider string `json:"provider" enum:"wechat_pay,alipay,epay"`
				Plan     string `json:"plan" enum:"pro,premium"`
				Interval string `json:"interval" enum:"month,year"`
			}
		}) (*domesticOrderResponse, error) {
			p, err := requireBillingAdmin(ctx)
			if err != nil {
				return nil, err
			}
			if !d.d.Limiter.Allow("billing:domestic:create:"+p.WorkspaceID.String(), 20, time.Hour) {
				return nil, httpx.E(http.StatusTooManyRequests, "rate_limited", "Too many orders. Try again later.")
			}
			o, err := d.create(ctx, p.WorkspaceID, in.Body.Provider, in.Body.Plan, in.Body.Interval)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &domesticOrderResponse{o}, nil
		})
	d.registerTopUp(api, tags)
	huma.Register(api, huma.Operation{OperationID: "check-domestic-billing-order", Method: http.MethodPost,
		Path: "/v1/billing/domestic/orders/{id}/check", Summary: "Check a CNY order with its payment provider", Tags: tags},
		func(ctx context.Context, in *struct {
			ID string `path:"id"`
		}) (*domesticOrderResponse, error) {
			p, err := requireBillingAdmin(ctx)
			if err != nil {
				return nil, err
			}
			if !d.d.Limiter.Allow("billing:domestic:check:"+p.WorkspaceID.String(), 12, time.Minute) {
				return nil, httpx.E(http.StatusTooManyRequests, "rate_limited", "Too many payment checks. Try again later.")
			}
			o, err := d.check(ctx, p.WorkspaceID, in.ID)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &domesticOrderResponse{o}, nil
		})
}

func (d *domesticService) offers(ctx context.Context, wid uuid.UUID) (domesticOffers, error) {
	out := domesticOffers{Providers: []string{}, Offers: []domesticOffer{}, Terms: []domesticTerm{}, Orders: []domesticOrder{}, AITopUp: d.topUpOffer()}
	for _, provider := range []string{alipay, wechatPay, epay} {
		if d.gateways[provider] != nil {
			out.Providers = append(out.Providers, provider)
		}
	}
	if len(out.Providers) > 0 {
		for _, p := range d.d.Cfg.DomesticPayments.Prices {
			out.Offers = append(out.Offers, domesticOffer{Plan: p.Plan, Interval: p.Interval, AmountFen: p.Fen})
		}
	}
	q := d.d.DB.Pool
	terms, err := q.Query(ctx, `SELECT plan, expires_at FROM domestic_billing_terms
		WHERE workspace_id = $1 AND expires_at > now() ORDER BY plan, expires_at`, wid)
	if err != nil {
		return out, err
	}
	for terms.Next() {
		var t domesticTerm
		if err := terms.Scan(&t.Plan, &t.ExpiresAt); err != nil {
			terms.Close()
			return out, err
		}
		out.Terms = append(out.Terms, t)
	}
	if err := terms.Err(); err != nil {
		return out, err
	}
	rows, err := q.Query(ctx, `SELECT `+domesticColumns+` FROM (VALUES ('prepaid'), ('top_up')) AS categories(product_kind)
		CROSS JOIN LATERAL (SELECT * FROM domestic_billing_orders WHERE workspace_id = $1 AND kind = product_kind
			ORDER BY created_at DESC, id DESC LIMIT 10) AS recent ORDER BY created_at DESC, id DESC`, wid)
	if err != nil {
		return out, err
	}
	defer rows.Close()
	for rows.Next() {
		o, err := scanDomestic(rows)
		if err != nil {
			return out, err
		}
		out.Orders = append(out.Orders, o)
	}
	return out, rows.Err()
}

func domesticCheckoutError() error {
	return httpx.E(http.StatusBadGateway, "payment_provider_unavailable", "The payment provider is unavailable. Try again later.")
}

func (d *domesticService) create(ctx context.Context, wid uuid.UUID, provider, planName, interval string) (domesticOrder, error) {
	p := d.gateways[provider]
	if p == nil {
		return domesticOrder{}, httpx.E(http.StatusUnprocessableEntity, "payment_method_unavailable", "This payment method is unavailable.")
	}
	var fen int64
	for _, offer := range d.d.Cfg.DomesticPayments.Prices {
		if offer.Plan == planName && offer.Interval == interval {
			fen = offer.Fen
			break
		}
	}
	if fen == 0 {
		return domesticOrder{}, errPlanNotPriced()
	}
	if err := d.reconcileStripeReservation(ctx, wid); err != nil {
		return domesticOrder{}, err
	}
	if err := d.reconcileExpiredPrepaidOrders(ctx, wid); err != nil {
		return domesticOrder{}, err
	}
	months := 1
	if interval == "year" {
		months = 12
	}
	return d.startCheckout(ctx, p, domesticOrder{Provider: provider, Kind: prepaidKind, Plan: planName, TermMonths: months,
		AmountFen: fen, workspace: wid})
}

func (d *domesticService) startCheckout(ctx context.Context, p domesticGateway, o domesticOrder) (domesticOrder, error) {
	o.ID = strings.ReplaceAll(uuid.NewString(), "-", "")
	o.ExpiresAt = time.Now().UTC().Truncate(time.Second).Add(orderTTL)
	var existing domesticOrder
	err := d.d.DB.Tx(ctx, func(tx pgx.Tx) error {
		if err := protectCheckoutCutover(ctx, tx, d.d, o.Provider); err != nil {
			return err
		}
		if err := lockBillingWorkspace(ctx, tx, o.workspace); err != nil {
			return err
		}
		if o.Kind == topUpKind {
			var err error
			existing, err = pendingDomesticTopUp(ctx, tx, o)
			if err != nil || existing.ID != "" {
				return err
			}
		} else if err := rejectDomesticCheckout(ctx, tx, o.workspace, o.Plan); err != nil {
			return err
		}
		_, err := tx.Exec(ctx, `INSERT INTO domestic_billing_orders
			(id, workspace_id, provider, kind, plan, term_months, amount_fen, expires_at, ai_micro_usd, pay_type)
			VALUES ($1, $2, $3, $4, NULLIF($5, ''), NULLIF($6, 0), $7, $8, $9, $10)`,
			o.ID, o.workspace, o.Provider, o.Kind, o.Plan, o.TermMonths, o.AmountFen, o.ExpiresAt, o.aiMicroUSD, o.PayType)
		return err
	})
	if err != nil || existing.ID != "" {
		return existing, err
	}
	checkout, err := p.checkout(ctx, o)
	updateCtx, cancel := context.WithTimeout(context.WithoutCancel(ctx), 3*time.Second)
	defer cancel()
	q := d.d.DB.Pool
	if err != nil {
		_, cleanupErr := q.Exec(updateCtx, `UPDATE domestic_billing_orders SET expires_at = now()
			WHERE workspace_id = $1 AND id = $2 AND checkout_url IS NULL`, o.workspace, o.ID)
		if cleanupErr != nil {
			d.d.Log.Error("CNY checkout reservation cleanup failed", "request_id", httpx.RequestIDFrom(ctx))
		}
		return domesticOrder{}, domesticCheckoutError()
	}
	return scanDomestic(q.QueryRow(updateCtx, `UPDATE domestic_billing_orders SET checkout_url = $3, checkout_mode = $4
		WHERE workspace_id = $1 AND id = $2 RETURNING `+domesticColumns, o.workspace, o.ID, checkout.URL, checkout.Mode))
}

func (d *domesticService) check(ctx context.Context, wid uuid.UUID, id string) (domesticOrder, error) {
	if !merchantOrderID.MatchString(id) {
		return domesticOrder{}, httpx.E(http.StatusNotFound, "payment_not_found", "Payment order not found.")
	}
	q := d.d.DB.Pool
	getOrder := func() (domesticOrder, error) {
		o, err := scanDomestic(q.QueryRow(ctx, `SELECT `+domesticColumns+` FROM domestic_billing_orders
			WHERE workspace_id = $1 AND id = $2`, wid, id))
		if db.IsNotFound(err) {
			return o, httpx.E(http.StatusNotFound, "payment_not_found", "Payment order not found.")
		}
		return o, err
	}
	o, err := getOrder()
	if err != nil || o.PaidAt != nil || o.ClosedAt != nil {
		return o, err
	}
	if err := d.reconcileOrder(ctx, o); err != nil {
		return o, err
	}
	return getOrder()
}

func (d *domesticService) reconcileOrder(ctx context.Context, o domesticOrder) error {
	p := d.gateways[o.Provider]
	if p == nil {
		return domesticCheckoutError()
	}
	payment, closed, err := p.check(ctx, o.ID, !o.ExpiresAt.After(time.Now()))
	if err != nil {
		return domesticCheckoutError()
	}
	if closed {
		_, err := d.d.DB.Pool.Exec(ctx, `UPDATE domestic_billing_orders SET closed_at = now()
			WHERE workspace_id = $1 AND id = $2 AND paid_at IS NULL`, o.workspace, o.ID)
		return err
	}
	if payment == nil {
		return nil
	}
	if !o.matchesPayment(*payment) {
		return domesticCheckoutError()
	}
	return d.settle(ctx, *payment)
}

// A displayed order remains a payment risk after its local timer. Verify the
// provider status before the customer can start a new checkout.
func (d *domesticService) reconcileExpiredPrepaidOrders(ctx context.Context, wid uuid.UUID) error {
	rows, err := d.d.DB.Pool.Query(ctx, `SELECT `+domesticColumns+` FROM domestic_billing_orders
		WHERE workspace_id = $1 AND kind = 'prepaid' AND expires_at <= now() AND checkout_url IS NOT NULL
		AND paid_at IS NULL AND closed_at IS NULL ORDER BY expires_at DESC LIMIT 3`, wid)
	if err != nil {
		return err
	}
	orders, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (domesticOrder, error) {
		return scanDomestic(row)
	})
	if err != nil {
		return err
	}
	for _, order := range orders {
		if err := d.reconcileOrder(ctx, order); err != nil {
			return err
		}
	}
	return nil
}

const domesticColumns = `id, workspace_id, provider, kind, COALESCE(plan, ''), COALESCE(term_months, 0), amount_fen,
	COALESCE(checkout_url, ''), checkout_mode, expires_at, paid_at, transaction_id, closed_at, ai_micro_usd, pay_type`

type domesticScanner interface{ Scan(...any) error }

func scanDomestic(row domesticScanner) (domesticOrder, error) {
	var o domesticOrder
	err := row.Scan(&o.ID, &o.workspace, &o.Provider, &o.Kind, &o.Plan, &o.TermMonths, &o.AmountFen,
		&o.CheckoutURL, &o.CheckoutMode, &o.ExpiresAt, &o.PaidAt, &o.txn, &o.ClosedAt, &o.aiMicroUSD, &o.PayType)
	o.AIUSD = o.aiMicroUSD.USD()
	return o, err
}

var errDomesticPayment = errors.New("domestic payment does not match the merchant order")

func (d *domesticService) settle(ctx context.Context, paid domesticPayment) error {
	if !merchantOrderID.MatchString(paid.orderID) || paid.txn == "" || len(paid.txn) > 64 || paid.amountFen <= 0 {
		return errDomesticPayment
	}
	// Payment confirmation stays independent of Stripe latency. The billing page refreshes
	// displayed prices from its usual endpoint after confirmation.
	var prices Prices
	if d.prices.mu.TryLock() {
		prices = d.prices.value
		d.prices.mu.Unlock()
	}
	return d.d.DB.Tx(ctx, func(tx pgx.Tx) error {
		var wid uuid.UUID
		err := tx.QueryRow(ctx, `SELECT workspace_id FROM domestic_billing_orders WHERE id = $1`, paid.orderID).Scan(&wid)
		if db.IsNotFound(err) {
			return errDomesticPayment
		}
		if err != nil {
			return err
		}
		if err := lockBillingWorkspace(ctx, tx, wid); err != nil {
			return err
		}
		o, err := scanDomestic(tx.QueryRow(ctx, `SELECT `+domesticColumns+` FROM domestic_billing_orders WHERE id = $1 FOR UPDATE`, paid.orderID))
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
			if *o.txn != paid.txn {
				return errDomesticPayment
			}
			return nil
		}
		_, err = tx.Exec(ctx, `UPDATE domestic_billing_orders SET paid_at = now(), transaction_id = $2 WHERE id = $1`, o.ID, paid.txn)
		if err != nil {
			return err
		}
		if o.Kind == topUpKind {
			if err := settleDomesticTopUp(ctx, tx, o); err != nil {
				return err
			}
			return d.publish(ctx, tx, o.workspace, prices)
		}
		_, err = tx.Exec(ctx, `INSERT INTO domestic_billing_terms(workspace_id, plan, expires_at)
			VALUES ($1, $2, now() + make_interval(months => $3))
			ON CONFLICT (workspace_id, plan) DO UPDATE
			SET expires_at = GREATEST(domestic_billing_terms.expires_at, now()) + make_interval(months => $3)`,
			o.workspace, o.Plan, o.TermMonths)
		if err != nil {
			return err
		}
		if err := growth.RecordPurchase(ctx, tx, growth.Purchase{
			WorkspaceID: o.workspace, Provider: o.Provider, PaymentID: o.ID, AmountMinor: paid.amountFen, Currency: "CNY",
		}); err != nil {
			return err
		}
		if err := audit.Log(ctx, tx, nil, o.workspace, "billing.prepaid_purchased", "workspace", &o.workspace,
			map[string]any{"provider": o.Provider, "plan": o.Plan, "term_months": o.TermMonths, "amount_fen": o.AmountFen}); err != nil {
			return err
		}
		return d.publish(ctx, tx, o.workspace, prices)
	})
}
