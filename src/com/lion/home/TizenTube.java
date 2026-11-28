package com.lion.home;

import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.KeyPair;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TizenTube's own feed (the account signed in inside TizenTube), for its dock screen.
 * TizenTube publishes nothing to Android, but it is a debuggable app, so the TV's own adb can read its web storage
 * with run-as. There YouTube's TV page keeps the account's sign-in (a refresh token for YouTube's TV client); with it
 * Lion asks YouTube for the same Home and History pages TizenTube shows. Nothing is written to TizenTube.
 */
final class TizenTube {
    static final String PKG = "io.gh.reisxd.tizentube.cobalt";
    private static final String TAG = "LionHome";
    // YouTube's TV client (clientIdName 0 in the stored sign-in), as published in youtube.com/tv's own page
    private static final String CID = "861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com", CSEC = "SboVhoG9s0rNafixCSGGKXAT";
    private static final String UA = "Mozilla/5.0 (Linux armeabi-v7a; Android 14) Cobalt/27.lts.10.1041306-gold (unlike Gecko) v8/13.8.258.54-jit gles Starboard/17, Lion_TV/1.0 (Lion, TV) com.google.android.youtube.tv/2.0.3";
    private static final String DIR = "app_content_shell/content_shell/Local Storage/leveldb";

    private static String token = "", tokenFor = "", ver = "7.20261123.19.00";
    private static long tokenUntil = 0, verAt = 0;

    /** {ok, signedIn, home:[...], cont:[...]} or {ok:false, err} */
    static synchronized String feed(int adbPort, KeyPair key) {
        JSONObject out = new JSONObject();
        try {
            long t0 = System.currentTimeMillis();
            String rt = refreshToken(adbPort, key);
            out.put("ok", true).put("signedIn", rt != null);
            if (rt == null) return out.toString();
            String at = accessToken(rt);
            if (at == null) { out.put("signedIn", false).put("err", "sign-in refused"); return out.toString(); }
            clientVersion();
            JSONArray home = tiles(browse(at, "FEwhat_to_watch"), false), hist = tiles(browse(at, "FEhistory"), true), cont = new JSONArray();
            for (int i = 0; i < hist.length() && cont.length() < 6; i++) {
                JSONObject v = hist.getJSONObject(i); int p = v.optInt("pct");
                if (p >= 2 && p <= 95) cont.put(v);       // started and not finished
            }
            out.put("home", home).put("cont", cont);
            Log.i(TAG, "tizentube feed: " + home.length() + " home, " + cont.length() + " continue in " + (System.currentTimeMillis() - t0) + " ms");
        } catch (Throwable t) {
            Log.w(TAG, "tizentube feed", t);
            try { out.put("ok", false).put("err", String.valueOf(t.getMessage())); } catch (Exception ignored) {}
        }
        return out.toString();
    }

    // ------------------------------------------------------------------ the sign-in, read from TizenTube's storage

    /** the signed-in account's refresh token, or null when nobody is signed in to TizenTube */
    private static String refreshToken(int adbPort, KeyPair key) throws Exception {
        String dump;
        AdbClient adb = AdbClient.connect("127.0.0.1", adbPort, key, "lionhome@tv", null, 4000);
        try {
            dump = adb.shell("run-as " + PKG + " sh -c 'cd \"" + DIR + "\" 2>/dev/null || exit 0; for f in *.ldb *.log; do [ -f \"$f\" ] && { echo \"#F $f\"; base64 \"$f\"; }; done'");
        } finally { adb.close(); }
        return fromDump(dump);
    }
    /** the refresh token from the shell's "#F name" + base64 listing of TizenTube's storage files */
    static String fromDump(String dump) throws Exception {
        Map<String, Object[]> best = new HashMap<>();   // key -> {seq, type, value}
        String name = null; StringBuilder b64 = new StringBuilder();
        for (String line : (dump + "\n#F end").split("\n")) {
            line = line.trim();
            if (line.startsWith("#F ")) {
                if (name != null && b64.length() > 0) {
                    try {
                        byte[] f = Base64.decode(b64.toString(), Base64.DEFAULT);
                        if (name.endsWith(".ldb")) table(f, best); else readLog(f, best);
                    } catch (Exception e) { Log.w(TAG, "tizentube storage: " + name + ": " + e); }
                }
                name = line.substring(3); b64.setLength(0);
            } else if (line.matches("[A-Za-z0-9+/=]+")) b64.append(line);
            else if (line.contains("not debuggable") || line.contains("Unknown package")) throw new Exception(line);
        }
        String ids = value(best, "yt.leanback.default::available-identities"), last = value(best, "yt.leanback.default::last-identity-used");
        if (ids == null) return null;
        JSONObject all = new JSONObject(ids).optJSONObject("data");
        if (all == null || all.length() == 0) return null;
        String pick = null;
        try { pick = new JSONObject(last).getJSONObject("data").getString("effectiveObfuscatedGaiaId"); } catch (Exception ignored) {}
        JSONObject id = pick != null && all.has(pick) ? all.getJSONObject(pick) : all.getJSONObject(all.keys().next());
        String rt = id.getJSONObject("identityCredentials").optString("refreshToken");
        return rt.isEmpty() ? null : rt;
    }

    /** a localStorage value: Chromium keys are "_<origin>\0" + a 1-byte encoding mark + the name; values carry the same mark */
    private static String value(Map<String, Object[]> best, String name) throws Exception {
        Object[] e = best.get("_https://www.youtube.com\0\1" + name);
        if (e == null || (int) e[1] != 1) return null;
        return text((byte[]) e[2]);
    }
    private static String text(byte[] v) throws Exception {
        if (v.length == 0) return "";
        if (v[0] == 1) return new String(v, 1, v.length - 1, "ISO-8859-1");
        if (v[0] == 0) return new String(v, 1, v.length - 1, "UTF-16LE");
        return new String(v, "ISO-8859-1");
    }
    private static void keep(Map<String, Object[]> best, byte[] k, long seq, int type, byte[] v) throws Exception {
        String key = new String(k, "ISO-8859-1");
        Object[] o = best.get(key);
        if (o == null || (long) o[0] < seq) best.put(key, new Object[]{seq, type, v});
    }

    // ------------------------------------------------------------------ a tiny LevelDB reader (tables + write-ahead log)

    private static int pos;
    private static long varint(byte[] b) { long r = 0; int s = 0; while (true) { int c = b[pos++] & 0xff; r |= (long) (c & 0x7f) << s; s += 7; if (c < 0x80) return r; } }

    private static void table(byte[] f, Map<String, Object[]> best) throws Exception {
        pos = f.length - 48;
        varint(f); varint(f);                 // metaindex handle
        int io = (int) varint(f), is = (int) varint(f);
        byte[] index = block(f, io, is);
        for (byte[][] e : entries(index)) {
            byte[] h = e[1];
            int[] p = {0};
            int o = (int) varintAt(h, p), s = (int) varintAt(h, p);
            for (byte[][] kv : entries(block(f, o, s))) {
                byte[] k = kv[0]; if (k.length < 8) continue;
                long tag = 0; for (int i = 7; i >= 0; i--) tag = (tag << 8) | (k[k.length - 8 + i] & 0xff);
                byte[] uk = new byte[k.length - 8]; System.arraycopy(k, 0, uk, 0, uk.length);
                keep(best, uk, tag >>> 8, (int) (tag & 0xff), kv[1]);
            }
        }
    }
    private static long varintAt(byte[] b, int[] p) { long r = 0; int s = 0; while (true) { int c = b[p[0]++] & 0xff; r |= (long) (c & 0x7f) << s; s += 7; if (c < 0x80) return r; } }
    private static byte[] block(byte[] f, int off, int size) throws Exception {
        byte[] raw = new byte[size]; System.arraycopy(f, off, raw, 0, size);
        int type = f[off + size];
        if (type == 0) return raw;
        if (type == 1) return snappy(raw);
        throw new Exception("block compression " + type);
    }
    private static java.util.List<byte[][]> entries(byte[] b) {
        java.util.List<byte[][]> out = new java.util.ArrayList<>();
        int n = (b[b.length - 4] & 0xff) | (b[b.length - 3] & 0xff) << 8 | (b[b.length - 2] & 0xff) << 16 | (b[b.length - 1] & 0xff) << 24;
        int end = b.length - 4 - 4 * n; int[] p = {0}; byte[] key = new byte[0];
        while (p[0] < end) {
            int sh = (int) varintAt(b, p), ns = (int) varintAt(b, p), vl = (int) varintAt(b, p);
            byte[] k = new byte[sh + ns]; System.arraycopy(key, 0, k, 0, sh); System.arraycopy(b, p[0], k, sh, ns); p[0] += ns;
            byte[] v = new byte[vl]; System.arraycopy(b, p[0], v, 0, vl); p[0] += vl;
            key = k; out.add(new byte[][]{k, v});
        }
        return out;
    }
    private static byte[] snappy(byte[] b) {
        int[] p = {0}; int n = (int) varintAt(b, p); byte[] out = new byte[n]; int o = 0;
        while (p[0] < b.length) {
            int t = b[p[0]++] & 0xff, k = t & 3;
            if (k == 0) {
                int l = t >>> 2;
                if (l >= 60) { int nb = l - 59; l = 0; for (int i = 0; i < nb; i++) l |= (b[p[0]++] & 0xff) << (8 * i); }
                l += 1; System.arraycopy(b, p[0], out, o, l); p[0] += l; o += l; continue;
            }
            int l, off;
            if (k == 1) { l = ((t >>> 2) & 7) + 4; off = ((t >>> 5) << 8) | (b[p[0]++] & 0xff); }
            else if (k == 2) { l = (t >>> 2) + 1; off = (b[p[0]] & 0xff) | (b[p[0] + 1] & 0xff) << 8; p[0] += 2; }
            else { l = (t >>> 2) + 1; off = (b[p[0]] & 0xff) | (b[p[0] + 1] & 0xff) << 8 | (b[p[0] + 2] & 0xff) << 16 | (b[p[0] + 3] & 0xff) << 24; p[0] += 4; }
            for (int i = 0; i < l; i++) { out[o] = out[o - off]; o++; }
        }
        return out;
    }
    private static void readLog(byte[] f, Map<String, Object[]> best) throws Exception {
        ByteArrayOutputStream rec = new ByteArrayOutputStream();
        for (int base = 0; base < f.length; base += 32768) {
            int i = base, lim = Math.min(f.length, base + 32768);
            while (i + 7 <= lim) {
                int len = (f[i + 4] & 0xff) | (f[i + 5] & 0xff) << 8, type = f[i + 6];
                if (type == 0 && len == 0) break;
                if (i + 7 + len > lim) break;
                rec.write(f, i + 7, len); i += 7 + len;
                if (type == 1 || type == 4) { batch(rec.toByteArray(), best); rec.reset(); }
            }
        }
    }
    private static void batch(byte[] r, Map<String, Object[]> best) throws Exception {
        if (r.length < 12) return;
        long seq = 0; for (int i = 7; i >= 0; i--) seq = (seq << 8) | (r[i] & 0xff);
        int cnt = (r[8] & 0xff) | (r[9] & 0xff) << 8 | (r[10] & 0xff) << 16 | (r[11] & 0xff) << 24;
        int[] p = {12};
        for (int n = 0; n < cnt && p[0] < r.length; n++) {
            int t = r[p[0]++]; int kl = (int) varintAt(r, p);
            byte[] k = new byte[kl]; System.arraycopy(r, p[0], k, 0, kl); p[0] += kl;
            byte[] v = new byte[0];
            if (t == 1) { int vl = (int) varintAt(r, p); v = new byte[vl]; System.arraycopy(r, p[0], v, 0, vl); p[0] += vl; }
            keep(best, k, seq + n, t, v);
        }
    }

    // ------------------------------------------------------------------ YouTube

    static String accessToken(String rt) throws Exception {
        if (rt.equals(tokenFor) && System.currentTimeMillis() < tokenUntil) return token;
        String body = "client_id=" + URLEncoder.encode(CID, "UTF-8") + "&client_secret=" + CSEC
                + "&refresh_token=" + URLEncoder.encode(rt, "UTF-8") + "&grant_type=refresh_token";
        HttpURLConnection c = (HttpURLConnection) new URL("https://oauth2.googleapis.com/token").openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.getOutputStream().write(body.getBytes("UTF-8"));
        if (c.getResponseCode() != 200) { Log.w(TAG, "tizentube token: http " + c.getResponseCode()); return null; }
        JSONObject j = new JSONObject(read(c.getInputStream()));
        token = j.getString("access_token"); tokenFor = rt;
        tokenUntil = System.currentTimeMillis() + Math.max(60, j.optLong("expires_in", 3600) - 300) * 1000L;
        return token;
    }

    /** the TV page's current client version (once a day); the last known one when the page can't be read */
    static void clientVersion() {
        if (System.currentTimeMillis() - verAt < 864e5) return;
        verAt = System.currentTimeMillis();
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://www.youtube.com/tv").openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setRequestProperty("User-Agent", UA);
            Matcher m = Pattern.compile("\"INNERTUBE_CLIENT_VERSION\":\"([0-9.]+)\"").matcher(read(c.getInputStream()));
            if (m.find()) ver = m.group(1);
        } catch (Exception e) { Log.w(TAG, "tizentube version: " + e); }
    }

    static JSONObject browse(String at, String id) throws Exception {
        JSONObject body = new JSONObject().put("browseId", id).put("context", new JSONObject().put("client",
                new JSONObject().put("clientName", "TVHTML5").put("clientVersion", ver).put("hl", "en")));
        HttpURLConnection c = (HttpURLConnection) new URL("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false").openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(20000); c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Authorization", "Bearer " + at);
        c.setRequestProperty("User-Agent", UA);
        c.getOutputStream().write(body.toString().getBytes("UTF-8"));
        int code = c.getResponseCode();
        if (code == 401) tokenUntil = 0;
        if (code != 200) throw new Exception(id + ": http " + code);
        return new JSONObject(read(c.getInputStream()));
    }

    /** every video tile on the page, in order: {id, title, ch, desc, len, live, pct, start, shelf} (ads and Shorts left out) */
    static JSONArray tiles(JSONObject page, boolean history) throws Exception {
        JSONArray out = new JSONArray();
        walk(page, "", out, new java.util.HashSet<>());
        return out;
    }
    private static void walk(Object x, String shelf, JSONArray out, java.util.Set<String> seen) throws Exception {
        if (x instanceof JSONArray) { JSONArray a = (JSONArray) x; for (int i = 0; i < a.length(); i++) walk(a.get(i), shelf, out, seen); return; }
        if (!(x instanceof JSONObject)) return;
        JSONObject o = (JSONObject) x;
        if (o.has("shelfRenderer")) {
            JSONObject s = o.getJSONObject("shelfRenderer");
            String t = texts(s.optJSONObject("headerRenderer"));
            walk(s, t.isEmpty() ? shelf : t.split(" • ")[0], out, seen);
            return;
        }
        if (o.has("tileRenderer")) { tile(o.getJSONObject("tileRenderer"), shelf, out, seen); return; }
        for (Iterator<String> it = o.keys(); it.hasNext(); ) walk(o.get(it.next()), shelf, out, seen);
    }
    private static void tile(JSONObject t, String shelf, JSONArray out, java.util.Set<String> seen) throws Exception {
        JSONObject cmd = t.optJSONObject("onSelectCommand"), we = cmd == null ? null : cmd.optJSONObject("watchEndpoint");
        if (we == null || t.toString().contains("adBadgeViewModel")) return;       // ads, Shorts, channels, playlists
        String id = we.optString("videoId");
        if (id.length() != 11 || !seen.add(id)) return;
        JSONObject md = t.optJSONObject("metadata"), tm = md == null ? null : md.optJSONObject("tileMetadataRenderer");
        if (tm == null) return;
        JSONObject v = new JSONObject().put("id", id).put("title", texts(tm.optJSONObject("title"))).put("shelf", shelf);
        JSONArray lines = tm.optJSONArray("lines");
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (lines != null) for (int i = 0; i < lines.length(); i++) {
            JSONObject lr = lines.getJSONObject(i).optJSONObject("lineRenderer"); if (lr == null) continue;
            JSONArray its = lr.optJSONArray("items"); if (its == null) continue;
            for (int k = 0; k < its.length(); k++) {
                JSONObject li = its.getJSONObject(k).optJSONObject("lineItemRenderer"); if (li == null) continue;
                String s = texts(li.optJSONObject("text")).trim();
                if (!s.isEmpty() && !s.equals("•")) parts.add(s);
            }
        }
        v.put("ch", parts.isEmpty() ? "" : parts.get(0)).put("desc", String.join(" • ", parts));
        JSONObject hd = t.optJSONObject("header"), th = hd == null ? null : hd.optJSONObject("tileHeaderRenderer");
        JSONArray ov = th == null ? null : th.optJSONArray("thumbnailOverlays");
        if (ov != null) for (int i = 0; i < ov.length(); i++) {
            JSONObject a = ov.getJSONObject(i);
            JSONObject ts = a.optJSONObject("thumbnailOverlayTimeStatusRenderer"), rp = a.optJSONObject("thumbnailOverlayResumePlaybackRenderer");
            if (ts != null) { v.put("len", texts(ts.optJSONObject("text"))); if ("LIVE".equals(ts.optString("style"))) v.put("live", true); }
            if (rp != null) v.put("pct", rp.optInt("percentDurationWatched"));
        }
        if (we.has("startTimeSeconds")) v.put("start", we.optInt("startTimeSeconds"));
        out.put(v);
    }
    /** a YouTube text object: simpleText, or its runs joined */
    private static String texts(JSONObject o) {
        if (o == null) return "";
        if (o.has("simpleText")) return o.optString("simpleText");
        JSONArray r = o.optJSONArray("runs");
        if (r != null) { StringBuilder b = new StringBuilder(); for (int i = 0; i < r.length(); i++) b.append(r.optJSONObject(i) == null ? "" : r.optJSONObject(i).optString("text")); return b.toString(); }
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {   // a header wraps its title one level down
            Object v = o.opt(it.next());
            if (v instanceof JSONObject) { String s = texts((JSONObject) v); if (!s.isEmpty()) return s; }
        }
        return "";
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }
}
