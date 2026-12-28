// The Eclipse music page (design: mockups-v2/ec-night-auto.html, approved 28 Dec). Shown while Eclipse is the chosen app in the dock, in every style.
// In the dock the page is dimmed and Lion's apps stand on the left; Right (Cover) or Down (the others) goes in, Back comes out.
// In the page: up/down = the albums in the viewer's own lists, last played first (01 = playing now), left/right = previous/next song, OK = play or pause,
// hold OK = the album's songs, up on 01 = Artists / Playlists / Search. Data and photos: Eclipse.java.
// Only songs Eclipse can start from outside are offered: playlists, favourites, library, the queue. Its history (recent::) and its search
// go through its own Tidal search, which answers 403 "Subscription required" (28 Dec 2026): history only sets the order here.
const EC_PKG = 'com.eclipse.android';
let EC = false;
const ec = { z:'main', i:0, ti:1, now:null, st:0, dur:0, pos:0, at:0, groups:[], pool:new Map(), list:null, info:{}, pic:'', ok:null, want:0, t:0, n:0 };
const ecCan = () => typeof A.ecOpen === 'function';

// ---- asking the TV side
const ecCbs = {};
const ecAsk = (fn, ...a) => new Promise(res => { const id = 'e' + (++ec.n); ecCbs[id] = res; setTimeout(() => { if (ecCbs[id]) { delete ecCbs[id]; res(null); } }, 45000); A[fn](id, ...a); });
window.onEcKids = window.onEcInfo = window.onEcAlbum = (id, v) => { const f = ecCbs[id]; delete ecCbs[id]; if (f) f(v); };
// some of Eclipse's lists answer empty the first time, while they load
async function ecKids(id, again){ let v = await ecAsk('ecKids', id); for (let k = 0; again && k < 3 && !(v && v.length); k++) { await new Promise(r => setTimeout(r, 700)); if (!EC) return []; v = await ecAsk('ecKids', id); } return v || []; }

const ecNorm = s => String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[([][^)\]]*[)\]]/g, '').replace(/[^\p{L}\p{N}]+/gu, '') || String(s || '');
const ecFirst = a => String(a || '').split(/\s*(?:,|;| & | feat\.? | ft\.? | x )\s*/i)[0] || a;
const ecName = s => String(s || '').replace(/\s+-\s+(single|ep)$/i, '').replace(/\s*[([](?:deluxe|expanded|remaster|bonus|explicit|feat|ft|with)[^)\]]*[)\]]/gi, '').trim() || s;
const ecAr = s => /[\u0600-\u06ff]/.test(s || '');
const ecKey1 = x => ecNorm(ecFirst(x.ar)) + '|' + ecNorm(ecName(x.al || x.t));
const ecMm = ms => { const s = Math.max(0, Math.floor(ms / 1000)); return Math.floor(s / 60) + ':' + pad(s % 60); };
const ecOn = () => ec.st === 3 || ec.st === 6 || ec.st === 8;
const ecPos = () => ec.pos + (ec.st === 3 ? performance.now() - ec.at : 0);

