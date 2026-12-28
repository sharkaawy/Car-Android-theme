// Renders scene.html frame by frame: node frames.js <out dir> [fps] [t1,t2,... only these times]
const {chromium}=require('playwright');const path=require('path');const fs=require('fs');
const out=path.resolve(process.argv[2]);const fps=+(process.argv[3]||30);const only=process.argv[4];
fs.mkdirSync(out,{recursive:true});
(async()=>{
 const b=await chromium.launch();const p=await b.newPage({viewport:{width:1080,height:1920}});
 p.on('pageerror',e=>console.log('pageerror',e.message));
 await p.goto('file://'+path.join(__dirname,'scene.html'));await p.waitForTimeout(800);
 const times=only?only.split(',').map(Number):[...Array(30*fps).keys()].map(i=>i/fps);
 let i=0;for(const t of times){await p.evaluate(t=>render(t),t);
  await p.screenshot({path:path.join(out,only?`t${t}.jpg`:`f${String(i).padStart(4,'0')}.jpg`),type:'jpeg',quality:92});i++}
 await b.close();
})();
