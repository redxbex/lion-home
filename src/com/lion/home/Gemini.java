package com.lion.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * The AI concierge's line to Google Gemini (Generative Language API), plain HTTPS.
 * The key is pref "aiKey" (set on the phone page, shared with the other TVs); it is sent only to Google.
 * The model is picked from the key's own model list (the newest stable "flash" model) and remembered for a day.
 * Pref "aiMode" = "smart" puts the key's Pro models first (better answers, slower, tighter free limits); a busy or
 * refused Pro hands over to Flash, so Smart never answers worse than Fast.
 */
final class Gemini {
    static final String TAG = "LionHome";
    static final String BASE = "https://generativelanguage.googleapis.com/v1beta/";

    /** models that were busy or slow lately: skipped until then */
    private static final java.util.Map<String, Long> busyUntil = new java.util.concurrent.ConcurrentHashMap<>();
    /** why Smart's last Pro try failed: "limit" (429: the key's Pro quota), "none" (404: no Pro for this key), "busy" (slow / 5xx) */
    private static volatile String proWhy = "";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("lion", Context.MODE_PRIVATE); }
    static String key(Context c) { return prefs(c).getString("aiKey", "").trim(); }
    static boolean has(Context c) { return !key(c).isEmpty(); }
    static boolean smart(Context c) { return "smart".equals(prefs(c).getString("aiMode", "")); }
    static boolean isPro(String m) { return m.contains("-pro"); }

    /** {code, body} for one request; code -1 when the network failed */
    static Object[] http(String key, String method, String path, String body, int timeoutMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(BASE + path).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(timeoutMs);
            c.setRequestMethod(method);
            c.setRequestProperty("x-goog-api-key", key);
            c.setRequestProperty("Accept", "application/json");
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Object[]{code, in == null ? "" : AlertService.read(in)};
        } catch (java.net.SocketTimeoutException t) {
            Log.w(TAG, "gemini " + path + ": timed out");
            return new Object[]{-2, "timeout"};
        } catch (Throwable t) {
            Log.w(TAG, "gemini " + path + ": " + t);
            return new Object[]{-1, String.valueOf(t.getMessage())};
        } finally { if (c != null) c.disconnect(); }
    }

    /** a short, readable reason for a failed request */
    static String why(Object[] r) {
        int code = (Integer) r[0];
        String msg = "";
        try { msg = new JSONObject((String) r[1]).optJSONObject("error").optString("message"); } catch (Throwable ignored) {}
        if (code == -2) return "Gemini took too long to answer, try again";
        if (code == -1) return "No connection to Google";
        if (code == 400 && msg.toLowerCase().contains("api key")) return "Google says the key isn't valid";
        if (code == 401 || code == 403) return "Google refused the key" + (msg.isEmpty() ? "" : ": " + msg);
        if (code == 429) return "The key has reached Google's free limit for now, try again later";
        return "Gemini error " + code + (msg.isEmpty() ? "" : ": " + msg);
    }

    /** version number in a model name, for sorting: gemini-2.5-flash -> 2.5 */
    private static double ver(String n) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("gemini-(\\d+(?:\\.\\d+)?)").matcher(n);
        return m.find() ? Double.parseDouble(m.group(1)) : 0;
    }

    /** the models this key can use, best first: stable Flash (newest first), then preview Flash, then Flash-Lite. {list, error} */
    static Object[] models(String key) {
        Object[] r = http(key, "GET", "models?pageSize=1000", null, 20000);
        if ((Integer) r[0] != 200) return new Object[]{null, why(r)};
        java.util.List<String> st = new java.util.ArrayList<>(), pre = new java.util.ArrayList<>(), lite = new java.util.ArrayList<>(),
                pro = new java.util.ArrayList<>(), proPre = new java.util.ArrayList<>();
        try {
            JSONArray ms = new JSONObject((String) r[1]).optJSONArray("models");
            for (int i = 0; ms != null && i < ms.length(); i++) {
                JSONObject m = ms.getJSONObject(i);
                String n = m.optString("name").replace("models/", "");
                JSONArray meth = m.optJSONArray("supportedGenerationMethods");
                if (meth == null || !meth.toString().contains("generateContent")) continue;
                if (n.matches("gemini-[0-9.]+-flash")) st.add(n);
                else if (n.matches("gemini-[0-9.]+-flash-preview[-0-9a-z]*") && !n.contains("tts")) pre.add(n);
                else if (n.matches("gemini-[0-9.]+-flash-lite")) lite.add(n);      // no image / tts / live variants
                else if (n.matches("gemini-[0-9.]+-pro")) pro.add(n);
                else if (n.matches("gemini-[0-9.]+-pro-preview[-0-9a-z]*") && !n.contains("tts") && !n.contains("image") && !n.contains("customtools")) proPre.add(n);
            }
        } catch (Throwable t) { return new Object[]{null, "Unexpected answer from Google"}; }
        java.util.Comparator<String> newest = (x, y) -> Double.compare(ver(y), ver(x));
        st.sort(newest); pre.sort(newest); lite.sort(newest); pro.sort(newest); proPre.sort(newest);
        java.util.List<String> all = new java.util.ArrayList<>(st); all.addAll(pre); all.addAll(lite);
        java.util.List<String> pros = new java.util.ArrayList<>(pro); pros.addAll(proPre);
        Log.i(TAG, "gemini models for this key: " + all + " pro: " + pros);
        return all.isEmpty() ? new Object[]{null, "This key can't use a Gemini Flash model"} : new Object[]{all, null, pros};
    }

    /** the order to try: the model that answered last, then the rest of the key's list (refreshed daily) */
    static java.util.List<String> order(Context c) {
        SharedPreferences p = prefs(c);
        String k = key(c), list = p.getString("aiModels", "");
        if (list.isEmpty() || !k.equals(p.getString("aiModelKey", "")) || System.currentTimeMillis() - p.getLong("aiModelAt", 0) > 86_400_000L
                || (smart(c) && !p.contains("aiPro"))) {      // lists saved before 1.51 have no Pro models yet
            Object[] r = models(k);
            if (r[0] != null) {
                @SuppressWarnings("unchecked") java.util.List<String> l = (java.util.List<String>) r[0];
                list = android.text.TextUtils.join(",", l);
                @SuppressWarnings("unchecked") java.util.List<String> pl = (java.util.List<String>) r[2];
                p.edit().putString("aiModels", list).putString("aiPro", android.text.TextUtils.join(",", pl))
                        .putString("aiModelKey", k).putLong("aiModelAt", System.currentTimeMillis()).apply();
            }
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        String good = p.getString("aiModel", "");
        // Smart: the Pro models first (newest stable, then previews); Flash stays behind them as the fallback
        if (smart(c)) for (String m : p.getString("aiPro", "").split(",")) if (!m.isEmpty() && !m.contains("customtools")) out.add(m);
        // the last model that answered goes first, unless it's a Lite one (fast but weak: only when the others are busy)
        String dead = "," + p.getString("aiDead", "") + ",";
        if (!good.isEmpty() && !good.contains("lite") && !out.contains(good) && ("," + list + ",").contains("," + good + ",")) out.add(good);
        // models Google has retired for this key (404) are never tried again
        out.removeIf(m -> dead.contains("," + m + ","));
        for (String m : list.split(",")) if (!m.isEmpty() && !out.contains(m) && !dead.contains("," + m + ",")) out.add(m);
        if (out.isEmpty()) out.add("gemini-flash-latest");   // Google's alias for the current Flash
        // the ones that were busy in the last minutes go to the back
        long now = System.currentTimeMillis();
        java.util.List<String> ok = new java.util.ArrayList<>(), later = new java.util.ArrayList<>();
        for (String m : out) (busyUntil.getOrDefault(m, 0L) > now ? later : ok).add(m);
        ok.addAll(later);
        return ok;
    }

    /** one generateContent turn: {ok:true, data:{...}} or {ok:false, error:"..."}. A busy or slow model hands over to the next one. */
    static JSONObject generate(Context c, String body) {
        JSONObject out = new JSONObject();
        try {
            String k = key(c);
            if (k.isEmpty()) return out.put("ok", false).put("error", "No Gemini key yet: add one on the phone page");
            java.util.List<String> ms = order(c);
            Object[] r = null; String m = null;
            long start = System.currentTimeMillis();
            boolean busy = false;   // some model was busy/slow: a later failure is "busy", not that model's own error
            // Hedged: the first model gets a head start (6 s, Pro 12 s); if it hasn't answered by then, or it refuses, the next one
            // starts too, and the first good answer wins. A Google hiccup no longer means waiting out 15 s per model in a row.
            java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newCachedThreadPool();
            java.util.concurrent.CompletionService<Object[]> cs = new java.util.concurrent.ExecutorCompletionService<>(ex);
            int next = 0, running = 0;
            String lastStarted = null;
            try {
                while (true) {
                    long left = 40_000 - (System.currentTimeMillis() - start);          // the viewer is waiting: ~40 s in all
                    if (running == 0) {
                        if (next >= ms.size() || left <= 0) break;
                        lastStarted = ms.get(next++); cs.submit(call(k, body, lastStarted)); running++;
                        continue;
                    }
                    long head = next < ms.size() ? (isPro(lastStarted) ? 12_000 : 6_000) : left;
                    java.util.concurrent.Future<Object[]> f = cs.poll(Math.max(1, Math.min(head, left)), java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (f == null) {                                                     // slow: start the next one alongside
                        if (left <= 0 || next >= ms.size()) break;
                        lastStarted = ms.get(next++); cs.submit(call(k, body, lastStarted)); running++;
                        Log.i(TAG, "gemini slow, also asking " + lastStarted);
                        continue;
                    }
                    running--;
                    Object[] res = f.get(); String fm = (String) res[0]; Object[] fr = (Object[]) res[1];
                    int code = (Integer) fr[0];
                    if (code == 200) { m = fm; r = fr; break; }
                    if (r == null || (Integer) r[0] != 200) { m = fm; r = fr; }          // remember the latest failure for the message
                    if (!(code == -2 || code == 404 || code == 429 || code >= 500)) { if (running == 0) break; continue; }   // a real error (bad key/request)
                    if (code == 404) {   // retired ("no longer available") or unknown: drop it for good
                        SharedPreferences p = prefs(c); String d = p.getString("aiDead", "");
                        if (!("," + d + ",").contains("," + fm + ",")) p.edit().putString("aiDead", d.isEmpty() ? fm : d + "," + fm).apply();
                        Log.i(TAG, "gemini " + fm + " retired, not used again");
                    } else { busyUntil.put(fm, System.currentTimeMillis() + (isPro(fm) && code == 429 ? 30 : 10) * 60_000L); busy = true; }   // Pro's free quota: wait longer
                    if (isPro(fm)) proWhy = code == 429 ? "limit" : code == 404 ? (proWhy.equals("limit") ? "limit" : "none") : "busy";
                    if (next < ms.size() && (System.currentTimeMillis() - start) < 40_000) { lastStarted = ms.get(next++); cs.submit(call(k, body, lastStarted)); running++; }   // refused: next one now
                    else if (running == 0) break;
                }
            } finally { ex.shutdownNow(); }
            if (r != null && (Integer) r[0] == 200) {
                if (!isPro(m) && !m.equals(prefs(c).getString("aiModel", ""))) prefs(c).edit().putString("aiModel", m).apply();   // the Flash to start with
                prefs(c).edit().putString("aiLast", m).apply();      // what answered last (shown in Settings)
            }
            Log.i(TAG, "gemini step: " + (r != null && (Integer) r[0] == 200 ? m : "no answer") + " in " + (System.currentTimeMillis() - start) + " ms");
            if (r == null) return out.put("ok", false).put("error", ms.isEmpty() ? "No Gemini model available for this key" : "Gemini is busy right now. Try again in a minute.");   // all still thinking at the deadline
            if ((Integer) r[0] != 200) {
                int code = (Integer) r[0];
                String e = busy && (code == 404 || code == -2 || code >= 500) ? "Gemini is busy right now. Try again in a minute." : why(r);
                return out.put("ok", false).put("error", e);
            }
            if (isPro(m)) proWhy = "";
            else if (smart(c)) out.put("pro", proWhy.isEmpty() ? (prefs(c).getString("aiPro", "").isEmpty() ? "none" : "busy") : proWhy);   // Smart, but Flash answered
            return out.put("ok", true).put("model", m).put("data", new JSONObject((String) r[1]));
        } catch (Throwable t) {
            try { out.put("ok", false).put("error", "Gemini: " + t.getMessage()); } catch (Throwable ignored) {}
            return out;
        }
    }

    /** one model's request (with its log line), for the hedged loop: returns {model, {code, body}} */
    private static java.util.concurrent.Callable<Object[]> call(String k, String body, String m) {
        return () -> {
            long t0 = System.currentTimeMillis();
            Object[] r = http(k, "POST", "models/" + m + ":generateContent", fast(body, m, false), isPro(m) ? 30000 : 15000);   // Pro thinks longer
            if ((Integer) r[0] == 400 && String.valueOf(r[1]).toLowerCase().contains("think"))      // this model doesn't take the thinking setting
                r = http(k, "POST", "models/" + m + ":generateContent", body, 30000);
            String usage = "";
            try { JSONObject u = new JSONObject((String) r[1]).optJSONObject("usageMetadata"); if (u != null) usage = " in=" + u.optInt("promptTokenCount") + " think=" + u.optInt("thoughtsTokenCount") + " out=" + u.optInt("candidatesTokenCount"); } catch (Throwable ignored) {}
            Log.i(TAG, "gemini " + m + " " + r[0] + " " + (System.currentTimeMillis() - t0) + " ms" + usage);
            return new Object[]{m, r};
        };
    }

    /** little thinking (deep = Smart on Flash: high level / 4096 budget): the concierge's steps are simple and the viewer is waiting (Gemini 3: thinkingLevel, 2.5: a small budget) */
    static String fast(String body, String model, boolean deep) {
        try {
            JSONObject b = new JSONObject(body);
            JSONObject g = b.optJSONObject("generationConfig"); if (g == null) { g = new JSONObject(); b.put("generationConfig", g); }
            JSONObject t = new JSONObject();
            if (ver(model) >= 3) t.put("thinkingLevel", deep ? "high" : "low"); else t.put("thinkingBudget", deep ? 4096 : 512);
            g.put("thinkingConfig", t);
            return b.toString();
        } catch (Throwable e) { return body; }
    }

    /** for the phone page after a key is saved: {ok, model} or {ok:false, error} */
    static JSONObject test(Context c) {
        JSONObject o = new JSONObject();
        try {
            String k = key(c);
            if (k.isEmpty()) return o.put("ok", false).put("error", "No key");
            Object[] r = models(k);
            if (r[0] == null) return o.put("ok", false).put("error", r[1]);
            @SuppressWarnings("unchecked") java.util.List<String> l = (java.util.List<String>) r[0];
            @SuppressWarnings("unchecked") java.util.List<String> pl = (java.util.List<String>) r[2];
            prefs(c).edit().putString("aiModels", android.text.TextUtils.join(",", l)).putString("aiPro", android.text.TextUtils.join(",", pl))
                    .putString("aiModel", l.get(0)).putString("aiModelKey", k).putLong("aiModelAt", System.currentTimeMillis()).apply();
            return o.put("ok", true).put("model", l.get(0));
        } catch (Throwable t) { return o; }
    }
}
