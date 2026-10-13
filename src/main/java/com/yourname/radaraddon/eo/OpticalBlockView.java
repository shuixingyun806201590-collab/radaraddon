package com.yourname.radaraddon.eo;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** Shapes may inspect neighbours through this view, never through Level.getBlockState. */
final class OpticalBlockView implements BlockGetter {
    private final Level level;
    private final boolean savedAllowed;
    boolean incomplete;
    OpticalBlockView(Level level, boolean savedAllowed) { this.level = level; this.savedAllowed = savedAllowed; }
    BlockState state(BlockPos pos) {
        if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight()) return Blocks.AIR.defaultBlockState();
        BlockState state;
        if (level instanceof ServerLevel sl && savedAllowed) state = OpticalTerrainCache.state(sl, pos);
        else {
            var c = level instanceof ServerLevel sl ? sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) : null;
            state = c == null ? null : c.getBlockState(pos);
        }
        if (state == null) incomplete = true;
        return state;
    }
    @Override public BlockState getBlockState(BlockPos pos) {
        BlockState state = state(pos); return state == null ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public int getHeight() { return level.getHeight(); }
    @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
}
