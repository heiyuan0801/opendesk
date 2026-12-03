// A split deployment sets its public origins at build time. A bundled deployment
// can leave the application and API origins empty to use the site origin.
const origin = (name: string, value: string | undefined, fallback: string, allowPath = false): string => {
  const address = value?.trim() || fallback;
  if (!address) return '';
  const url = new URL(address);
  if (!['https:', 'http:'].includes(url.protocol) || url.username || url.password || !allowPath && url.pathname !== '/' || url.search || url.hash) {
    throw new Error(`${name} must be an HTTP or HTTPS ${allowPath ? 'base URL' : 'origin'}`);
  }
  return allowPath ? url.href.replace(/\/+$/, '') : url.origin;
};
const appOrigin = origin('PUBLIC_OPENDESK_APP_URL', import.meta.env.PUBLIC_OPENDESK_APP_URL, import.meta.env.DEV ? 'http://localhost:5173' : '');
const apiOrigin = origin('PUBLIC_OPENDESK_API_URL', import.meta.env.PUBLIC_OPENDESK_API_URL, import.meta.env.DEV ? 'http://localhost:8080' : '');
const siteOrigin = origin('PUBLIC_OPENDESK_SITE_URL', import.meta.env.PUBLIC_OPENDESK_SITE_URL, import.meta.env.DEV ? 'http://localhost:4321' : '');
const docsOrigin = origin('PUBLIC_OPENDESK_DOCS_URL', import.meta.env.PUBLIC_OPENDESK_DOCS_URL, import.meta.env.DEV ? 'http://localhost:4322' : '', true);

export function docsURL(path = '') {
  return docsOrigin ? `${docsOrigin}/${path.replace(/^\/+/, '')}` : undefined;
}

export const DEFAULT_SITE_NAME = 'opendesk';

export const SITE = {
  name: import.meta.env.PUBLIC_OPENDESK_SITE_NAME?.trim() || DEFAULT_SITE_NAME,
  icon: import.meta.env.PUBLIC_OPENDESK_ICON_PATH?.trim(),
  url: siteOrigin,
  tagline: 'Online customer support and live chat',
  description:
    'Manage website live chat and support email in one shared inbox, with AI translation, a help center, automation, and service reports.',
} as const;

export const LINKS = {
  app: appOrigin && appOrigin === siteOrigin ? `${appOrigin}/app/` : appOrigin || '/',
  signup: `${appOrigin}/register`,
  login: `${appOrigin}/login`,
  api: apiOrigin,
  apiReference: apiOrigin ? `${apiOrigin}/${docsOrigin === `${apiOrigin}/docs` ? 'v1/docs' : 'docs'}` : docsURL('api/openapi/') || '/docs',
  openapi: `${apiOrigin}/v1/openapi.json`,
  github: 'https://github.com/useopendesk/opendesk',
  githubIssues: 'https://github.com/useopendesk/opendesk/issues',
  githubReleases: 'https://github.com/useopendesk/opendesk/releases',
  license: 'https://github.com/useopendesk/opendesk/blob/main/LICENSE',
} as const;

export type PolicyKind = 'privacy' | 'terms' | 'refund' | 'contact';

export function policyURL(kind: PolicyKind, language?: string) {
  const path = `${apiOrigin}/policies/${kind}`;
  return language ? `${path}?lang=${encodeURIComponent(language)}` : path;
}

export function appEntry(kind: 'login' | 'signup', language: string) {
  return `${LINKS[kind]}?lang=${encodeURIComponent(language)}`;
}

export const NAV = [
  { href: '/pricing/', label: 'pricing' },
  { href: '/download/', label: 'download' },
  { href: docsURL(), label: 'docs' },
  { href: '/blog/', label: 'blog' },
] as const;

// The Product menu in the header and the feature anchors on /features.
export const PRODUCT_NAV = [
  { icon: 'chat', href: '/features/#chat', title: 'chat', desc: 'chatDesc' },
  { icon: 'inbox', href: '/features/#inbox', title: 'inbox', desc: 'inboxDesc' },
  { icon: 'mail', href: '/features/#collab', title: 'collab', desc: 'collabDesc' },
  { icon: 'sparkles', href: '/features/#ai', title: 'ai', desc: 'aiDesc' },
  { icon: 'book', href: '/features/#knowledge-base', title: 'kb', desc: 'kbDesc' },
  { icon: 'zap', href: '/features/#automations', title: 'automations', desc: 'automationsDesc' },
  { icon: 'chart', href: '/features/#reports', title: 'reports', desc: 'reportsDesc' },
  { icon: 'radio', href: '/features/#inbox', title: 'realtime', desc: 'realtimeDesc' },
  { icon: 'braces', href: '/features/#api', title: 'api', desc: 'apiDesc' },
  { icon: 'shield', href: '/security/', title: 'security', desc: 'securityDesc' },
] as const;
