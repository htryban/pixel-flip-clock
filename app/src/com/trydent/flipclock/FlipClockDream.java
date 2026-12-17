package com.trydent.flipclock;

import android.service.dreams.DreamService;

/** Screensaver entry point; all rendering lives in FlipClockView. */
public class FlipClockDream extends DreamService {
    private FlipClockView view;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);
        view = new FlipClockView(this);
        view.setHostWindow(getWindow());
        setContentView(view);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (view != null) view.start();
    }

    @Override
    public void onDreamingStopped() {
        if (view != null) view.stop();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (view != null) {
            view.stop();
            view = null;
        }
        super.onDetachedFromWindow();
    }
}
