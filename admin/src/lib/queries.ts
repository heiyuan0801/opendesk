// Query keys and options, shared by the route loaders (prefetch on intent) and
// the pages that read them.

import { infiniteQueryOptions, queryOptions } from "@tanstack/react-query";
import { api, type AuditParams, type JobParams, type ListParams } from "./api/endpoints";
import { platformAI } from "./api/platformAI";
import type { OrderFilters, Page } from "./api/types";

export const PAGE_SIZE = 50;

const pager = <P extends Page<unknown>,>(fetchPage: (cursor: string | null) => Promise<P>) => ({
  queryFn: ({ pageParam }: { pageParam: string | null }) => fetchPage(pageParam),
  initialPageParam: null as string | null,
  getNextPageParam: (last: P) => last.next_cursor || null,
});

export const qk = {
  summary: ["summary"] as const,
  health: ["health"] as const,
  workspaces: ["workspaces"] as const,
  workspace: (id: string) => ["workspace", id] as const,
  testWorkspaces: ["test-workspaces"] as const,
  users: ["users"] as const,
  user: (id: string) => ["user", id] as const,
  jobs: ["jobs"] as const,
  jobStats: ["jobs", "stats"] as const,
  admins: ["admins"] as const,
  audit: ["audit"] as const,
  campaigns: ["campaigns"] as const,
  planRedemptionCodes: ["plan-redemption-codes"] as const,
  orders: ["orders"] as const,
  platformMail: ["platform-mail"] as const,
  platformSocialLogin: ["platform-social-login"] as const,
  platformBilling: ["platform-billing"] as const,
  platformAI: ["platform-ai"] as const,
  platformTranslation: ["platform-translation"] as const,
  siteSettings: ["site-settings"] as const,
  sitePolicies: ["site-policies"] as const,
};

export type WorkspaceFilter = "all" | "suspended" | "paid" | "free" | "complimentary" | "test";
export type UserFilter = "all" | "suspended" | "admins" | "unverified";

const filterParam = (f: string | undefined) => (f && f !== "all" ? f : undefined);

export const q = {
  summary: () => queryOptions({ queryKey: qk.summary, queryFn: api.summary }),
  health: () => queryOptions({ queryKey: qk.health, queryFn: api.health }),
  campaigns: () => queryOptions({ queryKey: qk.campaigns, queryFn: api.campaigns.list }),
  planRedemptionCodes: () => infiniteQueryOptions({ queryKey: qk.planRedemptionCodes, ...pager(api.planRedemptionCodes.list) }),
  orders: (filters: OrderFilters) =>
    infiniteQueryOptions({
      queryKey: [...qk.orders, filters.status ?? "", filters.provider ?? ""],
      ...pager((cursor) => api.orders.list({ ...filters, cursor, limit: PAGE_SIZE })),
    }),
  platformMail: () => queryOptions({ queryKey: qk.platformMail, queryFn: api.platformMail.get }),
  platformSocialLogin: () => queryOptions({ queryKey: qk.platformSocialLogin, queryFn: api.platformSocialLogin.get }),
  platformBilling: () => queryOptions({ queryKey: qk.platformBilling, queryFn: api.platformBilling.get }),
  platformAI: () => queryOptions({ queryKey: qk.platformAI, queryFn: platformAI.get }),
  platformTranslation: () => queryOptions({ queryKey: qk.platformTranslation, queryFn: api.platformTranslation.get }),
  siteSettings: () => queryOptions({ queryKey: qk.siteSettings, queryFn: api.siteSettings.get }),
  sitePolicies: () => queryOptions({ queryKey: qk.sitePolicies, queryFn: api.sitePolicies.list }),

  workspaces: (p: { q?: string; filter?: WorkspaceFilter }) =>
    infiniteQueryOptions({
      queryKey: [...qk.workspaces, "list", p.q ?? "", p.filter ?? "all"],
      ...pager((cursor) => api.workspaces.list({ q: p.q, filter: filterParam(p.filter), cursor, limit: PAGE_SIZE } satisfies ListParams)),
    }),
  workspace: (id: string) => queryOptions({ queryKey: qk.workspace(id), queryFn: () => api.workspaces.get(id) }),
  testWorkspaces: () =>
    infiniteQueryOptions({
      queryKey: [...qk.testWorkspaces, "list"],
      ...pager((cursor) => api.testWorkspaces.list({ cursor, limit: PAGE_SIZE })),
    }),

  users: (p: { q?: string; filter?: UserFilter }) =>
    infiniteQueryOptions({
      queryKey: [...qk.users, "list", p.q ?? "", p.filter ?? "all"],
      ...pager((cursor) => api.users.list({ q: p.q, filter: filterParam(p.filter), cursor, limit: PAGE_SIZE })),
    }),
  user: (id: string) => queryOptions({ queryKey: qk.user(id), queryFn: () => api.users.get(id) }),

  jobStats: () => queryOptions({ queryKey: qk.jobStats, queryFn: api.jobs.stats }),
  jobs: (p: { state: string; kind?: string }) =>
    infiniteQueryOptions({
      queryKey: [...qk.jobs, "list", p.state, p.kind ?? ""],
      ...pager((cursor) => api.jobs.list({ state: p.state, kind: p.kind, cursor, limit: PAGE_SIZE } satisfies JobParams)),
    }),

  admins: () => queryOptions({ queryKey: qk.admins, queryFn: api.admins.list }),

  audit: (p: { action?: string; actor_id?: string; target_id?: string }) =>
    infiniteQueryOptions({
      queryKey: [...qk.audit, p.action ?? "", p.actor_id ?? "", p.target_id ?? ""],
      ...pager((cursor) => api.audit({ ...p, cursor, limit: PAGE_SIZE } satisfies AuditParams)),
    }),
};
