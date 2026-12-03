ALTER TABLE images DROP CONSTRAINT images_owner_type_check;
ALTER TABLE images ADD CONSTRAINT images_owner_type_check
    CHECK (owner_type IN ('user', 'contact', 'company', 'workspace', 'brand', 'widget', 'bot', 'integration', 'site'));

CREATE TABLE site_settings (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    name text NOT NULL CHECK (char_length(name) BETWEEN 1 AND 40),
    logo_url text NOT NULL DEFAULT '',
    icon_url text NOT NULL DEFAULT '',
    website_url text NOT NULL DEFAULT '',
    docs_url text NOT NULL DEFAULT '',
    terms_url text NOT NULL DEFAULT '',
    privacy_url text NOT NULL DEFAULT '',
    logo_image_id uuid REFERENCES images(id),
    icon_image_id uuid REFERENCES images(id)
);
