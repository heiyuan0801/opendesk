// Per-message AI: translate a reply, the customer's or the team's own (the AI agent's
// answer, a colleague's), into the reader's language (the app's), offered whenever the
// message isn't known to be in it already, and label answers the widget bot wrote.

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type RefObject } from "react";
import { useTranslation } from "react-i18next";
import type { Message, Ticket } from "@/lib/api/types";
import { inWorkspace, scopeWorkspace } from "@/lib/api/client";
import { api } from "@/lib/api/endpoints";
import { useAI } from "@/lib/ai";
import { q, qk } from "@/lib/queries";
import { useRole, useSession, atLeast } from "@/lib/session";
import { cn } from "@/lib/cn";
import { AI_TONE, tone } from "@/lib/tones";
import { Spinner } from "@/components/ui/spinner";
import { Tooltip } from "@/components/ui/tooltip";
import { AiIcon, AiTooltip } from "../bits";
import { balanceSpent, reportAiError } from "./errors";
import { uiLanguage } from "@/i18n";
import { detectedMessageLanguage, isAiMessage, isForeign, isLanguage, languageName, messageLanguage, streamTextToHtml } from "./text";

// Keep a scroll through a long thread from issuing a burst of background requests.
const queuedTranslations: (() => void)[] = [];
let activeTranslations = 0;

async function translateInBackground<T>(signal: AbortSignal, run: () => Promise<T>): Promise<T> {
  signal.throwIfAborted();
  if (activeTranslations >= 2) {
    await new Promise<void>((resolve, reject) => {
      const start = () => {
        signal.removeEventListener("abort", cancel);
        activeTranslations++;
        resolve();
      };
      const cancel = () => {
        const index = queuedTranslations.indexOf(start);
        if (index !== -1) queuedTranslations.splice(index, 1);
        reject(signal.reason);
      };
      signal.addEventListener("abort", cancel, { once: true });
      queuedTranslations.push(start);
    });
  } else {
    activeTranslations++;
  }
  try {
    signal.throwIfAborted();
    return await run();
  } finally {
    activeTranslations--;
    queuedTranslations.shift()?.();
  }
}

export type MessageTranslation = {
  /** Whether a translation is offered. */
  offered: boolean;
  /** The message's detected language, or null when none was detected. */
  from: string | null;
  /** The reader's language, the translation's target. */
  to: string;
  showing: boolean;
  pending: boolean;
  html: string | null;
  toggle: () => void;
  article: RefObject<HTMLElement | null>;
};

export function useMessageTranslation(m: Message): MessageTranslation {
  const { t } = useTranslation("aiTicket");
  const ai = useAI();
  const role = useRole();
  const account = useSession((s) => s.user?.id);
  const workspace = scopeWorkspace();
  const qc = useQueryClient();
  // The message list doesn't carry the ticket; read the cached one (subscribing, never fetching).
  const { data: byId } = useQuery({ ...q.ticket(m.ticket_id), enabled: false });
  const ticket = byId ?? qc.getQueriesData<Ticket>({ queryKey: qk.of("tickets", "detail") }).find(([, d]) => d?.id === m.ticket_id)?.[1];
  const article = useRef<HTMLElement>(null);
  const explicit = useRef(false);
  const [seen, setSeen] = useState(false);
  const [choice, setChoice] = useState<"original" | "translated" | null>(null);
  const detected = detectedMessageLanguage(m);
  const lang = messageLanguage(m, ticket);
  const ours = uiLanguage();
  const body = m.body_html || m.body_text;
  const eligible = ai.translationEnabled && atLeast(role, "agent") && m.kind === "reply" && !m.thread_id && !m.deleted_at && !m.sent_as_reply_id && !!body?.trim();
  const customerInbound = m.direction === "inbound" && m.author?.type === "contact" && !m.auth_failed;
  const cacheableIncoming = ai.config?.translation?.incoming_cache === true &&
    eligible && customerInbound && !m.purged_at && !!m.ticket_id && !!m.id;
  // The language can change within a thread. Only skip a known same-language
  // incoming message on the strength of that message's own detection.
  const automatic = eligible && ai.features?.auto_translate_incoming === true && customerInbound &&
    !!m.body_text?.trim() && (!isLanguage(detected) || isForeign(detected, ours));
  // Either side's reply: the team reads what the AI agent or a colleague wrote in the
  // customer's language too. Without a detected language, offer it anyway.
  const manualOffered = eligible && (!isLanguage(lang) || isForeign(lang, ours));

  useEffect(() => {
    const node = article.current;
    if (!automatic || seen || !node || typeof IntersectionObserver === "undefined") return;
    const io = new IntersectionObserver((entries) => {
      if (!entries.some((entry) => entry.isIntersecting)) return;
      io.disconnect();
      setSeen(true);
    });
    io.observe(node);
    return () => io.disconnect();
  }, [automatic, seen]);

  const queryKey = qk.of("ai", "translate", m.id, ours, account, ai.config?.translation?.provider, m.body_html ? "html" : "text", body);
  const res = useQuery({
    queryKey,
    queryFn: ({ signal }) => {
      const manual = explicit.current;
      const run = async () => {
        const r = await api.ai.translate(
          {
            html: m.body_html || undefined, text: m.body_html ? undefined : m.body_text, target: ours,
            ...(cacheableIncoming ? { ticket_id: m.ticket_id, message_id: m.id } : {}),
          },
          { workspace: workspace ?? false, as: account, signal, silentPlanLimit: !manual },
        );
        inWorkspace(workspace, () => balanceSpent(qc));
        const from = isLanguage(r.source_language) ? r.source_language : null;
        const html = from && !isForeign(from, ours) ? null : (r.html ?? streamTextToHtml(r.text ?? ""));
        return { from, html };
      };
      return manual ? run() : translateInBackground(signal, run);
    },
    enabled: automatic && seen && qc.getQueryState(queryKey)?.status !== "error",
    staleTime: Infinity,
    gcTime: 30 * 60_000,
    retry: false,
    retryOnMount: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });

  const html = res.data?.html ?? null;
  const offered = (manualOffered || automatic) && res.data?.html !== null;
  const showing = offered && !!html && (choice === "translated" || (choice === null && automatic && seen));
  const source = res.data?.from ?? detected ?? (automatic ? null : lang);
  return {
    offered,
    from: offered && isLanguage(source) ? source : null,
    to: ours,
    showing,
    pending: offered && res.isFetching,
    html,
    article,
    toggle: () => {
      if (!offered || res.isFetching || explicit.current) return;
      setChoice(showing ? "original" : "translated");
      if (html) return;
      explicit.current = true;
      void res.refetch({ throwOnError: true })
        .catch((e: unknown) => reportAiError(e, t("message.failed")))
        .finally(() => { explicit.current = false; });
    },
  };
}

