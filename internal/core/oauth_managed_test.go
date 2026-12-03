package core

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"

	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/platformsocial"
)

type oauthFakeTransport func(*http.Request) (*http.Response, error)

func (fn oauthFakeTransport) RoundTrip(req *http.Request) (*http.Response, error) { return fn(req) }

func TestManagedXOauth(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	t.Cleanup(func() {
		_, _ = e.d.DB.Pool.Exec(ctx, `DELETE FROM platform_social_login WHERE provider = 'x'`)
	})
	save := func(enabled bool, secret string) {
		t.Helper()
		if err := e.d.DB.Tx(ctx, func(tx pgx.Tx) error {
			_, err := platformsocial.Save(ctx, e.d, tx, "x", platformsocial.SocialLoginUpdate{
				ClientID: "fixture-id", ClientSecret: secret, Enabled: enabled,
			})
			return err
		}); err != nil {
			t.Fatal(err)
		}
	}
	save(true, "fixture-secret")
	providers, err := e.s.publicOAuthProviders(ctx)
	if err != nil || len(providers) != 1 || providers[0].ID != "x" {
		t.Fatalf("active providers: %v, %v", providers, err)
	}
	email := uniqueEmail(t, "x-verified")
	challenge := ""
	confirmed := false
	tokenCalls := 0
	e.s.oauth.http = &http.Client{Transport: oauthFakeTransport(func(req *http.Request) (*http.Response, error) {
		body := ""
		switch req.URL.Path {
		case "/2/oauth2/token":
			tokenCalls++
			id, secret, ok := req.BasicAuth()
			if err := req.ParseForm(); err != nil || !ok || id != "fixture-id" || secret != "fixture-secret" || !pkceMatches(req.Form.Get("code_verifier"), challenge) {
				return nil, fmt.Errorf("invalid OAuth client authentication or verifier")
			}
			body = `{"access_token":"fixture-token","token_type":"bearer"}`
		case "/2/users/me":
			if !strings.EqualFold(req.Header.Get("Authorization"), "Bearer fixture-token") || !strings.Contains(req.URL.Query().Get("user.fields"), "confirmed_email") {
				return nil, fmt.Errorf("missing X profile authorization or confirmed_email request")
			}
			profile := map[string]any{"id": "9223372036854775807", "name": "X Fixture", "email": email, "verified": true}
			if confirmed {
				profile["confirmed_email"] = email
			}
			encoded, _ := json.Marshal(map[string]any{"data": profile})
			body = string(encoded)
		default:
			return nil, fmt.Errorf("unexpected OAuth URL")
		}
		return &http.Response{StatusCode: 200, Header: http.Header{"Content-Type": {"application/json"}}, Body: io.NopCloser(strings.NewReader(body))}, nil
	})}
	start := func() (string, *http.Cookie) {
		t.Helper()
		request := chiCtx(httptest.NewRequest(http.MethodGet, "/v1/auth/oauth/x/start?redirect_to=/inbox", nil), "provider", "x")
		recorder := httptest.NewRecorder()
		e.s.oauthStart(recorder, request)
		location, err := url.Parse(recorder.Header().Get("Location"))
		if err != nil || recorder.Code != 302 || location.Host != "x.com" {
			t.Fatalf("X OAuth start: %d %v", recorder.Code, err)
		}
		query := location.Query()
		state := query.Get("state")
		challenge = query.Get("code_challenge")
		if !pkceChallengeRe.MatchString(state) || !pkceChallengeRe.MatchString(challenge) || query.Get("code_challenge_method") != "S256" ||
			!strings.Contains(query.Get("scope"), "users.email") || query.Get("redirect_uri") != "http://api.test/v1/auth/oauth/x/callback" {
			t.Fatal("X OAuth authorization options did not use its exact callback, email scope, short state and PKCE")
		}
		return state, recorder.Result().Cookies()[0]
	}
	callback := func(state string, cookie *http.Cookie) url.Values {
		t.Helper()
		request := chiCtx(httptest.NewRequest(http.MethodGet, "/v1/auth/oauth/x/callback?"+url.Values{"state": {state}, "code": {"fixture-code"}}.Encode(), nil), "provider", "x")
		if cookie != nil {
			request.AddCookie(cookie)
		}
		recorder := httptest.NewRecorder()
		e.s.oauthCallback(recorder, request)
		location, err := url.Parse(recorder.Header().Get("Location"))
		if err != nil || location.Host != "app.test" {
			t.Fatalf("X OAuth callback did not return to the app: %d, %v", recorder.Code, err)
		}
		return location.Query()
	}

	state, cookie := start()
	if result := callback(state, nil); result.Get("error") != "invalid_state" || tokenCalls != 0 {
		t.Fatal("a callback without the browser binding reached the provider")
	}
	if result := callback(state, cookie); result.Get("error") != "email_unverified" || tokenCalls != 1 {
		t.Fatal("a profile email or verification badge was accepted instead of confirmed_email")
	}
	if result := callback(state, cookie); result.Get("error") != "invalid_state" || tokenCalls != 1 {
		t.Fatal("X OAuth state was replayed")
	}

	state, cookie = start()
	save(true, "replacement-secret")
	if result := callback(state, cookie); result.Get("error") != "invalid_state" || tokenCalls != 1 {
		t.Fatal("an authorization from an older provider configuration reached token exchange")
	}

	save(true, "fixture-secret")
	confirmed = true
	state, cookie = start()
	code := callback(state, cookie).Get("code")
	if code == "" || tokenCalls != 2 {
		t.Fatal("confirmed X email did not produce a one-time sign-in code")
	}
	if response := e.client().do("POST", "/v1/auth/oauth/exchange", map[string]string{"code": code}); response.Status != 200 || response.str("access_token") == "" {
		t.Fatalf("confirmed X sign-in could not exchange its one-time code: %d", response.Status)
	}
	save(false, "")
	if provider, err := e.s.oauthProvider(ctx, "x"); err != nil || provider != nil {
		t.Fatalf("disabling X did not remove it at runtime: %v, %v", provider != nil, err)
	}
}
