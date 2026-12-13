// Settings > AI > Provider: run the workspace's AI on the opendesk AI balance (or the
// instance's provider when self-hosted), or on its own key (OpenRouter, an
// OpenAI-compatible endpoint, or Anthropic). A key is tested before it is saved,
// is never shown again past its last 4 characters, and its state ("Rejected by
// OpenRouter 2 minutes ago") comes back live through the ai_key_failed notification.
// Below it, where decisions run and the workspace's own TypeSafe key (DecisionsKey.tsx).

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { CheckCircle2, Eye, EyeOff, KeyRound, TriangleAlert } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Row, Section } from "@/components/layout";
import { IconTile } from "@/components/settings2/bits";
import { Button } from "@/components/ui/button";
import { useConfirm } from "@/components/ui/confirm";
import { TextInput } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { Segmented } from "@/components/ui/tabs";
import { toast } from "@/components/ui/toast";
import { errorMessage } from "@/lib/api/client";
import { api } from "@/lib/api/endpoints";
import type { AIKeyKind, AIKeyStatus, AIProvider, AIProviderKey, AIProviderKeyInput, AIProviderTest } from "@/lib/api/types";
import { cn } from "@/lib/cn";
import { brandText } from "@/lib/config";
import { relLong } from "@/lib/format";
import { q, qk } from "@/lib/queries";
import { tone } from "@/lib/tones";
import { DecisionsBlock } from "./DecisionsKey";
import { ModelPicker, modelsFromIds } from "./ModelPicker";

type ProviderOption = AIKeyKind | "weilai";
const KINDS: ProviderOption[] = ["openrouter", "openai", "weilai", "anthropic"];
const WEILAI_BASE_URL = "https://weilai.chat/v1";
const PLACEHOLDER: Record<AIKeyKind, string> = { openrouter: "sk-or-v1-…", openai: "sk-…", anthropic: "sk-ant-…" };

export function ProviderSection({ editing, onEditingChange }: { editing: boolean; onEditingChange: (value: boolean) => void }) {
  const { t } = useTranslation(["ai", "common"]);
  const { data, isLoading, isError, refetch } = useQuery(q.aiProvider());
  const confirm = useConfirm();
  const qc = useQueryClient();

  const refresh = (p?: AIProvider) => {
    if (p) qc.setQueryData(qk.aiProvider, p);
    void qc.invalidateQueries({ queryKey: qk.aiProvider });
    void qc.invalidateQueries({ queryKey: qk.aiConfig });
    void qc.invalidateQueries({ queryKey: qk.aiModels });
    void qc.invalidateQueries({ queryKey: qk.agentSetup });
    void qc.invalidateQueries({ queryKey: qk.onboarding });
  };
  const remove = useMutation({
    mutationFn: () => api.ai.provider.remove(),
    onSuccess: () => {
      qc.setQueryData<AIProvider>(qk.aiProvider, (old) => (old ? { ...old, mode: "instance", key: null } : old));
      refresh();
      onEditingChange(false);
      toast.success(t("provider.removed"));
    },
  });

  const hasInstance = !!data?.instance_provider && data.instance_provider !== "none";
  const billing = hasInstance && !!data?.billing;
  const key = data?.key ?? null;
  const own = editing || !!key;
  const askRemove = () =>
    confirm.show(t(!hasInstance ? "provider.remove_body_no_instance" : billing ? "provider.remove_body" : "provider.remove_body_self_hosted"), () => remove.mutateAsync(), {
      title: t("provider.remove_title"),
      confirmLabel: t("provider.remove"),
      danger: true,
    });

  return (
    <Section title={t("provider.title")} description={data && brandText(t(!hasInstance ? "provider.description_workspace" : billing ? "provider.description" : "provider.description_self_hosted"))}>
      {isLoading ? (
        <div className="py-3.5">
          <Skeleton className="h-7 w-64 rounded-md" />
        </div>
      ) : isError || !data ? (
        <div role="alert" className="flex flex-wrap items-center gap-2 py-3.5 text-[12.5px] text-fg-3">
          {t("provider.load_failed")}
          <Button size="sm" onClick={() => void refetch()}>{t("common:actions.retry")}</Button>
        </div>
      ) : (
        <>
          {hasInstance ? (
            <Row label={t("provider.runs_on")}>
              <Segmented<"instance" | "own">
                value={own ? "own" : "instance"}
                onChange={(v) => {
                  if (v === "own") onEditingChange(true);
                  else if (key) askRemove();
                  else onEditingChange(false);
                }}
                options={[
                  { value: "instance", label: billing ? brandText(t("provider.balance")) : t("provider.instance") },
                  { value: "own", label: t("provider.own") },
                ]}
              />
            </Row>
          ) : !own && (
            <Row label={t("provider.no_instance")}>
              <Button size="sm" onClick={() => onEditingChange(true)}>{t("ai:settings.configure_provider")}</Button>
            </Row>
          )}
          {!own && hasInstance && (
            <p className="py-3 text-[12px] leading-[18px] text-fg-3">
              {billing ? brandText(t("provider.instance_hint", { provider: data.instance_provider })) : t("provider.instance_hint_self_hosted", { provider: data.instance_provider })}
            </p>
          )}
          {key && !editing && <SavedKey k={key} onReplace={() => onEditingChange(true)} onRemove={askRemove} />}
          {editing && (
            <KeyForm
              initialKind={key?.kind ?? (hasInstance ? "openrouter" : "openai")}
              onCancel={() => onEditingChange(false)}
              onSaved={(p) => {
                refresh(p);
                onEditingChange(false);
                toast.success(t("provider.saved"));
              }}
            />
          )}
          {own && hasInstance && <p className="py-3 text-[11.5px] leading-[17px] text-fg-4">{billing ? t("provider.stays") : t("provider.stays_self_hosted")}</p>}
          {data.decisions && <DecisionsBlock route={data.decisions} billing={data.billing} />}
        </>
      )}
    </Section>
  );
}

