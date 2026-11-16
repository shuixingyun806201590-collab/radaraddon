#!/usr/bin/env python3
"""CVBG-RAIL-2 (slope rails) step 1: offline checks of the real pure classes through javac - card section 4 items 1-8.
Item 6 (motion on real ground) is also run against the RAIL-1 code at the merge-base (7fcb9349: RailPath with the
midpoint line, single-point pose) and must fail there. Mutations of the production sources must each be caught.

Usage: python tools/ai/test_cvbg_rail2.py            (all checks, old-code run, mutations)
       python tools/ai/test_cvbg_rail2.py --no-mutate
"""
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
BASE = "7fcb9349"
SOURCES = [
    "transition/rail/RampShape.java",
    "transition/rail/RampWindow.java",
    "transition/rail/RailPath.java",
    "transition/rail/CarriageDynamics.java",
    "transition/rail/CarriageSweep.java",
    "transition/rail/CarriageMotion.java",
    "transition/rail/RailPose.java",
    "transition/rail/RailCarriageState.java",
    "crane/rig/CraneRigMath.java",
]
OLD_SOURCES = [
    "transition/rail/RailPath.java",
    "transition/rail/CarriageDynamics.java",
    "transition/rail/CarriageSweep.java",
    "transition/rail/CarriageMotion.java",
    "transition/rail/RailPose.java",
    "crane/rig/CraneRigMath.java",
]

NEW_POSE = "return CarriageMotion.pose(p, k, u, a, b);"
OLD_POSE = """double[] q = RailPose.onRail(k, p.axis, p.slope(u));
        double[] e = RailPose.entityOnRail(p.point(u), q);
        return new double[] {e[0], e[1], e[2], q[0], q[1], q[2], q[3]};"""

# item 6: motion on real ground. Compiles against the RAIL-1 classes too (only the pose adapter differs).
MOTION = r"""
package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.crane.rig.CraneRigMath;
import java.util.*;

public class Rail2Motion {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL " + m); } }
    static boolean near(double a, double b, double t) { return Math.abs(a - b) <= t; }

    static final int LAT = 5, A0 = 100;

    /** {ex, ey, ez, qw, qx, qy, qz} of the carriage with the anchor at u, spanning [a, b] along the rail. */
    static double[] pose(RailPath p, int k, double u, double a, double b) {
        /*POSE*/
    }

    static int[] runs(int... hl) {
        int n = 0;
        for (int i = 1; i < hl.length; i += 2) n += hl[i];
        int[] h = new int[n];
        int k = 0;
        for (int i = 0; i < hl.length; i += 2) for (int j = 0; j < hl[i + 1]; j++) h[k++] = hl[i];
        return h;
    }

    /** Flat, then `steps` runs of n each one higher, then a platform. */
    static int[] stairs(int flat, int steps, int n, int plat) {
        int[] hl = new int[2 * (steps + 2)];
        hl[0] = 0; hl[1] = flat;
        for (int s = 1; s <= steps; s++) { hl[2 * s] = s; hl[2 * s + 1] = n; }
        hl[2 * steps + 2] = steps + 1; hl[2 * steps + 3] = plat;
        return runs(hl);
    }

    static int clamp(int[] h, int x) { return h[Math.max(0, Math.min(h.length - 1, x - A0))]; }

    /** Real ground: under the rail and 3 blocks either side solid up to the rail's height - 1 (ends extended). */
    static boolean ground(int[] h, int x, int y, int z) { return Math.abs(z - LAT) <= 3 && y <= clamp(h, x) - 1; }

    /** The motion's world: the ground, and the path's own rails reported solid too. */
    static CarriageMotion.World world(int[] h) {
        return (x, y, z) -> ground(h, x, y, z) || (z == LAT && x >= A0 && x < A0 + h.length && y == h[x - A0]);
    }

    /** Overlap depth of a unit square (centre c, axes ux, uy in x-y) with block [bx, bx+1] x [by, by+1]; 0 if apart. */
    static double sat(double[] c, double[] ux, double[] uy, int bx, int by) {
        double[][] sq = new double[4][];
        int i = 0;
        for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2)
            sq[i++] = new double[] {c[0] + 0.5 * sx * ux[0] + 0.5 * sy * uy[0], c[1] + 0.5 * sx * ux[1] + 0.5 * sy * uy[1]};
        double[][] bl = {{bx, by}, {bx + 1, by}, {bx, by + 1}, {bx + 1, by + 1}};
        double[][] axes = {{1, 0}, {0, 1}, {ux[0], ux[1]}, {uy[0], uy[1]}};
        double best = Double.MAX_VALUE;
        for (double[] ax : axes) {
            double len = Math.hypot(ax[0], ax[1]);
            double ax0 = ax[0] / len, ax1 = ax[1] / len;
            double aMin = Double.MAX_VALUE, aMax = -Double.MAX_VALUE, bMin = Double.MAX_VALUE, bMax = -Double.MAX_VALUE;
            for (double[] p : sq) { double d = p[0] * ax0 + p[1] * ax1; aMin = Math.min(aMin, d); aMax = Math.max(aMax, d); }
            for (double[] p : bl) { double d = p[0] * ax0 + p[1] * ax1; bMin = Math.min(bMin, d); bMax = Math.max(bMax, d); }
            double o = Math.min(aMax, bMax) - Math.max(aMin, bMin);
            if (o <= 0) return 0;
            best = Math.min(best, o);
        }
        return best;
    }

    /** Deepest overlap of the carriage's cells (each the rotated unit cube itself; X line, yaw 0) with the ground. */
    static double depth(int[] h, double[] ps, int[][] cells) {
        double[] e = {ps[0], ps[1], ps[2]}, q = {ps[3], ps[4], ps[5], ps[6]};
        double[] ux = CraneRigMath.rotate(q, 1, 0, 0), uy = CraneRigMath.rotate(q, 0, 1, 0);
        double worst = 0;
        for (int[] c : cells) {
            double[] w = RailPose.carriageWorld(e, q, c[0], c[1], c[2]);
            int z = (int) Math.floor(w[2]), cx = (int) Math.floor(w[0]), cy = (int) Math.floor(w[1]);
            for (int x = cx - 2; x <= cx + 2; x++) for (int y = cy - 2; y <= cy + 2; y++)
                if (ground(h, x, y, z)) worst = Math.max(worst, sat(w, ux, uy, x, y));
        }
        return worst;
    }

    static int[][] box(int x0, int x1, int z0, int z1, int y) {
        List<int[]> out = new ArrayList<>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) out.add(new int[] {x, y, z});
        boolean anchor = false;
        for (int[] c : out) anchor |= c[0] == 0 && c[1] == 0 && c[2] == 0;
        if (!anchor) out.add(new int[] {0, 0, 0});
        return out.toArray(new int[0][]);
    }

    static double[] ab(int[][] cells) {
        double[] ex = CarriageMotion.extents(cells, 0, 0);
        return new double[] {ex[0], ex[1]};
    }

    static int foot(int[] h) { int i = 0; while (i < h.length && h[i] == h[0]) i++; return i; }
    static int platform(int[] h) { int i = h.length - 1; while (i > 0 && h[i - 1] == h[h.length - 1]) i--; return i; }

    /** Drive up (or run down) the layout; no HIT, never into the ground. */
    static void climb(String name, int[] h, int[][] cells, boolean up) {
        RailPath p = new RailPath(0, LAT, A0, h, new boolean[h.length], true, true);
        double[] s = ab(cells);
        double a = s[0], b = s[1];
        int ft = foot(h), pl = platform(h);
        double u = up ? A0 + ft - b - 1.0 : A0 + pl - a + 1.0;
        double v = up ? 0.0 : -3.0;
        double target = up ? A0 + pl - a + 1.0 : A0 + ft - b - 1.0;
        CarriageMotion.World w = world(h);
        double maxDepth = depth(h, pose(p, 0, u, a, b), cells);
        boolean hit = false, reached = false;
        for (int t = 0; t < 6000; t++) {
            CarriageMotion.Result r = CarriageMotion.tick(p, 0, cells, u, v, 20000, up ? 1 : 0, up ? 2.0 : 0.0, 0, w);
            hit |= r.event() == CarriageMotion.Event.HIT;
            u = r.u();
            v = r.v();
            maxDepth = Math.max(maxDepth, depth(h, pose(p, 0, u, a, b), cells));
            if (up ? u >= target : u <= target) { reached = true; break; }
            if (r.event() == CarriageMotion.Event.STOP || (hit && v == 0.0)) break;
        }
        ok(reached && !hit && maxDepth <= 1e-6, "6. " + name + (up ? " drives up" : " runs down") + ": reached=" + reached + " hit=" + hit
           + " depth=" + maxDepth + " u=" + u);
    }

    /** Pushed along at 0.1 block a tick: no cell moves more than 0.25 in a tick. */
    static void smooth(String name, int[] h, int[][] cells) {
        RailPath p = new RailPath(0, LAT, A0, h, new boolean[h.length], true, true);
        double[] s = ab(cells);
        double prev[][] = null, worst = 0;
        for (double u = A0 + foot(h) - s[1] - 1.0; u <= A0 + platform(h) - s[0] + 1.0; u += 0.1) {
            double[] ps = pose(p, 0, u, s[0], s[1]);
            double[][] now = new double[cells.length][];
            for (int i = 0; i < cells.length; i++)
                now[i] = RailPose.carriageWorld(new double[] {ps[0], ps[1], ps[2]}, new double[] {ps[3], ps[4], ps[5], ps[6]},
                                                cells[i][0], cells[i][1], cells[i][2]);
            if (prev != null) for (int i = 0; i < cells.length; i++)
                worst = Math.max(worst, Math.sqrt(Math.pow(now[i][0] - prev[i][0], 2) + Math.pow(now[i][1] - prev[i][1], 2)
                                                  + Math.pow(now[i][2] - prev[i][2], 2)));
            prev = now;
        }
        ok(worst <= 0.25, "6. " + name + ": at 0.1 block/tick no cell moves more than 0.25 (" + worst + ")");
    }

    static void all() {
        int[][] one = {{0, 0, 0}};
        int[][] row8 = box(-3, 4, 0, 0, 0), wide8 = box(-3, 4, -1, 1, 0);
        int[][] row17 = box(-8, 8, 0, 0, 0), wide17 = box(-8, 8, -2, 2, 0), high17 = box(-8, 8, -2, 2, 1);
        Object[][] ships = {{"1 cell", one, false}, {"8 long row", row8, false}, {"8 long 3 wide", wide8, false},
                            {"17 long row", row17, true}, {"17 long 5 wide", wide17, true}, {"17 long 5 wide one up", high17, true}};
        for (Object[] sh : ships) {
            boolean big = (Boolean) sh[2];
            for (int n : new int[] {1, 2, 4, 8}) {
                int[] h = big ? stairs(30, 5, n, 30) : stairs(12, 3, n, 16);
                String name = sh[0] + " on 1:" + n;
                climb(name, h, (int[][]) sh[1], true);
                climb(name, h, (int[][]) sh[1], false);
                smooth(name, h, (int[][]) sh[1]);
            }
            int[] step = big ? runs(0, 30, 1, 30) : runs(0, 12, 1, 16);
            climb(sh[0] + " over a lone step", step, (int[][]) sh[1], true);
            climb(sh[0] + " over a lone step", step, (int[][]) sh[1], false);
            smooth(sh[0] + " over a lone step", step, (int[][]) sh[1]);
        }
        // 1:1: u advances by v cos45 dt; one 0-RPM drive holds 25 t, not 35 t
        int[] steep = new int[40];
        for (int i = 0; i < 40; i++) steep[i] = i < 4 ? 0 : (i < 36 ? i - 3 : 32);
        RailPath p = new RailPath(0, LAT, A0, steep, new boolean[40], true, true);
        CarriageMotion.World open = (x, y, z) -> false;
        double u0 = A0 + 20.5;
        CarriageMotion.Result r = CarriageMotion.tick(p, 0, one, u0, 2.0, 20000, 1, 2.0, 0, open);
        ok(near(r.u() - u0, r.v() * Math.cos(Math.PI / 4) * 0.05, 1e-9), "6. 1:1: u advances by v cos45 dt (" + (r.u() - u0) + " vs "
           + r.v() * Math.cos(Math.PI / 4) * 0.05 + ")");
        double[] held = new double[2];
        int idx = 0;
        for (double m : new double[] {25000, 35000}) {
            double u = u0, v = 0;
            for (int t = 0; t < 600; t++) {
                CarriageMotion.Result q = CarriageMotion.tick(p, 0, one, u, v, m, 1, 0.0, 0, open);
                u = q.u();
                v = q.v();
            }
            held[idx++] = u0 - u;
        }
        ok(held[0] == 0.0 && held[1] > 0.1, "6. 1:1 one 0-RPM drive: holds 25 t (" + held[0] + "), not 35 t (" + held[1] + ")");
    }

    public static void main(String[] args) {
        all();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
"""

