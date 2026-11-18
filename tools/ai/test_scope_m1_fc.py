"""SCOPE-M1 (card 4.2 #5 / #5b / #6, offline stand-in): the M1 sight's lase -> lead -> fire chain through the REAL crew fire
control (ai/ground/gun/GroundGunnery + firecontrol/FireControlSolver, the crew spec of GroundGunBackend: 8 b/t, g -0.05,
drag 0.01 quadratic) and the REAL crew/CrewLaser + CrewLeadTracker, closed with CBC's projectile step (pos += v + a/2, drag
0.01 x |v|, g -0.05; vanilla spread) against a 5 x 2.5 x 7 m tank box on flat ground.

The gunner holds the reticle on the target's centre every tick (the sight line from the sight point, 0.8 above the trunnion);
after 1 s of tracking he lases (the true distance, read through CrewLaser); from then on the gun lays on the sight line at the
stored range with the tracker's lead velocity (mouse aim) and fires once when the fire control reports ready. The container
bench cannot run this (no TAOV there: GroundGunBackend is not on the bench), so this is the offline evidence; the hit tests in
the game stay "in-game pending".
  scenarios: lead 150 / 300 m crossing 8 m/s; dumped 300 m; own 5 m/s crossing a still target 150 m (H4); still 300 m.
Run: python3 tools/ai/test_scope_m1_fc.py [--n 10]
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_ground_gunnery as tg  # noqa: E402  (VEC3 stand-in, PURE / FC file lists)

REPO = Path(__file__).resolve().parents[2]
CREW = REPO / "src/main/java/com/yourname/radaraddon/crew"
CREW_FILES = ["CrewLaser", "CrewLaseResult", "CrewLeadTracker"]

PROBE = r'''
package com.yourname.radaraddon.ai.ground.gun;

import com.yourname.radaraddon.crew.*;
import java.util.*;

public class M1FcProbe {
 static final double DT = 0.05, TRUNNION_Y = 2.0, TRUNNION_R = 1.0, SPAWN = 4.0, MUZZLE = 8.0, SPREAD = 0.025, SIGHT_UP = 0.8;

 static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
 static double len(double[] a) { return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); }
 static double[] norm(double[] a) { double l = len(a); return new double[] {a[0] / l, a[1] / l, a[2] / l}; }

 /** A hull translating at a constant world velocity (m/s), level. */
 static final class Port implements GroundTurretPort {
  final double[] hullV; long tick; double t; final Random rnd;
  double yaw, yawTarget, slew = 24, pitch; int bore = BORE_READY;
  final List<double[]> shots = new ArrayList<>();          // {x,y,z,vx,vy,vz,t0,done,hit,miss}
  Port(double[] hullV, long seed) { this.hullV = hullV; rnd = new Random(seed); }
  double[] hull(double tt) { return new double[] {hullV[0] * tt, 0, hullV[2] * tt}; }
  void beTick() { t = tick * DT; double d = GroundGunFrame.wrap(yawTarget - yaw), s = slew / 20.0; yaw = GroundGunFrame.wrap(yaw + Math.max(-s, Math.min(s, d))); }
  public boolean alive() { return true; }
  public long gameTime() { return tick; }
  public double[] shipRotation() { return new double[] {0, 0, 0, 1}; }
  public double[] shipOmega() { return new double[3]; }
  public double[] shipWorld() { return hull(t); }
  public double[] pointVelocity(double[] p) { return hullV.clone(); }
  double[] trunnionAt(double tt) { double[] d = GroundGunFrame.dir(yaw, 0); double[] h = hull(tt); return new double[] {h[0] + d[0] * TRUNNION_R, TRUNNION_Y, h[2] + d[2] * TRUNNION_R}; }
  public double[] trunnionWorld() { return trunnionAt(t); }
  public double gunYawLocal() { return yaw; }
  public double gunPitchLocal() { return pitch; }
  public void command(double y, double p, double s, boolean urgent) { yawTarget = y; pitch = p; slew = s; }
  public int bore() { return bore; }
  public boolean insert(boolean cartridge) { return false; }
  public boolean fire() {
   if (bore != BORE_READY) return false;
   bore = BORE_EMPTY;
   double[] dir = GroundGunFrame.dir(yaw, pitch);
   double a = 0.0172275 * SPREAD;
   dir = norm(new double[] {dir[0] + a * (rnd.nextDouble() - rnd.nextDouble()), dir[1] + a * (rnd.nextDouble() - rnd.nextDouble()), dir[2] + a * (rnd.nextDouble() - rnd.nextDouble())});
   double[] tr = trunnionAt(t);
   double[] sp = GroundGunFrame.add(tr, dir, SPAWN);
   shots.add(new double[] {sp[0], sp[1], sp[2], dir[0] * MUZZLE + hullV[0] / 20, dir[1] * MUZZLE + hullV[1] / 20, dir[2] * MUZZLE + hullV[2] / 20, tick, 0, 0, 1e9});
   return true;
  }
  void fly(Target tg) {
   for (double[] s : shots) {
    if (s[7] != 0) continue;
    if (tick - s[6] > 200) { s[7] = 1; continue; }
    double[] p = {s[0], s[1], s[2]}, v = {s[3], s[4], s[5]};
    double sp = len(v), drag = Math.min(0.01 * sp, sp);
    double[] a = {-v[0] / sp * drag, -v[1] / sp * drag - 0.05, -v[2] / sp * drag};
    double[] np = {p[0] + v[0] + 0.5 * a[0], p[1] + v[1] + 0.5 * a[1], p[2] + v[2] + 0.5 * a[2]};
    for (int k = 1; k <= 24; k++) {
     double f = k / 24.0;
     double[] q = {p[0] + (np[0] - p[0]) * f, p[1] + (np[1] - p[1]) * f, p[2] + (np[2] - p[2]) * f};
     double d = tg.dist((tick - 1 + f) * DT, q);
     s[9] = Math.min(s[9], d);
     if (d <= 0) { s[7] = 1; s[8] = 1; break; }
     if (q[1] < 0) { s[7] = 1; break; }
    }
    s[0] = np[0]; s[1] = np[1]; s[2] = np[2]; s[3] = v[0] + a[0]; s[4] = v[1] + a[1]; s[5] = v[2] + a[2];
   }
  }
 }

 /** A tank box crossing perpendicular to the line from the origin, centre 1.25 m up. */
 static final class Target {
  double[] p0, v; double[] half = {2.5, 1.25, 3.5}; double heading;
  double[] pos(double t) { return new double[] {p0[0] + v[0] * t, p0[1], p0[2] + v[2] * t}; }
  double dist(double t, double[] p) {
   double[] d = sub(p, pos(t));
   double h = Math.toRadians(heading), fx = -Math.sin(h), fz = Math.cos(h);
   double along = d[0] * fx + d[2] * fz, across = d[0] * fz - d[2] * fx;
   double ex = Math.max(0, Math.abs(across) - half[0]), ey = Math.max(0, Math.abs(d[1]) - half[1]), ez = Math.max(0, Math.abs(along) - half[2]);
   return Math.sqrt(ex * ex + ey * ey + ez * ez);
  }
 }

 /** One engagement; returns {hit 0/1, miss distance, fired 0/1}. */
 static double[] engage(double range, double targetSpeed, double hullSpeed, boolean dump, long seed) {
  Random r = new Random(seed);
  double az = r.nextDouble() * 360 - 180;
  double[] d = GroundGunFrame.dir(az, 0), cross = GroundGunFrame.dir(az + 90, 0);
  Target tg = new Target();
  tg.p0 = new double[] {d[0] * range, 1.25, d[2] * range};
  tg.heading = az + 90;
  tg.v = new double[] {cross[0] * targetSpeed, 0, cross[2] * targetSpeed};
  double[] hullV = {cross[0] * hullSpeed, 0, cross[2] * hullSpeed};
  Port port = new Port(hullV, seed);
  port.yaw = port.yawTarget = az;
  GroundGunSpec spec = new GroundGunSpec(24.0, 6.0, -30.0, 30.0, new double[] {-30.0}, 5, 0.0, 150, 8.0, -0.05, 0.01, true, 200, SPAWN, Integer.MAX_VALUE);
  GroundGunnery g = new GroundGunnery(port, spec, seed, Integer.MAX_VALUE).crewOwned();
  CrewLeadTracker tr = new CrewLeadTracker();
  double maxRange = CrewLaser.maxRange(8.0, -0.05, 0.01, true, 30.0, 200);
  int stored = CrewLaser.BATTLESIGHT; double[] lead = new double[3]; boolean lased = false, fired = false;
  int laseAt = 20 + r.nextInt(10);
  for (int k = 0; k < 20 * 14; k++) {
   port.tick = k; port.beTick(); port.fly(tg);
   double t = k * DT;
   double[] tr0 = port.trunnionAt(t);
   double[] sight = {tr0[0], tr0[1] + SIGHT_UP, tr0[2]};
   double[] los = norm(sub(tg.pos(t), sight));
   tr.add(k, los, hullV);
   if (!lased && k >= laseAt) {
    CrewLaseResult res = CrewLaser.evaluate(new double[] {len(sub(tg.pos(t), sight)) - tg.half[0]}, maxRange, false);
    stored = CrewLaser.store(stored, res);
    if (res.ok() && !dump) lead = tr.leadVelocity(res.range());
    lased = true;
   }
   double[] pt = {sight[0] + los[0] * stored, sight[1] + los[1] * stored, sight[2] + los[2] * stored};
   g.aimAt(pt, CrewLaser.layVelocity(false, lead), 1.5);
   g.tick();
   if (lased && !fired && g.ready() && g.fire()) fired = true;
  }
  for (int k = 20 * 14; k < 20 * 24; k++) { port.tick = k; port.fly(tg); }
  if (port.shots.isEmpty()) return new double[] {0, 1e9, 0};
  double[] s = port.shots.get(0);
  return new double[] {s[8], s[9], 1};
 }

 public static void main(String[] a) {
  int n = Integer.getInteger("n", 10);
  Object[][] scen = {{"lead150", 150.0, 8.0, 0.0, false}, {"lead300", 300.0, 8.0, 0.0, false}, {"dump300", 300.0, 8.0, 0.0, true},
                     {"own5still150", 150.0, 0.0, 5.0, false}, {"still300", 300.0, 0.0, 0.0, false}};
  for (Object[] sc : scen) {
   int hits = 0, fired = 0; double missSum = 0;
   for (int e = 0; e < n; e++) {
    double[] o = engage((double) sc[1], (double) sc[2], (double) sc[3], (boolean) sc[4], 1000L * e + 7);
    hits += (int) o[0]; fired += (int) o[2]; missSum += Math.min(o[1], 50);
   }
   System.out.println("M " + sc[0] + " hits " + hits + " fired " + fired + " of " + n + " meanMiss " + String.format(java.util.Locale.ROOT, "%.2f", missSum / n));
  }
 }
}
'''


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--n", type=int, default=10)
    ap.add_argument("--mutate", choices=["own-velocity", "no-lead"], help="regression demo: break CrewLeadTracker, the matching gate must FAIL")
    args = ap.parse_args()
    javac, java = shutil.which("javac"), shutil.which("java")
    with tempfile.TemporaryDirectory(prefix="scope-m1-fc-") as folder:
        src = Path(folder) / "src"
        files = []
        for name in tg.PURE:
            p = src / "com/yourname/radaraddon/ai/ground/gun" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text((tg.GUN / f"{name}.java").read_text(encoding="utf-8"), encoding="utf-8")
            files.append(p)
        for name in tg.FC_FILES:
            p = src / "com/yourname/radaraddon/firecontrol" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text((tg.FC / f"{name}.java").read_text(encoding="utf-8"), encoding="utf-8")
            files.append(p)
        for name in CREW_FILES:
            p = src / "com/yourname/radaraddon/crew" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            txt = (CREW / f"{name}.java").read_text(encoding="utf-8")
            if name == "CrewLeadTracker" and args.mutate:
                old = "v[c] = rate[c] * rangeM + o[c];"
                assert old in txt
                txt = txt.replace(old, "v[c] = rate[c] * rangeM;" if args.mutate == "own-velocity" else "v[c] = 0;")
            p.write_text(txt, encoding="utf-8")
            files.append(p)
        v = src / "net/minecraft/world/phys/Vec3.java"
        v.parent.mkdir(parents=True, exist_ok=True)
        v.write_text(tg.VEC3, encoding="utf-8")
        h = src / "com/yourname/radaraddon/ai/ground/gun/M1FcProbe.java"
        h.write_text(PROBE, encoding="utf-8")
        out = Path(folder) / "out"
        cp = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", str(out), str(v), *map(str, files), str(h)], capture_output=True, text=True)
        if cp.returncode != 0:
            print(cp.stdout + cp.stderr)
            return 2
        r = subprocess.run([java, f"-Dn={args.n}", "-cp", str(out), "com.yourname.radaraddon.ai.ground.gun.M1FcProbe"], capture_output=True, text=True)
        print(r.stdout + "\n".join(l for l in r.stderr.splitlines() if not l.startswith("Picked up")))
        res = {}
        for line in r.stdout.splitlines():
            if line.startswith("M "):
                f = line.split()
                res[f[1]] = (int(f[3]), int(f[5]), int(f[7]))
        n = args.n
        need7 = max(1, round(n * 0.7))
        checks = [
            ("4.2#5 lead 150 m, 8 m/s crossing: >= 70% hit", res.get("lead150", (0, 0, 1))[0] >= need7),
            ("4.2#5 lead 300 m, 8 m/s crossing: >= 70% hit", res.get("lead300", (0, 0, 1))[0] >= need7),
            ("4.2#5 dumped 300 m: <= 20% hit", res.get("dump300", (n, 0, 1))[0] <= max(0, round(n * 0.2))),
            ("4.2#5b own 5 m/s, still target 150 m: >= 70% hit (own velocity not counted twice)", res.get("own5still150", (0, 0, 1))[0] >= need7),
            ("still 300 m: >= 70% hit", res.get("still300", (0, 0, 1))[0] >= need7),
        ]
        bad = 0
        for name, ok in checks:
            print(("PASS " if ok else "FAIL ") + name)
            bad += 0 if ok else 1
        return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
