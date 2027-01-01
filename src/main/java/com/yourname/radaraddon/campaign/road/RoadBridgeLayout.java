package com.yourname.radaraddon.campaign.road;

import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;

/** One immutable pass per centreline. A section must agree with its neighbours even when only
 * its own chunks are loaded. Grade and gorge flags come from the planner, never from distant probes. */
final class RoadBridgeLayout {
    final TrunkBridgeSpan[] span;
    final int[] along;

    RoadBridgeLayout(RoadLine line) {
        span = new TrunkBridgeSpan[line.n];
        along = new int[line.n];
        for (int i = 0; i < line.n; ) {
            if (!RoadKind.elevated(line.kind[i])) { i++; continue; }
            int end = i;
            while (end + 1 < line.n && RoadKind.elevated(line.kind[end + 1])) end++;
            // The dry ramps joining a strait are independent approach viaducts. Place
            // the two A towers inside the water crossing, not on approach embankments.
            int start = i;
            for (int j = i; j <= end; ) {
                if (line.kind[j] != RoadKind.BRIDGE) { j++; continue; }
                int next = j;
                while (next < end && line.kind[next + 1] == RoadKind.BRIDGE) next++;
                if (Math.hypot(line.x[next] - line.x[j], line.z[next] - line.z[j]) >= TrunkBridgeSpan.MIN_CABLE_LENGTH) {
                    run(line, start, j - 1, false);
                    run(line, j, next, true);
                    start = next + 1;
                }
                j = next + 1;
            }
            run(line, start, end, false);
            i = end + 1;
        }
    }

    private void run(RoadLine line, int first, int last, boolean waterway) {
        if (first > last) return;
        double distance = 0;
        boolean gorge = false;
        for (int i = first; i <= last; i++) {
            if (i > first) distance += Math.hypot(line.x[i] - line.x[i - 1], line.z[i] - line.z[i - 1]);
            along[i] = (int) Math.round(distance);
            gorge |= line.kind[i] == RoadKind.CANYON;
        }
        int length = along[last], depth = gorge ? 24 : 0;
        int kind = TrunkBridgeSpan.classify(false, length, depth, waterway);
        TrunkBridgeSpan bridge = new TrunkBridgeSpan(0, 0, length, 0, line.y[first] - 1, depth, kind);
        java.util.Arrays.fill(span, first, last + 1, bridge);
    }
}
