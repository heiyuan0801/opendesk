package config

import (
	"encoding/base64"
	"encoding/json"
	"errors"
	"regexp"
	"strings"
)

// AndroidPushApp is the public Firebase configuration for one Android package.
type AndroidPushApp struct {
	PackageName string `json:"package_name"`
	AppID       string `json:"app_id"`
	APIKey      string `json:"api_key"`
	ProjectID   string `json:"project_id"`
	SenderID    string `json:"sender_id"`
}

type AndroidPushConfig struct {
	ProjectID      string
	Apps           []AndroidPushApp
	ServiceAccount []byte
}

var (
	firebaseProjectID = regexp.MustCompile(`^[a-z][a-z0-9-]{4,28}[a-z0-9]$`)
	firebaseSenderID  = regexp.MustCompile(`^[0-9]+$`)
	androidPackage    = regexp.MustCompile(`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$`)
)

func loadAndroidPush(client, service string) (*AndroidPushConfig, error) {
	client, service = strings.TrimSpace(client), strings.TrimSpace(service)
	if client == "" && service == "" {
		return nil, nil
	}
	if client == "" || service == "" {
		return nil, errors.New("FCM_ANDROID_CONFIG_JSON and FCM_SERVICE_ACCOUNT_JSON are required together")
	}
	var firebase struct {
		Project struct {
			ID     string `json:"project_id"`
			Number string `json:"project_number"`
		} `json:"project_info"`
		Clients []struct {
			Info struct {
				AppID   string `json:"mobilesdk_app_id"`
				Android struct {
					Package string `json:"package_name"`
				} `json:"android_client_info"`
			} `json:"client_info"`
			Keys []struct {
				Current string `json:"current_key"`
			} `json:"api_key"`
		} `json:"client"`
	}
	if json.Unmarshal(firebaseJSON(client), &firebase) != nil || !firebaseProjectID.MatchString(firebase.Project.ID) ||
		!firebaseSenderID.MatchString(firebase.Project.Number) || len(firebase.Clients) == 0 {
		return nil, errors.New("FCM_ANDROID_CONFIG_JSON must contain the Firebase google-services.json for Android")
	}
	cfg := &AndroidPushConfig{ProjectID: firebase.Project.ID, ServiceAccount: firebaseJSON(service)}
	var account struct {
		Type       string `json:"type"`
		ProjectID  string `json:"project_id"`
		Email      string `json:"client_email"`
		PrivateKey string `json:"private_key"`
	}
	if json.Unmarshal(cfg.ServiceAccount, &account) != nil || account.Type != "service_account" ||
		account.ProjectID != cfg.ProjectID || account.Email == "" || account.PrivateKey == "" {
		return nil, errors.New("FCM_SERVICE_ACCOUNT_JSON must contain a service-account key for the Firebase project")
	}
	seen := make(map[string]bool, len(firebase.Clients))
	for _, entry := range firebase.Clients {
		pkg := entry.Info.Android.Package
		prefix := "1:" + firebase.Project.Number + ":android:"
		if !androidPackage.MatchString(pkg) || seen[pkg] || !strings.HasPrefix(entry.Info.AppID, prefix) ||
			len(entry.Info.AppID) == len(prefix) || len(entry.Keys) == 0 || strings.TrimSpace(entry.Keys[0].Current) == "" {
			return nil, errors.New("FCM_ANDROID_CONFIG_JSON contains an invalid or duplicate Android client")
		}
		seen[pkg] = true
		cfg.Apps = append(cfg.Apps, AndroidPushApp{PackageName: pkg, AppID: entry.Info.AppID,
			APIKey: entry.Keys[0].Current, ProjectID: cfg.ProjectID, SenderID: firebase.Project.Number})
	}
	return cfg, nil
}

// firebaseJSON accepts the downloaded JSON or base64 for single-line Docker settings.
func firebaseJSON(value string) []byte {
	if strings.HasPrefix(value, "{") {
		return []byte(value)
	}
	out, err := base64.StdEncoding.DecodeString(value)
	if err != nil {
		return nil
	}
	return out
}
