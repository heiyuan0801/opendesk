import { useInfiniteQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate, useSearch } from "@tanstack/react-router";
import { RefreshCw } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { ActionButton } from "@/components/ActionButton";
import { ErrorState } from "@/components/ErrorState";
import { KV, PageBody, PageHeader } from "@/components/layout";
import { LoadMore, Table, TableSkeleton, TD, TH, THead, TR } from "@/components/table";
import { Time } from "@/components/Time";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { CopyButton } from "@/components/ui/copy-button";
import { Dialog } from "@/components/ui/dialog";
import { EmptyState, GhostList } from "@/components/ui/empty";
import { Field, TextInput } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { toast } from "@/components/ui/toast";
import { errorMessage, isApiError } from "@/lib/api/client";
import { api } from "@/lib/api/endpoints";
import { ORDER_PROVIDERS, ORDER_STATUSES, type AdminOrder, type OrderStatus } from "@/lib/api/types";
import { orderAmount, refundAmountMinor } from "@/lib/orderAmounts";
import { q, qk } from "@/lib/queries";

const STATUS_TONE = {
  pending: "warn",
  paid: "ok",
  failed: "danger",
  expired: "neutral",
  partially_refunded: "blue",
  refunded: "blue",
  refund_pending: "warn",
} as const satisfies Record<OrderStatus, string>;

const REFUND_ERRORS = ["refund_unavailable", "refund_in_progress", "refund_amount_invalid", "refund_request_conflict", "stripe_refund_failed", "stripe_refund_unconfirmed", "order_missing"] as const;

export default function Orders() {
  const { t } = useTranslation(["orders", "common", "shell"]);
  const filters = useSearch({ from: "/shell/orders" });
  const navigate = useNavigate({ from: "/orders" });
  const list = useInfiniteQuery(q.orders(filters));
  const rows = list.data?.pages.flatMap((page) => page.data) ?? [];
  const [selected, setSelected] = useState<AdminOrder | null>(null);

  return (
    <>
      <PageHeader title={t("shell:titles.orders")} actions={
        <Button variant="ghost" size="xs" icon={<RefreshCw />} disabled={list.isFetching} onClick={() => void list.refetch()}>
          {t("refresh")}
        </Button>
      } />
      <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-line-soft px-4 py-2 md:px-6">
        <div className="w-44">
          <Select size="sm" value={filters.provider ?? "all"} aria-label={t("col.provider")}
            onChange={(provider) => void navigate({ search: (previous) => ({ ...previous, provider: provider === "all" ? undefined : provider }), replace: true })}
            options={[{ value: "all", label: t("allProviders") }, ...ORDER_PROVIDERS.map((provider) => ({ value: provider, label: t(`provider.${provider}`) }))]}
          />
        </div>
        <div className="w-44">
          <Select size="sm" value={filters.status ?? "all"} aria-label={t("col.status")}
            onChange={(status) => void navigate({ search: (previous) => ({ ...previous, status: status === "all" ? undefined : status }), replace: true })}
            options={[{ value: "all", label: t("allStatuses") }, ...ORDER_STATUSES.map((status) => ({ value: status, label: t(`status.${status}`) }))]}
          />
        </div>
      </div>
      <PageBody>
        {list.isPending ? <TableSkeleton cols={8} /> : list.isError && !rows.length ? (
          <ErrorState error={list.error} onRetry={() => void list.refetch()} />
        ) : rows.length === 0 ? (
          <EmptyState ghost={<GhostList />} title={t("emptyTitle")} description={t(filters.provider || filters.status ? "emptyFiltered" : "emptyDescription")} />
        ) : (
          <>
            <Table>
              <THead>
                <TH>{t("col.order")}</TH>
                <TH>{t("col.workspace")}</TH>
                <TH>{t("col.provider")}</TH>
                <TH>{t("col.status")}</TH>
                <TH align="right">{t("col.amount")}</TH>
                <TH align="right">{t("col.refunded")}</TH>
                <TH>{t("col.created")}</TH>
                <TH><span className="sr-only">{t("col.actions")}</span></TH>
              </THead>
              <tbody>
                {rows.map((order) => (
                  <TR key={order.id}>
                    <TD>
                      <div className="flex items-center gap-1">
                        <span className="mono block max-w-40 truncate text-fg" title={order.id}>{order.id}</span>
                        <CopyButton value={order.id} label={t("copyOrderID")} />
                      </div>
                      {order.provider_reference && <span className="mono block max-w-44 truncate pb-1 text-[11px] text-fg-3" title={order.provider_reference}>{order.provider_reference}</span>}
                    </TD>
                    <TD>
                      <Link to="/workspaces/$id" params={{ id: order.workspace.id }} className="block max-w-44 truncate font-medium hover:underline" title={order.workspace.name || order.workspace.id}>
                        {order.workspace.name || order.workspace.id}
                      </Link>
                    </TD>
                    <TD className="whitespace-nowrap">
                      <span className="block">
                        {t(`provider.${order.provider}`)}{order.pay_type && ` · ${t(order.pay_type === "wxpay" ? "provider.wechat_pay" : "provider.alipay")}`}
                      </span>
                      <span className="block text-[11px] text-fg-3">{t(`kind.${order.kind}`)}</span>
                    </TD>
                    <TD><Badge tone={STATUS_TONE[order.status]}>{t(`status.${order.status}`)}</Badge></TD>
                    <TD align="right" mono className="whitespace-nowrap">
                      {orderAmount(order.amount_minor, order)}
                      {order.ai_usd !== undefined && (
                        <span className="block text-[11px] text-fg-3">{t("aiUsage", { amount: orderAmount(Math.round(order.ai_usd * 100), { currency: "USD", provider: "epay" }) })}</span>
                      )}
                    </TD>
                    <TD align="right" mono className="whitespace-nowrap text-fg-3">{orderAmount(order.refunded_minor, order)}</TD>
                    <TD className="whitespace-nowrap text-fg-3"><Time iso={order.created_at} /></TD>
                    <TD align="right" className="whitespace-nowrap">
                      {order.refundable && order.provider === "stripe" && order.amount_minor > order.refunded_minor && (
                        <ActionButton perm="admins.manage" size="xs" disabled={list.isRefetching} onClick={() => setSelected(order)}>
                          {t("refund.open")}
                        </ActionButton>
                      )}
                    </TD>
                  </TR>
                ))}
              </tbody>
            </Table>
            {list.isError && <ErrorState compact error={list.error} onRetry={() => void list.refetch()} />}
            <LoadMore hasMore={list.hasNextPage} loading={list.isFetchingNextPage} onLoad={() => void list.fetchNextPage()} shown={rows.length} />
          </>
        )}
      </PageBody>
      {selected && <RefundDialog order={selected} onClose={() => setSelected(null)} />}
    </>
  );
}

