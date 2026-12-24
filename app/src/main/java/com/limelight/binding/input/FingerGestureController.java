package com.limelight.binding.input;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.VelocityTracker;
import android.widget.OverScroller;
import android.view.ViewConfiguration;
import com.limelight.binding.input.touch.TouchContext;
import com.limelight.nvstream.NvConnection;
import com.limelight.preferences.PreferenceConfiguration;

/** Finger-only Android adapter. Native pen/eraser events never enter this controller. */
public final class FingerGestureController {
    public interface Host { boolean canSend(); void keyboard(); void confirmDisconnect(); }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final FingerGesturePolicy livePolicy;
    private FingerGesturePolicy policy;
    private VelocityTracker velocity;
    private final int maxSpeed;
    private Probe probe;
    private final Host host;
    private final TouchContext[] legacy;
    private final View stream;
    private final NvConnection conn;
    private final KineticScroll scroll;
    private boolean framePending, braking;
    private float remainderX, remainderY;
    private final Runnable scrollFrame = new Runnable() {
        @Override public void run() {
            framePending = false;
            if (!host.canSend() || !stream.isShown()) {
                stopScroll();
                return;
            }
            short amount = scroll.frame(SystemClock.uptimeMillis());
            if (amount != 0) conn.sendMouseHighResScroll(amount);
            requestFrame();
        }
    };

    private void requestFrame() {
        if (!framePending && scroll.active()) {
            framePending = true;
            stream.postOnAnimation(scrollFrame);
        }
    }

    public void stopScroll() {
        if (framePending) stream.removeCallbacks(scrollFrame);
        framePending = false;
        scroll.cancel();
        recycleVelocity();
    }

    private boolean positioned;
    private boolean waitForNewContact;
    private int[] ids = new int[0];
    private float[] x = new float[0], y = new float[0];
    private long scheduled;
    private final Runnable decision = new Runnable() {
        public void run() {
            scheduled = 0;
            if (host.canSend()) policy.decide(SystemClock.uptimeMillis());
            else cancel();
        }
    };

    public FingerGestureController(NvConnection conn, ShortcutController shortcuts, View stream,
                                   TouchContext[] legacy, PreferenceConfiguration config, Host host) {
        this.host = host;
        this.stream = stream;
        this.conn = conn;
        this.legacy = legacy;
        final float density = stream.getResources().getDisplayMetrics().density;
        ViewConfiguration settings = ViewConfiguration.get(stream.getContext());
        int slop = settings.getScaledTouchSlop();
        maxSpeed = settings.getScaledMaximumFlingVelocity();
        // A new touch always brakes the previous fling before starting another.
        final OverScroller motor = new OverScroller(stream.getContext());
        scroll = new KineticScroll(config.touchScrollPercent, density, settings.getScaledMinimumFlingVelocity(),
                maxSpeed, new KineticScroll.Fling() {
            public void start(int speed) {
                motor.forceFinished(true);
                motor.fling(0, 0, 0, speed, 0, 0, -10000000, 10000000);
            }
            public boolean running() { return !motor.isFinished(); }
            public int position() { motor.computeScrollOffset(); return motor.getCurrY(); }
            public void stop() { motor.forceFinished(true); }
        });
        policy = livePolicy = new FingerGesturePolicy(new FingerGesturePolicy.Output() {
            private float directX, directY;

            public void tap(float x, float y, long downTime, long upTime) {
                if (braking) return; // A tap to stop momentum never clicks through.
                // Only confirmed taps enter the original 100 ms click/double-click path.
                // Calling touchDown during pointing would also arm the legacy drag timer.
                shortcuts.finishRightClick();
                legacy[0].setPointerCount(1);
                legacy[0].touchDownEvent((int)x, (int)y, downTime, true);
                legacy[0].touchUpEvent((int)x, (int)y, upTime);
            }

            private void position(float x, float y) {
                int w = stream.getWidth(), h = stream.getHeight();
                if (w < 2 || h < 2) return;
                x = Math.max(0, Math.min(w - 1, x));
                y = Math.max(0, Math.min(h - 1, y));
                if (positioned && directX == x && directY == y) return;
                directX = x;
                directY = y;
                positioned = true;
                conn.sendMousePosition((short)directX, (short)directY, (short)w, (short)h);
            }

            private void relative(float dx, float dy) {
                int w = stream.getWidth(), h = stream.getHeight();
                if (w < 2 || h < 2) return;
                // Absolute emulation interprets deltas in the supplied view dimensions.
                // Only relative mouse counts use the traditional 1280x720 gain.
                remainderX += config.absoluteMouseMode ? dx : dx * 1280 / w;
                remainderY += config.absoluteMouseMode ? dy : dy * 720 / h;
                int mx = (int)remainderX, my = (int)remainderY;
                remainderX -= mx;
                remainderY -= my;
                if (mx == 0 && my == 0) return;
                if (config.absoluteMouseMode) {
                    conn.sendMouseMoveAsMousePosition((short)mx, (short)my, (short)w, (short)h);
                } else conn.sendMouseMove((short)mx, (short)my);
            }

            public void point(float x, float y, float dx, float dy) {
                if (config.touchscreenTrackpad) relative(dx, dy);
                else position(x, y);
            }

            public void beginDrag(int button, float x, float y) {
                cancelLegacy();
                shortcuts.finishRightClick();
                if (!config.touchscreenTrackpad) position(x, y);
                shortcuts.mouse("gesture", (byte)button, true, false);
            }

            public void moveDrag(float dx, float dy) {
                // In direct mode too, only the stroke delta matters after the initial press.
                if (config.touchscreenTrackpad) relative(dx, dy);
                else position(directX + dx, directY + dy);
            }

            public void endDrag(int button, boolean complete) {
                shortcuts.mouse("gesture", (byte)button, false, complete);
            }

            public void scroll(float dy, long time, long elapsed) {
                scroll.sample(time, dy, elapsed);
                requestFrame();
            }

            public void edit(int key) {
                shortcuts.gestureEdit(key);
            }

            public void rightClick(float x, float y) {
                if (!config.touchscreenTrackpad) position(x, y);
                shortcuts.gestureRightClick();
            }

            public void keyboard() { shortcuts.releaseAll(); host.keyboard(); }
            public void confirmDisconnect() {
                if (host.canSend()) host.confirmDisconnect();
            }
        }, density, slop);
    }

