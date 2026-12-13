package core

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/useopendesk/opendesk/internal/appattest"
	"github.com/useopendesk/opendesk/internal/captcha"
	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/deps"
)

func TestAndroidNativeRequest(t *testing.T) {
	s := &svc{d: &deps.Deps{Cfg: &config.Config{}}}
	for _, tc := range []struct {
		name    string
		clients []string
		origins []string
		native  bool
	}{
		{name: "native", clients: []string{"android/0.1.2"}, native: true},
		{name: "preview", clients: []string{"android/1.2.0-beta.1"}, native: true},
		{name: "origin", clients: []string{"android/0.1.2"}, origins: []string{"https://heykefu.test"}},
		{name: "empty origin", clients: []string{"android/0.1.2"}, origins: []string{""}},
		{name: "origin list", clients: []string{"android/0.1.2"}, origins: []string{"", "https://heykefu.test"}},
		{name: "no version", clients: []string{"android/"}},
		{name: "invalid version", clients: []string{"android/preview"}},
		{name: "duplicate client", clients: []string{"android/0.1.2", "desktop/1.0"}},
	} {
		t.Run(tc.name, func(t *testing.T) {
			r := httptest.NewRequest(http.MethodPost, "/v1/auth/refresh", nil)
			for _, client := range tc.clients {
				r.Header.Add(ClientHeader, client)
			}
			for _, origin := range tc.origins {
				r.Header.Add("Origin", origin)
			}
			ri := s.readReqInfo(r)
			if ri.Native != tc.native || (ri.Client == "android") != tc.native {
				t.Fatalf("unexpected request metadata: native=%t, client=%s", ri.Native, ri.Client)
			}
		})
	}
}

func TestAndroidTurnstilePage(t *testing.T) {
	s := &svc{d: &deps.Deps{Cfg: &config.Config{TurnstileSiteKey: "public-site-key"}}}
	r := httptest.NewRequest(http.MethodGet, "/v1/auth/android/turnstile?action=password_forgot", nil)
	w := httptest.NewRecorder()
	s.androidTurnstile(w, r)
	body := w.Body.String()
	csp := w.Header().Get("Content-Security-Policy")
	if w.Code != http.StatusOK || w.Header().Get("Cache-Control") != "no-store" ||
		w.Header().Get("Content-Type") != "text/html; charset=utf-8" || !strings.Contains(csp, "frame-ancestors 'none'") ||
		!strings.Contains(body, `data-key="public-site-key" data-action="password_forgot"`) {
		t.Fatalf("unexpected challenge response: status=%d, headers=%v", w.Code, w.Header())
	}
	_, nonce, ok := strings.Cut(body, `<script nonce="`)
	nonce, _, _ = strings.Cut(nonce, `"`)
	if !ok || nonce == "" || !strings.Contains(csp, "'nonce-"+nonce+"'") {
		t.Fatal("challenge page script is missing its CSP nonce")
	}
	w = httptest.NewRecorder()
	s.androidTurnstile(w, httptest.NewRequest(http.MethodGet, "/v1/auth/android/turnstile?action=other", nil))
	if w.Code != http.StatusBadRequest {
		t.Fatalf("unexpected status for unsupported action: %d", w.Code)
	}
}

func TestAndroidHumanCheckRequiresTurnstile(t *testing.T) {
	verify := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.FormValue("response") != "valid-test-token" {
			_, _ = w.Write([]byte(`{"success":false}`))
			return
		}
		_, _ = w.Write([]byte(`{"success":true,"hostname":"heykefu.test"}`))
	}))
	defer verify.Close()
	s := &svc{d: &deps.Deps{
		Cfg: &config.Config{AppAttestAppIDs: []string{"test-app"}},
		Captcha: captcha.NewTurnstileFromConfig(captcha.TurnstileConfig{
			SiteVerifyURL: verify.URL, Hostnames: []string{"heykefu.test"},
		}),
	}}
	ctx := context.Background()
	android := reqInfo{Client: "android", Native: true}
	proof := &appAttestProof{}
	if err := s.humanCheck(ctx, android, appattest.ActionLogin, "", proof); !errors.Is(err, captcha.ErrCaptcha) {
		t.Fatalf("native Android login accepted without Turnstile: %v", err)
	}
	if err := s.humanCheck(ctx, android, appattest.ActionLogin, "valid-test-token", proof); err != nil {
		t.Fatalf("native Android login did not verify a valid Turnstile token: %v", err)
	}
	if err := s.humanCheck(ctx, reqInfo{Client: "ios", Native: true}, appattest.ActionLogin, "valid-test-token", proof); !errors.Is(err, captcha.ErrCaptcha) {
		t.Fatalf("iPhone proof was not checked: %v", err)
	}
}

func TestAndroidSessionRotation(t *testing.T) {
	e := newEnv(t)
	phone := e.client()
	header := []string{ClientHeader, "android/0.1.2"}
	register := phone.do(http.MethodPost, "/v1/auth/register", map[string]any{
		"email": uniqueEmail(t, "android"), "password": goodPassword, "name": "Android Agent",
	}, header...)
	token := register.str("refresh_token")
	if register.Status != http.StatusOK || token == "" || register.Header.Get("Set-Cookie") != "" {
		t.Fatalf("Android register failed: status=%d, refresh in body=%t", register.Status, token != "")
	}
	phone.token = register.str("access_token")
	sessions := phone.do(http.MethodGet, "/v1/me/sessions", nil)
	data, _ := sessions.Body["data"].([]any)
	if sessions.Status != http.StatusOK || len(data) != 1 || data[0].(map[string]any)["client"] != "android" {
		t.Fatalf("Android session missing: status=%d, session count=%d", sessions.Status, len(data))
	}
	body := map[string]any{"refresh_token": token}
	browser := e.client().do(http.MethodPost, "/v1/auth/refresh", body, ClientHeader, "android/0.1.2", "Origin", "https://heykefu.test")
	if browser.Status != http.StatusUnauthorized || browser.str("refresh_token") != "" {
		t.Fatalf("browser refresh accepted body token: status=%d", browser.Status)
	}
	e.client().do(http.MethodPost, "/v1/auth/logout", body, ClientHeader, "android/0.1.2", "Origin", "https://heykefu.test")
	refresh := e.client().do(http.MethodPost, "/v1/auth/refresh", body, header...)
	if next := refresh.str("refresh_token"); refresh.Status != http.StatusOK || next == "" || next == token || refresh.Header.Get("Set-Cookie") != "" {
		t.Fatalf("Android refresh failed: status=%d, rotated=%t", refresh.Status, next != "" && next != token)
	}
}
