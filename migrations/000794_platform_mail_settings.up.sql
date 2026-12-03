CREATE TABLE platform_mail_settings (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    signup_enabled boolean,
    smtp_override boolean NOT NULL DEFAULT false,
    sender text NOT NULL DEFAULT '',
    smtp_host text NOT NULL DEFAULT '',
    smtp_port integer NOT NULL DEFAULT 587 CHECK (smtp_port BETWEEN 1 AND 65535),
    smtp_tls text NOT NULL DEFAULT 'starttls' CHECK (smtp_tls IN ('starttls', 'tls', 'none')),
    smtp_username text NOT NULL DEFAULT '',
    smtp_password_enc bytea
);

INSERT INTO platform_mail_settings DEFAULT VALUES;
