package com.yourname.radaraddon.cannon.seat;

/** One pending edge per hull. All guns sample it before the level's END phase retires it. */
final class SeatTrigger {
    static final int HEARTBEAT = 10;
    private static final int TIMEOUT = 2 * HEARTBEAT + 2;
    private boolean held, pending;
    private int renewed;

    void input(SeatTriggerPacket packet, int now) {
        if (packet.cancel()) {
            held = pending = false;
            return;
        }
        if (!packet.triggerDown()) {
            held = false;
            return;
        }
        if (!held) pending = true;
        held = true;
        renewed = now;
    }

    boolean active(int now) {
        return (held || pending) && now - renewed >= 0 && now - renewed < TIMEOUT;
    }

    void afterGuns() { pending = false; }
}
