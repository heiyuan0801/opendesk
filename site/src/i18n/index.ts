import en from './en.json';
import zhCN from './zh-CN.json';
import es from './es.json';
import fr from './fr.json';
import de from './de.json';
import pt from './pt.json';
import ja from './ja.json';
import ko from './ko.json';
import type { SiteLocale } from './locale';

export { LOCALES, homeURL, type SiteLocale } from './locale';

export const LOCALE_NAMES: Record<SiteLocale, string> = {
  en: 'English',
  'zh-CN': '简体中文',
  es: 'Español',
  fr: 'Français',
  de: 'Deutsch',
  pt: 'Português',
  ja: '日本語',
  ko: '한국어',
};

const catalogs: Record<SiteLocale, typeof en> = { en, 'zh-CN': zhCN, es, fr, de, pt, ja, ko };

export const messages = (locale: SiteLocale) => catalogs[locale];
