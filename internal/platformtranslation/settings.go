// Package platformtranslation manages the operator's Index-Translate channel.
package platformtranslation

import (
	"context"
	"net/netip"
	"net/url"
	"regexp"
	"strings"
	"unicode"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/netsafe"
)

const (
	WorkspaceAI       = "workspace_ai"
	Bilibili          = "bilibili"
	officialIndexHost = "index-translate.bilibili.com"
	DefaultBase       = "https://" + officialIndexHost + "/v1"
	DefaultModel      = "Index-Translate-35B-A3B"
)

// PlatformTranslationSettings is the redacted configuration. The API key remains on the server.
type PlatformTranslationSettings struct {
	Enabled         bool   `json:"enabled"`
	DefaultProvider string `json:"default_provider" enum:"workspace_ai,bilibili"`
	BaseURL         string `json:"base_url"`
	Model           string `json:"model"`
	HasAPIKey       bool   `json:"has_api_key"`
}

type PlatformTranslationUpdate struct {
	Enabled         bool   `json:"enabled"`
	DefaultProvider string `json:"default_provider" enum:"workspace_ai,bilibili"`
	BaseURL         string `json:"base_url"`
	Model           string `json:"model"`
	APIKey          string `json:"api_key,omitempty" writeOnly:"true"`
	ClearAPIKey     bool   `json:"clear_api_key,omitempty"`
}

type stored struct {
	PlatformTranslationSettings
	key []byte
}

func read(ctx context.Context, q db.Querier, lock bool) (stored, error) {
	defaults := stored{PlatformTranslationSettings: PlatformTranslationSettings{
		DefaultProvider: WorkspaceAI, BaseURL: DefaultBase, Model: DefaultModel,
	}}
	if q == nil {
		return defaults, nil
	}
	query := `SELECT enabled, default_provider, base_url, model, api_key_enc FROM platform_translation_settings WHERE singleton`
	if lock {
		query += " FOR UPDATE"
	}
	var row stored
	err := q.QueryRow(ctx, query).Scan(&row.Enabled, &row.DefaultProvider, &row.BaseURL, &row.Model, &row.key)
	if db.IsNotFound(err) && !lock {
		return defaults, nil
	}
	row.HasAPIKey = len(row.key) > 0
	return row, err
}

func pool(d *deps.Deps) db.Querier {
	if d.DB == nil || d.DB.Pool == nil {
		return nil
	}
	return d.DB.Pool
}

// Current reads the operator's configuration without exposing credentials.
func Current(ctx context.Context, d *deps.Deps) (PlatformTranslationSettings, error) {
	row, err := read(ctx, pool(d), false)
	return row.PlatformTranslationSettings, err
}

var modelID = regexp.MustCompile(`^[a-zA-Z0-9][a-zA-Z0-9_./:-]{0,159}$`)

func isDevelopment(cfg *config.Config) bool { return cfg != nil && cfg.Env == "development" }

// Normalize validates the endpoint before opening a transaction or sending a test.
func Normalize(ctx context.Context, cfg *config.Config, in PlatformTranslationUpdate) (PlatformTranslationUpdate, error) {
	if in.DefaultProvider != WorkspaceAI && in.DefaultProvider != Bilibili {
		return in, httpx.Validation("Choose a default translation channel.")
	}
	if in.DefaultProvider == Bilibili && !in.Enabled {
		return in, httpx.Validation("Enable Bilibili before choosing it as the default translation channel.")
	}
	in.BaseURL = strings.TrimRight(strings.TrimSpace(in.BaseURL), "/")
	if strings.ContainsAny(in.BaseURL, "?#") || strings.HasSuffix(in.BaseURL, "/chat/completions") {
		return in, httpx.Validation("Enter a base URL such as https://index-translate.bilibili.com/v1.")
	}
	in.Model = strings.TrimSpace(in.Model)
	if !modelID.MatchString(in.Model) {
		return in, httpx.Validation("Enter a valid Index-Translate model name.")
	}
	in.APIKey = strings.TrimSpace(in.APIKey)
	if len(in.APIKey) > 4096 || strings.IndexFunc(in.APIKey, func(r rune) bool { return unicode.IsControl(r) || unicode.IsSpace(r) }) >= 0 {
		return in, httpx.Validation("Enter a valid API key without spaces.")
	}
	if in.ClearAPIKey && in.APIKey != "" {
		return in, httpx.Validation("Choose whether to replace or clear the API key.")
	}
	dev := isDevelopment(cfg)
	if dev && in.BaseURL == DefaultBase {
		// The fixed official origin uses the dedicated development transport.
		return in, nil
	}
	if !in.Enabled {
		// Pausing the channel must work even when the provider's DNS is down.
		// The live transport also validates the destination of every test call.
		u, err := url.Parse(in.BaseURL)
		if err != nil || len(in.BaseURL) > 2000 || u.Hostname() == "" || u.User != nil {
			return in, httpx.Validation("Enter a full API base URL without credentials.")
		}
		loopback := dev && netsafe.IsLoopbackHost(u.Hostname())
		if u.Scheme != "https" && !(u.Scheme == "http" && loopback) {
			return in, httpx.Validation("The URL must use https://.")
		}
		if ip, err := netip.ParseAddr(u.Hostname()); err == nil && !loopback && !netsafe.IsPublicIP(ip) {
			return in, httpx.Validation("The URL must point to a public internet address.")
		}
		in.BaseURL = u.String()
		return in, nil
	}
	guard := netsafe.Guard{Dev: dev}
	base, err := guard.ValidateURL(ctx, in.BaseURL)
	if err != nil {
		return in, httpx.Validation(err.Error())
	}
	in.BaseURL = base
	return in, nil
}

func candidate(in PlatformTranslationUpdate, previous stored, box *crypto.Box) (stored, error) {
	row := stored{PlatformTranslationSettings: PlatformTranslationSettings{
		Enabled: in.Enabled, DefaultProvider: in.DefaultProvider, BaseURL: in.BaseURL, Model: in.Model,
	}}
	if in.APIKey != "" {
		key, err := box.Seal([]byte(in.APIKey))
		if err != nil {
			return row, err
		}
		row.key = key
	} else if !in.ClearAPIKey && previous.BaseURL == in.BaseURL {
		// A credential belongs to the endpoint for which it was supplied.
		row.key = previous.key
	}
	row.HasAPIKey = len(row.key) > 0
	return row, nil
}

// Save updates the normalized settings within the administrator's audit transaction.
func Save(ctx context.Context, tx db.Querier, box *crypto.Box, in PlatformTranslationUpdate) (PlatformTranslationSettings, error) {
	previous, err := read(ctx, tx, true)
	if err != nil {
		return PlatformTranslationSettings{}, err
	}
	row, err := candidate(in, previous, box)
	if err != nil {
		return PlatformTranslationSettings{}, err
	}
	_, err = tx.Exec(ctx, `UPDATE platform_translation_settings SET enabled=$1, default_provider=$2,
		base_url=$3, model=$4, api_key_enc=$5 WHERE singleton`, row.Enabled, row.DefaultProvider, row.BaseURL, row.Model, row.key)
	return row.PlatformTranslationSettings, err
}
