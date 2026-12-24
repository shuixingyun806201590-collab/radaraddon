#!/usr/bin/env python3
"""GT-1 R3 巨型履带离线物理仿真（无 Minecraft / 无 VS；用户 11-15「这个坡都上不去」）。

编译生产纯类（WheelVehicleSolver / WheelGround / TrackGearbox …，GiantKind / GiantShoe）+ 本文件内的 6 自由度刚体台架（同 test_track_sim）：
- 车 = 两条标准摆法巨型履带（车头诱导轮、5 只负重轮各压一个悬挂、车尾主动轮；部件质量同 VS 方块质量）+ 车体甲板，左右各一条；
- 每只负重轮一个物理车轮：挂点 / 接地外形 / 越障高度同 GiantRoadBlockEntity（GiantShoe，同一份代码），地形条带同游戏（WheelGround.sample，
  两侧各采 1.9 m）；
- 车体方块碰地（游戏里是 VS 整格方块碰撞）：每个"进 VS 碰撞"的格的底面四角是罚函数点，碰到台阶竖直面水平推开（同 test_track_sim 的方块车体）。
  "改后" = 按 GiantKind.noShipCollision 去掉负重轮格 / 端轮最下一排；"改前" = 所有巨型格都碰（复现用户的卡住）。
场景：静置离地间隙、负重轮打坏（硬底 vs 不接地对照）静置 / 上台阶 / 梯田坡、平地起步到 8 m/s、1 格台阶（停着起步 / 8 m/s 冲）、2 格台阶、倒车上 1 格台阶、下 1 格坎、半格台阶连上 4 级、
梯田坡（每 2 m 升 1 格 / 每 1.5 m 升 1 格，6 级；每 2 m 降 1 格下坡）。
门：改后全部上去 / 到速、甲板不碰地；改前在 1 格台阶和梯田坡上卡住（证明仿真复现了游戏里的问题）。

用法：python tools/ai/test_track_giant_sim.py [--jdk <JDK 目录>] [--verbose]
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_track_sim  # noqa: E402  纯类清单同一份

PURE = list(test_track_sim.PURE) + ["GiantKind", "GiantShoe", "GroundDriveOverride"]

SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class GiantSimProbe {
 interface Terrain { double h(double x, double z); }
 static final double DT = 1.0 / 60.0, BY = 64.0, GROUND = 63.0;
 static final int ROADS = 5, GAP = 4, W = 2 * GiantKind.WIDTH + GAP;
 static final WheelKind K = WheelKind.TRACK_GIANT;
 /** 一条履带的摆法（同 GiantLayout 数组：along 车头 = 0 往车尾增、y = 部件底比负重轮底高几格）：诱导轮、负重轮 × 5、主动轮、悬挂 × 5。 */
 static final GiantKind[] KINDS = new GiantKind[2 + 2 * ROADS];
 static final int[] ALONG = new int[KINDS.length], Y = new int[KINDS.length];
 static final int LEN;
 static {
  int n = 0;
  KINDS[n] = GiantKind.IDLER; ALONG[n] = 0; Y[n++] = 1;
  for (int i = 0; i < ROADS; i++) { KINDS[n] = GiantKind.ROAD; ALONG[n] = 3 + 2 * i; Y[n++] = 0; }
  KINDS[n] = GiantKind.SPROCKET; ALONG[n] = 3 + 2 * ROADS; Y[n++] = 1;
  for (int i = 0; i < ROADS; i++) { KINDS[n] = GiantKind.SUSP; ALONG[n] = 3 + 2 * i; Y[n++] = 2; }
  LEN = 3 + 2 * ROADS + 3;
 }

 final boolean oldCollision;
 final Terrain terrain;
 final double mass, ix, iy, iz;
 final WheelVec comShip;
 WheelVec pos, vel = WheelVec.ZERO, omega = WheelVec.ZERO;
 double qx = 0, qy = 0, qz = 0, qw = 1;
 final WheelVec[] anchors = new WheelVec[2 * ROADS];
 final boolean[] right = new boolean[2 * ROADS];
 final GiantShoe[] shoes = new GiantShoe[2 * ROADS];
 final WheelSpec[] specs = new WheelSpec[2 * ROADS];
 final WheelVec[] hullPts, deckPts;
 final WheelVehicleSolver solver = new WheelVehicleSolver();
 long step = 0;
 double rpm = 0, accel = 6.0, brake = 0;
 double minDeck = 99, minGiantSolid = 99;
 /** 打坏的负重轮与处理方式：1 = 方块底托着（GiantShoe.skid：减震压到静载就硬顶，R3 现行）、2 = 不接地（R1 原式 TRACK_LOST，对照）。 */
 boolean[] deadSet = new boolean[2 * ROADS];
 int deadMode = 0;
 boolean isDead(int i) { return deadSet[i]; }
 void kill(int from, int to) { for (int i = from; i < to; i++) deadSet[i] = true; }
 double minDeadBottom = 99;
 int wallSteps = 0;

 GiantSimProbe(boolean oldCollision, Terrain terrain) {
  this.oldCollision = oldCollision; this.terrain = terrain;
  double m = 0;
  for (GiantKind k : KINDS) m += k.parts() * k.massPerBlock;
  m *= 2;
  double deckMass = W * LEN * 1000.0;   // 车体甲板一层（悬挂顶上）
  mass = m + deckMass;
  double h = 4.0, l = LEN, w = W;
  ix = mass / 12 * (h * h + l * l); iy = mass / 12 * (w * w + l * l); iz = mass / 12 * (w * w + h * h);
  comShip = new WheelVec(W / 2.0, BY + 2.0, LEN / 2.0);
  // 负重轮挂点 = 部件中心（同 GiantRoadBlockEntity.anchorShip：横向 4 格中线、沿履带 2 格中点、根格底 + anchorY）
  int r = 0;
  for (int side = 0; side < 2; side++) {
   double x0 = side == 0 ? 0 : W - GiantKind.WIDTH;
   for (int i = 0; i < KINDS.length; i++) {
    if (KINDS[i] != GiantKind.ROAD) continue;
    anchors[r] = new WheelVec(x0 + GiantKind.WIDTH / 2.0, BY + Y[i] + K.anchorY, ALONG[i] + GiantKind.ROAD.along / 2.0);
    right[r] = side == 1;
    shoes[r] = GiantShoe.of(KINDS, ALONG, Y, new boolean[KINDS.length], i, K);
    r++;
   }
  }
  // VS 碰撞格（改后去掉 noShipCollision 的）底面四角
  Set<String> seen = new HashSet<>();
  List<WheelVec> pts = new ArrayList<>();
  for (int side = 0; side < 2; side++) {
   double x0 = side == 0 ? 0 : W - GiantKind.WIDTH;
   for (int i = 0; i < KINDS.length; i++) {
    GiantKind k = KINDS[i];
    for (int p = 0; p < k.parts(); p++) {
     if (!oldCollision && k.noShipCollision(p)) continue;
     double cx = x0 + k.c(p), cy = BY + Y[i] + k.b(p), cz = ALONG[i] + k.a(p);
     for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++) {
      String key = (cx + dx) + "," + cy + "," + (cz + dz);
      if (seen.add(key)) pts.add(new WheelVec(cx + dx, cy, cz + dz));
     }
    }
   }
  }
  int giantPts = pts.size();
  List<WheelVec> deck = new ArrayList<>();
  for (int x = 0; x <= W; x++) for (int z = 0; z <= LEN; z++) {
   WheelVec v = new WheelVec(x, BY + 3.0, z);
   deck.add(v);
   if (seen.add(x + "," + (BY + 3.0) + "," + z)) pts.add(v);
  }
  hullPts = pts.toArray(new WheelVec[0]);
  deckPts = deck.toArray(new WheelVec[0]);
  // 静载：负重轮底（BY）放在地面 GROUND 上，车头（船坞 z 0）在世界 z 0
  pos = new WheelVec(comShip.x, GROUND + (comShip.y - BY), comShip.z);
  refresh();
 }

 WheelFrame rot() { return WheelFrame.fromQuaternion(qx, qy, qz, qw); }
 /** 世界系逆惯量乘向量。 */
 WheelVec invI(WheelFrame m, WheelVec x) { WheelVec l = m.unapply(x); return m.apply(new WheelVec(l.x / ix, l.y / iy, l.z / iz)); }
 WheelBodyState state() { return new WheelBodyState(pos, comShip, rot(), vel, omega, mass, new double[]{1 / ix, 0, 0, 0, 1 / iy, 0, 0, 0, 1 / iz}); }
 long nanos() { return Math.round(step * DT * 1e9); }
 WheelVec fwdW() { return rot().apply(new WheelVec(0, 0, -1)); }
 double speed() { return vel.dot(fwdW()); }
 /** 目标地速 v（m/s，前进为正）要的转速（同 test_track_sim：车头 −Z、轴 +X）。 */
 double rpmFor(double v) { return -v / K.speedPerRpm; }
 double driveSpeed() { return WheelTuning.driveSpeed(K, rpm * CarTireMount.driveSign(new WheelVec(1, 0, 0), new WheelVec(0, 0, -1))); }
 boolean useDriver;
 double leftRequest, rightRequest;
 WheelCommand cmd(int i) {
  // 同 GiantRoadBlockEntity.trackFlags：打坏 = 不驱动（硬底）；对照 = TRACK_LOST（不接地）
  int f = !isDead(i) ? 0 : deadMode == 1 ? WheelCommand.TRACK_NO_DRIVE : WheelCommand.TRACK_LOST;
  if (useDriver) {
   WheelVec fw = new WheelVec(0,0,-1);
   GroundDriveOverride o = GroundDriveOverride.drive(leftRequest,rightRequest,brake,fw,comShip,step/3);
   return GroundDriveOverride.command(o,step/3,K,anchors[i],fw,0,0,1,0,accel,0,Double.NaN,f);
  }
  return new WheelCommand(brake, 0, 1, driveSpeed(), accel, 0.0, Double.NaN, f);
 }
 WheelHeightProbe probe() { return (x, z, top, bottom) -> { double g = terrain.h(x, z); return g >= bottom ? Math.min(g, Math.ceil(top)) : Double.NaN; }; }

 /** 20 Hz（同游戏 tick）重采地形条带：同 WheelBlockEntityBase.serverWheelTick + GiantRoadBlockEntity（外形 / 采样距离 / 越障高度 / 两侧 1.9 m）。 */
 void refresh() {
  WheelBodyState b = state();
  WheelVec fwd = fwdW();
  for (int i = 0; i < specs.length; i++) {
   WheelVec a = b.toWorld(anchors[i]);
   double along = b.pointVelocity(a).dot(fwd);
   if (isDead(i) && deadMode == 2) { specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), K, null, cmd(i), nanos()); continue; }
   GiantShoe s = isDead(i) && deadMode == 1 ? GiantShoe.skid(K) : shoes[i];
   WheelGround g = WheelGround.sample(probe(), a, fwd, along, s.reach, K.travel, nanos(), along >= 0 ? s.climbFwd : s.climbBack, K.isTrack(), 1.9);
   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), K, s.shoe == null ? g : g.withShoe(s.shoe, s.caps), cmd(i), nanos());
  }
 }

 void tick() {
  if (step % 3 == 0) refresh();
  WheelBodyState b = state();
  for (int i = 0; i < specs.length; i++) specs[i] = specs[i].withCmd(cmd(i));
  WheelStepResult r = solver.step(b, specs, DT, nanos());
  WheelVec contactF = r.force(), t = r.torque();
  // 方块车体（VS 整格碰撞，刚性）：踩在地上 = 同 test_track_sim 的罚函数（3 mm 静压 / 1.5 倍临界阻尼）；顶在台阶竖直面上 = 刚性约束
  // （下面积分完速度后按冲量消掉往墙里的速度，VS 方块碰撞不让方块穿进方块；罚函数每点太软，几百个点分摊后会让方块角插进台阶 0.4 m 照样开过去）
  double kh = mass * WheelTuning.G / (0.003 * hullPts.length), mh = mass / hullPts.length, ch = 1.5 * Math.sqrt(kh * mh);
  List<double[]> walls = new ArrayList<>();
  for (WheelVec hp : hullPts) {
   WheelVec p = b.toWorld(hp);
   double g = terrain.h(p.x, p.z);
   if (p.y < g) {
    double pen = g - p.y, esc = 99; int dir = 0;
    for (int sg = -1; sg <= 1; sg += 2) for (int q = 1; q <= 24; q++) {
     double dz = q / 32.0;
     if (terrain.h(p.x, p.z + sg * dz) <= p.y) { if (dz < esc) { esc = dz; dir = sg; } break; }
    }
    if (esc < pen) {
     walls.add(new double[]{p.x, p.y, p.z, dir, esc});
     wallSteps++;
     continue;
    }
    WheelVec pv = b.pointVelocity(p);
    double fn = Math.max(0, kh * pen - ch * pv.y);
    WheelVec vt = new WheelVec(pv.x, 0, pv.z);
    double vtl = vt.length();
    WheelVec ft = vtl > 1e-6 ? vt.mul(-Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl) : WheelVec.ZERO;
    WheelVec hf = new WheelVec(0, fn, 0).add(ft);
    contactF = contactF.add(hf);
    t = t.add(p.sub(pos).cross(hf));
   }
  }
  // 直线行驶：偏航阻尼（同 test_track_sim yawHold）
  if (!useDriver) t = t.add(new WheelVec(0, -4.0 * iy * omega.y, 0));
  WheelVec total = contactF.add(new WheelVec(0, -mass * WheelTuning.G, 0));
  WheelFrame m = rot();
  WheelVec wb = m.unapply(omega);
  WheelVec lb = new WheelVec(ix * wb.x, iy * wb.y, iz * wb.z);
  WheelVec tb = m.unapply(t).sub(wb.cross(lb));
  omega = omega.add(m.apply(new WheelVec(tb.x / ix, tb.y / iy, tb.z / iz)).mul(DT));
  vel = vel.add(total.mul(DT / mass));
  // 刚性墙：顺序冲量（累计冲量 ≥ 0），把这一点往墙里的法向速度消掉，再按 20 % 穿深 / 步慢慢推出来
  double[] acc = new double[walls.size()];
  for (int it = 0; it < 8; it++) for (int c = 0; c < walls.size(); c++) {
   double[] w = walls.get(c);
   WheelVec n = new WheelVec(0, 0, w[3]), rr = new WheelVec(w[0], w[1], w[2]).sub(pos);
   double vn = vel.add(omega.cross(rr)).dot(n);
   double k = 1 / mass + invI(m, rr.cross(n)).cross(rr).dot(n);
   double j = (0.2 * Math.max(0, w[4] - 0.005) / DT - vn) / k, old = acc[c];
   acc[c] = Math.max(0, old + j);
   j = acc[c] - old;
   vel = vel.add(n.mul(j / mass));
   omega = omega.add(invI(m, rr.cross(n.mul(j))));
  }
  pos = pos.add(vel.mul(DT));
  double ox = omega.x, oy = omega.y, oz = omega.z;
  double nx = qx + 0.5 * DT * (ox * qw + oy * qz - oz * qy);
  double ny = qy + 0.5 * DT * (oy * qw + oz * qx - ox * qz);
  double nz = qz + 0.5 * DT * (oz * qw + ox * qy - oy * qx);
  double nw = qw + 0.5 * DT * (-ox * qx - oy * qy - oz * qz);
  double nl = Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
  qx = nx / nl; qy = ny / nl; qz = nz / nl; qw = nw / nl;
  step++;
  WheelBodyState s2 = state();
  for (WheelVec d : deckPts) { WheelVec p = s2.toWorld(d); minDeck = Math.min(minDeck, p.y - terrain.h(p.x, p.z)); }
  for (WheelVec hp : hullPts) { if (hp.y >= BY + 3.0) continue; WheelVec p = s2.toWorld(hp); minGiantSolid = Math.min(minGiantSolid, p.y - terrain.h(p.x, p.z)); }
  for (int d = 0; d < anchors.length; d++) {   // 打坏的负重轮部件方块底（四角 + 中点）离地
   if (!isDead(d)) continue;
   WheelVec c = anchors[d];
   for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
    WheelVec p = s2.toWorld(new WheelVec(c.x + dx * GiantKind.WIDTH / 2.0, BY, c.z + dz * GiantKind.ROAD.along / 2.0));
    minDeadBottom = Math.min(minDeadBottom, p.y - terrain.h(p.x, p.z));
   }
  }
 }

 /** 侧倾角（度，右侧抬高为正）。 */
 double rollDeg() { WheelVec r = rot().apply(new WheelVec(1, 0, 0)); return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, r.y)))); }
 /** 车尾（船坞 z = LEN）世界 z。 */
 double rearZ() { return state().toWorld(new WheelVec(W / 2.0, BY, LEN)).z; }
 /** 车头（船坞 z = 0）世界 z。 */
 double frontZ() { return state().toWorld(new WheelVec(W / 2.0, BY, 0)).z; }

 static void out(String sc, String key, double v) { System.out.println(sc + " " + key + " " + v); }

 /** 往前开（v 正）/ 倒车（v 负）直到整车过了 zEnd（前进看车尾 < zEnd、倒车看车头 > zEnd）或超时。 */
 static final double zImpact = -3.0;
 static void drive(String sc, boolean old, Terrain t, double v, double zEnd, double seconds, double topY) { drive(sc, old, t, v, zEnd, seconds, topY, -1, 0); }
 /** dead = 打坏左侧第 dead 只（−1 = 不打）。 */
 static void drive(String sc, boolean old, Terrain t, double v, double zEnd, double seconds, double topY, int dead, int deadMode) {
  GiantSimProbe p = new GiantSimProbe(old, t);
  if (dead >= 0) p.kill(dead, dead + 1);
  p.deadMode = deadMode;
  p.rpm = 0;
  for (int i = 0; i < 120; i++) p.tick();   // 先落稳 2 s
  p.minDeck = 99; p.minGiantSolid = 99; p.wallSteps = 0; p.minDeadBottom = 99;
  p.rpm = p.rpmFor(v);
  if (Math.abs(v) > 5) {   // 高速冲：退到 150 m 外的平地上跑到速，到速或车头离棱 8 m 为止
   p.pos = p.pos.add(new WheelVec(0, 0, 150.0));
   for (int i = 0; i < 60 * 60 && p.speed() < 0.95 * v && p.frontZ() > zImpact + 8.0; i++) p.tick();
   p.minDeck = 99; p.minGiantSolid = 99; p.wallSteps = 0;
  }
  boolean done = false, hit = false; double tDone = -1, prog = 0, startF = p.frontZ(), startR = p.rearZ(), vImpact = Double.NaN;
  int n = (int) Math.round(seconds / DT);
  for (int i = 0; i < n; i++) {
   p.tick();
   prog = v > 0 ? Math.max(prog, startR - p.rearZ()) : Math.max(prog, p.frontZ() - startF);
   if (!hit && v > 0 && p.frontZ() <= zImpact) { hit = true; vImpact = p.speed(); }
   if (v > 0 ? p.rearZ() < zEnd : p.frontZ() > zEnd) { done = true; tDone = (i + 1) * DT; break; }
  }
  out(sc, "done", done ? 1 : 0);
  out(sc, "time", tDone);
  out(sc, "progress", prog);
  out(sc, "y", p.state().toWorld(new WheelVec(W / 2.0, BY, LEN / 2.0)).y - topY);
  out(sc, "minDeck", p.minDeck);
  out(sc, "minGiantSolid", p.minGiantSolid);
  out(sc, "wallSteps", p.wallSteps);
  out(sc, "vy", Math.abs(p.vel.y));
  out(sc, "vImpact", vImpact);
  if (dead >= 0) out(sc, "deadBottom", p.minDeadBottom);
  if (dead >= 0) out(sc, "roll", Math.abs(p.rollDeg()));
 }

 public static void main(String[] a) {
  for (int turn : new int[]{-1,1}) {
   GiantSimProbe p = new GiantSimProbe(false,(x,z) -> GROUND);
   p.useDriver = true;
   for (int i=0; i<120; i++) p.tick();
   p.leftRequest = turn*3;
   p.rightRequest = -turn*3;
   for (int i=0; i<180; i++) p.tick();
   out("ai",turn>0?"right":"left",turn*p.fwdW().x);
  }
  {
   GiantSimProbe p = new GiantSimProbe(false,(x,z) -> GROUND+(z < -3 ? 1 : 0));
   p.useDriver = true;
   for (int i=0; i<120; i++) p.tick();
   p.leftRequest=p.rightRequest=6;
   for (int i=0; i<600; i++) p.tick();
   out("ai","advance",-p.frontZ());
   p.brake=1;
   p.leftRequest=p.rightRequest=0;
   for (int i=0; i<120; i++) p.tick();
   out("ai","stop",Math.abs(p.speed()));
  }
  // 静置：负重轮托住整车、VS 碰撞格离地
  for (int o = 0; o < 2; o++) {
   boolean old = o == 1;
   String sc = old ? "old_rest" : "rest";
   GiantSimProbe p = new GiantSimProbe(old, (x, z) -> GROUND);
   for (int i = 0; i < 180; i++) p.tick();
   p.minDeck = 99; p.minGiantSolid = 99;
   for (int i = 0; i < 120; i++) p.tick();
   out(sc, "minGiantSolid", p.minGiantSolid);
   out(sc, "minDeck", p.minDeck);
   out(sc, "vy", Math.abs(p.vel.y));
   out(sc, "mass_t", p.mass / 1000.0);
  }
  // 负重轮打坏：左侧中间一只 / 左侧 5 只全坏，静置（硬底 vs R1 原式不接地）。一只坏了别的轮子照样把刚体车身撑住；整侧坏了那一侧没东西托
  String[] names = {"dead_rest", "deadLost_rest", "deadSide_rest", "deadSideLost_rest"};
  for (int c = 0; c < 4; c++) {
   GiantSimProbe p = new GiantSimProbe(false, (x, z) -> GROUND);
   if (c < 2) p.kill(2, 3); else p.kill(0, ROADS);
   p.deadMode = c % 2 == 0 ? 1 : 2;
   for (int i = 0; i < 300; i++) p.tick();
   p.minDeadBottom = 99; p.minGiantSolid = 99;
   double vyMax = 0;
   for (int i = 0; i < 120; i++) { p.tick(); vyMax = Math.max(vyMax, Math.abs(p.vel.y)); }
   out(names[c], "vyMax", vyMax);
   out(names[c], "deadBottom", p.minDeadBottom);
   out(names[c], "minGiantSolid", p.minGiantSolid);
   out(names[c], "vy", Math.abs(p.vel.y));
   out(names[c], "roll", Math.abs(p.rollDeg()));
  }
  // 平地起步到 8 m/s（巨型顶速，256 RPM）
  for (int o = 0; o < 2; o++) {
   boolean old = o == 1;
   String sc = old ? "old_flat" : "flat";
   GiantSimProbe p = new GiantSimProbe(old, (x, z) -> GROUND);
   for (int i = 0; i < 120; i++) p.tick();
   p.rpm = p.rpmFor(8.0);
   double vmax = 0;
   for (int i = 0; i < 60 * 30; i++) { p.tick(); vmax = Math.max(vmax, p.speed()); }
   out(sc, "vmax", vmax);
  }
  double zs = -3.0;   // 台阶棱在车头前 3 m
  for (int o = 0; o < 2; o++) {
   boolean old = o == 1;
   String pre = old ? "old_" : "";
   drive(pre + "step1", old, (x, z) -> z < zs ? GROUND + 1 : GROUND, 3.0, zs - 1.0, 40, GROUND + 1);
   drive(pre + "step2", old, (x, z) -> z < zs ? GROUND + 2 : GROUND, 3.0, zs - 1.0, 40, GROUND + 2);
   // 倒车上 1 格台阶：台阶在车尾后 3 m（车尾 = 船坞 z LEN = 世界 z LEN）
   double zb = LEN + 3.0;
   drive(pre + "rstep1", old, (x, z) -> z > zb ? GROUND + 1 : GROUND, -3.0, zb + 1.0, 40, GROUND + 1);
   if (!old) {
    // 打坏一只负重轮（硬底）照样上 1 格台阶 / 梯田坡
    drive("dead_step1", false, (x, z) -> z < zs ? GROUND + 1 : GROUND, 3.0, zs - 1.0, 40, GROUND + 1, 2, 1);
    drive("dead_terrace2", false, (x, z) -> { double d = zs - z; if (d < 0) return GROUND; return GROUND + Math.min(6, Math.floor(d / 2.0) + 1); }, 3.0, zs - 13.0, 60, GROUND + 6, 2, 1);
    // 8 m/s 冲 1 格台阶（先在 40 m 外的平地上跑到速）
    drive("step1fast", false, (x, z) -> z < zs ? GROUND + 1 : GROUND, 8.0, zs - 1.0, 40, GROUND + 1);
    // 下 1 格坎：车头前 3 m 地面低 1 格
    drive("down1", false, (x, z) -> z < zs ? GROUND - 1 : GROUND, 3.0, zs - 1.0, 40, GROUND - 1);
    // 下梯田坡：每 2 m 降 1 格，6 级
    drive("terraceDown", false, (x, z) -> { double d = zs - z; if (d < 0) return GROUND; return GROUND - Math.min(6, Math.floor(d / 2.0) + 1); }, 3.0, zs - 13.0, 60, GROUND - 6);
    // 半格台阶（台阶 / 半砖）连上 4 级：每 1 m 升 0.5 m
    drive("slab", false, (x, z) -> { double d = zs - z; if (d < 0) return GROUND; return GROUND + 0.5 * Math.min(4, Math.floor(d) + 1); }, 3.0, zs - 5.0, 40, GROUND + 2);
   }
   // 梯田坡：每 run m 升 1 格，6 级，顶上平台
   for (double run : new double[]{2.0, 1.5}) {
    Terrain ter = (x, z) -> { double d = zs - z; if (d < 0) return GROUND; return GROUND + Math.min(6, Math.floor(d / run) + 1); };
    drive(pre + "terrace" + (run == 2.0 ? "2" : "15"), old, ter, 3.0, zs - 6 * run - 1.0, 60, GROUND + 6);
   }
  }
 }
}
'''

# (场景, 指标, 比较, 阈值, 说明)
GATES = [
    ("ai","right",">=",0.1,"巨履 AI 右转，无辅助偏航力"),
    ("ai","left",">=",0.1,"巨履 AI 左转，无辅助偏航力"),
    ("ai","advance",">=",24,"巨履 AI 起步上 1 格坎，整车通过"),
    ("ai","stop","<=",0.05,"巨履 AI 停车"),
    ("rest", "minGiantSolid", ">=", 0.9, "静置：进 VS 碰撞的巨型格（悬挂 / 端轮上两排）离地 ≥ 0.9 m（负重轮托住，方块不贴地）"),
    ("rest", "vy", "<=", 0.01, "静置：落稳不弹"),
    ("old_rest", "minGiantSolid", "<=", 0.05, "复现：改前负重轮方块底贴地（离地 ≈ 0）"),
    ("dead_rest", "deadBottom", ">=", -0.05, "打坏一只负重轮（硬底）：静置时那一处部件方块底不陷进地"),
    ("dead_rest", "vyMax", "<=", 0.02, "打坏一只负重轮（硬底）：静置不弹"),
    ("deadLost_rest", "deadBottom", ">=", -0.05, "打坏一只负重轮（R1 原式不接地）也不陷：刚体车身由其余轮子撑住（对照，说明一只坏时两种做法一样）"),
    ("deadSide_rest", "deadBottom", ">=", -0.1, "左侧 5 只负重轮全坏（硬底）：方块底托住，不陷进地"),
    ("deadSide_rest", "roll", "<=", 2.0, "左侧 5 只负重轮全坏（硬底）：车身不歪（≤ 2°）"),
    ("deadSide_rest", "vy", "<=", 0.01, "左侧 5 只负重轮全坏（硬底）：静置停得住、不上下弹（纯硬底会 3 Hz 弹 8 cm）"),
    ("deadSide_rest", "vyMax", "<=", 0.02, "左侧 5 只负重轮全坏（硬底）：最后 2 s 竖直速度始终 ≤ 2 cm/s"),
    ("deadSideLost_rest", "deadBottom", "<=", -0.3, "复现：左侧全坏 + 不接地（R1 原式）→ 那一侧沉进地里（R3 起负重轮格不进 VS 碰撞）"),
    ("dead_step1", "done", "==", 1, "打坏一只负重轮照样上 1 格台阶"),
    ("dead_step1", "deadBottom", ">=", -0.1, "打坏一只负重轮上台阶时硬底不陷进台阶"),
    ("dead_terrace2", "done", "==", 1, "打坏一只负重轮照样爬上梯田坡"),
    ("flat", "vmax", ">=", 7.5, "平地起步到 8 m/s 顶速（≥ 7.5）"),
    ("step1", "done", "==", 1, "停着起步上 1 格台阶，整车过去"),
    ("step1", "minDeck", ">=", 0.5, "上 1 格台阶时甲板不碰地"),
    ("step2", "done", "==", 1, "停着起步上 2 格台阶（越障 2.25 格）"),
    ("rstep1", "done", "==", 1, "倒车上 1 格台阶（主动轮那头越障）"),
    ("terrace2", "done", "==", 1, "梯田坡（每 2 m 升 1 格，≈ 26.6°，6 级）爬上顶"),
    ("terrace2", "y", ">=", -0.3, "梯田坡：上顶后车身高度 = 顶平台（不陷）"),
    ("terrace15", "done", "==", 1, "梯田坡（每 1.5 m 升 1 格，≈ 33.7°，6 级）爬上顶"),
    ("step1fast", "vImpact", ">=", 7.0, "8 m/s 冲 1 格台阶：撞棱时速度确实 ≥ 7 m/s（场景有效）"),
    ("step1fast", "done", "==", 1, "8 m/s 冲上 1 格台阶"),
    ("step1fast", "minDeck", ">=", 0.5, "8 m/s 冲 1 格台阶时甲板不碰地"),
    ("down1", "done", "==", 1, "开下 1 格坎"),
    ("down1", "minDeck", ">=", 0.5, "下坎时甲板不碰地"),
    ("terraceDown", "done", "==", 1, "下梯田坡（每 2 m 降 1 格，6 级）到底"),
    ("terraceDown", "y", ">=", -0.3, "下梯田坡：到底后车身高度 = 坡底（不陷）"),
    ("slab", "done", "==", 1, "半格台阶连上 4 级"),
    ("step1", "wallSteps", "==", 0, "改后：上 1 格台阶全程没有方块顶墙（VS 碰撞格够不着台阶）"),
    ("terrace2", "wallSteps", "==", 0, "改后：梯田坡全程没有方块顶墙"),
    ("old_step1", "done", "==", 0, "复现：改前（所有巨型格进 VS 碰撞）1 格台阶卡住"),
    ("old_terrace2", "done", "==", 0, "复现：改前梯田坡卡住（用户 11-15 截图）"),
]


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    # GiantGeom 带 Minecraft 引用：只把 GiantKind / GiantShoe 要的履带板厚 T 抄成桩（值从源码读，同一个数）
    geom = (SRC / "GiantGeom.java").read_text(encoding="utf-8")
    t = re.search(r"static final double T = ([0-9.]+)", geom).group(1)
    with tempfile.TemporaryDirectory(prefix="radar-giant-sim-") as folder:
        stub = Path(folder) / "GiantGeom.java"
        stub.write_text("package com.yourname.radaraddon.vehicle.wheel;\nfinal class GiantGeom {\n static final double T = %s;\n}\n" % t, encoding="utf-8")
        h = Path(folder) / "GiantSimProbe.java"
        h.write_text(SOURCE, encoding="utf-8")
        files = [str(SRC / f"{n}.java") for n in PURE]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", folder, *files, str(stub), str(h)], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stdout + r.stderr)
            print("FAIL compile")
            return 1
        r = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.GiantSimProbe"], capture_output=True, text=True, encoding="utf-8")
        if r.returncode != 0:
            print(r.stdout + r.stderr)
            print("FAIL run")
            return 1
    vals = {}
    for line in r.stdout.splitlines():
        f = line.split()
        if len(f) == 3:
            vals[(f[0], f[1])] = float(f[2])
    if args.verbose:
        for (sc, k), v in sorted(vals.items()):
            print(f"  {sc:14s} {k:14s} {v:.4f}")
    ok_all = True
    for sc, key, op, th, label in GATES:
        v = vals.get((sc, key))
        ok = v is not None and {">=": v >= th, "<=": v <= th, "==": v == th}[op] if v is not None else False
        ok_all &= ok
        print(f"{'PASS' if ok else 'FAIL'} {label}  [{sc}.{key} = {v if v is None else round(v, 4)} {op} {th}]")
    n = sum(1 for g in GATES)
    passed = n - sum(1 for sc, key, op, th, _ in GATES
                     if not (vals.get((sc, key)) is not None and {">=": vals[(sc, key)] >= th, "<=": vals[(sc, key)] <= th, "==": vals[(sc, key)] == th}[op]))
    print(f"track giant sim: {passed}/{n} checks passed")
    return 0 if ok_all else 1


if __name__ == "__main__":
    sys.exit(main())
