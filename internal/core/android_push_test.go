package core

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/google/uuid"
	"github.com/riverqueue/river"
	"golang.org/x/oauth2"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/jobs"
	"github.com/useopendesk/opendesk/internal/push"
)

type firebaseTransport func(*http.Request) (*http.Response, error)

func (f firebaseTransport) RoundTrip(r *http.Request) (*http.Response, error) { return f(r) }

func TestAndroidPush(t *testing.T) {
	e := newEnv(t)
	var messages []struct {
		Token   string            `json:"token"`
		Data    map[string]string `json:"data"`
		Android map[string]string `json:"android"`
	}
	expired := false
	e.d.FCM = &push.FCM{TokenSource: oauth2.StaticTokenSource(&oauth2.Token{AccessToken: "test-fcm-oauth"}),
		HTTP: &http.Client{Transport: firebaseTransport(func(r *http.Request) (*http.Response, error) {
			if r.URL.Host != "fcm.googleapis.com" || r.Method != "POST" ||
				r.Header.Get("Authorization") != "Bearer test-fcm-oauth" {
				t.Fatalf("unexpected FCM request to %s", r.URL.Host)
			}
			var request struct {
				Message json.RawMessage `json:"message"`
			}
			if err := json.NewDecoder(r.Body).Decode(&request); err != nil {
				t.Fatal(err)
			}
			if strings.Contains(string(request.Message), "Refund for order") || strings.Contains(string(request.Message), "user_id") ||
				strings.Contains(string(request.Message), `"notification":`) {
				t.Fatal("FCM alert must only carry routing metadata")
			}
			var payload struct {
				Token   string            `json:"token"`
				Data    map[string]string `json:"data"`
				Android map[string]string `json:"android"`
			}
			if err := json.Unmarshal(request.Message, &payload); err != nil {
				t.Fatal(err)
			}
			messages = append(messages, payload)
			if expired {
				const body = `{"error":{"details":[{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError","errorCode":"UNREGISTERED"}]}}`
				return &http.Response{StatusCode: 404, Body: io.NopCloser(strings.NewReader(body))}, nil
			}
			return &http.Response{StatusCode: 200, Body: io.NopCloser(strings.NewReader("{}"))}, nil
		})},
	}
	e.d.Cfg.AndroidPush = &config.AndroidPushConfig{ProjectID: "push-fixture", ServiceAccount: []byte("private-fcm-test-value"),
		Apps: []config.AndroidPushApp{{PackageName: "com.heykefu.app", ProjectID: "push-fixture",
			AppID: "1:123:android:demo", SenderID: "123", APIKey: "public-fixture-key"}}}
	auth := e.client().do("GET", "/v1/auth/config", nil)
	if auth.Status != 200 || !strings.Contains(string(auth.Raw), "public-fixture-key") ||
		strings.Contains(string(auth.Raw), "private-fcm-test-value") {
		t.Fatalf("wrong public Android push options, status %d", auth.Status)
	}
	signIn := func(label string) (*client, string) {
		t.Helper()
		c := e.client()
		r := c.do("POST", "/v1/auth/register", map[string]any{"email": uniqueEmail(t, label),
			"password": goodPassword, "name": "Android Test"}, "OD-Client", "android/1.0")
		c.token = r.str("access_token")
		if r.Status != 200 || c.token == "" {
			t.Fatalf("Android sign in: %d", r.Status)
		}
		return c, r.str("refresh_token")
	}
	phone, refresh := signIn("fcm")
	firebaseToken := "firebase-test:" + hexToken(t)
	body := map[string]any{"platform": "android", "token": firebaseToken,
		"environment": "production", "name": "Pixel Test", "app_version": "1.0"}
	web, _ := e.signup("fcm-web")
	if r := web.do("POST", "/v1/me/devices", body); r.Status != 403 {
		t.Fatalf("web session tried to register Android: %d", r.Status)
	}
	reg := phone.do("POST", "/v1/me/devices", body)
	id := reg.str("id")
	if reg.Status != 200 || reg.str("platform") != "android" || reg.Body["current"] != true ||
		strings.Contains(string(reg.Raw), firebaseToken) {
		t.Fatalf("Android device registration: %d", reg.Status)
	}
	if repeat := phone.do("POST", "/v1/me/devices", body); repeat.Status != 200 || repeat.str("id") != id {
		t.Fatalf("registration must preserve its same-session binding: %d", repeat.Status)
	}

	wid := phone.newWorkspace("Android Push")
	uid := phone.do("GET", "/v1/me", nil).str("user", "id")
	nid, tid := e.notify(t, wid, uid, "customer_replied")
	args := jobs.PushNotificationArgs{WorkspaceID: uuid.MustParse(wid), UserID: uuid.MustParse(uid), NotificationID: nid}
	if err := runPush(t, e, args); err != nil {
		t.Fatal(err)
	}
	if len(messages) != 1 || messages[0].Token != firebaseToken || messages[0].Android["priority"] != "HIGH" {
		t.Fatal("Android FCM alert was not sent to the registered device")
	}
	data := messages[0].Data
	if data["device_id"] != id || data["workspace_id"] != wid || data["ticket_id"] != tid.String() ||
		data["notification_id"] != nid.String() || data["kind"] != push.KindAlert {
		t.Fatalf("wrong Android routing metadata: %v", data)
	}
	if r := phone.do("PATCH", "/v1/me/devices/"+id, map[string]any{"muted_types": []string{"customer_replied"}}); r.Status != 200 {
		t.Fatalf("mute Android device: %d", r.Status)
	}
	if err := runPush(t, e, args); err != nil || len(messages) != 1 {
		t.Fatalf("muted Android device got another alert: %v", err)
	}
	body["token"] = "firebase-test:" + hexToken(t)
	rotated := phone.do("POST", "/v1/me/devices", body)
	if rotated.Status != 200 || rotated.str("id") == id || len(rotated.Body["muted_types"].([]any)) != 1 ||
		e.deviceCount("id = $1", id) != 0 {
		t.Fatalf("rotation did not preserve the Android device settings: %d", rotated.Status)
	}
	if r := phone.do("POST", "/v1/notifications/read", map[string]any{"all": true}); r.Status != 204 {
		t.Fatalf("mark read: %d", r.Status)
	}
	badge := &pushBadgeWorker{s: e.s}
	job := &river.Job[jobs.PushBadgeArgs]{Args: jobs.PushBadgeArgs{UserID: uuid.MustParse(uid)}}
	if err := badge.Work(context.Background(), job); err != nil || len(messages) != 2 ||
		messages[1].Data["kind"] != push.KindBadge || messages[1].Data["badge"] != "0" ||
		messages[1].Android["priority"] != "NORMAL" {
		t.Fatalf("missing Android badge reset: %v", err)
	}
	expired = true
	if err := badge.Work(context.Background(), job); err != nil || e.deviceCount("id = $1", rotated.str("id")) != 0 {
		t.Fatalf("expired FCM registration was not removed: %v", err)
	}
	expired = false
	restored := phone.do("POST", "/v1/me/devices", body)
	other, otherRefresh := signIn("fcm-other")
	moved := other.do("POST", "/v1/me/devices", body)
	if restored.Status != 200 || moved.Status != 200 || moved.str("id") == restored.str("id") ||
		e.deviceCount("id = $1", restored.str("id")) != 0 {
		t.Fatalf("switching accounts must replace the Android binding: %d", moved.Status)
	}
	if r := phone.do("POST", "/v1/auth/logout", map[string]any{"refresh_token": refresh}, "OD-Client", "android/1.0"); r.Status != 204 ||
		e.deviceCount("id = $1", moved.str("id")) != 1 {
		t.Fatalf("previous session logout affected the new binding: %d", r.Status)
	}
	if r := other.do("POST", "/v1/auth/logout", map[string]any{"refresh_token": otherRefresh}, "OD-Client", "android/1.0"); r.Status != 204 ||
		e.deviceCount("id = $1", moved.str("id")) != 0 {
		t.Fatalf("logout kept Android pushes enabled: %d", r.Status)
	}
}
