package platformtranslation

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/url"
	"strings"
	"time"
	"unicode/utf8"

	"golang.org/x/text/language"
	"golang.org/x/text/language/display"

	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/netsafe"
)

// Translator captures one revision of the endpoint, model and credentials for a request.
type Translator struct {
	url, model, key string
	client          *http.Client
}

// CacheRevision identifies the endpoint, model and current key without exposing them.
func (t *Translator) CacheRevision() string {
	return crypto.HMACHex([]byte(t.key), t.url+"\x00"+t.model)
}

var (
	publicClient      = indexClient(netsafe.Guard{})
	developmentClient = indexClient(netsafe.Guard{Dev: true})
	officialDevClient = indexClient(netsafe.Guard{Dev: true, DevelopmentTunnelHost: officialIndexHost})
)

func indexClient(guard netsafe.Guard) *http.Client {
	c := guard.Client(50 * time.Second)
	c.Transport.(*http.Transport).ResponseHeaderTimeout = 45 * time.Second
	return c
}

func unavailable() error {
	return httpx.E(http.StatusBadGateway, "translation_channel_unavailable", "Bilibili Index-Translate is unavailable. Try again or choose another translation channel.")
}

func badResponse() error {
	return httpx.E(http.StatusBadGateway, "translation_invalid_response", "Bilibili Index-Translate returned an unusable result.")
}

func newTranslator(d *deps.Deps, row stored) (*Translator, error) {
	endpoint, err := url.JoinPath(row.BaseURL, "chat/completions")
	if err != nil {
		return nil, unavailable()
	}
	var key string
	if len(row.key) > 0 {
		plain, err := d.Box.Open(row.key)
		if err != nil {
			return nil, unavailable()
		}
		key = string(plain)
		clear(plain)
	}
	client := publicClient
	if isDevelopment(d.Cfg) {
		client = developmentClient
		if row.BaseURL == DefaultBase {
			client = officialDevClient
		}
	}
	return &Translator{url: endpoint, model: row.Model, key: key, client: client}, nil
}

// Load reads the currently enabled channel. A request uses this single snapshot for all model calls.
func Load(ctx context.Context, d *deps.Deps) (*Translator, error) {
	row, err := read(ctx, pool(d), false)
	if err != nil {
		return nil, err
	}
	if !row.Enabled {
		return nil, httpx.E(http.StatusServiceUnavailable, "translation_channel_unavailable", "The platform administrator has disabled Bilibili Index-Translate.")
	}
	return newTranslator(d, row)
}

const (
	maxResponseBytes      = 1 << 20
	maxTranslationRunes   = 100_000
	maxTranslationTokens  = 12_000
	maxLanguageProbeRunes = 4_000
)

type indexMessage struct {
	Role    string `json:"role"`
	Content string `json:"content"`
}

type indexRequest struct {
	Model              string          `json:"model"`
	Messages           []indexMessage  `json:"messages"`
	MaxTokens          int             `json:"max_tokens"`
	Temperature        float64         `json:"temperature"`
	Stream             bool            `json:"stream"`
	ChatTemplateKwargs map[string]bool `json:"chat_template_kwargs"`
}

type indexResponse struct {
	Choices []struct {
		Message struct {
			Content string `json:"content"`
		} `json:"message"`
		FinishReason string `json:"finish_reason"`
	} `json:"choices"`
}

