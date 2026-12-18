// Post pack v4: 10 single posts (1080x1350) with their texts in posts.txt. The look (fonts, colours, logo, helpers) comes from gen3.js.
// Run from the repo root (after tools/social/mock4.js):  NODE_PATH=$(npm root -g) node tools/social/gen4.js
const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const ROOT=path.resolve(__dirname,'../..');
var SHOTS=ROOT+'/docs/promo-shots/', FONT=ROOT+'/app/src/main/res/font/';
const OUT=ROOT+'/docs/social/v4/posts/', TMP=OUT+'.page.html';
// gen3's shared part: from HANDLE up to its list of sets (consts made vars so they are visible here)
const g3=fs.readFileSync(__dirname+'/gen3.js','utf8');
eval(g3.slice(g3.indexOf('const HANDLE'),g3.indexOf('const SETS=')).replace(/^const /gm,'var '));

const NEWTAG=`<div class="top"><div class="brand"><div class="m">${mark({sw:30})}</div><span>Car <b>Launcher</b></span></div></div>`;
const head=(p)=>`<div style="position:absolute;top:170px;left:64px;right:64px;display:flex;align-items:center;gap:22px"><div class="badge"><div>${ico(p.icon)}</div></div><span class="kick" style="font-size:36px">${p.kick}</span>${p.isNew?'<span class="kick" style="font-size:30px;background:#fff;color:#2f2f78">جديد</span>':''}</div>
 <div class="h1" style="position:absolute;top:310px;left:64px;right:64px;font-size:${p.hs||86}px">${p.h}</div>`;
const post=(p,i)=>{const o=orbs(ORBS[i%4]);
 if(p.phones) {
  const two=p.phones.length>1;
  return page(`${o}${NEWTAG}${head(p)}
  <div style="position:absolute;top:${p.hs?520:440}px;left:64px;display:flex;gap:26px">${p.phones.map((ph,k)=>`<img class="phone" src="${img(ph)}" style="width:${two?330:400}px;${two&&k===0?'margin-top:60px':''}">`).join('')}</div>
  <div style="position:absolute;top:${p.hs?560:480}px;right:64px;width:${two?380:450}px;display:flex;flex-direction:column;gap:30px">${bullets(p.b,38)}</div>
  ${foot(true)}`);
 }
 return page(`${o}${NEWTAG}${head(p)}
  <div style="position:absolute;top:${p.hs?560:470}px;left:64px;right:64px;display:flex;flex-wrap:wrap;gap:14px 36px">${bullets(p.b,36)}</div>
  <div style="position:absolute;top:${p.hs?760:670}px;left:50%;width:1100px;margin-left:-550px"><div class="screen tilt"><img src="${img(p.img)}"></div></div>
  ${foot(true)}`);
};

