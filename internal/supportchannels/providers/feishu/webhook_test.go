package feishu

import (
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"net/http"
	"strconv"
	"testing"
	"time"

	"github.com/useopendesk/opendesk/internal/supportchannels/channel"
)

func encryptedEvent(t *testing.T, plaintext, key string) []byte {
	t.Helper()
	secret := sha256.Sum256([]byte(key))
	block, err := aes.NewCipher(secret[:])
	if err != nil {
		t.Fatal(err)
	}
	iv := bytes.Repeat([]byte{3}, aes.BlockSize)
	padding := aes.BlockSize - len(plaintext)%aes.BlockSize
	padded := append([]byte(plaintext), bytes.Repeat([]byte{byte(padding)}, padding)...)
	cipher.NewCBCEncrypter(block, iv).CryptBlocks(padded, padded)
	out, err := json.Marshal(map[string]string{"encrypt": base64.StdEncoding.EncodeToString(append(iv, padded...))})
	if err != nil {
		t.Fatal(err)
	}
	return out
}

func callbackHeaders(body []byte, key string, at time.Time) http.Header {
	ts := strconv.FormatInt(at.Unix(), 10)
	h := http.Header{}
	h.Set("X-Lark-Request-Timestamp", ts)
	h.Set("X-Lark-Request-Nonce", "abc")
	digest := sha256.Sum256(append([]byte(ts+"abc"+key), body...))
	h.Set("X-Lark-Signature", hex.EncodeToString(digest[:]))
	return h
}

func TestEncryptedCallback(t *testing.T) {
	const key = "test-encrypt-key"
	cred := map[string]string{"app_id": "cli_app", "encrypt_key": key, "verification_token": "verify"}
	cb := `{"schema":"2.0","header":{"event_id":"evt_1","event_type":"im.message.receive_v1","app_id":"cli_app","token":"verify"},"event":{"sender":{"sender_type":"user","sender_id":{"open_id":"ou_person"}},"message":{"message_id":"om_item","root_id":"om_root","chat_id":"oc_group","chat_type":"group","message_type":"text","content":"{\"text\":\"/note 请检查账单\"}"}}}`
	body := encryptedEvent(t, cb, key)
	h := callbackHeaders(body, key, time.Now())
	res, err := New().DecodeWebhook(h, body, cred)
	if err != nil || len(res.Events) != 1 {
		t.Fatalf("callback: %+v, %v", res, err)
	}
	in := res.Events[0]
	if in.EventID != "evt_1" || in.ExternalThreadID != "om_root" || in.Command != "note" || in.Text != "请检查账单" {
		t.Fatalf("inbound: %+v", in)
	}
	for _, headers := range []http.Header{nil, callbackHeaders(body, key, time.Now().Add(-time.Hour)), callbackHeaders(body, "wrong", time.Now())} {
		if _, err := New().DecodeWebhook(headers, body, cred); !errors.Is(err, channel.ErrWebhookUnauthorized) {
			t.Fatalf("unsigned or invalid callback: %v", err)
		}
	}
	cred["verification_token"] = "wrong"
	if _, err := New().DecodeWebhook(h, body, cred); !errors.Is(err, channel.ErrWebhookUnauthorized) {
		t.Fatalf("unrecognized verification token: %v", err)
	}
}

func TestURLChallenge(t *testing.T) {
	const key = "test-encrypt-key"
	cred := map[string]string{"encrypt_key": key, "verification_token": "verify"}
	body := encryptedEvent(t, `{"type":"url_verification","token":"verify","challenge":"echo"}`, key)
	res, err := New().DecodeWebhook(nil, body, cred)
	if err != nil || string(res.Body) != `{"challenge":"echo"}` || len(res.Events) != 0 {
		t.Fatalf("challenge: %+v, %v", res, err)
	}
}
