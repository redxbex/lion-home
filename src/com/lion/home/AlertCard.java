package com.lion.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The match alert drawn over other apps, in the launcher's style (mockups-v2/x-alerts.html):
 *  - Coverflow: "Island", a black pill at the top centre (grows into a rounded panel when it has buttons)
 *  - Cover: "Paper", a cream card top-right with a serif headline
 * Sizes are the mockup's pixels on a 1920-wide screen, scaled to the real one. Flat shapes only (no blur/shadows).
 */
class AlertCard {
    /** what happened: pre (extra = minutes), ko, goal_h, goal_a, nogoal, ft, other (extra = description) */
    static final class Ev {
        String kind = "", h = "", a = "", lg = "", clock = "", extra = "", time = "";
        int[] sc; Bitmap hb, ab;
    }

    /** the window's root: hands keys to the alert service (kick-off card) */
    static class Root extends LinearLayout {
        java.util.function.Predicate<KeyEvent> keys;
        Root(Context c) { super(c); }
        @Override public boolean dispatchKeyEvent(KeyEvent e) { return (keys != null && keys.test(e)) || super.dispatchKeyEvent(e); }
    }

    final Root root;
    final int gravity, x, y;
    private final boolean paper, cap, dark, blocks;
    private int cOn, cOnT, cRule;
    private final float f;
    private final Context c;
    private final Typeface sora;
    private TextView[] btn;
    private View[] bar;

    private static final int GREY = 0xFF8A8A93, RED = 0xFFFF4D5E, GOLD = 0xFFFFC21A;
    private static final int INK = 0xFF1B1815, PAPER = 0xFFF3EEE4, PGOLD = 0xFFB8860B, PMUT = 0xFF8A7A5A;

    /** mode: 0 Island (Coverflow/Slant), 1 Paper (Cover), 2 Caption (Catalogue light), 3 Caption (Catalogue dark), 4 Blocks */
    AlertCard(Context c, Ev e, int mode, boolean buttons) {
        this.c = c; this.paper = mode == 1; this.cap = mode == 2 || mode == 3; this.dark = mode == 3; this.blocks = mode == 4;
        f = c.getResources().getDisplayMetrics().widthPixels / 1920f;
        Typeface s; try { s = Typeface.createFromAsset(c.getAssets(), blocks ? "fonts/HostGrotesk.ttf" : "fonts/Sora.ttf"); } catch (Throwable t) { s = Typeface.SANS_SERIF; }
        sora = s;
        root = new Root(c);
        if (blocks) { buildBlocks(e, buttons); gravity = Gravity.TOP | Gravity.END; x = 0; y = 0; }   // flush in the top right corner, like a block of the page
        else if (cap) { buildCaption(e, buttons); gravity = Gravity.BOTTOM | Gravity.START; x = px(96); y = px(52); }   // the card runs exactly from the Lion logo to the end of the date (96 px margins; the shadow hangs off the right)
        else if (paper) { buildPaper(e, buttons); gravity = Gravity.TOP | Gravity.END; x = px(64); y = px(56); }
        else { buildIsland(e, buttons); gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; x = 0; y = px(44); }
        if (buttons) paint(-1);
    }

    boolean hasButtons() { return btn != null; }

