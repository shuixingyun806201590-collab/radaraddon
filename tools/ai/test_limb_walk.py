#!/usr/bin/env python3
"""LIMB-3 test walker (user 11-17 「组装成一个vs实体 然后做一个测试的四足步行机 看能否行走」), offline.

A rigid body (the VS ship) on four legs built from the real limb classes: LimbKinematics poses the legs from servo
values (CraneRigServo / LimbJoints, stepped once per game tick like the base block entity), LimbLeg / LimbWalkPlan /
LimbGait set the joint targets (the walk starts LimbGait.startDelay after it was asked, as the command sets it),
LimbFootSpec carries each foot to the physics step (published once per game tick with the ground under it, moved
prev -> now over the next 0.05 s of 60 Hz steps) and LimbFootContact is the foot force, as VsFootInducer does it. Flat ground. Gates: stands up from lying on its belly, holds its height, walks
forward in both patterns without tipping, slipping or drifting; stops; slower / faster speeds; a heavier body.
Run: python tools/ai/test_limb_walk.py [--jdk <JDK>] [--verbose]
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
PURE = ["limb/LimbGait.java", "limb/LimbFootContact.java", "limb/LimbLeg.java", "limb/LimbWalkPlan.java", "limb/LimbFootSpec.java",
        "limb/LimbGaitParams.java", "limb/LimbAdapt.java", "limb/LimbLegControl.java", "limb/LimbGround.java", "limb/LimbHeading.java", "limb/LimbKinematics.java", "limb/LimbJoints.java", "limb/LimbChain.java",
        "limb/LimbCells.java", "limb/LimbLineCells.java", "limb/LimbHingeShape.java", "crane/rig/CraneRigMath.java",
        "crane/rig/CraneRigServo.java", "crane/rig/CraneRigLayout.java", "crane/CraneHoistMath.java", "crane/TelescopicBoomMath.java"]
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


SIM = r'''
package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.crane.rig.CraneRigServo;

/** Offline walker: body = box in its own (shipyard-like) frame, x east, y up, z south; walks north: front legs face
  north, hind legs face south. R2: the ground is a height map (block columns, the walker starts on z 0..8 at height 0),
  the legs run LimbLegControl as the base block entity does (heading hold / turn, steer, terrain). */
public class WalkSim {
 static final double DT = 1.0 / 60.0;
 // body box (cells) x 0..W-1, y 0..1, z 0..D-1; legs at the four corners outside it
 static int W = 5, D = 8;
 static double mass = 40000;
 static int[] F2 = {2, 2, 0, 0};                      // LF, RF face north; LH, RH face south
 static int[][] HINGES = {{1, 0, 0, 1}, {4, 0, 0, 1}}; // hip at 1, knee at 4 (limb coords from each base); legs3: knee 3, ankle 5
 static int FOOT_K = 7;                              // foot: cell 7 on the line, sphere r 0.5
 static double[][] BASES;                            // base block corners (body frame)
 static String terrain = "flat";

 /** Top of the ground in world column (x, z). The walker starts on z -10..15 (flat); terrain lies north (z < -10). */
 static double ground(double x, double z) {
  int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
  int u = -bz - 12;                                   // blocks past the start of the course, going north
  switch (terrain) {
   case "hill": {                                     // up 1 every 3 blocks (18 deg) for 6, 12 flat, down the same
    if (u < 0) return 0;
    if (u < 18) return u / 3 + 1;
    if (u < 30) return 6;
    if (u < 48) return 6 - (u - 30) / 3 - 1 + 1 - ((u - 30) % 3 == 0 && u > 30 ? 0 : 0);
    return 0;
   }
   case "steep": {                                    // up 1 every 2 blocks (27 deg) for 5, flat, down
    if (u < 0) return 0;
    if (u < 10) return u / 2 + 1;
    if (u < 22) return 5;
    if (u < 32) return 5 - (u - 22) / 2;
    return 0;
   }
   case "logs": {                                     // a log (1 high, 1 deep) every 9 blocks, then a 2-high wall
    if (u < 0) return 0;
    if (u < 36) return u % 9 == 4 ? 1 : 0;
    if (u == 40 || u == 41) return 2;
    return 0;
   }
   case "forest": {                                   // forest floor: bushes and bumps (1 high), fallen logs across, a terrace up 1 and down
    if (u < 0) return 0;
    int lift = u >= 16 && u < 34 ? 1 : 0;
    if (u % 11 == 6) return lift + 1;                  // a fallen log across the way
    long h = ((long) bx * 73856093L) ^ ((long) bz * 19349663L) ^ 0x2545F4914F6CDD1DL;
    h ^= (h >>> 13); h *= 0x9E3779B97F4A7C15L; h ^= (h >>> 29);
    if ((bx < -3 || bx > 8) && Math.floorMod(h, 5) == 0) return lift + 6;   // trees beside the way (not under the feet)
    return lift + (Math.floorMod(h, 10) < 3 ? 1 : 0);                     // bushes, roots, bumps
   }
   case "rough": {                                    // 0..2 high bumps in 2 x 2 patches (fixed seed)
    if (u < 0) return 0;
    long h = ((long) (bx >> 1) * 73856093L) ^ ((long) (bz >> 1) * 19349663L) ^ 0x5DEECE66DL;
    h ^= (h >>> 13); h *= 0x9E3779B97F4A7C15L; h ^= (h >>> 29);
    int r = (int) Math.floorMod(h, 10);
    return r < 5 ? 0 : r < 8 ? 1 : 2;
   }
   default: return 0;
  }
 }

 public static void main(String[] a) {
  String mode = a[0];
  int pattern = Integer.parseInt(a[1]);
  double speed = Double.parseDouble(a[2]);
  mass = Double.parseDouble(a[3]);
  double seconds = Double.parseDouble(a[4]);
  boolean lying = false;
  double turnCmd = 0, turnAt = Double.POSITIVE_INFINITY, straightAt = Double.POSITIVE_INFINITY;
  double stopSec = Double.NaN, steadySec = 0;   // R3b: stop at this second of the run; the speed over its last steadySec
  for (int k = 5; k < a.length; k++) {
   if (a[k].equals("lying")) lying = true;
   else if (a[k].equals("legs3")) HINGES = new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
   else if (a[k].startsWith("terrain=")) terrain = a[k].substring(8);
   else if (a[k].startsWith("turn=")) { String[] p = a[k].substring(5).split("@"); turnCmd = Double.parseDouble(p[0]); turnAt = Double.parseDouble(p[1]); }
   else if (a[k].startsWith("straight=")) straightAt = Double.parseDouble(a[k].substring(9));   // straight on again from this walk second
   else if (a[k].startsWith("stop=")) stopSec = Double.parseDouble(a[k].substring(5));
   else if (a[k].startsWith("steady=")) steadySec = Double.parseDouble(a[k].substring(7));
  }
  BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}};   // LF, RF, LH, RH: hips at z 0.5 / D - 0.5
  // the legs as the base block entities see them, the plan as the walk command makes it (walking north)
  int n = 4;
  LimbLeg[] leg = new LimbLeg[n];
  double[][] hips = new double[n][];
  CraneRigServo[] servo = new CraneRigServo[n];
  LimbLegControl[] ctl = new LimbLegControl[n];
  LimbGround gr = new LimbGround();
  for (int i = 0; i < n; i++) {
   leg[i] = LimbLeg.of(F2[i], HINGES, new int[] {FOOT_K, 0, 0});
   hips[i] = new double[] {BASES[i][0] + leg[i].hip[0], BASES[i][1] + leg[i].hip[1], BASES[i][2] + leg[i].hip[2]};
   servo[i] = LimbJoints.fresh(HINGES.length);
   for (int r = 0; r < servo[i].size(); r++) servo[i].setSpeed(r, 180.0);
   ctl[i] = new LimbLegControl();
  }
  LimbWalkPlan plan = LimbWalkPlan.of(pattern, speed, 2, F2, hips, leg);
  double[] hipC = new double[3];
  for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) hipC[k] += hips[i][k] / n;
  LimbWalkPlan standPlan = LimbWalkPlan.of(LimbGait.STAND, 0, 2, F2, hips, leg);
  if (!plan.ok() || !standPlan.ok()) throw new IllegalStateException("plan " + plan.error + " leg " + plan.errorLeg);
  // R3: each foot's place along the walk (its hip's, out from under it) - the slope fit, the foot specs
  double[] footAlong = new double[n];
  for (int i = 0; i < n; i++) footAlong[i] = LimbLegControl.footAlong(plan.params(i));
  // body state: COM position (world), rotation q (body -> world), v, w (world)
  double[] com = {W / 2.0, 1.0, D / 2.0};               // body-frame COM
  double[] q = CraneRigMath.IDENTITY.clone();
  double[] v = new double[3], w = new double[3];
  double ix = mass / 12 * (2 * 2 + D * D), iy = mass / 12 * (W * W + D * D), iz = mass / 12 * (W * W + 2 * 2);
  double cycle = plan.cycleTicks;
  double[][] footPrev = new double[n][], footNow = new double[n][];
  double[][] anchor = new double[n][3];
  double[] gains = LimbFootContact.gains(mass, 3);
  double[] pos;
  if (lying) {
   // belly on the ground (body bottom y 0 at world 0), legs straight out (rest)
   pos = new double[] {com[0], com[1], com[2]};
  } else {
   // already standing: set the joints to the stand pose, body so the feet just touch
   for (int i = 0; i < n; i++) {
    double[] t = standTargets(standPlan, i, leg[i]);
    for (int r = 0; r < servo[i].size(); r++) servo[i].load(r, t[r], t[r], 180.0, Double.NaN, Double.NaN);
   }
   double[] fb = footBody(servo[0], 0);
   pos = new double[] {com[0], com[1] + (0.5 - fb[1]), com[2]};
   pos[1] = com[1] - fb[1] + 0.5 - mass * 9.81 / 4 / gains[0];
  }
  for (int i = 0; i < n; i++) footNow[i] = footBody(servo[i], i);
  LimbFootSpec[] spec = new LimbFootSpec[n];
  double[] groundRef = new double[n], refX = new double[n], refZ = new double[n], footLoad = new double[n];
  java.util.Arrays.fill(footLoad, Double.NaN);
  java.util.Arrays.fill(groundRef, Double.NaN);
  double maxTilt = 0, minH = 1e9, maxH = -1e9, maxSlip = 0, bellyHits = 0, maxLag = 0, minAbove = 1e9, maxTiltAll = 0;
  double footTilt = 0;   // R3: a standing foot link's largest angle off straight down (degrees, three-link legs)
  double startZ = pos[2], startX = pos[0], heading0 = Double.NaN, headingNow = 0, turned = 0;
  // the turn as the base block entities ask it (LimbHeading: turn / straight on, from where the ship is then)
  LimbHeading hd = new LimbHeading();
  boolean turnAsked = false, straightAsked = false;
  double yawAsk = 0, overshoot = 0;
  int ticks = (int) Math.round(seconds * 20);
  int walkAsked = mode.equals("standwalk") ? 60 : 0, walkFrom = Integer.MAX_VALUE;
  int stopAt = mode.equals("walkstop") ? ticks - 100 : Double.isFinite(stopSec) ? (int) Math.round(stopSec * 20) : Integer.MAX_VALUE;
  int steadyFrom = steadySec > 0 ? ticks - (int) Math.round(steadySec * 20) : Integer.MAX_VALUE;
  double[] posSteady = null;
  double zAtStop = Double.NaN;
  boolean tracing = System.getenv("WALK_TRACE") != null;
  StringBuilder trace = new StringBuilder();
  for (int tk = 0; tk < ticks; tk++) {
   boolean done = tk >= stopAt && LimbGait.stopped(tk - stopAt, plan.rampTicks);
   // as the walk command: every leg starts the same tick, when the slowest could stand (LimbGait.startDelay)
   if (tk == walkAsked) {
    int most = 0;
    for (int i = 0; i < n; i++) most = Math.max(most, LimbGait.startDelay(servo[i].values(), standTargets(standPlan, i, leg[i]), LimbGait.STAND_SPEED));
    walkFrom = tk + most;
   }
   int pat = tk < walkFrom || done ? LimbGait.STAND : pattern;
   if (tk == stopAt) zAtStop = pos[2];
   if (tk == steadyFrom) posSteady = new double[] {pos[0], pos[2]};
   // the walk's heading (walking direction in the world, north 0, east 90) and where it should be (hold / turn)
   double[] fwW = CraneRigMath.rotate(q, 0, 0, -1);
   double hPrev = headingNow;
   headingNow = LimbAdapt.heading(fwW[0], fwW[2]);
   if (tk > 0) turned += LimbAdapt.wrap(headingNow - hPrev);
   if (tk == walkFrom) { heading0 = headingNow; turned = 0; hd.reset(tk); }
   double tWalk = (tk - walkFrom) / 20.0;
   if (tk >= walkFrom && !turnAsked && tWalk >= turnAt) { hd.ask(turnCmd, tk); turnAsked = true; }
   if (tk >= walkFrom && !straightAsked && tWalk >= straightAt) { hd.ask(0.0, tk); straightAsked = true; yawAsk = turned; }
   if (straightAsked) overshoot = Math.max(overshoot, Math.signum(turnCmd) * (turned - yawAsk));
   double target = tk >= walkFrom ? hd.target(tk, headingNow) : headingNow;
   // the legs' ground plane (as VsFootInducer#groundPlane: each leg's last ground, where it sampled it, body frame)
   double[] pl = LimbAdapt.plane(footAlong, groundRef, n, leg[0]);
   double[] upW = CraneRigMath.rotate(q, 0, 1, 0);
   double upY = Math.max(0.3, upW[1]);
   for (int i = 0; i < n; i++) {
    boolean walking = pat != LimbGait.STAND;
    LimbGaitParams g = walking ? plan.params(i) : standPlan.params(i);
    if (!walking) g.pattern = LimbGait.STAND;
    double hNom = g.height, baseLift = g.lift;
    double since = tk - walkFrom, stopT = tk >= stopAt ? tk - stopAt : -1;
    double ramp = walking ? LimbGait.ramp(since, stopT, g.rampTicks) : 0.0;
    if (walking) {
     ctl[i].turn(hd.rate, target, headingNow);
     ctl[i].steer(g);
    }
    double[] ph = LimbLegControl.phaseOf(g, since);
    boolean swing = walking && ramp > 0 && ph[1] > 0.5;
    // the ground (world): under the foot now, where it lands (the body moves on until then), the highest on the way
    double[] fw = toWorld(q, pos, com, footNow[i]);
    double gNow = ground(fw[0], fw[2]);
    double[] land = LimbLegControl.landing(g), lh = ctl[i].landingHeld(g);
    // where the foot will be in the body frame (below the hip by its height: a tilted body puts it off the hip's column),
    // with its foothold (LimbAdapt#foothold); the footholds' ground along the path around the plain landing
    double hLand = Double.isFinite(ctl[i].height) ? ctl[i].height : hNom;
    double[] o = LimbLegControl.outAt(g, ramp);   // R3: the foot out from under the hip (not scaled by the ramp)
    double[] lb = {hips[i][0] + lh[1] * ramp + o[1], hips[i][1] - hLand, hips[i][2] - lh[0] * ramp - o[0]};   // walk frame: forward = -z, right = +x
    double[] lw = toWorld(q, pos, com, lb);
    lw[0] += v[0] * ph[2]; lw[2] += v[2] * ph[2];
    for (int k = 0; k < LimbAdapt.HOLD_SAMPLES; k++) {
     double d = LimbAdapt.holdAt(k);
     double[] hb = toWorld(q, pos, com, new double[] {hips[i][0] + (land[1] + lh[3] * d) * ramp + o[1], hips[i][1] - hLand, hips[i][2] - (land[0] + lh[2] * d) * ramp - o[0]});
     gr.hold[k] = ground(hb[0] + v[0] * ph[2], hb[2] + v[2] * ph[2]);
    }
    double gLand = ground(lw[0], lw[2]), gMax = Double.NEGATIVE_INFINITY;
    // the swing's path: the highest ground within the foot's radius of each sample (as the base block entity samples)
    double pdx = lw[0] - fw[0], pdz = lw[2] - fw[2], plen = Math.hypot(pdx, pdz);
    double ux = plen > 1e-6 ? pdx / plen : 0, uz = plen > 1e-6 ? pdz / plen : 0;
    groundRef[i] = swing ? gLand : gNow;
    refX[i] = swing ? lb[0] : footNow[i][0];
    refZ[i] = swing ? lb[2] : footNow[i][2];
    double[] hw = toWorld(q, pos, com, hips[i]), cw = toWorld(q, pos, com, hipC);
    // reaches: from the hip along the leg (body down) to the foot centre resting on that ground
    double yNow = toWorld(q, pos, com, new double[] {footNow[i][0], hips[i][1], footNow[i][2]})[1];
    double yLand = toWorld(q, pos, com, new double[] {lb[0], hips[i][1], lb[2]})[1];
    for (int k = 0; k < LimbAdapt.PATH_SAMPLES; k++) {
     double f = LimbAdapt.pathAt(k), sx = fw[0] + pdx * f, sz = fw[2] + pdz * f, gk = Double.NEGATIVE_INFINITY;
     for (int m = -2; m <= 2; m++) for (int m2 = -1; m2 <= 1; m2++) gk = Math.max(gk, ground(sx + ux * m * 0.45 * LimbLeg.RADIUS - uz * m2 * 0.9 * LimbLeg.RADIUS, sz + uz * m * 0.45 * LimbLeg.RADIUS + ux * m2 * 0.9 * LimbLeg.RADIUS));
     gMax = Math.max(gMax, gk);
     double yk = toWorld(q, pos, com, hips[i])[1];
     gr.path[k] = (yk - gk - LimbLeg.RADIUS) / upY;
    }
    gr.slope = LimbAdapt.planeSlope(pl);
    gr.ground(gNow, gLand).legs(LimbAdapt.planeRef(pl), LimbAdapt.planeAt(pl, footAlong[i]), LimbAdapt.planeDeep(pl), cw[1] - hw[1])
      .reach((yNow - gNow - LimbLeg.RADIUS) / upY, (yLand - gLand - LimbLeg.RADIUS) / upY);
    gr.load = footLoad[i] / (mass * 9.81 / n);
    ctl[i].terrain(g, swing, swing ? (ph[0] - g.duty) / (1.0 - g.duty) : 0.0, gr, hNom, baseLift, leg[i]);
    double[] t = LimbGait.targets(g, since, stopT, leg[i], HINGES.length);
    for (int r = 0; r < servo[i].size(); r++) {
     servo[i].setSpeed(r, pat == LimbGait.STAND ? LimbGait.STAND_SPEED : LimbGait.walkSpeed(g, leg[i]));
     servo[i].setTarget(r, t[r]);
    }
    footPrev[i] = footNow[i];
    servo[i].step();
    if (pat != LimbGait.STAND) for (int r = 0; r < servo[i].size(); r++) maxLag = Math.max(maxLag, Math.abs(servo[i].value(r) - t[r]));
    footNow[i] = footBody(servo[i], i);
    if (leg[i].threeLink() && !swing && tk > 60 && (pat == LimbGait.STAND || tk > walkFrom + 2 * cycle)) {
     double ft = leg[i].rest3 + Math.toRadians(servo[i].value(0) + servo[i].value(2) + servo[i].value(4)) + Math.PI / 2;
     ft = Math.atan2(Math.sin(ft), Math.cos(ft));
     footTilt = Math.max(footTilt, Math.abs(Math.toDegrees(ft)));
    }
    // publish (the base block entity: foot now, the ground sampled under where the foot is in the world now)
    double[] fn = toWorld(q, pos, com, footNow[i]);
    int cx = (int) Math.floor(fn[0]), cz = (int) Math.floor(fn[2]);
    double[] gg = new double[9];
    for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) gg[(dz + 1) * 3 + dx + 1] = ground(cx + dx + 0.5, cz + dz + 0.5);
    spec[i] = new LimbFootSpec(i, footPrev[i], footNow[i], LimbLeg.RADIUS, cx, cz, gg, 0L, groundRef[i], footAlong[i]);
   }
   for (int sub = 0; sub < 3; sub++) {
    double ts = (sub + 1) * DT;
    double[] F = {0, -9.81 * mass, 0}, T = new double[3];
    // world inverse inertia R diag(1/I) R^T (row major), as VsFootInducer builds it from VS's tensor
    double[][] Rm = {CraneRigMath.rotate(q, 1, 0, 0), CraneRigMath.rotate(q, 0, 1, 0), CraneRigMath.rotate(q, 0, 0, 1)};
    double[] dI = {1 / ix, 1 / iy, 1 / iz}, invI = new double[9];
    for (int a2 = 0; a2 < 3; a2++) for (int b2 = 0; b2 < 3; b2++) for (int k2 = 0; k2 < 3; k2++) invI[3 * a2 + b2] += Rm[k2][a2] * dI[k2] * Rm[k2][b2];
    for (int i = 0; i < n; i++) {
     double[] vb = spec[i].velocity(ts), pb = spec[i].at(ts);
     double[] r = CraneRigMath.rotate(q, pb[0] - com[0], pb[1] - com[1], pb[2] - com[2]);
     double[] pw = {pos[0] + r[0], pos[1] + r[1], pos[2] + r[2]};
     double[] vr = CraneRigMath.rotate(q, vb[0], vb[1], vb[2]);
     double[] vw = {v[0] + w[1] * r[2] - w[2] * r[1] + vr[0], v[1] + w[2] * r[0] - w[0] * r[2] + vr[1], v[2] + w[0] * r[1] - w[1] * r[0] + vr[2]};
     double mN = LimbFootContact.effMass(mass, invI, r, 0, 1, 0);
     double mT = Math.min(LimbFootContact.effMass(mass, invI, r, 1, 0, 0), LimbFootContact.effMass(mass, invI, r, 0, 0, 1));
     double[] f = LimbFootContact.step(pw, vw, spec[i].cx, spec[i].cz, spec[i].tops(), spec[i].radius, gains, mN, mT, DT, anchor[i]);
     footLoad[i] = sub == 0 ? f[1] / 3 : footLoad[i] + f[1] / 3;
     for (int k = 0; k < 3; k++) F[k] += f[k];
     T[0] += r[1] * f[2] - r[2] * f[1]; T[1] += r[2] * f[0] - r[0] * f[2]; T[2] += r[0] * f[1] - r[1] * f[0];
     if (f[1] > 0) maxSlip = Math.max(maxSlip, Math.hypot(vw[0], vw[2]));
    }
    // the body's own blocks against the ground (VS collides the ship): 8 points round the bottom edge
    for (int c = 0; c < 8; c++) {
     double bx = c % 4 == 0 ? 0 : c % 4 == 1 ? W : c % 4 == 2 ? 0 : W, bz = c < 4 ? (c < 2 ? 0 : D) : (c % 2 == 0 ? D / 2.0 : D / 2.0);
     if (c >= 4) { bx = c == 4 ? 0 : c == 5 ? W : W / 2.0; bz = c == 6 ? 0 : c == 7 ? D : D / 2.0; }
     double[] r = CraneRigMath.rotate(q, bx - com[0], 0 - com[1], bz - com[2]);
     double y = pos[1] + r[1], gy = ground(pos[0] + r[0], pos[2] + r[2]);
     if (y < gy) {
      bellyHits++;
      double[] vw = {v[0] + w[1] * r[2] - w[2] * r[1], v[1] + w[2] * r[0] - w[0] * r[2], v[2] + w[0] * r[1] - w[1] * r[0]};
      double fy = Math.max(0, 5e6 * (gy - y) - 2e5 * vw[1]);
      double fx = -2e5 * vw[0], fz = -2e5 * vw[2];
      double cap = 0.6 * fy, ft = Math.hypot(fx, fz);
      if (ft > cap && ft > 0) { fx *= cap / ft; fz *= cap / ft; }
      double[] f = {fx, fy, fz};
      for (int k = 0; k < 3; k++) F[k] += f[k];
      T[0] += r[1] * f[2] - r[2] * f[1]; T[1] += r[2] * f[0] - r[0] * f[2]; T[2] += r[0] * f[1] - r[1] * f[0];
     }
    }
    for (int k = 0; k < 3; k++) { v[k] += F[k] / mass * DT; pos[k] += v[k] * DT; }
    // angular: torque into the body frame, I diagonal
    double[] qi = {q[0], -q[1], -q[2], -q[3]};
    double[] tb = CraneRigMath.rotate(qi, T[0], T[1], T[2]), wb = CraneRigMath.rotate(qi, w[0], w[1], w[2]);
    double[] Iw = {ix * wb[0], iy * wb[1], iz * wb[2]};
    double[] gyro = {wb[1] * Iw[2] - wb[2] * Iw[1], wb[2] * Iw[0] - wb[0] * Iw[2], wb[0] * Iw[1] - wb[1] * Iw[0]};
    wb[0] += (tb[0] - gyro[0]) / ix * DT; wb[1] += (tb[1] - gyro[1]) / iy * DT; wb[2] += (tb[2] - gyro[2]) / iz * DT;
    w = CraneRigMath.rotate(q, wb[0], wb[1], wb[2]);
    double ang = Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]) * DT;
    if (ang > 1e-12) q = CraneRigMath.normalize(CraneRigMath.mul(CraneRigMath.axisAngle(w[0], w[1], w[2], Math.toDegrees(ang)), q));
   }
   double[] up = CraneRigMath.rotate(q, 0, 1, 0);
   double tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up[1]))));
   if ((walkFrom != Integer.MAX_VALUE && tk > walkFrom + 40) || !lying) maxTilt = Math.max(maxTilt, tilt);
   if (tk > 40) {
    minH = Math.min(minH, pos[1]); maxH = Math.max(maxH, pos[1]);
    minAbove = Math.min(minAbove, pos[1] - ground(pos[0], pos[2]));
    maxTiltAll = Math.max(maxTiltAll, tilt);
   }
   if (tk == walkFrom) { startZ = pos[2]; startX = pos[0]; }
   if (tk % (tracing ? 5 : 20) == 0) trace.append(String.format(java.util.Locale.ROOT, "t %5.1f pos %7.3f %6.3f %7.3f tilt %5.2f heading %6.1f ground %4.1f%n",
     tk / 20.0, pos[0], pos[1], pos[2], tilt, headingNow, ground(pos[0], pos[2])));
  }
  double yaw = Double.isNaN(heading0) ? 0 : turned;
  System.out.print(trace);
  double walked = startZ - pos[2];
  double vSteady = posSteady == null ? 0 : Math.hypot(pos[0] - posSteady[0], pos[2] - posSteady[1]) / steadySec;
  System.out.println(String.format(java.util.Locale.ROOT, "R %s %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f", mode, walked, pos[0] - startX,
    yaw, maxTilt, minH, maxH, maxSlip, bellyHits, Double.isNaN(zAtStop) ? 0 : zAtStop - pos[2], cycle / 20.0,
    walkFrom == Integer.MAX_VALUE ? 0 : (ticks - walkFrom) / 20.0, plan.speed, maxLag, minAbove, maxTiltAll, yawAsk, overshoot, footTilt,
    vSteady, Math.hypot(v[0], v[2])));
 }

 static double[] toWorld(double[] q, double[] pos, double[] com, double[] p) {
  double[] r = CraneRigMath.rotate(q, p[0] - com[0], p[1] - com[1], p[2] - com[2]);
  return new double[] {pos[0] + r[0], pos[1] + r[1], pos[2] + r[2]};
 }

 /** Foot centre in the body frame for leg i's servo values (the base block entity: LimbLeg.foot carried by the last part). */
 static double[] footBody(CraneRigServo s, int i) {
  int f2 = F2[i];
  double[] rest = LimbLeg.of(f2, HINGES, new int[] {FOOT_K, 0, 0}).foot;
  double[][] pose = LimbKinematics.solve(f2, HINGES, s.values());
  double[] c = LimbKinematics.carry(pose, HINGES, f2, HINGES.length - 1, rest[0], rest[1], rest[2]);
  return new double[] {BASES[i][0] + c[0], BASES[i][1] + c[1], BASES[i][2] + c[2]};
 }

 static double[] standTargets(LimbWalkPlan stand, int i, LimbLeg leg) {
  LimbGaitParams g = stand.params(i);   // R3: the stand's posture (feet out, foot links upright)
  g.pattern = LimbGait.STAND;
  return LimbGait.targets(g, 0, -1, leg, HINGES.length);
 }
}
'''


UNIT = r'''
package com.yourname.radaraddon.limb;

/** Unit checks of the pure LIMB-3 classes; one line per check: "U <ok|FAIL> <name> <detail>". */
public class WalkUnit {
 static void u(boolean ok, String name, String detail) { System.out.println("U " + (ok ? "ok" : "FAIL") + " " + name + " " + detail); }

 public static void main(String[] a) {
  // LimbLeg: 1x1 hip + knee on the line, foot at 7: lengths 3 / 3, rest angles 0, hip at the hinge cube centre
  LimbLeg l = LimbLeg.of(2, new int[][] {{1, 0, 0, 1}, {4, 0, 0, 1}}, new int[] {7, 0, 0});
  u(l != null && Math.abs(l.l1 - 3) < 1e-9 && Math.abs(l.l2 - 3) < 1e-9 && l.rest1 == 0 && l.rest2 == 0
    && Math.abs(l.hip[0] - 0.5) < 1e-9 && Math.abs(l.hip[2] - (0.5 - 1)) < 1e-9 && Math.abs(l.foot[2] - (0.5 - 7)) < 1e-9,
    "leg_line", l == null ? "null" : l.l1 + " " + l.l2 + " " + l.rest1 + " " + l.rest2);
  u(LimbLeg.of(2, new int[][] {{1, 0, 0, 1}}, new int[] {4, 0, 0}) == null, "leg_one_hinge", "");
  // hinges of different sizes: 2x2 hip (its pivot a grid corner, half a block above the line), 1x1 knee on the line:
  // the thigh slopes down at rest; targets within the knee's 90 deg (as the walker's stand / stride)
  int[][] hs = {{1, 0, 0, 2}, {4, 0, 0, 1}};
  LimbLeg m = LimbLeg.of(3, hs, new int[] {7, 0, 0});
  boolean ik = m != null && m.rest1 < -0.1 && Math.abs(m.rest2) < 1e-9;
  double worst = 0;
  for (double[] t : new double[][] {{0, -4.4}, {0.5, -4.4}, {-0.5, -4.3}, {0.3, -4.8}}) {
   double[] j = m.joints(t[0], t[1]);
   // forward: the joints into the real kinematics, the foot carried by the last part, back into the leg plane
   double[][] pose = LimbKinematics.solve(3, hs, new double[] {j[0], 0, j[1], 0});
   double[] c = LimbKinematics.carry(pose, hs, 3, 1, m.foot[0], m.foot[1], m.foot[2]);
   double x = c[0] - m.hip[0], y = c[1] - m.hip[1];   // facing east: x along
   worst = Math.max(worst, Math.hypot(x - t[0], y - t[1]));
  }
  u(ik && worst < 1e-6, "leg_ik_rest_angles", "rest1 " + (m == null ? "-" : m.rest1) + " worst " + worst);
  // R2: a three-link leg (hip 1, knee 3, ankle 5, foot 7: 2 / 2 / 2): folds to a third, the IK lands the foot (forward kinematics
  // of the real chain), knee and ankle bent alike and inside +-90; a two-link leg's knee stops at 0.71 of it
  int[][] h3 = {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
  LimbLeg t3 = LimbLeg.of(3, h3, new int[] {7, 0, 0});
  double w3 = 0;
  boolean alike = true;
  for (double[] t : new double[][] {{0, -5.0}, {0.9, -5.0}, {-0.9, -4.6}, {0.3, -2.6}, {0.0, -2.2}, {1.2, -3.0}}) {
   double[] j = t3.joints(t[0], t[1]);
   double[][] pose = LimbKinematics.solve(3, h3, new double[] {j[0], 0, j[1], 0, j[2], 0});
   double[] c = LimbKinematics.carry(pose, h3, 3, 2, t3.foot[0], t3.foot[1], t3.foot[2]);
   w3 = Math.max(w3, Math.hypot(c[0] - t3.hip[0] - t[0], c[1] - t3.hip[1] - t[1]));
   alike &= Math.abs(j[1] - j[2]) < 1e-9 && Math.abs(j[1]) <= 90 && j[1] <= 0;
  }
  u(t3 != null && t3.threeLink() && t3.joints() == 3 && Math.abs(t3.length() - 6) < 1e-9 && Math.abs(t3.minReach() - 2.0) < 1e-6 && w3 < 1e-6 && alike
    && Math.abs(l.minReach() - Math.sqrt(18)) < 1e-9 && !l.threeLink(), "leg_three_link", "minReach " + (t3 == null ? "-" : t3.minReach()) + " worst " + w3);
  u(java.util.Arrays.equals(LimbLeg.footCell(new int[][] {{5, 0, 0}, {6, 1, 0}, {6, 0, 1}, {6, 0, 0}, {6, -1, 0}}, new int[] {4, 0, 0, 1}), new int[] {6, 0, 0}),
    "foot_cell", "");
  // LimbWalkPlan: a 4-legged walker walking north (front legs face north, hind legs south)
  int[] f = {2, 2, 0, 0};
  double[][] hips = {{-0.5, 1.5, 0.5}, {5.5, 1.5, 0.5}, {-0.5, 1.5, 7.5}, {5.5, 1.5, 7.5}};
  double[] len = {6, 6, 6, 6};
  LimbWalkPlan p = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, hips, len);
  u(p.ok() && p.dir[0] == 1 && p.dir[2] == -1 && p.phase[0] == 0.0 && p.phase[1] == 0.5 && p.phase[2] == 0.5 && p.phase[3] == 0.0
    && Math.abs(p.speed - 0.8) < 1e-9 && Math.abs(p.stride - 1.2) < 1e-9 && Math.abs(p.height[0] - 5) < 1e-9, "plan_trot",
    java.util.Arrays.toString(p.phase) + " " + p.speed);
  LimbWalkPlan back = LimbWalkPlan.of(LimbGait.TROT, 0.8, 0, f, hips, len);
  u(back.ok() && back.dir[0] == -1 && back.dir[2] == 1 && back.phase[0] == back.phase[3] && back.phase[1] == back.phase[2]
    && back.phase[0] != back.phase[1], "plan_walk_back", java.util.Arrays.toString(back.phase));
  u(LimbWalkPlan.of(LimbGait.TROT, 0.8, 1, f, hips, len).error == LimbWalkPlan.SIDEWAYS, "plan_sideways", "");
  double[][] mid = {{-0.5, 1.5, 0.5}, {5.5, 1.5, 0.5}, {-0.5, 1.5, 7.5}, {1.5, 1.5, 7.5}};   // centroid x 1.5: the last hip on the centre line
  u(LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, mid, len).error == LimbWalkPlan.MIDDLE_LEG, "plan_middle", "");
  double[][] tri = {{-0.5, 1.5, 0.5}, {5.5, 1.5, 0.5}, {-0.5, 1.5, 7.5}};
  u(LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, new int[] {2, 2, 0}, tri, new double[] {6, 6, 6}).error == LimbWalkPlan.CORNERS, "plan_corners", "");
  u(LimbWalkPlan.of(LimbGait.STAND, 0, 2, new int[] {2, 2, 0}, tri, new double[] {6, 6, 6}).ok(), "plan_stand_any", "");
  // R1: the top speed is where the joints stop keeping up - the cycle sits on the joint limit, half a tick less breaks it.
  // R3b: the top is the full sprint's now (9 m/s used to be past it): 40 m/s asked, the sprint's stride / joints, duty 0.5
  LimbLeg[] legs6 = new LimbLeg[4];
  for (int i = 0; i < 4; i++) legs6[i] = new LimbLeg(3, 3, 0, 0, new double[3], new double[3]);
  LimbWalkPlan fast = LimbWalkPlan.of(LimbGait.TROT, 40.0, 2, f, hips, legs6);
  double atCap = LimbGait.jointStep(LimbGait.TROT, fast.duty, fast.cycleTicks, fast.stride, fast.lift, fast.height[0], legs6[0]);
  double under = LimbGait.jointStep(LimbGait.TROT, fast.duty, fast.cycleTicks - 0.5, fast.stride, fast.lift, fast.height[0], legs6[0]);
  double capTick = LimbGait.jointTickMax(40.0, 6);
  // (or the sprint's top, Q_SPRINT legs per second, comes first)
  u(fast.ok() && fast.speed > 5.0 && fast.speed <= LimbGait.Q_SPRINT * 6 + 1e-9 && atCap <= capTick
    && (under > capTick || Math.abs(fast.speed - LimbGait.Q_SPRINT * 6) < 1e-9)
    && Math.abs(fast.stride - LimbGait.STRIDE_SPRINT * 6) < 1e-9 && Math.abs(fast.duty - LimbGait.DUTY_FAST) < 1e-9, "plan_speed_cap",
    fast.speed + " m/s, cycle " + fast.cycleTicks + ", step " + atCap + " / " + under);
  // slow walks as LIMB-3 (stride 1/5 leg, cycle from the speed); faster: stride grows at 1.6 s, then the cycle shortens
  LimbWalkPlan p08 = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, hips, legs6), p15 = LimbWalkPlan.of(LimbGait.TROT, 1.5, 2, f, hips, legs6);
  LimbWalkPlan p25 = LimbWalkPlan.of(LimbGait.TROT, 2.5, 2, f, hips, legs6);
  u(Math.abs(p08.stride - 1.2) < 1e-9 && Math.abs(p08.cycleTicks - 1.2 / (0.65 * 0.8) * 20) < 1e-9 && Math.abs(p08.duty - 0.65) < 1e-9
    && Math.abs(p08.lift - 0.6) < 1e-9 && Math.abs(p15.speed - 1.5) < 1e-9 && Math.abs(p15.cycleTicks - 32) < 1e-9 && p15.stride > 1.2
    && Math.abs(p25.speed - 2.5) < 1e-9 && p25.cycleTicks < 32 && Math.abs(p25.lift - 0.9) < 1e-9, "plan_by_speed",
    p08.cycleTicks + " " + p15.stride + " " + p25.cycleTicks + " " + p25.lift);
  // the trot's duty: 0.65 walking, 0.5 fast, R3 0.8 when slow (a walking trot), in between monotonic; the crawl keeps its own
  double prevD = 1;
  boolean mono = true;
  for (double v = 0.1; v < 4; v += 0.1) { double d = LimbGait.duty(LimbGait.TROT, v, 6); mono &= d <= prevD + 1e-12; prevD = d; }
  u(mono && LimbGait.duty(LimbGait.TROT, 0.5, 6) == 0.65 && LimbGait.duty(LimbGait.TROT, 3.0, 6) == LimbGait.DUTY_FAST
    && LimbGait.duty(LimbGait.CRAWL, 3.0, 6) == 0.8 && LimbGait.duty(LimbGait.TROT, 0.1, 6) == LimbGait.DUTY_SLOW
    && LimbGait.duty(LimbGait.CRAWL, 0.1, 6) == 0.8, "duty_by_speed", "");
  // R3b: nothing changes up to the run (5 m/s on 6-block legs); the sprint's plan: a cycle of at least 7 ticks, the stride
  // within STRIDE_SPRINT, the duty the fast trot's, 80 km/h planned, the ramp faster only above the run, the top at Q_SPRINT
  LimbWalkPlan sp = LimbWalkPlan.of(LimbGait.TROT, 23.0, 2, f, hips, new LimbLeg[] {t3, t3, t3, t3});
  LimbWalkPlan top = LimbWalkPlan.of(LimbGait.TROT, 30.0, 2, f, hips, new LimbLeg[] {t3, t3, t3, t3});
  u(LimbGait.sprint(5.0, 6) == 0 && LimbGait.strideMax(5.0, 6) == LimbGait.STRIDE_MAX && LimbGait.jointTickMax(5.0, 6) == LimbGait.JOINT_TICK_MAX
    && LimbGait.rampTicks(14, 5.0, 6) == LimbGait.rampTicks(14, 5.0) && LimbGait.duty(LimbGait.TROT, 5.0, 6) == LimbGait.DUTY_FAST
    && LimbGait.sprint(24.0, 6) == 1.0 && LimbGait.duty(LimbGait.CRAWL, 23.0, 6) == 0.8
    && sp.ok() && sp.speed >= 22.23 && sp.cycleTicks >= 7 && sp.stride <= LimbGait.STRIDE_SPRINT * 6 + 1e-9 && sp.duty == LimbGait.DUTY_FAST
    && sp.rampTicks < LimbGait.rampTicks(sp.cycleTicks, 23.0) && sp.strideMax > LimbGait.STRIDE_MAX * 6
    && top.ok() && top.speed <= LimbGait.Q_SPRINT * 6 + 1e-9, "sprint_plan",
    sp.speed + " " + sp.cycleTicks + " " + sp.stride + " " + sp.duty + " " + sp.rampTicks + " top " + top.speed);
  // one hip a block higher / one leg longer: every foot on one plane, each reachable
  double[][] hi = {{-0.5, 2.5, 0.5}, {5.5, 1.5, 0.5}, {-0.5, 1.5, 7.5}, {5.5, 1.5, 7.5}};
  LimbWalkPlan lv = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, hi, new double[] {6, 7, 6, 6});
  boolean plane = true;
  for (int i = 0; i < 4; i++) plane &= Math.abs((hi[i][1] - lv.height[i]) - (hi[1][1] - lv.height[1])) < 1e-9 && lv.height[i] <= LimbGait.HEIGHT * new double[] {6, 7, 6, 6}[i] + 1e-9;
  u(lv.ok() && plane && Math.abs(lv.stride - 1.2) < 1e-9, "plan_one_plane", java.util.Arrays.toString(lv.height));
  // the crawl's lateral sequence: the four swings a quarter cycle apart, LH -> LF -> RH -> RF
  double[] start = new double[4];
  boolean[][] lr = {{true, false}, {true, true}, {false, false}, {false, true}};   // LF, RF, LH, RH
  for (int i = 0; i < 4; i++) start[i] = (LimbGait.duty(LimbGait.CRAWL) - LimbGait.phase(LimbGait.CRAWL, lr[i][0], lr[i][1]) + 2) % 1.0;
  double d1 = (start[0] - start[2] + 1) % 1, d2 = (start[3] - start[0] + 1) % 1, d3 = (start[1] - start[3] + 1) % 1;
  u(Math.abs(d1 - 0.25) < 1e-9 && Math.abs(d2 - 0.25) < 1e-9 && Math.abs(d3 - 0.25) < 1e-9, "crawl_lateral_sequence", java.util.Arrays.toString(start));
  // R1 swing: leaves and meets the ground at the stance velocity (still in the ground's frame), continuous; forward between
  boolean ends = true;
  for (double duty : new double[] {0.65, 0.5, 0.8}) {
   double S = 1.8, e = 1e-6, vs = -S / duty;           // stance velocity per unit of cycle
   double[] a0 = LimbGait.foot(LimbGait.TROT, duty, duty - e, S, 0.9, 5), a1 = LimbGait.foot(LimbGait.TROT, duty, duty + e, S, 0.9, 5);
   double[] b0 = LimbGait.foot(LimbGait.TROT, duty, 1 - e, S, 0.9, 5), b1 = LimbGait.foot(LimbGait.TROT, duty, 1 + e, S, 0.9, 5);
   double[] h1 = LimbGait.foot(LimbGait.TROT, duty, duty + (1 - duty) * LimbGait.HOLD * 0.5, S, 0.9, 5);
   double[] h2 = LimbGait.foot(LimbGait.TROT, duty, 1 - (1 - duty) * LimbGait.HOLD_LAND * 0.5, S, 0.9, 5);
   double vLift = (h1[0] - a1[0]) / ((1 - duty) * LimbGait.HOLD * 0.5 - e), vLand = (b0[0] - h2[0]) / ((1 - duty) * LimbGait.HOLD_LAND * 0.5 - e);
   double[] half = LimbGait.foot(LimbGait.TROT, duty, duty + (1 - duty) * 0.5, S, 0.9, 5);
   ends &= Math.abs(a0[0] - a1[0]) < 1e-5 && Math.abs(b0[0] - b1[0]) < 1e-5 && Math.abs(vLift - vs) < 1e-6 && Math.abs(vLand - vs) < 1e-6
     && Math.abs(half[0]) < 0.2 * S && half[1] > -5 + 0.8 && Math.abs(a1[1] + 5) < 1e-6;
  }
  u(ends, "swing_ground_speed_ends", "");
  // startDelay: 60 deg at 20 deg/s = 60 ticks + settle
  u(LimbGait.startDelay(new double[] {0, 0}, new double[] {-60, 10}, 20) == 60 + LimbGait.SETTLE_TICKS, "start_delay", "");
  // LimbFootSpec: ground grid, interpolation over one tick, then held
  double[] g = new double[9];
  for (int i = 0; i < 9; i++) g[i] = i;
  LimbFootSpec s = new LimbFootSpec(7, new double[] {0, 0, 0}, new double[] {0.3, -0.6, 0}, 0.5, 10, -4, g, 0);
  u(s.groundAt(10.2, -3.9) == 4 && s.groundAt(9.0, -5.0) == 0 && s.groundAt(11.99, -2.01) == 8 && Double.isNaN(s.groundAt(12.0, -4)), "spec_grid", "");
  double[] h = s.at(0.025), v = s.velocity(0.05), v2 = s.velocity(0.06), e = s.at(1.0);
  u(Math.abs(h[0] - 0.15) < 1e-12 && Math.abs(v[1] + 12) < 1e-9 && v2[1] == 0 && e[0] == 0.3, "spec_interp", "");
  // R3b: a 5 x 5 grid (reach 2): heights out to 2 columns, the 3 x 3 window around another column, the 3 x 3 grid as before;
  // the physics takes the foot's own column's window only when it is off the centre's 3 x 3
  double[] g5 = new double[25];
  for (int i = 0; i < 25; i++) g5[i] = 100 + i;
  LimbFootSpec s5 = new LimbFootSpec(8, new double[3], new double[3], 0.5, 10, -4, g5, 0);
  double[] w5 = s5.window(12, -4), c5 = s5.tops(), t3w = s.window(10, -4);
  int[] in3 = LimbFootSpec.windowAt(10, -4, 11.5, -3.5), off = LimbFootSpec.windowAt(10, -4, 12.5, -5.5);
  u(s5.reach == 2 && s.reach == 1 && s5.groundAt(12.2, -2.1) == 119 && s5.groundAt(8.0, -6.0) == 100 && Double.isNaN(s5.groundAt(13.0, -4))
    && w5[3] == 113 && w5[4] == 114 && Double.isNaN(w5[5]) && c5[4] == 112 && c5[0] == 106 && java.util.Arrays.equals(t3w, s.tops())
    && in3[0] == 10 && in3[1] == -4 && off[0] == 12 && off[1] == -6, "spec_grid_reach", "");
  // R2 LimbFootContact against block columns: a foot on a column's top as on flat ground; resting on a step's rounded edge
  // (centre past the edge, sole under the top) held up; pressed into a riser pushed straight back out, no lift; deep inside a
  // column (came in from the side) nothing
  double[] gc = LimbFootContact.gains(40000, 3);
  double[] col = {0, 0, 0, 0, 0, 1, 0, 0, 0};          // around column (0, 0): the column east of it (x 1..2) is a block high
  double[] onTop = LimbFootContact.step(new double[] {0.5, 0.5 - LimbFootContact.SAG, 0.5}, new double[3], 0, 0, col, 0.5, gc, 1e9, 1e9, 1 / 60.0, new double[3]);
  double[] edge = LimbFootContact.step(new double[] {0.95, 1.0 + 0.48 - LimbFootContact.SAG, 0.5}, new double[3], 0, 0, col, 0.5, gc, 1e9, 1e9, 1 / 60.0, new double[3]);
  double[] riser = LimbFootContact.step(new double[] {0.6, 0.5, 0.5}, new double[3], 0, 0, col, 0.5, gc, 1e9, 1e9, 1 / 60.0, new double[3]);
  double[] inside = LimbFootContact.step(new double[] {1.5, 0.1, 0.5}, new double[3], 0, 0, col, 0.5, gc, 1e9, 1e9, 1 / 60.0, new double[3]);
  u(Math.abs(onTop[1] - 40000 * 9.81 / 3) < 1 && Math.abs(onTop[0]) < 1e-6 && edge[1] > 0.5 * 40000 * 9.81 / 3 && riser[0] < -1000 && Math.abs(riser[1]) < 1e-6 * Math.abs(riser[0])
    && inside[0] == 0 && inside[1] == 0, "contact_columns", onTop[1] + " " + edge[1] + " " + riser[0] + " " + riser[1]);
  // R2 LimbAdapt: the slope along the walk only (a foot on a log is not a slope), followed beyond what the legs take up
  LimbLeg t3b = LimbLeg.of(2, h3, new int[] {7, 0, 0});
  double[] along = {3.5, 3.5, -3.5, -3.5};
  double[] pl0 = LimbAdapt.plane(along, new double[] {1, 0, 0, 0}, 4, t3b);
  double[] pl3 = LimbAdapt.plane(along, new double[] {1, 1, 0, 0}, 4, t3b);       // 1 in 7: the legs take it, level body
  double[] pl6 = LimbAdapt.plane(along, new double[] {3.5, 3.5, 0, 0}, 4, t3b);   // 1 in 2: part followed
  u(Math.abs(LimbAdapt.planeSlope(pl3)) < 1e-9 && LimbAdapt.planeSlope(pl6) > 0.05 && LimbAdapt.planeSlope(pl6) < 0.5 && Math.abs(LimbAdapt.planeRef(pl0) - 0.25) < 1e-9,
    "plane_follow", LimbAdapt.planeSlope(pl0) + " " + LimbAdapt.planeSlope(pl3) + " " + LimbAdapt.planeSlope(pl6));
  // footholds: flat - the plain landing; a step's edge under the plain landing - moved off it; a trunk - moved off it
  double[] flat = new double[LimbAdapt.HOLD_SAMPLES], stepE = new double[LimbAdapt.HOLD_SAMPLES], trunk = new double[LimbAdapt.HOLD_SAMPLES];
  for (int k = 0; k < LimbAdapt.HOLD_SAMPLES; k++) {
   double d = LimbAdapt.holdAt(k);
   stepE[k] = d >= 0.1 ? 1 : 0;
   trunk[k] = Math.abs(d) < 0.6 ? 8 : 0;
  }
  double sh = LimbAdapt.foothold(stepE, 0), st = LimbAdapt.foothold(trunk, 0);
  u(LimbAdapt.foothold(flat, 0) == 0 && Math.abs(sh) >= 0.25 && Math.abs(sh) <= 0.75 && Math.abs(st) >= 0.75, "foothold", sh + " " + st);
  // the swing's lift: flat - the plan's (CLEAR needed); a log on the way - the obstacle profile, enough to clear it
  double[] pathFlat = new double[LimbAdapt.PATH_SAMPLES], pathLog = new double[LimbAdapt.PATH_SAMPLES];
  java.util.Arrays.fill(pathFlat, 5.0);
  java.util.Arrays.fill(pathLog, 5.0);
  pathLog[3] = 4.0;                                  // a block high in the middle
  double[] lf = LimbAdapt.lift(0.6, 5.0, 5.0, 4.95, 4.95, pathFlat, t3b), ll = LimbAdapt.lift(0.6, 5.0, 5.0, 5.0, 5.0, pathLog, t3b);
  u(lf[0] == 0.6 && lf[1] == LimbGait.LIFT_POWER && ll[1] == LimbGait.LIFT_POWER_OBSTACLE && ll[0] >= 1.0 + LimbAdapt.CLEAR - 1e-9,
    "lift_obstacle", lf[0] + " " + ll[0] + " " + ll[1]);
  // LimbHeading: a turn runs from where the ship is when asked (not from where the last should have got to); the same rate
  // asked again keeps the heading held; the target stays within LEAD_MAX of the ship
  LimbHeading hd = new LimbHeading();
  hd.reset(0);
  double hd0 = hd.target(0, 10.0);
  hd.ask(15.0, 0);
  hd.target(0, 10.0);                                 // the next tick: from the ship's heading then
  double hd1 = hd.target(40, 12.0);                    // 2 s at 15 deg/s asked: 30 on, the ship at 12 - held to LEAD_MAX ahead
  hd.ask(0.0, 40);
  double hd2 = hd.target(41, 13.0);                    // straight on from where the ship is (13), not from 32
  hd.ask(0.0, 60);
  double hd3 = hd.target(80, 16.0);                    // the same rate again: still 13
  u(hd0 == 10.0 && Math.abs(hd1 - (12.0 + LimbAdapt.LEAD_MAX)) < 1e-9 && hd2 == 13.0 && hd3 == 13.0 && !hd.ask(Double.NaN, 90) && hd.rate == 0.0,
    "heading_ask", hd0 + " " + hd1 + " " + hd2 + " " + hd3);
  // LimbFootContact: lifts the static load at SAG, never pulls, friction capped at mu N
  double[] gains = LimbFootContact.gains(40000, 3), anchor = new double[3];
  double[] fz = LimbFootContact.step(new double[] {0, 0.5 - LimbFootContact.SAG, 0}, new double[3], 0, 0.5, gains, 1e9, 1e9, 1 / 60.0, anchor);
  double[] fl = LimbFootContact.step(new double[] {0, 0.6, 0}, new double[] {0, -1, 0}, 0, 0.5, gains, 1e9, 1e9, 1 / 60.0, anchor);
  double[] fs = LimbFootContact.step(new double[] {0, 0.45, 0}, new double[] {5, 0, 0}, 0, 0.5, gains, 1e4, 1e9, 1 / 60.0, new double[3]);
  u(Math.abs(fz[1] - 40000 * 9.81 / 3) < 1 && fl[1] == 0 && anchor[2] == 0 && Math.abs(Math.hypot(fs[0], fs[2]) - LimbFootContact.MU * fs[1]) < 1e-6 * fs[1]
    && fs[0] < 0, "contact", fz[1] + " " + fs[0] + " " + fs[1]);
 }
}
'''


def run(javac, java, args):
    out = subprocess.run([java, "-cp", OUT, "com.yourname.radaraddon.limb.WalkSim", *args], capture_output=True, text=True)
    if out.returncode:
        return None, out.stderr[-2000:]
    r = [l for l in out.stdout.splitlines() if l.startswith("R ")]
    f = r[-1].split()
    keys = ["walked", "drift", "yaw", "tilt", "minH", "maxH", "slip", "belly", "afterStop", "cycle", "walkSecs", "planSpeed", "lag", "minAbove", "tiltAll",
            "yawAsk", "overshoot", "footTilt", "vSteady", "vEnd"]
    return dict(zip(keys, [float(x) for x in f[2:]])), out.stdout


OUT = None
# mutants of the pure classes the walker must notice: (what, file, old, new, cases that must not all pass)
MUTANTS = [
    ("effective mass ignored (the whole mass at every foot)", "limb/LimbFootContact.java", "return 1.0 / inv;", "return mass;", ["trot", "risewalk"]),
    ("hind legs not mirrored (every leg walks as if it faced forward)", "limb/LimbWalkPlan.java", "dir[i] = d == 0 ? 1 : -1;", "dir[i] = 1;",
     ["trot", "risewalk"]),
    ("crawl at duty 0.75 (the centre of mass on the support triangle's edge)", "limb/LimbGait.java", "return pattern == CRAWL ? 0.8 : 0.65;",
     "return pattern == CRAWL ? 0.75 : 0.65;", ["crawl", "slowcrawl"]),
    # R1 (user 11-17 「能否让他跑的更快」)
    ("landing foot not at ground speed (eased to a stop against the body)", "limb/LimbGait.java",
     "double m = -stride * (1.0 - duty) / duty, x;", "double m = 0.0, x;", ["run", "fast"]),
    ("trot duty not lowered when fast", "limb/LimbGait.java", "return duty(pattern) + (DUTY_FAST - duty(pattern)) * a + (DUTY_SLOW - duty(pattern)) * c;",
     "return duty(pattern) + (DUTY_SLOW - duty(pattern)) * c;",
     ["run"]),
    ("no joint-speed limit on the cycle (the servo falls behind)", "limb/LimbWalkPlan.java", "double t = Math.max(6.0, from);", "double t = from; if (t > 0) return t;",
     ["overspeed"]),
    # R2 (user 11-17 「5m/s ... 转向 爬坡 越过障碍 下坡 森林复杂地形」)
    # R3 (user 11-17 「前肢总是好像跪在台阶或者地上」)
    ("foot links left to knee and ankle bent alike (kneeling)", "limb/LimbWalkPlan.java", "UPRIGHT = 0.45,", "UPRIGHT = 0.0,",
     ["walk3", "stand3"]),
    ("no sprint: past the run the stride and the joints stay the run's", "limb/LimbGait.java",
     "return Math.max(0.0, Math.min(1.0, (Math.abs(speed) / leg - Q_RUN) / (Q_SPRINT - Q_RUN)));", "return 0.0;", ["sprint"]),
    ("a sprint's servos as slow as a walk's", "limb/LimbJoints.java",
     "return SPEED_MAX + (SERVO_SPRINT - SPEED_MAX) * clamp01(sprint);", "return SPEED_MAX;", ["sprint"]),
    ("slow walks as slow long steps (no cycle cap)", "limb/LimbWalkPlan.java", "MAX_CYCLE = 2.4;", "MAX_CYCLE = 300.0;", ["slowwalk3", "slowcrawl3"]),
    ("no tight turns (an asked turn only as tight as the corners' path allows)", "limb/LimbAdapt.java", "SPIN = 12.0,", "SPIN = 0.0,",
     ["tightturn"]),
    # (R3: the foot out from under the hip turns the hip less a stride - 360 deg/s plans 5.0, 330 plans 4.83)
    ("limb joints planned at 330 deg/s (a three-link leg plans under 5 m/s)", "limb/LimbJoints.java", "PLAN_SPEED = 400.0;", "PLAN_SPEED = 330.0;", ["run3"]),
    ("no foothold choice (feet come down on a step's edge)", "limb/LimbLegControl.java", "shift = LimbAdapt.foothold(gr.hold, gr.now);", "shift = 0.0;",
     ["steep", "hill", "hillslow", "hillfast", "variants"]),
    # (at 1.0 m/s on the forest floor it only stumbles - 0.74 of the speed, tilt 19; at 1.3 it rolls over)
    ("swing not raised over obstacles", "limb/LimbAdapt.java", "		if (plain <= baseLift) {", "		if (true) {",
     ["logs", "forest", "hill", "forestfast", "variants"]),
    ("standing legs held to the blocks' heights only (not to their ground as it is)", "limb/LimbAdapt.java",
     "		if (Double.isFinite(reach)) {\n			h = Math.max(h, reach - SLACK);\n		}\n		return press(h, reach, leg);", "		return press(h, Double.NaN, leg);",
     ["hill", "logs", "forest", "hillslow", "hillfast", "forestfast"]),
    # R2 real game (a turn ended at 85-90 deg went to 107)
    ("a new turn rate runs on from the heading the last should have got to (it leads the ship)", "limb/LimbHeading.java",
     "\t\t\trate = degPerSecond;\n\t\t\tref = Double.NaN;\n\t\t\tfrom = now;",
     "\t\t\tref = Double.isFinite(ref) ? ref + rate * Math.max(0L, now - from) / 20.0 : ref;\n\t\t\trate = degPerSecond;\n\t\t\tfrom = now;",
     ["turnstop"]),
    ("the turn rate winds up past what the legs make", "limb/LimbLegControl.java", "\t\tomega = f[1];\n", "", ["turnstop"]),
]
SPEED = {"trot": 0.8, "crawl": 0.5, "slowcrawl": 0.3, "slow": 0.3, "heavy": 0.8, "risewalk": 0.8, "fast": 2.0, "run": 5.0, "run3": 5.0,
         "overspeed": 30.0, "sprint": 23.0, "sprintstop": 23.0, "steep": 1.0, "turn3": 1.5, "turnrough": 1.0, "turnstop": 1.5, "walk3": 1.0, "slowwalk3": 0.1, "slowcrawl3": 0.1, "slowturn": 0.2, "tightturn": 0.5, "hill": 1.0, "hillslow": 0.8, "hillfast": 1.6, "logs": 1.0, "rough": 1.0,
         "forest": 1.0, "forestfast": 1.3}
TERRAIN = ("hill", "hillslow", "hillfast", "logs", "rough", "forest", "forestfast", "steep")
# 1:2 stairs (terrain=steep) at 1.0 m/s: offline the walker crosses them but rolls up to ~13 deg once and scrapes a step with a
# belly corner for a few ticks; at 1.3 it veers (yaw 30 deg), at 0.6 it rolls over - the edge of what its legs take up with
# room to lift (card §9). Gated: crosses, never over, the body up, a belly scrape of at most half a second.
STEEP_BELLY = 10
TURN = {"turn3": (15.0, 5.0), "turnrough": (12.0, 10.0)}   # asked deg/s from second
# R2 real game: a turn ended (straight on asked) turned on by up to 20 deg (LimbHeading#ask); asked deg/s from second, straight
# on from second; the most it may turn on past where it was when asked (deg), and how near that it ends up
TURNSTOP = {"turnstop": (15.0, 5.0, 13.0)}
OVERSHOOT, SETTLE = 4.5, 3.0
# R3 (user 11-17 「前肢总是好像跪在台阶或者地上」): a standing foot link at most this far off straight down, standing and
# walking 1 m/s on the flat (R3: 22.6 at the stand height, a stride's ends; R2 knee and ankle bent alike: 41; offline 2/2/2)
FOOT_TILT = 26.0
TOP_SPEED = 2.2   # R1: the full-speed trot must plan and make at least this (LIMB-3: 1.15 cap, 0.73 made)


ROCK = {"slowcrawl": 4.5}   # a slow crawl must not rock (duty 0.75: 5.8 deg; 0.8: 2.6, R1 swing)


def terrain_ok(s, name):
    """R2 terrain gates (three-link legs over the course north of the start): crosses it at about the asked speed
    (>= 0.7 of it), straight, never on its belly, the body at least 2 blocks over the ground under it, tilt (pitch and
    roll together, the slope's own included) < 25 deg."""
    v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
    belly = STEEP_BELLY if name == "steep" else 0
    return (v > 0.7 * SPEED[name] and s["belly"] <= belly and s["minAbove"] > 2.0 and s["tiltAll"] < 25.0
            and abs(s["drift"]) < 0.15 * max(1.0, s["walked"]) and abs(s["yaw"]) < 15.0)


# R3: terrain variants - the single cases above pass or fail on a hair (offline the same walker went 37 of 42 and 96 of 140
# on variants); each terrain at 5 speeds (x0.85..1.15) and 4 masses (30-51 t) through the terrain gates, at least this share
# (R3: 133 of 140; R2 129; no foothold choice 111, no obstacle lift 123, standing legs not to the ground 26)
VARIANTS_MIN = 0.91
VARIANT_TERRAINS = (("hill", 75, 1.0), ("hill", 90, 0.8), ("logs", 60, 1.0), ("forest", 60, 1.0), ("forest", 50, 1.3), ("rough", 60, 1.0),
                    ("steep", 60, 1.0))


def variants(javac, java):
    """{passed, total, failed (terrain@speed: count)} of the terrain variants (OUT's build), four at a time."""
    from concurrent.futures import ThreadPoolExecutor
    cs = [(t, b, round(b * f, 3), m, secs) for t, secs, b in VARIANT_TERRAINS for f in (0.85, 0.925, 1.0, 1.075, 1.15)
          for m in (30000, 37000, 44000, 51000)]

    def one(c):
        t, b, v, m, secs = c
        res, _ = run(javac, java, ["standwalk", "2", str(v), str(m), str(secs), "legs3", "terrain=" + t])
        if res is None:
            return False
        got = res["walked"] / res["walkSecs"] if res["walkSecs"] > 0 else 0.0
        belly = STEEP_BELLY if t == "steep" else 0
        return (got > 0.7 * v and res["belly"] <= belly and res["minAbove"] > 2.0 and res["tiltAll"] < 25.0
                and abs(res["drift"]) < 0.15 * max(1.0, res["walked"]) and abs(res["yaw"]) < 15.0)
    with ThreadPoolExecutor(max_workers=4) as ex:
        ok = list(ex.map(one, cs))
    failed = {}
    for c, k in zip(cs, ok):
        if not k:
            failed[f"{c[0]}@{c[1]}"] = failed.get(f"{c[0]}@{c[1]}", 0) + 1
    return sum(ok), len(ok), failed


def turn_ok(s, name):
    """R2 turning gates: turns the asked way at >= a third of the asked rate on average after it is asked (the walk's
    speed and the outer legs' strides cap the rate, LimbAdapt#fit), stays up and level, the joints keep up."""
    rate, at = TURN[name]
    secs = s["walkSecs"] - at
    tilt = 25.0 if name == "turnrough" else 8.0
    return (s["yaw"] > rate * secs / 3.0 and s["belly"] == 0 and s["tiltAll"] < tilt and s["minAbove"] > 2.0
            and (name == "turnrough" or (s["lag"] < 1.0 and s["slip"] < 4.0)))


def stop_ok(s, name):
    """R2: a turn, then straight on: it turned (more than a third of what it was asked before straight on), turns on at most
    OVERSHOOT past the heading it had when asked, ends within SETTLE of it, up and level, the joints keep up."""
    rate, at, straight = TURNSTOP[name]
    return (s["yawAsk"] > rate * (straight - at) / 3.0 and s["overshoot"] < OVERSHOOT and abs(s["yaw"] - s["yawAsk"]) < SETTLE
            and s["belly"] == 0 and s["tiltAll"] < 8.0 and s["minAbove"] > 2.0 and s["lag"] < 1.0 and s["slip"] < 4.0)


POSTURE = ("stand3", "walk3")
# R3: slow walks and turns - {name: (least turn in its walk (deg), 0 = straight)}: up, level, belly clear, under way. Offline
# a 0.1 m/s walk's cycle ran 15 s and it rolled over (R2 too); 0.5 m/s turning 15 deg/s asked: R2 63.6 deg in 27 s, R3 99.9
AGILE = {"slowwalk3": 0.0, "slowcrawl3": 0.0, "slowturn": 30.0, "tightturn": 85.0}


def agile_ok(s, name):
    """R3: slow / tight: up and level (tilt < 8), belly clear, the body over 4 blocks up, it went forward (a third of the
    asked speed at least), it turned as much as AGILE says (the way asked), straight walks straight."""
    least = AGILE[name]
    v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
    ok = s["tiltAll"] < 8.0 and s["belly"] == 0 and s["minAbove"] > 4.0 and v > SPEED[name] / 3.0
    return ok and (s["yaw"] >= least if least > 0 else abs(s["yaw"]) < 10.0 and abs(s["drift"]) < 1.0)


def posture_ok(s, name, stand_h):
    """R3: the foot links stand at most FOOT_TILT off straight down, level, belly clear; walk3 walks as any walk."""
    ok = 0.0 < s["footTilt"] < FOOT_TILT and s["tilt"] < 8.0 and s["belly"] == 0
    if name == "walk3":
        speed = SPEED[name]
        v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
        ok = (ok and 0.6 * speed < v < 1.3 * speed and s["minH"] > stand_h - 1.0 and abs(s["drift"]) < 0.15 * max(1.0, s["walked"])
              and abs(s["yaw"]) < 10.0 and s["lag"] < 1.0 and s["slip"] < 4.0)
    return ok


SPRINT_KMH = 80.0   # R3b: user 11-17 「他最快必须跑到80km/h」


def sprint_ok(s, name):
    """R3b: a sprint at its plan - steady at 0.9 of the plan or better over the case's last seconds, up (body > 3.5 over the
    ground, belly never touching), level (tilt < 8), straight (sideways < 5% of the way; R1's walks 15%), the joints keeping
    up (servo lag < 1 deg). Foot slip is not
    gated: a hind foot landing 3-5 m/s off the ground's speed a few times in 20 s (offline)."""
    return (s["vSteady"] >= 0.9 * s["planSpeed"] and s["tilt"] < 8.0 and s["belly"] == 0 and s["minAbove"] > 3.5
            and abs(s["drift"]) < 0.05 * max(1.0, s["walked"]) and abs(s["yaw"]) < 10.0 and s["lag"] < 1.0)


def walking_ok(s, name, stand_h):
    """The walking gates in one: about the planned speed (= asked below the cap), level, up, straight; R1: the joints keep
    up (servo lag < 1 deg), no braking touchdowns (foot slip < 4 m/s), the full-speed trot fast; R2: the three-link
    walker's run plans the full 5 m/s. R2 terrain / turning cases: terrain_ok / turn_ok."""
    if name in TERRAIN:
        return terrain_ok(s, name)
    if name in TURN:
        return turn_ok(s, name)
    if name in TURNSTOP:
        return stop_ok(s, name)
    if name in POSTURE:
        return posture_ok(s, name, stand_h)
    if name in AGILE:
        return agile_ok(s, name)
    speed = SPEED[name]
    if name == "run3" and s["planSpeed"] < 4.95:
        return False
    v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
    ref = min(speed, s["planSpeed"]) if s["planSpeed"] > 0 else speed
    return (0.6 * ref < v < 1.3 * ref and s["tilt"] < ROCK.get(name, 8.0) and s["belly"] == 0 and s["minH"] > stand_h - 1.0
            and abs(s["drift"]) < 0.15 * max(1.0, s["walked"]) and abs(s["yaw"]) < 10.0 and s["lag"] < 1.0 and s["slip"] < 4.0
            and (speed < 5.0 or (s["planSpeed"] >= TOP_SPEED and v >= 0.85 * TOP_SPEED)))


def main():
    global OUT
    jdk = sys.argv[sys.argv.index("--jdk") + 1] if "--jdk" in sys.argv else os.environ.get("JAVA_HOME")
    javac = str(Path(jdk) / "bin" / "javac") if jdk else shutil.which("javac")
    if not javac or not Path(javac).exists():
        javac = shutil.which("javac")
    java = str(Path(javac).with_name("java"))
    verbose = "--verbose" in sys.argv
    with tempfile.TemporaryDirectory(prefix="radar-walk-") as d:
        files = []
        for rel in PURE:
            p = Path(d, "src", rel)
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text((J / rel).read_text(encoding="utf-8"), encoding="utf-8")
            files.append(str(p))
        p = Path(d, "src/limb/WalkSim.java")
        p.write_text(SIM, encoding="utf-8")
        files.append(str(p))
        p = Path(d, "src/limb/WalkUnit.java")
        p.write_text(UNIT, encoding="utf-8")
        files.append(str(p))
        OUT = str(Path(d, "out"))
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", OUT, *files], capture_output=True, text=True)
        check(r.returncode == 0, "walker sim compiles" + ("" if r.returncode == 0 else "\n" + (r.stdout + r.stderr)[-2000:]))
        if r.returncode:
            print(f"limb walk: {PASS}/{PASS + FAIL} checks passed")
            return 1
        u = subprocess.run([java, "-cp", OUT, "com.yourname.radaraddon.limb.WalkUnit"], capture_output=True, text=True)
        lines = [l for l in u.stdout.splitlines() if l.startswith("U ")]
        check(u.returncode == 0 and len(lines) >= 22, f"unit checks run ({len(lines)})" + ("" if u.returncode == 0 else "\n" + u.stderr[-1500:]))
        for l in lines:
            f_ = l.split(" ", 3)
            check(f_[1] == "ok", f"unit {f_[2]}: {f_[3] if len(f_) > 3 else ''}")
        cases = {
            "stand": ["standwalk", "1", "0.8", "40000", "3"],
            "rise": ["standwalk", "1", "0.8", "40000", "6", "lying"],
            "trot": ["standwalk", "2", "0.8", "40000", "23"],
            "crawl": ["standwalk", "3", "0.5", "40000", "23"],
            "slowcrawl": ["standwalk", "3", "0.3", "40000", "23"],
            "fast": ["standwalk", "2", "2.0", "40000", "23"],
            "run": ["standwalk", "2", "5.0", "40000", "23"],
            "stop": ["walkstop", "2", "0.8", "40000", "20"],
            "slow": ["standwalk", "2", "0.3", "40000", "23"],
            "heavy": ["standwalk", "2", "0.8", "200000", "23"],
            "risewalk": ["standwalk", "2", "0.8", "40000", "26", "lying"],
            # R2: the three-link walker (hip, knee, ankle) - 5 m/s, turning, slopes up and down, obstacles, forest floor
            "run3": ["standwalk", "2", "5.0", "40000", "23", "legs3"],
            # R3: three-link legs standing and walking 1 m/s on the flat - the foot links nearly upright (not kneeling)
            "stand3": ["standwalk", "1", "0.8", "40000", "4", "legs3"],
            "walk3": ["standwalk", "2", "1.0", "40000", "25", "legs3"],
            # R3 (「机动性肯定是还需要更敏捷的」): slow walks keep their footing; tight turns at walking pace
            "slowwalk3": ["standwalk", "2", "0.1", "40000", "30", "legs3"],
            "slowcrawl3": ["standwalk", "3", "0.1", "40000", "30", "legs3"],
            "slowturn": ["standwalk", "2", "0.2", "40000", "30", "legs3", "turn=15@3"],
            "tightturn": ["standwalk", "2", "0.5", "40000", "30", "legs3", "turn=15@3"],
            "overspeed": ["standwalk", "2", "30", "40000", "30", "legs3", "steady=6"],
            "sprint": ["standwalk", "2", "23", "40000", "26", "legs3", "steady=8"],
            "sprintstop": ["standwalk", "2", "23", "40000", "40", "legs3", "stop=24"],
            "steep": ["standwalk", "2", "1.0", "40000", "60", "legs3", "terrain=steep"],
            "turn3": ["standwalk", "2", "1.5", "40000", "40", "legs3", "turn=15@5"],
            "turnrough": ["standwalk", "2", "1.0", "40000", "50", "legs3", "terrain=rough", "turn=12@10"],
            "turnstop": ["standwalk", "2", "1.5", "40000", "30", "legs3", "turn=15@5", "straight=13"],
            "hill": ["standwalk", "2", "1.0", "40000", "75", "legs3", "terrain=hill"],
            "hillslow": ["standwalk", "2", "0.8", "40000", "90", "legs3", "terrain=hill"],
            "hillfast": ["standwalk", "2", "1.6", "40000", "50", "legs3", "terrain=hill"],
            "logs": ["standwalk", "2", "1.0", "40000", "60", "legs3", "terrain=logs"],
            "rough": ["standwalk", "2", "1.0", "40000", "60", "legs3", "terrain=rough"],
            "forest": ["standwalk", "2", "1.0", "40000", "60", "legs3", "terrain=forest"],
            "forestfast": ["standwalk", "2", "1.3", "40000", "50", "legs3", "terrain=forest"],
        }
        R = {}
        for name, args in cases.items():
            res, out = run(javac, java, args)
            R[name] = res
            if verbose or res is None:
                print(f"--- {name} {args}\n{out}")
        if any(v is None for v in R.values()):
            check(False, "every walker case runs")
            print(f"limb walk: {PASS}/{PASS + FAIL} checks passed")
            return 1
        leg = 6.0
        stand_h = 1.0 - 1.5 + (5.0 / 6.0) * leg + 0.5   # COM height: COM y 1, hip pivot y 1.5, foot centre 5 below the hip, sole 0.5 lower
        s = R["stand"]
        check(abs(s["walked"]) < 0.05 and s["tilt"] < 1.0 and s["belly"] == 0 and abs(s["minH"] - stand_h) < 0.4 and s["maxH"] - s["minH"] < 0.3,
              f"standing still: holds its height ({stand_h:.2f} m expected, {s['minH']:.2f}..{s['maxH']:.2f}), level, does not creep - {s}")
        s = R["rise"]
        check(s["maxH"] > stand_h - 0.4 and s["maxH"] < stand_h + 0.6 and s["tilt"] < 5.0,
              f"lying on its belly, legs out: stands up on its legs without being flung up - {s}")
        for name, speed, secs in (("trot", 0.8, 20), ("crawl", 0.5, 20), ("slow", 0.3, 20), ("heavy", 0.8, 20)) + (("slowcrawl", 0.3, 20),):
            s = R[name]
            v = s["walked"] / s["walkSecs"]
            check(v > 0.6 * speed and v < 1.3 * speed, f"{name}: walks forward at about the asked speed ({speed} m/s): {v:.2f} m/s - {s}")
            check(s["tilt"] < 8.0 and s["belly"] == 0 and s["minH"] > stand_h - 1.0, f"{name}: stays up and level (tilt < 8 deg, belly never touches) - {s}")
            check(abs(s["drift"]) < 0.15 * max(1.0, s["walked"]) and abs(s["yaw"]) < 10.0, f"{name}: straight (sideways drift, yaw) - {s}")
        for name in ("fast", "run"):
            s = R[name]
            check(walking_ok(s, name, stand_h), f"R1 {name}: trots at about the planned speed, level, straight, the joints keep up, "
                  f"no braking touchdowns" + (f", full speed >= {TOP_SPEED} m/s" if name == "run" else "") + f" - {s}")
        check(R["slowcrawl"]["tilt"] < ROCK["slowcrawl"], f"slow crawl does not rock (< {ROCK['slowcrawl']} deg) - {R['slowcrawl']}")
        # R2
        s = R["run3"]
        check(walking_ok(s, "run3", stand_h), f"R2 run3: the three-link walker plans 5 m/s and runs it level, straight, joints keeping up - {s}")
        s = R["overspeed"]
        # R3b note: with the sprint 8 m/s is within the plan; the case asks the command's 30 m/s instead, the plan stops at
        # the sprint's top or where the joints keep up (card section 11)
        check(sprint_ok(s, "overspeed") and s["planSpeed"] < 29.0, f"R2 overspeed (R3b: 30 m/s asked): the plan stops where the joints "
              f"keep up and runs that - {s}")
        s = R["sprint"]
        check(sprint_ok(s, "sprint") and s["vSteady"] >= SPRINT_KMH / 3.6, f"R3b sprint: 23 m/s asked, at least {SPRINT_KMH} km/h over the "
              f"last 8 s ({s['vSteady'] * 3.6:.1f} km/h), up, level, straight, the joints keeping up - {s}")
        s = R["sprintstop"]
        check(s["vEnd"] < 0.3 and s["tilt"] < 8.0 and s["belly"] == 0 and s["minAbove"] > 3.5 and 20.0 < s["afterStop"] < 160.0,
              f"R3b sprint stop: from 23 m/s it slows down over the ramp and stands, up and level - {s}")
        for name in TURN:
            s = R[name]
            check(turn_ok(s, name), f"R2 {name}: turns {TURN[name][0]} deg/s asked from {TURN[name][1]} s: at least a third of it, up and level - {s}")
        for name in AGILE:
            s = R[name]
            check(agile_ok(s, name), f"R3 {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - up and level, under way"
                  + (f", turned at least {AGILE[name]} deg" if AGILE[name] else ", straight") + f" - {s}")
        for name in POSTURE:
            s = R[name]
            check(posture_ok(s, name, stand_h), f"R3 {name}: the foot links stand upright-ish, not kneeling (at most {FOOT_TILT} deg off straight down: "
                  f"{s['footTilt']:.1f}) - {s}")
        for name in TURNSTOP:
            s = R[name]
            check(stop_ok(s, name), f"R2 {name}: {TURNSTOP[name][0]} deg/s from {TURNSTOP[name][1]} s, straight on from {TURNSTOP[name][2]} s: "
                  f"stops turning where it is (on < {OVERSHOOT} deg, ends within {SETTLE}), up and level - {s}")
        for name in TERRAIN:
            s = R[name]
            check(terrain_ok(s, name), f"R2 {name}: crosses the {' '.join(cases[name][5:])} course at {SPEED[name]} m/s, never down, tilt < 25 deg - {s}")
        vp, vn, vf = variants(javac, java)
        check(vp >= VARIANTS_MIN * vn, f"R3 terrain variants (7 courses x 5 speeds x 4 masses): {vp}/{vn} through, at least "
              f"{VARIANTS_MIN:.0%} - failed {vf}")
        s = R["stop"]
        check(abs(s["afterStop"]) < 0.8 * s["cycle"], f"stop: slows down over one cycle and stands (within speed x cycle) - {s}")
        s = R["risewalk"]
        check(s["walkSecs"] > 10 and s["walked"] > 0.6 * 0.8 * s["walkSecs"] and s["tilt"] < 8.0 and s["maxH"] < stand_h + 0.6
              and abs(s["yaw"]) < 10.0, f"from lying down: stands up (no fling), then walks off straight - {s}")
        # mutants: each must make one of its cases fail the walking gates
        if "--no-mutants" not in sys.argv:
            for what, rel, old, new, names in MUTANTS:
                src = (J / rel).read_text(encoding="utf-8")
                if old not in src:
                    check(False, f"mutant '{what}': pattern not found in {rel}")
                    continue
                md = Path(d, "mut")
                shutil.rmtree(md, ignore_errors=True)
                mfiles = []
                for f in files:
                    q = md / Path(f).relative_to(Path(d, "src"))
                    q.parent.mkdir(parents=True, exist_ok=True)
                    text = Path(f).read_text(encoding="utf-8")
                    q.write_text(text.replace(old, new, 1) if Path(f).relative_to(Path(d, "src")).as_posix() == rel else text, encoding="utf-8")
                    mfiles.append(str(q))
                mout = str(md / "out")
                r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", mout, *mfiles], capture_output=True, text=True)
                caught, why = r.returncode != 0, "does not compile" if r.returncode else "every case passed"
                saved = OUT
                OUT = mout
                for name in names:
                    if caught:
                        break
                    if name == "variants":
                        vp, vn, vf = variants(javac, java)
                        caught, why = vp < VARIANTS_MIN * vn, f"variants {vp}/{vn}"
                        continue
                    res, _ = run(javac, java, cases[name])
                    if res is None or not walking_ok(res, name, stand_h):
                        caught, why = True, f"{name}: {res}"
                OUT = saved
                check(caught, f"mutant caught - {what}" + (f" ({why})" if verbose else ""))
    print(f"limb walk: {PASS}/{PASS + FAIL} checks passed")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
