import { beforeEach, describe, expect, it, vi } from "vitest";
import { createRequire } from "node:module";

const fetchConfig = vi.hoisted(() => vi.fn<typeof fetch>());
vi.mock("electron", () => ({ app: { isPackaged: true }, net: { fetch: fetchConfig } }));

import { normalizeAddress, resolveInstance } from "./origins";

const readPublicLinks = createRequire(import.meta.url)("../../scripts/public-links.cjs");

describe("desktop instance addresses", () => {
  beforeEach(() => fetchConfig.mockReset());

  it("requires HTTPS outside the local preview", () => {
    expect(normalizeAddress("http://localhost:5173")).toEqual({ error: "insecure" });
    expect(normalizeAddress("support.example.com/inbox")).toEqual({ origin: "https://support.example.com" });
  });

  it("bundles the HeyKefu app and API origins and disables the picker on installed builds", async () => {
    const links = readPublicLinks({ APP_URL: "https://other.example.com", GITHUB_REPOSITORY: "useopendesk/opendesk" });
    expect(links).toMatchObject({
      server: "https://heykefu.com", api: "https://heykefu.com", entryPath: "/app/",
      docs: "https://heykefu.com/docs/", website: "https://heykefu.com", productName: "HeyKefu",
    });
    expect(links.updates).toBeUndefined();
    vi.stubGlobal("__DESKTOP_PUBLIC_LINKS__", links);
    vi.resetModules();
    try {
      const installed = await import("./env");
      expect(installed.defaultServer).toBe(links.server);
      expect(installed.canSwitchServer).toBe(false);
      expect(installed.devInstanceUrl()).toBeUndefined();
    } finally {
      vi.unstubAllGlobals();
      vi.resetModules();
    }
  });

  it("uses the instance's API, website and documentation and resolves paths on the chosen server", async () => {
    fetchConfig.mockResolvedValue(Response.json({ apiUrl: "https://api.example.com", docsUrl: "https://old.example.com", brand: {
      websiteUrl: "https://www.example.com", docsUrl: "/help/docs",
    } }));
    expect(await resolveInstance("https://support.example.com")).toEqual({ instance: {
      appOrigin: "https://support.example.com", apiOrigin: "https://api.example.com",
      websiteUrl: "https://www.example.com/", docsUrl: "https://support.example.com/help/docs",
    } });
  });

  it("ignores unsafe public links and rejects credential-bearing API URLs", async () => {
    fetchConfig.mockResolvedValueOnce(Response.json({ brand: { websiteUrl: "javascript:alert(1)", docsUrl: "//another.example.com" } }));
    const target = "https://support.example.com";
    expect(await resolveInstance(target)).toEqual({ instance: { appOrigin: target, apiOrigin: target } });
    fetchConfig.mockResolvedValueOnce(Response.json({ apiUrl: "https://user:pass@api.example.com" }));
    expect(await resolveInstance(target)).toEqual({ error: "insecure" });
  });

  it("allows the bundled localhost API and UI only in the local preview package", async () => {
    const target = "http://localhost:5173";
    vi.stubGlobal("__DESKTOP_PUBLIC_LINKS__", readPublicLinks({ OPENDESK_DESKTOP_LOCAL_PREVIEW: "1" }));
    vi.resetModules();
    try {
      const preview = await import("./origins");
      expect(preview.normalizeAddress(target)).toEqual({ origin: target });
      for (const other of ["http://localhost:8080", "http://localhost:5174", "http://127.0.0.1:5173", "http://192.168.0.10:5173", "http://example.com"]) {
        expect(preview.normalizeAddress(other)).toEqual({ error: "insecure" });
      }
      expect(preview.externalUrl("http://localhost:4322/guides/desktop-app/")).toBe("http://localhost:4322/guides/desktop-app/");
      fetchConfig.mockResolvedValueOnce(Response.json({ apiUrl: "http://localhost:8080" }));
      expect(await preview.resolveInstance(target)).toMatchObject({ instance: { apiOrigin: "http://localhost:8080" } });
      fetchConfig.mockResolvedValueOnce(Response.json({ apiUrl: "http://localhost:9999" }));
      expect(await preview.resolveInstance(target)).toEqual({ error: "insecure" });
    } finally {
      vi.unstubAllGlobals();
      vi.resetModules();
    }
  });
});
