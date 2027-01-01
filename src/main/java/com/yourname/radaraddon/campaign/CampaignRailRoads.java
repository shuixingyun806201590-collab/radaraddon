package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadKind;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import java.util.ArrayList;
import java.util.List;

/** Capture centerlines on the server. Expand once, on the single planner thread, shared by routing and grading. */
final class CampaignRailRoads {
    private final List<RoadEdge> edges = new ArrayList<>();
    private final int width = CampaignRoads.PARAMS.halfWidth + CampaignRoads.PARAMS.shoulders();
    private Long2IntOpenHashMap columns;

    CampaignRailRoads(ServerLevel l) {
        for (var graph : CampaignRoadData.get(l).graphs) if (graph != null)
            for (var edge : graph.edges) if (edge.usable() && edge.id<com.yourname.radaraddon.campaign.road.TrunkRoadGraph.NATIVE) edges.add(edge.copyMeta());
    }

    private final com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet trunks=CampaignTrunkRoads.net();
    private int value(int x, int z) {
        if(trunks.reserved(x,z,3))return Integer.MAX_VALUE;
        if (columns == null) {
            columns = new Long2IntOpenHashMap();
            columns.defaultReturnValue(Integer.MIN_VALUE);
            for (var edge : edges) for (int i=0; i<edge.points(); i++) {
                if (!RoadKind.built(edge.kind[i])) continue;
                int y = RoadKind.elevated(edge.kind[i]) ? Integer.MAX_VALUE : edge.py[i]-1;
                for (int dx=-width; dx<=width; dx++) for (int dz=-width; dz<=width; dz++) {
                    if (dx*dx+dz*dz > width*width) continue;
                    long key = CityPlan.cell(edge.px[i]+dx, edge.pz[i]+dz);
                    if (y > columns.get(key)) columns.put(key,y);
                }
            }
            edges.clear();
        }
        return columns.get(CityPlan.cell(x,z));
    }

    boolean elevated(int x, int z) { return value(x,z) == Integer.MAX_VALUE; }
    int height(int x, int z) {
        int y = value(x,z);
        return y == Integer.MAX_VALUE ? Integer.MIN_VALUE : y;
    }
}
