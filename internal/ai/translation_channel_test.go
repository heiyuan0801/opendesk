package ai

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/useopendesk/opendesk/internal/helpdesk/hd"
)

func TestWorkspaceBilibiliTranslation(t *testing.T) {
	e := newEnv(t, opts{disabled: true, noEmbed: true, billing: true})
	t.Cleanup(func() {
		e.Exec(`UPDATE platform_translation_settings SET enabled=false, default_provider=DEFAULT, base_url=DEFAULT, model=DEFAULT, api_key_enc=NULL WHERE singleton`)
	})
	var calls, detections atomic.Int32
	var unsafeReply atomic.Bool
	var fail atomic.Bool
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls.Add(1)
		if fail.Load() {
			http.Error(w, "upstream failed", http.StatusServiceUnavailable)
			return
		}
		var body struct {
			Model    string `json:"model"`
			Messages []struct {
				Content string `json:"content"`
			} `json:"messages"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil || body.Model != "Index-Translate-35B-A3B" || len(body.Messages) != 1 || r.URL.Path != "/v1/chat/completions" {
			t.Error("unexpected Index-Translate request")
			http.Error(w, "bad request", http.StatusBadRequest)
			return
		}
		prompt := body.Messages[0].Content
		if strings.Contains(prompt, "desk.example") || strings.Contains(prompt, "other.example") {
			t.Error("a resource URL was sent to the translation provider")
		}
		content := "Order dispatched."
		switch {
		case strings.HasPrefix(prompt, "识别"):
			detections.Add(1)
			content = "fr"
		case unsafeReply.Load():
			content = "<p>Commande envoyée.</p><script>bad()</script>"
		case strings.Contains(prompt, "<a>"):
			content = `<p>Order dispatched. <a href="https://other.example/" onclick="bad()">View</a></p>`
		case strings.Contains(prompt, "<p>"):
			content = "<p>Commande envoyée.</p>"
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{"choices": []any{map[string]any{"message": map[string]string{"content": content}, "finish_reason": "stop"}}})
	}))
	t.Cleanup(upstream.Close)

	const configPath = "/v1/ai/config"
	const settingsPath = "/v1/ai/settings"
	const translatePath = "/v1/ai/translate"
	body := map[string]any{"html": `<p>订单已发货。 <a href="https://desk.example/order/123">查看</a></p>`, "target": "en"}
	var cfg AIConfig
	e.Do("GET", configPath, e.viewer(), nil).Want(t, 200).JSON(t, &cfg)
	if cfg.Enabled || cfg.Translation.Enabled || cfg.Features.TranslationProvider != hd.TranslationDefault {
		t.Fatalf("expected translation off with provider defaults: %+v", cfg.Translation)
	}

	e.Exec(`UPDATE platform_translation_settings SET enabled=true, default_provider='bilibili', base_url=$1 WHERE singleton`, upstream.URL+"/v1")
	e.Do("GET", configPath, e.viewer(), nil).Want(t, 200).JSON(t, &cfg)
	if cfg.Enabled || !cfg.Translation.Enabled || cfg.Translation.Provider != hd.TranslationBilibili ||
		cfg.Translation.DefaultProvider != hd.TranslationBilibili || cfg.Translation.WorkspaceAIAvailable ||
		!cfg.Translation.BilibiliAvailable || cfg.Costs["translate"] != 0 {
		t.Fatalf("Bilibili must be available independently of the general LLM: %+v", cfg.Translation)
	}
	e.Do("PATCH", settingsPath, e.agent(), map[string]any{"translation_provider": "bilibili"}).Want(t, 403)
	e.Do("PATCH", settingsPath, e.admin(), map[string]any{"translation_provider": "other"}).Want(t, 422)
	e.Do("PATCH", settingsPath, e.admin(), map[string]any{"auto_summarize": true}).Want(t, 404)
	e.Do("PATCH", settingsPath, e.admin(), map[string]any{"auto_translate_incoming": true, "auto_translate_outgoing": true}).Want(t, 200)

	var translated TranslateOutput
	e.Do("POST", translatePath, e.agent(), body).Want(t, 200).JSON(t, &translated)
	if translated.HTML == nil || !strings.Contains(*translated.HTML, "https://desk.example/order/123") ||
		strings.Contains(*translated.HTML, "other.example") || strings.Contains(*translated.HTML, "onclick") ||
		translated.SourceLanguage != "und" || calls.Load() != 1 || detections.Load() != 0 {
		t.Fatalf("invalid incoming translation: %+v", translated)
	}
	text := map[string]any{"text": "订单已发货。", "target": "en"}
	e.Do("POST", translatePath, e.agent(), text).Want(t, 200).JSON(t, &translated)
	if translated.Text == nil || *translated.Text != "Order dispatched." {
		t.Fatal("plain text did not use Index-Translate")
	}

	ticket := e.ticket("Commande", "Où se trouve ma commande ?")
	replyPath := "/v1/ai/tickets/" + ticket.ID.String() + "/translate-reply"
	var reply replyTranslationOutput
	e.Do("POST", replyPath, e.agent(), map[string]any{"html": "<p>订单已发货。</p>"}).Want(t, 200).JSON(t, &reply)
	if reply.TargetLanguage != "fr" || reply.HTML != "<p>Commande envoyée.</p>" || detections.Load() != 1 {
		t.Fatalf("unexpected outgoing translation: %+v", reply)
	}
	unsafeReply.Store(true)
	e.Do("POST", replyPath, e.agent(), map[string]any{"html": "<p>订单已发货。</p>", "target": "fr"}).Want(t, 502)
	unsafeReply.Store(false)
	if e.count(`SELECT count(*) FROM ai_usage WHERE workspace_id=$1`, e.WS.ID) != 0 {
		t.Fatal("Bilibili should not debit the workspace's AI balance")
	}

	e.Do("PATCH", settingsPath, e.admin(), map[string]any{"enabled": false}).Want(t, 200)
	e.Do("POST", translatePath, e.agent(), text).Want(t, 403)
	e.Do("PATCH", settingsPath, e.admin(), map[string]any{"enabled": true, "translation_provider": "workspace_ai"}).Want(t, 200)
	e.Do("PATCH", settingsPath, e.admin(), map[string]any{"auto_translate_incoming": true}).Want(t, 409)
	e.Do("POST", translatePath, e.agent(), text).Want(t, 404)

	// An unavailable Bilibili channel never forwards content to the general LLM.
	other := newEnv(t, opts{openai: true})
	other.Do("PATCH", settingsPath, other.admin(), map[string]any{"translation_provider": "bilibili"}).Want(t, 200)
	fail.Store(true)
	other.Do("POST", translatePath, other.agent(), text).Want(t, 502)
	if other.F.calls() != 0 {
		t.Fatal("provider failure sent the message to a second channel")
	}
}
