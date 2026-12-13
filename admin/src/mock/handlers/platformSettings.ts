import type { PlatformMailSettings, PlatformTranslationSettings, SocialLoginProvider, SocialLoginProviderKey } from "@/lib/api/endpoints";
import type { PlatformBillingSettings, PlatformBillingView } from "@/lib/api/platformBilling";
import type { PlatformAIPricing, PlatformAISettings } from "@/lib/api/platformAI";
import { conflict, get, invalid, permit, post, put, respond, s } from "../router";

export function registerPlatformSettings() {
  const emailPath = "/v1/admin/platform-mail";
  const deploymentMail: PlatformMailSettings = {
    driver: "log", source: "deployment", signup_enabled: true, from: "notifications@desk.example",
    host: "", port: 587, tls: "starttls", username: "", has_password: false,
  };
  let mail = deploymentMail;
  get(emailPath, (ctx) => {
    permit(ctx, "admins.manage");
    return mail;
  });
  put(emailPath, (ctx) => {
    permit(ctx, "admins.manage");
    const signup_enabled = ctx.body.signup_enabled === true;
    if (ctx.body.use_deployment === true) {
      mail = { ...deploymentMail, signup_enabled };
    } else {
      const from = s(ctx, "from"), host = s(ctx, "host"), port = Number(ctx.body.port);
      const tls = s(ctx, "tls");
      if (!from || !host || !Number.isInteger(port) || port < 1 || port > 65535 || (tls !== "starttls" && tls !== "tls" && tls !== "none")) {
        throw invalid("Enter the sender, SMTP server, port and encryption.");
      }
      const username = s(ctx, "username") ?? "";
      const sameServer = mail.host === host && mail.port === port && mail.username === username;
      const has_password = !!username && (!!s(ctx, "password") || (sameServer && mail.has_password));
      if (username && !has_password) throw invalid("Enter the SMTP password for this server and username.");
      mail = { source: "admin", driver: "smtp", signup_enabled, from, host, port, tls, username, has_password };
    }
    return mail;
  });
  post(emailPath + "/test", (ctx) => {
    permit(ctx, "admins.manage");
    if (!s(ctx, "recipient")?.includes("@")) throw invalid("Enter a recipient address.");
    if (mail.driver === "log") throw conflict("Set a working mail transport first.", "mail_log_only");
    return respond(204);
  });

  const socialPath = "/v1/admin/platform-social-login";
  const providers = new Map<SocialLoginProviderKey, SocialLoginProvider>(
    (["google", "github", "x"] as const).map((provider) => [
      provider, { provider, enabled: false, client_id: "", secret_set: false, callback_url: `http://localhost:8080/v1/auth/oauth/${provider}/callback` },
    ]),
  );
  get(socialPath, (ctx) => {
    permit(ctx, "admins.manage");
    return { providers: [...providers.values()] };
  });
  put(socialPath + "/:provider", (ctx) => {
    permit(ctx, "admins.manage");
    const provider = ctx.params.provider as SocialLoginProviderKey;
    const prior = providers.get(provider);
    if (!prior) throw invalid("Choose an available sign-in provider.");
    const client_id = s(ctx, "client_id") ?? "";
    const secret_set = !!client_id && (!!s(ctx, "client_secret") || (prior.client_id === client_id && prior.secret_set));
    const enabled = ctx.body.enabled === true;
    if (enabled && !secret_set) throw invalid("Enter a client ID and secret to enable sign-in.");
    const next = { ...prior, enabled, client_id, secret_set };
    providers.set(provider, next);
    return next;
  });

  const billingPath = "/v1/admin/platform-billing";
  const billing: PlatformBillingView = {
    revision: 0, active_revision: 0, billing_enabled: false, active_providers: [], credential_status: {},
    settings: {
      stripe: { enabled: false, top_up: "", pro_month: "", pro_year: "", premium_month: "", premium_year: "" },
      wechat: { enabled: false, app_id: "", merchant_id: "", serial: "", public_key_id: "" },
      alipay: { enabled: false, app_id: "", seller_id: "", sandbox: false },
      epay: { enabled: false, gateway_url: "", merchant_id: "", pay_type: "alipay", top_up: { cny_fen_per_usd: 0, alipay: false, wxpay: false } },
      cny_prices: { pro_month: 0, pro_year: 0, premium_month: 0, premium_year: 0 }, catalog: {},
    },
    default_catalog: { free: { max_mailboxes: 1, max_members: 1, monthly_ai_usd: 0.5 }, pro: { monthly_ai_usd: 10 }, premium: { monthly_ai_usd: 30 } },
    webhook_urls: {
      stripe: "http://localhost:8080/v1/billing/stripe/webhook",
      wechat: "http://localhost:8080/v1/billing/domestic/wechat-pay/webhook",
      alipay: "http://localhost:8080/v1/billing/domestic/alipay/webhook",
      epay: "http://localhost:8080/v1/billing/domestic/epay/webhook",
    },
  };
  get(billingPath, (ctx) => {
    permit(ctx, "admins.manage");
    return billing;
  });
  put(billingPath, (ctx) => {
    permit(ctx, "admins.manage");
    if (ctx.body.revision !== billing.revision) throw conflict("Refresh the saved settings before retrying.", "billing_settings_changed");
    const settings = ctx.body.settings as PlatformBillingSettings | undefined;
    if (!settings?.stripe || !settings.wechat || !settings.alipay || !settings.cny_prices || !settings.catalog) {
      throw invalid("Complete the billing settings.");
    }
    const { secret_key, webhook_secret, ...stripe } = settings.stripe;
    const { private_key: wechatPrivate, api_v3_key, public_key: wechatPublic, ...wechat } = settings.wechat;
    const { private_key: alipayPrivate, public_key: alipayPublic, ...alipay } = settings.alipay;
    const { merchant_key: epayKey, ...epay } = settings.epay ?? billing.settings.epay;
    if (epay.gateway_url !== billing.settings.epay.gateway_url || epay.merchant_id !== billing.settings.epay.merchant_id) {
      billing.credential_status.epay_merchant_key = false;
    }
    for (const [key, value] of Object.entries({
      stripe_secret_key: secret_key, stripe_webhook_secret: webhook_secret,
      wechat_private_key: wechatPrivate, wechat_api_v3_key: api_v3_key, wechat_public_key: wechatPublic,
      alipay_private_key: alipayPrivate, alipay_public_key: alipayPublic,
      epay_merchant_key: epayKey,
    })) {
      if (value) billing.credential_status[key] = true;
    }
    billing.settings = { ...settings, stripe, wechat, alipay, epay: { ...epay, top_up: epay.top_up ?? billing.settings.epay.top_up } };
    billing.revision += 1;
    return billing;
  });

  const platformAIPath = "/v1/admin/platform-ai";
  const deploymentAI: PlatformAISettings = {
    revision: 0, active_revision: 0, active_provider: "none", active_model: "",
    active_fast_model: "", active_usage_markup: 1.5, pricing: { model_prices: [] },
    use_deployment: true, base_url: "", model: "", fast_model: "", has_api_key: false,
  };
  let platformAI = deploymentAI;
  get(platformAIPath, (ctx) => {
    permit(ctx, "admins.manage");
    return platformAI;
  });
  put(platformAIPath, (ctx) => {
    permit(ctx, "admins.manage");
    if (ctx.body.revision !== platformAI.revision) throw conflict("Refresh before editing.", "platform_ai_settings_changed");
    const revision = platformAI.revision + 1;
    const pricing = (ctx.body.pricing as PlatformAIPricing | undefined) ?? platformAI.pricing;
    if (ctx.body.use_deployment === true) {
      platformAI = { ...deploymentAI, revision, pricing };
      return platformAI;
    }
    const base_url = s(ctx, "base_url")?.trim();
    const model = s(ctx, "model")?.trim();
    const fast_model = s(ctx, "fast_model")?.trim() ?? "";
    const has_api_key = !!s(ctx, "api_key") || (base_url === platformAI.base_url && platformAI.has_api_key);
    if (!base_url || !model || !has_api_key) throw invalid("Enter an endpoint, API key and model.");
    platformAI = { ...platformAI, revision, base_url, model, fast_model, has_api_key, pricing, use_deployment: false };
    return platformAI;
  });
  post(platformAIPath + "/models", (ctx) => {
    permit(ctx, "admins.manage");
    return { ok: true, models: ["support-preview", "support-preview-fast"] };
  });
  post(platformAIPath + "/test", (ctx) => {
    permit(ctx, "admins.manage");
    return { ok: true, models: [] };
  });

  const translationPath = "/v1/admin/platform-translation";
  let translation: PlatformTranslationSettings = {
    enabled: false,
    default_provider: "workspace_ai",
    base_url: "https://index-translate.bilibili.com/v1",
    model: "Index-Translate-35B-A3B",
    has_api_key: false,
  };
  get(translationPath, (ctx) => {
    permit(ctx, "admins.manage");
    return translation;
  });
  put(translationPath, (ctx) => {
    permit(ctx, "admins.manage");
    const enabled = ctx.body.enabled === true;
    const default_provider = s(ctx, "default_provider");
    const base_url = s(ctx, "base_url")?.trim();
    const model = s(ctx, "model")?.trim();
    if (!base_url || !model || (default_provider !== "workspace_ai" && default_provider !== "bilibili")) {
      throw invalid("Choose a translation channel and enter its endpoint and model.");
    }
    if (default_provider === "bilibili" && !enabled) throw invalid("Enable Index-Translate first.");
    const has_api_key = ctx.body.clear_api_key !== true &&
      (!!s(ctx, "api_key") || (translation.has_api_key && translation.base_url === base_url));
    translation = { enabled, default_provider, base_url, model, has_api_key };
    return translation;
  });
  post(translationPath + "/test", (ctx) => {
    permit(ctx, "admins.manage");
    return { translation: "Hello, world." };
  });
}
