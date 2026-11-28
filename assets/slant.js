// Slant style: one scene of leaning slabs, filled by Home, YouTube, My List, plain apps, Matchday (SportzX) and TOD.
// Loaded before the main script; everything here runs later, from its hooks (renderHero, flowKey, flowFocus, mdFeature, tdHeroNow...).
const SL = { key:'', low:false, li:0, ev:[], bl:[], n:0, cols:{}, rt:{}, els:[], lab:[], clip:false, shk:'' };
const SL_SK = 230, SL_OPEN = 1130, SL_SLV = 218, SL_SPAN = 4 * 36e5;
const SL_ACC = ['#8fc7ff', '#ffb35c', '#a8d86a', '#ff8f7a', '#9fe0c0', '#d4b4ff', '#ffd166', '#7fd6e8'];
const slHash = s => [...String(s)].reduce((a, c) => (a * 31 + c.charCodeAt(0)) >>> 0, 7);
const SL_LG = [[/bundesliga/i, '#b0121c'], [/premier league/i, '#4b1d78'], [/champions league/i, '#16307e'], [/europa/i, '#b5541a'], [/la ?liga|primera/i, '#cf4a2c'], [/serie a/i, '#155bb0'], [/ligue 1/i, '#1d4f78'], [/pro league|botola|caf|afri/i, '#13714a'], [/eredivisie/i, '#1c3f94']];
const slCol = n => (SL_LG.find(x => x[0].test(n)) || [0, `hsl(${slHash(n) % 360},52%,30%)`])[1];
// lay the slabs out: those before the open one wait underneath it, the rest lean to its right.
// Speed: each slab is only as wide as what shows of it, and the ones underneath are hidden once the move is over (see slant.css).
function slLay(els, h, labs, top){
  const n = els.length;
  els.forEach((el, i) => {
    const o = i - h, on = o === 0, vis = o >= -1 && o <= 4;
    if (!vis && el._v === false) { const s = o < 0; if (el._s === s) return; el._s = s; }
    el._v = vis; el._s = o < 0;
    const mt = el.dataset.k === 'mt', L = o <= 0 ? -300 : SL_OPEN + (o - 1) * SL_SLV;
    const tx = o <= 0 ? (mt ? 0 : n - 1 - h >= 2 ? -230 : 0) : L + SL_SLV / 2 + SL_SK / 2 + 20 - (mt ? 1030 : 960);
    if (vis && (!SL.hold || on)) slFill(el);
    el.style.transform = `translateX(${L}px) skewX(-12deg)`; el.firstElementChild.style.transform = `skewX(12deg) translateX(${tx - L}px)`;
    el.style.width = (i === n - 1 ? 2500 : o <= 0 ? 1450 : 240) + 'px';
    el.style.zIndex = i + 1; el.classList.toggle('on', on); el.classList.toggle('nr', o >= -1 && o <= 1); el.classList.toggle('un', o < 0 || !vis); el.classList.toggle('far', !vis && o > 0);
    const lb = labs[i]; if (lb) { lb.style.opacity = o > 0 && o < 4 ? 1 : 0; lb.style.transform = `translateX(${L + (1080 - top) * .2126 + 26}px)`; }
  });
}
// a slab's pictures are only made when it first comes near the screen
function slFill(el){
  const c = el.firstElementChild;
  if (el.dataset.bg) { c.style.backgroundImage = attrUrl(el.dataset.bg); el.removeAttribute('data-bg'); }
  if (el.dataset.x !== undefined) { const x = esc(el.dataset.x), y = esc(el.dataset.y); el.removeAttribute('data-x');
    c.innerHTML = `<div class="fu"><div class="sl-h"></div><img class="gh x" src="${x}" alt=""><img class="gh y" src="${y}" alt=""><img class="cr x" src="${x}" alt=""><img class="cr y" src="${y}" alt=""></div><div class="mi"><img class="mn x" src="${x}" alt=""><img class="mn y" src="${y}" alt=""><i class="ln"></i></div>`; }
}
const slImg = (u, a) => `<div class="sl-s" data-k="im" data-bg="${esc(u || '')}"><div class="c"${u ? '' : ` style="background:linear-gradient(120deg,${a || '#23303f'},#0a0c10)"`}></div><b></b></div>`;
const slMt = (l, x, y) => `<div class="sl-s mt" data-k="mt" data-x="${esc(x)}" data-y="${esc(y)}" style="--l:${l}"><div class="c"></div><b></b></div>`;
// (re)build only when the list itself changed; the new scene fades in over the old one once its first picture is ready
// the last screens left (home, SportzX, TOD...) stay built but hidden, so going back shows them at once with their pictures ready
SL.kept = new Map();
function slPark(k, el){
  if (!el || el === SL.sc) return;
  if (!k) { el.remove(); return; }
  const was = SL.kept.get(k); if (was && was !== el) was.remove();
  el.classList.add('kept'); el.classList.remove('init'); SL.kept.delete(k); SL.kept.set(k, el);
  while (SL.kept.size > 3) { const [k0, e0] = SL.kept.entries().next().value; SL.kept.delete(k0); if (e0 !== SL.sc) e0.remove(); }
}
function slLabs(){ $('slL').innerHTML = SL.els.map((_, i) => `<div class="sl-lab" data-i="${i}"></div>`).join(''); SL.lab = [...$('slL').children]; }
function slScene(key, slabs, h, labels, top){
  if (CAT) { if (SL.key !== key) { SL.key = key; SL.els = []; SL.lab = []; SL.kept.clear(); SL.sc = null; $('slS').innerHTML = $('slL').innerHTML = ''; } SL.lf = labels; SL.top = top; return; }   // Catalogue draws its own frame
  if (SL.key !== key) {
    const prevK = SL.key, prev = SL.sc, back = SL.kept.get(key);
    SL.key = key;
    const old = [...$('slS').children].filter(x => !x.classList.contains('kept'));
    if (back && back.isConnected) {   // a screen we just left: swap it straight back in
      SL.kept.delete(key); SL.sc = back; SL.hold = null;
      old.forEach(x => x === prev ? slPark(prevK, x) : x.remove());
      back.classList.remove('kept', 'init'); $('slS').appendChild(back); SL.els = [...back.children]; slLabs();
    } else {
    const sc = document.createElement('div'); sc.className = 'sl-sc init'; sc.innerHTML = slabs();
    $('slS').appendChild(sc); SL.sc = sc; SL.els = [...sc.children];
    slLabs();
    const a = SL.els[h], u = a && (a.dataset.bg || a.dataset.y); let shown = false;
    // the first picture, then one more slab per frame while the scene is still hidden (one long stall becomes several short ones), then the reveal
    SL.hold = old.length ? sc : null;
    const reveal = () => { if (shown) return; shown = true; if (SL.hold === sc) SL.hold = null; if (!sc.isConnected || sc !== SL.sc) return; sc.classList.remove('init');
      setTimeout(() => old.forEach(x => { if (x === SL.sc || x.classList.contains('kept')) return; if (x === prev) slPark(prevK, x); else x.remove(); }), isLite() ? 0 : 420); };
    const show = () => { if (shown) return; if (SL.hold !== sc) { reveal(); return; } const el = [...sc.children].slice(h + 1, h + 5).find(x => x.dataset.bg || x.dataset.x !== undefined);
      if (el) { slFill(el); requestAnimationFrame(show); return; } requestAnimationFrame(reveal); };
    if (u && old.length) { let go = false; const start = () => { if (!go) { go = true; show(); } }; const im = new Image(); im.src = u; (im.decode ? im.decode() : Promise.reject()).catch(() => {}).then(() => requestAnimationFrame(start)); setTimeout(start, 350); }
    else requestAnimationFrame(() => requestAnimationFrame(show));
    }
  }
  SL.lf = labels; SL.top = top; slLabels(h);
  slLay(SL.els, h, SL.lab, top);
}
function slLabels(h){ SL.lab.forEach((lb, i) => { if (i > h && i < h + 4) { const t = SL.lf(i); if (lb._t !== t) { lb._t = t; lb.innerHTML = t; } } }); }
// left/right: the slabs move at once, the words follow when the remote rests
function slMove(i, then){
  SL.hold = null; clearTimeout(SL.mvT); if (CAT) ctPeek(i); slLabels(i); slLay(SL.els, i, SL.lab, SL.top); $('slv').classList.add('mv');
  SL.mvF = then; SL.mvT = setTimeout(slFlush, 340);
}
function slFlush(){ clearTimeout(SL.mvT); const f = SL.mvF; SL.mvF = null; if (f) { f(); $('slv').classList.remove('mv'); } }
function slBtns(list, tail){ $('slGo').innerHTML = list.map(x => `<span>${esc(x[0])}</span>`).join('') + (tail ? `<p>${tail}</p>` : ''); SL.n = list.length; }
// ---------- what's on this evening: matches to come or live, and prayer times
function slEvents(){
  const now = Date.now(), out = [];
  try { for (const x of tickerItems()) if (x.kind !== 'ft' && x.t < now + SL_SPAN) out.push({ k:'match', t:x.t, end:x.t + 112 * 6e4, live:x.kind === 'live', m:x.m, sc:x.sc }); } catch(e) {}
  const p = lsPray(); if (p && p.on) {
    const d = new Date(); d.setHours(0, 0, 0, 0);
    [p.today, p.tomorrow].forEach((l, off) => (l || []).forEach((v, i) => { const t = d.getTime() + off * 864e5 + v * 6e4; if (i !== 1 && t > now && t < now + SL_SPAN) out.push({ k:'pray', t, name:p.names[i] }); }));
  }
  return out.sort((a, b) => a.t - b.t);
}
// minutes left of a title; unknown running times are looked up once
function slMins(it){
  const b = it.cont && /^(\d+)m left/.exec(it.cont.badge || ''); if (b) return +b[1];
  if (!it.runtime && it.imdb && SL.rt[it.imdb] === undefined && (it.type === 'movie' || it.type === 'series')) {
    SL.rt[it.imdb] = '';
    cinemeta(it.type, it.imdb, it.name).then(m => { SL.rt[it.imdb] = (m && m.runtime) || ''; if (SL.rt[it.imdb] && SLANT && !MD && !TD && items[h] && items.includes(it)) { slHome(items[h]); slFocus(); } }).catch(() => {});
  }
  const full = String(it.runtime || SL.rt[it.imdb] || ''), x = /(\d+)\s*h(?:[a-z]*\s*(\d+))?/i.exec(full);
  return x ? +x[1] * 60 + (+x[2] || 0) : parseInt(full, 10) || 0;
}
function slVerdict(it){
  const m = slMins(it); if (!m) return null;
  const now = Date.now(), end = now + m * 6e4, ev = SL.ev.find(e => e.k === 'match' && e.t > now) || SL.ev.find(e => e.t > now);
  let v = '', s = '', ok = true;
  if (ev && ev.t - end < 2 * 36e5) {
    const gap = Math.round((ev.t - end) / 6e4), what = ev.k === 'match' ? 'kick-off' : ev.name; ok = gap >= 0;
    v = ok ? `${gap < 60 ? gap + ' min' : Math.floor(gap / 60) + ' h' + (gap % 60 ? ' ' + gap % 60 + ' min' : '')} before ${what}` : ev.k === 'match' ? 'Into the match' : `Past ${ev.name}`;
    s = ok ? `Before ${what}` : v;
  }
  return { m, end, v, s, ok };
}
const slTone = (v, t) => `<span class="${v.ok ? 'sl-ok' : 'sl-no'}">${esc(t)}</span>`;
// the ruler: blocks { t, end, row, html, cls, style, pic }, marks { t, name }
function slRuler(t0, span, blocks, marks, sel){
  const W = 1728, at = t => (t - t0) / span * W, now = Date.now(), step = span > 5 * 36e5 ? 36e5 : 18e5, inNow = now >= t0 && now <= t0 + span; let r = '';
  const busy = [...marks.map(m => at(m.t)), ...(inNow ? [at(now)] : [])];
  for (let t = Math.ceil(t0 / step) * step; t < t0 + span - 2e5; t += step) { const x = at(t); r += `<em style="left:${x}px"></em>`; if (x > 30 && !busy.some(b => Math.abs(b - x) < 105)) r += `<span style="left:${x}px">${mdHm(t)}</span>`; }
  for (const m of marks) r += `<em class="pr" style="left:${at(m.t)}px"></em><span class="pr" style="left:${at(m.t)}px">${esc(m.name)} ${mdHm(m.t)}</span>`;
  if (inNow) r += `<em class="now" style="left:${at(now)}px"></em><span class="nt" style="left:${at(now)}px">${mdHm(now)}</span>`;
  blocks.forEach((b, i) => { const x = Math.max(0, at(b.t)), w = Math.min(W, at(b.end)) - x; if (w < 40) return;
    r += `<div class="sl-bk r${b.row} ${b.cls || ''}${i === sel ? ' on' : ''}" data-i="${i}" style="left:${x + 2}px;width:${w - 4}px;top:${40 + b.row * 58}px;${b.style || ''}">${b.pic ? `<div class="p" style="background-image:${attrUrl(b.pic)}"></div>` : ''}${w < 150 ? '' : `<p>${b.html}</p>`}</div>`; });
  if (SL.rul !== r) { SL.rul = r; $('slT').innerHTML = r; }
}
// a title logo without its transparent margins, so it starts exactly on the text's left edge
const slLgs = new Map();   // logos already made white, newest last
function slLogo(u, alt, done){
  const got = slLgs.get(u); if (got && !got.isConnected) { slLgs.delete(u); slLgs.set(u, got); done(got); return; }
  const plain = () => { const im = new Image(); im.className = 'sl-lg'; im.alt = alt; im.onload = () => done(im); im.src = u; };
  const i = new Image(); i.crossOrigin = 'anonymous'; i.onerror = plain;
  i.onload = () => { try {
    const k = Math.min(1, 700 / i.naturalWidth), w = Math.round(i.naturalWidth * k), hh = Math.round(i.naturalHeight * k), c = document.createElement('canvas'); c.width = w; c.height = hh;
    const cpu = { willReadFrequently:true }, g = c.getContext('2d', cpu);   // read back from memory: from the GPU it took 110 ms on the TCL
    g.drawImage(i, 0, 0, w, hh); const d = g.getImageData(0, 0, w, hh).data; let x0 = w, x1 = 0, y0 = hh, y1 = 0;
    for (let y = 0; y < hh; y += 2) for (let x = 0; x < w; x += 2) if (d[(y * w + x) * 4 + 3] > 24) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; }
    if (x1 <= x0 || y1 <= y0) { plain(); return; }
    const o = document.createElement('canvas'); o.width = x1 - x0 + 2; o.height = y1 - y0 + 2; const q = o.getContext('2d', cpu); q.drawImage(c, -x0, -y0); q.globalCompositeOperation = 'source-in'; q.fillStyle = '#fff'; q.fillRect(0, 0, o.width, o.height);   // white once, instead of a GPU filter on every frame
   
    const z = Math.min(540 / o.width, 165 / o.height, 1.6); o.style.width = Math.round(o.width * z) + 'px'; o.style.height = Math.round(o.height * z) + 'px'; o.className = 'sl-lg'; slLgs.delete(u); slLgs.set(u, o); if (slLgs.size > 14) slLgs.delete(slLgs.keys().next().value); done(o);
  } catch(e) { plain(); } };
  i.src = u;
}
// ---------- Home, YouTube, My List, plain apps
function renderSlant(it){ if (MD || TD) return; slHome(it); slFocus(); }
function slHome(it){
  const app = it.type === 'appscreen', clip = it.type === 'clip', v = $('slv');
  SL.ev = app || clip ? [] : slEvents(); SL.clip = clip; SL.bl = [];
  const sched = !app && !clip && !it.note && SL.ev.length > 0, sh = clip && items.length > 1;
  if (!sched && !sh) SL.low = false;
  v.className = [app ? 'ap' : '', sh ? 'sh yt' + (slYtLook() === 'index' ? '4' : '1') : '', !sched && !sh ? 'nl' : ''].join(' ');
  v.style.setProperty('--a', SL_ACC[slHash(it.name) % SL_ACC.length]);
  $('slBig').textContent = ''; $('slXh').textContent = sh ? 'All videos' : '';
  if (app) {
    slScene('app|' + it.name, () => [0, 1, 2, 3, 4].map(i => `<div class="sl-s" data-k="mt"><div class="c" style="background:linear-gradient(115deg,rgba(6,7,9,${(.3 + i * .12).toFixed(2)}),rgba(6,7,9,${(.6 + i * .08).toFixed(2)})),var(--ac,#2b3340)"></div><b></b></div>`).join(''), 0, () => '', 964);
    const paint = c => { if (SL.key === 'app|' + it.name) $('slS').style.setProperty('--ac', c); };
    paint(SL.cols[it.src] || '#2b3340');
    if (it.srcIcon && !SL.cols[it.src]) crestColour(it.srcIcon).then(c => { SL.cols[it.src] = c; paint(c); });
    $('slH').dataset.u = ''; $('slH').innerHTML = `<h1>${esc(it.name)}</h1>`; $('slM').innerHTML = $('slT').innerHTML = $('slBh').innerHTML = SL.rul = '';
    $('slD').style.display = $('slP').style.display = 'none'; $('slGo').innerHTML = `<span class="on">Open ${esc(it.name)}</span>`; SL.n = 0;
    return;
  }
  const verd = sched ? slVerdict(it) : null;
  slScene('h|' + heroPkg + '|' + items.map(x => x.name).join('|'), () => items.map(x => slImg(x.note ? '' : x.type === 'clip' ? slFrame(x) : x.background || x.poster, SL_ACC[slHash(x.name) % 8])).join(''), h, i => {
    const x = items[i];
    if (x.type === 'clip') { const p = String(x.description || '').split(' • '); return `<span>${esc((p.length > 1 ? p[0].split(' | ')[0] : '') || cleanTitle(x.name))}</span><small>${esc(p.length > 1 ? p.slice(1).join(' · ') : p[0])}</small>`; }
    const w = sched ? slVerdict(x) : null;
    return `<span>${esc(x.name)}</span><small>${x.ne ? esc(neBadge(x)) : w ? `Ends ${mdHm(w.end)}${w.s ? '<br>' + slTone(w, w.s) : ''}` : esc([kindOf(x), x.releaseInfo].filter(Boolean).join(' · '))}</small>`;
  }, sched || sh ? 856 : 964);
  const name = clip ? cleanTitle(it.name) : it.name, H = $('slH');
  if (it.logo && !clip && !CAT) {
    if (H.dataset.u !== it.logo) { H.dataset.u = it.logo; H.innerHTML = `<h1>${esc(name)}</h1>`; slLogo(it.logo, name, im => { if (H.dataset.u === it.logo) { H.innerHTML = ''; H.appendChild(im); } }); }
  } else { H.dataset.u = ''; H.innerHTML = `<h1${clip && name.length > 34 ? ' style="font-size:46px"' : ''}>${esc(name)}</h1>`; }
  if (clip) {
    const p = String(it.description || '').split(' • '), ch = p.length > 1 ? p[0].split(' | ')[0] : '';
    $('slM').innerHTML = ch ? `<span class="sl-av">${esc([...ch][0])}</span><b><bdi>${esc(ch)}</bdi></b> &nbsp; <bdi>${esc(p.slice(1).join(' · '))}</bdi>` : `<bdi>${esc(p[0])}</bdi>`;
  } else if (it.note) $('slM').textContent = 'Hold OK on a film or series in search, or choose “+ My List” on any film.';
  else $('slM').innerHTML = [it.imdbRating && '★ ' + esc(it.imdbRating), esc(it.releaseInfo || ''), kindOf(it), esc((it.genres || []).slice(0, 2).join(' / ')),
    it.ne ? `<i>${esc(neShort(it))}</i>` : it.cont && it.cont.p ? '' : `<i>${esc(it.cont ? [it.cont.badge || 'Continue watching', it.cont.ep].filter(Boolean).join(' · ') : headOf(it))}</i>`].filter(Boolean).join('&nbsp;&nbsp; · &nbsp;&nbsp;');
  const desc = clip || it.note ? '' : it.description || '', pg = it.cont && it.cont.p;
  $('slD').textContent = desc; $('slD').style.display = desc ? '' : 'none'; $('slP').style.display = pg ? '' : 'none';
  $('slP').innerHTML = pg ? `<u><i style="width:${it.cont.p}%"></i></u><bdi>${esc([it.cont.ep, (it.cont.badge || '').replace(/^(\d+)m left/, '$1 min left')].filter(Boolean).join(' · '))}</bdi>` : '';
  const ends = verd ? `Ends ${mdHm(verd.end)}${verd.v ? ' · ' + slTone(verd, verd.v) : ''}` : '';
  slBtns(heroBtns, ends);
  if (sched) {
    const now = Date.now(), B = [];
    if (verd) {
      B.push({ t:now, end:verd.end, row:0, pic:it.background, cls:'im', html:`${esc(it.name)}<small>${verd.m} min</small>`, name:it.name, sub:ends, act:() => openHero(0) });
      const nx = items[h + 1], nm = nx ? slMins(nx) : 0, e2 = verd.end + nm * 6e4;
      if (nm && verd.end < now + SL_SPAN - 18e5) B.push({ t:verd.end, end:e2, row:0, pic:nx.background, cls:'im', html:`${esc(nx.name)}<small>then, ${nm} min</small>`, name:nx.name, sub:`After that · ends ${mdHm(e2)}`, act:() => { SL.low = false; h++; bi = 0; renderHero(); } });
    }
    let last = 0;
    for (const e of SL.ev) if (e.k === 'match' && e.t >= last) {
      last = e.end; const s = String(e.sc || '').replace(/\s*-\s*/, ' – ');
      B.push({ t:e.t, end:e.end, row:1, style:`background:${slCol(e.m.league.name)}`, html:`<img src="${esc(e.m.homeTeam.logo)}" alt="">${esc(e.m.homeTeam.name)} – ${esc(e.m.awayTeam.name)}<img src="${esc(e.m.awayTeam.logo)}" alt=""><small>${e.live ? 'Live ' + esc(s) : mdHm(e.t)}</small>`,
        name:`${e.m.homeTeam.name} v ${e.m.awayTeam.name}`, sub:`${esc(e.m.league.name)} · ${e.live ? '<span class="sl-lv">Live ' + esc(s) + '</span>' : 'Kick-off ' + mdHm(e.t)}`,
        act:() => { const i = apps.findIndex(a => isMdApp(a.pkg)); if (i < 0) return; SL.low = false; md.focusId = e.m.id; zone = 'apps'; ai = i; dockFocus(); } });
    }
    SL.bl = B; SL.li = Math.min(SL.li, Math.max(0, B.length - 1));
    slRuler(now - 8 * 6e4, SL_SPAN, B, SL.ev.filter(e => e.k === 'pray'), -1);
  } else $('slT').innerHTML = SL.rul = '';
  if (sh) { const key = items.map(x => x.name).join('|'); if (SL.shk !== key) { SL.shk = key; $('slX').innerHTML = items.map((x, i) => { const sm = slFrame(x, 'mq'), bg = slFrame(x); return `<div class="sl-th"><div class="p" ${i < 8 ? 'style' : 'data-st'}="background-image:${sm ? attrUrl(sm) : 'none'}" data-big="${esc(bg || '')}"></div><b>${esc(cleanTitle(x.name))}</b></div>`; }).join(''); } }
  slYt(it, sh);
}
// once a minute: redraw the open screen so the timeline's "now" keeps up (never while the remote is in use or something sits on top)
function slMinute(){
  if (!isFront() || jk.on || SL.mvF || SL.low || zone !== 'hero' && zone !== 'apps' || sr.open || cg.open || ls.open || mn.open || nw.open || (md.panel && (MD || TD))) return;
  if (MD) slMd(); else if (TD) slTd(); else if (items[h]) renderSlant(items[h]);
}
const slSmall = u => String(u).replace(/^(https:\/\/i\.ytimg\.com\/vi\/[\w-]+\/)(maxres|sd|hq)default\.jpg$/, '$1mqdefault.jpg');
// ---------- a match screen (SportzX, TOD); d reads one match
// ---------- the YouTube screen (TizenTube): frames from inside each video instead of its thumbnail.
// Thumbnails are each creator's own poster (big words, arrows, faces), so a row of them never looks calm. YouTube keeps three
// frames from inside every video (maxres1-3, 1280x720); the most photo-like one is picked from the tiny 120x90 copies (1-3.jpg) and remembered.
// Two looks (Settings › Look): 'still' = one frame fills the screen like a film still; 'index' = big title, one slab, the next videos as a list.
const slYtLook = () => { try { return A.getPref('ytLook') === 'index' ? 'index' : 'still'; } catch(e) { return 'still'; } };
let slFr = {}; try { slFr = JSON.parse(localStorage.getItem('slFr3') || '{}') || {}; } catch(e) {}
const slVid = x => { const m = /\/vi\/([\w-]{11})\//.exec(x && x.background || ''); return m ? m[1] : ''; };
// sz '' = the 1280 frame, 'mq' = the 320 one; a video without frames (k 0) keeps its thumbnail, small, so it reads soft
function slFrame(x, sz){ const id = slVid(x); if (!id) return x.background || ''; const k = slFr[id];
  return k === 0 ? slSmall(x.background) : `https://i.ytimg.com/vi/${id}/${sz || 'maxres'}${k || 2}.jpg`; }
const slFrQ = new Set();
function slFrPick(x){
  const id = slVid(x); if (!id || slFr[id] !== undefined || slFrQ.has(id)) return; slFrQ.add(id);
  const ld = (u, co) => new Promise(r => { const im = new Image(); if (co) im.crossOrigin = 'anonymous'; im.onload = () => r(im); im.onerror = () => r(null); im.src = u; });
  Promise.all([1, 2, 3].map(k => ld(`https://i.ytimg.com/vi/${id}/${k}.jpg`, true))).then(async ims => {
    const c = document.createElement('canvas'); c.width = 32; c.height = 18; const g = c.getContext('2d', { willReadFrequently:true });
    let best = 0, bs = -1e9;
    ims.forEach((im, j) => { if (!im || im.naturalWidth < 60) return; try {
      const W = im.naturalWidth, H = im.naturalHeight, ch = Math.min(H, W * 9 / 16); g.drawImage(im, 0, (H - ch) / 2, W, ch, 0, 0, 32, 18);   // the 4:3 copy has black bands: keep the 16:9 middle
      const p = g.getImageData(0, 0, 32, 18).data, n = p.length / 4, hi = new Array(16).fill(0); let s1 = 0, s2 = 0, sat = 0;
      for (let i = 0; i < p.length; i += 4) { const L = p[i] * .3 + p[i + 1] * .59 + p[i + 2] * .11; s1 += L; s2 += L * L; sat += Math.max(p[i], p[i + 1], p[i + 2]) - Math.min(p[i], p[i + 1], p[i + 2]); hi[L >> 4]++; }
      const m = s1 / n, sd = Math.sqrt(Math.max(0, s2 / n - m * m)), flat = Math.max(...hi) / n;
      // detail and colour count for it; one flat colour (a blank board, a screen) and near-black count against; the middle frame wins ties
      const sc = sd + sat / n * .5 - flat * 60 - (m < 35 ? 40 : 0) + (j === 1 ? 14 : 0);
      if (sc > bs) { bs = sc; best = j + 1; } } catch(e) {} });
    if (best) { const ok = await ld(`https://i.ytimg.com/vi/${id}/maxres${best}.jpg`); if (!ok || ok.naturalWidth <= 120) best = 0; }
    slFr[id] = best; slFrQ.delete(id);
    const ks = Object.keys(slFr); if (ks.length > 400) ks.slice(0, ks.length - 300).forEach(k => delete slFr[k]);
    try { localStorage.setItem('slFr3', JSON.stringify(slFr)); } catch(e) {}
    if (best !== 2) slFrSet(id);
  });
}
// a better frame came in: change it where it shows
function slFrSet(id){
  if (!SL.clip) return;
  items.forEach((x, i) => { if (slVid(x) !== id) return; const el = SL.els[i], u = slFrame(x);
    if (el) { if (el.dataset.bg !== undefined) el.dataset.bg = u; else el.firstElementChild.style.backgroundImage = attrUrl(u); }
    if (i === h) { const p = document.querySelector('#slQ .q4p i'); if (p) p.style.backgroundImage = attrUrl(u); } });
}
function slYt(it, sh){
  const v = $('slv'); let Q = $('slQ'); if (!Q) { v.insertAdjacentHTML('beforeend', '<div id="slQ"></div>'); Q = $('slQ'); }
  if (!sh) { Q.innerHTML = ''; Q._k = ''; return; }
  for (let i = Math.max(0, h - 1); i < Math.min(items.length, h + 5); i++) slFrPick(items[i]);
  const two = n => (n < 9 ? '0' : '') + (n + 1), sub = x => { const p = String(x.description || '').split(' • '); return p.length > 1 ? [p[0].split(' | ')[0], ...p.slice(1)].filter(Boolean).join(' · ') : p[0] || ''; };
  if (slYtLook() === 'index') {
    const nx = items.slice(h + 1, h + 4).map((x, k) => `<div><i>${two(h + 1 + k)}</i><span><bdi>${esc(cleanTitle(x.name))}</bdi></span><small><bdi>${esc(sub(x))}</bdi></small></div>`).join('');
    const pic = slFrame(it), k = 'i|' + h + '|' + pic + '|' + items.length;
    if (Q._k !== k) { Q._k = k; Q.innerHTML = `<div class="q4p"><i style="background-image:${attrUrl(pic)}"></i></div><div class="q4i">${nx}</div>`; }
    const n = items[h + 1]; if (n) { const im = new Image(); im.src = slFrame(n); }
  } else {
    const n = items[h + 1], k = 's|' + h + '|' + items.length;
    if (Q._k !== k) { Q._k = k; Q.innerHTML = `<div class="q1">${items.slice(0, 20).map((_, i) => `<i${i === h ? ' class="on"' : ''}></i>`).join('')}</div>` + (n ? `<div class="q1n">Next<b><bdi>${esc(cleanTitle(n.name))}</bdi></b></div>` : ''); }
  }
}
function slMatch(kind, list, i, d){
  const x = list[i], day = t => new Date(t).toDateString();
  SL.ev = []; SL.bl = []; SL.clip = false;
  $('slv').className = 'mt' + (kind === 'td' ? ' tod' : '') + (kind === 'md' && mdCardCount() ? ' sh' : '') + (md.panel ? ' pan' : '') + (SL.low ? ' sl-low' : '') + (SL.sm ? ' seam' : '') + (SL.lu ? ' lun' : '') + (SL.mvF ? ' mv' : '');
  $('slv').style.setProperty('--a', '#fff'); $('slH').dataset.u = ''; $('slD').style.display = $('slP').style.display = 'none'; $('slBh').innerHTML = '';
  if (!x) {
    slScene(kind + '|none', () => slImg('', '#13714a'), 0, () => '', 856);
    $('slH').innerHTML = `<h1>${esc(d.none)}</h1>`; $('slM').textContent = $('slBig').textContent = ''; $('slT').innerHTML = SL.rul = ''; slBtns(d.btns, ''); return;
  }
  slScene(kind + '|' + list.map(g => d.id(g) + (d.pic(g) ? 'p' : '')).join('|'), () => list.map(g => d.pic(g) ? slImg(d.pic(g)) : slMt(d.col(g), d.hl(g), d.al(g))).join(''), i,
    k => { const g = list[k]; return `<span>${esc(d.h(g))}<br>${esc(d.a(g))}</span><small>${d.live(g) ? '<span class="sl-lv">Live</span>' : mdDay(d.t(g)) + ' ' + mdHm(d.t(g))}</small>`; }, 856);
  $('slH').innerHTML = slChip(d, x) + `<h1>${esc(d.h(x))}<em>v</em>${esc(d.a(x))}</h1>`;
  $('slM').innerHTML = `<b>${esc(d.lg(x))}</b> &nbsp; ${esc(d.rd(x) || '')}`;
  $('slBig').textContent = '';
  slBtns(d.btns, d.tail(x));
  // the same day on the ruler; the open match is placed first so it is never left out
  const near = list.filter(g => day(d.t(g)) === day(d.t(x)) && Math.abs(d.t(g) - d.t(x)) < 5 * 36e5), span = 6 * 36e5;
  const t0 = Math.floor((Math.min(d.t(x), ...near.map(d.t).filter(t => d.t(x) - t < 2.2 * 36e5)) - 18e5) / 18e5) * 18e5, lanes = [[], []], B = [];
  for (const g of [x, ...near.filter(g => g !== x)]) {
    const t = d.t(g), e = t + 112 * 6e4; if (t < t0 || t > t0 + span - 36e5) continue;
    const r = lanes.findIndex(l => l.every(([a, b]) => e <= a || t >= b)); if (r < 0) continue; lanes[r].push([t, e]);
    B.push({ t, end:e, row:r, style:`background:${d.col(g)}`, html:`<img src="${esc(d.hl(g))}" alt="">${esc(d.h(g))} – ${esc(d.a(g))}<img src="${esc(d.al(g))}" alt="">` });
  }
  slRuler(t0, span, B, [], 0);
}
// the score chip (M2): a small broadcast bar above the title. Live: crest, code, score, code, crest, minute. Before: kick-off time and day.
function slChip(d, x){
  const t = d.t(x), [a, b] = d.sc(x);
  if (d.live(x)) return `<div class="sl-chip lv" style="--l:${d.col(x)}">` + (a !== '' && a != null
    ? `<img src="${esc(d.hl(x))}" alt=""><b>${esc(tkCode(d.h(x)))}</b><s>${esc(a)} – ${esc(b)}</s><b>${esc(tkCode(d.a(x)))}</b><img src="${esc(d.al(x))}" alt="">`
    : `<b>Live</b>`) + `<i>● ${esc(d.clk(x))}</i></div>`;
  return `<div class="sl-chip" style="--l:${d.col(x)}"><em>${mdHm(t)}</em><u>${esc(mdDay(t))}</u></div>`;
}
// beside the buttons: only what the chip doesn't say (no second minute, no second day)
const slSoon = t => t - Date.now() < 864e5 ? mdUntil(t) : '';
const slRound = r => String(r || '').replace('Regular Season - ', 'Matchday ').replace(/^(\d+)$/, 'Matchday $1');
function slMd(){
  if (!SLANT || !MD) return;
  slMatch('md', md.fx, md.li, { none:'No big matches in the next days', btns:md.btns, id:m => m.id, pic:() => '', col:m => slCol(m.league.name), hl:m => m.homeTeam.logo, al:m => m.awayTeam.logo, h:m => m.homeTeam.name, a:m => m.awayTeam.name,
    t:m => Date.parse(m.date), live:isLive, lg:m => m.league.name, rd:m => slRound(m.round), sc:m => hlScore(m), clk:m => m.state.description === 'Half time' ? 'HT' : liveClock(m),
    tail:m => isLive(m) ? '' : slSoon(Date.parse(m.date)) });
  $('slXh').textContent = md.hls.length ? 'Highlights and results' : 'Results'; const xh = md.hls.map(x => { const [a, b] = hlScore(x.match); return `<div class="sl-th"><div class="p" style="background-image:${attrUrl(x.imgUrl)}"></div><b>${esc(x.match.homeTeam.name)} ${a ? esc(a + '–' + b) : 'v'} ${esc(x.match.awayTeam.name)}</b></div>`; }).join('')
    + md.res.map(m => { const [a, b] = hlScore(m); return `<div class="sl-th"><div class="p" style="background:${slCol(m.league.name)}"></div><div class="x2"><img src="${esc(m.homeTeam.logo)}" alt="">${esc(a)}–${esc(b)}<img src="${esc(m.awayTeam.logo)}" alt=""></div><b>${esc(m.homeTeam.name)} – ${esc(m.awayTeam.name)}</b></div>`; }).join('');
  if (SL.shk !== xh) { SL.shk = xh; $('slX').innerHTML = xh; }
  slFocus();
}
// some TOD pictures are only the competition's logo on a flat colour (tiny files, ~10 KB against ~30 KB for players): those games get crests
let slPl = {}; try { slPl = JSON.parse(localStorage.getItem('slPlain') || '{}') || {}; } catch(e) {}
const slFile = g => String(g.w || '').split('/').pop();
function slPlain(){
  for (const g of td.list) { const f = slFile(g); if (!f || f in slPl) continue; slPl[f] = 2;   // 2 = being checked, shown as crests meanwhile
    fetch(tdPic(g, '640*360')).then(r => r.ok ? r.blob() : null).then(b => { if (!b) { delete slPl[f]; return; } slPl[f] = b.size < 18000 ? 1 : 0;
      const keep = Object.fromEntries(Object.entries(slPl).filter(x => x[1] !== 2).slice(-80)); try { localStorage.setItem('slPlain', JSON.stringify(keep)); } catch(e) {}
      slTd(); }).catch(() => { delete slPl[f]; }); }
}
const slPic = g => g.w && slPl[slFile(g)] === 0;
function slTd(){
  if (!SLANT || !TD) return;
  slPlain();
  slMatch('td', td.list, td.i, { none:todS.list ? 'No games on TOD in the next days' : 'Loading TOD’s football…', btns:td.btns, id:g => g.id, pic:g => slPic(g) ? tdPic(g, '1280*720') : '', col:g => slCol(g.comp), hl:g => g.hl, al:g => g.al, h:g => g.h, a:g => g.a,
    t:g => Date.parse(g.t), live:tdLive, lg:g => tdComp(g.comp), rd:g => [g.m && slRound(g.m.round), g.stad].filter(Boolean).join(' · '), sc:g => g.m ? hlScore(g.m) : ['', ''], clk:g => tdClock(g) || 'Live',
    tail:g => tdLive(g) ? '' : slSoon(Date.parse(g.t)) });
  slFocus();
}
// ---------- Standings, "the seam": the match splits along its slant, the away half slides off and the table runs down between the clubs
const SL_TAN = .2126, SL_RH = 52;
function slZones(st){   // [first place, name, class] of each stretch of the table
  const n = st.g.rows.length;
  if (n === 36 && /champions|europa|conference/i.test(st.m.league.name)) return [[1, 'Last 16', 'u'], [9, 'Play-offs', 'w'], [25, 'Out', 'x']];
  const out = []; let last = null;
  for (let p = 1; p <= n; p++) { const z = stZone(st, p); if (z !== last) out.push([p, ST_ZN[z] || '', { ucl:'u', po:'w', rel:'x' }[z] || 'o']); last = z; }
  return out.length > 1 ? out : [];
}
function slSeam(){
  const P = md.panel, open = SLANT && (MD || TD) && !!P && P.kind === 'table';
  $('stage').classList.toggle('seam', open);
  if (!open) { SL.sm = null; $('slv').classList.remove('seam'); return; }
  const st = P.st || null, g = TD ? td.list[td.i] : null, m = st ? st.m : g ? g.m : md.fx[md.li], sig = st || P.html;
  if (SL.sm !== sig) {
    SL.sm = sig;
    const rows = st ? st.g.rows : [], began = rows.some(r => r.g), A = st ? ttFind(rows, m.homeTeam) : null, B = st ? ttFind(rows, m.awayTeam) : null, lg = g ? g.comp : m ? m.league.name : '';
    const hl = g ? g.hl : m ? m.homeTeam.logo : '', al = g ? g.al : m ? m.awayTeam.logo : '';
    $('slM0').style.backgroundColor = slCol(lg); $('slSa').style.setProperty('--l', slCol(lg));
    const side = (t, name, r) => `<img src="${esc(t)}" alt=""><b>${r && began ? ttPlace(r) : ''}</b><span>${esc(name)}${r && began ? `<br>${r.pts} point${r.pts === 1 ? '' : 's'}` : ''}</span>`;
    $('slHs').innerHTML = `<img class="gh" src="${esc(hl)}" alt=""><div class="sl-sd">${side(hl, g ? g.h : m ? m.homeTeam.name : '', A)}</div><p>${!st ? '' : began ? esc(ttGap(A, B)) : 'No games played yet'}</p>`;
    $('slAs').innerHTML = `<img class="gh" src="${esc(al)}" alt=""><div class="sl-sd">${side(al, g ? g.a : m ? m.awayTeam.name : '', B)}</div>`;
    const gn = st ? String(st.g.name || '').replace(/^Grp\.?\s+/i, 'Group ') : '', zs = st ? slZones(st) : []; let y = 0, html = ''; SL.ty = [];
    const at = () => `top:${y}px;left:${(-y * SL_TAN).toFixed(1)}px`;
    if (st) { html += `<div class="sl-sep t" style="${at()}">${esc(gn && gn !== st.m.league.name ? (/^group /i.test(gn) ? st.m.league.name + ' · ' : '') + gn : gn || lg)}<i>P</i><i>GD</i><i>Pts</i></div>`; y += SL_RH; }
    rows.forEach((r, i) => {
      const z = zs.find(z => z[0] === i + 1);
      if (z && (z[1] || i)) { html += `<div class="sl-sep ${z[2]}" style="${at()}">${esc(z[1])}</div>`; y += SL_RH; }
      SL.ty.push(y);
      html += `<div class="sl-tr${r === A || r === B ? ' me' : ''}" style="${at()}"><u></u><b>${r.p}</b><img src="${esc(r.logo)}" alt=""><span>${esc(r.n)}</span><i>${r.g}</i><i>${stGd(r.gd)}</i><b>${r.pts}</b></div>`; y += SL_RH;
    });
    SL.th = y; $('slTb').innerHTML = html; $('slTm').textContent = st ? '' : String(P.html || '').replace(/<[^>]+>/g, '');
    SL.tr = [...$('slTb').querySelectorAll('.sl-tr')]; const me = [A, B].filter(Boolean).map(r => rows.indexOf(r)); SL.tf = me.length ? Math.min(...me) : 0;
  }
  SL.tr.forEach((el, i) => el.classList.toggle('on', i === SL.tf));
  const y = Math.round(SL.th && SL.th < 700 ? (1080 - SL.th) / 2 : Math.min(130, Math.max(560 - (SL.ty[SL.tf] || 0), 1000 - SL.th)));   // a short group table sits in the middle
  $('slTb').style.transform = `translate(${(90 + (1080 - y) * SL_TAN).toFixed(1)}px,${y}px)`;
  $('slv').classList.add('seam');
}
// ---------- Lineups, "portrait formation": one club at a time, its formation in leaning portrait cards on half a pitch
const slShade = (c, k) => { const h = /^#(..)(..)(..)$/.exec(c), m = h ? h.slice(1).map(x => parseInt(x, 16)) : String(c).match(/\d+/g); return m ? `rgb(${m.slice(0, 3).map(v => Math.round(v * k)).join(',')})` : c; };
// crest colours come softened for text: give them back their strength for a surface (dark enough for white words)
function slStrong(c){
  const [r, g, b] = (String(c).match(/[0-9]+/g) || [74, 88, 108]).map(v => v / 255), mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn; if (!d) return c;
  let h = mx === r ? ((g - b) / d + 6) % 6 : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; h *= 60; if (h > 44 && h < 66) h = 49;
  const S = .72, L = h > 40 && h < 70 ? .45 : .42, C = (1 - Math.abs(2 * L - 1)) * S, f = n => { const k = (n + h / 30) % 12; return Math.round(255 * (L - C / 2 * Math.max(-1, Math.min(k - 3, 9 - k, 1)))); };
  return `rgb(${f(0)},${f(8)},${f(4)})`;
}
function slLineup(){
  const P = md.panel, open = SLANT && (MD || TD) && !!P && P.kind === 'lineup', v = $('slv');
  $('stage').classList.toggle('lun', open);
  if (!open) { SL.lu = null; v.classList.remove('lun'); return; }
  const d = P.lu || null, sig = d || P.html;
  if (!SL.lu || SL.lu.sig !== sig) { SL.lu = { sig, side:0, c:0, r:0 }; slLuSide(0, true); }
  v.classList.add('lun'); slLuFocus();
}
// put one club on the pitch; last = start on its striker, otherwise on its keeper
function slLuSide(side, last){
  const L = SL.lu, d = md.panel.lu, g = TD ? td.list[td.i] : null, m = md.panel.m || (g ? g.m : md.fx[md.li]); L.side = side; L.els = [];
  if (!d) { $('slLc').innerHTML = `<p>${esc(String(md.panel.html || '').replace(/<[^>]+>/g, ''))}</p>`; $('slLh').innerHTML = $('slLo').innerHTML = ''; $('slLg').removeAttribute('src'); return; }
  const T = side ? d.awayTeam : d.homeTeam, rows = L.rows = ((T && T.initialLineup) || []).filter(r => r.length);
  const logo = (T && T.logo) || (m ? (side ? m.awayTeam.logo : m.homeTeam.logo) : ''), name = (T && T.name) || (m ? (side ? m.awayTeam.name : m.homeTeam.name) : '');
  L.c = last ? Math.max(0, rows.length - 1) : 0; L.r = 0;
  $('slLg').src = logo; $('slLh').innerHTML = `<img src="${esc(logo)}" alt=""><div><b>${esc(name)}</b>${esc([T && T.formation, T && T.coach].filter(Boolean).join(' · '))}</div>`;
  let html = '';
  rows.forEach((R, c) => R.forEach((p, k) => {
    const n = R.length, y = 570 - (k - (n - 1) / 2) * Math.min(204, 800 / n), x = 470 + c * (1150 / Math.max(1, rows.length - 1)) + (1080 - y) * SL_TAN - 95;
    html += `<div class="sl-cd" data-c="${c}" data-r="${k}" style="transform:translate(${x.toFixed(0)}px,${(y - 82).toFixed(0)}px) skewX(-12deg)"><div><em>${esc(p.number != null ? p.number : '')}</em>${p.id ? `<img src="https://images.fotmob.com/image_resources/playerimages/${p.id}.png" alt="" onerror="this.remove()">` : ''}<b>${p.number != null ? `<i>${esc(p.number)}</i>` : ''}${esc(p.name || '')}</b></div></div>`;
  }));
  const box = $('slLc'); box.innerHTML = html || '<p>No lineup for this club yet.</p>'; L.els = [...box.querySelectorAll('.sl-cd')];
  box.classList.remove('go'); void box.offsetWidth; box.classList.add('go');
  const paint = c => { if (SL.lu !== L || L.side !== side) return; c = c === '#e8c26a' || c[0] === '#' ? '#4a586c' : slStrong(c);   // no colour found in the crest
    box.style.setProperty('--c', c); box.style.setProperty('--k', slShade(c, .3)); $('slL0').style.backgroundColor = slShade(c, .42); };
  paint(CM_CC[logo] || '#4a586c'); if (logo && !CM_CC[logo]) crestColour(logo).then(paint);
}
function slLuFocus(){
  const L = SL.lu; if (!L || !md.panel || !md.panel.lu || !L.rows) return;
  const p = (L.rows[L.c] || [])[L.r];
  L.els.forEach(el => el.classList.toggle('on', +el.dataset.c === L.c && +el.dataset.r === L.r));
  $('slLo').innerHTML = p ? `<h2>${esc(p.name || '')}</h2><p>${p.number != null ? 'Number ' + esc(p.number) : ''}</p>${p.r ? `<div>${Number(p.r).toFixed(1)}</div><p>Match rating</p>` : ''}` : '';
}
function slLuKey(k){
  const L = SL.lu;
  if (k === 'back' || k === 'ok') { mdClose(); return; }
  if (!L || !md.panel.lu || !L.rows || !L.rows.length) { if (k === 'left' || k === 'right') slLuSwap(); return; }
  const R = L.rows[L.c];
  if (k === 'up') { if (L.r < R.length - 1) L.r++; }                     // the first of a line stands at the bottom
  else if (k === 'down') { if (L.r > 0) L.r--; }
  else if (k === 'left' || k === 'right') {
    const c = L.c + (k === 'right' ? 1 : -1);
    if (c < 0 || c >= L.rows.length) { slLuSwap(); return; }
    const off = L.r - (R.length - 1) / 2, n = L.rows[c].length; L.c = c; L.r = Math.max(0, Math.min(n - 1, Math.round(off * (n > 1 ? 1 : 0) + (n - 1) / 2)));
  }
}
function slLuSwap(){ if (!md.panel.lu) return; slLuSide(SL.lu.side ? 0 : 1, true); }
// ---------- focus and keys
function slFocus(){
  if (!SLANT) return;
  slSeam(); slLineup();
  if (zone === 'apps') SL.low = false;
  const v = $('slv'), pan = !!md.panel && (MD || TD), b = TD ? td.bi : MD ? md.bi : bi; v.classList.toggle('sl-low', SL.low); v.classList.toggle('pan', pan);
  if (SL.n) [...$('slGo').children].forEach((el, i) => el.classList.toggle('on', zone === 'hero' && !SL.low && !pan && i === b));
  [...$('slX').children].forEach((el, i) => el.classList.toggle('on', SL.low && i === SL.li)); $('slX').style.transform = SL.low ? `translateX(${-Math.max(0, SL.li - 2) * 456}px)` : '';
  // the row at rest uses YouTube's small thumbnails (a full picture shrunk to 236 px cost ~20 ms each to draw); opened, it takes the big ones
  if (SL.low) for (const p of $('slX').querySelectorAll('[data-big]')) { p.style.backgroundImage = p.dataset.big ? attrUrl(p.dataset.big) : 'none'; p.removeAttribute('data-big'); p.removeAttribute('data-st'); }   // thumbnails past the edge load when the row opens
  if (!MD && !TD) $('slT').querySelectorAll('.sl-bk').forEach(el => el.classList.toggle('on', SL.low && +el.dataset.i === SL.li));
  const bl = SL.low && SL.bl[SL.li]; $('slBh').innerHTML = bl ? `<b>${esc(bl.name)}</b><span>${bl.sub}</span>` : '';
}
function slKey(k){
  if (k !== 'left' && k !== 'right') slFlush();
  if (md.panel && md.panel.kind === 'lineup' && (MD || TD)) { slLuKey(k); slFocus(); return; }
  if (md.panel && md.panel.kind === 'table' && (MD || TD)) {
    if (k === 'up') SL.tf = Math.max(0, SL.tf - 1); else if (k === 'down') SL.tf = Math.min(Math.max(0, SL.tr.length - 1), SL.tf + 1);
    else if (k === 'back' || k === 'left' || k === 'ok') mdClose();
    slFocus(); return;
  }
  if (md.panel && (MD || TD)) { if (TD) tdKey(k); else mdKey(k); slFocus(); return; }
  if (SL.low) {
    const n = MD ? mdCardCount() : SL.clip ? items.length : SL.bl.length;
    if (k === 'up' || k === 'back') SL.low = false;
    else if (k === 'left') { if (SL.li > 0) SL.li--; } else if (k === 'right') { if (SL.li < n - 1) SL.li++; }
    else if (k === 'ok' || k === 'play') { if (MD) { SL.low = false; mdCardOk(SL.li); } else if (SL.clip) { h = SL.li; bi = 0; renderHero(); openHero(0); } else if (SL.bl[SL.li]) SL.bl[SL.li].act(); }
    slFocus(); return;
  }
  const L = TD ? td.list : MD ? md.fx : items, i = TD ? td.i : MD ? md.li : h, b = TD ? td.bi : MD ? md.bi : bi, B = TD ? td.btns : MD ? md.btns : heroBtns;
  const setB = x => { if (TD) td.bi = x; else if (MD) md.bi = x; else bi = x; };
  const go = x => {
    const T = TD, M = MD, src = items;
    if (TD) { td.i = x; td.id = td.list[x].id; td.bi = 0; } else if (MD) { md.li = x; md.focusId = md.fx[x].id; md.bi = 0; } else { h = x; bi = 0; clearTimeout(timer); }
    if (!CAT && SL.els.length !== L.length) { if (TD) tdHeroNow(); else if (MD) mdSel(x); else renderHero(); return; }
    slMove(x, () => { if (T !== TD || M !== MD || src !== items) return; if (TD) tdHeroNow(); else if (MD) mdSel(md.li); else renderHero(); slFocus(); });
  };
  if (k === 'back') zone = 'apps';
  else if (k === 'left') { if (i > 0) go(i - 1); }
  else if (k === 'right') { if (i < L.length - 1) go(i + 1); }
  else if (k === 'up') { if (b > 0) setB(b - 1); else zone = 'apps'; }
  else if (k === 'down') { if (b < B.length - 1) setB(b + 1); else if (CAT ? false : TD ? false : MD ? mdCardCount() : SL.clip ? items.length > 1 : SL.bl.length) { SL.low = true; SL.li = SL.clip ? h : 0; } }
  else if (k === 'ok') { if (TD || MD) { const x = B[b]; if (x && x[1]() === false) toast(`Couldn't open it`); } else openHero(bi); }
  else if (k === 'play') { if (TD) tdGo(td.list[td.i]); else if (MD) mdGo(md.fx[md.li]); else openHero(); }
  slFocus();
}
// ---------- Search: the first or the chosen film fills the right side
function slSearch(){
  const sec = sr.secs[sr.si], cur = sr.zone === 'res' && sec ? sec.items[sr.ci[sr.si] || 0] : null;
  const it = cur && (cur.k === 'film' || cur.k === 'yt') ? cur : [].concat(...sr.secs.map(s => s.items)).find(x => x.k === 'film'), m = it && it.k === 'film' ? it.m : null;
  const u = m ? m.background || `https://images.metahub.space/background/medium/${m.id}/img` : it ? `https://i.ytimg.com/vi/${it.v.id}/maxresdefault.jpg` : '';
  const el = $('slSt'), id = m ? m.id : it ? it.v.id : 'none'; if (el.dataset.id === id) return; el.dataset.id = id;
  $('slSb').style.backgroundImage = u ? attrUrl(u) : 'none';
  el.innerHTML = m ? `<div><h2>${esc(m.name)}</h2><p>${esc([m.imdbRating && '★ ' + m.imdbRating, m.releaseInfo, m.type === 'series' ? 'Series' : 'Film', (m.genres || []).slice(0, 2).join(' / ')].filter(Boolean).join('  ·  '))}</p></div>`
    : it ? `<div><h2 style="font-size:40px">${esc(cleanTitle(it.v.title))}</h2><p>${esc([it.v.ch, it.v.len, it.v.age].filter(Boolean).join(' · '))}</p></div>` : '';
  if (m) slLogo(m.logo || `https://images.metahub.space/logo/medium/${m.id}/img`, m.name, im => { const h2 = el.dataset.id === id && el.querySelector('h2'); if (h2) h2.replaceWith(im); });
}
// ---------- Ask Lion's picks: the pick in front, the others leaning after it
function slCg(btns){
  const P = cg.picks, ord = P.map((_, i) => P[(cg.pi + i) % P.length]), p = ord[0];
  $('cg').innerHTML = `<div class="sl-cg"><div>${ord.map(x => slImg(x.background || x.poster)).join('')}</div><div class="sl-dk"></div><div class="sl-ask"><bdi>“${esc(cg.q)}”</bdi>${cg.note ? ` · <bdi>${esc(cg.note)}</bdi>` : ''}</div>`
    + `<div>${ord.map(x => `<div class="sl-lab"><span>${esc(x.name)}</span><small>${esc(x.runtime || '')}</small></div>`).join('')}</div>`
    + `<div class="sl-tx"><h1>${esc(p.name)}</h1><div class="sl-m">${esc(p.meta)}</div><div class="sl-d"${cgDir(p.reason)}>${esc(p.reason)}</div>${btns('sl-go')}</div></div>`;
  const r = $('cg').firstChild.children; slLay([...r[0].children], 0, [...r[3].children], 964);
}
