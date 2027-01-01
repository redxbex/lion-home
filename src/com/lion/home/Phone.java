package com.lion.home;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Lion Home on the local network (port 8765):
 *  - a settings page for the phone (assets/phone.html; its API needs the key shown in the TV's QR code),
 *  - other Lion Home TVs find each other by scanning the subnet (GET /v),
 *  - settings can be offered to another TV (POST /api/offer; that TV asks on screen before applying),
 *  - self-update: a TV that sees a newer Lion Home on another TV downloads its APK (GET /apk), checks it is the same app
 *    signed with the same key, then installs it through the TV's own adb when the person says so.
 */
final class Phone {
    private static final String TAG = "LionPhone";
    static final int PORT = 8765;
    /** Settings that belong to the person (copied between TVs, editable from the phone). */
    static final String[] SYNC = {"dock", "style", "favTeams", "tickPos", "alertsOn", "heroSrc", "hlKey", "hlKey2", "todLook", "ctDark", "prayOn", "prayCity", "aiKey", "aiLang", "aiMode", "cgTaste", "mpToken", "tmdbKey"};

    private static Phone inst;
    private final Context ctx;
    private volatile WeakReference<MainActivity> act = new WeakReference<>(null);
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final ScheduledExecutorService sched = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, JSONObject> peers = new ConcurrentHashMap<>();
    private volatile long scannedAt = 0;
    private volatile JSONObject offer = null;     // settings another TV offered, waiting for OK on this TV
    private volatile JSONObject update = null;    // {ver, code, from} once update.apk is downloaded and checked
    private volatile boolean checking = false;

    static synchronized Phone get(MainActivity a) {
        get((Context) a).act = new WeakReference<>(a);
        return inst;
    }

    /** Also started without the home screen, by RemoteHook/VoiceHook, so the phone page works over other apps. */
    static synchronized Phone get(Context c) {
        if (inst == null) { inst = new Phone(c.getApplicationContext()); inst.start();  AutoReboot.init(c); }
        return inst;
    }

    private Phone(Context c) { ctx = c; }

    private SharedPreferences prefs() { return ctx.getSharedPreferences("lion", Context.MODE_PRIVATE); }

    private void js(String code) { MainActivity a = act.get(); if (a != null) a.js(code); }

    private void start() {
        new Thread(() -> {
            try (ServerSocket ss = new ServerSocket()) {
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(PORT));
                Log.i(TAG, "listening on " + PORT);
                while (true) { Socket s = ss.accept(); pool.execute(() -> handle(s)); }
            } catch (Exception e) { Log.w(TAG, "server stopped", e); }
        }, "lion-http").start();
        // look for a newer Lion Home on the other TVs: 2 minutes after start, then every 6 hours
        sched.scheduleWithFixedDelay(() -> checkUpdate(false), 120, 6 * 3600, TimeUnit.SECONDS);
        // Movie Paradise (Ask Lion's taste): 90 s after start, then every 6 hours; it reads at most once every 20 h
        sched.scheduleWithFixedDelay(() -> MovieParadise.sync(ctx, false), 90, 6 * 3600, TimeUnit.SECONDS);
        // My List: catch up with the other TVs 45 s after start, then every 3 hours
        sched.scheduleWithFixedDelay(this::syncList, 45, 3 * 3600, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------ identity

    String key() {
        String k = prefs().getString("phoneKey", "");
        if (k.length() < 6) {
            String abc = "abcdefghjkmnpqrstuvwxyz23456789"; SecureRandom r = new SecureRandom(); StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(abc.charAt(r.nextInt(abc.length())));
            k = b.toString(); prefs().edit().putString("phoneKey", k).apply();
        }
        return k;
    }

    String url() { String ip = localIp(); return ip == null ? "" : "http://" + ip + ":" + PORT + "/#" + key(); }

    String tvName() {
        String n = null;
        try { n = Settings.Global.getString(ctx.getContentResolver(), Settings.Global.DEVICE_NAME); } catch (Exception ignored) {}
        return n == null || n.trim().isEmpty() ? Build.MANUFACTURER + " " + Build.MODEL : n.trim();
    }

    long myCode() { try { return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).getLongVersionCode(); } catch (Exception e) { return 0; } }
    String myVer() { try { return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName; } catch (Exception e) { return "?"; } }

    static String localIp() {
        try {
            String fallback = null;
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String n = ni.getName();
                    if (n.startsWith("wlan") || n.startsWith("eth")) return a.getHostAddress();
                    if (fallback == null) fallback = a.getHostAddress();
                }
            }
            return fallback;
        } catch (Exception e) { return null; }
    }

    // ------------------------------------------------------------------ settings

    JSONObject exportSettings() throws Exception {
        JSONObject o = new JSONObject();
        for (String k : SYNC) { String v = prefs().getString(k, ""); if (!v.isEmpty()) o.put(k, v); }
        return o;
    }

    /** Writes the given settings (only the SYNC keys) and lets the page refresh itself. */
    void applySettings(JSONObject s) {
        SharedPreferences.Editor e = prefs().edit();
        for (String k : SYNC) if (s.has(k)) e.putString(k, s.optString(k, ""));
        // a token removed: forget what was read with it; a new one (e.g. sent from another TV): read it soon
        if (s.has("mpToken") && s.optString("mpToken", "").isEmpty()) e.remove("mpTaste").remove("mpAt").remove("mpUser").remove("mpErr");
        e.apply();
        if (s.optString("mpToken", "").length() > 0 && prefs().getLong("mpAt", 0) == 0) new Thread(() -> MovieParadise.sync(ctx, false)).start();
        PrayerAlarm.schedule(ctx);
        js("window.onSettingsChanged && onSettingsChanged()");
    }

    void answerOffer(boolean yes) {
        JSONObject o = offer; offer = null;
        if (yes && o != null && o.optJSONObject("settings") != null) applySettings(o.optJSONObject("settings"));
    }

    // ------------------------------------------------------------------ other TVs

    /**
     * Finds the other Lion Home TVs. TVs seen before (pref "knownPeers") are asked first with generous timeouts, then the
     * whole subnet is swept. The sweep runs a second time if it found nothing: the first connect to a Wi-Fi neighbour
     * can stall on ARP, and a too-short timeout once made a TV report "up to date" while the other TV had a newer version.
     */
    synchronized void scan() {
        String me = localIp();
        if (me == null) { Log.w(TAG, "scan: no local IP"); return; }
        String base = me.substring(0, me.lastIndexOf('.') + 1);
        Map<String, JSONObject> found = new ConcurrentHashMap<>();
        java.util.List<String> known = new java.util.ArrayList<>();
        for (String ip : prefs().getString("knownPeers", "").split(","))
            if (!ip.isEmpty() && !ip.equals(me) && ip.startsWith(base)) known.add(ip);
        if (!known.isEmpty()) probeAll(known, found, 2000, 8);
        for (int pass = 0; pass < 2 && (pass == 0 || found.isEmpty()); pass++) {
            java.util.List<String> all = new java.util.ArrayList<>();
            for (int i = 1; i < 255; i++) { String ip = base + i; if (!ip.equals(me) && !found.containsKey(ip)) all.add(ip); }
            probeAll(all, found, pass == 0 ? 1000 : 2000, 64);
        }
        peers.clear(); peers.putAll(found); scannedAt = System.currentTimeMillis();
        if (!found.isEmpty()) {
            java.util.LinkedHashSet<String> keep = new java.util.LinkedHashSet<>(found.keySet());
            keep.addAll(known);
            java.util.List<String> list = new java.util.ArrayList<>(keep);
            prefs().edit().putString("knownPeers", String.join(",", list.subList(0, Math.min(8, list.size())))).apply();
        }
        Log.i(TAG, "peers: " + found.keySet() + " (known " + known + ")");
    }

    private void probeAll(java.util.List<String> ips, Map<String, JSONObject> found, int connectMs, int threads) {
        ExecutorService ex = Executors.newFixedThreadPool(threads);
        for (String ip : ips) ex.execute(() -> {
            try (Socket so = new Socket()) { so.connect(new InetSocketAddress(ip, PORT), connectMs); } catch (Exception e) { return; }
            try {
                JSONObject v = new JSONObject(httpGet("http://" + ip + ":" + PORT + "/v", 4000));
                if (ctx.getPackageName().equals(v.optString("app"))) { v.put("ip", ip); found.put(ip, v); }
            } catch (Exception ignored) {}
        });
        ex.shutdown();
        try { ex.awaitTermination(20, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
    }

    JSONArray peerList(boolean fresh) {
        if (fresh || System.currentTimeMillis() - scannedAt > 60000) scan();
        JSONArray a = new JSONArray(); for (JSONObject p : peers.values()) a.put(p); return a;
    }

    /** Sends this TV's settings to another Lion Home; that TV asks before applying them. */
    boolean sendTo(String ip) {
        try {
            if (!peers.containsKey(ip)) return false;    // only TVs we found ourselves
            JSONObject body = new JSONObject().put("from", tvName()).put("settings", exportSettings());
            HttpURLConnection c = (HttpURLConnection) new URL("http://" + ip + ":" + PORT + "/api/offer").openConnection();
            c.setConnectTimeout(3000); c.setReadTimeout(5000); c.setDoOutput(true); c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
            return c.getResponseCode() == 200;
        } catch (Exception e) { Log.w(TAG, "sendTo " + ip, e); return false; }
    }

    // ------------------------------------------------------------------ self-update from another TV

    File updateFile() { return new File(ctx.getExternalFilesDir(null), "update.apk"); }

    JSONObject updateInfo() { return update; }

    /** announce: tell the page the outcome either way (the menu's "Check for updates"); otherwise only when one is ready. */
    void checkUpdate(boolean announce) {
        if (checking) return;
        checking = true;
        try {
            scan();
            long mine = myCode();
            JSONObject best = null;
            for (JSONObject p : peers.values()) if (p.optLong("code") > mine && (best == null || p.optLong("code") > best.optLong("code"))) best = p;
            // GitHub's latest release counts too; on a tie the TV next door wins (faster)
            JSONObject gh = githubRelease();
            if (gh != null && gh.optLong("code") > mine && (best == null || gh.optLong("code") > best.optLong("code"))) best = gh;
            if (best == null) {
                if (announce && peers.isEmpty() && gh == null) js("window.onUpdateResult && onUpdateResult(" + JSONObject.quote("Couldn't reach GitHub and no other Lion Home TV was found. Check the internet, then try again. (This TV: " + myVer() + ")") + ")");
                else if (announce) js("window.onUpdateResult && onUpdateResult(" + JSONObject.quote("Lion Home is up to date (" + myVer() + ")") + ")");
                return;
            }
            if (update != null && update.optLong("code") == best.optLong("code") && updateFile().exists()) { announceUpdate(); return; }
            File tmp = new File(ctx.getExternalFilesDir(null), "update.part"), f = updateFile();
            boolean fromGh = best == gh;
            HttpURLConnection c = (HttpURLConnection) new URL(fromGh ? best.optString("url") : "http://" + best.optString("ip") + ":" + PORT + "/apk").openConnection();
            c.setConnectTimeout(fromGh ? 10000 : 4000); c.setReadTimeout(fromGh ? 60000 : 30000);
            c.setInstanceFollowRedirects(true);      // GitHub sends the file from its download host
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536]; int n; while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            PackageManager pm = ctx.getPackageManager();
            // Android 9 only reads an APK file's certificates for GET_SIGNATURES (signingInfo stays null with
            // GET_SIGNING_CERTIFICATES alone), which made the Mi Box refuse every update: ask for both
            int sf = PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES;
            PackageInfo got = pm.getPackageArchiveInfo(tmp.getPath(), sf);
            PackageInfo have = pm.getPackageInfo(ctx.getPackageName(), sf);
            boolean ok = got != null && ctx.getPackageName().equals(got.packageName) && got.getLongVersionCode() > mine
                    && sameSigner(got, have);
            if (!ok) {
                tmp.delete(); Log.w(TAG, "update from " + (fromGh ? "GitHub" : best.optString("ip")) + " rejected (not signed by us or not newer)");
                if (announce) js("window.onUpdateResult && onUpdateResult(" + JSONObject.quote(fromGh ? "The update on GitHub isn't signed like this Lion Home: not installed" : "The update on the other TV could not be checked") + ")");
                return;
            }
            f.delete(); tmp.renameTo(f);
            update = new JSONObject().put("ver", got.versionName).put("code", got.getLongVersionCode()).put("from", best.optString("name"));
            Log.i(TAG, "update ready: " + update);
            announceUpdate();
        } catch (Exception e) {
            Log.w(TAG, "checkUpdate", e);
            if (announce) js("window.onUpdateResult && onUpdateResult(\"Couldn't check for updates\")");
        } finally { checking = false; }
    }

    /** the downloaded APK is signed by the same key as this Lion Home (signingInfo, or the older signatures where it's missing) */
    @SuppressWarnings("deprecation")
    static boolean sameSigner(PackageInfo got, PackageInfo have) {
        if (got.signingInfo != null && have.signingInfo != null)
            return Arrays.equals(got.signingInfo.getApkContentsSigners(), have.signingInfo.getApkContentsSigners());
        Signature[] a = got.signatures, b = have.signatures;
        return a != null && b != null && a.length > 0 && Arrays.equals(a, b);
    }

    /** Releases live at github.com/GH_REPO: each one carries lion-home-<versionCode>.apk. */
    static final String GH_REPO = "redxbex/lion-home";

    /** the latest GitHub release as {code, ver, url, name:"GitHub"}, or null (offline, none yet, no APK in it) */
    private JSONObject githubRelease() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + GH_REPO + "/releases/latest").openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(10000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "LionHome");
            if (c.getResponseCode() != 200) { Log.i(TAG, "github release: http " + c.getResponseCode()); return null; }
            JSONObject r;
            try (InputStream in = c.getInputStream()) { r = new JSONObject(new String(readAll(in), "UTF-8")); }
            JSONArray as = r.optJSONArray("assets");
            if (as != null) for (int i = 0; i < as.length(); i++) {
                JSONObject a = as.getJSONObject(i);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^lion-home-(\\d+)\\.apk$").matcher(a.optString("name"));
                if (!m.find()) continue;
                return new JSONObject().put("code", Long.parseLong(m.group(1))).put("ver", r.optString("tag_name").replaceFirst("^v", ""))
                        .put("url", a.optString("browser_download_url")).put("name", "GitHub");
            }
            Log.i(TAG, "github release " + r.optString("tag_name") + " has no lion-home-<code>.apk");
        } catch (Exception e) { Log.w(TAG, "github release: " + e); }
        return null;
    }

    // ------------------------------------------------------------------ My List, shared between the TVs
    // pref "myList" = {"items":{"tt…":{t,n,p,b,l,y,d,r,g,tr,a}}, "del":{"tt…":ts}}; a = when it was added, del = when removed.
    // Merging keeps the newest of each, so adds and removals made on either TV (even while the other was off) end up on both.

    private static final long DEL_KEEP = 120L * 24 * 3600 * 1000;

    static JSONObject parseList(String s) {
        try { JSONObject o = new JSONObject(s == null || s.isEmpty() ? "{}" : s); return o; } catch (Exception e) { return new JSONObject(); }
    }

    static JSONObject mergeList(JSONObject x, JSONObject y) throws Exception {
        JSONObject items = new JSONObject(), del = new JSONObject();
        for (JSONObject src : new JSONObject[]{x, y}) {
            JSONObject it = src.optJSONObject("items"), d = src.optJSONObject("del");
            if (it != null) for (java.util.Iterator<String> k = it.keys(); k.hasNext(); ) {
                String id = k.next(); JSONObject v = it.optJSONObject(id); if (v == null) continue;
                JSONObject cur = items.optJSONObject(id);
                if (cur == null || v.optLong("a") > cur.optLong("a")) items.put(id, v);
            }
            if (d != null) for (java.util.Iterator<String> k = d.keys(); k.hasNext(); ) {
                String id = k.next(); if (d.optLong(id) > del.optLong(id)) del.put(id, d.optLong(id));
            }
        }
        long old = System.currentTimeMillis() - DEL_KEEP;
        for (String id : keysOf(items)) if (del.optLong(id) >= items.getJSONObject(id).optLong("a")) items.remove(id);
        for (String id : keysOf(del)) if (del.optLong(id) < old || items.has(id)) del.remove(id);
        return new JSONObject().put("items", items).put("del", del);
    }

    private static java.util.List<String> keysOf(JSONObject o) {
        java.util.List<String> l = new java.util.ArrayList<>(); for (java.util.Iterator<String> k = o.keys(); k.hasNext(); ) l.add(k.next()); return l;
    }

    /** A short fingerprint (ids + times) to tell whether a merge changed anything. */
    private static String listSig(JSONObject o) {
        java.util.TreeMap<String, Long> m = new java.util.TreeMap<>();
        JSONObject it = o.optJSONObject("items"), d = o.optJSONObject("del");
        if (it != null) for (String id : keysOf(it)) m.put("+" + id, it.optJSONObject(id) == null ? 0 : it.optJSONObject(id).optLong("a"));
        if (d != null) for (String id : keysOf(d)) m.put("-" + id, d.optLong(id));
        return m.toString();
    }

    /** Merges another TV's list into ours; tells the page if ours changed. Returns our merged list. */
    synchronized JSONObject takeList(JSONObject theirs) throws Exception {
        JSONObject mine = parseList(prefs().getString("myList", ""));
        JSONObject merged = mergeList(mine, theirs);
        if (!listSig(merged).equals(listSig(mine))) {
            prefs().edit().putString("myList", merged.toString()).apply();
            js("window.onListChanged && onListChanged()");
            Log.i(TAG, "my list updated from another TV: " + merged.optJSONObject("items").length() + " titles");
        }
        return merged;
    }

    /** Sends our list to every other Lion Home TV; each answers with its merged list, which we merge back. */
    void syncList() {
        pool.execute(() -> {
            try {
                if (System.currentTimeMillis() - scannedAt > 10 * 60000) scan();
                for (JSONObject p : peers.values()) {
                    String ip = p.optString("ip");
                    try {
                        HttpURLConnection c = (HttpURLConnection) new URL("http://" + ip + ":" + PORT + "/api/list").openConnection();
                        c.setConnectTimeout(3000); c.setReadTimeout(6000); c.setDoOutput(true); c.setRequestMethod("POST");
                        c.setRequestProperty("Content-Type", "application/json");
                        String body = parseList(prefs().getString("myList", "")).toString();
                        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes("UTF-8")); }
                        if (c.getResponseCode() == 200) {
                            try (InputStream in = c.getInputStream()) { takeList(new JSONObject(new String(readAll(in), "UTF-8"))); }
                        }
                    } catch (Exception e) { Log.w(TAG, "syncList " + ip + ": " + e); }
                }
            } catch (Exception e) { Log.w(TAG, "syncList", e); }
        });
    }

    /** Only other Lion Home TVs may push a list: the sender must answer /v as this app. */
    private boolean isPeer(String ip) {
        if (ip == null) return false;
        if (peers.containsKey(ip)) return true;
        try {
            JSONObject v = new JSONObject(httpGet("http://" + ip + ":" + PORT + "/v", 3000));
            if (!ctx.getPackageName().equals(v.optString("app"))) return false;
            v.put("ip", ip); peers.put(ip, v); return true;
        } catch (Exception e) { return false; }
    }

    private void announceUpdate() {
        JSONObject u = update;
        if (u != null) js("window.onUpdateReady && onUpdateReady(" + JSONObject.quote(u.optString("ver")) + "," + JSONObject.quote(u.optString("from")) + ")");
    }

    /**
     * Installs update.apk through the TV's own adb. The install restarts Lion Home, so the command runs detached
     * and opens Lion Home again afterwards. Answers onUpdateInstall(false, msg) only if it couldn't start.
     */
    void installUpdate() {
        pool.execute(() -> {
            File f = updateFile();
            if (update == null || !f.exists()) { js("window.onUpdateInstall && onUpdateInstall(false,'No update downloaded')"); return; }
            try {
                AdbClient adb = AdbClient.connect("127.0.0.1", 5555, AdbClient.loadOrCreateKey(ctx.getFilesDir()), "lionhome@tv",
                        () -> js("window.onHomeWaiting && onHomeWaiting()"), 60000);
                try {
                    String p = f.getAbsolutePath(), cmp = ctx.getPackageName() + "/.MainActivity";
                    // the system installer can't read app storage on Android 14 (fuse): the shell copies it to its own temp folder first
                    String t = "/data/local/tmp/lion-update.apk";
                    String r = adb.shell("cp \"" + p + "\" " + t + " && chmod 644 " + t + " && echo COPIED");
                    if (!r.contains("COPIED")) throw new Exception("copy failed: " + r.trim());
                    Log.i(TAG, "installing " + update);
                    // synchronous: background jobs die with this connection on the TV's adb. The install commits before
                    // Android restarts this app (which also cuts the connection); UpdatedReceiver opens Lion Home again.
                    String res = null;
                    try { res = adb.shell("pm install -r " + t + " 2>&1; rm -f " + t).trim(); }
                    catch (Exception cut) { Log.i(TAG, "connection ended during install (expected)"); }
                    if (res != null) {   // still running, so the install didn't happen
                        Log.w(TAG, "pm: " + res);
                        js("window.onUpdateInstall && onUpdateInstall(false," + JSONObject.quote("The update failed: " + (res.length() > 120 ? res.substring(0, 120) : res)) + ")");
                    }
                } finally { adb.close(); }
            } catch (Throwable t) {
                Log.w(TAG, "installUpdate", t);
                js("window.onUpdateInstall && onUpdateInstall(false," + JSONObject.quote("Couldn't start the update: " + t.getMessage()) + ")");
            }
        });
    }

    private JSONArray dumpRows(String uri, String pkg) {
        JSONArray out = new JSONArray();
        try (android.database.Cursor c = ctx.getContentResolver().query(android.net.Uri.parse(uri), null, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                int pi = c.getColumnIndex("package_name");
                if (pi < 0 || !pkg.equals(c.getString(pi))) continue;
                JSONObject o = new JSONObject();
                for (int i = 0; i < c.getColumnCount(); i++) {
                    int t = c.getType(i);
                    if (t == android.database.Cursor.FIELD_TYPE_INTEGER) o.put(c.getColumnName(i), c.getLong(i));
                    else if (t == android.database.Cursor.FIELD_TYPE_STRING) o.put(c.getColumnName(i), c.getString(i));
                    else if (t == android.database.Cursor.FIELD_TYPE_BLOB) o.put(c.getColumnName(i), "<blob " + c.getBlob(i).length + ">");
                }
                out.put(o);
            }
        } catch (Exception e) { out.put(String.valueOf(e)); }
        return out;
    }

    // ------------------------------------------------------------------ phone remote

    static final Map<String, Integer> REMOTE_KEYS = new HashMap<>();
    static {
        String[] k = {"up","19","down","20","left","21","right","22","ok","23","back","4","home","3","menu","82","volup","24","voldown","25",
                "mute","164","play","85","del","67","enter","160","rew","89","ff","90"};
        for (int i = 0; i < k.length; i += 2) REMOTE_KEYS.put(k[i], Integer.parseInt(k[i + 1]));
    }
    private final java.util.concurrent.LinkedBlockingQueue<String> remoteQ = new java.util.concurrent.LinkedBlockingQueue<>();
    private final ExecutorService remoteEx = Executors.newSingleThreadExecutor();
    private AdbClient remoteAdb;

    /** Queues a key code ("19") or text ("Tabc"); everything waiting is sent in one shell command, in order. */
    private void remoteQueue(String op) {
        remoteQ.add(op);
        remoteEx.execute(() -> {
            java.util.List<String> ops = new java.util.ArrayList<>();
            remoteQ.drainTo(ops);
            if (ops.isEmpty()) return;
            StringBuilder cmd = new StringBuilder(), keys = new StringBuilder();
            for (String o : ops) {
                if (o.startsWith("T")) {
                    if (keys.length() > 0) { cmd.append("input keyevent").append(keys).append(";"); keys.setLength(0); }
                    String t = o.substring(1).replace(" ", "%s").replace("'", "'\\''");
                    cmd.append("input text '").append(t).append("';");
                } else keys.append(' ').append(o);
            }
            if (keys.length() > 0) cmd.append("input keyevent").append(keys).append(";");
            for (int i = 0; i < 2; i++) {
                try {
                    if (remoteAdb == null) remoteAdb = AdbClient.connect("127.0.0.1", 5555, AdbClient.loadOrCreateKey(ctx.getFilesDir()), "lionhome@tv", () -> { }, 5000);
                    remoteAdb.shell(cmd.toString());
                    return;
                } catch (Throwable t) {
                    if (remoteAdb != null) remoteAdb.close();
                    remoteAdb = null;
                    if (i == 1) Log.w(TAG, "remote: " + cmd, t);
                }
            }
        });
    }

    // ------------------------------------------------------------------ HTTP

    private void handle(Socket s) {
        try (Socket so = s) {
            so.setSoTimeout(20000);
            InputStream in = new BufferedInputStream(so.getInputStream());
            String line = readLine(in);
            if (line == null) return;
            String[] p = line.split(" ");
            if (p.length < 2) return;
            Map<String, String> h = new HashMap<>();
            String l;
            while ((l = readLine(in)) != null && !l.isEmpty()) {
                int i = l.indexOf(':');
                if (i > 0) h.put(l.substring(0, i).trim().toLowerCase(Locale.US), l.substring(i + 1).trim());
            }
            int len = 0;
            try { len = Integer.parseInt(h.getOrDefault("content-length", "0")); } catch (Exception ignored) {}
            if (len < 0 || len > 512 * 1024) { send(so.getOutputStream(), 413, "text/plain", "too big"); return; }
            byte[] body = new byte[len];
            for (int off = 0; off < len; ) { int n = in.read(body, off, len - off); if (n < 0) break; off += n; }
            String target = p[1], path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
            if ("POST".equals(p[0]) && "/api/list".equals(path)) {       // another TV's My List: merge, answer with ours
                if (!isPeer(so.getInetAddress().getHostAddress())) { send(so.getOutputStream(), 403, "application/json", "{\"error\":\"peer\"}"); return; }
                send(so.getOutputStream(), 200, "application/json", takeList(new JSONObject(new String(body, "UTF-8"))).toString());
                return;
            }
            route(p[0], path, query(query), h, new String(body, "UTF-8"), so.getOutputStream());
        } catch (Exception e) { Log.w(TAG, "http", e); }
    }

    private void route(String method, String path, Map<String, String> q, Map<String, String> h, String body, OutputStream out) throws Exception {
        if ("GET".equals(method) && ("/".equals(path) || "/index.html".equals(path))) {
            try (InputStream in = ctx.getAssets().open("phone.html")) { send(out, 200, "text/html; charset=utf-8", readAll(in)); }
            return;
        }
        if ("GET".equals(method) && "/v".equals(path)) {
            send(out, 200, "application/json", new JSONObject().put("app", ctx.getPackageName()).put("code", myCode()).put("ver", myVer()).put("name", tvName()).toString());
            return;
        }
        if ("GET".equals(method) && "/apk".equals(path)) {
            File f = new File(ctx.getPackageCodePath());
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.android.package-archive\r\nContent-Length: " + f.length() + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
            try (InputStream in = new FileInputStream(f)) { byte[] buf = new byte[65536]; int n; while ((n = in.read(buf)) > 0) out.write(buf, 0, n); }
            out.flush();
            return;
        }
        if ("POST".equals(method) && "/api/offer".equals(path)) {
            // no key: anyone on the Wi-Fi can offer, but nothing changes until someone presses OK on this TV
            JSONObject o = new JSONObject(body);
            if (o.optJSONObject("settings") == null) { send(out, 400, "text/plain", "no settings"); return; }
            offer = o;
            String from = o.optString("from", "another TV");
            js("window.onSettingsOffer && onSettingsOffer(" + JSONObject.quote(from.length() > 40 ? from.substring(0, 40) : from) + ")");
            send(out, 200, "application/json", "{\"ok\":true}");
            return;
        }
        if (!path.startsWith("/api/")) { send(out, 404, "text/plain", "not found"); return; }
        if (!key().equals(h.get("x-lion-key"))) { send(out, 403, "application/json", "{\"error\":\"key\"}"); return; }

        switch (method + " " + path) {
            case "GET /api/state": send(out, 200, "application/json", state().toString()); return;
            case "POST /api/set": {
                JSONObject s = new JSONObject(body), keep = new JSONObject();
                for (String k : SYNC) if (s.has(k)) keep.put(k, s.optString(k, ""));
                applySettings(keep);
                send(out, 200, "application/json", "{\"ok\":true}");
                return;
            }
            case "POST /api/aiTest": send(out, 200, "application/json", Gemini.test(ctx).toString()); return;   // after a Gemini key is saved
            case "POST /api/gptStart": send(out, 200, "application/json", Gpt.start(ctx).toString()); return;   // the ChatGPT sign-in address for the phone
            case "POST /api/gptFinish": send(out, 200, "application/json", Gpt.finish(ctx, new JSONObject(body).optString("url")).toString()); return;
            case "POST /api/gptOut": send(out, 200, "application/json", Gpt.signOut(ctx).toString()); return;
            case "POST /api/gptModel": {   // this TV only (not in SYNC: each TV signs in by itself)
                JSONObject g = new JSONObject(body);   // {model} and/or {effort}
                android.content.SharedPreferences.Editor e = prefs().edit();
                if (g.has("model")) e.putString("gptModel", g.optString("model"));
                if (g.has("effort")) e.putString("gptEffort", g.optString("effort"));
                e.apply();
                send(out, 200, "application/json", Gpt.status(ctx).toString());
                return;
            }
            case "POST /api/mpTest": send(out, 200, "application/json", MovieParadise.test(ctx).toString()); return;   // after a Movie Paradise token is saved
            case "GET /api/teams": send(out, 200, "application/json", teams(q.getOrDefault("q", ""), "1".equals(q.get("online"))).toString()); return;
            case "GET /api/peers": send(out, 200, "application/json", peerList("1".equals(q.get("fresh"))).toString()); return;
            case "POST /api/send": {
                boolean ok = sendTo(new JSONObject(body).optString("ip"));
                send(out, 200, "application/json", "{\"ok\":" + ok + "}");
                return;
            }
            case "GET /api/mylist": send(out, 200, "application/json", parseList(prefs().getString("myList", "")).toString()); return;
            case "POST /api/mylist": {   // {add:{id,t,n,p,b,l,y,d,r,g,tr}} or {remove:"tt…"}: same merge as the TVs, then shared with them
                JSONObject b = new JSONObject(body), change = new JSONObject();
                long now = System.currentTimeMillis();
                JSONObject add = b.optJSONObject("add");
                String rm = b.optString("remove", "");
                if (add != null && add.optString("id").matches("tt\\d+")) {
                    JSONObject it = new JSONObject();
                    for (String k : new String[]{"t", "n", "p", "b", "l", "y", "d", "r", "tr"}) it.put(k, add.optString(k, ""));
                    if (!"movie".equals(it.optString("t")) && !"series".equals(it.optString("t"))) it.put("t", "movie");
                    JSONArray g = add.optJSONArray("g"); it.put("g", g == null ? new JSONArray() : g);
                    it.put("a", now);
                    change.put("items", new JSONObject().put(add.optString("id"), it));
                } else if (rm.matches("tt\\d+")) {
                    change.put("del", new JSONObject().put(rm, now));
                } else { send(out, 400, "application/json", "{\"error\":\"bad\"}"); return; }
                JSONObject merged = takeList(change);
                syncList();
                send(out, 200, "application/json", merged.toString());
                return;
            }
            case "POST /api/search": {
                String sq = new JSONObject(body).optString("q", "").trim();
                if (sq.length() > 80) sq = sq.substring(0, 80);
                if (!sq.isEmpty()) js("window.onPhoneSearch && onPhoneSearch(" + JSONObject.quote(sq) + ")");
                send(out, 200, "application/json", "{\"ok\":true}");
                return;
            }
            case "POST /api/ask": {   // "Ask Lion" box: typed or phone-keyboard voice (Darija works there, not on the remote)
                String aq = new JSONObject(body).optString("q", "").trim();
                if (aq.length() > 300) aq = aq.substring(0, 300);
                if (!aq.isEmpty()) {
                    // the answer shows on Lion Home: bring it up if another app is open (allowed with the overlay permission)
                    if (!MainActivity.front) try { ctx.startActivity(new android.content.Intent(ctx, MainActivity.class)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); } catch (Exception ignored) {}
                    js("window.onPhoneAsk && onPhoneAsk(" + JSONObject.quote(aq) + ")");
                }
                send(out, 200, "application/json", "{\"ok\":true}");
                return;
            }
            case "GET /api/rows": {   // every column of one app's TV-provider rows (channels, home-screen programs, Continue Watching)
                String pkg = q.getOrDefault("pkg", "");
                JSONObject r = new JSONObject();
                for (String u : new String[]{"channel", "preview_program", "watch_next_program"}) r.put(u, dumpRows("content://android.media.tv/" + u, pkg));
                send(out, 200, "application/json", r.toString());
                return;
            }
            case "POST /api/key": {   // {k:"up"} — the phone remote
                Integer code = REMOTE_KEYS.get(new JSONObject(body).optString("k"));
                if (code == null) { send(out, 400, "application/json", "{\"error\":\"bad\"}"); return; }
                remoteQueue(String.valueOf(code));
                send(out, 200, "application/json", "{\"ok\":true}");
                return;
            }
            case "POST /api/text": {   // {t:"abc"} typed into whatever has focus on the TV
                String t = new JSONObject(body).optString("t", "");
                StringBuilder ok = new StringBuilder();
                for (char c : t.toCharArray()) if (c >= 32 && c < 127) ok.append(c);
                if (ok.length() > 0) remoteQueue("T" + ok);
                send(out, 200, "application/json", new JSONObject().put("ok", true).put("dropped", t.length() - ok.length()).toString());
                return;
            }
            case "POST /api/testAlert":
                ctx.startForegroundService(new Intent(ctx, AlertService.class).putExtra("test", 4000L));
                send(out, 200, "application/json", "{\"ok\":true}");
                return;
            case "POST /api/checkUpdate":
                checkUpdate(false);
                send(out, 200, "application/json", new JSONObject().put("update", update == null ? JSONObject.NULL : update).toString());
                return;
            case "POST /api/installUpdate":
                installUpdate();
                send(out, 200, "application/json", "{\"ok\":true}");
                return;
        }
        send(out, 404, "application/json", "{\"error\":\"unknown\"}");
    }

    private JSONObject state() throws Exception {
        JSONObject s = new JSONObject();
        s.put("name", tvName()).put("ver", myVer()).put("code", myCode()).put("ip", localIp());
        s.put("settings", exportSettings());
        s.put("apps", MainActivity.allApps(ctx, 72));
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        s.put("hlRem", today.equals(prefs().getString("hlRemDay", "")) ? prefs().getInt("hlRem", -1) : -1);   // only today's count means anything
        s.put("keyIsDefault", prefs().getString("hlKey", "").isEmpty());
        s.put("hlBuiltIn", !MainActivity.HL_KEY.isEmpty());
        s.put("canOverlay", Settings.canDrawOverlays(ctx));
        s.put("prayer", PrayerAlarm.json(ctx));
        s.put("aiModel", prefs().getString("aiModel", ""));
        s.put("gpt", Gpt.status(ctx));
        JSONObject mp = new JSONObject().put("user", prefs().getString("mpUser", "")).put("at", prefs().getLong("mpAt", 0)).put("err", prefs().getString("mpErr", ""));
        try { JSONObject t = new JSONObject(prefs().getString("mpTaste", "{}"));
            mp.put("rated", t.optJSONArray("rated") == null ? 0 : t.getJSONArray("rated").length()).put("watched", t.optJSONArray("watched") == null ? 0 : t.getJSONArray("watched").length())
              .put("wl", t.optJSONArray("wl") == null ? 0 : t.getJSONArray("wl").length()); } catch (Exception ignored) {}
        s.put("mp", mp);
        s.put("update", update == null ? JSONObject.NULL : update);
        return s;
    }

    /** Teams the launcher already knows (from its synced leagues: free); online=true asks Highlightly (1 request, exact names). */
    private JSONArray teams(String q, boolean online) throws Exception {
        String n = norm(q);
        JSONArray out = new JSONArray();
        if (n.length() < 2) return out;
        if (!online) {
            JSONArray known = new JSONArray(prefs().getString("knownTeams", "[]"));
            for (int i = 0; i < known.length() && out.length() < 30; i++) {
                JSONObject t = known.optJSONObject(i);
                if (t != null && norm(t.optString("name")).contains(n)) out.put(t);
            }
            return out;
        }
        // ESPN's search first (free, finds partial names); Highlightly if ESPN doesn't answer or doesn't know the team
        MainActivity.EsResult f = MainActivity.esRequest("common/v3/search?type=team&sport=soccer&limit=30&query=" + java.net.URLEncoder.encode(q.trim(), "UTF-8"),
                new java.util.HashSet<>(java.util.Arrays.asList("items", "id", "displayName", "defaultLeagueSlug")), 15000);
        JSONArray found = f.json instanceof JSONObject ? ((JSONObject) f.json).optJSONArray("items") : null;
        for (int i = 0; found != null && i < found.length() && out.length() < 20; i++) {
            JSONObject t = found.optJSONObject(i);
            String name = t == null ? "" : t.optString("displayName"), lg = t == null ? "" : t.optString("defaultLeagueSlug");
            // men's first teams only: ESPN's women's leagues have a "w" in their address (eng.w.1, uefa.wchampions)
            if (name.isEmpty() || !norm(name).contains(n) || lg.matches(".*(\\.w\\.|\\.w[a-z]*(champions|world|cup|euro|cq)|\\.w$|nwsl|women|femenin|reina|shebelieves|ncaa|youth|u1\\d|u2\\d).*") || name.matches(".*\\bU\\d\\d\\b.*")) continue;
            String id = t.optString("id");
            out.put(new JSONObject().put("id", "e" + id).put("name", name).put("logo", "https://a.espncdn.com/combiner/i?img=/i/teamlogos/soccer/500/" + id + ".png&w=200&h=200")
                    .put("lg", lg.startsWith("fifa.") || lg.startsWith("caf.nations") || lg.startsWith("uefa.nations") ? "National team" : "Club"));
        }
        if (out.length() > 0) return out;
        MainActivity.HlResult r = MainActivity.hlRequest(ctx, "teams?limit=20&name=" + java.net.URLEncoder.encode(q.trim(), "UTF-8"), 20000);
        JSONArray data = r.code == 200 ? new JSONObject(r.body).optJSONArray("data") : new JSONArray();
        for (int i = 0; data != null && i < data.length(); i++) {
            JSONObject t = data.optJSONObject(i);
            if (t == null || t.optString("name").matches("(?i).*\\b(women|womens|ladies|femenin\\w*|f[eé]minin\\w*|frauen|damen|wfc)\\b.*")) continue;
            out.put(new JSONObject().put("id", t.optLong("id")).put("name", t.optString("name")).put("logo", t.optString("logo", ""))
                    .put("lg", "national".equals(t.optString("type")) ? "National team" : "Club"));
        }
        return out;
    }

    private static String norm(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    // ------------------------------------------------------------------ small helpers

    private static Map<String, String> query(String q) {
        Map<String, String> m = new HashMap<>();
        for (String kv : q.split("&")) {
            int i = kv.indexOf('=');
            if (i <= 0) continue;
            try { m.put(URLDecoder.decode(kv.substring(0, i), "UTF-8"), URLDecoder.decode(kv.substring(i + 1), "UTF-8")); } catch (Exception ignored) {}
        }
        return m;
    }

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) return null;
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    private static void send(OutputStream out, int code, String type, String body) throws Exception { send(out, code, type, body.getBytes("UTF-8")); }

    private static void send(OutputStream out, int code, String type, byte[] body) throws Exception {
        String st = code == 200 ? "OK" : code == 403 ? "Forbidden" : code == 404 ? "Not Found" : "Error";
        out.write(("HTTP/1.1 " + code + " " + st + "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        out.write(body);
        out.flush();
    }

    static String httpGet(String u, int timeout) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(timeout); c.setReadTimeout(timeout);
        try (InputStream in = c.getInputStream()) { return new String(readAll(in), "UTF-8"); }
    }
}
