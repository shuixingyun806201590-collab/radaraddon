package com.yourname.radaraddon.campaign.soldier;

import java.util.function.Supplier;

/**
 * SOLDIER-4B3 (B3 3): the point a soldier with no target walks to (hunt). As before for a lost player (its last seen spot, else
 * the town's search cell, refreshed on its tick) - the user's 11-09 "keep moving" stays; after a lost soldier (seenSoldier) only
 * the firing position found for it when it was lost (null: none - stay; the last seen spot is kept for the angle, peeks and the
 * MG's suppression until the peek window ends). Pure Java, top-level.
 */
public final class SoldierChase {
    private SoldierChase() {}

    /**
     * aimOrFallback: a target in sight or the squad falling back - no hunt. lastSeen / firePos / prev: {x, y, z} or null; search:
     * the town's search cell (asked only when needed); refresh: this soldier's tick to ask again.
     */
    public static <T> T hunt(boolean aimOrFallback, boolean seenSoldier, T lastSeen, T firePos, boolean refresh,
                             Supplier<T> search, T prev) {
        if (aimOrFallback) return null;
        if (lastSeen != null) return seenSoldier ? firePos : lastSeen;
        return refresh || prev == null ? search.get() : prev;
    }

    /** The angle may also be held on a lost soldier's last spot without a hunt point (seenSoldier only). */
    public static boolean lastKnown(boolean seenSoldier, boolean hasLastSeen) {
        return seenSoldier && hasLastSeen;
    }

    /** A watch after a soldier contact holds (no patrol); after a player contact it patrols as before (card r2 R5). */
    public static boolean noPatrol(boolean watch, boolean lastContactSoldier) {
        return watch && lastContactSoldier;
    }

    /** A trade (the killer a soldier): this member's offset across the line to the killer's spot, 2 blocks per rank from the middle. */
    public static double offset(int rank, int alive) {
        return (rank - (alive - 1) / 2.0) * 2;
    }
}
