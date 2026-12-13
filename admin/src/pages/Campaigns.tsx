import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Copy, Pencil, Plus } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useDenied } from "@/components/ActionButton";
import { ErrorState } from "@/components/ErrorState";
import { PageBody, PageColumn, PageHeader, Section } from "@/components/layout";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Field, TextInput } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { toast } from "@/components/ui/toast";
import { api, type Campaign, type CampaignSettings } from "@/lib/api/endpoints";
import { q, qk } from "@/lib/queries";
import { PlanRedemptionCodes } from "./PlanRedemptionCodes";

function localInputDate(value: string | Date) {
  const instant = new Date(value);
  return new Date(instant.getTime() - instant.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

function status(campaign: Campaign) {
  if (!campaign.enabled) return "disabled";
  if (Date.parse(campaign.starts_at) > Date.now()) return "scheduled";
  if (campaign.ends_at && Date.parse(campaign.ends_at) <= Date.now()) return "ended";
  return "active";
}

export default function Campaigns() {
  const { t } = useTranslation("shell");
  const campaigns = useQuery(q.campaigns());
  const denied = useDenied("admins.manage");
  const [editing, setEditing] = useState<Campaign | "new" | null>(null);
  const copy = async (url: string) => {
    try {
      await navigator.clipboard.writeText(url);
      toast.success(t("campaigns.copied"));
    } catch (e) {
      toast.error(e);
    }
  };

  return (
    <>
      <PageHeader title={t("titles.campaigns")} actions={!denied && (
        <Button variant="primary" size="xs" icon={<Plus />} onClick={() => setEditing("new")}>{t("campaigns.create")}</Button>
      )} />
      <PageBody>
        <PageColumn>
          {!denied && <PlanRedemptionCodes />}
          {campaigns.isPending ? <Skeleton className="h-20" /> : campaigns.isError ? (
            <ErrorState error={campaigns.error} onRetry={() => void campaigns.refetch()} />
          ) : (
            <Section title={t("titles.campaigns")} flush>
              {!campaigns.data.length ? <p className="px-4 py-5 text-[12px] text-fg-3">{t("campaigns.empty")}</p> : (
                <div className="divide-y divide-line-soft">
                  {campaigns.data.map((campaign) => {
                    const state = status(campaign);
                    return (
                      <div key={campaign.id} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3">
                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-2">
                            <p className="truncate text-[13px] font-medium">{campaign.name}</p>
                            <Badge tone={state === "active" ? "green" : "gray"}>{t(`campaigns.${state}`)}</Badge>
                          </div>
                          <p className="mt-1 text-[12px] text-fg-3">{t("campaigns.stats", {
                            rate: campaign.reward_bps / 100, links: campaign.links, invited: campaign.invited, converted: campaign.converted,
                          })}</p>
                          <p className="mt-1 truncate select-all text-[12px] text-fg-3" title={campaign.url}>{campaign.url}</p>
                        </div>
                        <Button icon={<Copy />} size="xs" onClick={() => void copy(campaign.url)}>{t("campaigns.copy")}</Button>
                        {!denied && <Button icon={<Pencil />} size="xs" onClick={() => setEditing(campaign)}>{t("campaigns.edit")}</Button>}
                      </div>
                    );
                  })}
                </div>
              )}
            </Section>
          )}
        </PageColumn>
      </PageBody>
      {editing && <CampaignDialog current={editing === "new" ? undefined : editing} onClose={() => setEditing(null)} />}
    </>
  );
}

function CampaignDialog({ current, onClose }: { current?: Campaign; onClose: () => void }) {
  const { t } = useTranslation("shell");
  const qc = useQueryClient();
  const [name, setName] = useState(current?.name ?? "");
  const [rate, setRate] = useState(String((current?.reward_bps ?? 0) / 100));
  const [promo, setPromo] = useState(current?.stripe_promotion_code ?? "");
  const [enabled, setEnabled] = useState(current?.enabled ?? false);
  const [starts, setStarts] = useState(localInputDate(current?.starts_at ?? new Date()));
  const [ends, setEnds] = useState(current?.ends_at ? localInputDate(current.ends_at) : "");
  const reward = Number(rate);
  const valid = name.trim().length > 0 && rate.trim() !== "" && Number.isFinite(reward) && reward >= 0 && reward <= 100 &&
    Number.isFinite(Date.parse(starts)) && (!ends || Date.parse(ends) > Date.parse(starts));
  const save = useMutation({
    mutationFn: (body: CampaignSettings) => current ? api.campaigns.update(current.id, body) : api.campaigns.create(body),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: qk.campaigns });
      onClose();
    },
    onError: (e) => toast.error(e),
  });

  return (
    <Dialog open onOpenChange={(open) => { if (!open && !save.isPending) onClose(); }}
      title={t(current ? "campaigns.edit" : "campaigns.create")}
      footer={<Button variant="primary" type="submit" form="campaign-settings" loading={save.isPending} disabled={!valid}>{t("campaigns.save")}</Button>}>
      <form id="campaign-settings" className="flex flex-col gap-4" onSubmit={(event) => {
        event.preventDefault();
        if (!valid || save.isPending) return;
        save.mutate({ name: name.trim(), reward_bps: Math.round(reward * 100), stripe_promotion_code: promo.trim(),
          starts_at: new Date(starts).toISOString(), ends_at: ends ? new Date(ends).toISOString() : null, enabled });
      }}>
        <Field label={t("campaigns.name")}>{(field) => <TextInput {...field} value={name} onChange={(e) => setName(e.target.value)} maxLength={80} required />}</Field>
        <Field label={t("campaigns.rate")}>{(field) => <TextInput {...field} inputMode="decimal" value={rate} onChange={(e) => setRate(e.target.value.replace(",", "."))} required />}</Field>
        <Field label={t("campaigns.promo")} hint={t("campaigns.promoHint")} optional>{(field) => <TextInput {...field} value={promo} onChange={(e) => setPromo(e.target.value)} placeholder="promo_" maxLength={100} />}</Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label={t("campaigns.starts")}>{(field) => <TextInput {...field} type="datetime-local" value={starts} onChange={(e) => setStarts(e.target.value)} required />}</Field>
          <Field label={t("campaigns.ends")} optional>{(field) => <TextInput {...field} type="datetime-local" value={ends} onChange={(e) => setEnds(e.target.value)} />}</Field>
        </div>
        <label className="flex items-center gap-2 text-[13px]"><Switch checked={enabled} onCheckedChange={setEnabled} />{t("campaigns.enabled")}</label>
      </form>
    </Dialog>
  );
}
