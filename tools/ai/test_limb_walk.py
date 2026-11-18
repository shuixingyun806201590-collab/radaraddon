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
import math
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
        "limb/LimbGaitParams.java", "limb/LimbPose.java", "limb/LimbSupport.java", "limb/LimbAdapt.java", "limb/LimbLegControl.java", "limb/LimbGround.java", "limb/LimbHeading.java", "limb/LimbKinematics.java", "limb/LimbJoints.java", "limb/LimbChain.java",
        "limb/LimbCells.java", "limb/LimbLineCells.java", "limb/LimbHingeShape.java", "crane/rig/CraneRigMath.java",
        "crane/rig/CraneRigServo.java", "crane/rig/CraneRigLayout.java", "crane/CraneHoistMath.java", "crane/TelescopicBoomMath.java",
        "limb/LimbDriveMath.java", "limb/LimbDriveLogic.java", "limb/LimbDriveState.java"]
PASS = FAIL = 0


def check(cond, msg, known=None):
    """known: R3h - the user's accepted limit this case may fall to (printed KNOWN with its numbers, not failed)."""
    global PASS, FAIL, KNOWN
    if cond:
        PASS += 1
    elif known:
        KNOWN += 1
        print("KNOWN", f"({known})", msg)
    else:
        FAIL += 1
        print("FAIL", msg)


# R3h (user 11-18 「我要求改成130度」, then on the measured cost 「单向 130°，接受限制」): with the wide ankle one way to 130 the
# arched leg's ankle stands 8° short of its limit; a foot coming up 0.6 over rough ground puts it there and knee and hip fold
# instead, three times the joint travel (a landing's height jump of 0.8 block: knee and hip 20°+ in a tick, R3e the ankle 14°):
# over uneven ground these may tip past their gates - reported with their numbers each run (card 17)
R3H_KNOWN = {"archturnrough": "R3h 130° accepted: rough ground turning", "archforest": "R3h 130° accepted: forest floor",
             "archspinstep": "R3h 130° accepted: turning on the spot up a step"}   # and the arched terrain variants' share
