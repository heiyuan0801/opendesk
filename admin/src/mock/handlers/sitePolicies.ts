import { SITE_POLICY_KINDS, type SitePolicyDocument, type SitePolicyKind } from "@/lib/api/endpoints";
import { get, invalid, notFound, permit, post, put, respond, s } from "../router";

const codes = ["en", "zh-CN", "zh-TW", "es", "fr", "de", "pt", "it", "nl", "pl", "cs", "ja", "ko", "tr", "az", "ar", "vi", "id", "th"];
const languages = codes.map((code) => ({ code, name: new Intl.DisplayNames([code], { type: "language" }).of(code) ?? code }));

export function registerSitePolicies() {
  const documents = new Map<string, SitePolicyDocument>();
  get("/v1/admin/site-policies", (ctx) => {
    permit(ctx, "admins.manage");
    return { documents: [...documents.values()], languages, public_base_url: "https://api.example.test", translation_available: true };
  });
  put("/v1/admin/site-policies/:kind/:language", (ctx) => {
    permit(ctx, "admins.manage");
    const kind = ctx.params.kind as SitePolicyKind;
    const language = ctx.params.language;
    if (!SITE_POLICY_KINDS.includes(kind) || !codes.includes(language)) throw notFound("Policy language");
    const action = s(ctx, "action");
    const key = `${kind}:${language}`;
    const current = documents.get(key) ?? {
      kind, language, draft_title: "", draft_body: "", published_title: "", published_body: "", published_at: null,
    };
    const title = s(ctx, "title")?.trim() ?? "";
    const body = s(ctx, "body")?.trim() ?? "";
    if ([...title].length > 200 || [...body].length > 16_000) throw invalid("The policy is too long.");
    let next: SitePolicyDocument;
    switch (action) {
      case "draft":
        if (!title || !body) throw invalid("Enter the policy title and text.");
        next = { ...current, draft_title: title, draft_body: body };
        break;
      case "publish":
        if (!title || !body) throw invalid("Enter the policy title and text.");
        next = { ...current, draft_title: title, draft_body: body, published_title: title, published_body: body, published_at: new Date().toISOString() };
        break;
      case "unpublish":
        if (!documents.has(key)) throw notFound("Policy");
        next = { ...current, published_title: "", published_body: "", published_at: null };
        break;
      default:
        throw invalid("Choose draft, publish or unpublish.");
    }
    documents.set(key, next);
    return next;
  });
  post("/v1/admin/site-policies/translate", (ctx) => {
    permit(ctx, "admins.manage");
    const title = s(ctx, "title");
    const body = s(ctx, "body");
    const target = s(ctx, "target_language");
    const source = s(ctx, "source_language");
    if (!title || !body || !target || !source || !codes.includes(target) || !codes.includes(source) || target === source) {
      throw invalid("Enter the content and two different supported languages.");
    }
    return respond(200, { title: `[${target}] ${title}`, body });
  });
}
