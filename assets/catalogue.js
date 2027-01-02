// Catalogue style (mockups-v2: nh3.html?v=d for Home, nh5.html?o=1 + nh6.html?c=1 for SportzX/TOD/TizenTube): a white gallery.
// Runs on Slant's logic (SLANT and CAT are both true) but never builds Slant's slabs: slScene returns early when CAT.
// Made for old boxes: the wall, the frame and its shadow never move or change. A press swaps one picture inside a still
// rectangle (or two crests), some text, and the index's underline. No blur, no fades over the screen, no transforms.
const CT = { pic:'', want:'', ix:'', m:null };
// the index under a match: the time today, the weekday and time on other days
const ctWhen = t => (new Date(t).toDateString() === new Date().toDateString() ? '' : new Date(t).toLocaleDateString('en-GB', { weekday:'short' }) + ' ') + mdHm(t);
const ctTwo = n => (n < 9 ? '0' : '') + (n + 1);
function ctEl(){
  let c = $('ct');
  if (!c) {
    $('slv').insertAdjacentHTML('afterbegin', '<div id="ct"><div class="ct-fr"><i></i><div class="ct-sp"><div class="h"><img alt=""><b></b><small>Home</small></div><div class="a"><img alt=""><b></b><small>Away</small></div><u></u><em>v</em></div></div><div class="ct-no"></div><div class="ct-ix"></div></div>');
    c = $('ct');
  }
  return c;
}
// the picture in the frame changes only once the new one is ready, so the frame never flashes empty
function ctPic(u){
  const el = ctEl().querySelector('.ct-fr > i'); CT.want = u;
  if (CT.pic === u) return;
  if (!u) { CT.pic = ''; el.style.backgroundImage = 'none'; return; }
  const im = new Image(); im.onload = im.onerror = () => { if (CT.want !== u) return; CT.pic = u; el.style.backgroundImage = attrUrl(u); }; im.src = u;
}
// the index along the bottom: at most 8 entries around the open one; rebuilt only when that window moves
function ctIx(rows, sel, key){
  const el = ctEl().querySelector('.ct-ix'), n = rows.length, W = 8, s = Math.max(0, Math.min(sel - 3, n - W)), k = key + '|' + s + '|' + n;
  if (CT.ix !== k) { CT.ix = k; el.innerHTML = n > 1 ? rows.slice(s, s + W).map(r => `<div><b>${esc(r[0])}</b><bdi>${esc(r[1])}</bdi></div>`).join('') : ''; }
  [...el.children].forEach((d, j) => d.classList.toggle('on', s + j === sel));
}
// Home, My List, YouTube, plain apps
function ctHome(it){
  if (!it) return;
  const v = $('slv'), c = ctEl(), app = it.type === 'appscreen', clip = it.type === 'clip', no = c.querySelector('.ct-no');
  v.classList.remove('sh', 'yt1', 'yt4'); v.dataset.ct = app ? 'a' : clip ? 'y' : 'n';
  ctPic(app || it.note ? '' : clip ? slFrame(it) : it.poster || it.background || '');
  no.className = 'ct-no'; no.textContent = app || it.note ? '' : 'No. ' + ctTwo(h);
  ctIx(app ? [] : items.map((x, k) => [ctTwo(k), x.type === 'clip' ? cleanTitle(x.name) : x.name]), h, 'h|' + heroPkg + '|' + (items[0] ? items[0].name : ''));
}
// a match (SportzX, TOD): the frame split in two, one half per club, a line in the league's colour between them (K1)
function ctMatch(kind, list, i, d){
  const v = $('slv'), c = ctEl(), x = list[i], sp = c.querySelector('.ct-sp'), no = c.querySelector('.ct-no');
  CT.m = [kind, list, d]; v.dataset.ct = 'm';
  if (!x) { sp.style.visibility = 'hidden'; no.textContent = ''; ctIx([], 0, kind); return; }
  sp.style.visibility = ''; sp.style.setProperty('--l', d.col(x));
  const im = sp.querySelectorAll('img'), nm = sp.querySelectorAll('b'), hl = d.hl(x) || '', al = d.al(x) || '';
  if (im[0].getAttribute('src') !== hl) im[0].src = hl; if (im[1].getAttribute('src') !== al) im[1].src = al;
  nm[0].textContent = d.h(x); nm[1].textContent = d.a(x);
  const t = d.t(x), sc = d.sc(x) || ['', ''], a = sc[0], b = sc[1];
  if (d.live(x)) { no.className = 'ct-no lv'; no.innerHTML = (a !== '' && a != null ? `${esc(a)} – ${esc(b)}` : 'Live') + `<small>${esc(d.clk(x))}</small><span class="dot"></span>`; }
  else { no.className = 'ct-no'; no.textContent = mdHm(t); }
  $('slM').innerHTML = [esc(d.lg(x)), esc(d.rd(x) || ''), d.live(x) ? '<i>Live now</i>' : esc(mdDay(t))].filter(Boolean).join(' &nbsp;·&nbsp; ');
  ctIx(list.map(g => [d.live(g) ? 'LIVE' : ctWhen(d.t(g)), tkCode(d.h(g)) + ' – ' + tkCode(d.a(g))]), i, kind + '|' + (list[0] ? d.id(list[0]) : ''));
}
// while the remote moves: the picture, the number, the title and the index change at once; the rest follows when it rests (Slant's slMove timer)
function ctPeek(i){
  if (TD || MD) {
    if (!CT.m) return; const [kind, list, d] = CT.m, x = list[i]; ctMatch(kind, list, i, d);
    if (x) $('slH').innerHTML = `<h1>${esc(d.h(x))}<em>v</em>${esc(d.a(x))}</h1>`;
  } else if (items[i]) {
    const it = items[i]; ctHome(it); $('slH').dataset.u = ''; $('slH').innerHTML = `<h1>${esc(it.type === 'clip' ? cleanTitle(it.name) : it.name)}</h1>`;
  }
}
// hooks into Slant's screens
{ const H = slHome; slHome = function(it){ H(it); if (CAT) ctHome(it); }; }
{ const M = slMatch; slMatch = function(kind, list, i, d){ M(kind, list, i, d); if (CAT) ctMatch(kind, list, i, d); }; }
{ const F = slFrSet; slFrSet = function(id){ F(id); if (CAT && SL.clip && items[h] && slVid(items[h]) === id) ctPic(slFrame(items[h])); }; }
// Light (default) or Dark (pref ctDark = '1'): only colours change, set once on #stage
const ctDark = () => { try { return A.getPref('ctDark') === '1'; } catch(e) { return false; } };
function ctTheme(){ $('stage').classList.toggle('ctd', NITE || BLK || ctDark()); $('stage').classList.toggle('bkd', BLK && typeof bkDark === 'function' && bkDark()); }
function ctDarkToggle(){ try { A.setPref('ctDark', ctDark() ? '' : '1'); } catch(e) {} ctTheme(); }
try { ctTheme(); } catch(e) {}   // again from the main script, once the TV bridge is ready
// ---------- Search (mockups-v2/nh7.html?v=c, "S3 Entry"): the chosen result framed with its entry, the keys on the right, every result as the index.
// Keys: the same 6-column keyboard; down from its last row goes into the results; left/right walk all results in order; up goes back to the keys.
const CT_SRK = { films:'Film', yt:'Video', apps:'App', teams:'Team', rec:'Recent', mine:'My List' };
function ctSrList(){ const L = []; sr.secs.forEach((s, si) => s.items.forEach((it, ci) => L.push({ it, si, ci, lb:CT_SRK[s.id] || s.title }))); return L; }
function ctSrEl(){
  let c = $('ctS');
  if (!c) { $('srch').insertAdjacentHTML('afterbegin', '<div id="ctS"><div class="cs-fr"><i></i><img alt=""></div><div class="cs-ent"><div class="cs-k"></div><h2></h2><div class="cs-m"></div><p></p><div class="cs-h"></div></div><div class="cs-ix"></div></div>'); c = $('ctS'); }
  return c;
}
function ctSrPic(u, icon){
  const c = ctSrEl(), i = c.querySelector('.cs-fr > i'), im = c.querySelector('.cs-fr > img');
  im.style.display = icon ? '' : 'none'; if (icon && im.getAttribute('src') !== icon) im.src = icon;
  i._w = u; if (i._u === u) return;
  if (!u) { i._u = ''; i.style.backgroundImage = 'none'; return; }
  const p = new Image(); p.onload = p.onerror = () => { if (i._w !== u) return; i._u = u; i.style.backgroundImage = attrUrl(u); }; p.src = u;
}
function ctSearch(){
  const c = ctSrEl();
  $('srQ').innerHTML = sr.q ? `<span>${esc(sr.q)}</span><i></i>` : '<span class="ph">Type a title</span><i></i>';
  const ka = sr.kr === 6 ? srAct() : -1;
  [...$('srKb').children].forEach((el, i) => el.classList.toggle('on', sr.zone === 'kb' && (i < 36 ? sr.kr < 6 && i === sr.kr * 6 + sr.kc : i - 36 === ka)));
  const L = ctSrList(), cur = sr.zone === 'res' ? Math.max(0, L.findIndex(x => x.si === sr.si && x.ci === (sr.ci[sr.si] || 0))) : -1, x = L[Math.max(0, cur)];
  const fr = c.querySelector('.cs-fr'), K = c.querySelector('.cs-k'), H2 = c.querySelector('h2'), M = c.querySelector('.cs-m'), P = c.querySelector('p'), Hn = c.querySelector('.cs-h');
  const two = n => (n < 9 ? '0' : '') + (n + 1);
  if (!x) {
    const wait = sr.secs.find(s => !s.items.length && s.wait);
    fr.className = 'cs-fr none'; ctSrPic('');
    K.textContent = 'Search'; H2.textContent = sr.q.trim() ? (wait ? wait.wait : 'Nothing found') : 'What would you like to watch?';
    M.textContent = sr.q.trim() ? '' : 'Films, series, YouTube, apps and teams'; P.textContent = ''; Hn.textContent = 'Press the mic button on the remote to speak';
  } else {
    const it = x.it; K.textContent = cur >= 0 ? `${x.lb} · result ${two(cur)} of ${L.length}` : sr.q.trim() ? 'Best match' : x.lb;
    let t = '', m = '', d = '', pic = '', icon = '', shape = 'tall', h = 'OK opens it';
    if (it.k === 'film') { const f = it.m; t = f.name; ctSrMore(f); pic = f.poster || f.background || '';
      m = [f.imdbRating && '★ ' + f.imdbRating, f.releaseInfo, f.type === 'series' ? 'Series' : 'Film', (f.genres || []).slice(0, 2).join(' / ')].filter(Boolean).join('  ·  ');
      d = f.description || ''; h = (mlHas(f.id) ? 'In My List · ' : '') + 'OK opens it · hold OK to ' + (mlHas(f.id) ? 'remove it from' : 'save it to') + ' My List'; }
    else if (it.k === 'yt') { const v = it.v; t = v.title; pic = `https://i.ytimg.com/vi/${v.id}/hqdefault.jpg`; shape = 'wide'; m = [v.ch, v.len, v.age].filter(Boolean).join('  ·  '); h = 'OK plays it on TizenTube'; }
    else if (it.k === 'app') { t = it.a.label; icon = it.a.icon || ''; shape = 'sq'; m = 'App on this TV'; }
    else if (it.k === 'gp') { t = it.g.name; icon = it.g.icon || ''; shape = 'sq'; m = ['On Google Play', it.g.rating && '★ ' + it.g.rating].filter(Boolean).join('  ·  '); h = 'OK opens it on Google Play'; }
    else if (it.k === 'team') { t = it.t.name; icon = it.t.logo || ''; shape = 'sq'; m = [it.t.lg, srNext(it.t.id)].filter(Boolean).join('  ·  '); h = 'OK ' + (isFav(it.t) ? 'unfollows' : 'follows') + ' the team'; }
    else if (it.k === 'rec') { t = it.q; shape = 'none'; m = 'A recent search'; h = 'OK searches for it again'; }
    fr.className = 'cs-fr ' + shape; ctSrPic(pic, icon);
    H2.textContent = t; M.textContent = m; P.textContent = d; Hn.textContent = h;
  }
  // the index: up to 9 around the chosen one, rebuilt only when that window moves
  const ix = c.querySelector('.cs-ix'), n = L.length, W = 9, s = Math.max(0, Math.min(Math.max(0, cur) - 4, n - W));
  const nm = y => y.it.k === 'film' ? y.it.m.name : y.it.k === 'yt' ? y.it.v.title : y.it.k === 'app' ? y.it.a.label : y.it.k === 'gp' ? y.it.g.name : y.it.k === 'team' ? y.it.t.name : y.it.q;
  const key = L.map(nm).join('|') + '|' + s;
  if (ix._k !== key) { ix._k = key; ix.innerHTML = L.slice(s, s + W).map((y, j) => `<div><b>${esc(y.lb)} ${two(s + j)}</b><bdi>${esc(nm(y))}</bdi></div>`).join(''); }
  [...ix.children].forEach((el, j) => el.classList.toggle('on', s + j === cur));
}
// search results come without a description: the one in focus gets its details once the remote rests on it
const CT_SRD = {};
function ctSrMore(f){
  if (f.description || !f.id || CT_SRD[f.id]) return; clearTimeout(ctSrMore.t);
  ctSrMore.t = setTimeout(() => { CT_SRD[f.id] = 1; cinemeta(f.type, f.id, f.name).then(m => { if (!m) return;
    ['description', 'imdbRating', 'genres', 'releaseInfo'].forEach(k => { if (m[k] && !(f[k] && f[k].length)) f[k] = m[k]; }); if (sr.open && CAT) ctSearch(); }).catch(() => { delete CT_SRD[f.id]; }); }, 350);
}
function ctSrKey(k){
  if (sr.zone === 'kb') {
    if (k === 'down' && sr.kr === 6) { const f = srFilled(); if (f.length) { sr.zone = 'res'; sr.si = f[0]; sr.ci[sr.si] = 0; } ctSearch(); return true; }
    if (k === 'right' && (sr.kr === 6 ? srAct() === SR_ACT.length - 1 : sr.kc === 5)) return true;   // nothing to the right of the keys
    return false;
  }
  const L = ctSrList(), cur = L.findIndex(x => x.si === sr.si && x.ci === (sr.ci[sr.si] || 0));
  const go = i => { const y = L[i]; if (!y) return; sr.si = y.si; sr.ci[y.si] = y.ci; };
  if (k === 'left') { if (cur > 0) go(cur - 1); }
  else if (k === 'right') { if (cur < L.length - 1) go(cur + 1); }
  else if (k === 'up' || k === 'back') { sr.zone = 'kb'; sr.kr = 6; }
  else if (k === 'down') {}
  else return false;
  ctSearch(); return true;
}

