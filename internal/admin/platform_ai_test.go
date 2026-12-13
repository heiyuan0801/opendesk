package admin

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/useopendesk/opendesk/internal/ai"
)

func TestPlatformAISettings(t *testing.T) {
	e := newEnv(t)
	t.Cleanup(func() {
		if _, err := e.d.DB.Pool.Exec(context.Background(), `UPDATE platform_ai_settings
			SET revision = 0, use_deployment = true, base_url = '', model = '', fast_model = '', api_key_enc = NULL,
			    usage_markup = NULL, model_prices = '[]'::jsonb WHERE singleton`); err != nil {
			t.Error(err)
		}
	})
	const key = "synthetic-platform-key"
	var chats atomic.Int32
	var unavailable atomic.Bool
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if unavailable.Load() {
			t.Error("pricing-only changes must not call the provider")
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		if r.Header.Get("Authorization") != "Bearer "+key {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		switch r.Method + " " + r.URL.Path {
		case "GET /v1/models":
			_, _ = io.WriteString(w, `{"data":[{"id":"main-model"},{"id":"fast-model"}]}`)
		case "POST /v1/chat/completions":
			var input struct {
				Model string `json:"model"`
			}
			if json.NewDecoder(r.Body).Decode(&input) != nil || input.Model != "main-model" && input.Model != "fast-model" {
				w.WriteHeader(http.StatusBadRequest)
				return
			}
			chats.Add(1)
			_, _ = io.WriteString(w, `{"choices":[{"message":{"content":"OK"}}]}`)
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	}))
	defer upstream.Close()

	e.d.Cfg.AIProvider, e.d.Cfg.DecisionsProvider = "none", "none"
	e.d.Cfg.AIUsageMarkup = 1.75
	e.d.Cfg.OpenAIAPIKey, e.d.Cfg.EmbeddingsDriver = "deployment-embedding-key", "openai"
	super, viewer := e.signInAs(t, RoleSuper), e.signInAs(t, RoleViewer)
	const path = "/v1/admin/platform-ai"
	want(t, "role required to read AI settings", viewer.do("GET", path, nil), 403)
	initial := super.do("GET", path, nil)
	want(t, "read existing deployment mode", initial, 200)
	if initial.Body["use_deployment"] != true || initial.Body["has_api_key"] != false || initial.str("active_provider") != "none" {
		t.Fatalf("initial platform AI settings: %s", initial.Raw)
	}
	modify := func(revision int, deployment bool, markup any, prices ...map[string]any) map[string]any {
		pricing := map[string]any{"model_prices": append([]map[string]any{}, prices...)}
		if markup != nil {
			pricing["usage_markup"] = markup
		}
		return map[string]any{"revision": revision, "use_deployment": deployment, "pricing": pricing}
	}
	price := map[string]any{"model": "main-model", "input_usd_per_mtok": 0.125001, "output_usd_per_mtok": 5}
	want(t, "viewer cannot set pricing", viewer.do("PUT", path, modify(0, true, 2, price)), 403)
	want(t, "multiplier too small", super.do("PUT", path, modify(0, true, 0.5, price)), 422)
	want(t, "duplicate model ID", super.do("PUT", path, modify(0, true, 2, price, price)), 422)
	want(t, "input price precision", super.do("PUT", path, modify(0, true, 2,
		map[string]any{"model": "main-model", "input_usd_per_mtok": 0.1234567, "output_usd_per_mtok": 0})), 422)

	base := upstream.URL + "/v1"
	input := map[string]any{
		"revision": 0, "use_deployment": false, "base_url": base, "api_key": key, "model": "main-model", "fast_model": "fast-model",
	}
	listing := map[string]any{"revision": 0, "base_url": base, "api_key": key}
	want(t, "role required to call draft endpoint", viewer.do("POST", path+"/models", listing), 403)
	models := super.do("POST", path+"/models", listing)
	want(t, "load models", models, 200)
	if models.Body["ok"] != true || !strings.Contains(string(models.Raw), "fast-model") || chats.Load() != 0 {
		t.Fatalf("model lookup ran a chat or omitted model IDs: %s", models.Raw)
	}
	probe := map[string]any{"revision": 0, "base_url": base, "api_key": key, "model": "main-model", "fast_model": "fast-model"}
	tested := super.do("POST", path+"/test", probe)
	want(t, "test both models", tested, 200)
	if tested.Body["ok"] != true || chats.Load() != 2 {
		t.Fatalf("expected two successful probes: %s", tested.Raw)
	}
	input["api_key"] = "invalid-synthetic-key"
	want(t, "reject failed configuration", super.do("PUT", path, input), 422)
	input["api_key"] = key
	saved := super.do("PUT", path, input)
	want(t, "save verified override", saved, 200)
	if saved.Body["revision"] != 1.0 || saved.Body["active_revision"] != 0.0 || saved.Body["has_api_key"] != true ||
		strings.Contains(string(saved.Raw), key) || strings.Contains(string(saved.Raw), e.d.Cfg.OpenAIAPIKey) {
		t.Fatalf("unredacted or unexpectedly active configuration: %s", saved.Raw)
	}
	want(t, "reject stale save", super.do("PUT", path, input), 409)
	want(t, "use saved key on its endpoint", super.do("POST", path+"/models", map[string]any{"revision": 1, "base_url": base}), 200)
	want(t, "require key for a different endpoint", super.do("POST", path+"/models", map[string]any{"revision": 1, "base_url": upstream.URL + "/other/v1"}), 422)
	pricingOnly := modify(1, false, 2, price, map[string]any{"model": "fast-model", "input_usd_per_mtok": 0, "output_usd_per_mtok": 0})
	pricingOnly["base_url"], pricingOnly["model"], pricingOnly["fast_model"] = base, "main-model", "fast-model"
	unavailable.Store(true)
	configured := super.do("PUT", path, pricingOnly)
	want(t, "update prices while the provider is unavailable", configured, 200)
	if configured.Body["has_api_key"] != true || configured.Body["active_usage_markup"] != 1.75 ||
		configured.Body["revision"] != 2.0 || !strings.Contains(string(configured.Raw), `"usage_markup":2`) {
		t.Fatalf("price save did not preserve the provider or stage the new markup: %s", configured.Raw)
	}
	unavailable.Store(false)

	ctx := t.Context()
	var stored []byte
	if err := e.d.DB.Pool.QueryRow(ctx, `SELECT api_key_enc FROM platform_ai_settings WHERE singleton`).Scan(&stored); err != nil {
		t.Fatal(err)
	}
	if plain, err := e.d.Box.Open(stored); err != nil || string(plain) != key || string(stored) == key {
		t.Fatal("platform AI secret must be sealed")
	}
	started := *e.d.Cfg
	if err := ai.ApplyPlatformAISettings(ctx, &started, e.d.DB.Pool, e.d.Box); err != nil {
		t.Fatal(err)
	}
	if started.PlatformOpenAI == nil || started.PlatformOpenAI.BaseURL != base || started.AIProvider != "openai" ||
		started.AIModel != "main-model" || started.AIFastModel != "fast-model" || started.PlatformAIRevision != 2 ||
		started.DecisionsProvider != "llm" || started.OpenAIAPIKey != e.d.Cfg.OpenAIAPIKey || started.EmbeddingsDriver != "openai" {
		t.Fatal("restart should apply chat settings and preserve the deployment's embedding connection")
	}
	if started.AIUsageMarkup != 2 || len(started.AIModelPrices) != 2 || started.AIModelPrices["main-model"].InputUSDPerMTok != 0.125001 {
		t.Fatal("restart did not load the saved multiplier and model prices")
	}
	want(t, "older client restores the deployment provider", super.do("PUT", path, map[string]any{"revision": 2, "use_deployment": true}), 200)
	restored := *e.d.Cfg
	if err := ai.ApplyPlatformAISettings(ctx, &restored, e.d.DB.Pool, e.d.Box); err != nil {
		t.Fatal(err)
	}
	if restored.PlatformOpenAI != nil || restored.AIProvider != "none" || restored.PlatformAIRevision != 3 ||
		restored.AIUsageMarkup != 2 || len(restored.AIModelPrices) != 2 {
		t.Fatal("restore should load the deployment's AI settings at the new revision")
	}
	want(t, "remove price overrides", super.do("PUT", path, modify(3, true, nil)), 200)
	reset := *e.d.Cfg
	if err := ai.ApplyPlatformAISettings(ctx, &reset, e.d.DB.Pool, e.d.Box); err != nil {
		t.Fatal(err)
	}
	if reset.AIUsageMarkup != 1.75 || len(reset.AIModelPrices) != 0 || reset.PlatformAIRevision != 4 {
		t.Fatal("clearing pricing should restore deployment billing")
	}
}
