package com.lion.home;

import android.accessibilityservice.AccessibilityService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

/**
 * Keeps the phone page (and its remote) reachable while other apps are on screen. Android keeps an enabled
 * accessibility service running and restarts its app if it's killed, so this one only starts the phone server.
 * The only events it gets are Google's Cast receiver opening a screen (res/xml/remote_hook.xml): that is the moment music
 * cast from a phone starts, ~2 s before Android announces the song, so Lion's music screen covers Google's at once.
 * Enabled through the TV's own adb by MainActivity.healHooks.
 */
public class RemoteHook extends AccessibilityService {
    static volatile boolean running = false;
    @Override protected void onServiceConnected() { running = true; Log.i("LionHome", "remote hook connected"); Phone.get(this); }
    @Override public void onDestroy() { running = false; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        try {
            if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getClassName() != null
                    && e.getClassName().toString().endsWith("CastWebContentsActivity")) NowPlaying.get(this).prime();
        } catch (Throwable t) { Log.w("LionMusic", "prime", t); }
    }
    @Override public void onInterrupt() { }
}
