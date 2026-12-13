package config

import (
	"fmt"
	"net/url"
	"strings"
	"unicode"
	"unicode/utf8"
)

// Brand contains only public presentation settings shared by the web and admin shells.
type Brand struct {
	Name         string `json:"name"`
	LogoURL      string `json:"logoUrl,omitempty"`
	IconURL      string `json:"iconUrl,omitempty"`
	WebsiteURL   string `json:"websiteUrl,omitempty"`
	DocsURL      string `json:"docsUrl,omitempty"`
	TermsURL     string `json:"termsUrl,omitempty"`
	PrivacyURL   string `json:"privacyUrl,omitempty"`
	ContactEmail string `json:"contactEmail,omitempty"`
}

func loadBrand() (*Brand, error) {
	b := &Brand{Name: strings.TrimSpace(env("APP_BRAND_NAME", ""))}
	if b.Name == "" {
		return nil, nil
	}
	if utf8.RuneCountInString(b.Name) > 40 || strings.IndexFunc(b.Name, unicode.IsControl) >= 0 {
		return nil, fmt.Errorf("APP_BRAND_NAME must be at most 40 characters and contain no control characters")
	}
	fields := []struct {
		key string
		out *string
	}{
		{"APP_BRAND_LOGO_URL", &b.LogoURL},
		{"APP_BRAND_ICON_URL", &b.IconURL},
		{"APP_BRAND_WEBSITE_URL", &b.WebsiteURL},
		{"APP_BRAND_DOCS_URL", &b.DocsURL},
		{"APP_BRAND_TERMS_URL", &b.TermsURL},
		{"APP_BRAND_PRIVACY_URL", &b.PrivacyURL},
	}
	for _, field := range fields {
		value := strings.TrimSpace(env(field.key, ""))
		if value != "" && !brandURL(value) {
			return nil, fmt.Errorf("%s must be an HTTPS URL or a path beginning with a single slash", field.key)
		}
		*field.out = value
	}
	return b, nil
}

func brandURL(value string) bool {
	if strings.Contains(value, "\\") || strings.IndexFunc(value, unicode.IsControl) >= 0 {
		return false
	}
	u, err := url.Parse(value)
	if err != nil || u.User != nil {
		return false
	}
	if u.IsAbs() {
		return u.Scheme == "https" && u.Hostname() != ""
	}
	return u.Host == "" && strings.HasPrefix(value, "/") && !strings.HasPrefix(value, "//")
}

func validDocsURL(raw string, production bool) bool {
	if strings.ContainsAny(raw, "?#") {
		return false
	}
	return brandURL(raw) || (!production && isLocalURL(raw) && publicWebURL(raw) != nil)
}

func publicWebURL(raw string) *url.URL {
	if strings.Contains(raw, "\\") || strings.IndexFunc(raw, unicode.IsControl) >= 0 {
		return nil
	}
	u, err := url.Parse(raw)
	if err != nil || u.Hostname() == "" || u.User != nil || (u.Scheme != "http" && u.Scheme != "https") {
		return nil
	}
	return u
}

// PublicDocsURL returns an absolute documentation address for external clients.
func (c *Config) PublicDocsURL() string {
	source := c.DocsURL
	if c.Brand != nil && c.Brand.DocsURL != "" && validDocsURL(c.Brand.DocsURL, c.IsProduction()) {
		source = c.Brand.DocsURL
	}
	if source == "" || !validDocsURL(source, c.IsProduction()) {
		return ""
	}
	if docs := publicWebURL(source); docs != nil {
		return strings.TrimRight(docs.String(), "/")
	}
	if app := publicWebURL(c.AppURL); app != nil {
		path, _ := url.Parse(source)
		return strings.TrimRight(app.ResolveReference(path).String(), "/")
	}
	return ""
}

// PublicWebsiteURL is the configured website for policy, help center and widget links.
func (c *Config) PublicWebsiteURL() string {
	app := publicWebURL(c.AppURL)
	if c.Brand != nil && c.Brand.WebsiteURL != "" && brandURL(c.Brand.WebsiteURL) {
		if branded := publicWebURL(c.Brand.WebsiteURL); branded != nil {
			return branded.String()
		}
		if app != nil {
			u, _ := url.Parse(c.Brand.WebsiteURL)
			return app.ResolveReference(u).String()
		}
	}
	if site := publicWebURL(c.SiteURL); site != nil {
		if !strings.EqualFold(site.Hostname(), "opendesk.sh") || (app != nil && strings.EqualFold(app.Hostname(), "app.opendesk.sh")) {
			return site.String()
		}
	}
	if app != nil {
		return app.String()
	}
	return ""
}