KNOWN = 0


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
   // R3f: under a walker turning on the spot (it starts on x -1..5, z 0..8): a terrace a block up east of x 6 - the feet
   // circling past x 6 step up onto it and down again; 2x2 bumps a block high everywhere but where the feet stand at first
   case "spinstep": return bx >= 6 ? 1 : 0;
   // ... in a round pit a block deep (6.5 from the centre of mass): its rim runs along the feet's arcs
   case "spinpit": return Math.hypot(bx + 0.5 - 2.5, bz + 0.5 - 4.0) > 6.5 ? 1 : 0;
   case "spinbumps": {
    if ((bx <= 0 || bx >= 4) && (bz <= 1 || bz >= 6) && bx >= -2 && bx <= 6 && bz >= -3 && bz <= 10) return 0;
    return Math.floorMod((bx >> 1) + (bz >> 1), 2) == 0 && Math.floorMod(bx * 7 + bz * 3, 5) < 3 ? 1 : 0;
   }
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
  String layout = "four";
  double turnCmd = 0, turnAt = Double.POSITIVE_INFINITY, straightAt = Double.POSITIVE_INFINITY;
  boolean jerk = false;
  int lagJit = -1;
  java.util.Random jit = new java.util.Random(1);
  double jerkNow = 0.0;
  double stopSec = Double.NaN, steadySec = 0;   // R3b: stop at this second of the run; the speed over its last steadySec
  // R3c: a pitch move (LimbPose kind, amplitude deg) at second poseSec; a jump rising jumpRise at jumpSec; the control
  // sees the body as it was lag physics steps ago (the server's pose behind the ship's physics)
  int poseKind = LimbPose.NONE; double poseAmp = 0, poseSec = Double.NaN, jumpRise = Double.NaN, jumpSec = Double.NaN;
  int lag = 0;
  int loseLeg = -1; double loseSec = Double.NaN;   // R3g: leg loseLeg is lost (shot off) at second loseSec of the run
  // R3g-fix (LIMB-4 scene X): the lost leg repaired at second repairSec, then every leg stands up (LimbWalk#stand); stubhold:
  // lying down the stub held where it was (R3g as pushed: the repaired leg came back so and pried its corner up)
  double repairSec = Double.NaN; boolean stubHold = false;
  boolean holdFast = false;   // R3i: try to stand on the feet left whatever the speed (its fall-back - lying down when it leans too far - tested)
  boolean noSteerArg = false, spinArg = false;
  java.util.List<double[]> thrSched = new java.util.ArrayList<>();   // LIMB-5: the driver's throttle {to, from walk second}
  double thrSec = Double.NaN;   // LIMB-5 R1: seconds for the throttle's whole swing (NaN: LimbDriveMath#rate of the plan's speed)
  boolean idleStop = false;     // LIMB-5 R1: the driver's stop IDLE_TICKS after the throttle reached 0 (LimbDriveLogic)
  for (int k = 5; k < a.length; k++) {
   if (a[k].equals("lying")) lying = true;
   else if (a[k].equals("legs3")) HINGES = new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
   // R3e: an arched leg (the reference picture's): thigh 2, shank 3, a long foot link 5 off a wide-angle ankle (±150°)
   else if (a[k].equals("legsarch")) { HINGES = new int[][] {{1, 0, 0, 1, 0}, {3, 0, 0, 1, 0}, {6, 0, 0, 1, 1}}; FOOT_K = 11; }
   else if (a[k].startsWith("terrain=")) terrain = a[k].substring(8);
   else if (a[k].startsWith("turn=")) { String[] p = a[k].substring(5).split("@"); turnCmd = Double.parseDouble(p[0]); turnAt = Double.parseDouble(p[1]); }
   else if (a[k].startsWith("straight=")) straightAt = Double.parseDouble(a[k].substring(9));   // straight on again from this walk second
   else if (a[k].equals("jerk")) jerk = true;   // LIMB-5 R1: the turn and the straight on asked as the driver does (LimbDriveLogic#slew)
   else if (a[k].startsWith("stop=")) stopSec = Double.parseDouble(a[k].substring(5));
   else if (a[k].startsWith("lose=")) { String[] p = a[k].substring(5).split("@"); loseLeg = Integer.parseInt(p[0]); loseSec = Double.parseDouble(p[1]); }
   else if (a[k].startsWith("repair=")) repairSec = Double.parseDouble(a[k].substring(7));
   else if (a[k].equals("stubhold")) stubHold = true;
   else if (a[k].equals("holdfast")) holdFast = true;
   else if (a[k].startsWith("steady=")) steadySec = Double.parseDouble(a[k].substring(7));
   else if (a[k].startsWith("pitch=")) { String[] p = a[k].substring(6).split("@"); poseKind = LimbPose.HOLD; poseAmp = Double.parseDouble(p[0]); poseSec = Double.parseDouble(p[1]); }
   else if (a[k].startsWith("rock=")) {
    String[] p = a[k].substring(5).split("@"), w = p[0].split(":");
    poseKind = w[0].equals("up") ? LimbPose.ROCK_UP : LimbPose.ROCK_DOWN;
    poseAmp = w.length > 1 ? Double.parseDouble(w[1]) : LimbPose.ROCK_DEFAULT;
    poseSec = Double.parseDouble(p[1]);
   }
   else if (a[k].startsWith("jump=")) { String[] p = a[k].substring(5).split("@"); jumpRise = Double.parseDouble(p[0]); jumpSec = Double.parseDouble(p[1]); }
   else if (a[k].startsWith("lag=")) lag = Integer.parseInt(a[k].substring(4));
   // LIMB-5 R1: the control's view late by 0..N physics steps, at random each tick (the real server's jitter; seed=)
   else if (a[k].startsWith("lagjit=")) lagJit = Integer.parseInt(a[k].substring(7));
   else if (a[k].startsWith("seed=")) jit = new java.util.Random(Long.parseLong(a[k].substring(5)));
   else if (a[k].startsWith("layout=")) layout = a[k].substring(7);
   else if (a[k].equals("nosteer")) noSteerArg = true;   // R3d: no heading hold, no turning (as WALK_NOSTEER)
   else if (a[k].equals("spin")) spinArg = true;          // R3f: a turn on the spot (LimbWalkPlan#spin)
   // LIMB-5: thr=0@4,1@8 - the driver's throttle toward 0 from walk second 4, back toward 1 from 8 (LimbBaseBlockEntity#setThrottle)
   else if (a[k].equals("idlestop")) idleStop = true;
   else if (a[k].startsWith("thrsec=")) thrSec = Double.parseDouble(a[k].substring(7));
   else if (a[k].startsWith("thr=")) for (String p : a[k].substring(4).split(",")) { String[] q = p.split("@"); thrSched.add(new double[] {Double.parseDouble(q[0]), Double.parseDouble(q[1])}); }
  }
  BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}};   // LF, RF, LH, RH: hips at z 0.5 / D - 0.5
  // R3d (「做双足和4足6足8足和更多足的」): other walkers - the body longer, legs along each side (front ones face north, hind
  // ones south), a tail leg, a leg on the centre line
  switch (layout) {
   case "hex" -> { D = 12; BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5}, {W, 1, 5}, {-1, 1, D - 2}, {W, 1, D - 2}}; F2 = new int[] {2, 2, 2, 2, 0, 0}; }
   case "hexmid" -> { D = 12; BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5}, {W, 1, 5}, {-1, 1, D - 2}, {W, 1, D - 2}}; F2 = new int[] {2, 2, 0, 0, 0, 0}; }
   case "oct" -> { D = 16; BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5}, {W, 1, 5}, {-1, 1, 9}, {W, 1, 9}, {-1, 1, D - 2}, {W, 1, D - 2}};
    F2 = new int[] {2, 2, 2, 2, 0, 0, 0, 0}; }
   case "five" -> { BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}, {2, 1, D}}; F2 = new int[] {2, 2, 0, 0, 0}; }
   case "mid" -> { BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {2, 1, D}}; F2 = new int[] {2, 2, 0, 0}; }
   case "oneside" -> { BASES = new double[][] {{-1, 1, 1}, {-1, 1, 3}, {-1, 1, 5}, {-1, 1, D - 2}}; F2 = new int[] {2, 2, 0, 0}; }   // every leg on the left
   case "narrow" -> { BASES = new double[][] {{1, 1, -1}, {3, 1, -1}, {1, 1, D}, {3, 1, D}}; F2 = new int[] {2, 2, 0, 0}; }        // legs at the ends, 2 apart
   // R3i: a long quadruped (legs at the corners of a 16-long body): down to three, no move over the feet left within the
   // legs' reach puts the mass inside them
   case "long" -> { D = 16; BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}}; }
   case "front" -> { D = 10; BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5}, {W, 1, 5}}; F2 = new int[] {2, 2, 0, 0}; }   // legs on the front half: the mass behind them
   case "wide" -> { BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}, {-1, 1, 3}, {W, 1, 3}, {-1, 1, 4}, {W, 1, 4}};
    F2 = new int[] {2, 2, 0, 0, 2, 2, 0, 0}; }                                                                                         // eight legs on a short body
   // R3d real-game builds (LimbGameTest scene N): the inner legs a block further out (straight out they would run through
   // the outer legs' bases)
   case "hexgame" -> { D = 12; BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-2, 1, 5}, {W + 1, 1, 5}, {-1, 1, D - 2}, {W, 1, D - 2}}; F2 = new int[] {2, 2, 2, 2, 0, 0}; }
   case "octgame" -> { D = 16; BASES = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-2, 1, 5}, {W + 1, 1, 5}, {-2, 1, 9}, {W + 1, 1, 9}, {-1, 1, D - 2}, {W, 1, D - 2}};
    F2 = new int[] {2, 2, 2, 2, 0, 0, 0, 0}; }
   default -> { }
  }
  // the legs as the base block entities see them, the plan as the walk command makes it (walking north)
  int n = BASES.length;
  LimbLeg[] leg = new LimbLeg[n];
  double[][] hips = new double[n][];
  CraneRigServo[] servo = new CraneRigServo[n];
  LimbLegControl[] ctl = new LimbLegControl[n];
  LimbGround gr = new LimbGround();
  for (int i = 0; i < n; i++) {
   leg[i] = LimbLeg.of(F2[i], HINGES, new int[] {FOOT_K, 0, 0});
   hips[i] = new double[] {BASES[i][0] + leg[i].hip[0], BASES[i][1] + leg[i].hip[1], BASES[i][2] + leg[i].hip[2]};
   servo[i] = LimbJoints.fresh(HINGES);   // R3e: each hinge's own pitch limit
   for (int r = 0; r < servo[i].size(); r++) servo[i].setSpeed(r, 180.0);
   ctl[i] = new LimbLegControl();
  }
  // R3d: the body's centre of mass (a box: its middle) for the gait's support
  LimbWalkPlan plan = spinArg ? LimbWalkPlan.spin(pattern, 2, F2, hips, leg, new double[] {W / 2.0, D / 2.0}, turnCmd)
    : LimbWalkPlan.of(pattern, speed, 2, F2, hips, leg, new double[] {W / 2.0, D / 2.0});
  double[] hipC = new double[3];
  for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) hipC[k] += hips[i][k] / n;
  LimbWalkPlan standPlan = LimbWalkPlan.of(LimbGait.STAND, 0, 2, F2, hips, leg);
  if (!plan.ok() || !standPlan.ok()) throw new IllegalStateException("plan " + plan.error + " leg " + plan.errorLeg);
  // (experiments: WALK_PHASES=p0,p1,... forces the phases)
  if (System.getenv("WALK_PHASES") != null) {
   String[] ps = System.getenv("WALK_PHASES").split(",");
   for (int i = 0; i < n && i < ps.length; i++) plan.phase[i] = Double.parseDouble(ps[i]);
  }
  // R3d: the gait the plan chose for this layout (support margin, two groups taking turns / one leg at a time, phases)
  System.out.println(String.format(java.util.Locale.ROOT, "G %.4f %d %d %d %d %.4f %s", plan.support, plan.alternating ? 1 : 0, plan.groupSize, plan.fellBack ? 1 : 0, n,
    plan.duty, java.util.Arrays.toString(plan.phase).replace(" ", "")));
  // R3e: the first leg as a walker sees it - arched, its stand height and how far out, its band (LimbAdapt), its size
  System.out.println(String.format(java.util.Locale.ROOT, "A %d %.4f %.4f %.4f %.4f %.4f", leg[0].arch() ? 1 : 0, leg[0].standHeight(),
    leg[0].standOut(leg[0].standHeight()), LimbAdapt.hMin(leg[0]), LimbAdapt.hMax(leg[0]), leg[0].size()));
  // R3f: a turn on the spot's plan - the most it turns (deg/s), its cycle (s)
  System.out.println(String.format(java.util.Locale.ROOT, "Z %.4f %.4f", plan.spinMax, plan.cycleTicks / 20.0));
  // R3c: the stand in the walk's frame (as LimbWalk#stand: the nose the way the looked-at base faces; a stand-only run: a trot's)
  LimbWalkPlan frame = pattern == LimbGait.STAND ? LimbWalkPlan.of(LimbGait.TROT, speed, 2, F2, hips, leg, new double[] {W / 2.0, D / 2.0}) : plan;
  LimbGaitParams[] stand = new LimbGaitParams[n];
  for (int i = 0; i < n; i++) stand[i] = LimbWalkPlan.framed(standPlan.params(i), frame.params(i));
  // R3: each foot's place along the walk (its hip's, out from under it) - the slope fit, the foot specs
  double[] footAlong = new double[n];
  double[] hipAlong = new double[n];   // R3c: the hip's place along the walk (the body's pitch turns about the hips)
  for (int i = 0; i < n; i++) { footAlong[i] = LimbLegControl.footAlong(frame.params(i)); hipAlong[i] = frame.params(i).along; }
  // body state: COM position (world), rotation q (body -> world), v, w (world)
  double[] com = {W / 2.0, 1.0, D / 2.0};               // body-frame COM
  double[] q = CraneRigMath.IDENTITY.clone();
  double[] v = new double[3], w = new double[3];
  double ix = mass / 12 * (2 * 2 + D * D), iy = mass / 12 * (W * W + D * D), iz = mass / 12 * (W * W + 2 * 2);
  double cycle = plan.cycleTicks;
  double[][] footPrev = new double[n][], footNow = new double[n][];
  double[][] anchor = new double[n][3];
  double[] gains = LimbFootContact.gains(mass, Math.max(1, n - 1));   // as VsFootInducer (R3d: four legs 3, as ever)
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
  double t360 = -1, yawAtStop = Double.NaN, yawStood = Double.NaN;   // R3f: seconds from the turn asked until 360 deg turned; the turn
  // when the stop was asked, a second after the legs stand again
  int ticks = (int) Math.round(seconds * 20);
  int walkAsked = mode.equals("standwalk") ? 60 : mode.equals("stand") ? Integer.MAX_VALUE : 0, walkFrom = Integer.MAX_VALUE;   // R3g: stand only
  int stopAt = mode.equals("walkstop") ? ticks - 100 : Double.isFinite(stopSec) ? (int) Math.round(stopSec * 20) : Integer.MAX_VALUE;
  int steadyFrom = steadySec > 0 ? ticks - (int) Math.round(steadySec * 20) : Integer.MAX_VALUE;
  double[] posSteady = null;
  // LIMB-5: the throttle as the base block entity runs it (#setThrottle / #throttleNow: from where it is, at the gait's
  // acceleration); what it made - seconds from the throttle at 0 until the walker went under 0.2 m/s for good (speed over
  // half a second; until the throttle was asked back up), the most it went from a second on, seconds from that ask to 0.8
  // of the plan's speed
  long thrAt = -1; double thrFrom = 1, thrTo = 1, thrNow = 1, thrRate = 0; int thrNext = 0;
  double thrZeroAt = -1, thrUpAt = -1, tLow = -1, vHeld = 0, tHigh = -1;
  double[][] posHist = new double[ticks + 1][];
  double zAtStop = Double.NaN;
  boolean tracing = System.getenv("WALK_TRACE") != null, slipTrace = System.getenv("WALK_SLIP") != null, noSteer = noSteerArg || System.getenv("WALK_NOSTEER") != null;
  StringBuilder trace = new StringBuilder();
  // R3c: the pitch move and the jump (as the base block entities run them), what they made
  int poseTick = Double.isFinite(poseSec) ? (int) Math.round(poseSec * 20) : Integer.MAX_VALUE, poseStart = -1;
  int jumpTick = Double.isFinite(jumpSec) ? (int) Math.round(jumpSec * 20) : Integer.MAX_VALUE, jumpFrom = -1, jumpOver = -1;
  double poseFrom = 0, pMin = 1e9, pMax = -1e9, tMin = 0, tMax = 0, rollMax = 0, pSum = 0, pN = 0, pitchNow = 0;
  boolean[] jumping = new boolean[n];
  // R3g: the lost leg (its stub held, its foot gone); the legs left lying down (LimbBaseBlockEntity#relax), their feet off once
  // there; the most the body leant after the loss, its lowest, the margin the legs left had (LimbWalkPlan#standMargin)
  int loseTick = loseLeg >= 0 ? (int) Math.round(loseSec * 20) : Integer.MAX_VALUE;
  int repairTick = loseLeg >= 0 && Double.isFinite(repairSec) ? (int) Math.round(repairSec * 20) : Integer.MAX_VALUE;
  double repTilt = 0, repHMax = 0, repLoadMin = 0;   // R3g-fix: after the repair - the most it leant, its highest, the least a foot bore over the last second (share)
  double[] repLoad = new double[n];
  // R3i: too few left to stand where they are, the body moves over the feet left (LimbWalkPlan#standShift) and they stand -
  // each foot held off its stand point (LimbGaitParams#holdAlong / #holdSide), eased in (LimbPose#holdShare)
  boolean[] hold = new boolean[n]; double[] holdA = new double[n], holdS = new double[n]; int holdTick = -1; double holdLen = 0;
  boolean holdBroke = false; double tiltWas = 0;   // R3i: leaning past HOLD_TILT_MAX while it stood on the feet left - lying down instead
  boolean[] lost = new boolean[n], relaxed = new boolean[n], off = new boolean[n], lieDown = new boolean[n];
  boolean[] ended = new boolean[n];   // LIMB-5 R1: a leg whose walk ended at no throttle (its foot down)
  int[] endedAt = new int[n];
  double[] lieFrom = new double[n], lieTo = new double[n];   // R3g: lying down - each leg's height from / to (LimbPose#lieHeight)
  int lieTick = -1; double lieTicks = 0, hFold = 0;   // hFold: the highest fold of the legs lying down (their hips' height then)
  double lossTilt = 0, lossH = 1e9, lossMargin = Double.NaN, touchVy = Double.NaN;   // R3g: touchVy: the body's vertical speed as its belly first touches after the loss
  double bellyAtLoss = -1, hOff = Double.NaN;   // R3g: hOff - the legs' hips' mean height above the ground when the feet came off
  double[] hBase = new double[n], jp = null;
  double y0 = Double.NaN, riseMax = 0, airTicks = 0, maxDepth = 0, jumpTilt = 0, maxLoadG = 0;
  double[] at0 = null;
  java.util.ArrayList<double[][]> past = new java.util.ArrayList<>();
  past.add(new double[][] {q.clone(), pos.clone(), v.clone(), w.clone()});
  for (int tk = 0; tk < ticks; tk++) {
   if (tk == loseTick) {   // R3g: as LimbWalk#legLost - too few left to stand: they lie down; else a walk stops
    lost[loseLeg] = true;
    int left = 0;
    for (int i = 0; i < n; i++) left += lost[i] ? 0 : 1;
    int[] fL = new int[left]; double[][] hL = new double[left][]; LimbLeg[] gL = new LimbLeg[left];
    for (int i = 0, j = 0; i < n; i++) if (!lost[i]) { fL[j] = F2[i]; hL[j] = hips[i]; gL[j++] = leg[i]; }
    lossMargin = LimbWalkPlan.standMargin(fL, hL, gL, new double[] {W / 2.0, D / 2.0});
    // the body's velocity in its own frame (LimbWalk#legLost: the ship's, VsPhysics#linearVelocity)
    double[] bx = CraneRigMath.rotate(q, 1, 0, 0), bz = CraneRigMath.rotate(q, 0, 0, 1);
    double[] vb = {v[0] * bx[0] + v[1] * bx[1] + v[2] * bx[2], v[0] * bz[0] + v[1] * bz[1] + v[2] * bz[2]};
    double[] sh = lossMargin >= LimbWalkPlan.STAND_MIN || !(tiltWas < LimbWalkPlan.HOLD_TILT_MAX) ? null
      : LimbWalkPlan.standShift(fL, hL, gL, new double[] {W / 2.0, D / 2.0}, holdFast ? null : vb);
    if (sh != null) {   // R3i: as LimbWalk#legLost - a fresh stand (LimbWalk#beginStand), every foot held where the move leaves it
     holdTick = tk; holdLen = Math.hypot(sh[0], sh[1]);
     if (System.getenv("LOSS_TRACE") != null) System.out.println("LT hold " + sh[0] + " " + sh[1]);
     for (int i = 0; i < n; i++) if (!lost[i]) {
      double[] o = LimbWalkPlan.holdOffset(F2[i], sh);
      hold[i] = true; holdA[i] = o[0]; holdS[i] = o[1]; ctl[i].reset();
     }
    } else if (!(lossMargin >= LimbWalkPlan.STAND_MIN)) {   // lie down: every leg from its height to its fold over the same time
     lieTick = tk;
     for (int i = 0; i < n; i++) if (!lost[i]) {
      lieDown[i] = true;
      lieFrom[i] = Double.isFinite(ctl[i].height) ? ctl[i].height : stand[i].height;
      lieTo[i] = LimbAdapt.hMin(leg[i]);
      lieTicks = Math.max(lieTicks, LimbPose.lieTicks(lieFrom[i], lieTo[i]));
      hFold = Math.max(hFold, lieTo[i]);
     }
    }
    if (tk >= walkFrom && stopAt > tk) stopAt = tk;
   }
   if (holdTick >= 0 && !holdBroke && lieTick < 0 && tiltWas > LimbWalkPlan.HOLD_TILT_MAX) {   // R3i: not keeping its balance - as legLost again: lie down
    holdBroke = true;
    lieTick = tk;
    for (int i = 0; i < n; i++) if (hold[i]) {
     hold[i] = false;
     lieDown[i] = true;
     lieFrom[i] = Double.isFinite(ctl[i].height) ? ctl[i].height : stand[i].height;
     lieTo[i] = LimbAdapt.hMin(leg[i]);
     lieTicks = Math.max(lieTicks, LimbPose.lieTicks(lieFrom[i], lieTo[i]));
     hFold = Math.max(hFold, lieTo[i]);
    }
   }
   if (lieTick >= 0 && tk - lieTick >= lieTicks && Double.isNaN(hOff)) {
    double sum = 0; int cnt = 0;
    for (int i = 0; i < n; i++) if (lieDown[i]) { double[] hw = toWorld(q, pos, com, hips[i]); sum += hw[1] - ground(hw[0], hw[2]); cnt++; }
    hOff = cnt > 0 ? sum / cnt : Double.NaN;
   }
   if (lieTick >= 0 && tk - lieTick >= lieTicks) for (int i = 0; i < n; i++) if (lieDown[i]) { lieDown[i] = false; relaxed[i] = off[i] = true; }   // down: feet off
   if (tk == repairTick) {   // R3g-fix: repaired as its stub is; every leg stands up from where it is (LimbWalk#stand: a fresh stand)
    lost[loseLeg] = false;
    for (int i = 0; i < n; i++) { relaxed[i] = off[i] = lieDown[i] = hold[i] = false; ctl[i] = new LimbLegControl(); }
   }
   // LIMB-5: stopped at no throttle the walk ends at once (LimbBaseBlockEntity#gaitTargets); R1: each leg once its foot is down
   boolean idleEnd = tk >= stopAt && thrAt >= 0 && thrNow <= 0.0, allEnded = true;
   for (int i = 0; i < n; i++) {
    if (idleEnd && !ended[i] && LimbLegControl.phaseOf(plan.params(i), tk - walkFrom)[1] <= 0.5) { ended[i] = true; endedAt[i] = tk; }
    allEnded &= ended[i] || lost[i];
   }
   boolean done = tk >= stopAt && (LimbGait.stopped(tk - stopAt, plan.rampTicks) || idleEnd && allEnded);
   // as the walk command: every leg starts the same tick, when the slowest could stand (LimbGait.startDelay)
   if (tk == walkAsked) {
    int most = 0;
    for (int i = 0; i < n; i++) most = Math.max(most, LimbGait.startDelay(servo[i].values(), standTargets(standPlan, i, leg[i]), LimbGait.STAND_SPEED));
    walkFrom = tk + most;
   }
   int pat = tk < walkFrom || done ? LimbGait.STAND : pattern;
   if (tk == stopAt) zAtStop = pos[2];
   if (tk == steadyFrom) posSteady = new double[] {pos[0], pos[2]};
   // R3c: the control sees the body as it was `lag` physics steps ago (the server's pose behind the physics)
   int lagNow = lagJit >= 0 ? jit.nextInt(lagJit + 1) : lag;
   double[][] seen = past.size() > lagNow ? past.get(past.size() - 1 - lagNow) : past.get(0);
   double[] qC = seen[0], posC = seen[1], vC = seen[2];
   // the walk's heading (walking direction in the world, north 0, east 90) and where it should be (hold / turn)
   double[] fwW = CraneRigMath.rotate(qC, 0, 0, -1);
   double hPrev = headingNow;
   headingNow = LimbAdapt.heading(fwW[0], fwW[2]);
   if (tk > 0) turned += LimbAdapt.wrap(headingNow - hPrev);
   if (tk == walkFrom) { heading0 = headingNow; turned = 0; hd.reset(tk); }
   double tWalk = (tk - walkFrom) / 20.0;
   if (jerk) {
    // R1: as LimbDriveLogic - the rate a step a tick (LAT_JERK at the plan's speed) to the turn, then back to 0
    if (tk >= walkFrom && tWalk >= turnAt) {
     double nx = LimbDriveLogic.slew(jerkNow, tWalk >= straightAt ? 0.0 : turnCmd, LimbDriveLogic.turnStep(plan.speed));
     if (nx != jerkNow) { jerkNow = nx; hd.ask(jerkNow, tk); }
     turnAsked = true;
     if (!straightAsked && tWalk >= straightAt) { straightAsked = true; yawAsk = turned; }
    }
   } else {
    if (tk >= walkFrom && !turnAsked && tWalk >= turnAt) { hd.ask(turnCmd, tk); turnAsked = true; }
    if (tk >= walkFrom && !straightAsked && tWalk >= straightAt) { hd.ask(0.0, tk); straightAsked = true; yawAsk = turned; }
   }
   if (straightAsked) overshoot = Math.max(overshoot, Math.signum(turnCmd) * (turned - yawAsk));
   if (tk >= walkFrom && thrNext < thrSched.size() && tWalk >= thrSched.get(thrNext)[1]) {
    thrFrom = thrAt < 0 ? 1.0 : LimbDriveMath.throttleAt(thrAt, thrFrom, thrTo, thrRate, tk);
    thrAt = tk;
    thrTo = thrSched.get(thrNext++)[0];
    // as LimbBaseBlockEntity#setThrottle: down at LimbDriveMath#rateDown, up at #rate (thrsec=: both at that swing)
    thrRate = Double.isFinite(thrSec) ? 1.0 / (20.0 * thrSec) : thrTo < thrFrom ? LimbDriveMath.rateDown(plan.speed, plan.rampTicks)
      : LimbDriveMath.rate(plan.speed, plan.rampTicks);
    if (thrTo > 0.5 && thrZeroAt >= 0 && thrUpAt < 0) thrUpAt = tWalk;
   }
   thrNow = thrAt < 0 ? 1.0 : LimbDriveMath.throttleAt(thrAt, thrFrom, thrTo, thrRate, tk);
   posHist[tk] = new double[] {pos[0], pos[2]};
   double vWin = tk >= 10 ? Math.hypot(pos[0] - posHist[tk - 10][0], pos[2] - posHist[tk - 10][1]) / 0.5 : Double.NaN;
   if (thrAt >= 0 && Double.isFinite(vWin)) {
    if (thrZeroAt < 0 && thrTo < 0.5 && thrNow <= 1.0e-3) { thrZeroAt = tWalk; tLow = 0; if (idleStop) stopAt = tk + LimbDriveLogic.IDLE_TICKS; }
    if (thrZeroAt >= 0 && thrUpAt < 0) {
     if (vWin >= 0.2) tLow = tWalk - thrZeroAt;                           // the last time since that it went 0.2 m/s or more
     if (tWalk >= thrZeroAt + 1.0) vHeld = Math.max(vHeld, vWin);         // the most from a second on
    }
    if (thrUpAt >= 0 && tHigh < 0 && vWin >= 0.8 * plan.speed) tHigh = tWalk - thrUpAt;
   }
   if ((thrAt >= 0 || tk >= stopAt - 20) && System.getenv("THR_TRACE") != null && tk % 2 == 0)   // LIMB-5 diagnosis: the throttle, the speed over 0.5 s, now
    System.out.println(String.format(java.util.Locale.ROOT, "THR %.2f thr %.3f vWin %.3f v %.3f", tWalk, thrNow, vWin, Math.hypot(vC[0], vC[2])));
   if (turnAsked && t360 < 0 && Math.abs(turned) >= 360.0) t360 = tWalk - turnAt;
   if (tk == stopAt) yawAtStop = turned;
   if (stopAt < Integer.MAX_VALUE && tk == stopAt + (int) Math.ceil(plan.rampTicks) + 20) yawStood = turned;
   double target = tk >= walkFrom ? hd.target(tk, headingNow) : headingNow;
   // the legs' ground plane (as VsFootInducer#groundPlane: each leg's last ground, where it sampled it, body frame)
   // R3c: the pitch asked this tick (LimbWalk: clamped to what the legs allow then), the jump's start
   if (tk == poseTick) {
    double most = LimbPose.pitchMax(footAlong, leg, pat != LimbGait.STAND);
    poseAmp = Math.signum(poseAmp) * Math.min(Math.abs(poseAmp), most);
    poseFrom = pitchNow;
    poseStart = tk;
   }
   if (poseStart >= 0) pitchNow = LimbPose.pitch(poseKind, tk - poseStart, poseFrom, poseAmp);
   double poseLen = poseStart >= 0 ? LimbPose.moveLength(poseKind, poseFrom, poseAmp) : 0;
   boolean poseMoving = poseLen > 0 && tk - poseStart <= poseLen + 20;
   double pitchSlope = LimbPose.slope(pitchNow);
   if (tk == jumpTick && pat == LimbGait.STAND) {
    double lo = Double.NEGATIVE_INFINITY, hi = Double.POSITIVE_INFINITY;
    for (int i = 0; i < n; i++) {
     hBase[i] = Double.isFinite(ctl[i].height) ? ctl[i].height : stand[i].height;
     lo = Math.max(lo, LimbAdapt.hMin(leg[i]) + LimbPose.CROUCH_MARGIN - hBase[i]);
     hi = Math.min(hi, LimbAdapt.reachMax(leg[i]) - hBase[i]);
    }
    jp = LimbPose.jumpPlan(jumpRise, lo, hi);
    jumpFrom = tk;
    y0 = pos[1];
    at0 = new double[] {pos[0], pos[2]};
    for (int i = 0; i < n; i++) { jumping[i] = true; ctl[i].jumpStart(); }
   }
   double[] pl = LimbAdapt.plane(footAlong, groundRef, n, leg[0], LimbPose.planeSlope(pitchSlope));
   double[] upW = CraneRigMath.rotate(qC, 0, 1, 0);
   double upY = Math.max(0.3, upW[1]);
   for (int i = 0; i < n; i++) {
    if (lost[i] || relaxed[i]) {
     // R3g: a lost leg's stub holds where it was (LimbBaseBlockEntity#holdStub); a leg left lies down (#relax at
     // LimbGait#LIE_SPEED): every joint to 0, the foot off once there
     for (int r = 0; r < servo[i].size(); r++) {
      // R3g-fix: lying down, the stub folds back to 0 with the rest (LimbWalk#legLost / #relax: #stubs)
      if (lost[i] && (lieTick < 0 || stubHold)) servo[i].setTarget(r, servo[i].value(r));
      else { servo[i].setSpeed(r, LimbGait.LIE_SPEED); servo[i].setTarget(r, 0.0); }
     }
     footPrev[i] = footNow[i];
     servo[i].step();
     footNow[i] = footBody(servo[i], i);
     double[] fnR = toWorld(qC, posC, com, footNow[i]);
     int cxR = (int) Math.floor(fnR[0]), czR = (int) Math.floor(fnR[2]);
     double[] ggR = new double[9];
     for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) ggR[(dz + 1) * 3 + dx + 1] = ground(cxR + dx + 0.5, czR + dz + 0.5);
     spec[i] = new LimbFootSpec(i, footPrev[i], footNow[i], LimbLeg.RADIUS, cxR, czR, ggR, 0L, groundRef[i], footAlong[i]);
     continue;
    }
    boolean walking = pat != LimbGait.STAND && !ended[i] && !lieDown[i] && !hold[i], standing = !walking;   // R3g: lying down stands; R3i: holding too; R1: ended at no throttle
    LimbGaitParams g = walking ? plan.params(i) : stand[i].copy();
    if (walking) g.throttle = thrNow;   // LIMB-5: as LimbBaseBlockEntity#gaitTargets (1 without thr=)
    double holdNow = hold[i] ? LimbPose.holdShare(tk - holdTick) : 1.0;
    if (hold[i]) { g.holdAlong = holdA[i] * holdNow; g.holdSide = holdS[i] * holdNow; }
    if (!walking) g.pattern = LimbGait.STAND;
    double hNom = g.height, baseLift = g.lift;
    double since = tk - walkFrom, stopT = tk >= stopAt ? tk - stopAt : -1;
    double ramp = walking ? LimbGait.ramp(g, since, stopT) : 0.0;   // R3f: a turn on the spot's own
    if (walking && !noSteer) {
     ctl[i].turn(hd.rate, target, headingNow);
     ctl[i].steer(g);
    }
    double[] ph = LimbLegControl.phaseOf(g, since);
    boolean swing = walking && ramp > 0 && ph[1] > 0.5;
    // the ground (world): under the foot now, where it lands (the body moves on until then), the highest on the way
    double[] fw = toWorld(qC, posC, com, footNow[i]);
    double gNow = ground(fw[0], fw[2]);
    double[] land = LimbLegControl.landing(g), lh = ctl[i].landingHeld(g, ramp, ph[2]);   // R3f: turning on the spot, on its arc
    // where the foot will be in the body frame (below the hip by its height: a tilted body puts it off the hip's column),
    // with its foothold (LimbAdapt#foothold); the footholds' ground along the path around the plain landing
    double hLand = Double.isFinite(ctl[i].height) ? ctl[i].height : hNom;
    double[] o = LimbLegControl.outAt(g, ramp, leg[i], ph[2]);   // R3: the foot out from under the hip (not scaled by the ramp)
    double[] lb = {hips[i][0] + lh[1] * ramp + o[1], hips[i][1] - hLand, hips[i][2] - lh[0] * ramp - o[0]};   // walk frame: forward = -z, right = +x
    double[] lw = toWorld(qC, posC, com, lb);
    lw[0] += vC[0] * ph[2]; lw[2] += vC[2] * ph[2];
    for (int k = 0; k < LimbAdapt.HOLD_SAMPLES; k++) {
     double d = LimbAdapt.holdAt(k);
     double[] hb = toWorld(qC, posC, com, new double[] {hips[i][0] + (land[1] + lh[3] * d) * ramp + o[1], hips[i][1] - hLand, hips[i][2] - (land[0] + lh[2] * d) * ramp - o[0]});
     gr.hold[k] = ground(hb[0] + vC[0] * ph[2], hb[2] + vC[2] * ph[2]);
    }
    double gLand = ground(lw[0], lw[2]), gMax = Double.NEGATIVE_INFINITY;
    // the swing's path: the highest ground within the foot's radius of each sample (as the base block entity samples)
    double pdx = lw[0] - fw[0], pdz = lw[2] - fw[2], plen = Math.hypot(pdx, pdz);
    double ux = plen > 1e-6 ? pdx / plen : 0, uz = plen > 1e-6 ? pdz / plen : 0;
    groundRef[i] = swing ? gLand : gNow;
    refX[i] = swing ? lb[0] : footNow[i][0];
    refZ[i] = swing ? lb[2] : footNow[i][2];
    double[] hw = toWorld(qC, posC, com, hips[i]), cw = toWorld(qC, posC, com, hipC);
    // reaches: from the hip along the leg (body down) to the foot centre resting on that ground
    double yNow = toWorld(qC, posC, com, new double[] {footNow[i][0], hips[i][1], footNow[i][2]})[1];
    double yLand = toWorld(qC, posC, com, new double[] {lb[0], hips[i][1], lb[2]})[1];
    for (int k = 0; k < LimbAdapt.PATH_SAMPLES; k++) {
     double f = LimbAdapt.pathAt(k), sx = fw[0] + pdx * f, sz = fw[2] + pdz * f, gk = Double.NEGATIVE_INFINITY;
     for (int m = -2; m <= 2; m++) for (int m2 = -1; m2 <= 1; m2++) gk = Math.max(gk, ground(sx + ux * m * 0.45 * LimbLeg.RADIUS - uz * m2 * 0.9 * LimbLeg.RADIUS, sz + uz * m * 0.45 * LimbLeg.RADIUS + ux * m2 * 0.9 * LimbLeg.RADIUS));
     gMax = Math.max(gMax, gk);
     double yk = toWorld(qC, posC, com, hips[i])[1];
     gr.path[k] = (yk - gk - LimbLeg.RADIUS) / upY;
    }
    gr.slope = LimbAdapt.planeSlope(pl);
    gr.planeHip = LimbAdapt.planeAt(pl, footAlong[i], hipAlong[i]);
    gr.ground(gNow, gLand).legs(LimbAdapt.planeRef(pl), LimbAdapt.planeAt(pl, footAlong[i]), LimbAdapt.planeDeep(pl), cw[1] - hw[1])
      .reach((yNow - gNow - LimbLeg.RADIUS) / upY, (yLand - gLand - LimbLeg.RADIUS) / upY);
    gr.load = footLoad[i] / (mass * 9.81 / n);
    gr.pitch = pitchSlope;
    gr.reachBand = poseMoving ? LimbPose.REACH_BAND : 0.0;   // R3c: a pitch move moves the body by position
    if (lieDown[i]) {
     ctl[i].lower(g, LimbPose.lieHeight(lieFrom[i], lieTo[i], lieTicks, tk - lieTick), gr.reachNow, leg[i]);   // R3g
    } else if (jumping[i]) {
     // R3c: the jump's heights (from where each leg stood), the landing giving way (LimbLegControl#jump)
     double tj = tk - jumpFrom;
     boolean over = ctl[i].jump(g, hBase[i] + LimbPose.jumpOffset(jp, tj), LimbPose.jumpPhase(jp, tj) == LimbPose.AIR, gr.reachNow, vC[1],
       LimbPose.FALL_SHARE * jp[LimbPose.J_V], leg[i]);
     if (over || tj >= LimbPose.jumpEnd(jp)) jumping[i] = false;
    } else {
     ctl[i].terrain(g, swing, swing ? (ph[0] - g.duty) / (1.0 - g.duty) : 0.0, gr, hNom, baseLift, leg[i]);
    }
    double[] t = LimbGait.targets(g, since, stopT, leg[i], HINGES.length);
    if (standing && !jumping[i]) LimbPose.foldFirst(leg[i], servo[i].values(), t);   // R3e: as the base block entity
    for (int r = 0; r < servo[i].size(); r++) {
     double sp = standing ? LimbPose.standServo(jumping[i] || lieDown[i] || hold[i] && holdNow < 1.0, poseMoving, LimbPose.gap(servo[i].values(), t)) : LimbGait.walkSpeed(g, leg[i]);
     if (standing && ended[i] && !jumping[i] && !lieDown[i] && !hold[i] && tk - endedAt[i] < LimbPose.RETURN_TICKS) sp = Math.max(sp, LimbPose.RETURN_SERVO);   // LIMB-5 R1 (as the base)
     servo[i].setSpeed(r, sp);
     servo[i].setTarget(r, t[r]);
    }
    footPrev[i] = footNow[i];
    servo[i].step();
    if (walking) for (int r = 0; r < servo[i].size(); r++) maxLag = Math.max(maxLag, Math.abs(servo[i].value(r) - t[r]));
    footNow[i] = footBody(servo[i], i);
    if (leg[i].threeLink() && !swing && tk > 60 && (pat == LimbGait.STAND || tk > walkFrom + 2 * cycle)) {
     double ft = leg[i].rest3 + Math.toRadians(servo[i].value(0) + servo[i].value(2) + servo[i].value(4)) + Math.PI / 2;
     ft = Math.atan2(Math.sin(ft), Math.cos(ft));
     footTilt = Math.max(footTilt, Math.abs(Math.toDegrees(ft)));
    }
    // publish (the base block entity: foot now, the ground sampled under where the foot is in the world now)
    double[] fn = toWorld(qC, posC, com, footNow[i]);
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
     if (lost[i] || off[i]) { footLoad[i] = 0; continue; }   // R3g: no foot
     double[] vb = spec[i].velocity(ts), pb = spec[i].at(ts);
     double[] r = CraneRigMath.rotate(q, pb[0] - com[0], pb[1] - com[1], pb[2] - com[2]);
     double[] pw = {pos[0] + r[0], pos[1] + r[1], pos[2] + r[2]};
     double[] vr = CraneRigMath.rotate(q, vb[0], vb[1], vb[2]);
     double[] vw = {v[0] + w[1] * r[2] - w[2] * r[1] + vr[0], v[1] + w[2] * r[0] - w[0] * r[2] + vr[1], v[2] + w[0] * r[1] - w[1] * r[0] + vr[2]};
     double mN = LimbFootContact.effMass(mass, invI, r, 0, 1, 0);
     double mT = Math.min(LimbFootContact.effMass(mass, invI, r, 1, 0, 0), LimbFootContact.effMass(mass, invI, r, 0, 0, 1))
       / LimbFootContact.frictionShare(n);   // R3d: as VsFootInducer (four legs: 1)
     double[] f = LimbFootContact.step(pw, vw, spec[i].cx, spec[i].cz, spec[i].tops(), spec[i].radius, gains, mN, mT, DT, anchor[i]);
     footLoad[i] = sub == 0 ? f[1] / 3 : footLoad[i] + f[1] / 3;
     if (jumpFrom >= 0) maxDepth = Math.max(maxDepth, ground(pw[0], pw[2]) - (pw[1] - LimbLeg.RADIUS));
     for (int k = 0; k < 3; k++) F[k] += f[k];
     T[0] += r[1] * f[2] - r[2] * f[1]; T[1] += r[2] * f[0] - r[0] * f[2]; T[2] += r[0] * f[1] - r[1] * f[0];
     if (f[1] > 0) maxSlip = Math.max(maxSlip, Math.hypot(vw[0], vw[2]));
     if (slipTrace && f[1] > 0 && Math.hypot(vw[0], vw[2]) > 3) System.out.println(String.format(java.util.Locale.ROOT, "S %.2f leg %d slip %.2f v %.2f %.2f %.2f N %.0f h %.2f", tk / 20.0, i, Math.hypot(vw[0], vw[2]), vw[0], vw[1], vw[2], f[1], ctl[i].height));
    }
    if (jumpFrom >= 0) maxLoadG = Math.max(maxLoadG, (F[1] + 9.81 * mass) / (9.81 * mass));
    // the body's own blocks against the ground (VS collides the ship): 8 points round the bottom edge
    for (int c = 0; c < 8; c++) {
     double bx = c % 4 == 0 ? 0 : c % 4 == 1 ? W : c % 4 == 2 ? 0 : W, bz = c < 4 ? (c < 2 ? 0 : D) : (c % 2 == 0 ? D / 2.0 : D / 2.0);
     if (c >= 4) { bx = c == 4 ? 0 : c == 5 ? W : W / 2.0; bz = c == 6 ? 0 : c == 7 ? D : D / 2.0; }
     double[] r = CraneRigMath.rotate(q, bx - com[0], 0 - com[1], bz - com[2]);
     double y = pos[1] + r[1], gy = ground(pos[0] + r[0], pos[2] + r[2]);
     if (y < gy) {
      if (bellyAtLoss >= 0 && bellyHits == bellyAtLoss && Double.isNaN(touchVy)) touchVy = v[1];   // R3g: the first touch after the loss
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
    past.add(new double[][] {q.clone(), pos.clone(), v.clone(), w.clone()});
    if (past.size() > 16) past.remove(0);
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
   if (tk == loseTick) bellyAtLoss = bellyHits;
   tiltWas = tilt;
   if (tk > repairTick) {   // R3g-fix
    repTilt = Math.max(repTilt, tilt); repHMax = Math.max(repHMax, pos[1] - ground(pos[0], pos[2]));
    if (tk >= ticks - 20) for (int i = 0; i < n; i++) repLoad[i] += footLoad[i];   // the last second
    if (tk == ticks - 1) {
     double sum = 0, least = Double.POSITIVE_INFINITY;
     for (int i = 0; i < n; i++) { sum += repLoad[i]; least = Math.min(least, repLoad[i]); }
     repLoadMin = sum > 0 ? least / sum : 0.0;
    }
   }
   if (tk > loseTick) { lossTilt = Math.max(lossTilt, tilt); lossH = Math.min(lossH, pos[1] - ground(pos[0], pos[2])); }
   if (tk >= loseTick && (tk - loseTick) % (System.getenv("LOSS_FINE") != null ? 2 : 10) == 0 && System.getenv("LOSS_TRACE") != null) {   // R3g: every half second after the loss
    StringBuilder lt = new StringBuilder(String.format(java.util.Locale.ROOT, "LT %.1f tilt %.1f h %.2f |", (tk - loseTick) / 20.0, tilt, pos[1] - ground(pos[0], pos[2])));
    for (int i = 0; i < n; i++) lt.append(String.format(java.util.Locale.ROOT, " %s%.0f/%.0f/%.0f %.0fk", lost[i] ? "x" : off[i] ? "o" : "", servo[i].value(0), servo[i].value(2), servo[i].size() > 4 ? servo[i].value(4) : 0.0, footLoad[i] / 1000));
    System.out.println(lt);
   }
   // R3c: the body's pitch (+ nose up, toward north) and roll; the jump's rise, air time, tilt
   double[] fwT = CraneRigMath.rotate(q, 0, 0, -1), rtT = CraneRigMath.rotate(q, 1, 0, 0);
   double pitchDeg = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, fwT[1])))), rollDeg = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, rtT[1]))));
   if (poseStart >= 0) {
    if (pitchDeg < pMin) { pMin = pitchDeg; tMin = (tk - poseStart) / 20.0; }
    if (pitchDeg > pMax) { pMax = pitchDeg; tMax = (tk - poseStart) / 20.0; }
   }
   if (tk > 40) rollMax = Math.max(rollMax, Math.abs(rollDeg));
   if (tk >= ticks - 100) { pSum += pitchDeg; pN++; }
   if (jumpFrom >= 0) {
    riseMax = Math.max(riseMax, pos[1] - y0);
    double loadSum = 0;
    for (int i = 0; i < n; i++) loadSum += footLoad[i];
    if (loadSum <= 0 && tk > jumpFrom + jp[LimbPose.J_CROUCH_T]) airTicks++;
    jumpTilt = Math.max(jumpTilt, tilt);
    boolean any = false;
    for (int i = 0; i < n; i++) any |= jumping[i];
    if (!any && jumpOver < 0) jumpOver = tk;
   }
   if (tk % (tracing ? 5 : 20) == 0) trace.append(String.format(java.util.Locale.ROOT, "t %5.1f pos %7.3f %6.3f %7.3f tilt %5.2f heading %6.1f ground %4.1f%n",
     tk / 20.0, pos[0], pos[1], pos[2], tilt, headingNow, ground(pos[0], pos[2])));
  }
  double yaw = Double.isNaN(heading0) ? 0 : turned;
  System.out.print(trace);
  if (loseTick < Integer.MAX_VALUE) {   // R3g: after the loss - the most it leant, its lowest, how it ends, the legs left's margin
   double[] upE = CraneRigMath.rotate(q, 0, 1, 0);
   System.out.println(String.format(java.util.Locale.ROOT, "L %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %d", lossTilt, lossH,
     Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, upE[1])))), pos[1] - ground(pos[0], pos[2]), lossMargin, Double.isNaN(touchVy) ? 0.0 : touchVy,
     Double.isNaN(hOff) ? 0.0 : hOff, hFold, holdLen, holdBroke ? 1 : 0));
  }
  if (repairTick < Integer.MAX_VALUE) {   // R3g-fix: after the repair - the most it leant, its highest, the least foot's share at the end
   System.out.println(String.format(java.util.Locale.ROOT, "X %.4f %.4f %.4f", repTilt, repHMax, repLoadMin));
  }
  double walked = startZ - pos[2];
  double vSteady = posSteady == null ? 0 : Math.hypot(pos[0] - posSteady[0], pos[2] - posSteady[1]) / steadySec;
  System.out.println(String.format(java.util.Locale.ROOT, "R %s %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f", mode, walked, pos[0] - startX,
    yaw, maxTilt, minH, maxH, maxSlip, bellyHits, Double.isNaN(zAtStop) ? 0 : zAtStop - pos[2], cycle / 20.0,
    walkFrom == Integer.MAX_VALUE ? 0 : (ticks - walkFrom) / 20.0, plan.speed, maxLag, minAbove, maxTiltAll, yawAsk, overshoot, footTilt,
    vSteady, Math.hypot(v[0], v[2])));
  // R3f: the turn on the spot - seconds from the ask to a full circle (-1 none), the turn when the stop was asked (NaN none)
  System.out.println(String.format(java.util.Locale.ROOT, "Y %.4f %.4f %.4f", t360, yawAtStop, yawStood));
  if (!thrSched.isEmpty()) {   // LIMB-5: the throttle's (-1: not reached)
   System.out.println(String.format(java.util.Locale.ROOT, "H %.4f %.4f %.4f %.4f %.4f", tLow, vHeld, tHigh, thrZeroAt, thrUpAt));
  }
  // R3e: leg 0's joints at the end (hip, knee, ankle pitch)
  System.out.println(String.format(java.util.Locale.ROOT, "Q %.4f %.4f %.4f", servo[0].value(0), servo[0].size() > 2 ? servo[0].value(2) : 0.0,
    servo[0].size() > 4 ? servo[0].value(4) : 0.0));
  System.out.println(String.format(java.util.Locale.ROOT, "P %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f %.4f",
    poseStart >= 0 ? pMin : 0, poseStart >= 0 ? pMax : 0, tMin, tMax, pitchNow, rollMax, pN > 0 ? pSum / pN : 0, riseMax, airTicks / 20.0, maxDepth,
    jumpTilt, at0 == null ? 0 : Math.hypot(pos[0] - at0[0], pos[2] - at0[1]), Double.isNaN(y0) ? 0 : pos[1] - y0,
    jumpOver < 0 ? -1 : (jumpOver - jumpFrom) / 20.0, maxLoadG, jp == null ? 0 : jp[LimbPose.J_RISE], poseAmp,
    jp == null ? 0 : jp[LimbPose.J_AIR_T] / 20.0, jp == null ? 0 : (jp[LimbPose.J_CROUCH_T] + jp[LimbPose.J_PUSH_T] + jp[LimbPose.J_AIR_T]) / 20.0));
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
  // (R3d, superseded: a hip on a centre line is no longer refused - the gait comes from where the feet stand around the
  // centre of mass: this one's diagonals miss it, the trot lifts one leg at a time instead)
  LimbWalkPlan pMid = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, mid, len);
  u(pMid.ok() && pMid.error != LimbWalkPlan.MIDDLE_LEG && pMid.fellBack && !pMid.alternating, "plan_middle",
    pMid.error + " " + java.util.Arrays.toString(pMid.phase) + " " + pMid.support);
  double[][] tri = {{-0.5, 1.5, 0.5}, {5.5, 1.5, 0.5}, {-0.5, 1.5, 7.5}};
  // (R3d, superseded: three legs - FEW_LEGS, two and three stand only on a moving balance, not yet)
  u(LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, new int[] {2, 2, 0}, tri, new double[] {6, 6, 6}).error == LimbWalkPlan.FEW_LEGS, "plan_corners", "");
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
  // R3c LimbPose: a held pitch eases to its target at most PITCH_RATE; a rock goes one way, then the other, then back; the
  // walk's pitch at most PITCH_WALK_CAP, the stand's what the legs' range allows across the feet (cap PITCH_CAP)
  double worstRate = 0, prev = 0;
  for (int t = 0; t <= 60; t++) { double pv = LimbPose.pitch(LimbPose.HOLD, t, 0, 12); worstRate = Math.max(worstRate, Math.abs(pv - prev) * 20); prev = pv; }
  double hl = LimbPose.moveLength(LimbPose.HOLD, 0, 12);
  u(LimbPose.pitch(LimbPose.HOLD, 0, 0, 12) == 0 && Math.abs(LimbPose.pitch(LimbPose.HOLD, hl / 2, 0, 12) - 6) < 1e-9 && LimbPose.pitch(LimbPose.HOLD, hl + 1, 0, 12) == 12
    && worstRate <= LimbPose.PITCH_RATE + 1e-6 && LimbPose.held(LimbPose.HOLD, 0, 12) == 12, "pose_hold", hl + " " + worstRate);
  double dMin = 1e9, dMax = -1e9, tDMin = 0, tDMax = 0, uMin = 1e9, uMax = -1e9, tUMin = 0, tUMax = 0, rl = LimbPose.moveLength(LimbPose.ROCK_DOWN, 3, 10);
  for (int t = 0; t <= rl + 5; t++) {
   double dn = LimbPose.pitch(LimbPose.ROCK_DOWN, t, 3, 10), up = LimbPose.pitch(LimbPose.ROCK_UP, t, 3, 10);
   if (dn < dMin) { dMin = dn; tDMin = t; } if (dn > dMax) { dMax = dn; tDMax = t; }
   if (up < uMin) { uMin = up; tUMin = t; } if (up > uMax) { uMax = up; tUMax = t; }
  }
  u(dMin == -10 && dMax == 10 && tDMin < tDMax && uMin == -10 && uMax == 10 && tUMax < tUMin && LimbPose.pitch(LimbPose.ROCK_DOWN, rl + 1, 3, 10) == 3
    && LimbPose.held(LimbPose.ROCK_UP, 3, 10) == 3 && LimbPose.pitch(LimbPose.NONE, 50, 4, 9) == 4, "pose_rock", dMin + " " + dMax + " " + rl);
  LimbLeg[] four3 = {t3b, t3b, t3b, t3b};
  double[] feet4 = {4.12, 4.12, -4.12, -4.12};
  double stMax = LimbPose.pitchMax(feet4, four3, false), wkMax = LimbPose.pitchMax(feet4, four3, true);
  double two = LimbPose.pitchMax(feet4, new LimbLeg[] {l, l, l, l}, false);
  u(stMax == LimbPose.PITCH_CAP && wkMax == LimbPose.PITCH_WALK_CAP && two > 5 && two < 9 && LimbPose.pitchMax(new double[] {0.6, 0.6, 0.6, 0.6}, four3, false) == 0
    && Math.abs(LimbPose.lean(5, LimbPose.slope(10)) + 5 * Math.tan(Math.toRadians(10))) < 1e-12 && LimbPose.slope(45) == Math.tan(Math.toRadians(LimbPose.PITCH_CAP)),
    "pose_max", stMax + " " + wkMax + " " + two);
  // the legs' ground plane with a pitch: the followed slope untouched on the flat, the pitch at the foot for the leg's height,
  // at the hip for the levelling, the deepest leg's need with it
  double[] pp = LimbAdapt.plane(feet4, new double[] {0, 0, 0, 0}, 4, t3b, 0.2);
  u(LimbAdapt.planeSlope(pp) == 0 && LimbAdapt.planePitch(pp) == 0.2 && Math.abs(LimbAdapt.planeAt(pp, 4.12) - 0.824) < 1e-9
    && Math.abs(LimbAdapt.planeAt(pp, 4.12, 3.5) - 0.7) < 1e-9 && Math.abs(LimbAdapt.planeDeep(pp) - 0.824) < 1e-9
    && LimbAdapt.planePitch(LimbAdapt.plane(feet4, new double[] {0, 0, 0, 0}, 4, t3b)) == 0, "plane_pitch", java.util.Arrays.toString(pp));
  // the targets: a standing foot moved along the walk against the pitch (a back-facing leg the other way in its own frame); a
  // walking foot's path tilted with it (a foot ahead reaches further down nose up)
  LimbGaitParams spp = new LimbGaitParams();
  spp.pattern = LimbGait.STAND; spp.height = 5.0; spp.upright = spp.uprightStand = 0.0;
  double[] s0 = LimbGait.targets(spp, 0, -1, l, 2);
  spp.pitchLean = 1.0;
  double[] s1 = LimbGait.targets(spp, 0, -1, l, 2);
  spp.dir = -1;
  double[] s2 = LimbGait.targets(spp, 0, -1, l, 2);
  double[] k0 = l.joints(0, -5), k1 = l.joints(1, -5), k2 = l.joints(-1, -5);
  u(Math.abs(s0[0] - k0[0]) < 1e-9 && Math.abs(s1[0] - k1[0]) < 1e-9 && Math.abs(s1[2] - k1[1]) < 1e-9 && Math.abs(s2[0] - k2[0]) < 1e-9, "targets_pitch_lean",
    s1[0] + " " + k1[0] + " " + s2[0] + " " + k2[0]);
  LimbGaitParams wp = new LimbGaitParams();
  wp.pattern = LimbGait.TROT; wp.duty = 0.5; wp.cycleTicks = 20; wp.rampTicks = 1; wp.stride = 1.0; wp.lift = 0.5; wp.height = 5.0; wp.upright = wp.uprightStand = 0.0;
  wp.pitch = 0.2;
  double[] front = LimbGait.targets(wp, 100, -1, l, 2), backT = LimbGait.targets(wp, 109.99, -1, l, 2);
  double[] fF = LimbGait.fk(front[0], front[2], l.l1, l.l2), fB = LimbGait.fk(backT[0], backT[2], l.l1, l.l2);
  u(fF[0] > 0.4 && fB[0] < -0.4 && Math.abs((fB[1] - fF[1]) - 0.2 * (fF[0] - fB[0])) < 0.02, "targets_pitch_path",
    java.util.Arrays.toString(fF) + " " + java.util.Arrays.toString(fB));
  // the hip's yaw turns at most YAW_RATE a tick from last tick's (the stride along the yaw it gets)
  double[] y0 = LimbAdapt.steer(0.1, 3.0, 4.1, 1.5, 0.8, 48, 1.8), y1 = LimbAdapt.steer(0.1, 3.0, 4.1, 1.5, 0.8, 48, 1.8, -20.0);
  u(y0[1] == LimbKinematics.YAW_MAX && Math.abs(y1[1] - (-20 + LimbAdapt.YAW_RATE / 20)) < 1e-9 && Math.abs(LimbAdapt.steer(0.1, 3.0, 4.1, 1.5, 0.8, 48, 1.8, 19.0)[1] - 20) < 1e-9,
    "steer_yaw_rate", y0[1] + " " + y1[1]);
  // R3c jump: the push ends as stretched as the room above allows, the take-off speed makes the rest of the rise, the crouch as
  // deep as the push needs at JUMP_ACCEL; a short stroke pushes harder (at most JUMP_ACCEL_MAX, then lower); no room: no plan
  double[] jp = LimbPose.jumpPlan(1.5, -2.5, 0.52), jt = LimbPose.jumpPlan(1.5, -0.3, 0.52), jn = LimbPose.jumpPlan(1.5, 0, 0);
  double vt = Math.sqrt(2 * 9.81 * (1.5 - 0.52));
  u(Math.abs(jp[LimbPose.J_V] - vt) < 1e-9 && Math.abs(jp[LimbPose.J_CROUCH] - (0.52 - vt * vt / 12)) < 1e-9 && jp[LimbPose.J_A] == LimbPose.JUMP_ACCEL
    && Math.abs(jp[LimbPose.J_RISE] - 1.5) < 1e-9 && LimbPose.jumpOffset(jp, 0) == 0 && Math.abs(LimbPose.jumpOffset(jp, jp[LimbPose.J_CROUCH_T]) - jp[LimbPose.J_CROUCH]) < 1e-9
    && Math.abs(LimbPose.jumpOffset(jp, jp[LimbPose.J_CROUCH_T] + jp[LimbPose.J_PUSH_T]) - 0.52) < 1e-9 && LimbPose.jumpOffset(jp, 1e4) == 0.52
    && LimbPose.jumpPhase(jp, 1) == LimbPose.CROUCH && LimbPose.jumpPhase(jp, 1e4) == LimbPose.AIR
    && jt[LimbPose.J_A] == LimbPose.JUMP_ACCEL_MAX && jt[LimbPose.J_RISE] < 1.5 && Math.abs(jt[LimbPose.J_CROUCH] + 0.3) < 1e-9 && LimbPose.jumpPlanOf(jn) == null
    && LimbPose.jumpPlanOf(jp) != null, "jump_plan", java.util.Arrays.toString(jp));
  // the landing gives way: never longer than last tick, at most PRESS_LAND (and the fall over the next tick) past the reach;
  // over only once the body came down, the foot touched and the fall stopped
  LimbLegControl jc = new LimbLegControl();
  LimbGaitParams jg = new LimbGaitParams();
  jc.jumpStart();
  jc.jump(jg, 5.5, false, 5.5, 4.0, 2.0, t3b);
  boolean up1 = jc.jump(jg, 5.5, true, 6.5, 2.0, 2.0, t3b);           // rising: held
  double hUp = jc.height;
  boolean dn1 = jc.jump(jg, 5.5, true, 5.0, -4.0, 2.0, t3b);          // coming down, touched
  double hDn = jc.height;
  boolean st1 = jc.jump(jg, 5.5, true, 5.2, -0.1, 2.0, t3b);          // stopped: over, never longer
  u(!up1 && hUp == 5.5 && !dn1 && Math.abs(hDn - (5.0 + LimbPose.PRESS_LAND - 4.0 * LimbPose.LAND_LEAD)) < 1e-9 && st1 && jc.height == hDn && jg.height == hDn,
    "jump_landing", hUp + " " + hDn + " " + jc.height);
  // R3d (user 11-17 「做双足和4足6足8足和更多足的 … 玩家无论怎么搭建 系统自动自适应控制」): any number of legs, anywhere
  {
   double[] qx = {1, 1, -1, -1}, qy = {-1, 1, -1, 1};
   double mIn = LimbSupport.margin(qx, qy, null, 0, 0), mOut = LimbSupport.margin(qx, qy, null, 3, 0);
   double mLine = LimbSupport.margin(new double[] {1, -1}, new double[] {-1, 1}, null, 0.5, 0.5), mOn = LimbSupport.margin(new double[] {1, -1}, new double[] {-1, 1}, null, 0, 0);
   u(Math.abs(mIn - 1) < 1e-9 && Math.abs(mOut + 2) < 1e-9 && Math.abs(mLine + Math.sqrt(0.5)) < 1e-9 && Math.abs(mOn) < 1e-9
     && LimbSupport.margin(qx, qy, new boolean[4], 0, 0) == Double.NEGATIVE_INFINITY, "support_margin", mIn + " " + mOut + " " + mLine + " " + mOn);
   // a hexapod (LF RF LM RM LH RH, the mass at the origin) trots on tripods, an octopod on four and four
   double[] hx = {5, 5, 1, 1, -6, -6}, hy = {-3, 3, -3, 3, -3, 3};
   double[] ox = {7, 7, 3, 3, -1, -1, -7, -7}, oy = {-3, 3, -3, 3, -3, 3, -3, 3};
   double[] tri3 = LimbSupport.alternate(hx, hy, LimbGait.DUTY_FAST, 0.0), tet = LimbSupport.alternate(ox, oy, LimbGait.DUTY_FAST, 0.0);
   u(tri3 != null && tri3[0] == tri3[3] && tri3[0] == tri3[4] && tri3[1] == tri3[2] && tri3[1] == tri3[5] && tri3[0] != tri3[1] && tri3[6] > 0
     && tet != null && java.util.Arrays.stream(tet, 0, 8).filter(p0 -> p0 == 0.0).count() == 4 && tet[8] > 0,
     "support_tripod_tetrapod", java.util.Arrays.toString(tri3) + " " + java.util.Arrays.toString(tet));
   // mirror pairs: an octopod's crawl lifts them two at a time; a hexapod's hind pair up leaves the mass behind its feet - one
   // at a time; a tail leg has no mirror; four legs one at a time
   int[] mo = LimbSupport.mirror(ox, oy);
   double[] fx5 = {3, 3, -3, -3, -4}, fy5 = {-3, 3, -3, 3, 0};
   u(mo[0] == 1 && mo[1] == 0 && mo[6] == 7 && LimbSupport.together(ox, oy) == 2 && LimbSupport.together(hx, hy) == 1 && LimbSupport.mirror(fx5, fy5)[4] == -1
     && LimbSupport.together(fx5, fy5) == 1 && LimbSupport.together(qx, qy) == 1, "support_pairs", java.util.Arrays.toString(mo));
   // one at a time: every leg its own turn, the mass inside the feet down all cycle long
   double[] wv = LimbSupport.wave(hx, hy, LimbGait.waveDuty(6, 1), 0.0);
   java.util.Set<Double> turnsOf = new java.util.HashSet<>();
   for (int k = 0; k < 6; k++) turnsOf.add(wv[k]);
   u(turnsOf.size() == 6 && wv[6] > 0, "wave_hexapod", java.util.Arrays.toString(wv));
   u(LimbGait.waveDuty(4, 1) == 0.8 && Math.abs(LimbGait.waveDuty(6, 1) - (1 - 0.8 / 6)) < 1e-12 && Math.abs(LimbGait.waveDuty(6, 2) - (1 - 0.8 / 3)) < 1e-12
     && Math.abs(LimbGait.waveDuty(8, 2) - 0.8) < 1e-12 && LimbGait.waveTurns(5, 2) == 3, "wave_duty", "");
   // plans: hips of a hexapod / octopod walking north (front legs face north, hind legs south; mass in the middle)
   double[][] hh = {{-0.5, 1.5, 0.5}, {5.5, 1.5, 0.5}, {-0.5, 1.5, 4.5}, {5.5, 1.5, 4.5}, {-0.5, 1.5, 10.5}, {5.5, 1.5, 10.5}};
   int[] hf = {2, 2, 2, 2, 0, 0};
   double[] l6 = {6, 6, 6, 6, 6, 6};
   LimbWalkPlan ht = LimbWalkPlan.of(LimbGait.TROT, 1.0, 2, hf, hh, l6), hc = LimbWalkPlan.of(LimbGait.CRAWL, 0.5, 2, hf, hh, l6);
   u(ht.ok() && ht.alternating && ht.groupSize == 3 && !ht.fellBack && hc.ok() && !hc.alternating && hc.groupSize == 1
     && Math.abs(hc.duty - LimbGait.waveDuty(6, 1)) < 1e-12, "plan_hexapod", java.util.Arrays.toString(ht.phase) + " " + java.util.Arrays.toString(hc.phase));
   double[][] oh = new double[8][];
   int[] of2 = new int[8];
   for (int i = 0; i < 8; i++) { oh[i] = new double[] {i % 2 == 0 ? -0.5 : 5.5, 1.5, 0.5 + 4 * (i / 2)}; of2[i] = i < 4 ? 2 : 0; }
   LimbWalkPlan oc = LimbWalkPlan.of(LimbGait.CRAWL, 0.5, 2, of2, oh, new double[] {6, 6, 6, 6, 6, 6, 6, 6});
   boolean paired = oc.ok();
   for (int i = 0; paired && i < 8; i += 2) paired &= oc.phase[i] == oc.phase[i + 1];
   u(paired && oc.groupSize == 2 && Math.abs(oc.duty - 0.8) < 1e-12, "plan_octopod", java.util.Arrays.toString(oc.phase));
   // every leg on one side: the mass outside the feet - no walk (and the margin for the chat)
   double[][] one = {{-0.5, 1.5, 0.5}, {-0.5, 1.5, 2.5}, {-0.5, 1.5, 4.5}, {-0.5, 1.5, 7.5}};
   LimbWalkPlan po = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, one, legs6, new double[] {2.5, 4.0});
   u(po.error == LimbWalkPlan.UNSTABLE && po.support < LimbWalkPlan.STAND_MIN, "plan_one_side", po.error + " " + po.support);
   // the four corners, the mass at the hind legs' line: their diagonals miss it - one leg at a time
   LimbWalkPlan pBack = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, hips, legs6, new double[] {2.5, 6.0});
   LimbWalkPlan mid0 = LimbWalkPlan.of(LimbGait.TROT, 0.8, 2, f, hips, legs6, new double[] {2.5, 4.0});
   u(pBack.ok() && pBack.fellBack && !pBack.alternating && mid0.ok() && mid0.alternating && mid0.phase[0] == 0.0 && mid0.phase[1] == 0.5, "plan_mass",
     java.util.Arrays.toString(pBack.phase) + " " + pBack.support);
   // a long walker's turn rate changes slower (the test quadruped's as ever); a released turn winds down at that rate
   u(LimbAdapt.turnSlew(Double.NaN) == LimbAdapt.TURN_SLEW && LimbAdapt.turnSlew(5.1) == LimbAdapt.TURN_SLEW
     && Math.abs(LimbAdapt.turnSlew(2 * LimbAdapt.TURN_REACH) - LimbAdapt.TURN_SLEW * Math.pow(0.5, LimbAdapt.TURN_REACH_POW)) < 1e-12, "turn_slew", "");
   LimbLegControl tc = new LimbLegControl();
   LimbGaitParams tg = new LimbGaitParams();
   tg.speed = 1.5; tg.strideMax = 1.8; tg.duty = 0.6; tg.cycleTicks = 30; tg.reachAlong = 8.4; tg.reachSide = 3.0; tg.stride = 1.0; tg.dir = 1;
   for (int k = 0; k < 400; k++) { tc.turn(15.0, 0.0, 0.0); tc.steer(tg); }
   double w1 = tc.omega;
   tc.turn(0.0, 0.0, 0.0);
   tc.steer(tg);
   double w2 = tc.omega, hold = LimbAdapt.fit(1.5, 15.0, 8.4, 3.0, 1.8 / (0.6 * 1.5), false)[1];
   u(w1 > hold + 2 && w2 < w1 && w2 >= w1 - LimbAdapt.turnSlew(Math.hypot(8.4, 3.0)) - 1e-9, "turn_unwind", w1 + " -> " + w2 + " (hold " + hold + ")");
  }
  {
   // R3e: the arched leg (thigh 2, shank 3, foot link 5 off the wide-angle ankle): arched, stands 2 sin45 + 5 cos42 below the
   // hip (R3h: + 3 sin ARCH_SHANK), walks as big as it stands high; the same leg with a plain ankle is not arched
   int[][] ha = {{1, 0, 0, 1, 0}, {3, 0, 0, 1, 0}, {6, 0, 0, 1, 1}}, hp = {{1, 0, 0, 1, 0}, {3, 0, 0, 1, 0}, {6, 0, 0, 1, 0}};
   LimbLeg al = LimbLeg.of(2, ha, new int[] {11, 0, 0}), pl = LimbLeg.of(2, hp, new int[] {11, 0, 0});
   // (R3h, user 11-18 「我要求改成130度」: the shank ARCH_SHANK below level - its stand is the design's: thigh ARCH_THIGH, shank
   // ARCH_SHANK down, foot link ARCH_TILT; R3e's thigh 45 / shank level / link 42 put the ankle at 132, past the 130)
   double tD = -Math.toDegrees(LimbLeg.ARCH_THIGH), sD = Math.toDegrees(LimbLeg.ARCH_SHANK), kD = -Math.toDegrees(LimbLeg.ARCH_TILT);
   double hS = 2 * Math.sin(Math.toRadians(tD)) + 3 * Math.sin(Math.toRadians(sD)) + 5 * Math.cos(Math.toRadians(kD)), oS = al.standOut(al.standHeight());
   u(al.arch() && al.limAnkle == LimbKinematics.PITCH_WIDE && !pl.arch() && Math.abs(al.standHeight() - hS) < 1e-9
     && Math.abs(al.size() - hS / LimbGait.HEIGHT) < 1e-9 && pl.size() == pl.length(), "arch_leg", al.standHeight() + " out " + oS + " size " + al.size());
   // standing: the knee at the stand's (thigh + shank angle), the shank ARCH_SHANK down (R3e: level), the foot link back under
   // the body, the ankle past a plain joint's 90 - (R3h) and at least 5 short of its 130 (folding up the foot has room before the
   // ankle rides its limit)
   double[] q0 = al.joints(oS, -al.standHeight(), 0.0);
   double link = Math.toDegrees(al.rest3) + q0[0] + q0[1] + q0[2] + 90.0, shank = Math.toDegrees(al.rest2) + q0[0] + q0[1];
   u(Math.abs(q0[1] - (tD - sD)) < 0.5 && Math.abs(shank + sD) < 0.5 && Math.abs(link + kD) < 0.5 && q0[2] < -95.0
     && q0[2] > -LimbKinematics.PITCH_WIDE + 5.0, "arch_stand_pose", q0[0] + " " + q0[1] + " " + q0[2] + " link " + link);
   // its band: the foot comes up high (the knee bends the other way: the ankle's +-150 alone closes 3.5 under the hip) and
   // reaches deep; across a stride either side of the stand (STRIDE_MAX of its size) and the whole band the IK lands the
   // foot, continuous (a 0.05
   // block step moves no joint more than 10 deg: the old fixed-tilt / fall-back-to-bent-alike IK jumped 59 / 116 deg)
   double bLo = al.foldLimit(), bHi = al.reachLimit(), land = 0, jump = 0;
   for (double y = -bHi; y <= -bLo; y += 0.05) {
    for (double x = oS - 1.1; x <= oS + 1.1; x += 0.05) {
     double[] q = al.joints(x, y, 0.0), qx = al.joints(x + 0.05, y, 0.0), qy = al.joints(x, y + 0.05, 0.0), fa = al.fk3(q[0], q[1], q[2]);
     land = Math.max(land, Math.hypot(fa[0] - x, fa[1] - y));
     for (int k = 0; k < 3; k++) jump = Math.max(jump, Math.max(Math.abs(qx[k] - q[k]), Math.abs(qy[k] - q[k])));
    }
   }
   u(bLo < 2.0 && bHi > 8.5 && land < 1e-6 && jump < 10.0, "arch_band_ik", "band " + bLo + ".." + bHi + " land " + land + " jump " + jump);
   // the walker's height range is the band's (H_MIN of its size above it); a slope is taken about where it stands (2 x its
   // fold room, not the band's span); a plain leg's as ever
   LimbLeg p3 = LimbLeg.of(3, new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}}, new int[] {7, 0, 0});
   double fold = al.standHeight() - LimbAdapt.hMin(al);
   u(LimbAdapt.hMin(al) == Math.max(LimbAdapt.H_MIN * al.size(), bLo) && LimbAdapt.hMax(al) == Math.min(LimbAdapt.H_MAX * al.length(), bHi)
     && Math.abs(LimbAdapt.slopeRoom(al, 1.0) - 2.0 * (fold - 1.0)) < 1e-9
     && Math.abs(LimbAdapt.slopeRoom(p3, 1.0) - (LimbAdapt.REACH * p3.length() - LimbAdapt.hMin(p3) - 1.0)) < 1e-9, "arch_heights",
     LimbAdapt.hMin(al) + " " + LimbAdapt.hMax(al) + " slope " + LimbAdapt.slopeRoom(al, 1.0));
   // a turn's path runs through where the foot stands: a foot out at its stand point is not swung sideways; a foot within
   // TURN_OUT_FREE of its size turns with the hip exactly as before
   double[] at = LimbGait.turnAbout(1.07, 1.07, 20.0, 0.0), fr = LimbGait.turnAbout(1.5, 0.6, 20.0, 0.66);
   double[] ah = LimbGait.turnAbout(1.07 + 0.6, 1.07, 20.0, 0.0);
   double ax = ah[0] * Math.cos(Math.toRadians(ah[1])), ay = ah[0] * Math.sin(Math.toRadians(ah[1]));
   u(Math.abs(at[1]) < 1e-9 && Math.abs(at[0] - 1.07) < 1e-9 && fr[0] == 1.5 && fr[1] == 20.0
     && Math.abs(ax - (1.07 + 0.6 * Math.cos(Math.toRadians(20)))) < 1e-9 && Math.abs(ay - 0.6 * Math.sin(Math.toRadians(20))) < 1e-9, "turn_about",
     at[0] + "/" + at[1] + " " + ah[0] + "/" + ah[1]);
   // a jump's push stretches the legs at most 0.55 of the rise (the rest flight): an arched leg 4 short of its reach jumps 1.5,
   // a plain leg (0.52 short) as before
   double[] ja = LimbPose.jumpPlan(1.5, -2.6, 4.07), jpl = LimbPose.jumpPlan(1.5, -2.6, 0.52);
   u(Math.abs(ja[LimbPose.J_UP] - 0.55 * 1.5) < 1e-9 && Math.abs(ja[LimbPose.J_RISE] - 1.5) < 0.05 && Math.abs(jpl[LimbPose.J_UP] - 0.52) < 1e-9
     && Math.abs(jpl[LimbPose.J_RISE] - 1.5) < 0.05, "arch_jump_push", ja[LimbPose.J_UP] + " rise " + ja[LimbPose.J_RISE] + " / plain " + jpl[LimbPose.J_UP]);
   // R3h (user 11-18 「我要求改成130度 无非就是让玩家自己正放反放铰链」): the wide joint bends one way, 0..130 - down (hinge[4]
   // 1, R3e's saved 1) -130..0, up (2) 0..130; a plain hinge +-90; the servo values clamped to them
   int[] hw0 = {6, 0, 0, 1, 0}, pdn = {6, 0, 0, 1, 1}, pup = {6, 0, 0, 1, 2};
   double[][] cl = LimbKinematics.solve(3, new int[][] {pdn}, new double[] {-150.0, 0.0}), cu = LimbKinematics.solve(3, new int[][] {pdn}, new double[] {-130.0, 0.0});
   double[][] cz = LimbKinematics.solve(3, new int[][] {pdn}, new double[] {40.0, 0.0}), c0 = LimbKinematics.solve(3, new int[][] {pdn}, new double[] {0.0, 0.0});
   u(LimbKinematics.pitchMin(hw0) == -90.0 && LimbKinematics.pitchMax(hw0) == 90.0 && LimbKinematics.pitchMin(pdn) == -130.0 && LimbKinematics.pitchMax(pdn) == 0.0
     && LimbKinematics.pitchMin(pup) == 0.0 && LimbKinematics.pitchMax(pup) == 130.0 && LimbKinematics.PITCH_WIDE == 130.0
     && java.util.Arrays.equals(cl[0], cu[0]) && java.util.Arrays.equals(cz[0], c0[0]), "bend_ranges",
     LimbKinematics.pitchMin(pdn) + ".." + LimbKinematics.pitchMax(pdn) + " / " + LimbKinematics.pitchMin(pup) + ".." + LimbKinematics.pitchMax(pup));
   // the arched leg's ankle folds down: placed down it is arched and right; placed up (the same blocks) it is the wrong way
   // round - not arched, and wrongWay says so; a plain three-link leg and one with a wide knee placed down are right, that
   // knee placed up is wrong (a three-link leg's knee and ankle bend down as it stands)
   int[][] hu = {{1, 0, 0, 1, 0}, {3, 0, 0, 1, 0}, {6, 0, 0, 1, 2}}, kd = {{1, 0, 0, 1, 0}, {3, 0, 0, 1, 1}, {5, 0, 0, 1, 0}}, ku = {{1, 0, 0, 1, 0}, {3, 0, 0, 1, 2}, {5, 0, 0, 1, 0}};
   LimbLeg au = LimbLeg.of(2, hu, new int[] {11, 0, 0}), lkd = LimbLeg.of(3, kd, new int[] {7, 0, 0}), lku = LimbLeg.of(3, ku, new int[] {7, 0, 0});
   LimbLeg l33 = LimbLeg.of(3, new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}}, new int[] {7, 0, 0});
   u(al.arch() && !al.wrongWay() && !au.arch() && au.wrongWay() && !l33.wrongWay() && !lkd.wrongWay() && lku.wrongWay(), "bend_wrong_way",
     "down " + al.wrongWay() + " up " + au.wrongWay() + " plain " + l33.wrongWay() + " knee down " + lkd.wrongWay() + " knee up " + lku.wrongWay());
   // across its band the arched leg's joints stay inside the one-way range (folding up, the ankle rides its 130 and the knee
   // search bends the knee instead), so the real chain (clamped to it) puts the foot where the leg's IK says - the joint sign
   // the leg's IK uses is the hinge's
   double worstA = 0, ankleMax = -180;
   for (double y = -al.reachLimit(); y <= -al.foldLimit(); y += 0.25) {
    for (double x = oS - 1.1; x <= oS + 1.1; x += 0.25) {
     double[] q = al.joints(x, y, 0.0);
     double[][] pose = LimbKinematics.solve(2, ha, new double[] {q[0], 0, q[1], 0, q[2], 0});
     double[] c = LimbKinematics.carry(pose, ha, 2, 2, al.foot[0], al.foot[1], al.foot[2]), fa = al.fk3(q[0], q[1], q[2]);
     double alg = -(c[2] - al.hip[2]), up = c[1] - al.hip[1];   // facing north: along = -z
     worstA = Math.max(worstA, Math.hypot(alg - fa[0], up - fa[1]));
     ankleMax = Math.max(ankleMax, q[2]);
     if (q[2] < -130.0 - 1e-6 || q[2] > 1e-6) worstA = Double.POSITIVE_INFINITY;   // (the knee search's bisection: a millionth of a degree)
    }
   }
   u(worstA < 1e-6, "bend_arch_chain", "worst " + worstA + " ankle up to " + ankleMax);
   // (R3h: the arched stand's feet 1.02 out of a 6.78 size - the turning cases no longer tip whichever way the turn swings
   // them, so the rule is held here) a turning walk's arched foot standing past TURN_OUT_FREE of its size turns about where it
   // stands: its hip yaws as LimbGait#turnAbout says, less than the gait's 20
   LimbGaitParams tw = new LimbGaitParams();
   tw.pattern = LimbGait.TROT; tw.cycleTicks = 30; tw.rampTicks = 30; tw.height = al.standHeight(); tw.out = oS; tw.yaw = 20.0;
   double[] twq = LimbGait.targets(tw, 1000, -1, al, 3), twe = LimbGait.turnAbout(oS, oS, 20.0, LimbGait.TURN_OUT_FREE * al.size());
   u(Math.abs(twq[1] - twe[1]) < 1e-9 && twq[1] < 15.0, "turn_about_arch", twq[1] + " (gait 20, turnAbout " + twe[1] + ")");
   // (R3h: the ankle folds 122 to stand, not 132 - standing up all joints at once no longer throws the body past the rise gate,
   // so the rule is held here) standing up, an arched leg's hip and knee hold while its ankle is more than ARCH_FOLD_FIRST from
   // its target, then go
   double[] ffT = {-45, 0, 35, 0, -122, 0}, ffA = ffT.clone(), ffB = ffT.clone();
   LimbPose.foldFirst(al, new double[] {0, 0, 0, 0, 0, 0}, ffA);
   LimbPose.foldFirst(al, new double[] {-10, 0, 5, 0, -100, 0}, ffB);
   u(ffA[0] == 0.0 && ffA[2] == 0.0 && ffA[4] == -122.0 && ffB[0] == -45.0 && ffB[2] == 35.0, "fold_first_arch",
     ffA[0] + "/" + ffA[2] + "/" + ffA[4] + " then " + ffB[0] + "/" + ffB[2]);
  }
  // R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」): a turn on the spot, the test quadruped's three-link legs
  {
   int[][] rh3 = {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
   double[][] bq = {{-1, 1, 1}, {5, 1, 1}, {-1, 1, 6}, {5, 1, 6}}, bh = {{-1, 1, 1}, {5, 1, 1}, {-1, 1, 5}, {5, 1, 5}, {-1, 1, 10}, {5, 1, 10}};
   int[] fq = {2, 2, 0, 0}, fh = {2, 2, 2, 2, 0, 0};
   LimbLeg[] lq = new LimbLeg[4], lh = new LimbLeg[6];
   double[][] hq = new double[4][], hh = new double[6][];
   for (int i = 0; i < 6; i++) {
    if (i < 4) { lq[i] = LimbLeg.of(fq[i], rh3, new int[] {7, 0, 0}); hq[i] = new double[] {bq[i][0] + lq[i].hip[0], bq[i][1] + lq[i].hip[1], bq[i][2] + lq[i].hip[2]}; }
    lh[i] = LimbLeg.of(fh[i], rh3, new int[] {7, 0, 0});
    hh[i] = new double[] {bh[i][0] + lh[i].hip[0], bh[i][1] + lh[i].hip[1], bh[i][2] + lh[i].hip[2]};
   }
   LimbWalkPlan s24 = LimbWalkPlan.spin(LimbGait.TROT, 2, fq, hq, lq, new double[] {2.5, 4.0}, 24.0);
   LimbWalkPlan s12 = LimbWalkPlan.spin(LimbGait.TROT, 2, fq, hq, lq, new double[] {2.5, 4.0}, 12.0);
   LimbWalkPlan rsh = LimbWalkPlan.spin(LimbGait.TROT, 2, fh, hh, lh, new double[] {2.5, 6.0}, 24.0);
   LimbWalkPlan sc = LimbWalkPlan.spin(LimbGait.CRAWL, 2, fq, hq, lq, new double[] {2.5, 4.0}, 24.0);
   // the quadruped up to 30 deg/s on a 0.8 s cycle; asked half as fast it steps half as fast (up to 15); a hexapod's end legs
   // stand furthest from its centre of mass: it turns slower; a crawl's swing at least a quarter second
   u(s24.ok() && Math.abs(s24.cycleTicks - 16.0) < 0.5 && Math.abs(s24.spinMax - 30.0) < 0.5 && s12.cycleTicks > 1.9 * s24.cycleTicks
     && s12.spinMax < 16.0 && rsh.ok() && rsh.spinMax < s24.spinMax - 3.0 && rsh.spinMax > 18.0 && sc.ok() && (1.0 - sc.duty) * sc.cycleTicks / 20.0 >= 0.25,
     "spin_plan", s24.cycleTicks + "/" + s24.spinMax + " " + s12.cycleTicks + "/" + s12.spinMax + " hex " + rsh.spinMax + " crawl " + sc.duty + "/" + sc.cycleTicks);
   LimbGaitParams rg = s24.params(1);
   rg.spin = 24.0;
   // not yet under way: the stand (out along its facing, no yaw); the feet step out to SPIN_OUT of the leg
   double[] f0 = LimbGait.spinFoot(rg, 0.3, 0.0);
   u(Math.abs(f0[0] - rg.out) < 1e-9 && f0[2] == 0.0 && Math.abs(f0[1] + rg.height) < 1e-9 && Math.abs(rg.out + rg.spinOut - LimbWalkPlan.SPIN_OUT * lq[1].size()) < 1e-9,
     "spin_stand", f0[0] + " " + f0[1] + " " + f0[2] + " out " + rg.out + "+" + rg.spinOut);
   // a stance within the yaw's reach keeps the foot on its circle about the centre of mass (it does not slip); turning
   // faster the hip yaw stays within YAW_MAX and moves no more a tick than the servo follows (a swing does not flip it)
   rg.spin = 6.0;
   double rLo = 1e9, rHi = 0;
   for (int k = 0; k < 40; k++) {
    double rc = 0.65 * k / 40.0;
    double[] rf = LimbGait.spinFoot(rg, rc, 1.0);
    double ra = Math.toRadians(rf[2]), px = rg.along + rf[0] * Math.cos(ra) - rg.spinAlong, py = rg.side + rf[0] * Math.sin(ra) - rg.spinSide, rr = Math.hypot(px, py);
    rLo = Math.min(rLo, rr);
    rHi = Math.max(rHi, rr);
   }
   rg.spin = 30.0;
   double yawMax = 0, yawStep = 0, rprev = Double.NaN;
   for (int k = 0; k <= 4 * 16 * 2; k++) {
    double[] rf = LimbGait.spinFoot(rg, k / (4.0 * 16.0), 1.0);
    yawMax = Math.max(yawMax, Math.abs(rf[2]));
    if (!Double.isNaN(rprev)) yawStep = Math.max(yawStep, 4.0 * Math.abs(rf[2] - rprev));
    rprev = rf[2];
   }
   u(rHi - rLo < 1e-6 && yawMax <= LimbKinematics.YAW_MAX + 1e-9 && yawStep < LimbGait.JOINT_TICK_MAX, "spin_arc",
     "radius " + rLo + ".." + rHi + " yaw " + yawMax + " step " + yawStep);
   // the ground is sampled where the foot comes down: on along its arc by what the body turns until then (24 deg/s, 0.5 s: 12°)
   rg.spin = 24.0;
   double[] l0 = LimbGait.spinLanding(rg, 1.0, 0.0), l1 = LimbGait.spinLanding(rg, 1.0, 0.5);
   double turnOn = Math.toDegrees(Math.atan2(l0[4] * l1[5] - l0[5] * l1[4], l0[4] * l1[4] + l0[5] * l1[5]));
   u(Math.abs(turnOn - 12.0) < 1e-6 && Math.abs(Math.hypot(l0[2], l0[3]) - 1.0) < 1e-9 && Math.abs(l0[2] * l0[4] + l0[3] * l0[5]) < 1e-9, "spin_landing",
     "turned on " + turnOn);
   // a foothold keeps the whole sole on one height: a landing a quarter of a block in from an edge moves in (the walk's, a
   // step either side, keeps it)
   double[] redge = new double[LimbAdapt.HOLD_SAMPLES];
   for (int k = 0; k < redge.length; k++) redge[k] = k >= 5 ? 1.0 : 0.0;
   u(LimbAdapt.foothold(redge, 1.0) == 0.0 && LimbAdapt.foothold(redge, 1.0, LimbAdapt.SPIN_HOLD_STEPS) > 0.2, "spin_foothold",
     LimbAdapt.foothold(redge, 1.0) + " / " + LimbAdapt.foothold(redge, 1.0, LimbAdapt.SPIN_HOLD_STEPS));
  }

  // R3g (LIMB-4 11-17, scene X: a quadruped down to three legs stood on them, tipped and rolled onto its back)
  {
   int[][] g3 = {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
   double[][] gb = {{-1, 1, 1}, {5, 1, 1}, {-1, 1, 6}, {5, 1, 6}};
   int[] gf = {2, 2, 0, 0};
   LimbLeg[] gl = new LimbLeg[4];
   double[][] gh = new double[4][];
   double gcx = 0, gcz = 0;
   for (int i = 0; i < 4; i++) {
    gl[i] = LimbLeg.of(gf[i], g3, new int[] {7, 0, 0});
    gh[i] = new double[] {gb[i][0] + gl[i].hip[0], gb[i][1] + gl[i].hip[1], gb[i][2] + gl[i].hip[2]};
    gcx += gh[i][0] / 4; gcz += gh[i][2] / 4;
   }
   // four corners: well inside; one lost: the mass on the line of the two either side of the lost corner (it tips); the mass
   // a block toward the leg opposite the lost one: inside the three again
   double gfour = LimbWalkPlan.standMargin(gf, gh, gl, null);
   int[] gf3 = {gf[1], gf[2], gf[3]};
   double[][] gh3 = {gh[1], gh[2], gh[3]};
   LimbLeg[] gl3 = {gl[1], gl[2], gl[3]};
   double gthree = LimbWalkPlan.standMargin(gf3, gh3, gl3, new double[] {gcx, gcz});
   double gtoward = LimbWalkPlan.standMargin(gf3, gh3, gl3, new double[] {gcx + 0.7, gcz + 0.7});
   u(gfour >= LimbWalkPlan.STAND_MIN && Math.abs(gthree) < LimbWalkPlan.TIP_MIN && gtoward > gthree + 0.5, "lost_margin",
     gfour + " / " + gthree + " / " + gtoward);
   // each foot out along its own leg's facing (legs facing east and west: out sideways), not under its hip
   double[][] gsb = {{-1, 1, 1}, {5, 1, 1}, {-1, 1, 10}, {5, 1, 10}};
   int[] gsf = {1, 3, 1, 3};
   LimbLeg[] gsl = new LimbLeg[4];
   double[][] gsh = new double[4][];
   double glo = 1e9, ghi = -1e9, gzlo = 1e9, gzhi = -1e9;
   for (int i = 0; i < 4; i++) {
    gsl[i] = LimbLeg.of(gsf[i], g3, new int[] {7, 0, 0});
    gsh[i] = new double[] {gsb[i][0] + gsl[i].hip[0], gsb[i][1] + gsl[i].hip[1], gsb[i][2] + gsl[i].hip[2]};
    double x = gsh[i][0] + LimbKinematics.forward(gsf[i])[0] * gsl[i].standOut(gsl[i].standHeight());
    glo = Math.min(glo, x); ghi = Math.max(ghi, x); gzlo = Math.min(gzlo, gsh[i][2]); gzhi = Math.max(gzhi, gsh[i][2]);
   }
   double gside = LimbWalkPlan.standMargin(gsf, gsh, gsl, null), gwant = Math.min((ghi - glo) / 2, (gzhi - gzlo) / 2);
   u(Math.abs(gside - gwant) < 1e-6 && gsl[0].standOut(gsl[0].standHeight()) > 0.1, "lost_margin_out", gside + " vs " + gwant);
   // lying down: from the height to the fold, fast at first, at rest at the end; a leg already lower takes no time
   boolean gdown = true;
   for (int k = 0; k < 20; k++) gdown &= LimbPose.lieHeight(5.0, 2.0, 20.0, k + 1) < LimbPose.lieHeight(5.0, 2.0, 20.0, k);
   double gfirst = LimbPose.lieHeight(5.0, 2.0, 20.0, 0.0) - LimbPose.lieHeight(5.0, 2.0, 20.0, 1.0);
   double glast = LimbPose.lieHeight(5.0, 2.0, 20.0, 19.0) - LimbPose.lieHeight(5.0, 2.0, 20.0, 20.0);
   u(LimbPose.lieHeight(5.0, 2.0, 20.0, 0.0) == 5.0 && LimbPose.lieHeight(5.0, 2.0, 20.0, 20.0) == 2.0 && LimbPose.lieHeight(5.0, 2.0, 20.0, 40.0) == 2.0
     && gdown && gfirst > 1.8 * 3.0 / 20.0 && glast < 0.2 * 3.0 / 20.0 && Math.abs(LimbPose.lieTicks(5.0, 2.0) - 3.0 / LimbPose.LIE_RATE * 20.0) < 1e-9
     && LimbPose.lieTicks(2.0, 5.0) == 1.0, "lie_height", gfirst + " / " + glast + " ticks " + LimbPose.lieTicks(5.0, 2.0));
   // R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」): down to three, the shortest move of the body over the feet left that
   // puts the mass STAND_MIN inside them - back from the lost front corner, every foot within its reach; four legs: none;
   // moving faster than HOLD_SPEED_MAX: none; a front leg lost going forward slowly: its mass taken where it will stop (further
   // to go); a long body (16): none within reach
   double[] gsh3 = LimbWalkPlan.standShift(gf3, gh3, gl3, new double[] {gcx, gcz}, null), gsh4 = LimbWalkPlan.standShift(gf, gh, gl, null, null);
   double[] gfast = LimbWalkPlan.standShift(gf3, gh3, gl3, new double[] {gcx, gcz}, new double[] {0.0, -1.0});
   double[] gslow = LimbWalkPlan.standShift(gf3, gh3, gl3, new double[] {gcx, gcz}, new double[] {0.0, -0.3});
   double gafter = gsh3 == null ? -1 : LimbWalkPlan.standMargin(gf3, gh3, gl3, new double[] {gcx + gsh3[0], gcz + gsh3[1]});
   boolean greach = gsh3 != null;
   for (int i = 0; greach && i < 3; i++) greach = Math.abs(LimbWalkPlan.holdOffset(gf3[i], gsh3)[0]) <= LimbWalkPlan.HOLD_REACH * gl3[i].size() + 1e-9;
   double[][] glb = {{-1, 1, 1}, {5, 1, 1}, {-1, 1, 14}, {5, 1, 14}};
   double[][] glh = new double[3][];
   double glx = 0, glz = 0;
   for (int i = 1; i < 4; i++) glh[i - 1] = new double[] {glb[i][0] + gl[i].hip[0], glb[i][1] + gl[i].hip[1], glb[i][2] + gl[i].hip[2]};
   for (int i = 0; i < 4; i++) { glx += (glb[i][0] + gl[i].hip[0]) / 4; glz += (glb[i][2] + gl[i].hip[2]) / 4; }
   double[] glong = LimbWalkPlan.standShift(gf3, glh, gl3, new double[] {glx, glz}, null);
   u(gsh3 != null && gsh3[1] > 0.3 && Math.abs(gsh3[0]) < 1e-9 && gafter >= LimbWalkPlan.STAND_MIN && greach && gsh4 != null && gsh4[0] == 0.0
     && gsh4[1] == 0.0 && gfast == null && (gslow == null || Math.hypot(gslow[0], gslow[1]) > Math.hypot(gsh3[0], gsh3[1]) + 0.1) && glong == null,
     "stand_shift", (gsh3 == null ? "-" : gsh3[0] + "/" + gsh3[1]) + " then " + gafter + " slow " + (gslow == null ? "none" : gslow[0] + "/" + gslow[1]));
   // a foot held where the body moving over it leaves it: a north-facing foot, the body 1 east and 0.5 back (south): 0.5
   // further along its facing, 1 to its left; through the real chain (LimbGait#targets, standing): its foot there - the hip's
   // yaw turns it across (its sign the chain's)
   double[] go = LimbWalkPlan.holdOffset(2, new double[] {1.0, 0.5});
   LimbGaitParams gs = new LimbGaitParams();
   gs.height = gl[0].standHeight(); gs.out = gl[0].standOut(gs.height); gs.holdAlong = 0.3; gs.holdSide = 0.2;
   double[] gq = LimbGait.targets(gs, 0, -1, gl[0], 3);
   double[][] gpose = LimbKinematics.solve(2, g3, gq);
   double[] gfoot = LimbKinematics.carry(gpose, g3, 2, 2, gl[0].foot[0], gl[0].foot[1], gl[0].foot[2]);
   double gal = -(gfoot[2] - gl[0].hip[2]), gsd = gfoot[0] - gl[0].hip[0];   // facing north: along = -z, its right = +x
   u(Math.abs(go[0] - 0.5) < 1e-9 && Math.abs(go[1] + 1.0) < 1e-9 && gq[1] > 0.0 && Math.abs(gal - (gs.out + 0.3)) < 0.02 && Math.abs(gsd - 0.2) < 0.02,
     "hold_offset", go[0] + "/" + go[1] + " foot " + gal + "/" + gsd + " yaw " + gq[1]);
   // the move: fast at first, at rest at the end (eased in it came too late - the far leg's foot off in 0.2 s)
   boolean gup = true;
   for (int k = 0; k < (int) LimbPose.HOLD_TICKS; k++) gup &= LimbPose.holdShare(k + 1) > LimbPose.holdShare(k);
   u(LimbPose.holdShare(0) == 0.0 && LimbPose.holdShare(LimbPose.HOLD_TICKS) == 1.0 && LimbPose.holdShare(100) == 1.0 && gup
     && LimbPose.holdShare(LimbPose.HOLD_TICKS / 4) > 0.4, "hold_share", "quarter " + LimbPose.holdShare(LimbPose.HOLD_TICKS / 4));
  }
  drive();
 }

 /**
  * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): the driver's throttle over game time (LimbDriveMath#throttleAt:
  * monotonic, arriving, the same from the same four numbers - server and client alike) and the keys' decision table
  * (LimbDriveLogic#decide: every walker state x the keys).
  */
 static void drive() {
  double r = LimbDriveMath.rate(1.5);
  boolean down = true, up = true;
  for (long t = 100; t < 160; t++) {
   down &= LimbDriveMath.throttleAt(100, 1.0, 0.0, r, t + 1) <= LimbDriveMath.throttleAt(100, 1.0, 0.0, r, t);
   up &= LimbDriveMath.throttleAt(100, 0.0, 1.0, r, t + 1) >= LimbDriveMath.throttleAt(100, 0.0, 1.0, r, t);
  }
  long there = 100 + (long) Math.ceil(1.0 / r);
  u(Math.abs(r - LimbGait.ACCEL / 30.0) < 1e-12 && LimbDriveMath.rate(0.0) == 1.0 && LimbDriveMath.rate(Double.NaN) == 1.0 && down && up,
    "throttle_monotonic", "rate " + r);
  u(LimbDriveMath.throttleAt(100, 1.0, 0.0, r, there) == 0.0 && LimbDriveMath.throttleAt(100, 1.0, 0.0, r, there - 1) > 0.0
    && LimbDriveMath.throttleAt(100, 1.0, 0.0, r, 100000) == 0.0 && LimbDriveMath.throttleAt(100, 0.0, 1.0, r, there) == 1.0
    && LimbDriveMath.throttleAt(100, 0.3, 0.3, r, 200) == 0.3, "throttle_arrives", "after " + (there - 100) + " ticks");
  // the ends: the start value at (and before) its tick; a new ask from where it is goes on without a jump; out of range clamped
  double mid = LimbDriveMath.throttleAt(100, 1.0, 0.0, r, 107);
  u(LimbDriveMath.throttleAt(100, 1.0, 0.0, r, 100) == 1.0 && LimbDriveMath.throttleAt(100, 1.0, 0.0, r, 50) == 1.0
    && LimbDriveMath.throttleAt(107, mid, 1.0, r, 107) == mid && LimbDriveMath.throttleAt(107, mid, 1.0, r, 108) > mid
    && LimbDriveMath.throttleAt(100, 1.0, 0.0, r, 107) == mid && LimbDriveMath.throttleAt(0, 7.0, -3.0, 1.0, 0) == 1.0
    && LimbDriveMath.throttleAt(0, Double.NaN, 0.0, 1.0, 0) == 1.0 && LimbDriveMath.throttleAt(0, 1.0, 0.0, 0.0, 99) == 1.0,
    "throttle_ends", "mid " + mid);
  // the gait: the stride (the steered walk's and a plain gait's) at the throttle's share, the turn's yaw and the ramp as
  // they were (1: bit for bit); a turn on the spot's no stride either way
  double[] st = new double[4], sy = new double[4];
  for (int k = 0; k < 4; k++) {
   LimbLegControl sc = new LimbLegControl();
   LimbGaitParams sg = new LimbGaitParams();
   sg.speed = k < 2 ? 1.5 : 0.0; sg.strideMax = 1.8; sg.duty = 0.6; sg.cycleTicks = 30; sg.reachAlong = 8.4; sg.reachSide = 3.0; sg.stride = 1.0; sg.dir = 1;
   sg.along = 3.5; sg.side = 2.0;   // a front-left hip: turning, its stride and yaw its own
   sg.throttle = k % 2 == 0 ? 1.0 : 0.25;
   LimbGaitParams gt = sg;
   for (int t = 0; t < 40; t++) {   // each tick the gait's fresh params (as the BE's); the hip yaw comes up at LimbAdapt#YAW_RATE -
    gt = sg.copy();                 // the control's state the same either way, the throttle scales only what it gives
    sc.turn(15.0, 0.0, 0.0);
    sc.steer(gt);
   }
   st[k] = gt.stride;
   sy[k] = gt.yaw;
  }
  LimbGaitParams sp = new LimbGaitParams();
  sp.spinMax = 20.0; sp.throttle = 0.5; sp.stride = 1.0; sp.rampTicks = 20;
  new LimbLegControl().steer(sp);
  u(st[0] > 0.0 && st[1] == st[0] * 0.25 && st[2] == 1.0 && st[3] == 0.25 && sy[0] != 0.0 && sy[1] == sy[0] * 0.25 && sp.stride == 0.0
    && LimbGait.ramp(sp, 10, -1) == 1.0, "throttle_stride", java.util.Arrays.toString(st) + " yaw " + java.util.Arrays.toString(sy));
  // the lease: 15 ticks since the last packet hold, 16 do not; none yet never
  u(LimbDriveLogic.fresh(100, 85) && !LimbDriveLogic.fresh(100, 84) && !LimbDriveLogic.fresh(100, Long.MIN_VALUE) && LimbDriveLogic.fresh(0, 0),
    "drive_lease", "");
  int W = LimbDriveLogic.W, S = LimbDriveLogic.S, A = LimbDriveLogic.A, D = LimbDriveLogic.D, J = LimbDriveLogic.JUMP, F = LimbDriveLogic.SPRINT;
  int LY = LimbDriveLogic.LYING, ST = LimbDriveLogic.STANDING, WK = LimbDriveLogic.WALKING, SP = LimbDriveLogic.SPINNING, BU = LimbDriveLogic.BUSY;
  StringBuilder bad = new StringBuilder();
  // lying: W / A / D stand it up; S, jump, none: nothing
  int[][] lying = {{0, 0}, {W, 1}, {A, 1}, {D, 1}, {S, 0}, {J, 0}, {W | F, 1}};
  for (int[] k : lying) dc(bad, new LimbDriveState(), k[0], LY, 1.0, k[1] == 1 ? LimbDriveLogic.STAND : LimbDriveLogic.NONE, Double.NaN, "lying " + k[0]);
  // standing: W walks (slow; sprint held: fast), A / D turn on the spot, the jump on its press, S held 20 ticks lies down
  dc(bad, new LimbDriveState(), W, ST, 1.0, LimbDriveLogic.WALK, LimbDriveLogic.CRUISE, "stand W");
  dc(bad, new LimbDriveState(), W | F, ST, 1.0, LimbDriveLogic.WALK, LimbDriveLogic.TOP, "stand W+sprint");
  dc(bad, new LimbDriveState(), W | S, ST, 1.0, LimbDriveLogic.WALK, LimbDriveLogic.CRUISE, "stand W+S");
  dc(bad, new LimbDriveState(), A, ST, 1.0, LimbDriveLogic.SPIN, -LimbDriveLogic.SPIN_RATE, "stand A");
  dc(bad, new LimbDriveState(), D, ST, 1.0, LimbDriveLogic.SPIN, LimbDriveLogic.SPIN_RATE, "stand D");
  dc(bad, new LimbDriveState(), A | D, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand A+D");
  dc(bad, new LimbDriveState(), 0, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand none");
  dc(bad, new LimbDriveState(), F, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand sprint");
  LimbDriveState js = new LimbDriveState();
  dc(bad, js, J, ST, 1.0, LimbDriveLogic.JUMP_UP, Double.NaN, "stand jump press");
  dc(bad, js, J, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand jump held");
  dc(bad, js, 0, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand jump let go");
  dc(bad, js, J, ST, 1.0, LimbDriveLogic.JUMP_UP, Double.NaN, "stand jump again");
  LimbDriveState ps = new LimbDriveState();
  for (int t = 1; t < LimbDriveLogic.PARK_TICKS; t++) dc(bad, ps, S, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand S " + t);
  dc(bad, ps, S, ST, 1.0, LimbDriveLogic.LIE, Double.NaN, "stand S " + LimbDriveLogic.PARK_TICKS);
  LimbDriveState pb = new LimbDriveState();
  for (int t = 1; t < LimbDriveLogic.PARK_TICKS; t++) dc(bad, pb, S, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand S broken " + t);
  dc(bad, pb, 0, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand S let go");
  dc(bad, pb, S, ST, 1.0, LimbDriveLogic.NONE, Double.NaN, "stand S again (counts afresh)");
  // turning on the spot: held on, let go / the other way / W: stop it
  for (int k : new int[] {0, A, W}) {
   LimbDriveState ss = new LimbDriveState();
   dc(bad, ss, D, ST, 1.0, LimbDriveLogic.SPIN, LimbDriveLogic.SPIN_RATE, "spin start");
   dc(bad, ss, D, SP, 1.0, LimbDriveLogic.NONE, Double.NaN, "spin held");
   dc(bad, ss, k, SP, 1.0, LimbDriveLogic.SPIN_STOP, Double.NaN, "spin then " + k);
  }
  // walking: W held - nothing new; let go - throttle 0; again - 1; D - turn 15, let go - 0 (R1: there a step a tick, LAT_JERK);
  // S - stop; no throttle IDLE_TICKS - stop
  double cs = LimbDriveLogic.turnStep(LimbDriveLogic.CRUISE);
  LimbDriveState ws = new LimbDriveState();
  dc(bad, ws, W, ST, 1.0, LimbDriveLogic.WALK, LimbDriveLogic.CRUISE, "walk start");
  dc(bad, ws, W, WK, 1.0, LimbDriveLogic.NONE, Double.NaN, "walk W held");
  dc(bad, ws, W | F, WK, 1.0, LimbDriveLogic.NONE, Double.NaN, "walk sprint (no gear change)");
  dc(bad, ws, 0, WK, 1.0, LimbDriveLogic.THROTTLE, 0.0, "walk let go");
  dc(bad, ws, 0, WK, 0.5, LimbDriveLogic.NONE, Double.NaN, "walk slowing");
  dc(bad, ws, W, WK, 0.4, LimbDriveLogic.THROTTLE, 1.0, "walk W again");
  dc(bad, ws, W | D, WK, 1.0, LimbDriveLogic.TURN, cs, "walk D: one step");
  ds(bad, ws, W | D, WK, 1.0, LimbDriveLogic.TURN_RATE, cs, 27, "walk D");
  dc(bad, ws, W | D, WK, 1.0, LimbDriveLogic.NONE, Double.NaN, "walk D held");
  ds(bad, ws, W | A, WK, 1.0, -LimbDriveLogic.TURN_RATE, cs, 53, "walk A");
  ds(bad, ws, W, WK, 1.0, 0.0, cs, 27, "walk turn let go");
  dc(bad, ws, W | S, WK, 1.0, LimbDriveLogic.NONE, Double.NaN, "walk W+S (W wins)");
  ds(bad, ws, W | D, WK, 1.0, LimbDriveLogic.TURN_RATE, cs, 27, "walk D again");
  dc(bad, ws, D, WK, 1.0, LimbDriveLogic.THROTTLE, 0.0, "walk W let go, D held: slowing");
  ds(bad, ws, D, WK, 0.9, 0.0, cs, 27, "walk W let go, D held: the turn let go too");
  dc(bad, ws, D, WK, 0.8, LimbDriveLogic.NONE, Double.NaN, "walk D held without W: nothing more");
  dc(bad, ws, W | D, WK, 0.7, LimbDriveLogic.THROTTLE, 1.0, "walk W+D again: throttle first");
  ds(bad, ws, W | D, WK, 0.8, LimbDriveLogic.TURN_RATE, cs, 27, "walk W+D again: then the turn");
  // R1 review (11-18): S brakes as letting W go (throttle 0, the turn eased out) and stops once the throttle is at 0
  dc(bad, ws, S, WK, 1.0, LimbDriveLogic.THROTTLE, 0.0, "walk S: throttle 0");
  ds(bad, ws, S, WK, 0.9, 0.0, cs, 27, "walk S: the turn eased out");
  dc(bad, ws, S, WK, 0.5, LimbDriveLogic.NONE, Double.NaN, "walk S: braking");
  dc(bad, ws, S, WK, 0.0, LimbDriveLogic.STOP, Double.NaN, "walk S: stops at no throttle (no IDLE_TICKS wait)");
  LimbDriveState is = new LimbDriveState();
  dc(bad, is, W, ST, 1.0, LimbDriveLogic.WALK, LimbDriveLogic.CRUISE, "idle start");
  dc(bad, is, 0, WK, 1.0, LimbDriveLogic.THROTTLE, 0.0, "idle let go");
  for (int t = 0; t < 30; t++) dc(bad, is, 0, WK, 0.2, LimbDriveLogic.NONE, Double.NaN, "idle throttle not yet 0 " + t);
  for (int t = 1; t < LimbDriveLogic.IDLE_TICKS; t++) dc(bad, is, 0, WK, 0.0, LimbDriveLogic.NONE, Double.NaN, "idle " + t);
  dc(bad, is, 0, WK, 0.0, LimbDriveLogic.STOP, Double.NaN, "idle " + LimbDriveLogic.IDLE_TICKS);
  // a new driver taking over a walking walker (review 11-18): the throttle and turn asked again first (not known), so they
  // match the keys (with what the last driver left - throttle 0, W held - it stepped in place for ever)
  LimbDriveState ts = new LimbDriveState();
  dc(bad, ts, W, WK, 0.3, LimbDriveLogic.THROTTLE, 1.0, "takeover W: throttle");
  dc(bad, ts, W, WK, 0.35, LimbDriveLogic.TURN, 0.0, "takeover W: turn");
  dc(bad, ts, W, WK, 0.4, LimbDriveLogic.NONE, Double.NaN, "takeover W: on");
  dc(bad, new LimbDriveState(), 0, WK, 0.5, LimbDriveLogic.THROTTLE, 0.0, "takeover none: throttle 0");
  dc(bad, new LimbDriveState(), A, SP, 1.0, LimbDriveLogic.SPIN_STOP, Double.NaN, "takeover spinning: stop first");
  // busy (jumping, lying down, slowing to a stop): nothing, whatever the keys
  for (int k : new int[] {0, W, S, A, D, J, W | F}) dc(bad, new LimbDriveState(), k, BU, 1.0, LimbDriveLogic.NONE, Double.NaN, "busy " + k);
  // R1 (user 11-18 「最高挡位至少20m/s」): sprint + W the top gear; walking fast, the turn as LAT_MAX allows
  LimbDriveState fs = new LimbDriveState();
  dc(bad, fs, W | F, ST, 1.0, LimbDriveLogic.WALK, LimbDriveLogic.TOP, "top start");
  dc(bad, fs, W | F | D, WK, 1.0, LimbDriveLogic.TURN, LimbDriveLogic.turnStep(LimbDriveLogic.TOP), "top D: one step");
  ds(bad, fs, W | F | D, WK, 1.0, LimbDriveLogic.turnRate(LimbDriveLogic.TOP), LimbDriveLogic.turnStep(LimbDriveLogic.TOP), 26, "top D: 1.3 s to 3.3 deg/s");
  ds(bad, fs, W | F, WK, 1.0, 0.0, LimbDriveLogic.turnStep(LimbDriveLogic.TOP), 27, "top D let go: 1.3 s back");
  u(bad.length() == 0, "drive_table", bad.toString());
  u(LimbDriveLogic.TOP >= 18.0 && LimbDriveLogic.turnRate(5.0) == LimbDriveLogic.TURN_RATE && Math.abs(LimbDriveLogic.turnRate(23.0) - 3.263) < 0.01
    && LimbDriveLogic.turnRate(0.0) == LimbDriveLogic.TURN_RATE && Math.abs(Math.toRadians(LimbDriveLogic.turnRate(12.0)) * 12.0 - LimbDriveLogic.LAT_MAX) < 1e-9,
    "drive_gears", "top " + LimbDriveLogic.TOP + ", turn at 23 m/s " + LimbDriveLogic.turnRate(23.0));
  u(LimbDriveMath.rate(23.0, 188.0) == 1.0 / 188.0 && LimbDriveMath.rate(5.0, 66.7) == LimbDriveMath.rate(5.0) && LimbDriveMath.rate(1.5, 32.0) == LimbDriveMath.rate(1.5)
    && LimbDriveMath.rate(23.0, Double.POSITIVE_INFINITY) == LimbDriveMath.rate(23.0)
    && LimbDriveMath.rateDown(5.0, 66.7) == LimbGait.ACCEL_SPRINT / 100.0 && LimbDriveMath.rateDown(23.0, 188.0) == LimbDriveMath.BRAKE_TOP / 460.0
    && LimbDriveMath.rateDown(18.0, 150.0) == LimbDriveMath.BRAKE_TOP / 360.0 && LimbDriveMath.BRAKE_TOP <= 2.5
    && LimbDriveMath.rateDown(1.5, 8.0) == LimbDriveMath.rate(1.5) && LimbDriveLogic.turnRate(Double.POSITIVE_INFINITY) == 0.0
    && LimbDriveLogic.turnStep(Double.POSITIVE_INFINITY) == 0.0, "throttle_rate_ramp", "23 m/s: " + 1.0 / LimbDriveMath.rate(23.0, 188.0) / 20.0 + " s");
 }

 /**
  * R1: rows of the decision table while the walking turn slews: {@code keys} must give TURN each tick, each at most
  * {@code step} from the last, reaching {@code to} in {@code ticks} (counting this call's; one tick slack).
  */
 static void ds(StringBuilder bad, LimbDriveState st, int keys, int walker, double thr, double to, double step, int ticks, String row) {
  double[] out = {Double.NaN};
  double was = st.turnSent;
  for (int k = 1; k <= ticks + 1; k++) {
   int got = LimbDriveLogic.decide(st, keys, walker, thr, out);
   if (got != LimbDriveLogic.TURN || Math.abs(out[0] - was) > step + 1e-9) {
    bad.append("[").append(row).append(" tick ").append(k).append(": ").append(got).append(" ").append(out[0]).append("]");
    return;
   }
   was = out[0];
   if (out[0] == to) {
    if (Math.abs(k - ticks) > 1) bad.append("[").append(row).append(": ").append(k).append(" ticks, not ").append(ticks).append("]");
    return;
   }
  }
  bad.append("[").append(row).append(": not at ").append(to).append(" in ").append(ticks + 1).append(" ticks]");
 }

 /** One row of the decision table: {@code keys} on walker state {@code walker} must give {@code want} (and {@code v} unless NaN). */
 static void dc(StringBuilder bad, LimbDriveState st, int keys, int walker, double thr, int want, double v, String row) {
  double[] out = {Double.NaN};
  int got = LimbDriveLogic.decide(st, keys, walker, thr, out);
  if (got != want || !Double.isNaN(v) && out[0] != v) bad.append("[").append(row).append(": ").append(got).append(" ").append(out[0]).append("]");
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
    res = dict(zip(keys, [float(x) for x in f[2:]]))
    g = [l for l in out.stdout.splitlines() if l.startswith("G ")]
    if g:
        gf = g[-1].split()
        res.update(support=float(gf[1]), alternating=int(gf[2]), groupSize=int(gf[3]), fellBack=int(gf[4]), legs=int(gf[5]), duty=float(gf[6]),
                   phases=gf[7])
    a = [l for l in out.stdout.splitlines() if l.startswith("A ")]
    if a:
        res.update(zip(["arch", "standH", "standOut", "hMin", "hMax", "size"], [float(x) for x in a[-1].split()[1:]]))
    z = [l for l in out.stdout.splitlines() if l.startswith("Z ")]
    if z:
        res.update(zip(["spinMax", "spinCycle"], [float(x) for x in z[-1].split()[1:]]))
    lo = [l for l in out.stdout.splitlines() if l.startswith("L ")]
    if lo:
        res.update(zip(["lossTilt", "lossH", "tiltEnd", "hEnd", "lossMargin", "touchVy", "hOff", "hFold", "hold", "holdBroke"], [float(x) for x in lo[-1].split()[1:]]))
    xr = [l for l in out.stdout.splitlines() if l.startswith("X ")]
    if xr:
        res.update(zip(["repTilt", "repHMax", "repLoadMin"], [float(x) for x in xr[-1].split()[1:]]))
    y = [l for l in out.stdout.splitlines() if l.startswith("Y ")]
    if y:
        res.update(zip(["t360", "yawStop", "yawStood"], [float(x) for x in y[-1].split()[1:]]))
    h = [l for l in out.stdout.splitlines() if l.startswith("H ")]
    if h:
        res.update(zip(["tLow", "vHeld", "tHigh", "thrZero", "thrUp"], [float(x) for x in h[-1].split()[1:]]))
    q = [l for l in out.stdout.splitlines() if l.startswith("Q ")]
    if q:
        res.update(zip(["qHip", "qKnee", "qAnkle"], [float(x) for x in q[-1].split()[1:]]))
    p = [l for l in out.stdout.splitlines() if l.startswith("P ")]
    if p:
        pk = ["pMin", "pMax", "tMin", "tMax", "pitchAsk", "rollMax", "pMean", "rise", "air", "depth", "jumpTilt", "jumpDrift", "endRise",
              "jumpSecs", "loadG", "planRise", "poseAmp", "airPlan", "landPlan"]
        res.update(zip(pk, [float(x) for x in p[-1].split()[1:]]))
    return res, out.stdout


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
    # R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」)
    ("pitch ignored (the legs' plane level)", "limb/LimbAdapt.java", "double p = Double.isFinite(pitch) ? pitch : 0.0;", "double p = 0.0;",
     ["pitchup", "rockdown"]),
    ("the feet dragged along as the body pitches (no lean)", "limb/LimbPose.java", "return Double.isFinite(h) && Double.isFinite(slope) ? -h * slope : 0.0;",
     "return 0.0;", ["pitchup", "pitchdown", "rockdown"]),
    ("the levelling holds the hips to the pitch at the feet", "limb/LimbAdapt.java",
     "double tiltHip = known && Double.isFinite(planeHip) ? ref - planeHip : tilt;", "double tiltHip = tilt;", ["pitchup", "pitchdown"]),
    ("a pitched walk's feet run along the body, not the ground", "limb/LimbGait.java",
     "f[1] -= (Double.isFinite(g.pitch) ? g.pitch : 0.0) * f[0];", "", ["pitchwalk", "pitchrun", "rockwalk"]),
    ("the hip yaw flips as fast as the servo turns", "limb/LimbAdapt.java", "YAW_RATE = 90.0;", "YAW_RATE = 1.0e9;", ["pitchslow"]),
    ("the landing does not give way (legs held stretched)", "limb/LimbLegControl.java",
     "if (Double.isFinite(reach) && reach + LimbPose.PRESS_LAND + lead < hh) {", "if (false) {", ["jump", "jumplag", "jumphigh"]),
    ("the landing reads the reach a tick late (no lead)", "limb/LimbPose.java", "LAND_LEAD = 0.05;", "LAND_LEAD = 0.0;", ["jumplag", "jump", "jumphigh"]),
    ("a pitch move's legs held to their stale reaches (no wider band)", "limb/LimbPose.java", "REACH_BAND = 0.35;", "REACH_BAND = 0.0;",
     ["rocklag", "pitchlag"]),
    # R3d (user 11-17 「做双足和4足6足8足和更多足的 … 无论怎么搭建 系统自动自适应控制」)
    ("the gait's support reckoned around the hips' centroid, not the mass", "limb/LimbWalkPlan.java",
     "ca = (com[0] - cx) * f[0] + (com[1] - cz) * f[2];", "ca = 0.0;", ["mid", "front", "five"]),
    ("every crawl one leg at a time (no mirror pairs)", "limb/LimbSupport.java", "return w != null && w[n] >= PAIR_MIN ? 2 : 1;", "return 1;",
     ["octcrawl", "wide", "octtight"]),
    ("a released turn cut at once to the heading hold's rate", "limb/LimbLegControl.java", "uMax, asked || unwinding);", "uMax, asked);", ["octstop"]),
    ("a long walker's turn rate changes as fast as the quadruped's", "limb/LimbAdapt.java", "TURN_REACH_POW = 1.0;", "TURN_REACH_POW = 0.0;",
     ["octcrawlturn", "octtight"]),
    # R3e (user 11-17, the reference picture's arched leg; 「那就尝试额外做一个关节方块」)
    ("a wide-angle ankle walks as a plain three-link leg (never arched)", "limb/LimbLeg.java", "this.arched = band != null;", "this.arched = false;",
     ["archstand"]),
    ("the arched knee never bends the other way (the ±150 ankle closes high under the hip)", "limb/LimbLeg.java",
     "double b0 = -ARCH_THIGH - ARCH_SHANK, lo = -Math.toRadians(170.0), hi = Math.toRadians(170.0)",   # (R3h: the stand's shank ARCH_SHANK below level)
     "double b0 = -ARCH_THIGH - ARCH_SHANK, lo = Math.toRadians(1.0), hi = Math.toRadians(170.0)",
     ["units", "archsteep", "archhill"]),
    ("a turn swings every foot standing out about its hip (the trot's diagonals off the mass)", "limb/LimbGait.java",
     "TURN_OUT_FREE * leg.size());", "Double.POSITIVE_INFINITY);", ["archstop", "archturn", "units"]),   # (R3h: + units turn_about_arch)
    ("a jump's push stretches the legs as far as they reach", "limb/LimbPose.java", "Math.min(JUMP_UP_SHARE * r, Double.isFinite(hi) ? hi : 0.0)",
     "Math.min(1.0e9 * r, Double.isFinite(hi) ? hi : 0.0)", ["archjump"]),
    # R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」)
    ("a turn on the spot walks the plain gait (a stride along a yawed leg turns no body on the spot)", "limb/LimbGait.java",
     "if (walking && g.spinMax > 0.0) {", "if (false) {", ["spinquad"]),
    ("a turn on the spot's swing follows the arc (its yaw flips past the hip's line)", "limb/LimbGait.java",
     "if (t < duty || turn == 0.0 && outFrom == outTo && shFrom == shTo) {", "if (true) {", ["spinquad", "units"]),
    ("the feet do not step out to turn on the spot", "limb/LimbWalkPlan.java", "SPIN_OUT = 0.3,", "SPIN_OUT = 0.0,", ["spinquad"]),
    ("a turn on the spot about the hips' centroid (not the centre of mass)", "limb/LimbWalkPlan.java",
     "ca = (com[0] - cx) * f[0] + (com[1] - cz) * f[2];", "ca = 0.0;", ["spinfront", "spinmid"]),
    ("a spinning foot's landing sampled where the body was (not where it will have turned)", "limb/LimbGait.java",
     "double ahead = Double.isFinite(secondsLeft) && secondsLeft > 0.0 ? rate * secondsLeft : 0.0;", "double ahead = 0.0;", ["units"]),
    ("every walker turns on the spot as fast as the quadruped (no arc cap)", "limb/LimbWalkPlan.java",
     "p.spinMax = Double.isFinite(arc) ? Math.min(SPIN_RATE, arc / (duty * cycle / 20.0)) : SPIN_RATE;", "p.spinMax = SPIN_RATE;", ["units"]),
    ("a turn on the spot always on its shortest cycle (not by the rate asked)", "limb/LimbWalkPlan.java",
     "double secs = Double.isFinite(arc) && asked > 0.0 ? SPIN_SHARE * arc / (duty * asked) : least;", "double secs = least;", ["units"]),
    ("a crawl's spin swing as short as its duty makes it", "limb/LimbWalkPlan.java", "SPIN_SWING = 0.28,", "SPIN_SWING = 0.0,", ["units", "spinmid"]),
    ("a turn on the spot stops in one cycle (feet still stepped out when the legs stand: dragged in, slipping)", "limb/LimbWalkPlan.java",
     "p.rampTicks = 2.0 * cycle;", "p.rampTicks = cycle;", ["spinstop"]),
    ("a spinning foot's foothold as narrow as a walk's (its sole over an edge)", "limb/LimbAdapt.java", "SPIN_HOLD_STEPS = 2;", "SPIN_HOLD_STEPS = 1;",
     ["units", "archspinstep"]),
    # R3g (LIMB-4 11-17: a quadruped down to three legs rolled onto its back)
    ("lying down keeps the legs' height (they push the tipping body over)", "limb/LimbLegControl.java",
     "\t\tjump(g, h, false, reach, Double.NaN, 0.0, leg);\n\t}\n\n\t/** Puts the kept control", "\t\tapply(g);\n\t}\n\n\t/** Puts the kept control",
     ["lostlong", "losttrot"]),   # (R3i: loststand stands on three now)
    ("lying down as slow as a stand (the body tips far toward the lost corner while high)", "limb/LimbPose.java", "LIE_RATE = 3.0;", "LIE_RATE = 1.0;",
     ["lostlong", "losttrot", "lostarchtrot"]),   # (R3i: loststand / lostarch stand on three now)
    ("lying down at an even rate (the body still falling when the feet come off)", "limb/LimbPose.java",
     "return from + (to - from) * (1.0 - (1.0 - s) * (1.0 - s));", "return from + (to - from) * s;", ["units"]),
    ("the stand's margin about the hips' centroid (not the ship's centre of mass)", "limb/LimbWalkPlan.java",
     "return LimbSupport.margin(x, z, null, known ? com[0] : cx, known ? com[1] : cz);", "return LimbSupport.margin(x, z, null, cx, cz);", ["units"]),
    ("the stand's margin with the feet under the hips (not out along their legs)", "limb/LimbWalkPlan.java",
     "\t\t\tdouble out = legs[i].standOut(hips[i][1] - ground);", "\t\t\tdouble out = 0.0;", ["units"]),
    ("an arched leg walks as big as its length", "limb/LimbLeg.java", "return arch() ? standHeight() / LimbGait.HEIGHT : length();", "return length();",
     ["units", "archsprint"]),
    ("a slope taken up past an arched leg's fold room (the body stays level)", "limb/LimbAdapt.java",
     "return h - lo < hi - h ? Math.min(r, 2.0 * (h - lo - room)) : r;", "return r;", ["units"]),
    ("an arched leg stands up all joints at once (hip and knee there long before the ankle)", "limb/LimbPose.java",
     "if (Math.abs(targets[4] - values[4]) > ARCH_FOLD_FIRST) {", "if (false) {", ["archrise", "units"]),   # (R3h: + units fold_first_arch)
    # R3h (user 11-18 「我要求改成130度 无非就是让玩家自己正放反放铰链」)
    ("a wide joint bends both ways (no up / down)", "limb/LimbKinematics.java",
     "return w == WIDE_UP ? 0.0 : w != 0 ? -PITCH_WIDE : -PITCH_MAX;", "return w != 0 ? -PITCH_WIDE : -PITCH_MAX;", ["units"]),
    ("a leg with its wide joint the wrong way round is let stand / walk", "limb/LimbLeg.java",
     "if (q[k] < lo[k] - 0.5 || q[k] > hi[k] + 0.5) {", "if (false) {", ["units"]),
    ("the arched stand's shank level (the ankle at its 130 limit as it stands)", "limb/LimbLeg.java",
     "ARCH_SHANK = Math.toRadians(10.0);", "ARCH_SHANK = Math.toRadians(0.0);", ["units"]),
    # R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」)
    ("no move over the feet left (a quadruped down to three lies down, as R3g)", "limb/LimbWalkPlan.java",
     "\t\treturn best;\n\t}\n\n\t/** R3i: every foot can be held", "\t\treturn null;\n\t}\n\n\t/** R3i: every foot can be held", ["units", "loststand"]),
    ("the move over the feet left eased in (too late: the far foot off, the body tips toward the lost corner)", "limb/LimbPose.java",
     "\t\treturn 1.0 - (1.0 - s) * (1.0 - s);", "\t\treturn s * s * (3.0 - 2.0 * s);", ["units", "loststand"]),
    ("a standing foot never held off its stand point (the move never happens)", "limb/LimbGait.java",
     "\t\t\tf[0] += g.holdAlong;", "\t\t\tf[0] += 0.0;", ["units", "loststand"]),
    ("a moving body's mass taken where it is (no capture point)", "limb/LimbWalkPlan.java", "double on = Math.sqrt(h / 9.81);",
     "double on = 0.0;", ["units", "lostslowfront"]),
    ("a body moving fast tries to stand on three (no speed cap)", "limb/LimbWalkPlan.java", "if (Math.hypot(vel[0], vel[1]) > HOLD_SPEED_MAX) {",
     "if (false) {", ["units", "lostrun"]),
    ("a stand on three that leans on never lies down (no fall-back)", "limb/LimbWalkPlan.java", "HOLD_TILT_MAX = 8.0;", "HOLD_TILT_MAX = 1000.0;",
     ["lostholdbreak"]),
    # LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」; the card's three)
    ("the throttle not on the walk's stride (the speed never follows it)", "limb/LimbLegControl.java",
     "g.stride = s[0] * thr;", "g.stride = s[0];", ["units", "throttle"]),
    ("the lease never runs out (keys held for ever after a driver goes)", "limb/LimbDriveLogic.java", "return lastTick >= now - LEASE_TICKS;",
     "return true;", ["units"]),
    ("W standing does not start the walk", "limb/LimbDriveLogic.java", "\t\t\t\tif (go) {", "\t\t\t\tif (false) {", ["units"]),
    # R1
    ("the walking turn not limited by speed (15 deg/s at 23 m/s rolled over)", "limb/LimbDriveLogic.java",
     "Math.min(TURN_RATE, Math.toDegrees(LAT_MAX / speed))", "TURN_RATE", ["units"]),
    ("the top gear's throttle at the run's acceleration (15 s to stop)", "limb/LimbDriveMath.java", "Math.max(r, 1.0 / rampTicks)", "r",
     ["units", "throttletop"]),
    # R1 review (11-18)
    ("the top gear braking at the cruise's 3 m/s² (with the server's jitter 18-28 deg leant)", "limb/LimbDriveMath.java",
     "speed > LimbDriveLogic.CRUISE + 1.0e-6 ? BRAKE_TOP : LimbGait.ACCEL_SPRINT", "LimbGait.ACCEL_SPRINT", ["units", "topstopjit5", "topstopjitb1"]),
    ("a small walk braking at the faster rates (an arched walker creeps 0.36 m/s for 3.1 s)", "limb/LimbDriveMath.java",
     "if (!(Double.isFinite(speed) && speed > BRAKE_SLOW + 0.01)) {", "if (false) {", ["units", "throttleturnarch"]),
    ("S stops a walk at once (the gait's own stop, slower than letting go)", "limb/LimbDriveLogic.java",
     "				double want = go ? 1.0 : 0.0;\n				if (want != st.throttleSent) {", "				if (brake) {\n					return STOP;\n				}\n				double want = go ? 1.0 : 0.0;\n				if (want != st.throttleSent) {", ["units"]),
    ("the walking turn asked at once (real game 23 m/s: 10.9 / 13.5 deg leant in and out)", "limb/LimbDriveLogic.java",
     "double rate = slew(st.turnSent, go ? turn * turnRate(st.gearSpeed) : 0.0, turnStep(st.gearSpeed));",
     "double rate = go ? turn * turnRate(st.gearSpeed) : 0.0;", ["units"]),
]
# LIMB-5: walks asked by command (no driver, the throttle 1) must be as before bit for bit: these cases' whole output against
# the same build with the ramp as it was (no throttle) - a turn, the run, a stop, an arched walk, a turn on the spot
BITWISE = ("walk3", "turn3", "run3", "stop", "archwalk", "spinquad")
SPEED = {"pitchwalk": 2.0, "pitchslow": 0.1, "pitchrun": 5.0, "rockwalk": 1.0, "trot": 0.8, "crawl": 0.5, "slowcrawl": 0.3, "slow": 0.3, "heavy": 0.8, "risewalk": 0.8, "fast": 2.0, "run": 5.0, "run3": 5.0,
         "overspeed": 30.0, "sprint": 23.0, "sprintstop": 23.0, "steep": 1.0, "turn3": 1.5, "turnrough": 1.0, "turnstop": 1.5, "walk3": 1.0, "slowwalk3": 0.1, "slowcrawl3": 0.1, "slowturn": 0.2, "tightturn": 0.5, "hill": 1.0, "hillslow": 0.8, "hillfast": 1.6, "logs": 1.0, "rough": 1.0,
         "forest": 1.0, "forestfast": 1.3}
TERRAIN = ("hill", "hillslow", "hillfast", "logs", "rough", "forest", "forestfast", "steep",
           "archhill", "archlogs", "archrough", "archforest", "archsteep")   # R3e: the arched walker
# 1:2 stairs (terrain=steep) at 1.0 m/s: offline the walker crosses them but rolls up to ~13 deg once and scrapes a step with a
# belly corner for a few ticks; at 1.3 it veers (yaw 30 deg), at 0.6 it rolls over - the edge of what its legs take up with
# room to lift (card §9). Gated: crosses, never over, the body up, a belly scrape of at most half a second.
STEEP_BELLY = 10
TURN = {"turn3": (15.0, 5.0), "turnrough": (12.0, 10.0), "archturn": (15.0, 3.0), "archturnrough": (12.0, 10.0)}   # asked deg/s from second
# R2 real game: a turn ended (straight on asked) turned on by up to 20 deg (LimbHeading#ask); asked deg/s from second, straight
# on from second; the most it may turn on past where it was when asked (deg), and how near that it ends up
TURNSTOP = {"turnstop": (15.0, 5.0, 13.0), "archstop": (15.0, 3.0, 13.0)}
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


# R3e: the arched walker's terrain variants - each course at 3 speeds and 2 masses (offline: see the card's section 14)
ARCH_VARIANT_TERRAINS = (("hill", 75, 1.0), ("logs", 60, 1.0), ("forest", 60, 1.0), ("rough", 60, 1.0), ("steep", 60, 1.0))
ARCH_VARIANTS_MIN = 0.9


def variants(javac, java, legs="legs3"):
    """{passed, total, failed (terrain@speed: count)} of the terrain variants (OUT's build), four at a time (R3e: legs
    "legsarch" - the arched walker's set)."""
    from concurrent.futures import ThreadPoolExecutor
    if legs == "legsarch":
        cs = [(t, b, round(b * f, 3), m, secs) for t, secs, b in ARCH_VARIANT_TERRAINS for f in (0.85, 1.0, 1.15) for m in (30000, 51000)]
    else:
        cs = [(t, b, round(b * f, 3), m, secs) for t, secs, b in VARIANT_TERRAINS for f in (0.85, 0.925, 1.0, 1.075, 1.15)
              for m in (30000, 37000, 44000, 51000)]

    def one(c):
        t, b, v, m, secs = c
        res, _ = run(javac, java, ["standwalk", "2", str(v), str(m), str(secs), legs, "terrain=" + t])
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
    rough = name in ("turnrough", "archturnrough")
    tilt = 25.0 if rough else 8.0
    return (s["yaw"] > rate * secs / 3.0 and s["belly"] == 0 and s["tiltAll"] < tilt and s["minAbove"] > 2.0
            and (rough or (s["lag"] < 1.0 and s["slip"] < 4.0)))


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


# R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」): {name: asked pitch (deg, after the clamp: the stand's PITCH_CAP 20,
# a walk's PITCH_WALK_CAP 10)}
PITCH = {"pitchup": 12.0, "pitchdown": -20.0, "pitchlag": -20.0, "pitchwalk": -10.0, "pitchslow": -8.0, "pitchrun": 8.0,
         "archpitchup": 12.0, "archpitchdown": -15.0}
ROCKS = {"rockdown": -1, "rockup": 1, "rocklag": -1, "rockwalk": -1}
JUMPS = ("jump", "jumplag", "jumphigh", "jumpheavy", "jumppitched", "jump2", "archjump", "archjumphigh")
CASE_ARGS = {}   # the case table, for the gates that read a case's options (main fills it)


def pitch_ok(s, name):
    """R3c: the body holds the pitch asked within 1 deg over the case's last 5 s (at most 2.5 past it on the way), rolls
    under 1 deg standing / 4 walking, never on its belly; standing it stays where it stood (0.3 block) with its feet planted
    (slip < 2.5 m/s); walking it walks as a walk does (0.5-1.5 of the speed - a 0.1 m/s walk makes 0.14 level too -,
    straight - sideways under a block or 15% of the way, the slow walks' gate: level at 0.1 m/s 0.65 -, foot slip < 4)."""
    want = PITCH[name]
    ok = abs(s["pMean"] - want) < 1.0 and abs(s["poseAmp"] - want) < 1e-6 and s["belly"] == 0 and s["minAbove"] > 3.5
    ok = ok and (s["pMax"] < want + 2.5 if want > 0 else s["pMin"] > want - 2.5)
    if SPEED.get(name) is None:
        return ok and s["rollMax"] < 1.0 and math.hypot(s["walked"], s["drift"]) < 0.3 and s["slip"] < 2.5
    v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
    return (ok and s["rollMax"] < 4.0 and 0.5 * SPEED[name] < v < 1.5 * SPEED[name] and abs(s["drift"]) < max(1.0, 0.15 * s["walked"])
            and abs(s["yaw"]) < 10.0 and s["slip"] < 4.0)


def rock_ok(s, name):
    """R3c: a rock goes its amplitude (ROCK_DEFAULT 12; walking at most PITCH_WALK_CAP 10) each way within 2 deg, the asked way
    first (rockdown 前俯后仰: nose down first), and ends level (1 deg); standing it stays where it stood, walking it walks
    on (roll < 4). With the control behind the body (rocklag, 0.15 s) within 2.5 deg, as the real client's gate: offline
    14.2 / 12.8 (without the wider band, REACH_BAND: 10.6 / 5.1)."""
    first = ROCKS[name]
    a = s["poseAmp"]
    tol = 2.5 if "lag=" in " ".join(CASE_ARGS.get(name, [])) else 2.0   # the control behind the body: as the real client's gate
    ok = abs(s["pMin"] + a) < tol and abs(s["pMax"] - a) < tol and abs(s["pMean"]) < 1.0 and s["belly"] == 0
    ok = ok and ((s["tMin"] < s["tMax"]) if first < 0 else (s["tMax"] < s["tMin"]))
    if SPEED.get(name) is None:
        return ok and s["rollMax"] < 1.0 and math.hypot(s["walked"], s["drift"]) < 0.3 and s["slip"] < 2.5
    v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
    return ok and s["rollMax"] < 4.0 and 0.6 * SPEED[name] < v < 1.3 * SPEED[name] and s["slip"] < 4.0


def jump_ok(s, name):
    """R3c: the jump rises at least 0.85 of its plan (and plans what was asked unless the legs' room cut it), all feet off the
    ground at least 0.4 s, comes down straight (tilt within 5 deg of where it stood - jumppitched stood 10 nose down, roll
    < 2), where it stood (0.3 block; jumppitched: the legs push along the body's down, nose down it leaps forward - 0.98
    offline, gated under 1.5), no foot driven past 0.5 into the ground (LimbFootContact#MAX_DEPTH 0.8: past it the foot
    holds nothing; 0.2 when the control sees the body as it is - the landing reads the reach a tick ahead, LAND_LEAD: 0.23
    without), every foot's force from the top of its ground only (the body's weight times at most 4.05: PEAK on every foot -
    no foot pressed in deep enough to meet a column's side, offline without LAND_LEAD 6.7 with the control 6 steps behind),
    no bounce (in the air at most 0.3 s longer than planned: offline with the legs held stretched it hopped again, 1.3 s for
    0.89), never on its belly, and stands again at its height (0.2) once the landing is over - by itself, within 1.5 s of the
    planned touch-down (held stretched: only at the jump's timeout, 6.6 s)."""
    pitched = name == "jumppitched"
    deep = 0.45 if "lag=6" in " ".join(CASE_ARGS.get(name, [])) else 0.2
    # a pitched body pushes along its tilted down and its longest leg is already near its reach: it rises less (offline nose
    # down 5 deg 0.91 of the plan, 10 deg 0.71; level 0.95) - gated at 0.65 pitched
    least = 0.65 if pitched else 0.85
    return (s["rise"] >= least * s["planRise"] and s["planRise"] > 0.9 and s["air"] >= 0.4 and s["depth"] < deep and s["loadG"] <= 4.05
            and s["air"] < s["airPlan"] + 0.3 and 0 < s["jumpSecs"] < s["landPlan"] + 1.5
            and s["jumpTilt"] < (15.0 if pitched else 5.0) and s["rollMax"] < 2.0 and s["jumpDrift"] < (1.5 if pitched else 0.3)
            and s["belly"] == 0 and abs(s["endRise"]) < 0.2 and s["minAbove"] > 2.0)


# R3d: {name: ((alternating, lifting with the first, fell back from a trot), gate, what)} - gate "walk" (plain_ok), "slow"
# (straight, under way: AGILE's), ("turn", least deg, slip gated), ("tight", least deg: the corners slip by design, as
# tightturn), ("stop", least deg before straight on, most on past it). Offline (friction shared, LimbFootContact#frictionShare):
# hex 1 m/s tripod tilt 0.7, 3 m/s 0.6; hex crawl one at a time; oct / wide crawl in mirror pairs (yaw 0.00); five trots
# 2 + 3; mid falls back to a crawl (tilt 7.3); hex turn 86 deg, oct 83; oct crawl turning slid its feet 4.4 m/s with the
# quadruped's turn rate change, 3.0 with LimbAdapt#turnSlew; oct stop: 38 turned, on 4.4 past (2.2 at the quadruped's rate
# change, feet 3.5 m/s, tilt 2.3)
LEGS = {"hex": ((1, 3, 0), "walk", "trots on tripods"), "hexrun": ((1, 3, 0), "walk", "trots on tripods at 3 m/s"),
        "hexcrawl": ((0, 1, 0), "walk", "crawls one leg at a time"), "hexmid": ((1, 3, 0), "walk", "middle legs facing back: tripods"),
        "hexslow": ((1, 3, 0), "slow", "0.1 m/s: under way, within 15 deg of straight"), "oct": ((1, 4, 0), "walk", "trots four and four"),
        "octcrawl": ((0, 2, 0), "walk", "crawls in mirror pairs"), "wide": ((0, 2, 0), "walk", "eight legs on a short body: pairs"),
        "five": ((1, 2, 0), "walk", "trots two and three"), "mid": ((0, 1, 1), "walk", "a leg on the centre line: crawls instead"),
        "front": ((0, 1, 0), "walk", "legs on the front half: crawls"), "hexturn": ((1, 3, 0), ("turn", 60.0), "turns at least 60 deg"),
        "octturn": ((1, 4, 0), ("turn", 70.0), "turns at least 70 deg"), "octtight": ((1, 4, 0), ("turn", 80.0), "0.5 m/s, turns at least 80 deg, the feet slip < 4 (the turn's start)"),
        "octcrawlturn": ((0, 2, 0), ("turn", 60.0), "crawling, turns at least 60 deg, the feet slip < 4"),
        "octstop": ((1, 4, 0), ("stop", 35.0, 6.0), "turns at least 35 deg, then straight on: on at most 6 past")}
# R3e: the arched walker on six legs (the R3d hexapod's body)
LEGS.update({"archhex": ((1, 3, 0), "walk", "arched: trots on tripods"), "archhexcrawl": ((0, 1, 0), "walk", "arched: crawls one leg at a time"),
             "archhexturn": ((1, 3, 0), ("turn", 60.0), "arched: turns at least 60 deg")})
SPEED.update({"archhex": 1.0, "archhexcrawl": 0.5, "archhexturn": 1.0})
SPEED.update({"hex": 1.0, "hexrun": 3.0, "hexcrawl": 0.5, "hexmid": 1.0, "hexslow": 0.1, "oct": 1.0, "octcrawl": 0.5, "wide": 0.5, "five": 1.0,
              "mid": 0.5, "front": 0.5, "hexturn": 1.0, "octturn": 1.0, "octtight": 0.5, "octcrawlturn": 0.5, "octstop": 1.5})


def legs_ok(s, name, stand_h):
    """R3d: the gait LEGS expects (alternating, group size, fell back), then its gate - up, level (tilt < 8), belly clear,
    over 4 blocks up, the joints keep up, under way (a third of the speed; turning a fifth)."""
    gait, gate = LEGS[name][0], LEGS[name][1]
    if (s.get("alternating"), s.get("groupSize"), s.get("fellBack")) != gait:
        return False
    if gate == "walk":
        return plain_ok(s, name, stand_h)
    v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
    # under way: a third of the speed; turning a fifth (a turn slows the walk - the outer legs' strides, LimbAdapt#fit)
    ok = s["tiltAll"] < 8.0 and s["belly"] == 0 and s["minAbove"] > 4.0 and s["lag"] < 1.0 and v > SPEED[name] / (3.0 if gate == "slow" else 5.0)
    if gate == "slow":
        # (0.1 m/s on a long walker: the heading hold turns at most tan(PATH_MAX) v / (reach along + tan reach side) - 0.4 deg/s
        # for the hexapod (the quadruped 0.57) - and the walk wanders about as fast either way: offline 26 s, the same walk
        # with a turn rate forced to 0 / +-0.2 / +-0.4 deg/s ended -3.5 / +6.5 / -4.4 / +6.6 / -9.6 / +4.2 deg; card 13)
        return ok and abs(s["yaw"]) < 15.0 and abs(s["drift"]) < 1.0
    if gate[0] == "turn":
        return ok and s["yaw"] >= gate[1] and s["slip"] < 4.0
    if gate[0] == "tight":
        return ok and s["yaw"] >= gate[1]
    return ok and s["yawAsk"] >= gate[1] and s["overshoot"] < gate[2] and abs(s["yaw"] - s["yawAsk"]) < SETTLE and s["slip"] < 4.0


# R3e (user 11-17, the reference picture: 「能不能做到图1的这种形状或者说姿态」, 「那就尝试额外做一个关节方块」): the
# arched leg - thigh 2, shank 3, foot link 5 off the wide-angle ankle (legsarch) - on the test quadruped's body. It stands
# arched (the shank level, the foot link coming back in under the body at ARCH_TILT 42 deg, the ankle past a plain joint's
# 90) and walks as big as it stands high (LimbLeg#size). Offline: stands 5.13 (5.09 the body), walks 1 m/s tilt 0.4,
# 3 m/s 1.4, 6 m/s 1.2, crawls 0.5 m/s 1.5; terrain / turning / pitch / jumps in TERRAIN / TURN / TURNSTOP / PITCH / JUMPS.
ARCH = {"archstand": "stand", "archrise": "rise", "archwalk": "walk", "archrun": "walk", "archsprint": "walk", "archcrawl": "walk"}
ARCH_FOOT = 42.0   # LimbLeg#ARCH_TILT (deg)
SPEED.update({"archwalk": 1.0, "archrun": 3.0, "archsprint": 6.0, "archcrawl": 0.5, "archturn": 1.0, "archturnrough": 1.0, "archstop": 1.5,
              "archhill": 1.0, "archlogs": 1.0, "archrough": 1.0, "archforest": 1.0, "archsteep": 1.0})


def arch_ok(s, name):
    """R3e: the leg is arched (LimbLeg#arch); standing - the body at the legs' stand height (0.3), level, the foot links
    ARCH_FOOT off straight down (6), the ankle past 95 (only a wide-angle joint goes there), the knee 30-60 (the stand's
    45); walking - as a walk does (0.6-1.3 of the planned speed, tilt < 8, never on its belly nor a block under its stand,
    straight, the joints keep up, foot slip < 4)."""
    if s.get("arch") != 1.0:
        return False
    h = s["standH"]
    if ARCH[name] == "rise":
        # from its belly (legs straight out; it starts on it): stands up without being thrown up (as risewalk: under the
        # stand + 0.6), level
        return s["maxH"] < h + 0.6 and abs(s["maxH"] - h) < 0.6 and s["tilt"] < 2.0
    if ARCH[name] == "stand":
        return (abs(s["minH"] - h) < 0.3 and abs(s["maxH"] - h) < 0.3 and s["tilt"] < 1.0 and abs(s["footTilt"] - ARCH_FOOT) < 6.0
                and s["qAnkle"] < -95.0 and 30.0 < s["qKnee"] < 60.0)
    v = s["walked"] / s["walkSecs"] if s["walkSecs"] > 0 else 0.0
    ref = min(SPEED[name], s["planSpeed"]) if s["planSpeed"] > 0 else SPEED[name]
    return (0.6 * ref < v < 1.3 * ref and s["tilt"] < 8.0 and s["belly"] == 0 and s["minH"] > h - 1.0 and abs(s["drift"]) < 0.15 * max(1.0, s["walked"])
            and abs(s["yaw"]) < 10.0 and s["lag"] < 1.0 and s["slip"] < 4.0)


# R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」): a turn on the spot from standing, asked two seconds into the walk -
# {name: (kind, limit)}: "full" a full circle within limit s of the ask (the quadrupeds: 24 deg/s asked, 360 in ~15 s), level,
# in its place; "share" (longer walkers, one leg at a time) at least limit of what its legs allow (LimbWalkPlan#spinMax),
# level, in its place; "stop" turns on at most limit deg after the stop (its two-cycle ramp down) and stands; "rough" (a terrace's edge, 1-block
# bumps under its feet) never down, tilt under limit, turning. Offline: the quadrupeds 360 in 15.2 s (24) / 14.1 (30), tilt 0,
# slip 3.1, 12° on after the stop; hexapod 19, octopod 16, five legs 25 deg/s at most, slip 3-4; one leg at a time (a leg on the centre line, legs
# on the front half) 12 deg/s, tilt 2-3; on the terrace tilt 3-7 (the quadruped slid 3 blocks at 24), on bumps 13.
SPINS = {"spinquad": ("full", 16.0), "spinfast": ("full", 14.5), "spinleft": ("full", 16.0), "spintwo": ("full", 16.0), "spinarch": ("full", 16.0),
         "spinheavy": ("full", 16.0), "spinlag": ("full", 16.0), "spinstop": ("stop", 15.0),
         "spinhex": ("share", 0.7), "spinoct": ("share", 0.7), "spinfive": ("share", 0.7), "spinmid": ("share", 0.6), "spinfront": ("share", 0.6),
         "spinstep": ("rough", 10.0), "spinstepslow": ("rough", 10.0), "archspinstep": ("rough", 10.0), "spinpit": ("rough", 10.0), "spinbumps": ("rough", 20.0)}


# LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): a driver's throttle on a walk - 1 -> 0 -> 1 (thr=0@a,1@b): at 0 the
# walker is under 0.2 m/s within a second and stays so, asked back to 1 it is at 0.8 of the plan's speed within the case's
# seconds (the card: 1.5 m/s, 3 s; at 5 m/s the throttle itself takes 3.3 s at the gait's acceleration), never past 10°.
# {name: (seconds to under 0.2 m/s for good, the most from a second on, seconds back to 0.8 of the speed)}; the card's are the
# straight ones; let go while turning, the arched walker steps its feet back under the hips creeping 0.15-0.25 m/s for 1.75 s
# (in the game the walk stops half a second after the throttle reached 0 - LimbDriveLogic#IDLE_TICKS)
THROTTLES = {"throttle": (1.0, 0.2, 3.0), "throttlearch": (1.0, 0.2, 3.0), "throttlerun": (1.0, 0.2, 5.0), "throttleturn": (1.0, 0.2, 3.0),
             "throttleturnarch": (2.0, 0.3, 3.0), "throttletop": (1.0, 0.2, 8.5),
             "cruiseturnstop": (1.0, 0.2, None), "cruiseturnstoparch": (1.0, 0.2, None), "topturnstop": (3.0, 0.7, None),
             **{f"topstopjit{k}": (3.0, 0.7, None) for k in range(1, 13)}, **{f"topstopjitb{k}": (3.0, 0.7, None) for k in range(1, 13)}}
# R1 notes: throttleturnarch braked at R1's rate (0.5 s from 1.5 m/s) crept 0.36 m/s for 3.1 s and its gate was loosened to
# (3.5, 0.4) without a word on the card - the R1 review (11-18) put it back to (2.0, 0.3): a walk of 1.5 m/s or slower brakes as
# R0 (LimbDriveMath#BRAKE_SLOW); the driver's own gears (cruiseturnstop*) settle within 0.5 s. topturnstop: braking from 18 m/s out of a turn the
# body follows the throttle (3 m/s²), then slides on at up to 0.5 m/s for 1.4 s (straight on 0.5 s, throttletop) - about a
# metre, 7.5 s from 18 m/s to still. throttletop back to 0.8 of the speed in 6.8 s (at the run's 1.5 m/s²: 10.5)
# R1: the driver's turns at the gears' speeds (LimbDriveLogic#turnRate) - {name: (deg/s asked, from walk second)}: up, under 10°,
# turning at least a third of it (23 m/s at 15 deg/s rolled over offline)
DRIVE_TURNS = {"topturn": (4.170, 10.0), "topturnleft": (-4.170, 10.0), "cruiseturn": (15.0, 3.0)}


def drive_turn_ok(s, name):
    rate, at = DRIVE_TURNS[name]
    secs = s["walkSecs"] - at
    return (s["yaw"] * (1 if rate > 0 else -1) > abs(rate) * secs / 3.0 and s["belly"] == 0 and s["tiltAll"] < 10.0 and s["minAbove"] > 2.0)


def throttle_ok(s, name):
    """LIMB-5: the speed follows the throttle - under 0.2 m/s for good within 1 s of the throttle at 0 (the most from then
    under 0.2), back to 0.8 of the plan's speed within THROTTLES s of the ask - level (< 10° all along), up, the feet not
    slipping."""
    low, held, back = THROTTLES[name]
    # R1: at the top gear foot slip is not gated, as sprint_ok (the sprint's own start: 33.3 m/s in "sprint" too, before any throttle)
    return (0.0 <= s.get("tLow", -1) <= low and s["vHeld"] < held and (back is None or 0.0 < s["tHigh"] <= back) and s["tiltAll"] < 10.0
            and s["belly"] == 0 and s["minAbove"] > 2.0 and (s["planSpeed"] > 10.0 or s["slip"] < 4.5))


# R3g (LIMB-4 11-17, scene X: a quadruped shot down to three legs stood on them, tipped toward the lost corner and rolled
# onto its back): a leg lost - too few left to stand: they lie the body down level, never far over; else they stand on
LOSSES = {"loststand": ("lie", 12.0), "losttrot": ("lie", 25.0), "lostcrawl": ("lie", 25.0), "lostrun": ("lie", 25.0),
          "lostheavy": ("lie", 25.0), "lostarch": ("lie", 12.0), "lostarchtrot": ("lie", 25.0), "lostarchcrawl": ("lie", 25.0),
          "losttwo": ("fall", 25.0), "losthex": ("stand", 8.0), "losthexcorner": ("stand", 8.0), "lostoct": ("stand", 8.0)}
# R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」): standing still or slow, a quadruped down to three moves its body over the
# feet left and stands (loststand / lostarch: lying down was R3g's); moving faster, a move past the legs' reach, a long body:
# lying down at once; a try at standing that leans past HOLD_TILT_MAX lies down from there
LOSSES.update({"loststand": ("hold", 8.0), "lostarch": ("hold", 8.0), "lostslow": ("hold", 8.0), "losttwostand": ("hold", 8.0),
               "lostheavystand": ("hold", 8.0), "lostslowfront": ("lie", 25.0), "lostlong": ("lie", 12.0), "lostholdbreak": ("broke", 25.0)})


# R3g-fix (LIMB-4 11-18, scene X: repaired after lying down on three legs, the quadruped stood up 56° over, one foot bearing):
# lost, lying down, repaired, standing up again - every leg as the rest (the stub folded with them); offline the stub held
# where it was (stubhold, R3g as pushed) put the repaired leg's foot under the ground: 45° over, ending 43.7°, that foot bearing
# nothing (two-link legs, the stub held near 0 anyway: 3.3°); folded: 0.15-0.85°, level, every foot bearing its share
REPAIRS = {"lostrepair": 8.0, "losttrotrepair": 8.0, "lostarchrepair": 8.0, "losttworepair": 8.0, "losthexrepair": 8.0}


def repair_ok(s, name):
    """R3g-fix: a leg lost, then repaired, every leg standing up: never leaning past REPAIRS, ending level at its stand
    height (not flung up past it), every foot bearing at least a tenth over the last second."""
    if "repTilt" not in s or "standH" not in s:
        return False
    return (s["repTilt"] < REPAIRS[name] and s["tiltEnd"] < 2.0 and abs(s["hEnd"] - s["standH"]) < 0.5 and s["repHMax"] < s["standH"] + 0.6
            and s["repLoadMin"] > 0.1)


def loss_ok(s, name):
    """R3g: a leg lost's gate (LOSSES): the most the body leans after it, how it ends (lying level on its belly / standing)."""
    kind, limit = LOSSES[name]
    if "lossTilt" not in s:
        return False
    if kind == "fall":
        # (two-link legs: the knee's ±90 stops the fold with the hips 4.3 up - lowered that far, the body falls the rest; level,
        # never over)
        return s["lossMargin"] < 0.5 and s["lossTilt"] < limit and s["tiltEnd"] < 2.0 and s["hEnd"] < 1.5
    if kind == "lie":
        # (lowered before the feet come off: the hips as low as the legs fold - a two-link leg's knee stops them 4.3 up, a
        # three-link's at 2.1; left standing they are near 5; R3i: lying down at once - no try at standing on them)
        return (s["lossMargin"] < 0.5 and s["lossTilt"] < limit and s["tiltEnd"] < 2.0 and s["hEnd"] < 1.5
                and 0.0 < s["hOff"] < s["hFold"] + 0.3 and s.get("hold", 0.0) == 0.0 and s.get("holdBroke", 0.0) == 0.0)
    if kind == "hold":
        # R3i: the body moved over the feet left and stands on them - never leaning past the limit, level and up at the end
        return (s["lossMargin"] < 0.5 and s.get("hold", 0.0) > 0.0 and s.get("holdBroke", 1.0) == 0.0 and s["lossTilt"] < limit
                and s["tiltEnd"] < 2.0 and s["hEnd"] > 4.0 and s["belly"] == 0)
    if kind == "broke":
        # R3i: it tried to stand on them, leant past HOLD_TILT_MAX and lay down from there - level, never over
        return s.get("holdBroke", 0.0) == 1.0 and s["lossTilt"] < limit and s["tiltEnd"] < 2.0 and s["hEnd"] < 1.5
    return s["lossMargin"] >= 0.5 and s["lossTilt"] < limit and s["tiltEnd"] < 2.0 and s["hEnd"] > 4.0 and s["belly"] == 0


def spin_ok(s, name):
    """R3f: a turn on the spot's gate (SPINS)."""
    kind, limit = SPINS[name]
    asked = float([a for a in CASE_ARGS[name] if a.startswith("turn=")][0][5:].split("@")[0])
    secs = s["walkSecs"] - 2.0
    most = min(abs(asked), s.get("spinMax", 0.0))
    up = s["belly"] == 0 and s["yaw"] * asked > 0
    if kind == "rough":
        # (over bumps a block high the ground under the centre of mass is a block up as often: 3 blocks clear)
        return up and s["minAbove"] > 3.0 and s["tiltAll"] < limit and abs(s["yaw"]) >= 0.5 * most * secs
    up = up and s["minAbove"] > 4.0
    moved = math.hypot(s["walked"], s["drift"])
    level = up and s["lag"] < 1.0
    if kind == "full":
        return level and s["slip"] < 4.5 and s["tiltAll"] < 2.0 and moved < 0.3 and 0.0 < s["t360"] <= limit
    if kind == "share":
        return level and s["slip"] < 5.0 and s["tiltAll"] < 5.0 and moved < 1.0 and abs(s["yaw"]) >= limit * most * secs
    # (a second after the legs stand: standing, the offline body yaws on slowly after any gait's stop - a trot's 10° in 12 s,
    # the same before R3f; card 15)
    return level and s["slip"] < 4.5 and s["tiltAll"] < 2.0 and moved < 0.3 and abs(s["yawStood"] - s["yawStop"]) < limit and s["vEnd"] < 0.1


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
    if name in PITCH:
        return pitch_ok(s, name)
    if name in ROCKS:
        return rock_ok(s, name)
    if name in JUMPS:
        return jump_ok(s, name)
    if name in LEGS:
        return legs_ok(s, name, stand_h)
    if name in ARCH:
        return arch_ok(s, name)
    if name in SPINS:
        return spin_ok(s, name)
    if name in REPAIRS:
        return repair_ok(s, name)
    if name in LOSSES:
        return loss_ok(s, name)
    if name in THROTTLES:
        return throttle_ok(s, name)
    if name in DRIVE_TURNS:
        return drive_turn_ok(s, name)
    return plain_ok(s, name, stand_h)


def plain_ok(s, name, stand_h):
    """A walk on the flat: about the planned speed, level, up, straight, the joints keep up, no braking touchdowns."""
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
            # R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」): pitch held standing / walking, the two rocks, the jump
            "pitchup": ["standwalk", "1", "0.8", "40000", "10", "legs3", "pitch=12@2"],
            "pitchdown": ["standwalk", "1", "0.8", "40000", "10", "legs3", "pitch=-30@2"],
            "rockdown": ["standwalk", "1", "0.8", "40000", "10", "legs3", "rock=down@2"],
            "rockup": ["standwalk", "1", "0.8", "40000", "10", "legs3", "rock=up@2"],
            # the control sees the body 9 physics steps (0.15 s) / 6 behind (real client: the server's pose behind the ship's physics)
            "rocklag": ["standwalk", "1", "0.8", "40000", "10", "legs3", "rock=down@2", "lag=9"],
            "pitchlag": ["standwalk", "1", "0.8", "40000", "10", "legs3", "pitch=-30@2", "lag=6"],
            "pitchwalk": ["standwalk", "2", "2.0", "40000", "20", "legs3", "pitch=-15@8"],
            "pitchslow": ["standwalk", "2", "0.1", "40000", "25", "legs3", "pitch=-8@8"],
            "pitchrun": ["standwalk", "2", "5.0", "40000", "20", "legs3", "pitch=8@8"],
            "rockwalk": ["standwalk", "2", "1.0", "40000", "20", "legs3", "rock=down@8"],
            "jump": ["standwalk", "1", "0.8", "40000", "12", "legs3", "jump=1.5@3"],
            "jumplag": ["standwalk", "1", "0.8", "40000", "12", "legs3", "jump=1.5@3", "lag=6"],
            "jumphigh": ["standwalk", "1", "0.8", "40000", "12", "legs3", "jump=2.0@3"],
            "jumpheavy": ["standwalk", "1", "0.8", "200000", "12", "legs3", "jump=1.5@3"],
            "jumppitched": ["standwalk", "1", "0.8", "40000", "14", "legs3", "pitch=-10@2", "jump=1.5@5"],
            "jump2": ["standwalk", "1", "0.8", "40000", "12", "jump=1.0@3"],
            # R3d (user 11-17 「做双足和4足6足8足和更多足的 … 玩家无论怎么搭建 系统自动自适应控制」): six, eight, five legs,
            # legs off the corners, a leg on the centre line - the gait chosen from where the feet stand (the mass per leg as
            # the test quadruped's)
            "hex": ["standwalk", "2", "1.0", "60000", "25", "legs3", "layout=hex"],
            "hexrun": ["standwalk", "2", "3.0", "60000", "25", "legs3", "layout=hex"],
            "hexcrawl": ["standwalk", "3", "0.5", "60000", "25", "legs3", "layout=hex"],
            "hexmid": ["standwalk", "2", "1.0", "60000", "25", "legs3", "layout=hexmid"],
            "hexslow": ["standwalk", "2", "0.1", "60000", "30", "legs3", "layout=hex"],
            "oct": ["standwalk", "2", "1.0", "80000", "25", "legs3", "layout=oct"],
            "octcrawl": ["standwalk", "3", "0.5", "80000", "25", "legs3", "layout=oct"],
            "wide": ["standwalk", "3", "0.5", "60000", "25", "legs3", "layout=wide"],
            "five": ["standwalk", "2", "1.0", "45000", "25", "legs3", "layout=five"],
            "mid": ["standwalk", "2", "0.5", "40000", "25", "legs3", "layout=mid"],
            "front": ["standwalk", "3", "0.5", "40000", "25", "legs3", "layout=front"],
            "hexturn": ["standwalk", "2", "1.0", "60000", "30", "legs3", "layout=hex", "turn=15@3"],
            "octturn": ["standwalk", "2", "1.0", "80000", "30", "legs3", "layout=oct", "turn=15@3"],
            "octtight": ["standwalk", "2", "0.5", "80000", "30", "legs3", "layout=oct", "turn=15@3"],
            "octcrawlturn": ["standwalk", "3", "0.5", "80000", "30", "legs3", "layout=oct", "turn=15@3"],
            "octstop": ["standwalk", "2", "1.5", "80000", "30", "legs3", "layout=oct", "turn=15@3", "straight=13"],
            # R3e: the arched leg (a wide-angle ankle) on the test quadruped's body and the hexapod's
            "archstand": ["standwalk", "1", "0.8", "40000", "6", "legsarch"],
            "archrise": ["standwalk", "1", "0.8", "40000", "12", "legsarch", "lying"],
            "archwalk": ["standwalk", "2", "1.0", "40000", "25", "legsarch"],
            "archrun": ["standwalk", "2", "3.0", "40000", "25", "legsarch"],
            "archsprint": ["standwalk", "2", "6.0", "40000", "26", "legsarch"],
            "archcrawl": ["standwalk", "3", "0.5", "40000", "25", "legsarch"],
            "archturn": ["standwalk", "2", "1.0", "40000", "30", "legsarch", "turn=15@3"],
            "archstop": ["standwalk", "2", "1.5", "40000", "30", "legsarch", "turn=15@3", "straight=13"],
            "archturnrough": ["standwalk", "2", "1.0", "40000", "50", "legsarch", "terrain=rough", "turn=12@10"],
            "archhill": ["standwalk", "2", "1.0", "40000", "75", "legsarch", "terrain=hill"],
            "archlogs": ["standwalk", "2", "1.0", "40000", "60", "legsarch", "terrain=logs"],
            "archrough": ["standwalk", "2", "1.0", "40000", "60", "legsarch", "terrain=rough"],
            "archforest": ["standwalk", "2", "1.0", "40000", "60", "legsarch", "terrain=forest"],
            "archsteep": ["standwalk", "2", "1.0", "40000", "60", "legsarch", "terrain=steep"],
            "archpitchup": ["standwalk", "1", "0.8", "40000", "10", "legsarch", "pitch=12@2"],
            "archpitchdown": ["standwalk", "1", "0.8", "40000", "10", "legsarch", "pitch=-15@2"],
            "archjump": ["standwalk", "1", "0.8", "40000", "12", "legsarch", "jump=1.5@3"],
            "archjumphigh": ["standwalk", "1", "0.8", "40000", "12", "legsarch", "jump=2.0@3"],
            "archhex": ["standwalk", "2", "1.0", "60000", "25", "legsarch", "layout=hex"],
            "archhexcrawl": ["standwalk", "3", "0.5", "60000", "25", "legsarch", "layout=hex"],
            "archhexturn": ["standwalk", "2", "1.0", "60000", "30", "legsarch", "layout=hex", "turn=15@3"],
            # R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」): from standing, a turn on the spot asked two seconds into
            # the walk (LimbWalkPlan#spin; the speed unused)
            "spinquad": ["standwalk", "2", "0.05", "40000", "25", "legs3", "spin", "turn=24@2"],
            "spinfast": ["standwalk", "2", "0.05", "40000", "25", "legs3", "spin", "turn=30@2"],
            "spinleft": ["standwalk", "2", "0.05", "40000", "25", "legs3", "spin", "turn=-24@2"],
            "spintwo": ["standwalk", "2", "0.05", "40000", "25", "spin", "turn=24@2"],
            "spinarch": ["standwalk", "2", "0.05", "40000", "25", "legsarch", "spin", "turn=24@2"],
            "spinheavy": ["standwalk", "2", "0.05", "200000", "25", "legs3", "spin", "turn=24@2"],
            "spinlag": ["standwalk", "2", "0.05", "40000", "25", "legs3", "spin", "turn=24@2", "lag=6"],
            "spinstop": ["standwalk", "2", "0.05", "40000", "22", "legs3", "spin", "turn=24@2", "stop=14"],
            "spinhex": ["standwalk", "2", "0.05", "60000", "25", "legs3", "layout=hex", "spin", "turn=24@2"],
            "spinoct": ["standwalk", "2", "0.05", "80000", "25", "legs3", "layout=oct", "spin", "turn=24@2"],
            "spinfive": ["standwalk", "2", "0.05", "45000", "25", "legs3", "layout=five", "spin", "turn=24@2"],
            "spinmid": ["standwalk", "2", "0.05", "40000", "25", "legs3", "layout=mid", "spin", "turn=24@2"],
            "spinfront": ["standwalk", "2", "0.05", "40000", "25", "legs3", "layout=front", "spin", "turn=24@2"],
            "spinstep": ["standwalk", "2", "0.05", "40000", "25", "legs3", "terrain=spinstep", "spin", "turn=24@2"],
            "spinstepslow": ["standwalk", "2", "0.05", "40000", "25", "legs3", "terrain=spinstep", "spin", "turn=12@2"],
            "archspinstep": ["standwalk", "2", "0.05", "40000", "25", "legsarch", "terrain=spinstep", "spin", "turn=12@2"],
            "spinpit": ["standwalk", "2", "0.05", "40000", "25", "legs3", "terrain=spinpit", "spin", "turn=24@2"],
            "spinbumps": ["standwalk", "2", "0.05", "40000", "25", "legs3", "terrain=spinbumps", "spin", "turn=12@2"],
            # LIMB-5: a driver's throttle 1 -> 0 -> 1 on a walk (the card's 1.5 m/s trot; arched legs; turning; the run)
            "throttle": ["standwalk", "2", "1.5", "40000", "17", "legs3", "thr=0@4,1@8"],
            "throttlearch": ["standwalk", "2", "1.5", "40000", "17", "legsarch", "thr=0@4,1@8"],
            # turning, W let go: the throttle down and the turn let go together (LimbDriveLogic: a walk turns with W held)
            "throttleturn": ["standwalk", "2", "1.5", "40000", "17", "legs3", "turn=15@2", "straight=4", "thr=0@4,1@8"],
            "throttleturnarch": ["standwalk", "2", "1.5", "40000", "17", "legsarch", "turn=-15@2", "straight=4", "thr=0@4,1@8"],
            "throttlerun": ["standwalk", "2", "5.0", "40000", "22", "legs3", "thr=0@4,1@11"],
            # R1 (user 11-18 「最高挡位至少20m/s」): the top gear - its throttle over the walk's own start (9.4 s), its turn at LAT_MAX
            "throttletop": ["standwalk", "2", "18", "40000", "40", "legs3", "thr=0@13,1@25"],
            "topturn": ["standwalk", "2", "18", "40000", "28", "legs3", "turn=4.170@13", "jerk"],
            "topturnleft": ["standwalk", "2", "18", "40000", "28", "legs3", "turn=-4.170@13", "jerk"],
            "cruiseturn": ["standwalk", "2", "5.0", "40000", "24", "legs3", "turn=15@6", "jerk"],
            # R1: the driver's own let-go - W up while turning (the turn let go with it), the stop IDLE_TICKS after the throttle is 0
            "cruiseturnstop": ["standwalk", "2", "5.0", "40000", "18", "legs3", "turn=-15@3", "straight=6", "thr=0@6", "idlestop", "jerk"],
            "cruiseturnstoparch": ["standwalk", "2", "5.0", "40000", "18", "legsarch", "turn=-15@3", "straight=6", "thr=0@6", "idlestop", "jerk"],
            "topturnstop": ["standwalk", "2", "18", "40000", "32", "legs3", "turn=4.170@13", "straight=18", "thr=0@18", "idlestop", "jerk"],
            # R1 review (11-18): the top gear's stop out of a turn with the control's view 0-3 physics steps late at random (the
            # real server's jitter), 12 seeds x 2 timings - at R1's 3 m/s² seed 5 leant 18.5 deg, the other timing 27.9
            **{f"topstopjit{k}": ["standwalk", "2", "18", "40000", "32", "legs3", "turn=4.170@13", "straight=18", "thr=0@18", "idlestop", "jerk",
                                  "lagjit=3", f"seed={k}"] for k in range(1, 13)},
            **{f"topstopjitb{k}": ["standwalk", "2", "18", "40000", "28", "legs3", "turn=4.170@10", "straight=14", "thr=0@14", "idlestop", "jerk",
                                   "lagjit=3", f"seed={k}"] for k in range(1, 13)},
            # R3g: a leg lost (shot off) standing / walking - quadrupeds of every leg kind, a heavy one, a hexapod, an octopod
            "loststand": ["stand", "2", "0", "40000", "12", "legs3", "lose=0@4"],
            "losttrot": ["standwalk", "2", "1.0", "40000", "16", "legs3", "lose=0@8"],
            "lostcrawl": ["standwalk", "3", "0.5", "40000", "16", "legs3", "lose=1@8"],
            "lostrun": ["standwalk", "2", "5.0", "40000", "14", "legs3", "lose=3@8"],
            "lostheavy": ["standwalk", "2", "1.0", "200000", "16", "legs3", "lose=0@8"],
            "lostarch": ["stand", "2", "0", "40000", "12", "legsarch", "lose=0@4"],
            "lostarchtrot": ["standwalk", "2", "1.0", "40000", "16", "legsarch", "lose=0@8"],
            "lostarchcrawl": ["standwalk", "3", "0.5", "40000", "16", "legsarch", "lose=2@8"],
            "losttwo": ["standwalk", "2", "1.0", "40000", "16", "lose=0@8"],
            "losthex": ["standwalk", "2", "1.0", "60000", "16", "legs3", "layout=hex", "lose=2@8"],
            "losthexcorner": ["stand", "2", "0", "60000", "12", "legs3", "layout=hex", "lose=0@4"],
            "lostoct": ["standwalk", "2", "1.0", "80000", "16", "legs3", "layout=oct", "lose=3@8"],
            # R3i: standing on the feet left - a slow trot losing a hind leg, two-link legs, 200 t standing; lying at once - a
            # slow trot losing a front leg (where it goes carries its mass past the legs' reach), a 16-long body; a try that
            # leans too far (a trot at 1 m/s losing a front leg, trying whatever the speed)
            "lostslow": ["standwalk", "2", "0.5", "40000", "16", "legs3", "lose=3@8"],
            "losttwostand": ["stand", "2", "0", "40000", "12", "lose=0@4"],
            "lostheavystand": ["stand", "2", "0", "200000", "12", "legs3", "lose=0@4"],
            "lostslowfront": ["standwalk", "2", "0.5", "40000", "16", "legs3", "lose=0@8"],
            "lostlong": ["stand", "2", "0", "40000", "12", "legs3", "layout=long", "lose=0@4"],
            "lostholdbreak": ["standwalk", "2", "1.0", "40000", "16", "legs3", "lose=0@8", "holdfast"],
            # R3g-fix: lost, lying down, repaired (its stub as the rest), standing up - quadrupeds of each leg kind, trotting
            # when lost, a hexapod that stood on
            "lostrepair": ["stand", "2", "0", "40000", "20", "legs3", "lose=0@4", "repair=9"],
            "losttrotrepair": ["standwalk", "2", "1.0", "40000", "22", "legs3", "lose=0@8", "repair=13"],
            "lostarchrepair": ["stand", "2", "0", "40000", "24", "legsarch", "lose=0@4", "repair=9"],
            "losttworepair": ["stand", "2", "0", "40000", "20", "lose=0@4", "repair=9"],
            "losthexrepair": ["stand", "2", "0", "60000", "20", "legs3", "layout=hex", "lose=0@4", "repair=9"],
        }
        CASE_ARGS.update(cases)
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
            check(turn_ok(s, name), f"R2 {name}: turns {TURN[name][0]} deg/s asked from {TURN[name][1]} s: at least a third of it, up and level - {s}",
                  R3H_KNOWN.get(name))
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
            check(terrain_ok(s, name), f"R2 {name}: crosses the {' '.join(cases[name][5:])} course at {SPEED[name]} m/s, never down, tilt < 25 deg - {s}",
                  R3H_KNOWN.get(name))
        for name in PITCH:
            s = R[name]
            check(pitch_ok(s, name), f"R3c {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - holds {PITCH[name]} deg "
                  f"({s['pMean']:.2f}), level across, " + ("walks on" if name in SPEED else "stays where it stood") + f" - {s}")
        for name in ROCKS:
            s = R[name]
            check(rock_ok(s, name), f"R3c {name} ({'前俯后仰' if ROCKS[name] < 0 else '前仰后俯'}): nose {'down' if ROCKS[name] < 0 else 'up'} "
                  f"first, 12 deg each way, back level - {s}")
        for name in JUMPS:
            s = R[name]
            check(jump_ok(s, name), f"R3c {name}: {' '.join(cases[name][3:4] + cases[name][5:])} - rises {s['rise']:.2f} of {s['planRise']:.2f}, "
                  f"{s['air']:.2f} s in the air, lands level where it stood, feet {s['depth']:.2f} deep at most, stands again - {s}")
        for name in LEGS:
            s = R[name]
            check(legs_ok(s, name, stand_h), f"R3d {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - {LEGS[name][2]} "
                  f"(phases {s.get('phases')}, support {s.get('support', float('nan')):.2f}) - {s}")
        for name in ARCH:
            s = R[name]
            check(arch_ok(s, name), f"R3e {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - "
                  + ("stands arched: shank level, foot link back under the body, the wide ankle past 95 deg" if ARCH[name] == "stand"
                     else "stands up from its belly, not thrown up (under the stand + 0.6)" if ARCH[name] == "rise"
                     else "walks arched as a walk does") + f" - {s}")
        for name in SPINS:
            s = R[name]
            check(spin_ok(s, name), f"R3f {name}: {' '.join(cases[name][3:4] + cases[name][5:])} - turns on the spot "
                  + {"full": f"a full circle within {SPINS[name][1]} s of the ask ({s['t360']:.1f}), level, in its place",
                     "share": f"at least {SPINS[name][1]:.0%} of the {s.get('spinMax', 0):.1f} deg/s its legs allow, level, in its place",
                     "stop": f"and stops when asked (on {abs(s['yawStood'] - s['yawStop']):.1f} deg past it), stands",
                     "rough": f"over uneven ground, never down, tilt under {SPINS[name][1]}"}[SPINS[name][0]] + f" - {s}", R3H_KNOWN.get(name))
        for name in LOSSES:
            s = R[name]
            check(loss_ok(s, name), f"R3g {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - a leg lost: "
                  + (f"too few left to stand, lies down level (leant under {LOSSES[name][1]} deg), never over" if LOSSES[name][0] in ("lie", "fall")
                     else f"enough left, stands on (leant under {LOSSES[name][1]} deg)") + f" - {s}")
        for name in REPAIRS:
            s = R[name]
            check(repair_ok(s, name), f"R3g-fix {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - a leg lost, repaired, standing "
                  f"up again: leant under {REPAIRS[name]} deg, level at its stand height, every foot bearing - {s}")
        for name in THROTTLES:
            s = R[name]
            check(throttle_ok(s, name), f"LIMB-5 {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - throttle 1 -> 0 -> 1: under 0.2 m/s "
                  f"for good {s.get('tLow', -1):.2f} s after it reached 0 (from 1 s on at most {s.get('vHeld', -1):.2f} m/s), at 0.8 of the speed again "
                  f"{s.get('tHigh', -1):.2f} s after the ask (gates {THROTTLES[name]}), tilt < 10 deg ({s['tiltAll']:.1f}) - {s}")
        for name in DRIVE_TURNS:
            s = R[name]
            check(drive_turn_ok(s, name), f"LIMB-5 R1 {name}: {' '.join(cases[name][1:3] + cases[name][5:])} - the driver's turn at that gear: "
                  f"{s['yaw']:.0f} deg, tilt {s['tiltAll']:.1f} (< 10), up - {s}")
        # LIMB-5: walks asked by command as before, bit for bit (BITWISE)
        bd = Path(d, "bitwise")
        bfiles = []
        for f in files:
            q = bd / Path(f).relative_to(Path(d, "src"))
            q.parent.mkdir(parents=True, exist_ok=True)
            text = Path(f).read_text(encoding="utf-8")
            if Path(f).relative_to(Path(d, "src")).as_posix() == "limb/LimbLegControl.java":
                text = (text.replace("g.stride = s[0] * thr;", "g.stride = s[0];", 1).replace("\t\t\tg.stride *= thr;\n", "", 1)
                        .replace("g.yaw = s[1] * thr;", "g.yaw = s[1];", 1))
            q.write_text(text, encoding="utf-8")
            bfiles.append(str(q))
        bout = str(bd / "out")
        br = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", bout, *bfiles], capture_output=True, text=True)
        differ = []
        for name in BITWISE:
            _, now_out = run(javac, java, cases[name])
            saved = OUT
            OUT = bout
            _, was_out = run(javac, java, cases[name])
            OUT = saved
            if br.returncode or now_out != was_out:
                differ.append(name)
        check(br.returncode == 0 and not differ and "g.stride *= thr;" in (J / "limb/LimbLegControl.java").read_text(encoding="utf-8"),
              f"LIMB-5: walks asked by command (throttle 1) bit for bit as without the throttle: "
              f"{', '.join(BITWISE)}" + (f" - differ: {differ}" if differ else ""))
        ap, an, af = variants(javac, java, "legsarch")
        check(ap >= ARCH_VARIANTS_MIN * an, f"R3e arched terrain variants (5 courses x 3 speeds x 2 masses): {ap}/{an} through, at least "
              f"{ARCH_VARIANTS_MIN:.0%} - failed {af}", "R3h 130° accepted: uneven ground (R3e 28/30; R3h 25/30, the forest at 1 m/s)")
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
                    if name == "units":
                        # R3e: the unit checks on the mutated classes (a property no walk shows, e.g. how high a leg folds)
                        mu = subprocess.run([java, "-cp", OUT, "com.yourname.radaraddon.limb.WalkUnit"], capture_output=True, text=True)
                        bad = [l for l in mu.stdout.splitlines() if l.startswith("U FAIL")]
                        caught, why = mu.returncode != 0 or bool(bad), f"units {bad[:2]}"
                        continue
                    res, _ = run(javac, java, cases[name])
                    if res is None or not walking_ok(res, name, stand_h):
                        caught, why = True, f"{name}: {res}"
                OUT = saved
                check(caught, f"mutant caught - {what}" + (f" ({why})" if verbose else ""))
    print(f"limb walk: {PASS}/{PASS + FAIL} checks passed" + (f", {KNOWN} known (R3h 130°, card 17)" if KNOWN else ""))
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