    // ------------------------------------------------------------------ Island (Coverflow)
    private void buildIsland(Ev e, boolean buttons) {
        int acc; String title, sub;
        switch (e.kind) {
            case "pre": acc = GREY; title = "IN " + e.extra + " MIN"; sub = e.lg; break;
            case "ko": acc = RED; title = "KICK-OFF"; sub = e.lg; break;
            case "goal_h": acc = GOLD; title = "GOAL"; sub = e.h + minute(e); break;
            case "goal_a": acc = GOLD; title = "GOAL"; sub = e.a + minute(e); break;
            case "nogoal": acc = GREY; title = "NO GOAL"; sub = "Goal disallowed" + minute(e); break;
            case "ft": acc = 0xFFD0D0D6; title = "FULL TIME"; sub = e.lg; break;
            default: acc = GREY; title = e.extra.toUpperCase(Locale.ROOT); sub = e.lg;
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000); bg.setCornerRadius(px(buttons ? 44 : 48)); bg.setStroke(Math.max(1, px(1.5f)), 0x1AFFFFFF);
        root.setBackground(bg);
        root.setOrientation(LinearLayout.VERTICAL);
        if (buttons) root.setPadding(px(30), px(24), px(30), px(24)); else root.setPadding(px(18), px(14), px(30), px(14));

        LinearLayout line = row();
        View dot = new View(c);
        GradientDrawable dg = new GradientDrawable(); dg.setShape(GradientDrawable.OVAL); dg.setColor(acc); dot.setBackground(dg);
        line.addView(dot, lp(px(14), px(14), px(10), px(18)));
        LinearLayout ev = new LinearLayout(c); ev.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title, 22, 800, acc); t.setLetterSpacing(.14f); ev.addView(t);
        TextView st = text(sub, 17, 600, GREY); st.setMaxWidth(px(300)); ev.addView(st);
        line.addView(ev, lp(-2, -2, 0, px(22)));
        View sep = new View(c); sep.setBackgroundColor(0x24FFFFFF);
        line.addView(sep, lp(Math.max(1, px(1.5f)), px(46), 0, px(22)));
        addCrest(line, e.hb, 56, px(14));
        line.addView(text(shortName(e.h), 26, 700, 0xFFFFFFFF), lp(-2, -2, 0, px(16)));
        TextView mid = e.sc != null ? text(e.sc[0] + "–" + e.sc[1], 40, 800, 0xFFFFFFFF)
                : e.kind.equals("ko") ? text("0–0", 40, 800, 0xFFFFFFFF) : text(e.kind.equals("pre") ? e.time : "v", 26, 600, GREY);
        mid.setLetterSpacing(.08f);
        line.addView(mid, lp(-2, -2, 0, px(16)));
        line.addView(text(shortName(e.a), 26, 700, 0xFFFFFFFF), lp(-2, -2, 0, px(14)));
        addCrest(line, e.ab, 56, 0);
        root.addView(line);

