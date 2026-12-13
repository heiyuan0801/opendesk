import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { ExternalLink, Languages } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { ErrorState } from "@/components/ErrorState";
import { Notice, PageBody, PageColumn, PageHeader, Section } from "@/components/layout";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { useConfirm } from "@/components/ui/confirm";
import { Dialog } from "@/components/ui/dialog";
import { Field, Textarea, TextInput } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { toast } from "@/components/ui/toast";
import { api, SITE_POLICY_KINDS, type PolicyText, type SitePolicies as PolicyData, type SitePolicyChange, type SitePolicyDocument, type SitePolicyKind } from "@/lib/api/endpoints";
import { heykefuPolicyDrafts } from "@/lib/heykefuPolicyDrafts";
import { q, qk } from "@/lib/queries";

const MAX_TITLE = 200;
const MAX_BODY = 16_000;

function draftOf(doc: SitePolicyDocument | undefined): PolicyText {
  return { title: doc?.draft_title ?? "", body: doc?.draft_body ?? "" };
}

function publicURL(base: string, kind: SitePolicyKind, language: string): string | undefined {
  try {
    const url = new URL(`/policies/${kind}`, base);
    if (url.protocol !== "https:" && url.protocol !== "http:") return;
    url.searchParams.set("lang", language);
    return url.href;
  } catch {
    return undefined;
  }
}

export default function SitePolicies() {
  const { t } = useTranslation(["sitePolicies", "shell"]);
  const policies = useQuery(q.sitePolicies());

  return (
    <>
      <PageHeader title={t("title")} actions={
        <Button asChild variant="ghost"><Link to="/site-settings">{t("shell:nav.siteSettings")}</Link></Button>
      } />
      <PageBody>
        <PageColumn>
          {policies.isPending ? <Skeleton className="h-96" /> : policies.isError ? (
            <ErrorState error={policies.error} onRetry={() => void policies.refetch()} />
          ) : <PolicyEditors data={policies.data} />}
        </PageColumn>
      </PageBody>
    </>
  );
}

function PolicyEditors({ data }: { data: PolicyData }) {
  const { t, i18n } = useTranslation("sitePolicies");
  const qc = useQueryClient();
  const confirm = useConfirm();
  const [kind, setKind] = useState<SitePolicyKind>("privacy");
  const [language, setLanguage] = useState(() => data.languages.find(({ code }) => code === i18n.resolvedLanguage)?.code ?? "en");
  const [edits, setEdits] = useState<Record<string, PolicyText>>({});
  const doc = data.documents.find((entry) => entry.kind === kind && entry.language === language);
  const key = `${kind}:${language}`;
  const saved = draftOf(doc);
  const draft = edits[key] ?? saved;
  const content = { title: draft.title.trim(), body: draft.body.trim() };
  const suggested = heykefuPolicyDrafts[language]?.[kind];
  const canLoadDraft = suggested && !content.title && !content.body;
  const dirty = draft.title !== saved.title || draft.body !== saved.body;
  const published = Boolean(doc?.published_at);
  const changedSincePublishing = published && (draft.title !== doc?.published_title || draft.body !== doc?.published_body);
  const previewURL = published ? publicURL(data.public_base_url, kind, language) : undefined;
  const tooLong = [...content.title].length > MAX_TITLE || [...content.body].length > MAX_BODY;
  const complete = Boolean(content.title && content.body);
  const languageOptions = data.languages.map(({ code, name }) => ({ value: code, label: name }));
  const updateDraft = (value: PolicyText) => setEdits((previous) => ({ ...previous, [key]: value }));

  const save = useMutation({
    mutationFn: (change: SitePolicyChange) => api.sitePolicies.save(kind, language, change),
    onMutate: () => qc.cancelQueries({ queryKey: qk.sitePolicies }),
    onSuccess: (document, { action }) => {
      qc.setQueryData<PolicyData>(qk.sitePolicies, (previous) => previous && {
        ...previous,
        documents: [...previous.documents.filter((item) => item.kind !== document.kind || item.language !== document.language), document],
      });
      if (action !== "unpublish") {
        setEdits((previous) => {
          const next = { ...previous };
          delete next[key];
          return next;
        });
      }
      toast.success(t(`saved.${action}`));
    },
  });

  const sourceOptions = data.languages.flatMap(({ code, name }) => {
    if (code === language) return [];
    const other = data.documents.find((entry) => entry.kind === kind && entry.language === code);
    let content = draftOf(other);
    if (!content.title.trim() || !content.body.trim()) {
      content = { title: other?.published_title ?? "", body: other?.published_body ?? "" };
    }
    return content.title.trim() && content.body.trim() ? [{ code, name, content }] : [];
  });

  return (
    <div className="grid min-w-0 items-start gap-5 lg:grid-cols-[minmax(0,1fr)_320px]">
      <Section title={t("editor")} actions={<Badge tone={published ? "green" : "gray"}>{t(published ? "published" : "unpublished")}</Badge>}>
        <div className="flex flex-col gap-4">
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label={t("documentType")}>
              {({ id }) => <Select id={id} value={kind} onChange={setKind} disabled={save.isPending}
                options={SITE_POLICY_KINDS.map((value) => ({ value, label: t(`kinds.${value}`) }))} />}
            </Field>
            <Field label={t("language")}>
              {({ id }) => <Select id={id} value={language} onChange={setLanguage} disabled={save.isPending} options={languageOptions} />}
            </Field>
          </div>
          {canLoadDraft && (
            <Button variant="secondary" className="self-start" disabled={save.isPending} onClick={() => updateDraft(suggested)}>
              {t("loadDraft")}
            </Button>
          )}
          <Field label={t("documentTitle")}>
            {(field) => <TextInput {...field} value={draft.title} onChange={(event) => updateDraft({ ...draft, title: event.target.value })} disabled={save.isPending} dir="auto" required />}
          </Field>
          <Field label={t("body")} hint={t("bodyHint")}>
            {(field) => <Textarea {...field} rows={14} value={draft.body} onChange={(event) => updateDraft({ ...draft, body: event.target.value })} disabled={save.isPending} dir="auto" required />}
          </Field>
          {suggested && /\[[^\]\n]+\]|【[^】\n]+】/.test(draft.body) && <p className="text-[12px] text-fg-3">{t("reviewDraft")}</p>}
          {tooLong && <Notice>{t("lengthError", { titleMax: MAX_TITLE, bodyMax: MAX_BODY })}</Notice>}
          {changedSincePublishing && <p className="text-[12px] text-fg-3">{t("changesToPublish")}</p>}
          <div className="flex flex-wrap items-center gap-2">
            <Button disabled={!dirty || !complete || tooLong || save.isPending} loading={save.isPending && save.variables.action === "draft"}
              onClick={() => save.mutate({ action: "draft", ...content }, { onError: (error) => toast.error(error) })}>{t("saveDraft")}</Button>
            <Button variant="primary" disabled={!complete || tooLong || (published && !changedSincePublishing) || save.isPending}
              loading={save.isPending && save.variables.action === "publish"}
              onClick={() => save.mutate({ action: "publish", ...content }, { onError: (error) => toast.error(error) })}>{t("publish")}</Button>
            {published && <Button variant="danger" disabled={save.isPending}
              onClick={() => confirm.show(t("unpublishDescription"), () => save.mutateAsync({ action: "unpublish" }), {
                title: t("unpublish"), confirmLabel: t("unpublish"), danger: true,
              })}>{t("unpublish")}</Button>}
          </div>
          {previewURL && <Button asChild variant="link" className="self-start">
            <a href={previewURL} target="_blank" rel="noopener noreferrer"><ExternalLink />{t("openPublished")}</a>
          </Button>}
        </div>
      </Section>
      <PolicyTranslation key={key} language={language} options={sourceOptions} available={data.translation_available}
        disabled={save.isPending} onApply={updateDraft} />
    </div>
  );
}

