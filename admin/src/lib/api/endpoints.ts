// Every admin API route (contracts/admin.md "Endpoints").

import { authRequest, http, setSession } from "./client";
import { platformBilling } from "./platformBilling";
import type {
  AdminAuditLog,
  AdminAuthResult,
  AdminComplimentaryInput,
  AdminHealth,
  AdminJob,
  AdminJobStats,
  AdminLimits,
  AdminMe,
  AdminOrder,
  AdminRole,
  AdminSummary,
  AdminUpdates,
  AdminUser,
  AdminUserRow,
  AdminWorkspace,
  AdminWorkspaceRow,
  AdminTestWorkspace,
  ChangeTestWorkspaceInput,
  CreateTestWorkspaceInput,
  ImportStripeOrdersInput,
  ImportStripeOrdersResult,
  InstanceAdmin,
  OrderFilters,
  Page,
  RefundOrderInput,
  SampleRequest,
  TestWorkspaceResult,
} from "./types";

const id = encodeURIComponent;

export type ListParams = { q?: string; filter?: string; cursor?: string | null; limit?: number };
export type JobParams = { state?: string; kind?: string; queue?: string; cursor?: string | null; limit?: number };
export type AuditParams = { action?: string; target_id?: string; actor_id?: string; cursor?: string | null; limit?: number };

export type CampaignSettings = {
  name: string;
  reward_bps: number;
  stripe_promotion_code: string;
  enabled: boolean;
  starts_at: string;
  ends_at: string | null;
};
export type Campaign = CampaignSettings & { id: string; links: number; invited: number; converted: number; url: string };

export type PlanRedemptionTerms = {
  name: string;
  plan: "pro" | "premium";
  duration_days: number;
  max_claims: number;
  expires_at?: string;
};
export type PlanRedemption = PlanRedemptionTerms & {
  id: string;
  code: string;
  url: string;
  claims: number;
  enabled: boolean;
  created_at: string;
};

export type SiteSettings = {
  name: string;
  logoUrl?: string;
  iconUrl?: string;
  websiteUrl?: string;
  docsUrl?: string;
  termsUrl?: string;
  privacyUrl?: string;
  contactEmail?: string;
};
export type SiteImageKind = "logo" | "icon";

export type PlatformMailSettings = {
  source: "deployment" | "admin";
  driver: string;
  signup_enabled: boolean;
  from: string;
  host: string;
  port: number;
  tls: "starttls" | "tls" | "none";
  username: string;
  has_password: boolean;
};
export type PlatformMailUpdate = {
  use_deployment: boolean;
  signup_enabled: boolean;
  from?: string;
  host?: string;
  port?: number;
  tls?: PlatformMailSettings["tls"];
  username?: string;
  password?: string;
};

export type SocialLoginProviderKey = "google" | "github" | "x";
export type SocialLoginProvider = {
  provider: SocialLoginProviderKey;
  enabled: boolean;
  client_id: string;
  secret_set: boolean;
  callback_url: string;
};
export type SocialLoginUpdate = Pick<SocialLoginProvider, "enabled" | "client_id"> & { client_secret?: string };

export type PlatformTranslationProvider = "workspace_ai" | "bilibili";
export type PlatformTranslationSettings = {
  enabled: boolean;
  default_provider: PlatformTranslationProvider;
  base_url: string;
  model: string;
  has_api_key: boolean;
};
export type PlatformTranslationUpdate = Omit<PlatformTranslationSettings, "has_api_key"> & {
  api_key?: string;
  clear_api_key?: boolean;
};

export const SITE_POLICY_KINDS = ["privacy", "terms", "refund", "contact"] as const;
export type SitePolicyKind = (typeof SITE_POLICY_KINDS)[number];
export type PolicyText = { title: string; body: string };
export type SitePolicyChange = { action: "unpublish" } | (PolicyText & { action: "draft" | "publish" });
export type SitePolicyDocument = {
  kind: SitePolicyKind;
  language: string;
  draft_title: string;
  draft_body: string;
  published_title: string;
  published_body: string;
  published_at: string | null;
};
export type SitePolicies = {
  documents: SitePolicyDocument[];
  languages: { code: string; name: string }[];
  public_base_url: string;
  translation_available: boolean;
};

