package com.lion.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * The remote's mic button never reaches apps: the remote service streams the voice straight to Google's
 * assistant (katniss), which shows its voice panel. When that panel opens over Lion Home, this service reads
 * the spoken words from the panel (id user_query), closes the panel (BACK, before the assistant acts on
 * them ~2 s later) and runs Lion Home's own search with them. Over any other app it does nothing.
 * Only katniss's windows are watched (accessibility_service.xml).
 */
public class VoiceHook extends AccessibilityService {
    private static final String TAG = "LionVoice";
    static final String KATNISS = "com.google.android.katniss";
    private static final String QUERY_ID = KATNISS + ":id/user_query";
    /** text unchanged this long = the person stopped talking (katniss acts ~2 s after its final result) */
    private static final long STABLE_MS = 700, GIVE_UP_MS = 15000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean hooked = false;
    private long hookedAt = 0, changedAt = 0;
    private String text = "";

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || !KATNISS.contentEquals(String.valueOf(e.getPackageName()))) return;
        if (!hooked) {
            if (SystemClock.uptimeMillis() < cooldownUntil) return;
            // only take over when the panel opened over Lion Home (it pauses us the moment it appears)
            if (!MainActivity.front && SystemClock.uptimeMillis() - MainActivity.pausedAt > 1500) return;
            if ("off".equals(getSharedPreferences("lion", MODE_PRIVATE).getString("micHook", ""))) return;  // "off"
            hooked = true; hookedAt = SystemClock.uptimeMillis(); text = ""; changedAt = hookedAt;
            Log.i(TAG, "voice panel over Lion Home");
            h.post(poll);
        }
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!hooked) return;
            long now = SystemClock.uptimeMillis();
            AccessibilityNodeInfo root = getRootInActiveWindow();
            boolean panel = root != null && KATNISS.contentEquals(String.valueOf(root.getPackageName()));
            String t = panel ? queryText(root) : "";
            if (!panel && now - hookedAt > 1500) { Log.i(TAG, "panel gone: '" + text + "'"); hooked = false; return; }
            if (!t.equals(text)) { text = t; changedAt = now; }
            if (!text.isEmpty() && now - changedAt >= STABLE_MS) { finish(text); return; }
            if (now - hookedAt > GIVE_UP_MS) { hooked = false; return; }
            h.postDelayed(this, 120);
        }
    };

    private static String queryText(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId(QUERY_ID);
        if (l == null) return "";
        for (AccessibilityNodeInfo n : l) { CharSequence c = n.getText(); if (c != null && c.toString().trim().length() > 0) return c.toString().trim(); }
        return "";
    }

    private void finish(final String q) {
        hooked = false;
        cooldownUntil = SystemClock.uptimeMillis() + 4000;   // the closing panel must not hook us again
        Log.i(TAG, "voice query: '" + q + "'");
        // stop the assistant before it acts on the words (~1.5 s after its final result) - otherwise it tries to open
        // Google TV's search (disabled) and shows "Google Assistant is having a problem". BACK doesn't close the panel
        // and "cmd voiceinteraction hide" is refused to the shell; force-stop works (the system rebinds the assistant).
        new Thread(() -> {
            try {
                AdbClient adb = AdbClient.connect("127.0.0.1", 5555, AdbClient.loadOrCreateKey(getFilesDir()), "lionhome@tv", () -> { }, 5000);
                try { adb.shell("am force-stop " + KATNISS); } finally { adb.close(); }
            } catch (Throwable t) { Log.w(TAG, "hide", t); }
            h.post(() -> startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    .putExtra("voice", q)));
        }).start();
    }
    private long cooldownUntil = 0;

    /** true while Android has the service bound (after an app update it often isn't, see MainActivity.healMicHook) */
    static volatile boolean running = false;
    @Override protected void onServiceConnected() { running = true; Log.i(TAG, "connected"); Phone.get(this); }
    @Override public void onDestroy() { running = false; super.onDestroy(); }

    @Override public void onInterrupt() { }
}
