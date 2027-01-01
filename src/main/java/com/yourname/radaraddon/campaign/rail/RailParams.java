package com.yourname.radaraddon.campaign.rail;

/** RAIL-1 planning and building parameters (offline checks set {@link #mutation} to prove each gate). */
public final class RailParams {
    /** Blocks per straight move of the router; a level change is at most one block per such run (grade 1 in 8). */
    public int seg = 8;
    /** Longest slope Bezier (Create's player limit 32) and the most it may climb. */
    public int maxRamp = 32, maxRise = 4;
    /** Above this much fill the line goes on a viaduct; below this much cut into a tunnel. */
    public int fillMax = 6, cutMax = 10;
    /** The way kept clear over the track (a train and its pantograph) and to either side of it. */
    public int clearance = 5, halfWidth = 2;
    /** Batters at most this far out from the formation's edge. */
    public int batter = 8;
    /** Frozen world version, captured before dispatching the planning worker. */
    public boolean legacyBridges;
    /** Legacy tuning for offline callers. V9 selects spacing by bridge type. */
    public int pierEvery = 20;
    /** Router: the line is drawn toward the road, kept at least {@code near} and at most {@code far} from its centreline. */
    public int near = 12, far = 36;
    /** Router search limit (states expanded). */
    public int maxExpand = 600_000;
    /** Steam 'n' Rails' spruce track (Create's own where Steam 'n' Rails is missing). */
    public String track = "railways:track_spruce";
    /** CITY-28: a level crossing only where the track lies level (no slope over a street). */
    public boolean flatCrossings;
    /** CITY-28: the most a levelled route's straight move climbs (1: 1 in 8; a hill town's spur 2: 1 in 4, as Create allows). */
    public int climb = 1;
    /** CITY-28: a road may also be crossed on a bridge, its deck at least {@code RailPlanner.OVER} over the road (a town's street
     *  in a cutting among hills). */
    public boolean overbridge;
    /** CITY-28: a town's line: no tunnel, its cuts at most cutMax (and cutMax + RailPlanner.SIDE 4 across from it); a viaduct
     *  where it would stand more than fillMax over the ground (or fillMax + 4 over the ground 4 across), so no batter is left short
     *  of the ground (a cliff). */
    public boolean townWorks;
    /** CITY-28: the weight of a levelled route's distance estimate (above 1: a quicker search, a route a little longer). */
    public double greed = 1;
    /** Only intercity trunks opt into weighted A*. */
    public double trunkWeight = 1;
    public int mutation = -1;

    public static final int MUT_STEEP = 1, MUT_SHARP = 2, MUT_NO_BRIDGE = 3, MUT_LOW_CLEARANCE = 4, MUT_NO_ROAD = 5, MUT_GAP = 6,
            /** RAIL-2: a line into another station ends anywhere near its outer end, as the route lies, not on its axis. */
            MUT_LOOSE_END = 7;

    public boolean mut(int m) {
        return mutation == m;
    }
}
