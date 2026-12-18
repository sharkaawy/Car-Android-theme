// The still frames of one reel (run in its work folder, which holds segs.json): the frame over the moving picture, and for phone
// segments the phones side by side. Made by make.py.
const {chromium}=require('playwright');const fs=require('fs');const path=require('path');
const segs=JSON.parse(fs.readFileSync('segs.json'));
const ROOT=path.resolve(__dirname,'../../..');
const shots=ROOT+'/docs/promo-shots/';
const font=ROOT+'/app/src/main/res/font/';
const BG='linear-gradient(160deg,#6b2d63 0%,#2f2f78 50%,#245080 100%)';
const WIN={x:40,y:310,w:1000,h:760,r:34}, PWIN={x:40,y:290,w:1000,h:1050,r:44};
const hole=(w)=>{const {x,y,w:ww,h,r}=w;return `M0 0H1080V1920H0Z M${x+r} ${y}H${x+ww-r}A${r} ${r} 0 0 1 ${x+ww} ${y+r}V${y+h-r}A${r} ${r} 0 0 1 ${x+ww-r} ${y+h}H${x+r}A${r} ${r} 0 0 1 ${x} ${y+h-r}V${y+r}A${r} ${r} 0 0 1 ${x+r} ${y}Z`};
const css=`
@font-face{font-family:C;src:url(file://${font}cairo_regular.ttf);font-weight:400}
@font-face{font-family:C;src:url(file://${font}cairo_bold.ttf);font-weight:700}
*{box-sizing:border-box;margin:0}
html,body{width:1080px;height:1920px;background:transparent;font-family:C;direction:rtl;color:#fff;overflow:hidden;position:relative}
.bg{position:absolute;inset:0;background:${BG}}
.ring{position:absolute;border:3px solid rgba(255,255,255,.3);box-shadow:0 30px 80px rgba(0,0,0,.5)}
.tag{position:absolute;top:150px;left:0;right:0;text-align:center}
.tag span{display:inline-block;background:#ff9330;color:#1a1200;font-weight:700;font-size:58px;padding:8px 56px;border-radius:60px;box-shadow:0 10px 30px rgba(0,0,0,.4)}
.cap{position:absolute;left:70px;right:70px;text-align:center;font-size:78px;font-weight:700;line-height:1.4;text-shadow:0 4px 18px rgba(0,0,0,.6)}
.foot{position:absolute;bottom:170px;left:0;right:0;text-align:center;font-size:46px;font-weight:700;direction:ltr;opacity:.85}
.foot span{color:#ff9330}
.logo{position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;background:rgba(14,18,40,.72)}
.logo h1{font-size:160px;line-height:1.1;font-weight:700;direction:ltr;text-align:center}
.logo h1 span{color:#ff9330}
.logo p{font-size:72px;margin-top:40px;font-weight:700;text-align:center;padding:0 80px;line-height:1.4}
.logo small{font-size:60px;margin-top:70px;background:#ff9330;color:#1a1200;padding:10px 70px;border-radius:60px;font-weight:700}
`;
(async()=>{
 const b=await chromium.launch();const p=await b.newPage({viewport:{width:1080,height:1920}});
 for(const s of segs){
  const W=s.phone?PWIN:WIN;
  let body=`<div class="bg" style="clip-path:path(evenodd,'${hole(W)}')"></div><div class="ring" style="left:${W.x}px;top:${W.y}px;width:${W.w}px;height:${W.h}px;border-radius:${W.r}px"></div>`;
  if(s.title) body+=`<div class="logo" style="clip-path:path(evenodd,'M0 0H1080V1920H0Z')"><h1>Car<br><span>Launcher</span></h1><p>${s.cap}</p>${s.end?`<small>${s.tag}</small>`:''}</div>`;
  else { body+=`<div class="tag"><span>${s.tag}</span></div><div class="cap" style="top:${W.y+W.h+70}px;${s.phone?'font-size:64px':''}">${s.cap}</div>`; if(!s.phone) body+=`<div class="foot">Car <span>Launcher</span></div>`; }
  fs.writeFileSync(`frame-${s.id}.html`,`<meta charset="utf-8"><style>${css}</style><body>${body}</body>`);
  await p.goto(`file://${process.cwd()}/frame-${s.id}.html`);await p.waitForTimeout(250);
  await p.screenshot({path:`frame-${s.id}.png`,omitBackground:true});
  if(s.phone){
    const n=s.imgs.length,w=n===1?700:640,h=n===1?1490:1420,gap=70;const tot=n*w+(n-1)*gap;const left=(1500-tot)/2;
    let ph=s.imgs.map((im,i)=>`<div style="position:absolute;top:80px;left:${left+i*(w+gap)}px;width:${w}px;height:${h}px;border-radius:56px;overflow:hidden;border:4px solid rgba(255,255,255,.3);box-shadow:0 30px 80px rgba(0,0,0,.5)"><img src="file://${shots}${im}.png" style="width:100%;height:100%;object-fit:cover"></div>`).join('');
    fs.writeFileSync(`src-${s.id}.html`,`<meta charset="utf-8"><style>*{margin:0}body{width:1500px;height:1575px;position:relative;overflow:hidden;background:${BG}}</style><body>${ph}</body>`);
    await p.setViewportSize({width:1500,height:1575});
    await p.goto(`file://${process.cwd()}/src-${s.id}.html`);await p.waitForTimeout(250);
    await p.screenshot({path:`src-${s.id}.png`});
    await p.setViewportSize({width:1080,height:1920});
  }
 }
 await b.close();
})();
