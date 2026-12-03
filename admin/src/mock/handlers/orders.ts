import { ORDER_PROVIDERS, ORDER_STATUSES, type AdminOrder } from "@/lib/api/types";
import { db, workspaceById } from "../db";
import { HttpError, conflict, get, invalid, paginate, permit, post, respond, s } from "../router";
import { audit } from "../shapes";
import { ago, DAY, HOUR, isUuid, uuid } from "../util";

const fixtures = [
  { provider: "stripe", kind: "subscription", status: "paid", amount_minor: 5900, refunded_minor: 0, refundable: true },
  { provider: "wechat_pay", kind: "prepaid", status: "paid", amount_minor: 12900, refunded_minor: 0, refundable: false },
  { provider: "alipay", kind: "prepaid", status: "pending", amount_minor: 24900, refunded_minor: 0, refundable: false },
  { provider: "stripe", kind: "subscription", status: "partially_refunded", amount_minor: 12000, refunded_minor: 2500, refundable: true },
  { provider: "stripe", kind: "top_up", status: "paid", amount_minor: 1000, refunded_minor: 0, refundable: false },
  { provider: "stripe", kind: "subscription", status: "refund_pending", amount_minor: 3500, refunded_minor: 0, refundable: false },
  { provider: "stripe", kind: "auto_recharge", status: "paid", amount_minor: 2000, refunded_minor: 0, refundable: false },
  { provider: "alipay", kind: "prepaid", status: "expired", amount_minor: 12900, refunded_minor: 0, refundable: false },
] as const satisfies Pick<AdminOrder, "provider" | "kind" | "status" | "amount_minor" | "refunded_minor" | "refundable">[];

export function registerOrders() {
  const orders = fixtures.map((data, index): AdminOrder => {
    const { id, name } = db.workspaces[index];
    const age = HOUR * (index + 1);
    const stripe = data.provider === "stripe";
    return {
      ...data, id: uuid(), workspace: { id, name }, currency: stripe ? "USD" : "CNY",
      created_at: ago(age), paid_at: data.status === "expired" || data.status === "pending" ? null : ago(age - 90_000),
      provider_reference: stripe ? `${data.kind === "subscription" ? "in" : "pi"}_mock_${index + 1}` : undefined,
    };
  });
  const requests = new Map<string, { orderId: string; amount?: number }>();
  const synced = new Set<string>();

  get("/v1/admin/orders", (ctx) => {
    permit(ctx, "read");
    const provider = ctx.query.get("provider");
    const status = ctx.query.get("status");
    if (provider && !(ORDER_PROVIDERS as readonly string[]).includes(provider)) throw invalid("Unknown payment method.");
    if (status && !(ORDER_STATUSES as readonly string[]).includes(status)) throw invalid("Unknown payment status.");
    return paginate(ctx, orders.filter((order) => (!provider || order.provider === provider) && (!status || order.status === status)));
  });

  post("/v1/admin/orders/import", (ctx) => {
    permit(ctx, "admins.manage");
    const id = s(ctx, "workspace_id") ?? "";
    if (!isUuid(id)) throw invalid("Enter a valid workspace identifier.");
    const workspace = workspaceById(id);
    if (!workspace) throw new HttpError(404, "workspace_missing", "This workspace does not exist.");
    if (!workspace.sub.stripe_customer_id) throw conflict("This workspace has no Stripe customer.", "stripe_customer_missing");
    if (s(ctx, "cursor")) throw new HttpError(400, "validation_failed", "The cursor is not valid.");
    if (synced.has(id)) return respond(200, { imported: 0, next_cursor: null });
    const order = {
      ...fixtures[0], id: uuid(), workspace: { id, name: workspace.name }, currency: "USD",
      created_at: ago(30 * DAY), paid_at: ago(30 * DAY),
    };
    orders.push(order);
    synced.add(id);
    return respond(200, { imported: 1, next_cursor: null });
  });

  post("/v1/admin/orders/:id/refund", (ctx) => {
    const by = permit(ctx, "admins.manage");
    const order = orders.find((candidate) => candidate.id === ctx.params.id);
    if (!order) throw new HttpError(404, "order_missing", "This payment order does not exist.");
    const requestId = s(ctx, "request_id") ?? "";
    const requested = ctx.body.amount_minor;
    if (!isUuid(requestId)) throw invalid("Enter a valid request identifier.");
    if (requested !== undefined && (typeof requested !== "number" || !Number.isSafeInteger(requested) || requested <= 0)) throw invalid("Enter a valid refund amount.");
    const previous = requests.get(requestId);
    if (previous) {
      if (previous.orderId !== order.id || previous.amount !== requested) throw conflict("A different refund already uses this request identifier.", "refund_request_conflict");
      return respond(200, order);
    }
    if (order.status === "refund_pending") throw conflict("A refund for this order is already in progress.", "refund_in_progress");
    if (!order.refundable) throw conflict("This order cannot be refunded here.", "refund_unavailable");
    const remaining = order.amount_minor - order.refunded_minor;
    const amount = requested ?? remaining;
    if (amount > remaining) throw conflict("The refund amount exceeds the remaining payment.", "refund_amount_invalid");
    order.refunded_minor += amount;
    order.refundable = order.refunded_minor < order.amount_minor;
    order.status = order.refundable ? "partially_refunded" : "refunded";
    requests.set(requestId, { orderId: order.id, amount: requested });
    audit(by, "billing.refund_requested", "workspace", order.workspace.id, { order_id: order.id, request_id: requestId, amount_minor: amount, currency: order.currency });
    return respond(200, order);
  });
}
