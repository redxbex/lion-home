package com.lion.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/**
 * Weekly restart, per TV (pref "autoReboot" = "on"/"off", default off, NOT synced to other TVs).
 * Some firmwares leak memory until the TV chokes (TCL: the MediaTek audio service grew to 1 GB in 29 days, the
 * low-memory killer then killed Lion Home's WebView renderer -> black screen). When the screen goes off and the TV
 * has been up for 7+ days, wait a minute (in case it's turned straight back on), then reboot through the TV's own adb.
 */
final class AutoReboot {
    private static final String TAG = "LionHome";
    static final long MIN_UPTIME = 7L * 24 * 3600 * 1000;
    private static final long DELAY = 60_000;
    private static boolean started = false;
    private static Handler h;
    private static PowerManager.WakeLock wl;

    static boolean isOn(Context c) {
        return "on".equals(c.getSharedPreferences("lion", Context.MODE_PRIVATE).getString("autoReboot", ""));
    }

    static void setOn(Context c, boolean on) {
        c.getSharedPreferences("lion", Context.MODE_PRIVATE).edit().putString("autoReboot", on ? "on" : "off").apply();
    }

    /** Days the TV has been running since its last start. */
    static long upDays() { return SystemClock.elapsedRealtime() / (24L * 3600 * 1000); }

    /** when the screen last came on (wall clock), for the new-episode welcome card */
    static volatile long screenOnAt = 0;

    static synchronized void init(Context ctx) {
        if (started) return;
        started = true;
        final Context app = ctx.getApplicationContext();
        HandlerThread t = new HandlerThread("autoReboot");
        t.start();
        h = new Handler(t.getLooper());
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent in) {
                if (Intent.ACTION_SCREEN_ON.equals(in.getAction())) {
                    screenOnAt = System.currentTimeMillis();
                    // standby doesn't pause the home screen on these TVs, so tell the page itself (new-episode welcome card)
                    MainActivity a = MainActivity.self == null ? null : MainActivity.self.get();
                    if (a != null) a.js("window.onWake && onWake()");
                }
                h.removeCallbacksAndMessages(null);
                release();
                if (!Intent.ACTION_SCREEN_OFF.equals(in.getAction())) return;
                if (!isOn(app) || SystemClock.elapsedRealtime() < MIN_UPTIME) return;
                Log.i(TAG, "screen off after " + upDays() + " days up: restarting in " + DELAY / 1000 + " s unless it's turned back on");
                try {   // keep the CPU awake until then, standby would otherwise freeze the countdown
                    wl = app.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lion:autoReboot");
                    wl.acquire(DELAY + 30_000);
                } catch (Throwable e) { Log.w(TAG, "autoReboot wakelock", e); }
                h.postDelayed(() -> reboot(app), DELAY);
            }
        }, f);
    }

    private static void release() {
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Throwable ignored) { }
        wl = null;
    }

    private static void reboot(Context app) {
        try {
            if (app.getSystemService(PowerManager.class).isInteractive() || !isOn(app)) return;
            Log.i(TAG, "weekly restart now");
            AdbClient adb = AdbClient.connect("127.0.0.1", 5555, AdbClient.loadOrCreateKey(app.getFilesDir()), "lionhome@tv", () -> { }, 5000);
            try { adb.shell("reboot"); } finally { try { adb.close(); } catch (Throwable ignored) { } }
        } catch (Throwable e) {
            Log.w(TAG, "autoReboot", e);   // the connection usually drops as the TV goes down
        } finally { release(); }
    }

    private AutoReboot() { }
}
