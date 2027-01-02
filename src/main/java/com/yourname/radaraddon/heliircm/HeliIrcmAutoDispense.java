package com.yourname.radaraddon.heliircm;

import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Only a live guidance sample can eject a flare. The level tick only expires old state. */
public final class HeliIrcmAutoDispense {
    static final int DISPENSE_INTERVAL_TICKS = 6;
    static final int SHIP_MIN_INTERVAL_TICKS = 4;
    static final int STALE_TICKS = 10;
    private static final double RECEDE_MARGIN = 8.0;
    private static final Map<ServerLevel, HeliIrcmAutoDispense> LEVELS = new IdentityHashMap<>();

    private final Map<UUID, Map<Long, HeliIrcmTrack>> missiles = new HashMap<>();
    private final Map<Long, Long> lastShipDispense = new HashMap<>();

    private HeliIrcmAutoDispense() {}

    // All positions and velocities are world-space blocks and blocks/tick. Only the kick is ship-local.
    static synchronized void sample(ServerLevel level, long tick, long shipId, Object ship, UUID missileId,
                                    Vec3 missilePos, Vec3 missileVel, Vec3 ejectOrigin, Vec3 localKick) {
        HeliIrcmAutoDispense state = LEVELS.get(level);
        // A gap between wing sectors must not hide the closest approach or reset a passed missile.
        if (ejectOrigin == null && (state == null || state.track(missileId, shipId) == null)) return;
        Vec3 center = VsPhysics.worldPos(ship);
        Vec3 shipVel = VsPhysics.linearVelocity(ship).scale(.05);
        if (!HeliIrcmService.finite(center) || !HeliIrcmService.finite(shipVel)) return;
        if (state == null) {
            state = new HeliIrcmAutoDispense();
            LEVELS.put(level, state);
        }
        Map<Long, HeliIrcmTrack> targets = state.missiles.computeIfAbsent(missileId, id -> new HashMap<>());
        HeliIrcmTrack track = targets.computeIfAbsent(shipId, id -> new HeliIrcmTrack());
        if (track.lastSeenTick != tick) {
            track.lastSeenTick = tick;
            track.samples++;
            Vec3 r = missilePos.subtract(center);
            double dist = Math.sqrt(r.lengthSqr());
            track.minDist = Math.min(track.minDist, dist);
            if (track.samples >= 2 && hasReceded(track.minDist, dist, r, missileVel.subtract(shipVel))) track.passed = true;
        }
        if (track.passed || ejectOrigin == null) return;
        if (track.lastDispenseTick != Long.MIN_VALUE && tick - track.lastDispenseTick < DISPENSE_INTERVAL_TICKS) return;
        Long lastShip = state.lastShipDispense.get(shipId);
        if (lastShip != null && tick - lastShip < SHIP_MIN_INTERVAL_TICKS) return;

        Vec3 kick = VsPhysics.directionToWorld(ship, localKick, false);
        if (!HeliIrcmService.finite(kick) || kick.lengthSqr() < 1.0e-12) return;
        Vec3 velocity = shipVel.add(DecoyCloudIndex.shootVel(level, kick, 1.2f, 0f));
        if (DecoyCloudIndex.spawn(level, ejectOrigin, velocity, CountermeasureCloud.TYPE_FLARE, shipId) != null) {
            track.lastDispenseTick = tick;
            state.lastShipDispense.put(shipId, tick);
        }
    }

    private HeliIrcmTrack track(UUID missileId, long shipId) {
        Map<Long, HeliIrcmTrack> targets = missiles.get(missileId);
        return targets == null ? null : targets.get(shipId);
    }

    public static synchronized void release(ServerLevel level, long targetShipId, UUID missileId) {
        HeliIrcmAutoDispense state = LEVELS.get(level);
        if (state == null) return;
        Map<Long, HeliIrcmTrack> targets = state.missiles.get(missileId);
        if (targets == null) return;
        targets.remove(targetShipId);
        if (targets.isEmpty()) state.missiles.remove(missileId);
    }

    /** Terminal removal can follow a target switch. Keep the ship cooldown for other missiles. */
    public static synchronized void release(ServerLevel level, UUID missileId) {
        HeliIrcmAutoDispense state = LEVELS.get(level);
        if (state != null) state.missiles.remove(missileId);
    }

    static synchronized boolean tracked(ServerLevel level, UUID missileId) {
        HeliIrcmAutoDispense state = LEVELS.get(level);
        return state != null && state.missiles.containsKey(missileId);
    }

    static synchronized void expire(ServerLevel level) {
        HeliIrcmAutoDispense state = LEVELS.get(level);
        if (state == null) return;
        long now = level.getGameTime();
        state.missiles.values().removeIf(targets -> {
            targets.values().removeIf(track -> now - track.lastSeenTick >= STALE_TICKS);
            return targets.isEmpty();
        });
        state.lastShipDispense.values().removeIf(last -> now - last >= SHIP_MIN_INTERVAL_TICKS);
        if (state.missiles.isEmpty() && state.lastShipDispense.isEmpty()) LEVELS.remove(level);
    }

    static boolean hasReceded(double minDist, double dist, Vec3 r, Vec3 relVel) {
        return dist > minDist + RECEDE_MARGIN && r.dot(relVel) > 0;
    }

    static synchronized void clear(ServerLevel level) { LEVELS.remove(level); }
    public static synchronized void clearAll() { LEVELS.clear(); }
}

final class HeliIrcmTrack {
    int samples;
    double minDist = Double.POSITIVE_INFINITY;
    long lastSeenTick = Long.MIN_VALUE;
    long lastDispenseTick = Long.MIN_VALUE;
    boolean passed;
}
