import { useRouterState } from "@tanstack/react-router";
import { useEffect } from "react";
import { matchAuthLocale, pickAuthLocale, rememberAuthLocale, rememberedAuthLocale, resetLocale, setLocale } from "@/i18n";

export { rememberAuthLocale };

/** Keep the site's language through sign-in links and onboarding in this tab. */
export function useAuthLocale() {
  const fromURL = useRouterState({
    select: (s) => {
      const lang = (s.location.search as { lang?: unknown }).lang;
      return typeof lang === "string" ? matchAuthLocale(lang) : undefined;
    },
  });
  const locale = pickAuthLocale(fromURL ?? rememberedAuthLocale());
  useEffect(() => {
    if (fromURL) rememberAuthLocale(fromURL);
  }, [fromURL]);
  useEffect(() => {
    void setLocale(locale, ["auth", "navigation", "public", "common"]);
  }, [locale]);
  useEffect(() => () => resetLocale(), []);
  return locale;
}
