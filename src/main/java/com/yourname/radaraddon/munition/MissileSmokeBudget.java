package com.yourname.radaraddon.munition;

import java.util.HashMap;
import java.util.Map;

/**
 * Bounded cosmetic smoke admission. No Minecraft/client types: common procedures may
 * call this after their client-side guard without loading client classes on a server.
 * Reservations expire at the supplied maximum particle lifetime; this is a conservative
 * upper bound, not a count read back from the particle engine. No flight state is touched.
 */
public final class MissileSmokeBudget {
    public static final int NEWSMOKE2_LIFETIME = 134;
    public static final int MAX_PER_TICK = 256;
    public static final int MAX_RESERVED_ALIVE = 4096;
    public static final double VIEW_BLOCKS = 5000.0;
    private static final int WINDOW = 256;
    private static final int MAX_EMITTERS = 4096;
    private static final java.util.UUID[] PLUMES = new java.util.UUID[MAX_EMITTERS];
    private static int plumes;
    private static final Map<Object, MissileSmokeEmitterState> EMITTERS = new HashMap<>();
    private static final int[] EXPIRING = new int[512]; // Bread large explosions live up to 359 ticks
    private static Object world;
    private static long lastTick = Long.MIN_VALUE;
    private static int generated, reservedAlive;
    private static boolean hasCamera;
    private static double cameraX, cameraY, cameraZ;

    private MissileSmokeBudget() {}

    public static void clear() {
        world = null;
        lastTick = Long.MIN_VALUE;
        generated = reservedAlive = 0;
        clearPlumes();
        hasCamera = false;
        EMITTERS.clear();
        java.util.Arrays.fill(EXPIRING, 0);
    }

    /** Called by the client tick subscriber, including when the player changes worlds. */
    public static void setCamera(Object level, double x, double y, double z) {
        if (level != world) {
            clear();
            world = level;
        }
        hasCamera = level != null && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
        cameraX = x;
        cameraY = y;
        cameraZ = z;
    }

    private static void clearPlumes() {
        if (plumes == 0) return;
        java.util.Arrays.fill(PLUMES, null);
        plumes = 0;
    }

    /** A proxy, a camera and a live entity may describe the same exhaust in one tick. */
    public static boolean beginPlume(Object level, long tick, java.util.UUID id) {
        if (level == null || id == null) return false;
        advance(level, tick);
        if (plumes >= PLUMES.length) return false;
        int slot = Math.floorMod(id.hashCode(), PLUMES.length);
        while (PLUMES[slot] != null) {
            if (id.equals(PLUMES[slot])) return false;
            if (++slot == PLUMES.length) slot = 0;
        }
        PLUMES[slot] = id;
        plumes++;
        return true;
    }

    /** Unknown or stale camera state uses full near-field quality. */
    public static double cameraDistanceSquared(Object level, double x, double y, double z) {
        if (!hasCamera || level != world) return 0;
        double dx = x - cameraX, dy = y - cameraY, dz = z - cameraZ;
        return dx * dx + dy * dy + dz * dz;
    }

    public static boolean tryReserve(Object level, long tick, int emitterId,
                                     double x, double y, double z, int count, int lifetime) {
        return reserve(level, tick, emitterId, emitterId, x, y, z, count, lifetime);
    }

    /** Stable logical emitter identity, in a different namespace from vanilla entity IDs. */
    public static boolean tryReserve(Object level, long tick, java.util.UUID emitterId,
                                     double x, double y, double z, int count, int lifetime) {
        return emitterId != null && reserve(level, tick, emitterId, emitterId.hashCode(), x, y, z, count, lifetime);
    }

