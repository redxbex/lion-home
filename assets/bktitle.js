// A title's world (2 Jan 2027, mockups-v2/blocks/w-world.html, chosen: "floors", the door, one photo on the title page, Episodes and Videos).
// Down on a film or series in Blocks opens its title page; below it, floors: Episodes, Cast, Videos, Reviews, Made by, More like this (only the
// ones there is something for). The whole page moves up and down a floor (one moving layer, transform only: light on the TV).
// On the title page, Episodes and Videos the right side is one photo, with the floor below's name in giant letters cut by the screen's edge (the
// door); what OK does is listed in the grey panel (the chosen one is the red block). Up/Down walk those rows, past them the floor changes.
// Cast, Reviews, Made by and More like this keep their blocks. Left/Right walk what is on a floor. OK on a person slides their page in (their
// other work); OK on one of those, or on More like this, opens that title with the important things only: the path ends there. Back walks back;
// on a floor, Back goes up to the title page; there, it closes. Cinemeta gives the facts, cast names and episodes; a TMDB key adds the rest.
const tt = { open:false, it:null, b:[], sub:'', d:null, f:0, fl:['lobby'], i:{}, r:{}, rv:false, deep:[], seq:0, pp:{}, fade:0 };
const TT_N = { lobby:'', eps:'Episodes', cast:'Cast', vid:'Videos', rev:'Reviews', crew:'Made by', more:'More like this' };
const TT_ROWS = { lobby:1, eps:1, vid:1 };
const ttList = k => { const d = tt.d || {}; return k === 'eps' ? d.eps : k === 'cast' ? d.cast : k === 'vid' ? d.vids : k === 'rev' ? d.revs : k === 'crew' ? d.crew : k === 'more' ? d.more : []; };
const ttCount = k => { const L = ttList(k) || []; return k === 'eps' ? `${L.length} episodes` : k === 'cast' || k === 'crew' ? `${L.length} ${L.length === 1 ? 'person' : 'people'}` : k === 'vid' ? `${L.length} video${L.length === 1 ? '' : 's'}` : k === 'rev' ? `${L.length} review${L.length === 1 ? '' : 's'}` : `${L.length} titles`; };
const ttE = s => esc(String(s == null ? '' : s));
const ttImg = (u, cls, st) => u ? `<img class="${cls || ''}" src="${ttE(u)}" alt="" style="${st || ''}" onerror="this.style.opacity=0">` : '';
const ttCut = (s, n) => { s = String(s || '').replace(/\s+/g, ' ').trim(); if (s.length <= n) return s; const c = s.slice(0, n), p = Math.max(c.lastIndexOf('. '), c.lastIndexOf('! '), c.lastIndexOf('? ')); return p > n * .55 ? c.slice(0, p + 1) : c.replace(/\s+\S*$/, '') + '…'; };
const ttYear = s => String(s || '').slice(0, 4);
const ttMon = t => { const d = new Date(t); return isNaN(d) ? '' : d.toLocaleDateString('en-GB', { month:'short', year:'numeric' }); };
const ttDay = t => new Date(t).toLocaleDateString('en-GB', { day:'numeric', month:'short', year:'numeric' });
const ttFS = n => n === 1 ? '1 film or series' : `${n} films and series`;
const ttInit = n => String(n || '').split(' ').map(x => x[0] || '').join('').slice(0, 2);

