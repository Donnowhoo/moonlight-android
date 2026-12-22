package com.limelight.binding.input;

import org.junit.Test;
import static org.junit.Assert.*;

public class KineticScrollTest {
    private int tail;

    private int swipe(int sign, int step, int percent, int frame, int pause) {
        KineticScroll s = new KineticScroll(percent);
        int now = 0, result = 0;
        for (int i = 0; i < 12; ++i) {
            now += step;
            s.sample(now, sign * 8, step);
            result += s.frame(now);
        }
        now += pause;
        s.release(now);
        result += s.frame(now);
        tail = 0;
        for (int i = 0; i < 150; ++i) {
            int amount = s.frame(now += frame);
            assertTrue(amount * sign >= 0 && Math.abs(amount) <= 480);
            tail += amount;
        }
        assertFalse(s.active());
        return result + tail;
    }

    @Test public void velocityControlsDistanceAndGlide() {
        int slow = swipe(1,64,100,16,0);
        assertEquals(240, slow, 20);
        assertEquals(0, tail);
        int medium = swipe(1,24,100,16,0);
        assertTrue(tail > 0 && medium > slow);
        assertTrue(swipe(1,8,100,16,0) > medium);
        assertTrue(tail > 120);
    }
    @Test public void sensitivityAndReversedDirection() {
        int fast = swipe(1,8,100,16,0);
        assertEquals(-fast, swipe(-1,8,100,16,0));
        assertEquals(fast, 2 * swipe(1,8,50,16,0), 2);
        assertEquals(2 * fast, swipe(1,8,200,16,0), 2);
    }
    @Test public void refreshRateDoesNotChangeTravel() {
        int fast = swipe(1,8,100,16,0);
        assertEquals(fast, swipe(1,8,100,8,0), 2);
        assertEquals(fast, swipe(1,8,100,11,0), 2);
    }
    @Test public void pauseAndTouchStopImmediately() {
        swipe(1,8,100,16,130);
        assertEquals(0, tail);
        KineticScroll s = new KineticScroll(100);
        s.sample(40, 32, 24);
        s.release(42);
        assertTrue(s.coasting());
        s.cancel();
        assertFalse(s.active());
        assertEquals(0, s.frame(60));
    }
    @Test public void stalledFrameAndDirectionChange() {
        KineticScroll s = new KineticScroll(100);
        s.sample(10, 30, 10); s.frame(16);
        s.sample(26, -24, 16); s.release(27);
        assertTrue(s.frame(40) < 0);
        assertEquals(0, s.frame(500));
        assertFalse(s.active());
    }
    @Test public void fineMotionAndHistoricalSamplesKeepFractions() {
        KineticScroll s = new KineticScroll(100);
        int total = 0;
        for (int i = 1; i <= 100; ++i) {
            s.sample(i*8, 0.04, 8);
            if (i % 2 == 0) total += s.frame(i*8);
        }
        assertEquals(10, total, 1);
        s.release(805);
        assertFalse(s.active());
    }
    @Test public void fastReleaseBeforeFirstFrameStillSendsMotion() {
        KineticScroll s = new KineticScroll(100);
        s.sample(32, 20, 32);
        s.release(33);
        assertTrue(s.frame(42) > 0);
        assertTrue(s.coasting());
    }
}