HARNESS = r"""
package com.yourname.radaraddon.transition.rail;

import java.util.*;

public class Rail2Harness {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL " + m); } }
    static boolean near(double a, double b, double t) { return Math.abs(a - b) <= t; }
    static int[] runs(int... hl) { return Rail2Motion.runs(hl); }
    static int W(int w, int j, int d) { return RampShape.stateIndex(w, j, d); }

    static void section(String name, Runnable r) {
        try { r.run(); } catch (RuntimeException e) { ok(false, name + " threw " + e); }
    }

    public static void main(String[] args) {
        section("1/2 shapes", Rail2Harness::shapes);
        section("1/3/4/5 sequences", Rail2Harness::sequences);
        section("4 path", Rail2Harness::path);
        section("5 states", Rail2Harness::states);
        section("3.2 review fixes", Rail2Harness::reviewFixes);
        section("7 window", Rail2Harness::window);
        section("6 motion", Rail2Motion::all);
        pass += Rail2Motion.pass;
        fail += Rail2Motion.fail;
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }

    // ---- items 1, 2 ----
    static void shapes() {
        for (int n = 1; n <= 8; n++) {
            int[] h = runs(0, 6, 1, n, 2, n, 3, n, 4, 12);
            int[] s = RampShape.shape(h);
            boolean good = true;
            for (int i = 0; i < 6; i++) good &= s[i] == 0;
            for (int r = 0; r < 3; r++) for (int j = 0; j < n; j++) good &= s[6 + r * n + j] == W(n, j, 1);
            int p0 = 6 + 3 * n;
            for (int j = 0; j < 12; j++) good &= s[p0 + j] == (j < n ? W(n, j, 1) : 0);
            ok(good, "1. uniform 1:" + n + ": interior runs all wedges, first " + n + " of the platform wedges, rest flat " + Arrays.toString(s));
            double[][] e = RampShape.edgeLine(h);
            boolean cont = true, grade = true;
            for (int i = 1; i < h.length; i++) cont &= near(e[1][i - 1], e[0][i], 1e-12);
            for (int i = 6; i < p0 + n; i++) grade &= near(e[1][i] - e[0][i], 1.0 / n, 1e-12);
            ok(cont && grade, "1. uniform 1:" + n + ": rail top continuous, ramp grade 1/" + n);
        }
        int[] s = RampShape.shape(runs(0, 10, 1, 10));
        boolean lone = s[10] == W(1, 0, 1);
        for (int i = 0; i < 20; i++) lone &= i == 10 || s[i] == 0;
        ok(lone, "2. lone step: the first top cell a 45 deg wedge, all else flat");
        s = RampShape.shape(runs(0, 5, 1, 9, 2, 5));
        boolean nine = s[5] == W(1, 0, 1) && s[14] == W(1, 0, 1);
        for (int i = 6; i < 14; i++) nine &= s[i] == 0;
        ok(nine, "2. run of 9: landing rule, one wedge then flat " + Arrays.toString(s));
        int[] vh = runs(1, 5, 0, 3, 1, 5);
        s = RampShape.shape(vh);
        double[][] e = RampShape.edgeLine(vh);
        boolean valley = s[5] == 0 && s[6] == 0 && s[7] == 0 && s[4] == W(1, 0, -1) && s[8] == W(1, 0, 1);
        for (int i = 1; i < vh.length; i++) valley &= near(e[1][i - 1], e[0][i], 1e-12);
        ok(valley, "2. valley: flat, wedges on the high sides, continuous " + Arrays.toString(s));
        int[] ph = runs(0, 5, 1, 3, 0, 5);
        s = RampShape.shape(ph);
        e = RampShape.edgeLine(ph);
        boolean peak = s[5] == W(1, 0, 1) && s[6] == 0 && s[7] == W(1, 0, -1);
        for (int i = 1; i < ph.length; i++) peak &= near(e[1][i - 1], e[0][i], 1e-12);
        ok(peak, "2. peak of 3: a wedge each side, continuous " + Arrays.toString(s));
        s = RampShape.shape(runs(0, 4, 1, 3, 2, 3, 1, 4));
        ok(s[7] == W(2, 0, 1) && s[8] == W(2, 1, 1) && s[9] == W(1, 0, -1), "2. peak asked (3,1), length 3 -> (2,1) " + Arrays.toString(s));
        s = RampShape.shape(runs(0, 3, 1, 2, 2, 3, 1, 2, 0, 3));
        ok(s[5] == W(1, 0, 1) && s[6] == 0 && s[7] == W(1, 0, -1), "2. peak asked (2,2), length 3 -> (1,1), middle flat " + Arrays.toString(s));
        ok(RampShape.peakCut(3, 1, 3)[0] == 2 && RampShape.peakCut(1, 3, 3)[1] == 2 && RampShape.peakCut(8, 8, 15)[0] == 7
           && RampShape.peakCut(8, 8, 15)[1] == 7 && RampShape.peakCut(3, 3, 4)[0] == 2, "2. peak cut: larger side first, equal halves");
        boolean[] b = RampShape.breaks(runs(0, 3, 1, 1, 0, 3));
        ok(b[3] && b[4] && !b[1] && !b[2] && !b[5] && !b[6], "2. single-cell peak: both sides reported as breaks");
    }

    // ---- items 1, 3, 4, 5 over every sequence ----
    static void sequences() {
        long count = 0, pieces = 0;
        int badMirror = 0, badCont = 0, badPiece = 0, badBox = 0;
        String fm = null, fc = null, fp = null, fb = null;
        for (int n = 1; n <= 12; n++) {
            int total = 1;
            for (int i = 1; i < n; i++) total *= 3;
            int[] h = new int[n];
            for (int code = 0; code < total; code++) {
                int c = code;
                for (int i = 1; i < n; i++) { h[i] = h[i - 1] + (c % 3) - 1; c /= 3; }
                count++;
                int[] s = RampShape.shape(h);
                double[][] e = RampShape.edgeLine(h);
                boolean[] br = RampShape.breaks(h);
                // continuity except at breaks; wedge sizes 1..8
                boolean cont = true;
                for (int i = 1; i < n; i++) cont &= br[i] ? !near(e[1][i - 1], e[0][i], 1e-9) : near(e[1][i - 1], e[0][i], 1e-12);
                for (int i = 0; i < n; i++) cont &= RampShape.w(s[i]) <= RampShape.MAX_W;
                if (!cont) { badCont++; if (fc == null) fc = Arrays.toString(h); }
                // mirror
                int[] rv = new int[n];
                for (int i = 0; i < n; i++) rv[i] = h[n - 1 - i];
                int[] t = RampShape.shape(rv);
                double[][] f = RampShape.edgeLine(rv);
                boolean[] bb = RampShape.breaks(rv);
                boolean mir = true;
                for (int i = 0; i < n && mir; i++) {
                    int x = s[i], y = t[n - 1 - i];
                    mir = RampShape.w(x) == RampShape.w(y) && RampShape.j(x) == RampShape.j(y) && RampShape.dir(x) == -RampShape.dir(y)
                          && near(e[0][i], f[1][n - 1 - i], 1e-12) && near(e[1][i], f[0][n - 1 - i], 1e-12);
                }
                for (int i = 1; i < n && mir; i++) mir = br[i] == bb[n - i];
                if (!mir) { badMirror++; if (fm == null) fm = Arrays.toString(h); }
                // every span piece shaped alone = the whole line's shape on it
                for (int i = 0; i < n; ) {
                    int[] sp = RampShape.span(h, i);
                    int[] alone = RampShape.shape(Arrays.copyOfRange(h, sp[0], sp[1] + 1));
                    pieces++;
                    if (!Arrays.equals(alone, Arrays.copyOfRange(s, sp[0], sp[1] + 1))) { badPiece++; if (fp == null) fp = Arrays.toString(h); }
                    i = sp[1] + 1;
                }
                // collision boxes across cells (flat = rail top 1.0), steps <= 1/4 except at breaks
                {
                    boolean bx = true;
                    for (int i = 1; i < n; i++) {
                        if (br[i]) continue;
                        double l = h[i - 1] + RampShape.boxTops(s[i - 1])[3], r = h[i] + RampShape.boxTops(s[i])[0];
                        bx &= Math.abs(r - l) <= 0.25 + 1e-9;
                    }
                    if (!bx) { badBox++; if (fb == null) fb = Arrays.toString(h); }
                }
            }
        }
        System.out.println("INFO 1/3/4. " + count + " sequences, " + pieces + " span pieces checked");
        ok(badCont == 0, "1. all " + count + " sequences (length 1-12): rail top continuous except at breaks, wedges <= 8" + (fc == null ? "" : " first " + fc));
        ok(badMirror == 0, "3. mirror over all " + count + " sequences: shape, rail top and breaks mirrored" + (fm == null ? "" : " first " + fm));
        ok(badPiece == 0, "4. " + pieces + " span pieces shaped alone = the whole line on them" + (fp == null ? "" : " first " + fp));
        ok(badBox == 0, "5. collision boxes: steps across cells <= 0.25 (all sequences up to 12)" + (fb == null ? "" : " first " + fb));
        int[] ex = RampShape.shape(new int[] {0, 1, 0, 0, -1});
        ok(ex[1] == 0 && ex[2] == 0 && ex[3] == W(1, 0, -1) && ex[4] == 0, "4. 0,1,0,0,-1: right of the peak one flat + one 45 deg wedge " + Arrays.toString(ex));
    }

    // ---- item 4 ----
    static void path() {
        int[] h = runs(0, 4, 1, 4, 2, 4, 3, 4, 4, 8);
        RailPath p = new RailPath(0, 5, 100, h, new boolean[h.length], false, false);
        ok(near(p.slope(106.5), 0.25, 1e-9) && near(p.rawSlope(110.5), 0.25, 1e-9) && near(p.top(108.0), 2.0, 1e-12), "4. 1:4 ramp: slope 0.25 mid-cell");
        ok(near(p.rawSlope(119.5), 0.25, 1e-12) && near(p.rawSlope(121.5), 0.0, 1e-12) && near(p.slope(122.0), 0.0, 1e-12) && near(p.top(122.0), 5.0, 1e-12),
           "4. platform after the landing wedges: slope 0");
        ok(near(p.slope(119.75), 0.1875, 1e-12) && near(p.slope(120.25), 0.0625, 1e-12) && near(p.slope(120.5), 0.0, 1e-12),
           "4. slope blends linearly within 0.5 of a cell edge (" + p.slope(119.75) + ")");
        int[] pk = {0, 0, 1, 0, 0};
        ok(Arrays.equals(RampShape.span(pk, 0), new int[] {0, 1}) && Arrays.equals(RampShape.span(pk, 2), new int[] {2, 2})
           && Arrays.equals(RampShape.span(pk, 4), new int[] {3, 4}), "4. span cuts at a single-cell peak (left, on it, right)");
        boolean[] dr = {false, true, false, false, false, true, false};
        RailPath old = new RailPath(0, 5, 100, new int[] {3, 2, 1, 0, 1, 0, 0}, dr, false, false);
        RailPath c = old.cutAt(101.5);
        ok(old.hasBreak() && c.a0 == 100 && c.nodes() == 4 && c.isDrive(1) && c.truncatedEnd && !c.unloadedEnd && !c.truncatedStart
           && c.endAt(104.6) == RailPath.End.STOP && c.endAt(99.4) == RailPath.End.RELEASE && !c.hasBreak(), "4. cutAt left piece: buffer at the cut");
        RailPath c2 = old.cutAt(105.5);
        ok(c2.a0 == 105 && c2.nodes() == 2 && c2.isDrive(0) && !c2.isDrive(1) && c2.truncatedStart && !c2.truncatedEnd
           && c2.endAt(104.4) == RailPath.End.STOP && c2.endAt(107.6) == RailPath.End.RELEASE, "4. cutAt right piece: indices and drives shifted");
        RailPath c3 = old.cutAt(104.2);
        ok(c3.a0 == 104 && c3.nodes() == 1 && c3.height(0) == 1 && c3.truncatedStart && c3.truncatedEnd, "4. cutAt on the peak: the peak alone");
        RailPath plain = new RailPath(0, 5, 100, new int[] {0, 0, 1, 1}, new boolean[4], false, false);
        ok(plain.cutAt(101.0) == plain, "4. cutAt without a break: unchanged");
        CarriageMotion.Result r = CarriageMotion.tick(c, 0, new int[][] {{0, 0, 0}}, 101.5, 0.0, 20000, 0, 0, 0, (x, y, z) -> false);
        ok(r.v() > 0.0, "4. a cut end does not keep a carriage from starting (" + r.v() + ")");
        RailPath unl = new RailPath(0, 5, 100, new int[] {3, 2, 1, 0}, new boolean[4], false, false, false, true, false, true);
        r = CarriageMotion.tick(unl, 0, new int[][] {{0, 0, 0}}, 101.5, 0.0, 20000, 0, 0, 0, (x, y, z) -> false);
        ok(r.v() == 0.0, "4. (contrast) an unloaded end does keep it");
        double[] sp1 = p.support(106.5, -0.5, 0.5);
        ok(near(sp1[0], p.slope(106.5), 1e-12) && near(p.support(104.0, -0.5, 0.5)[0], p.slope(104.0), 1e-12)
           && near(p.support(103.8, -0.5, 0.5)[0], p.slope(103.8), 1e-12), "4. one-cell support pitch = blended slope");
        double hmax = 0, hmin = Double.MAX_VALUE;
        for (double u = 100.0; u <= 124.0; u += 0.01) {
            double lift = p.support(u, -0.5, 0.5)[1] - p.top(u);
            hmax = Math.max(hmax, lift);
            hmin = Math.min(hmin, lift);
        }
        ok(hmin >= -1e-12 && hmax <= 0.25 + 1e-12, "4. one-cell support: never below the rail top, at most 0.25 above (" + hmin + ".." + hmax + ")");
        double[] sp8 = p.support(103.5, -3.5, 4.5);
        boolean above = true;
        for (double s = 100.0; s <= 108.0; s += 0.05) above &= sp8[1] + sp8[0] * (s - 103.5) >= p.top(s) - 1e-12;
        ok(above && sp8[1] > p.top(103.5) + 0.1, "4. long support: the line over the span stays on or above the rail top, lifted at the foot");
    }

    // ---- item 5 ----
    static void states() {
        Set<Integer> seen = new HashSet<>();
        boolean rt = true;
        for (int w = 1; w <= 8; w++) for (int j = 0; j < w; j++) for (int d : new int[] {1, -1}) {
            int s = W(w, j, d);
            rt &= s >= 1 && s <= RampShape.MAX_STATE && RampShape.w(s) == w && RampShape.j(s) == j && RampShape.dir(s) == d && seen.add(s);
        }
        ok(rt && seen.size() == 72 && RampShape.MAX_STATE == 72 && RampShape.w(0) == 0 && RampShape.dir(0) == 0,
           "5. stateIndex round trip: 36 x 2 wedges on 1..72, 0 = flat");
        boolean boxes = true;
        for (int s = 0; s <= RampShape.MAX_STATE; s++) {
            double[] e = RampShape.edges(0, s), t = RampShape.boxTops(s);
            for (int q = 0; q < 4; q++) {
                double a = e[0] + (e[1] - e[0]) * q / 4.0, b = e[0] + (e[1] - e[0]) * (q + 1) / 4.0;
                boxes &= t[q] >= Math.max(a, b) - 1e-12 && t[q] - Math.min(a, b) <= 0.25 + 1e-12;
                if (q > 0) boxes &= Math.abs(t[q] - t[q - 1]) <= 0.25 + 1e-12;
            }
            if (s == 0) boxes &= t[0] == 1.0 && t[3] == 1.0;
        }
        ok(boxes, "5. collision boxes: never below the rail top, at most 0.25 above, steps <= 0.25; flat = 1.0");
    }

    // ---- step-1 code review fixes (M2-M4, low 4) ----
    static void reviewFixes() {
        // M2: the dynamics take the support's pitch - a long carriage whose bow rests on a 1:1 ramp rolls back off it
        int[] h = runs(0, 30, 1, 1, 2, 1, 3, 1, 4, 1, 5, 1, 6, 20);
        RailPath p = new RailPath(0, 5, 100, h, new boolean[h.length], true, true);
        int[][] row17 = Rail2Motion.box(-8, 8, 0, 0, 0);
        double u = 128.0;
        double[] sp = p.support(u, -8.5, 8.5);
        double[] sc = CarriageDynamics.sinCos(sp[0]);
        double[] want = CarriageDynamics.step(u, 0.0, 20000, sc[0], sc[1], 0, 0.0, 0.0);
        CarriageMotion.Result r = CarriageMotion.tick(p, 0, row17, u, 0.0, 20000, 0, 0.0, 0.0, (x, y, z) -> false);
        ok(p.slope(u) == 0.0 && sp[0] > 0.2 && want[1] < -0.1 && near(r.v(), want[1], 1e-12),
           "3.2 dynamics use the support pitch: 17 long, bow on a 1:1 ramp, slope(u)=0 - rolls back (" + r.v() + " vs " + want[1] + ")");
        // step-2 review low 2: the tick takes the span for its own yaw and axis - Z line, k = 1, anchor off-centre
        RailPath pz = new RailPath(2, 5, 100, h, new boolean[h.length], true, true);
        int[][] off = Rail2Motion.box(-2, 12, 0, 0, 0);
        double[] abz = CarriageMotion.along(off, 1, 2), ab0 = CarriageMotion.along(off, 0, 0);
        double uz = 126.0;
        double pz1 = pz.support(uz, abz[0], abz[1])[0], pz0 = pz.support(uz, ab0[0], ab0[1])[0];
        double[] scz = CarriageDynamics.sinCos(pz1);
        double[] wantz = CarriageDynamics.step(uz, 0.0, 20000, scz[0], scz[1], 0, 0.0, 0.0);
        CarriageMotion.Result rz = CarriageMotion.tick(pz, 1, off, uz, 0.0, 20000, 0, 0.0, 0.0, (x, y, z) -> false);
        ok(Math.abs(pz1 - pz0) > 0.05 && near(rz.v(), wantz[1], 1e-12),
           "3.2 tick on a Z line at k=1, anchor off-centre: support over its own span (" + rz.v() + " vs " + wantz[1] + ", k=0 X pitch " + pz0 + ")");
        // M3: Z lines and every yaw - the anchor's bottom centre sits at (lateral+0.5, h, u) / (u, h, lateral+0.5)
        int[][] cells = Rail2Motion.box(-3, 4, 0, 1, 0);
        boolean axes = true, leads = true;
        for (int axis : new int[] {0, 2}) {
            RailPath q = new RailPath(axis, 7, 100, runs(0, 6, 1, 2, 2, 2, 3, 2, 4, 10), new boolean[22], true, true);
            CarriageMotion.Leads ld = new CarriageMotion.Leads(cells);
            for (int k = 0; k < 4; k++) {
                double[] ab = CarriageMotion.along(cells, k, axis);
                leads &= Arrays.equals(ld.along(k, axis), ab);
                for (double uu = 101.0; uu < 121.0; uu += 0.37) {
                    double[] ps = CarriageMotion.pose(q, k, uu, ab[0], ab[1]);
                    double[] qq = {ps[3], ps[4], ps[5], ps[6]};
                    double[] c = RailPose.carriageWorld(new double[] {ps[0], ps[1], ps[2]}, qq, 0, 0, 0);
                    double[] up = com.yourname.radaraddon.crane.rig.CraneRigMath.rotate(qq, 0, 0.5, 0);
                    double[] bottom = {c[0] - up[0], c[1] - up[1], c[2] - up[2]};
                    double hh = q.support(uu, ab[0], ab[1])[1];
                    double[] wantB = axis == 0 ? new double[] {uu, hh, 7.5} : new double[] {7.5, hh, uu};
                    for (int i = 0; i < 3; i++) axes &= near(bottom[i], wantB[i], 1e-9);
                }
            }
        }
        double[] a0 = CarriageMotion.along(cells, 0, 0), a1 = CarriageMotion.along(cells, 1, 0);
        ok(axes, "3.2 pose on X and Z lines, k = 0..3: anchor bottom centre at the rail point (u along the axis, lateral + 0.5 across)");
        ok(leads && (a0[0] != a1[0] || a0[1] != a1[1]), "3.2 Leads.along per yaw and axis (k=0 " + Arrays.toString(a0) + ", k=1 " + Arrays.toString(a1) + ")");
        // M4: a decoded old path across a single-cell peak is cut to the anchor's piece
        RailCarriageState s0 = new RailCarriageState();
        s0.mode = RailCarriageState.ON_RAIL;
        s0.u = 101.5;
        s0.path = new RailPath(0, 5, 100, new int[] {0, 0, 0, 1, 0, 0}, new boolean[6], false, false);
        RailCarriageState s1 = RailCarriageState.decode(s0.encode(), s0.encodePath());
        ok(s1 != null && s1.path != null && s1.path.nodes() == 3 && s1.path.a0 == 100 && s1.path.truncatedEnd && !s1.path.unloadedEnd,
           "4. RailCarriageState.decode cuts an old path at a single-cell peak (" + (s1 == null || s1.path == null ? "null" : s1.path.nodes()) + " nodes)");
        // low 4: beyond the outer edges the top stays flat even when the end cell is a wedge
        RailPath w = new RailPath(0, 5, 100, new int[] {1, 0, 0, 0, 1}, new boolean[5], false, false);
        ok(near(w.top(99.5), w.top(100.0), 1e-12) && near(w.top(105.7), w.top(105.0), 1e-12) && w.rawSlope(105.2) == 0.0 && w.rawSlope(99.8) == 0.0
           && Math.abs(w.rawSlope(104.5)) > 0.5 && Math.abs(w.rawSlope(100.5)) > 0.5, "4. flat beyond the outer edges, end cells wedges");
    }

    // ---- item 7 ----
    static int L;

    static void reshape(Integer[] hg, int[] st, int t, int unloadedFrom) {
        if (t < 0 || t >= unloadedFrom || hg[t] == null) return;
        int lo = t, hi = t;
        boolean cutLo = false, cutHi = false;
        while (true) {
            if (t - lo == RampWindow.HALF) { cutLo = true; break; }
            int n = lo - 1;
            if (n < 0 || hg[n] == null || Math.abs(hg[n] - hg[lo]) > 1) break;
            lo = n;
        }
        while (true) {
            if (hi - t == RampWindow.HALF) { cutHi = true; break; }
            int n = hi + 1;
            if (n >= unloadedFrom) { if (n < L) cutHi = true; break; }
            if (hg[n] == null || Math.abs(hg[n] - hg[hi]) > 1) break;
            hi = n;
        }
        int[] h = new int[hi - lo + 1];
        for (int i = 0; i < h.length; i++) h[i] = hg[lo + i];
        int[] w = RampWindow.writes(h, t - lo, cutLo, cutHi);
        for (int i = 0; i < w.length; i++) if (w[i] >= 0) st[lo + i] = w[i];
    }

    /** null if every loaded rail's state equals its whole line's shape (cells within REACH of the unloaded edge excepted). */
    static String compare(Integer[] hg, int[] st, int unloadedFrom) {
        for (int x = 0; x < L; ) {
            if (hg[x] == null) { x++; continue; }
            int e = x;
            while (e + 1 < L && hg[e + 1] != null && Math.abs(hg[e + 1] - hg[e]) <= 1) e++;
            int[] h = new int[e - x + 1];
            for (int i = 0; i < h.length; i++) h[i] = hg[x + i];
            int[] s = RampShape.shape(h);
            boolean crosses = e >= unloadedFrom - 1 && unloadedFrom < L;
            for (int i = 0; i < h.length; i++) {
                int c = x + i;
                if (c >= unloadedFrom || (crosses && c > unloadedFrom - 1 - RampShape.REACH)) continue;
                if (st[c] != s[i]) return "cell " + c + " state " + st[c] + " want " + s[i] + " line " + Arrays.toString(h);
            }
            x = e + 1;
        }
        return null;
    }

    /** Random target line: runs of 1..16 one up or down, now and then a gap or a two-block step. */
    static Integer[] profile(Random rnd, int n) {
        Integer[] t = new Integer[n];
        int x = 0, y = 0;
        while (x < n) {
            int k = rnd.nextInt(10);
            if (k == 0) { x += 1 + rnd.nextInt(3); continue; }                 // gap: the line ends
            if (k == 1) y += rnd.nextBoolean() ? 2 : -2;                       // a step too high: the line ends
            else y += rnd.nextInt(5) == 0 ? (rnd.nextBoolean() ? 1 : -1) * (rnd.nextBoolean() ? 1 : -1) : (rnd.nextInt(3) == 0 ? -1 : 1);
            int len = rnd.nextBoolean() ? 1 + rnd.nextInt(8) : 1 + rnd.nextInt(16);
            for (int i = 0; i < len && x < n; i++) t[x++] = y;
        }
        return t;
    }

    static void window() {
        Random rnd = new Random(20261116L);
        int bad = 0, steps = 0;
        String first = null;
        int runsN = 2000;
        for (int run = 0; run < runsN && bad == 0; run++) {
            L = 40 + rnd.nextInt(121);
            int unloadedFrom = rnd.nextBoolean() ? L - 10 - rnd.nextInt(20) : L;
            Integer[] target = profile(rnd, L);
            Integer[] hg = new Integer[L];
            int[] st = new int[L];
            for (int x = unloadedFrom; x < L; x++) hg[x] = target[x];
            List<Integer> order = new ArrayList<>();
            for (int x = 0; x < unloadedFrom; x++) if (target[x] != null) order.add(x);
            if (rnd.nextBoolean()) Collections.shuffle(order, rnd);              // else laid left to right
            List<Integer> placed = new ArrayList<>();
            int oi = 0;
            while (oi < order.size() || (!placed.isEmpty() && rnd.nextInt(4) == 0)) {
                if (oi < order.size() && (placed.isEmpty() || rnd.nextInt(5) != 0)) {
                    int x = order.get(oi++);
                    hg[x] = target[x];
                    st[x] = 0;
                    placed.add(x);
                    reshape(hg, st, x, unloadedFrom);
                } else {
                    int x = placed.remove(rnd.nextInt(placed.size()));
                    hg[x] = null;
                    st[x] = 0;
                    reshape(hg, st, x - 1, unloadedFrom);
                    reshape(hg, st, x + 1, unloadedFrom);
                    order.add(x);                                               // laid again later
                }
                steps++;
                String err = compare(hg, st, unloadedFrom);
                if (err != null) { bad++; first = "run " + run + " step " + steps + ": " + err; break; }
            }
        }
        System.out.println("INFO 7. " + runsN + " random lines, " + steps + " placements/removals checked");
        ok(bad == 0, "7. RampWindow: " + runsN + " random lines, " + steps + " placements/removals, blocks = whole-line shape after every step"
           + (first == null ? "" : " - " + first));
        // card review H1: a 1:N staircase laid rail by rail, then its top platform - the landing wedges stay wedges
        boolean landing = true;
        for (int n = 1; n <= 8; n++) {
            int[] line = runs(0, 6, 1, n, 2, n, 3, n, 4, n, 5, n, 6, n, 7, n, 8, 40);
            L = line.length + 2;
            Integer[] hg = new Integer[L];
            int[] st = new int[L];
            for (int x = 0; x < line.length; x++) { hg[x] = line[x]; st[x] = 0; reshape(hg, st, x, L); }
            landing &= compare(hg, st, L) == null;
        }
        ok(landing, "7. 1:1..1:8 staircases laid rail by rail with a 40-long top platform: blocks = whole-line shape");
        // REACH pinned: a 15-long peak between two 8-long runs; closing the right run makes it interior
        int[] base = runs(0, 3, 1, 8, 2, 15, 1, 8);
        L = 40;
        Integer[] hg = new Integer[L];
        int[] st = new int[L];
        int[] s0 = RampShape.shape(base);
        for (int i = 0; i < base.length; i++) { hg[i] = base[i]; st[i] = s0[i]; }
        boolean before = RampShape.w(st[11]) == 8;
        hg[34] = 0;
        reshape(hg, st, 34, L);
        ok(before && RampShape.w(st[11]) == 7 && compare(hg, st, L) == null,
           "7. REACH pinned: the peak's first cell, 23 from the new rail, goes from w=8 to w=7 (" + RampShape.w(st[11]) + ")");
        // step-1 review M1: near a cut (unloaded) end nothing closer than REACH is written - the window alone would get it wrong
        int[] whole = runs(0, 3, 1, 8, 2, 15, 1, 8, 0, 6);
        L = whole.length;
        hg = new Integer[L];
        st = RampShape.shape(whole);
        for (int i = 0; i < L; i++) hg[i] = whole[i];
        boolean was7 = RampShape.w(st[11]) == 7;
        reshape(hg, st, 5, 30);
        ok(was7 && RampShape.w(st[11]) == 7 && Arrays.equals(st, RampShape.shape(whole)),
           "7. cut end guard: line unloaded from 30, change at 5 - the peak's first cell keeps w=7 (" + RampShape.w(st[11]) + ")");
    }
}
"""

