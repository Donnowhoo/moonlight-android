package com.limelight;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.limelight.StreamStartup.Result.*;

public class StreamStartupTest {
    @Test public void liveSurfaceStartsNormally() {
        StreamStartup s = new StreamStartup(false);
        assertEquals(ACCEPT, s.ready(false, true));
        assertEquals(IGNORE, s.ready(false, true));
    }
    @Test public void replacementSurfaceDoesNotReviveStoppedDecoder() {
        StreamStartup s = new StreamStartup(false);
        s.loseSurface();
        assertEquals(RETRY, s.ready(false, true));
        assertEquals(IGNORE, s.ready(false, true));
        StreamStartup next = new StreamStartup(true);
        next.loseSurface();
        assertEquals(RELEASE, next.ready(false, true));
    }
    @Test public void invalidSurfaceHasBoundedRetry() {
        assertEquals(RETRY, new StreamStartup(false).ready(false, false));
        assertEquals(ACCEPT, new StreamStartup(true).ready(false, true));
        assertEquals(RELEASE, new StreamStartup(true).ready(false, false));
    }
    @Test public void leavingWhileConnectingOrStoppingNeverReopensGame() {
        StreamStartup s = new StreamStartup(false);
        s.close();
        assertEquals(RELEASE, s.ready(false, true));
        assertEquals(RELEASE, new StreamStartup(false).ready(true, false));
        StreamStartup t = new StreamStartup(false);
        t.loseSurface();
        assertEquals(RETRY, t.ready(false, true));
        t.close();
        assertTrue(t.closed());
    }
}
