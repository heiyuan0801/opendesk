package core

import (
	"context"
	"testing"
	"time"

	"github.com/useopendesk/opendesk/internal/growth"
	"github.com/useopendesk/opendesk/internal/ids"
	"github.com/useopendesk/opendesk/internal/plan"
)

func TestOAuthSignupPlanRedemption(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	code := growth.NewPlanRedemptionCode()
	codeID := ids.New()
	if _, err := e.d.DB.Pool.Exec(ctx, `INSERT INTO growth_plan_redemption_codes
		(id, code, name, plan, duration_days, max_claims, expires_at)
		VALUES ($1, $2, 'OAuth signup', 'pro', 14, 5, $3)`, codeID, code, time.Now().Add(-time.Hour)); err != nil {
		t.Fatal(err)
	}
	id := &fedIdentity{Provider: "google", Issuer: "test-google", Subject: codeID.String(), Email: uniqueEmail(t, "oauth-plan"), EmailVerified: true}
	offers := signupGrowth{redemption: code}
	if loginCode, errCode := e.s.resolveIdentity(ctx, id, "", "", offers, reqInfo{}); loginCode != "" || errCode != "plan_redemption_unavailable" {
		t.Fatalf("signup with billing off: code issued=%t error=%s", loginCode != "", errCode)
	}
	e.d.Plan = plan.New(true, 1)
	if loginCode, errCode := e.s.resolveIdentity(ctx, id, "", "", offers, reqInfo{}); loginCode != "" || errCode != "plan_redemption_invalid" {
		t.Fatalf("signup after expiry: code issued=%t error=%s", loginCode != "", errCode)
	}
	if _, err := e.d.DB.Pool.Exec(ctx, `UPDATE growth_plan_redemption_codes SET expires_at = NULL WHERE id = $1`, codeID); err != nil {
		t.Fatal(err)
	}
	for i := range 2 {
		if loginCode, errCode := e.s.resolveIdentity(ctx, id, "", "", offers, reqInfo{}); loginCode == "" || errCode != "" {
			t.Fatalf("OAuth attempt %d: code issued=%t error=%s", i, loginCode != "", errCode)
		}
	}
	var claims int
	err := e.d.DB.Pool.QueryRow(ctx, `SELECT claims FROM growth_plan_redemption_codes WHERE id = $1`, codeID).Scan(&claims)
	if err != nil || claims != 1 {
		t.Fatalf("distinct signup claims = %d, %v", claims, err)
	}
}
