package admin

import (
	"context"
	"encoding/json"
	"net/url"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/growth"
	"github.com/useopendesk/opendesk/internal/plan"
)

func TestAdminPlanRedemption(t *testing.T) {
	e := newEnv(t)
	viewer, super := e.signInAs(t, RoleViewer), e.signInAs(t, RoleSuper)
	const path = "/v1/admin/plan-redemption-codes"
	terms := map[string]any{"name": "Launch gift", "plan": "premium", "duration_days": 30, "max_claims": 1}
	want(t, "viewer cannot get codes", viewer.do("GET", path, nil), 403)
	want(t, "viewer cannot generate a code", viewer.do("POST", path, terms), 403)
	created := super.do("POST", path, terms)
	want(t, "generate code", created, 201)
	code := created.str("code")
	link, err := url.Parse(created.str("url"))
	if err != nil || link.Host != "app.test" || link.Path != "/register" || link.Query().Get("redeem") != code ||
		code == "" || growth.NormalizePlanRedemptionCode(code) != code {
		t.Fatalf("invalid generated link: %s, %v", created.Raw, err)
	}
	urlForCode := path + "/" + created.str("id")
	want(t, "viewer cannot disable codes", viewer.do("PATCH", urlForCode, map[string]bool{"enabled": false}), 403)

	const register = "/v1/auth/register"
	clients := []*client{e.client("http://app.test"), e.client("http://app.test")}
	var results [2]resp
	var group sync.WaitGroup
	for i, app := range clients {
		email := "redeem-" + crypto.RandomString(12) + "@example.com"
		group.Go(func() {
			results[i] = app.do("POST", register, map[string]string{"email": email, "password": goodPassword,
				"name": "New registrant", "redemption_code": strings.ToLower(" " + code + " ")})
		})
	}
	group.Wait()

	winner := -1
	for i, r := range results {
		if r.Status == 200 {
			if winner >= 0 {
				t.Fatal("two signups claimed the last use")
			}
			winner = i
		} else {
			want(t, "reject the competing claim", r, 422, "plan_redemption_invalid")
		}
	}
	if winner < 0 {
		t.Fatalf("no claim succeeded: %+v", results)
	}
	app := clients[winner]
	app.token = results[winner].str("access_token")
	want(t, "disable code", super.do("PATCH", urlForCode, map[string]bool{"enabled": false}), 200)
	first := app.do("POST", "/v1/workspaces", map[string]string{"name": "Gift workspace"})
	want(t, "create the first workspace", first, 201)
	second := app.do("POST", "/v1/workspaces", map[string]string{"name": "Another workspace"})
	want(t, "create another workspace", second, 201)
	ctx := context.Background()
	for _, check := range []struct {
		work resp
		tier string
	}{{first, plan.Premium}, {second, plan.Free}} {
		wid := uuid.MustParse(check.work.str("id"))
		ent, err := e.d.Plan.Entitlements(ctx, e.d.DB.Pool, wid)
		if err != nil || ent.Plan != check.tier {
			t.Fatalf("workspace plan = %q, %v, want %q", ent.Plan, err, check.tier)
		}
	}
	grant, err := plan.LoadComplimentary(ctx, e.d.DB.Pool, uuid.MustParse(first.str("id")))
	if err != nil || grant == nil || grant.Until == nil || time.Until(*grant.Until) < 30*24*time.Hour-time.Minute ||
		time.Until(*grant.Until) > 30*24*time.Hour {
		t.Fatalf("30-day plan grant = %+v, %v", grant, err)
	}
	list := super.do("GET", path, nil)
	want(t, "list codes", list, 200)
	var page planRedemptionPage
	if err := json.Unmarshal(list.Raw, &page); err != nil {
		t.Fatal(err)
	}
	for _, item := range page.Data {
		if item.Code == code {
			if item.Claims != 1 || item.Enabled || !page.BillingEnabled {
				t.Fatalf("unexpected list status: %+v", item)
			}
			return
		}
	}
	t.Fatal("issued code missing from list")
}