function RefundDialog({ order, onClose }: { order: AdminOrder; onClose: () => void }) {
  const { t } = useTranslation(["orders", "common"]);
  const qc = useQueryClient();
  const [mode, setMode] = useState<"full" | "partial">("full");
  const [amount, setAmount] = useState("");
  const [requestId] = useState(() => crypto.randomUUID());
  const remaining = order.amount_minor - order.refunded_minor;
  const maximum = orderAmount(remaining, order);
  const minor = mode === "full" ? remaining : refundAmountMinor(amount, order);
  const valid = minor !== null && minor > 0 && minor <= remaining;
  const refund = useMutation({
    mutationFn: (amount_minor: number) => api.orders.refund(order.id, { amount_minor, request_id: requestId }),
    onSuccess: (updated) => {
      void qc.invalidateQueries({ queryKey: qk.orders });
      void qc.invalidateQueries({ queryKey: qk.audit });
      if (updated.status === "refund_pending") toast.success(t("refund.pending"));
      else toast.success(t("refund.completed"));
      onClose();
    },
  });

  // A retry repeats the exact same request after a possible network failure.
  const locked = refund.isPending || refund.isError;
  const errorKey = REFUND_ERRORS.find((code) => isApiError(refund.error, code));
  const close = () => {
    if (refund.isPending) return;
    if (refund.isError) void qc.invalidateQueries({ queryKey: qk.orders });
    onClose();
  };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) close(); }}
      title={t("refund.title")} description={t("refund.description")}
      footer={(
        <>
          <Button variant="ghost" disabled={refund.isPending} onClick={close}>{t("common:actions.cancel")}</Button>
          <Button type="submit" form="order-refund" variant="danger-solid" loading={refund.isPending} disabled={!valid}>
            {valid ? t("refund.confirm", { amount: orderAmount(minor, order) }) : t("refund.open")}
          </Button>
        </>
      )}
    >
      <form id="order-refund" className="flex flex-col gap-4 pb-2" onSubmit={(event) => {
        event.preventDefault();
        if (valid && !refund.isPending) refund.mutate(minor);
      }}>
        <KV items={[
          [t("col.order"), <span className="mono break-all">{order.id}</span>],
          [t("col.workspace"), order.workspace.name || order.workspace.id],
          [t("refund.available"), <span className="mono tabular-nums">{maximum}</span>],
        ]} />
        <Field label={t("refund.mode")}>
          {({ id }) => (
            <Select id={id} value={mode} onChange={setMode} disabled={locked}
              options={[{ value: "full", label: t("refund.full") }, { value: "partial", label: t("refund.partial") }]} />
          )}
        </Field>
        {mode === "partial" && (
          <Field label={t("refund.input", { currency: order.currency.toUpperCase() })} hint={t("refund.max", { amount: maximum })}
            error={amount.trim() && !valid ? t("refund.invalid", { amount: maximum }) : undefined}>
            {(field) => <TextInput {...field} inputMode="decimal" autoComplete="off" className="mono" value={amount} onChange={(event) => setAmount(event.target.value)} disabled={locked} />}
          </Field>
        )}
        {refund.isError && <p role="alert" className="text-xs text-danger-fg">{errorKey ? t(`refund.errors.${errorKey}`) : errorMessage(refund.error)}</p>}
      </form>
    </Dialog>
  );
}
