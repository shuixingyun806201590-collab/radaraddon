package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Block palette per biome and op kind (RD-1). Styles: DIRT (plains, forest, swamp), GRAVEL (taiga, mountains, snowy), STONE
 * (badlands, savanna, jungle approaches — stone brick with mossy/cracked wear), SAND (desert, beach). Edge columns and a
 * deterministic hash give the worn, patchy look of a used track instead of a uniform strip. Bridges are stone brick everywhere.
 */
final class CampaignRoadStyle {
    static final int DIRT = 0, GRAVEL = 1, STONE = 2, SAND = 3;

    private CampaignRoadStyle() {}

    static int style(ServerLevel l, int x, int y, int z) {
        Holder<Biome> b = l.getBiome(new BlockPos(x, y, z));
        if (b.is(BiomeTags.IS_BEACH) || b.is(net.minecraftforge.common.Tags.Biomes.IS_DESERT) || b.is(net.minecraftforge.common.Tags.Biomes.IS_SANDY)) return SAND;
        if (b.is(BiomeTags.IS_BADLANDS) || b.is(BiomeTags.IS_SAVANNA) || b.is(BiomeTags.IS_JUNGLE)) return STONE;
        if (b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL) || b.is(net.minecraftforge.common.Tags.Biomes.IS_SNOWY) || b.is(net.minecraftforge.common.Tags.Biomes.IS_COLD)) return GRAVEL;
        var key = b.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (key.contains("desert") || key.contains("dune")) return SAND;
        if (key.contains("snow") || key.contains("frozen") || key.contains("peak") || key.contains("stony")) return GRAVEL;
        return DIRT;
    }

    static int hash(int x, int y, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xBF58476D1CE4E5B9L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31; h *= 0x7FB5D329728EA185L; h ^= h >>> 27;
        return (int) (h & 0x7fffffff);
    }

    static BlockState block(int style, int op, int x, int y, int z) {
        int r = hash(x, y, z) % 100;
        switch (op) {
            case RoadKind.OP_CLEAR: return Blocks.AIR.defaultBlockState();
            case RoadKind.OP_DECK: return (r < 12 ? Blocks.CRACKED_STONE_BRICKS : r < 20 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
            case RoadKind.OP_RAIL: return Blocks.STONE_BRICK_WALL.defaultBlockState();
            case RoadKind.OP_PIER: return (r < 30 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
            case RoadKind.OP_WALL: return (r < 35 ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState();
            case RoadKind.OP_DRAIN: return Blocks.GRAVEL.defaultBlockState();
            default: break;
        }
        return switch (style) {
            case SAND -> switch (op) {
                case RoadKind.OP_SURFACE -> (r < 70 ? Blocks.SMOOTH_SANDSTONE : r < 90 ? Blocks.SANDSTONE : Blocks.CUT_SANDSTONE).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (r < 50 ? Blocks.SANDSTONE : Blocks.SAND).defaultBlockState();
                case RoadKind.OP_SHOULDER -> Blocks.SAND.defaultBlockState();
                default -> Blocks.SANDSTONE.defaultBlockState();
            };
            case STONE -> switch (op) {
                case RoadKind.OP_SURFACE -> (r < 60 ? Blocks.STONE_BRICKS : r < 80 ? Blocks.CRACKED_STONE_BRICKS : r < 92 ? Blocks.MOSSY_STONE_BRICKS : Blocks.COBBLESTONE).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (r < 50 ? Blocks.COBBLESTONE : r < 75 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (r < 60 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState();
                default -> Blocks.COBBLESTONE.defaultBlockState();
            };
            case GRAVEL -> switch (op) {
                case RoadKind.OP_SURFACE -> (r < 55 ? Blocks.GRAVEL : r < 80 ? Blocks.COBBLESTONE : r < 92 ? Blocks.ANDESITE : Blocks.STONE).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (r < 50 ? Blocks.GRAVEL : r < 80 ? Blocks.COARSE_DIRT : Blocks.COBBLESTONE).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (r < 60 ? Blocks.COARSE_DIRT : Blocks.GRAVEL).defaultBlockState();
                default -> Blocks.COBBLESTONE.defaultBlockState();
            };
            default -> switch (op) {
                case RoadKind.OP_SURFACE -> (r < 55 ? Blocks.DIRT_PATH : r < 78 ? Blocks.GRAVEL : r < 90 ? Blocks.COARSE_DIRT : Blocks.COBBLESTONE).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (r < 45 ? Blocks.COARSE_DIRT : r < 70 ? Blocks.DIRT_PATH : r < 85 ? Blocks.GRAVEL : Blocks.GRASS_BLOCK).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (r < 55 ? Blocks.COARSE_DIRT : r < 80 ? Blocks.GRASS_BLOCK : Blocks.GRAVEL).defaultBlockState();
                default -> (r < 70 ? Blocks.DIRT : Blocks.COBBLESTONE).defaultBlockState();
            };
        };
    }

    /** Blocks the road itself places (undo compares against these, GV queries recognise them); no block entities, all vanilla. */
    static boolean roadBlock(Block b) {
        return b == Blocks.DIRT_PATH || b == Blocks.GRAVEL || b == Blocks.COARSE_DIRT || b == Blocks.COBBLESTONE || b == Blocks.MOSSY_COBBLESTONE || b == Blocks.ANDESITE
                || b == Blocks.STONE_BRICKS || b == Blocks.CRACKED_STONE_BRICKS || b == Blocks.MOSSY_STONE_BRICKS || b == Blocks.STONE_BRICK_WALL
                || b == Blocks.SMOOTH_SANDSTONE || b == Blocks.SANDSTONE || b == Blocks.CUT_SANDSTONE;
    }

    static String name(BlockState s) {
        return String.valueOf(BuiltInRegistries.BLOCK.getKey(s.getBlock()));
    }
}
