package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.LongPredicate;

/**
 * CITY-21 §11 (user 11-04 "反正没有一个合适的地方就积极主动去改地形 改地形也要专门训练"): the banks round ground levelled to one height
 * (the capital's airport field), so the levelling meets the natural ground in a slope one can walk instead of a wall:
 * <ul>
 * <li>below the field, a fill bank falling one block for every block out (earth, grass on top) until it meets the ground; where it
 * runs into water, stone under the water (a revetment) and earth above it;</li>
 * <li>above the field, a cut bank rising one block for every block out until it meets the ground, the ground over it taken off;</li>
 * <li>no water let in: a cut never goes below the water beside it (a lip at the water's surface), and water standing higher than
 * the field beside it is closed off by a dam of stone bricks up to its surface.</li>
 * </ul>
 * Banks go no further than {@link #REACH} and never onto the cells {@code keep} names (a street's line, the plaza, the snapshot's
 * edge, another structure's ground): there the levelled ground ends in a step. The surface is the mean of the highest and the
 * lowest surface that change a block a step at most and keep below (above) the ground clamped to the one-a-step slopes, so two
 * worked cells side by side differ by a block at most and no cut or fill goes deeper than it must. Top-level: the planner's data,
 * built off the server thread.
 */
public final class CityEarthworks {
    /** The farthest a bank runs out from the levelled ground, in blocks. */
    public static final int REACH = 64;
    /** Kinds of bank cell: earth filled up to a slope, ground cut down to one, stone under water, a dam holding water back. */
    public static final int FILL = 0, CUT = 1, UNDER = 2, DAM = 3;
    static final String DIRT = "minecraft:dirt", GRASS = "minecraft:grass_block[snowy=false]", RIPRAP = "minecraft:cobblestone",
            STONE = "minecraft:stone", DAM_BLOCK = "minecraft:stone_bricks";

