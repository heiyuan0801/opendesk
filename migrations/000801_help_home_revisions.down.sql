DROP TRIGGER help_home_changelog_revision ON changelog_entries;
DROP TRIGGER help_home_collection_revision ON kb_collections;
DROP TRIGGER help_home_article_revision ON kb_articles;
DROP FUNCTION advance_help_home_revision();
DROP TABLE help_home_revisions;
