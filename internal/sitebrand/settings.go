// Package sitebrand stores the public branding of the instance.
package sitebrand

import (
	"context"
	"net"
	"net/http"
	"net/mail"
	"net/url"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/danielgtaylor/huma/v2"
	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/displayname"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/images"
)

// Fallback returns the existing deployment configuration before the first save.
func Fallback(cfg *config.Config) config.Brand {
	brand := config.Brand{Name: "opendesk"}
	if cfg == nil {
		return brand
	}
	if cfg.Brand != nil {
		brand = *cfg.Brand
	}
	brand.WebsiteURL = cfg.PublicWebsiteURL()
	brand.DocsURL = cfg.PublicDocsURL()
	for _, field := range []*string{&brand.LogoURL, &brand.IconURL, &brand.TermsURL, &brand.PrivacyURL} {
		*field = absolute(cfg.AppURL, *field)
	}
	return brand
}

// Effective loads public branding, falling back to deployment settings until the first save.
func Effective(ctx context.Context, d *deps.Deps) (config.Brand, error) {
	if d == nil {
		return Fallback(nil), nil
	}
	fallback := Fallback(d.Cfg)
	if d.DB == nil || d.DB.Pool == nil {
		return fallback, nil
	}
	var brand config.Brand
	var logoID, iconID *uuid.UUID
	err := d.DB.Pool.QueryRow(ctx, `SELECT name, logo_url, icon_url, website_url, docs_url, terms_url, privacy_url, contact_email,
		logo_image_id, icon_image_id FROM site_settings WHERE singleton`).Scan(
		&brand.Name, &brand.LogoURL, &brand.IconURL, &brand.WebsiteURL, &brand.DocsURL, &brand.TermsURL, &brand.PrivacyURL, &brand.ContactEmail,
		&logoID, &iconID)
	if db.IsNotFound(err) {
		return fallback, nil
	}
	if err != nil {
		return config.Brand{}, err
	}
	if logoID != nil {
		brand.LogoURL = ImageURL(d.Cfg, *logoID)
	}
	if iconID != nil {
		brand.IconURL = ImageURL(d.Cfg, *iconID)
	}
	return withLinkDefaults(brand, fallback), nil
}

// Current is the best-effort variant for pages which can render with deployment defaults.
func Current(ctx context.Context, d *deps.Deps) config.Brand {
	brand, err := Effective(ctx, d)
	if err == nil {
		return brand
	}
	if d.Log != nil {
		d.Log.Warn("load site settings", "error", err)
	}
	return Fallback(d.Cfg)
}

func withLinkDefaults(brand, fallback config.Brand) config.Brand {
	if brand.WebsiteURL == "" {
		brand.WebsiteURL = fallback.WebsiteURL
	}
	if brand.DocsURL == "" {
		brand.DocsURL = fallback.DocsURL
	}
	return brand
}

// Normalize checks submitted settings and expands paths against the app's origin so that
// separate admin and marketing origins receive the same public URL.
func Normalize(brand config.Brand, cfg *config.Config) (config.Brand, error) {
	name, err := displayname.Validate("Site name", brand.Name, displayname.Workspace, false)
	if err != nil {
		return config.Brand{}, httpx.Wrap(err)
	}
	if utf8.RuneCountInString(name) > 40 {
		return config.Brand{}, httpx.Validation("Site name must be 40 characters or less.")
	}
	brand.Name = name
	brand.ContactEmail = strings.TrimSpace(brand.ContactEmail)
	if brand.ContactEmail != "" {
		address, err := mail.ParseAddress(brand.ContactEmail)
		if err != nil || address.Name != "" || address.Address != brand.ContactEmail || len(brand.ContactEmail) > 254 {
			return config.Brand{}, httpx.Validation("Enter a single contact email address.")
		}
	}
	for _, field := range []struct {
		label string
		value *string
		docs  bool
	}{
		{"Logo URL", &brand.LogoURL, false},
		{"Icon URL", &brand.IconURL, false},
		{"Website URL", &brand.WebsiteURL, false},
		{"Documentation URL", &brand.DocsURL, true},
		{"Terms URL", &brand.TermsURL, false},
		{"Privacy URL", &brand.PrivacyURL, false},
	} {
		value := strings.TrimSpace(*field.value)
		if value == "" {
			*field.value = ""
			continue
		}
		if !validURL(value, cfg.IsProduction(), field.docs) {
			return config.Brand{}, httpx.Validation(field.label + " must be a valid HTTPS URL or a path starting with a single slash.")
		}
		if value = absolute(cfg.AppURL, value); value == "" {
			return config.Brand{}, httpx.Validation(field.label + " requires an absolute URL for this deployment.")
		}
		if field.docs {
			value = strings.TrimRight(value, "/")
		}
		*field.value = value
	}
	return brand, nil
}

