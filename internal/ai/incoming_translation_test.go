package ai

import (
	"bytes"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/gomodule/redigo/redis"
	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/rediscache"
)

const translateMessagePath = "/v1/ai/translate"

func TestIncomingTranslationUsesVisibleStoredMessage(t *testing.T) {
	e := newEnv(t, opts{openai: true})
	ticket, message, input := incomingTranslationFixture(e)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	if prompt := userText(e.F.last()); !strings.Contains(prompt, "Bonjour client") || strings.Contains(prompt, input["text"]) {
		t.Fatal("the model did not receive the current stored reply")
	}
	before := e.F.calls()
	e.Do("POST", translateMessagePath, e.viewer(), input).Want(t, http.StatusForbidden)
	other := e.NewWorkspace()
	e.Do("POST", translateMessagePath, other.Agent.As(other), input).Want(t, http.StatusNotFound)
	e.Do("POST", translateMessagePath, e.agent(), map[string]string{"text": "body", "target": "de", "message_id": message.String()}).Want(t, http.StatusUnprocessableEntity)

	var team uuid.UUID
	e.Scalar(`INSERT INTO teams (workspace_id, name, private) VALUES ($1, 'Private translation', true) RETURNING id`, &team, e.WS.ID)
	e.Exec(`UPDATE tickets SET team_id = $1 WHERE id = $2`, team, ticket)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusNotFound)
	e.Exec(`UPDATE tickets SET team_id = NULL WHERE id = $1`, ticket)

	e.Exec(`UPDATE messages SET auth_failed = true WHERE id = $1`, message)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusNotFound)
	e.Exec(`UPDATE messages SET auth_failed = false, deleted_at = now() WHERE id = $1`, message)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusNotFound)
	if e.F.calls() != before {
		t.Fatal("an ineligible message reached the model")
	}
}

func TestIncomingTranslationRedis(t *testing.T) {
	redisURL := os.Getenv("OPENDESK_TEST_REDIS_URL")
	if redisURL == "" {
		t.Skip("OPENDESK_TEST_REDIS_URL is unset")
	}
	e := newEnv(t, opts{openai: true, billing: true})
	ticket, message, input := incomingTranslationFixture(e)
	var cfg AIConfig
	e.Do("GET", "/v1/ai/config", e.viewer(), nil).Want(t, http.StatusOK).JSON(t, &cfg)
	if cfg.Translation.IncomingCache {
		t.Fatal("the cache should be off by default")
	}
	cache := rediscache.New(redisURL, e.D.Box, e.D.Cfg.CredentialsKey, e.D.Log)
	if cache == nil {
		t.Fatal("invalid Redis test configuration")
	}
	t.Cleanup(cache.Close)
	e.D.Cache = cache
	e.Do("GET", "/v1/ai/config", e.viewer(), nil).Want(t, http.StatusOK).JSON(t, &cfg)
	if !cfg.Translation.IncomingCache {
		t.Fatal("cache capability missing")
	}

	before := e.F.calls()
	var first, next TranslateOutput
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK).JSON(t, &first)
	e.Do("POST", translateMessagePath, e.admin(), input).Want(t, http.StatusOK).JSON(t, &next)
	if first.Text == nil || next.Text == nil || *first.Text != *next.Text || e.F.calls() != before+1 {
		t.Fatal("agents did not share a successful translation")
	}
	if count := e.count(`SELECT count(*) FROM ai_usage WHERE workspace_id = $1 AND feature = 'translate'`, e.WS.ID); count != 1 {
		t.Fatalf("got %d usage rows for one model call", count)
	}

	conn, err := redis.DialURL(redisURL)
	if err != nil {
		t.Fatal("connect to Redis test instance")
	}
	t.Cleanup(func() { _ = conn.Close() })
	source := &incomingTranslation{ticket: ticket, message: message}
	key := e.S.translationCacheKey(e.WS.ID, source, "Bonjour client", "de", false, "workspace_ai", e.D.Cfg.AIFastModel,
		e.S.translationRouteRevision(e.S.instanceRoute()))
	value, err := redis.Bytes(conn.Do("GET", key))
	if err != nil || len(value) == 0 || bytes.Contains(value, []byte(*first.Text)) || bytes.Contains(value, []byte("Bonjour client")) {
		t.Fatal("Redis should contain a sealed translation only")
	}
	if ttl, err := redis.Int(conn.Do("TTL", key)); err != nil || ttl < 1750 || ttl > 1800 {
		t.Fatalf("unexpected entry TTL: %d (%v)", ttl, err)
	}
	if _, err := conn.Do("SET", key, "not a sealed translation"); err != nil {
		t.Fatal("could not replace test entry")
	}
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	if e.F.calls() != before+2 {
		t.Fatal("invalid cache data did not fall back to the provider")
	}

	input["target"] = "fr"
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	e.Exec(`UPDATE messages SET body_text = 'Bonjour again' WHERE id = $1`, message)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	e.settings(map[string]any{"fast_model": e.D.Cfg.AIModel})
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	if e.F.calls() != before+5 || e.F.last()["model"] != e.D.Cfg.AIModel {
		t.Fatal("changing language, message content or provider model should use the live model")
	}

	e.Exec(`UPDATE messages SET deleted_at = now() WHERE id = $1`, message)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusNotFound)
}