// ---- one automatic rule for every app icon: find the plate's colour, keep only the logo, one tone, same size
const ecMono = {};
async function ecLogo(src, S = 144, out = 112){
  const im = new Image(); await new Promise((y, n) => { im.onload = y; im.onerror = n; im.src = src; });
  const c = document.createElement('canvas'); c.width = c.height = S; const x = c.getContext('2d', { willReadFrequently:true }); x.drawImage(im, 0, 0, S, S);
  const d=x.getImageData(0,0,S,S), p=d.data; let op=0; for(let i=3;i<p.length;i+=4) if(p[i]>200) op++;
  const m=new Float32Array(S*S);
  if(op/(S*S)<.42){ for(let i=0;i<S*S;i++) m[i]=p[i*4+3]/255; }            // already a bare logo
  else {
    // the plate colour, as a flat gradient fitted to the opaque pixels nearest the edge (two passes, so a logo touching the edge is ignored)
    const E=[]; for(let a=0;a<360;a+=1.5){ const ca=Math.cos(a*Math.PI/180), sa=Math.sin(a*Math.PI/180); let hit=0;
      for(let r=S*.72;r>S*.25;r-=1){ const X=Math.round(S/2+ca*r),Y=Math.round(S/2+sa*r); if(X<0||Y<0||X>=S||Y>=S) continue; if(p[(Y*S+X)*4+3]>240){ if(++hit>=5){ const o=(Y*S+X)*4; E.push([X/S-.5,Y/S-.5,p[o],p[o+1],p[o+2]]); if(hit>7) break; } } } }
    const fit=L=>[2,3,4].map(k=>{ let n=0,sx=0,sy=0,sv=0,xx=0,yy=0,xy=0,xv=0,yv=0; for(const e of L){n++;sx+=e[0];sy+=e[1];sv+=e[k];xx+=e[0]*e[0];yy+=e[1]*e[1];xy+=e[0]*e[1];xv+=e[0]*e[k];yv+=e[1]*e[k]}
      const mx=sx/n,my=sy/n,mv=sv/n,a=xx/n-mx*mx,b=xy/n-mx*my,g=yy/n-my*my,u=xv/n-mx*mv,w=yv/n-my*mv,D=a*g-b*b||1e-6,A=(u*g-w*b)/D,B=(w*a-u*b)/D; return [A,B,mv-A*mx-B*my]; });
    const at=(F,X,Y)=>F.map(f=>f[0]*X+f[1]*Y+f[2]), dist=(q,r,g,b)=>Math.hypot(q[0]-r,q[1]-g,q[2]-b);
    const med=k=>E.map(e=>e[k]).sort((a,b)=>a-b)[E.length>>1], M=[med(2),med(3),med(4)];
    let L=E.filter(e=>dist(M,e[2],e[3],e[4])<90); if(L.length<20) L=E; let F=fit(L); L=L.filter(e=>dist(at(F,e[0],e[1]),e[2],e[3],e[4])<40); if(L.length>=20) F=fit(L);
    let mx=0; const D=new Float32Array(S*S); for(let i=0;i<S*S;i++){ const X=i%S,Y=i/S|0,o=i*4; D[i]=dist(at(F,X/S-.5,Y/S-.5),p[o],p[o+1],p[o+2])*(p[o+3]>240?1:0); }
    const so=[...D].sort((a,b)=>a-b); mx=Math.max(60,so[Math.floor(S*S*.985)]);
    for(let i=0;i<S*S;i++){ const t=Math.min(1,Math.max(0,(D[i]/mx-.2)/.45)); m[i]=t*t*(3-2*t); }
    for(let i=0;i<S*S;i++){ const X=i%S,Y=i/S|0; let near=0; for(const[a,b]of[[4,0],[-4,0],[0,4],[0,-4]]){const U=X+a,V=Y+b; if(U>=0&&V>=0&&U<S&&V<S&&p[(V*S+U)*4+3]<200) near=1;} if(near) m[i]=0; }  // no plate outline
  }
  { // leftovers of the plate: pieces that touch the outer rim, unless they are the logo itself
    const id=new Int32Array(S*S), info=[null]; for(let i=0;i<S*S;i++) if(m[i]>.06&&!id[i]){ const n=info.length, st=[i]; let c=0,rim=0; id[i]=n; while(st.length){ const j=st.pop(),X=j%S,Y=j/S|0; c+=m[j]; if(X<7||Y<7||X>=S-7||Y>=S-7) rim++; for(const[a,b]of[[1,0],[-1,0],[0,1],[0,-1]]){const U=X+a,V=Y+b,k=V*S+U; if(U>=0&&V>=0&&U<S&&V<S&&!id[k]&&m[k]>.06){id[k]=n;st.push(k)}} } info.push([c,rim]); }
    const T=info.reduce((q,e)=>q+(e?e[0]:0),0), bad=info.map(e=>e&&((e[1]>3&&e[0]<T*.45)||e[0]<T*.004)); for(let i=0;i<S*S;i++) if(id[i]&&bad[id[i]]) m[i]=0;
  }
  let x0=S,y0=S,x1=0,y1=0,sum=0; for(let i=0;i<S*S;i++) if(m[i]>.35){const X=i%S,Y=i/S|0; x0=Math.min(x0,X);x1=Math.max(x1,X);y0=Math.min(y0,Y);y1=Math.max(y1,Y);sum++}
  for(let i=0;i<S*S;i++){ p[i*4]=p[i*4+1]=p[i*4+2]=255; p[i*4+3]=m[i]*255; } x.putImageData(d,0,0);
  const w=x1-x0+1,h=y1-y0+1,k=Math.min(out/w,out/h,Math.sqrt(out*out*.62/(w*h))); const q=document.createElement('canvas'); q.width=q.height=out; const y=q.getContext('2d'); y.imageSmoothingQuality='high'; y.drawImage(c,x0,y0,w,h,(out-w*k)/2,(out-h*k)/2,w*k,h*k);
  return q.toDataURL();
}
const EC_SET = '<svg viewBox="0 0 24 24"><path d="M4 8h9M17.5 8H20M4 16h2.5M11 16h9"/><circle cx="15.2" cy="8" r="2.2"/><circle cx="8.8" cy="16" r="2.2"/></svg>', EC_LIST = '<svg viewBox="0 0 24 24"><path d="M6.5 4h11v16L12 15.8 6.5 20z"/></svg>';
async function ecIcons(){
  let kept = {}; try { kept = JSON.parse(localStorage.getItem('ecMono1') || '{}') || {}; } catch(e) {}
  const sig = a => a.icon.length + '.' + slHash(a.icon.slice(-400));
  for (const a of apps) if (a.icon && !(a.pkg in ecMono) && kept[a.pkg] && kept[a.pkg][0] === sig(a)) ecMono[a.pkg] = kept[a.pkg][1];   // made before: there at once after a restart
  for (const a of apps) if (a.icon && !(a.pkg in ecMono)) { ecMono[a.pkg] = ''; try { kept[a.pkg] = [sig(a), ecMono[a.pkg] = await ecLogo(a.icon)]; try { localStorage.setItem('ecMono1', JSON.stringify(kept)); } catch(e) {} } catch(e) { A.log('ec logo ' + a.pkg + ' ' + e); } await new Promise(r => setTimeout(r, 30)); }
}
function ecRail(){
  const L = [...apps.map(a => [a.label, a.virtual ? EC_LIST : ecMono[a.pkg] ? `<u style="-webkit-mask-image:url(${ecMono[a.pkg]});mask-image:url(${ecMono[a.pkg]})"></u>` : '', a.pkg]), ['Settings', EC_SET, '']];
  const n = L.length - 1, g = Math.min(93, 600 / Math.max(1, n - 1)), t = 508 - (n - 1) * g / 2;
  $('ecRail').innerHTML = L.map((a, j) => `<i class="${a[2] === EC_PKG ? 'on' : ''}" style="top:${j < n ? t + j * g : 949}px">${a[1]}<b>${esc(a[0])}</b></i>`).join('');
}

