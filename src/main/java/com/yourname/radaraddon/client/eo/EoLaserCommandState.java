package com.yourname.radaraddon.client.eo;

/** Pending L toggles must not be undone by an older laser/point snapshot. Client-thread only. */
public final class EoLaserCommandState {
    private long pending = -1;
    private boolean requested;

    public void command(boolean enabled, long sequence) { requested = enabled; pending = sequence; }
    public boolean awaiting(long acknowledged) {
        if (pending >= 0 && acknowledged >= pending) pending = -1;
        return pending >= 0;
    }
    public boolean enabled(boolean confirmed, long acknowledged) {
        return awaiting(acknowledged) ? requested : confirmed;
    }
    public void reset() { pending = -1; requested = false; }
}
