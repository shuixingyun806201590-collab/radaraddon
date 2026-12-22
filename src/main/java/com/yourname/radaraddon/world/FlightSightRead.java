package com.yourname.radaraddon.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

/** Only the optional campaign visual check. VS also samples transformed
 * coordinates that are not in the world-space DDA. Never publish a sighting
 * if any of its required columns was missing. Server-thread access only. */
public final class FlightSightRead {
    private static ServerLevel reading;
    private static boolean missed;

    private FlightSightRead() {}

    public static boolean clear(ServerLevel level, ClipContext ray) {
        if (!level.getServer().isSameThread() || reading != null) return false;
        reading = level;
        missed = false;
        try {
            return level.clip(ray).getType() == HitResult.Type.MISS && !missed;
        } finally {
            reading = null;
            if (missed) FlightWorkPressure.deferredSight();
            missed = false;
        }
    }

    public static boolean active(Object level) { return reading != null && reading == level; }
    public static void missing() { missed = true; }
}
