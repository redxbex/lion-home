// The title page (31 Dec, mockups-v2/blocks/m3-series.html, m4-series-more.html, m5-film.html): Down on a film or series in Blocks opens a page about it.
// Grey panel: the name, the facts, the season as squares (series) or the director (film), and the bands below. Photo top right; under it the red block
// (what OK does), the trailer (only when chosen: it never plays by itself) and the black block (when it would end; the other actions once focused).
// The band at the bottom: the episodes, the cast, more like this (Down and Up change band). Cinemeta gives the facts, cast names and episode stills;
// with a TMDB key the cast photos and characters, the creators, the channel and more like this come from TMDB. Back closes the page.
const tt = { open:false, it:null, b:[], d:null, row:0, c:0, tab:0, f:{}, mi:0, seq:0, also:{}, stack:[] };
const TT_ED = 'Episodes', TT_CA = 'Cast', TT_MO = 'More like this';
const ttTabs = () => { const d = tt.d || {}, t = []; if ((d.eps || []).length) t.push(TT_ED); if ((d.cast || []).length) t.push(TT_CA); if ((d.more || []).length) t.push(TT_MO); return t; };
const ttRows = () => { const t = ttTabs()[tt.tab], d = tt.d || {}; return t === TT_ED ? d.eps : t === TT_CA ? d.cast : t === TT_MO ? d.more : []; };
const ttOthers = () => tt.b.slice(1).filter(b => !/trailer/i.test(bkBtn(b)));
const ttBlocks = () => ['ac', ...(tt.it && tt.it.trailer ? ['tr'] : []), 'en'];

// ---- what is known about the title
async function ttLoad(it){
  const series = it.type === 'series', d = { img:it.background || '', cast:[], more:[], eps:[], run:tnMin(it.runtime), year:String(it.releaseInfo || '').replace(/[–-]$/, ''), genres:it.genres || [], rating:it.imdbRating || '' };
  const m = it.imdb ? await cinemeta(series ? 'series' : 'movie', it.imdb).catch(() => null) : null;
  if (m) {
    d.run = d.run || tnMin(m.runtime); d.year = d.year || String(m.releaseInfo || m.year || ''); if (!d.genres.length) d.genres = m.genres || m.genre || []; d.rating = d.rating || m.imdbRating || '';
    d.cast = (m.cast || []).slice(0, 8).map(n => ({ n, ch:'', img:'' })); const dr = (m.director || [])[0]; if (dr) d.dir = { n:dr, img:'' };
    if (series) d.eps = (m.videos || []).filter(v => +v.season > 0 && (v.episode || v.number)).map(v => ({ s:+v.season, e:+(v.episode || v.number), n:v.name || v.title || '', img:v.thumbnail || '', t:Date.parse(v.released || v.firstAired) || 0 }))
      .sort((a, b) => a.s - b.s || a.e - b.e);
  }
  let k = ''; try { k = tmdbKey(); } catch(e) {}
  if (k && it.imdb) try {
    const f = await tmdbGet('find/' + it.imdb, { external_source:'imdb_id' }), T = f.tv_results || [], M = f.movie_results || [];
    const [kind, r] = series && T[0] ? ['tv', T[0]] : M[0] ? ['movie', M[0]] : T[0] ? ['tv', T[0]] : [];
    if (r) {
      const x = await tmdbGet(`${kind}/${r.id}`, { append_to_response:kind === 'tv' ? 'aggregate_credits,recommendations' : 'credits,recommendations' }), cr = (kind === 'tv' ? x.aggregate_credits : x.credits) || {};
      const P = p => p ? artUrl(p, 'w185') : '';
      if ((cr.cast || []).length) d.cast = cr.cast.slice(0, 10).map(c => ({ n:c.name, ch:kind === 'tv' ? ((c.roles || [])[0] || {}).character || '' : c.character || '', img:P(c.profile_path), id:c.id }));
      if (kind === 'movie') { const dr = (cr.crew || []).find(c => c.job === 'Director'); if (dr) d.dir = { n:dr.name, img:P(dr.profile_path), id:dr.id }; d.run = x.runtime || d.run; }
      else { d.by = (x.created_by || []).map(c => c.name).slice(0, 2).join(' and '); d.net = ((x.networks || [])[0] || {}).name || ''; d.run = d.run || (x.episode_run_time || [])[0] || 0; d.tv = r.id; }
      d.more = ((x.recommendations || {}).results || []).filter(y => y.backdrop_path).slice(0, 10).map(y => ({ tm:y.id, kind:y.media_type || kind, n:y.title || y.name, img:artUrl(y.backdrop_path, 'w780'), y:(y.release_date || y.first_air_date || '').slice(0, 4) }));
      const a = await artGet(it).catch(() => null); if (a && (a.b || [])[0]) d.img = artUrl(a.b[0][0], 'w1280');
    }
  } catch(e) { A.log('title page tmdb: ' + e); }
  return d;
}
// one season's stills and running times from TMDB (once each)
function ttSeason(s){
  const d = tt.d; if (!d || !d.tv || d['s' + s]) return; d['s' + s] = 1; const q = tt.seq;
  tmdbGet(`tv/${d.tv}/season/${s}`).then(x => { if (tt.seq !== q) return;
    for (const e of x.episodes || []) { const y = d.eps.find(z => z.s === s && z.e === e.episode_number); if (y) { if (e.runtime) y.run = e.runtime; if (e.still_path) y.img = artUrl(e.still_path, 'w300'); if (e.name) y.n = e.name; } }
    ttDraw(); }).catch(() => {});
}

