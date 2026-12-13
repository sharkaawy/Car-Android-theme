// the app icon redrawn as vector so it stays sharp at any size
exports.logoSvg=(o={})=>{const tile=o.tile!==false;return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="60 58 314 314" ${o.attrs||''}>
<defs>
<linearGradient id="t" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#3b3358"/><stop offset=".5" stop-color="#262a45"/><stop offset="1" stop-color="#162036"/></linearGradient>
<linearGradient id="e" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#8a5cc0"/><stop offset="1" stop-color="#2f6aa8"/></linearGradient>
<linearGradient id="a" x1="165" y1="150" x2="150" y2="280" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="#b070d0"/><stop offset=".55" stop-color="#a070d0"/><stop offset="1" stop-color="#4f8fe6"/></linearGradient>
<radialGradient id="d" cx=".5" cy=".5" r=".5"><stop offset="0" stop-color="#ffb04d" stop-opacity=".9"/><stop offset="1" stop-color="#ff9330" stop-opacity="0"/></radialGradient>
<filter id="g" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="9"/></filter>
</defs>
${tile?`<rect x="68" y="66" width="298" height="300" rx="62" fill="url(#t)"/><rect x="69" y="67" width="296" height="298" rx="61" fill="none" stroke="url(#e)" stroke-opacity=".8" stroke-width="2"/>`:''}
<path d="M165 152H228a66 66 0 0 1 0 132H146" fill="none" stroke="url(#a)" stroke-opacity=".5" stroke-width="27" stroke-linecap="round" filter="url(#g)"/>
<path d="M165 152H228a66 66 0 0 1 0 132H146" fill="none" stroke="url(#a)" stroke-width="23" stroke-linecap="round"/>
<circle cx="138" cy="283" r="34" fill="url(#d)"/>
<circle cx="138" cy="283" r="18" fill="#ff9330"/><circle cx="138" cy="283" r="6" fill="#fff"/>
</svg>`};
