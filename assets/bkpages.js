// Blocks for the other pages (mockups-v2/blocks/s1-s9, chosen 31 Dec "build all of them"): Search, Ask Lion, the table, the line-ups and the welcome card.
// Each page has its own layout, made of Home's pieces: the grey panel (Lion, the clock, where you are), the red block (what OK does), black blocks,
// black-and-white close-ups and names in giant letters. Settings, menus and messages are in bkpages.css; the music lists are in blocks.js.
// Catalogue's logic runs underneath (CAT is true in Blocks): these replace only its drawing, and the remote where a page moves differently.
const BKP = { ck:'', lu:null, luSig:null };
const bkClock = () => { const d = new Date(); return pad(d.getHours()) + ':' + pad(d.getMinutes()); };
const bkTopH = w => `<img class="bkl${w ? ' w' : ''}" src="lion.png" alt=""><span class="bkck nm">${bkClock()}</span>`;
setInterval(() => { if (!BLK) return; const t = bkClock(); if (BKP.ck !== t) { BKP.ck = t; document.querySelectorAll('.bkck').forEach(e => { e.textContent = t; }); } }, 5000);
// a picture block (.bph): the close-up made on the TV side, as on Home
function bkPhWire(root){
  root.querySelectorAll('.bph > img').forEach(im => { if (im._w) return; im._w = 1;
    im.onload = () => { if (im.dataset.u && im.src === im.dataset.u) im.style.opacity = 1; }; im.onerror = () => { im.style.opacity = 0; nt.pics.delete(im.dataset.k); }; });
}
const bkTi = m => m ? { it:{ imdb:m.imdb || m.id, type:m.type, name:m.name, background:m.background, poster:m.poster,
  trailer:m.trailer || (m.trailers && m.trailers[0] && m.trailers[0].source) || '' } } : null;
const bkYt = id => ({ pic:{ f:[2, 1].map(n => `https://i.ytimg.com/vi/${id}/maxres${n}.jpg`), u:[`https://i.ytimg.com/vi/${id}/hqdefault.jpg`] } });
// the giant name in a box: as large as it goes, at most `max`, its last line on `bottom`
function bkName(el, t, w, max, left, bottom){
  const k = t + '|' + w + '|' + max; if (el._k === k) return; el._k = k;
  const b = bkLines(t, w), f = Math.min(max, b.f);
  el.innerHTML = b.l.map(x => `<bdi>${esc(x)}</bdi>`).join('<br>'); el.style.fontSize = f + 'px';
  el.style.left = (left - f * .04) + 'px'; el.style.top = (bottom - b.l.length * f * .87) + 'px';
}
const bkSet = (el, prop, v) => { if (el[prop] !== v) el[prop] = v; };

