package com.yourname.radaraddon.client.eo;

/** Local command barrier: delayed EO snapshots must not undo a pilot's lock/unlock intent. */
public final class RackFlightFollowState {
    private int pending;
    private long sequence = -1;

    public void command(boolean tracking, long sentSequence) {
        pending = tracking ? 1 : -1;
        sequence = sentSequence;
    }

    public boolean awaitingTrackAck(long acknowledged) {
        return pending == 1 && acknowledged < sequence;
    }

    public boolean holdsAim(String trackState, long acknowledged) {
        if (pending != 0 && acknowledged >= sequence) pending = 0;
        if (pending != 0) return pending > 0;
        return "ACQUIRING".equals(trackState) || "TRACKING".equals(trackState) || "MEMORY".equals(trackState);
    }

    public void reset() { pending = 0; sequence = -1; }

    /** A readable inset leaves the wing-side scene visible; an even side keeps its optical centre exact. */
    public static int size(int width, int height) {
        int available = Math.max(0, Math.min(width - 20, height - 64));
        int preferred = Math.max(128, (int) Math.round(Math.min(width, height) * .36));
        return Math.min(240, Math.min(available, preferred)) & ~1;
    }
}
