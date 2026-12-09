package com.yourname.radaraddon.dhground;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.material.FluidState;

/** Detached same-tick section copies. No Chunk, Level, server, block entity or live biome lookup is retained. */
public final class DhGroundObjectSnapshot implements BlockGetter {
    public final int chunkX, chunkZ, minY, maxY;
    private final PalettedContainer<BlockState>[] sections;
    private final int[] grass, foliage, water;

    DhGroundObjectSnapshot(int chunkX, int chunkZ, int minY, int maxY, PalettedContainer<BlockState>[] sections,
            int[] grass, int[] foliage, int[] water) {
        this.chunkX = chunkX; this.chunkZ = chunkZ; this.minY = minY; this.maxY = maxY;
        this.sections = sections.clone(); this.grass = grass.clone(); this.foliage = foliage.clone(); this.water = water.clone();
    }
    @Override public int getMinBuildHeight() { return minY; }
    @Override public int getHeight() { return maxY - minY; }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public BlockState getBlockState(BlockPos pos) {
        if ((pos.getX() >> 4) != chunkX || (pos.getZ() >> 4) != chunkZ || pos.getY() < minY || pos.getY() >= maxY)
            return Blocks.AIR.defaultBlockState();
        return state(pos.getX() & 15, pos.getY(), pos.getZ() & 15);
    }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    public BlockState state(int x, int y, int z) {
        if (y < minY || y >= maxY) return Blocks.AIR.defaultBlockState();
        PalettedContainer<BlockState> section = sections[Math.floorDiv(y, 16) - Math.floorDiv(minY, 16)];
        return section == null ? Blocks.AIR.defaultBlockState() : section.get(x, y & 15, z);
    }
    public List<BlockState> palette() {
        Map<BlockState, Boolean> found = new IdentityHashMap<>();
        for (PalettedContainer<BlockState> section : sections) if (section != null) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("Retired observed snapshot");
            section.getAll(state -> {
                found.put(state, Boolean.TRUE);
                if (found.size() > 4096) throw new IllegalArgumentException("Object snapshot palette exceeds bound");
            });
        }
        return Collections.unmodifiableList(new ArrayList<>(found.keySet()));
    }
    int tint(int kind, int x, int z, int fallback) {
        int cell = (x >> 2) * 4 + (z >> 2);
        return switch (kind) {
            case DhGroundObjectMaterial.GRASS -> grass[cell];
            case DhGroundObjectMaterial.FOLIAGE -> foliage[cell];
            case DhGroundObjectMaterial.WATER -> water[cell];
            default -> fallback;
        };
    }
}
