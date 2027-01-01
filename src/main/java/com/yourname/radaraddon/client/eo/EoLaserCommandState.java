package com.yourname.radaraddon.client.eo;

/** Pending L toggles must not be undone by an older laser/point snapshot. Client-thread only. */
public final class EoLaserCommandState {
    private long pending = -1;
    private boolean requested, deferred;

    /** Hold a key edge across ENTER and BEGIN. Two edges before the first reply cancel each other. */
    boolean toggle(boolean pressed, boolean ready, boolean focused) {
        deferred = focused && (deferred != pressed);
        if (!ready || !deferred) return false;
        deferred = false;
        return true;
    }
    boolean queued() { return deferred; }

    public void command(boolean enabled, long sequence) { requested = enabled; pending = sequence; }
    public boolean awaiting(long acknowledged) {
        if (pending >= 0 && acknowledged >= pending) pending = -1;
        return pending >= 0;
    }
    public boolean enabled(boolean confirmed, long acknowledged) {
        return awaiting(acknowledged) ? requested : confirmed;
    }
    public void reset() { pending = -1; requested = deferred = false; }
}
