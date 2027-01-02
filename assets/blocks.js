// The Blocks style (mockups-v2/tv-2-blocks.html, liked on 30 Dec, built on 31 Dec): a black-and-white close-up, a grey panel with the apps, a red block with
// what OK does, a black block with the story, the next title's close-up small, and the name in giant white letters. Four layouts take turns from one title to
// the next, and the small picture of the next title grows into the big one. Runs on Slant's and Catalogue's logic (SLANT, CAT and BLK are all true) and on
// Night's view of each title (ntVm). The pictures come ready from the TV side (BlocksPic.java). The other pages are in bkpages.js and bkpages.css.
// The remote: left/right = titles, OK = the red block, down = the other actions, up = the apps (up/down, right or Back = back in, OK = open the app).
const bk = { k:{}, at:'', i:-1, cur:0, b:0, v:null, n:null, want:['', ''], st:null, tm:0, pre:0 };
//          photo               panel               next title         red block          story              name: left, bottom, width
const BK_G = [{ ph:[660,0,1260,780], pn:[0,0,660,780], nx:[0,780,660,300], ac:[660,780,630,300], in:[1290,780,630,300], t:[704,724,1130] },
  { ph:[0,0,1260,1080], pn:[1260,0,660,510], nx:[1260,510,660,258], ac:[930,768,330,312], in:[1260,768,660,312], t:[60,1016,850] },
  { ph:[480,0,1440,690], pn:[0,0,480,1080], nx:[480,690,480,390], ac:[960,690,480,390], in:[1440,690,480,390], t:[524,634,1330] },
  { ph:[420,0,1080,1080], pn:[0,420,420,660], nx:[0,0,420,420], ac:[1500,540,420,540], in:[1500,0,420,540], t:[464,1016,980] }];
// a music list open (s8): its title on the grey panel, the list on black, the photo of the row in focus, Play in red
const BK_LSG = { ph:[1260,0,660,780], pn:[0,0,580,1080], nx:[1260,0,660,780], ac:[1260,780,330,300], in:[1590,780,330,300], ls:[580,0,680,1080], t:[1300,724,580] };
const bkG = i => EC && ec.list ? BK_LSG : BK_G[i % 4];
const BK_MORE = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="m6 9 6 6 6-6"/></svg>';

function bkBuild(){
  if ($('bk')) return;
  $('stage').insertAdjacentHTML('beforeend', `<div id="bk"><div class="bb ph" id="bkP0"><img alt=""><u></u></div><div class="bb ph" id="bkP1"><img alt=""><u></u></div>
  <div class="bb" id="bkPn"><img class="lg" src="lion.png" alt=""><span id="bkClk" class="nm"></span><div id="bkPt"></div><div id="bkMn"></div></div>
  <div class="bb" id="bkIn"><p></p><div class="mo"></div><span></span><em></em></div><div class="bb" id="bkAc"><b></b><span></span><i>${BK_MORE}</i></div><div id="bkLs"></div><div id="bkTt"></div></div>`);
  for (const el of $('bk').querySelectorAll('.ph img')) { el.onload = () => { if (el.dataset.u && el.src === el.dataset.u) el.style.opacity = 1; }; el.onerror = () => { el.style.opacity = 0; nt.pics.delete(el.dataset.k); }; }
  document.fonts.load('800 100px BkHost').then(() => { bk.k = {}; bk.at = ''; if (BLK) bkShow(true); }).catch(() => {});
}
const bkPut = (id, v) => { if (bk.k[id] === v) return false; bk.k[id] = v; $(id).innerHTML = v; return true; };
const bkPl = s => String(s || '').replace(/<br>/g, ', ').replace(/<[^>]*>/g, '').replace(/\s+·\s+/g, ', ');
const bkJoin = (...l) => l.filter(Boolean).join(', ');
const bkCut = (t, n) => { t = String(t || '').trim(); if (t.length <= n) return t; const s = t.slice(0, n + 1), d = s.lastIndexOf('. '); return d > n * .45 ? s.slice(0, d + 1) : s.slice(0, s.lastIndexOf(' ')).replace(/[,;:]$/, '') + '…'; };
const bkBtn = b => String(b[0]).replace(/^[★☆✓▶+]\s*/, ''), bkShort = t => t.replace(/\s+(on|in) [A-Z].*$/, '');   // the red block says Play, not Play on Nuvio

