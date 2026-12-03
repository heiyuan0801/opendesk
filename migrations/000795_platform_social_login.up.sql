CREATE TABLE platform_social_login (
    provider          text PRIMARY KEY CHECK (provider IN ('google', 'github', 'x')),
    enabled           boolean NOT NULL DEFAULT false,
    client_id         text NOT NULL DEFAULT '',
    client_secret_enc bytea,
    revision          uuid NOT NULL,
    CHECK (NOT enabled OR (client_id <> '' AND client_secret_enc IS NOT NULL))
);

ALTER TABLE one_time_tokens DROP CONSTRAINT one_time_tokens_purpose_check;
ALTER TABLE one_time_tokens ADD CONSTRAINT one_time_tokens_purpose_check
    CHECK (purpose IN ('verify_email', 'reset_password', 'magic_link', 'oauth_login', 'oauth_link', 'mfa', 'oauth_x_state'));
