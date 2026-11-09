package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-2 (user 11-09: "目标驱动"): which sector a squad goes for, re-picked every {@link #REPICK} ticks. A sector with players
 * in it that the players do not hold yet (they are taking it) is defended first - the nearest such to the squad; otherwise the
 * sector the squad was ordered to (the garrison's own, a counterattack's target). Pure Java, top-level.
 */
public final class SoldierObjective {
    public static final int REPICK = 200;
    /** SiegeCapture holders (kept here so the rule stays free of the siege runtime). */
    static final int FOE = -1, NEUTRAL = 0, OURS = 1;

    private SoldierObjective() {}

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
