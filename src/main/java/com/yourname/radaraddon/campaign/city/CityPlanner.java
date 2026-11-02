package com.yourname.radaraddon.campaign.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * CITY-1 (PL-009): lays a town on real ground, deterministic for a terrain, centre, entry direction and seed. The main street comes
 * in where the road arrives, crosses the central square and goes on out; side streets grow off it following the lie of the land
 * (each step takes the heading that climbs least); every street is held to the tank grade, paved with kerbs and pavements, cut or
 * filled with masonry faces; lots along the streets face them, houses stand on levelled foundations with their door on the
 * pavement; the free ground round it all is sloped 1:1, a retaining wall where that would need too much. Ported from the
 * prototype's algorithms (profile, lay_street, grow_branch, footprint, foundation, blend) onto arbitrary terrain.
 */
public final class CityPlanner {
    private final CityTerrain t;
    private final CityParams p;
    private final CityPlan plan;
    private final Random rng;
    private final int cx, cz, sea;
    /** Ground height as cut and filled so far (cells not in it: the terrain's). */
    private final Map<Long, Integer> h = new HashMap<>();
    /** Cells whose level is fixed (streets, plaza, foundations) and cells taken by a structure (streets, lots, walls). */
    private final Map<Long, Integer> fixed = new HashMap<>();
    private final Set<Long> taken = new HashSet<>(), lots = new HashSet<>();

    private CityPlanner(CityTerrain t, CityParams p, int cx, int cz, long seed) {
        this.t = t;
        this.p = p;
        this.cx = cx;
        this.cz = cz;
        this.sea = t.seaLevel();
        this.rng = new Random(seed);
        this.plan = new CityPlan(cx, cz, p.radius);
    }

    /** {@code entry}: direction (radians, atan2(dz, dx)) from the centre to where the road arrives. */
    public static CityPlan plan(CityTerrain t, CityParams p, int cx, int cz, double entry, long seed) {
        CityPlanner c = new CityPlanner(t, p, cx, cz, seed);
        c.run(entry);
        return c.plan;
    }

    /**
     * CITY-3: the main street starts exactly where the road ends (its last built centreline point, outside the city disc) at the
     * road's level, so street and road meet without a gap or a step.
     */
    public static CityPlan plan(CityTerrain t, CityParams p, int cx, int cz, int roadX, int roadZ, int roadY, long seed) {
        CityPlanner c = new CityPlanner(t, p, cx, cz, seed);
        c.roadX = roadX; c.roadZ = roadZ; c.roadY = roadY; c.hasRoad = true;
        c.run(Math.atan2(roadZ - cz, roadX - cx));
        return c.plan;
    }

    private boolean hasRoad;
    private int roadX, roadZ, roadY;
    /** Extra reach of the main street beyond the city radius, out to where the road ends. */
    static final int ENTRY_SLACK = 14;

    private void run(double entry) {
        CityPlan.Street main = mainStreet(entry);
        if (main == null) { plan.log.add("no main street (water or edge at the centre)"); return; }
        int hw = p.mut(CityParams.MUT_NARROW) ? 2 : p.streetHalf;
        if (!lay(main, hw)) { plan.log.add("main street not laid"); return; }
        main = plan.streets.get(plan.streets.size() - 1);   // as laid (its record may have been cut)
        laying = 1;
        int centre = nearest(main, cx, cz);
        plaza(main.x[centre], main.z[centre], main.level[centre]);
        List<CityPlan.Street> sides = new ArrayList<>(), cross = new ArrayList<>();
        // side streets staggered between the two sides (a comb of crossings on flat ground looked like a grid of ribs)
        for (int s = -1; s <= 1; s += 2) {
            CityPlan.Street prev = null;
            for (int i = 12 + (s > 0 ? p.branchEvery / 2 : 0); i < main.n() - 12; i += p.branchEvery + rng.nextInt(7) - 3) {
                if (Math.abs(i - centre) < p.plaza + 3) continue;
                CityPlan.Street b = branch(main, i, s, hw);
                if (b == null || !lay(b, hw)) continue;
                CityPlan.Street laid = plan.streets.get(plan.streets.size() - 1);
                sides.add(laid);
                // CITY-4 blocks: a cross street joins this side street's far end to the previous one's, closing a block
                if (prev != null && !p.mut(CityParams.MUT_SPARSE)) { CityPlan.Street c = crossStreet(prev, laid, hw); if (c != null && lay(c, hw)) cross.add(plan.streets.get(plan.streets.size() - 1)); }
                prev = laid;
            }
        }
        CityPlan.Street quay = p.mut(CityParams.MUT_NO_HARBOUR) ? null : harbour(main, hw);
        if (quay != null) lots(quay, hw, false, -1, true);
        lots(main, hw, true, centre, false);
        for (CityPlan.Street b : sides) lots(b, hw, false, -1, false);
        for (CityPlan.Street b : cross) lots(b, hw, false, -1, false);
        blend();
        lamps(hw);
        plan.log.add("streets " + plan.streets.size() + ", houses " + plan.houses.size() + ", blocks " + plan.size());
    }

    // ------------------------------------------------------------------ ground

    private int g(int x, int z) {
        Integer v = h.get(CityPlan.cell(x, z));
        return v != null ? v : t.ground(x, z);
    }

    private boolean inside(double x, double z) {
        return Math.hypot(x - cx, z - cz) <= p.radius + (laying == 0 && hasRoad ? ENTRY_SLACK : 0);
    }

    /** 0 while the main street is grown and laid (it may reach out to the road's end), 1 after. */
    private int laying;

    private boolean wet(int x, int z) {
        return t.wet(x, z) || t.ground(x, z) < sea || (t.blocked(x, z) && !p.mut(CityParams.MUT_IGNORE_BLOCKED));
    }

    // ------------------------------------------------------------------ streets

