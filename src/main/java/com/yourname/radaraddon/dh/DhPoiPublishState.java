package com.yourname.radaraddon.dh;

/** State of our DH API request, never a claim that a client has rendered the POI. */
public enum DhPoiPublishState {
    QUEUED,
    RUNNING,
    SUBMITTED_UNCONFIRMED,
    UNAVAILABLE,
    REJECTED,
    FAILED,
    TIMED_OUT,
    CANCELLED;

    public boolean terminal() {
        return this != QUEUED && this != RUNNING;
    }
}
