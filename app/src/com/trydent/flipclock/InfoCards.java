package com.trydent.flipclock;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Locale;

/** Bakes the date and weather cards into bitmaps (stone, shadow, rim and content). */
final class InfoCards {
    private final Typeface fraunces, lato, latoBold;
    private final float dp;
    private final WeatherIcons icons = new WeatherIcons();

    int cardW, cardH, pad;
    private Bitmap dateStone, wxStone;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF r = new RectF();

    InfoCards(Typeface fraunces, Typeface lato, Typeface latoBold, float dp) {
        this.fraunces = fraunces; this.lato = lato; this.latoBold = latoBold; this.dp = dp;
    }

    /** (Re)creates stone textures for the given card size. */
    void layout(int w, int h) {
        release();
        cardW = w; cardH = h;
        pad = (int) Math.ceil(16 * dp);
        dateStone = StoneTexture.generate(w, h, Palette.BEIGE, Palette.LIGHT_STONE, Palette.GREY_STONE, 41L);
        wxStone = StoneTexture.generate(w, h, Palette.COPPER, Palette.RUST, Palette.BEIGE, 77L);
    }

    void release() {
        if (dateStone != null) dateStone.recycle();
        if (wxStone != null) wxStone.recycle();
        dateStone = wxStone = null;
    }

    /** Bitmap includes shadow padding; draw it at (x - pad, y - pad). */
    private Bitmap base(Bitmap stone) {
        Bitmap out = Bitmap.createBitmap(cardW + 2 * pad, cardH + 2 * pad, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float rad = 12 * dp;
        c.translate(pad, pad);
        r.set(0, 0, cardW, cardH);

        // drop shadow
        p.setShader(null);
        p.setColor(0xFF000000);
        p.setStyle(Paint.Style.FILL);
        p.setShadowLayer(10 * dp, 0, 4 * dp, 0x99000000);
        c.drawRoundRect(r, rad, rad, p);
        p.clearShadowLayer();

        // stone
        p.setShader(new BitmapShader(stone, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, p);
        p.setShader(null);

        // top highlight
        p.setColor(0x55FFFFFF);
        p.setStrokeWidth(1);
        c.drawLine(rad, 1.5f, cardW - rad, 1.5f, p);

        // rim
        float rw = 2 * dp;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(rw);
        p.setShader(new LinearGradient(0, 0, 0, cardH, Palette.COPPER, Palette.RUST, Shader.TileMode.CLAMP));
        r.set(rw / 2, rw / 2, cardW - rw / 2, cardH - rw / 2);
        c.drawRoundRect(r, rad - rw / 2, rad - rw / 2, p);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        return out;
    }

    Bitmap bakeDate(String dow, String date) {
        Bitmap out = base(dateStone);
        Canvas c = new Canvas(out);
        c.translate(pad, pad);
        float cx = cardW / 2f;
        float k = cardH / (120f * dp);

        p.setTypeface(latoBold);
        p.setTextSize(14 * dp * k);
        p.setLetterSpacing(0.22f);
        p.setColor(Palette.INK);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(dow.toUpperCase(Locale.getDefault()), cx + 0.11f * 14 * dp * k, 36 * dp * k, p);
        p.setLetterSpacing(0f);

        p.setColor(Palette.GOLD_DARK);
        r.set(cx - 16 * dp * k, 47 * dp * k, cx + 16 * dp * k, 49 * dp * k);
        c.drawRoundRect(r, dp, dp, p);

        p.setTypeface(fraunces);
        float ts = 36 * dp * k;
        p.setTextSize(ts);
        float maxW = cardW - 28 * dp;
        float mw = p.measureText(date);
        if (mw > maxW) { ts *= maxW / mw; p.setTextSize(ts); }
        p.setColor(Palette.INK);
        c.drawText(date, cx, 90 * dp * k, p);
        p.setTextAlign(Paint.Align.LEFT);
        return out;
    }

    /** data may be null (unavailable). */
    Bitmap bakeWeather(WeatherRepository.Data d) {
        Bitmap out = base(wxStone);
        Canvas c = new Canvas(out);
        c.translate(pad, pad);
        float k = cardH / (120f * dp);
        float u = dp * k;

        int kind = d != null ? d.icon() : WeatherIcons.CLOUDY;
        int gold = d != null ? Palette.GOLD_LIGHT : Palette.withAlpha(Palette.GOLD_LIGHT, 120);
        int stoneCol = d != null ? Palette.LIGHT_STONE : Palette.withAlpha(Palette.LIGHT_STONE, 120);
        icons.draw(c, kind, 54 * u, 60 * u, 76 * u, 3f * u, gold, stoneCol);

        float tx = 108 * u;
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(fraunces);
        p.setTextSize(50 * u);
        p.setColor(Palette.LIGHT_STONE);
        String temp = d != null ? d.temp + "\u00B0" : "\u2014\u00B0";
        c.drawText(temp, tx, 62 * u, p);

        p.setTypeface(latoBold);
        p.setTextSize(15 * u);
        p.setColor(Palette.LIGHT_STONE);
        String cond = d != null ? d.condition() : "Weather unavailable";
        float maxW = cardW - tx - 12 * dp;
        while (p.measureText(cond) > maxW && p.getTextSize() > 8 * dp) p.setTextSize(p.getTextSize() - 0.5f);
        c.drawText(cond, tx, 86 * u, p);

        if (d != null) {
            p.setTypeface(lato);
            p.setTextSize(14 * u);
            p.setColor(Palette.withAlpha(Palette.LIGHT_STONE, 220));
            c.drawText("H " + d.hi + "\u00B0 \u00B7 L " + d.lo + "\u00B0", tx, 106 * u, p);
        }
        return out;
    }
}
