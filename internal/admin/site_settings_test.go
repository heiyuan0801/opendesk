package admin

import (
	"bytes"
	"context"
	"encoding/json"
	"html"
	"image"
	"image/png"
	"mime/multipart"
	"net/http"
	"net/url"
	"strings"
	"testing"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/images"
)

func TestSiteSettings(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	t.Cleanup(func() {
		if _, err := e.d.DB.Pool.Exec(ctx, `DELETE FROM site_settings WHERE singleton`); err != nil {
			t.Error(err)
		}
	})
	super := e.signInAs(t, RoleSuper)
	viewer := e.signInAs(t, RoleViewer)
	e.d.Cfg.APIURL = e.srv.URL
	e.d.Cfg.AppURL = "https://app.example.test"
	e.d.Cfg.SiteURL = "https://site.example.test"
	e.d.Cfg.DocsURL = "/docs"
	e.d.Cfg.Brand = &config.Brand{Name: "Existing", LogoURL: "/wordmark.png", IconURL: "/icon.png", TermsURL: "/terms"}

	public := e.client("https://site.example.test")
	const settingsPath = "/v1/admin/site-settings"
	const publicPath = "/v1/public/site-settings"
	const imagePath = settingsPath + "/images/logo"
	initial := public.do("GET", publicPath, nil)
	want(t, "read public defaults", initial, 200)
	if initial.Header.Get("Access-Control-Allow-Origin") != "*" || initial.str("name") != "Existing" ||
		initial.str("logoUrl") != "https://app.example.test/wordmark.png" || initial.str("iconUrl") != "https://app.example.test/icon.png" ||
		initial.str("docsUrl") != "https://app.example.test/docs" || initial.str("termsUrl") != "https://app.example.test/terms" {
		t.Fatalf("public defaults: %s", initial.Raw)
	}
	want(t, "anonymous settings", e.client(panelOrigin).do("GET", settingsPath, nil), 401)
	want(t, "viewer settings", viewer.do("GET", settingsPath, nil), 403)
	want(t, "viewer cannot save", viewer.do("PUT", settingsPath, map[string]any{"name": "Forbidden"}), 403)
	want(t, "reject unsafe URL", super.do("PUT", settingsPath, map[string]any{"name": "客服工作台", "websiteUrl": "javascript:alert(1)"}), 422)
	want(t, "reject scheme-relative URL", super.do("PUT", settingsPath, map[string]any{"name": "客服工作台", "iconUrl": "//invalid.example.test/logo"}), 422)
	want(t, "reject multiple contact addresses", super.do("PUT", settingsPath, map[string]any{"name": "客服工作台", "contactEmail": "a@example.test, b@example.test"}), 422)
	want(t, "reject a contact display name", super.do("PUT", settingsPath, map[string]any{"name": "客服工作台", "contactEmail": "Help <a@example.test>"}), 422)
	const contactPath = "/policies/contact?lang=zh-CN"
	want(t, "contact page requires contact details", public.do("GET", contactPath, nil), 404)

	var picture bytes.Buffer
	if err := png.Encode(&picture, image.NewNRGBA(image.Rect(0, 0, 120, 24))); err != nil {
		t.Fatal(err)
	}
	if res := uploadSiteImage(t, viewer, imagePath, picture.Bytes()); res.StatusCode != 403 {
		t.Fatalf("viewer image upload: %d", res.StatusCode)
	} else {
		_ = res.Body.Close()
	}
	if res := uploadSiteImage(t, super, imagePath, []byte("<svg><script/></svg>")); res.StatusCode != 422 {
		t.Fatalf("invalid upload: %d", res.StatusCode)
	} else {
		_ = res.Body.Close()
	}
	upload := uploadSiteImage(t, super, imagePath, picture.Bytes())
	if upload.StatusCode != 201 {
		t.Fatalf("upload status: %d", upload.StatusCode)
	}
	var result siteImage
	if err := json.NewDecoder(upload.Body).Decode(&result); err != nil {
		t.Fatal(err)
	}
	_ = upload.Body.Close()
	imageLink, err := url.Parse(result.URL)
	if err != nil || imageLink.Host == "" || imageLink.Path == "" {
		t.Fatalf("upload URL: %q err %v", result.URL, err)
	}
	if next := public.do("GET", publicPath, nil); next.str("logoUrl") != initial.str("logoUrl") {
		t.Fatalf("staged image changed published settings: %s", next.Raw)
	}
	saved := super.do("PUT", settingsPath, map[string]any{
		"name": " 客服工作台 ", "logoUrl": result.URL, "iconUrl": "/fav.png", "websiteUrl": "https://support.example.test/",
		"contactEmail": " Help+sales@example.test ",
	})
	want(t, "save published settings", saved, 200)
	published := public.do("GET", publicPath, nil)
	want(t, "read published settings", published, 200)
	if published.str("name") != "客服工作台" || published.str("logoUrl") != result.URL || published.str("iconUrl") != "https://app.example.test/fav.png" ||
		published.str("docsUrl") != "https://app.example.test/docs" || published.str("websiteUrl") != "https://support.example.test/" ||
		published.str("termsUrl") != "" || published.str("contactEmail") != "Help+sales@example.test" {
		t.Fatalf("updated settings: %s", published.Raw)
	}
	contactPage := public.do("GET", contactPath, nil)
	want(t, "public contact page", contactPage, 200)
	contactHTML := html.UnescapeString(string(contactPage.Raw))
	if contactPage.Header.Get("Content-Language") != "zh-CN" ||
		!strings.Contains(contactHTML, "<h1>联系与支持</h1>") ||
		!strings.Contains(contactHTML, `href="mailto:Help+sales@example.test"`) {
		t.Fatalf("contact page missing localized title or email: %s", contactPage.Raw)
	}
	if adminRead := super.do("GET", settingsPath, nil); !bytes.Equal(adminRead.Raw, published.Raw) {
		t.Fatalf("admin read differs from public settings: %s", adminRead.Raw)
	}
	e.d.Cfg.APIURL = "https://api.new.example.test"
	if moved := public.do("GET", publicPath, nil); moved.str("logoUrl") != "https://api.new.example.test"+imageLink.Path {
		t.Fatalf("uploaded logo did not follow the API origin: %s", moved.Raw)
	}
	e.d.Cfg.APIURL = e.srv.URL
	key := strings.TrimPrefix(imageLink.Path, "/v1/images/")
	if _, err := e.d.DB.Pool.Exec(ctx, `UPDATE images SET created_at = now() - interval '2 hours' WHERE id = $1`, key); err != nil {
		t.Fatal(err)
	}
	if err := images.Collect(ctx, e.d); err != nil {
		t.Fatal(err)
	}
	logo := public.do("GET", imageLink.Path, nil)
	want(t, "published image retained", logo, 200)
	processed, err := png.DecodeConfig(bytes.NewReader(logo.Raw))
	if err != nil || processed.Width != 120 || processed.Height != 24 || logo.Header.Get("Content-Type") != "image/png" {
		t.Fatalf("invalid sanitized logo: %v, %v", processed, err)
	}
	cleared := super.do("PUT", settingsPath, map[string]any{"name": "客服工作台"})
	want(t, "clear custom icon and logo", cleared, 200)
	if cleared.str("logoUrl") != "" || cleared.str("iconUrl") != "" || cleared.str("websiteUrl") != "https://site.example.test" || cleared.str("contactEmail") != "" {
		t.Fatalf("cleared settings: %s", cleared.Raw)
	}
	want(t, "cleared email removes the fallback contact page", public.do("GET", contactPath, nil), 404)
	if err := images.Collect(ctx, e.d); err != nil {
		t.Fatal(err)
	}
	want(t, "unreferenced site upload collected", public.do("GET", imageLink.Path, nil), 404)
	want(t, "expired upload requires a new upload", super.do("PUT", settingsPath, map[string]any{"name": "客服工作台", "logoUrl": result.URL}), 422)
	audit := super.do("GET", "/v1/admin/audit?target_id=site-settings&limit=20", nil)
	if records := string(audit.Raw); !strings.Contains(records, "site_settings.updated") || !strings.Contains(records, "site_settings.image_uploaded") || strings.Contains(records, "客服工作台") || strings.Contains(records, result.URL) {
		t.Fatalf("site settings audit: %s", audit.Raw)
	}
}

func uploadSiteImage(t *testing.T, actor *client, path string, data []byte) *http.Response {
	t.Helper()
	var body bytes.Buffer
	form := multipart.NewWriter(&body)
	file, err := form.CreateFormFile("file", "brand.png")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := file.Write(data); err != nil {
		t.Fatal(err)
	}
	if err := form.Close(); err != nil {
		t.Fatal(err)
	}
	req, err := http.NewRequest(http.MethodPost, actor.e.srv.URL+path, &body)
	if err != nil {
		t.Fatal(err)
	}
	req.Header.Set("Origin", actor.origin)
	req.Header.Set("Authorization", "Bearer "+actor.token)
	req.Header.Set("Content-Type", form.FormDataContentType())
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	return res
}
