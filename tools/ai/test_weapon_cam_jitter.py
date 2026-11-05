#!/usr/bin/env python3
"""WCAM-2 (user 11-05): weapon camera (B) "来回抽搐，甚至还能改变视角朝向".

Root causes addressed:
1. Source chatter: the camera chose client copy vs fresh server pose per frame with one 8-block rule; a fast round whose client
   copy hovers ~8 blocks off flipped every few frames (and a >20-block flip snapped). Fix: WeaponChaseSource hysteresis
   (enter 8 blocks, leave under 4 for 0.25 s after >=0.5 s) + WeaponChaseRig.glideOnce on a real switch.
2. Camera shake (CamerashakeProcedure) replaced this frame's yaw/pitch with the main camera's (= the player's look), throwing
   the weapon camera back to the player's heading during nearby blasts. Fix: shake is added to the event's angles.
3. Off-screen sensor feeds fired ComputeCameraAngles through the weapon camera (extra rig step on the feed's pass). Fix: skip.
Mouse look-around is the 10-22 design (WT style): it turns the view and swings back astern 1 s after hands-off; it never
changes the chase direction. Checked here.

Frame simulation with production WeaponChaseSource + WeaponChaseRig (Vec3/Mth doubles from test_observer_weapon_chase):
near (client copy ~8 blocks off) -> far (no client copy, server poses late/dropped) -> back -> high-speed turn.
Run: python tools/ai/test_weapon_cam_jitter.py
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

from test_munition_terrain import java_tools
from test_observer_weapon_chase import STUBS

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SOURCE = J / "client/WeaponChaseSource.java"
RIG = J / "client/WeaponChaseRig.java"

SIM = r'''package com.yourname.radaraddon.client;
import net.minecraft.util.Mth; import net.minecraft.world.phys.Vec3; import java.util.*;
public class JitterSim {
  static final double SPEED = 25.0;   // blocks per tick (500 m/s)
  /** Truth position at time s (seconds): straight, climbing, then a 70 deg/s turn from 8 s. */
  static Vec3 truth(double s) {
    double yaw = 0, x = 0, z = 0, step = 0.005;
    for (double t = 0; t < s - 1e-12; t += step) { double h = Math.min(step, s - t); if (t >= 8.0) yaw += Math.toRadians(70) * h; x += Math.sin(yaw) * SPEED * 20 * h; z += Math.cos(yaw) * SPEED * 20 * h; }
    return new Vec3(x, 120 + s * 6, z);
  }
  static double[] TRUTH; static double TSTEP = 0.001;
  static Vec3 at(double s) { int i = (int) Math.max(0, Math.min(TRUTH.length / 3 - 2, Math.floor(s / TSTEP))); double f = s / TSTEP - i;
    return new Vec3(TRUTH[i*3] + (TRUTH[i*3+3]-TRUTH[i*3]) * f, TRUTH[i*3+1] + (TRUTH[i*3+4]-TRUTH[i*3+1]) * f, TRUTH[i*3+2] + (TRUTH[i*3+5]-TRUTH[i*3+2]) * f); }
  interface Src { int select(long now, boolean c, boolean fresh, boolean has, double d2); boolean switched(); }
  static Src legacy() { return new Src() { public int select(long n, boolean c, boolean f, boolean h, double d){ return c && !(f && d > 64.0) ? 1 : h ? 2 : 0; } public boolean switched(){ return false; } }; }
  static Src prod() { WeaponChaseSource w = new WeaponChaseSource(); return new Src() { public int select(long n, boolean c, boolean f, boolean h, double d){ return w.select(n, c, f, h, d); } public boolean switched(){ return w.switched(); } }; }
  static double wrap(double a) { a %= 360; if (a >= 180) a -= 360; if (a < -180) a += 360; return a; }
  static float yawOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.x, d.z)); }
  static float pitchOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.y, Math.sqrt(d.x*d.x + d.z*d.z))); }

  /** Returns {switches, spikeFrames, maxAccel, maxYawStep, maxPitchStep, backJumps, maxCamToRound}. */
  static double[] run(boolean useProd, boolean glide, long seed) {
    Src src = useProd ? prod() : legacy();
    WeaponChaseRig rig = new WeaponChaseRig();
    Random r = new Random(seed);
    long t0 = 1_000_000_000L, now = t0;
    // server pose bookkeeping (as onServerState)
    boolean hasPose = false, hasPrev = false; double sx=0,sy=0,sz=0,px=0,py=0,pz=0; long gap = 100_000_000L, base = 100_000_000L, poseNs = 0, lastArr = 0;
    List<long[]> inFlight = new ArrayList<>(); List<double[]> inFlightPos = new ArrayList<>();
    int lastTick = -1, switches = 0, lastSrc = 0, spikes = 0, back = 0; double maxAcc = 0, maxYaw = 0, maxPitch = 0, maxDist = 0;
    Vec3 prevCam = null, prevVel = null; float prevYaw = 0, prevPitch = 0; double prevDt = 0;
    for (int f = 0; f < 700; f++) {
      long dtNs = 8_000_000L + r.nextInt(18_000_000); now += dtNs; double s = (now - t0) / 1e9; double dt = Math.min(0.1, dtNs / 1e9);
      int tick = (int) Math.floor(s * 20);
      while (lastTick < tick) { lastTick++;   // server sends a pose every 2 ticks; 15% dropped; 40-110 ms latency
        if (lastTick % 2 == 0 && r.nextDouble() > 0.15) { Vec3 p = at(lastTick / 20.0); long arr0 = Math.max(lastArr, t0 + (long) (lastTick * 50_000_000L) + 60_000_000L + r.nextInt(20_000_000)); lastArr = arr0; inFlight.add(new long[]{arr0}); inFlightPos.add(new double[]{p.x, p.y, p.z}); } }
      for (int i = 0; i < inFlight.size(); ) { if (inFlight.get(i)[0] <= now) { double[] q = inFlightPos.remove(i); long arr = inFlight.remove(i)[0];
          if (hasPose) { px = sx; py = sy; pz = sz; hasPrev = true; } hasPose = true; sx = q[0]; sy = q[1]; sz = q[2];
          if (hasPrev && poseNs > 0L) { long iv = arr - poseNs;
            if (useProd) { int k = WeaponChaseSource.periods(iv, base); if (k == 1) base = WeaponChaseSource.nextBase(base, iv); gap = k * base; }
            else gap = Math.max(40_000_000L, Math.min(500_000_000L, (long) (gap * .7 + iv * .3))); }
          poseNs = arr; } else i++; }
      // client copy: present near (0-3 s), absent far (3-6 s), back (6-12 s); it trails the server pose by 12-20 ms more
      // (6-10 blocks: right on the old 8-block rule); stuck at one point 10.5-11.5 s (the 10-22 "view stays at launch" case)
      boolean client = s < 3.0 || s >= 6.0;
      double lag = 0.086 + 0.004 * Math.sin(s * 3.0);
      Vec3 pc = !client ? null : (s >= 10.5 && s < 11.5) ? at(10.5 - lag) : at(s - lag);
      Vec3 ps = null, pv = null, velS = Vec3.ZERO;
      if (hasPose) { Vec3 cur = new Vec3(sx, sy, sz);
        if (hasPrev) { Vec3 prev = new Vec3(px, py, pz); velS = cur.subtract(prev).scale(1.0e9 / Math.max(40_000_000L, gap));
          double age = poseNs <= 0 ? 0 : Mth.clamp((now - poseNs) / 1.0e9, 0.0, 0.25); ps = cur.add(velS.scale(age)); pv = cur.subtract(prev); }
        else { ps = cur; pv = new Vec3(0, 0, 1); } }
      boolean fresh = ps != null && poseNs > 0L && now - poseNs < 400_000_000L;
      int which = src.select(now, pc != null, fresh, ps != null, pc != null && ps != null ? pc.distanceToSqr(ps) : 0.0);
      if (glide && src.switched()) rig.glideOnce();
      if (which != lastSrc && which != 0 && lastSrc != 0) switches++; if (which != 0) lastSrc = which;
      Vec3 p = null, v = null;
      if (which == 1) { p = pc; boolean stuck = s >= 10.5 && s < 11.5; v = stuck ? Vec3.ZERO : pc.subtract(at(s - lag - 0.05)); velS = v.scale(20.0); }
      else if (which == 2) { p = ps; v = pv; }
      if (!rig.follow(now, dt, p, v == null ? Vec3.ZERO : v, velS, 1.0, null)) continue;
      Vec3 cam = rig.camera(), look = rig.lookAt().subtract(cam); float yaw = yawOf(look), pitch = pitchOf(look);
      Vec3 model = pc != null ? pc : ps;   // what is drawn: the client copy, else the WCAM-1 stand-in at the server pose
      boolean settle = f < 30 || near(s, 3.0) || near(s, 6.0) || (s >= 10.5 && s < 12.1);   // stuck copy: what is drawn there is wrong anyway
      if (model != null && !settle) { Vec3 lk = rig.lookAt().subtract(cam), md = model.subtract(cam);
        double ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (lk.x*md.x + lk.y*md.y + lk.z*md.z) / (lk.length() * md.length())))));
        maxDist = Math.max(maxDist, ang); }
      if (prevCam != null && !settle) {
        Vec3 vel = cam.subtract(prevCam).scale(1.0 / dt);
        if (prevVel != null) { double acc = vel.subtract(prevVel).length() / dt; maxAcc = Math.max(maxAcc, acc); if (acc > 15000) { spikes++; if (DEBUG && spikes < 12) System.out.printf(Locale.ROOT, (useProd ? "NEW " : "OLD ") + "f=%d s=%.3f src=%d acc=%.0f%n", f, s, which, acc); } }
        Vec3 dir = rig.chaseDirection(); if (cam.subtract(prevCam).x * dir.x + cam.subtract(prevCam).y * dir.y + cam.subtract(prevCam).z * dir.z < 0) back++;
        maxYaw = Math.max(maxYaw, Math.abs(wrap(yaw - prevYaw)) / dt * 0.0166);
        maxPitch = Math.max(maxPitch, Math.abs(pitch - prevPitch) / dt * 0.0166);
        prevVel = vel; }
      prevCam = cam; prevYaw = yaw; prevPitch = pitch;
    }
    return new double[]{switches, spikes, maxAcc, maxYaw, maxPitch, back, maxDist};
  }

  static boolean DEBUG = System.getenv("WDEBUG") != null;
  static boolean near(double s, double at) { return s >= at && s < at + 0.6; }
  static int fails = 0;
  static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }

  public static void main(String[] a) {
    TRUTH = new double[(int) (12 / TSTEP) * 3 + 6];
    { double yaw = 0, x = 0, z = 0; for (int i = 0; i < TRUTH.length / 3; i++) { double s = i * TSTEP; if (s >= 8.0) yaw += Math.toRadians(70) * TSTEP; TRUTH[i*3] = x; TRUTH[i*3+1] = 120 + s * 6; TRUTH[i*3+2] = z; x += Math.sin(yaw) * SPEED * 20 * TSTEP; z += Math.cos(yaw) * SPEED * 20 * TSTEP; } }
    boolean onlyProd = a.length > 0 && a[0].equals("prod");
    double worstSwitch = 0, worstSpike = 0, worstAcc = 0, worstYaw = 0, worstBack = 0, worstDist = 0, oldSwitch = 1e9, oldSpike = 1e9, oldOff = 1e9;
    for (long seed = 1; seed <= 6; seed++) {
      double[] n = run(true, true, seed);
      worstSwitch = Math.max(worstSwitch, n[0]); worstSpike = Math.max(worstSpike, n[1]); worstAcc = Math.max(worstAcc, n[2]);
      worstYaw = Math.max(worstYaw, Math.max(n[3], n[4])); worstBack = Math.max(worstBack, n[5]); worstDist = Math.max(worstDist, n[6]);
      if (!onlyProd) { double[] o = run(false, false, seed); oldSwitch = Math.min(oldSwitch, o[0]); oldSpike = Math.min(oldSpike, o[1]); oldOff = Math.min(oldOff, o[6]); }
    }
    System.out.printf(Locale.ROOT, "new: switches<=%.0f spikes<=%.0f maxAccel=%.0f b/s2 maxTurn/frame=%.2f deg backSteps<=%.0f modelOffCentre<=%.1f deg%n", worstSwitch, worstSpike, worstAcc, worstYaw, worstBack, worstDist);
    if (!onlyProd) System.out.printf(Locale.ROOT, "old (pre-WCAM-2 rule): switches>=%.0f spikes>=%.0f modelOffCentre>=%.1f deg%n", oldSwitch, oldSpike, oldOff);
    check(worstSwitch <= 4, "source switches only at real transitions (near->far->back, at most one drift latch)");
    check(worstSpike == 0, "no camera acceleration spikes (>15000 b/s2, a source flip makes 40000+) across near/far/back/turn with late and dropped poses");
    check(worstYaw < 3.0, "view turns at most 3 deg per 60 Hz frame (high-speed turn included)");
    check(worstBack == 0, "camera never steps backwards along the chase direction");
    check(worstDist < 10, "the drawn round stays near the crosshair (< 10 deg off the view axis)");
    if (!onlyProd) { check(oldSwitch >= 20 && oldOff >= 20, "old rule on the same input: chatters and draws the round far off the crosshair (regression reproduces)"); }

    // glide: a 40-block source switch eases instead of snapping; a new round (no glide) still snaps
    WeaponChaseRig g = new WeaponChaseRig(); long t = 1_000_000_000L; Vec3 dirZ = new Vec3(0, 0, 1);
    for (int i = 0; i < 10; i++) { t += 16_000_000L; g.follow(t, .016, new Vec3(0, 100, i), dirZ, Vec3.ZERO, 1, null); }
    Vec3 before = g.target(); g.glideOnce(); t += 16_000_000L; g.follow(t, .016, new Vec3(40, 100, 9), dirZ, Vec3.ZERO, 1, null);
    check(g.target().distanceTo(before) < 10, "glide: 40-block switch moves the chased point gradually (" + String.format(Locale.ROOT, "%.1f", g.target().distanceTo(before)) + ")");
    for (int i = 0; i < 40; i++) { t += 16_000_000L; g.follow(t, .016, new Vec3(40, 100, 9), dirZ, Vec3.ZERO, 1, null); }
    check(g.target().distanceTo(new Vec3(40, 100, 9)) < 0.5, "glide: converges onto the new source");
    t += 16_000_000L; g.follow(t, .016, new Vec3(-60, 100, 9), dirZ, Vec3.ZERO, 1, null);
    check(g.target().distanceTo(new Vec3(-60, 100, 9)) < 1e-9, "glide is one-shot: a later 100-block jump (new round) snaps");
    WeaponChaseRig far = new WeaponChaseRig(); t += 16_000_000L; far.follow(t, .016, new Vec3(0, 0, 0), dirZ, Vec3.ZERO, 1, null);
    far.glideOnce(); t += 16_000_000L; far.follow(t, .016, new Vec3(500, 0, 0), dirZ, Vec3.ZERO, 1, null);
    check(far.target().x == 500, "glide never crawls over 200+ blocks (snaps)");

    // mouse: look-around by design, swings back astern 1 s after hands-off, never changes the chase direction
    WeaponChaseRig m1 = new WeaponChaseRig(), m2 = new WeaponChaseRig(); t = 1_000_000_000L; double maxOff = 0, endOff = 0; boolean sameDir = true;
    for (int i = 0; i < 300; i++) { t += 16_666_667L; Vec3 p = new Vec3(Math.sin(i * .01) * 50, 100, i * 8.0), v = new Vec3(Math.cos(i * .01) * .5, 0, 8);
      if (i == 30) m1.look(40, 0, t);
      m1.follow(t, 1 / 60.0, p, v, v.scale(60), 1, null); m2.follow(t, 1 / 60.0, p, v, v.scale(60), 1, null);
      sameDir &= m1.chaseDirection().x == m2.chaseDirection().x && m1.chaseDirection().z == m2.chaseDirection().z;
      double off = Math.abs(wrap(yawOf(m1.lookAt().subtract(m1.camera())) - yawOf(m2.lookAt().subtract(m2.camera()))));   // view heading
      if (i > 30 && i < 85) maxOff = Math.max(maxOff, off); if (DEBUG && i > 28 && i < 40) System.out.println("mouse i=" + i + " off=" + off); if (i == 299) endOff = off; }
    check(maxOff > 8, "mouse orbits the camera round the round while held, view heading moves (" + String.format(Locale.ROOT, "%.0f", maxOff) + " deg)");
    check(endOff < 2, "hands off: back astern within ~3 s (" + String.format(Locale.ROOT, "%.2f", endOff) + " deg)");
    check(sameDir, "mouse never changes the chase direction (course lock)");

    // hysteresis unit checks
    WeaponChaseSource s = new WeaponChaseSource(); long n0 = 1_000_000_000L;
    check(s.select(n0, true, true, true, 10 * 10) == 1 && s.select(n0 + 1, true, true, true, 40 * 40) == 1, "client copy 10-40 blocks off: keep following what is drawn");
    check(s.select(n0 + 2, true, true, true, 70 * 70) == 2 && s.switched(), "over 64 blocks (stuck/lost copy): server at once, flagged as a switch");
    check(s.select(n0 + 100_000_000L, true, true, true, 40 * 40) == 2, "back to 40 blocks: stays on the server (no flip-flop)");
    check(s.select(n0 + 200_000_000L, true, true, true, 20 * 20) == 2 && s.select(n0 + 450_000_000L, true, true, true, 20 * 20) == 2, "under 24 blocks but held < 0.5 s: stays");
    check(s.select(n0 + 600_000_000L, true, true, true, 20 * 20) == 1 && s.switched(), "after 0.5 s and 0.25 s calm under 24 blocks: back to the client copy");
    check(s.select(n0 + 700_000_000L, false, true, true, 0) == 2 && s.select(n0 + 710_000_000L, true, true, true, 50 * 50) == 1, "client copy gone -> server; back within 64 blocks -> client at once (no latch)");
    WeaponChaseSource h = new WeaponChaseSource(); h.select(n0, true, true, true, 70 * 70); boolean held = true;
    for (int i = 1; i <= 30; i++) held &= h.select(n0 + i * 50_000_000L, true, true, true, 40 * 40) == 2;
    check(held, "latched copy that settles 40 blocks off (between 24 and 64) stays on the server for 1.5 s (hysteresis band)");
    check(WeaponChaseSource.periods(100_000_000L, 100_000_000L) == 1 && WeaponChaseSource.periods(140_000_000L, 100_000_000L) == 1
        && WeaponChaseSource.periods(200_000_000L, 100_000_000L) == 2 && WeaponChaseSource.periods(2_000_000_000L, 100_000_000L) == 5, "pose periods: late = 1, one lost = 2, capped 5");
    check(s.select(n0 + 720_000_000L, true, false, true, 9999) == 1, "stale server pose: client copy");
    check(s.select(n0 + 730_000_000L, false, false, false, 0) == 0 && !s.switched(), "nothing: hold, not a switch");
    System.out.println(fails == 0 ? "SIM OK" : ("SIM FAILS " + fails));
    System.exit(fails == 0 ? 0 : 1);
  }
}
'''

fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def run(source_src, rig_src, quiet=False, prod_only=False):
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="wcam2-") as tmp:
        work = Path(tmp)
        files = []
        for name, body in STUBS.items():
            if name.endswith("WeaponChaseSource.java"):
                continue
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(body, encoding="utf-8")
            files.append(path)
        cdir = work / "com/yourname/radaraddon/client"
        cdir.mkdir(parents=True, exist_ok=True)
        for name, body in (("WeaponChaseSource.java", source_src), ("WeaponChaseRig.java", rig_src), ("JitterSim.java", SIM)):
            (cdir / name).write_text(body, encoding="utf-8")
            files.append(cdir / name)
        classes = work / "classes"
        c = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], capture_output=True, text=True)
        if c.returncode != 0:
            print(c.stderr)
            return False, "compile error"
        p = subprocess.run([java, "-cp", str(classes), "com.yourname.radaraddon.client.JitterSim", *(["prod"] if prod_only else [])],
                           capture_output=True, text=True)
        if not quiet:
            print(p.stdout.strip())
        return p.returncode == 0, (p.stdout.strip().splitlines() or ["no output"])[-1]


src, rig = SOURCE.read_text(encoding="utf-8"), RIG.read_text(encoding="utf-8")
ok, _ = run(src, rig)
check(ok, "frame simulation + glide + mouse + hysteresis on production WeaponChaseSource / WeaponChaseRig")

cam = (J / "client/MissileChaseCamController.java").read_text(encoding="utf-8")
shake = (J / "bread/procedures/CamerashakeProcedure.java").read_text(encoding="utf-8")


def wiring(cam, shake):
    fc = cam.split("private static void computeFollowCamera(float pt)")[1].split("private static void publishFarProxy")[0]
    ang = cam.split("public static void onCameraAngles(")[1][:700]
    return [
        ("SOURCE.select(now, pc != null, serverFresh, ps != null," in fc and "if (SOURCE.switched()) RIG.glideOnce();" in fc
         and "source == WeaponChaseSource.CLIENT" in fc and "source == WeaponChaseSource.SERVER" in fc, "camera source chosen once per frame through the hysteresis"),
        ("pc.distanceToSqr(ps) > 64.0" not in fc, "no per-frame threshold left in the controller"),
        ("posePeriods = WeaponChaseSource.periods(interval, poseBaseNs);" in cam and "poseGapNs = posePeriods * poseBaseNs;" in cam
         and "if (posePeriods == 1) poseBaseNs = WeaponChaseSource.nextBase(poseBaseNs, interval);" in cam, "server pose span counts lost poses (one time base for dead reckoning)"),
        (cam.count("SOURCE.reset();") >= 2, "latch reset on a new session and a new target"),
        ("if (CameraOwnership.feedCapturing()) return;" in ang and ang.index("feedCapturing") < ang.index("computeFollowCamera"),
         "off-screen feed pass does not step the chase rig"),
        ("event.setYaw((float) (event.getYaw() +" in shake and "event.setPitch((float) (event.getPitch() +" in shake
         and "event.setRoll((float) (event.getRoll() +" in shake and "getMainCamera()" not in shake,
         "camera shake adds to this frame's angles (never resets the view to the player's look)"),
    ]


for ok, what in wiring(cam, shake):
    check(ok, what)

MUTANTS = [
    ("no hysteresis (exit = enter)", "src", "EXIT2 = 24.0 * 24.0", "EXIT2 = 64.0 * 64.0"),
    ("no hold / calm time", "src", "HOLD_NS = 500_000_000L, CALM_NS = 250_000_000L", "HOLD_NS = 0L, CALM_NS = 0L"),
    ("latch never releases", "src", "if (nowNs - driftSinceNs >= HOLD_NS && nowNs - calmSinceNs >= CALM_NS) { drifted = false; calmSinceNs = 0L; }", ""),
    ("enter threshold dropped (stuck copy kept)", "src", "if (drift2 > ENTER2) {", "if (drift2 > 1.0e12) {"),
    ("switch never flagged", "src", "switched = last != NONE && pick != NONE && pick != last;", "switched = false;"),
    ("lost pose not counted", "src", "Math.min(5L, Math.round(intervalNs", "Math.min(1L, Math.round(intervalNs"),
    ("rig ignores glide", "rig", "if (point == null || (gap2 > 400.0 && !glide)) point = p;", "if (point == null || gap2 > 400.0) point = p;"),
    ("glide not one-shot", "rig", "if (glide && (point == null || gap2 <= 400.0 || gap2 > 40000.0)) glide = false;", "if (glide && (point == null || gap2 > 40000.0)) glide = false;"),
]
for name, which, old, new in MUTANTS:
    base = src if which == "src" else rig
    if old not in base:
        check(False, f"mutant '{name}': anchor missing")
        continue
    mut = base.replace(old, new, 1)
    ok, last = run(mut if which == "src" else src, mut if which == "rig" else rig, quiet=True, prod_only=True)
    check(not ok and last != "compile error", f"mutant '{name}' caught ({last})")

for name, old, new, which in [
    ("shake resets to the player's look", "event.setYaw((float) (event.getYaw() +", "event.setYaw((float) (net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getYRot() +", "shake"),
    ("feed guard dropped", "        if (CameraOwnership.feedCapturing()) return;\n", "", "cam"),
    ("glide not requested", "        if (SOURCE.switched()) RIG.glideOnce();\n", "", "cam"),
    ("pose span EMA as before", "            poseGapNs = posePeriods * poseBaseNs;", "            poseGapNs = poseBaseNs;", "cam"),
]:
    c2, s2 = cam, shake
    if which == "cam":
        c2 = cam.replace(old, new, 1)
    else:
        s2 = shake.replace(old, new, 1)
    check(not all(ok for ok, _ in wiring(c2, s2)), f"wiring mutant '{name}' caught")

print("ALL PASS (game/GL NOT_RUN)" if fails == 0 else f"FAILED {fails}")
sys.exit(1 if fails else 0)
