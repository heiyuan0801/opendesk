package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/ai"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/sitepolicy"
)

type SitePolicySettings struct {
	Documents            []sitepolicy.Document `json:"documents"`
	Languages            []sitepolicy.Language `json:"languages"`
	PublicBaseURL        string                `json:"public_base_url"`
	TranslationAvailable bool                  `json:"translation_available"`
}

type sitePolicySave struct {
	Title  string `json:"title,omitempty" maxLength:"200"`
	Body   string `json:"body,omitempty" maxLength:"16000"`
	Action string `json:"action" enum:"draft,publish,unpublish"`
}

type sitePolicyTranslation struct {
	Source string `json:"source_language" maxLength:"35"`
	Target string `json:"target_language" maxLength:"35"`
	sitepolicy.Content
}

func (s *svc) registerSitePolicies(api huma.API) {
	op(s, api, huma.Operation{OperationID: "admin-site-policies", Method: http.MethodGet,
		Path: "/v1/admin/site-policies", Summary: "List website policies and drafts"},
		func(ctx context.Context, _ *struct{}) (*struct{ Body SitePolicySettings }, error) {
			if _, err := require(ctx, PermAdminsManage); err != nil {
				return nil, err
			}
			documents, err := sitepolicy.List(ctx, s.d.DB.Pool)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body SitePolicySettings }{Body: SitePolicySettings{
				Documents: documents, Languages: sitepolicy.Languages(), PublicBaseURL: s.d.Cfg.APIURL,
				TranslationAvailable: ai.For(s.d).Enabled(),
			}}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-save-site-policy", Method: http.MethodPut,
		Path: "/v1/admin/site-policies/{kind}/{language}", Summary: "Save, publish or unpublish a website policy", MaxBodyBytes: 128 << 10},
		func(ctx context.Context, in *struct {
			Kind     string `path:"kind" maxLength:"16"`
			Language string `path:"language" maxLength:"35"`
			Body     sitePolicySave
		}) (*struct{ Body sitepolicy.Document }, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if !sitepolicy.ValidKind(in.Kind) || sitepolicy.LanguageName(in.Language) == "" {
				return nil, httpx.NotFound("Policy")
			}
			if err := s.limit("admin:site-policy:"+a.UserID.String(), 120, time.Hour); err != nil {
				return nil, err
			}
			var content sitepolicy.Content
			if in.Body.Action != "unpublish" {
				content, err = (sitepolicy.Content{Title: in.Body.Title, Body: in.Body.Body}).Normalize()
				if err != nil {
					return nil, err
				}
			}
			var doc sitepolicy.Document
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				var err error
				if in.Body.Action == "unpublish" {
					doc, err = sitepolicy.Unpublish(ctx, tx, in.Kind, in.Language)
				} else {
					doc, err = sitepolicy.Save(ctx, tx, in.Kind, in.Language, content, in.Body.Action == "publish")
				}
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "site_policy."+in.Body.Action, "instance",
					in.Kind+":"+in.Language, map[string]any{"kind": in.Kind, "language": in.Language})
			})
			if db.IsNotFound(err) {
				return nil, httpx.NotFound("Policy")
			}
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body sitepolicy.Document }{Body: doc}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-translate-site-policy", Method: http.MethodPost,
		Path: "/v1/admin/site-policies/translate", Summary: "Preview a policy translation", MaxBodyBytes: 128 << 10},
		func(ctx context.Context, in *struct{ Body sitePolicyTranslation }) (*struct{ Body sitepolicy.Content }, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			source, target := in.Body.Source, in.Body.Target
			if source == target || sitepolicy.LanguageName(source) == "" || sitepolicy.LanguageName(target) == "" {
				return nil, httpx.Validation("Choose different supported source and target languages.")
			}
			content, err := in.Body.Content.Normalize()
			if err != nil {
				return nil, err
			}
			service := ai.For(s.d)
			if !service.Enabled() {
				return nil, httpx.E(http.StatusServiceUnavailable, "ai_disabled", "Configure an instance AI provider to translate policies.")
			}
			if err := s.limitShared(ctx, "admin:site-policy-translate:"+a.UserID.String(), 30, time.Hour); err != nil {
				return nil, err
			}
			ctx, cancel := context.WithTimeout(ctx, 100*time.Second)
			defer cancel()
			result, err := service.TranslateSitePolicy(ctx, source, target, content)
			if err != nil {
				return nil, ai.APIError(err)
			}
			return &struct{ Body sitepolicy.Content }{Body: result}, nil
		})
}
