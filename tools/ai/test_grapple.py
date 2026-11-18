#!/usr/bin/env python3
"""GRP-1 grapple cannon - offline checks (card docs/ai/tasks/2026-11-17-grp1-grapple-cannon.md section 4).

- A1: javac harness on the real TetherMath / TetherStep / TetherRegistry / TetherLink (+ WheelVec, WheelFrame,
  WheelBodyState, DeckRegistry, DeckSnapshot): two rigid boxes on water (linear drag tau = 3 s, buoyancy, righting),
  physics step dt, a 20 Hz main-thread beat running the winch / adopting the report / publishing links in the same order
  as GrappleTethers, both inducer orders (reaction one step late).
- A2: source checks on the glue (VsTetherInducer, GrappleTethers, VsPhysics) - mutants of both.
Run: python3 tools/ai/test_grapple.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(cond, msg):
    if cond:
        print("ok  ", msg)
    else:
        print("FAIL", msg)
        FAILS.append(msg)


SRC = {n: (J / p).read_text(encoding="utf-8") for n, p in (
    ("TetherMath", "grapple/TetherMath.java"), ("TetherStep", "grapple/TetherStep.java"),
    ("TetherLink", "vs2/TetherLink.java"), ("TetherReport", "vs2/TetherReport.java"), ("TetherRegistry", "vs2/TetherRegistry.java"),
    ("DeckRegistry", "vs2/DeckRegistry.java"), ("DeckSnapshot", "vs2/DeckSnapshot.java"),
    ("WheelVec", "vehicle/wheel/WheelVec.java"), ("WheelFrame", "vehicle/wheel/WheelFrame.java"),
    ("WheelBodyState", "vehicle/wheel/WheelBodyState.java"))}
PKG = {"TetherMath": "grapple", "TetherStep": "grapple", "TetherLink": "vs2", "TetherReport": "vs2", "TetherRegistry": "vs2",
       "DeckRegistry": "vs2", "DeckSnapshot": "vs2", "WheelVec": "vehicle/wheel", "WheelFrame": "vehicle/wheel",
       "WheelBodyState": "vehicle/wheel"}

HARNESS = r"""
import com.yourname.radaraddon.grapple.*;
import com.yourname.radaraddon.vehicle.wheel.*;
import com.yourname.radaraddon.vs2.*;
import java.util.*;
public class GrappleHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } else System.out.println("ok " + m); }
    static final double G = 9.81, TAU = 3.0;
    static long clock = 1_000_000_000L;

    /** A box hull on water: linear drag (tau), buoyancy spring, righting torque. */
    static final class Body {
        final long id; WheelVec com, comShip, v = WheelVec.ZERO, w = WheelVec.ZERO; double[] q = {0, 0, 0, 1};
        final double m; final double[] I; boolean known = true, fixed = false, drag = true;
        double maxW = 0, maxHeel = 0; boolean finite = true;
        Body(long id, WheelVec com, double m, double lx, double ly, double lz) {
            this.id = id; this.com = com; this.comShip = new WheelVec(1000 * id, 64, 1000 * id); this.m = m;
            I = new double[] {m * (ly * ly + lz * lz) / 12, m * (lx * lx + lz * lz) / 12, m * (lx * lx + ly * ly) / 12};
        }
        WheelFrame R() { return WheelFrame.fromQuaternion(q[0], q[1], q[2], q[3]); }
        WheelBodyState st() {
            double[] inv = known ? new double[] {1 / I[0], 0, 0, 0, 1 / I[1], 0, 0, 0, 1 / I[2]} : null;
            return new WheelBodyState(com, comShip, R(), v, w, m, inv);
        }
        WheelVec world(WheelVec local) { return st().toWorld(local); }
        WheelVec invIW(WheelVec t) { WheelFrame r = R(); WheelVec b = r.unapply(t); return r.apply(new WheelVec(b.x / I[0], b.y / I[1], b.z / I[2])); }
        WheelVec IW(WheelVec x) { WheelFrame r = R(); WheelVec b = r.unapply(x); return r.apply(new WheelVec(b.x * I[0], b.y * I[1], b.z * I[2])); }
        WheelVec up() { return R().apply(WheelVec.UP); }
        double heel() { return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up().y)))); }
        WheelVec envF() {
            double wb = 2 * Math.PI * 0.3;
            WheelVec f = drag ? v.mul(-m / TAU) : WheelVec.ZERO;
            return f.add(new WheelVec(0, -m * wb * wb * com.y - 2 * 0.7 * m * wb * v.y, 0));
        }
        WheelVec envT() {
            double wr = 2 * Math.PI * 0.25, kr = 0.5 * (I[0] + I[2]) * wr * wr;
            WheelVec t = up().cross(WheelVec.UP).mul(kr);
            WheelVec d = IW(w).mul(-1 / TAU);
            return drag ? t.add(d) : t.add(new WheelVec(d.x, 0, d.z));       // without drag keep roll/pitch damping only
        }
        void step(WheelVec f, WheelVec t, double dt) {
            if (fixed) return;
            v = v.add(f.mul(dt / m)); w = w.add(invIW(t).mul(dt)); com = com.add(v.mul(dt));
            double ox = w.x, oy = w.y, oz = w.z, qx = q[0], qy = q[1], qz = q[2], qw = q[3];
            q[0] += 0.5 * dt * (ox * qw + oy * qz - oz * qy); q[1] += 0.5 * dt * (-ox * qz + oy * qw + oz * qx);
            q[2] += 0.5 * dt * (ox * qy - oy * qx + oz * qw); q[3] += 0.5 * dt * (-ox * qx - oy * qy - oz * qz);
            double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]); for (int i = 0; i < 4; i++) q[i] /= n;
            finite &= com.finite() && v.finite() && w.finite() && Double.isFinite(n);
            maxW = Math.max(maxW, w.length()); maxHeel = Math.max(maxHeel, heel());
        }
    }

    static final class Rope { final long id; final WheelVec anchorA, anchorB; double L, speed; long computeShip;
        Rope(long id, WheelVec a, WheelVec b, double L) { this.id = id; anchorA = a; anchorB = b; this.L = L; } }

    /** Ship A = cannon end (or ground when null), ship B = hook end. Main thread at 20 Hz in GrappleTethers order. */
    static final class Sim {
        final Body A, B; final List<Rope> ropes = new ArrayList<>(); double tmax, dt, t = 0, nextMain = 0;
        boolean orderAB = true, fixedA = false, fixedB = false; WheelVec extB = WheelVec.ZERO;
        WheelVec groundA;                                                   // world point when A is ground
        double prevD = Double.NaN, approach = 0; int mainTicks = 0; long reactionsOnFixed = 0;
        Sim(Body a, Body b, double tmax, double dt) { A = a; B = b; this.tmax = tmax; this.dt = dt; TetherRegistry.clear(); DeckRegistry.clear(); }
        Rope rope(WheelVec la, WheelVec lb) {
            WheelVec wa = A == null ? la : A.world(la), wb = B.world(lb);
            Rope r = new Rope(ropes.size() + 1, la, lb, wb.sub(wa).length()); ropes.add(r); return r;
        }
        WheelVec endA(Rope r) { return A == null ? r.anchorA : A.world(r.anchorA); }
        double dist(Rope r) { return B.world(r.anchorB).sub(endA(r)).length(); }
        boolean aFixed() { return A == null || fixedA; }
        void main() {
            mainTicks++;
            for (Rope r : ropes) {
                TetherReport rep = TetherRegistry.reportOf(r.id);
                long age = rep == null ? -1 : clock - rep.nanos();
                boolean stalled = TetherMath.stalled(age);
                double slip = stalled ? Double.NaN : TetherMath.slipped(rep.effectiveLength(), rep.baseLength());
                r.speed = TetherMath.reelSpeed(r.speed, r.L, stalled || TetherMath.payingOut(slip, r.L, r.speed));
                r.L = TetherMath.nextLength(r.L, r.speed, slip);
                int end = TetherMath.computeEnd(aFixed(), fixedB);
                long ship = end == TetherMath.END_HOOK ? B.id : end == TetherMath.END_CANNON ? A.id : 0;
                if (ship != r.computeShip) {
                    if (r.computeShip > 0) { TetherRegistry.withdraw(r.computeShip, r.id); long old = r.computeShip; r.computeShip = 0; if (ship > 0) continue; }
                    r.computeShip = ship;
                }
                if (ship == 0) continue;
                int share = ropes.size();
                TetherLink link;
                if (end == TetherMath.END_HOOK) {
                    link = aFixed() ? new TetherLink(r.id, B.id, r.anchorB, 0, null, endA(r), r.L, r.speed, tmax, share, clock)
                                    : new TetherLink(r.id, B.id, r.anchorB, A.id, r.anchorA, null, r.L, r.speed, tmax, share, clock);
                } else {
                    link = new TetherLink(r.id, A.id, r.anchorA, 0, null, B.world(r.anchorB), r.L, r.speed, tmax, share, clock);
                }
                TetherRegistry.publish(link);
            }
            if (A != null) TetherRegistry.touch(A.id, clock);
            TetherRegistry.touch(B.id, clock);
        }
        double[] inducer(Body x) {
            if (x == null) return null;
            if (x.fixed) { double[] r = TetherRegistry.drainReaction(x.id, clock); if (r != null) for (double v : r) if (v != 0) reactionsOnFixed++; return null; }
            WheelBodyState s = x.st();
            TetherRegistry.publishBody(x.id, s, clock);
            double[] r = TetherRegistry.drainReaction(x.id, clock);
            double[] o = TetherStep.ship(x.id, s, TetherRegistry.links(x.id), clock, dt);
            double[] tot = new double[6];
            if (r != null) for (int i = 0; i < 6; i++) tot[i] += r[i];
            if (o != null) for (int i = 0; i < 6; i++) tot[i] += o[i];
            return tot;
        }
        void step() {
            if (t >= nextMain - 1e-9) { main(); nextMain += 0.05; }
            Body first = orderAB ? A : B, second = orderAB ? B : A;
            double[] f1 = inducer(first), f2 = inducer(second);
            apply(first, f1); apply(second, f2);
            clock += (long) Math.round(dt * 1e9); t += dt;
            double d = dist(ropes.get(0));
            if (!Double.isNaN(prevD)) approach = (prevD - d) / dt;
            prevD = d;
        }
        void apply(Body x, double[] f) {
            if (x == null) return;
            WheelVec F = x.envF(), T = x.envT();
            if (f != null) { F = F.add(new WheelVec(f[0], f[1], f[2])); T = T.add(new WheelVec(f[3], f[4], f[5])); }
            if (x == B) F = F.add(extB);
            x.step(F, T, dt);
        }
        /** Runs until rope 0 is reeled to L_MIN (or maxT s); returns the approach speed then (NaN if never). */
        double reel(double maxT) {
            while (t < maxT) { step(); if (ropes.get(0).L <= TetherMath.L_MIN + 1e-9) return approach; }
            return Double.NaN;
        }
        /** Holds for {@code secs}: {min, max, peak-to-peak over the last 10 s} of rope 0's distance. */
        double[] hold(double secs) {
            double lo = 1e9, hi = -1e9, lo10 = 1e9, hi10 = -1e9, end = t + secs;
            while (t < end) { step(); double d = dist(ropes.get(0)); lo = Math.min(lo, d); hi = Math.max(hi, d);
                if (t > end - 10) { lo10 = Math.min(lo10, d); hi10 = Math.max(hi10, d); } }
            return new double[] {lo, hi, hi10 - lo10};
        }
    }

    static Body hull(long id, double x, double m) {
        double s = Math.cbrt(m / 1e4);                                       // 10 t: 8 x 3 x 4 m, scaled by mass
        return new Body(id, new WheelVec(x, 0, 0), m, 8 * s, 3 * s, 4 * s);
    }
    static Sim pair(double mHook, double mCannon, double tmax, double dt, boolean orderAB) {
        Body a = hull(11, 0, mCannon), b = hull(22, 60, mHook);
        Sim s = new Sim(a, b, tmax, dt); s.orderAB = orderAB;
        s.rope(a.comShip, b.comShip);
        return s;
    }

    public static void main(String[] args) {
        // ---- unit facts ----
        ok(TetherMath.tension(-0.1, 5, 1e5, 1e4, 1e6) == 0 && TetherMath.tension(0.2, -100, 1e5, 1e4, 1e6) == 0, "A1-4 a rope never pushes");
        ok(Math.abs(TetherMath.tcap(100e3, 1e4, 1) - 1e4 * G) < 1e-6 && TetherMath.tcap(100e3, 1e9, 4) == 100e3
           && Math.abs(TetherMath.tcap(400e3, 1e4, 4) - 1e4 * G / 4) < 1e-6 && TetherMath.tcap(100e3, Double.POSITIVE_INFINITY, 2) == 100e3,
           "Tcap = min(Tmax, A_MAX*m_light/n): the level is not shared, the mass bound is");
        double kS = TetherMath.K_SLOW, full = TetherMath.L_MIN + TetherMath.RATE_MAX / kS;
        ok(TetherMath.rate(full + 1e-9) == 2.0 && TetherMath.rate(30) == 2.0 && Math.abs(TetherMath.rate(TetherMath.L_MIN + 1.0 / kS) - 1.0) < 1e-12
           && TetherMath.rate(6.2) == TetherMath.RATE_MIN && TetherMath.RATE_MIN * 5.4 <= 0.3 && TetherMath.rate(full - 1) < 2.0 && kS <= 1 / 5.4 + 1e-9,
           "A1-9 winch slows over the last 2/K_SLOW blocks (2 there, 1 at 1/K_SLOW, RATE_MIN near 6, coast RATE_MIN x 5.4 s <= 0.3); K_SLOW <= 1/5.4 s (A3)");
        ok(TetherMath.reelSpeed(0, 40, false) == TetherMath.RATE_ACCEL * TetherMath.TICK && TetherMath.reelSpeed(2, 40, true) == 0
           && TetherMath.reelSpeed(1.99, 40, false) == 2.0 && TetherMath.reelSpeed(2, 6, false) == 0, "winch ramps up, stops when paused or at 6");
        ok(TetherMath.payingOut(21, 20, 2) && TetherMath.payingOut(20.11, 20, 2) && !TetherMath.payingOut(20.1, 20, 2) && !TetherMath.payingOut(20.004, 20, 0)
           && !TetherMath.payingOut(19.95, 20, 0) && !TetherMath.payingOut(Double.NaN, 20, 0),
           "paying out = slip less this tick's reel longer than the rope (held at the cap while reeling is not)");
        ok(Double.isNaN(TetherMath.slipped(20, 20)) && Double.isNaN(TetherMath.slipped(19.9, 20)) && TetherMath.slipped(21, 20) == 21,
           "only a real slip is adopted by the winch");
        ok(TetherMath.nextLength(20, 2, Double.NaN) == 19.9 && TetherMath.nextLength(6.05, 2, Double.NaN) == 6.0
           && TetherMath.nextLength(4, 2, Double.NaN) == 4 && Math.abs(TetherMath.nextLength(20, 2, 25) - 24.9) < 1e-12
           && Math.abs(TetherMath.nextLength(20, 2, 20.05) - 19.95) < 1e-12 && TetherMath.nextLength(20, 0, 25) == 25 && TetherMath.nextLength(6.05, 2, 6.0) == 6.0,
           "nextLength: not below 6, adopts a slipped length less this tick's reel");
        ok(TetherMath.stalled(-1) && TetherMath.stalled(300_000_000L) && !TetherMath.stalled(50_000_000L), "A1-8 winch pauses on a missing / stale report only");
        ok(Math.abs(TetherMath.extrapolatedLength(10, 2, 0.5) - 9.8) < 1e-12 && Math.abs(TetherMath.extrapolatedLength(10, 2, 0.05) - 9.9) < 1e-12
           && TetherMath.extrapolatedLength(10, 0, 0.5) == 10 && TetherMath.extrapolatedLength(6.1, 2, 0.1) == 6.0, "A1-15 length extrapolated at most 0.1 s");
        ok(TetherMath.breaks(550.01) && !TetherMath.breaks(550.0) && !TetherMath.breaks(100), "A1-16 breaks beyond 550");
        ok(TetherMath.computeEnd(false, false) == TetherMath.END_HOOK && TetherMath.computeEnd(false, true) == TetherMath.END_CANNON
           && TetherMath.computeEnd(true, true) == TetherMath.END_NONE && TetherMath.computeEnd(true, false) == TetherMath.END_HOOK,
           "who computes: hook ship, else cannon ship, else nobody");
        ok(Math.abs(TetherMath.reducedMass(1e-4, 1e-5) - 1 / 1.1e-4) < 1e-6 && TetherMath.reducedMass(1e-4, 0) == 1e4 && TetherMath.reducedMass(0, 0) == 0,
           "reduced mass; a fixed end is infinitely heavy");
        ok(Math.abs(TetherMath.stiffness(1e4, 6, 4) * 4 - TetherMath.stiffness(1e4, 6, 1)) < 1e-6
           && Math.abs(TetherMath.damping(1e4, 6, 8) * 8 - TetherMath.damping(1e4, 6, 1)) < 1e-6
           && Math.abs(TetherMath.swingDamping(1e4, 6, 2) * 2 - TetherMath.swingDamping(1e4, 6, 1)) < 1e-6,
           "n ropes share stiffness and damping (each 1/n)");
        ok(TetherMath.omega(1 / 60.0, true) == 2 * Math.PI && Math.abs(TetherMath.omega(1 / 20.0, true) - 6.0) < 1e-12
           && Math.abs(TetherMath.omega(1 / 60.0, false) - Math.PI) < 1e-12, "omega <= 2 pi, omega*dt <= 0.3, halved without inertia");
        // rotation: an off-centre anchor is lighter along the rope than the hull
        Body e = hull(5, 0, 1e4);
        WheelVec off = e.comShip.add(new WheelVec(0, 2, 3));
        WheelBodyState es = e.st();
        double[] r1 = TetherStep.rope(es, e.comShip, null, null, new WheelVec(10, 0, 0), 9.99, 0, 1e9, 1, 1 / 60.0);
        double[] r2 = TetherStep.rope(es, off, null, null, new WheelVec(10, 2, 3), 9.99, 0, 1e9, 1, 1 / 60.0);
        ok(r1 != null && r2 != null && r2[TetherStep.TENSION] < 0.6 * r1[TetherStep.TENSION] && r2[TetherStep.TENSION] > 0.1 * r1[TetherStep.TENSION],
           "effective mass includes rotation (off-centre anchor pulls softer: " + (r2 == null ? 0 : r2[TetherStep.TENSION]) + " vs " + (r1 == null ? 0 : r1[TetherStep.TENSION]) + ")");
        // A1-6 vector cap: tension + swing damping capped as a vector; reactions scaled with the ship cap
        Body c = hull(6, 0, 1e4); c.v = new WheelVec(0, 0, 8);
        double[] rc = TetherStep.rope(c.st(), c.comShip, null, null, new WheelVec(20, 0, 0), 10.0, 0, 50e3, 1, 1 / 60.0);
        double fc = Math.sqrt(rc[0] * rc[0] + rc[1] * rc[1] + rc[2] * rc[2]);
        ok(fc <= rc[TetherStep.TCAP] * (1 + 1e-9) && Math.abs(rc[2]) > 1, "A1-6 pull + swing damping capped as a vector (" + fc + " <= " + rc[TetherStep.TCAP] + ")");
        TetherRegistry.clear();
        Body sa = hull(31, 0, 1e4), sb = hull(32, 20, 1e6);
        TetherRegistry.publishBody(sb.id, sb.st(), clock);
        Map<Long, TetherLink> two = new LinkedHashMap<>();
        two.put(1L, new TetherLink(1, sa.id, sa.comShip, sb.id, sb.comShip, null, 5, 0, 400e3, 1, clock));
        two.put(2L, new TetherLink(2, sa.id, sa.comShip.add(new WheelVec(0, 0, 1)), sb.id, sb.comShip, null, 5, 0, 400e3, 1, clock));
        double[] tot = TetherStep.ship(sa.id, sa.st(), two, clock, 1 / 60.0);
        double ft = Math.sqrt(tot[0] * tot[0] + tot[1] * tot[1] + tot[2] * tot[2]);
        double[] react = TetherRegistry.drainReaction(sb.id, clock);
        ok(Math.abs(ft - TetherMath.A_MAX_G * G * 1e4) < 1 && react != null && Math.abs(react[0] + tot[0]) < 1e-6 * ft && Math.abs(react[2] + tot[2]) < 1e-6 * ft,
           "A1-6 ship cap: total = A_MAX*m, reactions scaled alike (momentum)");
        // A1-14 stale partner snapshot and A1-17 NaN
        TetherRegistry.clear();
        TetherRegistry.publishBody(sb.id, sb.st(), clock - 400_000_000L);
        Map<Long, TetherLink> one = Map.of(1L, new TetherLink(1, sa.id, sa.comShip, sb.id, sb.comShip, null, 5, 0, 400e3, 1, clock));
        ok(TetherStep.ship(sa.id, sa.st(), one, clock, 1 / 60.0) == null && TetherRegistry.reportOf(1) == null, "A1-14 stale partner snapshot: no pull, no report");
        Map<Long, TetherLink> other = Map.of(1L, new TetherLink(1, sb.id, sa.comShip, 0, null, new WheelVec(50, 0, 0), 5, 0, 400e3, 1, clock));
        ok(TetherStep.ship(sa.id, sa.st(), other, clock, 1 / 60.0) == null, "a link owned by another ship is not computed here");
        ok(TetherStep.rope(sa.st(), new WheelVec(Double.NaN, 0, 0), null, null, new WheelVec(50, 0, 0), 5, 0, 1e5, 1, 1 / 60.0) == null
           && TetherStep.rope(sa.st(), sa.comShip, null, null, new WheelVec(50, 0, 0), Double.NaN, 0, 1e5, 1, 1 / 60.0) == null,
           "A1-17 NaN input: no force");
        // single owner: publishing on the other ship removes the first entry (switch and switch back)
        TetherRegistry.clear();
        TetherRegistry.publish(new TetherLink(9, 31, sa.comShip, 0, null, WheelVec.ZERO, 5, 0, 1e5, 1, clock));
        TetherRegistry.publish(new TetherLink(9, 32, sb.comShip, 0, null, WheelVec.ZERO, 5, 0, 1e5, 1, clock));
        boolean once = TetherRegistry.links(31).isEmpty() && TetherRegistry.links(32).size() == 1;
        TetherRegistry.publish(new TetherLink(9, 31, sa.comShip, 0, null, WheelVec.ZERO, 5, 0, 1e5, 1, clock));
        ok(once && TetherRegistry.links(32).isEmpty() && TetherRegistry.links(31).size() == 1, "one owner per rope id, also when switching back");
        // reactions not drained for > 100 ms are dropped, not applied as a batch
        TetherRegistry.clear();
        TetherRegistry.publishBody(sb.id, sb.st(), clock);
        TetherRegistry.drainReaction(sb.id, clock);
        TetherRegistry.addReaction(sb.id, new WheelVec(1000, 0, 0), sb.com, clock);
        ok(TetherRegistry.drainReaction(sb.id, clock + 200_000_000L) == null, "reactions waiting > 100 ms are dropped");
        TetherRegistry.touch(77, clock);
        ok(TetherRegistry.active(77, clock + 1_000_000_000L) && !TetherRegistry.active(77, clock + 4_000_000_000L) && !TetherRegistry.active(78, clock),
           "idle ships: active for 3 s after the main thread touched them");

        // ---- A1-1 / 5 / 11: reel 60 -> 6 and hold, absolute masses, both orders, three step sizes ----
        double[][] cases = {{1e4, 1e5, 100e3}, {1e5, 1e5, 100e3}, {1e5, 1e4, 100e3}, {2e6, 2e6, 50e3}};
        for (double dt : new double[] {1 / 60.0, 1 / 30.0, 1 / 20.0}) {
            for (double[] k : cases) for (boolean ab : new boolean[] {true, false}) {
                Sim s = pair(k[0], k[1], k[2], dt, ab);
                double v = s.reel(k[0] == 2e6 ? 900 : 200);
                double[] h = s.hold(30);
                String tag = String.format("dt=1/%.0f hook %.0ft cannon %.0ft %s", 1 / dt, k[0] / 1e3, k[1] / 1e3, ab ? "AB" : "BA");
                ok(!Double.isNaN(v) && v <= 0.3, "A1-1 " + tag + ": arrives at <= 0.3 m/s (" + v + ")");
                ok(h[0] >= 5 && h[1] <= 6.5, "A1-1 " + tag + ": holds in [5, 6.5] (" + h[0] + ".." + h[1] + ")");
                ok(h[2] < 0.2 && s.A.finite && s.B.finite, "A1-5 " + tag + ": no oscillation, last 10 s p2p " + h[2]);
            }
        }
        // A1-8 hard rope (Tmax binding, 2000 t each, 50 kN): held at the cap on every physics step while reeling - no 0 / Tcap
        // square wave, no winch restarts - at all three step sizes; sampled per step, not per main tick (A-review items 1, 2)
        for (double dt : new double[] {1 / 60.0, 1 / 30.0, 1 / 20.0}) {
            Sim hr = pair(2e6, 2e6, 50e3, dt, true);
            double sum = 0, lo = 1e9, lastSpeed = -1, d10 = Double.NaN; int n = 0, restarts = 0;
            while (hr.t < 60) {
                hr.step();
                Rope r0 = hr.ropes.get(0);
                if (hr.t <= 10) continue;
                if (Double.isNaN(d10)) d10 = hr.dist(r0);
                TetherReport rp = TetherRegistry.reportOf(1);
                if (rp == null) continue;
                double f = rp.tension() / rp.tcap(); sum += f; lo = Math.min(lo, f); n++;
                if (lastSpeed > 0 && r0.speed < lastSpeed - 1e-9 && r0.L > 20) restarts++;
                lastSpeed = r0.speed;
            }
            double close = (d10 - hr.dist(hr.ropes.get(0))) / (hr.t - 10);
            ok(n > 100 && sum / n >= 0.9 && restarts == 0 && close >= 0.135,
               String.format("A1-8 dt=1/%.0f hard rope at the cap: mean %.3f Tcap per step (>= 0.9), lowest %.3f, winch restarts %d, closing %.3f m/s (theory 0.15)",
                             1 / dt, sum / Math.max(1, n), lo, restarts, close));
        }
        // ---- A1-2 displacement ratio: centre anchors, no drag, inverse to mass ----
        for (boolean ab : new boolean[] {true, false}) {
            Sim s = pair(2e4, 2e5, 400e3, 1 / 60.0, ab); s.A.drag = false; s.B.drag = false;
            WheelVec a0 = s.A.com, b0 = s.B.com;
            while (s.ropes.get(0).L > 30) s.step();
            double ra = s.A.com.sub(a0).length(), rb = s.B.com.sub(b0).length();
            ok(Math.abs(rb / ra / 10.0 - 1) < 0.1, "A1-2 " + (ab ? "AB" : "BA") + ": light/heavy displacement = mass ratio 10 (" + rb / ra + ")");
        }
        // ---- A1-3 off-centre anchor (3 m out, 2 m up) on a 10 t hull, 60 Hz and 20 Hz ----
        for (double dt : new double[] {1 / 60.0, 1 / 20.0}) {
            Body a = hull(11, 0, 1e5), b = hull(22, 60, 1e4);
            Sim s = new Sim(a, b, 100e3, dt);
            s.rope(a.comShip.add(new WheelVec(0, 1, 0)), b.comShip.add(new WheelVec(0, 2, 3)));
            double v = s.reel(200);
            double[] h = s.hold(30);
            ok(b.finite && a.finite && b.maxW < 3 && b.maxHeel < 30 && !Double.isNaN(v),
               "A1-3 dt=1/" + Math.round(1 / dt) + " off-centre: finite, |w| " + b.maxW + " < 3, heel " + b.maxHeel + " < 30");
            ok(b.w.length() < 0.05, "A1-3 dt=1/" + Math.round(1 / dt) + " off-centre: settles (|w| " + b.w.length() + ")");
        }
        // ---- A1-7 dragged 50 m away by outside force, then let go: no rubber band ----
        {
            Sim s = pair(2e4, 2e4, 100e3, 1 / 60.0, true);
            s.reel(200); s.hold(5);
            s.extB = new WheelVec(3 * TetherMath.tcap(100e3, 2e4, 1), 0, 0);
            double d0 = s.dist(s.ropes.get(0));
            while (s.dist(s.ropes.get(0)) < d0 + 50 && s.t < 400) s.step();
            s.extB = WheelVec.ZERO;
            double paid = s.ropes.get(0).L;
            double worst = 0, end = s.t + 15;
            while (s.t < end) { s.step(); worst = Math.max(worst, s.approach); }
            ok(paid > d0 + 40 && worst <= TetherMath.RATE_MAX + 0.5, "A1-7 slip: rope paid out to " + paid + ", comes back at <= 2.5 m/s (" + worst + ")");
        }
        // ---- A1-10 four and eight ropes on one light hull (and eight at a 1/20 s step: damping must be shared) ----
        for (int n : new int[] {4, 8, -8}) {
            double dtn = n < 0 ? 1 / 20.0 : 1 / 60.0; n = Math.abs(n);
            Body a = hull(11, 0, 1e5), b = hull(22, 60, 1e4);
            Sim s = new Sim(a, b, 100e3, dtn);
            for (int i = 0; i < n; i++) { double z = -1.5 + 3.0 * i / (n - 1); s.rope(a.comShip.add(new WheelVec(0, 0, z)), b.comShip.add(new WheelVec(0, 0, z))); }
            double maxF = 0;
            double v = Double.NaN;
            while (s.t < 200) { s.step(); double f = 0; for (Rope r : s.ropes) { TetherReport rp = TetherRegistry.reportOf(r.id); if (rp != null) f += rp.tension(); }
                maxF = Math.max(maxF, f); if (s.ropes.get(0).L <= TetherMath.L_MIN + 1e-9) { v = s.approach; break; } }
            double[] h = s.hold(30);
            String tg = n + " ropes dt=1/" + Math.round(1 / dtn);
            ok(!Double.isNaN(v) && v <= 0.3 && h[0] >= 5 && h[1] <= 6.5 && h[2] < 0.2 && b.finite,
               "A1-10 " + tg + ": arrives " + v + ", holds " + h[0] + ".." + h[1] + ", p2p " + h[2]);
            ok(maxF <= TetherMath.A_MAX_G * G * 1e4 * 1.0001, "A1-10 " + tg + ": total pull " + maxF + " <= A_MAX*m");
        }
        // ---- A1-12 ground end, and a static cannon ship (fixed point, no reaction) ----
        {
            Body b = hull(22, 60, 1e4);
            Sim s = new Sim(null, b, 100e3, 1 / 60.0);
            s.rope(new WheelVec(0, 0, 0), b.comShip);
            double v = s.reel(200); double[] h = s.hold(30);
            ok(!Double.isNaN(v) && v <= 0.3 && h[0] >= 5 && h[1] <= 6.5, "A1-12 ground end: pulled in (" + v + ", " + h[0] + ".." + h[1] + ")");
            Body a2 = hull(11, 0, 1e5), b2 = hull(22, 60, 1e4);
            Sim st = new Sim(a2, b2, 100e3, 1 / 60.0); st.fixedA = true; a2.fixed = true;
            st.rope(a2.comShip, b2.comShip);
            double v2 = st.reel(200); double[] h2 = st.hold(30);
            ok(!Double.isNaN(v2) && v2 <= 0.3 && h2[0] >= 5 && h2[1] <= 6.5 && st.reactionsOnFixed == 0 && a2.com.x == 0,
               "A1-12 static cannon ship: fixed point, no reaction (" + st.reactionsOnFixed + ")");
        }
        // ---- A1-13 static hook ship: the cannon ship computes and hauls itself over ----
        {
            Body a = hull(11, 0, 1e4), b = hull(22, 60, 1e5);
            Sim s = new Sim(a, b, 100e3, 1 / 60.0); s.fixedB = true; b.fixed = true;
            s.rope(a.comShip, b.comShip);
            double v = s.reel(200); double[] h = s.hold(30);
            ok(!Double.isNaN(v) && v <= 0.3 && h[0] >= 5 && h[1] <= 6.5 && a.com.x > 50 && b.com.x == 60,
               "A1-13 static hook ship: cannon ship hauls itself over (x " + a.com.x + ")");
        }
        // ---- switch: the hook ship anchors (static) mid-reel and weighs again: never both ends at once ----
        {
            Sim s = pair(2e4, 2e5, 100e3, 1 / 60.0, true);
            int both = 0;
            while (s.t < 60) {
                s.fixedB = s.t > 10 && s.t < 20; s.B.fixed = s.fixedB;
                s.step();
                if (!TetherRegistry.links(s.A.id).isEmpty() && !TetherRegistry.links(s.B.id).isEmpty()) both++;
            }
            ok(both == 0 && s.A.finite && s.B.finite, "computing end switches and back without both ends computing (" + both + " steps)");
        }
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTANTS = [
    ("TetherMath", "damping dropped", "return mEff > 0.0 ? 2.0 * ZETA * mEff * omega / Math.max(1, n) : 0.0;", "return 0.0;"),
    ("TetherStep", "rotation left out of the effective mass", "double invA = TetherMath.pointInvMass(self.mass(), armA.dot(self.applyInvInertia(armA)));", "double invA = TetherMath.pointInvMass(self.mass(), 0.0);"),
    ("TetherMath", "rope pushes", "if (!(s > 0.0) || !(k > 0.0)) return 0.0;", "if (!(k > 0.0)) return 0.0;"),
    ("TetherStep", "reaction not scaled with the ship cap", "new WheelVec(-r[FX] * scale, -r[FX + 1] * scale, -r[FX + 2] * scale)", "new WheelVec(-r[FX], -r[FX + 1], -r[FX + 2])"),
    ("TetherStep", "no vector cap", "f = f.mul(TetherMath.capScale(f.length(), cap));", ""),
    ("TetherMath", "no stale pause", "return reportAgeNanos < 0 || reportAgeNanos > REPORT_STALE_NANOS;", "return false;"),
    ("TetherMath", "no slow-down", "return Math.max(RATE_MIN, Math.min(RATE_MAX, K_SLOW * (length - L_MIN)));", "return RATE_MAX;"),
    ("TetherMath", "no slip", "return Math.max(length, distance - tcap / k);", "return length;"),
    ("TetherMath", "no share in stiffness", "return mEff > 0.0 ? mEff * omega * omega / Math.max(1, n) : 0.0;", "return mEff > 0.0 ? mEff * omega * omega : 0.0;"),
    ("TetherMath", "no share in damping", "return mEff > 0.0 ? 2.0 * ZETA * mEff * omega / Math.max(1, n) : 0.0;", "return mEff > 0.0 ? 2.0 * ZETA * mEff * omega : 0.0;"),
    ("TetherMath", "mass bound not shared", "A_MAX_G * G * lighterMass / Math.max(1, n)", "A_MAX_G * G * lighterMass"),
    ("TetherRegistry", "stale snapshot used", "return s == null || now - s.nanos() > BODY_STALE_NANOS ? null : s.state();", "return s == null ? null : s.state();"),
    ("TetherMath", "computing end not switched", "if (!hookFixed) return END_HOOK;", "if (true) return END_HOOK;"),
    ("TetherMath", "breaks at 550", "return distance > BREAK_DISTANCE;", "return distance >= BREAK_DISTANCE;"),
    ("TetherRegistry", "two owners", "if (prev != null && prev != link.computeShip) withdraw(prev, link.id);", ""),
    ("TetherStep", "stretch rate ignores the winch", "rel.dot(dir) + Math.max(0.0, reel)", "rel.dot(dir)"),
    ("TetherMath", "no ramp-up", "return Math.min(rate(length), Math.max(0.0, speed) + RATE_ACCEL * TICK);", "return rate(length);"),
    ("TetherRegistry", "reaction batch applied", "return last != null && now - last > REACTION_GAP_NANOS ? null : out;", "return out;"),
    ("TetherMath", "report length adopted without a slip", "return Double.isFinite(effective) && Double.isFinite(base) && effective > base + 1.0e-6 ? effective : Double.NaN;", "return effective;"),
    ("TetherMath", "winch keeps reeling while paid out", "return Double.isFinite(slipped) && slipped - Math.max(0.0, speed) * TICK > length + PAYOUT_EPS;", "return false;"),
    ("TetherMath", "held at the cap counted as paying out", "slipped - Math.max(0.0, speed) * TICK > length + PAYOUT_EPS", "slipped > length"),
    ("TetherMath", "slip adopted without this tick's reel", "return Double.isFinite(slipped) ? Math.max(next, slipped - reel) : next;", "return Double.isFinite(slipped) ? Math.max(next, slipped) : next;"),
    ("TetherMath", "length extrapolated without limit", "double ahead = Math.max(0.0, Math.min(MAX_EXTRAPOLATE, ageSeconds));", "double ahead = Math.max(0.0, ageSeconds);"),
]


GLUE = {n: (J / p).read_text(encoding="utf-8") for n, p in (
    ("VsTetherInducer", "vs2/VsTetherInducer.java"), ("GrappleTethers", "grapple/GrappleTethers.java"),
    ("VsPhysics", "vs2/VsPhysics.java"), ("TetherStep", "grapple/TetherStep.java"), ("GrappleCommands", "grapple/GrappleCommands.java"))}
PINNED = ["vs2/CraneLoadRegistry.java", "vs2/CraneLoadLink.java", "vs2/CraneLoadStep.java", "vs2/VsCraneLoadInducer.java",
          "vs2/VsDeckInducer.java", "vs2/DeckRegistry.java", "crane/CraneRopeMath.java"]


def glue_checks(g):
    """A2: (ok, message) pairs on the glue sources."""
    ind, gt, vp, st = g["VsTetherInducer"], g["GrappleTethers"], g["VsPhysics"], g["TetherStep"]
    tick = gt[gt.index("private static void tick("):gt.index("static Vec3 world(")]
    lt = gt[gt.index("public static void onLevelTick("):gt.index("private static void tick(")]
    return [
        ("s.getAttachment(VsTetherInducer.class)" in ind and "s.setAttachment(VsTetherInducer.class, created)" in ind,
         "inducer attached with getOrCreate (getAttachment / setAttachment, not saved)"),
        ("if (isStatic || body == null) return;" in ind and ind.index("drainReaction(id, now)") < ind.index("if (isStatic || body == null) return;"),
         "static ship: reactions drained and dropped, nothing pulled"),
        ("for (double v : r) if (!Double.isFinite(v)) return;" in ind, "inducer applies only finite forces"),
        ("catch (Throwable t)" in ind and "ERRORS.getAndIncrement() < 5" in ind, "physics errors logged, first 5 only"),
        ("VsWheelInducer.physicsDt(now)" in ind, "step length from VS config (physicsDt)"),
        ("INERTIA_NANOS" in ind and "VsWheelInducer.invInertia(physShip)" in ind and "now - inertiaAt > INERTIA_NANOS" in ind,
         "inverse inertia cached about once a second"),
        ("if (!TetherRegistry.active(id, now)) return;" in ind, "idle inducer returns before reading the body"),
        ("public static VsTetherInducer tetherController(" in vp and "public static boolean isStaticNow(" in vp,
         "VsPhysics: tetherController entry, isStaticNow public"),
        ("org.valkyrienskies" not in st and "net.minecraft" not in st, "TetherStep stays pure (the simulator runs it)"),
        ("shipAt(" not in gt, "main thread never calls shipAt"),
        ("applyForce" not in gt and "applyForce" not in g["GrappleCommands"], "main thread never applies forces"),
        ("pointToWorld" not in tick and "(gameTime + t.id) % 20 == 0" in tick and "!t.wasFixedA || refresh" in tick
         and "long gameTime = level.getGameTime();" in gt and "ticks++" not in gt,
         "main thread: world points only when an end becomes fixed or every 20 ticks"),
        ("VsPhysics.loadedShipById(level, t.shipA)" in tick and "VsPhysics.loadedShipById(level, t.shipB)" in tick
         and 'remove(t.id, "ship unloaded or missing")' in tick, "ships by cached id; missing / unloaded ship lets go"),
        ("GONE.add(id)" in gt and "VsPhysics.onShipDeleting(" in gt and "VsPhysics.onShipPooled(" in gt
         and 'remove(t.id, "ship deleted or pooled")' in gt and "TetherRegistry.forgetShip(ship)" in gt,
         "deleted / pooled ships: queued from any thread, rope let go, ship forgotten"),
        ("!VsPhysics.wake(sa) || VsPhysics.isStaticNow(sa)" in tick and "!VsPhysics.wake(sb) || VsPhysics.isStaticNow(sb)" in tick,
         "fixed end = wake false or VS static"),
        ("TetherMath.computeEnd(fixedA, fixedB)" in tick and "TetherRegistry.withdraw(t.computeShip, t.id)" in tick
         and "publish = ship <= 0;" in tick, "computing end switch: withdraw first, publish a tick later"),
        (tick.index("TetherMath.stalled(age)") < tick.index("TetherMath.slipped(") < tick.index("TetherMath.reelSpeed(")
         < tick.index("TetherMath.nextLength(") and "TetherMath.payingOut(slip, t.length, t.speed)" in tick,
         "winch order: stale pause, real slip only, restart while paid out, next length"),
        ("TetherMath.breaks(t.distance)" in tick, "rope breaks beyond 550"),
        ("TETHERS.size() >= TetherMath.MAX_TETHERS" in gt, "server-wide limit of 64"),
        (lt.index("VsPhysics.isLiveLevel(level)") < lt.index("GONE.poll()") < lt.index("TETHERS.isEmpty()"),
         "deleted / pooled ship queue drained every tick, also with no rope (a reused id must not drop a new rope)"),
        ('shipA > 0 && shipA == shipB' in gt, "both ends on one ship refused"),
        ("TETHERS.clear();" in gt and "TetherRegistry.clear();" in gt and "ServerStoppedEvent" in gt, "server stop clears both tables"),
        (gt.count("VsPhysics.isLiveLevel(level)") >= 2, "live level checked before ticking and adding"),
        ("TetherRegistry.touch(t.shipA, now)" in tick and "TetherRegistry.touch(t.shipB, now)" in tick
         and "VsPhysics.tetherController(sa)" in tick and "VsPhysics.tetherController(sb)" in tick,
         "both moving ends get an inducer and are marked active"),
    ]


BA = {n: (J / p).read_text(encoding="utf-8") for n, p in (
    ("Hook", "grapple/GrappleHookProjectile.java"), ("Cannons", "grapple/GrappleCannons.java"), ("Breech", "grapple/GrappleBreechBlock.java"),
    ("BarrelBE", "grapple/GrappleBarrelBlockEntity.java"), ("Material", "grapple/GrappleMaterial.java"), ("Barrel", "grapple/GrappleBarrelBlock.java"),
    ("Bridge", "cannon/naval/NavalCbcBridge.java"), ("Chunks", "WeaponFlightChunkSupport.java"), ("Tethers", "grapple/GrappleTethers.java"),
    ("Mod", "RadarAddonMod.java"), ("Mixin", "mixin/cbc/MixinBigCannonNavalMunition.java"))}
RESD = ROOT / "src/main/resources/data/radaraddon"


def method_body(src, head):
    """Text of the method that starts at head, through its closing brace (brace count; no braces in strings there)."""
    i = src.index(head)
    j = src.index("{", i)
    depth = 0
    for k in range(j, len(src)):
        depth += {"{": 1, "}": -1}.get(src[k], 0)
        if depth == 0:
            return src[i:k + 1]
    raise ValueError(head)


def order_in(text, *parts):
    idx = [text.find(x) for x in parts]
    return all(i >= 0 for i in idx) and idx == sorted(idx)


def strip_strings(src):
    """Code without the package line, comments and string literals (a mixin names the bridge it reflects on in a string)."""
    src = re.sub(r"^package [\w.]+;", "", src, flags=re.M)
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    src = re.sub(r"//[^\n]*", "", src)
    return re.sub(r'"(?:\\.|[^"\\])*"', '""', src)


def ba_checks(g):
    """B-a (card 3.2, B1 source items): (ok, message) pairs."""
    hook, can, br, mod = g["Hook"], g["Cannons"], g["Breech"], g["Mod"]
    pen = hook[hook.index("calculateBlockPenetration("):hook.index("onImpactFluid(")]
    return [
        ("public InteractionResult onWrenched(" in br and "public InteractionResult onSneakWrenched(" in br and br.count("return InteractionResult.PASS;") >= 2,
         "B1 wrench does nothing to the breech (no swap, no mechanism handed out)"),
        ("GrappleCannons.loadable(info.state()) && super.canLoadBlock(info)" in g["BarrelBE"] and "instanceof GrappleHookBlock" in can,
         "B1 the grapple barrel loads only the hook"),
        ("public static boolean refusesHook(@Nullable Block munition, @Nullable Block host) {\n\t\treturn com.yourname.radaraddon.grapple.GrappleCannons.isHook(munition)\n"
         "\t\t\t\t&& !com.yourname.radaraddon.grapple.GrappleCannons.isGrappleBlock(host);" in g["Bridge"]
         and "grapple" not in method_body(g["Bridge"], "public static boolean isNavalMunition(")
         and "grapple" not in method_body(g["Bridge"], "public static boolean isNavalBlock("),
         "B1 the hook goes into a grapple barrel / breech only - no CBC cannon, no naval tube (own rule; review r2 item 4)"),
        ('radar$hookRule = bridge.getMethod("refusesHook", Block.class, Block.class);' in g["Mixin"]
         and "if (radar$refusesHook(munition, host)) {\n\t\t\treturn true;\n\t\t}\n\t\tif (!radar$isNavalMunition(munition)) {" in g["Mixin"]
         and "method.invoke(null, munition, host)" in g["Mixin"] and "com.yourname" not in strip_strings(g["Mixin"]),
         "B1 the loading mixin asks the hook rule before the naval rule's early return (existing mixin, reflection only)"),
        ("GrappleCannons.bind(level, poce, cannon, hook)" in g["Bridge"] and "!isGrappleCannon(cannon)" in can,
         "B1 bound at fire; a hook fired by anything but a grapple cannon is discarded"),
        ("catch (RuntimeException e)" in can and "e.printStackTrace();" in can and "hook.discard();" in can, "bind logs its own failure with the stack and drops the hook"),
        ("if (this.level().isClientSide() || this.anchored()) return stop;" in pen and pen.index("isClientSide()") < pen.index("GrappleCannons.anchor("),
         "B1 hit, anchoring and binding on the server only"),
        ("OwnShipCbcBridge.transparent(this, cell)" in pen and pen.index("transparent(") < pen.index("GrappleCannons.anchor("), "B1 own ship passed through before anchoring"),
        ("!this.bound && ++this.serverTicks > 1" in hook and "GrappleCannons.unbound(this);" in hook, "B1 an unbound hook discards itself on its first server tick"),
        ("GrappleCannons.MISS_RANGE * GrappleCannons.MISS_RANGE" in hook and "MISS_RANGE = 500.0" in can, "B1 a miss beyond 500 blocks"),
        ('GrappleCannons.miss(this, "into water")' in hook, "B1 water without a ship is a miss (user 11-17)"),
        ("public boolean shouldBeSaved() {\n\t\treturn false;" in hook and "public boolean canLingerInGround() {\n\t\treturn true;" in hook,
         "B1 never saved; not dropped after 400 ticks in ground"),
        ("super.shoot(x, y, z, GrappleCannons.MUZZLE_SPEED, inaccuracy)" in hook and "MUZZLE_SPEED = 20.0F" in can, "B1 muzzle speed 20 blocks/tick from the hook"),
        ("hook.anchored()" in g["Chunks"] and "instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile hook) return hook.anchored();" in g["Chunks"],
         "B1 an anchored hook drops its chunk ticket and is not pulled back on unload"),
        ("GrappleMaterial.get()" in g["Barrel"] and "GrappleMaterial.get()" in br and "GrappleMaterial" not in mod[mod.index("public RadarAddonMod()"):mod.index("public RadarAddonMod()") + 4000],
         "material first touched in the block suppliers, not the mod constructor"),
        ('remove(t.id, "the hooked block was knocked out")' in g["Tethers"] and "(gameTime + t.id) % 20 == 0 && blockGone(level, t.hookBlock)" in g["Tethers"],
         "B1 the hooked block knocked out lets go (polled every 20 ticks)"),
        ('remove(t.id, "hook gone")' in g["Tethers"] and "GrappleTethers.hookGone(hook.getUUID()" in can and "hook.discard();" in g["Tethers"],
         "hook gone lets go of the rope; a rope let go loses its hook"),
        ("GrappleTethers.releaseCannon(cannonId" in can, "B1 one cannon, one rope: firing again lets go of the old one"),
        (order_in(method_body(can, "public static void bind("), "GrappleTethers.releaseCannon(cannonId", "SHOTS.values().removeIf(s -> s.cannon().equals(cannonId));",
                  "GrappleTethers.count() + SHOTS.size() >= TetherMath.MAX_TETHERS"),
         "a cannon's own old rope and shot go before the limit check (B-a review r1 low 1)"),
        (order_in(method_body(br, "public boolean onInteractWhileAssembled("), "held instanceof BigCannonMunitionBlock && !GrappleCannons.isHook(held)",
                  "return false;", "return super.onInteractWhileAssembled("),
         "by hand through the breech only the hook goes in - CBC takes the item even when the barrel refuses it (B-a review r1 medium 3)"),
        ("public void onRemovedFromWorld() {" in hook and "super.onRemovedFromWorld();" in method_body(hook, "public void onRemovedFromWorld(")
         and "GrappleCannons.hookGone(this, why == null ? Entity.RemovalReason.UNLOADED_TO_CHUNK : why);" in method_body(hook, "public void onRemovedFromWorld("),
         "every way out of the world clears the hook's shot - a chunk unload never calls remove() (B-a review r1 medium 1)"),
        ("GrappleTethers.count() + SHOTS.size() >= TetherMath.MAX_TETHERS" in can, "B1 at the limit the hook is discarded with a notice"),
        ("this.anchoredAt = world;" in hook and hook.count("this.settleAnchor();") >= 2,
         "B1 the hook stays on its anchor in the tick it hits (CBC's queued move to the hit undone; B1 run: 17.5 blocks past the hull)"),
    ]


BA_MUTANTS = [
    ("Breech", "the breech lets any munition be taken by hand", "if (held instanceof BigCannonMunitionBlock && !GrappleCannons.isHook(held)) {", "if (false) {"),
    ("Hook", "an unloaded hook keeps its shot", "GrappleCannons.hookGone(this, why == null ? Entity.RemovalReason.UNLOADED_TO_CHUNK : why);", ""),
    ("Cannons", "the limit checked before the cannon's own rope goes", '\t\t\tUUID cannonId = poce.getUUID();\n\t\t\tGrappleTethers.releaseCannon(cannonId, "the cannon fired again");\n\t\t\tSHOTS.values().removeIf(s -> s.cannon().equals(cannonId));\n\t\t\tif (GrappleTethers.count() + SHOTS.size() >= TetherMath.MAX_TETHERS) {\n\t\t\t\trefuse(level, hook, poce, "message.radaraddon.grapple.limit");\n\t\t\t\treturn;\n\t\t\t}\n', '\t\t\tif (GrappleTethers.count() + SHOTS.size() >= TetherMath.MAX_TETHERS) {\n\t\t\t\trefuse(level, hook, poce, "message.radaraddon.grapple.limit");\n\t\t\t\treturn;\n\t\t\t}\n\t\t\tUUID cannonId = poce.getUUID();\n\t\t\tGrappleTethers.releaseCannon(cannonId, "the cannon fired again");\n\t\t\tSHOTS.values().removeIf(s -> s.cannon().equals(cannonId));\n'),
    ("Bridge", "a naval tube takes the hook", "&& !com.yourname.radaraddon.grapple.GrappleCannons.isGrappleBlock(host);",
     "&& !(com.yourname.radaraddon.grapple.GrappleCannons.isGrappleBlock(host) || NavalCannonIds.isNavalBlock(host));"),
    ("Bridge", "the hook rides the naval rule again", "return NavalCannonIds.isNavalMunition(block);",
     "return NavalCannonIds.isNavalMunition(block) || com.yourname.radaraddon.grapple.GrappleCannons.isHook(block);"),
    ("Mixin", "mixin skips the hook rule", "if (radar$refusesHook(munition, host)) {\n\t\t\treturn true;\n\t\t}\n", ""),
    ("Breech", "wrench swaps the breech", "public InteractionResult onWrenched(BlockState state, UseOnContext context) {\n\t\treturn InteractionResult.PASS;", "public InteractionResult onWrenched(BlockState state, UseOnContext context) {\n\t\treturn super.onWrenched(state, context);"),
    ("BarrelBE", "barrel loads anything", "GrappleCannons.loadable(info.state()) && super.canLoadBlock(info)", "super.canLoadBlock(info)"),
    ("Hook", "client anchors too", "if (this.level().isClientSide() || this.anchored()) return stop;", "if (this.anchored()) return stop;"),
    ("Hook", "unbound hook flies", "if (!this.bound && ++this.serverTicks > 1) {", "if (false) {"),
    ("Hook", "hook saved", "public boolean shouldBeSaved() {\n\t\treturn false;", "public boolean shouldBeSaved() {\n\t\treturn true;"),
    ("Cannons", "any cannon binds", "!isGrappleCannon(cannon)", "false"),
    ("Chunks", "anchored hook keeps its ticket", "instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile hook) return hook.anchored();", "instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile hook) return false;"),
    ("Cannons", "two ropes per cannon", "GrappleTethers.releaseCannon(cannonId", "java.util.Objects.requireNonNull(cannonId"),
    ("Hook", "hook left where CBC moved it", "this.anchoredAt = world;", ""),
]


GLUE_MUTANTS = [
    ("VsTetherInducer", "static ship applies reactions", "if (isStatic || body == null) return;", "if (body == null) return;"),
    ("VsTetherInducer", "no idle early exit", "if (!TetherRegistry.active(id, now)) return;", ""),
    ("GrappleTethers", "VS static not a fixed end", "!VsPhysics.wake(sb) || VsPhysics.isStaticNow(sb)", "!VsPhysics.wake(sb)"),
    ("GrappleTethers", "no handover gap", "publish = ship <= 0;", "publish = true;"),
    ("GrappleTethers", "no limit", "TETHERS.size() >= TetherMath.MAX_TETHERS", "false"),
    ("GrappleTethers", "stop keeps registry", "TetherRegistry.clear();", ""),
    ("GrappleTethers", "pooled ship ignored", "VsPhysics.onShipPooled(", "java.util.Objects.requireNonNull("),
    ("GrappleTethers", "no break check", "TetherMath.breaks(t.distance)", "false"),
    ("GrappleTethers", "winch ignores pay-out", "stalled || TetherMath.payingOut(slip, t.length, t.speed)", "stalled"),
    ("GrappleTethers", "gone queue left while no rope", "!VsPhysics.isLiveLevel(level)) return;\n\t\t// drain", "!VsPhysics.isLiveLevel(level) || TETHERS.isEmpty()) return;\n\t\t// drain"),
]


def run(sources):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        files = []
        for name, src in sources.items():
            d = t / "com/yourname/radaraddon" / PKG[name]
            d.mkdir(parents=True, exist_ok=True)
            (d / f"{name}.java").write_text(src, encoding="utf-8")
            files.append(str(d / f"{name}.java"))
        (t / "GrappleHarness.java").write_text(HARNESS, encoding="utf-8")
        files.append(str(t / "GrappleHarness.java"))
        ann = t / "javax/annotation"
        ann.mkdir(parents=True, exist_ok=True)
        (ann / "Nullable.java").write_text("package javax.annotation; public @interface Nullable {}", encoding="utf-8")
        files.append(str(ann / "Nullable.java"))
        r = subprocess.run([javac, "-nowarn", "-d", str(t / "out")] + files, capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-800:]
        return subprocess.run([java, "-cp", str(t / "out"), "GrappleHarness"], capture_output=True, text=True, timeout=900).stdout


def main():
    quick = "--quick" in sys.argv
    out = run(SRC)
    if out is None:
        print("skip: no javac/java")
    else:
        for line in out.splitlines():
            if line.startswith(("FAIL", "compile")) or "--verbose" in sys.argv:
                print("  harness", line)
        check("HARNESS fails=0" in out, "A1 physics harness passes (real TetherMath / TetherStep / TetherRegistry)")
        if not quick:
            for file, name, a, b in MUTANTS:
                check(SRC[file].count(a) == 1, "mutant site present: " + name)
                m = dict(SRC)
                m[file] = SRC[file].replace(a, b)
                res = run(m)
                check(res is not None and "HARNESS fails=0" not in res, "mutant caught: " + name)
    for ok_, msg in glue_checks(GLUE):
        check(ok_, "A2 " + msg)
    for file, name, a, b in GLUE_MUTANTS:
        check(GLUE[file].count(a) >= 1, "glue mutant site present: " + name)
        m = dict(GLUE)
        m[file] = GLUE[file].replace(a, b)
        check(not all(ok_ for ok_, _ in glue_checks(m)), "glue mutant caught: " + name)
    for ok_, msg in ba_checks(BA):
        check(ok_, "B-a " + msg)
    for file, name, a, b in BA_MUTANTS:
        check(BA[file].count(a) >= 1, "B-a mutant site present: " + name)
        m = dict(BA)
        m[file] = BA[file].replace(a, b)
        check(not all(ok_ for ok_, _ in ba_checks(m)), "B-a mutant caught: " + name)
    import json as _json
    props = _json.loads((RESD / "munition_properties/projectiles/grapple_hook.json").read_text(encoding="utf-8"))
    check(props["added_charge_power"] == 4 and props["deflection"] == 0.0 and props["can_squib"] is False and props["entity_damage"] == 0.0,
          "B-a hook properties: a small bang (4), no skipping off water (deflection 0), no squib, no damage")
    tag = _json.loads((RESD / "tags/entity_types/chunkload_weapons.json").read_text(encoding="utf-8"))
    check("radaraddon:grapple_hook" in tag["values"], "B-a the flying hook takes async chunk tickets (chunkload_weapons)")
    base = subprocess.run(["git", "-C", str(ROOT), "diff", "--stat", "e3d5b6e46", "--"] + ["src/main/java/com/yourname/radaraddon/" + f for f in PINNED],
                          capture_output=True, text=True)
    check(base.returncode == 0 and base.stdout.strip() == "", "A2 pinned crane classes, VsDeckInducer, DeckRegistry and CraneRopeMath untouched since the baseline")
    print(f"\n{'FAIL' if FAILS else 'PASS'} test_grapple: {len(FAILS)} failure(s)")
    return 1 if FAILS else 0


if __name__ == "__main__":
    sys.exit(main())
