package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: cover near a soldier. A cell is cover from a threat when the cell next to it toward the threat is solid at chest
 * height (feet + 1): a wall, a sandbag stack, a crate. Search a small square round the soldier (at most {@link #MAX_CELLS} cells,
 * one floor up or down), prefer the nearest cover that does not take the soldier away from the squad's point. Pure Java, top-level.
 */
public final class SoldierCover {
    public static final int RADIUS = 6, MAX_CELLS = 170;
    /** Same floor first, then one up, then one down. */
    private static final int[] FLOORS = {0, 1, -1};

    private SoldierCover() {}

    /** Behind something solid toward (tx, tz) when standing at (x, y, z). */
    public static boolean covered(SoldierGround g, int x, int y, int z, double tx, double tz) {
        double dx = tx - (x + .5), dz = tz - (z + .5);
        if (dx * dx + dz * dz < 4) return false;   // threat on top of us: no wall helps
        int sx = (int) Math.signum(Math.abs(dx) >= Math.abs(dz) * 0.4 ? dx : 0), sz = (int) Math.signum(Math.abs(dz) >= Math.abs(dx) * 0.4 ? dz : 0);
        if (sx != 0 && g.solid(x + sx, y + 1, z)) return true;
        if (sz != 0 && g.solid(x, y + 1, z + sz)) return true;
        return sx != 0 && sz != 0 && g.solid(x + sx, y + 1, z + sz);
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
}
