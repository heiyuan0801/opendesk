CREATE TABLE billing_checkout_reservations (
    workspace_id uuid PRIMARY KEY REFERENCES workspaces(id) ON DELETE CASCADE,
    plan text NOT NULL CHECK (plan IN ('pro', 'premium')),
    interval text NOT NULL CHECK (interval IN ('month', 'year')),
    expires_at timestamptz NOT NULL,
    checkout_url text
);
