package com.tj.optimized;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** One of the four things the button does: what it is, and what there is to do, is being done or was done. */
final class Cell extends View {
    static final int PLAIN = 0, ACTIVE = 1, DONE = 2, SKIPPED = 3, FAILED = 4, SETUP = 5;

    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG), big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String name;
    private final int iconId;
    private String value = "";
    private int state = -1;
    private Drawable icon, mark;

    Cell(Context c, int iconId, int name) {
        super(c);
        this.iconId = iconId;
        this.name = c.getString(name);
        small.setTypeface(Look.text(c));
        big.setTypeface(Look.text(c));
        small.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13.5f, c.getResources().getDisplayMetrics()));
        big.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 17f, c.getResources().getDisplayMetrics()));
        line.setStyle(Paint.Style.STROKE);
        setClickable(true);
        setFocusable(true);
        show("", PLAIN, false);
    }

    void show(String value, int state, boolean tappable) {
        setEnabled(tappable);
        if (value.equals(this.value) && state == this.state) return;
        this.value = value;
        if (state != this.state) {
            this.state = state;
            int tint = state == ACTIVE || state == DONE ? Look.MINT : state == FAILED || state == SETUP ? Look.AMBER : state == SKIPPED ? Look.FAINT : Look.SOFT;
            icon = Look.icon(getContext(), iconId, tint);
            int m = state == DONE ? R.drawable.ic_check : state == FAILED ? R.drawable.ic_warn : state == SKIPPED ? R.drawable.ic_none
                    : state == ACTIVE ? 0 : R.drawable.ic_next;
            mark = m == 0 ? null : Look.icon(getContext(), m, state == PLAIN || state == SETUP ? Look.FAINT : tint);
            setBackground(Look.plate(getContext(), state == ACTIVE ? 0xFF14282A : Look.SURFACE, 18, state == ACTIVE ? Look.fade(Look.MINT, .45f) : 0));
        }
        setContentDescription(name + ", " + value);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight(), pad = Look.dp(getContext(), 16), i = Look.dp(getContext(), 24), s = Look.dp(getContext(), 19);
        float room = w - 2 * pad;
        // The two lines of text and the icon above them, centred in whatever height there is.
        float ts = small.getTextSize(), tb = big.getTextSize(), gap = Math.min(Look.dp(getContext(), 11), Math.max(2, (h - i - ts - tb * 1.1f) * .22f));
        float all = i + gap + ts + gap * .55f + tb, top = Math.max(2, (h - all) / 2);
        icon.setBounds(pad, Math.round(top), pad + i, Math.round(top) + i);
        icon.draw(c);
        if (mark != null) {
            int mt = Math.round(top + (i - s) / 2f);
            mark.setBounds(w - pad - s, mt, w - pad, mt + s);
            mark.draw(c);
        }
        small.setColor(Look.SOFT);
        big.setColor(state == SKIPPED ? Look.SOFT : state == FAILED || state == SETUP ? Look.AMBER : Look.INK);
        float base = top + i + gap + ts * .82f;
        c.drawText(TextUtils.ellipsize(name, small, room, TextUtils.TruncateAt.END).toString(), pad, base, small);
        CharSequence v = value;
        float size = big.getTextSize(), wide = big.measureText(value);
        if (wide > room) {      // a little smaller first, cut off last
            big.setTextSize(Math.max(size * .8f, size * room / wide));
            v = TextUtils.ellipsize(value, big, room, TextUtils.TruncateAt.END);
        }
        c.drawText(v.toString(), pad, base + gap * .55f + tb * .98f, big);
        big.setTextSize(size);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setClassName("android.widget.Button");
    }
}
