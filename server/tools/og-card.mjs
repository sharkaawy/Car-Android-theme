// Draws the link preview cards (1200x630) shown when the site is shared in WhatsApp, X, Facebook...
// Needs Playwright with Chromium. Run from the repo root:  node server/tools/og-card.mjs   then  python3 server/tools/embed-images.py
import { createRequire } from 'module';
import { readFileSync } from 'fs';
const { chromium } = createRequire(process.cwd() + '/x.js')('playwright');
const root = process.cwd();
const b64 = (p) => readFileSync(`${root}/${p}`).toString('base64');
const font = (w) => `url(data:font/ttf;base64,${b64(`app/src/main/res/font/cairo_${w}.ttf`)})`;
const shot = `data:image/png;base64,${b64('docs/promo-shots/v2-dashboard-en.png')}`;
const cards = {
  ar: { dir: 'rtl', h1: 'شاشة سيارتك', h2: 'أذكى بالكامل', p: 'لوحة قيادة، وقراءات السيارة المباشرة، وخرائط دون إنترنت، وتطبيق للهاتف.', tags: ['OBD', 'خرائط', 'تنبيهات', 'صيانة'] },
  en: { dir: 'ltr', h1: 'Make your car screen', h2: 'fully smart', p: 'A dashboard, live car readings, offline maps and a phone app.', tags: ['OBD', 'Maps', 'Alerts', 'Service'] },
};
const b = await chromium.launch();
for (const [lang, c] of Object.entries(cards)) {
  const p = await b.newPage({ viewport: { width: 1200, height: 630 }, deviceScaleFactor: 1 });
  await p.setContent(`<!doctype html><html dir="${c.dir}"><style>
@font-face{font-family:C;font-weight:400;src:${font('regular')}}@font-face{font-family:C;font-weight:800;src:${font('bold')}}
*{margin:0;box-sizing:border-box}html{width:1200px;height:630px;overflow:hidden;background:#2a2a6e}body{width:1200px;height:630px;overflow:hidden;font-family:C;color:#f3f5fb;background:linear-gradient(150deg,#4a2a63,#2a2a6e 45%,#1a2b52);position:relative}
.orb{position:absolute;border-radius:50%;filter:blur(70px);opacity:.55}.o1{width:420px;height:420px;background:#ff9330;${c.dir === 'rtl' ? 'left' : 'right'}:120px;top:120px;opacity:.35}.o2{width:360px;height:360px;background:#5b6cff;${c.dir === 'rtl' ? 'left' : 'right'}:0;top:-80px}
.t{position:absolute;top:70px;${c.dir === 'rtl' ? 'right' : 'left'}:70px;width:520px}
.logo{display:flex;align-items:center;gap:14px;direction:ltr;font-weight:800;font-size:34px;${c.dir === 'rtl' ? 'justify-content:flex-end' : ''}}.logo b{color:#ff9330}.logo img{width:64px;height:64px;border-radius:16px}
h1{font-weight:800;font-size:${lang === 'ar' ? 64 : 54}px;line-height:1.15;margin-top:44px}h1 em{display:block;font-style:normal;color:#ff9330}
p{font-size:25px;line-height:1.55;color:#c9d0e6;margin-top:20px}
.tags{display:flex;gap:10px;margin-top:26px;flex-wrap:wrap}.tags span{border:1px solid rgba(255,255,255,.25);border-radius:999px;padding:4px 18px;font-size:21px;background:rgba(255,255,255,.07)}
.url{position:absolute;bottom:44px;${c.dir === 'rtl' ? 'right' : 'left'}:70px;font-size:26px;font-weight:800;direction:ltr;color:#fff;background:rgba(255,255,255,.1);border-radius:999px;padding:6px 24px}
.dev{position:absolute;${c.dir === 'rtl' ? 'left' : 'right'}:56px;top:118px;width:560px;border-radius:30px;padding:14px;background:#121433;box-shadow:0 30px 70px rgba(0,0,0,.55),0 0 0 2px rgba(255,255,255,.12);transform:perspective(1400px) rotateY(${c.dir === 'rtl' ? 10 : -10}deg)}
.dev img{display:block;width:100%;border-radius:18px}
</style><body><div class="orb o1"></div><div class="orb o2"></div>
<div class="t"><div class="logo"><img src="data:image/png;base64,${b64('docs/promo-shots/../../app/src/main/res/drawable-nodpi/ic_launcher_foreground.png')}" style="background:url(data:image/png;base64,${b64('app/src/main/res/drawable-nodpi/ic_launcher_bg.png')}) center/cover;object-fit:cover;transform:scale(1)"><span>Car <b>Launcher</b></span></div>
<h1>${c.h1}<em>${c.h2}</em></h1><p>${c.p}</p><div class="tags">${c.tags.map((x) => `<span>${x}</span>`).join('')}</div></div>
<div class="url">carlaunch.app</div><div class="dev"><img src="${shot}"></div></body></html>`);
  await p.waitForTimeout(400);
  await p.screenshot({ path: `${root}/docs/promo-shots/og-${lang}.png` });
  await p.close();
}
await b.close();
