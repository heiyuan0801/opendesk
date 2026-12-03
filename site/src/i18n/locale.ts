export const LOCALES = ['en', 'zh-CN', 'es', 'fr', 'de', 'pt', 'ja', 'ko'] as const;
export type SiteLocale = (typeof LOCALES)[number];

const preferenceKey = 'opendesk.site.locale';

export const homeURL = (locale: SiteLocale) => `/${locale.toLowerCase()}/`;

export function matchSiteLocale(tag: string | null | undefined): SiteLocale | undefined {
  const language = tag?.trim().toLowerCase().split(/[-_]/)[0];
  return language === 'zh' ? 'zh-CN' : LOCALES.find((locale) => locale === language);
}

export function readSiteLocalePreference(): SiteLocale | undefined {
  try {
    return matchSiteLocale(localStorage.getItem(preferenceKey));
  } catch {
    return undefined;
  }
}

export function saveSiteLocalePreference(locale: SiteLocale): void {
  try {
    localStorage.setItem(preferenceKey, locale);
  } catch {
    // Language links still navigate when browser storage is disabled.
  }
}

export function preferredBrowserLocale(): SiteLocale | undefined {
  for (const tag of navigator.languages ?? []) {
    const locale = matchSiteLocale(tag);
    if (locale) return locale;
  }
  return matchSiteLocale(navigator.language) ?? matchSiteLocale(Intl.DateTimeFormat().resolvedOptions().locale);
}
