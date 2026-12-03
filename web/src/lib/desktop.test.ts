import { afterEach, describe, expect, it, vi } from "vitest";
import { desktopServerSwitcher, isDesktop, setOAuthHandoff, takeVerifier } from "./desktop";

describe("desktop bridge", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("is off in a browser", () => {
    expect(isDesktop).toBe(false);
    expect(desktopServerSwitcher).toBeNull();
  });

  it.each([undefined, true, false])("uses the shell's server switch capability %s", async (capability) => {
    vi.resetModules();
    const bridge = {
      notify: vi.fn(),
      switchServer: vi.fn(),
      ...(capability === undefined ? {} : { canSwitchServer: capability }),
    };
    vi.stubGlobal("opendeskDesktop", bridge);

    const { desktop, desktopServerSwitcher } = await import("./desktop");
    expect(desktop).toBe(bridge);
    expect(desktopServerSwitcher).toBe(capability === false ? null : bridge);
  });

  it("hands the PKCE verifier to its code once", () => {
    setOAuthHandoff({ code: "abc", verifier: "v".repeat(64) });
    expect(takeVerifier("other")).toBeUndefined();
    expect(takeVerifier("abc")).toBe("v".repeat(64));
    expect(takeVerifier("abc")).toBeUndefined();
  });
});
