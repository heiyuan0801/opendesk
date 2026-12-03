// @ts-check
import { defineConfig } from 'astro/config';
import tailwindcss from '@tailwindcss/vite';
import sitemap from '@astrojs/sitemap';
import mdx from '@astrojs/mdx';
import { monoLight, monoDark } from './src/lib/shiki.mjs';
import { publicEnv, publicOrigin } from './scripts/public-env.mjs';

const env = publicEnv(process.env.NODE_ENV === 'development' ? 'development' : 'production');
const site = publicOrigin(env, 'PUBLIC_OPENDESK_SITE_URL');
const excludedPaths = new Set(['/', '/404', '/404.html', '/contact', '/privacy', '/terms', '/refund', '/og']);

export default defineConfig({
  site: site || undefined,
  trailingSlash: 'always',
  prefetch: { prefetchAll: true, defaultStrategy: 'hover' },
  build: { format: 'directory' },
  integrations: [
    mdx(),
    sitemap({ filter: (page) => !excludedPaths.has(new URL(page).pathname.replace(/\/$/, '') || '/') }),
  ],
  markdown: {
    shikiConfig: { themes: { light: monoLight, dark: monoDark }, defaultColor: 'light' },
  },
  vite: { plugins: [tailwindcss()] },
});
