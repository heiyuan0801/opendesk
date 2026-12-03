package platformtranslation

import (
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/netsafe"
)

func TestOfficialIndexDevelopmentTransport(t *testing.T) {
	ctx := t.Context()
	dev := &config.Config{Env: "development"}
	input := PlatformTranslationUpdate{Enabled: true, DefaultProvider: Bilibili, Model: DefaultModel, BaseURL: DefaultBase + "/"}
	normalized, err := Normalize(ctx, dev, input)
	if err != nil || normalized.BaseURL != DefaultBase {
		t.Fatalf("the built-in URL must be accepted without resolving synthetic addresses: %q, %v", normalized.BaseURL, err)
	}
	tests := []struct {
		cfg  *config.Config
		base string
		want *http.Client
	}{
		{dev, DefaultBase, officialDevClient},
		{dev, DefaultBase + "/custom", developmentClient},
		{dev, "https://" + officialIndexHost + ":8443/v1", developmentClient},
		{dev, "https://" + officialIndexHost + ".example.org/v1", developmentClient},
		{&config.Config{Env: "production"}, DefaultBase, publicClient},
	}
	for _, test := range tests {
		row := stored{PlatformTranslationSettings: PlatformTranslationSettings{BaseURL: test.base, Model: DefaultModel}}
		translator, err := newTranslator(&deps.Deps{Cfg: test.cfg}, row)
		if err != nil || translator.client != test.want {
			t.Fatalf("unexpected client for %s in %s: %v", test.base, test.cfg.Env, err)
		}
	}
	transport := officialDevClient.Transport.(*http.Transport)
	if transport.Proxy != nil || (transport.TLSClientConfig != nil && transport.TLSClientConfig.InsecureSkipVerify) ||
		!errors.Is(officialDevClient.CheckRedirect(nil, nil), http.ErrUseLastResponse) {
		t.Fatal("the fixed official transport must keep verified TLS and refuse redirects")
	}
	for _, address := range []string{"127.0.0.1:443", "169.254.169.254:443", officialIndexHost + ":8443"} {
		if _, err := transport.DialContext(ctx, "tcp", address); !errors.Is(err, netsafe.ErrBlocked) {
			t.Fatalf("the dedicated transport allowed another endpoint %s: %v", address, err)
		}
	}
}

func TestIndexTranslateProtocol(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost || r.URL.Path != "/v1/chat/completions" ||
			r.Header.Get("User-Agent") != "Index-Translate-Client/1.0" || r.Header.Get("Authorization") != "" {
			t.Error("unexpected request to the public translation API")
			http.Error(w, "incorrect request", http.StatusBadRequest)
			return
		}
		var body indexRequest
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil || body.Model != DefaultModel ||
			len(body.Messages) != 1 || body.Messages[0].Role != "user" || body.Stream || body.Temperature != 0 {
			t.Error("invalid Index-Translate model request")
			http.Error(w, "incorrect model request", http.StatusBadRequest)
			return
		}
		if thinking, exists := body.ChatTemplateKwargs["enable_thinking"]; thinking || !exists {
			t.Error("request must disable the thinking response")
		}
		prompt := body.Messages[0].Content
		out := ""
		switch {
		case strings.Contains(prompt, "主要语言") && strings.Contains(prompt, "Bonjour"):
			out = "fr"
		case strings.Contains(prompt, "主要语言"):
			out = "Could be French or English."
		case strings.Contains(prompt, "保留所有 HTML 标签") && strings.HasSuffix(prompt, "<p>您好</p>"):
			out = "```html\n<p>Hello</p>\n```"
		case strings.Contains(prompt, "（en）") && strings.HasSuffix(prompt, "您好"):
			out = "<think>Reasoning text</think>Hello"
		default:
			t.Error("the translation prompt lost its target or source")
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"choices": []any{map[string]any{
			"finish_reason": "stop", "message": map[string]any{"content": out, "reasoning_content": "never display"},
		}}})
	}))
	defer server.Close()
	translator := &Translator{url: server.URL + "/v1/chat/completions", model: DefaultModel, client: developmentClient}
	ctx := t.Context()
	translated, err := translator.Translate(ctx, "您好", "en")
	if err != nil || translated != "Hello" {
		t.Fatalf("plain translation = %q %v", translated, err)
	}
	markup, err := translator.TranslateHTML(ctx, "<p>您好</p>", "en")
	if err != nil || markup != "<p>Hello</p>" {
		t.Fatalf("HTML translation = %q %v", markup, err)
	}
	lang, err := translator.DetectLanguage(ctx, "Bonjour, j'ai besoin d'aide.")
	if err != nil || lang != "fr" {
		t.Fatalf("language = %q %v", lang, err)
	}
	lang, err = translator.DetectLanguage(ctx, "25!")
	if err != nil || lang != "und" {
		t.Fatalf("ambiguous language = %q %v", lang, err)
	}
}

func TestIndexEndpointGuards(t *testing.T) {
	other := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		t.Error("the client followed the provider's redirect")
		w.WriteHeader(http.StatusOK)
	}))
	defer other.Close()
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Authorization") != "Bearer synthetic-test-key" {
			t.Error("the configured endpoint did not receive its credential")
		}
		http.Redirect(w, r, other.URL, http.StatusTemporaryRedirect)
	}))
	defer server.Close()
	ctx := t.Context()
	translator := &Translator{url: server.URL, model: DefaultModel, key: "synthetic-test-key", client: developmentClient}
	if _, err := translator.Translate(ctx, "测试", "en"); err == nil {
		t.Fatal("expected a safe error for a redirect")
	}
	in := PlatformTranslationUpdate{Enabled: true, DefaultProvider: Bilibili, Model: DefaultModel, BaseURL: server.URL + "/v1/"}
	if normalized, err := Normalize(ctx, &config.Config{Env: "development"}, in); err != nil || normalized.BaseURL != server.URL+"/v1" {
		t.Fatalf("development loopback normalization = %q %v", normalized.BaseURL, err)
	}
	for _, base := range []string{server.URL + "/v1", "https://127.0.0.1/v1", "https://10.0.0.1/v1", "https://example.com/v1?key=unsafe"} {
		in.BaseURL = base
		if _, err := Normalize(ctx, &config.Config{Env: "production"}, in); err == nil {
			t.Fatalf("disallowed base URL passed validation: %q", base)
		}
	}
	in.Enabled, in.DefaultProvider, in.BaseURL = false, WorkspaceAI, "https://paused.invalid/v1"
	if _, err := Normalize(ctx, &config.Config{Env: "production"}, in); err != nil {
		t.Fatalf("pausing the channel must not require working upstream DNS: %v", err)
	}
}
