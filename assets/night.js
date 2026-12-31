// The Night style (mockups-v2/nl-1-sidebar.html, chosen 28 Dec): the Eclipse page's look for every app. Black, one big black-and-white picture, Lion's apps
// on the left. Runs on Slant's and Catalogue's logic (SLANT, CAT and NITE are all true): the lists, buttons, matches and their data are theirs, this file only
// draws the page and reads the remote. Search, Ask Lion, tables and line-ups are Catalogue's dark screens in Night's colours (night.css).
// The page: up/down = titles, OK = play, right = the other actions, left or Back = the sidebar, up on 01 = the menu at the top.
// Pictures come ready from the TV side (Night.java): nothing here blurs, filters or blends.
const nt = { z:'main', ti:0, ri:0, res:false, land:true, pics:new Map(), want:'', shown:null, n:0, cb:{}, tabs:[], vm:null };
const NT_GO = '<svg viewBox="0 0 24 24"><path d="M7 3.5v17l13-8.5z"/></svg>', NT_SR = '<svg viewBox="0 0 24 24"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m15.5 15.5 5 5"/></svg>';
const ntCap = s => String(s || '').replace(/^./, c => c.toUpperCase());
const ntClub = s => String(s || '').replace(/^Manchester /, 'Man ').replace(/ (?:& Hove Albion|Hotspur|Wanderers)$/, '');

function ntBuild(){
  if ($('nt')) return;
  $('stage').insertAdjacentHTML('beforeend', `<div id="nt"><div id="ntPh"></div><div class="a" id="ntIc"></div>
  <div class="a" id="ntSh"></div><div class="a" id="ntRail"></div><div class="a" id="ntTile"><img src="lion.png" alt=""></div>
  <div class="a" id="ntMn"></div><div class="a" id="ntSr">${NT_SR}</div><div class="a nm" id="ntClk"></div>
  <div class="a" id="ntTx"><div id="ntOv"></div><div id="ntTi"></div><div id="ntDs"></div><div id="ntAc"></div></div>
  <div id="ntPl"><div class="a" id="ntPb">${NT_GO}</div><div class="a" id="ntSg"></div><div class="a nm" id="ntSm"></div></div>
  <div id="ntPg"><div class="a rt nm" style="top:388px"></div><div class="a br"><i></i></div><div class="a rt nm" style="top:668px"></div><svg class="a" viewBox="0 0 22 22" style="top:931px"><path d="m4 14 7-7 7 7"/></svg><svg class="a" viewBox="0 0 22 22" style="top:1002px"><path d="m4 8 7 7 7-7"/></svg></div></div>`);
}
const ntPut = (id, v, html) => { const el = $(id); if (el._v === v) return false; el._v = v; if (html) el.innerHTML = v; else el.textContent = v; return true; };

