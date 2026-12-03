package admin

import (
	"encoding/json"
	"net/url"
	"testing"
	"time"
)

func TestAdminMarketingCampaign(t *testing.T) {
	e := newEnv(t)
	viewer, super := e.signInAs(t, RoleViewer), e.signInAs(t, RoleSuper)
	const path = "/v1/admin/campaigns"
	body := map[string]any{"name": "Launch discount", "reward_bps": 750, "stripe_promotion_code": "promo_launch", "enabled": true,
		"starts_at": time.Now().UTC().Add(-time.Minute).Truncate(time.Second), "ends_at": nil}
	want(t, "viewer cannot edit campaigns", viewer.do("POST", path, body), 403)
	created := super.do("POST", path, body)
	want(t, "create campaign", created, 201)
	u, err := url.Parse(created.str("url"))
	if err != nil || u.Host != "app.test" || u.Path != "/register" || u.Query().Get("ref") == "" {
		t.Fatalf("campaign URL = %s, %v", created.Raw, err)
	}
	list := viewer.do("GET", path, nil)
	want(t, "list campaigns", list, 200)
	var campaigns []Campaign
	if err := json.Unmarshal(list.Raw, &campaigns); err != nil {
		t.Fatal(err)
	}
	found := false
	for _, campaign := range campaigns {
		if campaign.ID.String() == created.str("id") {
			found = campaign.URL == u.String() && campaign.Links == 1 && campaign.RewardBPS == 750
		}
	}
	if !found {
		t.Fatalf("created campaign missing from list: %s", list.Raw)
	}
	body["enabled"] = false
	updated := super.do("PUT", path+"/"+created.str("id"), body)
	want(t, "disable campaign", updated, 200)
	if updated.str("url") != u.String() || updated.Body["enabled"] != false {
		t.Fatalf("updated campaign: %s", updated.Raw)
	}
}
