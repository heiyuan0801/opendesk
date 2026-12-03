package feishu

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/useopendesk/opendesk/internal/supportchannels/channel"
)

func TestBotDiscoversChatsAndMirrorsTicketIntoThread(t *testing.T) {
	var requests atomic.Int32
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		if r.URL.Path == "/auth/v3/tenant_access_token/internal" {
			requests.Add(1)
			fmt.Fprint(w, `{"code":0,"tenant_access_token":"local-token","expire":7200}`)
			return
		}
		if r.Header.Get("Authorization") != "Bearer local-token" {
			t.Error("missing Feishu tenant token")
		}
		switch r.Method + " " + r.URL.Path {
		case "GET /bot/v3/info":
			fmt.Fprint(w, `{"code":0,"bot":{"app_name":"Desk","open_id":"ou_bot"}}`)
		case "GET /im/v1/chats":
			fmt.Fprint(w, `{"code":0,"data":{"items":[{"chat_id":"oc_test","name":"Support"}],"has_more":false}}`)
		case "POST /im/v1/messages", "POST /im/v1/messages/om_root/reply", "PUT /im/v1/messages/om_root":
			var body struct {
				To            string `json:"receive_id"`
				Content       string `json:"content"`
				ReplyInThread bool   `json:"reply_in_thread"`
			}
			if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
				t.Errorf("Feishu payload: %v", err)
			}
			var content struct {
				Text string `json:"text"`
			}
			if err := json.Unmarshal([]byte(body.Content), &content); err != nil || strings.Contains(content.Text, "<at") {
				t.Errorf("inappropriate Feishu message content: %q", body.Content)
			}
			if r.URL.Path == "/im/v1/messages" && (body.To != "oc_test" || r.URL.Query().Get("receive_id_type") != "chat_id") {
				t.Errorf("wrong destination: %s %s", body.To, r.URL.RawQuery)
			}
			if strings.HasSuffix(r.URL.Path, "/reply") && !body.ReplyInThread {
				t.Error("expected a thread reply")
			}
			fmt.Fprint(w, `{"code":0,"data":{"message_id":"om_root"}}`)
		default:
			t.Errorf("unexpected Feishu request: %s %s", r.Method, r.URL.Path)
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()
	a := New()
	a.baseURL = srv.URL
	ctx := context.Background()
	cr := map[string]string{"app_id": "cli_test", "app_secret": "secret", "encrypt_key": "test-key", "verification_token": "verify"}
	account, err := a.Validate(ctx, srv.Client(), cr)
	if err != nil || account.ID != "cli_test" || account.Handle != "@ou_bot" {
		t.Fatalf("account: %+v, %v", account, err)
	}
	chats, err := a.Discover(ctx, srv.Client(), cr)
	if err != nil || len(chats) != 1 || chats[0].ID != "oc_test" {
		t.Fatalf("chats: %+v, %v", chats, err)
	}
	ticket := channel.Ticket{ID: "ticket", Number: 4, Subject: "<at id=all> incident", URL: "https://desk.example/tickets/4"}
	thread, err := a.CreateThread(ctx, srv.Client(), cr, chats[0].ID, ticket)
	if err != nil || thread.ID != "om_root" || thread.ChannelID != chats[0].ID {
		t.Fatalf("thread: %+v, %v", thread, err)
	}
	if err := a.Post(ctx, srv.Client(), cr, thread.ID, "New reply"); err != nil {
		t.Fatal(err)
	}
	if err := a.Update(ctx, srv.Client(), cr, thread.RootID, ticket); err != nil {
		t.Fatal(err)
	}
	if requests.Load() != 1 {
		t.Errorf("retrieved %d tenant tokens instead of one", requests.Load())
	}
}
