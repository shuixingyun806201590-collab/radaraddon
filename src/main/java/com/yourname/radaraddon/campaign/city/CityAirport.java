package com.yourname.radaraddon.campaign.city;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntBinaryOperator;

/**
 * CITY-21 (user 11-04 "还需要你做个机场 类似于二战的柏林首都机场", then "太小了 可能跑道就要300格 40宽"): the capital's airport after
 * Berlin-Tempelhof (Ernst Sagebiel, 1936-41) as photographs of it about 1948 show it: an open field at the town's rim, and on its
 * edge the long curved band of hangars and offices facing it, its light limestone front, the hangar doors glazed in a steel grid
 * under a flat roof cantilevered out over the apron with no column under it, stair towers standing out of the band; in the middle
 * behind the band the entrance building with its forecourt framed by two wings, toward the town. Here the field has a concrete
 * runway 300 x 40 with its markings and edge lights, a parallel taxiway joined to the runway and the apron, four trimotors parked
 * at the canopy, a wind sock and a beacon; no flags, no emblems.
 * <p>
 * Local frame: along {@code a} (0..LEN, the runway's way, unit (ux, uz)) and across {@code b} (0 at the field's outer edge on the
 * town's rim, growing inward toward the band and the town, unit (vx, vz)). The band is an arc about (AC, BC): its field face at
 * radius R, its town face at R + DEPTH, from arc length -SPAN to SPAN. Everything is walked at {@code floor}; the surface block is
 * at {@code floor - 1}. Top-level (project rule: data the server tick path reads is a top-level class).
 */
public final class CityAirport {
    public static final int LEN = 330, RUN_A0 = 15, RUN_A1 = 314, RUN_B0 = 4, RUN_B1 = 43, TAXI_B0 = 48, TAXI_B1 = 55, FIELD = 58;
    public static final double AC = 165, BC = -176, R = 260, DEPTH = 16, CANOPY = 16, SPAN = 95;
    /** The entrance building (a ENT_A0..ENT_A1, from the band to ENT_B1), its wings WING wide either side, the forecourt to COURT_B1. */
    public static final int ENT_A0 = 145, ENT_A1 = 185, ENT_B1 = 114, WING = 10, COURT_B1 = 124;
    /** The avenue out of the forecourt into the town: this many either side of the axis. */
    public static final int AVENUE = 7;
    /** Heights over the floor: the band's roof, the canopy, the stair towers, the entrance building, its wings. */
    public static final int BAND_TOP = 16, CANOPY_Y = 14, TOWER_TOP = 21, ENT_TOP = 20, WING_TOP = 14;
    /** Hangar doors standing open (arc length of their middles, half width), the stair towers' spacing along the arc. */
    static final int[] BAYS = {-66, 66};
    static final int BAY_HALF = 7, TOWER_EVERY = 22;
    static final String STONE = "minecraft:smooth_sandstone", CONCRETE = "minecraft:smooth_stone", PAVE = "minecraft:polished_andesite";
    static final String GRID = "minecraft:gray_concrete", PANE = "minecraft:glass_pane", AIR = CityPlan.AIR, WHITE = "minecraft:white_concrete";
    static final String PARAPET = "minecraft:smooth_sandstone_slab[type=bottom,waterlogged=false]";

    public final int ox, oz, ux, uz, vx, vz, floor;

    public CityAirport(int ox, int oz, int ux, int uz, int vx, int vz, int floor) {
        this.ox = ox; this.oz = oz; this.ux = ux; this.uz = uz; this.vx = vx; this.vz = vz; this.floor = floor;
    }

    public CityAirport at(int floor) {
        return new CityAirport(ox, oz, ux, uz, vx, vz, floor);
    }

    public int x(int a, int b) { return ox + ux * a + vx * b; }

    public int z(int a, int b) { return oz + uz * a + vz * b; }

    static double rad(int a, int b) {
        return Math.hypot(a + 0.5 - AC, b + 0.5 - BC);
    }

    /** Arc length along the band's field face from its middle. */
    static double arc(int a, int b) {
        return R * Math.atan2(a + 0.5 - AC, b + 0.5 - BC);
    }

    static boolean band(int a, int b) {
        double r = rad(a, b);
        return r >= R && r < R + DEPTH && Math.abs(arc(a, b)) <= SPAN;
    }

