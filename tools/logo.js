// Uygulama simgesinin katmanlarını çizer: node tools/logo.js
const { chromium } = require('playwright');
const path = require('path');
const res = path.join(__dirname, '../app/src/main/res/drawable-nodpi/');
const [ground, panel, soft, lime, moss, deep, mist] =
  ['#0E1511', '#19231C', '#CBD5CB', '#B7D26A', '#4F9A62', '#1F6A55', '#79B7A4'];

const defs = `<defs>
  <linearGradient id="z" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${panel}"/><stop offset="1" stop-color="${ground}"/></linearGradient>
  <filter id="f" x="-60%" y="-60%" width="220%" height="220%"><feGaussianBlur stdDeviation="110"/></filter>
  <filter id="s" x="-20%" y="-20%" width="140%" height="150%"><feDropShadow dx="0" dy="22" stdDeviation="26" flood-color="#000" flood-opacity=".4"/></filter>
  <linearGradient id="a" gradientUnits="userSpaceOnUse" x1="200" y1="190" x2="560" y2="560"><stop offset="0" stop-color="#fff"/><stop offset="1" stop-color="${soft}"/></linearGradient>
  <linearGradient id="b" gradientUnits="userSpaceOnUse" x1="520" y1="500" x2="800" y2="830"><stop offset="0" stop-color="#E4F0B4"/><stop offset="1" stop-color="${moss}"/></linearGradient></defs>`;
const back = `<rect x="-256" y="-256" width="1536" height="1536" fill="url(#z)"/><g filter="url(#f)">
  <ellipse cx="110" cy="1090" rx="430" ry="290" fill="${moss}"/><ellipse cx="620" cy="1130" rx="420" ry="240" fill="${lime}"/>
  <ellipse cx="1110" cy="850" rx="240" ry="400" fill="${mist}"/><ellipse cx="1080" cy="120" rx="170" ry="240" fill="${deep}"/></g>`;
const arc = (d, c) => `<path d="${d}" fill="none" stroke="url(#${c})" stroke-width="92" stroke-linecap="round"/>`;
const front = `<g filter="url(#s)">${arc('M512 226a286 286 0 0 0-286 286', 'a')}${arc('M512 384a128 128 0 0 0-128 128', 'a')}
  ${arc('M512 798a286 286 0 0 0 286-286', 'b')}${arc('M512 640a128 128 0 0 0 128-128', 'b')}</g>`;
const squircle = 'M512 0C870 0 1024 154 1024 512S870 1024 512 1024 0 870 0 512 154 0 512 0Z';

(async () => {
  const browser = await chromium.launch();
  const shoot = async (file, size, box, body) => {
    const page = await browser.newPage({ viewport: { width: size, height: size } });
    await page.setContent(`<style>*{margin:0}svg{display:block}</style><svg width="${size}" height="${size}" viewBox="${box}">${defs}${body}</svg>`);
    await page.screenshot({ path: file, omitBackground: true });
    await page.close();
  };
  await shoot(res + 'simge_arka.png', 432, '-256 -256 1536 1536', back);
  await shoot(res + 'simge_on.png', 432, '-256 -256 1536 1536', front);
  await shoot(path.join(__dirname, '../docs/simge.png'), 512, '0 0 1024 1024',
    `<clipPath id="c"><path d="${squircle}"/></clipPath><g clip-path="url(#c)">${back}${front}</g>`);
  await shoot(path.join(__dirname, '../docs/play-simge-512.png'), 512, '0 0 1024 1024', back + front);
  await browser.close();
})();
