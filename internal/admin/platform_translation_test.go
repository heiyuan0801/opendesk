package admin

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/useopendesk/opendesk/internal/platformtranslation"
)

func TestPlatformTranslationSettings(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	t.Cleanup(func() {
		if _, err := e.d.DB.Pool.Exec(ctx, `UPDATE platform_translation_settings SET enabled=DEFAULT,
			default_provider=DEFAULT, base_url=DEFAULT, model=DEFAULT, api_key_enc=NULL WHERE singleton`); err != nil {
			t.Error(err)
		}
	})
	const path = "/v1/admin/platform-translation"
	const fixtureKey = "synthetic-platform-translation-key"
	super := e.signInAs(t, RoleSuper)
	viewer := e.signInAs(t, RoleViewer)
	want(t, "anonymous cannot read settings", e.client(panelOrigin).do("GET", path, nil), 401)
	want(t, "viewer cannot read settings", viewer.do("GET", path, nil), 403)
	want(t, "viewer cannot test model", viewer.do("POST", path+"/test", nil), 403)
	initial := super.do("GET", path, nil)
	want(t, "read seeded channel", initial, 200)
	if initial.Body["enabled"] != false || initial.Body["has_api_key"] != false || initial.str("default_provider") != platformtranslation.WorkspaceAI ||
		initial.str("base_url") != platformtranslation.DefaultBase || initial.str("model") != platformtranslation.DefaultModel {
		t.Fatal("the seeded channel is not prefilled but disabled")
	}
	type request struct{ path, auth string }
	received := make(chan request, 4)
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		body, _ := io.ReadAll(r.Body)
		if !strings.Contains(string(body), "您好，您的工单已收到。") || r.Method != http.MethodPost {
			t.Error("the provider's test must receive only a fixed synthetic sample")
		}
		received <- request{r.URL.Path, r.Header.Get("Authorization")}
		_ = json.NewEncoder(w).Encode(map[string]any{"choices": []any{
			map[string]any{"message": map[string]string{"content": "Hello, your ticket has been received."}},
		}})
	}))
	defer srv.Close()
	draft := platformtranslation.PlatformTranslationUpdate{Enabled: true, BaseURL: srv.URL + "/v1", Model: "Index-Translate-2B", DefaultProvider: platformtranslation.Bilibili}
	test := super.do("POST", path+"/test", map[string]any{"settings": draft})
	want(t, "test a draft without saving", test, 200)
	if test.str("translation") != "Hello, your ticket has been received." || <-received != (request{"/v1/chat/completions", ""}) {
		t.Fatal("the no-key draft could not translate the sample")
	}
	if fresh := super.do("GET", path, nil); fresh.Body["enabled"] != false || fresh.str("base_url") != platformtranslation.DefaultBase {
		t.Fatal("testing a draft changed the settings")
	}
	draft.APIKey = fixtureKey
	saved := super.do("PUT", path, draft)
	want(t, "save channel and encrypted optional key", saved, 200)
	if saved.Body["has_api_key"] != true || bytes.Contains(saved.Raw, []byte(fixtureKey)) {
		t.Fatal("the API key was not stored and redacted")
	}
	var ciphertext []byte
	if err := e.d.DB.Pool.QueryRow(ctx, `SELECT api_key_enc FROM platform_translation_settings WHERE singleton`).Scan(&ciphertext); err != nil {
		t.Fatal(err)
	}
	if plain, err := e.d.Box.Open(ciphertext); err != nil || string(plain) != fixtureKey || bytes.Contains(ciphertext, []byte(fixtureKey)) {
		t.Fatal("the translation API key is not encrypted with the instance key")
	}
	draft.APIKey = ""
	draft.Model = platformtranslation.DefaultModel
	kept := super.do("PUT", path, draft)
	want(t, "same endpoint keeps the credential", kept, 200)
	if kept.Body["has_api_key"] != true {
		t.Fatal("editing the model cleared an existing credential")
	}
	want(t, "saved translation uses its API key", super.do("POST", path+"/test", nil), 200)
	if <-received != (request{"/v1/chat/completions", "Bearer " + fixtureKey}) {
		t.Fatal("the saved test did not use its credential")
	}
	draft.BaseURL = srv.URL + "/other" // a different endpoint must not inherit the key
	changed := super.do("PUT", path, draft)
	want(t, "URL change clears the credential", changed, 200)
	if changed.Body["has_api_key"] != false {
		t.Fatal("changing the base URL kept the previous endpoint's credential")
	}
	want(t, "new endpoint receives no credential", super.do("POST", path+"/test", map[string]any{}), 200)
	if <-received != (request{"/other/chat/completions", ""}) {
		t.Fatal("the new endpoint received a credential it did not own")
	}
}
