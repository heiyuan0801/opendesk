package admin

import (
	"context"
	"net/http"
	"regexp"
	"strings"
	"time"

	"github.com/danielgtaylor/huma/v2"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/useopendesk/opendesk/internal/db"
	"github.com/useopendesk/opendesk/internal/displayname"
	"github.com/useopendesk/opendesk/internal/growth"
	"github.com/useopendesk/opendesk/internal/httpx"
)

type CampaignSettings struct {
	Name      string     `json:"name" maxLength:"80"`
	RewardBPS int        `json:"reward_bps" minimum:"0" maximum:"10000"`
	PromoCode string     `json:"stripe_promotion_code" maxLength:"100"`
	Enabled   bool       `json:"enabled"`
	StartsAt  time.Time  `json:"starts_at"`
	EndsAt    *time.Time `json:"ends_at"`
}

type Campaign struct {
	ID uuid.UUID `json:"id"`
	CampaignSettings
	Links     int64  `json:"links"`
	Invited   int64  `json:"invited"`
	Converted int64  `json:"converted"`
	URL       string `json:"url"`
}

var campaignPromoCode = regexp.MustCompile(`^promo_[A-Za-z0-9_]+$`)

func (s *svc) registerCampaigns(api huma.API) {
	op(s, api, huma.Operation{OperationID: "admin-list-campaigns", Method: http.MethodGet,
		Path: "/v1/admin/campaigns", Summary: "List marketing campaigns"},
		func(ctx context.Context, _ *struct{}) (*struct{ Body []Campaign }, error) {
			if _, err := require(ctx, PermRead); err != nil {
				return nil, err
			}
			rows, err := s.d.DB.Pool.Query(ctx, `SELECT c.id, c.name, c.reward_bps, c.stripe_promotion_code, c.enabled, c.starts_at, c.ends_at,
				(SELECT count(*) FROM growth_referral_links l WHERE l.campaign_id = c.id),
				(SELECT count(*) FROM growth_attributions a JOIN growth_referral_links l ON l.id = a.link_id WHERE l.campaign_id = c.id),
				(SELECT count(*) FROM growth_rewards r WHERE r.campaign_id = c.id AND r.reversed_at IS NULL)
				, direct.id FROM growth_campaigns c
				JOIN growth_referral_links direct ON direct.campaign_id = c.id AND direct.referrer_workspace_id IS NULL
				ORDER BY c.created_at DESC, c.id LIMIT 100`)
			if err != nil {
				return nil, httpx.Wrap(err)
			}
			defer rows.Close()
			out := &struct{ Body []Campaign }{Body: []Campaign{}}
			for rows.Next() {
				var c Campaign
				var directLink uuid.UUID
				if err := rows.Scan(&c.ID, &c.Name, &c.RewardBPS, &c.PromoCode, &c.Enabled, &c.StartsAt, &c.EndsAt,
					&c.Links, &c.Invited, &c.Converted, &directLink); err != nil {
					return nil, httpx.Wrap(err)
				}
				c.URL = growth.URL(s.d.Cfg.AppURL, directLink)
				out.Body = append(out.Body, c)
			}
			return out, httpx.Wrap(rows.Err())
		})

	op(s, api, huma.Operation{OperationID: "admin-create-campaign", Method: http.MethodPost,
		Path: "/v1/admin/campaigns", Summary: "Create a marketing campaign", DefaultStatus: http.StatusCreated},
		func(ctx context.Context, in *struct{ Body CampaignSettings }) (*struct{ Body Campaign }, error) {
			return s.saveCampaign(ctx, uuid.Nil, in.Body)
		})

	op(s, api, huma.Operation{OperationID: "admin-update-campaign", Method: http.MethodPut,
		Path: "/v1/admin/campaigns/{id}", Summary: "Update a marketing campaign"},
		func(ctx context.Context, in *struct {
			ID   uuid.UUID `path:"id"`
			Body CampaignSettings
		}) (*struct{ Body Campaign }, error) {
			if in.ID == uuid.Nil {
				return nil, httpx.NotFound("Campaign")
			}
			return s.saveCampaign(ctx, in.ID, in.Body)
		})
}

func (s *svc) saveCampaign(ctx context.Context, id uuid.UUID, b CampaignSettings) (*struct{ Body Campaign }, error) {
	a, err := require(ctx, PermAdminsManage)
	if err != nil {
		return nil, err
	}
	if err := s.limit("admin:campaign:"+a.UserID.String(), 60, time.Hour); err != nil {
		return nil, err
	}
	b.Name, err = displayname.Validate("Campaign name", b.Name, displayname.Person, false)
	if err != nil {
		return nil, httpx.Wrap(err)
	}
	b.PromoCode = strings.TrimSpace(b.PromoCode)
	if b.PromoCode != "" && !campaignPromoCode.MatchString(b.PromoCode) {
		return nil, httpx.E(422, "invalid_promotion_code", "Enter the Stripe promotion code ID starting with promo_.")
	}
	if b.StartsAt.IsZero() || (b.EndsAt != nil && !b.EndsAt.After(b.StartsAt)) {
		return nil, httpx.E(422, "invalid_campaign_dates", "Set a start time and an end time after it.")
	}
	create := id == uuid.Nil
	if create {
		id = uuid.New()
	}
	var directLink uuid.UUID
	err = s.d.DB.Tx(ctx, func(tx pgx.Tx) error {
		if create {
			if _, err := tx.Exec(ctx, `INSERT INTO growth_campaigns (id, name, reward_bps, stripe_promotion_code, enabled, starts_at, ends_at)
				VALUES ($1, $2, $3, $4, $5, $6, $7)`, id, b.Name, b.RewardBPS, b.PromoCode, b.Enabled, b.StartsAt, b.EndsAt); err != nil {
				return err
			}
			directLink = uuid.New()
			if _, err := tx.Exec(ctx, `INSERT INTO growth_referral_links (id, campaign_id) VALUES ($1, $2)`, directLink, id); err != nil {
				return err
			}
		} else {
			tag, err := tx.Exec(ctx, `UPDATE growth_campaigns SET name = $2, reward_bps = $3, stripe_promotion_code = $4,
				enabled = $5, starts_at = $6, ends_at = $7 WHERE id = $1`, id, b.Name, b.RewardBPS, b.PromoCode, b.Enabled, b.StartsAt, b.EndsAt)
			if err != nil {
				return err
			}
			if tag.RowsAffected() == 0 {
				return pgx.ErrNoRows
			}
			if err := tx.QueryRow(ctx, `SELECT id FROM growth_referral_links WHERE campaign_id = $1 AND referrer_workspace_id IS NULL`, id).Scan(&directLink); err != nil {
				return err
			}
		}
		action := "campaign.updated"
		if create {
			action = "campaign.created"
		}
		return s.audit(ctx, tx, a, action, "instance", id.String(), map[string]any{
			"enabled": b.Enabled, "reward_bps": b.RewardBPS, "starts_at": b.StartsAt, "ends_at": b.EndsAt,
		})
	})
	if db.IsNotFound(err) {
		return nil, httpx.NotFound("Campaign")
	}
	if err != nil {
		return nil, httpx.Wrap(err)
	}
	return &struct{ Body Campaign }{Body: Campaign{ID: id, CampaignSettings: b, URL: growth.URL(s.d.Cfg.AppURL, directLink)}}, nil
}
