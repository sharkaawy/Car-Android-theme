// Renders scene.html: node frames.js <out dir|-> [fps] [t1,t2,... only these times] [variant, e.g. om]
// "-" writes PNG frames to stdout for ffmpeg (image2pipe). Frames are drawn at double size (2160x3840) for sharp edges.
const {chromium}=require('playwright');const path=require('path');const fs=require('fs');
const dest=process.argv[2];const fps=+(process.argv[3]||30);const only=process.argv[4]&&process.argv[4]!=='all'?process.argv[4]:null;const variant=process.argv[5]||'';
const pipe=dest==='-';if(!pipe) fs.mkdirSync(path.resolve(dest),{recursive:true});
(async()=>{
 const b=await chromium.launch();const p=await b.newPage({viewport:{width:1080,height:1920},deviceScaleFactor:2});
 p.on('pageerror',e=>console.error('pageerror',e.message));
 await p.goto('file://'+path.join(__dirname,process.env.SCENE||'scene.html')+(variant?'#'+variant:''));await p.waitForTimeout(800);
 const dur=+(process.env.DUR||30);const times=only?only.split(',').map(Number):[...Array(Math.round(dur*fps)).keys()].map(i=>i/fps);
 let i=0;for(const t of times){await p.evaluate(t=>render(t),t);
  const buf=await p.screenshot({type:'png'});
  if(pipe){if(!process.stdout.write(buf)) await new Promise(r=>process.stdout.once('drain',r))}
  else fs.writeFileSync(path.join(dest,only?`t${t}.png`:`f${String(i).padStart(4,'0')}.png`),buf);i++}
 await b.close();
})();
