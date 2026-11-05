#!/usr/bin/env python3
"""TC-2 own-ship protection redo (user 11-03). Offline: real OwnShipGuard / LaunchClearance / ShipRigidMotion (javac).

Rules (OwnShipGuard javadoc; card docs/ai/tasks/2026-11-03-own-ship-guard.md):
  1 own hull (launch ship, spawn ship, airframe group) never takes a hit of our round, at any age
  2 a fuze never fires on an own target
  3 blast cancel only: launch known, not late, age < 60, launch voxel within 2 blocks (physics lead swept)
  4 rack noclip ends by separation (clear AND seat distance growing in the hull frame), no fixed tick, cap 100

Simulation (stand-in VS world, pure Java): a 40x4x8 hull with a ventral stern fin and a belly rack, flying at 0..4 b/t,
yawing, sinking; the physics pose leads / lags the game-tick pose by -3..+3 ticks (the round spawns where the GAME pose
puts the seat, collisions happen against the PHYSICS pose).
  A  rule 1: every contact of a round with its own hull / sub-ship is ignored -> 0 events
  B  rule 3: bursts within 1.5 blocks of the real (physics) hull in the first 60 ticks are cancelled for every lead;
     legitimate bursts are NOT: enemy inside the own AABB 5 blocks off the hull, target hugging at 3 blocks, a round
     turning back after 60 ticks, late context. The old AABB+8 rule cancels the first two (shown).
  C  rule 4: after the noclip release no round is within 0.25 blocks of its own physics hull for 30 ticks; a fixed
     8-tick release (old rule) does put rounds into the hull in the same scenarios.
  W  wiring (source): MGS / BreadMissileVsSafety / HullContactFuze / IR fuze / CBC bridge / G2 G4 G5 G6.
  M  mutants: every rule.

Run: python tools/ai/test_own_ship_guard.py            (must PASS)
     python tools/ai/test_own_ship_guard.py --rev REV  (pre-TC-2 tree: must FAIL)
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
PURE = ["OwnShipGuard.java", "LaunchClearance.java", "ShipRigidMotion.java"]
WIRE = {
    "safety": "BreadMissileVsSafety.java",
    "mgs": "MissileGuidanceSystem.java",
    "hull": "munition/HullContactFuze.java",
    "ir": "guidance/ir/IrSeekerFlight.java",
    "cbc": "munitions/OwnShipCbcBridge.java",
    "mixin": "mixin/cbc/MixinAbstractBigCannonProjectile.java",
    "naval": "cannon/naval/NavalCbcBridge.java",
    "ads": "AamDropSafe.java",
    "runtime": "munition/runtime/MunitionRuntime.java",
}

HARNESS = r"""
package com.yourname.radaraddon;

public class GuardSim {
  // ---- stand-in hull: 40 x 4 x 8 box, ventral stern fin, belly rack pylon; local integer voxels ----
  static boolean solid(int x, int y, int z) {
    if (x >= 0 && x < 40 && y >= 0 && y < 4 && z >= 0 && z < 8) return true;     // hull
    if (x >= 4 && x < 13 && y >= -8 && y < 0 && z >= 3 && z < 6) return true;    // deep ventral fin aft of the rack (sub-ship)
    if (x == 20 && y == -1 && z == 4) return true;                               // pylon
    return false;
  }
  static final double LCX = 20, LCY = 2, LCZ = 4;  // local centre of mass
  static final double[] SEAT = {20.5, -1.6, 4.5};  // rack seat (local, bow = +x), just under the pylon

