package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (4.6): the defending tanks' decisions, without Minecraft — how many an order may add under the cap, which sector each
 * new tank holds, where it comes in, and how the campaign tells them from the node tanks.
 * <ul>
 * <li>Cap: {@link #CAP} (5) alive over every town at once (virtual, building or real); they never count against the air slots
 * ({@code live_limit}: a T-72 is not a mobile campaign kind).</li>
 * <li>Identity: a defending tank is a campaign T-72 whose {@code group} is {@link #group}(zone) = -(2000 + zone), the block S3 gives
 * its aircraft (so the stronghold rules that key on {@code group ≤ -1000} already leave it out of node upkeep: not rebuilt, not
 * counted for the node's survival, not under the node's invulnerability). Its sector is saved on the unit.</li>
 * <li>Platoons: node tanks group by node (0..15) as before; defending tanks by town and sector ({@link #groupKey}, negative), so the
 * node rule that sends a platoon to its node under attack never touches them and their goal is their sector's seed.</li>
 * <li>Sectors: a counterattack sends every new tank to the order's sector; the opening garrison spreads them over the enemy-held
 * sectors (the square first, then the sector with fewest tanks, nearest the centre).</li>
 * <li>Way in: from an enemy-held sector whose seed has no player within {@link #SPAWN_GAP}, the one nearest the goal (touching it
 * first); when every seed has a player near, the one farthest from them.</li>
 * </ul>
 * Pure Java, top-level.
 */
public final class SiegeTankPlan {
    public static final int CAP = SiegeDirector.TANK_CAP;
    public static final int GROUP_BASE = 2000;
    /** No tank comes in with a player this close to its spawn seed (metres). */
    public static final double SPAWN_GAP = 60.0;

    private SiegeTankPlan() {
    }

    /** The campaign group of a town's defending tanks. */
    public static int group(int zone) {
        return -(GROUP_BASE + zone);
    }

    /** Whether a campaign group is a town's defenders (zones 0..15). */
    public static boolean siegeGroup(int group) {
        return group <= -GROUP_BASE && group > -GROUP_BASE - SiegeTankBoard.ZONES;
    }

    /** The town zone of a defenders' group, -1 for any other group. */
    public static int zoneOf(int group) {
        return siegeGroup(group) ? -group - GROUP_BASE : -1;
    }

    /**
     * The key a campaign T-72 is grouped into platoons by: its node (0..15) for a node tank, a negative key per town and sector for a
     * defending tank (never a node id, never shared between towns or sectors).
     */
    public static int groupKey(int node, int group, int sector) {
        if (!siegeGroup(group)) return node;
        return -(100 + zoneOf(group) * 64 + Math.max(0, Math.min(63, sector)));   // ≤ -(100 + 63 x 64 + 63): far from node ids
    }

    /** How many of {@code requested} may come in with {@code live} already alive. */
    public static int admit(int requested, int live, int cap) {
        return Math.max(0, Math.min(requested, cap - Math.max(0, live)));
    }

    /**
     * The sector each of {@code count} new tanks holds. target ≥ 0: all go there (a counterattack). target -1: the garrison, spread
     * over the sectors the enemy holds (when it holds none: over every sector), the square first, then the one with fewest tanks
     * ({@code already} per sector, this order's included as they are placed), nearest the centre.
     */
    public static int[] assign(int count, int target, int[] holder, int[] kinds, int[] already, double[] reach) {
        int n = holder.length;
        int[] out = new int[Math.max(0, count)];
        if (target >= 0 && target < n) {
            java.util.Arrays.fill(out, target);
            return out;
        }
        int[] have = already == null ? new int[n] : already.clone();
        boolean anyFoe = false;
        for (int h : holder) anyFoe |= h == SiegeCapture.FOE;
        for (int k = 0; k < out.length; k++) {
            int best = -1;
            for (int i = 0; i < n; i++) {
                if (anyFoe && holder[i] != SiegeCapture.FOE) continue;
                if (best < 0 || better(i, best, have, kinds, reach)) best = i;
            }
            out[k] = best;
            if (best >= 0) have[best]++;
        }
        return out;
    }

    private static boolean better(int i, int b, int[] have, int[] kinds, double[] reach) {
        if (have[i] != have[b]) return have[i] < have[b];
        boolean si = kinds[i] == SiegeZone.SQUARE, sb = kinds[b] == SiegeZone.SQUARE;
        if (si != sb) return si;
        return reach[i] < reach[b];
    }

    /**
     * The sector a tank bound for {@code goal} comes in at: an enemy-held sector whose seed has no player within {@code gap}, those
     * touching the goal (or the goal itself) first, then the nearest the goal's seed; with none, the seed farthest from every player.
     * px/pz: the players in town (np of them).
     */
    public static int spawnSector(int goal, int[] holder, boolean[][] touch, double[] sx, double[] sz, double[] px, double[] pz, int np, double gap) {
        int n = holder.length, best = -1, bestRank = Integer.MAX_VALUE;
        double bestD = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            if (holder[i] != SiegeCapture.FOE || nearest(sx[i], sz[i], px, pz, np) < gap) continue;
            int rank = goal < 0 || i == goal ? 0 : touch != null && goal < touch.length && touch[goal][i] ? 1 : 2;
            double d = goal < 0 ? 0.0 : Math.hypot(sx[i] - sx[goal], sz[i] - sz[goal]);
            if (rank < bestRank || rank == bestRank && d < bestD) {
                best = i;
                bestRank = rank;
                bestD = d;
            }
        }
        if (best >= 0) return best;
        double far = -1.0;
        for (int i = 0; i < n; i++) {
            double d = nearest(sx[i], sz[i], px, pz, np);
            if (d > far) {
                far = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * Fills the board's orders, oldest first, under {@link #CAP} over every town: an order for a town not posted, or with the cap
     * full, waits (the glue drops it {@link SiegeTankBoard#ORDER_TTL} after it was queued); an order taken is off the queue even when
     * fewer tanks than asked came in (the cap, a failed spawn). The board's live counts go up as tanks come in.
     * already[zone][sector]: defenders alive per sector (updated here); px/pz: every player (np), filtered to each town (radius + 300).
     * Returns the tanks put in.
     */
    public static int consume(SiegeTankBoard board, int[][] already, double[] px, double[] pz, int np, SiegeTankSpawner spawner) {
        int total = 0;
        int[] live = new int[SiegeTankBoard.ZONES];
        for (int z = 0; z < SiegeTankBoard.ZONES; z++) live[z] = board.liveTanks(z);
        java.util.List<SiegeTankOrder> queue = new java.util.ArrayList<>(board.pending());
        for (SiegeTankOrder o : queue) {
            SiegeTankTown t = board.town(o.zone);
            if (t == null || t.count() == 0) continue;
            int n = admit(o.count, board.liveTotal(), CAP);
            if (n == 0) continue;
            int[] have = already[o.zone];
            if (have == null || have.length != t.count()) have = already[o.zone] = new int[t.count()];
            double reach = t.radius + 300.0;
            double[] tx = new double[np], tz = new double[np];
            int tn = 0;
            for (int i = 0; i < np; i++) {
                if (Math.hypot(px[i] - t.cx, pz[i] - t.cz) > reach) continue;
                tx[tn] = px[i];
                tz[tn++] = pz[i];
            }
            int made = 0;
            for (int s : assign(n, o.target, t.holder, t.kinds, have, t.reach)) {
                if (s < 0) continue;
                int in = spawnSector(s, t.holder, t.sectors.touch, t.seedX, t.seedZ, tx, tz, tn, SPAWN_GAP);
                if (in < 0 || !spawner.spawn(t, s, in)) continue;
                have[s]++;
                made++;
            }
            board.take(o);
            live[o.zone] += made;
            board.live(live);
            total += made;
        }
        return total;
    }

    /** Distance from (x, z) to the nearest of np players (infinite with none). */
    static double nearest(double x, double z, double[] px, double[] pz, int np) {
        double m = Double.POSITIVE_INFINITY;
        for (int i = 0; i < np; i++) m = Math.min(m, Math.hypot(px[i] - x, pz[i] - z));
        return m;
    }
}
