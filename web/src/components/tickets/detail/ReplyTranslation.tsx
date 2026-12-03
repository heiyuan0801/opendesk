import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { balanceSpent } from "@/components/ai/ticket/errors";
import { isLanguage, languageName, translateTargets } from "@/components/ai/ticket/text";
import { htmlToPlain } from "@/components/ai/ui/diff";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Select } from "@/components/ui/select";
import { Spinner } from "@/components/ui/spinner";
import { uiLanguage } from "@/i18n";
import { isApiError } from "@/lib/api/client";
import { api } from "@/lib/api/endpoints";
import type { TranslationProvider } from "@/lib/api/types";
import { qk } from "@/lib/queries";
import { sanitizeProse } from "@/lib/sanitize";

export type ReplyTranslationChoice = { kind: "original" } | { kind: "translated"; html: string };

// Attachment and image-only replies go through the ordinary send path.
export function hasReplyText(html: string): boolean {
  return !!html.trim() && !!htmlToPlain(html).trim();
}

export function ReplyTranslation({
  ticketId, provider, html, customerLanguage, customerMessage, scheduled, canSend, onClose, onChoose,
}: {
  ticketId: string;
  provider?: TranslationProvider;
  html: string;
  customerLanguage: string | null;
  customerMessage: string | null;
  scheduled: boolean;
  canSend: boolean;
  onClose: () => void;
  onChoose: (choice: ReplyTranslationChoice) => void;
}) {
  const { t } = useTranslation("inbox");
  const qc = useQueryClient();
  const locale = uiLanguage();
  const [target, setTarget] = useState("auto");
  const result = useQuery({
    queryKey: qk.of("ai", "translate-reply", ticketId, provider, target === "auto" ? customerMessage : null, html, target),
    queryFn: async ({ signal }) => {
      const translated = await api.ai.translateReply(ticketId, { html, target: target === "auto" ? undefined : target }, signal);
      balanceSpent(qc);
      if (!translated.html.trim() || !isLanguage(translated.target_language)) throw new Error("Missing translated reply or target language");
      return { body: translated.html, language: translated.target_language };
    },
    retry: false,
    staleTime: Infinity,
    gcTime: 5 * 60_000,
  });
  const ready = result.isSuccess && !result.isFetching ? result.data : null;
  const busy = result.isPending || result.isFetching;

  return (
    <Dialog
      open
      onOpenChange={(open) => { if (!open) onClose(); }}
      title={t("composer.translation.title")}
      description={t("composer.translation.description")}
      footer={
        <>
          <Button disabled={!canSend || busy} onClick={() => onChoose({ kind: "original" })}>
            {t(scheduled ? "composer.translation.scheduleOriginal" : "composer.translation.sendOriginal")}
          </Button>
          <Button
            variant="primary"
            disabled={!canSend || !ready}
            onClick={() => { if (ready) onChoose({ kind: "translated", html: ready.body }); }}
          >
            {t(scheduled ? "composer.translation.scheduleTranslated" : "composer.translation.sendTranslated")}
          </Button>
        </>
      }
    >
      <Select
        aria-label={t("composer.translation.language")}
        value={target}
        onChange={setTarget}
        disabled={busy}
        options={[
          { value: "auto", label: t("composer.translation.customerLanguage") },
          ...translateTargets(customerLanguage, locale).map((value) => ({ value, label: languageName(value, locale) })),
        ]}
      />
      {busy ? (
        <div role="status" className="mt-3 flex items-center gap-2 text-[13px] text-fg-3">
          <Spinner className="size-4" />
          {t("composer.translation.preparing")}
        </div>
      ) : result.isError ? (
        <div role="alert" className="mt-3 flex items-start justify-between gap-2 text-[13px] text-fg-3">
          <p>{t(isApiError(result.error, "translation_language_unknown") ? "composer.translation.unknown" : "composer.translation.failed")}</p>
          <Button size="xs" variant="ghost" onClick={() => void result.refetch()}>{t("composer.translation.retry")}</Button>
        </div>
      ) : result.data ? (
        <div className="mt-3 rounded-md border border-line bg-surface p-3">
          <p className="mb-2 text-xs font-medium text-fg-3">{t("composer.translation.preview", { language: languageName(result.data.language, locale) })}</p>
          <div
            dir="auto"
            lang={result.data.language}
            data-ph-mask
            className="prose-od break-words text-[13px]"
            dangerouslySetInnerHTML={{ __html: sanitizeProse(result.data.body, { blockRemoteImages: true }).html }}
          />
        </div>
      ) : null}
    </Dialog>
  );
}
