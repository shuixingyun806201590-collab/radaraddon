package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.List;

/**
 * Coarse waypoints → 1-block centerline: Douglas–Peucker drops the grid staircase, a centripetal Catmull–Rom spline through
 * the kept points gives the curve (passes through every kept point, no overshoot), y is interpolated and turned into integer
 * steps with hysteresis so a step of one block comes at most once per {@link RoadParams#stepBlocks()} blocks (1:4 → a tank
 * sees a 1-block step every 4 blocks at worst). Deterministic: the game rebuilds it from the saved waypoints.
 */
public final class RoadCenterline {
    private RoadCenterline() {}

    public static RoadLine build(RoadEdge e, RoadParams p) {
        if (e.id >= TrunkRoadGraph.NATIVE) return TrunkRoadGraph.line(e);
        int n = e.px.length;
        RoadLine line = new RoadLine();
        line.ring = e.a == e.b;
        if (n == 0) { line.n = 0; line.x = line.z = line.y = new int[0]; line.kind = new byte[0]; line.dx = line.dz = new float[0]; return line; }
        boolean[] keep = new boolean[n];
        keep[0] = keep[n - 1] = true;
        for (int i = 1; i < n; i++) if (pinned(e.kind[i]) != pinned(e.kind[i - 1])) keep[i] = keep[i - 1] = true;
        if (p.mut(RoadParams.MUT_NO_SMOOTH) || p.simplifyTolerance <= 0) java.util.Arrays.fill(keep, true);
        else simplify(e.px, e.pz, 0, n - 1, p.simplifyTolerance, keep);
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < n; i++) if (keep[i]) idx.add(i);
        // sample the spline
        List<double[]> pts = new ArrayList<>(); // x, z, y, origIndex
        int m = idx.size();
        double[] arc = new double[n];
        for (int i = 1; i < n; i++) arc[i] = arc[i - 1] + Math.hypot(e.px[i] - e.px[i - 1], e.pz[i] - e.pz[i - 1]);
        for (int s = 0; s < m - 1; s++) {
            int i0 = idx.get(Math.max(0, s - 1)), i1 = idx.get(s), i2 = idx.get(s + 1), i3 = idx.get(Math.min(m - 1, s + 2));
            double chord = Math.hypot(e.px[i2] - e.px[i1], e.pz[i2] - e.pz[i1]);
            int samples = Math.max(1, (int) Math.ceil(chord));
            double lastFi = i1;
            for (int k = 0; k < samples; k++) {
                double t = k / (double) samples;
                double x, z;
                if (p.mut(RoadParams.MUT_NO_SMOOTH)) { x = e.px[i1] + (e.px[i2] - e.px[i1]) * t; z = e.pz[i1] + (e.pz[i2] - e.pz[i1]) * t; }
                else {
                    x = catmull(e.px[i0], e.px[i1], e.px[i2], e.px[i3], e.pz[i0], e.pz[i1], e.pz[i2], e.pz[i3], t, true);
                    z = catmull(e.px[i0], e.px[i1], e.px[i2], e.px[i3], e.pz[i0], e.pz[i1], e.pz[i2], e.pz[i3], t, false);
                }
                // RD-3: y follows the designed profile at the original waypoint this sample stands for, not a straight line between
                // the kept (simplified) points: a straight 400-block crossing kept only its ends and the deck sagged from 123 to 89
                // RD-13: the waypoint a sample stands for is found by where it lies along the chord, not by the spline parameter:
                // with neighbours at very different distances (4 blocks before a 560-block straight bridge, 21 after) the
                // spline runs slow at one end and fast at the other, and the ramp's profile came 46 blocks early. Only on edges planned
                // so (arcProfile): on the others it moves 1-2 blocks of profile on a tenth of the samples, a seam in a road begun before
                double fi = !e.arcProfile || p.mut(RoadParams.MUT_SPLINE_PROFILE) ? i1 + (i2 - i1) * t : Math.max(lastFi, along(e, arc, i1, i2, x, z, chord));
                lastFi = fi;
                int f0 = (int) Math.floor(fi), f1 = Math.min(n - 1, f0 + 1);
                double yv = p.mut(RoadParams.MUT_NO_SMOOTH) ? e.py[i1] + (e.py[i2] - e.py[i1]) * t : e.py[f0] + (e.py[f1] - e.py[f0]) * (fi - f0);
                pts.add(new double[]{x, z, yv, fi});
            }
        }
        int last = idx.get(m - 1);
        pts.add(new double[]{e.px[last], e.pz[last], e.py[last], last});
        // rasterize to an 8-connected block chain
        List<int[]> chain = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        List<Integer> orig = new ArrayList<>();
        int cx = (int) Math.round(pts.get(0)[0]), cz = (int) Math.round(pts.get(0)[1]);
        chain.add(new int[]{cx, cz}); ys.add(pts.get(0)[2]); orig.add((int) Math.round(pts.get(0)[3]));
        for (int i = 1; i < pts.size(); i++) {
            int tx = (int) Math.round(pts.get(i)[0]), tz = (int) Math.round(pts.get(i)[1]);
            while (cx != tx || cz != tz) {
                cx += Integer.signum(tx - cx);
                cz += Integer.signum(tz - cz);
                chain.add(new int[]{cx, cz}); ys.add(pts.get(i)[2]); orig.add((int) Math.round(pts.get(i)[3]));
            }
        }
        int len = chain.size();
        // RD-2: the spline is shorter than the waypoint polyline (corners and zig-zags cut), so the waypoint profile can be
        // steeper per centerline block than planned; lift (never lower: bridge decks stay above water) to the max-envelope
        // with maxGrade per sample, which is grade-feasible by construction
        if (!p.mut(RoadParams.MUT_NO_GRADE)) {
            for (int i = 1; i < len; i++) ys.set(i, Math.max(ys.get(i), ys.get(i - 1) - p.maxGrade));
            for (int i = len - 2; i >= 0; i--) ys.set(i, Math.max(ys.get(i), ys.get(i + 1) - p.maxGrade));
        }
        line.n = len;
        line.x = new int[len]; line.z = new int[len]; line.y = new int[len]; line.kind = new byte[len]; line.dx = new float[len]; line.dz = new float[len];
        int step = p.stepBlocks(), y = (int) Math.round(ys.get(0)), lastStep = -step, steps = 0;
        for (int i = 0; i < len; i++) {
            line.x[i] = chain.get(i)[0];
            line.z[i] = chain.get(i)[1];
            double want = ys.get(i);
            boolean mayStep = i - lastStep >= step || Math.abs(want - y) > 1.5 || p.mut(RoadParams.MUT_NO_GRADE);
            if (mayStep && want > y + 0.6) { y++; lastStep = i; steps++; }
            else if (mayStep && want < y - 0.6) { y--; lastStep = i; steps++; }
            line.y[i] = y;
            int oi = Math.max(0, Math.min(n - 1, orig.get(i)));
            line.kind[i] = e.kind[oi];
        }
        for (int i = 0; i < len; i++) {
            int a = Math.max(0, i - 2), b = Math.min(len - 1, i + 2);
            double dx = line.x[b] - line.x[a], dz = line.z[b] - line.z[a], l = Math.hypot(dx, dz);
            if (l < 1e-9) { dx = 1; dz = 0; l = 1; }
            line.dx[i] = (float) (dx / l);
            line.dz[i] = (float) (dz / l);
        }
        // worst grade over any window of stepBlocks samples
        double worst = 0;
        for (int i = 0; i + step < len; i++) worst = Math.max(worst, Math.abs(line.y[i + step] - line.y[i]) / (double) step);
        line.maxGrade = worst;
        line.steps = steps;
        for (int i = 0; i < line.n; i++) if (RoadKind.built(line.kind[i])) { if (line.first < 0) line.first = i; line.last = i; }
        return line;
    }

    /** RD-13: the (fractional) waypoint index of the point a fraction of the way along the chord i1..i2, by arc length. */
    static double along(RoadEdge e, double[] arc, int i1, int i2, double x, double z, double chord) {
        if (i2 <= i1 + 1 || chord < 1e-9) return i1 + (i2 - i1) * Math.max(0, Math.min(1, ((x - e.px[i1]) * (e.px[i2] - e.px[i1]) + (z - e.pz[i1]) * (e.pz[i2] - e.pz[i1])) / Math.max(1e-9, chord * chord)));
        double f = Math.max(0, Math.min(1, ((x - e.px[i1]) * (e.px[i2] - e.px[i1]) + (z - e.pz[i1]) * (e.pz[i2] - e.pz[i1])) / (chord * chord)));
        double target = arc[i1] + (arc[i2] - arc[i1]) * f;
        int lo = i1, hi = i2;
        while (hi - lo > 1) { int mid = (lo + hi) >>> 1; if (arc[mid] <= target) lo = mid; else hi = mid; }
        double seg = arc[lo + 1] - arc[lo];
        return seg < 1e-9 ? lo : lo + Math.min(1, (target - arc[lo]) / seg);
    }

    /** Transitions that must stay where they were planned: bridge/viaduct ends, ferry gaps, aprons. Cut/fill boundaries are free. */
    static int pinned(byte k) {
        return RoadKind.elevated(k) ? 1 : k == RoadKind.GAP ? 2 : k == RoadKind.APRON ? 3 : 0;
    }

    static double catmull(double x0, double x1, double x2, double x3, double z0, double z1, double z2, double z3, double t, boolean wantX) {
        // centripetal parameterisation (alpha = 0.5): no cusps or self-intersections between close points
        double t0 = 0, t1 = t0 + Math.pow(Math.hypot(x1 - x0, z1 - z0), 0.5), t2 = t1 + Math.pow(Math.hypot(x2 - x1, z2 - z1), 0.5), t3 = t2 + Math.pow(Math.hypot(x3 - x2, z3 - z2), 0.5);
        if (t1 - t0 < 1e-9) t1 = t0 + 1e-9;
        if (t2 - t1 < 1e-9) t2 = t1 + 1e-9;
        if (t3 - t2 < 1e-9) t3 = t2 + 1e-9;
        double tt = t1 + (t2 - t1) * t;
        double p0 = wantX ? x0 : z0, p1 = wantX ? x1 : z1, p2 = wantX ? x2 : z2, p3 = wantX ? x3 : z3;
        double a1 = (t1 - tt) / (t1 - t0) * p0 + (tt - t0) / (t1 - t0) * p1;
        double a2 = (t2 - tt) / (t2 - t1) * p1 + (tt - t1) / (t2 - t1) * p2;
        double a3 = (t3 - tt) / (t3 - t2) * p2 + (tt - t2) / (t3 - t2) * p3;
        double b1 = (t2 - tt) / (t2 - t0) * a1 + (tt - t0) / (t2 - t0) * a2;
        double b2 = (t3 - tt) / (t3 - t1) * a2 + (tt - t1) / (t3 - t1) * a3;
        return (t2 - tt) / (t2 - t1) * b1 + (tt - t1) / (t2 - t1) * b2;
    }

    static void simplify(int[] xs, int[] zs, int a, int b, double tol, boolean[] keep) {
        if (b <= a + 1) return;
        double ax = xs[a], az = zs[a], bx = xs[b], bz = zs[b], dx = bx - ax, dz = bz - az, l = Math.hypot(dx, dz);
        double worst = -1;
        int wi = -1;
        for (int i = a + 1; i < b; i++) {
            double d = l < 1e-9 ? Math.hypot(xs[i] - ax, zs[i] - az) : Math.abs(dx * (zs[i] - az) - dz * (xs[i] - ax)) / l;
            if (d > worst) { worst = d; wi = i; }
        }
        // a kept interior point (kind change) splits the span, so bridge ends stay where they were planned
        for (int i = a + 1; i < b; i++) if (keep[i]) { simplify(xs, zs, a, i, tol, keep); simplify(xs, zs, i, b, tol, keep); return; }
        if (worst > tol) { keep[wi] = true; simplify(xs, zs, a, wi, tol, keep); simplify(xs, zs, wi, b, tol, keep); }
    }
}
