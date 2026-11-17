package com.yourname.radaraddon.hullwalk;

/**
 * Shared (PA-1 card 3.2-2a, review K2 / N2; crew boarding): way points to walk around a parked hull in the world. Vanilla pathfinding goes straight
 * through a VS hull (TK-019; P1 container video 11-17), so the world leg first walks to the corners of the hull's box widened by
 * a margin. Points are {x, y, z} with y ignored; boxes are {x, y, z} min / max. Pure, top-level.
 * <p>
 * Corners, not edge midpoints: the line between two neighbouring edge midpoints cuts across the box ({@code CrewApproach
 * .candidates} returns midpoints).
 */
public final class HullDetour {
    private HullDetour() {}

    /**
     * The corners (as {x, z}) to pass, in order, going from {@code p} to {@code t} around the box widened by {@code margin};
     * empty when the straight segment p-t does not enter the (unwidened) box. The shorter way round is taken.
     */
    public static double[][] around(double[] min, double[] max, double margin, double[] p, double[] t) {
        double bx0 = Math.min(min[0], max[0]), bx1 = Math.max(min[0], max[0]);
        double bz0 = Math.min(min[2], max[2]), bz1 = Math.max(min[2], max[2]);
        if (!crosses(bx0, bz0, bx1, bz1, p[0], p[2], t[0], t[2])) return new double[0][];
        double x0 = bx0 - margin, x1 = bx1 + margin, z0 = bz0 - margin, z1 = bz1 + margin;
        double[][] corner = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};
        double w = x1 - x0, hgt = z1 - z0, per = 2 * (w + hgt);
        double[] cs = {0, w, w + hgt, 2 * w + hgt};
        double sp = perimeter(x0, z0, x1, z1, p[0], p[2]), st = perimeter(x0, z0, x1, z1, t[0], t[2]);
        double[][] fwd = between(corner, cs, per, sp, st, true), back = between(corner, cs, per, sp, st, false);
        return length(p, fwd, t) <= length(p, back, t) ? fwd : back;
    }

    /** Arc position on the widened rectangle (c0 -> c1 -> c2 -> c3) of the point's nearest boundary point. */
    static double perimeter(double x0, double z0, double x1, double z1, double x, double z) {
        double cx = Math.max(x0, Math.min(x1, x)), cz = Math.max(z0, Math.min(z1, z));
        double w = x1 - x0, h = z1 - z0;
        double dS = cz - z0, dE = x1 - cx, dN = z1 - cz, dW = cx - x0;   // distance of the clamped point to each edge
        double m = Math.min(Math.min(dS, dE), Math.min(dN, dW));
        if (m == dS) return cx - x0;                 // edge c0 -> c1 (z = z0)
        if (m == dE) return w + (cz - z0);           // edge c1 -> c2 (x = x1)
        if (m == dN) return w + h + (x1 - cx);       // edge c2 -> c3 (z = z1)
        return 2 * w + h + (z1 - cz);                // edge c3 -> c0 (x = x0)
    }

    private static double[][] between(double[][] corner, double[] cs, double per, double sp, double st, boolean forward) {
        double span = forward ? mod(st - sp, per) : mod(sp - st, per);
        double[][] tmp = new double[4][];
        int n = 0;
        for (int step = 0; step < 4; step++) {
            // corners in travel order from sp
            int best = -1;
            double bestD = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 4; i++) {
                double d = forward ? mod(cs[i] - sp, per) : mod(sp - cs[i], per);
                if (d <= 1e-9 || d >= span - 1e-9) continue;
                boolean used = false;
                for (int j = 0; j < n; j++) if (tmp[j] == corner[i]) used = true;
                if (!used && d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            if (best < 0) break;
            tmp[n++] = corner[best];
        }
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) out[i] = new double[]{tmp[i][0], tmp[i][1]};
        return out;
    }

    private static double mod(double a, double m) {
        double r = a % m;
        return r < 0 ? r + m : r;
    }

    static double length(double[] p, double[][] via, double[] t) {
        double len = 0, px = p[0], pz = p[2];
        for (double[] c : via) {
            len += Math.hypot(c[0] - px, c[1] - pz);
            px = c[0];
            pz = c[1];
        }
        return len + Math.hypot(t[0] - px, t[2] - pz);
    }

    /** Whether the segment (ax,az)-(bx,bz) passes through the open interior of the box (Liang-Barsky clip). */
    public static boolean crosses(double x0, double z0, double x1, double z1, double ax, double az, double bx, double bz) {
        double e = 1e-6;
        x0 += e;
        z0 += e;
        x1 -= e;
        z1 -= e;
        double dx = bx - ax, dz = bz - az, lo = 0, hi = 1;
        double[] pp = {-dx, dx, -dz, dz}, qq = {ax - x0, x1 - ax, az - z0, z1 - az};
        for (int i = 0; i < 4; i++) {
            if (pp[i] == 0) {
                if (qq[i] < 0) return false;
                continue;
            }
            double r = qq[i] / pp[i];
            if (pp[i] < 0) lo = Math.max(lo, r);
            else hi = Math.min(hi, r);
            if (lo > hi) return false;
        }
        return true;
    }
}
