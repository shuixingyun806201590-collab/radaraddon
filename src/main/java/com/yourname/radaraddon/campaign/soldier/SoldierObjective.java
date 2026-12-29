package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-2 (user 11-09: "目标驱动"): which sector a squad goes for, re-picked every {@link #REPICK} ticks. A sector with players
 * in it that the players do not hold yet (they are taking it) is defended first - the nearest such to the squad; otherwise the
 * sector the squad was ordered to (the garrison's own, a counterattack's target). Pure Java, top-level.
 */
public final class SoldierObjective {
    public static final int REPICK = 60;
    /** SiegeCapture holders (kept here so the rule stays free of the siege runtime). */
    static final int FOE = -1, NEUTRAL = 0, OURS = 1;

    private SoldierObjective() {}

    /** Pick a threatened neighbour before returning to a quiet post. Leave a local reserve. */
    static int counter(int[] holder, int[] pressure, double[] dist, int ordered, int squad, boolean[][] touch) {
        int choice = pick(holder,pressure,dist,ordered);
        if (ordered < 0 || ordered >= holder.length) return choice;
        if (holder[ordered] != FOE || pressure[ordered] > 0) return ordered;
        int best = -1;
        for (int i=0; i<holder.length; i++) {
            if (!touch[ordered][i] || (pressure[i] <= 0 && holder[i] != NEUTRAL)) continue;
            if (holder[i] != FOE && holder[i] != NEUTRAL) continue;
            if (best < 0 || dist[i] < dist[best]) best=i;
        }
        if (best >= 0) return best;
        if ((squad & 1)==0) return ordered;
        if (choice != ordered) return choice;
        for (int i=0; i<holder.length; i++)
            if (touch[ordered][i] && holder[i] == OURS && (best<0 || dist[i]<dist[best])) best=i;
        return best<0 ? ordered : best;
    }

    /**
     * @param holder   per sector: SiegeCapture holder (anything else: unknown)
     * @param players  per sector: players standing in it now
     * @param dist     per sector: distance from the squad to the sector's seed
     * @param ordered  the squad's ordered sector (-1 none)
     */
    public static int pick(int[] holder, int[] players, double[] dist, int ordered) {
        int best = -1;
        for (int i = 0; i < holder.length; i++) {
            if (players[i] <= 0 || holder[i] == OURS) continue;
            if (holder[i] != FOE && holder[i] != NEUTRAL) continue;
            if (best < 0 || dist[i] < dist[best]) best = i;
        }
        return best >= 0 ? best : ordered;
    }
}