type TranslationSource = { code: string; name: string; content: PolicyText };

function PolicyTranslation({ language, options, available, disabled, onApply }: {
  language: string;
  options: TranslationSource[];
  available: boolean;
  disabled: boolean;
  onApply: (text: PolicyText) => void;
}) {
  const { t } = useTranslation("sitePolicies");
  const [sourceCode, setSourceCode] = useState<string>();
  const [preview, setPreview] = useState<PolicyText | null>(null);
  const source = options.find(({ code }) => code === sourceCode) ?? options[0];
  const translate = useMutation({
    mutationFn: ({ code, content }: TranslationSource) => api.sitePolicies.translate({ ...content, source_language: code, target_language: language }),
    onSuccess: (text) => setPreview(text),
    onError: (error) => toast.error(error),
  });

  return (
    <>
      <Section title={t("translation")}>
        {!available || !source ? (
          <p className="text-[12px] leading-5 text-fg-3">{t(available ? "sourceMissing" : "translationUnavailable")}</p>
        ) : (
          <div className="flex flex-col items-start gap-3">
            <Field label={t("sourceLanguage")} className="w-full">
              {({ id }) => <Select id={id} value={source.code} onChange={setSourceCode} disabled={disabled || translate.isPending}
                options={options.map(({ code, name }) => ({ value: code, label: name }))} />}
            </Field>
            <Button icon={<Languages />} onClick={() => translate.mutate(source)} disabled={disabled} loading={translate.isPending}>{t("generate")}</Button>
          </div>
        )}
      </Section>
      {preview && <Dialog open title={t("translationPreview")} onOpenChange={(open) => { if (!open) setPreview(null); }}
        footer={<Button variant="primary" disabled={disabled} onClick={() => { onApply(preview); setPreview(null); }}>{t("applyTranslation")}</Button>}>
        <div className="space-y-3" dir="auto">
          <p className="break-words text-[13px] font-semibold">{preview.title}</p>
          <p className="max-h-[45vh] overflow-auto whitespace-pre-wrap break-words text-[13px] text-fg-2">{preview.body}</p>
        </div>
      </Dialog>}
    </>
  );
}
