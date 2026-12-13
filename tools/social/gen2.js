const {chromium}=require('playwright');const fs=require('fs');
const SHOTS='/home/user/Car-Android-theme/docs/promo-shots/', FONT='/home/user/Car-Android-theme/app/src/main/res/font/';
const OUT='out2/';fs.mkdirSync(OUT,{recursive:true});
const HANDLE='@carlauncher', URL_='api.carlink.workers.dev';
const BG='linear-gradient(150deg,#7a3070 0%,#2f2f78 48%,#1f5a92 100%)';
const ICONS={
 dash:'<path d="M4 17a8 8 0 1 1 16 0"/><path d="M12 17l4-5"/><circle cx="12" cy="17" r="1.3"/>',
 obd:'<path d="M9 3v4M15 3v4"/><path d="M7 7h10v5a5 5 0 0 1-10 0z"/><path d="M12 17v4"/>',
 map:'<path d="M9 4L3 6v14l6-2 6 2 6-2V4l-6 2z"/><path d="M9 4v14M15 6v14"/>',
 alert:'<path d="M6 16v-5a6 6 0 0 1 12 0v5l2 2H4z"/><path d="M10 21h4"/>',
 fuel:'<path d="M4 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16"/><path d="M3 21h13"/><path d="M7 8h5"/><path d="M14 9h2a2 2 0 0 1 2 2v5a1.5 1.5 0 0 0 3 0V8l-3-3"/>',
 tools:'<path d="M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z"/>',
 music:'<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
 phone:'<rect x="7" y="2" width="10" height="20" rx="2.5"/><path d="M11 18h2"/>',
 arrow:'<path d="M19 12H5M11 6l-6 6 6 6"/>'};
const ico=(k,c='#fff')=>`<svg viewBox="0 0 24 24" fill="none" stroke="${c}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${ICONS[k]}</svg>`;
// the mark alone (arc + orange dot), drawn for a coloured background
const mark=(o={})=>`<svg xmlns="http://www.w3.org/2000/svg" viewBox="105 112 216 190" ${o.attrs||''}><defs>
<linearGradient id="w" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset="1" stop-color="${o.low||'#cfe3ff'}"/></linearGradient>
<radialGradient id="d" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#ffb04d" stop-opacity=".85"/><stop offset="1" stop-color="#ff9330" stop-opacity="0"/></radialGradient></defs>
<path d="M165 152H228a66 66 0 0 1 0 132H146" fill="none" stroke="url(#w)" stroke-width="${o.sw||26}" stroke-linecap="round"/>
<circle cx="138" cy="284" r="36" fill="url(#d)"/><circle cx="138" cy="284" r="19" fill="#ff9330"/><circle cx="138" cy="284" r="6.5" fill="#fff"/></svg>`;
const css=`
@font-face{font-family:C;src:url(file://${FONT}cairo_regular.ttf);font-weight:400}
@font-face{font-family:C;src:url(file://${FONT}cairo_bold.ttf);font-weight:700}
*{box-sizing:border-box;margin:0}
html,body{font-family:C;direction:rtl;color:#fff;overflow:hidden;position:relative}
.bg{position:absolute;inset:0;background:${BG}}
.grid{position:absolute;inset:0;background-image:radial-gradient(rgba(255,255,255,.13) 2px,transparent 2.5px);background-size:46px 46px;mask-image:linear-gradient(180deg,#000,transparent 75%);-webkit-mask-image:linear-gradient(180deg,#000,transparent 75%)}
.orb{position:absolute;border-radius:50%;filter:blur(110px);opacity:.55}
.o1{background:#ff9330}.o2{background:#4f7cff}.o3{background:#c04a8a}
.o{color:#ff9330}
.top{position:absolute;top:56px;left:64px;right:64px;display:flex;justify-content:space-between;align-items:center}
.brand{display:flex;align-items:center;gap:14px;direction:ltr;font-weight:700;font-size:40px}
.brand .m{width:64px;height:64px;border-radius:20px;background:rgba(255,255,255,.14);border:1px solid rgba(255,255,255,.3);display:grid;place-items:center}
.brand .m svg{width:42px;height:auto}.brand b{color:#ff9330}
.count{font-weight:700;font-size:34px;direction:ltr;color:rgba(255,255,255,.75);letter-spacing:2px}
.kick{display:inline-block;background:#ff9330;color:#1a1200;font-weight:700;border-radius:99em;padding:.1em .9em}
.screen{position:relative;border-radius:34px;padding:14px;background:linear-gradient(145deg,#0d1226,#262f56);border:2px solid rgba(255,255,255,.22);box-shadow:0 50px 110px rgba(0,0,0,.55),0 0 90px rgba(255,147,48,.2)}
.screen img{display:block;width:100%;height:auto;border-radius:22px}
.tilt{transform:perspective(2200px) rotateY(-12deg) rotateX(7deg) rotate(-2deg)}
.phone{border-radius:56px;border:5px solid rgba(255,255,255,.35);box-shadow:0 40px 90px rgba(0,0,0,.55);display:block}
.foot{position:absolute;left:64px;right:64px;display:flex;justify-content:space-between;align-items:center;direction:ltr}
.handle{font-weight:700;font-size:38px;color:rgba(255,255,255,.85)}
.url{font-weight:700;font-size:36px;color:#1a1200;background:#ff9330;border-radius:99em;padding:.1em .95em}
.pill{background:rgba(255,255,255,.13);border:1px solid rgba(255,255,255,.3);border-radius:99em;padding:.1em .9em;font-weight:700}
.h1{font-weight:700;line-height:1.22;text-shadow:0 6px 30px rgba(0,0,0,.35)}
.sub{color:rgba(255,255,255,.86);line-height:1.5}
.swipe{display:flex;align-items:center;gap:14px;font-weight:700;color:rgba(255,255,255,.9)}
.swipe svg{width:48px;height:48px;background:#ff9330;border-radius:50%;padding:10px;stroke:#1a1200}
`;
const img=(n)=>`file://${SHOTS}${n}.png`;
const page=(w,h,body)=>`<meta charset="utf-8"><style>${css}html,body{width:${w}px;height:${h}px}</style><body><div class="bg"></div><div class="grid"></div>${body}</body>`;
const orbs=(a)=>a.map(([c,x,y,s])=>`<div class="orb ${c}" style="left:${x}px;top:${y}px;width:${s}px;height:${s}px"></div>`).join('');
const top=(n,t)=>`<div class="top"><div class="brand"><div class="m">${mark({attrs:'',sw:30})}</div><span>Car <b>Launcher</b></span></div>${n?`<div class="count">${String(n).padStart(2,'0')} / ${String(t).padStart(2,'0')}</div>`:''}</div>`;
const foot=(y,swipe)=>`<div style="position:absolute;left:0;right:0;bottom:0;height:${y+190}px;background:linear-gradient(180deg,transparent,rgba(14,16,48,.92) 70%)"></div><div class="foot" style="bottom:${y}px"><div class="handle">${HANDLE}</div>${swipe?`<div class="swipe" style="direction:rtl;font-size:34px"><span>اسحب</span>${ico('arrow','#1a1200')}</div>`:`<div class="url">${URL_}</div>`}</div>`;

