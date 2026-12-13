import { http } from "./client";

export type PlatformPlan = "free" | "pro" | "premium";
export type PlatformPlanOffer = {
  name?: string;
  description?: string;
  max_mailboxes?: number;
  max_members?: number;
  monthly_ai_usd?: number;
  import_files_per_message?: number;
  import_message_bytes?: number;
  import_bytes?: number;
  collab_storage_bytes?: number;
};
export type PlatformProvider = "stripe" | "wechat" | "alipay" | "epay";
export type EPayType = "alipay" | "wxpay" | "qqpay";
export type EPayTopUp = { cny_fen_per_usd: number; alipay: boolean; wxpay: boolean };
export type PlatformCycle = "pro_month" | "pro_year" | "premium_month" | "premium_year";
export type PlatformBillingSettings = {
  stripe: { enabled: boolean; secret_key?: string; webhook_secret?: string; top_up: string; trial_days?: number } & Record<PlatformCycle, string>;
  wechat: { enabled: boolean; app_id: string; merchant_id: string; serial: string; public_key_id: string; private_key?: string; api_v3_key?: string; public_key?: string };
  alipay: { enabled: boolean; app_id: string; seller_id: string; sandbox: boolean; private_key?: string; public_key?: string };
  epay: { enabled: boolean; gateway_url: string; merchant_id: string; pay_type: EPayType; merchant_key?: string; top_up?: EPayTopUp };
  cny_prices: Record<PlatformCycle, number>;
  catalog: Partial<Record<PlatformPlan, PlatformPlanOffer>>;
};
export type PlatformBillingView = {
  revision: number;
  active_revision: number;
  billing_enabled: boolean;
  active_providers: PlatformProvider[];
  settings: PlatformBillingSettings;
  credential_status: Record<string, boolean>;
  default_catalog: Record<PlatformPlan, PlatformPlanOffer>;
  webhook_urls: Record<PlatformProvider, string>;
};

export const platformBilling = {
  get: () => http.get<PlatformBillingView>("/v1/admin/platform-billing"),
  save: (revision: number, settings: PlatformBillingSettings) => http.put<PlatformBillingView>("/v1/admin/platform-billing", { revision, settings }),
};
