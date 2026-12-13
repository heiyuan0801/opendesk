# Billing, plans and AI usage

Billing activates when Stripe or a domestic payment offer is configured. A self-hosted
instance with billing off reports plan `self_hosted`, has no plan limits, and uses the instance's
own AI provider. AI usage is still recorded.

The super-admin **Plans and payments** page at `/platform-billing` configures the plan
catalog, Stripe recurring price IDs and optional AI top-up, WeChat Pay, Alipay and EPay merchant
credentials, prepaid prices in CNY fen and the EPay AI top-up price and methods. `GET` and `PUT /v1/admin/platform-billing`
require `admins.manage`. The response reports the revision loaded by the API separately
from the saved revision. Deployment settings provide the defaults before the first save.
Each API and worker process loads the saved configuration at start, before creating payment
clients or the entitlement service. Restart the API and workers together to apply changes.
Credentials are encrypted and returned as presence flags. Saving changed Stripe keys or
prices reads the prices from Stripe and checks their recurrence before accepting the update.
Checkout reservations retain their original price when a configuration change takes effect.

## Stripe subscription trials

Set `settings.stripe.trial_days` in Platform Billing to offer eligible workspaces a free trial
on configured Stripe subscription prices. Zero disables the offer. An enabled duration is 1–730
days. An owner or admin explicitly selects the trial at checkout. Stripe collects a payment method
and begins recurring billing at the selected price after the trial unless it is canceled first.

A workspace without a prior Stripe subscription or active prepaid term can use its trial once.
Trials count as paid-plan entitlements while Stripe reports `trialing`. A verified subscription
permanently records that a trial started. Closing or expiring an unpaid Checkout session does not
use the trial. The reservation retains its trial duration, so retries and policy changes keep
the same terms for a pending session.

## Domestic checkout

A configured CNY provider enables billing independently of Stripe. The billing service accepts
WeChat Pay Native, Alipay PC checkout and EPay V1 for prepaid Pro or Premium. Each enabled plan and interval
has a configured amount in CNY fen for the workspace. A bought term grants one unit of the plan's
monthly AI and storage allowance. A renewal extends from the latest unexpired term for that plan.
The effective plan is the highest of active Stripe, complimentary and prepaid entitlements.
Finish a pending plan payment before starting another plan checkout. Workspaces can switch between CNY tiers or
between subscription and prepaid billing once their existing term ends. When a checkout window
closes, verify payment status with its provider before starting another checkout. WeChat Pay and Alipay
can close an unpaid order at the provider. EPay V1 leaves an unpaid order pending until the gateway
confirms a definitive closure or payment. A confirmed CNY payment activates its entitlement
even when the callback arrives after the local checkout window. For Stripe, reuse the original
checkout on a retry after an ambiguous network error. A completed Stripe session holds the
workspace until its subscription state is known.

- `GET /v1/billing/domestic` lists CNY offers, enabled methods, current terms and recent orders.
- `POST /v1/billing/domestic/orders` accepts `provider`, `plan` and `interval`; WeChat returns its
  QR target in `checkout_url` and Alipay returns its checkout URL. `checkout_mode` is
  `qr` for a QR payload or `redirect` for a hosted page or wallet link. Older orders can omit it.
- `POST /v1/billing/domestic/orders/{id}/check` checks an existing workspace-owned order with its
  payment provider if the settlement has yet to arrive, including AI top-ups.
- The payment notification paths are `/v1/billing/domestic/wechat-pay/webhook` and
  `/v1/billing/domestic/alipay/webhook` and `/v1/billing/domestic/epay/webhook`. Settlement validates provider signatures, merchant identity
  and the order's expected amount. A confirmed transaction records the order, entitlement and audit in
  one transaction, which can be retried safely.
- Stripe handles recurring subscriptions and stored-card charging. EPay and Stripe both support
  one-time AI top-ups.

The EPay V1 channel uses the merchant's HTTPS gateway root, merchant ID, merchant key and one enabled
payment type (`alipay`, `wxpay` or `qqpay`). It creates orders through `mapi.php` and checks them through
`api.php` on the same gateway. It verifies signed GET or form POST notifications and confirms the
merchant's order, transaction and amount with the gateway before settlement. Merchant credentials
stay encrypted in the operator configuration and cannot change while an EPay checkout is outstanding.
The deployment variables are `EPAY_GATEWAY_URL`, `EPAY_MERCHANT_ID`, `EPAY_MERCHANT_KEY` and `EPAY_PAY_TYPE`.

## Plans

