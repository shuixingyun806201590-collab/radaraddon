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

    /** Smooth 0..1 value noise on a {@code scale}-block lattice: wear comes in patches, not a per-block checkerboard (RD-3, Conquest/WesterosCraft gradient rules). */
    static double patch(int x, int z, int scale, int salt) {
        double fx = x / (double) scale, fz = z / (double) scale;
        int x0 = Math.floorDiv(x, scale), z0 = Math.floorDiv(z, scale);
        double tx = fx - x0, tz = fz - z0;
        tx = tx * tx * (3 - 2 * tx);
        tz = tz * tz * (3 - 2 * tz);
        double a = hash(x0, salt, z0) / (double) Integer.MAX_VALUE, b = hash(x0 + 1, salt, z0) / (double) Integer.MAX_VALUE;
        double c = hash(x0, salt, z0 + 1) / (double) Integer.MAX_VALUE, d = hash(x0 + 1, salt, z0 + 1) / (double) Integer.MAX_VALUE;
        return (a + (b - a) * tx) + ((c + (d - c) * tx) - (a + (b - a) * tx)) * tz;
    }

    static BlockState block(int style, int op, int x, int y, int z) {
        return block(style, op, x, y, z, 0, Integer.MIN_VALUE);
    }

    /**
     * RD-3 palette. Pavement: a clean middle, ruts one column out, rough edges, all in patches (value noise, ~0.15 jitter) and ordered by
     * brightness so neighbours never jump a shade; no cobblestone sprinkled down a dirt road. Bridges: stone bricks with cracked
     * patches, piers in deepslate below the water, mossy at the water line, chiseled posts with lanterns, upside-down stair cornice
     * and arch soffit. Tunnels: stone brick lining, stone brick portal with a smooth stone trim, lanterns hanging from the crown.
     * {@code lateral} = columns from the centerline, {@code sea} = sea level (MIN_VALUE when unknown).
     */
    static BlockState block(int style, int op, int x, int y, int z, int lateral, int sea) {
        int r = hash(x, y, z) % 100;
        double n = patch(x, z, 7, 11) + (r - 50) / 330.0;
        switch (op) {
            case RoadKind.OP_CLEAR: return Blocks.AIR.defaultBlockState();
            case RoadKind.OP_DECK: return (n > 0.82 ? Blocks.CRACKED_STONE_BRICKS : n < 0.12 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
            case RoadKind.OP_RAIL: return Blocks.STONE_BRICK_WALL.defaultBlockState();
            case RoadKind.OP_POST: return Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
            case RoadKind.OP_LANTERN: return Blocks.LANTERN.defaultBlockState();
            case RoadKind.OP_LIGHT: return Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true);
            case RoadKind.OP_SLAB_TOP: return Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
            case RoadKind.OP_PIER: {
                if (sea != Integer.MIN_VALUE && y < sea - 1) return (n < 0.5 ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE_BRICKS).defaultBlockState();
                if (sea != Integer.MIN_VALUE && y <= sea + 1) return (r < 70 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
                return (n < 0.2 ? Blocks.MOSSY_STONE_BRICKS : n > 0.85 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
            }
            case RoadKind.OP_LINING: return (n > 0.8 ? Blocks.CRACKED_STONE_BRICKS : n < 0.18 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
            case RoadKind.OP_PORTAL: return (n < 0.15 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
            case RoadKind.OP_PORTAL_TRIM: return Blocks.SMOOTH_STONE.defaultBlockState();
            case RoadKind.OP_TRUSS_CHORD: return Blocks.WAXED_CUT_COPPER.defaultBlockState();   // waxed: stays copper-orange, no BE
            case RoadKind.OP_TRUSS_WEB: return Blocks.DEEPSLATE_TILES.defaultBlockState();
            case RoadKind.OP_GIRDER: return Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case RoadKind.OP_WALL: return (n < 0.4 ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState();
            case RoadKind.OP_DRAIN: return (n < 0.15 ? Blocks.MOSSY_COBBLESTONE : Blocks.GRAVEL).defaultBlockState();
            default: break;
        }
        if (op >= RoadKind.OP_STAIR_TOP && op < RoadKind.OP_STAIR_TOP + 4) {
            net.minecraft.core.Direction f = switch (op - RoadKind.OP_STAIR_TOP) { case 0 -> net.minecraft.core.Direction.NORTH; case 1 -> net.minecraft.core.Direction.EAST; case 2 -> net.minecraft.core.Direction.SOUTH; default -> net.minecraft.core.Direction.WEST; };
            return Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, f)
                    .setValue(net.minecraft.world.level.block.StairBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP);
        }
        if (op == RoadKind.OP_STEP_SLAB) {
            Block slab = switch (style) { case SAND -> Blocks.SMOOTH_SANDSTONE_SLAB; case STONE -> Blocks.STONE_BRICK_SLAB; case GRAVEL -> Blocks.ANDESITE_SLAB; default -> Blocks.MUD_BRICK_SLAB; };
            return slab.defaultBlockState();
        }
        boolean middle = lateral == 0, rut = lateral == 1;
        return switch (style) {
            case SAND -> switch (op) {
                case RoadKind.OP_SURFACE -> (rut ? (n < 0.55 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE) : n < 0.85 ? Blocks.SMOOTH_SANDSTONE : Blocks.SANDSTONE).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.6 ? Blocks.CUT_SANDSTONE : Blocks.SANDSTONE).defaultBlockState();
                case RoadKind.OP_SHOULDER -> Blocks.SAND.defaultBlockState();
                default -> Blocks.SANDSTONE.defaultBlockState();
            };
            case STONE -> switch (op) {
                case RoadKind.OP_SURFACE -> (n > 0.84 ? Blocks.CRACKED_STONE_BRICKS : n < (rut ? 0.3 : 0.14) ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.45 ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.5 ? Blocks.COARSE_DIRT : Blocks.GRAVEL).defaultBlockState();
                default -> Blocks.COBBLESTONE.defaultBlockState();
            };
            case GRAVEL -> switch (op) {
                case RoadKind.OP_SURFACE -> (middle ? (n < 0.7 ? Blocks.ANDESITE : Blocks.STONE) : rut ? (n < 0.55 ? Blocks.GRAVEL : Blocks.ANDESITE) : n < 0.5 ? Blocks.ANDESITE : Blocks.GRAVEL).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.5 ? Blocks.GRAVEL : n < 0.8 ? Blocks.COBBLESTONE : Blocks.COARSE_DIRT).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.6 ? Blocks.COARSE_DIRT : Blocks.GRAVEL).defaultBlockState();
                default -> Blocks.COBBLESTONE.defaultBlockState();
            };
            default -> switch (op) {
                case RoadKind.OP_SURFACE -> (middle ? (n < 0.88 ? Blocks.DIRT_PATH : Blocks.COARSE_DIRT) : rut ? (n < 0.45 ? Blocks.COARSE_DIRT : n < 0.7 ? Blocks.ROOTED_DIRT : Blocks.DIRT_PATH) : n < 0.75 ? Blocks.DIRT_PATH : Blocks.COARSE_DIRT).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.45 ? Blocks.COARSE_DIRT : n < 0.75 ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.7 ? Blocks.GRASS_BLOCK : Blocks.COARSE_DIRT).defaultBlockState();
                default -> (n < 0.8 ? Blocks.DIRT : Blocks.COARSE_DIRT).defaultBlockState();
            };
        };
    }

    /** Blocks the road itself places (undo compares against these, GV queries recognise them); no block entities, all vanilla. */
    static boolean roadBlock(Block b) {
        return b == Blocks.DIRT_PATH || b == Blocks.GRAVEL || b == Blocks.COARSE_DIRT || b == Blocks.COBBLESTONE || b == Blocks.MOSSY_COBBLESTONE || b == Blocks.ANDESITE
                || b == Blocks.STONE_BRICKS || b == Blocks.CRACKED_STONE_BRICKS || b == Blocks.MOSSY_STONE_BRICKS || b == Blocks.STONE_BRICK_WALL
                || b == Blocks.SMOOTH_SANDSTONE || b == Blocks.SANDSTONE || b == Blocks.CUT_SANDSTONE
                // RD-3
                || b == Blocks.ROOTED_DIRT || b == Blocks.STONE || b == Blocks.CHISELED_STONE_BRICKS || b == Blocks.STONE_BRICK_STAIRS || b == Blocks.STONE_BRICK_SLAB
                || b == Blocks.LANTERN || b == Blocks.SMOOTH_STONE || b == Blocks.COBBLED_DEEPSLATE || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.WAXED_CUT_COPPER || b == Blocks.DEEPSLATE_TILES || b == Blocks.POLISHED_DEEPSLATE
                || b == Blocks.SMOOTH_SANDSTONE_SLAB || b == Blocks.ANDESITE_SLAB || b == Blocks.MUD_BRICK_SLAB;
    }

    static String name(BlockState s) {
        return String.valueOf(BuiltInRegistries.BLOCK.getKey(s.getBlock()));
    }
}