// ---- what is on the page: one shape for films, videos, apps, matches, highlights
const ntLines = l => l.filter(Boolean).map(x => `<bdi>${x}</bdi>`).join('<br>');
const ntDay = t => mdDay(t) + ', ' + mdHm(t);
function ntMatch(d){   // d: {h, a, hid, aid, hl, al, t, live, sc, clk, lg, rd, id, pic}
  const mine = id => FAV.some(f => f.id === id), club = [[d.h, d.hid || ''], [d.a, d.aid || '']]; if (!mine(d.hid) && mine(d.aid)) club.reverse();   // the followed team's photo first
  const [a, b] = d.sc || [], sc = d.live && a !== '' && a != null ? `<b class="sc">${esc(a)} – ${esc(b)}</b>` : '';
  return { raw:d, ov:d.lg, ti:`${ntClub(d.h)} v ${ntClub(d.a)}`, ds:d.live ? (sc || '<b class="sc">Live</b>') + ntLines([`<i class="lv"></i>${esc(d.clk || 'Live')}`]) : ntLines([esc(ntDay(d.t)), esc(d.rd || '')]),
    pic:d.pic ? { u:[d.pic] } : { club, seed:slHash(d.id) % 97, u:[d.hl, d.al].filter(Boolean) } };
}
function ntMdVm(m, btns){
  return Object.assign(ntMatch({ h:m.homeTeam.name, a:m.awayTeam.name, hid:/^e\d/.test(m.homeTeam.id) ? m.homeTeam.id : '', aid:/^e\d/.test(m.awayTeam.id) ? m.awayTeam.id : '', hl:m.homeTeam.logo, al:m.awayTeam.logo,
    t:Date.parse(m.date), live:isLive(m), sc:hlScore(m), clk:m.state.description === 'Half time' ? 'Half time' : liveClock(m), lg:m.league.name, rd:slRound(m.round), id:m.id }), { btns });
}
const ntResN = () => md.hls.length + md.res.length;
function ntResVm(i){
  const x = md.hls[i], m = x ? x.match : md.res[i - md.hls.length]; if (!m) return null;
  const [a, b] = hlScore(m), v = ntMdVm(m, [[x ? 'Watch the highlights' : 'See the line-ups', () => { mdCardOk(i); return true; }]]);
  v.ds = (a !== '' && a != null ? `<b class="sc">${esc(a)} – ${esc(b)}</b>` : '') + ntLines([esc(mdDay(Date.parse(m.date))), x ? esc([ntCap(x.source), x.channel].filter(Boolean).join(', ')) : '']);
  if (x && x.imgUrl) v.pic = { u:[x.imgUrl] };
  return v;
}
function ntItemVm(it){
  const btns = it.type === 'appscreen' ? [[`Open ${it.name}`, () => { openApp(); return true; }]] : buttonsFor(it), ep = it.cont && it.cont.ep;
  if (it.type === 'appscreen') return { ov:'App', ti:it.name, ds:'', btns, icon:it.src || (apps[ai] && apps[ai].pkg) || '', sm:'OK to open' };
  if (it.note) return { ov:'My List', ti:it.name, ds:ntLines(['Hold OK on a film or series to save it here,', 'or choose “+ My List” on its page.']), btns:[], icon:MYL };
  if (it.type === 'clip') {
    const p = String(it.description || '').split(' • '), ch = p.length > 1 ? p[0].split(' | ')[0] : '';
    slFrPick(it);
    return { ov:ch || it.srcLabel || 'Video', ti:cleanTitle(it.name), ds:ntLines([esc(p.length > 1 ? p.slice(1).filter(t => /[\p{L}\p{N}]/u.test(t)).join(', ') : p[0] || '')]), btns, pic:{ u:[slFrame(it), it.background, slSmall(it.background)] } };
  }
  const left = it.cont && String(it.cont.badge || '').replace(/^(\d+)m left/, '$1 min left');
  return { ov:it.ne ? 'New episode' : headOf(it), ti:it.name, btns, p:it.cont && it.cont.p, sm:it.cont ? [ep, left].filter(Boolean).join('  ·  ') : '',
    ds:ntLines([esc([kindOf(it), String(it.releaseInfo || '').replace(/[–-]$/, ''), it.imdbRating && '★ ' + it.imdbRating].filter(Boolean).join(', ')), it.ne ? esc(neShort(it)) : esc((it.genres || []).slice(0, 2).join(', '))]), pic:{ u:[it.background, it.poster].filter(Boolean) } };
}
const ntPeekI = () => nt.pk != null ? nt.pk : TD ? td.i : MD ? md.li : h;
const ntTdVm = x => ntMatch({ h:x.h, a:x.a, hid:x.m && /^e\d/.test(x.m.homeTeam.id) ? x.m.homeTeam.id : '', aid:x.m && /^e\d/.test(x.m.awayTeam.id) ? x.m.awayTeam.id : '',
    hl:x.hl, al:x.al, t:Date.parse(x.t), live:tdLive(x), sc:x.m ? hlScore(x.m) : null, clk:tdClock(x) === 'HT' ? 'Half time' : tdClock(x), lg:tdComp(x.comp), rd:[x.m && slRound(x.m.round), x.stad].filter(Boolean).join(', '), id:x.id, pic:slPic(x) ? tdPic(x, '1280*720') : '' });
