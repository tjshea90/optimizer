package com.tj.optimized;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.widget.TextView;

/** The look in one place: night ground, sand for what lies around, mint for what is clean. */
final class Look {
    static final int GROUND = 0xFF0C1113, SURFACE = 0xFF161D20, LINE = 0xFF283135;
    static final int INK = 0xFFEAF1EE, SOFT = 0xFFA3B0AD, FAINT = 0xFF7F8D8A;
    static final int MINT = 0xFF6FF2C8, TEAL = 0xFF1FAE9C, ON_MINT = 0xFF05231C;
    static final int AMBER = 0xFFFFC46B, RED = 0xFFFF8A75;
    static final int[] SAND = {0xFFE6C48F, 0xFFC79A62, 0xFF94754F};

    private static Typeface light, text;

    private Look() {}

    /** For the one big line of a screen. */
    static Typeface light(Context c) {
        if (light == null) light = c.getApplicationContext().getResources().getFont(R.font.light);
        return light;
    }

    static Typeface text(Context c) {
        if (text == null) text = c.getApplicationContext().getResources().getFont(R.font.medium);
        return text;
    }

    static int fade(int color, float alpha) {
        return Color.argb(Math.round(255 * Math.max(0, Math.min(1, alpha))), Color.red(color), Color.green(color), Color.blue(color));
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static int dp(Context c, float dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, float sp, int color) {
        TextView t = new TextView(c);
        t.setTypeface(text(c));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    static Drawable icon(Context c, int id, int color) {
        Drawable d = c.getDrawable(id).mutate();
        d.setTint(color);
        return d;
    }

    /** A rounded plate that answers to a finger. */
    static Drawable plate(Context c, int fill, float radius, int line) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radius));
        if (line != 0) g.setStroke(Math.max(1, dp(c, 1)), line);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(c, radius));
        return new RippleDrawable(ColorStateList.valueOf(0x24FFFFFF), g, mask);
    }

    static String size(Context c, long bytes) {
        return Formatter.formatShortFileSize(c, bytes);
    }

    /** "8 seconds", "2 min 5 s". */
    static String time(Context c, long ms) {
        int s = Math.max(1, Math.round(ms / 1000f));
        return s < 60 ? c.getResources().getQuantityString(R.plurals.seconds, s, s) : c.getString(R.string.minutes, s / 60, s % 60);
    }

    static String apps(Context c, int n) {
        return c.getResources().getQuantityString(R.plurals.apps, n, n);
    }
}
