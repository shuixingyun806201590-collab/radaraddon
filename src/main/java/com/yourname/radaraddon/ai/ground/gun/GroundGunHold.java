package com.yourname.radaraddon.ai.ground.gun;

import java.util.HashMap;
import java.util.Map;

/**
 * CREW-P3 (user 11-18 Q9): a player sitting in the gunner's seat of an AI tank takes the gun - one writer per gun. While a ship id
 * is held here the AI side writes nothing to that gun: {@link GroundGunnery} neither lays nor reloads nor fires, the AI's {@link
 * GroundTurretMount} skips its per-tick mount drive, the tactical layer's coax stays quiet. A lease: the crew renews it every tick
 * it holds the gun ({@link #hold}); released explicitly ({@link #release}) or not renewed for {@link #LEASE_TICKS}, the AI lays
 * again from the gun's own pose. Pure (no MC types: the GV-3 bench compiles it with GroundGunnery). Server thread. Top-level.
 */
public final class GroundGunHold {
    /** Not renewed this long → the AI has the gun back (a crew session that vanished without releasing). */
    public static final long LEASE_TICKS = 40;
    private static final Map<Long, Long> HELD = new HashMap<>();

    private GroundGunHold() {}

    /** The crew holds this ship's gun at game tick {@code now} (renewed every tick it does). */
    public static void hold(long shipId, long now) {
        HELD.put(shipId, now);
    }

    public static void release(long shipId) {
        HELD.remove(shipId);
    }

    /** Held and renewed within {@link #LEASE_TICKS}; a stamp from the future (another world's clock) does not count. */
    public static boolean held(long shipId, long now) {
        Long at = HELD.get(shipId);
        if (at == null) return false;
        long age = now - at;
        return age >= 0 && age <= LEASE_TICKS;
    }

    public static void clear() {
        HELD.clear();
    }
}
