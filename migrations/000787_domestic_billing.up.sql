CREATE TABLE domestic_billing_orders (
    id text PRIMARY KEY CHECK (id ~ '^[a-f0-9]{32}$'),
    workspace_id uuid NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    provider text NOT NULL CHECK (provider IN ('wechat_pay', 'alipay')),
    plan text NOT NULL CHECK (plan IN ('pro', 'premium')),
    term_months integer NOT NULL CHECK (term_months IN (1, 12)),
    amount_fen bigint NOT NULL CHECK (amount_fen BETWEEN 1 AND 2147483647),
    checkout_url text,
    expires_at timestamptz NOT NULL,
    transaction_id text,
    paid_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (provider, transaction_id),
    CHECK ((paid_at IS NULL) = (transaction_id IS NULL))
);
CREATE INDEX domestic_billing_orders_workspace_idx ON domestic_billing_orders(workspace_id, created_at DESC);

CREATE TABLE domestic_billing_terms (
    workspace_id uuid NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    plan text NOT NULL CHECK (plan IN ('pro', 'premium')),
    expires_at timestamptz NOT NULL,
    PRIMARY KEY (workspace_id, plan)
);
