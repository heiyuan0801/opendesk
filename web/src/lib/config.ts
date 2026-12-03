// Runtime configuration: `window.__OPENDESK__` from /config.js (served by the
// self-hosted binary or generated at deploy), falling back to VITE_* build env.
// One build therefore serves any deployment.

export type RuntimeConfig = {
  apiUrl: string;
  docsUrl: string;
  gatewayUrl: string;
  posthogKey: string;
  posthogHost: string;
  turnstileSiteKey: string;
  selfHosted: boolean;
  /**
   * The sign-ins the app may offer for a new mailbox, or null when the deployment
   * does not restrict them. The API's connect options must allow a provider too.
   */
  mailboxOAuth: MailboxOAuthProvider[] | null;
  /**
   * Whether mailboxes may receive by signing in over IMAP (generic IMAP, or syncing a
   * Google or Microsoft mailbox). Off, every mailbox receives by forwarding.
   */
  mailboxImap: boolean;
  /**
   * The domain help centers live under, as https://<slug>.<helpDomain>
   * (HELP_DOMAIN), or "" when they are at /help/<slug> on the app's host.
   */
  helpDomain: string;
};

export type Brand = {
  name: string;
  logoUrl?: string;
  iconUrl?: string;
  websiteUrl?: string;
  docsUrl?: string;
  termsUrl?: string;
  privacyUrl?: string;
};

export type MailboxOAuthProvider = "google" | "microsoft";

declare global {
  interface Window {
    __OPENDESK__?: Partial<Record<keyof RuntimeConfig, string | boolean | string[]>> & { brand?: Brand };
  }
}

function pick(key: keyof RuntimeConfig, env: string | undefined): string {
  const v = typeof window !== "undefined" ? window.__OPENDESK__?.[key] : undefined;
  if (typeof v === "string" && v !== "" && !v.startsWith("${")) return v;
  return env ?? "";
}

/**
 * mailboxOAuth: a list from config.js, else VITE_MAILBOX_OAUTH ("google,microsoft",
 * "none" for an empty list), else null.
 */
export function parseMailboxOAuth(raw: unknown, env: string | undefined): MailboxOAuthProvider[] | null {
  const valid = (v: unknown): v is MailboxOAuthProvider => v === "google" || v === "microsoft";
  if (Array.isArray(raw)) return raw.filter(valid);
  const src = typeof raw === "string" && raw !== "" && !raw.startsWith("${") ? raw : env;
  if (src === undefined || src.trim() === "") return null;
  if (src.trim() === "none") return [];
  return src.split(",").map((s) => s.trim()).filter(valid);
}

/**
 * mailboxImap: a boolean (or "true"/"false") from config.js, else VITE_MAILBOX_IMAP,
 * else on (development and self-hosted instances).
 */
export function parseMailboxImap(raw: unknown, env: string | undefined): boolean {
  const read = (v: unknown): boolean | null => {
    if (typeof v === "boolean") return v;
    if (typeof v !== "string") return null;
    const x = v.trim().toLowerCase();
    if (x === "true" || x === "1" || x === "on") return true;
    if (x === "false" || x === "0" || x === "off") return false;
    return null;
  };
  return read(raw) ?? read(env) ?? true;
}

/** helpDomain: a bare hostname, lowercase, without a scheme or trailing dot; anything else is "". */
export function parseHelpDomain(raw: string): string {
  const v = raw.trim().toLowerCase().replace(/\.$/, "");
  return /^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]([a-z0-9-]{0,61}[a-z0-9])?$/.test(v) ? v : "";
}

function trimSlash(s: string) {
  return s.replace(/\/+$/, "");
}

function defaultGateway(): string {
  if (typeof location === "undefined") return "";
  const proto = location.protocol === "https:" ? "wss:" : "ws:";
  return `${proto}//${location.host}/socket`;
}

