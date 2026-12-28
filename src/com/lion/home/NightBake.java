package com.lion.home;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * The picture rule of the Night style, the same for every film, match and video (nothing chosen by hand):
 * black and white, calmer if it is bright, darkest tones pure black; its subject moved to the right half of the
 * screen; lit by one soft lamp that falls off to black all around. Plain Java, so it can be tested on a PC.
 */
final class NightBake {
    static final int X0 = 588, W = 1332, H = 1080;   // the part of the 1920 screen that can be lit; the rest is black
    private NightBake() {}

    /** p = the picture scaled to 1080 high, w wide. subject = its x in the picture, or < 0 to find it by detail. Returns W x H grey levels. */
    static byte[] bake(int[] p, int w, float subject) {
        short[] g = new short[w * H]; long sum = 0;                       // brightness x 4
        for (int i = 0; i < g.length; i++) { int c = p[i], v = (c >> 16 & 255) * 871 + (c >> 8 & 255) * 2929 + (c & 255) * 296 + 512 >> 10; g[i] = (short) v; sum += v; }
        float mean = (float) (sum / (double) g.length / 1020), br = Math.min(1.25f, Math.max(.7f, .4f / Math.max(.01f, mean))), ct = mean > .45f ? 1.3f : 1.08f;
        float[] tone = new float[1021];
        for (int i = 0; i < tone.length; i++) tone[i] = Math.max(0f, Math.min(1f, Math.max(0f, (i / 1020f * br - .5f) * ct + .5f)) * 255f - 12f) * 255f / 243f;
        float cx = subject >= 0 ? subject : centre(g, w, tone);
        float tx; int off;
        if (w < 1200) { off = 1920 - w; tx = Math.max(1330, off + cx); }     // a poster or a square photo touches the right side
        else if (cx >= 1330 && cx <= 1560 && w >= 1900) { off = 0; tx = cx; }
        else { off = Math.round(1330 - cx); tx = 1330; }
        float[] m = lamp(tx, off, off + w);
        byte[] out = new byte[W * H]; Random r = new Random(7); float[] noise = new float[4096]; for (int i = 0; i < noise.length; i++) noise[i] = r.nextFloat();
        int a = Math.max(X0, off), b = Math.min(1920, off + w), G = GRID, gw = W / G + 2; float[] row = new float[gw];
        for (int y = 0; y < H; y++) {
            int nz = r.nextInt(4096), gy = y / G; float fy = (y % G) / (float) G;
            for (int i = 0; i < gw; i++) row[i] = m[gy * gw + i] * (1 - fy) + m[(gy + 1) * gw + i] * fy;
            for (int x = a, o = y * W - X0, in = y * w - off; x < b; ) {
                int X = x - X0, gx = X / G, e = Math.min(b, X0 + (gx + 1) * G); float l = row[gx], d = (row[gx + 1] - l) / G; l += d * (X - gx * G);
                if (l <= 0f && d <= 0f) { x = e; continue; }
                for (; x < e; x++, l += d) { int c = (int) (tone[g[in + x]] * l + noise[nz + x & 4095]); out[o + x] = (byte) (c > 255 ? 255 : c < 0 ? 0 : c); }   // each level blends into the next by chance: no steps, black stays 0
            }
        }
        return out;
    }

    /** the grey levels as a PNG file: one byte a pixel, much quicker to write and to show than a colour one */
    static byte[] png(byte[] g, int w, int h) {
        byte[] raw = new byte[(w + 1) * h]; for (int y = 0; y < h; y++) System.arraycopy(g, y * w, raw, y * (w + 1) + 1, w);
        Deflater z = new Deflater(2); z.setInput(raw); z.finish(); byte[] d = new byte[raw.length + raw.length / 100 + 64]; int n = 0; while (!z.finished()) n += z.deflate(d, n, d.length - n); z.end();
        ByteBuffer o = ByteBuffer.allocate(n + 57); o.putLong(0x89504E470D0A1A0AL);
        chunk(o, "IHDR", ByteBuffer.allocate(13).putInt(w).putInt(h).put((byte) 8).putInt(0).array(), 13); chunk(o, "IDAT", d, n); chunk(o, "IEND", d, 0);
        return o.array();
    }
    private static void chunk(ByteBuffer o, String t, byte[] d, int n) {
        o.putInt(n); int at = o.position(); for (int i = 0; i < 4; i++) o.put((byte) t.charAt(i)); o.put(d, 0, n);
        CRC32 c = new CRC32(); c.update(o.array(), at, n + 4); o.putInt((int) c.getValue());
    }