  // ship state at tick t: body velocity (vx + ax t forward, vy sink, vz sideways) turns with the heading (yaw w t);
  // the centre is that velocity integrated tick by tick (ax is unknown to the predictor, the turn makes the path an arc)
  static double vx, vy, vz, ax, wy;
  static final int T0 = 20;
  static double[][] path;
  static void integrate() {
    path = new double[T0 + 220][];
    path[T0] = new double[]{0, 64, 0};
    for (int k = T0 + 1; k < path.length; k++) {
      double[] b = bodyVel(k - T0 - 0.5);
      path[k] = new double[]{path[k - 1][0] + b[0], path[k - 1][1] + b[1], path[k - 1][2] + b[2]};
    }
    for (int k = T0 - 1; k >= 0; k--) {
      double[] b = bodyVel(k - T0 + 0.5);
      path[k] = new double[]{path[k + 1][0] - b[0], path[k + 1][1] - b[1], path[k + 1][2] - b[2]};
    }
  }
  static double[] bodyVel(double t) { return ShipRigidMotion.rotate(vx + ax * t, vy, vz, 0, wy * t, 0); }
  static double[] centre(double t) { return path[(int) Math.round(t) + T0]; }
  static double yaw(double t) { return wy * t; }
  static double[] toWorld(double t, double lx, double ly, double lz) {
    double[] r = ShipRigidMotion.rotate(lx - LCX, ly - LCY, lz - LCZ, 0, yaw(t), 0);
    double[] c = centre(t);
    return new double[]{c[0] + r[0], c[1] + r[1], c[2] + r[2]};
  }
  static double[] toLocal(double t, double x, double y, double z) {
    double[] c = centre(t);
    double[] r = ShipRigidMotion.rotate(x - c[0], y - c[1], z - c[2], 0, -yaw(t), 0);
    return new double[]{r[0] + LCX, r[1] + LCY, r[2] + LCZ};
  }
  static boolean insideHull(double t, double[] p, double margin) {
    double[] l = toLocal(t, p[0], p[1], p[2]);
    for (int x = (int) Math.floor(l[0] - margin); x <= (int) Math.floor(l[0] + margin); x++)
      for (int y = (int) Math.floor(l[1] - margin); y <= (int) Math.floor(l[1] + margin); y++)
        for (int z = (int) Math.floor(l[2] - margin); z <= (int) Math.floor(l[2] + margin); z++)
          if (solid(x, y, z) && LaunchClearance.pointBox2(l[0], l[1], l[2], x, y, z) <= margin * margin) return true;
    return false;
  }
  static double hullDistance(double t, double[] p) {
    double[] l = toLocal(t, p[0], p[1], p[2]);
    double best = 1e9;
    for (int x = -2; x < 42; x++) for (int y = -6; y < 6; y++) for (int z = -2; z < 10; z++)
      if (solid(x, y, z)) best = Math.min(best, LaunchClearance.pointBox2(l[0], l[1], l[2], x, y, z));
    return Math.sqrt(best);
  }
  /** game pose of tick t as VS reports it: centre, v (this tick's derivative), w */
  static ShipRigidMotion motion(double t) {
    double[] c0 = toWorld(t, LCX, LCY, LCZ);
    double[] v = bodyVel(t);
    return new ShipRigidMotion(c0[0], c0[1], c0[2], v[0], v[1], v[2], 0, wy, 0);
  }
  /** ShipVoxelNear.any stand-in: world segments -> local with the GAME pose of tick t, then the real probe */
  static boolean any(double t, double[] seg, double radius) {
    double[] yard = new double[seg.length];
    for (int i = 0; i + 2 < seg.length; i += 3) {
      double[] l = toLocal(t, seg[i], seg[i + 1], seg[i + 2]);
      yard[i] = l[0]; yard[i + 1] = l[1]; yard[i + 2] = l[2];
    }
    return LaunchClearance.anySolidNear(GuardSim::solid, yard, radius);
  }
  static boolean cancel(double t, int age, double[] p, boolean late) {
    boolean near = OwnShipGuard.blastWindow(age)
        && any(t, LaunchClearance.blastSegments(p[0], p[1], p[2], motion(t)), OwnShipGuard.BLAST_RADIUS);
    return OwnShipGuard.cancelBlast(true, late, age, near);
  }
  static boolean oldAabbRule(double t, double[] p) {   // pre-TC-2 MGS ownHull: launch AABB + 8 (whole flight)
    double minx = 1e9, miny = 1e9, minz = 1e9, maxx = -1e9, maxy = -1e9, maxz = -1e9;
    for (double[] c : new double[][]{{0,-4,0},{40,-4,0},{0,4,0},{40,4,0},{0,-4,8},{40,-4,8},{0,4,8},{40,4,8}}) {
      double[] w = toWorld(t, c[0], c[1], c[2]);
      minx = Math.min(minx, w[0]); maxx = Math.max(maxx, w[0]); miny = Math.min(miny, w[1]); maxy = Math.max(maxy, w[1]);
      minz = Math.min(minz, w[2]); maxz = Math.max(maxz, w[2]);
    }
    return p[0] > minx - 10 && p[0] < maxx + 10 && p[1] > miny - 10 && p[1] < maxy + 10 && p[2] > minz - 10 && p[2] < maxz + 10;
  }

