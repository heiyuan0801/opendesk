package core

import (
	"context"
	"errors"
	"net/http"
	"strings"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/audit"
	"github.com/useopendesk/opendesk/internal/auth"
	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/growth"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type signupGrowth struct {
	referral   string
	redemption string
}

func (s *svc) recordSignupGrowth(ctx context.Context, tx pgx.Tx, uid uuid.UUID, offers signupGrowth) error {
	if offers.referral != "" {
		if err := growth.RecordSignup(ctx, tx, uid, offers.referral); err != nil {
			return err
		}
	}
	if strings.TrimSpace(offers.redemption) == "" {
		return nil
	}
	if s.d.Plan == nil || !s.d.Plan.Billing {
		return httpx.E(422, "plan_redemption_unavailable", "Plan redemption is currently unavailable.")
	}
	err := growth.ClaimSignupPlan(ctx, tx, uid, offers.redemption)
	if errors.Is(err, growth.ErrInvalidPlanRedemptionCode) {
		return httpx.E(422, "plan_redemption_invalid", "This plan redemption code is invalid, expired, or fully claimed.")
	}
	return err
}

type referralCampaign struct {
	ID        uuid.UUID `json:"id"`
	Name      string    `json:"name"`
	RewardBPS int       `json:"reward_bps"`
	URL       string    `json:"url,omitempty"`
	Active    bool      `json:"active"`
	Invited   int64     `json:"invited"`
	Converted int64     `json:"converted"`
}

type referralEarnings struct {
	Currency      string `json:"currency"`
	EarnedMinor   int64  `json:"earned_minor"`
	ReversedMinor int64  `json:"reversed_minor"`
}

func requireReferralAdmin(ctx context.Context) (*auth.Principal, error) {
	p, err := auth.RequireWorkspace(ctx, auth.RoleAdmin, "")
	if err != nil {
		return nil, httpx.Wrap(err)
	}
	if p.Kind != auth.KindUser {
		return nil, httpx.E(403, "forbidden", "A workspace admin account is required.")
	}
	return p, nil
}

func (s *svc) registerReferrals(api huma.API) {
	tags := []string{"Referrals"}
	register(s, api, huma.Operation{OperationID: "list-referral-campaigns", Method: http.MethodGet,
		Path: "/v1/referrals", Summary: "List referral campaigns and workspace earnings", Tags: tags},
		func(ctx context.Context, _ *struct{}) (*struct {
			Body struct {
				Campaigns []referralCampaign `json:"campaigns"`
				Earnings  []referralEarnings `json:"earnings"`
			}
		}, error) {
			p, err := requireReferralAdmin(ctx)
			if err != nil {
				return nil, err
			}
			out := struct {
				Body struct {
					Campaigns []referralCampaign `json:"campaigns"`
					Earnings  []referralEarnings `json:"earnings"`
				}
			}{}
			out.Body.Campaigns = []referralCampaign{}
			out.Body.Earnings = []referralEarnings{}
			rows, err := s.d.DB.Pool.Query(ctx, `SELECT c.id, c.name, c.reward_bps, l.id,
				(c.enabled AND c.starts_at <= now() AND (c.ends_at IS NULL OR c.ends_at > now())),
				(SELECT count(*) FROM growth_attributions a WHERE a.link_id = l.id),
				(SELECT count(*) FROM growth_rewards r WHERE r.campaign_id = c.id AND r.referrer_workspace_id = $1 AND r.reversed_at IS NULL)
				FROM growth_campaigns c
				LEFT JOIN growth_referral_links l ON l.campaign_id = c.id AND l.referrer_workspace_id = $1
				WHERE l.id IS NOT NULL OR (c.enabled AND c.starts_at <= now() AND (c.ends_at IS NULL OR c.ends_at > now()))
				ORDER BY c.created_at DESC, c.id LIMIT 100`, p.WorkspaceID)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			defer rows.Close()
			for rows.Next() {
				var c referralCampaign
				var linkID *uuid.UUID
				if err := rows.Scan(&c.ID, &c.Name, &c.RewardBPS, &linkID, &c.Active, &c.Invited, &c.Converted); err != nil {
					return nil, httpx.Wrap(err)
				}
				if linkID != nil {
					c.URL = growth.URL(s.d.Cfg.AppURL, *linkID)
				}
				out.Body.Campaigns = append(out.Body.Campaigns, c)
			}
			if err := rows.Err(); err != nil {
				return nil, httpx.Wrap(err)
			}
			earnings, err := s.d.DB.Pool.Query(ctx, `SELECT currency,
				COALESCE(sum(reward_minor) FILTER (WHERE reversed_at IS NULL), 0)::bigint,
				COALESCE(sum(reward_minor) FILTER (WHERE reversed_at IS NOT NULL), 0)::bigint
				FROM growth_rewards WHERE referrer_workspace_id = $1 GROUP BY currency ORDER BY currency`, p.WorkspaceID)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			out.Body.Earnings, err = pgx.CollectRows(earnings, pgx.RowToStructByPos[referralEarnings])
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			return &out, nil
		})

	register(s, api, huma.Operation{OperationID: "create-referral-link", Method: http.MethodPost,
		Path: "/v1/referrals/{campaignId}/link", Summary: "Create a referral link for this workspace", Tags: tags},
		func(ctx context.Context, in *struct {
			CampaignID uuid.UUID `path:"campaignId"`
		}) (*struct {
			Body struct {
				URL string `json:"url"`
			}
		}, error) {
			p, err := requireReferralAdmin(ctx)
			if err != nil {
				return nil, err
			}
			if err := s.limit("referrals:link:"+p.WorkspaceID.String(), 30, time.Hour); err != nil {
				return nil, err
			}
			var linkID uuid.UUID
			err = s.tx(ctx, func(tx pgx.Tx) error {
				err := tx.QueryRow(ctx, `INSERT INTO growth_referral_links (id, campaign_id, referrer_workspace_id)
					SELECT $1, id, $3 FROM growth_campaigns WHERE id = $2 AND enabled AND starts_at <= now()
					AND (ends_at IS NULL OR ends_at > now())
					ON CONFLICT (campaign_id, referrer_workspace_id) DO UPDATE SET campaign_id = EXCLUDED.campaign_id
					RETURNING id`, uuid.New(), in.CampaignID, p.WorkspaceID).Scan(&linkID)
				if err != nil {
					return err
				}
				return audit.Log(ctx, tx, p, p.WorkspaceID, "referral.link_created", "workspace", &p.WorkspaceID,
					map[string]any{"campaign_id": in.CampaignID})
			})
			if db.IsNotFound(err) {
				return nil, httpx.NotFound("Active campaign")
			}
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			out := struct {
				Body struct {
					URL string `json:"url"`
				}
			}{}
			out.Body.URL = growth.URL(s.d.Cfg.AppURL, linkID)
			return &out, nil
		})
}