MUTATIONS = [
    ("transition/rail/RampShape.java", [("wl = lowL ? Math.min(l, interior[r - 1] ? len[r - 1] : 1) : 0;", "wl = lowL ? l : 0;")],
     "landing run: w = run length"),
    ("transition/rail/RampShape.java", [("&& len[r] <= MAX_W;", ";")], "interior runs unbounded"),
    ("transition/rail/RampShape.java", [("				out[p] = true;\n				out[p + 1] = true;", "")], "single-cell peak not a break"),
    ("transition/rail/RampShape.java", [("		int small = Math.min(dl, dr), big", "		if (len > 0) return new int[] {len / 2, len - len / 2};\n		int small = Math.min(dl, dr), big")],
     "peak: the odd cell always to +u"),
    ("transition/rail/RailPath.java", [("if (Math.abs(u - m) < BLEND) {", "if (false) {")], "slope not blended"),
    ("transition/rail/RailPath.java", [("		double[][] e = RampShape.edgeLine(y);", """		double[][] e = new double[2][y.length];
		{
			java.util.List<double[]> mids = new java.util.ArrayList<>();
			int st0 = 0;
			for (int i = 1; i <= y.length; i++) if (i == y.length || y[i] != y[st0]) { mids.add(new double[] {(st0 + i) * 0.5, y[st0] + 1.0}); st0 = i; }
			for (int i = 0; i < y.length; i++) for (int side = 0; side < 2; side++) {
				double x = i + side, hh;
				int last = mids.size() - 1;
				if (x <= mids.get(0)[0]) hh = mids.get(0)[1];
				else if (x >= mids.get(last)[0]) hh = mids.get(last)[1];
				else { int r = 0; while (mids.get(r + 1)[0] < x) r++; double t = (x - mids.get(r)[0]) / (mids.get(r + 1)[0] - mids.get(r)[0]); hh = mids.get(r)[1] + t * (mids.get(r + 1)[1] - mids.get(r)[1]); }
				e[side][i] = hh;
			}
		}""")], "rail top back to the run-midpoint line"),
    ("transition/rail/RampShape.java", [("+ (dir < 0 ? PAIRS : 0);", ";")], "stateIndex loses the direction"),
    ("transition/rail/RailPath.java", [("		return new double[] {p, h};", "		return new double[] {p, top(u)};")], "support: no lift (h = top(u))"),
    ("transition/rail/RailPath.java", [("		double p = (top(hi) - top(lo)) / (hi - lo);", "		double p = slope(u);")], "support: tangent pitch (p = slope(u))"),
    ("transition/rail/CarriageMotion.java", [("double u1 = u + (r[0] - u) * sc[1], v1", "double u1 = r[0], v1")], "u advances by v dt (no cos)"),
    ("transition/rail/RampWindow.java", [("public static final int HALF = 2 * RampShape.REACH;", "public static final int HALF = 24;"),
                                         ("boolean near = Math.abs(i - trigger) <= RampShape.REACH;", "boolean near = true;"),
                                         ("!cutLow || i >= RampShape.REACH;", "!cutLow || i >= 9;"),
                                         ("!cutHigh || n - 1 - i >= RampShape.REACH;", "!cutHigh || n - 1 - i >= 9;")],
     "window ±24, written 9 from the window ends (first card draft)"),
    ("transition/rail/RailPath.java", [("		if (!hasBreak()) {\n			return this;", "		if (true) {\n			return this;")], "cutAt does not cut"),
    ("transition/rail/RampShape.java", [("			if (i == n || b[i]) {", "			if (i == n) {")], "whole line shaped without cutting at peaks"),
    ("transition/rail/RampShape.java", [("public static final int REACH = 23;", "public static final int REACH = 22;")], "REACH 22"),
    ("transition/rail/RampWindow.java", [("boolean clearLow = !cutLow || i >= RampShape.REACH;", "boolean clearLow = true;"),
                                         ("boolean clearHigh = !cutHigh || n - 1 - i >= RampShape.REACH;", "boolean clearHigh = true;")],
     "no guard at cut window ends (step-1 review M1)"),
    ("transition/rail/CarriageMotion.java", [("double[] sc = CarriageDynamics.sinCos(path.support(u, a, b)[0]);", "double[] sc = CarriageDynamics.sinCos(path.slope(u));")],
     "dynamics on the anchor's slope (step-1 review M2)"),
    ("transition/rail/CarriageMotion.java", [("double[] top = path.axis == 0 ? new double[] {u, sp[1], path.lateral + 0.5} : new double[] {path.lateral + 0.5, sp[1], u};",
                                             "double[] top = new double[] {u, sp[1], path.lateral + 0.5};")], "pose always on an X line (step-1 review M3)"),
    ("transition/rail/CarriageMotion.java", [("key -> CarriageMotion.along(cells, k, axis)", "key -> CarriageMotion.along(cells, 0, 0)")], "Leads.along ignores yaw and axis (step-1 review M3)"),
    ("transition/rail/RailCarriageState.java", [("			s.path = s.path.cutAt(s.u);", "")], "decode does not cut an old path (step-1 review M4)"),
    ("transition/rail/RailPath.java", [("		if (u >= a0 + y.length) {\n			return edgeR[y.length - 1];",
                                        "		if (u >= a0 + y.length) {\n			return edgeR[y.length - 1] + (u - a0 - y.length) * (edgeR[y.length - 1] - edgeL[y.length - 1]);")],
     "top beyond the end keeps the end cell's slope (step-1 review low 4)"),
]


