// Renders icon-512.png and feature-graphic.png from mark.svg and the two HTML templates.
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

const mark = await readFile(join(here, "mark.svg"), "utf8");
const browser = await chromium.launch();
for (const image of images) {
  const html = (await readFile(join(here, image.template), "utf8")).replace("<!--MARK-->", mark);
  const page = await browser.newPage({ viewport: { width: image.width, height: image.height } });
  await page.setContent(html);
  await page.evaluate(() => document.fonts.ready);
  await page.screenshot({ path: join(here, image.output) });
}
await browser.close();
