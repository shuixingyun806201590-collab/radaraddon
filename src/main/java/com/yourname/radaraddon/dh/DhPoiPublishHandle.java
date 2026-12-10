package com.yourname.radaraddon.dh;

/** A small, world-free receipt which can safely remain in the server POI queue. */
public final class DhPoiPublishHandle {
    private final long id;
    private volatile DhPoiPublishState state = DhPoiPublishState.QUEUED;
    private volatile String detail = "Waiting for the bounded DH API worker";

    DhPoiPublishHandle(long id) {
        this.id = id;
    }

    public long id() { return id; }
    public DhPoiPublishState state() { return state; }
    public String detail() { return detail; }
    public boolean terminal() { return state.terminal(); }

    synchronized void running() {
        if (state == DhPoiPublishState.QUEUED) {
            detail = "Calling the DH public API; LOD processing is not confirmed";
            state = DhPoiPublishState.RUNNING;
        }
    }

    synchronized void finish(DhPoiPublishState next, String explanation) {
        if (!next.terminal()) throw new IllegalArgumentException("Expected a terminal request state");
        if (state.terminal()) return;
        detail = explanation;
        state = next;
    }
}
