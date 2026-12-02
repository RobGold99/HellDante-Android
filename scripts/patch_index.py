# Applies the Android/native changes to a fresh web build of index.html (run: python3 scripts/patch_index.py src.html www/index.html)
import re, sys
s = open(sys.argv[1], encoding="utf-8").read()
def rep(a, b):
    global s
    assert a in s, "anchor not found: " + a[:70]
    s = s.replace(a, b, 1)
FX_CSS = '<style id="fx">\n.row:active,.card:active,.tile:active,.sq:active{transform:scale(.97)}\n.chip:active,.btn:active,.ic:active,.rb:active,.pill:active{transform:scale(.92)}\n.row,.card,.tile,.sq,.chip,.btn,.ic,.rb,.pill{transition:transform .18s cubic-bezier(.2,.8,.2,1),background .25s,opacity .25s}\n.in .row:nth-of-type(-n+10){animation:up .42s cubic-bezier(.2,.8,.2,1) both}\n.in .row:nth-of-type(1){animation-delay:0.000s}.in .row:nth-of-type(2){animation-delay:0.025s}.in .row:nth-of-type(3){animation-delay:0.050s}.in .row:nth-of-type(4){animation-delay:0.075s}.in .row:nth-of-type(5){animation-delay:0.100s}.in .row:nth-of-type(6){animation-delay:0.125s}.in .row:nth-of-type(7){animation-delay:0.150s}.in .row:nth-of-type(8){animation-delay:0.175s}.in .row:nth-of-type(9){animation-delay:0.200s}.in .row:nth-of-type(10){animation-delay:0.225s}\n.row.cur{animation:curp 2.4s ease-in-out infinite}\n@keyframes curp{50%{background:color-mix(in srgb,var(--a1) 10%,transparent)}}\n#splash{position:fixed;inset:0;z-index:999;background:#000;display:grid;place-items:center;animation:splashout .5s ease .9s forwards}\n#splash img{width:96px;border-radius:26px;animation:splashin .7s cubic-bezier(.2,.8,.2,1) both}\n@keyframes splashin{from{opacity:0;transform:scale(.7)}to{opacity:1;transform:none}}\n@keyframes splashout{to{opacity:0;visibility:hidden}}\n@media (prefers-reduced-motion:reduce){#splash,#splash img,.row.cur,.in .row{animation:none!important}}\n</style>\n'
s = re.sub(r'env\(safe-area-inset-(top|bottom)\)', lambda m: f'max(env(safe-area-inset-{m.group(1)},0px),var(--safe-area-inset-{m.group(1)},0px))', s)
rep('/* storage */', '''/* native (Android / Capacitor) */
const CAP=window.Capacitor,NATIVE=!!(CAP&&CAP.isNativePlatform&&CAP.isNativePlatform()),HM=NATIVE?CAP.Plugins.HellMedia:null;
const nsrc=(t,cu)=>cu||!t.u?CAP.convertFileSrc(t.cu):CAP.convertFileSrc(t.u.split("/").map(encodeURIComponent).join("/"));
/* storage */''')
rep('async function pick(){', '''async function scanNative(silent){const pg=$("#prog");
try{const a=await HM.access({request:!silent});if(!a.granted){if(!silent)toast("Allow music access to scan your library");return}}catch(e){return}
if(!silent){pg.hidden=false;pg.textContent="Scanning music\\u2026"}
try{const r=await HM.scan({minSeconds:30}),old=new Map(T.map(t=>[t.id,t]));
T=r.tracks.map(x=>{const id=x.path||"ms:"+x.id,o=old.get(id);return{id,u:x.path||"",cu:x.uri,aid:x.albumId,title:x.title,artist:x.artist,album:x.album,genre:x.genre,dur:x.dur/1000,folder:x.folder,added:(x.added||0)*1000,cover:o&&o.cover}});
idx();DB.set("tracks",T);render(0);if(!silent)toast(T.length+" songs found");else pg.hidden=true;covers()}catch(e){toast("Scan failed")}}
async function covers(){const by=new Map();T.forEach(t=>{const k=t.aid||t.id;if(!by.has(k))by.set(k,[]);by.get(k).push(t)});
const todo=[...by.values()].filter(g=>!g.some(t=>t.cover));let n=0,i=0;
const w=async()=>{while(i<todo.length){const g=todo[i++];try{const r=await HM.art({uri:g[0].cu,albumId:g[0].aid||0});if(r.data){const b=await(await fetch("data:image/jpeg;base64,"+r.data)).blob();g.forEach(t=>t.cover=b);n++}}catch(e){}}};
await Promise.all([w(),w(),w()]);if(n){DB.set("tracks",T);cu.clear();render(0);npR()}}
async function pick(){if(NATIVE)return scanNative();''')
m = re.search(r'async function load\(\)\{.*?\n', s)
old_load = m.group(0)
assert 'const f=await file(t)' in old_load, "load() changed"
new_load = old_load.replace('try{const f=await file(t);if(url)URL.revokeObjectURL(url);url=URL.createObjectURL(f);A.src=url;await A.play()}',
  'try{if(NATIVE)A.src=nsrc(t);else{const f=await file(t);if(url)URL.revokeObjectURL(url);url=URL.createObjectURL(f);A.src=url}await A.play()}')
