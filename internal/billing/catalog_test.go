package billing_test

import "testing"

func TestCustomPlanCatalogEnforcesFreeLimits(t *testing.T) {
	e := newEnv(t, true)
	if err := e.d.Plan.ConfigureCatalog(`{"free":{"name":"入门","max_mailboxes":2,"max_members":2,"monthly_ai_usd":1.25}}`); err != nil {
		t.Fatal(err)
	}
	owner := e.signup("owner")
	owner.newWorkspace("Catalog test")

	b := owner.do("GET", "/v1/billing", nil)
	expect(t, b, 200, "")
	if b.str("plan_catalog", "free", "name") != "入门" ||
		b.num("limits", "max_mailboxes") != 2 || b.num("limits", "max_members") != 2 || b.num("ai", "monthly_usd") != 1.25 {
		t.Fatalf("custom plan not reflected in billing: %s", b.Raw)
	}

	expect(t, owner.addMailbox("first@catalog.test"), 201, "")
	expect(t, owner.addMailbox("second@catalog.test"), 201, "")
	expect(t, owner.addMailbox("third@catalog.test"), 402, "plan_limit")
	expect(t, owner.invite("first-agent@catalog.test", "agent"), 201, "")
	expect(t, owner.invite("second-agent@catalog.test", "agent"), 402, "plan_limit")
}
