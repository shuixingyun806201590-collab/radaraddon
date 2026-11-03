package com.yourname.radaraddon.bombsight;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** CCIP-1: one pilot's CCIP subscription (server, transient). Top-level class (read in the server tick). */
final class NordenCcipWatch {
    final ResourceKey<Level> dim;
    BlockPos radar, rack;
    long until;
    int cooldown;
    /** Last tick's spawn and point velocity of this rack (the measured step for the HUD's quantisation). */
    @Nullable Vec3 prevSpawn, prevPlat;
    long prevTick = Long.MIN_VALUE;

    NordenCcipWatch(ResourceKey<Level> dim, BlockPos radar, BlockPos rack, long until) {
        this.dim = dim; this.radar = radar; this.rack = rack; this.until = until;
    }
}