// ---------- Ask Lion in Catalogue (A1 "Curator's note", 26 Nov): the request quoted large while Gemini works;
// the pick as Home's entry (framed picture, details, the reason as a note), the picks along the bottom index.
// One skeleton per screen; moving only swaps text and a preloaded picture.
const CT_LV = '<span class="cc-lv">' + [10, 22, 16, 28, 12, 20, 8].map(h => `<u style="height:${h}px"></u>`).join('') + '</span>';
function ctCgTop(){ const d = new Date(); return `<div class="cc-top"><img src="lion.png" alt=""><span>ASK LION</span><b>${pad(d.getHours())}:${pad(d.getMinutes())}<small>${d.toLocaleDateString('en-GB', { weekday:'short', day:'numeric', month:'short' }).replace(',', '')}</small></b></div>`; }
function ctCgSkel(el, mode, html){
  let c = el.firstChild;
  if (!c || !c.classList || !c.classList.contains('ctc') || c.dataset.m !== mode) { el.innerHTML = `<div class="ctc" data-m="${mode}">${ctCgTop()}${html}</div>`; c = el.firstChild; }
  return c;
}
function ctCgPic(c, u, shape){
  const f = c.querySelector('.cc-fr'), im = f.querySelector('img');
  f.className = 'cc-fr ' + (u ? shape : 'none');
  if (!u || im.dataset.u === u) return;
  im.dataset.u = u; const pre = new Image();
  pre.onload = pre.onerror = () => { if (im.dataset.u === u) im.src = u; }; pre.src = u;
}
function ctCgQ(q){ return q ? `“${cgGold(q)}”` : '<span class="ph">Say what you’d like to watch…</span>'; }
function ctCg(btns){
  const el = $('cg'), ph = cg.phase;
  if (ph === 'listen' || ph === 'work' || ph === 'say') {
    const c = ctCgSkel(el, 'ask', `<div class="cc-rq"><div class="cc-k"></div><div class="cc-qt"></div></div><div class="cc-hd"><div class="cc-k">What I heard</div><div class="cc-rows"></div></div><div class="cc-wk"><div class="cc-k"></div><div class="cc-st"></div></div>`);
    c.querySelector('.cc-rq .cc-k').innerHTML = (ph === 'listen' ? 'Listening ' : ph === 'work' ? 'You asked ' : 'You asked') + (ph !== 'say' ? CT_LV : '');
    const qt = c.querySelector('.cc-qt'), qh = ctCgQ(cg.q); if (qt.innerHTML !== qh) { qt.innerHTML = qh; qt.dir = cgDir(cg.q) ? 'rtl' : 'auto'; }
    const conds = cgConds();
    c.querySelector('.cc-hd').style.visibility = conds.length ? '' : 'hidden';
    c.querySelector('.cc-rows').innerHTML = conds.map(x => `<div><small>${esc(x[0])}</small><span${cgDir(x[1])}>${esc(x[1])}</span></div>`).join('');
    c.querySelector('.cc-wk .cc-k').textContent = ph === 'say' ? 'Lion says' : (cg.steps.length || ph === 'work') ? 'Working on it' + (ph === 'work' && cg.t0 ? ' · ' + Math.round((Date.now() - cg.t0) / 1000) + ' s' : '') : '';
    if (ph === 'say') c.querySelector('.cc-st').innerHTML = `<div class="cc-say"${cgDir(cg.msg)}>${esc(cg.msg)}</div>${btns('cc-bt')}`;
    else {
      const rows = cg.steps.map((s, i) => `<div class="${s.now ? 'now' : 'ok'}"><i>${ctTwo(i)}</i>${esc(s.label)}${s.now ? '…' : ''}${s.n ? `<span>${s.n} ${esc(s.unit)}</span>` : ''}</div>`);
      if (ph === 'work' && !cg.done) rows.push(`<div class="now"><i>${ctTwo(rows.length)}</i>${/^Previously/.test(cg.q) ? 'Writing the recap' : 'Choosing for you'}…</div>`);
      c.querySelector('.cc-st').innerHTML = rows.slice(-5).join('') + (ph === 'listen' ? '<div class="cc-tip">Back to cancel</div>' : '');
    }
    return;
  }
  if (ph === 'pick') {
    const c = ctCgSkel(el, 'pick', `<div class="cc-fr"><i></i><img alt=""></div><div class="cc-ent"><div class="cc-k"></div><h2></h2><div class="cc-m"></div><div class="cc-note"><small>WHY THIS ONE</small><div></div></div><div class="cc-b"></div></div><div class="cc-ask"><div class="cc-k">You asked</div><div class="cc-aq"></div><div class="cc-tip"></div></div><div class="cc-ix"></div>`);
    const P = cg.picks, p = P[cg.pi] || {};
    ctCgPic(c, p.yt ? (p.background || p.poster) : (p.poster || p.background), p.yt ? 'wide' : 'tall');
    c.querySelector('.cc-ent .cc-k').textContent = (cg.note && cg.pi === 0 ? cg.note : 'Lion’s pick') + (P.length > 1 ? ` · ${cg.pi + 1} of ${P.length}` : '');
    c.querySelector('h2').textContent = p.name || '';
    c.querySelector('.cc-m').textContent = p.meta || '';
    const nt = c.querySelector('.cc-note div'); nt.textContent = p.reason || ''; nt.dir = cgDir(p.reason) ? 'rtl' : 'auto';
    c.querySelector('.cc-note').style.display = p.reason ? '' : 'none';
    c.querySelector('.cc-b').innerHTML = btns('cc-bt');
    const aq = c.querySelector('.cc-aq'); aq.textContent = `“${cg.q}”`; aq.dir = cgDir(cg.q) ? 'rtl' : 'auto';
    c.querySelector('.cc-tip').textContent = P.length > 1 ? (cg.zone === 'ix' ? 'Left and right for the other picks · up for the buttons' : 'Down for the other picks') : '';
    c.querySelector('.cc-ix').innerHTML = P.length > 1 ? P.map((x, i) => `<div class="${i === cg.pi ? 'on' : ''}${i === cg.pi && cg.zone === 'ix' ? ' f' : ''}"><b>PICK ${i + 1}</b>${esc(x.name)}</div>`).join('') : '';
    return;
  }
  if (ph === 'recap') {
    const r = cg.recap, range = r.lines.length ? `${r.lines[0].episode}${r.lines.length > 1 ? '–' + r.lines[r.lines.length - 1].episode.replace(/^S\d+\s*/, '') : ''}` : '';
    const c = ctCgSkel(el, 'recap', `<div class="cc-fr"><i></i><img alt=""></div><div class="cc-ent cc-rec"><div class="cc-k"></div><h2></h2><div class="cc-m"></div><div class="cc-body"></div><div class="cc-b"></div><div class="cc-src">Written by ${cgWho()} from the episode summaries · nothing after where you stopped</div></div>`);
    ctCgPic(c, r.poster || r.background || '', r.poster ? 'tall' : 'wide');
    c.querySelector('.cc-k').textContent = 'Previously on' + (range ? ' · ' + range : '');
    c.querySelector('h2').textContent = r.name || '';
    c.querySelector('.cc-m').textContent = `You stopped ${r.part ? 'in' : 'before'} S${r.season} E${r.episode}${r.title ? ' · ' + r.title : ''}`;
    const b = c.querySelector('.cc-body'); b.textContent = r.paragraph || ''; b.dir = cgDir(r.paragraph) ? 'rtl' : 'auto';
    c.querySelector('.cc-b').innerHTML = btns('cc-bt');
  }
}
// the remote on the picks: buttons left/right; down to the index of picks (left/right walk them); up or OK back to the buttons
function ctCgKey(k){
  if (cg.phase !== 'pick' || cg.picks.length < 2) { if (cg.zone === 'ix') cg.zone = 'btn'; return false; }
  if (cg.zone === 'ix') {
    if (k === 'left' || k === 'right') cg.pi = (cg.pi + (k === 'right' ? 1 : cg.picks.length - 1)) % cg.picks.length;
    else if (k === 'up' || k === 'ok') { cg.zone = 'btn'; cg.bi = 0; }
    else return false;
    cgRender(); return true;
  }
  if (k === 'down') { cg.zone = 'ix'; cgRender(); return true; }
  if (k === 'up') return true;
  return false;
}
function ctCgList(p){ mlToggle({ imdb:p.id, type:p.type, name:p.name, poster:p.poster, background:p.background, logo:p.logo }); cgRender(); }

