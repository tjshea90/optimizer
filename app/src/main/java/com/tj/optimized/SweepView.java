package com.tj.optimized;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Matrix;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import java.util.Random;

/**
 * The button, with the dust around it: as much of it as there is to clear. During a cleanup an arm goes round once and takes it away.
 * The arm stands where the cleanup stands. It draws by itself only while a cleanup runs, thirty times a second, and never otherwise.
 */
final class SweepView extends View {
    static final int IDLE = 0, WORKING = 1, OVER = 2;
    private static final int DUST = 150, TICKS = 72, FRAME_MS = 30;

    /** Where the arm is, 0 to 1. Shared, so that the cover over Settings goes on exactly where the screen under it stood. */
    private static float arm;
    private static long armAt;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), words = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG), trail = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] angle = new float[DUST], out = new float[DUST], grain = new float[DUST];
    private final int[] shade = new int[DUST];
    private final RectF box = new RectF();
    private final Path check = new Path(), part = new Path();
    private final Matrix turn = new Matrix();
    private Shader trailShader;

    private int mode = IDLE;
    private boolean ready = true, pressed, whole = true;
    private float goal;
    private int dust;
    private String label = "";
    /** 0 to 1 while the screen changes from one state to the next. */
    private float turnOver = 1;
    private ValueAnimator anim;
    private float x, y, r;

    SweepView(Context c) {
        super(c);
        Random any = new Random(11);
        for (int i = 0; i < DUST; i++) {
            angle[i] = ((i * 360f / DUST) * 7 + any.nextFloat() * 9) % 360;     // seven rounds, so any first part of them lies all around
            out[i] = any.nextFloat();
            grain[i] = .55f + any.nextFloat() * any.nextFloat() * 1.5f;
            shade[i] = Look.SAND[any.nextInt(3)];
        }
        words.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
    }

    /** @param grains how much dust lies there, 0 to 1. @param ready false while there is nothing to press yet. */
    void idle(float grains, boolean ready, String label, boolean animate) {
        int n = Math.round(DUST * Math.max(0, Math.min(1, grains)));
        boolean same = mode == IDLE && n == dust && ready == this.ready && label.equals(this.label);
        if (same) return;
        boolean fresh = mode != IDLE;
        mode = IDLE;
        dust = n;
        this.ready = ready;
        this.label = label;
        change(animate && (fresh || n > 0));
    }

    void working(float progress, float grains, boolean animate) {
        goal = progress;
        if (mode == WORKING) return;
        dust = Math.round(DUST * Math.max(.25f, Math.min(1, grains)));
        mode = WORKING;
        if (progress <= arm - .5f || armAt == 0 || animate) {
            arm = 0;
            armAt = SystemClock.uptimeMillis();
        }
        change(animate);
    }

    /** @param whole false when the cleanup was stopped before its end: the arm then stays where it was. */
    void over(boolean whole, String label, boolean animate) {
        if (mode == OVER) return;
        mode = OVER;
        this.whole = whole;
        this.label = label;
        change(animate);
        if (whole) arm = 1;
        armAt = 0;
    }

    private void change(boolean animate) {
        if (anim != null) anim.cancel();
        turnOver = 1;
        if (animate && isAttachedToWindow()) {
            anim = ValueAnimator.ofFloat(0, 1).setDuration(520);
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(a -> {
                turnOver = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        x = w / 2f;
        y = h / 2f;
        r = Math.min(w, h) / 2f;
        disc.setShader(new LinearGradient(x, y - r * .56f, x, y + r * .56f, new int[] {0xFFA6FBE0, Look.MINT, Look.TEAL}, new float[] {0, .32f, 1}, Shader.TileMode.CLAMP));
        glow.setShader(new RadialGradient(x, y, r, new int[] {Look.fade(Look.MINT, .26f), Look.fade(Look.MINT, .10f), Look.fade(Look.MINT, 0)},
                new float[] {.50f, .70f, 1}, Shader.TileMode.CLAMP));
        trailShader = new SweepGradient(x, y, new int[] {Look.fade(Look.MINT, 0), Look.fade(Look.MINT, 0), Look.fade(Look.MINT, .34f)}, new float[] {0, .72f, 1});
        trail.setShader(trailShader);
        check.reset();
        check.moveTo(x - r * .17f, y + r * .015f);
        check.lineTo(x - r * .045f, y + r * .14f);
        check.lineTo(x + r * .19f, y - r * .12f);
    }

    // ---------------------------------------------------------------------------------------------- the drawing

    @Override
    protected void onDraw(Canvas c) {
        if (r <= 0) return;
        float sweep = 0;
        if (mode == WORKING) {
            sweep = move() * 360;
            if (isShown()) postInvalidateDelayed(FRAME_MS);
        } else if (mode == OVER) sweep = whole ? 360 : arm * 360;
        ticks(c, mode == IDLE ? 0 : sweep);
        if (mode == WORKING) trail(c, sweep);
        dust(c, sweep);
        if (mode == WORKING) centre(c);
        else button(c);
        if (mode == WORKING) arm(c, sweep);
    }

    /** Lets the arm glide to where the cleanup is, and creep a little on while a page in Settings takes its time. */
    private float move() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(200, now - armAt) / 1000f;
        armAt = now;
        float d = goal - arm;
        if (d > 0) arm += Math.max(d * (1 - (float) Math.exp(-dt / .35f)), Math.min(d, .01f * dt));
        else if (d > -.03f) arm = Math.min(.985f, arm + .006f * dt);
        return arm;
    }

    private void ticks(Canvas c, float sweep) {
        float in = r * .935f, len = r * .045f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(2, r * .011f));
        for (int i = 0; i < TICKS; i++) {
            float a = i * 360f / TICKS;
            boolean lit = mode != IDLE && a <= sweep && sweep > 0;
            paint.setColor(lit ? Look.mix(Look.TEAL, Look.MINT, .35f + .65f * a / 360) : Look.LINE);
            double w = Math.toRadians(a - 90);
            float cos = (float) Math.cos(w), sin = (float) Math.sin(w);
            c.drawLine(x + cos * in, y + sin * in, x + cos * (in + len), y + sin * (in + len), paint);
        }
    }

    private void trail(Canvas c, float sweep) {
        float mid = r * .765f, w = r * .25f;
        turn.setRotate(sweep - 90, x, y);
        trailShader.setLocalMatrix(turn);
        trail.setStyle(Paint.Style.STROKE);
        trail.setStrokeWidth(w);
        trail.setStrokeCap(Paint.Cap.BUTT);
        float from = Math.max(0, sweep - 100);
        box.set(x - mid, y - mid, x + mid, y + mid);
        c.drawArc(box, from - 90, sweep - from, false, trail);
    }

    private void dust(Canvas c, float sweep) {
        if (mode == OVER && whole) return;
        paint.setStyle(Paint.Style.FILL);
        float in = r * .635f, band = r * .25f, fade = mode == IDLE ? turnOver : 1;
        for (int i = 0; i < dust; i++) {
            float a = angle[i], alpha = 1, far = in + band * out[i];
            if (mode != IDLE) {
                float past = sweep - a;
                if (past > 16) continue;
                if (past > -4) {        // the arm is at it: it flies off outwards
                    float f = (past + 4) / 20;
                    alpha = 1 - f;
                    far += f * r * .13f;
                    a += f * 5;
                }
            } else far += (1 - fade) * r * .06f;
            double w = Math.toRadians(a - 90);
            paint.setColor(Look.fade(shade[i], alpha * fade * .92f));
            c.drawCircle(x + (float) Math.cos(w) * far, y + (float) Math.sin(w) * far, grain[i] * r * .0125f, paint);
        }
    }

    private void arm(Canvas c, float sweep) {
        double w = Math.toRadians(sweep - 90);
        float cos = (float) Math.cos(w), sin = (float) Math.sin(w), a = r * .625f, b = r * .90f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Look.fade(Look.MINT, .22f));
        paint.setStrokeWidth(r * .05f);
        c.drawLine(x + cos * a, y + sin * a, x + cos * b, y + sin * b, paint);
        paint.setColor(0xFFD9FFF2);
        paint.setStrokeWidth(r * .016f);
        c.drawLine(x + cos * a, y + sin * a, x + cos * b, y + sin * b, paint);
    }

    private void centre(Canvas c) {
        float d = r * (.56f - .02f * turnOver);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Look.SURFACE);
        c.drawCircle(x, y, d, paint);
        if (turnOver < 1) {     // the button cools down into the dial
            disc.setAlpha(Math.round(255 * (1 - turnOver)));
            c.drawCircle(x, y, d, disc);
            disc.setAlpha(255);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * .008f);
        paint.setColor(Look.LINE);
        c.drawCircle(x, y, d, paint);
        words.setTypeface(Look.light(getContext()));
        words.setTextSize(r * .36f);
        words.setColor(Look.fade(Look.INK, turnOver));
        String n = String.valueOf(Math.min(99, (int) (arm * 100)));
        float half = words.measureText(n) / 2;
        c.drawText(n, x - r * .04f, y + r * .125f, words);
        words.setTextSize(r * .15f);
        words.setColor(Look.fade(Look.SOFT, turnOver));
        c.drawText("%", x - r * .04f + half + r * .085f, y + r * .125f, words);
    }

    private void button(Canvas c) {
        float on = mode == OVER ? turnOver : 1, d = r * .56f * (pressed ? .965f : 1) * (mode == OVER ? .94f + .06f * on : 1);
        if (ready) c.drawCircle(x, y, r, glow);
        paint.setStyle(Paint.Style.FILL);
        if (on < 1) {
            paint.setColor(Look.SURFACE);
            c.drawCircle(x, y, d, paint);
        }
        disc.setAlpha(Math.round(255 * on));
        if (ready) c.drawCircle(x, y, d, disc);
        else {
            paint.setColor(Look.SURFACE);
            c.drawCircle(x, y, d, paint);
        }
        disc.setAlpha(255);
        if (pressed) {
            paint.setColor(0x1E000000);
            c.drawCircle(x, y, d, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * .01f);
        paint.setColor(ready ? Look.fade(0xFFFFFFFF, .35f * on) : Look.LINE);
        c.drawCircle(x, y, d - r * .012f, paint);
        if (mode == OVER && whole) {
            paint.setColor(Look.ON_MINT);
            paint.setStrokeWidth(r * .042f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            if (on < 1) {
                PathMeasure m = new PathMeasure(check, false);
                part.reset();
                m.getSegment(0, m.getLength() * on, part, true);
                c.drawPath(part, paint);
            } else c.drawPath(check, paint);
            return;
        }
        words.setTypeface(Look.text(getContext()));
        words.setTextSize(r * .215f);
        float room = d * 1.6f, wide = words.measureText(label);
        if (wide > room) words.setTextSize(r * .215f * room / wide);
        words.setColor(ready ? Look.ON_MINT : Look.SOFT);
        c.drawText(label, x, y + words.getTextSize() * .33f, words);
    }

    // ---------------------------------------------------------------------------------------------- the finger

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (Math.hypot(e.getX() - x, e.getY() - y) > r * .62f) return false;     // the button is round
                press(true);
                return true;
            case MotionEvent.ACTION_UP:
                boolean hit = pressed && Math.hypot(e.getX() - x, e.getY() - y) < r * .75f;
                press(false);
                if (hit) performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                press(false);
                return true;
            default:
                return true;
        }
    }

    private void press(boolean on) {
        pressed = on;
        invalidate();
    }

    @Override
    public boolean performClick() {
        playSoundEffect(android.view.SoundEffectConstants.CLICK);
        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i);
        i.setClassName("android.widget.Button");
    }
}
