package com.trydent.flipclock;

import android.Manifest;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class SettingsActivity extends Activity {
    private SharedPreferences sp;
    private LinearLayout root;
    private float dp;
    private Typeface fraunces, lato, latoBold;
    private TextView wxStatus, startBtnLabel;
    private Button startBtn, endBtn;
    private WeatherRepository weather;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = Prefs.sp(this);
        dp = getResources().getDisplayMetrics().density;
        weather = new WeatherRepository(this);
        fraunces = font("fonts/Fraunces-SemiBold.ttf", Typeface.SERIF);
        lato = font("fonts/Lato-Regular.ttf", Typeface.SANS_SERIF);
        latoBold = font("fonts/Lato-Bold.ttf", Typeface.DEFAULT_BOLD);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Palette.CHARCOAL_A);
        sv.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (24 * dp);
        root.setPadding(pad, pad, pad, pad * 2);
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        setContentView(sv);
        sv.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets i = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return android.view.WindowInsets.CONSUMED;
        });

        TextView title = text("Flip Clock", 34, fraunces, Palette.GOLD);
        root.addView(title);
        root.addView(text("Stone-mosaic screensaver", 14, lato, Palette.GREY_STONE));

        // actions
        header("Screensaver");
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Preview", v -> startActivity(new Intent(this, PreviewActivity.class))));
        row.addView(button("Set as screensaver", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_DREAM_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Cannot open screensaver settings", Toast.LENGTH_SHORT).show();
            }
        }));
        root.addView(row);

        header("Clock");
        label("Time format");
        radios(new String[]{"System", "12-hour", "24-hour"}, sp.getInt("time_format", 0),
                i -> sp.edit().putInt("time_format", i).apply());
        toggle("Show seconds bar", Prefs.showSeconds(this), v -> sp.edit().putBoolean("show_seconds", v).apply());

        header("Weather");
        toggle("Show weather card", Prefs.showWeather(this), v -> sp.edit().putBoolean("show_weather", v).apply());
        label("Temperature unit");
        radios(new String[]{"\u00B0F", "\u00B0C"}, Prefs.fahrenheit(this) ? 0 : 1,
                i -> sp.edit().putBoolean("fahrenheit", i == 0).apply());
        root.addView(button("Use my location", v -> {
            if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                refreshWeather();
            } else {
                requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
            }
        }));
        label("Manual location (overrides device location)");
        LinearLayout ll = new LinearLayout(this);
        ll.addView(edit("Latitude", "manual_lat"), new LinearLayout.LayoutParams(0, -2, 1));
        ll.addView(edit("Longitude", "manual_lon"), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(ll);
        root.addView(button("Refresh weather now", v -> refreshWeather()));
        wxStatus = text(weather.getStatus(), 14, lato, Palette.GREY_STONE);
        root.addView(wxStatus);

        header("Night mode");
        radios(new String[]{"Auto (light sensor)", "Schedule", "Off"}, sp.getInt("night_mode", 0),
                i -> sp.edit().putInt("night_mode", i).apply());
        LinearLayout sched = new LinearLayout(this);
        startBtn = button("", v -> pickTime("night_start", 22 * 60));
        endBtn = button("", v -> pickTime("night_end", 7 * 60));
        sched.addView(startBtn);
        sched.addView(endBtn);
        root.addView(sched);
        updateTimeButtons();
        final TextView brLabel = label("");
        SeekBar sb = new SeekBar(this);
        sb.setMax(29);
        sb.setProgress(Prefs.nightBrightness(this) - 1);
        brLabel.setText("Night brightness: " + Prefs.nightBrightness(this) + "%");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                brLabel.setText("Night brightness: " + (p + 1) + "%");
                sp.edit().putInt("night_brightness", p + 1).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        sb.getProgressDrawable().setTintList(ColorStateList.valueOf(Palette.GOLD));
        sb.getThumb().setTintList(ColorStateList.valueOf(Palette.GOLD_LIGHT));
        root.addView(sb);
    }

    @Override
    protected void onResume() {
        super.onResume();
        wxStatus.setText(weather.getStatus());
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            sp.edit().remove("manual_lat").remove("manual_lon").apply();
            refreshWeather();
        } else {
            wxStatus.setText("Location permission denied");
        }
    }

    private void refreshWeather() {
        wxStatus.setText("Refreshing\u2026");
        weather.refresh((data, status) -> wxStatus.setText(status));
    }

    private void pickTime(String key, int def) {
        int m = sp.getInt(key, def);
        new TimePickerDialog(this, (v, h, mi) -> {
            sp.edit().putInt(key, h * 60 + mi).apply();
            updateTimeButtons();
        }, m / 60, m % 60, android.text.format.DateFormat.is24HourFormat(this)).show();
    }

    private void updateTimeButtons() {
        startBtn.setText("Start " + fmt(Prefs.nightStart(this)));
        endBtn.setText("End " + fmt(Prefs.nightEnd(this)));
    }

    private static String fmt(int m) {
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    // ---------------- UI helpers ----------------

    private Typeface font(String p, Typeface fb) {
        try { return Typeface.createFromAsset(getAssets(), p); } catch (Throwable t) { return fb; }
    }

    private TextView text(String s, float sp, Typeface tf, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        return t;
    }

    private void header(String s) {
        TextView t = text(s, 22, fraunces, Palette.GOLD);
        t.setPadding(0, (int) (28 * dp), 0, (int) (6 * dp));
        root.addView(t);
        View line = new View(this);
        line.setBackgroundColor(Palette.withAlpha(Palette.COPPER, 160));
        root.addView(line, new LinearLayout.LayoutParams(-1, (int) (1.5f * dp)));
    }

    private TextView label(String s) {
        TextView t = text(s, 15, lato, Palette.LIGHT_STONE);
        t.setPadding(0, (int) (12 * dp), 0, (int) (4 * dp));
        root.addView(t);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTypeface(latoBold);
        b.setTextColor(Palette.GOLD_LIGHT);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Palette.CHARCOAL_B);
        g.setCornerRadius(10 * dp);
        g.setStroke((int) (1.5f * dp), Palette.COPPER);
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(0, (int) (8 * dp), (int) (12 * dp), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    private void toggle(String s, boolean on, java.util.function.Consumer<Boolean> c) {
        Switch sw = new Switch(this);
        sw.setText(s);
        sw.setTypeface(lato);
        sw.setTextSize(16);
        sw.setTextColor(Palette.LIGHT_STONE);
        sw.setChecked(on);
        sw.setPadding(0, (int) (10 * dp), 0, (int) (10 * dp));
        sw.setOnCheckedChangeListener((CompoundButton v, boolean ch) -> c.accept(ch));
        root.addView(sw);
    }

    private void radios(String[] labels, int selected, java.util.function.IntConsumer c) {
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + i);
            rb.setText(labels[i]);
            rb.setTypeface(lato);
            rb.setTextColor(Palette.LIGHT_STONE);
            rb.setButtonTintList(ColorStateList.valueOf(Palette.GOLD));
            rb.setPadding(0, 0, (int) (18 * dp), 0);
            g.addView(rb);
        }
        g.check(1000 + selected);
        g.setOnCheckedChangeListener((grp, id) -> c.accept(id - 1000));
        root.addView(g);
    }

    private EditText edit(String hint, String key) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Palette.GREY_STONE);
        e.setTextColor(Palette.LIGHT_STONE);
        e.setTypeface(lato);
        e.setSingleLine();
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        e.setText(sp.getString(key, ""));
        e.setGravity(Gravity.START);
        e.getBackground().setTint(Palette.COPPER);
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                sp.edit().putString(key, s.toString().trim()).apply();
            }
        });
        return e;
    }
}