    static boolean canopy(int a, int b) {
        double r = rad(a, b);
        return r >= R - CANOPY && r < R && Math.abs(arc(a, b)) <= SPAN;
    }

    /** The stair towers standing 4 out of the band's field face, at arc lengths +-11, +-33, +-55, +-77 (none at the middle gate). */
    static boolean tower(int a, int b) {
        double r = rad(a, b);
        return r >= R - 4 && r < R && Math.abs(arc(a, b) - towerAt(arc(a, b))) < 2.5;
    }

    static double towerAt(double s) {
        double half = TOWER_EVERY / 2.0;
        double k = Math.max(0, Math.min(Math.floor((SPAN - half - 6) / TOWER_EVERY), Math.rint((Math.abs(s) - half) / TOWER_EVERY)));
        return Math.signum(s == 0 ? 1 : s) * (half + TOWER_EVERY * k);
    }

    static boolean entrance(int a, int b) {
        return a >= ENT_A0 && a <= ENT_A1 && b <= ENT_B1 && rad(a, b) >= R + DEPTH;
    }

    static boolean wing(int a, int b) {
        return (a >= ENT_A0 - WING && a < ENT_A0 || a > ENT_A1 && a <= ENT_A1 + WING) && b <= COURT_B1 - 2 && rad(a, b) >= R + DEPTH;
    }

    static boolean forecourt(int a, int b) {
        return a >= ENT_A0 && a <= ENT_A1 && b > ENT_B1 && b <= COURT_B1;
    }

    static boolean runway(int a, int b) {
        return a >= RUN_A0 && a <= RUN_A1 && b >= RUN_B0 && b <= RUN_B1;
    }

    /** The parallel taxiway, its links to the runway (both ends and the middle) and to the apron (the middle and either side). */
    static boolean taxiway(int a, int b) {
        if (b >= TAXI_B0 && b <= TAXI_B1) return a >= RUN_A0 + 4 && a <= RUN_A1 - 4;
        if (b > RUN_B1 && b < TAXI_B0) return a >= RUN_A0 + 4 && a <= RUN_A0 + 11 || a >= RUN_A1 - 11 && a <= RUN_A1 - 4 || Math.abs(a + 0.5 - AC) <= 4;
        if (b > TAXI_B1 && b < FIELD) return Math.abs(a + 0.5 - AC) <= 4 || Math.abs(Math.abs(a + 0.5 - AC) - 65) <= 4;
        return false;
    }

    /** The airport's own ground (graded to one level). */
    public static boolean in(int a, int b) {
        if (a < 0 || a > LEN || b < 0) return false;
        if (rad(a, b) < R + DEPTH) return true;
        return a >= ENT_A0 - WING && a <= ENT_A1 + WING && b <= COURT_B1;
    }

    /** The local cells of the ground kept from the streets (the airport's with a margin of two for its slopes), as (a, b) pairs. */
    private static final class Zone {
        static final int[] AB = make();

        private static int[] make() {
            int na = LEN + 5, nb = COURT_B1 + 5;
            boolean[][] own = new boolean[na][nb];
            for (int a = 0; a < na; a++) for (int b = 0; b < nb; b++) own[a][b] = in(a - 2, b - 2);
            int[] out = new int[na * nb * 2];
            int n = 0;
            for (int a = 0; a < na; a++)
                for (int b = 0; b < nb; b++) {
                    boolean near = false;
                    for (int da = -2; da <= 2 && !near; da++)
                        for (int db = -2; db <= 2 && !near; db++) {
                            int i = a + da, j = b + db;
                            near = i >= 0 && i < na && j >= 0 && j < nb && own[i][j];
                        }
                    if (near) { out[n++] = a - 2; out[n++] = b - 2; }
                }
            return java.util.Arrays.copyOf(out, n);
        }
    }

    /** The zone's local cells as (a, b) pairs, in order of a then b (the far corner first: a site at the rim fails there soonest). */
    public static int[] zoneAB() {
        return Zone.AB;
    }

    public Set<Long> zone() {
        int[] ab = Zone.AB;
        Set<Long> out = new LinkedHashSet<>(ab.length);
        for (int i = 0; i < ab.length; i += 2) out.add(CityPlan.cell(x(ab[i], ab[i + 1]), z(ab[i], ab[i + 1])));
        return out;
    }

