// Settings > Plan and billing > Premium (contracts/billing.md "Plans"): Pro with more room.
// Subscribe opens Stripe Checkout; a subscription switches between Pro and Premium in place, prorated.

import { Check, Gem } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Section } from "@/components/layout";
import { Button } from "@/components/ui/button";
import { useConfirm } from "@/components/ui/confirm";
import { Segmented } from "@/components/ui/tabs";
import { IconTile } from "@/components/settings2/bits";
import type { Billing } from "@/lib/api/types";
import { cn } from "@/lib/cn";
import { bytes } from "@/lib/format";
import { tone } from "@/lib/tones";
import { useCanManageBilling, useChangePlan, useCheckout, useFmt } from "./hooks";
import { canSubscribe, formatMoney, formatPrice, isComplimentary, planPrice, subscriptionPlan, yearlySavings } from "./model";

const BENEFITS = ["ai", "collab", "imports", "pro"] as const;

export function PremiumPlan({ b }: { b: Billing }) {
  const { t } = useTranslation("billing");
  const fmt = useFmt();
  const canManage = useCanManageBilling();
  const confirm = useConfirm();
  const checkout = useCheckout("premium");
  const trialDays = b.stripe_trial_days ?? 0;
  const startingTrial = checkout.isPending && typeof checkout.variables === "object";
  const change = useChangePlan();
  const month = b.prices.premium_month;
  const year = b.prices.premium_year;
  const [interval, setBillingInterval] = useState<"month" | "year">(month || !year ? "month" : "year");
  const price = interval === "year" ? year : month;
  const save = yearlySavings(month, year);
  const seats = Math.max(1, b.billed_seats);
  const onPremium = b.plan === "premium";
  // The complimentary plan and its end are on the plan card above.
  const gift = onPremium && isComplimentary(b);
  // Under complimentary Premium the subscription may pay for either plan: no switch is offered then.
  const paying = subscriptionPlan(b);
  const subscribe = canManage && canSubscribe(b);
  const switchPrice = planPrice(b, "premium", b.interval);
  // The price wherever Premium is still to buy, also on complimentary Premium that ends; a Pro
  // subscription switches at its own interval.
  const shownInterval = paying === "pro" ? b.interval : interval;
  const shown = paying === "pro" ? switchPrice : !onPremium || subscribe ? price : null;
  const offer = b.plan_catalog?.premium;
  const customPaidPlans = !!(b.plan_catalog?.pro || offer);
  const premiumName = offer?.name ?? t("plans.premium");
  const proName = b.plan_catalog?.pro?.name ?? t("plans.pro");
  const subscribeLabel = offer ? t("catalog.subscribe", { plan: premiumName }) : t(interval === "year" ? "premium.subscribeYearly" : "premium.subscribe");
  const switchLabel = customPaidPlans ? t("catalog.switch", { plan: premiumName }) : t("premium.switch");
  const switchToProLabel = customPaidPlans ? t("catalog.switch", { plan: proName }) : t("premium.switchToPro");
  const mailboxLimit = offer?.max_mailboxes ? t("catalog.mailboxes", { count: offer.max_mailboxes }) : t("upgrade.benefit.mailboxes");
  const memberLimit = offer?.max_members ? t("catalog.members", { count: offer.max_members }) : t("upgrade.benefit.members");
  const benefits = {
    ai: offer ? t("catalog.ai", { amount: fmt.usd(offer.monthly_ai_usd, { precise: true }) }) : t("premium.benefit.ai"),
    collab: offer ? t("catalog.collabStorage", { limit: offer.collab_storage_bytes ? bytes(offer.collab_storage_bytes) : t("limits.unlimited") }) : t("premium.benefit.collab"),
    imports: offer ? t("catalog.importStorage", { limit: offer.import_bytes ? bytes(offer.import_bytes) : t("limits.unlimited") }) : t("premium.benefit.imports"),
    pro: customPaidPlans ? `${mailboxLimit} · ${memberLimit}` : t("premium.benefit.pro"),
  };

  const switchToPremium = () =>
    confirm.show(
      switchPrice ? t("premium.switchBody", { price: formatPrice(switchPrice, fmt.locale), count: b.seats }) : t("premium.switchBodyNoPrice"),
      () => change.mutateAsync("premium"),
      { title: customPaidPlans ? t("catalog.switchTitle", { plan: premiumName }) : t("premium.switchTitle"), confirmLabel: switchLabel },
    );
  const switchToPro = () =>
    confirm.show(customPaidPlans ? t("toast.switchedBody") : t("premium.switchProBody"), () => change.mutateAsync("pro"), {
      title: customPaidPlans ? t("catalog.switchTitle", { plan: proName }) : t("premium.switchProTitle"),
      confirmLabel: switchToProLabel,
    });

  return (
    <Section title={offer?.name ?? t("premium.title")} description={customPaidPlans ? offer?.description : t("premium.description")} flush>
      <div className="grid gap-0 sm:grid-cols-[1fr_auto]">
        <div className="px-5 py-4">
          <div className="flex items-start gap-3.5">
            <IconTile tone="indigo" className="mt-0.5 size-10 rounded-lg [&_svg]:size-[18px]">
              <Gem strokeWidth={1.75} />
            </IconTile>
            <div className="min-w-0">
              {shown ? (
                <>
                  <div className="flex items-baseline gap-1.5">
                    <span className="text-[28px] font-semibold leading-none tracking-[-0.03em] tabular-nums">{formatPrice(shown, fmt.locale)}</span>
                    <span className="text-[12.5px] text-fg-3">
                      {t("upgrade.perSeat")} {shownInterval === "year" ? t("upgrade.perYear") : t("upgrade.perMonth")}
                    </span>
                  </div>
                  {paying !== "pro" && (
                    <p className="mono mt-2 text-[11.5px] text-fg-4">
                      {t("upgrade.estimate", {
                        count: seats,
                        total: formatMoney(shown.unit_amount * seats, shown.currency, fmt.locale),
                        per: shownInterval === "year" ? t("upgrade.perYear") : t("upgrade.perMonth"),
                      })}
                    </p>
                  )}
                </>
              ) : (
                onPremium && (
                  <>
                    <div className="label-caps">{t("premium.current")}</div>
                    <div className="mt-1 text-[15px] font-semibold tracking-[-0.01em]">{premiumName}</div>
                  </>
                )
              )}
            </div>
          </div>

          {subscribe && month && year && (
            <Segmented
              className="mt-4"
              value={interval}
              onChange={setBillingInterval}
              options={[
                { value: "month", label: t("upgrade.monthly") },
                {
                  value: "year",
                  label: (
                    <span className="flex items-center gap-1.5">
                      {t("upgrade.yearly")}
                      {save && <span className={cn("mono rounded-xs px-1 text-[10.5px] font-normal", tone.green.chip)}>{t("upgrade.save", { pct: save })}</span>}
                    </span>
                  ),
                },
              ]}
            />
          )}

          {canManage && (subscribe || paying) && (
            <div className="mt-4 flex flex-wrap items-center gap-3">
              {subscribe &&
                (price ? (
                  <Button variant={gift ? "secondary" : "primary"} loading={checkout.isPending && !startingTrial} disabled={checkout.isPending} onClick={() => checkout.mutate(interval)}>
                    {checkout.isPending && !startingTrial ? t("upgrade.redirecting") : subscribeLabel}
                  </Button>
                ) : (
                  <span className="text-[12.5px] text-fg-3">{offer ? t("catalog.unavailable", { plan: premiumName }) : t("premium.unavailable")}</span>
                ))}
              {subscribe && price && trialDays > 0 && (
                <Button loading={startingTrial} disabled={checkout.isPending} onClick={() => checkout.mutate({ trial: true, interval })}>
                  {startingTrial ? t("upgrade.redirecting") : t("trial.start", { count: trialDays })}
                </Button>
              )}
              {paying === "pro" &&
                (switchPrice ? (
                  <Button variant="primary" loading={change.isPending} onClick={switchToPremium}>
                    {switchLabel}
                  </Button>
                ) : (
                  <span className="text-[12.5px] text-fg-3">{offer ? t("catalog.unavailable", { plan: premiumName }) : t("premium.unavailable")}</span>
                ))}
              {paying === "premium" && (
                <Button loading={change.isPending} onClick={switchToPro}>
                  {switchToProLabel}
                </Button>
              )}
              {subscribe && price && <span className="text-[11.5px] text-fg-4">{t("upgrade.secure")}</span>}
            </div>
          )}
          {subscribe && price && trialDays > 0 && <p className="mt-2 text-[11.5px] text-fg-4">{t("trial.terms")}</p>}
          {!canManage && !onPremium && <p className="mt-3 text-[12.5px] text-fg-3">{t("plan.readOnly")}</p>}
        </div>
        <ul className="flex flex-col justify-center gap-2.5 border-t border-line-soft bg-sunken/50 px-5 py-4 sm:border-l sm:border-t-0 sm:pr-8">
          {BENEFITS.map((k) => (
            <li key={k} className="flex items-center gap-2.5 text-[12.5px] text-fg-2">
              <span className={cn("flex size-4 shrink-0 items-center justify-center rounded-xs", tone.green.chip)} aria-hidden>
                <Check className="size-2.5" strokeWidth={3} />
              </span>
              {benefits[k]}
            </li>
          ))}
        </ul>
      </div>
    </Section>
  );
}
