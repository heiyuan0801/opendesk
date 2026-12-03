package feishu

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"sync"
	"time"

	"github.com/useopendesk/opendesk/internal/supportchannels/channel"
)

const apiOrigin = "https://open.feishu.cn/open-apis"

var resourceID = regexp.MustCompile(`^(?:cli|ou|oc|om)_[A-Za-z0-9_-]{1,160}$`)

func idWithPrefix(value, prefix string) bool {
	return strings.HasPrefix(value, prefix+"_") && resourceID.MatchString(value)
}

type Adapter struct {
	baseURL string
	tokens  sync.Map
}

type accessToken struct {
	Value string
	Until time.Time
}

func New() *Adapter { return &Adapter{baseURL: apiOrigin} }

func (*Adapter) Describe() channel.Descriptor {
	return channel.Descriptor{
		Key: "feishu", Name: "飞书 (Feishu)",
		Description: "使用飞书自建应用机器人同步邮件工单。将连接提供的 URL 填入飞书事件订阅，并订阅 im.message.receive_v1。",
		Fields: []channel.Field{
			{Name: "app_id", Label: "App ID"},
			{Name: "app_secret", Label: "App Secret", Secret: true},
			{Name: "encrypt_key", Label: "Encrypt Key", Secret: true},
			{Name: "verification_token", Label: "Verification Token", Secret: true},
		},
	}
}

func (*Adapter) RichTextLimit() int { return 4000 }

type apiResponse struct {
	Code *int            `json:"code"`
	Data json.RawMessage `json:"data"`
}

func (a *Adapter) call(ctx context.Context, client *http.Client, method, path, token string, input any) ([]byte, error) {
	var body io.Reader
	if input != nil {
		raw, err := json.Marshal(input)
		if err != nil {
			return nil, err
		}
		body = bytes.NewReader(raw)
	}
	req, err := http.NewRequestWithContext(ctx, method, a.baseURL+path, body)
	if err != nil {
		return nil, errors.New("could not prepare Feishu request")
	}
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	if input != nil {
		req.Header.Set("Content-Type", "application/json; charset=utf-8")
	}
	resp, err := client.Do(req)
	if err != nil {
		return nil, errors.New("could not reach Feishu")
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusTooManyRequests {
		return nil, &channel.RateLimited{RetryAfter: channel.RateLimitDelay(resp.Header, 0)}
	}
	if resp.StatusCode/100 != 2 {
		return nil, fmt.Errorf("Feishu HTTP status %d", resp.StatusCode)
	}
	raw, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return nil, errors.New("could not read Feishu response")
	}
	var status apiResponse
	if err := json.Unmarshal(raw, &status); err != nil || status.Code == nil {
		return nil, errors.New("invalid Feishu response")
	}
	if *status.Code != 0 {
		return nil, fmt.Errorf("Feishu API error %d", *status.Code)
	}
	return raw, nil
}

func (a *Adapter) token(ctx context.Context, client *http.Client, cr map[string]string) (string, error) {
	appID, secret := cr["app_id"], cr["app_secret"]
	if !idWithPrefix(appID, "cli") || secret == "" {
		return "", errors.New("provide a Feishu App ID and App Secret")
	}
	// Cache one credential version per application. Rotating the secret forces a request.
	key := sha256.Sum256([]byte(secret))
	type cachedToken struct {
		accessToken
		Fingerprint [32]byte
	}
	if value, ok := a.tokens.Load(appID); ok {
		got := value.(cachedToken)
		if got.Fingerprint == key && time.Now().Before(got.Until) {
			return got.Value, nil
		}
	}
	raw, err := a.call(ctx, client, http.MethodPost, "/auth/v3/tenant_access_token/internal", "", map[string]string{"app_id": appID, "app_secret": secret})
	if err != nil {
		return "", err
	}
	var res struct {
		Token  string `json:"tenant_access_token"`
		Expire int    `json:"expire"`
	}
	if err := json.Unmarshal(raw, &res); err != nil || res.Token == "" {
		return "", errors.New("Feishu returned no tenant access token")
	}
	if res.Expire > 60 {
		a.tokens.Store(appID, cachedToken{accessToken{res.Token, time.Now().Add(time.Duration(min(res.Expire, 7200)-60) * time.Second)}, key})
	}
	return res.Token, nil
}

func (a *Adapter) Validate(ctx context.Context, client *http.Client, cr map[string]string) (channel.Account, error) {
	if len(cr["encrypt_key"]) < 8 || cr["verification_token"] == "" {
		return channel.Account{}, errors.New("provide a Feishu Encrypt Key and Verification Token")
	}
	token, err := a.token(ctx, client, cr)
	if err != nil {
		return channel.Account{}, err
	}
	raw, err := a.call(ctx, client, http.MethodGet, "/bot/v3/info", token, nil)
	if err != nil {
		return channel.Account{}, err
	}
	var res struct {
		Bot struct {
			Name   string `json:"app_name"`
			OpenID string `json:"open_id"`
		} `json:"bot"`
	}
	if err := json.Unmarshal(raw, &res); err != nil || !idWithPrefix(res.Bot.OpenID, "ou") {
		return channel.Account{}, errors.New("enable bot capability in the Feishu application")
	}
	return channel.Account{ID: cr["app_id"], Name: res.Bot.Name, Handle: "@" + res.Bot.OpenID}, nil
}

