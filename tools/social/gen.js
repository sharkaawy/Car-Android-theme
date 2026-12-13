const {chromium}=require('playwright');const fs=require('fs');const {logoSvg}=require('./logo.js');
const SHOTS='/home/user/Car-Android-theme/docs/promo-shots/', FONT='/home/user/Car-Android-theme/app/src/main/res/font/';
const OUT='out/';fs.mkdirSync(OUT,{recursive:true});
const URL_='api.carlink.workers.dev';
const ICONS={
 dash:'<path d="M4 17a8 8 0 1 1 16 0"/><path d="M12 17l4-5"/><circle cx="12" cy="17" r="1.3"/>',
 obd:'<path d="M9 3v4M15 3v4"/><path d="M7 7h10v5a5 5 0 0 1-10 0z"/><path d="M12 17v4"/>',
 map:'<path d="M9 4L3 6v14l6-2 6 2 6-2V4l-6 2z"/><path d="M9 4v14M15 6v14"/>',
 alert:'<path d="M6 16v-5a6 6 0 0 1 12 0v5l2 2H4z"/><path d="M10 21h4"/>',
 fuel:'<path d="M4 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16"/><path d="M3 21h13"/><path d="M7 8h5"/><path d="M14 9h2a2 2 0 0 1 2 2v5a1.5 1.5 0 0 0 3 0V8l-3-3"/>',
 tools:'<path d="M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z"/>'};
const ico=(k)=>`<svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${ICONS[k]}</svg>`;
const BG='linear-gradient(135deg,#6b2d63 0%,#2f2f78 45%,#245080 100%)';
const css=`
@font-face{font-family:C;src:url(file://${FONT}cairo_regular.ttf);font-weight:400}
@font-face{font-family:C;src:url(file://${FONT}cairo_bold.ttf);font-weight:700}
*{box-sizing:border-box;margin:0}
html,body{font-family:C;direction:rtl;color:#fff;overflow:hidden;position:relative}
.bg{position:absolute;inset:0;background:${BG}}
.orb{position:absolute;border-radius:50%;filter:blur(90px);opacity:.5}
.o1{background:#ff9330}.o2{background:#5b8cff}
.brand{display:flex;align-items:center;gap:.4em;direction:ltr;font-weight:700}
.brand svg{height:1.5em;width:1.5em}.brand b{color:#ff9330}
.screen{position:relative;border-radius:1.6em;padding:.55em;background:linear-gradient(145deg,#0d1226,#222a4d);border:2px solid rgba(255,255,255,.22);box-shadow:0 40px 90px rgba(0,0,0,.5),0 0 80px rgba(255,147,48,.18)}
.screen img{display:block;width:100%;height:auto;border-radius:1.1em}
.chips{display:flex;flex-wrap:wrap;gap:.45em}
.chip{background:rgba(255,255,255,.14);border:1px solid rgba(255,255,255,.28);border-radius:99em;padding:.12em .8em;font-weight:700}
.url{direction:ltr;font-weight:700;color:#1a1200;background:#ff9330;border-radius:99em;padding:.1em .9em;display:inline-block}
.o{color:#ff9330}
`;
const url=(f)=>`<span class="url" style="font-size:${f}px">${URL_}</span>`;
const page=(w,h,body)=>`<meta charset="utf-8"><style>${css}html,body{width:${w}px;height:${h}px}</style><body><div class="bg"></div>${body}</body>`;
const orbs=(a)=>a.map(([c,x,y,s])=>`<div class="orb ${c}" style="left:${x}px;top:${y}px;width:${s}px;height:${s}px"></div>`).join('');
const img=(n)=>`file://${SHOTS}${n}.png`;

// ---- wide banners: text on the right (Arabic), the screen on the left; everything inside a safe box
const wide=(f)=>{const {w,h,ix,iy,iw,ih}=f;const u=ih/100;
 const tall=f.layout==='stack';
 const body=`${orbs([['o1',ix-iw*.05,iy+ih*.1,ih*1.2],['o2',ix+iw*.35,iy-ih*.3,ih*1.3]])}
 <div style="position:absolute;left:${ix}px;top:${iy}px;width:${iw}px;height:${ih}px;display:flex;align-items:center;gap:${5*u}px">
  <div style="flex:1;display:flex;flex-direction:column;gap:${3.2*u}px;order:1">
   <div class="brand" style="font-size:${7.5*u}px">${logoSvg()}<span>Car <b>Launcher</b></span></div>
   <div style="font-size:${f.h1||11.5*u}px;font-weight:700;line-height:1.25">شاشة سيارتك عادية ومملة؟<br><span class="o">اجعلها ذكية بالكامل</span></div>
   ${f.sub===false?'':`<div style="font-size:${5.3*u}px;line-height:1.5;color:rgba(255,255,255,.85)">${f.subText||'عدّادات، OBD مباشر، خرائط بدون إنترنت، وتنبيهات ذكية — كلها بالعربي'}</div>`}
   ${f.url===false?'':`<div style="margin-top:${1.2*u}px">${url(5*u)}</div>`}
  </div>
  <div style="width:${Math.min(iw*(f.devw||.5),ih*1.0*1.78)}px;order:2"><div class="screen" style="font-size:${3.2*u}px"><img src="${img('dashboard-new-en')}"></div></div>
 </div>`;
 return page(w,h,body)};
