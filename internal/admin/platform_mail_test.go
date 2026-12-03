package admin

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/emersion/go-smtp"

	"github.com/useopendesk/opendesk/internal/mailer"
	"github.com/useopendesk/opendesk/internal/platformmail"
)

type smtpFixtureSession struct{ messages chan<- string }

func (f smtpFixtureSession) Reset()                               {}
func (f smtpFixtureSession) Logout() error                        { return nil }
func (f smtpFixtureSession) Mail(string, *smtp.MailOptions) error { return nil }
func (f smtpFixtureSession) Rcpt(string, *smtp.RcptOptions) error { return nil }
func (f smtpFixtureSession) Data(r io.Reader) error {
	raw, err := io.ReadAll(r)
	if err == nil {
		f.messages <- string(raw)
	}
	return err
}

type fallbackMailCapture struct{ sent chan<- mailer.Mail }

func (c fallbackMailCapture) Send(_ context.Context, message mailer.Mail) error {
	c.sent <- message
	return nil
}

func TestPlatformMail(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	t.Cleanup(func() {
		_, err := e.d.DB.Pool.Exec(ctx, `UPDATE platform_mail_settings SET signup_enabled=NULL, smtp_override=false,
			sender='', smtp_host='', smtp_port=587, smtp_tls='starttls', smtp_username='', smtp_password_enc=NULL WHERE singleton`)
		if err != nil {
			t.Error(err)
		}
	})
	e.d.Cfg.MailDriver, e.d.Cfg.MailFrom = "log", "notifications@example.test"
	super := e.signInAs(t, RoleSuper)
	viewer := e.signInAs(t, RoleViewer)
	const path = "/v1/admin/platform-mail"
	want(t, "anonymous cannot read mail settings", e.client(panelOrigin).do("GET", path, nil), 401)
	want(t, "viewer cannot read mail settings", viewer.do("GET", path, nil), 403)
	want(t, "viewer cannot change mail settings", viewer.do("PUT", path, platformmail.PlatformMailUpdate{UseDeployment: true}), 403)
	want(t, "log transport cannot send a test", super.do("POST", path+"/test", map[string]string{"recipient": "mail@example.test"}), 409, "platform_mail_log_only")

	initial := super.do("GET", path, nil)
	want(t, "deployment defaults", initial, 200)
	var current platformmail.PlatformMailSettings
	if err := json.Unmarshal(initial.Raw, &current); err != nil {
		t.Fatal(err)
	}
	if current.Source != "deployment" || current.Driver != "log" || !current.SignupEnabled || current.HasPassword {
		t.Fatalf("unexpected fallback settings: %s", initial.Raw)
	}

	fallback := make(chan mailer.Mail, 4)
	runtime := platformmail.Wrap(e.d.DB.Pool, e.d.Box, e.d.Cfg, fallbackMailCapture{fallback}, e.d.Log)
	message := mailer.Mail{To: "verify@example.test", Subject: "Verify your email", Text: "Verification fixture"}
	if err := runtime.Send(ctx, message); err != nil {
		t.Fatal(err)
	}
	if got := <-fallback; got.Subject != message.Subject {
		t.Fatalf("wrong fallback mail: %#v", got)
	}

	receiver, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	messages := make(chan string, 3)
	server := smtp.NewServer(smtp.BackendFunc(func(*smtp.Conn) (smtp.Session, error) {
		return smtpFixtureSession{messages: messages}, nil
	}))
	server.Domain = "localhost"
	go func() { _ = server.Serve(receiver) }()
	t.Cleanup(func() { _ = server.Close() })
	_, port, err := net.SplitHostPort(receiver.Addr().String())
	if err != nil {
		t.Fatal(err)
	}
	portNum, err := strconv.Atoi(port)
	if err != nil {
		t.Fatal(err)
	}

	password := "smtp-fixture-secret"
	input := platformmail.PlatformMailUpdate{From: "Support <support@example.test>", Host: "127.0.0.1", Port: portNum,
		TLS: "starttls", Username: "support", Password: &password, SignupEnabled: false}
	saved := super.do("PUT", path, input)
	want(t, "save protected SMTP settings", saved, 200)
	if bytes.Contains(saved.Raw, []byte(password)) || platformmail.SignupEnabled(ctx, e.d) {
		t.Fatal("save exposed a credential or failed to close signup")
	}
	var encrypted []byte
	if err := e.d.DB.Pool.QueryRow(ctx, `SELECT smtp_password_enc FROM platform_mail_settings WHERE singleton`).Scan(&encrypted); err != nil {
		t.Fatal(err)
	}
	plain, err := e.d.Box.Open(encrypted)
	if err != nil || string(plain) != password || bytes.Contains(encrypted, []byte(password)) {
		t.Fatal("SMTP password was not stored with the credentials key")
	}

	want(t, "registration uses the saved switch", e.client(e.d.Cfg.AppURL).do("POST", "/v1/auth/register",
		map[string]string{"email": "platform-mail-closed@example.test", "name": "Signup closed", "password": goodPassword}), 403)

	input.Password = nil
	updated := super.do("PUT", path, input)
	want(t, "keep same SMTP password", updated, 200)
	var kept []byte
	if err := e.d.DB.Pool.QueryRow(ctx, `SELECT smtp_password_enc FROM platform_mail_settings WHERE singleton`).Scan(&kept); err != nil || !bytes.Equal(kept, encrypted) {
		t.Fatal("omitting the password did not preserve it")
	}
	input.Username = "other-account"
	want(t, "do not carry the password to a new user", super.do("PUT", path, input), 422)
	input.Username, input.TLS, input.SignupEnabled = "", "none", true
	want(t, "save loopback development transport", super.do("PUT", path, input), 200)
	want(t, "test delivery goes to the saved destination", super.do("POST", path+"/test",
		map[string]string{"recipient": "mail@example.test"}), 204)
	wantMessage(t, messages, "Platform email test", "mail@example.test")

	if err := runtime.Send(ctx, message); err != nil {
		t.Fatal(err)
	}
	wantMessage(t, messages, "Verify your email", "verify@example.test")
	if len(fallback) != 0 || !platformmail.SignupEnabled(ctx, e.d) {
		t.Fatal("changing settings did not take effect at runtime")
	}

	input.Host = "169.254.169.254"
	want(t, "reject private SMTP destinations", super.do("PUT", path, input), 422)
	want(t, "restore deployment mail", super.do("PUT", path, platformmail.PlatformMailUpdate{UseDeployment: true, SignupEnabled: true}), 200)
	if err := runtime.Send(ctx, message); err != nil {
		t.Fatal(err)
	}
	if got := <-fallback; got.Subject != message.Subject {
		t.Fatalf("wrong restored fallback mail: %#v", got)
	}
	audit := super.do("GET", "/v1/admin/audit?target_id=platform-mail&limit=20", nil)
	if !bytes.Contains(audit.Raw, []byte("platform_mail.updated")) ||
		!bytes.Contains(audit.Raw, []byte("platform_mail.test_requested")) || bytes.Contains(audit.Raw, []byte(password)) {
		t.Fatal("expected redacted audit entries for changes and tests")
	}
}

func wantMessage(t *testing.T, messages <-chan string, subject, to string) {
	t.Helper()
	select {
	case content := <-messages:
		if !strings.Contains(content, "Subject: "+subject) || !strings.Contains(content, "To: "+to) {
			t.Fatalf("SMTP fixture received the wrong message")
		}
	case <-time.After(3 * time.Second):
		t.Fatal("SMTP fixture did not receive a message")
	}
}
