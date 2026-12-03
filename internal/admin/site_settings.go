package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/images"
	"github.com/useopendesk/opendesk/internal/sitebrand"
)

type siteSettingsResponse struct{ Body sitebrand.SiteSettings }

type siteImage struct {
	URL string `json:"url"`
}

func (s *svc) registerSiteSettings(api huma.API) {
	const path = "/v1/admin/site-settings"
	op(s, api, huma.Operation{OperationID: "admin-site-settings", Method: http.MethodGet,
		Path: path, Summary: "Read website branding"},
		func(ctx context.Context, _ *struct{}) (*siteSettingsResponse, error) {
			if _, err := require(ctx, PermAdminsManage); err != nil {
				return nil, err
			}
			brand, err := sitebrand.Effective(ctx, s.d)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &siteSettingsResponse{Body: sitebrand.SiteSettings(brand)}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-save-site-settings", Method: http.MethodPut,
		Path: path, Summary: "Save website branding", MaxBodyBytes: 64 << 10},
		func(ctx context.Context, in *struct{ Body sitebrand.SiteSettings }) (*siteSettingsResponse, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:site-settings:"+a.UserID.String(), 120, time.Hour); err != nil {
				return nil, err
			}
			brand, err := sitebrand.Normalize(config.Brand(in.Body), s.d.Cfg)
			if err != nil {
				return nil, err
			}
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				var err error
				brand, err = sitebrand.Save(ctx, tx, s.d.Cfg, brand)
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "site_settings.updated", "instance", "site-settings", nil)
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &siteSettingsResponse{Body: sitebrand.SiteSettings(brand)}, nil
		})

	op(s, api, images.UploadOperation(api, huma.Operation{OperationID: "admin-upload-site-image", Method: http.MethodPost,
		Path: path + "/images/{kind}", Summary: "Stage a website logo or icon", DefaultStatus: http.StatusCreated}),
		func(ctx context.Context, in *struct {
			Kind string `path:"kind" enum:"logo,icon"`
			images.UploadInput
		}) (*struct{ Body siteImage }, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limitShared(ctx, "admin:site-images:"+a.UserID.String(), 30, time.Hour); err != nil {
				return nil, err
			}
			var img images.Processed
			if in.Kind == "logo" {
				img, err = images.ReadUnpaddedUpload(&in.UploadInput)
			} else {
				img, err = images.ReadUpload(&in.UploadInput, images.Contain)
			}
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			owner := images.Owner{Type: images.OwnerSite, Slot: in.Kind}
			id, prefix, err := images.Put(ctx, s.d.Storage, owner, img)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				if err := images.Insert(ctx, tx, owner, id, prefix, "upload", img.SHA256); err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "site_settings.image_uploaded", "instance", "site-settings", map[string]any{"kind": in.Kind})
			})
			if err != nil {
				images.Discard(s.d.Storage, prefix)
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body siteImage }{Body: siteImage{URL: sitebrand.ImageURL(s.d.Cfg, id)}}, nil
		})
}