const ntList = () => TD ? td.list : MD ? md.fx : items;
function ntVm(i){
  if (MD && nt.res) return ntResVm(i);
  const x = ntList()[i];
  if (TD) return !x ? { ov:'TOD', ti:todS.list ? 'No games in the next days' : 'Loading TOD’s football', ds:'', btns:td.btns, icon:TOD } : Object.assign(ntTdVm(x), { btns:td.btns });
  if (MD) return !x ? { ov:'Football', ti:(Object.keys(hs.sync).length || hs.esOk) ? 'No big matches in the next days' : 'Loading this week’s matches', ds:'', btns:[['Open SportzX', () => A.launch(MPKG)]], icon:MPKG } : ntMdVm(x, matchBtns(x));
  return x ? ntItemVm(x) : null;
}

// ---- the menu at the top: the groups of the list, or a match's other pages
function ntTabs(){
  if (TD || MD) {
    const t = [['Matches', () => { nt.res = false; nt.z = 'main'; }, () => !nt.res]];
    if (MD && ntResN()) t.push(['Results', () => { nt.res = true; nt.ri = 0; nt.z = 'main'; }, () => nt.res]);
    if (md.panel) { t.push([{ table:'Table', lineup:'Line-ups' }[md.panel.kind] || 'Match', () => {}, () => true]); t[0][2] = () => false; }   // on those two pages only: they are opened from the match
    return t;
  }
  const seen = []; items.forEach((x, i) => { if (x.type === 'appscreen' || x.note || x.type === 'clip') return; const g = headOf(x); if (!seen.some(s => s[0] === g)) seen.push([g, i]); });
  return seen.length < 2 ? [] : seen.slice(0, 5).map(([g, i], k) => [g === 'Continue watching' ? 'Continue' : g, () => { nt.z = 'main'; ntGo(i); }, () => ntPeekI() >= i && (k === seen.length - 1 || ntPeekI() < seen[k + 1][1])]);
}
const ntName = () => { const p = TD ? TOD : MD ? MPKG : heroPkg || NUVIO, a = apps.find(a => a.pkg === p); return a ? a.label : p === NUVIO ? 'Home' : p === TOD ? 'TOD' : (items[h] && items[h].srcLabel) || 'Lion'; };

const ntMenu = () => `<b><bdi>${esc(ntName())}</bdi>.</b>` + nt.tabs.map(t => `<span>${esc(t[0])}</span>`).join('');

