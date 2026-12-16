// Instagram carousel pack v3: 10 sets x 4 slides (1080x1350). Run from the repo root:
//   NODE_PATH=$(npm root -g) node tools/social/gen3.js
const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const ROOT=path.resolve(__dirname,'../..');
const SHOTS=ROOT+'/docs/promo-shots/', FONT=ROOT+'/app/src/main/res/font/', OUT=ROOT+'/docs/social/v3/';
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
 route:'<circle cx="6" cy="19" r="2.5"/><circle cx="18" cy="5" r="2.5"/><path d="M8.5 19H16a3.5 3.5 0 0 0 0-7H8a3.5 3.5 0 0 1 0-7h7.5"/>',
 temp:'<path d="M14 14.8V4a2 2 0 0 0-4 0v10.8a4 4 0 1 0 4 0z"/><path d="M12 10v7"/>',
 shield:'<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><path d="M8.5 12l2.5 2.5 4.5-5"/>',
 star:'<path d="M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z"/>',
 arrow:'<path d="M19 12H5M11 6l-6 6 6 6"/>',
 check:'<path d="M5 12.5l4.5 4.5L19 7.5"/>'};
const ico=(k,c='#fff',w=1.8)=>`<svg viewBox="0 0 24 24" fill="none" stroke="${c}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round">${ICONS[k]}</svg>`;
const mark=(o={})=>`<svg xmlns="http://www.w3.org/2000/svg" viewBox="105 112 216 190" ${o.attrs||''}><defs>
<linearGradient id="w" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#ffffff"/><stop offset="1" stop-color="#cfe3ff"/></linearGradient>
<radialGradient id="d" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#ffb04d" stop-opacity=".85"/><stop offset="1" stop-color="#ff9330" stop-opacity="0"/></radialGradient></defs>
<path d="M165 152H228a66 66 0 0 1 0 132H146" fill="none" stroke="url(#w)" stroke-width="${o.sw||26}" stroke-linecap="round"/>
<circle cx="138" cy="284" r="36" fill="url(#d)"/><circle cx="138" cy="284" r="19" fill="#ff9330"/><circle cx="138" cy="284" r="6.5" fill="#fff"/></svg>`;
const css=`
@font-face{font-family:C;src:url(file://${FONT}cairo_regular.ttf);font-weight:400}
@font-face{font-family:C;src:url(file://${FONT}cairo_bold.ttf);font-weight:700}
*{box-sizing:border-box;margin:0}
html,body{width:1080px;height:1350px;font-family:C;direction:rtl;color:#fff;overflow:hidden;position:relative}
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
.tilt{transform:perspective(2200px) rotateY(-12deg) rotateX(7deg) rotate(-2deg);transform-origin:50% 0}
.phone{border-radius:52px;border:5px solid rgba(255,255,255,.35);box-shadow:0 40px 90px rgba(0,0,0,.55);display:block}
.foot{position:absolute;left:64px;right:64px;bottom:52px;display:flex;justify-content:space-between;align-items:center;direction:ltr}
.handle{font-weight:700;font-size:38px;color:rgba(255,255,255,.85)}
.url{font-weight:700;font-size:36px;color:#1a1200;background:#ff9330;border-radius:99em;padding:.1em .95em}
.h1{font-weight:700;line-height:1.22;text-shadow:0 6px 30px rgba(0,0,0,.35)}
.sub{color:rgba(255,255,255,.86);line-height:1.5}
.swipe{display:flex;align-items:center;gap:14px;font-weight:700;color:rgba(255,255,255,.9);direction:rtl;font-size:34px}
.swipe svg{width:48px;height:48px;background:#ff9330;border-radius:50%;padding:10px}
.badge{width:104px;height:104px;border-radius:32px;background:linear-gradient(135deg,#ff9330,#c04a8a);display:grid;place-items:center;box-shadow:0 16px 40px rgba(0,0,0,.4)}
.badge div{width:60px;height:60px}
.li{display:flex;gap:20px;align-items:flex-start;font-size:40px;line-height:1.4;font-weight:700}
.li i{flex:none;width:54px;height:54px;border-radius:50%;background:rgba(255,147,48,.18);border:2px solid #ff9330;display:grid;place-items:center;margin-top:4px}
.li i svg{width:32px;height:32px}
.card{background:rgba(255,255,255,.1);border:1px solid rgba(255,255,255,.26);border-radius:40px}
`;
const img=(n)=>`file://${SHOTS}${n}.png`;
const page=(body)=>`<meta charset="utf-8"><style>${css}</style><body><div class="bg"></div><div class="grid"></div>${body}</body>`;
const orbs=(a)=>a.map(([c,x,y,s])=>`<div class="orb ${c}" style="left:${x}px;top:${y}px;width:${s}px;height:${s}px"></div>`).join('');
const top=(n)=>`<div class="top"><div class="brand"><div class="m">${mark({sw:30})}</div><span>Car <b>Launcher</b></span></div><div class="count">${n} / 4</div></div>`;
const shade=`<div style="position:absolute;left:0;right:0;bottom:0;height:250px;background:linear-gradient(180deg,transparent,rgba(14,16,48,.94) 65%)"></div>`;
const foot=(last)=>`${shade}<div class="foot"><div class="handle">${HANDLE}</div>${last?`<div class="url">${URL_}</div>`:`<div class="swipe"><span>اسحب</span>${ico('arrow','#1a1200',2.4)}</div>`}</div>`;
const bullets=(a,size)=>a.map(t=>`<div class="li" style="${size?'font-size:'+size+'px':''}"><i>${ico('check','#ff9330',2.6)}</i><span>${t}</span></div>`).join('');
const ORBS=[[['o1',-160,820,560],['o2',700,200,520]],[['o1',700,-60,520],['o2',-180,900,560]],[['o3',-140,160,560],['o2',700,880,560]],[['o1',700,120,520],['o3',-160,820,560]]];