    private void recycleVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    private void finishScroll(MotionEvent event) {
        if (velocity != null && scroll.tracking() && event.getPointerCount() == 2) {
            velocity.computeCurrentVelocity(1000, maxSpeed);
            // Pointer indices can swap. Use the two IDs still present in POINTER_UP.
            float a = velocity.getYVelocity(event.getPointerId(0));
            float b = velocity.getYVelocity(event.getPointerId(1));
            scroll.release(event.getEventTime(), (a + b) * 0.5f);
            requestFrame();
        }
        recycleVelocity();
    }

    public interface ProbeListener { void show(int count, String result); }

    // An isolated output sink lets the user check actual device delivery
    // without clicking the host, typing a shortcut or opening the keyboard.
    private static final class Probe implements FingerGesturePolicy.Output {
        private final ProbeListener listener;
        private int peak;
        private String previous = "";
        Probe(ProbeListener listener) { this.listener = listener; }
        void down(int count) {
            peak = count;
            previous = "";
            result("…");
        }
        void result(String value) {
            if (!value.equals(previous)) listener.show(peak, value);
            previous = value;
        }
        public void tap(float x, float y, long start, long end) { result("L"); }
        public void point(float x, float y, float dx, float dy) { result("↗"); }
        public void rightClick(float x, float y) { result("R"); }
        public void keyboard() { result("⌨"); }
        public void confirmDisconnect() { result("4 × 2"); }
        public void edit(int key) { result("Ctrl+" + (char)key); }
        public void beginDrag(int button, float x, float y) { result(button == 1 ? "L ↔" : "M ↔"); }
        public void moveDrag(float dx, float dy) {}
        public void endDrag(int button, boolean complete) {}
        public void scroll(float dy, long time, long elapsed) { result("↕"); }
    }

    public void test(ProbeListener listener) {
        cancel();
        probe = listener == null ? null : new Probe(listener);
        policy = probe == null ? livePolicy : new FingerGesturePolicy(probe,
                stream.getResources().getDisplayMetrics().density,
                ViewConfiguration.get(stream.getContext()).getScaledTouchSlop());
        if (probe != null) probe.down(0);
    }

    private void cancelLegacy() {
        for (TouchContext context : legacy) context.cancelForGestureTransfer();
    }

    private void scheduleDecision() {
        long when = policy.decisionTime();
        if (when == scheduled) return;
        if (scheduled != 0) handler.removeCallbacks(decision);
        scheduled = when;
        if (when != 0) handler.postAtTime(decision, when);
    }

    public boolean handle(MotionEvent event, float offsetX, float offsetY) {
        int action = event.getActionMasked(), index = event.getActionIndex();
        if (!host.canSend() || action == MotionEvent.ACTION_CANCEL ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                 (action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP) &&
                 (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0)) {
            cancel();
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            if (policy.hasContacts()) cancel();
            waitForNewContact = false;
            positioned = false;
            braking = scroll.coasting();
            stopScroll();
            remainderX = remainderY = 0;
        } else if (waitForNewContact) return true;

        // Reuse buffers for every move in a stroke. Pointer indices can change at any time.
        int count = event.getPointerCount();
        if (count != ids.length) {
            ids = new int[count];
            x = new float[count];
            y = new float[count];
        }
        for (int i = 0; i < count; i++) ids[i] = event.getPointerId(i);
        if (action == MotionEvent.ACTION_MOVE) {
            // VelocityTracker reads all historical samples from the original event.
            if (velocity != null) velocity.addMovement(event);
            for (int h = 0; h < event.getHistorySize(); h++) {
                for (int i = 0; i < count; i++) {
                    x[i] = event.getHistoricalX(i, h) + offsetX;
                    y[i] = event.getHistoricalY(i, h) + offsetY;
                }
                policy.move(ids, x, y, event.getHistoricalEventTime(h));
            }
        }
        for (int i = 0; i < count; i++) {
            x[i] = event.getX(i) + offsetX;
            y[i] = event.getY(i) + offsetY;
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                stopScroll();
                if (count == 2 && probe == null) {
                    velocity = VelocityTracker.obtain();
                    velocity.addMovement(event);
                }
                policy.contactChange(ids, x, y);
                cancelLegacy();
            }
            if (probe != null) probe.down(count);
            policy.down(ids[index], x[index], y[index], event.getEventTime());
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            policy.contactChange(ids, x, y);
            policy.up(ids[index], event.getEventTime());
            if (action == MotionEvent.ACTION_POINTER_UP) finishScroll(event);
            else recycleVelocity();
        } else if (action == MotionEvent.ACTION_MOVE) {
            policy.move(ids, x, y, event.getEventTime());
        }
        scheduleDecision();
        return true;
    }

    public void cancel() {
        waitForNewContact = true;
        handler.removeCallbacks(decision);
        scheduled = 0;
        if (probe != null && policy.hasContacts()) probe.result("×");
        policy.cancel();
        cancelLegacy();
        stopScroll();
        braking = false;
        remainderX = remainderY = 0;
    }
}
