package com.trydent.flipclock;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Open-Meteo fetcher with SharedPreferences cache. All network work is off the main thread. */
final class WeatherRepository {
    static final long REFRESH_INTERVAL_MS = 30 * 60 * 1000L;
    static final long STALE_MS = 3 * 60 * 60 * 1000L;

    static final class Day {
        String date; // yyyy-MM-dd
        int max, min, code;
        int icon() { return iconFor(code, true); }
    }

    static final class Data {
        int temp, hi, lo, code;
        boolean isDay, fahrenheit;
        long ts;
        java.util.List<Day> forecast = new java.util.ArrayList<>();

        boolean isStale(long now) { return now - ts > STALE_MS; }
        int icon() { return iconFor(code, isDay); }
        String condition() { return conditionFor(code); }
    }

    interface Listener {
        /** Called on the main thread. data may be null if there is no cache and the fetch failed. */
        void onWeather(Data data, String status);
    }

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "flipclock-weather");
        t.setDaemon(true);
        return t;
    });

    private final Context ctx;
    private final SharedPreferences sp;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;

    WeatherRepository(Context c) {
        ctx = c.getApplicationContext();
        sp = Prefs.sp(ctx);
    }

    /** Cached data converted to the currently selected unit, or null. */
    Data getCached() {
        long ts = sp.getLong("wx_ts", 0);
        if (ts == 0) return null;
        Data d = new Data();
        d.temp = sp.getInt("wx_temp", 0);
        d.hi = sp.getInt("wx_hi", 0);
        d.lo = sp.getInt("wx_lo", 0);
        d.code = sp.getInt("wx_code", 3);
        d.isDay = sp.getBoolean("wx_isday", true);
        d.fahrenheit = sp.getBoolean("wx_f", true);
        d.ts = ts;
        parseForecast(sp.getString("wx_fc", ""), d.forecast);
        boolean wantF = Prefs.fahrenheit(ctx);
        if (wantF != d.fahrenheit) {
            d.temp = convert(d.temp, d.fahrenheit);
            d.hi = convert(d.hi, d.fahrenheit);
            d.lo = convert(d.lo, d.fahrenheit);
            d.fahrenheit = wantF;
            for (Day day : d.forecast) { day.max = convert(day.max, !wantF); day.min = convert(day.min, !wantF); }
        }
        return d;
    }

    /** Cache format: date,max,min,code;date,max,min,code;... Malformed input yields an empty list. */
    private static void parseForecast(String s, java.util.List<Day> out) {
        out.clear();
        if (s == null || s.isEmpty()) return;
        try {
            for (String part : s.split(";")) {
                String[] f = part.split(",");
                if (f.length != 4) { out.clear(); return; }
                Day day = new Day();
                day.date = f[0];
                day.max = Integer.parseInt(f[1]);
                day.min = Integer.parseInt(f[2]);
                day.code = Integer.parseInt(f[3]);
                out.add(day);
            }
        } catch (NumberFormatException e) {
            out.clear();
        }
    }

    private static int convert(int v, boolean fromF) {
        return fromF ? Math.round((v - 32) * 5f / 9f) : Math.round(v * 9f / 5f + 32);
    }

    String getStatus() { return sp.getString("wx_status", "No update yet"); }

    boolean isCacheOlderThan(long ms) {
        long ts = sp.getLong("wx_ts", 0);
        // a cache written before the forecast existed counts as stale, so the forecast shows straight away
        return ts == 0 || !sp.contains("wx_fc") || System.currentTimeMillis() - ts > ms;
    }

    void refresh(final Listener l) {
        if (running) return;
        running = true;
        EXEC.execute(() -> {
            String status;
            try {
                status = fetch();
            } catch (Throwable t) {
                status = "Error: " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName());
            }
            sp.edit().putString("wx_status", status).apply();
            final String st = status;
            running = false;
            main.post(() -> {
                if (l != null) l.onWeather(getCached(), st);
            });
        });
    }

    // ---- worker thread ----

    private String fetch() throws Exception {
        double[] loc = resolveLocation();
        if (loc == null) return "No location (grant permission or enter coordinates)";
        boolean f = Prefs.fahrenheit(ctx);
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
                        + "&temperature_unit=%s&timezone=auto&forecast_days=6",
                loc[0], loc[1], f ? "fahrenheit" : "celsius");
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(10000);
            con.setReadTimeout(10000);
            con.setRequestProperty("Accept", "application/json");
            int rc = con.getResponseCode();
            if (rc != 200) return "Error: HTTP " + rc;
            StringBuilder sb = new StringBuilder();
            try (InputStream in = con.getInputStream();
                 BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                char[] buf = new char[4096];
                int n;
                while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
            }
            JSONObject root = new JSONObject(sb.toString());
            JSONObject cur = root.getJSONObject("current");
            JSONObject daily = root.getJSONObject("daily");
            JSONArray mx = daily.getJSONArray("temperature_2m_max");
            JSONArray mn = daily.getJSONArray("temperature_2m_min");
            JSONArray times = daily.optJSONArray("time");
            JSONArray codes = daily.optJSONArray("weather_code");
            StringBuilder fc = new StringBuilder();
            if (times != null && codes != null) {
                for (int i = 1; i <= 5 && i < times.length() && i < mx.length() && i < mn.length()
                        && i < codes.length(); i++) {
                    if (mx.isNull(i) || mn.isNull(i) || codes.isNull(i)) break;
                    if (fc.length() > 0) fc.append(';');
                    fc.append(times.getString(i)).append(',').append(Math.round(mx.getDouble(i))).append(',')
                            .append(Math.round(mn.getDouble(i))).append(',').append(codes.getInt(i));
                }
            }
            long now = System.currentTimeMillis();
            sp.edit()
                    .putString("wx_fc", fc.toString())
                    .putInt("wx_temp", (int) Math.round(cur.getDouble("temperature_2m")))
                    .putInt("wx_code", cur.getInt("weather_code"))
                    .putBoolean("wx_isday", cur.optInt("is_day", 1) == 1)
                    .putInt("wx_hi", (int) Math.round(mx.getDouble(0)))
                    .putInt("wx_lo", (int) Math.round(mn.getDouble(0)))
                    .putBoolean("wx_f", f)
                    .putLong("wx_ts", now)
                    .apply();
            return "Updated " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(now));
        } finally {
            con.disconnect();
        }
    }

    /** Manual > last known device location > cached location. Rounded to 2 decimals. */
    private double[] resolveLocation() {
        try {
            String la = Prefs.manualLat(ctx).trim(), lo = Prefs.manualLon(ctx).trim();
            if (!la.isEmpty() && !lo.isEmpty()) {
                double a = Double.parseDouble(la), b = Double.parseDouble(lo);
                if (Math.abs(a) <= 90 && Math.abs(b) <= 180) return new double[]{round2(a), round2(b)};
            }
        } catch (NumberFormatException ignored) {
        }
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
                Location best = null;
                if (lm != null) {
                    for (String p : new String[]{"fused", "network", "gps", "passive"}) {
                        try {
                            Location l = lm.getLastKnownLocation(p);
                            if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                        } catch (SecurityException | IllegalArgumentException ignored) {
                        }
                    }
                }
                if (best != null) {
                    double a = round2(best.getLatitude()), b = round2(best.getLongitude());
                    sp.edit().putString("loc_lat", Double.toString(a))
                            .putString("loc_lon", Double.toString(b)).apply();
                    return new double[]{a, b};
                }
            } catch (SecurityException ignored) {
            }
        }
        try {
            String a = sp.getString("loc_lat", null), b = sp.getString("loc_lon", null);
            if (a != null && b != null) return new double[]{Double.parseDouble(a), Double.parseDouble(b)};
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    // ---- WMO mapping ----

    static int iconFor(int code, boolean isDay) {
        if (code == 0) return isDay ? WeatherIcons.CLEAR_DAY : WeatherIcons.CLEAR_NIGHT;
        if (code == 1 || code == 2) return isDay ? WeatherIcons.PARTLY_DAY : WeatherIcons.PARTLY_NIGHT;
        if (code == 3) return WeatherIcons.CLOUDY;
        if (code == 45 || code == 48) return WeatherIcons.FOG;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return WeatherIcons.RAIN;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return WeatherIcons.SNOW;
        if (code >= 95 && code <= 99) return WeatherIcons.THUNDER;
        return WeatherIcons.CLOUDY;
    }

    static String conditionFor(int code) {
        if (code == 0) return "Clear";
        if (code == 1) return "Mostly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 80 && code <= 82) return "Showers";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "Snow";
        if (code >= 95 && code <= 99) return "Thunderstorm";
        return "Cloudy";
    }
}
