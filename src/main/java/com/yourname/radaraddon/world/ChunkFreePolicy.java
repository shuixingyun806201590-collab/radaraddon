package com.yourname.radaraddon.world;

/** Pure policy shared by the runtime and the offline harness. */
public final class ChunkFreePolicy {
    public static final int MAX_ACTIVE = 1024;
    private ChunkFreePolicy() {}
    public static boolean admit(boolean configured, boolean hooks, boolean firstParty, boolean tagged,
                                boolean logical, boolean live, int active) {
        return configured && hooks && firstParty && tagged && !logical && live
                && active >= 0 && active < MAX_ACTIVE;
    }
    public static boolean scope(boolean server, int top, int capacity, boolean ownFree, int freeDepth,
                                int strict, int offThread) {
        return server && top > 0 && top <= capacity && ownFree && freeDepth > 0 && strict == 0 && offThread == 0;
    }
    public static boolean expire(long now, long impactAt) {
        return impactAt != Long.MIN_VALUE && now >= impactAt && now - impactAt >= 2;
    }
    public static boolean contact(boolean loaded, boolean sample, double y, int ceiling) {
        return !loaded && sample && Double.isFinite(y) && y <= ceiling;
    }
}