    public static final class Built {
        public final Map<Long, Integer> surface = new LinkedHashMap<>();
        public final Set<Long> runway = new LinkedHashSet<>();
        public long doorOut;
        public int doors;
    }

    static String facing(int dx, int dz) {
        return dx > 0 ? "east" : dx < 0 ? "west" : dz > 0 ? "south" : "north";
    }

    private void put(CityPlan plan, int a, int b, int y, String id) {
        plan.set(x(a, b), y, z(a, b), id);
    }

    /** The runway's surface: concrete, its centre line dashed, side stripes, threshold bars at both ends, aiming marks. */
    static String runwayTop(int a, int b) {
        int fromEnd = Math.min(a - RUN_A0, RUN_A1 - a), mid = (RUN_B0 + RUN_B1) / 2;
        if (b == RUN_B0 + 1 || b == RUN_B1 - 1) return fromEnd >= 2 ? WHITE : CONCRETE;                       // side stripes
        if (fromEnd >= 2 && fromEnd <= 11 && b >= RUN_B0 + 3 && b <= RUN_B1 - 3 && Math.abs(b - mid - 0.5) > 2
                && Math.floorMod(b - RUN_B0 - 3, 4) < 2) return WHITE;                                          // threshold bars
        if (fromEnd >= 40 && fromEnd <= 55 && (b >= RUN_B0 + 8 && b <= RUN_B0 + 11 || b >= RUN_B1 - 11 && b <= RUN_B1 - 8)) return WHITE;   // aiming marks
        if ((b == mid || b == mid + 1) && fromEnd >= 22 && Math.floorMod(a - RUN_A0, 14) < 8) return WHITE;   // centre line
        return CONCRETE;
    }

