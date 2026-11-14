#!/usr/bin/env python3
"""AR-1 aerial refuel pure core (PL-018; card docs/ai/tasks/2026-11-13-ar1-refuel-core.md; user 11-13 "什么液体都能运
而且这个东西还需要一定的物理效果 比如说根据速度 无速度就垂直").

Compiles the real refuel/ classes with javac and runs a harness over every acceptance item of the card's section 4:
hose shape (straight down at rest, the calibration table, monotone with speed, inextensible, roll, dive without a fold,
attached ends, lying flat on the ground), the swing (realistic ramp, steps, roll flips, random targets), the reel (exact
100 / 80 ticks), docking (the whole approach - contact - push - transfer - back off - pull-off run at 60 and 105 m/s,
one-tick crossings, a swinging drogue, position noise, bounce and cooldown, entry side, same ship, the hovering upward
probe, the hold order and hysteresis, a speed change while attached), the transfer ledger (amount, conservation with good
and bad tanks, one fluid at a time) and the lamp. Then mutants - each a copy of the production source with one rule
removed - must make the harness fail. Then source checks (no game imports, top-level types only) and the art preview's
constants against the Java ones.
Run: python tools/ai/test_aerial_refuel.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PKG = ROOT / "src/main/java/com/yourname/radaraddon/refuel"
TYPES = ("HoseShape", "HoseSwing", "RefuelReel", "DockWindow", "RefuelTank", "RefuelTransfer", "RefuelLamp")
SRC = {t: (PKG / f"{t}.java").read_text(encoding="utf-8") for t in TYPES}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.refuel;
import java.util.*;
public class RefuelHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; if (fails < 40) System.out.println("FAIL " + m); } }
    static double[] V(double x, double y, double z) { return new double[] {x, y, z}; }
    static double[] add(double[] a, double[] b) { return V(a[0] + b[0], a[1] + b[1], a[2] + b[2]); }
    static double[] sub(double[] a, double[] b) { return V(a[0] - b[0], a[1] - b[1], a[2] - b[2]); }
    static double[] mul(double[] a, double k) { return V(a[0] * k, a[1] * k, a[2] * k); }
    static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    static double len(double[] a) { return Math.sqrt(dot(a, a)); }
    static double dist(double[] a, double[] b) { return len(sub(a, b)); }
    static double[] unit(double[] a) { return mul(a, 1.0 / len(a)); }
    static boolean fin(double[] a) { return Double.isFinite(a[0]) && Double.isFinite(a[1]) && Double.isFinite(a[2]); }
    static double[] rotX(double[] a, double r) { double c = Math.cos(r), s = Math.sin(r); return V(a[0], a[1] * c - a[2] * s, a[1] * s + a[2] * c); }
    static double[] rotZ(double[] a, double r) { double c = Math.cos(r), s = Math.sin(r); return V(a[0] * c - a[1] * s, a[0] * s + a[1] * c, a[2]); }
    static final double[] DOWN = V(0, -1, 0), E = V(1, 2, 3);
    static final int N = HoseShape.SEGMENTS;
    static double[] level(double s) { return V(0, 0, -s); }          // flying -z, level
    static double[] end(double s) { return HoseShape.free(E, level(s), DOWN, 20)[N]; }
    static double drop(double s) { return E[1] - end(s)[1]; }
    static double endAngle(double s) { double[][] p = HoseShape.free(E, level(s), DOWN, 20); double[] e = sub(p[N], p[N - 1]);
        return Math.atan2(-e[1], Math.hypot(e[0], e[2])); }

    // ---------------------------------------------------------------- the hose's shape
    static void shape() {
        double[][] p = HoseShape.free(E, V(0, 0, 0), DOWN, 20);
        boolean flat = true; for (double[] q : p) flat &= Math.abs(q[0] - E[0]) < 1e-9 && Math.abs(q[2] - E[2]) < 1e-9;
        ok(flat && dist(p[N], V(E[0], E[1] - 20, E[2])) < 1e-9, "S1 no speed: straight down, the drogue 20 below the exit");
        ok(drop(60) >= 4 && drop(60) <= 6.5, "S2 60 m/s drop " + drop(60));
        ok(drop(105) >= 1.2 && drop(105) <= 2.4, "S2 105 m/s drop " + drop(105));
        ok(drop(25) >= 15, "S2 25 m/s drop " + drop(25));
        ok(drop(10) >= 19, "S2 10 m/s drop " + drop(10));
        boolean mono = true, monoAng = true;
        for (int s = 0; s < 105; s += 5) { mono &= drop(s + 5) < drop(s); monoAng &= endAngle(s + 5) < endAngle(s) + 1e-12; }
        ok(mono, "S2 the drop shrinks with every 5 m/s from 0 to 105");
        ok(monoAng, "S2 the last step flattens with speed");
        Random rnd = new Random(7);
        boolean inext = true;
        for (int k = 0; k < 200; k++) {
            double[] g = unit(V(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()));
            double[] v = mul(V(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()), rnd.nextDouble() * 80);
            double L = 1 + rnd.nextDouble() * 19;
            double[][] q = HoseShape.free(E, v, g, L); double tot = 0;
            for (int i = 0; i < N; i++) { double d = dist(q[i], q[i + 1]); tot += d; inext &= Math.abs(d - L / N) < 1e-9; }
            inext &= Math.abs(tot - L) < 1e-9;
        }
        ok(inext, "S3 every step L/N, total L, any speed and any down");
        double[][] z = HoseShape.free(E, level(60), DOWN, 0);
        boolean allE = true; for (double[] q : z) allE &= dist(q, E) == 0;
        ok(allE && dist(HoseShape.axis(z, DOWN), DOWN) < 1e-12, "S3 no hose: every point at the exit, the axis is down");
        double[][] r = HoseShape.free(E, V(0, 0, 0), V(-1, 0, 0), 20);
        ok(dist(r[N], V(E[0] - 20, E[1], E[2])) < 1e-9, "S4 rolled 90 degrees, still: the hose runs along local -x (world down)");
        // a dive or a fall, with and without a little sideways speed: no fold, always below, continuous
        for (double side : new double[] {0, 1, -1}) {
            boolean good = true, below = true, cont = true; double[] prev = null;
            for (double s = 0; s <= 60.0001; s += 0.5) {
                double[][] q = HoseShape.free(E, V(side, -s, 0), DOWN, 20);
                for (double[] x : q) good &= fin(x);
                for (int i = 1; i < N; i++) good &= dot(sub(q[i], q[i - 1]), sub(q[i + 1], q[i])) > 0;
                below &= q[N][1] < E[1];
                if (prev != null) cont &= dist(prev, q[N]) <= 1.5;
                prev = q[N];
            }
            ok(good, "S5 dive (side " + side + "): no NaN, no fold"); ok(below, "S5 dive (side " + side + "): the drogue stays below the exit");
            ok(cont, "S5 dive (side " + side + "): continuous");
        }
        double[] tip = V(1.5, -3, 21);
        double[][] at = HoseShape.attached(E, tip, level(60), DOWN, 20);
        ok(dist(at[0], E) < 1e-9 && dist(at[N], tip) < 1e-9, "S6 attached: from the exit to the probe tip");
        double[][] fr = HoseShape.free(E, level(60), DOWN, 20); double[] off = sub(tip, fr[N]); boolean shear = true;
        for (int i = 0; i <= N; i++) shear &= dist(at[i], add(fr[i], mul(off, (double) i / N))) < 1e-9;
        ok(shear, "S6 attached: every point moved by its share of the end's offset");
        // lying on the ground: exit 5 above the floor, still air
        double[] ex = V(0, 5, 0);
        double[][] w = HoseShape.free(ex, V(0, 0, 0), DOWN, 20);
        double[][] f = HoseShape.floor(w, 0, 0, V(0, 0, 1));
        double arc = 0; boolean apart = true, flatOk = true;
        for (int i = 1; i < f.length; i++) { double d = dist(f[i], f[i - 1]); arc += d; apart &= d > 1e-9; }
        for (double[] q : f) flatOk &= q[1] >= -1e-12;
        ok(Math.abs(arc - 20) < 1e-6, "S7 floor: arc length kept " + arc);
        ok(apart, "S7 floor: no two points on top of each other");
        ok(flatOk && Math.abs(f[f.length - 1][2] - 15) < 1e-6 && Math.abs(f[f.length - 1][1]) < 1e-9, "S7 floor: 5 down, 15 laid along +z");
        boolean upper = true; for (int i = 0; i < w.length && w[i][1] >= 0; i++) upper &= dist(w[i], f[i]) == 0;
        ok(upper, "S7 floor: the part above the ground unchanged");
        double[][] high = HoseShape.free(V(0, 30, 0), V(0, 0, 0), DOWN, 20);
        double[][] fh = HoseShape.floor(high, 0, 0, V(0, 0, 1));
        boolean same = fh.length == high.length; for (int i = 0; same && i < fh.length; i++) same &= dist(fh[i], high[i]) == 0;
        ok(same, "S7 floor: all above the ground - unchanged");
        double[][] fz = HoseShape.floor(w, 0, 0, V(0, 1, 0));
        boolean samez = fz.length == w.length; for (int i = 0; samez && i < fz.length; i++) samez &= dist(fz[i], w[i]) == 0;
        ok(samez, "S7 floor: no horizontal direction - unchanged");
        ok(HoseShape.grounded(w, 0, 0) && !HoseShape.grounded(high, 0, 0), "S7 grounded");
        double[][] w2 = HoseShape.free(V(0, 5.3, 0), V(0, 0, -8), DOWN, 20);
        double[][] f2 = HoseShape.floor(w2, 2, 0.25, V(0.3, 0.7, 1));
        double arc2 = 0; boolean apart2 = true, above2 = true; int touch = -1;
        for (int i = 1; i < f2.length; i++) { double d = dist(f2[i], f2[i - 1]); arc2 += d; apart2 &= d > 1e-9; }
        for (int i = 0; i < f2.length; i++) { above2 &= f2[i][1] >= 2.25 - 1e-12; if (touch < 0 && Math.abs(f2[i][1] - 2.25) < 1e-12) touch = i; }
        boolean kept2 = touch > 0; for (int i = 0; kept2 && i < touch; i++) kept2 &= dist(f2[i], w2[i]) == 0;
        boolean onLine = touch > 0 && w2[touch][1] < 2.25 && w2[touch - 1][1] > 2.25;   // the touch point lies inside a step
        ok(f2.length == w2.length + 1 && Math.abs(arc2 - 20) < 1e-6, "S7b touching down inside a step: the touch point added, arc length kept (" + arc2 + ")");
        ok(apart2 && above2 && kept2 && onLine, "S7b floor 2, radius 0.25: nothing under 2.25, no pile-up, the part above unchanged");
        ok(HoseShape.grounded(new double[][] {V(0, 9, 0), V(0, 2.1, 0)}, 2, 0.25) && !HoseShape.grounded(new double[][] {V(0, 9, 0), V(0, 2.1, 0)}, 2, 0),
                "S7b grounded counts the radius");
    }

    // ---------------------------------------------------------------- lag and swing
    static double[] swEnd(HoseSwing s) { return HoseShape.free(E, s.shapeV(), s.shapeG(), 20)[N]; }
    static void swing() {
        HoseSwing s = new HoseSwing(); s.reset(level(0), DOWN);
        double[] prev = swEnd(s); double maxStep = 0, lastErr = 0; double[] eq = end(60);
        for (int t = 0; t < 520; t++) {
            double target = Math.min(60, 0.5 * (t + 1));
            s.step(level(target), DOWN);
            double[] e = swEnd(s); maxStep = Math.max(maxStep, dist(e, prev)); prev = e;
            if (t >= 320) lastErr = Math.max(lastErr, dist(e, eq));
        }
        ok(maxStep <= 0.45, "W1 10 m/s^2 ramp: the drogue moves at most 0.45 a tick (" + maxStep + ")");
        ok(lastErr < 0.05, "W1 settles to the 60 m/s shape (" + lastErr + ")");
        double[][] steps = {{0, 60}, {60, 0}, {0, 105}, {105, 0}};
        for (double[] st : steps) {
            HoseSwing w = new HoseSwing(); w.reset(level(st[0]), DOWN);
            boolean good = true; double fwd = 0, over = 0, span = st[1] - st[0];
            for (int t = 0; t < 400; t++) {
                w.step(level(st[1]), DOWN);
                double[] v = w.shapeV(); double[] e = swEnd(w);
                good &= fin(v) && fin(e) && len(v) <= 1.25 * Math.max(st[0], st[1]) + 1e-9;
                fwd = Math.max(fwd, E[2] - e[2]);                 // ahead of the exit (flying -z)
                double sp = -v[2];                                 // the sprung speed along the flight
                over = Math.max(over, (sp - st[1]) / span);
            }
            ok(good, "W2 step " + st[0] + "->" + st[1] + ": no NaN, bounded");
            ok(over <= 0.25, "W2 step " + st[0] + "->" + st[1] + ": overshoot " + over);
            if (st[0] == 60 && st[1] == 0) ok(fwd <= 2.0, "W2 60->0: the drogue swings at most 2 ahead of the exit (" + fwd + ")");
        }
        for (double deg : new double[] {180, 170, 150}) {
            HoseSwing w = new HoseSwing(); w.reset(V(0, 0, 0), DOWN);
            double[] gT = rotZ(DOWN, Math.toRadians(deg));
            double[] p = swEnd(w); boolean good = true; double maxS = 0;
            for (int t = 0; t < 600; t++) {
                w.step(V(0, 0, 0), gT);
                double[] g = w.shapeG(), e = swEnd(w);
                good &= fin(g) && fin(e) && Math.abs(len(g) - 1) < 1e-9;
                maxS = Math.max(maxS, dist(e, p)); p = e;
            }
            ok(good, "W3 roll " + deg + ": no NaN, unit down");
            ok(maxS <= 2.0, "W3 roll " + deg + ": the drogue moves at most 2 a tick (" + maxS + ")");
            ok(dist(w.shapeG(), gT) < 1e-3, "W3 roll " + deg + ": settles on the new down");
        }
        Random rnd = new Random(11); HoseSwing w = new HoseSwing(); w.reset(level(60), DOWN);
        boolean good = true; double[] vT = level(60), gT = DOWN;
        for (int t = 0; t < 1000; t++) {
            if (t % 20 == 0) { vT = mul(unit(V(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian())), rnd.nextDouble() * 105);
                gT = unit(V(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian())); }
            w.step(vT, gT);
            good &= fin(w.shapeV()) && len(w.shapeV()) <= 1.5 * 105 && Math.abs(len(w.shapeG()) - 1) < 1e-9 && fin(swEnd(w));
        }
        ok(good, "W4 1000 random ticks: bounded, finite, unit down");
        HoseSwing nan = new HoseSwing(); nan.reset(level(60), DOWN);
        nan.step(V(Double.NaN, 0, -60), V(0, Double.NaN, 0));
        for (int t = 0; t < 200; t++) nan.step(level(60), DOWN);
        ok(fin(nan.shapeV()) && dist(nan.shapeV(), level(60)) < 0.5 && dist(nan.shapeG(), DOWN) < 1e-6, "W5 one NaN tick is ignored, nothing poisoned");
        HoseSwing hold = new HoseSwing(); hold.reset(V(0, 0, 0), DOWN); boolean held = true;
        for (int t = 0; t < 400; t++) { hold.step(V(0, 0, 0), V(0, 0, 0)); held &= dist(hold.shapeG(), DOWN) < 1e-9; }
        ok(held, "W6 a vanishing down (shorter than G_MIN) keeps the last direction");
        HoseSwing ax = new HoseSwing(); ax.reset(V(0, 0, 0), V(0, 0, -1)); double[] pe = swEnd(ax); boolean axOk = true; double axMax = 0;
        for (int t = 0; t < 600; t++) { ax.step(V(0, 0, 0), V(0, 0, 1)); double[] e = swEnd(ax); axOk &= fin(e) && fin(ax.shapeG());
            axMax = Math.max(axMax, dist(e, pe)); pe = e; }
        ok(axOk && axMax <= 2.0 && dist(ax.shapeG(), V(0, 0, 1)) < 1e-3, "W7 down along z flipped: turned about the spare axis, no NaN (" + axMax + ")");
    }

    // ---------------------------------------------------------------- the reel
    static void reel() {
        RefuelReel r = new RefuelReel(); r.toggle();
        for (int i = 0; i < 99; i++) r.tick();
        ok(r.state() == RefuelReel.PAYING_OUT, "R1 still letting out after 99 ticks");
        r.tick();
        ok(r.state() == RefuelReel.TRAILING && r.len() == 20.0, "R1 exactly 20 blocks and trailing on the 100th tick (" + r.len() + ")");
        r.toggle(); for (int i = 0; i < 79; i++) r.tick();
        ok(r.state() == RefuelReel.REELING_IN, "R2 still reeling after 79");
        r.tick(); ok(r.state() == RefuelReel.STOWED && r.len() == 0.0, "R2 in after 80 ticks");
        RefuelReel q = new RefuelReel(); q.toggle(); for (int i = 0; i < 37; i++) q.tick(); q.toggle(); for (int i = 0; i < 12; i++) q.tick();
        ok(q.len() == 20.0 * (37 * 4 - 12 * 5) / 400, "R1 the length is exact after 37 out, 12 in (" + q.len() + ")");
        RefuelReel c = new RefuelReel(); c.restore(true);
        ok(c.connect() && c.state() == RefuelReel.CONTACT && c.len() == 20.0, "R5 contact keeps the full 20");
        c.toggle();
        ok(c.state() == RefuelReel.REELING_IN && c.cooldown() == RefuelReel.COOLDOWN, "R3 toggle in contact: let go, then reel in");
        RefuelReel z = new RefuelReel(); z.toggle(); z.tick();
        ok(z.state() == RefuelReel.PAYING_OUT, "R4 lets out with no speed at all (no 25 m/s gate)");
        RefuelReel s0 = new RefuelReel(), s1 = new RefuelReel(), s2 = new RefuelReel(), s3 = new RefuelReel();
        s1.toggle(); s2.restore(true); s2.bounce(); s3.restore(true);
        ok(!s0.connect() && !s1.connect() && !s2.connect() && s3.connect(), "R6 contact only from a full hose with no cooldown");
        RefuelReel s4 = new RefuelReel(); s4.restore(true); s4.bounce(); s4.restore(false);
        ok(s4.state() == RefuelReel.STOWED && s4.cooldown() == 0 && s4.len() == 0.0, "R6 restore clears the cooldown");
        // user 11-14 "加满自动脱开吧": full for 2 s -> let go; a dry tanker stays attached
        RefuelReel fr = new RefuelReel(); fr.restore(true); fr.connect(); boolean early = false;
        for (int t = 1; t < RefuelReel.FULL_TICKS; t++) early |= fr.noteFlow(true, 100, 0);
        ok(!early && fr.noteFlow(true, 100, 0), "F1 full for exactly " + RefuelReel.FULL_TICKS + " ticks: let go on the last one");
        // F2 engines burning a little: still full; lumpy burn too; real filling (even slow plumbing) never
        for (int burn : new int[] {0, 5, 9}) { RefuelReel fb = new RefuelReel(); fb.restore(true); fb.connect(); int at = -1;
            for (int t = 0; t < 400 && at < 0; t++) if (fb.noteFlow(true, 100, burn)) at = t;
            ok(at == RefuelReel.FULL_TICKS - 1, "F2 burning " + burn + " mB a tick: full, let go after 2 s (" + at + ")"); }
        RefuelReel fl = new RefuelReel(); fl.restore(true); fl.connect(); int lumpy = -1;
        for (int t = 0; t < 400 && lumpy < 0; t++) if (fl.noteFlow(true, 100, t % 10 == 0 ? 50 : 0)) lumpy = t;
        ok(lumpy >= RefuelReel.FULL_TICKS - 1 && lumpy < RefuelReel.FULL_TICKS + 10, "F2 a lumpy burn (50 every 10 ticks): full (" + lumpy + ")");
        for (int take : new int[] {100, 40, 10, 11}) { RefuelReel fn = new RefuelReel(); fn.restore(true); fn.connect(); boolean rel = false;
            for (int t = 0; t < 400; t++) rel |= fn.noteFlow(true, 100, take);
            ok(!rel, "F2 still taking " + take + " mB a tick: not full"); }
        RefuelReel fo = new RefuelReel(); fo.restore(true); fo.connect(); boolean big = false;
        for (int t = 0; t < 400; t++) big |= fo.noteFlow(true, 100, Integer.MAX_VALUE);
        ok(!big, "F2 a tank answering Integer.MAX_VALUE never overflows into \"full\"");
        RefuelReel fw = new RefuelReel(); fw.restore(true); fw.connect(); boolean early2 = false;
        for (int t = 0; t < 60; t++) early2 |= fw.noteFlow(true, 100, 100);
        int after = -1; for (int t = 0; t < 200 && after < 0; t++) if (fw.noteFlow(true, 100, 0)) after = t;
        ok(!early2 && after > 25 && after < RefuelReel.FULL_TICKS, "F2 after filling, full once the last 2 s average under 10 (" + after + " ticks)");
        RefuelReel fd = new RefuelReel(); fd.restore(true); fd.connect(); boolean dry = false;
        for (int t = 0; t < 400; t++) dry |= fd.noteFlow(true, 0, 0);
        ok(!dry && fd.fullTicks() == 0, "F3 the tanker has nothing to give: stays attached");
        RefuelReel fh = new RefuelReel(); fh.restore(true); fh.connect(); boolean hold = false;
        for (int t = 0; t < 400; t++) hold |= fh.noteFlow(false, 100, 0);
        ok(!hold, "F4 not pushed in far enough (hold): never counts as full");
        RefuelReel ft = new RefuelReel(); ft.restore(true); boolean trail = false;
        for (int t = 0; t < 400; t++) trail |= ft.noteFlow(true, 100, 0);
        ok(!trail, "F5 not attached: never");
        fr.disconnect();
        ok(fr.state() == RefuelReel.TRAILING && fr.cooldown() == RefuelReel.COOLDOWN && fr.fullTicks() == 0
                && RefuelLamp.of(fr.state(), fr.cooldown(), false) == RefuelLamp.RED, "F6 let go: trailing, red for 2 s, count cleared");
        ok(DockWindow.DROP_FULL != DockWindow.DROP_GONE && DockWindow.DROP_FULL != DockWindow.DROP_ANGLE && DockWindow.DROP_FULL >= DockWindow.DROP_GONE,
                "F6 a reason of its own for the HUD");
    }

    // ---------------------------------------------------------------- docking
    static int cap(double[] m0, double[] m1, double[] a, double[] p0, double[] p1, double[] f, double[] vRel, long tk, long rc, int st, int cd, boolean gr) {
        return DockWindow.capture(m0, m1, a, p0, p1, f, vRel, tk, rc, st, cd, gr); }
    static void approach(double speed) {
        double[] v = level(speed);
        double[][] free = HoseShape.free(E, v, DOWN, 20);
        double[] m = free[N], a = HoseShape.axis(free, DOWN), c = unit(sub(m, E));
        double trail = HoseShape.chord(free), closing = 1.3, dt = 0.05;
        RefuelReel reel = new RefuelReel(); reel.restore(true);
        double[] tankerW = V(0, 120, 0), tipLocal = add(m, mul(a, 5)), fwd = mul(a, -1);
        int contactTick = -1, firstTransfer = -1, drop = -1, dropKind = 0, other = 0, crossTick = -1, holds = 0; boolean was = false; int phase = 0, holdTicks = 0;
        for (int t = 0; t < 2000 && drop < 0; t++) {
            double[] tankerW1 = add(tankerW, mul(v, dt));
            double[] move = phase == 2 ? mul(a, closing * dt) : phase == 1 && holdTicks > 0 ? V(0, 0, 0) : mul(a, -closing * dt);
            double[] tipW0 = add(tankerW, tipLocal), tipW1 = add(add(tankerW1, tipLocal), move);   // the receiver in the world
            double[] p0 = sub(tipW0, tankerW), p1 = sub(tipW1, tankerW1);                         // into the tanker's frame
            double[] vRel = phase == 2 ? mul(a, closing) : phase == 1 && holdTicks > 0 ? V(0, 0, 0) : mul(a, -closing);
            if (crossTick < 0 && dot(sub(p1, m), a) <= 0) crossTick = t;
            if (reel.state() == RefuelReel.TRAILING) {
                int r = cap(m, m, a, p0, p1, fwd, vRel, 7, 8, reel.state(), reel.cooldown(), false);
                if (r == DockWindow.CAP_CONTACT) { reel.connect(); contactTick = t; phase = 1; }
                else if (r != DockWindow.CAP_NONE) other++;
            } else if (reel.state() == RefuelReel.CONTACT) {
                int h = DockWindow.hold(E, p1, trail, c, vRel, true, was);
                if (h == DockWindow.HOLD && firstTransfer < 0) holds++;
                if (h == DockWindow.TRANSFER && firstTransfer < 0) { firstTransfer = t; holdTicks = 20; }
                if (h >= DockWindow.DROP_GONE) { drop = t; dropKind = h; }
                was = h == DockWindow.TRANSFER;
                if (phase == 1 && holdTicks > 0 && --holdTicks == 0) phase = 2;
            }
            reel.tick(); tankerW = tankerW1; tipLocal = p1;
        }
        ok(contactTick > 0 && contactTick == crossTick && other == 0, "D1 " + speed + " m/s: caught on the crossing tick (" + contactTick + " / " + crossTick + "), no bounce");
        ok(firstTransfer > contactTick && holds >= 10, "D1 " + speed + " m/s: hold while pushed in less than 1 block (" + holds + " ticks), then fuel");
        ok(dropKind == DockWindow.DROP_FAR, "D1 " + speed + " m/s: backing off pulls off (DROP_FAR), nothing else on the way (" + dropKind + ")");
    }
    static void dock() {
        approach(60); approach(105);
        double[][] free = HoseShape.free(E, level(60), DOWN, 20);
        double[] m = free[N], a = HoseShape.axis(free, DOWN), f = mul(a, -1), in = mul(a, -1.3);
        int T = RefuelReel.TRAILING;
        // one tick straight through the mouth: 1.5 out to 1.5 in, both farther than R_CAPTURE from the coupling
        ok(cap(m, m, a, add(m, mul(a, 1.0)), sub(m, mul(a, 1.0)), f, in, 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D2 one tick from 1 outside to 1 inside (the card's case)");
        ok(cap(m, m, a, add(m, mul(a, 1.5)), sub(m, mul(a, 1.5)), f, in, 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D2 one tick from 1.5 out to 1.5 in (both beyond the catch radius)");
        // the drogue swings onto a probe that is still relative to the tanker: its own swing is the closing speed
        double[] P = add(m, V(0.2, 0, 0)), noShips = V(0, 0, 0);
        ok(cap(sub(P, mul(a, 0.03)), add(P, mul(a, 0.03)), a, P, P, f, noShips, 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D3 the drogue swings onto a still probe at 1.2 m/s: contact");
        ok(cap(sub(P, mul(a, 0.2)), add(P, mul(a, 0.2)), a, P, P, f, noShips, 1, 2, T, 0, false) == DockWindow.CAP_BOUNCE, "D3 swinging onto it at 8 m/s: bounce");
        // position noise: a 1.7 jump in a tick with the ships closing at 1.3 m/s; and nearly no position change
        ok(cap(m, m, a, add(m, mul(a, 1.0)), sub(m, mul(a, 0.7)), f, in, 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D4 a 1.7 noisy jump, velocities say 1.3: contact");
        ok(cap(m, m, a, add(m, mul(a, 0.005)), sub(m, mul(a, 0.005)), f, in, 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D4 positions barely move, velocities say 1.3: contact");
        double[] p0 = add(m, mul(a, 0.2)), p1 = sub(m, mul(a, 0.1));
        ok(cap(m, m, a, p0, p1, f, mul(a, -6), 1, 2, T, 0, false) == DockWindow.CAP_BOUNCE, "D5 6 m/s: bounce");
        RefuelReel r = new RefuelReel(); r.restore(true); r.bounce(); boolean blocked = true;
        for (int t = 0; t < RefuelReel.COOLDOWN; t++) { blocked &= cap(m, m, a, p0, p1, f, in, 1, 2, r.state(), r.cooldown(), false) == DockWindow.CAP_NONE; r.tick(); }
        ok(blocked && r.cooldown() == 0, "D5 no contact for 40 ticks after a bounce");
        ok(cap(m, m, a, p0, p1, f, in, 1, 2, r.state(), r.cooldown(), false) == DockWindow.CAP_CONTACT, "D5 contact again after the cooldown");
        double[] side = unit(V(1, 0, 0));
        ok(cap(m, m, a, p0, p1, f, add(in, mul(side, 20)), 1, 2, T, 0, false) == DockWindow.CAP_BOUNCE, "D5 sweeping past sideways at 20 m/s: bounce");
        double[] f31 = rotX(f, Math.toRadians(31)), f29 = rotX(f, Math.toRadians(29));
        ok(cap(m, m, a, p0, p1, f31, in, 1, 2, T, 0, false) == DockWindow.CAP_NONE, "D5 probe 31 degrees off: none");
        ok(cap(m, m, a, p0, p1, f29, in, 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D5 probe 29 degrees off: contact");
        ok(cap(m, m, a, p0, p1, f31, mul(a, -6), 1, 2, T, 0, false) == DockWindow.CAP_NONE, "D5 31 degrees and 6 m/s: the angle is checked first (none)");
        ok(cap(m, m, a, p0, m, f, in, 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D5 the tip exactly on the mouth's plane counts");
        ok(cap(m, m, a, sub(m, mul(a, 0.4)), add(m, mul(a, 0.4)), f, in, 1, 2, T, 0, false) == DockWindow.CAP_NONE, "D5 through from the back: none");
        ok(cap(m, m, a, p0, p1, f, in, 5, 5, T, 0, false) == DockWindow.CAP_NONE, "D5 the same ship: none");
        ok(cap(m, m, a, p0, p1, f, in, 0, 0, T, 0, false) == DockWindow.CAP_CONTACT, "D5 two world blocks (ids 0): allowed");
        ok(cap(m, m, a, p0, p1, f, in, 1, 2, RefuelReel.PAYING_OUT, 0, false) == DockWindow.CAP_NONE, "D5 hose still going out: none");
        ok(cap(m, m, a, p0, p1, f, in, 1, 2, T, 0, true) == DockWindow.CAP_NONE, "D5 drogue on the ground: none");
        ok(cap(m, m, a, add(m, mul(a, 0.2)), sub(m, mul(a, 0.1)), f, mul(a, -0.2), 1, 2, T, 0, false) == DockWindow.CAP_NONE, "D5 0.2 m/s: a brush, none");
        ok(cap(m, m, a, add(add(m, mul(a, 0.2)), mul(side, 1.3)), add(sub(m, mul(a, 0.1)), mul(side, 1.3)), f, in, 1, 2, T, 0, false) == DockWindow.CAP_NONE, "D5 1.3 off the axis: none");
        // hovering: the hose straight down, a probe pointing up from below catches; a forward one never
        double[][] still = HoseShape.free(E, V(0, 0, 0), DOWN, 20);
        double[] ms = still[N], as = HoseShape.axis(still, DOWN);
        ok(cap(ms, ms, as, add(ms, mul(as, 1)), sub(ms, mul(as, 0.1)), V(0, 1, 0), V(0, 1, 0), 1, 2, T, 0, false) == DockWindow.CAP_CONTACT, "D6 hovering: an upward probe from below catches");
        ok(cap(ms, ms, as, add(ms, V(0, -0.2, 0.5)), add(ms, V(0, 0.1, -0.3)), V(0, 0, -1), V(0, 1, -1), 1, 2, T, 0, false) == DockWindow.CAP_NONE, "D6 hovering: a forward probe never");
        // hold
        double trail = HoseShape.chord(free); double[] c = unit(sub(m, E)), zero = V(0, 0, 0);
        ok(DockWindow.hold(E, add(E, mul(c, trail - 1.0)), trail, c, zero, true, false) == DockWindow.TRANSFER, "D7 pushed 1.0: transfer");
        ok(DockWindow.hold(E, add(E, mul(c, trail - 0.7)), trail, c, zero, true, true) == DockWindow.TRANSFER, "D7 back to 0.7 while transferring: still transfer");
        ok(DockWindow.hold(E, add(E, mul(c, trail - 0.4)), trail, c, zero, true, true) == DockWindow.HOLD, "D7 0.4: hold");
        ok(DockWindow.hold(E, add(E, mul(c, trail - 0.7)), trail, c, zero, true, false) == DockWindow.HOLD, "D7 0.7 not yet transferring: hold");
        ok(DockWindow.hold(E, add(E, mul(c, trail + 0.6)), trail, c, zero, true, false) == DockWindow.DROP_FAR, "D7 pulled 0.6 past: far");
        ok(DockWindow.hold(E, add(E, mul(c, 11.9)), trail, c, zero, true, false) == DockWindow.DROP_NEAR, "D7 11.9 from the exit: near");
        double[] off36 = rotX(c, Math.toRadians(36)), off34 = rotX(c, Math.toRadians(34));
        ok(DockWindow.hold(E, add(E, mul(off36, trail - 1)), trail, c, zero, true, false) == DockWindow.DROP_ANGLE, "D7 36 degrees off the line: angle");
        ok(DockWindow.hold(E, add(E, mul(off34, trail - 1)), trail, c, zero, true, false) == DockWindow.TRANSFER, "D7 34 degrees: still on");
        ok(DockWindow.hold(E, add(E, mul(c, trail - 1)), trail, c, V(5.1, 0, 0), true, false) == DockWindow.DROP_FAST, "D7 5.1 m/s: fast");
        ok(DockWindow.hold(E, V(Double.NaN, 0, 0), trail, c, zero, true, false) == DockWindow.DROP_GONE, "D7 tip NaN: gone");
        ok(DockWindow.hold(E, add(E, mul(c, 30)), trail, c, V(9, 0, 0), false, false) == DockWindow.DROP_GONE, "D7 an end gone beats every other reason");
        double[] off40 = rotX(c, Math.toRadians(40));
        ok(DockWindow.hold(E, add(E, mul(c, trail + 1)), trail, c, V(6, 0, 0), true, false) == DockWindow.DROP_FAST, "D7 too fast and too far: fast first");
        ok(DockWindow.hold(E, add(E, mul(off40, trail + 1)), trail, c, zero, true, false) == DockWindow.DROP_FAR, "D7 too far and off the line: far first");
        ok(DockWindow.hold(E, add(E, mul(off40, 11)), trail, c, zero, true, false) == DockWindow.DROP_NEAR, "D7 too near and off the line: near first");
        // the tanker slows from 60 to 40 m/s while attached: the probe still, 1 block in on the 60 m/s line
        HoseSwing sw = new HoseSwing(); sw.reset(level(60), DOWN);
        double[] tip = add(E, mul(c, trail - 1)); boolean held = true, w = true;
        for (int t = 0; t < 300; t++) {
            sw.step(level(Math.max(40, 60 - 0.5 * (t + 1))), DOWN);
            double[][] fs = HoseShape.free(E, sw.shapeV(), sw.shapeG(), 20);
            int h = DockWindow.hold(E, tip, HoseShape.chord(fs), unit(sub(fs[N], E)), zero, true, w);
            held &= h < DockWindow.DROP_GONE; w = h == DockWindow.TRANSFER;
        }
        ok(held, "D8 slowing 60 -> 40 m/s while attached: never let go");
    }

    // ---------------------------------------------------------------- the transfer ledger
    static class Tank implements RefuelTank {
        int amount, cap, fluid, fillShort, fillBack = -1;   // fillShort: fill takes this much less than simFill says
        Tank(int amount, int cap, int fluid) { this.amount = amount; this.cap = cap; this.fluid = fluid; }
        public int simDrain(int max) { return Math.max(0, Math.min(max, amount)); }
        public int drain(int max) { int d = simDrain(max); amount -= d; return d; }
        public int simFill(int a) { return Math.max(0, Math.min(a, cap - amount)); }
        public int fill(int a) { if (fillBack >= 0) { int x = Math.min(fillBack, simFill(a)); amount += x; return x; }
            int x = Math.max(0, simFill(a) - fillShort); amount += x; return x; }
    }
    /** The probe's side bound to the fluid the pod offers: a different fluid already in it takes nothing. */
    static RefuelTank offered(Tank probe, int fluid) {
        return new RefuelTank() {
            public int simDrain(int max) { return probe.simDrain(max); }
            public int drain(int max) { return probe.drain(max); }
            public int simFill(int a) { return probe.amount > 0 && probe.fluid != fluid ? 0 : probe.simFill(a); }
            public int fill(int a) { if (probe.amount > 0 && probe.fluid != fluid) return 0; int x = probe.fill(a); if (x > 0) probe.fluid = fluid; return x; }
        };
    }
    static void ledger() {
        ok(RefuelTransfer.amount(30, 80, 100) == 30 && RefuelTransfer.amount(500, 70, 100) == 70 && RefuelTransfer.amount(500, 500, 100) == 100,
                "T1 amount = min(rate, can drain, can fill)");
        ok(RefuelTransfer.amount(-5, 80, 100) == 0 && RefuelTransfer.amount(80, -5, 100) == 0 && RefuelTransfer.amount(80, 80, -1) == 0, "T1 never negative");
        Random rnd = new Random(3); Tank pod = new Tank(4000, 4000, 1), probe = new Tank(0, 4000, 1); long stranded = 0; boolean good = true;
        for (int t = 0; t < 1000; t++) {
            if (rnd.nextInt(5) == 0) probe.amount = Math.max(0, probe.amount - rnd.nextInt(400));    // the receiver burns some
            if (rnd.nextInt(7) == 0) pod.amount = Math.min(pod.cap, pod.amount + rnd.nextInt(600));  // the tanker tops up
            long before = (long) pod.amount + probe.amount + stranded;
            int[] r = RefuelTransfer.settle(pod, offered(probe, 1), RefuelTransfer.RATE);
            stranded += r[2];
            good &= before == (long) pod.amount + probe.amount + stranded && pod.amount >= 0 && probe.amount >= 0
                    && pod.amount <= pod.cap && probe.amount <= probe.cap && r[0] <= RefuelTransfer.RATE;
        }
        ok(good, "T2 1000 random ticks: pod + probe + stranded never changes, never negative or over");
        Tank a = new Tank(1000, 4000, 1), b = new Tank(0, 4000, 1); b.fillShort = 40;
        int[] r = RefuelTransfer.settle(a, offered(b, 1), 100);
        ok(r[0] == 60 && r[1] == 40 && r[2] == 0 && r[3] == 0 && a.amount + b.amount == 1000, "T3 a probe that takes less: the rest goes back to the pod");
        Tank c = new Tank(1000, 4000, 1), d = new Tank(0, 4000, 1); d.fillShort = 40; c.fillBack = 0;
        r = RefuelTransfer.settle(c, offered(d, 1), 100);
        ok(r[0] == 60 && r[1] == 0 && r[2] == 40 && c.amount + d.amount + r[2] == 1000, "T4 the pod will not take it back: stranded, counted");
        Tank e = new Tank(1000, 4000, 1), g = new Tank(500, 4000, 2);
        ok(RefuelTransfer.settle(e, offered(g, 1), 100)[0] == 0 && e.amount == 1000, "T5 a different fluid in the probe: nothing moves");
        Tank h = new Tank(1000, 4000, 7), k = new Tank(0, 4000, 2);
        ok(RefuelTransfer.settle(h, offered(k, 7), 100)[0] == 100 && k.fluid == 7, "T5 an empty probe takes any fluid");
        Tank m = new Tank(1000, 4000, 7), n = new Tank(300, 4000, 7);
        ok(RefuelTransfer.settle(m, offered(n, 7), 100)[0] == 100, "T5 the same fluid: tops up");
        Tank greedy = new Tank(1000, 4000, 1) { public int drain(int max) { int d = Math.min(amount, max + 50); amount -= d; return d; } };
        Tank sink = new Tank(0, 4000, 1);
        int[] o = RefuelTransfer.settle(greedy, offered(sink, 1), 100);
        ok(greedy.amount + sink.amount + o[2] == 1000 && o[3] == 50, "T6 a pod that gives 50 more than asked: the ledger follows it, overrun 50 reported");
        // F7 a whole refuel: the probe's buffer (300) empties into the receiver's tank (700) at 40 a tick
        Tank tp = new Tank(4000, 4000, 1), buf = new Tank(0, 300, 1); int recv = 0; RefuelReel fr = new RefuelReel(); fr.restore(true); fr.connect();
        int firstNone = -1, released = -1; long total = 4000;
        for (int t = 0; t < 2000 && released < 0; t++) {
            int sd = tp.simDrain(RefuelTransfer.RATE), sf = offered(buf, 1).simFill(RefuelTransfer.RATE);   // sampled before settle
            int[] q = RefuelTransfer.settle(tp, offered(buf, 1), RefuelTransfer.RATE);
            if (sf == 0 && firstNone < 0) firstNone = t;
            if (fr.noteFlow(true, sd, sf)) { released = t; fr.disconnect(); }
            int pump = Math.min(40, Math.min(buf.amount, 700 - recv)); buf.amount -= pump; recv += pump;
            total = tp.amount + buf.amount + recv + q[2];
        }
        ok(recv == 700 && buf.amount == 300 && total == 4000, "F7 the receiver ends full (700 + 300), nothing made or lost");
        ok(firstNone >= 0 && released >= firstNone && released <= firstNone + RefuelReel.FULL_TICKS - 1 && fr.state() == RefuelReel.TRAILING,
                "F7 let go within 2 s of it first taking nothing (" + firstNone + " -> " + released + ")");
        // F8 the same with engines burning 3 mB a tick: the old "takes nothing for 2 s" never came; now it lets go
        Tank tb = new Tank(4000, 4000, 1), bb = new Tank(0, 300, 1); int rb = 0, burnt = 0, lowAt = -1, relB = -1; RefuelReel frb = new RefuelReel();
        frb.restore(true); frb.connect(); long totB = 4000;
        for (int t = 0; t < 3000 && relB < 0; t++) {
            int sd = tb.simDrain(RefuelTransfer.RATE), sf = offered(bb, 1).simFill(RefuelTransfer.RATE);
            int[] q = RefuelTransfer.settle(tb, offered(bb, 1), RefuelTransfer.RATE);
            if (sf <= 3 && lowAt < 0) lowAt = t;
            if (frb.noteFlow(true, sd, sf)) { relB = t; frb.disconnect(); }
            int use = Math.min(3, rb); rb -= use; burnt += use;
            int pump = Math.min(40, Math.min(bb.amount, 700 - rb)); bb.amount -= pump; rb += pump;
            totB = tb.amount + bb.amount + rb + burnt + q[2];
        }
        ok(relB >= 0 && lowAt >= 0 && relB <= lowAt + RefuelReel.FULL_TICKS && totB == 4000 && rb >= 697,
                "F8 engines burning 3 mB a tick: still let go within 2 s of filling up (" + lowAt + " -> " + relB + "), nothing lost");
    }

    static void lamp() {
        int R = RefuelLamp.RED, A = RefuelLamp.AMBER, G = RefuelLamp.GREEN; boolean table = true;
        for (int st = 0; st <= 4; st++) for (int cd : new int[] {0, 5}) for (boolean tr : new boolean[] {false, true}) {
            int want = cd > 0 ? R : st == RefuelReel.TRAILING ? A : st == RefuelReel.CONTACT ? (tr ? G : A) : R;
            table &= RefuelLamp.of(st, cd, tr) == want; }
        ok(table, "L1 all 20 combinations of state, cooldown and flow");
        ok(RefuelLamp.of(RefuelReel.STOWED, 0, false) == R && RefuelLamp.of(RefuelReel.PAYING_OUT, 0, false) == R
                && RefuelLamp.of(RefuelReel.REELING_IN, 0, false) == R, "L1 in / moving: red");
        ok(RefuelLamp.of(RefuelReel.TRAILING, 0, false) == A && RefuelLamp.of(RefuelReel.CONTACT, 0, false) == A, "L1 ready / attached not flowing: amber");
        ok(RefuelLamp.of(RefuelReel.CONTACT, 0, true) == G, "L1 flowing: green");
        ok(RefuelLamp.of(RefuelReel.TRAILING, 5, false) == R, "L1 just let go: red");
    }

    public static void main(String[] a) {
        shape(); swing(); reel(); dock(); ledger(); lamp();
        System.out.printf(Locale.ROOT, "TABLE drop 0:%.2f 10:%.2f 25:%.2f 40:%.2f 60:%.2f 105:%.2f%n", drop(0), drop(10), drop(25), drop(40), drop(60), drop(105));
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

# Each mutant removes one rule from a copy of the production source; the harness must then fail.
MUTATIONS = [
    ("drag sign flipped", "HoseShape", "double[] d = {-v[0] * sp, -v[1] * sp, -v[2] * sp};", "double[] d = {v[0] * sp, v[1] * sp, v[2] * sp};"),
    ("no dive cap", "HoseShape", "if (up > UP_MAX) {", "if (false) {"),
    ("g not normalised", "HoseSwing", "double[] target = m >= G_MIN ? HoseShape.scale(g, 1.0 / m) : gDir.clone();", "double[] target = g.clone();"),
    ("no turn limit on down", "HoseSwing", "turnToward(gDir, target, G_TURN_MAX);", "turnToward(gDir, target, Math.PI);"),
    ("float let-out", "RefuelReel", "units = Math.min(UNITS_FULL, units + PAY_UNITS);",
     "lenF += HoseShape.L_MAX / 100.0; units = Math.min(UNITS_FULL, (int) (lenF / HoseShape.L_MAX * UNITS_FULL));"),
    ("only the current point", "DockWindow", "if (!(h0 > 0.0 && h1 <= 0.0)) {", "if (!(h1 <= 0.0 && HoseShape.len(r1) <= R_CAPTURE)) {"),
    ("only this tick's drogue", "DockWindow", "double[] r0 = HoseShape.sub(p0, m0);", "double[] r0 = HoseShape.sub(p0, m1);"),
    ("position difference as speed", "DockWindow", "double closure = -HoseShape.dot(vr, a);", "double closure = (h0 - h1) / HoseSwing.DT;"),
    ("no cooldown", "DockWindow", "if (reelState != RefuelReel.TRAILING || cooldown > 0 || drogueGrounded) {",
     "if (reelState != RefuelReel.TRAILING || drogueGrounded) {"),
    ("no entry side", "DockWindow", "if (!(h0 > 0.0 && h1 <= 0.0)) {", "if (!((h0 > 0.0) != (h1 > 0.0))) {"),
    ("no same-ship check", "DockWindow", "if (tankerId != 0L && receiverId == tankerId) {", "if (false) {"),
    ("no sideways bounce", "DockWindow", "if (closure > V_MAX_IN || HoseShape.len(vr) > V_MAX_HOLD) {", "if (closure > V_MAX_IN) {"),
    ("drogue swing ignored", "DockWindow", "double closure = -HoseShape.dot(vr, a);", "double closure = -HoseShape.dot(vRel, a);"),
    ("bounce before the angle", "DockWindow", "if (!(HoseShape.angle(f, HoseShape.scale(a, -1.0)) <= ANGLE_IN)) {",
     "if (-HoseShape.dot(vRel, a) <= V_MAX_IN && !(HoseShape.angle(f, HoseShape.scale(a, -1.0)) <= ANGLE_IN)) {"),
    ("plane strictly crossed", "DockWindow", "if (!(h0 > 0.0 && h1 <= 0.0)) {", "if (!(h0 > 0.0 && h1 < 0.0)) {"),
    ("far before fast", "DockWindow", "if (HoseShape.len(vRel) > V_MAX_HOLD) {\n\t\t\treturn DROP_FAST;", "if (HoseShape.len(vRel) > V_MAX_HOLD && chordOf(exit, p) <= trailChord + FAR_MARGIN) {\n\t\t\treturn DROP_FAST;"),
    ("angle before far", "DockWindow", "if (chord > trailChord + FAR_MARGIN) {", "if (chord > trailChord + FAR_MARGIN && HoseShape.angle(e, c) <= ANGLE_HOLD) {"),
    ("angle before near", "DockWindow", "if (chord < CHORD_MIN) {", "if (chord < CHORD_MIN && HoseShape.angle(e, c) <= ANGLE_HOLD) {"),
    ("no hysteresis", "DockWindow", "(wasTransferring ? push >= PUSH_OFF : push >= PUSH_ON)", "(push >= PUSH_ON)"),
    ("gone not first", "DockWindow", "if (!bothPresent || !HoseShape.finite(p) || !HoseShape.finite(vRel)) {\n\t\t\treturn DROP_GONE;\n\t\t}\n\t\tif (HoseShape.len(vRel) > V_MAX_HOLD) {\n\t\t\treturn DROP_FAST;\n\t\t}",
     "if (HoseShape.len(vRel) > V_MAX_HOLD) {\n\t\t\treturn DROP_FAST;\n\t\t}\n\t\tif (!bothPresent || !HoseShape.finite(p) || !HoseShape.finite(vRel)) {\n\t\t\treturn DROP_GONE;\n\t\t}"),
    ("amount ignores capacity", "RefuelTransfer", "return Math.max(0, Math.min(rate, Math.min(podSimDrain, probeSimFill)));", "return Math.max(0, rate);"),
    ("difference not put back", "RefuelTransfer", "int returned = back > 0 ? pod.fill(back) : 0;", "int returned = back;"),
    ("excess clipped away", "RefuelTransfer", "int drained = pod.drain(n);", "int drained = Math.min(n, pod.drain(n));"),
    ("NaN kept", "HoseSwing", "if (HoseShape.finite(vTarget)) {\n\t\t\tset(vGood, vTarget);\n\t\t}\n\t\tif (HoseShape.finite(gTarget)) {\n\t\t\tset(gGood, gTarget);\n\t\t}\n\t\tspring(",
     "set(vGood, vTarget);\n\t\tset(gGood, gTarget);\n\t\tspring("),
    ("no G_MIN hold", "HoseSwing", "double[] target = m >= G_MIN ? HoseShape.scale(g, 1.0 / m) : gDir.clone();", "double[] target = m > 1.0E-12 ? HoseShape.scale(g, 1.0 / m) : gDir.clone();"),
    ("no spare axis", "HoseSwing", "axis = HoseShape.cross(cur, new double[] {1.0, 0.0, 0.0});", "axis = axis.clone();"),
    ("no shear inside", "HoseShape", "p[i] = new double[] {p[i][0] + off[0] * k, p[i][1] + off[1] * k, p[i][2] + off[2] * k};", "p[i] = p[i].clone();"),
    ("floor ignores radius", "HoseShape", "double top = floorY + radius;", "double top = floorY;"),
    ("grounded ignores radius", "HoseShape", "return worldPts[worldPts.length - 1][1] <= floorY + radius;", "return worldPts[worldPts.length - 1][1] <= floorY;"),
    ("no touch point", "HoseShape", "boolean addTouch = k > 0 &&", "boolean addTouch = false &&"),
    ("contact ignores cooldown", "RefuelReel", "if (state != TRAILING || cooldown > 0) {\n\t\t\treturn false;", "if (state != TRAILING) {\n\t\t\treturn false;"),
    ("green while only trailing", "RefuelLamp", "if (reelState == RefuelReel.TRAILING) {\n\t\t\treturn AMBER;", "if (reelState == RefuelReel.TRAILING) {\n\t\t\treturn transferring ? GREEN : AMBER;"),
    ("full: no 2 s wait", "RefuelReel", "return fullTicks >= FULL_TICKS && windowSum < FULL_TRICKLE * FULL_TICKS;", "return windowSum < FULL_TRICKLE * FULL_TICKS;"),
    ("full: a dry tanker lets go too", "RefuelReel", "if (state != CONTACT || !pushedIn || podSimDrain <= 0) {", "if (state != CONTACT || !pushedIn) {"),
    ("full: only a dead stop counts", "RefuelReel", "&& windowSum < FULL_TRICKLE * FULL_TICKS;", "&& windowSum <= 0;"),
    ("full: counted before pushed in", "RefuelReel", "if (state != CONTACT || !pushedIn || podSimDrain <= 0) {", "if (state != CONTACT || podSimDrain <= 0) {"),
    ("full: window kept after letting go", "RefuelReel", "cooldown = COOLDOWN;\n\t\tclearWindow();\n\t}", "cooldown = COOLDOWN;\n\t}"),
    ("full: old samples never leave", "RefuelReel", "windowSum += take - window[head];", "windowSum += take;"),
    ("full: sum can overflow", "RefuelReel", "int take = Math.max(0, Math.min(probeSimFill, FULL_TRICKLE * FULL_TICKS));", "int take = Math.max(0, probeSimFill);"),
    ("contact lamp ignores cooldown", "RefuelLamp", "if (cooldown > 0) {\n\t\t\treturn RED;\n\t\t}", "if (cooldown > 0 && reelState != RefuelReel.CONTACT) {\n\t\t\treturn RED;\n\t\t}"),
]
# the float let-out mutant needs its field
EXTRA = {"float let-out": ("private int state = STOWED, units = 0, cooldown = 0, fullTicks = 0;",
                           "private int state = STOWED, units = 0, cooldown = 0, fullTicks = 0; private double lenF;"),
         "far before fast": ("	private DockWindow() {}", "	private DockWindow() {}\n\tprivate static double chordOf(double[] e, double[] p) { return HoseShape.len(HoseShape.sub(p, e)); }")}


def run(srcs):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        d = t / "com/yourname/radaraddon/refuel"
        d.mkdir(parents=True)
        files = []
        for name, text in srcs.items():
            (d / f"{name}.java").write_text(text, encoding="utf-8")
            files.append(str(d / f"{name}.java"))
        (d / "RefuelHarness.java").write_text(HARNESS, encoding="utf-8")
        files.append(str(d / "RefuelHarness.java"))
        r = subprocess.run([javac, "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-1500:]
        return subprocess.run([java, "-cp", str(t / "out"), "com.yourname.radaraddon.refuel.RefuelHarness"],
                              capture_output=True, text=True, timeout=300).stdout


res = run(SRC)
if res is None:
    print("NOT RUN: no javac/java - this is not a pass")
    sys.exit(2)
for line in res.splitlines():
    if line.startswith("FAIL") or line.startswith("compile") or line.startswith("TABLE"):
        print("  harness", line[:400])
check("HARNESS fails=0" in res, "the harness passes on the real classes (shape, swing, reel, docking, ledger, lamp)")

for name, typ, old, new in MUTATIONS:
    text = SRC[typ]
    old, new = old.replace("\\n", "\n").replace("\\t", "\t"), new.replace("\\n", "\n").replace("\\t", "\t")
    if text.count(old) != 1:
        check(False, f"mutation anchor missing / not unique: {name}")
        continue
    text = text.replace(old, new, 1)
    if name in EXTRA:
        o, n = EXTRA[name]
        text = text.replace(o, n.replace("\\n", "\n").replace("\\t", "\t"), 1)
    out = run({**SRC, typ: text}) or ""
    caught = "HARNESS fails=0" not in out and "compile:" not in out
    first = next((ln for ln in out.splitlines() if ln.startswith("FAIL")), out[:200] if "compile:" in out else "")
    print(f"  mutant {'caught' if caught else 'SURVIVED'}: {name}  <- {first[:150]}")
    check(caught, f"mutation caught: {name}")

# source checks (on top of the behaviour above)
for t in TYPES:
    s = SRC[t]
    check(not re.search(r"^import\s+(net\.minecraft|net\.minecraftforge|org\.valkyrienskies|org\.joml)", s, re.M), f"{t}: no game / VS / JOML imports")
    decls = re.findall(r"^\s*(?:public\s+|private\s+|protected\s+|static\s+|final\s+)*(class|interface|enum|record)\s+\w+", s, re.M)
    kind = "interface" if t == "RefuelTank" else "class"
    check(decls == [kind], f"{t}: one top-level {kind}, nothing nested ({decls})")
    check(re.search(rf"^public {'final ' if kind == 'class' else ''}{kind} {t}\b", s, re.M) is not None, f"{t}: public {'final ' if kind == 'class' else ''}top-level {kind}")
    check("catch (" not in s, f"{t}: nothing caught and swallowed")
check(not any(re.search(r"^\s*(?:(?:public|private|protected)\s+)?static\s+(?!final\b)(?!class\b)[\w\[\]<>]+\s+\w+\s*(=|;|,)", SRC[t], re.M) for t in TYPES), "no mutable static state")

# the art preview draws the same hose: its constants must be the Java ones
PREVIEW = (ROOT / "tools/ai/build_refuel_art_preview.py").read_text(encoding="utf-8")
m = re.search(r"const HS = \{ WD: ([\d.]+), WH: ([\d.]+), V45D: ([\d.]+), V45H: ([\d.]+), N: (\d+), OMEGA: ([\d.]+), ZETA: ([\d.]+), DT: ([\d.]+), G_MIN: ([\d.]+) \};", PREVIEW)
java_vals = {
    "WD": re.search(r"WD = ([\d.]+)", SRC["HoseShape"]).group(1), "WH": re.search(r"WH = ([\d.]+)", SRC["HoseShape"]).group(1),
    "V45D": re.search(r"V45D = ([\d.]+)", SRC["HoseShape"]).group(1), "V45H": re.search(r"V45H = ([\d.]+)", SRC["HoseShape"]).group(1),
    "N": re.search(r"SEGMENTS = (\d+)", SRC["HoseShape"]).group(1), "OMEGA": re.search(r"OMEGA = ([\d.]+)", SRC["HoseSwing"]).group(1),
    "ZETA": re.search(r"ZETA = ([\d.]+)", SRC["HoseSwing"]).group(1), "DT": re.search(r"DT = ([\d.]+)", SRC["HoseSwing"]).group(1),
    "G_MIN": re.search(r"G_MIN = ([\d.]+)", SRC["HoseSwing"]).group(1)}
check(m is not None and all(float(x) == float(java_vals[k]) for k, x in zip(java_vals, m.groups())),
      f"the art preview's hose constants match the Java ones ({m.groups() if m else None} vs {list(java_vals.values())})")
check("HS.UP_MAX = .8 * HS.V45D * HS.V45D;" in PREVIEW and "UP_MAX = 0.8 * V45D * V45D;" in SRC["HoseShape"], "the preview caps the dive drag the same way")

print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
