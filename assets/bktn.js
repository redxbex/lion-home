// Tonight (31 Dec, mockups-v2/blocks/m1-tonight.html, "one at a time"): in Blocks the home page is about films and series. The grey panel lists the kinds of
// the evening (Carry on, New episodes, For tonight, Your list, Football) in place of the apps; the apps live in a column that slides in from the left when
// wanted (Left or Back from that list, or Up on any other app's page) and pushes the page aside. Every film and episode also says when it would end if
// started now. Runs after blocks.js and bkpages.js and changes their grey panel, their focus and their black block.
const tn = { from:null, fresh:false, dock:false, go:null, dk:'', sw:0, pz:'', last:{}, home:'', list:'' };   // last: the title you were on in each kind (by name)
const tnGrp = x => x.ne ? 'n' : x.cont ? 'c' : 'm';
const TN_RANK = { c:0, n:1, m:2 };
// the home list in the order of the kinds; inside For tonight, what fits the viewer's taste first and what they have already seen last
function tnOrder(l){
  let seen = new Set(); try { seen = cgSeen(); } catch(e) {}
  const gw = {}; for (const v of Object.values((typeof taste === 'object' && taste.w) || {})) for (const g of v.g || []) gw[g] = (gw[g] || 0) + 1;
  const sc = x => tnGrp(x) !== 'm' ? 0 : (seen.has(x.imdb) ? -1000 : 0) + (x.genres || []).reduce((s, g) => s + (gw[g] || 0), 0);
  return l.map((x, i) => [x, i, sc(x)]).sort((a, b) => TN_RANK[tnGrp(a[0])] - TN_RANK[tnGrp(b[0])] || b[2] - a[2] || a[1] - b[1]).map(a => a[0]);
}
const tnMdApp = () => apps.find(a => isMdApp(a.pkg));
const tnReal = x => x && x.type !== 'appscreen' && !x.note;
function tnKinds(){
  const K = [];
  for (const [g, n] of [['c', 'Carry on'], ['n', 'New episodes'], ['m', 'For tonight']]) { const c = homeItems.filter(x => tnReal(x) && tnGrp(x) === g).length; if (c) K.push({ g, n, c }); }
  if (apps.some(a => a.pkg === MYL)) K.push({ g:'l', n:'Your list', c:mlItems().length });
  if (tnMdApp()) K.push({ g:'f', n:'Football', c:'' });
  return K;
}
// the pages that belong to Tonight: home, Your list and the football page
const tnOn = () => BLK && !EC && (MD || TD || heroPkg === MYL || !heroPkg || heroPkg === NUVIO || Date.now() - tn.sw < 2000);
function tnCur(){ if (MD || TD) return 'f'; if (heroPkg === MYL) return 'l'; const x = items[ntPeekI()]; return tnReal(x) ? tnGrp(x) : ''; }
// changing kind: the page fades out, changes behind the fade, and fades in as soon as the new one is drawn (it used to cut at once); the grey panel stays and glides.
// Football (or any other app's page) goes through dockFocus, which waits 350 ms before it draws: that starts at the key press, so the wait runs under the fade-out
function tnGoKind(g){
  const el = $('bk'); if (!el || isLite()) return tnGoKindNow(g);
  const slow = g === 'f' || g === 'l' || MD || TD || (heroPkg && heroPkg !== NUVIO);
  tn.kp = g; clearTimeout(tn.kt); clearTimeout(tn.ki); tn.kw = 0; tn.k0 = Date.now();
  el.classList.add('kx');
  const go = () => { tn.kp = null; tn.kw = bk.at || '-'; tnGoKindNow(g); tn.ki = setTimeout(tnKindIn, 1500); };   // 1500: in case nothing new is drawn
  if (slow) go(); else tn.kt = setTimeout(go, 190);
}
function tnKindIn(){ clearTimeout(tn.ki); tn.kw = 0; const el = $('bk'); if (el) el.classList.remove('kx'); }
function tnGoKindNow(g){
  tn.sw = Date.now();   // leaving the football page drops it at once, before home is back: not a moment for the apps column
  if (g === 'l' || g === 'f') { const k = apps.findIndex(a => g === 'l' ? a.pkg === MYL : isMdApp(a.pkg)); if (k >= 0) { ai = k; dockFocus(); } return; }
  const was = homeItems.findIndex(x => x.name === tn.last[g] && tnReal(x) && tnGrp(x) === g);   // back where you were in that kind
  const i = was >= 0 ? was : homeItems.findIndex(x => tnReal(x) && tnGrp(x) === g); if (i < 0) return;
  if (heroPkg && heroPkg !== NUVIO || MD || TD) { tn.go = i; const n = apps.findIndex(a => a.pkg === NUVIO); if (n >= 0) { ai = n; dockFocus(); } else showHero(homeItems, ''); }
  else ntGo(i);
}

