"""TU-1 A 履带负重轮整排下移 D（0–512 px，端轮留在方块上）离线验收（无 Minecraft / 无 VS）。

用户 10-31：「下移模型改成无限制 px，而且……除了前诱导轮和动力轮，其他的诱导轮可以整体上下移动」——每一格的负重轮连同扭杆 / 平衡肘 / 液气、
物理接地往下 D px；车头诱导轮、车尾主动轮（连同曲柄 / 撑臂）留在方块上（扳手 dy / dz 照旧），履带从高处的端轮斜着下到负重轮。

编译生产纯类（test_track_sim.PURE + TrackBones）+ test_track_sim 里的 TrackSimProbe 台架 + 本文件的 TrackDropProbe：
- 纯函数：clampDrop 0..512、dropM、extension、gearBase、loopDy；D = 0 时 extension / gearBase / TrackPose.of / TrackBones / 接地外形
  逐位同原式；D > 0 时端轮那一组骨骼与 D = 0 逐位同、负重轮那一组 posY 正好低 D、端格画不画负重轮按 loopDy。
- 环带连续性：D = 0..512 每 1 px × 轻 / 重 × 2 / 3 / 4 / 8 格 × 三种预设外形 × 静载 / 交替压缩 / 反交替：沿弧长不跳、逆时针、轮子都在环内、
  节距 0.9–1.1、不自交、块数有限。
- 物理（卡第 4 段第 2 条，D 按协调 10-31 改成 50 / 200）：重型履带车（5 宽 × 6 格，30 t / 60 t）静置质心比 D = 0 高 D/16 m ± 1 cm、无 NaN、
  末 2 s 竖直速度 < 1 cm/s；直驶 / 原地转向与 D = 0 的数并列打出。
- 画面 / 坐标一致：印 / 扬尘接地点（contactShip 同式）与物理接地点同高（与 D = 0 同）；画面环带不穿地（与 D = 0 同）；端轮（打掉时的出生点）
  留在方块上（方块系位置与 D = 0 逐位同）；断带拖着铺完甩出：整条链连着、不悬空不互插、甩出的链节躺在地上（与 D = 0 同量级）。
- 源码契约（Minecraft 类数值测不到的那几处）、扳手接法、语言键；美术：负重轮那一组下移 D 后与方块模型本体不相交、预览滑条。

Run: python tools/ai/test_track_drop.py [--jdk <JDK directory>] [--verbose]
"""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
import test_track_sim as T  # noqa: E402

WHEEL = ROOT / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
CLIENT = ROOT / "src/main/java/com/yourname/radaraddon/client"
LANG = ROOT / "src/main/resources/assets/radaraddon/lang"
ART = ROOT / "art/track"