// ---------- Search (s1): the keys and what you typed on the grey panel; the chosen result as Home shows a title, the next ones small along the bottom.
// The remote is Catalogue's: the keys, down into the results, left/right walk them all, up goes back to the keys.
function bkSrEl(){
  let c = $('bkS');
  if (!c) {
    $('srch').insertAdjacentHTML('afterbegin', `<div id="bkS"><div class="bks-pn">${bkTopH()}<div class="bks-h">Search</div></div><div class="bks-tb"></div>
      <div class="bks-ph"><div class="bph"><img alt=""><u></u></div><img class="ico" alt=""><div class="msg"></div></div><div class="bks-t"></div>
      <div class="bks-ac"><b></b><span></span></div><div class="bks-in"><p></p><span></span><em></em></div><div class="bks-sm"></div></div>`);
    c = $('bkS'); bkPhWire(c);
    c.querySelector('.ico').onerror = function(){ this.style.visibility = 'hidden'; };
  }
  return c;
}
const BK_SRK = { films:'Films & series', yt:'YouTube', apps:'Apps', teams:'Teams', rec:'Recent', mine:'My List' };
function bkSrVm(it){
  if (it.k === 'film') { const f = it.m; ctSrMore(f);
    return { ti:f.name, kind:f.type === 'series' ? 'Series' : 'Film', ac:'Watch', ac2:bkJoin(f.type === 'series' ? 'Series' : 'Film', String(f.releaseInfo || '').replace(/[–-]$/, '')),
      ds:f.description || '', l:mlHas(f.id) ? 'In My List' : 'Hold OK for My List', r:f.imdbRating ? '★ ' + f.imdbRating : '', ph:bkTi(f), sm:f.background || f.poster || '' }; }
  if (it.k === 'yt') { const v = it.v;
    return { ti:v.title, kind:'Video', ac:'Play', ac2:v.ch || 'YouTube', ds:'', l:bkJoin(v.len, v.age), r:'TizenTube', ph:bkYt(v.id), sm:`https://i.ytimg.com/vi/${v.id}/mqdefault.jpg` }; }
  if (it.k === 'app') return { ti:it.a.label, kind:'App', ac:'Open', ac2:'App on this TV', ds:'', l:'', r:'', ico:it.a.icon || '' };
  if (it.k === 'gp') return { ti:it.g.name, kind:'Google Play', ac:'Get', ac2:'On Google Play', ds:'', l:'', r:it.g.rating ? '★ ' + it.g.rating : '', ico:it.g.icon || '' };
  if (it.k === 'team') return { ti:it.t.name, kind:'Team', ac:isFav(it.t) ? 'Unfollow' : 'Follow', ac2:srNext(it.t.id) || it.t.lg || '', ds:'', l:it.t.lg || '', r:isFav(it.t) ? '★ Following' : '', ico:it.t.logo || '' };
  return { ti:it.q, kind:'Recent', ac:'Search', ac2:'A recent search', ds:'', l:'', r:'' };
}
function bkSearch(){
  const c = bkSrEl(), q = sr.q;
  // what you typed, as large as it fits on the panel
  const qh = q ? `<span>${esc(q)}</span><i></i>` : '<span class="ph">Type a title</span><i></i>', Q = $('srQ');
  if (Q._h !== qh) { Q._h = qh; Q.innerHTML = qh; Q.style.fontSize = Math.max(64, Math.min(200, Math.floor(540 / Math.max(.4, bkW(q || 'Type a title', 800))))) + 'px'; }
  const ka = sr.kr === 6 ? srAct() : -1;
  [...$('srKb').children].forEach((el, i) => el.classList.toggle('on', sr.zone === 'kb' && (i < 36 ? sr.kr < 6 && i === sr.kr * 6 + sr.kc : i - 36 === ka)));
  const L = ctSrList(), cur = sr.zone === 'res' ? Math.max(0, L.findIndex(x => x.si === sr.si && x.ci === (sr.ci[sr.si] || 0))) : -1, at = Math.max(0, cur), x = L[at];
  c.classList.toggle('kb', sr.zone !== 'res');
  // the kinds found, with how many
  const tb = sr.secs.map((s, si) => `<span class="${x && x.si === si ? 'on' : ''}">${esc(BK_SRK[s.id] || s.title)}<em>${s.items.length || (s.wait && !/^No /.test(s.wait) ? '…' : '0')}</em></span>`).join('');
  const T = c.querySelector('.bks-tb'); if (T._h !== tb) { T._h = tb; T.innerHTML = tb; }
  const ph = c.querySelector('.bks-ph'), P = ph.firstElementChild, ico = ph.querySelector('.ico'), msg = ph.querySelector('.msg'), nm = c.querySelector('.bks-t');
  const ac = c.querySelector('.bks-ac').children, inf = c.querySelector('.bks-in').children;
  let v;
  if (!x) {
    const wait = sr.secs.find(s => !s.items.length && s.wait);
    v = { ti:'', ac:'Voice', ac2:'Or press the mic on the remote', ds:'Films, series, YouTube, apps and teams.', l:'', r:'' };
    bkSet(msg, 'textContent', q.trim() ? (wait ? wait.wait : 'Nothing found.') : 'What would you like to watch?'); msg.style.display = '';
  } else { v = bkSrVm(x.it); msg.style.display = 'none'; }
  ph.classList.toggle('ic', !!v.ico); ico.style.visibility = v.ico ? '' : 'hidden'; if (v.ico && ico.getAttribute('src') !== v.ico) ico.src = v.ico;
  bkPic(P, v.ico ? null : v.ph || null, true);
  bkName(nm, v.ti || '', 780, 150, 700, 724);
  bkSet(ac[0], 'textContent', v.ac); bkSet(ac[1], 'textContent', v.ac2 || '');
  bkSet(inf[0], 'textContent', bkCut(v.ds, 170)); bkSet(inf[1], 'textContent', v.l || (x && cur >= 0 ? `${cur + 1} of ${L.length}` : '')); bkSet(inf[2], 'textContent', v.r || '');
  // the next three, small, and how many more
  const nx = L.slice(at + 1, at + 4), more = L.length - (at + 4);
  const sm = nx.map(y => { const w = bkSrVm(y.it);
    return `<div class="b${w.ico ? ' ic' : w.sm ? '' : ' g'}">${w.ico ? `<img class="ico" src="${esc(w.ico)}" alt="">` : w.sm ? `<img src="${esc(w.sm)}" alt="">` : ''}<span>${esc(w.kind)}</span><b><bdi>${esc(w.ti)}</bdi></b></div>`; }).join('')
    + (more > 0 ? `<div class="b g n"><b class="nm">+${more}</b><span>more</span></div>` : '');
  const S = c.querySelector('.bks-sm'); if (S._h !== sm) { S._h = sm; S.innerHTML = sm; }
}