  static int legitTried, scenarios, aEvents, aSub, bMissed, bLegitCancelled, bOldCancelled, cContacts, cOldContacts, cNoRelease, cReleases;
  static final StringBuilder notes = new StringBuilder();

  public static void main(String[] a) {
    double[][] ships = {   // vx, vy(sink), vz, accel, yaw rate
      {0, 0, 0, 0, 0}, {2, 0, 0, 0, 0}, {4, 0, 0, 0, 0}, {4, 0, 0, 0.12, 0}, {3, -0.4, 0, 0, 0},
      {3, 0, 0, 0, 0.02}, {4, -0.3, 0.5, 0.02, -0.025}, {1, -0.8, 0, 0, 0.03}};   // <= ~5 b/t (TK-008 jet ~100 m/s)
    for (double[] sh : ships) for (int lead = -3; lead <= 3; lead++) {
      vx = sh[0]; vy = sh[1]; vz = sh[2]; ax = sh[3]; wy = sh[4]; scenarios++; integrate();
      run(lead);
    }
    System.out.println("legitTried=" + legitTried + " scenarios=" + scenarios + " aEvents=" + aEvents + " aSub=" + aSub + " bMissed=" + bMissed
        + " bLegitCancelled=" + bLegitCancelled + " bOldCancelled=" + bOldCancelled + " cContacts=" + cContacts
        + " cOldContacts=" + cOldContacts + " cNoRelease=" + cNoRelease + " cReleases=" + cReleases);
    System.out.print(notes);
  }

