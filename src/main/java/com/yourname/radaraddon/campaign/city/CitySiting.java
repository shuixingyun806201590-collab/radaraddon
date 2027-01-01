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

    /** Score of a site (lower is better), or NaN for a wet centre, more than seven wet samples, or two inner wet samples. */
    public static double score(CityTerrain t, int x, int z, int radius) {
        if (t.accessBonus(x,z,radius)<0 || t.wet(x, z)) return Double.NaN;
        int wet = 0, inner = 0, n = 0;
        double sum = 0, sq = 0;
        double r = radius * 0.8;
        for (int i = -2; i <= 2; i++)
            for (int j = -2; j <= 2; j++) {
                int sx = (int) Math.round(x + i * r / 2), sz = (int) Math.round(z + j * r / 2);
                if (t.wet(sx, sz)) {
                    wet++;
                    if (Math.abs(i) <= 1 && Math.abs(j) <= 1) inner++;
                    // Counts only increase. Once rejected, the remaining detached terrain reads cannot change this result.
                    if (wet > 7 || inner > 1) return Double.NaN;
                    continue;
                }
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

    // ------------------------------------------------------------------ CITY-31: towns where the players go

    /**
     * CITY-31 (user 11-05 "开始做自动刷出了"): a player farther than TOWN_REACH from every town (any state) gets one, TOWN_NEAR to
     * TOWN_FAR from him, the candidates TOWN_STEP apart on a golden-angle spiral over that ring (about 490; a generator height costs
     * about a millisecond in the game).
     */
    public static final int TOWN_REACH = 1400, TOWN_NEAR = 500, TOWN_FAR = 1300, TOWN_STEP = 96;
    /** CITY-31: clear ground between two towns' rims. */
    public static final int TOWN_GAP = 600;
    /** CITY-31: a block of spread for every this many blocks from the player (the nearer of two equal sites wins). */
    public static final double TOWN_DIST = 200;
    /** CITY-31: a town only sited (no work begun, no road fixed to it) gives its place up to a new one when every player is this far. */
    public static final int TOWN_DROP = 3000;
    /** CITY-31: the best sites by their score, of which the first with a dry way in wins. */
    static final int TOWN_SHORTLIST = 8;

    /**
     * CITY-31: the places a town may go round a player {x, z, zone}: on the spiral over the ring, the centre inside a zone's polygon
     * ({@code zx[k] == null}: no such zone) at least the largest town's radius from its border, clear of that zone's no-go discs
     * {x, z, r} by the largest radius too, and of every town {x, z, r} by the two radii and TOWN_GAP.
     */
    public static List<int[]> townCandidates(int px, int pz, double[][] zx, double[][] zz, List<List<double[]>> avoid, List<int[]> towns, int base) {
        int big = (int) Math.floor(base * MAX_GROWTH);
        double in2 = (double) TOWN_NEAR * TOWN_NEAR, out2 = (double) TOWN_FAR * TOWN_FAR;
        int n = (int) Math.ceil(Math.PI * (out2 - in2) / ((double) TOWN_STEP * TOWN_STEP));
        double golden = Math.PI * (3 - Math.sqrt(5));
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double r = Math.sqrt(in2 + (i + 0.5) / n * (out2 - in2)), a = i * golden;
            int x = (int) Math.round(px + r * Math.cos(a)), z = (int) Math.round(pz + r * Math.sin(a)), zone = -1;
            for (int k = 0; k < zx.length && zone < 0; k++) if (zx[k] != null && inside(zx[k], zz[k], x, z) && border(zx[k], zz[k], x, z) >= big) zone = k;
            if (zone < 0) continue;
            boolean clear = true;
            for (double[] q : avoid.get(zone)) if (Math.hypot(q[0] - x, q[1] - z) < q[2] + big) { clear = false; break; }
            for (int j = 0; clear && j < towns.size(); j++) { int[] t = towns.get(j); if (Math.hypot(t[0] - x, t[1] - z) < t[2] + big + TOWN_GAP) clear = false; }
            if (clear) out.add(new int[]{x, z, zone});
        }
        return out;
    }

    /**
     * CITY-31: where a town goes for a player at (px, pz): every candidate scored as a zone's town ({@link #score}) and a block for every
     * TOWN_DIST from the player; of the TOWN_SHORTLIST best the first with a dry way in ({@link #gentlestWay}) wins. {x, z, zone,
     * radius} or null. Generator heights only: the game runs it on the planner's thread.
     */
    public static int[] townSite(CityTerrain t, CityParams p, int px, int pz, double[][] zx, double[][] zz, List<List<double[]>> avoid, List<int[]> towns, int base) {
        List<double[]> best = new ArrayList<>();                  // {score, x, z, zone}, best first
        boolean anywhere = p.mut(CityParams.MUT_TOWN_ANYWHERE);
        for (int[] c : anywhere ? zoneWide(px, pz, zx, zz, avoid, towns, base) : townCandidates(px, pz, zx, zz, avoid, towns, base)) {
            double s = score(t, c[0], c[1], base);
            if (Double.isNaN(s)) continue;
            if (!anywhere) s += Math.hypot(c[0] - px, c[1] - pz) / TOWN_DIST;
            int at = best.size();
            while (at > 0 && best.get(at - 1)[0] > s) at--;
            if (at < TOWN_SHORTLIST) { best.add(at, new double[]{s, c[0], c[1], c[2]}); if (best.size() > TOWN_SHORTLIST) best.remove(TOWN_SHORTLIST); }
        }
        for (double[] b : best) {
            int x = (int) b[1], z = (int) b[2], r = radius(t, x, z, base);
            if (r > base && t.accessBonus(x,z,r)<0) continue;
            if (hasDryWay(t, x, z, r)) return new int[]{x, z, (int) b[3], r};
        }
        return null;
    }

    /** The mutation's sites: the player's zone (else the nearest) as the zone-wide siting saw it, how far from him no matter. */
    private static List<int[]> zoneWide(int px, int pz, double[][] zx, double[][] zz, List<List<double[]>> avoid, List<int[]> towns, int base) {
        int zone = -1;
        double near = Double.POSITIVE_INFINITY;
        for (int k = 0; k < zx.length; k++) {
            if (zx[k] == null) continue;
            double d = inside(zx[k], zz[k], px, pz) ? -1 : border(zx[k], zz[k], px, pz);
            if (d < near) { near = d; zone = k; }
        }
        List<int[]> out = new ArrayList<>();
        if (zone < 0) return out;
        int big = (int) Math.floor(base * MAX_GROWTH);
        for (int[] c : candidates(zx[zone], zz[zone], avoid.get(zone), big, 192, 0x7041L, false)) {
            boolean clear = true;
            for (int[] t : towns) if (Math.hypot(t[0] - c[0], t[1] - c[1]) < t[2] + big + TOWN_GAP) { clear = false; break; }
            if (clear) out.add(new int[]{c[0], c[1], zone});
        }
        return out;
    }

    /**
     * CITY-31: the town a player at (px, pz) is owed, the zones' quota kept: towns {x, z, r, state (1 sited, 2 begun or standing),
     * road (1 fixed to it), zone}; a zone with {@code perZone} towns takes a new one only in the place of one that gives it up
     * ({@link #giveUp}, the players {x, z}), else it is left out. {x, z, zone, radius, index of the town given up or -1}, or null.
     */
    public static int[] townFor(CityTerrain t, CityParams p, int px, int pz, double[][] zx, double[][] zz, List<List<double[]>> avoid, List<int[]> towns,
                                List<int[]> players, int perZone, int base) {
        double[][] ox = zx.clone(), oz = zz.clone();
        int[] drop = new int[zx.length];
        for (int k = 0; k < zx.length; k++) {
            List<int[]> mine = new ArrayList<>();
            List<Integer> at = new ArrayList<>();
            for (int i = 0; i < towns.size(); i++) if (towns.get(i)[5] == k) { mine.add(towns.get(i)); at.add(i); }
            drop[k] = -1;
            if (mine.size() < perZone) continue;
            int g = giveUp(mine, players);
            if (g < 0) { ox[k] = null; oz[k] = null; } else drop[k] = at.get(g);
        }
        int[] site = townSite(t, p, px, pz, ox, oz, avoid, towns, base);
        return site == null ? null : new int[]{site[0], site[1], site[2], site[3], drop[site[2]]};
    }

    /** CITY-31: whether a player at (px, pz) is owed a town: none (any state) within TOWN_REACH of him. Towns {x, z, ...}. */
    public static boolean wantsTown(int px, int pz, List<int[]> towns) {
        for (int[] t : towns) if (Math.hypot(t[0] - px, t[1] - pz) <= TOWN_REACH) return false;
        return true;
    }

    /**
     * CITY-31: of a full zone's towns {x, z, r, state (1 sited, else begun or standing), road (1: a road fixed to it)}, the one that
     * gives its place up to a new town: only sited, no road fixed to it, not the capital, every player {x, z} farther than TOWN_DROP;
     * of those the farthest from the players. Its index, or -1.
     */
    public static int giveUp(List<int[]> towns, List<int[]> players) {
        int pick = -1;
        double far = TOWN_DROP;
        for (int i = 0; i < towns.size(); i++) {
            int[] t = towns.get(i);
            if (t[3] != 1 || t[4] != 0 || CityParams.capitalRadius(t[2])) continue;
            double near = Double.POSITIVE_INFINITY;
            for (int[] p : players) near = Math.min(near, Math.hypot(t[0] - p[0], t[1] - p[1]));
            if (near > far) { far = near; pick = i; }
        }
        return pick;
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
                if (t.wet(sx, sz)) {
                    if (i * i + j * j <= 2 || ++wet > 10) return Double.NaN;
                    continue;
                }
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
        return entry(t, x, z, CityParams.CAPITAL_RADIUS + CAPITAL_WAY_IN, prefer);
    }

    /**
     * CITY-31: a town's own way in (no road to it yet), as the capital's: towards {@code prefer} (the nearest player) unless that way
     * crosses water or climbs more than ENTRY_SLACK over the gentlest of the eight compass ways, then that one.
     */
    public static double townEntry(CityTerrain t, int x, int z, int radius, double prefer) {
        return entry(t, x, z, radius + TOWN_WAY_IN, prefer);
    }

    private static double entry(CityTerrain t, int x, int z, int out, double prefer) {
        double want = ray(t, x, z, prefer, out), best = Double.POSITIVE_INFINITY, pick = prefer;
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4, c = ray(t, x, z, a, out);
            if (c < best) { best = c; pick = a; }
        }
        return want <= best + ENTRY_SLACK ? prefer : pick;
    }

    /** CITY-21 §10, CITY-31: how much more a way in towards the player may climb than the gentlest compass way. */
    public static final double ENTRY_SLACK = 8;

    /** CITY-31: the climb of the gentlest dry way in of the eight compass ways (infinite when every one crosses water). */
    public static double gentlestWay(CityTerrain t, int x, int z, int radius) {
        double best = Double.POSITIVE_INFINITY;
        for (int k = 0; k < 8; k++) best = Math.min(best, ray(t, x, z, k * Math.PI / 4, radius + TOWN_WAY_IN));
        return best;
    }

    /** Siting needs any dry approach; its later entry selection still compares all original directions. */
    static boolean hasDryWay(CityTerrain t, int x, int z, int radius) {
        for (int k = 0; k < 8; k++)
            if (ray(t, x, z, k * Math.PI / 4, radius + TOWN_WAY_IN) < Double.POSITIVE_INFINITY) return true;
        return false;
    }

    /** CITY-31: the climb along the way in at angle a (infinite over water), for the checks. */
    public static double wayClimb(CityTerrain t, int x, int z, double a, int radius) {
        return ray(t, x, z, a, radius + TOWN_WAY_IN);
    }

    /**
     * The climb along a way in from {@code out} (its way in past the rim) to the centre, every 4 blocks; infinite when water lies on it
     * or within 6 either side (the main street winds a little: a pond beside the line stops it too).
     */
    private static double ray(CityTerrain t, int x, int z, double a, int out) {
        int prev = t.ground(x, z);
        double cost = 0, ca = Math.cos(a), sa = Math.sin(a);
        for (int d = 4; d <= out; d += 4) {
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
     * CITY-31: a town's own way in lies this far past its rim (the town's main street reaches ENTRY_SLACK 14 past it): the roads come
     * to it from outside the town's disc (radius + 4), and the road router's 32-block cell holding it must not lie wholly inside that.
     */
    public static final int TOWN_WAY_IN = 12;

    /** CITY-31: a town's own way in {dx, dz} from its centre: TOWN_WAY_IN past its rim. */
    public static int[] townWayIn(double entry, int radius) {
        int out = radius + TOWN_WAY_IN;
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
                if (zone >= 0 && usable[zone] && t.accessBonus(x,z,CityParams.CAPITAL_RADIUS)>=0)
                    near.add(new int[]{x, z, zone});
            }
        int[] got = tryAll(t, p, px, pz, prefer, near, failed, s, 1, Integer.MAX_VALUE, ex);
        if (got != null || s.cancel) return got;
        s.stage = 9;
        s.done.set(0);
        // Keep nearest sites without storing and sorting an entire mainland.
        java.util.Comparator<int[]> byRange = java.util.Comparator.<int[]>comparingDouble(
                q -> Math.hypot((double) q[0] - px, (double) q[1] - pz))
                .thenComparingInt(q -> q[2]).thenComparingInt(q -> q[0]).thenComparingInt(q -> q[1]);
        java.util.PriorityQueue<int[]> candidates = new java.util.PriorityQueue<>(ZONE_SCORED, byRange.reversed());
        for (int k = 0; k < zx.length; k++) {
            if (!usable[k] || only >= 0 && k != only) continue;
            double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
            for (int i = 0; i < zx[k].length; i++) { minX = Math.min(minX, zx[k][i]); maxX = Math.max(maxX, zx[k][i]); minZ = Math.min(minZ, zz[k][i]); maxZ = Math.max(maxZ, zz[k][i]); }
            for (double x = Math.ceil(minX / ZONE_GRID) * ZONE_GRID; x <= maxX; x += ZONE_GRID) {
                if (s.cancel) return null;
                s.done.incrementAndGet();
                for (double z = Math.ceil(minZ / ZONE_GRID) * ZONE_GRID; z <= maxZ; z += ZONE_GRID) {
                    if (candidates.size() == ZONE_SCORED) {
                        int[] last = candidates.peek();
                        if (Math.hypot(x - px, z - pz) >= Math.hypot((double) last[0] - px, (double) last[1] - pz)) continue;
                    }
                    if (!inside(zx[k], zz[k], x, z) || border(zx[k], zz[k], x, z) < CityParams.CAPITAL_RADIUS + BORDER) continue;
                    boolean clear = true;
                    for (double[] a : avoid.get(k)) if (Math.hypot(a[0] - x, a[1] - z) < a[2] + CityParams.CAPITAL_RADIUS) { clear = false; break; }
                    // Filter before capping the shortlist. Terraform reuses these same sites.
                    if (clear && t.accessBonus((int)x,(int)z,CityParams.CAPITAL_RADIUS)>=0) {
                        if (candidates.size() == ZONE_SCORED) candidates.poll();
                        candidates.add(new int[]{(int) x, (int) z, k});
                    }
                }
            }
        }
        List<int[]> far = new ArrayList<>(candidates);
        far.sort(byRange);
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
        // A coarse generator survey cannot distinguish a shallow river from a pool.
        // Keep water in this search and only drain proven isolated pools in the saved survey.
        CityTerrain t = p.version >= 55 ? t0 : CityPlanner.drained(t0);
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
                if (ray(t, q[0], q[1], entry, CityParams.CAPITAL_RADIUS + CAPITAL_WAY_IN) == Double.POSITIVE_INFINITY) return null;   // the main street would start in the water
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
