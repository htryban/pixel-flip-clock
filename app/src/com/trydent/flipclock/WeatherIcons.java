package com.trydent.flipclock;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

/** Weather glyphs drawn purely with paths in a unit box (-0.5..0.5). */
final class WeatherIcons {
    static final int CLEAR_DAY = 0, CLEAR_NIGHT = 1, PARTLY_DAY = 2, PARTLY_NIGHT = 3,
            CLOUDY = 4, RAIN = 5, SNOW = 6, THUNDER = 7, FOG = 8;

    private static final Path CLOUD = new Path();
    private static final Path SUN_RAYS = new Path();
    private static final Path MOON = new Path();
    private static final Path BOLT = new Path();

    static {
        // cloud = union of circles + base rect
        Path tmp = new Path();
        tmp.addCircle(-0.20f, 0.02f, 0.15f, Path.Direction.CW);
        Path b = new Path();
        b.addCircle(0.02f, -0.09f, 0.22f, Path.Direction.CW);
        CLOUD.op(tmp, b, Path.Op.UNION);
        Path c3 = new Path();
        c3.addCircle(0.24f, 0.02f, 0.13f, Path.Direction.CW);
        Path t2 = new Path(CLOUD);
        CLOUD.op(t2, c3, Path.Op.UNION);
        Path rect = new Path();
        rect.addRect(-0.20f, 0.0f, 0.24f, 0.17f, Path.Direction.CW);
        Path t3 = new Path(CLOUD);
        CLOUD.op(t3, rect, Path.Op.UNION);

        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            float cx = (float) Math.cos(a), sy = (float) Math.sin(a);
            SUN_RAYS.moveTo(cx * 0.27f, sy * 0.27f);
            SUN_RAYS.lineTo(cx * 0.40f, sy * 0.40f);
        }

        Path m1 = new Path();
        m1.addCircle(0f, 0f, 0.30f, Path.Direction.CW);
        Path m2 = new Path();
        m2.addCircle(0.14f, -0.10f, 0.26f, Path.Direction.CW);
        MOON.op(m1, m2, Path.Op.DIFFERENCE);

        BOLT.moveTo(0.06f, -0.06f);
        BOLT.lineTo(-0.07f, 0.12f);
        BOLT.lineTo(0.0f, 0.12f);
        BOLT.lineTo(-0.05f, 0.30f);
        BOLT.lineTo(0.11f, 0.07f);
        BOLT.lineTo(0.03f, 0.07f);
        BOLT.close();
    }

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final Path scratch = new Path();

    WeatherIcons() {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }

    /** @param size icon box size in px; @param sw stroke width in px */
    void draw(Canvas c, int kind, float cx, float cy, float size, float sw, int goldCol, int stoneCol) {
        c.save();
        c.translate(cx, cy);
        c.scale(size, size);
        float s = sw / size;
        switch (kind) {
            case CLEAR_DAY:
                sun(c, 0, 0, 1f, s, goldCol);
                break;
            case CLEAR_NIGHT:
                moon(c, 0, 0, 1f, s, goldCol);
                break;
            case PARTLY_DAY:
                cloudClip(c, 0f, 0.10f, 0.9f);
                sun(c, 0.14f, -0.16f, 0.62f, s, goldCol);
                c.restore();
                cloud(c, 0f, 0.10f, 0.9f, s, stoneCol);
                break;
            case PARTLY_NIGHT:
                cloudClip(c, 0f, 0.10f, 0.9f);
                moon(c, 0.14f, -0.16f, 0.62f, s, goldCol);
                c.restore();
                cloud(c, 0f, 0.10f, 0.9f, s, stoneCol);
                break;
            case CLOUDY:
                cloud(c, 0f, 0.0f, 1.0f, s, stoneCol);
                break;
            case RAIN:
                cloud(c, 0f, -0.12f, 0.85f, s, stoneCol);
                stroke.setColor(goldCol);
                stroke.setStrokeWidth(s);
                for (int i = -1; i <= 1; i++) {
                    float x = i * 0.17f;
                    c.drawLine(x + 0.05f, 0.18f, x - 0.02f, 0.32f, stroke);
                }
                break;
            case SNOW:
                cloud(c, 0f, -0.12f, 0.85f, s, stoneCol);
                stroke.setColor(goldCol);
                stroke.setStrokeWidth(s * 0.9f);
                for (int i = -1; i <= 1; i++) {
                    float x = i * 0.18f, y = 0.26f + (i == 0 ? 0.04f : 0f);
                    c.drawLine(x - 0.05f, y, x + 0.05f, y, stroke);
                    c.drawLine(x, y - 0.05f, x, y + 0.05f, stroke);
                    c.drawLine(x - 0.035f, y - 0.035f, x + 0.035f, y + 0.035f, stroke);
                    c.drawLine(x - 0.035f, y + 0.035f, x + 0.035f, y - 0.035f, stroke);
                }
                break;
            case THUNDER:
                cloud(c, 0f, -0.14f, 0.85f, s, stoneCol);
                fill.setColor(goldCol);
                c.save();
                c.translate(0.02f, 0.08f);
                c.scale(0.9f, 0.9f);
                c.drawPath(BOLT, fill);
                c.restore();
                break;
            case FOG:
            default:
                stroke.setColor(stoneCol);
                stroke.setStrokeWidth(s * 1.1f);
                float[] ys = {-0.24f, -0.08f, 0.08f, 0.24f};
                float[] ls = {0.30f, 0.38f, 0.38f, 0.26f};
                float[] xo = {-0.04f, 0.04f, -0.02f, 0.05f};
                for (int i = 0; i < 4; i++) {
                    c.drawLine(xo[i] - ls[i], ys[i], xo[i] + ls[i], ys[i], stroke);
                }
                break;
        }
        c.restore();
    }

    /** Begins a save() with the cloud area clipped out; caller must restore(). */
    private void cloudClip(Canvas c, float x, float y, float sc) {
        c.save();
        m.setScale(sc, sc);
        m.postTranslate(x, y);
        CLOUD.transform(m, scratch);
        // grow the hole slightly via nothing; stroke gap handled by sun radius
        c.clipOutPath(scratch);
    }

    private void cloud(Canvas c, float x, float y, float sc, float s, int col) {
        c.save();
        c.translate(x, y);
        c.scale(sc, sc);
        stroke.setColor(col);
        stroke.setStrokeWidth(s / sc);
        c.drawPath(CLOUD, stroke);
        c.restore();
    }

    private void sun(Canvas c, float x, float y, float sc, float s, int col) {
        c.save();
        c.translate(x, y);
        c.scale(sc, sc);
        stroke.setColor(col);
        stroke.setStrokeWidth(s / sc);
        c.drawCircle(0, 0, 0.17f, stroke);
        c.drawPath(SUN_RAYS, stroke);
        c.restore();
    }

    private void moon(Canvas c, float x, float y, float sc, float s, int col) {
        c.save();
        c.translate(x, y);
        c.scale(sc, sc);
        stroke.setColor(col);
        stroke.setStrokeWidth(s / sc);
        c.drawPath(MOON, stroke);
        c.restore();
    }
}
