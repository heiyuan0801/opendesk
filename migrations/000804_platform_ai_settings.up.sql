CREATE TABLE platform_ai_settings (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    use_deployment boolean NOT NULL DEFAULT true,
    base_url text NOT NULL DEFAULT '',
    model text NOT NULL DEFAULT '',
    fast_model text NOT NULL DEFAULT '',
    api_key_enc bytea,
    CHECK (
        (use_deployment AND base_url = '' AND model = '' AND fast_model = '' AND api_key_enc IS NULL) OR
        (NOT use_deployment AND base_url <> '' AND model <> '' AND api_key_enc IS NOT NULL)
    )
);

INSERT INTO platform_ai_settings DEFAULT VALUES;
