package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: cover near a soldier. A cell is cover from a threat when the cell next to it toward the threat is solid at chest
 * height (feet + 1): a wall, a sandbag stack, a crate. Search a small square round the soldier (at most {@link #MAX_CELLS} cells,
 * one floor up or down), prefer the nearest cover that does not take the soldier away from the squad's point. Pure Java, top-level.
 */
public final class SoldierCover {
    public static final int RADIUS = 10, MAX_CELLS = 317;
    /** Same floor first, then one up, then one down. */
    private static final int[] FLOORS = {0, 1, -1};

    private SoldierCover() {}

    /** Behind something solid toward (tx, tz) when standing at (x, y, z). */
    public static boolean covered(SoldierGround g, int x, int y, int z, double tx, double tz) {
        double dx = tx - (x + .5), dz = tz - (z + .5);
        if (dx * dx + dz * dz < 4) return false;   // threat on top of us: no wall helps
        int sx = (int) Math.signum(Math.abs(dx) >= Math.abs(dz) * 0.4 ? dx : 0), sz = (int) Math.signum(Math.abs(dz) >= Math.abs(dx) * 0.4 ? dz : 0);
        if (sx != 0 && (g.solid(x + sx, y + 1, z) || g.lowCover(x + sx, y, z))) return true;
        if (sz != 0 && (g.solid(x, y + 1, z + sz) || g.lowCover(x, y, z + sz))) return true;
        return sx != 0 && sz != 0 && (g.solid(x + sx, y + 1, z + sz) || g.lowCover(x + sx, y, z + sz));
    }

    /**
     * The best cover cell {x, y, z} within RADIUS of (x, y, z) against a threat at (tx, tz), or null. Score: distance from the
     * soldier plus half the distance from the squad point (gx, gz) when there is one (hasGoal).
     */
    public static int[] find(SoldierGround g, int x, int y, int z, double tx, double tz, boolean hasGoal, double gx, double gz) {
        int[] best = null;
        double bestScore = Double.MAX_VALUE;
        int looked = 0;
        for (int r = 0; r <= RADIUS && looked < MAX_CELLS; r++) {
            for (int ox = -r; ox <= r && looked < MAX_CELLS; ox++) {
                for (int oz = -r; oz <= r && looked < MAX_CELLS; oz++) {
                    if (Math.max(Math.abs(ox), Math.abs(oz)) != r) continue;   // ring r only
                    if (ox * ox + oz * oz > RADIUS * RADIUS) continue;
                    looked++;
                    for (int oy : FLOORS) {
                        int cx = x + ox, cy = y + oy, cz = z + oz;
                        if (!g.standable(cx, cy, cz) || !covered(g, cx, cy, cz, tx, tz)) continue;
                        double score = Math.sqrt(ox * ox + oz * oz) + Math.abs(oy);
                        if (hasGoal) score += 0.5 * Math.hypot(cx + .5 - gx, cz + .5 - gz);
                        if (score < bestScore) { bestScore = score; best = new int[]{cx, cy, cz}; }
                        break;
                    }
                }
            }
            if (best != null && r >= 2) break;   // nearest ring with cover (look one ring past the soldier's own)
        }
        return best;
    }

    /** SOLDIER-4B1: at most this many columns looked at by one fan search; its half angle (degrees). */
    public static final int FAN_CELLS = 80;
    public static final double FAN_HALF = 45;

    /**
     * SOLDIER-4B1 (PL-022 #4): the best cover cell {x, y, z} against (tx, tz) among the columns whose centre is within FAN_HALF
     * degrees of the direction (dirX, dirZ) from (x, z) and rMin..rMax away; or null. Every such column (at most FAN_CELLS) is
     * looked at - same floor, one up, one down - and the one nearest the ideal spot ((rMin + rMax) / 2 along the direction)
     * wins. used[0]: columns looked at. rMax < rMin: null, nothing looked at.
     */
    public static int[] fan(SoldierGround g, int x, int y, int z, double dirX, double dirZ, double rMin, double rMax, double tx, double tz, int[] used) {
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
                if (d < rMin || d > rMax || (ox * ux + oz * uz) < d * cosHalf - 1e-9) continue;   // the 45-degree edge counts
                looked++;
                for (int oy : FLOORS) {
                    int cx = x + ox, cy = y + oy, cz = z + oz;
                    if (!g.standable(cx, cy, cz) || !covered(g, cx, cy, cz, tx, tz)) continue;
                    double score = Math.hypot(cx + .5 - ix, cz + .5 - iz) + Math.abs(oy);
                    if (score < bestScore) { bestScore = score; best = new int[]{cx, cy, cz}; }
                    break;
                }
            }
        }
        used[0] = looked;
        return best;
    }

    /** SOLDIER-4B1: the fan's cover, else the old search round (aheadX, y, aheadZ). */
    public static int[] ahead(SoldierGround g, int x, int y, int z, double dirX, double dirZ, double rMin, double rMax, double tx, double tz,
                              int aheadX, int aheadZ, int[] used) {
        int[] c = fan(g, x, y, z, dirX, dirZ, rMin, rMax, tx, tz, used);
        return c != null ? c : find(g, aheadX, y, aheadZ, tx, tz, false, 0, 0);
    }
}