  static void run(int lead) {
    final long LAUNCH = 7, SUB = 9, ENEMY = 11;
    final long[] GROUP = {LAUNCH, SUB};
    // ---- A + C: a rack round, ejected down 0.35 b/t, motor from tick 6 (0.25 b/t^2 forward in the hull frame) ----
    double[] p = toWorld(0, SEAT[0], SEAT[1], SEAT[2]);           // spawned where the GAME pose puts the seat
    double[] v0 = bodyVel(0);
    double[] v = {v0[0], v0[1] - 0.15, v0[2]};                     // inherits the ship's velocity of this tick
    double prevSeat = Double.NaN;
    int release = -1, oldRelease = 8;
    for (int t = 0; t < 120; t++) {
      double phys = t + lead;                                      // the physics pose is `lead` ticks off
      // rule 1: a contact with the own hull is a hit on LAUNCH; one with the sub-ship (fin as its own id) on SUB
      if (insideHull(phys, p, 0.05)) {
        double[] l = toLocal(phys, p[0], p[1], p[2]);
        long hit = l[1] < 0 && l[0] < 13 ? SUB : LAUNCH;
        if (hit == SUB) aSub++;
        if (!OwnShipGuard.ownHull(hit, LAUNCH, 0L, GROUP)) aEvents++;
      }
      // rule 4 (server sees the GAME pose of tick t)
      if (release < 0) {
        double[] seg = LaunchClearance.segments(p[0], p[1], p[2], v[0], v[1], v[2], 0, t < 14 ? -0.02 : 0, 0, motion(t));
        boolean clear = !any(t, seg, LaunchClearance.RADIUS);
        double[] l = toLocal(t, p[0], p[1], p[2]);
        double seat = Math.sqrt(Math.pow(l[0] - SEAT[0], 2) + Math.pow(l[1] - SEAT[1], 2) + Math.pow(l[2] - SEAT[2], 2));
        if (!LaunchClearance.holdNoclip(t, true, clear, prevSeat, seat)) { release = t; cReleases++; }
        prevSeat = seat;
      }
      if (release >= 0 && t >= release && t < release + 30 && insideHull(phys, p, 0.25)) {
        cContacts++; notes.append("C contact lead=").append(lead).append(" v=").append(vx).append(" t=").append(t).append('\n');
      }
      if (t >= oldRelease && t < oldRelease + 30 && insideHull(phys, p, 0.25)) cOldContacts++;
      // flight: gravity before the motor, then thrust along the hull's forward axis
      double[] fwd = ShipRigidMotion.rotate(1, 0, 0, 0, yaw(t), 0);
      if (t < 14) v[1] -= 0.02; else { v[0] += 0.25 * fwd[0]; v[2] += 0.25 * fwd[2]; }
      p[0] += v[0]; p[1] += v[1]; p[2] += v[2];
    }
    if (release < 0) cNoRelease++;

    // ---- B: bursts. True hull contact at the PHYSICS pose, observed with the GAME pose ----
    for (int age : new int[]{2, 20, 59}) {
      double t = age, phys = t + lead;
      for (double[] loc : new double[][]{{10, 4.6, 4}, {20, -0.5, 9.2}, {35, -5.2, 4}, {-1.2, 2, 4}, {39.8, 2, -1.0}}) {
        double[] w = toWorld(phys, loc[0], loc[1], loc[2]);
        if (hullDistance(phys, w) <= 1.5 && !cancel(t, age, w, false)) {
          bMissed++; notes.append("B missed lead=").append(lead).append(" v=").append(vx).append(" age=").append(age).append('\n');
        }
      }
      // legitimate: enemy inside own AABB 5 blocks off the side / above the deck, target hugging at 3 blocks. Ground
      // truth: the burst is legitimate when the REAL hull (the integrated arc, any pose within the desync band -3..+4
      // ticks) stays more than 2.5 blocks away; a hull that may really be within ~2 blocks is the backstop's business.
      for (double[] loc : new double[][]{{20, 2, 13.0}, {20, 9.0, 4}, {5, 2, -5.0}, {20, 2, 11.0}, {35, 2, 12.0}}) {
        double[] w = toWorld(phys, loc[0], loc[1], loc[2]);
        double real = 1e9;
        for (int d = -LaunchClearance.LAG_TICKS; d <= LaunchClearance.LEAD_TICKS; d++) real = Math.min(real, hullDistance(t + d, w));
        if (real <= 2.5) continue;
        legitTried++;
        if (cancel(t, age, w, false)) {
          bLegitCancelled++; notes.append("B legit cancelled lead=").append(lead).append(" v=").append(vx).append(" w=").append(wy)
              .append(" at=").append(loc[0]).append(',').append(loc[1]).append(',').append(loc[2]).append('\n');
        }
        if (oldAabbRule(t, w)) bOldCancelled++;
      }
    }
    // after 60 ticks a round turning back onto its own hull, and a late context, are never cancelled
    double[] onHull = toWorld(70 + lead, 20, 4.2, 4);
    if (cancel(70, 70, onHull, false)) bLegitCancelled++;
    double[] early = toWorld(5 + lead, 20, 4.2, 4);
    if (cancel(5, 5, early, true)) bLegitCancelled++;
  }
}
"""


def javac(files, main):
    work = Path(tempfile.mkdtemp(prefix="osg-"))
    try:
        srcs = []
        for rel, text in files.items():
            f = work / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
            srcs.append(str(f))
        out = work / "out"
        r = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(out)] + srcs, capture_output=True, text=True)
        if r.returncode != 0:
            return None, r.stderr[-2000:]
        r = subprocess.run(["java", "-cp", str(out), main], capture_output=True, text=True, timeout=600)
        return r.stdout, r.stderr[-2000:]
    finally:
        shutil.rmtree(work, ignore_errors=True)


def read(rev, rel):
    if rev is None:
        f = ROOT / J / rel
        return f.read_text(encoding="utf-8") if f.exists() else None
    r = subprocess.run(["git", "show", f"{rev}:{J}{rel}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else None


def body(src, sig):
    if not src or sig not in src:
        return ""
    i = src.index(sig)
    j = src.index("{", i)
    d = 0
    for k in range(j, len(src)):
        d += src[k] == "{"
        d -= src[k] == "}"
        if d == 0:
            return src[i:k + 1]
    return src[i:]


def units(pure):
    """Direct rule checks on the real OwnShipGuard."""
    harness = r"""package com.yourname.radaraddon;
