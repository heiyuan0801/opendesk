import { useTranslation } from "react-i18next";
import { LOCALES, matchLocale, setAdminLocale, type Locale } from "@/i18n";
import { Select } from "@/components/ui/select";

const names: Record<Locale, string> = {
  en: "English",
  fr: "Français",
  de: "Deutsch",
  "zh-CN": "简体中文",
};
const options = LOCALES.map((value) => ({ value, label: <span lang={value}>{names[value]}</span> }));

export function AdminLanguageSelect() {
  const { t, i18n } = useTranslation("shell");
  return (
    <Select size="sm" className="w-auto shrink-0" aria-label={t("language")}
      value={matchLocale(i18n.resolvedLanguage) ?? "en"} options={options}
      onChange={(locale) => void setAdminLocale(locale)} />
  );
}
