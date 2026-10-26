package com.yourname.radaraddon.ecs2;

import java.util.UUID;

/**
 * One controlled weapon as the planner and the weapon panel see it. {@code key} is the block position
 * (packed) and identifies the weapon for the per-console enable switch.
 *
 * @param ready      rounds that can leave now (0 while cooling / hatch busy)
 * @param loaded     rounds loaded in total
 * @param cooldown   ticks until the next launch (0 = ready)
 * @param inFlight   own rounds in the air
 * @param health     0..100, structure / power / feed state
 * @param minRange   minimum safe range, blocks
 * @param maxRange   maximum range, blocks
 * @param target     what it is shooting at now, or null
 */
public record EcsShooterState(int index, EcsShooterKind kind, long key, String label,
                              double x, double y, double z, int ready, int loaded, int cooldown, int inFlight,
                              int health, boolean enabled, float yawDeg, boolean firing,
                              double minRange, double maxRange, UUID target) {
    public static final int MAX = 32;

    public boolean usable() {
        return enabled && health > 0 && ready > 0 && cooldown <= 0;
    }
}
