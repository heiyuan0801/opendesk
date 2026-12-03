package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/platformmail"
)

type platformMailResponse struct {
	Body platformmail.PlatformMailSettings
}

func (s *svc) registerPlatformMail(api huma.API) {
	const path = "/v1/admin/platform-mail"
	op(s, api, huma.Operation{OperationID: "admin-platform-mail", Method: http.MethodGet,
		Path: path, Summary: "Read platform mail and registration settings"},
		func(ctx context.Context, _ *struct{}) (*platformMailResponse, error) {
			if _, err := require(ctx, PermAdminsManage); err != nil {
				return nil, err
			}
			settings, err := platformmail.Current(ctx, s.d)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformMailResponse{Body: settings}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-save-platform-mail", Method: http.MethodPut,
		Path: path, Summary: "Save platform mail and registration settings", MaxBodyBytes: 32 << 10},
		func(ctx context.Context, in *struct {
			Body platformmail.PlatformMailUpdate
		}) (*platformMailResponse, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:platform-mail:"+a.UserID.String(), 60, time.Hour); err != nil {
				return nil, err
			}
			input, err := platformmail.Normalize(ctx, s.d.Cfg, in.Body)
			if err != nil {
				return nil, err
			}
			var settings platformmail.PlatformMailSettings
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				var err error
				settings, err = platformmail.Save(ctx, tx, s.d.Cfg, s.d.Box, input)
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "platform_mail.updated", "instance", "platform-mail",
					map[string]any{"source": settings.Source, "signup_enabled": settings.SignupEnabled})
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &platformMailResponse{Body: settings}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-test-platform-mail", Method: http.MethodPost,
		Path: path + "/test", Summary: "Send a sample with the saved platform mail settings",
		DefaultStatus: http.StatusNoContent, MaxBodyBytes: 8 << 10},
		func(ctx context.Context, in *struct {
			Body struct {
				Recipient string `json:"recipient" maxLength:"320"`
			}
		}) (*struct{}, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:platform-mail-test:"+a.UserID.String(), 10, time.Hour); err != nil {
				return nil, err
			}
			if err := s.audit(ctx, s.d.DB.Pool, a, "platform_mail.test_requested", "instance", "platform-mail", nil); err != nil {
				return nil, httpx.Wrap(err)
			}
			if err := platformmail.Test(ctx, s.d, in.Body.Recipient); err != nil {
				return nil, httpx.Wrap(err)
			}
			return nil, nil
		})
}
