// Public addresses for documentation served beside this instance.
const appOrigin = import.meta.env.PUBLIC_OPENDESK_APP_URL?.replace(/\/+$/, "");
export const siteURL = import.meta.env.PUBLIC_OPENDESK_SITE_URL || (import.meta.env.DEV ? "http://localhost:4321" : undefined);
export const apiURL = import.meta.env.PUBLIC_OPENDESK_API_URL?.replace(/\/+$/, "") || (import.meta.env.DEV ? "http://localhost:8080" : undefined);
export const appURL = appOrigin && appOrigin === siteURL?.replace(/\/+$/, "")
  ? `${appOrigin}/app/` : appOrigin || (import.meta.env.DEV ? "http://localhost:5173" : undefined);
export const apiDocsPath = apiURL && import.meta.env.PUBLIC_OPENDESK_DOCS_URL?.replace(/\/+$/, "") === `${apiURL}/docs` ? "/v1/docs" : "/docs";
