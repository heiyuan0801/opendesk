CREATE TABLE site_policy_documents (
    kind text NOT NULL CHECK (kind IN ('privacy', 'terms', 'refund', 'contact')),
    language text NOT NULL CHECK (language IN (
        'en', 'zh-CN', 'zh-TW', 'es', 'fr', 'de', 'pt', 'it', 'nl', 'pl',
        'cs', 'ja', 'ko', 'tr', 'az', 'ar', 'vi', 'id', 'th'
    )),
    draft_title text NOT NULL CHECK (char_length(draft_title) BETWEEN 1 AND 200),
    draft_body text NOT NULL CHECK (char_length(draft_body) BETWEEN 1 AND 16000),
    published_title text NOT NULL DEFAULT '',
    published_body text NOT NULL DEFAULT '',
    published_at timestamptz,
    PRIMARY KEY (kind, language),
    CHECK (
        (published_at IS NULL AND published_title = '' AND published_body = '') OR
        (published_at IS NOT NULL AND char_length(published_title) BETWEEN 1 AND 200
            AND char_length(published_body) BETWEEN 1 AND 16000)
    )
);
