"""Naval fire-control solver optimisation (no allocation, exact early stop, per-bank warm start).

Compiles the REAL firecontrol/FireControlSolver.java (+ its records and FireControlWarmStart) against a
small Vec3 stub, next to the pre-optimisation solver kept verbatim in
tools/ai/golden/naval_gun/FireControlSolverBaseline.java.txt, and checks on a test grid:

  1. cold solves (all public entry points) are bit-for-bit identical to the baseline
     (low / high angle, moving target, own-ship velocity, quadratic drag, rocket Euler, out of range);
  2. the exact early stop really cuts simulated ticks;
  3. a 2-tick tracking sequence through solveCbcOrMaxWarm stays within one fine grid step of the
     baseline cold solve each tick, and needs far fewer trajectory sims;
  4. warm start is refused when ammo / muzzle / target change too much;
  5. mutation demo: a naive "stop as soon as miss grows" rule changes results (so the bound matters).

Usage: python tools/ai/test_firecontrol_solver.py [--jdk <JDK home>]
"""
from pathlib import Path
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/firecontrol'
BASELINE = ROOT / 'tools/ai/golden/naval_gun/FireControlSolverBaseline.java.txt'
PKG = 'com/yourname/radaraddon/firecontrol'


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17+> or set JAVA_HOME')


VEC3 = r'''
package net.minecraft.world.phys;
public class Vec3 {
  public static final Vec3 ZERO = new Vec3(0, 0, 0);
  public final double x, y, z;
  public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public Vec3 add(Vec3 o) { return new Vec3(x + o.x, y + o.y, z + o.z); }
  public Vec3 subtract(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }
  public Vec3 scale(double f) { return new Vec3(x * f, y * f, z * f); }
  public double lengthSqr() { return x * x + y * y + z * z; }
  public double length() { return Math.sqrt(lengthSqr()); }
  public Vec3 normalize() { double l = length(); return l < 1e-4 ? ZERO : new Vec3(x / l, y / l, z / l); }
}
'''