function ecBuild(){
  if ($('ec')) return;
  $('stage').insertAdjacentHTML('beforeend', `<div id="ec"><div id="ecPh"></div>
  <div class="a" id="ecSh"></div><div class="a" id="ecRail"></div><div class="a" id="ecTile"><img src="lion.png" alt=""></div>
  <div id="ecMn"><span class="t" style="left:249px">Eclipse.</span><span style="left:415px">Artists</span><span style="left:539px">Playlists</span><span style="left:1840px"><svg viewBox="0 0 24 24"><circle cx="10.5" cy="10.5" r="6.500"/><path d="m15.500 15.500 5 5"/></svg></span></div><div class="a nm" id="ecClk"></div>
  <div class="a" id="ecTx"><div id="ecAr"></div><div id="ecAl"></div><div id="ecDs"></div><div id="ecSe">See full album<small>hold OK</small></div></div>
  <div class="a" id="ecLs"><div class="a" id="ecLh"></div><div class="a" id="ecLv"><div id="ecLr"></div></div></div>
  <div id="ecPl"><div class="a" id="ecPb"></div><div class="a" id="ecSg"></div><div class="a nm" id="ecT0"></div><div class="a" id="ecSm"></div><div class="a" id="ecLn"><i></i></div><div class="a nm" id="ecT1"></div></div>
  <div id="ecPg"><div class="a rt nm" style="top:388px"></div><div class="a br"><i></i></div><div class="a rt nm" style="top:668px"></div><svg class="a" viewBox="0 0 22 22" style="top:931px"><path d="m4 14 7-7 7 7"/></svg><svg class="a" viewBox="0 0 22 22" style="top:1002px"><path d="m4 8 7 7 7-7"/></svg></div></div>`.replace(/\.500/g, '.5'));
}