// ---- what one title shows: the name, the red block (what OK does, and a line under it), the story, its two corners, the picture
function bkVm(i){
  if (EC) return bkEcVm(i);
  const res = MD && nt.res, n = res ? ntResN() : ntList().length; if (!n && i) return null;
  const it = !MD && !TD ? items[i] : null, v = ntVm(i) || { ov:'', ti:'One moment', ds:'', btns:[] }, d = v.raw;
  const o = { ti:v.ti, ac:v.btns.length ? bkShort(bkBtn(v.btns[0])) : '', ac2:'', ds:'', l:'', r:'', btns:v.btns.slice(0, 5), pic:v.pic, icon:v.icon, i, n };
  if (d) {
    const [a, b] = d.sc || [], sc = a !== '' && a != null ? `${a}–${b}` : '';
    o.ti = v.ti; o.ds = bkJoin(d.lg, d.rd); o.r = n > 1 ? `${i + 1} of ${n}` : '';
    if (d.live) { o.ac = sc || 'Live'; o.ac2 = !d.clk || d.clk === 'LIVE' ? 'Live now' : 'Live, ' + d.clk; o.l = 'Today'; }
    else if (res) { o.ac = sc || mdHm(d.t); o.ac2 = 'Full time'; o.l = mdDay(d.t); }
    else { o.ac = mdHm(d.t); o.ac2 = v.btns.length ? bkBtn(v.btns[0]) : ''; o.l = mdDay(d.t); }
    if (res) o.btns = [...o.btns, ['All matches', () => { nt.res = false; return true; }]];
    else if (MD && ntResN()) o.btns = [...o.btns, ['Results', () => { nt.res = true; nt.ri = 0; return true; }]];
  } else if (it && it.type === 'clip') {
    const p = String(it.description || '').split(' • '); if (o.pic && o.pic.u && o.pic.u[0]) o.pic = { f:[o.pic.u[0]], u:o.pic.u.slice(1) };   // the video's own frame carries no lettering
    o.ac2 = (p.length > 1 ? p[0].split(' | ')[0] : it.srcLabel) || 'Video'; o.ds = (p.length > 1 ? p.slice(1).filter(t => /[\p{L}\p{N}]/u.test(t)).join(', ') : p[0]) || '';
    if (it.cont) o.l = String(it.cont.badge || '').replace(/^(\d+)m left/, '$1 min left'); o.r = it.srcLabel || '';
  } else if (it && it.type !== 'appscreen' && !it.note) {
    o.ti = String(v.ti).split(': ')[0].trim() || v.ti;
    o.ac2 = it.ne ? neShort(it) : it.cont ? bkPl(v.sm || 'Continue watching') : (it.genres || []).slice(0, 2).join(', ');
    o.ds = it.description || ''; o.l = bkJoin(kindOf(it), String(it.releaseInfo || '').replace(/[–-]$/, '')); o.r = it.imdbRating ? '★ ' + it.imdbRating : '';
    o.it = it;   // its pictures are chosen in bkSpecOf: clean ones first
  } else {
    o.ac = o.ac.replace(/^Open \S.*$/, 'Open'); o.ds = bkPl(v.ds);
  }
  if (!o.ac2 && o.btns.length && o.ac !== bkBtn(o.btns[0])) o.ac2 = bkBtn(o.btns[0]);
  if (o.ac2 && o.ac2 === o.ac) o.ac2 = '';
  return o;
}
// music: the artist, the song, the album and its year
function bkEcVm(i){
  const L = ecList(), e = L[i], x = e && e.songs[e.s], open = ['Open Eclipse', ecOpenApp];
  if (!x) return i ? null : { ti:'Eclipse', ac:'Open', ac2:ec.ok === null ? 'One moment' : ec.ok ? 'Nothing played yet' : 'Eclipse isn’t answering', ds:ec.ok ? 'Play a song in Eclipse and it shows here.' : '', l:'', r:'', btns:[open], icon:EC_PKG, i:0, n:0 };
  const r = ecInfo(x), v = r.v, go = (n, ti) => () => { ec.z = 'top'; ec.ti = ti; ecTop(); };
  if (!v) r.p.then(w => { if (w && BLK && EC) bkShow(); });
  const b = [e.now ? [ecOn() ? 'Pause' : 'Play', ecPlayPause] : ec.far ? open : ['Play', () => ecWant(x, () => ecStart(x))]];
  if (e.now) b.push(['Next song', () => A.ecCmd('next')]); else if (e.songs.length > 1) b.push(['Another song', () => { e.s = (e.s + 1) % e.songs.length; }]);
  if (v && v.col && v.n > 1 && ecMine(x).length > 1) b.push(['Full album', ecAlbum]);
  if (!ec.far) b.push(['Artists', go('Artists', 1)], ['Playlists', go('Playlists', 2)]);
  if (b[0] !== open && b.length < 5) b.push(open);
  const al = ecName(x.al || (v && v.al) || '');
  return { ti:x.ar || x.t, ac:bkBtn(b[0]), ac2:x.t, ds:bkJoin(al, v && v.year), l:v && v.kind || '', r:`${i + 1} of ${L.length}`, btns:b, img:v ? v.img || '' : undefined, src:v && v.src, cov:v && v.cov, i, n:L.length, ec:e };
}

