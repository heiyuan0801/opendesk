ALTER TABLE domestic_billing_orders
    ALTER COLUMN plan DROP NOT NULL,
    ALTER COLUMN term_months DROP NOT NULL,
    ADD COLUMN kind text NOT NULL DEFAULT 'prepaid',
    ADD COLUMN ai_micro_usd bigint NOT NULL DEFAULT 0,
    ADD COLUMN pay_type text NOT NULL DEFAULT '',
    ADD CONSTRAINT domestic_billing_orders_product_check CHECK (
        (kind = 'prepaid' AND plan IS NOT NULL AND term_months IS NOT NULL
            AND ai_micro_usd = 0 AND pay_type = '')
        OR (kind = 'top_up' AND provider = 'epay' AND plan IS NULL AND term_months IS NULL
            AND ai_micro_usd BETWEEN 5000000 AND 5000000000 AND ai_micro_usd % 10000 = 0
            AND pay_type IN ('alipay', 'wxpay'))
    );

CREATE INDEX domestic_billing_orders_workspace_kind_idx
    ON domestic_billing_orders (workspace_id, kind, created_at DESC, id DESC);