func (*Adapter) Health(context.Context, *http.Client, map[string]string, channel.Setup) (channel.Health, error) {
	return channel.Health{Status: "action_required", Detail: "Configure the callback URL and subscribe to im.message.receive_v1 in Feishu."}, nil
}

func (a *Adapter) Discover(ctx context.Context, client *http.Client, cr map[string]string) ([]channel.Destination, error) {
	token, err := a.token(ctx, client, cr)
	if err != nil {
		return nil, err
	}
	var results []channel.Destination
	cursor := ""
	for page := 0; page < 20; page++ {
		query := url.Values{"page_size": {"100"}}
		if cursor != "" {
			query.Set("page_token", cursor)
		}
		raw, err := a.call(ctx, client, http.MethodGet, "/im/v1/chats?"+query.Encode(), token, nil)
		if err != nil {
			return nil, err
		}
		var response struct {
			Data struct {
				Items []struct {
					ID   string `json:"chat_id"`
					Name string `json:"name"`
				} `json:"items"`
				Next string `json:"page_token"`
				More bool   `json:"has_more"`
			} `json:"data"`
		}
		if err := json.Unmarshal(raw, &response); err != nil {
			return nil, errors.New("invalid Feishu chat list")
		}
		for _, group := range response.Data.Items {
			if idWithPrefix(group.ID, "oc") {
				results = append(results, channel.Destination{ID: group.ID, Name: group.Name, Kind: "group", Available: true})
			}
		}
		if !response.Data.More {
			return results, nil
		}
		if response.Data.Next == "" || response.Data.Next == cursor || len(results) >= 2000 {
			return nil, errors.New("Feishu chat discovery exceeded its pagination bounds")
		}
		cursor = response.Data.Next
	}
	return nil, errors.New("Feishu chat discovery exceeded its pagination bounds")
}

func ticketText(ticket channel.Ticket) string {
	return fmt.Sprintf("#%d %s\n状态 %s · 优先级 %s\n%s", ticket.Number, ticket.Subject, ticket.Status, ticket.Priority, ticket.URL)
}

func messageBody(text string) map[string]any {
	// Feishu interprets mention markers inside text. Ticket content must not notify arbitrary users.
	content, _ := json.Marshal(map[string]string{"text": strings.ReplaceAll(text, "<", "＜")})
	return map[string]any{"msg_type": "text", "content": string(content)}
}

func (a *Adapter) message(ctx context.Context, client *http.Client, cr map[string]string, method, path string, body any) (string, error) {
	token, err := a.token(ctx, client, cr)
	if err != nil {
		return "", err
	}
	raw, err := a.call(ctx, client, method, path, token, body)
	if err != nil {
		return "", err
	}
	if method != http.MethodPost {
		return "", nil
	}
	var response struct {
		Data struct {
			MessageID string `json:"message_id"`
		} `json:"data"`
	}
	if err := json.Unmarshal(raw, &response); err != nil || !idWithPrefix(response.Data.MessageID, "om") {
		return "", errors.New("Feishu returned no message ID")
	}
	return response.Data.MessageID, nil
}

func (a *Adapter) CreateThread(ctx context.Context, client *http.Client, cr map[string]string, destination string, ticket channel.Ticket) (channel.Thread, error) {
	if !idWithPrefix(destination, "oc") {
		return channel.Thread{}, errors.New("invalid Feishu chat ID")
	}
	body := messageBody(ticketText(ticket))
	body["receive_id"] = destination
	sum := sha256.Sum256([]byte(destination + ":" + ticket.ID))
	body["uuid"] = hex.EncodeToString(sum[:24])
	message, err := a.message(ctx, client, cr, http.MethodPost, "/im/v1/messages?receive_id_type=chat_id", body)
	if err != nil {
		return channel.Thread{}, err
	}
	return channel.Thread{ID: message, RootID: message, ChannelID: destination}, nil
}

func (a *Adapter) Post(ctx context.Context, client *http.Client, cr map[string]string, thread, text string) error {
	if !idWithPrefix(thread, "om") {
		return errors.New("invalid Feishu message ID")
	}
	body := messageBody(text)
	body["reply_in_thread"] = true
	_, err := a.message(ctx, client, cr, http.MethodPost, "/im/v1/messages/"+thread+"/reply", body)
	return err
}

func (a *Adapter) Update(ctx context.Context, client *http.Client, cr map[string]string, root string, ticket channel.Ticket) error {
	if !idWithPrefix(root, "om") {
		return errors.New("invalid Feishu message ID")
	}
	_, err := a.message(ctx, client, cr, http.MethodPut, "/im/v1/messages/"+root, messageBody(ticketText(ticket)))
	return err
}
