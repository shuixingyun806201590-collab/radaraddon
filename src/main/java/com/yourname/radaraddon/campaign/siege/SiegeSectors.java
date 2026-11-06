package com.yourname.radaraddon.campaign.siege;

import com.yourname.radaraddon.campaign.city.CityPlan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PL-016 S0 (user 11-06 "不要是圆形的 多边形拼接在一起"): the town cut into capture sectors that tile it - every town cell belongs to
 * the seed nearest it (distance divided by the seed kind's weight), each sector one connected piece holding its seed (stray
 * pieces join the neighbour they share most edge with), borders running along block edges. Gives each cell's sector, the sectors'
 * outlines (for the Xaero world map) and which sectors touch (for the director). Deterministic; pure Java.
 */
public final class SiegeSectors {
    private static final int[][] FOUR = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    public final List<SiegeZone> zones;
    /** cell (CityPlan.cell) -> sector index. */
    public final Map<Long, Integer> owner;
    /** cells per sector. */
    public final int[] size;
    /** sectors sharing at least one block edge. */
    public final boolean[][] touch;
    /** per sector: its outline loops (block corner points x,z; collinear corners dropped). */
    public final List<List<List<int[]>>> outlines;

    private SiegeSectors(List<SiegeZone> zones, Map<Long, Integer> owner) {
        this.zones = zones;
        this.owner = owner;
        int n = zones.size();
        size = new int[n];
        touch = new boolean[n][n];
        for (Map.Entry<Long, Integer> e : owner.entrySet()) {
            size[e.getValue()]++;
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            for (int[] d : FOUR) {
                Integer o = owner.get(CityPlan.cell(x + d[0], z + d[1]));
                if (o != null && !o.equals(e.getValue())) touch[e.getValue()][o] = true;
            }
        }
        outlines = new ArrayList<>();
        for (int i = 0; i < n; i++) outlines.add(trace(owner, i));
    }

    /** The sector index of block column (x, z), or -1 outside the town. */
    public int at(int x, int z) {
        Integer o = owner.get(CityPlan.cell(x, z));
        return o == null ? -1 : o;
    }

    public static SiegeSectors of(CityPlan plan) {
        return cut(SiegeSeeds.of(plan), SiegeSeeds.cityCells(plan));
    }

