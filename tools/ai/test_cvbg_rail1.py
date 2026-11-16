#!/usr/bin/env python3
"""CVBG-RAIL-1 (PL-017 P1, slide rail) step 1: offline checks of the real pure classes through javac - card section 4
items 1-9a. The transaction order is the production TransitionSteps driven through fake ports (a toy world with
failures injected at every step); mutations of the production sources must each be caught (item 8).

Usage: python tools/ai/test_cvbg_rail1.py            (all checks + mutations)
       python tools/ai/test_cvbg_rail1.py --no-mutate
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SOURCES = [
    "transition/TransitionLedger.java",
    "transition/MultiblockNbt.java",
    "transition/ShipFacts.java",
    "transition/ShipEligibility.java",
    "transition/TransitionOutcome.java",
    "transition/InstallPort.java",
    "transition/ReleasePort.java",
    "transition/TransitionSteps.java",
    "transition/WriteOrder.java",
    "transition/rail/RailPath.java",
    "transition/rail/RampShape.java",
    "transition/rail/CarriageDynamics.java",
    "transition/rail/CarriageSweep.java",
    "transition/rail/CarriageMotion.java",
    "transition/rail/ReleaseRetry.java",
    "transition/rail/RailPose.java",
    "transition/rail/RailCarriageFollow.java",
    "transition/rail/RailCarriageState.java",
    "crane/rig/CraneRigMath.java",
    "combat/ShipDamageLedger.java",
    "combat/ShipDamageKind.java",
    "combat/ShipLostReason.java",
    "combat/ShipDamageNote.java",
    "combat/ShipLostNote.java",
    "combat/ShipDamageAttacker.java",
]

HARNESS = r"""
package com.yourname.radaraddon.transition;

import com.yourname.radaraddon.transition.rail.*;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.combat.*;
import java.util.*;

public class Rail1Harness {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL " + m); } }
    static boolean near(double a, double b, double tol) { return Math.abs(a - b) <= tol; }

    public static void main(String[] args) {
        path();
        dynamics();
        sweep();
        eligibility();
        ledger();
        multiblock();
        pose();
        follow();
        state();
        install();
        release();
        badFlow();
        damageLedger();
        motion();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }

    // ---- 14 step 3: CarriageMotion + truncated ends (§3.12) ------------------------------------------------------------
    static CarriageMotion.World open() {
        return new CarriageMotion.World() {
            public boolean blocked(int x, int y, int z) { return false; }
        };
    }

    static CarriageMotion.Result run(RailPath p, int[][] cells, double u, double v, double m, int drives, double vt,
                                     CarriageMotion.World w, int ticks, List<CarriageMotion.Event> events) {
        CarriageMotion.Result r = new CarriageMotion.Result(u, v, CarriageMotion.Event.NONE, 0);
        for (int i = 0; i < ticks; i++) {
            r = CarriageMotion.tick(p, 0, cells, r.u(), r.v(), m, drives, vt, 0, w);
            events.add(r.event());
            if (r.event() == CarriageMotion.Event.RELEASE) break;
        }
        return r;
    }

