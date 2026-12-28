// The Omani character for scene.html#om: a new face, eyes, light trimmed beard, kumma and dishdasha, drawn in the same 600x900 frame as #hero.
(function(){
const INK='#3a2a2a', SKIN='#eab48a', SKIN2='#d4966c', SKIN3='#f3c9a3', HAIR='#1d1719', BROWN='#7a3a22', BROWN2='#a4583a';
function flower(x,y,s){return `<g transform="translate(${x} ${y}) scale(${s})">
 <path d="M0 -14 C6 -10 6 -3 0 0 C-6 -3 -6 -10 0 -14Z M0 14 C6 10 6 3 0 0 C-6 3 -6 10 0 14Z M-14 0 C-10 6 -3 6 0 0 C-3 -6 -10 -6 -14 0Z M14 0 C10 6 3 6 0 0 C3 -6 10 -6 14 0Z"/>
 <path d="M-10 -10 C-5 -9 -3 -6 -3 -3 C-6 -3 -9 -5 -10 -10Z M10 -10 C5 -9 3 -6 3 -3 C6 -3 9 -5 10 -10Z M-10 10 C-5 9 -3 6 -3 3 C-6 3 -9 5 -10 10Z M10 10 C5 9 3 6 3 3 C6 3 9 5 10 10Z" fill="${BROWN2}"/>
 <circle r="2.6" fill="#fbf7ee"/></g>`}
let up='',lo='',dots='',ticks='';
for(let i=0;i<7;i++) up+=flower(196+i*34.7,213,1.05);
for(let i=0;i<10;i++) lo+=flower(186+i*25.3,276,.62);
for(let i=0;i<23;i++) dots+=`<circle cx="${182+i*10.7}" cy="${246+Math.sin(i)*0}" r="2"/>`;
for(let i=0;i<30;i++) ticks+=`<path d="M${180+i*8.3} 184 v8"/>`;
const SK='#f2c4a4', SKS='#e2a888', SKD='#cf9174', BR='#151214', MO='#6a2c1f', MO2='#3d1a12';
function motif(x,y,s){return `<g transform="translate(${x} ${y}) scale(${s})">
 <path d="M0 -16 C7 -12 7 -4 0 0 C-7 -4 -7 -12 0 -16Z M0 16 C7 12 7 4 0 0 C-7 4 -7 12 0 16Z M-16 0 C-12 7 -4 7 0 0 C-4 -7 -12 -7 -16 0Z M16 0 C12 7 4 7 0 0 C4 -7 12 -7 16 0Z" fill="${MO}"/>
 <path d="M-13 -13 C-6 -12 -3 -7 -3 -3 C-7 -3 -12 -6 -13 -13Z M13 -13 C6 -12 3 -7 3 -3 C7 -3 12 -6 13 -13Z M-13 13 C-6 12 -3 7 -3 3 C-7 3 -12 6 -13 13Z M13 13 C6 12 3 7 3 3 C7 3 12 6 13 13Z" fill="${MO2}"/>
 <circle r="3" fill="#fff"/><circle cx="0" cy="-20" r="1.8" fill="${MO2}"/><circle cx="0" cy="20" r="1.8" fill="${MO2}"/></g>`}
let m1='',m2='',dt='';
for(let i=0;i<5;i++) m1+=motif(222+i*39,262,.9);
for(let i=0;i<8;i++) m2+=motif(212+i*25.1,305,.46);
for(let i=0;i<24;i++) dt+=`<circle cx="${198+i*8.9}" cy="241" r="1.6"/>`;
const hero=`
 <!-- dishdasha: flat white with soft shading, brown piping and the furakha -->
 <path d="M70 900 C78 705 160 628 300 612 C440 628 522 705 530 900Z" fill="#fbfbfc"/>
 <path d="M300 612 C440 628 522 705 530 900 L470 900 C468 760 430 680 300 640Z" fill="#ececf1"/>
 <path d="M70 900 C78 705 160 628 236 618 C190 660 150 760 150 900Z" fill="#f3f3f6"/>
 <!-- neck -->
 <path d="M262 540 L262 616 Q300 636 338 616 L338 540Z" fill="${SKS}"/>
 <path d="M262 560 Q300 600 338 560 L338 616 Q300 636 262 616Z" fill="${SKD}" opacity=".55"/>
 <path d="M254 614 Q300 646 346 614" fill="none" stroke="${MO}" stroke-width="5" stroke-linecap="round"/>
 <path d="M294 636 V900 M306 636 V900 M294 900" stroke="${MO}" stroke-width="3.5"/>
 <path d="M272 632 C262 652 254 668 244 684" fill="none" stroke="${MO}" stroke-width="4" stroke-linecap="round"/>
 <circle cx="244" cy="686" r="5" fill="${MO}"/>
 <path d="M244 690 C236 698 230 718 228 726 L244 726 C246 714 248 700 244 690Z" fill="${MO}"/>
 <!-- ears -->
 <path d="M198 352 C176 342 168 372 174 396 C178 418 192 428 204 420Z" fill="${SKS}"/>
 <path d="M190 370 C182 378 182 396 190 408" fill="none" stroke="${SKD}" stroke-width="4" stroke-linecap="round"/>
 <path d="M402 352 C424 342 432 372 426 396 C422 418 408 428 396 420Z" fill="${SKD}"/>
 <!-- face -->
 <path d="M200 300 C196 404 214 484 252 524 C276 548 324 548 348 524 C386 484 404 404 400 300 C396 254 204 254 200 300Z" fill="${SK}"/>
 <path d="M352 300 C372 330 386 400 372 470 C366 500 356 516 348 524 C386 484 404 404 400 300Z" fill="${SKS}"/>
 <!-- hair at the temples -->
 <path d="M198 306 L220 306 C214 322 212 334 212 346 L200 346Z M402 306 L380 306 C386 322 388 334 388 346 L400 346Z" fill="${BR}"/>
 <!-- a light, trimmed beard: a thin line along the jaw, a small chin patch and a thin moustache -->
 <path d="M201 392 L209 392 C213 450 234 500 264 524 C280 534 320 534 336 524 C366 500 387 450 391 392 L399 392 C400 456 382 512 348 538 C328 552 272 552 252 538 C218 512 200 456 201 392Z" fill="${BR}" opacity=".8"/>
 <path d="M290 516 Q300 519 310 516 L312 530 Q300 534 288 530Z" fill="${BR}" opacity=".75"/>
 <path d="M272 465 C282 459 293 459 300 462 C307 459 318 459 328 465 C318 465 309 466 300 466 C291 466 282 465 272 465Z" fill="${BR}" stroke="${BR}" stroke-width="2" stroke-linejoin="round" opacity=".9"/>
 <!-- smile with lips and teeth -->
 <path d="M274 476 Q300 472 326 476 Q320 498 300 500 Q280 498 274 476Z" fill="#b8584c"/>
 <path d="M277 477 Q300 474 323 477 Q318 488 300 489 Q282 488 277 477Z" fill="#fff"/>
 <path d="M284 499 Q300 505 316 499" fill="none" stroke="${SKD}" stroke-width="3" stroke-linecap="round"/>
 <!-- nose -->
 <path d="M300 372 C302 402 310 424 316 436 C308 444 294 444 284 440 C290 432 294 420 296 404" fill="${SKS}"/>
 <path d="M286 440 C294 446 306 446 316 438" fill="none" stroke="${SKD}" stroke-width="3" stroke-linecap="round"/>
 <!-- kumma: short, two bands of embroidery -->
 <path d="M188 322 L192 234 Q300 226 408 234 L412 322 Q300 334 188 322Z" fill="#fdfdfb"/>
 <path d="M380 232 Q396 233 408 234 L412 322 Q400 324 384 326Z" fill="#ecebe6"/>
 <path d="M192 234 Q300 226 408 234" fill="none" stroke="${MO2}" stroke-width="3.5"/>
 <path d="M190 284 Q300 292 410 284" fill="none" stroke="${MO2}" stroke-width="3"/>
 <path d="M189 288 Q300 296 411 288" fill="none" stroke="${MO}" stroke-width="1.5"/>
 <path d="M188 322 Q300 334 412 322" fill="none" stroke="${MO2}" stroke-width="3"/>
 <g fill="${MO2}">${dt}</g>
 ${m1}${m2}`;
const eyesOpen=`
 <path d="M218 354 C236 342 262 342 280 352 L278 358 C262 352 238 352 220 361Z" fill="${BR}"/>
 <path d="M320 352 C338 342 364 342 382 354 L380 361 C362 352 338 352 322 358Z" fill="${BR}"/>
 <path d="M222 390 C234 374 264 372 280 388 C266 398 236 400 222 390Z" fill="#fff"/>
 <path d="M320 388 C336 372 366 374 378 390 C364 400 334 398 320 388Z" fill="#fff"/>
 <circle cx="252" cy="386" r="11" fill="#8a7547"/><circle cx="348" cy="386" r="11" fill="#8a7547"/>
 <circle cx="252" cy="386" r="5.5" fill="#1b140c"/><circle cx="348" cy="386" r="5.5" fill="#1b140c"/>
 <circle cx="248" cy="382" r="2.8" fill="#fff"/><circle cx="344" cy="382" r="2.8" fill="#fff"/>
 <path d="M220 390 C234 370 266 368 282 386" fill="none" stroke="#2a1d18" stroke-width="4.5" stroke-linecap="round"/>
 <path d="M318 386 C334 368 366 370 380 390" fill="none" stroke="#2a1d18" stroke-width="4.5" stroke-linecap="round"/>
 <path d="M228 398 C242 404 262 402 274 396 M326 396 C338 402 358 404 372 398" fill="none" stroke="${SKD}" stroke-width="2.5" stroke-linecap="round"/>`;
const eyesClosed=`
 <path d="M218 354 C236 342 262 342 280 352 L278 358 C262 352 238 352 220 361Z" fill="${BR}"/>
 <path d="M320 352 C338 342 364 342 382 354 L380 361 C362 352 338 352 322 358Z" fill="${BR}"/>
 <path d="M222 390 C238 398 264 398 280 390 M320 390 C336 398 362 398 378 390" fill="none" stroke="#2a1d18" stroke-width="4.5" stroke-linecap="round"/>`;
const arm=(d)=>d.replaceAll('#eef0f7','#f6f6f9').replaceAll('#f1c39f',SK).replaceAll('stroke="#1b1440" stroke-width="7"','stroke="#dcdbe3" stroke-width="3"').replaceAll('#c98d6a',SKD);
window.omHero=function(){
 document.getElementById('hero').innerHTML=hero;
 document.getElementById('eyesOpen').innerHTML=eyesOpen;
 document.getElementById('eyesClosed').innerHTML=eyesClosed;
 for(const id of ['armPhone','armThumb']){const g=document.getElementById(id);g.innerHTML=arm(g.innerHTML)}
};
})();
