package ai

import (
	"context"
	"net/http"
	"strings"
	"time"

	"github.com/google/uuid"
	"golang.org/x/net/html"
	"golang.org/x/net/html/atom"

	"github.com/useopendesk/opendesk/internal/helpdesk/hd"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/platformtranslation"
)

// AITranslationConfig reports translation availability independently of the general LLM.
type AITranslationConfig struct {
	Enabled              bool   `json:"enabled"`
	IncomingCache        bool   `json:"incoming_cache"`
	DefaultProvider      string `json:"default_provider" enum:"workspace_ai,bilibili"`
	Provider             string `json:"provider" enum:"workspace_ai,bilibili"`
	WorkspaceAIAvailable bool   `json:"workspace_ai_available"`
	BilibiliAvailable    bool   `json:"bilibili_available"`
}

func translationProvider(selection string, platform platformtranslation.PlatformTranslationSettings) string {
	if selection == hd.TranslationBilibili ||
		(selection == hd.TranslationDefault || selection == "") && platform.DefaultProvider == hd.TranslationBilibili {
		return hd.TranslationBilibili
	}
	return hd.TranslationWorkspaceAI
}

func translationConfig(set hd.AISettings, platform platformtranslation.PlatformTranslationSettings, workspaceAI bool) AITranslationConfig {
	provider := translationProvider(set.TranslationProvider, platform)
	available := workspaceAI
	if provider == hd.TranslationBilibili {
		available = platform.Enabled
	}
	return AITranslationConfig{
		Enabled: set.Enabled && available, DefaultProvider: translationProvider(hd.TranslationDefault, platform), Provider: provider,
		WorkspaceAIAvailable: workspaceAI, BilibiliAvailable: platform.Enabled,
	}
}

var errTranslationUnavailable = httpx.E(http.StatusConflict, "translation_provider_unavailable", "The selected translation channel is unavailable. Check the workspace's AI settings.")

func validateTranslationSettingsAvailability(patch map[string]any, workspaceAI, bilibili bool) error {
	if workspaceAI {
		return nil
	}
	for key, value := range patch {
		switch key {
		case "translation_provider", "auto_translate_incoming", "auto_translate_outgoing":
		case "enabled":
			if value == true && !bilibili {
				return errDisabled
			}
		default:
			return errDisabled
		}
	}
	return nil
}

// translationOn enforces the workspace master and suspension state for either channel.
func (s *Service) translationOn(ctx context.Context, wid uuid.UUID) (hd.AISettings, string, error) {
	set, err := s.workspaceOn(ctx, wid)
	if err != nil {
		return set, "", err
	}
	platform, err := platformtranslation.Current(ctx, s.d)
	if err != nil {
		return set, "", err
	}
	provider := translationProvider(set.TranslationProvider, platform)
	if provider == hd.TranslationBilibili {
		if !platform.Enabled {
			return set, "", errTranslationUnavailable
		}
	} else if err := s.requireLLM(ctx, wid); err != nil {
		return set, "", err
	}
	return set, provider, nil
}

func (s *Service) limitBilibiliTranslation(ctx context.Context, wid uuid.UUID) error {
	if !s.d.Limiter.Shared(ctx, "ai:bilibili-translate:"+wid.String(), 120, time.Minute) {
		return httpx.RateLimited()
	}
	return nil
}

func (s *Service) bilibiliTranslator(ctx context.Context, wid uuid.UUID) (*platformtranslation.Translator, error) {
	if err := s.limitBilibiliTranslation(ctx, wid); err != nil {
		return nil, err
	}
	return platformtranslation.Load(ctx, s.d)
}

func translateViaBilibili(ctx context.Context, translator *platformtranslation.Translator, content, target string, isHTML bool) (*TranslateOutput, error) {
	// With the target already known, a source-language call would repeat the work
	// and send the same message to the provider twice.
	res := &TranslateOutput{SourceLanguage: "und"}
	if isHTML {
		h, err := bilibiliHTML(ctx, translator, content, target)
		if err != nil {
			return nil, err
		}
		res.HTML = &h
	} else {
		text, err := translator.Translate(ctx, content, target)
		if err != nil {
			return nil, err
		}
		text = strings.TrimSpace(text)
		if text == "" {
			return nil, ErrBadOutput
		}
		res.Text = &text
	}
	return res, nil
}

