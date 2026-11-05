package com.yourname.radaraddon.campaign.city;

import java.util.HashSet;
import java.util.Set;

/**
 * CITY-24 (user 11-05 "首都带一个中央广场 一个地标 类似于巴黎一样 或者柏林"): the capital's landmark in the middle of its round square,
 * standing across the main street's straight axis so the street runs through its middle opening:
 * <ul>
 * <li>{@link #ARC}, after the Arc de Triomphe at the Etoile in Paris: a block 29 x 15 and 33 high, one great arch 11 wide over the
 * street, a small arch through each pier across it, sculpture panels on the piers, the entablature with its projecting cornice and
 * the attic with its band of shields;</li>
 * <li>{@link #GATE}, after the Brandenburg Gate in Berlin: 39 x 9, six Doric piers with their columns making five passages (the
 * middle one 11 wide for the street, the others 4), the entablature with triglyphs, the stepped attic and the quadriga in copper
 * on top, the goddess with her staff.</li>
 * </ul>
 * Built in a frame on the axis: v along the street (ax, az, a compass direction), u across it; (0, 0) on the street's middle line.
 */
final class CityMonuments {
    private CityMonuments() {
    }

    static final int ARC = 0, GATE = 1;
    static final String[] NAMES = {"arc", "gate"};

    /** Half the width across the street, half the depth along it: the monument's footprint is |u| <= HALF_U, |v| <= HALF_V. */
    static int halfU(int design) {
        return design == ARC ? 14 : 19;
    }

    static int halfV(int design) {
        return design == ARC ? 7 : 4;
    }

    /** How far from its middle its footprint reaches (the far side of its corner cells; the cornice overhangs above the street). */
    static double reach(int design) {
        return Math.hypot(halfU(design) + 0.5, halfV(design) + 0.5);
    }

    static int x(int x0, int ax, int az, int u, int v) {
        return x0 - az * u + ax * v;
    }

    static int z(int z0, int ax, int az, int u, int v) {
        return z0 + ax * u + az * v;
    }

    /**
     * Builds the monument on the square's paving at {@code lev} (its blocks from lev + 1 up); returns the cells it stands on (no
     * one walks there: not part of the square). The passages - the street's opening and the side arches - stay the square's.
     */
    static Set<Long> build(int design, CityPlan plan, int x0, int z0, int lev, int ax, int az, boolean quartz) {
        String wall = quartz ? "minecraft:smooth_quartz" : "minecraft:smooth_sandstone";
        String band = quartz ? "minecraft:quartz_bricks" : "minecraft:cut_sandstone";
        String carve = quartz ? "minecraft:chiseled_quartz_block" : "minecraft:chiseled_sandstone";
        String slabTop = quartz ? "minecraft:smooth_quartz_slab[type=top]" : "minecraft:smooth_sandstone_slab[type=top]";
        String slabLow = quartz ? "minecraft:smooth_quartz_slab[type=bottom]" : "minecraft:smooth_sandstone_slab[type=bottom]";
        Set<Long> stands = new HashSet<>();
        int hu = halfU(design), hv = halfV(design);
        for (int u = -hu - 1; u <= hu + 1; u++)
            for (int v = -hv - 1; v <= hv + 1; v++) {
                int x = x(x0, ax, az, u, v), z = z(z0, ax, az, u, v);
                boolean in = Math.abs(u) <= hu && Math.abs(v) <= hv;
                for (int y = 0; y <= 40; y++) {
                    String id = design == ARC ? arc(u, v, y, in, wall, band, carve, slabTop, slabLow) : gate(u, v, y, in, wall, band, carve, slabTop, slabLow);
                    if (id != null) plan.set(x, lev + 1 + y, z, id);
                }
                if (in && !open(design, u, v, 0)) stands.add(CityPlan.cell(x, z));
            }
        if (design == GATE) quadriga(plan, x0, z0, lev + 1 + 21, ax, az);
        return stands;
    }

    /** The column (u, v) is open at height y (a passage). */
    static boolean open(int design, int u, int v, int y) {
        if (design == ARC) {
            if (Math.abs(u) <= 5 && (y < 12 || u * u + (y - 12) * (y - 12) <= 30.25)) return true;           // the great arch over the street
            return Math.abs(v) <= 2 && (y < 6 || v * v + (y - 6) * (y - 6) <= 6.76);                          // the small arches across the piers
        }
        int a = Math.abs(u);
        if (a <= 5) return y <= 12;                                                                            // the middle passage
        return (a >= 8 && a <= 11 || a >= 14 && a <= 17) && y <= 10;                                           // the four side passages
    }

