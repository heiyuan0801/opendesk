package ai

import (
	"context"
	"errors"
	"math"
	"net/http"
	"strings"
	"time"

	"github.com/useopendesk/opendesk/internal/config"
	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/httpx"
)

// PlatformAIView reports the saved settings and the configuration loaded by this API.
type PlatformAIView struct {
	Revision          int64             `json:"revision"`
	ActiveRevision    int64             `json:"active_revision"`
	ActiveProvider    string            `json:"active_provider"`
	ActiveModel       string            `json:"active_model"`
	ActiveFastModel   string            `json:"active_fast_model"`
	ActiveUsageMarkup float64           `json:"active_usage_markup"`
	UseDeployment     bool              `json:"use_deployment"`
	BaseURL           string            `json:"base_url"`
	Model             string            `json:"model"`
	FastModel         string            `json:"fast_model"`
	HasAPIKey         bool              `json:"has_api_key"`
	Pricing           PlatformAIPricing `json:"pricing"`
}

type PlatformAIConnection struct {
	Revision int64  `json:"revision" minimum:"0"`
	BaseURL  string `json:"base_url,omitempty" maxLength:"2000"`
	APIKey   string `json:"api_key,omitempty" maxLength:"500" writeOnly:"true"`
}

type PlatformAIProbe struct {
	PlatformAIConnection
	Model     string `json:"model,omitempty" maxLength:"200"`
	FastModel string `json:"fast_model,omitempty" maxLength:"200"`
}

type PlatformAIUpdate struct {
	PlatformAIProbe
	UseDeployment bool               `json:"use_deployment"`
	Pricing       *PlatformAIPricing `json:"pricing,omitempty"`
}

type PlatformAIPricing struct {
	UsageMarkup *float64              `json:"usage_markup,omitempty" minimum:"1" maximum:"100"`
	ModelPrices []config.AIModelPrice `json:"model_prices" maxItems:"100"`
}

func normalizePlatformAIPricing(in PlatformAIPricing) (PlatformAIPricing, error) {
	if in.UsageMarkup != nil && !validPriceSetting(*in.UsageMarkup, 1, 100) {
		return PlatformAIPricing{}, httpx.Validation("Enter an AI usage multiplier from 1 to 100 (up to six decimal places).")
	}
	if len(in.ModelPrices) > 100 {
		return PlatformAIPricing{}, httpx.Validation("Enter up to 100 model prices.")
	}
	out := PlatformAIPricing{UsageMarkup: in.UsageMarkup, ModelPrices: make([]config.AIModelPrice, 0, len(in.ModelPrices))}
	seen := make(map[string]bool, len(in.ModelPrices))
	for _, price := range in.ModelPrices {
		price.Model = strings.TrimSpace(price.Model)
		if !validModelID(price.Model) {
			return PlatformAIPricing{}, httpx.Validation("Enter a valid model ID for each price.")
		}
		if seen[price.Model] {
			return PlatformAIPricing{}, httpx.Validation("Enter only one price per model ID.")
		}
		if !validPriceSetting(price.InputUSDPerMTok, 0, 1_000_000) || !validPriceSetting(price.OutputUSDPerMTok, 0, 1_000_000) {
			return PlatformAIPricing{}, httpx.Validation("Enter prices from 0 to 1000000 USD per million tokens (up to six decimal places).")
		}
		seen[price.Model] = true
		out.ModelPrices = append(out.ModelPrices, price)
	}
	return out, nil
}

func validPriceSetting(value, minimum, maximum float64) bool {
	return value >= minimum && value <= maximum && math.Round(value*1e6)/1e6 == value
}

// PlatformAIChange holds a tested, sealed configuration for the save transaction.
type PlatformAIChange struct {
	settings PlatformAIView
	keyEnc   []byte
}

func readPlatformAI(ctx context.Context, q db.Querier) (PlatformAIChange, error) {
	var row PlatformAIChange
	view := &row.settings
	err := q.QueryRow(ctx, `SELECT revision, use_deployment, base_url, model, fast_model, api_key_enc, usage_markup, model_prices
		FROM platform_ai_settings WHERE singleton`).Scan(&view.Revision, &view.UseDeployment, &view.BaseURL, &view.Model, &view.FastModel, &row.keyEnc,
		&view.Pricing.UsageMarkup, &view.Pricing.ModelPrices)
	view.HasAPIKey = len(row.keyEnc) > 0
	return row, err
}