const WIDE=[
 {id:'x-header-1500x500',w:1500,h:500,ix:330,iy:36,iw:1120,ih:428},
 {id:'facebook-cover-1640x924',w:1640,h:924,ix:170,iy:170,iw:1300,ih:584},
 {id:'youtube-banner-2560x1440',w:2560,h:1440,ix:520,iy:500,iw:1520,ih:440,devw:.47},
 {id:'linkedin-banner-1584x396',w:1584,h:396,ix:380,iy:20,iw:1180,ih:356,sub:false},
 {id:'link-preview-1200x630',w:1200,h:630,ix:60,iy:50,iw:1080,ih:530,h1:50,devw:.47},
];
// ---- square / portrait posts
const post=(n)=>{const w=1080,h=1350;
 const head=`<div style="position:absolute;top:60px;left:70px;right:70px;display:flex;justify-content:center"><div class="brand" style="font-size:50px">${logoSvg()}<span>Car <b>Launcher</b></span></div></div>`;
 const foot=(t)=>`<div style="position:absolute;bottom:60px;left:0;right:0;text-align:center">${t||url(48)}</div>`;
 if(n===1) return page(w,h,`${orbs([['o1',-120,420,520],['o2',700,700,560]])}${head}
  <div style="position:absolute;top:190px;left:70px;right:70px;text-align:center;font-size:84px;font-weight:700;line-height:1.3">شاشة سيارتك عادية ومملة؟<br><span class="o">اجعلها ذكية بالكامل</span></div>
  <div style="position:absolute;top:560px;left:70px;right:70px"><div class="screen" style="font-size:30px"><img src="${img('dashboard-new-en')}"></div></div>
  <div class="chips" style="position:absolute;top:1120px;left:70px;right:70px;justify-content:center;font-size:36px"><span class="chip">عدّادات</span><span class="chip">OBD مباشر</span><span class="chip">خرائط أوفلاين</span><span class="chip">تنبيهات ذكية</span></div>${foot()}`);
 if(n===2){const items=[['dash','لوحة قيادة متكاملة'],['obd','قراءة OBD مباشرة'],['map','خرائط بدون إنترنت'],['alert','تنبيهات ذكية'],['fuel','رحلات واستهلاك'],['tools','فحص وصيانة']];
  const cols=['#ff9330,#c04a8a','#5b8cff,#8a4dff','#17c3a0,#2a8fd8','#ff5f7e,#ff9330','#ff9330,#c04a8a','#5b8cff,#8a4dff'];
  return page(w,h,`${orbs([['o1',700,-100,520],['o2',-150,800,560]])}${head}
  <div style="position:absolute;top:190px;left:70px;right:70px;text-align:center;font-size:76px;font-weight:700;line-height:1.3">كل ما تحتاجه<br><span class="o">في شاشة واحدة</span></div>
  <div style="position:absolute;top:470px;left:70px;right:70px;display:grid;grid-template-columns:1fr 1fr;gap:28px">${items.map(([k,t],i)=>`<div style="background:rgba(255,255,255,.1);border:1px solid rgba(255,255,255,.22);border-radius:36px;padding:34px 30px;display:flex;align-items:center;gap:24px"><div style="width:96px;height:96px;flex:none;border-radius:28px;background:linear-gradient(135deg,${cols[i]});display:grid;place-items:center;box-shadow:0 12px 30px rgba(0,0,0,.35)"><div style="width:54px;height:54px">${ico(k)}</div></div><div style="font-size:38px;font-weight:700;line-height:1.3">${t}</div></div>`).join('')}</div>${foot()}`)}
 if(n===3) return page(w,h,`${orbs([['o1',-100,500,520],['o2',720,300,520]])}${head}
  <div style="position:absolute;top:190px;left:70px;right:70px;text-align:center;font-size:84px;font-weight:700;line-height:1.3">تنبيهات <span class="o">تحميك</span></div>
  <div style="position:absolute;top:340px;left:70px;right:70px;text-align:center;font-size:40px;color:rgba(255,255,255,.85)">لافتة بالسرعة المسموحة وتحذير فوري</div>
  <div style="position:absolute;top:420px;left:70px;right:310px"><div class="screen" style="font-size:22px"><img src="${img('alert-speed-red-en')}"></div></div>
  <div style="position:absolute;top:790px;left:310px;right:70px"><div class="screen" style="font-size:22px"><img src="${img('alert-speed-yellow-en')}"></div></div>${foot()}`);
 if(n===4) return page(w,h,`${orbs([['o1',700,-60,500],['o2',-150,700,560]])}${head}
  <div style="position:absolute;top:190px;left:70px;right:70px;text-align:center;font-size:88px;font-weight:700;line-height:1.3">اطلب <span class="o">ترخيصك</span> الآن</div>
  <div style="position:absolute;top:360px;left:70px;right:70px;text-align:center;font-size:42px;color:rgba(255,255,255,.88)">من موقعنا، أو من صفحة «تواصل» داخل التطبيق</div>
  <div style="position:absolute;top:500px;left:70px;right:70px"><div class="screen" style="font-size:30px"><img src="${img('site-home-ar')}"></div></div>
  <div class="chips" style="position:absolute;top:1090px;left:70px;right:70px;justify-content:center;font-size:38px"><span class="chip">سنوي أو مدى الحياة</span><span class="chip">مع القطعة أو بدونها</span></div>${foot()}`);
};
const story=(n)=>{const w=1080,h=1920;
 const brand=`<div style="position:absolute;top:150px;left:0;right:0;display:flex;justify-content:center"><div class="brand" style="font-size:64px">${logoSvg()}<span>Car <b>Launcher</b></span></div></div>`;
 const foot=`<div style="position:absolute;bottom:150px;left:0;right:0;text-align:center">${url(54)}</div>`;
 if(n===1) return page(w,h,`${orbs([['o1',-150,700,640],['o2',600,1100,640]])}${brand}
  <div style="position:absolute;top:330px;left:70px;right:70px;text-align:center;font-size:96px;font-weight:700;line-height:1.3">شاشة سيارتك<br>عادية ومملة؟<br><span class="o">اجعلها ذكية</span></div>
  <div style="position:absolute;top:920px;left:50px;right:50px"><div class="screen" style="font-size:30px"><img src="${img('dashboard-new-en')}"></div></div>
  <div class="chips" style="position:absolute;top:1490px;left:70px;right:70px;justify-content:center;font-size:42px"><span class="chip">OBD مباشر</span><span class="chip">خرائط أوفلاين</span><span class="chip">تنبيهات</span></div>${foot}`);
 return page(w,h,`${orbs([['o1',700,200,600],['o2',-150,1200,640]])}${brand}
  <div style="position:absolute;top:330px;left:70px;right:70px;text-align:center;font-size:96px;font-weight:700;line-height:1.3">سيارتك<br><span class="o">في جيبك</span></div>
  <div style="position:absolute;top:720px;left:0;right:0" class="phones"><div style="display:flex;justify-content:center;gap:40px">${['phone-home','phone-trips'].map((p,i)=>`<img src="${img(p)}" style="width:380px;border-radius:40px;border:4px solid rgba(255,255,255,.3);box-shadow:0 30px 80px rgba(0,0,0,.5);margin-top:${i?70:0}px">`).join('')}</div></div>
  ${foot}`)};