// slide 1: hook + tilted screen (or two phones)
const cover=(s)=>page(`${orbs(ORBS[0])}${top(1)}
 <div style="position:absolute;top:190px;left:64px;right:64px;text-align:center"><span class="kick" style="font-size:38px">${s.kick}</span></div>
 <div class="h1" style="position:absolute;top:270px;left:40px;right:40px;text-align:center;font-size:${s.hsize||100}px">${s.hook}</div>
 ${s.coverPhones?`<div style="position:absolute;top:${s.coverTop||640}px;left:0;right:0;display:flex;justify-content:center;gap:36px"><img class="phone" src="${img(s.coverPhones[0])}" style="width:400px;margin-top:70px"><img class="phone" src="${img(s.coverPhones[1])}" style="width:400px"></div>`
 :`<div style="position:absolute;top:${s.coverTop||700}px;left:50%;width:1160px;margin-left:-580px"><div class="screen tilt"><img src="${img(s.cover)}"></div></div>`}
 ${foot()}`);
// slides 2-3: either a landscape screen under the text, or a phone beside bullets
const feat=(s,f,n)=>{const o=orbs(ORBS[n-1]);
 const head=`<div style="position:absolute;top:180px;left:64px;right:64px;display:flex;align-items:center;gap:24px"><div class="badge"><div>${ico(f.icon)}</div></div><span class="kick" style="font-size:36px">${f.kick}</span></div>`;
 if(f.phone) return page(`${o}${top(n)}${head}
  <img class="phone" src="${img(f.phone)}" style="position:absolute;left:64px;top:340px;width:430px">
  <div style="position:absolute;top:340px;right:64px;width:480px">
   <div class="h1" style="font-size:72px">${f.h}</div>
   <div style="display:flex;flex-direction:column;gap:26px;margin-top:40px">${bullets(f.b,36)}</div></div>${foot()}`);
 return page(`${o}${top(n)}${head}
  <div style="position:absolute;top:310px;left:64px;right:64px;display:flex;flex-direction:column;gap:30px">
   <div class="h1" style="font-size:82px">${f.h}</div>
   <div style="display:flex;flex-wrap:wrap;gap:14px 36px">${bullets(f.b,34)}</div>
   <div class="screen" style="margin-top:14px"><img src="${img(f.img)}"></div></div>${foot()}`)};
// slide 4: recap + call to action
const cta=(s)=>page(`${orbs(ORBS[3])}${top(4)}
 <div style="position:absolute;top:180px;bottom:150px;left:64px;right:64px;display:flex;flex-direction:column;justify-content:space-evenly;align-items:stretch;text-align:center">
  <div class="h1" style="font-size:84px">${s.ctaH}</div>
  <div class="card" style="padding:44px 50px;display:flex;flex-direction:column;gap:24px;text-align:right">${bullets(s.recap,42)}</div>
  <div><div class="h1" style="font-size:80px">اطلب <span class="o">ترخيصك</span> الآن</div>
   <div class="sub" style="font-size:38px;margin-top:12px">سنوي أو مدى الحياة · مع قطعة OBD أو بدونها</div>
   <div style="margin-top:26px"><span class="kick" style="font-size:36px">الرابط في البايو</span></div></div></div>
 ${foot(true)}`);

