"""CT-1 汽车轮胎离线物理仿真（无 Minecraft / 无 VS）。

编译生产代码 `vehicle/wheel/*` 的纯 Java 类（含 CarTireMount / CarTirePose）+ 本文件内的 6 自由度刚体台架（同 test_vs_wheel_sim）：
- 车身 = 方块网格：四角四格驱动单元（车头 −Z），轮胎挂在外侧，挂点由 CarTireMount.anchor 给出；车身最低面 = 驱动单元那一行的底面；
- 驱动只来自 Create 转速：同一根横轴两端的左右轮转速相同，按 CarTireMount.driveSign 折成目标地速（直驱）；刹车 / 转向来自红石；
- 三种轮胎 × 两种车重：静置、起步到 RPM 目标速 + 满刹、10 m/s 满舵、蛇行、半砖坎、1 格台阶（中 / 大）、跌落、楼梯坡、驻坡、
  高速连续小坎、停车抖动；外加 Create 方向一致性（4 朝向 × 左右：画面轮子角速度 = 传动杆角速度）与应力。

Run: python tools/ai/test_car_tire_sim.py [--jdk <JDK directory>] [--verbose] [--dump <replays.json>]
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

public class CarTireSimProbe {
 interface Terrain { double h(double x, double z); }

 static double DT = 1.0 / 60.0;  // VW-4 场景改成 1/30、1/20（VS 物理步长），其余 1/60
 static final double BY = 64.0;  // 驱动单元那一行方块的 y（船坞坐标）

 final WheelKind kind;
 final double R, TRAVEL;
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
 double rpm = 0, accel = 0, brake = 0, steerIn = 0;  // Create 轴转速（同一根横轴，左右相同）
 WheelStepResult last;
 double[] spin;
 // 回放记录
 List<double[]> rec = null;
 int recEvery = 3;

 double maxPen = 0, peakAccelG = 0, maxUpVel = 0, maxRollDeg = 0, maxPitchDeg = 0, maxLatG = 0;
 double airtime = 0, maxAirtime = 0, satSteps = 0, wheelSteps = 0;
 int liftoffs = 0;
 boolean[] wasOn;
 boolean measure = false;

 /** width：车身宽（格，含两侧驱动单元）；wb：轴距（格）。车头 −Z，前轴在 z 0.5，后轴在 z wb + 0.5。 */
 CarTireSimProbe(WheelKind kind, double mass, int width, int wb, Terrain terrain, double drop) {
  this.kind = kind; R = kind.radius; TRAVEL = kind.travel;
  this.mass = mass; this.terrain = terrain;
  double w = width, h = 1.5, l = wb + 1;
  ix = mass / 12 * (h * h + l * l); iy = mass / 12 * (w * w + l * l); iz = mass / 12 * (w * w + h * h);
  comShip = new WheelVec(width / 2.0, BY + 0.9, (wb + 1) / 2.0);
  WheelVec left = new WheelVec(-1, 0, 0), right = new WheelVec(1, 0, 0);
  anchors = new WheelVec[]{ CarTireMount.anchor(0, (int) BY, 0, left, kind), CarTireMount.anchor(width - 1, (int) BY, 0, right, kind),
                            CarTireMount.anchor(0, (int) BY, wb, left, kind), CarTireMount.anchor(width - 1, (int) BY, wb, right, kind) };
  rightSide = new boolean[]{false, true, false, true};
  List<WheelVec> pts = new ArrayList<>();
  for (int i = 0; i <= width; i++) for (int k = 0; k <= wb + 1; k++) pts.add(new WheelVec(i, BY, k));
  hullPts = pts.toArray(new WheelVec[0]);
  // 轮心（静载）离地 = r + drop：船坞 y BY + 0.5 → 世界 63 + r + drop
  pos = new WheelVec(0, 63.0 + R + drop - (BY + 0.5) + comShip.y, 0);
  specs = new WheelSpec[4];
  wasOn = new boolean[4];
  spin = new double[4];
  refresh();
 }

 WheelFrame rot() { return WheelFrame.fromQuaternion(qx, qy, qz, qw); }
 // VW-4：同游戏里 VsWheelInducer 读 VS 转动惯量，求解器按接地点有效质量算
 WheelBodyState state() { return new WheelBodyState(pos, comShip, rot(), vel, omega, mass, new double[]{1 / ix, 0, 0, 0, 1 / iy, 0, 0, 0, 1 / iz}); }
 long nanos() { return Math.round(step * DT * 1e9); }

 /** 方块实体同式：转速 × driveSign（轴 +X、车头 −Z）→ 目标地速。 */
 double driveSpeed() {
  double sign = CarTireMount.driveSign(new WheelVec(1, 0, 0), new WheelVec(0, 0, -1));
  return WheelTuning.driveSpeed(kind, rpm * sign);
 }

 // WD-1 每只轮胎的损伤标志（WheelCommand.track）：台架用字面 32（爆胎）/ 4（打飞）置位，不引常量（旧码忽略 32 → 新门红）
 int[] flags = new int[4];
 WheelCommand cmd(int i) { return new WheelCommand(brake, steerIn, 1, driveSpeed(), accel, 0.0, Double.NaN, flags[i]); }

 void refresh() {
  WheelBodyState b = state();
  WheelVec fwd = b.rot().apply(new WheelVec(0, 0, -1));
  WheelHeightProbe probe = (x, z, top, bottom) -> { double g = terrain.h(x, z); return g >= bottom ? Math.min(g, Math.ceil(top)) : Double.NaN; };
  for (int i = 0; i < 4; i++) {
   WheelVec a = b.toWorld(anchors[i]);
   WheelGround g = WheelGround.sample(probe, a, fwd, b.pointVelocity(a).dot(fwd), R, TRAVEL, nanos());
   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), kind, g, cmd(i), nanos());
  }
 }

 double[] rollPitchDeg() {
  WheelFrame f = rot();
  WheelVec right = f.apply(new WheelVec(1, 0, 0)), fwd = f.apply(new WheelVec(0, 0, -1));
  return new double[]{ Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, right.y)))), Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, fwd.y)))) };
 }

 void tick() {
  if (step % Math.max(1, Math.round(1 / (20 * DT))) == 0) refresh();  // 主线程 20 Hz 刷新接地
  WheelBodyState b = state();
  for (int i = 0; i < 4; i++) specs[i] = specs[i].withCmd(cmd(i));
  WheelStepResult r = solver.step(b, specs, DT, nanos());
  last = r;
  WheelVec contactF = r.force(), t = r.torque();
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
    t = t.add(p.sub(pos).cross(hf));
   }
  }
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
  for (int i = 0; i < 4; i++) if (r.compression()[i] > 0) spin[i] += r.rollSpeed()[i] / R * DT;
  step++;
  if (rec != null && step % recEvery == 0) {
   double[] f = new double[20];
   f[0] = step * DT; f[1] = pos.x; f[2] = pos.y; f[3] = pos.z; f[4] = qx; f[5] = qy; f[6] = qz; f[7] = qw;
   for (int i = 0; i < 4; i++) { f[8 + i] = r.compression()[i]; f[12 + i] = r.steerAngle()[i]; f[16 + i] = spin[i]; }
   rec.add(f);
  }
  if (measure) {
   peakAccelG = Math.max(peakAccelG, contactF.length() / mass / WheelTuning.G);
   maxUpVel = Math.max(maxUpVel, vel.y);
   double[] rp = rollPitchDeg();
   maxRollDeg = Math.max(maxRollDeg, Math.abs(rp[0]));
   maxPitchDeg = Math.max(maxPitchDeg, Math.abs(rp[1]));
   WheelVec right = m.apply(new WheelVec(1, 0, 0));
   maxLatG = Math.max(maxLatG, Math.abs(contactF.dot(right)) / mass / WheelTuning.G);
   if (r.contacts() == 0) { airtime += DT; maxAirtime = Math.max(maxAirtime, airtime); } else airtime = 0;
   satSteps += r.saturated(); wheelSteps += Math.max(1, r.contacts());
   for (int i = 0; i < 4; i++) {
    boolean on = r.compression()[i] > 0;
    if (wasOn[i] && !on) liftoffs++;
    wasOn[i] = on;
   }
  } else {
   for (int i = 0; i < 4; i++) wasOn[i] = r.compression()[i] > 0;
  }
 }

 void run(double seconds) { int n = (int) Math.round(seconds / DT); for (int i = 0; i < n; i++) tick(); }
 WheelVec fwdW() { return rot().apply(new WheelVec(0, 0, -1)); }
 double speed() { return vel.dot(fwdW()); }
 double yaw() { WheelVec f = fwdW(); return Math.atan2(f.x, -f.z); }
 /** 车身最低面（驱动单元底面）离地，取四角最小。 */
 double clearance() {
  WheelBodyState b = state(); double c = 99;
  for (WheelVec hp : hullPts) { WheelVec p = b.toWorld(hp); c = Math.min(c, p.y - terrain.h(p.x, p.z)); }
  return c;
 }

 static void out(String scen, String key, double v) { System.out.println("M " + scen + " " + key + " " + v); }

 void common(String s) {
  out(s, "pen", maxPen); out(s, "peakG", peakAccelG); out(s, "upVel", maxUpVel); out(s, "roll", maxRollDeg);
  out(s, "pitch", maxPitchDeg); out(s, "air", maxAirtime); out(s, "liftoffs", liftoffs);
  out(s, "slip", wheelSteps > 0 ? satSteps / wheelSteps : 0);
 }

 static Terrain flat() { return (x, z) -> 63.0; }

 // WD-1：第 i 只轮胎的挂点 / 轮心（世界；轮心 = 挂点沿车身向下伸出 行程 − 压缩）、状态都有限
 double anchorY(int i) { return state().toWorld(anchors[i]).y; }
 WheelVec hub(int i) { WheelBodyState b = state(); return b.toWorld(anchors[i]).addScaled(b.rot().apply(new WheelVec(0, -1, 0)), TRAVEL - last.compression()[i]); }
 boolean finite() { return pos.finite() && vel.finite() && omega.finite() && Double.isFinite(qx + qy + qz + qw); }
 static double wrap(double a) { while (a > Math.PI) a -= 2 * Math.PI; while (a < -Math.PI) a += 2 * Math.PI; return a; }

 // 回放输出：一行 JSON
 static void dump(String name, CarTireSimProbe p, String note, String terrain) {
  StringBuilder sb = new StringBuilder();
  sb.append("R ").append(name).append(" {\"kind\":\"").append(p.kind.id).append("\",\"note\":\"").append(note)
    .append("\",\"terrain\":\"").append(terrain).append("\",\"com\":[").append(p.comShip.x).append(',').append(p.comShip.y).append(',').append(p.comShip.z)
    .append("],\"anchors\":[");
  for (int i = 0; i < 4; i++) { WheelVec a = p.anchors[i]; sb.append(i > 0 ? "," : "").append('[').append(a.x).append(',').append(a.y).append(',').append(a.z).append(']'); }
  sb.append("],\"right\":[false,true,false,true],\"frames\":[");
  for (int i = 0; i < p.rec.size(); i++) {
   double[] f = p.rec.get(i);
   sb.append(i > 0 ? "," : "").append('[');
   for (int j = 0; j < f.length; j++) sb.append(j > 0 ? "," : "").append(String.format(java.util.Locale.ROOT, "%.3f", f[j]));
   sb.append(']');
  }
  sb.append("]}");
  System.out.println(sb);
 }

 public static void main(String[] args) {
  boolean dumping = args.length > 0 && args[0].equals("dump");
  WheelKind[] kinds = {WheelKind.TIRE_SMALL, WheelKind.TIRE_MEDIUM, WheelKind.TIRE_LARGE};
  // 每种轮胎：车身宽（格，含两侧驱动单元）、轴距（格）、两种车重；跌落高度按离地间隙给（小车底盘只离地 0.2 m）
  int[] widths = {3, 3, 4};
  int[] bases = {4, 5, 6};
  double[][] masses = {{1500, 4000}, {3000, 10000}, {10000, 30000}};
  // 小轮胎轮心在驱动单元中心 → 车身只离地 0.2 m：跌落 0.5 m、过 0.2 m 坎（再高车头那一格先碰坎，见任务卡已知限制）
  double[] drops = {0.5, 2.0, 3.0};
  double[] bumps = {0.2, 0.5, 0.5};
  for (int ki = 0; ki < 3; ki++) {
   WheelKind kind = kinds[ki];
   int W = widths[ki], WB = bases[ki];
   double vmax = WheelTuning.driveSpeed(kind, 256);
   for (double m : masses[ki]) {
    String t = kind.id + "_" + (Math.round(m / 100) / 10.0) + "t";
    // A 落地静置：轮离地 0.3 m 释放
    {
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag + 0.3);
     p.measure = true; p.run(1.5);
     p.liftoffs = 0;
     double vrest = 0;
     for (int i = 0; i < 150; i++) p.tick();
     for (int i = 0; i < 60; i++) { p.tick(); vrest = Math.max(vrest, p.vel.length() + p.omega.length()); }
     double sag = 0; for (int k = 0; k < 4; k++) sag += p.last.compression()[k] / 4 / kind.travel;
     // 静载时轮心（画面）在方块中心：hub = 挂点 − (行程 − 压缩)
     double hubErr = 0;
     for (int k = 0; k < 4; k++) hubErr = Math.max(hubErr, Math.abs(p.anchors[k].y - (kind.travel - kind.sag * kind.travel) - (BY + 0.5)));
     out("settle_" + t, "sag", sag); out("settle_" + t, "lateLift", p.liftoffs); out("settle_" + t, "restMotion", vrest);
     out("settle_" + t, "hubErr", hubErr); out("settle_" + t, "clear", p.clearance());
     out("settle_" + t, "visOff", Math.abs(CarTirePose.hubOffsetPx(kind, p.last.compression()[0])));
     p.common("settle_" + t);
    }
    // B 起步到 256 RPM 目标速 + 满刹
    {
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
     p.run(2.0); p.measure = true;
     p.rpm = -256; p.accel = 4.0;  // 车头 −Z、轴 +X：负转速 = 前进（driveSign = −1）
     if (dumping && m == masses[ki][0]) p.rec = new ArrayList<>();
     double t80 = -1, top = 0;
     for (int i = 0; i < 60 * 14; i++) { p.tick(); top = Math.max(top, p.speed()); if (t80 < 0 && p.speed() >= 0.8 * vmax) t80 = i * DT; }
     out("accel_" + t, "t80", t80 < 0 ? 99 : t80); out("accel_" + t, "top", top); out("accel_" + t, "topRel", top / vmax);
     p.common("accel_" + t);
     p.maxPitchDeg = 0; p.liftoffs = 0; p.satSteps = 0; p.wheelSteps = 0;
     double v0 = p.speed(); WheelVec start = p.pos;
     p.rpm = 0; p.accel = 0; p.brake = 1;
     int guard = 0;
     while (p.speed() > 0.3 && guard++ < 60 * 20) p.tick();
     p.run(1.0);
     out("brake_" + t, "dist", p.pos.sub(start).length()); out("brake_" + t, "ideal", v0 * v0 / (2 * WheelTuning.MU * WheelTuning.G));
     p.common("brake_" + t);
     if (p.rec != null) dump("drive_" + kind.id, p, "256 RPM 起步 → 满刹", "flat");
    }
    // 倒车：正转速 = 后退
    {
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
     p.run(2.0); p.rpm = 64; p.accel = 2.0; p.run(6.0);
     out("reverse_" + t, "vRel", p.speed() / WheelTuning.driveSpeed(kind, -64));
    }
    // C 10 m/s 稳态满舵
    {
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
     p.run(2.0); p.vel = new WheelVec(0, 0, -10); p.measure = true;
     p.rpm = -10 / kind.speedPerRpm; p.accel = 2.0; p.steerIn = 1;
     if (dumping && m == masses[ki][0]) p.rec = new ArrayList<>();
     double turned = 0, prev = p.yaw();
     for (int i = 0; i < 360; i++) { p.tick(); double y = p.yaw(); double d = y - prev; if (d > Math.PI) d -= 2 * Math.PI; if (d < -Math.PI) d += 2 * Math.PI; turned += d; prev = y; }
     out("turn_" + t, "turned", Math.abs(turned)); out("turn_" + t, "latG", p.maxLatG); out("turn_" + t, "rightTurn", turned > 0 ? 1 : 0);
     p.common("turn_" + t);
     if (p.rec != null) dump("turn_" + kind.id, p, "10 m/s 右满舵", "flat");
    }
    // C' 15 m/s 蛇行（每 1.2 s 换向满舵）
    {
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
     p.run(2.0); p.vel = new WheelVec(0, 0, -15); p.measure = true;
     p.rpm = -15 / kind.speedPerRpm; p.accel = 2.0;
     for (int k = 0; k < 6; k++) { p.steerIn = (k % 2 == 0) ? 1 : -1; p.run(1.2); }
     out("slalom_" + t, "vEnd", p.speed());
     p.common("slalom_" + t);
    }
    // D 10 m/s 过坎（中 / 大 0.5 m 半砖，小 0.2 m），6 m 长
    {
     double bh = bumps[ki];
     Terrain bump = (x, z) -> (z < -30 && z > -36) ? 63.0 + bh : 63.0;
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, bump, kind.travel * kind.sag);
     p.run(2.0); p.vel = new WheelVec(0, 0, -10); p.measure = true;
     p.rpm = -10 / kind.speedPerRpm; p.accel = 2.0;
     p.run(6.0);
     out("bump_" + t, "vEnd", p.speed());
     p.common("bump_" + t);
    }
    // D' 1 格台阶（台阶辅助），6 m/s：中 / 大轮胎
    if (kind != WheelKind.TIRE_SMALL) {
     Terrain stepT = (x, z) -> z < -20 ? 64.0 : 63.0;
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, stepT, kind.travel * kind.sag);
     p.run(2.0); p.vel = new WheelVec(0, 0, -6); p.measure = true;
     p.rpm = -6 / kind.speedPerRpm; p.accel = 4.0;
     if (dumping && m == masses[ki][0]) p.rec = new ArrayList<>();
     double minV = 99;
     for (int i = 0; i < 60 * 7; i++) { p.tick(); if (-p.pos.z > 14 && -p.pos.z < 26) minV = Math.min(minV, p.speed()); }
     out("step1_" + t, "up", -p.pos.z > 28 && p.clearance() > 0 && p.pos.y > 64.0 ? 1 : 0); out("step1_" + t, "minV", minV);
     p.common("step1_" + t);
     if (p.rec != null) dump("step_" + kind.id, p, "6 m/s 上 1 格台阶（台阶辅助）", "step");
    }
    // F 跌落（小 0.5 m / 中 2 m / 大 3 m）
    {
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), drops[ki] + kind.travel * kind.sag);
     p.measure = true;
     double restY = p.pos.y - drops[ki];
     boolean touched = false; double rebound = 0;
     for (int i = 0; i < 60 * 6; i++) {
      p.tick();
      if (!touched && p.last.contacts() > 0) touched = true;
      if (touched && p.vel.y > 0) rebound = Math.max(rebound, p.pos.y - restY);
     }
     out("drop_" + t, "rebound", rebound);
     p.common("drop_" + t);
    }
    // E 楼梯坡（每 1 m 升 0.5 m ≈ 26.6°），5 m/s 起爬
    {
     Terrain stairs = (x, z) -> { double d = -z - 8; if (d < 0) return 63.0; if (d >= 10) return 68.0; return 63.0 + 0.5 * Math.floor(d + 1); };
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, stairs, kind.travel * kind.sag);
     p.run(2.0); p.vel = new WheelVec(0, 0, -5); p.measure = true;
     p.rpm = -Math.min(256, 12 / kind.speedPerRpm); p.accel = 6.0;
     double minV = 99; boolean crest = false;
     for (int i = 0; i < 60 * 14; i++) { p.tick(); double d = -p.pos.z - 8 - (WB + 1) / 2.0; if (d > 1 && d < 9) minV = Math.min(minV, p.speed()); if (d > 12) { crest = true; break; } }
     out("climb_" + t, "crest", crest ? 1 : 0); out("climb_" + t, "minV", minV);
     p.common("climb_" + t);
    }
    // E' 驻坡：停在楼梯坡中段，红石满刹 5 s
    {
     Terrain stairs = (x, z) -> 63.0 + 0.5 * Math.floor(-z + 1);
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, stairs, kind.travel * kind.sag + 2.0);
     double a = Math.atan(0.5);
     p.qx = Math.sin(a / 2); p.qw = Math.cos(a / 2);
     p.brake = 1;
     p.run(4.0);
     WheelVec start = p.pos; p.measure = true;
     for (int i = 0; i < 300; i++) p.tick();
     out("hold_" + t, "drift", p.pos.sub(start).length());
    }
    // G 高速过连续 0.25 m 小坎：min(20, 极速) m/s
    {
     double v = Math.min(20, 0.95 * vmax);
     Terrain rough = (x, z) -> { double d = -z; if (d > 20 && d < 140 && ((int) Math.floor(d / 6)) % 2 == 0 && (d % 6) < 1.5) return 63.25; return 63.0; };
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, rough, kind.travel * kind.sag);
     p.run(2.0); p.vel = new WheelVec(0, 0, -v); p.measure = true;
     p.rpm = -v / kind.speedPerRpm; p.accel = 4.0;
     p.run(6.0);
     out("highspeed_" + t, "vEnd", p.speed() / v);
     p.common("highspeed_" + t);
    }
    // H 平地停车抖动
    {
     CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
     p.run(4.0);
     double sum = 0; for (int i = 0; i < 300; i++) { p.tick(); sum += p.vel.dot(p.vel) + p.omega.dot(p.omega); }
     out("jitter_" + t, "rms", Math.sqrt(sum / 300));
    }
   }
   // WD-1 爆胎 / 打飞（较轻那档车重；右前轮 = 下标 1，在车右侧 +X；台架用字面 32 / 4 置位）
   {
    double m = masses[ki][0];
    String t = kind.id;
    // 静止爆一只胎：轮心离地 = 0.75 r ± 1 cm、该角下沉 ≥ 0.5 · r · (1 − 0.75)、向爆胎侧（右）侧倾 > 0
    CarTireSimProbe p = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
    p.run(4.0);
    double y0 = p.anchorY(1), h0 = p.hub(1).y - 63.0;
    p.flags[1] = 32; p.refresh();
    p.run(4.0);
    double h = p.hub(1).y - 63.0;
    out("flatRest_" + t, "hubIntact", h0 / kind.radius); out("flatRest_" + t, "hubRel", h / kind.radius);
    out("flatRest_" + t, "hubErr", Math.abs(h - 0.75 * kind.radius));
    out("flatRest_" + t, "sinkRel", (y0 - p.anchorY(1)) / (kind.radius * (1 - 0.75))); out("flatRest_" + t, "rollToFlat", -p.rollPitchDeg()[0]);
    out("flatRest_" + t, "finite", p.finite() ? 1 : 0);
    // 舵 0、10 m/s 直驶 10 s：偏航 ≥ 0.5° 且朝爆胎侧（右转 = yaw 增大）；完好对照只记数
    double rpm10 = -10.0 / (kind.speedPerRpm);  // 车头 −Z、轴 +X：负转速 = 前进
    for (int f = 0; f < 2; f++) {
     CarTireSimProbe q = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
     q.run(3.0);
     if (f == 1) q.flags[1] = 32;  // 完好对照同一时间线（同样再走 1 s）
     q.refresh(); q.run(1.0);
     q.vel = new WheelVec(0, 0, -10); q.rpm = rpm10; q.accel = 2.0; q.steerIn = 0;
     double prev = q.yaw(), turned = 0;
     for (int i = 0; i < 600; i++) { q.tick(); double y = q.yaw(); turned += wrap(y - prev); prev = y; }
     String sc = (f == 1 ? "flatDrive_" : "info_intactDrive_") + t;
     out(sc, "yawToFlat", Math.toDegrees(turned)); out(sc, "vEnd", q.speed());
     if (f == 1) out(sc, "finite", q.finite() ? 1 : 0);
    }
    // 同速（5 m/s）不驱动不刹车滑行 4 s：爆胎的距离比完好短
    double[] dist = new double[2];
    for (int f = 0; f < 2; f++) {
     CarTireSimProbe q = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
     q.run(3.0);
     if (f == 1) q.flags[1] = 32;  // 完好对照同一时间线（同样再走 1 s）
     q.refresh(); q.run(1.0);
     q.vel = new WheelVec(0, 0, -5);
     WheelVec s0 = q.pos;
     q.run(4.0);
     dist[f] = Math.hypot(q.pos.x - s0.x, q.pos.z - s0.z);
    }
    out("flatCoast_" + t, "intact", dist[0]); out("flatCoast_" + t, "flat", dist[1]); out("flatCoast_" + t, "ratio", dist[1] / dist[0]);
    // 静止打飞一只（字面 4 = 不接地）：那角落下、无 NaN、不弹起（落到最低以后再弹到最终停住位置之上的高度 ≤ 落差 10%）
    CarTireSimProbe g = new CarTireSimProbe(kind, m, W, WB, flat(), kind.travel * kind.sag);
    g.run(4.0);
    double gy0 = g.anchorY(1), up = 0; boolean ok = true;
    g.flags[1] = 4; g.refresh();
    double down = 0, low = gy0, highAfterLow = gy0;
    for (int i = 0; i < 240; i++) {
     g.tick(); ok &= g.finite();
     double vy = g.state().pointVelocity(g.state().toWorld(g.anchors[1])).y, cy = g.anchorY(1);
     up = Math.max(up, vy); down = Math.max(down, -vy);
     if (cy < low) { low = cy; highAfterLow = cy; } else highAfterLow = Math.max(highAfterLow, cy);
    }
    double rebound = highAfterLow - g.anchorY(1);  // 落到最低以后再弹到最终停住位置之上的高度
    out("goneRest_" + t, "drop", gy0 - g.anchorY(1)); out("goneRest_" + t, "cornerUp", up); out("goneRest_" + t, "cornerDown", down);
    out("goneRest_" + t, "rebound", rebound); out("goneRest_" + t, "reboundRel", rebound / Math.max(1e-6, gy0 - g.anchorY(1)));
    out("goneRest_" + t, "finite", ok ? 1 : 0);
    out("goneRest_" + t, "clearBefore", p.clearance());
   }
   // 直驱：256 RPM 目标地速 = 2πr/60 × 256；0 RPM 不驱动
   out("direct_" + kind.id, "v256", WheelTuning.driveSpeed(kind, 256) / (2 * Math.PI * kind.radius / 60 * 256));
   out("direct_" + kind.id, "zeroFree", Double.isNaN(WheelTuning.driveSpeed(kind, 0)) ? 1 : 0);
   // 静载轮心 = 方块中心（挂点高）；轮心外移 = anchorSide
   out("mount_" + kind.id, "hubCentre", Math.abs(kind.anchorY - CarTireMount.staticHubDrop(kind) - 0.5));
   WheelVec a = CarTireMount.anchor(10, 64, 20, new WheelVec(1, 0, 0), kind);
   out("mount_" + kind.id, "sideErr", Math.abs(a.x - 10.5 - kind.anchorSide) + Math.abs(a.z - 20.5));
   // 应力：随半径线性（扭矩 = 质量份额 × 加速度 × 半径）
   out("stress_" + kind.id, "perR", WheelTuning.stressImpact(kind, 2500, 2.0) / kind.radius);
   // 画面姿态：静载托架居中、压到顶夹在滑槽、弹簧上下互补
   CarTirePose s0 = CarTirePose.of(kind, kind.sag * kind.travel, 0, 0, true);
   CarTirePose s1 = CarTirePose.of(kind, kind.travel, 0, 0, true);
   CarTirePose s2 = CarTirePose.of(kind, 0, 0, 0, true);
   out("pose_" + kind.id, "static", Math.abs(s0.carrierPosY) + Math.abs(s0.springUpScaleY - 1) + Math.abs(s0.springLowScaleY - 1));
   out("pose_" + kind.id, "clampTop", Math.abs(s1.carrierPosY - CarTirePose.SLOT_PX) + Math.abs(s1.springUpScaleY));
   out("pose_" + kind.id, "droop", Math.abs(s2.carrierPosY + kind.sag * kind.travel * 16));
   out("pose_" + kind.id, "springSum", Math.abs(s2.springUpScaleY + s2.springLowScaleY - 2));
  }
  // VW-4 轻木板小车（截图：四角轮胎 + 木板，2×2 / 3×3 格、0.4 / 0.9 t）× VS 物理步长 1/60、1/30、1/20：
  // 撞一下后停稳不抖不溜；推一下（不驱动不刹车）滚阻把车停住
  {
   int[][] lays = {{2, 1}, {3, 2}};
   double[] ms = {400, 900};
   double[] dts = {1.0 / 60, 1.0 / 30, 1.0 / 20};
   for (WheelKind kind : kinds) for (int li = 0; li < 2; li++) for (double dt : dts) {
    String t = "plank_" + kind.id + "_" + lays[li][0] + "x" + (lays[li][1] + 1) + "_dt" + Math.round(1 / dt);
    DT = dt;
    CarTireSimProbe p = new CarTireSimProbe(kind, ms[li], lays[li][0], lays[li][1], flat(), kind.travel * kind.sag + 0.1);
    p.run(3.0);
    p.omega = p.omega.add(new WheelVec(0.2, 0.3, 0.15)); p.vel = p.vel.add(new WheelVec(0.3, 0.1, 0.2));
    p.run(2.0);
    WheelVec start = p.pos;
    double motion = 0, bounce = 0, y0 = p.pos.y;
    p.measure = true;
    int n = (int) Math.round(10.0 / DT);
    for (int i = 0; i < n; i++) {
     p.tick();
     if (i == n / 2) p.liftoffs = 0;
     if (i >= n / 2) { motion = Math.max(motion, p.vel.length() + p.omega.length()); bounce = Math.max(bounce, Math.abs(p.pos.y - y0)); }
    }
    out(t, "restMotion", motion);
    out(t, "lateLift", p.liftoffs);
    out(t, "drift", new WheelVec(p.pos.x - start.x, 0, p.pos.z - start.z).length());
    // 推一下：0.5 m/s 向前、不驱动不刹车 → 滚阻停住（原式 0.05 m/s 以下不作用，一直溜）
    CarTireSimProbe q = new CarTireSimProbe(kind, ms[li], lays[li][0], lays[li][1], flat(), kind.travel * kind.sag);
    q.run(3.0);
    q.vel = q.vel.add(q.fwdW().mul(0.5));
    q.run(8.0);
    WheelVec s0 = q.pos;
    q.run(5.0);
    out(t, "creep", new WheelVec(q.pos.x - s0.x, 0, q.pos.z - s0.z).length());
   }
   DT = 1.0 / 60;
  }
  // Create 方向一致性：4 个车头 × 左右两侧，接地按目标地速滚动时，画面轮子绕世界的角速度 = 传动杆角速度（同向同大小）
  {
   int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};  // 北 东 南 西
   double[] yawDeg = {0, 270, 180, 90};                // GeoBlockRenderer.rotateBlock：N 0 / E 270 / S 180 / W 90（绕 +Y）
   double worst = 0, sameShaft = 0;
   WheelKind kind = WheelKind.TIRE_MEDIUM;
   double rpm = 60, s = rpm * 2 * Math.PI / 60;
   for (int f = 0; f < 4; f++) {
    WheelVec fwd = new WheelVec(dirs[f][0], 0, dirs[f][1]);
    int[] cw = dirs[(f + 1) % 4];
    // 转轴 = 车头顺时针方向所在轴；正方向 = 该轴的正向
    WheelVec axisPos = new WheelVec(Math.abs(cw[0]), 0, Math.abs(cw[1]));
    double v = WheelTuning.driveSpeed(kind, rpm * CarTireMount.driveSign(axisPos, fwd));
    double[] vs = new double[2];
    for (int side = 0; side < 2; side++) {
     boolean right = side == 1;
     vs[side] = v;
     double spinRate = v / kind.radius;  // 客户端：spin += roll / r × dt
     double rotX = CarTirePose.of(kind, 0.21, 0, spinRate, right).wheelRotX;  // 1 s 后
     int mf = right ? f : (f + 2) % 4;  // 模型车头：右侧 = 车头，左侧 = 反向
     double th = Math.toRadians(yawDeg[mf]);
     WheelVec modelX = new WheelVec(Math.cos(th), 0, -Math.sin(th));
     WheelVec visual = modelX.mul(rotX);
     WheelVec shaft = axisPos.mul(s);
     worst = Math.max(worst, visual.sub(shaft).length());
    }
    sameShaft = Math.max(sameShaft, Math.abs(vs[0] - vs[1]));
    // 前进需要的转速符号：沿车头真实滚动方向 = 轴正向 × 上
    double roll = axisPos.cross(WheelVec.UP).dot(fwd) * s * kind.radius;
    worst = Math.max(worst, Math.abs(roll - v));
   }
   out("create", "visualVsShaft", worst);
   out("create", "sameShaftSides", sameShaft);
  }
  System.out.println("DONE");
 }
}
'''

PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe",
        "WheelGround", "WheelKind", "WheelCommand", "WheelControls", "WheelControlBus", "GearSequencer", "LandingGearPose",
        "WheelSpec", "WheelTune", "WheelBodyState", "WheelStepResult", "WheelVehicleSolver", "TrackGearbox", "TrackPose", "TrackBogie", "CarTireMount", "CarTirePose"]

# (场景前缀, 指标, 比较, 阈值, 中文说明)；门限同标准车轮（test_vs_wheel_sim），按轮胎尺寸给的单独注明
GATES = [
    ("settle_", "lateLift", "<=", 0, "落地 1.5 s 后无轮子离地（不弹跳）"),
    ("settle_", "sag", "range", (0.25, 0.45), "静态下沉 25%–45% 行程（自动标定）"),
    ("settle_", "restMotion", "<=", 0.05, "静置后速度+角速度 <0.05"),
    ("settle_", "pen", "<=", 0.0, "落地不穿地（车体不碰地）"),
    ("settle_", "hubErr", "<=", 1e-9, "静载轮心正在驱动单元中心（与传动杆同高）"),
    ("settle_", "visOff", "<=", 0.5, "静置时画面托架离中心 ≤0.5 px"),
    ("accel_", "t80", "<=", 12.0, "0→80% 极速 ≤12 s（4 m/s²）"),
    ("accel_", "topRel", "range", (0.97, 1.03), "极速 = 256 RPM 直驱地速 ±3%"),
    ("accel_", "liftoffs", "<=", 0, "加速中无轮离地"),
    ("accel_", "slip", "<=", 0.05, "加速打滑率 ≤5%"),
    ("brake_", "dist", "ratio_le", ("ideal", 1.30), "刹车距离 ≤ 理想(μg)×1.3"),
    ("brake_", "pitch", "<=", 6.0, "刹车点头 ≤6°"),
    ("brake_", "liftoffs", "<=", 0, "刹车无轮离地"),
    ("reverse_", "vRel", "range", (0.95, 1.05), "正转速 = 倒车（方向按真实滚动）"),
    ("turn_", "roll", "<=", 10.0, "10 m/s 满舵侧倾 ≤10°"),
    ("turn_", "liftoffs", "<=", 0, "转弯无轮离地（不翻）"),
    ("turn_", "turned", ">=", 1.0, "6 s 转过 ≥1 rad（前轮转得动）"),
    ("turn_", "rightTurn", ">=", 1, "红石右转 → 车往右转"),
    ("turn_", "latG", "<=", 1.0, "侧向加速度峰值 ≤μg"),
    ("slalom_", "roll", "<=", 15.0, "15 m/s 蛇行侧倾 ≤15°"),
    ("slalom_", "liftoffs", "<=", 0, "蛇行无轮离地"),
    ("bump_", "air", "<=", 0.15, "10 m/s 过坎（中 / 大 0.5 m、小 0.2 m）腾空 ≤0.15 s"),
    ("bump_", "pen", "<=", 0.05, "过坎车身擦地 ≤5 cm"),
    ("bump_", "peakG", "<=", 5.0, "过坎峰值加速度 ≤5 g"),
    ("bump_", "vEnd", ">=", 6.0, "过坎后仍 ≥6 m/s"),
    ("step1_", "up", ">=", 1, "中 / 大：6 m/s 开上 1 格台阶"),
    ("step1_", "minV", ">=", 2.0, "上台阶最低速度 ≥2 m/s"),
    ("step1_", "air", "<=", 0.25, "上台阶腾空 ≤0.25 s"),
    ("step1_", "upVel", "<=", 3.0, "上台阶竖直速度 ≤3 m/s"),
    ("drop_", "rebound", "<=", 0.30, "跌落（小 0.5 / 中 2 / 大 3 m）回弹 ≤0.3 m"),
    ("drop_", "pen", "<=", 0.10, "跌落穿地 ≤10 cm"),
    ("drop_", "peakG", "<=", 10.5, "跌落峰值 ≤10.5 g（全车封顶 10 g）"),
    ("climb_", "crest", ">=", 1, "26.6° 楼梯坡爬上坡顶"),
    ("climb_", "minV", ">=", 1.0, "爬坡最低速度 ≥1 m/s"),
    ("hold_", "drift", "<=", 0.05, "驻坡 5 s 溜车 ≤5 cm"),
    ("highspeed_", "air", "<=", 0.20, "高速过连续 0.25 m 小坎腾空 ≤0.2 s"),
    ("highspeed_", "upVel", "<=", 2.0, "高速竖直上抛速度 ≤2 m/s（不起飞）"),
    ("highspeed_", "pitch", "<=", 10.0, "高速俯仰 ≤10°"),
    ("highspeed_", "vEnd", ">=", 0.9, "高速过坎后保持 ≥90% 速度"),
    ("jitter_", "rms", "<=", 0.005, "平地停车抖动 RMS ≤0.005"),
    ("plank_", "restMotion", "<=", 0.01, "VW-4 轻木板小车 × 物理步长 1/60–1/20：撞一下 5 s 后速度+角速度 ≤0.01（不蹦不抖）"),
    ("plank_", "lateLift", "<=", 0, "VW-4 撞一下 5 s 后无轮离地"),
    ("plank_", "drift", "<=", 0.05, "VW-4 撞一下后 10 s 溜动 ≤5 cm"),
    ("plank_", "creep", "<=", 0.01, "VW-4 推 0.5 m/s、不驱动不刹车：8 s 后 5 s 内溜动 ≤1 cm（滚阻停住）"),
    ("direct_", "v256", "range", (0.999999, 1.000001), "直驱：256 RPM 地速 = 2πr/60 × 256"),
    ("direct_", "zeroFree", ">=", 1, "0 RPM = 不驱动（自由滚动）"),
    ("mount_", "hubCentre", "<=", 1e-12, "挂点高 − 静载轮心下沉 = 方块中心"),
    ("mount_", "sideErr", "<=", 1e-12, "挂点沿外侧偏 anchorSide、前后不偏"),
    ("stress_", "perR", "range", (4.99, 5.01), "应力 = 质量份额 × 加速度 × 半径 / 500 × 0.5（2.5 t、2 m/s²：每 m 半径 5 SU/RPM；11-02 减半，11-10 车轮再减半）"),
    ("pose_", "static", "<=", 1e-12, "静载画面：托架居中、弹簧原长"),
    ("pose_", "clampTop", "<=", 1e-12, "压缩到顶：托架夹在滑槽顶、上弹簧压扁"),
    ("pose_", "droop", "<=", 1e-12, "离地：托架下垂 = 静载压缩"),
    ("pose_", "springSum", "<=", 1e-12, "上下弹簧长度互补"),
    ("create", "visualVsShaft", "<=", 1e-9, "4 朝向 × 左右：画面轮子角速度 = Create 传动杆角速度"),
    ("create", "sameShaftSides", "<=", 1e-12, "同一根横轴两端的左右轮胎目标地速相同"),
    # WD-1 爆胎 / 打飞（台架字面 32 / 4；旧码忽略 32 → 爆胎门红）
    ("flatRest_", "hubErr", "<=", 0.01, "WD-1 静止爆胎：爆胎轮轮心离地 = 0.75 r ± 1 cm"),
    ("flatRest_", "sinkRel", ">=", 0.5, "WD-1 静止爆胎：该角车身下沉 ≥ 0.5 · r · (1 − 0.75)"),
    ("flatRest_", "rollToFlat", ">", 0.0, "WD-1 静止爆胎：向爆胎侧侧倾 > 0"),
    ("flatRest_", "finite", ">=", 1, "WD-1 静止爆胎：无 NaN"),
    ("flatDrive_", "yawToFlat", ">=", 0.5, "WD-1 舵 0、10 m/s 直驶 10 s：偏航 ≥ 0.5° 且朝爆胎侧"),
    ("flatDrive_", "finite", ">=", 1, "WD-1 爆胎直驶：无 NaN"),
    ("flatCoast_", "ratio", "<", 1.0, "WD-1 同速滑行 4 s：爆胎距离比完好短"),
    ("goneRest_", "drop", ">=", 0.1, "WD-1 打飞一只：那角落下（≥ 0.1 m，落到驱动单元上）"),
    ("goneRest_", "reboundRel", "<=", 0.1, "WD-1 打飞一只：那角不弹起（落到底以后弹回到最终停住位置之上 ≤ 落差 10%）"),
    ("goneRest_", "finite", ">=", 1, "WD-1 打飞一只：无 NaN"),
]


def check(metrics):
    fails, rows = [], []
    for prefix, key, op, thr, label in GATES:
        scen = sorted(s for s in metrics if (s == prefix or (prefix.endswith("_") and s.startswith(prefix))))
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
            elif op == "<":
                ok, shown = v < thr, f"{v:.4g} < {thr}"
            elif op == ">":
                ok, shown = v > thr, f"{v:.4g} > {thr}"
            elif op == ">=":
                ok, shown = v >= thr, f"{v:.4g} ≥ {thr}"
            elif op == "range":
                ok, shown = thr[0] <= v <= thr[1], f"{v:.4g} ∈ [{thr[0]}, {thr[1]}]"
            else:
                ref = m[thr[0]] * thr[1]
                ok, shown = v <= ref, f"{v:.4g} ≤ {ref:.4g}"
            rows.append((ok, s, key, shown, label))
            if not ok:
                fails.append(f"{s}.{key}: {shown} ({label})")
    return rows, fails


def static_checks(repo):
    """接线不变量：方块只在内侧面接轴、转轴垂直车头、红石映射、挂点 / 驱动走 CarTireMount、注册与资源齐全、纯类不引 MC。"""
    src = repo / "src/main/java/com/yourname/radaraddon"
    res = repo / "src/main/resources"
    wheel = src / "vehicle/wheel"
    blk = (wheel / "CarTireBlock.java").read_text(encoding="utf-8")
    be = (wheel / "CarTireBlockEntity.java").read_text(encoding="utf-8")
    base = (wheel / "WheelBlockEntityBase.java").read_text(encoding="utf-8")
    solver = (wheel / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    rend = (src / "client/CarTireRenderer.java").read_text(encoding="utf-8")
    mod = (src / "RadarAddonMod.java").read_text(encoding="utf-8")
    client = (src / "client/screen/ClientSetup.java").read_text(encoding="utf-8")
    ids = ("car_tire_small", "car_tire_medium", "car_tire_large")
    checks = [
        ("shaft only on the inner face", "return face == inboard(state);" in blk),
        ("rotation axis perpendicular to the heading", "state.getValue(FACING).getClockWise().getAxis()" in blk),
        ("block keeps FACING + side, Create kinetic block", "HorizontalDirectionalBlock.FACING" in blk and 'EnumProperty.create("side", TireSide.class)' in blk
            and "extends KineticBlock" in blk),
        ("mirror swaps side", "state.getValue(SIDE).opposite()" in blk.split("public BlockState mirror", 1)[1]),
        ("BE anchors / drive sign via CarTireMount", "CarTireMount.anchor(" in be and "CarTireMount.driveSign(" in be),
        ("BE redstone: back brake, front steers toward own side, never retract",
         "bus.post(key, gameTime, 0, signal(facing.getOpposite()), right ? 0 : turn, right ? turn : 0)" in be),
        ("base routes anchor / drive sign / redstone through hooks", "anchorShip(kind, forward)" in base
            and "getSpeed() * driveSign()" in base and "postControls(ind.bus(), key, gameTime, facing)" in base),
        ("solver steers car tyres by the front-40% rule", "kind().frontSteer()" in solver and "k.frontSteer()" in solver),
        ("renderer: Create SHAFT_HALF toward the inner face", "AllPartialModels.SHAFT_HALF" in rend and "CarTireBlock.inboard(state)" in rend
            and "renderRotatingBuffer" in rend),
        ("renderer drives bones from CarTirePose", all(b in rend for b in ('"carrier"', '"spring_u"', '"spring_l"', '"steer"', '"wheel"'))),
        ("registry: 3 blocks + 3 items + BE car_tire", all(mod.count(f'"{i}"') == 2 for i in ids) and mod.count('"car_tire"') == 1),
        ("client renderer registered", "CarTireRenderer::new" in client),
        ("pure classes import no MC/VS/Create", all("import net.minecraft" not in (wheel / f"{n}.java").read_text(encoding="utf-8")
                                                    and "org.valkyrienskies" not in (wheel / f"{n}.java").read_text(encoding="utf-8")
                                                    and "simibubi" not in (wheel / f"{n}.java").read_text(encoding="utf-8") for n in PURE)),
        ("resources: blockstate / item model / loot / geo per size", all(
            (res / f"assets/radaraddon/blockstates/{i}.json").is_file() and (res / f"assets/radaraddon/models/item/{i}.json").is_file()
            and (res / f"data/radaraddon/loot_tables/blocks/{i}.json").is_file() and (res / f"assets/radaraddon/geo/{i}.geo.json").is_file()
            for i in ids)),
        ("shared casing model + texture + animation", (res / "assets/radaraddon/models/block/car_tire_unit.json").is_file()
            and (res / "assets/radaraddon/textures/block/car_tire.png").is_file()
            and (res / "assets/radaraddon/animations/car_tire.animation.json").is_file()),
        ("lang en/zh", all(all(f'"block.radaraddon.{i}"' in (res / f"assets/radaraddon/lang/{l}.json").read_text(encoding="utf-8") for i in ids)
                           and '"radaraddon.car_tire.goggle.faces"' in (res / f"assets/radaraddon/lang/{l}.json").read_text(encoding="utf-8")
                           for l in ("en_us", "zh_cn"))),
    ]
    return [(ok, "static", name) for name, ok in checks]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk")
    parser.add_argument("--verbose", action="store_true")
    parser.add_argument("--dump", help="把回放写到这个 JSON（art/car_tire/preview/replays.json）")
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
    with tempfile.TemporaryDirectory(prefix="radar-tire-sim-") as folder:
        harness = Path(folder) / "CarTireSimProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        cmd = [java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.CarTireSimProbe"] + (["dump"] if args.dump else [])
        out = subprocess.run(cmd, check=True, capture_output=True, text=True).stdout
        compiled = Path(folder) / "com/yourname/radaraddon/vehicle/wheel"
        nested = [c.name for c in compiled.glob("*$*.class") if not c.name.startswith("CarTireSimProbe")]
    metrics, replays = {}, {}
    for line in out.splitlines():
        parts = line.split()
        if len(parts) == 4 and parts[0] == "M":
            metrics.setdefault(parts[1], {})[parts[2]] = float(parts[3])
        elif line.startswith("R "):
            name, body = line[2:].split(" ", 1)
            replays[name] = json.loads(body)
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        sys.exit(1)
    rows, fails = check(metrics)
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
