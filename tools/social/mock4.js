// Drawn phone screens (1080x2316) of the new phone-app pages, in the app's colours and font, for the v4 posts and reels:
// the chat (customer), pictures and files in the chat, the notices page.
// Not screenshots: names and messages are made up. Run from the repo root:  NODE_PATH=$(npm root -g) node tools/social/mock4.js
const {chromium}=require('playwright');const path=require('path');
const ROOT=path.resolve(__dirname,'../..');
const FONT=ROOT+'/app/src/main/res/font/', OUT=ROOT+'/docs/promo-shots/';
const BANDS=['#6c2b63','#5c2b66','#4b2b68','#3b2a6a','#2a2a6c','#273471','#233d78','#20477e','#1c5184'];
const css=`
@font-face{font-family:C;src:url(file://${FONT}cairo_regular.ttf);font-weight:400}
@font-face{font-family:C;src:url(file://${FONT}cairo_semibold.ttf);font-weight:600}
@font-face{font-family:C;src:url(file://${FONT}cairo_bold.ttf);font-weight:700}
*{box-sizing:border-box;margin:0}
body{width:360px;height:772px;font-family:C;direction:rtl;color:#fff;background:linear-gradient(180deg,${BANDS.join(',')});position:relative;overflow:hidden}
.sb{height:28px;display:flex;justify-content:space-between;align-items:center;padding:0 18px;font-size:12px;font-weight:600;direction:ltr;opacity:.9}
.bar{display:flex;align-items:center;gap:10px;padding:6px 14px 8px;font-size:24px;font-weight:700}
.bar svg{width:30px;height:30px}
.wrap{padding:0 16px}
.row{display:flex;margin:3px 0}.me{justify-content:flex-end}.ot{justify-content:flex-start}
.b{border-radius:18px;padding:7px 12px 5px;max-width:270px;font-size:15px;line-height:1.45}
.bm{background:rgba(227,165,92,.25);border:1px solid rgba(227,165,92,.5)}.bo{background:rgba(255,255,255,.14);border:1px solid rgba(255,255,255,.12)}
.f{padding:5px}
.t{font-size:10px;opacity:.55;text-align:left;margin-top:2px}
.day{text-align:center;margin:10px 0}.day span{background:rgba(255,255,255,.15);border-radius:20px;padding:2px 12px;font-size:12px;color:#c9c6e0}
.pic{width:220px;height:150px;border-radius:14px;overflow:hidden;position:relative}
.fc{display:flex;gap:10px;align-items:center;background:rgba(0,0,0,.18);border-radius:14px;padding:10px;width:230px}
.ic{width:40px;height:40px;border-radius:12px;background:rgba(227,165,92,.25);display:grid;place-items:center}
.ic svg{width:22px;height:22px}
.comp{position:absolute;left:16px;right:16px;bottom:76px;display:flex;gap:8px;align-items:center}
.c{width:46px;height:46px;border-radius:50%;display:grid;place-items:center;flex:none}
.c svg{width:22px;height:22px}
.in{flex:1;height:46px;border-radius:23px;background:rgba(255,255,255,.15);border:1px solid rgba(255,255,255,.2);color:#b8b6d4;display:flex;align-items:center;padding:0 16px;font-size:15px}
.nav{position:absolute;bottom:14px;left:14px;right:14px;display:flex;padding:4px;border-radius:24px;background:rgba(255,255,255,.18);border:1px solid rgba(255,255,255,.2)}
.nav div{flex:1;height:44px;display:grid;place-items:center;border-radius:20px}.nav svg{width:24px;height:24px}
.nav .on{background:linear-gradient(#f0b46c,#d48c3c)}
.card{border-radius:20px;padding:14px;background:rgba(255,255,255,.09);border:1px solid rgba(255,255,255,.1);margin-bottom:10px}
.new{border:1.5px solid rgba(227,165,92,.75)}.or{background:linear-gradient(rgba(251,140,0,.3),rgba(251,140,0,.14))}
.s{font-size:13px;color:#c2c0dc}.dot{width:8px;height:8px;border-radius:50%;background:#E3A55C;display:inline-block;margin-left:6px}
.badge{background:#e53935;border-radius:10px;font-size:11px;padding:0 7px;font-weight:700}
.tag{font-size:11px;border-radius:10px;padding:1px 8px;background:rgba(255,255,255,.14)}
.sw{width:44px;height:26px;border-radius:13px;position:relative;flex:none}.sw:after{content:"";position:absolute;width:20px;height:20px;border-radius:50%;top:3px}
.swon{background:#E3A55C}.swon:after{background:#2a1a00;left:3px}.swoff{background:#5a5770}.swoff:after{background:#ccc;right:3px}
.prog{height:4px;border-radius:4px;background:rgba(255,255,255,.15);margin-top:4px}.prog i{display:block;height:4px;border-radius:4px;background:#E3A55C}
`;
const I={
 menu:'<path d="M4 7h16M4 12h16M4 17h16"/>', home:'<path d="M4 11l8-7 8 7v9h-5v-6h-6v6H4z"/>', cloud:'<path d="M7 18h10a4 4 0 0 0 0-8 6 6 0 0 0-11.5 1.5A3.5 3.5 0 0 0 7 18z"/><path d="M12 15V9M9.5 11.5L12 9l2.5 2.5"/>',
 music:'<path d="M9 18V5l11-2v13"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="17.5" cy="16" r="2.5"/>', route:'<circle cx="6" cy="19" r="2"/><circle cx="18" cy="5" r="2"/><path d="M8 19h8a3.5 3.5 0 0 0 0-7H8a3.5 3.5 0 0 1 0-7h8"/>',
 shield:'<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><path d="M8.5 12l2.5 2.5 4.5-5"/>', clip:'<path d="M20 11.5l-8.2 8.2a5 5 0 0 1-7-7l8.5-8.5a3.3 3.3 0 0 1 4.7 4.7l-8.5 8.5a1.7 1.7 0 0 1-2.4-2.4L15 7"/>',
 send:'<path d="M20 4L4 11l7 2 2 7z" transform="scale(-1,1) translate(-24,0)"/>', doc:'<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"/><path d="M14 3v5h5M9 13h6M9 17h6"/>',
 img:'<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="9" cy="10" r="2"/><path d="M21 16l-5-5-9 9"/>', bell:'<path d="M6 16v-5a6 6 0 0 1 12 0v5l2 2H4z"/><path d="M10 21h4"/>',
 back:'<path d="M5 12h14M13 6l6 6-6 6"/>', more:'<circle cx="12" cy="5" r="1.4"/><circle cx="12" cy="12" r="1.4"/><circle cx="12" cy="19" r="1.4"/>', dl:'<path d="M12 4v11M7 11l5 5 5-5M5 20h14"/>'};
