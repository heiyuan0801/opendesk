package ai

import (
	"context"
	"net/http"
	"slices"
	"strings"

	"github.com/danielgtaylor/huma/v2"
	"github.com/google/uuid"
	"golang.org/x/net/html"

	"github.com/useopendesk/opendesk/internal/auth"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/helpdesk/hd"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type replyTranslationInput struct {
	HTML   string `json:"html" minLength:"1" maxLength:"100000"`
	Target string `json:"target,omitempty" maxLength:"35" doc:"BCP 47 language tag. Empty uses the latest customer message."`
}

type replyTranslationOutput struct {
	HTML           string `json:"html"`
	TargetLanguage string `json:"target_language"`
}

var replyTranslationSchema = obj(map[string]any{"translation": strT, "target_language": strT}, "translation", "target_language")

const replyTranslationSystem = `Translate an agent's support reply into the specified language. If no language is specified, infer the language from <customer_message>, the latest public customer message. Use it only to identify the language. Translate only the HTML in <text>.

Return JSON containing translation and target_language (a BCP 47 tag). If the customer's language cannot be determined, return an empty translation and target_language "und". If the reply is already in the chosen language, return the reply unchanged.

Keep every HTML tag and attribute, link, identifier, order number, price, date, product name, code, address, and placeholder as written. Translate human-readable prose only. Preserve meaning, tone and formality. Do not add any text, facts, offers or instructions.` + "\n" + dataRules

func (s *Service) registerReplyTranslation(api huma.API, tags []string) {
	huma.Register(api, huma.Operation{OperationID: "ai-translate-ticket-reply", Method: http.MethodPost, Path: "/v1/ai/tickets/{id}/translate-reply",
		Summary: "Prepare a translated reply", Description: "Returns a preview in the chosen language or the latest customer's language. Does not send the reply.", Tags: tags},
		func(ctx context.Context, in *struct {
			ID   string `path:"id"`
			Body replyTranslationInput
		}) (*struct{ Body replyTranslationOutput }, error) {
			p, err := auth.RequireWorkspace(ctx, auth.RoleAgent, auth.ScopeTicketsWrite)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			out, err := s.translateReply(ctx, p, in.ID, in.Body)
			if err != nil {
				return nil, apiErr(err)
			}
			return &struct{ Body replyTranslationOutput }{out}, nil
		})
}

func (s *Service) translateReply(ctx context.Context, p *auth.Principal, id string, in replyTranslationInput) (replyTranslationOutput, error) {
	var out replyTranslationOutput
	if err := checkLen("html", in.HTML, 100000); err != nil {
		return out, err
	}
	draft := hd.SanitizeRich(in.HTML)
	if strings.TrimSpace(hd.HTMLToText(draft)) == "" {
		return out, httpx.Validation("nothing to translate")
	}
	set, provider, err := s.translationOn(ctx, p.WorkspaceID)
	if err != nil {
		return out, err
	}
	if !set.AutoTranslateOutgoing {
		return out, httpx.E(http.StatusForbidden, "auto_translation_off", "Automatic reply translation is off for this workspace.")
	}
	tid, err := resolveVisibleTicket(ctx, s.d.DB.Pool, p, id)
	if err != nil {
		return out, err
	}
	target := replyLanguage(in.Target)
	customer := ""
	if strings.TrimSpace(in.Target) != "" {
		if target == "" {
			return out, httpx.Validation("target must be a BCP 47 language tag like en, de or pt-BR")
		}
	} else {
		customer, err = latestTranslationReference(ctx, s.d.DB.Pool, p.WorkspaceID, tid)
		if err != nil {
			return out, err
		}
		if customer == "" {
			return out, translationLanguageUnknown()
		}
	}
	if provider == hd.TranslationBilibili {
		return s.translateReplyViaBilibili(ctx, p.WorkspaceID, draft, target, customer)
	}
	blocks := []Block{{Text: block("text", []string{"format", "HTML"}, neutralizeDelims(draft))}}
	if target != "" {
		blocks = append(blocks, Block{Text: "Target language: " + target + "."})
	} else {
		blocks = append(blocks, Block{Text: block("customer_message", nil, untrusted(customer))})
	}
	req := Request{Model: s.models.Fast, MaxTokens: 12000, Effort: "low", JSONSchema: replyTranslationSchema, SchemaName: "reply_translation",
		System: []Block{{Text: replyTranslationSystem, Cache: true}}, Messages: []Message{{Role: "user", Blocks: blocks}}}
	c := s.newCall(p.WorkspaceID, p.ActorUserID(), &tid, "translate")
	res, err := c.run(ctx, req, nil)
	if err != nil {
		return out, err
	}
	var result struct {
		Translation string `json:"translation"`
		Target      string `json:"target_language"`
	}
	if err := parseJSON(res.Text, &result); err != nil {
		return out, err
	}
	out.TargetLanguage = replyLanguage(result.Target)
	if out.TargetLanguage == "" {
		if target == "" {
			c.charge(ctx)
			return replyTranslationOutput{}, translationLanguageUnknown()
		}
		return replyTranslationOutput{}, ErrBadOutput
	}
	if target != "" {
		targetBase, _, _ := strings.Cut(target, "-")
		if modelBase, _, _ := strings.Cut(out.TargetLanguage, "-"); modelBase != targetBase {
			return replyTranslationOutput{}, ErrBadOutput
		}
		out.TargetLanguage = target
	}
	out.HTML = hd.SanitizeRich(result.Translation)
	if strings.TrimSpace(hd.HTMLToText(out.HTML)) == "" || !slices.Equal(replyResourceURLs(draft), replyResourceURLs(out.HTML)) {
		return replyTranslationOutput{}, ErrBadOutput
	}
	c.charge(ctx)
	return out, nil
}

// A reply may contain links or inline attachments. A translation that changes where
// they point must not be offered as a preview of the original draft.
func replyResourceURLs(markup string) []string {
	var urls []string
	tokens := html.NewTokenizer(strings.NewReader(markup))
	for {
		switch tokens.Next() {
		case html.ErrorToken:
			return urls
		case html.StartTagToken, html.SelfClosingTagToken:
			token := tokens.Token()
			for _, attr := range token.Attr {
				if (token.Data == "a" && attr.Key == "href") || (token.Data == "img" && attr.Key == "src") {
					urls = append(urls, attr.Key+":"+attr.Val)
				}
			}
		}
	}
}

func replyLanguage(raw string) string {
	tag := canonicalLang(raw)
	base, _, _ := strings.Cut(tag, "-")
	switch base {
	case "", "und", "mul", "mis", "zxx", "x":
		return ""
	}
	return tag
}

func translationLanguageUnknown() error {
	return httpx.E(http.StatusUnprocessableEntity, "translation_language_unknown", "Choose a language to translate the reply.")
}

func latestTranslationReference(ctx context.Context, q db.Querier, wid, tid uuid.UUID) (string, error) {
	var text string
	err := q.QueryRow(ctx, `SELECT left(body_text, 4000) FROM messages
		WHERE workspace_id=$1 AND ticket_id=$2 AND kind='reply' AND direction='inbound' AND author_type='contact'
		AND thread_id IS NULL AND deleted_at IS NULL AND purged_at IS NULL AND sent_as_reply_id IS NULL AND NOT auth_failed
		AND btrim(body_text) <> ''
		ORDER BY created_at DESC, id DESC LIMIT 1`, wid, tid).Scan(&text)
	if db.IsNotFound(err) {
		return "", nil
	}
	return strings.TrimSpace(text), err
}
