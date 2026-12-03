import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Copy, Link2 } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Section } from "@/components/layout";
import { Button } from "@/components/ui/button";
import { toast } from "@/components/ui/toast";
import { http } from "@/lib/api/client";
import { scopeKey } from "@/lib/queries";
import { useCanManageBilling, useFmt } from "./hooks";
import { formatMoney } from "./model";

type ReferralCampaign = {
  id: string;
  name: string;
  reward_bps: number;
  url?: string;
  active: boolean;
  invited: number;
  converted: number;
};

type Referrals = {
  campaigns: ReferralCampaign[];
  earnings: { currency: string; earned_minor: number; reversed_minor: number }[];
};

export function ReferralCampaigns() {
  const { t } = useTranslation("billing");
  const enabled = useCanManageBilling();
  const fmt = useFmt();
  const qc = useQueryClient();
  const key = [scopeKey(), "referral-campaigns"] as const;
  const { data } = useQuery({ queryKey: key, queryFn: () => http.get<Referrals>("/v1/referrals"), enabled });
  const create = useMutation({
    mutationFn: (campaign: string) => http.post<{ url: string }>(`/v1/referrals/${encodeURIComponent(campaign)}/link`),
    onSuccess: () => void qc.invalidateQueries({ queryKey: key }),
    onError: (e) => toast.error(e),
  });
  if (!enabled || !data?.campaigns.length) return null;

  const copy = async (url: string) => {
    try {
      await navigator.clipboard.writeText(url);
      toast.success(t("referrals.copied"));
    } catch (e) {
      toast.error(e);
    }
  };

  return (
    <Section title={t("referrals.title")} description={t("referrals.description")} flush>
      <div className="divide-y divide-line-soft">
        {data.campaigns.map((campaign) => (
          <div key={campaign.id} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3">
            <div className="min-w-0 flex-1">
              <p className="truncate text-[13px] font-medium text-fg">{campaign.name}</p>
              <p className="mt-1 text-[12px] text-fg-3">
                {t("referrals.stats", { rate: campaign.reward_bps / 100, invited: campaign.invited, converted: campaign.converted })}
              </p>
              {campaign.active && campaign.url && <p className="mt-1 truncate select-all text-[12px] text-fg-3" title={campaign.url}>{campaign.url}</p>}
            </div>
            {campaign.active && (campaign.url ? (
              <Button variant="secondary" size="xs" icon={<Copy />} onClick={() => void copy(campaign.url!)}>
                {t("referrals.copy")}
              </Button>
            ) : (
              <Button variant="secondary" size="xs" icon={<Link2 />} disabled={create.isPending} onClick={() => create.mutate(campaign.id)}>
                {t("referrals.create")}
              </Button>
            ))}
          </div>
        ))}
        {data.earnings.map((entry) => (
          <p key={entry.currency} className="px-4 py-3 text-[12px] text-fg-3">
            {t("referrals.earnings", {
              earned: formatMoney(entry.earned_minor, entry.currency, fmt.locale),
              reversed: formatMoney(entry.reversed_minor, entry.currency, fmt.locale),
            })}
          </p>
        ))}
      </div>
    </Section>
  );
}
