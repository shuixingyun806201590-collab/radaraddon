package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import net.minecraft.server.level.ServerLevel;

/** Same 96-block road target preference as the near planner, one cached sample per step. */
final class CampaignVillageRoadSearch {
    private final RoadGraph graph;
    private final int zone, x, z;
    private int edge, sample;
    private double best = 96 * 96, plannedBest = 96 * 96;
    private int[] built, planned;
    boolean done;
    CampaignVillageRoadSearch(ServerLevel level, int zone, int x, int z) {
        this.zone = zone; this.x = x; this.z = z; graph = CampaignRoadQuery.graph(level, zone); done = graph == null;
    }
    int[] result() { return built != null ? built : planned; }
    boolean step(ServerLevel level) {
        if (done) return true;
        if (CampaignRoadQuery.graph(level, zone) != graph) throw new IllegalStateException("road graph changed during village planning");
        if (edge >= graph.edges.size()) { done = true; return true; }
        var current = graph.edges.get(edge);
        if (!current.usable()) { edge++; sample = 0; return true; }
        RoadLine line = CampaignRoads.builder(zone).cachedLine(current);
        if (line == null) return false;
        if (sample >= line.n) { edge++; sample = 0; return true; }
        int i = sample++;
        if (!RoadKind.built(line.kind[i]) || RoadKind.elevated(line.kind[i])) return true;
        double dx = (double) line.x[i] - x, dz = (double) line.z[i] - z, distance = dx * dx + dz * dz;
        if (distance < plannedBest) { plannedBest = distance; planned = new int[]{line.x[i], line.y[i], line.z[i]}; }
        if (distance < best && CampaignRoadQuery.builtClass(level, line.x[i], line.z[i]) == CampaignRoadQuery.ROAD) {
            best = distance; built = new int[]{line.x[i], line.y[i], line.z[i]};
        }
        return true;
    }
}
