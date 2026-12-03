// Build-wide constants and the development switches. Development behaviour
// (the URL override, devtools, screenshots) is on only in an unpackaged build.

import { app } from "electron";

export const APP_ID = "sh.opendesk.desktop";
export const PROTOCOL = "opendesk";
export const UPDATE_INTERVAL_MS = 6 * 60 * 60 * 1000;
export const OAUTH_TIMEOUT_MS = 10 * 60 * 1000;

export const isDev = !app.isPackaged;

type PublicLinks = Partial<Record<"server" | "api" | "entryPath" | "docs" | "website" | "updates" | "releaseNotes" | "productName", string>> & { localPreview?: boolean };
declare const __DESKTOP_PUBLIC_LINKS__: PublicLinks;
export const publicLinks: PublicLinks = typeof __DESKTOP_PUBLIC_LINKS__ === "undefined" ? {} : __DESKTOP_PUBLIC_LINKS__;
export const localPreview = publicLinks.localPreview === true;
export const canSwitchServer = isDev && !localPreview;
export const defaultServer = canSwitchServer ? "http://localhost:5173" : publicLinks.server;
export const productName = canSwitchServer ? "opendesk" : publicLinks.productName ?? "opendesk";

export const updatesEnabled = !isDev && !!publicLinks.updates;

export function releaseNotesURL(version: string): string {
  const base = publicLinks.releaseNotes;
  return base ? `${base.replace(/\/+$/, "")}/desktop-v${encodeURIComponent(version)}` : "";
}

/** `--name=value` from the command line, development builds only. */
export function devArg(name: string): string | undefined {
  if (!isDev) return undefined;
  const prefix = `--${name}=`;
  const hit = process.argv.find((a) => a.startsWith(prefix));
  return hit ? hit.slice(prefix.length) : undefined;
}

/**
 * `OPENDESK_DESKTOP_SANDBOX=<dir>` (development builds): a throwaway run for automated testing.
 * Its settings live in <dir>, it registers no opendesk:// handler, shows no OS notification or
 * badge, takes no Dock icon or focus, and its windows are invisible to the person at the machine
 * (fully transparent, click-through) while still painting for the recorder.
 */
export const sandboxDir = isDev ? process.env.OPENDESK_DESKTOP_SANDBOX || undefined : undefined;

/** `OPENDESK_DESKTOP_URL`: open this instance directly, skipping the server picker (development builds). */
export function devInstanceUrl(): string | undefined {
  if (!canSwitchServer) return undefined;
  return process.env.OPENDESK_DESKTOP_URL || devArg("url");
}