| plan | price | mailboxes | members | AI usage / month |
| --- | --- | --- | --- | --- |
| `free` | $0, per workspace, forever | 1 | 1 | $0.50 per workspace |
| `pro` | $18 per seat per month (Stripe recurring per-seat price `STRIPE_PRICE_PRO`; optional yearly `STRIPE_PRICE_PRO_YEARLY`) | unlimited | unlimited | $10 per paid seat, pooled |
| `premium` | $25 per seat per month (Stripe recurring per-seat price `STRIPE_PRICE_PREMIUM`; optional yearly `STRIPE_PRICE_PREMIUM_YEARLY`) | unlimited | unlimited | $15 per paid seat, pooled |
| `self_hosted` | free | unlimited | unlimited | unlimited (own key) |

- Every feature is on every plan. Plans differ only in the limits above, the import file
  limits and the Collab storage below. The one deliberate exception is Collab (members' own
  mail accounts, contracts/collab.md), which the paid plans have and `free` does not.
- Premium is Pro with more room: a larger AI allowance, more import storage and more Collab
  storage. Nothing else differs.
- An address's aliases (up to 20 each, contracts/teams.md "Aliases") are not mailboxes and are
  never counted: each alias has its own name, signature, team and brand on every plan.
- Seats (Stripe quantity) = members whose role is owner, admin or agent. **Viewers are free.**
  The quantity is synced to Stripe whenever members change (prorated).
- On free, "members" counts all members plus pending invitations; the owner is the 1.
- Downgrade (subscription ends): existing mailboxes and members stay; creating new ones is
  refused until the workspace is within the free limits. Nothing is deleted.
- `past_due` keeps Pro (or Premium) while Stripe retries; `unpaid`/`canceled` fall back to free.
- AI top-ups: one-time purchases of **any amount from $5 to $5,000** of AI usage.
  They never expire and are spent after the monthly allowance. Available on every plan. See "AI top-ups".
- Constants live in `internal/plan` (single source). Prices come from Stripe or operator settings.

### Instance plan catalog

`BILLING_PLAN_CATALOG` is an optional JSON object keyed by `free`, `pro`, and `premium`.
Omitted plans and fields keep their built-in values. The plan IDs keep their existing
subscription and complimentary plan meanings. For example:

```json
{
  "free": {"name": "Starter", "max_mailboxes": 2, "max_members": 3},
  "pro": {"name": "Team", "description": "Shared mail and support for your team", "monthly_ai_usd": 12},
  "premium": {"name": "Business", "collab_storage_bytes": 107374182400}
}
```

- `name` and `description` appear on the existing in-app billing screens.
- `max_mailboxes` and `max_members` are per-workspace caps. Zero lifts the cap.
- `monthly_ai_usd` is an allowance, in US dollars with up to six decimal places.
  Zero gives no monthly allowance. `import_files_per_message` and `import_message_bytes`
  limit one imported message's files. `import_bytes` limits all imported attachments.
  `collab_storage_bytes` limits Collab mail storage on a paid plan. Zero lifts these file limits.
- The AI allowance, total import storage, and Collab storage are per workspace on Free,
  per seat on Stripe paid subscriptions, and one unit per workspace on a prepaid term.
- Per-workspace instance-admin overrides still take precedence. Prices use the payment
  provider's configuration. Existing workspaces read the new limits after the configured API and
  worker processes restart. The public hosted pricing site uses its own copy.

## Imports

Imports (contracts/imports.md) copy a source's attachments within the plan's file limits; a wiki
import (contracts/wiki.md "Import and export") counts its files toward the workspace's total too. Every
file is also at most 25 MB, as for any attachment, on every plan.

| plan | files per message | one message's files | all imported files in the workspace |
| --- | --- | --- | --- |
| `free` | 100 | 100 MB | 1 GB |
| `pro` | 1,000 | 1 GB | 50 GB per paid seat, pooled |
| `premium` | 1,000 | 1 GB | 100 GB per paid seat, pooled |
| `self_hosted` | unlimited | unlimited | unlimited |

- `plan.Entitlements` carries them (`ImportFilesPerMessage`, `ImportMessageBytes`, `ImportBytes`; 0 =
  unlimited); the numbers live in `internal/plan`. A complimentary plan counts billed seats.
- The workspace's total is the size of every kept file an import copied (`attachments.imported`),
  across imports and runs; undoing an import frees what it removed. Each run reads the plan again,
  so an upgrade applies to the next run of an import in progress.
- Files past a limit are left out and listed in the import's `problems`; on free the problem says a
  paid plan raises the limit.

