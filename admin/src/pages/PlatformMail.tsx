import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Send } from "lucide-react";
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
import { api, type PlatformMailSettings } from "@/lib/api/endpoints";
import { config } from "@/lib/config";
import { q, qk } from "@/lib/queries";

type TLS = "starttls" | "tls" | "none";
type Draft = {
  use_deployment: boolean;
  signup_enabled: boolean;
  from: string;
  host: string;
  port: string;
  tls: TLS;
  username: string;
  password: string;
};

const localHost = /^(localhost|127(?:\.\d{1,3}){3}|\[::1\])$/;

export default function PlatformMail() {
  const { t } = useTranslation("platformMail");
  const settings = useQuery(q.platformMail());

  return (
    <>
      <PageHeader title={t("title")} />
      <PageBody>
        <PageColumn>
          {settings.isPending ? <Skeleton className="h-96" /> : settings.isError ? (
            <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
          ) : <MailForm saved={settings.data} />}
        </PageColumn>
      </PageBody>
    </>
  );
}

function MailForm({ saved }: { saved: PlatformMailSettings }) {
  const { t } = useTranslation(["platformMail", "common"]);
  const qc = useQueryClient();
  const [edits, setEdits] = useState<Partial<Draft>>({});
  const [recipient, setRecipient] = useState("");
  const draft: Draft = {
    use_deployment: saved.source === "deployment",
    signup_enabled: saved.signup_enabled,
    from: saved.from,
    host: saved.host,
    port: String(saved.port),
    tls: saved.tls,
    username: saved.username,
    password: "",
    ...edits,
  };
  const set = <K extends keyof Draft>(key: K, value: Draft[K]) => setEdits((previous) => ({ ...previous, [key]: value }));
  const username = draft.username.trim();
  const host = draft.host.trim();
  const port = Number(draft.port);
  const validPort = /^\d{1,5}$/.test(draft.port) && port > 0 && port <= 65535;
  const keepPassword = saved.has_password && host.toLowerCase() === saved.host.toLowerCase()
    && port === saved.port && username === saved.username;
  const needsUsername = !!draft.password && !username;
  const needsPassword = !!username && !draft.password && !keepPassword;
  const transportChanged = draft.use_deployment !== (saved.source === "deployment");
  const smtpChanged = !draft.use_deployment && (
    draft.from.trim() !== saved.from || host !== saved.host || port !== saved.port
    || draft.tls !== saved.tls || username !== saved.username || !!draft.password
  );
  const dirty = transportChanged || smtpChanged || draft.signup_enabled !== saved.signup_enabled;
  const allowNoTLS = localHost.test(new URL(config.apiUrl).hostname) && localHost.test(host) && !username;
  const needsTLS = draft.tls === "none" && !allowNoTLS;
  const canSave = dirty && (draft.use_deployment || (
    draft.from.trim() && host && validPort && !needsTLS && !needsUsername && !needsPassword
  ));
  const refresh = () => {
    void qc.invalidateQueries({ queryKey: qk.health });
    void qc.invalidateQueries({ queryKey: qk.audit });
  };
  const save = useMutation({
    mutationFn: () => {
      const source = { use_deployment: draft.use_deployment, signup_enabled: draft.signup_enabled };
      return api.platformMail.save(draft.use_deployment ? source : {
        ...source, from: draft.from.trim(), host, port, tls: draft.tls,
        username, ...(draft.password ? { password: draft.password } : {}),
      });
    },
    onMutate: () => qc.cancelQueries({ queryKey: qk.platformMail }),
    onSuccess: (settings) => {
      qc.setQueryData(qk.platformMail, settings);
      setEdits({});
      refresh();
      toast.success(t("saved"));
    },
    onError: (error) => toast.error(error),
  });
  const test = useMutation({
    mutationFn: () => api.platformMail.test({ recipient: recipient.trim() }),
    onSuccess: () => toast.success(t("testAccepted")),
    onError: (error) => toast.error(error),
    onSettled: refresh,
  });
  const busy = save.isPending || test.isPending;
  const tlsOptions = [
    { value: "starttls", label: "STARTTLS" },
    { value: "tls", label: "TLS" },
  ] satisfies { value: TLS; label: string }[];
  const driver = saved.source === "deployment" && (saved.driver === "log" || saved.driver === "smtp" || saved.driver === "ses")
    ? saved.driver : "deployment";

  return (
    <div className="grid gap-5">
      <form className="grid gap-5" onSubmit={(event) => {
        event.preventDefault();
        if (canSave && !busy) save.mutate();
      }}>
        <Section title={t("registrationSection")}>
          <div className="flex items-start justify-between gap-4">
            <div>
              <label htmlFor="platform-signup-enabled" className="text-sm font-medium">{t("allowSignup")}</label>
              <p className="text-xs leading-5 text-fg-3">{t("allowSignupHint")}</p>
            </div>
            <Switch id="platform-signup-enabled" checked={draft.signup_enabled} disabled={busy}
              onCheckedChange={(value) => set("signup_enabled", value)} aria-label={t("allowSignup")} />
          </div>
        </Section>
        <Section title={t("mailSection")}>
          <div className="grid gap-4">
            <Field label={t("source")} hint={t("mailScope")}>
              {(props) => <Select id={props.id} value={draft.use_deployment ? "deployment" : "smtp"} disabled={busy}
                onChange={(value) => set("use_deployment", value === "deployment")}
                options={[
                  { value: "deployment", label: t("deployment") },
                  { value: "smtp", label: t("customSMTP") },
                ]} />}
            </Field>
            {draft.use_deployment ? (
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                <p className="text-xs text-fg-3">{t("activeDriver", { driver: t(`drivers.${driver}`) })}</p>
                <Button variant="link" size="xs" disabled={busy} onClick={() => set("use_deployment", false)}>{t("configureSMTP")}</Button>
              </div>
            ) : (
              <>
                <Field label={t("from")} hint={t("fromHint")}>
                  {(props) => <TextInput {...props} value={draft.from} onChange={(event) => set("from", event.target.value)} maxLength={320} required disabled={busy} />}
                </Field>
                <div className="grid gap-4 sm:grid-cols-[minmax(0,1fr)_7rem_10rem]">
                  <Field label={t("host")}>
                    {(props) => <TextInput {...props} dir="ltr" value={draft.host} onChange={(event) => set("host", event.target.value)}
                      placeholder="smtp.example.com" maxLength={255} required disabled={busy} />}
                  </Field>
                  <Field label={t("port")}>
                    {(props) => <TextInput {...props} inputMode="numeric" value={draft.port} onChange={(event) => set("port", event.target.value)}
                      maxLength={5} required disabled={busy} />}
                  </Field>
                  <Field label={t("tls")} error={needsTLS ? t("smtpTLSRequired") : undefined}>
                    {(props) => <Select<TLS> id={props.id} value={draft.tls}
                      aria-describedby={props["aria-describedby"]} aria-invalid={props.invalid || undefined}
                      options={allowNoTLS || draft.tls === "none" ? [...tlsOptions, { value: "none", label: t("localNoTLS") }] : tlsOptions}
                      onChange={(value) => set("tls", value)} disabled={busy} />}
                  </Field>
                </div>
                <div className="grid gap-4 sm:grid-cols-2">
                  <Field label={t("username")} error={needsUsername ? t("smtpUsernameRequired") : undefined}>
                    {(props) => <TextInput {...props} dir="ltr" autoComplete="off" value={draft.username}
                      onChange={(event) => set("username", event.target.value)} maxLength={320} disabled={busy} />}
                  </Field>
                  <Field label={t("password")} hint={t(keepPassword ? "passwordSaved" : "smtpPasswordHint")}
                    error={needsPassword ? t("smtpPasswordRequired") : undefined}>
                    {(props) => <PasswordInput {...props} dir="ltr" autoComplete="new-password" value={draft.password}
                      onChange={(event) => set("password", event.target.value)} maxLength={4096} disabled={busy} />}
                  </Field>
                </div>
              </>
            )}
          </div>
        </Section>
        <div className="flex items-center gap-2">
          <Button type="submit" size="md" variant="primary" disabled={!canSave || busy} loading={save.isPending}>{t("common:actions.save")}</Button>
          {dirty && <Button variant="ghost" disabled={busy} onClick={() => setEdits({})}>{t("common:actions.cancel")}</Button>}
        </div>
      </form>
      <Section title={t("testSection")}>
        <form className="grid items-end gap-3 sm:grid-cols-[1fr_auto]" onSubmit={(event) => {
          event.preventDefault();
          if (recipient.trim() && !dirty && saved.driver !== "log" && !busy) test.mutate();
        }}>
          <Field label={t("recipient")} hint={saved.driver === "log" ? t("logOnly") : t("testHint")}>
            {(props) => <TextInput {...props} type="email" dir="ltr" value={recipient} onChange={(event) => setRecipient(event.target.value)}
              maxLength={320} required disabled={busy} />}
          </Field>
          <Button type="submit" size="md" icon={<Send />} disabled={!recipient.trim() || dirty || saved.driver === "log" || busy}
            loading={test.isPending}>{t("sendTest")}</Button>
        </form>
      </Section>
    </div>
  );
}