const TAGS='#CarLauncher #شاشة_السيارة #اندرويد_السيارة #عمان #مسقط #سيارات';
const POSTS=[
 {icon:'phone',kick:'المحادثة',isNew:1,h:'تواصل مباشر <span class="o">مع الدعم</span>',phones:['phone-chat'],
  b:['محادثة من داخل التطبيق','إشعار فوري عند الرد','محادثتك محفوظة دائمًا'],
  text:'هل لديك سؤال عن الترخيص أو التركيب؟ 💬\nراسلنا مباشرة من داخل تطبيق Car Launcher Link، وسيصلك إشعار فور الرد. محادثتك محفوظة، فلا تضيع رسائلك حتى لو أعدت تثبيت التطبيق.\n📲 حمّل التطبيق من الرابط في البايو',
  tags:'#دعم_فني #خدمة_العملاء'},
 {icon:'phone',kick:'صور وملفات',isNew:1,h:'أرسل صورة <span class="o">أو ملفًا</span>',phones:['phone-chat-files'],
  b:['صور وملفات حتى 5 ميغابايت','مشفّرة من جوالك','تُحذف من الخادم فور استلامها'],
  text:'صورة للشاشة بعد التركيب؟ فاتورة بصيغة PDF؟ 📎\nأرسلها في المحادثة بضغطة واحدة. تُصغَّر الصور تلقائيًا، وتُشفَّر الملفات على جوالك قبل إرسالها، ولا تبقى على الخادم إلا حتى يستلمها الطرف الآخر.\n🔒 خصوصيتك أولًا',
  tags:'#خصوصية #تشفير'},
 {icon:'alert',kick:'التنبيهات',isNew:1,h:'لا يفوتك <span class="o">أي جديد</span>',phones:['phone-notices'],
  b:['إشعار بكل تحديث','تذكير بتجديد الترخيص','كل التنبيهات في صفحة واحدة'],
  text:'كن أول من يعرف 🔔\nصفحة التنبيهات الجديدة تجمع لك كل ما يصلك منا: التحديثات الجديدة، وتذكير تجديد الترخيص، والعروض، والجديد منها مميز بعلامة حتى لا يفوتك شيء.',
  tags:'#تحديثات #إشعارات'},
 {icon:'phone',kick:'تطبيق الجوال',h:'شاشة سيارتك <span class="o">في جوالك</span>',phones:['phone-home','phone-player'],
  b:['حالة الشاشة والترخيص','تحكّم بالمشغّل','نقل الملفات بضغطة'],
  text:'شاشة سيارتك صارت في جيبك 📱\nمع تطبيق الجوال تعرف حالة الشاشة والترخيص، وتتحكم بالمشغّل، وترسل الملفات إلى الشاشة، كل ذلك من مكانك.\n📲 الرابط في البايو',
  tags:'#تطبيق_الجوال #اندرويد'},
 {icon:'music',kick:'نقل الملفات',h:'انقل أغانيك <span class="o">بدون USB</span>',phones:['phone-files'],
  b:['من الجوال إلى الشاشة مباشرة','عبر الواي فاي','بمشاركة واحدة من أي تطبيق'],
  text:'وداعًا لذاكرة USB 🎵\nاختر الأغاني أو الملفات من جوالك وأرسلها إلى شاشة السيارة مباشرة عبر الواي فاي، أو شاركها من أي تطبيق إلى Car Launcher.',
  tags:'#موسيقى #نقل_الملفات'},
 {icon:'route',kick:'الرحلات',h:'رحلاتك <span class="o">بالتفصيل</span>',phones:['phone-trips'],
  b:['المسافة والمدة والاستهلاك','على الشاشة والجوال','تصدير بصيغة CSV'],
  text:'كم قطعت هذا الأسبوع؟ 🛣️\nكل رحلة تُسجَّل تلقائيًا بالمسافة والمدة واستهلاك الوقود، وتراجعها على الشاشة أو في جوالك، ويمكنك تصديرها بصيغة CSV.',
  tags:'#رحلات #استهلاك_الوقود'},
 {icon:'fuel',kick:'سجل السيارة',h:'سجل سيارتك <span class="o">في جيبك</span>',phones:['phone-carlog'],
  b:['تعبئة الوقود ومصاريفها','مواعيد الصيانة وتذكيرها','الفواتير والمستندات'],
  text:'كل مصاريف سيارتك في مكان واحد ⛽🔧\nسجّل تعبئة الوقود وتكلفتها، واحفظ فواتير الصيانة ومستنداتها، ويذكّرك التطبيق بمواعيد تغيير الزيت والفلاتر قبل أن تفوتك.',
  tags:'#صيانة_السيارات #تغيير_الزيت'},
 {icon:'dash',kick:'لوحة القيادة',h:'لوحة قيادة <span class="o">متكاملة</span>',img:'dashboard-new-en',
  b:['عدادات حيّة','خريطة ومشغّل','واجهة عربية'],
  text:'كل ما تحتاجه أمام عينيك 👀\nالسرعة ودوران المحرك والحرارة والاستهلاك اللحظي، مع الخريطة والمشغّل في شاشة واحدة، وبواجهة عربية كاملة.\n🔗 اطلب ترخيصك من الرابط في البايو',
  tags:'#لوحة_القيادة #OBD2'},
 {icon:'alert',kick:'تنبيهات السرعة',h:'تنبيه <span class="o">قبل المخالفة</span>',img:'alert-speed-red-en',
  b:['لافتة بالحد المسموح','تحذير أصفر ثم أحمر','صوت واضح'],
  text:'قُد بهدوء ومن دون مفاجآت 🚨\nتعرض الشاشة لافتة بالحد المسموح، وتنبهك بالأصفر قبل الوصول إليه ثم بالأحمر وبصوت واضح عند تجاوزه، وأنت من يحدد الحدود.',
  tags:'#السلامة_المرورية #تنبيه_السرعة'},
 {icon:'tools',kick:'فحص الأعطال',h:'اعرف العطل <span class="o">قبل الورشة</span>',img:'faults-ar',
  b:['قراءة أكواد الأعطال','شرح عربي','مسحها بضغطة'],
  text:'لمبة المحرك اشتغلت؟ 🔌\nوصّل قطعة OBD واقرأ أكواد الأعطال بشرح عربي واضح، وامسحها بضغطة واحدة، قبل أن تذهب إلى الورشة.',
  tags:'#OBD2 #فحص_السيارة'},
];

(async()=>{fs.mkdirSync(OUT,{recursive:true});const b=await chromium.launch();const p=await b.newPage({viewport:{width:1080,height:1350}});
 let txt='منشورات Car Launcher (الإصدار 4): عشرة منشورات، صورة واحدة لكل منشور بمقاس 1080×1350.\nالصورة رقم N هي ملف N.png في هذا المجلد.\n\n';
 for(let i=0;i<POSTS.length;i++){const s=POSTS[i];const n=String(i+1).padStart(2,'0');
  fs.writeFileSync(TMP,post(s,i));await p.goto('file://'+TMP);await p.waitForTimeout(400);
  await p.screenshot({path:`${OUT}${n}.png`});
  txt+=`==============================\nالمنشور رقم ${i+1} (${n}.png): ${s.kick}\n==============================\n${s.text}\n\n${s.tags} ${TAGS}\n\n`;
  console.log(n);
 }
 fs.writeFileSync(OUT+'posts.txt',txt);fs.unlinkSync(TMP);
 await b.close();})();
