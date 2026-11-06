package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Terrain-routed, open access branches joining a node's approach roads. Pure and time-sliced like the main router. */
public final class RoadNodeLinks {
    private final RoadGraph graph;
    private final RoadHeights heights;
    private final RoadParams p;
    private final Map<Long, Integer> shared;
    private final StringBuilder log;
    private final RoadMask reuse;
    private int vertexIndex, pairIndex, expansions;
    private RoadVertex vertex;
    private final List<int[]> ends = new ArrayList<>(); // exact x,z,y on an approach road
    private final List<int[]> pairs = new ArrayList<>();
    private int[] parent;
    private RoadRouter route;
    private int[] pair;
    private final double[][] obstacles;
    private double[][] avoid;

    public RoadNodeLinks(RoadGraph graph, RoadHeights heights, RoadParams p, Map<Long, Integer> shared, StringBuilder log) {
        this.graph = graph; this.heights = heights; this.p = p; this.shared = shared; this.log = log;
        graph.edges.removeIf(e -> e.a == e.b && e.done.length == 0);
        reuse = graph.cellMask(p.cell);
        obstacles = heights.terrain().nodeObstacles();
    }

    /** At least the legacy radar/launcher/CIWS pads plus the paved shoulder are kept free. */
    public static int clearance(RoadParams p) { return p.apron + p.ringOffset + p.halfWidth + 2; }

    /** Stops after a small A* slice; callers keep their existing tick/worker time budget. */
    public boolean step(long until) {
        do {
            if (Thread.currentThread().isInterrupted()) return true;
            if (vertex == null) {
                if (vertexIndex >= graph.vertices.size()) return true;
                prepare(graph.vertices.get(vertexIndex++));
            }
            if (route == null) {
                while (pairIndex < pairs.size()) {
                    pair = pairs.get(pairIndex++);
                    if (RoadTopology.find(parent, pair[0]) == RoadTopology.find(parent, pair[1])) continue;
                    int[] a = ends.get(pair[0]), b = ends.get(pair[1]);
                    if (Math.hypot(a[0] - b[0], a[1] - b[1]) <= p.halfWidth * 2 + 1) {
                        if (Math.abs(a[2] - b[2]) <= 1) RoadTopology.union(parent, pair[0], pair[1]);
                        continue;
                    }
                    RoadMask local = new RoadMask();
                    int radius = (int) Math.ceil(Math.max(distance(a), distance(b))) + 40;
                    local.disc(heights.cellOf(vertex.x), heights.cellOf(vertex.z), radius / (double) p.cell);
                    route = new RoadRouter(heights, p, reuse, null, heights.cellOf(a[0]), heights.cellOf(a[1]), heights.cellOf(b[0]), heights.cellOf(b[1]))
                            .avoid(avoid).corridor(local, 1)
                            .weight(p.fineHeuristicWeight).limit(2048).probeLimit(768).spanLimit(p.bridgeMaxSpan);
                    break;
                }
                if (route == null) { vertex = null; continue; }
            }
            if (!route.step(4)) continue;
            expansions += route.expansions();
            if (route.found() && install(route.path(), ends.get(pair[0]), ends.get(pair[1])))
                RoadTopology.union(parent, pair[0], pair[1]);
            else log.append("node link unavailable ").append(vertex).append(' ').append(pair[0]).append('-').append(pair[1]).append('\n');
            route = null;
        } while (System.nanoTime() < until);
        return false;
    }

    public int expansions() { return expansions + (route == null ? 0 : route.expansions()); }

    private double distance(int[] a) { return Math.hypot(a[0] - vertex.x, a[1] - vertex.z); }

