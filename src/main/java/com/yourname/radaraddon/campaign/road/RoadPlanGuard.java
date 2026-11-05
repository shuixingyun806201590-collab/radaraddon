package com.yourname.radaraddon.campaign.road;

import java.util.Arrays;
import java.util.List;

/** Snapshot acceptance boundary for a long-running road job; immutable, pure and independent of world/chunk state. */
public final class RoadPlanGuard {
    private final long vertices;
    private final double[][] roots;

    public RoadPlanGuard(List<RoadVertex> vertices, double[][] roots) {
        this.vertices = RoadGraph.signature(vertices);
        this.roots = sorted(roots);
    }

    public boolean accepts(List<RoadVertex> currentVertices, double[][] currentRoots) {
        return vertices == RoadGraph.signature(currentVertices) && Arrays.deepEquals(roots, sorted(currentRoots));
    }

    /** One serial worker, at least five seconds before a rejected snapshot may launch a fresh plan. */
    public static long retryAt(long now) { return now + 100; }

    private static double[][] sorted(double[][] input) {
        double[][] result = new double[input.length][];
        for (int i = 0; i < input.length; i++) result[i] = Arrays.copyOf(input[i], 3);
        Arrays.sort(result, (a,b) -> { for (int k = 0; k < 3; k++) { int c = Double.compare(a[k],b[k]); if (c != 0) return c; } return 0; });
        return result;
    }
}
