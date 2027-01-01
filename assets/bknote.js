// Notifications in Blocks (1 Jan 2027, mockups-v2/blocks/n-notify.html). A notification takes the grey panel: "Tonight" and its kinds fade out, the
// notification fades in in the panel's own type, a red dot sits on the logo, a thin line at the panel's foot runs out with its time. The rest of the
// page keeps working: Left/Right/Down/OK do what they always do. Up takes the notification (its choices listed like the kinds: Up/Down, OK; Back
// dismisses; Right goes back to the titles). One without choices (prayer) goes at once on Up. The apps column, or any page over Tonight, pauses it.
// One that runs out unseen is kept: the red dot stays and "Missed" heads the kinds; opened, the missed ones show like titles (Left/Right), and
// leaving that kind clears them. Short confirmations ("Saved" and the like) fade in the red block instead of the toast strip.
// Sources: goal alerts while Lion is in front (AlertService -> onAlertNote), prayer times, Lion updates, settings from another TV, and a new episode of
// a followed series found while the TV is in use. Runs after blocks.js, bkpages.js, bktn.js and bktitle.js.
const bn = { q:[], cur:null, foc:false, uf:false, sel:0, shown:false, pk:'', missed:[], mv:false, mi:0, lt:Date.now(), gap:0, amT:0, ne:null, neQuiet:Date.now() + 90e3, seq:0, updAt:0 };
const BN_MISS_MAX = 8, BN_MISS_AGE = 12 * 3600e3;

// ---- what each kind of notification says and offers. d is plain data (kept for Missed across restarts); the choices are made here.
const bnFb = () => (typeof tnMdApp === 'function' && tnMdApp() || {}).pkg || SPORTZX;
const bnHm = t => { const d = new Date(t); return pad(d.getHours()) + ':' + pad(d.getMinutes()); };
function bnMake(kind, d){
  const n = { id:++bn.seq, kind, d, at:d.at || Date.now(), kk:'', t1:'', t2:'', ar:'', sb:[], acts:null, back:null, ms:12000, miss:true, stale:120e3 };
  if (kind === 'alert') {
    const h = d.hs || d.h, a = d.as || d.a, sc = d.sc && d.sc.length === 2 ? `${d.sc[0]}–${d.sc[1]}` : '', min = d.clock ? d.clock + '′' : '', lg = String(d.lg || '').toUpperCase();
    const open = ['Open match', () => A.launch(bnFb())];
    n.sb = [`${h} v ${a}`];
    switch (d.kind) {
      case 'goal_h': case 'goal_a': n.kk = ['GOAL', min, lg].filter(Boolean).join(' · '); n.t1 = d.kind === 'goal_h' ? h : a; n.t2 = sc; n.acts = [open, ['Dismiss']]; break;
      case 'nogoal': n.kk = ['NO GOAL', min].filter(Boolean).join(' · '); n.t1 = 'Disallowed'; n.t2 = sc; n.acts = [open, ['Dismiss']]; break;
      case 'ft': n.kk = ['FULL TIME', lg].filter(Boolean).join(' · '); n.t1 = h; n.t2 = sc; n.sb = [`against ${a}`]; n.acts = [open, ['Dismiss']]; break;
      case 'ko': n.kk = ['KICK-OFF', lg].filter(Boolean).join(' · '); n.t1 = h; n.t2 = '0–0'; n.sb = [`against ${a}`, 'Live now']; n.acts = [['Watch', () => A.launch(bnFb())], ['Not now']]; n.ms = 20000; break;
      case 'pre': n.kk = ['IN ' + (d.extra || '') + ' MIN', lg].filter(Boolean).join(' · '); n.t1 = h; n.t1b = 'v ' + a; n.sb = [d.time ? 'Kick-off ' + d.time : '']; n.acts = [['Open ' + (apps.find(x => x.pkg === bnFb()) || { label:'the match' }).label, () => A.launch(bnFb())], ['Dismiss']]; break;
      default: n.kk = lg; n.t1 = d.extra || h; n.sb = [`${h} v ${a}`];
    }
    n.sb = n.sb.filter(Boolean); n.icon = bnFb(); n.mvTi = [n.t1, n.t2].filter(Boolean).join(' ');
  } else if (kind === 'pray') {
    n.kk = '☾ PRAYER TIME'; n.t1 = d.name; n.ar = d.ar || ''; n.sb = [[d.at, d.city].filter(Boolean).join(' · '), d.after || ''].filter(Boolean); n.ms = 15000; n.stale = 20 * 60e3;
  } else if (kind === 'ep') {
    const it = homeItems.find(x => x.imdb === d.imdb) || null, x = { s:d.s, e:d.e };
    n.kk = 'NEW EPISODE'; n.t1 = d.name; n.t2 = `S${d.s} E${d.e}`; n.it = it;
    const e = it && typeof tnEnd === 'function' ? tnEnd(it) : null;
    n.sb = [d.title ? `“${d.title}” is out` : 'Out now', e && !it.cont ? e.a + ' if you start now' : ''].filter(Boolean);
    n.acts = [['Play episode', () => { if (it && typeof NE_CAN === 'function' && NE_CAN()) nePlay(it, x); else bnGoTitle(d.imdb); }], ['Dismiss']]; n.stale = 30 * 60e3;
  } else if (kind === 'upd') {
    n.kk = 'LION HOME'; n.t1 = 'Update'; n.t1b = 'ready'; n.sb = [`Version ${d.ver} from ${d.from || 'another TV'}`, 'About 10 seconds · keeps your settings'];
    n.acts = [['Update now', d.test ? () => toast('Test: no update installed') : () => { toast('Updating Lion Home… the home screen comes back in a few seconds', 9000); A.installUpdate(); }], ['Later']];
    n.ms = 0; n.miss = false; n.stale = 1e12;
  } else if (kind === 'offer') {
    n.kk = 'FROM ANOTHER TV'; n.t1 = 'Settings'; n.t1b = 'from ' + d.from; n.sb = ['Dock apps, style, teams, live score and alerts', 'Apps this TV doesn’t have are skipped'];
    n.acts = [['Use these settings', d.test ? () => toast('Test: nothing changed') : () => A.answerOffer(true)], ['No thanks', d.test ? null : () => A.answerOffer(false)]];
    n.back = n.acts[1][1]; n.ms = 0; n.miss = false; n.stale = 1e12;
  }
  return n;
}
function bnGoTitle(imdb){   // a title on the home list: Tonight moves to it
  const i = homeItems.findIndex(x => x.imdb === imdb); if (i < 0) return;
  if (items === homeItems && !heroPkg) { ntGo(i); zone = 'hero'; } else { tn.go = i; const k = apps.findIndex(a => a.pkg === NUVIO); if (k >= 0) { ai = k; dockFocus(); } }
}

