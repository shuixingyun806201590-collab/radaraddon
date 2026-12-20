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

    // Temporary direct index for dense city plans. Keep the public map and its iteration
    // order unchanged, and bound the extra working set for sparse or distant islands.
    private static final class Grid {
        final Map<Long,Integer> map;
        final int minX,minZ,width,depth;
        final int[] ids;
        final byte[] visited;
        Grid(Map<Long,Integer> map,long[] all) {
            this.map=map;
            int x0=Integer.MAX_VALUE,z0=x0,x1=Integer.MIN_VALUE,z1=x1;
            for(long cell:all){
                int x=CityPlan.cellX(cell),z=CityPlan.cellZ(cell);
                x0=Math.min(x0,x);z0=Math.min(z0,z);x1=Math.max(x1,x);z1=Math.max(z1,z);
            }
            minX=x0; minZ=z0;
            long w=1L+x1-x0,h=1L+z1-z0;
            boolean dense=all.length>0 && w<=4194304 && h<=4194304 && w*h<=Math.min(4194304L,all.length*5L);
            width=dense?(int)w:0;depth=dense?(int)h:0;
            ids=new int[width*depth];visited=new byte[ids.length];
        }
        int index(long cell){
            int dx=CityPlan.cellX(cell)-minX,dz=CityPlan.cellZ(cell)-minZ;
            return dx>=0 && dz>=0 && dx<width && dz<depth ? dz*width+dx : -1;
        }
        int get(long cell){
            if(width==0)return map.getOrDefault(cell,-1);
            int idx=index(cell);
            return idx<0?-1:ids[idx]-1;
        }
        void put(long cell,int id){
            map.put(cell,id);
            if(width!=0)ids[index(cell)]=id+1;
        }
        boolean visit(long cell,int pass,Set<Long> seen){
            if(width==0)return seen.add(cell);
            int idx=index(cell);
            if(visited[idx]==pass)return false;
            visited[idx]=(byte)pass;
            return true;
        }
    }

    private SiegeSectors(List<SiegeZone> zones, Grid grid) {
        Map<Long,Integer> owner=grid.map;
        this.zones = zones;
        this.owner = owner;
        int n = zones.size();
        size = new int[n];
        touch = new boolean[n][n];
        List<List<Long>> edges=new ArrayList<>(n);
        for(int i=0;i<n;i++)edges.add(new ArrayList<>());
        for (Map.Entry<Long, Integer> e : owner.entrySet()) {
            int id=e.getValue();
            size[id]++;
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            boolean border=false;
            for (int[] d : FOUR) {
                int o = grid.get(CityPlan.cell(x + d[0], z + d[1]));
                if(o!=id){
                    border=true;
                    if(o>=0)touch[id][o]=true;
                }
            }
            if(border)edges.get(id).add(e.getKey());
        }
        outlines = new ArrayList<>();
        for (int i = 0; i < n; i++) outlines.add(trace(grid,edges.get(i),i));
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
        Grid grid=new Grid(owner,all);
        for (long c : all) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), best = -1;
            double bd = Double.MAX_VALUE;
            for (int i = 0; i < zones.size(); i++) {
                SiegeZone s = zones.get(i);
                double d = Math.hypot(x - s.x, z - s.z) / SiegeZone.WEIGHT[s.kind];
                if (d < bd) { bd = d; best = i; }
            }
            if (best >= 0) grid.put(c, best);
        }
        // one piece per sector: keep the piece holding the seed (or the largest), give stray pieces to their main neighbour
        for (int pass = 0; pass < 4; pass++) {
            boolean moved = false;
            Set<Long> seen = new HashSet<>();
            for (long c : all) {
                int id = grid.get(c);
                if (id<0 || !grid.visit(c,pass+1,seen)) continue;
                List<Long> piece = flood(grid, c, id, seen,pass+1);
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
                for (long p : piece) grid.put(p, to);
                moved = true;
            }
            if (!moved) break;
        }
        return new SiegeSectors(zones, grid);
    }

    private static List<Long> flood(Grid grid, long start, int id, Set<Long> seen,int pass) {
        List<Long> out = new ArrayList<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        q.add(start);
        while (!q.isEmpty()) {
            long c = q.poll();
            out.add(c);
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : FOUR) {
                long n = CityPlan.cell(x + d[0], z + d[1]);
                if (grid.get(n)==id && grid.visit(n,pass,seen)) q.add(n);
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
    private static List<List<int[]>> trace(Grid owner,List<Long> border, int id) {
        // directed edges by start corner; a corner can start two edges where the sector pinches, so keep lists
        Map<Long, List<int[]>> from = new HashMap<>();
        List<Long> starts = new ArrayList<>();
        for (long cell:border) {
            int x=CityPlan.cellX(cell),z=CityPlan.cellZ(cell);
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

    private static boolean same(Grid owner,int x,int z,int id) {
        return owner.get(CityPlan.cell(x,z))==id;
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
