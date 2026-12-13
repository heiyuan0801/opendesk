DROP INDEX domestic_billing_orders_workspace_kind_idx;

ALTER TABLE domestic_billing_orders
    ALTER COLUMN plan SET NOT NULL,
    ALTER COLUMN term_months SET NOT NULL,
    DROP CONSTRAINT domestic_billing_orders_product_check,
    DROP COLUMN kind,
    DROP COLUMN ai_micro_usd,
    DROP COLUMN pay_type;
