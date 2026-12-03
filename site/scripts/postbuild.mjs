// After `astro build`: hash every inline executable script in the output and write
// the CSP into dist/_headers, so the policy allows exactly what this build ships.
import { createHash } from 'node:crypto';
import { existsSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { publicEnv, publicOrigin } from './public-env.mjs';

const dist = fileURLToPath(new URL('../dist/', import.meta.url));
const env = publicEnv();

const files = [];
const walk = (dir) => {
  for (const name of readdirSync(dir)) {
    const p = join(dir, name);
    if (statSync(p).isDirectory()) walk(p);
    else if (p.endsWith('.html')) files.push(p);
  }
};
walk(dist);

const hashes = new Set();
const re = /<script(?![^>]*\bsrc=)([^>]*)>([\s\S]*?)<\/script>/gi;
for (const f of files) {
  const html = readFileSync(f, 'utf8');
  for (const m of html.matchAll(re)) {
    const attrs = m[1];
    if (/type=["']?application\/(ld\+)?json/i.test(attrs)) continue;
    if (!m[2].trim()) continue;
    hashes.add(`'sha256-${createHash('sha256').update(m[2], 'utf8').digest('base64')}'`);
  }
}

// PostHog, only when the build includes it.
const scriptSrc = [...hashes];
const api = publicOrigin(env, 'PUBLIC_OPENDESK_API_URL');
const brandImageSources = ['PUBLIC_OPENDESK_API_URL', 'PUBLIC_OPENDESK_APP_URL']
  .map((name) => publicOrigin(env, name)).filter((value) => value.startsWith('http:'));
const connectSrc = api ? [api] : [];
const key = process.env.PUBLIC_POSTHOG_KEY;
if (key) {
  const host = new URL(process.env.PUBLIC_POSTHOG_HOST || 'https://us.i.posthog.com');
  const assets = new URL(host.origin.replace('.i.posthog.com', '-assets.i.posthog.com'));
  scriptSrc.push(assets.origin);
  connectSrc.push(host.origin, assets.origin);
}

const headersPath = join(dist, '_headers');
const headers = readFileSync(headersPath, 'utf8')
  .replaceAll('__SCRIPT_SRC__', scriptSrc.join(' '))
  .replaceAll('__BRAND_IMAGE_SRC__', brandImageSources.join(' '))
  .replaceAll('__CONNECT_SRC__', connectSrc.join(' '))
  .replace(/ {2,}(?=;)/g, '')
  .replace(/ ;/g, ';');
writeFileSync(headersPath, headers);
console.log(`[postbuild] CSP written with ${hashes.size} inline script hash(es) across ${files.length} pages`);
if (headers.includes('__')) throw new Error('[postbuild] an unfilled placeholder is left in dist/_headers');

// Use the same published assets as the download page, including its platform filter.
const download = join(dist, 'download/index.html');
const downloadHtml = existsSync(download) ? readFileSync(download, 'utf8') : '';
const desktopApp = [...downloadHtml.matchAll(/<script\b[^>]*\btype="application\/ld\+json"[^>]*>([\s\S]*?)<\/script>/gi)]
  .map(([, json]) => JSON.parse(json))
  .flatMap((schema) => schema['@graph'] ?? [schema])
  .find((schema) => schema['@type'] === 'SoftwareApplication');
const desktopFormats = new Map([['dmg', 'mac'], ['exe', 'windows'], ['appimage', 'linux']]);
const desktopLinks = new Map();
for (const value of desktopApp?.downloadUrl ?? []) {
  const url = URL.parse(value);
  if (url?.protocol !== 'https:' || url.username || url.password) continue;
  const format = url.pathname.split('.').at(-1)?.toLowerCase();
  const platform = desktopFormats.get(format);
  if (platform && !desktopLinks.has(platform)) desktopLinks.set(platform, url.href);
}

const redirectsPath = join(dist, '_redirects');
const app = publicOrigin(env, 'PUBLIC_OPENDESK_APP_URL');
const docs = publicOrigin(env, 'PUBLIC_OPENDESK_DOCS_URL', { allowPath: true });
const site = publicOrigin(env, 'PUBLIC_OPENDESK_SITE_URL');
const localDocs = site && docs === `${site}/docs`;
const redirects = [
  `/app ${app && app === site ? '/app/' : app || '/login'} 302`,
  `/api ${api ? api + (docs === `${api}/docs` ? '/v1/docs' : '/docs') : docs ? docs + '/api/' : '/v1/openapi.json'} 302`,
  `/signup ${app}/register 302`,
  ...(app && app !== site ? [`/login ${app}/login 302`] : []),
  ...(docs && docs !== site ? [
    ...(!localDocs ? [`/docs ${docs}/ 301`, `/docs/* ${docs}/:splat 301`] : []),
    ...['/self-host', '/selfhost', '/self-hosting', '/self-hosting/'].map((alias) => `${alias} ${docs}/self-hosting/ 301`),
  ] : []),
];
const staticRedirects = readFileSync(redirectsPath, 'utf8').replace(
  /^(\/download\/(mac|windows|linux)\/?[ \t]+)\S+([ \t]+302)$/gm,
  (_, source, platform, status) => `${source}${desktopLinks.get(platform) ?? '/download/'}${status}`,
);
writeFileSync(redirectsPath, redirects.join('\n') + '\n' + staticRedirects);
if (site && existsSync(join(dist, 'sitemap-index.xml'))) {
  const robots = join(dist, 'robots.txt');
  const sitemaps = [`${site}/sitemap-index.xml`, ...(localDocs ? [`${docs}/sitemap-index.xml`] : [])];
  writeFileSync(robots, `${readFileSync(robots, 'utf8')}\n${sitemaps.map((url) => `Sitemap: ${url}`).join('\n')}\n`);
}
