import { existsSync, readFileSync } from 'node:fs';
import { parseEnv } from 'node:util';

export function publicEnv(mode = 'production') {
  const env = {};
  for (const filename of ['.env', '.env.local', `.env.${mode}`, `.env.${mode}.local`]) {
    const file = new URL(`../${filename}`, import.meta.url);
    if (existsSync(file)) Object.assign(env, parseEnv(readFileSync(file, 'utf8')));
  }
  return Object.assign(env, process.env);
}

export function publicOrigin(env, name, { allowPath = false } = {}) {
  const value = env[name]?.trim();
  if (!value) return '';
  const url = new URL(value);
  if (!['https:', 'http:'].includes(url.protocol) || url.username || url.password || !allowPath && url.pathname !== '/' || url.search || url.hash) {
    throw new Error(`${name} must be an HTTP or HTTPS ${allowPath ? 'base URL' : 'origin'}`);
  }
  return allowPath ? url.href.replace(/\/+$/, '') : url.origin;
}