// ---------- Ask Lion (s2): listening is the red panel and your words in giant letters; the picks stand side by side, the chosen one bright,
// with what you asked (grey), Play (red) and why (black) under them. Left/right = the picks, OK = the red block, down = the other actions.
function bkCgSkel(el, mode, html){
  let c = el.firstChild;
  if (!c || !c.classList || !c.classList.contains('bkc') || c.dataset.m !== mode) { el.innerHTML = `<div class="bkc" data-m="${mode}">${html}</div>`; c = el.firstChild; bkPhWire(c); }
  return c;
}
function bkCg(){
  const el = $('cg'), ph = cg.phase, B = cgBtns();
  if (ph === 'listen' || ph === 'work' || ph === 'say') {
    const c = bkCgSkel(el, 'ask', `<div class="bkc-pn">${bkTopH(1)}<h2>Ask<br>Lion</h2><div class="st"></div><div class="bars">${'<i></i>'.repeat(7)}</div></div>
      <div class="bkc-r"><div class="q"></div><div class="hd"></div><div class="sp"></div><div class="say"></div><div class="steps"></div><div class="bt"></div></div>`);
    bkSet(c.querySelector('.st'), 'textContent', ph === 'listen' ? 'Listening…' : ph === 'say' ? 'Lion says' : 'Working on it' + (cg.t0 ? ', ' + Math.round((Date.now() - cg.t0) / 1000) + ' s' : '…'));
    c.classList.toggle('busy', ph !== 'say');
    const qe = c.querySelector('.q'), qt = cg.q || '';
    if (qe._k !== qt + ph) { qe._k = qt + ph; const b = bkLines(qt || 'Say what you’d like to watch…', 1100), f = Math.min(ph === 'say' ? 96 : 128, b.f);
      qe.innerHTML = b.l.map(x => `<bdi>${esc(x)}</bdi>`).join('<br>'); qe.style.fontSize = f + 'px'; qe.classList.toggle('ph', !qt); qe.dir = cgDir(qt) ? 'rtl' : 'auto'; }
    const conds = cgConds();
    const hd = conds.map(x => `<div><small>${esc(x[0])}</small><span${cgDir(x[1])}>${esc(x[1])}</span></div>`).join(''); const H = c.querySelector('.hd'); if (H._h !== hd) { H._h = hd; H.innerHTML = hd; }
    const say = c.querySelector('.say'); bkSet(say, 'textContent', ph === 'say' ? cg.msg || '' : ''); say.dir = cgDir(cg.msg) ? 'rtl' : 'auto';
    const rows = ph === 'say' ? [] : cg.steps.map(s => `<div class="${s.now ? 'now' : ''}">${esc(s.label)}${s.now ? '…' : ''}${s.n ? `<span>${s.n} ${esc(s.unit)}</span>` : ''}</div>`);
    if (ph === 'work' && !cg.done) rows.push(`<div class="now">${/^Previously/.test(cg.q) ? 'Writing the recap' : 'Choosing for you'}…</div>`);
    const st = rows.slice(-4).join('') + (ph === 'listen' ? '<div class="tip">Back to cancel</div>' : ''), S = c.querySelector('.steps'); if (S._h !== st) { S._h = st; S.innerHTML = st; }
    const bt = B.map((b, i) => `<div class="${cg.zone === 'btn' && i === cg.bi ? 'on' : ''}">${esc(bkBtn(b))}</div>`).join(''), BT = c.querySelector('.bt'); if (BT._h !== bt) { BT._h = bt; BT.innerHTML = bt; }
    return;
  }
  if (ph === 'pick') {
    const P = cg.picks, n = Math.min(3, P.length), s = Math.max(0, Math.min(cg.pi - 1, P.length - n)), W = Math.floor(1920 / n), p = P[cg.pi] || {};
    const c = bkCgSkel(el, 'pick', `<div class="bkc-cols"></div><div class="bkc-ask"><img class="bkl" src="lion.png" alt=""><small>You asked</small><div class="aq"></div></div>
      <div class="bkc-ac"><b></b><span></span><i>${BK_MORE}</i></div><div class="bkc-in"><small></small><p></p><div class="mo"></div><em class="nm"></em></div>`);
    const cols = c.querySelector('.bkc-cols'), key = P.slice(s, s + n).map(x => x.id || x.name).join('|');
    if (cols._k !== key) { cols._k = key;
      cols.innerHTML = P.slice(s, s + n).map((x, j) => `<div class="col" style="left:${j * W}px;width:${W}px"><div class="bph"><img alt=""><u></u></div><div class="nmx"></div></div>`).join(''); bkPhWire(cols); }
    [...cols.children].forEach((col, j) => { const x = P[s + j], on = s + j === cg.pi; col.classList.toggle('on', on);
      bkPic(col.firstElementChild, x.yt ? { pic:{ u:[x.background || x.poster].filter(Boolean) } } : bkTi(x), on);
      bkName(col.lastElementChild, x.name || '', W - 90, n === 1 ? 190 : n === 2 ? 170 : 150, 40, 740); });
    const aq = c.querySelector('.aq'); bkSet(aq, 'textContent', `“${cg.q0 || cg.q || ''}”`); aq.dir = cgDir(cg.q) ? 'rtl' : 'auto';
    const more = cg.bi > 0, ac = c.querySelector('.bkc-ac'), lb = B.length ? bkShort(bkBtn(B[0])) : '';
    ac.classList.toggle('dim', more); bkSet(ac.children[0], 'textContent', lb); bkSet(ac.children[1], 'textContent', p.meta || ''); ac.children[2].style.display = B.length > 1 ? '' : 'none';
    const I = c.querySelector('.bkc-in'); I.classList.toggle('more', more);
    bkSet(I.children[0], 'textContent', cg.note && cg.pi === 0 ? cg.note : 'Why this one');
    const rs = I.children[1]; bkSet(rs, 'textContent', bkCut(p.reason || '', 150)); rs.dir = cgDir(p.reason) ? 'rtl' : 'auto';
    const mo = B.slice(1).map((b, i) => `<div class="${i + 1 === cg.bi ? 'on' : ''}">${esc(bkBtn(b))}</div>`).join(''); if (I.children[2]._h !== mo) { I.children[2]._h = mo; I.children[2].innerHTML = mo; }
    bkSet(I.children[3], 'textContent', P.length > 1 ? `${cg.pi + 1} of ${P.length}` : '');
    return;
  }
  if (ph === 'recap') {
    const r = cg.recap, range = r.lines.length ? `${r.lines[0].episode}${r.lines.length > 1 ? '–' + r.lines[r.lines.length - 1].episode.replace(/^S\d+\s*/, '') : ''}` : '';
    const c = bkCgSkel(el, 'recap', `<div class="bkc-pn g">${bkTopH()}<small class="k"></small><h2></h2><div class="st"></div></div><div class="bkc-rph"><div class="bph"><img alt=""><u></u></div></div>
      <div class="bkc-body"></div><div class="bkc-src">Written by ${cgWho()} from the episode summaries, nothing after where you stopped</div><div class="bkc-ac r"><b></b><span></span></div><div class="bkc-bt"></div>`);
    bkSet(c.querySelector('.k'), 'textContent', 'Previously on' + (range ? ', ' + range : ''));
    const h = c.querySelector('h2'); if (h._k !== r.name) { h._k = r.name; const b = bkLines(r.name || '', 570), f = Math.min(110, b.f); h.innerHTML = b.l.map(x => `<bdi>${esc(x)}</bdi>`).join('<br>'); h.style.fontSize = f + 'px'; }
    bkSet(c.querySelector('.st'), 'textContent', `You stopped ${r.part ? 'in' : 'before'} S${r.season} E${r.episode}${r.title ? ', “' + r.title + '”' : ''}`);
    bkPic(c.querySelector('.bkc-rph .bph'), r.imdb || r.id ? bkTi({ id:r.imdb || r.id, name:r.name, background:r.background, poster:r.poster }) : { pic:{ u:[r.background || r.poster].filter(Boolean) } }, true);
    const b = c.querySelector('.bkc-body'); bkSet(b, 'textContent', r.paragraph || ''); b.dir = cgDir(r.paragraph) ? 'rtl' : 'auto';
    const ac = c.querySelector('.bkc-ac').children; bkSet(ac[0], 'textContent', B[0] ? bkBtn(B[0]) : ''); bkSet(ac[1], 'textContent', 'In Nuvio');
    c.querySelector('.bkc-ac').classList.toggle('dim', cg.bi > 0);
    const bt = B.slice(1).map((x, i) => `<div class="${i + 1 === cg.bi ? 'on' : ''}">${esc(bkBtn(x))}</div>`).join(''), BT = c.querySelector('.bkc-bt'); if (BT._h !== bt) { BT._h = bt; BT.innerHTML = bt; }
  }
}
function bkCgKey(k){
  const B = cgBtns();
  if (cg.phase === 'pick') {
    const n = cg.picks.length;
    if (k === 'left' || k === 'right') { if (n > 1) { cg.pi = (cg.pi + (k === 'right' ? 1 : n - 1)) % n; cg.bi = 0; } }
    else if (k === 'down') { if (cg.bi < B.length - 1) cg.bi++; }
    else if (k === 'up') { if (cg.bi > 0) cg.bi--; }
    else return false;
    cg.zone = 'btn'; cgRender(); return true;
  }
  if (cg.phase === 'recap' && (k === 'up' || k === 'down')) { cg.bi = Math.max(0, Math.min(B.length - 1, cg.bi + (k === 'down' ? 1 : -1))); cgRender(); return true; }
  return false;
}

