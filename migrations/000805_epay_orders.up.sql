ALTER TABLE domestic_billing_orders DROP CONSTRAINT domestic_billing_orders_provider_check;
ALTER TABLE domestic_billing_orders ADD CONSTRAINT domestic_billing_orders_provider_check
    CHECK (provider IN ('wechat_pay', 'alipay', 'epay'));
ALTER TABLE domestic_billing_orders ADD COLUMN checkout_mode text NOT NULL DEFAULT ''
    CHECK (checkout_mode IN ('', 'redirect', 'qr'));
