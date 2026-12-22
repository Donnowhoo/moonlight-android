package com.limelight;

/** UI-thread decisions for one connection and its original decoder surface. */
final class StreamStartup {
    enum Result { ACCEPT, RELEASE, RETRY, IGNORE }

    private final boolean retried;
    private boolean surfaceLost;
    private boolean closed;
    private boolean delivered;

    StreamStartup(boolean retried) {
        this.retried = retried;
    }

    void loseSurface() { surfaceLost = true; }
    void close() { closed = true; }
    boolean closed() { return closed; }

    Result ready(boolean closing, boolean valid) {
        if (delivered) return Result.IGNORE;
        delivered = true;
        if (closing || closed) return Result.RELEASE;
        if (surfaceLost || !valid) return retried ? Result.RELEASE : Result.RETRY;
        return Result.ACCEPT;
    }
}
