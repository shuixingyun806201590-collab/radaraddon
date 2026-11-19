package com.yourname.radaraddon.crew;

/**
 * CREW-P1: where a crew member walks to before climbing on. Pure. Works on the horizontal plane only (x, z): the vehicle's world
 * box is widened by {@link CrewRules#APPROACH_MARGIN} and the point on that widened edge closest to the seat is the target. The
 * height is left to the Minecraft side, which snaps it to standable ground (card 3.2-4). Shipyard coordinates are refused.
 */
public final class CrewApproach {
    private CrewApproach() {}

    /**
     * @param min  vehicle world box min {x, y, z}
     * @param max  vehicle world box max {x, y, z}
     * @param seat seat world point {x, y, z}
     * @return {x, z} on the widened box edge nearest the seat, or null if any input is not a world point
     */
    public static double[] approach(double[] min, double[] max, double[] seat) {
        if (!CrewRules.inWorld(min) || !CrewRules.inWorld(max) || !CrewRules.inWorld(seat)) return null;
        double m = CrewRules.APPROACH_MARGIN;
        double x0 = Math.min(min[0], max[0]) - m, x1 = Math.max(min[0], max[0]) + m;
        double z0 = Math.min(min[2], max[2]) - m, z1 = Math.max(min[2], max[2]) + m;
        double sx = seat[0], sz = seat[2];
        boolean inside = sx > x0 && sx < x1 && sz > z0 && sz < z1;
        if (!inside) return new double[]{clamp(sx, x0, x1), clamp(sz, z0, z1)};
        // inside the widened box: leave through the nearest edge; ties go -x, +x, -z, +z (deterministic)
        double dxl = sx - x0, dxh = x1 - sx, dzl = sz - z0, dzh = z1 - sz;
        double best = Math.min(Math.min(dxl, dxh), Math.min(dzl, dzh));
        if (dxl == best) return new double[]{x0, sz};
        if (dxh == best) return new double[]{x1, sz};
        if (dzl == best) return new double[]{sx, z0};
        return new double[]{sx, z1};
    }

    /** The four widened-edge midpoints (-x, +x, -z, +z): fallbacks when the nearest point has no footing. Null if not world points. */
    public static double[][] candidates(double[] min, double[] max) {
        if (!CrewRules.inWorld(min) || !CrewRules.inWorld(max)) return null;
        double m = CrewRules.APPROACH_MARGIN;
        double x0 = Math.min(min[0], max[0]) - m, x1 = Math.max(min[0], max[0]) + m;
        double z0 = Math.min(min[2], max[2]) - m, z1 = Math.max(min[2], max[2]) + m;
        double cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
        return new double[][]{{x0, cz}, {x1, cz}, {cx, z0}, {cx, z1}};
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
