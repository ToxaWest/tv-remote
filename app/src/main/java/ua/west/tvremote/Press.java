package ua.west.tvremote;

import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Press feedback (shrink + haptic) and optional auto-repeat while held. Tap/accessibility go through performClick. */
final class Press implements View.OnTouchListener {

    private static final long REPEAT_DELAY_MS = 400, REPEAT_EVERY_MS = 140;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private final Runnable action;
    private final boolean repeat;
    private boolean cancelled;
    private View view;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            action.run();
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            HANDLER.postDelayed(this, REPEAT_EVERY_MS);
        }
    };

    private Press(Runnable action, boolean repeat) {
        this.action = action;
        this.repeat = repeat;
    }

    static void bind(View v, Runnable action, boolean repeat) {
        v.setOnTouchListener(new Press(action, repeat));
        v.setOnClickListener(x -> action.run());
    }

    @Override
    public boolean onTouch(View v, MotionEvent e) {
        if (!v.isEnabled()) return false;
        view = v;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                cancelled = false;
                v.drawableHotspotChanged(e.getX(), e.getY());
                v.setPressed(true);
                v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start();
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (repeat) {
                    action.run();
                    HANDLER.postDelayed(tick, REPEAT_DELAY_MS);
                }
            }
            case MotionEvent.ACTION_MOVE -> {
                boolean inside = e.getX() >= 0 && e.getY() >= 0 && e.getX() <= v.getWidth() && e.getY() <= v.getHeight();
                if (!inside && !cancelled) {
                    cancelled = true;
                    release(v);
                }
            }
            case MotionEvent.ACTION_UP -> {
                release(v);
                if (!repeat && !cancelled) v.performClick();
            }
            case MotionEvent.ACTION_CANCEL -> release(v);
            default -> { }
        }
        return true;
    }

    private void release(View v) {
        HANDLER.removeCallbacks(tick);
        v.setPressed(false);
        v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
    }
}
