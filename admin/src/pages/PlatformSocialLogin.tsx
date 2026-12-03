import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { ErrorState } from "@/components/ErrorState";
import { PageBody, PageColumn, PageHeader, Section } from "@/components/layout";
import { Button } from "@/components/ui/button";
import { CopyField } from "@/components/ui/copy-button";
import { Field, PasswordInput, TextInput } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { toast } from "@/components/ui/toast";
import { api, type SocialLoginProvider, type SocialLoginProviderKey, type SocialLoginUpdate } from "@/lib/api/endpoints";
import { q, qk } from "@/lib/queries";

const providerNames: Record<SocialLoginProviderKey, string> = { google: "Google", github: "GitHub", x: "X" };

export default function PlatformSocialLogin() {
  const { t } = useTranslation("platformSocialLogin");
  const settings = useQuery(q.platformSocialLogin());

  return (
    <>
      <PageHeader title={t("title")} />
      <PageBody>
        <PageColumn>
          <p className="mb-4 max-w-3xl text-sm leading-6 text-fg-2">{t("description")}</p>
          {settings.isPending ? <Skeleton className="h-80" /> : settings.isError ? (
            <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />
          ) : (
            <div className="grid max-w-3xl gap-5">
              {settings.data.providers.map((provider) => <ProviderForm key={provider.provider} provider={provider} />)}
            </div>
          )}
        </PageColumn>
      </PageBody>
    </>
  );
}

function ProviderForm({ provider }: { provider: SocialLoginProvider }) {
  const { t } = useTranslation(["platformSocialLogin", "common"]);
  const client = useQueryClient();
  const [edits, setEdits] = useState<Partial<SocialLoginUpdate>>({});
  const name = providerNames[provider.provider];
  const enabled = edits.enabled ?? provider.enabled;
  const clientID = (edits.client_id ?? provider.client_id).trim();
  const clientSecret = edits.client_secret?.trim() ?? "";
  const dirty = enabled !== provider.enabled || clientID !== provider.client_id || clientSecret !== "";
  const needsNewSecret = clientID !== "" && clientID !== provider.client_id && provider.secret_set;
  const valid = (!enabled || !!clientID && (provider.secret_set || !!clientSecret)) &&
    (!needsNewSecret || !!clientSecret) && (!clientSecret || !!clientID) &&
    !/[\s\p{Cc}]/u.test(clientID + clientSecret);

  const save = useMutation({
    mutationFn: () => api.platformSocialLogin.save(provider.provider, {
      enabled, client_id: clientID, ...(clientSecret && { client_secret: clientSecret }),
    }),
    onMutate: () => client.cancelQueries({ queryKey: qk.platformSocialLogin }),
    onSuccess: (updated) => {
      client.setQueryData<{ providers: SocialLoginProvider[] }>(qk.platformSocialLogin, (old) =>
        old && { providers: old.providers.map((row) => row.provider === updated.provider ? updated : row) });
      setEdits({});
      void client.invalidateQueries({ queryKey: qk.audit });
      toast.success(t("saved", { provider: name }));
    },
    onError: (error) => toast.error(error),
  });

  return (
    <Section title={name}>
      <form className="grid gap-4" onSubmit={(event) => {
        event.preventDefault();
        if (dirty && valid && !save.isPending) save.mutate();
      }}>
        <div className="flex items-center justify-between gap-3 rounded-md border border-line px-3 py-2.5">
          <label className="text-[13px] font-medium" htmlFor={`enable-${provider.provider}`}>{t("enabled", { provider: name })}</label>
          <Switch id={`enable-${provider.provider}`} checked={enabled} disabled={save.isPending}
            onCheckedChange={(value) => setEdits({ ...edits, enabled: value })} />
        </div>
        <div className="grid gap-1.5">
          <span className="text-[12.5px] font-medium">{t("callback")}</span>
          <CopyField value={provider.callback_url} />
          {provider.provider === "x" && <p className="text-xs leading-5 text-fg-3">{t("xHint")}</p>}
        </div>
        <Field label={t("clientId")}>
          {(props) => <TextInput {...props} dir="ltr" autoComplete="off" spellCheck={false} disabled={save.isPending}
            maxLength={500} value={edits.client_id ?? provider.client_id}
            onChange={(event) => setEdits({ ...edits, client_id: event.target.value })} />}
        </Field>
        <Field label={t("clientSecret")} hint={provider.secret_set ? t("keepSecret") : undefined}>
          {(props) => <PasswordInput {...props} dir="ltr" autoComplete="new-password" spellCheck={false} disabled={save.isPending}
            maxLength={1000} value={edits.client_secret ?? ""}
            onChange={(event) => setEdits({ ...edits, client_secret: event.target.value })} />}
        </Field>
        {dirty && !valid && <p className="text-xs text-fg-3">{t("credentialsHint")}</p>}
        <div className="flex gap-2">
          <Button type="submit" variant="primary" disabled={!dirty || !valid || save.isPending} loading={save.isPending}>
            {t("common:actions.save")}
          </Button>
          {dirty && <Button variant="ghost" onClick={() => setEdits({})} disabled={save.isPending}>{t("common:actions.cancel")}</Button>}
        </div>
      </form>
    </Section>
  );
}
