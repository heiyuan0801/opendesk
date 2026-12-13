import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import type { InputHTMLAttributes } from "react";
import { useTranslation } from "react-i18next";
import { ErrorState } from "@/components/ErrorState";
import { PageBody, PageColumn, PageHeader, Section } from "@/components/layout";
import { Button } from "@/components/ui/button";
import { CopyField } from "@/components/ui/copy-button";
import { Field, Textarea, TextInput } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { toast } from "@/components/ui/toast";
import { platformBilling, type EPayTopUp, type EPayType, type PlatformBillingView, type PlatformPlan, type PlatformPlanOffer, type PlatformProvider } from "@/lib/api/platformBilling";
import { q, qk } from "@/lib/queries";

const plans = ["free", "pro", "premium"] as const;
const cycles = ["pro_month", "pro_year", "premium_month", "premium_year"] as const;
const providers = ["stripe", "wechat", "alipay", "epay"] as const;
const offerFields = ["max_mailboxes", "max_members", "monthly_ai_usd", "import_files_per_message", "import_message_bytes", "import_bytes", "collab_storage_bytes"] as const;
const providerFields = {
  stripe: ["secret_key", "webhook_secret", ...cycles, "top_up"],
  wechat: ["app_id", "merchant_id", "serial", "private_key", "api_v3_key", "public_key_id", "public_key"],
  alipay: ["app_id", "seller_id", "private_key", "public_key"],
  epay: ["gateway_url", "merchant_id", "merchant_key"],
} as const;
const secrets = new Set<string>(["secret_key", "webhook_secret", "private_key", "public_key", "api_v3_key", "merchant_key"]);

export default function PlatformBilling() {
  const { t } = useTranslation("platformBilling");
  const settings = useQuery(q.platformBilling());
  return (
    <>
      <PageHeader title={t("title")} />
      <PageBody>
        <PageColumn>
          {settings.isPending ? <Skeleton className="h-96" /> : settings.isError
            ? <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
            : <BillingForm key={settings.data.revision} view={settings.data} />}
        </PageColumn>
      </PageBody>
    </>
  );
}