// ApplyPlatformAISettings runs before the API and workers construct their AI services.
func ApplyPlatformAISettings(ctx context.Context, cfg *config.Config, q db.Querier, box *crypto.Box) error {
	row, err := readPlatformAI(ctx, q)
	if err != nil {
		return err
	}
	view := row.settings
	cfg.PlatformAIRevision = view.Revision
	pricing, err := normalizePlatformAIPricing(view.Pricing)
	if err != nil {
		return errors.New("invalid saved platform AI pricing")
	}
	if pricing.UsageMarkup != nil {
		cfg.AIUsageMarkup = *pricing.UsageMarkup
	}
	cfg.AIModelPrices = make(map[string]config.AIModelPrice, len(pricing.ModelPrices))
	for _, price := range pricing.ModelPrices {
		cfg.AIModelPrices[price.Model] = price
	}
	if view.UseDeployment {
		return nil
	}
	key, err := box.Open(row.keyEnc)
	if err != nil {
		return errors.New("cannot decrypt the platform AI key")
	}
	cfg.PlatformOpenAI = &config.PlatformOpenAI{BaseURL: view.BaseURL, APIKey: string(key)}
	cfg.AIProvider = KeyOpenAI
	cfg.AIModel, cfg.AIFastModel = view.Model, firstNonEmpty(view.FastModel, view.Model)
	cfg.AIModels = nil
	if cfg.DecisionsProvider == "none" && !cfg.DecisionsDisabled {
		cfg.DecisionsProvider = "llm"
	}
	return nil
}

func (s *Service) platformAIView(view PlatformAIView) PlatformAIView {
	view.ActiveRevision = s.d.Cfg.PlatformAIRevision
	view.ActiveProvider = "none"
	view.ActiveUsageMarkup = s.d.Cfg.AIUsageMarkup
	if s.Enabled() {
		view.ActiveProvider, view.ActiveModel = s.provider.Name(), s.models.Default
		view.ActiveFastModel = s.models.Fast
	}
	return view
}

func (s *Service) PlatformAISettings(ctx context.Context) (PlatformAIView, error) {
	row, err := readPlatformAI(ctx, s.d.DB.Pool)
	return s.platformAIView(row.settings), err
}

func platformAISettingsConflict() error {
	return httpx.E(http.StatusConflict, "platform_ai_settings_changed", "Another administrator changed the AI settings. Refresh before editing.")
}

func (s *Service) platformAIConnection(ctx context.Context, in PlatformAIConnection) (PlatformAIConnection, error) {
	row, err := readPlatformAI(ctx, s.d.DB.Pool)
	if err != nil {
		return in, err
	}
	if in.Revision != row.settings.Revision {
		return in, platformAISettingsConflict()
	}
	base := strings.TrimRight(strings.TrimSpace(in.BaseURL), "/")
	if strings.ContainsAny(base, "?#") || strings.HasSuffix(base, "/chat/completions") || strings.HasSuffix(base, "/models") {
		return in, httpx.Validation("Enter an API base URL such as https://api.openai.com/v1.")
	}
	in.BaseURL, err = s.checkProviderBaseURL(ctx, base)
	if err != nil {
		return in, err
	}
	if strings.TrimSpace(in.APIKey) != "" {
		in.APIKey, err = normalizeProviderAPIKey(in.APIKey)
		return in, err
	}
	if in.BaseURL != row.settings.BaseURL || !row.settings.HasAPIKey {
		return in, httpx.Validation("Enter an API key for this endpoint.")
	}
	key, err := s.d.Box.Open(row.keyEnc)
	if err != nil {
		return in, errors.New("cannot decrypt the platform AI key")
	}
	in.APIKey = string(key)
	return in, nil
}

// PlatformAIModels loads model IDs without running a paid completion.
func (s *Service) PlatformAIModels(ctx context.Context, in PlatformAIConnection) (*ProviderTest, error) {
	conn, err := s.platformAIConnection(ctx, in)
	if err != nil {
		return nil, err
	}
	info, err := s.listModels(ctx, KeyOpenAI, conn.BaseURL, conn.APIKey)
	if errors.Is(err, errNoModelList) || errors.Is(err, errInvalidModelList) {
		return testFailure("model_list_unavailable", "This provider does not publish a model list. Enter the model ID manually."), nil
	}
	if err != nil {
		return providerFailure(KeyOpenAI, err), nil
	}
	return &ProviderTest{OK: true, Models: sortedModelIDs(info)}, nil
}

