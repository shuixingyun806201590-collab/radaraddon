package com.yourname.radaraddon.radar;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets an AI ship keep its radar scanning without a nearby player.
 * Power and antenna rules stay where they are. A lease expires, and unloading the ship drops it.
 */
public final class SensorAiLease {

    public static final int TTL_TICKS = 100;

    private static final ConcurrentHashMap<Long, Long> UNTIL = new ConcurrentHashMap<>();

    private SensorAiLease() {}

    public static void grant(long shipId, long gameTime) {
        if (shipId <= 0L) return;
        UNTIL.put(shipId, gameTime + TTL_TICKS);
    }

    public static boolean active(long shipId, long gameTime) {
        Long until = UNTIL.get(shipId);
        if (until == null) return false;
        if (gameTime >= until) {
            UNTIL.remove(shipId, until);
            return false;
        }
        return true;
    }

    public static void release(long shipId) {
        if (shipId > 0L) UNTIL.remove(shipId);
    }
}