function BillingForm({ view }: { view: PlatformBillingView }) {
  const { t } = useTranslation(["platformBilling", "common"]);
  const client = useQueryClient();
  const [draft, setDraft] = useState(view.settings);
  const save = useMutation({
    mutationFn: () => platformBilling.save(view.revision, draft),
    onSuccess: (saved) => {
      client.setQueryData(qk.platformBilling, saved);
      toast.success(t("saved"));
    },
    onError: (error) => toast.error(error),
  });
  const busy = save.isPending;
  const dirty = JSON.stringify(draft) !== JSON.stringify(view.settings);
  const pending = view.revision !== view.active_revision;
  const sameEPayMerchant = draft.epay?.gateway_url === view.settings.epay?.gateway_url && draft.epay?.merchant_id === view.settings.epay?.merchant_id;

  function setProvider(provider: PlatformProvider, key: string, value: string | boolean) {
    setDraft((current) => ({
      ...current,
      [provider]: {
        ...current[provider],
        ...(provider === "epay" && (key === "gateway_url" || key === "merchant_id") ? { merchant_key: "" } : {}),
        [key]: value,
      },
    }));
  }

  function setOffer(plan: PlatformPlan, key: keyof PlatformPlanOffer, value: string | number | undefined) {
    setDraft((current) => {
      const offer = { ...current.catalog[plan], [key]: value };
      if (value === undefined) delete offer[key];
      const catalog = { ...current.catalog };
      if (Object.keys(offer).length) catalog[plan] = offer;
      else delete catalog[plan];
      return { ...current, catalog };
    });
  }

  function setEPayTopUp(patch: Partial<EPayTopUp>) {
    setDraft((current) => current.epay.top_up ? {
      ...current,
      epay: { ...current.epay, top_up: { ...current.epay.top_up, ...patch } },
    } : current);
  }

  return (
    <form className="flex flex-col gap-5" onSubmit={(e) => {
      e.preventDefault();
      if (dirty && !busy) save.mutate();
    }}>
      <Section title={t("status")}>
        <p className="text-sm text-fg-2" role="status">
          {view.billing_enabled && view.active_providers.length
            ? t("active", { providers: view.active_providers.map((provider) => t(`provider.${provider}`)).join(", ") })
            : t("selfHosted")}
        </p>
        <p className="mt-2 text-xs text-fg-3">{pending ? t("pending") : t("restartHint")}</p>
      </Section>
      <Section title={t("plans")}>
        <p className="mb-4 text-xs text-fg-3">{t("planHint")}</p>
        <div className="grid gap-4 lg:grid-cols-3">
          {plans.map((plan) => (
            <fieldset key={plan} className="grid min-w-0 gap-3 rounded-md border border-line p-3" disabled={busy}>
              <legend className="px-1 text-sm font-medium">{t(`plan.${plan}`)}</legend>
              {(["name", "description"] as const).map((key) => (
                <Field key={key} label={t(`field.${key}`)}>
                  {(props) => <TextInput {...props} value={draft.catalog[plan]?.[key] ?? ""} onChange={(event) => setOffer(plan, key, event.target.value || undefined)} />}
                </Field>
              ))}
              {offerFields.filter((key) => key !== "collab_storage_bytes" || plan !== "free").map((key) => (
                <Field key={key} label={t(`field.${key}`)}>
                  {(props) => <NumberOverride
                    {...props}
                    decimal={key === "monthly_ai_usd"}
                    fallback={view.default_catalog[plan][key]}
                    value={draft.catalog[plan]?.[key]}
                    onValue={(value) => setOffer(plan, key, value)}
                  />}
                </Field>
              ))}
            </fieldset>
          ))}
        </div>
      </Section>
      <Section title={t("prepaid")}>
        <p className="mb-4 text-xs text-fg-3">{t("prepaidHint")}</p>
        <div className="grid gap-4 sm:grid-cols-2">
          {cycles.map((key) => (
            <Field key={key} label={t(`field.${key}`)}>
              {(props) => <TextInput {...props} inputMode="numeric" disabled={busy} value={draft.cny_prices[key] || ""} onChange={(event) => {
                if (!/^\d{0,10}$/.test(event.target.value)) return;
                const value = Number(event.target.value);
                setDraft((current) => ({ ...current, cny_prices: { ...current.cny_prices, [key]: value } }));
              }} />}
            </Field>
          ))}
        </div>
      </Section>
      {providers.filter((provider) => provider !== "epay" || !!view.webhook_urls.epay).map((provider) => (
        <Section title={t(`provider.${provider}`)} key={provider} actions={
          <Switch aria-label={t("enable", { provider: t(`provider.${provider}`) })} checked={draft[provider].enabled} onCheckedChange={(value) => setProvider(provider, "enabled", value)} disabled={busy} />
        }>
          <p className="mb-3 text-xs text-fg-3">{t(`hint.${provider}`)}</p>
          <div className="grid gap-4 sm:grid-cols-2">
            {providerFields[provider].map((key) => {
              const values: Record<string, unknown> = draft[provider];
              const fieldValue = values[key];
              const value = typeof fieldValue === "string" ? fieldValue : "";
              const placeholder = secrets.has(key) && (provider !== "epay" || sameEPayMerchant) &&
                view.credential_status[`${provider}_${key}`] ? t("credentialSaved") : undefined;
              return (
                <Field key={key} label={t(`field.${key}`)}>
                  {(props) => key === "private_key" || key === "public_key" ? (
                    <Textarea {...props} rows={3} value={value} placeholder={placeholder} spellCheck={false} disabled={busy} onChange={(event) => setProvider(provider, key, event.target.value)} />
                  ) : (
                    <TextInput {...props} type={secrets.has(key) ? "password" : "text"} autoComplete="off" spellCheck={false} value={value}
                      placeholder={placeholder} disabled={busy} onChange={(event) => setProvider(provider, key, event.target.value)} />
                  )}
                </Field>
              );
            })}
            {provider === "epay" && (
              <Field label={t("field.pay_type")}>
                {({ id }) => <Select<EPayType> id={id} value={draft.epay.pay_type} disabled={busy} onChange={(value) => setProvider("epay", "pay_type", value)}
                  options={[{ value: "alipay", label: t("provider.alipay") }, { value: "wxpay", label: t("provider.wechat") }, { value: "qqpay", label: t("qqWallet") }]} />}
              </Field>
            )}
            {provider === "stripe" && (
              <Field label={t("field.trial_days")} hint={t("trialHint")}>
                {(props) => (
                  <TextInput {...props} inputMode="numeric" value={draft.stripe.trial_days || ""} placeholder="0" disabled={busy}
                    onChange={(event) => {
                      const value = event.target.value;
                      if (!/^\d{0,3}$/.test(value) || Number(value) > 730) return;
                      setDraft((current) => ({ ...current, stripe: { ...current.stripe, trial_days: Number(value) } }));
                    }} />
                )}
              </Field>
            )}
          </div>
          {provider === "epay" && draft.epay.top_up && (
            <EPayTopUpFields value={draft.epay.top_up} disabled={busy} onChange={setEPayTopUp} />
          )}
          {provider === "alipay" && (
            <div className="mt-4 flex items-center gap-2 text-sm">
              <Switch aria-label={t("field.sandbox")} checked={draft.alipay.sandbox} disabled={busy} onCheckedChange={(value) => setProvider(provider, "sandbox", value)} />
              {t("field.sandbox")}
            </div>
          )}
          <div className="mt-4 space-y-1">
            <span className="text-xs text-fg-3">{t("webhook")}</span>
            <CopyField value={view.webhook_urls[provider]} />
          </div>
        </Section>
      ))}
      <div className="flex items-center gap-2">
        <Button type="submit" variant="primary" disabled={!dirty || busy} loading={busy}>{t("common:actions.save")}</Button>
        {dirty && <Button variant="ghost" disabled={busy} onClick={() => setDraft(view.settings)}>{t("common:actions.cancel")}</Button>}
      </div>
    </form>
  );
}

