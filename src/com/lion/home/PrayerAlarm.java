package com.lion.home;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Calendar;
import java.util.TimeZone;

/**
 * Prayer-time alerts: one exact alarm for the next prayer (sunrise is shown, never alerted). When it fires, Lion Home shows its own
 * alert if it is in front (Cover: the clipping, Coverflow: the corner card), otherwise a card over the app on screen for 15 s.
 * Prefs: prayOn ("off" = no alerts), prayCity (a Prayer.CITIES name, default Marrakech).
 */
public final class PrayerAlarm extends BroadcastReceiver {
    static final String TAG = "LionHome";
    static final String ACT = "com.lion.home.PRAYER";
    private static View shown;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("lion", Context.MODE_PRIVATE); }
    static String city(Context c) { String s = prefs(c).getString("prayCity", ""); return s.isEmpty() ? "Marrakech" : s; }
    static boolean on(Context c) { return !"off".equals(prefs(c).getString("prayOn", "")); }

    /** minutes after midnight for the six times on the day `dayOffset` days from today */
    static int[] day(Context c, int dayOffset) {
        Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_MONTH, dayOffset);
        double[] p = Prayer.city(city(c));
        return Prayer.times(k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH), p[0], p[1], p[2], TimeZone.getDefault(), null);
    }

    /** for the page and the phone: today's and tomorrow's times */
    static JSONObject json(Context c) {
        JSONObject o = new JSONObject();
        try {
            JSONArray t = new JSONArray(), m = new JSONArray(), n = new JSONArray(), a = new JSONArray();
            for (int v : day(c, 0)) t.put(v);
            for (int v : day(c, 1)) m.put(v);
            for (int i = 0; i < 6; i++) { n.put(Prayer.NAMES[i]); a.put(Prayer.AR[i]); }
            JSONArray cities = new JSONArray(); for (Object[] x : Prayer.CITIES) cities.put(x[0]);
            o.put("city", city(c)).put("on", on(c)).put("today", t).put("tomorrow", m).put("names", n).put("ar", a).put("cities", cities);
        } catch (Exception ignored) {}
        return o;
    }

    /** the next prayer (not sunrise) after now: {millis, index} */
    static long[] next(Context c) {
        long now = System.currentTimeMillis();
        for (int off = 0; off <= 1; off++) {
            int[] t = day(c, off);
            Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_MONTH, off);
            k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
            for (int i = 0; i < 6; i++) {
                if (i == 1) continue;
                long at = k.getTimeInMillis() + t[i] * 60_000L;
                if (at > now + 5_000) return new long[]{at, i};
            }
        }
        return null;
    }

    static void schedule(Context c) {
        try {
            Context app = c.getApplicationContext();
            AlarmManager am = app.getSystemService(AlarmManager.class);
            PendingIntent pi = PendingIntent.getBroadcast(app, 41, new Intent(app, PrayerAlarm.class).setAction(ACT),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
            if (!on(app)) return;
            long[] n = next(app);
            if (n == null) return;
            boolean exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n[0], pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n[0], pi);
            Log.i(TAG, "prayer alarm: " + Prayer.NAMES[(int) n[1]] + " at " + new java.util.Date(n[0]) + (exact ? "" : " (inexact)"));
        } catch (Throwable t) { Log.w(TAG, "prayer schedule", t); }
    }

    @Override public void onReceive(Context c, Intent in) {
        String act = in == null ? null : in.getAction();
        if (ACT.equals(act) || "com.lion.home.PRAYER_TEST".equals(act)) {
            try {
                if (on(c) || "com.lion.home.PRAYER_TEST".equals(act)) fire(c.getApplicationContext(), in.getIntExtra("i", -1));
            } catch (Throwable t) { Log.w(TAG, "prayer fire", t); }
        }
        schedule(c);
    }

    /** which prayer is it now (the one whose time is within the last 3 minutes), or the test's */
    private static void fire(Context c, int forced) {
        int[] t = day(c, 0);
        Calendar k = Calendar.getInstance();
        int nowMin = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        int i = forced;
        if (i < 0) for (int j = 0; j < 6; j++) if (j != 1 && nowMin >= t[j] && nowMin - t[j] <= 3) i = j;
        if (i < 0) return;
        int nx = -1; for (int j = i + 1; j < 6; j++) if (j != 1) { nx = j; break; }
        String name = Prayer.NAMES[i], ar = Prayer.AR[i], at = Prayer.hm(t[i]), city = city(c);
        String after = nx >= 0 ? Prayer.NAMES[nx] + " at " + Prayer.hm(t[nx]) : "Fajr at " + Prayer.hm(day(c, 1)[0]);
        Log.i(TAG, "prayer: " + name + " " + at);
        if (MainActivity.front && MainActivity.self != null && MainActivity.self.get() != null) {
            MainActivity a = MainActivity.self.get();
            a.js("window.onPrayer && onPrayer(" + JSONObject.quote(name) + "," + JSONObject.quote(ar) + "," + JSONObject.quote(at) + ","
                    + JSONObject.quote(city) + "," + JSONObject.quote(after) + ")");
            return;
        }
        overlay(c, name, ar, at + "  ·  " + city + "  ·  " + after);
    }

    /** the Coverflow corner card, drawn natively over whatever is on screen; never takes focus */
    private static void overlay(Context c, String name, String ar, String line) {
        Handler ui = new Handler(Looper.getMainLooper());
        ui.post(() -> {
            if (!Settings.canDrawOverlays(c)) return;
            WindowManager wm = c.getSystemService(WindowManager.class);
            if (shown != null) { try { wm.removeView(shown); } catch (Throwable ignored) {} shown = null; }
            float d = c.getResources().getDisplayMetrics().density;
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(LinearLayout.HORIZONTAL); box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding((int) (14 * d), (int) (12 * d), (int) (22 * d), (int) (12 * d));
            GradientDrawable bg = new GradientDrawable(); bg.setColor(0xF51C1C22); bg.setCornerRadius(16 * d); bg.setStroke((int) Math.max(1, d), 0x1FFFFFFF);
            box.setBackground(bg);
            TextView ic = new TextView(c);
            GradientDrawable ig = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFFFC21A, 0xFFC98A00}); ig.setCornerRadius(12 * d);
            ic.setBackground(ig); ic.setText("☾"); ic.setTextColor(0xFF111111); ic.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24); ic.setGravity(Gravity.CENTER);
            box.addView(ic, new LinearLayout.LayoutParams((int) (46 * d), (int) (46 * d)));
            LinearLayout txt = new LinearLayout(c); txt.setOrientation(LinearLayout.VERTICAL); txt.setPadding((int) (14 * d), 0, 0, 0);
            TextView t1 = new TextView(c); t1.setText("It’s time for " + name + "   " + ar); t1.setTextColor(0xFFFFFFFF);
            t1.setTypeface(Typeface.DEFAULT_BOLD); t1.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16); t1.setSingleLine(true);
            TextView t2 = new TextView(c); t2.setText(line); t2.setTextColor(0x99FFFFFF); t2.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12); t2.setSingleLine(true);
            txt.addView(t1); txt.addView(t2); box.addView(txt);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.END; lp.x = (int) (40 * d); lp.y = (int) (40 * d);
            box.setAlpha(0f);
            try { wm.addView(box, lp); } catch (Throwable t) { Log.w(TAG, "prayer overlay", t); return; }
            shown = box;
            box.animate().alpha(1f).setDuration(300).start();
            ui.postDelayed(() -> box.animate().alpha(0f).setDuration(400).withEndAction(() -> {
                try { wm.removeView(box); } catch (Throwable ignored) {}
                if (shown == box) shown = null;
            }).start(), 15000);
        });
    }
}