    /** Grows from the edge toward the centre, then on out the other side; each 3-block step takes the heading that climbs least. */
    private CityPlan.Street mainStreet(double entry) {
        double ex = hasRoad ? roadX : cx + Math.cos(entry) * (p.radius - 2), ez = hasRoad ? roadZ : cz + Math.sin(entry) * (p.radius - 2);
        for (int k = 0; k < p.radius && (wet((int) ex, (int) ez)); k++) { ex -= Math.cos(entry); ez -= Math.sin(entry); }
        if (wet((int) ex, (int) ez) || wet(cx, cz)) return null;
        List<double[]> in = grow(ex, ez, entry + Math.PI, cx, cz, 120, null);
        if (in.isEmpty() || Math.hypot(in.get(in.size() - 1)[0] - cx, in.get(in.size() - 1)[1] - cz) > 6) return null;
        double[] last = in.get(in.size() - 1);
        List<double[]> out = grow(last[0], last[1], entry + Math.PI, Double.NaN, Double.NaN, p.radius / 3 + 2, null);
        List<double[]> pts = new ArrayList<>(in);
        for (int k = 1; k < out.size(); k++) pts.add(out.get(k));
        return street(0, pts, hasRoad ? roadY : Double.NaN);
    }

    /**
     * Prototype grow_branch: steps of 3 blocks, five headings round the current one, the cheapest (climb, turn, pull toward the
     * goal when there is one, a little noise); stops at water, the city edge, or a street already laid (joined).
     */
    private List<double[]> grow(double x, double z, double heading, double gx, double gz, int steps, Set<Long> avoid) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{x, z});
        double ang = heading, turn = 0.35;
        for (int k = 0; k < steps; k++) {
            if (!Double.isNaN(gx) && Math.hypot(x - gx, z - gz) < 4) { pts.add(new double[]{gx, gz}); break; }
            double best = Double.MAX_VALUE, ba = 0, bx = 0, bz = 0;
            // the usual five headings; when all of them are blocked (water, someone's house), wider turns to steer round it
            for (double d : new double[]{-turn, -turn / 2, 0, turn / 2, turn, -0.8, 0.8, -1.2, 1.2}) {
                if (Math.abs(d) > turn && best < Double.MAX_VALUE) break;
                double a = ang + d, nx = x + Math.cos(a) * 3, nz = z + Math.sin(a) * 3;
                if (!inside(nx, nz) || !clear(nx, nz)) continue;
                double climb = Math.abs(g((int) Math.floor(nx), (int) Math.floor(nz)) - g((int) Math.floor(x), (int) Math.floor(z))) / 3.0;
                double cost = climb * 3 + Math.abs(d) * 0.8 + rng.nextDouble() * 0.15;
                if (!Double.isNaN(gx)) { double want = Math.atan2(gz - nz, gx - nx); cost += Math.abs(Math.atan2(Math.sin(want - a), Math.cos(want - a))) * 1.2; }
                if (cost < best) { best = cost; ba = a; bx = nx; bz = nz; }
            }
            if (best == Double.MAX_VALUE) break;
            ang = ba; x = bx; z = bz;
            pts.add(new double[]{x, z});
            if (avoid != null && k > 2 && avoid.contains(CityPlan.cell((int) Math.round(x), (int) Math.round(z)))) break;
        }
        return pts;
    }

    /** Smooths the polyline (Chaikin), samples it every block and gives it a grade-held profile; null when too short. */
    private CityPlan.Street street(int kind, List<double[]> raw, double pinStart) {
        if (raw.size() < 3) return null;
        List<double[]> s = raw;
        for (int pass = 0; pass < 3; pass++) {
            List<double[]> o = new ArrayList<>();
            o.add(s.get(0));
            for (int i = 0; i + 1 < s.size(); i++) {
                double[] a = s.get(i), b = s.get(i + 1);
                o.add(new double[]{a[0] * .75 + b[0] * .25, a[1] * .75 + b[1] * .25});
                o.add(new double[]{a[0] * .25 + b[0] * .75, a[1] * .25 + b[1] * .75});
            }
            o.add(s.get(s.size() - 1));
            s = o;
        }
        List<double[]> pts = new ArrayList<>();
        pts.add(s.get(0));
        double carry = 0;
        for (int i = 0; i + 1 < s.size(); i++) {
            double[] a = s.get(i), b = s.get(i + 1);
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]), at = 1 - carry;
            while (at <= len) { double f = at / len; pts.add(new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f}); at += 1; }
            carry = len - (at - 1);
        }
        int n = pts.size();
        if (n < 12) return null;
        double[] x = new double[n], z = new double[n], dx = new double[n], dz = new double[n];
        for (int i = 0; i < n; i++) { x[i] = pts.get(i)[0]; z[i] = pts.get(i)[1]; }
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 2), b = Math.min(n - 1, i + 2);
            double l = Math.hypot(x[b] - x[a], z[b] - z[a]);
            dx[i] = l < 1e-9 ? 1 : (x[b] - x[a]) / l;
            dz[i] = l < 1e-9 ? 0 : (z[b] - z[a]) / l;
        }
        int[] level = profile(x, z, pinStart);
        // a street that would stand far above or below the ground (a cliff, a gorge), or whose width would reach the water, ends
        // before it
        int w = p.streetHalf + p.pavement;
        for (int i = 0; i < n; i++)
            if (Math.abs(level[i] - g((int) Math.round(x[i]), (int) Math.round(z[i]))) > p.streetCut || wetAcross(x[i], z[i], dx[i], dz[i], w)) {
                if (i < 12) return null;
                return street(kind, cut(x, z, i), level, pinStart, kind);
            }
        return new CityPlan.Street(kind, x, z, dx, dz, level);
    }

    /** The street's whole width round (x, z) is dry and free (no water, no blocked column). */
    private boolean clear(double x, double z) {
        int r = p.streetHalf + p.pavement;
        for (int i = -r; i <= r; i++)
            for (int j = -r; j <= r; j++) {
                if (i * i + j * j > r * r) continue;
                int qx = (int) Math.round(x + i), qz = (int) Math.round(z + j);
                if (inside(qx, qz) && wet(qx, qz)) return false;
            }
        return true;
    }

    private boolean wetAcross(double x, double z, double dx, double dz, int w) {
        for (int k = -w * 2; k <= w * 2; k++) {
            int cx2 = (int) Math.round(x - dz * k / 2.0), cz2 = (int) Math.round(z + dx * k / 2.0);
            if (inside(cx2, cz2) && wet(cx2, cz2)) return true;
        }
        return false;
    }

    private static List<double[]> cut(double[] x, double[] z, int n) {
        List<double[]> o = new ArrayList<>();
        for (int i = 0; i < n; i++) o.add(new double[]{x[i], z[i]});
        return o;
    }

    private CityPlan.Street street(int kind, List<double[]> pts, int[] levels, double pinStart, int unused) {
        int n = pts.size();
        double[] x = new double[n], z = new double[n], dx = new double[n], dz = new double[n];
        for (int i = 0; i < n; i++) { x[i] = pts.get(i)[0]; z[i] = pts.get(i)[1]; }
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 2), b = Math.min(n - 1, i + 2);
            double l = Math.hypot(x[b] - x[a], z[b] - z[a]);
            dx[i] = l < 1e-9 ? 1 : (x[b] - x[a]) / l;
            dz[i] = l < 1e-9 ? 0 : (z[b] - z[a]) / l;
        }
        int[] level = java.util.Arrays.copyOf(levels, n);
        return new CityPlan.Street(kind, x, z, dx, dz, level);
    }

    /** Prototype profile: ground along the centreline, smoothed, held to the grade both ways; one block in four at most. */
    private int[] profile(double[] x, double[] z, double pinStart) {
        int n = x.length, smooth = 6;
        double[] gr = new double[n], s = new double[n];
        for (int i = 0; i < n; i++) gr[i] = Math.max(g((int) Math.round(x[i]), (int) Math.round(z[i])), sea + 1);
        for (int i = 0; i < n; i++) {
            double sum = 0; int c = 0;
            for (int k = Math.max(0, i - smooth); k <= Math.min(n - 1, i + smooth); k++) { sum += gr[k]; c++; }
            s[i] = sum / c;
        }
        if (!Double.isNaN(pinStart)) s[0] = pinStart;
        if (!p.mut(CityParams.MUT_NO_GRADE))
            for (int pass = 0; pass < 3; pass++) {
                for (int i = 1; i < n; i++) s[i] = Math.min(Math.max(s[i], s[i - 1] - p.maxGrade), s[i - 1] + p.maxGrade);
                for (int i = n - 2; i >= 0; i--) s[i] = Math.min(Math.max(s[i], s[i + 1] - p.maxGrade), s[i + 1] + p.maxGrade);
                if (!Double.isNaN(pinStart)) { s[0] = pinStart; for (int i = 1; i < n; i++) s[i] = Math.min(Math.max(s[i], s[i - 1] - p.maxGrade), s[i - 1] + p.maxGrade); }
            }
        else for (int i = 0; i < n; i++) s[i] = gr[i];
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = (int) Math.floor(s[i] + 0.5);
        return out;
    }

    /** A side street off the main street at sample i on side s, pinned to the main street's level where it leaves it. */
    private CityPlan.Street branch(CityPlan.Street main, int i, int s, int hw) {
        double nx = -main.dz[i] * s, nz = main.dx[i] * s, off = hw + p.pavement;
        double x = main.x[i] + nx * off, z = main.z[i] + nz * off;
        if (!inside(x, z) || wet((int) Math.round(x), (int) Math.round(z))) return null;
        List<double[]> raw = new ArrayList<>();
        raw.add(new double[]{main.x[i], main.z[i]});
        Set<Long> avoid = new HashSet<>(plan.street.keySet());
        double heading = Math.atan2(nz, nx) + (rng.nextDouble() - 0.5) * 0.9;   // up to about 25 degrees off square
        for (double[] q : grow(x, z, heading, Double.NaN, Double.NaN, p.branchSteps, avoid)) raw.add(q);
        if (raw.size() < 6) return null;
        CityPlan.Street st = street(1, raw, main.level[i]);
        return st == null ? null : clip(st, hw);
    }

    /** From the far end of side street a toward the far end of b (it joins b where it meets it), held to the grade from a's level. */
    private CityPlan.Street crossStreet(CityPlan.Street a, CityPlan.Street b, int hw) {
        int ia = a.n() - 1, ib = b.n() - 1;
        double gap = Math.hypot(a.x[ia] - b.x[ib], a.z[ia] - b.z[ib]);
        if (gap < 3 * (hw + p.pavement) || gap > p.branchEvery * 2.5) return null;
        Set<Long> avoid = new HashSet<>(plan.street.keySet());
        for (int k = Math.max(0, ia - 3 * (hw + p.pavement)); k <= ia; k++) avoid.remove(CityPlan.cell((int) Math.round(a.x[k]), (int) Math.round(a.z[k])));
        List<double[]> raw = grow(a.x[ia], a.z[ia], Math.atan2(b.z[ib] - a.z[ia], b.x[ib] - a.x[ia]), b.x[ib], b.z[ib], (int) (gap / 3) + 6, avoid);
        if (raw.size() < 5) return null;
        CityPlan.Street st = street(1, raw, a.level[ia]);
        return st == null ? null : clip(st, hw);
    }

    /**
     * A side street that runs into a street already laid at a height more than one block off would leave a pocket at its own
     * height: it ends before it. Its first samples (where it leaves the main street, pinned to its level) do not count.
     */
    private CityPlan.Street clip(CityPlan.Street st, int hw) {
        int w = hw + p.pavement, start = w + 3;
        for (int i = start; i < st.n(); i++) {
            for (int k = -w * 2; k <= w * 2; k++) {
                int x = (int) Math.round(st.x[i] - st.dz[i] * k / 2.0), z = (int) Math.round(st.z[i] + st.dx[i] * k / 2.0);
                Integer had = plan.street.get(CityPlan.cell(x, z));
                if (had == null) continue;
                if (Math.abs(had - st.level[i]) > 1) {
                    int end = i - w - 2;
                    if (end < 12) return null;
                    return new CityPlan.Street(st.kind, java.util.Arrays.copyOf(st.x, end), java.util.Arrays.copyOf(st.z, end), java.util.Arrays.copyOf(st.dx, end), java.util.Arrays.copyOf(st.dz, end), java.util.Arrays.copyOf(st.level, end));
                }
            }
        }
        return st;
    }

    /** Prototype lay_street: carriageway, kerb, pavement; levels the cells, clears above, fills below (masonry faces). */
    private boolean lay(CityPlan.Street street, int hw) {
        CityPlan.Street st = street;
        // cell -> {2 * least |lateral|, level}; the level is the average of every sample covering the cell, weighted toward the
        // nearest: on a bend the cells inside the curve see samples far apart along the street, and the nearest alone jumped
        Map<Long, int[]> cells = new HashMap<>();
        Map<Long, double[]> acc = new HashMap<>();
        int w = hw + p.pavement;
        // cross-sections every half block along the street (whole-block ones left the edge cells of slanted stretches out, and a
        // later street filled them at its own height)
        for (int i2 = 0; i2 < 2 * st.n() - 1; i2++) {
            int i = i2 / 2, j = Math.min(st.n() - 1, i + 1);
            double f = (i2 & 1) * 0.5;
            double sx = st.x[i] + (st.x[j] - st.x[i]) * f, sz = st.z[i] + (st.z[j] - st.z[i]) * f;
            double ddx = st.dx[i] + (st.dx[j] - st.dx[i]) * f, ddz = st.dz[i] + (st.dz[j] - st.dz[i]) * f, dl = Math.hypot(ddx, ddz);
            double nx = -ddz / dl, nz = ddx / dl, lev = st.level[i] + (st.level[j] - st.level[i]) * f;
            for (int k = -w * 2; k <= w * 2; k++) {
                double l = k / 2.0;
                int x = (int) Math.round(sx + nx * l), z = (int) Math.round(sz + nz * l);
                if (!inside(x, z) || wet(x, z)) continue;
                long c = CityPlan.cell(x, z);
                int[] old = cells.get(c);
                if (old == null || Math.abs(k) < old[0]) cells.put(c, new int[]{Math.abs(k), (int) Math.floor(lev + 0.5)});
                double wt = 1 / Math.pow(1 + Math.abs(l), 2);
                double[] a = acc.computeIfAbsent(c, q -> new double[2]);
                a[0] += lev * wt;
                a[1] += wt;
            }
        }
        for (Map.Entry<Long, int[]> e : cells.entrySet()) {
            double[] a = acc.get(e.getKey());
            Integer had = plan.street.get(e.getKey());      // a cell already paved keeps its level (the street laid first wins)
            e.getValue()[1] = had != null ? had : (int) Math.floor(a[0] / a[1] + 0.5);
        }
        // a lone cell (rounding at a clipped end) with no neighbour in the street is left out
        cells.keySet().removeIf(c -> { int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { long m = CityPlan.cell(x + d[0], z + d[1]); if (cells.containsKey(m) || plan.street.containsKey(m)) return false; } return true; });
        // only what joins the streets already laid in steps of at most one block is paved (a side street that met another one at a
        // different height left a pocket behind the meeting): flood from the joining cells (the first street: from its start)
        Set<Long> reach = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (Map.Entry<Long, int[]> e : cells.entrySet()) {
            long c = e.getKey();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = e.getValue()[1];
            boolean seed = plan.street.isEmpty() ? c == CityPlan.cell((int) Math.round(st.x[0]), (int) Math.round(st.z[0])) : false;
            Integer self = plan.street.get(c);
            if (self != null && Math.abs(self - lev) <= 1) seed = true;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) { Integer m = plan.street.get(CityPlan.cell(x + d[0], z + d[1])); if (m != null && Math.abs(m - lev) <= 1) seed = true; }
            if (seed && reach.add(c)) q.add(c);
        }
        if (plan.street.isEmpty() && q.isEmpty()) for (long c : cells.keySet()) { reach.add(c); q.add(c); break; }
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = cells.get(c)[1];
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                int[] mv = cells.get(m);
                if (mv != null && Math.abs(mv[1] - lev) <= 1 && reach.add(m)) q.add(m);
            }
        }
        cells.keySet().retainAll(reach);
        // the street's record ends where its centre stops being paved by it or by a street it joins
        int end = st.n();
        for (int i = 0; i < st.n(); i++) {
            long c = CityPlan.cell((int) Math.round(st.x[i]), (int) Math.round(st.z[i]));
            if (!cells.containsKey(c) && !plan.street.containsKey(c)) { end = i; break; }
        }
        if (end < 12 || cells.size() < 4 * (2 * hw + 1)) return false;    // nothing worth a street joins
        if (end < st.n()) {
            st = new CityPlan.Street(st.kind, java.util.Arrays.copyOf(st.x, end), java.util.Arrays.copyOf(st.z, end), java.util.Arrays.copyOf(st.dx, end), java.util.Arrays.copyOf(st.dz, end), java.util.Arrays.copyOf(st.level, end));
            plan.log.add("street cut at sample " + end);
        }
        plan.streets.add(st);
        for (Map.Entry<Long, int[]> e : cells.entrySet()) {
            long c = e.getKey();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = e.getValue()[1];
            double l = e.getValue()[0] / 2.0;
            if (plan.street.containsKey(c)) continue;   // a junction: the street laid first keeps its cell and level
            int ground = g(x, z);
            int kind = l <= hw ? 0 : 1;
            String blk = kind == 0 ? pick(x, z, "minecraft:andesite", "minecraft:cobblestone", "minecraft:stone_bricks", "minecraft:andesite")
                    : l <= hw + 0.5 ? "minecraft:smooth_stone" : "minecraft:polished_andesite";
            boolean edge = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (!cells.containsKey(CityPlan.cell(x + d[0], z + d[1])) && !plan.street.containsKey(CityPlan.cell(x + d[0], z + d[1]))) edge = true;
            for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, edge ? (y <= sea + 1 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks") : "minecraft:dirt");
            plan.set(x, lev, z, blk);
            for (int y = lev + 1; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
            plan.street.put(c, lev);
            plan.streetKind.put(c, kind);
            h.put(c, lev);
            fixed.put(c, lev);
            taken.add(c);
        }
        // a rise of one block between neighbours gets a slab on the lower cell (smooth for wheels and tracks)
        for (long c : cells.keySet()) {
            Integer lev = plan.street.get(c);
            if (lev == null) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Integer nb = plan.street.get(CityPlan.cell(x + d[0], z + d[1]));
                if (nb != null && nb == lev + 1) { plan.set(x, lev + 1, z, "minecraft:smooth_stone_slab[type=bottom]"); break; }
            }
        }
        return true;
    }

    private void plaza(double px, double pz, int lev) {
        int x0 = (int) Math.round(px), z0 = (int) Math.round(pz);
        for (int x = x0 - p.plaza; x <= x0 + p.plaza; x++)
            for (int z = z0 - p.plaza; z <= z0 + p.plaza; z++) {
                long c = CityPlan.cell(x, z);
                if (!inside(x, z) || wet(x, z) || plan.street.containsKey(c)) continue;
                int ground = g(x, z);
                if (Math.abs(ground - lev) > p.streetCut) continue;
                for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, (x == x0 - p.plaza || x == x0 + p.plaza || z == z0 - p.plaza || z == z0 + p.plaza) ? "minecraft:stone_bricks" : "minecraft:dirt");
                plan.set(x, lev, z, ((x + z) & 1) == 0 ? "minecraft:stone_bricks" : "minecraft:polished_andesite");
                for (int y = lev + 1; y <= Math.max(ground, lev) + 6; y++) plan.set(x, y, z, CityPlan.AIR);
                plan.street.put(c, lev);
                plan.streetKind.put(c, 2);
                h.put(c, lev);
                fixed.put(c, lev);
                taken.add(c);
            }
    }

    // ------------------------------------------------------------------ harbour (CITY-4)

    /** Natural water (not a column the virtual run blocked). */
    private boolean sea(int x, int z) {
        return t.wet(x, z) || t.ground(x, z) < sea;
    }

    /**
     * On a coast inside the city: a harbour street from the main street down toward the nearest water, a pier from its end out over
     * the water (5 wide, on posts, railed, lamps at the head, a Create crane), a coastal battery with a CBC cannon beside the pier
     * root, warehouses along the harbour street. Null when the city has no water or the shore stands too high above it.
     */
    private CityPlan.Street harbour(CityPlan.Street main, int hw) {
        int wx = 0, wz = 0;
        double bd = Double.MAX_VALUE;
        for (int x = cx - p.radius; x <= cx + p.radius; x += 2)
            for (int z = cz - p.radius; z <= cz + p.radius; z += 2)
                if (inside(x, z) && t.ground(x, z) < sea - 2 && !t.blocked(x, z)) { double d = Math.hypot(x - cx, z - cz); if (d < bd) { bd = d; wx = x; wz = z; } }   // the sea, not a river
        if (bd == Double.MAX_VALUE) return null;
        int i = nearest(main, wx, wz);
        double hx = wx - main.x[i], hz = wz - main.z[i], hl = Math.hypot(hx, hz);
        if (hl < 1) return null;
        double off = hw + p.pavement;
        List<double[]> raw = new ArrayList<>();
        raw.add(new double[]{main.x[i], main.z[i]});
        Set<Long> avoid = new HashSet<>(plan.street.keySet());
        raw.addAll(grow(main.x[i] + hx / hl * off, main.z[i] + hz / hl * off, Math.atan2(hz, hx), wx, wz, 40, avoid));
        CityPlan.Street st = raw.size() < 6 ? null : street(1, raw, main.level[i]);
        if (st != null) st = clip(st, hw);
        boolean grown = st != null && lay(st, hw);
        if (grown) st = plan.streets.get(plan.streets.size() - 1);
        else {                                     // a street already runs down to the shore (often the main street): the pier starts there
            st = null;
            double near = 16 + off;
            for (CityPlan.Street q : plan.streets) {
                double d = Math.hypot(q.x[q.n() - 1] - wx, q.z[q.n() - 1] - wz);
                if (d < near) { near = d; st = q; }
            }
            if (st == null) return null;
        }
        int end = st.n() - 1, lev = st.level[end];
        if (lev <= sea || lev - sea > 9) { plan.log.add("harbour street ends " + (lev - sea) + " above the sea: no pier"); return st; }
        int[] root = pier(st.x[end], st.z[end], st.dx[end], st.dz[end], lev);
        if (root != null) battery(root[0], root[1], st.dx[end], st.dz[end], lev);
        plan.log.add(root != null ? "harbour: pier from " + (grown ? "a harbour street" : "the street at the shore") : "harbour: no water ahead of the street end");
        return grown ? st : null;                  // warehouses line a harbour street of its own; an existing street keeps its lots
    }

    /** The pier; returns the cell where it leaves the land {x, z}, or null when it found no water ahead. */
    private int[] pier(double x0, double z0, double dx, double dz, int lev) {
        double nx = -dz, nz = dx;
        int over = 0, overMax = 22, lastK = -1;
        int[] root = null;
        boolean wetSeen = false;
        List<long[]> deck = new ArrayList<>();
        for (int k = 1; k <= 60 && over < overMax; k++) {
            double px = x0 + dx * k, pz = z0 + dz * k;
            int cxk = (int) Math.round(px), czk = (int) Math.round(pz);
            if (!inside(cxk, czk)) break;
            boolean water = sea(cxk, czk);
            if (!water && wetSeen) break;                     // land again beyond the water: a pier ends there
            if (water && !wetSeen) { wetSeen = true; root = new int[]{(int) Math.round(px - dx), (int) Math.round(pz - dz)}; }
            if (water) over++;
            for (int l2 = -4; l2 <= 4; l2++) {
                double l = l2 / 2.0;
                int x = (int) Math.round(px + nx * l), z = (int) Math.round(pz + nz * l);
                long c = CityPlan.cell(x, z);
                if (!inside(x, z) || (plan.street.containsKey(c) && plan.streetKind.get(c) != 3)) continue;
                if (!sea(x, z) && taken.contains(c) && !plan.harbour.contains(c)) continue;
                deck.add(new long[]{c, k, Math.abs(l2) >= 4 ? 1 : 0});
            }
            lastK = k;
        }
        if (!wetSeen || over < 6) return null;
        for (long[] dk : deck) {
            long c = dk[0];
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), k = (int) dk[1];
            boolean edge = dk[2] == 1, water = sea(x, z);
            int ground = t.ground(x, z);
            if (water) {
                plan.set(x, lev, z, "minecraft:spruce_planks");
                if (edge && k % 4 == 0) for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:spruce_log[axis=y]");
                if (edge) plan.set(x, lev + 1, z, k == lastK ? "minecraft:spruce_fence" : "minecraft:spruce_fence");
                if (edge && k == lastK) plan.set(x, lev + 2, z, "minecraft:lantern[hanging=false]");
                plan.harbour.add(c);
            } else {
                for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                plan.set(x, lev, z, "minecraft:stone_bricks");
                for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
            }
            if (!plan.street.containsKey(c)) { plan.street.put(c, lev); plan.streetKind.put(c, 3); }
            h.put(c, lev);
            fixed.put(c, lev);
            taken.add(c);
        }
        // a Create crane near the pier head: a girder mast, an arm out over the water, a rope pulley, rope and magnet
        int mk = Math.max(1, lastK - 3);
        int mx = (int) Math.round(x0 + dx * mk + nx), mz = (int) Math.round(z0 + dz * mk + nz);
        for (int y = lev + 1; y <= lev + 8; y++) plan.set(mx, y, mz, CityBlocks.GIRDER);
        int tx = mx, tz = mz;
        for (int a = 1; a <= 5; a++) {
            tx = (int) Math.round(mx + nx * a); tz = (int) Math.round(mz + nz * a);
            plan.set(tx, lev + 8, tz, CityBlocks.GIRDER);
            if (sea(tx, tz)) plan.harbour.add(CityPlan.cell(tx, tz));
        }
        plan.set(tx, lev + 7, tz, CityBlocks.PULLEY);
        for (int y = lev + 4; y <= lev + 6; y++) plan.set(tx, y, tz, CityBlocks.ROPE);
        plan.set(tx, lev + 3, tz, CityBlocks.MAGNET);
        return root;
    }

    /** A coastal battery beside the pier root: a 7 × 7 platform with a CBC big cannon on its mount, aimed out to sea, and ammunition. */
    private void battery(int rx, int rz, double dx, double dz, int lev) {
        double nx = -dz, nz = dx;
        for (int side = 1; side >= -1; side -= 2) {
            int bx = (int) Math.round(rx + nx * 12 * side - dx * 4), bz = (int) Math.round(rz + nz * 12 * side - dz * 4);
            boolean ok = true;
            for (int x = bx - 3; x <= bx + 3 && ok; x++)
                for (int z = bz - 3; z <= bz + 3 && ok; z++)
                    if (!inside(x, z) || sea(x, z) || t.blocked(x, z) || taken.contains(CityPlan.cell(x, z)) || Math.abs(g(x, z) - lev) > 3) ok = false;
            if (!ok) continue;
            for (int x = bx - 3; x <= bx + 3; x++)
                for (int z = bz - 3; z <= bz + 3; z++) {
                    long c = CityPlan.cell(x, z);
                    int ground = g(x, z);
                    for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                    plan.set(x, lev, z, "minecraft:smooth_stone");
                    for (int y = lev + 1; y <= Math.max(ground, lev) + 3; y++) plan.set(x, y, z, CityPlan.AIR);
                    boolean ring = Math.abs(x - bx) == 3 || Math.abs(z - bz) == 3;
                    if (ring) plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
                    h.put(c, lev); fixed.put(c, lev); taken.add(c); lots.add(c); plan.lots.add(c);
                }
            String dir = compass(dx, dz);
            int ux = (int) Math.round(dx), uz = (int) Math.round(dz);
            if (ux != 0 && uz != 0) { if (Math.abs(dx) > Math.abs(dz)) uz = 0; else ux = 0; }
            plan.set(bx, lev + 1, bz, CityBlocks.MOUNT);
            plan.set(bx - ux, lev + 2, bz - uz, CityBlocks.facing(CityBlocks.BREECH, dir));
            for (int k = 0; k < 2; k++) plan.set(bx + ux * k, lev + 2, bz + uz * k, CityBlocks.facing(CityBlocks.CHAMBER, dir));
            for (int k = 2; k < 7; k++) {
                int x = bx + ux * k, z = bz + uz * k;
                plan.set(x, lev + 2, z, CityBlocks.facing(CityBlocks.BARREL, dir));
                if (sea(x, z)) plan.harbour.add(CityPlan.cell(x, z));
            }
            // ammunition store: plain barrels (CITY-4 review: real CBC shells and cartridges would be free ammunition for whoever mines them)
            for (int k = -2; k <= 2; k += 2) plan.set(bx - ux * 2 + (uz != 0 ? k : 0), lev + 1, bz - uz * 2 + (ux != 0 ? k : 0), "minecraft:barrel[facing=up]");
            plan.log.add("coastal battery at " + bx + "," + bz);
            return;
        }
    }

    private static String compass(double dx, double dz) {
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? "east" : "west";
        return dz > 0 ? "south" : "north";
    }

    // ------------------------------------------------------------------ lots and houses

    /** Lots along both sides of a street: a house facing the street, its door on the pavement, where the ground allows. */
    private void lots(CityPlan.Street st, int hw, boolean main, int centre, boolean harbour) {
        for (int s = -1; s <= 1; s += 2) {
            int i = 6;                                      // i: where the next lot's near edge starts along the street
            while (i < st.n() - 6) {
                boolean nearCentre = Math.hypot(st.x[i] - cx, st.z[i] - cz) < p.radius * 0.4;
                String type = harbour && rng.nextDouble() < 0.7 ? CityHouses.HALL : CityHouses.pick(rng, main, nearCentre, centre >= 0 && Math.abs(i - centre) < p.plaza + 12);
                int w = CityHouses.width(type, rng), d = CityHouses.depth(type, rng);
                int ci = i + w / 2;                         // its centre: lots of different widths meet edge to edge
                if (ci >= st.n() - 6) break;
                double nx = -st.dz[ci] * s, nz = st.dx[ci] * s;
                int facing = facing(nx, nz);
                double off = hw + p.pavement + 1;
                int px = (int) Math.round(st.x[ci] + nx * off), pz = (int) Math.round(st.z[ci] + nz * off);
                int[] base = footprint(px, pz, facing, w, d);
                // the door opens onto the street. On a slanting street the compass-square lot clips the street: it steps back up to
                // three cells and a short front path (paved like the pavement, at its level) leads from the door to it (CITY-4)
                int[] toward = {0, 0};
                switch (facing) { case 0: toward[1] = -1; break; case 2: toward[1] = 1; break; case 3: toward[0] = -1; break; default: toward[0] = 1; }
                boolean terrace = CityHouses.terrace(type) && !p.mut(CityParams.MUT_SPARSE);
                int[] rect = null;
                Integer out = null;
                List<Long> path = new ArrayList<>();
                for (int back = 0; back <= 3 && rect == null; back++) {
                    int[] r = {base[0] - toward[0] * back, base[1] - toward[1] * back, base[2] - toward[0] * back, base[3] - toward[1] * back};
                    int[] front = CityHouses.door(r, facing, false);
                    path.clear();
                    Integer lev = null;
                    int fx = front[2], fz = front[3];
                    for (int k = 0; k <= back + 1 && lev == null; k++) {
                        lev = plan.street.get(CityPlan.cell(fx, fz));
                        if (lev == null) { path.add(CityPlan.cell(fx, fz)); fx += toward[0]; fz += toward[1]; }
                    }
                    if (lev == null || !pathFree(path, lev) || !fits(r, facing, terrace) || !relief(r, lev)) continue;
                    rect = r;
                    out = lev;
                }
                if (rect != null) {
                    for (long c : path) pave(c, out);
                    int floor = out + 1;
                    foundation(rect, floor);
                    if (terrace) for (int x = rect[0]; x <= rect[2]; x++) for (int z = rect[1]; z <= rect[3]; z++) terraced.put(CityPlan.cell(x, z), facing);
                    int height = CityHouses.build(plan, type, rect, floor, facing, rng, p.mut(CityParams.MUT_DOOR_BACK));
                    int[] door = CityHouses.door(rect, facing, p.mut(CityParams.MUT_DOOR_BACK));
                    plan.houses.add(new CityPlan.House(type, rect, floor, facing, door[0], floor, door[1], door[2], door[3], height));
                    // CITY-4 density: terraced houses (row, townhouse, shop) share their side walls, the rest keep a gap
                    i = ci + (w - w / 2) + (terrace ? 0 : 1 + rng.nextInt(2));
                } else i += 2;
            }
        }
    }

    /** Front direction of a lot whose outward normal from the street is (nx, nz): 0 N, 1 E, 2 S, 3 W (it looks back at the street). */
    static int facing(double nx, double nz) {
        if (Math.abs(nx) > Math.abs(nz)) return nx > 0 ? 3 : 1;
        return nz > 0 ? 0 : 2;
    }

    /** {x0, z0, x1, z1} of a w (along the street) by d building whose front edge centre is (px, pz). */
    static int[] footprint(int px, int pz, int facing, int w, int d) {
        switch (facing) {
            case 0: return new int[]{px - w / 2, pz, px - w / 2 + w - 1, pz + d - 1};
            case 2: return new int[]{px - w / 2, pz - d + 1, px - w / 2 + w - 1, pz};
            case 3: return new int[]{px, pz - w / 2, px + d - 1, pz - w / 2 + w - 1};
            default: return new int[]{px - d + 1, pz - w / 2, px, pz - w / 2 + w - 1};
        }
    }

    /** A front path's cells: inside, dry, nothing on them, ground near the pavement's level. */
    private boolean pathFree(List<Long> path, int lev) {
        for (long c : path) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (!inside(x, z) || wet(x, z) || taken.contains(c) || lots.contains(c) || Math.abs(g(x, z) - lev) > 3) return false;
        }
        return true;
    }

    /** One cell of a front path: paved at the pavement's level, a pavement cell of the street network. */
    private void pave(long c, int lev) {
        int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), ground = g(x, z);
        for (int y = ground + 1; y < lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
        plan.set(x, lev, z, "minecraft:polished_andesite");
        for (int y = lev + 1; y <= Math.max(ground, lev) + 4; y++) plan.set(x, y, z, CityPlan.AIR);
        plan.street.put(c, lev);
        plan.streetKind.put(c, 1);
        h.put(c, lev);
        fixed.put(c, lev);
        taken.add(c);
    }

    /** Terraced lots (CITY-4) by cell: the facing of the terraced house standing there. */
    private final Map<Long, Integer> terraced = new HashMap<>();

    /** The lot is free; a gap of one to other houses, except a terraced house against another facing the same way (shared wall). */
    private boolean fits(int[] r, int facing, boolean terrace) {
        for (int x = r[0] - 1; x <= r[2] + 1; x++)
            for (int z = r[1] - 1; z <= r[3] + 1; z++) {
                long c = CityPlan.cell(x, z);
                boolean core = x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3];
                if (lots.contains(c) && (core || !terrace || !Integer.valueOf(facing).equals(terraced.get(c)))) return false;
                if (!core) continue;
                if (!inside(x, z) || wet(x, z)) return false;
                if (taken.contains(c) && !p.mut(CityParams.MUT_OVERLAP)) return false;
            }
        return true;
    }

    private boolean relief(int[] r, int out) {
        int floor = out;   // the floor block lies at the pavement's level
        for (int x = r[0]; x <= r[2]; x++)
            for (int z = r[1]; z <= r[3]; z++) {
                int ground = g(x, z);
                if (ground - floor > p.maxCut || floor - ground > p.maxFill) return false;
            }
        return true;
    }

    /** Prototype foundation: masonry faces down to the ground, earth inside, the ground above cut away; cells taken and fixed. */
    private void foundation(int[] r, int floor) {
        for (int x = r[0]; x <= r[2]; x++)
            for (int z = r[1]; z <= r[3]; z++) {
                long c = CityPlan.cell(x, z);
                int ground = g(x, z);
                boolean edge = x == r[0] || x == r[2] || z == r[1] || z == r[3];
                for (int y = ground + 1; y < floor - 1; y++) plan.set(x, y, z, edge ? "minecraft:stone_bricks" : "minecraft:dirt");
                for (int y = floor; y <= Math.max(ground, floor) + 2; y++) plan.set(x, y, z, CityPlan.AIR);
                h.put(c, floor - 1);
                fixed.put(c, floor - 1);
                taken.add(c);
                lots.add(c);
                plan.lots.add(c);
            }
    }

    // ------------------------------------------------------------------ ground round it, lamps

    /** Prototype blend: free cells near a structure pulled to 1:1 slopes; beyond blendFill / blendCut a retaining wall instead. */
    private void blend() {
        Map<Long, Integer> up = new HashMap<>(), dn = new HashMap<>(), dist = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        for (Map.Entry<Long, Integer> e : fixed.entrySet()) { up.put(e.getKey(), e.getValue()); dn.put(e.getKey(), e.getValue()); dist.put(e.getKey(), 0); q.add(e.getKey()); }
        while (!q.isEmpty()) {
            long c = q.poll();
            int dc = dist.get(c);
            if (dc >= p.blendRadius) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                long n = CityPlan.cell(x + d[0], z + d[1]);
                if (fixed.containsKey(n) || !inside(x + d[0], z + d[1])) continue;
                int nu = up.get(c) + 1, nd = dn.get(c) - 1;
                if (!dist.containsKey(n)) { dist.put(n, dc + 1); q.add(n); up.put(n, nu); dn.put(n, nd); }
                else { up.put(n, Math.min(up.get(n), nu)); dn.put(n, Math.max(dn.get(n), nd)); }
            }
        }
        List<long[]> walls = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : dist.entrySet()) {
            long c = e.getKey();
            if (e.getValue() == 0 || fixed.containsKey(c)) continue;
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (wet(x, z)) continue;               // never fill the sea or a river
            int ground = g(x, z), lo = dn.get(c), hi = up.get(c);
            if (ground < lo) {
                if (lo - ground > p.blendFill) { walls.add(new long[]{c, 1}); continue; }
                for (int y = ground + 1; y < lo; y++) plan.set(x, y, z, "minecraft:dirt");
                plan.set(x, lo, z, "minecraft:grass_block");
                h.put(c, lo);
            } else if (ground > hi) {
                if (ground - hi > p.blendCut) { walls.add(new long[]{c, 0}); continue; }
                for (int y = hi + 1; y <= ground; y++) plan.set(x, y, z, CityPlan.AIR);
                plan.set(x, hi, z, "minecraft:grass_block");
                h.put(c, hi);
            }
        }
        for (long[] wv : walls) {
            long c = wv[0];
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            if (dist.get(c) != 1) continue;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                Integer lev = fixed.get(CityPlan.cell(x + d[0], z + d[1]));
                if (lev == null) continue;
                if (wv[1] == 1) {        // fill side: a wall up to the structure's level with a railing on top
                    for (int y = g(x, z) + 1; y <= lev; y++) plan.set(x, y, z, "minecraft:stone_bricks");
                    plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
                    h.put(c, lev);
                } else {                 // cut side: the bank faced with masonry down to the structure's level
                    for (int y = lev + 1; y <= g(x, z); y++) plan.set(x, y, z, "minecraft:stone_bricks");
                }
                taken.add(c);
                break;
            }
        }
    }

    /** Lamp posts on the outer edge of the pavement every lampEvery blocks, sides alternating. */
    private void lamps(int hw) {
        for (CityPlan.Street st : plan.streets)
            for (int i = 4; i < st.n() - 4; i += p.lampEvery) {
                int s = (i / p.lampEvery) % 2 == 0 ? 1 : -1;
                double off = hw + p.pavement;
                int x = (int) Math.round(st.x[i] - st.dz[i] * s * off), z = (int) Math.round(st.z[i] + st.dx[i] * s * off);
                long c = CityPlan.cell(x, z);
                Integer lev = plan.street.get(c);
                if (lev == null || plan.streetKind.get(c) != 1) continue;
                if (!CityPlan.AIR.equals(plan.get(x, lev + 1, z)) && plan.get(x, lev + 1, z) != null) continue;
                plan.set(x, lev + 1, z, "minecraft:stone_brick_wall");
                plan.set(x, lev + 2, z, "minecraft:stone_brick_wall");
                plan.set(x, lev + 3, z, "minecraft:lantern[hanging=false]");
            }
    }

    // ------------------------------------------------------------------ helpers

    private static int nearest(CityPlan.Street st, double x, double z) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < st.n(); i++) { double d = Math.hypot(st.x[i] - x, st.z[i] - z); if (d < bd) { bd = d; best = i; } }
        return best;
    }

    /** Deterministic choice by position (paving patterns do not depend on the order things were laid). */
    static String pick(int x, int z, String... ids) {
        long hsh = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        hsh ^= hsh >>> 31;
        return ids[(int) Math.floorMod(hsh, ids.length)];
    }
}
