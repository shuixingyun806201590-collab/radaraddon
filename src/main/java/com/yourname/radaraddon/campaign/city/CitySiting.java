package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * CITY-2: where a zone's city goes. Candidates on a grid inside the zone polygon (far enough from its border for the city and an
 * approach), outside every no-go disc (campaign nodes with their spacing, exclusions, ruins), shuffled by the seed and capped so
 * the game can score them a few a tick from generator heights. A candidate is usable when its centre and nearly all of its ground
 * are dry; the flattest wins, a coast within reach counts in its favour (a harbour town).
 */
public final class CitySiting {
    private CitySiting() {}

    /** Inset from the zone border beyond the city radius (room for the approach road). */
    public static final int BORDER = 64;
    /** Most candidates scored per zone. */
    public static final int MAX_CANDIDATES = 96;
    /** Samples of one score: a 5 × 5 grid over the city, eight round it for a coast. */
    public static final int SAMPLES = 33;

    /** Deterministic candidate list: {x, z} inside the polygon, inset, outside the discs {x, z, r}. */
    public static List<int[]> candidates(double[] px, double[] pz, List<double[]> avoid, int radius, int step, long seed, boolean ignoreAvoid) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < px.length; i++) { minX = Math.min(minX, px[i]); maxX = Math.max(maxX, px[i]); minZ = Math.min(minZ, pz[i]); maxZ = Math.max(maxZ, pz[i]); }
        List<int[]> out = new ArrayList<>();
        for (double x = Math.ceil(minX / step) * step; x <= maxX; x += step)
            for (double z = Math.ceil(minZ / step) * step; z <= maxZ; z += step) {
                if (!inside(px, pz, x, z) || border(px, pz, x, z) < radius + BORDER) continue;
                boolean clear = true;
                if (!ignoreAvoid) for (double[] a : avoid) if (Math.hypot(a[0] - x, a[1] - z) < a[2] + radius) { clear = false; break; }
                if (clear) out.add(new int[]{(int) x, (int) z});
            }
        java.util.Collections.shuffle(out, new Random(seed));
        return out.size() > MAX_CANDIDATES ? new ArrayList<>(out.subList(0, MAX_CANDIDATES)) : out;
    }

    /** CITY-8: the largest radius a town grows to on ground that is mostly water or hills. */
    public static final double MAX_GROWTH = 1.45;

    /**
     * CITY-8 (user 11-03 "海岸城和山地城太小了"): the town's radius for this site. A 7 x 7 sample grid over a disc 1.45 times the
     * base radius measures how much of it is dry and how rough it is; where water or slopes take ground, the town reaches further
     * so its buildable area comes near a flat town of the base radius (up to 1.45 times the base, 174 for 120).
     */
    public static int radius(CityTerrain t, int x, int z, int base) {
        double reach = base * MAX_GROWTH;
        int dry = 0, all = 0;
        double sum = 0, sq = 0;
        for (int i = -3; i <= 3; i++)
            for (int j = -3; j <= 3; j++) {
                if (i * i + j * j > 10) continue;               // a rough disc
                int sx = (int) Math.round(x + i * reach / 3), sz = (int) Math.round(z + j * reach / 3);
                all++;
                if (t.wet(sx, sz)) continue;
                dry++;
                int g = t.ground(sx, sz);
                sum += g; sq += (double) g * g;
            }
        if (dry == 0) return base;
        double mean = sum / dry, sd = Math.sqrt(Math.max(0, sq / dry - mean * mean));
        double buildable = (double) dry / all * Math.min(1, 7.0 / Math.max(sd, 1));
        // growth a little more than the lost area (water and slopes also take ground near what is built: quays, embankments)
        double f = Math.min(MAX_GROWTH, Math.pow(1 / Math.max(buildable, 0.2), 0.75));
        return (int) Math.min(Math.floor(base * MAX_GROWTH), Math.round(base * Math.max(1, f)));
    }

    /** Score of a site (lower is better) or NaN when it is unusable (wet centre, more than 3 of 25 samples wet). */
    public static double score(CityTerrain t, int x, int z, int radius) {
        if (t.wet(x, z)) return Double.NaN;
        int wet = 0, inner = 0, n = 0;
        double sum = 0, sq = 0;
        double r = radius * 0.8;
        for (int i = -2; i <= 2; i++)
            for (int j = -2; j <= 2; j++) {
                int sx = (int) Math.round(x + i * r / 2), sz = (int) Math.round(z + j * r / 2);
                if (t.wet(sx, sz)) { wet++; if (Math.abs(i) <= 1 && Math.abs(j) <= 1) inner++; continue; }
                int g = t.ground(sx, sz);
                sum += g; sq += (double) g * g; n++;
            }
        // CITY-8: a river through the town is welcome (quays, a bridge); the middle of the town stays dry
        if (wet > 7 || inner > 1 || n == 0) return Double.NaN;
        double mean = sum / n, sd = Math.sqrt(Math.max(0, sq / n - mean * mean));
        boolean coast = false;
        for (int k = 0; k < 8 && !coast; k++) {
            double a = k * Math.PI / 4;
            int sx = (int) Math.round(x + Math.cos(a) * (radius + 60)), sz = (int) Math.round(z + Math.sin(a) * (radius + 60));
            coast = t.wet(sx, sz);
        }
        return sd - (coast || wet > 0 ? 4 : 0);
    }

    /** Best usable candidate {x, z} (all scored at once: offline and tests; the game scores a few a tick), or null. */
    public static int[] pick(CityTerrain t, double[] px, double[] pz, List<double[]> avoid, int radius, int step, long seed, boolean ignoreAvoid) {
        int[] best = null;
        double bs = Double.MAX_VALUE;
        for (int[] c : candidates(px, pz, avoid, radius, step, seed, ignoreAvoid)) {
            double s = score(t, c[0], c[1], radius);
            if (!Double.isNaN(s) && s < bs) { bs = s; best = c; }
        }
        return best;
    }

    /** CITY-21: the test command's search: how far round the player, its grid, how far from a place that failed. */
    public static final int CAPITAL_SEARCH = 240, CAPITAL_STEP = 40, CAPITAL_AVOID = 96;
    /** CITY-21: every how many cells of the airport's ground the search looks at (the plan looks at every one). */
    public static final int CAPITAL_STRIDE = 4;

    /** CITY-21: a capital search's progress (the planner's thread writes, the server thread reads) and its stop. */
    public static final class CapitalSearch {
        /** 1 ground, 2 the airport. */
        public volatile int stage = 1, done, total;
        public volatile boolean cancel;
    }

    /**
     * How well a capital fits at x, z, lower better, NaN when it cannot: a capital needs dry flat land on every side (its airport lies
     * in one quarter of the outer ring, and which one the planner chooses), so 37 samples over the disc, none of the centre's wet, at
     * most four wet in all (each costs as much as 2.5 blocks of spread); the spread of the ground over the dry ones.
     */
    public static double capitalFit(CityTerrain t, int x, int z) {
        if (t.wet(x, z)) return Double.NaN;
        double r = CityParams.CAPITAL_RADIUS * 0.85 / 3;
        int wet = 0, n = 0;
        double sum = 0, sq = 0;
        for (int i = -3; i <= 3; i++)
            for (int j = -3; j <= 3; j++) {
                if (i * i + j * j > 10) continue;
                int sx = (int) Math.round(x + i * r), sz = (int) Math.round(z + j * r);
                if (t.wet(sx, sz)) { if (i * i + j * j <= 2) return Double.NaN; wet++; continue; }
                int g = t.ground(sx, sz);
                sum += g; sq += (double) g * g; n++;
            }
        if (wet > 4 || n == 0) return Double.NaN;
        double mean = sum / n;
        return Math.sqrt(Math.max(0, sq / n - mean * mean)) + 2.5 * wet;
    }

    /**
     * CITY-21 (user 11-04 "你这我就只能看到个有人就开始 等半天还是这个 你让我看什么": the command's capital on wet, hilly ground came out
     * empty): where the test command's capital goes, round px, pz within CAPITAL_SEARCH on a CAPITAL_STEP grid, clear of the places that
     * failed ({x, z, ...}). Every centre scored by {@link #capitalFit}, nearer first on a tie (a block of spread for 64 of distance);
     * then in that order the first whose airport fits ({@link CityPlanner#airportSite}, every CAPITAL_STRIDE-th cell, the road arriving
     * from {@code entry}). {x, z, fit x 10}, or null when nothing fits (or the search was stopped).
     */
    public static int[] capitalSite(CityTerrain t, CityParams p, int px, int pz, double entry, int[] failed, CapitalSearch s) {
        List<int[]> cand = new ArrayList<>();
        for (int dx = -CAPITAL_SEARCH; dx <= CAPITAL_SEARCH; dx += CAPITAL_STEP)
            for (int dz = -CAPITAL_SEARCH; dz <= CAPITAL_SEARCH; dz += CAPITAL_STEP) {
                if (dx * dx + dz * dz > CAPITAL_SEARCH * CAPITAL_SEARCH) continue;
                boolean near = false;
                for (int i = 0; i + 1 < failed.length && !near; i += 2) near = Math.hypot(failed[i] - px - dx, failed[i + 1] - pz - dz) < CAPITAL_AVOID;
                if (!near) cand.add(new int[]{px + dx, pz + dz});
            }
        s.total = cand.size();
        List<double[]> ok = new ArrayList<>();
        for (int[] q : cand) {
            if (s.cancel) return null;
            double fit = capitalFit(t, q[0], q[1]);
            s.done++;
            if (!Double.isNaN(fit)) ok.add(new double[]{q[0], q[1], fit, fit + Math.hypot(q[0] - px, q[1] - pz) / 64});
        }
        ok.sort(java.util.Comparator.comparingDouble((double[] o) -> o[3]));
        s.stage = 2; s.done = 0; s.total = ok.size();
        for (double[] o : ok) {
            if (s.cancel) return null;
            int x = (int) o[0], z = (int) o[1];
            CityAirport ap = CityPlanner.airportSite(t, p, x, z, entry, k -> false, CAPITAL_STRIDE, true, Integer.MAX_VALUE);
            s.done++;
            if (ap != null) return new int[]{x, z, (int) Math.round(o[2] * 10)};
        }
        return null;
    }

    static boolean inside(double[] px, double[] pz, double x, double z) {
        boolean in = false;
        for (int i = 0, j = px.length - 1; i < px.length; j = i++)
            if ((pz[i] > z) != (pz[j] > z) && x < (px[j] - px[i]) * (z - pz[i]) / (pz[j] - pz[i]) + px[i]) in = !in;
        return in;
    }

    /** Distance from (x, z) to the nearest polygon edge. */
    static double border(double[] px, double[] pz, double x, double z) {
        double best = Double.MAX_VALUE;
        for (int i = 0, j = px.length - 1; i < px.length; j = i++) {
            double ax = px[j], az = pz[j], dx = px[i] - ax, dz = pz[i] - az, l2 = dx * dx + dz * dz;
            double tt = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / l2));
            best = Math.min(best, Math.hypot(ax + tt * dx - x, az + tt * dz - z));
        }
        return best;
    }
}