    private void prepare(RoadVertex v) {
        vertex = v; ends.clear(); pairs.clear(); pairIndex = 0;
        List<double[]> exclusions = new ArrayList<>();
        exclusions.add(new double[]{v.x, v.z, clearance(p)});
        for (double[] o : obstacles) if (Math.hypot(o[0] - v.x, o[1] - v.z) < 160) exclusions.add(o);
        avoid = exclusions.toArray(new double[0][]);
        // CITY-31: a town's own way in: every road to it is built right up to it (no apron), so they meet there with no branch round it
        boolean gate = false;
        if (!p.mut(RoadParams.MUT_NO_TOWN_GATE)) for (double[] o : obstacles) gate |= RoadNodeAccess.gate(o) && Math.hypot(o[0] - v.x, o[1] - v.z) <= 1;
        for (RoadEdge e : graph.edges) {
            if (gate) break;
            if (!e.usable() || e.a == e.b || (e.a != v.id && e.b != v.id) || e.px.length < 2) continue;
            // Unequal contacts, 40..52 with the default params, prevent a formal ring even on perfectly flat terrain.
            int other = e.a == v.id ? e.b : e.a;
            int target = clearance(p) + 4 + 4 * Math.floorMod(v.id * 31 + other * 17, 4);
            for (int k = 0; k < e.px.length; k++) {
                int i = e.a == v.id ? k : e.px.length - 1 - k;
                if (Math.hypot(e.px[i] - v.x, e.pz[i] - v.z) < target) continue;
                if (i < e.kind.length && e.kind[i] == RoadKind.APRON) continue;
                if (i >= e.kind.length || !RoadKind.built(e.kind[i])) break;
                if (obstacle(e.px[i], e.pz[i])) continue;
                ends.add(new int[]{e.px[i], e.pz[i], e.py[i]});
                break;
            }
        }
        parent = new int[ends.size()];
        for (int i = 0; i < ends.size(); i++) {
            parent[i] = i;
            for (int j = i + 1; j < ends.size(); j++) pairs.add(new int[]{i, j});
        }
        // An incremental plan keeps previously constructed branches. Reuse their joins instead of emitting duplicate
        // self-edges whenever another node is added elsewhere in the zone.
        for (RoadEdge e : graph.edges) {
            if (!e.usable() || e.a != v.id || e.b != v.id || e.px.length < 2) continue;
            int a = matchingEnd(e.px[0], e.pz[0], e.py[0]);
            int last = e.px.length - 1, b = matchingEnd(e.px[last], e.pz[last], e.py[last]);
            if (a >= 0 && b >= 0) RoadTopology.union(parent, a, b);
        }
        // A minimum-length tree, with alternate pairs tried if terrain rejects a link; no angular cycle is drawn.
        pairs.sort((a, b) -> Double.compare(pairLength(a), pairLength(b)));
    }

    private int matchingEnd(int x, int z, int y) {
        for (int i = 0; i < ends.size(); i++) {
            int[] e = ends.get(i);
            if (Math.hypot(e[0] - x, e[1] - z) <= p.halfWidth * 2 + 1 && Math.abs(e[2] - y) <= 1) return i;
        }
        return -1;
    }

    private boolean obstacle(int x, int z) {
        for (double[] o : obstacles) if (Math.hypot(x - o[0], z - o[1]) < o[2]) return true;
        return false;
    }

    private double pairLength(int[] pair) {
        int[] a = ends.get(pair[0]), b = ends.get(pair[1]);
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }

    private boolean install(List<int[]> cells, int[] a, int[] b) {
        if (cells.size() < 2) return false;
        List<int[]> points = new ArrayList<>();
        int x0 = a[0], z0 = a[1];
        points.add(new int[]{x0, z0});
        for (int i = 1; i < cells.size(); i++) {
            int x = i == cells.size() - 1 ? b[0] : heights.centre(cells.get(i)[0]);
            int z = i == cells.size() - 1 ? b[1] : heights.centre(cells.get(i)[1]);
            int n = Math.max(1, (int) Math.ceil(Math.hypot(x - x0, z - z0) / RoadPlanner.FINE));
            for (int k = 1; k <= n; k++) {
                int px = (int) Math.round(x0 + (x - x0) * k / (double) n), pz = (int) Math.round(z0 + (z - z0) * k / (double) n);
                // Grid diagonals/knight moves must not cut through the protected centre or a no-go cell.
                if (Math.hypot(px - vertex.x, pz - vertex.z) < clearance(p) - 2 || heights.terrain().blocked(px, pz) || obstacle(px, pz)) return false;
                points.add(new int[]{px, pz});
            }
            x0 = x; z0 = z;
        }
        RoadEdge edge = new RoadEdge();
        edge.a = edge.b = vertex.id; edge.state = RoadEdge.PLANNED;
        edge.straight = Math.hypot(a[0] - b[0], a[1] - b[1]);
        edge.px = new int[points.size()]; edge.pz = new int[points.size()]; edge.kind = new byte[points.size()];
        for (int i = 0; i < points.size(); i++) { edge.px[i] = points.get(i)[0]; edge.pz[i] = points.get(i)[1]; }
        RoadProfile.design(edge, heights, p, shared);
        // A bridge approach beside a ground road may have no grade-feasible join. Never pretend that stacked roads connect.
        if (Math.abs(edge.py[0] - a[2]) > 1 || Math.abs(edge.py[edge.py.length - 1] - b[2]) > 1) return false;
        edge.id = graph.nextEdge++;
        graph.edges.add(edge);
        for (int i = 0; i < edge.px.length; i++) {
            int cx = heights.cellOf(edge.px[i]), cz = heights.cellOf(edge.pz[i]);
            reuse.set(cx, cz);
            if (!p.mut(RoadParams.MUT_NO_REUSE)) shared.putIfAbsent(RoadHeights.key(cx, cz), edge.py[i]);
        }
        log.append("node branch ").append(vertex).append(' ').append(Math.round(edge.length)).append("b\n");
        return true;
    }
}
