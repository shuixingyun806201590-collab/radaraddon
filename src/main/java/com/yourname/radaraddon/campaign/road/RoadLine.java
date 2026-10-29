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

    public int sections(int per) {
        return (n + per - 1) / per;
    }
}