func validURL(value string, production, docs bool) bool {
	if len(value) > 2048 || strings.Contains(value, "\\") || strings.IndexFunc(value, unicode.IsSpace) >= 0 || strings.IndexFunc(value, unicode.IsControl) >= 0 ||
		(docs && strings.ContainsAny(value, "?#")) {
		return false
	}
	u, err := url.Parse(value)
	if err != nil || u.User != nil {
		return false
	}
	if !u.IsAbs() {
		return u.Host == "" && strings.HasPrefix(value, "/") && !strings.HasPrefix(u.Path, "//") && !strings.Contains(u.Path, "\\")
	}
	host := strings.ToLower(u.Hostname())
	if host == "" || u.Opaque != "" {
		return false
	}
	if u.Scheme == "https" {
		return true
	}
	return !production && u.Scheme == "http" && (host == "localhost" || strings.HasSuffix(host, ".localhost") || net.ParseIP(host).IsLoopback())
}

func absolute(appURL, value string) string {
	if !strings.HasPrefix(value, "/") {
		return value
	}
	app, err := url.Parse(appURL)
	if err != nil || app.Host == "" || (app.Scheme != "https" && app.Scheme != "http") || app.User != nil {
		return ""
	}
	link, err := url.Parse(value)
	if err != nil || link.Host != "" {
		return ""
	}
	return app.ResolveReference(link).String()
}

// ImageURL returns the public address of a staged instance image.
func ImageURL(cfg *config.Config, id uuid.UUID) string {
	return strings.TrimRight(cfg.APIURL, "/") + "/v1/images/" + id.String()
}

func stagedImage(ctx context.Context, q db.Querier, apiURL, value string) (*uuid.UUID, error) {
	path, ok := strings.CutPrefix(value, strings.TrimRight(apiURL, "/")+"/v1/images/")
	if !ok {
		return nil, nil
	}
	id, err := uuid.Parse(path)
	if err != nil || path != id.String() {
		return nil, httpx.Validation("Upload the site image again or use a different image URL.")
	}
	err = q.QueryRow(ctx, `SELECT id FROM images WHERE id = $1 AND owner_type = $2 FOR KEY SHARE`, id, images.OwnerSite).Scan(&id)
	if db.IsNotFound(err) {
		return nil, httpx.Validation("Upload the site image again or use a different image URL.")
	}
	if err != nil {
		return nil, err
	}
	return &id, nil
}

// Save writes a normalized brand and protects any published site uploads from collection.
func Save(ctx context.Context, q db.Querier, cfg *config.Config, brand config.Brand) (config.Brand, error) {
	logoID, err := stagedImage(ctx, q, cfg.APIURL, brand.LogoURL)
	if err != nil {
		return config.Brand{}, err
	}
	iconID, err := stagedImage(ctx, q, cfg.APIURL, brand.IconURL)
	if err != nil {
		return config.Brand{}, err
	}
	_, err = q.Exec(ctx, `INSERT INTO site_settings
		(name, logo_url, icon_url, website_url, docs_url, terms_url, privacy_url, contact_email, logo_image_id, icon_image_id)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10)
		ON CONFLICT (singleton) DO UPDATE SET name = EXCLUDED.name, logo_url = EXCLUDED.logo_url,
			icon_url = EXCLUDED.icon_url, website_url = EXCLUDED.website_url, docs_url = EXCLUDED.docs_url,
			terms_url = EXCLUDED.terms_url, privacy_url = EXCLUDED.privacy_url, contact_email = EXCLUDED.contact_email,
			logo_image_id = EXCLUDED.logo_image_id, icon_image_id = EXCLUDED.icon_image_id`,
		brand.Name, brand.LogoURL, brand.IconURL, brand.WebsiteURL, brand.DocsURL, brand.TermsURL, brand.PrivacyURL, brand.ContactEmail, logoID, iconID)
	if err != nil {
		return config.Brand{}, err
	}
	return withLinkDefaults(brand, Fallback(cfg)), nil
}

// SiteSettings names the platform settings schema separately from workspace brands.
type SiteSettings config.Brand

// Register exposes public settings without requiring an account.
func Register(api huma.API, d *deps.Deps) {
	huma.Register(api, huma.Operation{OperationID: "public-site-settings", Method: http.MethodGet,
		Path: "/v1/public/site-settings", Summary: "Read public website branding", Tags: []string{"Public"},
		Security: []map[string][]string{}},
		func(ctx context.Context, _ *struct{}) (*struct{ Body SiteSettings }, error) {
			brand, err := Effective(ctx, d)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body SiteSettings }{Body: SiteSettings(brand)}, nil
		})
}
