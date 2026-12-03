package core

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"regexp"

	"github.com/coreos/go-oidc/v3/oidc"
	"github.com/jackc/pgx/v5"
	"golang.org/x/oauth2"
	"golang.org/x/oauth2/github"

	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/platformsocial"
)

const (
	xIssuer        = "https://x.com"
	ottOAuthXState = "oauth_x_state"
)

var xUserID = regexp.MustCompile(`^[0-9]{1,19}$`)

func managedOAuthProvider(id, clientID, secret string) *oauthProvider {
	cfg := oauth2.Config{ClientID: clientID, ClientSecret: secret}
	switch id {
	case "google":
		cfg.Scopes = []string{oidc.ScopeOpenID, "email", "profile"}
		return &oauthProvider{id: id, name: "Google", kind: "oidc", issuer: "https://accounts.google.com", cfg: cfg}
	case "github":
		cfg.Endpoint, cfg.Scopes = github.Endpoint, []string{"read:user", "user:email"}
		return &oauthProvider{id: id, name: "GitHub", kind: "github", cfg: cfg}
	case "x":
		cfg.Endpoint = oauth2.Endpoint{AuthURL: "https://x.com/i/oauth2/authorize", TokenURL: "https://api.x.com/2/oauth2/token", AuthStyle: oauth2.AuthStyleInHeader}
		cfg.Scopes = []string{"tweet.read", "users.read", "users.email"}
		return &oauthProvider{id: id, name: "X", kind: "x", cfg: cfg}
	default:
		return nil
	}
}

// A row replaces the deployment default for its provider, including when disabled.
// Cache only the discovered provider for that row's revision, and read the current
// revision from Postgres for every flow regardless of which API instance serves it.
func (s *svc) oauthProvider(ctx context.Context, id string) (*oauthProvider, error) {
	if !platformsocial.Valid(id) {
		return s.oauth.byID[id], nil
	}
	rows, err := platformsocial.Read(ctx, s.d)
	if err != nil {
		return nil, err
	}
	row, set := rows[id]
	if !set {
		return s.oauth.byID[id], nil
	}
	if !row.Enabled {
		return nil, nil
	}
	rev := row.Revision.String()
	s.oauth.managedMu.Lock()
	defer s.oauth.managedMu.Unlock()
	if p := s.oauth.managed[id]; p != nil && p.revision == rev {
		return p, nil
	}
	secret, err := s.d.Box.Open(row.SecretEnc)
	if err != nil {
		return nil, err
	}
	p := managedOAuthProvider(id, row.ClientID, string(secret))
	p.revision, p.cfg.RedirectURL = rev, platformsocial.CallbackURL(s.d.Cfg, id)
	if s.oauth.managed == nil {
		s.oauth.managed = make(map[string]*oauthProvider, len(platformsocial.Providers))
	}
	s.oauth.managed[id] = p
	return p, nil
}

func (s *svc) publicOAuthProviders(ctx context.Context) ([]coreAuthProvider, error) {
	rows, err := platformsocial.Read(ctx, s.d)
	if err != nil {
		return nil, err
	}
	list := make([]coreAuthProvider, 0, len(s.oauth.list)+len(rows))
	for _, p := range s.oauth.list {
		if _, replaced := rows[p.id]; !replaced {
			list = append(list, coreAuthProvider{ID: p.id, Name: p.name})
		}
	}
	for _, id := range platformsocial.Providers {
		if rows[id].Enabled {
			p := managedOAuthProvider(id, "", "")
			list = append(list, coreAuthProvider{ID: p.id, Name: p.name})
		}
	}
	return list, nil
}

// X's OAuth state has a fixed upper bound. Store its request data behind a short,
// expiring token whose first use is bound to the initiating browser.
func (s *svc) readXOAuthState(r *http.Request, token string) (map[string]string, error) {
	bc, err := r.Cookie(oauthBindCookie)
	if err != nil || !pkceChallengeRe.MatchString(token) {
		return nil, pgx.ErrNoRows
	}
	var raw []byte
	err = s.d.DB.Pool.QueryRow(r.Context(), `UPDATE one_time_tokens SET used_at = now()
		WHERE token_hash = $1 AND purpose = $2 AND used_at IS NULL AND expires_at > now()
			AND data->>'bind' = $3
		RETURNING data`, crypto.HashToken(token), ottOAuthXState, bindHash(bc.Value)).Scan(&raw)
	if err != nil {
		return nil, err
	}
	var data map[string]string
	if err := json.Unmarshal(raw, &data); err != nil {
		return nil, err
	}
	return data, nil
}

// X /2/users/me can disclose the authenticated account's confirmed_email with
// users.email. Profile data and verification badges never attest to an email.
func (ps *oauthProviders) xIdentity(ctx context.Context, tok *oauth2.Token) (*fedIdentity, error) {
	const endpoint = "https://api.x.com/2/users/me?user.fields=confirmed_email%2Cprofile_image_url"
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return nil, err
	}
	tok.SetAuthHeader(req)
	req.Header.Set("Accept", "application/json")
	resp, err := ps.http.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("X profile: status %d", resp.StatusCode)
	}
	var profile struct {
		Data struct {
			ID             string `json:"id"`
			Name           string `json:"name"`
			Username       string `json:"username"`
			ConfirmedEmail string `json:"confirmed_email"`
			ProfileImage   string `json:"profile_image_url"`
		} `json:"data"`
	}
	if err := json.NewDecoder(io.LimitReader(resp.Body, 1<<20)).Decode(&profile); err != nil {
		return nil, err
	}
	user := profile.Data
	if !xUserID.MatchString(user.ID) {
		return nil, errors.New("X profile without a valid subject")
	}
	id := &fedIdentity{Provider: "x", Issuer: xIssuer, Subject: user.ID, Name: user.Name, AvatarURL: user.ProfileImage}
	if id.Name == "" {
		id.Name = user.Username
	}
	if email := normEmail(user.ConfirmedEmail); email != "" {
		id.Email, id.EmailVerified = email, true
	}
	return id, nil
}
