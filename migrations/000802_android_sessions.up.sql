ALTER TABLE sessions
    DROP CONSTRAINT sessions_client_check,
    ADD CONSTRAINT sessions_client_check CHECK (client IN ('web', 'desktop', 'ios', 'android'));