// ---- where it can show: Blocks on screen, Lion in front, nothing over the page, the apps column away
function bnVis(){
  if (!BLK || !$('bk') || !bk.v || !isFront() || document.hidden) return false;
  const el = $('bk'); if (el.classList.contains('apx') || mn.open || pk.open || sr.open || cg.open) return false;
  const r = $('bkPn').getBoundingClientRect(); if (r.width < 10) return false;
  const at = document.elementFromPoint(r.left + r.width * .5, r.top + r.height * .6);
  return !!at && $('bkPn').contains(at);
}
function bnPush(n){ if (!n) return; bn.q.push(n); bnLoop(); }

// ---- the loop: shows the next one when it can, runs the time of the one on screen (paused while it can't be seen or has the focus)
function bnLoop(){
  const now = Date.now(), dt = Math.min(1000, now - bn.lt); bn.lt = now;
  if (!BLK || !$('bk')) return;
  const vis = bnVis(), n = bn.cur;
  if (n) {
    if (vis && !bn.uf && bn.q.length) {   // another is waiting: this one makes way (one the user took stays)
      if (n.ms) n.left = Math.min(n.left, 4000);
      else if (bn.q.some(x => x.ms) && now - n.shownAt > 4000) { bn.q.push(n); bn.cur = null; bn.foc = false; bnNext(); return; }
    }
    if (vis && !bn.uf && n.ms) { n.left -= dt; if (n.left <= 0) { bnEnd(true); return; } }
    bnBar(vis && !bn.uf);
  } else if (bn.q.length && vis && now >= bn.gap) bnNext();
}
function bnNext(){
  while (bn.q.length) {
    const n = bn.q.shift();
    if (Date.now() - n.at > n.stale) { if (n.miss) bnMissAdd(n); continue; }   // waited too long behind another page: straight to Missed
    if (n.left === undefined || !n.ms) n.left = n.ms; n.shownAt = Date.now(); bn.cur = n; bn.sel = 0; bn.pk = ''; bn.uf = false;
    bn.foc = zone === 'apps' && tnOn() && !tn.dock;   // the kinds had the focus: the notification takes their place
    bn.shown = true; bnPaint(); bkFocus();
    return;
  }
}
function bnEnd(timedOut){
  const n = bn.cur; if (!n) return;
  if (timedOut && n.miss && !n.seen) bnMissAdd(n);
  const had = bn.foc; bn.cur = null; bn.foc = false; bn.uf = false; bn.shown = false; bn.gap = Date.now() + 700;
  if (had) zone = tnOn() ? 'apps' : 'hero';
  bnPaint(); bkFocus(); if (typeof renderFocus === 'function') renderFocus();
}

