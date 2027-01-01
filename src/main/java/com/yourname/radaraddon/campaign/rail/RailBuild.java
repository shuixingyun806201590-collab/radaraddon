package com.yourname.radaraddon.campaign.rail;

import com.yourname.radaraddon.worldgen.continent.BridgeMaterial;
import java.util.ArrayList;
import java.util.List;

/**
 * RAIL-1: a planned railway line: the track Create gets (straight blocks, the {@code turn=true} ends of each Bezier, the Bezier
 * curves themselves) and the earthworks under and around it (ops by kind, in placement order: lowest first within a column). Pure
 * data, no Minecraft types: the game lays it through CampaignRailBuilder, the checks replay it over the terrain.
 */
public final class RailBuild {
    /** Op kinds. */
    public static final int CLEAR = 0, FILL = 1, FILL_DEEP = 2, BALLAST = 3, SHOULDER = 4, TOPSOIL = 5, DECK = 6, PARAPET = 7, PIER = 8,
            LINING = 9, CROSSING = 10, BALLAST_SLAB = 11, DECK_SLAB = 12, MAST = 13, FENCE = 14, ARCH = 15, KEYSTONE = 16, CORNICE = 17,
            BRICK = 18, BAND = 19, BRICK_WALL = 20,
            /** an upside-down brick stair rounding an arch's soffit, facing (its low half) N, E, S, W: STAIR + facing index */
            STAIR = 21, BRIDGE = 25;
    public static final String[] OP_NAMES = BridgeMaterial.append(new String[]{"clear", "fill", "fill-deep", "ballast", "shoulder", "topsoil", "deck", "parapet", "pier", "lining", "crossing", "ballast-slab", "deck-slab",
            "mast", "fence", "arch", "keystone", "cornice", "brick", "band", "brick-wall", "stair-n", "stair-e", "stair-s", "stair-w"}, false);
    /** Offline block for each op (the game's CampaignRailBuilder maps the same kinds). */
    public static final String[] OFFLINE = BridgeMaterial.append(new String[]{"minecraft:air", "minecraft:dirt", "minecraft:stone", "minecraft:gravel", "minecraft:gravel", "minecraft:grass_block",
            "minecraft:stone_bricks", "minecraft:stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]", "minecraft:stone_bricks",
            "minecraft:stone_bricks", "minecraft:air", "minecraft:andesite_slab[type=bottom,waterlogged=false]", "minecraft:stone_brick_slab[type=bottom,waterlogged=false]",
            "minecraft:iron_bars[east=false,north=false,south=false,waterlogged=false,west=false]", "minecraft:spruce_fence[east=false,north=false,south=false,waterlogged=false,west=false]",
            "minecraft:stone_brick_slab[type=top,waterlogged=false]", "minecraft:chiseled_stone_bricks", "minecraft:stone_brick_slab[type=bottom,waterlogged=false]",
            // Reserved for LegacyRailBridge, never emitted by the V9 templates.
            "minecraft:bricks", "minecraft:smooth_stone", "minecraft:brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]",
            "minecraft:brick_stairs[facing=north,half=top,shape=straight,waterlogged=false]", "minecraft:brick_stairs[facing=east,half=top,shape=straight,waterlogged=false]",
            "minecraft:brick_stairs[facing=south,half=top,shape=straight,waterlogged=false]", "minecraft:brick_stairs[facing=west,half=top,shape=straight,waterlogged=false]"}, true);

    /** x, y, z, kind. */
    public final List<int[]> ops = new ArrayList<>();
    /** Track blocks: x, y, z, heading (its shape, RailGeom.shape), turn (1: the end of a Bezier, its block entity carries the curve). */
    public final List<int[]> track = new ArrayList<>();
    /**
     * Curves, primary end first: ax, ay, az, bx, by, bz (the two end blocks), s1x, s1y, s1z, s2x, s2y, s2z (curve starts, y at the
     * track level), a1x, a1z, a2x, a2z (unit axes into the curve), kind (0 bend, 1 slope, 2 an S-curve across: CITY-28).
     */
    public final List<double[]> curves = new ArrayList<>();
    /** The line's centre every ~half block: x, y (track level, fractional on a slope), z, flags (1 viaduct, 2 tunnel, 4 level crossing,
     *  5 a bridge over a road: CITY-28). */
    public final List<double[]> line = new ArrayList<>();
    /** The route's nodes: x, z, heading, track level, move kind that ended there (0 straight, 1 bend, 2 S-curve, 3 a level straight
     *  (a siding), -1 start). */
    public final List<int[]> nodes = new ArrayList<>();
    public int bends, ramps, viaduct, tunnel, crossings, expanded, shifts, overbridges;
    public double length, worstGrade;
    public boolean reached;
    public final List<String> log = new ArrayList<>();

    /** The track block state string (offline: the checks and the previews). */
    public static String trackState(String block, int heading, boolean turn) {
        return block + "[shape=" + RailGeom.shape(heading) + ",turn=" + turn + ",waterlogged=false]";
    }
}