    /** Writes the airport into the plan; {@code ground} gives a column's natural ground. */
    public Built build(CityPlan plan, IntBinaryOperator ground) {
        Built out = new Built();
        int f = floor;
        // the ground: one level, the surface by use, earth below, the air cleared over the natural ground
        for (int a = 0; a <= LEN; a++)
            for (int b = 0; b <= COURT_B1; b++) {
                if (!in(a, b)) continue;
                int x = x(a, b), z = z(a, b), g = ground.applyAsInt(x, z);
                for (int y = Math.min(g, f - 2); y <= f - 2; y++) plan.set(x, y, z, b < FIELD ? "minecraft:dirt" : "minecraft:stone");
                String top;
                if (runway(a, b)) {
                    top = runwayTop(a, b);
                    out.runway.add(CityPlan.cell(x, z));
                } else if (taxiway(a, b)) {
                    boolean line = b == (TAXI_B0 + TAXI_B1) / 2 && a >= RUN_A0 + 12 && a <= RUN_A1 - 12 && Math.floorMod(a, 6) < 3;
                    top = line ? "minecraft:yellow_concrete" : PAVE;
                } else if ((b == RUN_B0 - 1 || b == RUN_B1 + 1) && a >= RUN_A0 && a <= RUN_A1 && Math.floorMod(a - RUN_A0, 10) == 0
                        || (a == RUN_A0 - 2 || a == RUN_A1 + 2) && b >= RUN_B0 && b <= RUN_B1 && Math.floorMod(b - RUN_B0, 3) == 0) {
                    top = "minecraft:sea_lantern";                 // edge and threshold lights set in the grass
                } else if (b < FIELD) {
                    top = "minecraft:grass_block[snowy=false]";
                } else if (rad(a, b) < R) {                        // the apron, its slabs jointed
                    top = Math.floorMod(a, 8) == 0 || Math.floorMod(b, 8) == 0 ? PAVE : CONCRETE;
                } else if (band(a, b) || entrance(a, b) || wing(a, b)) {
                    top = PAVE;
                } else if (forecourt(a, b)) {
                    top = Math.floorMod(a + b, 2) == 0 ? "minecraft:stone_bricks" : PAVE;
                } else {
                    top = "minecraft:grass_block[snowy=false]";    // lawns behind the band's ends
                }
                plan.set(x, f - 1, z, top);
                for (int y = f; y <= Math.max(g, f) + 4; y++) plan.set(x, y, z, AIR);
                out.surface.put(CityPlan.cell(x, z), f);
            }
        // the band: hangars toward the field, three floors of offices behind, a flat roof
        for (int a = 0; a <= LEN; a++)
            for (int b = 0; b <= COURT_B1; b++) {
                if (!band(a, b)) continue;
                double r = rad(a, b), s = arc(a, b);
                // faces a block and a half thick: a ring one block thick on a curve leaves corner gaps
                boolean fieldFace = r < R + 1.5, townFace = r >= R + DEPTH - 1.5, end = Math.abs(s) > SPAN - 1.5;
                boolean wall = r >= R + 9 && r < R + 10.5, office = r >= R + 10.5;
                boolean opening = townFace && a >= ENT_A0 + 2 && a <= ENT_A1 - 2;   // into the entrance hall
                boolean gate = fieldFace && Math.abs(s) < 3;                         // out to the apron in the middle
                boolean bay = false;
                for (int m : BAYS) bay |= fieldFace && Math.abs(s - m) <= BAY_HALF;
                int col = (int) Math.floor(s + 1000);
                for (int y = f; y < f + BAND_TOP; y++) {
                    int k = y - f;
                    String id = AIR;
                    if (end) id = STONE;
                    else if (gate && k <= 4 || bay && k <= 10) id = AIR;
                    else if (fieldFace) {
                        if (k <= 12) id = k <= 1 ? "minecraft:light_gray_concrete" : col % 4 == 0 || k % 3 == 1 ? GRID : PANE;
                        else id = STONE;
                    } else if (townFace) {
                        boolean win = col % 3 == 1 && (k >= 1 && k <= 3 || k >= 6 && k <= 8 || k >= 11 && k <= 13);
                        id = opening && k <= 9 ? AIR : k == 0 ? PAVE : win ? PANE : STONE;
                    } else if (wall) {
                        id = k <= 3 && col % 8 == 4 ? AIR : STONE;   // between hangar and offices, a doorway every 8
                    } else if (office && (k == 5 || k == 10)) {
                        id = "minecraft:spruce_planks";
                    }
                    put(plan, a, b, y, id);
                }
                put(plan, a, b, f + BAND_TOP, CONCRETE);
                if (fieldFace || townFace || end) put(plan, a, b, f + BAND_TOP + 1, PARAPET);
                if (office && !townFace && !end && Math.floorMod(col, 8) == 0 && r < R + 12)
                    for (int k : new int[]{4, 9, 15}) put(plan, a, b, f + k, "minecraft:lantern[hanging=true,waterlogged=false]");
            }
        // the canopy cantilevered over the apron, its fascia at the edge, lamps under it; the stair towers through it
        for (int a = 0; a <= LEN; a++)
            for (int b = 0; b <= COURT_B1; b++) {
                if (tower(a, b)) {
                    double d = Math.abs(arc(a, b) - towerAt(arc(a, b)));
                    boolean slit = d < 0.6 && rad(a, b) < R - 3;
                    for (int y = f; y < f + TOWER_TOP; y++) put(plan, a, b, y, slit && Math.floorMod(y - f, 4) == 2 ? PANE : STONE);
                    put(plan, a, b, f + TOWER_TOP, PARAPET);
                    continue;
                }
                if (!canopy(a, b)) continue;
                double r = rad(a, b);
                boolean edge = r < R - CANOPY + 1.5;
                put(plan, a, b, f + CANOPY_Y, edge ? STONE : "minecraft:smooth_stone_slab[type=top,waterlogged=false]");
                if (edge) put(plan, a, b, f + CANOPY_Y + 1, PARAPET);
                if (!edge && r >= R - 9 && r < R - 8 && Math.floorMod((int) Math.floor(arc(a, b)), 8) == 0)
                    put(plan, a, b, f + CANOPY_Y - 1, "minecraft:lantern[hanging=true,waterlogged=false]");
            }
        // the control room on the band's roof over the middle, its glass all round, an aerial mast over it
        int ca = (int) AC - 3, cb = (int) Math.round(BC + R + DEPTH / 2) - 3, roof = f + BAND_TOP;
        for (int a = ca; a <= ca + 6; a++)
            for (int b = cb; b <= cb + 6; b++) {
                boolean rim = a == ca || a == ca + 6 || b == cb || b == cb + 6;
                for (int y = roof + 1; y <= roof + 4; y++) put(plan, a, b, y, rim ? (y == roof + 1 ? STONE : PANE) : AIR);
                put(plan, a, b, roof + 5, CONCRETE);
                if (rim) put(plan, a, b, roof + 6, PARAPET);
            }
        for (int y = roof + 6; y <= roof + 10; y++) put(plan, (int) AC, cb + 3, y, "minecraft:iron_bars");
        put(plan, (int) AC, cb + 3, roof + 11, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]");
        for (int d = -2; d <= 2; d += 4) put(plan, (int) AC + d, cb + 3, roof + 8, "minecraft:iron_bars");
        // the entrance building and its wings round the forecourt
        String inward = facing(-vx, -vz);
        for (int a = ENT_A0 - WING; a <= ENT_A1 + WING; a++)
            for (int b = 0; b <= COURT_B1; b++) {
                boolean ent = entrance(a, b), wg = wing(a, b);
                if (!ent && !wg) continue;
                int top = ent ? ENT_TOP : WING_TOP;
                boolean side = ent ? a == ENT_A0 || a == ENT_A1 : a == ENT_A0 - WING || a == ENT_A0 - 1 || a == ENT_A1 + 1 || a == ENT_A1 + WING;
                boolean front = ent ? b == ENT_B1 : b == COURT_B1 - 2 || !band(a, b - 1) && !wing(a, b - 1);
                for (int y = f; y < f + top; y++) {
                    int k = y - f;
                    String id = AIR;
                    if (side || front) {
                        int along = front ? a : b;
                        boolean win = Math.floorMod(along, 3) == 1 && k >= 2 && k <= top - 3 && k % 5 != 0;
                        id = k == 0 ? PAVE : win ? PANE : STONE;
                    } else if (wg && (k == 5 || k == 10)) {
                        id = "minecraft:spruce_planks";
                    }
                    put(plan, a, b, y, id);
                }
                put(plan, a, b, f + top, CONCRETE);
                if (side || front) put(plan, a, b, f + top + 1, PARAPET);
                if (ent && !side && !front && Math.floorMod(a - ENT_A0, 5) == 0 && Math.floorMod(b, 5) == 0)
                    put(plan, a, b, f + ENT_TOP - 1, "minecraft:lantern[hanging=true,waterlogged=false]");
            }
        // the portal: five doors in a stone frame, tall windows over them, a band of relief stone (plain: no emblem)
        for (int d = -8; d <= 8; d += 4) {
            int a = (int) AC + d;
            put(plan, a, ENT_B1, f, "minecraft:dark_oak_door[facing=" + inward + ",half=lower,hinge=left,open=false,powered=false]");
            put(plan, a, ENT_B1, f + 1, "minecraft:dark_oak_door[facing=" + inward + ",half=upper,hinge=left,open=false,powered=false]");
            put(plan, a, ENT_B1, f + 2, "minecraft:chiseled_sandstone");
            for (int k = 4; k <= 10; k++) put(plan, a, ENT_B1, f + k, PANE);
            out.doors++;
        }
        for (int a = (int) AC - 11; a <= (int) AC + 11; a++) put(plan, a, ENT_B1, f + 12, "minecraft:chiseled_sandstone");
        // the forecourt: lamps along its sides
        for (int b = ENT_B1 + 2; b <= COURT_B1; b += 4)
            for (int a : new int[]{ENT_A0 + 1, ENT_A1 - 1}) {
                put(plan, a, b, f, "minecraft:andesite_wall");
                put(plan, a, b, f + 1, "minecraft:andesite_wall");
                put(plan, a, b, f + 2, "minecraft:lantern[hanging=false,waterlogged=false]");
            }
        // the field's furniture: a wind sock by the runway's threshold, a beacon at the far end, a low fence on the rim
        int wa = RUN_A0 + 6, wb = RUN_B1 + 3;
        for (int y = f; y <= f + 4; y++) put(plan, wa, wb, y, "minecraft:oak_fence");
        put(plan, wa + 1, wb, f + 4, "minecraft:orange_wool");
        put(plan, wa + 2, wb, f + 4, "minecraft:white_wool");
        put(plan, wa + 3, wb, f + 4, "minecraft:orange_wool");
        for (int y = f; y <= f + 8; y++) put(plan, LEN - 6, 2, y, "minecraft:iron_bars");
        put(plan, LEN - 6, 2, f + 9, "minecraft:sea_lantern");
        for (int a = 0; a <= LEN; a++) put(plan, a, 0, f, Math.floorMod(a, 4) != 0 ? "minecraft:iron_bars" : "minecraft:andesite_wall");
        // four trimotors parked at the canopy, noses to the field, tails under it
        for (int d : new int[]{-60, -26, 26, 60}) plane(plan, (int) AC + d, FIELD + 2);
        // a short way out of the forecourt across the kept margin; the path to the streets begins beyond it
        for (int b = COURT_B1 + 1; b <= COURT_B1 + 2; b++)
            for (int a = (int) AC - AVENUE; a <= (int) AC + AVENUE; a++) {
                int x = x(a, b), z = z(a, b), g = ground.applyAsInt(x, z);
                for (int y = Math.min(g, f - 2); y <= f - 2; y++) plan.set(x, y, z, "minecraft:stone");
                plan.set(x, f - 1, z, PAVE);
                for (int y = f; y <= Math.max(g, f) + 4; y++) plan.set(x, y, z, AIR);
                out.surface.put(CityPlan.cell(x, z), f);
            }
        out.doorOut = CityPlan.cell(x((int) AC, COURT_B1 + 3), z((int) AC, COURT_B1 + 3));
        return out;
    }