function useProviderName() {
  const { t } = useTranslation("ai");
  return (kind: AIKeyKind) => (kind === "openai" ? t("provider.the_endpoint") : t(`provider.kind_${kind}`));
}

export function SavedKey({ k, onReplace, onRemove }: { k: AIProviderKey; onReplace: () => void; onRemove: () => void }) {
  const { t } = useTranslation("ai");
  const providerName = useProviderName();
  const failed = k.status !== "ok";
  const name = providerName(k.kind);
  const summary =
    k.kind === "openai" && k.base_url_host
      ? t("provider.key_summary_endpoint", { host: k.base_url_host, last4: k.last4 })
      : t("provider.key_summary", { provider: t(`provider.kind_${k.kind}`), last4: k.last4 });
  const when = relLong(k.status_at ?? k.updated_at);
  return (
    <div className="flex flex-col gap-3 py-3.5">
      <div className="flex items-start gap-3.5">
        <IconTile tone={failed ? (k.status === "no_funds" ? "amber" : "red") : "gray"} className="size-9">
          <KeyRound />
        </IconTile>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-[12.5px] font-medium text-fg">{summary}</span>
            <StatusPill k={k} name={name} when={when} />
          </div>
          <div className="mt-0.5 text-[12px] leading-[18px] text-fg-3">
            {k.created_by ? t("provider.added_by", { name: k.created_by.name, when: relLong(k.created_at) }) : t("provider.added", { when: relLong(k.created_at) })}
            {k.model && (
              <>
                {" · "}
                <span className="mono text-[11.5px]">{t("provider.models_line", { model: k.model })}</span>
              </>
            )}
          </div>
        </div>
        <div className="flex shrink-0 items-center gap-1.5">
          <Button size="sm" variant="secondary" onClick={onReplace}>
            {t("provider.replace")}
          </Button>
          <Button size="sm" variant="danger" onClick={onRemove}>
            {t("provider.remove")}
          </Button>
        </div>
      </div>
      {failed && (
        <div role="alert" className={cn("flex items-start gap-2.5 rounded-md px-3 py-2.5 text-[12.5px] leading-[18px]", k.status === "no_funds" ? tone.amber.chip : tone.red.chip)}>
          <TriangleAlert className="mt-px size-3.5 shrink-0" />
          <span className="min-w-0 flex-1">{k.status === "no_funds" ? t("provider.fix_no_funds", { provider: name }) : t("provider.fix_rejected")}</span>
          <Button size="xs" variant="secondary" onClick={onReplace}>
            {t("provider.replace_key")}
          </Button>
        </div>
      )}
    </div>
  );
}