// ---- open and close
function ttOpen(it, btns, sub){
  tt.stack = []; ttShow(it, btns, sub);
}
function ttShow(it, btns, sub){
  ttBuild(); ttYtStop(); tt.open = true; tt.it = it; tt.b = btns || []; tt.sub = sub || ''; tt.d = null; tt.row = 0; tt.c = 0; tt.tab = 0; tt.f = {}; tt.mi = 0; const q = ++tt.seq;
  $('bkT').classList.add('on'); ttDraw();
  ttLoad(it).then(d => { if (tt.seq !== q) return; tt.d = d;
    const se = it.se || (it.ne && (it.ne.list ? it.ne.last : it.ne.next)); if (se && d.eps.length) { const k = d.eps.findIndex(x => x.s === se.s && x.e === se.e); if (k >= 0) tt.f[TT_ED] = k; }
    ttDraw(); });
}
function ttClose(){
  ttYtStop();
  if (tt.stack.length) { const p = tt.stack.pop(); ttShow(p.it, p.b, p.sub); return; }
  tt.open = false; tt.seq++; $('bkT').classList.remove('on'); bk.k.tt = ''; bkShow(true);
}
function ttBuild(){
  if ($('bkT')) return;
  $('bk').insertAdjacentHTML('beforeend', `<div id="bkT"><div class="tp g"><div class="tph">${bkTopH()}</div><div class="tn"></div><div class="tf"></div><div class="tx"></div><div class="tm"></div></div>
  <div class="tp ph"><img alt=""></div><div class="tp ac"><b></b><span></span></div><div class="tp tr"><i></i><b>Trailer</b><span>OK to play</span></div>
  <div class="tp en"><div class="e1"><b></b><span></span></div><div class="e2"></div></div><div class="tp bnd"></div></div>`);
  const im = $('bkT').querySelector('.ph img'); im.onload = () => { im.style.opacity = 1; }; im.onerror = () => { im.style.opacity = 0; };
}

