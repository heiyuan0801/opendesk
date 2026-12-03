CREATE TABLE growth_campaigns (
    id uuid PRIMARY KEY,
    name text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 80),
    reward_bps integer NOT NULL CHECK (reward_bps BETWEEN 0 AND 10000),
    stripe_promotion_code text NOT NULL DEFAULT '',
    enabled boolean NOT NULL DEFAULT false,
    starts_at timestamptz NOT NULL DEFAULT now(),
    ends_at timestamptz CHECK (ends_at IS NULL OR ends_at > starts_at),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE growth_referral_links (
    id uuid PRIMARY KEY,
    campaign_id uuid NOT NULL REFERENCES growth_campaigns ON DELETE CASCADE,
    referrer_workspace_id uuid REFERENCES workspaces ON DELETE CASCADE,
    UNIQUE NULLS NOT DISTINCT (campaign_id, referrer_workspace_id)
);

CREATE TABLE growth_signup_referrals (
    user_id uuid PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    link_id uuid NOT NULL REFERENCES growth_referral_links ON DELETE CASCADE,
    reward_bps integer NOT NULL CHECK (reward_bps BETWEEN 0 AND 10000),
    stripe_promotion_code text NOT NULL
);

CREATE TABLE growth_attributions (
    buyer_workspace_id uuid PRIMARY KEY REFERENCES workspaces ON DELETE CASCADE,
    link_id uuid NOT NULL REFERENCES growth_referral_links ON DELETE CASCADE,
    reward_bps integer NOT NULL CHECK (reward_bps BETWEEN 0 AND 10000),
    stripe_promotion_code text NOT NULL
);
CREATE INDEX growth_attributions_link_idx ON growth_attributions (link_id);

CREATE TABLE growth_rewards (
    buyer_workspace_id uuid NOT NULL UNIQUE,
    campaign_id uuid NOT NULL REFERENCES growth_campaigns,
    referrer_workspace_id uuid REFERENCES workspaces ON DELETE SET NULL,
    provider text NOT NULL,
    payment_id text NOT NULL,
    payment_minor bigint NOT NULL CHECK (payment_minor > 0),
    reward_minor bigint NOT NULL CHECK (reward_minor >= 0 AND reward_minor <= payment_minor),
    currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    created_at timestamptz NOT NULL DEFAULT now(),
    reversed_at timestamptz,
    PRIMARY KEY (provider, payment_id)
);
CREATE INDEX growth_rewards_referrer_idx ON growth_rewards (referrer_workspace_id);
CREATE INDEX growth_rewards_campaign_idx ON growth_rewards (campaign_id);

CREATE TABLE growth_payment_reversals (
    provider text NOT NULL,
    payment_id text NOT NULL,
    reversed_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider, payment_id)
);