# ---- step 2: the shaper with its three guards, through stub Minecraft classes (real RampShaper / RailPathScan.walk) ----
SHAPER_SOURCES = [
    "transition/rail/RampShaper.java",
    "transition/rail/RailPathScan.java",
    "transition/rail/RailPath.java",
    "transition/rail/RampShape.java",
    "transition/rail/RampWindow.java",
]
STUBS = {
    "@org/jetbrains/annotations/Nullable.java": "package org.jetbrains.annotations; import java.lang.annotation.*; @Retention(RetentionPolicy.CLASS) @Target({ElementType.METHOD, ElementType.PARAMETER, ElementType.FIELD, ElementType.TYPE_USE, ElementType.LOCAL_VARIABLE}) public @interface Nullable {}",
    "@net/minecraft/core/Direction.java": """package net.minecraft.core;
public enum Direction { NORTH(0, -1), SOUTH(0, 1), WEST(-1, 0), EAST(1, 0);
  public final int dx, dz; Direction(int dx, int dz) { this.dx = dx; this.dz = dz; }
  public Direction getOpposite() { return switch (this) { case NORTH -> SOUTH; case SOUTH -> NORTH; case WEST -> EAST; case EAST -> WEST; }; }
  public enum Axis { X, Y, Z } }""",
    "@net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public final class BlockPos { private final int x, y, z;
  public BlockPos(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
  public int getX() { return x; } public int getY() { return y; } public int getZ() { return z; }
  public BlockPos relative(Direction d) { return new BlockPos(x + d.dx, y, z + d.dz); }
  public BlockPos above(int n) { return new BlockPos(x, y + n, z); }
  public BlockPos immutable() { return this; }
  @Override public boolean equals(Object o) { return o instanceof BlockPos b && b.x == x && b.y == y && b.z == z; }
  @Override public int hashCode() { return (x * 31 + y) * 31 + z; }
  @Override public String toString() { return "(" + x + "," + y + "," + z + ")"; } }""",
    "@net/minecraft/world/level/block/state/properties/Property.java": "package net.minecraft.world.level.block.state.properties; public class Property<T> { public final String name; public Property(String n) { name = n; } }",
    "@net/minecraft/world/level/block/state/BlockState.java": """package net.minecraft.world.level.block.state;
import java.util.*; import net.minecraft.world.level.block.Block; import net.minecraft.world.level.block.state.properties.Property;
public final class BlockState { private final Block block; private final Map<Property<?>, Object> values;
  public BlockState(Block b, Map<Property<?>, Object> v) { block = b; values = new HashMap<>(v); }
  public Block getBlock() { return block; }
  @SuppressWarnings("unchecked") public <T> T getValue(Property<T> p) { Object v = values.get(p); if (v == null) throw new IllegalArgumentException(p.name); return (T) v; }
  public <T> BlockState setValue(Property<T> p, T v) { if (!values.containsKey(p)) throw new IllegalArgumentException(p.name); Map<Property<?>, Object> m = new HashMap<>(values); m.put(p, v); return new BlockState(block, m); }
  @Override public boolean equals(Object o) { return o instanceof BlockState s && s.block == block && s.values.equals(values); }
  @Override public int hashCode() { return block.hashCode() * 31 + values.hashCode(); } }""",
    "@net/minecraft/world/level/block/Block.java": "package net.minecraft.world.level.block; public class Block { public static final int UPDATE_NEIGHBORS = 1, UPDATE_CLIENTS = 2, UPDATE_ALL = 3, UPDATE_KNOWN_SHAPE = 16, UPDATE_MOVE_BY_PISTON = 64; }",
    "@net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public abstract class Level {}",
    "@net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
import java.util.*; import java.util.function.Predicate; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level; import net.minecraft.world.level.block.Block; import net.minecraft.world.level.block.state.BlockState;
/** A world of block states; setBlock calls the hook like LevelChunk.setBlockState (old onRemove, then new onPlace, isMoving = flag 64). */
public class ServerLevel extends Level {
  public static final BlockState AIR = new BlockState(new Block(), Map.of());
  public final Map<BlockPos, BlockState> blocks = new HashMap<>();
  public Predicate<BlockPos> loaded = p -> true;
  public final List<int[]> writes = new ArrayList<>();
  public interface Hook { void changed(BlockPos p, BlockState old, BlockState now, boolean moving); }
  public Hook hook;
  public BlockState get(BlockPos p) { return blocks.getOrDefault(p, AIR); }
  public boolean setBlock(BlockPos p, BlockState s, int flags) {
    writes.add(new int[] {p.getX(), p.getY(), p.getZ(), flags});
    BlockState old = get(p);
    if (s == AIR) blocks.remove(p); else blocks.put(p, s);
    if (hook != null && !old.equals(s)) hook.changed(p, old, s, (flags & Block.UPDATE_MOVE_BY_PISTON) != 0);
    return true; } }""",
    "@com/yourname/radaraddon/world/LoadedBlocks.java": """package com.yourname.radaraddon.world;
import net.minecraft.core.BlockPos; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.level.Level; import net.minecraft.world.level.block.state.BlockState;
public final class LoadedBlocks { public static BlockState state(Level l, BlockPos p) { ServerLevel s = (ServerLevel) l; return s.loaded.test(p) ? s.get(p) : null; } }""",
    "@com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
import java.util.function.Predicate; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public final class VsPhysics { public static Predicate<BlockPos> shipyard = p -> false; public static boolean isShipyardBlock(Level l, BlockPos p) { return shipyard.test(p); } }""",
    "@com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper { public static boolean live = true; public static boolean isLiveMinecraftLevel(Level l) { return live; } }""",
    "transition/rail/SlideRailBlock.java": """package com.yourname.radaraddon.transition.rail;
import java.util.Map; import net.minecraft.core.Direction; import net.minecraft.world.level.block.Block; import net.minecraft.world.level.block.state.BlockState; import net.minecraft.world.level.block.state.properties.Property;
/** Stub: the real block's properties; onPlace / onRemove call RampShaper.onPlaced / onRemoved (ServerLevel's hook does that here). */
public class SlideRailBlock extends Block {
  public static final Property<Direction.Axis> AXIS = new Property<>("axis");
  public static final Property<Boolean> END_STOP = new Property<>("end_stop");
  public static final Property<Integer> SLOPE = new Property<>("slope");
  public static final SlideRailBlock RAIL = new SlideRailBlock();
  public BlockState state(Direction.Axis a) { return new BlockState(this, Map.of(AXIS, a, END_STOP, false, SLOPE, 0)); } }""",
    "transition/rail/SlideRailDriveBlock.java": """package com.yourname.radaraddon.transition.rail;
public class SlideRailDriveBlock extends SlideRailBlock { public static final SlideRailDriveBlock DRIVE = new SlideRailDriveBlock(); }""",
}

