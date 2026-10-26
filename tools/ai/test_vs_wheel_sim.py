"""VW-0 标准车轮离线物理仿真（无 Minecraft / 无 VS）。

编译生产代码 `vehicle/wheel/*`（纯 Java）+ 本文件内的 6 自由度刚体台架：
- 物理 60 Hz 显式积分（与 VS 2.3 每子步收力后积分同形），地形条带 20 Hz 采样（与游戏主线程同频）；
- 车体碰到地面时用罚函数接住，记"穿地深度"；
- 场景：落地静置、起步/刹车、转弯/蛇行、过坎、楼梯坡爬坡/驻坡、3 m 跌落、20 m/s 过连续小坎，
  2 t / 10 t / 60 t 三种质量各跑一遍（自动标定后应同样不弹跳）。

Run: python tools/ai/test_vs_wheel_sim.py [--jdk <JDK directory>] [--verbose]
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class WheelSimProbe {
 interface Terrain { double h(double x, double z); }

 static final double DT = 1.0 / 60.0;
 static final double R = WheelTuning.STD_RADIUS, TRAVEL = WheelTuning.STD_TRAVEL;

 // ---- 车体 ----
 double mass, ix, iy, iz;
 WheelVec pos, vel = WheelVec.ZERO, omega = WheelVec.ZERO;
 double qx = 0, qy = 0, qz = 0, qw = 1;
 WheelVec comShip;
 WheelSpec[] specs;
 WheelVec[] anchors;
 WheelVec[] hullPts;
 WheelVehicleSolver solver = new WheelVehicleSolver();
 Terrain terrain;
 long step = 0;
 WheelInput input = WheelInput.NEUTRAL;
 WheelStepResult last;
 // 对照组：常见写法——脚下单点 20 Hz 刷新、固定刚度（按 10 t 调）、侧向/制动一步清零、无封顶
 boolean naive = false;
 double[] naiveGround = new double[4];

 // ---- 指标 ----
 double maxPen = 0, peakAccelG = 0, maxUpVel = 0, maxRollDeg = 0, maxPitchDeg = 0, maxLatG = 0;
 double airtime = 0, maxAirtime = 0, satSteps = 0, wheelSteps = 0, demand = 0, deliver = 0;
 int liftoffs = 0;
 boolean[] wasOn;
 boolean measure = false;

 WheelSimProbe(double mass, double comForward, Terrain terrain, double startY) {
  this.mass = mass; this.terrain = terrain;
  double w = 3, h = 2, l = 5;
  ix = mass / 12 * (h * h + l * l); iy = mass / 12 * (w * w + l * l); iz = mass / 12 * (w * w + h * h);
  comShip = new WheelVec(0.5, 64.6, 0.5 - comForward); // forward = -Z
  anchors = new WheelVec[]{ new WheelVec(-0.5, 64, -1.5), new WheelVec(1.5, 64, -1.5),
                            new WheelVec(-0.5, 64, 2.5), new WheelVec(1.5, 64, 2.5) };
  // 车体底面 = 挂点所在方块的底面（y = 63.5），轮子装在四角，3×5 网格
  List<WheelVec> pts = new ArrayList<>();
  for (int i = 0; i <= 2; i++) for (int k = 0; k <= 4; k++) pts.add(new WheelVec(-0.5 + i * 1.0, 63.5, -1.5 + k * 1.0));
  hullPts = pts.toArray(new WheelVec[0]);
  pos = new WheelVec(0, startY, 0);
  specs = new WheelSpec[anchors.length];
  wasOn = new boolean[anchors.length];
  refresh();
 }

 WheelFrame rot() { return WheelFrame.fromQuaternion(qx, qy, qz, qw); }
 WheelBodyState state() { return new WheelBodyState(pos, comShip, rot(), vel, omega, mass); }
 long nanos() { return Math.round(step * DT * 1e9); }

 void refresh() {
  WheelBodyState b = state();
  for (int i = 0; i < anchors.length; i++) { WheelVec a = b.toWorld(anchors[i]); naiveGround[i] = terrain.h(a.x, a.z); }
  WheelVec fwd = b.rot().apply(new WheelVec(0, 0, -1));
  WheelHeightProbe probe = (x, z, top, bottom) -> { double g = terrain.h(x, z); return g >= bottom ? Math.min(g, Math.ceil(top)) : Double.NaN; };
  for (int i = 0; i < anchors.length; i++) {
   WheelVec a = b.toWorld(anchors[i]);
   WheelGround g = WheelGround.sample(probe, a, fwd, b.pointVelocity(a).dot(fwd), R, TRAVEL, nanos());
   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), R, TRAVEL, true, g, false, nanos());
  }
 }

 double[] rollPitchDeg() {
  WheelFrame f = rot();
  WheelVec up = f.apply(WheelVec.UP), right = f.apply(new WheelVec(1, 0, 0)), fwd = f.apply(new WheelVec(0, 0, -1));
  return new double[]{ Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, right.y)))), Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, fwd.y)))) };
 }

 void tick() {
  if (step % 3 == 0) refresh();
  WheelBodyState b = state();
  WheelStepResult r = naive ? naiveStep(b) : solver.step(b, specs, input, DT, nanos());
  last = r;
  WheelVec f = r.force(), t = r.torque();
  WheelVec contactF = f;
  // 车体罚函数（代表 VS 体素碰撞），记穿地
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
  // 角动量：世界系惯量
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
  step++;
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
   demand += r.demandDrive(); deliver += r.deliverDrive();
   for (int i = 0; i < specs.length; i++) {
    boolean on = r.compression()[i] > 0;
    if (wasOn[i] && !on) liftoffs++;
    wasOn[i] = on;
   }
  } else {
   for (int i = 0; i < specs.length; i++) wasOn[i] = r.compression()[i] > 0;
  }
 }

 WheelStepResult naiveStep(WheelBodyState b) {
  double k = 10000 * WheelTuning.G / 4 / (0.35 * TRAVEL), c = 2 * 0.35 * Math.sqrt(k * 10000 / 4.0);
  WheelVec up = b.rot().apply(WheelVec.UP), fwd = b.rot().apply(new WheelVec(0, 0, -1)), right = fwd.cross(up);
  WheelVec f = WheelVec.ZERO, t = WheelVec.ZERO; double[] x = new double[4]; int on = 0;
  for (int i = 0; i < 4; i++) { WheelVec a = b.toWorld(anchors[i]); x[i] = TRAVEL + R - (a.y - naiveGround[i]); if (x[i] > 0) on++; else x[i] = 0; }
  double me = mass / Math.max(1, on);
  for (int i = 0; i < 4; i++) {
   if (x[i] <= 0) continue;
   WheelVec a = b.toWorld(anchors[i]); WheelVec cp = a.addScaled(up, -(TRAVEL + R - x[i]));
   WheelVec vc = b.pointVelocity(cp);
   double n = Math.max(0, k * x[i] - c * vc.y);
   double vl = vc.dot(fwd), vs = vc.dot(right);
   double lon = input.throttle() > 0 ? mass * 4.0 * input.throttle() / 4 : (input.throttle() < 0 || Math.abs(vl) < 0.6 ? -me * vl / DT : 0);
   double lat = -me * vs / DT;
   WheelVec fi = new WheelVec(0, n, 0).add(fwd.mul(lon)).add(right.mul(lat));
   f = f.add(fi); t = t.add(cp.sub(b.com()).cross(fi));
  }
  return new WheelStepResult(f, t, x, new double[4], new double[4], on, 0, 0, 0);
 }

 void run(double seconds) { int n = (int) Math.round(seconds / DT); for (int i = 0; i < n; i++) tick(); }

 WheelVec fwdW() { return rot().apply(new WheelVec(0, 0, -1)); }
 double speed() { return vel.dot(fwdW()); }
 double yaw() { WheelVec f = fwdW(); return Math.atan2(f.x, -f.z); }

 // 静置后放到稳定状态
 void settle() { run(3.0); }

 static void out(String scen, String key, double v) { System.out.println("M " + scen + " " + key + " " + v); }

 void common(String s) {
  out(s, "pen", maxPen); out(s, "peakG", peakAccelG); out(s, "upVel", maxUpVel); out(s, "roll", maxRollDeg);
  out(s, "pitch", maxPitchDeg); out(s, "air", maxAirtime); out(s, "liftoffs", liftoffs);
  out(s, "slip", wheelSteps > 0 ? satSteps / wheelSteps : 0); out(s, "deliver", demand > 0 ? deliver / demand : 1);
 }

 static Terrain flat() { return (x, z) -> 63.0; }

 static String tag(double m) { return ((int) Math.round(m / 1000)) + "t"; }

 public static void main(String[] args) {
  double[] masses = {2000, 10000, 60000};
  for (double m : masses) {
   String t = tag(m);
   // A 落地静置：轮离地 0.3 m 释放
   {
    WheelSimProbe p = new WheelSimProbe(m, 0, flat(), 63.0 + 0.5 + TRAVEL + 0.3 + 0.6);
    p.measure = true; p.run(1.5);
    double peakX = 0; p.liftoffs = 0;
    WheelSimProbe q = p;
    double[] xs = new double[4];
    double ySum = 0, ySq = 0; int ny = 0; double vmax = 0;
    for (int i = 0; i < 150; i++) { q.tick(); for (int k = 0; k < 4; k++) peakX = Math.max(peakX, q.last.compression()[k]); }
    for (int i = 0; i < 60; i++) { q.tick(); vmax = Math.max(vmax, q.vel.length() + q.omega.length()); }
    for (int k = 0; k < 4; k++) xs[k] = q.last.compression()[k];
    double sag = (xs[0] + xs[1] + xs[2] + xs[3]) / 4 / TRAVEL;
    out("settle_" + t, "sag", sag); out("settle_" + t, "lateLift", q.liftoffs); out("settle_" + t, "restMotion", vmax);
    p.common("settle_" + t);
   }
   // A' 质心前移 0.8 m：静载自动分配，车身不点头
   {
    WheelSimProbe p = new WheelSimProbe(m, 0.8, flat(), 63.0 + 0.5 + TRAVEL + 0.1 + 0.6);
    p.run(4.0);
    out("comfwd_" + t, "pitchRest", Math.abs(p.rollPitchDeg()[1]));
   }
   // B 起步 + 刹车
   {
    WheelSimProbe p = new WheelSimProbe(m, 0, flat(), 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
    p.settle(); p.measure = true;
    p.input = new WheelInput(1, 0, 0, false, "sim");
    double t15 = -1; double top = 0;
    for (int i = 0; i < 60 * 12; i++) { p.tick(); top = Math.max(top, p.speed()); if (t15 < 0 && p.speed() >= 15) t15 = i * DT; }
    out("accel_" + t, "t15", t15 < 0 ? 99 : t15); out("accel_" + t, "top", top);
    p.common("accel_" + t);
    WheelSimProbe b = p; b.maxPitchDeg = 0; b.liftoffs = 0; b.satSteps = 0; b.wheelSteps = 0; b.demand = 0; b.deliver = 0;
    double v0 = b.speed(); WheelVec start = b.pos;
    b.input = new WheelInput(-1, 0, 0, false, "sim");
    int guard = 0;
    while (b.speed() > 0.3 && guard++ < 60 * 20) b.tick();
    double dist = b.pos.sub(start).length();
    out("brake_" + t, "v0", v0); out("brake_" + t, "dist", dist); out("brake_" + t, "ideal", v0 * v0 / (2 * WheelTuning.MU * WheelTuning.G));
    b.common("brake_" + t);
   }
   // D 过 0.5 m 坎（半砖）：10 m/s
   {
    Terrain bump = (x, z) -> (z < -30 && z > -36) ? 63.5 : 63.0;
    WheelSimProbe p = new WheelSimProbe(m, 0, bump, 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
    p.settle(); p.vel = new WheelVec(0, 0, -10); p.measure = true;
    p.input = new WheelInput(0.4, 0, 0, false, "sim");
    p.run(5.0);
    out("bump_" + t, "vEnd", p.speed());
    p.common("bump_" + t);
   }
   // D' 1 格台阶（台阶辅助），6 m/s
   {
    Terrain step = (x, z) -> z < -20 ? 64.0 : 63.0;
    WheelSimProbe p = new WheelSimProbe(m, 0, step, 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
    p.settle(); p.vel = new WheelVec(0, 0, -6); p.measure = true;
    double minV = 99;
    for (int i = 0; i < 60 * 6; i++) {
     p.input = new WheelInput(WheelTuning.clamp((6 - p.speed()) * 0.5, -1, 1), 0, 0, false, "sim"); // 定速 6 m/s
     p.tick(); if (-p.pos.z > 16 && -p.pos.z < 26) minV = Math.min(minV, p.speed()); }
    out("step1_" + t, "up", p.pos.y > 64.5 && -p.pos.z > 26 ? 1 : 0); out("step1_" + t, "minV", minV);
    p.common("step1_" + t);
   }
   // F 3 m 跌落
   {
    WheelSimProbe p = new WheelSimProbe(m, 0, flat(), 63.0 + 0.5 + TRAVEL + 3.0 + 0.6);
    p.measure = true;
    double restY = 63.0 + 0.5 + TRAVEL * (1 - WheelTuning.SAG_FRACTION) + 0.6;
    boolean touched = false; double rebound = 0; int i = 0;
    for (; i < 60 * 6; i++) {
     p.tick();
     if (!touched && p.last.contacts() > 0) touched = true;
     if (touched && p.vel.y > 0) rebound = Math.max(rebound, p.pos.y - restY);
    }
    out("drop_" + t, "rebound", rebound);
    p.common("drop_" + t);
   }
  }
  // C 稳态转弯 10 m/s
  {
   WheelSimProbe p = new WheelSimProbe(10000, 0, flat(), 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.settle(); p.vel = new WheelVec(0, 0, -10); p.measure = true;
   double y0 = p.yaw(), turned = 0, prev = y0;
   p.input = new WheelInput(0.3, 1, 0, false, "sim");
   for (int i = 0; i < 360; i++) { p.tick(); double y = p.yaw(); double d = y - prev; if (d > Math.PI) d -= 2 * Math.PI; if (d < -Math.PI) d += 2 * Math.PI; turned += d; prev = y; }
   out("turn", "turned", Math.abs(turned)); out("turn", "latG", p.maxLatG);
   p.common("turn");
  }
  // C' 18 m/s 蛇行（每 1.2 s 换向满舵）
  {
   WheelSimProbe p = new WheelSimProbe(10000, 0, flat(), 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.settle(); p.vel = new WheelVec(0, 0, -18); p.measure = true;
   for (int k = 0; k < 6; k++) { p.input = new WheelInput(0.6, (k % 2 == 0) ? 1 : -1, 0, false, "sim"); p.run(1.2); }
   out("slalom", "vEnd", p.speed());
   p.common("slalom");
  }
  // E 楼梯坡（每 1 m 升 0.5 m ≈ 26.6°），5 m/s 起爬，坡长 10 m
  {
   Terrain stairs = (x, z) -> { double d = -z - 8; if (d < 0) return 63.0; if (d >= 10) return 68.0; return 63.0 + 0.5 * Math.floor(d + 1); };
   WheelSimProbe p = new WheelSimProbe(10000, 0, stairs, 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.settle(); p.vel = new WheelVec(0, 0, -5); p.measure = true;
   p.input = new WheelInput(1, 0, 0, false, "sim");
   double minV = 99; boolean crest = false;
   for (int i = 0; i < 60 * 12; i++) { p.tick(); double d = -p.pos.z - 8; if (d > 1 && d < 9) minV = Math.min(minV, p.speed()); if (d > 12) { crest = true; break; } }
   out("climb", "crest", crest ? 1 : 0); out("climb", "minV", minV);
   p.common("climb");
  }
  // E' 驻坡：停在楼梯坡中段，松油门 5 s
  {
   Terrain stairs = (x, z) -> 63.0 + 0.5 * Math.floor(-z + 1);
   WheelSimProbe p = new WheelSimProbe(10000, 0, stairs, 63.0 + 0.5 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.qx = Math.sin(Math.atan(0.5) / 2); p.qw = Math.cos(Math.atan(0.5) / 2);
   p.run(3.0);
   WheelVec start = p.pos; p.measure = true;
   double vmax = 0;
   for (int i = 0; i < 300; i++) { p.tick(); vmax = Math.max(vmax, p.vel.length()); }
   out("hold", "drift", p.pos.sub(start).length()); out("hold", "vmax", vmax);
   p.common("hold");
  }
  // G 20 m/s 过连续 0.25 m 小坎 + 0.5 m 坡顶
  {
   Terrain rough = (x, z) -> { double d = -z; if (d > 20 && d < 120 && ((int) Math.floor(d / 6)) % 2 == 0 && (d % 6) < 1.5) return 63.25;
                               if (d >= 130 && d < 134) return 63.0 + 0.125 * Math.floor(d - 129); if (d >= 134) return 63.5; return 63.0; };
   WheelSimProbe p = new WheelSimProbe(10000, 0, rough, 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.settle(); p.vel = new WheelVec(0, 0, -20); p.measure = true;
   p.input = new WheelInput(1, 0, 0, false, "sim");
   p.run(8.0);
   out("highspeed", "vEnd", p.speed());
   p.common("highspeed");
  }
  // H 平地停车抖动
  {
   WheelSimProbe p = new WheelSimProbe(10000, 0, flat(), 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.run(4.0); p.measure = true;
   double sum = 0; int n = 0;
   for (int i = 0; i < 300; i++) { p.tick(); sum += p.vel.dot(p.vel) + p.omega.dot(p.omega); n++; }
   out("jitter", "rms", Math.sqrt(sum / n));
  }
  // 对照组（不设门槛，只给方案卡对比用）
  for (double m : new double[]{2000, 60000}) {
   WheelSimProbe p = new WheelSimProbe(m, 0, flat(), 63.0 + 0.5 + TRAVEL + 0.3 + 0.6);
   p.naive = true; p.measure = true; p.run(1.5); p.liftoffs = 0; p.run(3.0);
   out("naive_settle_" + tag(m), "lateLift", p.liftoffs); p.common("naive_settle_" + tag(m));
  }
  {
   Terrain bump = (x, z) -> (z < -30 && z > -36) ? 63.5 : 63.0;
   WheelSimProbe p = new WheelSimProbe(10000, 0, bump, 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.naive = true; p.settle(); p.vel = new WheelVec(0, 0, -10); p.measure = true;
   p.input = new WheelInput(0.4, 0, 0, false, "sim"); p.run(5.0);
   p.common("naive_bump");
  }
  {
   Terrain rough = (x, z) -> { double d = -z; if (d > 20 && d < 120 && ((int) Math.floor(d / 6)) % 2 == 0 && (d % 6) < 1.5) return 63.25; return 63.0; };
   WheelSimProbe p = new WheelSimProbe(10000, 0, rough, 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.naive = true; p.settle(); p.vel = new WheelVec(0, 0, -20); p.measure = true;
   p.input = new WheelInput(1, 0, 0, false, "sim"); p.run(6.0);
   p.common("naive_highspeed");
  }
  {
   WheelSimProbe p = new WheelSimProbe(10000, 0, flat(), 63.0 + 0.5 + TRAVEL * 0.65 + 0.6);
   p.naive = true; p.run(4.0); p.measure = true;
   double sum = 0; for (int i = 0; i < 300; i++) { p.tick(); sum += p.vel.dot(p.vel) + p.omega.dot(p.omega); }
   out("naive_jitter", "rms", Math.sqrt(sum / 300));
  }
  // 静载分配：质心前移
  {
   double[] w = WheelLoadSplit.split(new double[]{1, 1, -1, -1}, new double[]{-1, 1, -1, 1}, 4);
   out("split", "even", Math.abs(w[0] - 1) + Math.abs(w[3] - 1));
   double[] f = WheelLoadSplit.split(new double[]{1.2, 1.2, -2.8, -2.8}, new double[]{-1, 1, -1, 1}, 4);
   out("split", "frontShare", (f[0] + f[1]) / 4);
  }
  // 地形条带：平地接地法线朝上、压缩正确
  {
   WheelGround g = WheelGround.sample((x, z, a, b) -> 63.0, new WheelVec(0, 64, 0), new WheelVec(0, 0, -1), 0, R, TRAVEL, 0);
   WheelContact c = g.contact(new WheelVec(0, 64, 0), new WheelVec(0, -1, 0), TRAVEL, R);
   out("strip", "hub", c.hubDistance()); out("strip", "ny", c.normal().y);
   WheelGround e = WheelGround.sample((x, z, a, b) -> Double.NaN, new WheelVec(0, 64, 0), new WheelVec(0, 0, -1), 0, R, TRAVEL, 0);
   out("strip", "missHit", e.contact(new WheelVec(0, 64, 0), new WheelVec(0, -1, 0), TRAVEL, R).hit() ? 1 : 0);
  }
  // 输入清洗
  {
   WheelInput in = new WheelInput(Double.NaN, 5, -1, false, null);
   out("input", "sane", (in.throttle() == 0 && in.steer() == 1 && in.brake() == 0 && "none".equals(in.source())) ? 1 : 0);
  }
  System.out.println("DONE");
 }
}
'''

# (场景前缀, 指标, 比较, 阈值, 中文说明)
GATES = [
    ("settle_", "lateLift", "<=", 0, "落地 1.5 s 后无轮子离地（不弹跳）"),
    ("settle_", "sag", "range", (0.25, 0.45), "静态下沉 25%–45% 行程（自动标定）"),
    ("settle_", "restMotion", "<=", 0.05, "静置后速度+角速度 <0.05"),
    ("settle_", "pen", "<=", 0.0, "落地不穿地（车体不碰地）"),
    ("comfwd_", "pitchRest", "<=", 1.5, "质心前移 0.8 m 静置俯仰 ≤1.5°"),
    ("accel_", "t15", "<=", 7.0, "0→15 m/s ≤7 s"),
    ("accel_", "top", "<=", 20.6, "极速 ≤20.6 m/s"),
    ("accel_", "liftoffs", "<=", 0, "加速中无轮离地"),
    ("accel_", "slip", "<=", 0.05, "加速打滑率 ≤5%"),
    ("brake_", "dist", "ratio_le", ("ideal", 1.25), "刹车距离 ≤ 理想(μg)×1.25"),
    ("brake_", "pitch", "<=", 6.0, "刹车点头 ≤6°"),
    ("brake_", "liftoffs", "<=", 0, "刹车无轮离地"),
    ("bump_", "air", "<=", 0.15, "10 m/s 过 0.5 m 坎腾空 ≤0.15 s"),
    ("bump_", "peakG", "<=", 5.0, "过坎峰值加速度 ≤5 g"),
    ("bump_", "pen", "<=", 0.05, "过坎穿地 ≤5 cm"),
    ("bump_", "vEnd", ">=", 6.0, "过坎后仍 ≥6 m/s"),
    ("step1_", "up", ">=", 1, "6 m/s 开上 1 格台阶"),
    ("step1_", "minV", ">=", 2.0, "上台阶最低速度 ≥2 m/s"),
    ("step1_", "pen", "<=", 0.15, "上 1 格台阶车底擦地 ≤15 cm"),
    ("step1_", "air", "<=", 0.25, "上台阶腾空 ≤0.25 s"),
    ("step1_", "upVel", "<=", 3.0, "上台阶竖直速度 ≤3 m/s"),
    ("drop_", "pen", "<=", 0.10, "3 m 跌落穿地 ≤10 cm"),
    ("drop_", "rebound", "<=", 0.30, "3 m 跌落回弹 ≤0.3 m"),
    ("drop_", "peakG", "<=", 10.5, "3 m 跌落峰值 ≤10.5 g（全车封顶 10 g）"),
    ("turn", "roll", "<=", 10.0, "10 m/s 满舵侧倾 ≤10°"),
    ("turn", "liftoffs", "<=", 0, "转弯无轮离地（不翻）"),
    ("turn", "turned", ">=", 1.5, "6 s 转过 ≥1.5 rad（转得动）"),
    ("turn", "latG", "<=", 1.0, "侧向加速度峰值 ≤μg"),
    ("slalom", "roll", "<=", 15.0, "18 m/s 蛇行侧倾 ≤15°"),
    ("slalom", "liftoffs", "<=", 0, "蛇行无轮离地"),
    ("climb", "crest", ">=", 1, "26.6° 楼梯坡爬上坡顶"),
    ("climb", "minV", ">=", 1.5, "爬坡最低速度 ≥1.5 m/s"),
    ("hold", "drift", "<=", 0.05, "驻坡 5 s 溜车 ≤5 cm"),
    ("highspeed", "air", "<=", 0.20, "20 m/s 过连续小坎腾空 ≤0.2 s"),
    ("highspeed", "upVel", "<=", 2.0, "20 m/s 竖直上抛速度 ≤2 m/s（不起飞）"),
    ("highspeed", "pitch", "<=", 10.0, "高速俯仰 ≤10°"),
    ("highspeed", "pen", "<=", 0.05, "高速穿地 ≤5 cm"),
    ("jitter", "rms", "<=", 0.005, "平地停车抖动 RMS ≤0.005"),
    ("split", "even", "<=", 1e-9, "对称车平分静载"),
    ("split", "frontShare", "range", (0.65, 0.75), "质心前移 → 前轴分 70%"),
    ("strip", "hub", "range", (0.499, 0.501), "平地轮毂距离 = 1.0−r"),
    ("strip", "ny", ">=", 0.999, "平地法线朝上"),
    ("strip", "missHit", "<=", 0, "无地形 = 腾空"),
    ("input", "sane", ">=", 1, "非法输入被清洗"),
]


def check(metrics):
    fails = []
    rows = []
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
                ok = v <= thr
                shown = f"{v:.4g} ≤ {thr}"
            elif op == ">=":
                ok = v >= thr
                shown = f"{v:.4g} ≥ {thr}"
            elif op == "range":
                ok = thr[0] <= v <= thr[1]
                shown = f"{v:.4g} ∈ [{thr[0]}, {thr[1]}]"
            else:
                ref = m[thr[0]] * thr[1]
                ok = v <= ref
                shown = f"{v:.4g} ≤ {ref:.4g}"
            rows.append((ok, s, key, shown, label))
            if not ok:
                fails.append(f"{s}.{key}: {shown} ({label})")
    return rows, fails


def static_checks(repo):
    """接线不变量：不进存档、不存 NBT、业务只经 VsPhysics、资源齐全、只新增注册。"""
    src = repo / "src/main/java/com/yourname/radaraddon"
    res = repo / "src/main/resources"
    ind = (src / "vs2/VsWheelInducer.java").read_text(encoding="utf-8")
    be = (src / "vehicle/wheel/StandardWheelBlockEntity.java").read_text(encoding="utf-8")
    vsp = (src / "vs2/VsPhysics.java").read_text(encoding="utf-8")
    mod = (src / "RadarAddonMod.java").read_text(encoding="utf-8")
    wheel_dir = src / "vehicle/wheel"
    pure = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe",
            "WheelGround", "WheelSpec", "WheelInput", "WheelBodyState", "WheelStepResult", "WheelVehicleSolver",
            "WheelDriveInputs"]
    checks = [
        ("inducer uses setAttachment (not saved)", "setAttachment(VsWheelInducer.class" in ind and "saveAttachment" not in ind),
        ("inducer skips static ships", "physShip.isStatic()" in ind and "setStatic" not in ind),
        ("inducer applies world-frame force+torque", "applyInvariantForce" in ind and "applyInvariantTorque" in ind),
        ("VsPhysics exposes wheelController", "wheelController(" in vsp),
        ("BE has no NBT fields", "saveAdditional" not in be and "load(" not in be),
        ("BE goes through VsPhysics only", "VSGameUtilsKt" not in be and "VS2ReflectionHelper" not in be and "VsPhysics.wheelController" in be),
        ("BE checks live level", "VsPhysics.isLiveLevel(level)" in be),
        ("BE skips gunner seats", "isGunnerVehicle" in be),
        ("pure classes import no MC/VS", all("import net.minecraft" not in (wheel_dir / f"{n}.java").read_text(encoding="utf-8")
                                              and "org.valkyrienskies" not in (wheel_dir / f"{n}.java").read_text(encoding="utf-8") for n in pure)),
        ("registry adds standard_wheel block/item/BE", mod.count('"standard_wheel"') == 3),
        ("blockstate", (res / "assets/radaraddon/blockstates/standard_wheel.json").is_file()),
        ("block model", (res / "assets/radaraddon/models/block/standard_wheel.json").is_file()),
        ("item model", (res / "assets/radaraddon/models/item/standard_wheel.json").is_file()),
        ("loot table", (res / "data/radaraddon/loot_tables/blocks/standard_wheel.json").is_file()),
        ("textures", all((res / f"assets/radaraddon/textures/block/standard_wheel_{t}.png").is_file() for t in ("top", "side", "front"))),
        ("lang en/zh", all('"block.radaraddon.standard_wheel"' in (res / f"assets/radaraddon/lang/{l}.json").read_text(encoding="utf-8") for l in ("en_us", "zh_cn"))),
    ]
    return [(ok, "static", name) for name, ok in checks]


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
    root = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
    names = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe",
             "WheelGround", "WheelSpec", "WheelInput", "WheelBodyState", "WheelStepResult", "WheelVehicleSolver"]
    files = [root / f"{n}.java" for n in names]
    with tempfile.TemporaryDirectory(prefix="radar-wheel-sim-") as folder:
        harness = Path(folder) / "WheelSimProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.WheelSimProbe"],
                             check=True, capture_output=True, text=True).stdout
        compiled = Path(folder) / "com/yourname/radaraddon/vehicle/wheel"
        nested = [c.name for c in compiled.glob("*$*.class") if not c.name.startswith("WheelSimProbe")]
    metrics = {}
    for line in out.splitlines():
        parts = line.split()
        if len(parts) == 4 and parts[0] == "M":
            metrics.setdefault(parts[1], {})[parts[2]] = float(parts[3])
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        sys.exit(1)
    rows, fails = check(metrics)
    rows.append((not nested, "static", "wiring", "", "生产车轮类无嵌套类（顶层类约束） " + " ".join(nested)))
    if nested:
        fails.append("static: nested classes " + " ".join(nested))
    for ok, scen, name in static_checks(Path(__file__).resolve().parents[2]):
        rows.append((ok, scen, "wiring", "", name))
        if not ok:
            fails.append(f"static: {name}")
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:16s} {key:10s} {shown:28s} {label}")
    if args.verbose:
        print("--- raw ---")
        for s in sorted(metrics):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(metrics[s].items())))
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} gates)")


if __name__ == "__main__":
    main()
