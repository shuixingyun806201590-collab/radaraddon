package com.yourname.radaraddon.observer;

import java.util.UUID;

/**
 * One munition or decoy in a replay feed (OBS-05): its UUID (the entity's own, so a round the client also sees merges with it), a kind
 * (entity type id, or radaraddon:decoy_flare / decoy_chaff / decoy_both for the entity-less countermeasure clouds), world position and
 * velocity (blocks per second). Top-level record (network field type).
 */
public record ObserverFeedShot(UUID id, String kind, double x, double y, double z, float vx, float vy, float vz) {
    public static final int MAX_KIND = 128;
    public static final String DECOY_PREFIX = "radaraddon:decoy_";

    public boolean valid() {
        return id != null && kind != null && !kind.isEmpty() && kind.length() <= MAX_KIND && ObserverTarget.finite(x, y, z)
                && Math.abs(x) < ObserverFeedShip.MAX_COORD && Math.abs(y) < ObserverFeedShip.MAX_COORD && Math.abs(z) < ObserverFeedShip.MAX_COORD
                && Float.isFinite(vx) && Float.isFinite(vy) && Float.isFinite(vz);
    }

    public static boolean decoy(String kind) {
        return kind != null && kind.startsWith(DECOY_PREFIX);
    }
}
