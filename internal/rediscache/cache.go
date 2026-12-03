// Package rediscache stores short-lived, encrypted results in optional Redis.
package rediscache

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"net/url"
	"sync/atomic"
	"time"

	"github.com/gomodule/redigo/redis"

	"github.com/useopendesk/opendesk/internal/crypto"
)

const (
	ioTimeout    = 150 * time.Millisecond
	retryAfter   = 5 * time.Second
	maxEntrySize = 1 << 20
)

type Cache struct {
	pool  *redis.Pool
	box   *crypto.Box
	key   []byte
	log   *slog.Logger
	retry atomic.Int64
}

type entry struct {
	Key   string
	Value json.RawMessage
}

// New creates a lazy connection pool. An empty or invalid URL leaves caching off.
func New(rawURL string, box *crypto.Box, key []byte, log *slog.Logger) *Cache {
	if rawURL == "" {
		return nil
	}
	u, err := url.Parse(rawURL)
	if err != nil || (u.Scheme != "redis" && u.Scheme != "rediss") || u.Hostname() == "" || u.Fragment != "" || box == nil || len(key) == 0 {
		log.Warn("Redis cache disabled: invalid connection configuration")
		return nil
	}
	return &Cache{box: box, key: key, log: log, pool: &redis.Pool{
		MaxIdle: 8, MaxActive: 32, IdleTimeout: time.Minute,
		DialContext: func(ctx context.Context) (redis.Conn, error) {
			return redis.DialURLContext(ctx, rawURL, redis.DialConnectTimeout(ioTimeout),
				redis.DialReadTimeout(ioTimeout), redis.DialWriteTimeout(ioTimeout), redis.DialTLSHandshakeTimeout(ioTimeout))
		},
	}}
}

func (c *Cache) Close() {
	if c != nil {
		_ = c.pool.Close()
	}
}

// Key hashes the identity and revision. Namespace is a fixed name and format version.
func (c *Cache) Key(namespace string, parts ...string) string {
	data, _ := json.Marshal(parts)
	return "od:" + namespace + ":" + crypto.HMACHex(c.key, string(data))
}

func (c *Cache) Get(ctx context.Context, key string, value any) bool {
	if !c.Available(ctx) {
		return false
	}
	sealed, err := redis.Bytes(c.do(ctx, "GET", key))
	if errors.Is(err, redis.ErrNil) {
		c.log.Debug("Redis cache", "result", "miss")
		return false
	}
	if err != nil {
		c.unavailable(ctx)
		return false
	}
	var cached entry
	if len(sealed) == 0 || len(sealed) > maxEntrySize || c.box.OpenJSON(sealed, &cached) != nil || cached.Key != key || json.Unmarshal(cached.Value, value) != nil {
		c.log.Debug("Redis cache", "result", "invalid entry")
		return false
	}
	c.log.Debug("Redis cache", "result", "hit")
	return true
}

func (c *Cache) Put(ctx context.Context, key string, value any, ttl time.Duration) {
	if ttl < time.Second || !c.Available(ctx) {
		return
	}
	data, err := json.Marshal(value)
	if err != nil || len(data) > maxEntrySize {
		return
	}
	sealed, err := c.box.SealJSON(entry{Key: key, Value: data})
	if err != nil || len(sealed) > maxEntrySize {
		return
	}
	if _, err := c.do(ctx, "SET", key, sealed, "EX", int(ttl/time.Second)); err != nil {
		c.unavailable(ctx)
	}
}

// Available reports whether a cache operation can be attempted without waiting for the retry window.
func (c *Cache) Available(ctx context.Context) bool {
	return c != nil && ctx.Err() == nil && time.Now().UnixNano() >= c.retry.Load()
}

func (c *Cache) unavailable(ctx context.Context) {
	if ctx.Err() == nil {
		c.retry.Store(time.Now().Add(retryAfter).UnixNano())
		c.log.Debug("Redis cache", "result", "unavailable")
	}
}

func (c *Cache) do(ctx context.Context, command string, args ...any) (any, error) {
	ctx, cancel := context.WithTimeout(ctx, ioTimeout)
	defer cancel()
	conn, err := c.pool.GetContext(ctx)
	if err != nil {
		return nil, err
	}
	defer conn.Close()
	return redis.DoContext(conn, ctx, command, args...)
}
