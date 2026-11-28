package com.yourname.radaraddon.client;

/**
 * Client estimate of server time for snapshot interpolation (user 10-21: rounds twitch when the server drops TPS).
 * Advances by the measured server tick rate per client tick instead of a fixed 1.0, and pulls toward each newest
 * snapshot gradually. A large forward gap can resync; late samples never rewind presentation. Pure logic, no Minecraft types.
 */
final class ServerClock {
    static final double RESYNC = 8.0, RATE_FOLLOW = 0.2, PULL = 0.1, MIN_RATE = 0.05, MAX_RATE = 1.5;
    double rate = 1.0, time, pull, lastTick;
    private double frameStep = 1.0;
    long lastNow;
    boolean set;

    void reset() { set = false; rate = frameStep = 1.0; pull = 0.0; }

    /** A newer snapshot for server tick {@code serverTick} arrived at client tick {@code clientNow}. */
    void observe(long serverTick, long clientNow) {
        if (!set) { time = lastTick = serverTick; lastNow = clientNow; pull = 0.0; set = true; return; }
        if (clientNow > lastNow) {
            double sample = (serverTick - lastTick) / (double) (clientNow - lastNow);
            rate += (Math.max(MIN_RATE, Math.min(MAX_RATE, sample)) - rate) * RATE_FOLLOW;
            lastTick = serverTick; lastNow = clientNow;
        }
        double err = serverTick - time;
        if (err > RESYNC) { time = serverTick; pull = 0.0; } else pull = err;
    }

    /** Once per client tick. */
    void advance() {
        if (!set) return;
        // Finish the exact step that the previous frame was interpolating.
        time += frameStep;
        double correction = Math.max(-rate * .5, Math.min(rate, pull * PULL));
        frameStep = rate + correction;
        pull -= correction;
    }

    double at(float partialTick) { return time + partialTick * frameStep; }
}
