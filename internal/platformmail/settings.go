// Package platformmail manages instance registration and platform email settings.
package platformmail

import (
	"context"
	"errors"
	"log/slog"
	"net"
	"net/mail"
	"net/netip"
	"strings"
	"time"
	"unicode"

	"golang.org/x/net/idna"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/mailer"
	"github.com/useopendesk/opendesk/internal/netsafe"
)

// PlatformMailSettings contains the effective configuration. Credentials never leave the server.
type PlatformMailSettings struct {
	Source        string `json:"source" enum:"deployment,admin"`
	Driver        string `json:"driver" enum:"log,ses,smtp"`
	SignupEnabled bool   `json:"signup_enabled"`
	From          string `json:"from"`
	Host          string `json:"host"`
	Port          int    `json:"port"`
	TLS           string `json:"tls" enum:"starttls,tls,none"`
	Username      string `json:"username"`
	HasPassword   bool   `json:"has_password"`
}

// PlatformMailUpdate sets the registration policy and either uses deployment mail or custom SMTP.
// An omitted password preserves it on the same SMTP endpoint and username.
type PlatformMailUpdate struct {
	UseDeployment bool    `json:"use_deployment"`
	SignupEnabled bool    `json:"signup_enabled"`
	From          string  `json:"from,omitempty" maxLength:"320"`
	Host          string  `json:"host,omitempty" maxLength:"255"`
	Port          int     `json:"port,omitempty" minimum:"1" maximum:"65535"`
	TLS           string  `json:"tls,omitempty" enum:"starttls,tls,none"`
	Username      string  `json:"username,omitempty" maxLength:"320"`
	Password      *string `json:"password,omitempty" writeOnly:"true"`
}

type stored struct {
	signup *bool
	smtp   bool
	from   string
	host   string
	port   int
	tls    string
	user   string
	secret []byte
}

func load(ctx context.Context, q db.Querier, lock bool) (stored, error) {
	if q == nil {
		return stored{}, nil
	}
	query := `SELECT signup_enabled, smtp_override, sender, smtp_host, smtp_port,
		smtp_tls, smtp_username, smtp_password_enc FROM platform_mail_settings WHERE singleton`
	if lock {
		query += " FOR UPDATE"
	}
	var row stored
	err := q.QueryRow(ctx, query).Scan(&row.signup, &row.smtp, &row.from, &row.host, &row.port, &row.tls, &row.user, &row.secret)
	if db.IsNotFound(err) && !lock {
		return stored{}, nil
	}
	return row, err
}

func fromDeployment(cfg *config.Config) mailer.Options {
	driver, tlsMode, port := cfg.MailDriver, cfg.SMTPTLS, cfg.SMTPPort
	if driver == "" {
		driver = "log"
	}
	if tlsMode == "" {
		tlsMode = "starttls"
	}
	if port == 0 {
		port = 587
	}
	return mailer.Options{Driver: driver, From: cfg.MailFrom, Host: cfg.SMTPHost, Port: port,
		Username: cfg.SMTPUsername, Password: cfg.SMTPPassword, TLS: tlsMode,
		Region: cfg.SESRegion, LogBodies: cfg.MailLogBodies}
}

func (row stored) effective(cfg *config.Config) PlatformMailSettings {
	signup := cfg.SignupEnabled
	if row.signup != nil {
		signup = *row.signup
	}
	if row.smtp {
		return PlatformMailSettings{Source: "admin", Driver: "smtp", SignupEnabled: signup, From: row.from,
			Host: row.host, Port: row.port, TLS: row.tls, Username: row.user, HasPassword: len(row.secret) > 0}
	}
	o := fromDeployment(cfg)
	return PlatformMailSettings{Source: "deployment", Driver: o.Driver, SignupEnabled: signup, From: o.From,
		Host: o.Host, Port: o.Port, TLS: o.TLS, Username: o.Username, HasPassword: o.Password != ""}
}

func pool(d *deps.Deps) db.Querier {
	if d.DB == nil || d.DB.Pool == nil {
		return nil
	}
	return d.DB.Pool
}

// Current reads the redacted settings for instance admins.
func Current(ctx context.Context, d *deps.Deps) (PlatformMailSettings, error) {
	row, err := load(ctx, pool(d), false)
	if err != nil {
		return PlatformMailSettings{}, err
	}
	return row.effective(d.Cfg), nil
}

// SignupEnabled is shared by semantic registration and the public auth options.
func SignupEnabled(ctx context.Context, d *deps.Deps) bool {
	cfg := d.Cfg
	q := pool(d)
	if q == nil {
		return cfg.SignupEnabled
	}
	var enabled bool
	err := q.QueryRow(ctx, `SELECT COALESCE(signup_enabled, $1) FROM platform_mail_settings WHERE singleton`, cfg.SignupEnabled).Scan(&enabled)
	if db.IsNotFound(err) {
		return cfg.SignupEnabled
	}
	if err != nil {
		if d.Log != nil {
			d.Log.Warn("load the platform signup setting", "error", err)
		}
		return false
	}
	return enabled
}

