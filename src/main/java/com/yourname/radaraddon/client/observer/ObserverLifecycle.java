package com.yourname.radaraddon.client.observer;

/** Serializes START/STOP on one ordered connection; camera cleanup must not release the STOP barrier. */
public final class ObserverLifecycle {
    public static final int IGNORE = 0, ACCEPT = 1, SEND_STOP = 2;
    private boolean pending, active, awaitingStopAck;

    public boolean awaitingStopAck() { return awaitingStopAck; }

    public boolean start() {
        if (pending || active || awaitingStopAck) return false;
        pending = true;
        return true;
    }

    /** Returns true exactly once per cancellation, even if Escape/timeout are both delivered. */
    public boolean stop() {
        if (awaitingStopAck || (!pending && !active)) return false;
        pending = active = false;
        awaitingStopAck = true;
        return true;
    }

    public int activeReply() {
        if (awaitingStopAck) return IGNORE;
        if (!pending && !active) {
            awaitingStopAck = true;
            return SEND_STOP;
        }
        pending = false;
        active = true;
        return ACCEPT;
    }

    /** A rejection/target loss is not the acknowledgement of the STOP that follows it. */
    public boolean inactiveReply(boolean stopAck) {
        if (awaitingStopAck != stopAck) return false;
        pending = active = awaitingStopAck = false;
        return true;
    }

    public void disconnected() { pending = active = awaitingStopAck = false; }
}
