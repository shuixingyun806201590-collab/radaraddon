package com.yourname.radaraddon.eo;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** One main-thread launch transaction. Never locate the result by proximity. */
final class OpticalLaunchScope {
    final ServerLevel level;
    final BlockPos rack;
    final WeaponLaunchContext context;
    Entity spawned;
    OpticalLaunchScope(ServerLevel level, BlockPos rack, WeaponLaunchContext context) {
        this.level = level; this.rack = rack.immutable(); this.context = context;
    }
}
