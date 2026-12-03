import type { Campaign, CampaignSettings } from "@/lib/api/endpoints";
import { get, invalid, notFound, permit, post, put, s, type Ctx } from "../router";
import { audit } from "../shapes";
import { uuid } from "../util";

function settings(ctx: Ctx): CampaignSettings {
  const name = s(ctx, "name")?.trim();
  const rate = ctx.body.reward_bps;
  const promo = s(ctx, "stripe_promotion_code")?.trim() ?? "";
  const starts = s(ctx, "starts_at") ?? "";
  const ends = s(ctx, "ends_at") || null;
  if (!name || name.length > 80 || typeof rate !== "number" || !Number.isInteger(rate) || rate < 0 || rate > 10000) {
    throw invalid("Give the campaign a name and a commission from 0% to 100%.");
  }
  if (promo && !/^promo_[A-Za-z0-9_]+$/.test(promo)) throw invalid("Enter the Stripe promotion code ID starting with promo_.");
  if (!Number.isFinite(Date.parse(starts)) || (ends && !(Date.parse(ends) > Date.parse(starts)))) throw invalid("Set a start time and an end time after it.");
  return { name, reward_bps: rate, stripe_promotion_code: promo, enabled: ctx.body.enabled === true, starts_at: starts, ends_at: ends };
}

export function registerCampaigns() {
  const campaigns = new Map<string, Campaign>();
  get("/v1/admin/campaigns", (ctx) => {
    permit(ctx, "read");
    return [...campaigns.values()].reverse();
  });
  post("/v1/admin/campaigns", (ctx) => {
    const by = permit(ctx, "admins.manage");
    const id = uuid();
    const campaign: Campaign = { ...settings(ctx), id, url: `https://app.example.test/register?ref=${uuid()}`, links: 1, invited: 0, converted: 0 };
    campaigns.set(id, campaign);
    audit(by, "campaign.created", "instance", id);
    return campaign;
  });
  put("/v1/admin/campaigns/:id", (ctx) => {
    const by = permit(ctx, "admins.manage");
    const previous = campaigns.get(ctx.params.id);
    if (!previous) throw notFound("Campaign");
    const campaign = { ...previous, ...settings(ctx) };
    campaigns.set(campaign.id, campaign);
    audit(by, "campaign.updated", "instance", campaign.id);
    return campaign;
  });
}
