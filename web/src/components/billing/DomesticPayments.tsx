import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Section } from "@/components/layout";
import { QrCode } from "@/components/settings/QrCode";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { toast } from "@/components/ui/toast";
import { api } from "@/lib/api/endpoints";
import type { Billing, DomesticOrder, DomesticPayments, DomesticProvider, PaidPlan } from "@/lib/api/types";
import { qk } from "@/lib/queries";
import { useSession } from "@/lib/session";
import { useCanManageBilling, useFmt } from "./hooks";
import { formatMoney } from "./model";

export function DomesticPaymentSection({ billing }: { billing: Billing }) {
  const workspace = useSession((s) => s.workspaceId);
  const canManage = useCanManageBilling();
  if (!canManage || !workspace || !billing.billing_enabled) return null;
  return <DomesticPaymentsPanel key={workspace} workspace={workspace} billing={billing} />;
}

function DomesticPaymentsPanel({ billing, workspace }: { billing: Billing; workspace: string }) {
  const { t } = useTranslation("billing");
  const fmt = useFmt();
  const qc = useQueryClient();
  const [selected, setSelected] = useState<string>();
  const queryKey = ["billing-domestic", workspace] as const;
  const { data } = useQuery({
    queryKey,
    queryFn: () => api.billing.domestic(workspace),
    refetchInterval: (query) => query.state.data?.orders.some(awaitingPayment) ? 5_000 : false,
    refetchIntervalInBackground: true,
  });
  const lastPayment = data?.orders.find((order) => order.paid_at)?.paid_at;
  useEffect(() => {
    if (lastPayment) void qc.invalidateQueries({ queryKey: qk.billing });
  }, [lastPayment, qc]);

  const recordOrder = (order: DomesticOrder) => {
    setSelected(order.id);
    qc.setQueryData<DomesticPayments>(queryKey, (old) => old && ({
      ...old, orders: [order, ...old.orders.filter((row) => row.id !== order.id)],
    }));
    void qc.invalidateQueries({ queryKey });
    void qc.invalidateQueries({ queryKey: qk.billing });
  };
  const create = useMutation({
    mutationFn: (args: { provider: DomesticProvider; plan: PaidPlan; interval: "month" | "year" }) =>
      api.billing.domesticCreate(workspace, args),
    onSuccess: recordOrder,
    onError: (error) => toast.error(error, t("domestic.providerUnavailable")),
  });
  const check = useMutation({
    mutationFn: (id: string) => api.billing.domesticCheck(workspace, id),
    onSuccess: recordOrder,
    onError: (error) => toast.error(error, t("domestic.providerUnavailable")),
  });
  if (!data?.providers.length || !data.offers.length) return null;

  const planName = (plan: PaidPlan) => billing.plan_catalog?.[plan]?.name || t(`plans.${plan}`);
  const providerName = (provider: DomesticProvider) => t(`domestic.${provider}`);
  const order = data.orders.find((row) => row.id === selected) ?? data.orders.find(awaitingPayment);
  const stripeActive = Boolean(billing.subscription_plan);
  const pending = data.orders.some(awaitingPayment);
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
        <div className="flex flex-col items-start gap-3 border-t border-line-soft bg-sunken/50 px-5 py-3.5" aria-live="polite">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-[13px] font-medium">{providerName(order.provider)} · {formatMoney(order.amount_fen, "cny", fmt.locale)}</span>
            <Badge tone={order.paid_at ? "green" : "neutral"}>{orderStatus(order, t)}</Badge>
          </div>
          {awaitingPayment(order) && order.checkout_url && (
            order.provider === "wechat_pay" ? (
              <>
                <QrCode value={order.checkout_url} label={t("domestic.scan")} />
                <p className="text-[12px] text-fg-3">{t("domestic.scan")}</p>
              </>
            ) : (
              <Button asChild variant="primary">
                <a href={order.checkout_url} target="_blank" rel="noreferrer">{t("domestic.openAlipay")}</a>
              </Button>
            )
          )}
          {!order.paid_at && !order.closed_at && (
            <Button loading={check.isPending} onClick={() => check.mutate(order.id)}>{t("domestic.check")}</Button>
          )}
        </div>
      )}
      {data.orders.length > 0 && (
        <div className="divide-y divide-line-soft border-t border-line-soft">
          {data.orders.slice(0, 5).map((row) => (
            <div key={row.id} className="flex flex-wrap items-center gap-2 px-5 py-2.5 text-[12px]">
              <span className="min-w-0 flex-1 text-fg-3">
                {planName(row.plan)} · {providerName(row.provider)} · {formatMoney(row.amount_fen, "cny", fmt.locale)}
              </span>
              <Button variant="ghost" onClick={() => setSelected(row.id)}>{orderStatus(row, t)}</Button>
            </div>
          ))}
        </div>
      )}
    </Section>
  );
}

function awaitingPayment(order: DomesticOrder) {
  return !order.paid_at && !order.closed_at && Date.parse(order.expires_at) > Date.now();
}

function orderStatus(order: DomesticOrder, t: ReturnType<typeof useTranslation<"billing">>["t"]) {
  if (order.paid_at) return t("domestic.paid");
  return awaitingPayment(order) ? t("domestic.pending") : t("domestic.expired");
}
