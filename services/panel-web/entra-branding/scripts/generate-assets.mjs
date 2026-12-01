import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(
  path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../package.json'),
);
const sharp = require('sharp');

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const SRC = path.join(ROOT, 'source');
const BUILD = path.join(ROOT, 'build');

const svg = path.join(SRC, 'mr-favicon-400x400.svg');
const photo = path.join(SRC, 'mr-kongres-2025-photo.jpeg');

const CAPS = {
  background: 300 * 1024,
  banner: 50 * 1024,
  square: 50 * 1024,
  header: 10 * 1024,
  favicon: 5 * 1024,
};

async function fileSize(p) {
  const { stat } = await import('node:fs/promises');
  return (await stat(p)).size;
}

const smallPng = { compressionLevel: 9, palette: true, quality: 100 };

async function main() {
  const report = [];

  let bgQuality = 88;
  const bgTarget = path.join(BUILD, 'background-1920x1080.jpg');
  for (;;) {
    await sharp(photo)
      .resize(1920, 1080, { fit: 'cover', position: 'centre' })
      .jpeg({ quality: bgQuality, progressive: true, mozjpeg: true })
      .toFile(bgTarget);
    const size = await fileSize(bgTarget);
    if (size <= CAPS.background || bgQuality <= 70) break;
    bgQuality -= 4;
  }

  const squareBuffer = await sharp(svg).resize(240, 240, { fit: 'fill' }).png(smallPng).toBuffer();
  const squareLight = path.join(BUILD, 'square-logo-light-240x240.png');
  const squareDark = path.join(BUILD, 'square-logo-dark-240x240.png');
  await sharp(squareBuffer).toFile(squareLight);
  await sharp(squareBuffer).toFile(squareDark);

  const faviconPng = path.join(BUILD, 'favicon-32x32.png');
  await sharp(svg).resize(32, 32, { fit: 'fill' }).png(smallPng).toFile(faviconPng);

  const { readFile } = await import('node:fs/promises');
  const faviconSource = (await readFile(svg)).toString();
  const lettersSvg = faviconSource
    .split('\n')
    .filter((line) => !line.includes('fill="#6F1046"'))
    .map((line) => line.replace(/fill="#[0-9A-Fa-f]{6}"/g, 'fill="#720546"'))
    .join('\n');
  const letterSpacingPx = 0;
  const letters = await sharp(Buffer.from(lettersSvg))
    .resize(1000, 1000, { fit: 'contain', background: { r: 0, g: 0, b: 0, alpha: 0 } })
    .png()
    .toBuffer();
  const trimmed = await sharp(letters).trim({ threshold: 1 }).toBuffer({ resolveWithObject: true });
  const inkW = trimmed.info.width;
  const inkH = trimmed.info.height;
  const fitW = 245 - 2 * letterSpacingPx;
  const fitH = 36 - 2 * letterSpacingPx;
  const scale = Math.min(fitW / inkW, fitH / inkH);
  const scaled = await sharp(trimmed.data)
    .resize(Math.round(inkW * scale), Math.round(inkH * scale), { fit: 'fill' })
    .png()
    .toBuffer();
  const compositeLeft = Math.round((245 - Math.round(inkW * scale)) / 2);
  const compositeTop = Math.round((36 - Math.round(inkH * scale)) / 2);
  async function wideLogo(file, cap,_pngOpts) {
    let buffer = await sharp({
      create: { width: 245, height: 36, channels: 4, background: { r: 0, g: 0, b: 0, alpha: 0 } },
    })
      .composite([{ input: scaled, left: compositeLeft, top: compositeTop }])
      .png(smallPng)
      .toBuffer();
    if (buffer.length > cap) {
      buffer = await sharp({
        create: { width: 245, height: 36, channels: 4, background: { r: 0, g: 0, b: 0, alpha: 0 } },
      })
        .composite([{ input: scaled, left: compositeLeft, top: compositeTop }])
        .png({ compressionLevel: 9 })
        .toBuffer();
    }
    const { writeFile: wf } = await import('node:fs/promises');
    await wf(file, buffer);
  }
  await wideLogo(path.join(BUILD, 'banner-logo-245x36.png'), CAPS.banner);
  await wideLogo(path.join(BUILD, 'header-logo-245x36.png'), CAPS.header);

  const gradientSvg = `<?xml version="1.0" encoding="UTF-8"?>
<svg width="1920" height="1080" viewBox="0 0 1920 1080" xmlns="http://www.w3.org/2000/svg">
  <defs>
    <linearGradient id="lg" gradientUnits="userSpaceOnUse" x1="391" y1="-273" x2="1529" y2="1353">
      <stop offset="0" stop-color="#720546"/>
      <stop offset="0.7" stop-color="#3d0a27"/>
      <stop offset="1" stop-color="#2a0619"/>
    </linearGradient>
    <radialGradient id="rg" gradientUnits="userSpaceOnUse" cx="384" cy="162" r="984">
      <stop offset="0" stop-color="#a8216f"/>
      <stop offset="1" stop-color="#a8216f" stop-opacity="0"/>
    </radialGradient>
  </defs>
  <rect width="1920" height="1080" fill="url(#lg)"/>
  <rect width="1920" height="1080" fill="url(#rg)"/>
</svg>`;
  let gradientName = 'background-plum-gradient-1920x1080.png';
  let gradientQ = null;
  let gradientPath = path.join(BUILD, gradientName);
  let gradientBytes = await sharp(Buffer.from(gradientSvg)).png({ compressionLevel: 9 }).toBuffer();
  if (gradientBytes.length > CAPS.background) {
    gradientName = 'background-plum-gradient-1920x1080.jpg';
    gradientPath = path.join(BUILD, gradientName);
    gradientQ = 95;
    for (;;) {
      gradientBytes = await sharp(Buffer.from(gradientSvg)).jpeg({ quality: gradientQ, progressive: true }).toBuffer();
      if (gradientBytes.length <= CAPS.background || gradientQ <= 80) break;
      gradientQ -= 5;
    }
    const { writeFile } = await import('node:fs/promises');
    await writeFile(gradientPath, gradientBytes);
    await (await import('node:fs/promises')).unlink(path.join(BUILD, 'background-plum-gradient-1920x1080.png')).catch(() => {});
  } else {
    const { writeFile } = await import('node:fs/promises');
    await writeFile(gradientPath, gradientBytes);
  }

  const outputs = [
    ['background-1920x1080.jpg', bgQuality, CAPS.background, 'Background image option A — Kongres 2025 photo'],
    [gradientName, gradientQ, CAPS.background, 'Background image option B — Panel brand gradient (default)'],
    ['square-logo-light-240x240.png', null, CAPS.square, 'Square logo · light theme'],
    ['square-logo-dark-240x240.png', null, CAPS.square, 'Square logo · dark theme'],
    ['banner-logo-245x36.png', null, CAPS.banner, 'Banner logo (Sign-in form)'],
    ['header-logo-245x36.png', null, CAPS.header, 'Header logo (optional Header strip)'],
    ['favicon-32x32.png', null, CAPS.favicon, 'Favicon (Basics)'],
  ];
  for (const [name, q, cap, label] of outputs) {
    const p = path.join(BUILD, name);
    const size = await fileSize(p);
    const meta = await sharp(p).metadata();
    const kb = (size / 1024).toFixed(1);
    const ok = size <= cap && meta.width && meta.height;
    if (!ok) throw new Error(`CAP/DIM FAIL: ${name} (${meta.width}x${meta.height}, ${kb} KB)`);
    report.push(
      `${name}  ${meta.width}x${meta.height}  ${kb} KB (cap ${(cap / 1024)} KB)${q ? ` q=${q}` : ''}  — ${label}`,
    );
  }
  console.log(report.join('\n'));
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
