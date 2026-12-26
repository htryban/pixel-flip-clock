<img src="docs/icon.png" width="128" alt="Flip Clock icon">

# Flip Clock

A split-flap clock screensaver (Android `DreamService`) for the Pixel Tablet's dock, to replace
the stock Hub clock faces. The tiles are polished stone in teal, slate, beige and copper, with gold
serif numerals, and there are date and weather cards underneath.

Tested on a Pixel Tablet running Android 17 (CP3A.261005.002.A1). It's a plain app: it needs no
root, LSPosed or hooks.

![Day](docs/day.png)
![Mid-flip](docs/flip.png)
![Night](docs/night.png)

## Features

- **Split-flap animation.** When a digit changes, the top half folds down toward you in 3D with
  shading, and the bottom half lands with a small bounce. When several digits change at once, they
  flip one after another, right to left.
- **Stone tiles.** The textures are generated procedurally: value-noise mottling, veins and a
  vignette. The tiles have copper rims, gold hinge pins and engraved gold
  [Fraunces](https://github.com/undercasetype/Fraunces) numerals.
- **Date and weather cards.** The weather card shows the current temperature, conditions, the day's
  high and low, and a vector icon that switches to a moon at night. Its right side has a 5-day
  forecast: the day, an icon and the high / low. A thin gold bar fills over each minute.
- **Night mode.** It turns on from the ambient light sensor (below 3 lux for 15 s, off above 10 lux
  for 5 s) or on a schedule. Night mode uses a black background, dim amber digits, a single
  "Thu, Dec 17 · 36°" line in place of the cards, and lower screen brightness (default 5%).
  Day and night crossfade over 2 s.
- **Burn-in protection.** Every minute the layout drifts to a new spot (±24 dp horizontally,
  ±16 dp vertically). Every 15 minutes the cards swap between above and below the clock.
- **Settings.** Open "Flip Clock" from the launcher to set:
  - 12 h / 24 h / system time format, and whether the seconds bar shows
  - weather on or off, °F / °C, and a manual location
  - night mode (Auto / Schedule / Off), the schedule times and night brightness

  It also has a preview button.

## Weather and privacy

Weather comes from [Open-Meteo](https://open-meteo.com/), which needs no account or API key. The
app sends latitude and longitude rounded to 2 decimals (about 1 km). These come from the manual
location if one is set, otherwise from the last known coarse location (`ACCESS_COARSE_LOCATION`).
The same request returns the 5-day forecast. It refreshes every 30 minutes while the screensaver runs. The last result is cached so it shows
straight away, and it is dimmed once it is more than 3 hours old.

## Install

1. Build with `./build.sh`, which writes `build/FlipClock.apk`. It needs javac 17+, d8 (`r8.jar`),
   aapt, zipalign and apksigner, with no Gradle. Paths can be overridden through environment
   variables. A signing key is created at `~/.android/flipclock.jks` on the first build.
2. Install the APK, open **Flip Clock** and grant location if you want local weather.
3. Choose it in **Settings → Display → Screen saver**, or set it with
   `settings put secure screensaver_components com.trydent.flipclock/com.trydent.flipclock.FlipClockDream`.

To go back to the stock clock, pick it again in Screen saver settings. On the Pixel Tablet that is
`com.google.assistant.hubui/com.google.assistant.hubui.dream.ClockFacesDreamService`.

Android only runs screensavers while the tablet is charging, so test on the dock, or use the preview:

```
am start -n com.trydent.flipclock/.PreviewActivity                 # tap: toggle night, long-press: replay flip
am start -n com.trydent.flipclock/.PreviewActivity --ez night true
am start -n com.trydent.flipclock/.PreviewActivity --ez demo true  # advance one minute every 3 s
am start -n com.trydent.flipclock/.PreviewActivity --ef freeze 0.3 # hold flips at 30% for screenshots
```

## License

Copyright (C) 2026 Henry Tryban

Flip Clock is free software: you can redistribute it and/or modify
it under the terms of the [GNU General Public License, version 3](LICENSE).
Anyone who shares this app or a version of it must share its full source
under the same license.

The bundled fonts in `app/assets/fonts` are under the
[SIL Open Font License 1.1](app/assets/fonts/OFL.txt):

- Fraunces: Copyright 2020 The Fraunces Project Authors
- Lato: Copyright (c) 2011-2015 tyPoland Lukasz Dziedzic, with Reserved Font Name "Lato"

### Name and icon

The license covers the code, not the Flip Clock name, icon or package
ID (`com.trydent.flipclock`). Use them only to refer to this app or in unmodified builds of it. If you
publish a modified version, give it a different name, icon and package ID so it isn't
mistaken for this one.
