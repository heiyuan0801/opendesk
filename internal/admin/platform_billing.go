package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/billing"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type platformBillingResponse struct {
	Body billing.PlatformBillingView
}

func (s *svc) registerPlatformBilling(api huma.API) {
	const path = "/v1/admin/platform-billing"
	op(s, api, huma.Operation{OperationID: "admin-platform-billing", Method: http.MethodGet,
		Path: path, Summary: "Read platform plans and payment settings"},
		func(ctx context.Context, _ *struct{}) (*platformBillingResponse, error) {
			if _, err := require(ctx, PermAdminsManage); err != nil {
				return nil, err
			}
			settings, err := billing.ReadPlatformSettings(ctx, s.d)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformBillingResponse{Body: settings}, nil
		})
	op(s, api, huma.Operation{OperationID: "admin-save-platform-billing", Method: http.MethodPut,
		Path: path, Summary: "Save platform plans and payment settings", MaxBodyBytes: 192 << 10},
		func(ctx context.Context, in *struct{ Body billing.PlatformBillingUpdate }) (*platformBillingResponse, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:platform-billing:"+a.UserID.String(), 30, time.Hour); err != nil {
				return nil, err
			}
			var view billing.PlatformBillingView
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				view, err = billing.SavePlatformSettings(ctx, tx, s.d, in.Body)
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "platform_billing.updated", "instance", "platform-billing", map[string]any{"revision": view.Revision})
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformBillingResponse{Body: view}, nil
		})
}