// ---- drawing
function ttDraw(){
  if (!tt.open) return; const T = $('bkT'), it = tt.it, d = tt.d || {}, q = s => T.querySelector(s), series = it.type === 'series';
  // the name, as large as it fits in the grey panel (three lines at most)
  const L = bkLines(it.name, 560), fs = Math.min(112, Math.round(L.f)), tn = q('.tn');
  if (tn.dataset.k !== it.name + fs) { tn.dataset.k = it.name + fs; tn.innerHTML = L.l.map(x => `<bdi>${esc(x)}</bdi>`).join('<br>'); tn.style.fontSize = fs + 'px'; }
  const ft = q('.tf'); ft.style.top = Math.round(150 + L.l.length * fs * .92 + 34) + 'px';
  const l1 = [series ? 'Series' : 'Film', d.year, series ? d.net : d.run ? tnLen(d.run) : ''].filter(Boolean).join(' · ');
  const l2 = [(d.genres || []).slice(0, 2).join(', '), d.rating && '★ ' + d.rating].filter(Boolean).join(' · ');
  const l3 = series ? (d.by ? 'By ' + d.by : '') : it.mylist ? 'On your list' : it.cont ? 'Started' : '';
  ft.innerHTML = [l1, l2, l3].filter(Boolean).map((x, i) => `<p${i === 2 ? ' class="l"' : ''}>${esc(x)}</p>`).join('') || (tt.d ? '' : '<p class="l">One moment…</p>');
  // series: the season of the episode in focus, as squares; film: the director
  const tx = q('.tx'); let h = '';
  if (series && (d.eps || []).length) {
    const fi = tt.f[TT_ED] || 0, cur = d.eps[fi] || d.eps[0], s = cur.s, E = d.eps.filter(x => x.s === s), se = it.se, now = Date.now();
    const on = se && se.s === s ? se.e : 0;
    h = `<div class="lb">Season ${s}${on ? ` · you’re on E${on}` : ` · ${E.length} episodes`}</div><div class="sq">${E.slice(0, 24).map(x => `<i class="${x.e < on ? 'w' : x.e === on ? 'n' : x.t > now ? 'f' : ''}"></i>`).join('')}</div>`;
    ttSeason(s);
  } else if (!series && d.dir) {
    h = `<div class="dr">${d.dir.img ? `<img src="${esc(d.dir.img)}" alt="">` : `<u>${esc(d.dir.n.split(' ').map(x => x[0]).join('').slice(0, 2))}</u>`}<span>Directed by</span><b>${esc(d.dir.n)}</b></div>`;
  }
  if (tx.dataset.h !== h) { tx.dataset.h = h; tx.innerHTML = h; }
  // the bands, named at the foot of the grey panel
  const tabs = ttTabs(); q('.tm').innerHTML = tabs.map((t, i) => `<p class="${i === tt.tab ? 'on' : ''}${i === tt.tab && tt.row === 1 ? ' f' : ''}">${esc(t)}</p>`).join('');
  // the photo
  const im = q('.ph img'), u = d.img || it.background || ''; if (im.dataset.u !== u) { im.dataset.u = u; im.style.opacity = 0; if (u) im.src = u; else im.removeAttribute('src'); }
  // the red block, the trailer, the black block
  const blocks = ttBlocks(), hasTr = blocks.includes('tr'), ac = q('.ac'), tr = q('.tr'), en = q('.en');
  ac.style.width = (hasTr ? 510 : 630) + 'px'; tr.style.display = hasTr ? '' : 'none'; en.style.left = (hasTr ? 1500 : 1290) + 'px'; en.style.width = (hasTr ? 420 : 630) + 'px';
  const lab = tt.b.length ? bkShort(bkBtn(tt.b[0])) : 'Open', afs = Math.min(84, Math.floor(((hasTr ? 510 : 630) - 84) / Math.max(.5, bkW(lab, 800))));
  ac.children[0].textContent = lab; ac.children[0].style.fontSize = afs + 'px'; ac.children[1].textContent = tt.sub || '';
  const foc = tt.row === 0 ? blocks[Math.min(tt.c, blocks.length - 1)] : '';
  ac.classList.toggle('dim', foc !== 'ac'); tr.classList.toggle('on', foc === 'tr'); en.classList.toggle('on', foc === 'en');
  if (!ty.on) { tr.classList.remove('pl'); tr.children[1].textContent = 'Trailer'; tr.children[2].textContent = 'OK to play'; } else ttYtDraw();
  // black: when it would end, the actor in focus, or the other actions
  const e1 = en.children[0], e2 = en.children[1], O = ttOthers(), band = ttTabs()[tt.tab];
  if (foc === 'en') { e1.style.display = 'none'; e2.style.display = ''; e2.innerHTML = O.length ? O.map((b, i) => `<p class="${i === tt.mi ? 'on' : ''}">${esc(bkBtn(b))}</p>`).join('') : '<p>Nothing else here</p>'; }
  else {
    e1.style.display = ''; e2.style.display = 'none';
    let a = '', b = '';
    if (tt.row === 1 && band === TT_CA) { const c = (d.cast || [])[tt.f[TT_CA] || 0]; if (c) { a = c.n; const al = c.id && tt.also[c.id]; b = al ? 'Also in ' + al : c.ch ? 'As ' + c.ch : ''; ttAlso(c); } }
    else if (tt.row === 1 && band === TT_ED) { const x = (d.eps || [])[tt.f[TT_ED] || 0], run = x && (x.run || d.run); if (x && run) { const left = it.se && it.se.s === x.s && it.se.e === x.e && it.cont && /^(\d+)m left/.exec(it.cont.badge || ''); a = 'Ends ' + tnHm(Date.now() + (left ? +left[1] : run) * 6e4); b = left ? `If you resume S${x.s} E${x.e} now` : `If you start S${x.s} E${x.e} now`; } }
    else { const e = tnEnd({ ...it, rt:d.run }); if (e) { a = e.a; b = e.b; } else if (O.length) { a = 'More'; b = O.map(bkBtn).slice(0, 2).join(', '); } }
    e1.children[0].textContent = a; e1.children[0].classList.toggle('sm', !/^Ends /.test(a) || a.length > 11); e1.children[1].textContent = b;
  }
  // the band
  ttBand(q('.bnd'), band);
}
function ttBand(el, band){
  const d = tt.d || {}, R = ttRows() || [], fi = Math.min(tt.f[band] || 0, Math.max(0, R.length - 1)), on = tt.row === 1, it = tt.it;
  if (!R.length) { el.innerHTML = tt.d ? '' : '<div class="wait">One moment…</div>'; return; }
  const per = band === TT_CA ? 6 : 4, w = band === TT_CA ? 210 : 315, st = Math.max(0, Math.min(fi - (per === 6 ? 2 : 1), R.length - per));
  const cell = (x, i) => {
    const f = on && i === fi ? ' f' : '';
    if (band === TT_CA) return `<div class="cs${f}">${x.img ? `<img src="${esc(x.img)}" alt="" onerror="this.remove()">` : `<u>${esc(x.n.split(' ').map(y => y[0]).join('').slice(0, 2))}</u>`}<b>${esc(x.n)}</b><em>${esc(x.ch || '')}</em></div>`;
    if (band === TT_ED) {
      const se = it.se, me = se && se.s === x.s && se.e === x.e, seen = se && (x.s < se.s || x.s === se.s && x.e < se.e), left = me && it.cont && /^(\d+)m left/.exec(it.cont.badge || '');
      const k = (d.eps.some(y => y.s !== x.s) ? `S${x.s} ` : '') + 'E' + x.e, sub = seen ? 'watched' : left ? left[1] + ' min left' : x.t > Date.now() ? 'out ' + new Date(x.t).toLocaleDateString('en-GB', { day:'numeric', month:'short' }) : (x.run || d.run) ? tnLen(x.run || d.run) : '';
      return `<div class="ep${f}${seen && !f ? ' dim' : ''}"><i class="no"></i>${x.img ? `<img src="${esc(x.img)}" alt="" onerror="this.remove()">` : ''}${left ? `<s style="width:${Math.max(4, 100 - (it.cont.p ? 100 - it.cont.p : 50))}%"></s>` : ''}<div class="c"><em>${esc(k + (sub ? ' · ' + sub : ''))}</em><b>${esc(x.n || 'Episode ' + x.e)}</b></div></div>`;
    }
    return `<div class="ep${f}"><i class="no"></i><img src="${esc(x.img)}" alt="" onerror="this.remove()"><div class="c"><em>${esc([x.kind === 'tv' ? 'Series' : 'Film', x.y].filter(Boolean).join(' · '))}</em><b>${esc(x.n)}</b></div></div>`;
  };
  const h = `<div class="rw ${band === TT_CA ? 'ca' : 'eps'}">${R.slice(st, st + per).map((x, j) => cell(x, st + j)).join('')}</div>`;
  if (el.dataset.h !== h) { el.dataset.h = h; el.innerHTML = h; }
}
// what else the actor in focus was in (TMDB, once each)
function ttAlso(c){
  if (!c.id || tt.also[c.id] !== undefined) return; tt.also[c.id] = '';
  tmdbGet(`person/${c.id}/combined_credits`).then(x => {
    const me = String(tt.it.name || '').toLowerCase(), seen = new Set();
    tt.also[c.id] = (x.cast || []).filter(y => (y.title || y.name) && (y.vote_count || 0) > 300 && String(y.title || y.name).toLowerCase() !== me && !(y.genre_ids || []).includes(10767) && !(y.genre_ids || []).includes(10763))
      .sort((a, b) => (b.vote_count || 0) - (a.vote_count || 0)).map(y => y.title || y.name).filter(n => !seen.has(n) && seen.add(n)).slice(0, 4).join(', ');
    if (tt.open) ttDraw();
  }).catch(() => {});
}

