package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 4.1 (user 11-06): when a town may be attacked. A town only after the campaign node nearest it has been captured; the
 * capital only once every other town is the players'. A town the players hold is never attacked again (theirs for good), and
 * only one fight runs at a time: a town siege and a stronghold contest exclude each other. Pure Java, top-level.
 */
public final class SiegeGate {
    public static final int OK = 0, TAKEN = 1, NEED_NODE = 2, NEED_TOWNS = 3, BUSY = 4, OFF = 5;

    private SiegeGate() {}

    /**
     * @param enabled      the city_siege switch
     * @param capital      this town is the capital
     * @param taken        taken[zone]: the players hold that zone's town
     * @param zone         this town's zone
     * @param nearestNodeTaken the node nearest this town has been captured (ignored for the capital)
     * @param otherFight   a stronghold contest or another siege is running
     */
    public static int check(boolean enabled, boolean capital, boolean[] taken, int zone, boolean nearestNodeTaken, boolean otherFight) {
        if (!enabled) return OFF;
        if (taken[zone]) return TAKEN;
        if (capital) {
            for (int z = 0; z < taken.length; z++) if (z != zone && !taken[z]) return NEED_TOWNS;
        } else if (!nearestNodeTaken) return NEED_NODE;
        if (otherFight) return BUSY;
        return OK;
    }

    /** What the players are told when they come to a town they may not attack yet ("" when they may). */
    public static String words(int why) {
        switch (why) {
            case NEED_NODE: return "先拿下离这座城最近的节点，才能攻城";
            case NEED_TOWNS: return "先拿下其他所有城市，才能攻打首都";
            case BUSY: return "另一场争夺正在进行，结束后才能攻城";
            default: return "";
        }
    }

    /** The index of the node nearest (x, z) among nodes at xs/zs; -1 when there are none. */
    public static int nearest(double x, double z, double[] xs, double[] zs) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < xs.length; i++) {
            double d = (xs[i] - x) * (xs[i] - x) + (zs[i] - z) * (zs[i] - z);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }
}
