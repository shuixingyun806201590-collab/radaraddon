"""TR-1 履带离线物理仿真（无 Minecraft / 无 VS）。

编译生产代码 `vehicle/wheel/*` 的纯 Java 类（含 CarTireMount / TrackPose / WheelVehicleSolver）+ 本文件内的 6 自由度刚体台架
（同 test_car_tire_sim）：
- 车身 = 方块网格：左右两侧各一排履带格（车头 −Z，同侧同朝向连成一条），每格一个接地点，挂点由 CarTireMount.anchor 给出；
- 驱动只来自 Create 转速：同一侧整排共用一根轴的转速（方块实体沿排传播，比 1），按 CarTireMount.driveSign 折成目标地速（直驱，
  主动轮半径）；两侧转速不同 = 转弯（不转向）；刹车来自内侧面红石（TR-6 E 起顶面给液气）；
- 轻 / 重 × 两种车重：静置、起步到 RPM 目标速 + 满刹（TR-2：抱死滑行）、倒车、直线跑偏、两侧转速差转弯、原地转向、过坎、1 格台阶、楼梯坡、
  驻坡、跌落、停车抖动；TR-2 演示（车体按方块碰地）：1.5 格墙 / 1.5 格深宽沟 × 默认与马克菱形（端轮抬高的越障高度）、跨 1.5 格宽深沟；
  外加 Create 方向一致性（4 朝向 × 左右：画面主动轮角速度 = 传动杆角速度；整圈环带下段相对车身向后）与应力。
- TR-5 B 上段松紧（客户端 TrackChain，同步 / 插值按游戏同式模拟）：静置 / 猛拉 / 满刹 / 倒车的下垂，0 / 4 / 8 m/s 的抖动，
  过坎 / 上台阶 / 极端姿态扫描里上段刚体板不进轮子、不顶挡泥板、链条不断开；合成输入的目标 / 过冲 / 抖幅 / 帧率无关。
- TR-6 F 平衡肘（生产 TrackBogie）：静置载荷差 / 不晃；1 格台阶（停着起步 + 3 m/s 冲，各 8 个落点合计）与过坎，和同一辆车扭杆独立比
  峰值 g / 离地次数 / 组内一轮被顶起时另一轮离地的比例，摆角在限位内两轮载荷差。台阶峰值 g 按 H R3 口径：负重轮过台阶段（车头端轮过棱 →
  车尾端轮到棱）不劣于扭杆，全程（含端轮撞台阶）≤ 扭杆 × 1.03；--verbose 逐次打出窗口和两处峰值落在哪，F R1 起另打窗口内中间格
  外形顶到上限（硬接触）的次数 / 最大力和离上限 < 2 cm 的格·步（midHard / midNear，只留数据）。
- TR-6 H 端轮被打飞（R1：生产 TrackWheelKick 按弹的动量打飞 + 同一发断履带，断口在那只端轮的弧上，走 TR-5 断带链条）：右侧诱导轮 / 主动轮，
  平地 / 过坎 / 上台阶后倒拖 / 倒车过坎，画面履带 drawPen 照总门、断带链条还按环带摆的板不绕被删的轮子（goneWrap）；掉下来的轮子本身的物理在
  test_track_wheel_debris.py。
- TR-6 H R1 ③ 每块履带板记耐久、跟着履带转（生产 TrackPlates）：命中 → 板号 / 离销分伤、渲染器摆板 = 记耐久的板、走 N 块后的位置、跨圈、老档折算、
  修一格、存盘读回、客户端相位跟随；机炮打几发断（散布 0 / 0.1 / 0.25 / 0.5 m、开着车、侧裙）；开着车打同一块两次，断在那块此刻的位置。

Run: python tools/ai/test_track_sim.py [--jdk <JDK directory>] [--verbose] [--dump <replays.json>]
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class TrackSimProbe {
 interface Terrain { double h(double x, double z); }

 static final double DT = 1.0 / 60.0;
 static final double BY = 64.0;  // 履带格那一行方块的 y（船坞坐标）

 final WheelKind kind;
 final double R, TRAVEL;
 final int W, N;  // 车宽（格，含两侧履带）、每侧格数
 double mass, ix, iy, iz;
 WheelVec pos, vel = WheelVec.ZERO, omega = WheelVec.ZERO;
 double qx = 0, qy = 0, qz = 0, qw = 1;
 WheelVec comShip;
 WheelSpec[] specs;
 WheelVec[] anchors;
 boolean[] rightSide;
 WheelVec[] hullPts;
 WheelVehicleSolver solver = new WheelVehicleSolver();
 Terrain terrain;
 long step = 0;
 double rpmL = 0, rpmR = 0, accel = 0, brake = 0;  // 两侧各一根轴
 WheelStepResult last;
 double[] spin;
 /** TR-2：两端端轮抬高给的越障高度（格；前进看车头格诱导轮、倒车看车尾格主动轮，同 TrackBlockEntity.stepAssistMax）。 */
 double climbF = WheelTuning.STEP_ASSIST_MAX, climbR = WheelTuning.STEP_ASSIST_MAX;
 /** TR-2：车体碰地按方块（墙面水平推开，原来一律竖直顶起）；越障 / 过沟演示用，原有场景不变。 */
 boolean boxHull = false;
 int lockSteps = 0, slideSteps = 0;
 /** TR-3 对照：不挂接地外形（一格一个格中心小圆，改前的接地）。 */
 static boolean noShoe = false;
 /** TR-4 对照：只采中线（改前，不按履带宽度采两侧）。 */
 static boolean noWide = false;
 /** TR-5 对照：接地外形不带画面上限（改前：物理端轮 / 负重轮跟着轮心一直往上，画面到上限就停 → 画出来的履带陷进去）。 */
 static boolean noCaps = false;
 /** 方块车体罚函数的静压深度 m、阻尼（× 临界的一半）（TR-5 起 3 mm / 1.5；改前对照场景用原来的 1 cm / 2）。 */
 double hullSag = 0.003, hullDamp = 1.5;
 /** 第 i 格的种类（每侧 z 0 = 车头格）。 */
 int cellType(int i) { int k = i % N; return N == 1 ? TrackPose.SINGLE : k == 0 ? TrackPose.FRONT_END : k == N - 1 ? TrackPose.REAR_END : TrackPose.MID; }
 /** TR-3 画面履带穿进地形多深（m）：按画面减震（TrackPose.susp 夹住）放轮心，沿本格接地外形（TrackPose.shoe，同画面环带的圆）逐个插值圆查 5 点。 */
 double beltPen() { return beltPen(0.0, false); }
 /** TR-4 履带宽度：中线和左右两边（离中线 ±sideHalf，沿车身"右"）三条线上最深的穿模；all = 没接地的格也算（按下垂位）。 */
 double beltPenWide() { return beltPenWide(false); }
 double beltPenWide(boolean all) { double h = TrackPose.sideHalf(kind); return Math.max(beltPen(0.0, all), Math.max(beltPen(-h, all), beltPen(h, all))); }
 double beltPen(double lateral, boolean all) {
  WheelBodyState b = state(); double worst = 0;
  WheelVec up = b.rot().apply(new WheelVec(0, 1, 0)), f = b.rot().apply(new WheelVec(0, 0, -1)), rt = b.rot().apply(new WheelVec(1, 0, 0));
  int[] pr = TrackPose.presets(kind)[shape];
  for (int i = 0; i < 2 * N; i++) {
   if (last == null || !all && !onAt(last, i)) continue;
   double comp = kind.sag * TRAVEL + TrackPose.susp(kind, last.compression()[i]) / 16.0;
   WheelVec hub = b.toWorld(anchors[i]).addScaled(up, -(TRAVEL - comp + (hydro == null ? 0.0 : TrackPose.clampHydro(kind, hydro[i]))) - TrackPose.dropM(trackDropPx)).addScaled(rt, lateral);
   double[] sh = goneAt(i) ? TrackSlackEnd.shoe(kind, cellType(i), TrackPose.loopDy(pr[0], trackDropPx), pr[1]) : TrackPose.shoe(kind, cellType(i), pr[0], pr[1], trackDropPx);
   if (sh == null) sh = new double[]{0, 0, R};
   int k = sh.length / 3;
   for (int a = 0; a < k; a++) {
    int c = Math.min(k - 1, a + 1);
    for (int q = 0; q <= 8; q++) {
     double u = q / 8.0, ss = sh[3 * a] + (sh[3 * c] - sh[3 * a]) * u, yy = sh[3 * a + 1] + (sh[3 * c + 1] - sh[3 * a + 1]) * u;
     double rr = sh[3 * a + 2] + (sh[3 * c + 2] - sh[3 * a + 2]) * u;
     WheelVec ctr = hub.addScaled(f, ss).addScaled(up, yy);
     for (int e = -2; e <= 2; e++) {
      double dx = rr * e / 3.0, dy = Math.sqrt(rr * rr - dx * dx);
      WheelVec p = ctr.addScaled(f, dx).addScaled(up, -dy);
      worst = Math.max(worst, terrain.h(p.x, p.z) - p.y);
     }
    }
   }
  }
  return worst;
 }
 /** 回放用：预设外形序号（0 默认 / 1 前伸 / 2 马克，TrackPose.presets）与地形参数。 */
 int shape = 0;
 double terrainParam = 0, terrainX0 = Double.NaN;

 /** 两端端轮都设成第 i 个预设：越障高度按 TrackPose.climbBlocks。 */
 void preset(int i) {
  shape = i;
  int[] p = TrackPose.presets(kind)[i];
  climbF = TrackPose.climbBlocks(kind, true, p[0]);
  climbR = TrackPose.climbBlocks(kind, false, p[0]);
 }
 List<double[]> rec = null;
 int recEvery = 3;
 /** TR-5 演示：每个录下的帧带上画面履带板（prec != null 才录）：每侧最近一次摆出来的环带板（行坐标 y z rotX px）与铺下 / 甩掉的板（世界 x y z headX headZ pitch）。 */
 List<String> prec = null;
 double[][] demoRow = new double[2][];
 /** 每侧铺下 / 甩掉的板：链条层（回放最后整份写出来）与这一帧铺了几块（层里的板只往后加、定住不动）。 */
 TrackChainLayer[] demoLayer = new TrackChainLayer[2];
 int[] demoLaidN = new int[2];
 /** 环带上的板 [y z rotX]×n（顺序固定 = 链上第几块，前后帧逐块插值）；已经铺下 / 挂在车和地之间的那块记 rotX = 99（不在环带上画）。 */
 static double[] packRow(double[] ys, double[] zs, double[] rots, int[] sl, int n) {
  double[] o = new double[3 * n];
  for (int k = 0; k < n; k++) {
   boolean laid = sl != null && sl[k] != TrackUnwind.ON_LOOP;
   o[3 * k] = laid ? 0 : ys[k]; o[3 * k + 1] = laid ? 0 : zs[k]; o[3 * k + 2] = laid ? 99 : rots[k];
  }
  return o;
 }
 /**
  * 这一帧世界坐标的板 [链上序号 j, x y z headX headZ pitch]×m：铺下 / 甩掉的板只在第一次出现与被车拖动时写（预览按帧往后沿用），
  * 拿掉的（拉开折回）写一次 pitch = 99；换了一层（铺完换成甩出的那条）先写 j = −2（预览清空再沿用）；挂在车和地之间的
  * （TrackUnwind.SPAN）每帧都写、序号记 −1。
  */
 double[][] demoW = new double[2][];
 double[][][] demoLast = new double[2][][];
 void demoLaid(int s, TrackChainLayer L) { demoLaid(s, L, null, null); }
 void demoLaid(int s, TrackChainLayer L, int[] sl, double[] wd) {
  boolean reset = L != demoLayer[s];
  demoLayer[s] = L;
  demoLaidN[s] = L == null ? 0 : L.count();
  if (L == null) { demoW[s] = null; demoLast[s] = null; return; }
  List<Double> o = new ArrayList<>();
  if (reset) { demoLast[s] = null; o.add(-2.0); for (int q = 0; q < 6; q++) o.add(0.0); }
  if (demoLast[s] != null) {
   boolean[] here = new boolean[demoLast[s].length];
   for (int i = 0; i < L.count(); i++) if (L.tag(i) >= 0 && L.tag(i) < here.length) here[L.tag(i)] = true;
   for (int j = 0; j < here.length; j++) {
    if (here[j] || demoLast[s][j] == null) continue;
    demoLast[s][j] = null;
    o.add((double) j); for (int q = 0; q < 5; q++) o.add(0.0); o.add(99.0);
   }
  }
  for (int i = 0; i < L.count(); i++) {
   int j = L.tag(i);
   if (demoLast[s] == null || demoLast[s].length <= j) demoLast[s] = java.util.Arrays.copyOf(demoLast[s] == null ? new double[0][] : demoLast[s], j + 64);
   double[] pose = {L.x(i), L.y(i), L.z(i), L.headX(i), L.headZ(i), L.pitch(i)}, was = demoLast[s][j];
   boolean same = was != null;
   for (int q = 0; same && q < 6; q++) same = Math.abs(was[q] - pose[q]) < 1e-3;
   if (same) continue;
   demoLast[s][j] = pose;
   o.add((double) j); for (double v : pose) o.add(v);
  }
  if (sl != null) for (int j = 0; j < sl.length; j++) {
   if (sl[j] != TrackUnwind.SPAN) continue;
   o.add(-1.0); for (int q = 0; q < 6; q++) o.add(wd[6 * j + q]);
  }
  double[] w = new double[o.size()];
  for (int q = 0; q < w.length; q++) w[q] = o.get(q);
  demoW[s] = w;
 }
 static double[] packLaid(TrackChainLayer L) {
  if (L == null) return new double[0];
  double[] o = new double[6 * L.count()];
  for (int i = 0; i < L.count(); i++) {
   o[6 * i] = L.x(i); o[6 * i + 1] = L.y(i); o[6 * i + 2] = L.z(i); o[6 * i + 3] = L.headX(i); o[6 * i + 4] = L.headZ(i); o[6 * i + 5] = L.pitch(i);
  }
  return o;
 }
 /** null → JSON null（这一侧完好：预览按 loopLinks 自己算，同式）。 */
 static void packOut(StringBuilder sb, double[] v) {
  if (v == null) { sb.append("null"); return; }
  sb.append('[');
  for (int i = 0; i < v.length; i++) sb.append(i > 0 ? "," : "").append(String.format(java.util.Locale.ROOT, "%.3f", v[i]));
  sb.append(']');
 }
 String demoFrame() {
  StringBuilder sb = new StringBuilder("[");
  for (int s = 0; s < 2; s++) { packOut(sb, demoRow[s]); sb.append(','); }
  sb.append(demoLaidN[0]).append(',').append(demoLaidN[1]);
  for (int s = 0; s < 2; s++) { sb.append(','); packOut(sb, demoW[s]); }
  return sb.append(']').toString();
 }

 double maxPen = 0, peakAccelG = 0, maxUpVel = 0, maxRollDeg = 0, maxPitchDeg = 0, maxLatG = 0;
 double airtime = 0, maxAirtime = 0, satSteps = 0, wheelSteps = 0;
 int liftoffs = 0, midLiftoffs = 0;
 /**
  * GV-9 主线程卡顿：车轮方块实体只在"服务器刻"刷新（物理 60 Hz 照跑）。lagPeriod = 两个服务器刻之间的物理步数（3 = 20 TPS），
  * 每 lagEvery 刻多卡 lagStall 步；frozen = 这一格从此不再刷新（方块断开）。默认 = 原来的每 3 步刷新一次。
  */
 int lagPeriod = 3, lagStall = 0, lagEvery = 0, lagSince = 0, lagTicks = 0, frozen = -1;
 boolean serverTick() {
  lagSince += 3;
  int gap = lagPeriod + (lagEvery > 0 && lagTicks % lagEvery == lagEvery - 1 ? lagStall : 0);
  if (lagSince < gap) return false;
  lagSince = 0;
  lagTicks++;
  return true;
 }
 boolean[] wasOn;
 boolean measure = false;
 /**
  * TR-6 F R2 每次重采条带（20 Hz）时，同一世界点（各格挂点前后 ±0.75 m 五点）新旧两条中线剖面的高度差最大值 m：地形不动时剖面不该
  * 随采样格变（改前过 1 格台阶 0.1–0.15 m）。车头方向变了（转弯）不比；离竖直边 3 mm 内取旁边 ±3 mm 里差得最少的（二分误差）。
  */
 double groundShift = 0;
 WheelGround[] lastLine;

 /** 左侧履带在 x = 0、右侧在 x = W − 1，各 N 格（z 0..N−1，车头 −Z）。 */
 TrackSimProbe(WheelKind kind, double mass, int width, int cells, Terrain terrain, double drop) {
  this.kind = kind; R = kind.radius; TRAVEL = kind.travel; W = width; N = cells;
  this.mass = mass; this.terrain = terrain;
  double w = width, h = 1.6, l = cells;
  ix = mass / 12 * (h * h + l * l); iy = mass / 12 * (w * w + l * l); iz = mass / 12 * (w * w + h * h);
  comShip = new WheelVec(width / 2.0, BY + 0.9, cells / 2.0);
  WheelVec left = new WheelVec(-1, 0, 0), right = new WheelVec(1, 0, 0);
  anchors = new WheelVec[2 * N];
  rightSide = new boolean[2 * N];
  for (int k = 0; k < N; k++) {
   anchors[k] = CarTireMount.anchor(0, (int) BY, k, left, kind);
   anchors[N + k] = CarTireMount.anchor(width - 1, (int) BY, k, right, kind);
   rightSide[N + k] = true;
  }
  List<WheelVec> pts = new ArrayList<>();
  for (int i = 0; i <= width; i++) for (int k = 0; k <= cells; k++) pts.add(new WheelVec(i, BY, k));
  hullPts = pts.toArray(new WheelVec[0]);
  // 静载接地点离地 = drop：静载轮心船坞 y = BY + HUB/16（方块底上 2 px），接地点再下 R
  double hub = kind.anchorY - CarTireMount.staticHubDrop(kind);
  pos = new WheelVec(0, 63.0 + drop + R - hub - BY + comShip.y, 0);
  specs = new WheelSpec[2 * N];
  wasOn = new boolean[2 * N];
  spin = new double[2 * N];
  refresh();
 }

 WheelFrame rot() { return WheelFrame.fromQuaternion(qx, qy, qz, qw); }
 // VW-4：同游戏里 VsWheelInducer 读 VS 转动惯量，求解器按接地点有效质量算
 WheelBodyState state() { return new WheelBodyState(pos, comShip, rot(), vel, omega, mass, new double[]{1 / ix, 0, 0, 0, 1 / iy, 0, 0, 0, 1 / iz}); }
 long nanos() { return Math.round(step * DT * 1e9); }

 /** 方块实体同式：转速 × driveSign（转轴 +X、车头 −Z）→ 目标地速；两侧同一个符号（同一根横轴两端同转速 = 直行）。 */
 double driveSpeed(double rpm) {
  double sign = CarTireMount.driveSign(new WheelVec(1, 0, 0), new WheelVec(0, 0, -1));
  return WheelTuning.driveSpeed(kind, rpm * sign);
 }

 /** TR-3 液气悬挂：每格升高 m（同 TrackBlockEntity.extensionNow：交给物理当支柱伸出量）。 */
 double[] hydro;
 /**
  * TU-1 A 整排下沉 px（两侧整车同值；同 TrackBlockEntity：支柱伸出量 = TrackPose.extension(液气, 下沉)，排架 / 画面板 / 轮心按
  * TrackPose.gearBase 往下平移）。默认 0 = 原来逐位相同（test_track_drop.py 用）。
  */
 int trackDropPx = 0;
 /** TR-4 每格损伤标志（同 TrackBlockEntity：TrackDamage.flags）；null = 完好。 */
 int[] dmg;
 WheelCommand cmd(int i) {
  return new WheelCommand(brake, 0, 1, driveSpeed(rightSide[i] ? rpmR : rpmL), accel, TrackPose.extension(hydro == null ? 0.0 : hydro[i], trackDropPx), Double.NaN,
    (dmg == null ? 0 : dmg[i]) | bogieFlag(i) | goneLost(i));
 }
 /**
  * TR-6 H 端轮掉了（同 TrackBlockEntity.endGone）：gone[侧 × 2] = 车头诱导轮、gone[侧 × 2 + 1] = 车尾主动轮。环带那头松垂（TrackLoop 缺端轮那一版）、
  * 物理接地外形换成同一个折回圆（TrackSlackEnd.shoe）、越障按原台阶辅助、这格没剩轮子（光负重轮时没有端格负重轮）不接地。
  */
 boolean[] gone = new boolean[4];
 boolean goneAt(int i) { int s = i / N, k = i % N; return N == 1 ? gone[2 * s + 1] : k == 0 ? gone[2 * s] : k == N - 1 && gone[2 * s + 1]; }
 int goneLost(int i) {
  if (!goneAt(i)) return 0;
  int[] pr = TrackPose.presets(kind)[shape];
  boolean bare = dmg != null && (dmg[i] & WheelCommand.TRACK_BARE) != 0;
  return TrackSlackEnd.wheelless(kind, cellType(i), TrackPose.loopDy(pr[0], trackDropPx), pr[1], bare) ? WheelCommand.TRACK_LOST : 0;
 }
 /** TR-6 H 被删掉的端轮外上那段弧（离轮心 ρ ± 1 px、比轮心高、往排外超过 0.3 ρ）上的画面履带板块数：环带还绕着没了的轮子 → > 0。 */
 int goneWrap = 0;
 /** TR-6 H 演示：掉下来的端轮（生产 WheelDebris，20 Hz 同游戏实体，地面 = 场景地形）与回放每帧 [掉了哪头的掩码, x y z, qw qx qy qz]。 */
 WheelDebris debris;
 List<double[]> wheelRec = null;
 /**
  * TR-6 H R3 掉下来的端轮穿没穿本车（轮子实体不与船碰撞，画面上不许穿）：每 3 tick 用 3 倍密的采样点在船坞系查第 debrisSide 侧——本排其余格
  * （侧裙下沿以上、侧裙外侧面以内；侧裙下沿以下只有履带 + 负重轮那一条 x0..x1）、本格安装板以内、方块底面以上（车体）；记进了的 tick 数
  * （debrisHit 全程，含着地后车再开过去碰上的；debrisAir 只算第一次着地前 = 打出去飞的那段弹道；debrisAirPen 飞的那段最深进了多少 px
  * = 退出体积最近的面：顺排退回本格、往外 / 往下出那一条）。轮子按游戏 tick 一次先走 3 步，车身追到轮子同一时刻（debrisStep）再查，
  * 不拿超前 / 落后几步的车身比。
  */
 int debrisSide = -1;
 long debrisStep;
 boolean debrisFront, debrisLanded;
 WheelDebris debrisDense;
 double debrisHit = 0, debrisAir = 0, debrisAirPen = 0;
 void debrisCheck(WheelBodyState b) {
  if (debris == null || debrisSide < 0) return;
  if (debris.contacts() > 0) debrisLanded = true;
  debrisDense.load(debris.save());
  double x0 = kind == WheelKind.TRACK_HEAVY ? -5.0 : -3.0, x1 = 5.0, pf = TrackPose.plateFace(kind);
  int own = debrisSide * N + (debrisFront ? 0 : N - 1);
  double pen = 0.0;
  for (int k = 0; k < debrisDense.points(); k++) {
   double[] pw = debrisDense.point(k);
   WheelVec q = b.toShip(new WheelVec(pw[0], pw[1], pw[2]));
   for (int i = 0; i < N; i++) {
    int c = debrisSide * N + i;
    double dz = (q.z - anchors[c].z) * 16.0, lat = (q.x - anchors[c].x) * 16.0 * (rightSide[c] ? 1.0 : -1.0), y = (q.y - BY) * 16.0;
    if (Math.abs(dz) >= 8.0) continue;
    double d;
    if (c == own) d = y > 0.0 && lat < pf ? Math.min(pf - lat, y) : 0.0;
    else if (y >= 3.0 && y < 16.0 && lat < 8.0) d = Math.min(8.0 - Math.abs(dz), Math.min(Math.min(8.0 - lat, 16.0 - y), lat >= x1 ? y - 3.0 : 99.0));
    else if (y >= 0.0 && y < 3.0 && lat < x1) d = Math.min(8.0 - Math.abs(dz), Math.min(x1 - lat, lat < x0 ? y : 99.0));
    else if (y < 0.0 && lat >= x0 && lat < x1) d = Math.min(8.0 - Math.abs(dz), Math.min(x1 - lat, lat - x0));
    else d = 0.0;
    pen = Math.max(pen, d);
   }
  }
  if (pen > 0.0) { debrisHit++; if (!debrisLanded) { debrisAir++; debrisAirPen = Math.max(debrisAirPen, pen); } }
 }
 /** TR-6 H R1 打飞量（场景输出）：冲量那份速度 m/s、离开车身的速度（相对车身在轮心的点速度）m/s、断口离环带最近的距离 px。 */
 double kickImp = Double.NaN, kickRel = Double.NaN, breakOff = Double.NaN;
 /**
  * TR-6 H R1 打掉第 s 侧车头诱导轮（front）/ 车尾主动轮，同 ThrownWheelEntity.drop + TrackBlockEntity.applyHit：轮心（画面端轮位置）世界位姿；
  * 离车初速 TrackWheelKick.launch（H R3：shell = 弹丸世界速度 m/s，null = 没有弹丸：默认大口径从外侧车头 30°；侧面来弹只掉下，前 / 后方来弹
  * 顺弹道打飞），初速 = 车身点速度 + launch 去掉冲量那份，再在命中点（轮心逆着弹道退一个外缘半径、往上 hitUp 个外缘半径）WheelDebris.kick
  * 冲量那份（TrackWheelKick.hitArm：只留绕轮轴那份偏心 → 翻滚）；转速 = 履带线速度 / 端轮半径（H R3 不加随机翻滚，seed 不再用）。同一发断这一排（TrackDamage.knockoffBreaksBelt）：断口 = 端轮弧上离命中点最近处（TrackDamage.breakOnWheel）→
  * TrackUnwind.nearestFraction → breakRow。返回断带链条（没断 = null）。
  */
 TrackUnwind shootEnd(int s, boolean front, long seed, double[] shell, int round, double hitUp) {
  WheelBodyState b = state();
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  int c = s * N + (front ? 0 : N - 1);
  double u = TrackPose.lift(kind, last == null ? kind.sag * TRAVEL : last.compression()[c], hydro == null ? 0.0 : hydro[c]);
  double y = (front ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) + TrackPose.loopDy(pr[0], trackDropPx) + TrackPose.endLift(kind, pr[0], u, skirt);
  double z = front ? -16.0 * (N - 1) - pr[1] : pr[1];
  double[] fr = rowFrame(s, b);
  WheelVec hub = new WheelVec(fr[0] + (fr[3] * y + fr[6] * z) / 16.0, fr[1] + (fr[4] * y + fr[7] * z) / 16.0, fr[2] + (fr[5] * y + fr[8] * z) / 16.0);
  WheelVec ex = b.rot().apply(new WheelVec(rightSide[c] ? 1 : -1, 0, 0)), ey = new WheelVec(fr[3], fr[4], fr[5]), fw = new WheelVec(-fr[6], -fr[7], -fr[8]);
  // H R6 同 ThrownWheelEntity.drop：轮心再往外 WheelDebris.hubX（两片轮中点；轻型 1 px，原来仿真少了这 1 px）
  hub = hub.addScaled(ex, WheelDebris.hubX(kind) / 16.0);
  WheelVec ez = ex.cross(ey);
  double[] out = {ex.x, ex.y, ex.z}, up = {ey.x, ey.y, ey.z}, fwd = {fw.x, fw.y, fw.z};
  debris = new WheelDebris(kind, front);
  debrisDense = new WheelDebris(kind, front, 3); debrisSide = s; debrisFront = front; debrisLanded = false; debrisHit = debrisAir = debrisAirPen = 0; debrisStep = step;
  double[] kick = TrackWheelKick.launch(shell, round, debris, out, fwd, up);
  double[] imp = {kick[0], kick[1], kick[2]}, all = {kick[3], kick[4], kick[5]};
  WheelVec pv = b.pointVelocity(hub), v = pv.add(new WheelVec(all[0] - imp[0], all[1] - imp[1], all[2] - imp[2]));
  double rc = (front ? TrackPose.idlerRho(kind) - TrackPose.beltPx(kind) / 2.0 : TrackPose.sprocketRho(kind)) / 16.0;
  WheelVec om = ey.cross(fw).mul((last == null ? 0.0 : last.rollSpeed()[c]) / rc);
  debris.place(hub.x, hub.y, hub.z, WheelDebris.quat(out, up, new double[]{ez.x, ez.y, ez.z}), new double[]{v.x, v.y, v.z}, new double[]{om.x, om.y, om.z}, -1.0);
  double[] d = TrackWheelKick.shellDir(shell, round, out, fwd);
  double R = debris.radius;
  WheelVec r = new WheelVec(-d[0] + up[0] * hitUp, -d[1] + up[1] * hitUp, -d[2] + up[2] * hitUp).mul(R);
  if (r.length() > R) r = r.mul(R / r.length());
  double[] arm = TrackWheelKick.hitArm(new double[]{r.x, r.y, r.z}, imp, out);
  debris.kick(arm[0], arm[1], arm[2], imp[0], imp[1], imp[2]);
  kickImp = Math.sqrt(imp[0] * imp[0] + imp[1] * imp[1] + imp[2] * imp[2]);
  kickRel = Math.sqrt(all[0] * all[0] + all[1] * all[1] + all[2] * all[2]);
  gone[2 * s + (front ? 0 : 1)] = true;
  if (unw[s] != null || !TrackDamage.knockoffBreaksBelt(front ? TrackPose.FRONT_END : TrackPose.REAR_END, TrackDamage.OK)) return null;
  // 命中点换到排的环带坐标（侧视：U / B 两轴），断口 = 端轮弧上离它最近处
  double hy = y + 16.0 * (r.x * fr[3] + r.y * fr[4] + r.z * fr[5]), hz = z + 16.0 * (r.x * fr[6] + r.y * fr[7] + r.z * fr[8]);
  double[] bp = TrackDamage.breakOnWheel(z, y, front ? TrackPose.idlerRho(kind) : TrackPose.sprocketRho(kind), hz, hy);
  double[] us = new double[N]; boolean[] lost = new boolean[N];
  TrackLoop lp = rowLoop(s, us, lost);
  double[] pt = new double[4];
  breakOff = Double.POSITIVE_INFINITY;
  for (double q = 0.0; q < lp.length; q += 0.05) { lp.point(q, pt); breakOff = Math.min(breakOff, Math.hypot(pt[0] - bp[1], pt[1] - bp[0])); }
  return breakRow(s, TrackUnwind.nearestFraction(lp, N, bp[1], bp[0]));
 }
 /** TR-6 H R3 弹丸世界速度 m/s：从第 s 侧外侧、来向角 deg（0° 正前、90° 正横、180° 正后，水平）打来。 */
 double[] shellFrom(int s, double deg, double speed) {
  WheelFrame f = rot();
  WheelVec out = f.apply(new WheelVec(rightSide[s * N] ? 1 : -1, 0, 0));
  double a = Math.toRadians(deg);
  WheelVec dv = fwdW().mul(-Math.cos(a)).addScaled(out, -Math.sin(a)).mul(speed);
  return new double[]{dv.x, dv.y, dv.z};
 }
 /** 弹丸世界速度 m/s：从第 s 侧外侧、车头方向（front；false = 车尾方向）45° 打进来，再往下 down（× 水平那份）。 */
 double[] shellAt(int s, boolean front, double speed, double down) {
  WheelFrame f = rot();
  WheelVec out = f.apply(new WheelVec(rightSide[s * N] ? 1 : -1, 0, 0)), up = f.apply(new WheelVec(0, 1, 0));
  WheelVec dv = out.mul(-1.0).addScaled(fwdW(), front ? -1.0 : 1.0).addScaled(up, -down * Math.sqrt(2.0));
  dv = dv.mul(speed / dv.length());
  return new double[]{dv.x, dv.y, dv.z};
 }
 /** TR-6 H R1 ③ 每侧排尾格的板（生产 TrackPlates；null = 不跑）与静载节距：同 TrackBlockEntity.stepPlates，这一排完好时按排尾格履带线速度积分相位。 */
 TrackPlates[] plates;
 double[] restStepS = new double[2];
 /** TR-6 F 平衡肘（同 TrackBlockEntity.trackFlags：TrackBogie.role 按格号配对，负重轮没了的格和它的同组格不配）。 */
 boolean bogie = false;
 int bogieFlag(int i) {
  int k = i % N, j = TrackBogie.mate(k, N);
  if (!bogie || j < 0) return 0;
  return TrackBogie.role(k, N, lostAt(i), lostAt(i - k + j));
 }
 boolean lostAt(int i) { return dmg != null && (dmg[i] & WheelCommand.TRACK_LOST) != 0; }
 /**
  * TR-6 F 组内两轮（pairStats 时每个量的步；组 = TrackBogie.mate 同一对格，扭杆独立对照也按同两格量）：平衡肘两轮都着地、摆角在限位内
  * （|xa − xb| / 2 ≤ D）且平均载荷 ≥ 静载 1/4 时载荷差 / 平均载荷的最大值与步数；一轮被顶起（压缩比静载多 ≥ 2 px）的步数、其中同组另一轮离地的步数。
  */
 boolean pairStats = false;
 /** TR-6 F R3 这只轮子着地：压缩 > 0；平衡肘格（TrackBogie.droopOf：臂可再往下伸）压缩 > −下垂行程（没着地报 −下垂行程）。 */
 boolean onAt(WheelStepResult r, int i) { return r.compression()[i] > -TrackBogie.droopOf(specs[i]); }
 double pairDiffIn = 0;
 int pairIn = 0, pairUp = 0, pairDrop = 0;
 void bogieMeasure(WheelStepResult r) {
  double d = TrackBogie.swing(kind), x0 = kind.sag * TRAVEL;
  double[] st = solver.staticLoads();
  for (int i = 0; i < 2 * N; i++) {
   if (TrackBogie.mate(i % N, N) != i % N + 1) continue;
   int j = i + 1;
   double xa = r.compression()[i], xb = r.compression()[j], fa = r.normalLoad()[i], fb = r.normalLoad()[j];
   boolean oa = onAt(r, i), ob = onAt(r, j);
   if (bogie && oa && ob && Math.abs(xa - xb) / 2 <= d && (fa + fb) / 2 >= 0.25 * (st[i] + st[j]) / 2) {
    pairIn++;
    pairDiffIn = Math.max(pairDiffIn, Math.abs(fa - fb) / ((fa + fb) / 2));
   }
   if (Math.max(xa, xb) >= x0 + 2.0 / 16.0) { pairUp++; if (!(oa && ob)) pairDrop++; }
  }
 }
 /** TR-6 F 离地次数（去抖）：着地连续 ≥ 0.1 s（6 步）以后离地才算一次（压过台阶棱时碰一两帧就离开的不算）。 */
 int liftDeb = 0;
 int[] onRun = new int[64];

 /** TR-5 断带链条：每侧一个 TrackUnwind（null = 没断）；地上的链条层（甩掉的 / 场景摆的，接地采样取方块与链条较高者）。 */
 TrackUnwind[] unw = new TrackUnwind[2];
 TrackChainLayer[] thrown = new TrackChainLayer[2];
 List<TrackChainLayer> groundChains = new ArrayList<>();
 /** 拖车（验收"开 1 m"：两侧都不驱动时由外力沿车头拖着走，目标地速 m/s；NaN = 不拖）与锁偏航（阻尼 1/s）。 */
 double towSpeed = Double.NaN, yawHold = 0;
 /** 外力拧着车按这个偏航角速度转 rad/s（+ = 从上往下看逆时针 = 左转；NaN = 不拧；拧着时不锁偏航）：原地 / 小半径转向。 */
 double yawRate = Double.NaN;
 /**
  * 锁车头朝向（yaw() 口径，NaN = 不锁）：TR-5 R2 起"拖着直走"的场景按这个拖直（原来只有 yawHold 阻尼偏航角速度，一侧光负重轮压着链条
  * 拖 1 m 车头偏 6–7°，"直走"其实在拐弯）。
  */
 double headHold = Double.NaN;
 /** 锁横向位置（headHold 拖直时一起设：起拖那一刻车心；null = 不锁）：一侧光负重轮压着链条拖 1 m 车身横着漂 4 cm，"直走"就不直。 */
 WheelVec laneHold = null;
 WheelHeightProbe baseProbe() { return (x, z, top, bottom) -> { double g = terrain.h(x, z); return g >= bottom ? Math.min(g, Math.ceil(top)) : Double.NaN; }; }
 /** 方块 + 地上链条（skip 那一侧正在铺的不算：铺板时它自己的层由 TrackUnwind 自己垫）。 */
 WheelHeightProbe chainProbe(int skip) { return chainProbe(skip, TrackChainProbe.MARGIN); }
 /** ramp = 链条四边斜边宽（同 TrackBlockEntity：按这一格横向速度加宽，TrackChainProbe.ramp）。 */
 WheelHeightProbe chainProbe(int skip, double ramp) {
  List<TrackChainLayer> ls = new ArrayList<>(groundChains);
  for (int s = 0; s < 2; s++) if (s != skip && unw[s] != null && unw[s].state() == TrackUnwind.LAYING) {
   ls.add(unw[s].layer());
   // C R20 同 TrackBlockEntity.groundProbe：正在整条落、托在地上的物理链也是接地
   TrackChainLayer live = unw[s].liveLayer();
   if (live != null) ls.add(live);
  }
  return TrackChainProbe.wrap(baseProbe(), ls, ramp);
 }
 /** 本侧环带（同 measureDraw：画面减震、端轮随减震、负重轮没了不进环带）；us / lost 回填。 */
 TrackLoop rowLoop(int s, double[] us, boolean[] lost) {
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  for (int i = 0; i < N; i++) {
   us[i] = TrackPose.lift(kind, last == null ? kind.sag * TRAVEL : last.compression()[s * N + i], hydro == null ? 0.0 : hydro[s * N + i]);
   lost[i] = dmg != null && (dmg[s * N + i] & WheelCommand.TRACK_LOST) != 0;
  }
  return TrackLoop.of(kind, us, TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.endLift(kind, pr[0], us[0], skirt), TrackPose.endLift(kind, pr[0], us[N - 1], skirt), lost);
 }
 void rowGeom(TrackUnwind u, double[] us, boolean[] lost) { rowGeom(u, us, lost, 1); }
 /** 同上，第 s 侧（TR-6 H 端轮被打掉了 gone[2s] / gone[2s + 1]：断带链条不绕那只轮子）。 */
 void rowGeom(TrackUnwind u, double[] us, boolean[] lost, int s) {
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  u.row(us, lost, TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.endLift(kind, pr[0], us[0], skirt), TrackPose.endLift(kind, pr[0], us[N - 1], skirt), gone[2 * s], gone[2 * s + 1]);
 }
 /**
  * TR-6 F1 口径（卡上变更申请 F1 口径，H R3）：负重轮过台阶段 = 车头两只端轮（诱导轮，履带外表面圆）后沿都越过台阶棱之后、到车尾任一端轮
  * （主动轮）前沿到棱为止（车往 −z 开，台阶 z < stepEdge；NaN = 不量）。窗口内单独记峰值 g；窗口内峰值与全程峰值那一刻各记两头端轮离棱的
  * 水平余量（> 0 = 端轮够不着台阶面 / 棱）和每格接地力，看端轮撞台阶在不在窗里。
  */
 double stepEdge = Double.NaN, winT0 = Double.NaN, winT1 = Double.NaN, winPeak = 0, winPeakT = Double.NaN, allPeakT = Double.NaN;
 String winAt = "", allAt = "";
 /**
  * TR-6 F R1 诊断（只留数据，不设门）：窗口内中间格（两端格不算）外形顶到上限的步数 / 最大力（硬接触 ≈ 接地合力 − 弹簧力 &gt; 50 kN）、
  * 离上限 &lt; 2 cm 的格·步数（{@link WheelContact#capGap}）。
  */
 int winHard = 0, winNearCap = 0;
 double winHardMax = 0;
 /** 第 s 侧车头（front）/ 车尾端轮履带外表面圆的世界 z 沿（sign = +1 取 z 大的后沿，−1 前沿）；端轮位姿同画面（shootEnd）。 */
 double endRim(int s, boolean front, double sign, WheelBodyState b) {
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  int c = s * N + (front ? 0 : N - 1);
  double u = TrackPose.lift(kind, last == null ? kind.sag * TRAVEL : last.compression()[c], hydro == null ? 0.0 : hydro[c]);
  double y = (front ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) + TrackPose.loopDy(pr[0], trackDropPx) + TrackPose.endLift(kind, pr[0], u, skirt);
  double z = front ? -16.0 * (N - 1) - pr[1] : pr[1];
  double[] fr = rowFrame(s, b);
  double r = ((front ? TrackPose.idlerRho(kind) : TrackPose.sprocketRho(kind)) + TrackPose.beltPx(kind) / 2.0) / 16.0;
  return fr[2] + (fr[5] * y + fr[8] * z) / 16.0 + sign * r * Math.hypot(fr[5], fr[8]);
 }
 /** 这一刻在哪：两头端轮离棱余量 m（车头端轮后沿过棱多远 / 车尾端轮前沿离棱多远）+ 每格接地力 kN（左排车头→车尾 | 右排）。 */
 String stepWhere(double frontBack, double rearFront) {
  StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT, "front %+.2f rear %+.2f kN", stepEdge - frontBack, rearFront - stepEdge));
  for (int i = 0; i < 2 * N; i++) sb.append(i == N ? " |" : "").append(String.format(java.util.Locale.ROOT, " %.0f", last.wheelForce()[i].length() / 1000.0));
  return sb.toString();
 }
 void stepWindow(double g) {
  WheelBodyState b = state();
  double t = step * DT;
  double frontBack = Math.max(endRim(0, true, 1, b), endRim(1, true, 1, b)), rearFront = Math.min(endRim(0, false, -1, b), endRim(1, false, -1, b));
  if (g > peakAccelG) { allPeakT = t; allAt = stepWhere(frontBack, rearFront); }
  if (Double.isNaN(winT0) && frontBack < stepEdge) winT0 = t;
  if (!Double.isNaN(winT0) && Double.isNaN(winT1) && rearFront <= stepEdge) winT1 = t;
  if (Double.isNaN(winT0) || !Double.isNaN(winT1)) return;
  if (g > winPeak) { winPeak = g; winPeakT = t; winAt = stepWhere(frontBack, rearFront); }
  WheelContact[] lc = solver.lastContacts();
  for (int i = 0; i < 2 * N && i < lc.length; i++) {
   int k = i % N;
   if (k == 0 || k == N - 1 || lc[i] == null || !lc[i].hit() || !(lc[i].capGap() < Double.POSITIVE_INFINITY)) continue;
   if (lc[i].capGap() < 0.02) winNearCap++;
   double hard = last.wheelForce()[i].length() - last.normalLoad()[i];
   if (hard > 50000) { winHard++; winHardMax = Math.max(winHardMax, hard); }
  }
 }
 /** 排架（同 TrackBlockEntity：环带 (y, z) 的世界点 = O + U·y/16 + B·z/16，O = 排尾格挂点正下方方块底面高，TU-1 A 再减下沉 TrackPose.gearBase）。 */
 double[] rowFrame(int s, WheelBodyState b) {
  WheelVec rear = anchors[s * N + N - 1];
  WheelVec o = b.toWorld(new WheelVec(rear.x, TrackPose.gearBase(BY, trackDropPx), rear.z)), u = b.rot().apply(new WheelVec(0, 1, 0)), bb = b.rot().apply(new WheelVec(0, 0, 1));
  return new double[]{o.x, o.y, o.z, u.x, u.y, u.z, bb.x, bb.y, bb.z};
 }
 /** 断第 s 侧：sigma = 断口位置（TrackUnwind.begin 口径）；NaN = 挂着部分正中（前后两段一样长）。 */
 TrackUnwind breakRow(int s, double sigma) {
  double[] us = new double[N]; boolean[] lost = new boolean[N];
  TrackLoop lp = rowLoop(s, us, lost);
  int[] pr = TrackPose.presets(kind)[shape];
  TrackUnwind u = new TrackUnwind(kind, N, TrackLoop.linkCount(kind, N, TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.loopDy(pr[0], trackDropPx), pr[1]));
  rowGeom(u, us, lost, s);
  double sg = Double.isNaN(sigma) ? u.hangMiddle(lp) : sigma;
  // TR-6 H R1 ③ 跑着板（plates）时同 TrackBlockEntity.stepUnwind：相位按排尾格的板相位起算（链上第 j 块 = 记耐久的第 ringPlate(j) 块）
  double ph0 = plates != null && plates[s] != null ? TrackPose.P0 + plates[s].phase() * lp.length / u.count : TrackPose.P0 + 16.0 * spin[s * N + N - 1] * R;
  u.begin(lp, sg, ph0, rowFrame(s, state()), chainProbe(s));
  unw[s] = u;
  syncDmg(s);
  return u;
 }
 /** 断带期间这一排：不驱动不刹；开始铺以后光负重轮 + 链条高度（同 TrackBlockEntity.trackFlags）。 */
 void syncDmg(int s) {
  TrackUnwind u = unw[s];
  if (u == null) return;
  if (dmg == null) dmg = new int[2 * N];
  int f = TrackDamage.flags(TrackDamage.BROKEN, false, TrackDamage.FULL, u.state() >= TrackUnwind.LAYING);
  for (int i = 0; i < N; i++) dmg[s * N + i] = (dmg[s * N + i] & WheelCommand.TRACK_LOST) | f;
 }
 /** 20 Hz（同游戏 tick）推进两侧断带；铺完 → 整条交给地上链条（甩掉）。 */
 void stepUnwinds() {
  for (int s = 0; s < 2; s++) {
   TrackUnwind u = unw[s];
   if (u == null || thrown[s] != null) continue;
   double[] us = new double[N]; boolean[] lost = new boolean[N];
   TrackLoop lp = rowLoop(s, us, lost);
   rowGeom(u, us, lost, s);
   u.engineOn(engineOn);
   u.step(lp, rowFrame(s, state()), 3 * DT, chainProbe(s), true);
   forcedLay[s] = Math.max(forcedLay[s], u.forcedLays());
   syncDmg(s);
   if (u.state() == TrackUnwind.DONE) { thrown[s] = u.chain(); groundChains.add(thrown[s]); }
  }
 }

 void refresh() {
  stepUnwinds();
  WheelBodyState b = state();
  WheelVec fwd = b.rot().apply(new WheelVec(0, 0, -1));
  int[] pr = TrackPose.presets(kind)[shape];
  for (int i = 0; i < 2 * N; i++) {
   WheelVec a = b.toWorld(anchors[i]);
   double along = b.pointVelocity(a).dot(fwd);
   // TR-5 链条是实物：方块与地上链条（含正在铺的）取较高者；链条边的斜边按这一格横向速度加宽
   WheelVec vl = b.pointVelocity(a).addScaled(fwd, -along);
   WheelHeightProbe probe = chainProbe(-1, TrackChainProbe.ramp(Math.sqrt(vl.x * vl.x + vl.z * vl.z)));
   // TR-3：同 TrackBlockEntity.withShoe / groundReach：整格平段 + 端格的诱导轮 / 主动轮（按预设外形）
   boolean bare = dmg != null && (dmg[i] & WheelCommand.TRACK_BARE) != 0;
   double[] sh = noShoe ? null : bare ? TrackDamage.bareShoe(kind, cellType(i), TrackPose.loopDy(pr[0], trackDropPx), pr[1])
     : goneAt(i) ? TrackSlackEnd.shoe(kind, cellType(i), TrackPose.loopDy(pr[0], trackDropPx), pr[1]) : TrackPose.shoe(kind, cellType(i), pr[0], pr[1], trackDropPx);
   double ext = TrackPose.extension(hydro == null ? 0.0 : hydro[i], trackDropPx);
   // TR-6 H 同 TrackBlockEntity.stepAssistMax：前进看车头格、倒车看车尾格，那头端轮掉了 = 原台阶辅助
   double climb = along >= 0 ? (gone[2 * (i / N)] ? WheelTuning.STEP_ASSIST_MAX : climbF) : (gone[2 * (i / N) + 1] ? WheelTuning.STEP_ASSIST_MAX : climbR);
   WheelGround g = WheelGround.sample(probe, a, fwd, along, TrackPose.shoeReach(kind, sh), TRAVEL + ext, nanos(), climb, !noShoe,
     noWide ? 0.0 : TrackPose.sideHalf(kind));
   if (lastLine == null) lastLine = new WheelGround[2 * N];
   WheelGround old = lastLine[i];
   if (measure && old != null && unw[0] == null && unw[1] == null && groundChains.isEmpty() && g.dx * old.dx + g.dz * old.dz > 0.99999) {
    for (int q = -2; q <= 2; q++) {
     double px = a.x + g.dx * 0.375 * q, pz = a.z + g.dz * 0.375 * q;
     double hn = g.heightAt((px - g.ox) * g.dx + (pz - g.oz) * g.dz), so = (px - old.ox) * old.dx + (pz - old.oz) * old.dz;
     if (!Double.isFinite(hn)) continue;
     double d = Double.POSITIVE_INFINITY;
     for (int e = -1; e <= 1; e++) { double ho = old.heightAt(so + 0.003 * e); if (Double.isFinite(ho)) d = Math.min(d, Math.abs(hn - ho)); }
     if (d < Double.POSITIVE_INFINITY) groundShift = Math.max(groundShift, d);
    }
   }
   lastLine[i] = g;
   boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
   double[] caps = noShoe ? null : bare ? TrackDamage.bareShoeCaps(kind, cellType(i), pr[0], pr[1], skirt, trackDropPx)
     : goneAt(i) ? TrackSlackEnd.shoeCaps(kind, cellType(i), TrackPose.loopDy(pr[0], trackDropPx), pr[1], skirt) : TrackPose.shoeCaps(kind, cellType(i), pr[0], pr[1], skirt, trackDropPx);
   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), kind, g.withShoe(sh, noCaps ? null : caps), cmd(i), nanos());
  }
 }

 double[] rollPitchDeg() {
  WheelFrame f = rot();
  WheelVec right = f.apply(new WheelVec(1, 0, 0)), fwd = f.apply(new WheelVec(0, 0, -1));
  return new double[]{ Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, right.y)))), Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, fwd.y)))) };
 }

 /** 本步求解时的车身状态（画面履带按同一步的压缩量摆：先积分再拿新位姿量会差一步的位移，落地 4 m/s 时 7 cm）。 */
 WheelBodyState solved;
 void tick() {
  if (step % 3 == 0 && serverTick()) {
   WheelSpec keep = frozen >= 0 ? specs[frozen] : null;
   refresh();
   if (keep != null) specs[frozen] = keep;  // GV-9：这一格方块"断开"（不再刷新）
  }
  if (debris != null && measure && step == debrisStep) debrisCheck(state());
  if (debris != null && step % 3 == 0) { debris.step(3 * DT, baseProbe()); debrisStep += 3; }
  WheelBodyState b = state();
  solved = b;
  for (int i = 0; i < 2 * N; i++) specs[i] = specs[i].withCmd(cmd(i));
  WheelStepResult r = solver.step(b, specs, DT, nanos());
  last = r;
  WheelVec contactF = r.force(), t = r.torque();
  // 方块车体（游戏里是 VS 刚体碰撞）：罚函数按 hullSag 静压 / 1.5 倍临界阻尼（3 mm 时显式积分 60 Hz 下 ωdt ≈ 0.95，仍稳）；原来 1 cm 静压，
  // 车头顶墙 / 栽进沟时车身自己陷进去 10 cm，画面履带跟着陷（TR-5 画面穿模门槛量的是履带，不是仿真里车体太软）
  double kh = mass * WheelTuning.G / (hullSag * hullPts.length), mh = mass / hullPts.length, ch = hullDamp * Math.sqrt(kh * mh);
  for (WheelVec hp : hullPts) {
   WheelVec p = b.toWorld(hp);
   double g = terrain.h(p.x, p.z);
   if (p.y < g) {
    double pen = g - p.y;
    // 方块车体：离墙面（沿 ±z 最近的低于本点的地形）比竖直穿深近 → 水平推开（撞墙停住，不是被顶上天）
    double esc = 99; int dir = 0;
    if (boxHull) for (int sg = -1; sg <= 1; sg += 2) for (int q = 1; q <= 24; q++) {
     double dz = q / 32.0;
     if (terrain.h(p.x, p.z + sg * dz) <= p.y) { if (dz < esc) { esc = dz; dir = sg; } break; }
    }
    WheelVec pv = b.pointVelocity(p);
    WheelVec hf;
    if (esc < pen) {
     if (measure) maxPen = Math.max(maxPen, esc);
     double fn = Math.max(0, kh * esc - ch * pv.z * dir);
     double vy = pv.y, vx = pv.x, vtl = Math.sqrt(vx * vx + vy * vy);
     double fr = vtl > 1e-6 ? -Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl : 0;
     hf = new WheelVec(vx * fr, vy * fr, dir * fn);
    } else {
     if (measure) maxPen = Math.max(maxPen, pen);
     double fn = Math.max(0, kh * pen - ch * pv.y);
     WheelVec vt = new WheelVec(pv.x, 0, pv.z);
     double vtl = vt.length();
     WheelVec ft = vtl > 1e-6 ? vt.mul(-Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl) : WheelVec.ZERO;
     hf = new WheelVec(0, fn, 0).add(ft);
    }
    contactF = contactF.add(hf);
    t = t.add(p.sub(pos).cross(hf));
   }
  }
  // TR-5 拖车：沿车头的外力按目标地速追（≤ 2 m/s²），锁偏航阻尼（验收"开 1 m"按直线量）
  if (!Double.isNaN(towSpeed)) contactF = contactF.add(fwdW().mul(mass * Math.max(-2.0, Math.min(2.0, 2.0 * (towSpeed - speed())))));
  if (laneHold != null) {
   WheelVec rt = rot().apply(new WheelVec(1, 0, 0));
   double off = pos.sub(laneHold).dot(rt), vl = vel.dot(rt);
   contactF = contactF.add(rt.mul(-mass * (20.0 * off + 9.0 * vl)));
  }
  if (Double.isFinite(yawRate)) t = t.add(new WheelVec(0, -4.0 * iy * (omega.y - yawRate), 0));
  else if (Double.isFinite(headHold)) {
   double e = yaw() - headHold;
   if (e > Math.PI) e -= 2 * Math.PI;
   if (e < -Math.PI) e += 2 * Math.PI;
   // yaw() 右转为正 = −omega.y 方向：拧回去
   t = t.add(new WheelVec(0, iy * (40.0 * e - 12.0 * omega.y), 0));
  } else if (yawHold > 0) t = t.add(new WheelVec(0, -yawHold * iy * omega.y, 0));
  WheelVec total = contactF.add(new WheelVec(0, -mass * WheelTuning.G, 0));
  WheelFrame m = rot();
  WheelVec wb = m.unapply(omega);
  WheelVec lb = new WheelVec(ix * wb.x, iy * wb.y, iz * wb.z);
  WheelVec tb = m.unapply(t).sub(wb.cross(lb));
  WheelVec dwb = new WheelVec(tb.x / ix, tb.y / iy, tb.z / iz);
  omega = omega.add(m.apply(dwb).mul(DT));
  vel = vel.add(total.mul(DT / mass));
  pos = pos.add(vel.mul(DT));
  double ox = omega.x, oy = omega.y, oz = omega.z;
  double nx = qx + 0.5 * DT * (ox * qw + oy * qz - oz * qy);
  double ny = qy + 0.5 * DT * (oy * qw + oz * qx - ox * qz);
  double nz = qz + 0.5 * DT * (oz * qw + ox * qy - oy * qx);
  double nw = qw + 0.5 * DT * (-ox * qx - oy * qy - oz * qz);
  double nl = Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
  qx = nx / nl; qy = ny / nl; qz = nz / nl; qw = nw / nl;
  // C R11 悬空（airUnwind_）：车身按给定速度平移、姿态不动（悬在空中，轮子全伸开）
  if (hoverOn) {
   // C R20：慢降按接地停——轮子托住车（接地力 ≥ 车重）就不再降（接地含正在整条落、托在地上的物理链，车落在链上不压穿），不写死降到底
   if (hoverV.y < 0 && contactF.y >= mass * WheelTuning.G) hoverV = new WheelVec(hoverV.x, 0, hoverV.z);
   hoverP = hoverP.addScaled(hoverV, DT);
   // 慢降到停在地上那么高就不再降（悬着的是车身，不穿地）
   if (hoverP.y < hoverFloor) { hoverP = new WheelVec(hoverP.x, hoverFloor, hoverP.z); hoverV = new WheelVec(hoverV.x, 0, hoverV.z); }
   pos = hoverP; vel = hoverV; omega = WheelVec.ZERO; qx = hoverQ[0]; qy = hoverQ[1]; qz = hoverQ[2]; qw = hoverQ[3];
  }
  for (int i = 0; i < 2 * N; i++) if (onAt(r, i)) spin[i] += r.rollSpeed()[i] / R * DT;
  // TR-6 H R1 ③ 同服务端：这一排履带线速度积分板相位（这一排完好时）；S1 起带速按整排（TrackBeltSpeed.row，原来只看排尾格）
  if (plates != null) for (int s = 0; s < 2; s++) if (plates[s] != null && unw[s] == null)
   plates[s].advance(TrackBeltSpeed.row(java.util.Arrays.copyOfRange(r.rollSpeed(), s * N, s * N + N), N) * DT, restStepS[s]);
  // 急刹：接地格里履带线速度 = 0（抱死）的比例
  if (speed() > 1.0 && brake >= 1) for (int i = 0; i < 2 * N; i++) if (onAt(r, i)) { slideSteps++; if (Math.abs(r.rollSpeed()[i]) < 1e-9) lockSteps++; }
  step++;
  trackGear();
  if (chains != null) chainTick();
  if (measure) {
   if (step % 3 == 0) measureDraw();
   if (unw[0] != null || unw[1] != null) for (int s = 0; s < 2; s++) frameCont(s);
   if (!Double.isNaN(stepEdge)) stepWindow(contactF.length() / mass / WheelTuning.G);
   peakAccelG = Math.max(peakAccelG, contactF.length() / mass / WheelTuning.G);
   maxUpVel = Math.max(maxUpVel, vel.y);
   double[] rp = rollPitchDeg();
   maxRollDeg = Math.max(maxRollDeg, Math.abs(rp[0]));
   maxPitchDeg = Math.max(maxPitchDeg, Math.abs(rp[1]));
   WheelVec right = m.apply(new WheelVec(1, 0, 0));
   maxLatG = Math.max(maxLatG, Math.abs(contactF.dot(right)) / mass / WheelTuning.G);
   if (r.contacts() == 0) { airtime += DT; maxAirtime = Math.max(maxAirtime, airtime); } else airtime = 0;
   satSteps += r.saturated(); wheelSteps += Math.max(1, r.contacts());
   for (int i = 0; i < 2 * N; i++) {
    boolean on = onAt(r, i);
    if (wasOn[i] && !on) { liftoffs++; if (cellType(i) == TrackPose.MID) midLiftoffs++; }
    wasOn[i] = on;
   }
   for (int i = 0; i < 2 * N; i++) {
    boolean on = onAt(r, i);
    if (!on && onRun[i] >= 6) liftDeb++;
    onRun[i] = on ? onRun[i] + 1 : 0;
   }
   if (pairStats) bogieMeasure(r);
  } else {
   for (int i = 0; i < 2 * N; i++) wasOn[i] = onAt(r, i);
   for (int i = 0; i < 2 * N; i++) onRun[i] = wasOn[i] ? onRun[i] + 1 : 0;
  }
  // 回放帧录在量完画面之后（演示画的履带板与这一帧同一时刻）
  if (rec != null && step % recEvery == 0) {
   double[] f = new double[8 + 2 * N + 2 + 4];
   f[0] = step * DT; f[1] = pos.x; f[2] = pos.y; f[3] = pos.z; f[4] = qx; f[5] = qy; f[6] = qz; f[7] = qw;
   for (int i = 0; i < 2 * N; i++) f[8 + i] = r.compression()[i];
   // 两侧整排的行驶距离 m（排尾那一格，同 TrackBlockEntity.renderDistance）
   f[8 + 2 * N] = spin[N - 1] * R; f[9 + 2 * N] = spin[2 * N - 1] * R;
   // TR-4 变速箱：档位、换档中、转速比、负荷（演示页 HUD）
   TrackGearbox gb = solver.gearbox();
   f[10 + 2 * N] = gb.gear(); f[11 + 2 * N] = gb.shifting() ? 1 : 0; f[12 + 2 * N] = gb.engine(); f[13 + 2 * N] = gb.load();
   rec.add(f);
   if (prec != null) prec.add(demoFrame());
   if (wheelRec != null) {
    int gm = 0;
    for (int g = 0; g < 4; g++) if (gone[g]) gm |= 1 << g;
    wheelRec.add(debris == null ? new double[]{gm, 0, 0, 0, 1, 0, 0, 0} : new double[]{gm, debris.x(), debris.y(), debris.z(), debris.qw(), debris.qx(), debris.qy(), debris.qz()});
   }
  }
 }

 void run(double seconds) { int n = (int) Math.round(seconds / DT); for (int i = 0; i < n; i++) tick(); }
 /**
  * TR-5 画面履带穿模（m）：按渲染器同式（TrackPose.lift 放轮、endLift 放端轮、TrackLoop 环带、linkCount 块）摆出两排每块履带板，
  * 查每块外表面（含 0.25 px 抓地齿）前中后 × 履带宽度左中右 9 点进地形多深。深度 = 竖直往上出地形、沿 ±x / ±z 横着出地形里最短的
  * （撞墙算横向穿进去多少，不是墙高）。drawWhere：最深那点在哪 = 格号 + 10 × 段（0 下段 / 1 上段 / 2 车头弧 / 3 车尾弧）。
  */
 double drawPen = 0, drawWhere = -1, drawAt = 0, wheelPen = 0;
 String drawDbg = "";
 void measureDraw() {
  if (last == null || solved == null) return;
  WheelBodyState b = solved;
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  int n = TrackLoop.linkCount(kind, N, TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.loopDy(pr[0], trackDropPx), pr[1]);
  double[] ys = new double[n], zs = new double[n], rots = new double[n];
  double half = TrackPose.beltWidth(kind) * 16.0 / 2.0 - 0.5, thick = TrackPose.beltPx(kind) / 2.0 + 0.25;
  for (int s = 0; s < 2; s++) {
   double[] us = new double[N];
   for (int i = 0; i < N; i++) us[i] = TrackPose.lift(kind, last.compression()[s * N + i], hydro == null ? 0.0 : hydro[s * N + i]);
   // TR-5 断带链条：挂着的跟环带、铺下的按世界坐标，同样查穿深；光负重轮压在链条上不穿
   if (unw[s] != null && thrown[s] == null) { drawUnwind(s, b); continue; }
   boolean bareRow = dmg != null && (dmg[s * N] & WheelCommand.TRACK_BARE) != 0;
   if (prec != null && chains == null) { demoRow[s] = new double[0]; demoLaid(s, thrown[s]); }
   if (bareRow) { wheelsOnChain(s, b, true); continue; }
   if (!groundChains.isEmpty()) wheelsOnChain(s, b, false);
   boolean[] lost = new boolean[N];
   for (int i = 0; i < N; i++) lost[i] = dmg != null && (dmg[s * N + i] & WheelCommand.TRACK_LOST) != 0;
   TrackLoop lp = TrackLoop.of(kind, us, TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.loopDy(pr[0], trackDropPx), pr[1], TrackPose.endLift(kind, pr[0], us[0], skirt), TrackPose.endLift(kind, pr[0], us[N - 1], skirt), lost,
     gone[2 * s], gone[2 * s + 1]);
   if (lp == null) continue;
   lp.links(spin[s * N + N - 1] * R, n, ys, zs, rots);
   // TR-6 H 被删掉的端轮（画面原位置：端轮随本格减震）外上那段弧上不该有板
   goneWrap += goneArc(s, us, ys, zs, null, n);
   if (prec != null && chains == null) { demoRow[s] = null; demoLaid(s, null); }
   // TR-6 H 演示：缺端轮那一版环带预览没有 JS 那一份，按 Java 摆好的板画
   if (prec != null && chains == null && (gone[2 * s] || gone[2 * s + 1])) demoRow[s] = packRow(ys, zs, rots, null, n);
   // 负重轮底不低于履带内表面：环带下段（履带中心线）离每个画出来的负重轮心 ≥ 接地圆半径（= 负重轮半径 + 半个履带厚）
   double rr = TrackPose.contactR(kind);
   double[] pt = new double[4];
   for (int i = 0; i < N; i++) {
    boolean wheel = i > 0 && i < N - 1 || TrackPose.endRoad(kind, i == 0, TrackPose.loopDy(pr[0], trackDropPx), pr[1]);
    if (lost[i] || !wheel) continue;
    double wz = -16.0 * (N - 1 - i), wy = TrackPose.HUB_Y + us[i];
    for (int q = 0; q * 0.25 <= lp.bottom; q++) {
     lp.point(q * 0.25, pt);
     double d = Math.hypot(pt[1] - wz, pt[0] - wy);
     wheelPen = Math.max(wheelPen, (rr - d) / 16.0);
    }
   }
   WheelVec rear = anchors[s * N + N - 1];
   for (int k = 0; k < n; k++) {
    double th = rots[k], ny = -Math.cos(th), nz = -Math.sin(th), ty = -Math.sin(th), tz = Math.cos(th);
    for (int e = -1; e <= 1; e++) for (int l = -1; l <= 1; l++) {
     double py = ys[k] + ny * thick + ty * e * 1.8, pz = zs[k] + nz * thick + tz * e * 1.8;
     WheelVec ship = new WheelVec(rear.x + l * half / 16.0, TrackPose.gearBase(BY, trackDropPx) + py / 16.0, rear.z + pz / 16.0);
     WheelVec w = b.toWorld(ship);
     double d = depthAt(w);
     // TR-5 履带压上链条：板体外表面（不含抓地齿，齿同压地时一样咬进去）不低于链条上表面
     if (!groundChains.isEmpty()) {
      double bt = TrackPose.beltPx(kind) / 2.0;
      WheelVec wb = b.toWorld(new WheelVec(rear.x + l * half / 16.0, TrackPose.gearBase(BY, trackDropPx) + (ys[k] + ny * bt + ty * e * 1.8) / 16.0, rear.z + (zs[k] + nz * bt + tz * e * 1.8) / 16.0));
      double ct = chainTop(wb.x, wb.z);
      if (ct - wb.y > chainPen) chainPen = ct - wb.y;
     }
     if (d > drawPen) {
      drawPen = d; drawAt = step * DT;
      StringBuilder db = new StringBuilder();
      db.append("s=").append(s).append(" k=").append(k).append(" e=").append(e).append(" l=").append(l)
        .append(String.format(java.util.Locale.ROOT, " link=(%.2f,%.2f,%.3f) pt=(%.3f,%.3f,%.3f) h=%.3f us=", ys[k], zs[k], th, w.x, w.y, w.z, terrain.h(w.x, w.z)));
      for (double u : us) db.append(String.format(java.util.Locale.ROOT, "%.2f,", u));
      db.append(" comp=");
      for (int i = 0; i < N; i++) db.append(String.format(java.util.Locale.ROOT, "%.4f,", last.compression()[s * N + i]));
      drawDbg = db.toString();
      int cell = (int) Math.max(0, Math.min(N - 1, Math.round(N - 1 + zs[k] / 16.0)));
      int seg = Math.cos(th) > 0.7 ? 0 : Math.cos(th) < -0.7 ? 1 : zs[k] < -8.0 * (N - 1) ? 2 : 3;
      drawWhere = s * 100 + cell + 10 * seg;
     }
    }
   }
  }
  // 地上的链条（甩掉的 / 场景摆的）本身也不穿进地形
  for (TrackChainLayer c : groundChains) for (int i = 0; i < c.count(); i++) drawPlate(c.x(i), c.y(i), c.z(i), c.headX(i), c.headZ(i), c.pitch(i), 9, i);
 }
 /**
  * TR-6 H 第 s 侧被删掉的端轮（画面原位置：端轮随本格减震）外上那段弧（离轮心 ρ ± 1 px、比轮心高、往排外超过 0.3 ρ）上的车上板块数
  * （sl = null：全是车上的；断带链条只数还按环带摆的 ON_LOOP 板）。
  */
 int goneArc(int s, double[] us, double[] ys, double[] zs, int[] sl, int n) {
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  int c = 0;
  for (int e = 0; e < 2; e++) {
   if (!gone[2 * s + e] || N < 2) continue;
   boolean fr = e == 0;
   double cz = fr ? -16.0 * (N - 1) - pr[1] : pr[1], rho = fr ? TrackPose.idlerRho(kind) : TrackPose.sprocketRho(kind);
   double cy = (fr ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) + TrackPose.loopDy(pr[0], trackDropPx) + TrackPose.endLift(kind, pr[0], us[fr ? 0 : N - 1], skirt);
   for (int k = 0; k < n; k++) {
    if (sl != null && sl[k] != TrackUnwind.ON_LOOP) continue;
    double dz = zs[k] - cz, dy = ys[k] - cy;
    if (Math.abs(Math.sqrt(dz * dz + dy * dy) - rho) <= 1.0 && dy > 0 && (fr ? -dz : dz) > 0.3 * rho) c++;
   }
  }
  return c;
 }
 /** TR-5 光负重轮 / 履带压上链条的穿深（m，链条上表面 − 负重轮底 / 板体外表面）、被顶起多高（m，轮心离方块地面 − 该接地半径，只在链条上时记）。 */
 double chainPen = 0, chainRise = 0;
 /** 所有链条层（地上的 + 正在铺的）在 (x, z) 的上表面（脚印不放宽）；没有 → NaN。 */
 double chainTop(double x, double z) {
  double g = Double.NaN;
  for (TrackChainLayer c : groundChains) { double t = c.top(x, z, 0.0, -1); if (!(t <= g)) g = t; }
  for (int s = 0; s < 2; s++) if (unw[s] != null && thrown[s] == null) { double t = unw[s].layer().top(x, z, 0.0, -1); if (!(t <= g)) g = t; }
  return g;
 }
 /** 第 s 侧各格画出来的轮心（同 beltPen）：bare = 光负重轮（查负重轮底 3 点压没压进链条）；记链条上被顶起多高。 */
 void wheelsOnChain(int s, WheelBodyState b, boolean bare) {
  WheelVec up = b.rot().apply(new WheelVec(0, 1, 0)), f = b.rot().apply(new WheelVec(0, 0, -1));
  int[] pr = TrackPose.presets(kind)[shape];
  double rr = bare ? TrackPose.roadRadius(kind) : R;
  for (int i = 0; i < N; i++) {
   int c = s * N + i;
   boolean wheel = cellType(i) == TrackPose.MID || TrackPose.endRoad(kind, cellType(i) == TrackPose.FRONT_END, TrackPose.loopDy(pr[0], trackDropPx), pr[1]);
   if (!wheel || dmg != null && (dmg[c] & WheelCommand.TRACK_LOST) != 0) continue;
   double comp = kind.sag * TRAVEL + TrackPose.susp(kind, last.compression()[c]) / 16.0;
   WheelVec hub = b.toWorld(anchors[c]).addScaled(up, -(TRAVEL - comp + (hydro == null ? 0.0 : TrackPose.clampHydro(kind, hydro[c]))) - TrackPose.dropM(trackDropPx));
   boolean on = false;
   for (int q = -2; q <= 2; q++) {
    double dx = rr * q / 3.0;
    WheelVec p = hub.addScaled(f, dx).addScaled(up, -Math.sqrt(rr * rr - dx * dx));
    double ct = chainTop(p.x, p.z);
    if (!Double.isFinite(ct)) continue;
    on = true;
    if (bare && ct - p.y > chainPen) chainPen = ct - p.y;
   }
   if (on) chainRise = Math.max(chainRise, hub.y - terrain.h(hub.x, hub.z) - rr);
  }
 }
 /** TR-5 一块链条板（世界坐标）外表面 9 点进地形多深（同 measureDraw：含抓地齿，宽度左中右 × 板前中后）。 */
 void drawPlate(double cx, double cy, double cz, double hx, double hz, double pitch, int side, int k) {
  double c = Math.cos(pitch), sn = Math.sin(pitch);
  WheelVec t = new WheelVec(hx * c, sn, hz * c), nu = new WheelVec(-hx * sn, c, -hz * sn), lat = new WheelVec(-hz, 0, hx);
  double half = TrackPose.beltWidth(kind) / 2.0 - 0.5 / 16.0, thick = (TrackPose.beltPx(kind) / 2.0 + 0.25) / 16.0;
  for (int e = -1; e <= 1; e++) for (int l = -1; l <= 1; l++) {
   WheelVec p = new WheelVec(cx, cy, cz).addScaled(nu, -thick).addScaled(t, e * 1.8 / 16.0).addScaled(lat, l * half);
   double d = depthAt(p);
   if (d > drawPen) {
    drawPen = d; drawAt = step * DT; drawWhere = 1000 + 100 * side + Math.min(99, k);
    drawDbg = String.format(java.util.Locale.ROOT, "chain s=%d k=%d c=(%.3f,%.3f,%.3f) p=(%.3f,%.3f,%.3f) h=%.3f", side, k, cx, cy, cz, p.x, p.y, p.z, terrain.h(p.x, p.z));
   }
  }
 }
 /**
  * C R9（用户 10-30「履带从诱导轮或者主动轮下落的时候那个动画帧数低」）：画面每帧连续。按渲染器的时序逐帧（60 Hz = 这里每一步）摆整条链：
  * measureDraw 每 tick 摆的那份（离线验的就是它）记成快照（同客户端 TrackUnwindView.tick 推进完记的），之后三帧 partialTick f = 0、1/3、2/3
  * 在上一份与这一份之间插值（TrackUnwind.render，同 TrackUnwindView.layout），车身位姿按两份快照的排架同样插值（MC 渲染落后一 tick）。
  * 每块每帧挪的不该比这一 tick 里三帧挪的路程匀到 3 帧多：frameLump = 一 tick 里三帧中挪得最多那一帧 − 三帧路程和 / 3（m，取全程最大；
  * 匀速直线 / 匀速绕圈 = 0；每 tick 一跳 = 2/3 × 跳的；一帧弹出去下一帧弹回来 = 1/3 × 弹的）。lumpN = 超过 2 cm 的块·tick 数。
  * 环境变量 TR5_LIVE（开发对比用）= 按原来的渲染（每帧拿插值的输入现摆、车身按这一刻的位姿）量。
  */
 final double[] frameLump = new double[2];
 final int[] lumpN = new int[2];
 String lumpDbg = "";
 double[][] lumpPrev = new double[2][], lumpTick = new double[2][];
 double[][] lumpMax = new double[2][], lumpSum = new double[2][];
 final int[] lumpCnt = new int[2];
 /** drawUnwind 记快照时的排架（A = 上一 tick、B = 这一 tick；snapOf = 记的是哪一条链）。 */
 double[][] snapFrA = new double[2][], snapFrB = new double[2][];
 TrackUnwind[] snapOf = new TrackUnwind[2];
 static final boolean LIVE_FRAMES = System.getenv("TR5_LIVE") != null;
 void frameCont(int s) {
  TrackUnwind u = unw[s];
  if (u == null || thrown[s] != null || u.state() == TrackUnwind.NONE || u.state() == TrackUnwind.DONE || solved == null || snapOf[s] != u) { lumpPrev[s] = null; lumpTick[s] = null; lumpCnt[s] = 0; return; }
  int k = (int) (step % 3);
  double[] us = new double[N]; boolean[] lost = new boolean[N];
  TrackLoop lp = rowLoop(s, us, lost);
  rowGeom(u, us, lost, s);
  int n = u.plates;
  double[] ys = new double[n], zs = new double[n], rots = new double[n], wd = new double[6 * n];
  int[] sl = new int[n];
  double[] fr;
  if (LIVE_FRAMES) {
   // 原来：这一刻的车身位姿、f = 这一 tick 里第几步 / 3（tick 帧 k = 0 measureDraw 刚按同一位姿 refloor 过）
   fr = rowFrame(s, solved);
   if (k != 0) u.refloor(lp, fr, chainProbe(s));
   u.layout(lp, k == 0 ? 1.0 : k / 3.0, fr, ys, zs, rots, sl, wd);
  } else {
   double f = k / 3.0;
   double[] fa = snapFrA[s] == null || u.snapshots() < 2 ? snapFrB[s] : snapFrA[s], fb = snapFrB[s];
   fr = new double[9];
   for (int i = 0; i < 9; i++) fr[i] = fa[i] + (fb[i] - fa[i]) * f;
   u.render(lp, f, fr, ys, zs, rots, sl, wd);
  }
  double[][] P = plateFrames(u, fr, ys, zs, rots, sl, wd);
  double[] cur = new double[3 * n];
  for (int j = 0; j < n; j++) { cur[3 * j] = P[j][0]; cur[3 * j + 1] = P[j][1]; cur[3 * j + 2] = P[j][2]; }
  if (lumpPrev[s] != null && lumpPrev[s].length == cur.length) {
   if (lumpMax[s] == null || lumpMax[s].length != n) { lumpMax[s] = new double[n]; lumpSum[s] = new double[n]; lumpCnt[s] = 0; }
   for (int j = 0; j < n; j++) {
    double d = Math.sqrt(sq(cur[3 * j] - lumpPrev[s][3 * j]) + sq(cur[3 * j + 1] - lumpPrev[s][3 * j + 1]) + sq(cur[3 * j + 2] - lumpPrev[s][3 * j + 2]));
    lumpMax[s][j] = Math.max(lumpMax[s][j], d);
    lumpSum[s][j] += d;
   }
   lumpCnt[s]++;
   if (k == 0 && lumpCnt[s] == 3 && lumpTick[s] != null && lumpTick[s].length == cur.length) {
    for (int j = 0; j < n; j++) {
     double dt = Math.sqrt(sq(cur[3 * j] - lumpTick[s][3 * j]) + sq(cur[3 * j + 1] - lumpTick[s][3 * j + 1]) + sq(cur[3 * j + 2] - lumpTick[s][3 * j + 2]));
     double lump = lumpMax[s][j] - lumpSum[s][j] / 3.0;
     if (lump > 0.02) lumpN[s]++;
     if (lump > frameLump[s]) { frameLump[s] = lump; lumpDbg = String.format(java.util.Locale.ROOT, "lump s=%d j=%d type=%d lump=%.3f path=%.3f tick=%.3f t=%.2f", s, j, (int) P[j][12], lump, lumpSum[s][j], dt, step * DT); }
    }
   }
  }
  if (k == 0) {
   lumpTick[s] = cur;
   if (lumpMax[s] != null) { java.util.Arrays.fill(lumpMax[s], 0.0); java.util.Arrays.fill(lumpSum[s], 0.0); }
   lumpCnt[s] = 0;
  }
  lumpPrev[s] = cur;
 }
 /**
  * C R4 不粘轮（协调口径 10-30）：链头过了还在的那只端轮的顶（{@link TrackUnwind#pastTop}：上段没有链再拉着它）起第 2 tick 开始，这一段
  * 还按环带摆（ON_LOOP）的块数；clingMax = 每帧最大（应为 0：剩下那截从轮上滚落 / 滑落，不贴着轮子跟着转）。
  */
 final int[] clingMax = new int[3];
 final int[][] clingT = new int[3][2];
 void clingStep(int s, TrackUnwind u, int[] sl) {
  int n = u.plates, a = u.frontPlates(), b = n - u.rearPlates();
  for (int e = 0; e < 2; e++) {
   if (u.state() != TrackUnwind.LAYING || !u.pastTop(e)) { clingT[s][e] = 0; continue; }
   if (++clingT[s][e] < 3) continue;
   int lo = e == 0 ? 0 : b + u.laidRear(), hi = e == 0 ? a - u.laidFront() : n, c = 0;
   for (int j = lo; j < hi; j++) if (sl[j] == TrackUnwind.ON_LOOP) c++;
   clingMax[s] = Math.max(clingMax[s], c);
  }
 }
 /**
  * TR-5 第 s 侧断带：链上每块按 TrackUnwind.layout（渲染器 TrackUnwindView 同一份代码）摆——还在车上的按环带、挂在车和地之间的与铺下的按
  * 世界坐标；同样查穿深；每帧量整条链（chainFrame）；光负重轮压链条。
  */
 void drawUnwind(int s, WheelBodyState b) {
  TrackUnwind u = unw[s];
  double[] us = new double[N]; boolean[] lost = new boolean[N];
  TrackLoop lp = rowLoop(s, us, lost);
  rowGeom(u, us, lost, s);
  int n = u.plates;
  double[] ys = new double[n], zs = new double[n], rots = new double[n], wd = new double[6 * n];
  int[] sl = new int[n];
  double[] fr = rowFrame(s, b);
  u.refloor(lp, fr, chainProbe(s));
  u.layout(lp, 1.0, fr, ys, zs, rots, sl, wd);
  // C R9 同客户端 TrackUnwindView.tick：这一 tick 的画面记下（frameCont 按渲染器每帧在两份之间插值）
  u.snapshot(fr, ys, zs, rots, sl, wd);
  snapFrA[s] = snapOf[s] == u ? snapFrB[s] : null; snapFrB[s] = fr; snapOf[s] = u;
  // C R11 硬铺（PBD 落了 1.4 s 还没落定）次数
  forcedLay[s] = Math.max(forcedLay[s], u.forcedLays());
  goneWrap += goneArc(s, us, ys, zs, sl, n);
  clingStep(s, u, sl);
  double[][] P = plateFrames(u, fr, ys, zs, rots, sl, wd);
  trackJumps(s, u, P, sl);
  viewStep(s, u, P, fr);
  chainFrame(s, u, P, sl, fr);
  airSag(s, u, P, sl);
  if (prec != null) { demoRow[s] = packRow(ys, zs, rots, sl, n); demoLaid(s, u.layer(), sl, wd); }
  WheelVec rear = anchors[s * N + N - 1];
  double half = TrackPose.beltWidth(kind) * 16.0 / 2.0 - 0.5, thick = TrackPose.beltPx(kind) / 2.0 + 0.25;
  TrackChainLayer L = u.layer();
  for (int k = 0; k < n; k++) {
   if (sl[k] >= 0) { int i = sl[k]; drawPlate(L.x(i), L.y(i), L.z(i), L.headX(i), L.headZ(i), L.pitch(i), s, k); continue; }
   if (sl[k] == TrackUnwind.SPAN) { drawPlate(wd[6 * k], wd[6 * k + 1], wd[6 * k + 2], wd[6 * k + 3], wd[6 * k + 4], wd[6 * k + 5], s, k); continue; }
   double th = rots[k], ny = -Math.cos(th), nz = -Math.sin(th), ty = -Math.sin(th), tz = Math.cos(th);
   for (int e = -1; e <= 1; e++) for (int l = -1; l <= 1; l++) {
    double py = ys[k] + ny * thick + ty * e * 1.8, pz = zs[k] + nz * thick + tz * e * 1.8;
    WheelVec w = b.toWorld(new WheelVec(rear.x + l * half / 16.0, TrackPose.gearBase(BY, trackDropPx) + py / 16.0, rear.z + pz / 16.0));
    double d = depthAt(w);
    if (d > drawPen) {
     drawPen = d; drawAt = step * DT; drawWhere = 500 + 100 * s + Math.min(99, k);
     drawDbg = String.format(java.util.Locale.ROOT, "unwind s=%d k=%d st=%d link=(%.2f,%.2f,%.3f) pt=(%.3f,%.3f,%.3f) h=%.3f", s, k, u.state(), ys[k], zs[k], th, w.x, w.y, w.z, terrain.h(w.x, w.z));
    }
   }
  }
  if (u.state() >= TrackUnwind.LAYING) wheelsOnChain(s, b, true);
 }
 /**
  * 链上每块画出来的位姿（世界）：{板心 x y z, 沿板 +s 单位向量 3, 上表面法向 3（车上的板 = 朝轮子那面）, 横向 3, 类别（0 铺下 / 1 挂在车和地之间 /
  * 2 车上）}。车上的按环带坐标经排架换（横向 = U × B）。
  */
 double[][] plateFrames(TrackUnwind u, double[] fr, double[] ys, double[] zs, double[] rots, int[] sl, double[] wd) {
  int n = u.plates;
  double[][] P = new double[n][13];
  TrackChainLayer L = u.layer();
  double lx = fr[4] * fr[8] - fr[5] * fr[7], ly = fr[5] * fr[6] - fr[3] * fr[8], lz = fr[3] * fr[7] - fr[4] * fr[6], ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
  for (int j = 0; j < n; j++) {
   double[] q = P[j];
   if (sl[j] >= 0 || sl[j] == TrackUnwind.SPAN) {
    int i = sl[j];
    double x = i >= 0 ? L.x(i) : wd[6 * j], y = i >= 0 ? L.y(i) : wd[6 * j + 1], z = i >= 0 ? L.z(i) : wd[6 * j + 2];
    double hx = i >= 0 ? L.headX(i) : wd[6 * j + 3], hz = i >= 0 ? L.headZ(i) : wd[6 * j + 4], pt = i >= 0 ? L.pitch(i) : wd[6 * j + 5];
    double c = Math.cos(pt), sn = Math.sin(pt);
    double[] v = {x, y, z, hx * c, sn, hz * c, -hx * sn, c, -hz * sn, -hz, 0, hx, i >= 0 ? 0 : 1};
    System.arraycopy(v, 0, q, 0, 13);
   } else {
    double ty = -Math.sin(rots[j]), tz = Math.cos(rots[j]), uy = Math.cos(rots[j]), uz = Math.sin(rots[j]);
    q[0] = fr[0] + (fr[3] * ys[j] + fr[6] * zs[j]) / 16.0; q[1] = fr[1] + (fr[4] * ys[j] + fr[7] * zs[j]) / 16.0; q[2] = fr[2] + (fr[5] * ys[j] + fr[8] * zs[j]) / 16.0;
    q[3] = fr[3] * ty + fr[6] * tz; q[4] = fr[4] * ty + fr[7] * tz; q[5] = fr[5] * ty + fr[8] * tz;
    q[6] = fr[3] * uy + fr[6] * uz; q[7] = fr[4] * uy + fr[7] * uz; q[8] = fr[5] * uy + fr[8] * uz;
    q[9] = lx / ll; q[10] = ly / ll; q[11] = lz / ll; q[12] = 2;
   }
  }
  return P;
 }
 /**
  * TR-5 画面不瞬移（每 tick 一次）：链上每块画出来的世界位置。hangJump = 两 tick 都没定住（车上 / 挂着）的板一 tick 挪了多远（最大）；
  * layJump = 从没定住变成铺下那一 tick 挪了多远；laidJump = 已铺的板后来又动了多远（直着开应为 0；转弯时被车拖着横滑）。
  */
 /** 下标 = 侧（0 / 1 = 物理里那一侧，2 = 场景另建的客户端那份）。 */
 final double[] hangJ = new double[3], layJ = new double[3], laidJ = new double[3];
 String hangDbg = "", laidDbg = "";
 double hangJump() { return Math.max(hangJ[0], hangJ[1]); }
 double layJump() { return Math.max(layJ[0], layJ[1]); }
 double laidJump() { return Math.max(laidJ[0], laidJ[1]); }
 final double[][] jumpPrev = new double[3][];
 final boolean[][] jumpLaid = new boolean[3][];
 final TrackUnwind[] jumpU = new TrackUnwind[3];
 final boolean[][] jumpFly = new boolean[3][];
 void trackJumps(int s, TrackUnwind u, double[][] P, int[] sl) {
  int n = u.plates;
  boolean first = jumpU[s] != u || jumpPrev[s] == null || jumpPrev[s].length != 3 * n;
  if (first) { jumpU[s] = u; jumpPrev[s] = new double[3 * n]; jumpLaid[s] = new boolean[n]; }
  for (int j = 0; j < n; j++) {
   double wx = P[j][0], wy = P[j][1], wz = P[j][2];
   double[] q = jumpPrev[s];
   if (!first) {
    double d = Math.sqrt((wx - q[3 * j]) * (wx - q[3 * j]) + (wy - q[3 * j + 1]) * (wy - q[3 * j + 1]) + (wz - q[3 * j + 2]) * (wz - q[3 * j + 2]));
    // C R10 协调定：空中落着的板（PBD）不按挂着的 0.35 m 封顶，按物理上限量（viewStep 的 fallRel）
    if (sl[j] < 0 && u.freeFlight(j) && jumpFly[s] != null && jumpFly[s].length == n && jumpFly[s][j]) { }
    else if (sl[j] < 0) { if (d > hangJ[s]) hangDbg = String.format(java.util.Locale.ROOT, "hang s=%d j=%d type=%d d=%.3f t=%.2f to=(%.3f,%.3f,%.3f)", s, j, sl[j], d, step * DT, wx, wy, wz); hangJ[s] = Math.max(hangJ[s], d); }
    else if (!jumpLaid[s][j]) layJ[s] = Math.max(layJ[s], d);
    else { if (d > laidJ[s]) laidDbg = String.format(java.util.Locale.ROOT, "laid s=%d j=%d d=%.4f t=%.2f at=(%.3f,%.3f,%.3f)", s, j, d, step * DT, wx, wy, wz); laidJ[s] = Math.max(laidJ[s], d); }
   }
   q[3 * j] = wx; q[3 * j + 1] = wy; q[3 * j + 2] = wz;
   jumpLaid[s][j] = sl[j] >= 0;
  }
  if (jumpFly[s] == null || jumpFly[s].length != n) jumpFly[s] = new boolean[n];
  for (int j = 0; j < n; j++) jumpFly[s][j] = u.freeFlight(j);
 }
 /**
  * TR-5 客户端画面同式（TrackUnwindView：refloor → layout → 每块画出来）：每 tick 一帧，任何一块（车上 / 挂着 / 铺下）显示出来的世界位置
  * 一 tick 最多挪多远（viewJ，下标同 trackJumps）。
  * R3 按车速量（jumpRel）：这一 tick 车走的（这一排两头那两点挪得多的那个 vd）→ 一块最多挪 max(0.15, 2 vd + 4 m/s × 0.05)：车上的板跟着车走 vd、
  * 再顺着环带往外送（送链限速 = 车沿车头走的 + TrackUnwind.FEED_FALL 4 m/s × dt），掉下去的板按 4 m/s 落；比值 = 挪的 / 这个上限（≤ 1）。
  */
 final double[] viewJ = new double[3], jumpRel = new double[3], fallRel = new double[3];
 final boolean[][] viewFly = new boolean[3][];
 final int[] forcedLay = new int[3];
 String fallDbg = "";
 final double[][] viewPrev = new double[3][], viewFr = new double[3][];
 final TrackUnwind[] viewU = new TrackUnwind[3];
 String relDbg = "";
 void viewStep(int s, TrackUnwind u, double[][] P, double[] fr) {
  int n = u.plates;
  boolean first = viewU[s] != u || viewPrev[s] == null || viewPrev[s].length != 3 * n;
  if (first) { viewU[s] = u; viewPrev[s] = new double[3 * n]; }
  double vd = 0;
  if (viewFr[s] != null) for (int e = 0; e < 2; e++) {
   double z = e == 0 ? 0.0 : -16.0 * (N - 1), dx = fr[0] - viewFr[s][0] + (fr[6] - viewFr[s][6]) * z / 16.0, dy = fr[1] - viewFr[s][1] + (fr[7] - viewFr[s][7]) * z / 16.0,
     dz = fr[2] - viewFr[s][2] + (fr[8] - viewFr[s][8]) * z / 16.0;
   vd = Math.max(vd, Math.sqrt(dx * dx + dy * dy + dz * dz));
  }
  double allow = Math.max(0.15, 2.0 * vd + 4.0 * 0.05);
  double[] q = viewPrev[s];
  for (int j = 0; j < n; j++) {
   double wx = P[j][0], wy = P[j][1], wz = P[j][2];
   if (!first) {
    double d = Math.sqrt((wx - q[3 * j]) * (wx - q[3 * j]) + (wy - q[3 * j + 1]) * (wy - q[3 * j + 1]) + (wz - q[3 * j + 2]) * (wz - q[3 * j + 2]));
    // C R11 协调定：空中落着的板（PBD，离开车、还没铺下；上一 tick 也在空中）一 tick 挪的 ≤ 车这一 tick 走的 + (√(2 g H) + 1.0 m/s) × dt + 1 cm，
    // H = 这一段离开车以来任一个销落下得最多的（连着的链会被甩鞭的那截拽得比自己那点自由落体还快）；刚离开车那一 tick 照旧按挂着的封顶
    if (u.freeFlight(j) && viewFly[s] != null && viewFly[s].length == n && viewFly[s][j]) {
     double fall = Math.max(0.0, u.fallDrop(j)), bound = vd + (Math.sqrt(2.0 * WheelTuning.G * fall) + 1.0) * 0.05 + 0.01;
     if (d / bound > fallRel[s]) { fallRel[s] = d / bound; fallDbg = String.format(java.util.Locale.ROOT, "fall s=%d j=%d d=%.3f bound=%.3f fall=%.3f vd=%.3f t=%.2f", s, j, d, bound, fall, vd, step * DT); }
     q[3 * j] = wx; q[3 * j + 1] = wy; q[3 * j + 2] = wz;
     continue;
    }
    viewJ[s] = Math.max(viewJ[s], d);
    if (d / allow > jumpRel[s]) { jumpRel[s] = d / allow; relDbg = String.format(java.util.Locale.ROOT, "rel s=%d j=%d type=%d d=%.3f vd=%.3f t=%.2f", s, j, (int) P[j][12], d, vd, step * DT); }
   }
   q[3 * j] = wx; q[3 * j + 1] = wy; q[3 * j + 2] = wz;
  }
  if (viewFly[s] == null || viewFly[s].length != n) viewFly[s] = new boolean[n];
  for (int j = 0; j < n; j++) viewFly[s][j] = u.freeFlight(j);
  viewFr[s] = fr.clone();
 }
 /**
  * TR-5 每帧整条链（下标同 trackJumps，取全程最大）：
  * linkMax = 链上相邻两块板心三维距离 / 节距（一条链：≤ 1.05）；jointMax = 前一块 +s 端销到后一块 −s 端销 / 节距；
  * yawMax = 相邻两块横向（销轴）水平投影夹角 °（不分正反：上下折回不算）；overMax = 不相邻两块板体互相插进去 m（车上 / 挂着 / 铺下都算）；
  * floatMax = 铺下的板离下面支承 m（竖着靠墙的下端邻块贴着也算）；tiltMax = 铺下 / 挂着的板最大 |俯仰| rad；
  * crossMax = 铺下 / 挂着的两块不相邻板水平脚印叠在一起（上下 0.35 m 内）时的最大夹角 °（折回叠铺 ≈ 0，另一段横穿过去 = 交叉）；
  * tailBad = 自由端在摆（断头）时端头销比里面那个销高 2 cm 以上、又没搭在地面 / 链条上（横着悬在半空）的帧数。
  */
 final double[] linkMax = new double[3], jointMax = new double[3], yawMax = new double[3], overMax = new double[3], floatMax = new double[3],
   tiltMax = new double[3], crossMax = new double[3], tailBad = new double[3];
 String frameDbg = "", overDbg = "", floatDbg = "";
 /** 车走过的排中线（每帧排架原点 + 车尾方向水平分量）：铺下的板离走过的路多远（laneOff）。 */
 final List<double[]> lane = new ArrayList<>();
 void chainFrame(int s, TrackUnwind u, double[][] P, int[] sl, double[] fr) {
  int n = u.plates;
  double p = u.plateStep() / 16.0, hp = p / 2.0;
  TrackChainLayer L = u.layer();
  double bl = Math.sqrt(fr[6] * fr[6] + fr[8] * fr[8]);
  if (s < 2 && bl > 1e-6) lane.add(new double[]{fr[0], fr[2], fr[6] / bl, fr[8] / bl});
  String env = System.getenv("TR5_SNAP");
  if (env != null && snapTag != null && env.equals(snapTag + "_" + kind.id + "_" + s) && step % snapEvery() == 0 && step * DT >= snapFrom() && step * DT <= snapTo()) System.out.println(String.format(java.util.Locale.ROOT, "S %.2f %.3f %.3f %.3f %.3f%s", step * DT, fr[0], fr[2], fr[6], fr[8], snap(u, P, sl)));
  for (int j = 0; j + 1 < n; j++) {
   double[] a = P[j], c = P[j + 1];
   double d = Math.sqrt(sq(a[0] - c[0]) + sq(a[1] - c[1]) + sq(a[2] - c[2])) / p;
   if (d > linkMax[s]) { linkMax[s] = d; linkSnap = snap(u, P, sl); frameDbg = String.format(java.util.Locale.ROOT, "link s=%d j=%d types=%d/%d d=%.3f st=%d t=%.2f", s, j, (int) a[12], (int) c[12], d, u.state(), step * DT); }
   double g = Math.sqrt(sq(a[0] + a[3] * hp - c[0] + c[3] * hp) + sq(a[1] + a[4] * hp - c[1] + c[4] * hp) + sq(a[2] + a[5] * hp - c[2] + c[5] * hp)) / p;
   jointMax[s] = Math.max(jointMax[s], g);
   double yd = yawDeg(a, c);
   if (yd > yawMax[s]) { yawMax[s] = yd; yawDbg = String.format(java.util.Locale.ROOT, "yaw s=%d j=%d types=%d/%d yaw=%.2f t=%.2f", s, j, (int) a[12], (int) c[12], yd, step * DT); yawSnap = snap(u, P, sl); }
  }
  for (int j = 0; j < n; j++) {
   double[] a = P[j];
   if (a[12] < 2) tiltMax[s] = Math.max(tiltMax[s], Math.abs(Math.asin(Math.max(-1, Math.min(1, a[4])))));
   for (int k = j + 2; k < n; k++) {
    double[] c = P[k];
    if (Math.abs(a[0] - c[0]) > 0.8 || Math.abs(a[2] - c[2]) > 0.8 || Math.abs(a[1] - c[1]) > 0.8) continue;
    double o = Math.max(boxPenF(L, a, c), boxPenF(L, c, a));
    if (o > overMax[s]) { overMax[s] = o; overSnap = snap(u, P, sl); overDbg = String.format(java.util.Locale.ROOT, "over s=%d j=%d k=%d types=%d/%d o=%.3f t=%.2f a=(%.3f,%.3f,%.3f) c=(%.3f,%.3f,%.3f) tail=%b/%b", s, j, k, (int) a[12], (int) c[12], o, step * DT, a[0], a[1], a[2], c[0], c[1], c[2], u.tailActive(0), u.tailActive(1)); }
    if (a[12] < 2 && c[12] < 2 && Math.abs(a[1] - c[1]) < 0.35 && footOverlap(L, a, c)) crossMax[s] = Math.max(crossMax[s], yawDeg(a, c));
   }
  }
  // 铺下的板贴着支承（同 chainQuality 悬空：沿板 9 处 × 横向 3 处，邻块收窄也算；竖着的下端邻块贴着也算）
  double[] near = new double[n];
  boolean[] ok = new boolean[n];
  for (int j = 0; j < n; j++) {
   int i = sl[j];
   if (i < 0) { ok[j] = true; continue; }
   near[j] = supportGap(L, i, j);
   ok[j] = near[j] <= 0.02;
  }
  for (boolean ch = true; ch; ) {
   ch = false;
   for (int j = 0; j < n; j++) {
    int i = sl[j];
    if (ok[j] || i < 0 || Math.abs(L.pitch(i)) < 0.6) continue;
    // 竖着的板：下端那头的邻块贴着地（或还挂着、连到车上 / 挂着那截）就算连着
    int lo = L.pitch(i) > 0 ? j - 1 : j + 1;
    if (lo >= 0 && lo < n && ok[lo]) { ok[j] = true; ch = true; }
   }
  }
  hangTail(L, sl, n, ok, step * DT);
  for (int j = 0; j < n; j++) if (!ok[j] && near[j] > floatMax[s]) {
   floatMax[s] = near[j];
   int i = sl[j];
   floatDbg = String.format(java.util.Locale.ROOT, "float s=%d j=%d t=%.2f c=(%.3f,%.3f,%.3f) pitch=%.3f near=%.3f laid=%d/%d", s, j, step * DT, L.x(i), L.y(i), L.z(i), L.pitch(i), near[j], u.laidFront(), u.laidRear());
  }
  // 断头：端头不横着悬在半空——往下垂（端头不高过里面那个销 2 cm）、还在往下掉，或断头上有销搭在轮子 / 地面 / 链条上（搭在负重轮顶上、
  // 端头伸过两个轮子之间的空当也算搭着）
  for (int e = 0; e < 2; e++) {
   if (!u.tailActive(e)) continue;
   int j = e == 0 ? 0 : n - 1;
   double[] a = P[j];
   double sg = e == 0 ? -1 : 1;
   double fx = a[0] + sg * a[3] * hp, fy = a[1] + sg * a[4] * hp, fz = a[2] + sg * a[5] * hp, iy = a[1] - sg * a[4] * hp;
   boolean falling = tailPrev[s][e] - fy > 0.002;
   tailPrev[s][e] = fy;
   if (fy <= iy + 0.02 || falling) continue;
   boolean rest = false;
   for (int q = 0; q < TrackUnwind.TAIL && !rest; q++) {
    double[] b = P[e == 0 ? q : n - 1 - q];
    for (int m = -1; m <= 1 && !rest; m += 2) {
     double px = b[0] + m * b[3] * hp, py = b[1] + m * b[4] * hp, pz = b[2] + m * b[5] * hp;
     double gr = terrain.h(px, pz), ct = L.top(px, pz, 0.01, -1);
     if (ct > gr) gr = ct;
     double dxw = px - fr[0], dyw = py - fr[1], dzw = pz - fr[2];
     double wg = wheelGapPx(s, 16.0 * (dxw * fr[3] + dyw * fr[4] + dzw * fr[5]), 16.0 * (dxw * fr[6] + dyw * fr[7] + dzw * fr[8]));
     rest = wg <= 0.6 || py - gr - L.bottomOff <= 0.03;
    }
   }
   if (!rest) { tailBad[s]++; if (tailBad[s] < 4) System.out.println(String.format(java.util.Locale.ROOT, "D tailbad s=%d e=%d t=%.2f free=(%.3f,%.3f,%.3f) innerY=%.3f", s, e, step * DT, fx, fy, fz, iy)); }
  }
 }
 static double sq(double v) { return v * v; }
 /** 调试快照（环境变量 TR5_SNAP = 场景标签_种类_侧；TR5_SNAP_EVERY 步、TR5_SNAP_FROM / TR5_SNAP_TO 秒）。 */
 static int snapEvery() { String v = System.getenv("TR5_SNAP_EVERY"); return v == null ? 15 : Integer.parseInt(v); }
 static double snapFrom() { String v = System.getenv("TR5_SNAP_FROM"); return v == null ? 0 : Double.parseDouble(v); }
 static double snapTo() { String v = System.getenv("TR5_SNAP_TO"); return v == null ? 1e9 : Double.parseDouble(v); }
 String overSnap = "", linkSnap = "", yawSnap = "", yawDbg = "", snapTag = null;
 final double[][] tailPrev = new double[3][2];
 /** 调试：这一帧整条链每块 j:类别:板心 x,y,z:走向角。 */
 static String snap(TrackUnwind u, double[][] P, int[] sl) {
  StringBuilder sb = new StringBuilder();
  for (int j = 0; j < P.length; j++) sb.append(String.format(java.util.Locale.ROOT, " %d:%d:%.3f,%.3f,%.3f:%.2f:%.2f", j, (int) P[j][12], P[j][0], P[j][1], P[j][2], Math.toDegrees(Math.atan2(P[j][4], Math.hypot(P[j][3], P[j][5]))), Math.toDegrees(Math.atan2(P[j][3], P[j][5]))));
  return sb.toString() + " laid=" + u.laidFront() + "/" + u.laidRear();
 }
 /** 环带坐标 (y, z) px 那一点离这一排轮子（负重轮 / 诱导轮 / 主动轮外圈 + 半个板厚，同 TrackUnwind 断头碰撞）最近多远 px（搭在轮上 ≈ 0）。 */
 double wheelGapPx(int s, double y, double z) {
  double[] us = new double[N]; boolean[] lost = new boolean[N];
  rowLoop(s < 2 ? s : 1, us, lost);
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  double liftF = TrackPose.endLift(kind, pr[0], us[0], skirt), liftR = TrackPose.endLift(kind, pr[0], us[N - 1], skirt);
  double rr = TrackPose.roadRadius(kind) * 16.0 + TrackPose.beltPx(kind) / 2.0, best = 1e9;
  if (N > 1) {
   for (int i = 0; i < N; i++) {
    boolean wheel = i > 0 && i < N - 1 || TrackPose.endRoad(kind, i == 0, TrackPose.loopDy(pr[0], trackDropPx), pr[1]);
    if (wheel && !lost[i]) best = Math.min(best, Math.hypot(z + 16.0 * (N - 1 - i), y - TrackPose.HUB_Y - us[i]) - rr);
   }
   best = Math.min(best, Math.hypot(z + 16.0 * (N - 1) + pr[1], y - TrackPose.idlerY(kind) - TrackPose.loopDy(pr[0], trackDropPx) - liftF) - TrackPose.idlerRho(kind));
   best = Math.min(best, Math.hypot(z - pr[1], y - TrackPose.sprocketY(kind) - TrackPose.loopDy(pr[0], trackDropPx) - liftR) - TrackPose.sprocketRho(kind));
  } else {
   best = Math.hypot(z, y - TrackPose.singleCentre(kind, us[0])) - TrackPose.sprocketRho(kind);
  }
  return best;
 }
 /** 两块横向（销轴）水平投影夹角 °（不分正反）。 */
 static double yawDeg(double[] a, double[] c) {
  double ax = a[9], az = a[11], cx = c[9], cz = c[11], al = Math.sqrt(ax * ax + az * az), cl = Math.sqrt(cx * cx + cz * cz);
  if (al < 1e-6 || cl < 1e-6) return 0;
  return Math.toDegrees(Math.acos(Math.min(1.0, Math.abs(ax * cx + az * cz) / (al * cl))));
 }
 /** 板 a 的板体采样点（沿板 3 × 横向 3 × 厚度 3）插进板 c 板体（长宽各收 1 cm）最深多少 m（plateFrames 位姿，同 boxPen）。 */
 static double boxPenF(TrackChainLayer L, double[] a, double[] c) {
  double hl = L.halfLen - 0.01, hw = L.halfWidth - 0.01, best = 0;
  for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) for (int m = -1; m <= 1; m++) {
   double ft = 0.9 * L.halfLen * i, fl = 0.9 * L.halfWidth * k, fn = m < 0 ? -0.8 * L.bottomOff : m > 0 ? 0.8 * L.topOff : 0.0;
   double px = a[0] + a[3] * ft + a[9] * fl + a[6] * fn - c[0], py = a[1] + a[4] * ft + a[10] * fl + a[7] * fn - c[1], pz = a[2] + a[5] * ft + a[11] * fl + a[8] * fn - c[2];
   double dt = px * c[3] + py * c[4] + pz * c[5], dl = px * c[9] + py * c[10] + pz * c[11], dn = px * c[6] + py * c[7] + pz * c[8];
   double d = Math.min(Math.min(hl - Math.abs(dt), hw - Math.abs(dl)), Math.min(L.topOff - dn, dn + L.bottomOff));
   if (d > best) best = d;
  }
  return best;
 }
 /** 两块板的水平脚印（矩形：沿板半长 × cos 俯仰、半宽）叠不叠（分离轴）。 */
 static boolean footOverlap(TrackChainLayer L, double[] a, double[] c) {
  double[][] ax = new double[4][];
  double[] ha = new double[2], hc = new double[2];
  double[][] fa = foot(L, a, ha), fc = foot(L, c, hc);
  ax[0] = fa[0]; ax[1] = fa[1]; ax[2] = fc[0]; ax[3] = fc[1];
  double dx = c[0] - a[0], dz = c[2] - a[2];
  for (double[] v : ax) {
   double ra = ha[0] * Math.abs(fa[0][0] * v[0] + fa[0][1] * v[1]) + ha[1] * Math.abs(fa[1][0] * v[0] + fa[1][1] * v[1]);
   double rc = hc[0] * Math.abs(fc[0][0] * v[0] + fc[0][1] * v[1]) + hc[1] * Math.abs(fc[1][0] * v[0] + fc[1][1] * v[1]);
   if (Math.abs(dx * v[0] + dz * v[1]) > ra + rc) return false;
  }
  return true;
 }
 static double[][] foot(TrackChainLayer L, double[] a, double[] h) {
  double tx = a[3], tz = a[5], tl = Math.sqrt(tx * tx + tz * tz), lx = a[9], lz = a[11], ll = Math.sqrt(lx * lx + lz * lz);
  if (tl < 1e-6) { tx = -lz; tz = lx; tl = ll; }
  h[0] = L.halfLen * tl * 0.95; h[1] = L.halfWidth * 0.95;
  return new double[][]{{tx / tl, tz / tl}, {lx / ll, lz / ll}};
 }
 /**
  * 铺下的第 i 块（链上 j）离下面支承（方块 / 层里别的板，邻块收窄 3 cm 也算）最近多少 m（沿板 9 处 × 横向 3 处取最小）。
  * C R6（协调定 10-30 ①）：两头端面 / 角也量——端面上齿尖 / 中间 / 上表面三处 × 横向三处的真实位置（斜放的板端面跟着斜）竖直离下面支承
  * （端角搭在坎沿 / 棱上算挨着）；端面那头是链上邻块的销，邻块不算支承。门 2 cm 不变，不另豁免"搭桥"。
  */
 double supportGap(TrackChainLayer L, int i, int j) {
  double c = Math.cos(L.pitch(i)), sn = Math.sin(L.pitch(i)), best = 9, w = TrackPose.sideHalf(kind);
  for (int e = -4; e <= 4; e++) {
   double f = e / 8.0 * 0.9 * TrackPose.LINK_PITCH / 16.0;
   double px = L.x(i) + L.headX(i) * c * f, pz = L.z(i) + L.headZ(i) * c * f;
   double bottom = L.y(i) + sn * f - L.bottomOff, sup = Double.NEGATIVE_INFINITY;
   for (int l = -1; l <= 1; l++) {
    double qx = px - L.headZ(i) * w * l, qz = pz + L.headX(i) * w * l;
    sup = Math.max(sup, terrain.h(qx, qz));
    double ct = L.top(qx, qz, 0.01, j, l == 0 ? 0.03 : -1.0, bottom + 0.05);
    if (ct > sup) sup = ct;
   }
   best = Math.min(best, bottom - sup);
  }
  for (int s = -1; s <= 1; s += 2) for (int m = 0; m < 3; m++) {
   double fn = m == 0 ? -L.bottomOff : m == 1 ? 0.5 * (L.topOff - L.bottomOff) : L.topOff, fa = s * L.halfLen;
   double ex = L.x(i) + L.headX(i) * (c * fa - sn * fn), ey = L.y(i) + sn * fa + c * fn, ez = L.z(i) + L.headZ(i) * (c * fa - sn * fn);
   for (int l = -1; l <= 1; l++) {
    double qx = ex - L.headZ(i) * w * l, qz = ez + L.headX(i) * w * l, sup = terrain.h(qx, qz);
    double ct = L.top(qx, qz, 0.01, j, -1.0, ey + 0.05);
    if (ct > sup) sup = ct;
    best = Math.min(best, ey - sup);
   }
  }
  return best;
 }
 /** 铺下的板（链条层）离车走过的排中线（lane：每帧排架原点 + 车尾方向，排长内）最近多少 m，取所有板里最大。 */
 double laneOff(TrackChainLayer L) {
  double worst = 0;
  for (int i = 0; i < L.count(); i++) {
   double best = 9;
   for (double[] f : lane) {
    double dx = L.x(i) - f[0], dz = L.z(i) - f[1], along = dx * f[2] + dz * f[3];
    if (along < -(N - 1) - 0.75 || along > 0.75) continue;
    best = Math.min(best, Math.abs(dz * f[2] - dx * f[3]));
   }
   // 协调口径 10-30（C R4 滑落）：车道线按最前 / 最后几帧的走向往前 / 往后延长，只量横向（端轮那头滚落下来的链落在车最后停的位置外头）
   if (best >= 9 && !lane.isEmpty()) {
    int m = lane.size();
    for (int q = 0; q < Math.min(3, m); q++) for (double[] f : new double[][]{lane.get(q), lane.get(m - 1 - q)}) {
     double dx = L.x(i) - f[0], dz = L.z(i) - f[1];
     best = Math.min(best, Math.abs(dz * f[2] - dx * f[3]));
    }
   }
   worst = Math.max(worst, best);
  }
  return worst;
 }
 /** 整条链（甩出的实体 / 铺完的层，链上顺序 = 标签）：{相邻两块板心最大距离 / 节距, 相邻两块横向最大夹角 °}。 */
 double[] chainLinks(TrackChainLayer L, double pitch) {
  double link = 0, yaw = 0;
  int m = 0;
  for (int i = 0; i < L.count(); i++) m = Math.max(m, L.tag(i) + 1);
  int[] byTag = new int[m];
  java.util.Arrays.fill(byTag, -1);
  for (int i = 0; i < L.count(); i++) byTag[L.tag(i)] = i;
  for (int j = 0; j + 1 < m; j++) {
   int i = byTag[j], k = byTag[j + 1];
   if (i < 0 || k < 0) continue;
   link = Math.max(link, Math.sqrt(sq(L.x(i) - L.x(k)) + sq(L.y(i) - L.y(k)) + sq(L.z(i) - L.z(k))) / pitch);
   double[] a = {0, 0, 0, 0, 0, 0, 0, 0, 0, -L.headZ(i), 0, L.headX(i)}, c = {0, 0, 0, 0, 0, 0, 0, 0, 0, -L.headZ(k), 0, L.headX(k)};
   yaw = Math.max(yaw, yawDeg(a, c));
  }
  return new double[]{link, yaw};
 }
 /** 铺完（甩出的实体那条，TrackUnwind.chain）：相邻两块板心最大距离 / 节距（endLink）、横向最大夹角 °（endYaw）。 */
 void endOut(String sc, TrackUnwind u) {
  double[] el = chainLinks(u.chain(), u.plateStep() / 16.0);
  out(sc, "endLink", el[0]); out(sc, "endYaw", el[1]);
 }
 /** 每帧量的整条链指标写出来（下标 = 侧；sync 场景含客户端那份 2）。 */
 void frameOut(String sc, int... sides) {
  // C R13 协调定：PBD 开着铺的是物理链——crossMax / hangPitchMin / hangLenRel / pitBridge / wallFar 不适用（check() 按它免，数照记）
  out(sc, "physical", TrackUnwind.PBD_CURL ? 1 : 0);
  double lk = 0, jt = 0, yw = 0, ov = 0, fl = 0, tl = 0, cr = 0, tb = 0;
  for (int s : sides) {
   lk = Math.max(lk, linkMax[s]); jt = Math.max(jt, jointMax[s]); yw = Math.max(yw, yawMax[s]); ov = Math.max(ov, overMax[s]);
   fl = Math.max(fl, floatMax[s]); tl = Math.max(tl, tiltMax[s]); cr = Math.max(cr, crossMax[s]); tb += tailBad[s];
  }
  double jr = 0, jm = 0;
  double fr = 0;
  for (int s : sides) { jr = Math.max(jr, jumpRel[s]); jm = Math.max(jm, viewJ[s]); fr = Math.max(fr, fallRel[s]); }
  out(sc, "fallRel", fr);
  int forced = 0;
  for (int s : sides) forced += forcedLay[s];
  out(sc, "forcedLay", forced);
  if (!fallDbg.isEmpty()) System.out.println("D " + sc + " " + fallDbg);
  out(sc, "linkMax", lk); out(sc, "jointMax", jt); out(sc, "yawMax", yw); out(sc, "overMax", ov); out(sc, "floatMax", fl);
  out(sc, "tiltMax", tl); out(sc, "crossMax", cr); out(sc, "tailBad", tb); out(sc, "jumpRel", jr); out(sc, "jumpMax", jm);
  int cl = 0;
  for (int s : sides) cl = Math.max(cl, clingMax[s]);
  out(sc, "cling", cl);
  double lu = 0;
  for (int s : sides) if (s < 2) lu = Math.max(lu, frameLump[s]);
  out(sc, "frameLump", lu);
  int ln = 0;
  for (int s : sides) if (s < 2) ln += lumpN[s];
  out(sc, "lumpN", ln);
  if (!lumpDbg.isEmpty()) System.out.println("D " + sc + " " + lumpDbg);
  out(sc, "hangTailN", hangN); out(sc, "hangPitchMin", hangPitchMin); out(sc, "hangPitchMax", hangPitchMax); out(sc, "hangLenRel", hangLenRel);
  out(sc, "hangPen", hangPen);
  if (!hangTailDbg.isEmpty()) System.out.println("D " + sc + " " + hangTailDbg);
  System.out.println("D " + sc + " frame " + frameDbg);
  System.out.println("D " + sc + " jump " + relDbg);
  System.out.println("D " + sc + " " + hangDbg);
  System.out.println("D " + sc + " " + laidDbg);
  System.out.println("D " + sc + " frame " + overDbg);
  System.out.println("D " + sc + " snap" + overSnap);
  System.out.println("D " + sc + " linksnap" + linkSnap);
  System.out.println("D " + sc + " " + yawDbg);
  System.out.println("D " + sc + " yawsnap" + yawSnap);
  System.out.println("D " + sc + " frame " + floatDbg);
 }
 /**
  * C R5（协调口径 10-30 ③）：链头吊在支承边那一截按"挂着"、不按悬空算，须同时满足——只是自由端那一截（从链头起连着的没支承的已铺板，
  * 里面紧挨着那块有支承：每块经链连到它）；每块俯仰 ≥ 60°（真垂着）且 ≤ MAX_PITCH；总长 < 落差（吊着的销 → 最低那头下面的支承，板心到齿尖
  * 平放的高）；不与别的不相邻板互插（≤ 2 cm）。满足的把 ok 置上。候选（满足与否）都记指标：块数、俯仰最小 / 最大 °、长 / 落差、互插 m。
  */
 int hangN = 0;
 double hangPitchMin = 90, hangPitchMax = 0, hangLenRel = 0, hangPen = 0;
 String hangTailDbg = "";
 void hangTail(TrackChainLayer L, int[] slot, int n, boolean[] ok, double t) {
  for (int e = 0; e < 2; e++) {
   int dir = e == 0 ? 1 : -1, j = e == 0 ? 0 : n - 1, cnt = 0;
   while (j >= 0 && j < n && slot[j] >= 0 && !ok[j]) { j += dir; cnt++; }
   if (cnt == 0 || j < 0 || j >= n || slot[j] < 0) continue;
   int is = slot[j], it = slot[j - dir];
   // 吊着最里面那块离有支承那块近的那头 = 吊着的销
   double c = Math.cos(L.pitch(it)) * L.halfLen, sn = Math.sin(L.pitch(it)) * L.halfLen;
   double ax = L.x(it) + L.headX(it) * c, ay = L.y(it) + sn, az = L.z(it) + L.headZ(it) * c;
   double bx = L.x(it) - L.headX(it) * c, by = L.y(it) - sn, bz = L.z(it) - L.headZ(it) * c;
   boolean aIn = Math.pow(ax - L.x(is), 2) + Math.pow(az - L.z(is), 2) + Math.pow(ay - L.y(is), 2)
     <= Math.pow(bx - L.x(is), 2) + Math.pow(bz - L.z(is), 2) + Math.pow(by - L.y(is), 2);
   double topY = aIn ? ay : by, lowY = Double.POSITIVE_INFINITY, lowX = 0, lowZ = 0, pmin = 90, pmax = 0, pen = 0;
   int jLow = j - dir;
   for (int q = j - dir, k = 0; k < cnt; q -= dir, k++) {
    int i = slot[q];
    double cq = Math.cos(L.pitch(i)) * L.halfLen, sq = Math.sin(L.pitch(i)) * L.halfLen, pd = Math.toDegrees(Math.abs(L.pitch(i)));
    pmin = Math.min(pmin, pd);
    pmax = Math.max(pmax, pd);
    for (int f = -1; f <= 1; f += 2) {
     double ey = L.y(i) + f * sq;
     if (ey < lowY) { lowY = ey; lowX = L.x(i) + f * L.headX(i) * cq; lowZ = L.z(i) + f * L.headZ(i) * cq; jLow = q; }
    }
    for (int q2 = 0; q2 < n; q2++) {
     if (slot[q2] < 0 || Math.abs(q2 - q) < 2) continue;
     pen = Math.max(pen, Math.max(boxPen(L, i, slot[q2]), boxPen(L, slot[q2], i)));
    }
   }
   double sup = terrain.h(lowX, lowZ), ct = L.top(lowX, lowZ, 0.01, jLow, -1.0, lowY);
   if (ct > sup) sup = ct;
   double drop = topY - (sup + L.bottomOff), len = cnt * 2.0 * L.halfLen, rel = drop > 1e-6 ? len / drop : 9.0;
   hangN = Math.max(hangN, cnt);
   hangPitchMin = Math.min(hangPitchMin, pmin);
   hangPitchMax = Math.max(hangPitchMax, pmax);
   hangLenRel = Math.max(hangLenRel, rel);
   hangPen = Math.max(hangPen, pen);
   boolean hang = pmin >= 60.0 && pmax <= Math.toDegrees(TrackChainLayer.MAX_PITCH) + 1e-6 && rel < 1.0 && pen <= 0.02;
   hangTailDbg = String.format(java.util.Locale.ROOT, "hangTail t=%.2f end=%d n=%d pitch=%.1f..%.1f len=%.3f drop=%.3f pen=%.4f hang=%b", t, e, cnt, pmin, pmax, len, drop, pen, hang);
   if (hang) for (int q = j - dir, k = 0; k < cnt; q -= dir, k++) ok[q] = true;
  }
 }
 /** TR-5 铺下的链条质量：{相邻块最大间距 m, 最大陷地 m, 最大悬空 m}（按定住先后：每块落在方块与先定住的非邻块上，同 TrackUnwind）。 */
 /** C R11 悬空：从此刻起车身离地 up m、按 (前进 vf, 竖直 vy) m/s 平移，姿态不动。 */
 boolean hoverOn = false, engineOn = false;
 WheelVec hoverP, hoverV;
 double hoverFloor;
 double[] hoverQ;
 void hover(double up, double vf, double vy) {
  hoverOn = true;
  hoverFloor = pos.y;
  hoverP = pos.add(new WheelVec(0, up, 0)); pos = hoverP;
  hoverV = fwdW().mul(vf).add(new WheelVec(0, vy, 0)); vel = hoverV;
  hoverQ = new double[]{qx, qy, qz, qw}; omega = WheelVec.ZERO;
 }
 /**
  * C R11 悬空断带（用户 10-30「悬空摧毁履带就穿帮」：链从主动轮笔直竖着垂到地、再直角平铺）：空中那截要自然下垂。每帧沿链找挂在空中、自由的板
  * （SPAN 且 TrackUnwind.freeFlight，C R12）连成的"刚性竖直段"——相邻几块都差不多竖直（偏竖直 ≤ 10°）且直（相邻两块转角 < 5°）；段的任一头往外 3 块（不论铺下 / 车上）转过 ≥ 60°
  * = 直角折。rigidDrop = 带直角折的刚性竖直段最长几块（≤ 2）；vertRun = 刚性竖直段最长几块、fold3 = 相邻 3 块（第 k 与 k+2 块）最大转角 °（数据）。
  */
 final int[] rigidDrop = new int[3], vertRun = new int[3];
 final double[] fold3 = new double[3];
 String sagDbg = "";
 void airSag(int s, TrackUnwind u, double[][] P, int[] sl) {
  int n = P.length;
  for (int j = 0; j + 2 < n; j++) {
   double c = Math.abs(P[j][3] * P[j + 2][3] + P[j][4] * P[j + 2][4] + P[j][5] * P[j + 2][5]);
   if (sl[j] < 0 || sl[j + 2] < 0) fold3[s] = Math.max(fold3[s], Math.toDegrees(Math.acos(Math.min(1.0, c))));
  }
  for (int j = 0; j < n; ) {
   // C R12 协调定：只量自由的那截（两头都不连着车：不是从轮子上绷着垂下来的）；C R16：物理链只量落定的堆（两头销都冻住），自由下落 / 挂在轮上的竖段不算
   if (sl[j] != TrackUnwind.SPAN || !u.freeFlight(j) || u.physical() && !u.settledPlate(j) || Math.abs(P[j][4]) < Math.cos(Math.toRadians(10.0))) { j++; continue; }
   int k = j;
   while (k + 1 < n && sl[k + 1] == TrackUnwind.SPAN && u.freeFlight(k + 1) && !(u.physical() && !u.settledPlate(k + 1)) && Math.abs(P[k + 1][4]) >= Math.cos(Math.toRadians(10.0))
     && Math.abs(P[k][3] * P[k + 1][3] + P[k][4] * P[k + 1][4] + P[k][5] * P[k + 1][5]) > Math.cos(Math.toRadians(5.0))) k++;
   int len = k - j + 1;
   vertRun[s] = Math.max(vertRun[s], len);
   boolean fold = false;
   for (int q = 1; q <= 3; q++) {
    if (k + q < n && Math.abs(P[k][3] * P[k + q][3] + P[k][4] * P[k + q][4] + P[k][5] * P[k + q][5]) < Math.cos(Math.toRadians(60.0))) fold = true;
    if (j - q >= 0 && Math.abs(P[j][3] * P[j - q][3] + P[j][4] * P[j - q][4] + P[j][5] * P[j - q][5]) < Math.cos(Math.toRadians(60.0))) fold = true;
   }
   if (fold && len > rigidDrop[s]) { rigidDrop[s] = len; sagDbg = String.format(java.util.Locale.ROOT, "sag s=%d j=%d..%d len=%d t=%.2f", s, j, k, len, step * DT); }
   j = k + 1;
  }
 }
 /**
  * C R16 ①：物理链的 float / floatMax 按撤冻复查（TrackUnwind.releaseTest：铺下前那一刻 / 还没铺的此刻拷一份、全部解冻、加 2 mm 确定性挪动、
  * 算 1 s，任一销最远挪多少 m；> 2 cm = 只靠冻住挂在半空）；原来的"离支承 ≤ 2 cm"记 floatSupport（数据）。另报堆高 heapH = 铺下的每块板心离
  * 正下方地面最高多少 m（只记数据，不设门）。规则铺法不动。
  */
 void physFloat(String sc, TrackUnwind u) {
  if (!u.physical()) return;
  out(sc, "freeChain", 1);
  // C R21：撤冻复查只量冻住 / 铺下的链（硬铺的照量）；还活着的（搭在车上、在轮上滑 / 荡）是在算的，不是靠冻住挂着，不量（live = 1，免 float）
  boolean held = u.state() == TrackUnwind.DONE || u.freeAsleep();
  out(sc, "live", held ? 0 : 1);
  out(sc, "floatSupport", u.state() == TrackUnwind.DONE ? chainQuality(u)[2] : 0.0);
  if (held) {
   double rel = u.releaseTest();
   out(sc, "float", rel); out(sc, "floatMax", rel); out(sc, "release", rel);
  }
  TrackChainLayer L = u.layer();
  double hh = 0;
  int[] tall = new int[3];
  for (int i = 0; i < L.count(); i++) {
   double hi = L.y(i) - terrain.h(L.x(i), L.z(i));
   hh = Math.max(hh, hi);
   // C R18：高堆（板心离地 > 1 m）是链的哪一截堆出来的（断的那一刻在下段 / 上段 / 绕端轮那截）
   int r = u.runOf(L.tag(i));
   if (hi > 1.0 && r >= 0) tall[r]++;
  }
  out(sc, "heapH", hh);
  out(sc, "tallLower", tall[0]); out(sc, "tallUpper", tall[1]); out(sc, "tallEnd", tall[2]);
 }
 double[] chainQuality(TrackUnwind u) {
  TrackChainLayer L = u.layer(), sofar = new TrackChainLayer(kind);
  double gap = 0, sink = 0, over = 0;
  gapXZ = 0;
  for (int j = 0; j + 1 < u.plates; j++) {
   int i = u.slotOf(j), k = u.slotOf(j + 1);
   if (i < 0 || k < 0) continue;
   double dx = L.x(i) - L.x(k), dy = L.y(i) - L.y(k), dz = L.z(i) - L.z(k);
   gap = Math.max(gap, Math.sqrt(dx * dx + dy * dy + dz * dz));
   gapXZ = Math.max(gapXZ, Math.sqrt(dx * dx + dz * dz));
  }
  // 互相穿：不相邻的两块（链上差 ≥ 2）板体（齿尖到上表面的长方体，可斜可竖）互相插进去多深
  for (int j = 0; j < u.plates; j++) for (int q = j + 2; q < u.plates; q++) {
   int i = u.slotOf(j), k = u.slotOf(q);
   if (i < 0 || k < 0) continue;
   over = Math.max(over, Math.max(boxPen(L, i, k), boxPen(L, k, i)));
  }
  double hp = 0.4 * TrackPose.LINK_PITCH / 16.0;
  // C R20 ④：物理链整堆同一刻铺下，先后 = 链上序号、不是谁压谁 → 支承按几何：脚印盖住这一点、上表面低于这块板这一点中线的非邻块里最高的那个面
  boolean geo = u.physical();
  TrackChainLayer[] one = new TrackChainLayer[geo ? u.plates : 0];
  for (int q = 0; q < one.length; q++) {
   int iq = u.slotOf(q);
   if (iq < 0) continue;
   one[q] = new TrackChainLayer(kind);
   one[q].add(L.x(iq), L.y(iq), L.z(iq), L.headX(iq), L.headZ(iq), L.pitch(iq), q);
  }
  // 陷：按定住先后，每块沿板轴前中后三点板底（齿尖）不低于下面的方块 / 先定住的非邻块（板底以下的）
  for (int sq = 0; sq < u.plates; sq++) {
   int j = -1;
   for (int q = 0; q < u.plates; q++) if (u.seqOf(q) == sq) j = q;
   if (j < 0) continue;
   int i = u.slotOf(j);
   double c = Math.cos(L.pitch(i)), sn = Math.sin(L.pitch(i));
   for (int e = -1; e <= 1; e++) {
    double px = L.x(i) + L.headX(i) * c * hp * e, pz = L.z(i) + L.headZ(i) * c * hp * e;
    double bottom = L.y(i) + sn * hp * e - L.bottomOff * c;
    double sup = terrain.h(px, pz), ct = Double.NaN;
    if (geo) {
     double yc = L.y(i) + sn * hp * e;
     for (int q = 0; q < one.length; q++) {
      if (Math.abs(q - j) < 2 || one[q] == null) continue;
      double tq = one[q].top(px, pz, 0.01, -1, -1.0, Double.POSITIVE_INFINITY);
      if (tq < yc && !(tq <= ct)) ct = tq;
     }
    } else ct = sofar.top(px, pz, 0.01, j, -1.0, bottom + 0.05);
    if (ct > sup) sup = ct;
    sink = Math.max(sink, sup - bottom);
   }
   sofar.add(L.x(i), L.y(i), L.z(i), L.headX(i), L.headZ(i), L.pitch(i), j);
  }
  // 悬空（整条铺完）：每块前中后三点板底离下面的支承（方块 / 别的板；邻块脚印收窄 3 cm 也算 = 折回平叠在邻块上）最近 ≤ 2 cm 算贴着；
  // 陡的板（竖着靠墙垂下 / 爬上一层）下端那头的邻块贴着也算（一串竖着的板最下面那块落地）；剩下的 = 挂在半空
  int n = u.plates;
  double[] near = new double[n];
  boolean[] ok = new boolean[n];
  for (int j = 0; j < n; j++) {
   int i = u.slotOf(j);
   if (i < 0) { ok[j] = true; continue; }
   // 沿板轴 9 处（两头各收 5 %）× 横向三处（刚性板，同 TrackUnwind.restAt）+ 两头端面 / 角（同每帧悬空，supportGap）
   near[j] = supportGap(L, i, j);
   ok[j] = near[j] <= 0.02;
  }
  for (boolean ch = true; ch; ) {
   ch = false;
   for (int j = 0; j < n; j++) {
    int i = u.slotOf(j);
    if (ok[j] || Math.abs(L.pitch(i)) < 0.6) continue;
    int lo = L.pitch(i) > 0 ? j - 1 : j + 1;
    if (lo >= 0 && lo < n && u.slotOf(lo) >= 0 && ok[lo]) { ok[j] = true; ch = true; }
   }
  }
  int[] slots = new int[n];
  for (int j = 0; j < n; j++) slots[j] = u.slotOf(j);
  hangTail(L, slots, n, ok, -1);
  double flt = 0;
  for (int j = 0; j < n; j++) if (!ok[j]) flt = Math.max(flt, near[j]);
  overlap = over;
  return new double[]{gap, sink, flt};
 }
 /** 板 i 的板体采样点（沿板 3 × 横向 3 × 厚度 3）插进板 k 板体（长宽各收 1 cm）最深多少 m（出得去的最短方向）。 */
 static double boxPen(TrackChainLayer L, int i, int k) {
  double[] ti = plateAxes(L, i), tk = plateAxes(L, k);
  double hl = L.halfLen - 0.01, hw = L.halfWidth - 0.01, best = 0;
  for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) for (int c = -1; c <= 1; c++) {
   double ft = 0.9 * L.halfLen * a, fl = 0.9 * L.halfWidth * b, fn = c < 0 ? -0.8 * L.bottomOff : c > 0 ? 0.8 * L.topOff : 0.0;
   double px = L.x(i) + ti[0] * ft + ti[3] * fl + ti[6] * fn, py = L.y(i) + ti[1] * ft + ti[4] * fl + ti[7] * fn, pz = L.z(i) + ti[2] * ft + ti[5] * fl + ti[8] * fn;
   double dx = px - L.x(k), dy = py - L.y(k), dz = pz - L.z(k);
   double dt = dx * tk[0] + dy * tk[1] + dz * tk[2], dl = dx * tk[3] + dy * tk[4] + dz * tk[5], dn = dx * tk[6] + dy * tk[7] + dz * tk[8];
   double d = Math.min(Math.min(hl - Math.abs(dt), hw - Math.abs(dl)), Math.min(L.topOff - dn, dn + L.bottomOff));
   if (d > best) best = d;
  }
  return best;
 }
 /** 板 i 的三根轴（世界）：沿板（走向 + 俯仰）、横向、板面法向（上）。 */
 static double[] plateAxes(TrackChainLayer L, int i) {
  double c = Math.cos(L.pitch(i)), sn = Math.sin(L.pitch(i)), hx = L.headX(i), hz = L.headZ(i);
  return new double[]{hx * c, sn, hz * c, -hz, 0, hx, -hx * sn, c, -hz * sn};
 }
 /** 上一次 chainQuality：相邻块水平最大间距 m、不相邻两块板体最深互相穿 m。 */
 double gapXZ = 0, overlap = 0;
 /** 一条直链（场景摆的甩掉履带）：从 (x0, z0) 沿 (dx, dz) 每节距一块，n 块，平放在地形上（齿尖贴地）。 */
 TrackChainLayer straightChain(double x0, double z0, double dx, double dz, int n) {
  TrackChainLayer c = new TrackChainLayer(kind);
  double l = Math.sqrt(dx * dx + dz * dz), sp = TrackPose.LINK_PITCH / 16.0;
  for (int k = 0; k < n; k++) {
   double x = x0 + dx / l * sp * k, z = z0 + dz / l * sp * k;
   c.add(x, terrain.h(x, z) + c.bottomOff, z, dx, dz, 0.0, k);
  }
  return c;
 }
 /** 点 p 在地形里多深（m）：竖直往上、沿 ±x / ±z 横着出地形里最短的；不在地形里 = 0。 */
 double depthAt(WheelVec p) {
  double v = terrain.h(p.x, p.z) - p.y;
  if (!(v > 0)) return 0.0;
  double best = v;
  for (int q = 1; q <= 150 && q / 100.0 < best; q++) {
   double d = q / 100.0;
   if (terrain.h(p.x + d, p.z) <= p.y || terrain.h(p.x - d, p.z) <= p.y || terrain.h(p.x, p.z + d) <= p.y || terrain.h(p.x, p.z - d) <= p.y) { best = Math.min(best, d); break; }
  }
  return best;
 }
 // ---- TR-5 B 上段松紧（客户端 TrackChain，渲染器同式） ----
 /**
  * 两侧各一个（0 左、1 右），null = 不跑。客户端同式：服务端每 tick 按 WheelBlockEntityBase.syncVisuals 的规矩同步排尾格履带线速度
  * （变 > 0.3 m/s 或减震变 > 0.01 m 或心跳 40 tick，最少隔 2 tick），客户端每 tick spin += 同步来的线速度 / R × 0.05、每帧（60 Hz）按
  * partial 插值行驶距离；车身速度（VS 客户端船速，这排中间那点沿车头）每 tick 取一次；时间 = (gameTime + partial) / 20。
  */
 TrackChain[] chains;
 double[] cVis = new double[2], cSentRoll = new double[2], cSentComp = new double[2], cSpin = new double[2], cPrev = new double[2];
 double[] cRate = new double[2], cHull = new double[2];
 boolean[] cContact = new boolean[2];
 int[] cCool = new int[2], cBeat = new int[2];
 /** 统计窗口（null = 不记）：两侧合计 {帧数, 画面下垂 px 和, 本帧最大下移 px 和, 下垂比最大, 抖动 px 最大, 目标比和, 履带速度和, 张力和}。 */
 String win;
 Map<String, double[]> wins = new HashMap<>();
 /**
  * 全程（chainFrame 的 acc）：{0 比 min(原环带, 0) 更进轮子, 1 比 max(挡泥板下 0.1 px, 原环带) 更高, 2 弧长对不上 links, 3 相邻板接口多错开,
  * 4 原来离得开轮子的挪动板最小轮距, 5 原来不高过挡泥板下 0.1 px 的挪动板离挡泥板最小, 6 本帧最大下移, 7 本帧抖动, 8 挪动块数}（px）。
  */
 double[] chainAcc = chainAccNew();

 static double[] chainAccNew() { return new double[]{0, 0, 0, 0, 99, 99, 0, 0, 0}; }

 void chainOn() {
  chains = new TrackChain[]{new TrackChain(), new TrackChain()};
  for (int s = 0; s < 2; s++) cSpin[s] = cPrev[s] = spin[s * N + N - 1];
 }

 void chainTick() {
  WheelBodyState b = state();
  WheelVec f = b.rot().apply(new WheelVec(0, 0, -1));
  if (step % 3 == 0) {
   for (int s = 0; s < 2; s++) {
    int rear = s * N + N - 1;
    double roll = last.rollSpeed()[rear], comp = last.compression()[rear];
    if (--cCool[s] <= 0) {
     boolean changed = Math.abs(roll - cSentRoll[s]) > 0.3 || Math.abs(comp - cSentComp[s]) > 0.01;
     if (changed || ++cBeat[s] >= 40) {
      cBeat[s] = 0; cCool[s] = 2; cSentRoll[s] = roll; cSentComp[s] = comp; cVis[s] = roll; cContact[s] = last.normalLoad()[rear] > 0;
     }
    }
    cPrev[s] = cSpin[s];
    cRate[s] = cContact[s] ? cVis[s] / R : cRate[s] * 0.97;
    cSpin[s] += cRate[s] * 0.05;
    WheelVec mid = b.toWorld(anchors[s * N].add(anchors[s * N + N - 1]).mul(0.5));
    cHull[s] = b.pointVelocity(mid).dot(f);
   }
  }
  double partial = (step % 3) / 3.0, t = step * DT;
  for (int s = 0; s < 2; s++) {
   double dist = (cPrev[s] + (cSpin[s] - cPrev[s]) * partial) * R;
   chains[s].step(t, dist, cHull[s], f.y);
   chainMeasure(s, dist);
  }
 }

 /** 渲染器同式求这一侧的环带（各格画面减震、预设外形的端轮偏移、端轮随减震 / 挡泥板封顶），交给本侧 TrackChain 摆上段并量。 */
 void chainMeasure(int s, double dist) {
  int[] pr = TrackPose.presets(kind)[shape];
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  double[] us = new double[N];
  for (int i = 0; i < N; i++) us[i] = TrackPose.lift(kind, last.compression()[s * N + i], hydro == null ? 0.0 : hydro[s * N + i]);
  double lf = TrackPose.endLift(kind, pr[0], us[0], skirt), lr = TrackPose.endLift(kind, pr[0], us[N - 1], skirt);
  TrackLoop lp = TrackLoop.of(kind, us, pr[0], pr[1], pr[0], pr[1], lf, lr);
  boolean[] fen = new boolean[N];
  Arrays.fill(fen, skirt);
  TrackChain c = chains[s];
  double sag = c.sagPx(kind, lp);
  chainAcc[6] = 0; chainAcc[7] = 0;
  chainFrame(kind, lp, us, pr[0], pr[1], pr[0], pr[1], lf, lr, fen, dist, sag, c.waveAmp(), c.wavePhase(), chainAcc, c);
  if (prec != null) {
   int cnt = TrackLoop.linkCount(kind, N, pr[0], pr[1], pr[0], pr[1]);
   double[] y = new double[cnt], z = new double[cnt], r = new double[cnt];
   lp.links(dist, cnt, y, z, r);
   c.apply(lp, kind, us, pr[0], pr[1], pr[0], pr[1], lf, lr, fen, dist, cnt, y, z, r);
   demoRow[s] = packRow(y, z, r, null, cnt); demoLaid(s, null);
  }
  if (win != null) {
   double[] w = wins.get(win);
   if (w == null) { w = new double[8]; wins.put(win, w); }
   w[0]++; w[1] += sag; w[2] += chainAcc[6]; w[3] = Math.max(w[3], c.ratio()); w[4] = Math.max(w[4], chainAcc[7]);
   w[5] += c.target(); w[6] += c.speed(); w[7] += c.effort();
  }
 }
 double winMean(String w, int i) { double[] a = wins.get(w); return a == null || a[0] == 0 ? Double.NaN : a[i] / a[0]; }
 double winMax(String w, int i) { double[] a = wins.get(w); return a == null || a[0] == 0 ? Double.NaN : a[i]; }

 /** 画出来的轮子 {z, y, 外缘半径}（右侧坐标，相对排尾格）：负重轮（中间格 + 端轮挪开后的端格）、诱导轮轮缘、主动轮齿尖（geometry 的模型尺寸）。 */
 static List<double[]> drawnWheels(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double lf, double lr) {
  int n = us.length;
  List<double[]> out = new ArrayList<>();
  double b = TrackPose.beltPx(kind);
  for (int i = 0; i < n; i++) {
   boolean road = (i > 0 && i < n - 1) || (i == 0 && TrackPose.endRoad(kind, true, dyF, dzF)) || (i == n - 1 && TrackPose.endRoad(kind, false, dyR, dzR));
   if (road) out.add(new double[]{-16.0 * (n - 1 - i), TrackPose.HUB_Y + us[i], kind.radius * 16.0 - b});
  }
  out.add(new double[]{-16.0 * (n - 1) - dzF, TrackPose.idlerY(kind) + dyF + lf, TrackPose.idlerRho(kind) - b / 2.0 - 0.05});
  out.add(new double[]{dzR, TrackPose.sprocketY(kind) + dyR + lr, TrackPose.sprocketRho(kind) - b / 2.0 - 0.05});
  return out;
 }
 /** 履带板（geometry.build 的 link 骨骼）本地点：板身外沿一圈（每 0.2 px）+ 两侧连接器四角；返回 {ly[], lz[], 是不是板身}。 */
 static double[][] platePts(WheelKind kind) {
  double h = TrackPose.beltPx(kind) / 2.0;
  List<double[]> pts = new ArrayList<>();
  for (int q = 0; q <= 16; q++) { double lz = -1.6 + 0.2 * q; pts.add(new double[]{h, lz, 1}); pts.add(new double[]{-h, lz, 1}); }
  for (int q = 1; q < 4; q++) { double ly = -h + 2 * h * q / 4.0; pts.add(new double[]{ly, -1.6, 1}); pts.add(new double[]{ly, 1.6, 1}); }
  for (int a = -1; a <= 1; a += 2) for (double lz : new double[]{1.25, 2.75}) pts.add(new double[]{a * (h + 0.25), lz, 0});
  double[][] out = new double[3][pts.size()];
  for (int i = 0; i < pts.size(); i++) for (int r = 0; r < 3; r++) out[r][i] = pts.get(i)[r];
  return out;
 }
 /** 刚体板 {离画出来的轮子最近 px（板身点；进去为负）, 最高点 y（板身 + 连接器）, z 最小, z 最大}。 */
 static double[] plateGeo(double[][] pp, List<double[]> wh, double y, double z, double rot) {
  double c = Math.cos(rot), sn = Math.sin(rot), clr = 99, top = -99, z0 = 99, z1 = -99;
  for (int i = 0; i < pp[0].length; i++) {
   double py = y + pp[0][i] * c - pp[1][i] * sn, pz = z + pp[0][i] * sn + pp[1][i] * c;
   top = Math.max(top, py); z0 = Math.min(z0, pz); z1 = Math.max(z1, pz);
   if (pp[2][i] == 0) continue;
   for (double[] w : wh) clr = Math.min(clr, Math.sqrt((pz - w[0]) * (pz - w[0]) + (py - w[1]) * (py - w[1])) - w[2]);
  }
  return new double[]{clr, top, z0, z1};
 }
 /**
  * 渲染器同一帧：TrackLoop.links 摆整圈 → TrackChain（c != null 按它的状态 apply，否则 offset 给定下垂 / 波）→ 另一份只下垂（去掉波）
  * → 逐块量（几何独立于 TrackChain）：上段（弧长 > bottom）每块刚体板比原环带更进画出来的轮子多少、盖在挡泥板下的板比
  * max(原环带, 挡泥板下 0.1 px) 高多少、相邻板接口（板心 ± 半节距沿板向）比原环带多错开多少；全部板的弧长对 links 的偏差。
  */
 static void chainFrame(WheelKind kind, TrackLoop lp, double[] us, int dyF, int dzF, int dyR, int dzR, double lf, double lr, boolean[] fen,
   double dist, double sag, double amp, double phase, double[] acc, TrackChain c) {
  int n = us.length, cnt = TrackLoop.linkCount(kind, n, dyF, dzF, dyR, dzR);
  double[] y0 = new double[cnt], z0 = new double[cnt], r0 = new double[cnt];
  lp.links(dist, cnt, y0, z0, r0);
  double[] y1 = y0.clone(), z1 = z0.clone(), r1 = r0.clone(), y2 = y0.clone(), z2 = z0.clone(), r2 = r0.clone();
  int moved = c != null ? c.apply(lp, kind, us, dyF, dzF, dyR, dzR, lf, lr, fen, dist, cnt, y1, z1, r1)
    : TrackChain.offset(lp, kind, us, dyF, dzF, dyR, dzR, lf, lr, fen, dist, cnt, y1, z1, r1, sag, amp, phase);
  TrackChain.offset(lp, kind, us, dyF, dzF, dyR, dzR, lf, lr, fen, dist, cnt, y2, z2, r2, sag, 0.0, 0.0);
  acc[8] += moved;
  List<double[]> wh = drawnWheels(kind, us, dyF, dzF, dyR, dzR, lf, lr);
  double[][] pp = platePts(kind);
  double step = lp.length / cnt, ref = lp.ref(-8.0 * (n - 1)), lim = TrackPose.FENDER_Y - 0.1;
  double[] pt = new double[4];
  boolean[] upper = new boolean[cnt];
  for (int k = 0; k < cnt; k++) {
   double s = ref + TrackPose.P0 + dist * 16.0 + k * step, sm = ((s % lp.length) + lp.length) % lp.length;
   lp.point(s, pt);
   acc[2] = Math.max(acc[2], Math.hypot(pt[0] - y0[k], pt[1] - z0[k]));
   upper[k] = sm > lp.bottom;
   boolean mv = y1[k] != y0[k] || r1[k] != r0[k] || z1[k] != z0[k];
   if (!upper[k]) { if (mv) acc[0] = 99; continue; }   // 只许动上段
   double[] g0 = plateGeo(pp, wh, y0[k], z0[k], r0[k]), g1 = plateGeo(pp, wh, y1[k], z1[k], r1[k]);
   acc[0] = Math.max(acc[0], Math.min(0.0, g0[0]) - g1[0]);
   boolean under = false;
   for (int i = 0; i < n; i++) {
    double zc = -16.0 * (n - 1 - i), lo = zc - 8.0 - (i == 0 ? 1.0 : 0.0), hi = zc + 8.0;
    if (fen[i] && g1[3] > lo && g1[2] < hi) under = true;
   }
   if (under) acc[1] = Math.max(acc[1], g1[1] - Math.max(g0[1], lim));
   // 原环带本来就离得开的板（轮距 ≥ 0 / 不高过挡泥板下 0.1 px）：挪完的绝对轮距、离挡泥板
   if (mv && g0[0] >= 0.0) acc[4] = Math.min(acc[4], g1[0]);
   if (mv && under && g0[1] <= lim) acc[5] = Math.min(acc[5], TrackPose.FENDER_Y - g1[1]);
   acc[6] = Math.max(acc[6], y0[k] - y1[k]);
   acc[7] = Math.max(acc[7], Math.abs(y1[k] - y2[k]));
  }
  double hp = step / 2.0;
  for (int k = 0; k < cnt; k++) {
   int j = (k + 1) % cnt;
   if (!upper[k] && !upper[j]) continue;
   double g0 = Math.hypot((y0[k] - hp * Math.sin(r0[k])) - (y0[j] + hp * Math.sin(r0[j])), (z0[k] + hp * Math.cos(r0[k])) - (z0[j] - hp * Math.cos(r0[j])));
   double g1 = Math.hypot((y1[k] - hp * Math.sin(r1[k])) - (y1[j] + hp * Math.sin(r1[j])), (z1[k] + hp * Math.cos(r1[k])) - (z1[j] - hp * Math.cos(r1[j])));
   acc[3] = Math.max(acc[3], g1 - g0);
  }
 }
 void chainCommon(String sc) { chainOut(sc, chainAcc); }
 static void chainOut(String sc, double[] acc) {
  out(sc, "chainWheel", acc[0]); out(sc, "chainFender", acc[1]); out(sc, "chainPhase", acc[2]); out(sc, "chainPin", acc[3]);
  out(sc, "chainClr", acc[4]); out(sc, "chainGap", acc[5]); out(sc, "chainMoved", acc[8]);
 }
 static void chainMerge(double[] into, double[] a) {
  for (int i = 0; i < 4; i++) into[i] = Math.max(into[i], a[i]);
  into[4] = Math.min(into[4], a[4]); into[5] = Math.min(into[5], a[5]); into[8] += a[8];
 }
 /**
  * TR-5 B 合成输入跑一个 TrackChain（hz 帧 / s）。profile 0 = 以 v m/s 匀速（先匀速 2 s 预热）；1 = 静止 1 s 后以 v m/s² 加速；
  * 2 = 以 v m/s 匀速 2 s 后满刹抱死：履带当场停转、车身按 8 m/s² 滑停。pitch = 车头抬头正弦。
  * 返回 {结束时下垂比, 结束时目标比, 测量段下垂比最大, 测量段 0.1 s 后（滑行时只算车还在滑）张力最大, 结束时抖幅 px}。
  */
 static double[] unitRun(int hz, int profile, double v, double pitch, double seconds) {
  TrackChain c = new TrackChain();
  double dt = 1.0 / hz, t = 0, d = 0, v0 = profile == 1 ? 0.0 : v;
  int warm = (int) Math.round((profile == 1 ? 1.0 : 2.0) * hz);
  for (int i = 0; i < warm; i++) { t += dt; d += v0 * dt; c.step(t, d, v0, pitch); }
  double hull = v0, belt = v0, maxR = -99, maxE = -99;
  int steps = (int) Math.round(seconds * hz);
  for (int i = 0; i < steps; i++) {
   t += dt;
   if (profile == 1) { hull += v * dt; belt = hull; }
   else if (profile == 2) { hull = Math.max(0.0, hull - 8.0 * dt); belt = 0.0; }
   d += belt * dt;
   c.step(t, d, hull, pitch);
   maxR = Math.max(maxR, c.ratio());
   if ((i + 1) * dt >= 0.1 && (profile != 2 || hull > 0.0)) maxE = Math.max(maxE, c.effort());
  }
  return new double[]{c.ratio(), c.target(), maxR, maxE, c.waveAmp()};
 }

 /** TR-4 变速箱：档位变化记录（升 / 降 / 跳档次数，最低 / 最高档）。 */
 int ups, downs, skips, gearLo = 99, gearHi = -99, lastGear = 1;
 /** 换档事件 {时刻 s, +1 升 / −1 降}（每个 tick 记，过台阶 / 坑看来回跳）。 */
 List<double[]> gearEv = new ArrayList<>();
 void trackGear() {
  int g = solver.gearbox().gear();
  if (g != lastGear) { boolean up = Math.abs(g) > Math.abs(lastGear) && Integer.signum(g) == Integer.signum(lastGear); if (up) ups++; else downs++; gearEv.add(new double[]{step * DT, up ? 1 : -1}); if (Math.abs(g - lastGear) > 1 && Integer.signum(g) == Integer.signum(lastGear)) skips++; lastGear = g; }
  gearLo = Math.min(gearLo, g); gearHi = Math.max(gearHi, g);
 }
 /** window s 之内"降 → 升 → 降"的次数（来回跳）。 */
 int pingPong(double window) {
  int n = 0;
  for (int i = 2; i < gearEv.size(); i++) { double[] a = gearEv.get(i - 2), b = gearEv.get(i - 1), c = gearEv.get(i); if (a[1] < 0 && b[1] > 0 && c[1] < 0 && c[0] - a[0] < window) n++; }
  return n;
 }
 WheelVec fwdW() { return rot().apply(new WheelVec(0, 0, -1)); }
 double speed() { return vel.dot(fwdW()); }
 double yaw() { WheelVec f = fwdW(); return Math.atan2(f.x, -f.z); }
 double clearance() {
  WheelBodyState b = state(); double c = 99;
  for (WheelVec hp : hullPts) { WheelVec p = b.toWorld(hp); c = Math.min(c, p.y - terrain.h(p.x, p.z)); }
  return c;
 }
 /** 目标地速 v（m/s，前进为正）要的转速（车头 −Z、轴 +X：负转速 = 前进）。 */
 double rpmFor(double v) { return -v / kind.speedPerRpm; }

 static void out(String scen, String key, double v) { System.out.println("M " + scen + " " + key + " " + v); }

 void common(String s) {
  out(s, "drawPen", drawPen); out(s, "drawWhere", drawWhere); out(s, "drawAt", drawAt); out(s, "wheelPen", wheelPen);
  System.out.println("D " + s + " " + drawDbg);
  out(s, "pen", maxPen); out(s, "peakG", peakAccelG); out(s, "upVel", maxUpVel); out(s, "roll", maxRollDeg);
  out(s, "pitch", maxPitchDeg); out(s, "air", maxAirtime); out(s, "liftoffs", liftoffs);
  out(s, "slip", wheelSteps > 0 ? satSteps / wheelSteps : 0);
  out(s, "groundShift", groundShift);
 }

 static Terrain flat() { return (x, z) -> 63.0; }

 /** 转过的偏航角（右转为正）。 */
 double turnFor(double seconds) {
  double turned = 0, prev = yaw();
  int n = (int) Math.round(seconds / DT);
  for (int i = 0; i < n; i++) { tick(); double y = yaw(); double d = y - prev; if (d > Math.PI) d -= 2 * Math.PI; if (d < -Math.PI) d += 2 * Math.PI; turned += d; prev = y; }
  return turned;
 }

 static void dump(String name, TrackSimProbe p, String note, String terrain) {
  StringBuilder sb = new StringBuilder();
  sb.append("R ").append(name).append(" {\"kind\":\"").append(p.kind.id).append("\",\"note\":\"").append(note)
    .append("\",\"shape\":").append(p.shape).append(",\"param\":").append(p.terrainParam)
    .append(",\"climb\":").append(String.format(java.util.Locale.ROOT, "%.3f", p.climbF))
    .append(",\"terrain\":\"").append(terrain).append("\",\"width\":").append(p.W).append(",\"cells\":").append(p.N)
    .append(",\"com\":[").append(p.comShip.x).append(',').append(p.comShip.y).append(',').append(p.comShip.z).append(']');
  // TR-4 演示：各格损伤标志（WheelCommand.TRACK_*）、宽度采样开没开、x 向地形边界
  if (p.dmg != null) { sb.append(",\"dmg\":["); for (int i = 0; i < p.dmg.length; i++) sb.append(i > 0 ? "," : "").append(p.dmg[i]); sb.append(']'); }
  sb.append(",\"wide\":").append(noWide ? 0 : 1);
  if (p.bogie) sb.append(",\"bogie\":1");
  if (Double.isFinite(p.terrainX0)) sb.append(",\"x0\":").append(String.format(java.util.Locale.ROOT, "%.4f", p.terrainX0));
  sb.append(",\"frames\":[");
  for (int i = 0; i < p.rec.size(); i++) {
   double[] f = p.rec.get(i);
   sb.append(i > 0 ? "," : "").append('[');
   for (int j = 0; j < f.length; j++) sb.append(j > 0 ? "," : "").append(String.format(java.util.Locale.ROOT, "%.3f", f[j]));
   sb.append(']');
  }
  sb.append(']');
  // TR-6 H 演示：掉下来的端轮每帧 [掉了哪头的掩码（侧 × 2 + 0 诱导轮 / 1 主动轮）, x y z, qw qx qy qz]
  if (p.wheelRec != null) {
   sb.append(",\"wheel\":[");
   for (int i = 0; i < p.wheelRec.size(); i++) {
    double[] w = p.wheelRec.get(i);
    sb.append(i > 0 ? "," : "").append('[').append((int) w[0]);
    for (int j = 1; j < 8; j++) sb.append(',').append(String.format(java.util.Locale.ROOT, "%.4f", w[j]));
    sb.append(']');
   }
   sb.append(']');
  }
  if (p.prec != null) {
   sb.append(",\"plates\":[");
   for (int i = 0; i < p.prec.size(); i++) sb.append(i > 0 ? "," : "").append(p.prec.get(i));
   sb.append("],\"laid\":[");
   packOut(sb, packLaid(p.demoLayer[0])); sb.append(','); packOut(sb, packLaid(p.demoLayer[1]));
   sb.append(']');
  }
  sb.append('}');
  System.out.println(sb);
 }

 /**
  * TR-6 F 平衡肘 / 扭杆独立对照的一次跑（验收 F1）：mode 1 = 停在 1 格台阶前、默认设定起步开上去（同 step1d），2 = 3 m/s 冲 1 格台阶（同 step1），
  * 3 = 8 m/s 过 0.25 m 坎（同 bump）；off = 台阶 / 坎往前多挪 m（同一场景换几个落点，压过台阶棱那一下的时机不同，单次的峰值 / 离地次数随落点抖动很大）。
  */
 static TrackSimProbe bogieRun(WheelKind kind, double m, int W, int NC, boolean bogie, int mode, double off) {
  double edge = mode == 1 ? -NC / 2.0 - 1.5 - off : -12 - off;
  Terrain tr = mode == 3 ? (x, z) -> (z < -30 - off && z > -36 - off) ? 63.25 : 63.0 : (x, z) -> z < edge ? 64.0 : 63.0;
  TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, tr, 0.0);
  p.bogie = bogie; p.pairStats = true;
  if (mode != 3) p.stepEdge = edge;
  p.run(1.0); p.measure = true;
  if (mode == 1) { p.rpmL = p.rpmR = p.rpmFor(3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT; }
  else { double v = mode == 2 ? 3 : 8; p.vel = new WheelVec(0, 0, -v); p.rpmL = p.rpmR = p.rpmFor(v); p.accel = mode == 2 ? 4.0 : 2.0; }
  return p;
 }

 /**
  * TR-6 H R1 ③ 每块板记耐久的纯函数（生产 TrackPlates，轻 / 重 × 5 格、默认外形、20 组随机减震）：命中点 → 板号（板心正好是那块）、离销 0.2 节距内
  * 两块分伤（销上各半）、渲染器按 TrackPlates.distance 摆出来的第 k 块就是记耐久的第 k 块、履带走 N 块后第 k 块在原来第 k + N 块处、跨圈不跳；
  * 老档按格耐久折到当时在那格的板、修本格只修此刻在本格的板、存盘 / 换块数读回；客户端跟服务端相位（3% 速度差、每 2 s 同步一次、晚 2 tick）。
  */
 static void platesUnit(WheelKind kind, int cells) {
  String sc = "platesunit_" + kind.id;
  int[] pr = TrackPose.presets(kind)[0];
  int count = TrackLoop.linkCount(kind, cells, pr[0], pr[1], pr[0], pr[1]);
  double rs = TrackPlates.restStep(kind, cells, pr[0], pr[1], pr[0], pr[1]);
  boolean skirt = pr[0] <= TrackPose.fenderDyMax(kind);
  Random rnd = new Random(7);
  double mapErr = 0, splitErr = 0, phaseErr = 0, drawErr = 0, wrapJump = 0, splashErr = 0;
  int foldBad = 0, repairBad = 0, packBad = 0, foldN = Integer.MAX_VALUE, splashBad = 0;
  int[] idx = new int[2]; double[] w = new double[2], q = new double[2], q2 = new double[2], pt = new double[4];
  for (int it = 0; it < 20; it++) {
   double[] us = new double[cells];
   for (int i = 0; i < cells; i++) us[i] = it == 0 ? 0.0 : (rnd.nextDouble() * 2 - 1) * 3.0;
   TrackLoop lp = TrackLoop.of(kind, us, pr[0], pr[1], pr[0], pr[1], TrackPose.endLift(kind, pr[0], us[0], skirt), TrackPose.endLift(kind, pr[0], us[cells - 1], skirt));
   TrackPlates tp = new TrackPlates(count);
   tp.setPhase(rnd.nextDouble() * count);
   for (int k = 0; k < count; k++) {
    tp.position(lp, k, q);
    mapErr = Math.max(mapErr, Math.abs(TrackPlates.wrapSym(tp.coord(lp, TrackPlates.nearestArc(lp, q[0], q[1])) - k, count)));
    // 销上（±0.5）各半；离销 0.1（0.4）分 1/4 给销另一边那块；离销 0.25（板心外 0.25）全归这块
    double[][] want = {{0.5, 0.5, 0.5}, {0.4, 0.75, 0.25}, {0.25, 1.0, 0.0}, {-0.4, 0.75, 0.25}, {-0.15, 1.0, 0.0}};
    for (double[] o : want) {
     lp.point(TrackPlates.arc(lp, count, tp.phase(), k + o[0]), pt);
     TrackPlates.spread(tp.coord(lp, TrackPlates.nearestArc(lp, pt[0], pt[1])), count, idx, w);
     int other = (int) TrackPlates.wrap(k + (o[0] > 0 ? 1 : -1), count);
     double e;
     if (Math.abs(o[0]) == 0.5) e = Math.abs(w[0] - 0.5) + Math.abs(w[1] - 0.5) + ((idx[0] == k && idx[1] == other || idx[0] == other && idx[1] == k) ? 0 : 1);
     else e = Math.abs(w[0] - o[1]) + Math.abs(w[1] - o[2]) + (idx[0] == k ? 0 : 1) + (o[2] > 0 && idx[1] != other ? 1 : 0);
     splitErr = Math.max(splitErr, e);
    }
   }
   // 渲染器按 TrackPlates.distance 摆的第 k 块：板坐标就是 k（变暗的就是受损的那块）
   double[] ys = new double[count], zs = new double[count], rots = new double[count];
   lp.links(TrackPlates.distance(lp, count, tp.phase()), count, ys, zs, rots);
   for (int k = 0; k < count; k++) drawErr = Math.max(drawErr, Math.abs(TrackPlates.wrapSym(tp.coord(lp, TrackPlates.nearestArc(lp, ys[k], zs[k])) - k, count)));
   // 履带走 N 块：第 k 块在原来第 k + N 块处
   int nn = 1 + rnd.nextInt(count - 1);
   double[][] before = new double[count][2];
   for (int k = 0; k < count; k++) tp.position(lp, k, before[k]);
   tp.advance(nn * rs / 16.0, rs);
   for (int k = 0; k < count; k++) { tp.position(lp, k, q); double[] b0 = before[(k + nn) % count]; phaseErr = Math.max(phaseErr, Math.hypot(q[0] - b0[0], q[1] - b0[1])); }
   // 跨圈：相位 n − ε 与 −ε（取模后）摆出来同一处
   TrackPlates ta = new TrackPlates(count), tb = new TrackPlates(count);
   ta.setPhase(count - 1e-7); tb.setPhase(-1e-7);
   for (int k = 0; k < count; k++) { ta.position(lp, k, q); tb.position(lp, k, q2); wrapJump = Math.max(wrapJump, Math.hypot(q[0] - q2[0], q[1] - q2[1])); }
   // 老档：第 2 格耐久 40 → 此刻在第 2 格的板 = 40，其余完好
   TrackPlates tf = new TrackPlates(count);
   tf.setPhase(tp.phase());
   tf.fold(lp, 2, 40.0);
   int inCell = 0;
   for (int k = 0; k < count; k++) {
    tf.position(lp, k, q);
    boolean in = TrackPlates.cellOf(q[1], cells) == 2;
    if (in) inCell++;
    if (Math.abs(tf.hp(k) - (in ? 40.0 : TrackDamage.FULL)) > 1e-9) foldBad++;
   }
   foldN = Math.min(foldN, inCell);
   // 修第 1 格：此刻在第 1 格的板修好、别的不动
   TrackPlates tr = new TrackPlates(count);
   tr.setPhase(tp.phase());
   for (int k = 0; k < count; k++) { tr.position(lp, k, q); tr.hit(lp, q[0], q[1], 10.0); }
   tr.repairCell(lp, 1);
   // 每块板心各打一发 10（H R4：自己 10 + 前后两块各波及 0.4 × 10）
   double left = TrackDamage.FULL - 10.0 * (1.0 + 2.0 * TrackPlates.SPLASH);
   for (int k = 0; k < count; k++) {
    tr.position(lp, k, q);
    if (Math.abs(tr.hp(k) - (TrackPlates.cellOf(q[1], cells) == 1 ? TrackDamage.FULL : left)) > 1e-9) repairBad++;
   }
   // H R4 波及：板心一发 20 → 那块 −20、前后相邻各 −0.4 × 20、再远不动；正打在销上 → 两块各 −(10 + 0.4 × 10)、外侧两块各 −0.4 × 10；
   // 一发够断的（150 ≥ FULL）打在销上不分伤：断最近那块，前后相邻各 −0.4 × 150
   {
    double sp = TrackPlates.SPLASH;
    int ks = new Random(31 + it).nextInt(count), km = (int) TrackPlates.wrap(ks - 1, count), kp = (int) TrackPlates.wrap(ks + 1, count);
    int km2 = (int) TrackPlates.wrap(ks - 2, count), kp2 = (int) TrackPlates.wrap(ks + 2, count);
    TrackPlates ts = new TrackPlates(count);
    ts.setPhase(tp.phase());
    ts.position(lp, ks, q);
    ts.hit(lp, q[0], q[1], 20.0);
    splashErr = Math.max(splashErr, Math.abs(ts.hp(ks) - 80.0) + Math.abs(ts.hp(km) - (100.0 - 20.0 * sp)) + Math.abs(ts.hp(kp) - (100.0 - 20.0 * sp))
      + Math.abs(ts.hp(km2) - 100.0) + Math.abs(ts.hp(kp2) - 100.0));
    TrackPlates tn = new TrackPlates(count);
    tn.setPhase(tp.phase());
    lp.point(TrackPlates.arc(lp, count, tn.phase(), ks + 0.5), pt);
    tn.hit(lp, pt[0], pt[1], 20.0);
    double pin = 100.0 - 10.0 - 10.0 * sp, outer = 100.0 - 10.0 * sp;
    splashErr = Math.max(splashErr, Math.abs(tn.hp(ks) - pin) + Math.abs(tn.hp(kp) - pin) + Math.abs(tn.hp(km) - outer) + Math.abs(tn.hp(kp2) - outer));
    TrackPlates tl = new TrackPlates(count);
    tl.setPhase(tp.phase());
    int kl = tl.hit(lp, pt[0], pt[1], 150.0);
    int ko = kl == ks ? kp : ks, kf = kl == ks ? km : kp2, kn = kl == ks ? kp2 : km;
    if (kl != ks && kl != kp || tl.hp(kl) != 0.0 || Math.abs(tl.hp(ko) - (100.0 - 150.0 * sp)) > 1e-9 || Math.abs(tl.hp(kf) - (100.0 - 150.0 * sp)) > 1e-9
      || tl.hp(kn) != TrackDamage.FULL) splashBad++;
   }
   // 修断在第 2 格的那一处：断的那块（在第 2 格）修好；离得远的格（第 0 格）修不到它
   TrackPlates td = new TrackPlates(count);
   td.setPhase(tp.phase());
   int kd = -1;
   for (int k = 0; k < count && kd < 0; k++) { td.position(lp, k, q); if (TrackPlates.cellOf(q[1], cells) == 2 && q[0] < 8.0) kd = k; }
   if (kd >= 0) {
    td.position(lp, kd, q);
    if (td.hit(lp, q[0], q[1], 150.0) != kd || td.repairDeadNear(lp, 0) != 0 || td.repairDeadNear(lp, 2) != 1 || td.hp(kd) != TrackDamage.FULL) repairBad++;
   } else repairBad++;
   // 存盘读回：耐久逐块同（0.01 内）、相位另存；换块数：受损块数 / 最差不变
   TrackPlates tq = new TrackPlates(count);
   for (int j = 0; j < 6; j++) { int k = rnd.nextInt(count); tq.position(lp, k, q); tq.hit(lp, q[0], q[1], 5 + rnd.nextDouble() * 60); }
   TrackPlates tu = new TrackPlates(count);
   tu.unpack(tq.pack());
   for (int k = 0; k < count; k++) if (Math.abs(tu.hp(k) - tq.hp(k)) > 0.01) packBad++;
   TrackPlates tz = tq.resized(count + 3);
   if (Math.abs(tz.worst() - tq.worst()) > 0.01) packBad++;
  }
  // 客户端跟服务端：服务端 5 m/s，客户端按晚 2 tick 收到的速度、多走 3%；每 40 tick 收一次服务端 2 tick 前的相位（头一次直接对齐），每 tick 跟 0.2
  TrackPlates srv = new TrackPlates(count), cli = new TrackPlates(count);
  srv.setPhase(count * 0.37);
  double[] hist = new double[3];
  double syncErr = 0;
  boolean first = true;
  for (int tick = 0; tick < 2000; tick++) {
   double v = 5.0 * (1.0 + 0.3 * Math.sin(tick * 0.01));
   srv.advance(v * 0.05, rs);
   hist[tick % 3] = srv.phase();
   cli.advance(v * 1.03 * 0.05, rs);
   if (tick % 40 == 2) { cli.follow(hist[(tick + 1) % 3], first, 4.0); first = false; }
   cli.blend(0.2);
   if (tick > 40) syncErr = Math.max(syncErr, Math.abs(TrackPlates.wrapSym(cli.phase() - hist[(tick + 1) % 3], count)));
  }
  out(sc, "mapErr", mapErr); out(sc, "splitErr", splitErr); out(sc, "drawErr", drawErr); out(sc, "phaseErr", phaseErr); out(sc, "wrapJump", wrapJump);
  out(sc, "splashErr", splashErr); out(sc, "splashBad", splashBad);
  out(sc, "foldBad", foldBad); out(sc, "foldCell", foldN); out(sc, "repairBad", repairBad); out(sc, "packBad", packBad); out(sc, "syncErr", syncErr);
 }

 /**
  * TR-6 H R1 ③ / H R4 机炮穿甲打履带打几发断（H R4 调伤害的测法，TrackDamage 注释同）：静载环带，瞄下段第 2 格，命中点沿履带正态散布 σ（m），
  * 每发 dmg（TrackDamage.damage：机炮 / 高速穿甲，侧裙后 × 0.6；TrackPlates.hit 离销近两块分伤、再波及前后相邻一块），打到某块到 0 为止；
  * speed = 车速 m/s、每 0.25 s 一发（瞄点跟着车身，履带在瞄点下面走）；centre = 瞄点正好在一块板心上（否则板相位随机，瞄点可能落在销附近、
  * 两块分伤）。2000 次平均。
  */
 static double autoHits(WheelKind kind, int cells, double sigma, double speed, double dmg, boolean centre, long seed) {
  int[] pr = TrackPose.presets(kind)[0];
  int count = TrackLoop.linkCount(kind, cells, pr[0], pr[1], pr[0], pr[1]);
  double rs = TrackPlates.restStep(kind, cells, pr[0], pr[1], pr[0], pr[1]);
  TrackLoop lp = TrackLoop.of(kind, new double[cells], pr[0], pr[1], pr[0], pr[1]);
  double[] pt = new double[4];
  double zAim = -16.0 * (cells - 1 - 2);
  double sAim = TrackPlates.nearestArc(lp, 0.0, zAim);
  Random rnd = new Random(seed);
  double total = 0;
  for (int trial = 0; trial < 2000; trial++) {
   TrackPlates tp = new TrackPlates(count);
   tp.setPhase(rnd.nextDouble() * count);
   if (centre) { double f = tp.coord(lp, sAim); tp.setPhase(tp.phase() + f - Math.rint(f)); }
   int hits = 0;
   while (hits < 1000) {
    hits++;
    lp.point(sAim + rnd.nextGaussian() * sigma * 16.0, pt);
    if (tp.hit(lp, pt[0], pt[1], dmg) >= 0) break;
    tp.advance(speed * 0.25, rs);
   }
   total += hits;
  }
  return total / 2000.0;
 }

 /**
  * TR-6 F R2 台阶辅助斜坡跟着轮子走是连续的（生产 WheelGround.sample）：挂点沿 heading 每次挪 Δ = 1 cm 重采一次条带（同游戏每 tick 重采），
  * hubJump = 轮心正下方剖面高度一步的变化超出 坡度 × Δ 的部分；worldShift = 同一世界点前后两次采的剖面高度差（剖面不随采样格变）；
  * below = 剖面低于真方块顶多少（棱角不被削）；rampErr = 与解析斜坡 max(地面, 顶 − 坡度 × 到棱的距离，坡脚按 FOOT_BLEND 抛物线圆滑；
  * dilate 时棱先往低的那边挪 DILATE_EDGE、挪过的那段算台阶顶) 的差。地形：1 格台阶上 / 下、
  * 0.25 m 坎（2 m 长）、两级楼梯（每级 1 m；hubJump / rampErr 不算——楼梯本身在下一级棱上就有一道竖直边）、斜 30° 过 1 格台阶、
  * 1 m 宽 1 格深的沟（两道斜坡相交）；棱都不在 0.25 m 整数倍上；stepMax 1 / 1.9（端轮抬高）× dilate 开关 × 中线 / 三线宽度采样；
  * 每次在轮心 ±0.85 m（轮半径 + 0.25 m）内每 5 cm 一点。
  * 改前（采样格跟着挂点、dilate 膨胀一格）同场景 hubJump / worldShift ≈ 0.1–0.15 m。
  */
 static void groundRamp() {
  String sc = "groundramp_unit";
  double slope = WheelTuning.STEP_ASSIST_SLOPE, step = 0.01, e0 = 0.37;
  double hubJump = 0, worldShift = 0, below = 0, rampErr = 0;
  int cases = 0, samples = 0;
  for (int tc = 0; tc < 6; tc++) for (double stepMax : new double[]{1.0, 1.9}) for (int mode = 0; mode < 3; mode++) {
   final int t = tc;
   Terrain ter = (x, z) -> {
    switch (t) {
     case 1: return z < e0 ? 63.0 : 64.0;
     case 2: return z < e0 && z > e0 - 2.0 ? 63.25 : 63.0;
     case 3: return z < e0 - 1.0 ? 65.0 : z < e0 ? 64.0 : 63.0;
     case 5: return z < e0 && z > e0 - 1.0 ? 63.0 : 64.0;
     default: return z < e0 ? 64.0 : 63.0;
    }
   };
   WheelHeightProbe probe = (x, z, top, bottom) -> { double g = ter.h(x, z); return g >= bottom ? Math.min(g, Math.ceil(top)) : Double.NaN; };
   double ang = tc == 4 ? Math.toRadians(30) : 0.0;
   WheelVec hd = new WheelVec(-Math.sin(ang), 0, -Math.cos(ang));
   boolean stairs = tc == 3;
   cases++;
   WheelGround prev = null;
   double prevHub = Double.NaN, cHub = 0, cWorld = 0, cBelow = 0, cRamp = 0, wAt = Double.NaN, rAt = Double.NaN;
   int nStep = (int) Math.round(7.0 / step);
   for (int i = 0; i <= nStep; i++) {
    double along = 3.5 - i * step;   // 沿 heading 到棱（z = e0 那条线）的有符号距离：正 = 还没到
    WheelVec a = new WheelVec(0.3 + Math.sin(ang) * along, 64.6, e0 + Math.cos(ang) * along);
    WheelGround g = WheelGround.sample(probe, a, hd, 3.0, 0.6, 0.4, 0L, stepMax, mode == 1, mode == 2 ? 0.3 : 0.0);
    double hub = g.heightAt(0.0);
    if (!Double.isNaN(prevHub) && !stairs) cHub = Math.max(cHub, Math.abs(hub - prevHub) - slope * step);
    prevHub = hub;
    // 量轮子够得着的那段（轮半径 + 0.25 m 内；条带两头另多采了前瞻 + 斜坡长，再远的斜坡源可能已出条带）；离竖直边 3 mm 内的点不比
    // （楼梯第一级棱上本来就有一道竖直边：低侧斜坡顶 64、踏面被上一级斜坡盖到 64.4；二分误差 ≈ 1 mm 内哪一侧都对）
    double wz = mode == 1 ? WheelGround.DILATE_EDGE * Math.cos(ang) : 0.0;   // 履带 dilate：台阶顶往低的那边加宽（沿剖面 DILATE_EDGE）
    for (double o = -0.85; o <= 0.85 + 1e-9; o += 0.05) {
     WheelVec p = a.addScaled(hd, o);
     if (stairs && (Math.abs(p.z - e0 - wz) < 0.003 || Math.abs(p.z - (e0 - 1.0) - wz) < 0.003)) continue;
     double s = (p.x - g.ox) * g.dx + (p.z - g.oz) * g.dz, hp = g.heightAt(s);
     double real = ter.h(p.x, p.z);
     cBelow = Math.max(cBelow, real - hp);
     samples++;
     if (prev != null) {
      double sp = (p.x - prev.ox) * prev.dx + (p.z - prev.oz) * prev.dz, dw = Math.abs(hp - prev.heightAt(sp));
      if (dw > cWorld) { cWorld = dw; wAt = (p.z - e0) / Math.cos(ang); }
     }
     if (!stairs) {
      // 解析：到每道棱（沿剖面线的距离）的斜坡取最高，台阶辅助只认比本处高、高出不超过 stepMax 的那头；{棱 z, 顶, 低的那边 ±z}，
      // dilate 时棱往低的那边挪 wz、挪过的那段算台阶顶
      double zz = p.z, ds = 1.0 / Math.cos(ang), base = real;
      double[][] eg = t == 2 ? new double[][]{{e0, 63.25, 1}, {e0 - 2.0, 63.25, -1}} : t == 5 ? new double[][]{{e0, 64.0, -1}, {e0 - 1.0, 64.0, 1}}
        : t == 1 ? new double[][]{{e0, 64.0, -1}} : new double[][]{{e0, 64.0, 1}};
      for (double[] q : eg) { double u = (zz - q[0]) * q[2]; if (u >= 0 && u < wz) base = Math.max(base, q[1]); }
      double want = base;
      for (double[] q : eg) {
       double rise = q[1] - base;
       if (!(rise > 0) || rise > stepMax + 1e-9) continue;
       // 坡脚按 WheelGround.FOOT_BLEND 抛物线接平地（这里独立写一遍）
       double x = rise / slope - Math.abs(zz - q[0] - q[2] * wz) * ds, hb = 0.5 * WheelGround.FOOT_BLEND;
       double f = x <= -hb ? 0.0 : x >= hb ? x : (x + hb) * (x + hb) / (2.0 * WheelGround.FOOT_BLEND);
       want = Math.max(want, Math.min(q[1], base + slope * f));
      }
      if (Math.abs(hp - want) > cRamp) { cRamp = Math.abs(hp - want); rAt = (zz - e0) * ds; }
     }
    }
    prev = g;
   }
   hubJump = Math.max(hubJump, cHub); worldShift = Math.max(worldShift, cWorld); below = Math.max(below, cBelow); rampErr = Math.max(rampErr, cRamp);
   System.out.println(String.format(java.util.Locale.ROOT, "D %s terrain=%d stepMax=%.1f mode=%d hubJump=%.5f worldShift=%.5f @%+.3f below=%.5f rampErr=%.5f @%+.3f",
     sc, tc, stepMax, mode, cHub, cWorld, wAt, cBelow, cRamp, rAt));
  }
  out(sc, "cases", cases); out(sc, "samples", samples);
  out(sc, "hubJump", hubJump); out(sc, "worldShift", worldShift); out(sc, "below", below); out(sc, "rampErr", rampErr);
  // TR-6 F R3 主线程省采样：WheelColumnMemo（同一方块列只扫一次）结果与不缓存逐值相同（每格交替高低 / 随机 0–1 格 / 1 格台阶，
  // 方块对齐地形，每步 1 cm，斜 7° 走）
  double memoDiff = 0;
  for (int tc = 0; tc < 3; tc++) {
   final int t = tc;
   final java.util.Random rnd = new java.util.Random(11 + tc);
   final double[] rh = new double[400];
   for (int i = 0; i < 400; i++) rh[i] = rnd.nextInt(2);
   // 同 WheelLevelProbe：从 ⌊top⌋ 那格往下扫到 ⌊bottom⌋，第一块实心方块的顶（地面以下全实心）
   WheelHeightProbe probe = (x, z, top, bottom) -> {
    int bz = (int) Math.floor(z) + 200, bx = (int) Math.floor(x);
    int g = t == 0 ? 63 + ((bz + bx) & 1) : t == 1 ? 63 + (int) rh[Math.floorMod(bz * 7 + bx, 400)] : (bz < 200 ? 64 : 63);
    int y0 = (int) Math.floor(top), y1 = (int) Math.floor(bottom);
    return g - 1 > y0 ? y0 + 1.0 : g - 1 >= y1 ? g : Double.NaN;
   };
   double ang = Math.toRadians(7);
   WheelVec hd = new WheelVec(-Math.sin(ang), 0, -Math.cos(ang));
   for (int i = 0; i <= 600; i++) {
    double along = 3.0 - i * 0.01;
    WheelVec a = new WheelVec(0.31 + Math.sin(ang) * along, 64.6, 0.13 + Math.cos(ang) * along);
    WheelGround fresh = WheelGround.sample(probe, a, hd, 3.0, 0.75, 0.4, 0L, 1.0, true, 0.35);
    WheelGround memo = WheelGround.sample(new WheelColumnMemo(probe), a, hd, 3.0, 0.75, 0.4, 0L, 1.0, true, 0.35);
    for (int k = 0; k < fresh.heights.length; k++) memoDiff = Math.max(memoDiff, Double.compare(fresh.heights[k], memo.heights[k]) == 0 ? 0 : 1);
    if (fresh.knotS != null) for (int k = 0; k < fresh.knotS.length; k++) memoDiff = Math.max(memoDiff, fresh.knotS[k] == memo.knotS[k] ? 0 : 1);
   }
  }
  out(sc, "memoDiff", memoDiff);
 }

 /** TR-6 H R4 大口径穿甲一发：同一瞄点（下段第 2 格）、板相位随机（含打在销上），一发打断的比例（2000 次）。 */
 static double bigOnce(WheelKind kind, int cells, long seed) {
  int[] pr = TrackPose.presets(kind)[0];
  int count = TrackLoop.linkCount(kind, cells, pr[0], pr[1], pr[0], pr[1]);
  TrackLoop lp = TrackLoop.of(kind, new double[cells], pr[0], pr[1], pr[0], pr[1]);
  double[] pt = new double[4];
  lp.point(TrackPlates.nearestArc(lp, 0.0, -16.0 * (cells - 1 - 2)), pt);
  Random rnd = new Random(seed);
  int broke = 0;
  for (int trial = 0; trial < 2000; trial++) {
   TrackPlates tp = new TrackPlates(count);
   tp.setPhase(rnd.nextDouble() * count);
   if (tp.hit(lp, pt[0], pt[1], TrackDamage.damage(TrackDamage.BIG_AP, false, false)) >= 0) broke++;
  }
  return broke / 2000.0;
 }

 /**
  * C R7（协调定 10-30）开火时机扫描：`*Gone_ / late*Gone_ / unwind*` 各族打断 / 打掉端轮那一发晚 0 / 1 / 2 / 3 / 5 / 8 tick 各跑一遍（名字后缀
  * ~tick，门同组；回放只录 0 那一档）。tick = 游戏 tick（20 Hz = 这里 3 步）：游戏里打中 / 断开在服务端 tick 里处理，损伤标志与地面条带同一 tick
  * 一起交给物理（WheelBlockEntityBase：WheelSpec 里 cmd 与 ground 一起放）；这里地面只在 step % 3 == 0 重采，按 1 步挪会出现"标志已变、地面还是
  * 上一 tick 的"（光负重轮在还没进条带的链条上掉 1 个齿高 = 0.0156 m），游戏里没有这一相位。扫描分给几个进程并行（Python 起 --jobs 个 JVM）：每个扫描项按出现顺序编号，第 SHARD_K 个进程跑编号
  * 模 SHARD_N 余 SHARD_K 的；SHARD_K > 0 的进程只跑扫描项（sweepWorker）。
  */
 static final int[] SHOTS = {0, 1, 2, 3, 5, 8};
 static int SHARD_K = 0, SHARD_N = 1, shardSeq = 0;
 static boolean sweepWorker = false;
 /** 这一扫描项（名字 sc）归不归本进程跑；调试时环境变量 TR5_ONLY = 正则只跑名字匹配的（--tr5 时其余缺的门不算失败）。 */
 static boolean shard(String sc) {
  String only = System.getenv("TR5_ONLY");
  if (only != null && !sc.matches(only)) return false;
  return shardSeq++ % SHARD_N == SHARD_K;
 }
 static String shotTag(int shot) { return shot == 0 ? "" : "~" + shot; }

 public static void main(String[] args) {
  for (int i = 0; i + 2 < args.length; i++) if (args[i].equals("shard")) { SHARD_K = Integer.parseInt(args[i + 1]); SHARD_N = Integer.parseInt(args[i + 2]); }
  sweepWorker = SHARD_K > 0 || System.getenv("TR5_ONLY") != null;
  // C R9 原型对比：TR5_PBD = 滑落那截按位置约束链（TrackChainPbd）
  TrackUnwind.PBD_CURL = System.getenv("TR5_PBD") != null;
  // C R14 分阶段：只在整条离地（悬空断）时用物理链，贴地照现规则铺法；C R21 第一阶段上线：台架默认跟游戏（开），TR5_AIR_OFF = 关（对照现规则铺法）
  TrackUnwind.PBD_AIR = System.getenv("TR5_AIR_OFF") == null;
  boolean dumping = args.length > 0 && args[0].equals("dump");
  if (!(args.length > 0 && args[0].equals("tr5")) && !sweepWorker) groundRamp();
  // --tr5：只跑 TR-5 断带链条场景（开发时快速看；完整验收跑全部）
  boolean only5 = args.length > 0 && args[0].equals("tr5") || sweepWorker;
  WheelKind[] kinds = {WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY};
  int[] widths = {4, 5};
  int[] cellsN = {5, 6};
  double[][] masses = {{8000, 20000}, {30000, 60000}};
  for (int ki = 0; ki < 2; ki++) {
   WheelKind kind = kinds[ki];
   int W = widths[ki], NC = cellsN[ki];
   double vmax = WheelTuning.driveSpeed(kind, 256);
   for (double m : masses[ki]) {
    if (only5) continue;
    String t = kind.id + "_" + (Math.round(m / 100) / 10.0) + "t";
    boolean rep = dumping && m == masses[ki][0];
    // A 落地静置：接地点离地 0.3 m 释放
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.3);
     p.measure = true; p.run(1.5);
     p.liftoffs = 0;
     double vrest = 0;
     for (int i = 0; i < 150; i++) p.tick();
     for (int i = 0; i < 60; i++) { p.tick(); vrest = Math.max(vrest, p.vel.length() + p.omega.length()); }
     double sag = 0; for (int k = 0; k < 2 * NC; k++) sag += p.last.compression()[k] / (2 * NC) / kind.travel;
     double hubErr = 0;
     for (int k = 0; k < 2 * NC; k++) hubErr = Math.max(hubErr, Math.abs(p.anchors[k].y - CarTireMount.staticHubDrop(kind) - (BY + 2.0 / 16.0)));
     double visOff = 0;
     for (int k = 0; k < 2 * NC; k++) visOff = Math.max(visOff, Math.abs(TrackPose.of(kind, p.last.compression()[k], 0, true, true, true).roadPosY));
     out("settle_" + t, "sag", sag); out("settle_" + t, "lateLift", p.liftoffs); out("settle_" + t, "restMotion", vrest);
     out("settle_" + t, "hubErr", hubErr); out("settle_" + t, "clear", p.clearance()); out("settle_" + t, "visOff", visOff);
     p.common("settle_" + t);
    }
    // B 起步到 256 RPM 目标速 + 满刹
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     p.rpmL = p.rpmR = -256; p.accel = 4.0;
     if (rep) p.rec = new ArrayList<>();
     double t80 = -1, top = 0;
     for (int i = 0; i < 60 * 10; i++) { p.tick(); top = Math.max(top, p.speed()); if (t80 < 0 && p.speed() >= 0.8 * vmax) t80 = i * DT; }
     double yawDrift = Math.abs(p.yaw());
     out("accel_" + t, "t80", t80 < 0 ? 99 : t80); out("accel_" + t, "top", top); out("accel_" + t, "topRel", top / vmax);
     out("accel_" + t, "yaw", yawDrift);
     p.common("accel_" + t);
     p.maxPitchDeg = 0; p.liftoffs = 0; p.satSteps = 0; p.wheelSteps = 0;
     double v0 = p.speed(); WheelVec start = p.pos;
     p.rpmL = p.rpmR = 0; p.accel = 0; p.brake = 1;
     int guard = 0;
     while (p.speed() > 0.3 && guard++ < 60 * 20) p.tick();
     p.run(1.0);
     out("brake_" + t, "dist", p.pos.sub(start).length()); out("brake_" + t, "ideal", v0 * v0 / (2 * WheelTuning.MU * WheelTuning.G));
     out("brake_" + t, "kinetic", p.pos.sub(start).length() / (v0 * v0 / (2 * WheelTuning.MU * WheelTuning.G)));
     out("brake_" + t, "locked", p.slideSteps > 0 ? (double) p.lockSteps / p.slideSteps : 0);
     p.common("brake_" + t);
     if (p.rec != null) dump("drive_" + kind.id, p, "256 RPM 起步 → 红石满刹：履带抱死滑行（画面停转）", "flat");
    }
    // 倒车：正转速 = 后退
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(2.0); p.rpmL = p.rpmR = 64; p.accel = 2.0; p.run(6.0);
     out("reverse_" + t, "vRel", p.speed() / WheelTuning.driveSpeed(kind, -64));
    }
    // C 两侧转速差转弯：8 m/s 直行后右侧降到一半 → 右转
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(1.0); p.vel = new WheelVec(0, 0, -8); p.rpmL = p.rpmR = p.rpmFor(8); p.accel = 2.0; p.run(1.0);
     p.measure = true; p.rpmR = p.rpmFor(4);
     if (rep) p.rec = new ArrayList<>();
     double turned = p.turnFor(6.0);
     out("diffturn_" + t, "turned", Math.abs(turned)); out("diffturn_" + t, "rightTurn", turned > 0 ? 1 : 0);
     out("diffturn_" + t, "latG", p.maxLatG); out("diffturn_" + t, "v", p.speed());
     p.common("diffturn_" + t);
     if (p.rec != null) dump("diffturn_" + kind.id, p, "8 m/s，右侧转速降到一半 → 右转", "flat");
    }
    // C' 原地转向：左侧前进 3 m/s、右侧后退 3 m/s
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     WheelVec start = p.pos;
     p.rpmL = p.rpmFor(3); p.rpmR = p.rpmFor(-3); p.accel = 2.0;
     if (rep) p.rec = new ArrayList<>();
     double turned = p.turnFor(5.0);
     double yawRate = p.omega.y;
     out("pivot_" + t, "turned", Math.abs(turned)); out("pivot_" + t, "rightTurn", turned > 0 ? 1 : 0);
     out("pivot_" + t, "drift", new WheelVec(p.pos.x - start.x, 0, p.pos.z - start.z).length());
     out("pivot_" + t, "kinRatio", Math.abs(yawRate) / (3.0 / ((W - 1 + 2 * kind.anchorSide) / 2.0)));
     p.common("pivot_" + t);
     // 松开：两侧转速归零 → 停住
     p.rpmL = p.rpmR = 0; p.brake = 1; p.run(2.0);
     out("pivot_" + t, "stopYawRate", Math.abs(p.omega.y));
     if (p.rec != null) dump("pivot_" + kind.id, p, "左侧前进、右侧后退 → 原地右转", "flat");
    }
    // C'' 直线不跑偏：两侧同转速 10 m/s 跑 6 s
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(1.0); p.rpmL = p.rpmR = p.rpmFor(10); p.accel = 4.0; p.measure = true;
     double turned = p.turnFor(6.0);
     out("straight_" + t, "yaw", Math.abs(turned)); out("straight_" + t, "lateral", Math.abs(p.pos.x));
    }
    // D 8 m/s 过 0.25 m 坎（6 m 长）
    {
     Terrain bump = (x, z) -> (z < -30 && z > -36) ? 63.25 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, bump, 0.0);
     p.run(1.0); p.vel = new WheelVec(0, 0, -8); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(8); p.accel = 2.0;
     p.run(6.0);
     out("bump_" + t, "vEnd", p.speed());
     p.common("bump_" + t);
    }
    // D' 1 格台阶（台阶辅助），3 m/s
    {
     Terrain stepT = (x, z) -> z < -12 ? 64.0 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, stepT, 0.0);
     p.run(1.0); p.vel = new WheelVec(0, 0, -3); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(3); p.accel = 4.0;
     if (rep) p.rec = new ArrayList<>();
     double minV = 99;
     for (int i = 0; i < 60 * 9; i++) { p.tick(); if (-p.pos.z > 8 && -p.pos.z < 18) minV = Math.min(minV, p.speed()); }
     out("step1_" + t, "up", -p.pos.z > 20 && p.clearance() > 0 && p.pos.y > 64.0 ? 1 : 0); out("step1_" + t, "minV", minV);
     p.common("step1_" + t);
     if (p.rec != null) dump("step_" + kind.id, p, "3 m/s 上 1 格台阶（台阶辅助）", "step");
    }
    // E 楼梯坡（每 1 m 升 0.5 m ≈ 26.6°），3 m/s 起爬
    {
     Terrain stairs = (x, z) -> { double d = -z - 8; if (d < 0) return 63.0; if (d >= 10) return 68.0; return 63.0 + 0.5 * Math.floor(d + 1); };
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, stairs, 0.0);
     p.run(1.0); p.vel = new WheelVec(0, 0, -3); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(4); p.accel = 6.0;
     double minV = 99; boolean crest = false;
     for (int i = 0; i < 60 * 16; i++) { p.tick(); double d = -p.pos.z - 8 - NC / 2.0; if (d > 1 && d < 9) minV = Math.min(minV, p.speed()); if (d > 12) { crest = true; break; } }
     out("climb_" + t, "crest", crest ? 1 : 0); out("climb_" + t, "minV", minV);
     p.common("climb_" + t);
    }
    // E' 驻坡：停在楼梯坡中段，红石满刹 5 s
    {
     Terrain stairs = (x, z) -> 63.0 + 0.5 * Math.floor(-z + 1);
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, stairs, 2.0);
     double a = Math.atan(0.5);
     p.qx = Math.sin(a / 2); p.qw = Math.cos(a / 2);
     p.brake = 1;
     p.run(4.0);
     WheelVec start = p.pos; p.measure = true;
     for (int i = 0; i < 300; i++) p.tick();
     out("hold_" + t, "drift", p.pos.sub(start).length());
    }
    // F 跌落 1 m
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 1.0);
     p.measure = true;
     double restY = p.pos.y - 1.0;
     boolean touched = false; double rebound = 0;
     for (int i = 0; i < 60 * 5; i++) {
      p.tick();
      if (!touched && p.last.contacts() > 0) touched = true;
      if (touched && p.vel.y > 0) rebound = Math.max(rebound, p.pos.y - restY);
     }
     out("drop_" + t, "rebound", rebound);
     p.common("drop_" + t);
    }
    // H 平地停车抖动
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(4.0);
     double sum = 0; for (int i = 0; i < 300; i++) { p.tick(); sum += p.vel.dot(p.vel) + p.omega.dot(p.omega); }
     out("jitter_" + t, "rms", Math.sqrt(sum / 300));
    }
    // TR-2 I 越障：1.5 格墙（车体碰地按方块）。默认构型越障 1 格 → 顶住上不去；马克菱形（端轮抬高，越障 ≈1.9 格）→ 开上去
    for (int sh : new int[]{0, 2}) {
     Terrain wall = (x, z) -> z < -12 ? 64.5 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, wall, 0.0);
     p.boxHull = true; p.preset(sh); p.terrainParam = 1.5;
     p.run(1.0); p.vel = new WheelVec(0, 0, -2); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(2.5); p.accel = 4.0;
     if (rep) p.rec = new ArrayList<>();
     p.run(12.0);
     String sc = (sh == 0 ? "wallD_" : "wallM_") + t;
     out(sc, "up", -p.pos.z - NC / 2.0 > 12.3 && p.pos.y > 65.5 ? 1 : 0); out(sc, "rear", -p.pos.z - NC / 2.0);
     p.common(sc);
     if (p.rec != null) dump((sh == 0 ? "wallD_" : "wallM_") + kind.id, p, (sh == 0 ? "默认构型（越障 1 格）" : "马克菱形（越障 "
       + String.format(java.util.Locale.ROOT, "%.1f", p.climbF) + " 格）") + "2.5 m/s 开向 1.5 格墙", "wall");
    }
    // TR-2 J 下沟再爬出：比车长 3 格的宽沟、1.5 格深（车整个掉进去，再爬对面的沟壁）。默认（越障 1 格）爬不出；马克（≈1.9 格）爬出来
    for (int sh : new int[]{0, 2}) {
     double far = -12 - (NC + 3);
     Terrain ditch = (x, z) -> (z < -12 && z > far) ? 61.5 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, ditch, 0.0);
     p.boxHull = true; p.preset(sh); p.terrainParam = 1.5;
     p.run(1.0); p.vel = new WheelVec(0, 0, -2); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(2.5); p.accel = 4.0;
     if (rep) p.rec = new ArrayList<>();
     p.run(20.0);
     String sc = (sh == 0 ? "ditchD_" : "ditchM_") + t;
     out(sc, "crossed", -p.pos.z - NC / 2.0 > -far + 0.3 && p.pos.y > 63.8 ? 1 : 0); out(sc, "rear", -p.pos.z - NC / 2.0);
     p.common(sc);
     if (p.rec != null) dump((sh == 0 ? "ditchD_" : "ditchM_") + kind.id, p, (sh == 0 ? "默认构型" : "马克菱形") + " 2.5 m/s 开进 1.5 格深的宽沟再爬对面沟壁", "ditch");
    }
    // TR-3 L 过路肩：0.375 m 高、0.5 m 长的坎（边缘落在格界附近也一样），2 m/s，默认加速度：画面履带下段不穿进坎里
    {
     Terrain kerb = (x, z) -> (z < -10.25 && z > -10.75) ? 63.375 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, kerb, 0.0);
     p.run(1.0); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(2); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     if (rep) p.rec = new ArrayList<>();
     double pen = 0;
     for (int i = 0; i < 60 * 10; i++) { p.tick(); pen = Math.max(pen, p.beltPen()); }
     out("kerb_" + t, "beltPen", pen); out("kerb_" + t, "past", -p.pos.z - NC / 2.0 > 11.5 ? 1 : 0);
     p.common("kerb_" + t);
     if (p.rec != null) dump("kerb_" + kind.id, p, "2 m/s 过 0.375 m 高的路肩：履带下段包住坎角、不穿进去", "kerb");
    }
    // TR-3 M 停在 1 格台阶前、默认加速度（2 m/s²）起步开上去（原来按设定加速度封顶，31° 虚拟坡要 5.2 m/s² 才停得住）
    {
     Terrain stepT = (x, z) -> z < -NC / 2.0 - 1.5 ? 64.0 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, stepT, 0.0);
     p.run(1.0); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     if (rep) { p.rec = new ArrayList<>(); p.recEvery = 6; }
     p.run(15.0);
     if (p.rec != null) dump("step1d_" + kind.id, p, "停在 1 格台阶前、默认设定起步开上去", "step1");
     out("step1d_" + t, "up", -p.pos.z > NC + 2 && p.pos.y > 64.0 ? 1 : 0);
     out("step1d_" + t, "pingPong", p.pingPong(2.5));
     out("step1d_" + t, "beltPen", p.beltPen());
     p.common("step1d_" + t);
    }
    // TR-3 N 坑里爬出（用户截图）：1 格深的坑、出口两级 1 格台阶，默认加速度
    {
     double s1 = -NC / 2.0 - 1.5, s2 = s1 - NC - 1;
     Terrain pit = (x, z) -> z < s2 ? 64.0 : z < s1 ? 63.0 : 62.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, pit, -1.0);
     p.boxHull = true;
     p.run(2.0); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     if (rep) { p.rec = new ArrayList<>(); p.recEvery = 6; }
     p.run(25.0);
     if (p.rec != null) dump("pit_" + kind.id, p, "1 格深的坑里起步，出口两级 1 格台阶", "pit");
     out("pit_" + t, "out", -p.pos.z > -s2 + NC / 2.0 + 1 && p.pos.y > 65.0 ? 1 : 0);
     out("pit_" + t, "pingPong", p.pingPong(2.5));
     p.common("pit_" + t);
    }
    // TR-3 O 30° 光滑坡（5 m 高），默认加速度从坡脚起爬
    {
     double z0 = -NC / 2.0 - 1.0, tan = Math.tan(Math.toRadians(30));
     Terrain ramp = (x, z) -> { double d = z0 - z; return d <= 0 ? 63.0 : 63.0 + Math.min(5.0, d * tan); };
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, ramp, 0.0);
     p.run(1.0); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     double minV = 99; boolean top = false;
     if (rep) { p.rec = new ArrayList<>(); p.recEvery = 6; }
     for (int i = 0; i < 60 * 25; i++) { p.tick(); double d = z0 - p.pos.z - NC / 2.0; if (d > 2 && d < 7) minV = Math.min(minV, p.speed()); if (p.pos.y > 68.5) { top = true; break; } }
     if (p.rec != null) { dump("ramp30_" + kind.id, p, "30° 光滑坡（5 m 高），默认设定从坡脚起爬", "ramp"); }
     out("ramp30_" + t, "top", top ? 1 : 0); out("ramp30_" + t, "minV", minV);
     p.common("ramp30_" + t);
    }
    // TR-3 P 液气悬挂：平地静置后整车升到最高 → 车身升高 = 最大升高；只升前半 → 抬头；全程不抖、履带不穿地
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(3.0);
     double y0 = p.pos.y, hmax = TrackPose.hydroMax(kind);
     p.hydro = new double[2 * NC];
     java.util.Arrays.fill(p.hydro, hmax);
     p.run(4.0);
     double rise = p.pos.y - y0, pen = p.beltPen(), motion = 0;
     for (int i = 0; i < 120; i++) { p.tick(); motion = Math.max(motion, p.vel.length() + p.omega.length()); pen = Math.max(pen, p.beltPen()); }
     out("hydro_" + t, "riseErr", Math.abs(rise - hmax)); out("hydro_" + t, "motion", motion);
     for (int i = 0; i < 2 * NC; i++) p.hydro[i] = (i % NC) < NC / 2 ? hmax : 0.0;
     p.run(4.0);
     double expect = Math.toDegrees(Math.atan(hmax / (NC / 2.0)));
     out("hydro_" + t, "pitchRatio", p.rollPitchDeg()[1] / expect);
     out("hydro_" + t, "beltPen", Math.max(pen, p.beltPen()));
    }
    // TR-4 A1 自动档：平地 256 RPM 起步，一路升到 6 档（不跳档、不降档）；第一次升档时纵向加速度掉一下再回来
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     p.rpmL = p.rpmR = -256; p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     if (rep) { p.rec = new ArrayList<>(); p.recEvery = 6; }
     // 换档一晃：第一次"换档前还在明显加速"（≥ 0.5 m/s²）的升档，换档那 0.25 s 里最小加速度 / 换档前加速度
     double prevV = p.speed(), aPrev = 0, aBefore = 0, aDip = 99; int shiftAt = -1; boolean wasShift = false;
     for (int i = 0; i < 60 * 45; i++) {
      p.tick(); p.trackGear();
      double a = (p.speed() - prevV) / DT; prevV = p.speed();
      boolean sh = p.solver.gearbox().shifting();
      if (shiftAt < 0 && sh && !wasShift && aPrev >= 0.5) { shiftAt = i; aBefore = aPrev; }
      if (shiftAt >= 0 && i - shiftAt < 15) aDip = Math.min(aDip, a);
      wasShift = sh; aPrev = a;
     }
     out("gears_" + t, "ups", p.ups); out("gears_" + t, "downs", p.downs); out("gears_" + t, "skips", p.skips);
     out("gears_" + t, "top", p.gearHi); out("gears_" + t, "topRel", p.speed() / vmax);
     out("gears_" + t, "dipRatio", aBefore > 0 ? aDip / aBefore : 9);
     if (p.rec != null) dump("gears_" + kind.id, p, "平地 256 RPM 起步：1 → 6 档逐级升档，最终直驱地速", "flat");
     // TR-5 R1 停转（转速归零）后变速箱照走：负荷马上回 0、刹停后转速回怠速（原来不步进，停在最后开车那一下 → 停车还是开车的声音）
     p.rec = null; p.rpmL = p.rpmR = 0; p.accel = 0;
     p.run(0.5);
     double loadOff = p.solver.gearbox().load();
     p.brake = 1; p.run(8.0);
     out("gears_" + t, "loadOff", loadOff);
     out("gears_" + t, "idleAfter", Math.abs(p.solver.gearbox().engine() - TrackGearbox.IDLE));
     out("gears_" + t, "loadAfter", p.solver.gearbox().load());
    }
    // TR-4 A1 坡上：30° 坡（同 ramp30）自动降到低档，坡上不升档；倒车挂倒档到设定速度
    {
     double z0 = -NC / 2.0 - 1.0, tan = Math.tan(Math.toRadians(30));
     Terrain ramp = (x, z) -> { double d = z0 - z; return d <= 0 ? 63.0 : 63.0 + Math.min(5.0, d * tan); };
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, ramp, 0.0);
     p.run(1.0); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(6); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     if (rep) { p.rec = new ArrayList<>(); p.recEvery = 6; }
     int upsOnRamp = 0, lo = 99;
     for (int i = 0; i < 60 * 25; i++) {
      int before = p.ups; p.tick(); p.trackGear();
      double d = z0 - p.pos.z - NC / 2.0;
      if (d > 2 && d < 7) { upsOnRamp += p.ups - before; lo = Math.min(lo, p.solver.gearbox().gear()); }
      if (p.pos.y > 68.5) break;
     }
     out("hillgear_" + t, "upsOnRamp", upsOnRamp); out("hillgear_" + t, "lowGear", lo);
     if (p.rec != null) { dump("hillgear_" + kind.id, p, "6 m/s 冲 30° 坡：上坡掉速自动降到 1–2 档，坡上不升档", "ramp"); }
     TrackSimProbe q = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     q.run(1.0);
     q.rpmL = q.rpmR = q.rpmFor(-3); q.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     q.run(1.0); int g1 = q.solver.gearbox().gear();
     q.run(9.0);
     out("revgear_" + t, "gear", g1 < 0 ? 1 : 0); out("revgear_" + t, "vRel", q.speed() / -3.0);
    }
    // TR-4 A2 履带宽度：左侧履带外半边压在 1 格高方块上（中线在方块外 5 cm）；改前只采中线 → 外半边穿进方块
    {
     for (int wide = 0; wide < 2; wide++) {
      noWide = wide == 0; noCaps = noWide;
      // 地形按世界坐标：车身质心在世界原点、船坞 x = W/2
      double x0 = CarTireMount.anchor(0, (int) BY, 0, new WheelVec(-1, 0, 0), kind).x - W / 2.0;
      Terrain edge = (x, z) -> x < x0 - 0.05 ? 64.0 : 63.0;
      TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, edge, 1.3);
      p.terrainX0 = x0 - 0.05;
      if (noWide) { p.hullSag = 0.01; p.hullDamp = 2.0; }   // 改前对照：车体照改前（硬了轻型车从方块边慢慢滑上去，量不到"只采中线"的穿模）
      if (rep) p.rec = new ArrayList<>();
      p.brake = 1; p.run(4.0);
      String sc = (noWide ? "edgeOld_" : "edge_") + t;
      if (p.rec != null) dump((noWide ? "edgeOld_" : "edge_") + kind.id, p, noWide ? "改前：只采履带中线（外半边穿进方块）"
        : "TR-4：履带按整条宽度接地（朝悬空侧倾、不穿）", "edge");
      out(sc, "pen", p.beltPenWide(true)); out(sc, "roll", p.rollPitchDeg()[0]);
      out(sc, "rest", p.vel.length() + p.omega.length());
     }
     noWide = false; noCaps = false;
     // 15° 横坡（往右升高）上刹车静置：不溜、履带不穿进坡面
     for (int wide = 0; wide < 2; wide++) {
      noWide = wide == 0; noCaps = noWide;
      double tan = Math.tan(Math.toRadians(15));
      Terrain side = (x, z) -> 63.0 + x * tan;
      TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, side, 1.0 + W * tan);
      p.brake = 1; p.run(3.0);
      WheelVec start = p.pos; p.run(3.0);
      String sc = (noWide ? "sideOld_" : "side_") + t;
      out(sc, "pen", p.beltPenWide()); out(sc, "creep", p.pos.sub(start).length());
      out(sc, "roll", Math.abs(p.rollPitchDeg()[0]));
     }
     noWide = false; noCaps = false;
    }
    // TR-4 A3 损伤：右侧履带甩掉（光负重轮、不驱动不刹）/ 右侧主动轮坏（履带还在、不驱动）→ 两侧同转速前进时往右偏；
    // 左进右退"原地转向"变成绕右侧打转（中心漂走）；右侧中间一格负重轮没了 → 静置不晃、车身不擦地
    // CH-1 克里斯蒂悬挂：右侧履带甩掉照样由负重轮驱动（mode 2，flags 走生产 TrackDamage.flags(…, christie)）
    for (int mode = 0; mode < 3; mode++) {
     String tag = mode == 0 ? "thrown_" : mode == 1 ? "sprocket_" : "christie_";
     int f = mode == 0 ? (WheelCommand.TRACK_NO_DRIVE | WheelCommand.TRACK_BARE) : mode == 1 ? WheelCommand.TRACK_NO_DRIVE
       : TrackDamage.flags(TrackDamage.OFF, false, TrackDamage.FULL, false, true);
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.dmg = new int[2 * NC];
     for (int i = NC; i < 2 * NC; i++) p.dmg[i] = f;
     if (rep) p.rec = new ArrayList<>();
     p.run(1.5); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(4); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     double turned = p.turnFor(6.0);
     if (p.rec != null && mode < 2) dump(tag + kind.id, p, mode == 0 ? "右侧履带已甩掉（光负重轮、不驱动不刹），两侧同转速 4 m/s"
       : "右侧主动轮打坏（履带还在、不驱动），两侧同转速 4 m/s", "flat");
     out(tag + t, "turned", Math.abs(turned)); out(tag + t, "rightTurn", turned > 0 ? 1 : 0); out(tag + t, "v", p.speed());
     out(tag + t, "midLift", p.midLiftoffs);
     p.common(tag + t);
     TrackSimProbe q = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     q.dmg = p.dmg.clone();
     if (rep && mode == 0) q.rec = new ArrayList<>();
     q.run(1.5);
     WheelVec start = q.pos;
     q.rpmL = q.rpmFor(3); q.rpmR = q.rpmFor(-3); q.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     q.run(5.0);
     if (q.rec != null) dump("thrownpiv_" + kind.id, q, "右侧履带甩掉后想原地转向（左进右退）", "flat");
     out(tag + t, "pivotDrift", new WheelVec(q.pos.x - start.x, 0, q.pos.z - start.z).length());
    }
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.3);
     p.dmg = new int[2 * NC];
     p.dmg[NC + NC / 2] = WheelCommand.TRACK_LOST;
     p.measure = true; p.run(3.0);
     double rest = p.vel.length() + p.omega.length();
     out("lostwheel_" + t, "rest", rest); out("lostwheel_" + t, "clear", p.clearance());
     p.common("lostwheel_" + t);
    }
    // RB-1 反转刹车：6 m/s 前进时两侧传动杆反转（目标 −4 m/s、默认加速度档）→ 按刹车停下（原来按 2 m/s² 档位慢慢反向），停下后往后走
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(1.5);
     p.rpmL = p.rpmR = p.rpmFor(6); p.accel = WheelTuning.DRIVE_ACCEL_MAX;
     p.run(6.0);
     double v0 = p.speed(), tStop = Double.NaN, tt = 0;
     p.rpmL = p.rpmR = p.rpmFor(-4); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     while (tt < 6.0) { p.run(0.05); tt += 0.05; if (p.speed() < WheelTuning.REVERSE_BRAKE_SPEED) { tStop = tt; break; } }
     p.run(3.0);
     out("revBrake_" + t, "v0", v0);
     out("revBrake_" + t, "decel", Double.isNaN(tStop) ? 0.0 : (v0 - WheelTuning.REVERSE_BRAKE_SPEED) / tStop);
     out("revBrake_" + t, "vBack", p.speed());
    }
    // TR-2 K 跨沟：1.5 格宽、4 格深（车身比沟长，一冲而过不栽头）
    {
     Terrain gap = (x, z) -> (z < -12 && z > -13.5) ? 59.0 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, gap, 0.0);
     p.boxHull = true; p.terrainParam = 1.5;
     p.run(1.0); p.vel = new WheelVec(0, 0, -4); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(4); p.accel = 4.0;
     if (rep) p.rec = new ArrayList<>();
     p.run(10.0);
     out("gap_" + t, "crossed", -p.pos.z - NC / 2.0 > 13.8 && p.pos.y > 63.8 ? 1 : 0);
     p.common("gap_" + t);
     if (p.rec != null) dump("gap_" + kind.id, p, "4 m/s 跨 1.5 格宽的深沟", "gap");
    }
    // TR-5 B 上段松紧（客户端 TrackChain，同步 / 插值同游戏）：静置 → 猛拉（256 RPM 起步，默认设定）→ 满刹（抱死滑行）→ 停 → 倒车 3 m/s
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.0);
     p.run(1.5); p.chainOn(); p.run(1.0);
     if (rep) { p.rec = new ArrayList<>(); p.recEvery = 2; p.prec = new ArrayList<>(); }
     p.win = "rest"; p.run(1.0);
     p.win = null; p.rpmL = p.rpmR = -256; p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT; p.run(0.5);
     p.win = "pull"; p.run(3.0);
     p.win = null; p.run(2.5);
     double vb = p.speed();
     p.rpmL = p.rpmR = 0; p.accel = 0; p.brake = 1;
     // 刹车 0.2 s 后开始记（下垂从猛拉的松边跟过来要一点时间）
     for (int i = 0; i < 1200 && p.speed() > 0.3; i++) { p.win = i >= 12 ? "brake" : null; p.tick(); }
     p.win = null; p.run(1.5); p.brake = 0;
     p.rpmL = p.rpmR = p.rpmFor(-3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT; p.run(1.5);
     p.win = "rev"; p.run(3.0); p.win = null;
     String sc = "chain_" + t;
     double rest = p.winMean("rest", 1), pull = p.winMean("pull", 1), brake = p.winMean("brake", 1), rev = p.winMean("rev", 1);
     out(sc, "sagRest", rest); out(sc, "sagPull", pull); out(sc, "sagBrake", brake); out(sc, "sagRev", rev);
     out(sc, "dropPull", p.winMean("pull", 2)); out(sc, "dropBrake", p.winMean("brake", 2)); out(sc, "dropRev", p.winMean("rev", 2));
     out(sc, "pullRest", pull / rest); out(sc, "brakeRest", brake / rest); out(sc, "revRest", rev / rest);
     out(sc, "pullMargin", pull - Math.max(brake, rev));
     out(sc, "overshoot", p.winMax("pull", 3) / p.winMean("pull", 5) - 1.0);
     out(sc, "vBrake", vb); out(sc, "vRev", p.winMean("rev", 6));
     out(sc, "effPull", p.winMean("pull", 7)); out(sc, "effBrake", p.winMean("brake", 7)); out(sc, "effRev", p.winMean("rev", 7));
     p.chainCommon(sc);
     if (p.rec != null) dump("slack_" + kind.id, p, "静置 → 256 RPM 猛拉 → 满刹 → 倒车 3 m/s：上段松紧随驱动张力", "flat");
    }
    // TR-5 B 8 m/s 过 0.25 m 坎（悬挂猛压 / 回弹）、3 m/s 上 1 格台阶（端格压到底）：上段板不进轮子、不顶挡泥板
    {
     Terrain bump = (x, z) -> (z < -30 && z > -36) ? 63.25 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, bump, 0.0);
     p.run(1.0); p.vel = new WheelVec(0, 0, -8); p.rpmL = p.rpmR = p.rpmFor(8); p.accel = 2.0;
     p.chainOn(); p.run(6.0);
     p.chainCommon("chainbump_" + t);
     Terrain stepT = (x, z) -> z < -12 ? 64.0 : 63.0;
     TrackSimProbe q = new TrackSimProbe(kind, m, W, NC, stepT, 0.0);
     q.run(1.0); q.vel = new WheelVec(0, 0, -3); q.rpmL = q.rpmR = q.rpmFor(3); q.accel = 4.0;
     q.chainOn(); q.run(9.0);
     q.chainCommon("chainstep_" + t);
    }
    // TR-6 F 平衡肘（验收 F1）：静置（同 settle）：每组两轮载荷差、不晃
    {
     TrackSimProbe p = new TrackSimProbe(kind, m, W, NC, flat(), 0.3);
     p.bogie = true; p.pairStats = true;
     p.measure = true; p.run(1.5);
     p.liftoffs = 0;
     for (int i = 0; i < 150; i++) p.tick();
     p.pairDiffIn = 0; p.pairIn = 0;
     double vrest = 0, sum = 0;
     for (int i = 0; i < 60; i++) { p.tick(); vrest = Math.max(vrest, p.vel.length() + p.omega.length()); }
     for (int i = 0; i < 300; i++) { p.tick(); sum += p.vel.dot(p.vel) + p.omega.dot(p.omega); }
     String sc = "bogieRest_" + t;
     out(sc, "diff", p.pairDiffIn); out(sc, "pairs", p.pairIn); out(sc, "restMotion", vrest); out(sc, "lateLift", p.liftoffs);
     out(sc, "jitter", Math.sqrt(sum / 300));
     p.common(sc);
    }
    // TR-6 F 平衡肘过 1 格台阶 / 过坎，与同一辆车扭杆独立比（车重只影响标定，取第一种）：台阶 = 停在台阶前起步 + 3 m/s 冲上去，
    // 各 8 个落点（台阶往前挪 0..0.875 m）合计——单次峰值 / 离地次数随压过棱的时机抖动 ±30%，合计才比得出平衡肘本身的差别
    if (m == masses[ki][0]) {
     for (int sk = 0; sk < 2; sk++) {
      boolean stepSc = sk == 0;
      double[] gSum = new double[2], gMax = new double[2], lift = new double[2], raw = new double[2], up = new double[2], drop = new double[2];
      double[] wSum = new double[2], wMax = new double[2], hardN = new double[2], hardMax = new double[2], nearCap = new double[2];
      double diffIn = 0, pen = 0, wpen = 0, upAll = 1, gShift = 0;
      int pairs = 0, runs = 0, windows = 0;
      for (int bg = 0; bg < 2; bg++) for (int mode = stepSc ? 1 : 3; mode <= (stepSc ? 2 : 3); mode++) for (int q = 0; q < (stepSc ? 8 : 1); q++) {
       TrackSimProbe p = bogieRun(kind, m, W, NC, bg == 1, mode, q * 0.125);
       if (rep && stepSc && bg == 1 && mode == 1 && q == 0) { p.rec = new ArrayList<>(); p.recEvery = 6; }
       p.run(mode == 1 ? 15.0 : mode == 2 ? 9.0 : 6.0);
       if (p.rec != null) dump("bogieStep_" + kind.id, p, "平衡肘，拆了侧裙看支架", "step1");
       gSum[bg] += p.peakAccelG; gMax[bg] = Math.max(gMax[bg], p.peakAccelG); lift[bg] += p.liftDeb; raw[bg] += p.liftoffs;
       up[bg] += p.pairUp; drop[bg] += p.pairDrop; gShift = Math.max(gShift, p.groundShift);
       // F1 口径（H R3）：负重轮过台阶段的峰值；窗口与两处峰值落在哪（端轮离棱余量、每格接地力）逐次打出来（--verbose）
       if (stepSc) {
        wSum[bg] += p.winPeak; wMax[bg] = Math.max(wMax[bg], p.winPeak);
        hardN[bg] += p.winHard; hardMax[bg] = Math.max(hardMax[bg], p.winHardMax); nearCap[bg] += p.winNearCap;
        if (!Double.isNaN(p.winT0) && !Double.isNaN(p.winT1)) windows++;
        boolean allIn = p.allPeakT >= p.winT0 && p.allPeakT < p.winT1;
        System.out.println(String.format(java.util.Locale.ROOT, "D bogieStep_%s %s mode=%d q=%d window=[%.2f, %.2f] s road=%.3f g @%.2f s (%s) | all=%.3f g @%.2f s %s (%s) | midCap hard=%d max=%.0f kN near2cm=%d",
          kind.id, bg == 1 ? "bogie" : "torsion", mode, q, p.winT0, p.winT1, p.winPeak, p.winPeakT, p.winAt, p.peakAccelG, p.allPeakT, allIn ? "IN" : "out", p.allAt,
          p.winHard, p.winHardMax / 1000, p.winNearCap));
       }
       if (bg == 1) {
        runs++;
        diffIn = Math.max(diffIn, p.pairDiffIn); pairs += p.pairIn; pen = Math.max(pen, p.drawPen); wpen = Math.max(wpen, p.wheelPen);
        if (mode == 1 && !(-p.pos.z > NC + 2 && p.pos.y > 64.0)) upAll = 0;
        if (mode == 2 && !(-p.pos.z > 20 && p.clearance() > 0 && p.pos.y > 64.0)) upAll = 0;
       }
      }
      String sc = (stepSc ? "bogieStep_" : "bogieBump_") + kind.id;
      if (stepSc) {
       out(sc, "up", upAll); out(sc, "runs", runs); out(sc, "windows", windows);
       out(sc, "roadG", wSum[1] / 16); out(sc, "roadGRef", wSum[0] / 16); out(sc, "roadMax", wMax[1]); out(sc, "roadMaxRef", wMax[0]);
       // F R1 诊断（不设门）：窗口内中间格顶上限的次数 / 最大力 kN、离上限 < 2 cm 的格·步（16 次合计）
       out(sc, "midHard", hardN[1]); out(sc, "midHardRef", hardN[0]); out(sc, "midHardMax", hardMax[1] / 1000); out(sc, "midHardMaxRef", hardMax[0] / 1000);
       out(sc, "midNear", nearCap[1]); out(sc, "midNearRef", nearCap[0]);
      }
      out(sc, "diffIn", diffIn); out(sc, "pairs", pairs); out(sc, "drawPen", pen); out(sc, "wheelPen", wpen); out(sc, "groundShift", gShift);
      out(sc, "mateOff", up[1] > 0 ? drop[1] / up[1] : 0); out(sc, "mateOffRef", up[0] > 0 ? drop[0] / up[0] : 0);
      out(sc, "pushedUp", up[1]);
      int nr = stepSc ? 16 : 1;
      out(sc, "peakG", gSum[1] / nr); out(sc, "peakGRef", gSum[0] / nr); out(sc, "peakMax", gMax[1]); out(sc, "peakMaxRef", gMax[0]);
      out(sc, "lift", lift[1]); out(sc, "liftRef", lift[0]); out(sc, "liftRaw", raw[1]); out(sc, "liftRawRef", raw[0]);
     }
    }
   }
   // TR-5 B 车速 0 / 4 / 8 m/s 匀速：上段抖动（同一帧去掉波的差）；抖动只在 > 4 m/s 出、幅值 ∝ 车速²
   if (!sweepWorker) {
    String sc = "chainwave_" + kind.id;
    double[] acc = chainAccNew();
    for (int vi = 0; vi < 3; vi++) {
     double v = 4.0 * vi;
     TrackSimProbe p = new TrackSimProbe(kind, masses[ki][0], W, NC, flat(), 0.0);
     p.run(1.0);
     if (v > 0) { p.vel = new WheelVec(0, 0, -v); p.rpmL = p.rpmR = p.rpmFor(v); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT; }
     p.chainOn(); p.run(4.0);
     p.win = "wave"; p.run(2.0);
     out(sc, "wave" + (int) v, p.winMax("wave", 4)); out(sc, "v" + (int) v, p.winMean("wave", 6));
     chainMerge(acc, p.chainAcc);
    }
    chainOut(sc, acc);
   }
   // TR-5 B 极端姿态扫一遍（2–6 格 × 三种预设 × 减震全压到底 / 全伸 / 交错 / 液气最高 / 随机 × 下垂 0–6 倍静载 × 波 0 / 0.6 / 最大 × 相位 × 行驶距离；
   // 侧裙全装 / 全拆 / 交错）：上段板不进轮子、不顶挡泥板、链条不断开
   if (!sweepWorker) {
    double[] acc = chainAccNew();
    Random rnd = new Random(7);
    double smax = TrackPose.suspMax(kind), droop = -kind.sag * kind.travel * 16.0, hyd = TrackPose.hydroMax(kind) * 16.0;
    for (int n = 2; n <= 6; n++) for (int pre = 0; pre < 3; pre++) for (int sp = 0; sp < 7; sp++) for (int fm = 0; fm < 3; fm++) {
     int[] pr = TrackPose.presets(kind)[pre];
     boolean skirtOk = pr[0] <= TrackPose.fenderDyMax(kind);
     boolean[] fen = new boolean[n];
     for (int i = 0; i < n; i++) fen[i] = skirtOk && (fm == 0 || fm == 2 && i % 2 == 0);
     double[] us = new double[n];
     for (int i = 0; i < n; i++) us[i] = sp == 0 ? 0.0 : sp == 1 ? smax : sp == 2 ? droop : sp == 3 ? (i % 2 == 0 ? smax : droop)
       : sp == 4 ? droop - hyd : droop - hyd * rnd.nextDouble() + (smax - droop) * rnd.nextDouble();
     double lf = TrackPose.endLift(kind, pr[0], us[0], fen[0]), lr = TrackPose.endLift(kind, pr[0], us[n - 1], fen[n - 1]);
     TrackLoop lp = TrackLoop.of(kind, us, pr[0], pr[1], pr[0], pr[1], lf, lr);
     double s0 = TrackChain.slack(kind, lp);
     for (double sm : new double[]{0.0, 1.0, 3.0, 6.0}) for (double am : new double[]{0.0, 0.6, TrackChain.WAVE_MAX}) for (int ph = 0; ph < 4; ph++)
      for (int dq = 0; dq < 3; dq++) {
       if (sm == 0.0 && am == 0.0) continue;
       chainFrame(kind, lp, us, pr[0], pr[1], pr[0], pr[1], lf, lr, fen, dq * 0.083, sm * s0, am, ph * Math.PI / 2 + 0.3, acc, null);
      }
    }
    chainOut("chainsweep_" + kind.id, acc);
   }
   // TR-5 B 纯状态（合成输入，帧率 60）：静置 / 猛加速（过冲）/ 上坡匀速 / 下坡匀速 / 倒车 / 抱死滑行（履带停、车身滑）/ 0–12 m/s 抖幅；
   // 同一条输入 30 / 60 / 144 帧下垂比差（帧率无关）
   if (!sweepWorker) {
    String sc = "chainunit_" + kind.id;
    out(sc, "restTarget", unitRun(60, 0, 0.0, 0.0, 3.0)[1]);
    double[] up = unitRun(60, 1, 2.0, 0.0, 3.0);
    out(sc, "overshoot", up[2] / up[1] - 1.0); out(sc, "pullTarget", up[1]);
    out(sc, "uphillTarget", unitRun(60, 0, 3.0, 0.5, 3.0)[1]); out(sc, "downhillTarget", unitRun(60, 0, 3.0, -0.5, 3.0)[1]);
    out(sc, "revTarget", unitRun(60, 0, -3.0, 0.0, 3.0)[1]);
    out(sc, "slideEffort", unitRun(60, 2, 8.0, 0.0, 0.9)[3]);
    for (int v = 0; v <= 12; v += 4) out(sc, "amp" + v, unitRun(60, 0, v, 0.0, 1.0)[4]);
    double fps = 0;
    for (int hz : new int[]{30, 144}) for (int prof = 1; prof <= 2; prof++) fps = Math.max(fps, Math.abs(unitRun(hz, prof, 4.0, 0.0, 1.7)[0] - unitRun(60, prof, 4.0, 0.0, 1.7)[0]));
    out(sc, "fpsErr", fps);
   }
   // TR-4 损伤规则（纯 Java，同游戏 TrackArmor / TrackBlockEntity）：部位、弹种、几发打断、交给物理的标志
   {
    String t = kind.id;
    int[] pr = TrackPose.presets(kind)[0];
    out("dmgpart_" + t, "midHub", TrackDamage.part(kind, TrackPose.MID, 0, 0, 0.0, TrackPose.HUB_Y) == TrackDamage.ROAD ? 1 : 0);
    out("dmgpart_" + t, "midTop", TrackDamage.part(kind, TrackPose.MID, 0, 0, 0.0, TrackPose.topY(kind)) == TrackDamage.BELT ? 1 : 0);
    out("dmgpart_" + t, "midBottom", TrackDamage.part(kind, TrackPose.MID, 0, 0, 7.0, TrackPose.bottomY(kind) - 0.5) == TrackDamage.BELT ? 1 : 0);
    out("dmgpart_" + t, "idler", TrackDamage.part(kind, TrackPose.FRONT_END, pr[0], pr[1], pr[1], TrackPose.idlerY(kind) + pr[0]) == TrackDamage.END ? 1 : 0);
    out("dmgpart_" + t, "sprocket", TrackDamage.part(kind, TrackPose.REAR_END, pr[0], pr[1], -pr[1], TrackPose.sprocketY(kind) + pr[0]) == TrackDamage.END ? 1 : 0);
   }
   // TR-6 H R1 端轮被打飞、同一发断履带（用户 10-29「…被动能打飞出去的 而且同时时肯定会断履」）：右侧诱导轮 / 主动轮被大口径穿甲 200 m/s
   // 从外侧车头方向（主动轮：外侧车尾方向）45° 打掉 → 轮子掉下（生产 TrackWheelKick + WheelDebris；H R3：45° 在侧面扇区边界上，只掉下不打飞，
   // 命中点 / 断口不变；debrisAirPen = 着地前进本车多深，debrisHit 含着地后车拖过去碰上的，H R5 起 = 0），断口在它的弧上离命中点最近那块板
   // （TrackDamage.breakOnWheel → TrackUnwind.nearestFraction），断带链条边开边铺。平地 / 0.375 m 坎 / 倒车过坎：开着被打，之后断的那侧不驱动，
   // 拖着直走（同 TR-5"开 1 m"口径）；台阶：先开上 1 格台阶停稳再被打，倒着拖下台阶。画面 drawPen 照 "*" 门；断带链条在缺轮那头不绕没了的
   // 轮子（goneWrap：还按环带摆的车上板在被删轮子外上那段弧上的块数，H2 R1）。
   // （断带链条场景：--tr5 也跑）
   // C R4：重型诱导轮打飞过坎（idlerGone_track_h_kerb）再按拖车速度 1.8 / 1.9 / 2.1 / 2.2 m/s 各跑一遍（名字后缀 @速度，门同一组）——铺在坎上
   // 的那几块落在哪是一 tick 一块地定的，只在 2.0 m/s 这一个落点上过门不算数。H R6（协调 10-30）：轻 / 重 × 诱导轮 / 主动轮过坎都扫这五档
   // （侧面掉下的轮子 debrisHit / debrisAirPen 每档都要过；C 的链条门同组）
   {
    double m0 = masses[ki][0];
    double[] tows = {2.0, 1.8, 1.9, 2.1, 2.2};
    for (int e = 0; e < 2; e++) for (int sc0 = 0; sc0 < 4; sc0++) for (int ti = 0; ti < (sc0 == 1 ? tows.length : 1); ti++) for (int shot : SHOTS) {
     if (!shard((e == 0 ? "idlerGone_" : "sprocketGone_") + kind.id + "_" + new String[]{"flat", "kerb", "step", "revKerb"}[sc0] + (ti > 0 ? "@" + tows[ti] : "") + shotTag(shot))) continue;
     boolean front = e == 0;
     final double kerbZ = sc0 == 3 ? NC / 2.0 + 1.5 : -10.5;
     Terrain tr = sc0 == 0 ? flat() : sc0 == 2 ? (x, z) -> z < -NC / 2.0 - 1.5 ? 64.0 : 63.0
       : (x, z) -> (z < kerbZ + 0.25 && z > kerbZ - 0.25) ? 63.375 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, tr, 0.0);
     p.run(1.5); p.measure = true;
     p.rpmL = p.rpmR = p.rpmFor(sc0 == 3 ? -2.0 : sc0 == 2 ? 3.0 : 2.0); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     if (sc0 == 2) {
      int guard = 0;
      while (p.pos.z > -NC - 2.5 && guard++ < 60 * 15) p.tick();
      p.rpmL = p.rpmR = 0; p.brake = 1; p.run(2.0); p.brake = 0;
     } else p.run(1.0);
     for (int q = 0; q < 3 * shot; q++) p.tick();
     TrackUnwind u = p.shootEnd(1, front, 42 + sc0, p.shellAt(1, front, 200.0, 0.0), TrackDamage.BIG_AP, 0.3);
     p.snapTag = (front ? "idler" : "sprocket") + sc0 + (ti > 0 ? "@" + tows[ti] : "") + shotTag(shot);
     p.rpmL = p.rpmR = 0;
     p.towSpeed = sc0 >= 2 ? -2.0 : tows[ti]; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     WheelVec st = p.pos;
     int need = (int) Math.round(60 * (sc0 == 1 ? 7.0 : 4.0));
     // C R8（协调定 10-30）：链没铺完之前车停住（水平速度 < 0.1 m/s 连着 ≥ 2 s）= 残车拖不动是真实结果：done / endLink / endYaw 不适用（记 stalled、
     // 照记数据），每帧门照查
     int still = 0;
     boolean stalled = false;
     for (int t = 0; t < need || u != null && u.state() != TrackUnwind.DONE && t < 60 * 25; t++) {
      p.tick();
      still = Math.hypot(p.vel.x, p.vel.z) < 0.1 ? still + 1 : 0;
      if (still >= 120 && u != null && u.state() != TrackUnwind.DONE) stalled = true;
     }
     String sc = (front ? "idlerGone_" : "sprocketGone_") + kind.id + "_" + new String[]{"flat", "kerb", "step", "revKerb"}[sc0] + (ti > 0 ? "@" + tows[ti] : "") + shotTag(shot);
     p.common(sc);
     out(sc, "knocked", p.gone[2 + e] ? 1 : 0);
     out(sc, "broke", u != null ? 1 : 0);
     out(sc, "done", u != null && u.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "stalled", stalled && (u == null || u.state() != TrackUnwind.DONE) ? 1 : 0);
     out(sc, "breakOff", p.breakOff);
     out(sc, "kickImp", p.kickImp); out(sc, "kickRel", p.kickRel); out(sc, "debrisHit", p.debrisHit); out(sc, "debrisAir", p.debrisAir); out(sc, "debrisAirPen", p.debrisAirPen);
     out(sc, "goneWrap", p.goneWrap);
     out(sc, "moved", p.pos.sub(st).length());
     // R3：断带链条在缺轮那头整条连着、不悬空、不叠进去、画面不跳（同 TR-5 断带链条每帧门）
     p.frameOut(sc, 0, 1);
     if (u != null && u.state() == TrackUnwind.DONE) p.endOut(sc, u);
    }
    // R3 正铺着的时候端轮被打掉（之前断在挂着部分正中，拖着走 1 m 后右侧诱导轮 / 主动轮被打飞：已经断了，这一发不再断）：缺轮那头的链不绕
    // 没了的轮子——铺板点在那头的那段从最外一个还在的轮子外侧离开车（TrackUnwind.pieceSl），原来绕在没了的轮子上的那截掉到地上铺开
    // （pile），车上的板不挪；链头绕过那一点后顺着竖直那截滑下去再铺掉。之后拖到铺完。
    // 被打飞那一下（链从没了的轮子上掉下来：车上那截不动，绕在它上面的 1.4–2 m 落地）是事件，每帧的量从 2 个铺链 tick 以后起量
    for (int e = 0; e < 2; e++) for (int shot : SHOTS) {
     if (!shard((e == 0 ? "lateIdlerGone_" : "lateSprocketGone_") + kind.id + shotTag(shot))) continue;
     boolean front = e == 0;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     TrackUnwind u = p.breakRow(1, Double.NaN); p.snapTag = (front ? "lateIdler" : "lateSprocket") + shotTag(shot);
     p.run(0.5);
     p.towSpeed = 1.0; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     int guard = 0;
     while (u.travel() < 1.0 && guard++ < 60 * 10) p.tick();
     // C R7 开火时机扫描：打掉端轮那一发晚 shot 个 tick
     for (int q = 0; q < 3 * shot; q++) p.tick();
     p.shootEnd(1, front, 7, p.shellAt(1, front, 200.0, 0.0), TrackDamage.BIG_AP, 0.3);
     for (int t = 0; t < 6; t++) p.tick();
     // 打掉轮子那一下（链从没了的轮子上掉下来 / 铺板点在那头的那段落地）是事件：每帧的量从下一 tick 起
     p.viewJ[1] = 0; p.jumpRel[1] = 0; p.hangJ[1] = 0; p.goneWrap = 0; p.clingMax[1] = 0;
     p.linkMax[1] = 0; p.jointMax[1] = 0; p.yawMax[1] = 0; p.overMax[1] = 0; p.floatMax[1] = 0; p.tiltMax[1] = 0; p.crossMax[1] = 0; p.tailBad[1] = 0;
     guard = 0;
     while (u.state() != TrackUnwind.DONE && guard++ < 60 * 40) p.tick();
     String sc = (front ? "lateIdlerGone_" : "lateSprocketGone_") + kind.id + shotTag(shot);
     p.common(sc);
     out(sc, "knocked", p.gone[2 + e] ? 1 : 0);
     out(sc, "done", u.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "goneWrap", p.goneWrap);
     double[] cq = p.chainQuality(u);
     out(sc, "gap", cq[0] / (TrackPose.LINK_PITCH / 16.0)); out(sc, "sink", cq[1]); out(sc, "float", cq[2]); out(sc, "overlap", p.overlap);
     out(sc, "chainPen", p.chainPen);
     p.frameOut(sc, 0, 1); p.endOut(sc, u);
    }
    // C R11 悬空断带（变更申请，用户 10-30「悬空摧毁履带就穿帮」）：车停稳后离地 2 / 5 格悬住（静止 / 0.3 m/s 慢降 / 2 m/s 平移），右侧
    // 断在上段正中 / 下段正中 / 诱导轮被打飞同一发断：整条链在重力下从轮上滑落（没被拉着的不贴轮，cling）、断后 ≤ 3 s 落到地上铺完（settleT）、
    // 空中那截自然下垂（rigidDrop：带直角折的刚性竖直段 ≤ 2 块）、不悬空 / 不互插 / 帧间连续。跑 24 s（C R19 加长；没铺完 settleT 记 99）
    {
     double[] ups = {2.0, 5.0};
     String[] mvs = {"still", "sink", "move"}, brs = {"upper", "lower", "end"};
     for (int hi = 0; hi < 2; hi++) for (int mi = 0; mi < 3; mi++) for (int bi = 0; bi < 3; bi++) {
      String sc = "airUnwind_" + kind.id + "_" + (int) ups[hi] + "_" + mvs[mi] + "_" + brs[bi];
      if (!shard(sc)) continue;
      TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
      p.run(1.5);
      p.hover(ups[hi], mi == 2 ? 2.0 : 0.0, mi == 1 ? -0.3 : 0.0);
      // C R12：悬着的车发动机开着（车身在振）
      p.engineOn = true;
      p.run(0.5); p.measure = true;
      double[] us0 = new double[NC]; boolean[] lost0 = new boolean[NC];
      TrackLoop lp0 = p.rowLoop(1, us0, lost0);
      TrackUnwind u = bi == 0 ? p.breakRow(1, TrackUnwind.topFraction(lp0, NC, NC / 2))
        : bi == 1 ? p.breakRow(1, TrackUnwind.nearestFraction(lp0, NC, -200.0, -8.0 * (NC - 1)))
        : p.shootEnd(1, true, 42, p.shellAt(1, true, 200.0, 0.0), TrackDamage.BIG_AP, 0.3);
      p.snapTag = "air" + (int) ups[hi] + mvs[mi] + brs[bi];
      // C R13 协调定 ①：下段正中断、静止 / 慢降、两边差 ≤ 1 块 → 挂在车上是物理真实，免 done / settleT（照查不悬空 / 不互插）；
      // ②（5 格端轮断 settleT 上限按滑完上段 + 自由落体放宽）C R20 作废：settleT 从离开车起量，已不含滑上段，回到 3 s
      {
       double[] q = new double[4];
       double zmin = 1e9, zmax = -1e9, ymin = 1e9, ymax = -1e9, zc = -8.0 * (NC - 1), best = 1e18, sb = 0.0, topY = -1e9, st = 0.0;
       for (double sv = 0.0; sv < lp0.length; sv += 0.25) {
        lp0.point(sv, q);
        zmin = Math.min(zmin, q[1]); zmax = Math.max(zmax, q[1]); ymin = Math.min(ymin, q[0]); ymax = Math.max(ymax, q[0]);
        double d = (q[0] + 200.0) * (q[0] + 200.0) + (q[1] - zc) * (q[1] - zc);
        if (d < best) { best = d; sb = sv; }
        if (Math.abs(q[1] - zc) < 1.0 && q[0] > topY) { topY = q[0]; st = sv; }
       }
       double l1 = ((st - sb) % lp0.length + lp0.length) % lp0.length, l2 = lp0.length - l1;
       boolean sym = Math.abs(l1 - l2) <= TrackPose.LINK_PITCH + 1e-6;
       out(sc, "drape", bi == 1 && mi != 2 && sym ? 1 : 0);
       out(sc, "drapeDiff", Math.abs(l1 - l2) / TrackPose.LINK_PITCH);
      }
      double settle = 99.0, leftT = 0.0;
      // C R19：搭着 / 被车带着走的链照算不铺，场景加长到 24 s（不算放宽）
      for (int t = 0; t < 60 * 24; t++) {
       p.tick();
       // C R19：settleT 从整条离开车（最后一个销不再碰车轮）那一刻起量；C R18：量到整条静下来那一刻（睡的窗口开始；规则铺法 = 铺完那一刻）
       if (u != null && u.onVehicle()) leftT = (t + 1) * DT;
       if (u != null && u.state() == TrackUnwind.DONE && settle > 98.0) settle = Math.max(0.0, (t + 1) * DT - u.sinceStill() - leftT);
      }
      // C R16 ②：链搭在车的轮子上、两头着地、静着（静止 / 慢降）= 挂在车上是物理真实，同 R13 ① 免 done / settleT
      if (u != null && mi != 2 && u.state() != TrackUnwind.DONE && u.drapedRest()) out(sc, "drape", 1);
      p.common(sc);
      out(sc, "broke", u != null ? 1 : 0);
      out(sc, "done", u != null && u.state() == TrackUnwind.DONE ? 1 : 0);
      out(sc, "settleT", settle);
      out(sc, "rigidDrop", p.rigidDrop[1]); out(sc, "vertRun", p.vertRun[1]); out(sc, "fold3", p.fold3[1]);
      if (!p.sagDbg.isEmpty()) System.out.println("D " + sc + " " + p.sagDbg);
      if (u != null) {
       double[] cq = p.chainQuality(u);
       out(sc, "sink", cq[1]); out(sc, "float", cq[2]); out(sc, "overlap", p.overlap);
      }
      p.frameOut(sc, 0, 1);
      if (u != null) p.physFloat(sc, u);
     }
    }
    // C R15 ④ 悬空整条落到一半存档 / 区块卸载再读回（冻住的销、试探这些物理状态不存；不加 NBT 键、不改 TrackUnwindData 版本）：2 / 5 格悬住、
    // 静止、诱导轮同一发断，落下得最多的销落过悬高一半那一刻（PBD 关着照规则铺时：断后 1 s）按存档往返重建（TrackUnwind.save → load，同
    // TrackBlockEntity.write / read）；读不回 → 同方块实体重新断带（链从轮上重落一遍）。量读回那一下画面跳了多远（resumed = 读回了、≤ 1 cm）、
    // 之后铺完没有（done、settleT 从整条离开车起算，C R19）、落地链条悬空 / 陷地 / 互插
    for (int hi = 0; hi < 2; hi++) {
     double up = hi == 0 ? 2.0 : 5.0;
     String sc = "airSave_" + kind.id + "_" + (int) up;
     if (!shard(sc)) continue;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(1.5);
     p.hover(up, 0.0, 0.0);
     p.engineOn = true;
     p.run(0.5); p.measure = true;
     TrackUnwind u = p.shootEnd(1, true, 42, p.shellAt(1, true, 200.0, 0.0), TrackDamage.BIG_AP, 0.3);
     p.snapTag = "airSave" + (int) up;
     double settle = 99.0, saveAt = -1, jump = Double.NaN, leftT = 0.0;
     int reloaded = 0, freeAtSave = 0;
     for (int t = 0; t < 60 * 24 && u != null; t++) {
      p.tick();
      if (u.onVehicle()) leftT = (t + 1) * DT;
      double fd = u.fallDrop(0);
      if (saveAt < 0 && u.state() == TrackUnwind.LAYING && (fd >= 0.5 * up || !(fd >= 0.0) && t + 1 >= 60)) {
       saveAt = (t + 1) * DT;
       freeAtSave = u.freeFalling() ? 1 : 0;
       double[] us = new double[NC]; boolean[] lost = new boolean[NC];
       TrackLoop lp = p.rowLoop(1, us, lost);
       int n = u.plates;
       double[] ys = new double[n], zs = new double[n], rots = new double[n], wd = new double[6 * n];
       int[] sl = new int[n];
       double[] frNow = p.rowFrame(1, p.state());
       p.rowGeom(u, us, lost); u.refloor(lp, frNow, p.baseProbe()); u.layout(lp, 1.0, frNow, ys, zs, rots, sl, wd);
       double[][] P1 = p.plateFrames(u, frNow, ys, zs, rots, sl, wd);
       TrackUnwind c = TrackUnwind.load(kind, u.save());
       if (c != null) reloaded = 1;
       // 读不回：同 TrackBlockEntity.stepUnwind（unwind == null → 新建、begin）
       else c = p.breakRow(1, u.breakFraction());
       p.unw[1] = c;
       u = c;
       p.rowGeom(u, us, lost); u.refloor(lp, frNow, p.baseProbe()); u.layout(lp, 1.0, frNow, ys, zs, rots, sl, wd);
       double[][] P2 = p.plateFrames(u, frNow, ys, zs, rots, sl, wd);
       jump = 0;
       // 断头（照规则铺时两头各 TAIL 块）只是画面上的摆动、不存：同 unwindSync_ 不比
       int skip = freeAtSave == 1 ? 0 : TrackUnwind.TAIL;
       for (int j = skip; j < n - skip; j++) jump = Math.max(jump, Math.sqrt(Math.pow(P1[j][0] - P2[j][0], 2) + Math.pow(P1[j][1] - P2[j][1], 2) + Math.pow(P1[j][2] - P2[j][2], 2)));
      }
      if (u.state() == TrackUnwind.DONE && settle > 98.0) settle = Math.max(0.0, (t + 1) * DT - u.sinceStill() - leftT);
     }
     p.common(sc);
     out(sc, "saveAt", saveAt); out(sc, "freeAtSave", freeAtSave); out(sc, "reloaded", reloaded); out(sc, "saveJump", jump);
     out(sc, "resumed", reloaded == 1 && jump <= 0.01 ? 1 : 0);
     out(sc, "done", u != null && u.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "settleT", settle);
     if (u != null) {
      double[] cq = p.chainQuality(u);
      out(sc, "sink", cq[1]); out(sc, "float", cq[2]); out(sc, "overlap", p.overlap);
      p.physFloat(sc, u);
     }
    }
    // C R16 ②：2 格高、诱导轮同一发断、静止 / 慢降，链落定后还搭在负重轮 / 端轮上、两头着地（挂在车上是物理真实，airUnwind_ 里免 done / settleT）
    // → 车 2 m/s 平移 2 s：搭着的那截醒、滑下来接着落，动起来后 ≤ 3 s 铺完（moveDone），撤冻复查 float 照查。断后 8 s 已经铺完的记 draped 0、moveDone 0
    for (int mi = 0; mi < 2; mi++) {
     String sc = "airDrape_" + kind.id + "_" + (mi == 0 ? "still" : "sink");
     if (!shard(sc)) continue;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(1.5);
     p.hover(2.0, 0.0, mi == 1 ? -0.3 : 0.0);
     p.engineOn = true;
     p.run(0.5); p.measure = true;
     TrackUnwind u = p.shootEnd(1, true, 42, p.shellAt(1, true, 200.0, 0.0), TrackDamage.BIG_AP, 0.3);
     p.snapTag = "airDrape" + mi;
     for (int t = 0; t < 60 * 8 && u != null && u.state() != TrackUnwind.DONE; t++) p.tick();
     int draped = u != null && u.state() != TrackUnwind.DONE ? 1 : 0;
     out(sc, "draped", draped); out(sc, "drapedRest", u != null && u.drapedRest() ? 1 : 0);
     double moveDone = 0.0;
     if (draped == 1) {
      p.hoverV = p.fwdW().mul(2.0);
      moveDone = 99.0;
      for (int t = 0; t < 60 * 6; t++) {
       if (t == 60 * 2) p.hoverV = WheelVec.ZERO;
       p.tick();
       if (u.state() == TrackUnwind.DONE) { moveDone = Math.max(0.0, (t + 1) * DT - u.sinceStill()); break; }
      }
     }
     p.common(sc);
     out(sc, "done", u != null && u.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "moveDone", moveDone);
     if (u != null) {
      double[] cq = p.chainQuality(u);
      out(sc, "sink", cq[1]); out(sc, "float", cq[2]); out(sc, "overlap", p.overlap);
      p.physFloat(sc, u);
     }
    }
    // 演示"诱导轮被打飞"（H R3；--dump 时录回放）：3 m/s 开着，右侧诱导轮被大口径穿甲从外侧车头 30° 打掉（打飞扇区）——弹往车尾打，诱导轮被
    // 往自己这一排里打，撞进履带、往外 + 往上蹦出侧裙（TrackWheelKick.launch），落在车侧、车开过去它从履带外侧往后过（生产 WheelDebris，同游戏实体）；
    // 同一发断履带，断口在诱导轮弧上，断带链条边开边铺；这一侧不驱动，拖着直走到铺完，刹停。不录也跑：量轮子穿没穿本车（idlerShot_ debrisHit）
    if (!sweepWorker) {
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(1.5); p.measure = true;
     if (dumping) { p.rec = new ArrayList<>(); p.recEvery = 3; p.prec = new ArrayList<>(); p.wheelRec = new ArrayList<>(); }
     p.rpmL = p.rpmR = p.rpmFor(3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     p.run(2.0);
     TrackUnwind u = p.shootEnd(1, true, 42, p.shellFrom(1, 30.0, 200.0), TrackDamage.BIG_AP, 0.3);
     p.rpmL = p.rpmR = 0;
     p.towSpeed = 2.0; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     for (int t = 0; t < 60 * 3 || u != null && u.state() != TrackUnwind.DONE && t < 60 * 12; t++) p.tick();
     p.towSpeed = Double.NaN; p.brake = 1;
     p.run(2.5);
     String sc = "idlerShot_" + kind.id;
     out(sc, "debrisHit", p.debrisHit); out(sc, "debrisAir", p.debrisAir); out(sc, "debrisAirPen", p.debrisAirPen); out(sc, "kickImp", p.kickImp); out(sc, "kickRel", p.kickRel);
     if (dumping) dump(sc, p, "3 m/s 开着右侧诱导轮被大口径穿甲从外侧车头 30° 打掉：弹往车尾打，诱导轮被往自己这排里打、撞进履带，往外往上蹦出侧裙，"
       + "落在车侧，车开过去它从履带外侧往后过；同一发断履带，断口在诱导轮弧上，断带链条边开边铺；这一侧不驱动，拖着直走到铺完、刹停", "flat");
    }
   }
   // TR-6 H R1 ③ 每块履带板记耐久、跟着履带转（用户 10-29「…真实的打哪哪断」）：纯函数单测 + 机炮打几发断 + 开着车打同一块板两次：
   // 停着第一发机炮打在右侧第 2 格下段 → 那块受损；开 3 m/s 再刹停（履带走了十几块）→ 照那块此刻的位置打第二发大口径 → 断的是那块、断口在它此刻的
   // 位置（不是第一发打中的地方），渲染器摆出来变暗的那块就在那里
   if (!only5) {
    platesUnit(kind, NC);
    String sa = "autohits_" + kind.id;
    double da = TrackDamage.damage(TrackDamage.AUTO_AP, false, false), ds = TrackDamage.damage(TrackDamage.AUTO_AP, false, true);
    double df = TrackDamage.damage(TrackDamage.AUTO_AP, true, false);
    out(sa, "s0", autoHits(kind, NC, 0.0, 0.0, da, true, 11));
    out(sa, "pin0", autoHits(kind, NC, 0.0, 0.0, da, false, 17));
    out(sa, "s10", autoHits(kind, NC, 0.1, 0.0, da, false, 12));
    double s25 = autoHits(kind, NC, 0.25, 0.0, da, false, 13), sk25 = autoHits(kind, NC, 0.25, 0.0, ds, false, 16);
    out(sa, "s25", s25);
    out(sa, "s50", autoHits(kind, NC, 0.5, 0.0, da, false, 14));
    out(sa, "mv25", autoHits(kind, NC, 0.25, 3.0, da, false, 15));
    out(sa, "skirt25", sk25);
    // H R4：侧裙后 / 静止散布之比、侧裙后板心、侧裙后开动；高速穿甲；大口径一发断的比例
    out(sa, "skirtR", sk25 / s25);
    out(sa, "skirt0", autoHits(kind, NC, 0.0, 0.0, ds, true, 11));
    out(sa, "mvSkirt", autoHits(kind, NC, 0.25, 3.0, ds, false, 18));
    out(sa, "fast0", autoHits(kind, NC, 0.0, 0.0, df, true, 11));
    out(sa, "fast25", autoHits(kind, NC, 0.25, 0.0, df, false, 13));
    out(sa, "mvFast", autoHits(kind, NC, 0.25, 3.0, df, false, 15));
    out(sa, "bigOnce", bigOnce(kind, NC, 21));
    double m0 = masses[ki][0];
    TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
    p.run(1.5); p.measure = true;
    int[] pr = TrackPose.presets(kind)[p.shape];
    int count = TrackLoop.linkCount(kind, NC, pr[0], pr[1], pr[0], pr[1]);
    double rs = TrackPlates.restStep(kind, NC, pr[0], pr[1], pr[0], pr[1]);
    p.plates = new TrackPlates[]{new TrackPlates(count), new TrackPlates(count)};
    p.restStepS = new double[]{rs, rs};
    double[] us = new double[NC], q = new double[2], pt = new double[4];
    boolean[] lost = new boolean[NC];
    TrackLoop lp = p.rowLoop(1, us, lost);
    TrackPlates tp = p.plates[1];
    // 第一发：右侧第 2 格下段离它最近那块的板心
    int j = (int) Math.round(tp.coord(lp, TrackPlates.nearestArc(lp, 0.0, -16.0 * (NC - 1 - 2)))) % count;
    tp.position(lp, j, q);
    double y1 = q[0], z1 = q[1];
    int k1 = tp.hit(lp, y1, z1, TrackDamage.damage(TrackDamage.AUTO_AP, false, false));
    double hpJ = tp.hp(j), ph0 = tp.phase();
    p.rpmL = p.rpmR = p.rpmFor(3.0); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
    p.run(2.0);
    p.rpmL = p.rpmR = 0; p.brake = 1;
    p.run(2.0);
    p.brake = 0;
    double moved = TrackPlates.wrap(tp.phase() - ph0, count);
    TrackLoop lp2 = p.rowLoop(1, us, lost);
    tp.position(lp2, j, q);
    double yj = q[0], zj = q[1];
    // 第一发打中的地方现在是哪块；渲染器摆出来的第 j 块在哪
    int atFirst = (int) Math.round(TrackPlates.wrap(tp.coord(lp2, TrackPlates.nearestArc(lp2, y1, z1)), count)) % count;
    double[] ys = new double[count], zs = new double[count], rots = new double[count];
    lp2.links(TrackPlates.distance(lp2, count, tp.phase()), count, ys, zs, rots);
    double drawOff = Math.hypot(ys[j] - yj, zs[j] - zj);
    // C R3：再打伤（不打断）隔几块的另一块，断带以后它在链上的那块（ringPlate）要在它此刻的位置（画面按它变暗）
    int jd = (j + 7) % count;
    tp.position(lp2, jd, q);
    double yd = q[0], zd = q[1];
    tp.hit(lp2, yd, zd, TrackDamage.damage(TrackDamage.AUTO_AP, false, false));
    int k2 = tp.hit(lp2, yj, zj, TrackDamage.damage(TrackDamage.BIG_AP, false, false));
    TrackUnwind u = k2 >= 0 ? p.breakRow(1, TrackUnwind.nearestFraction(lp2, NC, yj, zj)) : null;
    double breakErr = Double.NaN, startOff = Double.NaN, shadeAt = Double.NaN;
    int breakPlate = -1;
    if (u != null) {
     lp2.point(TrackUnwind.crossing(lp2, -8.0 * (NC - 1), pt) + u.breakFraction() * lp2.length, pt);
     breakErr = Math.hypot(pt[0] - yj, pt[1] - zj);
     breakPlate = u.breakLink();
     // 断的那一刻：断带链条摆出来的第 j 块 = 渲染器（板相位）摆的第 ringPlate(j) 块（开始铺 / 绕行那一下不跳）。比环带 z（沿车身）：断了的
     // 上段塌到负重轮顶（TrackUnwind.sag，TR-4 同式）往下挪 y、塌下去的那几节把两头的链往里拉 ≤ 2 px；错一块板 z 差一个节距（4 px）
     double[] fr = p.rowFrame(1, p.state()), uy = new double[u.plates], uz = new double[u.plates], ur = new double[u.plates], uw = new double[6 * u.plates];
     int[] usl = new int[u.plates];
     p.rowGeom(u, us, lost, 1);
     u.refloor(lp2, fr, p.chainProbe(1));
     u.layout(lp2, 1.0, fr, uy, uz, ur, usl, uw);
     startOff = 0;
     for (int c = 0; c < u.plates; c++) {
      if (usl[c] != TrackUnwind.ON_LOOP) continue;
      int r = u.ringPlate(c);
      startOff = Math.max(startOff, Math.abs(uz[c] - zs[r]));
      if (r == jd) shadeAt = Math.abs(uz[c] - zd);
     }
    }
    String sc = "plateBreak_" + kind.id;
    out(sc, "firstKept", k1 < 0 && Math.abs(hpJ - (TrackDamage.FULL - TrackDamage.DMG_AUTO)) < 1e-9 ? 1 : 0);
    out(sc, "moved", moved);
    out(sc, "killed", k2 == j ? 1 : 0);
    out(sc, "breakErr", breakErr);
    out(sc, "fromFirst", Math.hypot(yj - y1, zj - z1));
    out(sc, "otherAtFirst", atFirst != j ? 1 : 0);
    out(sc, "drawOff", drawOff);
    out(sc, "breakPlate", breakPlate == j ? 1 : 0); out(sc, "startOff", startOff); out(sc, "shadeAt", shadeAt);
   }
   // TR-5 C 断带链条（验收 4 / 5）：轻 / 重各取第一种车重
   {
    double m0 = masses[ki][0];
    String t = kind.id + "_" + (Math.round(m0 / 100) / 10.0) + "t";
    double pitchM = TrackPose.LINK_PITCH / 16.0, hc = TrackChainLayer.height(kind);
    // 停着断在挂着部分正中 → 0 块落地、断头下垂；拖着直走 1 m → 落地 ≈ 2 × 1 m / 节距；开够挂着部分一半长才整条落地；
    // 落地链条相邻块 ≤ 1.2 节距、不陷地 / 不悬空；铺链期间光负重轮压在自己铺下的链条上；甩掉后倒车压回链条（被顶起、不穿）
    for (int shot : SHOTS) {
     if (!shard("unwind_" + t + shotTag(shot))) continue;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     if (dumping && shot == 0) { p.rec = new ArrayList<>(); p.recEvery = 3; p.prec = new ArrayList<>(); }
     for (int q = 0; q < 3 * shot; q++) p.tick();
     TrackUnwind u = p.breakRow(1, Double.NaN); p.snapTag = "unwind" + shotTag(shot);
     String sc = "unwind_" + t + shotTag(shot);
     p.run(0.2);
     double[] a0 = new double[2], b0 = new double[2], tp = new double[2];
     boolean hasA = u.tailTip(0, a0), hasB = u.tailTip(1, b0);
     p.run(2.8);
     double sag = Math.max(hasA && u.tailTip(0, tp) ? a0[1] - tp[1] : 0.0, hasB && u.tailTip(1, tp) ? b0[1] - tp[1] : 0.0);
     out(sc, "stopLaid", u.laidCount()); out(sc, "stopState", u.state()); out(sc, "tailSag", sag);
     p.towSpeed = 1.0; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     int guard = 0;
     while (u.travel() < 1.0 && guard++ < 60 * 10) p.tick();
     double expect = 2.0 * 16.0 / u.plateStep();
     out(sc, "laid1m", u.laidCount()); out(sc, "laid1mRel", u.laidCount() / expect);
     guard = 0;
     // 协调口径 10-30（C R4 滑落）：doneRel 量到两段自由端都过了各自端轮顶那一刻；之后 ≤ 1.5 s 整条落地铺完
     // 分母减"端轮顶 → D"那段弧长（贴轮那截滑落、不再靠开出去）：每段自由端到顶那一刻按生产环带几何量（TrackUnwind.arcTopToD），取后到顶那段的
     double topAt = -1, topT = -1, arc = Double.NaN;
     double[] arcE = {Double.NaN, Double.NaN};
     while (u.state() != TrackUnwind.DONE && guard++ < 60 * 40) {
      p.tick();
      for (int e = 0; e < 2; e++) if (Double.isNaN(arcE[e]) && u.pastTop(e)) { arcE[e] = u.arcTopToD(e); if (topAt < 0) arc = arcE[e]; }
      if (topAt < 0 && u.pastTop(0) && u.pastTop(1)) { topAt = u.travel(); topT = p.step * DT; }
     }
     if (topAt < 0) { topAt = u.travel(); topT = p.step * DT; }
     out(sc, "done", u.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "arcTopToD", arc);
     out(sc, "doneRel", topAt / (u.hangLength() / 2.0 - (Double.isFinite(arc) ? arc : 0.0)));
     out(sc, "doneAfterTop", p.step * DT - topT);
     out(sc, "hang", u.hangLength()); out(sc, "contact", u.contactPlates()); out(sc, "front", u.frontPlates()); out(sc, "rear", u.rearPlates());
     double[] cq = p.chainQuality(u);
     out(sc, "gap", cq[0] / pitchM); out(sc, "gapXZ", p.gapXZ / pitchM); out(sc, "overlap", p.overlap); out(sc, "sink", cq[1]); out(sc, "float", cq[2]);
     out(sc, "chainPen", p.chainPen); out(sc, "hangJump", p.hangJump()); out(sc, "layJump", p.layJump()); out(sc, "laidJump", p.laidJump()); out(sc, "viewJump", Math.max(p.viewJ[0], p.viewJ[1]));
     p.frameOut(sc, 0, 1); p.endOut(sc, u); out(sc, "laneOff", p.laneOff(u.layer()));
     p.common(sc);
     String sb = "chainBack_" + t + shotTag(shot);
     p.chainPen = 0; p.chainRise = 0; p.drawPen = 0; p.wheelPen = 0;
     p.towSpeed = -1.0;
     WheelVec st = p.pos;
     guard = 0;
     while (p.pos.sub(st).length() < 2.5 && guard++ < 60 * 10) p.tick();
     out(sb, "chainPen", p.chainPen); out(sb, "riseRel", p.chainRise / hc);
     p.common(sb);
     if (p.rec != null) dump("unwind_" + kind.id, p, "停着打断右侧履带 → 拖着直走：两头经诱导轮 / 主动轮边开边铺 → 铺完甩掉 → 倒车压回链条", "flat");
    }
    // 过坑（用户截图：沙地里 1 格深、2 格宽的坑横在车前）：断在上段车尾格上方（前段 ≈ 整个挂着部分，够铺过整个坑）→ 拖着直走过坑：
    // 前段顺着近坑壁竖着垂下去、平铺在坑底、顺着远坑壁爬上来，不平着悬在坑上（不留"一条搭在坑口、一条在坑底"），坑两头不乱堆
    for (int shot : SHOTS) {
     if (!shard("unwindPit_" + t + shotTag(shot))) continue;
     double zA = -NC / 2.0 - 0.5, zB = zA - 2.0;
     Terrain pit = (x, z) -> (z < zA && z > zB) ? 62.0 : 63.0;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, pit, 0.0);
     p.run(2.0); p.measure = true;
     for (int q = 0; q < 3 * shot; q++) p.tick();
     double[] us0 = new double[NC]; boolean[] lost0 = new boolean[NC];
     TrackUnwind u = p.breakRow(1, TrackUnwind.topFraction(p.rowLoop(1, us0, lost0), NC, NC - 1)); p.snapTag = "pit" + shotTag(shot);
     p.towSpeed = 1.5; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     int guard = 0;
     while (u.state() != TrackUnwind.DONE && guard++ < 60 * 40) p.tick();
     String sc = "unwindPit_" + t + shotTag(shot);
     TrackChainLayer L = u.layer();
     int bottom = 0, bridge = 0, wallN = 0, wallF = 0;
     for (int i = 0; i < L.count(); i++) {
      double z = L.z(i), y = L.y(i);
      boolean inner = z < zA - 0.3 && z > zB + 0.3;
      if (inner && y < 62.5) bottom++;
      // 坑中间（离两边坑壁 0.3 m 以上）高过坑底半格、又不是竖着的板 = 平着悬在坑上
      if (inner && y > 62.5 && Math.abs(L.pitch(i)) < 1.0) bridge++;
      if (Math.abs(z - zA) < 0.3 && y < 62.9 && Math.abs(L.pitch(i)) > 1.0) wallN++;
      if (Math.abs(z - zB) < 0.3 && y < 62.9 && Math.abs(L.pitch(i)) > 1.0) wallF++;
     }
     out(sc, "done", u.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "pitBottom", bottom); out(sc, "pitBridge", bridge); out(sc, "wallNear", wallN); out(sc, "wallFar", wallF);
     double[] cq = p.chainQuality(u);
     out(sc, "gap", cq[0] / pitchM); out(sc, "gapXZ", p.gapXZ / pitchM); out(sc, "overlap", p.overlap); out(sc, "sink", cq[1]); out(sc, "float", cq[2]);
     out(sc, "chainPen", p.chainPen); out(sc, "hangJump", p.hangJump()); out(sc, "layJump", p.layJump()); out(sc, "laidJump", p.laidJump()); out(sc, "viewJump", Math.max(p.viewJ[0], p.viewJ[1]));
     p.frameOut(sc, 0, 1); p.endOut(sc, u); out(sc, "laneOff", p.laneOff(u.layer()));
     p.common(sc);
    }
    // 客户端中途重建（进入视距 / 区块重载 / 方块实体重建）：服务端铺到三分之一时，客户端按同步来的整份状态（TrackUnwindData，同存档格式）
    // 建本地那份，之后按滞后 LAG tick 的车身位姿接着铺：重建那一刻画面与服务端一致（不从头 begin、不把 C 段重新冻在车下），之后每 tick 板
    // 不瞬移，铺完两边每块位置一致（服务端甩出的实体换上来时不跳）
    for (int shot : SHOTS) {
     if (!shard("unwindSync_" + t + shotTag(shot))) continue;
     final int LAG = 2;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     for (int q = 0; q < 3 * shot; q++) p.tick();
     TrackUnwind u = p.breakRow(1, Double.NaN); p.snapTag = "sync" + shotTag(shot);
     p.run(0.5);
     p.towSpeed = 1.5; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     java.util.ArrayDeque<double[]> frames = new java.util.ArrayDeque<>();
     int guard = 0, total = u.frontPlates() + u.rearPlates();
     while (u.laidCount() * 3 < total && guard++ < 60 * 40) { p.tick(); if (p.step % 3 == 0) frames.add(p.rowFrame(1, p.state())); }
     String sc = "unwindSync_" + t + shotTag(shot);
     // 同步：服务端 write(clientPacket) 带的 TrackUnwindData = save()；客户端 TrackUnwind.load
     TrackUnwind c = TrackUnwind.load(kind, u.save());
     // C R11 同 TrackUnwindView：客户端这份滑落段自己不铺，等服务端的结果
     if (c != null) c.follower(true);
     out(sc, "loaded", c != null && c.laidCount() == u.laidCount() && c.state() == u.state() ? 1 : 0);
     double[] us = new double[NC]; boolean[] lost = new boolean[NC];
     TrackLoop lp = p.rowLoop(1, us, lost);
     int n = u.plates;
     double[] ys = new double[n], zs = new double[n], rots = new double[n], ys2 = new double[n], zs2 = new double[n], rots2 = new double[n];
     double[] wd = new double[6 * n], wd2 = new double[6 * n];
     int[] sl = new int[n], sl2 = new int[n];
     // 重建那一刻：同一位姿下客户端摆出来的与服务端逐块一致
     double[] frNow = p.rowFrame(1, p.state());
     p.rowGeom(u, us, lost); u.refloor(lp, frNow, p.baseProbe()); u.layout(lp, 1.0, frNow, ys, zs, rots, sl, wd);
     p.rowGeom(c, us, lost); c.refloor(lp, frNow, p.baseProbe()); c.layout(lp, 1.0, frNow, ys2, zs2, rots2, sl2, wd2);
     double[][] P1 = p.plateFrames(u, frNow, ys, zs, rots, sl, wd), P2 = p.plateFrames(c, frNow, ys2, zs2, rots2, sl2, wd2);
     double syncDiff = 0;
     // 断头（两头各 TAIL 块）只是客户端画面上的摆动，不同步：重建后从环带上垂下来重新摆
     for (int j = TrackUnwind.TAIL; j < n - TrackUnwind.TAIL; j++) {
      double[] a1 = P1[j], a2 = P2[j];
      syncDiff = Math.max(syncDiff, Math.sqrt((a1[0] - a2[0]) * (a1[0] - a2[0]) + (a1[1] - a2[1]) * (a1[1] - a2[1]) + (a1[2] - a2[2]) * (a1[2] - a2[2])));
     }
     out(sc, "syncDiff", syncDiff);
     // 之后：客户端按滞后 LAG tick 的位姿每 tick 推进、画（自己的地面探针不含服务端甩出的那条：游戏里客户端只探方块）
     WheelHeightProbe cprobe = p.baseProbe();
     guard = 0;
     // C R10 同 TrackBlockEntity.stepUnwind / TrackUnwindView.tick：服务端滑落段开始落 / 落完铺下时同步一份，客户端跟（PBD 关着时不跟）
     int evSeen = u.syncEvents();
     while (c.state() != TrackUnwind.DONE && guard++ < 60 * 60) {
      p.tick();
      if (p.step % 3 != 0) continue;
      frames.add(p.rowFrame(1, p.state()));
      while (frames.size() > LAG + 1) frames.poll();
      double[] fc = frames.peek();
      lp = p.rowLoop(1, us, lost);
      p.rowGeom(c, us, lost);
      if (u.syncEvents() != evSeen) { evSeen = u.syncEvents(); c.follow(u.save()); }
      c.step(lp, fc, 0.05, cprobe, true);
      c.refloor(lp, fc, cprobe);
      c.layout(lp, 1.0, fc, ys2, zs2, rots2, sl2, wd2);
      double[][] Pc = p.plateFrames(c, fc, ys2, zs2, rots2, sl2, wd2);
      p.trackJumps(2, c, Pc, sl2);
      p.viewStep(2, c, Pc, fc);
      p.chainFrame(2, c, Pc, sl2, fc);
     }
     out(sc, "clientDone", c.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "serverDone", u.state() == TrackUnwind.DONE ? 1 : 0);
     // 铺完：客户端每块与服务端（甩出的实体）同一块的距离
     double endDiff = 0;
     int both = 0;
     for (int j = 0; j < n; j++) {
      int i1 = u.slotOf(j), i2 = c.slotOf(j);
      if (i1 < 0 || i2 < 0) continue;
      both++;
      TrackChainLayer A = u.layer(), B = c.layer();
      endDiff = Math.max(endDiff, Math.sqrt(Math.pow(A.x(i1) - B.x(i2), 2) + Math.pow(A.y(i1) - B.y(i2), 2) + Math.pow(A.z(i1) - B.z(i2), 2)));
     }
     out(sc, "endDiff", endDiff); out(sc, "endBoth", both == n ? 1 : 0);
     out(sc, "hangJump", p.hangJ[2]); out(sc, "layJump", p.layJ[2]); out(sc, "laidJump", p.laidJ[2]); out(sc, "viewJump", p.viewJ[2]);
     p.frameOut(sc, 1, 2); p.endOut(sc, c); out(sc, "laneOff", p.laneOff(c.layer()));
     p.common(sc);
    }
    // 倒车同样两头各铺（不论前后）
    for (int shot : SHOTS) {
     if (!shard("unwindRev_" + t + shotTag(shot))) continue;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     for (int q = 0; q < 3 * shot; q++) p.tick();
     TrackUnwind u = p.breakRow(1, Double.NaN); p.snapTag = "rev" + shotTag(shot);
     p.run(0.5);
     p.towSpeed = -1.0; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     int guard = 0;
     while (u.travel() < 1.0 && guard++ < 60 * 10) p.tick();
     String sc = "unwindRev_" + t + shotTag(shot);
     out(sc, "laid1mRel", u.laidCount() / (2.0 * 16.0 / u.plateStep()));
     p.frameOut(sc, 0, 1);
     p.common(sc);
    }
    // 断在着地区（下段排中线处）：照常绕行、0 块落地，断口转到着地区边上才开始铺（前段整条经诱导轮铺到车前）
    for (int shot : SHOTS) {
     if (!shard("unwindGround_" + t + shotTag(shot))) continue;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     for (int q = 0; q < 3 * shot; q++) p.tick();
     TrackUnwind u = p.breakRow(1, 0.0); p.snapTag = "ground" + shotTag(shot);
     String sc = "unwindGround_" + t + shotTag(shot);
     out(sc, "circulate", u.state() == TrackUnwind.CIRCULATE ? 1 : 0);
     double edge = u.gapToRearEdge();
     p.towSpeed = 1.0; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos;
     int guard = 0, circLaid = 0;
     double startAt = -1, topAt = -1, topT = -1, arc = Double.NaN;
     double[] arcE = {Double.NaN, Double.NaN};
     while (u.state() != TrackUnwind.DONE && guard++ < 60 * 40) {
      p.tick();
      if (u.state() == TrackUnwind.CIRCULATE) circLaid = Math.max(circLaid, u.laidCount());
      else if (startAt < 0) startAt = u.travel();
      if (u.state() != TrackUnwind.CIRCULATE) for (int e = 0; e < 2; e++) if (Double.isNaN(arcE[e]) && u.pastTop(e)) { arcE[e] = u.arcTopToD(e); if (topAt < 0) arc = arcE[e]; }
      if (topAt < 0 && u.state() != TrackUnwind.CIRCULATE && u.pastTop(0) && u.pastTop(1)) { topAt = u.travel(); topT = p.step * DT; }
     }
     if (topAt < 0) { topAt = u.travel(); topT = p.step * DT; }
     out(sc, "circLaid", circLaid); out(sc, "startRel", startAt / edge);
     out(sc, "arcTopToD", arc);
     out(sc, "doneRel", topAt / (edge + u.hangLength() - (Double.isFinite(arc) ? arc : 0.0)));
     out(sc, "doneAfterTop", p.step * DT - topT);
     double[] cq = p.chainQuality(u);
     out(sc, "gap", cq[0] / pitchM); out(sc, "gapXZ", p.gapXZ / pitchM); out(sc, "overlap", p.overlap); out(sc, "sink", cq[1]); out(sc, "float", cq[2]);
     out(sc, "chainPen", p.chainPen);
     p.frameOut(sc, 0, 1); p.endOut(sc, u); out(sc, "laneOff", p.laneOff(u.layer()));
     p.common(sc);
    }
    // 边铺边转弯（只有左侧驱动，右侧断了往右拐）：铺下的链条顺着走过的路弯着铺
    for (int shot : SHOTS) {
     if (!shard("unwindTurn_" + t + shotTag(shot))) continue;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     if (dumping && shot == 0) { p.rec = new ArrayList<>(); p.recEvery = 3; p.prec = new ArrayList<>(); }
     for (int q = 0; q < 3 * shot; q++) p.tick();
     TrackUnwind u = p.breakRow(1, Double.NaN); p.snapTag = "turn" + shotTag(shot);
     p.rpmL = p.rpmFor(2.5); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     double yaw0 = p.yaw();
     int guard = 0;
     while (u.state() != TrackUnwind.DONE && guard++ < 60 * 30) p.tick();
     String sc = "unwindTurn_" + t + shotTag(shot);
     // 整条铺下的链条走向转过多少（不分正反：折回叠铺的一正一反）。R2：履带横向刚（TrackUnwind.YAW_MAX），这一排绕着自己原地转（半径远小于
     // 最小横向弯曲半径）时没定住的整段被车拖着转、不在前段里弯成弧，所以按整条量（原来只量前段）
     double bend = 0;
     TrackChainLayer bl = u.layer();
     for (int i = 0; i < bl.count(); i++) for (int k = i + 1; k < bl.count(); k++) {
      double c = Math.abs(bl.headX(i) * bl.headX(k) + bl.headZ(i) * bl.headZ(k));
      bend = Math.max(bend, Math.acos(Math.min(1.0, c)));
     }
     out(sc, "done", u.state() == TrackUnwind.DONE ? 1 : 0);
     out(sc, "turned", Math.abs(p.yaw() - yaw0)); out(sc, "bend", bend);
     double[] cq = p.chainQuality(u);
     out(sc, "gap", cq[0] / pitchM); out(sc, "gapXZ", p.gapXZ / pitchM); out(sc, "overlap", p.overlap); out(sc, "sink", cq[1]); out(sc, "float", cq[2]);
     out(sc, "chainPen", p.chainPen); out(sc, "laidJump", p.laidJump()); out(sc, "hangJump", p.hangJump());
     p.frameOut(sc, 0, 1); p.endOut(sc, u);
     p.common(sc);
     if (p.rec != null) dump("unwindTurn_" + kind.id, p, "右侧断带、只有左侧驱动 → 往右拐：链条顺着走过的路弯着铺", "flat");
    }
    // 边铺边原地急转（用户截图：转得比链条能弯的急，铺下的链条弯成 1–1.5 格半径的 U、板扇开叠在一起、另一段横穿过去）：拖着 0.5 m/s
    // 往前、外力拧着右转 0.8 rad/s 转 90°（转弯半径 0.6 m，远小于链条最小横向弯曲半径），再直着拖到铺完。链条不折成 U、不交叉、
    // 相邻两块横向 ≤ YAW_MAX（没定住的被车拖着横滑）
    for (int shot : SHOTS) {
     if (!shard("unwindPivot_" + t + shotTag(shot))) continue;
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.run(2.0); p.measure = true;
     if (dumping && shot == 0) { p.rec = new ArrayList<>(); p.recEvery = 3; p.prec = new ArrayList<>(); }
     for (int q = 0; q < 3 * shot; q++) p.tick();
     TrackUnwind u = p.breakRow(1, Double.NaN); p.snapTag = "pivot" + shotTag(shot);
     p.run(0.5);
     p.towSpeed = 0.5; p.yawRate = -0.8;
     double yaw0 = p.yaw(), turned = 0;
     int guard = 0;
     while (turned < Math.PI / 2 && guard++ < 60 * 10) {
      double y0 = p.yaw();
      p.tick();
      double d = p.yaw() - y0; if (d > Math.PI) d -= 2 * Math.PI; if (d < -Math.PI) d += 2 * Math.PI;
      turned += Math.abs(d);
     }
     p.yawRate = Double.NaN; p.yawHold = 4.0; p.headHold = p.yaw(); p.laneHold = p.pos; p.towSpeed = 1.0;
     guard = 0;
     while (u.state() != TrackUnwind.DONE && guard++ < 60 * 40) p.tick();
     String sc = "unwindPivot_" + t + shotTag(shot);
     out(sc, "done", u.state() == TrackUnwind.DONE ? 1 : 0); out(sc, "turned", turned);
     double[] cq = p.chainQuality(u);
     out(sc, "gap", cq[0] / pitchM); out(sc, "overlap", p.overlap); out(sc, "sink", cq[1]); out(sc, "float", cq[2]);
     out(sc, "chainPen", p.chainPen); out(sc, "laidJump", p.laidJump()); out(sc, "hangJump", p.hangJump());
     p.frameOut(sc, 0, 1); p.endOut(sc, u);
     p.common(sc);
     if (p.rec != null) dump("unwindPivot_" + kind.id, p, "右侧断带、边拖边急转 90°（半径 0.6 m）：没定住的链条被车拖着横滑，不弯成 U、不交叉", "flat");
    }
    // 验收 5：履带 / 光负重轮压上横在路上的链条（被顶起、不穿）；原地转向压在链条上不穿
    double xR = CarTireMount.anchor(W - 1, (int) BY, 0, new WheelVec(1, 0, 0), kind).x - W / 2.0;
    for (int bare = 0; bare < 2 && !sweepWorker; bare++) {
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.0);
     p.groundChains.add(p.straightChain(xR - 1.2, -NC / 2.0 - 2.5, 1, 0, 10));
     if (bare == 1) { p.dmg = new int[2 * NC]; for (int i = NC; i < 2 * NC; i++) p.dmg[i] = WheelCommand.TRACK_NO_DRIVE | WheelCommand.TRACK_BARE; }
     p.run(1.5); p.measure = true;
     if (bare == 0) { p.rpmL = p.rpmR = p.rpmFor(2); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT; }
     else { p.towSpeed = 1.5; p.yawHold = 4.0; }
     p.run(6.0);
     String sc = (bare == 0 ? "chainCross_" : "chainCrossBare_") + t;
     out(sc, "chainPen", p.chainPen); out(sc, "riseRel", p.chainRise / hc); out(sc, "past", -p.pos.z > NC / 2.0 + 3.5 ? 1 : 0);
     p.common(sc);
    }
    for (int bare = 0; bare < 2 && !sweepWorker; bare++) {
     TrackSimProbe p = new TrackSimProbe(kind, m0, W, NC, flat(), 0.3);
     p.groundChains.add(p.straightChain(xR, NC / 2.0 + 1.0, 0, -1, (NC + 2) * 4 + 1));
     if (bare == 1) { p.dmg = new int[2 * NC]; for (int i = NC; i < 2 * NC; i++) p.dmg[i] = WheelCommand.TRACK_NO_DRIVE | WheelCommand.TRACK_BARE; }
     p.run(2.0); p.measure = true;
     p.rpmL = p.rpmFor(3); p.rpmR = p.rpmFor(-3); p.accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
     double turned = p.turnFor(4.0);
     String sc = (bare == 0 ? "chainPiv_" : "chainPivBare_") + t;
     out(sc, "chainPen", p.chainPen); out(sc, "riseRel", p.chainRise / hc); out(sc, "turned", Math.abs(turned));
     p.common(sc);
    }
   }
   // 直驱：256 RPM 目标地速 = 2π × 主动轮半径 / 60 × 256；0 RPM 不驱动
   out("direct_" + kind.id, "v256", WheelTuning.driveSpeed(kind, 256) / (2 * Math.PI * kind.driveRadius / 60 * 256));
   out("direct_" + kind.id, "zeroFree", Double.isNaN(WheelTuning.driveSpeed(kind, 0)) ? 1 : 0);
   // 挂点：静载轮心在方块底上 2 px；横向 = 履带中线
   out("mount_" + kind.id, "hubLow", Math.abs(kind.anchorY - CarTireMount.staticHubDrop(kind) - 2.0 / 16.0));
   WheelVec a = CarTireMount.anchor(10, 64, 20, new WheelVec(1, 0, 0), kind);
   out("mount_" + kind.id, "sideErr", Math.abs(a.x - 10.5 - kind.anchorSide) + Math.abs(a.z - 20.5));
   // 应力：按主动轮半径
   out("stress_" + kind.id, "perR", WheelTuning.stressImpact(kind, 2500, 2.0) / kind.driveRadius);
   // 种类：不转向、可刹、不收、不按前轴转、不是起落架 / 轮胎；侧向抓地 0.6
   out("kind_" + kind.id, "flags", (!kind.steerable && kind.brakeable && !kind.retractable && !kind.frontSteer() && !kind.isGear()
     && !kind.isTire() && kind.isTrack()) ? 1 : 0);
   out("kind_" + kind.id, "latGrip", kind.latGrip);
   // 画面姿态：静载居中、压到底夹在画面上限（≤ 0.75 行程）、伸到底 = −静载压缩
   TrackPose s0 = TrackPose.of(kind, kind.sag * kind.travel, 0, true, true, true);
   TrackPose s1 = TrackPose.of(kind, kind.travel, 0, true, true, true);
   TrackPose s2 = TrackPose.of(kind, 0, 0, true, true, true);
   out("pose_" + kind.id, "static", Math.abs(s0.roadPosY));
   // TR-3 取代 TR-1 的"≤ 0.75 行程"：画面 = 整个物理行程，只在负重轮顶上的履带顶到挡泥板时截住（TR-3 卡第 4 段变更）
   double topTr3 = Math.min((1 - kind.sag) * kind.travel * 16, TrackPose.roadFenderMax(kind));
   out("pose_" + kind.id, "clampTop", Math.abs(s1.roadPosY - TrackPose.suspMax(kind)) + Math.abs(TrackPose.suspMax(kind) - topTr3));
   out("pose_" + kind.id, "droop", Math.abs(s2.roadPosY + kind.sag * kind.travel * 16));
   // 主动轮节圆 = 主动轮半径 × 16（直驱口径与画面一致）
   out("pose_" + kind.id, "sprocketPitch", Math.abs(TrackPose.sprocketRho(kind) - kind.driveRadius * 16));
  }
  // 扫描进程只跑扫描项
  if (sweepWorker) { System.out.println("DONE"); return; }
  // GV-9 服务器卡顿（用户 T72：重型履带、5 宽、每侧 7 格、18.9 t；日志里服务器落后 6–22 s）：原来按墙钟判轮子过期 → 全船轮子一起断开、弹起
  {
   int[][] sched = {{18, 60, 10}, {18, 120, 5}, {36, 0, 0}};
   String[] tag = {"3tps_1s", "3tps_2s", "1.7tps"};
   for (int q = 0; q < sched.length; q++) {
    TrackSimProbe p = new TrackSimProbe(WheelKind.TRACK_HEAVY, 18937.5, 5, 7, flat(), 0.0);
    p.run(2.0);
    p.lagPeriod = sched[q][0]; p.lagStall = sched[q][1]; p.lagEvery = sched[q][2];
    p.measure = true; p.liftoffs = 0;
    double ymin = 1e9, ymax = -1e9, vy = 0;
    for (int i = 0; i < 60 * 20; i++) { p.tick(); ymin = Math.min(ymin, p.pos.y); ymax = Math.max(ymax, p.pos.y); vy = Math.max(vy, Math.abs(p.vel.y)); }
    out("lag_rest_" + tag[q], "yRange", ymax - ymin); out("lag_rest_" + tag[q], "lift", p.liftoffs); out("lag_rest_" + tag[q], "vy", vy);
   }
   // 开着车（4 m/s）遇到 2 s 卡顿：悬挂照撑、不弹；卡着的时候不按旧转速继续加速（滑行），恢复后接着开
   {
    TrackSimProbe p = new TrackSimProbe(WheelKind.TRACK_HEAVY, 18937.5, 5, 7, flat(), 0.0);
    p.run(2.0);
    p.rpmL = p.rpmR = p.rpmFor(4); p.accel = 2.0; p.run(4.0);
    p.lagPeriod = 18; p.lagStall = 120; p.lagEvery = 5;
    p.measure = true; p.liftoffs = 0;
    double ymin = 1e9, ymax = -1e9, gain = 0, v0 = p.speed(), vmin = 99;
    for (int i = 0; i < 60 * 20; i++) {
     double before = p.speed();
     p.tick();
     ymin = Math.min(ymin, p.pos.y); ymax = Math.max(ymax, p.pos.y); vmin = Math.min(vmin, p.speed());
     if (p.lagSince > 18) gain = Math.max(gain, p.speed() - before);
    }
    out("lag_drive", "yRange", ymax - ymin); out("lag_drive", "lift", p.liftoffs); out("lag_drive", "stallGain", gain);
    out("lag_drive", "v0", v0); out("lag_drive", "vEnd", p.speed());
   }
   // 一格方块断开（其余照常 20 Hz 刷新）：0.5 s 后这一格不再出力（原来的保护还在）
   {
    TrackSimProbe p = new TrackSimProbe(WheelKind.TRACK_HEAVY, 18937.5, 5, 7, flat(), 0.0);
    p.run(2.0);
    p.frozen = 3;
    p.run(1.0);
    double f = 0;
    for (int i = 0; i < 30; i++) { p.tick(); f = Math.max(f, p.last.wheelForce()[3].length()); }
    out("lag_unplugged", "force", f);
   }
  }
  // 其他种类 latGrip = 1、driveRadius = radius（求解器原式不变）
  {
   double worst = 0;
   for (WheelKind k : WheelKind.values()) if (!k.isTrack()) worst = Math.max(worst, Math.abs(k.latGrip - 1) + Math.abs(k.driveRadius - k.radius));
   out("others", "unchanged", worst);
  // TR-4 弹种：类名 + 注册名（小写）里的 AP 标记；高爆 / 机枪 / 防空 / 榴霰不算
  String[][] rounds = {
   {"rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.apshotprojectile createbigcannons:ap_shot", "1"},
   {"rbasamoyai.createbigcannons.munitions.big_cannon.ap_shell.apshellprojectile createbigcannons:ap_shell", "1"},
   {"rbasamoyai.createbigcannons.munitions.big_cannon.solid_shot.solidshotprojectile createbigcannons:shot", "1"},
   {"rbasamoyai.createbigcannons.munitions.autocannon.ap_round.apautocannonprojectile createbigcannons:ap_autocannon", "1"},
   {"cbcmoreshells.apfsdsshotprojectile cbcms:apfsds_shot", "1"},
   {"com.yourname.radaraddon.munitions.big_cannon.navalapshotprojectile radaraddon:naval_ap_shot", "1"},
   {"rbasamoyai.createbigcannons.munitions.big_cannon.he_shell.heshellprojectile createbigcannons:he_shell", "0"},
   {"rbasamoyai.createbigcannons.munitions.big_cannon.shrapnel.shrapnelshellprojectile createbigcannons:shrapnel_shell", "0"},
   {"rbasamoyai.createbigcannons.munitions.autocannon.bullet.machinegunprojectile createbigcannons:machine_gun_bullet", "0"},
   {"rbasamoyai.createbigcannons.munitions.autocannon.flak.flakautocannonprojectile createbigcannons:flak_autocannon", "0"},
   {"com.yourname.radaraddon.munitions.big_cannon.navalheshellprojectile radaraddon:naval_he_shell", "0"},
  };
  int wrong = 0;
  for (String[] r : rounds) if (TrackDamage.armourPiercing(r[0]) != "1".equals(r[1])) wrong++;
  out("dmgrules", "roundWrong", wrong);
  out("dmgrules", "bigHits", Math.ceil(TrackDamage.FULL / TrackDamage.damage(TrackDamage.BIG_AP, false, false)));
  out("dmgrules", "heatHits", Math.ceil(TrackDamage.FULL / TrackDamage.damage(TrackDamage.HEAT, false, false)));
  out("dmgrules", "heatSkirtHits", Math.ceil(TrackDamage.FULL / TrackDamage.damage(TrackDamage.HEAT, false, true)));
  out("dmgrules", "autoHits", Math.ceil(TrackDamage.FULL / TrackDamage.damage(TrackDamage.AUTO_AP, false, false)));
  out("dmgrules", "autoFastHits", Math.ceil(TrackDamage.FULL / TrackDamage.damage(TrackDamage.AUTO_AP, true, false)));
  out("dmgrules", "autoSkirtHits", Math.ceil(TrackDamage.FULL / TrackDamage.damage(TrackDamage.AUTO_AP, false, true)));
  out("dmgrules", "bigSkirtHits", Math.ceil(TrackDamage.FULL / TrackDamage.damage(TrackDamage.BIG_AP, false, true)));
  boolean flagsOk = TrackDamage.flags(TrackDamage.OK, false, TrackDamage.FULL) == 0
    && TrackDamage.flags(TrackDamage.BROKEN, false, TrackDamage.FULL) == WheelCommand.TRACK_NO_DRIVE
    && TrackDamage.flags(TrackDamage.OFF, false, TrackDamage.FULL) == (WheelCommand.TRACK_NO_DRIVE | WheelCommand.TRACK_BARE)
    && TrackDamage.flags(TrackDamage.OK, true, TrackDamage.FULL) == WheelCommand.TRACK_NO_DRIVE
    && TrackDamage.flags(TrackDamage.OK, false, 0.0) == WheelCommand.TRACK_LOST
    // CH-1 克里斯蒂：断了 / 甩掉 = 负重轮驱动（不置不驱动 / 光负重轮），主动轮坏照旧不驱动；完好 = 0
    && TrackDamage.flags(TrackDamage.OK, false, TrackDamage.FULL, false, true) == 0
    && TrackDamage.flags(TrackDamage.BROKEN, false, TrackDamage.FULL, false, true) == WheelCommand.TRACK_ON_WHEELS
    && TrackDamage.flags(TrackDamage.OFF, false, TrackDamage.FULL, true, true) == WheelCommand.TRACK_ON_WHEELS
    && TrackDamage.flags(TrackDamage.OFF, true, TrackDamage.FULL, false, true) == (WheelCommand.TRACK_ON_WHEELS | WheelCommand.TRACK_NO_DRIVE);
  WheelCommand nd = new WheelCommand(1.0, 0, 1, 3.0, 2.0, 0.0, Double.NaN, WheelCommand.TRACK_NO_DRIVE);
  WheelCommand lost = new WheelCommand(0, 0, 1, 3.0, 2.0, 0.0, Double.NaN, WheelCommand.TRACK_LOST);
  out("dmgrules", "flags", flagsOk && !nd.driving() && nd.brake() == 0 && lost.stowed() ? 1 : 0);
  }
  // Create 方向一致性：4 个车头 × 左右两侧，接地按目标地速前进时 ① 画面主动轮绕世界的角速度 = 传动杆角速度；
  // ② 下段履带板相对车身向后（速度 = −地速）、上段向前；③ 同转速两侧目标地速相同
  {
   int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};  // 北 东 南 西
   double[] yawDeg = {0, 270, 180, 90};                // GeoBlockRenderer.rotateBlock：N 0 / E 270 / S 180 / W 90（绕 +Y）
   double worst = 0, sameShaft = 0, belt = 0;
   for (WheelKind kind : kinds) {
    double rpm = 60, s = rpm * 2 * Math.PI / 60;
    for (int f = 0; f < 4; f++) {
     WheelVec fwd = new WheelVec(dirs[f][0], 0, dirs[f][1]);
     int[] cw = dirs[(f + 1) % 4];
     WheelVec axisPos = new WheelVec(Math.abs(cw[0]), 0, Math.abs(cw[1]));
     double v = WheelTuning.driveSpeed(kind, rpm * CarTireMount.driveSign(axisPos, fwd));
     double[] vs = new double[2];
     for (int side = 0; side < 2; side++) {
      boolean right = side == 1;
      vs[side] = v;
      double dist = v * 1.0;  // 1 s 走的距离（排尾那一格的 spin × R）；车尾格画主动轮
      double rotX = TrackPose.of(kind, 0.1, dist, right, true, false).sprocketRotX;
      int mf = right ? f : (f + 2) % 4;
      double th = Math.toRadians(yawDeg[mf]);
      WheelVec modelX = new WheelVec(Math.cos(th), 0, -Math.sin(th));
      WheelVec modelZ = new WheelVec(Math.sin(th), 0, Math.cos(th));
      worst = Math.max(worst, modelX.mul(rotX).sub(axisPos.mul(s)).length());
      // 整排环带（TrackLoop，3 格）：小位移 d 时下段（rotX 0）那块的 posZ 沿模型 Z 的世界方向 = −车头 × d，上段（rotX π）= +车头 × d
      double d = 0.01, mz = right ? 1 : -1;
      TrackLoop lp = TrackLoop.of(kind, new double[3], 0, 0, 0, 0);
      int cnt = TrackLoop.linkCount(kind, 3, 0, 0, 0, 0);
      double[] y0 = new double[cnt], z0 = new double[cnt], r0 = new double[cnt], y1 = new double[cnt], z1 = new double[cnt], r1 = new double[cnt];
      lp.links(0, cnt, y0, z0, r0);
      lp.links(d, cnt, y1, z1, r1);
      int kb = -1, kt = -1;
      for (int k = 0; k < cnt; k++) {
       if (kb < 0 && Math.abs(r0[k]) < 1e-9 && Math.abs(r1[k]) < 1e-9) kb = k;
       if (kt < 0 && Math.abs(Math.abs(r0[k]) - Math.PI) < 1e-9 && Math.abs(Math.abs(r1[k]) - Math.PI) < 1e-9) kt = k;
      }
      if (kb < 0 || kt < 0) { belt = 99; continue; }
      WheelVec bottom = modelZ.mul(mz * (z1[kb] - z0[kb]) / 16.0), top = modelZ.mul(mz * (z1[kt] - z0[kt]) / 16.0);
      belt = Math.max(belt, bottom.add(fwd.mul(d)).length() + top.sub(fwd.mul(d)).length());
     }
     sameShaft = Math.max(sameShaft, Math.abs(vs[0] - vs[1]));
     double roll = axisPos.cross(WheelVec.UP).dot(fwd) * s * kind.driveRadius;
     worst = Math.max(worst, Math.abs(roll - v));
    }
   }
   out("create", "visualVsShaft", worst);
   out("create", "beltDirection", belt);
   out("create", "sameShaftSides", sameShaft);
  }
  System.out.println("DONE");
 }
}
'''

PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe",
        "WheelGround", "WheelKind", "WheelCommand", "WheelControls", "WheelControlBus", "GearSequencer", "LandingGearPose",
        "WheelSpec", "WheelTune", "WheelBodyState", "WheelStepResult", "WheelVehicleSolver", "TrackGearbox", "CarTireMount", "TrackPose", "TrackLoop", "TrackShoeChain", "TrackDamage", "TrackPegTrial",
        "TrackChain", "TrackChainLayer", "TrackChainProbe", "TrackUnwind", "TrackBogie", "TrackSlackEnd", "WheelDebris", "TrackWheelKick", "TrackPlates", "WheelColumnMemo", "TrackBeltSpeed",
        "TrackChainPbd", "TrackLoopCache"]

# (场景前缀, 指标, 比较, 阈值, 中文说明)；门限同标准车轮 / 汽车轮胎，履带专有的单独注明
GATES = [
    ("gears_", "ups", ">=", 5, "TR-4 自动档：平地起步一路升到 6 档"),
    ("gears_", "top", ">=", 6, "TR-4 自动档：最高挂到 6 档"),
    ("gears_", "downs", "<=", 0, "TR-4 自动档：平地加速不降档（不来回跳）"),
    ("gears_", "skips", "<=", 0, "TR-4 自动档：不跳档"),
    ("gears_", "topRel", "range", (0.95, 1.03), "TR-4 自动档：最终到 256 RPM 直驱地速"),
    ("gears_", "dipRatio", "<=", 0.7, "TR-4 自动档：升档时纵向加速度可测地掉一下（换档一晃）"),
    ("gears_", "loadOff", "<=", 0.01, "TR-5 R1 停转 0.5 s 负荷回 0（用户：停车了还是开车的声音）"),
    ("gears_", "idleAfter", "<=", 1e-9, "TR-5 R1 停转刹停后发动机回怠速"),
    ("gears_", "loadAfter", "<=", 0.01, "TR-5 R1 停转刹停后负荷 0"),
    ("hillgear_", "upsOnRamp", "<=", 0, "TR-4 自动档：30° 坡上不升档"),
    ("hillgear_", "lowGear", "<=", 2, "TR-4 自动档：30° 坡上自动降到 1–2 档"),
    ("revgear_", "gear", ">=", 1, "TR-4 自动档：停车后要倒车 → 挂倒档"),
    ("revgear_", "vRel", "range", (0.95, 1.05), "TR-4 自动档：倒车到设定速度"),
    ("edge_", "pen", "<=", 0.05, "TR-4 履带宽度：半条履带压在 1 格方块上，履带不穿进方块（≤ 5 cm）"),
    ("edge_", "roll", "<=", -3.0, "TR-4 履带宽度：车身朝悬空的右侧倾（左侧被方块顶起）"),
    ("edge_", "rest", "<=", 0.05, "TR-4 履带宽度：压在方块边上静置不晃"),
    ("edgeOld_", "pen", ">=", 0.3, "TR-4 场景有效（改前只采中线）：外半边穿进方块 ≥ 0.3 m"),
    ("side_", "pen", "<=", 0.05, "TR-4 15° 横坡：履带不穿进坡面（≤ 5 cm）"),
    ("side_", "creep", "<=", 0.05, "TR-4 15° 横坡刹车静置 3 s 不溜（≤ 5 cm）"),
    ("dmgpart_", "midHub", ">=", 1, "TR-4 命中部位：中间格轮心处 = 负重轮"),
    ("dmgpart_", "midTop", ">=", 1, "TR-4 命中部位：中间格上段 = 履带板"),
    ("dmgpart_", "midBottom", ">=", 1, "TR-4 命中部位：下段履带（负重轮圈外）= 履带板"),
    ("dmgpart_", "idler", ">=", 1, "TR-4 命中部位：车头格诱导轮圆心 = 端轮（诱导轮）"),
    ("dmgpart_", "sprocket", ">=", 1, "TR-4 命中部位：车尾格主动轮圆心 = 端轮（主动轮）"),
    ("thrown_", "rightTurn", ">=", 1, "TR-4 右侧履带甩掉：两侧同转速前进 → 往右偏（右侧没有驱动）"),
    ("thrown_", "turned", ">=", 0.3, "TR-4 右侧履带甩掉：6 s 偏转 ≥ 0.3 rad"),
    ("thrown_", "pivotDrift", ">=", 1.0, "TR-4 右侧履带甩掉：左进右退转不了原地，绕右侧打转（中心漂移 ≥ 1 m）"),
    ("thrown_", "midLift", "<=", 0, "TR-4 右侧履带甩掉：光负重轮（中间格）行驶不离地乱跳（端格只剩诱导轮 / 主动轮，本来就悬着、碰障碍才着地）"),
    ("sprocket_", "rightTurn", ">=", 1, "TR-4 右侧主动轮坏：两侧同转速前进 → 往右偏"),
    ("sprocket_", "turned", ">=", 0.3, "TR-4 右侧主动轮坏：6 s 偏转 ≥ 0.3 rad"),
    ("sprocket_", "pivotDrift", ">=", 1.0, "TR-4 右侧主动轮坏：原地转向变成绕右侧打转（中心漂移 ≥ 1 m）"),
    ("thrown_", "v", "<=", 1.8, "TR-5 R1 右侧履带甩掉：4 m/s 指令只剩跛行（≤ 1.8 m/s，用户：断带后还跑得一样快）"),
    ("sprocket_", "v", "<=", 1.8, "TR-5 R1 右侧主动轮坏：4 m/s 指令只剩跛行（≤ 1.8 m/s）"),
    ("revBrake_", "v0", ">=", 5.0, "RB-1 反转刹车：先开到 ≥ 5 m/s"),
    ("revBrake_", "decel", ">=", 4.0, "RB-1 反转刹车：前进中传动杆反转 = 刹车，平均减速 ≥ 4 m/s²（原来按 2 m/s² 加速度档位慢慢反向）"),
    ("revBrake_", "vBack", "<=", -1.0, "RB-1 反转刹车：停下后照常反向驱动，3 s 后往后走 ≥ 1 m/s"),
    ("christie_", "v", ">=", 3.0, "CH-1 克里斯蒂右侧履带甩掉：负重轮直接驱动，4 m/s 指令照样 ≥ 3 m/s（用户：履带断了还能跑）"),
    ("christie_", "midLift", "<=", 0, "CH-1 克里斯蒂右侧履带甩掉：光负重轮驱动行驶不离地乱跳"),
    ("lostwheel_", "rest", "<=", 0.05, "TR-4 一格负重轮没了：静置不晃"),
    ("unwind_", "stopLaid", "<=", 0, "TR-5 停着断（断在挂着部分正中）：0 块落地，履带还挂在轮上"),
    ("unwind_", "stopState", "range", (2, 2), "TR-5 断在挂着的部分：直接进入「边开边铺」（等车动）"),
    ("unwind_", "tailSag", ">=", 0.5, "TR-5 断头受重力下垂：端头比断的那一刻低 ≥ 0.5 px（夹在负重轮 / 地面之上）"),
    ("unwind_", "laid1mRel", "range", (0.75, 1.25), "TR-5 拖着直走 1 m：落地块数 ≈ 2 × 1 m / 节距（前后两段各铺）"),
    ("unwind_", "done", ">=", 1, "TR-5 开够距离整条落地（甩掉）"),
    ("unwind_", "doneRel", "range", (0.9, 1.2), "TR-5 开够挂着部分一半长度才整条落地（断在正中：前后两段各一半）；C R4 协调口径：量到两段自由端都过了端轮顶那一刻、分母减端轮顶 → D 那段弧长（arcTopToD，后到顶那段，生产环带几何；之后贴轮那截滑落）"),
    ("unwind_", "doneAfterTop", "<=", 1.5, "TR-5 C R4 自由端过了端轮顶以后 ≤ 1.5 s 整条落地铺完（贴轮那截滑落，不靠再开出去）"),
    ("unwind_", "gap", "<=", 1.2, "TR-5 落地链条相邻块板心（三维）间距 ≤ 1.2 节距（折回叠铺处含一个板厚高差）"),
    ("unwind_", "sink", "<=", 0.01, "TR-5 落地链条不陷地 ≤ 1 cm（每块前中后对方块 / 先铺的板）"),
    ("unwind_", "float", "<=", 0.02, "TR-5 落地链条不悬空 ≤ 2 cm（每块贴着支承；竖着靠墙的下端接着贴地的邻块）"),
    ("unwind_", "overlap", "<=", 0.02, "TR-5 落地链条不相邻的两块板体不互相插进去（≤ 2 cm）"),
    ("unwind_", "chainPen", "<=", 0.01, "TR-5 铺链期间这一排光负重轮压在自己铺下的链条上不穿（≤ 1 cm）"),
    ("unwind_", "hangJump", "<=", 0.35, "TR-5 不瞬移：挂着的板一 tick 最多挪 0.35 m（C R3 由 0.6 收紧：改前 0.42 m = 断头摆 ↔ 贴环带一 tick 翻、overSpan 误抬 D）"),
    ("unwind_", "viewJump", "<=", 0.35, "TR-5 不瞬移（客户端画面同式 TrackUnwindView）：画出来的任一块（车上 / 挂着 / 铺下）一 tick 最多挪 0.35 m（C R3 由 0.5 收紧，改前 0.45 m）"),
    ("unwind_", "laidJump", "<=", 0.001, "TR-5 铺下的板定住不动"),
    ("unwindRev_", "laid1mRel", "range", (0.75, 1.25), "TR-5 倒车 1 m 同样前后两段各铺（不论前后）"),
    ("unwindGround_", "circulate", ">=", 1, "TR-5 断在着地区：照常绕行"),
    ("unwindGround_", "circLaid", "<=", 0, "TR-5 断在着地区：绕行时 0 块落地"),
    ("unwindGround_", "startRel", "range", (0.9, 1.1), "TR-5 断口转到着地区边上才开始铺（开出的路 = 断口到车尾铺板点）"),
    ("unwindGround_", "doneRel", "range", (0.9, 1.15), "TR-5 断在着地区：再开挂着部分整长（前段整条经诱导轮铺到车前）才整条落地；C R4 协调口径：量到两段自由端都过了端轮顶那一刻、分母减 arcTopToD"),
    ("unwindGround_", "doneAfterTop", "<=", 1.5, "TR-5 C R4 自由端过了端轮顶以后 ≤ 1.5 s 整条落地铺完"),
    ("unwindGround_", "gap", "<=", 1.2, "TR-5 落地链条相邻块板心（三维）间距 ≤ 1.2 节距"),
    ("unwindGround_", "sink", "<=", 0.01, "TR-5 落地链条不陷地 ≤ 1 cm"),
    ("unwindGround_", "float", "<=", 0.02, "TR-5 落地链条不悬空 ≤ 2 cm"),
    ("unwindGround_", "overlap", "<=", 0.02, "TR-5 落地链条不相邻的两块板体不互相插进去（≤ 2 cm）"),
    ("unwindPit_", "done", ">=", 1, "TR-5 过坑（1 格深 2 格宽）边开边铺：整条落地"),
    ("unwindPit_", "pitBottom", ">=", 3, "TR-5 过坑：链条垂进坑里平铺在坑底（坑中间 ≥ 3 块落在坑底）"),
    ("unwindPit_", "pitBridge", "<=", 0, "TR-5 过坑：没有板平着悬在坑上（截图：一条搭在坑口、一条在坑底）"),
    ("unwindPit_", "wallNear", ">=", 1, "TR-5 过坑：顺着近坑壁竖着垂下去"),
    ("unwindPit_", "wallFar", ">=", 1, "TR-5 过坑：顺着远坑壁竖着爬上来"),
    ("unwindPit_", "gap", "<=", 1.2, "TR-5 过坑：相邻块板心（三维）间距 ≤ 1.2 节距（坑边 / 坑壁处不散开）"),
    ("unwindPit_", "sink", "<=", 0.01, "TR-5 过坑：不陷地 ≤ 1 cm"),
    ("unwindPit_", "float", "<=", 0.02, "TR-5 过坑：不悬空 ≤ 2 cm（竖着靠坑壁的下端接着贴地的邻块）"),
    ("unwindPit_", "overlap", "<=", 0.02, "TR-5 过坑：坑两头不乱堆，不相邻两块板体不互相插进去（≤ 2 cm）"),
    ("unwindPit_", "chainPen", "<=", 0.01, "TR-5 过坑：光负重轮压链条不穿（≤ 1 cm）"),
    ("unwindPit_", "hangJump", "<=", 0.35, "TR-5 过坑不瞬移：挂着的板一 tick 最多挪 0.35 m（C R3 由 0.6 收紧，改前 0.49 m；过坑边送链 = 车 + 4 m/s × 0.05 ≈ 0.3 m）"),
    ("unwindPit_", "viewJump", "<=", 0.35, "TR-5 过坑不瞬移（客户端画面同式）：画出来的板一 tick 最多挪 0.35 m（C R3 由 0.5 收紧；掉进坑的板按 4 m/s 落下去）"),
    ("unwindPit_", "laidJump", "<=", 0.001, "TR-5 过坑：铺下的板定住不动"),
    ("unwindSync_", "loaded", ">=", 1, "TR-5 客户端中途重建：按同步来的整份状态（TrackUnwindData）读回，已铺块数 / 状态与服务端一致"),
    ("unwindSync_", "syncDiff", "<=", 0.01, "TR-5 客户端中途重建那一刻：同一位姿下摆出来的板与服务端逐块一致（≤ 1 cm；断头只是画面摆动不算）"),
    ("unwindSync_", "clientDone", ">=", 1, "TR-5 客户端中途重建后按滞后 2 tick 的位姿接着铺完"),
    ("unwindSync_", "endBoth", ">=", 1, "TR-5 客户端中途重建：铺完两边块数一致"),
    ("unwindSync_", "endDiff", "<=", 0.05, "TR-5 客户端中途重建：铺完每块与服务端（甩出的实体）同一块相距 ≤ 5 cm（换成实体时不跳）"),
    ("unwindSync_", "hangJump", "<=", 0.35, "TR-5 客户端中途重建后不瞬移：挂着的板一 tick 最多挪 0.35 m（C R3 由 0.6 收紧）"),
    ("unwindSync_", "viewJump", "<=", 0.35, "TR-5 客户端中途重建后不瞬移（画面同式）：画出来的板一 tick 最多挪 0.35 m（C R3 由 0.5 收紧）"),
    ("unwindSync_", "laidJump", "<=", 0.001, "TR-5 客户端中途重建：铺下的板定住不动"),
    ("unwindTurn_", "done", ">=", 1, "TR-5 边铺边转弯（只有左侧驱动）整条落地"),
    ("unwindTurn_", "bend", ">=", 0.2, "TR-5 转弯就弯着铺：铺下的整条链条走向转过 ≥ 0.2 rad（R2 履带横向刚：原地转时没定住的整段被拖着转，按整条量）"),
    ("unwindTurn_", "gap", "<=", 1.2, "TR-5 转弯铺的链条相邻块板心（三维）间距 ≤ 1.2 节距（原地转向堆起来也是一条链）"),
    ("unwindTurn_", "sink", "<=", 0.01, "TR-5 转弯铺的链条不陷地 ≤ 1 cm"),
    ("unwindTurn_", "float", "<=", 0.02, "TR-5 转弯铺的链条不悬空 ≤ 2 cm（堆起来的每块贴着下面的板 / 地面）"),
    ("unwindTurn_", "overlap", "<=", 0.02, "TR-5 边铺边转弯：不相邻两块板体互相插进去 ≤ 2 cm（一个销最多往旁边拐 3°，转得急就拖着横滑，不弯成 U）"),
    ("unwindTurn_", "chainPen", "<=", 0.01, "TR-5 边铺边转弯：光负重轮压链条不穿（≤ 1 cm）"),
    ("unwind_", "linkMax", "<=", 1.05, "TR-5 R2 一处断 = 一整条链：每帧（渲染器同一份 layout）相邻两块板心 ≤ 1.05 节距（车上 / 挂着 / 铺下首尾相接，没有第二截）"),
    ("unwind_", "yawMax", "<=", 3.05, "TR-5 R2 履带往旁边弯不动：每帧相邻两块横向夹角 ≤ 3°（TrackUnwind.YAW_MAX；上下折回不算）"),
    ("unwind_", "overMax", "<=", 0.02, "TR-5 R2 每帧任意不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含最后几块）"),
    ("unwind_", "floatMax", "<=", 0.02, "TR-5 R2 每帧铺下的板贴着支承 ≤ 2 cm（不悬空；挂着的两头都连着）"),
    ("unwind_", "tailBad", "<=", 0, "TR-5 R2 自由端只往下垂 / 搭在地上，不横着悬在半空"),
    ("unwind_", "crossMax", "<=", 15, "TR-5 R2 不交叉：铺下 / 挂着的两块不相邻板脚印叠在一起时夹角 ≤ 15°（折回叠铺是平行的）"),
    ("unwindPit_", "linkMax", "<=", 1.05, "TR-5 R2 一处断 = 一整条链：每帧（渲染器同一份 layout）相邻两块板心 ≤ 1.05 节距（车上 / 挂着 / 铺下首尾相接，没有第二截）"),
    ("unwindPit_", "yawMax", "<=", 3.05, "TR-5 R2 履带往旁边弯不动：每帧相邻两块横向夹角 ≤ 3°（TrackUnwind.YAW_MAX；上下折回不算）"),
    ("unwindPit_", "overMax", "<=", 0.02, "TR-5 R2 每帧任意不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含最后几块）"),
    ("unwindPit_", "floatMax", "<=", 0.02, "TR-5 R2 每帧铺下的板贴着支承 ≤ 2 cm（不悬空；挂着的两头都连着）"),
    ("unwindPit_", "tailBad", "<=", 0, "TR-5 R2 自由端只往下垂 / 搭在地上，不横着悬在半空"),
    ("unwindPit_", "crossMax", "<=", 15, "TR-5 R2 不交叉：铺下 / 挂着的两块不相邻板脚印叠在一起时夹角 ≤ 15°（折回叠铺是平行的）"),
    ("unwindSync_", "linkMax", "<=", 1.05, "TR-5 R2 一处断 = 一整条链：每帧（渲染器同一份 layout）相邻两块板心 ≤ 1.05 节距（车上 / 挂着 / 铺下首尾相接，没有第二截）"),
    ("unwindSync_", "yawMax", "<=", 3.05, "TR-5 R2 履带往旁边弯不动：每帧相邻两块横向夹角 ≤ 3°（TrackUnwind.YAW_MAX；上下折回不算）"),
    ("unwindSync_", "overMax", "<=", 0.02, "TR-5 R2 每帧任意不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含最后几块）"),
    ("unwindSync_", "floatMax", "<=", 0.02, "TR-5 R2 每帧铺下的板贴着支承 ≤ 2 cm（不悬空；挂着的两头都连着）"),
    ("unwindSync_", "tailBad", "<=", 0, "TR-5 R2 自由端只往下垂 / 搭在地上，不横着悬在半空"),
    ("unwindSync_", "crossMax", "<=", 15, "TR-5 R2 不交叉：铺下 / 挂着的两块不相邻板脚印叠在一起时夹角 ≤ 15°（折回叠铺是平行的）"),
    ("unwindRev_", "linkMax", "<=", 1.05, "TR-5 R2 一处断 = 一整条链：每帧（渲染器同一份 layout）相邻两块板心 ≤ 1.05 节距（车上 / 挂着 / 铺下首尾相接，没有第二截）"),
    ("unwindRev_", "yawMax", "<=", 3.05, "TR-5 R2 履带往旁边弯不动：每帧相邻两块横向夹角 ≤ 3°（TrackUnwind.YAW_MAX；上下折回不算）"),
    ("unwindRev_", "overMax", "<=", 0.02, "TR-5 R2 每帧任意不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含最后几块）"),
    ("unwindRev_", "floatMax", "<=", 0.02, "TR-5 R2 每帧铺下的板贴着支承 ≤ 2 cm（不悬空；挂着的两头都连着）"),
    ("unwindRev_", "tailBad", "<=", 0, "TR-5 R2 自由端只往下垂 / 搭在地上，不横着悬在半空"),
    ("unwindRev_", "crossMax", "<=", 15, "TR-5 R2 不交叉：铺下 / 挂着的两块不相邻板脚印叠在一起时夹角 ≤ 15°（折回叠铺是平行的）"),
    ("unwindGround_", "linkMax", "<=", 1.05, "TR-5 R2 一处断 = 一整条链：每帧（渲染器同一份 layout）相邻两块板心 ≤ 1.05 节距（车上 / 挂着 / 铺下首尾相接，没有第二截）"),
    ("unwindGround_", "yawMax", "<=", 3.05, "TR-5 R2 履带往旁边弯不动：每帧相邻两块横向夹角 ≤ 3°（TrackUnwind.YAW_MAX；上下折回不算）"),
    ("unwindGround_", "overMax", "<=", 0.02, "TR-5 R2 每帧任意不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含最后几块）"),
    ("unwindGround_", "floatMax", "<=", 0.02, "TR-5 R2 每帧铺下的板贴着支承 ≤ 2 cm（不悬空；挂着的两头都连着）"),
    ("unwindGround_", "tailBad", "<=", 0, "TR-5 R2 自由端只往下垂 / 搭在地上，不横着悬在半空"),
    ("unwindGround_", "crossMax", "<=", 15, "TR-5 R2 不交叉：铺下 / 挂着的两块不相邻板脚印叠在一起时夹角 ≤ 15°（折回叠铺是平行的）"),
    ("unwindTurn_", "linkMax", "<=", 1.05, "TR-5 R2 一处断 = 一整条链：每帧（渲染器同一份 layout）相邻两块板心 ≤ 1.05 节距（车上 / 挂着 / 铺下首尾相接，没有第二截）"),
    ("unwindTurn_", "yawMax", "<=", 3.05, "TR-5 R2 履带往旁边弯不动：每帧相邻两块横向夹角 ≤ 3°（TrackUnwind.YAW_MAX；上下折回不算）"),
    ("unwindTurn_", "overMax", "<=", 0.02, "TR-5 R2 每帧任意不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含最后几块）"),
    ("unwindTurn_", "floatMax", "<=", 0.02, "TR-5 R2 每帧铺下的板贴着支承 ≤ 2 cm（不悬空；挂着的两头都连着）"),
    ("unwindTurn_", "tailBad", "<=", 0, "TR-5 R2 自由端只往下垂 / 搭在地上，不横着悬在半空"),
    ("unwindTurn_", "crossMax", "<=", 15, "TR-5 R2 不交叉：铺下 / 挂着的两块不相邻板脚印叠在一起时夹角 ≤ 15°（折回叠铺是平行的）"),
    ("unwindPivot_", "linkMax", "<=", 1.05, "TR-5 R2 一处断 = 一整条链：每帧（渲染器同一份 layout）相邻两块板心 ≤ 1.05 节距（车上 / 挂着 / 铺下首尾相接，没有第二截）"),
    ("unwindPivot_", "yawMax", "<=", 3.05, "TR-5 R2 履带往旁边弯不动：每帧相邻两块横向夹角 ≤ 3°（TrackUnwind.YAW_MAX；上下折回不算）"),
    ("unwindPivot_", "overMax", "<=", 0.02, "TR-5 R2 每帧任意不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含最后几块）"),
    ("unwindPivot_", "floatMax", "<=", 0.02, "TR-5 R2 每帧铺下的板贴着支承 ≤ 2 cm（不悬空；挂着的两头都连着）"),
    ("unwindPivot_", "tailBad", "<=", 0, "TR-5 R2 自由端只往下垂 / 搭在地上，不横着悬在半空"),
    ("unwindPivot_", "crossMax", "<=", 15, "TR-5 R2 不交叉：铺下 / 挂着的两块不相邻板脚印叠在一起时夹角 ≤ 15°（折回叠铺是平行的）"),
    ("unwind_", "endLink", "<=", 1.05, "TR-5 R2 甩出的实体是一整条：相邻两块板心 ≤ 1.05 节距"),
    ("unwind_", "endYaw", "<=", 3.05, "TR-5 R2 甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("unwindPit_", "endLink", "<=", 1.05, "TR-5 R2 甩出的实体是一整条：相邻两块板心 ≤ 1.05 节距"),
    ("unwindPit_", "endYaw", "<=", 3.05, "TR-5 R2 甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("unwindSync_", "endLink", "<=", 1.05, "TR-5 R2 甩出的实体是一整条：相邻两块板心 ≤ 1.05 节距"),
    ("unwindSync_", "endYaw", "<=", 3.05, "TR-5 R2 甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("unwindGround_", "endLink", "<=", 1.05, "TR-5 R2 甩出的实体是一整条：相邻两块板心 ≤ 1.05 节距"),
    ("unwindGround_", "endYaw", "<=", 3.05, "TR-5 R2 甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("unwindTurn_", "endLink", "<=", 1.05, "TR-5 R2 甩出的实体是一整条：相邻两块板心 ≤ 1.05 节距"),
    ("unwindTurn_", "endYaw", "<=", 3.05, "TR-5 R2 甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("unwindPivot_", "endLink", "<=", 1.05, "TR-5 R2 甩出的实体是一整条：相邻两块板心 ≤ 1.05 节距"),
    ("unwindPivot_", "endYaw", "<=", 3.05, "TR-5 R2 甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("unwind_", "laneOff", "<=", 0.1, "TR-5 R2 直着开：铺下的板躺在履带走过的路上（离排中线 ≤ 0.1 格）"),
    ("unwindPit_", "laneOff", "<=", 0.1, "TR-5 R2 直着开：铺下的板躺在履带走过的路上（离排中线 ≤ 0.1 格）"),
    ("unwindSync_", "laneOff", "<=", 0.1, "TR-5 R2 直着开：铺下的板躺在履带走过的路上（离排中线 ≤ 0.1 格）"),
    ("unwindGround_", "laneOff", "<=", 0.1, "TR-5 R2 直着开：铺下的板躺在履带走过的路上（离排中线 ≤ 0.1 格）"),
    ("unwindPivot_", "done", ">=", 1, "TR-5 R2 边拖边急转 90° 再直拖：整条落地"),
    ("unwindPivot_", "turned", ">=", 1.5, "TR-5 R2 真转了 ≥ 1.5 rad"),
    ("unwindPivot_", "sink", "<=", 0.01, "TR-5 R2 急转铺的链条不陷地 ≤ 1 cm"),
    ("unwindPivot_", "float", "<=", 0.02, "TR-5 R2 急转铺的链条不悬空 ≤ 2 cm"),
    ("unwindPivot_", "overlap", "<=", 0.02, "TR-5 R2 急转铺的链条不相邻两块不互相插进去 ≤ 2 cm"),
    ("unwindPivot_", "chainPen", "<=", 0.01, "TR-5 R2 急转：光负重轮压链条不穿（≤ 1 cm）"),
    ("chainBack_", "chainPen", "<=", 0.01, "TR-5 甩掉后光负重轮倒车压回自己甩下的链条：不穿（≤ 1 cm）"),
    ("chainBack_", "riseRel", ">=", 0.8, "TR-5 光负重轮压上链条被顶起 ≥ 0.8 个链条高"),
    ("chainCross_", "chainPen", "<=", 0.01, "TR-5 履带压过横在路上的链条：板体外表面不穿进链条（≤ 1 cm）"),
    ("chainCross_", "riseRel", ">=", 0.8, "TR-5 履带压上链条被顶起 ≥ 0.8 个链条高"),
    ("chainCross_", "past", ">=", 1, "TR-5 履带开过链条"),
    ("chainCrossBare_", "chainPen", "<=", 0.01, "TR-5 光负重轮压过横在路上的链条：不穿（≤ 1 cm）"),
    ("chainCrossBare_", "riseRel", ">=", 0.8, "TR-5 光负重轮压上链条被顶起 ≥ 0.8 个链条高"),
    ("chainPiv_", "chainPen", "<=", 0.01, "TR-5 履带压在链条上原地转向：不穿（≤ 1 cm）"),
    ("chainPivBare_", "chainPen", "<=", 0.01, "TR-5 光负重轮压在链条上原地转向：不穿（≤ 1 cm）"),
    ("idlerGone_", "goneWrap", "<=", 0, "TR-6 H2 诱导轮掉了：环带不绕被删掉的轮子（它外上那段弧 ±1 px 没有板；平地 / 过坎 / 上台阶 / 倒车过坎）"),
    ("sprocketGone_", "goneWrap", "<=", 0, "TR-6 H2 主动轮掉了：环带不绕被删掉的轮子（同上）"),
    ("idlerGone_", "moved", ">=", 3.0, "TR-6 H2 诱导轮掉了的场景真开过去了（≥ 3 m；drawPen 量的是开动中的画面）"),
    ("sprocketGone_", "moved", ">=", 3.0, "TR-6 H2 主动轮掉了的场景真拖过去了（≥ 3 m）"),
    ("idlerGone_", "knocked", ">=", 1, "TR-6 H R1 诱导轮耐久打到 0 那一发：轮子被打飞（车上不再有这只轮子）"),
    ("sprocketGone_", "knocked", ">=", 1, "TR-6 H R1 主动轮耐久打到 0 那一发：轮子被打飞"),
    ("idlerGone_", "broke", ">=", 1, "TR-6 H R1 同一发断履带（走 TR-5 断带链条，不再是开 4 m 甩带）"),
    ("sprocketGone_", "broke", ">=", 1, "TR-6 H R1 同一发断履带"),
    ("idlerGone_", "breakOff", "<=", 1.0, "TR-6 H R1 断口在被打飞那只端轮的弧上（离命中点最近处离环带 ≤ 1 px）"),
    ("sprocketGone_", "breakOff", "<=", 1.0, "TR-6 H R1 断口在被打飞那只端轮的弧上"),
    ("idlerGone_", "done", ">=", 1, "TR-6 H R1 断带链条拖着铺完（整条落地）"),
    ("sprocketGone_", "done", ">=", 1, "TR-6 H R1 断带链条拖着铺完（整条落地）"),
    ("groundramp_", "cases", ">=", 36, "TR-6 F R2 台阶辅助斜坡单元：6 种地形 × stepMax 1 / 1.9 × dilate 开关 / 宽度采样都跑到"),
    ("groundramp_", "hubJump", "<=", 0.002, "TR-6 F R2 轮心沿车头挪 1 cm 重采条带：轮下剖面高度变化 ≤ 坡度 × 1 cm + 2 mm（改前 0.144 m：斜坡按随轮走的采样格铺）"),
    ("groundramp_", "worldShift", "<=", 0.002, "TR-6 F R2 地形不动时同一世界点前后两次采的剖面差 ≤ 2 mm（改前 0.14–0.50 m）"),
    ("groundramp_", "below", "<=", 0.002, "TR-6 F R2 剖面不低于真方块顶（棱角不被两采样点连线削掉；改前不膨胀时 0.14 m）"),
    ("groundramp_", "memoDiff", "<=", 0, "TR-6 F R3 WheelColumnMemo（同一方块列一次采样里只扫一次）与不缓存逐值相同（每格交替 / 随机 / 台阶三种方块地形，600 步）"),
    ("groundramp_", "rampErr", "<=", 0.005, "TR-6 F R2 剖面 = 解析台阶辅助（地面与各棱 0.6 斜坡取最高、坡脚圆滑 0.75 m、履带台阶顶加宽 0.25 m）误差 ≤ 5 mm（改前 0.15 m）"),
    ("step1_", "groundShift", "<=", 0.005, "TR-6 F R2 3 m/s 上 1 格台阶：每次重采条带同一处剖面差 ≤ 5 mm（剖面不随采样格跳）"),
    ("step1d_", "groundShift", "<=", 0.005, "TR-6 F R2 停着起步上 1 格台阶：每次重采条带同一处剖面差 ≤ 5 mm"),
    ("climb_", "groundShift", "<=", 0.005, "TR-6 F R2 爬楼梯坡：每次重采条带同一处剖面差 ≤ 5 mm"),
    ("bogieStep_", "groundShift", "<=", 0.005, "TR-6 F R2 F1 过台阶 32 次：每次重采条带同一处剖面差 ≤ 5 mm"),
    ("idlerShot_", "debrisHit", "<=", 0, "TR-6 H R3 演示：3 m/s 开着从外侧车头 30° 打掉的诱导轮飞出去、落地、车开过去全程不穿本车（本排其余格负重轮 / 履带 / 侧裙、安装板以内车体；与车身同一时刻查）"),
    ("idlerGone_", "debrisAirPen", "<=", 0.5, "TR-6 H R3 打掉的诱导轮着地前不穿本车（≤ 0.5 px：打掉后车速变了、轮子顺排漂过去擦边）"),
    ("sprocketGone_", "debrisAirPen", "<=", 0.5, "TR-6 H R3 打掉的主动轮着地前不穿本车（同上）"),
    ("idlerGone_", "debrisHit", "<=", 0, "TR-6 H R5 侧面掉下的诱导轮落到侧裙外、往外倒平，车接着拖过去全程不从它身上穿过（轮子实体不与船碰撞）"),
    ("sprocketGone_", "debrisHit", "<=", 0, "TR-6 H R5 侧面掉下的主动轮同上（倒车过坎 / 下台阶拖过它）"),
    ("platesunit_", "mapErr", "<=", 1e-3, "TR-6 H R1 ③ 命中点 → 板号：打在第 k 块板心算第 k 块（板坐标误差 ≤ 0.001 块；20 组随机减震）"),
    ("platesunit_", "splitErr", "<=", 1e-3, "TR-6 H R1 ③ 离销 0.2 节距以内两块分伤：销上各半、离销 0.1 分 1/4、板心 ±0.25 内全归这块"),
    ("platesunit_", "splashErr", "<=", 1e-3, "TR-6 H R4 波及：板心一发 → 前后相邻各 0.4 倍、再远不动；正打在销上两块先各半再各自波及"),
    ("platesunit_", "splashBad", "<=", 0, "TR-6 H R4 一发够断的（≥ FULL）打在销上不分伤：断最近那块，前后相邻各受 0.4 倍"),
    ("platesunit_", "drawErr", "<=", 0.15, "TR-6 H R1 ③ 渲染器按板相位摆出来的第 k 块就是记耐久的第 k 块（变暗跟着那块走；板坐标差 ≤ 0.15 块）"),
    ("platesunit_", "phaseErr", "<=", 1e-6, "TR-6 H R1 ③ 履带走 N 块后第 k 块正在原来第 k + N 块的位置"),
    ("platesunit_", "wrapJump", "<=", 1e-5, "TR-6 H R1 ③ 相位跨圈不跳"),
    ("platesunit_", "foldBad", "<=", 0, "TR-6 H R1 ③ 老档按格的履带耐久折到当时在那格的板上（其余完好）"),
    ("platesunit_", "foldCell", ">=", 3, "TR-6 H R1 ③ 老档折算有效：一格至少折到 3 块板"),
    ("platesunit_", "repairBad", "<=", 0, "TR-6 H R1 ③ 修一格只修此刻在那格的板；断在那格的那块一起修好（远处的格修不到）"),
    ("platesunit_", "packBad", "<=", 0, "TR-6 H R1 ③ 存盘 / 同步读回逐块同；换块数（格数 / 端轮偏移变了）最差那块不变"),
    ("platesunit_", "syncErr", "<=", 2.0, "TR-6 H R1 ③ 客户端板相位跟服务端：3% 速度差、每 2 s 同步一次、晚 2 tick，差 ≤ 2 块"),
    ("autohits_", "s0", "range", (3.0, 3.0), "TR-6 H R4 机炮穿甲都打在同一块板心上：3 发断（原 H R1 ③ 4 发）"),
    ("autohits_", "pin0", "range", (3.0, 4.0), "TR-6 H R4 同一点、板相位随机（可能打在销上两块分伤，再波及相邻）：3–4 发"),
    ("autohits_", "mv25", "range", (25.0, 35.0), "TR-6 H R4 车 3 m/s、每 0.25 s 一发、散布 0.25 m：25–35 发断（原 67 / 83）"),
    ("autohits_", "skirtR", "range", (1.5, 1.9), "TR-6 H R4 侧裙后（散布 0.25 m 静止）约 × 1.7"),
    ("autohits_", "fast0", "range", (3.0, 3.0), "TR-6 H R4 高速穿甲打同一块板心 3 发（TR-4 机炮 3–5 发；≥ 50 就 2 发）"),
    ("autohits_", "bigOnce", ">=", 1.0, "TR-6 H R4 大口径穿甲一发断命中那块：板相位随机（含打在销上）2000 次全断"),
    ("autohits_", "s25", ">=", 4.0, "TR-6 H R1 ③ 机炮散布 0.25 m：伤分到好几块，要打更多发（报告数）"),
    ("plateBreak_", "firstKept", ">=", 1, "TR-6 H R1 ③ 机炮一发只伤命中点下那块（75），不断"),
    ("plateBreak_", "moved", ">=", 10, "TR-6 H R1 ③ 场景有效：两发之间履带走了 ≥ 10 块"),
    ("plateBreak_", "killed", ">=", 1, "TR-6 H R1 ③ 照那块此刻的位置打第二发：断的就是那块"),
    ("plateBreak_", "breakErr", "<=", 1.0, "TR-6 H R1 ③ 断口在那块此刻的位置（≤ 1 px），走 TR-5 断带链条"),
    ("plateBreak_", "fromFirst", ">=", 8.0, "TR-6 H R1 ③ 断口不在第一发打中的地方（那块跟着履带走开了 ≥ 2 块）"),
    ("plateBreak_", "otherAtFirst", ">=", 1, "TR-6 H R1 ③ 第一发打中的地方现在是别的板"),
    ("plateBreak_", "drawOff", "<=", 1.0, "TR-6 H R1 ③ 渲染器摆出来变暗的那块就在它此刻的位置（≤ 1 px）"),
    ("plateBreak_", "breakPlate", ">=", 1, "TR-5 C R3 断带链条的断口就是打到 0 的那块板（TrackUnwind 相位按板相位起算：环带第 k 块 = 记耐久的第 k 块）"),
    ("plateBreak_", "startOff", "<=", 2.0, "TR-5 C R3 断的那一刻断带链条摆出来的第 j 块 = 渲染器按板相位摆的第 ringPlate(j) 块（沿车身 ≤ 2 px = 半个节距：错一块差 4 px；断了的上段塌到负重轮顶把链往里拉 0.5–1.9 px）"),
    ("plateBreak_", "shadeAt", "<=", 2.0, "TR-5 C R3 打伤的另一块在断带链条上（按它变暗的那块）就在它挨打时的位置（沿车身 ≤ 2 px = 半个节距）"),
    ("unwind_", "jumpMax", "<=", 0.35, "TR-5 C R3 画面任一块一 tick 最多挪 0.35 m（拖 ≤ 1 m/s：车上的板 ≤ 2 × 车走的 + 掉落 4 m/s × 0.05）"),
    ("unwind_", "jumpRel", "<=", 1.3, "TR-5 C R3 按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（目标 1；余量 = 车近乎停着时 D 跨过锚那块的棱、挂着那截按长了一个板厚的路径送链，见 TR-5 卡 R3）"),
    ("unwindPit_", "jumpMax", "<=", 0.35, "TR-5 C R3 画面任一块一 tick 最多挪 0.35 m（拖 ≤ 1 m/s：车上的板 ≤ 2 × 车走的 + 掉落 4 m/s × 0.05）"),
    ("unwindPit_", "jumpRel", "<=", 1.3, "TR-5 C R3 按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（目标 1；余量 = 车近乎停着时 D 跨过锚那块的棱、挂着那截按长了一个板厚的路径送链，见 TR-5 卡 R3）"),
    ("unwindSync_", "jumpMax", "<=", 0.35, "TR-5 C R3 画面任一块一 tick 最多挪 0.35 m（拖 ≤ 1 m/s：车上的板 ≤ 2 × 车走的 + 掉落 4 m/s × 0.05）"),
    ("unwindSync_", "jumpRel", "<=", 1.3, "TR-5 C R3 按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（目标 1；余量 = 车近乎停着时 D 跨过锚那块的棱、挂着那截按长了一个板厚的路径送链，见 TR-5 卡 R3）"),
    ("unwindRev_", "jumpMax", "<=", 0.35, "TR-5 C R3 画面任一块一 tick 最多挪 0.35 m（拖 ≤ 1 m/s：车上的板 ≤ 2 × 车走的 + 掉落 4 m/s × 0.05）"),
    ("unwindRev_", "jumpRel", "<=", 1.3, "TR-5 C R3 按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（目标 1；余量 = 车近乎停着时 D 跨过锚那块的棱、挂着那截按长了一个板厚的路径送链，见 TR-5 卡 R3）"),
    ("unwindGround_", "jumpMax", "<=", 0.35, "TR-5 C R3 画面任一块一 tick 最多挪 0.35 m（拖 ≤ 1 m/s：车上的板 ≤ 2 × 车走的 + 掉落 4 m/s × 0.05）"),
    ("unwindGround_", "jumpRel", "<=", 1.3, "TR-5 C R3 按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（目标 1；余量 = 车近乎停着时 D 跨过锚那块的棱、挂着那截按长了一个板厚的路径送链，见 TR-5 卡 R3）"),
    ("unwindTurn_", "jumpMax", "<=", 0.35, "TR-5 C R3 画面任一块一 tick 最多挪 0.35 m（拖 ≤ 1 m/s：车上的板 ≤ 2 × 车走的 + 掉落 4 m/s × 0.05）"),
    ("unwindTurn_", "jumpRel", "<=", 1.3, "TR-5 C R3 按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（目标 1；余量 = 车近乎停着时 D 跨过锚那块的棱、挂着那截按长了一个板厚的路径送链，见 TR-5 卡 R3）"),
    ("unwindPivot_", "jumpMax", "<=", 0.35, "TR-5 C R3 画面任一块一 tick 最多挪 0.35 m（拖 ≤ 1 m/s：车上的板 ≤ 2 × 车走的 + 掉落 4 m/s × 0.05）"),
    ("unwindPivot_", "jumpRel", "<=", 1.3, "TR-5 C R3 按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（目标 1；余量 = 车近乎停着时 D 跨过锚那块的棱、挂着那截按长了一个板厚的路径送链，见 TR-5 卡 R3）"),
    ("idlerGone_", "linkMax", "<=", 1.05, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，一整条：每帧相邻两块板心 ≤ 1.05 节距"),
    ("idlerGone_", "yawMax", "<=", 3.05, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，每帧相邻两块横向夹角 ≤ 3°"),
    ("idlerGone_", "crossMax", "<=", 15, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，不交叉：叠着的两块夹角 ≤ 15°"),
    ("idlerGone_", "endLink", "<=", 1.05, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，甩出的实体一整条：相邻两块板心 ≤ 1.05 节距"),
    ("idlerGone_", "endYaw", "<=", 3.05, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("idlerGone_", "overMax", "<=", 0.02, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，每帧不相邻两块板体互相插进去 ≤ 2 cm"),
    ("idlerGone_", "floatMax", "<=", 0.02, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，每帧铺下的板贴着支承 ≤ 2 cm"),
    ("idlerGone_", "tailBad", "<=", 0, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，自由端不横着悬在半空"),
    ("idlerGone_", "jumpRel", "<=", 1.3, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)"),
    ("idlerGone_", "jumpMax", "<=", 0.5, "TR-5 C R3 端轮被打飞同一发断：缺轮那头垂下来接着铺，画面任一块一 tick 最多挪 0.5 m（拖 2 m/s：2 × 0.1 + 0.2 + 折回余量）"),
    ("sprocketGone_", "linkMax", "<=", 1.05, "TR-5 C R3 主动轮被打飞同一发断：一整条：每帧相邻两块板心 ≤ 1.05 节距"),
    ("sprocketGone_", "yawMax", "<=", 3.05, "TR-5 C R3 主动轮被打飞同一发断：每帧相邻两块横向夹角 ≤ 3°"),
    ("sprocketGone_", "crossMax", "<=", 15, "TR-5 C R3 主动轮被打飞同一发断：不交叉：叠着的两块夹角 ≤ 15°"),
    ("sprocketGone_", "endLink", "<=", 1.05, "TR-5 C R3 主动轮被打飞同一发断：甩出的实体一整条：相邻两块板心 ≤ 1.05 节距"),
    ("sprocketGone_", "endYaw", "<=", 3.05, "TR-5 C R3 主动轮被打飞同一发断：甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("sprocketGone_", "overMax", "<=", 0.02, "TR-5 C R3 / R4 主动轮被打飞同一发断（平地 / 过坎 / 台阶 / 倒车过坎）：每帧不相邻两块板体互相插进去 ≤ 2 cm"),
    ("sprocketGone_", "floatMax", "<=", 0.02, "TR-5 C R3 / R4 主动轮被打飞同一发断（平地 / 过坎 / 台阶 / 倒车过坎）：每帧铺下的板贴着支承 ≤ 2 cm"),
    ("sprocketGone_", "tailBad", "<=", 0, "TR-5 C R3 / R4 主动轮被打飞同一发断（平地 / 过坎 / 台阶 / 倒车过坎）：自由端不横着悬在半空"),
    ("sprocketGone_", "jumpRel", "<=", 1.3, "TR-5 C R3 / R4 主动轮被打飞同一发断（平地 / 过坎 / 台阶 / 倒车过坎）：按车速：一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)"),
    ("sprocketGone_", "jumpMax", "<=", 0.5, "TR-5 C R3 / R4 主动轮被打飞同一发断（平地 / 过坎 / 台阶 / 倒车过坎）：画面任一块一 tick 最多挪 0.5 m（拖 2 m/s：2 × 0.1 + 0.2 + 折回余量）"),
    ("lateIdlerGone_", "linkMax", "<=", 1.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，一整条：每帧相邻两块板心 ≤ 1.05 节距"),
    ("lateIdlerGone_", "yawMax", "<=", 3.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，每帧相邻两块横向夹角 ≤ 3°"),
    ("lateIdlerGone_", "crossMax", "<=", 15, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，不交叉：叠着的两块夹角 ≤ 15°"),
    ("lateIdlerGone_", "endLink", "<=", 1.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，甩出的实体一整条：相邻两块板心 ≤ 1.05 节距"),
    ("lateIdlerGone_", "endYaw", "<=", 3.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("lateIdlerGone_", "floatMax", "<=", 0.02, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，每帧铺下的板贴着支承 ≤ 2 cm"),
    ("lateIdlerGone_", "tailBad", "<=", 0, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，自由端不横着悬在半空"),
    ("lateIdlerGone_", "jumpMax", "<=", 0.35, "TR-5 C R4 铺着的时候端轮被打掉（拖 1 m/s，同 unwind_）：打掉以后画面任一块一 tick 最多挪 0.35 m"),
    ("lateIdlerGone_", "jumpRel", "<=", 1.3, "TR-5 C R4 铺着的时候端轮被打掉：按车速一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（同 unwind*_）"),
    ("lateIdlerGone_", "overMax", "<=", 0.02, "TR-5 C R4 铺着的时候端轮被打掉：每帧不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含掉下来那截落地铺开）"),
    ("lateIdlerGone_", "chainPen", "<=", 0.01, "TR-5 C R4 铺着的时候端轮被打掉：光负重轮压链条不穿（≤ 1 cm）"),
    ("lateIdlerGone_", "done", ">=", 1, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，拖到整条落地"),
    ("lateIdlerGone_", "goneWrap", "<=", 0, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，环带不绕被打掉的轮子"),
    ("lateIdlerGone_", "gap", "<=", 1.2, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条相邻块板心间距 ≤ 1.2 节距"),
    ("lateIdlerGone_", "sink", "<=", 0.01, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条不陷地 ≤ 1 cm"),
    ("lateIdlerGone_", "float", "<=", 0.02, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条不悬空 ≤ 2 cm"),
    ("lateIdlerGone_", "overlap", "<=", 0.02, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条不相邻两块不互相插进去 ≤ 2 cm"),
    ("lateSprocketGone_", "linkMax", "<=", 1.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，一整条：每帧相邻两块板心 ≤ 1.05 节距"),
    ("lateSprocketGone_", "yawMax", "<=", 3.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，每帧相邻两块横向夹角 ≤ 3°"),
    ("lateSprocketGone_", "crossMax", "<=", 15, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，不交叉：叠着的两块夹角 ≤ 15°"),
    ("lateSprocketGone_", "endLink", "<=", 1.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，甩出的实体一整条：相邻两块板心 ≤ 1.05 节距"),
    ("lateSprocketGone_", "endYaw", "<=", 3.05, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，甩出的实体相邻两块横向夹角 ≤ 3°"),
    ("lateSprocketGone_", "floatMax", "<=", 0.02, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，每帧铺下的板贴着支承 ≤ 2 cm"),
    ("lateSprocketGone_", "tailBad", "<=", 0, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，自由端不横着悬在半空"),
    ("lateSprocketGone_", "jumpMax", "<=", 0.35, "TR-5 C R4 铺着的时候端轮被打掉（拖 1 m/s，同 unwind_）：打掉以后画面任一块一 tick 最多挪 0.35 m"),
    ("lateSprocketGone_", "jumpRel", "<=", 1.3, "TR-5 C R4 铺着的时候端轮被打掉：按车速一块一 tick 挪的 ≤ 1.3 × max(0.15, 2 vd + 0.2)（同 unwind*_）"),
    ("lateSprocketGone_", "overMax", "<=", 0.02, "TR-5 C R4 铺着的时候端轮被打掉：每帧不相邻两块板体互相插进去 ≤ 2 cm（车上 / 挂着 / 铺下，含掉下来那截落地铺开）"),
    ("lateSprocketGone_", "chainPen", "<=", 0.01, "TR-5 C R4 铺着的时候端轮被打掉：光负重轮压链条不穿（≤ 1 cm）"),
    ("lateSprocketGone_", "done", ">=", 1, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，拖到整条落地"),
    ("lateSprocketGone_", "goneWrap", "<=", 0, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，环带不绕被打掉的轮子"),
    ("lateSprocketGone_", "gap", "<=", 1.2, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条相邻块板心间距 ≤ 1.2 节距"),
    ("lateSprocketGone_", "sink", "<=", 0.01, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条不陷地 ≤ 1 cm"),
    ("lateSprocketGone_", "float", "<=", 0.02, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条不悬空 ≤ 2 cm"),
    ("lateSprocketGone_", "overlap", "<=", 0.02, "TR-5 C R3 铺着的时候端轮被打掉：从最外一个还在的轮子外侧接着铺，落地链条不相邻两块不互相插进去 ≤ 2 cm"),
    ("unwind_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("unwindPit_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("unwindSync_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("unwindRev_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("unwindGround_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("unwindTurn_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("unwindPivot_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("idlerGone_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("sprocketGone_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("lateIdlerGone_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
    ("lateSprocketGone_", "cling", "<=", 0, "TR-5 C R4 不粘轮：链头过了还在的端轮顶（上段没链拉着）第 2 tick 起，这一段贴着环带跟着轮子转的块数 = 0（剩下那截从轮上滚落 / 滑落）"),
] + [
    (fam, "frameLump", "<=", 0.02, "TR-5 C R9 画面逐帧连续（用户 10-30「从端轮落下动画帧数低」）：按渲染器时序 60 Hz 逐帧摆整条链，一 tick 里三帧中挪得最多那帧 − 三帧路程 / 3 ≤ 2 cm（原来每帧拿插值的输入现摆：TR5_LIVE=1 量 0.10–1.19 m）")
    for fam in ("unwind_", "unwindPit_", "unwindSync_", "unwindRev_", "unwindGround_", "unwindTurn_", "unwindPivot_", "idlerGone_", "sprocketGone_", "lateIdlerGone_", "lateSprocketGone_")
] + [
    ("airUnwind_", "broke", ">=", 1, "TR-5 C R11 悬空断带场景有效：确实断了"),
    ("airUnwind_", "done", ">=", 1, "TR-5 C R11 悬空断带（用户 10-30「悬空摧毁履带就穿帮」）：整条链从轮上滑落、掉到地上铺完"),
    ("airUnwind_", "settleT", "<=", 3.0, "TR-5 C R11 悬空断带：断后 ≤ 3 s 落到地上落稳（铺完）（C R19：从整条离开车那一刻起量到静下来；C R20：5 格端轮断的放宽作废；下段正中对称断静止 / 慢降免）"),
    ("airUnwind_", "cling", "<=", 0, "TR-5 C R11 悬空断带：没被拉着的不贴轮（同 C R4 cling）"),
    ("airUnwind_", "rigidDrop", "<=", 2, "TR-5 C R11 悬空断带：空中那截自然下垂——不许超过 2 块的刚性直线竖段 + 直角折（相邻 3 块转角、竖直段长）"),
    ("airUnwind_", "float", "<=", 0.02, "TR-5 C R11 悬空断带：落地链条不悬空 ≤ 2 cm"),
    ("airUnwind_", "sink", "<=", 0.01, "TR-5 C R11 悬空断带：落地链条不陷地 ≤ 1 cm"),
    ("airUnwind_", "overlap", "<=", 0.02, "TR-5 C R11 悬空断带：落地链条不相邻两块不互插 ≤ 2 cm"),
    ("airUnwind_", "floatMax", "<=", 0.02, "TR-5 C R11 悬空断带：每帧铺下的板不悬空 ≤ 2 cm"),
    ("airUnwind_", "overMax", "<=", 0.02, "TR-5 C R11 悬空断带：每帧不相邻两块不互插 ≤ 2 cm"),
    ("airUnwind_", "frameLump", "<=", 0.02, "TR-5 C R11 悬空断带：画面逐帧连续（同 C R9 frameLump）"),
    ("airSave_", "resumed", ">=", 1, "TR-5 C R15 ④ 悬空整条落到一半存档 / 区块卸载再读回：读得回、画面不跳（≤ 1 cm）——不从轮上重落一遍"),
    ("airSave_", "done", ">=", 1, "TR-5 C R15 ④ 悬空整条落到一半存档往返：读回后接着落、铺完（不卡在半空）"),
    ("airSave_", "float", "<=", 0.02, "TR-5 C R15 ④ 悬空整条落到一半存档往返：落地链条不悬空 ≤ 2 cm（物理链按撤冻复查，C R16 ①）"),
    ("airDrape_", "done", ">=", 1, "TR-5 C R16 ② 链搭在负重轮 / 端轮上两头着地静着，车一动（2 m/s 平移）搭着的那截醒、滑下来铺完"),
    ("airDrape_", "moveDone", "<=", 3.0, "TR-5 C R16 ② 车动起来后 ≤ 3 s 铺完"),
    ("airDrape_", "float", "<=", 0.02, "TR-5 C R16 ② 车动起来滑下来铺完的链不悬空（撤冻复查）"),
] + [
    (fam, "forcedLay", "<=", 0, "TR-5 C R11 协调定：滑落段的板靠碰着、静下来铺，不在半空硬铺（落了 1.4 s / 悬空整条 2.9 s 还没落定那一下记一次）")
    for fam in ("unwind_", "unwindPit_", "unwindSync_", "unwindRev_", "unwindGround_", "unwindTurn_", "unwindPivot_", "idlerGone_", "sprocketGone_", "lateIdlerGone_", "lateSprocketGone_", "airUnwind_")
] + [
    (fam, "fallRel", "<=", 1.0, "TR-5 C R11 协调定：空中落着的板（PBD 滑落，离开车、还没铺下）一 tick 挪的 ≤ 车走的 + (√(2 g H) + 1.0 m/s) × dt + 1 cm，H = 这一段任一销离开车以来落下得最多的（取代挂着的 0.35 m 封顶；车上 / 挂着 / 铺下的照旧）")
    for fam in ("unwind_", "unwindPit_", "unwindSync_", "unwindRev_", "unwindGround_", "unwindTurn_", "unwindPivot_", "idlerGone_", "sprocketGone_", "lateIdlerGone_", "lateSprocketGone_")
] + [
    ("unwind_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("unwind_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("unwind_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("unwind_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("unwindPit_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("unwindPit_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("unwindPit_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("unwindPit_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("unwindSync_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("unwindSync_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("unwindSync_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("unwindSync_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("unwindRev_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("unwindRev_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("unwindRev_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("unwindRev_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("unwindGround_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("unwindGround_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("unwindGround_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("unwindGround_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("unwindTurn_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("unwindTurn_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("unwindTurn_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("unwindTurn_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("unwindPivot_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("unwindPivot_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("unwindPivot_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("unwindPivot_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("idlerGone_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("idlerGone_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("idlerGone_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("idlerGone_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("sprocketGone_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("sprocketGone_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("sprocketGone_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("sprocketGone_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("lateIdlerGone_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("lateIdlerGone_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("lateIdlerGone_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("lateIdlerGone_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("lateSprocketGone_", "hangPitchMin", ">=", 60, "TR-5 C R5 链头吊在支承边那一截（协调口径 10-30）：每块俯仰 ≥ 60°（真垂着，不许浅角架空）"),
    ("lateSprocketGone_", "hangPitchMax", "<=", 83.08, "TR-5 C R5 链头吊着那截：每块俯仰 ≤ MAX_PITCH（1.45 rad）"),
    ("lateSprocketGone_", "hangLenRel", "<=", 0.999, "TR-5 C R5 链头吊着那截：总长 < 落差（够得着就该躺下）"),
    ("lateSprocketGone_", "hangPen", "<=", 0.02, "TR-5 C R5 链头吊着那截：不与别的板互插 ≤ 2 cm"),
    ("*", "drawPen", "<=", 0.03, "TR-5 画面履带（渲染器同式摆板，外表面 + 0.25 px 抓地齿，宽度左中右 × 板前中后）穿进地形 ≤ 3 cm（改前凸包环带 20–29 cm）"),
    ("*", "wheelPen", "<=", 0.001, "TR-5 画出来的负重轮底不低于履带内表面（环带下段离负重轮心 ≥ 接地圆半径）"),
    ("lostwheel_", "clear", ">=", 0.0, "TR-4 一格负重轮没了：车身不擦地"),
    ("chain_", "pullRest", ">=", 2.0, "TR-5 B 猛拉（256 RPM 起步）时上段下垂 ≥ 静置 2 倍（后驱：主动轮拉下段，上段是松边）"),
    ("chain_", "brakeRest", "<=", 0.5, "TR-5 B 满刹（抱死滑行）时上段下垂 ≤ 静置一半（主动轮往回拽上段：绷直）"),
    ("chain_", "revRest", "<=", 0.5, "TR-5 B 倒车 3 m/s 时上段下垂 ≤ 静置一半（主动轮拉上段：绷直）"),
    ("chain_", "pullMargin", ">=", 1.0, "TR-5 B 验收 3：前进吃力时上段下垂比刹车 / 倒车时都大 ≥ 1 px"),
    ("chain_", "overshoot", ">=", 0.05, "TR-5 B 下垂二阶弹簧阻尼跟随：猛拉时过冲（会晃一下）"),
    ("chainwave_", "wave0", "<=", 1e-9, "TR-5 B 验收 3：车速 0 时上段不抖"),
    ("chainwave_", "wave8", ">=", 0.3, "TR-5 B 验收 3：车速 8 m/s 时上段可见抖动 ≥ 0.3 px"),
    ("chainwave_", "v8", ">=", 7.5, "TR-5 B 抖动场景有效：确实在 8 m/s 左右跑"),
    ("*", "chainWheel", "<=", 0.005, "TR-5 B 验收 3：上段刚体板身不比原环带更进负重轮 / 诱导轮 / 主动轮齿尖（原来离得开的 = 不进；采样 0.2 px）"),
    ("*", "chainClr", ">=", -0.005, "TR-5 B 验收 3：原来离得开轮子的上段板挪完仍不进轮子（不低于负重轮顶）"),
    ("*", "chainFender", "<=", 1e-9, "TR-5 B 验收 3：盖在挡泥板下的上段板（含连接器）不高于挡泥板下 0.1 px（原环带本来更高的不更高）"),
    ("*", "chainGap", ">=", 0.1 - 1e-9, "TR-5 B 验收 3：原来在挡泥板下 0.1 px 以下的上段板挪完离挡泥板 ≥ 0.1 px"),
    ("*", "chainPhase", "<=", 0.5, "TR-5 B 上段按 TrackLoop.links 同一弧长取板（相位口径一致，板心离环带 ≤ 凸弯内挪量）"),
    ("*", "chainPin", "<=", 0.25, "TR-5 B 相邻板接口比原环带多错开 ≤ 0.25 px（刚性板挂在共用销上，上段多出的长度均摊；扫描含 6 倍静载下垂 + 最大抖幅）"),
    ("chainunit_", "restTarget", "range", (0.999, 1.001), "TR-5 B 静置：目标 = 静载松度"),
    ("chainunit_", "pullTarget", ">=", 2.99, "TR-5 B 猛加速 2 m/s²：目标 = 3 倍静载松度（松边）"),
    ("chainunit_", "overshoot", ">=", 0.1, "TR-5 B 二阶跟随：猛加速时下垂过冲 ≥ 10%"),
    ("chainunit_", "uphillTarget", ">=", 2.99, "TR-5 B 匀速上坡（抬头 30°）：主动轮吃力拉下段 → 松"),
    ("chainunit_", "downhillTarget", "<=", 0.01, "TR-5 B 匀速下坡（低头 30°）：主动轮往回拽 → 绷直"),
    ("chainunit_", "revTarget", "<=", 0.2 + 1e-9, "TR-5 B 匀速倒车 3 m/s：绷到 ≤ 0.2 倍静载松度"),
    ("chainunit_", "slideEffort", "<=", -0.9, "TR-5 B 满刹抱死（履带停转、车身还在滑）：整个滑行都按车身减速绷直"),
    ("chainunit_", "amp0", "<=", 1e-12, "TR-5 B 0 m/s 不抖"),
    ("chainunit_", "amp4", "<=", 1e-12, "TR-5 B 4 m/s 起抖（以下不抖）"),
    ("chainunit_", "amp8", "range", (0.55, 0.65), "TR-5 B 8 m/s 抖幅 ≈ 0.6 px（∝ 车速²）"),
    ("chainunit_", "amp12", "<=", 1.2 + 1e-9, "TR-5 B 抖幅封顶 1.2 px"),
    ("chainunit_", "fpsErr", "<=", 0.03, "TR-5 B 帧率无关：同一输入 30 / 144 帧与 60 帧的下垂比差 ≤ 0.03"),
    ("bogieRest_", "diff", "<=", 0.05, "TR-6 F1 平衡肘静置：每组两轮载荷差 ≤ 5%"),
    ("bogieRest_", "pairs", ">=", 1, "TR-6 F1 场景有效：平衡肘确实成组（量到组内两轮）"),
    ("bogieRest_", "restMotion", "<=", 0.05, "TR-6 F1 平衡肘静置不晃：速度 + 角速度 < 0.05（同 settle）"),
    ("bogieRest_", "lateLift", "<=", 0, "TR-6 F1 平衡肘落地 1.5 s 后无履带格离地（同 settle）"),
    ("bogieRest_", "jitter", "<=", 0.005, "TR-6 F1 平衡肘平地停车抖动 RMS ≤ 0.005（同 jitter）"),
    ("bogieStep_", "up", ">=", 1, "TR-6 F1 平衡肘过 1 格台阶：16 次（停着起步 / 3 m/s × 8 个落点）都开上去"),
    ("bogieStep_", "diffIn", "<=", 0.10, "TR-6 F1 过台阶：摆角在限位内（两轮都着地）时组内两轮载荷差 ≤ 10%"),
    ("bogieStep_", "pairs", ">=", 1, "TR-6 F1 场景有效：过台阶时量到摆角在限位内的组"),
    ("bogieStep_", "mateOff", "ratio_le", ("mateOffRef", 1.0), "TR-6 F1 过台阶：组内一轮被顶起（≥ 2 px）时另一轮离地的比例不高于扭杆独立同两格"),
    ("bogieStep_", "windows", ">=", 32, "TR-6 F1 场景有效：32 次（两种样式 × 16）都量到负重轮过台阶段（车头端轮过棱 → 车尾端轮到棱）"),
    ("bogieStep_", "roadG", "ratio_le", ("roadGRef", 1.01), "TR-6 F1 过台阶：负重轮过台阶段（车头端轮后沿过棱之后、车尾端轮前沿到棱之前）峰值 g（16 次平均）不劣于扭杆独立同场景 1% 以内（F1 口径 4：重型冲台阶时同组另一轮压上台阶面多一个支点，与修好 lift / mateOff 同一机理，结构性 +0.7%）"),
    ("bogieStep_", "roadMax", "ratio_le", ("roadMaxRef", 1.0), "TR-6 F1 过台阶：负重轮过台阶段峰值 g（16 次最大）不劣于扭杆独立同场景"),
    ("bogieStep_", "peakG", "ratio_le", ("peakGRef", 1.03), "TR-6 F1 过台阶：全程峰值 g（16 次平均，含端轮撞台阶，两种样式同一个件）≤ 扭杆独立 × 1.03（落点抖动；卡上变更申请 F1 口径）"),
    ("bogieStep_", "lift", "ratio_le", ("liftRef", 1.0), "TR-6 F1 过台阶：离地次数（着地 ≥ 0.1 s 后离地，16 次合计）不劣于扭杆独立同场景"),
    ("bogieBump_", "diffIn", "<=", 0.10, "TR-6 F1 过坎：摆角在限位内时组内两轮载荷差 ≤ 10%"),
    ("bogieBump_", "peakG", "ratio_le", ("peakGRef", 1.0 + 1e-9), "TR-6 F1 8 m/s 过 0.25 m 坎：峰值 g 不劣于扭杆独立同场景（重型峰值在车头格撞坎那一下，两者同一下，差 1e-11 的浮点并列算平）"),
    ("bogieBump_", "lift", "ratio_le", ("liftRef", 1.0), "TR-6 F1 过坎：离地次数不劣于扭杆独立同场景"),
    ("settle_", "lateLift", "<=", 0, "落地 1.5 s 后无履带格离地（不弹跳）"),
    ("lag_rest_", "yRange", "<=", 0.02, "GV-9 服务器卡顿（3 TPS + 卡 1–2 s / 1.7 TPS）静置不弹（原来上下 2.2–2.9 m）"),
    ("lag_rest_", "lift", "<=", 0, "GV-9 服务器卡顿静置无履带格离地"),
    ("lag_drive", "yRange", "<=", 0.05, "GV-9 4 m/s 行驶遇 2 s 卡顿不弹"),
    ("lag_drive", "lift", "<=", 0, "GV-9 行驶遇卡顿无履带格离地"),
    ("lag_drive", "stallGain", "<=", 0.01, "GV-9 卡顿期间不按旧转速继续加速（滑行）"),
    ("lag_drive", "vEnd", ">=", 3.0, "GV-9 卡顿过去后接着按转速开（末速 ≥3 m/s）"),
    ("lag_unplugged", "force", "<=", 1e-9, "断开的履带格（不再刷新、其余照常）0.5 s 后不出力"),
    ("settle_", "sag", "range", (0.25, 0.45), "静态下沉 25%–45% 行程（自动标定）"),
    ("settle_", "restMotion", "<=", 0.05, "静置后速度+角速度 <0.05"),
    ("settle_", "pen", "<=", 0.0, "落地不穿地（车体不碰地）"),
    ("settle_", "hubErr", "<=", 1e-9, "静载负重轮心在方块底上 2 px（与画面同）"),
    ("settle_", "visOff", "<=", 0.5, "静置时画面减震离静载位 ≤0.5 px"),
    ("accel_", "t80", "<=", 10.0, "0→80% 极速 ≤10 s（4 m/s²）"),
    ("accel_", "topRel", "range", (0.97, 1.03), "极速 = 256 RPM 直驱地速 ±3%"),
    ("accel_", "liftoffs", "<=", 0, "加速中无履带格离地"),
    ("accel_", "yaw", "<=", 0.01, "两侧同转速起步不跑偏（偏航 ≤0.01 rad）"),
    ("brake_", "dist", "ratio_le", ("ideal", 1.30), "刹车距离 ≤ 理想(μg)×1.3"),
    ("brake_", "pitch", "<=", 6.0, "刹车点头 ≤6°"),
    ("brake_", "liftoffs", "<=", 0, "刹车无履带格离地"),
    ("brake_", "locked", ">=", 0.9, "TR-2 急刹：满刹时履带抱死（画面停转）≥90% 的接地步"),
    ("brake_", "kinetic", ">=", 1.05, "TR-2 抱死滑行只剩动摩擦（0.85）：刹车距离 ≥ 理想 × 1.05"),
    ("reverse_", "vRel", "range", (0.95, 1.05), "正转速 = 倒车（方向按真实滚动）"),
    ("diffturn_", "turned", ">=", 1.0, "8 m/s 右侧转速减半，6 s 转过 ≥1 rad（转得动）"),
    ("diffturn_", "rightTurn", ">=", 1, "右侧慢 → 往右转"),
    ("diffturn_", "roll", "<=", 8.0, "转弯侧倾 ≤8°"),
    ("diffturn_", "liftoffs", "<=", 0, "转弯无履带格离地（不翻）"),
    ("diffturn_", "latG", "<=", 1.0, "侧向加速度峰值 ≤μg"),
    ("pivot_", "turned", ">=", 3.0, "原地转向 5 s 转过 ≥3 rad"),
    ("pivot_", "rightTurn", ">=", 1, "左进右退 → 原地右转"),
    ("pivot_", "drift", "<=", 0.5, "原地转向中心漂移 ≤0.5 m"),
    ("pivot_", "kinRatio", "range", (0.5, 1.05), "原地转向角速度 = 运动学值的 50%–105%（打滑合理）"),
    ("pivot_", "liftoffs", "<=", 0, "原地转向无履带格离地"),
    ("pivot_", "stopYawRate", "<=", 0.02, "松开 + 刹车 2 s 后停止转动"),
    ("straight_", "yaw", "<=", 0.01, "两侧同转速 10 m/s 跑 6 s 偏航 ≤0.01 rad"),
    ("straight_", "lateral", "<=", 0.05, "直线横移 ≤5 cm"),
    ("bump_", "air", "<=", 0.15, "8 m/s 过 0.25 m 坎腾空 ≤0.15 s"),
    ("bump_", "pen", "<=", 0.05, "过坎车身擦地 ≤5 cm"),
    ("bump_", "peakG", "<=", 5.0, "过坎峰值加速度 ≤5 g"),
    ("bump_", "vEnd", ">=", 6.0, "过坎后仍 ≥6 m/s"),
    ("step1_", "up", ">=", 1, "3 m/s 开上 1 格台阶"),
    ("step1_", "minV", ">=", 1.0, "上台阶最低速度 ≥1 m/s"),
    ("step1_", "upVel", "<=", 3.0, "上台阶竖直速度 ≤3 m/s"),
    ("wallD_", "up", "<=", 0, "TR-2 默认构型（越障 1 格）开不上 1.5 格墙"),
    ("wallD_", "upVel", "<=", 1.5, "顶墙不被弹飞（竖直速度 ≤1.5 m/s）"),
    ("wallM_", "up", ">=", 1, "TR-2 马克菱形（端轮抬高，越障 ≈1.9 格）开上 1.5 格墙"),
    ("wallM_", "upVel", "<=", 3.0, "上墙竖直速度 ≤3 m/s"),
    ("ditchD_", "crossed", "<=", 0, "TR-2 默认构型开进 1.5 格深的宽沟爬不出对面沟壁"),
    ("ditchD_", "upVel", "<=", 3.0, "掉沟 / 顶沟壁不被弹飞（竖直速度 ≤3 m/s）"),
    ("ditchM_", "crossed", ">=", 1, "TR-2 马克菱形从 1.5 格深的宽沟爬出来"),
    ("ditchM_", "upVel", "<=", 3.0, "爬沟竖直速度 ≤3 m/s"),
    ("gap_", "crossed", ">=", 1, "TR-2 4 m/s 跨过 1.5 格宽的深沟"),
    ("gap_", "pitch", "<=", 15.0, "跨沟点头 ≤15°"),
    ("kerb_", "beltPen", "<=", 0.05, "TR-3 过 0.375 m 坎：画面履带穿进坎里 ≤5 cm（改前约 32 cm：一格一个小圆，格界处整块穿进去；重型画面在挡泥板处截住多 1–2 cm）"),
    ("kerb_", "past", ">=", 1, "TR-3 默认加速度开过 0.375 m 坎"),
    ("step1d_", "up", ">=", 1, "TR-3 停在 1 格台阶前、默认加速度 2 m/s² 起步开上去"),
    ("step1d_", "beltPen", "<=", 0.03, "TR-3 上台阶后画面履带不穿地"),
    ("step1d_", "upVel", "<=", 3.0, "TR-3 上台阶竖直速度 ≤3 m/s"),
    ("pit_", "out", ">=", 1, "TR-3 默认加速度从 1 格深的坑经两级台阶爬出（用户截图场景）"),
    ("pit_", "upVel", "<=", 3.0, "TR-3 爬坑竖直速度 ≤3 m/s"),
    ("pit_", "pingPong", "<=", 0, "TR-4 自动档：爬坑两级台阶不来回跳（2.5 s 内降 → 升 → 降 0 次，吃着力降档保持 2 s）"),
    ("step1d_", "pingPong", "<=", 0, "TR-4 自动档：上台阶不来回跳（2.5 s 内降 → 升 → 降 0 次）"),
    ("ramp30_", "top", ">=", 1, "TR-3 默认加速度爬上 30° 光滑坡（5 m 高）"),
    ("ramp30_", "minV", ">=", 1.0, "TR-3 30° 坡上最低速度 ≥1 m/s（目标 3 m/s）"),
    ("hydro_", "riseErr", "<=", 0.02, "TR-3 液气：整车升到最高，车身升高 = 最大升高 ±2 cm"),
    ("hydro_", "motion", "<=", 0.01, "TR-3 液气：升起后静置不抖"),
    ("hydro_", "pitchRatio", "range", (0.6, 1.4), "TR-3 液气：只升前半 → 抬头，角度 = 几何估算 ±40%"),
    ("hydro_", "beltPen", "<=", 0.03, "TR-3 液气：升降中画面履带不穿地"),
    ("climb_", "crest", ">=", 1, "26.6° 楼梯坡爬上坡顶"),
    ("climb_", "minV", ">=", 1.0, "爬坡最低速度 ≥1 m/s"),
    ("hold_", "drift", "<=", 0.05, "驻坡 5 s 溜车 ≤5 cm"),
    ("drop_", "rebound", "<=", 0.30, "跌落 1 m 回弹 ≤0.3 m"),
    ("drop_", "pen", "<=", 0.10, "跌落穿地 ≤10 cm"),
    ("drop_", "peakG", "<=", 10.5, "跌落峰值 ≤10.5 g（全车封顶 10 g）"),
    ("jitter_", "rms", "<=", 0.005, "平地停车抖动 RMS ≤0.005"),
    ("direct_", "v256", "range", (0.999999, 1.000001), "直驱：256 RPM 地速 = 2π × 主动轮半径 / 60 × 256"),
    ("direct_", "zeroFree", ">=", 1, "0 RPM = 不驱动（自由滚动）"),
    ("mount_", "hubLow", "<=", 1e-12, "挂点高 − 静载轮心下沉 = 方块底上 2 px"),
    ("mount_", "sideErr", "<=", 1e-12, "挂点沿外侧偏 anchorSide（履带中线）、前后不偏"),
    ("stress_", "perR", "range", (9.99, 10.01), "应力 = 质量份额 × 加速度 × 主动轮半径 / 500（2.5 t、2 m/s²：每 m 10 SU/RPM；11-02 减半）"),
    ("kind_", "flags", ">=", 1, "履带：不转向、可刹、不收、不按前轴转向、不算起落架 / 轮胎"),
    ("kind_", "latGrip", "range", (0.6, 0.6), "履带侧向抓地系数 0.6"),
    ("pose_", "static", "<=", 1e-12, "静载画面：减震居中"),
    ("pose_", "clampTop", "<=", 1e-12, "压缩到底：夹在画面上限（TR-3 起 = 整个物理行程，履带顶到挡泥板处截住；原 ≤ 0.75 行程会陷进障碍）"),
    ("pose_", "sprocketPitch", "<=", 1e-12, "主动轮节圆半径 = driveRadius（齿数 × 节距 / 2π）"),
    ("pose_", "droop", "<=", 1e-12, "离地：下垂 = 静载压缩"),
    ("others", "unchanged", "<=", 0.0, "其他种类 latGrip = 1、driveRadius = radius（原式不变）"),
    ("dmgrules", "roundWrong", "<=", 0, "TR-4 弹种：穿甲（实心 / 被帽 / 脱壳 / 机炮穿甲 / 本模组舰炮穿甲）算，高爆 / 榴霰 / 机枪 / 防空不算"),
    ("dmgrules", "bigHits", "<=", 1, "TR-4 大炮穿甲一发打断"),
    ("dmgrules", "heatHits", "<=", 1, "TR-4 破甲射流一发打断"),
    ("dmgrules", "heatSkirtHits", ">=", 2, "TR-4 侧裙挡破甲射流：一发打不断"),
    ("dmgrules", "autoHits", "range", (3, 5), "TR-4 机炮穿甲 3–5 发打断"),
    ("dmgrules", "autoFastHits", "range", (3, 5), "TR-4 机炮脱壳穿甲 3–5 发打断"),
    ("dmgrules", "autoSkirtHits", ">=", 5, "TR-4 侧裙挡机炮弹（验收 5 = 侧裙减伤）：H R4 板心 3 发 → 侧裙后 5 发（侧裙比例不变，约 × 1.7；原 4 → 7）"),
    ("dmgrules", "bigSkirtHits", "<=", 1, "TR-4 侧裙不挡大炮穿甲"),
    ("dmgrules", "flags", ">=", 1, "TR-4 交给物理的标志：断 / 甩掉 / 主动轮坏 = 不驱动不刹，甩掉 = 光负重轮，负重轮没了 = 本格不接地"),
    ("create", "visualVsShaft", "<=", 1e-9, "4 朝向 × 左右 × 轻重：画面主动轮角速度 = Create 传动杆角速度"),
    ("create", "beltDirection", "<=", 1e-12, "前进时下段履带板相对车身向后、上段向前，速度 = 地速"),
    ("create", "sameShaftSides", "<=", 1e-12, "同转速时左右两侧目标地速相同（直行）"),
]


STALL_EXEMPT = ("done", "endLink", "endYaw")
# C R13 协调定：PBD 开着（physical = 1）这几条不适用——可交叉不许互插（overMax 管）、板斜搭坎沿 / 坑沿是稳定姿态（仍查 float / drawPen）、
# 架在坑口 / 不顺远壁爬是规则铺法的形状
PHYS_EXEMPT = ("crossMax", "hangPitchMin", "hangLenRel", "pitBridge", "wallFar")
# C R13 协调定：悬空下段正中对称断、静止 / 慢降（drape = 1）挂在车上是物理真实；C R16 ②：链落定后搭在轮上、两头着地、静着的同样免；
# C R21：平躺在停着的车的负重轮顶上（中性平衡）的也算"搭在停着的车上"
DRAPE_EXEMPT = ("done", "settleT")
# C R21 协调定：物理链还活着（搭在车上、在轮上滑 / 荡，没冻住也没铺）不做撤冻复查；冻住 / 铺下的撤冻复查门 = 一块板厚（冻住后 1 s 挪不到一块
# 板厚 = 画面上与静止分不出；原 2 cm 是从旧"离支承"门照抄的）
LIVE_EXEMPT = ("float", "floatMax")
RELEASE_TOL = 0.11


def check(metrics):
    fails, rows = [], []
    for prefix, key, op, thr, label in GATES:
        scen = sorted(s for s in metrics if (key in metrics[s] if prefix == "*" else
                                             s == prefix or (prefix.endswith("_") and s.startswith(prefix))))
        if not scen:
            fails.append(f"missing {prefix}{key}")
            continue
        for s in scen:
            m = metrics[s]
            # C R8（协调定 10-30）：链没铺完之前车停住（残车拖不动）的那次运行，done / endLink / endYaw 不适用（只记数据）；每帧门照查
            if key in STALL_EXEMPT and m.get("stalled", 0) >= 1:
                shown = f"n/a (stalled; {m[key]:.4g})" if key in m else "n/a (stalled)"
                rows.append((True, s, key, shown, label))
                continue
            if key in PHYS_EXEMPT and m.get("physical", 0) >= 1:
                shown = f"n/a (physical chain; {m[key]:.4g})" if key in m else "n/a (physical chain)"
                rows.append((True, s, key, shown, label))
                continue
            if key in LIVE_EXEMPT and m.get("live", 0) >= 1:
                shown = f"n/a (live chain; {m[key]:.4g})" if key in m else "n/a (live chain)"
                rows.append((True, s, key, shown, label))
                continue
            if key in DRAPE_EXEMPT and m.get("drape", 0) >= 1:
                shown = f"n/a (drape on wheels; {m[key]:.4g})" if key in m else "n/a (drape on wheels)"
                rows.append((True, s, key, shown, label))
                continue
            if key not in m:
                fails.append(f"missing {s}.{key}")
                continue
            v = m[key]
            th = thr
            if key in LIVE_EXEMPT and m.get("freeChain", 0) >= 1:
                th = RELEASE_TOL
            if op == "<=":
                ok, shown = v <= th, f"{v:.4g} ≤ {th}"
            elif op == ">=":
                ok, shown = v >= th, f"{v:.4g} ≥ {th}"
            elif op == "range":
                ok, shown = th[0] <= v <= th[1], f"{v:.4g} ∈ [{th[0]}, {th[1]}]"
            else:
                ref = m[th[0]] * th[1]
                ok, shown = v <= ref, f"{v:.4g} ≤ {ref:.4g}"
            rows.append((ok, s, key, shown, label))
            if not ok:
                fails.append(f"{s}.{key}: {shown} ({label})")
    return rows, fails


def static_checks(repo):
    """接线不变量：只在内侧面接轴、转轴垂直车头、沿排传动比 1、红石映射、挂点 / 驱动走 CarTireMount、求解器履带驱动、注册与资源齐全。"""
    src = repo / "src/main/java/com/yourname/radaraddon"
    res = repo / "src/main/resources"
    wheel = src / "vehicle/wheel"
    blk = (wheel / "TrackBlock.java").read_text(encoding="utf-8")
    be = (wheel / "TrackBlockEntity.java").read_text(encoding="utf-8")
    base = (wheel / "WheelBlockEntityBase.java").read_text(encoding="utf-8")
    solver = (wheel / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    rend = (src / "client/TrackRenderer.java").read_text(encoding="utf-8")
    mod = (src / "RadarAddonMod.java").read_text(encoding="utf-8")
    client = (src / "client/screen/ClientSetup.java").read_text(encoding="utf-8")
    chainc = (src / "client/TrackChainClient.java").read_text(encoding="utf-8")
    ids = ("track_light", "track_heavy")
    checks = [
        ("shaft only on the inner face", "return face == CarTireBlock.inboard(state);" in blk),
        ("rotation axis perpendicular to the heading", "state.getValue(FACING).getClockWise().getAxis()" in blk),
        ("block: FACING + side + front/back, Create kinetic block", "HorizontalDirectionalBlock.FACING" in blk and "CarTireBlock.SIDE" in blk
            and 'BooleanProperty.create("front")' in blk and 'BooleanProperty.create("back")' in blk and "extends KineticBlock" in blk),
        ("row neighbours: same block, heading, side, one step along the heading",
         "a.getBlock() != b.getBlock()" in blk and "b.getValue(CarTireBlock.SIDE) != a.getValue(CarTireBlock.SIDE)" in blk
         and "BlockPos.ZERO.relative(f)" in blk and "BlockPos.ZERO.relative(f.getOpposite())" in blk),
        ("front/back kept by updateShape", "public BlockState updateShape" in blk and "setValue(FRONT, rowNeighbours" in blk
            and "setValue(BACK, rowNeighbours" in blk),
        ("mirror swaps side", "CarTireBlock.SIDE).opposite()" in blk.split("public BlockState mirror", 1)[1]),
        ("Create: row propagation adds front/back + ratio 1", "public List<BlockPos> addPropagationLocations" in be
            and "!list.contains(front)) list.add(front)" in be and "!list.contains(back)) list.add(back)" in be
            and "if (TrackBlock.rowNeighbours(stateFrom, stateTo, diff)) return 1.0f;" in be and "isCustomConnection" in be),
        ("BE anchors / drive sign via CarTireMount", "CarTireMount.anchor(" in be and "CarTireMount.driveSign(" in be),
        # TR-6 E：顶面让给液气（顶面红石 = 本格升高），刹车只读内侧面
        ("BE redstone: inner face brakes (top face = hydro lift), never steers / retracts",
         "TrackHydro.brake(signal(Direction.UP), signal(CarTireBlock.inboard(getBlockState())))" in be and "bus.post(key, gameTime, 0, brake, 0, 0)" in be),
        # 11-10 车轮应力再减半：方块实体改调按种类的 WheelTuning.stressImpact(kind, …)，里面用 kind.driveRadius、只给车轮 × 0.5
        ("stress uses the drive (sprocket) radius", "WheelTuning.stressImpact(kind(), share, accel)" in base
            and "kind.driveRadius" in (wheel / "WheelTuning.java").read_text(encoding="utf-8")),
        ("solver: tracks drive by traction, net force capped by accel", "s.kind().isTrack()" in solver and "trackDrive(" in solver
            and "Math.copySign(cap, sum)" in solver),
        ("solver: lateral friction ellipse only when latGrip != 1", "latGrip == 1.0 || !(grip > 0) ? Math.hypot(lon, lat)" in solver),
        ("renderer: scaled Create SHAFT_HALF toward the inner face", "AllPartialModels.SHAFT_HALF" in rend and "TrackPose.shaftScale" in rend
            and "renderRotatingBuffer" in rend),
        ("renderer drives wheels from TrackPose, the leader draws the whole loop", all(b in rend for b in (
            '"road"', '"idler"', '"sprocket"', '"link"', "TrackPose.of(", "be.rightSide(), front, back, be.endDy(), be.endDz()",
            "TrackLoop.of(", "TrackLoop.linkCount(", "public void renderRecursively", "be.isLeader()"))),
        ("row phase from the row's back cell", "TrackBlock.BACK" in be and "renderSpin(partial) * lead.kind().radius" in be),
        ("solver: tracks lock and slide on a full brake, belt speed for the visuals", "WheelTuning.TRACK_KINETIC" in solver
            and "roll[i] = 0.0;" in solver and "roll[i] = cmd.driveSpeed();" in solver),
        ("registry: 2 blocks + 2 items + BE track", all(mod.count(f'"{i}"') == 2 for i in ids) and mod.count('"track"') == 1),
        ("client renderer registered", "TrackRenderer::new" in client),
        ("TR-5 B renderer: upper-run slack right after links(), intact row only",
         "TrackPlateCache.layout(plates,loop,dist,count,linkY,linkZ,linkRot,il);" in rend
         and "loop.links(dist,n,y,z,a,il);" in (src / "client/TrackPlateCache.java").read_text(encoding="utf-8")
         and "if (breakCell < 0 && !idlerDead) TrackChainClient.apply(be, loop, usLoop, dist, count, linkY, linkZ, linkRot, partial);" in rend
         and rend.index("TrackChainClient.apply(") > rend.index("TrackPlateCache.layout(plates,loop,dist,count,linkY,linkZ,linkRot,il);")
         and rend.index("TrackChainClient.apply(") < rend.index("linkY[k] -= restY;")),
        ("TR-5 B client glue: live level only, per-leader weak state, no packets / NBT",
         "isLiveMinecraftLevel(level)" in chainc and "WeakHashMap" in chainc and "Network" not in chainc and "CompoundTag" not in chainc
         and "chain.step(" in chainc and "chain.apply(" in chainc),
        ("pure classes import no MC/VS/Create", all("import net.minecraft" not in (wheel / f"{n}.java").read_text(encoding="utf-8")
                                                    and "org.valkyrienskies" not in (wheel / f"{n}.java").read_text(encoding="utf-8")
                                                    and "simibubi" not in (wheel / f"{n}.java").read_text(encoding="utf-8") for n in PURE)),
        ("resources: blockstate / item model / loot / geo / 8 static models + bare per size", all(
            (res / f"assets/radaraddon/blockstates/{i}.json").is_file() and (res / f"assets/radaraddon/models/item/{i}.json").is_file()
            and (res / f"data/radaraddon/loot_tables/blocks/{i}.json").is_file() and (res / f"assets/radaraddon/geo/{i}.geo.json").is_file()
            and all((res / f"assets/radaraddon/models/block/{i}_{v}{m}.json").is_file() for v in ("mid", "front", "rear", "single") for m in ("", "_m"))
            and (res / f"assets/radaraddon/models/block/{i}_bare.json").is_file()
            for i in ids)),
        ("shared texture + animation", (res / "assets/radaraddon/textures/block/track.png").is_file()
            and (res / "assets/radaraddon/animations/track.animation.json").is_file()),
        ("lang en/zh", all(all(f'"block.radaraddon.{i}"' in (res / f"assets/radaraddon/lang/{l}.json").read_text(encoding="utf-8") for i in ids)
                           and '"radaraddon.track.goggle.faces"' in (res / f"assets/radaraddon/lang/{l}.json").read_text(encoding="utf-8")
                           for l in ("en_us", "zh_cn"))),
    ]
    return [(ok, "static", name) for name, ok in checks]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk")
    parser.add_argument("--verbose", action="store_true")
    parser.add_argument("--dump", help="把回放写到这个 JSON（art/track/preview/replays.json）")
    parser.add_argument("--tr5", action="store_true", help="只跑 TR-5 断带链条场景（开发用；缺的门不算失败）")
    parser.add_argument("--jobs", type=int, default=min(4, os.cpu_count() or 1), help="开火时机扫描分几个 JVM 并行（默认 CPU 数，最多 4）")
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
    files = [root / f"{n}.java" for n in PURE]
    with tempfile.TemporaryDirectory(prefix="radar-track-sim-") as folder:
        harness = Path(folder) / "TrackSimProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        cmd = [java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackSimProbe"] + (["dump"] if args.dump else ["tr5"] if args.tr5 else [])
        # C R7：开火时机扫描分给 --jobs 个 JVM 并行（第 0 个跑全部其余场景 + 它那份扫描；其余只跑扫描，TrackSimProbe.shard）
        jobs = max(1, args.jobs)
        procs = []
        for k in range(jobs):
            fo = open(Path(folder) / f"out{k}.txt", "w", encoding="utf-8")
            fe = open(Path(folder) / f"err{k}.txt", "w", encoding="utf-8")
            procs.append((subprocess.Popen(cmd + ["shard", str(k), str(jobs)], stdout=fo, stderr=fe, text=True, encoding="utf-8"), fo, fe, k))
        outs = []
        for proc, fo, fe, k in procs:
            proc.wait()
            fo.close()
            fe.close()
            text = (Path(folder) / f"out{k}.txt").read_text(encoding="utf-8")
            if proc.returncode != 0:
                print(text[-4000:])
                print((Path(folder) / f"err{k}.txt").read_text(encoding="utf-8")[-4000:])
                print(f"FAILED: harness shard {k} exited {proc.returncode}")
                sys.exit(1)
            outs.append(text)
        # 每个 JVM 都得跑完（任一个没打 DONE = 没跑完）
        out = "\n".join(o if "DONE" in o else o + "\nUNFINISHED" for o in outs)
        if not all("DONE" in o for o in outs):
            out = out.replace("DONE", "")
        compiled = Path(folder) / "com/yourname/radaraddon/vehicle/wheel"
        nested = [c.name for c in compiled.glob("*$*.class") if not c.name.startswith("TrackSimProbe")]
    metrics, replays = {}, {}
    for line in out.splitlines():
        parts = line.split()
        if len(parts) == 4 and parts[0] == "M":
            metrics.setdefault(parts[1], {})[parts[2]] = float(parts[3])
        elif line.startswith("R "):
            name, body = line[2:].split(" ", 1)
            replays[name] = json.loads(body)
        elif (line.startswith("D ") or line.startswith("S ")) and args.verbose:
            print(line)
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        sys.exit(1)
    rows, fails = check(metrics)
    if args.tr5:
        fails = [f for f in fails if not f.startswith("missing")]
    rows.append((not nested, "static", "wiring", "", "生产车轮类无嵌套类（顶层类约束） " + " ".join(nested)))
    if nested:
        fails.append("static: nested classes " + " ".join(nested))
    for ok, scen, name in static_checks(repo):
        rows.append((ok, scen, "wiring", "", name))
        if not ok:
            fails.append(f"static: {name}")
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:24s} {key:12s} {shown:30s} {label}")
    if args.verbose:
        print("--- raw ---")
        for s in sorted(metrics):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(metrics[s].items())))
    if args.dump:
        Path(args.dump).write_text(json.dumps(replays, separators=(",", ":")) + "\n", encoding="utf-8")
        print(f"dumped {len(replays)} replays → {args.dump}")
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} gates)")


if __name__ == "__main__":
    main()
