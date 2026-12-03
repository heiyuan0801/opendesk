import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { expect, it, vi } from 'vitest';
import type { Message, Ticket, TranslationProvider } from '@/lib/api/types';
import { api } from '@/lib/api/endpoints';
import { q } from '@/lib/queries';
import { i18n } from '@/i18n';
import { useMessageTranslation } from './MessageAi';

const { features, translation } = vi.hoisted(() => ({
  features: { auto_translate_incoming: false },
  translation: { provider: "workspace_ai" as TranslationProvider, enabled: true, incoming_cache: undefined as boolean | undefined },
}));
vi.mock('@/lib/ai',()=>({useAI:()=>({enabled:translation.provider === "workspace_ai", translationEnabled:translation.enabled, config: { translation }, features})}));
vi.mock('@/lib/session',async(importOriginal)=>({...await importOriginal<typeof import('@/lib/session')>(),useRole:()=> 'agent'}));

const ticket=(language:string|null):Ticket=>({
  id: "t",
  number: 1042,
  subject: "Order 1042",
  status: "open",
  priority: "high",
  severity: null,
  channel: "email",
  mailbox_id: "mb1",
  contact: null,
  assignee: null,
  team_id: "team1",
  brand_id: "b1",
  widget_id: null,
  origin_mailbox_id: "mb1",
  received_at: "support@margin.test",
  page_url: "",
  routed: null,
  required_skills: [],
  tags: [],
  fields: {},
  sla: null,
  first_responded_at: null,
  solved_at: null,
  snoozed_until: null,
  last_message_at: "2026-10-28T09:00:00Z",
  last_customer_message_at: null,
  waiting_since: null,
  unanswered_count: 0,
  last_message_preview: "",
  last_note: null,
  message_count: 1,
  spam: false,
  csat: null,
  custom: { language },
  created_at: "2026-10-28T09:00:00Z",
  updated_at: "2026-10-28T09:00:00Z",
});

async function offered(m:Message,language:string|null){
 vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT',true);
 await i18n.changeLanguage('en');
 const qc=new QueryClient({defaultOptions:{queries:{retry:false}}});
 qc.setQueryData<Ticket>(q.ticket("t").queryKey, ticket(language));
 const host=document.createElement('div');document.body.append(host);const root=createRoot(host);
 function Probe(){const tr=useMessageTranslation(m);return <span data-offered={tr.offered} />}
 try{
  await act(async()=>root.render(<QueryClientProvider client={qc}><Probe /></QueryClientProvider>));
  return host.querySelector('span')?.getAttribute('data-offered');
 }finally{await act(async()=>root.unmount());host.remove();qc.clear();vi.unstubAllGlobals()}
}

it.each([null,'und','zxx','en','fr'])('offers translation unless the source language %s is known to match the reader',async language=>{
 const m={id:'m',ticket_id:'t',kind:'reply',direction:'inbound',body_html:'<p>Hello?</p>',body_text:'Hello?'} as Message;
 expect(await offered(m,language)).toBe(String(language!=='en'));
});

it.each([
 ["the AI agent's answer", {kind:'reply',direction:'outbound',ai:true}, true],
 ["a colleague's reply", {kind:'reply',direction:'outbound'}, true],
 ['a note', {kind:'note',direction:'outbound'}, false],
 ['a side conversation message', {kind:'note',direction:'outbound',thread_id:'th'}, false],
 ['a side conversation answer', {kind:'note',direction:'inbound',thread_id:'th'}, false],
] as const)("offers translating %s in a conversation in another language: %s",async (_name, extra, want)=>{
 const m={id:'m',ticket_id:'t',body_html:'<p>Ciao</p>',body_text:'Ciao',...extra} as unknown as Message;
 expect(await offered(m,'it')).toBe(String(want));
});

it("doesn't offer translating the team's reply in a conversation in the reader's language",async ()=>{
 const m={id:'m',ticket_id:'t',kind:'reply',direction:'outbound',body_html:'<p>Hi</p>',body_text:'Hi'} as Message;
 expect(await offered(m,'en')).toBe('false');
});

async function withVisibleTranslation(
  check: (ui: { probe: HTMLButtonElement; show: () => Promise<void>; render: () => Promise<void> }) => Promise<void>,
  { message, language = "en" }: { message?: Partial<Message>; language?: string } = {},
) {
  features.auto_translate_incoming = true;
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  let entered = () => {};
  vi.stubGlobal("IntersectionObserver", class {
    constructor(callback: (entries: { isIntersecting: boolean }[]) => void) {
      entered = () => callback([{ isIntersecting: true }]);
    }
    observe() {}
    disconnect() {}
  });
  await i18n.changeLanguage("en");
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  qc.setQueryData(q.ticket("t").queryKey, ticket(language));
  const host = document.createElement("div");
  document.body.append(host);
  const root = createRoot(host);
  const m = {
    id: "m", ticket_id: "t", kind: "reply", direction: "inbound", author: { type: "contact" },
    body_html: "<p>Bonjour</p>", body_text: "Bonjour", ...message,
  } as Message;
  function Probe() {
    const tr = useMessageTranslation(m);
    return (
      <article ref={tr.article}>
        <button type="button" onClick={tr.toggle} data-showing={tr.showing} data-offered={tr.offered} data-pending={tr.pending} data-from={tr.from}>{tr.html}</button>
      </article>
    );
  }
  const render = async () => act(async () => root.render(<QueryClientProvider client={qc}><Probe /></QueryClientProvider>));
  try {
    await render();
    const probe = host.querySelector("button")!;
    await check({ probe, show: async () => act(async () => entered()), render });
  } finally {
    await act(async () => root.unmount());
    host.remove();
    qc.clear();
    features.auto_translate_incoming = false;
    translation.provider = "workspace_ai";
    translation.enabled = true;
    translation.incoming_cache = undefined;
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  }
}

