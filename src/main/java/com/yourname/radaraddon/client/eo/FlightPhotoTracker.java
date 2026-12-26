package com.yourname.radaraddon.client.eo;

/** Tick-clock policy for the flight camera. Only confirmed observations may survive a short T. */
final class FlightPhotoTracker {
    static final int DWELL = 8, MEMORY = 60, SEARCH_BADGE = 30, ACQUIRE_TIMEOUT = 100;
    static final long AIM_INTERVAL = 100_000_000L;
    private long lastAim, barrier = -1;
    private int dwell, missing, waiting;
    private boolean locked, pending, inhibited;

    boolean locked() { return locked; }
    boolean pending() { return pending; }
    boolean keep(boolean enabled) { return locked || enabled; }
    boolean memory() { return locked && missing > 0; }
    boolean expired() { return missing > MEMORY || waiting > ACQUIRE_TIMEOUT; }
    boolean acknowledged(long sequence) { return sequence >= barrier; }
    boolean aimDue(long now) { return !pending && !locked && (lastAim == 0 || now - lastAim >= AIM_INTERVAL); }
    void sent(long now) { lastAim = now; }
    double snap() { return Math.min(1, dwell / (double)DWELL); }

    /** A release on the cross cannot re-lock the same object until the pilot looks away. */
    void candidate(boolean body, boolean same, boolean image) {
        if (!body) inhibited = false;
        if (!same) dwell = 0;
        // One independently verified image hit starts ACQ. PT still requires a server measurement.
        dwell = !body || inhibited ? 0 : image ? DWELL : same ? Math.min(DWELL, dwell + 2) : 0;
    }

    void request(long sequence) {
        barrier = sequence;
        pending = true;
        waiting = missing = dwell = 0;
    }

    void observe(boolean confirmed, boolean visible) {
        if (confirmed) {
            pending = false;
            locked = true;
        }
        waiting = pending ? waiting + 1 : 0;
        missing = locked && !visible ? missing + 1 : 0;
    }

    void release(long sequence) {
        pending = locked = false;
        inhibited = true;
        dwell = missing = waiting = 0;
        barrier = sequence;
    }

    void reset() {
        release(-1);
        inhibited = false;
        lastAim = 0;
    }
}
