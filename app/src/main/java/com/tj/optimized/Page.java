package com.tj.optimized;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** What the plain pages (Settings, the app lists, the report) are built of, so that they look alike. */
final class Page {
    private Page() {}

    /** A page: the bar with its name and the way back, the rest below, not wider than reads well. */
    static LinearLayout of(Activity a, CharSequence title, View end) {
        LinearLayout all = column(a);
        all.setBackgroundColor(Look.GROUND);
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(a, 8), 0, dp(a, 8), 0);
        ImageView back = icon(a, R.drawable.ic_back, Look.SOFT, a.getText(R.string.back));
        back.setOnClickListener(v -> a.finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
        TextView t = Look.text(a, 21, Look.INK);
        t.setText(title);
        t.setSingleLine();
        t.setAccessibilityHeading(false);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = dp(a, 8);
        bar.addView(t, p);
        if (end != null) bar.addView(end);
        all.addView(bar, new LinearLayout.LayoutParams(-1, dp(a, 60)));
        return all;
    }

    static ImageView icon(Context c, int id, int color, CharSequence says) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(Look.icon(c, id, color));
        v.setScaleType(ImageView.ScaleType.CENTER);
        if (says != null) {
            v.setContentDescription(says);
            v.setBackground(Look.plate(c, 0, 24, 0));
        } else v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Holds the content in the middle, at most this wide. */
    static FrameLayout middle(Context c, View content, int most) {
        FrameLayout f = new FrameLayout(c) {
            @Override
            protected void onMeasure(int w, int h) {
                int side = Math.max(dp(c, 16), (MeasureSpec.getSize(w) - dp(c, most)) / 2);
                setPadding(side, 0, side, 0);
                super.onMeasure(w, h);
            }
        };
        f.addView(content, new FrameLayout.LayoutParams(-1, -2));
        return f;
    }

    static TextView head(Context c, int text) {
        TextView t = Look.text(c, 14, Look.MINT);
        t.setText(text);
        t.setAccessibilityHeading(false);
        t.setPadding(dp(c, 6), dp(c, 22), dp(c, 6), dp(c, 10));
        return t;
    }

    /** A plate of rows. */
    static LinearLayout plate(Context c) {
        LinearLayout l = column(c);
        l.setBackground(Look.plate(c, Look.SURFACE, 18, 0));
        l.setClipToOutline(true);
        return l;
    }

    static void rule(LinearLayout plate, int indent) {
        View v = new View(plate.getContext());
        v.setBackgroundColor(Look.LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, dp(plate.getContext(), .8f)));
        p.leftMargin = dp(plate.getContext(), indent);
        plate.addView(v, p);
    }

    /** A line of a plate: an icon, a name with a few words under it, and something at its end. */
    static final class Row extends LinearLayout {
        final ImageView icon;
        final TextView name, words;
        View end;

        Row(Context c, int iconId, CharSequence title) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(c, 16), dp(c, 14), dp(c, 14), dp(c, 14));
            setMinimumHeight(dp(c, 64));
            icon = Page.icon(c, iconId, Look.SOFT, null);
            addView(icon, new LayoutParams(dp(c, 26), dp(c, 26)));
            LinearLayout texts = column(c);
            name = Look.text(c, 17, Look.INK);
            name.setText(title);
            words = Look.text(c, 14, Look.SOFT);
            texts.addView(name);
            LayoutParams w = new LayoutParams(-1, -2);
            w.topMargin = dp(c, 3);
            texts.addView(words, w);
            LayoutParams p = new LayoutParams(0, -2, 1);
            p.leftMargin = dp(c, 16);
            p.rightMargin = dp(c, 10);
            addView(texts, p);
            says("");
        }

        Row says(CharSequence s) {
            words.setText(s);
            words.setVisibility(s.length() == 0 ? GONE : VISIBLE);
            return this;
        }

        Row icon(int id, int color) {
            icon.setImageDrawable(Look.icon(getContext(), id, color));
            return this;
        }

        Row end(View v) {
            if (end != null) removeView(end);
            end = v;
            if (v != null) addView(v);
            return this;
        }

        Row tap(OnClickListener l) {
            setOnClickListener(l);
            setBackground(l == null ? null : pressed());
            return this;
        }

        private Drawable pressed() {
            return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22FFFFFF), null, new android.graphics.drawable.ColorDrawable(0xFFFFFFFF));
        }
    }

    /** The small word at the end of a row. */
    static TextView end(Context c, CharSequence s, int color) {
        TextView t = Look.text(c, 15, color);
        t.setText(s);
        t.setGravity(Gravity.END);
        return t;
    }

    static int dp(Context c, float v) {
        return Look.dp(c, v);
    }

    static ViewGroup.LayoutParams wide() {
        return new LinearLayout.LayoutParams(-1, -2);
    }
}
