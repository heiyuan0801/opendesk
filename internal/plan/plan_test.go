package plan

import (
	"math"
	"testing"
	"time"
)

// TestOverrides: an override replaces the plan's limit, 0 lifts it, nil keeps it.
func TestOverrides(t *testing.T) {
	five, zero, ai := 5, 0, Micro(25_000_000)
	e := Entitlements{Plan: Free, MaxMailboxes: FreeMaxMailboxes, MaxMembers: FreeMaxMembers, MonthlyUSD: FreeMonthlyUSD}
	Overrides{MaxMailboxes: &five, MaxMembers: &zero, MonthlyUSD: &ai}.apply(&e)
	if e.MaxMailboxes != 5 || e.MaxMembers != 0 || e.MonthlyUSD != ai {
		t.Fatalf("applied: %+v", e)
	}
	e = Entitlements{Plan: Pro, MonthlyUSD: ProUSDPerSeat}
	Overrides{}.apply(&e)
	if e.MaxMailboxes != 0 || e.MonthlyUSD != ProUSDPerSeat {
		t.Fatalf("no overrides: %+v", e)
	}
	var unlimited, more int64 = 0, 500 << 30
	e = Entitlements{Plan: Premium, CollabStorageBytes: PremiumCollabStorageBytesPerSeat}
	Overrides{CollabStorageBytes: &more}.apply(&e)
	if e.CollabStorageBytes != more {
		t.Fatalf("collab storage raised: %+v", e)
	}
	Overrides{CollabStorageBytes: &unlimited}.apply(&e)
	if e.CollabStorageBytes != 0 {
		t.Fatalf("collab storage lifted: %+v", e)
	}
}

func TestCatalogOverrides(t *testing.T) {
	s := New(true, 1.5)
	err := s.ConfigureCatalog(`{
		"free": {"name": "入门", "max_members": 5, "max_mailboxes": 0, "monthly_ai_usd": 0},
		"pro": {"name": "团队", "description": "用于客服团队", "max_members": 30,
			"monthly_ai_usd": 12.125001, "import_bytes": 1000000, "collab_storage_bytes": 0}
	}`)
	if err != nil {
		t.Fatal(err)
	}
	free := Entitlements{Plan: Free}
	free.limits(s.offer(Free), 5)
	if free.MaxMembers != 5 || free.MaxMailboxes != 0 || free.MonthlyUSD != 0 || free.Collab || free.ImportBytes != FreeImportBytes {
		t.Fatalf("free: %+v", free)
	}
	pro := Entitlements{Plan: Pro}
	pro.limits(s.offer(Pro), 3)
	if pro.MonthlyUSD != 36_375_003 || pro.ImportBytes != 3_000_000 || pro.CollabStorageBytes != 0 || !pro.Collab || pro.MaxMembers != 30 {
		t.Fatalf("pro: %+v", pro)
	}
	offers := s.Offers()
	if offers[Pro].Name != "团队" || offers[Pro].Description != "用于客服团队" || len(offers) != 2 {
		t.Fatalf("catalog: %+v", offers)
	}
	delete(offers, Pro)
	if s.offer(Pro).Name != "团队" || s.offer(Premium) != defaultOffer(Premium) {
		t.Fatal("catalog changed outside its configuration, or omitted plan lost default limits")
	}
	if scaleAllowance(math.MaxInt64/2, 3) != math.MaxInt64 {
		t.Fatal("large allowances must not wrap")
	}
}

func TestCatalogRejectsInvalidValues(t *testing.T) {
	s := New(true, 1)
	for _, raw := range []string{
		`null`, `{"enterprise": {}}`, `{"free":{"max_members":-1}}`, `{"free":{"misspelled":1}}`,
		`{"free":{"collab_storage_bytes":20}}`, `{"pro":{"name":"https://example.com"}}`,
		`{"pro":{"monthly_ai_usd":0.0000001}}`, `{"pro":{"import_bytes":9007199254740992}}`, `{} {}`,
	} {
		if err := s.ConfigureCatalog(raw); err == nil {
			t.Errorf("accepted %s", raw)
		}
	}
}

// TestPlanLimits: each plan's limits grow with its seats, Collab is on the paid plans
// alone, and self-hosted has no limits.
func TestPlanLimits(t *testing.T) {
	for _, c := range []struct {
		plan             string
		ai               Micro
		imports, storage int64
		mailboxes        int
		collab           bool
	}{
		{Free, FreeMonthlyUSD, FreeImportBytes, 0, FreeMaxMailboxes, false},
		{Pro, 3 * ProUSDPerSeat, 3 * ProImportBytesPerSeat, 3 * ProCollabStorageBytesPerSeat, 0, true},
		{Premium, 3 * PremiumUSDPerSeat, 3 * PremiumImportBytesPerSeat, 3 * PremiumCollabStorageBytesPerSeat, 0, true},
	} {
		e := Entitlements{Plan: c.plan}
		e.limits(defaultOffer(c.plan), 3)
		if e.MonthlyUSD != c.ai || e.ImportBytes != c.imports || e.CollabStorageBytes != c.storage ||
			e.MaxMailboxes != c.mailboxes || e.Collab != c.collab {
			t.Fatalf("%s: %+v", c.plan, e)
		}
	}
	var none *Service
	self, err := none.Entitlements(t.Context(), nil, [16]byte{})
	if err != nil || !self.Collab || self.ImportFilesPerMessage != 0 || self.ImportMessageBytes != 0 || self.ImportBytes != 0 {
		t.Fatalf("self-hosted: %+v %v", self, err)
	}
}

// TestComplimentaryActive: a complimentary paid plan is in effect until it ends.
func TestComplimentaryActive(t *testing.T) {
	now := time.Now()
	past, future := now.Add(-time.Minute), now.Add(time.Hour)
	for _, c := range []struct {
		c    Complimentary
		want bool
	}{
		{Complimentary{Plan: Premium}, true},
		{Complimentary{Plan: Pro, Until: &future}, true},
		{Complimentary{Plan: Premium, Until: &past}, false},
		{Complimentary{Plan: Free}, false},
	} {
		if got := c.c.Active(now); got != c.want {
			t.Fatalf("%+v: %v", c.c, got)
		}
	}
	if rank(Premium) <= rank(Pro) || rank(Pro) <= rank(Free) {
		t.Fatal("plans out of order")
	}
}
