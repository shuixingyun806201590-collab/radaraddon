package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Ground recognition for the legacy repair feature. A solid leaf/roof is not geological ground. */
public final class ContinentNaturalSurface {
    public static final int NO_GROUND = Integer.MIN_VALUE;

    private ContinentNaturalSurface() {}

    public static boolean ground(BlockState state) {
        if (!state.getFluidState().isEmpty()) return false;
        return state.getBlock() instanceof TerraceBlock || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.DIRT)
                || state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.GRANITE)
                || state.is(Blocks.DIORITE) || state.is(Blocks.ANDESITE) || state.is(Blocks.TUFF)
                || state.is(Blocks.CALCITE) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT)
                || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.PODZOL)
                || state.is(Blocks.MYCELIUM) || state.is(Blocks.MUD) || state.is(Blocks.CLAY)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND)
                || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE)
                || state.is(Blocks.TERRACOTTA) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.MOSS_BLOCK);
    }

    /**
     * Ignore a canopy and plants; stop at fluids or manufactured/unknown solids. In particular a log or a roof is never
     * accepted as the top of a fill column. The supplied heightmap is only a scan bound, never a ground authority.
     */
    public static int top(BlockGetter level, int x, int z, int from, int minY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = from; y >= minY; y--) {
            BlockState state = level.getBlockState(pos.set(x, y, z));
            if (ground(state)) return y;
            if (state.isAir() || state.getBlock() instanceof LeavesBlock || state.getBlock() instanceof BushBlock
                    || state.is(Blocks.SNOW) || state.is(Blocks.VINE)) continue;
            return NO_GROUND;
        }
        return NO_GROUND;
    }
}