const ic=(k,c='#fff',w=2)=>`<svg viewBox="0 0 24 24" fill="none" stroke="${c}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round">${I[k]}</svg>`;
const sb=`<div class="sb"><span>9:41</span><span>▾ ▴ ▮</span></div>`;
const bar=(t,extra='')=>`<div class="bar">${ic('menu')}<span style="flex:1">${t}</span>${extra}</div>`;
const nav=(on)=>`<div class="nav">${['home','cloud','music','route','shield'].map((k,i)=>`<div class="${i===on?'on':''}">${ic(k,i===on?'#2a1a00':'#9a9ebe')}</div>`).join('')}</div>`;
const composer=`<div class="comp"><div class="c" style="background:rgba(255,255,255,.15);border:1px solid rgba(255,255,255,.2)">${ic('clip','#E3A55C')}</div><div class="in">اكتب رسالة…</div><div class="c" style="background:rgba(255,255,255,.15)">${ic('send','#888')}</div></div>`;
const me=(h,t,f)=>`<div class="row me"><div class="b bm ${f?'f':''}">${h}<div class="t">${t}</div></div></div>`;
const ot=(h,t,f)=>`<div class="row ot"><div class="b bo ${f?'f':''}">${h}<div class="t">${t}</div></div></div>`;
// a drawn picture: the dashboard on a car screen, so no real photo is needed
const pic=`<div class="pic" style="background:linear-gradient(160deg,#28304f,#121628)"><div style="position:absolute;inset:14px 12px;border-radius:10px;background:linear-gradient(135deg,#2f2f78,#1f5a92);border:2px solid #0b0d1a;display:flex;align-items:center;justify-content:space-around;direction:ltr">
 <div style="width:62px;height:62px;border-radius:50%;border:5px solid #E3A55C;display:grid;place-items:center;font-weight:700;font-size:18px">87</div><div style="font-size:11px;line-height:1.7;opacity:.9">90°C<br>8.4 L<br>2,150 rpm</div></div></div>`;
