import { spawnSync } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, renameSync, rmSync, symlinkSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import publicLinks from "./public-links.cjs";

if (process.platform !== "darwin" || process.arch !== "arm64") {
  throw new Error("Build this preview on an Apple silicon Mac.");
}

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const output = resolve(process.env.OPENDESK_DESKTOP_ARTIFACT_DIR || join(root, "release"));
const version = JSON.parse(readFileSync(join(root, "package.json"), "utf8")).version;
const hosted = process.argv[2] === "--hosted";
const env = {
  ...process.env,
  OPENDESK_DESKTOP_LOCAL_PREVIEW: hosted ? "0" : "1",
  OPENDESK_UPDATE_URL: "",
  OPENDESK_RELEASE_NOTES_URL: "",
  GITHUB_REPOSITORY: "",
};
const { productName } = publicLinks(env);
const name = `${productName.replaceAll(" ", "-")}-${version}-mac-arm64.dmg`;

function run(command, args) {
  const result = spawnSync(command, args, { cwd: root, env, stdio: "inherit" });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`${command} failed (${result.status ?? result.signal})`);
}

mkdirSync(output, { recursive: true });
const work = mkdtempSync(join(output, ".local-mac-"));
try {
  const buildDir = join(work, "build");
  const electron = join(root, "node_modules", "electron", "dist");
  run(process.execPath, ["scripts/build.mjs"]);
  run(join(root, "node_modules", ".bin", "electron-builder"), ["--config", "electron-builder.config.cjs", "--mac", "--arm64", "--dir", "--publish", "never",
    `--config.directories.output=${buildDir}`,
    ...(hosted ? ["--config.mac.identity=-", "--config.mac.hardenedRuntime=false", "--config.mac.notarize=false"] : []),
    ...(existsSync(join(electron, "Electron.app")) ? [`--config.electronDist=${electron}`] : []),
  ]);

  const stage = join(work, "image");
  const bundle = `${productName}.app`;
  mkdirSync(stage);
  run("/usr/bin/ditto", [join(buildDir, "mac-arm64", bundle), join(stage, bundle)]);
  symlinkSync("/Applications", join(stage, "Applications"));
  const image = join(work, name);
  run("/usr/bin/hdiutil", ["create", "-srcfolder", stage, "-volname", productName, "-format", "UDZO", image]);
  renameSync(image, join(output, name));
  console.log(`Created ${join(output, name)}`);
} finally {
  rmSync(work, { recursive: true, force: true });
}
