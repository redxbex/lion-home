package com.lion.home;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.media.FaceDetector;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.util.Random;

/**
 * The Blocks style's picture (mockups-v2/tv-2-blocks.html, its recipe in mockups-v2/tv/src/bake.py): a black-and-white close-up, 4:3, of the biggest face in
 * the poster or in the photo, whichever shows it bigger. No face: the busiest part of the photo. Only the part that is used is decoded, at full size.
 */
final class BlocksPic {
    private static final String TAG = "LionBlocks";
    static final int W = 1280, H = 960;

    /** one picture: its full size, a small copy to look at, the rows that are not black bars, and its biggest face in full-size pixels {x, y, height} or null */
    static final class Src {
        final byte[] d; final int w, h; final float[] f; final float std; final boolean clean; int top, bot, left, right; Bitmap small;
        boolean whole;   // an album cover (Eclipse, no photo of the artist): as much of it as fits, not a close-up
        /** clean = a picture known to carry no lettering (TMDB without a language, a frame of the trailer); frame = a video frame, whose corners may carry a channel's logo */
        Src(byte[] d, boolean clean, boolean frame) {
            this.d = d; this.clean = clean;
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(d, 0, d.length, o);
            w = o.outWidth; h = o.outHeight; std = h > w * 1.2f ? 3000 : 1080;   // a poster or a photo, at its usual size
            o.inJustDecodeBounds = false; o.inSampleSize = Math.max(1, (int) Math.ceil(Math.max(w, h) / 900f));   // about 500 to 960 across: quick to search for faces
            o.inPreferredConfig = Bitmap.Config.RGB_565;                                                             // the only kind FaceDetector reads
            Bitmap s = w > 0 ? BitmapFactory.decodeByteArray(d, 0, d.length, o) : null;
            small = s; top = 0; bot = h;
            left = 0; right = w;
            if (s != null) bars();
            if (frame) { int mx = Math.round(w * .13f), my = Math.round((bot - top) * .13f); left += mx; right -= mx; top += my; bot -= my; }   // keep off the corners
            f = s == null ? null : face(s, w / (float) s.getWidth(), top, bot);
        }
        /** the same picture at a bigger size (TMDB's original): what was found in the small one, scaled; nothing is looked for again */
        Src(Src a, byte[] big) {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(big, 0, big.length, o);
            float k = o.outWidth / (float) a.w; d = big; w = o.outWidth; h = o.outHeight; std = a.std; clean = a.clean; small = a.small;
            f = a.f == null ? null : new float[]{a.f[0] * k, a.f[1] * k, a.f[2] * k};
            top = Math.round(a.top * k); bot = Math.min(h, Math.round(a.bot * k)); left = Math.round(a.left * k); right = Math.min(w, Math.round(a.right * k));
        }
        boolean ok() { return small != null && bot - top >= 200; }
        /** the face's height as if the picture were its usual size (a photo 1080 high, a poster 3000 high), as the PC recipe measured it */
        float size() { return f == null ? 0 : f[2] * std / h; }
        void free() { if (small != null) small.recycle(); small = null; }
        /** a film frame inside black bands (a trailer's frames): only the picture between them counts */
        private void bars() {
            int sw = small.getWidth(), sh = small.getHeight(); int[] row = new int[sw]; float k = h / (float) sh; int t = 0, b = sh;
            while (t < sh / 3 && dark(row, t, sw)) t++;
            while (b > sh * 2 / 3 && dark(row, b - 1, sw)) b--;
            top = Math.round(t * k); bot = Math.round(b * k);
        }
        private boolean dark(int[] row, int y, int sw) { small.getPixels(row, 0, sw, 0, y, sw, 1); long sum = 0; int mx = 0; for (int c : row) { int v = lum(c); sum += v; mx = Math.max(mx, v); } return sum / sw < 10 && mx < 40; }
    }

    /** the picture to use out of those tried: the biggest face (a lettered one counts a little less); no face anywhere: the first clean picture, else the first one */
    static Src pick(java.util.List<Src> l) {
        Src best = null, clean = null, any = null; float top = 0;
        for (Src s : l) { if (any == null) any = s; if (clean == null && s.clean) clean = s; float v = s.size() * (s.clean ? 1f : .85f); if (s.f != null && v > top) { top = v; best = s; } }
        return best != null ? best : clean != null ? clean : any;
    }
    /** good enough to stop looking: a clean picture with a big face */
    static boolean enough(Src s) { return s.clean && s.size() >= 260; }

