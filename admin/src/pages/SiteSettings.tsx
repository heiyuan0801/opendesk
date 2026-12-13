import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { ArrowRight, Upload } from "lucide-react";
import { useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { Mark } from "@/components/brand";
import { ErrorState } from "@/components/ErrorState";
import { PageBody, PageColumn, PageHeader, Section } from "@/components/layout";
import { Button } from "@/components/ui/button";
import { Field, TextInput } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { toast } from "@/components/ui/toast";
import { api, type SiteImageKind, type SiteSettings as Settings } from "@/lib/api/endpoints";
import { config } from "@/lib/config";
import { q, qk } from "@/lib/queries";

type URLField = Exclude<keyof Settings, "name" | "contactEmail">;
const images = { logo: "logoUrl", icon: "iconUrl" } as const;
const imageKinds = ["logo", "icon"] as const;
const linkFields = ["websiteUrl", "docsUrl", "termsUrl", "privacyUrl"] as const;
const urlFields = [...imageKinds.map((kind) => images[kind]), ...linkFields] as const;
const fields = ["name", "contactEmail", ...urlFields] as const;
const imageTypes = "image/png,image/jpeg,image/gif,image/webp";
const maxImageSize = 5 * 1024 * 1024;
const maxNameLength = 40;
const maxURLLength = 2048;
const maxEmailLength = 254;

function resolveURL(value: string, field: URLField): string | undefined {
  if (!value || value.length > maxURLLength || /[\\\p{Cc}]/u.test(value) || (field === "docsUrl" && /[?#]/.test(value))) return;
  try {
    if (value.startsWith("/") && !value.startsWith("//")) return new URL(value, config.appUrl).href;
    if (!/^https?:\/\//i.test(value)) return;
    const url = new URL(value);
    if (url.username || url.password || !url.hostname) return;
    const local = /^(localhost|127(?:\.\d{1,3}){3}|\[::1\])$/.test(url.hostname);
    if (url.protocol === "https:" || (url.protocol === "http:" && local)) return url.href;
  } catch {
    return undefined;
  }
}

export default function SiteSettings() {
  const { t } = useTranslation("siteSettings");
  const settings = useQuery(q.siteSettings());

  return (
    <>
      <PageHeader title={t("title")} />
      <PageBody>
        <PageColumn>
          {settings.isPending ? <Skeleton className="h-96" /> : settings.isError ? (
            <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
          ) : <SettingsForm saved={settings.data} />}
        </PageColumn>
      </PageBody>
    </>
  );
}

function SettingsForm({ saved }: { saved: Settings }) {
  const { t } = useTranslation(["siteSettings", "common"]);
  const qc = useQueryClient();
  const [edits, setEdits] = useState<Partial<Settings>>({});
  const draft = { ...saved, ...edits };
  const setField = (field: keyof Settings, value: string) => setEdits((previous) => ({ ...previous, [field]: value }));
  const normalized = { ...draft };
  for (const field of fields) normalized[field] = draft[field]?.trim() ?? "";
  const dirty = fields.some((field) => normalized[field] !== (saved[field] ?? ""));
  const nameValid = Boolean(normalized.name) && [...normalized.name].length <= maxNameLength && !/\p{Cc}/u.test(normalized.name);
  const badLinks = new Set(urlFields.filter((field) => normalized[field] && !resolveURL(normalized[field], field)));
  const email = normalized.contactEmail ?? "";
  const badEmail = Boolean(email) && (email.length > maxEmailLength || !/^[^\s@<>,]+@[^\s@<>,]+$/.test(email));
  const canSave = dirty && nameValid && !badEmail && badLinks.size === 0;
  const save = useMutation({
    mutationFn: () => api.siteSettings.save(normalized),
    onMutate: () => qc.cancelQueries({ queryKey: qk.siteSettings }),
    onSuccess: (settings) => {
      qc.setQueryData(qk.siteSettings, settings);
      setEdits({});
      void qc.invalidateQueries({ queryKey: qk.sitePolicies });
      void qc.invalidateQueries({ queryKey: qk.audit });
      window.dispatchEvent(new CustomEvent("opendesk:site-brand", { detail: settings }));
      toast.success(t("saved"));
    },
    onError: (error) => toast.error(error),
  });
  const upload = useMutation({
    mutationFn: ({ kind, file }: { kind: SiteImageKind; file: File }) => api.siteSettings.upload(kind, file),
    onSuccess: ({ url }, { kind }) => setField(images[kind], url),
    onError: (error) => toast.error(error),
  });
  const busy = save.isPending || upload.isPending;
  const stageImage = (kind: SiteImageKind, file: File) => {
    if (file.size > maxImageSize || (file.type && !imageTypes.split(",").includes(file.type))) {
      toast.error(t("invalidImage"));
      return;
    }
    upload.mutate({ kind, file });
  };

  function urlInput(field: URLField) {
    return (
      <Field label={t(`fields.${field}`)} hint={field === "docsUrl" ? t("docsHint") : undefined}
        error={badLinks.has(field) ? t(field === "docsUrl" ? "invalidDocsURL" : "invalidURL") : undefined}>
        {(props) => <TextInput {...props} dir="ltr" inputMode="url" autoComplete="off" spellCheck={false} disabled={busy}
          value={draft[field] ?? ""} onChange={(event) => setField(field, event.target.value)} />}
      </Field>
    );
  }

  return (
    <form className="grid min-w-0 items-start gap-5 lg:grid-cols-[minmax(0,1fr)_300px]" noValidate onSubmit={(event) => {
      event.preventDefault();
      if (canSave && !busy) save.mutate();
    }}>
      <div className="flex min-w-0 flex-col gap-5">
        <Section title={t("branding")}>
          <div className="flex flex-col gap-4">
            <Field label={t("fields.name")} error={!nameValid && edits.name !== undefined ? t("invalidName", { max: maxNameLength }) : undefined}>
              {(props) => <TextInput {...props} dir="auto" value={draft.name} onChange={(event) => setField("name", event.target.value)} disabled={busy} required />}
            </Field>
            {imageKinds.map((kind) => (
              <div key={kind} className="grid items-end gap-2 sm:grid-cols-[minmax(0,1fr)_auto]">
                {urlInput(images[kind])}
                <ImageUpload kind={kind} busy={busy} loading={upload.isPending && upload.variables.kind === kind} onFile={(file) => stageImage(kind, file)} />
              </div>
            ))}
            <p className="text-xs text-fg-3">{t("imageHint")}</p>
          </div>
        </Section>
        <Section title={t("links")}>
          <div className="grid gap-4">
            <Field label={t("fields.contactEmail")} hint={t("contactEmailHint")} error={badEmail ? t("invalidEmail") : undefined}>
              {(props) => <TextInput {...props} type="email" dir="ltr" autoComplete="off" spellCheck={false} disabled={busy}
                value={draft.contactEmail ?? ""} onChange={(event) => setField("contactEmail", event.target.value)} />}
            </Field>
            {linkFields.map((field) => <div key={field}>{urlInput(field)}</div>)}
            <p className="text-xs leading-5 text-fg-3">{t("policyHint")}</p>
            <Button asChild variant="link" className="justify-self-start"><Link to="/site-policies">{t("editPolicies")}<ArrowRight /></Link></Button>
          </div>
        </Section>
        <div className="flex items-center gap-2">
          <Button type="submit" size="md" variant="primary" disabled={!canSave || busy} loading={save.isPending}>{t("common:actions.save")}</Button>
          {dirty && <Button variant="ghost" disabled={busy} onClick={() => setEdits({})}>{t("common:actions.cancel")}</Button>}
        </div>
      </div>
      <BrandPreview settings={normalized} />
    </form>
  );
}

function ImageUpload({ kind, busy, loading, onFile }: { kind: SiteImageKind; busy: boolean; loading: boolean; onFile: (file: File) => void }) {
  const { t } = useTranslation("siteSettings");
  const picker = useRef<HTMLInputElement>(null);
  return (
    <>
      <input type="file" ref={picker} accept={imageTypes} disabled={busy} hidden onChange={(event) => {
        const file = event.currentTarget.files?.[0];
        event.currentTarget.value = "";
        if (file) onFile(file);
      }} />
      <Button size="md" className="justify-self-start" icon={<Upload />} disabled={busy} loading={loading} onClick={() => picker.current?.click()}>
        {t(`upload.${kind}`)}
      </Button>
    </>
  );
}

function BrandPreview({ settings }: { settings: Settings }) {
  const { t } = useTranslation("siteSettings");
  const logo = resolveURL(settings.logoUrl ?? "", "logoUrl");
  const icon = resolveURL(settings.iconUrl ?? "", "iconUrl");
  const name = settings.name || t("fields.name");
  return (
    <Section title={t("preview")} className="lg:sticky lg:top-0">
      <div className="space-y-3">
        <div aria-label={t("previewLogo")} className="flex min-w-0 items-center gap-2 rounded-md border border-line px-3 py-3">
          {logo ? <PreviewImage key={logo} url={logo} className="h-8 w-auto max-w-full object-contain" /> : <><Mark className="size-6 shrink-0" /><span dir="auto" className="truncate text-sm font-semibold">{name}</span></>}
        </div>
        <div aria-label={t("previewTab")} className="flex min-w-0 items-center gap-2 rounded-md bg-sunken px-3 py-2">
          {icon ? <PreviewImage key={icon} url={icon} className="size-4 shrink-0 object-contain" /> : <Mark className="size-4 shrink-0" />}
          <span dir="auto" className="truncate text-xs text-fg-2">{name}</span>
        </div>
      </div>
    </Section>
  );
}

function PreviewImage({ url, className }: { url: string; className: string }) {
  const { t } = useTranslation("siteSettings");
  const [failed, setFailed] = useState(false);
  return failed ? <span className="text-xs text-fg-3">{t("previewError")}</span> : (
    <img src={url} alt="" className={className} referrerPolicy="no-referrer" onError={() => setFailed(true)} />
  );
}