// ---------- the table (s4): the league on the grey panel with where the two clubs stand, the table on black (the match's clubs in red),
// the match on the right: its close-up from Home, kick-off or score in red. Catalogue's remote: down = the full table, up/down move, Back = the two clubs.
function bkMatchSide(){
  const im = $('bk') && $('bkP' + bk.cur) && $('bkP' + bk.cur).firstChild, u = im && im.dataset.u ? im.dataset.u : '', v = bk.v || {};
  return { u, ac:v.ac || '', sub:v.ac2 && !/^Open /.test(v.ac2) ? v.ac2 : v.l || '' };
}
function bkSide(hint){
  const s = bkMatchSide();
  return `<div class="bkp-ph">${s.u ? `<img src="${esc(s.u)}" alt="">` : ''}</div><div class="bkp-ac"><b class="nm">${esc(s.ac)}</b><span>${esc(s.sub)}</span></div><div class="bkp-in"><p>${esc(hint)}</p></div>`;
}
function bkTRow(r, me, i, f){
  return `<div class="r${me ? ' me' : ''}${f ? ' f' : ''}" data-i="${i}"><i class="nm">${r.p}</i><img src="${esc(r.logo + (me && /espncdn/.test(r.logo) ? '&ink=1' : ''))}" alt=""><span><bdi>${esc(r.n)}</bdi></span><em class="nm">${r.g}</em><em class="nm">${stGd(r.gd)}</em><b class="nm">${r.pts}</b></div>`;
}
function bkTable(){
  const P = md.panel, el = ctPEl(), st = P.st || null, { g, m } = ctPanCtx();
  if (CP.sig !== (st || P.html)) {
    CP.sig = st || P.html; CP.full = false; CP.st = st;
    const rows = CP.rows = st ? st.g.rows : [];
    CP.A = st ? ttFind(rows, m.homeTeam) : null; CP.B = st ? ttFind(rows, m.awayTeam) : null;
    CP.f = Math.max(0, rows.indexOf(CP.A || CP.B));
  }
  const st2 = CP.st, rows = CP.rows, A = CP.A, B = CP.B;
  if (!st2) {
    el.className = 'bkp tab';
    el.innerHTML = `<div class="bkp-pn">${bkTopH()}<h2>Standings</h2></div><div class="bkp-msg">${esc(String(P.html || '').replace(/<[^>]+>/g, '') || 'No table for this competition yet')}</div>${bkSide('Back to the match')}`;
    return;
  }
  const lg = g ? g.comp : st2.m.league.name, gn = String(st2.g.name || '').replace(/^Grp\.?\s+/i, 'Group '), title = gn && gn !== st2.m.league.name ? gn : lg;
  const me = r => r === A || r === B, played = Math.max(0, ...rows.map(r => r.g || 0));
  let list = '';
  if (!CP.full) {
    const lo = Math.min(...[A, B].filter(Boolean).map(r => r.p)), hi = Math.max(...[A, B].filter(Boolean).map(r => r.p));
    let pick = rows.filter(r => r.p >= lo && r.p <= hi);
    if (A && B && pick.length > 12) pick = [...pick.slice(0, 5), null, ...pick.slice(-5)];
    if (!(A && B)) pick = rows.filter(r => Math.abs(r.p - lo) <= 5);
    list = pick.map(r => r ? bkTRow(r, me(r), rows.indexOf(r), false) : `<div class="gap">${hi - lo - 9} more</div>`).join('');
  } else {
    const s = Math.max(0, Math.min(CP.f - 6, rows.length - 13)), win = rows.slice(s, s + 13);
    list = win.map((r, k) => { const p = r.p, z = ctZn(st2, p), zp = p > 1 ? ctZn(st2, p - 1) : null;
      return (z !== zp && (z || zp !== null) && k ? `<div class="zn">${esc(z || 'Mid-table')}</div>` : '') + bkTRow(r, me(r), s + k, s + k === CP.f); }).join('');
  }
  let big, sub;
  if (A && B) { const pl = Math.abs(A.p - B.p), pd = Math.abs(A.pts - B.pts);
    big = `${pl} place${pl === 1 ? '' : 's'},<br>${pd ? pd + ' point' + (pd === 1 ? '' : 's') + ' apart' : 'level on points'}`;
    sub = [A, B].sort((a, b) => a.p - b.p).map(r => `${esc(r.n)}: ${r.p}${stOrd(r.p)}, ${r.pts} points`).join('<br>'); }
  else { const x = A || B; big = x ? `${x.p}${stOrd(x.p)}` : ''; sub = x ? `${esc(x.n)}, ${x.pts} points` : ''; }
  if (!rows.some(r => r.g)) { big = 'No games<br>played yet'; sub = ''; }
  const tb = bkLines(title, 470), tf = Math.min(96, tb.f);
  el.className = 'bkp tab' + (CP.full ? ' full' : '');
  el.innerHTML = `<div class="bkp-pn">${bkTopH()}<h2 style="font-size:${tf}px">${tb.l.map(x => `<bdi>${esc(x)}</bdi>`).join('<br>')}</h2><div class="sub">${played ? `After ${played} match${played === 1 ? '' : 'es'}` : ''}</div>`
    + `<div class="sum"><b>${big}</b><span>${sub}</span></div></div>`
    + `<div class="bkp-lst"><div class="hd"><span>${CP.full ? 'The full table' : 'Between them'}</span><em>P</em><em>GD</em><b>PTS</b></div>${list}</div>`
    + bkSide(CP.full ? 'Up and down to move, Back for the two clubs' : 'Down for the full table, Back to the match');
}

