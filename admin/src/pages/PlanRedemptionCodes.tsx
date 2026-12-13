import { useInfiniteQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { Copy, Link2, Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { ErrorState } from "@/components/ErrorState";
import { Section } from "@/components/layout";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Field, TextInput } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { toast } from "@/components/ui/toast";
import { api, type PlanRedemption, type PlanRedemptionTerms } from "@/lib/api/endpoints";
import { fullDate } from "@/lib/format";
import { q, qk } from "@/lib/queries";

const planOptions = [
  { value: "pro", label: "Pro" },
  { value: "premium", label: "Premium" },
] as const;

function status(code: PlanRedemption) {
  if (!code.enabled) return "disabled";
  if (code.expires_at && Date.parse(code.expires_at) <= Date.now()) return "expired";
  if (code.claims >= code.max_claims) return "exhausted";
  return "active";
}

export function PlanRedemptionCodes() {
  const { t } = useTranslation("shell");
  const { t: common } = useTranslation("common");
  const list = useInfiniteQuery(q.planRedemptionCodes());
  const qc = useQueryClient();
  const [creating, setCreating] = useState(false);
  const toggle = useMutation({
    mutationFn: (code: PlanRedemption) => api.planRedemptionCodes.setEnabled(code.id, !code.enabled),
    onSuccess: () => qc.invalidateQueries({ queryKey: qk.planRedemptionCodes }),
    onError: (err) => toast.error(err),
  });
  const rows = list.data?.pages.flatMap((page) => page.data) ?? [];

  const copy = async (value: string) => {
    try {
      await navigator.clipboard.writeText(value);
      toast.success(t("planRedemption.copied"));
    } catch (err) {
      toast.error(err);
    }
  };

  return (
    <Section id="plan-redemption-codes" title={t("planRedemption.title")} flush actions={
      <Button size="xs" icon={<Plus />} onClick={() => setCreating(true)}>{t("planRedemption.create")}</Button>
    }>
      {list.data?.pages[0]?.billing_enabled === false && (
        <p className="border-b border-line-soft px-4 py-3 text-[12px] text-fg-2">{t("planRedemption.billingDisabled")}</p>
      )}
      {list.isPending ? <Skeleton className="m-4 h-14" /> : list.isError && !list.data ? (
        <ErrorState error={list.error} onRetry={() => void list.refetch()} />
      ) : rows.length === 0 ? (
        <p className="px-4 py-5 text-[12px] text-fg-3">{t("planRedemption.empty")}</p>
      ) : (
        <div className="divide-y divide-line-soft">
          {rows.map((code) => {
            const state = status(code);
            return (
              <div key={code.id} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3">
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <p className="truncate text-[13px] font-medium">{code.name}</p>
                    <Badge tone={state === "active" ? "green" : "gray"}>{t(`planRedemption.${state}`)}</Badge>
                  </div>
                  <p className="mt-1 text-[12px] text-fg-3">{t("planRedemption.terms", {
                    plan: code.plan === "pro" ? "Pro" : "Premium", days: code.duration_days, claims: code.claims, max: code.max_claims,
                  })}</p>
                  <p className="mt-1 text-[12px] text-fg-3">{code.expires_at
                    ? t("planRedemption.expiresAt", { date: fullDate(code.expires_at) })
                    : t("planRedemption.noExpiry")}</p>
                  <code data-ph-mask className="mt-1 block select-all text-[12px] text-fg-2">{code.code}</code>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <Button icon={<Copy />} size="xs" onClick={() => void copy(code.code)}>{t("planRedemption.copyCode")}</Button>
                  <Button icon={<Link2 />} size="xs" onClick={() => void copy(code.url)}>{t("planRedemption.copyLink")}</Button>
                  <Switch checked={code.enabled} disabled={toggle.isPending} onCheckedChange={() => toggle.mutate(code)}
                    aria-label={t("planRedemption.enabledCode", { name: code.name })} />
                </div>
              </div>
            );
          })}
          {list.hasNextPage && (
            <div className="px-4 py-3">
              <Button size="xs" loading={list.isFetchingNextPage} onClick={() => void list.fetchNextPage()}>{common("actions.loadMore")}</Button>
            </div>
          )}
        </div>
      )}
      {creating && <CreatePlanRedemption onClose={() => setCreating(false)} />}
    </Section>
  );
}

function CreatePlanRedemption({ onClose }: { onClose: () => void }) {
  const { t } = useTranslation("shell");
  const qc = useQueryClient();
  const [name, setName] = useState("");
  const [plan, setPlan] = useState<PlanRedemptionTerms["plan"]>("pro");
  const [days, setDays] = useState("30");
  const [maxClaims, setMaxClaims] = useState("1");
  const [expires, setExpires] = useState("");
  const duration = Number(days);
  const max = Number(maxClaims);
  const valid = name.trim().length > 0
    && /^\d+$/.test(days) && duration >= 1 && duration <= 3650
    && /^\d+$/.test(maxClaims) && max >= 1 && max <= 100000
    && (!expires || Date.parse(expires) > Date.now());
  const create = useMutation({
    mutationFn: api.planRedemptionCodes.create,
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: qk.planRedemptionCodes });
      toast.success(t("planRedemption.created"));
      onClose();
    },
    onError: (err) => toast.error(err),
  });

  return (
    <Dialog open onOpenChange={(open) => { if (!open && !create.isPending) onClose(); }}
      title={t("planRedemption.create")} description={t("planRedemption.createDescription")}
      footer={<Button variant="primary" type="submit" form="create-plan-redemption" disabled={!valid} loading={create.isPending}>{t("planRedemption.generate")}</Button>}>
      <form id="create-plan-redemption" className="flex flex-col gap-4" onSubmit={(e) => {
        e.preventDefault();
        if (!valid || create.isPending) return;
        create.mutate({ name: name.trim(), plan, duration_days: duration, max_claims: max,
          expires_at: expires ? new Date(expires).toISOString() : undefined });
      }}>
        <Field label={t("planRedemption.name")}>{(field) => (
          <TextInput {...field} value={name} maxLength={80} required onChange={(e) => setName(e.target.value)} />
        )}</Field>
        <Field label={t("planRedemption.plan")}>{(field) => (
          <Select {...field} value={plan} onChange={setPlan} options={[...planOptions]} />
        )}</Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label={t("planRedemption.duration")} hint={t("planRedemption.durationHint")}>{(field) => (
            <TextInput {...field} inputMode="numeric" value={days} required onChange={(e) => setDays(e.target.value)} />
          )}</Field>
          <Field label={t("planRedemption.maxClaims")} hint={t("planRedemption.maxClaimsHint")}>{(field) => (
            <TextInput {...field} inputMode="numeric" value={maxClaims} required onChange={(e) => setMaxClaims(e.target.value)} />
          )}</Field>
        </div>
        <Field label={t("planRedemption.expires")} optional>{(field) => (
          <TextInput {...field} type="datetime-local" value={expires} onChange={(e) => setExpires(e.target.value)} />
        )}</Field>
      </form>
    </Dialog>
  );
}