/** The small "Translate" control in a message header. */
export function TranslateButton({ tr }: { tr: MessageTranslation }) {
  const { t } = useTranslation("aiTicket");
  if (!tr.offered || tr.showing) return null;
  const label = tr.pending ? t("message.translating") : tr.showing ? t("message.showOriginal") : tr.html ? t("message.showTranslation") : t("message.translate");
  const button = (
    <button
      type="button"
      onClick={tr.toggle}
      disabled={tr.pending}
      aria-pressed={tr.showing}
      className="flex h-5 shrink-0 items-center gap-1 rounded px-1.5 text-[11px] text-fg-3 opacity-80 transition-opacity hover:bg-hover hover:text-fg hover:opacity-100 group-hover/msg:opacity-100 disabled:opacity-60"
    >
      {tr.pending ? <Spinner className="size-3" /> : <AiIcon className="size-3" />}
      {label}
    </button>
  );
  if (tr.html) return button;
  return (
    <AiTooltip feature="translate" label={tr.from ? t("message.translateHint", { language: languageName(tr.from, tr.to) })
      : t("message.translateInto", { language: languageName(tr.to, tr.to) })}>
      {button}
    </AiTooltip>
  );
}

/** "Translated from Spanish" line shown above a translated body. */
export function TranslatedNote({ tr }: { tr: MessageTranslation }) {
  const { t } = useTranslation("aiTicket");
  if (!tr.showing || !tr.offered) return null;
  return (
    <p className="mb-1.5 flex items-center gap-1.5 text-[11px] text-fg-4">
      <AiIcon className="size-3" />
      {tr.from ? t("message.translatedFrom", { language: languageName(tr.from, tr.to) })
        : t("message.translatedInto", { language: languageName(tr.to, tr.to) })}
      <span aria-hidden>·</span>
      <button type="button" onClick={tr.toggle} className="underline-offset-2 hover:text-fg hover:underline">
        {t("message.showOriginal")}
      </button>
    </p>
  );
}

/** A quiet "AI" label next to the author of a widget bot answer. */
export function AiAuthorLabel({ m }: { m: Message }) {
  const { t } = useTranslation("aiTicket");
  // An API key that speaks as a bot is an AI of the team's own (contracts/api.md "API keys").
  const viaKey = !m.ai && m.author.type === "api" && !!m.author.bot;
  if (!isAiMessage(m) && !viaKey) return null;
  return (
    <Tooltip content={viaKey ? t("message.apiBotHint", { key: m.author.api_key?.name ?? "API" }) : t("message.aiHint")}>
      <span className={cn("inline-flex h-4 shrink-0 items-center gap-1 rounded-sm px-1 text-[10px] font-medium", tone[AI_TONE].chip)}>
        <AiIcon className="size-2.5 text-current" />
        {t("message.aiLabel")}
      </span>
    </Tooltip>
  );
}
