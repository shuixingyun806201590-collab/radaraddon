#!/usr/bin/env python3
"""LIMB-1 mechanical limb prototype (user 11-16 「先大概做一条 手指结构 3 个关节 4 段（每段一个方块） 要能上下弯曲 也能支持小幅度左右动」)
and LIMB-2 hinges 1x1 / 2x2 / 3x3 / 5x5 (user 11-16 「1x1面积和2x2面积3x3面积 5x5面积的铰链 模型也要反复叠戴」).

The real LimbChain / LimbKinematics / LimbJoints (with the flat crane's CraneRigMath / CraneRigServo they use) through
javac: the finger layout and its errors, forward kinematics in all four facings (rest = as built, bending up / down,
curling, small sideways turn, segment lengths kept, every child carried by its parent, limits), the joint table (limits,
speed, redstone mapping). Mutants of the kinematics must be caught. Source checks of the game wiring (crane part entity
owner hook, assembly order, tick order, sync, registration, assets, lang, top-level types).
Run: python tools/ai/test_limb.py [--jdk <JDK>]
"""
import json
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
RES = ROOT / "src/main/resources"
PURE = ["limb/LimbChain.java", "limb/LimbCells.java", "limb/LimbLineCells.java", "limb/LimbHingeShape.java",
        "limb/LimbKinematics.java", "limb/LimbJoints.java", "crane/rig/CraneRigMath.java",
        "crane/rig/CraneRigServo.java", "crane/rig/CraneRigLayout.java", "crane/CraneHoistMath.java", "crane/TelescopicBoomMath.java"]
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r'''
package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigServo;
import java.util.Arrays;

public class LimbHarness {
 static void p(String k, double[] v) { StringBuilder sb = new StringBuilder("V " + k); for (double d : v) sb.append(' ').append(d); System.out.println(sb); }
 static final class Table implements LimbCells {
  final java.util.Map<String, int[]> m = new java.util.HashMap<>();
  static String key(int k, int a, int b) { return k + "," + a + "," + b; }
  Table block(int k, int a, int b) { m.put(key(k, a, b), new int[] {LimbChain.BLOCK}); return this; }
  Table slab(int k, int a0, int b0, int n) { for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) block(k, a0 + a, b0 + b); return this; }
  Table cube(int k0, int a0, int b0, int n, int kind) {
   for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) for (int l = 0; l < n; l++) m.put(key(k0 + i, a0 + j, b0 + l), new int[] {kind, n, i, j, l});
   return this;
  }
  Table hinge(int k0, int a0, int b0, int n) { return cube(k0, a0, b0, n, LimbChain.JOINT); }
  public int kind(int k, int a, int b) { int[] v = m.get(key(k, a, b)); return v == null ? LimbChain.END : v[0]; }
  public int[] hinge(int k, int a, int b) { int[] v = m.get(key(k, a, b)); return v != null && v.length == 5 ? new int[] {v[1], v[2], v[3], v[4]} : null; }
 }
 static void chain3(String k, Table t) {
  LimbChain c = LimbChain.parse(t);
  StringBuilder h = new StringBuilder(), n = new StringBuilder();
  for (int[] x : c.hinges) h.append(h.length() == 0 ? "" : ";").append(x[0]).append('/').append(x[1]).append('/').append(x[2]).append('/').append(x[3]);
  for (int[][] x : c.cells) n.append(n.length() == 0 ? "" : ",").append(x.length);
  System.out.println("H " + k + " " + c.error + " " + c.errorAt + " h=" + h + " n=" + n + " f=" + Arrays.toString(c.fixed).replace(" ", ""));
 }
 static void kin3(String k, int f, int[][] hs, double[] v) {
  double[][] pose = LimbKinematics.solve(f, hs, v);
  p(k + "_v", v);
  for (int j = 0; j < hs.length; j++) {
   p(k + "_piv" + j, LimbKinematics.pivot(f, hs[j]));
   int[] a = LimbKinematics.anchorCell(f, hs[j]);
   p(k + "_anc" + j, new double[] {a[0], a[1], a[2]});
   p(k + "_pose" + j, pose[j]);
   int n = hs[j][3];
   // the cube's 8 corners and a point one cell past it on the line, in rest coordinates relative to the base corner
   double[] fw = LimbKinematics.forward(f), rt = LimbKinematics.right(f);
   StringBuilder sb = new StringBuilder();
   double[] out = new double[27];
   int o = 0;
   for (int c = 0; c < 9; c++) {
    double kk = c == 8 ? hs[j][0] + n + 0.5 : hs[j][0] + ((c & 1) == 0 ? 0 : n), aa = c == 8 ? 0.5 : hs[j][1] + ((c & 2) == 0 ? 0 : n);
    double bb = c == 8 ? 0.5 : hs[j][2] + ((c & 4) == 0 ? 0 : n);
    // limb (k, a, b) of a point -> base-corner coordinates: the base's cell spans k, a, b in [0, 1)
    double x = 0.5 + fw[0] * (kk - 0.5) + rt[0] * (aa - 0.5), y = bb, z = 0.5 + fw[2] * (kk - 0.5) + rt[2] * (aa - 0.5);
    double[] w = LimbKinematics.carry(pose, hs, f, j, x, y, z);
    out[o++] = w[0]; out[o++] = w[1]; out[o++] = w[2];
   }
   p(k + "_car" + j, out);
  }
 }
 static long sum(java.util.BitSet b) { long s = 0; for (int i = b.nextSetBit(0); i >= 0; i = b.nextSetBit(i + 1)) s = (s + (long) (i + 1) * (i % 97 + 1)) % 2147483647L; return s; }
 static void seg(String k, Table t, int[] h, int next) {
  LimbChain c = LimbChain.segment(t, h, next);
  System.out.println("G " + k + " " + c.error + " " + c.errorAt + " " + (c.ok() ? c.cells.get(0).length : -1) + " " + (c.ok() ? c.hinges.length : -1));
 }
 static void chain(String k, int... cells) {
  LimbChain c = LimbChain.parse(cells);
  StringBuilder sb = new StringBuilder("C " + k + " " + c.error + " " + c.errorAt + " j=" + Arrays.toString(c.joints).replace(" ", "") + " f=" + Arrays.toString(c.fixed).replace(" ", ""));
  for (int[] s : c.segments) sb.append(" s=").append(Arrays.toString(s).replace(" ", ""));
  System.out.println(sb);
 }
 public static void main(String[] a) {
  int B = LimbChain.BLOCK, Jt = LimbChain.JOINT, E = LimbChain.END, X = LimbChain.BAD_JOINT;
  chain("finger", B, Jt, B, Jt, B, Jt, B, E);
  chain("bare", Jt, B, Jt, B, Jt, B);
  chain("long_seg", B, B, Jt, B, B, Jt, B);
  chain("end_mid", B, Jt, B, E, Jt, B);
  chain("nojoint", B, B, B);
  chain("axis", B, Jt, B, X, B);
  int[] many = new int[LimbChain.MAX_JOINTS + 1]; Arrays.fill(many, Jt);   // LIMB-10: one past the cap (24)
  chain("many", many);
  int[] longc = new int[LimbChain.MAX_CELLS + 1]; Arrays.fill(longc, B); longc[2] = Jt;
  chain("toolong", longc);
  int[] max = new int[LimbChain.MAX_CELLS + 1]; Arrays.fill(max, B); max[2] = Jt; max[LimbChain.MAX_CELLS] = E;
  chain("maxlen", max);
  chain3("t3", new Table().block(1, 0, 0).hinge(2, -1, -1, 3).slab(5, -1, -1, 3).slab(6, -1, -1, 3).hinge(7, -1, -1, 3).slab(10, -1, -1, 3));
  chain3("t2", new Table().hinge(1, 0, 0, 2).slab(3, 0, 0, 2).hinge(4, -1, 0, 2).slab(6, -1, 0, 2));
  chain3("taper", new Table().block(1, 0, 0).hinge(2, -2, -2, 5).slab(7, -2, -2, 5).hinge(8, -1, -1, 3).slab(11, -1, -1, 3).hinge(12, 0, 0, 1).block(13, 0, 0));
  chain3("stray", new Table().block(1, 0, 0).hinge(2, -1, -1, 3).slab(5, -1, -1, 3).block(5, 2, 0).block(6, 0, 0));
  chain3("gap", new Table().block(1, 0, 0).hinge(2, -1, -1, 3).slab(5, -1, -1, 3).slab(7, -1, -1, 3));
  Table br = new Table().block(1, 0, 0).hinge(2, -1, -1, 3).slab(5, -1, -1, 3); br.m.remove(Table.key(3, 1, 1));
  chain3("broken", br);
  // LIMB-8: one segment read again (the next segment a part entity: nothing at its cells)
  int[] h3 = {7, -1, -1, 3, 0};
  seg("s_mid", new Table().hinge(7, -1, -1, 3).slab(10, -1, -1, 3).slab(11, -1, -1, 3).block(11, 2, 0), h3, 12);
  seg("s_gap", new Table().hinge(7, -1, -1, 3).slab(10, -1, -1, 3), h3, 12);
  seg("s_last", new Table().hinge(7, -1, -1, 3).slab(10, -1, -1, 3).slab(11, -1, -1, 3).block(12, 0, 0), h3, -1);
  seg("s_size", new Table().hinge(7, 0, 0, 1).block(8, 0, 0), h3, -1);
  seg("s_newjoint", new Table().hinge(7, -1, -1, 3).slab(10, -1, -1, 3).hinge(11, 0, 0, 1), h3, -1);
  seg("s_edit", new Table().hinge(7, -1, -1, 3).slab(10, -1, -1, 3).block(11, -1, 1).block(11, 0, 0), h3, 12);
  chain3("badface", new Table().block(1, 0, 0).cube(2, -1, -1, 3, LimbChain.BAD_JOINT).slab(5, -1, -1, 3));
  chain3("offline", new Table().block(1, 0, 0).hinge(2, -1, -1, 3).slab(5, -1, -1, 3).block(6, 0, 0).hinge(6, 1, 1, 1));
  Table cr = new Table().block(1, 0, 0).hinge(2, -1, -1, 3); cr.m.put(Table.key(2, 0, 0), new int[] {LimbChain.JOINT, 3, 1, 1, 1});
  chain3("corrupt", cr);
  // LIMB-10: one block a slice (320 full 5x5 slices would be 8000 blocks, past MAX_BLOCKS before the length limit)
  Table l5 = new Table().hinge(1, -2, -2, 5); for (int k = 6; k <= 5 * LimbChain.MAX_CELLS; k++) l5.block(k, 0, 0);
  chain3("long5", l5);
  Table t5 = new Table().hinge(1, -2, -2, 5); for (int k = 6; k <= 5 * LimbChain.MAX_CELLS + 1; k++) t5.block(k, 0, 0);
  chain3("toolong5", t5);
  int[][] e2 = {{1, 0, 0, 2}, {4, -1, 0, 2}, {7, 0, -1, 2}}, tp = {{2, -2, -2, 5}, {8, -1, -1, 3}, {12, 0, 0, 1}}, o3 = {{3, -1, -1, 3}, {7, -1, -1, 3}};
  for (int f = 0; f < 4; f++) {
   java.util.Random rnd = new java.util.Random(31 + f);
   for (int t = 0; t < 8; t++) {
    double[] v = new double[6];
    for (int i = 0; t > 0 && i < 6; i++) v[i] = (rnd.nextDouble() * 2 - 1) * (i % 2 == 0 ? 90 : 20);
    kin3("e2_" + f + "_" + t, f, e2, v);
    kin3("tp_" + f + "_" + t, f, tp, v);
    kin3("o3_" + f + "_" + t, f, o3, v);
   }
  }
  // hinge shape: the material at sample points, and every cell's voxels in every facing (16 per side)
  for (int n : LimbHingeShape.SIZES) {
   StringBuilder sb = new StringBuilder("M " + n + " ");
   for (double x = -0.05; x <= n + 0.05; x += 0.37) for (double y = -0.05; y <= n + 0.05; y += 0.29) for (double z = -0.05; z <= n + 0.05; z += 0.31) sb.append(LimbHingeShape.material(n, x, y, z));
   System.out.println(sb);
   for (int f = 0; f < 4; f++) for (int c = 0; c < LimbHingeShape.cells(n); c++) {
    java.util.BitSet b = LimbHingeShape.voxels(n, f, c, 16);
    System.out.println("X " + n + " " + f + " " + c + " " + b.cardinality() + " " + sum(b));
   }
  }
  int[] js = {2, 4, 6};
  for (int f = 0; f < 4; f++) {
   p("fwd" + f, LimbKinematics.forward(f));
   p("right" + f, LimbKinematics.right(f));
   double[][] r = LimbKinematics.rest(f, js);
   for (int j = 0; j < 3; j++) p("rest" + f + "_" + j, r[j]);
   double[][] up = LimbKinematics.solve(f, js, new double[] {90, 0});
   for (int j = 0; j < 3; j++) p("up" + f + "_" + j, up[j]);
   double[][] curl = LimbKinematics.solve(f, js, new double[] {-90, 0, -90, 0, -90, 0});
   for (int j = 0; j < 3; j++) p("curl" + f + "_" + j, curl[j]);
   double[][] yaw = LimbKinematics.solve(f, js, new double[] {0, 20});
   for (int j = 0; j < 3; j++) p("yaw" + f + "_" + j, yaw[j]);
   double[][] lim = LimbKinematics.solve(f, js, new double[] {120, 50, -200, -50});
   double[][] at = LimbKinematics.solve(f, js, new double[] {90, 20, -90, -20});
   for (int j = 0; j < 3; j++) { p("lim" + f + "_" + j, lim[j]); p("atlim" + f + "_" + j, at[j]); }
   java.util.Random rnd = new java.util.Random(7 + f);
   for (int t = 0; t < 20; t++) {
    double[] v = new double[6];
    for (int i = 0; i < 6; i++) v[i] = (rnd.nextDouble() * 2 - 1) * (i % 2 == 0 ? 90 : 20);
    double[][] s = LimbKinematics.solve(f, js, v);
    for (int j = 0; j < 3; j++) p("rnd" + f + "_" + t + "_" + j, s[j]);
    // the next pivot (rest centre of joint j + 1) carried by segment j
    for (int j = 0; j + 1 < 3; j++) {
     double[] fw = LimbKinematics.forward(f);
     p("carry" + f + "_" + t + "_" + j, LimbKinematics.carry(s, js, f, j, 0.5 + fw[0] * js[j + 1], 0.5, 0.5 + fw[2] * js[j + 1]));
    }
   }
  }
  // joint table
  CraneRigServo s = LimbJoints.fresh(3);
  double[] lims = new double[s.size() * 2];
  for (int i = 0; i < s.size(); i++) { lims[2 * i] = s.min(i); lims[2 * i + 1] = s.max(i); }
  p("lims", lims);
  p("speed", new double[] {s.speed(0), s.speed(1), s.size()});
  p("clamp", new double[] {s.setTarget(0, 200), s.setTarget(1, -50), s.setTarget(2, -95), s.setTarget(3, 7)});
  int ticks = 0;
  while (s.moving() && ticks < 1000) { s.step(); ticks++; }
  p("run", new double[] {ticks, s.value(0), s.value(1), s.value(2), s.value(3)});
  p("red", new double[] {LimbJoints.pitchFromRedstone(15, 0), LimbJoints.pitchFromRedstone(0, 15), LimbJoints.pitchFromRedstone(7, 7),
    LimbJoints.pitchFromRedstone(20, -3), LimbJoints.yawFromRedstone(15, 0), LimbJoints.yawFromRedstone(0, 15), LimbJoints.yawFromRedstone(15, 15)});
  CraneRigServo t = LimbJoints.fresh(3);
  LimbJoints.all(t, 60, -20);
  p("all", new double[] {t.target(0), t.target(1), t.target(2), t.target(3), t.target(4), t.target(5)});
 }
}
'''


def run_harness(javac, java, srcs):
    with tempfile.TemporaryDirectory(prefix="radar-limb-") as d:
        files = []
        for rel, text in dict(srcs, **{"limb/LimbHarness.java": HARNESS}).items():
            p = Path(d, "src", rel)
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        out = Path(d, "out")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out), *files], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.limb.LimbHarness"], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        return r.stdout, ""


def parse(out):
    V, C = {}, {}
    for line in out.splitlines():
        if line.startswith("H "):
            f = line.split()
            C["H:" + f[1]] = {"err": int(f[2]), "at": int(f[3]), "h": f[4][2:], "n": f[5][2:], "f": f[6][2:]}
        elif line.startswith("G "):
            f = line.split()
            C["G:" + f[1]] = (int(f[2]), int(f[3]), int(f[4]), int(f[5]))
        elif line.startswith("M "):
            f = line.split()
            C["M:" + f[1]] = f[2]
        elif line.startswith("X "):
            f = line.split()
            C[("X", int(f[1]), int(f[2]), int(f[3]))] = (int(f[4]), int(f[5]))
        elif line.startswith("V "):
            f = line.split()
            V[f[1]] = [float(x) for x in f[2:]]
        elif line.startswith("C "):
            f = line.split()
            C[f[1]] = {"err": int(f[2]), "at": int(f[3]), "j": f[4][2:], "f": f[5][2:], "s": [x[2:] for x in f[6:]]}
    return V, C


