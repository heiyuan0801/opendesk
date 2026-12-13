package sitepolicy

import (
	"bytes"
	"context"
	"html/template"
	"net/http"
	"net/url"
	"strings"

	"github.com/danielgtaylor/huma/v2"
	"github.com/go-chi/chi/v5"
	"golang.org/x/text/language"

	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/sitebrand"
)

type publicLink struct {
	Kind     string `json:"kind"`
	Language string `json:"language"`
	Title    string `json:"title"`
	URL      string `json:"url"`
}

type publicLinks struct {
	Documents []publicLink `json:"documents"`
	SiteURL   string       `json:"site_url,omitempty"`
}

func policyURL(base, kind, lang string) string {
	return strings.TrimRight(base, "/") + "/policies/" + kind + "?lang=" + url.QueryEscape(lang)
}

func preferredLanguage(explicit, accept string) string {
	if lang := MatchLanguage(explicit); lang != "" {
		return lang
	}
	if tags, _, _ := language.ParseAcceptLanguage(accept); len(tags) > 0 {
		for _, tag := range tags {
			if lang := MatchLanguage(tag.String()); lang != "" {
				return lang
			}
		}
	}
	return "en"
}

// Register exposes only published data and standalone HTML pages that can be read
// without a session or JavaScript.
func Register(d *deps.Deps, api huma.API, r chi.Router) {
	huma.Register(api, huma.Operation{
		OperationID: "public-site-policies",
		Method:      http.MethodGet,
		Path:        "/v1/public/site-policies",
		Summary:     "List published business policies",
		Tags:        []string{"Public"},
		Security:    []map[string][]string{},
	}, func(ctx context.Context, in *struct {
		Lang   string `query:"lang" maxLength:"35"`
		Accept string `header:"Accept-Language"`
	}) (*struct {
		Body publicLinks
	}, error) {
		lang := preferredLanguage(in.Lang, in.Accept)
		list, err := published(ctx, d.DB.Pool, lang, "")
		if err != nil {
			return nil, httpx.Wrap(err)
		}
		out := &struct{ Body publicLinks }{Body: publicLinks{
			Documents: make([]publicLink, 0, len(list)),
			SiteURL:   sitebrand.Current(ctx, d).WebsiteURL,
		}}
		for _, doc := range list {
			out.Body.Documents = append(out.Body.Documents, publicLink{doc.Kind, doc.Language, doc.Title, policyURL(d.Cfg.APIURL, doc.Kind, doc.Language)})
		}
		return out, nil
	})

	showPolicy := func(w http.ResponseWriter, req *http.Request) {
		kind := chi.URLParam(req, "kind")
		if !ValidKind(kind) {
			http.NotFound(w, req)
			return
		}
		lang := preferredLanguage(req.URL.Query().Get("lang"), req.Header.Get("Accept-Language"))
		docs, err := published(req.Context(), d.DB.Pool, lang, kind)
		if err != nil {
			d.Log.Error("read public site policy", "kind", kind, "error", err)
			http.Error(w, http.StatusText(http.StatusServiceUnavailable), http.StatusServiceUnavailable)
			return
		}
		brand := sitebrand.Current(req.Context(), d)
		var doc publishedDocument
		switch {
		case len(docs) > 0:
			doc = docs[0]
		case kind == "contact" && brand.ContactEmail != "":
			doc = publishedDocument{Kind: kind, Language: lang, Title: contactTitle(lang)}
		default:
			var fallback string
			switch kind {
			case "terms":
				fallback = brand.TermsURL
			case "privacy":
				fallback = brand.PrivacyURL
			}
			if usePolicyFallback(fallback, kind, d.Cfg.APIURL, d.Cfg.SiteURL) {
				w.Header().Set("Cache-Control", "no-store")
				http.Redirect(w, req, fallback, http.StatusFound)
				return
			}
			http.NotFound(w, req)
			return
		}
		var mailto string
		if brand.ContactEmail != "" {
			mailto = "mailto:" + url.PathEscape(brand.ContactEmail)
		}
		var buf bytes.Buffer
		if err := policyPage.Execute(&buf, struct {
			publishedDocument
			Brand, Site, Icon, Canonical, ContactEmail, Mailto string
		}{doc, brand.Name, brand.WebsiteURL, brand.IconURL, policyURL(d.Cfg.APIURL, doc.Kind, doc.Language), brand.ContactEmail, mailto}); err != nil {
			d.Log.Error("render public site policy", "kind", kind, "error", err)
			http.Error(w, http.StatusText(http.StatusInternalServerError), http.StatusInternalServerError)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Content-Language", doc.Language)
		w.Header().Set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; img-src 'self' https:; base-uri 'none'; frame-ancestors 'none'; form-action 'none'")
		w.Header().Set("Cache-Control", "no-cache")
		w.Header().Add("Vary", "Accept-Language")
		if req.Method != http.MethodHead {
			_, _ = w.Write(buf.Bytes())
		}
	}
	r.Get("/policies/{kind}", showPolicy)
	r.Head("/policies/{kind}", showPolicy)
}

// The Astro policy entry points lead here, so neither they nor this endpoint
// can be used as their own external fallback.
func usePolicyFallback(raw, kind, api, site string) bool {
	link, err := url.Parse(raw)
	if err != nil || link.Host == "" || (link.Scheme != "http" && link.Scheme != "https") {
		return false
	}
	for _, source := range []struct{ base, path string }{
		{api, "/policies/" + kind},
		{site, "/" + kind},
	} {
		origin, err := url.Parse(source.base)
		if err == nil && strings.EqualFold(link.Host, origin.Host) {
			path := strings.TrimRight(link.Path, "/")
			base := strings.TrimRight(origin.Path, "/")
			if path == base+source.path {
				return false
			}
			if source.path == "/"+kind && strings.HasPrefix(path, base+"/") {
				locale, route, _ := strings.Cut(strings.TrimPrefix(path, base+"/"), "/")
				if route == kind && MatchLanguage(locale) != "" {
					return false
				}
			}
		}
	}
	return true
}

var policyPage = template.Must(template.New("public policy").Parse(`<!doctype html>
<html lang="{{.Language}}" {{if eq .Language "ar"}}dir="rtl"{{end}}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>{{.Title}} · {{.Brand}}</title>
<link rel="canonical" href="{{.Canonical}}">
{{if .Icon}}<link rel="icon" href="{{.Icon}}">{{end}}
<style>
  :root { color-scheme: light dark; font: 16px/1.65 system-ui, sans-serif; }
  body { margin: 0; }
  header, main { max-width: 46rem; margin: auto; padding: 1.5rem clamp(1rem, 5vw, 3rem); }
  header { border-bottom: 1px solid GrayText; }
  header a { color: inherit; font-weight: 650; }
  h1 { font-size: clamp(1.65rem, 5vw, 2.5rem); line-height: 1.2; margin: 1rem 0; }
  article { white-space: pre-wrap; overflow-wrap: anywhere; }
  address { margin-top: 1.25rem; font-style: normal; overflow-wrap: anywhere; }
</style>
</head>
<body>
<header>{{if .Site}}<a href="{{.Site}}">{{.Brand}}</a>{{else}}{{.Brand}}{{end}}</header>
<main><h1>{{.Title}}</h1>{{if .Body}}<article>{{.Body}}</article>{{end}}{{if .ContactEmail}}<address><a href="{{.Mailto}}" dir="ltr">{{.ContactEmail}}</a></address>{{end}}</main>
</body>
</html>`))