HARNESS = r'''
package com.yourname.radaraddon.firecontrol;
import net.minecraft.world.phys.Vec3;
import java.util.*;
public class SolverChecks {
  static int n;
  static void check(boolean c, String m) { if (!c) throw new AssertionError(m); n++; }
  static boolean same(FireControlSolution a, FireControlSolution b) {
    return a.ok() == b.ok() && Double.compare(a.pitchDeg(), b.pitchDeg()) == 0
        && Double.compare(a.yawDeg(), b.yawDeg()) == 0
        && Double.compare(a.horizontalRange(), b.horizontalRange()) == 0
        && Double.compare(a.timeOfFlight(), b.timeOfFlight()) == 0
        && a.failReason().equals(b.failReason())
        && Double.compare(a.aimPoint().x, b.aimPoint().x) == 0 && Double.compare(a.aimPoint().z, b.aimPoint().z) == 0
        && Double.compare(a.leadTarget().x, b.leadTarget().x) == 0 && Double.compare(a.leadTarget().y, b.leadTarget().y) == 0;
  }
  static String s(FireControlSolution a) {
    return a.ok() + " p=" + a.pitchDeg() + " y=" + a.yawDeg() + " tof=" + a.timeOfFlight() + " " + a.failReason();
  }
  record Ammo(double charge, double g, double drag, boolean quad, int ticks) {}
  public static void main(String[] args) {
    Ammo[] ammo = {
      new Ammo(4, -0.05, 0.01, false, 400), new Ammo(8, -0.05, 0.01, false, 400),
      new Ammo(16, -0.05, 0.01, false, 400), new Ammo(32, -0.05, 0.01, false, 600),
      new Ammo(12, -0.04, 0.002, true, 600), new Ammo(6, -0.05, 5.0e-5, false, 1200)
    };
    double[] ranges = {60, 180, 420, 900, 1600, 3200, 7000};
    double[] dys = {-25, 0, 40, 150};
    Vec3[] gunVels = {Vec3.ZERO, new Vec3(0.3, 0, -0.2)};
    Vec3[] tgtVels = {Vec3.ZERO, new Vec3(6, 0, 4)};
    long newTicks = 0, oldTicks = 0; int cases = 0, okCases = 0, maxRng = 0, highCases = 0;
    for (Ammo a : ammo) for (double r : ranges) for (double dy : dys) for (Vec3 gv : gunVels) for (Vec3 tv : tgtVels)
    for (boolean high : new boolean[]{false, true}) {
      Vec3 gun = new Vec3(13.5, 70, -40.25);
      double bearing = Math.toRadians(37 + r * 0.01);
      Vec3 tgt = new Vec3(gun.x + Math.sin(bearing) * r, gun.y + dy, gun.z + Math.cos(bearing) * r);
      FireControlSolverInstr.steps = 0; FireControlSolverBaselineInstr.steps = 0;
      FireControlSolution nu = FireControlSolver.solveCbcOrMax(gun, gv, tgt, tv, a.charge, a.g, a.drag, a.quad, a.ticks, high);
      FireControlSolution ol = FireControlSolverBaseline.solveCbcOrMax(gun, gv, tgt, tv, a.charge, a.g, a.drag, a.quad, a.ticks, high);
      check(same(nu, ol), "cold solve differs r=" + r + " dy=" + dy + " high=" + high + " charge=" + a.charge
          + "\n new " + s(nu) + "\n old " + s(ol));
      FireControlSolverInstr.solveCbcOrMax(gun, gv, tgt, tv, a.charge, a.g, a.drag, a.quad, a.ticks, high);
      FireControlSolverBaselineInstr.solveCbcOrMax(gun, gv, tgt, tv, a.charge, a.g, a.drag, a.quad, a.ticks, high);
      newTicks += FireControlSolverInstr.steps; oldTicks += FireControlSolverBaselineInstr.steps;
      cases++;
      if (nu.ok() && FireControlSolver.MAX_RANGE_HINT.equals(nu.failReason())) maxRng++;
      else if (nu.ok()) okCases++;
      if (high && nu.ok() && nu.pitchDeg() >= 45) highCases++;
      // legacy entry points too
      check(same(FireControlSolver.solveCbc(gun, gv, tgt, tv, a.charge, a.g, a.drag, a.quad),
                 FireControlSolverBaseline.solveCbc(gun, gv, tgt, tv, a.charge, a.g, a.drag, a.quad)), "solveCbc(8) differs");
    }
    check(okCases > 100 && maxRng > 20 && highCases > 20, "grid covers in-range, high-angle and out-of-range: ok=" + okCases + " max=" + maxRng + " high=" + highCases);
    check(same(FireControlSolver.solve(new Vec3(0,64,0), null, new Vec3(300,60,200), null, 8, 0.05, 0.99),
               FireControlSolverBaseline.solve(new Vec3(0,64,0), null, new Vec3(300,60,200), null, 8, 0.05, 0.99)), "solve(legacy cd) differs");
    System.out.println("cold grid: " + cases + " cases identical (in-range " + okCases + ", high " + highCases + ", MAX RNG " + maxRng + ")");
    System.out.printf(Locale.ROOT, "simulated ticks: baseline %d, new %d (%.1f%%)%n", oldTicks, newTicks, 100.0 * newTicks / oldTicks);
    check(newTicks * 10 < oldTicks * 8, "early stop must cut >20% of simulated ticks: " + newTicks + " vs " + oldTicks);

    // sampleArc identical
    float[] ax = new float[64], ay = new float[64], az = new float[64], bx = new float[64], by = new float[64], bz = new float[64];
    int na = FireControlSolver.sampleArc(new Vec3(0,70,0), new Vec3(0.2,0,0.1), new Vec3(500,60,300), -59, 12, 16, -0.05, 0.01, false, 400, ax, ay, az, 64);
    int nb = FireControlSolverBaseline.sampleArc(new Vec3(0,70,0), new Vec3(0.2,0,0.1), new Vec3(500,60,300), -59, 12, 16, -0.05, 0.01, false, 400, bx, by, bz, 64);
    check(na == nb && Arrays.equals(ax, bx) && Arrays.equals(ay, by) && Arrays.equals(az, bz), "sampleArc differs");

    tracking(ammo);
    refusals();
    System.out.println("firecontrol solver: " + n + " checks passed");
  }

  /** 2-tick tracking: warm bank solve vs baseline cold solve each tick. */
  static void tracking(Ammo[] ammo) {
    double maxDp = 0, maxDy = 0, maxDt = 0; long warmSims = 0, coldSims = 0, directWarm = 0, directCold = 0; int steps = 0, warmOk = 0;
    long key = 0;
    for (Ammo a : new Ammo[]{ammo[1], ammo[2], ammo[3], ammo[4]}) for (boolean high : new boolean[]{false, true})
    for (double r : new double[]{220, 650, 1300}) {
      key++;
      Vec3 gun = new Vec3(0, 68, 0);
      Vec3 own = new Vec3(0.4, 0, 0.15);       // blocks/tick
      Vec3 tgt = new Vec3(r * 0.6, 66, r * 0.8);
      Vec3 tv = new Vec3(-5, 0, 7);            // blocks/second (lead uses seconds)
      for (int t = 0; t < 60; t++) {
        FireControlSolver.simCount = 0;
        FireControlSolution w = FireControlSolver.solveCbcOrMaxWarm(key, gun, own, tgt, tv, a.charge, a.g, a.drag, a.quad, a.ticks, high);
        warmSims += FireControlSolver.simCount;
        FireControlSolverBaseline.simCount = 0;
        FireControlSolution c = FireControlSolverBaseline.solveCbcOrMax(gun, own, tgt, tv, a.charge, a.g, a.drag, a.quad, a.ticks, high);
        coldSims += FireControlSolverBaseline.simCount;
        check(w.ok() == c.ok() && w.failReason().equals(c.failReason()), "warm/cold status differs " + s(w) + " | " + s(c));
        if (!high && c.ok() && c.failReason().isEmpty()) {
          directWarm += FireControlSolver.simCount; directCold += FireControlSolverBaseline.simCount;
        }
        if (w.ok()) {
          maxDp = Math.max(maxDp, Math.abs(w.pitchDeg() - c.pitchDeg()));
          maxDy = Math.max(maxDy, Math.abs(w.yawDeg() - c.yawDeg()));
          maxDt = Math.max(maxDt, Math.abs(w.timeOfFlight() - c.timeOfFlight()));
          if (Math.abs(w.pitchDeg() - c.pitchDeg()) < 1e-9) warmOk++;
        }
        steps++;
        gun = gun.add(own.scale(2));
        tgt = tgt.add(tv.scale(0.1));
      }
    }
    System.out.printf(Locale.ROOT, "tracking: %d solves, identical pitch %d, max |dPitch| %.4f deg, |dYaw| %.4f deg, |dToF| %.3f s%n",
        steps, warmOk, maxDp, maxDy, maxDt);
    System.out.printf(Locale.ROOT, "trajectory sims: all solves cold %d -> warm %d (%.1f%%); in-range direct fire cold %d -> warm %d (%.1f%%)%n",
        coldSims, warmSims, 100.0 * warmSims / coldSims, directCold, directWarm, 100.0 * directWarm / directCold);
    check(maxDp <= 0.25 + 1e-9, "warm pitch within one fine step (0.25 deg): " + maxDp);
    check(maxDy <= 0.5 + 1e-9, "warm yaw within one yaw step (0.5 deg): " + maxDy);
    check(maxDt <= 0.15, "warm time of flight within 3 ticks: " + maxDt);
    check(warmSims < coldSims, "warm start never costs more sims overall: " + warmSims + " vs " + coldSims);
    check(directWarm * 2 < directCold, "warm start at least halves sims for in-range direct fire: " + directWarm + " vs " + directCold);
  }

  static void refusals() {
    Vec3 gun = new Vec3(0, 68, 0), tgt = new Vec3(400, 66, 300);
    FireControlWarmStart.clearAll();
    FireControlSolution first = FireControlSolver.solveCbcOrMaxWarm(99L, gun, Vec3.ZERO, tgt, Vec3.ZERO, 16, -0.05, 0.01, false, 400, false);
    check(first.ok(), "first solve ok");
    check(Double.isFinite(FireControlWarmStart.hint(99L, gun, tgt, 16, -0.05, 0.01, false, 400, false)), "hint kept for same inputs");
    check(Double.isNaN(FireControlWarmStart.hint(99L, gun, tgt, 12, -0.05, 0.01, false, 400, false)), "charge change refuses warm start");
    check(Double.isNaN(FireControlWarmStart.hint(99L, gun, tgt, 16, -0.05, 0.01, false, 400, true)), "high-angle toggle refuses warm start");
    check(Double.isNaN(FireControlWarmStart.hint(99L, gun.add(new Vec3(3, 0, 0)), tgt, 16, -0.05, 0.01, false, 400, false)), "muzzle jump refuses warm start");
    check(Double.isNaN(FireControlWarmStart.hint(99L, gun, tgt.add(new Vec3(0, 0, 9)), 16, -0.05, 0.01, false, 400, false)), "target jump refuses warm start");
    check(Double.isNaN(FireControlWarmStart.hint(98L, gun, tgt, 16, -0.05, 0.01, false, 400, false)), "other bank has no hint");
    FireControlSolution out = FireControlSolver.solveCbcOrMaxWarm(99L, gun, Vec3.ZERO, new Vec3(40000, 66, 300), Vec3.ZERO, 16, -0.05, 0.01, false, 400, false);
    check(FireControlSolver.MAX_RANGE_HINT.equals(out.failReason()), "out of range -> MAX RNG");
    check(same(out, FireControlSolverBaseline.solveCbcOrMax(gun, Vec3.ZERO, new Vec3(40000, 66, 300), Vec3.ZERO, 16, -0.05, 0.01, false, 400, false)), "warm MAX RNG equals baseline");
    check(Double.isNaN(FireControlWarmStart.hint(99L, gun, tgt, 16, -0.05, 0.01, false, 400, false)), "no-solution forgets the bank");
    // a stale hint far from the true solution falls back to the full scan and still matches baseline
    FireControlSolution stale = FireControlSolver.solveCbcHinted(gun, Vec3.ZERO, tgt, Vec3.ZERO, 16, -0.05, 0.01, false, 400, false, 30.0);
    check(same(stale, FireControlSolverBaseline.solveCbc(gun, Vec3.ZERO, tgt, Vec3.ZERO, 16, -0.05, 0.01, false, 400, false)), "stale hint falls back to full scan");
  }
}
'''