func validHost(value string) string {
	value = strings.TrimSuffix(strings.TrimSpace(value), ".")
	if ip, err := netip.ParseAddr(strings.Trim(value, "[]")); err == nil && ip.Zone() == "" {
		return ip.String()
	}
	host, err := idna.Lookup.ToASCII(value)
	if err != nil || len(host) == 0 || len(host) > 253 {
		return ""
	}
	for _, part := range strings.Split(host, ".") {
		if len(part) == 0 || len(part) > 63 || strings.HasPrefix(part, "-") || strings.HasSuffix(part, "-") ||
			strings.ContainsFunc(part, func(r rune) bool {
				return (r < 'a' || r > 'z') && (r < '0' || r > '9') && r != '-'
			}) {
			return ""
		}
	}
	return host
}

// Normalize validates the SMTP endpoint before opening a database transaction.
func Normalize(ctx context.Context, cfg *config.Config, input PlatformMailUpdate) (PlatformMailUpdate, error) {
	if input.UseDeployment {
		return input, nil
	}
	input.From = strings.TrimSpace(input.From)
	if strings.ContainsFunc(input.From, unicode.IsControl) {
		return PlatformMailUpdate{}, httpx.Validation("Enter a valid sender email address.")
	}
	a, err := mail.ParseAddress(input.From)
	if err != nil || !strings.Contains(a.Address, "@") {
		return PlatformMailUpdate{}, httpx.Validation("Enter a valid sender email address.")
	}
	input.From = a.String()
	input.Host = validHost(input.Host)
	if input.Host == "" || input.Port < 1 || input.Port > 65535 {
		return PlatformMailUpdate{}, httpx.Validation("Enter an SMTP host and port between 1 and 65535.")
	}
	input.Username = strings.TrimSpace(input.Username)
	if input.Password != nil && len(*input.Password) > 4096 {
		return PlatformMailUpdate{}, httpx.Validation("The SMTP password is too long.")
	}
	if strings.ContainsFunc(input.Username, unicode.IsControl) ||
		(input.Password != nil && strings.ContainsFunc(*input.Password, unicode.IsControl)) {
		return PlatformMailUpdate{}, httpx.Validation("SMTP credentials cannot contain control characters.")
	}
	switch input.TLS {
	case "tls", "starttls":
	case "none":
		if cfg.Env != "development" || !netsafe.IsLoopbackHost(input.Host) || input.Username != "" {
			return PlatformMailUpdate{}, httpx.Validation("Use TLS or STARTTLS for this SMTP server.")
		}
	default:
		return PlatformMailUpdate{}, httpx.Validation("Select an SMTP encryption method.")
	}
	check, cancel := context.WithTimeout(ctx, 4*time.Second)
	defer cancel()
	guard := netsafe.Guard{Dev: cfg.Env == "development"}
	if _, err := guard.CheckHost(check, input.Host); err != nil {
		if errors.Is(err, netsafe.ErrBlocked) {
			return PlatformMailUpdate{}, httpx.Validation("The SMTP server must use a public internet address.")
		}
		return PlatformMailUpdate{}, httpx.Validation("The SMTP host could not be resolved.")
	}
	return input, nil
}

// Save atomically updates the row inside the same transaction as the audit entry.
func Save(ctx context.Context, tx db.Querier, cfg *config.Config, box *crypto.Box, input PlatformMailUpdate) (PlatformMailSettings, error) {
	if input.UseDeployment {
		_, err := tx.Exec(ctx, `UPDATE platform_mail_settings SET signup_enabled=$1, smtp_override=false,
			sender='', smtp_host='', smtp_port=587, smtp_tls='starttls', smtp_username='', smtp_password_enc=NULL WHERE singleton`,
			input.SignupEnabled)
		return (stored{signup: &input.SignupEnabled}).effective(cfg), err
	}
	old, err := load(ctx, tx, true)
	if err != nil {
		return PlatformMailSettings{}, err
	}
	row := stored{signup: &input.SignupEnabled, smtp: true, from: input.From, host: input.Host, port: input.Port, tls: input.TLS, user: input.Username}
	switch {
	case row.user != "" && input.Password != nil && *input.Password != "":
		row.secret, err = box.Seal([]byte(*input.Password))
	case row.user != "" && input.Password == nil:
		// Never send a previously supplied secret to a different SMTP host, port or account.
		switch {
		case old.smtp && old.host == row.host && old.port == row.port && old.user == row.user:
			row.secret = old.secret
		case !old.smtp && cfg.MailDriver == "smtp" && validHost(cfg.SMTPHost) == row.host &&
			fromDeployment(cfg).Port == row.port && cfg.SMTPUsername == row.user && cfg.SMTPPassword != "":
			row.secret, err = box.Seal([]byte(cfg.SMTPPassword))
		}
	case row.user == "" && input.Password != nil && *input.Password != "":
		return PlatformMailSettings{}, httpx.Validation("Enter the SMTP username for this password.")
	}
	if err != nil {
		return PlatformMailSettings{}, err
	}
	if row.user != "" && len(row.secret) == 0 {
		return PlatformMailSettings{}, httpx.Validation("Enter the SMTP password for this server and username.")
	}

	_, err = tx.Exec(ctx, `UPDATE platform_mail_settings SET signup_enabled=$1, smtp_override=true,
		sender=$2, smtp_host=$3, smtp_port=$4, smtp_tls=$5, smtp_username=$6, smtp_password_enc=$7 WHERE singleton`,
		input.SignupEnabled, row.from, row.host, row.port, row.tls, row.user, row.secret)
	return row.effective(cfg), err
}