SHAPER = r"""
package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.vs2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class ShaperHarness {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL " + m); } }
    static final int LAT = 7;

    static ServerLevel world() {
        ServerLevel l = new ServerLevel();
        l.hook = (p, old, now, moving) -> {
            if (old.getBlock() instanceof SlideRailBlock) RampShaper.onRemoved(old, l, p, now, moving);
            if (now.getBlock() instanceof SlideRailBlock) RampShaper.onPlaced(now, l, p, old, moving);
        };
        VsPhysics.shipyard = p -> false;
        VS2ReflectionHelper.live = true;
        return l;
    }

    static BlockPos at(Direction.Axis a, int along, int y) { return a == Direction.Axis.X ? new BlockPos(along, y, LAT) : new BlockPos(LAT, y, along); }

    /** Random single line (steps of at most one), runs of 1..16. */
    static int[] profile(Random r, int n) {
        int[] h = new int[n];
        int y = 64, i = 0;
        while (i < n) {
            int len = r.nextBoolean() ? 1 + r.nextInt(8) : 1 + r.nextInt(16);
            for (int k = 0; k < len && i < n; k++) h[i++] = y;
            y += r.nextInt(4) == 0 ? (r.nextBoolean() ? 1 : -1) : (r.nextInt(3) == 0 ? -1 : 1);
        }
        return h;
    }

    /** null if every loaded rail's SLOPE equals its contiguous piece's whole-line shape (REACH from the unloaded edge excepted). */
    static String compare(ServerLevel l, Direction.Axis a, int[] h, boolean[] present, int lo, int hi) {
        int n = h.length;
        for (int x = 0; x < n; ) {
            if (!present[x]) { x++; continue; }
            int e = x;
            while (e + 1 < n && present[e + 1]) e++;
            int[] want = RampShape.shape(Arrays.copyOfRange(h, x, e + 1));
            boolean crossLo = x <= lo, crossHi = e >= hi;
            for (int i = x; i <= e; i++) {
                if (i < lo || i > hi) continue;
                if ((crossLo && i < lo + RampShape.REACH) || (crossHi && i > hi - RampShape.REACH)) continue;
                int got = l.get(at(a, 100 + i, h[i])).getValue(SlideRailBlock.SLOPE);
                if (got != want[i - x]) return a + " cell " + i + " slope " + got + " want " + want[i - x];
            }
            x = e + 1;
        }
        return null;
    }

    public static void main(String[] args) {
        Random r = new Random(1116);
        int bad = 0, steps = 0;
        String first = null;
        boolean flags = true;
        for (int run = 0; run < 300 && bad == 0; run++) {
            Direction.Axis a = run % 2 == 0 ? Direction.Axis.X : Direction.Axis.Z;
            int n = 30 + r.nextInt(90);
            int[] h = profile(r, n);
            int kind = r.nextInt(3);                  // 0 all loaded, 1 low side unloaded, 2 high side unloaded
            int lo = kind == 1 ? 5 + r.nextInt(10) : 0, hi = kind == 2 ? n - 6 - r.nextInt(10) : n - 1;
            ServerLevel l = world();
            l.loaded = p -> { int al = (a == Direction.Axis.X ? p.getX() : p.getZ()) - 100; return al >= lo && al <= hi; };
            boolean[] present = new boolean[n];
            for (int i = 0; i < n; i++) if (i < lo || i > hi) { l.blocks.put(at(a, 100 + i, h[i]), SlideRailBlock.RAIL.state(a)); present[i] = true; }
            List<Integer> order = new ArrayList<>();
            for (int i = lo; i <= hi; i++) order.add(i);
            if (r.nextBoolean()) Collections.shuffle(order, r);
            List<Integer> placed = new ArrayList<>();
            int oi = 0;
            while (oi < order.size() || (!placed.isEmpty() && r.nextInt(4) == 0)) {
                int before = l.writes.size();
                if (oi < order.size() && (placed.isEmpty() || r.nextInt(5) != 0)) {
                    int i = order.get(oi++);
                    BlockState st = (r.nextInt(6) == 0 ? (SlideRailBlock) SlideRailDriveBlock.DRIVE : SlideRailBlock.RAIL).state(a);
                    l.setBlock(at(a, 100 + i, h[i]), st, Block.UPDATE_ALL);
                    present[i] = true;
                    placed.add(i);
                } else {
                    int i = placed.remove(r.nextInt(placed.size()));
                    l.setBlock(at(a, 100 + i, h[i]), ServerLevel.AIR, Block.UPDATE_ALL);
                    present[i] = false;
                    order.add(i);
                }
                for (int w = before + 1; w < l.writes.size(); w++) flags &= l.writes.get(w)[3] == (Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                steps++;
                String err = compare(l, a, h, present, lo, hi);
                if (err != null) { bad++; first = "run " + run + " step " + steps + ": " + err; }
                if (bad > 0) break;
            }
        }
        System.out.println("INFO shaper: 300 lines (X and Z, unloaded ends), " + steps + " placements/removals");
        ok(bad == 0, "3.3 shaper in a world: rails = whole-line shape after every placement / removal" + (first == null ? "" : " - " + first));
        ok(flags, "3.3 shaper writes only with UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE");

        // guards: an old save's flat 1:2 line; each action either re-shapes it or must not
        int[] h = {64, 64, 64, 65, 65, 66, 66, 67, 67, 67, 67, 67};
        int[] want = RampShape.shape(h);
        String[] names = {"place (control)", "remove (control)", "drive replaces rail (control)", "dead level", "isMoving", "shipyard", "buffer toggle", "SLOPE rewrite"};
        boolean[] shouldShape = {true, true, true, false, false, false, false, false};
        for (int c = 0; c < names.length; c++) {
            ServerLevel l = world();
            Direction.Axis a = Direction.Axis.X;
            for (int i = 0; i < h.length - 1; i++) l.blocks.put(at(a, 100 + i, h[i]), SlideRailBlock.RAIL.state(a));
            BlockPos last = at(a, 100 + h.length - 1, h[h.length - 1]), mid = at(a, 104, h[4]);
            if (c != 1) l.blocks.put(last, SlideRailBlock.RAIL.state(a));
            switch (c) {
                case 0 -> { l.blocks.remove(last); l.setBlock(last, SlideRailBlock.RAIL.state(a), Block.UPDATE_ALL); }
                case 1 -> { l.blocks.put(last, SlideRailBlock.RAIL.state(a)); l.setBlock(last, ServerLevel.AIR, Block.UPDATE_ALL); }
                case 2 -> l.setBlock(mid, SlideRailDriveBlock.DRIVE.state(a), Block.UPDATE_ALL);
                case 3 -> { VS2ReflectionHelper.live = false; l.blocks.remove(last); l.setBlock(last, SlideRailBlock.RAIL.state(a), Block.UPDATE_ALL); }
                case 4 -> { l.blocks.remove(last); l.setBlock(last, SlideRailBlock.RAIL.state(a), Block.UPDATE_ALL | Block.UPDATE_MOVE_BY_PISTON); }
                case 5 -> { VsPhysics.shipyard = p -> true; l.blocks.remove(last); l.setBlock(last, SlideRailBlock.RAIL.state(a), Block.UPDATE_ALL); }
                case 6 -> l.setBlock(mid, l.get(mid).setValue(SlideRailBlock.END_STOP, true), Block.UPDATE_ALL);
                default -> l.setBlock(mid, l.get(mid).setValue(SlideRailBlock.SLOPE, 3), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            int shaped = 0;
            for (int i = 0; i < h.length - 1; i++) {
                if (i == 4 && c >= 6) continue;
                if (l.get(at(a, 100 + i, h[i])).getValue(SlideRailBlock.SLOPE) != 0) shaped++;
            }
            boolean full = true;
            int upto = c == 1 ? h.length - 1 : h.length;
            int[] w2 = RampShape.shape(Arrays.copyOf(h, upto));
            for (int i = 0; i < upto; i++) full &= l.get(at(a, 100 + i, h[i])).getValue(SlideRailBlock.SLOPE) == w2[i];
            ok(shouldShape[c] ? full : shaped == 0, "3.3 guard: " + names[c] + (shouldShape[c] ? " re-shapes the line" : " re-shapes nothing")
               + " (shaped " + shaped + ")");
        }
        // a rail turned in place (same block, other axis): the old line re-shapes without it
        ServerLevel l = world();
        Direction.Axis a = Direction.Axis.Z;
        for (int i = 0; i < h.length; i++) l.blocks.put(at(a, 100 + i, h[i]), SlideRailBlock.RAIL.state(a));
        BlockPos end = at(a, 100 + h.length - 1, h[h.length - 1]);
        l.setBlock(end, SlideRailBlock.RAIL.state(Direction.Axis.X), Block.UPDATE_ALL);
        int[] w3 = RampShape.shape(Arrays.copyOf(h, h.length - 1));
        boolean turned = true;
        for (int i = 0; i < h.length - 1; i++) turned &= l.get(at(a, 100 + i, h[i])).getValue(SlideRailBlock.SLOPE) == w3[i];
        ok(turned, "3.3 a rail turned to the other axis leaves the line, which re-shapes");
        // one placement: each changed rail written once, no re-entry
        l = world();
        a = Direction.Axis.X;
        int[] g = new int[40];
        for (int i = 0; i < 40; i++) g[i] = 64 + i / 2;
        for (int i = 0; i < 39; i++) l.blocks.put(at(a, 100 + i, g[i]), SlideRailBlock.RAIL.state(a));
        l.setBlock(at(a, 139, g[39]), SlideRailBlock.RAIL.state(a), Block.UPDATE_ALL);
        Set<String> seen = new HashSet<>();
        boolean once = true;
        for (int k = 1; k < l.writes.size(); k++) once &= seen.add(Arrays.toString(l.writes.get(k)));
        int[] w4 = RampShape.shape(g);
        int changed = 0;
        boolean right = true;
        for (int i = 0; i < 40; i++) {
            int got = l.get(at(a, 100 + i, g[i])).getValue(SlideRailBlock.SLOPE);
            if (got != 0) changed++;
            if (i >= 39 - RampShape.REACH) right &= got == w4[i];
        }
        ok(once && right && l.writes.size() - 1 == changed, "3.3 one placement: " + (l.writes.size() - 1) + " writes for " + changed + " changed rails, none twice");
        stacked(r);
        cutEnds();
        // step-2 recheck low 2: a line ending at a one-way link (the next rail steps back to another) has a real end
        {
            ServerLevel l3 = world();
            Direction.Axis ax = Direction.Axis.X;
            int[] hs = new int[10];
            for (int i = 0; i < 10; i++) hs[i] = 64 + i / 2;
            l3.setBlock(at(ax, 109, 67), SlideRailBlock.RAIL.state(ax), Block.UPDATE_ALL);      // under the last rail
            l3.setBlock(at(ax, 110, 67), SlideRailBlock.RAIL.state(ax), Block.UPDATE_ALL);      // next column, one lower
            for (int i = 0; i < 10; i++) l3.setBlock(at(ax, 100 + i, hs[i]), SlideRailBlock.RAIL.state(ax), Block.UPDATE_ALL);
            int[] w5 = RampShape.shape(hs);
            boolean line = true;
            for (int i = 0; i < 10; i++) line &= l3.get(at(ax, 100 + i, hs[i])).getValue(SlideRailBlock.SLOPE) == w5[i];
            RailPath ps = RailPathScan.scan(l3, at(ax, 100, 64));
            ok(line && ps.nodes() == 10 && !ps.truncatedEnd && !ps.unloadedEnd,
               "3.3 a one-way link ends the line for real: shaped to the end, physics end not truncated (" + ps.nodes() + " nodes, truncated "
               + ps.truncatedEnd + ")");
        }
        // step-2 review M1, its two scenes: a keel laid one above a flat ground line, a rail put under a flat line
        for (int scene = 0; scene < 2; scene++) {
            ServerLevel l2 = world();
            Direction.Axis ax = Direction.Axis.X;
            for (int i = 0; i < 20; i++) l2.setBlock(at(ax, 100 + i, 64), SlideRailBlock.RAIL.state(ax), Block.UPDATE_ALL);
            if (scene == 0) for (int i = 6; i < 10; i++) l2.setBlock(at(ax, 100 + i, 65), SlideRailBlock.RAIL.state(ax), Block.UPDATE_ALL);
            else l2.setBlock(at(ax, 108, 63), SlideRailBlock.RAIL.state(ax), Block.UPDATE_ALL);
            int shaped = 0;
            for (Map.Entry<BlockPos, BlockState> e : l2.blocks.entrySet()) if (e.getValue().getValue(SlideRailBlock.SLOPE) != 0) shaped++;
            ok(shaped == 0, "3.3 " + (scene == 0 ? "a keel one above a flat ground line" : "a rail under a flat line") + ": every rail stays flat (" + shaped + " shaped)");
        }
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }

    /**
     * Every loaded rail's SLOPE = the shape of its whole line (RailPathScan.walk both ways - the rule the physics follows),
     * cells within REACH of an unloaded end of that line excepted (§3.3: never written there); and the physics path
     * (RailPathScan.scan, cut at single-cell peaks) gives the same shape at that rail.
     */
    static String physics(ServerLevel l) {
        for (Map.Entry<BlockPos, BlockState> e : new ArrayList<>(l.blocks.entrySet())) {
            BlockPos p = e.getKey();
            if (!(e.getValue().getBlock() instanceof SlideRailBlock) || !l.loaded.test(p)) continue;
            Direction.Axis ax = e.getValue().getValue(SlideRailBlock.AXIS);
            Direction fwd = ax == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
            Deque<BlockPos> line = new ArrayDeque<>();
            line.add(p);
            int[] ef = new int[1], eb = new int[1];
            RailPathScan.walk(l, fwd, ax, line, true, 1000, ef);
            int before = line.size();
            RailPathScan.walk(l, fwd.getOpposite(), ax, line, false, 1000, eb);
            int i = line.size() - before;
            int[] hh = line.stream().mapToInt(BlockPos::getY).toArray();
            int want = RampShape.shape(hh)[i];
            RailPath path = RailPathScan.scan(l, p);
            int[] ph = new int[path.nodes()];
            for (int k = 0; k < ph.length; k++) ph[k] = path.height(k);
            int pi = (ax == Direction.Axis.X ? p.getX() : p.getZ()) - path.a0;
            if (RampShape.shape(ph)[pi] != want) return "physics path at " + p + " " + Arrays.toString(ph) + " differs from its line " + Arrays.toString(hh);
            if ((eb[0] == 2 && i < RampShape.REACH) || (ef[0] == 2 && hh.length - 1 - i < RampShape.REACH)) continue;
            int got = e.getValue().getValue(SlideRailBlock.SLOPE);
            if (got != want) return "rail " + p + " slope " + got + " but its line " + Arrays.toString(hh) + " gives " + want + " at " + i;
        }
        return null;
    }

    /** step-2 review M1: rails stacked in columns (two per column, one or two apart) - the blocks agree with the physics. */
    static void stacked(Random r) {
        int bad = 0, steps = 0;
        String first = null;
        for (int run = 0; run < 100 && bad == 0; run++) {
            Direction.Axis a = run % 2 == 0 ? Direction.Axis.X : Direction.Axis.Z;
            int n = 20 + r.nextInt(40);
            List<BlockPos> target = new ArrayList<>();
            int y = 64;
            for (int i = 0; i < n; i++) {
                if (r.nextInt(6) != 0) target.add(at(a, 100 + i, y));
                if (r.nextInt(3) == 0) target.add(at(a, 100 + i, y + (r.nextBoolean() ? 1 : -1) * (1 + r.nextInt(2))));
                y += r.nextInt(3) - 1;
            }
            ServerLevel l = world();
            int hi = r.nextBoolean() ? n - 1 : n - 6 - r.nextInt(8);
            l.loaded = p -> (a == Direction.Axis.X ? p.getX() : p.getZ()) - 100 <= hi;
            List<BlockPos> order = new ArrayList<>();
            for (BlockPos p : target) {
                if ((a == Direction.Axis.X ? p.getX() : p.getZ()) - 100 > hi) l.blocks.put(p, SlideRailBlock.RAIL.state(a));
                else order.add(p);
            }
            Collections.shuffle(order, r);
            List<BlockPos> placed = new ArrayList<>();
            int oi = 0;
            while (oi < order.size() || (!placed.isEmpty() && r.nextInt(4) == 0)) {
                if (oi < order.size() && (placed.isEmpty() || r.nextInt(5) != 0)) {
                    BlockPos p = order.get(oi++);
                    l.setBlock(p, SlideRailBlock.RAIL.state(a), Block.UPDATE_ALL);
                    placed.add(p);
                } else {
                    BlockPos p = placed.remove(r.nextInt(placed.size()));
                    l.setBlock(p, ServerLevel.AIR, Block.UPDATE_ALL);
                    order.add(p);
                }
                steps++;
                String err = physics(l);
                if (err != null) { bad++; first = "run " + run + " step " + steps + ": " + err; break; }
            }
        }
        System.out.println("INFO shaper: 100 stacked layouts, " + steps + " placements/removals checked against the physics scan");
        ok(bad == 0, "3.3 stacked rails: every rail's SLOPE = the shape of the line the physics scans from it" + (first == null ? "" : " - " + first));
    }

    static int[] runs(int... hl) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < hl.length; i += 2) for (int k = 0; k < hl[i + 1]; k++) out.add(hl[i]);
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** step-2 review low 1: a change at one end never rewrites cells within REACH of an unloaded far end - both ends. */
    static void cutEnds() {
        int[] base = runs(0, 3, 1, 8, 2, 15, 1, 8, 0, 6);
        for (int side = 0; side < 2; side++) {
            int[] h = base.clone();
            if (side == 1) for (int i = 0; i < h.length / 2; i++) { int t = h[i]; h[i] = h[h.length - 1 - i]; h[h.length - 1 - i] = t; }
            int[] whole = RampShape.shape(h);
            int peak = side == 0 ? 11 : h.length - 1 - 11;
            ServerLevel l = world();
            Direction.Axis a = Direction.Axis.X;
            l.loaded = side == 0 ? p -> p.getX() - 100 <= 33 : p -> p.getX() - 100 >= 6;
            for (int i = 0; i < h.length; i++) l.blocks.put(at(a, 100 + i, 64 + h[i]), SlideRailBlock.RAIL.state(a).setValue(SlideRailBlock.SLOPE, whole[i]));
            int newAt = side == 0 ? -1 : h.length;
            l.setBlock(at(a, 100 + newAt, 64 + h[side == 0 ? 0 : h.length - 1]), SlideRailBlock.RAIL.state(a), Block.UPDATE_ALL);
            boolean same = true;
            for (int i = 0; i < h.length; i++) same &= l.get(at(a, 100 + i, 64 + h[i])).getValue(SlideRailBlock.SLOPE) == whole[i];
            ok(RampShape.w(whole[peak]) == 7 && same, "3.3 " + (side == 0 ? "high" : "low") + " end unloaded 22 from the peak: a rail added at the far end rewrites nothing"
               + " (peak w=" + RampShape.w(l.get(at(a, 100 + peak, 64 + h[peak])).getValue(SlideRailBlock.SLOPE)) + ")");
        }
    }
}
"""

