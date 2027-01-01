package com.lion.home;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

/**
 * Favourite-team alerts over whatever is on screen: "kick-off in 10 min", goals and full time.
 * The page hands us the favourite matches (pref "alerts", see Bridge.setAlerts); while one of them is within a day we stay
 * alive as a quiet foreground service, and during a match we ask Highlightly for its league's scores every 4 minutes.
 * Pref "alertState" remembers what was already shown, so a restart never repeats an alert.
 */
public class AlertService extends Service {
    private static final String TAG = "LionAlerts";
    private static final String CH = "lion_alerts";
    private static final long MIN = 60_000L;
    private static final long POLL = 4 * MIN;
    static final String SPORTZX = "com.sportzx.live";
    private View prompt;
    private Handler bg, ui;
    private View shown;
    private long testUntil = 0;
    private final Runnable tick = this::work;

    static void start(Context c) {
        try { c.startForegroundService(new Intent(c, AlertService.class)); }
        catch (Throwable t) { Log.w(TAG, "start", t); }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        HandlerThread th = new HandlerThread("lion-alerts");
        th.start();
        bg = new Handler(th.getLooper());
        ui = new Handler(Looper.getMainLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CH, "Match alerts", NotificationManager.IMPORTANCE_MIN));
            Notification n = new Notification.Builder(this, CH).setSmallIcon(getApplicationInfo().icon)
                    .setContentTitle("Lion Home").setContentText("Following your teams' matches").setOngoing(true).build();
            if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(7, n);
        } catch (Throwable t) { Log.w(TAG, "startForeground", t); stopSelf(); return START_NOT_STICKY; }
        long test = intent == null ? -1 : intent.getLongExtra("test", -1);
        if (test >= 0) testLook = intent.getStringExtra("look");
        if (test >= 0) {
            testUntil = System.currentTimeMillis() + test + 62000;
            bg.postDelayed(() -> {
                try {
                    JSONObject m = new JSONObject().put("h", "Real Madrid").put("a", "Paris Saint Germain").put("lg", "Champions League").put("t", System.currentTimeMillis() + 15 * 60_000L)
                            .put("hl", "https://highlightly.net/soccer/images/teams/461175.png").put("al", "https://highlightly.net/soccer/images/teams/73119.png");
                    show(m, "pre", null, "", "15");
                    bg.postDelayed(() -> kickOff(m), 12000);
                    // then the in-match cards, so every look can be seen
                    bg.postDelayed(() -> show(m, "goal_h", new int[]{2, 1}, "63", ""), 36000);
                    bg.postDelayed(() -> show(m, "ft", new int[]{2, 1}, "", ""), 48000);
                } catch (Exception ignored) {}
            }, test);
        }
        bg.removeCallbacks(tick);
        bg.post(tick);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        bg.removeCallbacks(tick);
        bg.getLooper().quitSafely();
        super.onDestroy();
    }

    private SharedPreferences prefs() { return getSharedPreferences("lion", MODE_PRIVATE); }

    private void work() {
        long next = MIN;
        boolean keep = false;
        JSONArray list = new JSONArray();
        try {
            SharedPreferences p = prefs();
            if ("off".equals(p.getString("alertsOn", ""))) { wakeLater(null); stopSelf(); return; }
            list = new JSONArray(p.getString("alerts", "[]"));
            JSONObject st = new JSONObject(p.getString("alertState", "{}"));
            long now = System.currentTimeMillis();
            Map<String, JSONArray> got = new HashMap<>();
            for (int i = 0; i < list.length(); i++) {
                JSONObject m = list.getJSONObject(i);
                String id = m.getString("id");
                long t = m.getLong("t");
                JSONObject s = st.optJSONObject(id);
                if (s == null) { s = new JSONObject(); st.put(id, s); }
                if (s.optBoolean("done") || now > t + 4 * 60 * MIN) { s.put("done", true); continue; }
                if (t - now > 26 * 60 * MIN) continue;
                keep = true;
                if (!s.optBoolean("pre") && now >= t - 15 * MIN && now < t - 2 * MIN) {
                    s.put("pre", true);
                    long mins = Math.max(1, (t - now + 30_000) / MIN);
                    show(m, "pre", null, "", String.valueOf(mins));
                }
                if (!s.optBoolean("ko") && now >= t - 30_000 && now < t + 10 * MIN) { s.put("ko", true); s.put("pre", true); kickOff(m); }
                if (t > now) next = Math.min(next, Math.max(5_000, t - now - 20_000));   // wake right at kick-off
                long poll = "es".equals(m.optString("src")) ? MIN : POLL;   // ESPN has no daily cap: check every minute
                if (now >= t - 2 * MIN && now - s.optLong("polled") >= poll - 5000) {
                    boolean es = "es".equals(m.optString("src"));
                    String key = es ? "es|" + m.optString("day") : m.optString("lid") + "|" + m.optString("day");
                    if (!got.containsKey(key)) got.put(key, es ? fetchEs(m.optString("day")) : fetch(m.optString("lid"), m.optString("day")));
                    JSONArray data = got.get(key);
                    s.put("polled", now);
                    JSONObject live = null;
                    if (data != null) for (int k = 0; k < data.length(); k++) if (id.equals(String.valueOf(data.getJSONObject(k).opt("id")))) live = data.getJSONObject(k);
                    if (live != null) react(m, s, live);
                }
                if (now >= t - 2 * MIN) next = Math.min(next, Math.max(20_000, poll - (now - s.optLong("polled"))));
            }
            // forget finished matches
            JSONObject keepSt = new JSONObject();
            for (int i = 0; i < list.length(); i++) { String id = list.getJSONObject(i).getString("id"); if (st.has(id)) keepSt.put(id, st.get(id)); }
            p.edit().putString("alertState", keepSt.toString()).apply();
        } catch (Throwable t) { Log.w(TAG, "work", t); keep = true; }
        if (!keep && System.currentTimeMillis() < testUntil) { bg.postDelayed(tick, Math.max(1000, testUntil - System.currentTimeMillis())); return; }
        if (!keep) { Log.i(TAG, "no favourite match within a day: stopping"); wakeLater(list); stopSelf(); return; }
        bg.postDelayed(tick, next);
    }

    /** The service only lives within a day of a favourite match; this alarm starts it again 25 h before the next one,
     *  even if the launcher itself has been killed in the meantime. No later match (or alerts off): the alarm is cleared. */
    private void wakeLater(JSONArray list) {
        try {
            long now = System.currentTimeMillis(), at = Long.MAX_VALUE;
            if (list != null) for (int i = 0; i < list.length(); i++) {
                long t = list.getJSONObject(i).optLong("t");
                if (t - now > 26 * 60 * MIN) at = Math.min(at, t - 25 * 60 * MIN);
            }
            AlarmManager am = getSystemService(AlarmManager.class);
            PendingIntent pi = PendingIntent.getForegroundService(this, 71, new Intent(this, AlertService.class),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            if (at == Long.MAX_VALUE) am.cancel(pi);
            else { am.set(AlarmManager.RTC_WAKEUP, at, pi); Log.i(TAG, "next favourite match: back at " + new java.util.Date(at)); }
        } catch (Throwable t) { Log.w(TAG, "wakeLater", t); }
    }

    /** Compare the new state with what we last saw: goal, disallowed goal, full time. */
    private void react(JSONObject m, JSONObject s, JSONObject live) throws Exception {
        JSONObject state = live.optJSONObject("state");
        if (state == null) return;
        String desc = state.optString("description", "");
        JSONObject sco = state.optJSONObject("score");
        String cur = sco == null || sco.isNull("current") ? null : sco.optString("current", null);
        String clock = state.isNull("clock") ? "" : state.optString("clock", "");
        String was = s.has("sc") ? s.optString("sc") : null;
        if ("Not started".equals(desc)) s.put("seenPre", true);
        // for the launcher's live-score ticker (it reads alertState, so it needs no requests of its own)
        s.put("desc", desc); s.put("clock", clock);
        if (cur != null) s.put("cur", cur);
        if (cur != null) {
            // seen before kick-off: a goal in the first minutes still counts against 0-0
            int[] a = goals(cur), b = was != null ? goals(was) : s.optBoolean("seenPre") ? new int[]{0, 0} : null;
            if (b != null && a != null && (a[0] != b[0] || a[1] != b[1])) {
                show(m, a[0] > b[0] ? "goal_h" : a[1] > b[1] ? "goal_a" : "nogoal", a, clock, "");
            }
            s.put("sc", cur);
        }
        if (desc.startsWith("Finished") && !s.optBoolean("ft")) {
            s.put("ft", true); s.put("done", true);
            int[] a = cur == null ? null : goals(cur);
            show(m, "ft", a, "", "");
        } else if (desc.matches("Postponed|Cancelled|Abandoned|Suspended")) {
            s.put("done", true);
            show(m, "other", null, "", desc);
        }
    }

    private static int[] goals(String sc) {
        String[] x = sc.split("-");
        if (x.length != 2) return null;
        try { return new int[]{Integer.parseInt(x[0].trim()), Integer.parseInt(x[1].trim())}; } catch (Exception e) { return null; }
    }

    /** One Highlightly request (shared with the page's daily budget, tracked in prefs). */
    private JSONArray fetch(String lid, String day) {
        SharedPreferences p = prefs();
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        if (today.equals(p.getString("hlRemDay", "")) && p.getInt("hlRem", 100) <= 5) { Log.i(TAG, "daily requests nearly used up: skip"); return null; }
        try {
            String tz = java.util.TimeZone.getDefault().getID();
            MainActivity.HlResult r = MainActivity.hlRequest(this, "matches?leagueId=" + lid + "&date=" + day + "&timezone=" + URLEncoder.encode(tz, "UTF-8"), 30000);
            Log.i(TAG, "poll league " + lid + " " + day + " -> " + r.code + " remaining=" + r.rem);
            if (r.code != 200) return null;
            return new JSONObject(r.body).optJSONArray("data");
        } catch (Throwable t) { Log.w(TAG, "fetch", t); return null; }
    }

    /** One ESPN day (every match, no key, no daily cap) as [{id:"e<id>", state, …}]. */
    private JSONArray fetchEs(String day) {
        JSONArray l = MainActivity.esDay(day, 30000);
        Log.i(TAG, "poll ESPN " + day + " -> " + (l == null ? "no answer" : l.length() + " matches"));
        return l;
    }

    static String read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }

    private static Bitmap image(String u) {
        if (u == null || u.isEmpty()) return null;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(8000);
            return BitmapFactory.decodeStream(c.getInputStream());
        } catch (Throwable t) { return null; }
    }

    /** A club badge; on the dark cards the version made for dark backgrounds, where ESPN has one. */
    private Bitmap badge(String u) {
        String d = look() == 0 || look() >= 3 ? MainActivity.darkBadge(u) : null;
        Bitmap b = d == null ? null : image(d);
        return b != null ? b : image(u);
    }

    /** The alert as data for AlertCard. */
    private AlertCard.Ev ev(JSONObject m, String kind, int[] sc, String clock, String extra) {
        AlertCard.Ev e = new AlertCard.Ev();
        e.kind = kind; e.sc = sc; e.clock = clock == null ? "" : clock; e.extra = extra == null ? "" : extra;
        e.h = m.optString("h"); e.a = m.optString("a"); e.lg = m.optString("lg");
        long t = m.optLong("t", 0);
        if (t > 0) e.time = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(new java.util.Date(t));
        e.hb = badge(m.optString("hl")); e.ab = badge(m.optString("al"));
        return e;
    }

    /** Cover style gets the "Paper" card, Coverflow the "Island" (mockups-v2/x-alerts.html) */
    private int look() {
        String st = testLook != null && System.currentTimeMillis() < testUntil ? testLook : prefs().getString("style", "");
        if ("catalogue".equals(st)) return "1".equals(prefs().getString("ctDark", "")) ? 3 : 2;   // Catalogue: the caption strip (G3), light or dark
        if ("catalogue-light".equals(st)) return 2;
        if ("blocks".equals(st)) return 4;   // Blocks: a black block in the corner (AlertCard.buildBlocks)
        if ("catalogue-dark".equals(st) || "night".equals(st)) return 3;   // Night: the same strip, dark
        return "cover".equals(st) ? 1 : 0;
    }
    /** a test sequence can ask for either look ("cover" / "flow") */
    private String testLook;

    /** A quiet card for 9 seconds. It never takes focus, so the remote keeps working in the app underneath. */
    private void show(JSONObject m, String kind, int[] sc, String clock, String extra) {
        Log.i(TAG, "alert: " + kind + " " + m.optString("h") + " v " + m.optString("a") + (sc == null ? "" : " " + sc[0] + "-" + sc[1]) + " " + extra);
        if (toPage(m, kind, sc, clock, extra)) return;
        final AlertCard.Ev e = ev(m, kind, sc, clock, extra);
        ui.post(() -> {
            if (!Settings.canDrawOverlays(this)) { Toast.makeText(this, e.h + " v " + e.a + " · " + kind, Toast.LENGTH_LONG).show(); return; }
            WindowManager wm = getSystemService(WindowManager.class);
            if (shown != null) { try { wm.removeView(shown); } catch (Throwable ignored) {} shown = null; }
            AlertCard card = new AlertCard(this, e, look(), false);
            View box = card.root;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    // no FLAG_NOT_TOUCHABLE: Android caps such pass-through overlays at 80% opacity (TVs have no touch anyway)
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = card.gravity; lp.x = card.x; lp.y = card.y;
            box.setAlpha(0f);
            try { wm.addView(box, lp); } catch (Throwable t) { Log.w(TAG, "overlay", t); return; }
            shown = box;
            box.animate().alpha(1f).setDuration(300).start();
            ui.postDelayed(() -> box.animate().alpha(0f).setDuration(400).withEndAction(() -> {
                try { wm.removeView(box); } catch (Throwable ignored) {}
                if (shown == box) shown = null;
            }).start(), 9000);
        });
    }

    /** Blocks, with Lion in front: the alert goes to Lion's grey panel (bknote.js) instead of a card over it */
    private boolean toPage(JSONObject m, String kind, int[] sc, String clock, String extra) {
        if (look() != 4 || !MainActivity.front) return false;
        try {
            JSONObject j = new JSONObject().put("kind", kind).put("h", m.optString("h")).put("a", m.optString("a"))
                    .put("hs", AlertCard.shortName(m.optString("h"))).put("as", AlertCard.shortName(m.optString("a"))).put("lg", m.optString("lg"))
                    .put("clock", clock == null ? "" : clock).put("extra", extra == null ? "" : extra);
            long t = m.optLong("t", 0);
            if (t > 0) j.put("time", new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(new java.util.Date(t)));
            if (sc != null) j.put("sc", new JSONArray().put(sc[0]).put(sc[1]));
            boolean ok = MainActivity.toPage("window.onAlertNote && onAlertNote(" + JSONObject.quote(j.toString()) + ")");
            if (ok) Log.i(TAG, "alert: to Lion's panel");
            return ok;
        } catch (Exception ex) { return false; }
    }

    /** Kick-off: a card that takes the remote for 20 s. OK = Watch in SportzX, BACK = not now. Quiet card if SportzX is missing or already open. */
    private void kickOff(JSONObject m) {
        String line = m.optString("h") + " v " + m.optString("a");
        Intent go = getPackageManager().getLeanbackLaunchIntentForPackage(SPORTZX);
        if (go == null) go = getPackageManager().getLaunchIntentForPackage(SPORTZX);
        if (go == null || !Settings.canDrawOverlays(this)) { show(m, "ko", null, "", ""); return; }
        if (toPage(m, "ko", null, "", "")) return;   // Blocks with Lion in front: its panel asks instead
        if (sportzxOnTop()) { Log.i(TAG, "kick-off: already in SportzX"); return; }
        final Intent open = go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        final AlertCard.Ev ke = ev(m, "ko", null, "", "");
        Log.i(TAG, "kick-off card: " + line);
        ui.post(() -> {
            WindowManager wm = getSystemService(WindowManager.class);
            closePrompt();
            if (shown != null) { try { wm.removeView(shown); } catch (Throwable ignored) {} shown = null; }
            final int[] sel = {1};   // "Not now": a stray OK only closes the card
            final AlertCard card = new AlertCard(this, ke, look(), true);
            final AlertCard.Root box = card.root;
            box.keys = e -> {
                int k = e.getKeyCode();
                boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
                boolean mine = ok || k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                        || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
                if (!mine || sel[0] < 0) return false;
                if (e.getAction() != KeyEvent.ACTION_UP) return true;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) { sel[0] = k == KeyEvent.KEYCODE_DPAD_LEFT ? 0 : 1; card.paint(sel[0]); }
                else if (k == KeyEvent.KEYCODE_BACK) closePrompt();
                else if (ok) {
                    closePrompt();
                    if (sel[0] == 0) try { startActivity(open); } catch (Throwable t) { Log.w(TAG, "open SportzX", t); }
                }
                return true;
            };
            box.setFocusable(true); box.setFocusableInTouchMode(true);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = card.gravity; lp.x = card.x; lp.y = card.y;
            box.setAlpha(0f);
            try { wm.addView(box, lp); } catch (Throwable t) { Log.w(TAG, "kick-off overlay", t); return; }
            prompt = box;
            // grace period: for 2 s the remote still drives the app underneath (an OK already on its way lands there);
            // then the card takes the remote and shows "Not now" selected
            sel[0] = -1;
            ui.postDelayed(() -> {
                if (prompt != box) return;
                lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                try { wm.updateViewLayout(box, lp); } catch (Throwable t) { return; }
                sel[0] = 1; card.paint(1);
                box.requestFocus();
            }, 2000);
            box.animate().alpha(1f).setDuration(300).start();
            ui.postDelayed(() -> { if (prompt == box) closePrompt(); }, 20000);
        });
    }

    private void closePrompt() {
        View v = prompt; prompt = null;
        if (v == null) return;
        WindowManager wm = getSystemService(WindowManager.class);
        v.animate().alpha(0f).setDuration(250).withEndAction(() -> { try { wm.removeView(v); } catch (Throwable ignored) {} }).start();
    }

    /** Is SportzX on screen right now? Asked through the TV's own adb (an app can't see other apps' activities). */
    private boolean sportzxOnTop() {
        try {
            AdbClient adb = AdbClient.connect("127.0.0.1", 5555, AdbClient.loadOrCreateKey(getFilesDir()), "lionhome@tv", () -> {}, 5000);
            try { return adb.shell("dumpsys activity activities | grep -m1 topResumedActivity").contains(SPORTZX); }
            finally { adb.close(); }
        } catch (Throwable t) { Log.w(TAG, "top activity", t); return false; }
    }

}
