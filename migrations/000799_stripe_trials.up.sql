ALTER TABLE subscriptions ADD COLUMN stripe_trial_used_at timestamptz;

ALTER TABLE billing_checkout_reservations
    ADD COLUMN trial_days integer NOT NULL DEFAULT 0 CHECK (trial_days BETWEEN 0 AND 730),
    ADD COLUMN checkout_key uuid;
