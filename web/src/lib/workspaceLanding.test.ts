import { afterAll, describe, expect, it } from "vitest";
import { signInDestination } from "@/components/auth/parts";
import { router } from "@/router";
import { WORKSPACE_HOME } from "./products";

afterAll(() => router.history.destroy());

describe("workspace entry", () => {
  it("serves /app and its trailing-slash form under the same guard as the legacy root", () => {
    const legacy = router.matchRoutes("/", {});
    const entry = router.matchRoutes(WORKSPACE_HOME, {});
    const entryWithSlash = router.matchRoutes(`${WORKSPACE_HOME}/`, {});
    expect(legacy.at(-1)?.routeId).toBe("/app/");
    expect(entry.at(-1)?.routeId).toBe("/app/app");
    expect(entryWithSlash.map((m) => m.routeId)).toEqual(entry.map((m) => m.routeId));
    expect(entry.at(-2)?.routeId).toBe(legacy.at(-2)?.routeId);
    expect(router.routesByPath[WORKSPACE_HOME].options.beforeLoad).toBe(router.routesByPath["/"].options.beforeLoad);
  });

  it("defaults signed-in members to the workspace and new users to onboarding", () => {
    expect(signInDestination("workspace")).toBe(WORKSPACE_HOME);
    expect(signInDestination(null)).toBe("/onboarding");
  });

  it("updates old root login destinations and retains their query and fragment", () => {
    expect(signInDestination("workspace", "/")).toBe(WORKSPACE_HOME);
    expect(signInDestination("workspace", "/?ws=workspace#anchor")).toBe(`${WORKSPACE_HOME}?ws=workspace#anchor`);
  });

  it("preserves specific app destinations and rejects off-origin paths", () => {
    expect(signInDestination("workspace", "/inbox/open/42?ws=workspace", "/mail")).toBe("/inbox/open/42?ws=workspace");
    expect(signInDestination("workspace", "//example.test/", "/invite?token=invite")).toBe("/invite?token=invite");
  });
});
