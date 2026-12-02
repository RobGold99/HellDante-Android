// Renders www/logo.svg into the icon files @capacitor/assets expects (uses sharp, installed with @capacitor/assets).
const sharp = require("sharp"), fs = require("fs");
(async () => {
  const svg = fs.readFileSync("www/logo.svg");
  const S = 1024, inner = Math.round(S * 0.66), off = (S - inner) / 2;
  const logo = await sharp(svg, { density: 400 }).resize(inner, inner).png().toBuffer();
  const white = { create: { width: S, height: S, channels: 4, background: "#ffffff" } };
  const clear = { create: { width: S, height: S, channels: 4, background: { r: 0, g: 0, b: 0, alpha: 0 } } };
  await sharp(white).png().toFile("resources/icon-background.png");
  await sharp(clear).composite([{ input: logo, left: off, top: off }]).png().toFile("resources/icon-foreground.png");
  await sharp(white).composite([{ input: logo, left: off, top: off }]).png().toFile("resources/icon-only.png");
  console.log("icons ready");
})();
