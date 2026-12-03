package tickets_test

import (
	"net/http"
	"os"
	"testing"

	"github.com/danielgtaylor/huma/v2"
	"github.com/go-chi/chi/v5"

	"github.com/useopendesk/opendesk/internal/deps"
	"github.com/useopendesk/opendesk/internal/helpdesk/hdtest"
	"github.com/useopendesk/opendesk/internal/helpdesk/tickets"
	"github.com/useopendesk/opendesk/internal/rediscache"
)

func TestReportOverviewRedis(t *testing.T) {
	redisURL := os.Getenv("OPENDESK_TEST_REDIS_URL")
	if redisURL == "" {
		t.Skip("OPENDESK_TEST_REDIS_URL is unset")
	}
	var cache *rediscache.Cache
	e := hdtest.New(t, func(d *deps.Deps, api huma.API, r chi.Router) {
		dd := *d
		cache = rediscache.New(redisURL, d.Box, d.Cfg.CredentialsKey, d.Log)
		if cache == nil {
			t.Fatal("invalid Redis test configuration")
		}
		t.Cleanup(cache.Close)
		dd.Cache = cache
		tickets.Register(&dd, api, r)
	})
	f := seedAgents(t, e)
	ws := f.ws
	e.Exec(`UPDATE teams SET private = true WHERE id = $1`, f.team)
	overview := func(a hdtest.Auth, query string) tickets.ReportOverview {
		t.Helper()
		var o tickets.ReportOverview
		e.Do("GET", "/v1/reports/overview?"+query, a, nil).Want(t, http.StatusOK).JSON(t, &o)
		return o
	}

	before := overview(ws.Admin.As(ws), march)
	if before.Created != 3 || len(before.ByAgent) != 2 {
		t.Fatalf("unexpected seeded totals or agent rows: %+v", before)
	}
	key := cache.Key("ticket-report-overview:v1", ws.ID.String(), "2026-03-01T00:00:00Z", "2026-04-01T00:00:00Z", "UTC", "", "", "", "")
	var cached tickets.ReportOverview
	if !cache.Get(e.Ctx, key, &cached) || cached.Created != before.Created || len(cached.ByAgent) != 0 {
		t.Fatal("Redis should contain the report totals without personal rows")
	}
	agent := overview(f.bea.As(ws), march)
	if agent.Created != before.Created || len(agent.ByAgent) != 1 || agent.ByAgent[0].User.ID != f.bea.ID {
		t.Fatalf("agent saw the wrong totals or personal rows: %+v", agent)
	}

	// Cached totals may be briefly stale after a ticket update. A caller's own
	// row and permissions still reflect what the database says now.
	e.Exec(`UPDATE tickets SET deleted_at = now() WHERE workspace_id = $1 AND team_id = $2`, ws.ID, f.team)
	e.Exec(`UPDATE members SET role = 'viewer' WHERE workspace_id = $1 AND user_id = $2`, ws.ID, ws.Admin.ID)
	after := overview(ws.Admin.As(ws), march)
	if after.Created != before.Created || len(after.ByAgent) != 0 {
		t.Fatalf("cache must reuse only anonymous totals: %+v", after)
	}
	agent = overview(f.bea.As(ws), march)
	if agent.Created != before.Created || len(agent.ByAgent) != 0 {
		t.Fatalf("cache must recalculate personal rows: %+v", agent)
	}
	e.Do("GET", "/v1/reports/overview?"+march+"&assignee_id="+f.bea.ID.String(), ws.Admin.As(ws), nil).
		Want(t, http.StatusForbidden)

	teamQuery := march + "&team_id=" + f.team.String()
	if got := overview(ws.Owner.As(ws), teamQuery); got.Created != 0 {
		t.Fatalf("team filter reused unfiltered totals: %+v", got)
	}
	other := e.NewWorkspace()
	if got := overview(other.Owner.As(other), march); got.Created != 0 {
		t.Fatalf("another workspace reused totals: %+v", got)
	}

	// A team whose definition follows its roster must see roster changes even
	// when a previous request for the same team's ticket totals was cached.
	e.SetSettings(ws, map[string]any{"timezone": "UTC", "reports_team_members": true})
	e.Exec(`INSERT INTO team_members (team_id, user_id, role) VALUES ($1, $2, 'member')`, f.team, ws.Agent.ID)
	if got := overview(ws.Owner.As(ws), teamQuery); got.Created != 2 {
		t.Fatalf("team filter did not follow live team settings: %+v", got)
	}
	e.Exec(`DELETE FROM team_members WHERE team_id = $1 AND user_id = $2`, f.team, ws.Agent.ID)
	if got := overview(ws.Owner.As(ws), teamQuery); got.Created != 0 {
		t.Fatalf("removed team member still affected totals: %+v", got)
	}
}
