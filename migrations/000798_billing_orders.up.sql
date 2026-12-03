CREATE TABLE billing_stripe_orders (
    id text PRIMARY KEY,
    workspace_id uuid NOT NULL,
    kind text NOT NULL CHECK (kind IN ('subscription', 'top_up', 'auto_recharge')),
    status text NOT NULL CHECK (status IN ('paid', 'failed')),
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    customer_id text NOT NULL DEFAULT '',
    payment_intent_id text NOT NULL DEFAULT '',
    refunded_minor bigint NOT NULL DEFAULT 0 CHECK (refunded_minor BETWEEN 0 AND amount_minor),
    created_at timestamptz NOT NULL,
    paid_at timestamptz,
    CHECK ((paid_at IS NOT NULL) = (status = 'paid'))
);
CREATE INDEX billing_stripe_orders_created ON billing_stripe_orders (created_at DESC, id DESC);
CREATE INDEX billing_stripe_orders_payment ON billing_stripe_orders (payment_intent_id) WHERE payment_intent_id <> '';

CREATE TABLE billing_stripe_refund_totals (
    reference text NOT NULL,
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    currency text NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    refunded_minor bigint NOT NULL CHECK (refunded_minor BETWEEN 1 AND amount_minor),
    PRIMARY KEY (reference, amount_minor, currency)
);

CREATE TABLE billing_stripe_refunds (
    request_id uuid PRIMARY KEY,
    order_id text NOT NULL REFERENCES billing_stripe_orders(id),
    stripe_id text UNIQUE,
    charge_id text NOT NULL,
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    prior_refunded_minor bigint NOT NULL CHECK (prior_refunded_minor >= 0),
    status text NOT NULL CHECK (status IN ('requested', 'pending', 'succeeded', 'failed')),
    checked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX billing_stripe_refunds_active_order ON billing_stripe_refunds (order_id)
    WHERE status IN ('requested', 'pending');

CREATE INDEX domestic_billing_orders_created ON domestic_billing_orders (created_at DESC, id DESC);
