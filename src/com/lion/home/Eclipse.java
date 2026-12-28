package com.lion.home;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Eclipse music page (assets/eclipse.js). Two halves:
 * 1. Eclipse itself, through the media browser it publishes for Android Auto: its lists, what is playing, play/pause/skip.
 *    Connected only while the page is on screen.
 * 2. What Eclipse doesn't give: the artist's photograph, the album's year and song list. iTunes' public search names the
 *    artist and album, the artist's Apple Music page has the photo, TheAudioDB is the fallback, then the album cover.
 *    Photos are saved ready to show (black and white, faded into the page), so the page draws one plain picture.
 */
final class Eclipse {
    static final String PKG = "com.eclipse.android";
    private static final String TAG = "LionEclipse", UA = "Mozilla/5.0 (Linux; Android 14; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
    interface Js { void run(String code); }

    private final Context ctx;
    private final Js js;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newFixedThreadPool(2);
    private MediaBrowser browser;
    private MediaController ctl;
    private boolean want;
    private int tries;

    Eclipse(Context c, Js j) { ctx = c.getApplicationContext(); js = j; }

    // ---------------------------------------------------------------- connection (all on the main thread)
    void open() { ui.post(() -> { want = true; tries = 0; if (browser == null) connect(); else push(); }); }
    void close() { ui.post(() -> { want = false; drop(); }); }

