package admin

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
)

func TestSitePolicies(t *testing.T) {
	e := newEnv(t)
	var modelCalls atomic.Int32
	model := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		modelCalls.Add(1)
		var request struct {
			Model string `json:"model"`
		}
		if r.URL.Path != "/v1/chat/completions" || json.NewDecoder(r.Body).Decode(&request) != nil || request.Model != "mock-fast" {
			http.Error(w, "unexpected translation request", http.StatusBadRequest)
			return
		}
		content := `{"title":"Confidentialité","body":"Contactez legal@example.test."}`
		if modelCalls.Load() > 1 {
			content = `{"title":"Confidentialité","body":"Contactez different@example.test."}`
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"choices": []any{map[string]any{
			"message": map[string]string{"content": content}, "finish_reason": "stop",
		}}})
	}))
	defer model.Close()
	e.d.Cfg.AIProvider, e.d.Cfg.AIModel, e.d.Cfg.AIFastModel, e.d.Cfg.OpenAIBaseURL = "openai", "mock-default", "mock-fast", model.URL+"/v1"
	e.d.Cfg.SiteURL = "http://site.test"

	admin := e.signInAs(t, RoleSuper)
	viewer := e.signInAs(t, RoleViewer)
	public := e.client("https://site.test")
	const settingsPath = "/v1/admin/site-policies"
	const publicPath = "/v1/public/site-policies"
	const docPath = "/policies/privacy"

	want(t, "not published yet", public.do("GET", docPath, nil), 404)
	want(t, "only super admins edit policies", viewer.do("GET", settingsPath, nil), 403)
	start := admin.do("GET", settingsPath, nil)
	want(t, "read settings", start, 200)
	if start.Body["translation_available"] != true {
		t.Fatal("instance OpenAI provider was not made available")
	}

	english := map[string]string{"title": "Privacy", "body": "Contact legal@example.test. <script>test()</script>\nAnother paragraph.", "action": "draft"}
	want(t, "write draft", admin.do("PUT", settingsPath+"/privacy/en", english), 200)
	want(t, "draft is private", public.do("GET", docPath, nil), 404)
	list := public.do("GET", publicPath, nil)
	want(t, "public list", list, 200)
	if list.str("site_url") != "http://site.test" || strings.Contains(string(list.Raw), "Privacy") || list.Header.Get("Access-Control-Allow-Origin") != "*" {
		t.Fatalf("public draft listing: %s", list.Raw)
	}

	english["action"] = "publish"
	want(t, "publish English", admin.do("PUT", settingsPath+"/privacy/en", english), 200)
	fallback := public.do("GET", docPath+"?lang=fr-CA", nil)
	want(t, "English fallback", fallback, 200)
	if fallback.Header.Get("Content-Language") != "en" || strings.Contains(string(fallback.Raw), "<script>") ||
		!strings.Contains(string(fallback.Raw), "&lt;script&gt;") {
		t.Fatalf("invalid fallback HTML: %s", fallback.Raw)
	}
	head := public.do("HEAD", docPath+"?lang=fr", nil)
	want(t, "policy HEAD", head, 200)
	if len(head.Raw) != 0 {
		t.Fatal("HEAD returned content")
	}

	translatePath := settingsPath + "/translate"
	translation := map[string]string{"title": "Privacy", "body": "Contact legal@example.test.", "source_language": "en", "target_language": "fr"}
	want(t, "viewer cannot use instance model", viewer.do("POST", translatePath, translation), 403)
	result := admin.do("POST", translatePath, translation)
	want(t, "OpenAI translation", result, 200)
	if result.str("title") != "Confidentialité" || modelCalls.Load() != 1 {
		t.Fatalf("translation result: %s, calls %d", result.Raw, modelCalls.Load())
	}
	want(t, "reject a translation that changes the contact", admin.do("POST", translatePath, translation), 502)
	preview := public.do("GET", docPath+"?lang=fr", nil)
	if preview.Header.Get("Content-Language") != "en" {
		t.Fatal("translation preview modified public policy")
	}

	french := map[string]string{"title": result.str("title"), "body": result.str("body"), "action": "publish"}
	want(t, "publish French", admin.do("PUT", settingsPath+"/privacy/fr", french), 200)
	french["title"], french["action"] = "New private draft", "draft"
	want(t, "edit published policy draft", admin.do("PUT", settingsPath+"/privacy/fr", french), 200)
	published := public.do("GET", docPath+"?lang=fr-CA", nil)
	want(t, "localized public policy", published, 200)
	if published.Header.Get("Content-Language") != "fr" || !strings.Contains(string(published.Raw), "Confidentialité") || strings.Contains(string(published.Raw), french["title"]) {
		t.Fatalf("public version contains draft or wrong locale: %s", published.Raw)
	}
	links := public.do("GET", publicPath+"?lang=fr", nil)
	if strings.Contains(string(links.Raw), "legal@example.test") || !strings.Contains(string(links.Raw), "http://api.test/policies/privacy?lang=fr") {
		t.Fatalf("public links: %s", links.Raw)
	}
	unpublished := admin.do("PUT", settingsPath+"/privacy/fr", map[string]string{"action": "unpublish"})
	want(t, "unpublish French", unpublished, 200)
	if unpublished.Body["published_at"] != nil || unpublished.str("draft_title") != french["title"] {
		t.Fatalf("unpublishing lost or published draft: %s", unpublished.Raw)
	}
	if got := public.do("GET", docPath+"?lang=fr", nil); got.Header.Get("Content-Language") != "en" {
		t.Fatal("unpublished French policy remained visible")
	}
}
