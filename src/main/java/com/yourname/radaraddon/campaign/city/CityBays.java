package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * CITY-27 (user 11-05, a capital by a bay with a small pier on it: "如果还能更聪明一点 识别这个海湾或者说入海口水体来建造大型港口就更神了"):
 * the town's harbour water read from the ground - a bay (sea water with land round most of it, wider than a river, open to the
 * sea) or an estuary (a river that meets wide sea water inside the town). Read once, before anything is planned; the planner
 * lays its great port on this water's shore.
 * <p>
 * Over the square of half side r + {@link #MARGIN} round the town: the sea's water (wet, its surface within 2 of the sea level);
 * the distance from each of its columns to the land; how sheltered each is (of {@link #RAYS} rays {@link #RAY} long, those that
 * meet land). A lake (sea-level water with no open water and not reaching the square's edge) is no harbour.
 */
public final class CityBays {
    private CityBays() {
    }

    public static final int NONE = 0, BAY = 1, ESTUARY = 2;
    public static final String[] KINDS = {"none", "bay", "estuary"};

    /** The harbour water found. */
    public static final class Harbour {
        public int kind;
        /** Its water: a bay's sheltered basin; at an estuary, the sea's within {@link #MOUTH_REACH} of the river's mouth (the river's own within {@link #RIVER_REACH}). */
        public final Set<Long> water = new HashSet<>();
        /** An estuary's river: its narrow water, and the narrow water within 40 of its mouth (no pier, no ship there). */
        public final Set<Long> channel = new HashSet<>();
        /** A bay's mouth (the middle of where its basin meets the open water) or the river's mouth. */
        public int mouthX, mouthZ;
        /** From the harbour out to the open sea (a unit vector). */
        public double outX, outZ;
        /** Its water within the town (radius - 6), the widest of it (distance to the land), the open sea's side. */
        public int inside, widest;
        public String why = "";
    }

    static final int RAYS = 16, RAY = 96, MARGIN = 96;
    /** A sheltered column: land met by this share of the rays at least. */
    static final double SHELTER = 10 / 16.0;
    /** A bay's water within the town at least; an estuary's mouth within this share of the radius. */
    static final int BAY_MIN = 1500;
    /** A bay's half width inside the town at least (wider than a river, room for piers: an inlet 50 wide is the sea's creek). */
    static final int BAY_WIDE = 30;
    static final double MOUTH_IN = 0.85;
    /** An estuary's harbour water: the sea's water within this of the river's mouth (along the water). */
    static final int MOUTH_REACH = 140;
    /** ... and up the river only this far from its mouth. */
    static final int RIVER_REACH = 30;

    /**
     * Finds the harbour water of the town at (cx, cz) of radius r; {@code river}: the half width a river stays under (wider water
     * is the sea's: CityParams.bridgeSpan / 2 + 1). The bay with the most water inside the town, else an estuary, else none.
     */
    public static Harbour find(CityTerrain t, int cx, int cz, int r, int river) {
        Harbour out = new Harbour();
        int M = r + MARGIN, n = 2 * M + 1, x0 = cx - M, z0 = cz - M, sea = t.seaLevel();
        boolean[] wat = new boolean[n * n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int x = x0 + i, z = z0 + j, w = t.water(x, z);
                wat[i * n + j] = w > t.ground(x, z) && Math.abs(w - sea) <= 2;
            }
        float[] dist = distance(wat, n);
        // how sheltered (every other column: a ray every 22.5 degrees, a step of 2)
        float[] shelter = new float[n * n];
        double[] rx = new double[RAYS], rz = new double[RAYS];
        for (int k = 0; k < RAYS; k++) { rx[k] = Math.cos(2 * Math.PI * k / RAYS); rz[k] = Math.sin(2 * Math.PI * k / RAYS); }
        for (int i = 0; i < n; i += 2)
            for (int j = 0; j < n; j += 2) {
                if (!wat[i * n + j]) continue;
                int closed = 0;
                for (int k = 0; k < RAYS; k++)
                    for (int s = 2; s <= RAY; s += 2) {
                        int a = (int) Math.round(i + rx[k] * s), b = (int) Math.round(j + rz[k] * s);
                        if (a < 0 || b < 0 || a >= n || b >= n) break;      // out of the square: open
                        if (!wat[a * n + b]) { closed++; break; }
                    }
                shelter[i * n + j] = closed / (float) RAYS;
            }
        // the sea's water bodies: a lake is none of the sea's (no open water in it, off the square's edge)
        int[] body = new int[n * n];
        java.util.Arrays.fill(body, -1);
        java.util.List<Boolean> open = new java.util.ArrayList<>();
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int c0 = 0; c0 < n * n; c0++) {
            if (!wat[c0] || body[c0] >= 0) continue;
            int id = open.size();
            boolean op = false;
            body[c0] = id; q.add(c0);
            while (!q.isEmpty()) {
                int c = q.poll(), i = c / n, j = c % n;
                if (i == 0 || j == 0 || i == n - 1 || j == n - 1) op = true;
                if (i % 2 == 0 && j % 2 == 0 && dist[c] >= 8 && shelter[c] < 0.5f) op = true;
                for (int[] d : D4) {
                    int a = i + d[0], b = j + d[1];
                    if (a < 0 || b < 0 || a >= n || b >= n) continue;
                    int m = a * n + b;
                    if (wat[m] && body[m] < 0) { body[m] = id; q.add(m); }
                }
            }
            open.add(op);
        }
        // a bay: a body of sheltered water (3 and more from the land) in the sea's water, wider than a river somewhere
        boolean[] seen = new boolean[n * n];
        int bestIn = 0;
        java.util.List<Integer> best = null;
        StringBuilder why = new StringBuilder();
        for (int c0 = 0; c0 < n * n; c0++) {
            if (seen[c0] || !basin(wat, dist, shelter, n, c0) || !open.get(body[c0])) continue;
            java.util.List<Integer> comp = new java.util.ArrayList<>();
            seen[c0] = true; q.add(c0);
            int in = 0, widest = 0;
            while (!q.isEmpty()) {
                int c = q.poll(), i = c / n, j = c % n;
                comp.add(c);
                if (Math.hypot(i - M, j - M) <= r - 6) { in++; widest = Math.max(widest, (int) dist[c]); }   // its width where the town is (off the square's edge)
                for (int[] d : D4) {
                    int a = i + d[0], b = j + d[1];
                    if (a < 0 || b < 0 || a >= n || b >= n) continue;
                    int m = a * n + b;
                    if (!seen[m] && basin(wat, dist, shelter, n, m)) { seen[m] = true; q.add(m); }
                }
            }
            if (comp.size() >= 200) why.append(" basin ").append(comp.size()).append(" (").append(in).append(" inside, ").append(widest).append(" wide)");
            if (in >= BAY_MIN && widest >= Math.max(river, BAY_WIDE) && in > bestIn) { bestIn = in; best = comp; out.widest = widest; }
        }
        if (best != null) {
            out.kind = BAY;
            out.inside = bestIn;
            Set<Integer> in = new HashSet<>(best);
            long sx = 0, sz = 0, mx = 0, mz = 0, mn = 0;
            for (int c : best) {
                int i = c / n, j = c % n;
                out.water.add(CityPlan.cell(x0 + i, z0 + j));
                sx += i; sz += j;
                boolean mouth = false;                                   // beside open water of the sea that is not the basin's
                for (int[] d : D4) {
                    int a = i + d[0], b = j + d[1];
                    if (a < 0 || b < 0 || a >= n || b >= n) continue;
                    int m = a * n + b;
                    if (wat[m] && dist[m] >= 3 && !in.contains(m)) mouth = true;
                }
                if (mouth) { mx += i; mz += j; mn++; }
            }
            double gx = sx / (double) best.size(), gz = sz / (double) best.size();
            if (mn > 0) { out.mouthX = x0 + (int) (mx / mn); out.mouthZ = z0 + (int) (mz / mn); }
            else { out.mouthX = x0 + (int) gx; out.mouthZ = z0 + (int) gz; }
            double ox = out.mouthX - x0 - gx, oz = out.mouthZ - z0 - gz, ol = Math.hypot(ox, oz);
            out.outX = ol < 1 ? 1 : ox / ol; out.outZ = ol < 1 ? 0 : oz / ol;
            out.why = "bay of " + best.size() + " columns, " + bestIn + " inside, " + out.widest + " wide, its mouth at " + out.mouthX + "," + out.mouthZ + why;
            return out;
        }
        // an estuary: a river (narrow water far from any wide water) whose mouth - where it meets the wide water - lies in the town
        int[] toWide = new int[n * n];
        java.util.Arrays.fill(toWide, Integer.MAX_VALUE);
        for (int c = 0; c < n * n; c++) if (wat[c] && dist[c] >= river) { toWide[c] = 0; q.add(c); }
        while (!q.isEmpty()) {
            int c = q.poll(), i = c / n, j = c % n;
            for (int[] d : D4) {
                int a = i + d[0], b = j + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n) continue;
                int m = a * n + b;
                if (wat[m] && toWide[m] == Integer.MAX_VALUE) { toWide[m] = toWide[c] + 1; q.add(m); }
            }
        }
        int reach = river + 6;
        java.util.Arrays.fill(seen, false);
        double bestD = Double.MAX_VALUE;
        int mouth = -1;
        java.util.List<Integer> river0 = null;
        for (int c0 = 0; c0 < n * n; c0++) {
            if (seen[c0] || !wat[c0] || dist[c0] >= river || toWide[c0] <= reach || toWide[c0] == Integer.MAX_VALUE || !open.get(body[c0])) continue;
            java.util.List<Integer> comp = new java.util.ArrayList<>();
            seen[c0] = true; q.add(c0);
            int foot = -1;
            while (!q.isEmpty()) {
                int c = q.poll(), i = c / n, j = c % n;
                comp.add(c);
                if (toWide[c] == reach + 1 && (foot < 0 || Math.hypot(i - M, j - M) < Math.hypot(foot / n - M, foot % n - M))) foot = c;
                for (int[] d : D4) {
                    int a = i + d[0], b = j + d[1];
                    if (a < 0 || b < 0 || a >= n || b >= n) continue;
                    int m = a * n + b;
                    if (!seen[m] && wat[m] && dist[m] < river && toWide[m] > reach && toWide[m] != Integer.MAX_VALUE) { seen[m] = true; q.add(m); }
                }
            }
            if (comp.size() < 400 || foot < 0) continue;               // a river, not a creek
            why.append(" river ").append(comp.size()).append(" meeting the sea at ").append(x0 + foot / n).append(",").append(z0 + foot % n);
            double dd = Math.hypot(foot / n - M, foot % n - M);
            if (dd <= MOUTH_IN * r && dd < bestD) { bestD = dd; mouth = foot; river0 = comp; }
        }
        if (mouth < 0) { out.why = "no bay, no estuary:" + why; return out; }
        out.kind = ESTUARY;
        out.mouthX = x0 + mouth / n; out.mouthZ = z0 + mouth % n;
        for (int c : river0) out.channel.add(CityPlan.cell(x0 + c / n, z0 + c % n));
        for (int c = 0; c < n * n; c++) if (wat[c] && dist[c] < river && Math.hypot(c / n - mouth / n, c % n - mouth % n) <= 40) out.channel.add(CityPlan.cell(x0 + c / n, z0 + c % n));
        // its water: the sea's within MOUTH_REACH of the mouth along the water (the river's last stretch and the wide water off it)
        int[] far = new int[n * n];
        java.util.Arrays.fill(far, -1);
        far[mouth] = 0; q.add(mouth);
        Set<Integer> riverIn = new HashSet<>(river0);
        double wx = 0, wz = 0; int wn = 0;
        while (!q.isEmpty()) {
            int c = q.poll(), i = c / n, j = c % n;
            out.water.add(CityPlan.cell(x0 + i, z0 + j));
            if (Math.hypot(i - M, j - M) <= r - 6) { out.inside++; out.widest = Math.max(out.widest, (int) dist[c]); }
            if (dist[c] >= river && far[c] <= 60) { wx += i; wz += j; wn++; }
            if (far[c] >= MOUTH_REACH) continue;
            for (int[] d : D4) {
                int a = i + d[0], b = j + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n) continue;
                int m = a * n + b;
                if (riverIn.contains(m) && far[c] + 1 > RIVER_REACH) continue;   // up the river only its last stretch (the town's river works above it)
                if (wat[m] && far[m] < 0) { far[m] = far[c] + 1; q.add(m); }
            }
        }
        double ox = wn > 0 ? wx / wn - mouth / n : 1, oz = wn > 0 ? wz / wn - mouth % n : 0, ol = Math.hypot(ox, oz);
        out.outX = ol < 1e-6 ? 1 : ox / ol; out.outZ = ol < 1e-6 ? 0 : oz / ol;
        out.why = "estuary at " + out.mouthX + "," + out.mouthZ + " (" + (int) bestD + " from the middle), its water " + out.water.size() + " columns, " + out.inside + " inside, " + out.widest + " wide;" + why;
        return out;
    }

    static final int[][] D4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private static boolean basin(boolean[] wat, float[] dist, float[] shelter, int n, int c) {
        if (!wat[c] || dist[c] < 3) return false;
        int i = c / n & ~1, j = c % n & ~1;                             // the shelter of the sampled column next to it
        int s = i * n + j;
        if (!wat[s]) { if (i + 2 < n && wat[(i + 2) * n + j]) s = (i + 2) * n + j; else if (j + 2 < n && wat[i * n + j + 2]) s = i * n + j + 2; else return false; }
        return shelter[s] >= SHELTER;
    }

    /** The distance (chamfer 1 / 1.4) from each water column to the nearest land; the square's edge counts as open water. */
    static float[] distance(boolean[] wat, int n) {
        float[] d = new float[n * n];
        for (int c = 0; c < n * n; c++) d[c] = wat[c] ? 1e9f : 0;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                int c = i * n + j;
                if (d[c] == 0) continue;
                float v = d[c];
                if (i > 0) v = Math.min(v, d[c - n] + 1);
                if (j > 0) v = Math.min(v, d[c - 1] + 1);
                if (i > 0 && j > 0) v = Math.min(v, d[c - n - 1] + 1.4f);
                if (i > 0 && j < n - 1) v = Math.min(v, d[c - n + 1] + 1.4f);
                d[c] = v;
            }
        for (int i = n - 1; i >= 0; i--)
            for (int j = n - 1; j >= 0; j--) {
                int c = i * n + j;
                if (d[c] == 0) continue;
                float v = d[c];
                if (i < n - 1) v = Math.min(v, d[c + n] + 1);
                if (j < n - 1) v = Math.min(v, d[c + 1] + 1);
                if (i < n - 1 && j < n - 1) v = Math.min(v, d[c + n + 1] + 1.4f);
                if (i < n - 1 && j > 0) v = Math.min(v, d[c + n - 1] + 1.4f);
                d[c] = v;
            }
        return d;
    }
}
