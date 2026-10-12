package com.yourname.radaraddon.munition.runtime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Main-thread event commit after local preparation. No movement/physics/independent detonation. */
@FunctionalInterface
public interface MunitionContactHandler {
    MunitionContactHandler DETONATE=(level,entity,contact,state)->MunitionContactDecision.DETONATE;
    MunitionContactDecision commit(ServerLevel level,Entity representation,MunitionContact contact,MunitionContactState state);
}