function ecToggle(on){
  if (EC === on) return;
  EC = on; if (on) ecBuild();
  $('stage').classList.toggle('ec', on);
  clearInterval(ec.t);
  if (!on) { ec.z = 'main'; ec.list = null; $('ec').classList.remove('list'); A.ecClose(); return; }
  clearTimeout(timer);
  ec.i = 0; ec.z = 'main'; ec.t = setInterval(ecTick, 1000);
  ecRail(); ecIcons().then(() => { if (EC) { ecRail(); ecFocus(); } });
  ecTick(); ecShow(true); A.ecOpen();
}
// answers from the TV: connected (or not), and what is playing
window.onEcReady = async ok => {
  ec.ok = ok; if (!EC) return;
  if (!ok) { ecShow(true); return; }
  ecLoad();
};
const ecSame = x => ecNorm(x.t) + '|' + ecNorm(ecFirst(x.ar));
let ecLoads = 0;
async function ecLoad(){
  const me = ++ecLoads, [rec, pl, f, lib, q] = await Promise.all([ecKids('[recently_played]', true), ecKids('[playlists]', true), ecKids('[favorites]'), ecKids('[lib_songs]'), ecKids('[queue]')]);
  const pls = await Promise.all(pl.slice(0, 20).map(p => ecKids(p.id)));
  if (!EC || me !== ecLoads) return;
  const cur = ecCur(), key = cur && ecKey1(cur), pool = new Map();
  for (const x of [...pls.flat(), ...f, ...lib, ...q]) if (x.play && x.t && x.ar && !pool.has(ecSame(x))) pool.set(ecSame(x), x);
  const rank = new Map(); rec.forEach((x, i) => { const k = ecKey1(x); if (!rank.has(k)) rank.set(k, i); });
  const at = g => rank.has(ecKey1(g.songs[0])) ? rank.get(ecKey1(g.songs[0])) : 999;
  ec.pool = pool; ec.far = !pool.size;                       // nothing of their own yet: show the history, OK opens Eclipse
  ec.groups = (pool.size ? ecGroup([...pool.values()]).sort((a, b) => at(a) - at(b)) : ecGroup(rec)).slice(0, 40);
  if (ec.i > 0) ec.i = Math.max(0, ecList().findIndex(e => ecKey1(e.songs[e.s]) === key));
  ecShow();
}
// queue ids are places in the queue: look the song up again before playing it
async function ecStart(x){ let id = x.id; if (/^queue::/.test(id)) { const y = (await ecKids('[queue]')).find(y => ecSame(y) === ecSame(x)); if (y) id = y.id; } A.ecPlay(id); }
window.onEcNow = o => {
  if (ec.want) { if (o.t && ecNorm(o.t) === ec.want.old && ec.want.old !== ec.want.t && Date.now() - ec.want.at < 11000) return; clearTimeout(ec.want.to); ec.want = 0; }   // a song was just chosen here: ignore the old one's last words
  const k = x => x ? x.t + '|' + x.ar : '', was = k(ec.now), n = ecList().length, key = ecCur() && ecKey1(ecCur());
  ec.ok = true; ec.st = o.st; ec.pos = o.pos || 0; ec.at = performance.now(); ec.dur = o.dur || 0;
  ec.now = o.t ? { t:o.t, ar:o.ar || '', al:o.al || '' } : null;
  if (!EC) return;
  if (ec.now && was !== k(ec.now) && ec.pool.size && !ec.pool.has(ecSame(ec.now))) { clearTimeout(ec.re); ec.re = setTimeout(() => { if (EC) ecLoad(); }, 1500); }   // a new queue was started in Eclipse
  if (was !== k(ec.now) || n !== ecList().length) {
    if (ec.i > 0) { const j = ecList().findIndex(e => ecKey1(e.songs[e.s]) === key); ec.i = j < 0 ? Math.min(ec.i, ecList().length - 1) : j; }   // stay on the page being looked at
    ecShow();
  } else ecSong();
};
function ecGroup(l){
  const m = new Map();
  for (const x of l) { if (!x.play || !x.t) continue; const k = ecKey1(x); if (!m.has(k)) m.set(k, { songs:[], s:0 }); const g = m.get(k); if (!g.songs.some(y => ecNorm(y.t) === ecNorm(x.t))) g.songs.push(x); }
  return [...m.values()];
}
// 01 = playing now, then the rest
function ecList(){ const n = ec.now && { now:true, songs:[ec.now], s:0 }, k = n && ecKey1(ec.now); return n ? [n, ...ec.groups.filter(g => ecKey1(g.songs[0]) !== k)] : ec.groups; }
const ecCur = () => { const e = ecList()[ec.i]; return e && e.songs[e.s]; };