        if (buttons) {
            LinearLayout r = row();
            btn = new TextView[2];
            String[] l = {"▶  Watch in SportzX", "Not now"};
            for (int i = 0; i < 2; i++) {
                TextView b = text(l[i], 21, 700, 0xCCFFFFFF); b.setGravity(Gravity.CENTER); b.setPadding(px(26), 0, px(26), 0);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, px(58), 1f);
                if (i == 0) p.setMarginEnd(px(12));
                r.addView(b, p); btn[i] = b;
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.topMargin = px(20);
            root.addView(r, rp);
        }
    }

    // ------------------------------------------------------------------ Paper (Cover)
    private void buildPaper(Ev e, boolean buttons) {
        String right, head; boolean gold = false; String small;
        switch (e.kind) {
            case "pre": right = e.time; head = "In " + e.extra + (e.extra.equals("1") ? " minute." : " minutes."); small = "v " + e.a; break;
            case "ko": right = "Live"; head = "Kick-off."; small = "v " + e.a; break;
            case "goal_h": right = e.h + minute(e); head = "Goal."; gold = true; small = "v " + e.a; break;
            case "goal_a": right = e.a + minute(e); head = "Goal."; gold = true; small = "v " + e.a; break;
            case "nogoal": right = e.clock.isEmpty() ? "" : e.clock + "'"; head = "No goal."; small = "goal disallowed"; break;
            case "ft": right = "FT"; head = "Full time."; small = "v " + e.a; break;
            default: right = ""; head = e.extra + "."; small = "v " + e.a;
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PAPER); bg.setCornerRadius(px(6));
        root.setBackground(bg);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(px(36), px(30), px(36), px(32));

        LinearLayout k = row();
        TextView lg = text(e.lg.toUpperCase(Locale.ROOT), 15, 600, PMUT); lg.setLetterSpacing(.27f);
        k.addView(lg, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView rt = text(right.toUpperCase(Locale.ROOT), 15, 600, gold ? PGOLD : PMUT); rt.setLetterSpacing(.2f); rt.setMaxWidth(px(260));
        k.addView(rt, lp(-2, -2, px(16), 0));
        root.addView(k, new LinearLayout.LayoutParams(px(488), -2));
        View rule = new View(c); rule.setBackgroundColor(INK);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(px(488), Math.max(1, px(1.5f))); rl.topMargin = px(12);
        root.addView(rule, rl);

        TextView hd = new TextView(c);
        hd.setText(head); hd.setTextColor(gold ? PGOLD : INK); hd.setIncludeFontPadding(false);
        hd.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC)); hd.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(76));
        hd.setSingleLine(true); hd.setMaxWidth(px(488));
        // shrink a long headline ("In 15 minutes.") to fit the card instead of cutting it
        for (float sz = 76; sz > 40 && hd.getPaint().measureText(head) > px(488); sz -= 4) hd.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(sz - 4));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, -2); hl.topMargin = px(22);
        root.addView(hd, hl);

        LinearLayout r = row();
        addCrest(r, e.hb, 58, px(18));
        LinearLayout nm = new LinearLayout(c); nm.setOrientation(LinearLayout.VERTICAL);
        TextView n1 = text(e.h, 22, 700, INK); n1.setMaxWidth(px(300)); nm.addView(n1);
        TextView n2 = text(small, 17, 400, 0xFF6D6556); n2.setMaxWidth(px(300));
        LinearLayout.LayoutParams n2l = new LinearLayout.LayoutParams(-2, -2); n2l.topMargin = px(4);
        nm.addView(n2, n2l);
        r.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));
        if (e.sc != null) {
            String s = e.sc[0] + "–" + e.sc[1];
            SpannableString sp = new SpannableString(s);
            int d = s.indexOf('–'); sp.setSpan(new ForegroundColorSpan(0xFFA89C86), d, d + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView sc = new TextView(c); sc.setText(sp); sc.setTextColor(INK); sc.setIncludeFontPadding(false);
            sc.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); sc.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(60));
            r.addView(sc, lp(-2, -2, px(16), 0));
        } else addCrest(r, e.ab, 58, 0);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(px(488), -2); rp.topMargin = px(22);
        root.addView(r, rp);

        if (buttons) {
            View rule2 = new View(c); rule2.setBackgroundColor(0xFFD8CFBD);
            LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(px(488), Math.max(1, px(1.5f))); r2.topMargin = px(22);
            root.addView(rule2, r2);
            LinearLayout go = row(); go.setGravity(Gravity.TOP);
            btn = new TextView[2]; bar = new View[2];
            String[] l = {"WATCH IN SPORTZX  →", "NOT NOW"};
            for (int i = 0; i < 2; i++) {
                LinearLayout b = new LinearLayout(c); b.setOrientation(LinearLayout.VERTICAL);
                TextView t = text(l[i], 19, 700, 0xFF8A7F6C); t.setLetterSpacing(.1f);
                b.addView(t);
                View u = new View(c);   // exactly as wide as the label (MATCH_PARENT here would stretch the whole window)
                LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams((int) Math.ceil(t.getPaint().measureText(l[i])), px(3)); ul.topMargin = px(6);
                b.addView(u, ul);
                go.addView(b, lp(-2, -2, 0, px(28)));
                btn[i] = t; bar[i] = u;
            }
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2); gl.topMargin = px(22);
            root.addView(go, gl);
        }
    }

    // ------------------------------------------------------------------ Blocks (mockups-v2/blocks/s7-messages.html)
    // a black block in the top right corner: what happened in giant letters, the score, the minute; a red bar under it for a goal.
    // With buttons (kick-off), two blocks under it: the one in focus red.
    private void buildBlocks(Ev e, boolean buttons) {
        String tag, sub; boolean hot = false; Bitmap crest = null;
        switch (e.kind) {
            case "pre": tag = "In " + e.extra + " min"; sub = "Kick-off " + e.time; break;
            case "ko": tag = "Kick-off"; sub = "Live now"; break;
            case "goal_h": tag = "GOAL"; sub = shortName(e.h) + (e.clock.isEmpty() ? "" : ", " + e.clock + "'"); hot = true; crest = e.hb; break;
            case "goal_a": tag = "GOAL"; sub = shortName(e.a) + (e.clock.isEmpty() ? "" : ", " + e.clock + "'"); hot = true; crest = e.ab; break;
            case "nogoal": tag = "No goal"; sub = "Goal disallowed" + (e.clock.isEmpty() ? "" : ", " + e.clock + "'"); break;
            case "ft": tag = "Full time"; sub = e.lg; break;
            default: tag = e.extra; sub = e.lg;
        }
        int W = px(600);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout box = new LinearLayout(c); box.setOrientation(LinearLayout.VERTICAL); box.setBackgroundColor(0xFF000000);
        box.setPadding(px(40), px(30), px(40), px(34));
        LinearLayout top = row();
        TextView tg = text(tag, tag.length() > 9 ? 64 : 88, 800, 0xFFFFFFFF); tg.setLetterSpacing(-0.045f);
        top.addView(tg, new LinearLayout.LayoutParams(0, -2, 1f));
        addCrest(top, crest, 70, 0);
        box.addView(top);
        String mid = e.sc != null ? e.sc[0] + "–" + e.sc[1] : e.kind.equals("ko") ? "0–0" : "v";
        TextView sc = text(shortName(e.h) + "  " + mid + "  " + shortName(e.a), 31, 700, 0xFFFFFFFF); sc.setLetterSpacing(-0.02f);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.topMargin = px(18); box.addView(sc, sl);
        if (!sub.isEmpty()) { TextView s2 = text(sub, 25, 600, 0xFF9A9A9A); LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(-2, -2); l2.topMargin = px(8); box.addView(s2, l2); }
        root.addView(box, new LinearLayout.LayoutParams(W, -2));
        View bar = new View(c); bar.setBackgroundColor(hot ? 0xFFD02005 : 0xFF2B2B2B);
        root.addView(bar, new LinearLayout.LayoutParams(W, px(14)));
        if (buttons) {
            LinearLayout r = row(); btn = new TextView[2];
            String[] l = {"Watch in SportzX", "Not now"};
            for (int i = 0; i < 2; i++) {
                TextView b = text(l[i], 27, 800, 0xFFFFFFFF); b.setGravity(Gravity.CENTER_VERTICAL); b.setPadding(px(30), 0, px(20), 0); b.setLetterSpacing(-0.02f);
                r.addView(b, new LinearLayout.LayoutParams(i == 0 ? px(360) : px(240), px(96))); btn[i] = b;
            }
            root.addView(r, new LinearLayout.LayoutParams(W, -2));
        }
    }

    // ------------------------------------------------------------------ Caption (Catalogue, mockups-v2/nh11.html G3)
    // a lower-third strip printed on paper: the event in a block on the left, crests and score, the league (or the buttons) on the right
    private void buildCaption(Ev e, boolean buttons) {
        int card = dark ? 0xFF1C1B19 : 0xFFFFFFFF, ink = dark ? 0xFFEFE9DE : 0xFF1B1A18, mut = dark ? 0xFFA39A8B : 0xFF6B655C;
        int fr = dark ? 0xC7EFE9DE : 0xFF1C1B19, red = dark ? 0xFFE0866F : 0xFFA3402F;
        cOn = dark ? 0xFFEFE9DE : 0xFF1B1A18; cOnT = dark ? 0xFF131211 : 0xFFF4F0E9; cRule = dark ? 0x29EFE9DE : 0x291B1A18; capInk = ink;
        String tag, sub, right2; boolean hot = false;
        switch (e.kind) {
            case "pre": tag = "IN " + e.extra + " MIN"; sub = "kick-off " + e.time; right2 = "Coming up"; break;
            case "ko": tag = "KICK-OFF"; sub = "live now"; right2 = "Live now"; break;
            case "goal_h": tag = "GOAL"; sub = shortName(e.h) + (e.clock.isEmpty() ? "" : " · " + e.clock + "'"); hot = true; right2 = e.clock.isEmpty() ? "Live" : e.clock + "'"; break;
            case "goal_a": tag = "GOAL"; sub = shortName(e.a) + (e.clock.isEmpty() ? "" : " · " + e.clock + "'"); hot = true; right2 = e.clock.isEmpty() ? "Live" : e.clock + "'"; break;
            case "nogoal": tag = "NO GOAL"; sub = "goal disallowed"; right2 = e.clock.isEmpty() ? "Live" : e.clock + "'"; break;
            case "ft": tag = "FULL TIME"; sub = "final score"; right2 = "Full time"; break;
            default: tag = e.extra.toUpperCase(Locale.ROOT); sub = ""; right2 = "";
        }
        // the card with a flat offset shadow (no blur)
        int sh = px(12), st = Math.max(2, px(2));
        GradientDrawable shadow = new GradientDrawable(); shadow.setColor(0x59000000);
        GradientDrawable face = new GradientDrawable(); face.setColor(card); face.setStroke(st, fr);
        android.graphics.drawable.LayerDrawable bg = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{shadow, face});
        bg.setLayerInset(0, sh, sh, 0, 0); bg.setLayerInset(1, 0, 0, sh, sh);
        root.setBackground(bg);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(st, st, st + sh, st + sh);
        int H = px(112) - 2 * st;
        root.setMinimumWidth(c.getResources().getDisplayMetrics().widthPixels - px(192) + sh);

        LinearLayout t = new LinearLayout(c); t.setOrientation(LinearLayout.VERTICAL); t.setGravity(Gravity.CENTER_VERTICAL);
        t.setBackgroundColor(hot ? red : cOn); t.setPadding(px(26), 0, px(26), 0); t.setMinimumWidth(px(210));
        t.addView(text(tag, 26, 600, hot ? 0xFFFFFFFF : cOnT));
        if (!sub.isEmpty()) {
            TextView s2 = text(sub, 14, 400, hot ? 0xDDFFFFFF : (cOnT & 0x00FFFFFF) | 0xBB000000); s2.setMaxWidth(px(240));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.topMargin = px(6); t.addView(s2, sl);
        }
        root.addView(t, new LinearLayout.LayoutParams(-2, H));

        LinearLayout m = row(); m.setPadding(px(34), 0, px(34), 0);
        addCrest(m, e.hb, 56, px(20));
        TextView hn = text(e.h, 28, 400, ink); hn.setMaxWidth(px(420)); m.addView(hn, lp(-2, -2, 0, px(26)));
        String mid = e.sc != null ? e.sc[0] + " – " + e.sc[1] : e.kind.equals("ko") ? "0 – 0" : e.kind.equals("pre") ? e.time : "v";
        m.addView(text(mid, e.kind.equals("pre") ? 44 : 56, 200, ink), lp(-2, -2, 0, px(26)));
        TextView an = text(e.a, 28, 400, ink); an.setMaxWidth(px(420)); m.addView(an, lp(-2, -2, 0, px(20)));
        addCrest(m, e.ab, 56, 0);
        root.addView(m, new LinearLayout.LayoutParams(0, H, 1f));

        if (buttons) {
            LinearLayout r = row(); r.setPadding(0, 0, px(24), 0);
            btn = new TextView[2];
            String[] l = {"Watch in SportzX", "Not now"};
            for (int i = 0; i < 2; i++) {
                TextView b = text(l[i], 17, 600, ink); b.setGravity(Gravity.CENTER); b.setPadding(px(26), 0, px(26), 0);
                r.addView(b, lp(-2, px(52), i == 0 ? 0 : px(12), 0)); btn[i] = b;
            }
            root.addView(r, new LinearLayout.LayoutParams(-2, H));
        } else {
            View rule = new View(c); rule.setBackgroundColor(cRule);
            root.addView(rule, new LinearLayout.LayoutParams(Math.max(1, px(1)), H));
            LinearLayout r = new LinearLayout(c); r.setOrientation(LinearLayout.VERTICAL); r.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            r.setPadding(px(30), 0, px(30), 0);
            TextView a1 = text(e.lg, 15, 400, mut); a1.setMaxWidth(px(280)); LinearLayout.LayoutParams a1l = new LinearLayout.LayoutParams(-2, -2); a1l.gravity = Gravity.END; r.addView(a1, a1l);
            if (!right2.isEmpty()) { TextView a2 = text(right2, 15, 400, mut); LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2); al.topMargin = px(4); al.gravity = Gravity.END; r.addView(a2, al); }
            root.addView(r, new LinearLayout.LayoutParams(px(340), H));
        }
    }
    private int capInk;

    /** sel = -1 while the card isn't listening yet (nothing highlighted) */
    void paint(int sel) {
        if (btn == null) return;
        for (int i = 0; i < btn.length; i++) {
            boolean on = i == sel;
            if (blocks) { btn[i].setBackgroundColor(on ? 0xFFD02005 : 0xFF141414); btn[i].setTextColor(on || sel < 0 && i == 0 ? 0xFFFFFFFF : 0xFFB5B5B5); }
            else if (cap) {
                GradientDrawable g = new GradientDrawable(); g.setCornerRadius(px(26));
                if (on) g.setColor(cOn); else { g.setColor(0x00000000); g.setStroke(Math.max(2, px(2)), cRule); }
                btn[i].setBackground(g); btn[i].setTextColor(on ? cOnT : capInk);
            } else if (paper) {
                btn[i].setTextColor(on ? INK : 0xFF8A7F6C);
                bar[i].setBackgroundColor(on ? PGOLD : 0x00000000);
            } else {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(px(29)); g.setColor(on ? 0xFFFFFFFF : 0xFF1C1C1F);
                btn[i].setBackground(g);
                btn[i].setTextColor(on ? 0xFF111111 : 0xCCFFFFFF);
            }
        }
    }

    // ------------------------------------------------------------------ helpers
    private int px(float v) { return Math.round(v * f); }

    private static String minute(Ev e) { return e.clock.isEmpty() ? "" : " · " + e.clock + "'"; }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private static LinearLayout.LayoutParams lp(int w, int h, int start, int end) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMarginStart(start); p.setMarginEnd(end);
        return p;
    }

    private TextView text(String s, float size, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextColor(color); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setTypeface(blocks ? host(weight) : Typeface.create(sora, weight, false));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        return t;
    }

    private void addCrest(LinearLayout into, Bitmap b, float size, int end) {
        if (b == null) return;
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageBitmap(b);
        into.addView(v, lp(px(size), px(size), 0, end));
    }

    /** Host Grotesk is one variable font: each weight is asked for by its axis (Typeface.create does not reach it) */
    private final java.util.Map<Integer, Typeface> hostW = new java.util.HashMap<>();
    private Typeface host(int w) {
        Typeface t = hostW.get(w);
        if (t == null) {
            try { t = new Typeface.Builder(c.getAssets(), "fonts/HostGrotesk.ttf").setFontVariationSettings("'wght' " + w).build(); } catch (Throwable e) { t = null; }
            if (t == null) t = Typeface.create(sora, w, false);
            hostW.put(w, t);
        }
        return t;
    }

    /** short club names for the island (no team codes in the match data) */
    static String shortName(String n) {
        if (n == null) return "";
        String s = n.replaceAll("(?i)\\bparis saint[- ]germain\\b", "PSG").replaceAll("(?i)\\bmanchester united\\b", "Man United")
                .replaceAll("(?i)\\bmanchester city\\b", "Man City").replaceAll("(?i)\\bborussia dortmund\\b", "Dortmund")
                .replaceAll("(?i)\\bbayern (münchen|munich)\\b", "Bayern").replaceAll("(?i)\\btottenham hotspur\\b", "Tottenham")
                .replaceAll("(?i)\\bwolverhampton wanderers\\b", "Wolves").replaceAll("(?i)\\batl[eé]tico( de)? madrid\\b", "Atlético")
                .replaceAll("(?i)\\b(FC|CF|AFC|SC|SL|CD|UD|SD|SSC|AS|AC|RC)\\b\\.?", "").replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) s = n;
        if (s.length() > 14) { int sp = s.lastIndexOf(' ', 14); s = sp > 3 ? s.substring(0, sp) : s.substring(0, 14); }
        return s;
    }
}
