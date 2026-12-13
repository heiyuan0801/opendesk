import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Plus, Trash2 } from "lucide-react";
import { useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { ErrorState } from "@/components/ErrorState";
import { Notice, PageBody, PageColumn, PageHeader, Section } from "@/components/layout";
import { Button } from "@/components/ui/button";
import { Field, PasswordInput, TextInput } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { toast } from "@/components/ui/toast";
import { intlLocale } from "@/i18n";
import { platformAI, type PlatformAIConnection, type PlatformAIPricing, type PlatformAIProbe, type PlatformAISettings } from "@/lib/api/platformAI";
import { q, qk } from "@/lib/queries";

const endpoints = {
  openai: "https://api.openai.com/v1",
  weilai: "https://weilai.chat/v1",
  custom: "",
} as const;

type ModelPriceDraft = { id: number; model: string; input: string; output: string };
type PricingDraft = { markup: string; prices: ModelPriceDraft[] };
const maxModelPrices = 100;

function parsePricing(draft: PricingDraft, locale: string): PlatformAIPricing | null {
  const decimal = new Intl.NumberFormat(locale).formatToParts(1.1).find((part) => part.type === "decimal")?.value ?? ".";
  const amount = (raw: string, min: number, max: number) => {
    const value = raw.trim().replace(decimal, ".");
    if (!/^(?:\d+(?:\.\d{0,6})?|\.\d{1,6})$/.test(value)) return null;
    const number = Number(value);
    return number >= min && number <= max ? number : null;
  };
  const markup = draft.markup.trim() ? amount(draft.markup, 1, 100) : undefined;
  if (markup === null) return null;
  const model_prices: PlatformAIPricing["model_prices"] = [];
  const seen = new Set<string>();
  for (const row of draft.prices) {
    const model = row.model.trim();
    const input = amount(row.input, 0, 1_000_000);
    const output = amount(row.output, 0, 1_000_000);
    if (!model || new TextEncoder().encode(model).length > 200 || /[\s\p{Cc}<>"]/u.test(model) || seen.has(model) || input === null || output === null) return null;
    seen.add(model);
    model_prices.push({ model, input_usd_per_mtok: input, output_usd_per_mtok: output });
  }
  return { usage_markup: markup, model_prices };
}

export default function PlatformAI() {
  const { t } = useTranslation("platformAI");
  const settings = useQuery(q.platformAI());
  return (
    <>
      <PageHeader title={t("title")} actions={<Button variant="ghost" loading={settings.isFetching} onClick={() => void settings.refetch()}>{t("refresh")}</Button>} />
      <PageBody>
        <PageColumn>
          {settings.isPending ? <Skeleton className="h-80" /> : settings.isError ? (
            <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
          ) : <ProviderForm key={settings.data.revision} saved={settings.data} />}
        </PageColumn>
      </PageBody>
    </>
  );
}

function ProviderForm({ saved }: { saved: PlatformAISettings }) {
  const { t } = useTranslation(["platformAI", "common"]);
  const qc = useQueryClient();
  const [useDeployment, setUseDeployment] = useState(saved.use_deployment);
  const [base, setBase] = useState(saved.base_url || endpoints.openai);
  const [key, setKey] = useState("");
  const [models, setModels] = useState({ model: saved.model, fast_model: saved.fast_model });
  const [priceDraft, setPriceDraft] = useState<PricingDraft>(() => ({
    markup: saved.pricing?.usage_markup?.toString() ?? "",
    prices: (saved.pricing?.model_prices ?? []).map((row, id) => ({
      id, model: row.model, input: String(row.input_usd_per_mtok), output: String(row.output_usd_per_mtok),
    })),
  }));
  const pricing = saved.pricing ? parsePricing(priceDraft, intlLocale()) : undefined;
  const baseURL = base.trim().replace(/\/+$/, "");
  const keyInput = key.trim();
  const savedKey = saved.has_api_key && baseURL === saved.base_url;
  const canConnect = !!baseURL && (keyInput ? keyInput.length >= 8 : savedKey);
  const canTest = canConnect && !!models.model.trim();
  const dirty = useDeployment !== saved.use_deployment || (!useDeployment && (
    baseURL !== saved.base_url || models.model.trim() !== saved.model || models.fast_model.trim() !== saved.fast_model || !!keyInput
  )) || !!(pricing && (pricing.usage_markup !== saved.pricing?.usage_markup ||
    JSON.stringify(pricing.model_prices) !== JSON.stringify(saved.pricing?.model_prices)));
  const connection: PlatformAIConnection = { revision: saved.revision, base_url: baseURL, ...(keyInput ? { api_key: keyInput } : {}) };
  const probe: PlatformAIProbe = { ...connection, model: models.model.trim(), fast_model: models.fast_model.trim() };

  const lookup = useMutation({ mutationFn: () => platformAI.models(connection), onError: (error) => toast.error(error) });
  const test = useMutation({ mutationFn: () => platformAI.test(probe), onError: (error) => toast.error(error) });
  const save = useMutation({
    mutationFn: () => platformAI.save({
      ...(useDeployment ? { revision: saved.revision, use_deployment: true } : { ...probe, use_deployment: false }),
      ...(pricing ? { pricing } : {}),
    }),
    onSuccess: (view) => {
      qc.setQueryData(qk.platformAI, view);
      void qc.invalidateQueries({ queryKey: qk.audit });
      toast.success(t("saved"));
    },
    onError: (error) => toast.error(error),
  });
  const busy = lookup.isPending || test.isPending || save.isPending;
  const canSave = dirty && !busy && pricing !== null && (useDeployment || canTest);
  const pending = saved.revision !== saved.active_revision;
  const choices = (lookup.data?.models ?? []).map((model) => ({ value: model, label: model }));
  const priceChoices = [...new Set([models.model, models.fast_model, saved.active_model, saved.active_fast_model ?? "", ...(lookup.data?.models ?? [])]
    .map((model) => model.trim()).filter(Boolean))];
  const preset = baseURL === endpoints.openai ? "openai" : baseURL === endpoints.weilai ? "weilai" : "custom";
  const changeBase = (value: string) => {
    setBase(value);
    setKey("");
    lookup.reset();
    test.reset();
  };

  return (
    <form className="grid gap-5" onSubmit={(event) => {
      event.preventDefault();
      if (canSave) save.mutate();
    }}>
      <Section title={t("status")}>
        <div className="space-y-3">
          <p className="text-sm text-fg-2">{saved.active_provider === "none"
            ? t("inactive") : t("active", { provider: saved.active_provider, model: saved.active_model })}</p>
          {pending && <Notice kind="info">{t("pending")}</Notice>}
        </div>
      </Section>
      <Section title={t("connection")}>
        <div className="grid gap-4">
          <p className="text-xs text-fg-3">{t("usage")}</p>
          <Field label={t("source")}>
            {(props) => <Select id={props.id} disabled={busy} value={useDeployment ? "deployment" : "admin"}
              onChange={(value) => { setUseDeployment(value === "deployment"); test.reset(); }}
              options={[{ value: "deployment", label: t("deployment") }, { value: "admin", label: t("admin") }]} />}
          </Field>
          {useDeployment && saved.has_api_key && <p className="text-xs text-fg-3">{t("restoreHint")}</p>}
          {!useDeployment && (
            <>
              <Field label={t("preset")}>
                {(props) => <Select<keyof typeof endpoints> id={props.id} disabled={busy} value={preset}
                  onChange={(value) => { if (value !== preset) changeBase(endpoints[value]); }}
                  options={[{ value: "openai", label: "OpenAI" }, { value: "weilai", label: "WeiLai.Chat" }, { value: "custom", label: t("custom") }]} />}
              </Field>
              <Field label={t("baseURL")} hint={t("baseURLHint")}>
                {(props) => <TextInput {...props} className="font-mono" dir="ltr" inputMode="url" autoComplete="off" spellCheck={false}
                  value={base} disabled={busy} required onChange={(event) => changeBase(event.target.value)} />}
              </Field>
              <Field label={t("apiKey")} hint={savedKey ? t("keySaved") : t("keyHint")}>
                {(props) => <PasswordInput {...props} dir="ltr" autoComplete="new-password" value={key} disabled={busy} onChange={(event) => {
                  setKey(event.target.value);
                  lookup.reset();
                  test.reset();
                }} />}
              </Field>
              <div className="flex flex-wrap items-center gap-2">
                <Button size="md" disabled={!canConnect || busy} loading={lookup.isPending} onClick={() => lookup.mutate()}>{t("loadModels")}</Button>
                {lookup.data?.ok && <span role="status" className="text-xs text-fg-3">{t("modelsLoaded", { count: lookup.data.models.length })}</span>}
              </div>
              {lookup.data && !lookup.data.ok && <Notice>{t(`result.${lookup.data.reason ?? "unreachable"}`)}</Notice>}
              {(["model", "fast_model"] as const).map((field) => (
                <div className="grid gap-2" key={field}>
                  <Field label={t(field)} optional={field === "fast_model"} hint={field === "fast_model" ? t("fastModelHint") : undefined}>
                    {(props) => <TextInput {...props} dir="ltr" className="font-mono" maxLength={200} disabled={busy} required={field === "model"}
                      value={models[field]} onChange={(event) => {
                        const value = event.target.value;
                        setModels((previous) => ({ ...previous, [field]: value }));
                        test.reset();
                      }} />}
                  </Field>
                  {choices.length > 0 && (
                    <Select aria-label={t(field === "model" ? "pickModel" : "pickFastModel")} options={choices} placeholder={t("chooseModel")}
                      value={choices.some((item) => item.value === models[field]) ? models[field] : undefined} disabled={busy}
                      onChange={(value) => {
                        setModels((previous) => ({ ...previous, [field]: value }));
                        test.reset();
                      }} />
                  )}
                </div>
              ))}
            </>
          )}
        </div>
      </Section>
      {saved.pricing && <PricingFields draft={priceDraft} invalid={pricing === null} disabled={busy} choices={priceChoices}
        activeMarkup={saved.active_usage_markup} onChange={setPriceDraft} />}
      {!useDeployment && test.data && (
        test.data.ok ? <Notice kind="ok">{t("testOK")}</Notice> : <Notice>{t(`result.${test.data.reason ?? "unreachable"}`)}</Notice>
      )}
      <div className="flex flex-wrap items-center gap-2">
        <Button type="submit" variant="primary" size="md" disabled={!canSave} loading={save.isPending}>{t("common:actions.save")}</Button>
        {!useDeployment && <Button size="md" disabled={!canTest || busy} loading={test.isPending} onClick={() => test.mutate()}>{t("test")}</Button>}
      </div>
      <p className="text-xs text-fg-3">{t("apply")}</p>
    </form>
  );
}

function PricingFields({ draft, invalid, disabled, choices, activeMarkup, onChange }: {
  draft: PricingDraft;
  invalid: boolean;
  disabled: boolean;
  choices: string[];
  activeMarkup?: number;
  onChange: (draft: PricingDraft) => void;
}) {
  const { t } = useTranslation("platformAI");
  const nextID = useRef(draft.prices.length);
  const options = choices.filter((model) => !draft.prices.some((row) => row.model.trim() === model))
    .map((model) => ({ value: model, label: model }));
  const canAdd = !disabled && draft.prices.length < maxModelPrices;
  const add = (model = "") => onChange({ ...draft, prices: [...draft.prices, { id: nextID.current++, model, input: "", output: "" }] });
  const update = (id: number, patch: Partial<Omit<ModelPriceDraft, "id">>) => onChange({
    ...draft, prices: draft.prices.map((row) => row.id === id ? { ...row, ...patch } : row),
  });
  return (
    <Section title={t("pricing.title")}>
      <div className="grid gap-4">
        <Field label={t("pricing.markup")} hint={t("pricing.markupHint")}>
          {(props) => <TextInput {...props} dir="ltr" inputMode="decimal" maxLength={10} disabled={disabled}
            placeholder={t("pricing.deploymentMarkup")} value={draft.markup} className="max-w-xs"
            onChange={(event) => onChange({ ...draft, markup: event.target.value })} />}
        </Field>
        {activeMarkup !== undefined && <p className="text-xs text-fg-3">{t("pricing.activeMarkup", { markup: activeMarkup })}</p>}
        <div className="grid gap-2">
          <h3 className="text-sm font-medium">{t("pricing.models")}</h3>
          <p className="text-xs text-fg-3">{t("pricing.modelHint")}</p>
          <div className="flex flex-wrap items-center gap-2">
            {options.length > 0 && <Select value="" onChange={add} disabled={!canAdd} options={options} className="max-w-xs"
              aria-label={t("pricing.pickModel")} placeholder={t("pricing.pickModel")} />}
            <Button size="md" icon={<Plus />} disabled={!canAdd} onClick={() => add()}>{t("pricing.addModel")}</Button>
          </div>
          {draft.prices.map((row) => (
            <div key={row.id} className="grid gap-3 rounded-md border border-line p-3 sm:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)_minmax(0,1fr)_auto] sm:items-end">
              <Field label={t("pricing.modelID")}>
                {(props) => <TextInput {...props} dir="ltr" maxLength={200} className="font-mono" spellCheck={false} disabled={disabled}
                  value={row.model} onChange={(event) => update(row.id, { model: event.target.value })} />}
              </Field>
              {(["input", "output"] as const).map((key) => (
                <Field key={key} label={t(`pricing.${key}`)}>
                  {(props) => <TextInput {...props} dir="ltr" inputMode="decimal" maxLength={14} disabled={disabled} value={row[key]}
                    onChange={(event) => update(row.id, { [key]: event.target.value })} />}
                </Field>
              ))}
              <Button variant="ghost" size="md" square icon={<Trash2 />} aria-label={t("pricing.removeModel")} disabled={disabled}
                onClick={() => onChange({ ...draft, prices: draft.prices.filter((price) => price.id !== row.id) })} />
            </div>
          ))}
          {invalid && <p role="status" className="text-xs text-danger-fg">{t("pricing.invalid")}</p>}
        </div>
      </div>
    </Section>
  );
}
