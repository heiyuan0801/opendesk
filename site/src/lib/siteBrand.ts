import { DEFAULT_SITE_NAME, LINKS, SITE } from './site';

type SiteBrand = {
  name: string;
  logoUrl?: string;
  iconUrl?: string;
  websiteUrl?: string;
  docsUrl?: string;
  contactEmail?: string;
};

function publicURL(value?: string) {
  if (typeof value !== 'string' || /[\\\u0000-\u001f\u007f]/.test(value)) return;
  if (value.startsWith('//') || !value.startsWith('/') && !/^https?:\/\//i.test(value)) return;
  try {
    const url = new URL(value, new URL(LINKS.app, location.origin));
    if (['https:', 'http:'].includes(url.protocol) && !url.username && !url.password) return url;
  } catch {
    // A bad value leaves the existing link or asset in place.
  }
}

function applyBrand(brand: SiteBrand) {
  const namePattern = SITE.name === DEFAULT_SITE_NAME
    ? /\bopendesk\b/gi
    : SITE.name;
  const replaceName = (text: string) => text.replaceAll(namePattern, () => brand.name);
  const icon = publicURL(brand.iconUrl);
  const logo = publicURL(brand.logoUrl) ?? icon;
  const website = publicURL(brand.websiteUrl);
  const docs = publicURL(brand.docsUrl);
  const contactEmail = typeof brand.contactEmail === 'string' ? brand.contactEmail.trim() : '';

  if (brand.name !== SITE.name) {
    document.title = replaceName(document.title);
    document.querySelectorAll<HTMLMetaElement>('[data-brand-meta]').forEach((meta) => {
      meta.content = replaceName(meta.content);
    });
    document.querySelectorAll<HTMLElement>('[data-brand-aria]').forEach((part) => {
      part.setAttribute('aria-label', replaceName(part.getAttribute('aria-label') ?? SITE.name));
    });
  }
  document.querySelectorAll<HTMLElement>('[data-brand-name]').forEach((part) => { part.textContent = brand.name; });
  document.querySelectorAll<HTMLAnchorElement>('[data-brand-contact]').forEach((link) => {
    link.textContent = contactEmail;
    if (contactEmail) link.href = `mailto:${encodeURIComponent(contactEmail).replace('%40', '@')}`;
    else link.removeAttribute('href');
    const row = link.closest<HTMLElement>('[data-brand-contact-row]');
    if (row) row.hidden = !contactEmail;
  });

  const structured = document.querySelector<HTMLScriptElement>('[data-site-schema]');
  if (structured?.textContent) {
    const data = JSON.parse(structured.textContent) as {
      '@graph': { '@type': string; name: string; description?: string; logo?: string }[];
    };
    for (const entity of data['@graph']) {
      entity.name = entity['@type'] === 'WebPage' ? replaceName(entity.name) : brand.name;
      if (entity.description) entity.description = replaceName(entity.description);
      if (entity['@type'] === 'Organization' && logo) entity.logo = logo.href;
    }
    structured.textContent = JSON.stringify(data);
  }

  document.querySelectorAll<HTMLAnchorElement>('[data-brand-home]').forEach((link) => {
    link.setAttribute('aria-label', replaceName(link.getAttribute('aria-label') ?? SITE.name));
    // Preserve the locale-specific home link when the configured website is this site.
    if (website && website.href !== new URL('/', location.origin).href) link.href = website.href;
    if (logo || brand.name !== DEFAULT_SITE_NAME) {
      const fallback = link.querySelector<HTMLElement>('[data-brand-default]');
      const lockup = link.querySelector<HTMLElement>('[data-brand-lockup]');
      const mark = link.querySelector<HTMLElement>('[data-brand-mark]');
      const image = link.querySelector<HTMLImageElement>('[data-brand-logo]');
      if (fallback) fallback.hidden = true;
      if (lockup) lockup.hidden = false;
      if (logo && image) {
        image.addEventListener('load', () => {
          image.hidden = false;
          if (mark) mark.hidden = true;
        }, { once: true });
        image.src = logo.href;
      }
    }
  });

  if (icon) {
    document.querySelectorAll<HTMLLinkElement>('[data-brand-icon]').forEach((link) => {
      link.removeAttribute('type');
      link.removeAttribute('sizes');
      link.href = icon.href;
    });
  }
  if (docs) {
    docs.pathname = `${docs.pathname.replace(/\/+$/, '')}/`;
    docs.search = '';
    docs.hash = '';
    document.querySelectorAll<HTMLAnchorElement>('[data-brand-docs]').forEach((link) => {
      link.href = new URL(link.dataset.brandDocs ?? '', docs).href;
      link.hidden = false;
      const row = link.closest<HTMLElement>('[data-brand-docs-row]');
      if (row) row.hidden = false;
    });
  }
}

export async function loadSiteBrand() {
  try {
    const response = await fetch(`${LINKS.api}/v1/public/site-settings`, {
      credentials: 'omit',
      signal: AbortSignal.timeout(5000),
    });
    if (!response.ok) return;
    const brand: SiteBrand = await response.json();
    if (typeof brand?.name !== 'string' || !brand.name.trim()) return;
    applyBrand(brand);
  } catch {
    // The static site remains usable if the API is unavailable.
  }
}
