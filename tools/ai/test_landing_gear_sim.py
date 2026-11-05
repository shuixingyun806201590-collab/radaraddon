"""VW-1 起落架离线物理仿真（无 Minecraft / 无 VS）。

编译生产代码 `vehicle/wheel/*`（纯 Java）+ 本文件内的 6 自由度飞机台架：
- 物理 60 Hz、地形条带 20 Hz（与游戏同频）；机身/翼尖/机尾用罚函数接地并记"擦地深度"；
- 气动只做最简：升力 ∝ 速度²（着陆时约 0.85 倍机重）、发动机推力、侧风侧力 + 风标力矩、少量角速度气动阻尼；
- 前三点式（前轮 1 + 主轮 2）2 t / 20 t / 120 t 三种机重；后三点式（主轮 2 + 尾轮）另跑一组；
- 场景：不同下沉率着陆（含 4.5 m/s）、滑跑起飞、着陆刹车、侧风偏航着陆、收放中途触地、收起后无地面力、
  地面转向（低速/高速）、Create 驱动滑行；另有收放时序/全船红石汇总单元检查。

Run: python tools/ai/test_landing_gear_sim.py [--jdk <JDK directory>] [--verbose] [--dump <json>]
--dump 把几段代表性回放（机身位姿、每只起落架压缩/转角/轮速/放下程度）写成 JSON，供 art/landing_gear/build.py 生成 3D 演示。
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

public class GearSimProbe {
 interface Terrain { double h(double x, double z); }

 static final double DT = 1.0 / 60.0;
 static final double GROUND = 63.0;
 static boolean FLAT_MAINS = false;
 static int HEAVY = 0;  // 1 = 串列双轮主起落架（苏-34 式），2 = 4 个侧边多轮（C-17 式，两侧各 2 个）
 static boolean BIG = false;  // VW-2 大轮三件套（摇臂式）：前三点 = 大轮前 + 2 大轮主；后三点 = 2 大轮主 + 大轮尾
 static final double BIG_ANCHOR = 3.5 / 16.0;  // 大轮挂点在方块底上 3.5 px（WheelKind.*_BIG anchorY）
 static double EXT = 0;  // 新建飞机的前/主支柱加长（m）
 static double TRACK_HALF = 2.0;  // 主轮半轮距（m）：长支柱重心高，要配宽轮距

 // ---- 机体 ----
 double mass, ix, iy, iz;
 WheelVec pos, vel = WheelVec.ZERO, omega = WheelVec.ZERO;
 double qx = 0, qy = 0, qz = 0, qw = 1;
 WheelVec comShip;
 WheelKind[] kinds;
 WheelVec[] anchors;
 WheelSpec[] specs;
 WheelVec[] hullPts;
 WheelVehicleSolver solver = new WheelVehicleSolver();
 Terrain terrain = (x, z) -> GROUND;
 long step = 0;
 WheelStepResult last;
 GearSequencer[] seq;

 // ---- 控制（红石 / Create）----
 double brake = 0, steerIn = 0;
 boolean retractCmd = false;
 double driveSpeed = Double.NaN, accel = 0;
 boolean seqActive = false; // true = 放下程度由 GearSequencer 按指令推进（含地面防收锁）
 double[] deployedOverride;
 double ext = EXT, extTarget = -1;  // extTarget ≥ 0：按 StrutExtender（游戏同一规则）向它伸缩
 StrutExtender extender;
 double extFor(int i) { return LandingGearPose.extendable(kinds[i]) ? ext : 0.0; }
 // WD-1 每只机轮的损伤标志（WheelCommand.track，null = 全完好）：台架用字面 32（爆胎）/ 4（打飞）置位，不引常量（旧码忽略 32 → 新门红）
 int[] flags;
 WheelCommand cmdFor(int i) {
  return flags == null ? new WheelCommand(brake, steerIn, deployed(i), driveSpeed, accel, extFor(i))
    : new WheelCommand(brake, steerIn, deployed(i), driveSpeed, accel, extFor(i), Double.NaN, flags[i]);
 }
 // WD-1：第 i 只的挂点 / 轮心（世界；放下锁定时轮心 = 挂点沿机身向下伸出 加长 + 行程 − 压缩）、状态都有限
 double anchorY(int i) { return state().toWorld(anchors[i]).y; }
 WheelVec hub(int i) { WheelBodyState b = state(); return b.toWorld(anchors[i]).addScaled(b.rot().apply(new WheelVec(0, -1, 0)), extFor(i) + kinds[i].travel - last.compression()[i]); }
 boolean finite() { return pos.finite() && vel.finite() && omega.finite() && Double.isFinite(qx + qy + qz + qw); }

 // ---- 气动 ----
 double liftAtRef = 0, vRef = 40, thrust = 0, sideForce = 0, weathercock = 0, aeroDamp = 0.6;

 // ---- 指标 ----
 boolean measure = false;
 double maxPen = 0, peakG = 0, maxUpVel = -99, maxRoll = 0, minPitch = 99, maxPitch = -99, maxLatG = 0;
 double touchT = -1, t = 0, gearPeak = 0, nosePeak = 0, maxSink = 0;
 int liftAfterTouch = 0, mainLift = 0;
 boolean[] wasOn;
 double maxStrutX = 0;
 StringBuilder rec;
 int recEvery = 2;

 GearSimProbe(double mass, boolean tricycle, double comShift) {
  this.mass = mass;
  ix = mass / 12 * (2 * 2 + 16 * 16); iy = mass / 12 * (0.4 * 14 * 14 + 16 * 16); iz = mass / 12 * (0.4 * 14 * 14 + 2 * 2);
  comShip = new WheelVec(0.5, 65.0, 0.5 + comShift); // 车头 = −Z
  if (tricycle && BIG) {
   kinds = new WheelKind[]{ WheelKind.NOSE_BIG, WheelKind.MAIN_BIG, WheelKind.MAIN_BIG };
   anchors = new WheelVec[]{ new WheelVec(0.5, 64 + BIG_ANCHOR, 0.5 - 6), new WheelVec(0.5 - TRACK_HALF, 64 + BIG_ANCHOR, 1.5),
     new WheelVec(0.5 + TRACK_HALF, 64 + BIG_ANCHOR, 1.5) };
  } else if (!tricycle && BIG) {
   kinds = new WheelKind[]{ WheelKind.MAIN_BIG, WheelKind.MAIN_BIG, WheelKind.TAIL_BIG };
   anchors = new WheelVec[]{ new WheelVec(-1.5, 64 + BIG_ANCHOR, 0.5 - 1.0), new WheelVec(2.5, 64 + BIG_ANCHOR, 0.5 - 1.0),
     new WheelVec(0.5, 65 + BIG_ANCHOR, 0.5 + 7) };
  } else if (tricycle && HEAVY == 1) {
   kinds = new WheelKind[]{ WheelKind.NOSE_GEAR, WheelKind.TANDEM_GEAR, WheelKind.TANDEM_GEAR };
   anchors = new WheelVec[]{ new WheelVec(0.5, 64.5, 0.5 - 6), new WheelVec(0.5 - TRACK_HALF, 64.5, 1.5), new WheelVec(0.5 + TRACK_HALF, 64.5, 1.5) };
  } else if (tricycle && HEAVY == 2) {
   // 侧边整流罩在机身外（x −2.5 / 3.5），每侧前后两个（各占 3 格长：z 0.5 与 3.5）；挂点在方块下 1/4
   kinds = new WheelKind[]{ WheelKind.NOSE_GEAR, WheelKind.POD_GEAR, WheelKind.POD_GEAR, WheelKind.POD_GEAR, WheelKind.POD_GEAR };
   anchors = new WheelVec[]{ new WheelVec(0.5, 64.5, 0.5 - 6), new WheelVec(-2.5, 64.25, 0.5), new WheelVec(3.5, 64.25, 0.5),
     new WheelVec(-2.5, 64.25, 3.5), new WheelVec(3.5, 64.25, 3.5) };
  } else if (tricycle && FLAT_MAINS) {
   // 半砖平收主轮装在薄翼（下半砖）下：挂点在半砖中心 y 64.25
   kinds = new WheelKind[]{ WheelKind.NOSE_GEAR, WheelKind.FLAT_GEAR, WheelKind.FLAT_GEAR };
   anchors = new WheelVec[]{ new WheelVec(0.5, 64.5, 0.5 - 6), new WheelVec(-1.5, 64.25, 1.5), new WheelVec(2.5, 64.25, 1.5) };
  } else if (tricycle) {
   kinds = new WheelKind[]{ WheelKind.NOSE_GEAR, WheelKind.MAIN_GEAR, WheelKind.MAIN_GEAR };
   anchors = new WheelVec[]{ new WheelVec(0.5, 64.5, 0.5 - 6), new WheelVec(0.5 - TRACK_HALF, 64.5, 1.5), new WheelVec(0.5 + TRACK_HALF, 64.5, 1.5) };
  } else {
   kinds = new WheelKind[]{ WheelKind.MAIN_GEAR, WheelKind.MAIN_GEAR, WheelKind.TAIL_WHEEL };
   anchors = new WheelVec[]{ new WheelVec(-1.5, 64.5, 0.5 - 1.0), new WheelVec(2.5, 64.5, 0.5 - 1.0), new WheelVec(0.5, 65.5, 0.5 + 7) };
  }
  // 机身底（y 64，机尾上翘）、翼尖（±7 m，y 64.5）、机头
  List<WheelVec> pts = new ArrayList<>();
  for (int k = -8; k <= 8; k++) { double z = 0.5 + k; double y = 64.0 + Math.max(0, k - 3) * 0.25; pts.add(new WheelVec(-0.5, y, z)); pts.add(new WheelVec(1.5, y, z)); }
  pts.add(new WheelVec(0.5 - 7, 64.5, 1.0)); pts.add(new WheelVec(0.5 + 7, 64.5, 1.0));
  hullPts = pts.toArray(new WheelVec[0]);
  for (int i = 0; i < anchors.length; i++) anchors[i] = anchors[i].addScaled(new WheelVec(0, 0, -1), kinds[i].anchorFwd);  // 挂点前移（串列）
  specs = new WheelSpec[anchors.length];
  seq = new GearSequencer[anchors.length];
  for (int i = 0; i < seq.length; i++) seq[i] = GearSequencer.deployed(kinds[i].retractable);
  wasOn = new boolean[anchors.length];
  pos = new WheelVec(0, 70, 0);
  refresh();
 }

 /** 把飞机放在"静载姿态"高度上方 h 米（机身水平）。 */
 void placeAbove(double h) {
  double hubStatic = 0;
  WheelKind m = kinds[1];
  hubStatic = m.travel * (1 - m.sag) + m.radius + extFor(1);
  // 主轮挂点世界高度 = 地面 + 轮毂静载伸出 + 半径；质心比挂点高 (comShip.y − anchor.y)
  pos = new WheelVec(0, GROUND + hubStatic + (comShip.y - anchors[1].y) + h, 0);
 }

 WheelFrame rot() { return WheelFrame.fromQuaternion(qx, qy, qz, qw); }
 // VW-4：同游戏里 VsWheelInducer 读 VS 转动惯量，求解器按接地点有效质量算
 WheelBodyState state() { return new WheelBodyState(pos, comShip, rot(), vel, omega, mass, new double[]{1 / ix, 0, 0, 0, 1 / iy, 0, 0, 0, 1 / iz}); }
 long nanos() { return Math.round(step * DT * 1e9); }
 WheelVec fwdW() { return rot().apply(new WheelVec(0, 0, -1)); }
 double speed() { return vel.dot(fwdW()); }
 double yawDeg() { WheelVec f = fwdW(); return Math.toDegrees(Math.atan2(-f.x, -f.z)); }
 double trackDeg() { return Math.toDegrees(Math.atan2(-vel.x, -vel.z)); }

 void setYawDeg(double deg) { double a = Math.toRadians(deg) / 2; qx = 0; qy = Math.sin(a); qz = 0; qw = Math.cos(a); }
 void setPitchDeg(double deg) { double a = Math.toRadians(deg) / 2; qx = Math.sin(a); qy = 0; qz = 0; qw = Math.cos(a); }

 double deployed(int i) {
  if (deployedOverride != null) return deployedOverride[i];
  return seq[i].gear();
 }

 void refresh() {
  WheelBodyState b = state();
  WheelVec fwd = b.rot().apply(new WheelVec(0, 0, -1));
  WheelHeightProbe probe = (x, z, top, bottom) -> { double g = terrain.h(x, z); return g >= bottom ? Math.min(g, Math.ceil(top)) : Double.NaN; };
  for (int i = 0; i < anchors.length; i++) {
   WheelVec a = b.toWorld(anchors[i]);
   WheelGround g = WheelGround.sample(probe, a, fwd, b.pointVelocity(a).dot(fwd), kinds[i].radius, kinds[i].travel + extFor(i), nanos());
   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), kinds[i], g, null, nanos());
  }
 }

 boolean wantDownNow() {
  // 地面防收锁 = 有轮子承重时不收
  boolean wow = last != null && last.contacts() > 0;
  return !seqActive || !retractCmd || wow;
 }

 void controlTick() {
  // 主线程 20 Hz：收放时序；加长段没缩完不折叠
  boolean down = wantDownNow();
  for (int i = 0; i < seq.length; i++) {
   boolean d = extender != null && LandingGearPose.extendable(kinds[i]) ? extender.holdDown(down) : down;
   seq[i].step(3 * DT, d, kinds[i].retractable ? kinds[i].gearSeconds : 0);
  }
 }

 double[] rollPitchDeg() {
  WheelFrame f = rot();
  WheelVec right = f.apply(new WheelVec(1, 0, 0)), fwd = f.apply(new WheelVec(0, 0, -1));
  return new double[]{ Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, right.y)))), Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, fwd.y)))) };
 }

 void tick() {
  if (extTarget >= 0 && extender == null) { extender = new StrutExtender(); extender.set(ext); }
  if (step % 3 == 0) { if (seqActive) controlTick(); refresh(); }
  if (extTarget >= 0) {
   extender.step(DT, extTarget, wantDownNow(), seq[1].gear());
   ext = extender.now();
  }
  for (int i = 0; i < specs.length; i++) {
   WheelSpec s = specs[i];
   specs[i] = new WheelSpec(s.key(), s.anchorShip(), s.forwardShip(), s.kind(), s.ground(),
     cmdFor(i), s.refreshNanos());
  }
  WheelBodyState b = state();
  WheelStepResult r = solver.step(b, specs, DT, nanos());
  last = r;
  WheelVec f = r.force(), tq = r.torque();
  WheelVec gearF = f;
  WheelVec contactF = f;
  double kh = mass * WheelTuning.G / (0.01 * hullPts.length), mh = mass / hullPts.length, ch = 2 * Math.sqrt(kh * mh);
  for (WheelVec hp : hullPts) {
   WheelVec p = b.toWorld(hp);
   double g = terrain.h(p.x, p.z);
   if (p.y < g) {
    double pen = g - p.y;
    if (measure) maxPen = Math.max(maxPen, pen);
    WheelVec pv = b.pointVelocity(p);
    double fn = Math.max(0, kh * pen - ch * pv.y);
    WheelVec vt = new WheelVec(pv.x, 0, pv.z);
    double vtl = vt.length();
    WheelVec ft = vtl > 1e-6 ? vt.mul(-Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl) : WheelVec.ZERO;
    WheelVec hf = new WheelVec(0, fn, 0).add(ft);
    contactF = contactF.add(hf);
    tq = tq.add(p.sub(pos).cross(hf));
   }
  }
  // 气动：升力 ∝ v²（世界竖直）、推力沿机头、侧风侧力 + 风标（机头转向来流）、角速度阻尼
  WheelFrame m = rot();
  WheelVec fwd = m.apply(new WheelVec(0, 0, -1)), right = m.apply(new WheelVec(1, 0, 0));
  double vf = vel.dot(fwd);
  double q = Math.min(1.5, (vf * vf) / (vRef * vRef));
  WheelVec aero = new WheelVec(0, liftAtRef * mass * WheelTuning.G * q, 0).addScaled(fwd, thrust * mass * WheelTuning.G)
    .add(new WheelVec(sideForce * mass * WheelTuning.G, 0, 0));
  double beta = Math.atan2(vel.dot(right), Math.max(5.0, Math.abs(vf)));
  WheelVec yawMoment = new WheelVec(0, -weathercock * mass * beta * q, 0);
  WheelVec damp = omega.mul(-aeroDamp * mass * Math.min(1.0, Math.sqrt(q)));
  tq = tq.add(yawMoment).add(new WheelVec(damp.x * 20, damp.y * 20, damp.z * 7));
  WheelVec total = contactF.add(aero).add(new WheelVec(0, -mass * WheelTuning.G, 0));
  WheelVec wb = m.unapply(omega);
  WheelVec lb = new WheelVec(ix * wb.x, iy * wb.y, iz * wb.z);
  WheelVec tb = m.unapply(tq).sub(wb.cross(lb));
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
  step++;
  t += DT;
  if (measure) {
   if (touchT < 0 && r.contacts() > 0) touchT = t;
   double gearUp = gearF.y / mass / WheelTuning.G;
   gearPeak = Math.max(gearPeak, gearUp);
   peakG = Math.max(peakG, contactF.length() / mass / WheelTuning.G);
   if (touchT >= 0) maxUpVel = Math.max(maxUpVel, vel.y);
   maxSink = Math.max(maxSink, -vel.y);
   double[] rp = rollPitchDeg();
   maxRoll = Math.max(maxRoll, Math.abs(rp[0]));
   minPitch = Math.min(minPitch, rp[1]); maxPitch = Math.max(maxPitch, rp[1]);
   maxLatG = Math.max(maxLatG, Math.abs(gearF.dot(right)) / mass / WheelTuning.G);
   double[] sl = solver.staticLoads();
   for (int i = 0; i < specs.length; i++) {
    boolean on = r.compression()[i] > 0 || r.normalLoad()[i] > 0;
    if (touchT >= 0 && wasOn[i] && !on) { liftAfterTouch++; if (kinds[i] == WheelKind.MAIN_GEAR || kinds[i] == WheelKind.FLAT_GEAR || kinds[i] == WheelKind.MAIN_BIG) mainLift++; }
    wasOn[i] = on;
    maxStrutX = Math.max(maxStrutX, r.compression()[i] / kinds[i].travel);
    if (kinds[i] != WheelKind.MAIN_GEAR && kinds[i] != WheelKind.FLAT_GEAR && kinds[i] != WheelKind.MAIN_BIG && sl.length > i && sl[i] > 0) nosePeak = Math.max(nosePeak, r.normalLoad()[i] / sl[i]);
   }
  } else {
   for (int i = 0; i < specs.length; i++) wasOn[i] = r.compression()[i] > 0;
  }
  if (rec != null && step % recEvery == 0) record();
 }

 void record() {
  WheelStepResult r = last;
  if (rec.length() > 1) rec.append(',');
  rec.append(String.format(Locale.ROOT, "[%.3f,%.4f,%.4f,%.4f,%.5f,%.5f,%.5f,%.5f", t, pos.x, pos.y, pos.z, qx, qy, qz, qw));
  for (int i = 0; i < specs.length; i++) {
   rec.append(String.format(Locale.ROOT, ",%.4f,%.4f,%.3f,%.3f,%.3f", r.compression()[i], r.steerAngle()[i], r.rollSpeed()[i], deployed(i),
     deployedOverride != null ? 0.0 : seq[i].door()));
  }
  rec.append(String.format(Locale.ROOT, ",%.3f,%.3f]", peakGNow(), brake));
 }

 double peakGNow() { return last == null ? 0 : last.force().y / mass / WheelTuning.G; }

 void run(double seconds) { int n = (int) Math.round(seconds / DT); for (int i = 0; i < n; i++) tick(); }

 static void out(String scen, String key, double v) { System.out.println("M " + scen + " " + key + " " + v); }

 void common(String s) {
  out(s, "pen", maxPen); out(s, "peakG", peakG); out(s, "gearG", gearPeak); out(s, "upVel", maxUpVel); out(s, "roll", maxRoll);
  out(s, "pitchMin", minPitch); out(s, "pitchMax", maxPitch); out(s, "lift", liftAfterTouch); out(s, "mainLift", mainLift);
  out(s, "nosePeak", nosePeak); out(s, "strut", maxStrutX); out(s, "latG", maxLatG);
 }

 static String tag(double m) { return ((int) Math.round(m / 1000)) + "t"; }

 static void dump(String name, GearSimProbe p) {
  System.out.println("R " + name + " " + p.rec.toString());
 }

 /** 着陆：下沉率 sink、接地速度 vtd、升力 0.85 W（随 v² 衰减），接地前 0.6 s 开始测。 */
 static GearSimProbe landing(double m, double sink, double vtd, double crabDeg, double side, boolean tricycle, boolean record) {
  GearSimProbe p = new GearSimProbe(m, tricycle, 0);
  p.vRef = vtd; p.liftAtRef = 0.85; p.weathercock = side != 0 ? 3.0 : 0.0; p.sideForce = side;
  // 着陆姿态：前三点抬头 3°（主轮先着地），后三点三点姿态
  if (tricycle) p.setPitchDeg(3.0);
  double h = sink * 0.6 + 0.15;
  p.placeAbove(h);
  if (crabDeg != 0) {
   // 偏航 crab：机头偏离跑道 crabDeg，速度沿跑道（−Z）
   double a = Math.toRadians(crabDeg) / 2, b = Math.toRadians(tricycle ? 3.0 : 0.0) / 2;
   // q = yaw * pitch
   double yq = Math.sin(a), yw = Math.cos(a), pxq = Math.sin(b), pw = Math.cos(b);
   p.qx = yw * pxq; p.qy = yq * pw; p.qz = -yq * pxq; p.qw = yw * pw;
  }
  p.vel = new WheelVec(0, -sink, -vtd);
  p.refresh();
  if (record) p.rec = new StringBuilder("[");
  p.measure = true;
  return p;
 }

 public static void main(String[] args) {
  boolean dumpAll = args.length > 0 && "dump".equals(args[0]);
  double[] masses = {2000, 20000, 120000};
  for (double m : masses) {
   String t = tag(m);
   // A 静置：静载下沉、前轮分载、机身俯仰
   {
    GearSimProbe p = new GearSimProbe(m, true, 0);
    p.placeAbove(0.2); p.refresh(); p.brake = 1;
    p.run(3.0); p.measure = true; double vmax = 0;
    for (int i = 0; i < 120; i++) { p.tick(); vmax = Math.max(vmax, p.vel.length() + p.omega.length()); }
    double[] sl = p.solver.staticLoads();
    out("rest_" + t, "noseShare", sl[0] / (m * WheelTuning.G));
    out("rest_" + t, "sagMain", p.last.compression()[1] / WheelKind.MAIN_GEAR.travel);
    out("rest_" + t, "sagNose", p.last.compression()[0] / WheelKind.NOSE_GEAR.travel);
    out("rest_" + t, "pitch", p.rollPitchDeg()[1]);
    out("rest_" + t, "motion", vmax);
    p.common("rest_" + t);
   }
   // B 着陆：下沉 1.5 / 3.0 / 4.5 m/s，接地 40 m/s
   for (double sink : new double[]{1.5, 3.0, 4.5}) {
    GearSimProbe p = landing(m, sink, 40, 0, 0, true, dumpAll && m == 20000 && sink == 3.0);
    p.run(6.0);
    String s = "land" + (int) Math.round(sink * 10) + "_" + t;
    out(s, "touch", p.touchT);
    out(s, "vEnd", p.speed());
    p.common(s);
    if (p.rec != null) { p.rec.append(']'); dump("landing", p); }
   }
  }
  // C 着陆后刹车：20 t，40 m/s 接地，1 s 后满刹
  {
   GearSimProbe p = landing(20000, 2.0, 40, 0, 0, true, dumpAll);
   p.run(1.0);
   double v0 = p.speed(); WheelVec start = p.pos; double tt = 0;
   p.brake = 1; p.liftAtRef = 0.3; // 放扰流板
   p.minPitch = 99; p.maxPitch = -99; p.nosePeak = 0;
   while (p.speed() > 0.3 && tt < 40) { p.tick(); tt += DT; }
   double dist = p.pos.sub(start).length();
   out("brake", "v0", v0); out("brake", "dist", dist);
   out("brake", "lateral", Math.abs(p.pos.x)); out("brake", "yaw", Math.abs(p.yawDeg()));
   p.run(2.0);
   out("brake", "stopDrift", Math.abs(p.speed()));
   p.common("brake");
   if (p.rec != null) { p.rec.append(']'); dump("brake", p); }
  }
  // D 滑跑起飞：20 t，推力 0.35 g，升力 (v/45)² × W
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.05); p.refresh(); p.run(2.0);
   if (dumpAll) p.rec = new StringBuilder("[");
   p.measure = true; p.touchT = 0; p.thrust = 0.35; p.vRef = 45; p.liftAtRef = 1.0;
   double liftT = -1, liftV = 0, dist0 = p.pos.z; boolean recontact = false; double tt = 0;
   while (tt < 30) {
    p.tick(); tt += DT;
    if (liftT < 0 && p.last.contacts() == 0) { liftT = tt; liftV = p.speed(); }
    if (liftT > 0 && tt > liftT + 0.5 && p.last.contacts() > 0) recontact = true;
    if (liftT > 0 && tt > liftT + 3) break;
   }
   out("takeoff", "liftT", liftT); out("takeoff", "liftV", liftV); out("takeoff", "recontact", recontact ? 1 : 0);
   out("takeoff", "lateral", Math.abs(p.pos.x)); out("takeoff", "yaw", Math.abs(p.yawDeg()));
   p.common("takeoff");
   if (p.rec != null) { p.rec.append(']'); dump("takeoff", p); }
  }
  // E 侧风偏航着陆：20 t，偏航 8°，侧风侧力 0.04 g（风标把机头往来流转），接地后不刹车
  for (double crab : new double[]{8.0, -8.0}) {
   GearSimProbe p = landing(20000, 2.0, 40, crab, crab > 0 ? 0.04 : -0.04, true, dumpAll && crab > 0);
   p.run(8.0);
   String s = crab > 0 ? "xwindR" : "xwindL";
   out(s, "yawEnd", Math.abs(p.yawDeg() - p.trackDeg()));
   out(s, "lateral", Math.abs(p.pos.x));
   out(s, "slipEnd", Math.abs(p.vel.dot(p.rot().apply(new WheelVec(1, 0, 0)))));
   out(s, "gripUse", p.maxLatG / Math.max(1e-6, p.gearPeak));
   out(s, "vEnd", p.speed());
   p.common(s);
   if (p.rec != null) { p.rec.append(']'); dump("crosswind", p); }
  }
  // F 收起后无地面力：机身贴地 0.1 m，放下程度 0 → 起落架合力为零
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.deployedOverride = new double[]{0, 0, 0};
   p.pos = new WheelVec(0, GROUND + 0.1 + (p.comShip.y - 64.0), 0); p.refresh();
   p.tick();
   out("stowed", "force", p.last.force().length() + p.last.torque().length());
   out("stowed", "contacts", p.last.contacts());
   p.deployedOverride = new double[]{0.01, 0.01, 0.01}; p.tick();
   out("stowed", "force01", p.last.force().length());
  }
  // G 收放中途触地：放下 50% 时以 1.5 m/s 下沉触地（40 m/s），起落架继续放下把飞机顶起来，不弹射
  {
   GearSimProbe p = landing(20000, 1.5, 40, 0, 0, true, dumpAll);
   p.seqActive = true; p.retractCmd = false;
   for (int i = 0; i < 3; i++) p.seq[i].set(0.5, 1.0);
   p.run(8.0);
   out("midTouch", "gearEnd", Math.min(p.seq[0].gear(), Math.min(p.seq[1].gear(), p.seq[2].gear())));
   p.common("midTouch");
   if (p.rec != null) { p.rec.append(']'); dump("midtouch", p); }
  }
  // G' 地面防收锁：停在地上给收起指令 3 s，起落架不收
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.05); p.refresh(); p.seqActive = true; p.brake = 1; p.run(2.0);
   p.retractCmd = true; p.measure = true; p.run(3.0);
   out("wow", "gearMin", Math.min(p.seq[0].gear(), p.seq[1].gear()));
   out("wow", "pen", p.maxPen);
  }
  // G'' 离地后收起，收到一半时掉高度（2 m/s 下沉）触地：地面防收锁让起落架自动放下，不穿地、不弹射
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.6); p.vel = new WheelVec(0, 0, -45); p.refresh(); p.seqActive = true; p.retractCmd = true; p.vRef = 45; p.liftAtRef = 1.0;
   int guard = 0;
   while (p.seq[1].gear() > 0.6 && guard++ < 60 * 10) p.tick();
   double mid = p.seq[1].gear();
   p.vel = new WheelVec(p.vel.x, -2.0, p.vel.z); p.liftAtRef = 0.8; p.measure = true;
   p.run(6.0);
   out("resink", "gearMid", mid);
   out("resink", "gearEnd", p.seq[1].gear());
   p.common("resink");
  }
  // H 地面转向：前轮 60°（5 m/s，Create 驱动主轮），高速 25 m/s 满舵收窄
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.05); p.refresh(); p.run(2.0);
   if (dumpAll) p.rec = new StringBuilder("[");
   p.measure = true; p.touchT = 0;
   p.driveSpeed = 5; p.accel = 1.0; p.run(6.0);
   double v5 = p.speed();
   p.steerIn = -1; // 左转
   double y0 = p.yawDeg(), turned = 0, prev = y0;
   for (int i = 0; i < 60 * 8; i++) { p.tick(); double y = p.yawDeg(); double d = y - prev; if (d > 180) d -= 360; if (d < -180) d += 360; turned += d; prev = y; }
   out("taxiTurn", "v", v5); out("taxiTurn", "turned", turned);
   out("taxiTurn", "noseSteer", Math.toDegrees(p.last.steerAngle()[0]));
   p.common("taxiTurn");
   if (p.rec != null) { p.rec.append(']'); dump("taxi", p); }
  }
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.05); p.refresh(); p.run(1.0);
   p.vel = new WheelVec(0, 0, -25); p.run(1.0); p.measure = true; p.touchT = 0;
   p.thrust = 0.02; p.steerIn = 1; p.run(4.0);
   out("fastTurn", "noseSteer", Math.toDegrees(Math.abs(p.last.steerAngle()[0])));
   p.common("fastTurn");
  }
  // I 后三点式：三点着陆（2 m/s）、刹车 0.5、偏航 5°
  {
   GearSimProbe p = landing(20000, 2.0, 30, 0, 0, false, false);
   p.run(4.0);
   p.common("tail_land");
   double pitch0 = p.rollPitchDeg()[1];
   p.brake = 0.5; p.liftAtRef = 0.2; p.minPitch = 99; p.maxPitch = -99;
   p.run(6.0);
   out("tail_brake", "pitchDrop", pitch0 - p.minPitch); out("tail_brake", "vEnd", p.speed());
   out("tail_brake", "mainLift", p.mainLift);
  }
  {
   GearSimProbe p = landing(20000, 2.0, 30, 5.0, 0, false, false);
   p.run(8.0);
   out("tail_xwind", "yawEnd", Math.abs(p.yawDeg() - p.trackDeg()));
   p.common("tail_xwind");
  }
  // K 半砖平收主轮（装在薄翼下）：静置 + 3.0 / 4.5 m/s 下沉着陆 + 收放中途触地
  FLAT_MAINS = true;
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.2); p.refresh(); p.brake = 1;
   p.run(3.0); p.measure = true;
   for (int i = 0; i < 120; i++) p.tick();
   out("flatrest", "sagMain", p.last.compression()[1] / WheelKind.FLAT_GEAR.travel);
   out("flatrest", "pitch", p.rollPitchDeg()[1]);
   p.common("flatrest");
  }
  for (double sink : new double[]{3.0, 4.5}) {
   GearSimProbe p = landing(20000, sink, 40, 0, 0, true, false);
   p.run(6.0);
   p.common("flatland" + (int) Math.round(sink * 10));
  }
  {
   GearSimProbe p = landing(20000, 1.5, 40, 0, 0, true, false);
   p.seqActive = true; p.retractCmd = false;
   for (int i = 0; i < 3; i++) p.seq[i].set(0.5, 1.0);
   p.run(8.0);
   out("flatmid", "gearEnd", Math.min(p.seq[1].gear(), p.seq[2].gear()));
   p.common("flatmid");
  }
  // K' 半砖平收 + 前起落架都加长 2 格：静置、4.5 m/s 着陆；停在地上 0 → 3 格顶起
  EXT = 2.0;
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.2); p.refresh(); p.brake = 1;
   p.run(3.0); p.measure = true;
   for (int i = 0; i < 120; i++) p.tick();
   out("flatextrest", "sagMain", p.last.compression()[1] / WheelKind.FLAT_GEAR.travel);
   out("flatextrest", "bellyClear", p.pos.y - (p.comShip.y - 64.0) - GROUND);
   p.common("flatextrest");
  }
  {
   GearSimProbe p = landing(20000, 4.5, 40, 0, 0, true, false);
   p.run(6.0);
   p.common("flatextland45");
  }
  EXT = 0;
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.05); p.refresh(); p.brake = 1; p.run(3.0);
   double y0 = p.pos.y;
   p.measure = true; p.touchT = 0; p.extTarget = 3.0;
   p.run(8.0);
   out("flatjack", "rise", p.pos.y - y0); out("flatjack", "upMax", p.maxUpVel);
   p.common("flatjack");
  }
  FLAT_MAINS = false;
  // L 支柱加长 2 格（前+主）：静置、3.0/4.5 m/s 着陆、侧风、滑行转弯。重心高了 2 m，主轮距放宽到 8 m（半轮距 ≥ 重心离地高）
  EXT = 2.0; TRACK_HALF = 4.0;
  {
   // 对照：窄轮距（4 m）+ 加长 2 格 → 侧风偏航接地会侧翻抬轮（只记录，不设门槛；说明为什么要宽轮距）
   TRACK_HALF = 2.0;
   GearSimProbe p = landing(20000, 2.0, 40, 8.0, 0.04, true, false);
   p.run(8.0);
   out("info_extnarrow", "roll", p.maxRoll); out("info_extnarrow", "mainLift", p.mainLift);
   TRACK_HALF = 4.0;
  }
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.2); p.refresh(); p.brake = 1;
   p.run(3.0); p.measure = true; double vmax = 0;
   for (int i = 0; i < 120; i++) { p.tick(); vmax = Math.max(vmax, p.vel.length() + p.omega.length()); }
   out("extrest", "sagMain", p.last.compression()[1] / WheelKind.MAIN_GEAR.travel);
   out("extrest", "pitch", p.rollPitchDeg()[1]);
   out("extrest", "motion", vmax);
   out("extrest", "bellyClear", p.pos.y - (p.comShip.y - 64.0) - GROUND);
   p.common("extrest");
  }
  for (double sink : new double[]{3.0, 4.5}) {
   GearSimProbe p = landing(20000, sink, 40, 0, 0, true, false);
   p.run(6.0);
   p.common("extland" + (int) Math.round(sink * 10));
  }
  {
   GearSimProbe p = landing(20000, 2.0, 40, 8.0, 0.04, true, false);
   p.run(8.0);
   out("extxwind", "yawEnd", Math.abs(p.yawDeg() - p.trackDeg()));
   p.common("extxwind");
  }
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.05); p.refresh(); p.run(2.0);
   p.measure = true; p.touchT = 0;
   p.driveSpeed = 5; p.accel = 1.0; p.run(6.0);
   p.steerIn = -1; p.run(8.0);
   p.common("exttaxi");
  }
  // L' 停在地上把支柱 0 → 3 格（液压 0.5 m/s）再收回 0：平稳顶起/放低，不弹、不离地、机身不擦地
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.ext = 0;
   p.placeAbove(0.05); p.refresh(); p.brake = 1; p.run(3.0);
   double y0 = p.pos.y;
   p.measure = true; p.touchT = 0; p.extTarget = 3.0;
   p.run(8.0);
   double rise = p.pos.y - y0, upMax = p.maxUpVel;
   p.extTarget = 0.0; double sinkMax = 0;
   for (int i = 0; i < 60 * 8; i++) { p.tick(); sinkMax = Math.max(sinkMax, -p.vel.y); }
   out("jack", "rise", rise); out("jack", "upMax", upMax); out("jack", "sinkMax", sinkMax);
   out("jack", "back", Math.abs(p.pos.y - y0));
   p.common("jack");
  }
  // L'' 加长 3 格起飞后收起：先缩回 0 再折叠（折叠时加长必须为 0），收好后再放下：放到底才重新伸到 3 格
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.ext = 3.0;
   p.placeAbove(1.5); p.vel = new WheelVec(0, 0, -45); p.refresh(); p.seqActive = true; p.vRef = 45; p.liftAtRef = 1.02;
   p.extTarget = 3.0; p.retractCmd = true;
   double extWhileFolding = 0, tStow = -1, tt = 0;
   while (tt < 12) {
    p.tick(); tt += DT;
    if (p.seq[1].gear() < 1.0) extWhileFolding = Math.max(extWhileFolding, p.ext);
    if (tStow < 0 && p.seq[1].gear() == 0 && p.seq[1].door() == 0) tStow = tt;
   }
   p.retractCmd = false;
   double extWhileDeploying = 0; tt = 0; double tFull = -1;
   while (tt < 14) {
    p.tick(); tt += DT;
    if (p.seq[1].gear() < 1.0) extWhileDeploying = Math.max(extWhileDeploying, p.ext);
    if (tFull < 0 && p.ext >= 3.0) tFull = tt;
   }
   out("extstow", "extFolding", Math.max(extWhileFolding, extWhileDeploying));
   out("extstow", "stowTime", tStow);
   out("extstow", "redeploy", tFull);
  }
  EXT = 0; TRACK_HALF = 2.0;
  // M 重型：苏-34 式（40 t，串列双轮主起落架）与 C-17 式（120 t，4 个侧边多轮）
  for (int h = 1; h <= 2; h++) {
   HEAVY = h;
   double m = h == 1 ? 40000 : 120000;
   String tg = h == 1 ? "su34" : "c17";
   {
    GearSimProbe p = new GearSimProbe(m, true, 0);
    p.placeAbove(0.2); p.refresh(); p.brake = 1;
    p.run(3.0); p.measure = true; double vmax = 0;
    for (int i = 0; i < 120; i++) { p.tick(); vmax = Math.max(vmax, p.vel.length() + p.omega.length()); }
    double[] sl = p.solver.staticLoads();
    out(tg + "rest", "noseShare", sl[0] / (m * WheelTuning.G));
    double sag = 0;
    for (int i = 1; i < p.kinds.length; i++) sag = Math.max(sag, p.last.compression()[i] / p.kinds[i].travel);
    out(tg + "rest", "sagMain", sag);
    out(tg + "rest", "pitch", p.rollPitchDeg()[1]);
    out(tg + "rest", "motion", vmax);
    p.common(tg + "rest");
   }
   for (double sink : new double[]{3.0, 4.5}) {
    GearSimProbe p = landing(m, sink, h == 1 ? 70 : 60, 0, 0, true, false);
    p.run(6.0);
    p.common(tg + "land" + (int) Math.round(sink * 10));
   }
   {
    GearSimProbe p = landing(m, 2.0, 60, 0, 0, true, false);
    p.run(1.0);
    WheelVec start = p.pos; double tt = 0;
    p.brake = 1; p.liftAtRef = 0.3; p.minPitch = 99; p.maxPitch = -99; p.nosePeak = 0;
    while (p.speed() > 0.3 && tt < 60) { p.tick(); tt += DT; }
    out(tg + "brake", "dist", p.pos.sub(start).length());
    out(tg + "brake", "lateral", Math.abs(p.pos.x));
    p.common(tg + "brake");
   }
   {
    GearSimProbe p = landing(m, 2.0, 60, 8.0, 0.04, true, false);
    p.run(8.0);
    out(tg + "xwind", "yawEnd", Math.abs(p.yawDeg() - p.trackDeg()));
    p.common(tg + "xwind");
   }
   {
    GearSimProbe p = landing(m, 1.5, 60, 0, 0, true, false);
    p.seqActive = true; p.retractCmd = false;
    for (int i = 0; i < p.seq.length; i++) p.seq[i].set(0.5, 1.0);
    p.run(8.0);
    double ge = 1;
    for (int i = 0; i < p.seq.length; i++) ge = Math.min(ge, p.seq[i].gear());
    out(tg + "mid", "gearEnd", ge);
    p.common(tg + "mid");
   }
  }
  HEAVY = 0;
  // N VW-2 大轮三件套（摇臂式）：前三点 20 t（停机 / 3.0、4.5 m/s 着陆 / 满刹 / 侧风 / 收放中途触地）+ 后三点（三点着陆 / 刹车 / 偏航）
  BIG = true; TRACK_HALF = 2.5;  // 大轮站得高（重心离地 2.3 m）：主轮轮距 5 m（半轮距 ≥ 重心离地高，见起落架经验）
  {
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.2); p.refresh(); p.brake = 1;
   p.run(3.0); p.measure = true; double vmax = 0;
   for (int i = 0; i < 120; i++) { p.tick(); vmax = Math.max(vmax, p.vel.length() + p.omega.length()); }
   double[] sl = p.solver.staticLoads();
   out("bigrest", "noseShare", sl[0] / (20000 * WheelTuning.G));
   out("bigrest", "sagMain", p.last.compression()[1] / p.kinds[1].travel);
   out("bigrest", "sagNose", p.last.compression()[0] / p.kinds[0].travel);
   out("bigrest", "pitch", p.rollPitchDeg()[1]);
   out("bigrest", "motion", vmax);
   p.common("bigrest");
  }
  for (double sink : new double[]{3.0, 4.5}) {
   GearSimProbe p = landing(20000, sink, 40, 0, 0, true, false);
   p.run(6.0);
   p.common("bigland" + (int) Math.round(sink * 10));
  }
  {
   GearSimProbe p = landing(20000, 2.0, 40, 0, 0, true, false);
   p.run(1.0);
   WheelVec start = p.pos; double tt = 0;
   p.brake = 1; p.liftAtRef = 0.3; p.minPitch = 99; p.maxPitch = -99; p.nosePeak = 0;
   while (p.speed() > 0.3 && tt < 40) { p.tick(); tt += DT; }
   out("bigbrake", "dist", p.pos.sub(start).length());
   out("bigbrake", "lateral", Math.abs(p.pos.x));
   p.common("bigbrake");
  }
  {
   GearSimProbe p = landing(20000, 2.0, 40, 8.0, 0.04, true, false);
   p.run(8.0);
   out("bigxwind", "yawEnd", Math.abs(p.yawDeg() - p.trackDeg()));
   p.common("bigxwind");
  }
  {
   GearSimProbe p = landing(20000, 1.5, 40, 0, 0, true, false);
   p.seqActive = true; p.retractCmd = false;
   for (int i = 0; i < p.seq.length; i++) p.seq[i].set(0.5, 1.0);
   p.run(8.0);
   double ge = 1;
   for (int i = 0; i < p.seq.length; i++) ge = Math.min(ge, p.seq[i].gear());
   out("bigmid", "gearEnd", ge);
   p.common("bigmid");
  }
  {
   GearSimProbe p = landing(20000, 2.0, 30, 0, 0, false, false);
   p.run(4.0);
   p.common("bigtd_land");
   double pitch0 = p.rollPitchDeg()[1];
   p.brake = 0.5; p.liftAtRef = 0.2; p.minPitch = 99; p.maxPitch = -99;
   p.run(6.0);
   out("bigtd_brake", "pitchDrop", pitch0 - p.minPitch);
   out("bigtd_brake", "mainLift", p.mainLift);
  }
  {
   GearSimProbe p = landing(20000, 2.0, 30, 5.0, 0, false, false);
   p.run(8.0);
   p.common("bigtd_xwind");
  }
  BIG = false; TRACK_HALF = 2.0;
  // J 时序/汇总单元
  {
   GearSequencer g = new GearSequencer();
   double tt = 0; double doorMax = 0; double tUp = -1;
   while (tt < 10) { g.step(0.05, false, 3.0); tt += 0.05; doorMax = Math.max(doorMax, g.door()); if (tUp < 0 && g.gear() == 0 && g.door() == 0) tUp = tt; }
   out("seq", "upTime", tUp); out("seq", "doorMax", doorMax);
   GearSequencer h = new GearSequencer(0, 0);
   double t2 = 0, gearAtDoorOpen = -1;
   while (t2 < 10 && !(h.gear() == 1 && h.door() == 1)) { h.step(0.05, true, 2.4); t2 += 0.05; if (gearAtDoorOpen < 0 && h.door() >= 1) gearAtDoorOpen = h.gear(); }
   for (int i = 0; i < 40; i++) h.step(0.05, true, 2.4);
   out("seq", "downTime", t2); out("seq", "doorFirst", gearAtDoorOpen); out("seq", "doorOpenDown", h.door());
   GearSequencer q = new GearSequencer(0.5, 1.0); q.correctToward(0.55, 1.0, 0.3);
   double nudged = q.gear(); q.correctToward(0.95, 1.0, 0.3);
   out("seq", "nudge", (Math.abs(nudged - 0.515) < 1e-9 && q.gear() == 0.95) ? 1 : 0);
   GearSequencer f = new GearSequencer(0.3, 1); f.step(0.05, true, 0); out("seq", "fixedDown", f.gear());
   WheelControlBus bus = new WheelControlBus();
   bus.post(1, 100, 0, 15, 0, 0); bus.post(2, 100, 7, 3, 15, 0); bus.post(3, 97, 15, 15, 0, 15);
   WheelControls c = bus.resolve(100);
   out("bus", "ok", (c.retract() && c.brake() == 1.0 && c.steer() == -1.0) ? 1 : 0);
   bus.post(2, 103, 0, 0, 0, 15); WheelControls c2 = bus.resolve(103);
   out("bus", "stale", (!c2.retract() && c2.brake() == 0 && c2.steer() == 1.0) ? 1 : 0);
  }
  // WD-1 爆胎 / 打飞（前三点 20 t；左主轮 = 下标 1，在机身左侧 −X；台架用字面 32 / 4 置位）
  {
   // 停机爆一只主轮：轮心离地 = 0.75 r ± 1 cm、该角下沉 ≥ 0.5 · r · (1 − 0.75)、向爆胎侧（左）侧倾 > 0
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.2); p.refresh(); p.brake = 1;
   p.run(3.0);
   double r = p.kinds[1].radius, y0 = p.anchorY(1), h0 = p.hub(1).y - GROUND;
   p.flags = new int[]{0, 32, 0}; p.refresh();
   p.run(3.0);
   double h = p.hub(1).y - GROUND;
   out("wd1FlatRest", "hubIntact", h0 / r); out("wd1FlatRest", "hubRel", h / r); out("wd1FlatRest", "hubErr", Math.abs(h - 0.75 * r));
   out("wd1FlatRest", "sinkRel", (y0 - p.anchorY(1)) / (r * (1 - 0.75))); out("wd1FlatRest", "rollToFlat", p.rollPitchDeg()[0]);
   out("wd1FlatRest", "finite", p.finite() ? 1 : 0);
  }
  {
   // landing(20 t, 3 m/s, 50 m/s) 一只主轮爆胎：最大侧倾 < 10°、无 NaN
   GearSimProbe p = landing(20000, 3.0, 50, 0, 0, true, false);
   p.flags = new int[]{0, 32, 0};
   boolean ok = true;
   for (int i = 0; i < 360; i++) { p.tick(); ok &= p.finite(); }
   out("wd1FlatLand", "roll", p.maxRoll); out("wd1FlatLand", "finite", ok ? 1 : 0); out("wd1FlatLand", "vEnd", p.speed());
   out("wd1FlatLand", "pen", p.maxPen);
   GearSimProbe q = landing(20000, 3.0, 50, 0, 0, true, false);
   q.run(6.0);
   out("info_wd1IntactLand", "roll", q.maxRoll); out("info_wd1IntactLand", "vEnd", q.speed());
  }
  {
   // 停机打飞一只主轮（字面 4 = 不接地）：那一侧落下、无 NaN、不弹起（落到最低以后再弹到最终停住位置之上的高度 ≤ 落差 10%）
   GearSimProbe p = new GearSimProbe(20000, true, 0);
   p.placeAbove(0.2); p.refresh(); p.brake = 1;
   p.run(3.0);
   double y0 = p.anchorY(1), low = y0, highAfterLow = y0; boolean ok = true;
   p.flags = new int[]{0, 4, 0}; p.refresh();
   for (int i = 0; i < 300; i++) {
    p.tick(); ok &= p.finite(); double cy = p.anchorY(1);
    if (cy < low) { low = cy; highAfterLow = cy; } else highAfterLow = Math.max(highAfterLow, cy);
   }
   double drop = y0 - p.anchorY(1), rebound = highAfterLow - p.anchorY(1);
   out("wd1GoneRest", "drop", drop); out("wd1GoneRest", "rebound", rebound); out("wd1GoneRest", "reboundRel", rebound / Math.max(1e-6, drop));
   out("wd1GoneRest", "finite", ok ? 1 : 0); out("wd1GoneRest", "contacts", p.last.contacts());
  }
  System.out.println("DONE");
 }
}
'''

# (场景前缀, 指标, 比较, 阈值, 中文说明)
GATES = [
    ("rest_", "noseShare", "range", (0.08, 0.20), "前轮分到 8%–20% 机重（按几何自动分载）"),
    ("rest_", "sagMain", "range", (0.22, 0.38), "主轮静载压缩 22%–38% 行程（按机重自动标定）"),
    ("rest_", "sagNose", "range", (0.22, 0.38), "前轮静载压缩 22%–38% 行程"),
    ("rest_", "pitch", "range", (-1.5, 1.5), "停机姿态俯仰 ≤1.5°（机身基本水平）"),
    ("rest_", "motion", "<=", 0.02, "刹车停机不抖不溜"),
    ("rest_", "pen", "<=", 0.0, "停机机身不擦地"),
    ("land", "pen", "<=", 0.0, "着陆机身/翼尖/机尾不擦地（含 4.5 m/s 下沉）"),
    ("land", "mainLift", "<=", 0, "着陆接地后主轮不再离地（不弹起）"),
    ("land", "upVel", "<=", 0.5, "接地后竖直向上速度 ≤0.5 m/s（不弹起）"),
    ("land", "strut", "<=", 0.9, "支柱最大压缩 ≤90% 行程（没顶死）"),
    ("land15_", "gearG", "<=", 1.6, "1.5 m/s 下沉：起落架竖直力峰值 ≤1.6 倍机重"),
    ("land30_", "gearG", "<=", 2.4, "3.0 m/s 下沉：峰值 ≤2.4 倍机重"),
    ("land45_", "gearG", "<=", 3.4, "4.5 m/s 下沉：峰值 ≤3.4 倍机重"),
    ("land", "nosePeak", "<=", 4.0, "前轮砸地峰值 ≤4 倍其静载"),
    ("land", "pitchMin", ">=", -1.5, "着陆后不低头砸前轮（俯仰 ≥−1.5°）"),
    ("land", "roll", "<=", 0.5, "对称着陆不侧倾"),
    # WD-1 爆胎 / 打飞（台架字面 32 / 4；旧码忽略 32 → 爆胎停机门红）
    ("wd1FlatRest", "hubErr", "<=", 0.01, "WD-1 停机爆一只主轮：轮心离地 = 0.75 r ± 1 cm"),
    ("wd1FlatRest", "sinkRel", ">=", 0.5, "WD-1 停机爆胎：该角下沉 ≥ 0.5 · r · (1 − 0.75)"),
    ("wd1FlatRest", "rollToFlat", ">", 0.0, "WD-1 停机爆胎：向爆胎侧侧倾 > 0"),
    ("wd1FlatRest", "finite", ">=", 1, "WD-1 停机爆胎：无 NaN"),
    ("wd1FlatLand", "roll", "<", 10.0, "WD-1 landing(20 t, 3 m/s, 50 m/s) 一只主轮爆胎：最大侧倾 < 10°"),
    ("wd1FlatLand", "finite", ">=", 1, "WD-1 爆胎着陆：无 NaN"),
    ("wd1GoneRest", "drop", ">", 0.0, "WD-1 停机打飞一只主轮：那一侧落下"),
    ("wd1GoneRest", "reboundRel", "<=", 0.1, "WD-1 打飞主轮：落到底以后弹回到最终停住位置之上 ≤ 落差 10%（不弹起）"),
    ("wd1GoneRest", "finite", ">=", 1, "WD-1 打飞主轮：无 NaN"),
    ("brake", "dist", "<=", 140.0, "40 m/s 满刹 ≤140 m（主轮刹车、前轮不刹、扰流板 0.3）"),
    ("brake", "pitchMin", ">=", -3.0, "刹车点头 ≤3°"),
    ("brake", "nosePeak", "<=", 3.5, "刹车前轮载荷 ≤3.5 倍静载"),
    ("brake", "mainLift", "<=", 0, "刹车主轮不离地（不拿大顶）"),
    ("brake", "lateral", "<=", 0.3, "刹车不跑偏（横向 ≤0.3 m）"),
    ("brake", "yaw", "<=", 1.0, "刹车航向 ≤1°"),
    ("brake", "stopDrift", "<=", 0.05, "停住后不溜"),
    ("brake", "pen", "<=", 0.0, "刹车不擦地"),
    ("takeoff", "liftT", "range", (5.0, 25.0), "滑跑后离地（5–25 s）"),
    ("takeoff", "recontact", "<=", 0, "离地后不再触地（不弹跳）"),
    ("takeoff", "lateral", "<=", 0.3, "滑跑不跑偏 ≤0.3 m"),
    ("takeoff", "yaw", "<=", 1.0, "滑跑航向 ≤1°"),
    ("takeoff", "pen", "<=", 0.0, "滑跑不擦地"),
    ("xwind", "roll", "<=", 5.0, "偏航 8° 侧风着陆侧倾 ≤5°"),
    ("xwind", "pen", "<=", 0.0, "侧风着陆翼尖/机身不擦地"),
    ("xwind", "mainLift", "<=", 0, "侧风着陆主轮不离地"),
    ("xwind", "yawEnd", "<=", 2.0, "接地 8 s 后机头对准运动方向 ≤2°（不打转）"),
    ("xwind", "lateral", "<=", 15.0, "无人修正：8° 偏航接地 + 持续侧风，8 s（约 320 m）偏出 ≤15 m"),
    ("xwind", "slipEnd", "<=", 0.5, "8 s 后侧滑速度 ≤0.5 m/s（只剩抵消侧风所需的稳态侧偏）"),
    ("xwind", "gripUse", "<=", 1.01, "侧向力不超过摩擦（μ × 法向）"),
    ("stowed", "force", "<=", 0.0, "收起（放下程度 0）后起落架力为零"),
    ("stowed", "contacts", "<=", 0, "收起后不接地"),
    ("stowed", "force01", "<=", 0.0, "放下 1%（<2%）仍视为收起"),
    ("midTouch", "gearEnd", ">=", 1.0, "收放中途触地：继续放下到锁定"),
    ("midTouch", "upVel", "<=", 0.8, "中途触地被顶起竖直速度 ≤0.8 m/s（不弹射）"),
    ("midTouch", "strut", "<=", 0.95, "中途触地支柱不顶死"),
    ("midTouch", "gearG", "<=", 3.0, "中途触地峰值 ≤3 倍机重"),
    ("wow", "gearMin", ">=", 1.0, "地面防收锁：承重时收起指令不执行"),
    ("wow", "pen", "<=", 0.0, "地面防收锁：不趴窝"),
    ("resink", "gearMid", "range", (0.05, 0.9), "离地后确实开始收起"),
    ("resink", "gearEnd", ">=", 1.0, "收到一半又触地 → 自动放下"),
    ("resink", "upVel", "<=", 0.8, "重新触地不弹射"),
    ("resink", "pen", "<=", 0.05, "重新触地机身最多擦 5 cm"),
    ("taxiTurn", "v", "range", (4.6, 5.2), "Create 驱动滑行到目标 5 m/s"),
    ("taxiTurn", "turned", ">=", 120.0, "前轮转向 8 s 转过 ≥120°（左转为正）"),
    ("taxiTurn", "roll", "<=", 4.0, "滑行转弯侧倾 ≤4°"),
    ("taxiTurn", "lift", "<=", 0, "滑行转弯不离地"),
    ("fastTurn", "noseSteer", "<=", 8.0, "25 m/s 满舵前轮角收到 ≤8°"),
    ("fastTurn", "roll", "<=", 4.0, "25 m/s 满舵侧倾 ≤4°"),
    ("fastTurn", "lift", "<=", 0, "高速满舵不离地"),
    ("tail_land", "pen", "<=", 0.0, "后三点式三点着陆不擦地"),
    ("tail_land", "mainLift", "<=", 0, "后三点式着陆主轮不弹起"),
    ("tail_brake", "pitchDrop", "<=", 3.0, "后三点式刹车 0.5 不拿大顶（机头下俯 ≤3°）"),
    ("tail_brake", "mainLift", "<=", 0, "后三点式刹车主轮不离地"),
    ("tail_xwind", "roll", "<=", 6.0, "后三点式偏航 5° 着陆侧倾 ≤6°"),
    ("tail_xwind", "pen", "<=", 0.0, "后三点式偏航着陆翼尖不擦地"),
    ("flatrest", "sagMain", "range", (0.22, 0.38), "半砖平收：静载压缩 22%–38%（按机重自动标定）"),
    ("flatrest", "pitch", "range", (-1.5, 1.5), "半砖平收主轮 + 前起落架：停机俯仰 ≤1.5°"),
    ("flatrest", "pen", "<=", 0.0, "半砖平收：停机不擦地"),
    ("flatland", "pen", "<=", 0.0, "半砖平收：3.0 / 4.5 m/s 着陆不擦地"),
    ("flatland", "mainLift", "<=", 0, "半砖平收：着陆主轮不弹起"),
    ("flatland", "upVel", "<=", 0.5, "半砖平收：接地后上抛 ≤0.5 m/s"),
    ("flatland", "strut", "<=", 0.9, "半砖平收：支柱不顶死"),
    ("flatmid", "gearEnd", ">=", 1.0, "半砖平收：收放中途触地继续放下到锁定"),
    ("flatmid", "upVel", "<=", 0.8, "半砖平收：中途触地不弹射"),
    ("extrest", "sagMain", "range", (0.22, 0.38), "支柱加长 2 格：静载压缩不变（22%–38%）"),
    ("extrest", "pitch", "range", (-1.5, 1.5), "支柱加长 2 格：停机俯仰 ≤1.5°"),
    ("extrest", "motion", "<=", 0.02, "支柱加长 2 格：刹车停机不抖不溜"),
    ("extrest", "bellyClear", "range", (2.5, 3.5), "支柱加长 2 格：机身离地多 2 m（约 3 m）"),
    ("extrest", "pen", "<=", 0.0, "支柱加长：停机不擦地"),
    ("extland", "pen", "<=", 0.0, "支柱加长 2 格：3.0 / 4.5 m/s 着陆不擦地"),
    ("extland", "mainLift", "<=", 0, "支柱加长：着陆主轮不弹起"),
    ("extland", "upVel", "<=", 0.5, "支柱加长：接地后上抛 ≤0.5 m/s"),
    ("extland", "strut", "<=", 0.9, "支柱加长：减震不顶死"),
    ("extland30", "gearG", "<=", 2.4, "支柱加长：3.0 m/s 峰值 ≤2.4 倍机重（行程不变）"),
    ("extland", "roll", "<=", 0.5, "支柱加长：对称着陆不侧倾"),
    ("extxwind", "roll", "<=", 5.0, "支柱加长 + 8 m 轮距：偏航 8° 侧风着陆侧倾 ≤5°"),
    ("extxwind", "pen", "<=", 0.0, "支柱加长：侧风着陆翼尖不擦地"),
    ("extxwind", "mainLift", "<=", 0, "支柱加长：侧风着陆主轮不离地"),
    ("extxwind", "yawEnd", "<=", 2.0, "支柱加长：侧风着陆后机头对准运动方向"),
    ("exttaxi", "roll", "<=", 4.0, "支柱加长：5 m/s 满舵滑行侧倾 ≤4°"),
    ("exttaxi", "lift", "<=", 0, "支柱加长：滑行转弯不离地"),
    ("jack", "rise", "range", (2.9, 3.1), "停在地上加长 3 格：机身平稳升高 3 m"),
    ("jack", "upMax", "<=", 0.6, "顶起速度 ≤0.6 m/s（液压 0.5 m/s，不弹）"),
    ("jack", "sinkMax", "<=", 0.6, "放低速度 ≤0.6 m/s（不掉）"),
    ("jack", "back", "<=", 0.02, "收回 0 格后回到原高度"),
    ("jack", "lift", "<=", 0, "顶起/放低时轮子不离地"),
    ("jack", "pen", "<=", 0.0, "顶起/放低时机身不擦地"),
    ("extstow", "extFolding", "<=", 0.0, "加长 3 格收起：先缩回 0 才折叠，放下锁定后才重新伸长（收好只占两格）"),
    ("extstow", "stowTime", "range", (5.5, 7.0), "加长 3 格收起全程 = 缩回 2 s + 开门 0.6 + 收 3.0 + 关门 0.6 s"),
    ("extstow", "redeploy", "range", (9.0, 11.0), "放下（开门 0.6 + 放 3.0）后再伸 3 格（6 s）"),
    ("flatextrest", "sagMain", "range", (0.22, 0.38), "半砖平收加长 2 格：静载压缩不变"),
    ("flatextrest", "bellyClear", "range", (1.9, 3.3), "半砖平收加长 2 格：机身离地多约 2 m"),
    ("flatextrest", "pen", "<=", 0.0, "半砖平收加长：停机不擦地"),
    ("flatextland45", "pen", "<=", 0.0, "半砖平收加长 2 格：4.5 m/s 着陆不擦地"),
    ("flatextland45", "mainLift", "<=", 0, "半砖平收加长：着陆主轮不弹起"),
    ("flatextland45", "upVel", "<=", 0.5, "半砖平收加长：接地后上抛 ≤0.5 m/s"),
    ("flatextland45", "strut", "<=", 0.9, "半砖平收加长：减震不顶死"),
    ("flatjack", "rise", "range", (2.85, 3.1), "半砖平收停在地上加长 3 格：平稳升高约 3 m"),
    ("flatjack", "upMax", "<=", 0.6, "半砖平收顶起速度 ≤0.6 m/s（不弹）"),
    ("flatjack", "lift", "<=", 0, "半砖平收顶起时轮子不离地"),
    ("su34rest", "noseShare", "range", (0.06, 0.25), "苏-34 式：前轮分载 6%–25%"),
    ("c17rest", "noseShare", "range", (0.04, 0.25), "C-17 式：前轮分载 4%–25%（4 个侧边多轮分担）"),
    ("su34rest", "sagMain", "range", (0.22, 0.38), "苏-34 式：串列主轮静载压缩 22%–38%（自动标定）"),
    ("c17rest", "sagMain", "range", (0.22, 0.40), "C-17 式：侧边多轮静载压缩 22%–40%（4 个超静定，最重那个）"),
    ("su34rest", "pitch", "range", (-1.5, 1.5), "苏-34 式：停机俯仰 ≤1.5°"),
    ("c17rest", "pitch", "range", (-1.5, 1.5), "C-17 式：停机俯仰 ≤1.5°（挂点下 1/4，轮底与前轮同高）"),
    ("su34rest", "motion", "<=", 0.02, "苏-34 式：刹车停机不抖不溜"),
    ("c17rest", "motion", "<=", 0.02, "C-17 式：刹车停机不抖不溜"),
    ("su34rest", "pen", "<=", 0.0, "苏-34 式：停机不擦地"),
    ("c17rest", "pen", "<=", 0.0, "C-17 式：停机不擦地"),
    ("su34land", "pen", "<=", 0.0, "苏-34 式：3.0 / 4.5 m/s 着陆不擦地"),
    ("c17land", "pen", "<=", 0.0, "C-17 式：3.0 / 4.5 m/s 着陆不擦地"),
    ("su34land", "mainLift", "<=", 0, "苏-34 式：着陆主轮不弹起"),
    ("c17land", "mainLift", "<=", 0, "C-17 式：着陆主轮不弹起"),
    ("su34land", "upVel", "<=", 0.5, "苏-34 式：接地后上抛 ≤0.5 m/s"),
    ("c17land", "upVel", "<=", 0.5, "C-17 式：接地后上抛 ≤0.5 m/s"),
    ("su34land", "strut", "<=", 0.9, "苏-34 式：减震不顶死"),
    ("c17land", "strut", "<=", 0.9, "C-17 式：减震不顶死"),
    ("su34land45", "gearG", "<=", 3.4, "苏-34 式：4.5 m/s 峰值 ≤3.4 倍机重"),
    ("c17land45", "gearG", "<=", 3.4, "C-17 式：4.5 m/s 峰值 ≤3.4 倍机重"),
    ("su34brake", "dist", "<=", 300.0, "苏-34 式：60 m/s 满刹 ≤300 m（平均减速 ≥0.6 g，同 20 t 基准）"),
    ("c17brake", "dist", "<=", 300.0, "C-17 式：60 m/s 满刹 ≤300 m（平均减速 ≥0.6 g，同 20 t 基准）"),
    ("su34brake", "mainLift", "<=", 0, "苏-34 式：刹车主轮不离地"),
    ("c17brake", "mainLift", "<=", 0, "C-17 式：刹车主轮不离地"),
    ("su34brake", "pitchMin", ">=", -3.0, "苏-34 式：刹车点头 ≤3°"),
    ("c17brake", "pitchMin", ">=", -3.0, "C-17 式：刹车点头 ≤3°"),
    ("su34brake", "lateral", "<=", 0.3, "苏-34 式：刹车不跑偏"),
    ("c17brake", "lateral", "<=", 0.3, "C-17 式：刹车不跑偏"),
    ("su34xwind", "roll", "<=", 5.0, "苏-34 式：偏航 8° 侧风着陆侧倾 ≤5°"),
    ("c17xwind", "roll", "<=", 5.0, "C-17 式：偏航 8° 侧风着陆侧倾 ≤5°"),
    ("su34xwind", "mainLift", "<=", 0, "苏-34 式：侧风着陆主轮不离地"),
    ("c17xwind", "mainLift", "<=", 0, "C-17 式：侧风着陆主轮不离地"),
    ("su34xwind", "yawEnd", "<=", 2.0, "苏-34 式：侧风着陆后机头对准运动方向"),
    ("c17xwind", "yawEnd", "<=", 2.0, "C-17 式：侧风着陆后机头对准运动方向"),
    ("bigrest", "noseShare", "range", (0.08, 0.20), "大轮前三点：前轮分到 8%–20% 机重"),
    ("bigrest", "sagMain", "range", (0.22, 0.38), "大轮主起落架静载压缩 22%–38%（自动标定）"),
    ("bigrest", "sagNose", "range", (0.22, 0.38), "大轮前起落架静载压缩 22%–38%"),
    ("bigrest", "pitch", "range", (-1.5, 1.5), "大轮前三点：停机俯仰 ≤1.5°（前 / 主静载轮底同高）"),
    ("bigrest", "motion", "<=", 0.02, "大轮：刹车停机不抖不溜"),
    ("bigrest", "pen", "<=", 0.0, "大轮：停机不擦地"),
    ("bigland", "pen", "<=", 0.0, "大轮：3.0 / 4.5 m/s 着陆不擦地"),
    ("bigland", "mainLift", "<=", 0, "大轮：着陆主轮不弹起"),
    ("bigland", "upVel", "<=", 0.5, "大轮：接地后上抛 ≤0.5 m/s"),
    ("bigland", "strut", "<=", 0.9, "大轮：减震不顶死"),
    ("bigland30", "gearG", "<=", 2.4, "大轮：3.0 m/s 峰值 ≤2.4 倍机重"),
    ("bigland45", "gearG", "<=", 3.4, "大轮：4.5 m/s 峰值 ≤3.4 倍机重"),
    ("bigland", "nosePeak", "<=", 4.0, "大轮：前轮砸地峰值 ≤4 倍其静载"),
    ("bigland", "pitchMin", ">=", -1.5, "大轮：着陆后不低头砸前轮"),
    ("bigbrake", "dist", "<=", 140.0, "大轮：40 m/s 满刹 ≤140 m"),
    ("bigbrake", "mainLift", "<=", 0, "大轮：刹车主轮不离地"),
    ("bigbrake", "pitchMin", ">=", -3.5, "大轮：刹车点头 ≤3.5°（站高 0.5 m、重心离地 2.3 m，载荷前移多；VW-2 卡第 4 段修改申请）"),
    ("bigbrake", "lateral", "<=", 0.3, "大轮：刹车不跑偏"),
    ("bigxwind", "roll", "<=", 5.0, "大轮：偏航 8° 侧风着陆侧倾 ≤5°"),
    ("bigxwind", "mainLift", "<=", 0, "大轮：侧风着陆主轮不离地"),
    ("bigxwind", "yawEnd", "<=", 2.0, "大轮：侧风着陆后机头对准运动方向"),
    ("bigxwind", "pen", "<=", 0.0, "大轮：侧风着陆不擦地"),
    ("bigmid", "gearEnd", ">=", 1.0, "大轮：收放途中触地继续放下到锁定"),
    ("bigmid", "upVel", "<=", 0.8, "大轮：中途触地不弹射"),
    ("bigtd_land", "pen", "<=", 0.0, "大轮后三点：三点着陆不擦地"),
    ("bigtd_land", "mainLift", "<=", 0, "大轮后三点：着陆主轮不弹起"),
    ("bigtd_brake", "pitchDrop", "<=", 3.0, "大轮后三点：刹车 0.5 不拿大顶（机头下俯 ≤3°）"),
    ("bigtd_brake", "mainLift", "<=", 0, "大轮后三点：刹车主轮不离地"),
    ("bigtd_xwind", "roll", "<=", 6.0, "大轮后三点：偏航 5° 着陆侧倾 ≤6°"),
    ("bigtd_xwind", "pen", "<=", 0.0, "大轮后三点：偏航着陆翼尖不擦地"),
    ("su34mid", "gearEnd", ">=", 1.0, "苏-34 式：收放途中触地继续放下到锁定"),
    ("c17mid", "gearEnd", ">=", 1.0, "C-17 式：升降途中触地继续放下到锁定"),
    ("su34mid", "upVel", "<=", 0.8, "苏-34 式：中途触地不弹射"),
    ("c17mid", "upVel", "<=", 0.8, "C-17 式：中途触地不弹射"),
    ("seq", "upTime", "range", (4.1, 4.4), "收起全程 = 开门 0.6 + 收 3.0 + 关门 0.6 s"),
    ("seq", "doorMax", ">=", 1.0, "收放时舱门全开"),
    ("seq", "doorFirst", "<=", 0.0, "先开门再动支柱"),
    ("seq", "downTime", "range", (2.95, 3.1), "前轮放下全程 3.0 s（开门 0.6 + 放 2.4）"),
    ("seq", "doorOpenDown", ">=", 1.0, "放下后舱门保持打开（机轮压缩会顶进舱，关门必穿模）"),
    ("seq", "nudge", ">=", 1, "客户端同步纠偏：小差平滑拉近 30%，大差（>0.25）才对齐"),
    ("seq", "fixedDown", ">=", 1.0, "不可收的轮子恒放下"),
    ("bus", "ok", ">=", 1, "全船红石取最大：任一收起=全收，刹车/左右转汇总"),
    ("bus", "stale", ">=", 1, "过期（>2 tick）报告不计入"),
]

PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe",
        "WheelGround", "WheelKind", "WheelCommand", "WheelControls", "WheelControlBus", "GearSequencer", "LandingGearPose", "StrutExtender",
        "WheelSpec", "WheelTune", "WheelBodyState", "WheelStepResult", "WheelVehicleSolver", "TrackGearbox", "TrackPose", "TrackBogie"]


def check(metrics):
    fails, rows = [], []
    for prefix, key, op, thr, label in GATES:
        scen = sorted(s for s in metrics if s == prefix or s.startswith(prefix))
        if not scen:
            fails.append(f"missing {prefix}{key}")
            continue
        for s in scen:
            m = metrics[s]
            if key not in m:
                fails.append(f"missing {s}.{key}")
                continue
            v = m[key]
            if op == "<=":
                ok, shown = v <= thr, f"{v:.4g} ≤ {thr}"
            elif op == ">=":
                ok, shown = v >= thr, f"{v:.4g} ≥ {thr}"
            elif op == "<":
                ok, shown = v < thr, f"{v:.4g} < {thr}"
            elif op == ">":
                ok, shown = v > thr, f"{v:.4g} > {thr}"
            else:
                ok, shown = thr[0] <= v <= thr[1], f"{v:.4g} ∈ [{thr[0]}, {thr[1]}]"
            rows.append((ok, s, key, shown, label))
            if not ok:
                fails.append(f"{s}.{key}: {shown} ({label})")
    # 自动标定：不同机重同一场景结果一致（相对差 ≤2%）
    for scen in ("rest", "land15", "land30", "land45"):
        for key in ("gearG", "strut", "pitchMax", "sagMain"):
            vals = [metrics.get(f"{scen}_{t}", {}).get(key) for t in ("2t", "20t", "120t")]
            if any(v is None for v in vals):
                continue
            spread = max(vals) - min(vals)
            ok = spread <= 0.02 * max(1e-9, max(abs(v) for v in vals)) + 1e-6
            rows.append((ok, scen, key, f"spread {spread:.3g}", "2 t / 20 t / 120 t 自动标定后一致（≤2%）"))
            if not ok:
                fails.append(f"{scen}.{key} mass spread {spread:.3g}")
    return rows, fails


def run_sim(javac, java, dump=False):
    root = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
    files = [root / f"{n}.java" for n in PURE]
    with tempfile.TemporaryDirectory(prefix="radar-gear-sim-") as folder:
        harness = Path(folder) / "GearSimProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        cmd = [java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.GearSimProbe"] + (["dump"] if dump else [])
        out = subprocess.run(cmd, check=True, capture_output=True, text=True).stdout
        compiled = Path(folder) / "com/yourname/radaraddon/vehicle/wheel"
        nested = [c.name for c in compiled.glob("*$*.class") if not c.name.startswith("GearSimProbe")]
    return out, nested


def find_java(jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        return None, None
    return javac, str(Path(javac).with_name("java" + suffix))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk")
    parser.add_argument("--verbose", action="store_true")
    parser.add_argument("--dump", help="write replay JSON for the 3D preview")
    args = parser.parse_args()
    javac, java = find_java(args.jdk or os.environ.get("JAVA_HOME"))
    if not javac:
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    out, nested = run_sim(javac, java, dump=bool(args.dump))
    metrics, replays = {}, {}
    for line in out.splitlines():
        parts = line.split(" ", 3)
        if len(parts) == 4 and parts[0] == "M":
            metrics.setdefault(parts[1], {})[parts[2]] = float(parts[3])
        elif len(parts) == 3 and parts[0] == "R":
            replays[parts[1]] = json.loads(parts[2])
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        sys.exit(1)
    rows, fails = check(metrics)
    rows.append((not nested, "static", "wiring", "", "纯逻辑类无嵌套类（顶层类约束） " + " ".join(nested)))
    if nested:
        fails.append("static: nested classes " + " ".join(nested))
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:16s} {key:10s} {shown:28s} {label}")
    if args.verbose:
        print("--- raw ---")
        for s in sorted(metrics):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(metrics[s].items())))
    if args.dump:
        Path(args.dump).write_text(json.dumps(replays, separators=(",", ":")), encoding="utf-8")
        print(f"replays → {args.dump}: {', '.join(f'{k}({len(v)})' for k, v in replays.items())}")
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} gates)")


if __name__ == "__main__":
    main()