// ---------- the line-ups (s5): the home side on grey, the away side on black, the kick-off in red where they meet. Up/down = players, left/right = sides.
function bkLineup(){
  const P = md.panel, el = ctPEl(), d = P.lu || null, { m } = ctPanCtx(), sig = d || P.html;
  if (BKP.luSig !== sig || !el.classList.contains('bkp')) {
    BKP.luSig = sig; BKP.lu = null; CP.sig = sig;
    const s = bkMatchSide();
    if (d) {
      const sides = [d.homeTeam, d.awayTeam].map((T, k) => ({ T:T || {}, nm:(T && T.name) || (m ? (k ? m.awayTeam.name : m.homeTeam.name) : ''),
        pl:[].concat(...((T && T.initialLineup) || []).filter(r => r && r.length)) }));
      BKP.lu = { sides, s:0, i:0 };
      el.className = 'bkp lu';
      el.innerHTML = sides.map((x, k) => { const f = Math.min(110, Math.floor(700 / Math.max(.5, bkW(x.nm, 800))));
          return `<div class="bkl-s ${k ? 'a' : 'h'}">${k ? '' : bkTopH()}<h2 style="font-size:${f}px"><bdi>${esc(x.nm)}</bdi></h2><div class="sub">${esc([x.T.formation, x.T.coach].filter(Boolean).join(', '))}</div>`
            + `<div class="xi">${x.pl.slice(0, 11).map(p => `<div><i class="nm">${esc(p.number != null ? p.number : '')}</i><bdi>${esc(p.name || '')}</bdi></div>`).join('')}</div></div>`; }).join('')
        + `<div class="bkl-mid"><b class="nm">${esc(s.ac)}</b><span>${esc(s.sub)}</span></div>${s.u ? `<div class="bkl-ph"><img src="${esc(s.u)}" alt=""></div>` : ''}`;
    } else {
      el.className = 'bkp lu';
      el.innerHTML = `<div class="bkp-pn">${bkTopH()}<h2>Line-ups</h2></div><div class="bkp-msg">${esc(String(P.html || '').replace(/<[^>]+>/g, '') || 'No lineups yet')}</div>${bkSide('Back to the match')}`;
    }
  }
  const L = BKP.lu; if (!L) return;
  [...el.querySelectorAll('.bkl-s')].forEach((S, k) => [...S.querySelectorAll('.xi > div')].forEach((r, i) => r.classList.toggle('on', k === L.s && i === L.i)));
}
function bkLineupKey(k){
  const L = BKP.lu;
  if (k === 'back' || k === 'ok' || !L) { if (k === 'back' || k === 'ok') { BKP.luSig = null; mdClose(); } return; }
  const n = s => Math.min(11, L.sides[s].pl.length);
  if (k === 'up') L.i = Math.max(0, L.i - 1);
  else if (k === 'down') L.i = Math.min(n(L.s) - 1, L.i + 1);
  else if ((k === 'left' && L.s === 1) || (k === 'right' && L.s === 0)) { L.s = 1 - L.s; L.i = Math.min(L.i, n(L.s) - 1); }
  bkLineup();
}

