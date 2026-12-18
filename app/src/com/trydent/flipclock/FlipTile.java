package com.trydent.flipclock;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * One split-flap digit tile. Half faces are cached as bitmaps; a flip only draws bitmaps with
 * matrices. Coordinates are tile-local (0,0 = top-left); the caller translates the canvas.
 */
final class FlipTile {
    static final long FLIP_MS = 650;
    /** Debug: when >= 0, freezes any running flip at this progress (PreviewActivity --ef freeze). */
    static float debugFreeze = -1f;
    private static final float PHASE1 = 0.42f;

    private int w, h, half;
    private float dp, radius;
    private Typeface typeface;
    private Bitmap stone, shadowBmp;
    private float shadowPad;

    private final Paint dayStonePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint nightStonePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint overlay = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadeTop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadeBot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bakeShadeTop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bakeShadeBot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimDay = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimNight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gap = new Paint();
    private final Paint pin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint textShadow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint shadowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    private final Path topPath = new Path(), botPath = new Path();
    private final RectF rect = new RectF();
    private final Rect bounds = new Rect();
    private final Camera camera = new Camera();
    private final Matrix matrix = new Matrix();
    private float glyphTop, glyphBottom, refCenter;
    private Shader goldShader;

    private int digit = -2;      // -1 blank, 0..9, -2 uninitialised
    private boolean night;
    private Bitmap curTop, curBot;
    private Bitmap fadeTop, fadeBot;
    float fadeP = 1f;

    private boolean animating;
    private long animStart;
    private int target;
    private Bitmap newTop, newBot;

