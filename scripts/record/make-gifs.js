// README용 시나리오 GIF를 만든다. 앱을 replay 모드로 띄운 뒤 실행한다(녹화된 모델 답만 쓰고 API를 부르지 않는다).
// 장면 A(공지·규칙 질의), B(에너지 조회), C(독서실 예약)를 각각 자동 실행하며 화면을 찍어 docs/images/demo/scene-*.gif로 쓴다.
// 사용: (cd scripts/record && npm install) && node scripts/record/make-gifs.js [http://localhost:8090] [A,B,C]
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');
const { PNG } = require('pngjs');
const { GIFEncoder, quantize, applyPalette } = require('gifenc');

const base = process.argv[2] || 'http://localhost:8090';
const keys = (process.argv[3] || 'A,B,C').split(',');
const chrome = process.env.CHROME || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const outDir = path.join(__dirname, '..', '..', 'docs', 'images', 'demo');
const FPS = 12;            // 최대 초당 프레임(화면이 바뀔 때만 프레임이 생긴다)
const SCALE = 0.75;       // 1280x720 → 960x540
const NAMES = { A: 'scene-a-notice', B: 'scene-b-energy', C: 'scene-c-reservation' };

function downscale(png, s) {
  const w = Math.round(png.width * s), h = Math.round(png.height * s);
  const out = new Uint8Array(w * h * 4);
  const src = png.data, sw = png.width;
  for (let y = 0; y < h; y++) {
    const y0 = Math.floor(y / s), y1 = Math.min(png.height - 1, Math.floor((y + 1) / s - 1e-6));
    for (let x = 0; x < w; x++) {
      const x0 = Math.floor(x / s), x1 = Math.min(sw - 1, Math.floor((x + 1) / s - 1e-6));
      let r = 0, g = 0, b = 0, n = 0;
      for (let yy = y0; yy <= y1; yy++) for (let xx = x0; xx <= x1; xx++) {
        const i = (yy * sw + xx) * 4; r += src[i]; g += src[i + 1]; b += src[i + 2]; n++;
      }
      const o = (y * w + x) * 4; out[o] = r / n; out[o + 1] = g / n; out[o + 2] = b / n; out[o + 3] = 255;
    }
  }
  return { w, h, data: out };
}

async function capture(page, key) {
  // 브라우저 화면 송출(CDP screencast)을 받아 실제 시각대로 프레임 간격을 정한다. 1/FPS초보다 촘촘한 프레임은 버린다.
  const cdp = await page.createCDPSession();
  const raw = [];
  cdp.on('Page.screencastFrame', f => {
    raw.push({ buf: Buffer.from(f.data, 'base64'), t: f.metadata.timestamp * 1000 });
    cdp.send('Page.screencastFrameAck', { sessionId: f.sessionId }).catch(() => {});
  });
  await cdp.send('Page.startScreencast', { format: 'png', everyNthFrame: 1 });
  await page.evaluate(k => runScene(k), key);
  await new Promise(r => setTimeout(r, 2500)); // 장면이 끝난 뒤 마지막 화면을 2.5초 더 보여 준다
  const end = Date.now();
  await cdp.send('Page.stopScreencast');
  await cdp.detach();
  if (process.env.DEBUG) console.log(`raw ${raw.length}`);
  const frames = [];
  for (const f of raw) {
    const prev = frames[frames.length - 1];
    if (prev && f.t - prev.t < 1000 / FPS) { prev.buf = f.buf; continue; } // 촘촘하면 최신 화면으로 덮어쓴다
    frames.push({ buf: f.buf, t: f.t });
  }
  frames.forEach((f, i) => { f.ms = (i + 1 < frames.length ? frames[i + 1].t : end) - f.t; });
  return frames;
}

function encode(frames, file) {
  const gif = GIFEncoder();
  for (const f of frames) {
    const { w, h, data } = downscale(PNG.sync.read(f.buf), SCALE);
    const palette = quantize(data, 128);
    gif.writeFrame(applyPalette(data, palette), w, h, { palette, delay: Math.round(f.ms) });
  }
  gif.finish();
  fs.writeFileSync(file, gif.bytes());
}

(async () => {
  fs.mkdirSync(outDir, { recursive: true });
  const b = await puppeteer.launch({ executablePath: chrome, headless: true, protocolTimeout: 0, args: ['--no-first-run'] });
  const p = await b.newPage();
  await p.setViewport({ width: 1280, height: 720 });
  for (const k of keys) {
    await p.goto(`${base}/?video=1`, { waitUntil: 'networkidle0' });
    const frames = await capture(p, k);
    const file = path.join(outDir, `${NAMES[k]}.gif`);
    encode(frames, file);
    if (process.env.DEBUG) fs.writeFileSync(file.replace(/\.gif$/, "-last.png"), frames[frames.length - 1].buf);
    const text = await p.evaluate(() => document.body.innerText);
    const llm = (text.match(/AI가 근거로 쓴 문장/g) || []).length;
    console.log(`${k}: 프레임 ${frames.length}개, ${(fs.statSync(file).size / 1024 / 1024).toFixed(1)}MB, 화면의 LLM 답 표시 ${llm}건 → ${path.relative(process.cwd(), file)}`);
  }
  await b.close();
})().catch(e => { console.error(e); process.exit(1); });
