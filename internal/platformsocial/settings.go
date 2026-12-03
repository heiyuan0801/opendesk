// Package platformsocial stores the instance's operator-managed OAuth credentials.
package platformsocial

import (
	"context"
	"net/url"
	"strings"
	"unicode"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/ids"
)

var Providers = [...]string{"google", "github", "x"}

type SocialLoginProvider struct {
	Provider    string `json:"provider" enum:"google,github,x"`
	Enabled     bool   `json:"enabled"`
	ClientID    string `json:"client_id"`
	SecretSet   bool   `json:"secret_set"`
	CallbackURL string `json:"callback_url"`
}

type SocialLoginUpdate struct {
	Enabled      bool   `json:"enabled"`
	ClientID     string `json:"client_id" maxLength:"500"`
	ClientSecret string `json:"client_secret,omitempty" maxLength:"1000"`
}

type Setting struct {
	Enabled   bool
	ClientID  string
	SecretEnc []byte
	Revision  uuid.UUID
}

func Valid(id string) bool {
	return id == "google" || id == "github" || id == "x"
}

func CallbackURL(cfg *config.Config, id string) string {
	return strings.TrimRight(cfg.APIURL, "/") + "/v1/auth/oauth/" + id + "/callback"
}

func deployment(cfg *config.Config, id string) (clientID, secret string) {
	switch id {
	case "google":
		return cfg.GoogleClientID, cfg.GoogleClientSecret
	case "github":
		return cfg.GitHubClientID, cfg.GitHubClientSecret
	default:
		return "", ""
	}
}

func (row Setting) view(cfg *config.Config, id string) SocialLoginProvider {
	return SocialLoginProvider{Provider: id, Enabled: row.Enabled, ClientID: row.ClientID,
		SecretSet: len(row.SecretEnc) > 0, CallbackURL: CallbackURL(cfg, id)}
}

func Read(ctx context.Context, d *deps.Deps) (map[string]Setting, error) {
	result := make(map[string]Setting, len(Providers))
	if d.DB == nil || d.DB.Pool == nil {
		return result, nil
	}
	rows, err := d.DB.Pool.Query(ctx, `SELECT provider, enabled, client_id, client_secret_enc, revision FROM platform_social_login`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var id string
		var row Setting
		if err := rows.Scan(&id, &row.Enabled, &row.ClientID, &row.SecretEnc, &row.Revision); err != nil {
			return nil, err
		}
		result[id] = row
	}
	return result, rows.Err()
}

func Views(ctx context.Context, d *deps.Deps) ([]SocialLoginProvider, error) {
	stored, err := Read(ctx, d)
	if err != nil {
		return nil, err
	}
	result := make([]SocialLoginProvider, 0, len(Providers))
	for _, id := range Providers {
		if row, ok := stored[id]; ok {
			result = append(result, row.view(d.Cfg, id))
			continue
		}
		clientID, secret := deployment(d.Cfg, id)
		result = append(result, SocialLoginProvider{Provider: id, Enabled: clientID != "" && secret != "", ClientID: clientID,
			SecretSet: secret != "", CallbackURL: CallbackURL(d.Cfg, id)})
	}
	return result, nil
}

// Save serializes writes per provider and leaves omitted credentials intact.
func Save(ctx context.Context, d *deps.Deps, tx pgx.Tx, id string, in SocialLoginUpdate) (SocialLoginProvider, error) {
	if !Valid(id) {
		return SocialLoginProvider{}, httpx.Validation("Choose Google, GitHub or X.")
	}
	clientID := strings.TrimSpace(in.ClientID)
	secret := strings.TrimSpace(in.ClientSecret)
	if strings.IndexFunc(clientID, unicode.IsSpace) >= 0 || strings.IndexFunc(clientID, unicode.IsControl) >= 0 ||
		strings.IndexFunc(secret, unicode.IsSpace) >= 0 || strings.IndexFunc(secret, unicode.IsControl) >= 0 {
		return SocialLoginProvider{}, httpx.Validation("OAuth credentials must not contain spaces or control characters.")
	}
	if in.Enabled && id == "x" && d.Cfg.IsProduction() {
		callback, err := url.Parse(CallbackURL(d.Cfg, id))
		if err != nil || callback.Scheme != "https" || callback.Hostname() == "" {
			return SocialLoginProvider{}, httpx.Validation("X requires a public HTTPS callback URL on this instance.")
		}
	}
	if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock(hashtextextended($1, 0))`, "platform-social-login:"+id); err != nil {
		return SocialLoginProvider{}, err
	}
	var row Setting
	var previousSecret string
	err := tx.QueryRow(ctx, `SELECT enabled, client_id, client_secret_enc, revision FROM platform_social_login WHERE provider = $1`, id).
		Scan(&row.Enabled, &row.ClientID, &row.SecretEnc, &row.Revision)
	if db.IsNotFound(err) {
		row.ClientID, previousSecret = deployment(d.Cfg, id)
	} else if err != nil {
		return SocialLoginProvider{}, err
	}
	hasSecret := len(row.SecretEnc) > 0 || previousSecret != ""
	if clientID != "" && clientID != row.ClientID && hasSecret && secret == "" {
		return SocialLoginProvider{}, httpx.Validation("Enter the new client secret when changing the client ID.")
	}
	if in.Enabled && (clientID == "" || !hasSecret && secret == "") {
		return SocialLoginProvider{}, httpx.Validation("Enter both the client ID and client secret before enabling sign-in.")
	}
	switch {
	case clientID == "":
		if secret != "" {
			return SocialLoginProvider{}, httpx.Validation("Enter a client ID to save a client secret.")
		}
		row.SecretEnc = nil
	case secret != "" || previousSecret != "":
		if secret == "" {
			secret = previousSecret
		}
		row.SecretEnc, err = d.Box.Seal([]byte(secret))
		if err != nil {
			return SocialLoginProvider{}, err
		}
	}
	row.ClientID, row.Enabled, row.Revision = clientID, in.Enabled, ids.New()
	_, err = tx.Exec(ctx, `INSERT INTO platform_social_login (provider, enabled, client_id, client_secret_enc, revision)
		VALUES ($1, $2, $3, $4, $5)
		ON CONFLICT (provider) DO UPDATE SET enabled = EXCLUDED.enabled, client_id = EXCLUDED.client_id,
		client_secret_enc = EXCLUDED.client_secret_enc, revision = EXCLUDED.revision`, id, row.Enabled, row.ClientID, row.SecretEnc, row.Revision)
	return row.view(d.Cfg, id), err
}