// ---- the panel
function bnBuild(){
  if ($('bkNt') || !$('bkPn')) return;
  $('bkPn').insertAdjacentHTML('beforeend', '<i id="bkDot"></i><div id="bkNt"><div class="c"></div><div class="a"></div><div class="h"></div><u></u></div>');
  $('bkAc').insertAdjacentHTML('beforeend', '<div id="bkAm"><b></b><span></span><em></em></div>');
}
function bnPaint(){
  if (!BLK || !$('bk')) return; bnBuild();
  const el = $('bk'), n = bn.cur;
  el.classList.toggle('bn', !!n && bn.shown); el.classList.toggle('bnf', !!n && bn.foc);
  el.classList.toggle('bndot', !!n || bn.missed.length > 0);
  if (!n) return;
  const P = bkG(Math.max(0, bk.i)).pn, w = P[2], hh = P[3], key = [n.id, w, hh, bn.foc, bn.sel].join('|');
  if (bn.pk === key) return; bn.pk = key;
  const N = $('bkNt'), C = N.children[0], Aa = N.children[1], H = N.children[2], small = w < 500, top = hh >= 700 ? 160 : hh >= 600 ? 150 : 134;
  const f1 = t => Math.round(Math.min(hh >= 700 ? 96 : hh >= 600 ? 82 : 64, (w - 92) / Math.max(.5, bkW(t, 800))));
  let h = `<div class="k" style="font-size:${small ? 21 : 25}px">${esc(n.kk)}</div>`;
  const a1 = f1(n.t1), a1b = n.t1b ? f1(n.t1b) : a1, fA = Math.min(a1, a1b);
  h += `<div class="t" style="font-size:${fA}px"><bdi>${esc(n.t1)}</bdi>${n.t1b ? `<br><bdi>${esc(n.t1b)}</bdi>` : ''}</div>`;
  let f2 = n.t2 ? Math.round(Math.min(200, (w - 92) / Math.max(.5, bkW(n.t2, 800)), hh * .25)) : 0;
  if (n.t2) h += `<div class="t2" style="font-size:${f2}px">${esc(n.t2)}</div>`;
  if (n.ar) h += `<div class="ar" style="font-size:${small ? 46 : 60}px" dir="rtl">${esc(n.ar)}</div>`;
  h += `<div class="s" style="font-size:${small ? 23 : 27}px">${n.sb.map(s => `<bdi>${esc(s)}</bdi>`).join('<br>')}</div>`;
  C.style.top = top + 'px'; C.innerHTML = h;
  const acts = n.acts || [], lh = Math.max(34, Math.min(49, Math.floor((hh - top - 200) / Math.max(1, acts.length))));
  Aa.style.display = bn.foc && acts.length ? '' : 'none';
  Aa.style.lineHeight = lh + 'px'; Aa.style.fontSize = Math.round(lh * .82) + 'px';
  Aa.innerHTML = acts.map((a, i) => `<p class="${i === bn.sel ? 'on' : ''}"><bdi>${esc(a[0])}</bdi></p>`).join('');
  H.textContent = bn.foc ? (small ? 'OK · Back dismisses' : acts.length ? 'OK · Back dismisses · Right: the titles' : 'OK or Back dismisses · Right: the titles') : acts.length ? '↑ ' + acts[0][0] : '↑ dismiss';
  // too tall for this panel: the score smaller, then fewer lines under it
  const room = () => hh - (bn.foc && acts.length ? 92 + acts.length * lh + 16 : 96) - top;
  const t2 = C.querySelector('.t2'), s = C.querySelector('.s');
  for (let k = 0; k < 5 && C.offsetHeight > room() && t2; k++) { f2 = Math.round(f2 * .8); t2.style.fontSize = f2 + 'px'; }
  if (C.offsetHeight > room() && s) s.innerHTML = s.innerHTML.split('<br>')[0];
  if (C.offsetHeight > room() && s) s.style.display = 'none';
  bnBar(false, true);
}
function bnBar(run, reset){
  const u = $('bkNt') && $('bkNt').lastElementChild, n = bn.cur; if (!u || !n) return;
  if (!n.ms) { u.style.display = 'none'; return; } u.style.display = '';
  const p = Math.max(0, n.left / n.ms);
  u.style.transition = run && !reset ? 'width .3s linear' : 'none'; u.style.width = (p * 100).toFixed(2) + '%';
}

