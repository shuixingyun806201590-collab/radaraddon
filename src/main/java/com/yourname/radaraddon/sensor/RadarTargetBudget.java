package com.yourname.radaraddon.sensor;

/** Stateless, receiver/time-rotated work order; repeated queries at one tick remain identical. */
public final class RadarTargetBudget {
    private RadarTargetBudget() {}

    public static int first(RadarQuery q, int count) {
        if (q == null || count <= 1 || q.targetBudget <= 0 || q.targetBudget >= count) return 0;
        long receiver = q.measurementKey != 0L ? q.measurementKey : q.ownId;
        long h = receiver ^ q.dimKey ^ (q.worldTick * 0x9E3779B97F4A7C15L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (int) Math.floorMod(h, (long) count);
    }
}
