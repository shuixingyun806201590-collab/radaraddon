package com.yourname.radaraddon.ordnance;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Later cluster batch only. A child needs a new logical id, the parent velocity is added once,
 * and the parent is marked terminated before the child spawns. This HE/AP batch does not call it.
 */
public final class OrdinanceSubmunitionHook {
    private OrdinanceSubmunitionHook() {}

    public static boolean enabled() {
        return false;
    }

    public static void spawn(ServerLevel level, UUID parent, Vec3 position, Vec3 parentVelocityBlocksPerSecond) {
        throw new IllegalStateException("cluster submunitions are not in the HE/AP batch");
    }
}
