package com.yourname.radaraddon.munition.runtime.net;

/** Deterministic, dependency-free interest and lifecycle ordering rules. */
public final class MunitionSyncPolicy {
    private MunitionSyncPolicy() {}
    /** Zero means outside interest; otherwise the snapshot interval in server ticks. */
    public static int interval(double distanceSquared, boolean owner) {
        if (!Double.isFinite(distanceSquared) || distanceSquared < 0) return 0;
        double range = owner ? 8192.0 : 2048.0;
        if (distanceSquared > range * range) return 0;
        return owner || distanceSquared <= 128.0*128.0 ? 1 : distanceSquared <= 512.0*512.0 ? 2 : 10;
    }
    public static boolean older(long generation, long tick, long oldGeneration, long oldTick) {
        return generation < oldGeneration || (generation == oldGeneration && tick < oldTick);
    }
    public static boolean newer(long generation, long tick, long oldGeneration, long oldTick) {
        return generation > oldGeneration || (generation == oldGeneration && tick > oldTick);
    }
}
