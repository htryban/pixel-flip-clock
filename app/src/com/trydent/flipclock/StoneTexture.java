package com.trydent.flipclock;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Random;

/** Procedural polished-stone texture: mottled value noise, veins, vignette. */
final class StoneTexture {
    private StoneTexture() {}

    /** Smooth bilinear value-noise lattice. */
    private static final class Lattice {
        final int gw, gh;
        final float[] v;
        final int[] xi, yi;      // per-pixel cell indices
        final float[] xf, yf;    // per-pixel smoothed fractions

        Lattice(Random r, int gw, int gh, int w, int h) {
            this.gw = gw; this.gh = gh;
            v = new float[(gw + 1) * (gh + 1)];
            for (int i = 0; i < v.length; i++) v[i] = r.nextFloat();
            xi = new int[w]; xf = new float[w];
            yi = new int[h]; yf = new float[h];
            for (int x = 0; x < w; x++) {
                float f = (x + 0.5f) / w * gw;
                int i = Math.min((int) f, gw - 1);
                xi[x] = i; xf[x] = smooth(f - i);
            }
            for (int y = 0; y < h; y++) {
                float f = (y + 0.5f) / h * gh;
                int i = Math.min((int) f, gh - 1);
                yi[y] = i; yf[y] = smooth(f - i);
            }
        }

        float at(int x, int y) {
            int stride = gw + 1;
            int i = yi[y] * stride + xi[x];
            float fx = xf[x], fy = yf[y];
            float a = v[i] + (v[i + 1] - v[i]) * fx;
            float b = v[i + stride] + (v[i + stride + 1] - v[i + stride]) * fx;
            return a + (b - a) * fy;
        }

        private static float smooth(float t) { return t * t * (3f - 2f * t); }
    }

    static Bitmap generate(int w, int h, int c0, int c1, int accent, long seed) {
        Random r = new Random(seed);
        float aspect = (float) w / h;
        Lattice o1 = new Lattice(r, 3, Math.max(3, Math.round(3 / aspect)), w, h);
        Lattice o2 = new Lattice(r, 7, Math.max(4, Math.round(7 / aspect)), w, h);
        Lattice o3 = new Lattice(r, 16, Math.max(6, Math.round(16 / aspect)), w, h);
        Lattice ac = new Lattice(r, 4, Math.max(3, Math.round(4 / aspect)), w, h);
        Lattice ac2 = new Lattice(r, 9, Math.max(4, Math.round(9 / aspect)), w, h);

        int[] px = new int[w * h];
        int r0 = Color.red(c0), g0 = Color.green(c0), b0 = Color.blue(c0);
        int r1 = Color.red(c1), g1 = Color.green(c1), b1 = Color.blue(c1);
        int ra = Color.red(accent), ga = Color.green(accent), ba = Color.blue(accent);
        int hash = (int) (seed * 2654435761L);

        for (int y = 0; y < h; y++) {
            float ty = (float) y / h;
            for (int x = 0; x < w; x++) {
                float n1 = o1.at(x, y), n2 = o2.at(x, y), n3 = o3.at(x, y);
                float m = 0.55f * n1 + 0.30f * n2 + 0.15f * n3;
                float t = clamp(ty * 0.8f + (n1 - 0.5f) * 0.5f + 0.1f);
                float rr = r0 + (r1 - r0) * t;
                float gg = g0 + (g1 - g0) * t;
                float bb = b0 + (b1 - b0) * t;
                float am = 0.7f * ac.at(x, y) + 0.3f * ac2.at(x, y);
                float mix = smoothstep(0.52f, 0.85f, am) * 0.38f;
                rr += (ra - rr) * mix; gg += (ga - gg) * mix; bb += (ba - bb) * mix;
                float lum = 1f + 0.16f * (m - 0.5f) * 1.8f;
                // fine polish grain, +-1.2%
                int hh = (x * 73856093) ^ (y * 19349663) ^ hash;
                hh ^= hh >>> 13; hh *= 0x5bd1e995; hh ^= hh >>> 15;
                lum += ((hh & 255) / 255f - 0.5f) * 0.024f;
                px[y * w + x] = 0xFF000000
                        | (clamp255(rr * lum) << 16)
                        | (clamp255(gg * lum) << 8)
                        | clamp255(bb * lum);
            }
        }

        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.setPixels(px, 0, w, 0, 0, w, h);
        Canvas c = new Canvas(bmp);
        drawVeins(c, r, w, h);

        // vignette
        Paint vp = new Paint(Paint.ANTI_ALIAS_FLAG);
        vp.setShader(new RadialGradient(w / 2f, h / 2f, Math.max(w, h) * 0.78f,
                new int[]{0x00000000, 0x00000000, 0x4A000000},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, vp);
        return bmp;
    }

    private static void drawVeins(Canvas c, Random r, int w, int h) {
        float s = Math.max(w, h) / 400f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setMaskFilter(new BlurMaskFilter(Math.max(1f, 0.9f * s), BlurMaskFilter.Blur.NORMAL));
        Path path = new Path();
        int veins = 3 + r.nextInt(3);
        for (int i = 0; i < veins; i++) {
            path.rewind();
            boolean horizontal = r.nextBoolean();
            float x = horizontal ? -10 : r.nextFloat() * w;
            float y = horizontal ? r.nextFloat() * h : -10;
            float dx = horizontal ? 1 : (r.nextFloat() - 0.5f) * 0.8f;
            float dy = horizontal ? (r.nextFloat() - 0.5f) * 0.8f : 1;
            float len = (horizontal ? w : h) / 4.5f;
            path.moveTo(x, y);
            for (int seg = 0; seg < 6; seg++) {
                float nx = x + dx * len + (r.nextFloat() - 0.5f) * len * 0.6f;
                float ny = y + dy * len + (r.nextFloat() - 0.5f) * len * 0.6f;
                float c1x = x + (nx - x) * 0.33f + (r.nextFloat() - 0.5f) * len * 0.5f;
                float c1y = y + (ny - y) * 0.33f + (r.nextFloat() - 0.5f) * len * 0.5f;
                float c2x = x + (nx - x) * 0.66f + (r.nextFloat() - 0.5f) * len * 0.5f;
                float c2y = y + (ny - y) * 0.66f + (r.nextFloat() - 0.5f) * len * 0.5f;
                path.cubicTo(c1x, c1y, c2x, c2y, nx, ny);
                x = nx; y = ny;
            }
            float alpha = 0.10f + r.nextFloat() * 0.08f;
            p.setStrokeWidth((0.7f + r.nextFloat() * 1.0f) * s);
            p.setColor(Color.argb((int) (alpha * 255), 0, 0, 0));
            c.drawPath(path, p);
            // faint light companion
            p.setStrokeWidth(0.8f * s);
            p.setColor(Color.argb((int) (alpha * 0.55f * 255), 255, 255, 255));
            c.save();
            c.translate(1.6f * s, 1.2f * s);
            c.drawPath(path, p);
            c.restore();
        }
    }

    private static float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    private static int clamp255(float v) { return v < 0 ? 0 : (v > 255 ? 255 : (int) v); }
    private static float smoothstep(float a, float b, float x) {
        float t = clamp((x - a) / (b - a));
        return t * t * (3f - 2f * t);
    }
}