// ---- drawing
function ntFit(el){ let f = 104; el.style.fontSize = f + 'px'; const ar = /[\u0600-\u06ff]/.test(el.textContent); el.classList.toggle('ar', ar); while (f > 50 && (el.scrollHeight > f * (ar ? 3.2 : 2.35) || el.scrollWidth > el.clientWidth + 1)) { f -= 6; el.style.fontSize = f + 'px'; } }
function ntShow(){
  if (!NITE) return; ntBuild();
  if (EC) return;
  if (nt.land && (MD || TD || items.length)) { nt.land = false; if (!ls.open) { zone = 'hero'; nt.z = 'main'; } }
  if (nt.res && (!MD || !ntResN())) nt.res = false;
  const n = nt.res ? ntResN() : ntList().length, i = nt.res ? (nt.ri = Math.min(nt.ri, n - 1)) : ntPeekI(), v = nt.vm = ntVm(i) || { ov:'', ti:'One moment', ds:'', btns:[] };
  ntPut('ntOv', v.ov); if (ntPut('ntTi', `<bdi>${esc(v.ti)}</bdi>`, true)) ntFit($('ntTi')); ntPut('ntDs', v.ds, true);
  ntPut('ntAc', v.btns.slice(1, 5).map(b => `<span>${esc(String(b[0]).replace(/^[★☆✓]\s*/, ''))}</span>`).join(''), true);
  $('ntPl').className = v.btns.length ? '' : 'no'; ntPut('ntSg', v.btns.length ? v.btns[0][0] : '');
  ntPut('ntSm', (v.p ? `<u><i style="width:${Math.max(2, Math.min(100, v.p))}%"></i></u>` : '') + `<span>${esc(v.sm || 'OK to ' + (/^(open|see)/i.exec((v.btns[0] || [''])[0]) || ['play'])[0].toLowerCase())}</span>`, true);
  const pg = $('ntPg').children, b = pg[1].firstChild, bh = Math.max(12, Math.min(184, 184 / Math.max(1, n) * 1.6)); $('ntPg').className = n > 1 ? '' : 'no';
  pg[0].textContent = pad(i + 1); pg[2].textContent = pad(n); b.style.height = bh + 'px'; b.style.top = (n > 1 ? (184 - bh) * i / (n - 1) : 0) + 'px'; pg[3].classList.toggle('off', i === 0); pg[4].classList.toggle('off', i >= n - 1);
  nt.tabs = ntTabs(); ntPut('ntMn', ntMenu(), true);
  ntIcon(v.icon); ntPic(v.pic); ntFocus();
  clearTimeout(nt.pre); nt.pre = setTimeout(() => { if (NITE && !EC) for (const j of [i + 1, i + 2, i - 1, i + 3, i + 4]) { const w = j >= 0 && j < n && ntVm(j); if (w && w.pic) ntGet(w.pic, false); } ntWarm(); }, 700);
}
// a little after landing on a page of titles: the first picture of the two football pages, so they are there when the sidebar gets to them
function ntWarm(){
  if (MD || TD || EC || Date.now() - (nt.warm || 0) < 18e5) return; nt.warm = Date.now();
  setTimeout(() => {
    if (!NITE || MD || TD || EC) { nt.warm = 0; return; }
    const F = md.focusId, T = td.id, has = p => apps.some(a => a.pkg === p);
    try { if (has(SPORTZX)) { mdBuild(); const m = md.fx[md.li]; if (m) ntGet(ntMdVm(m, []).pic, false); else nt.warm = 0; }
      if (has(TOD)) { tdBuild(); const x = td.list[td.i]; if (x) ntGet(ntTdVm(x).pic, false); } } catch(e) {}
    md.focusId = F; td.id = T;
  }, 6000);
}
// an app that shares nothing with Lion: its own one-colour logo, large and quiet
function ntIcon(pkg){ const el = $('ntIc'), a = pkg && apps.find(a => a.pkg === pkg), u = a && ecMono[pkg]; ntPut('ntIc', u ? `<u style="-webkit-mask-image:url(${u});mask-image:url(${u})"></u>` : '', true); }
function ntFocus(){
  if (!NITE || !$('nt')) return;
  const pk = md.panel && (MD || TD) ? md.panel.kind : ''; if (nt.pan !== pk) { nt.pan = pk; nt.tabs = ntTabs(); ntPut('ntMn', ntMenu(), true); }
  const menu = zone === 'apps', top = !menu && nt.z === 'top', B = TD ? td.bi : MD ? md.bi : bi, b = nt.res ? 0 : B, c = (menu ? 'menu' : top ? 'top' : '') + (b > 0 ? ' act' : '');
  if ($('nt').className !== c) $('nt').className = c;
  ntRail();
  [...$('ntAc').children].forEach((el, i) => el.classList.toggle('on', !menu && !top && i + 1 === b));
  const T = nt.tabs; [...$('ntMn').children].forEach((el, i) => { if (i) { el.classList.toggle('on', top && i - 1 === nt.ti); el.classList.toggle('cur', !top && !!(T[i - 1] && T[i - 1][2] && T[i - 1][2]())); } });
  $('ntSr').classList.toggle('on', top && nt.ti === T.length);
}
let ntIcT = '';
function ntRail(){
  const k = apps.map(a => a.pkg).join(); if (ntIcT !== k) { ntIcT = k; ecIcons().then(() => { if (NITE) { ntFocus(); if (!EC) ntShow(); } }); }
  const n = apps.length, g = Math.min(93, 600 / Math.max(1, n - 1)), t = 508 - (n - 1) * g / 2;
  ntPut('ntRail', apps.map((a, j) => `<i style="top:${t + j * g}px">${a.virtual ? EC_LIST : ecMono[a.pkg] ? `<u style="-webkit-mask-image:url(${ecMono[a.pkg]});mask-image:url(${ecMono[a.pkg]})"></u>` : `<em>${esc([...String(a.label)][0] || '')}</em>`}<b><bdi>${esc(a.label)}</bdi></b></i>`).join('') + `<i style="top:949px">${EC_SET}<b>Settings</b></i>`, true);
  [...$('ntRail').children].forEach((el, j) => { el.classList.toggle('f', zone === 'apps' && j === Math.min(ai, n)); el.classList.toggle('on', j === ai && j < n); });
}
setInterval(() => { if (NITE && $('nt')) { const d = new Date(); ntPut('ntClk', pad(d.getHours()) + ':' + pad(d.getMinutes())); } }, 1000);

