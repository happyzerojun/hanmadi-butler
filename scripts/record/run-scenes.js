// 영상 자동 실행(0키: A → B → C → AS)을 브라우저로 한 번 돌린다. 앱이 record 모드면 장면 질문의 모델 답이 녹화된다.
// 브라우저는 설치된 Chrome을 쓴다(CHROME 환경변수로 경로 변경). 사용: node run-scenes.js [http://localhost:8090]
const puppeteer = require('puppeteer-core');
const base = process.argv[2] || 'http://localhost:8090';
const chrome = process.env.CHROME || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
(async () => {
  const b = await puppeteer.launch({ executablePath: chrome, headless: true, protocolTimeout: 0, args: ['--no-first-run'] });
  const p = await b.newPage();
  await p.setViewport({ width: 1280, height: 720 });
  await p.goto(`${base}/?video=1`, { waitUntil: 'networkidle0' });
  await p.keyboard.press('0');
  await new Promise(r => setTimeout(r, 1500));
  await p.waitForFunction(() => !document.getElementById('runScene').disabled, { timeout: 300000, polling: 1000 });
  const text = await p.evaluate(() => document.body.innerText);
  await b.close();
  const llm = (text.match(/AI가 근거로 쓴 문장/g) || []).length;
  console.log(`장면 자동 실행 끝. 화면의 LLM 답 표시 ${llm}건`);
})().catch(e => { console.error(e); process.exit(1); });
