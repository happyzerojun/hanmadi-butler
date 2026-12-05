// narrated-demo-video 스킬의 capture.js가 부르는 장면 드라이버. 앱을 replay 모드로 띄운 뒤 쓴다.
// 화면 진행을 SLOW배 느리게 하고(내레이션 시간 확보), 자막(caption)이 뜰 때마다 시각을 남긴다.
const SLOW = parseFloat(process.env.SLOW || '1.4');
const SCENES = (process.env.SCENES || 'A,B,C,AS,G').split(',');
module.exports = async (page, mark) => {
  await page.exposeFunction('__mark', l => mark(l));
  await page.evaluate(() => fetch('/api/demo/reset', { method: 'POST' }));
  await page.evaluate(SLOW => {
    const st = window.setTimeout.bind(window);
    window.__st = st;
    window.setTimeout = (fn, ms, ...a) => st(fn, (ms || 0) * SLOW, ...a);
    const oc = caption;
    caption = t => { window.__mark('caption: ' + t); return oc(t); };
  }, SLOW);
  mark('intro');
  await new Promise(r => setTimeout(r, 9000));       // 첫 화면(인사)에서 소개 내레이션
  for (const k of SCENES) {
    mark('scene: ' + k);
    await page.evaluate(k => runScene(k), k);
    await new Promise(r => setTimeout(r, 2500));
  }
  mark('outro');
  await new Promise(r => setTimeout(r, 5000));
};
