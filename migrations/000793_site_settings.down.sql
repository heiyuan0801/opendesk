DROP TABLE site_settings;

DELETE FROM images WHERE owner_type = 'site';
ALTER TABLE images DROP CONSTRAINT images_owner_type_check;
ALTER TABLE images ADD CONSTRAINT images_owner_type_check
    CHECK (owner_type IN ('user', 'contact', 'company', 'workspace', 'brand', 'widget', 'bot', 'integration'));