// ---- the photo and the album's details: asked once per album, the neighbours fetched ahead
function ecInfo(x){
  const k = ecKey1(x); let r = ec.info[k];
  if (!r) { r = ec.info[k] = { v:null }; r.p = ecAsk('ecInfo', x.t, x.ar || '', x.al || '').then(v => { if (!v) { delete ec.info[k]; return null; } r.v = v; return v; }); }
  return r;
}
function ecPic(u){
  if (ec.pic === u) return; ec.pic = u;
  [...$('ecPh').children].forEach(o => { o.classList.add('out'); setTimeout(() => o.remove(), 260); });
  if (!u) return;
  const im = new Image(); im.onload = () => { if (ec.pic !== u || !EC) return; const d = document.createElement('div'); d.style.backgroundImage = `url("${u}")`; $('ecPh').append(d); }; im.src = u;
}
let ecPicT = 0;
function ecPhotoOf(x, wait){
  clearTimeout(ecPicT); if (!x) { ecPic(''); return; }
  const r = ecInfo(x), k = ecKey1(x); if (r.v) { ecPic(r.v.img || ''); return; }
  ecPicT = setTimeout(() => { const y = ec.list ? null : ecCur(); if (ec.list || (y && ecKey1(y) === k)) ecPic(''); }, 500);
  r.p.then(v => { clearTimeout(ecPicT); const y = ec.list ? ecRowX() : ecCur(); if (EC && v && y && ecKey1(y) === k) { ecPic(v.img || ''); if (!ec.list) ecText(); } });
}
const ecText = () => {
  const e = ecList()[ec.i], x = ecCur(), set = (id, v) => { const el = $(id); if (el.dataset.v !== v) { el.dataset.v = v; el.innerHTML = `<bdi>${esc(v)}</bdi>`; el.className = ecAr(v) ? 'ar' : ''; return true; } };
  $('ec').classList.toggle('none', !x);
  if (!x) {
    set('ecAr', 'Eclipse'); set('ecAl', ec.ok === null ? 'One moment' : ec.ok ? 'Nothing played yet' : 'Open Eclipse'); ecFit();
    $('ecDs').textContent = ec.ok === null ? '' : ec.ok ? 'Press OK to open Eclipse and play a song. It will show up here.' : 'Eclipse isn’t answering. Press OK to open it, then come back.'; $('ecSe').className = 'no'; return;
  }
  const v = ecInfo(x).v; set('ecAr', x.ar); if (set('ecAl', ecName(x.al || (v && v.al) || x.t))) ecFit();
  $('ecDs').innerHTML = v && v.year ? `${esc(v.kind)}, ${esc(v.year)}` + (v.n > 1 ? `<br>${v.n} songs` : '') : '';
  $('ecSe').className = v && v.col && v.n > 1 && ecMine(x).length > 1 ? '' : 'no';
};
const ecMine = x => { const k = ecKey1(x), g = ec.groups.find(g => ecKey1(g.songs[0]) === k); return g && !ec.far ? g.songs : []; };   // the viewer's songs from that album
// the title: as big as it fits in two lines
function ecFit(){ const el = $('ecAl'); let f = 104; const ar = el.classList.contains('ar'); el.style.fontSize = f + 'px'; while (f > 56 && (el.scrollHeight > f * (ar ? 3.2 : 2.3) || el.scrollWidth > el.clientWidth + 1)) { f -= 6; el.style.fontSize = f + 'px'; } }
const EC_IC = { play:'<svg viewBox="0 0 24 24"><path d="M7 3.5v17l13-8.5z"/></svg>', pause:'<svg viewBox="0 0 24 24"><path d="M6 4h4v16H6zM14 4h4v16h-4z"/></svg>' };
function ecPut(id, v, html){ const el = $(id); if (el.dataset.v !== v) { el.dataset.v = v; if (html) el.innerHTML = v; else el.textContent = v; } }
function ecSong(){
  const e = ec.list ? (ec.now ? { now:true, songs:[ec.now], s:0 } : null) : ecList()[ec.i];
  if (!e) return; const x = e.songs[e.s];
  $('ec').classList.toggle('old', !e.now);
  ecPut('ecPb', e.now && ecOn() ? EC_IC.pause : EC_IC.play, true); ecPut('ecSg', `<bdi>${esc(x.t)}</bdi>`, true);
  if (e.now) { const p = Math.min(ecPos(), ec.dur || 1e12); ecPut('ecT0', ecMm(p)); ecPut('ecT1', ec.dur ? ecMm(ec.dur) : ''); $('ecLn').firstChild.style.transform = `scaleX(${ec.dur ? Math.min(1, p / ec.dur).toFixed(4) : 0})`; }
  else ecPut('ecSm', ec.far ? 'Press OK to open Eclipse' : (e.songs.length > 1 ? `${e.s + 1} of ${e.songs.length}  ·  ` : '') + 'OK to play');
}
function ecTick(){ const n = new Date(); ecPut('ecClk', pad(n.getHours()) + ':' + pad(n.getMinutes())); if (EC && ec.now && (ec.st === 3)) ecSong(); }
function ecShow(){
  if (!EC) return;
  const L = ecList(), n = L.length; ec.i = Math.max(0, Math.min(ec.i, n - 1));
  if (!ec.list) { ecText(); ecPhotoOf(ecCur()); }
  ecSong();
  const pg = $('ecPg').children, b = pg[1].firstChild, bh = Math.max(12, Math.min(184, 184 / Math.max(1, n) * 1.6));
  pg[0].textContent = pad(ec.i + 1); pg[2].textContent = pad(n); b.style.height = bh + 'px'; b.style.top = (n > 1 ? (184 - bh) * ec.i / (n - 1) : 0) + 'px';
  pg[3].classList.toggle('off', ec.i === 0); pg[4].classList.toggle('off', ec.i >= n - 1);
  clearTimeout(ec.pre); ec.pre = setTimeout(() => { if (!EC || ec.list) return; for (const j of [ec.i + 1, ec.i - 1, ec.i + 2]) { const g = ecList()[j]; if (g) ecInfo(g.songs[g.s]).p.then(v => { if (v && v.img) new Image().src = v.img; }); } }, 600);
}
function ecFocus(){
  let l = ec.list; while (l && l.back) l = l.back;            // inside Artists or Playlists, its name stays lit at the top
  const top = zone !== 'apps' && (ec.z === 'top' || !!(l && l.top)), c = $('ec').classList; c.toggle('menu', zone === 'apps'); c.toggle('top', top);
  [...$('ecRail').children].forEach((el, j) => el.classList.toggle('f', zone === 'apps' && j === ai));
  [...$('ecMn').children].forEach((el, j) => el.classList.toggle('on', top && j === ec.ti));
}

