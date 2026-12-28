"""WP-1 P2 TrackLoopCache 离线验收（无 Minecraft / 无 VS）。

编译生产纯类（test_track_sim.PURE，含 TrackLoopCache）+ test_track_sim 里的 TrackSimProbe 台架（只用它的物理仿真录压缩序列，不跑它的 main）：
- 精度：仿真录下的各格压缩序列（平衡肘过 1 格台阶、路肩 kerb、30° 坡 ramp；轻 / 重履带；游戏 20 tick/s 取样，60 / 144 FPS 渲染）逐帧对比
  "每帧精确 TrackLoop.of + links" 与缓存式（A、B 各按自己的 dist 摆板再按 partialTick 插值，同渲染器）：每块板位置差 ≤ 0.1 px、转角差 ≤ 0.5°；
  输入不变（静置序列）时差恰为 0；
- 回归计数：输入不变每帧 0 次求解（旧式每帧 1 次）；行驶稳态每 tick ≤ 1 次；首帧 / 拓扑变化 ≤ 2 次；
- 离线计时：8 / 12 格 × 轻 / 重，旧式（每帧 of + links）vs 新式（命中帧 links × 2 + 插值，新 tick 帧加 of × 1），60 / 144 FPS 与静止。

Run: python tools/ai/test_track_loop_cache.py [--jdk <JDK directory>] [--verbose]
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_track_sim as T  # noqa: E402

PROBE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class TrackLoopCacheProbe {
 static final double POS_MAX = 0.1, ROT_MAX_DEG = 0.5;
 static void out(String sc, String key, double v) { System.out.println("M " + sc + " " + key + " " + v); }

 /** 仿真录下来的某一侧各格压缩（每 3 个物理步 = 1 个游戏 tick 一行）。 */
 static double[][] record(String name, WheelKind kind, double m, int W, int NC, int side) {
  TrackSimProbe p;
  double secs;
  if (name.equals("bogieStep")) {
   p = TrackSimProbe.bogieRun(kind, m, W, NC, true, 1, 0.0);
   secs = 15.0;
  } else if (name.equals("kerb")) {
   TrackSimProbe.Terrain kerb = (x, z) -> (z < -10.25 && z > -10.75) ? 63.375 : 63.0;
   p = new TrackSimProbe(kind, m, W, NC, kerb, 0.0);
   p.run(1.0); p.measure = true;
   p.rpmL = p.rpmR = p.rpmFor(2); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
   secs = 10.0;
  } else if (name.equals("ramp")) {
   double z0 = -NC / 2.0 - 1.0, tan = Math.tan(Math.toRadians(30));
   TrackSimProbe.Terrain ramp = (x, z) -> { double d = z0 - z; return d <= 0 ? 63.0 : 63.0 + Math.min(5.0, d * tan); };
   p = new TrackSimProbe(kind, m, W, NC, ramp, 0.0);
   p.run(1.0); p.measure = true;
   p.rpmL = p.rpmR = p.rpmFor(3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
   secs = 12.0;
  } else if (name.equals("stairs")) {
   TrackSimProbe.Terrain stairs = (x, z) -> { double d = -z - 8; if (d < 0) return 63.0; if (d >= 10) return 68.0; return 63.0 + 0.5 * Math.floor(d + 1); };
   p = new TrackSimProbe(kind, m, W, NC, stairs, 0.0);
   p.run(1.0); p.measure = true;
   p.rpmL = p.rpmR = p.rpmFor(3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
   secs = 10.0;
  } else {
   TrackSimProbe.Terrain stepT = (x, z) -> z < -12 ? 64.0 : 63.0;
   p = new TrackSimProbe(kind, m, W, NC, stepT, 0.0);
   p.run(1.0); p.vel = new WheelVec(0, 0, -3); p.measure = true;
   p.rpmL = p.rpmR = p.rpmFor(3); p.accel = 4.0;
   secs = 9.0;
  }
  p.rec = new ArrayList<>();
  p.recEvery = 3;
  p.run(secs);
  double[][] seq = new double[p.rec.size()][NC];
  for (int t = 0; t < seq.length; t++) for (int i = 0; i < NC; i++) seq[t][i] = p.rec.get(t)[8 + side * NC + i];
  return seq;
 }

 /** 一行的减震 px（TrackPose.lift，没有液气）。 */
 static double[] lifts(WheelKind kind, double[] comp) {
  double[] us = new double[comp.length];
  for (int i = 0; i < us.length; i++) us[i] = TrackPose.lift(kind, comp[i], 0.0);
  return us;
 }

 /** 共用的渲染口径：端轮偏移 / 侧裙 / 端轮随减震上下。 */
 static final class Ctx {
  final WheelKind kind; final int n, dyF, dzF, dyR, dzR; final boolean skirt;
  Ctx(WheelKind kind, int n) {
   this.kind = kind; this.n = n;
   int[] pr = TrackPose.presets(kind)[0];
   dyF = dyR = pr[0]; dzF = dzR = pr[1];
   skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  }
  double lf(double[] us) { return TrackPose.endLift(kind, dyF, us[0], skirt); }
  double lr(double[] us) { return TrackPose.endLift(kind, dyR, us[n - 1], skirt); }
  TrackLoop exact(double[] us) { return TrackLoop.of(kind, us, dyF, dzF, dyR, dzR, lf(us), lr(us), new boolean[n], false, false); }
 }

 /** 缓存式摆一帧（同 TrackRenderer.layoutLoop）：返回插值后的板，写进 y / z / r；usE = 本帧（partialTick 处）的精确减震。 */
 static void cached(TrackLoopCache c, Ctx x, double[] us0, double[] us1, double[] usE, double phase, double t, int count, double[] y, double[] z,
   double[] r, double[] ya, double[] za, double[] ra) {
  boolean[] lost = new boolean[x.n];
  boolean blend = c.update(x.kind, x.n, us0, us1, x.dyF, x.dzF, x.dyR, x.dzR, x.lf(us0), x.lf(us1), x.lr(us0), x.lr(us1), lost, false, false);
  if (c.exact()) {
   TrackLoop e = c.solveExact(x.kind, usE, x.dyF, x.dzF, x.dyR, x.dzR, x.lf(usE), x.lr(usE), lost, false, false);
   e.links(TrackPlates.distance(e, count, phase), count, y, z, r);
   return;
  }
  TrackLoop b = c.b();
  b.links(TrackPlates.distance(b, count, phase), count, y, z, r);
  if (blend) {
   TrackLoop a = c.a();
   a.links(TrackPlates.distance(a, count, phase), count, ya, za, ra);
   TrackLoopCache.lerp(t, count, ya, za, ra, y, z, r);
  }
 }

 static double rotDiff(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }

 static void checkRest() {
  WheelKind k = WheelKind.TRACK_HEAVY;
  double[] u = new double[8];
  boolean[] lost = new boolean[8];
  TrackLoop a = TrackLoop.of(k, u, 0, 1, 0, 4);
  int n = TrackLoop.linkCount(k, 8, 0, 1, 0, 4);
  if (a != TrackLoop.of(k, u, 0, 1, 0, 4, 0, 0, lost, 0)
      || a.length / n != TrackPlates.restStep(k, 8, 0, 1, 0, 4, 0)) throw new AssertionError("static reuse");
  u[1] = .001;
  if (a == TrackLoop.of(k, u, 0, 1, 0, 4)) throw new AssertionError("lift alias");
  u[1] = 0;
  lost[3] = true;
  if (a == TrackLoop.of(k, u, 0, 1, 0, 4, 0, 0, lost, 0)) throw new AssertionError("lost alias");
  for (int opt : new int[]{TrackLoop.OPT_IB, TrackLoop.OPT_VV}) {
   TrackLoop b = TrackLoop.of(k, u, 0, 1, 0, 4, 0, 0, null, opt);
   if (a == b || b == TrackLoop.of(k, u, 0, 1, 0, 4, 0, 0, null, opt)) throw new AssertionError("mutable state shared");
  }
  TrackLoop b = TrackLoop.of(k, u, 0, 2, 0, 4);
  if (a == b || a == TrackLoop.of(k, u, 0, 1, 0, 4)) throw new AssertionError("one entry only");
 }
 static boolean frame(TrackLoopCache cache, Ctx x, double[] a, double[] b, long tick) {
  return cache.update(x.kind, x.n, a, b, x.dyF, x.dzF, x.dyR, x.dzR, x.lf(a), x.lf(b),
    x.lr(a), x.lr(b), new boolean[x.n], false, false, tick);
 }
 static void checkCadence() {
  Ctx x = new Ctx(WheelKind.TRACK_HEAVY, 10);
  TrackLoopCache c = new TrackLoopCache();
  double[][] u = new double[5][x.n];
  for (int i = 0; i < u.length; i++) Arrays.fill(u[i], .52 + i * .001);
  if (!frame(c,x,u[0],u[1],1) || c.solves()!=2) throw new AssertionError("cold endpoints");
  if (frame(c,x,u[2],u[3],4) || !c.exact() || c.solves()!=2) throw new AssertionError("both expired");
  double[] actual = u[2].clone();
  actual[2] += .0003;
  TrackLoop e = c.solveExact(x.kind,actual,x.dyF,x.dzF,x.dyR,x.dzR,x.lf(actual),x.lr(actual),new boolean[x.n],false,false);
  int n = c.count();
  double[] y = new double[n], z = new double[n], r = new double[n], py = new double[n], pz = new double[n], pr = new double[n];
  x.exact(actual).links(1.37,n,y,z,r);
  e.links(1.37,n,py,pz,pr);
  if (c.exactSolves()!=1 || !Arrays.equals(y,py) || !Arrays.equals(z,pz) || !Arrays.equals(r,pr))
   throw new AssertionError("subtick precision");
  if (!frame(c,x,u[2],u[3],4) || c.solves()!=4 || c.exact()) throw new AssertionError("same tick recovery");
  if (!frame(c,x,u[3],u[4],5) || c.solves()!=5) throw new AssertionError("B reused as A");
  if (frame(c,x,u[4],u[4],9) || c.exact() || c.solves()!=5) throw new AssertionError("retain stationary");
  if (frame(c,x,u[2],u[2],14) || c.exact() || c.solves()!=6) throw new AssertionError("stationary miss");
  if (!frame(c,x,u[0],u[1],2) || c.exact() || c.solves()!=8) throw new AssertionError("world time rollback");
  if (frame(c,x,u[2],u[3],10) || !c.exact()) throw new AssertionError("first sparse pose");
  if (frame(c,x,u[3],u[4],18) || !c.exact()) throw new AssertionError("sparse motion");
  for (int i = 1; i <= 105; i++)
   if (!frame(c,x,u[3],u[4],18+8*i) || c.exact() || c.solves()!=10)
    throw new AssertionError("repeating sparse endpoints never cached");
  if (frame(c,x,u[0],u[1],900) || !c.exact()) throw new AssertionError("different sparse pose");
  u[1][5] += .0001;
  if (frame(c,x,u[0],u[1],908) || !c.exact()) throw new AssertionError("interior suspension changed");
 }
 public static void main(String[] args) {
  checkRest();
  checkCadence();
  if (args.length == 1 && args[0].equals("rest")) return;
  WheelKind[] kinds = {WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY};
  int[] widths = {4, 5}, cellsN = {5, 6};
  double[] masses = {8000, 30000};
  String[] scen = {"bogieStep", "kerb", "ramp", "step", "stairs"};
  for (int ki = 0; ki < 2; ki++) {
   WheelKind kind = kinds[ki];
   for (String name : scen) {
    for (int side = 0; side < 2; side++) {
     if (side == 1 && !name.equals("bogieStep")) continue;
     double[][] seq = record(name, kind, masses[ki], widths[ki], cellsN[ki], side);
     for (int fps : new int[]{60, 144}) {
      run(name + "_" + kind.id + "_s" + side + "_" + fps, kind, cellsN[ki], seq, fps);
      run("free" + name + "_" + kind.id + "_s" + side + "_" + fps, kind, cellsN[ki], seq, fps, Double.POSITIVE_INFINITY);
      run("game" + name + "_" + kind.id + "_s" + side + "_" + fps, kind, cellsN[ki], clientFilter(seq), fps);
     }
    }
   }
   // 输入不变：静置（同一行压缩 200 tick）
   double[][] still = new double[200][cellsN[ki]];
   for (double[] row : still) Arrays.fill(row, kind.sag * kind.travel);
   for (int fps : new int[]{60, 144}) run("static_" + kind.id + "_" + fps, kind, cellsN[ki], still, fps);
   // 首帧 / 拓扑变化：另测
   topology(kind, cellsN[ki]);
  }
  for (WheelKind kind : kinds) tickLiftCase(kind, kind == kinds[0] ? 5 : 6);
  timing();
  System.out.println("DONE");
 }

 static void run(String sc, WheelKind kind, int n, double[][] seq, int fps) { run(sc, kind, n, seq, fps, TrackLoopCache.JUMP_PX); }

 static void run(String sc, WheelKind kind, int n, double[][] seq, int fps, double jump) {
  Ctx x = new Ctx(kind, n);
  int count = TrackLoop.linkCount(kind, n, x.dyF, x.dzF, x.dyR, x.dzR);
  TrackLoopCache cache = new TrackLoopCache(jump);
  double[] y = new double[count], z = new double[count], r = new double[count];
  double[] ya = new double[count], za = new double[count], ra = new double[count];
  double[] ye = new double[count], ze = new double[count], re = new double[count];
  double maxPos = 0, maxRot = 0, worstAt = -1, step = 20.0 / fps;
  int frames = 0, firstFrameSolves = -1, blendFrames = 0, exactFrames = 0, unchangedFrames = 0, unchangedSolves = 0;
  int tickSolves = 0, curTick = -1, maxSteady = 0, maxAfterExact = 0;
  boolean prevExact = false, tickExact = false, firstTick = true;
  double[] thr = {0.02, 0.05, 0.1, 0.2, 0.3, 0.5, 1.0, 2.0};
  double[] thrPos = new double[thr.length], thrRot = new double[thr.length];
  int[] thrOver = new int[thr.length];
  for (double tau = 1.0; tau < seq.length - 1; tau += step) {
   int i = (int) Math.floor(tau);
   double t = tau - i;
   double[] us0 = lifts(kind, seq[i - 1]), us1 = lifts(kind, seq[i]);
   double[] comp = new double[n];
   for (int c = 0; c < n; c++) comp[c] = seq[i - 1][c] + (seq[i][c] - seq[i - 1][c]) * t;
   double[] usE = lifts(kind, comp);
   double phase = 1.7 * tau + 0.3;
   TrackLoop le = x.exact(usE);
   le.links(TrackPlates.distance(le, count, phase), count, ye, ze, re);
   int before = cache.solves();
   cached(cache, x, us0, us1, usE, phase, t, count, y, z, r, ya, za, ra);
   int d = cache.solves() - before;
   if (firstFrameSolves < 0) firstFrameSolves = d;
   if (i != curTick) {
    if (curTick > 1) { if (prevExact || tickExact) maxAfterExact = Math.max(maxAfterExact, tickSolves); else maxSteady = Math.max(maxSteady, tickSolves); }
    prevExact = tickExact; curTick = i; tickSolves = 0; tickExact = false;
   }
   if (i > 1) tickSolves += d;
   if (cache.exact()) { exactFrames++; tickExact = true; }
   if (cache.blend()) blendFrames++;
   if (Arrays.equals(us0, us1) && i > 1) { unchangedFrames++; if (!prevExact && !tickExact) unchangedSolves += d; }
   frames++;
   double fp = 0, fr = 0;
   for (int k = 0; k < count; k++) {
    double dp = Math.hypot(y[k] - ye[k], z[k] - ze[k]);
    if (dp > maxPos) { maxPos = dp; worstAt = tau; }
    fp = Math.max(fp, dp);
    fr = Math.max(fr, Math.toDegrees(rotDiff(r[k], re[k])));
   }
   maxRot = Math.max(maxRot, fr);
   double dm = 0;
   for (int c = 0; c < n; c++) dm = Math.max(dm, Math.abs(us1[c] - us0[c]));
   for (int q = 0; q < thr.length; q++) {
    if (dm <= thr[q]) { thrPos[q] = Math.max(thrPos[q], fp); thrRot[q] = Math.max(thrRot[q], fr); } else thrOver[q]++;
   }
  }
  if (!(prevExact || tickExact)) maxSteady = Math.max(maxSteady, tickSolves); else maxAfterExact = Math.max(maxAfterExact, tickSolves);
  out(sc, "maxPos", maxPos); out(sc, "maxRotDeg", maxRot); out(sc, "frames", frames); out(sc, "solves", cache.solves());
  out(sc, "maxSteadyTickSolves", maxSteady); out(sc, "maxAfterExactTickSolves", maxAfterExact); out(sc, "firstFrameSolves", firstFrameSolves);
  out(sc, "blendFrames", blendFrames); out(sc, "exactFrames", exactFrames); out(sc, "exactSolves", cache.exactSolves());
  out(sc, "unchangedFrames", unchangedFrames); out(sc, "unchangedSolves", unchangedSolves); out(sc, "worstAt", worstAt);
  out(sc, "oldSolves", frames);
  for (int q = 0; q < thr.length; q++) { out(sc, "thrPos" + q, thrPos[q]); out(sc, "thrRot" + q, thrRot[q]); out(sc, "thrOver" + q, thrOver[q]); }
 }

 /** 游戏客户端的减震显示滤波（WheelBlockEntityBase.clientTick）：目标 = 服务端同步来的压缩（每 2 tick 一次、保持），最快伸 1.5 m/s、压 5 m/s。 */
 static double[][] clientFilter(double[][] raw) {
  double[][] o = new double[raw.length][raw[0].length];
  double[] disp = raw[0].clone();
  for (int t = 0; t < raw.length; t++) {
   double[] tgt = raw[t - t % 2];
   for (int c = 0; c < disp.length; c++) {
    if (tgt[c] < disp[c]) disp[c] = Math.max(tgt[c], disp[c] - 1.5 * 0.05);
    else disp[c] += Math.min((tgt[c] - disp[c]) * 0.5, 5.0 * 0.05);
    o[t][c] = disp[c];
   }
  }
  return o;
 }

 /** 首帧、拓扑变化（打坏一格负重轮 / 端轮掉了 / 端轮偏移变了），行驶中（每 tick 减震变 0.03 px）：每次变化求解 ≤ 2 次，变化后稳态回到每 tick 1 次。 */
 static void topology(WheelKind kind, int n) {
  String sc = "topology_" + kind.id;
  Ctx x = new Ctx(kind, n);
  TrackLoopCache c = new TrackLoopCache();
  boolean[] lost = new boolean[n];
  double[][] u = new double[8][n];
  for (int t = 0; t < u.length; t++) for (int i = 0; i < n; i++) u[t][i] = 1.0 + 0.2 * i + 0.03 * t;
  int worst = 0;
  // tick 0：首帧 A != B（两条都要求）
  int b = c.solves();
  c.update(kind, n, u[0], u[1], x.dyF, x.dzF, x.dyR, x.dzR, x.lf(u[0]), x.lf(u[1]), x.lr(u[0]), x.lr(u[1]), lost, false, false);
  out(sc, "firstFrame", c.solves() - b); worst = Math.max(worst, c.solves() - b);
  b = c.solves();
  boolean bl = c.update(kind, n, u[0], u[1], x.dyF, x.dzF, x.dyR, x.dzR, x.lf(u[0]), x.lf(u[1]), x.lr(u[0]), x.lr(u[1]), lost, false, false);
  out(sc, "sameTickFrame", c.solves() - b); out(sc, "firstBlend", bl ? 1 : 0);
  // tick 1：稳态每 tick 1 次
  b = c.solves();
  c.update(kind, n, u[1], u[2], x.dyF, x.dzF, x.dyR, x.dzR, x.lf(u[1]), x.lf(u[2]), x.lr(u[1]), x.lr(u[2]), lost, false, false);
  out(sc, "steadyTick", c.solves() - b);
  // tick 2：第 1 格负重轮打坏（lost）→ 新 A + 新 B
  lost[1] = true;
  b = c.solves();
  bl = c.update(kind, n, u[2], u[3], x.dyF, x.dzF, x.dyR, x.dzR, x.lf(u[2]), x.lf(u[3]), x.lr(u[2]), x.lr(u[3]), lost, false, false);
  out(sc, "lostChange", c.solves() - b); worst = Math.max(worst, c.solves() - b); out(sc, "lostBlend", bl ? 1 : 0);
  // tick 3：稳态
  b = c.solves();
  c.update(kind, n, u[3], u[4], x.dyF, x.dzF, x.dyR, x.dzR, x.lf(u[3]), x.lf(u[4]), x.lr(u[3]), x.lr(u[4]), lost, false, false);
  out(sc, "afterLostSteady", c.solves() - b);
  // tick 4：车头诱导轮掉了
  b = c.solves();
  c.update(kind, n, u[4], u[5], x.dyF, x.dzF, x.dyR, x.dzR, x.lf(u[4]), x.lf(u[5]), x.lr(u[4]), x.lr(u[5]), lost, true, false);
  out(sc, "goneChange", c.solves() - b); worst = Math.max(worst, c.solves() - b);
  // tick 5：端轮偏移变了（扳手）：块数也要重算
  int cb = c.countSolves();
  b = c.solves();
  c.update(kind, n, u[5], u[6], x.dyF + 1, x.dzF, x.dyR, x.dzR, x.lf(u[5]), x.lf(u[6]), x.lr(u[5]), x.lr(u[6]), lost, true, false);
  out(sc, "offsetChange", c.solves() - b); worst = Math.max(worst, c.solves() - b); out(sc, "offsetCountSolves", c.countSolves() - cb);
  // tick 6：稳态
  b = c.solves();
  c.update(kind, n, u[6], u[7], x.dyF + 1, x.dzF, x.dyR, x.dzR, x.lf(u[6]), x.lf(u[7]), x.lr(u[6]), x.lr(u[7]), lost, true, false);
  out(sc, "afterOffsetSteady", c.solves() - b);
  out(sc, "topologyWorst", worst);
 }

 /**
  * 接线对照：按 TrackBlockEntity.tickLift 的口径（prevComp / dispComp 经 TrackPose.lift，含液气）喂缓存——prevComp 每 tick 设成上一 tick 的 dispComp，
  * 所以 A 输入 = 上一 tick 的 B 输入（逐位），稳态每 tick 1 次；对比"每帧精确 of(renderCompression 插值)"。
  */
 static void tickLiftCase(WheelKind kind, int n) {
  String sc = "ticklift_" + kind.id;
  double[][] seq = record("bogieStep", kind, kind == WheelKind.TRACK_LIGHT ? 8000 : 30000, kind == WheelKind.TRACK_LIGHT ? 4 : 5, n, 0);
  Ctx x = new Ctx(kind, n);
  int count = TrackLoop.linkCount(kind, n, x.dyF, x.dzF, x.dyR, x.dzR);
  TrackLoopCache cache = new TrackLoopCache();
  double[] y = new double[count], z = new double[count], r = new double[count], ya = new double[count], za = new double[count], ra = new double[count];
  double[] ye = new double[count], ze = new double[count], re = new double[count];
  double[][] hyd = new double[seq.length][n];
  for (int t = 0; t < seq.length; t++) for (int i = 0; i < n; i++) hyd[t][i] = 0.01 * Math.sin(0.05 * t + i);
  double maxPos = 0, maxRot = 0;
  int maxSteady = 0, steadyTicks = 0;
  boolean prevExact = true;
  for (int tick = 2; tick < seq.length - 1; tick++) {
   double prevComp[] = seq[tick - 1], disp[] = seq[tick], hp[] = hyd[tick - 1], hd[] = hyd[tick];
   double[] us0 = new double[n], us1 = new double[n];
   for (int i = 0; i < n; i++) { us0[i] = TrackPose.lift(kind, prevComp[i], hp[i]); us1[i] = TrackPose.lift(kind, disp[i], hd[i]); }
   int before = cache.solves();
   for (double t : new double[]{0.0, 0.33, 0.67, 0.99}) {
    double[] usE = new double[n];
    for (int i = 0; i < n; i++) usE[i] = TrackPose.lift(kind, prevComp[i] + (disp[i] - prevComp[i]) * t, hp[i] + (hd[i] - hp[i]) * t);
    TrackLoop le = x.exact(usE);
    double phase = 1.7 * (tick + t);
    le.links(TrackPlates.distance(le, count, phase), count, ye, ze, re);
    cached(cache, x, us0, us1, usE, phase, t, count, y, z, r, ya, za, ra);
    for (int k = 0; k < count; k++) {
     maxPos = Math.max(maxPos, Math.hypot(y[k] - ye[k], z[k] - ze[k]));
     maxRot = Math.max(maxRot, Math.toDegrees(rotDiff(r[k], re[k])));
    }
   }
   if (!cache.exact() && !prevExact) { steadyTicks++; maxSteady = Math.max(maxSteady, cache.solves() - before); }
   prevExact = cache.exact();
  }
  out(sc, "maxPos", maxPos); out(sc, "maxRotDeg", maxRot); out(sc, "maxSteadyTickSolves", maxSteady); out(sc, "steadyTicks", steadyTicks);
 }

 // ---------- 计时 ----------
 static double sink;

 static void timing() {
  for (WheelKind kind : new WheelKind[]{WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY}) {
   for (int n : new int[]{8, 12}) {
    Ctx x = new Ctx(kind, n);
    int count = TrackLoop.linkCount(kind, n, x.dyF, x.dzF, x.dyR, x.dzR);
    for (int fps : new int[]{60, 144, 0, -60, -144}) {
     // fps > 0 平地稳态行驶（每 tick 减震变化 < JUMP_PX）；0 静止；< 0 颠簸路面（每 tick 都超 JUMP_PX = 每帧精确重算，缓存的最坏情形）
     String sc = "time_" + kind.id + "_" + n + "_" + (fps == 0 ? "parked" : fps < 0 ? "rough" + (-fps) : String.valueOf(fps));
     double oldUs = 1e9, newUs = 1e9;
     for (int rep = 0; rep < 5; rep++) { oldUs = Math.min(oldUs, timeRun(kind, n, x, count, fps, false)); newUs = Math.min(newUs, timeRun(kind, n, x, count, fps, true)); }
     out(sc, "oldUs", oldUs); out(sc, "newUs", newUs);
    }
   }
  }
 }

 /** 每帧平均 µs。行驶：每 tick 一行新的减震（3 或 7.2 帧/tick）；fps == 0 = 静止（输入全程不变，60 FPS 帧）。 */
 static double timeRun(WheelKind kind, int n, Ctx x, int count, int fps, boolean cache) {
  boolean rough = fps < 0;
  int rate = fps == 0 ? 60 : Math.abs(fps);
  int ticks = 400;
  int frames = (int) Math.round(ticks * rate / 20.0);
  double[][] seq = new double[ticks + 2][n];
  Random rnd = new Random(5);
  for (int t = 0; t < seq.length; t++) for (int i = 0; i < n; i++) seq[t][i] = fps == 0 ? 0.12 : rough ? 0.12 + 0.06 * Math.sin(1.1 * t + i) + 0.01 * rnd.nextDouble() : 0.12 + 0.0012 * Math.sin(0.35 * t + i);
  double[] y = new double[count], z = new double[count], r = new double[count], ya = new double[count], za = new double[count], ra = new double[count];
  double[][] lifted = new double[seq.length][];
  for (int t = 0; t < seq.length; t++) lifted[t] = lifts(kind, seq[t]);
  double best = Double.MAX_VALUE;
  for (int round = 0; round < 3; round++) {
   TrackLoopCache c = new TrackLoopCache();
   long t0 = System.nanoTime();
   for (int f = 0; f < frames; f++) {
    double tau = 1.0 + f * 20.0 / rate;
    int i = (int) tau;
    double t = tau - i;
    double phase = 1.7 * tau;
    if (cache) {
     double[] usE = new double[n];
     for (int k = 0; k < n; k++) usE[k] = lifted[i - 1][k] + (lifted[i][k] - lifted[i - 1][k]) * t;
     cached(c, x, lifted[i - 1], lifted[i], usE, phase, t, count, y, z, r, ya, za, ra);
    } else {
     double[] us = new double[n];
     for (int k = 0; k < n; k++) us[k] = lifted[i - 1][k] + (lifted[i][k] - lifted[i - 1][k]) * t;
     TrackLoop lp = x.exact(us);
     lp.links(TrackPlates.distance(lp, count, phase), count, y, z, r);
    }
    sink += y[0] + z[count - 1] + r[3];
   }
   best = Math.min(best, (System.nanoTime() - t0) / 1000.0 / frames);
  }
  return best;
 }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk")
    parser.add_argument("--verbose", action="store_true")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    repo = Path(__file__).resolve().parents[2]
    root = repo / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
    files = [root / f"{n}.java" for n in T.PURE]
    with tempfile.TemporaryDirectory(prefix="radar-loop-cache-") as folder:
        (Path(folder) / "TrackSimProbe.java").write_text(T.SOURCE, encoding="utf-8")
        (Path(folder) / "TrackLoopCacheProbe.java").write_text(PROBE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(Path(folder) / "TrackSimProbe.java"),
                        str(Path(folder) / "TrackLoopCacheProbe.java")], check=True)
        res = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackLoopCacheProbe"], capture_output=True, text=True,
                             encoding="utf-8")
    if res.returncode != 0 or "DONE" not in res.stdout:
        print(res.stdout[-3000:])
        print(res.stderr[-3000:])
        print("FAILED: harness did not finish")
        sys.exit(1)
    M = {}
    for line in res.stdout.splitlines():
        p = line.split()
        if len(p) == 4 and p[0] == "M":
            M.setdefault(p[1], {})[p[2]] = float(p[3])
    fails, rows = [], []

    def gate(ok, label):
        rows.append((ok, label))
        if not ok:
            fails.append(label)

    worst_pos = worst_rot = 0.0
    n_prec = 0
    for sc, m in sorted(M.items()):
        if "maxPos" in m and not sc.startswith("static_") and not sc.startswith("free") and not sc.startswith("ticklift_"):
            n_prec += 1
            worst_pos = max(worst_pos, m["maxPos"])
            worst_rot = max(worst_rot, m["maxRotDeg"])
            gate(m["maxPos"] <= 0.1, f"{sc}: 每块板位置差 {m['maxPos']:.4f} px ≤ 0.1")
            gate(m["maxRotDeg"] <= 0.5, f"{sc}: 转角差 {m['maxRotDeg']:.4f}° ≤ 0.5")
            gate(m["maxSteadyTickSolves"] <= 1, f"{sc}: 插值 tick 的稳态每 tick 求解 {int(m['maxSteadyTickSolves'])} 次 ≤ 1（旧式每帧 1 次 = {int(m['oldSolves'])} 次 / {int(m['frames'])} 帧）")
            gate(m["maxAfterExactTickSolves"] <= 2, f"{sc}: 精确重算 tick 之后接回缓存的那 tick 求解 {int(m['maxAfterExactTickSolves'])} 次 ≤ 2")
            gate(m["exactSolves"] == m["exactFrames"], f"{sc}: 精确重算帧每帧恰 1 次（{int(m['exactFrames'])} 帧 / {int(m['exactSolves'])} 次）")
            gate(m["firstFrameSolves"] <= 2, f"{sc}: 首帧求解 {int(m['firstFrameSolves'])} 次 ≤ 2")
            gate(m["unchangedSolves"] == 0, f"{sc}: 输入不变的 {int(m['unchangedFrames'])} 帧求解 {int(m['unchangedSolves'])} 次 = 0")
        if sc.startswith("static_"):
            gate(m["maxPos"] == 0.0 and m["maxRotDeg"] == 0.0, f"{sc}: 输入不变差恰为 0（{m['maxPos']} px / {m['maxRotDeg']}°）")
            gate(m["solves"] <= 1, f"{sc}: {int(m['frames'])} 帧共求解 {int(m['solves'])} 次（首帧 A == B 共用 1 次；旧式 {int(m['oldSolves'])} 次）")
            gate(m["oldSolves"] > 0 and m["solves"] < m["oldSolves"], f"{sc}: 旧式每帧 1 次（{int(m['oldSolves'])}）过不了 0 次门")
            gate(m["blendFrames"] == 0, f"{sc}: 输入不变不插值")
        if sc.startswith("ticklift_"):
            gate(m["maxPos"] <= 0.1 and m["maxRotDeg"] <= 0.5 and m["maxSteadyTickSolves"] <= 1 and m["steadyTicks"] > 0,
                 f"{sc}: tickLift 口径（prev/disp + 液气 经 TrackPose.lift）{int(m['steadyTicks'])} 个插值 tick：位置差 {m['maxPos']:.4f} px ≤ 0.1，转角差 "
                 f"{m['maxRotDeg']:.4f}° ≤ 0.5，每 tick 求解 {int(m['maxSteadyTickSolves'])} ≤ 1（上一 tick 也走缓存的）")
        if sc.startswith("topology_"):
            gate(m["firstFrame"] == 2 and m["firstBlend"] == 1 and m["sameTickFrame"] == 0 and m["steadyTick"] == 1 and m["lostChange"] == 2
                 and m["afterLostSteady"] == 1 and m["afterOffsetSteady"] == 1 and m["topologyWorst"] <= 2 and m["offsetCountSolves"] == 1,
                 f"{sc}: 首帧 {int(m['firstFrame'])} / 同 tick 再来 {int(m['sameTickFrame'])} / 稳态 {int(m['steadyTick'])} / 打坏轮 {int(m['lostChange'])} "
                 f"（之后稳态 {int(m['afterLostSteady'])}）/ 端轮掉 {int(m['goneChange'])} / 端轮偏移 {int(m['offsetChange'])}（块数重算 "
                 f"{int(m['offsetCountSolves'])} 次，之后稳态 {int(m['afterOffsetSteady'])}），最多 {int(m['topologyWorst'])} ≤ 2")
    src = repo / "src/main/java/com/yourname/radaraddon"
    rend = (src / "client/TrackRenderer.java").read_text(encoding="utf-8")
    chainc = (src / "client/TrackChainClient.java").read_text(encoding="utf-8")
    be = (src / "vehicle/wheel/TrackBlockEntity.java").read_text(encoding="utf-8")
    cache_src = (root / "TrackLoopCache.java").read_text(encoding="utf-8")
    gate("TrackLoopCache" in T.PURE and "public final class TrackLoopCache" in cache_src and "static final Map" not in cache_src
         and "static Map" not in cache_src and "import net.minecraft" not in cache_src, "wiring: 顶层纯类、在 test_track_sim.PURE、无静态表")
    gate("private transient TrackLoopCache loopCache;" in be and "public TrackLoopCache loopCache()" in be,
         "wiring: 客户端 transient 字段在排尾格 BE 上（随 BE 卸载消失）")
    gate("be.loopCache()" in rend and "cache.update(" in rend and "TrackLoopCache.lerp(partial, count, prevY, prevZ, prevRot, linkY, linkZ, linkRot);" in rend
         and "TrackChainClient.reapply(" in rend and "TrackChainClient.apply(be, loop, usLoop," in rend,
         "wiring: 渲染器用缓存（A、B 各 links + 链条 apply 再插值，chain.step 仍只在 apply 里一次）")
    gate(rend.count("chain.step(") == 0 and chainc.count("chain.step(") == 1 and chainc.count("chain.apply(") == 1 and "public static void reapply(" in chainc,
         "wiring: TrackChainClient 每帧 step 一次、reapply 不推进状态")
    gate("TrackLoop.of(kind, us, lyF, dzF, lyR, dzR, liftF, liftR, lost, goneF, goneR, opts)" in rend and "unwindView.layout(be, n, partial, cellLight)" in rend
         and "TrackLoopCache cache = breakCell < 0 ? be.loopCache() : null;" in rend, "wiring: 断带路径（TrackUnwindView / 塌带）仍每帧精确求环带，不进缓存")
    # 接线契约：usA / usB 必须在填 us 的同一个逐格循环里由 tickLift(false) / tickLift(true) 填（只分配不填 = 缓存环带按全 0 减震画）
    i0 = rend.find("us[i] = c == null ? 0.0 : TrackPose.lift(kind, c.renderCompression(partial), c.renderHydro(partial));")
    seg = rend[i0:i0 + 600] if i0 >= 0 else ""
    gate(i0 >= 0 and "usA[i] = c == null ? 0.0 : c.tickLift(false);" in seg and "usB[i] = c == null ? 0.0 : c.tickLift(true);" in seg
         and seg.find("usA[i]") < seg.find("cellLight[i]"), "wiring: usA / usB 在填 us 的同一个逐格循环里由 tickLift(false / true) 填")
    for ok, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
    if args.verbose:
        for sc, m in sorted(M.items()):
            if "maxPos" in m and not sc.startswith(("static_", "free", "ticklift_")):
                print(f"  {sc:34s} 位置 {m['maxPos']:.4f} px  转角 {m['maxRotDeg']:.4f}°  帧 {int(m['frames'])}  插值 {int(m['blendFrames'])}  精确 {int(m['exactFrames'])}  求解 {int(m['solves'])}")
    print(f"精度：{n_prec} 条序列×帧率，最大位置差 {worst_pos:.4f} px，最大转角差 {worst_rot:.4f}°")
    thrs = [0.02, 0.05, 0.1, 0.2, 0.3, 0.5, 1.0, 2.0]
    print("阈值扫描（永不回退的对照 free*：一 tick 内最大格减震变化 ≤ 阈值的帧，插值的最大位置差 px / 转角差°；其余帧要回精确重算的占比）：")
    for q, th in enumerate(thrs):
        sel = [m for sc, m in M.items() if "maxPos" in m and sc.startswith("free")]
        tot = sum(m["frames"] for m in sel)
        print(f"  |dus|<={th:<5} 位置 {max(m[f'thrPos{q}'] for m in sel):.4f}  转角 {max(m[f'thrRot{q}'] for m in sel):.3f}  精确重算占 {sum(m[f'thrOver{q}'] for m in sel) / tot * 100:.1f}%")
    allex = sum(m["exactFrames"] for sc, m in M.items() if "exactFrames" in m and not sc.startswith(("static_", "game", "free")))
    allfr = sum(m["frames"] for sc, m in M.items() if "exactFrames" in m and not sc.startswith(("static_", "game", "free")))
    gex = sum(m["exactFrames"] for sc, m in M.items() if sc.startswith("game"))
    gfr = sum(m["frames"] for sc, m in M.items() if sc.startswith("game"))
    print(f"JUMP_PX = 0.05 精确重算占比：仿真原始压缩序列 {int(allex)}/{int(allfr)} 帧 = {allex / allfr * 100:.1f}%；过游戏客户端显示滤波后 {int(gex)}/{int(gfr)} 帧 = {gex / gfr * 100:.1f}%")
    print("计时（每帧平均 µs，旧 = 每帧 of + links，新 = 缓存）：")
    for sc, m in sorted(M.items()):
        if sc.startswith("time_"):
            print(f"  {sc[5:]:28s} 旧 {m['oldUs']:8.1f}  新 {m['newUs']:8.1f}  ({m['oldUs'] / m['newUs']:.1f}x)")
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} gates)")


if __name__ == "__main__":
    main()
