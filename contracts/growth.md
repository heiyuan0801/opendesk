# Campaigns and referrals

Instance super admins manage campaigns in `/admin/campaigns`. A campaign has a schedule, an enable switch, a referral commission in basis points and an optional Stripe `promo_` ID. It has a direct sign-up link for marketing. Workspace owners and admins can create their own links under **Settings → Plan and billing**. Each workspace gets one link per campaign.

The active campaign's terms are captured when a new account registers from its link, including OAuth registration. The attribution applies to the first workspace the account creates. An existing account and an account using a workspace membership invitation keep their ordinary sign-in and invitation flow. Inactive or invalid links still allow ordinary registration when registration is open.

Stripe Checkout applies a configured promotion to the attributed workspace while the campaign is active and before a qualified purchase. A verified successful subscription Checkout consumes that automatic promotion, including a zero-dollar Checkout. Commission still requires a positive payment. The promotion is a Stripe object and follows the restrictions set in Stripe. Domestic payments participate in paid conversion and referral commission accounting. The automatic promotion applies to Stripe Checkout.

A qualified conversion is the first confirmed subscription payment with a positive amount for the attributed workspace. Commission is calculated and stored in the actual payment currency's minor units, rounded down. Direct campaign links count conversions with no recipient commission. A transaction records the payment and commission together. Provider and payment ID are unique, and each workspace can convert once. Refund processing can reverse a commission and retains its original entry. Stripe full refunds use `charge.refunded` and the invoice payment API. The ledger tracks commissions for reconciliation and exposes earned and reversed totals by currency.

The account app reads `GET /v1/referrals` and creates a link with `POST /v1/referrals/{campaignId}/link`. The instance admin API uses `GET` and `POST /v1/admin/campaigns` and `PUT /v1/admin/campaigns/{id}`. The Workspace controller reads only the caller's campaign links and amounts. Campaign changes use the instance audit log.

## Plan redemption codes

Instance super admins generate codes in **Campaigns → Plan redemption codes** with a Pro or Premium plan, a duration in days, a maximum number of claims and an optional claim deadline. They can copy either the code or its registration link (`/register?redeem=<code>`), see the number of claims and toggle availability.

An eligible new account reserves one claim in its registration transaction. The sign-up page pre-fills the code from the link and also accepts manual entry. Password registration sends `redemption_code` in `POST /v1/auth/register`. OAuth starts with `redeem` on `/v1/auth/oauth/{provider}/start` and carries the code through protected state. Claims require billing and remain subject to the normal signup and invitation rules. An unavailable code returns `plan_redemption_invalid` or `plan_redemption_unavailable`. The user can clear it and continue signing up.

The new account's first self-created workspace receives the complimentary plan. Its term starts when that workspace is created. The claim limit is enforced alongside account creation and the terms already claimed survive a later disable or expiry. Issuing or redeeming a code creates no order, renewal or payment. See contracts/billing.md for plan precedence.