// ---- Missed: kept (also across restarts), shown like titles when its kind is opened
function bnMissAdd(n){
  bn.missed = [{ kind:n.kind, d:{ ...n.d, at:n.at } }, ...bn.missed.filter(m => !(m.kind === n.kind && JSON.stringify(m.d) === JSON.stringify(n.d)))].slice(0, BN_MISS_MAX);
  bnMissSave(); bnPaint(); if (BLK && $('bk') && tnOn()) bkMenu();
}
function bnMissSave(){ try { localStorage.setItem('bnMiss', JSON.stringify(bn.missed)); } catch(e) {} }
function bnMissLoad(){ try { bn.missed = JSON.parse(localStorage.getItem('bnMiss') || '[]').filter(m => m && m.d && Date.now() - (m.d.at || 0) < BN_MISS_AGE); } catch(e) { bn.missed = []; } }
function bnMissVm(i){
  const m = bn.missed[i]; if (!m) return null;
  const n = bnMake(m.kind, m.d), acts = (n.acts || []).filter(a => a[1]);
  const o = { ti:n.mvTi || [n.t1, n.t1b].filter(Boolean).join(' '), ac:acts.length ? acts[0][0] : 'Seen', ac2:n.t2 && !n.mvTi ? n.t2 : '', ds:[n.kk.replace(/^☾ /, '').toLowerCase().replace(/(^|\s)\p{L}/gu, c => c.toUpperCase()), ...n.sb].filter(Boolean).join('. '),
    l:'Missed · ' + bnHm(n.at), r:bn.missed.length > 1 ? `${i + 1} of ${bn.missed.length}` : '', i, n:bn.missed.length };
  const drop = () => { bn.missed.splice(i, 1); bnMissSave(); if (!bn.missed.length) bnMissLeave(true); else { bn.mi = Math.min(bn.mi, bn.missed.length - 1); bk.at = ''; } return true; };
  o.btns = [...acts.map(a => [a[0], () => { a[1](); drop(); }]), ['Remove from Missed', drop]];
  if (!acts.length) o.btns = [['Seen', drop]];
  if (n.it) o.it = n.it; else if (n.icon) { o.img = ''; o.icon = n.icon; } else o.img = '';
  return o;
}
function bnMissLeave(seen){
  if (!bn.mv) return; bn.mv = false; bk.at = '';
  if (seen) { bn.missed = []; bnMissSave(); }
  bnPaint();
}

// ---- the red block: "Saved" and the like, instead of the toast strip
function bnToast(m, ms){
  if (!BLK || !$('bk') || bn.foc || !bnVis()) return false;
  const s = String(m || '').trim(); if (!s || s.length > 100 || /^☾/.test(s)) return false;
  bnBuild();
  let head = s, rest = '';
  if (s.length > 20) { const x = /^(.{3,28}?)(?: · |: |\. |, | — | - )(.+)$/.exec(s); if (x) { head = x[1]; rest = x[2]; } }
  const g = bkG(Math.max(0, bk.i)), W = g.ac[2], narrow = W < 400, el = $('bkAm'), b = el.children[0];
  const ok = /^(saved|added|removed|done|sent|copied|updated|following|followed|unfollowed|on\b|off\b)/i.test(s);
  const f = Math.floor(Math.min(narrow ? 64 : 88, (W - 84 - (ok ? 64 : 0)) / Math.max(.5, bkW(head, 800))));
  if (f < 40) { b.className = 'lg'; b.style.fontSize = (narrow ? 28 : 36) + 'px'; } else { b.className = ''; b.style.fontSize = f + 'px'; }
  b.textContent = head; el.children[1].textContent = rest; el.children[2].textContent = ok ? '✓' : '';
  $('bk').classList.add('am'); clearTimeout(bn.amT);
  bn.amT = setTimeout(bnToastOff, Math.max(2400, Math.min(ms || 1800, 6000) + 500));
  return true;
}
function bnToastOff(){ clearTimeout(bn.amT); if ($('bk')) $('bk').classList.remove('am'); }

