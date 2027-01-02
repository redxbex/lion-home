package com.lion.home;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.service.dreams.DreamService;
import android.util.Log;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * Lion Home's screensaver: the "Poster wall" ambient screen (assets/ambient.html) with a clock and
 * favourite-team scores. Non-interactive, so any button on the remote wakes the TV back to where it was.
 * Chosen as the TV's screensaver from the launcher menu (Bridge.setAmbient, via the TV's own adb).
 */
public class AmbientDream extends DreamService {
    private WebView web;
    private static final java.util.concurrent.ExecutorService NET = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static Night NIGHT;
    private static Badges BADGES;
    private static synchronized Badges badges(Context c) { if (BADGES == null) BADGES = new Badges(c.getApplicationContext()); return BADGES; }
    private static synchronized Night night(Context c) { if (NIGHT == null) NIGHT = new Night(c.getApplicationContext(), null); return NIGHT; }

    /** The ambient page in a WebView. It shares the launcher's localStorage (same app, same file:// origin). */
    static WebView makeView(final Context ctx) {
        WebView web = new WebView(ctx);
        web.setBackgroundColor(Color.BLACK);
        web.setFocusable(false);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        s.setTextZoom(100);
        web.setInitialScale(0);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public String getPref(String key) { return ctx.getSharedPreferences("lion", Context.MODE_PRIVATE).getString(key, ""); }
            @JavascriptInterface public void log(String m) { Log.i("LionAmbient", m); }
            /** the Blocks screensaver: the prayer times (PrayerAlarm.json) with the city's place, for the weather */
            @JavascriptInterface public String prayer() {
                try { org.json.JSONObject o = PrayerAlarm.json(ctx); double[] c = Prayer.city(PrayerAlarm.city(ctx)); return o.put("lat", c[0]).put("lon", c[1]).toString(); }
                catch (Exception e) { return "{}"; }
            }
            /** the Blocks screensaver: a photo of a club (TheSportsDB, the same as Night's football pictures); answers onClub(cb, address or '') */
            @JavascriptInterface public void club(final String name, final String espn, final int seed, final String cb) {
                NET.execute(() -> {
                    String u = ""; try { u = night(ctx).clubPhoto(name, espn, seed); } catch (Throwable t) { Log.w("LionAmbient", "club " + t); }
                    final String js = "window.onClub && onClub(" + org.json.JSONObject.quote(cb) + "," + org.json.JSONObject.quote(u) + ")";
                    web.post(() -> { try { web.evaluateJavascript(js, null); } catch (Throwable ignored) {} });
                });
            }
            /** the Blocks screensaver: a club's designed white badge (football-logos.cc, Badges); answers onBadge(cb, address or '') */
            @JavascriptInterface public void badge(final String name, final String league, final String cb) {
                NET.execute(() -> {
                    final String u = badges(ctx).white(name, league);
                    final String js = "window.onBadge && onBadge(" + org.json.JSONObject.quote(cb) + "," + org.json.JSONObject.quote(u) + ")";
                    web.post(() -> { try { web.evaluateJavascript(js, null); } catch (Throwable ignored) {} });
                });
            }
        }, "Amb");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return true; }
        });
        boolean blocks = "blocks".equals(ctx.getSharedPreferences("lion", Context.MODE_PRIVATE).getString("style", ""));
        web.loadUrl("file:///android_asset/" + (blocks ? "bkss.html" : "ambient.html"));   // Blocks has its own: match day, the weather and the time
        return web;
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);
        web = makeView(this);
        setContentView(web);
    }

    @Override
    public void onDetachedFromWindow() {
        if (web != null) { web.destroy(); web = null; }
        super.onDetachedFromWindow();
    }

    /** "Show it now" from the menu: the same page as an activity (apps can't start the system screensaver).
     *  Any button closes it, like the real one. */
    public static class Preview extends Activity {
        private WebView web;

        @Override
        protected void onCreate(Bundle state) {
            super.onCreate(state);
            getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            web = makeView(this);
            setContentView(web);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getAction() == KeyEvent.ACTION_UP) finish();
            return true;
        }

        @Override
        protected void onDestroy() {
            if (web != null) { web.destroy(); web = null; }
            super.onDestroy();
        }
    }
}
