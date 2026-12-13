package push

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"

	jwtkey "github.com/golang-jwt/jwt/v5"
	"github.com/google/uuid"
	"golang.org/x/oauth2"
	"golang.org/x/oauth2/jwt"
)

const (
	fcmOrigin = "https://fcm.googleapis.com"
	fcmScope  = "https://www.googleapis.com/auth/firebase.messaging"
	fcmOAuth  = "https://oauth2.googleapis.com/token"
)

// NormalizeFCMToken accepts a registration token as opaque ASCII.
func NormalizeFCMToken(value string) (string, bool) {
	value = strings.TrimSpace(value)
	if len(value) < 20 || len(value) > 2048 {
		return "", false
	}
	for i := range len(value) {
		if value[i] < '!' || value[i] > '~' {
			return "", false
		}
	}
	return value, true
}

// FCM sends data messages so Android can check the receiving session before displaying them.
type FCM struct {
	projectID   string
	HTTP        *http.Client
	TokenSource oauth2.TokenSource
}

func NewFCM(projectID string, credentials []byte) (*FCM, error) {
	var account struct {
		Type       string `json:"type"`
		Email      string `json:"client_email"`
		PrivateKey string `json:"private_key"`
		KeyID      string `json:"private_key_id"`
	}
	if err := json.Unmarshal(credentials, &account); err != nil || account.Type != "service_account" || account.Email == "" {
		return nil, errors.New("push: FCM credentials must be a Firebase service-account key")
	}
	if _, err := jwtkey.ParseRSAPrivateKeyFromPEM([]byte(account.PrivateKey)); err != nil {
		return nil, errors.New("push: FCM service-account private key is invalid")
	}
	client := &http.Client{Timeout: 12 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error {
		return http.ErrUseLastResponse
	}}
	cfg := jwt.Config{Email: account.Email, PrivateKey: []byte(account.PrivateKey), PrivateKeyID: account.KeyID,
		TokenURL: fcmOAuth, Scopes: []string{fcmScope}}
	// The reusable token source has its own timeout and does not retain a job's context.
	ctx := context.WithValue(context.Background(), oauth2.HTTPClient, client)
	return &FCM{projectID: projectID, HTTP: client, TokenSource: cfg.TokenSource(ctx)}, nil
}

func (f *FCM) Send(ctx context.Context, token, server string, device uuid.UUID, p Push) error {
	if err := ctx.Err(); err != nil {
		return err
	}
	data := map[string]string{
		"kind": p.Kind, "server": server, "device_id": device.String(), "badge": strconv.Itoa(p.Badge),
	}
	android := map[string]string{"priority": "HIGH", "ttl": "3600s"}
	if p.Kind == KindBadge {
		android["priority"] = "NORMAL"
		android["collapse_key"] = "heykefu-badge"
	} else {
		data["type"] = p.Type
		for key, id := range map[string]*uuid.UUID{
			"workspace_id": p.WorkspaceID, "notification_id": p.NotificationID, "ticket_id": p.TicketID,
		} {
			if id != nil {
				data[key] = id.String()
			}
		}
	}
	body, err := json.Marshal(map[string]any{"message": map[string]any{"token": token, "data": data, "android": android}})
	if err != nil {
		return errors.New("push: could not encode FCM message")
	}
	bearer, err := f.TokenSource.Token()
	if err != nil {
		return errors.New("push: FCM authorization failed")
	}
	endpoint := fcmOrigin + "/v1/projects/" + url.PathEscape(f.projectID) + "/messages:send"
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint, bytes.NewReader(body))
	if err != nil {
		return errors.New("push: could not create FCM request")
	}
	req.Header.Set("Content-Type", "application/json")
	bearer.SetAuthHeader(req)
	resp, err := f.HTTP.Do(req)
	if err != nil {
		return errors.New("push: FCM request failed")
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusOK {
		_, _ = io.Copy(io.Discard, io.LimitReader(resp.Body, 8192))
		return nil
	}
	// FCM errors may include request values. Only a documented FCM error code is read.
	if resp.StatusCode == http.StatusNotFound {
		var result struct {
			Error struct {
				Details []struct {
					Type string `json:"@type"`
					Code string `json:"errorCode"`
				} `json:"details"`
			} `json:"error"`
		}
		if json.NewDecoder(io.LimitReader(resp.Body, 8192)).Decode(&result) == nil {
			for _, detail := range result.Error.Details {
				if detail.Type == "type.googleapis.com/google.firebase.fcm.v1.FcmError" && detail.Code == "UNREGISTERED" {
					return ErrUnregistered
				}
			}
		}
	}
	return fmt.Errorf("push: FCM returned HTTP %d", resp.StatusCode)
}