    /** cell -> {new top y, kind, natural ground y, water surface y or Integer.MIN_VALUE, 1 when raised or dammed to hold water back}. */
    public final Map<Long, int[]> banks = new LinkedHashMap<>();
    /** Blocks put on and taken off; dams and lips the water asked for; steps of more than a block left between worked cells. */
    public long filled, cut;
    public int dams, lips, steps;
    static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};

    /**
     * The banks round {@code top} (cell -> its top block's y, the levelled ground) on {@code t}'s natural ground and water, kept off
     * the cells {@code keep} names, out to {@code reach} steps.
     */
    public static CityEarthworks around(CityTerrain t, Map<Long, Integer> top, LongPredicate keep, int reach) {
        CityEarthworks w = new CityEarthworks();
        // 1. the ground to work: out from the levelled ground step by step (no diagonal: one walks side to side), through every cell
        // whose ground lies off the one-a-step slopes from it (T - d .. T + d); a cell already within them ends the bank there
        Map<Long, Integer> want = new HashMap<>(top), dist = new HashMap<>(), from = new HashMap<>(top);
        ArrayDeque<Long> q = new ArrayDeque<>(top.keySet());
        for (long c : top.keySet()) dist.put(c, 0);
        while (!q.isEmpty()) {
            long c = q.poll();
            int d = dist.get(c), lev = from.get(c), x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (d > 0) {
                int g = t.ground(x, z), h = Math.max(lev - d, Math.min(lev + d, g));
                want.put(c, h);
                if (h == g) continue;
            }
            for (int k = 0; k < 4; k++) {
                long n = CityPlan.cell(x + DX[k], z + DZ[k]);
                if (dist.containsKey(n) || d + 1 > reach || keep.test(n) || t.channel(x + DX[k], z + DZ[k])) continue;
                dist.put(n, d + 1);
                from.put(n, lev);
                q.add(n);
            }
        }
        // the slopes again by the steps over all the ground to work (a cell the bank ended at may be a shorter way round: the surfaces
        // below go every way over it, and the levelled ground must stay their least and most)
        Map<Long, Integer> d2 = new HashMap<>();
        ArrayDeque<Long> q2 = new ArrayDeque<>(top.keySet());
        for (long c : top.keySet()) d2.put(c, 0);
        while (!q2.isEmpty()) {
            long c = q2.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), d = d2.get(c);
            for (int k = 0; k < 4; k++) {
                long n = CityPlan.cell(x + DX[k], z + DZ[k]);
                if (!want.containsKey(n) || d2.containsKey(n)) continue;
                d2.put(n, d + 1);
                from.put(n, from.get(c));
                q2.add(n);
            }
        }
        for (Map.Entry<Long, Integer> e : want.entrySet()) {
            long c = e.getKey();
            if (top.containsKey(c)) continue;
            int lev = from.get(c), d = d2.get(c), g = t.ground(CityPlan.cellX(c), CityPlan.cellZ(c));
            e.setValue(Math.max(lev - d, Math.min(lev + d, g)));
        }
        // 2. the surface: the mean of the highest and the lowest surface that rise or fall a block a step at most and keep below
        // (above) the wanted one - the least deep earthwork that walks; the levelled ground itself stays where it is
        Map<Long, Integer> upper = envelope(want, 1), lower = envelope(want, -1);
        for (Map.Entry<Long, Integer> e : want.entrySet()) {
            long c = e.getKey();
            if (top.containsKey(c)) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), g = t.ground(x, z);
            int h = Math.floorDiv(upper.get(c) + lower.get(c), 2);
            if (h == g) continue;
            boolean wet = t.wet(x, z);
            int s = wet ? t.water(x, z) : Integer.MIN_VALUE;
            if (!wet) w.banks.put(c, new int[]{h, h > g ? FILL : CUT, g, s, 0});
            else if (h > g) w.banks.put(c, new int[]{h, h >= s ? FILL : UNDER, g, s, 0});
            else { w.dams++; w.banks.put(c, new int[]{s, DAM, g, s, 0}); }   // its bed above the surface: hold the water where it is
        }
        for (long c : want.keySet()) {                             // what is left over a block between worked cells (none by the above)
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int k = 0; k < 4; k += 2) {
                long n = CityPlan.cell(x + DX[k], z + DZ[k]);
                if (!want.containsKey(n)) continue;
                int[] a = w.banks.get(c), b = w.banks.get(n);
                if (a == null && b == null || a != null && a[1] == DAM || b != null && b[1] == DAM) continue;
                int ha = a != null ? a[0] : top.containsKey(c) ? top.get(c) : t.ground(x, z);
                int hb = b != null ? b[0] : top.containsKey(n) ? top.get(n) : t.ground(x + DX[k], z + DZ[k]);
                if (Math.abs(ha - hb) > 1) w.steps++;
            }
        }
        w.contain(t, top);
        for (int[] r : w.banks.values()) {
            if (r[1] == CUT) w.cut += r[2] - r[0];
            else w.filled += Math.max(0, r[0] - r[2]);
        }
        return w;
    }

    /**
     * The highest surface ({@code sign} 1) at or below {@code want} - or the lowest at or above it ({@code sign} -1) - that changes a
     * block a step at most over the cells of {@code want}: the least (most) over every cell of its wanted height plus (minus) the
     * steps from it.
     */
    static Map<Long, Integer> envelope(Map<Long, Integer> want, int sign) {
        Map<Long, Integer> h = new HashMap<>();
        PriorityQueue<long[]> q = new PriorityQueue<>(Comparator.comparingLong(o -> o[0]));
        for (Map.Entry<Long, Integer> e : want.entrySet()) {
            h.put(e.getKey(), sign * e.getValue());
            q.add(new long[]{sign * e.getValue(), e.getKey()});
        }
        while (!q.isEmpty()) {
            long[] o = q.poll();
            long c = o[1];
            if (o[0] > h.get(c)) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int k = 0; k < 4; k++) {
                long n = CityPlan.cell(x + DX[k], z + DZ[k]);
                Integer old = h.get(n);
                if (old == null || old <= o[0] + 1) continue;
                h.put(n, (int) o[0] + 1);
                q.add(new long[]{o[0] + 1, n});
            }
        }
        if (sign < 0) h.replaceAll((k, v) -> -v);
        return h;
    }

    /** Top after the works: the levelled ground, a bank's top, else the natural ground. */
    private int topAfter(CityTerrain t, Map<Long, Integer> top, long c) {
        Integer lev = top.get(c);
        if (lev != null) return lev;
        int[] r = banks.get(c);
        return r != null ? r[0] : t.ground(CityPlan.cellX(c), CityPlan.cellZ(c));
    }

    /** Water surface standing over the cell after the works, or Integer.MIN_VALUE. */
    private int waterAfter(CityTerrain t, Map<Long, Integer> top, long c) {
        if (top.containsKey(c)) return Integer.MIN_VALUE;
        int[] r = banks.get(c);
        if (r != null) return r[1] == UNDER && r[0] < r[3] ? r[3] : Integer.MIN_VALUE;
        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
        return t.wet(x, z) ? t.water(x, z) : Integer.MIN_VALUE;
    }

    /**
     * No water let in: wherever water standing at S lies beside a worked cell whose top is now below S with nothing over it, a bank
     * is raised to S (a lip), and a cell of the levelled ground is shut off from the water by turning the water's cell into a dam up
     * to S; again until nothing runs.
     */
    private void contain(CityTerrain t, Map<Long, Integer> top) {
        ArrayDeque<Long> todo = new ArrayDeque<>(banks.keySet());
        for (long c : top.keySet()) {                            // the levelled ground's own edge
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int k = 0; k < 4; k++) {
                long n = CityPlan.cell(x + (k == 0 ? 1 : k == 1 ? -1 : 0), z + (k == 2 ? 1 : k == 3 ? -1 : 0));
                if (!top.containsKey(n)) { todo.add(c); break; }
            }
        }
        int guard = 0;
        while (!todo.isEmpty() && guard++ < 2_000_000) {
            long c = todo.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean mine = top.containsKey(c) || banks.containsKey(c);
            for (int k = 0; k < 4; k++) {
                long n = CityPlan.cell(x + (k == 0 ? 1 : k == 1 ? -1 : 0), z + (k == 2 ? 1 : k == 3 ? -1 : 0));
                boolean theirs = top.containsKey(n) || banks.containsKey(n);
                if (!mine && !theirs) continue;                  // nature's own
                // water in n running onto c, and in c running onto n
                for (int side = 0; side < 2; side++) {
                    long wc = side == 0 ? n : c, dc = side == 0 ? c : n;
                    int s = waterAfter(t, top, wc);
                    if (s == Integer.MIN_VALUE || waterAfter(t, top, dc) != Integer.MIN_VALUE || topAfter(t, top, dc) >= s) continue;
                    if (!top.containsKey(dc) && !banks.containsKey(dc)) continue;   // natural dry ground below the water: as it was
                    if (top.containsKey(dc)) {                    // the levelled ground: shut the water off
                        if (t.channel(CityPlan.cellX(wc), CityPlan.cellZ(wc))) continue;
                        int[] r = banks.get(wc);
                        int g = r != null ? r[2] : t.ground(CityPlan.cellX(wc), CityPlan.cellZ(wc));
                        banks.put(wc, new int[]{s, DAM, g, s, 1});
                        dams++;
                        todo.add(wc);
                    } else {                                       // a bank: up to the water's surface
                        int[] r = banks.get(dc);
                        r[0] = s;
                        r[4] = 1;
                        if (r[1] == CUT && r[0] >= r[2]) banks.remove(dc);   // no cut left at all
                        else if (r[1] == CUT && r[0] > r[2]) r[1] = FILL;
                        lips++;
                        todo.add(dc);
                    }
                }
            }
        }
    }

    /** Writes the banks into the plan. */
    public void write(CityPlan plan) {
        for (Map.Entry<Long, int[]> e : banks.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            int[] r = e.getValue();
            int top = r[0], kind = r[1], g = r[2], s = r[3];
            switch (kind) {
                case FILL -> {
                    for (int y = g + 1; y < top; y++) plan.set(x, y, z, y <= s ? STONE : DIRT);
                    plan.set(x, top, z, GRASS);
                    for (int y = top + 1; y <= Math.max(g, top) + 5; y++) plan.set(x, y, z, CityPlan.AIR);
                }
                case CUT -> {
                    plan.set(x, top, z, GRASS);
                    for (int y = top + 1; y <= g + 5; y++) plan.set(x, y, z, CityPlan.AIR);
                }
                case UNDER -> {
                    for (int y = g + 1; y <= top; y++) plan.set(x, y, z, RIPRAP);
                }
                default -> {
                    for (int y = Math.min(g + 1, top); y <= top; y++) plan.set(x, y, z, DAM_BLOCK);
                }
            }
        }
    }
}