STATES = r"""
package com.yourname.radaraddon.transition.rail;
public class StateTable { public static void main(String[] a) { for (int s = 0; s <= RampShape.MAX_STATE; s++) System.out.println(s + " " + RampShape.w(s) + " " + RampShape.j(s) + " " + RampShape.dir(s)); } }
"""

SHAPER_MUTATIONS = [
    ("transition/rail/RampShaper.java", [("RampWindow.writes(heights, trigger, endBack[0] != 1, endFwd[0] != 1)", "RampWindow.writes(heights, trigger, endFwd[0] != 1, endBack[0] != 1)")],
     "shaper: cut ends swapped"),
    ("transition/rail/RampShaper.java", [("int trigger = line.size() - before;", "int trigger = before - 1;")], "shaper: trigger index counted from the wrong end"),
    ("transition/rail/RampShaper.java", [("isLiveMinecraftLevel(sl) && !isMoving\n", "isLiveMinecraftLevel(sl)\n")], "guard 2: isMoving ignored"),
    ("transition/rail/RampShaper.java", [("				&& !VsPhysics.isShipyardBlock(level, pos);", "				;"),
                                         ("|| VsPhysics.isShipyardBlock(level, pos)) {\n			return;", ") {\n			return;")], "guard 2: shipyard rails shaped"),
    ("transition/rail/RampShaper.java", [("&& VS2ReflectionHelper.isLiveMinecraftLevel(sl)", "")], "guard 1: dead (fake) level shaped"),
    ("transition/rail/RampShaper.java", [("		return a.getBlock() == b.getBlock() && a.getBlock() instanceof SlideRailBlock", "		return false && a.getBlock() instanceof SlideRailBlock")],
     "guard 3: same rail re-shapes"),
    ("transition/rail/RampShaper.java", [("Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);", "Block.UPDATE_ALL);")], "shaper writes with neighbour updates"),
    ("transition/rail/RampShaper.java", [("new Direction[] {fwd, fwd.getOpposite()}", "new Direction[] {fwd}")], "removal re-shapes one side only"),
    ("transition/rail/RampShaper.java", [("			for (int dy : new int[] {0, 1, -1}) {\n				reshapeIfRail(level, pos.relative(d).above(dy), axis);",
                                          "			for (int dy : new int[] {0}) {\n				reshapeIfRail(level, pos.relative(d).above(dy), axis);")], "neighbour columns: one up / down ignored"),
    ("transition/rail/RailPathScan.java", [("			if (!at.equals(back)) {", "			if (false) {")], "walk links one-way (step-2 review M1)"),
    ("transition/rail/RampShaper.java", [("		for (int dy : new int[] {1, -1, -2}) {", "		for (int dy : new int[] {}) {")], "own column's stacked rails not re-shaped (step-2 review M1)"),
    ("transition/rail/RailPathScan.java", [("				realEnd[0] = 1;                  // a one-way link", "				realEnd[0] = 2;                  // a one-way link")],
     "a one-way link taken for an unloaded end (step-2 recheck low 2)"),
    ("transition/rail/RampShaper.java", [("			reshapeAround((ServerLevel) level, pos);\n			reshapeNear(", "			reshapeAround((ServerLevel) level, pos);\n			if (false) reshapeNear(")],
     "placement re-shapes only its own line (step-2 review M1)"),
    ("transition/rail/RampWindow.java", [("boolean clearLow = !cutLow || i >= RampShape.REACH;", "boolean clearLow = true;")], "no guard at a cut low end (step-2 review low 1)"),
    ("transition/rail/RampWindow.java", [("!cutLow || i >= RampShape.REACH;", "!cutLow || i >= RampShape.REACH - 1;"),
                                         ("!cutHigh || n - 1 - i >= RampShape.REACH;", "!cutHigh || n - 1 - i >= RampShape.REACH - 1;")], "cut-end guard 22 (step-2 review low 1)"),
    ("transition/rail/RampShaper.java", [("RampWindow.writes(heights, trigger, endBack[0] != 1, endFwd[0] != 1)", "RampWindow.writes(heights, trigger, endBack[0] == 0, endFwd[0] == 0)")],
     "shaper: an unloaded end taken for the line's real end (step-2 review low 1)"),
    ("transition/rail/CarriageMotion.java", [("double[] ab = leads.along(k, path.axis);", "double[] ab = leads.along(0, 0);")], "tick spans at k=0 on X (step-2 review low 2)"),
]


