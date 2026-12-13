ALTER TABLE site_settings ADD COLUMN contact_email text NOT NULL DEFAULT ''
    CHECK (octet_length(contact_email) <= 254);
