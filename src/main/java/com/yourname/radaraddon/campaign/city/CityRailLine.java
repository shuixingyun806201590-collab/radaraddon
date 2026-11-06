package com.yourname.radaraddon.campaign.city;

import com.yourname.radaraddon.campaign.rail.RailBuild;

/**
 * RAIL-2 (user 11-05 "还要包括对路和铁路的升级 ... 主动修改地形"): a railway line between two towns' stations as a plan of blocks for the
 * town builder (CampaignCityWork: written chunk by chunk, journaled, its Create curves once both ends stand): the line's earthworks
 * (RailBuild's ops, RAIL-1's blocks) and its track. Inside a town's disc only the track itself: the town stands there.
 */
public final class CityRailLine {
    private CityRailLine() {}

    /** Columns the line's earthworks leave alone (a town's disc). */
    public interface Keep {
        boolean out(int x, int z);
    }

    public static CityPlan plan(RailBuild b, String trackBlock, Keep keep) {
        int[] n0 = b.nodes.isEmpty() ? new int[]{0, 0} : b.nodes.get(0);
        CityPlan p = new CityPlan(n0[0], n0[1], 0);
        for (int[] o : b.ops) {
            if (keep.out(o[0], o[2])) continue;
            p.set(o[0], o[1], o[2], o[3] == RailBuild.CLEAR ? CityPlan.AIR : RailBuild.OFFLINE[o[3]]);
        }
        for (int[] t : b.track) {
            p.set(t[0], t[1], t[2], RailBuild.trackState(trackBlock, t[3], t[4] == 1));
            p.railTrack.add(t);
        }
        p.railCurves.addAll(b.curves);
        p.railLength = b.length;
        p.railCrossings = b.crossings;
        return p;
    }
}