export function StatusPill({ k, name, when }: { k: { status: AIKeyStatus }; name: string; when: string }) {
  const { t } = useTranslation("ai");
  const hue = k.status === "ok" ? "green" : k.status === "no_funds" ? "amber" : "red";
  const label = k.status === "ok" ? t("provider.status_ok") : k.status === "no_funds" ? t("provider.status_no_funds", { provider: name, when }) : t("provider.status_rejected", { provider: name, when });
  return (
    <span className={cn("inline-flex h-5 items-center gap-1.5 rounded-sm px-1.5 text-[11px] font-medium", tone[hue].chip)}>
      <span className={cn("size-1.5 rounded-full", tone[hue].solid)} aria-hidden />
      {label}
    </span>
  );
}

function KeyForm({ initialKind, onCancel, onSaved }: { initialKind: AIKeyKind; onCancel: () => void; onSaved: (p: AIProvider) => void }) {
  const { t } = useTranslation("ai");
  const [option, setOption] = useState<ProviderOption>(initialKind);
  const [apiKey, setApiKey] = useState("");
  const [baseUrl, setBaseUrl] = useState("");
  const [model, setModel] = useState("");
  const [fastModel, setFastModel] = useState("");
  const [show, setShow] = useState(false);
  const [modelIds, setModelIds] = useState<string[]>([]);
  const [listing, setListing] = useState(false);
  const [result, setResult] = useState<AIProviderTest | null>(null);
  const [error, setError] = useState<string | null>(null);
  const kind = option === "weilai" ? "openai" : option;
  const base = option === "weilai" ? WEILAI_BASE_URL : baseUrl.trim();

  const body = (): AIProviderKeyInput => {
    const b: AIProviderKeyInput = { kind, api_key: apiKey.trim() };
    if (kind === "openai") {
      b.base_url = base;
      b.model = model.trim();
      if (fastModel.trim()) b.fast_model = fastModel.trim();
    }
    return b;
  };
  const clearFeedback = () => {
    setListing(false);
    setResult(null);
    setError(null);
  };
  const changed = (set: (v: string) => void) => (v: string) => {
    set(v);
    clearFeedback();
  };
  const changeConnection = (set: (v: string) => void, value: string) => {
    changed(set)(value);
    setModelIds([]);
  };

  const fetchModels = useMutation({
    mutationFn: () => api.ai.provider.models({ base_url: base, api_key: apiKey.trim() }),
    onMutate: () => {
      clearFeedback();
      setListing(true);
    },
    onSuccess: (response) => {
      setResult(response);
      if (response.ok) setModelIds(response.models);
    },
    onError: (e) => setError(errorMessage(e, t("provider.fetch_models_failed"))),
  });

  const test = useMutation({
    mutationFn: () => api.ai.provider.test(body()),
    onMutate: clearFeedback,
    onSuccess: (response) => {
      setResult(response);
      if (response.models.length) setModelIds(response.models);
    },
    onError: (e) => setError(errorMessage(e, t("provider.save_failed"))),
  });
  const save = useMutation({
    mutationFn: () => api.ai.provider.set(body()),
    onMutate: clearFeedback,
    onSuccess: onSaved,
    onError: (e) => setError(errorMessage(e, t("provider.save_failed"))),
  });

  const canList = apiKey.trim().length >= 8 && !!base;
  const ready = kind === "openai" ? canList && !!model.trim() : apiKey.trim().length >= 8;
  const busy = fetchModels.isPending || test.isPending || save.isPending;
  const canSave = ready && !busy && (listing || result?.ok !== false);
  const models = modelsFromIds(modelIds);

  return (
    <form
      className="flex flex-col"
      onSubmit={(e) => {
        e.preventDefault();
        if (canSave) save.mutate();
      }}
    >
      <Row label={t("provider.kind")} description={t(`provider.kind_${option}_hint`)} stack>
        <fieldset disabled={busy}>
          <Segmented<ProviderOption> className="flex-wrap" aria-label={t("provider.kind")} value={option} onChange={(next) => {
            if (next === option) return;
            setOption(next);
            changeConnection(setApiKey, "");
            setShow(false);
            setModel("");
            setFastModel("");
          }} options={KINDS.map((k) => ({ value: k, label: t(`provider.kind_${k}`) }))} />
        </fieldset>
      </Row>
      {kind === "openai" && (
        <Row label={t("provider.base_url")} description={t("provider.base_url_hint")} htmlFor="ai-key-base" stack>
          <TextInput
            id="ai-key-base"
            className="mono max-w-[460px]"
            inputMode="url"
            autoComplete="off"
            autoFocus={option !== "weilai"}
            spellCheck={false}
            placeholder="https://api.openai.com/v1"
            value={option === "weilai" ? WEILAI_BASE_URL : baseUrl}
            readOnly={option === "weilai"}
            disabled={busy}
            onChange={(e) => changeConnection(setBaseUrl, e.target.value)}
          />
        </Row>
      )}
      <Row label={t("provider.api_key")} description={t("provider.api_key_hint")} htmlFor="ai-key-secret" stack>
        <TextInput
          id="ai-key-secret"
          className="mono max-w-[460px]"
          type={show ? "text" : "password"}
          autoComplete="off"
          spellCheck={false}
          autoCapitalize="off"
          placeholder={PLACEHOLDER[kind]}
          value={apiKey}
          disabled={busy}
          onChange={(e) => changeConnection(setApiKey, e.target.value)}
          trailing={
            <Button type="button" size="xs" variant="ghost" square aria-label={show ? t("provider.hide_key") : t("provider.show_key")} onClick={() => setShow((v) => !v)}>
              {show ? <EyeOff /> : <Eye />}
            </Button>
          }
        />
      </Row>
      {kind === "openai" && (
        <>
          <Row label={t("provider.model")} description={t("provider.model_hint")} htmlFor="ai-key-model" stack>
            <div className="flex max-w-[460px] flex-col gap-2">
              <div className="flex flex-wrap items-center gap-2">
                <TextInput id="ai-key-model" className="mono min-w-[12rem] flex-1" autoComplete="off" spellCheck={false} placeholder="gpt-5.6-sol" value={model} disabled={busy} onChange={(e) => changed(setModel)(e.target.value)} />
                <Button type="button" size="sm" variant="secondary" disabled={!canList || busy} loading={fetchModels.isPending} onClick={() => fetchModels.mutate()}>
                  {t("provider.fetch_models")}
                </Button>
              </div>
              {models.length > 0 && (
                <ModelPicker value={model} onChange={changed(setModel)} models={models} aria-label={t("provider.model")} disabled={busy} />
              )}
            </div>
          </Row>
          <Row label={t("provider.fast_model")} description={t("provider.fast_model_hint")} htmlFor="ai-key-fast" stack>
            <div className="flex max-w-[460px] flex-col gap-2">
              <TextInput id="ai-key-fast" className="mono" autoComplete="off" spellCheck={false} value={fastModel} disabled={busy} onChange={(e) => changed(setFastModel)(e.target.value)} />
              {models.length > 0 && (
                <ModelPicker value={fastModel} onChange={changed(setFastModel)} models={models} defaultId={model} defaultLabel={t("provider.fast_model_default")} aria-label={t("provider.fast_model")} disabled={busy} />
              )}
            </div>
          </Row>
        </>
      )}
      <div className="flex flex-col gap-3 py-3.5">
        {(result || error) && <TestResult result={result} error={error} listing={listing} />}
        <div className="flex flex-wrap items-center gap-2">
          <Button type="button" variant="secondary" disabled={!ready || busy} loading={test.isPending} onClick={() => test.mutate()}>
            {test.isPending ? t("provider.testing") : t("provider.test")}
          </Button>
          <Button type="submit" variant="primary" disabled={!canSave} loading={save.isPending}>
            {t("provider.save")}
          </Button>
          <Button type="button" variant="ghost" disabled={busy} onClick={onCancel}>
            {t("provider.cancel")}
          </Button>
        </div>
      </div>
    </form>
  );
}

export function TestResult({ result, error, listing }: { result: AIProviderTest | null; error: string | null; listing?: boolean }) {
  const { t } = useTranslation("ai");
  const ok = !!result?.ok && !error;
  const text = error ?? (result?.ok
    ? (result.models.length ? t(listing ? "provider.models_loaded" : "provider.test_ok", { count: result.models.length }) : t(listing ? "provider.models_empty" : "provider.test_ok_none"))
    : result?.reason ? t(`provider.test_failure.${result.reason}`) : result?.message);
  return (
    <div role="status" aria-live="polite" className={cn("flex items-start gap-2 rounded-md px-3 py-2 text-[12.5px] leading-[18px] animate-rise-in", ok ? tone.green.chip : tone.red.chip)}>
      {ok ? <CheckCircle2 className="mt-px size-3.5 shrink-0" /> : <TriangleAlert className="mt-px size-3.5 shrink-0" />}
      <span className="min-w-0">{text}</span>
    </div>
  );
}
