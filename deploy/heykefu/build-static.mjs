import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { appleAppIds, buildAppSiteAssociation } from '../cloudflare/pages/app/write-config.mjs';

const origin = new URL(process.env.HEYKEFU_URL || 'https://heykefu.com');
if (!['https:', 'http:'].includes(origin.protocol) || origin.pathname !== '/' || origin.username || origin.password || origin.search || origin.hash) {
  throw new Error('HEYKEFU_URL must be an HTTP or HTTPS origin');
}

const root = new URL('../../', import.meta.url);
const icon = '/heykefu-icon.png';
const env = {
  ...process.env,
  PUBLIC_OPENDESK_SITE_URL: origin.origin,
  PUBLIC_OPENDESK_APP_URL: origin.origin,
  PUBLIC_OPENDESK_API_URL: origin.origin,
  PUBLIC_OPENDESK_DOCS_URL: `${origin.origin}/docs/`,
  PUBLIC_OPENDESK_ICON_PATH: icon,
  PUBLIC_OPENDESK_SITE_NAME: process.env.PUBLIC_OPENDESK_SITE_NAME || 'HeyKefu',
};

// The builds already write Cloudflare header rules with their latest CSP hashes.
// Keep the same rules when these static files are served by Caddy.
function caddyHeaders(source, base) {
  const blocks = [];
  let block;
  for (const raw of source.split('\n')) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    if (line.startsWith('/')) {
      block = { path: line === '/*' ? '' : `${base}${line}`, headers: [] };
      blocks.push(block);
    } else if (line.startsWith('! ')) {
      block.headers.push(`-${line.slice(2)}`);
    } else {
      const [name, value] = line.split(/:\s+(.+)/, 2);
      block.headers.push(`${name} ${JSON.stringify(value)}`);
    }
  }
  return blocks.map(({ path, headers }) => [
    path ? `header ${path} {` : 'header {', ...headers.map((header) => `\t${header}`), '}',
  ].join('\n')).join('\n') + '\n';
}

for (const [project, base] of [['site', ''], ['docs', '/docs']]) {
  const cwd = new URL(`${project}/`, root);
  const { status, error } = spawnSync('pnpm', ['build'], { cwd, env, stdio: 'inherit' });
  if (error || status !== 0) throw error ?? new Error(`${project} build failed (${status})`);
  const dist = new URL('dist/', cwd);
  copyFileSync(new URL('brand/heykefu/app-icon.png', root), new URL(icon.slice(1), dist));
  const headers = readFileSync(new URL('_headers', dist), 'utf8');
  writeFileSync(new URL('headers.caddy', dist), caddyHeaders(headers, base));
}

const site = new URL('site/dist/', root);
const appleIds = appleAppIds(process.env.APPLE_APP_IDS);
if (appleIds.length) {
  const wellKnown = new URL('.well-known/', site);
  mkdirSync(wellKnown, { recursive: true });
  writeFileSync(new URL('apple-app-site-association', wellKnown), JSON.stringify(buildAppSiteAssociation(appleIds)) + '\n');
}
const redirects = readFileSync(new URL('_redirects', site), 'utf8').split('\n')
  .map((line) => line.trim()).filter((line) => line.startsWith('/'))
  .map((line) => {
    const [path, to, status] = line.split(/\s+/);
    if (path.includes('*') || to.includes(':splat') || !/^(301|302)$/.test(status)) {
      throw new Error(`Unsupported HeyKefu redirect: ${line}`);
    }
    return `redir ${JSON.stringify(path)} ${JSON.stringify(to)} ${status}`;
  });
writeFileSync(new URL('redirects.caddy', site), redirects.join('\n') + '\n');