func (row stored) smtpMailer(ctx context.Context, cfg *config.Config, box *crypto.Box, log *slog.Logger) (mailer.Mailer, error) {
	var password string
	if len(row.secret) > 0 {
		plain, err := box.Open(row.secret)
		if err != nil {
			return nil, err
		}
		password = string(plain)
		clear(plain)
	}
	guard := netsafe.Guard{Dev: cfg.Env == "development"}
	dial := guard.DialContext(&net.Dialer{Timeout: 8 * time.Second})
	return mailer.New(ctx, mailer.Options{Driver: "smtp", From: row.from, Host: row.host, Port: row.port,
		Username: row.user, Password: password, TLS: row.tls,
		DialContext: func(ctx context.Context, network, addr string) (net.Conn, error) {
			conn, err := dial(ctx, network, addr)
			if err != nil || row.tls != "none" {
				return conn, err
			}
			// Plaintext transport is only for a development fixture on this machine.
			if peer, ok := conn.RemoteAddr().(*net.TCPAddr); ok && peer.IP.IsLoopback() {
				return conn, nil
			}
			_ = conn.Close()
			return nil, netsafe.ErrBlocked
		}}, log)
}

type liveMailer struct {
	pool     db.Querier
	cfg      *config.Config
	box      *crypto.Box
	fallback mailer.Mailer
	log      *slog.Logger
}

// Wrap selects the saved SMTP settings at send time on both the API and workers.
func Wrap(q db.Querier, box *crypto.Box, cfg *config.Config, fallback mailer.Mailer, log *slog.Logger) mailer.Mailer {
	return liveMailer{pool: q, cfg: cfg, box: box, fallback: fallback, log: log}
}

func (m liveMailer) Send(ctx context.Context, msg mailer.Mail) error {
	row, err := load(ctx, m.pool, false)
	if err != nil {
		return err
	}
	if !row.smtp {
		return m.fallback.Send(ctx, msg)
	}
	smtp, err := row.smtpMailer(ctx, m.cfg, m.box, m.log)
	if err != nil {
		return err
	}
	return smtp.Send(ctx, msg)
}

// Test sends a single sample through the currently saved transport.
func Test(ctx context.Context, d *deps.Deps, recipient string) error {
	if strings.ContainsFunc(recipient, unicode.IsControl) {
		return httpx.Validation("Enter a deliverable recipient email address.")
	}
	a, err := mail.ParseAddress(strings.TrimSpace(recipient))
	if err != nil || !strings.Contains(a.Address, "@") || mailer.Undeliverable(a.Address) {
		return httpx.Validation("Enter a deliverable recipient email address.")
	}
	row, err := load(ctx, pool(d), false)
	if err != nil {
		return err
	}
	var sender mailer.Mailer
	if row.smtp {
		sender, err = row.smtpMailer(ctx, d.Cfg, d.Box, d.Log)
	} else {
		deployment := fromDeployment(d.Cfg)
		if deployment.Driver == "log" {
			return httpx.E(409, "platform_mail_log_only", "Save sending settings before testing mail delivery.")
		}
		sender, err = mailer.New(ctx, deployment, d.Log)
	}
	if err != nil {
		return err
	}
	test := mailer.Mail{To: a.Address, Subject: "Platform email test", Text: "Your platform email settings sent this test message.",
		HTML: "<p>Your platform email settings sent this test message.</p>"}
	if err := sender.Send(ctx, test); err != nil {
		switch {
		case errors.Is(err, mailer.ErrSMTPConnect):
			return httpx.E(502, "platform_mail_connect_failed", "Could not establish the SMTP connection. Check the host, port and TLS mode.")
		case errors.Is(err, mailer.ErrSMTPAuth):
			return httpx.E(502, "platform_mail_auth_failed", "SMTP authentication failed. Check the username and password.")
		default:
			return httpx.E(502, "platform_mail_test_failed", "The mail server did not accept the message. Check the sender and recipient addresses.")
		}
	}
	return nil
}
