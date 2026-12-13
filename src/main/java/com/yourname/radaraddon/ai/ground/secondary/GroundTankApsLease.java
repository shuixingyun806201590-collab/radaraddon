package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.contraption.weapon.WeaponAddress;
import java.lang.ref.WeakReference;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

/** A two-tick controller claim. Its value never retains the weak-map key or a contraption entity. */
final class GroundTankApsLease {
    final WeakReference<ServerLevel> controller;
    final long ship;
    final WeaponAddress mounted;
    final BlockPos position;
    final Block block;
    long touched;

    GroundTankApsLease(ServerLevel level, long ship, WeaponAddress mounted, BlockPos position, Block block, long now) {
        this.controller = new WeakReference<>(level);
        this.ship = ship;
        this.mounted = mounted;
        this.position = position.immutable();
        this.block = block;
        this.touched = now;
    }
}