// ---- "Ends 21:58": from what is left of a started episode, else from the running time
const tnMin = r => { const s = String(r || ''), H = /(\d+)\s*h/.exec(s), M = /(\d+)\s*m/.exec(s); if (H || M) return (H ? +H[1] * 60 : 0) + (M ? +M[1] : 0); const n = parseInt(s, 10); return n > 0 && n < 400 ? n : 0; };
const tnHm = t => { const d = new Date(t); return pad(d.getHours()) + ':' + pad(d.getMinutes()); };
const tnLen = m => m >= 60 ? `${Math.floor(m / 60)}h ${pad(m % 60)}m` : m + ' min';
function tnEnd(it){
  if (!it || it.type === 'clip' || it.note || it.type === 'appscreen' || it.match) return null;
  const run = tnMin(it.runtime) || it.rt || 0, bd = it.cont ? String(it.cont.badge || '') : '', m = /^(\d+)m left/.exec(bd), s = /^\d+s left/.test(bd);
  const left = m ? +m[1] : s ? 1 : run; if (!left) return null;
  const now = Date.now(), end = now + left * 6e4, late = new Date(end).getDate() !== new Date(now).getDate() && new Date(end).getHours() < 6;
  let b = '';
  if (it.type === 'series' && (m || s) && run && it.se) b = `Then E${it.se.e + 1} would end at ${tnHm(end + run * 6e4)}`;
  else if (it.type === 'series' && run) b = `${neSEof(it)}${tnLen(run)}`;
  else if (run) b = tnLen(run) + (late ? ', past midnight' : '');
  return { a:'Ends ' + tnHm(end), b };
}
const neSEof = it => { const x = it.ne ? (it.ne.list ? it.ne.last : it.ne.next) : null; return x ? `S${x.s} E${x.e}, ` : ''; };
function tnEndDraw(){
  const v = bk.v, q = $('bkIn'), el = $('bkEn'); if (!q || !el) return;
  const e = v && v.it && !EC && !MD && !TD ? tnEnd(v.it) : null;
  q.classList.toggle('en', !!e); q.classList.toggle('en1', !!e && bkG(Math.max(0, bk.i)).in[3] < 360); if (!e) return;
  const h = `<b>${e.a}</b>${e.b ? `<span>${esc(e.b)}</span>` : ''}`; if (el.dataset.h !== h) { el.dataset.h = h; el.innerHTML = h; }
  const g = bkG(Math.max(0, bk.i)), lim = g.in[2] < 500 ? (g.in[3] > 500 ? 210 : 115) : 155;
  q.children[0].textContent = bkCut(bkPl(v.ds), Math.round(lim * (g.in[3] > 500 ? .7 : .42)));
}