func (s *Service) translateReplyViaBilibili(ctx context.Context, wid uuid.UUID, draft, target, customer string) (replyTranslationOutput, error) {
	var out replyTranslationOutput
	translator, err := s.bilibiliTranslator(ctx, wid)
	if err != nil {
		return out, err
	}
	if target == "" {
		detected, err := translator.DetectLanguage(ctx, customer)
		if err != nil {
			return out, err
		}
		target = replyLanguage(detected)
		if target == "" {
			return out, translationLanguageUnknown()
		}
	}
	out.HTML, err = bilibiliHTML(ctx, translator, draft, target)
	if err != nil {
		return replyTranslationOutput{}, err
	}
	out.TargetLanguage = target
	return out, nil
}

// bilibiliHTML sends text and formatting tags, then restores the original attributes.
// The returned structure must match so a translation cannot add a link or attachment.
func bilibiliHTML(ctx context.Context, translator *platformtranslation.Translator, markup, target string) (string, error) {
	source, err := parseTranslationHTML(markup)
	if err != nil {
		return "", ErrBadOutput
	}
	var stripped strings.Builder
	for _, n := range source {
		if text := withoutTranslationAttributes(n); text != nil {
			if err := html.Render(&stripped, text); err != nil {
				return "", ErrBadOutput
			}
		}
	}
	output, err := translator.TranslateHTML(ctx, stripped.String(), target)
	if err != nil {
		return "", err
	}
	translated, err := parseTranslationHTML(stripFence(output))
	if err != nil || !restoreTranslationAttributes(source, translated) {
		return "", ErrBadOutput
	}
	var out strings.Builder
	for _, n := range translated {
		if err := html.Render(&out, n); err != nil {
			return "", ErrBadOutput
		}
	}
	safe := hd.SanitizeRich(out.String())
	if strings.TrimSpace(hd.HTMLToText(safe)) == "" {
		return "", ErrBadOutput
	}
	return safe, nil
}

func parseTranslationHTML(markup string) ([]*html.Node, error) {
	return html.ParseFragment(strings.NewReader(markup), &html.Node{Type: html.ElementNode, Data: "div", DataAtom: atom.Div})
}

func withoutTranslationAttributes(n *html.Node) *html.Node {
	if n.Type == html.CommentNode {
		return nil
	}
	out := &html.Node{Type: n.Type, Data: n.Data, DataAtom: n.DataAtom, Namespace: n.Namespace}
	for child := n.FirstChild; child != nil; child = child.NextSibling {
		if copy := withoutTranslationAttributes(child); copy != nil {
			out.AppendChild(copy)
		}
	}
	return out
}

func restoreTranslationAttributes(source, translated []*html.Node) bool {
	i, j := 0, 0
	for {
		for i < len(source) && translationSpacer(source[i]) {
			i++
		}
		for j < len(translated) && translationSpacer(translated[j]) {
			j++
		}
		if i == len(source) || j == len(translated) {
			return i == len(source) && j == len(translated)
		}
		src, dst := source[i], translated[j]
		if src.Type != dst.Type {
			return false
		}
		if src.Type == html.ElementNode {
			if src.Data != dst.Data || src.Namespace != dst.Namespace || !restoreTranslationAttributes(translationChildren(src), translationChildren(dst)) {
				return false
			}
			dst.Attr = src.Attr
		}
		i++
		j++
	}
}

func translationSpacer(n *html.Node) bool {
	return n.Type == html.CommentNode || (n.Type == html.TextNode && strings.TrimSpace(n.Data) == "")
}

func translationChildren(n *html.Node) []*html.Node {
	var out []*html.Node
	for child := n.FirstChild; child != nil; child = child.NextSibling {
		out = append(out, child)
	}
	return out
}
