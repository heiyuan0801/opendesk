import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { loadAgentCatalogs } from "@/i18n";
import { ApiError } from "@/lib/api/client";
import { api } from "@/lib/api/endpoints";
import type { TranslationProvider } from "@/lib/api/types";
import { ReplyTranslation, hasReplyText } from "./ReplyTranslation";

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

const original = "<p>I will check order ABC-123.</p>";
const japanese = "<p>注文 ABC-123 を確認します。</p>";
const button = (label: string) => [...document.querySelectorAll("button")].find((el) => el.textContent === label)!;

describe("a translated reply awaiting confirmation", () => {
  let root: Root | null = null;
  let qc: QueryClient | null = null;
  const onChoose = vi.fn();
  const onClose = vi.fn();

  beforeAll(async () => { await loadAgentCatalogs("en"); });
  afterEach(async () => {
    if (root) await act(async () => root!.unmount());
    root = null;
    qc?.clear();
    qc = null;
    document.body.innerHTML = "";
    vi.restoreAllMocks();
    onChoose.mockReset();
    onClose.mockReset();
  });

  async function render(customerMessage = "m1", scheduled = false, provider?: TranslationProvider) {
    if (!root) {
      const host = document.createElement("div");
      document.body.appendChild(host);
      root = createRoot(host);
      qc = new QueryClient();
    }
    await act(async () => root!.render(
      <QueryClientProvider client={qc!}>
        <ReplyTranslation ticketId="t1" provider={provider} html={original} customerLanguage={null} customerMessage={customerMessage}
          scheduled={scheduled} canSend onChoose={onChoose} onClose={onClose} />
      </QueryClientProvider>,
    ));
  }

  it("waits for the translation and sends the preview only on confirmation", async () => {
    let complete!: (value: { html: string; target_language: string }) => void;
    const pending = new Promise<{ html: string; target_language: string }>((resolve) => { complete = resolve; });
    const translate = vi.spyOn(api.ai, "translateReply").mockReturnValue(pending);
    await render();
    expect(translate).toHaveBeenCalledWith("t1", { html: original, target: undefined }, expect.any(AbortSignal));
    expect(button("Send original").disabled).toBe(true);
    expect(button("Send translation").disabled).toBe(true);
    await act(async () => { complete({ html: japanese, target_language: "ja" }); });
    await act(async () => { await vi.waitFor(() => expect(button("Send translation").disabled).toBe(false)); });
    expect(document.querySelector("[lang='ja']")?.innerHTML).toBe(japanese);
    expect(onChoose).not.toHaveBeenCalled();
    await act(async () => button("Send translation").click());
    expect(onChoose).toHaveBeenCalledExactlyOnceWith({ kind: "translated", html: japanese });
  });

  it("allows the original explicitly when the customer's language is unknown", async () => {
    vi.spyOn(api.ai, "translateReply").mockRejectedValue(new ApiError({ status: 422, code: "translation_language_unknown", detail: "Unknown" }));
    await render("m1", true);
    await act(async () => { await vi.waitFor(() => expect(document.querySelector('[role="alert"]')).toBeTruthy()); });
    expect(document.querySelector('[role="alert"]')?.textContent).toContain("could not be determined");
    expect(button("Schedule translation").disabled).toBe(true);
    expect(onChoose).not.toHaveBeenCalled();
    await act(async () => button("Schedule original").click());
    expect(onChoose).toHaveBeenCalledExactlyOnceWith({ kind: "original" });
  });

  it("clears the old preview and prepares a new one when a customer replies", async () => {
    const translate = vi.spyOn(api.ai, "translateReply")
      .mockResolvedValueOnce({ html: japanese, target_language: "ja" })
      .mockReturnValueOnce(new Promise(() => {}));
    await render();
    await act(async () => { await vi.waitFor(() => expect(button("Send translation").disabled).toBe(false)); });
    await render("m2");
    expect(translate).toHaveBeenCalledTimes(2);
    expect(button("Send translation").disabled).toBe(true);
    expect(document.querySelector("[lang='ja']")).toBeNull();
    expect(onChoose).not.toHaveBeenCalled();
  });

  it("does not reuse a translated reply from a different channel", async () => {
    const translate = vi.spyOn(api.ai, "translateReply")
      .mockResolvedValueOnce({ html: japanese, target_language: "ja" })
      .mockReturnValueOnce(new Promise(() => {}));
    await render("m1", false, "workspace_ai");
    await act(async () => { await vi.waitFor(() => expect(button("Send translation").disabled).toBe(false)); });
    await render("m1", false, "bilibili");
    expect(translate).toHaveBeenCalledTimes(2);
    expect(button("Send translation").disabled).toBe(true);
    expect(document.querySelector("[lang='ja']")).toBeNull();
  });

  it("only prepares translation for a draft with text", () => {
    expect(hasReplyText("")).toBe(false);
    expect(hasReplyText('<p>&nbsp;<img src="/image.png" alt="An inline attachment"></p>')).toBe(false);
    expect(hasReplyText('<p>See the photo. <img src="/image.png"></p>')).toBe(true);
  });
});
