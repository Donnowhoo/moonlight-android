package com.limelight.binding.input;

/** Wheel transport. The device's OverScroller supplies absolute pixel positions. */
final class KineticScroll {
    interface Fling {
        void start(int pixelsPerSecond);
        boolean running();
        int position();
        void stop();
    }

    private final Fling motor;
    private final double scale;
    private final int minimum, maximum;
    private double units, direction;
    private long last, previousFrame;
    private int previousY;
    private boolean tracking;

    KineticScroll(int percent, float density, int minimum, int maximum, Fling motor) {
        scale = 120.0 / (48 * Math.max(0.1f, density)) * Math.max(50, Math.min(200, percent)) / 100;
        this.minimum = minimum;
        this.maximum = maximum;
        this.motor = motor;
    }

    boolean active() { return coasting() || Math.abs(units) >= 1; }
    boolean coasting() { return motor.running(); }
    boolean tracking() { return tracking; }

    void cancel() {
        motor.stop();
        tracking = false;
        direction = units = 0;
    }

    void sample(long now, double dy) {
        if (dy == 0 || Double.isNaN(dy) || Double.isInfinite(dy)) return;
        tracking = true;
        units += dy * scale;
        if (direction == 0 || Math.abs(dy) >= 1) direction = dy;
        last = now;
    }

    void release(long now, float velocity) {
        if (!tracking) return;
        tracking = false;
        // A pause before lifting, a stale velocity after reversing or a late
        // pointer-up must never resurrect an earlier fling.
        if (now - last >= 80 || velocity * direction <= 0 || Math.abs(velocity) < minimum) return;
        previousY = 0;
        previousFrame = now;
        motor.start(Math.round(Math.max(-maximum, Math.min(maximum, velocity))));
    }

    short frame(long now) {
        if (coasting()) {
            if (now - previousFrame > 100) {
                cancel();
                return 0;
            }
            int y = motor.position();
            units += (y - previousY) * scale;
            previousY = y;
            previousFrame = now;
        }
        short amount = (short)Math.max(-480, Math.min(480, units));
        units -= amount;
        return amount;
    }
}
