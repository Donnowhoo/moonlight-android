package com.limelight.binding.input;

import com.limelight.nvstream.input.MouseButtonPacket;
import java.util.LinkedHashMap;
import java.util.Map;

/** Finger IDs, not MotionEvent indices, determine who holds and who moves the mouse. */
public final class FingerGesturePolicy {
    public interface Output {
        void tap(float x, float y, long downTime, long upTime);
        void point(float x, float y, float dx, float dy);
        void beginDrag(int button, float x, float y);
        void moveDrag(float dx, float dy);
        void endDrag(int button, boolean completes);
        void scroll(float dy, long time, long elapsed);
        void edit(int key);
        void rightClick(float x, float y);
        void keyboard();
        void confirmDisconnect();
    }

    private static final int JOIN_MS = 150;
    private static final int SCROLL_GRACE_MS = 90;
    private enum Mode { IDLE, ONE, POINTING, PAIR, SCROLL, DRAG, HELD, RESUME, THREE, EDIT, MIDDLE, THREE_END, FOUR, SUPPRESSED }

    private static final class Point {
        float x, y, startX, startY, maxTravel;
        final long downTime;

        Point(float x, float y, long time) {
            this.x = startX = x;
            this.y = startY = y;
            downTime = time;
        }

        void move(float x, float y) {
            this.x = x;
            this.y = y;
            // Peak displacement from contact, not accumulated noise or just the lift location.
            maxTravel = Math.max(maxTravel, distance(x - startX, y - startY));
        }

        void rebase() {
            startX = x;
            startY = y;
            maxTravel = 0;
        }

        boolean vertical(float slop) {
            float dy = Math.abs(y - startY);
            return dy > slop && Math.abs(x - startX) <= dy * 1.25f;
        }
    }

    private final Map<Integer, Point> points = new LinkedHashMap<>();
    private final Output output;
    private final float slop, dragThreshold, editDistance;
    private long scrollTime;
    private int editKey;
    private Mode mode = Mode.IDLE;
    private int primaryId, secondaryId;
    private float cursorX, cursorY, lastX, lastY;
    private long threeStarted, deadline;
    private boolean scrollCandidate, threeTap, pendingStroke;
    private float strokeX, strokeY;
    private final float fourTapRadius;
    private long firstDown, fourUp;
    private boolean chordPossible, fourArmed;
    private float chordX, chordY, previousX, previousY;

    public FingerGesturePolicy(Output output, float density, int systemTouchSlop) {
        this.output = output;
        slop = Math.max(8 * Math.max(0.1f, density), systemTouchSlop);
        dragThreshold = 1.5f * slop;
        editDistance = 48 * Math.max(0.1f, density);
        fourTapRadius = 72 * Math.max(0.1f, density);
    }

    private static float distance(float x, float y) {
        return (float) Math.hypot(x, y);
    }

    private float center(boolean x) {
        float total = 0;
        for (Point p : points.values()) total += x ? p.x : p.y;
        return total / points.size();
    }

    private boolean holdingLeft() {
        return mode == Mode.DRAG || mode == Mode.HELD || mode == Mode.RESUME;
    }

    private void endDrag(boolean complete) {
        if (holdingLeft()) output.endDrag(MouseButtonPacket.BUTTON_LEFT, complete);
        else if (mode == Mode.MIDDLE) output.endDrag(MouseButtonPacket.BUTTON_MIDDLE, complete);
    }

    public void down(int id, float x, float y, long time) {
        if (points.containsKey(id)) return;
        points.put(id, new Point(x, y, time));
        deadline = 0;
        if (points.size() == 1) {
            firstDown = time;
            chordPossible = true;
            if (time < fourUp || time - fourUp > 350) fourArmed = false;
            mode = Mode.ONE;
            primaryId = id;
            cursorX = lastX = x;
            cursorY = lastY = y;
            return;
        }
        if (mode == Mode.FOUR || points.size() > 4) {
            // Any replacement contact during release, or a fifth finger.
            mode = Mode.SUPPRESSED;
            fourArmed = false;
            return;
        }
        if (mode == Mode.SUPPRESSED || mode == Mode.THREE_END) return;
        if (time - firstDown > JOIN_MS || time < firstDown) chordPossible = false;
        if (points.size() == 4) {
            endDrag(false);
            if (mode == Mode.THREE && chordPossible && threeTap) {
                chordX = center(true);
                chordY = center(false);
                mode = Mode.FOUR;
            } else mode = Mode.SUPPRESSED;
            return;
        }
        if (points.size() == 3) {
            if (mode != Mode.PAIR) chordPossible = false;
            endDrag(false);
            mode = Mode.THREE;
            threeStarted = time;
            threeTap = true;
            for (Point p : points.values()) p.rebase();
            lastX = center(true);
            lastY = center(false);
            return;
        }

        secondaryId = id;
        if (mode != Mode.ONE) chordPossible = false;
        if (mode == Mode.HELD) {
            // Start a fresh relative stroke anywhere without repositioning or pressing again.
            mode = Mode.RESUME;
            lastX = x;
            lastY = y;
            return;
        }

        Point primary = points.get(primaryId);
        scrollCandidate = mode == Mode.ONE && time - primary.downTime <= JOIN_MS;
        pendingStroke = false;
        primary.rebase();
        mode = Mode.PAIR;
        scrollTime = time;
        lastY = (primary.y + y) / 2;
    }