async function settleTranslation() {
  await act(async () => { await new Promise((resolve) => setTimeout(resolve, 5)); });
}

it("translates a visible customer message even when the ticket's original language matches the reader", async () => {
  translation.incoming_cache = true;
  const translate = vi.spyOn(api.ai, "translate").mockResolvedValue({ html: "<p>Hello</p>", source_language: "fr" });
  await withVisibleTranslation(async ({ probe, show }) => {
    expect(translate).not.toHaveBeenCalled();
    await show();
    await settleTranslation();
    expect(translate).toHaveBeenCalledExactlyOnceWith(
      { html: "<p>Bonjour</p>", text: undefined, target: "en", ticket_id: "t", message_id: "m" },
      expect.objectContaining({ silentPlanLimit: true }),
    );
    expect(probe.dataset.showing).toBe("true");
    expect(probe.dataset.from).toBe("fr");
    expect(probe.textContent).toBe("<p>Hello</p>");

    await act(async () => probe.click());
    expect(probe.dataset.showing).toBe("false");
    await act(async () => probe.click());
    expect(probe.dataset.showing).toBe("true");
    expect(translate).toHaveBeenCalledTimes(1);
  });
});

it.each([undefined, false])("uses the original text payload when incoming_cache is %s", async (capability) => {
  translation.incoming_cache = capability;
  const translate = vi.spyOn(api.ai, "translate").mockResolvedValue({ text: "Hello", source_language: "fr" });
  await withVisibleTranslation(async ({ probe, show }) => {
    await show();
    await settleTranslation();
    expect(translate).toHaveBeenCalledExactlyOnceWith(
      { html: undefined, text: "Bonjour", target: "en" },
      expect.objectContaining({ silentPlanLimit: true }),
    );
    expect(probe.dataset.showing).toBe("true");
  }, { message: { body_html: "" } });
});

it.each([
  ["a teammate's reply", { direction: "outbound", author: { type: "user", user: null, contact: null } }],
  ["an unverified customer reply", { auth_failed: true }],
] as const)("keeps the manual request for %s unchanged when the cache is enabled", async (_label, message) => {
  translation.incoming_cache = true;
  const translate = vi.spyOn(api.ai, "translate").mockResolvedValue({ html: "<p>Hello</p>", source_language: "fr" });
  await withVisibleTranslation(async ({ probe, show }) => {
    await show();
    expect(translate).not.toHaveBeenCalled();
    await act(async () => probe.click());
    await settleTranslation();
    expect(translate).toHaveBeenCalledExactlyOnceWith(
      { html: "<p>Bonjour</p>", text: undefined, target: "en" },
      expect.objectContaining({ silentPlanLimit: false }),
    );
  }, { message, language: "fr" });
});

it("fetches the selected channel's translation when a visible message was translated by another channel", async () => {
  const translate = vi.spyOn(api.ai, "translate")
    .mockResolvedValueOnce({ html: "<p>Workspace translation</p>", source_language: "fr" })
    .mockResolvedValueOnce({ html: "<p>Bilibili translation</p>", source_language: "fr" });
  await withVisibleTranslation(async ({ probe, show, render }) => {
    await show();
    await settleTranslation();
    expect(probe.textContent).toBe("<p>Workspace translation</p>");
    translation.provider = "bilibili";
    await render();
    await settleTranslation();
    expect(probe.textContent).toBe("<p>Bilibili translation</p>");
    expect(translate).toHaveBeenCalledTimes(2);
  });
});

it("leaves the original visible when the model detects that it matches the reader's language", async () => {
  vi.spyOn(api.ai, "translate").mockResolvedValue({ html: "<p>Original</p>", source_language: "en-US" });
  await withVisibleTranslation(async ({ probe, show }) => {
    await show();
    await settleTranslation();
    expect(probe.dataset.showing).toBe("false");
    expect(probe.dataset.offered).toBe("false");
  });
});

it("allows an explicit retry after a failed automatic translation", async () => {
  translation.incoming_cache = true;
  const translate = vi.spyOn(api.ai, "translate")
    .mockRejectedValueOnce(new Error("Model unavailable"))
    .mockResolvedValue({ html: "<p>Hello</p>", source_language: "fr" });
  await withVisibleTranslation(async ({ probe, show }) => {
    await show();
    await settleTranslation();
    expect(probe.dataset.showing).toBe("false");
    expect(probe.dataset.pending).toBe("false");
    expect(translate).toHaveBeenCalledTimes(1);

    await act(async () => probe.click());
    await settleTranslation();
    expect(translate).toHaveBeenLastCalledWith(
      { html: "<p>Bonjour</p>", text: undefined, target: "en", ticket_id: "t", message_id: "m" },
      expect.objectContaining({ silentPlanLimit: false }),
    );
    expect(translate).toHaveBeenCalledTimes(2);
    expect(probe.dataset.showing).toBe("true");
  });
});
