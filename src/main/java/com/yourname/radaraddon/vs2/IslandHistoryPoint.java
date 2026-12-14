package com.yourname.radaraddon.vs2;

import java.util.List;
import java.util.Map;

/** All native durations below are shared by EVERY ship in the island. */
record IslandHistoryPoint(int tick, int world, int bodies, int mapped, List<Long> peakMembers, int samples, int single,
                          long totalIslandNs, long peakIslandNs, long javaNs, long forceCalls, long torqueCalls,
                          long callbacks, Map<String,Long> controllersNs, int transitions, String change,
                          long deltaNs, int chunks, int base, int steps) {
    static IslandHistoryPoint from(int tick,ShipCostMeter m) {
        return new IslandHistoryPoint(tick,m.world,m.bodies,m.members.size(),m.members.size()>64?List.copyOf(m.members.subList(0,64)):m.members,m.samples,m.alone,m.islandNs,m.peak,
            m.javaNs,m.forces,m.torques,m.calls,m.controllers,m.changes,m.change,m.largestChange,m.chunks,m.original,m.steps);
    }
}
