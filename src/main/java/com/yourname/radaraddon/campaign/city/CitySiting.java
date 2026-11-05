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
    /** CITY-21: the test capital's way in lies this far past its rim (the game knows it by that after a restart). */
    public static final int CAPITAL_WAY_IN = 6;
    /** CITY-21 §10: the zones' search: its grid, the nearest places scored, the most airports tried. */
    public static final int ZONE_GRID = 192, ZONE_SCORED = 240, ZONE_TRIES = 32;

    /** CITY-21: a capital search's progress (the planner's thread writes, the server thread reads) and its stop. */
    public static final class CapitalSearch {
        /**
         * 1 ground near the player, 2 airports near the player, 3 ground in the zones, 4 airports in the zones; CITY-21 §11 ground to be
         * made: 5 places near the player, 6 in the zones, 7 earthwork near the player, 8 in the zones.
         */
        public volatile int stage = 1, total;
        public final java.util.concurrent.atomic.AtomicInteger done = new java.util.concurrent.atomic.AtomicInteger();
        public volatile boolean cancel;
    }

    /**
     * How well a capital fits at x, z, lower better, NaN when it cannot: 37 samples over the disc; the middle (nine samples round the
     * centre) dry, at most ten wet in all - a river or a coast is the town's business, the airport is tried by itself after this; the
     * spread of the ground over the dry ones, each wet sample as much as a block.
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
        if (wet > 10 || n == 0) return Double.NaN;
        double mean = sum / n;
        return Math.sqrt(Math.max(0, sq / n - mean * mean)) + wet;
    }

    /**
     * CITY-21 §10: the test capital's way in (radians, atan2(dz, dx) from the centre): the player's facing ({@code prefer}) unless the
     * way from there to the centre crosses water or climbs much more than the gentlest of the eight compass ways, then that one.
     */
    public static double capitalEntry(CityTerrain t, int x, int z, double prefer) {
        double want = ray(t, x, z, prefer), best = Double.POSITIVE_INFINITY, pick = prefer;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4, c = ray(t, x, z, a);
            if (c < best) { best = c; pick = a; }
        }
        return want <= best + 8 ? prefer : pick;
    }

    /**
     * The climb along a way in from the rim to the centre, every 4 blocks; infinite when water lies on it or within 6 either side (the
     * main street winds a little: a pond beside the line stops it too).
     */
    private static double ray(CityTerrain t, int x, int z, double a) {
        int prev = t.ground(x, z);
        double cost = 0, ca = Math.cos(a), sa = Math.sin(a);
        for (int d = 4; d <= CityParams.CAPITAL_RADIUS + CAPITAL_WAY_IN; d += 4) {
            for (int side = -6; side <= 6; side += 3) {
                int sx = (int) Math.round(x + ca * d - sa * side), sz = (int) Math.round(z + sa * d + ca * side);
                if (t.wet(sx, sz)) return Double.POSITIVE_INFINITY;
            }
            int sx = (int) Math.round(x + ca * d), sz = (int) Math.round(z + sa * d), g = t.ground(sx, sz);
            cost += Math.abs(g - prev);
            prev = g;
        }
        return cost;
    }

    /** The way in's offset from the centre {dx, dz} for an entry angle: CAPITAL_WAY_IN past the rim. */
    public static int[] wayIn(double entry) {
        int out = CityParams.CAPITAL_RADIUS + CAPITAL_WAY_IN;
        return new int[]{(int) Math.round(Math.cos(entry) * out), (int) Math.round(Math.sin(entry) * out)};
    }

    /**
     * CITY-21 (user 11-04 "你这我就只能看到个有人就开始 等半天还是这个 你让我看什么", then "条件太苛刻了 你要么一个指令 然后就在四个控制区里面找
     * 哪里可以生成首都"): where the test command's capital goes. First round the player (px, pz) within CAPITAL_SEARCH on a CAPITAL_STEP
     * grid, each place in the zone {@code only} if given, else in the zone whose polygon holds it (the nearest one outside them all);
     * then, when nothing there will do, every zone's polygon on a ZONE_GRID grid (inset by the radius and BORDER, clear of the zone's
     * no-go discs {x, z, r}), the ZONE_SCORED nearest. Zones not {@code usable} (a town stands, is built or removed there) are passed
     * by, and places within CAPITAL_AVOID of one that failed ({x, z, ...}). Every place scored by {@link #capitalFit}, nearer first
     * (a block of spread for 128 of distance); in that order the first whose airport fits ({@link CityPlanner#airportSite}, every
     * CAPITAL_STRIDE-th cell, the ground levelled as hard as the plan may, the road from {@link #capitalEntry}), at most ZONE_TRIES in the
     * zones; CITY-21 §11: when nothing fits as the ground lies, the ground made ({@link #terraform}), round the player first. {x, z,
     * fit x 10, zone, way in dx, dz, 1 when near the player, 1 when the ground is made, its earthwork}, or null when nothing will do
     * at all (or the search was stopped).
     */
    public static int[] capitalSite(CityTerrain t, CityParams p, int px, int pz, double prefer, double[][] zx, double[][] zz, boolean[] usable,
                                    List<List<double[]>> avoid, int only, int[] failed, CapitalSearch s) {
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(THREADS, r -> { Thread th = new Thread(r, "radaraddon-capital-search"); th.setDaemon(true); return th; });
        try {
            return capitalSite(t, p, px, pz, prefer, zx, zz, usable, avoid, only, failed, s, ex);
        } finally {
            ex.shutdownNow();
        }
    }

    /**
     * CITY-21 §11: threads the search reads the ground with (the generator's heights are dear; the game's world generation reads them
     * from several threads too; {@code t} must bear it).
     */
    public static final int THREADS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));

    /** Runs the jobs on the search's threads, their results in order (null for one that failed). */
    private static <T> List<T> all(java.util.concurrent.ExecutorService ex, List<java.util.concurrent.Callable<T>> jobs) {
        List<T> out = new ArrayList<>();
        try {
            for (java.util.concurrent.Future<T> f : ex.invokeAll(jobs)) {
                try { out.add(f.get()); } catch (java.util.concurrent.ExecutionException e) { throw new RuntimeException(e.getCause()); }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            while (out.size() < jobs.size()) out.add(null);
        }
        return out;
    }

    private static int[] capitalSite(CityTerrain t, CityParams p, int px, int pz, double prefer, double[][] zx, double[][] zz, boolean[] usable,
                                     List<List<double[]>> avoid, int only, int[] failed, CapitalSearch s, java.util.concurrent.ExecutorService ex) {
        List<int[]> near = new ArrayList<>();
        for (int dx = -CAPITAL_SEARCH; dx <= CAPITAL_SEARCH; dx += CAPITAL_STEP)
            for (int dz = -CAPITAL_SEARCH; dz <= CAPITAL_SEARCH; dz += CAPITAL_STEP) {
                if (dx * dx + dz * dz > CAPITAL_SEARCH * CAPITAL_SEARCH) continue;
                int x = px + dx, z = pz + dz, zone = only >= 0 ? only : zoneOf(zx, zz, x, z);
                if (zone >= 0 && usable[zone]) near.add(new int[]{x, z, zone});
            }
        int[] got = tryAll(t, p, px, pz, prefer, near, failed, s, 1, Integer.MAX_VALUE, ex);
        if (got != null || s.cancel) return got;
        List<int[]> far = new ArrayList<>();
        for (int k = 0; k < zx.length; k++) {
            if (!usable[k] || only >= 0 && k != only) continue;
            double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
            for (int i = 0; i < zx[k].length; i++) { minX = Math.min(minX, zx[k][i]); maxX = Math.max(maxX, zx[k][i]); minZ = Math.min(minZ, zz[k][i]); maxZ = Math.max(maxZ, zz[k][i]); }
            for (double x = Math.ceil(minX / ZONE_GRID) * ZONE_GRID; x <= maxX; x += ZONE_GRID)
                for (double z = Math.ceil(minZ / ZONE_GRID) * ZONE_GRID; z <= maxZ; z += ZONE_GRID) {
                    if (!inside(zx[k], zz[k], x, z) || border(zx[k], zz[k], x, z) < CityParams.CAPITAL_RADIUS + BORDER) continue;
                    boolean clear = true;
                    for (double[] a : avoid.get(k)) if (Math.hypot(a[0] - x, a[1] - z) < a[2] + CityParams.CAPITAL_RADIUS) { clear = false; break; }
                    if (clear) far.add(new int[]{(int) x, (int) z, k});
                }
        }
        far.sort(java.util.Comparator.comparingDouble(q -> Math.hypot(q[0] - px, q[1] - pz)));
        if (far.size() > ZONE_SCORED) far = new ArrayList<>(far.subList(0, ZONE_SCORED));
        got = tryAll(t, p, px, pz, prefer, far, failed, s, 3, ZONE_TRIES, ex);
        if (got != null || s.cancel) return got;
        got = terraform(t, p, px, pz, prefer, near, failed, s, 5, ex);   // CITY-21 §11: no ground will do as it is: make it, round the player first
        if (got != null || s.cancel) return got;
        return terraform(t, p, px, pz, prefer, far, failed, s, 6, ex);
    }

    /** CITY-21 §11: places tried for ground made for the airport, and every how many cells its earthwork is estimated from. */
    public static final int TERRA_TRIES = 6, TERRA_STRIDE = 8;

    /**
     * CITY-21 §11 (user 11-04 "反正没有一个合适的地方就积极主动去改地形"): where nothing fits as the ground lies, the place whose airport
     * needs the least earthwork ({@link CityPlanner#airportPlace} with water allowed: the plan makes that ground and its banks,
     * {@link CityEarthworks}). Places with a dry middle ({@link #looseFit}) and a dry way in, the TERRA_TRIES best by fit and nearness,
     * all on the ground with its shallow water drained (as the plan drains a swamp).
     */
    private static int[] terraform(CityTerrain t0, CityParams p, int px, int pz, double prefer, List<int[]> places, int[] failed, CapitalSearch s, int stage,
                                   java.util.concurrent.ExecutorService ex) {
        CityTerrain t = CityPlanner.drained(t0);                 // as the plan will drain a swamp (CityPlanner.drainedPlan)
        s.stage = stage; s.done.set(0); s.total = places.size();
        List<java.util.concurrent.Callable<double[]>> score = new ArrayList<>();
        for (int[] q : places)
            score.add(() -> {
                s.done.incrementAndGet();
                if (s.cancel) return null;
                for (int i = 0; i + 1 < failed.length; i += 2) if (Math.hypot(failed[i] - q[0], failed[i + 1] - q[1]) < CAPITAL_AVOID) return null;
                double fit = looseFit(t, q[0], q[1]);
                if (Double.isNaN(fit)) return null;
                double entry = capitalEntry(t, q[0], q[1], prefer);
                if (ray(t, q[0], q[1], entry) == Double.POSITIVE_INFINITY) return null;   // the main street would start in the water
                return new double[]{q[0], q[1], fit, fit + Math.hypot(q[0] - px, q[1] - pz) / 128, q[2], entry};
            });
        List<double[]> ok = new ArrayList<>();
        for (double[] o : all(ex, score)) if (o != null) ok.add(o);
        if (s.cancel) return null;
        ok.sort(java.util.Comparator.comparingDouble((double[] o) -> o[3]));
        if (ok.size() > TERRA_TRIES) ok = new ArrayList<>(ok.subList(0, TERRA_TRIES));
        s.stage = stage + 2; s.done.set(0); s.total = ok.size();
        List<java.util.concurrent.Callable<int[]>> dig = new ArrayList<>();
        for (double[] o : ok)
            dig.add(() -> {
                if (s.cancel) return null;
                int x = (int) o[0], z = (int) o[1];
                int[] w = wayIn(o[5]);
                CityPlanner.AirSite a = CityPlanner.airportPlace(t, p, x, z, Math.atan2(w[1], w[0]), k -> false, TERRA_STRIDE, false, Integer.MAX_VALUE,
                        CityPlanner.TERRA, CityPlanner.TERRA, true);
                s.done.incrementAndGet();
                return a == null ? null : new int[]{x, z, (int) Math.round(o[2] * 10), (int) o[4], w[0], w[1], stage == 5 ? 1 : 0, 1, (int) Math.min(Integer.MAX_VALUE, a.work)};
            });
        int[] best = null;
        double least = Double.MAX_VALUE;
        for (int[] r : all(ex, dig)) {
            if (r == null) continue;
            double cost = r[8] + Math.hypot(r[0] - px, r[1] - pz) * 20;   // a block of distance as much as twenty of earth
            if (cost < least) { least = cost; best = r; }
        }
        return s.cancel ? null : best;
    }

    /** CITY-21 §11: a capital's fit where its ground is to be made: only the middle (nine samples round the centre) dry; spread and water. */
    public static double looseFit(CityTerrain t, int x, int z) {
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
        double mean = sum / Math.max(1, n);
        return Math.sqrt(Math.max(0, sq / Math.max(1, n) - mean * mean)) + 0.5 * wet;
    }

    /**
     * One stage of {@link #capitalSite}: score the places {x, z, zone}, then try their airports in order (at most {@code tries}),
     * a batch at a time on the search's threads, the first in order that fits.
     */
    private static int[] tryAll(CityTerrain t, CityParams p, int px, int pz, double prefer, List<int[]> places, int[] failed, CapitalSearch s, int stage, int tries,
                                java.util.concurrent.ExecutorService ex) {
        s.stage = stage; s.done.set(0); s.total = places.size();
        List<java.util.concurrent.Callable<double[]>> score = new ArrayList<>();
        for (int[] q : places)
            score.add(() -> {
                s.done.incrementAndGet();
                if (s.cancel) return null;
                for (int i = 0; i + 1 < failed.length; i += 2) if (Math.hypot(failed[i] - q[0], failed[i + 1] - q[1]) < CAPITAL_AVOID) return null;
                double fit = capitalFit(t, q[0], q[1]);
                return Double.isNaN(fit) ? null : new double[]{q[0], q[1], fit, fit + Math.hypot(q[0] - px, q[1] - pz) / 128, q[2]};
            });
        List<double[]> ok = new ArrayList<>();
        for (double[] o : all(ex, score)) if (o != null) ok.add(o);
        if (s.cancel) return null;
        ok.sort(java.util.Comparator.comparingDouble((double[] o) -> o[3]));
        if (ok.size() > tries) ok = new ArrayList<>(ok.subList(0, tries));
        s.stage = stage + 1; s.done.set(0); s.total = ok.size();
        for (int i = 0; i < ok.size(); i += THREADS) {
            List<java.util.concurrent.Callable<int[]>> batch = new ArrayList<>();
            for (double[] o : ok.subList(i, Math.min(ok.size(), i + THREADS)))
                batch.add(() -> {
                    if (s.cancel) return null;
                    int x = (int) o[0], z = (int) o[1];
                    int[] w = wayIn(capitalEntry(t, x, z, prefer));
                    CityAirport ap = CityPlanner.airportSite(t, p, x, z, Math.atan2(w[1], w[0]), k -> false, CAPITAL_STRIDE, true, Integer.MAX_VALUE,
                            CityPlanner.AIR_CUT_MAX, CityPlanner.AIR_FILL_MAX);
                    if (ap != null)                              // CITY-21 §11: the samples fit; every cell as the plan will look at them
                        ap = CityPlanner.airportSite(t, p, x, z, Math.atan2(w[1], w[0]), k -> false, 1, true, Integer.MAX_VALUE, CityPlanner.AIR_CUT_MAX, CityPlanner.AIR_FILL_MAX);
                    s.done.incrementAndGet();
                    return ap == null ? null : new int[]{x, z, (int) Math.round(o[2] * 10), (int) o[4], w[0], w[1], stage == 1 ? 1 : 0, 0, 0};
                });
            for (int[] r : all(ex, batch)) if (r != null) return r;
            if (s.cancel) return null;
        }
        return null;
    }

    /** The zone whose polygon holds x, z; outside them all the nearest; -1 when there are none. */
    public static int zoneOf(double[][] zx, double[][] zz, double x, double z) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int k = 0; k < zx.length; k++) {
            if (inside(zx[k], zz[k], x, z)) return k;
            double d = border(zx[k], zz[k], x, z);
            if (d < bd) { bd = d; best = k; }
        }
        return best;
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
