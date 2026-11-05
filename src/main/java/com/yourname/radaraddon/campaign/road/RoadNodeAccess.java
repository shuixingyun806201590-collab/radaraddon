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
        if (p.mut(RoadParams.MUT_NO_BATTERY_APRON)) return radius;
        for (double[] root : terrain.nodeObstacles()) {
            double distance = Math.hypot(root[0] - x, root[1] - z);
            if (distance <= 96) radius = Math.max(radius, distance + root[2]);
        }
        return radius;
    }
}
