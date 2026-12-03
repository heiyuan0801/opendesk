CREATE TABLE platform_billing_settings (
    id smallint PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    revision bigint NOT NULL CHECK (revision > 0),
    ciphertext bytea NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE platform_stripe_price_roles (
    price_id text PRIMARY KEY,
    role text NOT NULL CHECK (role IN ('pro_month', 'pro_year', 'premium_month', 'premium_year', 'top_up'))
);

ALTER TABLE billing_checkout_reservations ADD COLUMN stripe_price_id text;
