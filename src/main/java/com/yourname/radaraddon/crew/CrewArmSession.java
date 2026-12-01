package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.crew.backend.CrewRackTarget;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import java.util.UUID;

/** One selected weapon's passive receiver and crew operator. Session only, not a saved target. */
final class CrewArmSession {
    final ServerLevel level;
    final long vehicle,epoch;
    final UUID operator;
    final CrewRackTarget mount;
    final Block physical;
    final byte kind;
    final CrewArmHead head=new CrewArmHead();
    CrewOpticalFrame frame;
    long observedAt;
    CrewArmSession(ServerPlayer p,long vehicle,long epoch,CrewRackTarget mount) {
        level=p.serverLevel();operator=p.getUUID();this.vehicle=vehicle;this.epoch=epoch;this.mount=mount;
        physical=mount.state().getBlock();kind=mount.opticalSlot().kind();observedAt=level.getGameTime();
    }
}