function EPayTopUpFields({ value, disabled, onChange }: { value: EPayTopUp; disabled: boolean; onChange: (patch: Partial<EPayTopUp>) => void }) {
  const { t } = useTranslation("platformBilling");
  return (
    <fieldset className="mt-4 space-y-3 rounded-md border border-line p-3" disabled={disabled}>
      <legend className="px-1 text-sm font-medium">{t("epayTopUp.title")}</legend>
      <Field label={t("epayTopUp.price")} hint={t("epayTopUp.hint")}>
        {(props) => <TextInput {...props} inputMode="numeric" value={value.cny_fen_per_usd || ""} placeholder="720"
          disabled={disabled} className="max-w-xs" onChange={(event) => {
            const raw = event.target.value;
            if (!/^\d{0,6}$/.test(raw) || Number(raw) > 429_496) return;
            onChange({ cny_fen_per_usd: Number(raw) });
          }} />}
      </Field>
      <div className="flex flex-wrap gap-4 text-sm">
        {(["alipay", "wxpay"] as const).map((method) => {
          const label = t(method === "alipay" ? "provider.alipay" : "provider.wechat");
          return (
            <label key={method} className="flex items-center gap-2">
              <Switch aria-label={label} checked={value[method]} disabled={disabled} onCheckedChange={(enabled) => onChange({ [method]: enabled })} />
              {label}
            </label>
          );
        })}
      </div>
    </fieldset>
  );
}

function NumberOverride({ decimal, fallback, value, onValue, ...props }: {
  decimal: boolean;
  fallback: number | undefined;
  value: number | undefined;
  onValue: (value: number | undefined) => void;
} & Omit<InputHTMLAttributes<HTMLInputElement>, "value">) {
  const [text, setText] = useState<string | null>(null);
  const pattern = decimal ? /^\d{0,7}(?:\.\d{0,6})?$/ : /^\d{0,16}$/;
  return <TextInput {...props}
    inputMode={decimal ? "decimal" : "numeric"}
    placeholder={String(fallback ?? "")}
    value={text ?? value ?? ""}
    onBlur={() => setText(null)}
    onChange={(event) => {
      const raw = event.target.value.trim();
      if (!pattern.test(raw)) return;
      const next = raw === "." || !raw ? undefined : Number(raw);
      if (next !== undefined && !Number.isFinite(next)) return;
      if (!decimal && next !== undefined && !Number.isSafeInteger(next)) return;
      setText(raw);
      onValue(next);
    }}
  />;
}
