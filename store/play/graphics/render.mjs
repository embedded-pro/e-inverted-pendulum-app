// Renders the store icon, the feature graphic and the framed phone screenshots.
import { readFile } from "node:fs/promises";
import { dirname, join } from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

// CommonJS resolution, so that a global Playwright install is found through NODE_PATH.
const { chromium } = createRequire(import.meta.url)("playwright");

const here = dirname(fileURLToPath(import.meta.url));
const images = [
  { template: "icon.html", output: "icon-512.png", width: 512, height: 512 },
  { template: "feature-graphic.html", output: "feature-graphic.png", width: 1024, height: 500 },
];

const screenshots = [
  ["1-drive", "Drive with one thumb", "Hold to arm, then steer with the joystick."],
  ["2-watch", "Watch it balance", "Live pitch, speed, turn rate and motor effort."],
  ["3-tuning", "Tune it live", "Switch between PID and LQR and adjust each gain."],
  ["4-calibration", "Calibrate in place", "Axis map, stillness, signs and wheel geometry."],
  ["5-connect", "Link in seconds", "Bluetooth Low Energy. No account, no internet."],
];
const raw = join(here, "..", "screenshots", "raw");
const framed = join(here, "..", "screenshots");

const mark = await readFile(join(here, "mark.svg"), "utf8");
const browser = await chromium.launch();
for (const image of images) {
  const html = (await readFile(join(here, image.template), "utf8")).replace("<!--MARK-->", mark);
  const page = await browser.newPage({ viewport: { width: image.width, height: image.height } });
  await page.setContent(html);
  await page.evaluate(() => document.fonts.ready);
  await page.screenshot({ path: join(here, image.output) });
}
const frame = await readFile(join(here, "screenshot.html"), "utf8");
for (const [name, title, text] of screenshots) {
  const image = (await readFile(join(raw, `${name}.png`))).toString("base64");
  const html = frame
    .replace("<!--TITLE-->", title)
    .replace("<!--TEXT-->", text)
    .replace("<!--IMAGE-->", `data:image/png;base64,${image}`);
  const page = await browser.newPage({ viewport: { width: 1080, height: 1920 } });
  await page.setContent(html, { waitUntil: "load" });
  await page.evaluate(() => document.fonts.ready);
  await page.screenshot({ path: join(framed, `${name}.png`) });
}
await browser.close();
