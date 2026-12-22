package com.limelight.binding.input;

import org.junit.Test;
import static org.junit.Assert.*;

public class KineticScrollTest {
    // Replay absolute positions from a platform scroller. Do not implement
    // another Android physics curve in tests.
    static class Motor implements KineticScroll.Fling {
        int velocity, y;
        boolean running;
        public void start(int v) { velocity = v; running = true; y = 0; }
        public boolean running() { return running; }
        public int position() { return y; }
        public void stop() { running = false; }
    }
    private final Motor motor = new Motor();
    private final KineticScroll scroll = new KineticScroll(100, 2f, 80, 16000, motor);

    @Test public void fastFlickPassesFullDeviceVelocityToPlatform() {
        scroll.sample(16, 64);
        scroll.release(18, 9500);
        assertEquals(9500, motor.velocity);
        assertTrue(scroll.coasting());
        motor.y = 120;
        assertEquals(230, scroll.frame(32));
        motor.y = 200;
        assertEquals(100, scroll.frame(48));
    }
    @Test public void velocityClampsOnlyAtDeviceLimit() {
        scroll.sample(20, -60); scroll.release(21, -23000);
        assertEquals(-16000, motor.velocity);
        scroll.cancel(); scroll.sample(40, 50); scroll.release(42, 79);
        assertFalse(scroll.coasting());
    }
    @Test public void directMovementIsLinearAndDensityIndependent() {
        for (int p : new int[]{50,100,200}) {
            for (float d : new float[]{1,2,3}) {
                KineticScroll s = new KineticScroll(p,d,50,8000,new Motor());
                s.sample(10,48*d);
                assertEquals(120*p/100, s.frame(10));
                s.sample(110,48*d);
                assertEquals(120*p/100, s.frame(110));
                assertFalse(s.active());
            }
        }
    }
    @Test public void pausedOrCancelledStrokeCannotRestart() {
        scroll.sample(16, 120); scroll.release(120, 4400);
        assertFalse(scroll.coasting());
        assertEquals(150, scroll.frame(125));
        scroll.cancel(); scroll.release(130, 4200);
        assertFalse(scroll.active());
    }
    @Test public void reverseOrStaleVelocityDoesNotLaunchInWrongDirection() {
        scroll.sample(10,100); scroll.frame(10); scroll.sample(20,-10);
        scroll.release(24,5200);
        assertFalse(scroll.coasting());
        assertTrue(scroll.frame(32)<0);
    }
    @Test public void interruptionStopsAndDiscardsOnlyUnsentMotion() {
        scroll.sample(10,120); scroll.release(15,7200);
        scroll.cancel();
        assertFalse(scroll.coasting()); assertFalse(scroll.active());
        assertEquals(0, scroll.frame(20));
        scroll.sample(30,120); scroll.release(35,5100);
        motor.y=1300;
        assertEquals(0, scroll.frame(170));
        assertFalse(scroll.active());
    }
    @Test public void smallMovesRetainFractionsAndDoNotSpin() {
        int sum=0;
        for(int i=0;i<160;i++) {
            scroll.sample(8L*i,0.125);
            sum+=scroll.frame(8L*i);
        }
        assertEquals(25,sum); assertFalse(scroll.active());
    }
    @Test public void wheelBatchLimitDoesNotDropStrongMotion() {
        scroll.sample(10, 800); scroll.release(96,0);
        int count=0,total=0;
        while(scroll.active() && count<20) {
            int n=scroll.frame(96+8L*count++);
            assertTrue(n>0 && n<=480); total+=n;
        }
        assertEquals(1000,total); assertFalse(scroll.active());
    }
    @Test public void displayRefreshRateDoesNotChangeEndPosition() {
        for(int interval : new int[]{8,11,16}) {
            scroll.cancel(); scroll.sample(10,40); scroll.release(11,3200);
            int total=0;
            for(int t=interval;t<=352;t+=interval) {
                motor.y=Math.min(t,320);
                total+=scroll.frame(11+t);
            }
            assertEquals(450,total);
        }
    }
}
