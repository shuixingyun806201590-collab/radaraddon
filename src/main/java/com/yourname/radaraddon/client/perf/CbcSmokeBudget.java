package com.yourname.radaraddon.client.perf;

/**
 * Ten CBC trail samples form one group. Keep a few evenly spaced samples,
 * rotating the phase and sharing the budget across all rounds in the same tick.
 * Each selected sample still uses CBC's original particle, motion and material.
 */
final class CbcSmokeBudget {
    private long tick = Long.MIN_VALUE;
    private int world, limit, sent, demand, divisor, carry;

    // Clamp only the lifetime of newly admitted smoke under sustained load.
    // The luminous projectile, hit particles, velocity and trajectory stay intact.
    static int lifetime(int original,int pressure) {
        if (original<=0 || pressure<=0) return original;
        return Math.min(original,pressure>=3 ? 18 : pressure==2 ? 32 : 60);
    }

    int select(int worldId, long now, int entityId, int group, double distanceSquared, int pressure) {
        if (worldId != world || now != tick) {
            // Last tick's total lets a sustained burst share the cap even when
            // entities are always ticked in the same order. No per-round map.
            int lastDemand = worldId == world && now == tick + 1 ? demand : 0;
            world = worldId;
            tick = now;
            sent = demand = 0;
            limit = pressure >= 3 ? 12 : pressure == 2 ? 20 : pressure == 1 ? 32 : 48;
            divisor = Math.max(limit * 4, lastDemand);
            carry = Math.floorMod(now * 0x9E3779B9L, divisor);
        }

        // Units are quarters of a particle. Prefer the measured path to CBC's
        // two extra groups extrapolated from nextVelocity on a bounce.
        int weight = distanceSquared <= 96 * 96 ? 12 : distanceSquared <= 256 * 256 ? 8
                : distanceSquared <= 512 * 512 ? 4 : 1;
        if (group > 0) weight = Math.max(1, weight / 2);
        demand += weight;
        if (sent >= limit) return 0;
        carry += limit * weight;
        int count = Math.min(limit - sent, carry / divisor);
        carry %= divisor;
        if (count == 0) return 0;
        sent += count;
        int phase = Math.floorMod(entityId * 7L + now * 3L + group, 10);
        int mask = 0;
        for (int i = 0; i < count; i++) mask |= 1 << ((phase + i * 10 / count) % 10);
        return mask;
    }
}