    private void sample(int[] ids, float[] x, float[] y) {
        for (int i = 0; i < ids.length; i++) {
            Point p = points.get(ids[i]);
            if (p != null) {
                p.move(x[i], y[i]);
                if (p.maxTravel > slop) chordPossible = false;
            }
        }
    }

    private void point(Point p) {
        float dx = p.x - lastX, dy = p.y - lastY;
        if (dx == 0 && dy == 0) return;
        cursorX = lastX = p.x;
        cursorY = lastY = p.y;
        output.point(cursorX, cursorY, dx, dy);
    }

    private void dragMove(float x, float y) {
        if (x != lastX || y != lastY) output.moveDrag(x - lastX, y - lastY);
        lastX = x;
        lastY = y;
    }

    private void scroll(float y, long time) {
        if (y == lastY) return;
        output.scroll(y - lastY, time, time - scrollTime);
        lastY = y;
        scrollTime = time;
    }

    private void startStroke(Point second) {
        mode = Mode.DRAG;
        lastX = second.startX;
        lastY = second.startY;
        output.beginDrag(MouseButtonPacket.BUTTON_LEFT, cursorX, cursorY);
        dragMove(strokeX, strokeY);
    }

    // Only a near-simultaneous pair gets a short opportunity to become a scroll.
    // Start the clock at meaningful motion so both fingers can rest before scrolling.
    private void classifyPair(long time) {
        Point first = points.get(primaryId), second = points.get(secondaryId);
        pendingStroke = first.maxTravel < dragThreshold && second.maxTravel >= dragThreshold;
        strokeX = second.x;
        strokeY = second.y;
        boolean horizontalDrag = pendingStroke &&
                Math.abs(second.x - second.startX) > Math.abs(second.y - second.startY) * 1.25f;
        if (horizontalDrag) {
            scrollCandidate = false;
            deadline = 0;
        }
        if (scrollCandidate) {
            if (deadline == 0 && (first.maxTravel > slop || second.maxTravel > slop)) {
                deadline = time + SCROLL_GRACE_MS;
            }
            if (deadline != 0 && time <= deadline && first.vertical(slop) && second.vertical(slop)
                    && (first.y - first.startY) * (second.y - second.startY) > 0) {
                mode = Mode.SCROLL;
                deadline = 0;
                scroll((first.y + second.y) / 2, time);
                return;
            }
            if (deadline == 0 || time < deadline) return;
            deadline = 0;
            scrollCandidate = false;
        }
        if (pendingStroke) startStroke(second);
    }

    /** Absolute uptime, or zero if no delayed decision is needed. No timer while holding. */
    public long decisionTime() { return deadline; }

    public boolean hasContacts() { return !points.isEmpty(); }

    public void decide(long time) {
        if (mode == Mode.PAIR && deadline != 0 && time >= deadline) classifyPair(time);
    }

    /** Update all fingers together before interpreting motion, including historical samples. */
    public void move(int[] ids, float[] x, float[] y, long time) {
        sample(ids, x, y);
        if (points.isEmpty()) return;
        switch (mode) {
            case ONE:
            case POINTING:
                Point first = points.get(primaryId);
                if (first.maxTravel > slop) {
                    mode = Mode.POINTING;
                    point(first);
                }
                break;
            case PAIR:
                classifyPair(time);
                break;
            case SCROLL:
                scroll(center(false), time);
                break;
            case RESUME:
            case DRAG:
                Point second = points.get(secondaryId);
                if (mode == Mode.RESUME && second.maxTravel <= slop) break;
                mode = Mode.DRAG;
                dragMove(second.x, second.y);
                break;
            case EDIT:
                editKey = editDirection();
                break;
            case THREE:
                if (threeTap && time - threeStarted >= 400) {
                    mode = Mode.EDIT;
                    editKey = editDirection();
                    break;
                }
                checkThreeTap();
                float cx = center(true), cy = center(false);
                if (distance(cx - lastX, cy - lastY) >= dragThreshold) {
                    mode = Mode.MIDDLE;
                    threeTap = false;
                    output.beginDrag(MouseButtonPacket.BUTTON_MIDDLE, lastX, lastY);
                    dragMove(cx, cy);
                }
                break;
            case MIDDLE:
                dragMove(center(true), center(false));
                break;
            case THREE_END:
                checkThreeTap();
                break;
            default:
                break;
        }
    }