    private static final int GRID = 6;
    /** the lamp, worked out on every 6th pixel (it is smooth) */
    private static float[] lamp(float tx, int left, int right) {
        int gw = W / GRID + 2, gh = H / GRID + 2; float[] m = new float[gw * gh];
        for (int j = 0; j < gh; j++) for (int i = 0; i < gw; i++) {
            float x = X0 + i * GRID, y = j * GRID, dx = (x - tx) / (x < tx ? 690f : 740f), dy = (y - 540) / (y < 540 ? 980f : 1050f);
            double v = Math.pow(1 - soft((float) Math.sqrt(dx * dx + dy * dy) / 1.06f), .75);
            if (left > 0) v *= soft((x - left) / 300f);
            if (right < 1920) v *= soft((right - x) / 300f);
            m[j * gw + i] = (float) v;
        }
        return m;
    }
    static float soft(float t) { t = Math.max(0f, Math.min(1f, t)); return t * t * t * (t * (6 * t - 15) + 10); }

    /** where the picture has its fine detail: people and faces, not sky or walls */
    private static float centre(short[] g, int w, float[] tone) {
        int sw = w / 10, sh = H / 10; float[] s = new float[sw * sh];
        for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) { float t = 0; for (int j = 0; j < 10; j += 2) for (int i = 0; i < 10; i += 2) t += tone[g[(y * 10 + j) * w + x * 10 + i]]; s[y * sw + x] = t / 25; }
        float[] e = new float[sw * sh];
        for (int y = 1; y < sh - 1; y++) for (int x = 1; x < sw - 1; x++) {
            int o = y * sw + x;
            float dx = s[o - sw + 1] + 2 * s[o + 1] + s[o + sw + 1] - s[o - sw - 1] - 2 * s[o - 1] - s[o + sw - 1], dy = s[o + sw - 1] + 2 * s[o + sw] + s[o + sw + 1] - s[o - sw - 1] - 2 * s[o - sw] - s[o - sw + 1];
            e[o] = (float) Math.sqrt(dx * dx + dy * dy);
        }
        float cap = pct(e, .97f); for (int i = 0; i < e.length; i++) e[i] = Math.min(e[i], cap);
        e = blur(e, sw, sh);
        for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) { double a = (x / (double) sw - .5) / .38, b = (y / 108d - .42) / .5; e[y * sw + x] *= (float) Math.exp(-a * a - b * b); }
        float lim = pct(e, .82f); double n = 0, t = 0;
        for (int i = 0; i < e.length; i++) if (e[i] > lim) { double q = e[i] * e[i]; n += q; t += q * (i % sw); }
        return n == 0 ? w / 2f : (float) (t / n * 10);
    }
    private static float pct(float[] v, float q) { float[] c = v.clone(); Arrays.sort(c); return c[(int) ((c.length - 1) * q)]; }
    private static float[] blur(float[] v, int w, int h) {
        int R = 20; float[] k = new float[2 * R + 1]; float n = 0; for (int i = -R; i <= R; i++) n += k[i + R] = (float) Math.exp(-i * i / 98d);
        float[] a = new float[w * h], b = new float[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { float t = 0; for (int i = -R; i <= R; i++) t += k[i + R] * v[y * w + Math.max(0, Math.min(w - 1, x + i))]; a[y * w + x] = t / n; }
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { float t = 0; for (int i = -R; i <= R; i++) t += k[i + R] * a[Math.max(0, Math.min(h - 1, y + i)) * w + x]; b[y * w + x] = t / n; }
        return b;
    }

    /** how much of a small picture is one flat colour: high for badges and posters, low for photographs */
    static float flat(int[] p, int w, int h) {
        int n = 0, f = 0;
        for (int y = 2; y < h; y += 3) for (int x = 2; x < w; x += 3) { n++; if (Math.abs(lum(p[y * w + x]) - lum(p[y * w + x - 2])) + Math.abs(lum(p[y * w + x]) - lum(p[(y - 2) * w + x])) < 4) f++; }
        return n == 0 ? 1 : f / (float) n;
    }
    private static int lum(int c) { return ((c >> 16 & 255) * 54 + (c >> 8 & 255) * 183 + (c & 255) * 19) >> 8; }
}
