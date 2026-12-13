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
    /**
     * CITY-22 (user 11-04 "然后再丰富一下机场的设施"): the service areas beyond the band's ends - a SV_A0..SV_A1 and its mirror, b FIELD
     * to SV_B1 (no band cell there) - their concrete pads to SV_PAD, joined to the taxiway at a SV_LINK and its mirror.
     */
    public static final int SV_A0 = 18, SV_A1 = 64, SV_B1 = 104, SV_PAD = 66, SV_LINK = 41;
    static final String COPPER = "minecraft:waxed_weathered_cut_copper", SANDBAG = "minecraft:mud_bricks", GRASS = "minecraft:grass_block[snowy=false]";

    // Preserve terminal-local coordinates, extending both thresholds equally.
    public static final int EXTENSION = 350;
    public final int ox, oz, ux, uz, vx, vz, floor;
    public final int extension, first, last;
    public int length() { return last - first + 1; }
    boolean covers(int a, int b) { return in(a, b, extension); }

    public CityAirport(int ox, int oz, int ux, int uz, int vx, int vz, int floor) {
        this(ox,oz,ux,uz,vx,vz,floor,0);
    }

    CityAirport(int ox, int oz, int ux, int uz, int vx, int vz, int floor, int extension) {
        this.extension=extension;
        first=RUN_A0-extension;
        last=RUN_A1+extension;
        this.ox = ox; this.oz = oz; this.ux = ux; this.uz = uz; this.vx = vx; this.vz = vz; this.floor = floor;
    }

    public CityAirport at(int floor) {
        return new CityAirport(ox, oz, ux, uz, vx, vz, floor, extension);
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

    boolean runway(int a, int b) {
        return a >= first && a <= last && b >= RUN_B0 && b <= RUN_B1;
    }

    /** The parallel taxiway, its links to the runway (both ends and the middle) and to the apron (the middle and either side). */
    boolean taxiway(int a, int b) {
        if (b >= TAXI_B0 && b <= TAXI_B1) return a >= first + 4 && a <= last - 4;
        if (b > RUN_B1 && b < TAXI_B0) return a >= first + 4 && a <= first + 11 || a >= last - 11 && a <= last - 4 || Math.abs(a + 0.5 - AC) <= 4;
        if (b > TAXI_B1 && b < FIELD) return Math.abs(a + 0.5 - AC) <= 4 || Math.abs(Math.abs(a + 0.5 - AC) - 65) <= 4
                || Math.abs(a - SV_LINK) <= 4 || Math.abs(a - (LEN - SV_LINK)) <= 4;            // CITY-22: to the service pads
        return false;
    }

    /** CITY-22: a service area beyond either end of the band. */
    static boolean service(int a, int b) {
        return b >= FIELD && b <= SV_B1 && (a >= SV_A0 && a <= SV_A1 || a >= LEN - SV_A1 && a <= LEN - SV_A0);
    }

    /** CITY-22: the approach lights in the grass past either threshold: the centre line every other block, a cross bar. */
    boolean approach(int a, int b) {
        int d = a < first ? first - a : a > last ? a - last : -1, mid = (RUN_B0 + RUN_B1) / 2;
        if (d < 4 || d > 14) return false;
        return (b == mid || b == mid + 1) && d % 2 == 0 || d == 9 && Math.abs(b - mid - 0.5) <= 9 && Math.floorMod(b - mid, 3) == 0;
    }

    /** The airport's own ground (graded to one level). */
    public static boolean in(int a, int b) {
        return in(a,b,0);
    }

    private static boolean in(int a, int b, int extension) {
        if (extension > 0 && a >= -extension && a <= LEN + extension && b >= 0 && b < FIELD) return true;
        if (a < 0 || a > LEN || b < 0) return false;
        if (rad(a, b) < R + DEPTH || service(a, b)) return true;
        return a >= ENT_A0 - WING && a <= ENT_A1 + WING && b <= COURT_B1;
    }

    /** The local cells of the ground kept from the streets (the airport's with a margin of two for its slopes), as (a, b) pairs. */
    private static final class Zone {
        static final int[] AB = make(0);
        static final int[] LONG = make(EXTENSION);

        private static int[] make(int extension) {
            int na = LEN + 2 * extension + 5, nb = COURT_B1 + 5;
            boolean[][] own = new boolean[na][nb];
            for (int a = 0; a < na; a++) for (int b = 0; b < nb; b++) own[a][b] = in(a - 2 - extension, b - 2, extension);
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
                    if (near) { out[n++] = a - 2 - extension; out[n++] = b - 2; }
                }
            return java.util.Arrays.copyOf(out, n);
        }
    }

    /** The zone's local cells as (a, b) pairs, in order of a then b (the far corner first: a site at the rim fails there soonest). */
    public static int[] zoneAB() {
        return Zone.AB;
    }

    static int[] zoneAB(int extension) {
        return extension == 0 ? Zone.AB : Zone.LONG;
    }

    public Set<Long> zone() {
        int[] ab = zoneAB(extension);
        Set<Long> out = new LinkedHashSet<>(ab.length);
        for (int i = 0; i < ab.length; i += 2) out.add(CityPlan.cell(x(ab[i], ab[i + 1]), z(ab[i], ab[i + 1])));
        return out;
    }

    public static final class Built {
        public final Map<Long, Integer> surface = new LinkedHashMap<>();
        public final Set<Long> runway = new LinkedHashSet<>();
        public long doorOut;
        public int doors;
        /** CITY-22: one block of each facility as built (what, x, y, z, block), for the checks to find it standing in the plan. */
        public final java.util.List<Mark> marks = new java.util.ArrayList<>();
    }

    public static final class Mark {
        public final String what, id;
        public final int x, y, z;

        Mark(String what, int x, int y, int z, String id) {
            this.what = what; this.x = x; this.y = y; this.z = z; this.id = id;
        }
    }

    static String facing(int dx, int dz) {
        return dx > 0 ? "east" : dx < 0 ? "west" : dz > 0 ? "south" : "north";
    }

    void put(CityPlan plan, int a, int b, int y, String id) {
        plan.set(x(a, b), y, z(a, b), id);
    }

    /** The runway's surface: concrete, its centre line dashed, side stripes, threshold bars at both ends, aiming marks. */
    String runwayTop(int a, int b) {
        int fromEnd = Math.min(a - first, last - a), mid = (RUN_B0 + RUN_B1) / 2;
        if (b == RUN_B0 + 1 || b == RUN_B1 - 1) return fromEnd >= 2 ? WHITE : CONCRETE;                       // side stripes
        if (fromEnd >= 2 && fromEnd <= 11 && b >= RUN_B0 + 3 && b <= RUN_B1 - 3 && Math.abs(b - mid - 0.5) > 2
                && Math.floorMod(b - RUN_B0 - 3, 4) < 2) return WHITE;                                          // threshold bars
        if (fromEnd >= 40 && fromEnd <= 55 && (b >= RUN_B0 + 8 && b <= RUN_B0 + 11 || b >= RUN_B1 - 11 && b <= RUN_B1 - 8)) return WHITE;   // aiming marks
        if ((b == mid || b == mid + 1) && fromEnd >= 22 && Math.floorMod(a - first, 14) < 8) return WHITE;   // centre line
        return CONCRETE;
    }

    /** Writes the airport into the plan; {@code ground} gives a column's natural ground; {@code bare}: without the CITY-22 facilities. */
    public Built build(CityPlan plan, IntBinaryOperator ground, boolean bare) {
        Built out = new Built();
        int f = floor;
        // the ground: one level, the surface by use, earth below, the air cleared over the natural ground
        for (int a = -extension; a <= LEN + extension; a++)
            for (int b = 0; b <= COURT_B1; b++) {
                if (!covers(a, b)) continue;
                int x = x(a, b), z = z(a, b), g = ground.applyAsInt(x, z);
                for (int y = Math.min(g, f - 2); y <= f - 2; y++) plan.set(x, y, z, b < FIELD ? "minecraft:dirt" : "minecraft:stone");
                String top;
                if (runway(a, b)) {
                    top = runwayTop(a, b);
                    out.runway.add(CityPlan.cell(x, z));
                } else if (taxiway(a, b)) {
                    boolean line = b == (TAXI_B0 + TAXI_B1) / 2 && a >= first + 12 && a <= last - 12 && Math.floorMod(a, 6) < 3;
                    boolean hold = b == RUN_B1 + 3 && !bare;                                                // CITY-22: hold short of the runway
                    top = line || hold ? "minecraft:yellow_concrete" : PAVE;
                } else if ((b == RUN_B0 - 1 || b == RUN_B1 + 1) && a >= first && a <= last && Math.floorMod(a - first, 10) == 0
                        || (a == first - 2 || a == last + 2) && b >= RUN_B0 && b <= RUN_B1 && Math.floorMod(b - RUN_B0, 3) == 0
                        || !bare && approach(a, b)) {
                    top = "minecraft:sea_lantern";                 // edge, threshold and approach lights set in the grass
                } else if (b < FIELD) {
                    top = "minecraft:grass_block[snowy=false]";
                } else if (rad(a, b) < R) {                        // the apron, its slabs jointed
                    top = Math.floorMod(a, 8) == 0 || Math.floorMod(b, 8) == 0 ? PAVE : CONCRETE;
                } else if (band(a, b) || entrance(a, b) || wing(a, b)) {
                    top = PAVE;
                } else if (forecourt(a, b)) {
                    top = Math.floorMod(a + b, 2) == 0 ? "minecraft:stone_bricks" : PAVE;
                } else if (service(a, b) && b <= SV_PAD) {         // CITY-22: the service pads
                    top = Math.floorMod(a, 8) == 0 || Math.floorMod(b, 8) == 0 ? PAVE : CONCRETE;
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
                // CITY-23 (user 11-04 "正好把航站楼里面的内购做一下"): behind the hall the band is the concourse - no middle floor, the
                // hangar wall open, the gate to the apron wider and higher
                boolean concourse = !bare && a >= ENT_A0 + 2 && a <= ENT_A1 - 2;
                boolean gate = fieldFace && Math.abs(s) < (bare ? 3 : 6);           // out to the apron in the middle
                boolean bay = false;
                for (int m : BAYS) bay |= fieldFace && Math.abs(s - m) <= BAY_HALF;
                int col = (int) Math.floor(s + 1000);
                for (int y = f; y < f + BAND_TOP; y++) {
                    int k = y - f;
                    String id = AIR;
                    if (end) id = STONE;
                    else if (gate && k <= (bare ? 4 : 5) || bay && k <= 10) id = AIR;
                    else if (fieldFace) {
                        if (k <= 12) id = k <= 1 ? "minecraft:light_gray_concrete" : col % 4 == 0 || k % 3 == 1 ? GRID : PANE;
                        else id = STONE;
                    } else if (townFace) {
                        boolean win = col % 3 == 1 && (k >= 1 && k <= 3 || k >= 6 && k <= 8 || k >= 11 && k <= 13);
                        id = opening && k <= 9 ? AIR : k == 0 ? PAVE : win ? PANE : STONE;
                    } else if (wall) {
                        id = k <= 3 && col % 8 == 4 || concourse && Math.abs(s) <= 14 && k <= 6 ? AIR : STONE;   // between hangar and offices, a doorway every 8
                    } else if (office && (k == 5 && !concourse || k == 10)) {
                        id = "minecraft:spruce_planks";
                    }
                    put(plan, a, b, y, id);
                }
                put(plan, a, b, f + BAND_TOP, CONCRETE);
                if (fieldFace || townFace || end) put(plan, a, b, f + BAND_TOP + 1, PARAPET);
                if (office && !townFace && !end && Math.floorMod(col, 8) == 0 && r < R + 12)
                    for (int k : new int[]{4, 9, 15}) if (!(concourse && k == 4)) put(plan, a, b, f + k, "minecraft:lantern[hanging=true,waterlogged=false]");
                if (!bare && !end && !fieldFace && !townFace) CityTerminal.furnishBand(this, plan, out, a, b, r, s, col, concourse);
            }
        if (!bare) CityTerminal.ladders(this, plan, out);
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
        if (!bare) { CityTerminal.hall(this, plan, out); CityTerminal.wings(this, plan, out); CityTerminal.concourse(this, plan, out); }
        // the forecourt: lamps along its sides
        for (int b = ENT_B1 + 2; b <= COURT_B1; b += 4)
            for (int a : new int[]{ENT_A0 + 1, ENT_A1 - 1}) {
                put(plan, a, b, f, "minecraft:andesite_wall");
                put(plan, a, b, f + 1, "minecraft:andesite_wall");
                put(plan, a, b, f + 2, "minecraft:lantern[hanging=false,waterlogged=false]");
            }
        // the field's furniture: a wind sock by the runway's threshold (CITY-22: off the taxiway's link, where it stood), a beacon at
        // the far end, a low fence on the rim
        windSock(plan, out, first + 16, 1);
        for (int y = f; y <= f + 8; y++) put(plan, LEN + extension - 6, 2, y, "minecraft:iron_bars");
        put(plan, LEN + extension - 6, 2, f + 9, "minecraft:sea_lantern");
        for (int a = -extension; a <= LEN+extension; a++) put(plan, a, 0, f, Math.floorMod(a, 4) != 0 ? "minecraft:iron_bars" : "minecraft:andesite_wall");
        // four trimotors parked at the canopy, noses to the field, tails under it
        for (int d : new int[]{-60, -26, 26, 60}) plane(plan, (int) AC + d, FIELD + 2);
        if (!bare) facilities(plan, out);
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

    void mark(Built out, String what, int a, int b, int k, String id) {
        out.marks.add(new Mark(what, x(a, b), floor + k, z(a, b), id));
    }

    void box(CityPlan plan, int a0, int a1, int b0, int b1, int k0, int k1, String id) {
        for (int a = a0; a <= a1; a++) for (int b = b0; b <= b1; b++) for (int k = k0; k <= k1; k++) put(plan, a, b, floor + k, id);
    }

    /** A ring of {@code id} round (ca, cb) from radius r0 to r1, k0 to k1, but where {@code gap} says (a, b) is its way in. */
    private void ring(CityPlan plan, int ca, int cb, double r0, double r1, int k0, int k1, String id, IntBinaryOperator gap) {
        int n = (int) Math.ceil(r1);
        for (int a = ca - n; a <= ca + n; a++)
            for (int b = cb - n; b <= cb + n; b++) {
                double d = Math.hypot(a - ca, b - cb);
                if (d < r0 || d >= r1 || gap != null && gap.applyAsInt(a, b) != 0) continue;
                for (int k = k0; k <= k1; k++) put(plan, a, b, floor + k, id);
            }
    }

    /** A wind sock on its pole at (a, b), its sock streaming along +a (dir 1) or -a (dir -1). */
    private void windSock(CityPlan plan, Built out, int a, int dir) {
        int b = RUN_B1 + 3, f = floor;
        for (int y = f; y <= f + 4; y++) put(plan, a, b, y, "minecraft:oak_fence");
        put(plan, a + dir, b, f + 4, "minecraft:orange_wool");
        put(plan, a + 2 * dir, b, f + 4, "minecraft:white_wool");
        put(plan, a + 3 * dir, b, f + 4, "minecraft:orange_wool");
        mark(out, "wind sock", a + dir, b, 4, "minecraft:orange_wool");
    }

    /**
     * CITY-22 (user 11-04 "然后再丰富一下机场的设施"): what an airfield of the time had besides its terminal. West of the band two
     * maintenance hangars under arched copper roofs, a fighter in each, and the fuel depot (three tanks in a bund, a pump house); east
     * the fire station with its hose tower and engine, two earth revetments with fighters, a heavy flak position, a searchlight, the
     * radio mast marked red and white with its hut, a weather station; light flak on the band's roof; fuel bowsers and a baggage
     * train on the apron; cars on the forecourt; a second wind sock; approach lights and hold lines (in the ground above). No flags,
     * no emblems.
     */
    private void facilities(CityPlan plan, Built out) {
        int f = floor, E = LEN;
        // west: the maintenance hangars facing the field, the fuel depot behind them, a bowser on the pad
        hangar(plan, out, SV_A0 + 2, SV_PAD + 1, 20, 22);
        hangar(plan, out, SV_A0 + 25, SV_PAD + 1, 20, 22);
        depot(plan, out, SV_A0 + 2, SV_A1 - 2, 92, SV_B1);
        truck(plan, out, "fuel bowser", SV_A1 - 12, FIELD + 1, "minecraft:white_concrete", false);
        // east: fire station and engine, revetments, flak, searchlight, radio, weather
        fireStation(plan, out, E - 62, 68);
        revetment(plan, out, E - 44, 76);
        revetment(plan, out, E - 64, 84);
        heavyFlak(plan, out, E - 40, 98);
        searchlight(plan, out, E - 21, 80);
        mast(plan, out, E - 26, 89, 40);
        box(plan, E - 28, E - 21, 96, 102, -1, -1, CONCRETE);                       // the radio hut
        for (int a = E - 28; a <= E - 21; a++)
            for (int b = 96; b <= 102; b++) {
                boolean edge = a == E - 28 || a == E - 21 || b == 96 || b == 102;
                for (int k = 0; k <= 3; k++) {
                    boolean door = b == 96 && a == E - 25 && k <= 1, win = edge && k == 2 && (b == 99 || a == E - 23);
                    put(plan, a, b, f + k, edge && !door ? (win ? PANE : STONE) : AIR);
                }
                put(plan, a, b, f + 4, CONCRETE);
                if (edge) put(plan, a, b, f + 5, PARAPET);
            }
        mark(out, "radio hut", E - 28, 96, 0, STONE);
        // the weather station: a white screen on its posts, an anemometer, a rain gauge
        put(plan, E - 25, 71, f, "minecraft:oak_fence");
        put(plan, E - 25, 71, f + 1, "minecraft:oak_fence");
        put(plan, E - 25, 71, f + 2, "minecraft:white_concrete");
        put(plan, E - 25, 71, f + 3, "minecraft:smooth_quartz_slab[type=bottom,waterlogged=false]");
        mark(out, "weather station", E - 25, 71, 2, "minecraft:white_concrete");
        for (int k = 0; k <= 4; k++) put(plan, E - 21, 71, f + k, "minecraft:oak_fence");
        put(plan, E - 21, 71, f + 5, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]");
        put(plan, E - 23, 74, f, "minecraft:cauldron");
        // light flak on the band's roof, two either side of the control room
        for (int s : new int[]{-75, -45, 45, 75}) {
            double t = s / R, r = R + DEPTH / 2;
            lightFlak(plan, out, (int) Math.round(AC - 0.5 + r * Math.sin(t)), (int) Math.round(BC - 0.5 + r * Math.cos(t)), BAND_TOP + 1);
        }
        // the apron: a fuel bowser by each inner airliner, a baggage train before the middle gate; the forecourt: cars
        truck(plan, out, "fuel bowser", (int) AC - 41, FIELD + 4, "minecraft:white_concrete", false);
        truck(plan, out, "fuel bowser", (int) AC + 40, FIELD + 4, "minecraft:white_concrete", false);
        baggage(plan, out, (int) AC + 4, 75);
        String[] paint = {"minecraft:black_concrete", "minecraft:gray_concrete", "minecraft:brown_concrete"};
        for (int i = 0; i < 3; i++) {
            car(plan, out, ENT_A0 + 3 + 3 * i, ENT_B1 + 3, paint[i]);
            car(plan, out, ENT_A1 - 4 - 3 * i, ENT_B1 + 3, paint[(i + 1) % 3]);
        }
        windSock(plan, out, LEN + extension - RUN_A0 - 16, -1);
    }

    /** A maintenance hangar of the 1930s, w along a and d deep from b0 (its open doors toward the field): limestone walls, an arched
     *  roof of green copper, glazing over the doors, a fighter inside and a workbench along the back. */
    private void hangar(CityPlan plan, Built out, int a0, int b0, int w, int d) {
        int f = floor, a1 = a0 + w - 1, b1 = b0 + d - 1;
        int[] top = new int[w];
        for (int i = 0; i < w; i++) { double t = (i + 0.5) / w; top[i] = 7 + (int) Math.round(5 * Math.sqrt(Math.max(0, 1 - (2 * t - 1) * (2 * t - 1)))); }
        for (int i = 0; i < w; i++) {
            int a = a0 + i, lo = Math.min(top[i], Math.min(i > 0 ? top[i - 1] : top[i], i < w - 1 ? top[i + 1] : top[i]));
            for (int b = b0; b <= b1; b++) {
                put(plan, a, b, f - 1, CONCRETE);
                boolean side = i == 0 || i == w - 1;
                for (int k = 0; k < top[i]; k++) {
                    String id = AIR;
                    if (side) id = k >= 3 && k <= 5 && Math.floorMod(b - b0, 3) == 1 && b != b0 && b != b1 ? PANE : STONE;
                    else if (b == b0) id = k <= 7 && i >= 2 && i <= w - 3 ? AIR : k >= 8 ? (Math.floorMod(i, 3) == 0 ? GRID : PANE) : STONE;
                    else if (b == b1) id = k >= 3 && k <= 5 && Math.floorMod(i, 4) == 2 ? PANE : STONE;
                    put(plan, a, b, f + k, id);
                }
                for (int k = lo; k <= top[i]; k++) put(plan, a, b, f + k, COPPER);
            }
        }
        int mid = a0 + w / 2;
        mark(out, "maintenance hangar", mid, b0 + d / 2, top[w / 2], COPPER);
        for (int b = b0 + 4; b < b1; b += 6) put(plan, mid, b, f + top[w / 2] - 1, "minecraft:lantern[hanging=true,waterlogged=false]");
        fighter(plan, out, mid, b0 + 5);
        String[] bench = {"minecraft:anvil[facing=" + facing(ux, uz) + "]", "minecraft:smithing_table", "minecraft:grindstone[face=floor,facing=" + facing(ux, uz) + "]",
                "minecraft:crafting_table", "minecraft:cauldron"};
        for (int i = 0; i < bench.length; i++) put(plan, a0 + 3 + 3 * i, b1 - 1, f, bench[i]);
        mark(out, "workshop", a0 + 6, b1 - 1, 0, "minecraft:smithing_table");
    }

    /** The fuel depot: a bund round it (its gate toward the field), three white tanks, a brick pump house, pipes between. */
    private void depot(CityPlan plan, Built out, int a0, int a1, int b0, int b1) {
        int f = floor, cb = (b0 + b1) / 2, gate = (a0 + a1) / 2;
        for (int a = a0; a <= a1; a++)
            for (int b = b0; b <= b1; b++) {
                put(plan, a, b, f - 1, "minecraft:gravel");
                if ((a == a0 || a == a1 || b == b0 || b == b1) && !(b == b0 && Math.abs(a - gate) <= 1)) put(plan, a, b, f, "minecraft:stone_brick_wall");
            }
        for (int i = 0; i < 3; i++) {
            int ca = a0 + 7 + 10 * i;
            ring(plan, ca, cb, 0, 3.3, -1, -1, CONCRETE, null);
            ring(plan, ca, cb, 2.3, 3.3, 0, 5, "minecraft:white_concrete", null);
            ring(plan, ca, cb, 2.3, 3.3, 3, 3, "minecraft:light_gray_concrete", null);
            ring(plan, ca, cb, 0, 2.3, 0, 5, AIR, null);
            ring(plan, ca, cb, 0, 3.3, 6, 6, "minecraft:smooth_stone_slab[type=bottom,waterlogged=false]", null);
            mark(out, "fuel tank", ca, cb - 3, 1, "minecraft:white_concrete");
            for (int a = ca + 4; a <= ca + 6; a++) put(plan, a, cb, f + 1, "minecraft:iron_bars");   // the pipe to the next
        }
        int p0 = a1 - 8;                                                            // the pump house
        for (int a = p0; a <= a1 - 2; a++)
            for (int b = cb - 3; b <= cb + 3; b++) {
                boolean edge = a == p0 || a == a1 - 2 || b == cb - 3 || b == cb + 3;
                for (int k = 0; k <= 3; k++) {
                    boolean door = b == cb - 3 && (a == p0 + 3) && k <= 1, win = edge && k == 2 && (b == cb || a == p0 + 5);
                    put(plan, a, b, f + k, edge && !door ? (win ? PANE : "minecraft:bricks") : AIR);
                }
                put(plan, a, b, f + 4, CONCRETE);
            }
        mark(out, "pump house", p0, cb, 0, "minecraft:bricks");
    }

    /** The fire station: red brick, two engine doors framed in red toward the field, a hose tower at the back corner, its engine out front. */
    private void fireStation(CityPlan plan, Built out, int a0, int b0) {
        int f = floor, w = 16, d = 12, a1 = a0 + w - 1, b1 = b0 + d - 1, top = 7;
        String brick = "minecraft:bricks", red = "minecraft:red_concrete";
        for (int a = a0; a <= a1; a++)
            for (int b = b0; b <= b1; b++) {
                put(plan, a, b, f - 1, CONCRETE);
                boolean edge = a == a0 || a == a1 || b == b0 || b == b1;
                boolean tower = a >= a1 - 3 && b >= b1 - 3, towerEdge = tower && (a == a1 - 3 || a == a1 || b == b1 - 3 || b == b1);
                int i = a - a0;
                boolean front = b == b0, door = front && (i >= 2 && i <= 6 || i >= 9 && i <= 13);
                boolean jamb = front && (i == 1 || i == 7 || i == 8 || i == 14);
                for (int k = 0; k < (tower ? 15 : top); k++) {
                    String id = AIR;
                    if (door && k <= 3) id = AIR;
                    else if (front && k <= 4 && (jamb || k == 4 && i >= 1 && i <= 14)) id = red;     // the doors framed in red
                    else if (towerEdge && k >= 9 && k <= 12 && (a == a1 - 1 || b == b1 - 1)) id = PANE;  // the hose tower's windows
                    else if (edge || towerEdge) id = !front && k >= 2 && k <= 3 && Math.floorMod(a + b, 3) == 0 ? PANE : brick;
                    put(plan, a, b, f + k, id);
                }
                put(plan, a, b, f + (tower ? 15 : top), CONCRETE);
                if (edge && !tower || towerEdge) put(plan, a, b, f + (tower ? 16 : top + 1), PARAPET);
            }
        mark(out, "fire station", a0 + 1, b0, 0, red);
        truck(plan, out, "fire engine", a0 + 3, FIELD + 1, red, true);
    }

    /** An earth revetment for a fighter (w 17 along a, d 13 deep from b0), open toward the field, its walls two high and sloped. */
    private void revetment(CityPlan plan, Built out, int a0, int b0) {
        int w = 17, d = 13, a1 = a0 + w - 1, b1 = b0 + d - 1;
        for (int a = a0; a <= a1; a++)
            for (int b = b0; b <= b1; b++) {
                boolean outer = a == a0 || a == a1 || b == b1, inner = !outer && (a == a0 + 1 || a == a1 - 1 || b == b1 - 1);
                if (outer) { put(plan, a, b, floor, "minecraft:dirt"); put(plan, a, b, floor + 1, GRASS); }
                else if (inner) put(plan, a, b, floor, GRASS);
                else put(plan, a, b, floor - 1, PAVE);
            }
        mark(out, "revetment", a0, b1, 1, GRASS);
        fighter(plan, out, a0 + w / 2, b0 + 3);
    }

    /** A single-engined fighter of the time, about 9 long and 11 across, in dull green, its nose toward the field at b0. */
    private void fighter(CityPlan plan, Built out, int ac, int b0) {
        int f = floor;
        String skin = "minecraft:green_terracotta", wing = "minecraft:smooth_stone_slab[type=top,waterlogged=false]";
        for (int b = b0; b <= b0 + 7; b++) put(plan, ac, b, f + 1, b == b0 ? "minecraft:gray_concrete" : skin);
        for (int da = -1; da <= 1; da++) put(plan, ac + da, b0 - 1, f + 1, "minecraft:iron_bars");   // the propeller
        put(plan, ac, b0 + 3, f + 2, "minecraft:glass");                                              // the canopy
        for (int a = ac - 5; a <= ac + 5; a++) if (a != ac) for (int b = b0 + 2; b <= b0 + 3; b++) put(plan, a, b, f, wing);
        put(plan, ac, b0 + 1, f, "minecraft:andesite_wall");                                          // the undercarriage
        for (int a = ac - 2; a <= ac + 2; a++) if (a != ac) put(plan, a, b0 + 7, f + 1, "minecraft:smooth_stone_slab[type=bottom,waterlogged=false]");
        put(plan, ac, b0 + 7, f + 2, skin);                                                           // the fin
        mark(out, "fighter", ac, b0 + 3, 2, "minecraft:glass");
    }

    /** A lorry 2 wide and 6 long, its cab toward the field at b0: a fuel bowser, or a fire engine with its ladder. */
    private void truck(CityPlan plan, Built out, String what, int a0, int b0, String body, boolean ladder) {
        int f = floor;
        for (int a = a0; a <= a0 + 1; a++) {
            for (int b = b0; b <= b0 + 5; b++) put(plan, a, b, f, b == b0 + 1 || b == b0 + 4 ? "minecraft:black_concrete" : "minecraft:gray_concrete");
            put(plan, a, b0, f + 1, "minecraft:glass");
            put(plan, a, b0, f + 2, ladder ? body : "minecraft:gray_concrete");
            for (int b = b0 + 1; b <= b0 + 5; b++) { put(plan, a, b, f + 1, b == b0 + 1 && !ladder ? "minecraft:gray_concrete" : body); put(plan, a, b, f + 2, b == b0 + 1 && !ladder ? "minecraft:gray_concrete" : body); }
        }
        if (ladder) for (int b = b0 + 1; b <= b0 + 5; b++) put(plan, a0, b, f + 3, "minecraft:iron_bars");
        mark(out, what, a0, b0 + 3, 2, body);
    }

    /** A saloon car of the 1930s, 2 wide and 4 long. */
    private void car(CityPlan plan, Built out, int a0, int b0, String paint) {
        for (int a = a0; a <= a0 + 1; a++) {
            for (int b = b0; b <= b0 + 3; b++) put(plan, a, b, floor, paint);
            put(plan, a, b0 + 1, floor + 1, "minecraft:black_stained_glass");
            put(plan, a, b0 + 2, floor + 1, "minecraft:black_stained_glass");
        }
        mark(out, "car", a0, b0 + 1, 1, "minecraft:black_stained_glass");
    }

    /** A baggage train along a from a0: a tug and three carts coupled by chains, luggage on them. */
    private void baggage(CityPlan plan, Built out, int a0, int b) {
        int f = floor;
        String chain = "minecraft:chain[axis=" + (ux != 0 ? "x" : "z") + ",waterlogged=false]", bed = "minecraft:spruce_slab[type=top,waterlogged=false]";
        put(plan, a0, b, f, "minecraft:gray_concrete");
        put(plan, a0 + 1, b, f, "minecraft:gray_concrete");
        put(plan, a0 + 1, b, f + 1, "minecraft:black_concrete");
        for (int i = 0; i < 3; i++) {
            int c = a0 + 3 + 3 * i;
            put(plan, c - 1, b, f, chain);
            put(plan, c, b, f, bed);
            put(plan, c + 1, b, f, bed);
            put(plan, c, b, f + 1, "minecraft:brown_wool");
            if (i != 1) put(plan, c + 1, b, f + 1, "minecraft:white_wool");
        }
        mark(out, "baggage train", a0 + 3, b, 1, "minecraft:brown_wool");
    }

    /** Light flak on the roof: a twin gun raised on its mount over a ring of sandbags, a box of rounds. */
    private void lightFlak(CityPlan plan, Built out, int ca, int cb, int k0) {
        ring(plan, ca, cb, 2, 3, k0, k0, SANDBAG, (a, b) -> b > cb && a == ca ? 1 : 0);
        String rod = "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]";
        put(plan, ca, cb, floor + k0, "minecraft:gray_concrete");
        for (int da = 0; da <= 1; da++) { put(plan, ca + da, cb, floor + k0 + 1, "minecraft:gray_concrete"); put(plan, ca + da, cb, floor + k0 + 2, rod); }
        put(plan, ca - 1, cb + 1, floor + k0, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
        mark(out, "light flak", ca, cb, k0 + 2, rod);
    }

    /** A heavy flak gun in its pit: a cruciform mount, a shield, the barrel raised toward the field, sandbags round, rounds ready. */
    private void heavyFlak(CityPlan plan, Built out, int ca, int cb) {
        int f = floor;
        String slab = "minecraft:smooth_stone_slab[type=bottom,waterlogged=false]", barrel = "minecraft:polished_basalt[axis=y]";
        ring(plan, ca, cb, 3.5, 4.5, 0, 1, SANDBAG, (a, b) -> b < cb && Math.abs(a - ca) <= 1 ? 1 : 0);
        ring(plan, ca, cb, 0, 3.5, -1, -1, PAVE, null);
        for (int r = 1; r <= 2; r++) for (int[] dd : new int[][]{{r, 0}, {-r, 0}, {0, r}, {0, -r}}) put(plan, ca + dd[0], cb + dd[1], f, slab);
        put(plan, ca, cb, f, "minecraft:gray_concrete");
        put(plan, ca, cb, f + 1, "minecraft:gray_concrete");
        put(plan, ca - 1, cb - 1, f + 1, "minecraft:gray_concrete");
        put(plan, ca + 1, cb - 1, f + 1, "minecraft:gray_concrete");
        for (int i = 1; i <= 4; i++) put(plan, ca, cb - i, f + 1 + i, barrel);
        put(plan, ca + 2, cb + 2, f, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
        put(plan, ca - 2, cb + 2, f, "minecraft:spruce_slab[type=bottom,waterlogged=false]");
        mark(out, "heavy flak", ca, cb - 4, 5, barrel);
    }

    private void searchlight(CityPlan plan, Built out, int ca, int cb) {
        ring(plan, ca, cb, 1.5, 2.5, 0, 0, SANDBAG, null);
        put(plan, ca, cb, floor, "minecraft:gray_concrete");
        put(plan, ca, cb, floor + 1, "minecraft:sea_lantern");
        mark(out, "searchlight", ca, cb, 1, "minecraft:sea_lantern");
    }

    /** The radio mast: a 3 x 3 lattice h high, its legs marked red and white every five, braced, a warning light and a spire on top. */
    private void mast(CityPlan plan, Built out, int a0, int b0, int h) {
        int f = floor;
        box(plan, a0, a0 + 2, b0, b0 + 2, -1, -1, CONCRETE);
        for (int k = 0; k < h; k++) {
            String leg = (k / 5) % 2 == 0 ? "minecraft:red_concrete" : "minecraft:white_concrete";
            for (int[] c : new int[][]{{0, 0}, {2, 0}, {0, 2}, {2, 2}}) put(plan, a0 + c[0], b0 + c[1], f + k, leg);
            if (k % 5 == 4) for (int[] c : new int[][]{{1, 0}, {1, 2}, {0, 1}, {2, 1}}) put(plan, a0 + c[0], b0 + c[1], f + k, "minecraft:iron_bars");
        }
        box(plan, a0, a0 + 2, b0, b0 + 2, h, h, CONCRETE);
        put(plan, a0 + 1, b0 + 1, f + h + 1, "minecraft:sea_lantern");
        for (int k = h + 2; k <= h + 5; k++) put(plan, a0 + 1, b0 + 1, f + k, "minecraft:iron_bars");
        put(plan, a0 + 1, b0 + 1, f + h + 6, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]");
        mark(out, "radio mast", a0 + 1, b0 + 1, h + 1, "minecraft:sea_lantern");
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