    /**
     * A three-engined airliner of the 1930s in corrugated grey, about 17 long and 23 across: low wing, an engine in the nose and one
     * on each wing, the cockpit glazed, tailplane and fin. Nose toward the field at b0.
     */
    private void plane(CityPlan plan, int ac, int b0) {
        int f = floor;
        String skin = "minecraft:light_gray_concrete", engine = "minecraft:gray_concrete", prop = "minecraft:iron_bars";
        String wingTop = "minecraft:smooth_stone_slab[type=top,waterlogged=false]", wingLow = "minecraft:smooth_stone_slab[type=bottom,waterlogged=false]";
        // the fuselage: three wide and two high forward, narrowing aft, rising to the tail
        for (int b = b0 + 1; b <= b0 + 14; b++) {
            int half = b <= b0 + 9 ? 1 : 0;
            for (int a = ac - half; a <= ac + half; a++) {
                if (b <= b0 + 11) put(plan, a, b, f + 1, skin);
                put(plan, a, b, f + 2, skin);
            }
        }
        for (int a = ac - 1; a <= ac + 1; a++) put(plan, a, b0 + 2, f + 2, "minecraft:glass");   // the cockpit
        for (int b = b0 + 4; b <= b0 + 8; b += 2) { put(plan, ac - 2, b, f + 2, "minecraft:glass_pane"); put(plan, ac + 2, b, f + 2, "minecraft:glass_pane"); }
        // the nose engine and its propeller
        put(plan, ac, b0, f + 1, engine);
        put(plan, ac, b0, f + 2, engine);
        for (int[] d : new int[][]{{0, 0}, {-1, 0}, {1, 0}, {0, 1}}) put(plan, ac + d[0], b0 - 1, f + 1 + d[1], prop);
        // the wing, tapering to the tips, its engines with their propellers and wheels under them
        for (int a = ac - 11; a <= ac + 11; a++) {
            if (Math.abs(a - ac) <= 1) continue;
            int b1 = Math.abs(a - ac) <= 7 ? b0 + 4 : b0 + 5, b2 = Math.abs(a - ac) <= 7 ? b0 + 7 : b0 + 6;
            for (int b = b1; b <= b2; b++) put(plan, a, b, f, wingTop);
        }
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            int ea = ac + 5 * sgn;
            put(plan, ea, b0 + 3, f + 1, engine);
            put(plan, ea, b0 + 4, f + 1, engine);
            put(plan, ea, b0 + 2, f + 1, prop);
            put(plan, ea, b0 + 4, f, "minecraft:black_concrete");                                // the wheel under the nacelle
        }
        // the tailplane and the fin
        for (int a = ac - 4; a <= ac + 4; a++) if (a != ac) for (int b = b0 + 13; b <= b0 + 14; b++) put(plan, a, b, f + 2, wingLow);
        for (int b = b0 + 12; b <= b0 + 15; b++) for (int k = 3; k <= (b >= b0 + 14 ? 5 : 3); k++) put(plan, ac, b, f + k, skin);
        put(plan, ac, b0 + 15, f + 2, skin);
        put(plan, ac, b0 + 14, f + 1, "minecraft:black_concrete");                                  // the tail wheel
    }
}
