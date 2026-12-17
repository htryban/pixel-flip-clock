package com.trydent.flipclock;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;

import java.util.Locale;

/** Typed access to the default preference file. */
final class Prefs {
    static final String FILE = "flipclock_prefs";

    static final int TIME_SYSTEM = 0, TIME_12 = 1, TIME_24 = 2;
    static final int NIGHT_AUTO = 0, NIGHT_SCHEDULE = 1, NIGHT_OFF = 2;

    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static int timeFormat(Context c) { return sp(c).getInt("time_format", TIME_SYSTEM); }

    static boolean use24h(Context c) {
        switch (timeFormat(c)) {
            case TIME_12: return false;
            case TIME_24: return true;
            default: return DateFormat.is24HourFormat(c);
        }
    }

    static boolean showSeconds(Context c) { return sp(c).getBoolean("show_seconds", true); }
    static boolean showWeather(Context c) { return sp(c).getBoolean("show_weather", true); }

    static boolean fahrenheit(Context c) {
        SharedPreferences s = sp(c);
        if (s.contains("fahrenheit")) return s.getBoolean("fahrenheit", true);
        String country = Locale.getDefault().getCountry();
        return "US".equals(country) || "LR".equals(country) || "MM".equals(country);
    }

    static String manualLat(Context c) { return sp(c).getString("manual_lat", ""); }
    static String manualLon(Context c) { return sp(c).getString("manual_lon", ""); }

    static int nightMode(Context c) { return sp(c).getInt("night_mode", NIGHT_AUTO); }
    /** Minutes after midnight. */
    static int nightStart(Context c) { return sp(c).getInt("night_start", 22 * 60); }
    static int nightEnd(Context c) { return sp(c).getInt("night_end", 7 * 60); }
    static int nightBrightness(Context c) { return sp(c).getInt("night_brightness", 5); }
}
