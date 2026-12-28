package com.yourname.radaraddon.guidance;

import net.minecraft.world.phys.Vec3;

/** One of at most 16 previously visible bearings. No position updates while silent. */
final class ArmBearing {
    Vec3 dir;
    int kind;
    long observed, silentUntil;

    void see(Vec3 unit, int type, long now) {
        dir = unit;
        kind = type;
        observed = now;
        silentUntil = 0;
    }
}