    private static String arc(int u, int v, int y, boolean in, String wall, String band, String carve, String slabTop, String slabLow) {
        int au = Math.abs(u), av = Math.abs(v);
        if (!in) return y == 23 ? slabTop : null;                                                              // the projecting cornice
        if (open(ARC, u, v, y)) return CityPlan.AIR;
        if (y > 32) return null;
        boolean face = av == 7 || au == 14;
        // the archivolts: a carved ring round each arch's opening
        if (au <= 6 && y >= 12 && u * u + (y - 12) * (y - 12) <= 6.6 * 6.6 && av <= 7) return carve;
        if (au >= 6 && av <= 3 && y >= 6 && y <= 10 && v * v + (y - 6) * (y - 6) <= 3.6 * 3.6) return carve;
        if (open(ARC, u, v, y - 1)) return (u + v) % 2 == 0 ? carve : band;                                  // the coffered soffit
        if (y == 0) return band;                                                                               // the plinth
        if (y == 11) return band;                                                                              // the impost course
        if (face && av == 7 && au >= 8 && au <= 12 && y >= 2 && y <= 9)                                     // the sculpture panels on the piers
            return au == 8 || au == 12 || y == 2 || y == 9 ? band : carve;
        if (face && av == 7 && au >= 6 && au <= 8 && y >= 15 && y <= 18) return carve;                       // the Victories in the spandrels
        if (y == 21) return band;                                                                              // the architrave
        if (y == 22) return face && (u + v) % 3 == 0 ? carve : wall;                                          // the frieze
        if (y == 23) return band;                                                                              // the cornice
        if (y == 27 && face && (au + av) % 2 == 0) return carve;                                              // the attic's shields
        if (y == 31) return band;
        if (y == 32) return au == 14 || av == 7 ? slabLow : null;                                             // the parapet round the roof
        return wall;
    }

    private static String gate(int u, int v, int y, boolean in, String wall, String band, String carve, String slabTop, String slabLow) {
        int au = Math.abs(u), av = Math.abs(v);
        if (!in) return y == 15 ? slabTop : null;                                                              // the projecting cornice
        if (open(GATE, u, v, y)) return CityPlan.AIR;
        boolean face = av == 4;
        if (y <= 12) {                                                                                         // the piers: Doric columns at both faces, walls between
            if (y == 0) return band;
            if (av >= 3) return y >= 11 ? carve : (y % 2 == 0 ? wall : band);                                 // the columns: base, fluted shaft, capital
            return wall;
        }
        if (y == 13) return band;                                                                              // the architrave
        if (y == 14) return face && Math.floorMod(u, 3) == 0 ? carve : wall;                                  // triglyphs and metopes
        if (y == 15) return band;                                                                              // the cornice
        if (au <= 15 && y <= 18) {                                                                             // the attic
            if (y == 17 && face && au <= 9) return carve;                                                      // its relief
            return y == 18 ? band : wall;
        }
        if (au <= 10 && y <= 20) return y == 20 ? band : wall;                                                // the raised middle under the quadriga
        return null;
    }

    /**
     * The quadriga on the gate (copper, weathered green): four horses abreast drawing the chariot outward along the axis, the
     * goddess standing in it with her staff, its top gilt. {@code y0}: the level of the attic's top.
     */
    private static void quadriga(CityPlan plan, int x0, int z0, int y0, int ax, int az) {
        String cu = "minecraft:waxed_oxidized_copper", cut = "minecraft:waxed_oxidized_cut_copper";
        for (int u = -5; u <= 5; u++) for (int v = -3; v <= 3; v++) set(plan, x0, z0, ax, az, u, v, y0, "minecraft:cut_sandstone");   // the plinth
        for (int u : new int[]{-3, -1, 1, 3}) {                                                                // the horses
            for (int v : new int[]{0, 2}) set(plan, x0, z0, ax, az, u, v, y0 + 1, cut);                       // legs
            for (int v = 0; v <= 2; v++) set(plan, x0, z0, ax, az, u, v, y0 + 2, cu);                          // body
            set(plan, x0, z0, ax, az, u, 3, y0 + 3, cu);                                                       // neck
            set(plan, x0, z0, ax, az, u, 3, y0 + 4, cut);                                                      // head
        }
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= -1; v++) set(plan, x0, z0, ax, az, u, v, y0 + 1, cu);   // the chariot
        for (int u : new int[]{-2, 2}) set(plan, x0, z0, ax, az, u, -1, y0 + 2, cut);
        for (int y = 2; y <= 5; y++) set(plan, x0, z0, ax, az, 0, -1, y0 + y, cu);                             // the goddess
        set(plan, x0, z0, ax, az, 0, -1, y0 + 6, cut);
        for (int u : new int[]{-1, 1}) for (int y = 4; y <= 5; y++) set(plan, x0, z0, ax, az, u, -2, y0 + y, cut);   // her wings
        for (int y = 2; y <= 8; y++) set(plan, x0, z0, ax, az, 1, 0, y0 + y, "minecraft:lightning_rod[facing=up]");   // her staff
        set(plan, x0, z0, ax, az, 1, 0, y0 + 9, "minecraft:gold_block");                                       // its wreath
    }

    private static void set(CityPlan plan, int x0, int z0, int ax, int az, int u, int v, int y, String id) {
        plan.set(x(x0, ax, az, u, v), y, z(z0, ax, az, u, v), id);
    }
}