// ---- the picture: asked for once, kept by the TV; the ones next to it are made ahead
window.onNtPic = (id, u) => { const f = nt.cb[id]; delete nt.cb[id]; if (f) f(u); };
function ntGet(p, now){
  const k = JSON.stringify(p), e = nt.pics.get(k); if (e && (e.u !== undefined || (!now || e.now))) return e;
  const o = e || { fs:[] }; o.now = now; nt.pics.set(k, o);
  if (typeof A.ntPic !== 'function') { o.u = ''; return o; }
  const id = 'n' + (++nt.n); nt.cb[id] = u => {
    if (u === null) { o.now = false; if (nt.want === k) { nt.pics.delete(k); ntPic(p); } else if (o.fs.length) { nt.pics.delete(k); o.fs.splice(0).forEach(f => f(null)); } return; }     // skipped: the remote was moving
    if (o.u === undefined || u) o.u = u; o.now = false; if (!u) setTimeout(() => nt.pics.delete(k), 6e4);   // no answer: try again in a minute
    if (nt.want === k) ntPaint(o.u); o.fs.splice(0).forEach(f => f(o.u)); };                              // fs: whoever else waits for it (blocks.js)
  A.ntPic(id, k, now); return o;
}
function ntPic(p){
  const k = p ? JSON.stringify(p) : ''; if (nt.want === k) return; nt.want = k; clearTimeout(nt.pt); clearTimeout(nt.ct);
  if (!k) { ntPaint(''); return; }
  const e = nt.pics.get(k); if (e && e.u !== undefined) { ntPaint(e.u); return; }
  nt.pt = setTimeout(() => { if (nt.want === k) { const e = ntGet(p, true); if (e.u !== undefined) ntPaint(e.u); } }, 160);   // while the remote runs through the list nothing is fetched
  nt.ct = setTimeout(() => { if (nt.want === k) ntPaint(''); }, 420);                                                         // never another title's picture for long
}
function ntPaint(u){
  if (nt.shown === u) return; nt.shown = u; clearTimeout(nt.ct);
  const out = () => [...$('ntPh').children].forEach(o => { if (o.classList.contains('out')) return; o.classList.add('out'); setTimeout(() => o.remove(), 300); });
  if (!u) { out(); return; }
  const im = new Image(); im.onload = () => { if (nt.shown !== u) return; out(); const d = document.createElement('div'); d.style.backgroundImage = `url("${u}")`; $('ntPh').append(d); };
  im.onerror = () => { if (nt.shown === u) { nt.shown = null; out(); nt.pics.delete(nt.want); } }; im.src = u;    // the TV cleaned its cache
}

// ---- hooks: whatever Slant would draw, Night draws here
{ const H = ctHome; ctHome = function(it){ if (NITE) { nt.pk = null; ntShow(); } else H(it); }; }
{ const M = ctMatch; ctMatch = function(...a){ if (NITE) { nt.pk = null; ntShow(); } else M(...a); }; }
{ const P = ctPeek; ctPeek = function(i){ if (NITE) { nt.pk = i; ntShow(); } else P(i); }; }
{ const F = slFrSet; slFrSet = function(id){ if (NITE) { if (SL.clip && items[h] && slVid(items[h]) === id) ntShow(); } else F(id); }; }

