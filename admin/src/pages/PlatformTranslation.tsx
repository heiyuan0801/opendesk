import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { ErrorState } from "@/components/ErrorState";
import { PageBody, PageColumn, PageHeader, Section } from "@/components/layout";
import { Button } from "@/components/ui/button";
import { Field, PasswordInput, TextInput } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { toast } from "@/components/ui/toast";
import { api, type PlatformTranslationSettings, type PlatformTranslationUpdate, type PlatformTranslationProvider } from "@/lib/api/endpoints";
import { q, qk } from "@/lib/queries";

export default function PlatformTranslation() {
  const { t } = useTranslation("platformTranslation");
  const settings = useQuery(q.platformTranslation());
  return (
    <>
      <PageHeader title={t("title")} />
      <PageBody>
        <PageColumn>
          {settings.isPending ? <Skeleton className="h-80" /> : settings.isError ? (
            <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
          ) : <TranslationForm saved={settings.data} />}
        </PageColumn>
      </PageBody>
    </>
  );
}

function TranslationForm({ saved }: { saved: PlatformTranslationSettings }) {
  const { t } = useTranslation(["platformTranslation", "common"]);
  const qc = useQueryClient();
  const [edits, setEdits] = useState<Partial<PlatformTranslationUpdate>>({});
  const draft = { ...saved, ...edits };
  const base_url = draft.base_url.trim().replace(/\/+$/, "");
  const model = draft.model.trim();
  const key = draft.api_key?.trim() ?? "";
  const dirty = draft.enabled !== saved.enabled || draft.default_provider !== saved.default_provider
    || base_url !== saved.base_url || model !== saved.model || !!key || !!draft.clear_api_key;
  const canSave = dirty && !!base_url && !!model;
  const change: PlatformTranslationUpdate = {
    enabled: draft.enabled, default_provider: draft.default_provider, base_url, model,
    ...(key ? { api_key: key } : draft.clear_api_key ? { clear_api_key: true } : {}),
  };
  const save = useMutation({
    mutationFn: () => api.platformTranslation.save(change),
    onMutate: () => qc.cancelQueries({ queryKey: qk.platformTranslation }),
    onSuccess: (result) => {
      qc.setQueryData(qk.platformTranslation, result);
      setEdits({});
      void qc.invalidateQueries({ queryKey: qk.audit });
      toast.success(t("saved"));
    },
    onError: (error) => toast.error(error),
  });
  const test = useMutation({
    mutationFn: () => api.platformTranslation.test(dirty ? change : undefined),
    onError: (error) => toast.error(error),
  });
  const set = (values: Partial<PlatformTranslationUpdate>) => {
    test.reset();
    setEdits((prior) => ({ ...prior, ...values }));
  };
  const busy = save.isPending || test.isPending;
  const options = [
    { value: "workspace_ai", label: t("workspaceAI") },
    ...(draft.enabled ? [{ value: "bilibili" as const, label: t("bilibili") }] : []),
  ] satisfies { value: PlatformTranslationProvider; label: string }[];

  return (
    <form className="grid gap-5" onSubmit={(event) => {
      event.preventDefault();
      if (canSave && !busy) {
        test.reset();
        save.mutate();
      }
    }}>
      <Section title={t("defaultSection")}>
        <Field label={t("defaultProvider")} hint={t("defaultHint")}>
          {(input) => (
            <Select<PlatformTranslationProvider> id={input.id} aria-describedby={input["aria-describedby"]}
              options={options} value={draft.default_provider} onChange={(default_provider) => set({ default_provider })} disabled={busy} />
          )}
        </Field>
      </Section>
      <Section title={t("bilibili")}>
        <div className="grid gap-4">
          <div className="flex items-start justify-between gap-4">
            <div>
              <label htmlFor="platform-translation-enabled" className="text-sm font-medium">{t("enabled")}</label>
              <p id="platform-translation-enabled-hint" className="text-xs text-fg-3">{t("enabledHint")}</p>
            </div>
            <Switch id="platform-translation-enabled" aria-describedby="platform-translation-enabled-hint"
              checked={draft.enabled} disabled={busy} onCheckedChange={(enabled) => set({
                enabled, ...(enabled ? {} : { default_provider: "workspace_ai" }),
              })} />
          </div>
          <Field label={t("baseURL")}>
            {(input) => <TextInput {...input} dir="ltr" inputMode="url" value={draft.base_url} required disabled={busy}
              onChange={(event) => set({ base_url: event.target.value })} />}
          </Field>
          <Field label={t("model")}>
            {(input) => <TextInput {...input} dir="ltr" value={draft.model} required disabled={busy}
              onChange={(event) => set({ model: event.target.value })} />}
          </Field>
          <Field label={t("apiKey")} optional hint={draft.clear_api_key ? t("clearPending")
            : saved.has_api_key && base_url === saved.base_url ? t("keySaved") : t("keyHint")}>
            {(input) => <PasswordInput {...input} dir="ltr" autoComplete="new-password" value={draft.api_key ?? ""} disabled={busy}
              onChange={(event) => set({ api_key: event.target.value, clear_api_key: false })} />}
          </Field>
          {saved.has_api_key && !draft.clear_api_key && (
            <Button type="button" variant="link" size="xs" disabled={busy} className="justify-self-start"
              onClick={() => set({ api_key: "", clear_api_key: true })}>{t("clearKey")}</Button>
          )}
        </div>
      </Section>
      <div className="flex flex-wrap items-center gap-2">
        <Button type="submit" size="md" variant="primary" disabled={!canSave || busy} loading={save.isPending}>{t("common:actions.save")}</Button>
        {dirty && <Button variant="ghost" disabled={busy} onClick={() => { setEdits({}); test.reset(); }}>{t("common:actions.cancel")}</Button>}
        <Button size="md" disabled={!base_url || !model || busy} loading={test.isPending} onClick={() => test.mutate()}>{t("test")}</Button>
      </div>
      {test.data && (
        <p role="status" className="whitespace-pre-wrap break-words rounded-md border border-line bg-sunken p-3 text-sm text-fg-2">
          {t("testResult", { translation: test.data.translation })}
        </p>
      )}
    </form>
  );
}