// ---------- feed posts 1080x1350
const FEAT=[
 {k:'dash',kick:'لوحة قيادة',h:'كل شيء <span class="o">قدّام عينك</span>',sub:'السرعة، دوران المحرك، الحرارة، البترول والخريطة في شاشة واحدة',img:'dashboard-new-en'},
 {k:'obd',kick:'OBD مباشر',h:'اقرأ سيارتك <span class="o">لحظة بلحظة</span>',sub:'وصّل قطعة OBD بالبلوتوث وافحص الأعطال بضغطة',img:'faults-ar'},
 {k:'map',kick:'خرائط أوفلاين',h:'خريطة <span class="o">بدون إنترنت</span>',sub:'نزّل منطقتك كاملة والشوارع تظهر حتى لو انقطعت الشبكة',img:'offline-maps-ar'},
 {k:'alert',kick:'تنبيهات ذكية',h:'تنبيه قبل <span class="o">ما تتجاوز</span>',sub:'لافتة بالسرعة المسموحة وتحذير فوري بصوت واضح',img:'alert-speed-red-en'},
 {k:'fuel',kick:'رحلات واستهلاك',h:'احسب <span class="o">كل رحلة</span>',sub:'تسجيل تلقائي لمشاويرك واستهلاك البترول وتكلفته وتقرير شهري',img:'trips-ar'},
];
const tilt=(src,top_,w,rot)=>`<div style="position:absolute;top:${top_}px;left:50%;width:${w}px;margin-left:${-w/2}px"><div class="screen ${rot===false?'':'tilt'}" style="${rot===false?'':'transform-origin:50% 0'}"><img src="${img(src)}"></div></div>`;
const post=(id)=>{const W=1080,H=1350,T=7;
 if(id==='01') return page(W,H,`${orbs([['o1',-160,820,560],['o2',700,200,520]])}${top()}
  <div style="position:absolute;top:210px;left:64px;right:64px;text-align:center"><span class="kick" style="font-size:38px">شاشة ذكية للسيارة</span></div>
  <div class="h1" style="position:absolute;top:300px;left:64px;right:64px;text-align:center;font-size:104px">شاشة سيارتك<br><span class="o">اجعلها ذكية</span></div>
  ${tilt('dashboard-new-en',760,1180)}${foot(52)}`);
 if(id==='02') return page(W,H,`${orbs([['o1',-100,200,600],['o3',640,760,640]])}${top(1,T)}
  <div style="position:absolute;left:0;right:0;top:300px;text-align:center;opacity:.16"><div style="width:620px;margin:0 auto">${mark({attrs:'width="620"'})}</div></div>
  <div style="position:absolute;top:320px;left:64px;right:64px;text-align:center"><span class="kick" style="font-size:44px">${'٥'} مزايا</span></div>
  <div class="h1" style="position:absolute;top:430px;left:64px;right:64px;text-align:center;font-size:118px">حوّل شاشة<br>سيارتك إلى<br><span class="o">شاشة ذكية</span></div>${foot(52,true)}`);
 const i=parseInt(id)-3;
 if(i>=0&&i<5){const f=FEAT[i];return page(W,H,`${orbs([['o1',700,-60,520],['o2',-180,900,560]])}${top(i+2,T)}
  <div style="position:absolute;top:196px;left:64px;right:64px;display:flex;align-items:center;gap:26px"><div style="width:112px;height:112px;border-radius:34px;background:linear-gradient(135deg,#ff9330,#c04a8a);display:grid;place-items:center;box-shadow:0 16px 40px rgba(0,0,0,.4)"><div style="width:64px;height:64px">${ico(f.k)}</div></div><span class="kick" style="font-size:40px">${f.kick}</span></div>
  <div class="h1" style="position:absolute;top:350px;left:64px;right:64px;font-size:96px">${f.h}</div>
  <div class="sub" style="position:absolute;top:610px;left:64px;right:64px;font-size:40px">${f.sub}</div>
  ${tilt(f.img,800,1040)}${foot(52,true)}`)}
 if(id==='08') return page(W,H,`${orbs([['o1',700,100,520],['o2',-160,800,560]])}${top(7,T)}
  <div class="h1" style="position:absolute;top:210px;left:64px;right:64px;text-align:center;font-size:112px">اطلب <span class="o">ترخيصك</span><br>الآن</div>
  <div class="sub" style="position:absolute;top:480px;left:64px;right:64px;text-align:center;font-size:42px">من موقعنا أو من صفحة «تواصل» داخل التطبيق</div>
  ${tilt('site-home-ar',590,860,false)}
  <div style="position:absolute;top:1150px;left:64px;right:64px;display:flex;justify-content:center;gap:18px;font-size:36px"><span class="pill">سنوي أو مدى الحياة</span><span class="pill">مع القطعة أو بدونها</span></div>${foot(52)}`);
 if(id==='09') return page(W,H,`${orbs([['o1',-100,700,560],['o3',700,200,520]])}${top()}
  <div style="position:absolute;top:200px;left:64px;right:64px;text-align:center"><span class="kick" style="font-size:38px">تطبيق الجوال</span></div>
  <div class="h1" style="position:absolute;top:290px;left:64px;right:64px;text-align:center;font-size:108px">سيارتك<br><span class="o">في جيبك</span></div>
  <div style="position:absolute;top:700px;left:0;right:0;display:flex;justify-content:center;gap:36px"><img class="phone" src="${img('phone-home')}" style="width:420px;margin-top:70px"><img class="phone" src="${img('phone-trips')}" style="width:420px"></div>${foot(52)}`);
};
// ---------- stories 1080x1920 (nothing important in the top 250px / bottom 330px: the app puts its own buttons there)
const story=(n)=>{const W=1080,H=1920;
 const sf=`<div style="position:absolute;left:0;right:0;bottom:0;height:520px;background:linear-gradient(180deg,transparent,rgba(14,16,48,.92) 60%)"></div><div style="position:absolute;bottom:200px;left:0;right:0;text-align:center"><span class="url" style="font-size:44px;direction:ltr;display:inline-block">${URL_}</span></div>`;
 if(n===1) return page(W,H,`${orbs([['o1',-160,900,700],['o2',620,260,640]])}${top()}
  <div style="position:absolute;top:330px;left:64px;right:64px;text-align:center"><span class="kick" style="font-size:44px">جديد</span></div>
  <div class="h1" style="position:absolute;top:430px;left:64px;right:64px;text-align:center;font-size:120px">شاشة سيارتك<br>عادية ومملة؟</div>
  <div class="h1 o" style="position:absolute;top:790px;left:64px;right:64px;text-align:center;font-size:120px">اجعلها ذكية</div>
  ${tilt('dashboard-new-en',1100,1160)}${sf}`);
 if(n===2){const it=[['dash','لوحة قيادة متكاملة'],['obd','OBD مباشر'],['map','خرائط بدون إنترنت'],['alert','تنبيهات ذكية'],['fuel','رحلات واستهلاك'],['tools','فحص وصيانة']];
  const cols=['#ff9330,#c04a8a','#5b8cff,#8a4dff','#17c3a0,#2a8fd8','#ff5f7e,#ff9330','#ff9330,#c04a8a','#5b8cff,#8a4dff'];
  return page(W,H,`${orbs([['o1',700,100,560],['o2',-200,1100,640]])}${top()}
  <div class="h1" style="position:absolute;top:320px;left:64px;right:64px;text-align:center;font-size:104px">كل ما تحتاجه<br><span class="o">في شاشة واحدة</span></div>
  <div style="position:absolute;top:720px;left:64px;right:64px;display:grid;grid-template-columns:1fr 1fr;gap:26px">${it.map(([k,t],j)=>`<div style="background:rgba(255,255,255,.1);border:1px solid rgba(255,255,255,.24);border-radius:40px;padding:36px 26px;display:flex;flex-direction:column;align-items:center;gap:22px;text-align:center"><div style="width:110px;height:110px;border-radius:32px;background:linear-gradient(135deg,${cols[j]});display:grid;place-items:center"><div style="width:62px;height:62px">${ico(k)}</div></div><div style="font-size:40px;font-weight:700;line-height:1.3">${t}</div></div>`).join('')}</div>${sf}`)}
 if(n===3) return page(W,H,`${orbs([['o1',-160,500,640],['o3',640,1100,640]])}${top()}
  <div class="h1" style="position:absolute;top:330px;left:64px;right:64px;text-align:center;font-size:118px">تجاوزت<br><span class="o">السرعة؟</span></div>
  <div class="sub" style="position:absolute;top:690px;left:64px;right:64px;text-align:center;font-size:46px">الشاشة تنبّهك فوراً بلافتة الحد المسموح</div>
  <div style="position:absolute;top:820px;left:60px;right:200px"><div class="screen"><img src="${img('alert-speed-red-en')}"></div></div>
  <div style="position:absolute;top:1230px;left:200px;right:60px"><div class="screen"><img src="${img('alert-speed-yellow-en')}"></div></div>${sf}`);
 if(n===4) return page(W,H,`${orbs([['o1',700,200,600],['o2',-200,1000,640]])}${top()}
  <div class="h1" style="position:absolute;top:330px;left:64px;right:64px;text-align:center;font-size:118px">سيارتك<br><span class="o">في جيبك</span></div>
  <div style="position:absolute;top:760px;left:0;right:0;display:flex;justify-content:center;gap:40px"><img class="phone" src="${img('phone-home')}" style="width:400px;margin-top:70px"><img class="phone" src="${img('phone-trips')}" style="width:400px"></div>${sf}`);
 return page(W,H,`${orbs([['o1',-160,700,700],['o2',600,300,640]])}${top()}
  <div class="h1" style="position:absolute;top:330px;left:64px;right:64px;text-align:center;font-size:124px">اطلب <span class="o">ترخيصك</span><br>الآن</div>
  <div class="sub" style="position:absolute;top:700px;left:64px;right:64px;text-align:center;font-size:46px">سنوي أو مدى الحياة<br>مع القطعة أو بدونها</div>
  ${tilt('site-home-ar',900,960,false)}
  <div style="position:absolute;top:1560px;left:0;right:0;text-align:center"><span class="pill" style="font-size:44px;display:inline-block">اضغط على الرابط ↓</span></div>${sf}`)};
