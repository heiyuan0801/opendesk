package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/ai"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type platformAIResponse struct{ Body ai.PlatformAIView }
type platformAIProbeResponse struct{ Body *ai.ProviderTest }

func (s *svc) registerPlatformAI(api huma.API) {
	const path = "/v1/admin/platform-ai"
	limited := func(ctx context.Context) (*Admin, error) {
		a, err := require(ctx, PermAdminsManage)
		if err != nil {
			return nil, err
		}
		return a, s.limitShared(ctx, "admin:platform-ai:"+a.UserID.String(), 40, time.Hour)
	}
	op(s, api, huma.Operation{OperationID: "admin-platform-ai", Method: http.MethodGet,
		Path: path, Summary: "Read the instance AI provider and pricing settings"},
		func(ctx context.Context, _ *struct{}) (*platformAIResponse, error) {
			if _, err := require(ctx, PermAdminsManage); err != nil {
				return nil, err
			}
			view, err := ai.For(s.d).PlatformAISettings(ctx)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformAIResponse{Body: view}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-platform-ai-models", Method: http.MethodPost,
		Path: path + "/models", Summary: "List instance AI models from the draft endpoint", MaxBodyBytes: 16 << 10},
		func(ctx context.Context, in *struct{ Body ai.PlatformAIConnection }) (*platformAIProbeResponse, error) {
			if _, err := limited(ctx); err != nil {
				return nil, err
			}
			result, err := ai.For(s.d).PlatformAIModels(ctx, in.Body)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformAIProbeResponse{Body: result}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-test-platform-ai", Method: http.MethodPost,
		Path: path + "/test", Summary: "Test the instance AI models with a synthetic prompt", MaxBodyBytes: 16 << 10},
		func(ctx context.Context, in *struct{ Body ai.PlatformAIProbe }) (*platformAIProbeResponse, error) {
			if _, err := limited(ctx); err != nil {
				return nil, err
			}
			result, err := ai.For(s.d).TestPlatformAI(ctx, in.Body)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformAIProbeResponse{Body: result}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-save-platform-ai", Method: http.MethodPut,
		Path: path, Summary: "Save the instance AI provider and pricing settings", MaxBodyBytes: 64 << 10},
		func(ctx context.Context, in *struct{ Body ai.PlatformAIUpdate }) (*platformAIResponse, error) {
			a, err := limited(ctx)
			if err != nil {
				return nil, err
			}
			service := ai.For(s.d)
			change, err := service.PreparePlatformAI(ctx, in.Body)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			var view ai.PlatformAIView
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				view, err = service.SavePlatformAI(ctx, tx, change)
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "platform_ai.updated", "instance", "platform-ai",
					map[string]any{"revision": view.Revision, "use_deployment": view.UseDeployment,
						"usage_markup": view.Pricing.UsageMarkup, "model_price_count": len(view.Pricing.ModelPrices)})
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformAIResponse{Body: view}, nil
		})
}