// ---------- Standings (B4 "Between them") and Lineups (B3 wide pitch with B4's framed portraits) in Catalogue (26 Nov).
// Drawn once per panel into #ctP; moving only toggles classes / rewrites the small caption.
const CP = { sig:null, full:false, f:0, rows:[], A:null, B:null, st:null, lu:null };
function ctPEl(){ let p = $('ctP'); if (!p) { $('slv').insertAdjacentHTML('beforeend', '<div id="ctP"></div>'); p = $('ctP'); } return p; }
function ctPanCtx(){ const g = TD ? td.list[td.i] : null, m = (md.panel && md.panel.m) || (g ? g.m : md.fx[md.li]); return { g, m }; }
const ctZn = (st, p) => { const z = stZone(st, p); return z ? ST_ZN[z] : ''; };
function ctTRow(r, me, i){
  return `<div class="r${me ? ' me' : ''}" data-i="${i}"><i>${pad(r.p)}</i><img src="${esc(r.logo + (me && (NITE || ctDark()) && /espncdn/.test(r.logo) ? '&ink=1' : ''))}" alt=""><span>${esc(r.n)}</span><em>${r.g}</em><em>${stGd(r.gd)}</em><b>${r.pts}</b></div>`;
}
function ctTable(){
  const P = md.panel, el = ctPEl(), st = P.st || null, { g, m } = ctPanCtx();
  if (CP.sig !== (st || P.html)) {
    CP.sig = st || P.html; CP.full = false; CP.st = st;
    const rows = CP.rows = st ? st.g.rows : [];
    CP.A = st ? ttFind(rows, m.homeTeam) : null; CP.B = st ? ttFind(rows, m.awayTeam) : null;
    CP.f = Math.max(0, rows.indexOf(CP.A || CP.B));
  }
  const st2 = CP.st, rows = CP.rows, A = CP.A, B = CP.B;
  if (!st2) { el.className = 'tab'; el.innerHTML = `<div class="cp-msg"><div class="cp-k">Standings</div><h2>${esc(String(P.html || '').replace(/<[^>]+>/g, '') || 'No table for this competition yet')}</h2></div>`; return; }
  const lg = g ? g.comp : st2.m.league.name, gn = String(st2.g.name || '').replace(/^Grp\.?\s+/i, 'Group '), title = gn && gn !== st2.m.league.name ? (/^group /i.test(gn) ? lg + ' · ' : '') + gn : lg;
  const me = r => r === A || r === B;
  let list = '';
  if (!CP.full) {
    const lo = Math.min(...[A, B].filter(Boolean).map(r => r.p)), hi = Math.max(...[A, B].filter(Boolean).map(r => r.p));
    let pick = rows.filter(r => r.p >= lo && r.p <= hi);
    if (A && B && pick.length > 12) pick = [...pick.slice(0, 5), null, ...pick.slice(-5)];
    if (!(A && B)) pick = rows.filter(r => Math.abs(r.p - lo) <= 4);
    list = pick.map(r => r ? ctTRow(r, me(r), rows.indexOf(r)) : `<div class="gap">· · · ${hi - lo - 9} more · · ·</div>`).join('');
  } else {
    const s = Math.max(0, Math.min(CP.f - 6, rows.length - 13)), win = rows.slice(s, s + 13);
    list = win.map((r, k) => { const p = r.p, z = ctZn(st2, p), zp = p > 1 ? ctZn(st2, p - 1) : null;
      return (z !== zp && (z || zp !== null) ? `<div class="zn">${esc(z || 'Mid-table')}</div>` : '') + ctTRow(r, me(r), s + k).replace('class="r', `class="r${s + k === CP.f ? ' f' : ''}`); }).join('');
  }
  let big, sub;
  if (A && B) {
    const pl = Math.abs(A.p - B.p), pd = Math.abs(A.pts - B.pts);
    big = `${pl} place${pl === 1 ? '' : 's'},<br><em>${pd ? pd + ' point' + (pd === 1 ? '' : 's') + ' apart' : 'level on points'}</em>`;
    sub = [A, B].map(r => `${esc(r.n)} ${r.p}${stOrd(r.p)} with ${r.pts}${ctZn(st2, r.p) ? ', in the ' + esc(ctZn(st2, r.p)) + ' places' : ''}.`).join('<br>');
  } else { const x = A || B; big = x ? `${x.p}<em>${stOrd(x.p)}</em>` : '–'; sub = x ? `${esc(x.n)} · ${x.pts} points · goal difference ${stGd(x.gd)}` : ''; }
  if (!rows.some(r => r.g)) { big = 'No games<br><em>played yet</em>'; }
  el.className = 'tab' + (CP.full ? ' full' : '');
  el.innerHTML = `<div class="cp-lst"><div class="hd"><span>${CP.full ? 'The full table' : 'Between them'}</span><em>P</em><em>GD</em><b>PTS</b></div>${list}</div>`
    + `<div class="cp-big"><div class="cp-k">${esc(title)}</div><div class="q">${big}</div><div class="s">${sub}</div><div class="t">${CP.full ? 'Up and down to move · Back for the two clubs' : 'Down for the full table · Back to the match'}</div></div>`;
}
function ctTableKey(k){
  if (!CP.st) { mdClose(); return; }
  if (!CP.full) { if (k === 'down') CP.full = true; else if (k === 'back' || k === 'ok' || k === 'left') { mdClose(); return; } }
  else if (k === 'up') CP.f = Math.max(0, CP.f - 1);
  else if (k === 'down') CP.f = Math.min(CP.rows.length - 1, CP.f + 1);
  else if (k === 'back') CP.full = false;
  else if (k === 'ok' || k === 'left') { mdClose(); return; }
  ctTable();
}
// lineups: home on the left half (keeper at the left edge), away mirrored on the right; the remote walks across both
function ctLineup(){
  const P = md.panel, el = ctPEl(), d = P.lu || null, { g, m } = ctPanCtx();
  if (CP.sig !== (d || P.html)) {
    CP.sig = d || P.html; CP.lu = null;
    if (d) {
      const sides = [d.homeTeam, d.awayTeam], pl = [];
      sides.forEach((T, s) => { const rows = ((T && T.initialLineup) || []).filter(r => r && r.length), nc = rows.length;
        rows.forEach((R, c) => R.forEach((p, k) => { const n = R.length, fx = nc > 1 ? c / (nc - 1) : 0, x = s ? 95 - fx * 41 : 5 + fx * 41;
          const yy = (k - (n - 1) / 2) * Math.min(20, 84 / Math.max(1, n)); pl.push({ p, s, x, y:50 + (!s === !d.rl ? yy : -yy) }); })); });
      const cols = [...new Set(pl.map(q => q.x.toFixed(2)))].map(Number).sort((a, b) => a - b);
      pl.forEach(q => q.c = cols.indexOf(+q.x.toFixed(2)));
      CP.lu = { pl, cols, sides, i:Math.max(0, pl.findIndex(q => q.s === 0 && q.c === cols.indexOf(Math.max(...pl.filter(z => !z.s).map(z => z.x))))) };
      const sur = n => { n = String(n || '').trim(); const w = n.split(/\s+/); return n.length > 13 ? w[w.length - 1] : n; };
      const team = (T, s) => { const nm = (T && T.name) || (m ? (s ? m.awayTeam.name : m.homeTeam.name) : ''), lg = (T && T.logo) || (m ? (s ? m.awayTeam.logo : m.homeTeam.logo) : '');
        return `<div class="cap ${s ? 'a' : 'h'}"><b>${lg ? `<img src="${esc(lg)}" alt="">` : ''}${esc(nm)}</b>${esc([T && T.formation, T && T.coach].filter(Boolean).join(' · '))}</div>`; };
      el.className = 'lu';
      el.innerHTML = `<div class="cp-fr"><div class="ln" style="left:2%;right:2%;top:5%;bottom:5%"></div><div class="ln mid"></div><div class="ln ci"></div><div class="ln bx" style="left:2%"></div><div class="ln bx" style="right:2%"></div>`
        + pl.map((q, i) => `<div class="pp${q.s ? ' aw' : ''}" data-i="${i}" style="left:${q.x.toFixed(2)}%;top:${q.y.toFixed(2)}%"><i><u>${esc(q.p.number != null ? q.p.number : '')}</u></i><span>${esc(sur(q.p.name))}</span></div>`).join('')
        + `</div>${team(sides[0], 0)}${team(sides[1], 1)}<div class="cap c"></div>`;
      CP.els = [...el.querySelectorAll('.pp')];
    } else {
      el.className = 'lu';
      el.innerHTML = `<div class="cp-msg"><div class="cp-k">Lineups</div><h2>${esc(String(P.html || '').replace(/<[^>]+>/g, '') || 'No lineups yet')}</h2></div>`;
    }
  }
  const L = CP.lu; if (!L) return;
  CP.els.forEach((e, i) => e.classList.toggle('on', i === L.i));
  const q = L.pl[L.i], p = q && q.p;
  el.querySelector('.cap.c').innerHTML = p ? `<small>${q.s ? 'AWAY' : 'HOME'}${p.number != null ? ' · NO. ' + esc(p.number) : ''}</small><b>${esc(p.name || '')}</b>${p.r ? `Rating ${Number(p.r).toFixed(1)}` : ''}` : '';
}
function ctLineupKey(k){
  const L = CP.lu;
  if (k === 'back' || k === 'ok' || !L) { if (k === 'back' || k === 'ok') mdClose(); return; }
  const q = L.pl[L.i];
  if (k === 'up' || k === 'down') {
    const same = L.pl.map((z, i) => [z, i]).filter(([z]) => z.c === q.c && z.s === q.s).sort((a, b) => a[0].y - b[0].y), at = same.findIndex(([, i]) => i === L.i);
    const nx = same[at + (k === 'down' ? 1 : -1)]; if (nx) L.i = nx[1];
  } else if (k === 'left' || k === 'right') {
    const c = q.c + (k === 'right' ? 1 : -1); if (c < 0 || c >= L.cols.length) return;
    let best = -1, bd = 1e9; L.pl.forEach((z, i) => { if (z.c === c) { const dd = Math.abs(z.y - q.y); if (dd < bd) { bd = dd; best = i; } } }); if (best >= 0) L.i = best;
  }
  ctLineup();
}
{ const S0 = slSeam; slSeam = function(){ if (!CAT) return S0(); const P = md.panel, on = (MD || TD) && P && P.kind === 'table'; $('stage').classList.toggle('ctpan', !!((MD || TD) && P && (P.kind === 'table' || P.kind === 'lineup'))); if (on) ctTable(); else if (!(P && P.kind === 'lineup')) { CP.sig = null; } }; }
{ const L0 = slLineup; slLineup = function(){ if (!CAT) return L0(); const P = md.panel, on = (MD || TD) && P && P.kind === 'lineup'; if (on) ctLineup(); else if (!(P && P.kind === 'table')) { CP.sig = null; } }; }
{ const K0 = slKey; slKey = function(k){
    if (CAT && md.panel && (MD || TD) && (md.panel.kind === 'table' || md.panel.kind === 'lineup')) { (md.panel.kind === 'table' ? ctTableKey : ctLineupKey)(k); if (md.panel) slFocus(); return; }
    return K0(k); }; }

// ---------- Welcome card (W1): the existing card, re-laid as Home's entry; called from nwOpen when CAT
function ctWelcome(cards){
  const it = cards[0], x = it.ne, W = $('neW');
  if (!$('ctWn')) {
    W.insertAdjacentHTML('afterbegin', '<div class="ctw-top"><img src="lion.png" alt=""><span>WELCOME HOME</span></div>');
    W.querySelector('.nw-k').insertAdjacentHTML('afterend', '<div class="ctw-n" id="ctWn"></div>');
  }
  const go = x.list ? x.last : (x.next || x.last), same = go.s === x.last.s && go.e === x.last.e;   // the number is the episode Play starts
  $('ctWn').textContent = neSE(go);
  $('nwBg').style.backgroundImage = it.poster ? cssUrl(it.poster) : it.background ? cssUrl(it.background) : '';
  $('nwT').style.display = ''; $('nwT').textContent = it.name;
  $('nwE').textContent = same ? (x.last.n || '') : `New up to ${neSE(x.last)}${x.last.n ? ' · ' + x.last.n : ''}`;
}
