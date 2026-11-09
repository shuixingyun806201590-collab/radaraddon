package com.yourname.radaraddon.campaign.road;

/** Occupied battery envelope around an existing graph vertex. Pure, captured roots only; no world/chunk reads. */
public final class RoadNodeAccess {
    private RoadNodeAccess() {}

    /**
     * Roads terminate outside already-installed components, then the local access tree joins those built approach ends.
     * The graph vertex stays at its saved position, including a legacy radar at the centre. Its unbuilt apron may therefore
     * grow, but its endpoint is never forbidden to A*: doing that would make every incident edge unroutable.
     */
    public static double apron(RoadTerrain terrain, RoadParams p, int x, int z) {
        double radius = p.apron;
        // CITY-31: a town's own way in (a gate: {x, z, 0, GATE}): the road is built right up to it, where the town's main street begins
        if (!p.mut(RoadParams.MUT_NO_TOWN_GATE))
            for (double[] root : terrain.nodeObstacles()) if (gate(root) && Math.hypot(root[0] - x, root[1] - z) <= 1) return 0;
        if (p.mut(RoadParams.MUT_NO_BATTERY_APRON)) return radius;
        for (double[] root : terrain.nodeObstacles()) {
            if (gate(root)) continue;                                 // a mark, not a footprint
            double distance = Math.hypot(root[0] - x, root[1] - z);
            if (distance <= 96) radius = Math.max(radius, distance + root[2]);
        }
        return radius;
    }

    /**
     * RD-12 (user 11-09 "有些和城市衔接的路会上下断开"): the level a town's main street begins at, at its own way in (its fifth value:
     * the first free block over the street, the heightmap's convention), NaN where there is none. The road ends there at that level,
     * whatever the ground's profile and whichever of the two was planned first.
     */
    public static double pin(RoadTerrain terrain, RoadParams p, int x, int z) {
        if (p.mut(RoadParams.MUT_NO_GATE_PIN)) return Double.NaN;
        for (double[] root : terrain.nodeObstacles()) if (gate(root) && root.length > 4 && Math.hypot(root[0] - x, root[1] - z) <= 1) return root[4];
        return Double.NaN;
    }

    /** CITY-31: the mark of a town's own way in among the node obstacles (radius 0, fourth value GATE; RD-12: fifth its street's level). */
    public static final double GATE = 2;

    public static boolean gate(double[] root) {
        return root.length > 3 && root[3] == GATE;
    }
}