    // Use the last actual motion, never the noisy coordinates of a lift.
    private int editDirection() {
        float dx = center(true) - lastX, dy = center(false) - lastY;
        boolean horizontal = Math.abs(dx) > Math.abs(dy);
        float major = horizontal ? dx : dy;
        if (Math.abs(major) < editDistance ||
                Math.abs(major) < 1.5f * Math.abs(horizontal ? dy : dx)) return 0;
        for (Point p : points.values()) {
            float d = horizontal ? p.x - p.startX : p.y - p.startY;
            if (d * Math.signum(major) < editDistance / 2) return 0;
        }
        return horizontal ? (dx < 0 ? 'C' : 'V') : (dy < 0 ? 'A' : 'Z');
    }

    private void checkThreeTap() {
        for (Point p : points.values()) if (p.maxTravel > slop) threeTap = false;
    }

    /** A noisy lift may disqualify a tap but must never initiate a drag or scroll. */
    public void contactChange(int[] ids, float[] x, float[] y) {
        sample(ids, x, y);
        if (mode == Mode.DRAG) {
            Point second = points.get(secondaryId);
            dragMove(second.x, second.y);
        } else if (mode == Mode.MIDDLE) dragMove(center(true), center(false));
        else if (mode == Mode.THREE || mode == Mode.THREE_END) checkThreeTap();
    }

    public void up(int id, long time) {
        Point p = points.get(id);
        if (p == null) return;
        deadline = 0;
        if (mode == Mode.FOUR) {
            // Do not reinterpret the remaining fingers as keyboard, clicks or drags.
            points.remove(id);
            if (time < firstDown || time - firstDown > 300) chordPossible = false;
            if (points.isEmpty()) {
                mode = Mode.IDLE;
                boolean confirm = chordPossible && fourArmed &&
                        distance(chordX - previousX, chordY - previousY) <= fourTapRadius;
                fourArmed = chordPossible && !confirm;
                previousX = chordX;
                previousY = chordY;
                fourUp = time;
                if (confirm) output.confirmDisconnect();
            }
            return;
        }
        fourArmed = chordPossible = false;
        if (mode == Mode.ONE && p.maxTravel <= slop && time - p.downTime <= 250) {
            output.tap(p.startX, p.startY, p.downTime, time);
        } else if (holdingLeft()) {
            if (id == primaryId) {
                endDrag(true);
                mode = Mode.SUPPRESSED;
            } else {
                mode = Mode.HELD;
            }
        } else if (mode == Mode.PAIR) {
            Point first = points.get(primaryId);
            if (id == secondaryId && pendingStroke && first.maxTravel <= slop) {
                // A short stroke can finish before the scroll grace expires. Commit the
                // actual MOVE sample only, never start a press from an UP coordinate.
                startStroke(p);
                mode = Mode.HELD;
            } else if (id == secondaryId && first.maxTravel <= slop) {
                // Movement in the gap between tap and drag is deliberately a no-op.
                // Keep the first contact usable for another attempt, without a tap on lift.
                if (p.maxTravel <= slop) output.rightClick(cursorX, cursorY);
                first.rebase();
                lastX = first.x;
                lastY = first.y;
                mode = Mode.POINTING;
            } else {
                mode = Mode.SUPPRESSED;
            }
        } else if (mode == Mode.EDIT) {
            mode = Mode.SUPPRESSED;
            if (editKey != 0) output.edit(editKey);
        } else if (mode == Mode.MIDDLE || mode == Mode.SCROLL) {
            endDrag(true);
            mode = Mode.SUPPRESSED;
        } else if (mode == Mode.THREE) mode = Mode.THREE_END;

        points.remove(id);
        if (points.isEmpty()) {
            boolean keyboard = mode == Mode.THREE_END && threeTap && time - threeStarted <= 300;
            mode = Mode.IDLE;
            if (keyboard) output.keyboard();
        }
    }

    public void cancel() {
        endDrag(false);
        points.clear();
        fourArmed = chordPossible = false;
        mode = Mode.IDLE;
        deadline = 0;
        threeTap = false;
    }
}
