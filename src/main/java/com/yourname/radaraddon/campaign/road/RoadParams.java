package com.yourname.radaraddon.campaign.road;

/**
 * Planner and builder tuning (RD-1). Distances in blocks, grades as rise/run. Defaults are for the campaign zones
 * (nodes 2–8 km apart, T-72 class vehicles: GV-1 model table plans 26° slopes and 1-block steps, roads stay well under at 1:4).
 */
public final class RoadParams {
    /** A* grid cell (blocks). Coarse routing on generator noise; the centerline is refined to 1-block samples afterwards. */
    public int cell = 8;
    /** Maximum road grade (rise/run); profile and router both honour it. 0.25 = 1:4 ≈ 14°. */
    public double maxGrade = 0.25;
    /** Earthwork the road may do per cell endpoint to meet the grade (blocks of cut or fill) before the move is impossible (cliff). */
    public int cutLimit = 6;
    /** Fill taller than this becomes a viaduct (bridge over dry ground) instead of an embankment. */
    public int fillLimit = 5;
    /** Water this deep or shallower is filled (causeway); deeper water needs a bridge. */
    public int shallowFill = 1;
    /** Longest bridge over water (blocks). A longer crossing is re-routed; if nothing else works the edge ends at both shores (ferry). */
    public int bridgeMaxSpan = 96;
    /** Half the paved width, in blocks (pavement = 2*halfWidth+1; shoulders add one each side). 2 → 5 paved + 2 shoulders = 7. */
    public int halfWidth = 2;
    /** Free height kept above the pavement. */
    public int clearance = 4;
    /** Pier spacing along a bridge (blocks). */
    public int pierSpacing = 8;
    /** Dips narrower than this (blocks along the road) are bridged at rim level; ridges narrower than it and lower than 2×cutLimit are cut through. */
    public double dipWindow = 48;
    /** Last blocks of an edge next to a node are not built (the node's own pads sit there). */
    public int apron = 20;

    // ---- cost weights (per block of segment length) ----
    /** Cost of a block of new road on dry land (road reuse costs 1.0, so merging onto an existing road is preferred). */
    public double newRoadCost = 1.6;
    /** Deterministic per-cell noise added to the cost (× length) so a road across flat ground wanders a little instead of ruling a line. */
    public double wobble = 0.35;
    /** Extra cost at the grade limit, scaled by (grade/maxGrade)^2. */
    public double slopeWeight = 2.0;
    /** Cost per block of cut or fill height needed to keep the grade. */
    public double earthworkWeight = 3.0;
    /** Cost per block of causeway fill depth. */
    public double causewayWeight = 4.0;
    /** Cost per block of bridge length. */
    public double bridgeWeight = 7.0;
    /** Cost per block of viaduct (fill above fillLimit) length. */
    public double viaductWeight = 5.0;
    /** Redundant loops: a pair is added when its graph distance exceeds this many times its straight-line distance. */
    public double redundancyRatio = 1.7;
    /** Redundant edges at most this fraction of the vertex count. */
    public double redundancyShare = 0.5;
    /** A loop-closing edge whose route rides existing road for more than this share is dropped as already served. */
    public double servedShare = 0.6;
    /** Pairs longer than this are never routed directly. */
    public int maxEdgeLength = 9000;
    /** A* expansions before an edge is given up. */
    public int maxExpansions = 600_000;
    /** Re-routes allowed when a water crossing exceeds bridgeMaxSpan. */
    public int rerouteTries = 3;
    /** Douglas–Peucker tolerance (blocks) before spline smoothing. */
    public double simplifyTolerance = 6.0;

    /** Test-only mutation switch (0 = production). Each constant re-creates one old/wrong behaviour so a check can prove it fails. */
    public int mutation;
    public static final int MUT_NONE = 0, MUT_NO_GRADE = 1, MUT_NO_BRIDGE_LIMIT = 2, MUT_NO_REDUNDANCY = 3, MUT_NO_BLOCKED = 4,
            MUT_NO_SMOOTH = 5, MUT_NO_REUSE = 6, MUT_NO_INCREMENTAL = 7, MUT_NO_APRON = 8;

    public boolean mut(int m) {
        return mutation == m;
    }

    public int stepBlocks() {
        return (int) Math.ceil(1.0 / maxGrade);
    }

    public RoadParams copy() {
        RoadParams p = new RoadParams();
        p.cell = cell; p.maxGrade = maxGrade; p.cutLimit = cutLimit; p.fillLimit = fillLimit; p.shallowFill = shallowFill;
        p.bridgeMaxSpan = bridgeMaxSpan; p.halfWidth = halfWidth; p.clearance = clearance; p.pierSpacing = pierSpacing; p.apron = apron; p.dipWindow = dipWindow;
        p.newRoadCost = newRoadCost; p.wobble = wobble; p.slopeWeight = slopeWeight; p.earthworkWeight = earthworkWeight; p.causewayWeight = causewayWeight;
        p.bridgeWeight = bridgeWeight; p.viaductWeight = viaductWeight; p.redundancyRatio = redundancyRatio; p.redundancyShare = redundancyShare; p.servedShare = servedShare;
        p.maxEdgeLength = maxEdgeLength; p.maxExpansions = maxExpansions; p.rerouteTries = rerouteTries; p.simplifyTolerance = simplifyTolerance;
        p.mutation = mutation;
        return p;
    }
}