// ---- playing
function ecWant(x, how){
  if (ec.want) clearTimeout(ec.want.to);
  const old = ec.now ? ecNorm(ec.now.t) : '';
  ec.now = { t:x.t, ar:x.ar || '', al:x.al || '' }; ec.st = 6; ec.pos = 0; ec.at = performance.now(); ec.dur = 0; ec.i = 0;
  ec.want = { t:ecNorm(x.t), old, at:Date.now(), to:setTimeout(() => { ec.want = 0; if (EC) { toast('Eclipse couldn’t play that one'); A.ecOpen(); } }, 12000) };
  how(); ecLsClose(); ecShow();
}
function ecPlayPause(){ if (ecOn()) { A.ecCmd('pause'); ec.pos = ecPos(); ec.st = 2; } else { A.ecCmd('play'); ec.at = performance.now(); ec.st = 6; } ecSong(); }
const ecOpenApp = () => { if (!A.launch(EC_PKG)) toast(`Couldn't open Eclipse`); };

// ---- lists (Artists, Playlists, an album's songs): big names in the left column, the photo follows
const ecRowX = () => { const l = ec.list, r = l && l.rows[l.i]; return r && r.x; };
function ecLs(title, rows, back){ ec.list = { title, rows, i:0, back:back || null }; ec.z = 'list'; $('ec').classList.add('list'); ecLsDraw(); ecSong(); }
function ecLsDraw(){
  const l = ec.list, h = $('ecLh'); h.innerHTML = `<bdi>${esc(l.title)}</bdi>`; h.className = 'a' + (ecAr(l.title) ? ' ar' : '');
  $('ecLr').innerHTML = l.rows.map(r => `<div${r.no ? ' class="no"' : ''}><b><bdi>${esc(r.t)}</bdi></b><small><bdi>${esc(r.s || '')}</bdi></small></div>`).join(''); ecLsMove();
}
let ecLsT = 0;
function ecLsMove(){
  const l = ec.list, top = Math.max(0, Math.min(l.i - 3, l.rows.length - 8));
  [...$('ecLr').children].forEach((el, j) => el.classList.toggle('on', j === l.i)); $('ecLr').style.transform = `translateY(${-top * 80}px)`;
  clearTimeout(ecLsT); ecLsT = setTimeout(() => { if (EC && ec.list === l) { const x = ecRowX(); if (x) ecPhotoOf(x); } }, 250);
}
function ecLsClose(){ if (!ec.list) return; ec.list = null; ec.z = 'main'; $('ec').classList.remove('list'); }
function ecLsBack(){ const l = ec.list; if (l.back) { ec.list = l.back; ecLsDraw(); return; } ecLsClose(); ec.z = l.top ? 'top' : 'main'; ecShow(); }
const ecSongRows = l => l.filter(x => x.play).map(x => ({ t:x.t, s:[x.ar, ecName(x.al)].filter(Boolean).join('  ·  '), x:x.ar ? x : null, act:() => x.ar ? ecWant(x, () => ecStart(x)) : ecRadio(x) }));
// a radio station has no song yet: its first one arrives with the next update
function ecRadio(x){ A.ecPlay(x.id); toast('Starting ' + x.t); ecLsClose(); ec.i = 0; ecShow(); }
async function ecFolder(title, id, again){
  const from = ec.list, l = await ecKids(id, again); if (!EC || ec.list !== from) return;
  if (!l.length) { toast('Nothing here yet'); return; }
  ecLs(title, l.some(x => x.open && !x.play) ? l.map(x => ({ t:x.t, s:x.ar, act:() => ecFolder(x.t, x.id) })) : ecSongRows(l), from);
}
let ecBusy = false;
async function ecTop(){
  if (ec.ti === 0 || ec.ti === 3) { ecOpenApp(); return; }   // Eclipse's own search has the keyboard and the whole catalogue
  if (ecBusy) return; ecBusy = true;
  try {
    if (ec.ti === 1) {
      const m = new Map(); for (const x of ec.pool.values()) { const a = ecFirst(x.ar), k = ecNorm(a); if (!m.has(k)) m.set(k, { a, l:[] }); const g = m.get(k); if (!g.l.some(y => ecNorm(y.t) === ecNorm(x.t))) g.l.push(x); }
      if (!EC || ec.z !== 'top') return; if (!m.size) { toast('Nothing here yet'); return; }
      ecLs('Artists', [...m.values()].map(g => ({ t:g.a, s:g.l.length + (g.l.length > 1 ? ' songs' : ' song'), x:g.l[0], act:() => ecLs(g.a, ecSongRows(g.l), ec.list) })));
    } else {
      const [q, f, p] = await Promise.all([ecKids('[queue]'), ecKids('[favorites]'), ecKids('[playlists]')]); if (!EC || ec.z !== 'top') return;
      const n = l => l.length + (l.length > 1 ? ' songs' : ' song'), rows = p.map(x => ({ t:x.t, s:x.ar, act:() => ecFolder(x.t, x.id) }));
      if (f.length) rows.push({ t:'Favourites', s:n(f), x:f[0], act:() => ecLs('Favourites', ecSongRows(f), ec.list) });
      if (q.length) rows.push({ t:'Up next', s:n(q), act:() => ecLs('Up next', ecSongRows(q), ec.list) });
      rows.push({ t:'Radio', s:'Stations by genre, mood and decade', act:() => ecFolder('Radio', '[radio]') });
      ecLs('Playlists', rows);
    }
    ec.list.top = true; ecFocus();
  } finally { ecBusy = false; }
}
async function ecAlbum(){
  const x = ecCur(), v = x && ecInfo(x).v; if (!v || !v.col || v.n < 2 || ecMine(x).length < 2 || ecBusy) return; ecBusy = true;
  try {
    const l = await ecAsk('ecAlbum', v.col); if (!EC || ec.list || zone === 'apps') return; if (!l || !l.length) { toast('Couldn’t get the song list'); return; }
    const mine = ecMine(x);
    ecLs(ecName(v.al || x.al), l.map(s => { const y = mine.find(y => ecNorm(y.t) === ecNorm(s.t)); return { t:s.t, s:ecMm(s.s * 1000), x, no:!y, act:() => y ? ecWant(y, () => ecStart(y)) : toast('Not in your Eclipse lists yet · Add it to a playlist or your library in Eclipse, then it plays from here', 6000) }; }));
    const j = l.findIndex(s => ecNorm(s.t) === ecNorm(x.t)); if (j > 0) { ec.list.i = j; ecLsMove(); }
  } finally { ecBusy = false; }
}

