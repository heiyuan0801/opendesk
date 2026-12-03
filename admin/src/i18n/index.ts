// i18n: i18next with one JSON catalog per namespace and language under
// ./locales/<lng>/<ns>.json. The panel uses a saved selection or the browser's
// first supported language. The catalogs are bundled so strings used outside
// React (for example, route titles and toasts) are ready before the first paint.

import i18n from "i18next";
import { initReactI18next } from "react-i18next";
import { NAMESPACES, resources } from "./resources";

export const LOCALES = ["en", "fr", "de", "zh-CN"] as const;
export type Locale = (typeof LOCALES)[number];
const LANGUAGE_KEY = "od-admin-language";

/** Map a BCP 47 tag onto a panel language, or null. */
export function matchLocale(tag: string | null | undefined): Locale | null {
  if (!tag) return null;
  const base = tag.trim().replace("_", "-").toLowerCase().split("-")[0];
  if (base === "zh") return "zh-CN";
  return LOCALES.find((l) => l === base) ?? null;
}

/** The panel's language from the browser's, in order of preference; English when none is translated. */
export function pickLocale(browser?: readonly string[]): Locale {
  const langs = browser ?? (typeof navigator !== "undefined" ? (navigator.languages?.length ? navigator.languages : [navigator.language]) : []);
  return langs.map(matchLocale).find((l): l is Locale => !!l) ?? "en";
}

export function preferredLocale(): Locale {
  try {
    const saved = matchLocale(localStorage.getItem(LANGUAGE_KEY));
    if (saved) return saved;
  } catch {
    // Storage can be restricted by the browser.
  }
  return pickLocale();
}

export async function setAdminLocale(locale: Locale): Promise<void> {
  try {
    localStorage.setItem(LANGUAGE_KEY, locale);
  } catch {
    // The current page can still change language.
  }
  await i18n.changeLanguage(locale);
}

/**
 * The locale for Intl formatting: the browser's own tag when it speaks the
 * panel's language (fr-CA, de-CH keep their region), else the language. An
 * English panel formats in the browser's locale, as the agent app does.
 */
export function intlLocale(): string {
  const nav = typeof navigator !== "undefined" ? navigator : null;
  const lng = matchLocale(i18n.language) ?? "en";
  if (lng === "en") return nav?.language || "en-US";
  const browser = nav ? (nav.languages?.length ? nav.languages : [nav.language]) : [];
  return browser.find((tag) => matchLocale(tag) === lng) ?? lng;
}

/**
 * A label (a job state, a kind of sample data) placed inside a sentence.
 * English and French lowercase it; German keeps its capital, which its nouns need.
 */
export function inSentence(label: string): string {
  return i18n.resolvedLanguage === "de" ? label : label.toLowerCase();
}

/** "a, b and c" in the panel's language. */
export function listOf(items: string[]): string {
  return new Intl.ListFormat(intlLocale(), { type: "conjunction" }).format(items);
}

void i18n.use(initReactI18next).init({
  lng: preferredLocale(),
  fallbackLng: "en",
  supportedLngs: [...LOCALES],
  ns: [...NAMESPACES],
  defaultNS: "common",
  resources,
  initAsync: false,
  interpolation: { escapeValue: false },
  returnNull: false,
  react: { useSuspense: false },
});

if (typeof document !== "undefined") document.documentElement.lang = i18n.language;
i18n.on("languageChanged", (lng) => {
  if (typeof document !== "undefined") document.documentElement.lang = lng;
});

export { i18n };
