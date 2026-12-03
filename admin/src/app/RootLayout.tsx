import { QueryClientProvider } from "@tanstack/react-query";
import { Outlet, useMatches } from "@tanstack/react-router";
import { useEffect } from "react";
import { useTranslation } from "react-i18next";
import { ConfirmProvider } from "@/components/ui/confirm";
import { Toaster } from "@/components/ui/toast";
import { TooltipProvider } from "@/components/ui/tooltip";
import { assetUrl, useSiteBrand } from "@/lib/config";
import { queryClient } from "@/lib/queryClient";

function pageTitle(title: string | null | undefined, name: string | undefined) {
  const suffix = `${name ?? "opendesk"} admin`;
  return title ? `${title} · ${suffix}` : suffix;
}

function useRouteTitle() {
  const name = useSiteBrand()?.name;
  const { t } = useTranslation("shell");
  const matches = useMatches();
  const key = [...matches].reverse().find((m) => m.staticData?.title)?.staticData.title;
  const title = key ? t(`titles.${key}`) : null;
  useEffect(() => {
    document.title = pageTitle(title, name);
  }, [title, name]);
}

function useFavicon() {
  const url = useSiteBrand()?.iconUrl;
  useEffect(() => {
    const icon = document.querySelector<HTMLLinkElement>('link[rel="icon"]');
    if (!icon) return;
    icon.href = url || assetUrl("favicon.svg");
    if (url) icon.removeAttribute("type");
    else icon.type = "image/svg+xml";
  }, [url]);
}

export function RootLayout() {
  useRouteTitle();
  useFavicon();
  return (
    <QueryClientProvider client={queryClient}>
      <TooltipProvider delayDuration={400} skipDelayDuration={200}>
        <ConfirmProvider>
          <Outlet />
          <Toaster />
        </ConfirmProvider>
      </TooltipProvider>
    </QueryClientProvider>
  );
}

/** A page-specific tab title (a workspace's name, a user's email). */
export function useDocumentTitle(title: string | null | undefined) {
  const name = useSiteBrand()?.name;
  useEffect(() => {
    if (!title) return;
    const prev = document.title;
    document.title = pageTitle(title, name);
    return () => {
      document.title = prev;
    };
  }, [title, name]);
}