    static void motion() {
        // truncated ends stop, never release; flags survive encode / decode
        RailPath tr = new RailPath(0, 5, 100, new int[] {64,64,64,64,64,64,64,64,64,64}, new boolean[10], false, false, true, true);
        ok(tr.endAt(110.6) == RailPath.End.STOP && tr.endAt(99.4) == RailPath.End.STOP && tr.clampToStops(111) == 110.0
           && tr.clampToStops(99) == 100.0 && RailPath.decode(tr.encode()).equals(tr) && RailPath.decode(tr.encode()).truncatedEnd,
           "14. truncated ends: STOP at the last known edge, flags round trip");
        for (int k = 0; k < 4; k++) {
            for (int axis : new int[] {0, 2}) {
                int[] d = CarriageMotion.localDir(k, axis, 1);
                double[] w = CraneRigMath.rotate(RailPose.yaw(k), d[0], d[1], d[2]);
                ok(near(w[0], axis == 0 ? 1 : 0, 1e-9) && near(w[2], axis == 2 ? 1 : 0, 1e-9), "14. localDir k=" + k + " axis=" + axis);
            }
        }
        int[][] bar = {{-1, 0, 0}, {0, 0, 0}, {1, 0, 0}};
        double[] ex = CarriageMotion.extents(bar, 0, 0);
        ok(near(ex[0], -1.5, 1e-9) && near(ex[1], 1.5, 1e-9) && near(ex[2], -0.5, 1e-9) && near(ex[3], 0.5, 1e-9),
           "14. extents of a 3-long bar along X");
        double[] ex1 = CarriageMotion.extents(bar, 1, 0);
        ok(near(ex1[0], -0.5, 1e-9) && near(ex1[1], 0.5, 1e-9) && near(ex1[2], -1.5, 1e-9), "14. extents turned a quarter: across");

        // 1:4 slope (one block up every 4), free, from rest mid-slope: slides down (-u), no event
        int[] hs = new int[24];
        for (int i = 0; i < 24; i++) hs[i] = 64 + i / 4;
        RailPath slope = new RailPath(0, 5, 100, hs, new boolean[24], true, true);
        List<CarriageMotion.Event> ev = new ArrayList<>();
        CarriageMotion.Result r = run(slope, bar, 112.0, 0.0, 20000, 0, 0, open(), 20, ev);
        ok(r.u() < 112.0 && r.v() < -0.5 && !ev.contains(CarriageMotion.Event.HIT), "14. free on 1:4: slides down (" + r.u() + ", " + r.v() + ")");

        // the path's own rails never block, even when the world says every rail block is solid
        RailPath flat = new RailPath(0, 5, 100, new int[] {64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64,64}, new boolean[20], false, false);
        // at a step the rail top line runs up to half a block below the upper rail: the faces dip into it (gate-1 M3)
        CarriageMotion.World railsSolid = new CarriageMotion.World() {
            public boolean blocked(int x, int y, int z) { return z == 5 && x >= 100 && x < 124 && y == hs[x - 100]; }
        };
        ev.clear();
        r = run(slope, bar, 103.0, 0.0, 20000, 1, 2.0, railsSolid, 80, ev);
        ok(r.u() > 108.0 && !ev.contains(CarriageMotion.Event.HIT), "14. own rails are not obstacles: drives up the 1:4 steps (" + r.u() + ")");

        // wall at x = 112 (y 65, z 5): fast hit -> stops at contact, bounces at 0.2
        CarriageMotion.World wall = new CarriageMotion.World() {
            public boolean blocked(int x, int y, int z) { return x == 112 && y == 65 && z == 5; }
        };
        ev.clear();
        r = run(flat, bar, 105.0, 3.0, 20000, 0, 0, wall, 60, ev);
        ok(ev.contains(CarriageMotion.Event.HIT) && r.u() + 1.5 <= 112.0 + 1e-6 && r.u() > 109.0, "14. wall: stops at contact (" + r.u() + ")");
        CarriageMotion.Result hit = null;
        double u = 105.0, v = 3.0;
        for (int i = 0; i < 60 && hit == null; i++) {
            CarriageMotion.Result t = CarriageMotion.tick(flat, 0, bar, u, v, 20000, 0, 0, 0, wall);
            if (t.event() == CarriageMotion.Event.HIT) hit = t;
            u = t.u(); v = t.v();
        }
        ok(hit != null && hit.v() < 0 && near(hit.v(), -0.2 * hit.impact(), 1e-9), "14. wall: fast impact bounces at 0.2 (" + (hit == null ? null : hit.v()) + ")");

        // open end releases; buffer stops with an impact; truncated end stops
        ev.clear();
        r = run(flat, bar, 117.0, 3.0, 20000, 0, 0, open(), 40, ev);
        ok(r.event() == CarriageMotion.Event.RELEASE && r.u() > 120.5, "14. open end: RELEASE past the margin (" + r.u() + ")");
        RailPath buffered = new RailPath(0, 5, 100, new int[20], new boolean[20], false, true);
        int[] h20 = new int[20]; java.util.Arrays.fill(h20, 64);
        buffered = new RailPath(0, 5, 100, h20, new boolean[20], false, true);
        CarriageMotion.Result st = null; u = 117.0; v = 3.0;
        for (int i = 0; i < 40 && st == null; i++) {
            CarriageMotion.Result t = CarriageMotion.tick(buffered, 0, bar, u, v, 20000, 0, 0, 0, open());
            if (t.event() == CarriageMotion.Event.STOP) st = t;
            u = t.u(); v = t.v();
        }
        ok(st != null && near(st.u(), 120.5, 1e-9) && st.v() < 0 && near(st.v(), -0.2 * st.impact(), 1e-9),
           "14. buffer: STOP at the margin with a bounce (" + (st == null ? null : st.u() + "," + st.v()) + ")");
        RailPath cut = new RailPath(0, 5, 100, h20, new boolean[20], false, false, false, true);
        ev.clear();
        r = run(cut, bar, 117.0, 3.0, 20000, 0, 0, open(), 60, ev);
        ok(!ev.contains(CarriageMotion.Event.RELEASE) && ev.contains(CarriageMotion.Event.STOP) && r.u() <= 120.0 + 1e-9,
           "14. truncated end: stops at the last known edge, never releases (" + r.u() + ")");

        // design check H1: a drive holding the carriage against an open end tries the release once per cooldown
        // (refused) or once at all (rolled back); meanwhile the end holds like a buffer
        for (TransitionOutcome.Status fail : new TransitionOutcome.Status[] {TransitionOutcome.Status.REFUSED, TransitionOutcome.Status.ROLLED_BACK}) {
            ReleaseRetry retry = new ReleaseRetry();
            int tries = 0;
            double uu = 118.0, vv = 2.0;
            boolean heldInside = true;
            for (long t = 0; t < 300; t++) {
                CarriageMotion.Result x = CarriageMotion.tick(flat, 0, bar, uu, vv, 20000, 1, 4.0, 0, open());
                if (x.event() == CarriageMotion.Event.RELEASE) {
                    if (retry.mayAutoTry(t)) {
                        tries++;
                        retry.failed(t, fail);
                    }
                    x = CarriageMotion.holdAtEnd(flat, x);
                }
                heldInside &= x.u() <= flat.uMax() + RailPath.END_MARGIN + 1e-9;
                uu = x.u(); vv = x.v();
            }
            int want = fail == TransitionOutcome.Status.REFUSED ? 2 : 1;
            ok(tries == want && heldInside, "14. driven into an open end, release fails " + fail + ": tried " + tries + " times in 300 ticks (want " + want + "), held at the margin");
        }
        ok(CarriageMotion.meeting(0, 3, 1.0, 3.0005, 6, 0.0, 1e-3) && !CarriageMotion.meeting(0, 3, 0.0, 3.0005, 6, 1.0, 1e-3)
           && CarriageMotion.meeting(10, 13, 0.0, 6, 9.9995, 1.0, 1e-3) && !CarriageMotion.meeting(0, 3, 1.0, 3.5, 6, 0.0, 1e-3),
           "14. meeting: touching and closing in (ahead / behind), not when separating or apart");

        // gate-3 H1: held against a wall by a drive, a tick costs at most 3 x 5 x leading-cell queries (no bisection)
        {
            int[] q = {0};
            CarriageMotion.World countingWall = (x, y, z) -> { q[0]++; return x == 112 && y == 65 && z == 5; };
            CarriageMotion.Leads leads = new CarriageMotion.Leads(bar);
            double uu = 105.0, vv = 0.0;
            for (int i = 0; i < 80; i++) {
                CarriageMotion.Result x = CarriageMotion.tick(flat, 0, leads, uu, vv, 20000, 1, 4.0, 0, countingWall);
                uu = x.u(); vv = x.v();
            }
            int lead = CarriageSweep.leading(bar, CarriageMotion.localDir(0, 0, 1)).length;
            int worst = 0;
            for (int i = 0; i < 20; i++) {
                q[0] = 0;
                CarriageMotion.Result x = CarriageMotion.tick(flat, 0, leads, uu, vv, 20000, 1, 4.0, 0, countingWall);
                uu = x.u(); vv = x.v();
                worst = Math.max(worst, q[0]);
            }
            ok(uu + 1.5 <= 112.0 + 1e-6 && uu > 110.4 && worst <= 3 * 5 * lead,
               "14. driven against a wall: " + worst + " world queries per tick (limit " + (3 * 5 * lead) + "), stays at contact (gate-3 H1)");
        }

        // gate-3 M1: two carriages on one line meet - one inelastic collision, either entity order, never overlapping
        for (boolean smallFirst : new boolean[] {true, false}) {
            CarriageMotion.Body a = new CarriageMotion.Body(1, 103.0, 5.0, 10000, -1.5, 1.5);
            CarriageMotion.Body b = new CarriageMotion.Body(2, 112.0, 0.0, 10000, -1.5, 1.5);
            RailPath long40 = new RailPath(0, 5, 100, new int[40], new boolean[40], true, true);
            int[] h40 = new int[40]; java.util.Arrays.fill(h40, 64);
            long40 = new RailPath(0, 5, 100, h40, new boolean[40], true, true);
            boolean apart = true;
            double maxB = 0.0;
            for (int t = 0; t < 40; t++) {
                for (CarriageMotion.Body me : smallFirst ? List.of(a, b) : List.of(b, a)) {
                    CarriageMotion.Body other = me == a ? b : a;
                    other.hit = false;
                    CarriageMotion.Result x = CarriageMotion.lineTick(long40, 0, new CarriageMotion.Leads(bar), me, List.of(other), 0, 0, 0, open());
                    me.u = x.u(); me.v = x.v();
                }
                apart &= a.u + 1.5 <= b.u - 1.5 + 1e-6;
                maxB = Math.max(maxB, b.v);
            }
            ok(apart && maxB > 2.7 && maxB < 3.05 && a.v < b.v && a.v > 1.5,
               "14. same line, 10 t at 5 m/s meets 10 t at rest (" + (smallFirst ? "small id first" : "large id first")
               + "): pushed off at ~3 m/s, the other ~2 m/s, never overlapping (a " + a.v + ", b max " + maxB + ") (gate-3 M1)");
        }

        // gate-3 recheck M3: a line cut by an unloaded chunk may hide its brake - at rest, no start by gravity; a push moves it
        {
            RailPath unl = new RailPath(0, 5, 100, hs, new boolean[24], false, false, false, true, false, true);
            ok(RailPath.decode(unl.encode()).equals(unl) && RailPath.decode(unl.encode()).unloadedEnd && unl.truncatedEnd && !unl.unloadedStart,
               "14. unloaded-end flag: implies truncated, round trips");
            double uu = 112.0, vv = 0.0;
            for (int i = 0; i < 40; i++) {
                CarriageMotion.Result x = CarriageMotion.tick(unl, 0, bar, uu, vv, 20000, 0, 0, 0, open());
                uu = x.u(); vv = x.v();
            }
            CarriageMotion.Result pushed = CarriageMotion.tick(unl, 0, bar, 112.0, 0.0, 300, 0, 0, 5000, open());
            ok(uu == 112.0 && vv == 0.0 && pushed.u() != 112.0,
               "14. at rest on a 1:4 line cut by an unloaded chunk: stays (" + uu + "); a push still moves it (gate-3 M3)");
        }

        // gate-3 round 3 M3: the brake's chunk unloads; the path learns it only at the next re-scan (0/1/5/19 ticks later)
        for (int d : new int[] {0, 1, 5, 19}) {
            boolean[] drv = new boolean[24]; drv[2] = true;
            RailPath oldPath = new RailPath(0, 5, 100, hs, drv, false, false);
            int[] hsCut = java.util.Arrays.copyOfRange(hs, 3, 24);
            RailPath newPath = new RailPath(0, 5, 103, hsCut, new boolean[21], false, false, true, false, true, false);
            CarriageMotion.Leads leads = new CarriageMotion.Leads(bar);
            RailPath cur = oldPath;
            double uu = 112.0, vv = 0.0;
            boolean still = true;
            for (int t = 0; t < 120; t++) {
                final int tt = t;
                if (t == 20 + d) cur = newPath;
                final RailPath pp = cur;
                CarriageMotion.DriveRead dr = CarriageMotion.readDrives(cur, new CarriageMotion.DriveProbe() {
                    public CarriageMotion.DriveState state(int node) {
                        return tt < 20 ? CarriageMotion.DriveState.SHAFT : CarriageMotion.DriveState.UNKNOWN;
                    }
                    public float rpm(int node) { return 0.0F; }
                });
                CarriageMotion.Result x = CarriageMotion.tick(cur, 0, leads, uu, vv, 20000, dr, 0, open());
                uu = x.u(); vv = x.v();
                still &= uu == 112.0 && vv == 0.0;
            }
            ok(still, "14. brake chunk unloads, re-scan " + d + " ticks later: the carriage at rest never starts (" + uu + ") (gate-3 round 3 M3)");
        }
        {
            boolean[] drv = new boolean[24]; drv[1] = true; drv[5] = true; drv[9] = true;
            RailPath three = new RailPath(0, 5, 100, hs, drv, false, false);
            CarriageMotion.DriveRead dr = CarriageMotion.readDrives(three, new CarriageMotion.DriveProbe() {
                public CarriageMotion.DriveState state(int node) {
                    return node == 9 ? CarriageMotion.DriveState.NONE : CarriageMotion.DriveState.SHAFT;
                }
                public float rpm(int node) { return node == 1 ? 64.0F : -128.0F; }
            });
            ok(dr.drives() == 2 && !dr.unknown() && near(dr.vTarget(), CarriageDynamics.driveSpeed(-128), 1e-9),
               "14. readDrives: shafted blocks counted, larger |RPM| wins, plain drive block ignored");
        }

        // gate-3 recheck M1: 5 m/s catches a carriage still moving at 1 m/s - settled the same way whichever id is smaller
        for (boolean backSmall : new boolean[] {true, false}) {
            int[] h60 = new int[60]; java.util.Arrays.fill(h60, 64);
            RailPath long60 = new RailPath(0, 5, 100, h60, new boolean[60], true, true);
            CarriageMotion.Body back = new CarriageMotion.Body(backSmall ? 1 : 2, 103.0, 5.0, 10000, -1.5, 1.5);
            CarriageMotion.Body front = new CarriageMotion.Body(backSmall ? 2 : 1, 110.0, 1.0, 10000, -1.5, 1.5);
            boolean apart = true;
            double frontMax = 0.0;
            for (int t = 0; t < 60; t++) {
                for (CarriageMotion.Body me : List.of(back, front)) {
                    CarriageMotion.Body other = me == back ? front : back;
                    other.hit = false;
                    CarriageMotion.Result x = CarriageMotion.lineTick(long60, 0, new CarriageMotion.Leads(bar), me, List.of(other), 0, 0, 0, open());
                    me.u = x.u(); me.v = x.v();
                }
                apart &= back.u + 1.5 <= front.u - 1.5 + 1e-6;
                frontMax = Math.max(frontMax, front.v);
            }
            ok(apart && frontMax > 2.5 && back.v < front.v,
               "14. 5 m/s catches 1 m/s (" + (backSmall ? "back" : "front") + " has the smaller id): leader pushed to " + frontMax + " (gate-3 M1)");
        }

        // drive on the flat reaches the target speed
        ev.clear();
        r = run(flat, bar, 103.0, 0.0, 20000, 1, 2.0, open(), 60, ev);   // tau 0.5 s: 3 s = 6 tau
        ok(near(r.v(), 2.0, 0.05), "14. one drive block: flat, 2 m/s target reached (" + r.v() + ")");
    }

    // ---- 1 RailPath ---------------------------------------------------------------------------------------------------
    static RailPath line(int... h) { return new RailPath(0, 5, 100, h, new boolean[h.length], false, false); }

    static void path() {
        RailPath flat = line(0,0,0,0,0,0,0,0,0,0);
        boolean allFlat = true;
        for (double u = 100; u <= 110; u += 0.1) allFlat &= flat.slope(u) == 0.0 && flat.top(u) == 1.0;
        ok(allFlat, "1. flat 10 nodes: slope 0, top 1");
        RailPath st = line(0,0,0,0,1,1,1,1,2,2,2,2);
        // RAIL-2 card §4-10: the three rail-top assertions rewritten for the per-cell wedge line (cells 4..11 one 1:4 ramp)
        ok(near(st.rawSlope(104.0), 0.25, 1e-9) && near(st.slope(105.0), 0.25, 1e-9) && near(st.slope(107.9), 0.25, 1e-9),
           "1. 1:4 staircase: wedge slope 0.25 (" + st.slope(105.0) + ")");
        ok(near(st.top(104.0), 1.0, 1e-9) && near(st.top(106.0), 1.5, 1e-9) && near(st.top(110.0), 2.5, 1e-9) && near(st.top(102.0), 1.0, 1e-9),
           "1. staircase top runs straight along the wedges");
        ok(near(st.slope(104.0), 0.125, 1e-9) && near(st.slope(103.75), 0.0625, 1e-9) && st.slope(103.4) == 0.0,
           "1. pitch blends linearly within 0.5 of a slope change (" + st.slope(104.0) + ")");
        ok(st.isRailBlock(104, 1, 5) && !st.isRailBlock(104, 0, 5) && !st.isRailBlock(104, 1, 6) && !st.isRailBlock(112, 2, 5),
           "1. isRailBlock: own rails only");
        boolean threw = false;
        try { line(0, 2); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw && RailPath.validPrefix(new int[] {0,0,1,3,3}) == 3, "1. a 2-block step breaks the line");
        int[] big = new int[300];
        ok(RailPath.validPrefix(big) == RailPath.MAX_NODES, "1. more than 256 nodes: cut to 256");
        ok(st.uMin() == 100.0 && st.uMax() == 112.0, "1. outer edges");
        ok(st.endAt(99.4) == RailPath.End.RELEASE && st.endAt(99.6) == RailPath.End.NONE && st.endAt(112.6) == RailPath.End.RELEASE,
           "1. end margin 0.5");
        RailPath stops = new RailPath(2, -3, -7, new int[] {4,4,5}, new boolean[] {false,true,false}, true, false);
        ok(RailPath.decode(stops.encode()).equals(stops) && stops.endAt(-7.6) == RailPath.End.STOP && stops.driveCount() == 1
           && RailPath.decode(stops.encode()).isDrive(1), "1. encode round trip (axis Z, stops, drives)");
        {
            long[] enc = stops.encode();
            long[] huge = enc.clone(); huge[4] = 1L << 40;
            long[] bigN = enc.clone(); bigN[4] = 300;
            long[] zeroN = enc.clone(); zeroN[4] = 0;
            long[] cut = java.util.Arrays.copyOf(enc, enc.length - 1);
            long[] longer = java.util.Arrays.copyOf(enc, enc.length + 1);
            long[] badAxis = enc.clone(); badAxis[0] = 1;
            long[] badStep = enc.clone(); badStep[5] = 100;
            boolean refused;
            try {
                refused = RailPath.decode(huge) == null && RailPath.decode(bigN) == null && RailPath.decode(zeroN) == null
                    && RailPath.decode(cut) == null && RailPath.decode(longer) == null && RailPath.decode(badAxis) == null
                    && RailPath.decode(badStep) == null && RailPath.decode(new long[3]) == null && RailPath.decode(null) == null;
            } catch (RuntimeException | OutOfMemoryError e) {
                refused = false;
            }
            ok(refused, "1. decode refuses bad data (node count, length, axis, step) before allocating (gate-2 review)");
        }
        double[] p = stops.point(-6.5);
        ok(near(p[0], -2.5, 1e-12) && near(p[2], -6.5, 1e-12), "1. Z line point");
    }

