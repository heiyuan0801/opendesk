import { useMutation } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { Section } from "@/components/layout";
import { QrCode } from "@/components/settings/QrCode";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { toast } from "@/components/ui/toast";
import { api } from "@/lib/api/endpoints";
import type { Billing, DomesticOrder, DomesticPayments, DomesticProvider, PaidPlan } from "@/lib/api/types";
import { useDomesticOrderActions, useFmt } from "./hooks";
import { awaitingDomesticPayment, domesticOrderStatus, formatMoney, withinCheckoutWindow } from "./model";

export function DomesticPaymentSection({ billing, workspace, data }: { billing: Billing; workspace: string; data: DomesticPayments }) {
  const { t } = useTranslation("billing");
  const fmt = useFmt();
  const { selected, setSelected, recordOrder, check } = useDomesticOrderActions(workspace);
  const create = useMutation({
    mutationFn: (args: { provider: DomesticProvider; plan: PaidPlan; interval: "month" | "year" }) =>
      api.billing.domesticCreate(workspace, args),
    onSuccess: recordOrder,
    onError: (error) => toast.error(error, t("domestic.providerUnavailable")),
  });
  if (!data.providers.length || !data.offers.length) return null;

  const planName = (plan: PaidPlan) => billing.plan_catalog?.[plan]?.name || t(`plans.${plan}`);
  const providerName = (provider: DomesticProvider) => t(`domestic.${provider}`);
  const orders = data.orders.filter((order) => order.kind !== "top_up");
  const order = orders.find((row) => row.id === selected) ?? orders.find(awaitingDomesticPayment);
  const stripeActive = Boolean(billing.subscription_plan);
  const pending = orders.some(awaitingDomesticPayment);
  const offers = data.offers.map((offer) => (
    <div key={`${offer.plan}:${offer.interval}`} className="flex flex-wrap items-center gap-2 border-t border-line-soft px-5 py-3.5">
      <div className="min-w-0 flex-1">
        <div className="text-[13px] font-medium">
          {planName(offer.plan)} · {offer.interval === "month" ? t("upgrade.monthly") : t("upgrade.yearly")}
        </div>
        <div className="text-[12px] text-fg-3">{formatMoney(offer.amount_fen, "cny", fmt.locale)}</div>
      </div>
      {data.providers.map((provider) => (
        <Button key={provider} disabled={create.isPending || stripeActive || pending || data.terms.some((term) => term.plan !== offer.plan)}
          onClick={() => create.mutate({ provider, plan: offer.plan, interval: offer.interval })}>
          {providerName(provider)}
        </Button>
      ))}
    </div>
  ));

  return (
    <Section title={t("domestic.title")} description={t("domestic.description")} flush>
      {stripeActive && <p className="px-5 py-2 text-[12px] text-fg-3">{t("domestic.stripeActive")}</p>}
      {data.terms.map((term) => (
        <p key={term.plan} className="px-5 py-2 text-[12px] text-fg-3">
          {t("domestic.term", { plan: planName(term.plan), date: fmt.date(term.expires_at) })}
        </p>
      ))}
      {offers}
      {order && (
        <DomesticCheckout order={order} label={`${providerName(order.provider)} · ${formatMoney(order.amount_fen, "cny", fmt.locale)}`}
          checking={check.isPending} onCheck={() => check.mutate(order.id)} />
      )}
      {orders.length > 0 && (
        <div className="divide-y divide-line-soft border-t border-line-soft">
          {orders.slice(0, 5).map((row) => (
            <div key={row.id} className="flex flex-wrap items-center gap-2 px-5 py-2.5 text-[12px]">
              <span className="min-w-0 flex-1 text-fg-3">
                {planName(row.plan)} · {providerName(row.provider)} · {formatMoney(row.amount_fen, "cny", fmt.locale)}
              </span>
              <Button variant="ghost" onClick={() => setSelected(row.id)}>{t(domesticOrderStatus(row))}</Button>
            </div>
          ))}
        </div>
      )}
    </Section>
  );
}

export function DomesticCheckout({ order, label, checking, onCheck }: { order: DomesticOrder; label: string; checking: boolean; onCheck: () => void }) {
  const { t } = useTranslation("billing");
  const method = order.kind === "top_up" ? t(`domesticTopUp.${order.pay_type}`) : null;
  const scanHint = method ? t("domesticTopUp.scan", { method }) : t(order.provider === "epay" ? "domestic.scanEPay" : "domestic.scan");
  const openLabel = method ? t("domesticTopUp.open", { method }) : t(order.provider === "epay" ? "domestic.openEPay" : "domestic.openAlipay");
  const awaiting = awaitingDomesticPayment(order);
  const checkoutURL = awaiting && (order.kind !== "top_up" || withinCheckoutWindow(order)) ? order.checkout_url : undefined;
  return (
    <div className="flex flex-col items-start gap-3 border-t border-line-soft bg-sunken/50 px-5 py-3.5" aria-live="polite">
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-[13px] font-medium">{label}</span>
        <Badge tone={order.paid_at ? "green" : "neutral"}>{t(domesticOrderStatus(order))}</Badge>
      </div>
      {checkoutURL && (order.checkout_mode === "qr" || order.provider === "wechat_pay" ? (
        <>
          <QrCode value={checkoutURL} label={scanHint} />
          <p className="text-[12px] text-fg-3">{scanHint}</p>
        </>
      ) : (
        <Button asChild variant="primary">
          <a href={checkoutURL} target="_blank" rel="noreferrer">{openLabel}</a>
        </Button>
      ))}
      {order.kind === "top_up" && awaiting && !withinCheckoutWindow(order) && (
        <p className="text-[12px] text-fg-3">{t("domesticTopUp.checkLater")}</p>
      )}
      {!order.paid_at && !order.closed_at && (
        <Button loading={checking} onClick={onCheck}>{t("domestic.check")}</Button>
      )}
    </div>
  );
}