// ---------- the welcome card (s6): new episodes, as Home shows a title. Grey panel: how many and the season's episodes (red = waiting);
// Later (black) and Play (red) along the bottom; left/right choose, as before.
function bkWelcome(cards){
  const it = cards[0], x = it.ne, W = $('neW');
  let c = $('bkW');
  if (!c) { W.insertAdjacentHTML('beforeend', `<div id="bkW"><div class="bph bkw-ph"><img alt=""><u></u></div><div class="bkw-pn">${bkTopH()}<h2></h2><div class="sub"></div><div class="lab"></div><div class="eps"></div><u class="tm"></u></div>
    <div class="bkw-t"></div><div class="bkw-b b0"><b>Later</b><span>Back to Home</span></div><div class="bkw-b b1"><b></b><span></span></div><div class="bkw-in"><p></p><span></span><em></em></div></div>`); c = $('bkW'); bkPhWire(c); }
  const go = x.list ? x.last : (x.next || x.last);
  c.querySelector('h2').innerHTML = x.n > 1 ? 'New<br>episodes' : 'New<br>episode';
  c.querySelector('.sub').textContent = x.list ? `Out ${neDay(x.last.r)}, from My List` : `Out ${neDay(x.last.r)}, you’re on ${neSE(it.se)}`;
  const eps = x.seasonEps && x.seasonEps.length > 1 && x.seasonEps.length <= 24 ? x.seasonEps : [];
  c.querySelector('.lab').textContent = eps.length ? 'Season ' + x.last.s : '';
  c.querySelector('.eps').innerHTML = eps.map(seen => `<i class="${seen ? '' : 'w'}"></i>`).join('');
  bkPic(c.querySelector('.bkw-ph'), bkTi(it), true);
  bkName(c.querySelector('.bkw-t'), it.name || '', 1130, 210, 704, 724);
  const b1 = c.querySelector('.b1').children; b1[0].textContent = bkShort(bkBtn(nw.btns[0])); b1[1].textContent = go && go.n ? `“${go.n}”` : neSE(go);
  b1[0].style.fontSize = Math.min(92, Math.floor(540 / Math.max(.5, bkW(b1[0].textContent, 800)))) + 'px';
  const also = cards.slice(1, 3).map(a => a.name), inf = c.querySelector('.bkw-in').children;
  inf[0].textContent = also.length ? `Also new: ${also.join(', ')}.` : bkCut(it.description || '', 150);
  inf[1].textContent = x.n > 1 ? `${x.n} episodes waiting` : 'One episode waiting'; inf[2].textContent = it.imdbRating ? '★ ' + it.imdbRating : '';
  bkWelFocus();
}
function bkWelFocus(){
  const c = $('bkW'); if (!c) return;
  c.querySelector('.b1').classList.toggle('on', nw.i === 0); c.querySelector('.b0').classList.toggle('on', nw.i === 1);
  const t = c.querySelector('.tm'); t.style.transition = 'none'; t.style.width = '100%'; void t.offsetWidth; t.style.transition = 'width 20s linear'; t.style.width = '0';
}