def shaper_files(overrides: dict | None = None) -> dict:
    files = {rel: (J / rel).read_text(encoding="utf-8") for rel in SHAPER_SOURCES}
    if overrides:
        files.update({k: v for k, v in overrides.items() if k in files})
    files.update(STUBS)
    files["transition/rail/ShaperHarness.java"] = SHAPER
    return files


def model_check() -> list:
    """Blockstates and models: generator output on disk, each SLOPE mapped to its (w, j) model turned for its axis / dir."""
    errs = []
    g = subprocess.run([sys.executable, str(ROOT / "tools/ai/gen_slide_rail_slopes.py"), "--check"], capture_output=True, text=True)
    if g.returncode != 0:
        errs.append("generator --check: " + g.stdout.strip()[-300:])
    code, text = compile_run({"transition/rail/RampShape.java": (J / "transition/rail/RampShape.java").read_text(encoding="utf-8"),
                              "transition/rail/StateTable.java": STATES}, "com.yourname.radaraddon.transition.rail.StateTable", "states")
    if code != 0:
        return errs + ["state table: " + text[-300:]]
    table = {}
    for line in text.splitlines():
        p = line.split()
        if len(p) == 4 and p[0].isdigit():
            table[int(p[0])] = (int(p[1]), int(p[2]), int(p[3]))
    assets = ROOT / "src/main/resources/assets/radaraddon"
    rot = {("z", 1): 0, ("z", -1): 180, ("x", 1): 270, ("x", -1): 90}
    for rail, folder in (("slide_rail", "slide_rail_slope"), ("slide_rail_drive", "slide_rail_drive_slope")):
        bs = json.loads((assets / f"blockstates/{rail}.json").read_text(encoding="utf-8"))
        seen = set()
        for part in bs["multipart"]:
            wh, ap = part["when"], part["apply"]
            s = int(wh.get("slope", "-1"))
            model = ap["model"].split(":", 1)[1]
            if not (assets / "models" / (model + ".json")).exists():
                errs.append(f"{rail}: missing model {model}")
            if s < 0:
                errs.append(f"{rail}: part without slope {wh}")
                continue
            w, j, d = table[s]
            y = ap.get("y", 0)
            buffer = wh.get("end_stop") == "true"
            if s == 0:
                want = ("radaraddon:block/slide_rail_buffer" if buffer else f"radaraddon:block/{rail}", 90 if wh["axis"] == "x" else 0)
            else:
                want = (f"radaraddon:block/slide_rail_slope/buffer_w{w}_j{j}" if buffer else f"radaraddon:block/{folder}/w{w}_j{j}", rot[(wh["axis"], d)])
            if (ap["model"], y) != want:
                errs.append(f"{rail} slope {s} axis {wh['axis']} buffer {buffer}: {ap['model']} y{y}, want {want}")
            seen.add((s, wh["axis"], buffer))
        if len(seen) != (RAMP_STATES + 1) * 2 * 2:
            errs.append(f"{rail}: {len(seen)} (slope, axis, buffer) parts, want {(RAMP_STATES + 1) * 4}")
        for w in range(1, 9):
            for j in range(w):
                m = json.loads((assets / f"models/block/{folder}/w{w}_j{j}.json").read_text(encoding="utf-8"))
                obj = m["model"].split(":", 1)[1]
                if m.get("loader") != "forge:obj" or not (assets / obj).exists():
                    errs.append(f"{folder}/w{w}_j{j}: loader / obj {obj}")
    return errs


