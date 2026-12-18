package com.trydent.flipclock;

import android.graphics.Color;

/** Stone-mosaic palette and colour helpers. */
final class Palette {
    private Palette() {}

    static final int CHARCOAL_A = 0xFF16191B;
    static final int CHARCOAL_B = 0xFF22272A;
    static final int DEEP_TEAL = 0xFF24403F;
    static final int TEAL = 0xFF3E6866;
    static final int SEA_GLASS = 0xFF6E8F8C;
    static final int SLATE = 0xFF4F5C61;
    static final int GREY_STONE = 0xFF8C928F;
    static final int BEIGE = 0xFFBDB5A6;
    static final int LIGHT_STONE = 0xFFD3CDC1;
    static final int COPPER = 0xFFA4562F;
    static final int RUST = 0xFF7E3B22;
    static final int GOLD_LIGHT = 0xFFF1D9A0;
    static final int GOLD = 0xFFCFA75A;
    static final int GOLD_DARK = 0xFF8E6A2C;

    // flip tiles: darker, lower-contrast stone so the gold numerals read from across a room
    static final int TILE_TEAL_DEEP = 0xFF1A2F2E;
    static final int TILE_TEAL = 0xFF2B4A48;
    static final int TILE_TEAL_ACCENT = 0xFF44625F;
    static final int TILE_SLATE = 0xFF353F43;
    static final int TILE_SLATE_ACCENT = 0xFF586063;

    static final int NIGHT_AMBER = 0xFF7A4A1E;
    static final int NIGHT_AMBER_DIM = 0xFF5E3919;
    static final int NIGHT_RIM = 0xFF3A1E12;
    static final int INK = 0xFF1B1F21;

    static int lerp(int a, int b, float t) {
        if (t <= 0f) return a;
        if (t >= 1f) return b;
        int al = (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t);
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.argb(al, r, g, bl);
    }

    static int withAlpha(int c, int a) {
        return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
