package core

import (
	"bytes"
	"html/template"
	"net/http"

	"github.com/useopendesk/opendesk/internal/appattest"
	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/httpx"
)

// The Android app uses this first-party document to render the same Turnstile
// challenge as the web sign-in. The token goes to the existing auth API for verification.
var androidTurnstilePage = template.Must(template.New("androidTurnstile").Parse(`<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Security check</title>
  <style>body{margin:8px 0;display:grid;justify-content:center;color-scheme:light dark}</style>
</head>
<body>
  <div id="challenge" data-key="{{.SiteKey}}" data-action="{{.Action}}"></div>
  <script nonce="{{.Nonce}}">
    window.androidTurnstileToken = "";
    window.showSecurityCheck = function () {
      const challenge = document.getElementById('challenge');
      turnstile.render(challenge, {
        sitekey: challenge.dataset.key,
        action: challenge.dataset.action,
        size: window.innerWidth >= 300 ? 'normal' : 'compact',
        callback: function (token) { window.androidTurnstileToken = token; },
        'expired-callback': function () { window.androidTurnstileToken = ''; },
        'error-callback': function () { window.androidTurnstileToken = ''; }
      });
    };
  </script>
  <script src="https://challenges.cloudflare.com/turnstile/v0/api.js?onload=showSecurityCheck&amp;render=explicit" async defer></script>
</body>
</html>`))

func (s *svc) androidTurnstile(w http.ResponseWriter, r *http.Request) {
	key := s.d.Cfg.TurnstileSiteKey
	if key == "" {
		httpx.WriteError(w, r, httpx.NotFound("Security check"))
		return
	}
	action := r.URL.Query().Get("action")
	switch action {
	case appattest.ActionLogin, appattest.ActionRegister, appattest.ActionPasswordForgot:
	default:
		httpx.WriteError(w, r, httpx.E(http.StatusBadRequest, "invalid_action", "Choose a supported sign-in action."))
		return
	}
	nonce := crypto.RandomToken(18)
	var body bytes.Buffer
	if err := androidTurnstilePage.Execute(&body, struct{ SiteKey, Action, Nonce string }{key, action, nonce}); err != nil {
		httpx.WriteError(w, r, httpx.E(http.StatusInternalServerError, "internal_error", "The security check could not be opened."))
		return
	}
	h := w.Header()
	h.Set("Content-Type", "text/html; charset=utf-8")
	h.Set("Cache-Control", "no-store")
	h.Set("Content-Security-Policy", "default-src 'none'; script-src 'nonce-"+nonce+"' https://challenges.cloudflare.com; frame-src https://challenges.cloudflare.com; connect-src https://challenges.cloudflare.com; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'")
	_, _ = w.Write(body.Bytes())
}