// ---- what is known about the title
const ttLead = it => { const id = artTT(it); if (!id) return ''; let j = (ART.mem[id] || {}).j; if (!j) try { j = JSON.parse(localStorage.getItem('art1:' + id) || 'null'); } catch(e) {} return j && (j.b || [])[0] ? artUrl(j.b[0][0], 'w1280') : ''; };   // the title page's picture, if TMDB's answer is kept already: opened on it, no swap
async function ttLoad(it){
  const series = it.type === 'series', d = { img:ttLead(it) || it.background || '', cast:[], more:[], eps:[], vids:[], revs:[], crew:[], run:tnMin(it.runtime), year:String(it.releaseInfo || '').replace(/[–-]$/, ''), genres:it.genres || [], rating:it.imdbRating || '' };
  const m = it.imdb ? await cinemeta(series ? 'series' : 'movie', it.imdb).catch(() => null) : null;
  if (m) {
    d.run = d.run || tnMin(m.runtime); d.year = d.year || String(m.releaseInfo || m.year || ''); if (!d.genres.length) d.genres = m.genres || m.genre || []; d.rating = d.rating || m.imdbRating || '';
    d.desc = m.description || it.description || '';
    d.cast = (m.cast || []).slice(0, 8).map(n => ({ n, ch:'', img:'' })); const dr = (m.director || [])[0]; if (dr) d.dir = { n:dr, img:'' };
    (m.director || []).slice(0, 2).forEach(n => d.crew.push({ n, r:'Director' })); (m.writer || []).slice(0, 2).forEach(n => { if (!d.crew.some(c => c.n === n)) d.crew.push({ n, r:'Writer' }); });
    if (series) d.eps = (m.videos || []).filter(v => +v.season > 0 && (v.episode || v.number)).map(v => ({ s:+v.season, e:+(v.episode || v.number), n:v.name || v.title || '', img:v.thumbnail || '', t:Date.parse(v.released || v.firstAired) || 0, o:v.overview || v.description || '' }))
      .sort((a, b) => a.s - b.s || a.e - b.e);
  }
  const tr = it.trailer || trailerOf(m); if (tr) d.vids = [{ k:tr, n:'Trailer', ty:'Trailer', t:'' }];
  let k = ''; try { k = tmdbKey(); } catch(e) {}
  if (k && it.imdb) try {
    const f = await tmdbGet('find/' + it.imdb, { external_source:'imdb_id' }), T = f.tv_results || [], M = f.movie_results || [];
    const [kind, r] = series && T[0] ? ['tv', T[0]] : M[0] ? ['movie', M[0]] : T[0] ? ['tv', T[0]] : [];
    if (r) {
      d.kind = kind; d.tm = r.id;
      const x = await tmdbGet(`${kind}/${r.id}`, { append_to_response:(kind === 'tv' ? 'aggregate_credits' : 'credits') + ',recommendations,videos,reviews,images', include_image_language:'null,xx' }), cr = (kind === 'tv' ? x.aggregate_credits : x.credits) || {};
      const P = p => p ? artUrl(p, 'h632') : '';
      if ((cr.cast || []).length) d.cast = cr.cast.slice(0, 12).map(c => ({ n:c.name, ch:kind === 'tv' ? ((c.roles || [])[0] || {}).character || '' : c.character || '', img:P(c.profile_path), id:c.id }));
      if (kind === 'movie') { const dr = (cr.crew || []).find(c => c.job === 'Director'); if (dr) d.dir = { n:dr.name, img:P(dr.profile_path), id:dr.id }; d.run = x.runtime || d.run; }
      else { d.by = (x.created_by || []).map(c => c.name).slice(0, 2).join(' and '); d.net = ((x.networks || [])[0] || {}).name || ''; d.run = d.run || (x.episode_run_time || [])[0] || 0; d.tv = r.id; }
      d.desc = x.overview || d.desc; d.tmv = x.vote_average ? x.vote_average.toFixed(1) : '';
      d.crew = ttCrew(kind, x, cr) || d.crew;
      d.more = ((x.recommendations || {}).results || []).filter(y => y.backdrop_path).slice(0, 12).map(y => ({ tm:y.id, kind:y.media_type || kind, n:y.title || y.name, img:artUrl(y.backdrop_path, 'w1280'), th:artUrl(y.backdrop_path, 'w300'), y:ttYear(y.release_date || y.first_air_date), v:y.vote_average ? y.vote_average.toFixed(1) : '', s:y.overview || '' }));
      const V = ((x.videos || {}).results || []).filter(v => v.site === 'YouTube' && v.key), rank = v => ({ Trailer:0, Teaser:1, Featurette:2, 'Behind the Scenes':3, Clip:4 })[v.type] ?? 5;
      if (V.length) d.vids = V.sort((a, b) => rank(a) - rank(b) || String(b.published_at).localeCompare(String(a.published_at))).slice(0, 12).map(v => ({ k:v.key, n:v.name || v.type, ty:v.type, t:v.published_at || '' }));
      d.revs = ((x.reviews || {}).results || []).map(v => ({ a:v.author || (v.author_details || {}).username || 'A reviewer', s:(v.author_details || {}).rating, t:v.created_at, q:ttClean(v.content) })).filter(v => v.q.length > 40).slice(0, 12);
      const a = await artGet(it).catch(() => null); if (a && (a.b || [])[0]) d.img = artUrl(a.b[0][0], 'w1280');
      // the Videos floor: the title's own pictures without lettering, at full size (YouTube's are small and carry their own words); not the title page's one
      const lead = a && (a.b || [])[0] ? a.b[0][0] : '', by = (p, q) => q.vote_average - p.vote_average || q.vote_count - p.vote_count;
      d.bk = ((x.images || {}).backdrops || []).filter(b => !b.iso_639_1 || b.iso_639_1 === 'xx').filter(b => b.width >= 1280 && b.file_path !== lead).sort(by).map(b => b.file_path);
    }
  } catch(e) { A.log('title page tmdb: ' + e); }
  return d;
}
const ttClean = s => String(s || '').replace(/\r/g, '').replace(/!?\[([^\]]*)\]\([^)]*\)/g, '$1').replace(/<[^>]+>/g, '').replace(/[*_#>`~]+/g, '').replace(/\s+/g, ' ').trim();
// who made it: the creators or the director first, then writing, music and the camera (one line each, jobs joined)
function ttCrew(kind, x, cr){
  const L = [], add = (n, r, id, img) => { if (!n) return; const o = L.find(c => c.n === n); if (o) { if (!o.r.includes(r)) o.r += ' · ' + r; } else L.push({ n, r, id, img }); };
  const J = { Director:'Director', Screenplay:'Screenplay', Writer:'Writer', Novel:'Novel', Story:'Story', 'Original Music Composer':'Music', 'Director of Photography':'Cinematography', Producer:'Producer' };
  if (kind === 'tv') {
    (x.created_by || []).forEach(c => add(c.name, 'Created by', c.id));
    const C = (cr.crew || []).map(c => ({ ...c, job:(c.jobs || []).sort((a, b) => b.episode_count - a.episode_count)[0] || {} }));
    for (const j of ['Original Music Composer', 'Director of Photography', 'Writer', 'Director']) C.filter(c => c.job.job === j).sort((a, b) => b.job.episode_count - a.job.episode_count).slice(0, 1).forEach(c => add(c.name, J[j], c.id));
  } else for (const j of ['Director', 'Screenplay', 'Writer', 'Novel', 'Original Music Composer', 'Director of Photography', 'Producer']) (cr.crew || []).filter(c => c.job === j).slice(0, j === 'Producer' ? 1 : 2).forEach(c => add(c.name, J[j], c.id));
  return L.length ? L.slice(0, 8) : null;
}
// one season's stills, running times and summaries from TMDB (once each)
function ttSeason(s){
  const d = tt.d; if (!d || !d.tv || d['s' + s]) return; d['s' + s] = 1; const q = tt.seq;
  tmdbGet(`tv/${d.tv}/season/${s}`).then(x => { if (tt.seq !== q) return;
    for (const e of x.episodes || []) { const y = d.eps.find(z => z.s === s && z.e === e.episode_number); if (y) { if (e.runtime) y.run = e.runtime; if (e.still_path) { y.img = artUrl(e.still_path, 'original'); y.big = 1; } if (e.name) y.n = e.name; if (e.overview) y.o = e.overview; if (e.air_date && !y.t) y.t = Date.parse(e.air_date); } }
    ttDraw(); }).catch(() => {});
}
// a person: born where and when, a few lines, and their other work with pictures (TMDB, once each)
function ttPerson(p){
  if (!p || !p.id) return null; const c = tt.pp[p.id]; if (c) return c.ok ? c : null;
  tt.pp[p.id] = { ok:false };
  tmdbGet(`person/${p.id}`, { append_to_response:'combined_credits' }).then(x => {
    const cc = x.combined_credits || {}, me = tt.d && tt.d.tm, seen = new Set();
    const src = p.crew ? (cc.crew || []) : (cc.cast || []);
    const W = src.filter(y => y.backdrop_path && (y.title || y.name) && y.id !== me && !(y.genre_ids || []).some(g => g === 10767 || g === 10763) && (y.vote_count || 0) > 20)
      .sort((a, b) => (b.vote_count || 0) - (a.vote_count || 0)).filter(y => !seen.has(y.id) && seen.add(y.id)).slice(0, 14)
      .map(y => ({ tm:y.id, kind:y.media_type, n:y.title || y.name, img:artUrl(y.backdrop_path, 'w1280'), th:artUrl(y.backdrop_path, 'w300'), r:p.crew ? y.job : y.character || '', y:ttYear(y.release_date || y.first_air_date), v:y.vote_average ? y.vote_average.toFixed(1) : '', s:y.overview || '' }));
    const pl = String(x.place_of_birth || '').split(',').map(s => s.trim()).filter(Boolean), place = pl.length > 2 ? pl[0] + ', ' + pl[pl.length - 1] : pl.join(', ');
    tt.pp[p.id] = { ok:true, born:ttYear(x.birthday), place, dept:x.known_for_department === 'Acting' ? 'Actor' : x.known_for_department || '', bio:ttCut(x.biography, 230), works:W, all:seen.size };
    if (tt.open) ttDraw();
  }).catch(() => { tt.pp[p.id] = { ok:true, works:[], bio:'', born:'', place:'' }; if (tt.open) ttDraw(); });
  return null;
}

// ---- open and close
function ttOpen(it, btns, sub){
  ttBuild(); ttYtStop(); Object.assign(tt, { open:true, it, b:btns || [], sub:sub || '', d:null, f:0, fl:['lobby'], i:{}, r:{}, rv:false, deep:[] }); const q = ++tt.seq;
  const T = $('bkT'); T.classList.add('on'); $('ttD').innerHTML = '';  [...$('ttW').children].forEach(x => x.remove());
  twPlace(true); ttDraw();
  ttLoad(it).then(d => { if (tt.seq !== q) return; tt.d = d;
    const se = it.se || (it.ne && (it.ne.list ? it.ne.last : it.ne.next)); if (se && d.eps.length) { const k = d.eps.findIndex(x => x.s === se.s && x.e === se.e); if (k >= 0) tt.i.eps = k; }
    tt.fl = ['lobby', ...['eps', 'cast', 'vid', 'rev', 'crew', 'more'].filter(k => (ttList(k) || []).length)];
    ttDraw(); });
}
function ttClose(){
  ttYtStop(); tt.open = false; tt.seq++; const T = $('bkT'); if (T) T.classList.remove('on'); bk.k.tt = ''; bkShow(true);
}
function ttBuild(){
  if ($('bkT')) return;
  $('bk').insertAdjacentHTML('beforeend', `<div id="bkT"><div id="ttW"></div><div id="ttSh"></div><div id="ttD"></div></div>`);
}
// the page moves: the floors stacked, one layer; a deeper page slides in from the right over them
function twPlace(now){
  const W = $('ttW'); if (!W) return;
  if (now) { W.style.transition = 'none'; W.offsetWidth; }
  W.style.transform = `translateY(${-tt.f * 1080}px)` + (tt.deep.length ? ' translateX(-240px)' : '');
  $('bkT').classList.toggle('deep', tt.deep.length > 0);
  if (now) { W.offsetWidth; W.style.transition = ''; }
}
function ttGo(j){
  if (j < 0 || j >= tt.fl.length || j === tt.f) return; ttYtStop(); tt.rv = false; tt.f = j; ttDraw(); twPlace();
  clearTimeout(tt.fade); tt.fade = setTimeout(ttTrim, 800);
}
function ttTrim(){ [...$('ttW').children].forEach(el => { if (Math.abs(+el.dataset.j - tt.f) > 1) { el.innerHTML = ''; el.dataset.h = ''; } }); }   // only the floor in view and its neighbours keep pictures

// ---- drawing
function ttDraw(){
  if (!tt.open) return; const W = $('ttW');
  for (let j = Math.max(0, tt.f - 1); j <= Math.min(tt.fl.length - 1, tt.f + 1); j++) {
    let el = W.querySelector(`.fl[data-j="${j}"]`);
    if (!el) { el = document.createElement('div'); el.className = 'fl'; el.dataset.j = j; el.style.top = j * 1080 + 'px'; W.appendChild(el); }
    if (ty.on && ty.host && el.contains(ty.host)) continue;
    const k = tt.fl[j], h = TT_F[k](j);
    if (el.dataset.h !== h) {
      const had = new Set([...el.querySelectorAll('img.ld')].map(i => i.src));   // pictures on screen already: they stay, not faded in again
      el.dataset.h = h; el.innerHTML = h;
      el.querySelectorAll('img').forEach(i => { if (had.has(i.src)) { i.style.transition = 'none'; i.classList.add('ld'); } });
      ttImgs(el);
    }
    el.classList.toggle('on', j === tt.f && !tt.deep.length);
  }
  [...W.children].forEach(el => { if (+el.dataset.j >= tt.fl.length) el.remove(); });
  ttDrawDeep();
  if (ty.on) ttYtDraw();
}
// pictures fade in once they have loaded; a YouTube picture that is only a placeholder takes the smaller one
// Blocks dark: a photo with words on it is dimmed as a whole (bkdark.css, --tb), by how bright it is: a light one more, a dark one less, so the words read
// and no photo goes murky. The brightness comes from a small copy asked for on its own (CORS), so a picture from a host without CORS still shows, at .52.
const ttLum = {};   // address -> mean brightness 0..1, -1 (could not be read), or the pictures waiting for it
const ttTb = m => Math.max(.45, Math.min(.78, Math.pow(.18 / Math.max(.05, m), .7))).toFixed(2);   // .18: the mean Home's close-ups show at
function ttDim(im, done){
  const u = im.src, put = x => { const m = ttLum[u]; if (m >= 0 && x.src === u) x.style.setProperty('--tb', ttTb(m)); if (x.ttDone) { x.ttDone(); x.ttDone = null; } };
  im.ttDone = done; if (done) setTimeout(() => put(im), 500);
  const k = ttLum[u]; if (typeof k === 'number') { put(im); return; } if (k) { k.push(im); return; }
  const w = ttLum[u] = [im], p = new Image(); p.crossOrigin = 'anonymous';
  p.onload = () => { try {
    const c = document.createElement('canvas'); c.width = 48; c.height = 27; const x = c.getContext('2d'); x.drawImage(p, 0, 0, 48, 27);
    const d = x.getImageData(0, 0, 48, 27).data; let t = 0; for (let i = 0; i < d.length; i += 4) t += .2126 * d[i] + .7152 * d[i + 1] + .0722 * d[i + 2];
    ttLum[u] = t / (d.length / 4) / 255;
  } catch(e) { ttLum[u] = -1; } w.forEach(put); };
  p.onerror = () => { ttLum[u] = -1; w.forEach(put); };   // a host without CORS: the picture stays at .52
  p.src = u.replace(/(image\.tmdb\.org\/t\/p\/)[^/]+\//, '$1w300/').replace(/\/(maxres|hq)default\.jpg$/, '/mqdefault.jpg');
}
function ttImgs(root){
  root.querySelectorAll('img').forEach(im => {
    const on = () => { if (/\/maxresdefault\.jpg$/.test(im.src) && im.naturalWidth <= 120) { im.src = im.src.replace('maxresdefault', 'hqdefault'); im.classList.add('hq'); return; } if (im.classList.contains('f')) { const hold = $('stage').classList.contains('bkd') && !im.classList.contains('ld'); ttDim(im, hold ? () => im.classList.add('ld') : null); if (hold) return; } im.classList.add('ld'); };   // Blocks dark: it fades in once its dimming is known   // hq: 4:3 with bars, scaled past them
    im.addEventListener('load', on); if (im.complete && im.naturalWidth) on();   // the listener stays: a swapped picture fades in too
  });
}
const ttGp = (inner, foot) => `<div class="tp g">${bkTopH()}${inner}${foot || ''}</div>`;
const ttCue = j => { const nx = tt.fl[j + 1]; return `<div class="cue"><em>Floor ${j} of ${tt.fl.length - 1}</em><b>${nx ? '↓ ' + ttE(TT_N[nx]) : '↑ Back up'}</b></div>`; };
const ttSqN = n => Math.ceil(Math.min(30, n) / 10);   // rows of season squares: 10 to a row (44px + a 10px gap in 570px)
const ttSqY = n => 206 + ttSqN(n) * 54 + 16;          // the first line under squares that start at 206
const TT_RH = 132;   // a row in the grey panel: the big word and the small line under it, with room below
const ttRowsH = (A, r, top) => A.map((a, n) => `<div class="oa${n === r ? ' f' : ''}" style="top:${top + n * TT_RH}px"><b>${ttE(a[0])}</b><em>${ttE(a[1] || '')}</em></div>`).join('');
// the door: the floor below's name at the foot of the photo, cut by the screen's edge
function ttDoor(j){
  const nx = tt.fl[j + 1]; if (!nx) return tt.d ? `<div class="dl">↑ Back up</div>` : '';
  const w = TT_N[nx], f = Math.floor(Math.min(290, 1190 / Math.max(.5, bkW(w, 800))));
  return `<div class="dl" style="bottom:${Math.round(f * .65)}px">↓ ${ttE(ttCount(nx))}</div><div class="dr" style="font-size:${f}px;bottom:${-Math.round(f * .22)}px">${ttE(w)}</div>`;
}
const ttBig = (t, w, max) => { const L = bkLines(t, w), f = Math.min(max, Math.floor(L.f), L.l.length > 2 && max < 100 ? 64 : 999); return `<div class="ot" style="font-size:${f}px">${L.l.map(x => `<bdi>${ttE(x)}</bdi>`).join('<br>')}</div>`; };
const ttStrip = (L, i, cap) => { const a = Math.max(0, Math.min(i - 1, L.length - 4)); return L.slice(a, a + 4).map((x, n) => `<div class="st${a + n === i ? ' f' : ''}" style="left:${660 + n * 315}px">${ttImg(x.th || x.img, 'bw')}<div class="c">${cap(x)}</div></div>`).join(''); };

// the title page's rows: what OK does (the first button), the trailer on the photo, one more
function ttLobbyRows(){
  const it = tt.it, d = tt.d || {}, B = tt.b || [], R = [], e = tnEnd({ ...it, rt:d.run });
  if (B[0]) R.push([bkShort(bkBtn(B[0])), [tt.sub, e && e.a.replace('Ends', 'ends')].filter(Boolean).join(' · '), () => ttDo(B[0])]);
  const tr = it.trailer || (d.vids && d.vids[0] && d.vids[0].k);
  if (tr) R.push(['Trailer', 'Plays on the photo', () => ttYt(tr, 'Trailer', $('bkT').querySelector('.fl.on .one'))]);
  const O = B.slice(1).find(b => !/trailer/i.test(bkBtn(b))); if (O && R.length < 3) R.push([bkBtn(O), '', () => ttDo(O)]);
  if (!R.length) R.push(['Open', '', () => {}]);
  // as many as fit between the facts and the season squares
  const L = bkLines(it.name, 560), fs = Math.min(112, Math.floor(L.f)), nf = [1, (d.genres || []).length || d.rating, it.type === 'series' ? d.by : d.dir].filter(Boolean).length;
  const top = Math.round(150 + L.l.length * fs * .92 + 30) + nf * 42 + 40, fh = ttFootH();
  return R.slice(0, Math.max(1, Math.floor((1080 - 44 - fh - top) / TT_RH)));
}
function ttFootE(){ const it = tt.it, d = tt.d || {}; if (it.type !== 'series' || !(d.eps || []).length) return null; const s = it.se ? it.se.s : d.eps[0].s; return d.eps.filter(x => x.s === s); }
const ttFootH = () => { const E = ttFootE(); return E ? 96 + ttSqN(E.length) * 54 : 0; };
function ttSeasonSq(E, on, foc){ const now = Date.now(); return `<div class="sq">${E.slice(0, 30).map(x => `<i class="${x === foc ? 'n' : on && x.s === on.s && x.e < on.e || on && x.s < on.s ? 'w' : !foc && on && x.s === on.s && x.e === on.e ? 'n' : x.t > now ? 'f' : ''}"></i>`).join('')}</div>`; }
const TT_F = {
  lobby(j){
    const it = tt.it, d = tt.d || {}, series = it.type === 'series', L = bkLines(it.name, 560), fs = Math.min(112, Math.floor(L.f));
    const ft = Math.round(150 + L.l.length * fs * .92 + 30);
    const l1 = [series ? 'Series' : 'Film', d.year, series ? d.net : d.run ? tnLen(d.run) : ''].filter(Boolean).join(' · ');
    const l2 = [(d.genres || []).slice(0, 2).join(', '), d.rating && '★ ' + d.rating].filter(Boolean).join(' · ');
    const l3 = series ? (d.by ? 'By ' + d.by : '') : d.dir ? 'Directed by ' + d.dir.n : '';
    const F = [l1, l2, l3].filter(Boolean), R = ttLobbyRows(), r = Math.min(tt.r.lobby || 0, R.length - 1);  // ttLobbyRows keeps only what fits
    let foot = '', fh = 0;
    if (series && (d.eps || []).length) {
      const se = it.se, s = se ? se.s : d.eps[0].s, E = ttFootE(); fh = ttFootH();
      foot = `<div class="lab" style="bottom:${64 + ttSqN(E.length) * 54}px">Season ${s}${se && se.s === s ? ` · you’re on E${se.e}` : ` · ${E.length} episodes`}</div><div class="sqw" style="bottom:50px">${ttSeasonSq(E, se, null)}</div>`;
    }
    const top = Math.max(ft + F.length * 42 + 40, 1080 - 44 - fh - R.length * TT_RH - 10), n = Math.max(1, Math.min(R.length, Math.floor((1080 - 44 - fh - top) / TT_RH)));
    return ttGp(`<div class="tn rise" style="font-size:${fs}px">${L.l.map(x => `<bdi>${ttE(x)}</bdi>`).join('<br>')}</div>
      <div class="tf" style="top:${ft}px">${F.map((x, i) => `<p${i === 2 ? ' class="l"' : ''}>${ttE(x)}</p>`).join('') || (tt.d ? '' : '<p class="l">One moment…</p>')}</div>
      ${ttRowsH(R.slice(0, n), r, top)}${foot}`)
      + `<div class="tp one">${ttImg(d.img || ttLead(it) || it.background, 'f bw', 'object-position:50% 30%')}<i class="shd b"></i>${ttDoor(j)}</div>`;
  },
  eps(j){
    const it = tt.it, d = tt.d, i = Math.min(tt.i.eps || 0, d.eps.length - 1), x = d.eps[i], E = d.eps.filter(y => y.s === x.s), se = it.se;
    ttSeason(x.s);
    const me = se && se.s === x.s && se.e === x.e, seen = se && (x.s < se.s || x.s === se.s && x.e < se.e), left = me && it.cont && /^(\d+)m left/.exec(it.cont.badge || ''), run = x.run || d.run, now = Date.now();
    const R = x.t > now ? [['Not out yet', 'Out ' + ttDay(x.t)]] : [[left ? 'Resume' : seen ? 'Play again' : 'Play', [left ? left[1] + ' min left' : run ? tnLen(run) : '', (left || run) ? 'ends ' + tnHm(now + (left ? +left[1] : run) * 6e4) : ''].filter(Boolean).join(' · ')]];
    const info = [`Episode ${x.e} of ${E.length}`, x.t ? (x.t > now ? 'out ' : 'aired ') + ttDay(x.t) : ''].filter(Boolean).join(' · ');
    return ttGp(`<div class="sm">${ttE(it.name)} · Season ${x.s}</div><div class="sqw" style="top:206px">${ttSeasonSq(E, se, x)}</div>
      <div class="fc" style="top:${ttSqY(E.length)}px">${ttE(info)}</div><div class="tx" style="top:${ttSqY(E.length) + 58}px">${ttE(ttCut(x.o, 300))}</div>
      <div class="hn" style="top:${ttSqY(E.length) + 384}px">Left and right: episodes</div>${ttRowsH(R, 0, 1080 - 118 - TT_RH)}`)
      + `<div class="tp one">${ttImg(x.img || d.img, 'f bw', 'object-position:50% 40%')}<i class="shd t"></i><i class="shd b"></i>${ttBig(x.n || 'Episode ' + x.e, 1160, 124)}${ttDoor(j)}</div>`;
  },
  cast(j){
    const it = tt.it, L = tt.d.cast, i = Math.min(tt.i.cast || 0, L.length - 1), c = L[i], a = Math.max(0, Math.min(i - 1, L.length - 5));
    const p = j === tt.f ? ttPerson(c) : (c.id && tt.pp[c.id] && tt.pp[c.id].ok ? tt.pp[c.id] : null), nf = Math.min(76, Math.floor(570 / Math.max(.5, bkW(c.n, 800))));
    return ttGp(`<div class="sm">${ttE(it.name)}</div><div class="h1 rise" style="top:190px;font-size:150px">Cast</div>
      <div class="h1" style="top:420px;font-size:${nf}px">${ttE(c.n)}</div>${c.ch ? `<div class="fc l" style="top:${420 + nf + 18}px">as ${ttE(c.ch)}</div>` : ''}
      ${p && (p.born || p.place) ? `<div class="fc" style="top:${420 + nf + 66}px;font-size:26px">${ttE(['Born ' + p.born, p.place].filter(x => x && x !== 'Born ').join(' · '))}</div>` : ''}
      ${c.id ? `<div class="hn" style="top:${420 + nf + 130}px">OK: their other work</div>` : ''}`, ttCue(j))
      + L.slice(a, a + 5).map((x, n) => `<div class="pt${a + n === i ? ' f' : ''}" style="left:${660 + n * 252}px">${x.img ? ttImg(x.img) : `<u>${ttE(ttInit(x.n))}</u>`}<div class="c"><b>${ttE(x.n)}</b><em>${ttE(x.ch || '')}</em></div></div>`).join('')
      + `<div class="tp r act" style="left:660px;top:780px;width:420px;height:300px"><b style="font-size:76px;line-height:.95">Their<br>work</b><span>${p && p.works ? p.works.length ? ttFS(p.all) : 'Nothing found' : c.id ? 'Films and series' : 'Needs a TMDB key'}</span></div>
      <div class="tp k" style="left:1080px;top:780px;width:840px;height:300px"><div class="tx w">${ttE(p ? p.bio : '')}</div></div>`;
  },
  vid(j){
    const it = tt.it, L = tt.d.vids, i = Math.min(tt.i.vid || 0, L.length - 1), v = L[i], r = Math.min(tt.r.vid || 0, L.length > 1 ? 1 : 0);
    const R = [['Play', 'Plays on the photo'], ...(L.length > 1 ? [['Play them all', `${L.length} videos, one after another`]] : [])];
    // the video's own picture often carries its name: the name goes in the grey panel, the picture stays clean
    const VL = bkLines(v.n, 570), vf = Math.min(60, Math.floor(VL.f)), y0 = ttSqY(L.length), y1 = y0 + VL.l.length * vf * .98 + 22;
    return ttGp(`<div class="sm">${ttE(it.name)} · Videos</div><div class="sqw" style="top:206px"><div class="sq">${L.map((x, n) => `<i class="${n === i ? 'n' : ''}"></i>`).join('')}</div></div>
      <div class="h1" style="left:46px;top:${y0}px;font-size:${vf}px;line-height:.98">${VL.l.map(x => `<bdi>${ttE(x)}</bdi>`).join('<br>')}</div>
      <div class="fc" style="top:${y1}px">Video ${i + 1} of ${L.length}${v.ty && v.ty !== v.n ? ' · ' + ttE(v.ty) : ''}</div>${v.t ? `<div class="fc l" style="top:${y1 + 42}px">${ttE(ttDay(Date.parse(v.t)))}</div>` : ''}
      <div class="hn" style="top:${1080 - 118 - R.length * TT_RH - 96}px">Left and right: videos<br>Back stops one that plays</div>${ttRowsH(R, r, 1080 - 118 - R.length * TT_RH)}`)
      + `<div class="tp one">${ttImg((tt.d.bk || []).length ? artUrl(tt.d.bk[i % tt.d.bk.length], 'original') : `https://i.ytimg.com/vi/${encodeURIComponent(v.k)}/maxresdefault.jpg`, 'f bw', 'object-position:50% 40%')}<i class="shd b"></i>${ttDoor(j)}</div>`;
  },
  rev(j){
    const it = tt.it, d = tt.d, L = d.revs, i = Math.min(tt.i.rev || 0, L.length - 1), v = L[i], nx = L[(i + 1) % L.length], full = tt.rv && j === tt.f;
    const q = full ? ttCut(v.q, 1300) : ttCut(v.q, 280), qf = q.length < 120 ? 64 : q.length < 200 ? 56 : q.length < 300 ? 48 : q.length < 600 ? 38 : q.length < 900 ? 32 : 27;
    const score = d.rating || d.tmv || '';
    return ttGp(`<div class="sm">${ttE(it.name)}</div><div class="h1 rise" style="top:190px;font-size:140px">Reviews</div>
      ${score ? `<div class="h1" style="left:34px;top:390px;font-size:230px;letter-spacing:-.06em">${ttE(score)}</div><div class="fc l" style="top:630px">${d.rating ? 'IMDb' + (d.tmv ? ' · TMDB ' + d.tmv : '') : 'TMDB'}</div>` : ''}
      <div class="hn" style="top:700px">Left and right: reviews<br>OK: ${full ? 'the start again' : 'read it all'}</div>`, ttCue(j))
      + `<div class="tp k" style="left:660px;top:0;width:1260px;height:780px"><div class="q1">“</div><div class="qt" style="font-size:${qf}px;top:${full ? 170 : 220}px">${ttE(q)}</div>
        <div class="qa"><b>${ttE(v.a)}</b>${v.s ? ` · ★ ${ttE(v.s)} / 10` : ''}${v.t ? ' · ' + ttE(ttMon(v.t)) : ''}</div></div>
      <div class="tp r act" style="left:660px;top:780px;width:420px;height:300px"><b style="font-size:80px;line-height:.95">${full ? 'The<br>start' : 'Read<br>it all'}</b><span>${i + 1} of ${L.length}</span></div>
      <div class="tp k2" style="left:1080px;top:780px;width:840px;height:300px">${L.length > 1 ? `<div class="lab" style="top:40px">Next</div><div class="tx d" style="top:88px">“${ttE(ttCut(nx.q, 150))}”</div>` : ''}</div>`;
  },
  crew(j){
    const it = tt.it, L = tt.d.crew, i = Math.min(tt.i.crew || 0, L.length - 1), a = Math.max(0, Math.min(i - 1, L.length - 4));
    return ttGp(`<div class="sm">${ttE(it.name)}</div><div class="h1 rise" style="top:190px;font-size:140px">Made by</div>
      <div class="fc l" style="top:360px">${ttE(ttCount('crew'))}</div><div class="hn" style="top:430px">Left and right: the people${L.some(c => c.id) ? '<br>OK: their other work' : ''}</div>`, ttCue(j))
      + L.slice(a, a + 4).map((c, n) => { const f = Math.min(104, Math.floor(1160 / Math.max(.5, bkW(c.n, 800)))); return `<div class="cr${a + n === i ? ' f' : ''}" style="top:${n * 270}px"><b style="font-size:${f}px">${ttE(c.n)}</b><em>${ttE(c.r)}</em>${c.id ? '<s>OK · their work</s>' : ''}</div>`; }).join('');
  },
  more(j){
    const it = tt.it, L = tt.d.more, i = Math.min(tt.i.more || 0, L.length - 1), m = L[i];
    return ttGp(`<div class="sm">${ttE(it.name)}</div><div class="h1 rise" style="top:190px;font-size:120px;line-height:.92">More<br>like this</div>
      <div class="fc l" style="top:430px">${ttE(ttCount('more'))}</div><div class="hn" style="top:500px">OK opens it<br>The path ends there</div>`, ttCue(j))
      + `<div class="tp" style="left:660px;top:0;width:1260px;height:540px">${ttImg(m.img, 'f bw')}<i class="shd b"></i>${ttBig(m.n, 1160, 110).replace('class="ot"', 'class="ot bt"')}</div>
      <div class="tp r act" style="left:660px;top:540px;width:420px;height:240px"><b>Open</b><span>${ttE([m.kind === 'tv' ? 'Series' : 'Film', m.y, m.v && '★ ' + m.v].filter(Boolean).join(' · '))}</span></div>
      <div class="tp k" style="left:1080px;top:540px;width:840px;height:240px"><div class="tx w" style="top:38px;font-size:26px">${ttE(ttCut(m.s, 230))}</div></div>`
      + ttStrip(L, i, x => `<em>${ttE([x.kind === 'tv' ? 'Series' : 'Film', x.y].filter(Boolean).join(' · '))}</em><b>${ttE(x.n)}</b>`);
  },
};

// ---- deeper: a person (their other work), then one title with the important things only: the path ends there
function ttDrawDeep(){
  const D = $('ttD');
  [...D.children].forEach((el, n) => { if (n >= tt.deep.length && !el.classList.contains('out')) { el.classList.add('out'); el.style.transform = 'translateX(1920px)'; setTimeout(() => el.remove(), 650); } });
  tt.deep.forEach((x, n) => {
    let el = D.children[n];
    if (!el || el.classList.contains('out')) { el = document.createElement('div'); el.className = 'dp'; el.style.transform = 'translateX(1920px)'; D.insertBefore(el, D.children[n] || null); el.offsetWidth; }
    if (ty.on && ty.host && el.contains(ty.host)) return;
    const h = x.k === 'person' ? ttPersonH(x) : ttEndH(x);
    if (el.dataset.h !== h) {
      const had = new Set([...el.querySelectorAll('img.ld')].map(i => i.src));   // pictures on screen already: they stay, not faded in again
      el.dataset.h = h; el.innerHTML = h;
      el.querySelectorAll('img').forEach(i => { if (had.has(i.src)) { i.style.transition = 'none'; i.classList.add('ld'); } });
      ttImgs(el);
    }
    el.classList.toggle('on', n === tt.deep.length - 1); el.classList.toggle('bk', n < tt.deep.length - 1);
    el.style.transform = n < tt.deep.length - 1 ? 'translateX(-240px)' : 'none';
  });
}
function ttPersonH(x){
  const p = ttPerson(x.p), it = tt.it, from = x.p.crew ? 'Made by' : 'Cast', parts = x.p.n.split(' '), two = parts.length > 1 ? [parts[0], parts.slice(1).join(' ')] : [x.p.n];
  const f = Math.min(124, Math.floor(570 / Math.max(.5, ...two.map(s => bkW(s, 800)))));
  const W = p ? p.works : [], i = Math.min(x.i, Math.max(0, W.length - 1)), w = W[i];
  const top = `<div class="sm">${from} · ${ttE(it.name)}</div><div class="h1 rise" style="top:196px;font-size:${f}px;line-height:.9">${two.map(ttE).join('<br>')}</div>
    <div class="fc" style="top:${196 + two.length * f * .9 + 40}px">${ttE([p && p.dept || x.p.r, p && p.born && 'born ' + p.born, p && p.place].filter(Boolean).join(' · '))}</div>
    <div class="fc l" style="top:${196 + two.length * f * .9 + 82}px">${p ? W.length ? `${ttFS(p.all)}${p.all > 1 ? ' · best known first' : ''}` : 'Nothing else found' : 'One moment…'}</div>
    <div class="hn" style="top:${196 + two.length * f * .9 + 170}px">Left and right: their work<br>OK opens it · Back: ${from}</div>`;
  const foot = `<div class="crumb">${ttE(it.name)} › ${from} › <b>${ttE(x.p.n)}</b></div>`;
  if (!w) return ttGp(top, foot) + `<div class="tp k" style="left:660px;top:0;width:1260px;height:1080px"></div>`;
  return ttGp(top, foot)
    + `<div class="tp" style="left:660px;top:0;width:1260px;height:540px">${ttImg(w.img, 'f bw')}<i class="shd b"></i>${ttBig(w.n, 1160, 110).replace('class="ot"', 'class="ot bt"')}</div>
    <div class="tp r act" style="left:660px;top:540px;width:420px;height:240px"><b>Open</b><span>${w.r ? (x.p.crew ? ttE(w.r) : 'as ' + ttE(w.r)) : ''}</span></div>
    <div class="tp k" style="left:1080px;top:540px;width:840px;height:240px"><div class="lab w" style="top:38px">${ttE([w.kind === 'tv' ? 'Series' : 'Film', w.y, w.v && '★ ' + w.v].filter(Boolean).join(' · '))}</div><div class="tx w" style="top:84px;font-size:26px">${ttE(ttCut(w.s, 200))}</div></div>`
    + ttStrip(W, i, y => `<em>${y.r ? (x.p.crew ? ttE(y.r) : 'as ' + ttE(y.r)) : ttE(y.y)}</em><b>${ttE(y.n)}</b>`);
}
function ttEndH(x){
  const n = x.it, L = bkLines(n.name, 560), fs = Math.min(112, Math.floor(L.f)), ft = Math.round(150 + L.l.length * fs * .92 + 30), B = x.b || [];
  const l1 = [n.type === 'series' ? 'Series' : 'Film', String(n.releaseInfo || '').replace(/[–-]$/, ''), tnMin(n.runtime) ? tnLen(tnMin(n.runtime)) : ''].filter(Boolean).join(' · ');
  const l2 = [(n.genres || []).slice(0, 2).join(', '), n.imdbRating && '★ ' + n.imdbRating].filter(Boolean).join(' · ');
  const F = [l1, l2, x.role].filter(Boolean), lab = B[0] ? bkShort(bkBtn(B[0])) : 'Not on Nuvio', c = x.c || 0, tr = !!n.trailer;
  const af = Math.min(96, Math.floor(426 / Math.max(.5, bkW(lab, 800))));
  return ttGp(`<div class="tn rise" style="font-size:${fs}px">${L.l.map(s => `<bdi>${ttE(s)}</bdi>`).join('<br>')}</div>
    <div class="tf" style="top:${ft}px">${F.map((s, i) => `<p${i === 2 ? ' class="l"' : ''}>${ttE(s)}</p>`).join('')}</div>
    <div class="lab dk" style="top:${ft + F.length * 42 + 70}px">The path ends here</div><div class="hn" style="top:${ft + F.length * 42 + 112}px">Back: ${ttE(x.back)}</div>`,
    `<div class="crumb w">${x.path}</div>`)
    + `<div class="tp one end">${ttImg(n.background, 'f bw', 'object-position:50% 30%')}</div>
    <div class="tp r act${c === 0 ? '' : ' dim'}" style="left:660px;top:780px;width:${tr ? 510 : 840}px;height:300px"><b style="font-size:${af}px">${ttE(lab)}</b><span>${B[0] ? ttE(bkBtn(B[0]).replace(/^\S+\s*/, '')) : ''}</span></div>
    ${tr ? `<div class="tp k2 trb${c === 1 ? ' on' : ''}" style="left:1170px;top:780px;width:330px;height:300px"><i class="pl"></i><b>Trailer</b><span>OK to play</span></div>` : ''}
    <div class="tp k" style="left:${tr ? 1500 : 1500}px;top:780px;width:420px;height:300px"><div class="tx w" style="left:40px;right:36px;top:40px;font-size:24px">${ttE(ttCut(n.description, 190))}</div></div>`;
}
// a title from the person's work or More like this: looked up by its IMDb id, then shown; nothing deeper from there
function ttEnd(x, role, back, path){
  tmdbGet(`${x.kind}/${x.tm}/external_ids`).then(e => {
    if (!tt.open) return; if (!e.imdb_id) { toast('Not on Nuvio’s list'); return; }
    const n = { section:'more', imdb:e.imdb_id, type:x.kind === 'tv' ? 'series' : 'movie', name:x.n, background:x.img, releaseInfo:x.y, genres:[] };
    cinemeta(n.type, n.imdb).then(m => { if (m) { n.poster = m.poster; n.logo = m.logo; n.description = m.description; n.imdbRating = m.imdbRating; n.genres = m.genres || m.genre || []; n.runtime = m.runtime; n.trailer = trailerOf(m); n.releaseInfo = m.releaseInfo || n.releaseInfo; }
      if (!n.description) n.description = x.s || '';
      if (!tt.open) return; ttYtStop(); tt.deep.push({ k:'end', it:n, b:buttonsFor(n), role, back, path, c:0 }); twPlace(); ttDraw(); }).catch(() => toast('Couldn’t look it up'));
  }).catch(() => toast('Couldn’t look it up'));
}

// ---- the remote
function ttKey(k){
  if (ty.on) {
    if (k === 'back') { ttYtStop(); ttDraw(); return; }
    if (ty.full) { if (k === 'ok') { ty.full = false; ttYtDraw(); } return; }
    if (k === 'ok') { ty.full = true; ttYtDraw(); return; }
    ttYtStop();   // any other key: the video stops, the key does what it always does
  }
  const top = tt.deep[tt.deep.length - 1];
  if (top) return ttDeepKey(top, k);
  const F = tt.fl[tt.f], L = ttList(F) || [];
  if (k === 'back') { if (tt.rv) { tt.rv = false; ttDraw(); return; } if (tt.f > 0) ttGo(0); else ttClose(); return; }
  if (k === 'up' || k === 'down') {
    if (TT_ROWS[F]) {
      const n = F === 'lobby' ? ttLobbyRows().length : F === 'vid' ? (L.length > 1 ? 2 : 1) : 1, r = (tt.r[F] || 0) + (k === 'down' ? 1 : -1);
      if (r >= 0 && r < n) { tt.r[F] = r; ttDraw(); return; }
    }
    return ttGo(tt.f + (k === 'down' ? 1 : -1));
  }
  if (k === 'left' || k === 'right') {
    if (F === 'lobby' || L.length < 2) return;
    const i = (tt.i[F] || 0) + (k === 'right' ? 1 : -1); if (i < 0 || i >= L.length) return;
    tt.i[F] = i; tt.rv = false; ttDraw(); return;
  }
  if (k === 'play' && F === 'lobby') { ttDo(tt.b[0]); return; }
  if (k !== 'ok' && k !== 'play') return;
  const i = tt.i[F] || 0, x = L[i], it = tt.it;
  if (F === 'lobby') { const R = ttLobbyRows(), a = R[Math.min(tt.r.lobby || 0, R.length - 1)]; if (a && a[2]) a[2](); return; }
  if (F === 'eps') { if (!x || x.t > Date.now()) return; if (typeof A.openNuvioEp === 'function' && A.hasApp(NUVIO)) A.openNuvioEp(it.imdb, it.name, x.s, x.e, it.poster || '', it.background || '', it.logo || ''); else ttDo(tt.b[0]); return; }
  if (F === 'vid') { if (x) { ty.all = (tt.r.vid || 0) === 1; ttYt(x.k, x.n, $('bkT').querySelector('.fl.on .one')); } return; }
  if (F === 'rev') { tt.rv = !tt.rv; ttDraw(); return; }
  if ((F === 'cast' || F === 'crew') && x && x.id) { ttYtStop(); tt.deep.push({ k:'person', p:{ ...x, crew:F === 'crew' }, i:0 }); twPlace(); ttDraw(); return; }
  if (F === 'more' && x) ttEnd(x, '', 'More like this', `${ttE(it.name)} › More like this › <b>${ttE(x.n)}</b>`);
}
function ttDeepKey(x, k){
  if (k === 'back') { tt.deep.pop(); ttYtStop(); twPlace(); ttDraw(); return; }
  if (x.k === 'person') {
    const p = ttPerson(x.p), W = p ? p.works : [];
    if ((k === 'left' || k === 'right') && W.length > 1) { const i = x.i + (k === 'right' ? 1 : -1); if (i >= 0 && i < W.length) { x.i = i; ttDraw(); } return; }
    if ((k === 'ok' || k === 'play') && W[x.i]) { const w = W[x.i], it = tt.it, from = x.p.crew ? 'Made by' : 'Cast';
      ttEnd(w, w.r ? (x.p.crew ? `${x.p.n} · ${w.r}` : `${x.p.n} as ${w.r}`) : x.p.n, x.p.n, `${ttE(it.name)} › ${from} › ${ttE(x.p.n)} › <b>${ttE(w.n)}</b>`); }
    return;
  }
  // the end of the path: the red block (what OK does) and the trailer
  const tr = !!x.it.trailer;
  if (k === 'left' && x.c > 0) { x.c = 0; ttDraw(); return; }
  if (k === 'right' && tr && x.c < 1) { x.c = 1; ttDraw(); return; }
  if (k === 'play' || (k === 'ok' && x.c === 0)) { ttDo(x.b[0]); return; }
  if (k === 'ok' && x.c === 1) ttYt(x.it.trailer, 'Trailer', $('ttD').lastElementChild.querySelector('.one'));
}
function ttDo(b){ if (!b) return; const r = b[1](); if (r === false) toast(`Couldn't open it`); if (tt.open && r === true) ttDraw(); }

// ---- a video on the photo: only on OK, never by itself. OK again = full screen and back; Back = stop. If YouTube will not play it here, TizenTube does.
const ty = { on:false, full:false, ok:false, t:0, d:0, q:'', id:'', n:'', to:0, host:null, all:false };
function ttYt(id, name, host){
  if (!id || !host) return; ttYtStop();
  Object.assign(ty, { on:true, full:false, ok:false, t:0, d:0, q:'', id, n:name || 'Video', host });
  host.classList.add('yp');
  host.insertAdjacentHTML('beforeend', `<iframe id="ttYt" allow="autoplay; encrypted-media" src="https://lion.home/yt.html?v=${encodeURIComponent(id)}"></iframe><div class="yb"><i></i></div><div class="yl"></div>`);
  clearTimeout(ty.to); ty.to = setTimeout(() => { if (ty.on && !ty.ok) ttYtFail('nothing after 12 s'); }, 12000);
  A.log('video in the page: ' + id); ttYtFit(id, host); ttYtDraw();
}
// the trailer's own picture, without black bars, fills the photo: YouTube keeps three frames from inside each video (maxres1-3, 16:9, readable: CORS);
// the bars they show are measured (the thinnest seen, as a dark scene is not a bar), and the player is sized and placed so that picture covers the block,
// at its true shape. No frames (older videos): 1.25 times the block, which hides the bars of most films (blocks.css).
const ttBars = {};
function ttYtFit(id, host){
  const put = b => { if (!b || ty.id !== id || ty.host !== host) return;
    const fx = b[2] - b[0], fy = b[3] - b[1], a = fx * 16 / (fy * 9), f = host.querySelector('#ttYt'); if (!f) return;   // a: the picture's shape
    const fit = (W, H, x0, v) => { const cw = a > W / H ? H * a : W, ch = cw / a, Fw = cw / fx;   // the player's size and place for that picture to cover W x H
      f.style.setProperty(`--${v}w`, Math.round(Fw) + 'px'); f.style.setProperty(`--${v}h`, Math.round(Fw * 9 / 16) + 'px');
      f.style.setProperty(`--${v}l`, Math.round(x0 + (W - cw) / 2 - b[0] * Fw) + 'px'); f.style.setProperty(`--${v}t`, Math.round((H - ch) / 2 - b[1] * Fw * 9 / 16) + 'px'); };
    fit(host.clientWidth || 1260, host.clientHeight || 1080, 0, 'y'); fit(1920, 1080, -660, 'z');   // on the photo; full screen
    A.log('video picture ' + a.toFixed(2) + ':1, bars ' + b.map(x => x.toFixed(3)).join(' ')); };
  if (ttBars[id]) { put(ttBars[id]); return; }
  const one = n => new Promise(res => { const p = new Image(); p.crossOrigin = 'anonymous';
    p.onload = () => { try {
      if (p.naturalWidth < 400) return res(null);
      const w = 160, h = 90, c = document.createElement('canvas'); c.width = w; c.height = h; const x = c.getContext('2d'); x.drawImage(p, 0, 0, w, h);
      const d = x.getImageData(0, 0, w, h).data, L = (i) => .2126 * d[i] + .7152 * d[i + 1] + .0722 * d[i + 2];
      const row = y => { let m = 0; for (let i = 0; i < w; i++) m = Math.max(m, L((y * w + i) * 4)); return m; }, col = xx => { let m = 0; for (let j = 0; j < h; j++) m = Math.max(m, L((j * w + xx) * 4)); return m; };
      let t = 0, b = h, l = 0, r = w; while (t < h / 2 && row(t) < 30) t++; while (b > h / 2 && row(b - 1) < 30) b--; while (l < w / 2 && col(l) < 30) l++; while (r > w / 2 && col(r - 1) < 30) r--;
      res(t >= h / 2 - 1 || l >= w / 2 - 1 ? null : [l / w, t / h, r / w, b / h]);   // a frame dark all over tells nothing
    } catch(e) { res(null); } };
    p.onerror = () => res(null); p.src = `https://i.ytimg.com/vi/${id}/maxres${n}.jpg`; });
  Promise.all([1, 2, 3].map(one)).then(R => { R = R.filter(Boolean); if (!R.length) return;
    const b = [Math.min(...R.map(q => q[0])), Math.min(...R.map(q => q[1])), Math.max(...R.map(q => q[2])), Math.max(...R.map(q => q[3]))];
    const e = .012; b[0] = b[0] < e ? 0 : b[0] + .006; b[1] = b[1] < e ? 0 : b[1] + .006; b[2] = b[2] > 1 - e ? 1 : b[2] - .006; b[3] = b[3] > 1 - e ? 1 : b[3] - .006;   // a hair inside a bar's soft edge
    if (b[2] - b[0] < .5 || b[3] - b[1] < .4) return; ttBars[id] = b; put(b); });
}
function ttYtStop(){
  if (!ty.on) return; ty.on = false; ty.full = false; clearTimeout(ty.to);
  const h = ty.host; ty.host = null; if (h) { h.classList.remove('yp', 'yok', 'yfull'); h.querySelectorAll('#ttYt,.yb,.yl').forEach(x => x.remove()); }
  const T = $('bkT'); if (T) T.classList.remove('yfull');
}
function ttYtFail(why){ A.log('video in the page failed: ' + why); const id = ty.id; ttYtStop(); if (tt.open && typeof A.openTrailer === 'function') { toast('Opening it in TizenTube', 2500); A.openTrailer(id); ttDraw(); } }
addEventListener('message', e => {
  const d = e.data; if (!d || !d.lionYt || !ty.on || d.v !== ty.id) return;
  if (d.err != null) { ttYtFail('error ' + d.err); return; }
  if (d.s === 1 && !ty.ok) { ty.ok = true; clearTimeout(ty.to); A.log('video playing in the page'); }
  if (d.t != null) { ty.t = d.t; ty.d = d.d || 0; if (d.q && d.q !== ty.q) { ty.q = d.q; A.log('video quality ' + d.q); } }
  if (d.end) {
    const all = ty.all && tt.fl[tt.f] === 'vid' && !tt.deep.length, L = ttList('vid') || [], i = (tt.i.vid || 0) + 1;
    ttYtStop();
    if (all && i < L.length) { tt.i.vid = i; ttDraw(); ty.all = true; ttYt(L[i].k, L[i].n, $('bkT').querySelector('.fl.on .one')); return; }
    if (tt.open) ttDraw(); return;
  }
  ttYtDraw();
});
function ttYtDraw(){
  const T = $('bkT'), h = ty.host; if (!T || !h) return;
  h.classList.toggle('yok', ty.on && ty.ok); h.classList.toggle('yfull', ty.on && ty.full); T.classList.toggle('yfull', ty.on && ty.full); if (!ty.on) return;
  const b = h.querySelector('.yb i'), l = h.querySelector('.yl'), mm = s => Math.floor(s / 60) + ':' + pad(Math.floor(s % 60));
  if (b) b.style.width = (ty.d ? Math.min(100, ty.t / ty.d * 100) : 0) + '%';
  if (l) l.textContent = ty.ok ? `${ty.n} · ${mm(ty.t)}${ty.d ? ' of ' + mm(ty.d) : ''} · ${ty.full ? 'OK: back to the page' : 'OK: full screen'}` : `${ty.n} · starting…`;
}
{ const P = window.onPauseLauncher; window.onPauseLauncher = function(){ ttYtStop(); if (P) P(); }; }

// ---- into Blocks: Down on a film or series opens its page; the page takes the remote while it is open
{ const K = bkKey; bkKey = function(k){
    if (tt.open) { ttKey(k); return; }
    if (zone === 'hero' && k === 'down' && bk.b === 0 && bk.v && bk.v.it && !(md.panel && (MD || TD))) { ttOpen(bk.v.it, bk.v.btns, bk.v.ac2); return; }
    K(k);
  }; }
{ const S = bkShow; bkShow = function(j){ S(j); if (tt.open && (!BLK || EC || zone !== 'hero')) { ttYtStop(); tt.open = false; tt.seq++; const T = $('bkT'); if (T) T.classList.remove('on'); } }; }
setInterval(() => { if (tt.open && !ty.on) ttDraw(); }, 30000);
// Home on the remote while the page is open (Lion in front): back to the start, the video stopped
document.addEventListener('DOMContentLoaded', () => { const H = window.onHomePressed; window.onHomePressed = function(front, was){ if ((front || was) && tt.open) { tt.deep = []; ttClose(); } return H && H(front, was); }; });
