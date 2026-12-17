package com.trydent.flipclock;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import java.util.Calendar;

/** Decides night/day from the ambient light sensor or a schedule. Call poll() about once a second. */
final class NightModeController implements SensorEventListener {
    interface Listener { void onNightChanged(boolean night); }

    private static final float ENTER_LUX = 3f, LEAVE_LUX = 10f;
    private static final long ENTER_MS = 15000, LEAVE_MS = 5000;

    private final Context ctx;
    private final Listener listener;
    private SensorManager sm;
    private Sensor light;
    private int mode;
    private int startMin, endMin;
    private boolean night;
    private boolean registered;
    private float lux = -1;
    private long belowSince, aboveSince;
    private final Calendar cal = Calendar.getInstance();

    NightModeController(Context c, Listener l) {
        ctx = c.getApplicationContext();
        listener = l;
    }

    boolean isNight() { return night; }

    void start() {
        mode = Prefs.nightMode(ctx);
        startMin = Prefs.nightStart(ctx);
        endMin = Prefs.nightEnd(ctx);
        lux = -1; belowSince = aboveSince = 0;
        if (mode == Prefs.NIGHT_AUTO) {
            sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
            light = sm != null ? sm.getDefaultSensor(Sensor.TYPE_LIGHT) : null;
            if (light != null) {
                registered = sm.registerListener(this, light, SensorManager.SENSOR_DELAY_NORMAL);
            }
        }
        night = false;
        poll(System.currentTimeMillis());
    }

    void stop() {
        if (registered && sm != null) sm.unregisterListener(this);
        registered = false;
        light = null;
    }

    void poll(long wallNow) {
        boolean n = night;
        if (mode == Prefs.NIGHT_OFF) {
            n = false;
        } else if (mode == Prefs.NIGHT_SCHEDULE || light == null || !registered) {
            n = inSchedule(wallNow);
        } else if (lux >= 0) {
            long t = android.os.SystemClock.elapsedRealtime();
            if (!night && lux < ENTER_LUX && belowSince != 0 && t - belowSince >= ENTER_MS) n = true;
            else if (night && lux > LEAVE_LUX && aboveSince != 0 && t - aboveSince >= LEAVE_MS) n = false;
        }
        if (n != night) {
            night = n;
            listener.onNightChanged(n);
        }
    }

    private boolean inSchedule(long wallNow) {
        cal.setTimeInMillis(wallNow);
        int m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (startMin == endMin) return false;
        if (startMin < endMin) return m >= startMin && m < endMin;
        return m >= startMin || m < endMin;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float v = e.values[0];
        long t = android.os.SystemClock.elapsedRealtime();
        boolean wasBelow = lux >= 0 && lux < ENTER_LUX;
        boolean wasAbove = lux > LEAVE_LUX;
        lux = v;
        boolean below = v < ENTER_LUX, above = v > LEAVE_LUX;
        if (below) { if (!wasBelow || belowSince == 0) belowSince = t; } else belowSince = 0;
        if (above) { if (!wasAbove || aboveSince == 0) aboveSince = t; } else aboveSince = 0;
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) {}
}
