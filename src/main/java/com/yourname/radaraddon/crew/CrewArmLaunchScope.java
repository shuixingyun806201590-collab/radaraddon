package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Stack-local launch intent; pending native rounds retain a value copy, never this mutable session. */
final class CrewArmLaunchScope {
    final ServerLevel level;
    final BlockPos source;
    final long vehicle,seenAt;
    final CrewArmContact contact;
    final Vec3 axis;
    java.util.UUID body;
    Entity admitted;
    CrewArmLaunchScope(CrewArmSession s){level=s.level;source=s.mount.position();vehicle=s.vehicle;seenAt=s.head.seenAt();contact=s.head.selected();axis=s.frame.forward();}
}