const file=(n,s)=>`<div class="fc"><div class="ic">${ic('doc','#E3A55C')}</div><div><div style="font-weight:600;font-size:14px">${n}</div><div class="s" style="font-size:12px">${s}</div></div></div>`;

const PAGES={
 'phone-chat':`${sb}${bar('المحادثة')}<div class="wrap"><div class="day"><span>اليوم</span></div>
  ${me('السلام عليكم، طلبت ترخيص سنوي. متى يتم التفعيل؟','9:30 م')}
  ${ot('وعليكم السلام، تم تفعيل ترخيصك الآن ✅','9:31 م')}${ot('أعد تشغيل الشاشة وسيظهر لك التفعيل.','9:31 م')}
  ${me('اشتغل، شكرًا جزيلًا 🙏','9:33 م')}${ot('بالخدمة دائمًا، قيادة آمنة 🚗','9:34 م')}</div>${composer}${nav(-1)}`,
 'phone-chat-files':`${sb}${bar('المحادثة')}<div class="wrap"><div class="day"><span>اليوم</span></div>
  ${ot('ممكن صورة للشاشة بعد التركيب؟','9:41 م')}${me(pic,'9:42 م',1)}
  ${ot(file('فاتورة-التركيب.pdf','320 KB'),'9:43 م',1)}${me('وصلت، شكرًا','9:44 م')}</div>
  ${composer}<div style="position:absolute;bottom:130px;right:16px;background:#2c2550;border-radius:10px;padding:6px 0;width:150px;box-shadow:0 4px 18px #0008;font-size:15px">
  <div style="display:flex;gap:10px;align-items:center;padding:9px 14px">${ic('img','#E3A55C').replace('<svg','<svg width="20" height="20"')}صورة</div><div style="display:flex;gap:10px;align-items:center;padding:9px 14px">${ic('doc','#E3A55C').replace('<svg','<svg width="20" height="20"')}ملف</div></div>${nav(-1)}`,
 'phone-notices':`${sb}${bar('التنبيهات')}<div class="wrap">
  <div class="card new"><b style="font-size:16px"><span class="dot"></span>إصدار جديد متاح</b><div style="font-size:14px;margin:4px 0">صدر تحديث جديد للشاشة بمزايا إضافية، ثبّته من صفحة التحديث.</div><div class="s" style="font-size:11px">18/12/2026، 9:40 م</div></div>
  <div class="card new"><b style="font-size:16px"><span class="dot"></span>تذكير بالترخيص</b><div style="font-size:14px;margin:4px 0">ينتهي ترخيصك بعد 7 أيام، جدّده من صفحة التفعيل.</div><div class="s" style="font-size:11px">16/12/2026، 11:05 ص</div></div>
  <div class="card"><b style="font-size:16px">أهلًا بك</b><div style="font-size:14px;margin:4px 0">شكرًا لتثبيت التطبيق، راسلنا من صفحة المحادثة لأي استفسار.</div><div class="s" style="font-size:11px">02/12/2026، 6:12 م</div></div></div>${nav(-1)}`,
};
(async()=>{
 const b=await chromium.launch();const p=await b.newPage({viewport:{width:360,height:772},deviceScaleFactor:3});
 for(const [k,body] of Object.entries(PAGES)){
  // from a file (not setContent), so the page may load the app's font from disk
  const tmp=OUT+'.mock.html';require('fs').writeFileSync(tmp,`<meta charset="utf-8"><style>${css}</style><body>${body}</body>`);
  await p.goto('file://'+tmp);await p.waitForTimeout(400);require('fs').unlinkSync(tmp);
  await p.screenshot({path:OUT+k+'.png'});console.log(k);
 }
 await b.close();
})();
