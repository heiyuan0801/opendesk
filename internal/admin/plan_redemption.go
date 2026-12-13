package admin

import (
	"context"
	"net/http"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/displayname"
	"github.com/useopendesk/opendesk/internal/growth"
	"github.com/useopendesk/opendesk/internal/httpx"
	"github.com/useopendesk/opendesk/internal/ids"
)

type planRedemptionTerms struct {
	Name         string     `json:"name" maxLength:"80"`
	Plan         string     `json:"plan" enum:"pro,premium"`
	DurationDays int        `json:"duration_days" minimum:"1" maximum:"3650"`
	MaxClaims    int        `json:"max_claims" minimum:"1" maximum:"100000"`
	ExpiresAt    *time.Time `json:"expires_at,omitempty"`
}

type planRedemption struct {
	planRedemptionTerms
	ID        uuid.UUID `json:"id"`
	Code      string    `json:"code"`
	URL       string    `json:"url"`
	Claims    int       `json:"claims"`
	Enabled   bool      `json:"enabled"`
	CreatedAt time.Time `json:"created_at"`
}

type planRedemptionPage struct {
	httpx.Page[planRedemption]
	BillingEnabled bool `json:"billing_enabled"`
}

const planRedemptionCols = `id, code, name, plan, duration_days, max_claims, expires_at, claims, enabled, created_at`

func (s *svc) scanPlanRedemption(row pgx.Row) (planRedemption, error) {
	var r planRedemption
	err := row.Scan(&r.ID, &r.Code, &r.Name, &r.Plan, &r.DurationDays, &r.MaxClaims, &r.ExpiresAt, &r.Claims, &r.Enabled, &r.CreatedAt)
	if err == nil {
		r.URL = growth.PlanRedemptionURL(s.d.Cfg.AppURL, r.Code)
	}
	return r, err
}

func (s *svc) registerPlanRedemptionCodes(api huma.API) {
	op(s, api, huma.Operation{OperationID: "admin-list-plan-redemption-codes", Method: http.MethodGet,
		Path: "/v1/admin/plan-redemption-codes", Summary: "List plan redemption codes"},
		func(ctx context.Context, in *struct{ httpx.ListParams }) (*struct{ Body planRedemptionPage }, error) {
			if _, err := require(ctx, PermAdminsManage); err != nil {
				return nil, err
			}
			type cursor struct {
				T  time.Time `json:"t"`
				ID uuid.UUID `json:"id"`
			}
			var cur cursor
			if err := httpx.DecodeCursor(in.Cursor, &cur); err != nil {
				return nil, err
			}
			if cur.T.IsZero() {
				cur.T, cur.ID = time.Now().Add(time.Hour), uuid.Max
			}
			rows, err := s.d.DB.Pool.Query(ctx, `SELECT `+planRedemptionCols+` FROM growth_plan_redemption_codes
				WHERE (created_at, id) < ($1, $2) ORDER BY created_at DESC, id DESC LIMIT $3`, cur.T, cur.ID, in.Limit+1)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			list, err := pgx.CollectRows(rows, func(row pgx.CollectableRow) (planRedemption, error) { return s.scanPlanRedemption(row) })
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			page := httpx.NewPage(list, in.Limit, func(r planRedemption) any { return cursor{r.CreatedAt, r.ID} })
			return &struct{ Body planRedemptionPage }{planRedemptionPage{Page: page, BillingEnabled: s.d.Plan != nil && s.d.Plan.Billing}}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-create-plan-redemption-code", Method: http.MethodPost,
		Path: "/v1/admin/plan-redemption-codes", Summary: "Generate a plan redemption code", DefaultStatus: http.StatusCreated},
		func(ctx context.Context, in *struct{ Body planRedemptionTerms }) (*struct{ Body planRedemption }, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			if err := s.limit("admin:plan-code:"+a.UserID.String(), 60, time.Hour); err != nil {
				return nil, err
			}
			b := in.Body
			b.Name, err = displayname.Validate("Redemption code name", b.Name, displayname.Person, false)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			if b.ExpiresAt != nil && !b.ExpiresAt.After(time.Now()) {
				return nil, httpx.Validation("Choose an expiration time in the future.")
			}
			var r planRedemption
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				r, err = s.scanPlanRedemption(tx.QueryRow(ctx, `INSERT INTO growth_plan_redemption_codes
					(id, code, name, plan, duration_days, max_claims, expires_at) VALUES ($1, $2, $3, $4, $5, $6, $7)
					RETURNING `+planRedemptionCols, ids.New(), growth.NewPlanRedemptionCode(), b.Name, b.Plan, b.DurationDays, b.MaxClaims, b.ExpiresAt))
				if db.IsUniqueViolation(err, "growth_plan_redemption_codes_code_key") {
					return httpx.Conflict("Generate another redemption code.")
				}
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "plan_redemption.created", "instance", r.ID.String(), map[string]any{
					"plan": r.Plan, "duration_days": r.DurationDays, "max_claims": r.MaxClaims, "expires_at": r.ExpiresAt,
				})
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body planRedemption }{r}, nil
		})

	op(s, api, huma.Operation{OperationID: "admin-update-plan-redemption-code", Method: http.MethodPatch,
		Path: "/v1/admin/plan-redemption-codes/{id}", Summary: "Enable or disable a plan redemption code"},
		func(ctx context.Context, in *struct {
			ID   uuid.UUID `path:"id"`
			Body struct {
				Enabled bool `json:"enabled"`
			}
		}) (*struct{ Body planRedemption }, error) {
			a, err := require(ctx, PermAdminsManage)
			if err != nil {
				return nil, err
			}
			var r planRedemption
			err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
				r, err = s.scanPlanRedemption(tx.QueryRow(ctx, `UPDATE growth_plan_redemption_codes SET enabled = $2
					WHERE id = $1 RETURNING `+planRedemptionCols, in.ID, in.Body.Enabled))
				if db.IsNotFound(err) {
					return httpx.NotFound("Plan redemption code")
				}
				if err != nil {
					return err
				}
				return s.audit(ctx, tx, a, "plan_redemption.updated", "instance", r.ID.String(), map[string]any{"enabled": r.Enabled})
			})
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &struct{ Body planRedemption }{r}, nil
		})
}
