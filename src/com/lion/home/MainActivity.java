package com.lion.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.net.URL;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Lion Home: a tiny TV launcher. The UI is an HTML page in assets/ rendered in a WebView;
 * this activity handles the remote, launches apps and reads Nuvio RS's Watch Next rows.
 */
public class MainActivity extends Activity {
    private static final String TAG = "LionHome";
    static final boolean DEBUG_ROWS = false;
    static final boolean DEBUG_WEB = false;  // chrome://inspect over adb, for testing only
    static final String NUVIO_RS = "com.nuvioreshaped.tv", NUVIO_APP = "com.nuvio.app";   // Nuvio RS and the official Nuvio: same code, same activity
    /** which Nuvio this TV uses: the one in the dock, else the one installed (RS first) */
    String nuvio() {
        String dock = "," + getSharedPreferences("lion", MODE_PRIVATE).getString("dock", "") + ",";
        for (String p : new String[]{ NUVIO_RS, NUVIO_APP }) if (dock.contains("," + p + ",")) return p;
        return isInstalled(NUVIO_RS) || !isInstalled(NUVIO_APP) ? NUVIO_RS : NUVIO_APP;
    }
    static final String TV_SETTINGS = "com.android.tv.settings";
    /** Highlightly football API (free plan: 100 requests a day). Override with pref "hlKey". */
    static final String HL_BASE = "https://soccer.highlightly.net/";

    /** A Highlightly answer: HTTP code, requests left today (across the keys still to use), body. */
    static final class HlResult { int code; String rem = ""; String body = ""; }