// ---- new episodes found while the TV is in use (the welcome card covers turning it on)
function bnNeCheck(){
  if (!BLK) return;
  const now = Date.now(), cur = new Map();
  for (const x of homeItems) if (x && x.ne && x.imdb) { const e = x.ne.list ? x.ne.last : (x.ne.next || x.ne.last); if (e) cur.set(`${x.imdb}:${e.s}:${e.e}`, [x, e]); }
  if (!bn.ne || now < bn.neQuiet) { bn.ne = new Set(cur.keys()); return; }
  for (const [k, [x, e]] of cur) if (!bn.ne.has(k)) { bn.ne.add(k); bnPush(bnMake('ep', { imdb:x.imdb, name:x.name, s:e.s, e:e.e, title:e.t || e.name || '' })); }
}

// ---- the remote
function bnKey(k){
  const n = bn.cur; if (!n || !bnVis()) return false;
  const acts = n.acts || [];
  if (bn.foc) {
    bn.uf = true;
    if (k === 'up' || k === 'down') { if (acts.length) { bn.sel = Math.max(0, Math.min(acts.length - 1, bn.sel + (k === 'up' ? -1 : 1))); bnPaint(); } return true; }
    if (k === 'ok') { const a = acts[bn.sel]; n.seen = true; bnEnd(false); zone = 'hero'; if (a && a[1]) a[1](); return true; }
    if (k === 'back') { n.seen = true; if (n.back) n.back(); bnEnd(false); return true; }
    if (k === 'right') { n.seen = true; bn.foc = false; bn.uf = false; zone = 'hero'; bnPaint(); return true; }
    return true;   // Left, Play...: nothing while the notification has the focus
  }
  if (k === 'up' && zone !== 'apps' && !bk.b && !(md.panel && (MD || TD))) {
    n.seen = true;
    if (acts.length) { bn.foc = true; bn.uf = true; bn.sel = 0; bnPaint(); }
    else { bnEnd(false); if (tnOn()) zone = 'apps'; }
    return true;
  }
  return false;
}
{ const K = bkKey; bkKey = function(k){
    if (BLK && bnKey(k)) { bkFocus(); return; }
    if (k === 'left' || k === 'right') bnToastOff();
    K(k);
    // the kinds are under the notification: it takes the focus in their place (Back from the titles, say)
    if (BLK && bn.cur && !bn.foc && zone === 'apps' && tnOn() && !tn.dock) { bn.foc = true; bn.uf = true; bn.sel = 0; bn.cur.seen = true; bnPaint(); bkFocus(); }
  }; }
{ const K = bkEcKey; bkEcKey = function(k){ if (BLK && bnKey(k)) { bkFocus(); return; } K(k); }; bkEcKey.list = K.list; }

// ---- Missed as a kind of Tonight, and its titles
{ const K = tnKinds; tnKinds = function(){ const l = K(); if (bn.missed.length && !MD && !TD && (!heroPkg || heroPkg === NUVIO || bn.mv)) l.unshift({ g:'x', n:'Missed', c:bn.missed.length }); return l; }; }
{ const C = tnCur; tnCur = function(){ return bn.mv ? 'x' : C(); }; }
{ const G = tnGoKind; tnGoKind = function(g){ if (g === 'x') { if (!bn.missed.length) return; bn.mv = true; bn.mi = 0; bk.at = ''; bkShow(true); return; } bnMissLeave(true); G(g); }; }
{ const V = bkVm; bkVm = function(i){ return bn.mv ? bnMissVm(i) : V(i); }; }
{ const L = bkList; bkList = function(){ return bn.mv ? bn.missed.length : L(); }; }
{ const I = bkIndex; bkIndex = function(){ return bn.mv ? bn.mi : I(); }; }
{ const G = bkGo; bkGo = function(i){ if (!bn.mv) return G(i); const n = bn.missed.length; if (n < 2) return; bn.mi = (i + n) % n; bkShow(); }; }
{ const S = bkShow; bkShow = function(j){
    if (bn.mv && (EC || MD || TD || (heroPkg && heroPkg !== NUVIO) || !bn.missed.length)) bnMissLeave(true);   // another page: the missed ones count as seen
    S(j); bnPaint(); }; }

