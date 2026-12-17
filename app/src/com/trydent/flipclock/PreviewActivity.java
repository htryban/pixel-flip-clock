package com.trydent.flipclock;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** Fullscreen test harness: tap = toggle night, long-press = replay flip. */
public class PreviewActivity extends Activity {
    private FlipClockView view;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(lp);
        getWindow().setDecorFitsSystemWindows(false);

        view = new FlipClockView(this);
        view.setHostWindow(getWindow());
        if (getIntent().getBooleanExtra("night", false)) view.setForceNight(Boolean.TRUE);
        if (getIntent().getBooleanExtra("demo", false)) view.setDemo(true);
        float freeze = getIntent().getFloatExtra("freeze", -1f);
        if (freeze >= 0) { FlipTile.debugFreeze = freeze; view.postDelayed(view::replayFlip, 1500); }
        view.setOnClickListener(v -> view.setForceNight(!view.isNightTarget()));
        view.setOnLongClickListener(v -> {
            view.replayFlip();
            return true;
        });
        setContentView(view);
    }

    private void hideBars() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideBars();
        view.start();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    @Override
    protected void onPause() {
        view.stop();
        super.onPause();
    }
}