const SETS=[
 {slug:'intro',kick:'شاشة ذكية للسيارة',hook:'شاشة سيارتك عادية؟<br><span class="o">اجعلها ذكية</span>',hsize:92,cover:'dashboard-new-en',
  f:[{icon:'dash',kick:'واجهة واحدة',h:'كل ما تحتاجه <span class="o">في شاشة</span>',b:['عدّادات حيّة','خريطة','مشغّل'],img:'dashboard-ar'},
     {icon:'star',kick:'تخصيص',h:'ألوان <span class="o">على ذوقك</span>',b:['ثيمات جاهزة','عربي وإنجليزي'],img:'appearance-ar'}],
  ctaH:'سيارتك تستاهل <span class="o">شاشة أذكى</span>',recap:['لوحة قيادة متكاملة','قراءة OBD مباشرة','تنبيهات وخرائط ورحلات']},
 {slug:'dashboard',kick:'لوحة القيادة',hook:'كل شيء<br><span class="o">قدّام عينك</span>',cover:'dashboard-ar-1028',
  f:[{icon:'dash',kick:'عدّادات حيّة',h:'السرعة والدوران <span class="o">لحظة بلحظة</span>',b:['سرعة GPS أو OBD','دوران المحرك'],img:'dashboard-new-en'},
     {icon:'temp',kick:'بيانات المحرك',h:'الحرارة والاستهلاك <span class="o">أمامك</span>',b:['حرارة المحرك','لتر/100 كم لحظياً'],img:'dashboard-en'}],
  ctaH:'قيادة أوضح <span class="o">وأريح</span>',recap:['عدّادات كبيرة وواضحة','بيانات المحرك مباشرة','خريطة ومشغّل في نفس الشاشة']},
 {slug:'obd',kick:'OBD مباشر',hook:'سيارتك<br><span class="o">تتكلم معك</span>',cover:'dashboard-new-en',
  f:[{icon:'obd',kick:'اتصال تلقائي',h:'بلوتوث أو <span class="o">واي فاي</span>',b:['يتصل عند التشغيل','قطع ELM327 الشائعة'],img:'obd-settings-ar'},
     {icon:'tools',kick:'فحص الأعطال',h:'اعرف العطل <span class="o">قبل الورشة</span>',b:['قراءة أكواد الأعطال','شرح عربي ومسحها'],img:'faults-ar'}],
  ctaH:'افهم سيارتك <span class="o">بضغطة</span>',recap:['قراءة حيّة من كمبيوتر السيارة','فحص الأعطال ومسحها','اتصال تلقائي كل مرة']},
 {slug:'speed-alerts',kick:'تنبيهات السرعة',hook:'تنبيه<br><span class="o">قبل المخالفة</span>',cover:'alert-speed-red-en',
  f:[{icon:'alert',kick:'لافتة السرعة',h:'الحد المسموح <span class="o">دائماً أمامك</span>',b:['تحذير أصفر ثم أحمر','صوت واضح'],img:'alert-speed-yellow-en'},
     {icon:'tools',kick:'تحكم كامل',h:'أنت تحدد <span class="o">الحدود</span>',b:['سرعات التنبيه','مدة وتكرار التنبيه'],img:'alerts-settings-ar'}],
  ctaH:'قُد بهدوء <span class="o">وبدون مفاجآت</span>',recap:['تنبيه فوري عند تجاوز السرعة','لافتة بالحد المسموح','إعدادات على مزاجك']},
 {slug:'engine-maintenance',kick:'المحرك والصيانة',hook:'انتبه<br><span class="o">لحرارة المحرك</span>',cover:'alert-engine-100-en',
  f:[{icon:'tools',kick:'مواعيد الصيانة',h:'لا تنسَ <span class="o">تغيير الزيت</span>',b:['تذكير بالكيلومترات','الفلاتر والإطارات'],img:'maintenance-ar'},
     {icon:'phone',kick:'سجل السيارة',h:'كل مصروف <span class="o">مسجّل</span>',b:['وقود وصيانة وإصلاح','صورة الفاتورة','عدّاد المسافة','متزامن مع الشاشة'],phone:'phone-carlog'}],
  ctaH:'سيارة بصحة <span class="o">أطول</span>',recap:['تنبيه عند ارتفاع الحرارة','تذكير بمواعيد الصيانة','سجل كامل للمصاريف']},
 {slug:'trips',kick:'الرحلات',hook:'كل رحلة<br><span class="o">محسوبة</span>',cover:'trips-ar',
  f:[{icon:'route',kick:'تقرير شهري',h:'شهرك <span class="o">بالأرقام</span>',b:['المسافة والساعات','التكلفة والاستهلاك'],img:'report-ar'},
     {icon:'phone',kick:'على الجوال',h:'رحلاتك <span class="o">في جيبك</span>',b:['إحصائيات الرحلات','ملخص لكل شهر','مسار كل رحلة على الخريطة'],phone:'phone-trips'}],
  ctaH:'اعرف أين <span class="o">يذهب وقتك</span>',recap:['تسجيل تلقائي لكل مشوار','تقرير شهري واضح','تصدير CSV ومزامنة مع الجوال']},
 {slug:'fuel',kick:'الوقود',hook:'كم تصرف<br><span class="o">على البنزين؟</span>',cover:'fuel-ar',
  f:[{icon:'fuel',kick:'التكلفة',h:'مصروف الوقود <span class="o">كل شهر</span>',b:['اللترات والسعر','الاستهلاك الحقيقي'],img:'report-ar'},
     {icon:'phone',kick:'مزامنة',h:'من الشاشة <span class="o">أو الجوال</span>',b:['سعر لتر الوقود','التكلفة لكل كم','المصروف هذا الشهر'],phone:'phone-home'}],
  ctaH:'وفّر <span class="o">وأنت تعرف</span>',recap:['استهلاك حقيقي لكل تعبئة','تكلفة الكيلومتر','نفس السجل على الشاشة والجوال']},
 {slug:'maps',kick:'الخرائط',hook:'طريقك<br><span class="o">بدون إنترنت</span>',cover:'navigate-ar',
  f:[{icon:'map',kick:'أوفلاين',h:'نزّل <span class="o">منطقتك</span> كاملة',b:['شوارع بدون شبكة','تحديث متى شئت'],img:'offline-maps-ar'},
     {icon:'map',kick:'موقعي',h:'شارك موقعك <span class="o">بضغطة</span>',b:['أماكن محفوظة','فتح خرائط جوجل'],img:'my-location-ar'}],
  ctaH:'لا تضيع <span class="o">حتى بدون شبكة</span>',recap:['خرائط بدون إنترنت','حفظ الأماكن ومشاركتها','ملاحة بخرائط جوجل']},
 {slug:'media',kick:'الترفيه',hook:'صوتك المفضّل<br><span class="o">في كل مشوار</span>',cover:'dashboard-ar',
  f:[{icon:'music',kick:'فيديو',h:'يوتيوب <span class="o">وقت التوقف</span>',b:['بحث سريع','شاشة كاملة'],img:'youtube-ar'},
     {icon:'phone',kick:'من الهاتف',h:'شغّل ملفاتك <span class="o">من جوالك</span>',b:['أرسل الصوتيات للشاشة','تحكم بالتشغيل','قوائم وتكرار'],phone:'phone-player'}],
  ctaH:'مشوارك <span class="o">أمتع</span>',recap:['مشغّل مدمج في الرئيسية','يوتيوب وقت التوقف','ملفات من جوالك مباشرة']},
 {slug:'phone-app',kick:'تطبيق الجوال',hook:'سيارتك<br><span class="o">في جيبك</span>',coverPhones:['phone-home','phone-trips'],coverTop:600,
  f:[{icon:'shield',kick:'تفعيل آمن',h:'ترخيص <span class="o">مرتبط بشاشتك</span>',b:['تفعيل تلقائي','بدون كلمة مرور','حسابك محمي'],phone:'phone-activation'},
     {icon:'star',kick:'تحديثات',h:'دائماً <span class="o">آخر نسخة</span>',b:['تحديث عند التشغيل','مزايا جديدة باستمرار'],img:'startup-update-ar'}],
  ctaH:'الشاشة والجوال <span class="o">فريق واحد</span>',recap:['مزامنة الرحلات والوقود','أين سيارتي؟','إرسال الملفات للشاشة']},
];

(async()=>{fs.mkdirSync(OUT,{recursive:true});const b=await chromium.launch();const p=await b.newPage({viewport:{width:1080,height:1350}});
 const only=process.argv[2];
 for(let i=0;i<SETS.length;i++){const s=SETS[i];const dir=`${OUT}${String(i+1).padStart(2,'0')}-${s.slug}/`;
  if(only&&!dir.includes(only))continue;fs.mkdirSync(dir,{recursive:true});
  const slides=[cover(s),feat(s,s.f[0],2),feat(s,s.f[1],3),cta(s)];
  for(let j=0;j<4;j++){const hf=`/tmp/gen3_${i}_${j}.html`;fs.writeFileSync(hf,slides[j]);await p.goto('file://'+hf);await p.evaluate(()=>document.fonts.ready);await p.waitForTimeout(150);
   await p.screenshot({path:`${dir}${j+1}.jpg`,type:'jpeg',quality:92});fs.unlinkSync(hf)}
  console.log(dir)}
 await b.close()})();
