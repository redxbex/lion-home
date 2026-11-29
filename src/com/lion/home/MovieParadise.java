package com.lion.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The viewer's own Movie Paradise library (movieparadise.app), read-only, for Ask Lion's taste.
 * Pref "mpToken" = a personal token (mp_pat_…, library:read) pasted on the phone page; it is sent only to Movie Paradise
 * and never logged. Once a day (the free plan allows 20 "full reads" a day; this uses 5) Lion reads ratings, history,
 * watched shows and the watchlist, and keeps a slim copy in pref "mpTaste":
 * {at, user, rated:[{id,n,y,t,r}], watched:[{id,n,y,t,p}], wl:[{id,n,y,t}]} (ids are IMDb ids; titles without one are left out).
 */
final class MovieParadise {
    private static final String TAG = "LionHome", BASE = "https://platform.movieparadise.app";
    private static volatile boolean busy = false;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("lion", Context.MODE_PRIVATE); }
    static String token(Context c) { return prefs(c).getString("mpToken", "").trim(); }

    /** {code, body} for one GET; code -1 when the network failed */
    private static Object[] get(String tok, String path) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(BASE + path).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(30000);
            c.setRequestProperty("Authorization", "Bearer " + tok);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "LionHome");
            int code = c.getResponseCode();
            String fr = c.getHeaderField("X-FullReads-Remaining");
            if (fr != null && !path.contains("cursor=")) Log.i(TAG, "movieparadise " + path.replaceAll("\\?.*", "") + " -> " + code + ", full reads left today " + fr);
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Object[]{code, in == null ? "" : read(in)};
        } catch (Throwable t) {
            Log.w(TAG, "movieparadise " + path.replaceAll("\\?.*", "") + ": " + t);
            return new Object[]{-1, ""};
        } finally { if (c != null) c.disconnect(); }
    }

    /** after a token is saved on the phone: {ok, user, expires} or {ok:false, error} */
    static JSONObject test(Context ctx) {
        JSONObject o = new JSONObject();
        try {
            String tok = token(ctx);
            if (tok.isEmpty()) return o.put("ok", false).put("error", "No token");
            Object[] r = get(tok, "/v1/me");
            int code = (Integer) r[0];
            if (code == 401) return o.put("ok", false).put("error", "Movie Paradise refused the token (wrong, expired or revoked)");
            if (code != 200) return o.put("ok", false).put("error", code == -1 ? "No connection to Movie Paradise" : "Movie Paradise error " + code);
            JSONObject me = new JSONObject((String) r[1]), cr = me.optJSONObject("credential");
            o.put("ok", true).put("user", me.optString("username")).put("expires", cr == null ? "" : cr.optString("expires_at"));
            prefs(ctx).edit().putString("mpUser", me.optString("username")).apply();
            new Thread(() -> sync(ctx, true)).start();
            return o;
        } catch (Throwable t) { try { o.put("ok", false).put("error", "Unexpected answer from Movie Paradise"); } catch (Exception ignored) {} return o; }
    }

    /** reads the library when the copy is older than 20 h (force: now); quiet when there is no token */
    static void sync(Context ctx, boolean force) {
        String tok = token(ctx);
        SharedPreferences p = prefs(ctx);
        if (tok.isEmpty() || busy) return;
        if (!force && System.currentTimeMillis() - p.getLong("mpAt", 0) < 20 * 3600_000L) return;
        busy = true;
        try {
            long t0 = System.currentTimeMillis();
            Map<String, JSONObject> rated = new LinkedHashMap<>(), watched = new LinkedHashMap<>(), wl = new LinkedHashMap<>();
            for (String kind : new String[]{"movies", "shows"})
                for (JSONObject it : all(tok, "/v1/sync/ratings/" + kind)) {
                    JSONObject m = slim(it); if (m == null || !it.has("rating")) continue;
                    m.put("r", it.optDouble("rating")); rated.put(m.getString("id"), m);
                }
            for (JSONObject it : all(tok, "/v1/sync/history?type=movies")) {      // each rewatch is its own play
                JSONObject m = slim(it); if (m == null) continue;
                JSONObject w = watched.get(m.getString("id"));
                if (w == null) { m.put("p", 1); watched.put(m.getString("id"), m); } else w.put("p", w.optInt("p") + 1);
            }
            for (JSONObject it : all(tok, "/v1/sync/watched/shows")) {
                JSONObject m = slim(it); if (m == null || watched.containsKey(m.getString("id"))) continue;
                m.put("p", Math.max(1, it.optInt("plays", 1))); watched.put(m.getString("id"), m);
            }
            for (JSONObject it : all(tok, "/v1/sync/watchlist")) { JSONObject m = slim(it); if (m != null) wl.put(m.getString("id"), m); }
            JSONObject out = new JSONObject().put("at", System.currentTimeMillis()).put("user", p.getString("mpUser", ""))
                    .put("rated", cap(rated, 500)).put("watched", cap(watched, 600)).put("wl", cap(wl, 150));
            p.edit().putString("mpTaste", out.toString()).putLong("mpAt", System.currentTimeMillis()).putString("mpErr", "").apply();
            Log.i(TAG, "movieparadise: " + rated.size() + " rated, " + watched.size() + " watched, " + wl.size() + " on the watchlist in " + (System.currentTimeMillis() - t0) + " ms");
        } catch (Throwable t) {          // a failed read keeps the old copy
            Log.w(TAG, "movieparadise sync: " + t.getMessage());
            p.edit().putString("mpErr", String.valueOf(t.getMessage())).apply();
        } finally { busy = false; }
    }

    /** every page of one collection (limit 500, cursor = next_cursor), at most 20 pages */
    private static java.util.List<JSONObject> all(String tok, String path) throws Exception {
        java.util.List<JSONObject> out = new java.util.ArrayList<>();
        String cursor = null; boolean withLimit = true;
        for (int page = 0; page < 20; page++) {
            String q = path + (path.contains("?") ? "&" : "?") + (withLimit ? "limit=500" : "") + (cursor == null ? "" : (withLimit ? "&" : "") + "cursor=" + URLEncoder.encode(cursor, "UTF-8"));
            Object[] r = get(tok, q.replace("?&", "?").replaceAll("[?&]$", ""));
            int code = (Integer) r[0];
            if (code == 400 && withLimit && page == 0) { withLimit = false; page--; continue; }   // this list takes no limit
            if (code == 401) throw new Exception("token refused (expired or revoked)");
            if (code == 429) throw new Exception("over Movie Paradise's limit for now");
            if (code != 200) throw new Exception(path.replaceAll("\\?.*", "") + ": http " + code);
            Object j = new org.json.JSONTokener((String) r[1]).nextValue();
            JSONArray items = j instanceof JSONArray ? (JSONArray) j : ((JSONObject) j).optJSONArray("items");
            if (items != null) for (int i = 0; i < items.length(); i++) if (items.optJSONObject(i) != null) out.add(items.getJSONObject(i));
            if (!(j instanceof JSONObject)) break;
            JSONObject o = (JSONObject) j;
            cursor = o.isNull("next_cursor") ? null : o.optString("next_cursor", null);
            if (cursor == null || cursor.isEmpty() || o.optBoolean("complete", false)) break;
        }
        return out;
    }

    /** {id, n, y, t} from an item that carries its title as media / movie / show; null without an IMDb id */
    private static JSONObject slim(JSONObject it) throws Exception {
        JSONObject m = it.optJSONObject("media"); String t = m == null ? "" : m.optString("type");
        if (m == null && it.optJSONObject("movie") != null) { m = it.getJSONObject("movie"); t = "movie"; }
        if (m == null && it.optJSONObject("show") != null) { m = it.getJSONObject("show"); t = "show"; }
        if (m == null) return null;
        JSONObject ids = m.optJSONObject("ids");
        String imdb = ids == null || ids.isNull("imdb") ? "" : ids.optString("imdb");
        if (!imdb.startsWith("tt")) return null;
        return new JSONObject().put("id", imdb).put("n", m.optString("title")).put("y", m.optInt("year", 0)).put("t", "show".equals(t) ? "series" : "movie");
    }
    private static JSONArray cap(Map<String, JSONObject> m, int n) { JSONArray a = new JSONArray(); for (JSONObject x : m.values()) { if (a.length() >= n) break; a.put(x); } return a; }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }
}
