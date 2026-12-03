package admin

import (
	"bytes"
	"context"
	"testing"
)

func TestPlatformSocialLogin(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	t.Cleanup(func() {
		_, _ = e.d.DB.Pool.Exec(ctx, `DELETE FROM platform_social_login WHERE provider IN ('google','github')`)
	})
	super := e.signInAs(t, RoleSuper)
	viewer := e.signInAs(t, RoleViewer)
	const base = "/v1/admin/platform-social-login"
	const key = "/github"
	e.d.Cfg.GoogleClientID, e.d.Cfg.GoogleClientSecret = "deployment-id", "deployment-secret"
	want(t, "anonymous list", e.client(panelOrigin).do("GET", base, nil), 401)
	want(t, "viewer list", viewer.do("GET", base, nil), 403)
	want(t, "viewer write", viewer.do("PUT", base+key, map[string]any{"enabled": false, "client_id": ""}), 403)
	initial := super.do("GET", base, nil)
	want(t, "list social login settings", initial, 200)
	if !bytes.Contains(initial.Raw, []byte("deployment-id")) || bytes.Contains(initial.Raw, []byte("deployment-secret")) {
		t.Fatal("the admin list did not return public credentials metadata without secrets")
	}
	const clientSecret = "fixture-social-credential"
	want(t, "require a client secret", super.do("PUT", base+key, map[string]any{"enabled": true, "client_id": "fixture-id"}), 422)
	saved := super.do("PUT", base+key, map[string]any{"enabled": true, "client_id": "fixture-id", "client_secret": clientSecret})
	want(t, "save Github login", saved, 200)
	if saved.Body["secret_set"] != true || bytes.Contains(saved.Raw, []byte(clientSecret)) {
		t.Fatal("the save response exposed credentials or omitted secret status")
	}
	public := e.client("http://app.test").do("GET", "/v1/auth/config", nil)
	want(t, "read public providers", public, 200)
	if !bytes.Contains(public.Raw, []byte(`"id":"github"`)) || bytes.Contains(public.Raw, []byte(clientSecret)) ||
		bytes.Contains(public.Raw, []byte("fixture-id")) {
		t.Fatal("saved GitHub provider was not visible immediately or credentials reached the public config")
	}
	var sealed []byte
	if err := e.d.DB.Pool.QueryRow(ctx, `SELECT client_secret_enc FROM platform_social_login WHERE provider = 'github'`).Scan(&sealed); err != nil {
		t.Fatal(err)
	}
	cleartext, err := e.d.Box.Open(sealed)
	if err != nil || bytes.Contains(sealed, []byte(clientSecret)) || string(cleartext) != clientSecret {
		t.Fatal("OAuth secret was not sealed")
	}
	disabled := super.do("PUT", base+key, map[string]any{"enabled": false, "client_id": "fixture-id"})
	want(t, "disable login", disabled, 200)
	if disabled.Body["enabled"] != false || disabled.Body["secret_set"] != true {
		t.Fatal("disabling removed saved credentials or still reported the provider as enabled")
	}
	public = e.client("http://app.test").do("GET", "/v1/auth/config", nil)
	if bytes.Contains(public.Raw, []byte(`"id":"github"`)) {
		t.Fatal("disabled GitHub sign-in was still publicly available")
	}
}
