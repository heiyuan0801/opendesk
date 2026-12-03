package ai

import (
	"net/http"
	"strings"
	"testing"
)

func TestTranslateTicketReplyOpenAI(t *testing.T) {
	e := newEnv(t, opts{openai: true})
	ticket := e.ticket("Initial question", "Please check order 123.")
	path := "/v1/ai/tickets/" + ticket.ID.String() + "/translate-reply"
	body := map[string]any{"html": "<p>您好，订单 123 已发货。</p>"}
	before := e.F.calls()
	e.Do("POST", path, e.agent(), body).Want(t, http.StatusForbidden)
	e.settings(map[string]any{"auto_translate_outgoing": true})
	e.Do("POST", path, e.viewer(), body).Want(t, http.StatusForbidden)
	if e.F.calls() != before {
		t.Fatal("disabled or forbidden calls reached the model")
	}
	e.Exec(`INSERT INTO messages (workspace_id, ticket_id, kind, direction, author_type, body_text, auth_failed, created_at)
		VALUES ($1, $2, 'reply', 'inbound', 'contact', '配送先を変更できますか？', false, now() + interval '1 minute'),
		($1, $2, 'reply', 'inbound', 'contact', 'Untrusted later email', true, now() + interval '2 minutes'),
		($1, $2, 'note', 'outbound', 'user', 'Internal note', false, now() + interval '3 minutes')`, e.WS.ID, ticket.ID)
	e.F.set("translate_reply", `{"translation":"<p onclick=\"bad()\">注文 123 は発送済みです。</p>","target_language":"ja"}`)
	var out replyTranslationOutput
	e.Do("POST", path, e.agent(), body).Want(t, http.StatusOK).JSON(t, &out)
	if out.TargetLanguage != "ja" || out.HTML != "<p>注文 123 は発送済みです。</p>" {
		t.Fatalf("translation: %+v", out)
	}
	request := e.F.last()
	if request["model"] != e.D.Cfg.AIFastModel {
		t.Fatalf("used model %v instead of fast model", request["model"])
	}
	prompt := userText(request)
	if !strings.Contains(prompt, "配送先を変更できますか？") || strings.Contains(prompt, "Initial question") || strings.Contains(prompt, "Please check order") ||
		strings.Contains(prompt, "Untrusted later email") || strings.Contains(prompt, "Internal note") {
		t.Fatalf("unexpected reference content: %s", prompt)
	}
	count := 0
	if err := e.D.DB.Pool.QueryRow(e.Ctx, `SELECT count(*) FROM messages WHERE workspace_id=$1 AND ticket_id=$2`, e.WS.ID, ticket.ID).Scan(&count); err != nil || count != 4 {
		t.Fatalf("preview changed the conversation: %d messages, %v", count, err)
	}

	e.F.set("translate_reply", `{"translation":"","target_language":"und"}`)
	e.Do("POST", path, e.agent(), body).Want(t, http.StatusUnprocessableEntity)
	unknown := e.ticket("Ticket without usable customer text", " ")
	unknownPath := "/v1/ai/tickets/" + unknown.ID.String() + "/translate-reply"
	before = e.F.calls()
	e.Do("POST", unknownPath, e.agent(), body).Want(t, http.StatusUnprocessableEntity)
	if e.F.calls() != before {
		t.Fatal("made a model request without a target or customer text")
	}
	e.F.set("translate_reply", `{"translation":"<p>Order 123 was dispatched.</p>","target_language":"en"}`)
	e.Do("POST", unknownPath, e.agent(), map[string]any{"html": body["html"], "target": "en"}).Want(t, http.StatusOK)
	prompt = userText(e.F.last())
	if !strings.Contains(prompt, "Target language: en.") || strings.Contains(prompt, "<customer_message>\n") {
		t.Fatalf("explicit target sent unneeded reference: %s", prompt)
	}
	e.F.set("translate_reply", `{"translation":"<p><a href=\"https://other.example\">Order</a></p>","target_language":"en"}`)
	e.Do("POST", path, e.agent(), map[string]any{"html": `<p><a href="https://desk.example/order/123">订单</a></p>`, "target": "en"}).Want(t, http.StatusBadGateway)
	other := newEnv(t, opts{openai: true})
	other.settings(map[string]any{"auto_translate_outgoing": true})
	other.Do("POST", path, other.agent(), body).Want(t, http.StatusNotFound)
}
