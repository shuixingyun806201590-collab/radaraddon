package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.campaign.CampaignRoadQuery;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import net.minecraft.server.level.ServerLevel;

/**
 * GV-4 游戏侧：RD-1 路网（{@link CampaignRoadQuery#graph}）→ 战术层行军用的 {@link GroundRoadGraph}（顶点 = 战役节点 / 据点 / 区入口，边 = 可用边的粗路点；
 * FERRY / UNROUTABLE / RETIRED 不入网）。路网签名变了才重建（GV-5 每隔几秒调一次 {@link #refresh}）。顶层类。
 */
public final class GroundRoadNet {
	public final GroundRoadGraph graph = new GroundRoadGraph();
	private final java.util.Map<Integer, Integer> indexById = new java.util.HashMap<>();
    private long signature = Long.MIN_VALUE;
    public double[] edgeLine(int id) {
        Integer i = indexById.get(id);
        return i == null ? null : graph.edgeLines.get(i);
    }
	private int zone = -1;

	/** Rebuilds when the zone's graph changed; false when the zone has no graph yet. */
	public boolean refresh(ServerLevel l, int zone) {
		RoadGraph g = CampaignRoadQuery.graph(l, zone);
		if (g == null) {
			if (this.zone == zone && signature != Long.MIN_VALUE) {
				graph.clear(); indexById.clear();
				signature = Long.MIN_VALUE;
			}
			return false;
		}
		if (this.zone == zone && g.signature == signature && graph.vertices.size() == g.vertices.size()) return true;
		this.zone = zone;
		signature = g.signature;
		graph.clear(); indexById.clear();
		int[] index = new int[g.vertices.size()];
		for (int i = 0; i < g.vertices.size(); i++) index[i] = graph.addVertex(g.vertices.get(i).x + 0.5, g.vertices.get(i).z + 0.5);
		for (RoadEdge e : g.edges) {
			if (e == null || !e.usable() || e.state == RoadEdge.FERRY) continue;
			if (e.a == e.b) continue; // RD-3 ring round a node (both ends on the same vertex): not a link between vertices
			int a = -1, b = -1;
			for (int i = 0; i < g.vertices.size(); i++) {
				if (g.vertices.get(i).id == e.a) a = i;
				if (g.vertices.get(i).id == e.b) b = i;
			}
			if (a < 0 || b < 0) continue;
			double[] line = new double[e.px.length * 2];
			for (int i = 0; i < e.px.length; i++) {
				line[2 * i] = e.px[i] + 0.5;
				line[2 * i + 1] = e.pz[i] + 0.5;
			}
			indexById.put(e.id, graph.edgeLines.size());
			graph.addEdge(index[a], index[b], line);
		}
		return true;
	}
}