// ---------- profile pictures
const prof=(v)=>{const S=1024;const bg=v==='b'?'#0f1430':BG;
 return `<meta charset="utf-8"><style>html,body{margin:0;width:${S}px;height:${S}px;background:${bg};overflow:hidden}</style>
 ${v==='b'?'':''}<div style="position:absolute;inset:0;background:radial-gradient(circle at 70% 25%,rgba(255,147,48,.35),transparent 55%)"></div>
 <div style="position:absolute;left:150px;top:160px;width:724px">${mark({attrs:'width="724"',sw:30,low:v==='b'?'#a070d0':'#cfe3ff'})}</div>`};
(async()=>{const b=await chromium.launch();
 const shot=async(name,html,w,h,transparent)=>{const p=await b.newPage({viewport:{width:w,height:h}});const hf=process.cwd()+'/'+OUT+name+'.html';fs.writeFileSync(hf,html);await p.goto('file://'+hf);await p.evaluate(()=>document.fonts.ready);await p.waitForTimeout(500);await p.screenshot({path:OUT+name+'.png',omitBackground:!!transparent});await p.close();console.log(name)};
 await shot('profile-A-1024',prof('a'),1024,1024);await shot('profile-B-1024',prof('b'),1024,1024);
 for(const id of ['01','02','03','04','05','06','07','08','09']) await shot('post-'+id,post(id),1080,1350);
 for(const n of [1,2,3,4,5]) await shot('story-0'+n,story(n),1080,1920);
 await b.close();})();