func (s *Service) platformAIProbe(ctx context.Context, in PlatformAIProbe) (PlatformAIProbe, error) {
	in.Model, in.FastModel = strings.TrimSpace(in.Model), strings.TrimSpace(in.FastModel)
	if !validModelID(in.Model) || in.FastModel != "" && !validModelID(in.FastModel) {
		return in, httpx.Validation("Enter a default model and, optionally, a fast model. Model IDs cannot contain spaces.")
	}
	connection, err := s.platformAIConnection(ctx, in.PlatformAIConnection)
	in.PlatformAIConnection = connection
	return in, err
}

// testPlatformAI checks the actual chat endpoint with synthetic content. Some providers
// list a model that the credential cannot run or expose models without chat support.
func (s *Service) testPlatformAI(ctx context.Context, in PlatformAIProbe) *ProviderTest {
	ctx, cancel := context.WithTimeout(ctx, 30*time.Second)
	defer cancel()
	p := s.buildOwn(KeyOpenAI, in.BaseURL, in.APIKey)
	models := []string{in.Model}
	if in.FastModel != "" && in.FastModel != in.Model {
		models = append(models, in.FastModel)
	}
	for _, model := range models {
		res, err := p.Complete(ctx, Request{Model: model, MaxTokens: 32, Messages: []Message{UserText("Reply with OK.")}})
		if err != nil {
			return providerFailure(KeyOpenAI, err)
		}
		if strings.TrimSpace(res.Text) == "" {
			return testFailure("model_unavailable", "The configured model did not return a text reply.")
		}
	}
	return &ProviderTest{OK: true, Models: models}
}

func (s *Service) TestPlatformAI(ctx context.Context, in PlatformAIProbe) (*ProviderTest, error) {
	probe, err := s.platformAIProbe(ctx, in)
	if err != nil {
		return nil, err
	}
	return s.testPlatformAI(ctx, probe), nil
}

// PreparePlatformAI validates credentials before the transaction opens.
func (s *Service) PreparePlatformAI(ctx context.Context, in PlatformAIUpdate) (PlatformAIChange, error) {
	change, err := readPlatformAI(ctx, s.d.DB.Pool)
	if err != nil {
		return change, err
	}
	if in.Revision != change.settings.Revision {
		return change, platformAISettingsConflict()
	}
	if in.Pricing != nil {
		change.settings.Pricing, err = normalizePlatformAIPricing(*in.Pricing)
		if err != nil {
			return change, err
		}
	}
	view := &change.settings
	if in.UseDeployment {
		view.UseDeployment, view.HasAPIKey = true, false
		view.BaseURL, view.Model, view.FastModel, change.keyEnc = "", "", "", nil
		return change, nil
	}
	// A pricing-only save keeps the verified connection and its sealed key.
	if !view.UseDeployment && strings.TrimSpace(in.APIKey) == "" && strings.TrimRight(strings.TrimSpace(in.BaseURL), "/") == view.BaseURL &&
		strings.TrimSpace(in.Model) == view.Model && strings.TrimSpace(in.FastModel) == view.FastModel {
		return change, nil
	}
	probe, err := s.platformAIProbe(ctx, in.PlatformAIProbe)
	if err != nil {
		return change, err
	}
	if result := s.testPlatformAI(ctx, probe); !result.OK {
		return change, httpx.E(http.StatusUnprocessableEntity, "platform_ai_test_failed", result.Message)
	}
	view.UseDeployment = false
	view.BaseURL, view.Model, view.FastModel = probe.BaseURL, probe.Model, probe.FastModel
	change.keyEnc, err = s.d.Box.Seal([]byte(probe.APIKey))
	view.HasAPIKey = len(change.keyEnc) > 0
	return change, err
}

// SavePlatformAI checks the revision again so a concurrent save cannot switch the
// endpoint or key after this request's connection test.
func (s *Service) SavePlatformAI(ctx context.Context, q db.Querier, change PlatformAIChange) (PlatformAIView, error) {
	view := change.settings
	err := q.QueryRow(ctx, `UPDATE platform_ai_settings SET revision = revision + 1, use_deployment = $2,
		base_url = $3, model = $4, fast_model = $5, api_key_enc = $6, usage_markup = $7, model_prices = $8
		WHERE singleton AND revision = $1 RETURNING revision`,
		view.Revision, view.UseDeployment, view.BaseURL, view.Model, view.FastModel, change.keyEnc, view.Pricing.UsageMarkup, view.Pricing.ModelPrices).Scan(&view.Revision)
	if db.IsNotFound(err) {
		return PlatformAIView{}, platformAISettingsConflict()
	}
	return s.platformAIView(view), err
}