## Paid plans and subscriptions

- A configured Stripe price identifies its subscription plan. For an older price the instance
  retains the plan stored for that subscription, or reads the original checkout plan in Stripe
  metadata. Seats sync, `past_due`, cancellation and the fall back to free work the same on both.
  A plan change in the Customer Portal arrives by webhook the same way.
- Without a premium price Premium cannot be bought (`422 plan_unavailable`), and
  `prices.premium_month`/`premium_year` are null.

## Complimentary plans

An instance admin may give a workspace Pro or Premium without a subscription, until a date or
until changed (contracts/admin.md "Complimentary plan"; `subscriptions.complimentary_plan`,
`complimentary_until`, `complimentary_note`):

- While it is in effect the workspace is on the higher of its subscription's plan and the
  complimentary plan. On the complimentary plan its seats are its billed seats (`plan.BilledSeats`):
  unlimited mailboxes and members, the plan's AI allowance per billed seat, pooled, and Collab.
- It may still subscribe to pay for it. Once it ends the workspace is on its own plan again (free,
  or its subscription's).
- Stored with billing off too, where it has no effect.

With billing enabled, a signup redemption code applies a time-limited complimentary plan
to the account's first self-created workspace. Its term starts at workspace creation.
See contracts/growth.md "Plan redemption codes".

## Collab

- `plan.Entitlements.Collab` decides whether a workspace has Collab: `pro` or `premium` (paid or
  complimentary) with billing on; every workspace with billing off, unless `COLLAB=false`. Free
  has none (`402 collab_required`).
- **Collab storage**: the mail Collab stores (contracts/collab.md "Storage") is allowed 10 GB per paid
  seat on Pro and 50 GB on Premium, pooled (`plan.ProCollabStorageBytesPerSeat`,
  `plan.PremiumCollabStorageBytesPerSeat`; a complimentary plan counts billed seats), as
  `plan.Entitlements.CollabStorageBytes`. It is a fair-use bound, not a feature limit: history imports
  bring any amount of older mail within it and wait at it, and past twice it new mail waits at the
  provider. An instance admin's override replaces it (`0` = unlimited). Without billing it is unlimited.

## Metered usage

AI usage is charged in **US dollars**. In **Platform AI → AI pricing**, the operator can set a
usage multiplier and the base price per million input and output tokens for each model ID.
The API and workers load this pricing revision at startup. With the multiplier field blank,
the deployment's `AI_USAGE_MARKUP` (or `AI_CREDIT_MARKUP`, default `1.5`) applies. An instance
without billing still records its provider cost.

```
charge (USD) = base price of the call in USD × usage multiplier, rounded up to $0.000001
```

- Amounts are kept as integer **micro-dollars** (millionths of a dollar, `plan.Micro`): balances,
  allowances, grants, usage rows and recharge amounts. The API reports US dollars as numbers
  with up to 6 decimals, in fields named `usd` or ending in `_usd`.
- For a model with a configured base price, the bill uses the requested model ID and the reported
  input and output token counts. Two zero rates make that model free.
- When the configured rates cannot be used, the base is the reported provider cost (such as
  OpenRouter's `usage.cost`) or the model's published token prices. When neither is known, the
  existing feature-specific typical charge applies. Usage records keep the provider's cost separate
  from the amount charged to the workspace.
- `PUT /v1/admin/platform-ai` accepts `pricing: {usage_markup?, model_prices}`. Each model row has
  `model`, `input_usd_per_mtok`, and `output_usd_per_mtok`. Omit `pricing` to preserve the saved
  settings, omit `usage_markup` within it to inherit deployment pricing, and send an empty list to
  clear all model overrides. The multiplier ranges from 1 to 100, and prices accept up to six decimals.
- The charge depends on the model the workspace chose (`settings.ai`, contracts/ai.md "Models"):
  a pricier model, a longer thread or a longer answer costs more; a short one less.
  `GET /v1/ai/models` returns each model's price per million tokens as the workspace pays it.
- Embeddings (indexing articles and tickets) are not charged.
- **Own key** (contracts/ai.md "Provider per workspace"): a workspace that brings its own provider key
  pays its provider directly. Its LLM calls charge **$0** and are never refused for the AI balance
  (`Reserve` is skipped); each still writes a usage row with `micro_usd = 0` and
  `source = "own_key"`. Jev decisions charge $0 the same way when they run on the workspace's own
  OpenRouter key or its own TypeSafe key (contracts/ai.md "Provider per workspace"); otherwise they run
  on the instance and are charged as usual. The widget agent's
  monthly cap counts the AI balance spent, so it does not limit calls on the workspace's key.

### Starting a call

`Reserve` refuses a call (`402 ai_balance_empty`, the model is not called) when the remaining
balance is below the call's **estimate**:

```
estimate = (prompt tokens × input price + min(max output tokens, 4,000) × output price) × markup
           at least $0.01 (plan.MinBalance)
```

- Prompt tokens are counted from the prompt (about four characters a token, tool definitions
  included); max output tokens is the call's limit, counted up to 4,000. Prices are the chosen
  model's, so a pricier model needs more balance to start.
- When the model's price is unknown, the estimate is the feature's typical cost below.
- Models configured with zero input and output rates can run without a balance.
- Jev decisions are estimated at the feature's typical cost. The LLM decision adapter uses its
  model's configured price when it has one.
- If a call ends up costing more than the remaining balance, the balance goes to $0 and the
  rest is not charged.

### Typical costs

What a call typically costs with the default models (`anthropic/claude-sonnet-5.5`,
`anthropic/claude-haiku-5.5` for the fast tier) and a typical thread. It is charged only when
neither the provider nor the model's price gives the cost, and it is the estimate for a model
whose price is unknown. `GET /v1/ai/config` `costs` prices the same typical calls on the
workspace's chosen models.

| feature | key | typical cost |
| --- | --- | --- |
| Summarize a ticket | `summarize` | $0.01 |
| Rewrite (tone, length, fix grammar) | `rewrite` | $0.01 |
| Translate a message or draft | `translate` | $0.01 |
| Auto-triage (tags, priority, severity, team, sentiment, language): one call, every question batched | `triage` | $0.01 |
| `ai_decide` automation conditions (all of one trigger run in one call) | `decide` | $0.01 |
| Widget agent relevance check (Jev) | `answer_check` | $0.001 |
| Sort new Collab mail into categories (up to 10 conversations in one call, contracts/collab.md "Categories") | `mail_categorize` | $0.002 |
| Suggest categories for an inbox | `mail_categories` | $0.01 |
| Ask about a ticket (copilot) | `copilot` | $0.02 |
| Draft a reply | `draft_reply` | $0.03 |
| Widget agent reply (each model turn of a reply, tool turns included) | `answer` | $0.03 |
| Agent email answer or suggested reply (each model turn, tool turns included) | `answer_email` | $0.03 |
| Agent playground reply, and each agent test answered or graded in a test run | `playground` | $0.03 |
| Draft a KB article from tickets | `kb_draft` | $0.05 |
| Ollie, the assistant (each model turn of a run) | `assistant` | $0.02 |
| A teammate's Ollie answering an ask (one call, paid by the workspace, attributed to the asker) | `assistant_peer` | $0.01 |
| A procedure an automation has Ollie run on a ticket (each model turn of the run) | `procedure` | $0.02 |
| A question about using opendesk, answered from the app's settings and docs (contracts/ai.md "Asking about the app") | `app_help` | $0.005 |

A typical call's size (`internal/ai` `typicalTokens`, input / output tokens): summarize 3,000 / 300,
rewrite 800 / 400, translate 800 / 500, triage 1,500 / 150, decide 1,500 / 100, copilot 4,000 / 400,
draft_reply 4,000 / 500, answer 5,000 / 400, answer_email 5,000 / 500, playground 5,000 / 400,
kb_draft 8,000 / 1,500, assistant 6,000 / 400, assistant_peer 4,000 / 400, procedure 6,000 / 400, mail_categorize 3,000 / 100,
mail_categories 3,000 / 500, app_help 2,000 / 200. A model's `typical_reply_usd` is a draft reply of this size.

Jev decisions cost a fraction of an LLM call (per input token, output free), so triage and the
widget relevance check use only a little. Usage rows record decision calls with model `jev`.
Usage rows (`ai_usage`) store the feature, model, token counts, the amount charged (`micro_usd`), the
provider cost in USD and `source` (`instance`, or `own_key` for calls on the workspace's own key); the
provider cost is internal and never returned by the API.

Go API (`internal/plan`, `d.Plan`):
- `d.Plan.Entitlements(ctx, q, wid)`, `d.Plan.CheckMailbox`, `d.Plan.CheckMember` (return
  `*plan.LimitError` → `httpx.Wrap` → `402 plan_limit`).
- `d.Plan.Reserve(ctx, q, wid, estimate)` before a model call (`plan.ErrNoBalance` → `402 ai_balance_empty`),
  then `d.Plan.Spend(ctx, pool, wid, plan.Usage{..., CostUSD})` after it succeeds. Failed calls cost nothing.
  A call on the workspace's own key skips `Reserve` and spends with `plan.Usage{..., OwnKey: true}`:
  recorded (`source = "own_key"`), $0, balance untouched. Features go through `internal/ai`, which
  computes the estimate and decides this per workspace (`ai.Service.Reserve` for callers outside it,
  such as the assistant, estimates a typical call of the feature on the workspace's model).
- `plan.Grant(ctx, tx, wid, amount, source, externalID)` is idempotent per external id.

## Endpoints (owner area: billing)

| method | path | who | notes |
| --- | --- | --- | --- |
| GET | `/v1/billing` | member | `Billing` below |
| POST | `/v1/billing/checkout` | owner/admin | `{interval: "month"\|"year", plan?: "pro"\|"premium", trial?: boolean}` (default pro) → `{url}` Stripe Checkout (subscription, quantity = billed seats, a business purchase (see "Tax"), promotion codes, `client_reference_id` = workspace id, `metadata.plan`). An unavailable trial returns `409 stripe_trial_unavailable`. |
| POST | `/v1/billing/change-plan` | owner/admin | `{plan: "pro"\|"premium"}` → `Billing`: swaps an active, trialing or past_due subscription's price to the other plan's price of the same interval, same seats, prorated (`create_prorations`, Stripe idempotency key). `409 no_subscription`, `409 already_on_plan` |
| POST | `/v1/billing/portal` | owner/admin | `{url}` Stripe Customer Portal (payment method, invoices, cancel, tax ids) |
| POST | `/v1/billing/top-up` | owner/admin | `{amount_usd: 5..5000}` → `TopUpResult`: buys AI usage now with the saved payment method. See "AI top-ups" |
| POST | `/v1/billing/top-up/checkout` | owner/admin | `{amount_usd: 5..5000}` (or the older `{top_ups: 1..20}`, $10 each) → `{url}` one-time Checkout for AI usage, a business purchase; saves the card for off-session use (`setup_future_usage: off_session`) |
| PATCH | `/v1/billing/auto-recharge` | owner/admin | `{enabled?, threshold_usd?: 0.01..1000, amount_usd?: 5..5000, monthly_limit_usd?: 5..50000}` (US dollars, rounded to cents) → `Billing`. See "Auto-recharge" |
| POST | `/v1/billing/payment-method` | owner/admin | `{url}` Stripe Checkout in setup mode: saves a card and makes it the customer's default. Returns to `?payment_method=success\|canceled` |
| GET | `/v1/billing/invoices` | owner/admin | `{data: Invoice[]}`: the 24 most recent invoices, newest first. See "Payment method and invoices" |
| GET | `/v1/billing/usage` | admin | `?from&to` → AI usage by feature, by day and by member; also on self-hosted |
| POST | `/v1/billing/stripe/webhook` | Stripe | signature checked with `STRIPE_WEBHOOK_SECRET`; idempotent via `stripe_events` |

Stripe-specific routes answer `404 billing_disabled` without a Stripe account. `GET /v1/billing`
returns the current workspace entitlements, including `self_hosted` on instances without billing.

```ts
interface Billing {
  plan: "free" | "pro" | "premium" | "self_hosted"   // paid or complimentary (see "Complimentary plans")
  billing_enabled: boolean
  stripe_trial_days: number  // free trial days offered to the workspace, or 0 when unavailable
  status: "none" | "trialing" | "active" | "past_due" | "unpaid" | "canceled" | "incomplete" | "incomplete_expired" | "paused"
  interval: "month" | "year"
  seats: number            // billed seats in Stripe
  billed_seats: number     // current owners+admins+agents (what the next sync will set)
  current_period_end: string | null
  cancel_at_period_end: boolean
  limits: { max_mailboxes: number; max_members: number }   // 0 = unlimited
  usage: { mailboxes: number; members: number }
  ai: AIBalance
  prices: { pro_month: Price | null; pro_year: Price | null; ai_top_up: Price | null
    premium_month: Price | null; premium_year: Price | null }  // read from Stripe, cached; null when not configured
  plan_catalog?: Partial<Record<"free" | "pro" | "premium", {
    name?: string; description?: string; max_mailboxes: number; max_members: number; monthly_ai_usd: number
    import_files_per_message: number; import_message_bytes: number; import_bytes: number; collab_storage_bytes: number
  }>> // resolved values of customized plans
  subscription_plan: "pro" | "premium" | null  // what a paid Stripe subscription pays for; plan is the higher of it and complimentary
  collab_enabled: boolean  // the workspace has Collab now (plan.Entitlements.Collab)
  complimentary: { plan: "pro" | "premium"; until: string | null /* null: until changed */ } | null
                           // an instance admin's complimentary plan while it is in effect (see "Complimentary plans")
  auto_recharge: AutoRecharge | null   // null when billing is disabled
  payment_method: PaymentMethod | null // what top-ups and auto-recharge charge; null when none is saved
}
// Every *_usd value is US dollars, a number with up to 6 decimals.
interface AIBalance {
  unlimited: boolean         // self-hosted: no allowance, nothing refused
  monthly_usd: number        // the monthly AI usage allowance ($0.50 free; $10 × paid seats on pro; $15 × paid seats on premium)
  used_usd: number           // used of the allowance this period (with unlimited AI: all usage this period)
  purchased_usd: number      // AI usage bought and not yet spent; never expires, spent after the allowance
  remaining_usd: number      // what is left of the allowance + purchased_usd
  period_end: string         // the allowance resets at the start of each calendar month, UTC
}
interface AutoRecharge {
  enabled: boolean           // off by default
  threshold_usd: number      // recharge when the AI balance falls below it (default 5)
  amount_usd: number         // AI usage each recharge adds, 5..5000 (default 25)
  monthly_limit_usd: number  // most recharged per calendar month, UTC, 5..50000 (default 250)
  charged_this_month_usd: number  // recharged this month, paid or still being paid
  recharges_this_month: number
  low_at_usd: number         // an AI balance below this reads as running low (see below)
  last_recharge: { at: string; usd: number /* AI usage added */; amount: number; currency: string } | null  // amount charged, in minor units
  retry: { at: string; code: "card_declined" } | null  // a recharge the bank declined for now, tried again at `at`
  failure: { code: "card_declined" | "authentication_required" | "no_payment_method" | "payment_failed" | "unavailable"; at: string } | null
}
interface Price { id: string; unit_amount: number; currency: string; interval: "month" | "year" | null; usd?: number /* ai_top_up: the AI usage unit_amount buys (10) */ }
interface PaymentMethod { brand: string /* visa, mastercard, ... or a type: link, sepa_debit */; last4: string; exp_month?: number; exp_year?: number; wallet?: string /* apple_pay, google_pay, link */ }
interface TopUpResult { status: "paid" | "processing"; usd: number; billing: Billing }
interface Invoice {
  id: string; number: string; created: string
  total: number; currency: string          // minor units
  status: "paid" | "open" | "uncollectible"
  kind: "subscription" | "top_up" | "auto_recharge" | "other"
  description: string
  url: string        // Stripe's page for the invoice: view, download or pay it
  pdf_url: string
}
```

Stripe webhook events handled: `checkout.session.completed`, `checkout.session.async_payment_succeeded`,
`checkout.session.expired` (releases the matching unpaid subscription checkout reservation),
`customer.subscription.created`, `customer.subscription.updated`, `customer.subscription.deleted`,
`invoice.paid` (the subscription, and charges on the saved payment method: `metadata.charge_id`),
`invoice.payment_failed` (the subscription only), `customer.updated`, `payment_method.attached`,
`payment_method.detached`, `payment_method.updated` and `payment_method.automatically_updated` (they
refresh `payment_method`). Each change publishes `billing.updated` (agents visibility, data = `Billing`)
and is audit-logged (`billing.subscribed`, `billing.canceled`, `billing.plan_changed` (`{plan, from, ...}`, between
pro and premium), `billing.ai_top_up_purchased` (`{usd}`),
`billing.ai_recharged` (`{usd}`), `billing.auto_recharge_updated` (with the changed fields),
`billing.auto_recharge_failed` (with `reason`)).

The order list records Stripe subscription invoices, paid AI credit checkouts and direct Stripe
invoices, and reads domestic prepayments from their original orders. `charge.refunded` records full
and partial Stripe refunds. `refund.created`, `refund.updated` and `refund.failed` reconcile
admin-initiated refunds, and the billing worker also checks unresolved requests. In-app refunds apply
to Stripe invoices funded by a single matching subscription charge. They refund the original payment
and leave the Stripe subscription schedule and access in effect.

```ts
// GET /v1/billing/usage?from&to (RFC 3339 or YYYY-MM-DD; default this month, UTC; at most a year).
// A YYYY-MM-DD `to` includes that day; an RFC 3339 `to` is exclusive. The response `from`/`to` are RFC 3339 (`to` exclusive).
interface UsageReport {
  from: string; to: string; total_usd: number; total_calls: number
  by_feature: { feature: string; usd: number; calls: number }[]
  by_day: { date: string /* YYYY-MM-DD UTC */; usd: number; calls: number; by_feature: Record<string, number> /* usd */ }[] // days with usage only
  by_member: { user: UserRef | null /* null: widget agent, automations */; usd: number; calls: number }[]
  by_model: { model: string; usd: number; calls: number; input_tokens: number; output_tokens: number; source: "instance" | "own_key" }[] // one row per model and source
  own_key_calls: number // calls on the workspace's own provider key ($0 each)
}
// Every usd value is US dollars, a number with up to 6 decimals.
```

- Checkout returns to `APP_URL/settings/billing?checkout=success|canceled`, AI top-ups to
  `?top_up=success|canceled`. The plan changes when the webhook lands, not on the redirect:
  wait for `billing.updated` (or refetch `GET /v1/billing`).
- `billed_seats` changes with members; the Stripe quantity (`seats`) follows within seconds
  (debounced, prorated) and is reconciled hourly.
- Deleting a workspace cancels its subscription immediately.
- Mailbox OAuth connect past the limit redirects to `/settings/mailboxes?error=plan_limit`.

## AI top-ups

Any amount from $5 to $5,000 of AI usage, rounded to cents. Stripe charges on the product set by
`STRIPE_PRICE_AI_TOPUP`, which sets the rate. Its `unit_amount` buys `Price.usd` ($10).

- **With the saved payment method** (`POST /v1/billing/top-up`): the buyer is present, so the
  bank may ask them to confirm. The charge is an invoice (below), paid at once.
  `402 authentication_required` means the bank wants the buyer to confirm: the web app carries
  on in Stripe Checkout with the same amount. `402 card_declined`: nothing was charged and the
  invoice is voided. `409 payment_method_required` without a saved card.
- **In Stripe Checkout** (`POST /v1/billing/top-up/checkout`): a business purchase that saves
  the card. The AI usage is granted on `checkout.session.completed` (or
  `async_payment_succeeded`) when paid, from `metadata.micro_usd`, once per session.

### AI top-ups through EPay

The operator configures `settings.epay.top_up` in the EPay section of Platform Billing.
`cny_fen_per_usd` sets the fixed price per US dollar of AI usage in CNY fen. The `alipay` and
`wxpay` switches select the methods enabled by the merchant. EPay can offer AI top-ups without
a CNY plan price. The separate EPay `pay_type` setting selects the method for prepaid plans.

Owners and admins buy AI usage under **AI balance**. `GET /v1/billing/domestic` advertises
`ai_top_up: {cny_fen_per_usd, pay_types}` when available. `POST /v1/billing/domestic/top-up`
accepts `{pay_type, amount_usd_cents, expected_amount_fen}`. The server calculates the CNY price
from the active rate and rounds up to a whole fen. A changed price returns `409 top_up_price_changed`.
The workspace's order stores both amounts and the selected method. An identical pending checkout
can be resumed during its checkout window. The buyer can open a new checkout with another method
or after the window ends. A gateway-confirmed late payment still grants its recorded amount.

Settlement verifies the matching EPay merchant order, amount, method and transaction. It records
the payment and adds the purchased USD balance once in the same transaction, publishing
`billing.updated`. Subscription status and terms stay independent of credit purchases.

### Charges on the saved payment method

Top-ups paid with a saved card and auto-recharges are Stripe invoices that billing creates on the
customer (`collection_method: charge_automatically`, `auto_advance: false`, pending invoice
items excluded), with one line on the top-up product, then finalizes and pays with the saved
payment method. So every charge has an invoice with the customer's business details, and none
is a bare payment. The invoice metadata is `{workspace_id, kind: "top_up" | "auto_recharge",
charge_id, micro_usd}`; `charge_id` is the `ai_auto_recharges` row, and every Stripe request
for it carries an idempotency key derived from it, so a retried request or job never creates
or pays anything twice. The AI usage is granted with `plan.Grant(..., invoice id)` by
whichever sees the invoice paid first: the request or job that paid it, or `invoice.paid`.
An unpaid invoice is voided when the charge is given up, so nobody pays it later.

## Payment method and invoices

`Billing.payment_method` is the payment method charges use: the customer's default, else
the most recently saved one. Billing keeps only its brand, last four digits, expiry and
wallet, refreshed by the River job `billing.sync_payment_method`
(`jobs.SyncPaymentMethodArgs{workspace_id}`) after every completed Checkout and every
`customer.updated` or `payment_method.*` event, which includes the card networks' automatic
updates. The job also makes a saved card the customer's default when it has none.

`GET /v1/billing/invoices` lists the 24 most recent invoices from Stripe, newest first:
the subscription, top-ups and auto-recharges. Drafts and voided invoices (a declined charge)
are left out. The Customer Portal has the full history.

## Tax

opendesk Cloud is sold to businesses for business use (the terms at opendesk.sh/terms say
so, and that prices exclude taxes). Every Checkout that takes money (the subscription and
AI top-ups) requires the company's legal name and billing address and collects its tax ID.
They are saved on the Stripe customer, so they appear on every invoice. Tax is not computed at checkout:
prices carry `tax_behavior: exclusive`, and Stripe Tax stays off.

## Auto-recharge

Off by default. When on, a charged AI call that leaves the workspace's AI balance below
`threshold_usd` (default $5) queues the River job `billing.auto_recharge`
(`jobs.AutoRechargeArgs{workspace_id}`, unique per workspace, so one runs at a time). The job:

- does nothing when the balance is back at or above the threshold, or when the monthly limit
  has less than $5 left: recharges paid or pending this month (UTC) count against
  `monthly_limit_usd`. Near the limit a recharge adds only what the limit has left;
- charges `amount_usd` off-session as an invoice (see "Charges on the saved payment method")
  and grants it with `plan.Grant(..., "stripe_auto_recharge", invoice id)`;
- on a **soft decline** (insufficient funds, try again later, the issuer unavailable, a
  processing error) keeps auto-recharge on and tries the same invoice again after 1 hour, 6
  hours and 18 hours, on the payment method saved by then. `retry` says when. After the last try
  it fails as below.

Defaults: add $25 when the balance falls below $5, at most $250 a month. Each recharge must
bring the balance back above the threshold (`amount_usd > threshold_usd`) and fit the limit
(`monthly_limit_usd >= amount_usd`).

When a payment fails for good (card declined, authentication required, no saved payment method,
AI top-ups unavailable), the invoice is voided, auto-recharge turns itself off and records
`failure`; owners and admins get an `auto_recharge_failed` notification (emailed by their
notification preferences, on by default; `contracts/api.md` "Notification preferences and emails");
it is audit-logged and `billing.updated` is published. Turning it back on clears `failure`; if the
balance is already below the threshold, a recharge starts right away.

Turning it on needs a saved payment method: `409 payment_method_required` otherwise (the web app
offers "Add a payment method", which opens `POST /v1/billing/payment-method`). Top-up Checkouts
save the card (`setup_future_usage: off_session`), subscription Checkouts save it with the
subscription, and after any completed Checkout the saved card becomes the customer's default when it
has none.

Running low (auto-recharge off, or at its monthly limit):

- **low**: the AI balance falls below `low_at_usd` = the threshold, but never more than a fifth of
  the monthly allowance (at least $0.05); with auto-recharge on, `low_at_usd` is the threshold.
  Owners and admins get one `ai_balance_low` notification (`data {remaining_usd}`).
- **out**: the AI balance falls below $0.01 (`plan.MinBalance`, the smallest estimate of any call:
  no metered call can start; the widget agent goes silent). One `ai_balance_out` notification
  (`data {remaining_usd}`), emailed like any notification (on by default).
- Each is sent once a month at most; any grant (top-up, recharge) re-arms both.

Errors: `402 plan_limit` (`detail` names the limit), `402 ai_balance_empty` (the AI balance does not
cover the call's estimate, "Starting a call"), `404 billing_disabled`,
`409 already_subscribed` (checkout while on a paid plan: use the portal, or change plan), `409 no_billing_account`
(portal before any purchase), `422 interval_unavailable` (no yearly price),
`422 plan_unavailable` (no premium
price configured), `409 no_subscription` and `409 already_on_plan` (change plan),
`422 top_up_unavailable` (no AI top-up price configured), `409 payment_method_required` (turning
auto-recharge on, or a top-up with the saved card, without a saved payment method),
`402 card_declined` and `402 authentication_required` (a top-up with the saved card, see
"AI top-ups"), `422 recharge_too_small` (a recharge would not lift the balance above the
threshold), `422 monthly_limit_too_small` (the monthly limit is below one recharge),
`502 billing_unavailable` (Stripe unreachable).
The web app shows an upgrade prompt for both 402 codes.