    /** the close-up of one picture: black and white, or (col, Blocks dark) in colour with the same darkening */
    static Bitmap make(Src s) { return make(s, false); }
    static Bitmap make(Src s, boolean col) {
        float k = s.std / s.h, ch, cx, cy, H0 = s.bot - s.top;                       // k: usual units per pixel
        if (s.whole) { ch = Math.min(H0, (s.right - s.left) * .75f); cx = (s.left + s.right) / 2f; cy = (s.top + s.bot) / 2f; }
        else if (s.f != null) { ch = Math.min(Math.min(H0, (s.right - s.left) * .75f), Math.max(s.f[2] * 1.22f, 460 / k)); cx = s.f[0]; cy = s.f[1] + s.f[2] * .04f; }
        else { ch = Math.min(H0 * .8f, (s.right - s.left) * .75f); float[] q = busy(s.small); cx = q[0] * s.w; cy = q[1] * s.h + 80 / k; }
        float cw = ch * 4 / 3; int x0 = Math.round(Math.max(s.left, Math.min(cx - cw / 2, s.right - cw))), y0 = Math.round(Math.max(s.top, Math.min(cy - ch / 2, s.bot - ch)));
        Rect r = new Rect(x0, y0, Math.min(s.right, Math.round(x0 + cw)), Math.min(s.bot, Math.round(y0 + ch)));
        Log.i(TAG, (s.clean ? "clean " : "lettered? ") + s.w + "x" + s.h + " bars " + s.top + "-" + s.bot + " face " + (s.f == null ? "none" : Math.round(s.f[2]) + "px") + " crop " + r.toShortString());
        Bitmap c = null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = Math.max(1, r.height() / H);
            BitmapRegionDecoder rd = BitmapRegionDecoder.newInstance(s.d, 0, s.d.length, false); c = rd.decodeRegion(r, o); rd.recycle();
        } catch (Throwable t) { Log.w(TAG, "region " + t); }
        if (c == null) { c = s.small; float m = s.small.getWidth() / (float) s.w; r.set(Math.round(r.left * m), Math.round(r.top * m), Math.round(r.right * m), Math.round(r.bottom * m)); }
        else r.set(0, 0, c.getWidth(), c.getHeight());
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(c, r, new Rect(0, 0, W, H), new Paint(Paint.FILTER_BITMAP_FLAG));
        if (c != s.small) c.recycle();
        tone(out, col); return out;
    }

    /** the biggest face {x, y, height} in full-size pixels; sc = full-size pixels per pixel of the small copy */
    private static float[] face(Bitmap s, float sc, int top, int bot) {
        try {
            int w = s.getWidth() & ~1, h = s.getHeight(); Bitmap e = s;
            if (w != s.getWidth() || s.getConfig() != Bitmap.Config.RGB_565) { e = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565); new Canvas(e).drawBitmap(s, 0, 0, null); }
            FaceDetector.Face[] f = new FaceDetector.Face[8]; int n = new FaceDetector(w, h, f.length).findFaces(e, f); if (e != s) e.recycle();
            float[] best = null; PointF m = new PointF(); float min = Math.max(10, Math.max(w, h) / 70f);
            for (int i = 0; i < n; i++) {
                float d = f[i].eyesDistance(); if (f[i].confidence() < .5f || d < min) continue; f[i].getMidPoint(m);
                if (m.y * sc < top || m.y * sc > bot) continue;                    // in a black band: not a face
                if (best == null || d * 2.5f * sc > best[2]) best = new float[]{m.x * sc, (m.y + d * .5f) * sc, d * 2.5f * sc};   // the eyes' middle and their distance, as a face box: its middle is about the nose
            }
            return best;
        } catch (Throwable t) { Log.w(TAG, "face " + t); return null; }
    }

    /** no face: where the picture is busiest {x, y} as parts of its size (fine detail draws the eye; flat sky and walls do not) */
    private static float[] busy(Bitmap s) {
        int w = 96, h = Math.max(8, Math.round(96f * s.getHeight() / s.getWidth())); Bitmap t = Bitmap.createScaledBitmap(s, w, h, true);
        int[] p = new int[w * h]; t.getPixels(p, 0, w, 0, 0, w, h); if (t != s) t.recycle();
        double sx = 0, sy = 0, sum = 0;
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            int i = y * w + x; double g = Math.abs(lum(p[i + 1]) - lum(p[i - 1])) + Math.abs(lum(p[i + w]) - lum(p[i - w])), e = g * g;
            sx += e * x; sy += e * y; sum += e;
        }
        return sum == 0 ? new float[]{.5f, .4f} : new float[]{(float) (sx / sum / w), (float) (sy / sum / h)};
    }
    private static int cl(float v) { return Math.max(0, Math.min(255, Math.round(v))); }
    private static int lum(int c) { return ((c >> 16 & 255) * 54 + (c >> 8 & 255) * 183 + (c & 255) * 19) >> 8; }

    /** grey, stretched between its darkest 1% and brightest 0.7%, darkened toward an average of 0.27, at most 76% white, a little grain.
     *  col: the same curve on the brightness only, so the colours stay (a little more saturated, as darkening dulls them) */
    private static void tone(Bitmap b, boolean col) {
        int n = W * H; int[] p = new int[n]; b.getPixels(p, 0, W, 0, 0, W, H); int[] rgb = col ? p.clone() : null;
        int[] hist = new int[256]; for (int i = 0; i < n; i++) { int v = lum(p[i]); p[i] = v; hist[v]++; }
        int lo = 0, hi = 255; for (int c = 0, i = 0; i < 256; i++) { c += hist[i]; if (c > n * .01) { lo = i; break; } }
        for (int c = 0, i = 255; i >= 0; i--) { c += hist[i]; if (c > n * .007) { hi = i; break; } }
        float rg = Math.max(1, hi - lo); double mean = 0; float[] lin = new float[256];
        for (int i = 0; i < 256; i++) { lin[i] = Math.max(0, Math.min(1, (i - lo) / rg)); mean += lin[i] * hist[i]; }
        mean /= n; double gm = Math.max(1, Math.min(2.6, Math.log(.27) / Math.log(Math.max(mean, .05))));
        float[] lut = new float[256]; for (int i = 0; i < 256; i++) lut[i] = (float) (Math.pow(lin[i], gm) * .76);
        float[] gr = new float[4096]; Random r = new Random(3); for (int i = 0; i < gr.length; i++) gr[i] = (float) (r.nextGaussian() * .012);
        int seed = 12345;
        for (int i = 0; i < n; i++) {
            float v = lut[p[i]]; seed = seed * 1103515245 + 12345; if (v > .02f) v += gr[(seed >>> 16) & 4095];
            if (col) {
                int c = rgb[i]; float y = v * 255, k = y / Math.max(1, p[i]);
                int R = cl(y + ((c >> 16 & 255) * k - y) * 1.15f), G = cl(y + ((c >> 8 & 255) * k - y) * 1.15f), B = cl(y + ((c & 255) * k - y) * 1.15f);
                p[i] = 0xff000000 | R << 16 | G << 8 | B; continue;
            }
            int g = Math.max(0, Math.min(255, Math.round(v * 255))); p[i] = 0xff000000 | g * 0x010101;
        }
        b.setPixels(p, 0, W, 0, 0, W, H);
    }

    /** a match without a club photo: the two badges on black */
    static Bitmap badges(Bitmap[] g) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(out); c.drawColor(0xff000000); int n = 0;
        for (int i = 0; i < g.length; i++) { if (g[i] == null) continue;
            float k = 300f / Math.max(g[i].getWidth(), g[i].getHeight()); int w = Math.round(g[i].getWidth() * k), h = Math.round(g[i].getHeight() * k), x = (i == 0 ? 400 : 880) - w / 2;
            c.drawBitmap(g[i], null, new Rect(x, 480 - h / 2, x + w, 480 - h / 2 + h), new Paint(Paint.FILTER_BITMAP_FLAG)); n++; }
        return n == 0 ? null : out;
    }

    static byte[] jpeg(Bitmap b) { ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 88, o); b.recycle(); return o.toByteArray(); }
}
