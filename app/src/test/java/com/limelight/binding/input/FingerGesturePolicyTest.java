package com.limelight.binding.input;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class FingerGesturePolicyTest {
    private final List<String> events = new ArrayList<>();
    private float targetX, targetY, movedX, movedY, scrolled;
    private final FingerGesturePolicy.Output sink = new FingerGesturePolicy.Output() {
        public void tap(float x, float y, long downTime, long upTime) { events.add("tap"); }
        public void point(float x, float y, float dx, float dy) { events.add("point"); }
        public void beginDrag(int button, float x, float y) {
            targetX=x; targetY=y; events.add("down" + button);
        }
        public void moveDrag(float dx, float dy) {
            movedX+=dx; movedY+=dy; events.add("move");
        }
        public void endDrag(int button, boolean complete) { events.add("up" + button); }
        public void edit(int key) { events.add("ctrl"+key); }
        public void scroll(float dy, long time, long elapsed) { scrolled+=dy; events.add("scroll"); }
        public void rightClick(float x, float y) { targetX=x; targetY=y; events.add("right"); }
        public void keyboard() { events.add("keyboard"); }
        public void confirmDisconnect() { events.add("confirm"); }
    };
    private FingerGesturePolicy policy = new FingerGesturePolicy(sink, 1, 8);
    private void down(int id, float x, float y, long t) { policy.down(id, x, y, t); }
    private void fourDown(long t, float x, int join) {
        down(7,x,80,t); down(2,x+40,80,t+8);
        down(6,x+80,80,t+17); down(0,x+120,80,t+join);
    }
    private void fourUp(long t) {
        policy.up(6,t-21); policy.up(7,t-12); policy.up(0,t-5); policy.up(2,t);
    }
    private void four(long t) { fourDown(t,0,30); fourUp(t+85); }

    @Test public void twoQuickFourFingerTapsConfirmOnceOnlyAfterFinalLift() {
        four(0);
        fourDown(180,10,60);
        move(250,0,131,82,7,11,80,6,90,77,2,49,80);
        policy.up(0,260); policy.up(6,265); policy.up(7,270);
        assertTrue(events.isEmpty());
        policy.up(2,275); four(350);
        assertEquals(List.of("confirm"), events);
        assertFalse(policy.hasContacts());
        assertEquals(0,policy.decisionTime());
    }
    @Test public void fourTapBoundariesAndInterruption() {
        for (int i=0;i<9;i++) {
            policy.cancel(); events.clear();
            four(0);
            if (i==1) policy.cancel();
            long start = i==2 ? 436 : 435;
            fourDown(start, i==3 ? 73 : 72, i==4 ? 151 : 150);
            if (i==5) move(start+160,7,81,80);
            if (i==6) down(12,111,80,start+160);
            if (i==7) { policy.up(6,start+160); down(6,152,80,start+175); }
            fourUp(start+(i==8?301:300));
            if (i==6) policy.up(12,start+310);
            assertEquals("case " + i, i==0 ? List.of("confirm") : List.of(), events);
        }
    }
    @Test public void ordinaryGesturesBreakFourTapSequence() {
        four(0);
        down(1,0,0,150); policy.up(1,190);
        four(240);
        down(1,0,0,420); down(2,40,0,430); down(3,80,0,440);
        policy.up(2,450); policy.up(1,455); policy.up(3,460);
        four(500);
        assertEquals(List.of("tap","keyboard"),events);
    }
    @Test public void lateFourthFingerCannotConvertAnExistingDragOrScroll() {
        four(0);
        down(7,0,80,190); down(2,40,80,195);
        move(200,7,0,80,2,70,80);
        down(6,80,80,220); down(0,120,80,230); fourUp(280);
        four(310);
        assertEquals(List.of("down1","move","up1"),events);
        move(440,7,0,80);
        down(7,0,80,460); down(2,40,80,465);
        move(480,7,0,120,2,40,120);
        down(6,80,80,495); down(0,120,80,505); fourUp(545);
        four(590);
        assertEquals(List.of("down1","move","up1","scroll"),events);
    }
    private void move(long t, float... points) {
        int n = points.length / 3; int[] ids = new int[n]; float[] x = new float[n], y = new float[n];
        for (int i=0;i<n;i++) { ids[i]=(int)points[i*3]; x[i]=points[i*3+1]; y[i]=points[i*3+2]; }
        policy.move(ids,x,y,t);
    }
    @Test public void stationaryAnchorMayWaitLongerThan650msBeforeSecondContact() {
        down(0,0,0,0);policy.decide(2000);
        assertTrue(events.isEmpty());
        down(1,40,0,2100);move(2200,0,0,0,1,60,0);
        assertEquals(List.of("down1","move"),events);
    }
    @Test public void bothFingersMovingVerticallyScrollWithoutLeftClick() {
        down(5,0,0,0); down(9,40,0,20); move(50,5,0,12,9,40,13);
        assertEquals(List.of("scroll"), events);
        move(60,5,0,12,9,60,30);
        assertFalse(events.contains("down1"));
    }
    @Test public void firstFingerOwnsDragWhileSecondCanLiftAndRejoinAnywhere() {
        down(9,10,10,0); move(120,9,100,80);
        events.clear();
        down(2,500,50,400); move(430,2,520,50,9,101,80);
        policy.up(2,450);
        assertEquals(List.of("down1","move"),events);
        assertEquals(100,targetX,0); assertEquals(80,targetY,0);
        policy.decide(60000); move(60001,9,160,50);
        down(4,25,300,61000); move(61001,9,165,55,4,26,303); policy.up(4,61002);
        down(2,850,400,62000); move(62040,9,170,55,2,830,430);
        policy.up(9,62041); policy.up(2,62050);
        assertEquals(List.of("down1","move","move","up1"),events);
        assertEquals(0,movedX,0); assertEquals(30,movedY,0);
    }
    @Test public void ambiguousOppositeMotionCannotFlipIntoDrag() {
        down(0,0,0,0); down(1,40,0,10); move(30,0,0,10,1,40,-10);
        assertTrue(events.isEmpty());
        move(100,0,0,35,1,40,-35); policy.up(1,180); policy.up(0,190);
        assertTrue(events.isEmpty());
    }
    @Test public void oneSecondaryTapWithTremorRightClicksAtFirstCursor() {
        down(8,10,20,0); move(150,8,150,210);
        events.clear();
        down(3,300,700,200);
        move(235,3,303,704,8,149,212); move(270,8,153,210,3,300,692);
        policy.up(3,300); policy.up(8,320);
        assertEquals(List.of("right"),events);
        assertEquals(150,targetX,0); assertEquals(210,targetY,0);
    }
    @Test public void firstLiftBeforeSecondIsNeverARightClick() {
        down(0,0,0,0); down(1,40,0,20); policy.up(0,90);
        down(7,1,0,170); policy.up(7,230); policy.up(1,250);
        assertTrue(events.isEmpty());
    }
    @Test public void ambiguousMovementAndReturnNeverBecomeTap() {
        down(0,0,0,0); down(1,40,0,20);
        move(55,0,0,0,1,49,0); move(70,0,0,0,1,40,0);
        policy.up(1,90); policy.up(0,100);
        assertTrue(events.isEmpty());
    }
    @Test public void nearMissAllowsAnotherStrokeWithoutLiftingAnchor() {
        down(9,20,50,0); down(2,40,0,300);
        move(340,9,20,50,2,50,0); policy.up(2,350);
        assertTrue(events.isEmpty());
        down(8,20,30,400); move(460,8,20,46,9,20,50);
        policy.up(8,470); policy.up(9,500);
        assertEquals(List.of("down1","move","up1"),events);
        assertEquals(16,movedY,0);
    }
    @Test public void thirdContactReleasesLeftBeforeMiddleAndLiftReleasesMiddle() {
        down(0,0,0,0); down(1,40,0,20); move(100,0,0,0,1,60,0);
        down(2,100,0,150); move(180,0,20,0,1,80,0,2,120,0);
        policy.up(1,200); policy.up(2,210); policy.up(0,220);
        assertEquals(List.of("down1","move","up1","down2","move","up2"), events);
        assertFalse(events.contains("keyboard"));
    }
    @Test public void stationaryThreeFingerTapIsKeyboardOnly() {
        down(0,0,0,0); down(1,40,0,20); down(2,80,0,40);
        policy.up(2,100); policy.up(1,120); policy.up(0,140);
        assertEquals(List.of("keyboard"),events);
    }
    @Test public void cancellationReleasesDragOnceAndStopsFurtherMotion() {
        down(0,0,0,0); down(1,40,0,20); move(100,0,0,0,1,60,0);
        policy.cancel(); policy.cancel(); move(190,0,0,0,1,80,0);
        assertEquals(List.of("down1","move","up1"),events);
    }
    @Test public void liftCoordinatesNeverStartDrag() {
        down(0,0,0,0);down(1,40,0,20);
        policy.contactChange(new int[]{0,1},new float[]{0,60},new float[]{0,0});
        policy.up(1,120);policy.up(0,140);
        assertTrue(events.isEmpty());
    }
    @Test public void cancellationReleasesMiddleAndNeverOpensKeyboard() {
        down(0,0,0,0);down(1,40,0,20);down(2,80,0,40);
        move(100,0,20,0,1,60,0,2,100,0);policy.cancel();policy.cancel();
        assertEquals(List.of("down2","move","up2"),events);
    }
    @Test public void gracePeriodLetsBothFingersBecomeScroll() {
        down(0,0,0,0);down(1,40,0,20);
        move(40,0,0,14,1,40,0);
        assertTrue(events.isEmpty());
        move(60,0,0,18,1,40,12);
        assertEquals(List.of("scroll"),events);
    }
    @Test public void staggeredVerticalMotionScrollsByAverageAndStopsOnLift() {
        down(7,30,80,0); down(1,70,100,100);
        move(380,7,30,80,1,71,84);
        assertTrue(events.isEmpty());
        move(430,7,28,70,1,71,80);
        move(450,1,70,70,7,26,64);
        policy.up(7,480); move(500,1,70,40); policy.up(1,530);
        assertEquals(List.of("scroll","scroll"),events);
        assertEquals(-23,scrolled,0);
    }
    @Test public void primaryAlreadyAimedCannotTurnIntoScroll() {
        down(5,0,0,0); move(45,5,25,0); events.clear();
        down(1,40,0,80); move(100,5,25,9,1,40,20);
        policy.up(1,110); policy.up(5,120);
        assertEquals(List.of("down1","move","up1"),events);
    }
    @Test public void cancelWithOnlyAnchorRemainingReleasesExactlyOnce() {
        down(0,0,0,0); down(1,40,0,300);
        move(330,0,0,0,1,52,0); policy.up(1,350);
        policy.cancel(); policy.cancel(); policy.up(0,1000);
        assertEquals(List.of("down1","move","up1"),events);
    }
    @Test public void singleTapAndPointerMotionNeverMixButtons() {
        down(7,12,20,0); move(30,7,15,22); policy.up(7,50);
        down(7,12,20,90); policy.up(7,130);
        down(5,12,20,250); move(350,5,30,20); policy.decide(1500); policy.up(5,1600);
        assertEquals(List.of("tap","tap","point"),events);
    }
    @Test public void toleranceUsesLargerOfSystemSlopAndDensityFloor() {
        for (int deviceSlop : new int[]{10,20}) {
            events.clear();
            policy = new FingerGesturePolicy(sink, 2, deviceSlop);
            int radius = Math.max(16,deviceSlop);
            down(3,0,0,0); down(7,50,0,300);
            for (int i=0;i<30;i++) move(301+i,3,2,1,7,50+(i%2==0 ? radius : -radius),0);
            policy.up(7,450); policy.up(3,460);
            assertEquals(List.of("right"),events);
            down(3,0,0,500); down(7,50,0,700);
            move(710,3,0,1,7,50+radius*1.5f,0);
            policy.up(7,720); policy.up(3,730);
            assertEquals(List.of("right","down1","move","up1"),events);
        }
    }
    @Test public void twoFingerTapUsesRadialDistanceEvenForDiagonalMotion() {
        down(0,0,0,0); down(1,40,0,30);
        move(40,0,0,0,1,46,6); policy.up(1,100); policy.up(0,120);
        assertTrue(events.isEmpty());
    }
    @Test public void recontactWithNewIdCanDragAgainAfterRightClick() {
        down(5,5,5,0); down(8,60,5,200); policy.up(8,260);
        move(380,5,20,5); down(12,120,90,410);
        move(430,12,120,110,5,20,5); policy.up(12,480);
        down(6,200,100,520); policy.up(6,530); policy.up(5,540);
        assertEquals(List.of("right","point","down1","move","up1"),events);
    }
    @Test public void simultaneousFingersCanRestThenScrollInEitherDirection() {
        down(0,20,80,0); down(1,70,80,150);
        move(600,1,72,94,0,21,90);
        move(720,0,19,78,1,72,76);
        assertEquals(-3,scrolled,0);
        assertEquals(0,policy.decisionTime());
        policy.up(1,800); move(820,0,30,130); policy.up(0,850);
        assertEquals(List.of("scroll","scroll"),events);
    }
    @Test public void lateJoinDoesNotScrollOrRightClickOnParallelSwipe() {
        down(0,0,0,0); down(1,40,0,151);
        move(180,0,0,24,1,40,22); policy.up(1,190); policy.up(0,201);
        assertTrue(events.isEmpty());
    }
    @Test public void verticalDragWaitsForLaggingFingerOnlyOnCloseJoin() {
        down(5,0,0,0); down(9,40,0,60);
        move(300,5,0,1,9,40,16);
        assertEquals(390,policy.decisionTime());
        policy.decide(389); assertTrue(events.isEmpty());
        policy.decide(390);
        assertEquals(0,policy.decisionTime());
        move(450,5,0,21,9,40,35);
        policy.up(9,460); policy.up(5,480);
        assertEquals(List.of("down1","move","move","up1"),events);
        assertEquals(35,movedY,0);
    }
    @Test public void shortVerticalStrokeDuringGraceUsesOnlyRealMove() {
        down(0,0,0,0); down(1,40,0,20); move(45,0,0,1,1,40,-20);
        policy.contactChange(new int[]{0,1},new float[]{0,40},new float[]{1,-60});
        policy.up(1,65); policy.decide(200);
        assertEquals(List.of("down1","move"),events);
        assertEquals(-20,movedY,0);
        policy.up(0,225); assertEquals("up1",events.get(2));
    }
    @Test public void cancelDuringScrollGraceDoesNotPressOnNextContact() {
        down(0,0,0,0); down(1,40,0,30); move(50,0,0,0,1,40,20);
        policy.cancel(); assertFalse(policy.hasContacts()); assertEquals(0,policy.decisionTime());
        down(0,0,0,60); policy.decide(145); policy.up(0,155);
        assertEquals(List.of("tap"),events);
    }

    @Test public void holdThenSwipeEditsOnlyOnLift() {
        for (int key : new int[] {'C','V','A','Z'}) {
            events.clear();
            down(1,0,0,0); down(2,100,0,10); down(3,200,0,20);
            int dx = key == 'C' ? -60 : key == 'V' ? 60 : 0;
            int dy = key == 'A' ? -60 : key == 'Z' ? 60 : 0;
            move(100,1,1,1,2,99,0,3,200,1);
            move(430,1,dx,dy,2,100+dx,dy,3,200+dx,dy);
            assertTrue(events.isEmpty());
            policy.up(2,450); policy.up(1,460); policy.up(3,470);
            assertEquals(List.of("ctrl"+key),events);
        }
    }

    @Test public void editNeedsAllThreeAndAConfidentDirection() {
        for (int i = 0; i < 5; i++) {
            down(1,0,0,0); down(2,100,0,10); down(3,200,0,20);
            int x = i == 1 ? 25 : 90, y = i == 2 ? 90 : 0;
            move(430,1,x,y,2,100+x,y,3,i == 0 ? 200 : 200+x,y);
            if (i == 3) policy.cancel();
            if (i == 4) down(4,50,0,440);
            policy.up(1,450); policy.up(2,460); policy.up(3,470); policy.up(4,480);
            assertTrue(events.isEmpty());
        }
    }

    @Test public void slowMiddleDragDoesNotTurnIntoEditAfterHoldTime() {
        down(1,0,0,0); down(2,100,0,10); down(3,200,0,20);
        move(100,1,10,0,2,110,0,3,210,0);
        move(500,1,60,0,2,160,0,3,260,0);
        policy.up(3,510);
        assertEquals(List.of("down2","move","up2"), events);
    }

    @Test public void steadyStrokeIgnoresSidewaysAnchorDriftAndRollOff() {
        for (int sign : new int[]{-1,1}) for (int drift = 0; drift <= 8; drift++) {
            policy = new FingerGesturePolicy(sink, 2, 16);
            events.clear();
            movedX = movedY = 0;
            down(9,400,300,0); down(1,850,300,12);
            for (int i=1; i<=3; ++i)
                move(12+i*8, 1,850,300+sign*i*16, 9,400+drift,300);
            assertEquals(List.of("down1","move"),events);
            assertEquals(400,targetX,0);
            assertEquals(0,policy.decisionTime());
            policy.contactChange(new int[]{9,1}, new float[]{400,920},new float[]{300,180});
            policy.up(1,45);
            policy.decide(60000);
            down(7,1500,600,61000);
            for (int i=1;i<=3;i++) move(61000+8*i,9,400,300,7,1500+sign*i,600);
            policy.up(9,61030); policy.up(7,61033);
            assertEquals(List.of("down1","move","move","up1"),events);
            assertEquals(3*sign,movedX,0); assertEquals(48*sign,movedY,0);
        }
    }

    @Test public void intentionalSlowStrokeAndNoisyRightTapStaySeparate() {
        down(9,400,300,0); down(3,800,300,200);
        for(int i=0;i<20;i++) move(202+i*8,3,800+(i%2==0?6:-6),300,9,400,300);
        policy.up(3,370);
        assertEquals(List.of("right"),events);
        down(8,500,400,501);
        for(int i=1;i<=7;i++) move(501+8*i,9,400,300,8,500+0.5f*i,400);
        policy.cancel(); policy.cancel();
        assertEquals(List.of("right","down1","move","up1"),events);
        assertEquals(3.5f,movedX,0);
    }

    @Test public void singleWanderingFingerCannotGrabMiddleDrag() {
        down(1,0,0,0);down(2,100,0,10);down(3,200,0,20);
        move(57,1,0,42,2,100,0,3,200,0);
        policy.up(3,90);policy.up(2,100);policy.up(1,110);
        assertTrue(events.isEmpty());
        down(1,0,0,200);down(2,100,0,210);down(3,200,0,220);
        move(237,1,0,9,2,100,0,3,200,0);
        move(246,1,0,1,2,100,0,3,200,0);
        policy.up(1,263);policy.up(2,270);policy.up(3,280);
        assertEquals(List.of("keyboard"),events);
    }

    @Test public void delayedParallelScrollWinsAndClearsDragDeadline() {
        down(1,0,0,0); down(2,100,0,10);
        move(20,1,0,2,2,100,9);
        move(28,1,0,3,2,100,16);
        assertTrue(policy.decisionTime() > 28);
        move(34,1,0,10,2,100,20);
        assertEquals(0,policy.decisionTime());
        policy.decide(1000);
        assertEquals(List.of("scroll"),events);
    }
}