// ---- the grey panel: "Tonight" and its kinds, or the name of the app on other pages; "‹ Apps" at its foot
function tnDay(){
  const d = new Date(), s = d.toLocaleDateString('en-GB', { weekday:'long', day:'numeric', month:'short' }), m = 24 * 60 - d.getHours() * 60 - d.getMinutes();
  return d.getHours() >= 17 ? `${s} · ${m >= 60 ? Math.floor(m / 60) + 'h ' + (m % 60) + 'm' : m + ' min'} till midnight` : s;
}
const B_BUILD = bkBuild;
bkBuild = function(){
  if ($('bk')) return; B_BUILD();
  $('bkPn').insertAdjacentHTML('beforeend', '<div id="bkHd"><b></b><span></span></div><div id="bkTb"></div>');
  $('bkIn').insertAdjacentHTML('beforeend', '<div id="bkEn"></div>');
  $('bk').insertAdjacentHTML('beforeend', '<div id="bkDim"></div><div id="bkDk"><img class="lg" src="lion.png" alt=""><div class="lb">Your apps</div><ul></ul><div class="hn">Right or Back<br>hides the apps</div></div>');
};
bkMenu = function(){
  const on = tnOn(), K = on ? tnKinds() : [], P = bkG(Math.max(0, bk.i)).pn, w = P[2], hh = P[3], m = $('bkMn');
  const ti = on ? 'Tonight' : ntName(), sub = on && hh >= 600 ? tnDay() : '', fs = Math.round(Math.min(hh >= 700 ? 104 : 76, (w - 96) / Math.max(1, bkW(ti, 800))));
  const hd = $('bkHd'), hk = ti + '|' + sub + '|' + fs;
  if (hd.dataset.k !== hk) { hd.dataset.k = hk; hd.children[0].textContent = ti; hd.children[0].style.fontSize = fs + 'px'; hd.children[1].textContent = sub; hd.children[1].style.top = Math.round(fs * 1.02 + 14) + 'px'; }
  bkPut('bkTb', on ? '‹ Apps' : 'Up for your apps');
  if (bkPut('bkMn', K.map(k => `<p data-g="${k.g}"><bdi>${esc(k.n)}</bdi>${k.c !== '' ? `<small>${k.c}</small>` : ''}</p>`).join(''))) bk.k.mh = 0;
  const top = 140 + fs * 1.02 + (sub ? 64 : 26), lh = Math.max(30, Math.min(49, Math.floor((hh - top - 92) / Math.max(1, K.length))));
  if (bk.k.mh !== lh) { bk.k.mh = lh; m.style.lineHeight = lh + 'px'; m.style.fontSize = Math.round(lh * .82) + 'px'; }
};
// ---- focus: the kinds (zone apps on a Tonight page), or the apps column (zone apps anywhere else, or after Left)
const B_FOC = bkFocus;
bkFocus = function(){
  if (!BLK || !$('bk') || !bk.v) return;
  const on = tnOn(); if (zone !== 'apps') tn.dock = false; else if (!on && tn.pz !== 'apps') { tn.dock = true; tn.from = { ai, kinds:false }; }   // Up on another app's page
  tn.pz = zone;
  B_FOC();
  const dock = zone === 'apps' && tn.dock, el = $('bk'), cur = on ? tnCur() : '';
  el.classList.toggle('apx', dock); el.classList.toggle('menu', zone === 'apps' && !dock);
  [...$('bkMn').children].forEach(x => x.classList.toggle('on', x.dataset.g === cur));
  tnDockDraw();
};
function tnDockDraw(){
  const L = [...apps.map(a => [a.label, a.pkg === NUVIO ? 'Tonight' : '']), ['Settings', ''], ['Search', '']], u = $('bkDk').querySelector('ul');
  const k = L.map(x => x.join('/')).join('|'); if (tn.dk !== k) { tn.dk = k; u.innerHTML = L.map(x => `<li><bdi>${esc(x[0])}</bdi>${x[1] ? `<i>${x[1]}</i>` : ''}</li>`).join(''); }
  const rh = Math.max(56, Math.min(96, Math.floor(760 / L.length))); u.style.setProperty('--rh', rh + 'px');
  [...u.children].forEach((x, i) => x.classList.toggle('on', i === ai));
}
// ---- the remote, in the grey panel
const B_MK = bkMenuKey;
bkMenuKey = function(k){
  if (tn.dock || !tnOn()) {                        // the apps: Right or Back put them away
    if (k === 'left') return;
    if (k === 'back') {                            // back to where you were before the apps came in: that page, and the kinds or its titles
      const f = tn.from || { ai, kinds:tnOn() }; tn.dock = false; tn.from = null;
      if (f.ai !== ai && f.ai < apps.length) { ai = f.ai; tn.sw = Date.now(); dockFocus(); if (!f.kinds) nt.land = true; }
      else if (!f.kinds) { zone = 'hero'; bk.b = 0; if (EC) ec.z = 'main'; }
      return;
    }
    const p = apps[ai] && apps[ai].pkg, mine = ai < apps.length && (p === NUVIO || p === MYL || isMdApp(p));
    if ((k === 'right' || k === 'back') && mine) { tn.dock = false; tn.sw = Date.now(); return; }   // a Tonight page: one step back, to its kinds
    B_MK(k); if (k === 'right' || k === 'back') tn.dock = false; return;
  }
  const K = tnKinds(), c = K.findIndex(x => x.g === (tn.kp || tnCur()));   // kp: a kind still fading in
  if (k === 'up' || k === 'down') { const j = c < 0 ? 0 : c + (k === 'up' ? -1 : 1); if (j >= 0 && j < K.length && j !== c) tnGoKind(K[j].g); }
  else if (k === 'left' || k === 'back') { tn.dock = true; tn.from = { ai, kinds:true }; }
  else if (k === 'right' || k === 'ok') { zone = 'hero'; bk.b = 0; if (EC) ec.z = 'main'; }
  else if (k === 'play') bkAct(0);
};
// ---- the black block gets the end time
const B_SHOW = bkShow;
bkShow = function(jump){ B_SHOW(jump); if (BLK && $('bk')) { tnEndDraw(); tnKeep(); if (tn.kw && bk.at !== tn.kw) { tn.kw = 0; clearTimeout(tn.ki); tn.ki = setTimeout(tnKindIn, Math.max(60, 200 - (Date.now() - tn.k0))); } } };   // the new kind is drawn: fade it in
// where you are, so that coming back (from another kind, another app, a title page) lands there again
function tnKeep(){
  if (EC || MD || TD) return; const x = items[ntPeekI()]; if (!tnReal(x)) return;
  if (heroPkg === MYL) tn.list = x.name; else if (!heroPkg || heroPkg === NUVIO) { tn.home = x.name; tn.last[tnGrp(x)] = x.name; }
}
setInterval(() => { if (BLK && $('bk') && bk.v) tnEndDraw(); }, 30000);
// a kind on the home list, asked for from another page: the home list opens on it
document.addEventListener('DOMContentLoaded', () => {
  const S = showHero; showHero = function(list, pkg){
    let g = tn.go; tn.go = null; const fresh = tn.fresh; tn.fresh = false;
    if (BLK && g == null && !fresh) { const n = !pkg && list === homeItems ? tn.home : pkg === MYL ? tn.list : ''; if (n) { const k = list.findIndex(x => x.name === n); if (k > 0) g = k; } }
    S(list, pkg); if (g != null && g > 0 && g < items.length && (list === homeItems || pkg === MYL)) { h = g; renderHero(true); } };
});
// Home on the remote: the apps column away, and Tonight from its start
document.addEventListener('DOMContentLoaded', () => { const H = window.onHomePressed; window.onHomePressed = function(front){ tn.dock = false; tn.from = null; if (front && BLK) tn.fresh = true; const r = H && H(front); tn.fresh = false; return r; }; });