    /**
     * One Highlightly request with a backup key: the main key (pref hlKey, pasted on the phone page; a private build may
     * carry one in keys.properties) until it runs out of requests, then pref hlKey2. No key at all: answered at once
     * with code 0 (ESPN is the main football source; Highlightly is its fallback). Back to the main key each new (UTC) day, when the free plans' counts reset.
     */
    static HlResult hlRequest(android.content.Context ctx, String path, int readTimeout) {
        android.content.SharedPreferences p = ctx.getSharedPreferences("lion", MODE_PRIVATE);
        String k1 = p.getString("hlKey", "").trim(); if (k1.isEmpty()) k1 = HL_KEY;
        String k2 = p.getString("hlKey2", "").trim();
        if (k1.isEmpty()) { k1 = k2; k2 = ""; }
        if (k1.isEmpty()) { HlResult none = new HlResult(); none.code = 0; none.body = "no Highlightly key"; return none; }
        String[] keys = k2.isEmpty() || k2.equals(k1) ? new String[]{k1} : new String[]{k1, k2};
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        String day = f.format(new java.util.Date());
        int idx = day.equals(p.getString("hlKeyDay", "")) ? Math.min(p.getInt("hlKeyIdx", 0), keys.length - 1) : 0;
        HlResult r = new HlResult(); int used = idx;
        while (true) {
            used = idx;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(HL_BASE + path).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(readTimeout);
                c.setRequestProperty("x-rapidapi-key", keys[idx]);
                c.setRequestProperty("Accept", "application/json");
                r.code = c.getResponseCode();
                String rm = c.getHeaderField("x-ratelimit-requests-remaining"); r.rem = rm == null ? "" : rm.trim();
                InputStream in = r.code < 400 ? c.getInputStream() : c.getErrorStream();
                r.body = in == null ? "" : AlertService.read(in);
                c.disconnect();
            } catch (Throwable t) { Log.w(TAG, "hlRequest " + path, t); r.code = 0; r.rem = ""; r.body = String.valueOf(t.getMessage()); break; }
            boolean spent = r.code == 429 || "0".equals(r.rem);
            if (spent && idx < keys.length - 1) {
                idx++; Log.i(TAG, "Highlightly key " + used + " ran out of requests: switching to the backup key");
                if (r.code == 429) continue;   // this one wasn't answered: ask again with the backup key
            }
            break;
        }
        p.edit().putInt("hlKeyIdx", idx).putString("hlKeyDay", day).apply();
        if (!r.rem.isEmpty()) try {
            int left = Integer.parseInt(r.rem) + 100 * (keys.length - 1 - used);   // each unused key is another free plan
            r.rem = String.valueOf(left);
            p.edit().putInt("hlRem", left).putString("hlRemDay", new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date())).apply();
        } catch (Exception ignored) {}
        return r;
    }
    /**
     * ESPN's open football data (no key, no daily cap known): the main source since v1.61. FotMob, used before, asks for a human check
     * since December 2026. Highlightly is the fallback, and the only source for the leagues ESPN lacks (Botola Pro).
     * The answers are big (a Saturday is 2 MB), so they are read as a stream and only the fields named in keep are kept.
     */
    static final class EsResult { int code; Object json; String err = ""; }
    static EsResult esRequest(String path, java.util.Set<String> keep, int readTimeout) {
        EsResult r = new EsResult();
        try {
            String base = path.startsWith("common/") ? "https://site.web.api.espn.com/apis/" : "https://site.api.espn.com/apis/";
            HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(readTimeout);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android; TV)");
            c.setRequestProperty("Accept", "application/json");
            r.code = c.getResponseCode();
            if (r.code == 200) try (android.util.JsonReader j = new android.util.JsonReader(new java.io.InputStreamReader(new java.io.BufferedInputStream(c.getInputStream(), 32768), "UTF-8"))) { r.json = pick(j, keep); }
            c.disconnect();
        } catch (Throwable t) { Log.w(TAG, "esRequest " + path, t); r.code = 0; r.json = null; r.err = String.valueOf(t.getMessage()); }
        return r;
    }
    private static Object pick(android.util.JsonReader j, java.util.Set<String> keep) throws Exception {
        switch (j.peek()) {
            case BEGIN_OBJECT: {
                JSONObject o = new JSONObject(); j.beginObject();
                while (j.hasNext()) { String k = j.nextName(); if (keep.contains(k)) o.put(k, pick(j, keep)); else j.skipValue(); }
                j.endObject(); return o; }
            case BEGIN_ARRAY: {
                JSONArray a = new JSONArray(); j.beginArray(); while (j.hasNext()) a.put(pick(j, keep)); j.endArray(); return a; }
            case BOOLEAN: return j.nextBoolean();
            case NUMBER: { double d = j.nextDouble(); if (d == Math.rint(d) && Math.abs(d) < 1e15) return (long) d; return d; }
            case NULL: j.nextNull(); return JSONObject.NULL;
            default: return j.nextString();
        }
    }
    private static final java.util.Set<String> ES_DAY = new java.util.HashSet<>(java.util.Arrays.asList("events", "id", "uid", "date", "timeValid", "status", "type", "name", "state",
            "period", "displayClock", "competitions", "competitors", "homeAway", "score", "shootoutScore", "team", "displayName", "logo", "altGameNote", "season", "slug"));

    /** Every match ESPN lists for a day (yyyy-MM-dd, counted in New York time): [{id:"e…", l:league id, note, slug, date, state, h:{id,name}, a:{…}}], null = no answer. */
    static JSONArray esDay(String day, int readTimeout) {
        EsResult r = esRequest("site/v2/sports/soccer/all/scoreboard?limit=500&dates=" + day.replace("-", ""), ES_DAY, readTimeout);
        JSONArray ev = r.json instanceof JSONObject ? ((JSONObject) r.json).optJSONArray("events") : null;
        Log.i(TAG, "espn day " + day + " -> " + r.code + " " + (ev == null ? "no list" : ev.length() + " matches"));
        if (ev == null) return null;
        JSONArray out = new JSONArray();
        for (int i = 0; i < ev.length(); i++) try {
            JSONObject e = ev.getJSONObject(i), c = e.getJSONArray("competitions").getJSONObject(0), h = null, a = null;
            JSONArray t = c.getJSONArray("competitors");
            for (int k = 0; k < t.length(); k++) if ("home".equals(t.getJSONObject(k).optString("homeAway"))) h = t.getJSONObject(k); else a = t.getJSONObject(k);
            if (h == null || a == null || !h.has("team") || !a.has("team")) continue;
            java.util.regex.Matcher l = java.util.regex.Pattern.compile("~l:(\\d+)").matcher(e.optString("uid"));
            JSONObject se = e.optJSONObject("season");
            out.put(new JSONObject().put("id", "e" + e.getString("id")).put("l", l.find() ? Integer.parseInt(l.group(1)) : 0).put("note", c.optString("altGameNote"))
                    .put("slug", se == null ? "" : se.optString("slug")).put("date", e.getString("date"))
                    .put("state", esState(e.optJSONObject("status"), c.optBoolean("timeValid", true), h, a)).put("h", esTeam(h)).put("a", esTeam(a)));
        } catch (Exception x) { Log.w(TAG, "espn match skipped: " + x); }
        return out;
    }
    private static JSONObject esTeam(JSONObject c) throws Exception {
        JSONObject t = c.getJSONObject("team");
        return new JSONObject().put("id", "e" + t.getString("id")).put("name", t.getString("displayName")).put("logo", t.has("logo"));
    }
    /** An ESPN match status in Highlightly's words ({description, clock, score:{current, penalties}}), so the alert service and the page share one model. */
    static JSONObject esState(JSONObject s, boolean timeKnown, JSONObject h, JSONObject a) throws Exception {
        JSONObject ty = s == null ? null : s.optJSONObject("type");
        String n = ty == null ? "" : ty.optString("name"), st = ty == null ? "" : ty.optString("state"), d = "Not started", clock = null;
        int per = s == null ? 0 : s.optInt("period");
        if (n.contains("POSTPONED")) d = "Postponed";
        else if (n.contains("CANCEL")) d = "Cancelled";
        else if (n.contains("ABANDON")) d = "Abandoned";
        else if (n.contains("SUSPEND")) d = "Suspended";
        else if (n.contains("FORFEIT") || n.contains("AWARD") || n.contains("WALKOVER")) d = "Awarded";
        else if (st.equals("post")) d = n.contains("PEN") ? "Finished after penalties" : n.contains("AET") ? "Finished after extra time" : "Finished";
        else if (st.equals("in")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)'?(?:\\+(\\d+))?").matcher(s.optString("displayClock"));
            if (n.contains("SHOOTOUT") || n.contains("PENALT") || per >= 5) d = "Penalties";
            else if (n.contains("HALFTIME") || n.contains("HALF_TIME")) d = per >= 3 || n.contains("ET") || n.contains("EXTRA") ? "Break time" : "Half time";
            else if (n.contains("END_OF")) d = "Break time";
            else {
                d = per >= 3 || n.contains("OVERTIME") || n.contains("EXTRA") ? "Extra time" : per == 2 || n.contains("SECOND_HALF") ? "Second half" : "First half";
                if (m.find()) clock = m.group(1) + (m.group(2) == null ? "" : "+" + m.group(2));
            }
        } else if (!timeKnown) d = "To be announced";
        boolean on = st.equals("in") || st.equals("post") && (d.startsWith("Finished") || d.equals("Awarded"));
        JSONObject sc = new JSONObject();
        sc.put("current", on && !h.optString("score").isEmpty() ? h.optString("score") + " - " + a.optString("score") : JSONObject.NULL);
        sc.put("penalties", h.has("shootoutScore") && a.has("shootoutScore") ? h.optInt("shootoutScore") + " - " + a.optInt("shootoutScore") : JSONObject.NULL);
        return new JSONObject().put("description", d).put("clock", clock == null ? JSONObject.NULL : clock).put("score", sc);
    }
    static final String HL_KEY = Keys.HL;   // empty in release builds: the key is pasted on the phone page (release APKs are public)
    private static final String PERM = "android.permission.READ_TV_LISTINGS";
    /** Packages that grab the Home button away from us on Google TV. */
    // home apps that win over the user's choice: Google TV's launcherx + setupwraith, and on older Android TV (9, e.g. Mi Box S)
    // tvlauncher, whose HOME filter has priority 2, so it beats any preferred home. setHome disables them; undo re-enables them.
    static final String[] HOME_BLOCKERS = {"com.google.android.apps.tv.launcherx", "com.google.android.tungsten.setupwraith", "com.google.android.tvlauncher"};
    private static final int ADB_PORT = 5555;
    private boolean okLong = false;


    private WebView web;
    private boolean pageReady = false;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // no FLAG_KEEP_SCREEN_ON: the screensaver (our ambient screen) and the TV's sleep timer must work on the home screen too
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        if (DEBUG_WEB) WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setFocusable(false);
        web.setFocusableInTouchMode(false);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);   // a trailer chosen with OK plays inside the page (Blocks' title page); the remote's keys are no gesture to the WebView
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        s.setTextZoom(100);
        web.setInitialScale(0);
        web.addJavascriptInterface(new Bridge(), "Android");
        self = new java.lang.ref.WeakReference<>(this);
        PrayerAlarm.schedule(this);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                pageReady = true;
                new Thread(() -> { try { allApps(MainActivity.this, 112); } catch (Exception ignored) {} }, "icons").start();   // warm the icon cache for Settings > Dock, search, the picker
                if (pendingVoice != null) { final String q = pendingVoice; pendingVoice = null; web.postDelayed(() -> remoteVoice(q), 1500); }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return true; }
            // Low memory (the TCL's audio HAL leaks ~1 GB over weeks) can kill the renderer while we live on:
            // without this the WebView stays black forever. Drop the dead view and rebuild the activity.
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                Log.i("LionHome", "renderer gone, crash=" + d.didCrash() + " - recreating");
                pageReady = false;
                setContentView(new android.view.View(MainActivity.this));
                v.destroy();
                recreate();
                return true;
            }
            // Highlightly's crests now carry "Cross-Origin-Resource-Policy: same-site", so the WebView refuses them on our page:
            // fetch them ourselves (kept a week on disk) and hand them over without that header
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, android.webkit.WebResourceRequest req) {
                Uri u = req.getUrl();
                String host = u.getHost() == null ? "" : u.getHost();
                if (!"GET".equals(req.getMethod()) || u.getPath() == null) return null;
                // the trailer player (assets/yt.html) from a web address of its own: YouTube's player will not play for a page that has none (file://)
                if (host.equals("lion.home")) try {
                    java.util.Map<String, String> h = new java.util.HashMap<>(); h.put("Cache-Control", "no-store");
                    return new android.webkit.WebResourceResponse("text/html", "utf-8", 200, "OK", h, getAssets().open("yt.html"));
                } catch (Exception e) { return null; }
                boolean hl = (host.equals("highlightly.net") || host.endsWith(".highlightly.net")) && u.getPath().contains("/images/");
                boolean fm = host.equals("images.fotmob.com") && u.getPath().startsWith("/image_resources/logo/");   // FotMob crests (teams followed before v1.61): no CORS, needed for canvas
                if (host.equals("a.espncdn.com")) {   // on dark screens, ESPN's badge made for dark backgrounds, where the club has one
                    android.content.SharedPreferences p = getSharedPreferences("lion", MODE_PRIVATE);
                    if ("catalogue".equals(p.getString("style", "")) && !"1".equals(p.getString("ctDark", ""))) return null;
                    if (u.toString().endsWith("&ink=1")) return null;                  // your clubs' rows in the table are white even on a dark screen
                    String d = darkBadge(u.toString());
                    if (d == null || NO_DARK.contains(d)) return null;
                    android.webkit.WebResourceResponse r = crestResponse(d.substring(8));
                    if (r == null) NO_DARK.add(d);
                    return r;
                }
                if (!hl && !fm) return null;
                return crestResponse(host + u.getPath());
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        if (getIntent() != null && getIntent().getStringExtra("voice") != null) pendingVoice = getIntent().getStringExtra("voice");
        web.postDelayed(this::healMicHook, 8000);

        // no Android popup at launch any more: setup's "make it home" step grants READ_TV_LISTINGS with everything else
        // (setHome), and only if the user puts that off does the page ask with an explanation first (askListings)
        Phone.get(this);   // phone settings page, other TVs, self-update
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        js("lastLoad = 0; window.onResumeLauncher && onResumeLauncher()");   // reload now that the rows can be read
    }

    /** for VoiceHook: is Lion Home in front, or when did it last lose the front (the voice panel pauses it) */
    static volatile boolean front = false;
    /** bumped when Lion comes back to the front or another trailer opens: ends a running trailerEnd() watch */
    static volatile int trailerWatch = 0;

    /**
     * When a trailer that Lion opened plays to its end, come back to Lion as it was (TizenTube and YouTube autoplay the
     * next video instead). Watches the app's media session (title + state) through the TV's own adb every 3 s, and knows
     * the trailer's length from its YouTube page. The video changing or stopping counts as "ended" only near that length:
     * leaving the trailer early (Back, Home, another video) is the viewer's choice and Lion stays out of it.
     */
    void trailerEnd(String pkg, String ytId) {
        if (pkg == null) return;
        final int my = ++trailerWatch;
        new Thread(() -> {
            AdbClient adb = null;
            try {
                // the length comes from the trailer's YouTube page, looked up alongside: the count must start with the playback
                final java.util.concurrent.atomic.AtomicInteger lenA = new java.util.concurrent.atomic.AtomicInteger(0);
                new Thread(() -> {
                    try {
                        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://www.youtube.com/watch?v=" + ytId).openConnection();
                        c.setConnectTimeout(8000); c.setReadTimeout(10000); c.setRequestProperty("Accept-Language", "en");
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"lengthSeconds\":\"(\\d+)\"").matcher(AlertService.read(c.getInputStream()));
                        if (m.find()) lenA.set(Integer.parseInt(m.group(1)));
                    } catch (Throwable t) { Log.w(TAG, "trailer length: " + t); }
                }).start();
                String title = null, before = null; long playing = 0, start = System.currentTimeMillis(), counted = 0, lastPoll = 0; boolean wasPlaying = false;
                while (my == trailerWatch && !front && System.currentTimeMillis() - start < 20 * 60_000L) {
                    if (adb == null) adb = AdbClient.connect("127.0.0.1", ADB_PORT, AdbClient.loadOrCreateKey(getFilesDir()), "lionhome@tv", () -> {}, 5000);
                    String out = adb.shell("dumpsys activity activities | grep -m1 topResumedActivity; dumpsys media_session | sed -n '/package=" + pkg + "/,/ownerPid=/p' | grep -E 'state=PlaybackState|description='");
                    long now = System.currentTimeMillis();
                    java.util.regex.Matcher st = java.util.regex.Pattern.compile("state=PlaybackState \\{state=([A-Z_]+)").matcher(out);
                    java.util.regex.Matcher de = java.util.regex.Pattern.compile("description=(.*)").matcher(out);
                    String state = st.find() ? st.group(1) : "NONE", desc = de.find() ? de.group(1).trim() : "";
                    if (desc.matches("^(null, )*null$")) desc = "";                    // a video still loading has no title yet
                    if (before == null) before = desc;                                  // what the app was playing before (may still show for a moment)
                    if (title == null) {                                                // waiting for the trailer to start: look often, the count starts here
                        if ("PLAYING".equals(state) && !desc.isEmpty() && (!desc.equals(before) || now - start > 6000)) {
                            title = desc; playing = now; lastPoll = now; wasPlaying = true; Log.i(TAG, "trailer watch: playing \"" + desc + "\" after " + (now - start) + " ms");
                        } else if (now - start > 40_000) { Log.i(TAG, "trailer watch: never saw it play"); return; }
                        Thread.sleep(300);
                        continue;
                    }
                    if (!out.contains(pkg + "/")) { Log.i(TAG, "trailer watch: " + pkg + " left the screen"); return; }
                    int len = lenA.get();
                    boolean other = !desc.isEmpty() && !desc.equals(title), isPlaying = "PLAYING".equals(state) && !other;
                    boolean stopped = !"PLAYING".equals(state) && !"PAUSED".equals(state) && !"BUFFERING".equals(state);
                    if (wasPlaying && !other) counted += now - lastPoll;                // only time spent playing this trailer counts
                    wasPlaying = isPlaying; lastPoll = now;
                    long left = len > 0 ? len * 1000L - counted : Long.MAX_VALUE;
                    String why = null;
                    if (len > 0 && !other && left <= 1500) why = len + " s played";                         // its length has played: before autoplay
                    else if ((other || stopped) && (len > 0 ? left <= 12_000 : counted >= 45_000)) why = other ? "next video" : "player closed";   // the switch to the next video, near the end
                    else if (other || stopped) {                                         // left early (Back, Home, another video): their choice
                        if (other || stopped && !"NONE".equals(state)) { Log.i(TAG, "trailer watch: left after " + counted / 1000 + " s of " + len + ", staying out of it"); return; }
                    }
                    if (why != null) {
                        Log.i(TAG, "trailer watch: " + why + " (" + counted / 1000 + " of " + len + " s, " + (now - playing) / 1000 + " s on the clock), back to Lion");
                        adb.shell("am start -n " + getPackageName() + "/.MainActivity");   // = HOME from another app: Lion comes back as it was
                        return;
                    }
                    // every 3 s; in the last 12 s every half second, to catch the end
                    Thread.sleep(left > 15_000 ? Math.min(3000, left - 12_000) : 500);
                }
            } catch (Throwable t) { Log.w(TAG, "trailer watch: " + t); }
            finally { if (adb != null) adb.close(); }
        }).start();
    }
    /** for PrayerAlarm: the page to tell when a prayer time comes and we are in front */
    static java.lang.ref.WeakReference<MainActivity> self;
    static volatile long pausedAt = 0;
    static final long STARTED_AT = startWall();
    private static long startWall() {   // a fresh boot counts as waking; Lion restarting later (an update) doesn't
        return android.os.SystemClock.elapsedRealtime() < 5 * 60_000 ? System.currentTimeMillis() : 0;
    }
    private String pendingVoice = null;

    @Override
    protected void onResume() {
        super.onResume();
        front = true; trailerWatch++;
        PrayerAlarm.schedule(this);
        if (pageReady) js("window.onResumeLauncher && onResumeLauncher()");
    }

    static final java.util.Set<String> NO_DARK = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    /** ESPN's club badge address -> the same badge for dark backgrounds; null = not a club badge. */
    static String darkBadge(String url) {
        return url.startsWith("https://a.espncdn.com/") && url.contains("/teamlogos/soccer/500/") ? url.replace("/teamlogos/soccer/500/", "/teamlogos/soccer/500-dark/") : null;
    }
    android.webkit.WebResourceResponse crestResponse(String hostPath) {
        try {
            java.io.File dir = new java.io.File(getCacheDir(), "crests"); dir.mkdirs();
            java.io.File f = new java.io.File(dir, Integer.toHexString(hostPath.hashCode()) + "_" + hostPath.replaceAll("[^A-Za-z0-9.]", "_").replaceAll("^.*_", ""));
            if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 7L * 864e5) {
                HttpURLConnection c = (HttpURLConnection) new URL("https://" + hostPath).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(15000);
                int code = c.getResponseCode();
                if (code != 200) { c.disconnect(); if (!f.exists()) return null; }
                else {
                    java.io.File tmp = new java.io.File(dir, f.getName() + ".tmp");
                    try (InputStream in = c.getInputStream(); java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                        byte[] buf = new byte[16384]; int n; while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    c.disconnect();
                    if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
                }
            }
            String p = hostPath.toLowerCase(java.util.Locale.US);
            String mime = p.endsWith(".svg") ? "image/svg+xml" : p.endsWith(".webp") ? "image/webp" : p.endsWith(".jpg") || p.endsWith(".jpeg") ? "image/jpeg" : "image/png";
            java.util.Map<String, String> h = new java.util.HashMap<>();
            h.put("Access-Control-Allow-Origin", "*"); h.put("Cache-Control", "max-age=604800");
            return new android.webkit.WebResourceResponse(mime, null, 200, "OK", h, new java.io.FileInputStream(f));
        } catch (Throwable t) { Log.w(TAG, "crest " + hostPath, t); return null; }
    }

    @Override
    protected void onPause() {
        super.onPause();
        front = false;
        if (pageReady) js("window.onPauseLauncher && onPauseLauncher()");   // a trailer playing inside the page stops
        if (ecl != null) ecl.close();   // the page reconnects in onResumeLauncher
        pausedAt = android.os.SystemClock.uptimeMillis();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String v = intent == null ? null : intent.getStringExtra("voice");
        if (v != null) { remoteVoice(v); return; }
        // test the match alerts: adb ... --es testAlert cover|flow
        String ta = intent == null ? null : intent.getStringExtra("testAlert");
        if (ta != null) { startForegroundService(new Intent(this, AlertService.class).putExtra("test", 1000L).putExtra("look", ta)); return; }
        // a Blocks notification from a PC: adb ... --es testNote goal|ko|nogoal|ft|pray|ep|upd|offer|saved|long|miss|all
        String tn = intent == null ? null : intent.getStringExtra("testNote");
        if (tn != null) { js("window.bnTest && bnTest(" + JSONObject.quote(tn) + ")"); return; }
        // open a trailer as the Watch trailer button does, from a PC: adb ... --es testTrailer <YouTube id>
        String tr = intent == null ? null : intent.getStringExtra("testTrailer");
        if (tr != null) { Intent tv = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + tr)).setPackage("io.gh.reisxd.tizentube.cobalt").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            new android.os.Handler(getMainLooper()).postDelayed(() -> { try { startActivity(tv); trailerEnd(tv.getPackage(), tr); } catch (Exception e) { Log.w(TAG, "testTrailer", e); } }, 1000); return; }   // after onResume
        // set the weekly restart from a PC: adb ... --es autoReboot on|off
        String ar = intent == null ? null : intent.getStringExtra("autoReboot");
        if (ar != null) { AutoReboot.setOn(this, "on".equals(ar)); Log.i(TAG, "autoReboot " + ar); return; }
        // HOME pressed: in front = go back to the start; from another app (front false) = just come back as we were
        boolean was = front || android.os.SystemClock.uptimeMillis() - pausedAt < 800;   // paused just now = by this Home press, so it was in front
        js("window.onHomePressed && onHomePressed(" + front + "," + was + ")");
    }

    /** Writes the accessibility settings for VoiceHook through the TV's own adb. Always clears them first: after an
     *  app update Android leaves the service enabled but unbound, and only switching it off and on rebinds it. */
    boolean applyMicHook(boolean on, int authTimeoutMs) {
        try {
            String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            StringBuilder list = new StringBuilder();
            if (cur != null) for (String x : cur.split(":")) if (!x.isEmpty() && !x.startsWith(getPackageName() + "/")) list.append(list.length() > 0 ? ":" : "").append(x);
            String others = list.toString();
            // the phone remote's hook is always on; the mic hook only when chosen
            if (on) list.append(list.length() > 0 ? ":" : "").append(getPackageName() + "/" + VoiceHook.class.getName());
            list.append(list.length() > 0 ? ":" : "").append(getPackageName() + "/" + RemoteHook.class.getName());
            on = true;
            AdbClient adb = AdbClient.connect("127.0.0.1", ADB_PORT, AdbClient.loadOrCreateKey(getFilesDir()), "lionhome@tv",
                    () -> js("window.onHomeWaiting && onHomeWaiting()"), authTimeoutMs);
            try {
                adb.shell(others.isEmpty() ? "settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0"
                        : "settings put secure enabled_accessibility_services '" + others + "'");
                if (on) adb.shell("sleep 1; settings put secure enabled_accessibility_services '" + list + "'; settings put secure accessibility_enabled 1");
                // TCL's app manager blocks restarting Lion Home's services after it's closed unless it may auto-start (other TVs: no such op)
                adb.shell("appops set " + getPackageName() + " AUTO_START allow 2>/dev/null");
            } finally { adb.close(); }
            return true;
        } catch (Throwable t) { Log.w(TAG, "applyMicHook", t); return false; }
    }

    /** after an update (or a reboot that didn't bind it) the mic hook is enabled but not running: switch it off and on */
    private void healMicHook() {
        String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        // the user's choice is the pref ("on"/"off"); older builds left it "" and kept the choice only in the
        // accessibility list, which Android/heals can lose - then the hook never came back. Migrate "" once.
        android.content.SharedPreferences lp = getSharedPreferences("lion", MODE_PRIVATE);
        String pref = lp.getString("micHook", "");
        boolean mic = "on".equals(pref) || (pref.isEmpty() && cur != null && cur.contains(getPackageName() + "/" + VoiceHook.class.getName()));
        if (mic && pref.isEmpty()) lp.edit().putString("micHook", "on").apply();
        if ((!mic || VoiceHook.running) && RemoteHook.running) return;
        Log.i(TAG, "accessibility hooks not running (mic " + mic + "): rebinding");
        new Thread(() -> applyMicHook(mic, 5000)).start();
    }

    /** words spoken into the remote's mic over Lion Home (VoiceHook) -> Lion Home search */
    private void remoteVoice(String q) {
        if (!pageReady) { pendingVoice = q; return; }
        js("window.onRemoteVoice && onRemoteVoice(" + JSONObject.quote(q) + ")");
    }

    static final int VOICE_REQ = 7;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != VOICE_REQ) return;
        String text = "";
        if (res == RESULT_OK && data != null) {
            java.util.ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) text = r.get(0);
        }
        Log.i(TAG, "voice: '" + text + "'");
        js("window.onVoice && onVoice(" + JSONObject.quote(text) + ")");
    }

    @Override
    public void onBackPressed() { /* a launcher never closes */ }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A) {
            // OK fires on release, so that holding it can mean something else ("hold")
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) okLong = false;
                else if (!okLong && (e.isLongPress() || e.getRepeatCount() >= 8)) { okLong = true; js("window.onRemote && onRemote('hold')"); }
            } else if (e.getAction() == KeyEvent.ACTION_UP && !okLong && !e.isCanceled()) {
                js("window.onRemote && onRemote('ok')");
            }
            return true;
        }
        String k = null;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: k = "up"; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: k = "down"; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: k = "left"; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: k = "right"; break;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SETTINGS: k = "menu"; break;
            case KeyEvent.KEYCODE_BACK: k = "back"; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY: k = "play"; break;
            case KeyEvent.KEYCODE_SEARCH: k = "search"; break;
            case KeyEvent.KEYCODE_VOICE_ASSIST:
            case KeyEvent.KEYCODE_ASSIST: k = "voice"; break;
        }
        if (k == null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) Log.i(TAG, "key not handled: " + code + " " + KeyEvent.keyCodeToString(code));
            return super.dispatchKeyEvent(e);
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) js("window.onRemote && onRemote('" + k + "')");
        return true;
    }

    /**
     * Apps from Google Play's search page: each result is a link to /store/apps/details?id=PKG followed by its icon
     * ("Icon image" / "Thumbnail image"), then the name and the developer as the first two texts, and "Rated N stars".
     * Avoids Play's generated class names, which change often.
     */
    static void playParse(String html, JSONArray out) throws Exception {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("href=\"/store/apps/details\\?id=([A-Za-z0-9._]+)\"([^>]*)>").matcher(html);
        java.util.List<int[]> at = new java.util.ArrayList<>(); java.util.List<String> ids = new java.util.ArrayList<>(), attrs = new java.util.ArrayList<>();
        while (m.find()) { at.add(new int[]{m.start(), m.end()}); ids.add(m.group(1)); attrs.add(m.group(2)); }
        java.util.regex.Pattern icon = java.util.regex.Pattern.compile("<img src=\"(https://play-lh\\.googleusercontent\\.com/[^\"]+)\"[^>]*alt=\"(?:Icon|Thumbnail) image\"");
        java.util.regex.Pattern text = java.util.regex.Pattern.compile(">([^<>]*[^<>\\s][^<>]*)<");
        java.util.regex.Pattern rated = java.util.regex.Pattern.compile("Rated ([0-9.]+) stars");
        java.util.regex.Pattern label = java.util.regex.Pattern.compile("aria-label=\"([^\"]+)\"");
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < ids.size() && out.length() < 24; i++) {
            String id = ids.get(i); if (seen.contains(id)) continue;
            int end = i + 1 < at.size() ? at.get(i + 1)[0] : Math.min(html.length(), at.get(i)[1] + 6000);
            String seg = html.substring(at.get(i)[1], Math.min(end, at.get(i)[1] + 6000));
            java.util.regex.Matcher im = icon.matcher(seg);
            if (!im.find()) continue;
            String name = "", dev = "";
            java.util.regex.Matcher lm = label.matcher(attrs.get(i));
            if (lm.find()) name = lm.group(1).trim();
            java.util.regex.Matcher tm = text.matcher(seg); tm.region(im.end(), seg.length());
            for (int k = 0; k < 3 && tm.find(); k++) {
                String t = tm.group(1).trim();
                if (name.isEmpty()) name = t; else if (!t.equals(name)) { dev = t; break; }
            }
            if (name.isEmpty()) continue;
            java.util.regex.Matcher rm = rated.matcher(seg);
            seen.add(id);
            out.put(new JSONObject().put("id", id).put("name", unHtml(name)).put("dev", unHtml(dev))
                    .put("icon", im.group(1).replaceAll("=s\\d+-rw$", "=s128-rw").replaceAll("=w\\d+-h\\d+-rw$", "=s128-rw"))
                    .put("rating", rm.find() ? rm.group(1) : ""));
        }
    }

    static final java.util.Map<String, Boolean> PLAY_TV = new java.util.concurrent.ConcurrentHashMap<>();

    /** True when the app's Google Play page has the "TV" device tab (only apps built for TVs have it). Remembered per session. */
    static boolean playIsTv(String id) {
        Boolean known = PLAY_TV.get(id); if (known != null) return known;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://play.google.com/store/apps/details?id=" + id + "&hl=en&gl=US").openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36");
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI");
            if (c.getResponseCode() != 200) return false;
            String h = AlertService.read(c.getInputStream());
            boolean tv = h.contains("aria-label=\"TV\"") || h.contains(">tv</i>");
            PLAY_TV.put(id, tv);
            return tv;
        } catch (Throwable t) { Log.w(TAG, "playIsTv " + id, t); return false; }
    }

    static String unHtml(String s) {
        return s.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">");
    }

    /** Collects videos from YouTube's results data: the current lockupViewModel shape and the older videoRenderer one. */
    static void ytWalk(Object o, JSONArray out, int depth) throws Exception {
        if (out.length() >= 12 || depth > 40 || o == null) return;
        if (o instanceof JSONArray) { JSONArray a = (JSONArray) o; for (int i = 0; i < a.length(); i++) ytWalk(a.opt(i), out, depth + 1); return; }
        if (!(o instanceof JSONObject)) return;
        JSONObject j = (JSONObject) o;
        JSONObject lv = j.optJSONObject("lockupViewModel");
        if (lv != null) {
            if (String.valueOf(lv.optString("contentType")).contains("VIDEO")) {
                JSONObject md = lv.optJSONObject("metadata") == null ? null : lv.optJSONObject("metadata").optJSONObject("lockupMetadataViewModel");
                JSONObject v = new JSONObject().put("id", lv.optString("contentId"));
                if (md != null && md.optJSONObject("title") != null) v.put("title", md.optJSONObject("title").optString("content"));
                List<String> texts = new ArrayList<>(), badges = new ArrayList<>();
                ytTexts(md == null ? null : md.opt("metadata"), texts, "content", 0);
                ytTexts(lv.opt("contentImage"), badges, "badge", 0);
                for (String t : texts) { if (!v.has("ch") && !t.trim().isEmpty() && !t.matches(".*\\d.*(views|ago).*")) v.put("ch", t.trim()); if (t.endsWith(" ago")) v.put("age", t); }
                for (String t : badges) if (t.matches("\\d+(:\\d\\d)+")) v.put("len", t);
                out.put(v);
            }
            return;
        }
        JSONObject vr = j.optJSONObject("videoRenderer");
        if (vr != null) {
            JSONObject v = new JSONObject().put("id", vr.optString("videoId"));
            JSONObject t = vr.optJSONObject("title");
            if (t != null && t.optJSONArray("runs") != null) v.put("title", t.optJSONArray("runs").optJSONObject(0).optString("text"));
            JSONObject ow = vr.optJSONObject("ownerText");
            if (ow != null && ow.optJSONArray("runs") != null) v.put("ch", ow.optJSONArray("runs").optJSONObject(0).optString("text"));
            if (vr.optJSONObject("lengthText") != null) v.put("len", vr.optJSONObject("lengthText").optString("simpleText"));
            if (vr.optJSONObject("publishedTimeText") != null) v.put("age", vr.optJSONObject("publishedTimeText").optString("simpleText"));
            out.put(v);
            return;
        }
        for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) ytWalk(j.opt(it.next()), out, depth + 1);
    }

    /** Text pieces under a node: "content" = metadata texts (channel, views, age), "badge" = thumbnail badges (duration). */
    private static void ytTexts(Object o, List<String> out, String kind, int depth) {
        if (o == null || depth > 25) return;
        if (o instanceof JSONArray) { JSONArray a = (JSONArray) o; for (int i = 0; i < a.length(); i++) ytTexts(a.opt(i), out, kind, depth + 1); return; }
        if (!(o instanceof JSONObject)) return;
        JSONObject j = (JSONObject) o;
        if ("badge".equals(kind) && j.optJSONObject("thumbnailBadgeViewModel") != null) { out.add(j.optJSONObject("thumbnailBadgeViewModel").optString("text")); return; }
        if ("content".equals(kind) && j.opt("content") instanceof String) out.add(j.optString("content"));
        for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) ytTexts(j.opt(it.next()), out, kind, depth + 1);
    }

    /** runs code in Lion's page if Lion is in front (Blocks shows goal alerts in its own panel then): false = not in front */
    static boolean toPage(String code) {
        MainActivity a = self == null ? null : self.get();
        if (a == null || !front || a.web == null) return false;
        a.js(code);
        return true;
    }

    void js(final String code) {
        if (web == null) return;
        web.post(() -> web.evaluateJavascript(code, null));
    }

    // ---------------------------------------------------------------- bridge
    private Eclipse ecl;
    private synchronized Eclipse ecl() { if (ecl == null) ecl = new Eclipse(this, this::js); return ecl; }

    private Night nt;
    private synchronized Night nt() { if (nt == null) nt = new Night(this, this::js); return nt; }

    private class Bridge {
        // ---- the Night style's pictures (Night.java, night.js)
        @JavascriptInterface public void ntPic(String cb, String spec, boolean onScreen) { nt().pic(cb, spec, onScreen); }
        // ---- the Eclipse music page (Eclipse.java, eclipse.js)
        @JavascriptInterface public void ecOpen() { ecl().open(); }
        @JavascriptInterface public void ecClose() { if (ecl != null) ecl.close(); }
        @JavascriptInterface public void ecCmd(String c) { ecl().cmd(c); }
        @JavascriptInterface public void ecPlay(String id) { ecl().play(id); }
        @JavascriptInterface public void ecKids(String cb, String id) { ecl().kids(cb, id); }
        @JavascriptInterface public void ecInfo(String cb, String title, String artist, String album) { ecl().info(cb, title, artist, album); }
        @JavascriptInterface public void ecAlbum(String cb, String col) { ecl().album(cb, col); }

        /** The apps the person chose for the dock, in their order (uninstalled ones are skipped). */
        @JavascriptInterface
        public String getDock() {
            JSONArray out = new JSONArray();
            String saved = getSharedPreferences("lion", MODE_PRIVATE).getString("dock", "");
            for (String pkg : saved.split(",")) {
                if (pkg.isEmpty()) continue;
                JSONObject o = appInfo(pkg, 144);
                if (o != null) out.put(o);
            }
            return out.toString();
        }

        /** Saves the dock: comma-separated package names, in order. */
        @JavascriptInterface
        public void setDock(String csv) {
            getSharedPreferences("lion", MODE_PRIVATE).edit().putString("dock", csv == null ? "" : csv).apply();
        }

        /** Every app on this TV that can be opened, sorted by name (for the dock picker). */
        @JavascriptInterface
        public String getAllApps() { return allApps(MainActivity.this, 112).toString(); }

        @JavascriptInterface
        public boolean launch(String pkg) {
            Intent i;
            if (TV_SETTINGS.equals(pkg)) {
                i = new Intent(Settings.ACTION_SETTINGS);
            } else {
                PackageManager pm = getPackageManager();
                i = pm.getLeanbackLaunchIntentForPackage(pkg);
                if (i == null) i = pm.getLaunchIntentForPackage(pkg);
            }
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(i); return true; } catch (ActivityNotFoundException ex) { return false; }
        }

        /** Opens the intent a Watch Next row carries (resumes that exact title in its app); falls back to opening the app. */
        @JavascriptInterface
        public boolean openIntentFor(String uri, String pkg) {
            if (uri != null && !uri.isEmpty() && openIntent(uri)) return true;
            return pkg != null && !pkg.isEmpty() && launch(pkg);
        }

        /** Opens a film (or a series at S1 E1) straight on Nuvio's source list, the same way Nuvio's own Continue Watching does. */
        @JavascriptInterface
        public boolean openNuvio(String imdb, String type, String name, String poster, String backdrop, String logo) {
            if (imdb == null || !imdb.startsWith("tt")) return false;
            boolean series = "series".equals(type);
            Intent i = new Intent().setClassName(nuvio(), "com.nuvio.tv.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("contentId", imdb).putExtra("contentType", series ? "series" : "movie").putExtra("name", name)
                .putExtra("videoId", series ? imdb + ":1:1" : imdb).putExtra("launchMode", "stream");
            if (series) i.putExtra("season", 1).putExtra("episode", 1);
            if (poster != null && !poster.isEmpty()) i.putExtra("poster", poster);
            if (backdrop != null && !backdrop.isEmpty()) i.putExtra("backdrop", backdrop);
            if (logo != null && !logo.isEmpty()) i.putExtra("logo", logo);
            try { startActivity(i); return true; } catch (Exception e) { Log.w(TAG, "openNuvio", e); return false; }
        }

        /** One episode of a series on Nuvio: its source list for S season E episode (same extras as Nuvio's own Continue Watching link). */
        @JavascriptInterface
        public boolean openNuvioEp(String imdb, String name, int season, int episode, String poster, String backdrop, String logo) {
            if (imdb == null || !imdb.startsWith("tt") || season < 1 || episode < 1) return false;
            Intent i = new Intent().setClassName(nuvio(), "com.nuvio.tv.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("contentId", imdb).putExtra("contentType", "series").putExtra("name", name)
                .putExtra("videoId", imdb + ":" + season + ":" + episode).putExtra("season", season).putExtra("episode", episode)
                .putExtra("launchMode", "stream");
            if (poster != null && !poster.isEmpty()) i.putExtra("poster", poster);
            if (backdrop != null && !backdrop.isEmpty()) i.putExtra("backdrop", backdrop);
            if (logo != null && !logo.isEmpty()) i.putExtra("logo", logo);
            try { startActivity(i); return true; } catch (Exception e) { Log.w(TAG, "openNuvioEp", e); return false; }
        }

        /** When the TV last woke: the screen coming on, or Lion starting (a fresh boot). */
        @JavascriptInterface
        public long wokeAt() { return Math.max(AutoReboot.screenOnAt, STARTED_AT); }

        /** Plays a YouTube trailer: in TizenTube when it's installed, else in the YouTube app, else whatever opens YouTube links. */
        @JavascriptInterface
        public boolean openTrailer(String ytId) {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + ytId)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            for (String pkg : new String[]{"io.gh.reisxd.tizentube.cobalt", "com.google.android.youtube.tv", "com.google.android.youtube"})
                if (isInstalled(pkg)) { i.setPackage(pkg); break; }
            Log.i(TAG, "trailer " + ytId + " in " + i.getPackage());
            try { startActivity(i); trailerEnd(i.getPackage(), ytId); return true; }
            catch (Exception e) {
                try { startActivity(i.setPackage(null)); return true; } catch (Exception e2) { return false; }
            }
        }

        @JavascriptInterface
        public boolean hasApp(String pkg) { return isInstalled(pkg); }

        /** Small name + icon for the app a Continue Watching item came from. */
        @JavascriptInterface
        public String appBadge(String pkg) { JSONObject o = appInfo(pkg, 64); return o == null ? "null" : o.toString(); }

        @JavascriptInterface
        public String getPref(String key) { return getSharedPreferences("lion", MODE_PRIVATE).getString(key, ""); }
        /** is the home screen in front (timers keep running behind other apps) */
        @JavascriptInterface
        public boolean isFront() { return front; }
        /** today's and tomorrow's prayer times (minutes after midnight), the city and whether alerts are on */
        @JavascriptInterface
        public String prayerTimes() { return PrayerAlarm.json(MainActivity.this).toString(); }

        @JavascriptInterface
        public void setPref(String key, String value) { getSharedPreferences("lion", MODE_PRIVATE).edit().putString(key, value).apply(); }

        /** Artwork that lives inside another app (content:// or android.resource://) as a data URL the page can show. */
        @JavascriptInterface
        public String loadImage(String uri) {
            try (java.io.InputStream in = getContentResolver().openInputStream(Uri.parse(uri))) {
                Bitmap b = android.graphics.BitmapFactory.decodeStream(in);
                if (b == null) return "";
                if (b.getWidth() > 1920) b = Bitmap.createScaledBitmap(b, 1920, b.getHeight() * 1920 / b.getWidth(), true);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 85, bos);
                return "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
            } catch (Exception e) {
                Log.w(TAG, "loadImage " + uri + ": " + e);
                return "";
            }
        }

        /** Plays a media file in one app's player, in front (VLC's own "vlclauncher" link only plays it in the background). */
        @JavascriptInterface
        public boolean openMedia(String uri, String pkg, long positionMs) {
            try {
                // a file:// link to another app is normally refused (FileUriExposedException); VLC reads the file itself
                android.os.StrictMode.setVmPolicy(new android.os.StrictMode.VmPolicy.Builder().build());
                Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "video/*").setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (positionMs > 0) i.putExtra("position", positionMs).putExtra("from_start", false);
                startActivity(i);
                return true;
            } catch (Exception ex) {
                Log.w(TAG, "openMedia failed: " + pkg + " " + uri, ex);
                return false;
            }
        }

        /** Opens a web link (e.g. a YouTube video) in one particular app, like TizenTube or SmartTube. */
        @JavascriptInterface
        public boolean openUrlIn(String url, String pkg) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (Exception ex) {
                Log.w(TAG, "openUrlIn failed: " + pkg + " " + url, ex);
                return launch(pkg);
            }
        }

        @JavascriptInterface
        public boolean openIntent(String uri) {
            try {
                Intent i = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
                if (i.getPackage() == null && i.getComponent() == null && uri.indexOf("://") > 0 && !uri.startsWith("intent:"))
                    i = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            } catch (Exception ex) {
                Log.w(TAG, "openIntent failed: " + uri, ex);
                return false;
            }
        }

        @JavascriptInterface
        public boolean hasListingsPermission() {
            return checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED;
        }

        /** Watch Next rows from every app on the TV (Nuvio, YouTube, Netflix…), newest first. */
        @JavascriptInterface
        public String getWatchNext() { return queryRows("content://android.media.tv/watch_next_program", "last_engagement_time_utc_millis", null); }

        /** Programs in Nuvio RS's home-screen channels. */
        @JavascriptInterface
        public String getPreviewPrograms() { return queryRows("content://android.media.tv/preview_program", "weight", nuvio()); }

        /** the Nuvio package this TV uses (Nuvio RS or the official app) */
        @JavascriptInterface
        public String nuvioPkg() { return nuvio(); }

        // ------------------------------------------------ home-screen setup via the TV's own adb

        /** devoff | adboff | noport | ready  (ready = adb reachable on this TV; the Allow popup may still come) */
        @JavascriptInterface
        public String adbState() {
            if (Settings.Global.getInt(getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 0) return "devoff";
            if (Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 0) return "adboff";
            try (Socket so = new Socket()) {
                so.connect(new InetSocketAddress("127.0.0.1", ADB_PORT), 600);
                return "ready";
            } catch (Exception e) { return "noport"; }
        }

        /** Opens About (to turn on Developer options) or Developer options itself. */
        @JavascriptInterface
        public boolean openSettings(String which) {
            String action = "dev".equals(which) ? Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                : "wifi".equals(which) ? Settings.ACTION_WIFI_SETTINGS
                : "tv".equals(which) ? Settings.ACTION_SETTINGS : Settings.ACTION_DEVICE_INFO_SETTINGS;
            try {
                startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (Exception e) {
                return launch("com.android.tv.settings");
            }
        }

        /** Asks Android for the TV listings permission (Continue Watching) when the user put off "make it home". */
        @JavascriptInterface
        public void askListings() {
            runOnUiThread(() -> { if (checkSelfPermission(PERM) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{PERM}, 1); });
        }

        /** Is the music screen's notification listener allowed (granted by "make it home", or by adb from a computer)? */
        @JavascriptInterface
        public boolean canListen() {
            String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return s != null && s.contains(getPackageName());
        }

        /** Prayer city or on/off changed on the TV: plan the next alarm again. */
        @JavascriptInterface
        public void prayerChanged() { PrayerAlarm.schedule(MainActivity.this); }

        /** True when nothing is left that steals the Home button. */
        @JavascriptInterface
        public boolean isHomeSetUp() {
            for (String p : HOME_BLOCKERS) if (isEnabled(p)) return false;
            return true;
        }

        /**
         * take=true: turn off Google TV's home and make us the default; take=false: undo.
         * Connects to the TV's own adb; the first time, the TV asks "Allow debugging?" (onHomeWaiting()).
         * Result goes to onHomeResult(ok, msg).
         */
        @JavascriptInterface
        public void setHome(final boolean take) {
            new Thread(() -> {
                StringBuilder cmd = new StringBuilder();
                for (String p : HOME_BLOCKERS) {
                    if (!isInstalled(p)) continue;
                    cmd.append(take ? "pm disable-user --user 0 " : "pm enable ").append(p).append("; ");
                }
                // the one "Always allow" also grants what other features would each ask for later:
                // TV listings (Continue Watching), cards over other apps (alerts), the music screen's notification
                // listener, and TCL's auto-start (keeps the alert service alive)
                if (take) cmd.append("pm grant ").append(getPackageName()).append(' ').append(PERM).append("; ")
                        .append("appops set ").append(getPackageName()).append(" SYSTEM_ALERT_WINDOW allow; ")
                        .append("cmd notification allow_listener ").append(getPackageName()).append('/').append(MediaListener.class.getName()).append("; ")
                        .append("appops set ").append(getPackageName()).append(" AUTO_START allow 2>/dev/null; ")
                        .append("cmd package set-home-activity ").append(getPackageName()).append("/.MainActivity; ");
                String out;
                boolean ok;
                try {
                    AdbClient adb = AdbClient.connect("127.0.0.1", ADB_PORT, AdbClient.loadOrCreateKey(getFilesDir()), "lionhome@tv",
                            () -> js("window.onHomeWaiting && onHomeWaiting()"), 60000);
                    try {
                        // Android deletes saved Wi-Fi networks together with the app that saved them. Google's setup app
                        // usually saved the TV's Wi-Fi, so switching it off would disconnect the TV: refuse and ask the
                        // user to save the network again from Settings first (then it belongs to the system).
                        String owned = take ? adb.shell("dumpsys wifi | grep -cE 'cname=(" + String.join("|", HOME_BLOCKERS) + ")( |$)'").trim() : "0";
                        if (!owned.isEmpty() && !owned.startsWith("0")) { out = "WIFI_OWNED"; }
                        else out = adb.shell(cmd.toString());
                    } finally { adb.close(); }
                    ok = !"WIFI_OWNED".equals(out) && isHomeSetUp() == take;
                } catch (Throwable t) {
                    Log.w(TAG, "setHome", t);
                    out = String.valueOf(t.getMessage());
                    ok = false;
                }
                Log.i(TAG, "setHome(" + take + ") ok=" + ok + " out=" + out);
                if (ok && !take) runOnUiThread(MainActivity.this::openGoogleHome);
                js("window.onHomeResult && onHomeResult(" + ok + "," + JSONObject.quote(out.trim()) + ")");
            }).start();
        }

        /** the viewer's Movie Paradise copy for Ask Lion: {at, user, rated, watched, wl} or "{}" */
        @JavascriptInterface
        public String mpTaste() { return getSharedPreferences("lion", MODE_PRIVATE).getString("mpTaste", "{}"); }

        /** TizenTube's own feed (the account signed in inside TizenTube), read through the TV's adb. Answers onTt(cb, json). */
        @JavascriptInterface
        public void ttFeed(final String cb) {
            new Thread(() -> {
                String r;
                try { r = TizenTube.feed(ADB_PORT, AdbClient.loadOrCreateKey(getFilesDir())); }
                catch (Throwable t) { r = "{\"ok\":false}"; }
                js("window.onTt && onTt(" + JSONObject.quote(cb) + "," + r + ")");
            }).start();
        }

        /**
         * TOD's live & upcoming football (the same list tod.tv/en/sports shows, through the site's own /api/service, no login),
         * slimmed to {id, slug, t, comp, h, a, st}. Answers onTod(cb, json-array or null).
         */
        @JavascriptInterface
        public void todSchedule(final String cb) {
            new Thread(() -> {
                JSONArray out = new JSONArray(); boolean ok = false;
                for (int page = 1; page <= 3; page++) {
                    try {
                        HttpURLConnection c = (HttpURLConnection) new URL("https://www.tod.tv/api/service").openConnection();
                        c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setDoOutput(true); c.setRequestMethod("POST");
                        c.setRequestProperty("Content-Type", "application/json");
                        c.setRequestProperty("Accept", "application/json");
                        c.setRequestProperty("Origin", "https://www.tod.tv");
                        c.setRequestProperty("Referer", "https://www.tod.tv/en/sports");
                        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36");
                        String path = "/api/v1/rails/s-live-and-upcoming-football?railType=16x9_head2head_custom_sports_tray_v1&bucketKey=LIVE-AND-UPCOMING-FOOTBALL&page="
                                + page + "&pageSize=20&isViewAll=True";
                        byte[] body = new JSONObject().put("op", "content").put("path", path).put("headerOptions", new JSONObject())
                                .put("requestInit", new JSONObject()).toString().getBytes("UTF-8");
                        c.getOutputStream().write(body);
                        int code = c.getResponseCode();
                        InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        if (in != null) { byte[] buf = new byte[16384]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close(); }
                        c.disconnect();
                        Log.i(TAG, "todSchedule page " + page + " -> " + code + " " + bo.size() + "B");
                        if (code != 200) break;
                        JSONArray items = todItems(new JSONObject(bo.toString("UTF-8")), 0);
                        if (items == null || items.length() == 0) break;
                        ok = true;
                        for (int i = 0; i < items.length(); i++) {
                            JSONObject x = items.optJSONObject(i); if (x == null || !"GAME".equals(x.optString("contentType"))) continue;
                            JSONObject comp = x.optJSONObject("competition"), h = x.optJSONObject("homeTeam"), v = x.optJSONObject("visitorTeam");
                            // the game's TOD artwork (player wallpaper): resizer URL with {S} where the size goes
                            JSONObject im = x.optJSONObject("image"), w = im == null ? null : im.optJSONObject("wallpaper");
                            String wall = w == null || w.optString("id").isEmpty() ? "" : w.optString("imageResizerBaseUrl", "https://img.tod.tv") + "/resources/images/link/"
                                    + w.optString("id") + "/" + w.optString("mediaSettingsId") + "/" + w.optString("timeStamp") + "/" + w.optInt("x1") + ":" + w.optInt("y1")
                                    + ":" + w.optInt("x2") + ":" + w.optInt("y2") + "/{S}/" + w.optString("fullName");
                            out.put(new JSONObject().put("id", x.optString("id")).put("slug", x.optString("urlSlug"))
                                    .put("t", x.optString("matchStartTime", x.optString("matchDate"))).put("comp", comp == null ? "" : comp.optString("title"))
                                    .put("h", h == null ? "" : h.optString("name")).put("a", v == null ? "" : v.optString("name"))
                                    .put("hl", h == null ? "" : h.optString("logo")).put("al", v == null ? "" : v.optString("logo"))
                                    .put("cl", comp == null ? "" : comp.optString("logo")).put("cbg", comp == null ? "" : comp.optString("background"))
                                    .put("stad", comp == null ? "" : comp.optString("stadium")).put("w", wall)
                                    .put("st", x.optString("contentStatusType")));
                        }
                        if (items.length() < 20) break;
                    } catch (Throwable t) { Log.w(TAG, "todSchedule", t); break; }
                }
                js("window.onTod && onTod(" + JSONObject.quote(cb) + "," + (ok ? out.toString() : "null") + ")");
            }).start();
        }

        /**
         * GET soccer.highlightly.net/<path> off the UI thread (the API sends no CORS headers, and the key stays out of the page).
         * Answers onHl(cb, httpCode, requestsRemaining, body).
         */
        @JavascriptInterface
        public void hlGet(final String path, final String cb) {
            new Thread(() -> {
                HlResult r = hlRequest(MainActivity.this, path, 30000);   // shares the daily count (prefs) with the alert service
                int code = r.code; String rem = r.rem, body = r.body;
                Log.i(TAG, "hlGet " + path + " -> " + code + " remaining=" + rem);
                js("window.onHl && onHl(" + JSONObject.quote(cb) + "," + code + "," + JSONObject.quote(rem) + "," + JSONObject.quote(body) + ")");
            }).start();
        }

        /** Every match of a day from ESPN (see MainActivity.esDay). Answers onEs(cb, list or null). */
        @JavascriptInterface
        public void esDay(final String day, final String cb) {
            new Thread(() -> {
                JSONArray l = MainActivity.esDay(day, 30000);
                js("window.onEs && onEs(" + JSONObject.quote(cb) + "," + (l == null ? "null" : l.toString()) + ")");
            }).start();
        }

        /** An ESPN page (tables, line-ups), cut down to the fields named in keep (comma separated). Answers onEs(cb, json or null). */
        @JavascriptInterface
        public void esGet(final String path, final String keep, final String cb) {
            new Thread(() -> {
                EsResult r = esRequest(path, new java.util.HashSet<>(java.util.Arrays.asList(keep.split(","))), 30000);
                Log.i(TAG, "esGet " + path + " -> " + r.code + " " + r.err);
                js("window.onEs && onEs(" + JSONObject.quote(cb) + "," + (r.json == null ? "null" : r.json.toString()) + ")");
            }).start();
        }

        /**
         * YouTube search without an API key: reads the results page's ytInitialData and returns the videos as
         * [{id,title,ch,len,age}] to onYt(cb, json). Used to find highlights the free Highlightly plan hides.
         */
        @JavascriptInterface
        public void ytSearch(final String query, final String cb) { ytSearchWith(query, cb, "&sp=EgIIAw%3D%3D"); }   // uploaded this week

        /** Same, without the date filter (the search screen). */
        @JavascriptInterface
        public void ytSearchAll(final String query, final String cb) { ytSearchWith(query, cb, ""); }

        /** AI concierge: signed in to ChatGPT, or a Gemini key (both set on the phone page)? */
        @JavascriptInterface
        public boolean hasAi() { return Gpt.has(MainActivity.this) || Gemini.has(MainActivity.this); }

        /** AI concierge: one turn (Gemini's request format, see Gpt.route); the answer comes back to onAi(cb, json) */
        @JavascriptInterface
        public void ai(final String body, final String cb) {
            new Thread(() -> {
                JSONObject r = Gpt.route(MainActivity.this, body);   // ChatGPT plan first, Gemini when its limit is reached or it fails
                if (!r.optBoolean("ok")) Log.w(TAG, "ai: " + r.optString("error"));
                js("window.onAi && onAi(" + JSONObject.quote(cb) + "," + JSONObject.quote(r.toString()) + ")");
            }).start();
        }

        /**
         * Google Play app search (the web results page; the TV's Play Store shares nothing). Answers through onYt(cb, json)
         * with [{id, name, dev, icon, rating}]. The web page doesn't filter for TVs, so some results may be phone-only.
         */
        @JavascriptInterface
        public void playSearch(final String query, final String cb) {
            new Thread(() -> {
                JSONArray out = new JSONArray();
                try {
                    String gl = java.util.Locale.getDefault().getCountry();
                    String u = "https://play.google.com/store/search?q=" + java.net.URLEncoder.encode(query, "UTF-8") + "&c=apps&hl=en"
                            + (gl != null && gl.length() == 2 ? "&gl=" + gl : "");
                    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                    c.setConnectTimeout(15000); c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36");
                    c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
                    c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI");
                    JSONArray cand = new JSONArray();
                    playParse(AlertService.read(c.getInputStream()), cand);
                    // keep only apps Google Play offers for TVs (checked on each app's page, 6 at a time)
                    java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(6);
                    java.util.List<java.util.concurrent.Future<Boolean>> fs = new java.util.ArrayList<>();
                    for (int i = 0; i < cand.length(); i++) { final String id = cand.getJSONObject(i).getString("id"); fs.add(ex.submit(() -> playIsTv(id))); }
                    for (int i = 0; i < cand.length() && out.length() < 12; i++) {
                        try { if (fs.get(i).get(25, java.util.concurrent.TimeUnit.SECONDS)) out.put(cand.getJSONObject(i)); } catch (Exception e) { }
                    }
                    ex.shutdownNow();
                } catch (Throwable t) { Log.w(TAG, "playSearch", t); }
                Log.i(TAG, "playSearch '" + query + "' -> " + out.length());
                js("window.onYt && onYt(" + JSONObject.quote(cb) + "," + JSONObject.quote(out.toString()) + ")");
            }).start();
        }

        private void ytSearchWith(final String query, final String cb, final String filter) {
            new Thread(() -> {
                JSONArray out = new JSONArray();
                try {
                    String u = "https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(query, "UTF-8") + filter + "&hl=en&gl=US";
                    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                    c.setConnectTimeout(15000); c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36");
                    c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
                    c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI");
                    String html = AlertService.read(c.getInputStream());
                    int a = html.indexOf("var ytInitialData = ");
                    int b = a < 0 ? -1 : html.indexOf(";</script>", a);
                    if (b > a) ytWalk(new JSONObject(html.substring(a + 20, b)), out, 0);
                } catch (Throwable t) { Log.w(TAG, "ytSearch", t); }
                Log.i(TAG, "ytSearch '" + query + "' -> " + out.length());
                js("window.onYt && onYt(" + JSONObject.quote(cb) + "," + JSONObject.quote(out.toString()) + ")");
            }).start();
        }

        /** The favourite-team matches to watch (JSON list, see AlertService); starts the alert service when there are any. */
        @JavascriptInterface
        public void setAlerts(String json) {
            getSharedPreferences("lion", MODE_PRIVATE).edit().putString("alerts", json == null ? "[]" : json).apply();
            if (json != null && json.length() > 2 && !"off".equals(getSharedPreferences("lion", MODE_PRIVATE).getString("alertsOn", "")))
                AlertService.start(MainActivity.this);
        }

        @JavascriptInterface
        public boolean canOverlay() { return Settings.canDrawOverlays(MainActivity.this); }

        /** Grants "display over other apps" through the TV's own adb (same route as home-screen setup). Answers onOverlayResult(ok). */
        @JavascriptInterface
        public void grantOverlay() {
            new Thread(() -> {
                boolean ok = false;
                try {
                    AdbClient adb = AdbClient.connect("127.0.0.1", ADB_PORT, AdbClient.loadOrCreateKey(getFilesDir()), "lionhome@tv",
                            () -> js("window.onHomeWaiting && onHomeWaiting()"), 60000);
                    try { adb.shell("appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow"); } finally { adb.close(); }
                    ok = Settings.canDrawOverlays(MainActivity.this);
                } catch (Throwable t) { Log.w(TAG, "grantOverlay", t); }
                js("window.onOverlayResult && onOverlayResult(" + ok + ")");
            }).start();
        }

        /** Weekly restart when the screen goes off (AutoReboot). */
        @JavascriptInterface public boolean autoRebootOn() { return AutoReboot.isOn(MainActivity.this); }
        @JavascriptInterface public void setAutoReboot(boolean on) { AutoReboot.setOn(MainActivity.this, on); }
        @JavascriptInterface public int upDays() { return (int) AutoReboot.upDays(); }

        /** Is the remote-mic hook (VoiceHook accessibility service) switched on? */
        @JavascriptInterface
        public boolean micHookOn() {
            String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return s != null && s.contains(getPackageName() + "/" + VoiceHook.class.getName()) && !"off".equals(getSharedPreferences("lion", MODE_PRIVATE).getString("micHook", ""));
        }

        /** Switches the remote-mic hook on/off through the TV's own adb (apps can't enable accessibility services
         *  themselves). Answers onMicHookResult(ok, on). */
        @JavascriptInterface
        public void setMicHook(final boolean on) {
            new Thread(() -> {
                getSharedPreferences("lion", MODE_PRIVATE).edit().putString("micHook", on ? "on" : "off").apply();
                boolean ok = applyMicHook(on, 60000) && micHookOn() == on;
                js("window.onMicHookResult && onMicHookResult(" + ok + "," + on + ")");
            }).start();
        }

        /** Shows the ambient screen right now (any button closes it). */
        @JavascriptInterface
        public void showAmbient() { runOnUiThread(() -> startActivity(new Intent(MainActivity.this, AmbientDream.Preview.class))); }

        /** Is Lion Home's ambient screen the TV's screensaver? (pref "ambient"; secure settings may not be readable) */
        @JavascriptInterface
        public boolean ambientOn() {
            try {
                String c = Settings.Secure.getString(getContentResolver(), "screensaver_components");
                if (c != null) return c.startsWith(getPackageName() + "/");
            } catch (Throwable ignored) { }
            return "on".equals(getSharedPreferences("lion", MODE_PRIVATE).getString("ambient", ""));
        }

        /** Makes the ambient screen the TV's screensaver (or puts the previous one back), through the TV's own adb.
         *  preview = start it right away. Answers onAmbientResult(ok, on). */
        @JavascriptInterface
        public void setAmbient(final boolean on, final boolean preview) {
            new Thread(() -> {
                boolean ok = false;
                android.content.SharedPreferences p = getSharedPreferences("lion", MODE_PRIVATE);
                try {
                    AdbClient adb = AdbClient.connect("127.0.0.1", ADB_PORT, AdbClient.loadOrCreateKey(getFilesDir()), "lionhome@tv",
                            () -> js("window.onHomeWaiting && onHomeWaiting()"), 60000);
                    try {
                        String me = getPackageName() + "/.AmbientDream";
                        String cur = adb.shell("settings get secure screensaver_components").trim();
                        if (on) {
                            if (!cur.startsWith(getPackageName() + "/")) p.edit().putString("ambPrev", cur).apply();
                            adb.shell("settings put secure screensaver_components " + me + "; settings put secure screensaver_enabled 1");
                        } else {
                            String prev = p.getString("ambPrev", "");
                            if (prev.isEmpty() || "null".equals(prev) || prev.startsWith(getPackageName() + "/"))
                                adb.shell("settings delete secure screensaver_components");
                            else adb.shell("settings put secure screensaver_components " + prev);
                        }
                        ok = adb.shell("settings get secure screensaver_components").trim().startsWith(getPackageName() + "/") == on;
                    } finally { adb.close(); }
                    if (ok) p.edit().putString("ambient", on ? "on" : "").apply();
                } catch (Throwable t) { Log.w(TAG, "setAmbient", t); }
                if (ok && on && preview) showAmbient();
                js("window.onAmbientResult && onAmbientResult(" + ok + "," + on + ")");
            }).start();
        }

        /** Shows a sample alert card after delayMs (so it can be seen over another app). */
        @JavascriptInterface
        public void testAlert(long delayMs) {
            startForegroundService(new Intent(MainActivity.this, AlertService.class).putExtra("test", delayMs));
        }

        /** One app's own rows: its Continue Watching + its home-screen channel programs. */
        @JavascriptInterface
        public String getRowsFor(String pkg) {
            return "{\"wn\":" + queryRows("content://android.media.tv/watch_next_program", "last_engagement_time_utc_millis", pkg)
                    + ",\"pv\":" + queryRows("content://android.media.tv/preview_program", "weight", pkg) + "}";
        }

        @JavascriptInterface
        public void log(String msg) { Log.i(TAG, "js: " + msg); }

        // ------------------------------------------------ phone page, other TVs, updates (Phone.java)
        /** The address the QR code shows: http://<tv ip>:8765/#<key>, or "" without a network. */
        @JavascriptInterface
        public String phoneUrl() { return Phone.get(MainActivity.this).url(); }

        @JavascriptInterface
        public String versionName() { return Phone.get(MainActivity.this).myVer(); }

        /** Settings another TV offered (onSettingsOffer): yes applies them. */
        @JavascriptInterface
        public void answerOffer(boolean yes) { Phone.get(MainActivity.this).answerOffer(yes); }

        /** Looks for a newer Lion Home on the other TVs; answers onUpdateReady(ver, from) or onUpdateResult(msg). */
        @JavascriptInterface
        public void checkUpdates() { new Thread(() -> Phone.get(MainActivity.this).checkUpdate(true)).start(); }

        @JavascriptInterface
        public void installUpdate() { Phone.get(MainActivity.this).installUpdate(); }

        /** My List changed on this TV (already saved in pref "myList"): share it with the other TVs. */
        @JavascriptInterface
        public void listChanged() { Phone.get(MainActivity.this).syncList(); }

        /** Google's voice input (works with the remote's mic); the words come back to onVoice(text), "" if cancelled. */
        @JavascriptInterface
        public boolean voice() {
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search films, series, YouTube and apps");
            // two apps answer this on Google TV (which makes Android ask); Google's TV voice input is the one built for the remote's mic
            if (getPackageManager().resolveActivity(new Intent(i).setPackage("com.google.android.katniss"), 0) != null) i.setPackage("com.google.android.katniss");
            try { runOnUiThread(() -> { try { startActivityForResult(i, VOICE_REQ); } catch (Exception e) { Log.w(TAG, "voice", e); js("window.onVoice && onVoice('')"); } }); return true; }
            catch (Exception e) { return false; }
        }
    }

    /** After a restore: hand the screen to Google TV's home right away instead of waiting for the Home button. */
    private void openGoogleHome() {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (String p : HOME_BLOCKERS) {
            Intent i = new Intent(home).setPackage(p);
            if (getPackageManager().resolveActivity(i, 0) == null) continue;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try { startActivity(i); return; } catch (Exception e) { Log.w(TAG, "open " + p, e); }
        }
        try { startActivity(home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
    }

    /** Every app on this TV that can be opened, sorted by name (dock picker, phone page). */
    static JSONArray allApps(android.content.Context ctx, int size) {
        PackageManager pm = ctx.getPackageManager();
        java.util.TreeMap<String, JSONObject> byName = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        java.util.Set<String> seen = new java.util.HashSet<>();
        seen.add(ctx.getPackageName());
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                String pkg = ri.activityInfo.packageName;
                if (!seen.add(pkg)) continue;
                JSONObject o = appInfo(ctx, pkg, size);
                if (o != null) byName.put(o.optString("label") + "|" + pkg, o);
            }
        }
        if (seen.add(TV_SETTINGS)) { JSONObject o = appInfo(ctx, TV_SETTINGS, size); if (o != null) byName.put("Settings|" + TV_SETTINGS, o); }
        return new JSONArray(byName.values());
    }

    private JSONObject appInfo(String pkg, int iconSize) { return appInfo(this, pkg, iconSize); }

    /** label + package + icon for one installed app, or null if it isn't installed. */
    static JSONObject appInfo(android.content.Context ctx, String pkg, int iconSize) {
        PackageManager pm = ctx.getPackageManager();
        try {
            android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            JSONObject o = new JSONObject();
            o.put("pkg", pkg);
            o.put("label", TV_SETTINGS.equals(pkg) ? "Settings" : String.valueOf(pm.getApplicationLabel(ai)));
            o.put("installed", true);
            try { o.put("icon", iconOf(pm, ai, pkg, iconSize)); } catch (Exception ignored) {}
            return o;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        } catch (Exception e) {
            Log.w(TAG, "appInfo " + pkg, e);
            return null;
        }
    }

    /** app icons as PNG data URLs, made once per app version (drawing + PNG-encoding every app each time made Settings > Dock slow) */
    static final java.util.concurrent.ConcurrentHashMap<String, String> ICONS = new java.util.concurrent.ConcurrentHashMap<>();
    static String iconOf(PackageManager pm, android.content.pm.ApplicationInfo ai, String pkg, int size) throws Exception {
        long v = 0; try { v = pm.getPackageInfo(pkg, 0).lastUpdateTime; } catch (Exception ignored) {}
        String k = pkg + "|" + size + "|" + v, u = ICONS.get(k);
        if (u == null) { u = toDataUrl(pm.getApplicationIcon(ai), size); ICONS.put(k, u); }
        return u;
    }

    private boolean isInstalled(String pkg) {
        try { getPackageManager().getApplicationInfo(pkg, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    private boolean isEnabled(String pkg) {
        try {
            int st = getPackageManager().getApplicationEnabledSetting(pkg);
            return st == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT || st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        } catch (IllegalArgumentException notInstalled) { return false; }
    }

    /** the first "items" array in TOD's answer */
    private static JSONArray todItems(JSONObject o, int d) {
        if (o == null || d > 5) return null;
        JSONArray a = o.optJSONArray("items"); if (a != null) return a;
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) { Object v = o.opt(it.next()); if (v instanceof JSONObject) { JSONArray r = todItems((JSONObject) v, d + 1); if (r != null) return r; } }
        return null;
    }

    private static final String[] COLS = {
            "_id", "package_name", "title", "episode_title", "season_display_number", "episode_display_number",
            "type", "watch_next_type", "poster_art_uri", "thumbnail_uri", "intent_uri", "content_id",
            "internal_provider_id", "short_description", "long_description", "release_date",
            "last_playback_position_millis", "duration_millis", "last_engagement_time_utc_millis",
            "weight", "channel_id", "genre", "poster_art_aspect_ratio", "thumbnail_aspect_ratio"
    };

    /** Rows from the TV provider; onlyPkg limits them to one app (null = every app but us). */
    private String queryRows(String uri, String sortCol, String onlyPkg) {
        JSONArray out = new JSONArray();
        Cursor c = null;
        java.util.Map<String, Integer> perPkg = new java.util.TreeMap<>();
        try {
            c = getContentResolver().query(Uri.parse(uri), null, null, null, null);
            if (c == null) return out.toString();
            while (c.moveToNext()) {
                int pi = c.getColumnIndex("package_name");
                String rowPkg = pi < 0 ? null : c.getString(pi);
                if (rowPkg != null) perPkg.merge(rowPkg, 1, Integer::sum);
                if (rowPkg == null || rowPkg.equals(getPackageName()) || (onlyPkg != null && !onlyPkg.equals(rowPkg))) continue;
                JSONObject o = new JSONObject();
                for (String col : COLS) {
                    int idx = c.getColumnIndex(col);
                    if (idx < 0 || c.isNull(idx)) continue;
                    int t = c.getType(idx);
                    if (t == Cursor.FIELD_TYPE_INTEGER) o.put(col, c.getLong(idx));
                    else if (t == Cursor.FIELD_TYPE_STRING) o.put(col, c.getString(idx));
                }
                if (DEBUG_ROWS) Log.i(TAG, "row " + rowPkg + " " + o.optString("title") + " uri=" + o.optString("intent_uri") + " cid=" + o.optString("content_id") + " pid=" + o.optString("internal_provider_id"));
                out.put(o);
            }
        } catch (SecurityException se) {
            Log.w(TAG, "no permission for " + uri);
            return "{\"error\":\"permission\"}";
        } catch (Exception ex) {
            Log.w(TAG, "query failed " + uri, ex);
        } finally {
            if (c != null) c.close();
            Log.i(TAG, "rows in " + uri.substring(uri.lastIndexOf('/') + 1) + ": " + perPkg);
        }
        // sort descending by sortCol
        java.util.List<JSONObject> list = new java.util.ArrayList<>();
        for (int i = 0; i < out.length(); i++) list.add(out.optJSONObject(i));
        list.sort((a, b) -> Long.compare(b.optLong(sortCol, 0), a.optLong(sortCol, 0)));
        return new JSONArray(list).toString();
    }

    private static String toDataUrl(Drawable d, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        d.setBounds(0, 0, size, size);
        d.draw(cv);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, bos);
        return "data:image/png;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
    }
}
