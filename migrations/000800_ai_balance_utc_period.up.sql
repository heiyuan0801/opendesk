ALTER TABLE ai_balances ALTER COLUMN period_start SET DEFAULT date_trunc('month', now(), 'UTC');

-- Older defaults used the database session's local midnight. Adding 24 hours
-- recovers the same calendar month in UTC regardless of the original time zone.
UPDATE ai_balances
SET period_start = date_trunc('month', period_start + interval '24 hours', 'UTC')
WHERE period_start <> date_trunc('month', period_start, 'UTC');