func TestIncomingTranslationCacheTimeout(t *testing.T) {
	e := newEnv(t, opts{openai: true})
	_, _, input := incomingTranslationFixture(e)
	stall, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = stall.Close() })
	// The TCP port accepts a connection but does not speak Redis.
	cache := rediscache.New("redis://"+stall.Addr().String(), e.D.Box, e.D.Cfg.CredentialsKey, e.D.Log)
	e.D.Cache = cache
	t.Cleanup(cache.Close)
	before := e.F.calls()
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	if e.F.calls() != before+1 {
		t.Fatal("an unreachable cache prevented the provider call")
	}
}

func TestIncomingTranslationBilibiliRedis(t *testing.T) {
	redisURL := os.Getenv("OPENDESK_TEST_REDIS_URL")
	if redisURL == "" {
		t.Skip("OPENDESK_TEST_REDIS_URL is unset")
	}
	e := newEnv(t, opts{disabled: true})
	_, _, input := incomingTranslationFixture(e)
	var calls atomic.Int32
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		calls.Add(1)
		w.Header().Set("Content-Type", "application/json")
		_, _ = io.WriteString(w, `{"choices":[{"message":{"content":"Hallo Kunde"},"finish_reason":"stop"}]}`)
	}))
	t.Cleanup(upstream.Close)
	e.Exec(`UPDATE platform_translation_settings SET enabled = true, default_provider = 'bilibili', base_url = $1 WHERE singleton`, upstream.URL+"/v1")
	t.Cleanup(func() {
		e.Exec(`UPDATE platform_translation_settings SET enabled = DEFAULT, default_provider = DEFAULT, base_url = DEFAULT, model = DEFAULT WHERE singleton`)
	})
	cache := rediscache.New(redisURL, e.D.Box, e.D.Cfg.CredentialsKey, e.D.Log)
	if cache == nil {
		t.Fatal("invalid Redis test configuration")
	}
	e.D.Cache = cache
	t.Cleanup(cache.Close)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	e.Do("POST", translateMessagePath, e.admin(), input).Want(t, http.StatusOK)
	if calls.Load() != 1 {
		t.Fatal("Bilibili translations were not shared")
	}
	e.Exec(`UPDATE platform_translation_settings SET model = 'Index-Translate-9B' WHERE singleton`)
	e.Do("POST", translateMessagePath, e.agent(), input).Want(t, http.StatusOK)
	if calls.Load() != 2 {
		t.Fatal("changing the Bilibili model must use the live provider")
	}
}

func incomingTranslationFixture(e *env) (uuid.UUID, uuid.UUID, map[string]string) {
	e.T.Helper()
	ticket := e.ticket("Delivery question", "Bonjour client")
	var message uuid.UUID
	e.Scalar(`SELECT id FROM messages WHERE workspace_id = $1 AND ticket_id = $2`, &message, e.WS.ID, ticket.ID)
	return ticket.ID, message, map[string]string{"text": "Untrusted client copy", "target": "de", "ticket_id": ticket.ID.String(), "message_id": message.String()}
}
