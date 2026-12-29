// Draws the store pictures in the sizes that Amazon and Google ask for: node draw-images.js "Quran" "TV"
// Needs Playwright (https://playwright.dev). The colours are those of the app's icon.
const path = require('path');
const { chromium } = require('playwright');

const [first = 'Quran', second = 'TV'] = process.argv.slice(2);
const amazon = path.join(__dirname, 'listing', 'images');
const google = path.join(__dirname, 'google-play', 'images');

const squares = (stroke, width) => `<g fill="none" stroke="${stroke}" stroke-width="${width}" stroke-linejoin="round">
  <rect x="22" y="22" width="56" height="56"/><rect x="22" y="22" width="56" height="56" transform="rotate(45 50 50)"/></g>`;
const book = `<path d="M50 41 C44 36 36 36 31 38 V60 C36 58 44 58 50 63 C56 58 64 58 69 60 V38 C64 36 56 36 50 41 Z M50 41 V63"
  fill="#F6F1E4" stroke="#12343B" stroke-width="2" stroke-linejoin="round"/>`;
const mark = size => `<svg width="${size}" height="${size}" viewBox="0 0 100 100">${squares('#E8C77A', 3.5)}
  ${book}</svg>`;
const back = 'background:linear-gradient(135deg,#0E2A30,#1B4A54)';

const square = (size, corner = .18) => `<div style="width:${size}px;height:${size}px;${back};border-radius:${size * corner}px;
  display:flex;align-items:center;justify-content:center">${mark(size * .86)}</div>`;

const banner = (width, height) => `<div style="width:${width}px;height:${height}px;${back};display:flex;
  align-items:center;justify-content:center"><div style="display:flex;align-items:center;gap:24px;zoom:${height / 720};
  font:600 132px 'DejaVu Sans',sans-serif;line-height:1.2;color:#F6F1E4">${mark(370)}
  <span>${first}<br><span style="font-size:78px;color:#E8C77A">${second}</span></span></div></div>`;

const leaf = lift => `M0 ${-lift} C-90 ${-60 - lift} -250 ${-70 - lift} -380 ${-20 - lift} L-340 ${-300 - lift}
  C-230 ${-345 - lift} -90 ${-335 - lift} 0 ${-280 - lift} Z`;
const lines = [...Array(9).keys()].map(line => {
  const y = -70 - line * 25;
  const side = -338 + line * 3.4;
  return `<path d="M-32 ${y - 8} C-110 ${y - 42} -220 ${y - 50} ${side} ${y - 16}"/>`;
}).join('');
const halfBook = `<path d="M0 26 C-90 -30 -250 -40 -404 14 L-362 -290 L0 -270 Z" fill="#B98F45"/>
  ${[0, 5, 10, 15].map(lift => `<path d="${leaf(lift)}" fill="#EADFC8" stroke="#C9B88F" stroke-width="1"/>`).join('')}
  <path d="${leaf(20)}" fill="url(#paper)"/>
  <g fill="none" stroke="#B9A67C" stroke-width="5" stroke-linecap="round" opacity=".55">${lines}</g>`;
const openBook = `<svg width="960" height="620" viewBox="-430 -400 860 480" style="position:absolute;left:910px;top:110px">
  <defs><linearGradient id="paper" x1="0" x2="1"><stop offset="0" stop-color="#FBF6EA"/>
    <stop offset=".8" stop-color="#F3EAD6"/><stop offset="1" stop-color="#CDBE9C"/></linearGradient></defs>
  <g>${halfBook}</g><g transform="scale(-1 1)">${halfBook}</g></svg>`;

// Fire TV writes the app's texts over the left and the bottom, so the picture is at the top right.
// It has no name or logo, as Fire TV shows those itself.
const background = `<div style="width:1920px;height:1080px;${back};position:relative;overflow:hidden">
  <svg width="1920" height="1080" style="position:absolute;opacity:.3;
    -webkit-mask-image:radial-gradient(circle at 72% 36%,#000 10%,transparent 62%)">
    <defs><pattern id="stars" width="150" height="150" patternUnits="userSpaceOnUse">
      <g transform="scale(1.5)">${squares('#E8C77A', 1.6)}</g></pattern></defs>
    <rect width="1920" height="1080" fill="url(#stars)"/></svg>
  <div style="position:absolute;left:890px;top:-60px;width:1000px;height:1000px;border-radius:50%;
    background:radial-gradient(circle,rgba(232,199,122,.38),transparent 62%)"></div>
  ${openBook}</div>`;

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  const draw = async (out, name, width, height, html, omitBackground = false) => {
    await page.setViewportSize({ width, height });
    await page.setContent(`<body style="margin:0">${html}`);
    await page.screenshot({ path: path.join(out, `${name}.png`), omitBackground });
  };
  await draw(amazon, 'firetv-icon-1280x720', 1280, 720, banner(1280, 720));
  await draw(amazon, 'firetv-background-1920x1080', 1920, 1080, background);
  await draw(amazon, 'icon-512x512', 512, 512, square(512), true);
  await draw(amazon, 'icon-114x114', 114, 114, square(114), true);
  // Google rounds the icon's corners itself
  await draw(google, 'icon-512x512', 512, 512, square(512, 0));
  await draw(google, 'tv-banner-1280x720', 1280, 720, banner(1280, 720));
  await draw(google, 'feature-graphic-1024x500', 1024, 500, banner(1024, 500));
  await browser.close();
})();