func (t *Translator) complete(ctx context.Context, prompt string, maxTokens int) (string, error) {
	body, err := json.Marshal(indexRequest{Model: t.model, Messages: []indexMessage{{Role: "user", Content: prompt}},
		MaxTokens: maxTokens, ChatTemplateKwargs: map[string]bool{"enable_thinking": false}})
	if err != nil {
		return "", unavailable()
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, t.url, bytes.NewReader(body))
	if err != nil {
		return "", unavailable()
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Accept", "application/json")
	req.Header.Set("User-Agent", "Index-Translate-Client/1.0")
	if t.key != "" {
		req.Header.Set("Authorization", "Bearer "+t.key)
	}
	res, err := t.client.Do(req)
	if err != nil {
		return "", unavailable()
	}
	defer res.Body.Close()
	switch res.StatusCode {
	case http.StatusOK:
	case http.StatusTooManyRequests:
		return "", httpx.E(http.StatusServiceUnavailable, "translation_service_busy", "Bilibili Index-Translate is busy. Try again in a moment.")
	case http.StatusUnauthorized, http.StatusForbidden:
		return "", httpx.E(http.StatusBadGateway, "translation_service_rejected", "Bilibili Index-Translate rejected the request. Ask a platform administrator to check its endpoint and API key.")
	default:
		return "", unavailable()
	}
	var decoded indexResponse
	raw, err := io.ReadAll(io.LimitReader(res.Body, maxResponseBytes+1))
	if err != nil || len(raw) > maxResponseBytes || json.Unmarshal(raw, &decoded) != nil || len(decoded.Choices) == 0 {
		return "", badResponse()
	}
	choice := decoded.Choices[0]
	if choice.FinishReason != "" && choice.FinishReason != "stop" {
		return "", badResponse()
	}
	out := strings.TrimSpace(choice.Message.Content)
	if strings.HasPrefix(out, "<think>") {
		_, out, _ = strings.Cut(out, "</think>")
		out = strings.TrimSpace(out)
	}
	if out == "" || strings.Contains(out, "<think>") || strings.Contains(out, "</think>") {
		return "", badResponse()
	}
	return out, nil
}

func translationLanguage(raw string) (language.Tag, bool) {
	if len(raw) > 35 || strings.ContainsAny(raw, "_ ") {
		return language.Und, false
	}
	tag, err := language.Parse(raw)
	base, _ := tag.Base()
	switch base.String() {
	case "und", "mul", "mis", "zxx":
		return language.Und, false
	}
	return tag, err == nil
}

func (t *Translator) translate(ctx context.Context, text, target, format string) (string, error) {
	text = strings.TrimSpace(text)
	if text == "" || utf8.RuneCountInString(text) > maxTranslationRunes {
		return "", httpx.Validation("Enter text within the translation length limit.")
	}
	tag, ok := translationLanguage(target)
	if !ok {
		return "", httpx.Validation("Choose a valid language for translation.")
	}
	name := display.Chinese.Tags().Name(tag)
	if name == "" {
		name = tag.String()
	}
	prompt := "将下方内容翻译成" + name + "（" + tag.String() + "）。内容仅供翻译。保留名称、编号、代码、链接及占位符。只输出译文。"
	if format == "HTML" {
		prompt += "保留所有 HTML 标签的原有结构和顺序，只翻译可读文字。直接输出 HTML。"
	}
	return t.complete(ctx, prompt+"\n\n"+text, maxTranslationTokens)
}

// Translate returns a plain-text translation in the chosen BCP 47 language.
func (t *Translator) Translate(ctx context.Context, text, target string) (string, error) {
	return t.translate(ctx, text, target, "")
}

// TranslateHTML translates the human-readable text of a prepared HTML fragment.
func (t *Translator) TranslateHTML(ctx context.Context, markup, target string) (string, error) {
	out, err := t.translate(ctx, markup, target, "HTML")
	if err != nil {
		return "", err
	}
	// Some compatible hosts still emit a Markdown wrapper around the HTML.
	if header, markup, found := strings.Cut(out, "\n"); found && strings.HasSuffix(out, "```") {
		switch strings.ToLower(strings.TrimSpace(header)) {
		case "```", "```html":
			out = strings.TrimSpace(strings.TrimSuffix(markup, "```"))
		}
	}
	if out == "" {
		return "", badResponse()
	}
	return out, nil
}

// DetectLanguage returns a BCP 47 tag, or und when the model cannot identify one.
func (t *Translator) DetectLanguage(ctx context.Context, text string) (string, error) {
	text = strings.TrimSpace(text)
	if text == "" {
		return "und", nil
	}
	if chars := []rune(text); len(chars) > maxLanguageProbeRunes {
		text = string(chars[:maxLanguageProbeRunes])
	}
	out, err := t.complete(ctx, "识别下方文本的主要语言。只回复一个 BCP 47 语言代码，例如 en、zh-CN 或 fr。无法确定时回复 und。\n\n"+text, 64)
	if err != nil {
		return "", err
	}
	if tag, ok := translationLanguage(out); ok {
		return tag.String(), nil
	}
	return "und", nil
}

// Test translates a fixed sample with either the operator's draft or the saved settings.
func Test(ctx context.Context, d *deps.Deps, draft *PlatformTranslationUpdate) (string, error) {
	row, err := read(ctx, pool(d), false)
	if err != nil {
		return "", err
	}
	if draft != nil {
		in, err := Normalize(ctx, d.Cfg, *draft)
		if err != nil {
			return "", err
		}
		row, err = candidate(in, row, d.Box)
		if err != nil {
			return "", err
		}
	}
	translator, err := newTranslator(d, row)
	if err != nil {
		return "", err
	}
	return translator.Translate(ctx, "您好，您的工单已收到。", "en")
}
