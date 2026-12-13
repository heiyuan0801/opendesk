package config

// PlatformOpenAI is the instance panel's chat connection. Embeddings keep their
// deployment connection and credentials.
type PlatformOpenAI struct {
	BaseURL string
	APIKey  string
}

// AIModelPrice sets the base price of one platform model in USD per million tokens.
type AIModelPrice struct {
	Model            string  `json:"model" minLength:"1" maxLength:"200"`
	InputUSDPerMTok  float64 `json:"input_usd_per_mtok" minimum:"0" maximum:"1000000"`
	OutputUSDPerMTok float64 `json:"output_usd_per_mtok" minimum:"0" maximum:"1000000"`
}