    private void connect() {
        try {
            final MediaBrowser[] me = new MediaBrowser[1];
            me[0] = browser = new MediaBrowser(ctx, new ComponentName(PKG, PKG + ".core.audio.PlaybackService"), new MediaBrowser.ConnectionCallback() {
                @Override public void onConnected() {
                    if (me[0] != browser) return;
                    tries = 0;
                    ctl = new MediaController(ctx, browser.getSessionToken());
                    ctl.registerCallback(cb, ui);
                    js.run("window.onEcReady && onEcReady(true)");
                    push();
                }
                @Override public void onConnectionSuspended() { if (me[0] == browser) again(); }
                @Override public void onConnectionFailed() { if (me[0] == browser) again(); }
            }, null);
            browser.connect();
        } catch (Throwable t) { Log.w(TAG, "connect", t); again(); }
    }
    private void drop() {
        try { if (ctl != null) ctl.unregisterCallback(cb); } catch (Throwable ignored) {}
        try { if (browser != null) browser.disconnect(); } catch (Throwable ignored) {}
        ctl = null; browser = null; ui.removeCallbacks(pushIt);
    }
    private void again() {
        drop();
        if (!want) return;
        if (++tries > 3) { js.run("window.onEcReady && onEcReady(false)"); return; }
        ui.postDelayed(() -> { if (want && browser == null) connect(); }, 1200L * tries);
    }

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { soon(); }
        @Override public void onMetadataChanged(MediaMetadata m) { soon(); }
        @Override public void onSessionDestroyed() { again(); }
    };
    private final Runnable pushIt = this::push;
    private void soon() { ui.removeCallbacks(pushIt); ui.postDelayed(pushIt, 60); }   // state and song change together: one update

    private void push() {
        if (ctl == null) return;
        try {
            PlaybackState s = ctl.getPlaybackState(); MediaMetadata m = ctl.getMetadata();
            JSONObject o = new JSONObject();
            int st = s == null ? 0 : s.getState();
            long pos = s == null ? 0 : s.getPosition();
            if (st == PlaybackState.STATE_PLAYING && s.getLastPositionUpdateTime() > 0)
                pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
            o.put("st", st).put("pos", Math.max(0, pos));
            if (m != null) {
                o.put("t", str(m, MediaMetadata.METADATA_KEY_TITLE)).put("ar", str(m, MediaMetadata.METADATA_KEY_ARTIST)).put("al", str(m, MediaMetadata.METADATA_KEY_ALBUM))
                 .put("dur", Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION)));
            }
            js.run("window.onEcNow && onEcNow(" + o + ")");
        } catch (Throwable t) { Log.w(TAG, "push", t); }
    }
    private static String str(MediaMetadata m, String k) { CharSequence c = m.getText(k); return c == null ? "" : c.toString(); }

    void cmd(String c) {
        ui.post(() -> {
            if (ctl == null) return;
            MediaController.TransportControls t = ctl.getTransportControls();
            if ("play".equals(c)) t.play(); else if ("pause".equals(c)) t.pause(); else if ("next".equals(c)) t.skipToNext(); else if ("prev".equals(c)) t.skipToPrevious();
        });
    }
    void play(String id) { ui.post(() -> { if (ctl != null) ctl.getTransportControls().playFromMediaId(id, null); }); }

    /** One of Eclipse's lists, as onEcKids(cb, [{id, t, ar, al, play, open}]); null if it didn't answer. */
    void kids(String cbId, String id) {
        ui.post(() -> {
            final MediaBrowser b = browser;
            if (b == null || !b.isConnected()) { answer("onEcKids", cbId, "null"); return; }
            final boolean[] done = {false};
            final Runnable late = () -> { if (!done[0]) { done[0] = true; try { b.unsubscribe(id); } catch (Throwable ignored) {} answer("onEcKids", cbId, "null"); } };
            ui.postDelayed(late, 6000);
            b.subscribe(id, new MediaBrowser.SubscriptionCallback() {
                @Override public void onChildrenLoaded(String p, List<MediaBrowser.MediaItem> l) {
                    if (done[0]) return; done[0] = true; ui.removeCallbacks(late);
                    try { b.unsubscribe(id); } catch (Throwable ignored) {}
                    JSONArray a = new JSONArray();
                    for (MediaBrowser.MediaItem x : l) try {
                        MediaDescription d = x.getDescription();
                        a.put(new JSONObject().put("id", x.getMediaId()).put("t", txt(d.getTitle())).put("ar", txt(d.getSubtitle())).put("al", txt(d.getDescription()))
                                .put("play", x.isPlayable()).put("open", x.isBrowsable()));
                    } catch (Exception ignored) {}
                    answer("onEcKids", cbId, a.toString());
                }
                @Override public void onError(String p) { late.run(); }
            });
        });
    }
    private static String txt(CharSequence c) { return c == null ? "" : c.toString(); }
    private void answer(String fn, String cbId, String json) { js.run("window." + fn + " && " + fn + "(" + JSONObject.quote(cbId) + "," + json + ")"); }

    // ---------------------------------------------------------------- the artist's photo and the album
    private File dir() {   // (the older folders held photos with other fades)
        File d = new File(ctx.getFilesDir(), "eclipse4");
        if (d.mkdirs()) for (String old : new String[]{"eclipse", "eclipse2", "eclipse3"}) { File o = new File(ctx.getFilesDir(), old); File[] l = o.listFiles(); if (l != null) for (File f : l) f.delete(); o.delete(); }
        return d;
    }

    /** onEcInfo(cb, {img, year, n, kind, col, al}); img '' = no picture anywhere. */
    void info(String cbId, String title, String artist, String album) {
        net.execute(() -> {
            JSONObject o = null;
            try { o = infoOf(title, artist, album); } catch (Throwable t) { Log.w(TAG, "info", t); }
            answer("onEcInfo", cbId, o == null ? "null" : o.toString());
        });
    }

    private JSONObject infoOf(String title, String artist, String album) throws Exception {
        File f = new File(dir(), "j" + Integer.toHexString((norm(artist) + "|" + (album.isEmpty() ? norm(title) : norm(album))).hashCode()) + ".json");
        if (f.exists()) {
            JSONObject o = new JSONObject(new String(bytes(new FileInputStream(f)), "UTF-8"));
            String img = o.optString("img");
            boolean ok = !img.isEmpty() && new File(Uri.parse(img).getPath()).exists();
            if (System.currentTimeMillis() - f.lastModified() < (ok ? 90L : 1L) * 864e5) return o;   // a missing picture is looked for again the next day
        }
        JSONObject best = null; int top = 0;
        String who = norm(first(artist)), all = norm(artist), alb = norm(album), song = norm(title);
        for (String term : new String[]{title + " " + first(artist), album.isEmpty() ? "" : clean(album) + " " + first(artist)}) {
            if (norm(term).isEmpty()) continue;
            JSONArray r = itunes("search?entity=song&limit=15&country=FR&term=" + enc(term)).optJSONArray("results");
            for (int i = 0; r != null && i < r.length(); i++) {
                JSONObject x = r.getJSONObject(i);
                String a = norm(x.optString("artistName")), c = norm(x.optString("collectionName")), t = norm(x.optString("trackName"));
                int s = a.isEmpty() ? 0 : a.equals(who) || a.equals(all) ? 5 : a.contains(who) || all.contains(a) ? 3 : 0;
                if (s == 0) continue;                                        // never someone else's photo
                if (!alb.isEmpty() && c.equals(alb)) s += 4; else if (!alb.isEmpty() && !c.isEmpty() && (c.startsWith(alb) || alb.startsWith(c))) s += 3;
                if (!song.isEmpty() && t.equals(song)) s += 2;
                if (s > top) { top = s; best = x; }
            }
            if (top >= 8) break;
        }
        JSONObject o = new JSONObject();
        String artId = "", cover = "";
        if (best != null) {
            artId = best.optString("artistId"); cover = best.optString("artworkUrl100");
            String c = norm(best.optString("collectionName"));
            if (alb.isEmpty() || c.equals(alb) || c.startsWith(alb) || alb.startsWith(c)) {   // the same album: its year and songs are right
                String cn = best.optString("collectionName"), day = best.optString("releaseDate"); int n = best.optInt("trackCount");
                try { day = itunes("lookup?country=FR&id=" + enc(best.optString("collectionId"))).getJSONArray("results").getJSONObject(0).optString("releaseDate", day); }   // the album's own date: a song may have come out before it
                catch (Throwable t) { Log.w(TAG, "album date " + t); }
                o.put("al", cn).put("year", day.replaceAll("-.*", "")).put("n", n).put("col", best.optString("collectionId"))
                 .put("kind", cn.endsWith("- Single") || n == 1 ? "Single" : cn.endsWith("- EP") ? "EP" : "Album");
            }
        } else {
            JSONArray r = itunes("search?entity=musicArtist&limit=5&country=FR&term=" + enc(first(artist))).optJSONArray("results");
            for (int i = 0; r != null && i < r.length(); i++) if (norm(r.getJSONObject(i).optString("artistName")).equals(who)) { artId = r.getJSONObject(i).optString("artistId"); break; }
        }
        o.put("img", photo(artId, first(artist), cover));
        write(f, o.toString().getBytes("UTF-8"));
        return o;
    }

    /** An album's songs: onEcAlbum(cb, [{t, ar, s}]). */
    void album(String cbId, String col) {
        net.execute(() -> {
            JSONArray out = new JSONArray();
            try {
                JSONArray r = itunes("lookup?entity=song&limit=200&country=FR&id=" + enc(col)).optJSONArray("results");
                for (int i = 0; r != null && i < r.length(); i++) {
                    JSONObject x = r.getJSONObject(i);
                    if ("track".equals(x.optString("wrapperType"))) out.put(new JSONObject().put("t", x.optString("trackName")).put("ar", x.optString("artistName")).put("s", x.optLong("trackTimeMillis") / 1000));
                }
            } catch (Throwable t) { Log.w(TAG, "album", t); }
            answer("onEcAlbum", cbId, out.toString());
        });
    }

    private String photo(String artistId, String artist, String cover) {
        File f = new File(dir(), "p" + (artistId.isEmpty() ? "x" + Integer.toHexString(norm(artist).hashCode()) : artistId) + ".png");
        if (f.exists()) return Uri.fromFile(f).toString();
        Bitmap b = null; boolean isCover = false;
        if (!artistId.isEmpty()) try {
            String h = new String(get("https://music.apple.com/fr/artist/" + artistId), "UTF-8");
            Matcher m = Pattern.compile("property=\"og:image\" content=\"([^\"]+)\"").matcher(h);
            if (m.find() && m.group(1).contains("/image/thumb/")) b = bitmap(m.group(1).replace("&amp;", "&").replaceAll("/[^/]*$", "/1200x1200bb.jpg"));
        } catch (Throwable t) { Log.w(TAG, "artist page " + t); }
        if (b == null || b.getHeight() < 700) try {
            JSONArray a = new JSONObject(new String(get("https://www.theaudiodb.com/api/v1/json/123/search.php?s=" + enc(artist)), "UTF-8")).optJSONArray("artists");
            JSONObject x = a == null || a.length() == 0 ? null : a.getJSONObject(0);
            String u = x == null || !norm(x.optString("strArtist")).equals(norm(artist)) || x.isNull("strArtistFanart") ? "" : x.optString("strArtistFanart");
            if (!u.isEmpty()) { Bitmap w = bitmap(u); if (w != null && (b == null || w.getHeight() > b.getHeight())) b = w; }
        } catch (Throwable t) { Log.w(TAG, "audiodb " + t); }
        if (b == null && !cover.isEmpty()) try { b = bitmap(cover.replaceAll("/[^/]*$", "/1200x1200bb.jpg")); isCover = true; } catch (Throwable t) { Log.w(TAG, "cover " + t); }
        if (b == null) return "";
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            bake(b).compress(Bitmap.CompressFormat.PNG, 100, o);
            if (isCover) f = new File(dir(), "c" + Integer.toHexString(cover.hashCode()) + ".png");   // never saved as "the artist"
            write(f, o.toByteArray());
            return Uri.fromFile(f).toString();
        } catch (Throwable t) { Log.w(TAG, "bake", t); return ""; }
    }

    /** The photo as if one soft lamp lit the artist: full in the middle, falling off to black all around, with no straight edge and no bend in the curve. */
    private static float light(int x, int y) {
        float dx = (x - 660) / (x < 660 ? 690f : 800f), dy = (y - 560) / (y < 560 ? 980f : 1050f);
        return (float) Math.pow(1 - soft((float) Math.sqrt(dx * dx + dy * dy) / 1.06f), .75) * soft(x / 330f);
    }
    private static float soft(float t) { t = Math.max(0f, Math.min(1f, t)); return t * t * t * (t * (6 * t - 15) + 10); }

    /** The approved look: the whole photo in black and white, calmer if it is bright, its darkest tones pure black, fading softly into the black page (light()). */
    static Bitmap bake(Bitmap src) {
        final int S = 1080; int n = Math.min(src.getWidth(), src.getHeight()), x0 = (src.getWidth() - n) / 2;
        Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawBitmap(src, new Rect(x0, 0, x0 + n, n), new Rect(0, 0, S, S), new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] p = new int[S * S]; b.getPixels(p, 0, S, 0, 0, S, S);
        float[] v = new float[S * S]; double sum = 0;
        for (int i = 0; i < p.length; i++) { int c = p[i]; v[i] = (.2126f * (c >> 16 & 255) + .7152f * (c >> 8 & 255) + .0722f * (c & 255)) / 255f; sum += v[i]; }
        float mean = (float) (sum / p.length), br = Math.min(1f, Math.max(.7f, .4f / Math.max(.01f, mean))), ct = mean > .45f ? 1.3f : 1.08f;
        java.util.Random r = new java.util.Random(7); float[] noise = new float[4096]; for (int i = 0; i < noise.length; i++) noise[i] = r.nextFloat();   // each level blends into the next by chance: no outline where black ends, no steps in the fades
        for (int y = 0; y < S; y++) { int off = r.nextInt(4096); for (int x = 0; x < S; x++) {
            int i = y * S + x; float g = Math.min(1f, Math.max(0f, (v[i] * br - .5f) * ct + .5f)) * 255f, a = light(x, y), q = noise[off + x & 4095];
            g = Math.max(0f, g - 12f) * 255f / 243f * a;   // black stays 0, or a TV shows it as grey
            int c = Math.min(255, Math.max(0, (int) (g + q)));
            p[i] = 0xff000000 | c << 16 | c << 8 | c;
        } }
        b.setPixels(p, 0, S, 0, 0, S, S);
        return b;
    }

    // ---------------------------------------------------------------- small helpers
    /** letters and digits only, no accents, no (feat. …) / [Deluxe] / "- Single", so two spellings of one name compare equal */
    static String norm(String s) {
        return Normalizer.normalize(clean(s), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll("^the ", "").replace("&", "and").replaceAll("[^\\p{L}\\p{N}]+", "");
    }
    static String clean(String s) { String c = (s == null ? "" : s).replaceAll("\\s*[\\(\\[][^)\\]]*[\\)\\]]", "").replaceAll("(?i)\\s+-\\s+(single|ep)$", "").trim(); return c.isEmpty() && s != null ? s.trim() : c; }
    /** the main artist of "A, B & C feat. D" */
    static String first(String a) { String f = a.split("(?i)\\s*(,|;| & | feat\\.? | ft\\.? | x | with )\\s*")[0].trim(); return f.isEmpty() || a.matches("(?i)(tyler, the creator|earth, wind.*|simon & .*|.* & the .*)") ? a : f; }
    private static String enc(String s) throws Exception { return URLEncoder.encode(s, "UTF-8"); }

    private static long lastItunes;
    /** iTunes allows about 20 searches a minute: leave a gap between them */
    private static JSONObject itunes(String path) throws Exception {
        synchronized (Eclipse.class) {
            long w = lastItunes + 700 - SystemClock.elapsedRealtime(); if (w > 0) Thread.sleep(w);
            lastItunes = SystemClock.elapsedRealtime();
        }
        return new JSONObject(new String(get("https://itunes.apple.com/" + path), "UTF-8"));
    }
    static byte[] get(String u) throws Exception { return get(u, 10000); }
    static byte[] get(String u, int connectMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(connectMs); c.setReadTimeout(15000); c.setRequestProperty("User-Agent", UA);
        try { int code = c.getResponseCode(); if (code != 200) throw new java.io.IOException(code + " " + u.replaceAll("\\?.*", "")); return bytes(c.getInputStream()); } finally { c.disconnect(); }
    }
    private static Bitmap bitmap(String u) throws Exception { byte[] d = get(u); return BitmapFactory.decodeByteArray(d, 0, d.length); }
    static byte[] bytes(InputStream in) throws Exception {
        try (InputStream i = in) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); return o.toByteArray(); }
    }
    static void write(File f, byte[] d) throws Exception {
        File t = new File(f.getPath() + "." + Thread.currentThread().getId() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(d); }
        if (!t.renameTo(f)) { f.delete(); t.renameTo(f); }
    }
}
