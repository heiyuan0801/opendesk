package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/platformtranslation"
)

type platformTranslationResponse struct {
	Body platformtranslation.PlatformTranslationSettings
}

type platformTranslationTestDraft struct {
	Settings *platformtranslation.PlatformTranslationUpdate `json:"settings,omitempty"`
}

type platformTranslationTestResponse struct {
	Body struct {
		Translation string `json:"translation"`
	}
}

func (s *svc) registerPlatformTranslation(api huma.API) {
	const path = "/v1/admin/platform-translation"
	op(s, api, huma.Operation{OperationID: "admin-platform-translation", Method: http.MethodGet,
		Path: path, Summary: "Read the instance translation settings"},
		func(ctx context.Context, _ *struct{}) (*platformTranslationResponse, error) {
			if _, err := require(ctx, PermAdminsManage); err != nil {
				return nil, err
			}
			settings, err := platformtranslation.Current(ctx, s.d)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformTranslationResponse{Body: settings}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-save-platform-translation", Method: http.MethodPut,
		Path: path, Summary: "Save the instance translation settings", MaxBodyBytes: 16 << 10},
		func(ctx context.Context, in *struct {
			Body platformtranslation.PlatformTranslationUpdate
		}) (*platformTranslationResponse, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:platform-translation:"+a.UserID.String(), 60, time.Hour); err != nil {
				return nil, err
			}
			input, err := platformtranslation.Normalize(ctx, s.d.Cfg, in.Body)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			var settings platformtranslation.PlatformTranslationSettings
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				var err error
				settings, err = platformtranslation.Save(ctx, tx, s.d.Box, input)
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "platform_translation.updated", "instance", "platform-translation",
					map[string]any{"enabled": settings.Enabled, "default_provider": settings.DefaultProvider})
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformTranslationResponse{Body: settings}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-test-platform-translation", Method: http.MethodPost,
		Path: path + "/test", Summary: "Translate a synthetic sample without changing settings", MaxBodyBytes: 16 << 10},
		func(ctx context.Context, in *struct {
			Body *platformTranslationTestDraft
		}) (*platformTranslationTestResponse, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:platform-translation-test:"+a.UserID.String(), 20, time.Hour); err != nil {
				return nil, err
			}
			var settings *platformtranslation.PlatformTranslationUpdate
			if in.Body != nil {
				settings = in.Body.Settings
			}
			translated, err := platformtranslation.Test(ctx, s.d, settings)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			out := &platformTranslationTestResponse{}
			out.Body.Translation = translated
			return out, nil
		})
}
