CREATE TABLE platform_translation_settings (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    enabled boolean NOT NULL DEFAULT false,
    default_provider text NOT NULL DEFAULT 'workspace_ai' CHECK (default_provider IN ('workspace_ai', 'bilibili')),
    base_url text NOT NULL DEFAULT 'https://index-translate.bilibili.com/v1',
    model text NOT NULL DEFAULT 'Index-Translate-35B-A3B',
    api_key_enc bytea,
    CHECK (enabled OR default_provider = 'workspace_ai')
);

INSERT INTO platform_translation_settings DEFAULT VALUES;