// ---- icons
const iconPage=(kind)=>{const S=1024;
 if(kind==='rounded') return `<meta charset="utf-8"><style>html,body{margin:0;width:${S}px;height:${S}px;background:transparent}</style><div style="width:${S}px;height:${S}px">${logoSvg({attrs:'width="1024" height="1024"'})}</div>`;
 if(kind==='mark') return `<meta charset="utf-8"><style>html,body{margin:0;width:${S}px;height:${S}px;background:transparent}</style><div style="width:${S}px;height:${S}px">${logoSvg({tile:false,attrs:'width="1024" height="1024" viewBox="110 110 220 190"'})}</div>`;
 // profile picture: full bleed, the tile inside the circle that Facebook / Instagram / X cut out
 return `<meta charset="utf-8"><style>html,body{margin:0;width:${S}px;height:${S}px;background:${BG}}</style><div style="position:absolute;left:182px;top:182px;width:660px;height:660px">${logoSvg({attrs:'width="660" height="660"'})}</div>`;};

(async()=>{const b=await chromium.launch();
 const shot=async(name,html,w,h,transparent)=>{const p=await b.newPage({viewport:{width:w,height:h}});const hf=process.cwd()+'/'+OUT+name+'.html';fs.writeFileSync(hf,html);await p.goto('file://'+hf);await p.evaluate(()=>document.fonts.ready);await p.waitForTimeout(500);await p.screenshot({path:OUT+name+'.png',omitBackground:!!transparent});await p.close();console.log(name)};
 await shot('icon-profile-1024',iconPage('profile'),1024,1024);
 await shot('icon-rounded-1024',iconPage('rounded'),1024,1024,true);
 await shot('icon-mark-1024',iconPage('mark'),1024,1024,true);
 for(const f of WIDE) await shot('banner-'+f.id,wide(f),f.w,f.h);
 for(const n of [1,2,3,4]) await shot(`post-${n}-1080x1350`,post(n),1080,1350);
 for(const n of [1,2]) await shot(`story-${n}-1080x1920`,story(n),1080,1920);
 await b.close();})();
