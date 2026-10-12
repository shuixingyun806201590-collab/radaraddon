package com.yourname.radaraddon.munition.runtime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.flight.MunitionState;
import com.yourname.radaraddon.flight.FlightCommand;

/** Main-thread observation boundary. Write command.guidance only; never advance or move the entity.
 * Scheduled at 5 Hz, staggered by logical ID, plus immediately after spawn/load.
 */
@FunctionalInterface
public interface MunitionGuidanceAdapter {
    MunitionGuidanceAdapter NONE=(level,entity,state,command)->{};
    void observe(ServerLevel level, Entity entity, MunitionState state, FlightCommand command);
}
