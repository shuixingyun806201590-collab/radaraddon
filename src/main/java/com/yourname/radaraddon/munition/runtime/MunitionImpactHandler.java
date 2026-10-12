package com.yourname.radaraddon.munition.runtime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Called once by the authority, after local readiness; target may be null. */
@FunctionalInterface
public interface MunitionImpactHandler {
    void commit(ServerLevel level, Entity representation, Vec3 location, Entity target);
}
