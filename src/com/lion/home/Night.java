package com.lion.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.media.FaceDetector;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Night style's pictures (assets/night.js): a film's backdrop, a video's frame or a club's photo, treated by NightBake and saved
 * ready to show in the cache folder. What is on screen has its own thread, pictures fetched ahead wait behind it on another.
 * Club photos: TheSportsDB (free key), the club matched by ESPN's own number when there is one. No photo: the two badges in lamp light.
 */
final class Night {
    private static final String TAG = "LionNight", DB = "https://www.thesportsdb.com/api/v1/json/123/searchteams.php?t=";
    private static final int KEEP = 70;                              // about 1 MB each
    private final Context ctx;
    private final Eclipse.Js js;
    private final ExecutorService now = Executors.newSingleThreadExecutor(), ahead = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r); t.setPriority(Thread.MIN_PRIORITY); return t; });
    private volatile String last = "";

    Night(Context c, Eclipse.Js j) { ctx = c; js = j; }

    private File dir() { File d = new File(ctx.getCacheDir(), "night1"); d.mkdirs(); return d; }

    /** spec: {u:[picture addresses, best first]} or {club:[[name, espn id], ...], seed, u:[the two badges]}; bk:1 (Blocks) adds po, the poster, and makes the face close-up. Answers onNtPic(cb, address or ''). */
    void pic(String cb, String spec, boolean onScreen) {
        if (onScreen) last = cb;
        (onScreen ? now : ahead).execute(() -> {
            String out = null;
            if (!onScreen || cb.equals(last)) try { out = make(new JSONObject(spec)); } catch (Throwable t) { Log.w(TAG, "pic " + t); out = ""; }
            js.run("window.onNtPic && onNtPic(" + JSONObject.quote(cb) + "," + (out == null ? "null" : JSONObject.quote(out)) + ")");   // null = the remote moved on, not tried
        });
    }

    private String make(JSONObject o) throws Exception {
        JSONArray u = o.optJSONArray("u"), club = o.optJSONArray("club");
        List<String> urls = new ArrayList<>();
        if (club != null) for (int i = 0; i < club.length() && urls.isEmpty(); i++) { String p = clubPhoto(club.getJSONArray(i).optString(0), club.getJSONArray(i).optString(1), o.optInt("seed")); if (!p.isEmpty()) urls.add(p); }
        else for (int i = 0; u != null && i < u.length(); i++) if (!u.optString(i).isEmpty()) urls.add(u.optString(i));
        if (o.optInt("bk") == 1) return blocks(o.optJSONArray("c"), o.optJSONArray("f"), urls, o.optString("po"), club == null ? null : u, o.optInt("col") == 1, o.optInt("wh") == 1);
        for (String x : urls) {
            File f = file(x); if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return Uri.fromFile(f).toString(); }
            try {
                long t0 = SystemClock.elapsedRealtime(); byte[] d = get(x); long t1 = SystemClock.elapsedRealtime();
                Bitmap b = decode(d); if (b == null || b.getHeight() < 200) continue;                         // YouTube answers a missing size with a tiny grey picture
                String r = save(f, scaled(b, x.contains("i.ytimg.com") && b.getWidth() * 3 == b.getHeight() * 4), true);
                Log.i(TAG, "photo " + b.getWidth() + "x" + b.getHeight() + " get " + (t1 - t0) + " ms, make " + (SystemClock.elapsedRealtime() - t1) + " ms");
                return r;
            } catch (java.io.FileNotFoundException e) { Log.w(TAG, "missing"); } catch (java.io.IOException e) { Log.w(TAG, "get " + e.getMessage()); }
        }
        if (club == null || u == null || u.length() == 0) return "";
        File f = file("badges " + u); if (f.exists()) return Uri.fromFile(f).toString();
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.drawColor(0xff101012); int n = 0;
        for (int i = 0; i < Math.min(2, u.length()); i++) try {
            byte[] d = get(u.optString(i)); Bitmap g = BitmapFactory.decodeByteArray(d, 0, d.length); if (g == null) continue;
            float k = 330f / Math.max(g.getWidth(), g.getHeight()); int w = Math.round(g.getWidth() * k), h = Math.round(g.getHeight() * k), x = (i == 0 ? 735 : 1185) - w / 2;
            c.drawBitmap(g, null, new Rect(x, 540 - h / 2, x + w, 540 - h / 2 + h), new Paint(Paint.FILTER_BITMAP_FLAG)); n++;
        } catch (java.io.IOException e) { Log.w(TAG, "badge " + e.getMessage()); }
        return n == 0 ? "" : save(f, b, false);
    }

    /** the Blocks style (blocks.js): a black-and-white close-up of a face, saved as JPEG. Pictures are tried in order: c = clean ones (TMDB without lettering,
     *  the trailer's frames), then f (frames of the trailer or video, clean but for a logo in a corner), then u (the usual photo, which may carry the title), then po (the poster); it stops at a clean one with a big face (BlocksPic.pick). */
    private String blocks(JSONArray c, JSONArray fr, List<String> urls, String po, JSONArray badges, boolean col, boolean whole) throws Exception {   // col: Blocks dark, the close-up in colour; whole: an album cover, not cut close
        List<String[]> l = new ArrayList<>();
        for (int i = 0; c != null && i < c.length(); i++) if (!c.optString(i).isEmpty()) l.add(new String[]{c.optString(i), "c"});
        for (int i = 0; fr != null && i < fr.length(); i++) if (!fr.optString(i).isEmpty()) l.add(new String[]{fr.optString(i), "f"});
        for (String x : urls) l.add(new String[]{x, ""});
        if (!po.isEmpty()) l.add(new String[]{po, ""});
        StringBuilder key = new StringBuilder((col ? "bk2c" : "bk2") + (whole ? "w" : "")); for (String[] x : l) key.append(' ').append(x[1]).append(x[0]);
        File f = new File(dir(), file(key.toString()).getName().replace(".png", ".jpg"));
        if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return Uri.fromFile(f).toString(); }
        long t0 = SystemClock.elapsedRealtime(); List<BlocksPic.Src> got = new ArrayList<>(); int tried = 0; java.util.Map<BlocksPic.Src, String> srcUrl = new java.util.IdentityHashMap<>();
        for (String[] x : l) {
            if (x[1].isEmpty() && !got.isEmpty()) { BlocksPic.Src p = BlocksPic.pick(got); if (p.f != null && p.clean) break; }   // a clean face already: the lettered ones are not needed
            if (tried >= 7) break;
            try { tried++; BlocksPic.Src s = new BlocksPic.Src(get(x[0]), !x[1].isEmpty(), x[1].equals("f")); if (!s.ok()) { s.free(); continue; } got.add(s); srcUrl.put(s, x[0]); if (BlocksPic.enough(s)) break; }
            catch (java.io.IOException e) { Log.w(TAG, "bk get " + e.getMessage()); }
        }
        long t1 = SystemClock.elapsedRealtime(); Bitmap b = null;
        if (!got.isEmpty()) {
            BlocksPic.Src s = BlocksPic.pick(got); String u = srcUrl.get(s);
            if (u != null && u.contains("image.tmdb.org/t/p/w780/")) try {                    // faces were looked for in TMDB's 780 copy: the close-up is cut from the original
                long t2 = SystemClock.elapsedRealtime(); byte[] big = get(u.replace("/w780/", "/original/")); BlocksPic.Src o = new BlocksPic.Src(s, big);
                if (o.w > s.w) { Log.i(TAG, "blocks original " + o.w + "x" + o.h + " " + big.length / 1024 + " KB in " + (SystemClock.elapsedRealtime() - t2) + " ms"); s = o; }
            } catch (Throwable e) { Log.w(TAG, "bk original " + e); }
            s.whole = whole; b = BlocksPic.make(s, col);
        }
        for (BlocksPic.Src s : got) s.free();
        if (b == null && badges != null && badges.length() > 0) {
            Bitmap[] g = new Bitmap[Math.min(2, badges.length())];
            for (int i = 0; i < g.length; i++) try { byte[] d = get(badges.optString(i)); g[i] = BitmapFactory.decodeByteArray(d, 0, d.length); } catch (java.io.IOException e) { Log.w(TAG, "badge " + e.getMessage()); }
            b = BlocksPic.badges(g);
        }
        if (b == null) return "";
        Eclipse.write(f, BlocksPic.jpeg(b)); trim();
        Log.i(TAG, "blocks " + tried + " tried in " + (t1 - t0) + " ms, make " + (SystemClock.elapsedRealtime() - t1) + " ms, " + f.length() / 1024 + " KB");
        return Uri.fromFile(f).toString();
    }

    private File file(String key) { return new File(dir(), Integer.toHexString(key.hashCode()) + Integer.toHexString((key + "~").hashCode() * 31 + key.length()) + ".png"); }

    private String save(File f, Bitmap b, boolean find) throws Exception {
        long t0 = SystemClock.elapsedRealtime(); float x = find ? face(b) : b.getWidth() / 2f; long t1 = SystemClock.elapsedRealtime();
        int w = b.getWidth(); int[] p = new int[w * 1080]; b.getPixels(p, 0, w, 0, 0, w, 1080); b.recycle();
        byte[] g = NightBake.bake(p, w, x); long t2 = SystemClock.elapsedRealtime();
        Eclipse.write(f, NightBake.png(g, NightBake.W, NightBake.H)); trim();
        Log.i(TAG, "face " + (t1 - t0) + " ms, light " + (t2 - t1) + " ms, file " + (SystemClock.elapsedRealtime() - t2) + " ms, " + f.length() / 1024 + " KB");
        return Uri.fromFile(f).toString();
    }
    private void trim() {
        File[] l = dir().listFiles((d, n) -> n.endsWith(".png") || n.endsWith(".jpg")); if (l == null || l.length <= KEEP) return;
        long[] t = new long[l.length]; for (int i = 0; i < l.length; i++) t[i] = l[i].lastModified(); long[] s = t.clone(); Arrays.sort(s);
        for (int i = 0; i < l.length; i++) if (t[i] < s[l.length - KEEP]) l[i].delete();
    }

    /** a server address that does not answer is given 2.5 s, then the next one is tried (it was 10 s) */
    private static byte[] get(String u) throws Exception { return u.startsWith("file:") ? Eclipse.bytes(new FileInputStream(Uri.parse(u).getPath())) : Eclipse.get(u, 2500); }   // file: a photo the music page already keeps
    private static Bitmap decode(byte[] d) {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(d, 0, d.length, o);
        o.inSampleSize = o.outHeight >= 2160 ? o.outHeight / 1080 : 1; o.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(d, 0, d.length, o);
    }
    /** 1080 high; bars = an old 4:3 video picture with black bands: only its middle */
    private static Bitmap scaled(Bitmap s, boolean bars) {
        int w = s.getWidth(), h = s.getHeight(), ch = bars ? w * 9 / 16 : h, W = Math.min(2600, Math.round(w * 1080f / ch));
        int cw = Math.min(w, Math.round(W * ch / 1080f));
        Bitmap b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888); b.eraseColor(0xff000000);
        new Canvas(b).drawBitmap(s, new Rect((w - cw) / 2, (h - ch) / 2, (w - cw) / 2 + cw, (h - ch) / 2 + ch), new Rect(0, 0, W, 1080), new Paint(Paint.FILTER_BITMAP_FLAG)); s.recycle();
        return b;
    }
    /** the middle of the faces, the big ones counting most; -1 = none seen, NightBake goes by detail */
    private static float face(Bitmap b) {
        try {
            int w = b.getWidth() / 3 & ~1; Bitmap s = Bitmap.createBitmap(w, 360, Bitmap.Config.RGB_565);
            new Canvas(s).drawBitmap(b, null, new Rect(0, 0, w, 360), new Paint(Paint.FILTER_BITMAP_FLAG));
            FaceDetector.Face[] f = new FaceDetector.Face[6]; int n = new FaceDetector(w, 360, f.length).findFaces(s, f); s.recycle();
            double t = 0, sum = 0; PointF m = new PointF(); StringBuilder log = new StringBuilder();
            for (int i = 0; i < n; i++) { f[i].getMidPoint(m); double e = f[i].eyesDistance(); log.append(' ').append((int) (m.x * 3)).append('/').append((int) (e * 3)).append('/').append(f[i].confidence()); if (f[i].confidence() < .5f || e < 12) continue; t += e * e * e * m.x; sum += e * e * e; }
            if (n > 0) Log.i(TAG, "faces x/eyes/sure" + log);
            return sum == 0 ? -1 : (float) (t / sum * 3);
        } catch (Throwable t) { return -1; }
    }

    // ---------------------------------------------------------------- a club's photograph
    private long lastDb;
    synchronized String clubPhoto(String name, String espn, int seed) throws Exception {   // also the Blocks screensaver (AmbientDream)
        String id = espn.replaceAll("\\D", ""), key = id.isEmpty() ? Eclipse.norm(name) : "e" + id;
        if (key.isEmpty()) return "";
        File f = new File(dir(), "club-" + Integer.toHexString(key.hashCode()) + ".json"); JSONArray a = null;
        if (f.exists()) { a = new JSONArray(new String(Eclipse.bytes(new FileInputStream(f)), "UTF-8")); if (System.currentTimeMillis() - f.lastModified() > (a.length() > 0 ? 45L : 7L) * 864e5) a = null; }
        if (a == null) { a = findClub(name, id); Eclipse.write(f, a.toString().getBytes("UTF-8")); }
        return a.length() == 0 ? "" : a.getString(Math.floorMod(seed, a.length()));     // another photo for another match
    }
    private JSONArray findClub(String name, String espn) throws Exception {
        JSONArray out = new JSONArray(); JSONObject best = null;
        String plain = name.replace("&", "and").replace("-", " ").replaceAll("(?i)\\b(AFC|FC|CF|SC|AC)\\b\\.?", "").replaceAll("\\s+", " ").trim();
        for (String q : new String[]{name, plain}) {
            long w = lastDb + 2100 - SystemClock.elapsedRealtime(); if (w > 0) Thread.sleep(w); lastDb = SystemClock.elapsedRealtime();   // the free key allows 30 questions a minute
            JSONArray l = new JSONObject(new String(get(DB + URLEncoder.encode(q, "UTF-8")), "UTF-8")).optJSONArray("teams");
            for (int i = 0; l != null && i < l.length() && best == null; i++) {
                JSONObject t = l.getJSONObject(i); if (!"Soccer".equals(t.optString("strSport")) || !"Male".equals(t.optString("strGender"))) continue;
                String e = t.optString("idESPN"), n = Eclipse.norm(t.optString("strTeam")); boolean known = e.matches("[1-9]\\d*");
                if (known && !espn.isEmpty() ? e.equals(espn) : n.equals(Eclipse.norm(name)) || n.equals(Eclipse.norm(plain))) best = t;
            }
            if (best != null || q.equals(plain) || plain.isEmpty()) break;
        }
        if (best == null) return out;
        List<String> u = new ArrayList<>(); List<Float> v = new ArrayList<>(); float top = 1;
        for (int i = 1; i <= 4; i++) { String x = best.isNull("strFanart" + i) ? "" : best.optString("strFanart" + i); if (!x.startsWith("https://")) continue;
            try { byte[] d = get(x + "/small"); Bitmap b = BitmapFactory.decodeByteArray(d, 0, d.length); if (b == null) continue;
                int w = b.getWidth(), h = b.getHeight(); int[] p = new int[w * h]; b.getPixels(p, 0, w, 0, 0, w, h); b.recycle(); float q = NightBake.flat(p, w, h); u.add(x); v.add(q); top = Math.min(top, q);
            } catch (java.io.IOException ignored) {} }
        for (int i = 0; i < u.size(); i++) if (v.get(i) < .3f || (v.get(i) == top && top < .5f)) out.put(u.get(i));     // photographs only, not badges on a plain colour
        Log.i(TAG, "club photos " + out.length() + " of " + u.size() + " flat " + v);
        return out;
    }
}
