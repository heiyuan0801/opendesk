import type { Campaign, CampaignSettings, PlanRedemption } from "@/lib/api/endpoints";
import { get, invalid, notFound, paginate, patch, permit, post, put, respond, s, type Ctx } from "../router";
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
  const codes = new Map<string, PlanRedemption>();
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
  get("/v1/admin/plan-redemption-codes", (ctx) => {
    permit(ctx, "admins.manage");
    return { ...paginate(ctx, [...codes.values()].reverse()), billing_enabled: true };
  });
  post("/v1/admin/plan-redemption-codes", (ctx) => {
    const by = permit(ctx, "admins.manage");
    const name = s(ctx, "name")?.trim();
    const { plan, duration_days, max_claims } = ctx.body;
    const expires_at = s(ctx, "expires_at");
    if (!name || name.length > 80 || (plan !== "pro" && plan !== "premium")
      || typeof duration_days !== "number" || !Number.isInteger(duration_days) || duration_days < 1 || duration_days > 3650
      || typeof max_claims !== "number" || !Number.isInteger(max_claims) || max_claims < 1 || max_claims > 100000
      || (expires_at && !(Date.parse(expires_at) > Date.now()))) throw invalid("Enter valid redemption terms.");
    const id = uuid();
    const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    const code = "HK-" + Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => alphabet[b % alphabet.length]).join("");
    const item: PlanRedemption = { id, name, plan, duration_days, max_claims, expires_at, code,
      url: `https://app.example.test/register?redeem=${code}`, claims: 0, enabled: true, created_at: new Date().toISOString() };
    codes.set(id, item);
    audit(by, "plan_redemption.created", "instance", id);
    return respond(201, item);
  });
  patch("/v1/admin/plan-redemption-codes/:id", (ctx) => {
    const by = permit(ctx, "admins.manage");
    const item = codes.get(ctx.params.id);
    if (!item) throw notFound("Plan redemption code");
    if (typeof ctx.body.enabled !== "boolean") throw invalid("Set whether the code is enabled.");
    const updated = { ...item, enabled: ctx.body.enabled };
    codes.set(item.id, updated);
    audit(by, "plan_redemption.updated", "instance", item.id);
    return updated;
  });
}
