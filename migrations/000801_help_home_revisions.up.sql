CREATE TABLE help_home_revisions (
    workspace_id uuid PRIMARY KEY REFERENCES workspaces(id) ON DELETE CASCADE,
    revision uuid NOT NULL DEFAULT gen_random_uuid()
);

CREATE FUNCTION advance_help_home_revision() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    previous_workspace uuid;
    current_workspace uuid;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        previous_workspace := OLD.workspace_id;
    END IF;
    IF TG_OP <> 'DELETE' THEN
        current_workspace := NEW.workspace_id;
    END IF;

    INSERT INTO help_home_revisions (workspace_id)
    SELECT id FROM workspaces WHERE id IN (previous_workspace, current_workspace) ORDER BY id
    ON CONFLICT (workspace_id) DO UPDATE SET revision = EXCLUDED.revision;
    RETURN NULL;
END;
$$;

-- Publish the content revision in the same commit, after the transaction's KB edits.
-- Article view counts can reorder the homepage within its cache lifetime.
CREATE CONSTRAINT TRIGGER help_home_article_revision
    AFTER INSERT OR DELETE OR UPDATE OF id, workspace_id, collection_id, brand_id, status, title, slug, excerpt, published_at, updated_at
    ON kb_articles DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION advance_help_home_revision();

CREATE CONSTRAINT TRIGGER help_home_collection_revision
    AFTER INSERT OR DELETE OR UPDATE OF id, workspace_id, brand_id, name, slug, description, position
    ON kb_collections DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION advance_help_home_revision();

CREATE CONSTRAINT TRIGGER help_home_changelog_revision
    AFTER INSERT OR DELETE OR UPDATE OF id, workspace_id, brand_id, status, title, slug, excerpt, published_at, updated_at
    ON changelog_entries DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION advance_help_home_revision();