    // ---- 2 CarriageDynamics -----------------------------------------------------------------------------------------
    static double[] run(double s, double v, double m, double slope, int drives, double vt, double push, int ticks) {
        double[] sc = CarriageDynamics.sinCos(slope);
        for (int i = 0; i < ticks; i++) {
            double[] r = CarriageDynamics.step(s, v, m, sc[0], sc[1], drives, vt, push);
            s = r[0]; v = r[1];
        }
        return new double[] {s, v};
    }

    static void dynamics() {
        double g = CarriageDynamics.G;
        double[] a = run(0, 0, 20000, 0, 0, 0, 0, 600);
        ok(a[0] == 0.0 && a[1] == 0.0, "2a. flat, no force, 600 ticks: s unchanged");
        double[] sc = CarriageDynamics.sinCos(0.25);
        double v0 = -0.011;
        double[] b = CarriageDynamics.step(0, v0, 20000, sc[0], sc[1], 0, 0, 0);
        double acc = (b[1] - v0) / CarriageDynamics.DT;
        double want = -g * (sc[0] - CarriageDynamics.MU_R * sc[1]);
        ok(near(acc, want, 1e-6), "2b. 1:4 free at v=0+: a = g(sin - mu_r cos) (" + acc + " vs " + want + ")");
        double[] term = run(0, 0, 20000, 0.25, 0, 0, 0, 20 * 600);
        double vterm = Math.sqrt(g * (sc[0] - CarriageDynamics.MU_R * sc[1]) / CarriageDynamics.DRAG);
        ok(near(Math.abs(term[1]), vterm, 0.02 * vterm), "2b. long slope terminal speed " + term[1] + " ~ " + vterm);
        double gentle = CarriageDynamics.MU_S * 0.9;
        double[] c = run(0, 0, 20000, gentle, 0, 0, 0, 600);
        ok(c[0] == 0.0 && c[1] == 0.0, "2c. tan < mu_s: stays");
        double vt = CarriageDynamics.driveSpeed(64);
        double[] d = run(0, 0, 50000, 0, 1, vt, 0, 100);
        ok(near(vt, 2.5, 1e-12) && near(d[1], 2.5, 0.025), "2d. 64 RPM flat: 2.5 m/s within 5 s (" + d[1] + ")");
        double[] d2 = run(0, 0, 50000, 0.25, 1, vt, 0, 100);
        ok(near(d2[1], 2.5, 0.025), "2d. 64 RPM up 1:4, 50 t, one drive: 2.5 m/s (" + d2[1] + ")");
        double[] e = run(3, 0, 80000, 0.25, 1, 0, 0, 600);
        ok(e[0] == 3.0 && e[1] == 0.0, "2e. 0 RPM brake on 1:4, 80 t: locked (" + e[0] + ")");
        double[] e2 = run(3, 0, 90000, 0.25, 1, 0, 0, 200);
        ok(e2[0] < 3.0 - 0.1 && e2[1] < 0, "2e. 0 RPM brake on 1:4, 90 t: slides back (" + e2[0] + ")");
        double[] e3 = run(3, 0, 86000, 0.25, 1, 0, 0, 600);
        ok(e3[0] == 3.0 && e3[1] == 0.0, "2e. 86 t: gravity over one drive's force, locked by drive + static friction");
        double[] z = {0, 1.0};
        boolean neverNeg = true;
        for (int i = 0; i < 2000; i++) { z = CarriageDynamics.step(z[0], z[1], 20000, 0, 1, 0, 0, 0); neverNeg &= z[1] >= 0.0; }
        ok(neverNeg && z[1] == 0.0, "2. flat, free from 1 m/s: rolls to exactly 0, never negative");
        // uphill on a slope static friction can hold (tan < mu_s) and slow enough that one tick of gravity + rolling
        // passes zero: the step ends at exactly 0, never a backward speed
        double[] scz = CarriageDynamics.sinCos(0.0115);
        double[] up = CarriageDynamics.step(0, 0.0105, 20000, scz[0], scz[1], 0, 0, 0);
        ok(up[1] == 0.0, "2. stopping uphill on a holdable slope ends at exactly 0, not backwards (" + up[1] + ")");
        ok(CarriageDynamics.driveSpeed(300) == 8.0 && CarriageDynamics.driveSpeed(-300) == -8.0, "2. drive speed capped at 8 m/s");
        double push = CarriageDynamics.pushForce(0.6);
        double[] f = run(0, 0, 1000, 0, 0, 0, push, 20);
        double[] f2 = run(0, 0, 100000, 0, 0, 0, push, 20);
        ok(push == 1000.0 && f[0] > 0 && f2[0] == 0.0, "2f. 1000 N pushes 1 t, not 100 t");
        ok(CarriageDynamics.impact(5) == -1.0 && CarriageDynamics.impact(0.5) == 0.0, "2g. wall impact");
        double[] col = CarriageDynamics.collide(10000, 5, 10000, 0);
        ok(near(col[0] * 10000 + col[1] * 10000, 50000, 1e-6) && near(col[0] - col[1], -0.2 * 5, 1e-9),
           "2g. two carriages: momentum kept, relative speed -0.2x (" + col[0] + "," + col[1] + ")");
        RailPath end = new RailPath(0, 0, 0, new int[] {0,0,0}, new boolean[3], false, true);
        ok(end.endAt(3.6) == RailPath.End.STOP && end.endAt(-0.6) == RailPath.End.RELEASE && end.clampToStops(4.0) == 3.5,
           "2h. end: release past the open end, stop at the buffer end");
    }

    // ---- 3 CarriageSweep --------------------------------------------------------------------------------------------
    static void sweep() {
        int[][] L = {{0,0,0},{1,0,0},{2,0,0},{2,1,0}};
        int[][] lead = CarriageSweep.leading(L, new int[] {1,0,0});
        Set<String> got = new HashSet<>();
        for (int[] c : lead) got.add(Arrays.toString(c));
        ok(got.equals(Set.of("[2, 0, 0]", "[2, 1, 0]")), "3. L shape leading +X: " + got);
        int[][] back = CarriageSweep.leading(L, new int[] {-1,0,0});
        Set<String> gb = new HashSet<>();
        for (int[] c : back) gb.add(Arrays.toString(c));
        ok(gb.equals(Set.of("[0, 0, 0]", "[2, 1, 0]")), "3. L shape leading -X: " + gb);
        // flat pose: world = (u + lx + 0.5, 10 + ly + 0.5, lz + 0.5)
        CarriageSweep.Pose flat = (u, lx, ly, lz) -> new double[] {u + lx + 0.5, 10 + ly + 0.5, lz + 0.5};
        CarriageSweep.Solid wall = (x, y, z) -> x >= 20;
        double c = CarriageSweep.contact(16.5, 19.0, lead, new int[] {1,0,0}, flat, wall);
        // face of local x=2 at u: u + 3.0 ; touches the wall at x = 20 -> u = 17.0
        ok(near(c, 17.0, 1e-6), "3. obstacle: stops at contact (" + c + ")");
        double c2 = CarriageSweep.contact(16.0, 16.7, lead, new int[] {1,0,0}, flat, wall);
        ok(c2 == 16.7, "3. obstacle 0.3 beyond the move: no contact");
        // a step: pose rises 1 block per 4 along u
        CarriageSweep.Pose ramp = (u, lx, ly, lz) -> new double[] {u + lx + 0.5, 10 + 0.25 * (u + lx) + ly + 0.5, lz + 0.5};
        Set<List<Integer>> t = CarriageSweep.touched(2.0, new int[][] {{0,0,0}}, new int[] {1,0,0}, ramp);
        boolean upper = false;
        for (List<Integer> b : t) upper |= b.get(1) == 11;
        ok(upper, "3. on a ramp the checked blocks include the layer above: " + t);
        // M3: a one-cell carriage climbs a real 1:4 staircase of slide rails (own rails excluded from the obstacles)
        RailPath stair = new RailPath(0, 0, 100, new int[] {0,0,0,0,1,1,1,1,2,2,2,2,3,3,3,3}, new boolean[16], false, false);
        CarriageSweep.Pose real = (uu, lx, ly, lz) -> {
            double[] q = RailPose.onRail(0, 0, stair.slope(uu));
            double[] e = RailPose.entityOnRail(stair.point(uu), q);
            return RailPose.carriageWorld(e, q, lx, ly, lz);
        };
        CarriageSweep.Solid terrain = (x, y, z) -> z == 0 && x >= 100 && x < 116 && y <= (x - 100) / 4 && !stair.isRailBlock(x, y, z);
        int[][] one = CarriageSweep.leading(new int[][] {{0,0,0}}, new int[] {1,0,0});
        double climbed = CarriageSweep.contact(101.0, 114.0, one, new int[] {1,0,0}, real, terrain);
        ok(climbed == 114.0, "3. real 1:4 staircase: the carriage climbs past every step (" + climbed + ")");
        ok(CarriageSweep.carriageContact(0, 10, -1, 3, 8, 12) == 5.0 && CarriageSweep.carriageContact(0, 3, -1, 3, 8, 12) == 3.0
           && CarriageSweep.carriageContact(20, 10, -1, 3, 8, 12) == 13.0, "3. carriage intervals");
    }