MUTANT = r'''
package com.yourname.radaraddon.firecontrol;
import net.minecraft.world.phys.Vec3;
public class NaiveStopDemo {
  public static void main(String[] a) {
    int diff = 0, realDiff = 0, total = 0;
    for (double r = 40; r <= 1500; r += 70) for (double dy : new double[]{-20, 0, 35, 150, 400}) for (double p = -10; p <= 85; p += 1.5) {
      Vec3 gun = new Vec3(0, 70, 0), tgt = new Vec3(r * 0.8, 70 + dy, r * 0.6);
      double yaw = Math.toDegrees(Math.atan2(-(tgt.x - gun.x), tgt.z - gun.z));
      FireControlSimHit m = FireControlSolverNaive.simulate(gun, new Vec3(0.3, 0, 0), tgt, 12, p, yaw, -0.05, 0.01, false, 400);
      FireControlSimHit b = FireControlSolverBaseline.simulate(gun, new Vec3(0.3, 0, 0), tgt, 12, p, yaw, -0.05, 0.01, false, 400);
      FireControlSimHit x = FireControlSolver.simulate(gun, new Vec3(0.3, 0, 0), tgt, 12, p, yaw, -0.05, 0.01, false, 400);
      total++;
      if (!m.equals(b)) diff++;
      if (!x.equals(b)) realDiff++;
    }
    System.out.println("per-trajectory closest approach: real early stop differs in " + realDiff + "/" + total
        + ", naive 'stop once miss grows' mutant differs in " + diff + "/" + total);
    if (realDiff != 0) throw new AssertionError("real early stop must not change any trajectory result");
    if (diff == 0) throw new AssertionError("mutant early stop should change some trajectory results");
  }
}
'''


