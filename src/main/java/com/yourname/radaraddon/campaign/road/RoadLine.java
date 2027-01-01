package com.yourname.radaraddon.campaign.road;

/** The 1-block centerline of an edge (RoadCenterline): position, designed free y above the pavement, kind, unit heading. */
public final class RoadLine {
    public int n;
    public int[] x, z, y;
    public byte[] kind;
    public float[] dx, dz;
    /** Worst rise over any stepBlocks window (blocks per block), for checks. */
    public double maxGrade;
    public int steps;
    /** RD-3 round 9: an edge from a node back to it (ring road), first and last built sample (-1 when none). */
    public boolean ring;
    public int first = -1, last = -1;
    /** RD-3 round 9: per-sample tunnel cover cache (0 unknown, 1 no, 2 yes), filled by RoadSection.deep. */
    byte[] deep;
    /** RD-10: per sample and side (2 i + side) where a bank from its shoulder meets the ground: 0 unknown, 1 not within reach, k + 2 at k. */
    byte[] bankFit;

    private volatile RoadBridgeLayout bridges;

    RoadBridgeLayout bridges() {
        RoadBridgeLayout result = bridges;
        if (result == null) bridges = result = new RoadBridgeLayout(this);
        return result;
    }

    /** Deck with its outer barrier, excluding the wider submerged cutwaters. */
    public int bridgeHalfWidth(int i) {
        return bridges().span[i].deckHalfWidth();
    }

    public int sections(int per) {
        return (n + per - 1) / per;
    }
}
