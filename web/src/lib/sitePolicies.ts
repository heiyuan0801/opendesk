import { useQuery } from "@tanstack/react-query";
import { useTranslation } from "react-i18next";
import { matchLocale } from "@/i18n";
import type { SitePolicyDocument, SitePolicyKind } from "./api/types";
import { customBrand, docsURL, publicURL } from "./config";
import { q } from "./queries";

export function useSitePolicies(language?: string) {
  const { t, i18n } = useTranslation("auth");
  const locale = matchLocale(language ?? i18n.language) ?? "en";
  const { data } = useQuery(q.sitePolicies(locale));
  const policies = new Map<SitePolicyKind, SitePolicyDocument>();
  for (const policy of data?.documents ?? []) {
    const url = publicURL(policy.url);
    if (url) policies.set(policy.kind, { ...policy, url });
  }

  const fallbacks = [
    { kind: "terms", title: t("termsOfService"), url: customBrand?.termsUrl },
    { kind: "privacy", title: t("privacy"), url: customBrand?.privacyUrl },
  ] as const;
  for (const fallback of fallbacks) {
    const url = publicURL(fallback.url, true);
    if (!policies.has(fallback.kind) && url) policies.set(fallback.kind, { ...fallback, url, language: locale });
  }

  return {
    policies,
    website: publicURL(customBrand?.websiteUrl, true) ?? publicURL(data?.site_url),
    docs: docsURL(),
  };
}
