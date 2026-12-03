ALTER TABLE billing_checkout_reservations ADD COLUMN session_id text;
ALTER TABLE domestic_billing_orders ADD COLUMN closed_at timestamptz;
