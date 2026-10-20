package com.yourname.radaraddon.client;

/**
 * When an in-flight list entry is dead even though no "gone" notice arrived. A munition the client saw close to the
 * player cannot leave the client's tracking range in a second; if it vanished there, it hit something. One last seen
 * far away may just have flown out of range and is kept (the server's notice or the age limit removes it).
 * Pure: no Minecraft types.
 */
public final class MitlRosterRules {
    /** Well inside vanilla projectile tracking range (64 blocks). */
    public static final double NEAR = 48.0;
    public static final long GRACE_MS = 1000L;

    private MitlRosterRules() {}

    public static boolean vanishedNearby(MitlFlightSlot s, boolean hasPlayer, double px, double py, double pz, long now) {
        if (s == null || !hasPlayer || s.seenMs <= 0L || Double.isNaN(s.seenX)) return false;
        if (now - s.seenMs < GRACE_MS) return false;
        double dx = s.seenX - px, dy = s.seenY - py, dz = s.seenZ - pz;
        return dx * dx + dy * dy + dz * dz <= NEAR * NEAR;
    }
}