// ---- the hooks into the page (its main script loads after this file)
document.addEventListener('DOMContentLoaded', () => {
  bnMissLoad();
  { const T = toast; toast = function(m, ms, ar){ if (bnToast(m, ms)) return; return T(m, ms, ar); }; }
  { const P = window.onPrayer; window.onPrayer = function(name, ar, at, city, after){ if (!BLK) return P(name, ar, at, city, after); bnPush(bnMake('pray', { name, ar, at, city, after })); }; }
  { const U = window.onUpdateReady; window.onUpdateReady = function(ver, from){
      if (!BLK) return U(ver, from);
      const same = [bn.cur, ...bn.q].some(n => n && n.kind === 'upd');
      if (same || (ver === updVer && Date.now() - bn.updAt < 3600e3)) return;
      updVer = ver; updFrom = from; bn.updAt = Date.now(); bnPush(bnMake('upd', { ver, from })); }; }
  { const O = window.onSettingsOffer; window.onSettingsOffer = function(from){ if (!BLK) return O(from); bnPush(bnMake('offer', { from })); }; }
  { const H = window.onHomePressed; window.onHomePressed = function(front){ bnMissLeave(false); if (bn.foc) { bn.foc = false; } return H && H(front); }; }
  { const W = window.onWake; window.onWake = function(){ bn.neQuiet = Date.now() + 90e3; return W && W(); }; }
  setInterval(bnLoop, 250);
  setInterval(bnNeCheck, 10000);
});
// goal alerts while Lion is in front (AlertService hands them here in Blocks instead of drawing its card)
window.onAlertNote = function(j){ let d; try { d = typeof j === 'string' ? JSON.parse(j) : j; } catch(e) { return; } bnPush(bnMake('alert', d)); };

// ---- a test from the PC: adb shell am start -n com.lion.home/.MainActivity --es testNote goal|ko|nogoal|ft|pray|ep|upd|offer|saved|long|miss|all
window.bnTest = function(k){
  const M = { h:'Manchester United', hs:'Man United', a:'Sunderland', as:'Sunderland', lg:'Premier League' };
  const go = {
    goal: () => onAlertNote({ ...M, kind:'goal_h', sc:[2, 1], clock:'67' }),
    ko: () => onAlertNote({ ...M, kind:'ko' }),
    nogoal: () => onAlertNote({ ...M, kind:'nogoal', sc:[2, 1], clock:'71' }),
    ft: () => onAlertNote({ ...M, kind:'ft', sc:[2, 1] }),
    pray: () => onPrayer('Maghrib', 'المغرب', '18:14', 'Casablanca', 'Isha at 19:41'),
    ep: () => { const x = homeItems.find(y => y.type === 'series' && y.imdb) || { imdb:'tt11280740', name:'Severance' }; bnPush(bnMake('ep', { imdb:x.imdb, name:x.name, s:2, e:7, title:'Chikhai Bardo' })); },
    upd: () => bnPush(bnMake('upd', { ver:'9.9.9', from:'GitHub', test:true })),
    offer: () => bnPush(bnMake('offer', { from:'Haier', test:true })),
    saved: () => toast('Saved · The Last of Us is on your list'),
    long: () => toast('Searching. To ask the concierge, start with "Lion, …"'),
    miss: () => { const n = bnMake('pray', { name:'Isha', ar:'العشاء', at:'19:41', city:'Casablanca', after:'Fajr at 06:52' }); n.ms = 3000; bnPush(n); },
  };
  if (k === 'all') { ['goal', 'pray', 'ep'].forEach(x => go[x]()); return; }
  if (go[k]) go[k]();
};
