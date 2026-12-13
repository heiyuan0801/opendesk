import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Button } from "@/components/ui/button";
import { TextInput } from "@/components/ui/input";
import { toast } from "@/components/ui/toast";
import { isApiError } from "@/lib/api/client";
import { api } from "@/lib/api/endpoints";
import type { DomesticPayments, DomesticTopUpInput } from "@/lib/api/types";
import { qk } from "@/lib/queries";
import { DomesticCheckout } from "./DomesticPayments";
import { useDomesticOrderActions, useFmt } from "./hooks";
import { awaitingDomesticPayment, DEFAULT_TOP_UP_USD, domesticOrderStatus, formatMoney, MAX_TOP_UP_USD, MIN_TOP_UP_USD, parseTopUpUSDCents } from "./model";

export function EPayTopUpPanel({ workspace, data }: { workspace: string; data: DomesticPayments }) {
  const { t } = useTranslation("billing");
  const fmt = useFmt();
  const qc = useQueryClient();
  const { selected, setSelected, recordOrder, check } = useDomesticOrderActions(workspace);
  const [amount, setAmount] = useState(String(DEFAULT_TOP_UP_USD));
  const offer = data.ai_top_up;
  const usdCents = parseTopUpUSDCents(amount, fmt.locale);
  const fen = offer && usdCents ? Math.ceil(usdCents * offer.cny_fen_per_usd / 100) : 0;
  const create = useMutation({
    mutationFn: (order: DomesticTopUpInput) => api.billing.domesticTopUp(workspace, order),
    onSuccess: recordOrder,
    onError: (error) => {
      if (isApiError(error, "top_up_price_changed")) {
        void qc.invalidateQueries({ queryKey: qk.billingDomestic(workspace) });
        toast.error(t("domesticTopUp.priceChanged"));
      } else {
        toast.error(error, t("domestic.providerUnavailable"));
      }
    },
  });
  const orders = data.orders.filter((order) => order.kind === "top_up");
  if (!offer && !orders.length) return null;

  const money = (value: number) => formatMoney(value, "CNY", fmt.locale);
  const usage = (value: number) => fmt.usd(value, { trim: true });
  const quote = (price: number, credit: number) => t("domesticTopUp.quote", { price: money(price), usd: usage(credit) });
  const label = (order: (typeof orders)[number]) => `${t(`domesticTopUp.${order.pay_type}`)} · ${quote(order.amount_fen, order.ai_usd)}`;
  const order = orders.find((row) => row.id === selected) ?? orders.find(awaitingDomesticPayment);
  const invalid = amount.trim() !== "" && !usdCents;

  return (
    <div className="border-t border-line-soft">
      <div className="bg-sunken/50 px-5 py-3.5">
        <div className="text-[13px] font-medium">{t("domesticTopUp.title")}</div>
        {offer && (
          <>
            <div className="mt-2.5 flex flex-wrap items-center gap-2">
              <TextInput inputSize="sm" inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)}
                leading={<span className="text-fg-4">$</span>} aria-label={t("topUp.amount")}
                invalid={invalid} disabled={create.isPending} className="w-[112px] tabular-nums" />
              {offer.pay_types.map((method) => (
                <Button key={method} disabled={!fen || create.isPending} loading={create.isPending && create.variables?.pay_type === method}
                  onClick={() => create.mutate({ pay_type: method, amount_usd_cents: usdCents, expected_amount_fen: fen })}>
                  {t("domesticTopUp.pay", { method: t(`domesticTopUp.${method}`) })}
                </Button>
              ))}
            </div>
            <p className={invalid ? "mt-2 text-[12px] text-danger-fg" : "mt-2 text-[12px] text-fg-3"} aria-live="polite">
              {fen ? quote(fen, usdCents / 100) : t("topUp.range", { min: usage(MIN_TOP_UP_USD), max: usage(MAX_TOP_UP_USD) })}
            </p>
          </>
        )}
      </div>
      {order && <DomesticCheckout order={order} label={label(order)} checking={check.isPending} onCheck={() => check.mutate(order.id)} />}
      {orders.length > 0 && (
        <div className="divide-y divide-line-soft border-t border-line-soft">
          {orders.slice(0, 5).map((row) => (
            <div key={row.id} className="flex flex-wrap items-center gap-2 px-5 py-2.5 text-[12px]">
              <span className="min-w-0 flex-1 text-fg-3">{label(row)}</span>
              <Button variant="ghost" onClick={() => setSelected(row.id)}>{t(domesticOrderStatus(row))}</Button>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
