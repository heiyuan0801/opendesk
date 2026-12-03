package feishu

import (
	"context"
	"crypto/aes"
	"crypto/cipher"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/useopendesk/opendesk/internal/supportchannels/channel"
)

type openID struct {
	Value string `json:"open_id"`
}

type feishuEvent struct {
	Type      string `json:"type"`
	Token     string `json:"token"`
	Challenge string `json:"challenge"`
	Header    struct {
		ID    string `json:"event_id"`
		Type  string `json:"event_type"`
		AppID string `json:"app_id"`
		Token string `json:"token"`
	} `json:"header"`
	Event struct {
		Sender struct {
			Type string `json:"sender_type"`
			ID   openID `json:"sender_id"`
		} `json:"sender"`
		Message struct {
			ID       string `json:"message_id"`
			Root     string `json:"root_id"`
			Parent   string `json:"parent_id"`
			ChatID   string `json:"chat_id"`
			ChatType string `json:"chat_type"`
			Type     string `json:"message_type"`
			Content  string `json:"content"`
			Mentions []struct {
				Key string `json:"key"`
				ID  openID `json:"id"`
			} `json:"mentions"`
		} `json:"message"`
	} `json:"event"`
}

func signed(headers http.Header, body []byte, key string, now time.Time) bool {
	ts := headers.Get("X-Lark-Request-Timestamp")
	nonce := headers.Get("X-Lark-Request-Nonce")
	seconds, parseErr := strconv.ParseInt(ts, 10, 64)
	signature, hexErr := hex.DecodeString(headers.Get("X-Lark-Signature"))
	if parseErr != nil || hexErr != nil || nonce == "" || seconds < now.Unix()-300 || seconds > now.Unix()+300 {
		return false
	}
	hash := sha256.New()
	_, _ = hash.Write([]byte(ts + nonce + key))
	_, _ = hash.Write(body)
	return subtle.ConstantTimeCompare(signature, hash.Sum(nil)) == 1
}

func decrypt(body []byte, secret string) ([]byte, bool) {
	var envelope struct {
		Encrypt string `json:"encrypt"`
	}
	if secret == "" || json.Unmarshal(body, &envelope) != nil {
		return nil, false
	}
	data, err := base64.StdEncoding.DecodeString(envelope.Encrypt)
	if err != nil || len(data) < 2*aes.BlockSize || len(data)%aes.BlockSize != 0 {
		return nil, false
	}
	key := sha256.Sum256([]byte(secret))
	block, err := aes.NewCipher(key[:])
	if err != nil {
		return nil, false
	}
	plain := data[aes.BlockSize:]
	cipher.NewCBCDecrypter(block, data[:aes.BlockSize]).CryptBlocks(plain, plain)
	padding := int(plain[len(plain)-1])
	if padding < 1 || padding > aes.BlockSize {
		return nil, false
	}
	var mismatch byte
	for _, value := range plain[len(plain)-padding:] {
		mismatch |= value ^ byte(padding)
	}
	return plain[:len(plain)-padding], mismatch == 0
}

func sameToken(provided, expected string) bool {
	return expected != "" && subtle.ConstantTimeCompare([]byte(provided), []byte(expected)) == 1
}

func (*Adapter) DecodeWebhook(headers http.Header, body []byte, cr map[string]string) (channel.WebhookResult, error) {
	key := cr["encrypt_key"]
	verified := signed(headers, body, key, time.Now())
	var empty channel.WebhookResult
	if !verified && headers.Get("X-Lark-Signature") != "" {
		return empty, channel.ErrWebhookUnauthorized
	}
	plaintext, ok := decrypt(body, key)
	if !ok {
		return empty, channel.ErrWebhookUnauthorized
	}
	var event feishuEvent
	if json.Unmarshal(plaintext, &event) != nil {
		return empty, channel.ErrWebhookUnauthorized
	}
	// Feishu sends URL validation without signature headers. It still proves knowledge of both
	// the encryption key and verification token. No event can use this exception.
	if event.Type == "url_verification" && sameToken(event.Token, cr["verification_token"]) && event.Challenge != "" {
		body, err := json.Marshal(map[string]string{"challenge": event.Challenge})
		return channel.WebhookResult{ContentType: "application/json", Body: body}, err
	}
	if !verified || event.Header.AppID != cr["app_id"] || !sameToken(event.Header.Token, cr["verification_token"]) {
		return empty, channel.ErrWebhookUnauthorized
	}
	result := channel.WebhookResult{ContentType: "application/json", Body: []byte("{}")}
	if event.Header.Type == "im.message.receive_v1" {
		if inbound, ok := parseMessage(event); ok {
			result.Events = []channel.Inbound{inbound}
		}
	}
	return result, nil
}

func parseMessage(event feishuEvent) (channel.Inbound, bool) {
	m := event.Event.Message
	user := event.Event.Sender.ID.Value
	if event.Header.ID == "" || event.Event.Sender.Type != "user" || m.Type != "text" ||
		!idWithPrefix(m.ChatID, "oc") || !idWithPrefix(m.ID, "om") || !idWithPrefix(user, "ou") {
		return channel.Inbound{}, false
	}
	var content struct {
		Text string `json:"text"`
	}
	if json.Unmarshal([]byte(m.Content), &content) != nil {
		return channel.Inbound{}, false
	}
	text := strings.TrimSpace(content.Text)
	if text == "" {
		return channel.Inbound{}, false
	}
	thread := m.Root
	if !idWithPrefix(thread, "om") {
		thread = m.Parent
	}
	if !idWithPrefix(thread, "om") {
		thread = m.ID
	}
	in := channel.Inbound{
		EventID: event.Header.ID, AccountID: event.Header.AppID, ExternalChannelID: m.ChatID,
		ExternalThreadID: thread, ExternalMessageID: m.ID, ExternalUserID: user, Respond: user,
		Command: "chat", Text: text, Value: text,
	}
	if m.ChatType == "p2p" {
		command, code, _ := strings.Cut(text, " ")
		if command != "/link" || strings.TrimSpace(code) == "" {
			return channel.Inbound{}, false
		}
		in.Command, in.Text, in.Value, in.Directed = "link", strings.TrimSpace(code), strings.TrimSpace(code), true
		return in, true
	}
	if m.ChatType != "group" {
		return channel.Inbound{}, false
	}
	command, value, _ := strings.Cut(text, " ")
	switch command {
	case "/reply", "/note", "/status", "/priority", "/assign", "/confirm", "/cancel":
		in.Command = strings.TrimPrefix(command, "/")
		in.Text, in.Value = strings.TrimSpace(value), strings.TrimSpace(value)
	default:
		for _, mention := range m.Mentions {
			if command == mention.Key && idWithPrefix(mention.ID.Value, "ou") {
				in.Mention = "@" + mention.ID.Value
				in.Text = in.Mention + " " + value
				in.Value = in.Text
				break
			}
		}
	}
	return in, true
}

func (a *Adapter) Respond(ctx context.Context, client *http.Client, cr map[string]string, destination, text string) error {
	if text == "" {
		return nil
	}
	if !idWithPrefix(destination, "ou") {
		return channel.ErrWebhookUnauthorized
	}
	body := messageBody(text)
	body["receive_id"] = destination
	_, err := a.message(ctx, client, cr, http.MethodPost, "/im/v1/messages?receive_id_type=open_id", body)
	return err
}