    // ---- 4 ShipEligibility ------------------------------------------------------------------------------------------
    static ShipFacts good() {
        ShipFacts f = new ShipFacts();
        f.shipId = 7; f.name = "boat"; f.blockCount = 40; f.mass = 40000; f.installDistance = 3; f.speed = 0.5;
        f.spinDegPerSec = 2; f.tiltDeg = 4;
        return f;
    }

    static boolean only(ShipFacts f, ShipEligibility.Reason r) {
        List<ShipEligibility.Refusal> l = ShipEligibility.check(f);
        return l.size() == 1 && l.get(0).reason() == r && l.get(0).text().startsWith(r.text);
    }

    static void eligibility() {
        ok(ShipEligibility.check(good()).isEmpty(), "4. a plain ship passes");
        ShipFacts f;
        f = good(); f.selectionValid = false; ok(only(f, ShipEligibility.Reason.SELECTION_STALE), "4. stale selection");
        f = good(); f.targetOnShip = true; ok(only(f, ShipEligibility.Reason.TARGET_ON_SHIP), "4. target on a ship");
        f = good(); f.aiOrSystemName = true; ok(only(f, ShipEligibility.Reason.AI_NAME), "4. ai name");
        f = good(); f.taovAi = true; ok(only(f, ShipEligibility.Reason.TAOV_AI), "4. taov ai");
        f = good(); f.claimed = true; ok(only(f, ShipEligibility.Reason.CLAIMED), "4. claimed");
        f = good(); f.insured = true; ok(only(f, ShipEligibility.Reason.INSURED), "4. insured");
        f = good(); f.staticHeld = true; ok(only(f, ShipEligibility.Reason.STATIC_HOLD), "4. static hold");
        f = good(); f.campaignShell = true; ok(only(f, ShipEligibility.Reason.CAMPAIGN), "4. campaign shell");
        f = good(); f.campaignTank = true; ok(only(f, ShipEligibility.Reason.CAMPAIGN), "4. campaign tank");
        f = good(); f.companions = 1; ok(only(f, ShipEligibility.Reason.COMPANIONS), "4. companions");
        f = good(); f.foreignEntities = 1; ok(only(f, ShipEligibility.Reason.FOREIGN_ENTITIES), "4. foreign entity (seats excluded by the counter)");
        f = good(); for (int i = 0; i < 7; i++) f.offWhitelist.add("mod:b" + i);
        List<ShipEligibility.Refusal> w = ShipEligibility.check(f);
        ok(w.size() == 1 && w.get(0).text().contains("mod:b0") && w.get(0).text().contains("mod:b4") && !w.get(0).text().contains("mod:b5")
           && w.get(0).text().contains("7"), "4. off whitelist lists the first 5: " + w);
        f = good(); f.coordinateRefs.add("create:belt"); ok(only(f, ShipEligibility.Reason.COORDINATE_REFS), "4. coordinate refs");
        f = good(); f.blockCount = 4097; ok(only(f, ShipEligibility.Reason.TOO_MANY_BLOCKS), "4. too many blocks");
        f = good(); f.blockCount = 4096; ok(ShipEligibility.check(f).isEmpty(), "4. 4096 blocks ok");
        f = good(); f.notRoundTrip.add("minecraft:beacon"); ok(only(f, ShipEligibility.Reason.NOT_ROUND_TRIP)
            && ShipEligibility.check(f).get(0).text().contains("minecraft:beacon"), "4. block entity not round-trippable: refused, listed (gate-2 H2)");
        f = good(); f.boxVolume = ShipEligibility.MAX_BOX_VOLUME + 1; ok(only(f, ShipEligibility.Reason.TOO_LARGE), "4. box over 64^3: refused");
        f = good(); f.boxVolume = ShipEligibility.MAX_BOX_VOLUME; ok(ShipEligibility.check(f).isEmpty(), "4. box of 64^3 ok");
        f = good(); f.scaled = true; ok(only(f, ShipEligibility.Reason.SCALED), "4. scaled ship refused");
        f = good(); f.unloadedChunks = 1; ok(only(f, ShipEligibility.Reason.UNLOADED), "4. unloaded chunk");
        f = good(); f.speed = 3.1; ok(only(f, ShipEligibility.Reason.TOO_FAST), "4. too fast");
        f = good(); f.spinDegPerSec = 31; ok(only(f, ShipEligibility.Reason.SPINNING), "4. spinning");
        f = good(); f.tiltDeg = 30.5; ok(only(f, ShipEligibility.Reason.TILTED), "4. tilted");
        f = good(); f.installDistance = 9; ok(only(f, ShipEligibility.Reason.TOO_FAR), "4. 9 blocks away");
        f = good(); f.installDistance = 8; ok(ShipEligibility.check(f).isEmpty(), "4. 8 blocks ok");
        f = good(); f.forbiddenPlace = true; ok(only(f, ShipEligibility.Reason.FORBIDDEN_PLACE), "4. base / industry");
        f = good(); f.mass = Double.NaN; ok(only(f, ShipEligibility.Reason.MASS_UNKNOWN), "4. mass NaN");
        f = good(); f.speed = Double.NaN; ok(only(f, ShipEligibility.Reason.TOO_FAST), "4. NaN speed refused");
        ok(ShipEligibility.whitelisted("minecraft:oak_planks") && ShipEligibility.whitelisted("create:shaft")
           && ShipEligibility.whitelisted("radaraddon:slide_rail") && !ShipEligibility.whitelisted("radaraddon:ship_ai_core")
           && !ShipEligibility.whitelisted("create:belt") && !ShipEligibility.whitelisted("valkyrienskies:ship_helm")
           && !ShipEligibility.whitelisted("create:display_link") && !ShipEligibility.whitelisted("minecraft:fire")
           && !ShipEligibility.whitelisted("minecraft:soul_fire") && !ShipEligibility.whitelisted("minecraft:tnt"),
           "4. whitelist (display link R3; fire, soul fire N1; TNT N3 denied)");
    }

