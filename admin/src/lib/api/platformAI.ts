import { http } from "./client";

export type PlatformAIModelPrice = {
  model: string;
  input_usd_per_mtok: number;
  output_usd_per_mtok: number;
};
export type PlatformAIPricing = { usage_markup?: number; model_prices: PlatformAIModelPrice[] };

export type PlatformAISettings = {
  revision: number;
  active_revision: number;
  active_provider: string;
  active_model: string;
  active_fast_model?: string;
  active_usage_markup?: number;
  use_deployment: boolean;
  base_url: string;
  model: string;
  fast_model: string;
  has_api_key: boolean;
  pricing?: PlatformAIPricing;
};

export type PlatformAIConnection = { revision: number; base_url?: string; api_key?: string };
export type PlatformAIProbe = PlatformAIConnection & { model?: string; fast_model?: string };
export type PlatformAIUpdate = PlatformAIProbe & { use_deployment: boolean; pricing?: PlatformAIPricing };
export type PlatformAIResult = {
  ok: boolean;
  reason?: "invalid_key" | "no_funds" | "unreachable" | "busy" | "model_unavailable" | "model_list_unavailable";
  models: string[];
};

const path = "/v1/admin/platform-ai";
export const platformAI = {
  get: () => http.get<PlatformAISettings>(path),
  save: (input: PlatformAIUpdate) => http.put<PlatformAISettings>(path, input),
  models: (input: PlatformAIConnection) => http.post<PlatformAIResult>(path + "/models", input),
  test: (input: PlatformAIProbe) => http.post<PlatformAIResult>(path + "/test", input),
};