// ---- the remote
function ntGo(x){
  const T = TD, M = MD, src = items;
  if (TD) { td.i = x; td.id = td.list[x].id; td.bi = 0; } else if (MD) { md.li = x; md.focusId = md.fx[x].id; md.bi = 0; } else { h = x; bi = 0; }
  slMove(x, () => { nt.pk = null; if (T !== TD || M !== MD || src !== items) return; if (TD) tdHeroNow(); else if (MD) mdSel(md.li); else renderHero(); });
}
function ntRailKey(k){
  const n = apps.length; nt.res = false;
  if (k === 'up' && ai > 0) { ai = Math.min(ai, n) - 1; dockFocus(); }
  else if (k === 'down' && ai < n) { ai++; if (!onGear()) dockFocus(); }
  else if (k === 'right' || k === 'back') {
    if (k === 'back' && ai !== nuvioIdx) { ai = nuvioIdx; nt.land = true; dockFocus(); setTimeout(() => { if (nt.land && NITE && !EC) ntShow(); }, 220); return; }   // Back = home, straight onto its page
    if (onGear() || !n) { openApp(); return; }
    const a = apps[ai], here = a.pkg === EC_PKG && ecCan() ? EC : TD || MD ? a.pkg === MPKG : a.pkg === (heroPkg || NUVIO);
    if (here) { zone = 'hero'; nt.z = 'main'; ec.z = 'main'; bi = md.bi = td.bi = 0; } else nt.land = true;                 // still loading: it opens when it is here
  }
  else if (k === 'ok') openApp();
  else if (k === 'play') { if (EC) ecDock(k); else ntAct(0); }
}
function ntAct(i){
  const v = nt.vm, b = v && v.btns[i]; if (!b) return;
  if (b[1]() === false) toast(`Couldn't open it`);
  if (!EC && !md.panel && nt.vm === v) ntShow();                                  // "+ My List" becomes "On My List"
}
function ntKey(k){
  if (zone === 'apps') { ntRailKey(k); return; }
  if (md.panel && (MD || TD)) { slKey(k); if (!md.panel) ntShow(); return; }
  if (nt.z === 'top') {
    const n = nt.tabs.length;
    if (k === 'back' || k === 'down') nt.z = 'main'; else if (k === 'left' && nt.ti > 0) nt.ti--; else if (k === 'right' && nt.ti < n) nt.ti++;
    else if (k === 'ok') { if (nt.ti >= n) { nt.z = 'main'; openSearch(); } else { nt.tabs[nt.ti][1](); if (!md.panel) ntShow(); } }
    return;
  }
  if (nt.res) {
    if (k === 'up' && nt.ri > 0) { nt.ri--; ntShow(); } else if (k === 'down' && nt.ri < ntResN() - 1) { nt.ri++; ntShow(); } else if (k === 'up') { nt.z = 'top'; nt.ti = 1; }
    else if (k === 'back') { nt.res = false; ntShow(); } else if (k === 'left') zone = 'apps'; else if (k === 'ok' || k === 'play') ntAct(0);
    return;
  }
  if (k !== 'up' && k !== 'down') slFlush();
  const L = ntList(), i = ntPeekI(), b = TD ? td.bi : MD ? md.bi : bi, n = nt.vm ? Math.min(5, nt.vm.btns.length) : 0, set = x => { if (TD) td.bi = x; else if (MD) md.bi = x; else bi = x; };
  if (k === 'up') { if (i > 0) ntGo(i - 1); else { slFlush(); nt.z = 'top'; nt.ti = Math.max(0, nt.tabs.findIndex(t => t[2] && t[2]())); if (!nt.tabs.length) nt.ti = 0; } }
  else if (k === 'down') { if (i < L.length - 1) ntGo(i + 1); }
  else if (k === 'right') { if (b < n - 1) set(b + 1); }
  else if (k === 'left') { if (b > 0) set(b - 1); else zone = 'apps'; }
  else if (k === 'back') { if (b > 0) set(0); else zone = 'apps'; }
  else if (k === 'ok') ntAct(b);
  else if (k === 'play') ntAct(0);
}
// Home button, closing Settings, changing to this style: onto the page, not the sidebar
function ntHome(){ if (!NITE) return; nt.land = true; nt.z = 'main'; nt.res = false; if (items.length && !MD && !TD && !EC) ntShow(); }
