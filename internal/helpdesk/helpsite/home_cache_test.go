package helpsite_test

import (
	"net/http"
	"os"
	"strings"
	"testing"

	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/rediscache"
)

func TestHelpHomeRevision(t *testing.T) {
	s := newSite(t, nil)
	revision := func() uuid.UUID {
		var rev uuid.UUID
		s.Scalar(`SELECT revision FROM help_home_revisions WHERE workspace_id = $1`, &rev, s.ws.ID)
		return rev
	}
	before := revision()
	s.Exec(`UPDATE kb_articles SET views = views + 1 WHERE id = $1`, s.article)
	if revision() != before {
		t.Fatal("an article view changed the content revision")
	}

	tx, err := s.D.DB.Pool.Begin(s.Ctx)
	if err != nil {
		t.Fatal(err)
	}
	defer tx.Rollback(s.Ctx)
	if _, err := tx.Exec(s.Ctx, `UPDATE kb_articles SET status = 'draft' WHERE id = $1`, s.article); err != nil {
		t.Fatal(err)
	}
	if revision() != before {
		t.Fatal("uncommitted content changed the public revision")
	}
	if err := tx.Commit(s.Ctx); err != nil {
		t.Fatal(err)
	}
	if revision() == before {
		t.Fatal("unpublishing an article did not update the revision at commit")
	}
	s.Exec(`DELETE FROM workspaces WHERE id = $1`, s.ws.ID)
	var remaining bool
	s.Scalar(`SELECT EXISTS (SELECT 1 FROM help_home_revisions WHERE workspace_id = $1)`, &remaining, s.ws.ID)
	if remaining {
		t.Fatal("workspace deletion left an orphaned help homepage revision")
	}
}

func TestHelpHomeRedis(t *testing.T) {
	redisURL := os.Getenv("OPENDESK_TEST_REDIS_URL")
	if redisURL == "" {
		t.Skip("OPENDESK_TEST_REDIS_URL is unset")
	}
	s := newSite(t, func(s *site) {
		d := *s.D
		d.Cache = rediscache.New(redisURL, d.Box, []byte(crypto.RandomString(32)), d.Log)
		if d.Cache == nil {
			t.Fatal("could not configure Redis test cache")
		}
		t.Cleanup(d.Cache.Close)
		s.D = &d
	})
	const host = "app.test"
	path := "/help/" + s.slug + "/"
	s.Exec(`UPDATE kb_articles SET views = 10 WHERE workspace_id = $1 AND title = 'Change your plan'`, s.ws.ID)
	s.Exec(`INSERT INTO changelog_entries (workspace_id, title, slug, status, published_at)
		VALUES ($1, 'Public update', 'public-update', 'published', now())`, s.ws.ID)
	primed := s.get(t, host, path)
	if primed.status != http.StatusOK || !strings.Contains(primed.body, "Refund a payment") || !strings.Contains(primed.body, "Public update") {
		t.Fatalf("seeded homepage response %d", primed.status)
	}
	// A popularity change can wait for expiration. Keeping the original order here
	// establishes that the response came from Redis before invalidation is exercised.
	s.Exec(`UPDATE kb_articles SET views = 100 WHERE id = $1`, s.article)
	if hit := s.get(t, host, path); hit.body != primed.body {
		t.Fatal("homepage did not reuse the cached rendering")
	}
	head := s.req(t, http.MethodHead, host, path, "")
	if head.status != http.StatusOK || head.body != "" || head.header.Get("ETag") == "" ||
		head.header.Get("ETag") != primed.header.Get("ETag") || head.header.Get("Content-Security-Policy") != primed.header.Get("Content-Security-Policy") {
		t.Fatalf("cached HEAD response %d, %v", head.status, head.header)
	}
	if hit := s.get(t, host, path, "If-None-Match", head.header.Get("ETag")); hit.status != http.StatusNotModified {
		t.Fatalf("cached conditional GET %d", hit.status)
	}
	if de := s.get(t, host, path+"?lang=de"); de.header.Get("Content-Language") != "de" || de.body == primed.body {
		t.Fatal("cached responses crossed languages")
	}
	s.Exec(`UPDATE kb_collections SET slug = 'payment-topics' WHERE workspace_id = $1`, s.ws.ID)
	if moved := s.get(t, host, path); !strings.Contains(moved.body, "/c/payment-topics/") {
		t.Fatal("the home cache kept paths from before the collection move")
	}
	otherBrand := uuid.New()
	otherSlug := "other-" + s.slug
	s.Exec(`INSERT INTO brands (id, workspace_id, name, slug, help_center_enabled)
		VALUES ($1, $2, 'Another brand', $3, true)`, otherBrand, s.ws.ID, otherSlug)
	s.Exec(`UPDATE kb_articles SET brand_id = $2 WHERE id = $1`, s.article, otherBrand)
	if moved := s.get(t, host, path); strings.Contains(moved.body, "Refund a payment") {
		t.Fatal("a newly brand-scoped article appeared in the previous brand's homepage")
	}
	otherPath := "/help/" + otherSlug + "/"
	if moved := s.get(t, host, otherPath); moved.status != http.StatusOK || !strings.Contains(moved.body, "Refund a payment") || !strings.Contains(moved.body, "Another brand") {
		t.Fatal("the article's new brand did not serve its own homepage")
	}
	s.Exec(`UPDATE kb_articles SET status = 'draft' WHERE id = $1`, s.article)
	if private := s.get(t, host, otherPath); private.status != http.StatusOK || strings.Contains(private.body, "Refund a payment") {
		t.Fatal("a newly private article appeared in the help homepage")
	}
	s.Exec(`DELETE FROM changelog_entries WHERE workspace_id = $1 AND slug = 'public-update'`, s.ws.ID)
	if removed := s.get(t, host, path); strings.Contains(removed.body, "Public update") {
		t.Fatal("a removed changelog entry appeared in the help homepage")
	}
	s.Exec(`UPDATE brands SET help_center_title = 'Fresh help title' WHERE id = $1`, s.brandID)
	if updated := s.get(t, host, path); !strings.Contains(updated.body, "Fresh help title") || strings.Contains(updated.body, "Acme help") {
		t.Fatal("the homepage cache kept old public settings")
	}
	customHost := "help-" + s.slug + ".example.test"
	s.Exec(`INSERT INTO help_domains (workspace_id, brand_id, hostname, token, status, verified_at)
		VALUES ($1, $2, $3, 't', 'active', now())`, s.ws.ID, s.brandID, customHost)
	if moved := s.get(t, host, path); moved.status != http.StatusMovedPermanently || moved.header.Get("Location") != "https://"+customHost+"/" {
		t.Fatalf("the cached homepage bypassed its custom domain redirect: %d", moved.status)
	}
	if custom := s.get(t, customHost, "/"); custom.status != http.StatusOK || !strings.Contains(custom.body, `<link rel="canonical" href="https://`+customHost+`/">`) {
		t.Fatal("the custom domain did not serve its own canonical homepage")
	}
	s.Exec(`UPDATE brands SET help_center_enabled = false WHERE id = $1`, s.brandID)
	if hidden := s.get(t, host, path); hidden.status != http.StatusNotFound {
		t.Fatalf("the cached homepage bypassed its brand's help-center setting: %d", hidden.status)
	}
}