RAMP_STATES = 72


def compile_run(files: dict, main: str, label: str) -> tuple[int, str]:
    """files: relative path under com/yourname/radaraddon -> text."""
    tmp = Path(tempfile.mkdtemp(prefix="cvbg_rail2_"))
    try:
        paths = []
        for rel, text in files.items():
            dst = (tmp / "src" / rel[1:]) if rel.startswith("@") else (tmp / "src/com/yourname/radaraddon" / rel)
            dst.parent.mkdir(parents=True, exist_ok=True)
            dst.write_text(text, encoding="utf-8")
            paths.append(str(dst))
        out = tmp / "out"
        c = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(out)] + paths, capture_output=True, text=True)
        if c.returncode != 0:
            return 2, "COMPILE " + label + "\n" + c.stdout + c.stderr
        r = subprocess.run(["java", "-cp", str(out), main], capture_output=True, text=True, timeout=900)
        return r.returncode, r.stdout + r.stderr
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def production_files(overrides: dict | None = None) -> dict:
    files = {rel: (J / rel).read_text(encoding="utf-8") for rel in SOURCES}
    if overrides:
        files.update(overrides)
    files["transition/rail/Rail2Motion.java"] = MOTION.replace("/*POSE*/", NEW_POSE)
    files["transition/rail/Rail2Harness.java"] = HARNESS
    return files


def main() -> int:
    code, text = compile_run(production_files(), "com.yourname.radaraddon.transition.rail.Rail2Harness", "production")
    print("\n".join(l for l in text.splitlines() if not l.startswith("Picked up")).strip())
    if code != 0:
        print("PRODUCTION FAILED")
        return 1
    # item 6 on the RAIL-1 code at the merge-base: must fail
    old = {}
    for rel in OLD_SOURCES:
        g = subprocess.run(["git", "-C", str(ROOT), "show", f"{BASE}:src/main/java/com/yourname/radaraddon/{rel}"], capture_output=True, text=True)
        if g.returncode != 0:
            print("OLD SOURCE MISSING", rel)
            return 1
        old[rel] = g.stdout
    old["transition/rail/Rail2Motion.java"] = MOTION.replace("/*POSE*/", OLD_POSE)
    ocode, otext = compile_run(old, "com.yourname.radaraddon.transition.rail.Rail2Motion", "old")
    ofails = [l for l in otext.splitlines() if l.startswith("FAIL")]
    res = [l for l in otext.splitlines() if l.startswith("RESULT")]
    if ocode == 2 or not ofails:
        print("OLD-CODE RUN DID NOT FAIL" + (" (did not compile)\n" + otext if ocode == 2 else ""))
        return 1
    print(f"OLD-CODE ({BASE}) item 6: {res[0] if res else ''}; {len(ofails)} failing, e.g.")
    for l in ofails[:6]:
        print("  " + l[:200])
    scode, stext = compile_run(shaper_files(), "com.yourname.radaraddon.transition.rail.ShaperHarness", "shaper")
    print("\n".join(l for l in stext.splitlines() if not l.startswith("Picked up")).strip())
    if scode != 0:
        print("SHAPER FAILED")
        return 1
    merrs = model_check()
    for e in merrs[:20]:
        print("MODEL", e)
    print(f"MODELS {'ok' if not merrs else str(len(merrs)) + ' problems'}: generator output current, every SLOPE on its (w, j) model and turn")
    if merrs:
        return 1
    if "--no-mutate" in sys.argv:
        return 0
    caught = 0
    for rel, edits, name in MUTATIONS + SHAPER_MUTATIONS:
        src = (J / rel).read_text(encoding="utf-8")
        mutated = src
        missing = False
        for o, n in edits:
            if o not in mutated:
                missing = True
                break
            mutated = mutated.replace(o, n, 1)
        if missing:
            print(f"MUTATION-ANCHOR-MISSING {name} ({rel})")
            return 1
        mcode, mtext = 0, ""
        if rel in SOURCES:
            mcode, mtext = compile_run(production_files({rel: mutated}), "com.yourname.radaraddon.transition.rail.Rail2Harness", name)
        if rel in SHAPER_SOURCES and not (mcode != 0 and any(l.startswith("FAIL") for l in mtext.splitlines())):
            mcode, mtext = compile_run(shaper_files({rel: mutated}), "com.yourname.radaraddon.transition.rail.ShaperHarness", name)
        fails = [l for l in mtext.splitlines() if l.startswith("FAIL")]
        if mcode != 0 and fails:
            caught += 1
            print(f"MUTATION caught: {name} -> {fails[0][:150]}")
        else:
            print(f"MUTATION NOT CAUGHT: {name}" + (" (did not compile)" if "COMPILE" in mtext else ""))
    total = len(MUTATIONS) + len(SHAPER_MUTATIONS)
    print(f"MUTATIONS {caught}/{total} caught")
    return 0 if caught == total else 1


if __name__ == "__main__":
    sys.exit(main())