assert new_load != old_load, "load() play block not matched"
new_load = new_load.replace('if(!t)return;try{', 'if(!t)return;tried=0;try{', 1)
new_load = new_load.replace('catch(e){toast(', 'catch(e){if(!NATIVE)toast(', 1)
s = s.replace(old_load, 'let tried=0;A.onerror=()=>{const t=cur();if(NATIVE&&t&&t.cu&&!tried){tried=1;A.src=nsrc(t,1);A.play().catch(()=>{})}else if(t)toast("Can\'t play this file. Rescan your library.")};\n' + new_load, 1)
rep('if(!ac){try{ac=new AudioContext();an=ac.createAnalyser();an.fftSize=128;ac.createMediaElementSource(A).connect(an);an.connect(ac.destination)}catch(e){}}ac&&ac.resume();load()}', 'load()}\nfunction ensureAC(){if(!ac){try{ac=new AudioContext();an=ac.createAnalyser();an.fftSize=128;ac.createMediaElementSource(A).connect(an);an.connect(ac.destination)}catch(e){}}ac&&ac.resume()}')
rep('const c=$("#cv");if(!c||!an)return;', 'const c=$("#cv");if(!c)return;ensureAC();if(!an)return;')
rep('A.onplay=A.onpause=()=>{pillR();', 'A.onplay=A.onpause=()=>{nat();pillR();')
rep('function ms(t){', 'function nat(){const t=cur();if(NATIVE&&t)HM.nowPlaying({title:t.title,artist:t.artist,album:t.album,playing:!A.paused}).catch(()=>{})}\nfunction ms(t){')
rep('else if(a==="bk"){', 'else if(a==="bk"&&NATIVE){(async()=>{try{const P=CAP.Plugins,j=JSON.stringify({app:"HellDante",v:1,...U}),r=await P.Filesystem.writeFile({path:"helldante-backup.json",data:j,directory:"CACHE",encoding:"utf8"});await P.Share.share({title:"HellDante backup",url:r.uri})}catch(e){}})()}\nelse if(a==="bk"){')
i = s.index('pillR();render();')
j = s.index('serviceWorker', i)
k = s.rindex('if(', i, j)
boot = '''if(NATIVE){{const sp=document.createElement("div");sp.id="splash";sp.innerHTML='<img src="logo.svg" alt="">';document.body.appendChild(sp);setTimeout(()=>sp.remove(),1600);
document.addEventListener("click",e=>{const a=e.target.closest("[data-a]");if(a&&/^(play|pp|next|prev|fav|shuf|rep|playall|shufall)$/.test(a.dataset.a)&&navigator.vibrate)navigator.vibrate(8)},true)}
HM.addListener("action",e=>{if(e.action==="play")A.play();else if(e.action==="pause")A.pause();else if(e.action==="next")nxt();else if(e.action==="prev"){if(A.currentTime>3)A.currentTime=0;else nxt(-1)}});
CAP.Plugins.App.addListener("backButton",()=>{if($("#sheet").classList.contains("open"))unsheet();else if($("#np").classList.contains("open"))$("#np").classList.remove("open");else if(V.d||V.tab!=="home"){V={tab:V.d?V.tab:"home",d:null,q:""};render()}else CAP.Plugins.App.minimizeApp()});
scanNative(true)}
'''
seg = s[k:]
assert seg.startswith('if("serviceWorker"in navigator&&location.protocol.startsWith("http"))'), seg[:100]
s = s[:k] + boot + 'if(!NATIVE&&' + seg[3:]
assert "</head>" in s
s = s.replace("</head>", FX_CSS + "</head>", 1)
open(sys.argv[2], "w", encoding="utf-8").write(s)
print("patched OK")
