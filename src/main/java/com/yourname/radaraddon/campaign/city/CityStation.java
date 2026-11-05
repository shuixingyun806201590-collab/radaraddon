package com.yourname.radaraddon.campaign.city;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * CITY-17 (user 11-03 "城市也要增加一个必定有的建筑 火车站"): every town's railway station, a terminus at the town's rim where the
 * railway (campaign/rail) comes in. A straight track on a cardinal axis ends at a buffer stop inside the town; beside it a platform
 * under a canopy and a brick station building in the Dutch manner (red brick, white stone bands, a gabled central pavilion with a
 * round window, tall windows), its door toward the town over a forecourt; the track runs on past the platform to the town's edge
 * where the line goes on ({@link #outerX()}, {@link #outerZ()}, heading {@link #ux}, {@link #uz}).
 * <p>
 * Local frame: along {@code a} (0 at the buffer stop, growing toward the outer end, unit (ux, uz)) and across {@code b} (0 on the
 * track, growing toward the platform and the building, unit (vx, vz)). Levels: the platform, the building's floor and the forecourt
 * are walked at {@code floor}; the track block stands at {@code floor - 2} (a train's floor, on its bogeys, meets the platform), its
 * ballast below. Top-level (project rule: data the server tick path reads is a top-level class).
 */
public final class CityStation {
    /** Track from the buffer stop (a 0) to the outer end; the platform (a PLAT0..PLAT1); the building (a BLD0..BLD1). */
    public static final int LENGTH = 54, PLAT0 = 2, PLAT1 = 41, BLD0 = 10, BLD1 = 32, MID = 21;
    /** Across: track bed -2..1, platform 2..5, building 6..14, forecourt 15..18; the reserved ground -4..19, a -6..LENGTH. */
    public static final int B_MIN = -4, B_MAX = 19, A_MIN = -6;
    /** The track block for each axis (Steam 'n' Rails spruce track; Create's andesite track where Steam 'n' Rails is missing). */
    public static final String TRACK_BLOCK = "railways:track_spruce";
    public static final String BUFFER_BLOCK = "railways:buffer", STATION_BLOCK = "create:track_station";

    /**
     * RAIL-2: a railway block (Create's or Steam 'n' Rails' track, the station, a buffer stop) by its registry id. The town's and the
     * lines' railway is for the players' trains (a train is put together by right-clicking the station's track and its station): it is
     * not one of the town's locked fixtures (CITY-4 M1 locked every Create block, the station's too, so no train could be assembled).
     */
    public static boolean railway(String id) {
        return id.equals("create:track") || id.equals(STATION_BLOCK) || id.startsWith("railways:track_") || id.startsWith("railways:") && id.contains("buffer");
    }

    /** Create's TargetDirection for the station and the buffer stop: true when trains come in travelling toward -x / -z, i.e. the
     *  line goes on toward +x / +z (TrackTargetingBehaviour; TK-011 §5). */
    public boolean targetDirection() {
        return ux + uz > 0;
    }

    public final int ox, oz, ux, uz, vx, vz, floor;

    public CityStation(int ox, int oz, int ux, int uz, int vx, int vz, int floor) {
        this.ox = ox; this.oz = oz; this.ux = ux; this.uz = uz; this.vx = vx; this.vz = vz; this.floor = floor;
    }

    public int x(int a, int b) { return ox + ux * a + vx * b; }

    public int z(int a, int b) { return oz + uz * a + vz * b; }

    /** The level of the track block (the train's wheels). */
    public int trackY() { return floor - 2; }

    /** The outer end of the station's track (the last track block): the railway goes on from the next block, heading (ux, uz). */
    public int outerX() { return x(LENGTH, 0); }

    public int outerZ() { return z(LENGTH, 0); }

    /** The buffer stop's block state (over the track block at a 0, facing the trains coming in along +a). */
    public String buffer() {
        return BUFFER_BLOCK + "[facing=" + facing(ux, uz) + ",style=standard,waterlogged=false]";
    }

    /** Straight track block state along this station's axis. */
    public String track() {
        return TRACK_BLOCK + "[shape=" + (ux != 0 ? "xo" : "zo") + ",turn=false,waterlogged=false]";
    }

    /** Where the whole width ends: beyond it only the line's corridor (b -3..4) out to the outer end. */
    public static final int WIDE_END = PLAT1 + 3;

    /** Cell (a, b) of the local frame is the station's ground: the whole width up to WIDE_END, the corridor beyond. */
    public static boolean in(int a, int b) {
        return a >= A_MIN && a <= LENGTH && (a <= WIDE_END ? b >= B_MIN && b <= B_MAX : b >= -3 && b <= 4);
    }

    /** The cells of the reserved ground ({@link #in}). */
    public Set<Long> zone() {
        Set<Long> out = new LinkedHashSet<>();
        for (int a = A_MIN; a <= LENGTH; a++) for (int b = B_MIN; b <= B_MAX; b++) if (in(a, b)) out.add(CityPlan.cell(x(a, b), z(a, b)));
        return out;
    }

    static String facing(int dx, int dz) {
        return dx > 0 ? "east" : dx < 0 ? "west" : dz > 0 ? "south" : "north";
    }

    /** Stairs facing (dx, dz) (their high side that way). */
    static String stairs(String block, int dx, int dz, boolean top) {
        return "minecraft:" + block + "_stairs[facing=" + facing(dx, dz) + ",half=" + (top ? "top" : "bottom") + ",shape=straight,waterlogged=false]";
    }

    /** The result: every column's surface level (for the town's blending), the door cell outside on the town side. */
    public static final class Built {
        public final Map<Long, Integer> surface = new LinkedHashMap<>();
        public long doorOut;
    }

    /**
     * Writes the station into the plan. {@code ground} gives the natural ground level of a column. The forecourt's door cell (b 18
     * at the middle) is where a path to the town's streets begins.
     */
    Built build(CityPlan plan, java.util.function.IntBinaryOperator ground) {
        Built out = new Built();
        int f = floor, t = floor - 2;
        String brick = "minecraft:bricks", band = "minecraft:smooth_quartz", stone = "minecraft:stone_bricks", pave = "minecraft:polished_andesite";
        // ---- ground: each column filled up to its surface and cleared above (tall enough for the canopy and the building's hall)
        for (int a = A_MIN; a <= LENGTH; a++)
            for (int b = B_MIN; b <= B_MAX; b++) {
                if (!in(a, b)) continue;
                int x = x(a, b), z = z(a, b), gr = ground.applyAsInt(x, z);
                boolean bed = a >= 0 && b >= -1 && b <= 1;
                int top = bed ? t - 1 : f - 1;
                if (a > PLAT1 + 1 && (b < -2 || b > 3)) top = Math.min(f - 1, Math.max(t - 1, gr));   // past the platform: the line's corridor only
                for (int y = gr + 1; y < top; y++) plan.set(x, y, z, stone);                   // fill up to the surface
                for (int y = top + 1; y <= Math.max(f + 13, gr); y++) plan.set(x, y, z, CityPlan.AIR);   // clear above it
                plan.set(x, top, z, bed ? "minecraft:gravel" : b == -3 || b == -4 || a > PLAT1 + 1 ? "minecraft:grass_block" : pave);
                out.surface.put(CityPlan.cell(x, z), top);
            }
        // ---- the track bed: retaining walls on both sides of the cutting (the platform's face on one, a low wall on the other)
        for (int a = 0; a <= LENGTH; a++) {
            if (a <= PLAT1 + 1) for (int y = t; y <= f - 1; y++) { plan.set(x(a, -2), y, z(a, -2), stone); plan.set(x(a, 2), y, z(a, 2), stone); }
            if (a <= PLAT1 + 1) plan.set(x(a, -2), f, z(a, -2), "minecraft:stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
            plan.set(x(a, 0), t, z(a, 0), track());
        }
        for (int b = -2; b <= 2; b++) for (int y = t; y <= f - 1; y++) plan.set(x(-1, b), y, z(-1, b), stone);   // the head wall
        // Steam 'n' Rails' buffer stop stands in the block over the last track block, facing the trains that come in (TargetTrack
        // {0,-1,0}: CampaignCityWork gives it its block entity data)
        plan.set(x(0, 0), t + 1, z(0, 0), buffer());
        // Create's train station in the platform's face beside the track, half way along the platform (CampaignRailBlocks binds it)
        plan.set(x(MID, 2), t, z(MID, 2), STATION_BLOCK + "[assembling=false,waterlogged=false]");
        // ---- the platform: smooth stone along the edge, andesite behind; the canopy on posts; benches and lamps
        for (int a = PLAT0; a <= PLAT1; a++) {
            plan.set(x(a, 2), f - 1, z(a, 2), "minecraft:smooth_stone");
            for (int b = 3; b <= 5; b++) plan.set(x(a, b), f - 1, z(a, b), pave);
            for (int b = 2; b <= 5; b++) plan.set(x(a, b), f + 4, z(a, b), "minecraft:dark_oak_slab[type=bottom,waterlogged=false]");
            if ((a - PLAT0) % 6 == 0) for (int y = f; y <= f + 3; y++) plan.set(x(a, 4), y, z(a, 4), "minecraft:dark_oak_fence[east=false,north=false,south=false,waterlogged=false,west=false]");
            if ((a - PLAT0) % 6 == 3 && (a < BLD0 || a > BLD1)) plan.set(x(a, 5), f, z(a, 5), stairs("dark_oak", vx, vz, false));
            if ((a - PLAT0) % 6 == 0) plan.set(x(a, 3), f + 3, z(a, 3), "minecraft:lantern[hanging=true,waterlogged=false]");
        }
        // ---- the building: walls of brick on a stone plinth, white bands, tall windows; a central pavilion one forward, taller, gabled
        int top = f + 6;
        for (int a = BLD0; a <= BLD1; a++)
            for (int b = 6; b <= 14; b++) {
                boolean pav = a >= MID - 3 && a <= MID + 3;
                boolean edge = a == BLD0 || a == BLD1 || b == 6 || b == 14;
                int x = x(a, b), z = z(a, b);
                plan.set(x, f - 1, z, edge ? stone : "minecraft:spruce_planks");
                for (int y = f; y <= top; y++) {
                    String id = CityPlan.AIR;
                    if (edge) {
                        int along = b == 6 || b == 14 ? a - BLD0 : b - 6;
                        boolean window = y >= f + 1 && y <= f + 4 && along % 3 == 1 && (b == 6 || b == 14 ? a > BLD0 + 1 && a < BLD1 - 1 : true);
                        id = y == f ? stone : y == f + 5 || y == top ? band : window ? "minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]" : brick;
                    }
                    plan.set(x, y, z, id);
                }
                if (!edge) plan.set(x, top, z, "minecraft:spruce_planks");   // the hall's ceiling
                if (pav) plan.set(x, top, z, edge ? band : "minecraft:spruce_planks");
            }
        // the roof of the wings: stairs from both long walls up to a ridge over b 10 (the pavilion rises through it)
        for (int a = BLD0 - 1; a <= BLD1 + 1; a++)
            for (int k = 0; k <= 4; k++) {
                int y = top + 1 + k;
                if (a >= MID - 3 && a <= MID + 3) continue;
                plan.set(x(a, 5 + k), y, z(a, 5 + k), stairs("deepslate_tile", vx, vz, false));
                plan.set(x(a, 15 - k), y, z(a, 15 - k), stairs("deepslate_tile", -vx, -vz, false));
                if (k == 4) plan.set(x(a, 10), y, z(a, 10), "minecraft:deepslate_tile_slab[type=bottom,waterlogged=false]");
                if (a == BLD0 - 1 || a == BLD1 + 1) continue;
                for (int b = 6 + k; b <= 14 - k; b++) if (k > 0 && (a == BLD0 || a == BLD1)) plan.set(x(a, b), y - 1, z(a, b), brick);   // gable ends
            }
        // the pavilion: forward to b 15 on the town side, up to f + 10, a gable toward the town, a round window, the door
        int ptop = f + 10;
        for (int a = MID - 3; a <= MID + 3; a++) {
            for (int b = 6; b <= 15; b++) {
                boolean edge = a == MID - 3 || a == MID + 3 || b == 6 || b == 15;
                int x = x(a, b), z = z(a, b);
                if (b == 15) plan.set(x, f - 1, z, stone);
                for (int y = f; y <= ptop; y++) {
                    if (b == 15 && y < f) continue;
                    String id = edge ? (y == f ? stone : y == f + 5 || y == ptop ? band : brick) : y == top ? "minecraft:spruce_planks" : CityPlan.AIR;
                    plan.set(x, y, z, id);
                }
            }
            for (int k = 0; k <= 2; k++) {   // the pavilion's roof: ridge across (along b), stairs down to both sides
                int y = ptop + 1 + k;
                for (int b = 5; b <= 16; b++) {
                    if (a == MID - 3 + k) plan.set(x(a, b), y, z(a, b), stairs("deepslate_tile", ux, uz, false));
                    if (a == MID + 3 - k) plan.set(x(a, b), y, z(a, b), stairs("deepslate_tile", -ux, -uz, false));
                }
            }
        }
        for (int b = 5; b <= 16; b++) plan.set(x(MID, b), ptop + 3, z(MID, b), "minecraft:deepslate_tiles");
        for (int k = 1; k <= 3; k++) for (int a = MID - 3 + k; a <= MID + 3 - k; a++) {   // the gable walls of the pavilion
            plan.set(x(a, 15), ptop + k, z(a, 15), brick);
            plan.set(x(a, 6), ptop + k, z(a, 6), brick);
        }
        for (int b = 5; b <= 16; b++) plan.set(x(MID, b), ptop + 4, z(MID, b), "minecraft:deepslate_tile_slab[type=bottom,waterlogged=false]");
        // round window over the door; tall windows either side of it; the door (two leaves) toward the town, three to the platform
        for (int[] o : new int[][]{{0, 7}, {-1, 7}, {1, 7}, {0, 8}, {0, 6}}) plan.set(x(MID + o[0], 15), f + o[1], z(MID + o[0], 15), "minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]");
        for (int s = -2; s <= 2; s += 4) for (int y = f + 1; y <= f + 4; y++) plan.set(x(MID + s, 15), y, z(MID + s, 15), "minecraft:glass_pane[east=false,north=false,south=false,waterlogged=false,west=false]");
        door(plan, x(MID, 15), f, z(MID, 15), facing(vx, vz));
        for (int a : new int[]{BLD0 + 3, MID, BLD1 - 3}) door(plan, x(a, 6), f, z(a, 6), facing(-vx, -vz));
        // ---- inside: benches along the walls, the ticket counter at one end, lanterns
        for (int a = BLD0 + 2; a <= BLD1 - 2; a++) {
            if (Math.abs(a - MID) <= 1 || a == BLD0 + 3 || a == BLD1 - 3) continue;
            if (a % 3 == 0) plan.set(x(a, 7), f, z(a, 7), stairs("spruce", -vx, -vz, false));
            if (a % 4 == 0 && (a < MID - 3 || a > MID + 3)) plan.set(x(a, 13), f, z(a, 13), stairs("spruce", vx, vz, false));
        }
        for (int b = 9; b <= 11; b++) {
            plan.set(x(BLD0 + 1, b), f, z(BLD0 + 1, b), "minecraft:barrel[facing=up,open=false]");
            plan.set(x(BLD0 + 1, b), f + 1, z(BLD0 + 1, b), "minecraft:smooth_stone_slab[type=bottom,waterlogged=false]");
        }
        for (int a = BLD0 + 3; a <= BLD1 - 3; a += 5) plan.set(x(a, 10), top - 1, z(a, 10), "minecraft:lantern[hanging=true,waterlogged=false]");
        // ---- the forecourt: lamps at its corners
        for (int a : new int[]{MID - 6, MID + 6}) {
            plan.set(x(a, 17), f, z(a, 17), "minecraft:stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
            plan.set(x(a, 17), f + 1, z(a, 17), "minecraft:lantern[hanging=false,waterlogged=false]");
        }
        out.doorOut = CityPlan.cell(x(MID, B_MAX), z(MID, B_MAX));   // the forecourt's town edge: the path to a street starts here
        return out;
    }

    /** A door (lower and upper half) at (x, y, z) facing out toward {@code facing}. */
    private static void door(CityPlan plan, int x, int y, int z, String facing) {
        plan.set(x, y, z, "minecraft:spruce_door[facing=" + facing + ",half=lower,hinge=left,open=false,powered=false]");
        plan.set(x, y + 1, z, "minecraft:spruce_door[facing=" + facing + ",half=upper,hinge=left,open=false,powered=false]");
    }
}
