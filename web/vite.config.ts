import { defineConfig, type Plugin } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";
import path from "node:path";
import { appIndex } from "./indexer/plugin.ts";

const nativeConfig: Plugin = {
  name: "opendesk-native-config",
  configureServer(server) {
    const { VITE_API_URL, VITE_GATEWAY_URL, VITE_OPENDESK_DOCS_URL, VITE_SELF_HOSTED } = server.config.env;
    const config = JSON.stringify({ apiUrl: VITE_API_URL ?? "", gatewayUrl: VITE_GATEWAY_URL ?? "",
      docsUrl: VITE_OPENDESK_DOCS_URL || undefined, selfHosted: VITE_SELF_HOSTED === "1" });
    server.middlewares.use((request, response, next) => {
      if (request.url?.split("?", 1)[0] !== "/config.json" || (request.method !== "GET" && request.method !== "HEAD")) return next();
      response.setHeader("Content-Type", "application/json; charset=utf-8");
      response.setHeader("Cache-Control", "no-store");
      response.end(request.method === "HEAD" ? undefined : config);
    });
  },
};

// The app is served from "/" both by Cloudflare Pages and by the self-hosted Go
// binary, so every asset path is absolute from the root.
export default defineConfig({
  base: "/",
  plugins: [react(), tailwindcss(), appIndex(), nativeConfig],
  resolve: { alias: { "@": path.resolve(import.meta.dirname, "./src") } },
  build: {
    outDir: "dist",
    emptyOutDir: true,
    sourcemap: false,
    target: "es2022",
  },
  server: { port: 5173 },
  // Every page is a lazy chunk, so the dev server would only discover a page's
  // dependencies (the editor, charts) when it is first opened, re-bundle them and
  // break the page already loaded. Scanning all of src up front bundles them once.
  optimizeDeps: { entries: ["index.html", "src/**/*.{ts,tsx}", "!src/**/*.test.{ts,tsx}"] },
});