export const api = {
  auth: {
    login: (b: { email: string; password: string; turnstile_token?: string }) => authRequest<{ mfa_token: string }>("/v1/admin/auth/login", b),
    mfa: async (b: { mfa_token: string; code: string }) => {
      const r = await authRequest<AdminAuthResult>("/v1/admin/auth/mfa", b);
      setSession(r);
      return r;
    },
    logout: async () => {
      try {
        await authRequest<void>("/v1/admin/auth/logout");
      } finally {
        setSession(null);
      }
    },
  },
  me: () => http.get<AdminMe>("/v1/admin/me"),
  summary: () => http.get<AdminSummary>("/v1/admin/summary"),
  health: () => http.get<AdminHealth>("/v1/admin/health"),
  checkUpdates: () => http.post<AdminUpdates>("/v1/admin/updates/check"),
  campaigns: {
    list: () => http.get<Campaign[]>("/v1/admin/campaigns"),
    create: (body: CampaignSettings) => http.post<Campaign>("/v1/admin/campaigns", body),
    update: (campaignId: string, body: CampaignSettings) => http.put<Campaign>(`/v1/admin/campaigns/${id(campaignId)}`, body),
  },
  planRedemptionCodes: {
    list: (cursor: string | null) => http.get<Page<PlanRedemption> & { billing_enabled: boolean }>("/v1/admin/plan-redemption-codes", { cursor }),
    create: (body: PlanRedemptionTerms) => http.post<PlanRedemption>("/v1/admin/plan-redemption-codes", body),
    setEnabled: (codeId: string, enabled: boolean) => http.patch<PlanRedemption>(`/v1/admin/plan-redemption-codes/${id(codeId)}`, { enabled }),
  },
  orders: {
    list: (p: OrderFilters & { cursor?: string | null; limit?: number }) => http.get<Page<AdminOrder>>("/v1/admin/orders", p),
    refund: (orderId: string, body: RefundOrderInput) => http.post<AdminOrder>(`/v1/admin/orders/${id(orderId)}/refund`, body),
    importStripe: (body: ImportStripeOrdersInput) => http.post<ImportStripeOrdersResult>("/v1/admin/orders/import", body),
  },
  platformMail: {
    get: () => http.get<PlatformMailSettings>("/v1/admin/platform-mail"),
    save: (body: PlatformMailUpdate) => http.put<PlatformMailSettings>("/v1/admin/platform-mail", body),
    test: (body: { recipient: string }) => http.post<void>("/v1/admin/platform-mail/test", body),
  },
  platformSocialLogin: {
    get: () => http.get<{ providers: SocialLoginProvider[] }>("/v1/admin/platform-social-login"),
    save: (provider: SocialLoginProviderKey, body: SocialLoginUpdate) =>
      http.put<SocialLoginProvider>(`/v1/admin/platform-social-login/${id(provider)}`, body),
  },
  platformBilling,
  platformTranslation: {
    get: () => http.get<PlatformTranslationSettings>("/v1/admin/platform-translation"),
    save: (body: PlatformTranslationUpdate) => http.put<PlatformTranslationSettings>("/v1/admin/platform-translation", body),
    test: (settings?: PlatformTranslationUpdate) =>
      http.post<{ translation: string }>("/v1/admin/platform-translation/test", settings ? { settings } : {}),
  },
  siteSettings: {
    get: () => http.get<SiteSettings>("/v1/admin/site-settings"),
    save: (body: SiteSettings) => http.put<SiteSettings>("/v1/admin/site-settings", body),
    upload: (kind: SiteImageKind, file: File) => {
      const body = new FormData();
      body.set("file", file);
      return http.post<{ url: string }>(`/v1/admin/site-settings/images/${kind}`, body);
    },
  },
  sitePolicies: {
    list: () => http.get<SitePolicies>("/v1/admin/site-policies"),
    save: (kind: SitePolicyKind, language: string, body: SitePolicyChange) =>
      http.put<SitePolicyDocument>(`/v1/admin/site-policies/${id(kind)}/${id(language)}`, body),
    translate: (body: PolicyText & { source_language: string; target_language: string }) =>
      http.post<PolicyText>("/v1/admin/site-policies/translate", body),
  },

  users: {
    list: (p: ListParams) => http.get<Page<AdminUserRow>>("/v1/admin/users", p),
    get: (uid: string) => http.get<AdminUser>(`/v1/admin/users/${id(uid)}`),
    revokeSessions: (uid: string, sessionId?: string) => http.post<void>(`/v1/admin/users/${id(uid)}/sessions/revoke`, sessionId ? { session_id: sessionId } : {}),
    resendVerification: (uid: string) => http.post<void>(`/v1/admin/users/${id(uid)}/verification-email`),
    suspend: (uid: string, reason: string) => http.post<AdminUser>(`/v1/admin/users/${id(uid)}/suspend`, { reason }),
    unsuspend: (uid: string) => http.post<AdminUser>(`/v1/admin/users/${id(uid)}/unsuspend`),
    disableMfa: (uid: string, code: string) => http.post<AdminUser>(`/v1/admin/users/${id(uid)}/mfa/disable`, { code }),
    remove: (uid: string, code: string, confirmEmail: string) => http.del(`/v1/admin/users/${id(uid)}`, { code, confirm_email: confirmEmail }),
  },

  workspaces: {
    list: (p: ListParams) => http.get<Page<AdminWorkspaceRow>>("/v1/admin/workspaces", p),
    get: (wid: string) => http.get<AdminWorkspace>(`/v1/admin/workspaces/${id(wid)}`),
    suspend: (wid: string, reason: string) => http.post<AdminWorkspace>(`/v1/admin/workspaces/${id(wid)}/suspend`, { reason }),
    unsuspend: (wid: string) => http.post<AdminWorkspace>(`/v1/admin/workspaces/${id(wid)}/unsuspend`),
    setLimits: (wid: string, limits: AdminLimits) => http.put<AdminWorkspace>(`/v1/admin/workspaces/${id(wid)}/limits`, limits),
    setComplimentary: (wid: string, body: AdminComplimentaryInput) => http.put<AdminWorkspace>(`/v1/admin/workspaces/${id(wid)}/complimentary`, body),
    grantAi: (wid: string, amountUsd: number, note: string) => http.post<AdminWorkspace>(`/v1/admin/workspaces/${id(wid)}/ai-grants`, { amount_usd: amountUsd, note }),
    remove: (wid: string, code: string, confirmName: string) => http.del(`/v1/admin/workspaces/${id(wid)}`, { code, confirm_name: confirmName }),
  },

  testWorkspaces: {
    list: (p: { cursor?: string | null; limit?: number }) => http.get<Page<AdminTestWorkspace>>("/v1/admin/test-workspaces", p),
    create: (b: CreateTestWorkspaceInput) => http.post<TestWorkspaceResult>("/v1/admin/test-workspaces", b),
    change: (wid: string, b: ChangeTestWorkspaceInput) => http.patch<TestWorkspaceResult>(`/v1/admin/test-workspaces/${id(wid)}`, b),
    addSample: (wid: string, b: SampleRequest) => http.post<AdminTestWorkspace>(`/v1/admin/workspaces/${id(wid)}/sample-data`, b),
  },

  jobs: {
    list: (p: JobParams) => http.get<Page<AdminJob>>("/v1/admin/jobs", p),
    stats: () => http.get<AdminJobStats>("/v1/admin/jobs/stats"),
    retry: (jid: number) => http.post<AdminJob>(`/v1/admin/jobs/${jid}/retry`),
    cancel: (jid: number) => http.post<AdminJob>(`/v1/admin/jobs/${jid}/cancel`),
  },

  admins: {
    list: () => http.get<InstanceAdmin[]>("/v1/admin/admins"),
    grant: (b: { email: string; role: AdminRole; code: string }) => http.post<InstanceAdmin>("/v1/admin/admins", b),
    setRole: (uid: string, role: AdminRole, code: string) => http.patch<InstanceAdmin>(`/v1/admin/admins/${id(uid)}`, { role, code }),
    revoke: (uid: string, code: string) => http.del(`/v1/admin/admins/${id(uid)}`, { code }),
  },

  audit: (p: AuditParams) => http.get<Page<AdminAuditLog>>("/v1/admin/audit", p),
};
