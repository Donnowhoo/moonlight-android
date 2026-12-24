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
    private final double scale, density;
    private final int minimum, maximum;
    private double units, direction;
    private long last, previousFrame;
    private int previousY;
    private boolean tracking;
    private double segment, weightedSegment, flingScale;
    private long segmentMs;

    KineticScroll(int percent, float density, int minimum, int maximum, Fling motor) {
        this.density = Math.max(0.1f, density);
        scale = 2.5 * Math.max(50, Math.min(200, percent)) / 100;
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

    // Preserve precise motion through 500 dp/s. A continuous curve adds half
    // the available boost at 2000 dp/s and stays below 1.85x at any speed.
    private static double gain(double dpPerMs) {
        double excess = Math.max(0, Math.abs(dpPerMs) - 0.5);
        return 1 + 0.85 * excess * excess / (2.25 + excess * excess);
    }

    void sample(long now, double dy, long elapsed) {
        if (dy == 0 || Double.isNaN(dy) || Double.isInfinite(dy)) return;
        // Samples can share a timestamp. Apply gain to their combined motion
        // and only add the difference from the previous estimate.
        if (!tracking || now != last) {
            segment = weightedSegment = 0;
            segmentMs = Math.max(4, elapsed);
        }
        tracking = true;
        segment += dy;
        // Convert the distance first. Pre-scaling the wheel factor by a
        // fractional density can truncate a complete 120-unit step to 119.
        double dp = segment / density;
        double weighted = dp * gain(dp / segmentMs);
        units += (weighted - weightedSegment) * scale;
        weightedSegment = weighted;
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
        int speed = Math.round(Math.max(-maximum, Math.min(maximum, velocity)));
        // Scale the platform's displacement, not its clock or stop behaviour.
        flingScale = scale * gain(speed / density / 1000);
        motor.start(speed);
    }

    short frame(long now) {
        if (coasting()) {
            if (now - previousFrame > 100) {
                cancel();
                return 0;
            }
            int y = motor.position();
            units += (y - previousY) / density * flingScale;
            previousY = y;
            previousFrame = now;
        }
        short amount = (short)Math.max(-480, Math.min(480, units));
        units -= amount;
        return amount;
    }
}