    private static boolean reserve(Object level, long tick, Object emitterId, int phase,
                                     double x, double y, double z, int count, int lifetime) {
        if (level == null || count <= 0 || lifetime <= 0 || lifetime >= WINDOW
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return false;
        advance(level, tick);
        double distanceSq = cameraDistanceSquared(level, x, y, z);
        if (distanceSq > VIEW_BLOCKS * VIEW_BLOCKS) {
            // #region agent log
            dbgSmoke(false, distanceSq);
            // #endregion
            return false;
        }
        int interval = distanceSq > 800.0 * 800.0 ? 6 : distanceSq > 256.0 * 256.0 ? 4
                : distanceSq > 96.0 * 96.0 ? 2 : 1;
        if (Math.floorMod(tick + phase, interval) != 0) return false;
        MissileSmokeEmitterState state = EMITTERS.get(emitterId);
        if (state != null) {
            long age = tick - state.lastTick;
            if (age <= 0) return false;
            double sx = x - state.x, sy = y - state.y, sz = z - state.z;
            double spacing = interval == 6 ? 10.0 : interval == 4 ? 6.0 : interval == 2 ? 3.0 : 1.0;
            if (age < interval * 3L && sx * sx + sy * sy + sz * sz < spacing * spacing) return false;
        }
        if (count > MAX_PER_TICK - generated || count > MAX_RESERVED_ALIVE - reservedAlive) return false;
        if (state == null) {
            if (EMITTERS.size() >= MAX_EMITTERS) return false;
            state = new MissileSmokeEmitterState();
            EMITTERS.put(emitterId, state);
        }
        state.lastTick = tick;
        state.x = x;
        state.y = y;
        state.z = z;
        generated += count;
        reservedAlive += count;
        EXPIRING[Math.floorMod(tick + lifetime, EXPIRING.length)] += count;
        // #region agent log
        if (distanceSq > 400.0 * 400.0) {
            dbgSmoke(true, distanceSq);
        }
        // #endregion
        return true;
    }

    private static long lastSmokeLog;

    private static void dbgSmoke(boolean ok, double distanceSq) {
        long now = System.currentTimeMillis();
        if (now - lastSmokeLog < 1500L) {
            return;
        }
        lastSmokeLog = now;
        com.yourname.radaraddon.deadlystrike.FoxGuideLog.emit("H2", "MissileSmokeBudget.reserve",
                ok ? "ok" : "cull",
                "{\"ok\":" + ok + ",\"dist\":" + (int) Math.sqrt(Math.max(0.0, distanceSq)) + "}");
    }

    private static void advance(Object level, long tick) {
        if (level != world || (lastTick != Long.MIN_VALUE && tick < lastTick)) {
            clear();
            world = level;
        }
        if (tick == lastTick) return;
        clearPlumes();
        if (lastTick == Long.MIN_VALUE || tick - lastTick >= EXPIRING.length) {
            java.util.Arrays.fill(EXPIRING, 0);
            reservedAlive = 0;
            EMITTERS.clear();
        } else {
            for (long t = lastTick + 1; t <= tick; t++) {
                int slot = Math.floorMod(t, EXPIRING.length);
                reservedAlive -= EXPIRING[slot];
                EXPIRING[slot] = 0;
            }
        }
        if (tick % 20 == 0) EMITTERS.entrySet().removeIf(e -> tick - e.getValue().lastTick >= WINDOW);
        lastTick = tick;
        generated = 0;
    }

    /** Single-shot events share the trail quotas but have no periodic emitter phase. */
    public static boolean reserveBurst(Object level, long tick, int count, int lifetime) {
        if (level == null || count <= 0 || lifetime <= 0 || lifetime >= EXPIRING.length) return false;
        advance(level, tick);
        if (count > MAX_PER_TICK - generated || count > MAX_RESERVED_ALIVE - reservedAlive) return false;
        generated += count;
        reservedAlive += count;
        EXPIRING[Math.floorMod(tick + lifetime, EXPIRING.length)] += count;
        return true;
    }

    public static int reservedAlive() { return reservedAlive; }
    public static int generatedThisTick() { return generated; }
}