// ---- the name: one to three lines, as large as it goes in its place (at most 210 px, 470 high), its last line on the given bottom
const bkCx = document.createElement('canvas').getContext('2d');
function bkLines(t, w){
  bkCx.font = '800 100px BkHost,Cairo,sans-serif'; const W = s => (bkCx.measureText(s).width - 4.5 * s.length) / 100, P = String(t || '').replace(/\s+/g, ' ').trim().split(' ');
  let best = { f:0, l:[P.join(' ')] };
  const fit = l => Math.min(210, w / Math.max(...l.map(W)), 470 / (l.length * .87));
  if (P.length <= 12) for (let k = 0; k < 1 << (P.length - 1); k++) {
    const l = [P[0]]; for (let n = 1; n < P.length; n++) { if (k >> (n - 1) & 1) l.push(P[n]); else l[l.length - 1] += ' ' + P[n]; if (l.length > 3) break; }
    if (l.length > 3) continue; const f = fit(l); if (f > best.f * 1.02) best = { f, l };
  } else { const l = []; let c = ''; const m = P.join(' ').length / 3; for (const x of P) { if (c && (c + ' ' + x).length > m) { l.push(c); c = x; } else c = c ? c + ' ' + x : x; } l.push(c); best = { f:fit(l.slice(0, 3)), l:l.slice(0, 3) }; }
  return best;
}