    void configure(int w, int h, float dp, Typeface tf, Bitmap stone, Bitmap shadow, float shadowPad) {
        releaseBitmaps();
        this.w = w; this.h = h & ~1; this.half = this.h / 2;
        this.dp = dp; this.typeface = tf; this.stone = stone;
        this.shadowBmp = shadow; this.shadowPad = shadowPad;
        radius = 14 * dp;

        BitmapShader bs = new BitmapShader(stone, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        dayStonePaint.setShader(bs);
        nightStonePaint.setShader(bs);
        nightStonePaint.setColorFilter(new LightingColorFilter(0xFF302C28, 0));

        float[] top = {radius, radius, radius, radius, 0, 0, 0, 0};
        float[] bot = {0, 0, 0, 0, radius, radius, radius, radius};
        topPath.rewind(); botPath.rewind();
        rect.set(0, 0, w, half);
        topPath.addRoundRect(rect, top, Path.Direction.CW);
        rect.set(0, half, w, this.h);
        botPath.addRoundRect(rect, bot, Path.Direction.CW);

        overlay.setColor(0xFF000000);
        shadeTop.setShader(new LinearGradient(0, half, 0, half * 0.35f, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        shadeBot.setShader(new LinearGradient(0, half, 0, half * 1.65f, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        bakeShadeTop.setShader(new LinearGradient(0, half, 0, half * 0.62f, 0x66000000, 0x00000000, Shader.TileMode.CLAMP));
        bakeShadeBot.setShader(new LinearGradient(0, half, 0, half * 1.38f, 0x59000000, 0x00000000, Shader.TileMode.CLAMP));

        float rw = 2 * dp;
        rimDay.setStyle(Paint.Style.STROKE);
        rimDay.setStrokeWidth(rw);
        rimDay.setShader(new LinearGradient(0, 0, 0, this.h, Palette.COPPER, Palette.RUST, Shader.TileMode.CLAMP));
        rimNight.setStyle(Paint.Style.STROKE);
        rimNight.setStrokeWidth(dp);
        rimNight.setColor(Palette.NIGHT_RIM);

        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(1);

        // digit metrics
        text.setTypeface(tf);
        text.setTextSize(100f);
        text.getTextBounds("8", 0, 1, bounds);
        float refH = bounds.height();
        float size = 100f * (0.80f * this.h) / refH;
        text.setTextSize(size);
        float widest = 0;
        for (int d = 0; d <= 9; d++) {
            String s = String.valueOf(d);
            text.getTextBounds(s, 0, 1, bounds);
            widest = Math.max(widest, bounds.width());
        }
        if (widest > 0.90f * w) {
            size *= 0.90f * w / widest;
            text.setTextSize(size);
        }
        text.getTextBounds("8", 0, 1, bounds);
        glyphTop = bounds.top; glyphBottom = bounds.bottom;
        refCenter = (bounds.top + bounds.bottom) / 2f;
        float baseline = this.h / 2f - refCenter;
        goldShader = new LinearGradient(0, baseline + glyphTop, 0, baseline + glyphBottom,
                new int[]{Palette.GOLD_LIGHT, 0xFFE6C47C, Palette.GOLD, 0xFFE2BE74},
                new float[]{0f, 0.38f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        textShadow.setTypeface(tf);
        textShadow.setTextSize(size);
        textShadow.setColor(0xB4000000);
        outline.setTypeface(tf);
        outline.setTextSize(size);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeJoin(Paint.Join.ROUND);
        outline.setStrokeWidth(2.2f * dp);
        outline.setColor(0x9A0B0D0E);

        gap.setColor(0xE60A0C0D);
        pin.setStyle(Paint.Style.FILL);

        if (digit != -2) buildCurrent();
    }

    int width() { return w; }
    int height() { return h; }
    int digit() { return animating ? target : digit; }
    boolean isAnimating() { return animating; }
    boolean isFading() { return fadeTop != null; }

    void setNight(boolean n, boolean fade) {
        if (n == night && curTop != null) return;
        if (animating) finishFlip();
        recycle(fadeTop); recycle(fadeBot);
        fadeTop = fadeBot = null;
        Bitmap oldTop = curTop, oldBot = curBot;
        curTop = curBot = null;   // detach: buildCurrent() recycles curTop/curBot, but they live on as the fade layer
        night = n;
        if (w > 0 && digit != -2) buildCurrent();
        if (fade && oldTop != null) {
            fadeTop = oldTop; fadeBot = oldBot; fadeP = 0f;
        } else {
            recycle(oldTop); recycle(oldBot);
        }
    }

    void endFade() {
        recycle(fadeTop); recycle(fadeBot);
        fadeTop = fadeBot = null;
        fadeP = 1f;
    }

    void setDigit(int d, boolean animate, long startAt) {
        if (animating && d == target) return;
        if (animating) finishFlip();
        if (d == digit && curTop != null) return;
        if (!animate || curTop == null || w == 0) {
            digit = d;
            if (w > 0) buildCurrent();
            return;
        }
        Bitmap[] f = build(d, night);
        newTop = f[0]; newBot = f[1];
        target = d;
        animStart = startAt;
        animating = true;
    }

    private void buildCurrent() {
        recycle(curTop); recycle(curBot);
        Bitmap[] f = build(digit, night);
        curTop = f[0]; curBot = f[1];
    }

    private void finishFlip() {
        if (!animating) return;
        recycle(curTop); recycle(curBot);
        curTop = newTop; curBot = newBot;
        newTop = newBot = null;
        digit = target;
        animating = false;
    }

    void release() {
        releaseBitmaps();
    }

    private void releaseBitmaps() {
        recycle(curTop); recycle(curBot); recycle(fadeTop); recycle(fadeBot);
        recycle(newTop); recycle(newBot);
        curTop = curBot = fadeTop = fadeBot = newTop = newBot = null;
        animating = false;
    }

    private static void recycle(Bitmap b) {
        if (b != null && !b.isRecycled()) b.recycle();
    }

    // ---------- face rendering ----------

    private Bitmap[] build(int d, boolean nightStyle) {
        Bitmap t = Bitmap.createBitmap(w, half, Bitmap.Config.ARGB_8888);
        Bitmap b = Bitmap.createBitmap(w, half, Bitmap.Config.ARGB_8888);
        paintFace(new Canvas(t), true, d, nightStyle);
        paintFace(new Canvas(b), false, d, nightStyle);
        return new Bitmap[]{t, b};
    }

    private void paintFace(Canvas c, boolean isTop, int d, boolean nightStyle) {
        c.save();
        if (!isTop) c.translate(0, -half);
        c.drawPath(isTop ? topPath : botPath, nightStyle ? nightStonePaint : dayStonePaint);
        // depth shading toward the split (under the digit so the numeral stays bright)
        c.drawPath(isTop ? topPath : botPath, isTop ? bakeShadeTop : bakeShadeBot);

        if (d >= 0) {
            c.save();
            c.clipRect(0, isTop ? 0 : half, w, isTop ? half : h);
            String s = String.valueOf(d);
            text.getTextBounds(s, 0, 1, bounds);
            float x = w / 2f - (bounds.left + bounds.right) / 2f;
            float y = h / 2f - refCenter;
            if (nightStyle) {
                text.setShader(null);
                text.setColor(Palette.NIGHT_AMBER);
                c.drawText(s, x, y, text);
            } else {
                float o = 2.5f * dp;
                c.drawText(s, x + o, y + o, textShadow);
                c.drawText(s, x, y, outline);
                text.setShader(goldShader);
                text.setColor(0xFFFFFFFF);
                c.drawText(s, x, y, text);
                text.setShader(null);
            }
            c.restore();
        }


        if (isTop) {
            edge.setColor(nightStyle ? 0x1FFFFFFF : 0x55FFFFFF);
            c.drawLine(radius, 1.5f, w - radius, 1.5f, edge);
        }
        c.restore();
    }

    // ---------- drawing ----------

    /** Draws the tile; returns true while this tile needs further frames. */
    boolean draw(Canvas c, long now, float nightF) {
        if (animating && debugFreeze < 0 && now - animStart >= FLIP_MS) finishFlip();
        if (fadeTop != null && fadeP >= 1f) endFade();
        if (curTop == null) return false;

        if (shadowBmp != null && nightF < 0.98f) {
            shadowPaint.setAlpha((int) (255 * (1f - nightF)));
            c.drawBitmap(shadowBmp, -shadowPad, -shadowPad + 5 * dp, shadowPaint);
        }

        if (!animating || (debugFreeze < 0 && now < animStart)) {
            drawStatic(c);
        } else {
            drawFlip(c, debugFreeze >= 0 ? debugFreeze : (now - animStart) / (float) FLIP_MS);
        }

        // split gap + hinge pins
        float gy = half;
        c.drawRect(0, gy - dp, w, gy + dp, gap);
        edge.setColor(0x22FFFFFF);
        c.drawLine(0, gy + dp + 0.5f, w, gy + dp + 0.5f, edge);
        pin.setColor(Palette.lerp(Palette.GOLD, Palette.NIGHT_AMBER_DIM, nightF));
        float pr = 3.2f * dp;
        c.drawCircle(6.5f * dp, gy, pr, pin);
        c.drawCircle(w - 6.5f * dp, gy, pr, pin);

        // rim
        float rwD = 2 * dp;
        if (nightF < 0.999f) {
            rimDay.setAlpha((int) (255 * (1f - nightF)));
            rect.set(rwD / 2, rwD / 2, w - rwD / 2, h - rwD / 2);
            c.drawRoundRect(rect, radius - rwD / 2, radius - rwD / 2, rimDay);
        }
        if (nightF > 0.001f) {
            rimNight.setAlpha((int) (255 * nightF));
            rect.set(dp / 2, dp / 2, w - dp / 2, h - dp / 2);
            c.drawRoundRect(rect, radius - dp / 2, radius - dp / 2, rimNight);
        }
        return animating || fadeTop != null;
    }

    private void drawStatic(Canvas c) {
        c.drawBitmap(curTop, 0, 0, bmpPaint);
        c.drawBitmap(curBot, 0, half, bmpPaint);
        if (fadeTop != null) {
            bmpPaint.setAlpha((int) (255 * Math.max(0f, 1f - fadeP)));
            c.drawBitmap(fadeTop, 0, 0, bmpPaint);
            c.drawBitmap(fadeBot, 0, half, bmpPaint);
            bmpPaint.setAlpha(255);
        }
    }

    private void drawFlip(Canvas c, float p) {
        if (p < PHASE1) {
            float u = p / PHASE1;
            float angle = 90f * u * u;
            c.drawBitmap(newTop, 0, 0, bmpPaint);
            c.drawBitmap(curBot, 0, half, bmpPaint);
            shadeBot.setAlpha((int) (210 * u));
            c.drawPath(botPath, shadeBot);
            drawFlap(c, curTop, topPath, 0, angle);
        } else {
            float u = (p - PHASE1) / (1f - PHASE1);
            c.drawBitmap(newTop, 0, 0, bmpPaint);
            c.drawBitmap(curBot, 0, half, bmpPaint);
            float fall = 0.72f;
            float angle;
            if (u < fall) {
                float v = u / fall;
                angle = -90f * (float) Math.pow(1f - v, 1.6);
            } else {
                float v = (u - fall) / (1f - fall);
                angle = -7f * (float) Math.sin(Math.PI * v) * (1f - v);
            }
            float sh = u < fall ? (1f - u / fall) : 0f;
            shadeTop.setAlpha((int) (200 * sh));
            c.drawPath(topPath, shadeTop);
            drawFlap(c, newBot, botPath, half, angle);
        }
    }

    private void drawFlap(Canvas c, Bitmap flap, Path shape, float yTop, float angle) {
        camera.save();
        camera.setLocation(0, 0, -(h * 3f) / 72f);
        camera.rotateX(-angle);
        camera.getMatrix(matrix);
        camera.restore();
        matrix.preTranslate(-w / 2f, -half);
        matrix.postTranslate(w / 2f, half);
        c.save();
        c.concat(matrix);
        c.drawBitmap(flap, 0, yTop, bmpPaint);
        float dark = (float) Math.sin(Math.toRadians(Math.abs(angle)));
        overlay.setAlpha((int) (150 * dark));
        c.drawPath(shape, overlay);
        c.restore();
    }
}