def close(a, b, eps=1e-6):
    return len(a) == len(b) and all(abs(x - y) <= eps for x, y in zip(a, b))


def add(a, b, k=1.0):
    return [x + k * y for x, y in zip(a, b)]


def kin_checks(V, label=""):
    """Kinematics gates; returns how many failed (mutants must fail some)."""
    bad = []

    def c(ok, msg):
        if not ok:
            bad.append(msg)
    up = [0.0, 1.0, 0.0]
    js = [2, 4, 6]
    for f in range(4):
        fw, rt = V[f"fwd{f}"], V[f"right{f}"]
        c(close(rt, [fw[1] * up[2] - fw[2] * up[1], fw[2] * up[0] - fw[0] * up[2], fw[0] * up[1] - fw[1] * up[0]]), f"right = forward x up (facing {f})")
        pivot0 = [fw[0] * js[0], 0.0, fw[2] * js[0]]   # anchor of joint 0 (pivot - 0.5, relative to the base corner)
        for j in range(3):
            r = V[f"rest{f}_{j}"]
            c(close(r[:3], [fw[0] * js[j], 0.0, fw[2] * js[j]]) and close(r[3:], [1, 0, 0, 0]), f"rest: part {j} where it was built, not turned (facing {f})")
        # joint 0 at +90: the rest of the finger points straight up from joint 0
        u = V[f"up{f}_1"]
        c(close(u[:3], add(pivot0, up, 2.0)), f"pitch +90 at joint 0: joint 1 two blocks above joint 0 (facing {f})")
        c(close(V[f"up{f}_2"][:3], add(pivot0, up, 4.0)), f"pitch +90 at joint 0: joint 2 four blocks above (facing {f})")
        # all three at -90: down, then back toward the base, then up (a curl)
        c(close(V[f"curl{f}_0"][:3], pivot0), f"curl: joint 0 does not move (facing {f})")
        j1 = add(pivot0, up, -2.0)
        c(close(V[f"curl{f}_1"][:3], j1), f"curl: joint 1 two below joint 0 (facing {f})")
        j2 = add(j1, fw, -2.0)
        c(close(V[f"curl{f}_2"][:3], j2), f"curl: joint 2 two back toward the base from joint 1 (facing {f})")
        # yaw +20 at joint 0: the next joint swings right
        a = math.radians(20)
        y1 = add(pivot0, add([x * math.cos(a) for x in fw], [x * math.sin(a) for x in rt]), 2.0)
        c(close(V[f"yaw{f}_1"][:3], y1), f"yaw +20 at joint 0: joint 1 swings 20 deg to the right (facing {f})")
        # limits: past them = at them
        for j in range(3):
            c(close(V[f"lim{f}_{j}"], V[f"atlim{f}_{j}"]), f"limits: pitch / yaw past +-90 / +-20 act as at the limit (facing {f}, part {j})")
        for t in range(20):
            for j in range(3):
                s = V[f"rnd{f}_{t}_{j}"]
                c(abs(math.sqrt(sum(x * x for x in s[3:])) - 1.0) < 1e-9, f"unit quaternion (facing {f})")
            for j in range(2):
                a0, a1 = V[f"rnd{f}_{t}_{j}"][:3], V[f"rnd{f}_{t}_{j + 1}"][:3]
                c(abs(math.dist(a0, a1) - (js[j + 1] - js[j])) < 1e-9, f"segment length kept (facing {f}, part {j})")
                car = V[f"carry{f}_{t}_{j}"]
                c(close([x - 0.5 for x in car], a1, 1e-9), f"joint {j + 1} is where segment {j} carries it (facing {f})")
    return bad


def rotm(ax, deg):
    a = math.radians(deg)
    c, sn, t = math.cos(a), math.sin(a), 1 - math.cos(a)
    x, y, z = ax
    return [[t * x * x + c, t * x * y - sn * z, t * x * z + sn * y], [t * x * y + sn * z, t * y * y + c, t * y * z - sn * x],
            [t * x * z - sn * y, t * y * z + sn * x, t * z * z + c]]


