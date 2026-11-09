package com.yourname.radaraddon.campaign.road;

/**
 * One planned road between two vertices: coarse waypoints (cell resolution, designed road surface y = first free block above
 * the pavement) with a kind per waypoint, state and construction progress. The 1-block centerline is derived by RoadCenterline.
 */
public final class RoadEdge {
    public static final int PLANNED = 0, BUILDING = 1, BUILT = 2, RETIRED = 3, FERRY = 4, UNROUTABLE = 5;
    public static final String[] STATES = {"planned", "building", "built", "retired", "ferry", "unroutable"};

    public int id, a, b, state;
    public int[] px = new int[0], pz = new int[0], py = new int[0];
    public byte[] kind = new byte[0];
    /** Straight-line and path length (blocks), bridge count and bridge blocks, earthwork estimate (blocks), A* expansions. */
    public double straight, length;
    public int bridges, bridgeBlocks, cutBlocks, fillBlocks, expansions;
    /** Construction progress: sections done (bit per section, RoadSection.SECTION samples each), set by the builder. */
    public long[] done = new long[0];
    /** Builder diagnostics: sections stopped because a player block or protected block stood in the footprint. */
    public int blockedSections;
    /**
     * RD-13: the centerline takes each sample's profile from where it lies along the waypoints (arc length), not from the spline
     * parameter. Set on edges the planner laid in straight stretches over water; saved beside the graph under a key of its own
     * (RoadSerial.arcEdges), so edges planned before keep the centerline they were begun with.
     */
    public boolean arcProfile;

    public int points() {
        return px.length;
    }

    public int other(int v) {
        return v == a ? b : a;
    }

    public boolean usable() {
        return state != RETIRED && state != UNROUTABLE;
    }

    public RoadEdge copyMeta() {
        RoadEdge e = new RoadEdge();
        e.id = id; e.a = a; e.b = b; e.state = state; e.px = px.clone(); e.pz = pz.clone(); e.py = py.clone(); e.kind = kind.clone();
        e.straight = straight; e.length = length; e.bridges = bridges; e.bridgeBlocks = bridgeBlocks; e.cutBlocks = cutBlocks; e.fillBlocks = fillBlocks;
        e.expansions = expansions; e.done = done.clone(); e.blockedSections = blockedSections; e.arcProfile = arcProfile;
        return e;
    }

    @Override
    public String toString() {
        return "e" + id + "[" + a + "-" + b + " " + STATES[Math.max(0, Math.min(STATES.length - 1, state))] + " " + (int) length + "b]";
    }
}
