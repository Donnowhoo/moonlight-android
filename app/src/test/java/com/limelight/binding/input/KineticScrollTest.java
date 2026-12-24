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
        scroll.sample(16, 64, 16);
        scroll.release(18, 9500);
        assertEquals(9500, motor.velocity);
        assertTrue(scroll.coasting());
        motor.y = 120;
        assertEquals(377, scroll.frame(32));
        motor.y = 200;
        assertEquals(175, scroll.frame(48));
    }
    @Test public void velocityClampsOnlyAtDeviceLimit() {
        scroll.sample(20, -60, 20); scroll.release(21, -23000);
        assertEquals(-16000, motor.velocity);
        scroll.cancel(); scroll.sample(40, 50, 20); scroll.release(42, 79);
        assertFalse(scroll.coasting());
    }
    @Test public void preciseMovementIsLinearAndDensityIndependent() {
        for (int p : new int[]{50,100,200}) {
            for (float d : new float[]{1,2,2.625f,3}) {
                KineticScroll s = new KineticScroll(p,d,50,8000,new Motor());
                s.sample(100,48*d,100);
                assertEquals(120*p/100, s.frame(100));
                s.sample(200,48*d,100);
                assertEquals(120*p/100, s.frame(200));
                assertFalse(s.active());
            }
        }
    }
    @Test public void fractionalDensityDoesNotDelayAWholeWheelStep() {
        // A 420 dpi screen maps 48 dp to exactly 126 physical pixels.
        for (int sign : new int[]{-1,1}) {
            KineticScroll s = new KineticScroll(100,2.625f,50,21000,new Motor());
            s.sample(96,sign*126,96);
            assertEquals(sign*120, s.frame(96));
            s.sample(120,sign*126,24);
            assertEquals(sign*171, s.frame(120));
        }
    }
    @Test public void pausedOrCancelledStrokeCannotRestart() {
        scroll.sample(160, 120, 160); scroll.release(260, 4400);
        assertFalse(scroll.coasting());
        assertEquals(150, scroll.frame(265));
        scroll.cancel(); scroll.release(270, 4200);
        assertFalse(scroll.active());
    }
    @Test public void reverseOrStaleVelocityDoesNotLaunchInWrongDirection() {
        scroll.sample(10,100,10); scroll.frame(10); scroll.sample(20,-10,10);
        scroll.release(24,5200);
        assertFalse(scroll.coasting());
        assertTrue(scroll.frame(32)<0);
    }
    @Test public void interruptionStopsAndDiscardsOnlyUnsentMotion() {
        scroll.sample(10,120,10); scroll.release(15,7200);
        scroll.cancel();
        assertFalse(scroll.coasting()); assertFalse(scroll.active());
        assertEquals(0, scroll.frame(20));
        scroll.sample(30,120,10); scroll.release(35,5100);
        motor.y=1300;
        assertEquals(0, scroll.frame(170));
        assertFalse(scroll.active());
    }
    @Test public void smallMovesRetainFractionsAndDoNotSpin() {
        int sum=0;
        for(int i=0;i<160;i++) {
            scroll.sample(8L*i,0.125,8);
            sum+=scroll.frame(8L*i);
        }
        assertEquals(25,sum); assertFalse(scroll.active());
    }
    @Test public void wheelBatchLimitDoesNotDropStrongMotion() {
        scroll.sample(100, 800, 100); scroll.release(186,0);
        int count=0,total=0;
        while(scroll.active() && count<20) {
            int n=scroll.frame(186+8L*count++);
            assertTrue(n>0 && n<=480); total+=n;
        }
        assertEquals(1718,total); assertFalse(scroll.active());
    }
    @Test public void displayRefreshRateDoesNotChangeEndPosition() {
        for(int interval : new int[]{8,11,16}) {
            scroll.cancel(); scroll.sample(10,40,40); scroll.release(11,3200);
            int total=0;
            for(int t=interval;t<=352;t+=interval) {
                motor.y=Math.min(t,320);
                total+=scroll.frame(11+t);
            }
            assertEquals(568,total);
        }
    }

    @Test public void fasterStrokesMoveFartherWithoutChangingSlowControl() {
        for (int sign : new int[]{-1,1}) {
            for (float d : new float[]{1,2,3}) {
                KineticScroll s = new KineticScroll(100,d,50,8000,new Motor());
                int prior = 0;
                long t = 0;
                for (int ms : new int[]{96,48,24,12,6}) {
                    s.sample(t += ms, sign*48*d, ms);
                    int delta = sign*s.frame(t);
                    if (prior == 0) assertEquals(120, delta);
                    assertTrue(delta > prior && delta <= 222);
                    prior = delta;
                }
                assertTrue(prior > 210);
            }
        }
    }

    @Test public void splitSamplesHaveOneGainAndCancelDropsBacklog() {
        scroll.sample(24, 48, 24);
        scroll.sample(24, 48, 0);
        assertEquals(171, scroll.frame(24));
        scroll.sample(32, 1200, 8);
        assertEquals(480, scroll.frame(32));
        scroll.cancel();
        assertEquals(0, scroll.frame(40));
        scroll.sample(100, -48, 68);
        assertEquals(-60, scroll.frame(100));
    }
}