def mm(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def mv(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


def limb_point(fw, rt, K, A, B):
    """Limb coordinates (K along, A right, B up; the base's cell spans [0, 1)) -> relative to the base block's corner."""
    return [0.5 + fw[0] * (K - 0.5) + rt[0] * (A - 0.5), B, 0.5 + fw[2] * (K - 0.5) + rt[2] * (A - 0.5)]


def fk_spec(facing, hinges, v, pts):
    """Independent forward kinematics (matrices): rest point x of segment j -> W_j + R_j (x - P_j)."""
    fw = [[0, 0, 1], [-1, 0, 0], [0, 0, -1], [1, 0, 0]][facing]
    rt = [-fw[2], 0, fw[0]]
    R = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    W = prev = None
    out = []
    for j, (k0, a0, b0, n) in enumerate(hinges):
        P = limb_point(fw, rt, k0 + n / 2.0, a0 + n / 2.0, b0 + n / 2.0)
        if j == 0:
            W = P[:]
        else:
            d = mv(R, [P[i] - prev[i] for i in range(3)])
            W = [W[i] + d[i] for i in range(3)]
        prev = P
        R = mm(R, mm(rotm([0, 1, 0], -max(-20, min(20, v[2 * j + 1]))), rotm(rt, max(-90, min(90, v[2 * j])))))
        out.append([[W[i] + mv(R, [x[i] - P[i] for i in range(3)])[i] for i in range(3)] for x in pts(j, fw, rt)])
    return out


def kin3_checks(V, label=""):
    """Hinges of any size: the part entity's transform (LimbKinematics.carry) against fk_spec; anchors; rest."""
    bad = []
    sets = {"e2": [[1, 0, 0, 2], [4, -1, 0, 2], [7, 0, -1, 2]], "tp": [[2, -2, -2, 5], [8, -1, -1, 3], [12, 0, 0, 1]],
            "o3": [[3, -1, -1, 3], [7, -1, -1, 3]]}

    def pts_of(hs):
        def pts(j, fw, rt):
            k0, a0, b0, n = hs[j]
            out = [limb_point(fw, rt, k0 + (n if c & 1 else 0), a0 + (n if c & 2 else 0), b0 + (n if c & 4 else 0)) for c in range(8)]
            return out + [limb_point(fw, rt, k0 + n + 0.5, 0.5, 0.5)]
        return pts
    for f in range(4):
        for t in range(8):
            for name, hs in sets.items():
                key = f"{name}_{f}_{t}"
                if f"{key}_v" not in V:
                    bad.append(f"missing {key}")
                    continue
                spec = fk_spec(f, hs, V[f"{key}_v"], pts_of(hs))
                for j in range(len(hs)):
                    car = V[f"{key}_car{j}"]
                    for c in range(9):
                        if math.dist(car[3 * c:3 * c + 3], spec[j][c]) > 1e-9:
                            bad.append(f"{name} facing {f} pose {t}: segment {j} point {c} at {car[3 * c:3 * c + 3]}, spec {spec[j][c]}")
                            break
                    anc, piv = V[f"{key}_anc{j}"], V[f"{key}_piv{j}"]
                    off = [anc[i] + 0.5 - piv[i] for i in range(3)]
                    if any(abs(o - (0.0 if hs[j][3] % 2 else -0.5)) > 1e-9 for o in off):
                        bad.append(f"{name} {f}: anchor block of hinge {j} is not the pivot cell (odd) / half a cell below it (even): {off}")
                    if t == 0 and any(abs(x - y) > 1e-9 for x, y in zip(V[f"{key}_pose{j}"], anc + [1, 0, 0, 0])):
                        bad.append(f"{name} {f}: at rest part {j} sits on its anchor block, not turned")
    return bad


def main():
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    jdk = jdk or os.environ.get("JAVA_HOME")
    javac = str(Path(jdk) / "bin" / "javac") if jdk else shutil.which("javac")
    if not javac or not Path(javac).exists():
        javac = shutil.which("javac")
    java = str(Path(javac).with_name("java"))
    SRC = {k: (J / k).read_text(encoding="utf-8") for k in PURE}
    out, err = run_harness(javac, java, SRC)
    check(out is not None, "harness compiles and runs" + ("" if out else "\n" + err[-3000:]))
    if out is None:
        print(f"limb: {PASS}/{PASS + FAIL} checks passed")
        return 1
    V, C = parse(out)
    # ---- layout ----
    fg = C["finger"]
    check(fg["err"] == 0 and fg["j"] == "[2,4,6]" and fg["f"] == "[1]" and fg["s"] == ["[2,3]", "[4,5]", "[6,7]"],
          f"finger (block, joint, block, joint, block, joint, block): 3 joints at 2/4/6, 4 segments, the first fixed - {fg}")
    b = C["bare"]
    check(b["err"] == 0 and b["j"] == "[1,3,5]" and b["f"] == "[]", f"a joint right at the base: the base is the fixed segment - {b}")
    ls = C["long_seg"]
    check(ls["err"] == 0 and ls["s"] == ["[3,4,5]", "[6,7]"], f"segments longer than one block stay together - {ls}")
    em = C["end_mid"]
    check(em["err"] == 0 and em["j"] == "[2]" and em["s"] == ["[2,3]"], f"the chain ends at the first gap - {em}")
    check(C["nojoint"]["err"] == 1, "no joint: refused (nothing moves)")
    check(C["axis"]["err"] == 2 and C["axis"]["at"] == 4, "a joint turned across the limb: refused, at that cell")
    check(C["many"]["err"] == 3 and C["many"]["at"] == 25, f"more than 24 joints (LIMB-10; was 6): refused - {C['many']}")
    check(C["toolong"]["err"] == 4, "more than 16 cells in front of the base: refused")
    check(C["maxlen"]["err"] == 0, "exactly 16 cells: fine")
    # ---- LIMB-2 layouts (hinges of any size) ----
    H = lambda k: C["H:" + k]
    check(H("t3")["err"] == 0 and H("t3")["h"] == "2/-1/-1/3;7/-1/-1/3" and H("t3")["n"] == "45,36" and H("t3")["f"] == "[1]",
          f"3x3 limb: two hinges, each segment = its cube + the blocks of its cross-section up to the next hinge - {H('t3')}")
    check(H("t2")["err"] == 0 and H("t2")["h"] == "1/0/0/2;4/-1/0/2" and H("t2")["n"] == "12,12",
          f"2x2 hinges off-centre on the line (either quarter): found by where the line meets them - {H('t2')}")
    check(H("taper")["err"] == 0 and H("taper")["h"] == "2/-2/-2/5;8/-1/-1/3;12/0/0/1" and H("taper")["n"] == "150,36,2",
          f"tapering limb 5x5 -> 3x3 -> 1x1 - {H('taper')}")
    check(H("stray")["n"] == "37", f"blocks outside the hinge's cross-section are not taken; a slice with only the line block is - {H('stray')}")
    check(H("gap")["err"] == 0 and H("gap")["n"] == "36", f"an empty slice of the cross-section ends the limb - {H('gap')}")
    check(H("broken")["err"] == 5 and H("broken")["at"] == 3, f"a hinge with a cell missing: refused at that slice - {H('broken')}")
    G = lambda k: C.get("G:" + k)
    check(G("s_mid") == (0, 0, 27 + 18, 1), f"LIMB-8: a middle segment read again up to the next hinge, its prism only (a block outside it stays) - {G('s_mid')}")
    check(G("s_gap") == (8, 11, -1, -1), f"LIMB-8: a middle segment that no longer reaches the next hinge is refused at the gap - {G('s_gap')}")
    check(G("s_last") == (0, 0, 27 + 18 + 1, 1), f"LIMB-8: the last segment read to its first empty slice - {G('s_last')}")
    check(G("s_size") is not None and G("s_size")[0] == 5, f"LIMB-8: a hinge of another size is refused (the whole leg goes back for that) - {G('s_size')}")
    check(G("s_newjoint") == (6, 11, -1, -1), f"LIMB-8: a new joint in the segment is refused - {G('s_newjoint')}")
    check(G("s_edit") == (0, 0, 27 + 9 + 2, 1), f"LIMB-8: an edited segment (blocks taken off / added in its prism) is read as it is now - {G('s_edit')}")
    check(H("badface")["err"] == 2 and H("badface")["at"] == 2, f"a hinge facing the wrong way: refused - {H('badface')}")
    check(H("offline")["err"] == 6 and H("offline")["at"] == 6, f"a hinge beside the line inside a segment: refused - {H('offline')}")
    check(H("corrupt")["err"] == 5 and H("corrupt")["at"] == 2, f"the line entering a hinge anywhere but its first slice: refused - {H('corrupt')}")
    check(H("long5")["err"] == 0 and H("toolong5")["err"] == 4 and H("toolong5")["at"] == 321,
          f"length limit scales with the largest hinge: 64 slices per cell (LIMB-10; 320 with a 5x5) - {H('long5')['err']} / {H('toolong5')}")
    bad3 = kin3_checks(V)
    check(not bad3, "hinge kinematics (2x2 off-centre, 5x5 -> 3x3 -> 1x1, 3x3; 4 facings; rest + 7 random poses): every cube corner "
          "and the next cell carried where an independent matrix chain puts them; anchor block = pivot cell / half a cell below"
          + ("" if not bad3 else ": " + "; ".join(bad3[:4])))
    # ---- hinge shape: Java = generator; models + blockstates = collision shapes ----
    sys.path.insert(0, str(ROOT / "tools/ai/limb"))
    import hinge_models as HM
    ok_m = True
    for n in HM.SIZES:
        py = []
        x = -0.05
        xs = []
        while x <= n + 0.05:
            xs.append(x)
            x += 0.37
        ys, zs = [], []
        y = -0.05
        while y <= n + 0.05:
            ys.append(y)
            y += 0.29
        z = -0.05
        while z <= n + 0.05:
            zs.append(z)
            z += 0.31
        py = "".join(str(HM.material(n, xx, yy, zz)) for xx in xs for yy in ys for zz in zs)
        ok_m = ok_m and py == C.get("M:" + str(n))
    check(ok_m, "hinge material: the Java formula and the model generator's agree at every sample point (all sizes)")
    rot_ok, rot_bad = True, ""
    for n in HM.SIZES:
        for cell in range(n ** 3):
            loc = HM.cell_local(n, cell)
            south = {(x, y, z) for x in range(16) for y in range(16) for z in range(16) if HM.material(n, *loc(x, y, z))}
            for f, fname in enumerate(("south", "west", "north", "east")):
                vox = south
                for _ in range(HM.FACING_Y[fname] // 90):
                    vox = {(15 - z, y, x) for (x, y, z) in vox}
                card = len(vox)
                sm = 0
                for (x, y, z) in sorted(vox):
                    i = (x * 16 + y) * 16 + z
                    sm = (sm + (i + 1) * (i % 97 + 1)) % 2147483647
                if C.get(("X", n, f, cell)) != (card, sm):
                    rot_ok = False
                    rot_bad = rot_bad or f" (first: {n}x{n} cell {cell} facing {fname})"
    check(rot_ok, "every hinge cell in every facing: the model (south, turned by its blockstate) covers exactly the voxels of the "
          "block's collision / outline shape" + rot_bad)
    # ---- kinematics ----
    bad = kin_checks(V)
    check(not bad, "forward kinematics (4 facings: rest, up, curl, sideways, limits, lengths, carried pivots)" + ("" if not bad else ": " + "; ".join(sorted(set(bad))[:6])))
    # ---- joint table ----
    lims = V["lims"]
    check(close(lims, [-90, 90, -20, 20] * 3), f"joint limits: pitch +-90, yaw +-20 - {lims}")
    check(V["speed"][2] == 6 and V["speed"][0] == 45.0, f"two rows per joint, 45 deg/s by default - {V['speed']}")
    check(close(V["clamp"], [90, -20, -90, 7]), f"targets past the limits are clamped - {V['clamp']}")
    run = V["run"]
    check(abs(run[0] - 40) <= 1 and close(run[1:], [90, -20, -90, 7]), f"90 deg at 45 deg/s takes 2 s (40 ticks), lands exactly - {run}")
    check(close(V["red"], [60, -60, 0, 60, 20, -20, 0]), f"redstone: top +60 / back-bottom -60 per joint, right +20 / left -20 - {V['red']}")
    check(close(V["all"], [60, -20] * 3), "all: every joint's pitch and yaw targets")
    # ---- mutants of the kinematics ----
    kin = SRC["limb/LimbKinematics.java"]
    mutants = [
        ("yaw sign (positive = left)", "CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yaw)", "CraneRigMath.axisAngle(0.0, 1.0, 0.0, yaw)"),
        ("joint turned in the world frame, not the parent's", "q = CraneRigMath.normalize(CraneRigMath.mul(q, CraneRigMath.mul(",
         "q = CraneRigMath.normalize(CraneRigMath.mul(CraneRigMath.mul("),
        ("next pivot not carried by the parent", "double[] d = CraneRigMath.rotate(q, p[0] - prev[0], p[1] - prev[1], p[2] - prev[2]);",
         "double[] d = {p[0] - prev[0], p[1] - prev[1], p[2] - prev[2]};"),
        ("step from the base instead of from the previous joint", "double[] d = CraneRigMath.rotate(q, p[0] - prev[0], p[1] - prev[1], p[2] - prev[2]);",
         "double[] d = CraneRigMath.rotate(q, p[0] - 0.5, p[1] - 0.5, p[2] - 0.5);"),
        ("pitch about the forward axis", "CraneRigMath.axisAngle(s[0], s[1], s[2], pitch)", "CraneRigMath.axisAngle(s[2], 0.0, -s[0], pitch)"),
        ("limits ignored", "double pitch = clamp(value(values, 2 * j), pitchMin(hinges[j]), pitchMax(hinges[j])), yaw = clamp(value(values, 2 * j + 1), YAW_MAX);",
         "double pitch = value(values, 2 * j), yaw = value(values, 2 * j + 1);"),
        ("even hinge: anchor offset not turned with the part", "double[] o = CraneRigMath.rotate(q, a[0] + 0.5 - p[0], a[1] + 0.5 - p[1], a[2] + 0.5 - p[2]);",
         "double[] o = {a[0] + 0.5 - p[0], a[1] + 0.5 - p[1], a[2] + 0.5 - p[2]};"),
        ("even hinge: pivot on a cell centre instead of the cube's centre", "double half = (hinge[3] - 1) / 2.0;", "double half = (hinge[3] - 1) / 2;"),
    ]
    if "--fast" not in sys.argv:
        for name, old, new in mutants:
            if old not in kin:
                check(False, f"mutant '{name}': pattern not found")
                continue
            srcs = dict(SRC)
            srcs["limb/LimbKinematics.java"] = kin.replace(old, new, 1)
            mo, me = run_harness(javac, java, srcs)
            caught = mo is None or bool(kin_checks(parse(mo)[0])) or bool(kin3_checks(parse(mo)[0]))
            check(caught, f"mutant caught: {name}")
    # ---- game wiring (source) ----
    rd = lambda rel: (J / rel).read_text(encoding="utf-8")
    part, base, asm, blk, joint, reg, mod, cmd = (rd("crane/rig/CranePartEntity.java"), rd("limb/LimbBaseBlockEntity.java"), rd("limb/LimbAssembler.java"),
                                                  rd("limb/LimbBaseBlock.java"), rd("limb/LimbJointBlock.java"), rd("limb/LimbRegistry.java"),
                                                  rd("RadarAddonMod.java"), rd("limb/LimbCommands.java"))
    co = part[part.index("private void claimOwner()"):]
    co = co[:co.index("\n\t}\n")]
    check("base.bind(this)" in co and "other.bindPart(this)" in co and co.index("base.bind(this)") < co.index("other.bindPart(this)")
          and co.index("other.bindPart(this)") < co.index("disassemble();"),
          "crane part entity: the crane base is asked first (unchanged), then any CranePartOwner, then the orphan rule")
    check("public boolean bindPart(CranePartEntity part)" in base and "implements CranePartOwner" in base, "the limb base owns its parts through CranePartOwner")
    tk = base[base.index("public void tick() {"):]
    tk = tk[:tk.index("\n\t}\n")]
    check("isLiveMinecraftLevel(level)" in tk and tk.index("s.step()") < tk.index("LimbKinematics.solve(") < tk.index("e.beforePose();")
          < tk.index("e.setPose("), "tick: live level only; servo -> kinematics -> beforePose -> setPose (as the crane base, RIG-S1)")
    check("f.tick(s);" in tk and "follow.onPacket(got, serverTime, System.nanoTime());" in base and "NBT_TIME, level.getGameTime()" in base,
          "client joints follow the server's progress (CraneRigFollow, RIG-S2): packets carry the server's game time")
    check("moving && ++syncAge >= SYNC_TICKS || !moving && wasMoving" in tk and "SYNC_TICKS = 20" in base,
          "server sends the joints while moving (every 20 ticks, within CraneRigFollow's 40) and once when they stop")
    asm_a = asm[asm.index("public static LimbAssembly assemble("):asm.index("public static LimbAssembly disassemble(")]
    check(asm_a.index("c.fillFromWorld(") < asm_a.index("c.removeBlocksFromWorld(") < asm_a.index("level.addFreshEntity(e)")
          and "e.setOwner(base);" in asm_a and "if (!chain.ok())" in asm_a,
          "assembly: laid out first (errors leave the world untouched), every part captures before any removes, then the entities")
    asm_d = asm[asm.index("public static LimbAssembly disassemble("):]
    check("for (int i = present.length - 1; i >= 0; i--)" in asm_d and asm_d.index("e.snapPose(") < asm_d.index("e.setOwner(null);")
          < asm_d.index("e.disassemble();") and "if (!missing.isEmpty() && !force)" in asm_d,
          "putting back: deepest first, snapped to rest, no half limb unless the base was broken")
    rm = base[base.index("public void remove() {"):]
    check("LimbAssembler.disassemble(sl, worldPosition, facing(), parts, hinges, boundNow(), currentPose(), out, true)" in rm[:800], "base broken: the parts go back (forced)")
    # LB-2 (user 11-18: outer parts lost on putting back, assembling again did not help): a part out over a ship chunk VS
    # does not load was skipped as gone (only its rest chunk was checked) - now it is gone only with the entities of the
    # chunk it stands in loaded, and the base keeps those chunks loaded while the leg is assembled
    pc = rd("limb/LimbPartChunks.java")
    check("LimbPartChunks.entitiesLoaded(level, now)" in asm_d and "LimbPartChunks.entitiesLoaded(level, pivot)" in asm_d
          and "LimbPartChunks.anchor(base, pose[i])" in asm_d and "level.isLoaded(pivot)" not in asm_d,
          "LB-2: putting back counts a part gone only when the entities of its current and rest chunks are loaded")
    tk = base[base.index("public void tick() {"):base.index("private void rebind(")]
    check("LimbPartChunks.keep((ServerLevel) level, worldPosition, pose," in tk and "!client" in tk[tk.index("LimbPartChunks.keep") - 200:tk.index("LimbPartChunks.keep")]
          and tk.index("LimbPartChunks.keep") < tk.index("rebind(pose);"),
          "LB-2: the server base keeps its parts' chunks loaded every few ticks, before looking parts up")
    check("addRegionTicket(TICKET, c, 0," in pc and "TicketType.create(\"radaraddon_limb_part\"" in pc and "LIFE = 100" in pc
          and "areEntitiesLoaded(" in pc,
          "LB-2: a lapsing level-33 ticket per part chunk (lapses once the base stops ticking), entities-loaded check")
    check("LimbAssembler.disassemble(sl, worldPosition, facing(), parts, hinges, boundNow(), currentPose(), false)" in base,
          "LB-2: the click passes the parts' current pose")
    # LIMB-8: one segment edited on its own
    eo = base[base.index("private void editOut("):base.index("public boolean editIn(")]
    check(eo.index("gait == LimbGait.TROT || gait == LimbGait.CRAWL") < eo.index("s.snapTo(i, 0.0);") < eo.index("p.snapPose(")
          < eo.index("e.disassemble();") < eo.index("out[j] = true;") and "!damage.usable()" in eo and "dropFoot(sl);" in eo
          and "if (e.isAlive()) {" in eo,
          "LIMB-8: out - not walking, not broken; the leg straight (servo and parts at rest), then that segment's blocks; refused if Create keeps it")
    ei = base[base.index("public boolean editIn("):base.index("public boolean editIn(") + 1600]
    check("LimbAssembler.assembleSegment(sl, worldPosition, facing(), hinges[j], next)" in ei and "parts.set(j, o.parts.get(0));" in ei
          and "out[j] = false;" in ei and "next < 0 && o.foot != null" in ei,
          "LIMB-8: in - that segment read again from the world into a new part entity in its place (the last one's foot again)")
    tg8 = base[base.index("private void toggle("):base.index("private void clearTable()")]
    check(tg8.index("if (assembled && anyOut())") < tg8.index("LimbAssembler.disassemble("), "LIMB-8: a click on the base with segments out puts them back on first")
    pf = base[base.index("private void publishFoot("):base.index("private void publishFoot(") + 700]
    check("return damage.usable() && !anyOut();" in base and pf.index("damage.usable() ? VsPhysics.shipAt(") < pf.index("if (anyOut()) {") < pf.index("if (ship == null)"),
          "LIMB-8: a leg with a segment out leaves the walk and pushes nothing")
    tk8 = base[base.index("public void tick() {"):base.index("private void rebind(")]
    check(tk8.index("if (anyOut()) {") < tk8.index("double[][] pose = LimbKinematics.solve(") and "editOut(j," in tk8,
          "LIMB-8: the wrench's request runs in the base's tick; the leg holds straight while a segment is out")
    check("compound.putIntArray(NBT_OUT," in base and "compound.contains(NBT_OUT, Tag.TAG_INT_ARRAY)" in base and 'NBT_OUT = "LimbOut"' in base,
          "LIMB-8: the segments out are saved (add-only key)")
    check("LimbAssembler.disassemble(sl, worldPosition, facing(), parts, hinges, boundNow(), currentPose(), out, true);" in base
          and "if (out != null && i < out.length && out[i]) {" in asm,
          "LIMB-8: the base broken - the segments out are in the world already, the rest go back")
    ji, se, hb8 = rd("limb/LimbJointInteraction.java"), rd("limb/LimbSegmentEdit.java"), rd("limb/LimbHingeBlock.java")
    check("AllItems.WRENCH.isIn(player.getItemInHand(hand))" in ji and "be.requestEditOut(j, sp);" in ji and "!player.level().isClientSide()" in ji
          and "AllInteractionBehaviours.registerBehaviour(r.get(), b);" in se and "LimbSegmentEdit::commonSetup" in rd("limb/LimbRegistry.java"),
          "LIMB-8: a wrench on a joint of the moving leg asks its base (server); every hinge block registered")
    check("player.isShiftKeyDown() || !AllItems.WRENCH.isIn(" in se and "be.outAt(pos)" in se and "LimbSegmentEdit.fromJoint(level, pos, state, player, hand)" in hb8
          and "super.use(state, level, pos, player, hand, hit)" in hb8,
          "LIMB-8: a wrench on the joint in the world puts its segment back on; anything else is the block's own use")
    # LIMB-8b: glued decorations outside the cross-section go with their segment; the base keeps the glue
    gd = asm[asm.index("static void glued("):asm.index("static void glueOf(")]
    check("taken.contains(t)" in gd and "k < k0 || k > k1" in gd and "a0 - GLUE_SIDE" in gd and "cell(level, t, facing) != LimbChain.BLOCK" in gd
          and "SuperGlueEntity.isGlued(level, p, d, cache)" in gd and "GLUE_SIDE = 4" in asm,
          "LIMB-8b: glued blocks join a segment only inside its slices and 4 cells of its cross-section, never another segment / the base / a joint")
    asm_a2 = asm[asm.index("public static LimbAssembly assemble("):asm.index("public static LimbAssembly assembleSegment(")]
    check(asm_a2.index("taken.add(base);") < asm_a2.index("glued(level, base, facing, ps, chain.hinges[j],") < asm_a2.index("c.fillFromWorld(")
          < asm_a2.index("c.removeBlocksFromWorld(") < asm_a2.index("takeGlue(base, glue)") and "total > LimbChain.MAX_BLOCKS" in asm_a2
          and "LimbLeg.footCell(chain.cells.get(last)" in asm_a2,
          "LIMB-8b: decorations found before capture, glue taken after the blocks; the foot from the chain's own cells")
    check("glued(level, base, facing, ps, hinge, next >= 0 ? next - 1 : k1, taken);" in asm and "glueOf(level, ps, -1, glue);" in asm,
          "LIMB-8b: one segment put back on takes its glued decorations too")
    check("LimbAssembler.putGlue(sl, worldPosition, glue, -1);   // LIMB-8b" in base and "LimbAssembler.putGlue(sl, worldPosition, glue, seg);" in base
          and "glue.removeIf(g -> (int) g[0] == seg);" in base and "glue.addAll(o.glue);" in base and 'NBT_GLUE = "LimbGlue"' in base
          and "!clientPacket && !glue.isEmpty()" in base,
          "LIMB-8b: the base keeps the glue (saved, add-only), puts a segment's back when it goes out, all of it when the leg goes back")
    check("isMovementAllowed" in asm and "getDestroySpeed(level, p) < 0.0F" in asm and "instanceof LimbBaseBlock" in asm,
          "cells: unbreakable / immovable blocks and another base end the limb (Create's movement rules)")
    check("LimbJointBlock.along(st, facing)" in asm and "instanceof LimbHingeBlock" in asm, "a joint (any size) must face along the limb")
    hb = rd("limb/LimbHingeBlock.java")
    pwd = hb[hb.index("public void playerWillDestroy("):]
    pwd = pwd[:pwd.index("\n\t}\n")]
    obe = hb[hb.index("public void onBlockExploded("):]
    obe = obe[:obe.index("\n\t}\n")]
    check("public void onRemove(" not in hb and "removeRest(level, pos, state);" in pwd and "removeRest(level, pos, state);" in obe
          and "!removing" in pwd and "!removing" in obe,
          "hinge cube: a player breaking a cell or an explosion takes the rest; nothing else does (Create moving it, a VS ship "
          "assembly relocating it - LIMB-2 real-game run - /setblock)")
    check("!player.isCreative() && cell(state) != 0" in pwd and "level.destroyBlock(zero, true, player);" in pwd
          and "level.destroyBlock(zero, true);" in obe
          and not any("PushReaction" in rd(f"limb/{x}.java") for x in ("LimbHingeBlock", "LimbJointBlock", "LimbHinge2Block", "LimbHinge3Block", "LimbHinge5Block")),
          "hinge cube: one item (cell 0's loot) in survival and explosions, none in creative; default push reaction (Create refuses "
          "to move BLOCK - LIMB-2 real-game run)")
    spb = hb[hb.index("public void setPlacedBy("):]
    spb = spb[:spb.index("\n\t}\n")]
    gsp = hb[hb.index("public BlockState getStateForPlacement("):]
    gsp = gsp[:gsp.index("\n\t}\n")]
    check("if (level.isClientSide || n == 1)" in spb and "canBeReplaced(ctx)" in gsp and "isOutsideBuildHeight(p)" in gsp
          and "d.getAxis().isHorizontal() ? d : ctx.getHorizontalDirection()" in gsp,
          "hinge cube placed whole by its item (server places the other cells) only where every cell is free; grows out of the clicked face")
    rd_ = base[base.index("protected void read("):]
    check('int size = t.contains("N", Tag.TAG_INT) ? t.getInt("N") : 1;' in rd_ and 't.putInt("N", hinges[i][3]);' in base
          and 'ths.add(new int[] {t.getInt("K"), t.getInt("A"), t.getInt("B"), size, t.getInt("W")});'.replace("ths", "hs") in rd_,
          "base saves each hinge (K / A / B / N, new keys only); a LIMB-1 row (K only) reads as a 1x1 on the line")
    check("IBE.onRemove(state, level, pos, newState)" in blk and "be.requestToggle(sp)" in blk and "be.setRedstone(up, down, left, right)" in blk,
          "base block: removal through Create's IBE, click toggles next tick, redstone in a block tick")
    check('register("limb_base"' in reg and 'register("limb_joint"' in reg and "LimbRegistry.register(bus)" in mod, "registry: new ids only, registered on the mod bus")
    check('Commands.literal("radar_limb").requires(s -> s.hasPermission(2))' in cmd and "player.pick(8.0, 1.0F, false)" in cmd, "debug command: operators, the looked-at base")
    # real-game run 11-16: parts went black (Flywheel 0.6.11 never re-allocates a light volume's texture when its box grows)
    lit, flw = rd("crane/rig/CranePartLighter.java"), rd("client/FlwLightVolumeMove.java")
    tl = lit[lit.index("public boolean tickLightListener() {"):]
    tl = tl[:tl.index("\n\t}\n")]
    check(tl.index("growBoundsForEdgeData(bounds);") < tl.index("FlwLightVolumeMove.bind(lightVolume)") < tl.index("lightVolume.move(bounds);")
          < tl.index("FlwLightVolumeMove.fit(lightVolume, was)") < tl.index("} finally {") < tl.index("FlwLightVolumeMove.unbind(lightVolume, was)"),
          "part lighter: the move is wrapped in bind -> move -> fit, unbind in a finally (the texture follows the box's size)")
    fit = flw[flw.index("public static void fit("):]
    fit = fit[:fit.index("\n\t}\n")]
    check("GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RG8, nx, ny, nz, 0, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);" in fit
          and "if (nx != was[0] || ny != was[1] || nz != was[2])" in fit
          and "volume.bind();" in flw and "volume.unbind();" in flw and "GlTextureUnit.fromGlEnum(was[3]).makeActive();" in flw,
          "light texture re-allocated only when the size changed, in Flywheel's own format (RG8 / RG / unsigned byte); texture unit restored")
    # SH-1 (user 11-18 「你没看出来有阴影bug吗」): on a VS ship the shader reads the volume through the world AABB of its box
    # (right only while the ship is not turned) - a part on a ship keeps its volume one light all through after every fill
    flat = rd("client/FlwLightVolumeFlat.java")
    ctor = lit[lit.index("public CranePartLighter(CranePartContraption contraption) {"):]
    ctor = ctor[:ctor.index("\n\t}\n")]
    on_ship = lit[lit.index("private static boolean onShip("):]
    on_ship = on_ship[:on_ship.index("\n\t}\n")]
    hooks = [lit[lit.index(sig):] for sig in ("public void onLightUpdate(", "public void onLightPacket(")]
    hooks = [h[:h.index("\n\t}\n")] for h in hooks]
    check(ctor.index("super(contraption);") < ctor.index("flat = onShip(contraption);") < ctor.index("FlwLightVolumeFlat.flatten(lightVolume);")
          and "VS2ReflectionHelper.isOfficialShipyardChunk(lv, p.getX() >> 4, p.getZ() >> 4)" in on_ship
          and all(h.index("super.") < h.index("if (flat)") < h.index("FlwLightVolumeFlat.flatten(lightVolume);") for h in hooks)
          and tl.index("FlwLightVolumeMove.unbind(lightVolume, was)") < tl.index("if (flat) {") < tl.index("FlwLightVolumeFlat.flatten(lightVolume);")
          < tl.index("return true;"),
          "part lighter on a ship: the volume evened out after the first fill, each move and each light update (SH-1)")
    fl = flat[flat.index("public static void flatten("):]
    fl = fl[:fl.index("\n\t}\n")]
    check('LightVolume.class.getDeclaredField("lightData")' in fl and 'LightVolume.class.getDeclaredMethod("markDirty")' in fl
          and "volume.getVolume().forEachContained(" in fl and "buf.order() == ByteOrder.LITTLE_ENDIAN" in fl
          and "for (int i = 0; i + 1 < buf.capacity(); i += 2)" in fl and "dirty.invoke(volume);" in fl
          and "broken = true;" in fl and "if (broken || volume == null)" in fl,
          "even light: brightest sampled cell (block, sky) over the whole buffer, marked for upload; a reflection failure logged once, then left alone")
    # ---- LIMB-3 test walker (user 11-17) wiring; the walk itself: tools/ai/test_limb_walk.py ----
    tk3 = base[base.index("public void tick() {"):]
    tk3 = tk3[:tk3.index("\n\t}\n")]
    check(tk3.index("gaitTargets(s, level.getGameTime(), !client);") < tk3.index("f.tick(s);") < tk3.index("s.step();")
          and "if (client && f != null && gait == LimbGait.OFF && !core)" in tk3
          and tk3.index("boolean core = coreDriven();") < tk3.index("coreTargets(s);") < tk3.index("gaitTargets(s, level.getGameTime(), !client);"),
          "walker tick: the gait's targets from this level's game time on both sides before the servo steps (LIMB-7b: the new "
          "core's angles instead while it drives); the client follows packets only when no gait and no core runs")
    srv = tk3[tk3.index("if (!client) {"):]
    check(srv.index("publishFoot(sl, s);") < srv.index("relaxing && !s.moving()") and tk3.index("e.setPose(") < tk3.index("publishFoot(sl, s);"),
          "walker tick (server): the foot goes to the ship's physics after the parts are posed; relaxed legs take their feet off once still")
    pf = base[base.index("private void publishFoot("):]
    pf = pf[:pf.index("\n\t}\n")]
    check("VsPhysics.shipAt(sl, worldPosition)" in pf and "VsPhysics.footController(ship)" in pf and "VsPhysics.pointToWorld(ship," in pf
          and ", false)" in pf and "new WheelLevelProbe(sl)" in pf and "System.nanoTime()" in pf and "dropFoot(sl);" in pf
          and "VsPhysics.wake(ship)" in pf and "getGameTime() % 20L == 0L" in pf,
          "foot published through VsPhysics only (simulation transform), ground from loaded chunks on the main thread (WheelLevelProbe), "
          "stamped; not on a ship -> taken off; a walking / rising walker kept awake once a second")
    tg = base[base.index("private void toggle("):]
    tg = tg[:tg.index("\n\t}\n")]
    rm3 = base[base.index("public void remove() {"):]
    rm3 = rm3[:rm3.index("\n\t}\n")]
    check(tg.index("dropFoot(sl);") < tg.index("clearTable();") and rm3.index("dropFoot(sl);") < rm3.index("LimbAssembler.disassemble(")
          and "foot = o.foot == null ? null : o.foot.clone();" in tg,
          "foot taken off the physics before putting back / when the base breaks; foot cell kept from the assembly")
    check("LimbLeg.footCell(chain.cells.get(last), chain.hinges[last])" in asm, "assembly finds the foot: the tip cell of the last segment")
    gt = base[base.index("private void gaitTargets("):]
    gt = gt[:gt.index("\n\t}\n")]
    check(("now < gaitStart || gaitStop >= 0L && LimbGait.stopped(stopTicks, gaitRamp)" in gt
           or "now < gaitStart || gaitStop >= 0L && (idle || LimbGait.stopped(stopTicks, gaitRamp))" in gt)   # LIMB-5: at no throttle at once
          and ("LimbGait.STAND_SPEED : LimbGait.walkSpeed(g, l)" in gt or "LimbPose.standServo(jumping, poseMoving(now), LimbPose.gap(s.values(), t)) : LimbGait.walkSpeed(g, l)" in gt)
          and "if (server && gaitStop >= 0L)" in gt and 'g.contains("A", Tag.TAG_DOUBLE) ? g.getDouble("A") : gaitCycle' in base,
          "gait: standing until the shared start tick, slowing down over a cycle after a stop (then the server ends the walk); 20 / 180 deg/s "
          "(R2: over the walk's ramp, LimbGait#rampTicks - an R1 walk without the key keeps its cycle; the walking speed 400 deg/s; R3b: a sprint's servos faster, LimbGait#walkSpeed)")
    check("if (assembled && servo != null && gait == LimbGait.OFF)" in base and base.count("endGait();") >= 3,
          "redstone does not fight a gait; a manual joint / all / speed command ends it (the feet stay)")
    w3 = base[base.index("protected void write("):base.index("protected void read(")]
    r3 = base[base.index("protected void read("):]
    check('NBT_FOOT = "LimbFoot", NBT_GAIT = "LimbGait"' in base and "compound.putIntArray(NBT_FOOT, foot);" in w3
          and "compound.put(NBT_GAIT, g);" in w3 and w3.index("compound.put(NBT_GAIT, g);") > w3.index("if (!clientPacket) {")
          and "if (!clientPacket) {\n\t\t\tcompound.put(NBT_GAIT" not in w3 and "compound.contains(NBT_GAIT, Tag.TAG_COMPOUND)" in r3,
          "leg / gait saved under new keys only (LimbFoot, LimbGait) and sent in the client packet (the client runs the same gait)")
    lw = rd("limb/LimbWalk.java")
    wk = lw[lw.index("public static String walk("):lw.index("public static String stop(")]
    check(wk.index("LimbGait.startDelay(") < wk.index("long start = now + delay;") < wk.index("beginGait(pattern, start,")
          and "if (b.walking())" in wk and "VsPhysics.shipId(VsPhysics.shipAt(level, b.getBlockPos())) == id" in lw,
          "walk: one plan, every leg on the same ship, one start tick for all (when the slowest could stand); not while walking")
    fi = (J / "vs2/VsFootInducer.java").read_text(encoding="utf-8")
    vp = (J / "vs2/VsPhysics.java").read_text(encoding="utf-8")
    users = [f.name for f in J.rglob("*.java") if "VsFootInducer.getOrCreate(" in f.read_text(encoding="utf-8") or "VsFootInducer.peek(" in f.read_text(encoding="utf-8")]
    check("return VsFootInducer.getOrCreate(ship);" in vp and "return VsFootInducer.peek(ship);" in vp and users == ["VsPhysics.java"],
          f"foot physics only through VsPhysics.footController / footControllerIfPresent - {users}")
    ap = fi[fi.index("private void step(PhysShip physShip) {"):]
    check("if (physShip.isStatic())" in fi and "> LimbFootSpec.STALE_NANOS" in ap and "t[0] += dt;" in ap and "s.at(t[0])" in ap
          and "LimbFootContact.effMass(mass, invI, r," in ap and "LimbFootContact.gains(mass, Math.max(1, n - 1))" in ap
          and "physShip.applyInvariantForce(" in ap and "physShip.applyInvariantTorque(" in ap and "VsWheelInducer.physicsDt(now)" in ap,
          "feet physics: none on a frozen ship, stale feet dropped, each foot moved in physics time, effective masses at the foot, "
          "force and torque about the centre of mass, VS's real step length")
    # R1 (user 11-17 「能否让他跑的更快」): the walk's duty travels with the gait (saved, in the packet, both sides use it)
    pm3 = base[base.index("private LimbGaitParams params(int pattern) {"):]
    pm3 = pm3[:pm3.index("\n\t}\n")]
    wp3 = rd("limb/LimbWalkPlan.java")
    check("LimbGait.targets(g, ticks, stopTicks, l, hinges.length)" in gt and "g.duty = gaitDuty;" in pm3 and "LimbGaitParams g = params(pattern);" in gt
          and 'g.putDouble("U", gaitDuty);' in w3 and 'g.contains("U", Tag.TAG_DOUBLE)' in r3
          and "beginGait(pattern, start, plan.params(i));" in wk and "g.duty = duty;" in wp3
          and "LimbWalkPlan.of(pattern, speed, walkFacing, facing, hips, geometry" in lw,   # (R3d: then the centre of mass)
          "R1: the trot's duty by speed goes with the gait to every leg (new key U inside LimbGait), the plan sees each leg's own "
          "geometry (its joints' speed limit)")
    cm3 = rd("limb/LimbCommands.java")
    check(all(f'Commands.literal("{x}")' in cm3 for x in ("stand", "stop", "relax", "legs", "walk")), "walker commands: stand / walk / stop / relax / legs")
    # ---- R2 (user 11-17 「5m/s ... 转向 爬坡 越过障碍 下坡 森林复杂地形」) wiring; the control itself: test_limb_walk.py ----
    ct3 = base[base.index("private void control(ServerLevel sl,"):]
    ct3 = ct3[:ct3.index("\n\t}\n")]
    check(gt.index("LimbGaitParams g = params(pattern);") < gt.index("control(sl, g, l, now, ticks, stopTicks,") < gt.index("LimbGait.targets(g,")
          and "if (server && level instanceof ServerLevel sl)" in gt and gt.index("ctl.apply(g);") > gt.index("} else {"),
          "R2 tick: the server steers and adapts the gait (control) before the targets; the client applies the server's control results")
    check(ct3.index("double target = heading.target(now, going);") < ct3.index("ctl.turn(heading.rate, target, going);") < ct3.index("ctl.steer(g);") < ct3.index("LimbLegControl.phaseOf(g, ticks)")
          < ct3.index(".sample(ship, worldPosition,") < ct3.index("ctl.terrain(g, swing,")
          and "VsPhysics.directionToWorld(ship," in ct3 and "LimbAdapt.leadCorrection(ref + turned, heading)" in rd("limb/LimbHeading.java")
          and "VsPhysics.footControllerIfPresent(ship)" in ct3,
          "R2 control order as the offline walker: turn (heading hold through VsPhysics) -> steer -> phase -> ground sampled -> terrain")
    gp3 = rd("limb/LimbGroundProbe.java")
    check("new WheelLevelProbe(level)" in gp3 and gp3.count("VsPhysics.pointToWorld(ship,") >= 3 and "VsPhysics.linearVelocity(ship)" in gp3
          and "VsPhysics.directionToWorld(ship, new Vec3(0, 1, 0), false)" in gp3 and "feet.groundAlong()" in gp3
          and ("LimbAdapt.plane(ga[0], ga[1], ga[0].length, leg)" in gp3 or "LimbAdapt.plane(ga[0], ga[1], ga[0].length, leg, LimbPose.planeSlope(gr.pitch))" in gp3)
          and "org.valkyrienskies" not in gp3
          and ", true)" not in gp3.replace("Double.isFinite", ""),
          "R2 ground probe: loaded blocks (WheelLevelProbe), the ship only through VsPhysics (simulation transform), the legs' slope from the "
          "ship's feet (VsFootInducer#groundAlong)")
    check(all(f'g.putDouble("{k}",' in w3 for k in ("A", "V", "XA", "XS", "RA", "RS", "SM", "T", "Q")) and 'g.putLong("T0", heading.from);' in w3
          and all(f'g.putDouble("{k}",' in w3 for k in ("C", "P", "W", "L", "H", "U")) and 'g.putLong("S0", gaitStart);' in w3
          and 'NBT_CTL = "LimbCtl"' in base and w3.index("if (clientPacket) {\n\t\t\t\tdouble[] c = ctlNow();") < w3.index("compound.put(NBT_CTL, k);"),
          "R2 NBT add-only: the ramp / speed / hip place / turn as new keys in LimbGait (R1 keys unchanged), the control results (LimbCtl) "
          "only in the client packet")
    tk3b = base[base.index("public void tick() {"):]
    # (R3c: every tick during a jump / a pitch move, else CTL_SYNC_TICKS - the R3c check below)
    check(("gait != LimbGait.OFF && (ctlAge >= CTL_SYNC_TICKS && ctlChanged(CTL_EPS, 0.2)" in tk3b
           or "gait != LimbGait.OFF && (ctlAge >= every && ctlChanged(CTL_EPS, 0.2)" in tk3b and "? 1 : CTL_SYNC_TICKS;" in tk3b)
          and "|| ctlAge >= CTL_SETTLE_TICKS && ctlChanged(CTL_SETTLED_EPS, CTL_SETTLED_EPS)))" in tk3b
          and "static final int CTL_SYNC_TICKS = 2;" in base,
          "R2 control results to the client at most every 2 ticks while they change, and once more within 10 ticks of settling")
    check("groundRef,\n\t\t\t\tgait != LimbGait.OFF ? gaitAlong + (gaitDir < 0 ? -gaitOut : gaitOut) : Double.NaN));" in pf and "public double[][] groundAlong()" in fi,
          "R2 foot spec carries the ground this leg stands / lands on and its hip's place along the walk (R3: its foot's, out from the "
          "hip); the inducer hands the ship's back")
    # ---- R3 (user 11-17 「前肢总是好像跪在台阶或者地上」「机动性肯定是还需要更敏捷的」) wiring ----
    check(all(f'g.putDouble("{k}",' in w3 for k in ("O", "UW", "US")) and all(f'finite(g, "{k}")' in base for k in ("O", "UW", "US"))
          and "g.out = gaitOut;" in base and "g.upright = gaitUpright;" in base and "g.uprightStand = gaitUprightStand;" in base,
          "R3 NBT add-only: the foot out from the hip and the foot-link postures as new keys in LimbGait (absent: the R2 leg)")
    lw3 = rd("limb/LimbWalk.java")
    check("LimbGaitParams g = plan.params(i);\n\t\t\tg.pattern = LimbGait.STAND;\n\t\t\tdouble[] t = LimbGait.targets(g, 0, -1, leg, b.jointCount());" in lw3,
          "R3 walk start waits for the legs to reach the walk's own stand (feet out, foot links upright)")
    check("ctl.asked = heading.rate != 0.0;" in base and base.index("ctl.asked = heading.rate != 0.0;") < base.index("ctl.steer(g);"),
          "R3 client steers with the server's tight-turn allowance (a turn asked)")
    # ---- R3b (user 11-17 「他最快必须跑到80km/h」) wiring ----
    check('Commands.argument("mps", DoubleArgumentType.doubleArg(0.05, 30.0))' in cm3,
          "R3b walk command takes up to 30 m/s (the plan stops where the joints keep up; 80 km/h = 22.2)")
    check("LimbGait.walkSpeed(g, l)" in base and "s.setAngleSpeedMax(SERVO_SPRINT);" in rd("limb/LimbJoints.java"),
          "R3b a sprint's servos run faster (both sides from the synced gait; the servo table allows the sprint's speed)")
    fi3 = rd("vs2/VsFootInducer.java")
    check("int[] col = LimbFootSpec.windowAt(s.cx, s.cz, p[0], p[2]);" in fi3 and "s.window(col[0], col[1])" in fi3
          and "int reach = gridReach(gait != LimbGait.OFF ? gaitSpeed : 0.0), side = 2 * reach + 1;" in base
          and "1 + (int) Math.floor(v * GRID_LEAD_SECONDS)" in base,
          "R3b feet physics: a fast walker publishes a wider ground grid, the physics takes the 3 x 3 around the foot's own column "
          "when it is off the centre's (the physics sees the ship further on than the server's pose; up to 10 m/s the R2 3 x 3)")
    pr3 = rd("limb/LimbGroundProbe.java")
    check("LimbLegControl.outAt(g, ramp, leg)" in pr3 and "LimbAdapt.planeAt(pl, LimbLegControl.footAlong(g))" in pr3,
          "R3 ground probe samples the landing with the foot out from under the hip, the slope at the foot's place")
    check('Commands.literal("turn")' in cm3 and "LimbWalk.turn(level, base.getBlockPos()," in cm3 and "b.setTurn(degPerSecond, now)" in lw
          and "!heading.ask(degPerSecond, now)" in base,
          "R2 walker command: turn <deg/s> (every walking leg of the ship; a new rate turns from the ship's heading then, LimbHeading#ask)")
    # ---- R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」) wiring ----
    check(all(f'Commands.literal("{k}")' in cm3 for k in ("pitch", "rock", "jump", "down", "up")) and "LimbWalk.pose(level, base.getBlockPos(), LimbPose.HOLD," in cm3
          and "LimbWalk.pose(level, base.getBlockPos(), kind, deg)" in cm3 and "LimbWalk.jump(level, base.getBlockPos(), rise)" in cm3,
          "R3c walker commands: pitch <deg>, rock down|up [deg] (前俯后仰 / 前仰后俯), jump [rise] (every leg of the ship)")
    check(all(f'g.putInt("{k}",' in w3 or f'g.putLong("{k}",' in w3 or f'g.putDouble("{k}",' in w3 or f'g.putBoolean("{k}",' in w3
              for k in ("PK", "PT", "PF", "PA", "JA", "JT", "JB")) and 'g.putDouble("JP" + i, jumpPlan[i]);' in w3
          and 'String[] keys = {"W", "H", "F", "L", "P", "S", "S0", "N", "PL", "PI"};' in w3
          and 'ctl.pitchLean = Double.isFinite(num(k, "PL"))' in r3 and 'ctl.pitch = Double.isFinite(num(k, "PI"))' in r3
          and "jumpPlan = LimbPose.jumpPlanOf(jpRead);" in r3,
          "R3c NBT add-only: the pitch move and the jump in LimbGait (absent: level, no jump), the pitch's lean / slope in the client's "
          "control keys (the client's legs as the server's)")
    ct3 = base[base.index("private void control("):]
    ct3 = ct3[:ct3.index("\n\t}\n")]
    check("LimbPose.slope(pitchAt(now)), ground);" in ct3 and "ctl.jump(g, jumpBase + LimbPose.jumpOffset(jp, tj)" in ct3
          and "VsPhysics.linearVelocity(ship)" in ct3 and ct3.index("ctl.jump(") < ct3.index("ctl.terrain(")
          and "now - jumpStart >= LimbPose.jumpEnd(jp)" in ct3,
          "R3c server control: the pitch on the legs' plane (the probe), a jumping leg's heights from its stand plus the jump's offset, "
          "the landing giving way by the ship's own fall (VsPhysics), over at the latest at the jump's end")
    check("LimbAdapt.plane(ga[0], ga[1], ga[0].length, leg, LimbPose.planeSlope(gr.pitch));" in pr3 and "gr.planeHip = LimbAdapt.planeAt(pl, LimbLegControl.footAlong(g), g.along);" in pr3
          and "gr.planeHip = Double.NaN;" in pr3,
          "R3c ground probe: the pitch on the legs' plane, the levelling held to it at the hip")
    tk3 = base[base.index("public void tick() {"):]
    tk3 = tk3[:tk3.index("\n\t}\n")]
    check("int every = jumping || poseMoving(level.getGameTime()) ? 1 : CTL_SYNC_TICKS;" in tk3 and "ctlAge >= every && ctlChanged(CTL_EPS, 0.2)" in tk3,
          "R3c a jump / a pitch move sends the control's heights every tick (the client's legs follow the server's)")
    for fn in ("public boolean relax(double speed)", "private void endGait()", "private void clearTable()", "public boolean beginGait(int mode, long start, LimbGaitParams g)"):
        body = base[base.index(fn):]
        body = body[:body.index("\n\t}\n")]
        check("endJump();" in body, f"R3c {fn.split('(')[0].split()[-1]} ends a jump (no leg left jumping on its own)")
    check("LimbWalkPlan.framed(g, frame.params(i));" in lw3 and "plan(legs, LimbGait.TROT, LimbWalkPlan.SPEED_MIN, from.facing().get2DDataValue())" in lw3
          and "legs.get(i).frame(frame.params(i));" in lw3 and "if (!b.settled()) {" in lw3 and "b.gait() != LimbGait.STAND" in lw3
          and "legs.get(i).setPose(LimbPose.HOLD, Math.signum(held) * most, now);" in lw3 and lw3.count("if (b.jumping()) {") >= 3,
          "R3c LimbWalk: standing in the frame of the looked-at base (the body's nose), a jump only from a settled stand, a held pitch "
          "clamped when a walk starts, no stand / walk / pose while jumping")
    # ---- R3d (user 11-17 「做双足和4足6足8足和更多足的 … 玩家无论怎么搭建 系统自动自适应控制」) wiring ----
    vsp = rd("vs2/VsPhysics.java")
    check("VsPhysics.centerOfMassInShip(VsPhysics.shipAt(sl, legs.get(0).getBlockPos()))" in lw3
          and "LimbWalkPlan.of(pattern, speed, walkFacing, facing, hips, geometry, com == null ? null : new double[] {com.x, com.z});" in lw3
          and "VS2ShipOps.centerOfMassInShip(ship)" in vsp,
          "R3d LimbWalk: the gait's support around the ship's own centre of mass (VS inertia data through VsPhysics; unknown: the hips' centroid)")
    check(all(f"case LimbWalkPlan.{k} ->" in lw3 for k in ("FEW_LEGS", "UNSTABLE")) and "gaitName(plan)" in lw3
          and "frame.error == LimbWalkPlan.UNSTABLE" in lw3,
          "R3d LimbWalk: says why a build cannot walk (fewer than four legs, the mass outside the feet), the gait it chose; a stand warns of a tip")
    pl3 = rd("limb/LimbWalkPlan.java")
    check("LimbSupport.alternate(fx, fy, LimbGait.DUTY_FAST, 0.0)" in pl3 and "LimbSupport.wave(fx, fy, duty, stride, together)" in pl3
          and "LimbSupport.together(fx, fy)" in pl3 and "still < STAND_MIN" in pl3 and "fail(FEW_LEGS, -1)" in pl3,
          "R3d LimbWalkPlan: any four or more legs - two groups by turns when they hold the body, else a crawl (mirror pairs or one at a time)")
    fi4 = rd("vs2/VsFootInducer.java")
    check("LimbFootContact.gains(mass, Math.max(1, n - 1))" in fi4, "R3d foot contact gains by the legs on the ground (n - 1), as the offline walker")
    be4 = rd("limb/LimbBaseBlockEntity.java")
    check("b.legUsable()" in lw3 and "public static String legLost(ServerLevel level, BlockPos pos)" in lw3
          and "public boolean legUsable()" in be4 and "damage.write(dmg);" in be4 and "damage.read(compound.contains(LimbDamage.NBT" in be4
          and 'NBT = "LimbDamage"' in rd("limb/LimbDamage.java"),
          "LIMB-4 interface: the leg's damage state (LimbDamage, add-only key LimbDamage), the walk takes usable legs only, a lost leg stops the rest")
    # top-level types only
    for f in sorted((J / "limb").glob("*.java")) + [J / "crane/rig/CranePartOwner.java"]:
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", f.read_text(encoding="utf-8"), flags=re.S)
        types = re.findall(r"\b(class|interface|record|enum)\s+\w+", body)
        check(len(types) == 1 and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body), f"{f.name}: one top-level type, no nested / anonymous types")
    # assets / lang
    for rel in ("assets/radaraddon/blockstates/limb_base.json", "assets/radaraddon/models/block/limb_base.json", "assets/radaraddon/models/item/limb_base.json",
                "data/radaraddon/loot_tables/blocks/limb_base.json"):
        try:
            json.loads((RES / rel).read_text(encoding="utf-8"))
            ok = True
        except Exception:
            ok = False
        check(ok, f"{rel} present and valid JSON")
    bs = json.loads((RES / "assets/radaraddon/blockstates/limb_base.json").read_text(encoding="utf-8"))["variants"]
    check(set(bs) == {f"facing={d}" for d in ("north", "east", "south", "west")}, "base blockstate covers the four facings")
    gen = subprocess.run([sys.executable, str(ROOT / "tools/ai/limb/hinge_models.py"), "--check"], capture_output=True, text=True)
    check(gen.returncode == 0, "hinge models / blockstates / item models / loot tables are what tools/ai/limb/hinge_models.py writes" + ("" if gen.returncode == 0 else ": " + gen.stdout[-300:]))
    asset_bad = []
    for n in HM.SIZES:
        bid = HM.block_id(n)
        st = json.loads((RES / f"assets/radaraddon/blockstates/{bid}.json").read_text(encoding="utf-8"))["variants"]
        if len(st) != 4 * n ** 3:
            asset_bad.append(f"{bid}: {len(st)} variants")
        for key, var in st.items():
            props = dict(kv.split("=") for kv in key.split(","))
            if var.get("y", 0) != HM.FACING_Y[props["facing"]] or not (RES / ("assets/radaraddon/models/" + var["model"].split(":")[1].replace("block/", "block/", 1) + ".json")).exists():
                asset_bad.append(f"{bid} {key}")
                break
        for cell in range(n ** 3):
            m = json.loads((RES / f"assets/radaraddon/models/block/{bid if n == 1 else bid + '/c' + str(cell)}.json").read_text(encoding="utf-8"))
            if m.get("loader") == "radaraddon:limb_hinge":
                continue   # LIMB-4: the approved look (loader model; tools/ai/test_limb_art.py checks it), not voxel quads
            quads = set()
            for e in m["elements"]:
                thin = [a for a in range(3) if e["from"][a] == e["to"][a]]
                uvs = [u for f_ in e["faces"].values() for u in f_.get("uv", [])]
                if len(thin) != 1 or len(e["faces"]) != 1 or min(e["from"]) < 0 or max(e["to"]) > 16 or any(u < 0 or u > 16 for u in uvs):
                    asset_bad.append(f"{bid} cell {cell}: element {e}")
                    break
                q = (tuple(e["from"]), tuple(e["to"]), tuple(e["faces"]))
                if q in quads:
                    asset_bad.append(f"{bid} cell {cell}: a quad twice")
                quads.add(q)
        loot = json.loads((RES / f"data/radaraddon/loot_tables/blocks/{bid}.json").read_text(encoding="utf-8"))
        conds = loot["pools"][0].get("conditions", [])
        has0 = any(c.get("properties") == {"cell": "0"} for c in conds)
        if has0 != (n > 1):
            asset_bad.append(f"{bid}: loot only from cell 0 = {has0}")
    check(not asset_bad, "hinge assets: 4 facings x every cell in the blockstates, turned to their facing; models are single "
          "zero-thickness quads inside the block (UVs inside the tile), none twice; one item per hinge (cell 0)" + (f": {asset_bad[:3]}" if asset_bad else ""))
    tag = json.loads((RES / "data/minecraft/tags/blocks/mineable/pickaxe.json").read_text(encoding="utf-8"))["values"]
    check(all(f"radaraddon:{x}" in tag for x in ("limb_base", "limb_joint", "limb_joint_2", "limb_joint_3", "limb_joint_5")),
          "base and every hinge mineable with a pickaxe")
    regs = rd("limb/LimbRegistry.java")
    check(all(f'register("{x}"' in regs for x in ("limb_joint_2", "limb_joint_3", "limb_joint_5")), "registry: the three bigger hinges (new ids)")
    en = json.loads((RES / "assets/radaraddon/lang/en_us.json").read_text(encoding="utf-8"))
    zh = json.loads((RES / "assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))
    keys = set(re.findall(r'msg\("(\w+)"', asm)) | {"empty_hand"}
    need = {f"message.radaraddon.limb_base.{k}" for k in keys} | {"block.radaraddon.limb_base", "block.radaraddon.limb_joint",
            "block.radaraddon.limb_joint_2", "block.radaraddon.limb_joint_3", "block.radaraddon.limb_joint_5"}
    miss = sorted(k for k in need if k not in en or k not in zh)
    check(not miss, "every message the limb shows has en / zh text" + (f": {miss}" if miss else ""))
    check(all(en[k].count("%s") == zh[k].count("%s") for k in need if k in en and k in zh), "en / zh placeholders match")
    # ---- R3e (user 11-17 「那就尝试额外做一个关节方块」): the wide-angle joint ----
    wjb, hgb, kin, jnt, chn, bee = (rd(f"limb/{x}.java") for x in ("LimbWideJointBlock", "LimbHingeBlock", "LimbKinematics", "LimbJoints",
                                                                   "LimbChain", "LimbBaseBlockEntity"))
    check('register("limb_joint_wide", LimbWideJointBlock::new)' in regs and 'ITEMS.register("limb_joint_wide"' in regs
          and "radaraddon:limb_joint_wide" in tag and all("block.radaraddon.limb_joint_wide" in d for d in (en, zh)),
          "R3e: limb_joint_wide registered (new id, block + item), mineable with a pickaxe, en / zh names")
    wst = json.loads((RES / "assets/radaraddon/blockstates/limb_joint_wide.json").read_text(encoding="utf-8"))["variants"]
    # (R3h, user 11-18: + bend=down / up - the R3e check's four facings, each both ways)
    check(set(wst) == {f"bend={b},facing={d}" for b in ("down", "up") for d in ("north", "east", "south", "west")}
          and all(v.get("y", 0) == HM.FACING_Y[k.split("facing=")[1]] for k, v in wst.items())
          and all((RES / ("assets/radaraddon/models/" + v["model"].split(":")[1] + ".json")).exists() for v in wst.values())
          and (RES / "data/radaraddon/loot_tables/blocks/limb_joint_wide.json").exists(),
          f"R3e: the wide joint's blockstate covers its four facings (turned), its model and loot table present - {sorted(wst)}")
    check("extends LimbJointBlock" in wjb and "public boolean wide()" in wjb and "return true;" in wjb and "h.wideCode(state)" in hgb
          and "h.length > 4 ? h[4] : 0" in chn, "R3e: the wide flag rides each hinge row ([4]) from the block to the chain (R3h: which way it bends)")
    # (R3h, user 11-18 「我要求改成130度」: R3e's ±150 is now 0..130 one way)
    check("PITCH_WIDE = 130.0" in kin and "clamp(value(values, 2 * j), pitchMin(hinges[j]), pitchMax(hinges[j]))" in kin
          and "s.setLimits(i, LimbKinematics.pitchMin(h), LimbKinematics.pitchMax(h));" in jnt,
          "R3e: a wide joint pitches past ±90 in the kinematics and its servo (R3h: one way, 0..130 down or up; the others ±90)")
    check('t.putInt("W", hinges[i][4])' in bee and 't.getInt("W")' in bee and bee.count("LimbJoints.fresh(hinges)") >= 2 and "LimbJoints.limit(got, hinges)" in bee,
          "R3e: the BE saves the wide flag (add-only W) and limits its servo per hinge on assembly and on load")
    check("LimbPose.foldFirst(l, s.values(), t);" in bee and "pattern == LimbGait.STAND && !jumping" in bee,
          "R3e: a standing arched leg folds its ankle before hip and knee move (LimbPose#foldFirst, as offline)")
    # ---- R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」): a turn on the spot ----
    lwk, lgt, lgc = rd("limb/LimbWalk.java"), rd("limb/LimbGait.java"), rd("limb/LimbLegControl.java")
    gsec = bee[bee.index("CompoundTag g = new CompoundTag();"):bee.index("compound.put(NBT_GAIT, g);")]
    gkeys = re.findall(r'g\.put\w+\("(\w+)"', gsec)
    check(len(gkeys) == len(set(gkeys)) and {"NM", "NO", "NA", "NS"} <= set(gkeys)
          and all(f'finite(g, "{k}")' in bee for k in ("NM", "NO", "NA", "NS")),
          f"R3f: the BE saves a turn on the spot under new gait keys (NM / NO / NA / NS, none reused) and reads them back - {gkeys}")
    check(all(f"g.spin{x} = gaitSpin{x};" in bee for x in ("Max", "Out", "Along", "Side"))
          and all(f"gaitSpin{x} = g.spin{x};" in bee for x in ("Out", "Along", "Side")) and "gaitSpinMax = Double.isFinite(g.spinMax)" in bee,
          "R3f: a turn on the spot rides the gait from the plan to the BE and back into each tick's targets (server and client)")
    check("return degPerSecond == 0.0 ? \"[limb] standing: not turning\" : spin(level, pos, legs, degPerSecond);" in lwk
          and "if (spinning && degPerSecond == 0.0) {\n\t\t\treturn stop(level, pos);" in lwk and "LimbWalkPlan.spin(pattern, walkFacing" in lwk and "plan(legs, LimbGait.TROT, degPerSecond," in lwk
          and "legs.get(i).setTurn(turn, now);" in lwk, "R3f: /radar_limb turn from standing turns on the spot (the plan's spin), 0 stops it")
    check("if (walking && g.spinMax > 0.0) {\n\t\t\treturn spinTargets(" in lgt and lgc.count("if (g.spinMax > 0.0) {") >= 3,
          "R3f: the targets, the steer, the landing and its foothold take the turn on the spot (LimbGait#spinTargets, LimbLegControl)")
    # ---- R3g (LIMB-4 11-17, scene X: a quadruped shot down to three legs stood on them, tipped and rolled onto its back) ----
    def body(src, head):
        b = src[src.index(head):]
        return b[:b.index("\n\t}\n")]
    lost = body(lwk, "public static String legLost(ServerLevel level, BlockPos pos)")
    check("lost.holdStub();" in lost and "!lost.legUsable()" in lost and lost.index("if (legs.isEmpty()) {") < lost.index("legs.get(")
          and "!(margin >= LimbWalkPlan.STAND_MIN)" in lost and "LimbPose.lieTicks(from[i], to[i])" in lost and "to[i] = LimbAdapt.hMin(b.leg());" in lost
          and lost.index("from[i] = b.heightNow();") < lost.index("beginStand(level, pos, legs);") < lost.index("legs.get(i).lieDown(now, from[i], to[i], ticks);")
          and "return walking ? stop(level, legs.get(0).getBlockPos())" in lost,
          "R3g: a leg lost - its stub holds; too few left to stand: every leg lies the body down over the same time from its height "
          "now (read before the stand resets it) to its fold; else a walk stops; none left: nothing")
    st3 = body(lwk, "public static String stand(ServerLevel level, BlockPos pos)")
    check("!(margin >= LimbWalkPlan.TIP_MIN)" in st3 and st3.index("!(margin >= LimbWalkPlan.TIP_MIN)") < st3.index("beginStand(level, pos, legs);"),
          "R3g: /radar_limb stand refuses legs that cannot hold the mass up (it would stand, tip and roll over)")
    gt3 = body(bee, "private void gaitTargets(")
    check(gt3.index("lieDone(down);") < gt3.index("control(sl, g, l, now, ticks, stopTicks") and "now - lieStart >= lieTicks" in gt3
          and "speed = LimbPose.standServo(true, false, 0.0);" in gt3,
          "R3g: lying down ends (feet off, joints back to 0) before that tick's stand targets would take the joints back; its servos a jump's")
    ct3 = body(bee, "private void control(ServerLevel sl")
    check("ctl.lower(g, LimbPose.lieHeight(lieFrom, lieTo, lieTicks, now - lieStart), ground.reachNow, l);" in ct3
          and ct3.index("ctl.lower(") < ct3.index("ctl.terrain("),
          "R3g: lying down sets each leg's height straight (LimbPose#lieHeight), the ground not followed (it held the height and pushed over)")
    ld3 = body(bee, "private void lieDone(ServerLevel sl)")
    check("relax(LimbGait.LIE_SPEED);" in ld3 and "relaxing = feet = false;" in ld3 and "dropFoot(sl);" in ld3,
          "R3g: down, the feet come off at once (left on, the straightening legs pushed the lying body over) and the joints go back to 0")
    resets = all("lieStart = -1L;" in body(bee, fn) for fn in ("public boolean relax(double speed)", "private void endGait()",
                                                               "public boolean beginGait(int mode, long start, LimbGaitParams g)"))
    check(resets and {"YS", "YF", "YO", "YN"} <= set(gkeys) and 'g.contains("YS", Tag.TAG_LONG) ? g.getLong("YS") : -1L' in bee
          and "every = 1;   // R3g: lying down too" in bee,
          f"R3g: lying down saved under new gait keys (YS / YF / YO / YN, none reused; absent: not lying down), ended by a new gait / relax / "
          f"manual joint, the client's heights every tick while it lasts - {gkeys}")
    hs3 = body(bee, "public void holdStub()")
    check("endGait();" in hs3 and "s.setTarget(i, s.value(i));" in hs3, "R3g: a lost leg's stub stops where it is (it swung on with the gait)")
    # ---- R3g-fix (LIMB-4 11-18 scene X: repaired after lying down, the stub's stand angle came back with it - 56° over) ----
    lost2, rlx2 = body(lwk, "public static String legLost(ServerLevel level, BlockPos pos)"), body(lwk, "public static String relax(ServerLevel level, BlockPos pos)")
    check("return onShip(level, pos, false);" in body(lwk, "public static List<LimbBaseBlockEntity> stubs(ServerLevel level, BlockPos pos)")
          and "return onShip(level, pos, true);" in body(lwk, "public static List<LimbBaseBlockEntity> legs(ServerLevel level, BlockPos pos)")
          and "b.legUsable() == usable" in lwk
          and 0 <= lost2.find("legs.get(i).lieDown(now, from[i], to[i], ticks);") < lost2.find("for (LimbBaseBlockEntity stub : stubs(level, pos)) {")
          < lost2.find("stub.relax(LimbGait.LIE_SPEED);") and "stub.relax();" in rlx2 and "stubs(level, pos)" in rlx2,
          "R3g-fix: lying down (a leg lost, or /radar_limb relax) every lost leg's stub folds back to 0 with the rest - repaired, the leg "
          "comes back as the others are")
    # ---- R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」): down to three, the body moves over the feet left and stands ----
    lost3, gt4 = body(lwk, "public static String legLost(ServerLevel level, BlockPos pos)"), body(bee, "private void gaitTargets(")
    check(0 <= lost3.find("from[i] = b.heightNow();") < lost3.find("double[] shift = tilt(level, pos) < LimbWalkPlan.HOLD_TILT_MAX ? standShift(level, legs) : null;")
          < lost3.find("b.holdOver(at, o[0], o[1]);") < lost3.find("legs.get(i).lieDown(now, from[i], to[i], ticks);")
          and "LimbWalkPlan.holdOffset(b.facing().get2DDataValue(), shift)" in lost3
          and "VsPhysics.directionToLocal(ship, vw, false)" in body(lwk, "static double[] standShift(ServerLevel level, List<LimbBaseBlockEntity> legs)"),
          "R3i: a leg lost, too few left to stand where they are: first the body moves over the feet left (LimbWalkPlan#standShift: "
          "its mass, its velocity) and they stand - unless it leans already; none: they lie it down (R3g)")
    check(0 <= gt4.find("lieDone(down);") < gt4.find("LimbWalk.tilt(held, worldPosition) > LimbWalkPlan.HOLD_TILT_MAX")
          < gt4.find("LimbWalk.legLost(held, worldPosition);") < gt4.find("LimbGaitParams g = params(pattern);")
          < gt4.find("double share = LimbPose.holdShare(now - holdStart);") < gt4.find("LimbGait.targets(g, ticks, stopTicks, l, hinges.length)")
          and "holdStart >= 0L && now - holdStart < LimbPose.HOLD_TICKS" in gt4,
          "R3i: standing on the feet left that leans past HOLD_TILT_MAX lies down (legLost again) before this tick's targets; the "
          "holds eased in; the servos a jump's while the body moves")
    check({"HA", "HS", "HT"} <= set(gkeys) and len(gkeys) == len(set(gkeys)) and 'g.contains("HT", Tag.TAG_LONG) ? g.getLong("HT") : -1L' in bee
          and all("holdStart = -1L;" in body(bee, fn) for fn in ("public boolean relax(double speed)", "private void endGait()",
                                                                 "public boolean beginGait(int mode, long start, LimbGaitParams g)"))
          and "c.holdAlong = holdAlong;" in rd("limb/LimbGaitParams.java") and "c.holdSide = holdSide;" in rd("limb/LimbGaitParams.java"),
          f"R3i: holding over the feet left saved under new gait keys (HA / HS / HT, none reused; absent: not holding), ended by a new "
          f"gait / relax / manual joint; the gait's copy carries the holds - {gkeys}")
    # ---- R3h (user 11-18 「我要求改成130度 无非就是让玩家自己正放反放铰链」): the wide joint bends one way, 0..130 ----
    lbend = rd("limb/LimbBend.java")
    check('DOWN("down"), UP("up")' in lbend and "implements StringRepresentable" in lbend and 'EnumProperty.create("bend", LimbBend.class)' in wjb
          and "builder.add(BEND);" in wjb and "setValue(BEND, LimbBend.DOWN)" in wjb,
          "R3h: limb_joint_wide has a bend state (down / up; down by default), a top-level enum")
    check("d == Direction.DOWN || d != Direction.UP && ctx.getClickLocation().y - ctx.getClickedPos().getY() > 0.5" in wjb
          and "implements IWrenchable" in wjb and "public InteractionResult onWrenched(" in wjb,
          "R3h: placed on a face's upper half (or under a block) it bends up, else down; the Create wrench turns it over")
    check("WIDE_DOWN = 1, WIDE_UP = 2" in kin and "return w == WIDE_UP ? 0.0 : w != 0 ? -PITCH_WIDE : -PITCH_MAX;" in kin
          and "return w == WIDE_UP ? PITCH_WIDE : w != 0 ? 0.0 : PITCH_MAX;" in kin
          and "LimbKinematics.WIDE_UP : LimbKinematics.WIDE_DOWN" in wjb,
          "R3h: hinge[4] 1 = bending down (R3e's saved 1 reads as down), 2 = up; its range -130..0 / 0..130")
    lwk3 = rd("limb/LimbWalk.java")
    check(lwk3.count("String wrong = wrongWay(legs);") >= 3 and "l.wrongWay()" in lwk3 and "public boolean wrongWay()" in rd("limb/LimbLeg.java"),
          "R3h: stand / walk / turn on the spot refuse a leg whose wide joint bends the wrong way for it, and say how to turn it over")
    # ---- LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): driving from a Create seat; the logic: tools/ai/test_limb_walk.py ----
    dnet, dpk, drv, dev, dcl = (rd(x) for x in ("limb/LimbDriveNetwork.java", "limb/LimbDrivePacket.java", "limb/LimbDrive.java",
                                                "limb/LimbDriveEvents.java", "client/LimbDriveClient.java"))
    mod = rd("RadarAddonMod.java")
    check('new ResourceLocation("radaraddon", "limb_drive")' in dnet and 'PROTOCOL = "7";' in dnet and "() -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals" in dnet
          and "CHANNEL.registerMessage(0, LimbDrivePacket.class, LimbDrivePacket::encode, LimbDrivePacket::decode, LimbDrivePacket::handle," in dnet
          and "Optional.of(NetworkDirection.PLAY_TO_SERVER)" in dnet and mod.count("LimbDriveNetwork.register();") == 1
          and "CHANNEL.registerMessage(1, LimbJointsPacket.class, LimbJointsPacket::encode, LimbJointsPacket::decode, LimbJointsPacket::handle," in dnet
          and "Optional.of(NetworkDirection.PLAY_TO_CLIENT)" in dnet and dnet.count("CHANNEL.registerMessage(") == 6
          and "CHANNEL.registerMessage(2, LimbTentaclePacket.class, LimbTentaclePacket::encode, LimbTentaclePacket::decode, LimbTentaclePacket::handle," in dnet
          and dnet.count("Optional.of(NetworkDirection.PLAY_TO_SERVER)") == 3 and dnet.count("Optional.of(NetworkDirection.PLAY_TO_CLIENT)") == 3
          and "CHANNEL.registerMessage(3, LimbStationPacket.class," in dnet and "CHANNEL.registerMessage(4, LimbStationStatePacket.class," in dnet
          and "LimbDrive" not in rd("network/RadarAddonNetwork.java") and "LimbJoints" not in rd("network/RadarAddonNetwork.java")
          and "LimbTentacle" not in rd("network/RadarAddonNetwork.java"),
          "LIMB-5 / 7b / 10 / 11 / 12 / 13: its own channel radaraddon:limb_drive, protocol 7 (7b: 2; LIMB-10: 3 - the claw in id 1, the tentacle "
          "orders id 2; LIMB-11: the station's screen id 3, the helmet's HUD id 4), registered once from the mod (main channel untouched)")
    check("buf.writeByte(m.keys);" in dpk and "buf.writeVarInt(m.seq);" in dpk and "new LimbDrivePacket(buf.readUnsignedByte(), buf.readVarInt())" in dpk
          and "this.keys = keys & LimbDriveLogic.ALL;" in dpk and "c.enqueueWork(() -> LimbDrive.receive(c.getSender(), m.keys, m.seq));" in dpk
          and "c.setPacketHandled(true);" in dpk,
          "LIMB-5 packet: key bits (masked to the six keys) and a var-int sequence; handled on the server thread with the sender")
    # ---- LIMB-7b (user 11-18 「接上」): the seat drives the new core (limb/core) on a switched walker ----
    cw, cws, fi = rd("limb/LimbCoreWalker.java"), rd("limb/LimbCoreWalkers.java"), rd("vs2/VsFootInducer.java")
    ctk = body(drv, "private static boolean tick(MinecraftServer server, LimbDriver d)")
    check("if (LimbCoreWalkers.enabled(d.ship)) {" in ctk and ctk.index("LimbCoreWalkers.enabled(d.ship)") < ctk.index("int state = walkerState(legs);")
          and "LimbCoreWalkers.tick(" in dev and "LimbCoreWalkers.clear();" in dev,
          "LIMB-7b: a walker on the new core takes the seat's keys as its command (not LimbWalk's actions); planned every server tick, "
          "none after the server stops")
    check("double[][] boxes = box == null ? null : hullBoxes(level, box);" in cw and "static double[][] mergeBoxes(" in cw
          and "LoadedBlocks.chunk(level" in cw and "{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ}" not in cw,
          "LIMB-7b: the planner's hull is the ship's blocks merged into boxes (loaded chunks only), never its bounds as one box "
          "(real client: the bounds swallowed the legs' columns, stride 0)")
    check("System.nanoTime() - cs.nanos <= LimbFootSpec.STALE_NANOS" in fi and "stepCore(physShip, cs);" in fi
          and "applyInvariantForce" in body(fi, "private void stepCore(PhysShip physShip, LimbCoreSnapshot cs)")
          and "public void dropCore()" in fi and "ind.dropCore();" in cws and "VsPhysics.onShipPooled(POOLED::add);" in cws,
          "LIMB-7b: the physics thread runs the hull controller only on a fresh snapshot (stale: dropped, the old feet back); "
          "switched off / pooled ships let go of it")
    check("w.gear = sprint ? TOP : CRUISE;" in cws and "LimbDriveLogic.turnRate(w.gear)" in cws and "TURN_SPIN = LimbDriveLogic.SPIN_RATE" in cws
          and "fwd && w.cmd.speed == 0.0 && speedNow < STILL" in cws,
          "LIMB-7b: the new core's keys as the old driver's: the gear chosen setting off, the walking turn LimbDriveLogic#turnRate, "
          "the turn on the spot SPIN_RATE (real client: 45-60 deg/s turned the heading past 180 in a check)")
    # ---- LIMB-10 (user 11-18 「做一个1x1大小的四刃机械爪」): the claw, 24 joints, tentacles ----
    asm10, base10, jp10, reg10 = rd("limb/LimbAssembler.java"), rd("limb/LimbBaseBlockEntity.java"), rd("limb/LimbJointsPacket.java"), rd("limb/LimbRegistry.java")
    a10 = body(asm10, "public static LimbAssembly assemble(ServerLevel level, BlockPos base, Direction facing)")
    check('BLOCKS.register("limb_claw", LimbClawBlock::new)' in reg10 and 'ITEMS.register("limb_claw"' in reg10
          and a10.index("boolean claw = clawAt(level, base, facing, foot);") < a10.index("c.removeBlocksFromWorld(level, BlockPos.ZERO);")
          and "boolean claw = clawAt(level, base, facing, foot);" in body(asm10, "public static LimbAssembly assembleSegment(")
          and "foot != null && !claw" in body(base10, "public LimbLeg leg()") and 'NBT_CLAW = "Claw"' in base10
          and "claw = assembled && compound.getBoolean(NBT_CLAW);" in base10,
          "LIMB-10: limb_claw added (no ID changed); a claw on the tip cell is read before the blocks leave the world (both assembly "
          "paths), saved add-only as Claw, and such a limb is no leg (LimbWalk / the new core never walk it)")
    check("buf.writeFloat(m.claws[i]);" in jp10 and "claws[i] = buf.readFloat();" in jp10
          and jp10.index("buf.writeFloat(m.claws[i]);") > jp10.index("for (float f : m.rows[i])")
          and "tentacleCtl.tick((ServerLevel) level, this, s);" in base10
          and base10.index("tentacleCtl.tick((ServerLevel) level, this, s);") < base10.index("boolean core = coreDriven();"),
          "LIMB-10: the joints packet carries each limb's claw after its row (protocol 3); the tentacle's controller drives it "
          "before the joints follow (coreDrive, as the new core)")
    tov, tcl, eom = rd("client/LimbTentacleOverlay.java"), rd("client/LimbTentacleClient.java"), rd("client/eo/EoMouseInput.java")
    check("LimbTentacleOverlay.captureMouse(yaw * 0.15, pitch * 0.15)" in eom
          and eom.index("RadioWheelOverlay.captureMouse(") < eom.index("LimbTentacleOverlay.captureMouse(")
          and "RadioRoseModel.sector(stickX, stickY, options.length, wheelInner(w, h))" in tov and "RadioRoseModel.cursor(" in tov
          and "RadioWheelChrome.annulus(" in tov and "RadioWheelChrome.wedge(" in tov
          and ".grabMouse()" not in tov and ".releaseMouse()" not in tov
          and " record " not in tov and "HOLD_TICKS = RadioRoseModel.TAP_TICKS;" in tcl and "LimbTentacleOverlay.open(" in tcl
          and "setScreen(" not in tcl and not (J / "client/LimbTentacleScreen.java").exists(),
          "LIMB-10 (user 11-18 「我们有现成的轮盘系统 直接移植就行」): the tentacle wheel is the radio's commo rose - long-press on the "
          "seat, the mouse eaten through the EoMouseInput chain (after the radio's), RadioRoseModel's cursor and sectors, RadioWheelChrome; "
          "no screen, no grabMouse / releaseMouse, no record")
    # ---- LIMB-11 (user 11-18 「控制站 …… 头盔 …… 快捷键 …… hud」): the limb control station and its helmet ----
    reg11, stb, sbe, sta, hel, ops11 = (rd(x) for x in ("limb/LimbRegistry.java", "limb/LimbStationBlock.java", "limb/LimbStationBlockEntity.java",
                                                        "limb/LimbStation.java", "limb/LimbHelmetItem.java", "limb/LimbTentacleOps.java"))
    keys11, hud11, scr11, tcl11 = (rd(x) for x in ("client/LimbHelmetKeys.java", "client/LimbHelmetHud.java", "client/LimbStationScreen.java", "client/LimbTentacleClient.java"))
    blockstate = (RES / "assets/radaraddon/blockstates/limb_station.json").read_text(encoding="utf-8")
    model = (RES / "assets/radaraddon/models/block/limb_station.json").read_text(encoding="utf-8")
    check('BLOCKS.register("limb_station", LimbStationBlock::new)' in reg11 and 'ITEMS.register("limb_station"' in reg11
          and 'ITEMS.register("limb_helmet", LimbHelmetItem::new)' in reg11 and 'BES.register("limb_station"' in reg11
          and 'MENUS.register("limb_station"' in reg11 and "MENUS.register(bus);" in reg11
          and '"radaraddon:block/search_radar"' in model and "radaraddon:block/limb_station" in blockstate
          and not (RES / "data/radaraddon/recipes/limb_helmet.json").exists(),
          "LIMB-11: new ids only (limb_station block / item / block entity / menu, limb_helmet item); the station wears the search "
          "radar's model; the helmet has no recipe (only a station gives it out)")
    check("if (!be.onShip()) {" in sta and 'say(p, "off_ship");' in sta and "ShipBlockAccess.isPlayerNear(p, p.level(), pos, LimbStationRules.ISSUE_RANGE)" in sta
          and "token = UUID.randomUUID();" in sbe and "NBT_TOKEN" not in body(sbe, "public CompoundTag getUpdateTag()")
          and "be.accepts(token)" in sta and 'p.level().dimension().location().toString().equals(LimbHelmetItem.dimension(h))' in sta,
          "LIMB-11: a helmet is given out only at the station (in reach) and only on a ship; each one a new token (the older stop "
          "working); the token is never sent to clients; the link checks the dimension, the token, the ship and the range")
    check("LimbStationRules.clampSwing(value)" in sbe and "LimbStationRules.clampAttack(value)" in sbe and "LimbStationRules.clampAuto(value)" in sbe
          and "BY_SHIP.clear();" in sta and "LimbStation.clear();" in rd("limb/LimbStationEvents.java")
          and "set = LimbStation.settings(VsPhysics.shipId(ship), now);" in rd("limb/LimbTentacle.java")
          and "IffRegistry.isFriend(level, ownId, oid)" in sta and "c.grabAndStrike(mob);" in sta,
          "LIMB-11: settings clamped on the server; the per-ship table emptied when the server stops; the tentacles read their "
          "ship's settings every tick; the automatic grab skips IFF friends and slams what it grabs")
    check("LimbStationBlockEntity st = LimbStation.link(p);" in body(ops11, "static BlockPos controlAt(ServerPlayer p)")
          and "BlockPos at = controlAt(p);" in ops11 and "KeyModifier.ALT" in keys11 and "LimbTentacleWheel.keyOrder(i, aim, LimbStationClient.hold())" in keys11
          and "HmdSymbology.applyHudPalette();" in hud11 and "HmdSymbology.restoreHudPalette();" in hud11
          and "RadarWorkstationUi.drawMilFrame(" in scr11 and "new KeyBindsScreen(this, minecraft.options)" in scr11
          and "(p.getVehicle() == null || x.getVehicle() != p.getVehicle())" in tcl11,
          "LIMB-11: orders from the seat or from the station a linked helmet commands (the server's check); Alt + 1..8 through "
          "the wheel's rules; the HUD in the HMD's palette (restored after), the screen in the workstation frame with a rebind button; "
          "the crosshair finds living things for a player not on a seat too")
    # LIMB-11 real client 11-19 (lessons/tentacle-strike-in-game.md): what the runs found, kept fixed
    ten11 = rd("limb/LimbTentacle.java")
    check("boolean landed = grip.distanceTo(strike) < 1.0" in ten11 and 'say(level, "slam_missed");' in ten11 and 'say(level, "place_missed");' in ten11
          and "static boolean clearOfBlocks(" in ten11 and "level.noCollision(" not in ten11
          and "boxDistance(e.getBoundingBox(), grip) < GRAB_REACH" in ten11 and "grabSpeed(" in ten11
          and "return !tentacle();" in rd("limb/LimbBaseBlockEntity.java") and "w.partsPush(e)" in rd("crane/rig/CranePartEntity.java")
          and "VsPhysics.shipId(VsPhysics.entityShip(e)) == ownId" in sta and "worldBounds(ship)" not in sta,
          "LIMB-11 real client: a slam hurts only on landing and a put only lets go there (else still held); a held thing is kept "
          "out of blocks (not of entities); a grab closes on the target's box, slowing near it; tentacle segments shove nothing "
          "(legs and cranes as before); the station's crew by VsPhysics#entityShip, not its box")
    en11 = json.loads((RES / "assets/radaraddon/lang/en_us.json").read_text(encoding="utf-8"))
    zh11 = json.loads((RES / "assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))
    names11 = re.findall(r'"(\w+)"', re.search(r"KEY_NAMES = \{([^}]*)\}", rd("limb/LimbTentacleWheel.java")).group(1))
    need11 = ["message.radaraddon.limb_station.key." + n for n in names11] + ["message.radaraddon.limb_tentacle.did.slam_missed",
              "message.radaraddon.limb_tentacle.did.place_missed", "message.radaraddon.limb_helmet.hud.hull"]
    check(len(names11) == 9 and all(k in en11 and k in zh11 for k in need11),
          "LIMB-11: every helmet key's short name, the missed slam / put and the HUD's hull needle in both languages")
    # ---- LIMB-12 (user 11-19 「vs实体上只有很多个这个机械触手 …… 抓地 …… 天花板 …… 让他去准星处」): crawling on tentacles ----
    crw, cpl, anc, ten12, ops12 = (rd(x) for x in ("limb/LimbCrawl.java", "limb/LimbCrawlPlan.java", "limb/LimbTentacleAnchor.java",
                                                   "limb/LimbTentacle.java", "limb/LimbTentacleOps.java"))
    whl12, sev12, pkt12, hud12 = (rd(x) for x in ("limb/LimbTentacleWheel.java", "limb/LimbStationEvents.java",
                                                  "limb/LimbStationStatePacket.java", "client/LimbHelmetHud.java"))
    check("import net.minecraft" not in cpl and "import net.minecraft" not in rd("limb/LimbCrawlArm.java")
          and "if (kind == GRIP) {" in anc and "return grip(px, py, pz, vx, vy, vz, hx, hy, hz, m, g, share);" in anc
          and "LimbTentacleAnchor.gripAnchor(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5," in ten12
          and "case TASK_GRIP -> {" in ten12 and "grip.distanceTo(at) > GRIP_SLIP" in ten12
          and "Vec3 at = point.add(normal.scale(GRIP_OFF));" in ten12 and "aim(at, null, SPEED);" in ten12,
          "LIMB-12: the plan is pure (the offline simulation runs it); a grip pulls the arm's base toward the target pose "
          "(LimbTentacleAnchor GRIP, through the existing anchor path); the claw shuts on its hold, re-reaches when it slips; "
          "it aims just off the face, not made to point into it (real client run 3: a 4-joint arm stopped 1.6 short)")
    check("LimbCrawl.tickAll(e.getServer());" in sev12 and "LimbCrawl.clear();" in sev12
          and 'return "has_legs";' in crw and "plan.busy(i, true, c);" in crw and "plan.lost(i);" in crw
          and "RaycastUtilsKt.clipIncludeShips(level," in crw and "other ? 1 : 0" in crw,
          "LIMB-12: each crawl ticks with the server and is dropped when it stops; a hull with legs does not crawl; an arm "
          "taken by an order leaves the plan, a slipped one reaches anew; the probe skips the hull's own ship and marks other "
          "ships (never a hold)")
    check("MOVE = 11" in whl12 and "case AIM_GROUND -> new int[] {MOVE, BRACE, RETRACT};" in whl12 and "K_MOVE = 8, KEY_COUNT = 9" in whl12
          and "case LimbTentacleWheel.MOVE -> {" in ops12 and "LimbCrawl.stop(level, ts.get(0).getBlockPos());" in ops12
          and "LimbCrawl.mayBorrow(p.serverLevel(), b.getBlockPos())" in ops12
          and "buf.writeByte(m.crawlGrips);" in pkt12 and "byte cg = buf.readByte();" in pkt12 and "s.crawlGrips >= 0" in hud12,
          "LIMB-12: MOVE on the wheel (ground, wall, ceiling) and Alt+9; draw back lets every grip go; an order takes a free "
          "arm first, a crawling one only when its hull stays held; the HUD state carries the crawl (protocol 5)")
    # ---- LIMB-13 (user 11-19 「gui还需要一点可视化 …… 反导系统站的gui …… 在此基础上需要创新」): the station's tactical page ----
    vpk, vsv, vsc, vscr, vcl = (rd(x) for x in ("limb/LimbStationViewPacket.java", "limb/LimbStationView.java", "client/LimbStationScope.java",
                                                "client/LimbStationScreen.java", "client/LimbStationClient.java"))
    check("CHANNEL.registerMessage(5, LimbStationViewPacket.class," in dnet and 'PROTOCOL = "7";' in dnet
          and "if (n > MAX_ARMS) {" in vpk and "if (t > MAX_TARGETS) {" in vpk and "throw new IllegalArgumentException(" in vpk
          and "LimbStationView.tick(e.getServer());" in sev12 and "p.containerMenu instanceof LimbStationMenu menu" in vsv
          and "lc.supportMargin(com)" in vsv and "public double supportMargin(double[] com)" in cpl
          and "EcsUi" not in vsc and "import com.yourname.radaraddon.ecs2" not in vsc
          and "LimbStationScope.draw(g, font, v, p[0], p[1], p[2], p[3], hover," in vscr and "w.visible = !tactical;" in vscr
          and "v.station == pos.asLong() && Util.getMillis() - viewAt <= LimbStationRules.FRESH_MS" in vcl
          and all(f"message.radaraddon.limb_station.view.{k}" in en11 and f"message.radaraddon.limb_station.view.{k}" in zh11
                  for k in ("tab_controls", "tab_tactical", "side", "arms", "crawl_line", "crawl.1", "crawl.2", "crawl.4", "side.up", "side.down")),
          "LIMB-13: the station's tactical page - id 5 server to an open station screen (protocol 6), a bad count refused, not read on; "
          "built from the crawl's plan (support margin) every few ticks; drawn with fills only (no EcsUi / ecs2: the test harness "
          "builds it); the controls hidden on it; a view only for its own station while fresh; its words in both languages")
    # ---- LIMB-14 (user 11-19: parts invisible but solid, joints jumping, clipping, "too heavy", base / claw placed backwards) ----
    jpk, jcl, ltn, lbe, lcl, lpr, crr, lops, lanc, ind14 = (rd(x) for x in ("limb/LimbJointsPacket.java", "limb/LimbJointsClient.java",
        "limb/LimbTentacle.java", "limb/LimbBaseBlockEntity.java", "limb/LimbTentacleClearance.java", "limb/art/LimbPartRender.java",
        "client/CranePartRenderer.java", "limb/LimbTentacleOps.java", "limb/LimbTentacleAnchor.java", "vs2/VsFootInducer.java"))
    check("buf.writeFloat(m.speeds[i]);" in jpk and "buf.writeByte(m.flags[i]);" in jpk and "speeds[i] = buf.readFloat();" in jpk
          and "flags[i] = buf.readByte();" in jpk and "base.coreSpeed(Float.isFinite(m.speeds[i]) ? m.speeds[i] : Double.NaN);" in jcl
          and "base.coreContact((m.flags[i] & LimbJointsPacket.CONTACT) != 0);" in jcl and "new float[] {(float) speed}" in ltn,
          "LIMB-14: the joints packet carries each limb's speed and contact flag (protocol 7) - the client turns at the server's speed")
    check("double[] out = smooth.step(t, coreSpeed);" in lbe and "if (claw && core && !coreContact && !anyOut()) {" in lbe
          and "LimbTentacleClearance.keep(level, worldPosition, facing().get2DDataValue(), hinges, s, boundParts(), smooth);" in lbe
          and "int m = Math.min(cells.size(), before.length);" in lcl and "List<List<double[]>> cells = cells(parts, CENTRE);" in lcl and "s.revert(" in lcl and "public void revert(int i, double v)" in rd("crane/rig/CraneRigServo.java")
          and "if (dp.of(pose[q], cells.get(q)) > was[q] + DEEPER) {" in lcl and "LimbClawBlock ? CENTRE : off" in lcl,
          "LIMB-14 / 14c: a tentacle's joints follow through the damped spring (both sides); every segment stops against solid "
          "blocks in every task (the claw block at its centre; one already in may not go deeper); the servo's revert keeps the previous tick")
    check("PASS_AFTER" not in ltn and "clearanceOff" not in ltn and "new float[] {(float) speed}, new byte[] {0});" in ltn
          and "boolean held = LimbTentacleClearance.heldLast(pos) > 0;" in ltn and "LimbTentacleClearance.idle(worldPosition);" in lbe
          and "held += fix >= 0 ? slid + pin(" in lcl and "slid = moved2;" in lcl
          and "detour = false;   // a strike / press goes where it is aimed" in ltn and "blocked = 0;   // a new task" in ltn,
          "LIMB-14c: no arm let through any more, no task unheld (the contact flag never sent); a tick not tried leaves no stale count for the detour")
    ik14 = rd("limb/LimbTentacleIK.java")
    check("int nh = avoid ? inside(cells, solid, w, post, restPivot, n, hit) : 0;" in ik14 and "if (m0 == 6) {" in ik14
          and "e[mt + i] = W_AVOID * Math.min(AVOID_STEP, h[7] + AVOID_GAP);" in ik14 and "for (int r = 0; r < rounds + (avoid ? CLEAN_ROUNDS : 0); r++) {" in ik14
          and "residual = LimbTentacleIK.solveTick(f2, h, gripRest, values, t, a, cells, solid);" in ltn
          and "residual = held ? LimbTentacleIK.solveNear(f2, h, gripRest, values, t, a, cells, solid)" in ltn and "values[i] = s.value(i);" in ltn
          and ": LimbTentacleIK.solve(f2, h, gripRest, values, t, a, cells, solid, LimbTentacleWay.ROUNDS);" in ltn
          and "public interface LimbTentacleSolid" in rd("limb/LimbTentacleSolid.java") and "double[] m = ship == null ? null : frame(ship, base);" in lcl,
          "LIMB-14c: the IK pushes the segments' points found in solid blocks out through the nearest open face (the world, the own "
          "hull; the ship's frame read once a call); an arm held back last tick is solved a few steps from its real joints")
    lway = rd("limb/LimbTentacleWay.java")
    check("boolean reaching = heldId == null && task == TASK_GRAB && gripLocal != null;" in ltn
          and "if (LimbTentacleWay.blocked(solid, gripLocal, goal)) {" in ltn and "double[] p = way.back(LimbTentacleWay.BACK_STEP);" in ltn
          and "if (way.stuck(t, miss, reach) && tries < LimbTentacleWay.TRIES) {" in ltn and "way.push(s.values());" in ltn
          and "t[1] = Math.max(t[1] + DETOUR_UP, overY);" in ltn and "way.clear();" in ltn
          and "boolean follow = !contact() && (reaching || heldId != null || task == TASK_SHIPHOLD || task == TASK_PLACE);" in ltn
          and "return still >= STUCK_TICKS && miss > MISS" in lway and "if (o != null && o[3] > SIGHT_DEPTH) {" in lway
          and "return Math.max(t[1] + up, Math.min(y, cap));" in lway,
          "LIMB-14c: a reach finds its way round - over a block in the straight way, back the way it came when no nearer for a "
          "second (real client L: the top arm stuck under the hull), then over; cleared with every new task; reaches and holds "
          "solved from the real joints (no restart)")
    check("extracting = LimbTentacleClearance.buried(level, ship, pos, f2, h, s.values(), be.boundParts());" in ltn
          and "double lift = solid.out(gripLocal[0], gripLocal[1], gripLocal[2]) != null ? EXTRACT_UP : 0.0;" in ltn
          and "double[] t = {gripLocal[0] + up.x * lift, gripLocal[1] + up.y * lift, gripLocal[2] + up.z * lift};" in ltn
          and "if (dp.of(pose[k], cells.get(k)) > BURIED) {" in lcl and "return new double[] {0, 1, 0, in.maxY - ly + 1.0};   // buried: up" in lcl,
          "LIMB-14c: standing by with a block centre in a solid block (the hull fell on its arm) - pulled up and out by the "
          "steered IK before the stand-by pose")
    check("SLAM_DAMAGE = 40.0" in ltn and "Math.min(SLAM_SPEED_MAX, v * 0.5)" in ltn and "mobSlams++;" in ltn
          and "letGo(new Vec3(0.0, -0.4, 0.0));" not in ltn and "&& stageTicks >= SLAM_UP_TICKS || stageTicks > 12" in ltn,
          "LIMB-14c: a mob slam strikes 40 + up to 10 and slams again while it holds the thing (not let go after one)")
    check("return forceAt(px, py, pz, vx, vy, vz, m, g, wx + tvx * a, wy + tvy * a, wz + tvz * a, tvx, tvy, tvz);" in lanc and "vx -= hvx;" in lanc
          and "(now - a.nanos) * 1.0e-9" in ind14 and "Vec3 clawV = vel(own, grip);" in ltn and "Vec3 heldV = vel(target, held);" in ltn
          and "double[] h = a.other >= 0L ? liveHold(a, tf, now) : null;" in ind14 and "publishLive(physShip, tf, vw, now);" in ind14
          and ".on(shipId, shipLocal.x, shipLocal.y, shipLocal.z, 0, 0, 0)" in ltn and ".on(shipId, liftLocal.x, liftLocal.y, liftLocal.z, 0, 0, 0)" in ltn,
          "LIMB-14c: a hold on another ship reads that ship's last physics step (else the told point carried on at its told speed); the "
          "damper on the speed between the two")
    check("ContraptionRenderDispatcher.renderFromEntity(part, c, buffers);" in lpr and "RenderLevelStageEvent.Stage.AFTER_ENTITIES" in lpr
          and "LimbHingeRender.render(part, pt, ms, buffers, light);" in lpr and "LimbPartRender.rendered(entity);" in crr,
          "LIMB-14: a part whose renderer never ran gets Create's render info made; a first part not drawn: its hinges / claw drawn for it")
    check("getHorizontalDirection().getOpposite()" in rd("limb/LimbBaseBlock.java")
          and "getNearestLookingDirection().getOpposite()" in rd("limb/LimbClawBlock.java"),
          "LIMB-14: the limb base and the claw are placed facing the player (turned 180 from before)")
    check('say(p, "too_heavy")' not in lops and "VsPhysics.mass(" not in lops and "inertiaMassOrNaN(target)" in ltn
          and "LimbTentacleAnchor.pairHang(" in ltn and "here.worldHolds(pos.asLong()) > 0" in ltn
          and "mt <= mo ? LimbTentacleAnchor.LIFT_LIGHTER * mt : LimbTentacleAnchor.PAIR_HEAVIER * mt" in ltn
          and "max = capKg * g;" in lanc and "public int worldHolds(long except)" in ind14
          and "return task == TASK_SHIPHOLD && lift && point == null && mt > mo ? HOLD_LIFTED : HOLD_ROPE;" in ltn
          and "liftHull(level, ind, own, target, pos, held, mt, mo, now)" in ltn and "LimbTentacleAnchor.pairLift(" in ltn,
          "LIMB-14 / 14c: no weight rule on lifting a ship - the lighter one moves: a lighter one held is pulled up to 1.5 of its "
          "weight, a heavier one lifting raises the hull over it (pair lift), a heavier one slammed / pinned at 0.4 of its weight; "
          "a hull another tentacle holds on the world is not pulled")
    # ---- LIMB-14b (user 11-19 #4 a joint / base by blocks going black, #5 blocks put out from a ship not drawn) ----
    hm, hb = rd("limb/art/LimbHingeModel.java"), rd("limb/LimbHingeBlock.java")
    gr = rd("server/vsr/ShipChunkGrowthResend.java")
    check("int solid = solidSides(level, pos);" in hm and "relit.computeIfAbsent(solid, this::relight)" in hm
          and "if ((solid & 1 << d.get3DDataValue()) != 0 && onFace(q, d)) {" in hm and "new BakedQuad(q.getVertices(), q.getTintIndex(), to," in hm
          and "isSolidRender(level, n)" in hm,
          "LIMB-14b: a limb base / hinge model quad facing a solid neighbour reads its light from an open side; one flat on that face is not drawn")
    check("return d.isEmpty() ? Shapes.empty() : Shapes.create(d.bounds());" in hb
          and "public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {" in hb
          and "return voxels(size(), facing(state).get2DDataValue(), cell(state));" in hb,
          "LIMB-14b: a hinge's outline is one box (its cell's bounds); its collision keeps the 2 px voxels")
    check("@Mod.EventBusSubscriber(modid = \"radaraddon\")" in gr and "static final int[] AFTER_TICKS = {20, 60, 200};" in gr
          and "new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null)" in gr
          and "} else if (filled.add(c) && !fresh && !first) {" in gr and "ShipChunkResendServer.autoEnabled" in gr
          and "level.getChunk(cx, cz)" not in gr and "addRegionTicket(READ_TICKET" in gr
          and "removeRegionTicket(READ_TICKET" in gr and "READING.size()>=READ_LIMIT" in gr
          and "getChunkNow(" in gr and "if (to.isEmpty()) return false;" in gr,
          "LIMB-14b: a ship grown into a new shipyard chunk has it re-sent (vanilla packet, 1 / 3 / 10 s; VSR-1's auto switch)")
    rcv = body(drv, "public static void receive(ServerPlayer p, int keys, int seq)")
    check("!(p.getVehicle() instanceof SeatEntity seat)" in rcv and "if (ship == null) {" in rcv and "LimbWalk.legs(level, at).isEmpty()" in rcv
          and "LimbDriveLogic.fresh(now, d.lastTick)" in rcv and "return;   // someone else drives it" in rcv
          and "d.seq != Integer.MIN_VALUE && seq - d.seq <= 0" in rcv and "d.lastTick == now && ++d.inTick > PER_TICK" in rcv
          and "p.isSpectator()" in rcv and "if (id < 0L) {" in rcv and "d.keys = keys & LimbDriveLogic.ALL;" in rcv
          and rcv.index("d.lastTick == now") < rcv.index("d.seq = seq;") < rcv.index("d.lastTick = now;"),
          "LIMB-5 server: keys only from a living non-spectator on a Create seat on a ship with legs, sequence going up (the newest of a "
          "tick wins, at most 4 a tick), one driver a walker until the lease runs out (TK-007 §5)")
    dtk = body(drv, "private static boolean tick(MinecraftServer server, LimbDriver d)")
    dtl = body(drv, "public static void tick(MinecraftServer server)")
    check("boolean fresh = seated && LimbDriveLogic.fresh(now, d.lastTick);" in dtk and "int keys = fresh ? d.keys : 0;" in dtk
          and "p.level().dimension() == d.dim" in dtk and "d.holdUntil = now + REFUSED_TICKS;" in dtk and "now - d.lastTick <= ORPHAN_TICKS" in dtk
          and "} catch (RuntimeException e) {" in dtl and "RadarAddonMod.LOGGER.error(" in dtl and "TickEvent.Phase.END" in dev and "LimbDrive.tick(e.getServer());" in dev
          and "public static void onServerStopped(ServerStoppedEvent e)" in dev and "LimbDrive.clear();" in dev
          and "VsPhysics.directionToLocal(ship, look, false)" in drv,
          "LIMB-5 server tick: a driver off the seat (or in another dimension) or silent past the lease counts as all keys let go; a refused "
          "action not retried for a second; a driver gone 20 s dropped; one walker's failure logged and dropped, not the server tick's; the "
          "table emptied when the server stops; the look turned into the ship's frame (TK-004)")
    check("value = Dist.CLIENT" in dcl and "mc.screen == null && p.getVehicle() instanceof SeatEntity seat && onShip(seat) ? keys(p.input, mc) : 0" in dcl
          and "VS2ReflectionHelper.isOfficialShipyardChunk(" in dcl and "static final int RESEND = 8;" in dcl
          and "if (keys != last || keys != 0 && since >= RESEND) {" in dcl and "LimbDriveNetwork.send(keys, ++seq);" in dcl
          and "KeyMapping" not in dcl and dcl.index("if (mc.getConnection() == null) {") < dcl.index("LimbDriveNetwork.send(keys, ++seq);"),
          "LIMB-5 client: sends only seated on a ship's Create seat with no screen open - the game's own movement input (no new keys), "
          "on change and every 8 ticks while held")
    gtg = body(bee, "private void gaitTargets(")
    check({"TA", "TF", "TT", "TR"} <= set(gkeys) and 'g.contains("TA", Tag.TAG_LONG) ? g.getLong("TA") : -1L' in bee
          and "g.throttle = throttleNow(now);" in gtg and "if (!walking() || spinning()) {" in body(bee, "public boolean setThrottle(long now, double to)")
          and all("thrAt = -1L;" in body(bee, fn) for fn in ("public boolean relax(double speed)", "private void endGait()",
                                                             "public boolean beginGait(int mode, long start, LimbGaitParams g)"))
          and "c.throttle = throttle;" in rd("limb/LimbGaitParams.java") and "b.setThrottle(now, to)" in lwk3
          and "g.stride = s[0] * thr;" in rd("limb/LimbLegControl.java") and "g.stride *= thr;" in rd("limb/LimbLegControl.java")
          and "boolean idle = walk && throttleNow(now) <= 0.0" in gtg and "gaitStop >= 0L && (idle || LimbGait.stopped(stopTicks, gaitRamp))" in gtg
          and "!LimbDrive.drives(VsPhysics.shipId(VsPhysics.shipAt(own, worldPosition)))" in gtg and "stopGait(now);" in gtg
          and "b.driven(now);" in drv and "if (!walking() || thrAt >= 0L) {" in body(bee, "public void driven(long now)"),
          f"LIMB-5: the throttle saved under new gait keys (TA / TF / TT / TR; absent: full) and synced, set only on a walk (not on the spot), "
          f"cleared by a new gait / relax / its end; the gait's copy carries it; it scales the stride where the legs steer (both sides); "
          f"a stop at no throttle ends the walk at once; a driver's walk (marked driven) with no driver for its ship stops itself - {gkeys}")
    # LIMB-5 R1 (user 11-18 「最高挡位至少20m/s」): the gears, the turn by the speed, the brake; the numbers: test_limb_walk.py
    dlg = rd("limb/LimbDriveLogic.java")
    gears = re.search(r"public static final double CRUISE = ([\d.]+), TOP = ([\d.]+);", dlg)
    idle = re.search(r"public static final int IDLE_TICKS = (\d+), PARK_TICKS = (\d+);", dlg)
    check(gears is not None and float(gears.group(2)) >= 18.0 and float(gears.group(1)) < float(gears.group(2))
          and "st.gearSpeed = (keys & SPRINT) != 0 ? TOP : CRUISE;" in dlg and "go ? turn * turnRate(st.gearSpeed) : 0.0" in dlg
          and "Math.min(TURN_RATE, Math.toDegrees(LAT_MAX / speed))" in body(dlg, "public static double turnRate(double speed)")
          and "d.state.gearSpeed = legs.get(0).gaitSpeed();" in drv and "if (state == LimbDriveLogic.WALKING && legs.get(0).gaitSpeed() > 0.0) {" in drv
          and "thrRate = thrTo < thrFrom ? LimbDriveMath.rateDown(gaitSpeed, gaitRamp) : LimbDriveMath.rate(gaitSpeed, gaitRamp);" in bee
          and "thrRate = LimbDriveMath.rate(gaitSpeed, gaitRamp);" in body(bee, "public void driven(long now)")
          and "LimbDriveMath.rate(" not in body(bee, "public void driven(long now)").replace("LimbDriveMath.rate(gaitSpeed, gaitRamp)", "")
          and idle is not None and int(idle.group(1)) * 2 <= 20,
          f"LIMB-5 R1: sprint + W starts the top gear (18 m/s, user 11-18: {gears and gears.group(2)}), W the cruise ({gears and gears.group(1)}); a walking "
          f"turn at most what LAT_MAX allows at the walk's real speed (taken from the legs, a driver taking over a fast walk too); the "
          f"throttle up at the walk's own start, down at the run's braking; it stands half a second at none (IDLE_TICKS "
          f"{idle and idle.group(1)})")
    # R1 real game: the turn in / out by LAT_JERK, each leg ends a driver's stop with its foot down, the joints back faster
    # after a driver's walk (both sides), a driver's walk with no driver brakes as a driver letting go
    pose = rd("limb/LimbPose.java")
    check("double rate = slew(st.turnSent, go ? turn * turnRate(st.gearSpeed) : 0.0, turnStep(st.gearSpeed));" in dlg
          and "Math.toDegrees(LAT_JERK / speed) / 20.0" in body(dlg, "public static double turnStep(double speed)")
          and "boolean idle = walk && throttleNow(now) <= 0.0 && (gaitStop < 0L || now < gaitStart || !stepping(ticks));" in gtg
          and "return LimbLegControl.phaseOf(params(gait), ticks)[1] > 0.5;" in body(bee, "private boolean stepping(double ticks)")
          and "public static final double RETURN_SERVO = 60.0;" in pose and "public static final int RETURN_TICKS = 40;" in pose
          and "speed = Math.max(speed, LimbPose.RETURN_SERVO);" in gtg and "now - walkEnded < LimbPose.RETURN_TICKS" in gtg
          and gtg.index("walkEnded = now;") < gtg.index("gait = LimbGait.STAND;")
          and "walkEnded = level.getGameTime();" in body(bee, "protected void read(CompoundTag compound, boolean clientPacket)")
          and "setThrottle(now, 0.0);" in gtg and "if (spinning() || throttleNow(now) <= 0.0) {" in gtg,
          "LIMB-5 R1: a walking turn's rate changes at most LAT_JERK (the turn in and out, not in a tick); a driver's stop ends each leg "
          "with its foot down; after a driver's walk the joints go back to the stand at RETURN_SERVO for RETURN_TICKS (the client "
          "as the server, from the synced end); a driver's walk with no driver brakes by the throttle, then stands")
    dkeys = ("stand", "walk", "walk_fast", "spin_left", "spin_right", "spin_stop", "stop", "jump", "lie", "refused")
    check(all(f"message.radaraddon.limb_drive.{k}" in en and f"message.radaraddon.limb_drive.{k}" in zh for k in dkeys)
          and '"message.radaraddon.limb_drive." + key' in drv and '"message.radaraddon.limb_drive.refused", said' in drv,
          "LIMB-5: the driver's action-bar messages in both languages")
    print(f"limb: {PASS}/{PASS + FAIL} checks passed")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
