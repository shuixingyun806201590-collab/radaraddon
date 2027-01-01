package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.worldgen.continent.BridgeMaterial;
import com.yourname.radaraddon.worldgen.continent.ContinentBridgeKit;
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
 * deterministic hash give the worn, patchy look of a used track instead of a uniform strip. V9 bridges share the worldgen palette.
 */
public final class CampaignRoadStyle {
    // RD-3 round 9 (user: biome palettes "没那么普及"): snow, badlands, swamp, taiga and savanna get their own looks; STONE is the
    // jungle style. The style also picks the masonry of bridges, tunnels and walls and the wood of posts, signs, benches and booths.
    public static final int DIRT = 0, GRAVEL = 1, STONE = 2, SAND = 3, SNOW = 4, BADLANDS = 5, SWAMP = 6, TAIGA = 7, SAVANNA = 8;

    private CampaignRoadStyle() {}

    static int style(ServerLevel l, int x, int y, int z) {
        return style(l.getBiome(new BlockPos(x, y, z)));
    }

    /** Also accepts the column's own quart from a protochunk or the distant biome sampler. */
    public static int style(Holder<Biome> b) {
        var key = b.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (b.is(BiomeTags.IS_BADLANDS) || key.contains("badlands") || key.contains("mesa")) return BADLANDS;
        if (b.is(BiomeTags.IS_BEACH) || b.is(net.minecraftforge.common.Tags.Biomes.IS_DESERT) || b.is(net.minecraftforge.common.Tags.Biomes.IS_SANDY) || key.contains("desert") || key.contains("dune")) return SAND;
        if (b.is(BiomeTags.IS_JUNGLE) || key.contains("jungle") || key.contains("rainforest")) return STONE;
        if (b.is(BiomeTags.IS_SAVANNA) || key.contains("savanna") || key.contains("steppe") || key.contains("shrubland")) return SAVANNA;
        if (b.is(net.minecraftforge.common.Tags.Biomes.IS_SWAMP) || key.contains("swamp") || key.contains("marsh") || key.contains("bayou") || key.contains("mangrove")) return SWAMP;
        if (b.is(net.minecraftforge.common.Tags.Biomes.IS_SNOWY) || key.contains("snow") || key.contains("frozen") || key.contains("ice") || key.contains("tundra")) return SNOW;
        if (b.is(BiomeTags.IS_TAIGA) || key.contains("taiga") || key.contains("spruce") || key.contains("pine") || key.contains("boreal")) return TAIGA;
        if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL) || b.is(net.minecraftforge.common.Tags.Biomes.IS_COLD) || key.contains("peak") || key.contains("stony") || key.contains("mountain") || key.contains("crag")) return GRAVEL;
        return DIRT;
    }

    /** Wood of a style: {fence, planks, slab, stairs, standing sign}. */
    static Block[] wood(int style) {
        return switch (style) {
            case TAIGA, SNOW, GRAVEL -> new Block[]{Blocks.SPRUCE_FENCE, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SIGN};
            case STONE -> new Block[]{Blocks.JUNGLE_FENCE, Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SIGN};
            case SAVANNA -> new Block[]{Blocks.ACACIA_FENCE, Blocks.ACACIA_PLANKS, Blocks.ACACIA_SLAB, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SIGN};
            case SWAMP -> new Block[]{Blocks.MANGROVE_FENCE, Blocks.MANGROVE_PLANKS, Blocks.MANGROVE_SLAB, Blocks.MANGROVE_STAIRS, Blocks.MANGROVE_SIGN};
            case SAND -> new Block[]{Blocks.BIRCH_FENCE, Blocks.BIRCH_PLANKS, Blocks.BIRCH_SLAB, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SIGN};
            case BADLANDS -> new Block[]{Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SIGN};
            default -> new Block[]{Blocks.OAK_FENCE, Blocks.OAK_PLANKS, Blocks.OAK_SLAB, Blocks.OAK_STAIRS, Blocks.OAK_SIGN};
        };
    }

    /** Masonry of a style: {main, worn, weathered, wall, stairs, slab, chiseled}. */
    public static Block[] masonry(int style) {
        return switch (style) {
            case SAND -> new Block[]{Blocks.CUT_SANDSTONE, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE_WALL, Blocks.SMOOTH_SANDSTONE_STAIRS, Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.CHISELED_SANDSTONE};
            case BADLANDS -> new Block[]{Blocks.CUT_RED_SANDSTONE, Blocks.RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.RED_SANDSTONE_WALL, Blocks.SMOOTH_RED_SANDSTONE_STAIRS, Blocks.SMOOTH_RED_SANDSTONE_SLAB, Blocks.CHISELED_RED_SANDSTONE};
            case SWAMP -> new Block[]{Blocks.MUD_BRICKS, Blocks.PACKED_MUD, Blocks.MOSSY_STONE_BRICKS, Blocks.MUD_BRICK_WALL, Blocks.MUD_BRICK_STAIRS, Blocks.MUD_BRICK_SLAB, Blocks.CHISELED_STONE_BRICKS};
            case STONE -> new Block[]{Blocks.MOSSY_STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.MOSSY_STONE_BRICK_WALL, Blocks.MOSSY_STONE_BRICK_STAIRS, Blocks.MOSSY_STONE_BRICK_SLAB, Blocks.CHISELED_STONE_BRICKS};
            case SNOW, GRAVEL, TAIGA -> new Block[]{Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.POLISHED_ANDESITE, Blocks.STONE_BRICK_WALL, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.CHISELED_STONE_BRICKS};
            default -> new Block[]{Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.STONE_BRICK_WALL, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.CHISELED_STONE_BRICKS};
        };
    }

    // Private read-only palettes. Public helpers still return independent arrays.
    private static final class Palettes {
        static final Block[][] STONE_SET = new Block[SAVANNA+1][], WOOD_SET = new Block[SAVANNA+1][];
        static {
            for (int i=0; i<=SAVANNA; i++) {
                STONE_SET[i]=masonry(i);
                WOOD_SET[i]=wood(i);
            }
        }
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

    public static BlockState block(int style, int op, int x, int y, int z) {
        return block(style, op, x, y, z, 0, Integer.MIN_VALUE);
    }

    /** Nine columns including both shoulders. Widen the two ruts without changing the original wear field. */
    public static BlockState rural(int style, int x, int y, int z, int side, boolean tunnel) {
        int op = side == 4 ? RoadKind.OP_SHOULDER : side == 3 ? RoadKind.OP_SURFACE_EDGE : RoadKind.OP_SURFACE;
        BlockState surface = block(style, op, x, y, z, side == 2 ? 1 : side, Integer.MIN_VALUE);
        if (tunnel && (surface.is(Blocks.GRASS_BLOCK) || surface.is(Blocks.PODZOL)
                || surface.is(Blocks.MOSS_BLOCK) || surface.is(Blocks.SNOW_BLOCK)))
            return (style == STONE ? Blocks.COBBLESTONE : style == SNOW ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState();
        return surface;
    }

    /**
     * RD-3 palette. Pavement: a clean middle, ruts one column out, rough edges, all in patches (value noise, ~0.15 jitter) and ordered by
     * brightness so neighbours never jump a shade; no cobblestone sprinkled down a dirt road. Bridges: stone bricks with cracked
     * patches, piers in deepslate below the water, mossy at the water line, chiseled posts with lanterns, upside-down stair cornice
     * and arch soffit. Tunnel lights are flush with the crown. Checkpoint lanterns still hang under their roof.
     * {@code lateral} = columns from the centerline, {@code sea} = sea level (MIN_VALUE when unknown).
     */
    public static BlockState block(int style, int op, int x, int y, int z, int lateral, int sea) {
        if (op >= RoadKind.OP_BRIDGE && op < RoadKind.OPS)
            return ContinentBridgeKit.state(BridgeMaterial.at(op - RoadKind.OP_BRIDGE));
        int r = hash(x, y, z) % 100;
        double n = patch(x, z, 7, 11) + (r - 50) / 330.0;
        int index = style >= DIRT && style <= SAVANNA ? style : DIRT;
        Block[] m = Palettes.STONE_SET[index], w = Palettes.WOOD_SET[index];
        switch (op) {
            case RoadKind.OP_CLEAR: return Blocks.AIR.defaultBlockState();
            case RoadKind.OP_DECK: return (n > 0.82 ? m[1] : n < 0.12 ? m[2] : m[0]).defaultBlockState(); // legacy only
            case RoadKind.OP_RAIL: return m[3].defaultBlockState();
            case RoadKind.OP_POST: return m[6].defaultBlockState();
            case RoadKind.OP_LANTERN: return Blocks.LANTERN.defaultBlockState();
            case RoadKind.OP_LIGHT: return lateral == 0 ? Blocks.SEA_LANTERN.defaultBlockState()
                    : Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true);
            case RoadKind.OP_SLAB_TOP: return m[5].defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
            case RoadKind.OP_PIER: {
                if (sea != Integer.MIN_VALUE && y < sea - 1) return (n < 0.5 ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE_BRICKS).defaultBlockState();
                if (sea != Integer.MIN_VALUE && y <= sea + 1) return (r < 70 ? m[2] : m[0]).defaultBlockState();
                return (n < 0.2 ? m[2] : n > 0.85 ? m[1] : m[0]).defaultBlockState();
            }
            case RoadKind.OP_LINING: return (n > 0.8 ? m[1] : n < 0.18 ? m[2] : m[0]).defaultBlockState();
            case RoadKind.OP_PORTAL: return (n < 0.15 ? m[2] : m[0]).defaultBlockState();
            case RoadKind.OP_PORTAL_TRIM: return (style == SAND ? Blocks.SMOOTH_SANDSTONE : style == BADLANDS ? Blocks.SMOOTH_RED_SANDSTONE : Blocks.SMOOTH_STONE).defaultBlockState();
            case RoadKind.OP_TRUSS_CHORD: return Blocks.WAXED_CUT_COPPER.defaultBlockState();   // waxed: stays copper-orange, no BE
            case RoadKind.OP_TRUSS_WEB: return Blocks.DEEPSLATE_TILES.defaultBlockState();
            case RoadKind.OP_GIRDER: return Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case RoadKind.OP_WALL: return (style == SAND ? (n < 0.4 ? Blocks.SANDSTONE : Blocks.CUT_SANDSTONE) : style == BADLANDS ? (n < 0.4 ? Blocks.RED_SANDSTONE : Blocks.TERRACOTTA)
                    : style == SWAMP ? (n < 0.4 ? Blocks.PACKED_MUD : Blocks.MUD_BRICKS) : n < 0.4 ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState();
            case RoadKind.OP_DRAIN: return (n < 0.15 ? Blocks.MOSSY_COBBLESTONE : Blocks.GRAVEL).defaultBlockState();
            // RD-3 round 9 dressing
            case RoadKind.OP_RETAIN: return (n < 0.25 ? m[2] : n > 0.85 ? m[1] : m[0]).defaultBlockState();
            case RoadKind.OP_TOPSOIL: return topsoil(style, n);
            case RoadKind.OP_VERGE_PLANT: return plant(style, r);
            case RoadKind.OP_LAMP_POST: return (style == SAND || style == BADLANDS ? m[3] : w[0]).defaultBlockState();
            case RoadKind.OP_NAV_LIGHT: return Blocks.VERDANT_FROGLIGHT.defaultBlockState();
            case RoadKind.OP_BEACON: return Blocks.SEA_LANTERN.defaultBlockState();
            case RoadKind.OP_TOWER: return (Math.floorMod(y, 6) < 3 ? Blocks.QUARTZ_BLOCK : Blocks.RED_CONCRETE).defaultBlockState();   // lighthouse bands
            case RoadKind.OP_HAY: return Blocks.HAY_BLOCK.defaultBlockState();
            case RoadKind.OP_CAULDRON: return Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3);
            case RoadKind.OP_PAD: return town(style, n);
            case RoadKind.OP_SANDBAG: return (style == SAND || style == BADLANDS ? Blocks.SMOOTH_SANDSTONE : Blocks.PACKED_MUD).defaultBlockState();
            case RoadKind.OP_BOOTH: return w[1].defaultBlockState();
            case RoadKind.OP_ROOF: return w[2].defaultBlockState();
            case RoadKind.OP_FLAG: return Blocks.RED_WOOL.defaultBlockState();
            case RoadKind.OP_SURFACE_TOWN: return town(style, n);
            default: break;
        }
        if (op >= RoadKind.OP_STAIR_TOP && op < RoadKind.OP_STAIR_TOP + 4)
            return m[4].defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, facing(op - RoadKind.OP_STAIR_TOP))
                    .setValue(net.minecraft.world.level.block.StairBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP);
        if (op >= RoadKind.OP_BENCH && op < RoadKind.OP_BENCH + 4)
            return w[3].defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, facing(op - RoadKind.OP_BENCH));
        if (op >= RoadKind.OP_SIGN && op < RoadKind.OP_SIGN + 4) {
            // standing sign: rotation 0 faces south, 4 west, 8 north, 12 east
            int rot = switch (op - RoadKind.OP_SIGN) { case 0 -> 8; case 1 -> 12; case 2 -> 0; default -> 4; };
            return w[4].defaultBlockState().setValue(net.minecraft.world.level.block.StandingSignBlock.ROTATION, rot);
        }
        if (op == RoadKind.OP_STEP_SLAB) {
            Block slab = switch (style) { case SAND -> Blocks.SMOOTH_SANDSTONE_SLAB; case BADLANDS -> Blocks.SMOOTH_RED_SANDSTONE_SLAB; case STONE -> Blocks.MOSSY_STONE_BRICK_SLAB;
                case GRAVEL, SNOW, TAIGA -> Blocks.ANDESITE_SLAB; default -> Blocks.MUD_BRICK_SLAB; };
            return slab.defaultBlockState();
        }
        boolean middle = lateral == 0, rut = lateral == 1;
        if (op == RoadKind.OP_SURFACE_WILD) {
            // RD-3 round 9: the crown of a little used track grows over in patches
            if (n < 0.5) return wild(style, n);
            op = RoadKind.OP_SURFACE;
        }
        return switch (style) {
            case SAND -> switch (op) {
                case RoadKind.OP_SURFACE -> (rut ? (n < 0.55 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE) : n < 0.85 ? Blocks.SMOOTH_SANDSTONE : Blocks.SANDSTONE).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.6 ? Blocks.CUT_SANDSTONE : Blocks.SANDSTONE).defaultBlockState();
                case RoadKind.OP_SHOULDER -> Blocks.SAND.defaultBlockState();
                default -> Blocks.SANDSTONE.defaultBlockState();
            };
            case BADLANDS -> switch (op) {
                case RoadKind.OP_SURFACE -> (middle ? (n < 0.7 ? Blocks.TERRACOTTA : Blocks.COARSE_DIRT) : rut ? (n < 0.5 ? Blocks.RED_SANDSTONE : Blocks.COARSE_DIRT) : n < 0.6 ? Blocks.TERRACOTTA : Blocks.RED_SANDSTONE).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.5 ? Blocks.ORANGE_TERRACOTTA : Blocks.COARSE_DIRT).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.6 ? Blocks.RED_SAND : Blocks.COARSE_DIRT).defaultBlockState();
                default -> Blocks.TERRACOTTA.defaultBlockState();
            };
            case STONE -> switch (op) {
                case RoadKind.OP_SURFACE -> (n > 0.84 ? Blocks.CRACKED_STONE_BRICKS : n < (rut ? 0.3 : 0.14) ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.45 ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.5 ? Blocks.MOSS_BLOCK : Blocks.COARSE_DIRT).defaultBlockState();
                default -> Blocks.COBBLESTONE.defaultBlockState();
            };
            case SWAMP -> switch (op) {
                case RoadKind.OP_SURFACE -> (middle ? (n < 0.6 ? Blocks.PACKED_MUD : Blocks.MUD_BRICKS) : rut ? (n < 0.5 ? Blocks.COARSE_DIRT : Blocks.ROOTED_DIRT) : n < 0.7 ? Blocks.PACKED_MUD : Blocks.COARSE_DIRT).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.5 ? Blocks.MUD_BRICKS : Blocks.ROOTED_DIRT).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.6 ? Blocks.GRASS_BLOCK : Blocks.ROOTED_DIRT).defaultBlockState();
                default -> Blocks.DIRT.defaultBlockState();
            };
            case SAVANNA -> switch (op) {
                case RoadKind.OP_SURFACE -> (middle ? (n < 0.6 ? Blocks.DIRT_PATH : Blocks.COARSE_DIRT) : rut ? (n < 0.6 ? Blocks.COARSE_DIRT : Blocks.PACKED_MUD) : n < 0.7 ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.5 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.5 ? Blocks.GRASS_BLOCK : Blocks.COARSE_DIRT).defaultBlockState();
                default -> Blocks.COARSE_DIRT.defaultBlockState();
            };
            case TAIGA -> switch (op) {
                case RoadKind.OP_SURFACE -> (middle ? (n < 0.75 ? Blocks.DIRT_PATH : Blocks.COARSE_DIRT) : rut ? (n < 0.5 ? Blocks.COARSE_DIRT : Blocks.GRAVEL) : n < 0.6 ? Blocks.DIRT_PATH : Blocks.PODZOL).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.5 ? Blocks.PODZOL : Blocks.COARSE_DIRT).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (n < 0.5 ? Blocks.PODZOL : Blocks.GRASS_BLOCK).defaultBlockState();
                default -> Blocks.DIRT.defaultBlockState();
            };
            case GRAVEL, SNOW -> switch (op) {
                case RoadKind.OP_SURFACE -> (middle ? (n < 0.7 ? Blocks.ANDESITE : Blocks.STONE) : rut ? (n < 0.55 ? Blocks.GRAVEL : Blocks.ANDESITE) : n < 0.5 ? Blocks.ANDESITE : Blocks.GRAVEL).defaultBlockState();
                case RoadKind.OP_SURFACE_EDGE -> (n < 0.5 ? Blocks.GRAVEL : n < 0.8 ? Blocks.COBBLESTONE : Blocks.COARSE_DIRT).defaultBlockState();
                case RoadKind.OP_SHOULDER -> (style == SNOW ? (n < 0.6 ? Blocks.SNOW_BLOCK : Blocks.GRAVEL) : n < 0.6 ? Blocks.COARSE_DIRT : Blocks.GRAVEL).defaultBlockState();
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

    private static net.minecraft.core.Direction facing(int f) {
        return switch (f) { case 0 -> net.minecraft.core.Direction.NORTH; case 1 -> net.minecraft.core.Direction.EAST; case 2 -> net.minecraft.core.Direction.SOUTH; default -> net.minecraft.core.Direction.WEST; };
    }

    /** RD-3 round 9: a street near a node, in patches of the style's paving. */
    private static BlockState town(int style, double n) {
        return (switch (style) {
            case SAND -> n < 0.6 ? Blocks.SMOOTH_SANDSTONE : n < 0.85 ? Blocks.CUT_SANDSTONE : Blocks.SANDSTONE;
            case BADLANDS -> n < 0.5 ? Blocks.CUT_RED_SANDSTONE : n < 0.8 ? Blocks.SMOOTH_RED_SANDSTONE : Blocks.TERRACOTTA;
            case SWAMP -> n < 0.6 ? Blocks.MUD_BRICKS : Blocks.PACKED_MUD;
            case STONE -> n < 0.5 ? Blocks.MOSSY_STONE_BRICKS : n < 0.85 ? Blocks.STONE_BRICKS : Blocks.MOSSY_COBBLESTONE;
            case SAVANNA -> n < 0.5 ? Blocks.PACKED_MUD : n < 0.8 ? Blocks.MUD_BRICKS : Blocks.COARSE_DIRT;
            case GRAVEL, SNOW, TAIGA -> n < 0.5 ? Blocks.STONE_BRICKS : n < 0.8 ? Blocks.POLISHED_ANDESITE : Blocks.ANDESITE;
            default -> n < 0.45 ? Blocks.COBBLESTONE : n < 0.8 ? Blocks.STONE_BRICKS : Blocks.ANDESITE;
        }).defaultBlockState();
    }

    /** RD-3 round 9: what grows over the crown of a wild track. */
    private static BlockState wild(int style, double n) {
        return (switch (style) {
            case SAND -> Blocks.SAND;
            case BADLANDS -> Blocks.RED_SAND;
            case SWAMP -> n < 0.25 ? Blocks.MUD : Blocks.GRASS_BLOCK;
            case STONE -> Blocks.MOSS_BLOCK;
            case SNOW -> Blocks.SNOW_BLOCK;
            case TAIGA -> n < 0.25 ? Blocks.PODZOL : Blocks.GRASS_BLOCK;
            case GRAVEL -> n < 0.25 ? Blocks.MOSS_BLOCK : Blocks.GRASS_BLOCK;
            default -> Blocks.GRASS_BLOCK;
        }).defaultBlockState();
    }

    /** RD-3 round 9: the top block given back to cut ground. */
    private static BlockState topsoil(int style, double n) {
        return (switch (style) {
            case SAND -> Blocks.SAND;
            case BADLANDS -> n < 0.5 ? Blocks.RED_SAND : Blocks.TERRACOTTA;
            case STONE -> n < 0.4 ? Blocks.MOSS_BLOCK : Blocks.GRASS_BLOCK;
            case TAIGA -> n < 0.35 ? Blocks.PODZOL : Blocks.GRASS_BLOCK;
            case GRAVEL -> n < 0.3 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK;
            case SAVANNA -> n < 0.3 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK;
            default -> Blocks.GRASS_BLOCK;
        }).defaultBlockState();
    }

    /** RD-3 round 9: a verge plant (single blocks only: no double plants, nothing that hurts a player). */
    private static BlockState plant(int style, int r) {
        return (switch (style) {
            case SAND, BADLANDS -> Blocks.DEAD_BUSH;
            case SNOW -> Blocks.SNOW;
            case TAIGA -> r < 50 ? Blocks.FERN : r < 85 ? Blocks.GRASS : Blocks.BROWN_MUSHROOM;
            case STONE -> r < 60 ? Blocks.FERN : Blocks.GRASS;
            case SWAMP -> r < 70 ? Blocks.GRASS : Blocks.BLUE_ORCHID;
            case SAVANNA -> r < 75 ? Blocks.GRASS : Blocks.DEAD_BUSH;
            case GRAVEL -> r < 70 ? Blocks.GRASS : Blocks.FERN;
            default -> r < 55 ? Blocks.GRASS : r < 70 ? Blocks.DANDELION : r < 82 ? Blocks.POPPY : r < 91 ? Blocks.OXEYE_DAISY : Blocks.CORNFLOWER;
        }).defaultBlockState();
    }

    /** Blocks the road itself places (undo compares against these, GV queries recognise them); no block entities, all vanilla. */
    static boolean roadBlock(Block b) {
        return b == Blocks.DIRT_PATH || b == Blocks.GRAVEL || b == Blocks.COARSE_DIRT || b == Blocks.COBBLESTONE || b == Blocks.MOSSY_COBBLESTONE || b == Blocks.ANDESITE
                || b == Blocks.STONE_BRICKS || b == Blocks.CRACKED_STONE_BRICKS || b == Blocks.MOSSY_STONE_BRICKS || b == Blocks.STONE_BRICK_WALL
                || b == Blocks.SMOOTH_SANDSTONE || b == Blocks.SANDSTONE || b == Blocks.CUT_SANDSTONE
                // RD-3
                || b == Blocks.ROOTED_DIRT || b == Blocks.STONE || b == Blocks.CHISELED_STONE_BRICKS || b == Blocks.STONE_BRICK_STAIRS || b == Blocks.STONE_BRICK_SLAB
                || b == Blocks.LANTERN || b == Blocks.SEA_LANTERN || b == Blocks.SMOOTH_STONE || b == Blocks.COBBLED_DEEPSLATE || b == Blocks.DEEPSLATE_BRICKS
                || b == Blocks.WAXED_CUT_COPPER || b == Blocks.DEEPSLATE_TILES || b == Blocks.POLISHED_DEEPSLATE
                || b == Blocks.SMOOTH_SANDSTONE_SLAB || b == Blocks.ANDESITE_SLAB || b == Blocks.MUD_BRICK_SLAB;
    }

    static String name(BlockState s) {
        return String.valueOf(BuiltInRegistries.BLOCK.getKey(s.getBlock()));
    }
}