export function readConfig(): RuntimeConfig {
  const env = import.meta.env;
  const selfHostedRaw = typeof window !== "undefined" ? window.__OPENDESK__?.selfHosted : undefined;
  return {
    apiUrl: trimSlash(pick("apiUrl", env.VITE_API_URL)),
    docsUrl: pick("docsUrl", env.VITE_OPENDESK_DOCS_URL),
    gatewayUrl: trimSlash(pick("gatewayUrl", env.VITE_GATEWAY_URL)) || defaultGateway(),
    posthogKey: pick("posthogKey", env.VITE_POSTHOG_KEY),
    posthogHost: pick("posthogHost", env.VITE_POSTHOG_HOST) || "https://us.i.posthog.com",
    turnstileSiteKey: pick("turnstileSiteKey", env.VITE_TURNSTILE_SITE_KEY),
    selfHosted: selfHostedRaw === true || selfHostedRaw === "true" || env.VITE_SELF_HOSTED === "1",
    mailboxOAuth: parseMailboxOAuth(typeof window !== "undefined" ? window.__OPENDESK__?.mailboxOAuth : undefined, env.VITE_MAILBOX_OAUTH),
    mailboxImap: parseMailboxImap(typeof window !== "undefined" ? window.__OPENDESK__?.mailboxImap : undefined, env.VITE_MAILBOX_IMAP),
    helpDomain: parseHelpDomain(pick("helpDomain", env.VITE_HELP_DOMAIN)),
  };
}

export const config: RuntimeConfig = readConfig();
export let customBrand = typeof window !== "undefined" ? window.__OPENDESK__?.brand : undefined;
export let brandName = customBrand?.name || "opendesk";

export async function loadSiteBrand() {
  // The embedded app already has the current brand in /config.js.
  if (config.selfHosted && customBrand) return;
  try {
    const response = await fetch(`${config.apiUrl}/v1/public/site-settings`, {
      credentials: "omit",
      signal: AbortSignal.timeout(1500),
    });
    if (!response.ok) return;
    const brand = await response.json() as Brand | null;
    if (typeof brand?.name !== "string" || !brand.name) return;
    customBrand = brand;
    brandName = brand.name;
  } catch {
    // Start with the configured brand when the public API is unavailable.
  }
}

export function hasCustomIdentity(brand: Brand): boolean {
  return brand.name !== "opendesk" || !!(brand.logoUrl || brand.iconUrl);
}

export function brandText(text: string): string {
  return customBrand ? text.replace(/opendesk/gi, () => brandName) : text;
}

/** Public browser links may use HTTP(S) or an explicit path on this origin. */
export function publicURL(value: string | undefined, allowSameOriginPath = false): string | undefined {
  if (!value || value.includes("\\") || [...value].some((char) => char.charCodeAt(0) < 32 || char.charCodeAt(0) === 127)) return undefined;
  if (allowSameOriginPath && value.startsWith("/") && !value.startsWith("//")) return value;
  try {
    const url = new URL(value);
    if ((url.protocol === "https:" || url.protocol === "http:") && !url.username && !url.password) return url.href;
  } catch {
    // Leave invalid addresses out of the interface.
  }
}

/** The instance documentation can be hosted separately or served under a path. */
export function docsURL(path = ""): string | undefined {
  const configured = [customBrand?.docsUrl, config.docsUrl].find((value) => value && !/[?#]/.test(value) && publicURL(value, true));
  const base = configured || (import.meta.env.DEV ? "http://localhost:4322" : "");
  return base ? `${trimSlash(base)}/${path.replace(/^\/+/, "")}` : undefined;
}

/** Where this instance serves the app, help centers and chat widget. */
export function appOrigin(): string {
  return typeof window === "undefined" ? config.apiUrl : window.location.origin;
}

// Mock mode is checked inline as `import.meta.env.VITE_MOCK === "1"` at each use,
// so the bundler can drop the mock branches from production builds.
