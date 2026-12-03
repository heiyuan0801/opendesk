import { db, type WsData } from "../db";
import { forbidden, get, HttpError, post, respond } from "../router";
import { uuid } from "../util";

function requireAdmin(ws: WsData) {
  const role = ws.members.find((member) => member.user_id === db.meId)?.role;
  if (role !== "owner" && role !== "admin") throw forbidden("A workspace admin account is required.");
}

export function registerReferrals(demoEnabled: boolean) {
  const id = uuid();
  const links = new WeakMap<WsData, string>();
  get("/v1/referrals", (ctx) => {
    requireAdmin(ctx.ws);
    return { campaigns: demoEnabled ? [{ id, name: "Launch campaign", reward_bps: 1000, url: links.get(ctx.ws), active: true, invited: 0, converted: 0 }] : [], earnings: [] };
  });
  post("/v1/referrals/:id/link", (ctx) => {
    requireAdmin(ctx.ws);
    if (!demoEnabled || ctx.params.id !== id) throw new HttpError(404, "not_found", "Active campaign not found.");
    const url = links.get(ctx.ws) ?? new URL(`/register?ref=${uuid()}`, location.origin).href;
    links.set(ctx.ws, url);
    return respond(200, { url });
  });
}
