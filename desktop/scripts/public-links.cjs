// Public deployment addresses used by both the bundled app and its installer.
function httpsLink(raw) {
  try {
    const url = new URL(raw ?? "");
    if (url.protocol === "https:" && !url.username && !url.password && !url.search && !url.hash) return url.href;
  } catch {
    // An omitted address leaves the corresponding link unavailable.
  }
}

module.exports = function publicLinks(env) {
  if (env.OPENDESK_DESKTOP_LOCAL_PREVIEW === "1") {
    return {
      localPreview: true,
      productName: "HeyKefu Local",
      server: "http://localhost:5173",
      api: "http://localhost:8080",
      docs: "http://localhost:4322",
      website: "http://localhost:4321",
    };
  }
  const githubRepo = env.GITHUB_REPOSITORY ?? "";
  const repo = /^[\w.-]+\/[\w.-]+$/.test(githubRepo) && githubRepo.toLowerCase() !== "useopendesk/opendesk" ? githubRepo : undefined;
  return {
    productName: "HeyKefu",
    server: "https://heykefu.com",
    api: "https://heykefu.com",
    entryPath: "/app/",
    docs: "https://heykefu.com/docs/",
    website: "https://heykefu.com",
    updates: httpsLink(env.OPENDESK_UPDATE_URL || (repo ? `https://github.com/${repo}/releases/download/desktop-latest` : undefined)),
    releaseNotes: httpsLink(env.OPENDESK_RELEASE_NOTES_URL || (repo ? `https://github.com/${repo}/releases/tag/` : undefined)),
  };
};
