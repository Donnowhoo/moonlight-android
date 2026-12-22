package com.limelight.binding.input;

/** Finger travel in dp, time in uptime milliseconds, output in high-resolution wheel units. */
final class KineticScroll {
    private final double scale;
    private double speed, units, travel;
    private long last, releasedAt, previousFrame;
    private boolean tracking, gliding;

    KineticScroll(int sensitivity) {
        scale = 120.0 / 48 * Math.max(50, Math.min(200, sensitivity)) / 100;
    }

    boolean active() { return gliding || Math.abs(units) >= 1; }
    boolean coasting() { return gliding; }

    void cancel() {
        tracking = gliding = false;
        speed = units = travel = 0;
    }

    // Historical MotionEvent samples are already centroids of the two contacts.
    // Integrate each sample here, but let the display callback flush only once.
    void sample(long now, double dy, long elapsed) {
        if (dy == 0 || Double.isNaN(dy) || Double.isInfinite(dy)) return;
        double dt = Math.max(4, elapsed);
        if (!tracking) {
            cancel();
            tracking = true;
            dt = Math.max(16, dt);
        } else if (now - last > 90 || dy * speed < 0) {
            speed = units = travel = 0;
        }
        double v = Math.max(-2.4, Math.min(2.4, dy / dt));
        speed = speed == 0 ? v : speed + (v - speed) * (1 - Math.exp(-dt / 32));
        double gain = 1 + 0.5 * Math.max(0, Math.min(1.5, Math.abs(speed) - 0.15));
        units += dy * scale * gain;
        travel += Math.abs(dy);
        last = now;
    }

    void release(long now) {
        if (!tracking) return;
        tracking = false;
        speed *= 1 - Math.min(1, Math.max(0, (now - last - 20) / 70.0));
        gliding = travel >= 16 && Math.abs(speed) >= 0.22;
        previousFrame = releasedAt = now;
    }

    short frame(long now) {
        if (gliding) {
            long dt = now - previousFrame;
            if (dt > 100 || now - releasedAt > 900) {
                cancel();
                return 0;
            }
            if (dt > 0) {
                double decay = Math.exp(-dt / 180.0);
                units += speed * 180 * (1 - decay) * scale;
                speed *= decay;
                previousFrame = now;
                if (Math.abs(speed) < 0.015) gliding = false;
            }
        }
        // Retain fractions, never buffer a backlog after a long/broken frame.
        short result = (short)Math.max(-480, Math.min(480, units));
        units %= 1;
        return result;
    }
}
