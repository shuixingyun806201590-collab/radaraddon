package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Which vertex pairs get a road: a minimum spanning tree on straight-line distance (Kruskal) keeps every node reachable with
 * the least road, then a few redundant links close loops where the tree detour is long (graph distance / straight distance
 * above {@link RoadParams#redundancyRatio}), the usual "MST + loops" recipe of procedural road networks (Galin 2011 hierarchical
 * networks; RoadWeaver's RNG/KNN variants). Edges already on the ground are seeded as connected so an incremental re-plan keeps them.
 */
public final class RoadTopology {
    private RoadTopology() {}

    public static List<int[]> plan(List<RoadVertex> vs, Set<Integer> kept, RoadParams p) {
        return plan(vs, kept, p, new int[1]);
    }

    /**
     * @param kept vertex-index pairs (lo*4096+hi) already connected by existing roads. @param treeCount out: how many leading
     * pairs are tree edges (the rest close loops). @return new pairs as {ia, ib} indices, tree edges first.
     */
    public static List<int[]> plan(List<RoadVertex> vs, Set<Integer> kept, RoadParams p, int[] treeCount) {
        int n = vs.size();
        List<int[]> out = new ArrayList<>();
        if (n < 2) return out;
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        double[][] w = new double[n][n];
        List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                w[i][j] = w[j][i] = vs.get(i).dist(vs.get(j));
                pairs.add(new int[]{i, j});
            }
        pairs.sort((a, b) -> Double.compare(w[a[0]][a[1]], w[b[0]][b[1]]));
        boolean[][] linked = new boolean[n][n];
        for (int[] pr : pairs)
            if (kept.contains(pr[0] * 4096 + pr[1])) { union(parent, pr[0], pr[1]); linked[pr[0]][pr[1]] = linked[pr[1]][pr[0]] = true; }
        // Kruskal
        for (int[] pr : pairs) {
            if (w[pr[0]][pr[1]] > p.maxEdgeLength) break;
            if (find(parent, pr[0]) == find(parent, pr[1])) continue;
            union(parent, pr[0], pr[1]);
            linked[pr[0]][pr[1]] = linked[pr[1]][pr[0]] = true;
            out.add(pr);
        }
        treeCount[0] = out.size();
        if (p.mut(RoadParams.MUT_NO_REDUNDANCY)) return out;
        // Redundant loops: shortest pairs first, while the tree detour is long.
        int extra = 0, cap = (int) Math.floor(p.redundancyShare * n);
        for (int[] pr : pairs) {
            if (extra >= cap) break;
            double straight = w[pr[0]][pr[1]];
            if (straight > p.maxEdgeLength * 0.6) break;
            if (linked[pr[0]][pr[1]]) continue;
            double viaGraph = dijkstra(w, linked, pr[0], pr[1]);
            if (viaGraph / straight < p.redundancyRatio) continue;
            linked[pr[0]][pr[1]] = linked[pr[1]][pr[0]] = true;
            out.add(pr);
            extra++;
        }
        return out;
    }

    static double dijkstra(double[][] w, boolean[][] linked, int s, int t) {
        int n = w.length;
        double[] d = new double[n];
        Arrays.fill(d, Double.POSITIVE_INFINITY);
        boolean[] seen = new boolean[n];
        d[s] = 0;
        for (int it = 0; it < n; it++) {
            int u = -1;
            for (int i = 0; i < n; i++) if (!seen[i] && (u < 0 || d[i] < d[u])) u = i;
            if (u < 0 || d[u] == Double.POSITIVE_INFINITY) break;
            if (u == t) return d[t];
            seen[u] = true;
            for (int v = 0; v < n; v++) if (linked[u][v] && d[u] + w[u][v] < d[v]) d[v] = d[u] + w[u][v];
        }
        return d[t];
    }

    static int find(int[] parent, int i) {
        while (parent[i] != i) { parent[i] = parent[parent[i]]; i = parent[i]; }
        return i;
    }

    static void union(int[] parent, int a, int b) {
        parent[find(parent, a)] = find(parent, b);
    }
}