// ---- the remote. In the dock: true = handled here, else the style's own keys (up/down or left/right = other apps, OK = open the app)
function ecDock(k){
  if (apps[ai] && apps[ai].pkg !== EC_PKG) return false;
  if (k === (COVER ? 'right' : 'down')) { zone = 'hero'; ec.z = 'main'; return true; }
  if (k === 'play') { if (ec.now) ecPlayPause(); return true; }
  return false;
}
function ecKey(k){
  const L = ecList(), e = L[ec.i];
  if (k === 'play') { if (ec.now) ecPlayPause(); return; }
  if (ec.z === 'list') {
    const l = ec.list;
    if (k === 'back' || k === 'left') ecLsBack();
    else if (k === 'up' && l.i > 0) { l.i--; ecLsMove(); } else if (k === 'down' && l.i < l.rows.length - 1) { l.i++; ecLsMove(); }
    else if (k === 'ok' || k === 'hold' || k === 'right') { const r = l.rows[l.i]; if (r && (k !== 'right' || !r.x)) r.act(); }
    return;
  }
  if (ec.z === 'top') {
    if (k === 'back' || k === 'down') ec.z = 'main'; else if (k === 'left' && ec.ti > 0) ec.ti--; else if (k === 'right' && ec.ti < 3) ec.ti++; else if (k === 'ok' || k === 'hold') ecTop();
    return;
  }
  if (k === 'back') zone = 'apps';
  else if (k === 'up') { if (ec.i > 0) { ec.i--; ecShow(); } else { ec.z = 'top'; ec.ti = 1; } }
  else if (k === 'down') { if (ec.i < L.length - 1) { ec.i++; ecShow(); } }
  else if (k === 'left' || k === 'right') {
    if (!e) return; const d = k === 'right' ? 1 : -1;
    if (e.now) A.ecCmd(d > 0 ? 'next' : 'prev'); else if (e.songs[e.s + d]) { e.s += d; ecSong(); }
  }
  else if (k === 'hold') ecAlbum();
  else if (k === 'ok') { if (!e) ecOpenApp(); else if (e.now) ecPlayPause(); else if (ec.far) ecOpenApp(); else { const x = e.songs[e.s]; ecWant(x, () => ecStart(x)); } }
}
setTimeout(() => { if (ecCan() && apps.some(a => a.pkg === EC_PKG)) ecIcons(); }, 9000);   // the logos ready before the first visit