// ---- the remote
function ttKey(k){
  const blocks = ttBlocks(), tabs = ttTabs(), R = ttRows() || [];
  if (ty.on) {
    if (k === 'back') { ttYtStop(); ttDraw(); return; }
    if (ty.full) { if (k === 'ok') { ty.full = false; ttYtDraw(); } return; }
  }
  if (k === 'back') { if (tt.row === 0 && blocks[tt.c] === 'en' && tt.mi > 0) tt.mi = 0; else ttClose(); ttDraw(); return; }
  if (tt.row === 0) {
    const b = blocks[Math.min(tt.c, blocks.length - 1)], O = ttOthers();
    if (k === 'left' && tt.c > 0) tt.c--; else if (k === 'right' && tt.c < blocks.length - 1) { tt.c++; tt.mi = 0; }
    else if (b === 'en' && (k === 'up' || k === 'down') && O.length > 1 && (k === 'up' ? tt.mi > 0 : tt.mi < O.length - 1)) tt.mi += k === 'up' ? -1 : 1;
    else if (k === 'down' && tabs.length) { tt.row = 1; tt.tab = 0; }
    else if (k === 'ok' || k === 'play') {
      if (b === 'ac' || k === 'play') ttDo(tt.b[0]); else if (b === 'tr') ttTrailer(); else if (O[tt.mi]) ttDo(O[tt.mi]);
    }
  } else {
    const band = tabs[tt.tab], fi = tt.f[band] || 0;
    if (k === 'left' && fi > 0) tt.f[band] = fi - 1; else if (k === 'right' && fi < R.length - 1) tt.f[band] = fi + 1;
    else if (k === 'up') { if (tt.tab > 0) tt.tab--; else tt.row = 0; }
    else if (k === 'down' && tt.tab < tabs.length - 1) tt.tab++;
    else if (k === 'ok') ttPick(band, R[fi]);
    else if (k === 'play') ttDo(tt.b[0]);
  }
  ttDraw();
}
function ttDo(b){ if (!b) return; const r = b[1](); if (r === false) toast(`Couldn't open it`); if (tt.open && r === true) ttDraw(); }
// ---- the trailer, inside the picture block: only on OK, never by itself. OK again = full screen and back; Back = stop. If YouTube will not play it here, TizenTube does.
const ty = { on:false, full:false, ok:false, t:0, d:0, q:'', id:'', to:0 };
function ttTrailer(){
  const it = tt.it; if (!it.trailer) return;
  if (ty.on) { ty.full = !ty.full; ttYtDraw(); return; }
  Object.assign(ty, { on:true, full:false, ok:false, t:0, d:0, q:'', id:it.trailer });
  $('bkT').querySelector('.ph').insertAdjacentHTML('beforeend', `<iframe id="ttYt" allow="autoplay; encrypted-media" src="https://lion.home/yt.html?v=${encodeURIComponent(it.trailer)}"></iframe><div class="yb"><i></i></div><div class="yl"></div>`);
  clearTimeout(ty.to); ty.to = setTimeout(() => { if (ty.on && !ty.ok) ttYtFail('nothing after 12 s'); }, 12000);
  A.log('trailer in the page: ' + it.trailer); ttYtDraw();
}
function ttYtStop(){
  if (!ty.on) return; ty.on = false; ty.full = false; clearTimeout(ty.to);
  const T = $('bkT'); if (T) { T.classList.remove('yfull'); T.querySelectorAll('#ttYt,.ph .yb,.ph .yl').forEach(x => x.remove()); }
}
function ttYtFail(why){ A.log('trailer in the page failed: ' + why); const id = ty.id; ttYtStop(); if (tt.open && typeof A.openTrailer === 'function') { toast('Opening the trailer in TizenTube', 2500); A.openTrailer(id); ttDraw(); } }
addEventListener('message', e => {
  const d = e.data; if (!d || !d.lionYt || !ty.on || d.v !== ty.id) return;
  if (d.err != null) { ttYtFail('error ' + d.err); return; }
  if (d.s === 1 && !ty.ok) { ty.ok = true; clearTimeout(ty.to); A.log('trailer playing in the page'); }
  if (d.t != null) { ty.t = d.t; ty.d = d.d || 0; if (d.q && d.q !== ty.q) { ty.q = d.q; A.log('trailer quality ' + d.q); } }
  if (d.end) { ttYtStop(); if (tt.open) ttDraw(); return; }
  ttYtDraw();
});
function ttYtDraw(){
  const T = $('bkT'); if (!T) return; T.classList.toggle('yfull', ty.on && ty.full); if (!ty.on) return;
  const b = T.querySelector('.ph .yb i'), l = T.querySelector('.ph .yl'), mm = s => Math.floor(s / 60) + ':' + pad(Math.floor(s % 60));
  if (b) b.style.width = (ty.d ? Math.min(100, ty.t / ty.d * 100) : 0) + '%';
  if (l) l.textContent = ty.ok ? `Trailer · ${mm(ty.t)}${ty.d ? ' of ' + mm(ty.d) : ''}` : 'Trailer · starting…';
  const tr = T.querySelector('.tr'); tr.children[1].textContent = 'Playing'; tr.children[2].textContent = ty.full ? 'OK: back to the page' : 'OK: full screen'; tr.classList.add('pl');
}
{ const P = window.onPauseLauncher; window.onPauseLauncher = function(){ ttYtStop(); if (P) P(); }; }
function ttPick(band, x){
  if (!x) return; const it = tt.it;
  if (band === TT_ED) { if (typeof A.openNuvioEp === 'function' && A.hasApp(NUVIO)) A.openNuvioEp(it.imdb, it.name, x.s, x.e, it.poster || '', it.background || '', it.logo || ''); else ttDo(tt.b[0]); return; }
  if (band === TT_CA) return;
  // more like this: its own page, from its IMDb id
  tmdbGet(`${x.kind}/${x.tm}/external_ids`).then(e => {
    if (!tt.open || !e.imdb_id) { if (!e.imdb_id) toast('Not on Nuvio’s list'); return; }
    const n = { section:'more', imdb:e.imdb_id, type:x.kind === 'tv' ? 'series' : 'movie', name:x.n, background:x.img.replace('/w780/', '/w1280/'), releaseInfo:x.y, genres:[] };
    cinemeta(n.type, n.imdb).then(m => { if (m) { n.poster = m.poster; n.logo = m.logo; n.description = m.description; n.imdbRating = m.imdbRating; n.genres = m.genres || m.genre || []; n.runtime = m.runtime; n.trailer = trailerOf(m); }
      tt.stack.push({ it:tt.it, b:tt.b, sub:tt.sub }); ttShow(n, buttonsFor(n), (n.genres || []).slice(0, 2).join(', ')); });
  }).catch(() => toast('Couldn’t look it up'));
}

// ---- into Blocks: Down on a film or series opens its page; the page takes the remote while it is open
{ const K = bkKey; bkKey = function(k){
    if (tt.open) { ttKey(k); return; }
    if (zone === 'hero' && k === 'down' && bk.b === 0 && bk.v && bk.v.it && !(md.panel && (MD || TD))) { ttOpen(bk.v.it, bk.v.btns, bk.v.ac2); return; }
    K(k);
  }; }
{ const S = bkShow; bkShow = function(j){ S(j); if (tt.open && (!BLK || EC || zone !== 'hero')) { ttYtStop(); tt.open = false; tt.seq++; const T = $('bkT'); if (T) T.classList.remove('on'); } }; }
setInterval(() => { if (tt.open) ttDraw(); }, 30000);
// Home on the remote while the page is open (Lion in front): back to the start, the trailer stopped
document.addEventListener('DOMContentLoaded', () => { const H = window.onHomePressed; window.onHomePressed = function(front){ if (front && tt.open) { tt.stack = []; ttClose(); } return H && H(front); }; });