// ---------- Settings: the rail's title in giant letters (the rest is bkpages.css)
function bkRail(){
  const h = $('lsR').querySelector('h4'); if (!h) return;
  h.innerHTML = ls.mode === 'setup' ? `Setting up<small>Step ${Math.min(ls.step + 1, 6)} of 6</small>` : 'Settings';
  if (!$('lsR').querySelector('.bkck')) h.insertAdjacentHTML('beforebegin', `<span class="bkck nm">${bkClock()}</span>`);
}

// ---------- hooks
{ const S = ctSearch; ctSearch = function(){ if (BLK) bkSearch(); else S(); }; }
{ const C = ctCg; ctCg = function(b){ if (BLK) bkCg(); else C(b); }; }
{ const K = ctCgKey; ctCgKey = function(k){ return BLK ? bkCgKey(k) : K(k); }; }
{ const T = ctTable; ctTable = function(){ if (BLK) bkTable(); else T(); }; }
{ const L = ctLineup; ctLineup = function(){ if (BLK) bkLineup(); else L(); }; }
{ const K = ctLineupKey; ctLineupKey = function(k){ if (BLK) bkLineupKey(k); else K(k); }; }
{ const W = ctWelcome; ctWelcome = function(c){ if (BLK) bkWelcome(c); else W(c); }; }
// these two live in the main script, which comes after this file
document.addEventListener('DOMContentLoaded', () => {
  { const R = nwRender; nwRender = function(){ R(); if (BLK && nw.open) bkWelFocus(); }; }
  { const R = lsRail; lsRail = function(){ R(); if (BLK) bkRail(); }; }
});
// Search in Blocks: the results are to the right of the keys, so Right from the keys' right edge goes to them (Down from the bottom row still does).
// Each side remembers its place: back to the keys lands on the key you left, back to the results on the result you left (same words typed)
{ const K = ctSrKey, inRes = () => { const L = ctSrList(); return L.findIndex(x => x.si === sr.si && x.ci === (sr.ci[sr.si] || 0)); };
  const toRes = () => { const f = srFilled(); if (!f.length) return false; sr.kbAt = [sr.kr, sr.kc]; const r = sr.resAt;
    if (r && r.q === sr.q && f.includes(r.si)) { sr.si = r.si; sr.ci[sr.si] = r.ci; } else { sr.si = f[0]; sr.ci[sr.si] = 0; }
    sr.zone = 'res'; ctSearch(); return true; };
  const toKb = () => { sr.resAt = { q:sr.q, si:sr.si, ci:sr.ci[sr.si] || 0 }; sr.zone = 'kb'; if (sr.kbAt) [sr.kr, sr.kc] = sr.kbAt; ctSearch(); return true; };
  ctSrKey = function(k){
    if (!BLK) return K(k);
    if (sr.zone === 'kb') {
      if (k === 'right' && (sr.kr === 6 ? srAct() === SR_ACT.length - 1 : sr.kc === 5)) { toRes(); return true; }
      if (k === 'down' && sr.kr === 6) { toRes(); return true; }
      return K(k);
    }
    if (k === 'up' || k === 'back' || (k === 'left' && inRes() <= 0)) return toKb();
    return K(k);
  }; }
