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
    private long frameAt = Long.MIN_VALUE;
    private double frameTime;

    void reset() { set = false; rate = frameStep = 1.0; pull = 0.0; frameAt = Long.MIN_VALUE; }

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

    /** Present distant models between frames even when several game ticks arrive together. */
    double present(float partial, long now, boolean paused) {
        double target = at(partial);
        if (frameAt == Long.MIN_VALUE) frameTime = target;
        else if (!paused) {
            double elapsed = Math.max(0, (now - frameAt) * 1e-9);
            if (elapsed > 1.0) frameTime = Math.max(frameTime, target);
            else {
                double step = elapsed * 20 * rate;
                double predicted = frameTime + step;
                double phase = (target - predicted) * -Math.expm1(-elapsed / .12);
                frameTime = predicted + Math.max(-step * .5, Math.min(step * .5, phase));
            }
        }
        frameAt = now;
        return frameTime;
    }
}
