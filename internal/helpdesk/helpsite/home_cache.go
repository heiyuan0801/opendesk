package helpsite

import (
	"context"
	"net/http"
	"strconv"
	"time"

	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/helpdesk/kb"
	"github.com/useopendesk/opendesk/internal/version"
)

const homeCacheTTL = time.Minute

// homeRevision identifies the published content a homepage can show. A changelog
// entry reaches its scheduled publication time without a content transaction.
func (s *Server) homeRevision(ctx context.Context, hc kb.HelpCenter) (uuid.UUID, string, error) {
	var revision uuid.UUID
	var latest *time.Time
	err := s.d.DB.Pool.QueryRow(ctx, `SELECT
		COALESCE((SELECT revision FROM help_home_revisions WHERE workspace_id = $1), '00000000-0000-0000-0000-000000000000'::uuid),
		(SELECT published_at FROM changelog_entries
		 WHERE workspace_id = $1 AND status = 'published' AND published_at <= now()
		 AND (brand_id IS NULL OR brand_id = $2) ORDER BY published_at DESC LIMIT 1)`, hc.WorkspaceID, hc.BrandID).Scan(&revision, &latest)
	if latest == nil {
		return revision, "", err
	}
	return revision, latest.UTC().Format(time.RFC3339Nano), err
}

func (s *Server) serveHome(w http.ResponseWriter, r *http.Request, p *page, hc kb.HelpCenter) {
	ctx := r.Context()
	p.path = "/"
	cache := s.d.Cache
	var key string
	var revision uuid.UUID
	var latest string
	if cache.Available(ctx) {
		var err error
		revision, latest, err = s.homeRevision(ctx, hc)
		if err == nil {
			key = cache.Key("helpsite-home:v1", hc.WorkspaceID.String(), hc.BrandID.String(), revision.String(), latest,
				p.base, p.Lang, p.defLang, p.explicit, strconv.FormatBool(p.fixed),
				p.Site.Title, p.Site.Logo, p.Site.Image, string(p.Site.Icon), p.Site.PortalURL, strconv.FormatBool(p.Site.Changelog),
				p.PlatformName, p.WebsiteURL, strconv.Itoa(p.Year), version.Version, version.Commit, assets["help.css"].version)
			var body []byte
			if cache.Get(ctx, key, &body) && len(body) > 0 {
				s.writePage(w, r, p.Lang, body, http.StatusOK)
				return
			}
		}
	}
	if err := s.home(ctx, p, hc); err != nil {
		s.d.Log.Error("help center page", "err", err)
		http.Error(w, "Something went wrong. Please try again.", http.StatusInternalServerError)
		return
	}
	body := s.renderPage(w, p)
	if body == nil {
		return
	}
	if key != "" && cache.Available(ctx) {
		// Do not populate a cache entry from reads spanning a content change.
		if now, published, err := s.homeRevision(ctx, hc); err == nil && now == revision && published == latest {
			cache.Put(ctx, key, body, homeCacheTTL)
		}
	}
	s.writePage(w, r, p.Lang, body, http.StatusOK)
}
