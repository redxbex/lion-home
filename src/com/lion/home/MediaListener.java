package com.lion.home;

import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.util.Log;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Watches what is playing on the TV (Android's media sessions; needs notification access, granted over adb:
 * cmd notification allow_listener com.lion.home/com.lion.home.MediaListener). When music plays through Google Cast
 * (e.g. Eclipse on the iPhone) it hands the song to NowPlaying, which draws Lion's Now Playing screen over Google's
 * plain Cast receiver. The receiver keeps playing underneath: bringing Lion to the front would end the Cast session.
 */
public class MediaListener extends NotificationListenerService {
    static final String TAG = "LionMusic";
    /** music players we dress up; video apps are left alone */
    static final Set<String> MUSIC = new HashSet<>(Arrays.asList(
            "com.google.android.apps.mediashell",          // Google Cast receiver (Eclipse, any cast audio)
            "com.spotify.tv.android", "com.google.android.youtube.tvmusic", "com.google.android.apps.youtube.music"));

    private final Handler ui = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private MediaController cur;
    private final Runnable gone = () -> NowPlaying.get(this).stop();

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { push(); }
        @Override public void onMetadataChanged(MediaMetadata m) { push(); }
        @Override public void onSessionDestroyed() { pick(null); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener changed = this::pick;

    @Override public void onListenerConnected() {
        try {
            msm = getSystemService(MediaSessionManager.class);
            ComponentName me = new ComponentName(this, MediaListener.class);
            msm.addOnActiveSessionsChangedListener(changed, me, ui);
            pick(msm.getActiveSessions(me));
            Log.i(TAG, "listening to media sessions");
            NowPlaying.get(this).warm();   // page loaded ahead, so it can show the instant Cast opens
        } catch (Throwable t) { Log.w(TAG, "connect", t); }
    }

    @Override public void onListenerDisconnected() {
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(changed); } catch (Throwable ignored) {}
        pick(null);
    }

    /** follow the first music session (a playing one if there is one) */
    private void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) for (MediaController c : list) {
            if (!MUSIC.contains(c.getPackageName())) continue;
            PlaybackState s = c.getPlaybackState();
            if (best == null || (s != null && s.getState() == PlaybackState.STATE_PLAYING)) best = c;
        }
        if (best != null && cur != null && best.getSessionToken().equals(cur.getSessionToken())) { push(); return; }
        if (cur != null) try { cur.unregisterCallback(cb); } catch (Throwable ignored) {}
        cur = best;
        if (cur != null) { cur.registerCallback(cb, ui); Log.i(TAG, "following " + cur.getPackageName()); }
        push();
    }

    private void push() {
        ui.removeCallbacks(gone);
        PlaybackState s = cur == null ? null : cur.getPlaybackState();
        int st = s == null ? PlaybackState.STATE_NONE : s.getState();
        boolean alive = cur != null && cur.getMetadata() != null
                && (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_BUFFERING
                    || st == PlaybackState.STATE_SKIPPING_TO_NEXT || st == PlaybackState.STATE_SKIPPING_TO_PREVIOUS || st == PlaybackState.STATE_CONNECTING);
        if (!alive) { ui.postDelayed(gone, 2500); return; }   // short gaps between songs don't flicker
        if (!"off".equals(getSharedPreferences("lion", MODE_PRIVATE).getString("npOn", ""))) NowPlaying.get(this).update(cur);
        else NowPlaying.get(this).stop();
    }

}
