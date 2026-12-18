package com.trydent.flipclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/** The whole flip-clock composition: tiles, separator, cards, night fade, drift. */
public class FlipClockView extends View implements NightModeController.Listener {
    private static final long STAGGER_MS = 120;
    private static final long NIGHT_FADE_MS = 2000;
    private static final long DRIFT_EVERY_MS = 60_000, DRIFT_MS = 3000;
    private static final long SWAP_EVERY_MS = 15 * 60_000L, SWAP_MS = 1400;
    private static final long DEMO_STEP_MS = 3000;

    private final Context ctx;
    private final float dp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Typeface fraunces, lato, latoBold;

    private final FlipTile[] tiles = {new FlipTile(), new FlipTile(), new FlipTile(), new FlipTile()};
    private final Bitmap[] stones = new Bitmap[4];
    private Bitmap shadowBmp;
    private final InfoCards cards;
    private Bitmap dateBmp, wxBmp;
    private boolean dateDirty = true, wxDirty = true, built;

    private final NightModeController nightCtl;
    private final WeatherRepository weather;
    private WeatherRepository.Data wx;

    // settings snapshot
    private boolean use24h, showSeconds, showWeather, fahrenheit;
    private int nightBrightnessPct = 5;

    // layout
    private boolean landscape;
    private int tileW, tileH, cardW, cardH, weatherW;
    private float clockW, clockBoxH, extrasH, cardsGap, nightLineH, cardGapX;
    private final float[] tx = new float[4], ty = new float[4];
    private float sepCx, sepCy, diamond;
    private float clockLeft;

    // state
    private boolean started;
    private Boolean forced;
    private boolean nightTarget;
    private float nightF;
    private long lastFrame;
    private boolean cardsAbove;
    private boolean swapping;
    private long swapStart, lastSwap, lastDrift;
    private boolean oldAbove;
    private float driftFx, driftFy, driftTx, driftTy;
    private long driftStart = -DRIFT_MS;
    private final Random rnd = new Random();
    private boolean firstUpdate = true;
    private boolean demo;
    private long demoBase, demoStart;
    private int lastDayKey = -1;
    private boolean lastPm;
    private String nightLine = "";
    private Window hostWindow;

    private final Calendar cal = Calendar.getInstance();
    private SimpleDateFormat dowFmt, dateFmt, shortFmt;
    private final Date tmpDate = new Date();
    private final int[] digits = new int[4];

    // paints
    private final Paint bgPaint = new Paint();
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint diamondPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ampmPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint cardPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path diamondPath = new Path();
    private final RectF rect = new RectF();

    private boolean pulsing;

    public FlipClockView(Context context) {
        super(context);
        ctx = context;
        dp = context.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_NONE, null);
        fraunces = font("fonts/Fraunces-SemiBold.ttf", Typeface.SERIF);
        lato = font("fonts/Lato-Regular.ttf", Typeface.SANS_SERIF);
        latoBold = font("fonts/Lato-Bold.ttf", Typeface.DEFAULT_BOLD);
        cards = new InfoCards(fraunces, lato, latoBold, dp);
        nightCtl = new NightModeController(context, this);
        weather = new WeatherRepository(context);

