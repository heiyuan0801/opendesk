ALTER TABLE billing_checkout_reservations DROP COLUMN checkout_key, DROP COLUMN trial_days;

ALTER TABLE subscriptions DROP COLUMN stripe_trial_used_at;
