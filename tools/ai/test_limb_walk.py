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
PURE = ["limb/LimbGait.java", "limb/LimbFootContact.java", "limb/LimbLeg.java", "limb/LimbWalkPlan.java", "limb/LimbFootSpec.java", "limb/LimbKinematics.java", "limb/LimbJoints.java", "limb/LimbChain.java",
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
  north, hind legs face south. */
public class WalkSim {
 static final double DT = 1.0 / 60.0;
 // body box (cells) x 0..W-1, y 0..1, z 0..D-1; legs at the four corners outside it
 static int W = 5, D = 8;
 static double mass = 40000;
 static int[] F2 = {2, 2, 0, 0};                      // LF, RF face north; LH, RH face south
 static int[][] HINGES = {{1, 0, 0, 1}, {4, 0, 0, 1}}; // hip at 1, knee at 4 (limb coords from each base)
 static int FOOT_K = 7;                              // foot: cell 7 on the line, sphere r 0.5
 static double[][] BASES;                            // base block corners (body frame)

 public static void main(String[] a) {
  String mode = a[0];
  int pattern = Integer.parseInt(a[1]);
  double speed = Double.parseDouble(a[2]);
  mass = Double.parseDouble(a[3]);
  double seconds = Double.parseDouble(a[4]);
  boolean lying = a.length > 5 && a[5].equals("lying");
  BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}};   // LF, RF, LH, RH: hips at z 0.5 / D - 0.5
  // the legs as the base block entities see them, the plan as the walk command makes it (walking north)
  int n = 4;
  LimbLeg[] leg = new LimbLeg[n];
  double[][] hips = new double[n][];
  double[] lengths = new double[n];
  CraneRigServo[] servo = new CraneRigServo[n];
  for (int i = 0; i < n; i++) {
   leg[i] = LimbLeg.of(F2[i], HINGES, new int[] {FOOT_K, 0, 0});
   hips[i] = new double[] {BASES[i][0] + leg[i].hip[0], BASES[i][1] + leg[i].hip[1], BASES[i][2] + leg[i].hip[2]};
   lengths[i] = leg[i].length();
   servo[i] = LimbJoints.fresh(2);
   for (int r = 0; r < servo[i].size(); r++) servo[i].setSpeed(r, 180.0);
  }
  LimbWalkPlan plan = LimbWalkPlan.of(pattern, speed, 2, F2, hips, leg);
  LimbWalkPlan standPlan = LimbWalkPlan.of(LimbGait.STAND, 0, 2, F2, hips, leg);
  if (!plan.ok() || !standPlan.ok()) throw new IllegalStateException("plan " + plan.error + " leg " + plan.errorLeg);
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
    for (int r = 0; r < 4; r++) servo[i].load(r, t[r], t[r], 180.0, Double.NaN, Double.NaN);
   }
   double[] fb = footBody(servo[0], 0);
   pos = new double[] {com[0], com[1] + (0.5 - fb[1]) - 0.0 + 0.0, com[2]};
   pos[1] = com[1] - fb[1] + 0.5 - mass * 9.81 / 4 / gains[0];
  }
  for (int i = 0; i < n; i++) footNow[i] = footBody(servo[i], i);
  LimbFootSpec[] spec = new LimbFootSpec[n];
  double maxTilt = 0, minH = 1e9, maxH = -1e9, maxSlip = 0, bellyHits = 0, maxLag = 0;
  double startZ = pos[2], startX = pos[0];
  int ticks = (int) Math.round(seconds * 20);
  int walkAsked = mode.equals("standwalk") ? 60 : 0, walkFrom = Integer.MAX_VALUE;
  int stopAt = mode.equals("walkstop") ? ticks - 100 : Integer.MAX_VALUE;
  double zAtStop = Double.NaN;
  StringBuilder trace = new StringBuilder();
  for (int tk = 0; tk < ticks; tk++) {
   boolean done = tk >= stopAt && LimbGait.stopped(tk - stopAt, cycle);
   // as the walk command: every leg starts the same tick, when the slowest could stand (LimbGait.startDelay)
   if (tk == walkAsked) {
    int most = 0;
    for (int i = 0; i < n; i++) most = Math.max(most, LimbGait.startDelay(servo[i].values(), standTargets(standPlan, i, leg[i]), LimbGait.STAND_SPEED));
    walkFrom = tk + most;
   }
   int pat = tk < walkFrom || done ? LimbGait.STAND : pattern;
   if (tk == stopAt) zAtStop = pos[2];
   for (int i = 0; i < n; i++) {
    double[] t = LimbGait.targets(pat, plan.duty, tk - walkFrom, tk >= stopAt ? tk - stopAt : -1, cycle, plan.phase[i], plan.dir[i], plan.stride,
      plan.lift, plan.height[i], leg[i], 2);
    for (int r = 0; r < 4; r++) {
     servo[i].setSpeed(r, pat == LimbGait.STAND ? LimbGait.STAND_SPEED : LimbGait.WALK_SPEED);
     servo[i].setTarget(r, t[r]);
    }
    footPrev[i] = footNow[i];
    servo[i].step();
    if (pat != LimbGait.STAND) for (int r = 0; r < servo[i].size(); r++) maxLag = Math.max(maxLag, Math.abs(servo[i].value(r) - t[r]));
    footNow[i] = footBody(servo[i], i);
    // publish (the base block entity: foot now, the ground sampled under where the foot is in the world now)
    double[] rw = CraneRigMath.rotate(q, footNow[i][0] - com[0], footNow[i][1] - com[1], footNow[i][2] - com[2]);
    double[] g = new double[9];
    spec[i] = new LimbFootSpec(i, footPrev[i], footNow[i], LimbLeg.RADIUS, (int) Math.floor(pos[0] + rw[0]), (int) Math.floor(pos[2] + rw[2]), g, 0L);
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
     double[] f = LimbFootContact.step(pw, vw, spec[i].groundAt(pw[0], pw[2]), spec[i].radius, gains, mN, mT, DT, anchor[i]);
     for (int k = 0; k < 3; k++) F[k] += f[k];
     T[0] += r[1] * f[2] - r[2] * f[1]; T[1] += r[2] * f[0] - r[0] * f[2]; T[2] += r[0] * f[1] - r[1] * f[0];
     if (f[1] > 0) maxSlip = Math.max(maxSlip, Math.hypot(vw[0], vw[2]));
    }
    // the belly: the body's 4 bottom corners against the ground (VS collides the ship's own blocks)
    for (int c = 0; c < 4; c++) {
     double bx = (c & 1) == 0 ? 0 : W, bz = (c & 2) == 0 ? 0 : D;
     double[] r = CraneRigMath.rotate(q, bx - com[0], 0 - com[1], bz - com[2]);
     double y = pos[1] + r[1];
     if (y < 0) {
      bellyHits++;
      double[] vw = {v[0] + w[1] * r[2] - w[2] * r[1], v[1] + w[2] * r[0] - w[0] * r[2], v[2] + w[0] * r[1] - w[1] * r[0]};
      double fy = Math.max(0, 5e6 * -y - 2e5 * vw[1]);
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
   double tilt = Math.toDegrees(Math.acos(Math.min(1, up[1])));
   if ((walkFrom != Integer.MAX_VALUE && tk > walkFrom + 40) || !lying) maxTilt = Math.max(maxTilt, tilt);
   if (tk > 40) { minH = Math.min(minH, pos[1]); maxH = Math.max(maxH, pos[1]); }
   if (tk == walkFrom) startZ = pos[2];
   if (tk % (System.getenv("WALK_TRACE") != null ? 5 : 20) == 0) trace.append(String.format(java.util.Locale.ROOT, "t %5.1f pos %7.3f %6.3f %7.3f tilt %5.2f%n", tk / 20.0, pos[0], pos[1], pos[2], tilt));
  }
  double[] fwd = CraneRigMath.rotate(q, 0, 0, -1);
  double yaw = Math.toDegrees(Math.atan2(fwd[0], -fwd[2]));
  System.out.print(trace);
  double walked = startZ - pos[2];
  System.out.println(String.format(java.util.Locale.ROOT, "R %s %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f", mode, walked, pos[0] - startX,
    yaw, maxTilt, minH, maxH, maxSlip, bellyHits, Double.isNaN(zAtStop) ? 0 : zAtStop - pos[2], cycle / 20.0,
    walkFrom == Integer.MAX_VALUE ? 0 : (ticks - walkFrom) / 20.0, plan.speed, maxLag));
 }

 static double dist(double[] a, double[] b) {
  return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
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
  return LimbGait.targets(LimbGait.STAND, 0, -1, Double.POSITIVE_INFINITY, 0, 1, stand.stride, stand.lift, stand.height[i], leg, 2);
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
  // R1: the top speed is where the joints stop keeping up - the cycle sits on the joint limit, half a tick less breaks it
  LimbLeg[] legs6 = new LimbLeg[4];
  for (int i = 0; i < 4; i++) legs6[i] = new LimbLeg(3, 3, 0, 0, new double[3], new double[3]);
  LimbWalkPlan fast = LimbWalkPlan.of(LimbGait.TROT, 9.0, 2, f, hips, legs6);
  double atCap = LimbGait.jointStep(LimbGait.TROT, fast.duty, fast.cycleTicks, fast.stride, fast.lift, fast.height[0], legs6[0]);
  double under = LimbGait.jointStep(LimbGait.TROT, fast.duty, fast.cycleTicks - 0.5, fast.stride, fast.lift, fast.height[0], legs6[0]);
  u(fast.ok() && fast.speed > 2.2 && fast.speed < 4.0 && atCap <= LimbGait.JOINT_TICK_MAX && under > LimbGait.JOINT_TICK_MAX
    && Math.abs(fast.stride - LimbGait.STRIDE_MAX * 6) < 1e-9 && Math.abs(fast.duty - LimbGait.DUTY_FAST) < 1e-9, "plan_speed_cap",
    fast.speed + " m/s, cycle " + fast.cycleTicks + ", step " + atCap + " / " + under);
  // slow walks as LIMB-3 (stride 1/5 leg, cycle from the speed); faster: stride grows at 1.6 s, then the cycle shortens
  LimbWalkPlan p08 = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, hips, legs6), p15 = LimbWalkPlan.of(LimbGait.TROT, 1.5, 2, f, hips, legs6);
  LimbWalkPlan p25 = LimbWalkPlan.of(LimbGait.TROT, 2.5, 2, f, hips, legs6);
  u(Math.abs(p08.stride - 1.2) < 1e-9 && Math.abs(p08.cycleTicks - 1.2 / (0.65 * 0.8) * 20) < 1e-9 && Math.abs(p08.duty - 0.65) < 1e-9
    && Math.abs(p08.lift - 0.6) < 1e-9 && Math.abs(p15.speed - 1.5) < 1e-9 && Math.abs(p15.cycleTicks - 32) < 1e-9 && p15.stride > 1.2
    && Math.abs(p25.speed - 2.5) < 1e-9 && p25.cycleTicks < 32 && Math.abs(p25.lift - 0.9) < 1e-9, "plan_by_speed",
    p08.cycleTicks + " " + p15.stride + " " + p25.cycleTicks + " " + p25.lift);
  // the trot's duty: 0.65 slow, 0.5 fast, in between monotonic; the crawl keeps its own
  double prevD = 1;
  boolean mono = true;
  for (double v = 0.1; v < 4; v += 0.1) { double d = LimbGait.duty(LimbGait.TROT, v, 6); mono &= d <= prevD + 1e-12; prevD = d; }
  u(mono && LimbGait.duty(LimbGait.TROT, 0.5, 6) == 0.65 && LimbGait.duty(LimbGait.TROT, 3.0, 6) == LimbGait.DUTY_FAST
    && LimbGait.duty(LimbGait.CRAWL, 3.0, 6) == 0.8, "duty_by_speed", "");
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
    keys = ["walked", "drift", "yaw", "tilt", "minH", "maxH", "slip", "belly", "afterStop", "cycle", "walkSecs", "planSpeed", "lag"]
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
    ("trot duty not lowered when fast", "limb/LimbGait.java", "return duty(pattern) + (DUTY_FAST - duty(pattern)) * a;", "return duty(pattern);",
     ["run"]),
    ("no joint-speed limit on the cycle (the servo falls behind)", "limb/LimbWalkPlan.java", "double t = Math.max(6.0, from);", "double t = from; if (t > 0) return t;",
     ["run"]),
]
SPEED = {"trot": 0.8, "crawl": 0.5, "slowcrawl": 0.3, "slow": 0.3, "heavy": 0.8, "risewalk": 0.8, "fast": 2.0, "run": 5.0}
TOP_SPEED = 2.2   # R1: the full-speed trot must plan and make at least this (LIMB-3: 1.15 cap, 0.73 made)


ROCK = {"slowcrawl": 4.5}   # a slow crawl must not rock (duty 0.75: 5.8 deg; 0.8: 2.6, R1 swing)


def walking_ok(s, name, stand_h):
    """The walking gates in one: about the planned speed (= asked below the cap), level, up, straight; R1: the joints keep
    up (servo lag < 1 deg), no braking touchdowns (foot slip < 4 m/s), the full-speed trot fast."""
    speed = SPEED[name]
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
        check(u.returncode == 0 and len(lines) >= 17, f"unit checks run ({len(lines)})" + ("" if u.returncode == 0 else "\n" + u.stderr[-1500:]))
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
                    res, _ = run(javac, java, cases[name])
                    if res is None or not walking_ok(res, name, stand_h):
                        caught, why = True, f"{name}: {res}"
                OUT = saved
                check(caught, f"mutant caught - {what}" + (f" ({why})" if verbose else ""))
    print(f"limb walk: {PASS}/{PASS + FAIL} checks passed")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
