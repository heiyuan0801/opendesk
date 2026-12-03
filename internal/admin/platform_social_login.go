package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/platformsocial"
)

func (s *svc) registerPlatformSocialLogin(api huma.API) {
	const path = "/v1/admin/platform-social-login"
	type providerList struct {
		Providers []platformsocial.SocialLoginProvider `json:"providers"`
	}
	op(s, api, huma.Operation{OperationID: "admin-platform-social-login", Method: http.MethodGet,
		Path: path, Summary: "Read platform sign-in settings"}, func(ctx context.Context, _ *struct{}) (*struct{ Body providerList }, error) {
		if _, err := require(ctx, PermAdminsManage); err != nil {
			return nil, err
		}
		providers, err := platformsocial.Views(ctx, s.d)
		if err != nil {
			return nil, httpx.Wrap(err)
		}
		return &struct{ Body providerList }{Body: providerList{Providers: providers}}, nil
	})

	op(s, api, huma.Operation{OperationID: "admin-save-platform-social-login", Method: http.MethodPut,
		Path: path + "/{provider}", Summary: "Save platform sign-in settings", MaxBodyBytes: 8 << 10},
		func(ctx context.Context, in *struct {
			Provider string `path:"provider" enum:"google,github,x"`
			Body     platformsocial.SocialLoginUpdate
		}) (*struct {
			Body platformsocial.SocialLoginProvider
		}, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:platform-social-login:"+a.UserID.String(), 60, time.Hour); err != nil {
				return nil, err
			}
			var provider platformsocial.SocialLoginProvider
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				provider, err = platformsocial.Save(ctx, s.d, tx, in.Provider, in.Body)
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "platform_social_login.updated", "instance", in.Provider, map[string]any{"enabled": provider.Enabled})
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct {
				Body platformsocial.SocialLoginProvider
			}{Body: provider}, nil
		})
}
