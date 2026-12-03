import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, expect, it } from "vitest";
import "@/i18n";
import { ConfirmProvider } from "@/components/ui/confirm";
import { TooltipProvider } from "@/components/ui/tooltip";
import { qk } from "@/lib/queries";
import AiClients from "./AiClients";

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

let root: Root | undefined;
let host: HTMLDivElement | undefined;

afterEach(async () => {
  await act(async () => root?.unmount());
  host?.remove();
  root = undefined;
  host = undefined;
});

async function render(tools: unknown) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  queryClient.setQueryData(qk.aiClientServer, { url: "https://desk.example/mcp", tools });
  queryClient.setQueryData(qk.aiClientConnections, []);
  const container = document.createElement("div");
  host = container;
  document.body.appendChild(container);
  const page = createRoot(container);
  root = page;
  await act(async () => page.render(
    <QueryClientProvider client={queryClient}>
      <TooltipProvider><ConfirmProvider><AiClients /></ConfirmProvider></TooltipProvider>
    </QueryClientProvider>,
  ));
  return container;
}

it("renders tools with and without required scopes from older servers", async () => {
  const { textContent } = await render([
    { name: "find_api", description: "Find routes.", scopes: null, read_only: true },
    { name: "search_tickets", description: "Search tickets.", scopes: ["tickets:read"], read_only: true },
  ]);
  expect(textContent).toContain("find_api");
  expect(textContent).toContain("search_tickets");
  expect(textContent).toContain("tickets:read");
});

it("keeps client setup available when the older server returns a null tools list", async () => {
  const page = await render(null);
  expect(page.textContent).toContain("AI clients");
  expect(page.querySelector('[role="tablist"]')).toBeTruthy();
});