def instrument(src: str, cls: str) -> str:
    out = src.replace('public final class FireControlSolver {', 'public final class ' + cls + ' {\n    static long steps;')
    out = out.replace('private FireControlSolver() {}', 'private ' + cls + '() {}')
    out = re.sub(r'(for \(int t = 0; t < limit; t\+\+\) \{)', r'\1 steps++;', out)
    return out


def main():
    javac, java = tool('javac'), tool('java')
    tmp = Path(tempfile.mkdtemp(prefix='fc-solver-'))
    try:
        srcd = tmp / 'src'
        (srcd / 'net/minecraft/world/phys').mkdir(parents=True)
        (srcd / 'net/minecraft/world/phys/Vec3.java').write_text(VEC3, encoding='utf-8')
        pk = srcd / PKG
        pk.mkdir(parents=True)
        for name in ('FireControlSolver', 'FireControlSolution', 'FireControlSimHit', 'FireControlPitchResult',
                     'FireControlWarmStart', 'FireControlWarmEntry'):
            shutil.copy(SRC / (name + '.java'), pk / (name + '.java'))
        base = BASELINE.read_text(encoding='utf-8')
        base_cls = base.replace('public final class FireControlSolver {',
                                'public final class FireControlSolverBaseline {\n    static long simCount;')
        base_cls = base_cls.replace('private FireControlSolver() {}', 'private FireControlSolverBaseline() {}')
        base_cls = base_cls.replace('        if (!quadratic && drag > 0 && drag < 1.0e-4) {\n            return simulateRocketEuler',
                                    '        simCount++;\n        if (!quadratic && drag > 0 && drag < 1.0e-4) {\n            return simulateRocketEuler', 1)
        assert 'simCount++' in base_cls
        (pk / 'FireControlSolverBaseline.java').write_text(base_cls, encoding='utf-8')
        real = (SRC / 'FireControlSolver.java').read_text(encoding='utf-8')
        (pk / 'FireControlSolverInstr.java').write_text(instrument(real, 'FireControlSolverInstr'), encoding='utf-8')
        (pk / 'FireControlSolverBaselineInstr.java').write_text(instrument(base, 'FireControlSolverBaselineInstr'), encoding='utf-8')
        # mutation of the REAL solver: replace the lower-bound stop with the naive "miss started growing" stop.
        # A point inside a high arch has two local closest approaches (ascending and descending leg), so the
        # naive rule returns the wrong closest approach there; the bound-based stop does not.
        naive = real.replace('public final class FireControlSolver {', 'public final class FireControlSolverNaive {')
        naive = naive.replace('private FireControlSolver() {}', 'private FireControlSolverNaive() {}')
        naive2 = naive.replace('if (bounded && cannotImprove(dx, dy, dz, vx, vy, vz, best)) break;',
                               'if (miss > best) break;', 2)
        assert naive2 != naive
        (pk / 'FireControlSolverNaive.java').write_text(naive2, encoding='utf-8')
        (pk / 'SolverChecks.java').write_text(HARNESS, encoding='utf-8')
        (pk / 'NaiveStopDemo.java').write_text(MUTANT, encoding='utf-8')
        out = tmp / 'out'
        files = [str(p) for p in srcd.rglob('*.java')]
        subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', str(out)] + files, check=True)
        subprocess.run([java, '-cp', str(out), 'com.yourname.radaraddon.firecontrol.SolverChecks'], check=True)
        subprocess.run([java, '-cp', str(out), 'com.yourname.radaraddon.firecontrol.NaiveStopDemo'], check=True)
        print('OK test_firecontrol_solver')
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    main()