        ampmPaint.setTypeface(latoBold);
        ampmPaint.setTextSize(23 * dp);
        ampmPaint.setLetterSpacing(0.2f);
        ampmPaint.setTextAlign(Paint.Align.RIGHT);
        linePaint.setTypeface(lato);
        linePaint.setTextSize(30 * dp);
        linePaint.setLetterSpacing(0.04f);
        linePaint.setTextAlign(Paint.Align.CENTER);
        barPaint.setStyle(Paint.Style.FILL);
        diamondPaint.setStyle(Paint.Style.FILL);
        setKeepScreenOn(false);
    }

    private Typeface font(String path, Typeface fallback) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), path);
        } catch (Throwable t) {
            return fallback;
        }
    }

    // ------------------------------------------------------------------ public API

    /** Lets the view dim the window in night mode (dream or activity window). */
    public void setHostWindow(Window w) { hostWindow = w; }

    public void setForceNight(Boolean f) {
        forced = f;
        if (started) evaluateNight(false);
    }

    public boolean isNightTarget() { return nightTarget; }

    public void setDemo(boolean d) {
        demo = d;
        demoBase = System.currentTimeMillis();
        demoStart = SystemClock.uptimeMillis();
    }

    /** Flips every changed digit from the previous minute to the current time. */
    public void replayFlip() {
        long ms = now() - 60_000L;
        computeDigits(ms, digits);
        for (int i = 0; i < 4; i++) tiles[i].setDigit(digits[i], false, 0);
        handler.postDelayed(() -> updateTime(true), 80);
        invalidate();
    }

    public void start() {
        if (started) return;
        started = true;
        loadSettings();
        cal.setTimeZone(java.util.TimeZone.getDefault());
        buildFormats();
        firstUpdate = true;
        lastDayKey = -1;
        dateDirty = wxDirty = true;
        lastSwap = lastDrift = SystemClock.uptimeMillis();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_LOCALE_CHANGED);
        ctx.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);

        nightCtl.start();
        evaluateNight(true);

        wx = showWeather ? weather.getCached() : null;
        if (showWeather) {
            if (weather.isCacheOlderThan(WeatherRepository.REFRESH_INTERVAL_MS)) weather.refresh(wxListener);
            handler.postDelayed(weatherTimer, WeatherRepository.REFRESH_INTERVAL_MS);
        }
        updateTime(false);
        firstUpdate = false;
        scheduleTick();
        startPulse();
        invalidate();
    }

    public void stop() {
        if (!started) return;
        started = false;
        handler.removeCallbacksAndMessages(null);
        pulsing = false;
        try {
            ctx.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
        nightCtl.stop();
        if (hostWindow != null) {
            try {
                WindowManager.LayoutParams lp = hostWindow.getAttributes();
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
                hostWindow.setAttributes(lp);
            } catch (Throwable ignored) {
            }
        }
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
        releaseBitmaps();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        built = false;
        bgPaint.setShader(new LinearGradient(0, 0, 0, h, Palette.CHARCOAL_A, Palette.CHARCOAL_B,
                Shader.TileMode.CLAMP));
    }

    private void releaseBitmaps() {
        for (FlipTile t : tiles) t.release();
        for (int i = 0; i < 4; i++) {
            if (stones[i] != null) stones[i].recycle();
            stones[i] = null;
        }
        if (shadowBmp != null) shadowBmp.recycle();
        shadowBmp = null;
        cards.release();
        if (dateBmp != null) dateBmp.recycle();
        if (wxBmp != null) wxBmp.recycle();
        dateBmp = wxBmp = null;
        dateDirty = wxDirty = true;
        built = false;
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (!started) return;
            cal.setTimeZone(java.util.TimeZone.getDefault());
            buildFormats();
            lastDayKey = -1;
            dateDirty = true;
            use24h = Prefs.use24h(ctx);
            updateTime(true);
            invalidate();
        }
    };

    private final WeatherRepository.Listener wxListener = (data, status) -> {
        if (!started) return;
        wx = showWeather ? data : null;
        wxDirty = true;
        dateDirty = true;
        invalidate();
    };

    private final Runnable weatherTimer = new Runnable() {
        @Override
        public void run() {
            if (!started || !showWeather) return;
            weather.refresh(wxListener);
            handler.postDelayed(this, WeatherRepository.REFRESH_INTERVAL_MS);
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            tickSecond();
            scheduleTick();
        }
    };

    private final Runnable pulse = new Runnable() {
        @Override
        public void run() {
            if (!started || !pulsing) return;
            if (nightF < 0.999f || !nightTarget) {
                invalidate();
                handler.postDelayed(this, 100);
            } else {
                pulsing = false;
            }
        }
    };

    private void startPulse() {
        if (!pulsing && started) {
            pulsing = true;
            handler.postDelayed(pulse, 100);
        }
    }

    private void scheduleTick() {
        long wall = System.currentTimeMillis();
        long delay = 1000 - (wall % 1000) + 3;
        handler.postDelayed(ticker, delay);
    }

    private void tickSecond() {
        long up = SystemClock.uptimeMillis();
        long wall = System.currentTimeMillis();
        nightCtl.poll(wall);
        evaluateNight(false);
        updateTime(true);
        if (up - lastDrift >= DRIFT_EVERY_MS) {
            lastDrift = up;
            driftFx = currentDriftX(up);
            driftFy = currentDriftY(up);
            driftTx = (rnd.nextFloat() * 2f - 1f) * 24 * dp;
            driftTy = (rnd.nextFloat() * 2f - 1f) * 16 * dp;
            driftStart = up;
        }
        if (up - lastSwap >= SWAP_EVERY_MS && !swapping) {
            lastSwap = up;
            oldAbove = cardsAbove;
            cardsAbove = !cardsAbove;
            swapping = true;
            swapStart = up;
        }
        invalidate();
    }

    // ------------------------------------------------------------------ settings / night

    private void loadSettings() {
        use24h = Prefs.use24h(ctx);
        showSeconds = Prefs.showSeconds(ctx);
        showWeather = Prefs.showWeather(ctx);
        fahrenheit = Prefs.fahrenheit(ctx);
        nightBrightnessPct = Math.max(1, Math.min(30, Prefs.nightBrightness(ctx)));
    }

    private void buildFormats() {
        Locale l = Locale.getDefault();
        dowFmt = new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "EEEE"), l);
        dateFmt = new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "MMMMd"), l);
        shortFmt = new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, "EEEMMMd"), l);
        java.util.TimeZone tz = cal.getTimeZone();
        dowFmt.setTimeZone(tz); dateFmt.setTimeZone(tz); shortFmt.setTimeZone(tz);
    }

    @Override
    public void onNightChanged(boolean night) {
        evaluateNight(false);
    }

    private void evaluateNight(boolean initial) {
        boolean n = forced != null ? forced : nightCtl.isNight();
        if (n == nightTarget && !initial) return;
        nightTarget = n;
        if (initial) {
            nightF = n ? 1f : 0f;
        }
        for (FlipTile t : tiles) t.setNight(n, !initial);
        applyBrightness();
        if (!n) startPulse();
        invalidate();
    }

    private void applyBrightness() {
        if (hostWindow == null) return;
        try {
            WindowManager.LayoutParams lp = hostWindow.getAttributes();
            lp.screenBrightness = nightTarget ? nightBrightnessPct / 100f
                    : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            hostWindow.setAttributes(lp);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ time

    private long now() {
        long wall = System.currentTimeMillis();
        if (!demo) return wall;
        long steps = (SystemClock.uptimeMillis() - demoStart) / DEMO_STEP_MS;
        return wall + steps * 60_000L;
    }

    private void computeDigits(long ms, int[] out) {
        cal.setTimeInMillis(ms);
        int hh = cal.get(Calendar.HOUR_OF_DAY), mm = cal.get(Calendar.MINUTE);
        if (use24h) {
            out[0] = hh / 10; out[1] = hh % 10;
        } else {
            int h12 = hh % 12;
            if (h12 == 0) h12 = 12;
            out[0] = h12 >= 10 ? 1 : -1;
            out[1] = h12 % 10;
        }
        out[2] = mm / 10; out[3] = mm % 10;
    }

    private void updateTime(boolean animate) {
        long ms = now();
        computeDigits(ms, digits);
        long up = SystemClock.uptimeMillis();
        int k = 0;
        for (int i = 3; i >= 0; i--) {
            if (tiles[i].digit() != digits[i]) {
                tiles[i].setDigit(digits[i], animate && !firstUpdate, up + k * STAGGER_MS);
                k++;
            }
        }
        lastPm = cal.get(Calendar.HOUR_OF_DAY) >= 12;
        int dayKey = cal.get(Calendar.YEAR) * 400 + cal.get(Calendar.DAY_OF_YEAR);
        if (dayKey != lastDayKey) {
            lastDayKey = dayKey;
            dateDirty = true;
        }
        if (animate && k > 0) invalidate();
    }

    // ------------------------------------------------------------------ layout & bitmaps

    private void doLayout() {
        int W = getWidth(), H = getHeight();
        landscape = W > H;
        float sc = 1f;
        float total = 0;
        for (int it = 0; it < 3; it++) {
            computeLayout(W, H, sc);
            total = clockBoxH + extrasH + cardsGap + cardH;
            if (total <= 0.9f * H) break;
            sc *= 0.9f * H / total;
        }
        extrasH = 58 * dp;
        nightLineH = 46 * dp;

        releaseTilesAndCards();
        float pad = 18 * dp;
        shadowBmp = Bitmap.createBitmap((int) (tileW + 2 * pad), (int) (tileH + 2 * pad), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(shadowBmp);
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setColor(0xB0000000);
        sp.setMaskFilter(new BlurMaskFilter(9 * dp, BlurMaskFilter.Blur.NORMAL));
        rect.set(pad + 2 * dp, pad + 2 * dp, pad + tileW - 2 * dp, pad + tileH - 2 * dp);
        c.drawRoundRect(rect, 14 * dp, 14 * dp, sp);

        for (int i = 0; i < 4; i++) {
            boolean hour = i < 2;
            stones[i] = hour
                    ? StoneTexture.generate(tileW, tileH & ~1, Palette.TILE_TEAL_DEEP, Palette.TILE_TEAL, Palette.TILE_TEAL_ACCENT, 11L + i * 7)
                    : StoneTexture.generate(tileW, tileH & ~1, Palette.TILE_SLATE, Palette.TILE_SLATE, Palette.TILE_SLATE_ACCENT, 31L + i * 5);
            tiles[i].configure(tileW, tileH, dp, fraunces, stones[i], shadowBmp, pad);
            tiles[i].setNight(nightTarget, false);
        }
        cards.layout(cardW, cardH, weatherW);
        dateDirty = wxDirty = true;
        built = true;
    }

    private void computeLayout(int W, int H, float sc) {
        float t;
        float gIn;
        if (landscape) {
            t = 0.88f * W / 4.4f * sc;
            gIn = 0.04f * t;
            float sepW = 0.32f * t;
            clockW = 4 * t + 2 * gIn + sepW;
            tx[0] = 0; tx[1] = t + gIn; tx[2] = 2 * t + gIn + sepW; tx[3] = 3 * t + 2 * gIn + sepW;
            ty[0] = ty[1] = ty[2] = ty[3] = 0;
            tileW = Math.round(t);
            tileH = Math.round(1.45f * t) & ~1;
            clockBoxH = tileH;
            sepCx = 2 * t + gIn + sepW / 2f;
            sepCy = tileH / 2f;
        } else {
            t = 0.86f * W / 2.04f * sc;
            gIn = 0.04f * t;
            float rg = 0.08f * t;
            clockW = 2 * t + gIn;
            tx[0] = 0; tx[1] = t + gIn; tx[2] = 0; tx[3] = t + gIn;
            tileW = Math.round(t);
            tileH = Math.round(1.45f * t) & ~1;
            ty[0] = ty[1] = 0; ty[2] = ty[3] = tileH + rg;
            clockBoxH = 2 * tileH + rg;
        }
        diamond = 0.045f * t;
        cardW = (int) Math.min(1.75f * (landscape ? t : Math.min(t, 200 * dp * sc)), 0.44f * W);
        cardH = (int) (0.4f * cardW);
        cardGapX = 32 * dp;
        if (showWeather) {
            float tot = cardW + cardGapX + Math.round(1.32f * cardW);
            if (tot > 0.92f * W) {
                float s2 = (0.92f * W - cardGapX) / (cardW + Math.round(1.32f * cardW));
                cardW = (int) (cardW * s2);
                cardH = (int) (0.4f * cardW);
            }
        }
        weatherW = Math.round(1.32f * cardW);
        cardGapX = 32 * dp;
        cardsGap = 34 * dp;
        extrasH = 58 * dp;
        clockLeft = (W - clockW) / 2f;
    }

    private void releaseTilesAndCards() {
        for (FlipTile t : tiles) t.release();
        for (int i = 0; i < 4; i++) {
            if (stones[i] != null) stones[i].recycle();
            stones[i] = null;
        }
        if (shadowBmp != null) shadowBmp.recycle();
        shadowBmp = null;
        cards.release();
        if (dateBmp != null) dateBmp.recycle();
        if (wxBmp != null) wxBmp.recycle();
        dateBmp = wxBmp = null;
    }

    private void rebakeCards() {
        if (cards.cardW <= 0) return;
        if (dateDirty) {
            long ms = now();
            tmpDate.setTime(ms);
            if (dateBmp != null) dateBmp.recycle();
            dateBmp = cards.bakeDate(dowFmt.format(tmpDate), dateFmt.format(tmpDate));
            String line = shortFmt.format(tmpDate);
            if (showWeather && wx != null) line += "  \u00B7  " + wx.temp + "\u00B0";
            nightLine = line;
            dateDirty = false;
        }
        if (wxDirty) {
            if (wxBmp != null) wxBmp.recycle();
            wxBmp = showWeather ? cards.bakeWeather(wx) : null;
            wxDirty = false;
        }
    }

    // ------------------------------------------------------------------ drawing

    private float currentDriftX(long up) {
        float p = driftProgress(up);
        return driftFx + (driftTx - driftFx) * p;
    }

    private float currentDriftY(long up) {
        float p = driftProgress(up);
        return driftFy + (driftTy - driftFy) * p;
    }

    private float driftProgress(long up) {
        float p = Math.min(1f, Math.max(0f, (up - driftStart) / (float) DRIFT_MS));
        return p * p * (3f - 2f * p);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int W = getWidth(), H = getHeight();
        if (W == 0 || H == 0) return;
        if (!built) doLayout();
        rebakeCards();

        long up = SystemClock.uptimeMillis();
        boolean anim = false;
        float dt = lastFrame == 0 ? 0 : Math.min(100, up - lastFrame);
        lastFrame = up;

        // night factor
        float tgt = nightTarget ? 1f : 0f;
        if (nightF != tgt) {
            float step = dt / NIGHT_FADE_MS;
            nightF = nightF < tgt ? Math.min(tgt, nightF + step) : Math.max(tgt, nightF - step);
            anim = true;
        }
        float f = nightF;
        for (FlipTile t : tiles) {
            if (t.isFading()) t.fadeP = nightTarget ? f : 1f - f;
        }

        // background
        canvas.drawColor(0xFF000000);
        if (f < 0.999f) {
            bgPaint.setAlpha((int) (255 * (1f - f)));
            canvas.drawRect(0, 0, W, H, bgPaint);
        }

        // drift
        float dxp = currentDriftX(up), dyp = currentDriftY(up);
        if (up - driftStart < DRIFT_MS) anim = true;
        canvas.save();
        canvas.translate(dxp, dyp);

        // vertical placement
        float total = clockBoxH + extrasH + cardsGap + cardH;
        float top0 = (H - total) / 2f;
        float swapP = 1f;
        if (swapping) {
            swapP = Math.min(1f, (up - swapStart) / (float) SWAP_MS);
            if (swapP >= 1f) swapping = false; else anim = true;
        }
        float topOld = (swapping ? oldAbove : cardsAbove) ? top0 + cardH + cardsGap : top0;
        float topNew = cardsAbove ? top0 + cardH + cardsGap : top0;
        float e = swapP * swapP * (3f - 2f * swapP);
        float clockTopDay = swapping ? topOld + (topNew - topOld) * e : topNew;
        float nightTotal = clockBoxH + extrasH + nightLineH;
        float clockTopNight = (H - nightTotal) / 2f;
        float clockTop = clockTopDay + (clockTopNight - clockTopDay) * f;

        // tiles
        for (int i = 0; i < 4; i++) {
            canvas.save();
            canvas.translate(clockLeft + tx[i], clockTop + ty[i]);
            if (tiles[i].draw(canvas, up, f)) anim = true;
            canvas.restore();
        }

        // separator (landscape)
        if (landscape) {
            float pa = 1f;
            if (f < 0.999f) {
                long ms = now() % 1000;
                pa = 0.55f + 0.45f * (0.5f + 0.5f * (float) Math.cos(2 * Math.PI * ms / 1000.0));
            }
            int col = Palette.lerp(Palette.GOLD, Palette.NIGHT_AMBER_DIM, f);
            float a = pa + (0.8f - pa) * f;
            diamondPaint.setColor(col);
            diamondPaint.setAlpha((int) (255 * a));
            float cx = clockLeft + sepCx, cy = clockTop + sepCy;
            float off = tileH * 0.1f;
            drawDiamond(canvas, cx, cy - off, diamond);
            drawDiamond(canvas, cx, cy + off, diamond);
        }

        // seconds bar
        float barY = clockTop + clockBoxH + 20 * dp;
        if (showSeconds && f < 0.999f) {
            float frac = (now() % 60000L) / 60000f;
            barPaint.setColor(Palette.GOLD);
            barPaint.setAlpha((int) (28 * (1f - f)));
            canvas.drawRect(clockLeft, barY, clockLeft + clockW, barY + 3 * dp, barPaint);
            barPaint.setAlpha((int) (128 * (1f - f)));
            canvas.drawRect(clockLeft, barY, clockLeft + clockW * frac, barY + 3 * dp, barPaint);
        }

        // AM / PM
        if (!use24h) {
            ampmPaint.setColor(Palette.lerp(Palette.GOLD, Palette.NIGHT_AMBER_DIM, f));
            canvas.drawText(lastPm ? "PM" : "AM", clockLeft + clockW - 2 * dp, clockTop + clockBoxH + 50 * dp, ampmPaint);
        }

        // cards
        if (f < 0.999f && dateBmp != null) {
            if (swapping) {
                float aOld = 1f - Math.min(1f, swapP * 2f);
                float aNew = Math.max(0f, swapP * 2f - 1f);
                drawCards(canvas, W, (oldAbove ? top0 : top0 + clockBoxH + extrasH + cardsGap), aOld * (1f - f));
                drawCards(canvas, W, (cardsAbove ? top0 : top0 + clockBoxH + extrasH + cardsGap), aNew * (1f - f));
            } else {
                drawCards(canvas, W, cardsAbove ? top0 : top0 + clockBoxH + extrasH + cardsGap, 1f - f);
            }
        }

        // night one-liner
        if (f > 0.001f) {
            linePaint.setColor(Palette.NIGHT_AMBER);
            linePaint.setAlpha((int) (255 * f));
            canvas.drawText(nightLine, W / 2f, clockTop + clockBoxH + extrasH + 18 * dp, linePaint);
        }

        canvas.restore();

        if (anim) postInvalidateOnAnimation();
        else lastFrame = 0;
    }

    private void drawCards(Canvas c, int W, float top, float alpha) {
        if (alpha <= 0.003f) return;
        boolean both = showWeather;
        float rowW = both ? cardW + weatherW + cardGapX : cardW;
        float left = (W - rowW) / 2f;
        int pad = cards.pad;
        cardPaint.setAlpha((int) (255 * alpha));
        c.drawBitmap(dateBmp, left - pad, top - pad, cardPaint);
        if (both && wxBmp != null) {
            boolean stale = wx == null || wx.isStale(System.currentTimeMillis());
            cardPaint.setAlpha((int) (255 * alpha * (wx == null ? 0.75f : stale ? 0.7f : 1f)));
            c.drawBitmap(wxBmp, left + cardW + cardGapX - pad, top - pad, cardPaint);
        }
        cardPaint.setAlpha(255);
    }

    private void drawDiamond(Canvas c, float cx, float cy, float r) {
        diamondPath.rewind();
        diamondPath.moveTo(cx, cy - r * 1.25f);
        diamondPath.lineTo(cx + r, cy);
        diamondPath.lineTo(cx, cy + r * 1.25f);
        diamondPath.lineTo(cx - r, cy);
        diamondPath.close();
        c.drawPath(diamondPath, diamondPaint);
    }
}
