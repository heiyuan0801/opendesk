ALTER TABLE platform_ai_settings
    ADD COLUMN usage_markup double precision CHECK (usage_markup BETWEEN 1 AND 100),
    ADD COLUMN model_prices jsonb NOT NULL DEFAULT '[]'::jsonb
        CHECK (jsonb_typeof(model_prices) = 'array' AND jsonb_array_length(model_prices) <= 100);
