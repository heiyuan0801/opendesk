package growth

import (
	"context"
	"errors"
	"net/url"
	"regexp"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/crypto"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/plan"
)

var ErrInvalidPlanRedemptionCode = errors.New("plan redemption code is unavailable")

var planRedemptionCode = regexp.MustCompile(`^HK-[A-Z2-9]{16}$`)

func NewPlanRedemptionCode() string {
	return "HK-" + strings.ToUpper(crypto.RandomString(16))
}

func NormalizePlanRedemptionCode(code string) string {
	code = strings.ToUpper(strings.TrimSpace(code))
	if !planRedemptionCode.MatchString(code) {
		return ""
	}
	return code
}

func PlanRedemptionURL(appURL, code string) string {
	return strings.TrimRight(appURL, "/") + "/register?redeem=" + url.QueryEscape(code)
}

// ClaimSignupPlan reserves a use and captures its terms in the new account's transaction.
func ClaimSignupPlan(ctx context.Context, tx pgx.Tx, userID uuid.UUID, code string) error {
	code = NormalizePlanRedemptionCode(code)
	if code == "" {
		return ErrInvalidPlanRedemptionCode
	}
	claimed, err := tx.Exec(ctx, `WITH available AS (
		UPDATE growth_plan_redemption_codes SET claims = claims + 1
		WHERE code = $1 AND enabled AND claims < max_claims AND (expires_at IS NULL OR expires_at > clock_timestamp())
		RETURNING id, plan, duration_days
	)
	INSERT INTO growth_signup_plan_claims (user_id, code_id, plan, duration_days)
	SELECT $2, id, plan, duration_days FROM available`, code, userID)
	if err == nil && claimed.RowsAffected() == 0 {
		return ErrInvalidPlanRedemptionCode
	}
	return err
}

// ApplySignupPlan consumes the claim in the first self-created workspace's transaction.
func ApplySignupPlan(ctx context.Context, tx pgx.Tx, userID, workspaceID uuid.UUID) (*plan.Complimentary, error) {
	var grant plan.Complimentary
	var days int
	err := tx.QueryRow(ctx, `DELETE FROM growth_signup_plan_claims WHERE user_id = $1 RETURNING plan, duration_days`, userID).
		Scan(&grant.Plan, &days)
	if db.IsNotFound(err) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	until := time.Now().UTC().AddDate(0, 0, days)
	grant.Until = &until
	grant.Note = "Signup plan redemption"
	if err := plan.SetComplimentary(ctx, tx, workspaceID, &grant); err != nil {
		return nil, err
	}
	return &grant, nil
}
