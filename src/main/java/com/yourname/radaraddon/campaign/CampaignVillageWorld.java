package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Loaded-world boundary for resumable native-DH planning; the original near planner keeps its own entry. */
interface CampaignVillageWorld {
    boolean ready(int minX, int minZ, int maxX, int maxZ);
    int surface(int x, int z);
    BlockState state(BlockPos pos);
    boolean blockEntity(BlockPos pos);
    boolean road(int x, int z);
    int builtRoad(int x, int z);
    boolean forbidden(int x, int z);
    boolean protectedColumn(int x, int z);
    boolean replaceable(BlockPos pos, BlockState state);
    BlockState ownedPath(BlockPos pos);
    int maxHeight();
}
