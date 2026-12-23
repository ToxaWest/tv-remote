package ua.west.tvremote;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Round D-pad: four direction sectors around a centre OK button. Arrows repeat while held; OK supports long press. */
public final class DpadView extends View {

    static final int NONE = -1, CENTER = 0, UP = 1, RIGHT = 2, DOWN = 3, LEFT = 4;

    interface Listener {
        /** direction is RemoteSession.SHORT / START_LONG / END_LONG */
        void onDpad(int zone, int direction);
    }

    private static final long REPEAT_DELAY_MS = 380, REPEAT_EVERY_MS = 110, LONG_PRESS_MS = 550;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint center = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF outer = new RectF(), inner = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Listener listener;
    private int zone = NONE, shownZone = NONE;
    private float pressAlpha;
    private boolean longSent;
    private ValueAnimator fade;

    private final Runnable repeat = new Runnable() {
        @Override
        public void run() {
            fire(zone, RemoteSession.SHORT);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            handler.postDelayed(this, REPEAT_EVERY_MS);
        }
    };

    private final Runnable longPress = () -> {
        longSent = true;
        fire(CENTER, RemoteSession.START_LONG);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    };

    public DpadView(Context context, AttributeSet attrs) {
        super(context, attrs);
        ring.setColor(context.getColor(R.color.card));
        center.setColor(context.getColor(R.color.card_strong));
        pressed.setColor(context.getColor(R.color.accent));
        arrow.setColor(context.getColor(R.color.text_secondary));
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeCap(Paint.Cap.ROUND);
        arrow.setStrokeJoin(Paint.Join.ROUND);
        label.setColor(context.getColor(R.color.text_primary));
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 500, false));
        setClickable(true);
        setFocusable(true);
        setContentDescription(context.getString(R.string.dpad));
    }

    void setListener(Listener l) {
        listener = l;
    }

    @Override
    protected void onMeasure(int w, int h) {
        int size = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        setMeasuredDimension(size, size);
    }

    private float radius() {
        return Math.min(getWidth(), getHeight()) / 2f;
    }

    private float innerRadius() {
        return radius() * 0.37f;
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = radius(), ir = innerRadius();
        outer.set(cx - r, cy - r, cx + r, cy + r);
        inner.set(cx - ir, cy - ir, cx + ir, cy + ir);
        c.drawCircle(cx, cy, r, ring);

        if (shownZone != NONE && pressAlpha > 0 && shownZone != CENTER) {
            pressed.setAlpha((int) (pressAlpha * 0.22f * 255));
            float startAngle = switch (shownZone) {
                case RIGHT -> -45f;
                case DOWN -> 45f;
                case LEFT -> 135f;
                default -> 225f;
            };
            path.reset();
            path.arcTo(outer, startAngle, 90f);
            path.arcTo(inner, startAngle + 90f, -90f);
            path.close();
            c.drawPath(path, pressed);
        }

        c.drawCircle(cx, cy, ir, center);
        if (shownZone == CENTER && pressAlpha > 0) {
            pressed.setAlpha((int) (pressAlpha * 0.28f * 255));
            c.drawCircle(cx, cy, ir, pressed);
        }

        label.setTextSize(ir * 0.36f);
        c.drawText("OK", cx, cy - (label.descent() + label.ascent()) / 2f, label);

        float d = (r + ir) / 2f, s = r * 0.07f;
        arrow.setStrokeWidth(r * 0.022f);
        chevron(c, cx, cy - d, 0, -1, s);
        chevron(c, cx + d, cy, 1, 0, s);
        chevron(c, cx, cy + d, 0, 1, s);
        chevron(c, cx - d, cy, -1, 0, s);
    }

    /** Small chevron pointing along (dx, dy). */
    private void chevron(Canvas c, float x, float y, int dx, int dy, float s) {
        path.reset();
        float tipX = x + dx * s * 0.5f, tipY = y + dy * s * 0.5f;
        float bx = x - dx * s * 0.5f, by = y - dy * s * 0.5f;
        path.moveTo(bx + dy * s, by + dx * s);
        path.lineTo(tipX, tipY);
        path.lineTo(bx - dy * s, by - dx * s);
        c.drawPath(path, arrow);
    }

    private int zoneAt(float x, float y) {
        float dx = x - getWidth() / 2f, dy = y - getHeight() / 2f;
        double dist = Math.hypot(dx, dy);
        if (dist > radius()) return NONE;
        if (dist < innerRadius()) return CENTER;
        if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? RIGHT : LEFT;
        return dy > 0 ? DOWN : UP;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                zone = zoneAt(e.getX(), e.getY());
                if (zone == NONE) return false;
                longSent = false;
                showPressed(zone);
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (zone == CENTER) {
                    handler.postDelayed(longPress, LONG_PRESS_MS);
                } else {
                    fire(zone, RemoteSession.SHORT);
                    handler.postDelayed(repeat, REPEAT_DELAY_MS);
                }
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                if (zone == CENTER) {
                    handler.removeCallbacks(longPress);
                    if (longSent) fire(CENTER, RemoteSession.END_LONG);
                    else performClick();
                }
                release();
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                if (zone == CENTER && longSent) fire(CENTER, RemoteSession.END_LONG);
                release();
                return true;
            }
            default -> {
                return zone != NONE;
            }
        }
    }

    private void release() {
        handler.removeCallbacks(repeat);
        handler.removeCallbacks(longPress);
        zone = NONE;
        if (fade != null) fade.cancel();
        fade = ValueAnimator.ofFloat(pressAlpha, 0f).setDuration(220);
        fade.addUpdateListener(a -> {
            pressAlpha = (float) a.getAnimatedValue();
            invalidate();
        });
        fade.start();
    }

    private void showPressed(int z) {
        if (fade != null) fade.cancel();
        shownZone = z;
        pressAlpha = 1f;
        invalidate();
    }

    private void fire(int z, int direction) {
        if (listener != null && z != NONE) listener.onDpad(z, direction);
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(View.class.getName());
    }

    @Override
    public boolean performClick() {
        super.performClick();
        fire(CENTER, RemoteSession.SHORT);
        return true;
    }
}