public class GuardUnits { public static void main(String[] a) {
  long[] g = {7, 9};
  System.out.println(String.join(" ", new String[]{
    "own_launch=" + OwnShipGuard.ownHull(7, 7, 0, null), "own_sub=" + OwnShipGuard.ownHull(9, 7, 0, g),
    "own_spawn=" + OwnShipGuard.ownHull(5, 7, 5, g), "own_enemy=" + OwnShipGuard.ownHull(11, 7, 0, g),
    "own_ground=" + OwnShipGuard.ownHull(11, 0, 0, null), "own_zero=" + OwnShipGuard.ownHull(0, 7, 0, g),
    "fuze_enemy=" + OwnShipGuard.fuzeTarget(11, 7, 0, g), "fuze_own=" + OwnShipGuard.fuzeTarget(9, 7, 0, g),
    "fuze_none=" + OwnShipGuard.fuzeTarget(0, 7, 0, g),
    "c59=" + OwnShipGuard.cancelBlast(true, false, 59, true), "c60=" + OwnShipGuard.cancelBlast(true, false, 60, true),
    "cfar=" + OwnShipGuard.cancelBlast(true, false, 5, false), "clate=" + OwnShipGuard.cancelBlast(true, true, 5, true),
    "cnoship=" + OwnShipGuard.cancelBlast(false, false, 5, true),
    "h_first=" + OwnShipGuard.holdNoclip(0, true, Double.NaN, 1.0), "h_closing=" + OwnShipGuard.holdNoclip(5, true, 3.0, 2.9),
    "h_blocked=" + OwnShipGuard.holdNoclip(5, false, 3.0, 4.0), "h_go=" + OwnShipGuard.holdNoclip(3, true, 3.0, 3.5),
    "h_cap=" + OwnShipGuard.holdNoclip(100, false, 3.0, 2.0),
    "lc_window=" + LaunchClearance.ownBlastWindow(59) + "/" + LaunchClearance.ownBlastWindow(60),
    "lc_ground=" + LaunchClearance.holdNoclip(3, false, true, 1.0, 2.0)}));
}}
"""
    files = {f"com/yourname/radaraddon/{k}": v for k, v in pure.items()}
    files["com/yourname/radaraddon/GuardUnits.java"] = harness
    out, err = javac(files, "com.yourname.radaraddon.GuardUnits")
    if out is None:
        return [(False, "U compiles: " + err)]
    kv = dict(x.split("=") for x in out.split())
    want = {"own_launch": "true", "own_sub": "true", "own_spawn": "true", "own_enemy": "false", "own_ground": "false",
            "own_zero": "false", "fuze_enemy": "true", "fuze_own": "false", "fuze_none": "true", "c59": "true",
            "c60": "false", "cfar": "false", "clate": "false", "cnoship": "false", "h_first": "true",
            "h_closing": "true", "h_blocked": "true", "h_go": "false", "h_cap": "false", "lc_window": "true/false",
            "lc_ground": "true"}
    return [(kv.get(k) == v, f"U {k} = {v} (got {kv.get(k)})") for k, v in want.items()]


def sim(pure):
    files = {f"com/yourname/radaraddon/{k}": v for k, v in pure.items()}
    files["com/yourname/radaraddon/GuardSim.java"] = HARNESS
    out, err = javac(files, "com.yourname.radaraddon.GuardSim")
    if out is None:
        return [(False, "S compiles: " + err)], ""
    line = out.splitlines()[0]
    kv = dict(x.split("=") for x in line.split())
    n = {k: int(v) for k, v in kv.items()}
    return [
        (n["scenarios"] == 56, f"S scenarios: 8 ship motions x physics lead -3..+3 = {n['scenarios']}"),
        (n["aSub"] > 0 and n["aEvents"] == 0,
         f"A rule 1: own-hull / sub-ship contacts under desync -> 0 events (sub-ship contacts seen: {n['aSub']})"),
        (n["bMissed"] == 0, f"B rule 3: every burst within 1.5 blocks of the real hull in the first 60 ticks cancelled (missed {n['bMissed']})"),
        (n["legitTried"] > 400 and n["bLegitCancelled"] == 0,
         f"B {n['legitTried']} legitimate bursts beside the hull (real hull > 2.5 blocks in the desync band), after 60 ticks, late context: none cancelled ({n['bLegitCancelled']})"),
        (n["bOldCancelled"] > 0, f"B old AABB+8 rule would have cancelled {n['bOldCancelled']} of those legitimate bursts"),
        (n["cReleases"] > 0 and n["cContacts"] == 0,
         f"C rule 4: after separation release no round touches its own physics hull for 30 ticks ({n['cReleases']} releases, {n['cContacts']} contacts)"),
        (n["cOldContacts"] > 0, f"C old fixed 8-tick release puts rounds into the hull: {n['cOldContacts']} contact ticks"),
    ], out


def wiring(src):
    s, mgs = src["safety"] or "", src["mgs"] or ""
    blast = body(s, "public static boolean isOwnShipBlast(Entity entity, Vec3 pos)")
    window = body(s, "static boolean ownShipBlastWindow(Entity entity, Vec3 pos, long launch)")
    guide = body(mgs, "private static String guideMissile(")
    hit = body(s, "public static boolean isOwnShipHit(Entity projectile, HitResult hit)")
    wants = body(s, "public static boolean wantsLaunchNoclip(Entity entity)")
    hold = body(s, "static boolean holdForHullClearance(Entity entity)")
    det = body(mgs, "private static void detonateGuidedMissile(")
    return [
        ("occupyingShip(" not in blast and "return ownShipBlastWindow(entity, pos, launch);" in blast,
         "W rule 3: isOwnShipBlast = the narrow window only (no 'inside launch voxels at any age')"),
        ("OwnShipGuard.cancelBlast(true, false, entity.tickCount, near)" in window and "LaunchClearance.blastSegments" in s
         and "OwnShipGuard.BLAST_RADIUS" in s and "launchGroup(sl, launch)" in window and "NBT_CTX_LATE" in window,
         "W rule 3: launch / spawn / group voxels within 2 blocks, physics lead swept, not a late context"),
        ("public static final int OWN_BLAST_TICKS = OwnShipGuard.BLAST_TICKS;" in (src["lc"] or ""), "W rule 3: LaunchClearance window = 60 ticks"),
        ("stillInsideLaunchShip" not in guide and "BreadMissileVsSafety.isOwnShipBlast(missile, pos) || !fuzeTargetsOk(missile)" in guide
         and "boolean canDetonate = armed && !ownHull;" in guide, "W G1: canDetonate without the AABB+8 rule"),
        ("BreadMissileVsSafety.fuzeTargetOk(missile, n.getLong(\"target_ship\"))" in mgs
         and "BreadMissileVsSafety.fuzeTargetOk(missile, n.getLong(\"ai_target_ship\"))" in mgs, "W rule 2: both ship targets checked"),
        ("fuzeTargetOk(m,shipId)" in (src["ir"] or ""), "W rule 2: IR ship fuze never on an own heat source"),
        ("OwnShipGuard.ownHull(hitShip, launch, 0L, launchGroup(groupLevel, launch))" in hit, "W rule 1: arrow hits on the launch group ignored"),
        ("OwnShipGuard.ownHull(id, launch, 0L, own)" in (src["hull"] or "") and "launchGroup(level, launch)" in (src["hull"] or ""),
         "W rule 1: HullContactFuze sweep skips the launch group"),
        ("radar$ownHullPass(self, blockHitResult.getBlockPos())" in (src["mixin"] or "") and "OwnShipCbcBridge" in (src["mixin"] or "")
         and 'Class.forName("com.yourname.radaraddon.munitions.OwnShipCbcBridge", true, cl)' in (src["mixin"] or ""),
         "W rule 1: CBC own shells pass their launch ship (mixin -> reflection bridge only)"),
        ("OwnShipCbcBridge.stampLaunch(level, poce, projectile)" in (src["naval"] or "")
         and "OwnShipGuard.ownHull(hit, launch, 0L" in (src["cbc"] or ""), "W rule 1: CBC shell stamped at the muzzle, own group transparent"),
        ("separationHold(entity)" in wants and "(entity.tickCount < EJECT_NOCLIP_TICKS && !separates)" in wants
         and "LaunchClearance.holdNoclip(entity.tickCount, true, clear, prev, seat)" in hold and "BombDropSafe.isDropTagged(entity)" in hold,
         "W rule 4: rack missiles release by separation; bombs keep the fixed window (NB-1)"),
        ("ignore_hit:own_hull" in s and "noteIgnoredHit(projectile, event.getRayTraceResult())" in mgs
         and "cbc_own_hull_pass" in (src["cbc"] or ""), "W rule 5: ignored hits logged"),
        ("e.tickCount < BreadMissileVsSafety.armingTicks(e)" in (src["ads"] or ""), "W G2: rack AAM proximity safety = arming time"),
        ("sam_refused_discard" in det and "missile.discard();" in det[det.find("sam_refused_discard"):det.find("sam_refused_discard") + 300],
         "W G4: refused SAM discarded, logged"),
        ("if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(missile, missile.position())) return;" in det
         and "runtime_no_record_fallthrough" in (src["runtime"] or "") and "remove(RepresentationAdapter.LOGICAL);return false;" in (src["runtime"] or ""),
         "W G5: no record -> normal burst, logged"),
        ("airburst && !canDetonateNow(missile)" in mgs and "aam_airburst_gated:" in mgs, "W G6: seeker air burst through the fuze gate"),
    ]


MUTANTS = [
    ("rule 1 group ignored", "OwnShipGuard.java", "for (long id : launchGroup) {\n\t\t\tif (id == hitShip) return true;\n\t\t}", ""),
    ("rule 1 spawn ship ignored", "OwnShipGuard.java", "if (spawnShip != 0L && hitShip == spawnShip) return true;", ""),
    ("rule 2 fuze on own", "OwnShipGuard.java", "return !ownHull(target, launch, spawnShip, launchGroup);", "return true;"),
    ("rule 3 window 100", "OwnShipGuard.java", "public static final int BLAST_TICKS = 60;", "public static final int BLAST_TICKS = 100;"),
    ("rule 3 radius 8 (AABB-like)", "OwnShipGuard.java", "public static final double BLAST_RADIUS = 2.0;", "public static final double BLAST_RADIUS = 8.0;"),
    ("rule 3 late context cancels", "OwnShipGuard.java", "return launchKnown && !lateContext &&", "return launchKnown &&"),
    ("rule 3 no physics lead", "LaunchClearance.java", "public static final int LEAD_TICKS = 4;", "public static final int LEAD_TICKS = 0;"),
    ("rule 3 no physics lag", "LaunchClearance.java", "public static final int LAG_TICKS = 3;", "public static final int LAG_TICKS = 0;"),
    ("rule 4 clear only", "OwnShipGuard.java", "return !(clear && receding(prevSeatDist, seatDist));", "return !clear;"),
    ("rule 4 receding only", "OwnShipGuard.java", "return !(clear && receding(prevSeatDist, seatDist));", "return !receding(prevSeatDist, seatDist);"),
    ("rule 4 no cap", "OwnShipGuard.java", "if (ageTicks >= MAX_HOLD_TICKS) return false;", ""),
]


def run(pure, src, quiet=False):
    res = units(pure)
    s_res, out = sim(pure)
    res += s_res + wiring(src)
    if not quiet:
        for ok, n in res:
            print(("PASS " if ok else "FAIL ") + n)
        if out and "\n" in out.strip():
            print("  notes: " + " | ".join(out.strip().splitlines()[1:12]))
    return [n for ok, n in res if not ok]


def main():
    rev = sys.argv[sys.argv.index("--rev") + 1] if "--rev" in sys.argv else None
    pure = {f: read(rev, f) for f in PURE}
    if any(v is None for v in pure.values()):
        print(f"FAIL pure classes missing at {rev}: {[f for f, v in pure.items() if v is None]}")
        print("test_own_ship_guard: FAIL")
        return 1
    src = {k: read(rev, v) for k, v in WIRE.items()}
    src["lc"] = pure["LaunchClearance.java"]
    failed = run(pure, src)
    rc = 0 if not failed else 1
    if rev is None and not failed:
        for name, f, a, b in MUTANTS:
            if a not in pure[f]:
                print(f"FAIL mutant anchor missing: {name}")
                rc = 1
                continue
            m = dict(pure)
            m[f] = pure[f].replace(a, b, 1)
            msrc = dict(src)
            msrc["lc"] = m["LaunchClearance.java"]
            caught = run(m, msrc, quiet=True)
            print(("PASS mutant caught: " if caught else "FAIL mutant survived: ") + name)
            rc |= 0 if caught else 1
    print(f"test_own_ship_guard: {'PASS' if rc == 0 else 'FAIL'} ({len(failed)} failed); compile/live NOT_RUN")
    return rc


if __name__ == "__main__":
    sys.exit(main())
