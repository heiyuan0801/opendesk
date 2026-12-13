import type { SiteSettings } from "@/lib/api/endpoints";
import { get, invalid, notFound, permit, post, put, s } from "../router";
import { audit } from "../shapes";

const defaults: SiteSettings = { name: "opendesk", websiteUrl: "http://localhost:4321", docsUrl: "http://localhost:4322" };

export function registerSiteSettings() {
  let settings = defaults;
  get("/v1/admin/site-settings", (ctx) => {
    permit(ctx, "admins.manage");
    return settings;
  });
  put("/v1/admin/site-settings", (ctx) => {
    const by = permit(ctx, "admins.manage");
    const name = s(ctx, "name")?.trim();
    if (!name || [...name].length > 40 || /\p{Cc}/u.test(name)) throw invalid("Enter a website name of up to 40 characters.");
    const contactEmail = s(ctx, "contactEmail")?.trim();
    if (contactEmail && (contactEmail.length > 254 || !/^[^\s@<>,]+@[^\s@<>,]+$/.test(contactEmail))) throw invalid("Enter a single contact email address.");
    settings = {
      name, logoUrl: s(ctx, "logoUrl"), iconUrl: s(ctx, "iconUrl"),
      websiteUrl: s(ctx, "websiteUrl") || defaults.websiteUrl, docsUrl: s(ctx, "docsUrl") || defaults.docsUrl,
      termsUrl: s(ctx, "termsUrl"), privacyUrl: s(ctx, "privacyUrl"), contactEmail: contactEmail || undefined,
    };
    audit(by, "site_settings.updated", "instance", null);
    return settings;
  });
  post("/v1/admin/site-settings/images/:kind", (ctx) => {
    const by = permit(ctx, "admins.manage");
    if (ctx.params.kind !== "logo" && ctx.params.kind !== "icon") throw notFound("Image kind");
    const file = ctx.body.file;
    if (!(file instanceof File) || file.size > 5 * 1024 * 1024 || !/^(image\/(png|jpeg|gif|webp))?$/.test(file.type)) {
      throw invalid("Choose a PNG, JPEG, GIF, or WebP image no larger than 5 MB.");
    }
    audit(by, "site_settings.image_uploaded", "instance", null, { kind: ctx.params.kind });
    return { url: "/icon-192.png" };
  });
}