    // ---- 5 TransitionLedger -----------------------------------------------------------------------------------------
    static Map<String, Object> be(String id, int x, Object... kv) {
        Map<String, Object> m = new TreeMap<>();
        m.put("id", id); m.put("x", x); m.put("y", 64); m.put("z", -x);
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static TransitionLedger sample(int shift, int chestItems, String furnaceCook, boolean waterlogged, int glue, Object speed) {
        TransitionLedger l = new TransitionLedger();
        l.block("minecraft:chest[facing=north,type=single,waterlogged=false]");
        l.block("minecraft:oak_slab[type=bottom,waterlogged=" + waterlogged + "]");
        l.block("create:shaft[axis=x]");
        l.blockEntity(be("minecraft:furnace", 3 + shift, "CookTime", furnaceCook));
        l.blockEntity(be("create:shaft", 9 + shift, "Speed", speed, "Network", 123L));
        l.item("minecraft:iron_ingot", chestItems);
        l.glue(glue);
        return l;
    }

    static void ledger() {
        TransitionLedger a = sample(0, 30, "5", false, 2, 32.0f), b = sample(1000, 30, "5", false, 2, 32.0f);
        ok(a.equals(b) && a.diff(b).isEmpty(), "5. shifted coordinates: equal");
        ok(!a.equals(sample(0, 29, "5", false, 2, 32.0f)) && a.diff(sample(0, 29, "5", false, 2, 32.0f)).toString().contains("iron"),
           "5. one item less: differs");
        TransitionLedger c = sample(0, 30, "5", false, 2, 32.0f); c.block("minecraft:stone");
        ok(!a.equals(c), "5. one block more: differs");
        ok(!a.equals(sample(0, 30, "6", false, 2, 32.0f)), "5. furnace NBT one value changed: differs");
        ok(!a.equals(sample(0, 30, "5", false, 1, 32.0f)), "5. one glue box less: differs");
        ok(a.equals(sample(0, 30, "5", false, 2, 0.0f)), "5. kinetic Speed/Network differ: equal");
        {
            // re-review R1 / round 3 N2: pumpkins first, brittle cells (wire, rails, diodes) after every support, stable
            List<String> cells = List.of("wire1", "stone1", "pumpkin", "rail", "stone2", "wire2", "plank");
            List<String> order = WriteOrder.byRank(cells, x -> x.equals("pumpkin") ? 0 : x.startsWith("wire") || x.equals("rail") ? 2 : 1);
            ok(order.equals(List.of("pumpkin", "stone1", "stone2", "plank", "wire1", "rail", "wire2")),
               "5. write order: pumpkin first, non-brittle, brittle last, stable (gate-2 R1/N2) " + order);
        }
        {
            TransitionLedger cap = new TransitionLedger(); cap.blockEntity(be("create:shaft", 9, "Speed", 32.0f, "Network", 123L));
            TransitionLedger fresh = new TransitionLedger(); fresh.blockEntity(be("create:shaft", 9, "NeedsSpeedUpdate", (byte) 1));
            ok(cap.equals(fresh), "5. freshly written kinetic BE (NeedsSpeedUpdate, no Speed/Network) equals the captured one (gate-2 H2)");
        }
        ok(!a.equals(sample(0, 30, "5", true, 2, 32.0f)), "5. WATERLOGGED differs: differs");
        // ③ truth source: a storage BE contributes items only; the caller reads them from the live handler
        TransitionLedger shipSide = new TransitionLedger().block("minecraft:chest[facing=north,type=left,waterlogged=false]")
            .block("minecraft:chest[facing=north,type=right,waterlogged=false]");
        // double chest: each half read as its own 27 slots (10 + 4), never the combined 54 twice
        shipSide.item("minecraft:dirt", 10).item("minecraft:dirt", 4);
        TransitionLedger carriageSide = new TransitionLedger().block("minecraft:chest[facing=north,type=left,waterlogged=false]")
            .block("minecraft:chest[facing=north,type=right,waterlogged=false]");
        carriageSide.item("minecraft:dirt", 14);
        ok(shipSide.equals(carriageSide), "5. double chest halves counted once each");
        TransitionLedger doubled = new TransitionLedger().block("minecraft:chest[facing=north,type=left,waterlogged=false]")
            .block("minecraft:chest[facing=north,type=right,waterlogged=false]").item("minecraft:dirt", 28);
        ok(!doubled.equals(carriageSide), "5. counting the combined handler twice is caught");
    }

    // ---- 5a MultiblockNbt -------------------------------------------------------------------------------------------
    static void multiblock() {
        Map<String, Object> vault = new TreeMap<>();
        vault.put("Controller", MultiblockNbt.pos(-1, 0, 2));
        vault.put("Size", 2);
        Map<String, Object> t = MultiblockNbt.toTarget(vault, 1000, 64, -500);
        ok(Arrays.equals(MultiblockNbt.readPos(t.get("Controller")), new int[] {999, 64, -498}) && t.get("Size").equals(2)
           && Arrays.equals(MultiblockNbt.readPos(vault.get("Controller")), new int[] {-1, 0, 2}),
           "5a. 2x2 vault controller local -> S0 + local (input untouched)");
        Map<String, Object> tank = new TreeMap<>();
        tank.put("Controller", MultiblockNbt.pos(0, -2, 0));
        Map<String, Object> t2 = MultiblockNbt.toTarget(tank, 10, 20, 30);
        ok(Arrays.equals(MultiblockNbt.readPos(t2.get("Controller")), new int[] {10, 18, 30}), "5a. 3-high tank controller");
        Map<String, Object> single = new TreeMap<>();
        single.put("Controller", MultiblockNbt.pos(0, 0, 0));
        single.put("LastKnownPos", MultiblockNbt.pos(5, 5, 5));
        Map<String, Object> t3 = MultiblockNbt.toTarget(single, 10, 20, 30);
        ok(!t3.containsKey("Controller") && MultiblockNbt.readPos(t3.get("LastKnownPos"))[1] == MultiblockNbt.SENTINEL_Y,
           "5a. 1x1 controller: sentinel written, Controller dropped");
        int[] min = {100, 50, 100}, max = {120, 70, 120};
        Map<String, Object> belt = new TreeMap<>();
        belt.put("Controller", MultiblockNbt.pos(105, 60, 110));
        ok(MultiblockNbt.coordinateRefs(belt, false, min, max).equals(List.of("/Controller")), "5a. belt controller inside the box: a reference");
        Map<String, Object> mb = new TreeMap<>();
        mb.put("Controller", MultiblockNbt.pos(105, 60, 110));
        Map<String, Object> deep = new TreeMap<>();
        deep.put("Link", MultiblockNbt.pos(101, 51, 101));
        mb.put("Data", List.of(deep));
        ok(MultiblockNbt.coordinateRefs(mb, true, min, max).equals(List.of("/Data[0]/Link")), "5a. multiblock Controller skipped, nested ref found");
        Map<String, Object> shipTank = new TreeMap<>();
        shipTank.put("Controller", MultiblockNbt.pos(1000, 64, -500));
        shipTank.put("LastKnownPos", MultiblockNbt.pos(1000, 64, -500));
        Map<String, Object> carTank = new TreeMap<>();
        carTank.put("Controller", MultiblockNbt.pos(3, 0, 1));   // contraption-local, anchor at (997, 64, -501)
        ok(new TransitionLedger().blockEntity(MultiblockNbt.relativeForLedger(shipTank, 1000, 65, -500))
             .equals(new TransitionLedger().blockEntity(MultiblockNbt.relativeForLedger(carTank, 3, 1, 1))),
           "5a. non-controller tank cell: ship (absolute) and carriage (local) ledger entries equal");
        Map<String, Object> far = new TreeMap<>();
        far.put("Home", MultiblockNbt.pos(0, 64, 0));
        ok(MultiblockNbt.coordinateRefs(far, false, min, max).isEmpty(), "5a. a position outside the box is not a reference");
    }

    // ---- 6 / 6a RailPose --------------------------------------------------------------------------------------------
    static void pose() {
        Random r = new Random(11);
        boolean kOk = true;
        for (int i = 0; i < 400; i++) {
            double yawDeg = r.nextDouble() * 360 - 180;
            double[] q0 = CraneRigMath.mul(CraneRigMath.axisAngle(1, 0, 0, r.nextDouble() * 20 - 10), CraneRigMath.axisAngle(0, 1, 0, yawDeg));
            int la = r.nextBoolean() ? 0 : 2, ra = r.nextBoolean() ? 0 : 2;
            int k = RailPose.chooseK(q0, la, ra);
            double best = 999;
            for (int j = 0; j < 4; j++) {
                double[] v = CraneRigMath.rotate(RailPose.yaw(j), la == 0 ? 1 : 0, 0, la == 2 ? 1 : 0);
                if (Math.abs(Math.abs(ra == 0 ? v[0] : v[2]) - 1) > 1e-9) continue;
                best = Math.min(best, RailPose.angle(q0, RailPose.yaw(j)));
            }
            kOk &= k >= 0 && near(RailPose.angle(q0, RailPose.yaw(k)), best, 1e-9);
        }
        ok(kOk, "6. chosen k turns least of the aligning quarters");
        int tie = RailPose.chooseK(CraneRigMath.axisAngle(0, 1, 0, 90), 0, 0);
        int tie2 = RailPose.chooseK(CraneRigMath.axisAngle(0, 1, 0, -90), 0, 0);
        ok(tie == 0 && tie2 == 0, "6. +-90 tie (k=0 vs k=2 both 90 deg) takes the smaller k (" + tie + "," + tie2 + ")");
        RailPath flat = new RailPath(0, 5, 100, new int[] {64,64,64}, new boolean[3], false, false);
        double u = 101.5;
        double[] q1 = RailPose.onRail(1, 0, flat.slope(u));
        double[] e = RailPose.entityOnRail(flat.point(u), q1);
        double[] shipRailCentre = RailPose.carriageWorld(e, q1, 0, 0, 0);
        ok(near(shipRailCentre[0], 101.5, 1e-9) && near(shipRailCentre[1], 64.5 + 1.0, 1e-9) && near(shipRailCentre[2], 5.5, 1e-9),
           "6. flat: ship rail centre = ground rail centre + (0,1,0) " + Arrays.toString(shipRailCentre));
        double[] up = RailPose.onRail(0, 0, 0.25);
        double[] fwd = CraneRigMath.rotate(up, 1, 0, 0);
        double[] upZ = CraneRigMath.rotate(RailPose.onRail(0, 2, 0.25), 0, 0, 1);
        ok(near(fwd[1] / fwd[0], 0.25, 1e-9) && near(upZ[1] / upZ[2], 0.25, 1e-9), "6. pitch raises +u on X and Z lines");
        // 6a: release formula and its inverse
        boolean rel = true, inv = true;
        for (int i = 0; i < 200; i++) {
            double[] q = CraneRigMath.normalize(new double[] {r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextGaussian()});
            double[] E = {r.nextDouble() * 2000 - 1000, r.nextDouble() * 200, r.nextDouble() * 2000 - 1000};
            double[] com = {28000000 + r.nextDouble() * 20, 60 + r.nextDouble() * 10, 2000 + r.nextDouble() * 20};
            int[] s0 = {28000005, 64, 2005};
            double[] pw = RailPose.releasePositionInWorld(E, q, com, s0);
            for (int j = 0; j < 10; j++) {
                int lx = r.nextInt(21) - 10, ly = r.nextInt(9) - 4, lz = r.nextInt(21) - 10;
                double[] a = RailPose.shipWorld(pw, q, com, new double[] {s0[0] + lx + 0.5, s0[1] + ly + 0.5, s0[2] + lz + 0.5});
                double[] b = RailPose.carriageWorld(E, q, lx, ly, lz);
                rel &= near(a[0], b[0], 1e-9) && near(a[1], b[1], 1e-9) && near(a[2], b[2], 1e-9);
            }
            // install: E from the ship's rail block centre, then every cell matches the ship again
            double[] railCentre = RailPose.shipWorld(pw, q, com, new double[] {s0[0] + 0.5, s0[1] + 0.5, s0[2] + 0.5});
            double[] E2 = RailPose.entityFromRailCentre(railCentre);
            inv &= near(E2[0], E[0], 1e-9) && near(E2[1], E[1], 1e-9) && near(E2[2], E[2], 1e-9);
        }
        ok(rel, "6a. release formula: every cell lands where the carriage drew it (1e-9)");
        ok(inv, "6a. install formula is its inverse");
        double[] s = RailPose.settle(new double[] {0,0,0}, CraneRigMath.IDENTITY, new double[] {10,0,0}, RailPose.yaw(1), 0.5);
        ok(near(s[0], 5.0, 1e-12) && near(RailPose.tilt(CraneRigMath.axisAngle(1, 0, 0, 25)), 25.0, 1e-9), "6. settle midpoint, tilt");
    }

    // ---- 7 RailCarriageFollow ---------------------------------------------------------------------------------------
    static void follow() {
        Random r = new Random(5);
        for (double tps : new double[] {20.0, 12.0}) {
            for (double v0 : new double[] {4.0, 8.0, 20.0}) {
                RailCarriageFollow f = new RailCarriageFollow();
                double u = 0, v = v0, serverAcc = 0, maxAhead = 0, maxStep = 0;
                long serverTick = 0;
                f.sample(u, v, serverTick);
                double last = f.shown();
                boolean mono = true;
                for (int c = 0; c < 600; c++) {
                    serverAcc += tps / 20.0;
                    while (serverAcc >= 1.0) {
                        serverAcc -= 1.0;
                        serverTick++;
                        if (serverTick == 200) v = 0.0;                 // sudden stop (hit a wall)
                        u += v * 0.05;
                        if (r.nextDouble() < 0.8) f.sample(u, v, serverTick);
                    }
                    double sh = f.tick();
                    mono &= sh >= last - 1e-12;
                    if (v != 0.0) maxStep = Math.max(maxStep, sh - last);
                    maxAhead = Math.max(maxAhead, sh - u);
                    last = sh;
                }
                ok(mono, "7. TPS " + tps + " v " + v0 + ": shown position never goes back (sudden stop included)");
                ok(maxStep <= 2.0 * v0 * 0.05 + 1e-9, "7. TPS " + tps + " v " + v0 + ": catch-up at most 2x (" + maxStep + ")");
                ok(maxAhead <= 1e-9, "7. TPS " + tps + " v " + v0 + ": never ahead of the server (" + maxAhead + ")");
                ok(Math.abs(last - u) < 1e-9, "7. TPS " + tps + " v " + v0 + ": settles on the stop position");
            }
        }
        RailCarriageFollow o = new RailCarriageFollow();
        o.sample(10, 2, 100);
        ok(!o.sample(9, 2, 99) && o.tick() == 10.0, "7. an older sample is dropped");
        RailCarriageFollow back = new RailCarriageFollow();
        back.sample(10, -2, 1);
        back.sample(9.9, -2, 2);
        double b1 = back.tick();
        ok(b1 < 10.0 && b1 >= 9.9, "7. travel toward -u follows backwards");
        ok(Double.isNaN(new RailCarriageFollow().tick()), "7. no sample: NaN");
    }

    // ---- 7a RailCarriageState ---------------------------------------------------------------------------------------
    static void state() {
        RailCarriageState s = new RailCarriageState();
        s.mode = RailCarriageState.SETTLING; s.u = 101.25; s.v = -1.5; s.settleStart = 123456789L;
        s.e0 = new double[] {1.5, 2.5, 3.5}; s.q0 = CraneRigMath.axisAngle(0, 1, 0, 33);
        s.e1 = new double[] {4, 5, 6}; s.q1 = RailPose.onRail(2, 2, 0.25); s.k = 2; s.mass = 81234.5; s.localAxis = 2;
        s.path = new RailPath(2, -3, -7, new int[] {4,4,5,5,5,6}, new boolean[] {false,true,false,false,false,true}, true, false);
        RailCarriageState back = RailCarriageState.decode(s.encode(), s.encodePath());
        ok(back != null && back.equals(s) && back.mode == s.mode && back.u == s.u && back.v == s.v && back.settleStart == s.settleStart
           && Arrays.equals(back.q1, s.q1) && back.path.equals(s.path) && back.mass == s.mass && back.localAxis == 2,
           "7a. settling state round trip");
        s.mode = RailCarriageState.ON_RAIL;
        ok(RailCarriageState.decode(s.encode(), s.encodePath()).equals(s), "7a. on-rail state round trip");
        double[] bad = s.encode(); bad[0] = 99;
        ok(RailCarriageState.decode(bad, s.encodePath()) == null, "7a. unknown layout version refused");
    }

    // ---- 9 failure injection through the real TransitionSteps -------------------------------------------------------
    /** A toy world: blocks are strings, each block may hold items. */
    static final class Cell {
        final String state; long items;
        /** Carriage side: this cell's storage was taken over (Create MountedStorage.valid). */
        boolean taken;
        Cell(String s, long i) { state = s; items = i; }
        Cell copy() { Cell c = new Cell(state, items); c.taken = taken; return c; }
    }

    static final class World {
        Map<Integer, Cell> oldShip = new TreeMap<>();
        boolean oldShipExists = true, forgotSource = false;
        Map<Integer, Cell> capture = null;          // in-memory carriage contents (blocks + storage)
        boolean carriageSpawned = false, carriageDiscarded = false, discardedWhileFull = false;
        Map<Integer, Cell> newShip = null;
        boolean newShipQueuedForDelete = false;
        int guards = 0;
        List<String> log = new ArrayList<>();

        static World of(int n) {
            World w = new World();
            for (int i = 0; i < n; i++) w.oldShip.put(i, new Cell("b" + (i % 5), i % 3 == 0 ? 10 + i : 0));
            return w;
        }

        /** Total blocks and items in every persistent holder (an unspawned capture is not one: it would be lost). */
        long[] totals() {
            long blocks = 0, items = 0;
            for (Cell c : oldShip.values()) { blocks++; items += c.items; }
            if (capture != null && carriageSpawned && !carriageDiscarded) for (Cell c : capture.values()) { blocks++; items += c.items; }
            if (newShip != null && !newShipQueuedForDelete) for (Cell c : newShip.values()) { blocks++; items += c.items; }
            return new long[] {blocks, items};
        }

        /** No cell index held twice among the persistent holders. */
        boolean single() {
            Set<Integer> seen = new HashSet<>();
            boolean ok = true;
            for (Integer k : oldShip.keySet()) ok &= seen.add(k);
            if (capture != null && carriageSpawned && !carriageDiscarded) for (Integer k : capture.keySet()) ok &= seen.add(k);
            if (newShip != null && !newShipQueuedForDelete) for (Integer k : newShip.keySet()) ok &= seen.add(k);
            return ok;
        }

        static TransitionLedger ledger(Map<Integer, Cell> m) {
            TransitionLedger l = new TransitionLedger();
            if (m != null) for (Cell c : m.values()) { l.block(c.state); l.item("minecraft:dirt", c.items); }
            return l;
        }
    }

    /** Injects a throwable at the n-th call of one port method. */
    static final class Fault {
        final String method; final int nth; final boolean error;
        final Map<String, Integer> calls = new HashMap<>();
        Fault(String m, int n, boolean e) { method = m; nth = n; error = e; }
        void hit(String m) {
            int c = calls.merge(m, 1, Integer::sum);
            if (m.equals(method) && c == nth) {
                if (error) throw new AssertionError("injected Error in " + m);
                throw new RuntimeException("injected in " + m);
            }
        }
        public String toString() { return method + "#" + nth + (error ? "/Error" : "/RT"); }
    }
    static final Fault NO_FAULT = new Fault("", 0, false);

    enum F { NONE, REMOVE, REMOVE_STORAGE, LOSE_ONE, SPAWN_FALSE, DELETE_FALSE, DELETE_THEN_THROW }

    static final class FakeInstall implements InstallPort {
        final World w; final F base; final Fault fault; final ShipFacts facts = good();
        boolean clear = true; long bytes = 1000;
        final Set<Integer> written = new HashSet<>();
        int spawnCalls;
        FakeInstall(World w, F base, Fault fault) { this.w = w; this.base = base; this.fault = fault; }
        public ShipFacts facts() { fault.hit("facts"); return facts; }
        public boolean targetVolumeClear() { fault.hit("targetVolumeClear"); return clear; }
        public void guardBegin() { fault.hit("guardBegin"); w.guards++; }
        public void guardEnd() { w.guards--; fault.hit("guardEnd"); }
        public TransitionLedger ledgerSource() { fault.hit("ledgerSource"); return World.ledger(w.oldShip); }
        public boolean captureIntoCarriage() {
            fault.hit("captureIntoCarriage");
            w.capture = new TreeMap<>();
            for (Map.Entry<Integer, Cell> e : w.oldShip.entrySet()) w.capture.put(e.getKey(), new Cell(e.getValue().state, 0));
            return true;
        }
        public long packetBytes() { fault.hit("packetBytes"); return bytes; }
        public void dropCapture() { fault.hit("dropCapture"); if (!w.carriageSpawned) w.capture = null; }
        /** As Create's removeBlocksFromWorld: every storage taken over first (items move), then the cells removed. */
        public void removeSource() {
            fault.hit("removeSource");
            int n = 0, lost = 0;
            for (Map.Entry<Integer, Cell> e : w.oldShip.entrySet()) {
                if (base == F.REMOVE_STORAGE && n++ == w.oldShip.size() / 2) throw new RuntimeException("storage half");
                Cell world = e.getValue(), car = w.capture.get(e.getKey());
                if (world.items > 0) {
                    car.items = world.items;
                    if (base == F.LOSE_ONE && lost++ == 1) car.items--;   // a storage that drops one item
                    world.items = 0;
                    car.taken = true;
                }
            }
            int m = 0;
            for (Iterator<Map.Entry<Integer, Cell>> it = w.oldShip.entrySet().iterator(); it.hasNext(); ) {
                it.next();
                if (base == F.REMOVE && m++ == w.capture.size() / 2) throw new RuntimeException("remove half");
                it.remove();
            }
        }
        public TransitionLedger ledgerCarriage() { fault.hit("ledgerCarriage"); return World.ledger(w.capture); }
        public boolean spawnCarriage() {
            fault.hit("spawnCarriage");
            spawnCalls++;
            if (base == F.SPAWN_FALSE && spawnCalls == 1) return false;
            w.carriageSpawned = true; return true;
        }
        public void movePassengersToWorld() { fault.hit("movePassengersToWorld"); }
        public boolean deleteShip() {
            fault.hit("deleteShip");
            if (base == F.DELETE_FALSE) return false;
            if (!w.oldShip.isEmpty()) throw new IllegalStateException("deleting a ship that still has blocks");
            w.oldShipExists = false;
            if (base == F.DELETE_THEN_THROW) throw new RuntimeException("deleted, then a hook threw");
            return true;
        }
        public boolean shipStillExists() { fault.hit("shipStillExists"); return w.oldShipExists; }
        public void migrateShipKeyedState() { fault.hit("migrateShipKeyedState"); }
        /** InstallPort.writeBack contract: an absent cell is written in full; a present one only gets taken-over storage. */
        public void writeBack() {
            int n = 0;
            for (Map.Entry<Integer, Cell> e : w.capture.entrySet()) {
                if (n++ == 2) fault.hit("writeBack");   // fails part way, after two cells
                Cell present = w.oldShip.get(e.getKey());
                if (present == null) {
                    Cell c = e.getValue().copy(); c.taken = false;
                    w.oldShip.put(e.getKey(), c);
                    written.add(e.getKey());
                } else if (e.getValue().taken) {
                    present.items = e.getValue().items;
                }
            }
        }
        public void clearWrittenBack() {
            fault.hit("clearWrittenBack");
            for (Integer k : written) w.oldShip.remove(k);
        }
        public void reconcileRemainder() {
            fault.hit("reconcileRemainder");
            for (Iterator<Map.Entry<Integer, Cell>> it = w.oldShip.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, Cell> e = it.next();
                Cell car = w.capture.get(e.getKey());
                if (car == null) continue;
                if (car.taken || car.items == 0 && e.getValue().items == 0) it.remove();   // the carriage holds it
                else w.capture.remove(e.getKey());                                       // the world holds it
            }
        }
        public void forgetSourceShip() { fault.hit("forgetSourceShip"); w.forgotSource = true; }
        public void clearCarriage() { fault.hit("clearCarriage"); if (w.capture != null) w.capture.clear(); }
        public void discardCarriage() {
            if (w.capture != null && !w.capture.isEmpty()) w.discardedWhileFull = true;
            w.carriageDiscarded = true;
        }
        public void log(String m, Throwable c) { w.log.add(m); }
    }

    static final String[] INSTALL_METHODS = {"facts", "targetVolumeClear", "guardBegin", "guardEnd", "ledgerSource",
        "captureIntoCarriage", "packetBytes", "dropCapture", "removeSource", "ledgerCarriage", "spawnCarriage",
        "movePassengersToWorld", "deleteShip", "shipStillExists", "migrateShipKeyedState", "writeBack", "clearWrittenBack",
        "reconcileRemainder", "forgetSourceShip", "clearCarriage"};

    static TransitionOutcome runInstall(FakeInstall p) {
        try { return TransitionSteps.install(p); } catch (Throwable t) { return null; }
    }

    static void install() {
        // scenario table: base cases
        for (F f : F.values()) {
            World w = World.of(12);
            long[] before = w.totals();
            TransitionOutcome o = runInstall(new FakeInstall(w, f, NO_FAULT));
            boolean balanced = Arrays.equals(before, w.totals());
            ok(w.guards == 0 && !w.discardedWhileFull, "9. install " + f + ": guards balanced, emptied before discard");
            if (f == F.NONE || f == F.DELETE_THEN_THROW) {
                ok(o != null && o.isOk() && balanced && !w.oldShipExists && w.carriageSpawned && !w.carriageDiscarded && w.oldShip.isEmpty(),
                   "9. install " + f + ": committed, carriage holds all " + o);
            } else if (f == F.LOSE_ONE) {
                ok(o != null && o.status == TransitionOutcome.Status.ROLLBACK_MISMATCH && w.oldShipExists && !w.carriageSpawned,
                   "9. install ledger mismatch: not committed, ship kept, flagged " + o);
            } else {
                ok(o != null && o.status == TransitionOutcome.Status.ROLLED_BACK && balanced && w.oldShipExists && w.single()
                   && (w.carriageDiscarded || !w.carriageSpawned),
                   "9. install " + f + ": rolled back, nothing lost or doubled " + o + " " + Arrays.toString(before) + "->" + Arrays.toString(w.totals()));
            }
        }
        // full fault table: every port method x RuntimeException / Error x 1st / 2nd call, on four bases
        int combos = 0, bad = 0;
        StringBuilder why = new StringBuilder();
        for (F base : new F[] {F.NONE, F.REMOVE, F.REMOVE_STORAGE, F.DELETE_FALSE, F.SPAWN_FALSE}) {
            for (String m : INSTALL_METHODS) {
                for (int nth = 1; nth <= 2; nth++) {
                    for (boolean err : new boolean[] {false, true}) {
                        World w = World.of(12);
                        long[] before = w.totals();
                        Fault fault = new Fault(m, nth, err);
                        TransitionOutcome o = runInstall(new FakeInstall(w, base, fault));
                        combos++;
                        // emptying threw after a successful write-back: discarding the full carriage is right (Create's
                        // remove places nothing) - allowed only for that fault, and only after the contents are back
                        boolean fullDiscardOk = m.equals("clearCarriage") && Arrays.equals(before, w.totals());
                        boolean good = Arrays.equals(before, w.totals()) && w.single() && w.guards == 0
                            && (!w.discardedWhileFull || fullDiscardOk)
                            // a kept carriage beside its old (shell) ship must be releasable
                            && !(w.carriageSpawned && !w.carriageDiscarded && w.oldShipExists && !w.forgotSource && o != null && !o.isOk());
                        if (!good) {
                            bad++;
                            if (why.length() < 900) why.append(" ").append(base).append(":").append(fault).append("=").append(o)
                                .append(Arrays.toString(before)).append("->").append(Arrays.toString(w.totals()))
                                .append(w.single() ? "" : " DOUBLE").append(w.guards != 0 ? " GUARDS" : "").append(";");
                        }
                    }
                }
            }
        }
        ok(bad == 0, "9. install fault table: " + (combos - bad) + "/" + combos + " conserve, single, guards, releasable" + why);
        World busy = World.of(4);
        FakeInstall refuse = new FakeInstall(busy, F.NONE, NO_FAULT);
        refuse.facts.installDistance = 9;
        TransitionOutcome ro = TransitionSteps.install(refuse);
        ok(ro.status == TransitionOutcome.Status.REFUSED && busy.capture == null && busy.guards == 0, "9. refused facts: nothing touched");
        World blocked = World.of(4);
        FakeInstall tb = new FakeInstall(blocked, F.NONE, NO_FAULT);
        tb.clear = false;
        TransitionOutcome bo = TransitionSteps.install(tb);
        ok(bo.status == TransitionOutcome.Status.REFUSED && bo.refusals.get(0).reason() == ShipEligibility.Reason.TARGET_BLOCKED
           && blocked.capture == null, "9. landing volume blocked: refused, untouched");
        World huge = World.of(4);
        FakeInstall pb = new FakeInstall(huge, F.NONE, NO_FAULT);
        pb.bytes = TransitionSteps.MAX_PACKET_BYTES + 1;
        TransitionOutcome po = TransitionSteps.install(pb);
        ok(po.status == TransitionOutcome.Status.REFUSED && po.refusals.get(0).reason() == ShipEligibility.Reason.PACKET_TOO_BIG
           && huge.capture == null && huge.oldShip.size() == 4, "9. spawn packet too big: refused, capture dropped, untouched");
    }

    enum R { NONE, CREATE_FALSE, LEDGER, POSE_FALSE }

    static final class FakeRelease implements ReleasePort {
        final World w; final R base; final Fault fault;
        boolean settling, duplicate;
        FakeRelease(World w, R base, Fault fault) { this.w = w; this.base = base; this.fault = fault; }
        public boolean settling() { fault.hit("settling"); return settling; }
        public boolean fromShipStillExists() { fault.hit("fromShipStillExists"); return duplicate; }
        public void guardBegin() { fault.hit("guardBegin"); w.guards++; }
        public void guardEnd() { w.guards--; fault.hit("guardEnd"); }
        public TransitionLedger ledgerCarriage() { fault.hit("ledgerCarriage"); return World.ledger(w.capture); }
        public boolean createShip() {
            if (base == R.CREATE_FALSE) return false;
            w.newShip = new TreeMap<>();
            fault.hit("createShip");     // may throw after the empty ship exists
            return true;
        }
        public void writeShip() {
            int n = 0;
            for (Map.Entry<Integer, Cell> e : w.capture.entrySet()) {
                if (n == 3) fault.hit("writeShip");
                Cell c = e.getValue().copy();
                if (base == R.LEDGER && n == 1) c.items++;      // a writer that invents an item
                n++;
                w.newShip.put(e.getKey(), c);
            }
        }
        public TransitionLedger ledgerTarget() { fault.hit("ledgerTarget"); return World.ledger(w.newShip); }
        public boolean setShipPose() { fault.hit("setShipPose"); return base != R.POSE_FALSE; }
        public void clearShipCells() { fault.hit("clearShipCells"); if (w.newShip != null) w.newShip.clear(); }
        public void queueDeleteShip() { fault.hit("queueDeleteShip"); if (w.newShip != null) w.newShipQueuedForDelete = true; }
        public void migrateToNewShip() { fault.hit("migrateToNewShip"); }
        public void dismountPassengers() { fault.hit("dismountPassengers"); }
        public void clearCarriage() { fault.hit("clearCarriage"); w.capture.clear(); }
        public void discardCarriage() { w.carriageDiscarded = true; }
        public void log(String m, Throwable c) { w.log.add(m); }
    }

    static final String[] RELEASE_METHODS = {"settling", "fromShipStillExists", "guardBegin", "guardEnd", "ledgerCarriage",
        "createShip", "writeShip", "ledgerTarget", "setShipPose", "clearShipCells", "queueDeleteShip", "migrateToNewShip",
        "dismountPassengers", "clearCarriage"};

    static World onRail(int n) {
        World w = World.of(n);
        w.capture = new TreeMap<>();
        for (Map.Entry<Integer, Cell> e : w.oldShip.entrySet()) w.capture.put(e.getKey(), e.getValue().copy());
        w.oldShip.clear();
        w.oldShipExists = false;
        w.carriageSpawned = true;
        return w;
    }

    static TransitionOutcome runRelease(FakeRelease p) {
        try { return TransitionSteps.release(p); } catch (Throwable t) { return null; }
    }

    static void release() {
        for (R f : R.values()) {
            World w = onRail(12);
            long[] before = w.totals();
            TransitionOutcome o = runRelease(new FakeRelease(w, f, NO_FAULT));
            boolean balanced = Arrays.equals(before, w.totals());
            ok(w.guards == 0, "9. release " + f + ": guards balanced");
            if (f == R.NONE) {
                ok(o.isOk() && balanced && w.carriageDiscarded && w.capture.isEmpty(), "9. release ok: new ship holds all, carriage emptied and gone " + o);
            } else if (f == R.CREATE_FALSE) {
                ok(o.status == TransitionOutcome.Status.REFUSED && balanced && !w.carriageDiscarded, "9. release create refused: carriage intact");
            } else {
                ok(o.status == TransitionOutcome.Status.ROLLED_BACK && balanced && !w.carriageDiscarded && w.newShipQueuedForDelete
                   && w.newShip.isEmpty(), "9. release " + f + ": rolled back, carriage intact, empty ship queued " + o);
            }
        }
        int combos = 0, bad = 0;
        StringBuilder why = new StringBuilder();
        for (R base : new R[] {R.NONE, R.LEDGER, R.POSE_FALSE}) {
            for (String m : RELEASE_METHODS) {
                for (int nth = 1; nth <= 2; nth++) {
                    for (boolean err : new boolean[] {false, true}) {
                        World w = onRail(12);
                        long[] before = w.totals();
                        Fault fault = new Fault(m, nth, err);
                        TransitionOutcome o = runRelease(new FakeRelease(w, base, fault));
                        combos++;
                        boolean orphan = w.newShip != null && !w.newShipQueuedForDelete && (o == null || !o.isOk()) && w.newShip.isEmpty()
                            && !w.carriageDiscarded;
                        // queueing the empty ship's deletion itself threw: an empty orphan (no items) is left - must be
                        // reported as ROLLBACK_FAILED (or the Error surfaced), never as a clean rollback
                        boolean orphanReported = m.equals("queueDeleteShip") && (o == null || o.status == TransitionOutcome.Status.ROLLBACK_FAILED);
                        boolean good = Arrays.equals(before, w.totals()) && w.single() && w.guards == 0 && (!orphan || orphanReported);
                        if (!good) {
                            bad++;
                            if (why.length() < 900) why.append(" ").append(base).append(":").append(fault).append("=").append(o)
                                .append(Arrays.toString(before)).append("->").append(Arrays.toString(w.totals())).append(";");
                        }
                    }
                }
            }
        }
        ok(bad == 0, "9. release fault table: " + (combos - bad) + "/" + combos + " conserve, single, guards, no orphan ship" + why);
        World s = onRail(4);
        FakeRelease sp = new FakeRelease(s, R.NONE, NO_FAULT);
        sp.settling = true;
        TransitionOutcome so = TransitionSteps.release(sp);
        ok(so.status == TransitionOutcome.Status.REFUSED && so.refusals.get(0).reason() == ShipEligibility.Reason.SETTLING
           && s.newShip == null, "9. settling: refused, untouched");
        World d = onRail(4);
        FakeRelease dp = new FakeRelease(d, R.NONE, NO_FAULT);
        dp.duplicate = true;
        TransitionOutcome dpo = TransitionSteps.release(dp);
        ok(dpo.status == TransitionOutcome.Status.REFUSED && dpo.refusals.get(0).reason() == ShipEligibility.Reason.DUPLICATE_SUSPECTED
           && d.newShip == null, "9. old ship still exists: refused, untouched");
    }

    /** The wingman-style flow (catch the write failure, discard anyway) must fail the same conservation check. */
    static void badFlow() {
        World w = onRail(12);
        long[] before = w.totals();
        FakeRelease p = new FakeRelease(w, R.NONE, new Fault("writeShip", 1, false));
        p.createShip();
        try { p.writeShip(); } catch (RuntimeException ignored) { }
        p.discardCarriage();
        ok(!Arrays.equals(before, w.totals()), "9. 'swallow and discard' flow is caught by the conservation check");
    }

    // ---- 9a ShipDamageLedger (real class) ---------------------------------------------------------------------------
    static void damageLedger() {
        boolean noted = ShipDamageLedger.lost("w", 100L, 4242L, ShipLostReason.DELETED_BY_SHIPYARD);
        ShipLostReason r = ShipDamageLedger.lostReason("w", 4242L);
        ok(noted && r == ShipLostReason.DELETED_BY_SHIPYARD && r != ShipLostReason.SUNK
           && ShipLostReason.DELETED_BY_SHIPYARD.rank() < ShipLostReason.SUNK.rank(),
           "9a. DELETED_BY_SHIPYARD is not a sinking (" + r + ")");
    }
}
"""

MUTATIONS = [
    ("transition/rail/CarriageDynamics.java",
     "if (Math.abs(v) < V_EPS && hold <= MU_S * m * G * cos) {\n\t\t\t\treturn new double[] {s, 0.0};",
     "if (false) {\n\t\t\t\treturn new double[] {s, 0.0};", "no static friction"),
    ("transition/rail/CarriageDynamics.java",
     "double servo = m * (vTarget - v) / TAU - (gravity + rolling + drag + push);",
     "double servo = m * (vTarget - v) / TAU;", "no drive feed-forward"),
    ("transition/rail/CarriageDynamics.java",
     "double gravity = -m * G * sin;", "double gravity = m * G * sin;", "gravity sign flipped"),
    ("transition/rail/CarriageSweep.java",
     "if (solid.blocked((int) Math.floor(w[0]), (int) Math.floor(w[1]), (int) Math.floor(w[2]))) {\n\t\t\t\treturn true;",
     "if (false) {\n\t\t\t\treturn true;", "no leading-face scan"),
    ("transition/ShipEligibility.java",
     "if (!(f.installDistance <= MAX_DISTANCE)) add(out, Reason.TOO_FAR);", "", "no 8-block distance check"),
    ("transition/ShipEligibility.java",
     "if (!(f.tiltDeg <= MAX_TILT)) add(out, Reason.TILTED);", "", "no tilt check"),
    ("transition/ShipEligibility.java",
     "if (f.unloadedChunks > 0) add(out, Reason.UNLOADED);", "", "no unloaded-chunk refusal"),
    ("transition/TransitionSteps.java",
     "if (!before.equals(carriage)) {\n\t\t\t\treturn rollbackInstall(p, before, false, \"ledger before/carriage \" + before.diff(carriage), null);\n\t\t\t}",
     "", "install step 7 ledger check removed"),
    ("transition/TransitionSteps.java",
     "static void discardCarriage(InstallPort p) {\n\t\ttry {\n\t\t\tp.clearCarriage();",
     "static void discardCarriage(InstallPort p) {\n\t\ttry {\n\t\t\tif (false) p.clearCarriage();", "carriage not emptied before discard (install)"),
    ("transition/TransitionSteps.java",
     "\t\ttry {\n\t\t\tp.writeBack();\n\t\t} catch (Throwable e) {\n\t\t\tp.log(\"install: write-back failed",
     "\t\ttry {\n\t\t\tp.clearWrittenBack();\n\t\t} catch (Throwable e) {\n\t\t\tp.log(\"install: write-back failed",
     "delete-failure rollback sets AIR instead of writing back"),
 ("transition/rail/RailPose.java",
     "if (a < bestAngle - 1.0e-9) {", "if (a <= bestAngle + 1.0e-9) {", "tie takes the larger k"),
    ("transition/rail/RailCarriageFollow.java",
     "shown += Math.max(0.0, Math.min(max, gap));", "shown += gap;", "follow: no speed limit / no waiting"),
    ("transition/rail/RailCarriageFollow.java",
     "if (sampleTick != Long.MIN_VALUE && serverTick < sampleTick) {\n\t\t\treturn false;",
     "if (false) {\n\t\t\treturn false;", "follow: older samples not dropped"),
    ("transition/rail/CarriageDynamics.java",
     "if (vTarget == 0.0 && Math.abs(v) < BRAKE_LOCK_V && hold <= fmax + MU_S * m * G * cos) {",
     "if (false) {", "no brake lock"),
    ("transition/rail/CarriageDynamics.java",
     "if (v != 0.0 && nv * v < 0.0 && hold <= MU_S * m * G * cos) {", "if (false) {", "rolling may reverse the motion"),
    ("transition/rail/CarriageDynamics.java",
     "return Math.max(-V_DRIVE_MAX, Math.min(V_DRIVE_MAX, v));", "return v;", "no 8 m/s drive cap"),
    ("transition/rail/RailPath.java",
     "if (Math.abs(u - m) < BLEND) {", "if (false) {", "no pitch blend"),
    ("transition/rail/RailPath.java",
     "return i >= 0 && i < this.y.length && this.y[i] == y;", "return false;", "own rails count as obstacles"),
    ("transition/TransitionSteps.java",
     "if (p.packetBytes() > MAX_PACKET_BYTES) {", "if (false) {", "no packet-size refusal"),
    ("transition/TransitionSteps.java",
     "if (!p.targetVolumeClear()) {", "if (false) {", "no landing-volume refusal"),
    ("transition/TransitionSteps.java",
     "if (p.settling()) {", "if (false) {", "release while settling"),
    ("transition/TransitionSteps.java",
     "if (p.fromShipStillExists()) {", "if (false) {", "release despite a duplicate"),
    ("transition/TransitionSteps.java",
     "		} catch (Throwable t) {\n			TransitionOutcome o = rollbackInstall(p, before, spawned, \"install step failed: \" + t, t);",
     "		} catch (Throwable t) {\n			if (t instanceof Error) throw (Error) t;\n			TransitionOutcome o = rollbackInstall(p, before, spawned, \"install step failed: \" + t, t);",
     "install skips rollback on an Error (review M1)"),
    ("transition/TransitionSteps.java",
     "			p.reconcileRemainder();", "			if (false) p.reconcileRemainder();", "no reconcile after a failed write-back (review M2)"),
    ("transition/TransitionSteps.java",
     "					p.forgetSourceShip();", "					if (false) p.forgetSourceShip();", "kept carriage still tied to its shell ship (review M6)"),
    ("transition/TransitionSteps.java",
     "			if (still) {\n				throw t;\n			}", "			if (true) {\n				throw t;\n			}", "delete threw = not deleted (review M5)"),
    ("transition/MultiblockNbt.java",
     "out.put(CONTROLLER, pos(c[0] - cellX, c[1] - cellY, c[2] - cellZ));", "", "ledger keeps absolute Controller (review M4)"),
    ("transition/TransitionLedger.java",
     '"Stress", "Capacity", "NeedsSpeedUpdate", "AddedStress", "AddedCapacity");', '"Stress", "Capacity", "AddedStress", "AddedCapacity");',
     "ledger compares NeedsSpeedUpdate (gate-2 H2)"),
    ("transition/ShipEligibility.java",
     "if (!f.notRoundTrip.isEmpty()) out.add(", "if (false) out.add(", "no round-trip refusal (gate-2 H2)"),
    ("transition/rail/RailPath.java",
     "if (d == null || d.length < 5 || d[4] < 1 || d[4] > MAX_NODES) {", "if (d == null) {", "decode trusts the node count (gate-2 low)"),
    ("transition/rail/RailPath.java",
     "		if (truncatedEnd && u > uMax()) {\n			return End.STOP;\n		}", "", "truncated end releases (step 3 §3.12)"),
    ("transition/rail/ReleaseRetry.java",
     "return !manualOnly && now >= retryAt;", "return true;", "automatic release retried every tick (design check H1)"),
    ("transition/rail/ReleaseRetry.java",
     "		} else {\n			manualOnly = true;\n		}", "		} else {\n			retryAt = now + COOLDOWN;\n		}", "rolled-back release retried automatically (design check H1)"),
    ("transition/rail/CarriageMotion.java",
     "			return v > otherV;                        // the other is ahead (+u)", "			return true;", "meeting ignores the closing speed (design check M2)"),
    ("transition/rail/CarriageMotion.java",
     "(x, y, z) -> !path.isRailBlock(x, y, z) && world.blocked(x, y, z);", "(x, y, z) -> world.blocked(x, y, z);", "own rails block the motion (step 3)"),
    ("transition/rail/CarriageMotion.java",
     "			v1 = CarriageDynamics.impact(v1);\n			u1 = path.clampToStops(u1);", "			u1 = path.clampToStops(u1);", "no bounce at a buffer (step 3)"),
    ("transition/rail/CarriageSweep.java",
     "		if (blockedAt(probe, faces, pose, solid)) {\n			return u0;\n		}", "", "pressed against a wall: full bisection every tick (gate-3 H1)"),
    ("transition/rail/CarriageMotion.java",
     "if (self.id < o.id && meeting(", "if (false && meeting(", "same-line meeting never resolved (gate-3 M1)"),
    ("transition/rail/CarriageMotion.java",
     "if (v == 0.0 && push == 0.0 && drives == 0 && (drive.unknown() || path.unloadedStart || path.unloadedEnd)) {", "if (false) {",
     "a carriage at rest starts by gravity past an unloaded chunk (gate-3 M3)"),
    ("transition/rail/CarriageMotion.java",
     "if (self.id < o.id && (ahead ? v1 > o.v : o.v > v1)) {", "if (false) {", "catching a moving carriage settled only at tick start (gate-3 M1)"),
    ("transition/rail/CarriageMotion.java",
     "(drive.unknown() || path.unloadedStart || path.unloadedEnd)", "(path.unloadedStart || path.unloadedEnd)",
     "unknown drive state ignored until the re-scan (gate-3 round 3 M3)"),
    ("transition/WriteOrder.java",
     "		out.sort(java.util.Comparator.comparingInt(rank));", "", "cells written in map order (gate-2 re-review R1)"),
    ("transition/ShipEligibility.java",
     '"minecraft:fire", "minecraft:soul_fire", "minecraft:tnt");', '"minecraft:tnt");', "fire allowed on a carriage (gate-2 round 3 N1)"),
]


def run(src_root: Path, label: str) -> tuple[int, str]:
    tmp = Path(tempfile.mkdtemp(prefix="cvbg_rail1_"))
    try:
        files = []
        for rel in SOURCES:
            dst = tmp / "src/com/yourname/radaraddon" / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(src_root / rel, dst)
            files.append(str(dst))
        h = tmp / "src/com/yourname/radaraddon/transition/Rail1Harness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        out = tmp / "out"
        c = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True)
        if c.returncode != 0:
            return 2, "COMPILE " + label + "\n" + c.stdout + c.stderr
        r = subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.transition.Rail1Harness"], capture_output=True, text=True, timeout=300)
        return r.returncode, r.stdout + r.stderr
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def main() -> int:
    code, text = run(J, "production")
    print(text.strip())
    if code != 0:
        print("PRODUCTION FAILED")
        return 1
    if "--no-mutate" in sys.argv:
        return 0
    caught = 0
    for rel, old, new, name in MUTATIONS:
        src = (J / rel).read_text(encoding="utf-8")
        if old not in src:
            print(f"MUTATION-ANCHOR-MISSING {name} ({rel})")
            return 1
        tmp = Path(tempfile.mkdtemp(prefix="cvbg_mut_"))
        try:
            for r in SOURCES:
                d = tmp / r
                d.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy(J / r, d)
            (tmp / rel).write_text(src.replace(old, new, 1), encoding="utf-8")
            mcode, mtext = run(tmp, name)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
        fails = [l for l in mtext.splitlines() if l.startswith("FAIL")]
        if mcode != 0 and fails:
            caught += 1
            print(f"MUTATION caught: {name} -> {fails[0][:150]}")
        else:
            print(f"MUTATION NOT CAUGHT: {name}" + (" (did not compile)" if "COMPILE" in mtext else ""))
    print(f"MUTATIONS {caught}/{len(MUTATIONS)} caught")
    return 0 if caught == len(MUTATIONS) else 1


if __name__ == "__main__":
    sys.exit(main())
