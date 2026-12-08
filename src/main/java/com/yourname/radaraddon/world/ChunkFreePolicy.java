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
    public static boolean retryHull(String status, int attempts, long born, long now) {
        if (attempts >= 3 || now < born || now - born > 10) return false;
        return switch (status) {
            case "expired", "queue-full", "target-absent", "incomplete", "no-active-driver" -> true;
            default -> false;
        };
    }
    public static boolean contact(boolean loaded, boolean sample, double y, int ceiling) {
        return !loaded && sample && Double.isFinite(y) && y <= ceiling;
    }
    /** World blocks cannot exist above maxBuildHeight. Hull rays are a separate, unconditional path. */
    public static boolean needsGroundSamples(double previousY, double currentY, double velocityY,
                                              int maxBuildHeight, boolean pending) {
        if (pending || !Double.isFinite(previousY) || !Double.isFinite(currentY) || !Double.isFinite(velocityY)) return true;
        // Keep a one-second descent lead plus a block of margin; never discard old unresolved segments.
        double limit = (double) maxBuildHeight + 1;
        return Math.min(previousY, currentY) <= limit
                || currentY + Math.min(0, velocityY) * 20 <= limit;
    }
}
