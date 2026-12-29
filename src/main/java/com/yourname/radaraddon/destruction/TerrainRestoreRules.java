package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.worldgen.continent.TerraceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;

import java.util.Set;

/** Explicit natural palette. No ores, crops, chests, loot tables, machinery, ship parts or arbitrary BE data. */
final class TerrainRestoreRules {
    static final int IGNORE = -1, GROUND = 0, WATER = 1, PLANT = 2, SENSOR = 3;
    private static final Set<Block> SOILS = Set.of(
            Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.PODZOL, Blocks.MYCELIUM,
            Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.CLAY, Blocks.MUD, Blocks.MOSS_BLOCK,
            Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.GRANITE, Blocks.DIORITE, Blocks.ANDESITE,
            Blocks.CALCITE, Blocks.DRIPSTONE_BLOCK, Blocks.SANDSTONE, Blocks.RED_SANDSTONE,
            Blocks.SNOW_BLOCK, Blocks.ICE, Blocks.PACKED_ICE, Blocks.TERRACOTTA);
    private static final Set<Block> PLANTS = Set.of(
            Blocks.GRASS, Blocks.FERN, Blocks.MOSS_CARPET, Blocks.SNOW, Blocks.SEAGRASS,
            Blocks.RED_MUSHROOM, Blocks.BROWN_MUSHROOM, Blocks.DANDELION, Blocks.POPPY, Blocks.BLUE_ORCHID,
            Blocks.ALLIUM, Blocks.AZURE_BLUET, Blocks.RED_TULIP, Blocks.ORANGE_TULIP, Blocks.WHITE_TULIP,
            Blocks.PINK_TULIP, Blocks.OXEYE_DAISY, Blocks.CORNFLOWER, Blocks.LILY_OF_THE_VALLEY);

    private TerrainRestoreRules() {}

    static int phase(BlockState state) {
        if (state.hasBlockEntity()) {
            // A natural dormant sensor may be created afresh. Never copy a vibration listener or retained inventory.
            return state.is(Blocks.SCULK_SENSOR)
                    && state.getValue(BlockStateProperties.SCULK_SENSOR_PHASE) == SculkSensorPhase.INACTIVE
                    && state.getValue(BlockStateProperties.POWER) == 0 ? SENSOR : IGNORE;
        }
        Block b = state.getBlock();
        if (b instanceof TerraceBlock || SOILS.contains(b)) return GROUND;
        if (b == Blocks.WATER && state.getFluidState().isSource()) return WATER;
        if (PLANTS.contains(b)) return PLANT;
        return IGNORE;
    }

    static boolean loose(BlockState s) {
        return s.getBlock() instanceof FallingBlock ||
                s.getBlock() instanceof TerraceBlock t && t.material() instanceof FallingBlock;
    }

    static boolean replaceable(BlockState current, BlockState want) {
        if (current == want || current.hasBlockEntity()) return false;
        // Waterlogged furniture is occupied. Do not create lava, overwrite lava, or flood a new construction.
        if (current.is(Blocks.WATER)) return !want.getFluidState().isEmpty() ||
                phase(want) == GROUND || !current.getFluidState().isSource();
        return current.isAir() || current.is(Blocks.FIRE) || current.is(Blocks.SOUL_FIRE);
    }
}
