package ai

import (
	"context"
	"encoding/hex"
	"errors"
	"strconv"
	"strings"
	"time"

	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/auth"
	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type incomingTranslation struct {
	ticket  uuid.UUID
	message uuid.UUID
}

// incomingMessage authorizes the ticket and loads the current stored customer reply.
// The client's copy stays in the request for older servers.
func (s *Service) incomingMessage(ctx context.Context, p *auth.Principal, in TranslateInput, isHTML bool) (*incomingTranslation, string, error) {
	ticketID, err := uuid.Parse(in.TicketID)
	if err != nil {
		return nil, "", httpx.NotFound("Ticket")
	}
	ticket, err := resolveVisibleTicket(ctx, s.d.DB.Pool, p, ticketID.String())
	if err != nil {
		return nil, "", err
	}
	message, err := uuid.Parse(in.MessageID)
	if err != nil {
		return nil, "", httpx.NotFound("Message")
	}
	var body string
	err = s.d.DB.Pool.QueryRow(ctx, `SELECT CASE WHEN $4 THEN body_html ELSE body_text END
		FROM messages WHERE workspace_id = $1 AND ticket_id = $2 AND id = $3
		AND kind = 'reply' AND direction = 'inbound' AND author_type = 'contact'
		AND NOT auth_failed AND deleted_at IS NULL AND purged_at IS NULL AND thread_id IS NULL
		AND sent_as_reply_id IS NULL`, p.WorkspaceID, ticket, message, isHTML).Scan(&body)
	if db.IsNotFound(err) {
		return nil, "", httpx.NotFound("Message")
	}
	if err != nil {
		return nil, "", err
	}
	return &incomingTranslation{ticket: ticket, message: message}, body, nil
}

func (s *Service) translationCacheKey(workspace uuid.UUID, source *incomingTranslation, content, target string, isHTML bool, route ...string) string {
	if source == nil || s.d.Cache == nil {
		return ""
	}
	identity := []string{workspace.String(), source.ticket.String(), source.message.String(), target, strconv.FormatBool(isHTML),
		hex.EncodeToString(crypto.HashToken(content))}
	return s.d.Cache.Key("incoming-translation:v1", append(identity, route...)...)
}

// translationRouteRevision keeps cached results local to the effective provider configuration.
func (s *Service) translationRouteRevision(rt *route) string {
	cfg := s.d.Cfg
	if rt.own {
		return strings.Join([]string{rt.kind, rt.status, rt.entry.baseURL, cfg.OpenRouterBaseURL, s.anthropicBase,
			strconv.FormatInt(rt.entry.updated.UnixNano(), 10)}, "\x00")
	}
	baseURL, key := cfg.OpenAIBaseURL, cfg.OpenAIAPIKey
	if managed := cfg.PlatformOpenAI; managed != nil {
		baseURL, key = managed.BaseURL, managed.APIKey
	}
	return crypto.HMACHex(cfg.CredentialsKey, strings.Join([]string{rt.p.Name(), baseURL, key,
		cfg.OpenRouterBaseURL, cfg.OpenRouterAPIKey, s.anthropicBase, cfg.AnthropicAPIKey}, "\x00"))
}

func (s *Service) cachedTranslation(ctx context.Context, key string, load func(context.Context) (*TranslateOutput, error)) (*TranslateOutput, error) {
	if key == "" {
		return load(ctx)
	}
	cache := s.d.Cache
	read := func() (*TranslateOutput, error) {
		var out TranslateOutput
		if cache.Get(ctx, key, &out) {
			return &out, nil
		}
		translated, err := load(ctx)
		if err != nil {
			if ctx.Err() != nil {
				return nil, context.Canceled
			}
			return nil, err
		}
		cache.Put(ctx, key, translated, 30*time.Minute)
		return translated, nil
	}
	result := s.translationFlights.DoChan(key, func() (any, error) { return read() })
	select {
	case <-ctx.Done():
		return nil, ctx.Err()
	case res := <-result:
		// A caller can carry on if the request that initiated its shared call was canceled.
		if res.Shared && errors.Is(res.Err, context.Canceled) && ctx.Err() == nil {
			return read()
		}
		if res.Err != nil {
			return nil, res.Err
		}
		return res.Val.(*TranslateOutput), nil
	}
}
