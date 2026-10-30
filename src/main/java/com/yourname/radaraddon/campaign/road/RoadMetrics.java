package com.yourname.radaraddon.campaign.road;

import java.util.List;

/** Numbers the checks and the /campaign roads status line report for a graph. */
public final class RoadMetrics {
    public int vertices, edges, usable, ferries, unroutable, retired, components;
    public double roadLength, straightLength, detour, maxGrade;
    public int bridges, bridgeBlocks, maxBridgeSpan, cutBlocks, fillBlocks, columns, steps;
    public long planMillis;
    public int planExpansions, planProbes;

    public static RoadMetrics of(RoadGraph g, RoadParams p) {
        RoadMetrics m = new RoadMetrics();
        m.vertices = g.vertices.size();
        m.edges = g.edges.size();
        m.planMillis = g.planNanos / 1_000_000;
        m.planExpansions = g.planExpansions;
        m.planProbes = g.planProbes;
        int n = g.vertices.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (RoadEdge e : g.edges) {
            if (e.state == RoadEdge.RETIRED) { m.retired++; continue; }
            if (e.state == RoadEdge.UNROUTABLE) { m.unroutable++; continue; }
            if (e.state == RoadEdge.FERRY) m.ferries++;
            m.usable++;
            m.roadLength += e.length;
            m.straightLength += e.straight;
            m.bridges += e.bridges;
            m.bridgeBlocks += e.bridgeBlocks;
            m.cutBlocks += e.cutBlocks;
            m.fillBlocks += e.fillBlocks;
            m.maxBridgeSpan = Math.max(m.maxBridgeSpan, span(e, p));
            RoadLine line = RoadCenterline.build(e, p);
            m.maxGrade = Math.max(m.maxGrade, line.maxGrade);
            m.steps += line.steps;
            if (e.state != RoadEdge.FERRY) {
                int ia = index(g.vertices, e.a), ib = index(g.vertices, e.b);
                if (ia >= 0 && ib >= 0) parent[RoadTopology.find(parent, ia)] = RoadTopology.find(parent, ib);
            }
        }
        for (int i = 0; i < n; i++) if (RoadTopology.find(parent, i) == i) m.components++;
        m.detour = m.straightLength > 0 ? m.roadLength / m.straightLength : 0;
        m.columns = g.blockMask(p).count();
        return m;
    }

    static int index(List<RoadVertex> vs, int id) {
        for (int i = 0; i < vs.size(); i++) if (vs.get(i).id == id) return i;
        return -1;
    }

    static int span(RoadEdge e, RoadParams p) {
        int best = 0;
        double run = 0;
        boolean in = false;
        for (int i = 0; i < e.kind.length; i++) {
            if (RoadKind.elevated(e.kind[i])) { run = in ? run + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]) : 0; in = true; }
            else { if (in) best = Math.max(best, (int) Math.round(run) + RoadPlanner.FINE); in = false; }
        }
        if (in) best = Math.max(best, (int) Math.round(run) + RoadPlanner.FINE);
        return best;
    }

    public String line() {
        return "v=" + vertices + " e=" + usable + "/" + edges + " comp=" + components + " ferry=" + ferries + " unroutable=" + unroutable + " retired=" + retired
                + " len=" + (int) roadLength + " detour=" + String.format("%.2f", detour) + " grade=" + String.format("%.3f", maxGrade) + " steps=" + steps
                + " bridges=" + bridges + "/" + bridgeBlocks + "b maxSpan=" + maxBridgeSpan + " cut=" + cutBlocks + " fill=" + fillBlocks + " columns=" + columns
                + " plan=" + planMillis + "ms exp=" + planExpansions + " probes=" + planProbes;
    }
}
