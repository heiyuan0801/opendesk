ALTER TABLE ai_balances ALTER COLUMN period_start SET DEFAULT date_trunc('month', now());
