package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/billing"
	"github.com/useopendesk/opendesk/internal/httpx"
)

func (s *svc) registerOrders(api huma.API) {
	const path = "/v1/admin/orders"
	s.registerOrderHistory(api, path)
	op(s, api, huma.Operation{OperationID: "admin-list-orders", Method: http.MethodGet, Path: path, Summary: "List payment orders"},
		func(ctx context.Context, in *struct {
			httpx.ListParams
			Provider string `query:"provider" enum:"stripe,wechat_pay,alipay,epay"`
			Status   string `query:"status" enum:"pending,paid,failed,expired,partially_refunded,refunded,refund_pending"`
		}) (*struct {
			Body httpx.Page[billing.PaymentOrder]
		}, error) {
			if _, err := require(ctx, PermRead); err != nil {
				return nil, err
			}
			page, err := billing.ListPaymentOrders(ctx, s.d, in.Cursor, in.Provider, in.Status, in.Limit)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct {
				Body httpx.Page[billing.PaymentOrder]
			}{page}, nil
		})
	op(s, api, huma.Operation{OperationID: "admin-refund-order", Method: http.MethodPost, Path: path + "/{id}/refund", Summary: "Request a Stripe payment refund"},
		func(ctx context.Context, in *struct {
			ID   string `path:"id" maxLength:"120"`
			Body struct {
				RequestID   string `json:"request_id" format:"uuid"`
				AmountMinor *int64 `json:"amount_minor,omitempty" minimum:"1" doc:"Minor units. Omit for the entire remaining amount."`
			}
		}) (*struct{ Body billing.PaymentOrder }, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			id, err := uuid.Parse(in.Body.RequestID)
			if err != nil || id == uuid.Nil {
				return nil, httpx.Validation("Enter a refund request UUID.")
			}
			if err := s.limitShared(ctx, "admin:refund:"+a.UserID.String(), 40, time.Hour); err != nil {
				return nil, err
			}
			order, err := billing.RefundPaymentOrder(ctx, s.d, in.ID, id, in.Body.AmountMinor,
				func(tx pgx.Tx, order billing.PaymentOrder, amount int64) error {
					return s.audit(ctx, tx, a, "billing.refund_requested", "workspace", order.Workspace.ID.String(),
						map[string]any{"order_id": order.ID, "request_id": id, "amount_minor": amount, "currency": order.Currency})
				})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body billing.PaymentOrder }{order}, nil
		})
}
