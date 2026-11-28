package com.lion.home;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

/**
 * Lion's Now Playing screen (mockups-v2/n-now-playing.html N1): a full-screen overlay window with its own WebView
 * (assets/np.html) over the Cast receiver. It takes the remote while shown: OK play/pause, ◀ ▶ previous/next,
 * Back hides it for this song (Google's screen shows again). Volume and HOME stay with the TV.
 */
public class NowPlaying {
    private static NowPlaying inst;
    static NowPlaying get(Context c) { if (inst == null) inst = new NowPlaying(c.getApplicationContext()); return inst; }

    private final Context ctx;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final WindowManager wm;
    private FrameLayout box;
    private WebView web;
    private boolean ready = false, shown = false, attached = false;
    private WindowManager.LayoutParams lp;
    private final Runnable noSong = () -> { if (this.trackKey.isEmpty()) { Log.i(MediaListener.TAG, "cast opened but no song came: hiding"); stop(); } };
    private MediaController ctl;
    private String trackKey = "", hiddenFor = null, artFor = "", artData = "";
    private final Map<String, String> lyricCache = new HashMap<>();

    private NowPlaying(Context c) { ctx = c; wm = c.getSystemService(WindowManager.class); }

    void update(MediaController c) {
        ctl = c;
        MediaMetadata m = c.getMetadata();
        if (m == null) return;
        String title = str(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String artist = str(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String album = str(m, MediaMetadata.METADATA_KEY_ALBUM);
        if (title.isEmpty()) return;
        String key = title + "\u0001" + artist;
        if (!key.equals(trackKey)) { trackKey = key; hiddenFor = null; Log.i(MediaListener.TAG, "now playing: " + title + " · " + artist + " · " + album + " keys=" + m.keySet()); }
        if (key.equals(hiddenFor)) return;
        if (!Settings.canDrawOverlays(ctx)) { Log.w(MediaListener.TAG, "no overlay permission"); return; }
        try {
            PlaybackState s = c.getPlaybackState();
            JSONObject o = new JSONObject();
            o.put("t", title).put("ar", artist).put("al", album).put("pkg", c.getPackageName());
            o.put("dur", m.getLong(MediaMetadata.METADATA_KEY_DURATION)).put("yr", m.getLong(MediaMetadata.METADATA_KEY_YEAR));
            o.put("look", look(ctx));
            if (s != null) {
                long wall = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime());
                o.put("pos", s.getPosition()).put("at", wall).put("sp", s.getPlaybackSpeed()).put("playing", s.getState() == PlaybackState.STATE_PLAYING)
                        .put("skip", (s.getActions() & (PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)) != 0);
            }
            if (!key.equals(artFor)) { artFor = key; artData = art(m); }
            o.put("art", artData);
            ui.removeCallbacks(noSong);
            String js = "window.np && np(" + JSONObject.quote(o.toString()) + ")";
            build();
            if (ready) web.evaluateJavascript(js, null); else pending = js;   // fill first, then show: no old song flashes
            show();
        } catch (Throwable t) { Log.w(MediaListener.TAG, "update", t); }
    }
    private String pending;

    private static String look(Context c) {   // N3 "Record sleeve" is a Cover-style option; Coverflow always gets N1
        android.content.SharedPreferences pr = c.getSharedPreferences("lion", Context.MODE_PRIVATE);
        return "cover".equals(pr.getString("style", "")) && "sleeve".equals(pr.getString("npLook", "")) ? "sleeve" : "cover";
    }

    /** load the page ahead of time (kept for the life of the process) */
    void warm() { ui.post(this::build); }

    /** Google's Cast screen just opened: cover it now, the song follows ~2 s later. Gives up after 8 s with no song. */
    void prime() {
        if (shown || !trackKey.isEmpty()) return;       // already up, or a song is on (and maybe hidden with Back)
        if ("off".equals(ctx.getSharedPreferences("lion", Context.MODE_PRIVATE).getString("npOn", ""))) return;
        if (!Settings.canDrawOverlays(ctx)) return;
        build();
        String js = "window.npWait && npWait(" + JSONObject.quote(look(ctx)) + ")";
        if (ready) web.evaluateJavascript(js, null); else pending = js;
        show();
        ui.removeCallbacks(noSong); ui.postDelayed(noSong, 8000);
        Log.i(MediaListener.TAG, "cast opened: music screen up, waiting for the song");
    }

    void stop() {
        trackKey = ""; hiddenFor = null; ctl = null;
        ui.removeCallbacks(noSong);
        if (!shown) return;
        shown = false;
        final View v = box;
        v.animate().alpha(0f).setDuration(350).withEndAction(() -> {
            if (shown) return;                           // shown again meanwhile
            try { wm.removeView(v); } catch (Throwable ignored) {}
            attached = false;
            if (web != null && ready) web.evaluateJavascript("window.npReset && npReset()", null);
        }).start();
    }

    private void hide() {           // Back: show Google's screen for the rest of this song
        String k = trackKey; stop(); trackKey = k; hiddenFor = k;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void show() {
        if (box == null) return;
        box.animate().cancel();
        box.setAlpha(1f);                                // instant: Google's screen must not show first
        if (!attached) {
            try { wm.addView(box, lp); attached = true; } catch (Throwable t) { Log.w(MediaListener.TAG, "overlay", t); return; }
        }
        shown = true;
        box.requestFocus();
    }

    private void build() {
        if (box != null) return;
        box = new FrameLayout(ctx) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                int k = e.getKeyCode();
                if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE
                        || k == KeyEvent.KEYCODE_HOME || k == KeyEvent.KEYCODE_POWER) return super.dispatchKeyEvent(e);
                if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return true;
                MediaController c = ctl;
                try {
                    switch (k) {
                        case KeyEvent.KEYCODE_BACK: hide(); return true;
                        case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                        case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE:
                            if (c != null) { PlaybackState s = c.getPlaybackState();
                                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) c.getTransportControls().pause(); else c.getTransportControls().play(); }
                            return true;
                        // ◀ ▶: previous/next when the player can skip; Cast (Eclipse skips on the phone) only seeks, so 10 s back/forward
                        case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: case KeyEvent.KEYCODE_MEDIA_REWIND:
                            if (c != null) { if (can(c, PlaybackState.ACTION_SKIP_TO_PREVIOUS) && k != KeyEvent.KEYCODE_MEDIA_REWIND) c.getTransportControls().skipToPrevious(); else seek(c, -10000); }
                            return true;
                        case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_NEXT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                            if (c != null) { if (can(c, PlaybackState.ACTION_SKIP_TO_NEXT) && k != KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) c.getTransportControls().skipToNext(); else seek(c, 10000); }
                            return true;
                        default: return true;   // up/down and the rest: nothing behind us should react
                    }
                } catch (Throwable t) { Log.w(MediaListener.TAG, "key", t); return true; }
            }
        };
        box.setBackgroundColor(Color.BLACK);
        box.setFocusable(true);
        box.setFocusableInTouchMode(true);
        web = new WebView(ctx);
        web.setBackgroundColor(Color.BLACK);
        web.setFocusable(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        web.setInitialScale(0);
        web.addJavascriptInterface(new Bridge(), "N");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                ready = true;
                if (pending != null) { v.evaluateJavascript(pending, null); pending = null; }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return true; }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                ready = false; stop();
                ui.postDelayed(() -> { try { if (attached) wm.removeView(box); } catch (Throwable ignored) {} attached = false; shown = false;
                    try { web.destroy(); } catch (Throwable ignored) {} web = null; box = null; }, 500);   // rebuilt on next use
                return true; }
        });
        web.loadUrl("file:///android_asset/np.html");
        box.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.OPAQUE);
    }

    private static boolean can(MediaController c, long action) { PlaybackState s = c.getPlaybackState(); return s != null && (s.getActions() & action) != 0; }
    private static void seek(MediaController c, long by) {
        PlaybackState s = c.getPlaybackState(); if (s == null) return;
        long p = s.getPosition() + (s.getState() == PlaybackState.STATE_PLAYING ? (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed()) : 0);
        long d = c.getMetadata() == null ? 0 : c.getMetadata().getLong(MediaMetadata.METADATA_KEY_DURATION);
        p = Math.max(0, p + by); if (d > 0) p = Math.min(p, d - 1000);
        c.getTransportControls().seekTo(p);
    }

    private static String str(MediaMetadata m, String... keys) {
        for (String k : keys) { CharSequence v = m.getText(k); if (v != null && v.toString().trim().length() > 0) return v.toString().trim(); }
        return "";
    }

    /** the cover as a data URL: the session's bitmap, or its art URL fetched here */
    private String art(MediaMetadata m) {
        Bitmap b = null;
        for (String k : new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            try { b = m.getBitmap(k); } catch (Throwable ignored) {}
            if (b != null) break;
        }
        if (b == null) {
            String u = str(m, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
            if (u.startsWith("http")) return u;    // the page loads it itself
        }
        if (b == null) return "";
        try {
            int w = b.getWidth(), h = b.getHeight(), max = 720;
            if (Math.max(w, h) > max) { float f = max / (float) Math.max(w, h); b = Bitmap.createScaledBitmap(b, Math.round(w * f), Math.round(h * f), true); }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 90, out);
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) { return ""; }
    }

    /** synced lyrics from LRCLIB (free, no key): exact match first, then a search */
    private String fetchLyrics(String t, String ar, String al, long durSec) {
        String key = t + "|" + ar;
        if (lyricCache.containsKey(key)) return lyricCache.get(key);
        String res = "";
        try {
            String q = "track_name=" + enc(t) + "&artist_name=" + enc(ar) + (al.isEmpty() ? "" : "&album_name=" + enc(al)) + (durSec > 0 ? "&duration=" + durSec : "");
            String body = get("https://lrclib.net/api/get?" + q);
            if (body != null) { JSONObject o = new JSONObject(body); res = o.optString("syncedLyrics", ""); if ("null".equals(res)) res = ""; }
            if (res.isEmpty()) {
                body = get("https://lrclib.net/api/search?track_name=" + enc(t) + "&artist_name=" + enc(ar));
                if (body != null) { org.json.JSONArray a = new org.json.JSONArray(body);
                    for (int i = 0; i < a.length() && res.isEmpty(); i++) { String s = a.getJSONObject(i).optString("syncedLyrics", ""); if (!"null".equals(s)) res = s; } }
            }
        } catch (Throwable e) { Log.w(MediaListener.TAG, "lyrics", e); }
        lyricCache.put(key, res);
        Log.i(MediaListener.TAG, "lyrics for " + t + ": " + (res.isEmpty() ? "none" : res.split("\n").length + " lines"));
        return res;
    }
    private static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }
    private static String get(String u) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(6000); c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "LionHome/1.0 (Android TV launcher)");
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toString("UTF-8");
            }
        } catch (Exception e) { return null; }
    }

    class Bridge {
        @JavascriptInterface public void lyrics(String t, String ar, String al, long durSec) {
            new Thread(() -> {
                String l = fetchLyrics(t, ar, al, durSec);
                ui.post(() -> { if (web != null) web.evaluateJavascript("window.npLyrics && npLyrics(" + JSONObject.quote(t + "\u0001" + ar) + "," + JSONObject.quote(l) + ")", null); });
            }).start();
        }
        @JavascriptInterface public void log(String s) { Log.i(MediaListener.TAG, "js: " + s); }
    }
}