    public static SiegeSectors cut(List<SiegeZone> zones, Set<Long> cells) {
        Map<Long, Integer> owner = new HashMap<>(cells.size() * 2);
        // sorted cells: the result must not depend on the set's iteration order
        long[] all = cells.stream().mapToLong(Long::longValue).sorted().toArray();
        for (long c : all) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), best = -1;
            double bd = Double.MAX_VALUE;
            for (int i = 0; i < zones.size(); i++) {
                SiegeZone s = zones.get(i);
                double d = Math.hypot(x - s.x, z - s.z) / SiegeZone.WEIGHT[s.kind];
                if (d < bd) { bd = d; best = i; }
            }
            if (best >= 0) owner.put(c, best);
        }
        // one piece per sector: keep the piece holding the seed (or the largest), give stray pieces to their main neighbour
        for (int pass = 0; pass < 4; pass++) {
            boolean moved = false;
            Set<Long> seen = new HashSet<>();
            for (long c : all) {
                if (seen.contains(c) || !owner.containsKey(c)) continue;
                int id = owner.get(c);
                List<Long> piece = flood(owner, c, id, seen);
                SiegeZone s = zones.get(id);
                Integer atSeed = owner.get(CityPlan.cell(s.x, s.z));
                boolean main = piece.contains(CityPlan.cell(s.x, s.z)) || (atSeed == null || atSeed != id) && isLargest(owner, piece, id);
                if (main) continue;
                Map<Integer, Integer> border = new HashMap<>();
                for (long p : piece) {
                    int x = CityPlan.cellX(p), z = CityPlan.cellZ(p);
                    for (int[] d : FOUR) {
                        Integer o = owner.get(CityPlan.cell(x + d[0], z + d[1]));
                        if (o != null && o != id) border.merge(o, 1, Integer::sum);
                    }
                }
                int to = -1, most = 0;
                for (Map.Entry<Integer, Integer> e : border.entrySet())
                    if (e.getValue() > most || e.getValue() == most && e.getKey() < to) { most = e.getValue(); to = e.getKey(); }
                if (to < 0) continue;   // an island with no neighbour: leave it (it cannot be reached on foot either)
                for (long p : piece) owner.put(p, to);
                moved = true;
            }
            if (!moved) break;
        }
        return new SiegeSectors(zones, owner);
    }

    private static List<Long> flood(Map<Long, Integer> owner, long start, int id, Set<Long> seen) {
        List<Long> out = new ArrayList<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        q.add(start);
        seen.add(start);
        while (!q.isEmpty()) {
            long c = q.poll();
            out.add(c);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : FOUR) {
                long n = CityPlan.cell(x + d[0], z + d[1]);
                Integer o = owner.get(n);
                if (o != null && o == id && seen.add(n)) q.add(n);
            }
        }
        return out;
    }

    private static boolean isLargest(Map<Long, Integer> owner, List<Long> piece, int id) {
        int total = 0;
        for (int v : owner.values()) if (v == id) total++;
        return piece.size() * 2 > total;
    }

    /** The sector's boundary as loops of block corners: each cell edge with the sector on its left, chained into loops. */
    private static List<List<int[]>> trace(Map<Long, Integer> owner, int id) {
        // directed edges by start corner; a corner can start two edges where the sector pinches, so keep lists
        Map<Long, List<int[]>> from = new HashMap<>();
        List<Long> starts = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : owner.entrySet()) {
            if (e.getValue() != id) continue;
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            // the cell is [x,x+1] x [z,z+1]
            if (!same(owner, x, z - 1, id)) add(from, starts, x + 1, z, x, z);
            if (!same(owner, x - 1, z, id)) add(from, starts, x, z, x, z + 1);
            if (!same(owner, x, z + 1, id)) add(from, starts, x, z + 1, x + 1, z + 1);
            if (!same(owner, x + 1, z, id)) add(from, starts, x + 1, z + 1, x + 1, z);
        }
        starts.sort(null);
        List<List<int[]>> loops = new ArrayList<>();
        Set<int[]> used = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (long k : starts) {
            for (int[] e0 : from.get(k)) {
                if (used.contains(e0)) continue;
                List<int[]> loop = new ArrayList<>();
                int[] e = e0;
                while (e != null && used.add(e)) {
                    loop.add(new int[]{e[0], e[1]});
                    int[] next = null;
                    for (int[] c : from.getOrDefault(CityPlan.cell(e[2], e[3]), List.of())) if (!used.contains(c)) { next = c; break; }
                    e = next;
                }
                List<int[]> simple = simplify(loop);
                if (!simple.isEmpty()) loops.add(simple);
            }
        }
        return loops;
    }

    private static boolean same(Map<Long, Integer> owner, int x, int z, int id) {
        Integer o = owner.get(CityPlan.cell(x, z));
        return o != null && o == id;
    }

    private static void add(Map<Long, List<int[]>> from, List<Long> starts, int x0, int z0, int x1, int z1) {
        long k = CityPlan.cell(x0, z0);
        List<int[]> l = from.get(k);
        if (l == null) { from.put(k, l = new ArrayList<>()); starts.add(k); }
        l.add(new int[]{x0, z0, x1, z1});
    }

    private static List<int[]> simplify(List<int[]> loop) {
        List<int[]> out = new ArrayList<>();
        int n = loop.size();
        for (int i = 0; i < n; i++) {
            int[] a = loop.get((i + n - 1) % n), b = loop.get(i), c = loop.get((i + 1) % n);
            if ((b[0] - a[0]) * (c[1] - b[1]) - (b[1] - a[1]) * (c[0] - b[0]) != 0) out.add(b);
        }
        return out;
    }
}
