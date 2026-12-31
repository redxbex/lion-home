// Better pictures for every style (31 Dec): with a TMDB key (pref tmdbKey), each film or series is asked about once (kept 14 days in localStorage art1:<tt>):
// its poster becomes TMDB's (500 wide, in English, else without words) and its background TMDB's best one WITHOUT lettering, so no style's title fights
// a title printed in the picture. 4K backgrounds are skipped (too heavy for the page): those keep the usual 1920 one. Blocks also uses the list (blocks.js).
// The item itself is changed, so every page that draws it, and the home cache, get the better pictures. Without a key nothing changes.
const ART = { mem:{}, q:[], run:0, redraw:new Set(), t:0 };
const artTT = it => { const id = it && (it.imdb || it.id); return /^tt\d+$/.test(id || '') ? id : ''; };
const artUrl = (p, size) => 'https://image.tmdb.org/t/p/' + size + p;
function artKey(){ try { return tmdbKey(); } catch(e) { return null; } }   // null: the main script is not finished yet (the first drawing comes before it)
// what TMDB has for one title: {b:[[path, width, votes]...] without lettering, best first, p: poster path, pn: poster without words} or {none:1}
function artGet(it){
  const id = artTT(it); if (!id) return Promise.resolve(null);
  const k = artKey(); if (k === null) return new Promise(r => setTimeout(r, 0)).then(() => artGet(it)); if (!k) return Promise.resolve(null);
  if (ART.mem[id]) return ART.mem[id];
  try { const j = JSON.parse(localStorage.getItem('art1:' + id) || 'null'); if (j && Date.now() - j.at < 14 * 864e5) return ART.mem[id] = Promise.resolve(j); } catch(e) {}
  return ART.mem[id] = new Promise(res => { ART.q.push([it, id, res]); artPump(); });
}
function artPump(){
  while (ART.run < 3 && ART.q.length) {
    const [it, id, res] = ART.q.shift(); ART.run++;
    (async () => {
      const f = await tmdbGet('find/' + id, { external_source:'imdb_id' }), T = f.tv_results || [], M = f.movie_results || [];
      const [kind, r] = it.type === 'series' && T[0] ? ['tv', T[0]] : M[0] ? ['movie', M[0]] : T[0] ? ['tv', T[0]] : [];
      if (!r) return { none:1 };
      const im = await tmdbGet(`${kind}/${r.id}/images`, { include_image_language:'en,null' }), no = x => !x.iso_639_1 || x.iso_639_1 === 'xx', by = (a, b) => b.vote_average - a.vote_average || b.vote_count - a.vote_count;
      const P = (im.posters || []).sort(by), en = P.find(x => x.iso_639_1 === 'en'), pn = P.find(no);
      return { b:(im.backdrops || []).filter(no).sort(by).slice(0, 5).map(x => [x.file_path, x.width, x.vote_count]), p:(en || pn || {}).file_path || '', pn:(pn || {}).file_path || '' };
    })().then(j => { j.at = Date.now(); try { localStorage.setItem('art1:' + id, JSON.stringify(j)); } catch(e) {} res(j); },
              () => { setTimeout(() => delete ART.mem[id], 6e4); res(null); })   // TMDB not answering: try again in a minute
      .finally(() => { ART.run--; artPump(); });
  }
}
// the better pictures onto the item; true = something changed
function artPut(it, j){
  if (!j || j.none || it.art === j.at) return false; it.art = j.at; let ch = false;
  if (j.p) { if (it.po0 === undefined) it.po0 = it.poster || ''; const u = artUrl(j.p, 'w500'); if (it.poster !== u) { it.poster = u; ch = true; } }
  const b = (j.b || []).find(x => x[1] >= 1280 && x[1] <= 2560);
  if (b) { if (it.bg0 === undefined) it.bg0 = it.background || ''; const u = artUrl(b[0], 'original'); if (it.background !== u) { it.background = u; ch = true; } }
  return ch;
}
// a list about to be drawn: what is known goes on at once; the rest is asked for, then the page is drawn again once (draw), if it is still the same list
function artAll(list, draw){
  if (!list || !list.length) return; let wait = 0;
  for (const it of list.slice(0, 60)) {
    if (!artTT(it) || it.type === 'clip') continue;
    const id = artTT(it), p = ART.mem[id];
    if (p && p.done) { artPut(it, p.j); continue; }
    wait++; artGet(it).then(j => { const q = ART.mem[artTT(it)]; if (q) { q.done = true; q.j = j; } if (artPut(it, j) && draw) { ART.redraw.add(draw); clearTimeout(ART.t); ART.t = setTimeout(artDraw, 500); } });
  }
  return wait;
}
function artDraw(){ const l = [...ART.redraw]; ART.redraw.clear(); for (const f of l) try { f(); } catch(e) {} }
