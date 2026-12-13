CREATE TABLE growth_plan_redemption_codes (
    id uuid PRIMARY KEY,
    code text NOT NULL UNIQUE CHECK (code ~ '^HK-[A-Z2-9]{16}$'),
    name text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 80),
    plan text NOT NULL CHECK (plan IN ('pro', 'premium')),
    duration_days integer NOT NULL CHECK (duration_days BETWEEN 1 AND 3650),
    max_claims integer NOT NULL CHECK (max_claims BETWEEN 1 AND 100000),
    claims integer NOT NULL DEFAULT 0 CHECK (claims BETWEEN 0 AND max_claims),
    enabled boolean NOT NULL DEFAULT true,
    expires_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX growth_plan_redemption_codes_created_idx ON growth_plan_redemption_codes (created_at DESC, id DESC);

CREATE TABLE growth_signup_plan_claims (
    user_id uuid PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    code_id uuid NOT NULL REFERENCES growth_plan_redemption_codes,
    plan text NOT NULL CHECK (plan IN ('pro', 'premium')),
    duration_days integer NOT NULL CHECK (duration_days BETWEEN 1 AND 3650)
);
