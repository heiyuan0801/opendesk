// Convert the shared HeyKefu launcher artwork to native desktop icon sizes.
const { app, BrowserWindow, nativeImage } = require("electron");
const { mkdirSync, readFileSync, writeFileSync } = require("node:fs");
const { join } = require("node:path");

const build = join(__dirname, "../build");
const source = readFileSync(join(__dirname, "../../brand/heykefu/app-icon.png"));

app.whenReady().then(async () => {
  const artwork = nativeImage.createFromBuffer(source);
  if (artwork.isEmpty()) throw new Error("The HeyKefu icon could not be read.");

  const win = new BrowserWindow({
    width: 1024, height: 1024, show: false, frame: false, transparent: true,
    webPreferences: { offscreen: true, contextIsolation: true, sandbox: true },
  });
  try {
    const html = `<body style="margin:0;background:transparent"><img alt="" style="position:absolute;top:100px;left:100px;width:824px;height:824px;border-radius:185px" src="data:image/png;base64,${source.toString("base64")}"></body>`;
    await win.loadURL(`data:text/html;charset=utf-8,${encodeURIComponent(html)}`);
    await win.webContents.executeJavaScript("document.images[0].decode()");
    const tile = await win.webContents.capturePage({ x: 0, y: 0, width: 1024, height: 1024 });

    const fullBleed = artwork.resize({ width: 512, height: 512, quality: "best" }).toPNG();
    mkdirSync(join(build, "icons"), { recursive: true });
    writeFileSync(join(build, "icon.png"), tile.resize({ width: 1024, height: 1024 }).toPNG());
    writeFileSync(join(build, "icon-win.png"), fullBleed);
    writeFileSync(join(build, "icons/512x512.png"), fullBleed);
    console.log("HeyKefu icons written to desktop/build");
  } finally {
    win.destroy();
  }
}).then(() => app.quit(), (error) => {
  console.error(error);
  app.exit(1);
});