PROBE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class TrackDropProbe {
 static int total, bad;
 static void check(boolean ok, String label) { total++; if (!ok) bad++; System.out.println((ok ? "C OK " : "C FAIL ") + label); }
 static void out(String sc, String key, double v) { System.out.println("M " + sc + " " + key + " " + v); }
 static String f(double v) { return String.format(Locale.ROOT, "%.4f", v); }
 static String e(double v) { return String.format(Locale.ROOT, "%.2e", v); }
 static final WheelKind H = WheelKind.TRACK_HEAVY;
 static final WheelKind[] KINDS = {WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY};
 static final int W = 5, NC = 6;

 // ---------------- 纯函数 ----------------

 static boolean sameBits(double a, double b) { return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b); }

 static boolean samePose(TrackPose a, TrackPose b) {
  return a.type == b.type && a.road == b.road && sameBits(a.roadPosY, b.roadPosY) && sameBits(a.roadRotX, b.roadRotX) && sameBits(a.idlerPosY, b.idlerPosY)
    && sameBits(a.idlerPosZ, b.idlerPosZ) && sameBits(a.idlerRotX, b.idlerRotX) && sameBits(a.sprocketPosY, b.sprocketPosY) && sameBits(a.sprocketPosZ, b.sprocketPosZ)
    && sameBits(a.sprocketRotX, b.sprocketRotX) && sameBits(a.roadArmPosY, b.roadArmPosY) && sameBits(a.roadArmPosZ, b.roadArmPosZ)
    && sameBits(a.roadArmRotX, b.roadArmRotX) && sameBits(a.roadArmScale, b.roadArmScale) && sameBits(a.idlerArmPosY, b.idlerArmPosY)
    && sameBits(a.idlerArmPosZ, b.idlerArmPosZ) && sameBits(a.idlerArmRotX, b.idlerArmRotX) && sameBits(a.idlerArmScale, b.idlerArmScale)
    && sameBits(a.boomPosZ, b.boomPosZ) && sameBits(a.boomRotX, b.boomRotX) && sameBits(a.boomScale, b.boomScale) && sameBits(a.hydroPx, b.hydroPx);
 }

 static boolean sameBones(TrackBones a, TrackBones b, int[] only) {
  for (int i : only) {
   if (!sameBits(a.posX[i], b.posX[i]) || !sameBits(a.posY[i], b.posY[i]) || !sameBits(a.posZ[i], b.posZ[i]) || !sameBits(a.rotX[i], b.rotX[i])
     || !sameBits(a.rotY[i], b.rotY[i]) || !sameBits(a.rotZ[i], b.rotZ[i]) || !sameBits(a.scaleZ[i], b.scaleZ[i]) || a.hidden[i] != b.hidden[i]) return false;
  }
  return true;
 }

 static void pure() {
  check(TrackPose.DROP_MIN == 0 && TrackPose.DROP_MAX == 512 && TrackPose.clampDrop(-7) == 0 && TrackPose.clampDrop(37) == 37 && TrackPose.clampDrop(512) == 512
    && TrackPose.clampDrop(9999) == 512 && TrackPose.END_DY_MIN == -2 && TrackPose.END_DY_MAX == 32,
    "纯函数：clampDrop 夹 0..512（往上 0，见 bound）；端轮扳手 dy 仍 −2..32");
  check(TrackPose.dropM(512) == 32.0 && TrackPose.dropM(16) == 1.0 && TrackPose.loopDy(5, 100) == 105 && TrackPose.loopDy(5, -9) == 5
    && TrackPose.clampLoopDy(600) == 544 && TrackPose.clampLoopDy(-9) == -2, "纯函数：dropM = px / 16、loopDy = 扳手 dy + 下移、环带系 dy 范围 −2..544");
  check(WheelTuning.EXTENSION_MAX >= TrackPose.hydroMax(H) + TrackPose.dropM(TrackPose.DROP_MAX)
    && new WheelCommand(0, 0, 1, 0, 0, TrackPose.extension(TrackPose.hydroMax(H), 512)).extension() == TrackPose.hydroMax(H) + 32.0
    && new WheelCommand(0, 0, 1, 0, 0, 2.9).extension() == 2.9 && new WheelCommand(0, 0, 1, 0, 0, 99).extension() == WheelTuning.EXTENSION_MAX,
    "物理：WheelCommand 伸出量上限 " + WheelTuning.EXTENSION_MAX + " m ≥ 液气 + 512 px（原来 3 m 会截住下移）；起落架加长 ≤ 3 m 不受影响");
  Random r = new Random(3);
  boolean same0 = true, endSame = true, roadDown = true, vis = true;
  int[] endBones = {TrackBones.IDLER, TrackBones.IDLER_ARM, TrackBones.IDLER_TBAR, TrackBones.IDLER_BOOM, TrackBones.IDLER_STRUT, TrackBones.SPROCKET};
  for (int it = 0; it < 40000; it++) {
   WheelKind k = KINDS[it & 1];
   double comp = r.nextDouble() * k.travel, dist = r.nextDouble() * 40 - 20, hy = r.nextDouble() < 0.3 ? r.nextDouble() * 0.6 : 0.0;
   int dy = r.nextInt(35) - 2, dz = r.nextInt(25), D = it < 8 ? new int[]{1, 2, 16, 50, 200, 511, 512, 3}[it] : 1 + r.nextInt(512);
   boolean right = r.nextBoolean(), front = r.nextBoolean(), back = r.nextBoolean(), skirt = r.nextBoolean();
   TrackPose base = TrackPose.of(k, comp, dist, right, front, back, dy, dz, skirt, hy);
   TrackPose z0 = TrackPose.of(k, comp, dist, right, front, back, dy, dz, skirt, hy, 0);
   TrackPose pd = TrackPose.of(k, comp, dist, right, front, back, dy, dz, skirt, hy, D);
   same0 &= samePose(base, z0) && z0.roadDrop == 0.0;
   boolean dead = r.nextBoolean(), endDead = r.nextBoolean();
   TrackBones b0 = TrackBones.of(k, z0, right, false, null, dead, Double.NaN, endDead, false, Double.NaN);
   TrackBones bd = TrackBones.of(k, pd, right, false, null, dead, Double.NaN, endDead, false, Double.NaN);
   // 端轮那一组（诱导轮 / 曲柄 / 端头 / 撑臂 / 曲柄支柱 / 主动轮）与 D = 0 逐位同；负重轮那一组 posY 低 D、转角不变
   endSame &= sameBits(pd.idlerPosY, z0.idlerPosY) && sameBits(pd.sprocketPosY, z0.sprocketPosY) && sameBits(pd.idlerArmPosY, z0.idlerArmPosY)
     && sameBits(pd.idlerArmRotX, z0.idlerArmRotX) && sameBits(pd.boomRotX, z0.boomRotX) && sameBones(b0, bd, endBones);
   roadDown &= Math.abs(pd.roadPosY - (z0.roadPosY - D)) < 1e-9 && Math.abs(pd.roadArmPosY - (z0.roadArmPosY - D)) < 1e-9 && sameBits(pd.roadArmRotX, z0.roadArmRotX)
     && sameBits(pd.roadArmScale, z0.roadArmScale) && Math.abs(bd.posY[TrackBones.ROAD] - (b0.posY[TrackBones.ROAD] - D)) < 1e-9
     && Math.abs(bd.posY[TrackBones.ROAD_ARM] - (b0.posY[TrackBones.ROAD_ARM] - D)) < 1e-9 && Math.abs(bd.rotX[TrackBones.ROAD_ARM] - b0.rotX[TrackBones.ROAD_ARM]) < 1e-9
     && Math.abs(bd.rotX[TrackBones.ROAD_TBAR] - b0.rotX[TrackBones.ROAD_TBAR]) < 1e-9 && Math.abs(bd.scaleZ[TrackBones.ROAD_ARM] - b0.scaleZ[TrackBones.ROAD_ARM]) < 1e-12
     && Math.abs(bd.rotX[TrackBones.ROAD] - b0.rotX[TrackBones.ROAD]) < 1e-9 && Math.abs(bd.rotY[TrackBones.ROAD] - b0.rotY[TrackBones.ROAD]) < 1e-9
     && Math.abs(bd.rotZ[TrackBones.ROAD] - b0.rotZ[TrackBones.ROAD]) < 1e-9
     && Math.abs(bd.posY[TrackBones.ROAD_STRUT] - (b0.posY[TrackBones.ROAD_STRUT] - D)) < 1e-9;
   int type = TrackPose.cellType(front, back);
   boolean endCell = type == TrackPose.FRONT_END || type == TrackPose.REAR_END;
   vis &= pd.road == (type == TrackPose.MID || endCell && TrackPose.endRoad(k, type == TrackPose.FRONT_END, dy + D, dz));
  }
  check(same0, "D = 0：TrackPose.of(…, 0) 与原式逐位同（4×10⁴ 组随机姿态）");
  check(endSame, "D > 0：端轮那一组（诱导轮 / 曲柄 / 端头 / 撑臂 / 曲柄支柱 / 主动轮，含打坏歪的）与 D = 0 逐位同（留在方块上）");
  check(roadDown, "D > 0：负重轮 / 摆臂 / 端头 / 液气支柱 posY 正好低 D、转角与拉伸不变（臂角 / 打坏负重轮的歪角由下移了的枢轴与轴接点重算，只差舍入 < 1e-9 rad）");
  check(vis, "D > 0：端格画不画负重轮按 loopDy（端轮离下移了的负重轮够远就画）");
  // 平衡肘整组跟着下移
  boolean bog = true;
  for (int it = 0; it < 2000; it++) {
   WheelKind k = KINDS[it & 1];
   double uf = r.nextDouble() * 4 - 2, ur = r.nextDouble() * 4 - 2;
   int D = 1 + r.nextInt(512);
   double[] g = TrackPose.bogie(k, uf, ur, 0.0, 0.0, true);
   TrackPose p0 = TrackPose.of(k, k.sag * k.travel, 0, true, true, true, 0, 0, false, 0.0, 0), pd = TrackPose.of(k, k.sag * k.travel, 0, true, true, true, 0, 0, false, 0.0, D);
   TrackBones a = TrackBones.of(k, p0, true, true, g, false, Double.NaN, false, false, Double.NaN), b = TrackBones.of(k, pd, true, true, g, false, Double.NaN, false, false, Double.NaN);
   for (int i : new int[]{TrackBones.BOGIE_BRACKET, TrackBones.BOGIE_ARM_F, TrackBones.BOGIE_ARM_R, TrackBones.BOGIE_SPRING, TrackBones.BOGIE_STRUT})
    bog &= Math.abs(b.posY[i] - (a.posY[i] - D)) < 1e-9 && sameBits(b.rotX[i], a.rotX[i]) && sameBits(b.scaleZ[i], a.scaleZ[i]);
  }
  check(bog, "D > 0：平衡肘支架 / 两臂 / 弹簧 / 支柱整组低 D、摆角与拉伸不变");
  // 接地外形：D = 0 逐位同；D > 0 = 原式在环带系 dy（loopDy）上，端轮上限仍按扳手 dy
  boolean shoe = true;
  for (int it = 0; it < 20000; it++) {
   WheelKind k = KINDS[it & 1];
   int type = r.nextInt(4), dy = r.nextInt(35) - 2, dz = r.nextInt(25), D = r.nextInt(513);
   boolean sk = r.nextBoolean();
   shoe &= Arrays.equals(TrackPose.shoe(k, type, dy, dz, 0), TrackPose.shoe(k, type, dy, dz)) && Arrays.equals(TrackPose.shoeCaps(k, type, dy, dz, sk, 0), TrackPose.shoeCaps(k, type, dy, dz, sk))
     && Arrays.equals(TrackDamage.bareShoeCaps(k, type, dy, dz, sk, 0), TrackDamage.bareShoeCaps(k, type, dy, dz, sk))
     && Arrays.equals(TrackPose.shoe(k, type, dy, dz, D), TrackPose.shoe(k, type, dy + D, dz));
   double[] c = TrackPose.shoeCaps(k, type, dy, dz, sk, D);
   if (c != null && (type == TrackPose.FRONT_END || type == TrackPose.REAR_END)) {
    double endCap = c[type == TrackPose.FRONT_END ? c.length - 1 : 0];
    shoe &= endCap == k.sag * k.travel + TrackPose.endCapPx(k, dy, sk) / 16.0 && c.length == (TrackPose.endRoad(k, type == TrackPose.FRONT_END, dy + D, dz) ? 3 : 2);
   }
   for (int part = 0; part < 4; part++) {
    double s = r.nextDouble() * 32 - 16, y = r.nextDouble() * 40 - 8;
    shoe &= TrackDamage.part(k, type, dy, dz, 0, s, y) == TrackDamage.part(k, type, dy, dz, s, y);
   }
  }
  check(shoe, "接地外形 / 上限 / 光负重轮上限 / 命中部位：D = 0 与原式逐位同；D > 0 外形 = 环带系 dy 上的原式、端轮上限按扳手 dy");
  // 缓存键：reach 在环带系 dy 范围里一一对应、端轮扳手范围内与原式同
  boolean reach = TrackSlackEnd.reach(H, true, 0, 0) == TrackSlackEnd.reach(H, true, 0, 0) && TrackSlackEnd.reach(H, true, 544, 24) >= TrackSlackEnd.reachMin(H)
    && TrackSlackEnd.reach(H, false, 300, 7) <= TrackSlackEnd.REACH_MAX && Double.isFinite(TrackSlackEnd.reach(WheelKind.TRACK_LIGHT, false, 200, 0));
  check(reach, "TrackSlackEnd.reach 收环带系 dy（到 544）不再夹到 32、有限、在 [下限, REACH_MAX]");
 }

 // ---------------- 往上的界 ----------------

 static void bound() {
  int upMin = Integer.MAX_VALUE;
  StringBuilder why = new StringBuilder();
  for (WheelKind k : KINDS) {
   double road = TrackPose.HUB_Y - k.radius * 16.0;
   double idler = TrackPose.idlerY(k) - TrackPose.idlerRho(k) - TrackPose.beltPx(k) / 2.0, spr = TrackPose.sprocketY(k) - TrackPose.sprocketRho(k) - TrackPose.beltPx(k) / 2.0;
   double sc = k.sag * k.travel * 16.0, fenderGap = TrackPose.roadFenderMax(k) - (k.travel * 16.0 - sc);
   out("bound_" + k.id, "idlerAboveRoad", idler - road); out("bound_" + k.id, "sprocketAboveRoad", spr - road);
   out("bound_" + k.id, "fenderSpareAtFullBump", fenderGap);
   // 往上 U px：负重轮顶上的履带压到底时离挡泥板要 ≥ U、端轮外缘底仍不低于负重轮接地底（扳手 dy 最低 −2 再吃掉 2 px）
   int uMax = (int) Math.max(0.0, Math.floor(Math.min(fenderGap, Math.min(idler, spr) - road + TrackPose.END_DY_MIN)));
   out("bound_" + k.id, "upMaxPx", uMax);
   upMin = Math.min(upMin, uMax);
   why.append(k.id).append(" 端轮外缘底高出负重轮接地底 ").append(f(idler - road)).append(" / ").append(f(spr - road)).append(" px、压到底离挡泥板 ")
     .append(f(fenderGap)).append(" px → 最多往上 ").append(uMax).append(" px；");
  }
  out("bound", "upMaxPx", upMin);
  check(-TrackPose.DROP_MIN == upMin, "往上的界（端轮扳手 dy 最低 −2 一并算）：" + why + "两种取小 = " + upMin + " px = −DROP_MIN");
 }

 // ---------------- 环带连续性 ----------------

 static double segDist(double py, double pz, double ay, double az, double by, double bz) {
  double dy = by - ay, dz = bz - az, ll = dy * dy + dz * dz;
  double t = ll < 1e-24 ? 0.0 : Math.max(0.0, Math.min(1.0, ((py - ay) * dy + (pz - az) * dz) / ll));
  double ey = ay + dy * t - py, ez = az + dz * t - pz;
  return Math.sqrt(ey * ey + ez * ez);
 }

 static boolean cross(double[] y, double[] z, int i, int j) {
  int m = y.length;
  double ay = y[i], az = z[i], by = y[(i + 1) % m], bz = z[(i + 1) % m], cy = y[j], cz = z[j], dy = y[(j + 1) % m], dz = z[(j + 1) % m];
  double o1 = (bz - az) * (cy - ay) - (by - ay) * (cz - az), o2 = (bz - az) * (dy - ay) - (by - ay) * (dz - az);
  double o3 = (dz - cz) * (ay - cy) - (dy - cy) * (az - cz), o4 = (dz - cz) * (by - cy) - (dy - cy) * (bz - cz);
  return o1 * o2 < -1e-12 && o3 * o4 < -1e-12;
 }

 /** 一条环带的问题：0 好；位 1 断 / 2 顺时针 / 4 轮子出环 / 8 节距 / 16 自交 / 32 非有限（64 = 比 D − 1 跳变，sweep 里判）。 */
 static int loopBad(WheelKind k, int n, double[] us, int dy, int dz, int D, boolean skirt, double[] worst) {
  return loopBad(k, n, us, dy, dz, D, skirt, worst, null);
 }

 /** 两条折线（点集）的 Hausdorff 距离（2 px 网格找近邻；超过 2 px 按 2 px 以上记 9）。 */
 static double hausdorff(double[][] a, double[][] b) {
  return Math.max(oneSide(a, b), oneSide(b, a));
 }

 static double oneSide(double[][] a, double[][] b) {
  java.util.HashMap<Long, java.util.ArrayList<Integer>> g = new java.util.HashMap<>();
  for (int i = 0; i < b[0].length; i++) g.computeIfAbsent(cellKey(Math.floor(b[0][i] / 2.0), Math.floor(b[1][i] / 2.0)), x -> new java.util.ArrayList<>()).add(i);
  double worst = 0;
  for (int i = 0; i < a[0].length; i++) {
   double cy = Math.floor(a[0][i] / 2.0), cz = Math.floor(a[1][i] / 2.0), best = 9.0;
   for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) {
    java.util.ArrayList<Integer> l = g.get(cellKey(cy + u, cz + v));
    if (l == null) continue;
    for (int j : l) best = Math.min(best, Math.hypot(a[0][i] - b[0][j], a[1][i] - b[1][j]));
   }
   worst = Math.max(worst, Math.min(best, 9.0));
  }
  return worst;
 }

 static long cellKey(double y, double z) {
  return ((long) y << 32) ^ ((long) z & 0xffffffffL);
 }

 static int loopBad(WheelKind k, int n, double[] us, int dy, int dz, int D, boolean skirt, double[] worst, double[][] poly) {
  int ly = TrackPose.loopDy(dy, D);
  double lf = TrackPose.endLift(k, dy, us[0], skirt), lr = TrackPose.endLift(k, dy, us[n - 1], skirt);
  TrackLoop lp = TrackLoop.of(k, us, ly, dz, ly, dz, lf, lr);
  int count = TrackLoop.linkCount(k, n, ly, dz, ly, dz);
  int bad = 0;
  // 按弧长 0.25 px 取点（固定 400 点在 D = 512 的长环上点距 3 px，弦切进轮子 s²/8ρ ≈ 0.2 px，是量具误差不是环带问题）
  int M = Math.max(400, (int) Math.ceil(lp.length / 0.25));
  double[] y = new double[M], z = new double[M], pt = new double[4];
  for (int i = 0; i < M; i++) { lp.point(lp.length * i / M, pt); y[i] = pt[0]; z[i] = pt[1]; if (!Double.isFinite(pt[0]) || !Double.isFinite(pt[1])) bad |= 32; }
  if (!Double.isFinite(lp.length) || count <= 0) bad |= 32;
  if ((bad & 32) != 0) return bad;
  if (poly != null) { poly[0] = y; poly[1] = z; poly[2] = new double[]{lp.length, count}; }
  double gap = 0, area = 0;
  for (int i = 0; i < M; i++) { int j = (i + 1) % M; gap = Math.max(gap, Math.hypot(y[j] - y[i], z[j] - z[i])); area += z[i] * y[j] - z[j] * y[i]; }
  if (gap > lp.length / M + 1e-6) bad |= 1;
  if (!(area > 0)) bad |= 2;
  double[][] c = TrackLoop.circles(k, us, ly, dz, ly, dz, lf, lr, null);
  int[] press = TrackLoop.presses(c[3], c[4]);
  double out = 0;
  for (int pi : press) {
   if ((int) c[3][pi] == TrackLoop.CONTACT) continue;
   double dmin = 1e9;
   int at = 0;
   for (int i = 0; i < M; i++) { double dd = Math.hypot(y[i] - c[1][pi], z[i] - c[0][pi]); if (dd < dmin) { dmin = dd; at = i; } }
   for (int q = -4; q <= 4; q++) { int i = ((at + q) % M + M) % M; dmin = Math.min(dmin, segDist(c[1][pi], c[0][pi], y[i], z[i], y[(i + 1) % M], z[(i + 1) % M])); }
   out = Math.max(out, c[2][pi] - dmin);
  }
  if (out > 0.02) bad |= 4;
  double ratio = lp.length / (count * TrackPose.LINK_PITCH);
  if (ratio < 0.9 || ratio > 1.1) bad |= 8;
  worst[0] = Math.max(worst[0], gap / (lp.length / M));
  worst[1] = Math.max(worst[1], out);
  worst[2] = Math.min(worst[2], ratio);
  worst[3] = Math.max(worst[3], ratio);
  int N = 200;
  double[] sy = new double[N], sz = new double[N];
  for (int i = 0; i < N; i++) { sy[i] = y[i * M / N]; sz[i] = z[i * M / N]; }
  outer:
  for (int i = 0; i < N; i++) for (int j = i + 2; j < N; j++) {
   if (i == 0 && j == N - 1) continue;
   if (cross(sy, sz, i, j)) { bad |= 16; break outer; }
  }
  return bad;
 }

 static void sweep() {
  int loops = 0;
  for (WheelKind k : KINDS) {
   int[][] pr = TrackPose.presets(k);
   double sc = k.sag * k.travel, top = k.travel;
   for (int n : new int[]{2, 3, 4, 8}) {
    int badN = 0, firstBad = -1;
    String firstWhat = "";
    double[] worst = {0, 0, 9, 0};
    double hMax = 0, dLen = 0, hIn = 0, swLen = 0;
    int dCount = 0, switches = 0, swLinks = 0;
    String swAt = "";
    for (int pi = 0; pi < pr.length; pi++) for (int pat = 0; pat < 3; pat++) {
     double[][] prev = null;
     for (int D = 0; D <= TrackPose.DROP_MAX; D++) {
      double[] us = new double[n];
      for (int i = 0; i < n; i++) us[i] = TrackPose.lift(k, pat == 0 ? sc : (i + pat) % 2 == 0 ? top : 0.0, 0.0);
      boolean skirt = pr[pi][0] <= TrackPose.fenderDyMax(k);
      double[][] poly = new double[3][];
      int b = loopBad(k, n, us, pr[pi][0], pr[pi][1], D, skirt, worst, poly);
      loops++;
      // 跳变：D → D + 1 只有两个端轮相对负重轮高 1 px，整条环带（点集）最多挪 1 px（+ 取点误差）、环长最多变 2 × 2 px、块数最多变 1。
      // 例外只有一种：端格负重轮露出（endRoad 由假变真：端轮离开本格负重轮，负重轮进环带）——今天扳手 dy 同一步就这样（+3 块），只许在扳手范围里
      int ly = TrackPose.loopDy(pr[pi][0], D);
      if (prev != null && poly[0] != null) {
       double h = hausdorff(prev, poly), dl = Math.abs(poly[2][0] - prev[2][0]);
       int dc = (int) Math.abs(poly[2][1] - prev[2][1]);
       boolean sw = TrackPose.endRoad(k, true, ly - 1, pr[pi][1]) != TrackPose.endRoad(k, true, ly, pr[pi][1])
         || TrackPose.endRoad(k, false, ly - 1, pr[pi][1]) != TrackPose.endRoad(k, false, ly, pr[pi][1]);
       if (sw) {
        switches++; swLen = Math.max(swLen, dl); swLinks = Math.max(swLinks, dc);
        if (swAt.isEmpty()) swAt = "loopDy " + (ly - 1) + "→" + ly + "（dz " + pr[pi][1] + "）";
        if (ly > TrackPose.END_DY_MAX) b |= 64;
       } else if (ly > TrackPose.END_DY_MAX) {
        hMax = Math.max(hMax, h); dLen = Math.max(dLen, dl); dCount = Math.max(dCount, dc);
        if (h > 1.2 || dl > 4.0 + 1e-9 || dc > 1) b |= 64;
       } else {
        hIn = Math.max(hIn, h);
        if (h > 2.0) b |= 64;
       }
      }
      prev = poly[0] == null ? null : poly;
      if (b != 0) { badN++; if (firstBad < 0) { firstBad = D; firstWhat = "preset " + pi + " pattern " + pat + " bits " + b; } }
     }
    }
    String sc0 = "sweep_" + k.id + "_" + n;
    out(sc0, "bad", badN); out(sc0, "stepHausdorffPx", hMax); out(sc0, "stepLenPx", dLen); out(sc0, "stepLinks", dCount); out(sc0, "stepHausdorffInWrenchRangePx", hIn);
    out(sc0, "endRoadSwitches", switches); out(sc0, "switchLenPx", swLen); out(sc0, "switchLinks", swLinks); out(sc0, "gapRel", worst[0]); out(sc0, "wheelOut", worst[1]); out(sc0, "pitchMin", worst[2]); out(sc0, "pitchMax", worst[3]);
    check(badN == 0, "环带连续性 " + k.id + " " + n + " 格：D = 0..512 每 1 px × 3 预设 × 静载 / 交替 / 反交替（" + (513 * 9) + " 条）不断不自交、逆时针、轮子不穿出履带"
      + "（最深 " + f(worst[1]) + " px）、节距 " + f(worst[2] * 4) + "–" + f(worst[3] * 4) + " px；环带系 dy 超出扳手范围（> 32）后每加 1 px 整条环带最多挪 " + f(hMax) + " px、环长最多变 "
      + f(dLen) + " px、块数最多变 " + dCount + "（不跳变）；扳手范围内最多挪 " + f(hIn) + " px；端格负重轮露出 " + switches + " 步" + (switches == 0 ? "" : "（" + swAt + "，环长 +"
      + f(swLen) + " px、+" + swLinks + " 块，同今天扳手 dy 这一步）") + (badN == 0 ? "" : "；坏 " + badN + " 条，首个 D = " + firstBad + " " + firstWhat));
   }
  }
  out("sweep", "loops", loops);
 }

 // ---------------- 物理 ----------------

 static TrackSimProbe car(WheelKind kind, double m, int px, TrackSimProbe.Terrain terrain, double release) {
  TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, terrain, release);
  p.trackDropPx = px;
  p.pos = p.pos.add(new WheelVec(0, TrackPose.dropM(px), 0));
  p.refresh();
  return p;
 }

 static boolean finite(TrackSimProbe p) {
  boolean ok = p.pos.finite() && p.vel.finite() && p.omega.finite();
  if (p.last != null) for (double c : p.last.compression()) ok &= Double.isFinite(c);
  return ok;
 }

 static double[] settle(double m, int px) {
  TrackSimProbe p = car(H, m, px, TrackSimProbe.flat(), 0.3);
  p.measure = true;
  p.run(1.5);
  for (int i = 0; i < 30; i++) p.tick();
  double vy = 0, vr = 0;
  boolean fin = true;
  for (int i = 0; i < 120; i++) { p.tick(); fin &= finite(p); vy = Math.max(vy, Math.abs(p.vel.y)); vr = Math.max(vr, p.vel.length() + p.omega.length()); }
  double sag = 0;
  for (int k = 0; k < 2 * NC; k++) sag += p.last.compression()[k] / (2 * NC) / H.travel;
  // 印 / 扬尘接地点（TrackBlockEntity.contactShip 同式）与物理接地点的高差（只量着地的格）
  WheelContact[] lc = p.solver.lastContacts();
  double fxGap = 0;
  for (int i = 0; i < 2 * NC; i++) {
   if (lc[i] == null || !lc[i].hit()) continue;
   WheelVec a = p.anchors[i];
   WheelVec ship = new WheelVec(a.x, a.y - (H.travel - p.last.compression()[i]) - H.radius - 0.0 - TrackPose.dropM(px), a.z);
   fxGap = Math.max(fxGap, Math.abs(p.state().toWorld(ship).y - lc[i].point().y));
  }
  return new double[]{p.pos.y, vy, vr, fin && finite(p) ? 1 : 0, p.drawPen, sag, fxGap};
 }

 static double[] straight(double m, int px) {
  TrackSimProbe p = car(H, m, px, TrackSimProbe.flat(), 0.0);
  p.run(2.0); p.measure = true;
  double vmax = WheelTuning.driveSpeed(H, 256);
  p.rpmL = p.rpmR = -256; p.accel = 4.0;
  double t80 = -1, top = 0;
  boolean fin = true;
  for (int i = 0; i < 60 * 10; i++) { p.tick(); fin &= finite(p); top = Math.max(top, p.speed()); if (t80 < 0 && p.speed() >= 0.8 * vmax) t80 = i * TrackSimProbe.DT; }
  double yaw = Math.abs(p.yaw()), pitch = p.maxPitchDeg, roll = p.maxRollDeg;
  WheelVec start = p.pos;
  p.rpmL = p.rpmR = 0; p.accel = 0; p.brake = 1;
  int guard = 0;
  while (p.speed() > 0.3 && guard++ < 60 * 20) { p.tick(); fin &= finite(p); }
  p.run(1.0);
  return new double[]{top, t80 < 0 ? 99 : t80, yaw, Math.max(pitch, p.maxPitchDeg), Math.max(roll, p.maxRollDeg), p.pos.sub(start).length(), fin && finite(p) ? 1 : 0};
 }

 static double[] pivot(double m, int px) {
  TrackSimProbe p = car(H, m, px, TrackSimProbe.flat(), 0.0);
  p.run(2.0); p.measure = true;
  WheelVec start = p.pos;
  p.rpmL = p.rpmFor(3); p.rpmR = p.rpmFor(-3); p.accel = 2.0;
  double turned = p.turnFor(5.0);
  double yawRate = p.omega.y;
  double drift = new WheelVec(p.pos.x - start.x, 0, p.pos.z - start.z).length();
  double kin = Math.abs(yawRate) / (3.0 / ((W - 1 + 2 * H.anchorSide) / 2.0));
  double roll = p.maxRollDeg;
  boolean fin = finite(p);
  p.rpmL = p.rpmR = 0; p.brake = 1; p.run(2.0);
  return new double[]{Math.abs(turned), drift, kin, roll, Math.abs(p.omega.y), fin && finite(p) ? 1 : 0};
 }

 static void physics() {
  int[] drops = {50, 200};
  for (double m : new double[]{30000, 60000}) {
   String t = H.id + "_" + (Math.round(m / 100) / 10.0) + "t";
   double[] a = settle(m, 0);
   out("settle_" + t, "comY_0", a[0]); out("settle_" + t, "vy_0", a[1]); out("settle_" + t, "drawPen_0", a[4]); out("settle_" + t, "fxGap_0", a[6]);
   for (int D : drops) {
    double[] b = settle(m, D), want = {TrackPose.dropM(D)};
    out("settle_" + t, "comY_" + D, b[0]); out("settle_" + t, "rise_" + D, b[0] - a[0]); out("settle_" + t, "vy_" + D, b[1]); out("settle_" + t, "rest_" + D, b[2]);
    out("settle_" + t, "drawPen_" + D, b[4]); out("settle_" + t, "sag_" + D, b[5]); out("settle_" + t, "fxGap_" + D, b[6]);
    String d = "A 静置 " + t + " D = " + D + " px：";
    check(b[3] == 1, d + "全程无 NaN");
    check(Math.abs(b[0] - a[0] - want[0]) <= 0.01, d + "质心比 D = 0 高 " + f(b[0] - a[0]) + " m（要 " + f(want[0]) + " ± 0.01）");
    check(b[1] < 0.01, d + "末 2 s 竖直速度 < 1 cm/s（" + e(b[1]) + " m/s；D = 0 " + e(a[1]) + "）");
    check(Math.abs(b[5] - a[5]) < 0.01, d + "静下沉比不变（" + f(a[5]) + " / " + f(b[5]) + "）");
    check(b[4] <= a[4] + 0.01, d + "画面环带（台架同渲染器摆板）穿地 " + f(b[4]) + " m ≤ D = 0 的 " + f(a[4]) + " + 1 cm（协调 10-31 放宽：斜段摆板多穿 ≤ 8 mm，接受）");
    check(Math.abs(b[6] - a[6]) <= 1e-6, d + "印 / 扬尘接地点与物理接地点高差与 D = 0 同（" + e(a[6]) + " / " + e(b[6]) + " m）");
   }
  }
  double m = 30000;
  String t = H.id + "_30.0t";
  double[] s0 = straight(m, 0), p0 = pivot(m, 0);
  String[] sk = {"top", "t80", "yaw", "pitch", "roll", "brakeDist", "finite"}, pk = {"turned", "drift", "kinRatio", "roll", "stopYawRate", "finite"};
  for (int i = 0; i < sk.length; i++) out("straight_" + t, sk[i] + "_0", s0[i]);
  for (int i = 0; i < pk.length; i++) out("pivot_" + t, pk[i] + "_0", p0[i]);
  for (int D : drops) {
   double[] s = straight(m, D), p = pivot(m, D);
   for (int i = 0; i < sk.length; i++) out("straight_" + t, sk[i] + "_" + D, s[i]);
   for (int i = 0; i < pk.length; i++) out("pivot_" + t, pk[i] + "_" + D, p[i]);
   check(s[6] == 1 && p[5] == 1, "A 直驶 / 原地转向 " + t + " D = " + D + " px：无 NaN");
   // D = 200（车身高出 12.5 格）：重心远高于轮距，起步加速就会仰翻——真物理，不门，只出数（协调 10-31）
   if (D <= 50) check(s[0] >= 0.8 * s0[0] && s[5] <= 2.0 * s0[5] && s[2] < 0.05,
     "A 直驶 " + t + " D = " + D + " px（D = 0 / D）：极速 " + f(s0[0]) + " / " + f(s[0]) + " m/s，t80 " + f(s0[1]) + " / " + f(s[1]) + " s，制动距离 " + f(s0[5]) + " / "
     + f(s[5]) + " m，偏航 " + e(s0[2]) + " / " + e(s[2]) + " rad，最大俯仰 " + f(s0[3]) + " / " + f(s[3]) + "°，侧倾 " + f(s0[4]) + " / " + f(s[4]) + "°");
   if (D <= 50) check(p[0] >= 0.5 * p0[0] && p[0] <= 2.0 * p0[0] && p[3] < 20.0,
     "A 原地转向 " + t + " D = " + D + " px（D = 0 / D）：5 s 转 " + f(p0[0]) + " / " + f(p[0]) + " rad，漂移 " + f(p0[1]) + " / " + f(p[1]) + " m，运动学比 "
     + f(p0[2]) + " / " + f(p[2]) + "，侧倾 " + f(p0[3]) + " / " + f(p[3]) + "°，松开后偏航角速度 " + e(p0[4]) + " / " + e(p[4]));
  }
 }

 // ---------------- 坐标一致 ----------------

 /** 端轮出生点（台架 shootEnd：环带系 loopDy + 排架 gearBase）换回方块系的高 px：应与 D = 0 同（端轮留在方块上）。 */
 static double[] endSpawn(int px) {
  TrackSimProbe p = car(H, 30000, px, TrackSimProbe.flat(), 0.0);
  p.run(2.0);
  WheelBodyState b = p.state();
  p.shootEnd(0, true, 7, p.shellFrom(0, 90.0, 300.0), TrackDamage.BIG_AP, 0.0);
  WheelVec w = new WheelVec(p.debris.x(), p.debris.y(), p.debris.z());
  // 世界 → 船坞：方块底面（BY）起的高 px、离排尾格挂点的前后 px（车头格诱导轮）
  WheelVec rear = p.anchors[NC - 1];
  WheelVec o = b.toWorld(new WheelVec(rear.x, TrackSimProbe.BY, rear.z)), up = b.rot().apply(new WheelVec(0, 1, 0)), back = b.rot().apply(new WheelVec(0, 0, 1));
  WheelVec d = w.sub(o);
  return new double[]{d.dot(up) * 16.0, d.dot(back) * 16.0};
 }

 static double[] unwindRun(int px) {
  TrackSimProbe p = car(H, 30000, px, TrackSimProbe.flat(), 0.0);
  p.run(2.0); p.measure = true;
  TrackUnwind u = p.breakRow(1, Double.NaN);
  p.run(0.5);
  p.towSpeed = 1.0; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
  int guard = 0;
  while (u.state() != TrackUnwind.DONE && guard++ < 60 * 60) p.tick();
  TrackChainLayer c = p.thrown[1];
  double lo = 1e9, hi = -1e9;
  int n = c == null ? 0 : c.count();
  for (int i = 0; i < n; i++) { lo = Math.min(lo, c.y(i) - 63.0); hi = Math.max(hi, c.y(i) - 63.0); }
  return new double[]{u.state() == TrackUnwind.DONE ? 1 : 0, n, p.linkMax[1], p.jointMax[1], p.floatMax[1], p.overMax[1], p.drawPen, lo, hi, finite(p) ? 1 : 0};
 }

 static void coords() {
  double[] e0 = endSpawn(0);
  for (int D : new int[]{50, 200}) {
   double[] ed = endSpawn(D);
   out("endSpawn_" + D, "upPx", ed[0]); out("endSpawn_" + D, "backPx", ed[1]); out("endSpawn_0", "upPx", e0[0]); out("endSpawn_0", "backPx", e0[1]);
   check(Math.abs(ed[0] - e0[0]) < 1e-6 && Math.abs(ed[1] - e0[1]) < 1e-6,
     "坐标一致 D = " + D + " px：打掉的诱导轮出生点在方块系里与 D = 0 同（离方块底 " + f(e0[0]) + " / " + f(ed[0]) + " px，前后 " + f(e0[1]) + " / " + f(ed[1]) + " px）——端轮留在方块上");
  }
  double[] a = unwindRun(0);
  String[] k = {"done", "links", "linkMax", "jointMax", "floatMax", "overMax", "drawPen", "chainLo", "chainHi", "finite"};
  for (int i = 0; i < k.length; i++) out("unwind_0", k[i], a[i]);
  for (int D : new int[]{50}) {
   double[] b = unwindRun(D);
   for (int i = 0; i < k.length; i++) out("unwind_" + D, k[i], b[i]);
   String d = "坐标一致 D = " + D + " px：";
   check(a[0] == 1 && b[0] == 1 && b[9] == 1, d + "断带拖着铺完甩出（" + (int) a[1] + " / " + (int) b[1] + " 块，环带长了块数多）、无 NaN");
   check(b[2] <= 1.05 && b[3] <= 1.2 && b[4] <= 0.02 && b[5] <= 0.1 && b[6] <= 0.03,  // 协调 10-31 放宽：D > 0 斜段长，互插 ≤ 10 cm、销距 ≤ 1.2，待游戏内看
     d + "车上 / 挂着 / 铺下整条链连着、不悬空不互插、画面不穿地（板距 " + f(a[2]) + " / " + f(b[2]) + "、销距 " + f(a[3]) + " / " + f(b[3]) + "、悬空 " + f(a[4]) + " / "
     + f(b[4]) + " m、互插 " + f(a[5]) + " / " + f(b[5]) + " m、穿地 " + f(a[6]) + " / " + f(b[6]) + " m）");
   check(Math.abs(b[7] - a[7]) <= 0.01, d + "甩出的链节躺在地上（最低离地 " + f(a[7]) + " / " + f(b[7]) + " m；最高 " + f(a[8]) + " / " + f(b[8]) + " m）");
  }
 }

 public static void main(String[] args) {
  boolean quick = args.length > 0 && args[0].equals("quick");
  pure();
  bound();
  sweep();
  if (!quick) {
   physics();
   coords();
  }
  System.out.println("DONE " + (total - bad) + "/" + total);
 }
}
'''


def text(p):
    return p.read_text(encoding="utf-8") if p.is_file() else ""


def method(t, head):
    return t.split(head, 1)[1].split("\n\t}", 1)[0] if head in t else ""


def static_checks():
    """源码契约（Minecraft 类数值测不到的那几处）。返回 [(ok, label)]。"""
    out = []
    be, adj, base = text(WHEEL / "TrackBlockEntity.java"), text(WHEEL / "TrackAdjust.java"), text(WHEEL / "WheelBlockEntityBase.java")
    rnd, uv, cc = text(CLIENT / "TrackRenderer.java"), text(CLIENT / "TrackUnwindView.java"), text(CLIENT / "TrackChainClient.java")
    tw, arm, ev = text(WHEEL / "ThrownWheelEntity.java"), text(WHEEL / "TrackArmor.java"), text(WHEEL / "TrackWrenchEvents.java")
    out.append(('if (dropPx != 0) tag.putInt("TrackDropPx", dropPx);' in be and 'dropPx = TrackPose.clampDrop(tag.getInt("TrackDropPx"));' in be
                and be.count('"TrackDropPx"') == 2,
                "存档：新键 TrackDropPx（int）只在非 0 时写（默认档 / 同步包逐字节同）、读时夹、老档没有 = 0"))
    out.append(("return TrackPose.extension(hydroNow, activeDrop());" in method(be, "protected double extensionNow()")
                and "return cellType() == TrackPose.SINGLE ? 0 : gearDrop();" in method(be, "public int activeDrop()"),
                "物理：extensionNow = 液气 + 负重轮下移（单独一格只有主动轮，不下移）"))
    sb = method(base, "public void tick()") + base
    out.append(("WheelVec sa = sd == 0.0 ? anchor : anchor.addScaled(down, sd);" in base and "kind.travel + extensionNow() - sd" in base
                and "return TrackPose.dropM(activeDrop());" in method(be, "protected double sampleDrop()"),
                "地形探针：窗口跟着下移了的轮心系（挂点沿船体下挪、深度扣掉同样多），不把车体与负重轮之间的树冠 / 悬空方块当地面；默认 0 = 原式"))
    sh, sc = method(be, "public double[] shoe()"), method(be, "public double[] shoeCaps()")
    out.append(("TrackPose.shoe(kind, type, endDy, endDz, gearDrop(), big)" in sh and "TrackDamage.bareShoe(kind, type, ld, endDz)" in sh
                and "TrackSlackEnd.shoe(kind, type, ld, endDz)" in sh and "TrackPose.shoeCaps(kind, type, endDy, endDz, skirt, gearDrop(), big)" in sc
                and "TrackDamage.bareShoeCaps(kind, type, endDy, endDz, skirt, gearDrop())" in sc,
                "接地外形：端轮按环带系 dy（留在方块上），上限按扳手 dy（挡泥板在方块上）"))
    sr = method(adj, "public static void setRowDrop(Level level, BlockPos pos, int px)")
    out.append(("isLiveMinecraftLevel(level)" in sr and "TrackPose.clampDrop(px)" in sr and "for (BlockPos p : row(level, pos))" in sr and "t.setDrop(v)" in sr,
                "接口：TrackAdjust.setRowDrop(Level, BlockPos, int) 真实世界才改、夹值、整排每格 setDrop"))
    ap = method(adj, "public static boolean apply(Level level, BlockPos pos, Direction face, Player player)")
    sd = method(be, "public boolean setDrop(int px)")
    out.append(("if (type == TrackPose.MID && face == Direction.DOWN) {" in ap and "stepRowDrop(level, pos, be, sneak ? -1 : 1, player);" in ap
                and ap.index("face == Direction.DOWN) {") < ap.index("radaraddon.track.end_only") and "if (face == Direction.UP) dy += step;" in ap
                and "else if (face == Direction.DOWN) dy -= step;" in ap,
                "扳手：中间格底面左键 = 整排负重轮下移 1 px、潜行上移；端格底面仍是端轮 dy − 1、顶面切平衡肘不变"))
    srd = method(adj, "private static void stepRowDrop(")
    out.append(('"radaraddon.track.drop_limit"' in srd and '"radaraddon.track.drop"' in srd and "want != v" in srd and "setRowDrop(level, pos, v);" in srd,
                "扳手：动作栏回显下移 px / 格，到头（0 / 512）提示"))
    out.append(("event.setCanceled(true);" in method(ev, "public static void onLeftClick(") and "TrackAdjust.apply(level, pos, face == null" in ev
                and "event.setNewSpeed(0.0F);" in ev, "扳手左键任何面都不挖履带格（原有拦截，底面同）、按住重复同端轮微调"))
    out.append(("setChanged();" in sd and "sendData();" in sd and "VsPhysics.wakeById(ship)" in sd and "public int dropPx()" in be,
                "接口：setDrop 存盘 + 同步 + 唤醒车（同 setBogie）；getter dropPx()"))
    out.append(("if (!dropKnown) inheritDrop();" in be and "t.dropKnown" in method(be, "private void inheritDrop()"),
                "整排同值：新放的格第一次服务端 tick 照同排已定的相邻格抄下移（同 inheritBogie）"))
    uf, ea, bf, bh = (method(be, h) for h in ("public double[] unwindFrame(boolean render)", "private Vec3 endArcPoint(Vec3 at)",
                                             "private double breakFraction(TrackLoop lp, int n)", "private boolean beltPlateHit(Vec3 at, double dmg)"))
    out.append(("new Vec3(a.x, gearBaseY(), a.z)" in uf and "(hint.y - gearBaseY()) * 16.0" in bf and "y0 = l.gearBaseY()" in bh
                and "oy = worldPosition.getY()" in ea and "double[] c = endHubPx();" in ea,
                "环带系 ↔ 船坞：断带排架 / 断口提示 / 打哪块板按 gearBaseY；端轮弧断口按方块系（endHubPx 留在方块上）"))
    ul = method(be, "public TrackLoop unwindLoop(@Nullable TrackUnwind u, boolean client, float partial)")
    out.append(("TrackPose.endLift(kind, dyF, us[0], skirtF)" in ul and "return TrackLoop.of(kind, us, lyF, dzF, lyR, endDz, liftF, liftR, lost, loopOpts(n > 1 ? rowCell(0) : this));" in ul
                and "u.row(us, lost, lyF, dzF, lyR, endDz, liftF, liftR," in ul,
                "环带（服务端 / 断带）：端轮 dy 按 loopDy、随减震上下按扳手 dy（挡泥板截）"))
    cs, tt = method(be, "public WheelVec contactShip()"), method(be, "private void throwTrack(@Nullable TrackUnwind u)")
    tick_contact = method(be, "public void contactShip(org.joml.Vector3d dest)")
    out.append(("contactY(a)" in cs and "contactY(a)" in tick_contact
                and "- hydroShown - TrackPose.dropM(activeDrop())" in method(be, "private double contactY(WheelVec a)")
                and "- TrackPose.dropM(front.activeDrop()), a.z)" in tt,
                "印 / 扬尘接地点 contactShip、诱导轮坏直链甩出起点都减下移"))
    rb = method(be, "public AABB getRenderBoundingBox()")
    out.append(("if (activeDrop() > 0) box = box.expandTowards(0, -TrackPose.dropM(activeDrop()), 0);" in rb, "剔除框：往下多扩下移量"))
    pr, ll = method(rnd, "public void preRender("), method(rnd, "private int layoutLoop(")
    out.append(("be.renderHydro(partialTick), be.activeDrop(), be.bigCode());" in pr and "poseStack.translate" not in pr
                and "TrackLoop.of(kind, us, lyF, dzF, lyR, dzR, liftF, liftR, lost, goneF, goneR, opts)" in ll
                and "restY = drop == 0 ? TrackPose.bottomY(kind) : TrackPose.bottomY(kind) + drop;" in ll
                and "c.setLostRestPx(drop == 0 ? rest : rest - drop);" in ll,
                "画面：负重轮那一组按 TrackPose(drop) 下移、端轮那一组不动；环带在环带系求、板往下 D 画回方块系；打坏负重轮搭履带的高换回方块系"))
    out.append(("TrackPose.loopDy(dyF, drop), dzF, TrackPose.loopDy(dyR, drop), dzR, liftF, liftR, fender, drop," in cc,
                "上段松紧（TrackChain）：环带系 dy、挡泥板上限高出 D"))
    out.append(("double loopY = drop == 0 ? restY : restY + drop;" in uv and "posY[j] = (float) (ys[j] - loopY);" in uv
                and "new Vec3(bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5)" in uv,
                "断带画面：车上的板从环带系往下 D、铺下的板按方块系"))
    out.append(("new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5)" in tw and "cell.endHubPx()" in tw,
                "端轮打飞出生点：方块系轮心（endHubPx，留在方块上）"))
    out.append(("TrackDamage.part(t.kind(), t.cellType(), t.endDy(), t.endDz(), t.activeDrop(), sPx, yPx, t.bigCode())" in arm,
                "命中部位：负重轮圆按下移、端轮仍在方块里"))
    for lang in ("zh_cn", "en_us"):
        d = json.loads(text(LANG / f"{lang}.json"))
        out.append(("radaraddon.track.drop" in d and "radaraddon.track.drop_limit" in d and "%1$s" in d["radaraddon.track.drop"]
                    and "%2$s" in d["radaraddon.track.drop"] and "%4$s" in d["radaraddon.track.drop_limit"],
                    f"语言键 {lang}：radaraddon.track.drop / drop_limit"))
    hb = text(HERE / "test_track_sim.py")
    out.append(("TrackPose.extension(hydro == null ? 0.0 : hydro[i], trackDropPx)" in hb and "TrackPose.gearBase(BY, trackDropPx)" in hb
                and "TrackPose.shoe(kind, cellType(i), pr[0], pr[1], trackDropPx)" in hb,
                "台架：TrackSimProbe 同 TrackBlockEntity 走 extension / gearBase / loopDy（默认 0 px 逐位同）"))
    return out


_MODEL = {}


def drop_items(G, kind, comps, off, right, hydro, bogie, drop):
    """animcheck.row_items 的负重轮下移版（TrackPose.of(drop) / TrackBones / TrackRenderer 同式）：负重轮那一组（负重轮 / 摆臂 / 端头 / 支柱 /
    平衡肘）posY − D，端轮那一组不动；端格画不画负重轮按 loopDy；环带在环带系（端轮 dy + D）求、板 posY − D。返回 (静态盒, 行走机构盒)。"""
    if kind not in _MODEL:
        mdl = G.build(kind)
        by_bone = {}
        for c in mdl.cubes:
            by_bone.setdefault(c["bone"], []).append(c)
        _MODEL[kind] = (mdl, by_bone)
    mdl, by_bone = _MODEL[kind]
    n = len(comps)
    mz = 1.0 if right else -1.0
    skirt = (off[0] if n > 1 else 0) <= G.fender_dy_max(kind)
    statics, gear = [], []
    d = float(drop) if n > 1 else 0.0
    for i in range(n):
        front, back = i > 0, i < n - 1
        ctype = G.cell_type(front, back)
        o = off if ctype in (G.FRONT_END, G.REAR_END) else (0, 0)
        p = dict(G.pose(kind, comps[i], 0.0, right, front, back, o, skirt, hydro))
        if ctype in (G.FRONT_END, G.REAR_END):
            road = G.end_road(kind, ctype == G.FRONT_END, o[0] + int(d), o[1])
            for b in ("road", "road_arm", "road_tbar"):
                v = list(p[b])
                v[3] = road
                p[b] = tuple(v)
            v = list(p["road_strut"])
            v[3] = v[3] and road
            p["road_strut"] = tuple(v)
        mate = G.bogie_mate(i, n) if bogie else -1
        if mate >= 0:
            p["road_arm"] = p["road_arm"][:3] + (False,) + p["road_arm"][4:]
            p["road_tbar"] = p["road_tbar"][:3] + (False,)
            p["road_strut"] = p["road_strut"][:3] + (False,) + p["road_strut"][4:]
            if mate > i:
                p.update(G.bogie_pose(kind, G.lift_px(kind, comps[i], hydro), G.lift_px(kind, comps[mate], hydro), hydro, hydro, right))
        for b in ("road", "road_arm", "road_tbar", "road_strut") + G.BOGIE_BONES:
            if b in p and d:
                v = list(p[b])
                v[0] -= d
                p[b] = tuple(v)
        shift = (0.0, 0.0, mz * -16.0 * (n - 1 - i))
        sb = G.static_boxes(kind, G.variant_of(ctype, skirt), not right)
        frames = G.bone_frames(mdl, p)
        for ob, c in zip(G.obbs(sb, frames, shift), sb):
            statics.append((ob, c, f"c{i}"))
        for bone in ("road", "idler", "sprocket", "road_arm", "road_tbar", "idler_arm", "idler_tbar", "idler_boom") + G.STRUT_BONES + G.BOGIE_BONES:
            if bone not in p or not p[bone][3]:
                continue
            cubes = by_bone[bone]
            for ob, c in zip(G.obbs(cubes, frames, shift), cubes):
                gear.append((ob, c, f"c{i}{bone}"))
    us = [G.lift_px(kind, c, hydro) for c in comps]
    lifts = (G.end_lift(kind, off[0], us[0], skirt), G.end_lift(kind, off[0], us[-1], skirt)) if n > 1 else None
    ly = (off[0] + int(d), off[1])
    links = G.loop_links(kind, us, ly, ly, 0.0, lifts=lifts)
    cubes = by_bone["link"]
    for k, lk in enumerate(links):
        frames = G.bone_frames(mdl, {"link": G.link_pose(kind, (lk[0] - d, lk[1], lk[2]), right)})
        for ob, c in zip(G.obbs(cubes, frames), cubes):
            gear.append((ob, c, f"L{k}"))
    return statics, gear


def art_checks(drops=(0, 1, 4, 16, 50, 200, 512)):
    """负重轮下移 D 后行走机构（含履带板）与方块模型本体不相交；预览滑条；常量与 Java 同。返回 [(ok, label)]。"""
    sys.path.insert(0, str(ART))
    import geometry as G  # noqa: E402
    import animcheck as A  # noqa: E402
    out = []
    pose = text(WHEEL / "TrackPose.java")
    m = re.search(r"public static final int DROP_MIN = (-?\d+), DROP_MAX = (\d+);", pose)
    out.append((m is not None and int(m.group(1)) == G.DROP_MIN and int(m.group(2)) == G.DROP_MAX,
                f"常量：geometry.DROP_MIN / DROP_MAX = TrackPose（{G.DROP_MIN} / {G.DROP_MAX}）"))
    tpl, idx = text(ART / "preview/template.html"), text(ART / "preview/index.html")
    out.append(('id="drop"' in tpl and "dr.max = C.DROP_MAX" in tpl and '"DROP_MAX"' in text(ART / "build.py")
                and '"DROP_MAX":' + str(G.DROP_MAX) in idx.replace(" ", "") and "endRoad(kind, type === FRONT_END, big ? dy : dy + dl, dz, big)" in tpl
                and "const lyF = big[0] ? fo[0] : fo[0] + dAll, lyR = big[1] ? ro[0] : ro[0] + dAll;" in tpl and "[lyF, fo[1]], [lyR, ro[1]]" in tpl,
                "预览：负重轮下移滑条（0..DROP_MAX；负重轮那一组下移、端轮不动、环带在环带系求）"))
    worst, where, cases, worst0 = 0.0, "", 0, 0.0
    for kind in G.KINDS:
        offs = A.offsets(kind)
        for n in (2, 3, 4):
            for bogie in ((False, True) if n == 4 else (False,)):
                for off in offs:
                    for cname, comps in A.comp_patterns(kind, n, 11)[:4]:
                        for hydro in ((0.0, G.hydro_max(kind)) if cname in ("static", "bump") else (0.0,)):
                            for right in ((True, False) if cname == "static" else (True,)):
                                for drop in drops:
                                    statics, gear = drop_items(G, kind, comps, off, right, hydro, bogie, drop)
                                    cases += 1
                                    for og, cg, tg in gear:
                                        for os_, cs, ts in statics:
                                            if abs(og[1][1] - os_[1][1]) > sum(og[3]) + sum(os_[3]) or abs(og[1][2] - os_[1][2]) > sum(og[3]) + sum(os_[3]):
                                                continue
                                            if frozenset((cg["part"], cs["part"])) in G.ALLOWED:   # 同 animcheck：轮轴进壳 / 支柱进安装板等本来就插着的
                                                continue
                                            dpt = A.sat_depth(og, os_)
                                            if drop == 0:
                                                worst0 = max(worst0, dpt)
                                            elif dpt > worst:
                                                worst, where = dpt, f"{kind} n={n} off={off} {cname} h={hydro:.2f} {'R' if right else 'L'} bogie={bogie} D={drop} {tg}×{ts}"
    out.append((worst0 <= A.TOL and worst <= A.TOL, f"美术：负重轮下移 D ∈ {list(drops[1:])} px 时行走机构 / 履带板与方块模型本体不相交（{cases} 组：2–4 格 × 端轮偏移 × 减震 × "
                f"液气 × 左右 × 平衡肘；animcheck 的允许对照除外；最深 {worst:.3f} px，D = 0 对照 {worst0:.3f} px{(' @ ' + where) if worst > A.TOL else ''}）"))
    return out


def run(jdk=None, quick=False):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        return [(False, "javac available")], []
    java = str(Path(javac).with_name("java" + suffix))
    files = [WHEEL / f"{n}.java" for n in T.PURE] + [WHEEL / "TrackBones.java"]
    with tempfile.TemporaryDirectory(prefix="radar-track-drop-") as folder:
        (Path(folder) / "TrackSimProbe.java").write_text(T.SOURCE, encoding="utf-8")
        (Path(folder) / "TrackDropProbe.java").write_text(PROBE, encoding="utf-8")
        cp = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", folder, *map(str, dict.fromkeys(files)), str(Path(folder) / "TrackSimProbe.java"),
                             str(Path(folder) / "TrackDropProbe.java")], capture_output=True, text=True)
        if cp.returncode != 0:
            return [(False, "TrackDropProbe 编译失败：\n" + (cp.stdout + cp.stderr)[-3000:])], []
        rr = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackDropProbe"] + (["quick"] if quick else []),
                            capture_output=True, text=True, encoding="utf-8")
    results, metrics = [], []
    for line in rr.stdout.splitlines():
        if line.startswith("C OK "):
            results.append((True, line[5:]))
        elif line.startswith("C FAIL "):
            results.append((False, line[7:]))
        elif line.startswith("M "):
            metrics.append(line[2:])
    if rr.returncode != 0 or "DONE" not in rr.stdout:
        results.append((False, "TrackDropProbe 没跑完：\n" + (rr.stdout + rr.stderr)[-3000:]))
    return results, metrics


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--quick", action="store_true", help="只跑纯函数 / 界 / 环带扫描 / 源码 / 美术（开发用）")
    args = ap.parse_args()
    results, metrics = run(args.jdk or os.environ.get("JAVA_HOME"), args.quick)
    results += static_checks()
    results += art_checks()
    for ok, label in results:
        print(("OK   " if ok else "FAIL ") + label)
    if args.verbose:
        for m in metrics:
            print("M " + m)
    fails = [label for ok, label in results if not ok]
    print(f"track drop: {len(results) - len(fails)}/{len(results)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
