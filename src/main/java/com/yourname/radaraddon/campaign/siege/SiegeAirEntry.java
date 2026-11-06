package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 (user 11-06 test: a siege IL-28 came in ON THE GROUND in the capital, wedged among the houses of a street): where a town's
 * fixed-wing siege aircraft (attack jets, bombers) may become real hulls. They are ordered in {@link #OUT_MIN}..{@link #OUT_MAX}
 * blocks out from the town centre at {@link #AGL} over the town's ground and fly in; while virtual they keep at least that cruise
 * height (an engaged virtual aircraft aimed 45 blocks over its player, so it sank to roof height over the town and was made there);
 * and one that is still inside {@link #OUT_MIN} or under the cruise floor when its hull is made is first put back out on its own bearing
 * and up to the floor ({@link #place}). Helicopters are not touched. Pure Java (tools/ai/test_siege_air_entry.py).
 */
public final class SiegeAirEntry {
    private SiegeAirEntry() {}

    /** Fixed-wing aircraft are made this far from the town centre (blocks), at this height over the town's ground. */
    public static final double OUT_MIN = 1500, OUT_MAX = 3000, AGL = 220;
    /** Never lower than this over the ground under them (where that ground is known: a loaded chunk). */
    public static final double AGL_MIN = 200;

    /** The lowest a town's fixed-wing aircraft flies or is made: the town's ground + AGL, and AGL_MIN over the ground under it (NaN: unknown). */
    public static double floor(double townGround, double groundUnder) {
        double f = townGround + AGL;
        return Double.isNaN(groundUnder) ? f : Math.max(f, groundUnder + AGL_MIN);
    }

    /** Where an order spawns one: bearing a (radians), r01 in [0, 1) picks the distance in OUT_MIN..OUT_MAX. {x, y, z}. */
    public static double[] order(double cx, double cz, double townGround, double a, double r01) {
        double r = OUT_MIN + Math.max(0, Math.min(1, r01)) * (OUT_MAX - OUT_MIN);
        return new double[]{cx + Math.cos(a) * r, townGround + AGL, cz + Math.sin(a) * r};
    }

    /**
     * Where a hull may be made for one now at (px, py, pz): unchanged when it is OUT_MIN or more out and at the floor or above; else
     * put out to OUT_MIN + r01 x (OUT_MAX - OUT_MIN) on its bearing from the centre (straight over the centre: bearing 0) and/or up to
     * the floor. groundUnder: the ground under (px, pz) when known, else NaN (once moved out, only the town's ground is used). {x, y, z}.
     */
    public static double[] place(double cx, double cz, double townGround, double px, double py, double pz, double groundUnder, double r01) {
        double dx = px - cx, dz = pz - cz, h = Math.hypot(dx, dz), x = px, z = pz, under = groundUnder;
        if (h < OUT_MIN) {
            double ux = h < 1 ? 1 : dx / h, uz = h < 1 ? 0 : dz / h, r = OUT_MIN + Math.max(0, Math.min(1, r01)) * (OUT_MAX - OUT_MIN);
            x = cx + ux * r;
            z = cz + uz * r;
            under = Double.NaN;
        }
        return new double[]{x, Math.max(py, floor(townGround, under)), z};
    }

    /** It must be moved before its hull is made. */
    public static boolean misplaced(double cx, double cz, double townGround, double px, double py, double pz, double groundUnder) {
        return Math.hypot(px - cx, pz - cz) < OUT_MIN || py < floor(townGround, groundUnder);
    }
}
