package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S8: the consumer side of the siege's infantry queue (CampaignCitySiege.infantryOrders, filled by the director one mixed
 * squad per order: kind 0, count 4-6). Takes fresh orders off the queue head (taking = accepting), drops stale ones, and splits
 * a squad into kinds under the per-town cap. Pure Java (the order class has no Minecraft types), top-level.
 */
public final class SoldierRoster {
    /** Order TTL (ticks of campaign clock), as the siege's own (CampaignCitySiege.ORDER_TTL). */
    public static final long ORDER_TTL = 30 * 20;
    /** Orders spawned a second at most: a whole opening garrison (one squad a sector, up to 6) in one go; the rest wait their turn. */
    public static final int PER_SECOND = 6;

    private SoldierRoster() {}

    /** Every order on the queue, oldest first; stale ones (older than ttl) go to `dropped` (may be null) instead. */
    public static List<CampaignSiegeInfantryOrder> take(ArrayDeque<CampaignSiegeInfantryOrder> queue, long clock, long ttl,
                                                       List<CampaignSiegeInfantryOrder> dropped) {
        List<CampaignSiegeInfantryOrder> out = new ArrayList<>();
        while (!queue.isEmpty()) {
            CampaignSiegeInfantryOrder o = queue.pollFirst();
            if (clock - o.at > ttl || o.count <= 0) { if (dropped != null) dropped.add(o); continue; }
            out.add(o);
        }
        return out;
    }

    /**
     * Kinds of the soldiers to spawn for one order of `count` with `players` in town and `alive` soldiers already there:
     * SoldierSquads.size (4..6, at most 3 + players), trimmed to the room left under 24, composed by SoldierSquads.compose
     * (1 MG, a marksman from five, a shoulder SAM when someone flies). With fewer than four places left the MG and the shoulder
     * SAM come first. Empty when the town is full.
     */
    public static int[] squad(int count, int players, int alive, boolean flying) {
        return squad(count, players, alive, flying, false);
    }

    /** SOLDIER-3: with players in ground vehicles in town one rifleman carries an RPG (SoldierSquads.compose). */
    public static int[] squad(int count, int players, int alive, boolean flying, boolean vehicles) {
        int n = Math.min(SoldierSquads.size(count, players), SoldierSquads.room(alive));
        if (n <= 0) return new int[0];
        int[] full = SoldierSquads.compose(n, flying, vehicles);
        if (full.length == n) return full;
        int[] out = new int[n];   // RIFLE everywhere
        out[0] = SoldierKind.LMG;
        if (flying && n > 1) out[n - 1] = SoldierKind.VERBA;
        return out;
    }

    /** SiegeCapture.FOE (kept here so the rule stays free of the siege runtime): enemy-held sector. */
    static final int FOE = -1;

    /**
     * Sectors to try for a squad's spawn, best first. A target the enemy holds (the siege's opening garrison, a reinforcement)
     * is the only place: the squad starts where it defends, or waits. A counterattack on a sector the players hold tries enemy-held sectors touching the target, other enemy-held sectors,
     * other sectors touching the target, then the target itself (holder[i]: SiegeCapture holder, or anything else when unknown).
     */
    /**
     * SOLDIER-2: as {@link #spawnOrder(int, boolean[][], int[])}, and when the target is enemy-held but its seed's chunk is not
     * loaded, the loaded enemy-held sectors nearest the target's seed instead (the siege session's 11-06 ask); none loaded: empty
     * (the squad waits). loaded[i]: sector i's seed chunk is loaded; sx/sz: seed coordinates.
     */
    public static java.util.List<Integer> spawnOrder(int target, boolean[][] touch, int[] holder, boolean[] loaded, double[] sx, double[] sz) {
        int n = holder.length;
        if (target < 0 || target >= n || holder[target] != FOE || loaded[target]) return spawnOrder(target, touch, holder);
        java.util.List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) if (i != target && holder[i] == FOE && loaded[i]) out.add(i);
        out.sort(java.util.Comparator.comparingDouble(i -> Math.hypot(sx[i] - sx[target], sz[i] - sz[target])));
        return out;
    }

    public static java.util.List<Integer> spawnOrder(int target, boolean[][] touch, int[] holder) {
        int n = holder.length;
        java.util.List<Integer> out = new ArrayList<>();
        boolean t = target >= 0 && target < n;
        // user 11-06 log: three garrison squads for the square, A and B all spawned in B beside the player - the squad for a sector
        // the enemy holds stands in that sector or waits (parked, retried) until it can; it never falls back next to the player
        if (t && holder[target] == FOE) { out.add(target); return out; }
        for (int i = 0; i < n; i++) if (i != target && holder[i] == FOE && t && touch[target][i]) out.add(i);
        for (int i = 0; i < n; i++) if (i != target && holder[i] == FOE && !out.contains(i)) out.add(i);
        for (int i = 0; i < n; i++) if (i != target && t && touch[target][i] && !out.contains(i)) out.add(i);
        if (t && !out.contains(target)) out.add(target);
        if (out.isEmpty()) for (int i = 0; i < n; i++) out.add(i);
        return out;
    }

    /** Ground band to search for a spawn floor: farther than this from the real surface, a sector's level is not trusted. */
    public static final int LEVEL_TRUST = 24;

    /**
     * Floors to try at a column, top down {hi, lo}: the street band round the sector's floor level (a roof well above it skipped,
     * terraced ground still in), or - when that level is far off the column's surface (a seed level of 0, a town re-sited) -
     * the 12 blocks under the surface.
     */
    public static int[] band(int level, int top) {
        if (Math.abs(top - level) > LEVEL_TRUST) return new int[]{top, top - 12};
        return new int[]{Math.min(top, level + 6), level - 8};
    }

    /**
     * A resumed siege's garrison (soldiers are not saved): {sector, soldiers} - a squad of SoldierSquads.MIN in each sector the
     * enemy holds (holder FOE), the square kind first, then by sector number, within SoldierSquads.CAP. Sectors the players
     * hold or contest get none.
     */
    public static java.util.List<int[]> resumeGarrison(int[] kinds, int[] holder, int squareKind) {
        java.util.List<int[]> out = new ArrayList<>();
        int left = SoldierSquads.CAP;
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < holder.length && left >= SoldierSquads.MIN; i++) {
                if (holder[i] != FOE || (kinds[i] == squareKind) != (pass == 0)) continue;
                out.add(new int[]{i, SoldierSquads.MIN});
                left -= SoldierSquads.MIN;
            }
        return out;
    }
}