// ---- drawing
const bkPut4 = (el, r) => { el.style.left = r[0] + 'px'; el.style.top = r[1] + 'px'; el.style.width = r[2] + 'px'; el.style.height = r[3] + 'px'; };
function bkList(){ return EC ? ecList().length : MD && nt.res ? ntResN() : ntList().length; }
function bkIndex(){ return EC ? ec.i : MD && nt.res ? nt.ri : ntPeekI(); }
function bkShow(jump){
  if (!BLK) return; bkBuild();
  if (nt.land && (EC || MD || TD || items.length)) { nt.land = false; if (!ls.open) { zone = 'hero'; ec.z = 'main'; } }
  if (nt.res && (!MD || !ntResN())) nt.res = false;
  if (MD && nt.res) nt.ri = Math.max(0, Math.min(nt.ri, ntResN() - 1)); if (EC) ec.i = Math.max(0, Math.min(ec.i, ecList().length - 1));
  const n = bkList(), i = Math.max(0, Math.min(bkIndex(), n - 1)), v = bk.v = bkLsVm(bkVm(i) || { ti:'One moment', ac:'', ac2:'', ds:'', l:'', r:'', btns:[], i:0, n:0 });
  const nxI = n > 1 ? (i + 1) % n : -1, w = bk.n = nxI >= 0 ? bkVm(nxI) : null;
  const src = (EC ? 'ec' + (ec.list ? 'L' : '') : TD ? 'td' : MD ? 'md' + nt.res : heroPkg) + '|' + n, here = src + '|' + i, moved = bk.at !== here;
  if (moved) { const step = bk.at.startsWith(src + '|') && n > 1 && !jump && !isLite() && (i === (bk.i + 1) % n || bk.i === (i + 1) % n); bk.b = 0; bk.at = here; bk.i = i; bkLay(i, step); }
  bk.b = Math.max(0, Math.min(bk.b, v.btns.length - 1));
  const g = bkG(i), narrow = g.ac[2] < 400, el = $('bk');
  el.classList.toggle('nar', narrow); el.classList.toggle('ls', !!(EC && ec.list));
  // the red block: its label as large as it fits
  const lb = v.ac || 'Open', fs = Math.min(narrow ? 72 : 92, Math.floor((g.ac[2] - 84) / Math.max(.5, bkW(lb, 800)) )), ac = $('bkAc').children;
  if (bk.k.ac !== lb + fs) { bk.k.ac = lb + fs; ac[0].textContent = lb; ac[0].style.fontSize = fs + 'px'; }
  const s2 = narrow ? esc(v.ac2 || '').replace(', ', '<br>') : esc(v.ac2 || ''); if (bk.k.ac2 !== s2) { bk.k.ac2 = s2; ac[1].innerHTML = s2; }
  ac[2].style.display = v.btns.length > 1 ? '' : 'none';
  // the black block: the story, or the other actions after a press down
  const q = $('bkIn').children, lim = g.in[2] < 500 ? (g.in[3] > 500 ? 210 : 115) : 155;
  q[0].textContent = bkCut(bkPl(v.ds), lim); q[2].textContent = v.l || ''; q[3].textContent = v.r || '';
  q[1].innerHTML = v.btns.slice(1).map(b => `<div><bdi>${esc(bkBtn(b))}</bdi></div>`).join('');
  const rows = Math.max(1, v.btns.length - 1), lh = Math.min(49, Math.floor((g.in[3] - 88) / rows)); q[1].style.fontSize = Math.round(lh * .8) + 'px'; q[1].style.lineHeight = lh + 'px';
  // the name, fading in once the blocks have moved
  const T = $('bkTt'), set = () => { const b = bkLines(v.ti, g.t[2]); T.innerHTML = b.l.map(x => `<bdi>${esc(x)}</bdi>`).join('<br>'); T.style.fontSize = b.f + 'px'; T.style.left = (g.t[0] - b.f * .04) + 'px'; T.style.top = (g.t[1] - b.l.length * b.f * .87) + 'px'; T.style.opacity = 1; };
  if (bk.k.tt !== here + v.ti) { bk.k.tt = here + v.ti; clearTimeout(bk.tm); if (moved && bk.step) { T.style.opacity = 0; bk.tm = setTimeout(set, 520); } else set(); }
  if (EC && ec.list) bkEcList(ec.list);
  bkPics(v, w); bkMenu(); bkFocus();
  clearTimeout(bk.pre); bk.pre = setTimeout(() => { if (!BLK || EC) return; const N = bkList(); for (const j of [i + 2, i - 1, i + 3]) { const k = (j + N) % N, x = N > 2 && bkVm(k), sp = x && bkSpecOf(x); if (sp) Promise.resolve(sp).then(y => { if (y && BLK) ntGet(bkCol(y), false); }); } }, 700);
}
const bkW = (t, wt) => { bkCx.font = `${wt} 100px BkHost,Cairo,sans-serif`; return (bkCx.measureText(t).width - 4 * t.length) / 100; };
// the blocks into this title's layout; step = one title on: the two pictures swap parts, the small one grows into the big one
function bkLay(i, step){
  const g = bkG(i), P = [$('bkP0'), $('bkP1')], el = $('bk'); bk.step = step;
  el.classList.toggle('jump', !step); if (step) bk.cur = 1 - bk.cur;
  const a = P[bk.cur], z = P[1 - bk.cur]; a.style.zIndex = 2; z.style.zIndex = 1; a.classList.add('big'); z.classList.remove('big');
  bkPut4(a, g.ph); bkPut4(z, g.nx); bkPut4($('bkPn'), g.pn); bkPut4($('bkAc'), g.ac); bkPut4($('bkIn'), g.in); bkPut4($('bkLs'), g.ls || g.ph);
  if (!step) { void el.offsetWidth; requestAnimationFrame(() => el.classList.remove('jump')); }
}
// the pictures: the big one asked for first; nothing from another title is ever left showing
function bkPics(v, w){
  const P = [$('bkP0'), $('bkP1')]; bkPic(P[bk.cur], v, true); bkPic(P[1 - bk.cur], w, false);
}
// the pictures to try, best first. c = clean: TMDB's pictures without lettering (with a TMDB key) and the trailer's own frames; then the usual photo and poster,
// which often have the title printed on them (BlocksPic.java takes those only for a face, or when there is nothing else)
const bkSp = {};
// Blocks dark (pref bkDark = '1', mockups-v2/blocks/dark.css "A"): graphite blocks instead of the grey panel and the black ones, the close-ups in colour.
// Only colours change (class bkd on #stage, bkdark.css); the colour close-ups are their own pictures (col:1, BlocksPic), so both stay cached.
const bkDark = () => { try { return A.getPref('bkDark') === '1'; } catch(e) { return false; } };
const bkCol = sp => sp && bkDark() ? { ...sp, col:1 } : sp;
function bkDarkToggle(){ try { A.setPref('bkDark', bkDark() ? '' : '1'); } catch(e) {} ctTheme(); if (BLK && $('bk')) { bk.at = ''; bkShow(true); } }
const bkBig = u => String(u || '').replace(/\/(background|poster)\/(small|medium)\//, '/$1/big/').replace(/(image\.tmdb\.org\/t\/p\/)w\d+\//, '$1original/');
function bkClean(it){   // TMDB's pictures without lettering (art.js asks once for every style), in the 780 copy: the TV cuts the close-up from the original
  return artGet(it).then(j => !j || j.none ? [] : [...(j.b || []).slice(0, 3).map(x => artUrl(x[0], 'w780')), ...(j.pn ? [artUrl(j.pn, 'w780')] : [])]);
}
const bkEcSp = v => ({ u:[v.src || v.img], bk:1, ...(v.cov ? { wh:1 } : {}) });   // Eclipse: the colour original (Eclipse.java photo), a cover shown whole
function bkSpecOf(v){   // a spec, or a promise of one the first time a title is seen
  if (!v) return null; if (v.img !== undefined) return v.img ? bkEcSp(v) : null;
  const it = v.it; if (!it) return v.pic ? { ...v.pic, bk:1 } : null;
  const id = it.imdb || it.name; if (bkSp[id]) return bkSp[id];
  const tr = /^[\w-]{11}$/.test(it.trailer || '') ? [2, 1, 3].map(n => `https://i.ytimg.com/vi/${it.trailer}/maxres${n}.jpg`) : [];
  const make = cl => (bkSp[id] = { c:cl, f:tr, u:[bkBig(it.background)].filter(Boolean), po:bkBig(it.poster), bk:1 });
  return bkClean(it).then(make);
}
function bkPic(el, v, big){
  const sp = bkSpecOf(v), im = el.firstChild;
  if (sp && sp.then) { const t = el.tk = {}; im.dataset.k = 'wait'; im.style.opacity = 0; sp.then(x => { if (el.tk === t && BLK) bkPicGo(el, v, x, big); }); return; }
  el.tk = null; bkPicGo(el, v, sp, big);
}
function bkPicGo(el, v, sp, big){
  sp = bkCol(sp);
  const im = el.firstChild, k = sp ? JSON.stringify(sp) : '', ic = !sp && v && v.icon && ecMono[v.icon];
  bkIc(el, ic ? v.icon : '');
  if (v && !sp && v.icon && !ecMono[v.icon]) ecIcons().then(() => { if (BLK && ecMono[v.icon]) bkShow(); });
  if (im.dataset.k === k) return; im.dataset.k = k; im.dataset.u = ''; im.style.opacity = 0;
  if (!k) { im.removeAttribute('src'); return; }
  const got = u => {
    if (im.dataset.k !== k) return;
    if (u === null) { if (big) setTimeout(() => { if (im.dataset.k === k) { const e = ntGet(sp, true); if (e.u !== undefined) got(e.u); else e.fs.push(got); } }, 50); return; }
    if (!u) { im.removeAttribute('src'); return; }
    im.dataset.u = u; if (im.src === u && im.complete) im.style.opacity = 1; else im.src = u;
  };
  const e = ntGet(sp, big); if (e.u !== undefined) got(e.u); else e.fs.push(got);
}
function bkIc(el, pkg){ const u = pkg && ecMono[pkg], h = u ? `<i style="-webkit-mask-image:url(${u});mask-image:url(${u})"></i>` : ''; if (el.dataset.ic !== h) { el.dataset.ic = h; el.lastChild.innerHTML = h; } }
// the apps, in the grey block: as large as the block lets them be
function bkMenu(){
  const L = [...apps.map(a => a.label), 'Settings', 'Search'], h = bkG(Math.max(0, bk.i)).pn[3], lh = Math.min(49, Math.floor((h - 160) / L.length)), m = $('bkMn');
  if (bkPut('bkMn', L.map(x => `<p><bdi>${esc(x)}</bdi></p>`).join(''))) bk.k.mh = 0;
  if (bk.k.mh !== lh) { bk.k.mh = lh; m.style.lineHeight = lh + 'px'; m.style.fontSize = Math.round(lh * .82) + 'px'; }
}
function bkFocus(){
  if (!BLK || !$('bk') || !bk.v) return;
  const menu = zone === 'apps', N = apps.length, more = !menu && bk.b > 0, el = $('bk');
  el.classList.toggle('menu', menu); el.classList.toggle('more', more);
  [...$('bkMn').children].forEach((x, i) => x.classList.toggle('on', menu ? i === ai : i === Math.min(ai, N - 1)));
  [...$('bkIn').children[1].children].forEach((x, i) => x.classList.toggle('on', more && i + 1 === bk.b));
}
// the music page's lists (artists, playlists, songs): over the big picture
function bkEcList(l){
  const s = Math.max(0, Math.min(l.i - 3, l.rows.length - 8));
  if (bk.k.pt !== l.title) { bk.k.pt = l.title; const b = bkLines(l.title, 480), f = Math.min(110, b.f); $('bkPt').innerHTML = b.l.map(x => `<bdi>${esc(x)}</bdi>`).join('<br>') + `<small>${l.rows.length} ${l.rows.length === 1 ? 'item' : 'items'}</small>`; $('bkPt').style.fontSize = f + 'px'; }
  bkPut('bkLs', l.rows.slice(s, s + 8).map((r, j) => `<div class="${r.no ? 'no' : ''}${s + j === l.i ? ' on' : ''}"><b><bdi>${esc(r.t)}</bdi></b><span><bdi>${esc(r.s || '')}</bdi></span></div>`).join(''));
}
function bkLsVm(v){   // a music list open: the red block plays (or opens) the row in focus, and the photo follows it
  if (!EC || !ec.list) return v;
  const l = ec.list, r = l.rows[l.i]; if (!r) return v;
  const o = { ...v, ac:r.x ? 'Play' : 'Open', ac2:r.t, ds:r.s || '', l:l.title, r:`${l.i + 1} of ${l.rows.length}`, btns:v.btns.slice(0, 1) };
  if (r.x) { const q = ecInfo(r.x); if (q.v) { if (q.v.img) { o.img = q.v.img; o.src = q.v.src; o.cov = q.v.cov; } } else q.p.then(w => { if (w && BLK && EC && ec.list === l) bkShow(); }); }
  return o;
}
setInterval(() => { if (BLK && $('bk')) { const d = new Date(); bkPut('bkClk', pad(d.getHours()) + ':' + pad(d.getMinutes())); if (EC && !ec.list && bk.v && bk.v.ec && bk.v.ec.now) { const p = Math.min(ecPos(), ec.dur || 1e12); $('bkIn').children[3].textContent = ecMm(p) + (ec.dur ? ' of ' + ecMm(ec.dur) : ''); } } }, 1000);

// ---- hooks: whatever Slant would draw, this page draws; the music page too
{ const H = ctHome; ctHome = function(it){ if (BLK) { nt.pk = null; bkShow(); } else H(it); }; }
{ const M = ctMatch; ctMatch = function(...a){ if (BLK) { nt.pk = null; bkShow(); } else M(...a); }; }
{ const P = ctPeek; ctPeek = function(i){ if (BLK) { nt.pk = i; bkShow(); } else P(i); }; }
{ const F = slFrSet; slFrSet = function(id){ if (BLK) { if (SL.clip && items[h] && slVid(items[h]) === id) bkShow(); } else F(id); }; }
{ const H = ntHome; ntHome = function(){ if (!BLK) return H(); nt.land = true; nt.res = false; if (EC || MD || TD || items.length) bkShow(); }; }
{ const S = ecShow; ecShow = function(){ if (!BLK) return S(); if (!EC) return; bkShow();
    clearTimeout(ec.pre); ec.pre = setTimeout(() => { if (!EC || ec.list) return; for (const j of [ec.i + 1, ec.i - 1, ec.i + 2]) { const g = ecList()[j]; if (g) ecInfo(g.songs[g.s]).p.then(v => { if (v && v.img && BLK) ntGet(bkCol(bkEcSp(v)), false); }); } }, 600); }; }
{ const S = ecSong; ecSong = function(){ if (!BLK) return S(); if (!EC || !bk.v) return; const s = ecOn(); if (bk.st !== s) { bk.st = s; bkShow(); } }; }
{ const P = ecPhotoOf; ecPhotoOf = function(...a){ if (BLK) bkShow(); else P(...a); }; }
{ const M = ecLsMove; ecLsMove = function(){ if (BLK) bkShow(); else M(); }; }
{ const F = ecFocus; ecFocus = function(){ if (BLK) bkFocus(); else F(); }; }
{ const K = ecKey; ecKey = function(k){ if (BLK) bkEcKey(k); else K(k); if (BLK) bkShow(); }; bkEcKey.list = K; }

// ---- the remote
function bkAct(i){
  const v = bk.v, b = v && v.btns[i]; if (!b) return;
  const r = b[1](); if (r === false && !EC) toast(`Couldn't open it`);
  if (!md.panel) { bk.b = 0; bk.k.tt = ''; bkShow(true); }
}
function bkGo(i){   // another title in the same list (it wraps round)
  const n = bkList(); if (n < 2) return; i = (i + n) % n;
  if (EC) { ec.i = i; ecShow(); } else if (MD && nt.res) { nt.ri = i; bkShow(); } else ntGo(i);
}
function bkMenuKey(k){   // the apps, in the grey block
  const n = apps.length;
  if (k === 'up' && ai > 0) { ai--; if (ai < n) dockFocus(); }
  else if (k === 'down' && ai < n + 1) { ai++; if (ai < n) dockFocus(); }
  else if (k === 'right' || k === 'left' || k === 'back') {
    if (k === 'back' && ai !== nuvioIdx) { ai = nuvioIdx; nt.land = true; dockFocus(); setTimeout(() => { if (nt.land && BLK && !EC) bkShow(); }, 220); return; }   // Back = home, straight onto its page
    if (ai >= n) { if (k !== 'back') return; ai = Math.min(ai, n - 1); }
    if (!n) return;
    const a = apps[ai], here = a.pkg === EC_PKG && ecCan() ? EC : TD || MD ? a.pkg === MPKG : a.pkg === (heroPkg || NUVIO);
    if (here) { zone = 'hero'; ec.z = 'main'; bk.b = 0; } else nt.land = true;      // still loading: it opens when it is here
  }
  else if (k === 'ok') openApp();
  else if (k === 'play') { if (EC) { if (ec.now) ecPlayPause(); } else bkAct(0); }
}
function bkRow(k){   // OK, and the other actions under it: true = done
  const n = bk.v ? bk.v.btns.length : 0;
  if (k === 'ok') { bkAct(bk.b); return true; }
  if (k === 'down') { if (bk.b < n - 1) bk.b++; return true; }
  if (k === 'up' && bk.b > 0) { bk.b--; return true; }
  if (k === 'back' && bk.b > 0) { bk.b = 0; return true; }
  if (bk.b > 0 && (k === 'left' || k === 'right')) { bk.b = 0; }
  return false;
}
function bkKey(k){
  if (zone === 'apps') { bkMenuKey(k); return; }
  if (md.panel && (MD || TD)) { slKey(k); if (!md.panel) bkShow(true); return; }
  if (k !== 'left' && k !== 'right') slFlush();
  if (bkRow(k)) { bkFocus(); return; }
  if (k === 'play') { bkAct(0); return; }
  const i = bkIndex();
  if (k === 'up') zone = 'apps';
  else if (k === 'back') { if (MD && nt.res) { nt.res = false; bkShow(true); } else zone = 'apps'; }
  else if (k === 'left') bkGo(i - 1); else if (k === 'right') bkGo(i + 1);
}
function bkEcKey(k){
  if (ec.z === 'list') { bkEcKey.list(k); return; }
  if (k === 'play') { if (ec.now) ecPlayPause(); return; }
  if (k === 'hold') { ecAlbum(); return; }
  if (bkRow(k)) return;
  if (k === 'up' || k === 'back') zone = 'apps';
  else if (k === 'left') bkGo(ec.i - 1); else if (k === 'right') bkGo(ec.i + 1);
}
