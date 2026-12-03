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

func (s *svc) registerOrderHistory(api huma.API, path string) {
	op(s, api, huma.Operation{OperationID: "admin-import-order-history", Method: http.MethodPost, Path: path + "/import",
		Summary: "Import a page of Stripe orders for a workspace"},
		func(ctx context.Context, in *struct {
			Body struct {
				WorkspaceID string `json:"workspace_id" format:"uuid"`
				Cursor      string `json:"cursor,omitempty" maxLength:"512"`
			}
		}) (*struct {
			Body billing.StripeOrderHistoryPage
		}, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			wid, err := uuid.Parse(in.Body.WorkspaceID)
			if err != nil || wid == uuid.Nil {
				return nil, httpx.Validation("Enter a workspace UUID.")
			}
			if err := s.limitShared(ctx, "admin:stripe_order_history:"+a.UserID.String(), 120, time.Hour); err != nil {
				return nil, err
			}
			page, err := billing.ImportStripeOrderHistory(ctx, s.d, wid, in.Body.Cursor,
				func(tx pgx.Tx, imported int) error {
					return s.audit(ctx, tx, a, "billing.order_history_imported", "workspace", wid.String(),
						map[string]any{"provider": "stripe", "imported": imported})
				})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct {
				Body billing.StripeOrderHistoryPage
			}{page}, nil
		})
}
