package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-4B3 (B3 / B4): firing positions - a cell covered from the threat (SoldierCover.covered) with a lean-out cell beside it
 * along the wall that covers it: the wall toward the threat on the x side -> lean out at z +-1; on the z side -> x +-1; only a
 * diagonal block -> none. The lean-out cell must be standable, not covered, and have a clear chest-high line toward the threat
 * for up to LINE blocks (every half block a free cell; an unloaded chunk blocks). Searches: a fan (move-up / flank spots) and the
 * nearest one all round (an exposed soldier's way to cover), both skipping cells claimed by squad mates. Pure Java, top-level.
 */
public final class SoldierFirePos {
    public static final int FAN_CELLS = 80, NEAR_CELLS = 170;
    public static final double LINE = 6, FAN_HALF = 45;
    private static final int[] FLOORS = {0, 1, -1};

    private SoldierFirePos() {}

    /** The lean-out cell {x, y, z} of the firing position at (x, y, z) against (tx, tz), or null when it is none. */
    public static int[] side(SoldierGround g, int x, int y, int z, double tx, double tz) {
        if (!SoldierCover.covered(g, x, y, z, tx, tz)) return null;
        double dx = tx - (x + .5), dz = tz - (z + .5);
        int sx = (int) Math.signum(Math.abs(dx) >= Math.abs(dz) * 0.4 ? dx : 0), sz = (int) Math.signum(Math.abs(dz) >= Math.abs(dx) * 0.4 ? dz : 0);
        boolean wallX = sx != 0 && g.solid(x + sx, y + 1, z), wallZ = sz != 0 && g.solid(x, y + 1, z + sz);
        int[][] cands = new int[4][];
        int n = 0;
        if (wallX) { cands[n++] = new int[]{x, z + 1}; cands[n++] = new int[]{x, z - 1}; }
        if (wallZ) { cands[n++] = new int[]{x + 1, z}; cands[n++] = new int[]{x - 1, z}; }
        int[] best = null;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            int cx = cands[i][0], cz = cands[i][1];
            for (int oy : FLOORS) {
                int cy = y + oy;
                if (!g.standable(cx, cy, cz)) continue;
                if (!SoldierCover.covered(g, cx, cy, cz, tx, tz) && clearLine(g, cx + .5, cy + 1.5, cz + .5, tx, tz, LINE)) {
                    double d = Math.hypot(tx - (cx + .5), tz - (cz + .5));
                    if (d < bestD) { bestD = d; best = new int[]{cx, cy, cz}; }
                }
                break;
            }
        }
        return best;
    }

    /**
     * SOLDIER-ANIM-P: both lean-out cells of the firing position at (x, y, z) against (tx, tz), by the side of the line to the
     * threat they lie on: {left, right} (left = -1: the peekPoint side -1), each {x, y, z} or null. Same rules as side().
     */
    public static int[][] sides(SoldierGround g, int x, int y, int z, double tx, double tz) {
        int[][] out = new int[2][];
        if (!SoldierCover.covered(g, x, y, z, tx, tz)) return out;
        double dx = tx - (x + .5), dz = tz - (z + .5);
        int sx = (int) Math.signum(Math.abs(dx) >= Math.abs(dz) * 0.4 ? dx : 0), sz = (int) Math.signum(Math.abs(dz) >= Math.abs(dx) * 0.4 ? dz : 0);
        boolean wallX = sx != 0 && g.solid(x + sx, y + 1, z), wallZ = sz != 0 && g.solid(x, y + 1, z + sz);
        int[][] cands = new int[4][];
        int n = 0;
        if (wallX) { cands[n++] = new int[]{x, z + 1}; cands[n++] = new int[]{x, z - 1}; }
        if (wallZ) { cands[n++] = new int[]{x + 1, z}; cands[n++] = new int[]{x - 1, z}; }
        for (int i = 0; i < n; i++) {
            int cx = cands[i][0], cz = cands[i][1];
            for (int oy : FLOORS) {
                int cy = y + oy;
                if (!g.standable(cx, cy, cz)) continue;
                if (!SoldierCover.covered(g, cx, cy, cz, tx, tz) && clearLine(g, cx + .5, cy + 1.5, cz + .5, tx, tz, LINE)) {
                    // peekPoint's side: offset (-uz * side, ux * side) from the soldier, u toward the threat
                    double ox = cx - x, oz = cz - z, cross = -dz * ox + dx * oz;
                    int k = cross >= 0 ? 1 : 0;
                    if (out[k] == null) out[k] = new int[]{cx, cy, cz};
                }
                break;
            }
        }
        return out;
    }

    public static boolean is(SoldierGround g, int x, int y, int z, double tx, double tz) {
        return side(g, x, y, z, tx, tz) != null;
    }

    /** Chest-high line from (ox, oy, oz) toward (tx, tz), up to max blocks (or the target): every half block a free, loaded cell. */
    public static boolean clearLine(SoldierGround g, double ox, double oy, double oz, double tx, double tz, double max) {
        double dx = tx - ox, dz = tz - oz, d = Math.hypot(dx, dz);
        if (d < 1e-6) return true;
        double len = Math.min(max, d), ux = dx / d, uz = dz / d;
        int y = (int) Math.floor(oy);
        for (double s = 0.5; s <= len + 1e-9; s += 0.5) {
            int cx = (int) Math.floor(ox + ux * s), cz = (int) Math.floor(oz + uz * s);
            if (!g.loaded(cx, cz) || g.solid(cx, y, cz)) return false;
        }
        return true;
    }

    /** The first standable floor (same, one up, one down) of a column that is a firing position, or null. */
    private static int[] at(SoldierGround g, int cx, int y, int cz, double tx, double tz) {
        for (int oy : FLOORS) {
            int cy = y + oy;
            if (!g.standable(cx, cy, cz)) continue;
            return is(g, cx, cy, cz, tx, tz) ? new int[]{cx, cy, cz} : null;
        }
        return null;
    }

    /**
     * The best firing position against (tx, tz) among the columns within FAN_HALF degrees of (dirX, dirZ) and rMin..rMax from
     * (x, z), not claimed by a squad mate (claims may be null); scored by the distance from the ideal spot ((rMin + rMax) / 2
     * along the direction). used[0]: columns looked at (at most FAN_CELLS).
     */
    public static int[] fan(SoldierGround g, int x, int y, int z, double dirX, double dirZ, double rMin, double rMax, double tx, double tz,
                            SoldierClaims claims, int member, long now, int[] used) {
        used[0] = 0;
        double dl = Math.hypot(dirX, dirZ);
        if (rMax < rMin || !(dl > 0)) return null;
        double ux = dirX / dl, uz = dirZ / dl, cosHalf = Math.cos(Math.toRadians(FAN_HALF)), mid = (rMin + rMax) / 2;
        double ix = x + .5 + ux * mid, iz = z + .5 + uz * mid;
        int r = (int) Math.ceil(rMax), looked = 0;
        int[] best = null;
        double bestScore = Double.MAX_VALUE;
        for (int ox = -r; ox <= r && looked < FAN_CELLS; ox++) {
            for (int oz = -r; oz <= r && looked < FAN_CELLS; oz++) {
                double d = Math.sqrt(ox * ox + oz * oz);
                if (d < rMin || d > rMax || (ox * ux + oz * uz) < d * cosHalf - 1e-9) continue;
                looked++;
                int cx = x + ox, cz = z + oz;
                if (claims != null && !claims.free(cx + .5, cz + .5, member, now)) continue;
                int[] c = at(g, cx, y, cz, tx, tz);
                if (c == null) continue;
                double score = Math.hypot(cx + .5 - ix, cz + .5 - iz) + Math.abs(c[1] - y);
                if (score < bestScore) { bestScore = score; best = c; }
            }
        }
        used[0] = looked;
        return best;
    }

    /**
     * The nearest firing position against (tx, tz) all round within r of (x, z), not claimed by a squad mate: rings outward, the
     * first ring with one wins (its nearest); at most NEAR_CELLS columns. used[0]: columns looked at.
     */
    public static int[] near(SoldierGround g, int x, int y, int z, double tx, double tz, int r, SoldierClaims claims, int member, long now, int[] used) {
        int looked = 0;
        for (int ring = 0; ring <= r && looked < NEAR_CELLS; ring++) {
            int[] best = null;
            double bestD = Double.MAX_VALUE;
            for (int ox = -ring; ox <= ring && looked < NEAR_CELLS; ox++) {
                for (int oz = -ring; oz <= ring && looked < NEAR_CELLS; oz++) {
                    if (Math.max(Math.abs(ox), Math.abs(oz)) != ring) continue;
                    looked++;
                    int cx = x + ox, cz = z + oz;
                    if (claims != null && !claims.free(cx + .5, cz + .5, member, now)) continue;
                    int[] c = at(g, cx, y, cz, tx, tz);
                    if (c == null) continue;
                    double d = Math.hypot(ox, oz);
                    if (d < bestD) { bestD = d; best = c; }
                }
            }
            if (best != null) { used[0] = looked; return best; }
        }
        used[0] = looked;
        return null;
    }
}
