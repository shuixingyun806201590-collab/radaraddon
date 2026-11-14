#!/usr/bin/env python3
"""EM-1 P1 两体仿真：飞机（一艘 VS 船）的起落架站在另一艘船（航母 / 驳船）的甲板上。

用游戏里同一份 `vehicle/wheel/*.java`（`WheelVehicleSolver.step(b, specs, decks, …)`）：
- 地形条带在甲板船的船坞坐标里采（20 Hz），物理 60 Hz 用甲板快照把接地变换到世界；
- 速度一律相对甲板；驻车锚点记在甲板本地；
- 每轮接地力的反作用力加到甲板船上（驳船场景是自由刚体 + 浮力，反力真实作用）。

场景：航母直航 / 转弯 / 横摇纵摇（刹车停放）、匀速不刹车、加速不刹车、Create 驱动相对滑行、
行进中的航母上着舰（与静止甲板同场景对比）、10 t 驳船停 20 t 飞机、反作用力逐步核对。
用法：python tools/ai/test_deck_wheel_sim.py [--verbose] [--jdk PATH]
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class DeckSimProbe {
 static final double DT = 1.0 / 60.0;
 static final double DECK_Y = 64.0;   // 甲板顶面（甲板船坞坐标）
 static final long DECK_ID = 7;

 // ---------- 甲板船 ----------
 WheelVec cComShip = new WheelVec(0, 58.0, 0);
 double cMass = 8.0e7, cIx, cIy, cIz;
 WheelVec cPos = new WheelVec(0, 70, 0), cVel = WheelVec.ZERO, cOmega = WheelVec.ZERO;
 double[] cq = {0, 0, 0, 1};
 boolean kinematic = true;
 double U = 0, yawRate = 0, rollAmp = 0, rollPer = 10, pitchAmp = 0, pitchPer = 8, accel = 0, accelFrom = 0, accelUntil = 0;
 double deckHalfX = 15, deckZ0 = -130, deckZ1 = 130;
 WheelVec[] corners;            // 驳船浮力点（船坞坐标）
 double buoyK, buoyC;
 static final double WATER = 63.0;
 WheelVec cForce = WheelVec.ZERO, cTorque = WheelVec.ZERO;   // 本步收到的反作用力（世界系，对甲板质心）

 // ---------- 飞机 ----------
 double mass = 20000, ix, iy, iz;
 WheelVec pos, vel = WheelVec.ZERO, omega = WheelVec.ZERO;
 double[] q = {0, 0, 0, 1};
 WheelVec comShip = new WheelVec(0.5, 65.0, 0.5);
 WheelKind[] kinds = { WheelKind.NOSE_GEAR, WheelKind.MAIN_GEAR, WheelKind.MAIN_GEAR };
 WheelVec[] anchors = { new WheelVec(0.5, 64.5, 0.5 - 6), new WheelVec(-1.5, 64.5, 1.5), new WheelVec(2.5, 64.5, 1.5) };
 WheelSpec[] specs = new WheelSpec[3];
 WheelVec[] hullPts;
 WheelVehicleSolver solver = new WheelVehicleSolver();
 WheelStepResult last;
 double brake = 0, steerIn = 0, driveSpeed = Double.NaN, accelCmd = 0;
 double liftAtRef = 0, vRef = 40, thrustW = 0;
 long step = 0;
 double t = 0;

 // ---------- 指标 ----------
 boolean measure = false;
 double maxPen = 0, maxReactErr = 0, peakG = 0, maxUpRel = -99, touchT = -1, maxRoll = 0;
 int lifts = 0;
 boolean[] wasOn = new boolean[3];

 DeckSimProbe(double aircraftMass) {
  mass = aircraftMass;
  ix = mass / 12 * (2 * 2 + 16 * 16); iy = mass / 12 * (0.4 * 14 * 14 + 16 * 16); iz = mass / 12 * (0.4 * 14 * 14 + 2 * 2);
  List<WheelVec> pts = new ArrayList<>();
  for (int k = -8; k <= 8; k++) { double z = 0.5 + k; double y = 64.0 + Math.max(0, k - 3) * 0.25; pts.add(new WheelVec(-0.5, y, z)); pts.add(new WheelVec(1.5, y, z)); }
  pts.add(new WheelVec(0.5 - 7, 64.5, 1.0)); pts.add(new WheelVec(0.5 + 7, 64.5, 1.0));
  hullPts = pts.toArray(new WheelVec[0]);
  setCarrierMass(cMass, 300, 40, 20);
 }

 void setCarrierMass(double m, double L, double B, double H) {
  cMass = m; cIx = m / 12 * (B * B + H * H); cIy = m / 12 * (B * B + L * L); cIz = m / 12 * (L * L + H * H);
 }

 // ---------- 四元数 ----------
 static double[] qmul(double[] a, double[] b) {
  return new double[]{ a[3]*b[0] + a[0]*b[3] + a[1]*b[2] - a[2]*b[1], a[3]*b[1] - a[0]*b[2] + a[1]*b[3] + a[2]*b[0],
   a[3]*b[2] + a[0]*b[1] - a[1]*b[0] + a[2]*b[3], a[3]*b[3] - a[0]*b[0] - a[1]*b[1] - a[2]*b[2] };
 }
 static double[] qaxis(double ax, double ay, double az, double ang) { double s = Math.sin(ang / 2); return new double[]{ ax * s, ay * s, az * s, Math.cos(ang / 2) }; }
 static WheelFrame frame(double[] q) { return WheelFrame.fromQuaternion(q[0], q[1], q[2], q[3]); }
 static double[] integrate(double[] q, WheelVec w, double dt) {
  double nx = q[0] + 0.5 * dt * (w.x * q[3] + w.y * q[2] - w.z * q[1]);
  double ny = q[1] + 0.5 * dt * (w.y * q[3] + w.z * q[0] - w.x * q[2]);
  double nz = q[2] + 0.5 * dt * (w.z * q[3] + w.x * q[1] - w.y * q[0]);
  double nw = q[3] + 0.5 * dt * (-w.x * q[0] - w.y * q[1] - w.z * q[2]);
  double l = Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
  return new double[]{ nx / l, ny / l, nz / l, nw / l };
 }

 // 预设运动的航母：偏航 ψ = yawRate·t，纵摇/横摇正弦；q = yaw · pitch · roll
 double[] carrierQ(double tt) {
  double psi = yawRate * tt;
  double th = pitchAmp * Math.sin(2 * Math.PI * tt / pitchPer), ph = rollAmp * Math.sin(2 * Math.PI * tt / rollPer);
  return qmul(qaxis(0, 1, 0, psi), qmul(qaxis(1, 0, 0, th), qaxis(0, 0, 1, ph)));
 }
 double carrierSpeed(double tt) { return U + accel * Math.max(0, Math.min(tt, accelUntil) - accelFrom); }
 void kinematicAt(double tt) {
  cq = carrierQ(tt);
  double[] q2 = carrierQ(tt + 1e-4), qc = { -cq[0], -cq[1], -cq[2], cq[3] };
  double[] dq = qmul(q2, qc);
  double sgn = dq[3] < 0 ? -1 : 1;
  cOmega = new WheelVec(dq[0], dq[1], dq[2]).mul(2 * sgn / 1e-4);
  WheelVec fwd = frame(qaxis(0, 1, 0, yawRate * tt)).apply(new WheelVec(0, 0, -1));
  cVel = fwd.mul(carrierSpeed(tt));
 }

 WheelBodyState deck() { return new WheelBodyState(cPos, cComShip, frame(cq), cVel, cOmega, cMass); }
 // VW-4：同游戏里 VsWheelInducer 读 VS 转动惯量，求解器按接地点有效质量算
 WheelBodyState state() { return new WheelBodyState(pos, comShip, frame(q), vel, omega, mass, new double[]{1 / ix, 0, 0, 0, 1 / iy, 0, 0, 0, 1 / iz}); }
 long nanos() { return Math.round(step * DT * 1e9); }

 /** 把飞机放到甲板本地 (lx, lz)，静载高度上方 h，姿态与甲板一致，速度 = 甲板该点速度 + 相对速度。 */
 void placeOnDeck(double lx, double lz, double h, WheelVec relVelLocal, double pitchDeg) {
  if (kinematic) kinematicAt(t);
  WheelKind m = kinds[1];
  double hub = m.travel * (1 - m.sag) + m.radius;
  WheelVec local = new WheelVec(lx, DECK_Y + hub + (comShip.y - anchors[1].y) + h, lz);
  WheelBodyState d = deck();
  pos = d.toWorld(local);
  q = qmul(cq, qaxis(1, 0, 0, Math.toRadians(pitchDeg)));
  vel = d.pointVelocity(pos).add(d.dirToWorld(relVelLocal));
  omega = cOmega;
  refresh();
 }

 WheelVec relLocal() { return deck().toShip(pos); }
 WheelVec relVelLocal() { WheelBodyState d = deck(); return d.dirToShip(vel.sub(d.pointVelocity(pos))); }

 void refresh() {
  WheelBodyState b = state(), d = deck();
  WheelVec fwdW = b.rot().apply(new WheelVec(0, 0, -1));
  WheelHeightProbe probe = (x, z, top, bottom) -> {
   boolean in = Math.abs(x) <= deckHalfX && z >= deckZ0 && z <= deckZ1;
   return in && DECK_Y >= bottom ? Math.min(DECK_Y, Math.ceil(top)) : Double.NaN;
  };
  for (int i = 0; i < 3; i++) {
   WheelVec a = b.toWorld(anchors[i]);
   WheelVec aL = d.toShip(a), hL = d.dirToShip(fwdW);
   double along = b.pointVelocity(a).sub(d.pointVelocity(a)).dot(fwdW);
   WheelGround g = WheelGround.sample(probe, aL, hL, along, kinds[i].radius, kinds[i].travel, nanos());
   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), kinds[i], g, null, nanos(), DECK_ID);
  }
 }

 /** 第 i 只起落架本步的控制量（弹射仿真覆盖：挂上后前轮随动）。 */
 WheelCommand cmdFor(int i) { return new WheelCommand(brake, steerIn, 1, driveSpeed, accelCmd); }

 void tick() {
  if (step % 3 == 0) refresh();
  for (int i = 0; i < 3; i++) specs[i] = specs[i].withCmd(cmdFor(i));
  WheelBodyState b = state(), d = deck();
  WheelBodyState[] decks = { d, d, d };
  WheelStepResult r = solver.step(b, specs, decks, DT, nanos());
  last = r;
  // 反作用力：甲板船受 −wheelForce（作用在接地点）；顺便核对 Σ wheelForce == 合力
  WheelVec sum = WheelVec.ZERO, cf = WheelVec.ZERO, ct = WheelVec.ZERO;
  for (int i = 0; i < 3; i++) {
   WheelVec f = r.wheelForce()[i];
   sum = sum.add(f);
   cf = cf.sub(f);
   ct = ct.add(r.wheelPoint()[i].sub(cPos).cross(f.mul(-1)));
  }
  double scale = Math.max(1.0, r.force().length());
  maxReactErr = Math.max(maxReactErr, sum.sub(r.force()).length() / scale);
  maxReactErr = Math.max(maxReactErr, cf.add(r.force()).length() / scale);
  WheelVec f = r.force(), tq = r.torque();
  // 机身擦甲板（罚函数，甲板本地判深度，反力同样给甲板船）
  double kh = mass * WheelTuning.G / (0.01 * hullPts.length), mh = mass / hullPts.length, ch = 2 * Math.sqrt(kh * mh);
  WheelVec up = d.dirToWorld(WheelVec.UP);
  for (WheelVec hp : hullPts) {
   WheelVec p = b.toWorld(hp), pl = d.toShip(p);
   boolean in = Math.abs(pl.x) <= deckHalfX && pl.z >= deckZ0 && pl.z <= deckZ1;
   if (!in || pl.y >= DECK_Y || pl.y < DECK_Y - 2) continue;
   double pen = DECK_Y - pl.y;
   if (measure) maxPen = Math.max(maxPen, pen);
   WheelVec rv = b.pointVelocity(p).sub(d.pointVelocity(p));
   double fn = Math.max(0, kh * pen - ch * rv.dot(up));
   WheelVec vt = rv.sub(up.mul(rv.dot(up)));
   double vtl = vt.length();
   WheelVec ft = vtl > 1e-6 ? vt.mul(-Math.min(0.5 * fn, 0.5 * mh * vtl / DT) / vtl) : WheelVec.ZERO;
   WheelVec hf = up.mul(fn).add(ft);
   f = f.add(hf); tq = tq.add(p.sub(pos).cross(hf));
   cf = cf.sub(hf); ct = ct.add(p.sub(cPos).cross(hf.mul(-1)));
  }
  // 外力挂点（弹射器等）：飞机受 ex[0]（作用在 ex[1]），甲板船受反力
  WheelVec[] ex = external(b, d, r);
  if (ex != null) {
   f = f.add(ex[0]); tq = tq.add(ex[1].sub(pos).cross(ex[0]));
   cf = cf.sub(ex[0]); ct = ct.add(ex[1].sub(cPos).cross(ex[0].mul(-1)));
  }
  cForce = cf; cTorque = ct;
  // 气动：升力 ∝ 空速²（无风，空速 = 绝对前向速度），发动机推力沿机头，角速度阻尼
  WheelFrame m = frame(q);
  WheelVec fwd = m.apply(new WheelVec(0, 0, -1));
  double vf = vel.dot(fwd);
  double qq = Math.min(1.5, vf * vf / (vRef * vRef));
  WheelVec aero = new WheelVec(0, liftAtRef * mass * WheelTuning.G * qq, 0).addScaled(fwd, thrustW * mass * WheelTuning.G);
  WheelVec relOm = omega.sub(cOmega);
  tq = tq.add(relOm.mul(-0.6 * mass * 20));
  WheelVec total = f.add(aero).add(new WheelVec(0, -mass * WheelTuning.G, 0));
  WheelVec wb = m.unapply(omega);
  WheelVec lb = new WheelVec(ix * wb.x, iy * wb.y, iz * wb.z);
  WheelVec tb = m.unapply(tq).sub(wb.cross(lb));
  omega = omega.add(m.apply(new WheelVec(tb.x / ix, tb.y / iy, tb.z / iz)).mul(DT));
  vel = vel.add(total.mul(DT / mass));
  pos = pos.add(vel.mul(DT));
  q = integrate(q, omega, DT);
  // 甲板船
  if (kinematic) {
   cPos = cPos.add(cVel.mul(DT));
   kinematicAt(t + DT);
  } else {
   WheelBodyState dd = deck();
   WheelVec F = cForce.add(new WheelVec(0, -cMass * WheelTuning.G, 0)), T = cTorque;
   for (WheelVec cp : corners) {
    WheelVec p = dd.toWorld(cp);
    double depth = WATER - p.y;
    if (depth <= 0) continue;
    WheelVec pv = dd.pointVelocity(p);
    double fb = Math.max(0, buoyK * depth - buoyC * pv.y);
    WheelVec bf = new WheelVec(0, fb, 0);
    F = F.add(bf); T = T.add(p.sub(cPos).cross(bf));
   }
   F = F.add(new WheelVec(-cVel.x, 0, -cVel.z).mul(0.3 * cMass));   // 水阻
   T = T.add(cOmega.mul(-2.0 * cMass * 10));
   WheelFrame cm = frame(cq);
   WheelVec w = cm.unapply(cOmega);
   WheelVec L = new WheelVec(cIx * w.x, cIy * w.y, cIz * w.z);
   WheelVec tbb = cm.unapply(T).sub(w.cross(L));
   cOmega = cOmega.add(cm.apply(new WheelVec(tbb.x / cIx, tbb.y / cIy, tbb.z / cIz)).mul(DT));
   cVel = cVel.add(F.mul(DT / cMass));
   cPos = cPos.add(cVel.mul(DT));
   cq = integrate(cq, cOmega, DT);
  }
  step++; t += DT;
  if (measure) {
   peakG = Math.max(peakG, r.force().length() / mass / WheelTuning.G);
   if (touchT < 0 && r.contacts() > 0) touchT = t;
   if (touchT >= 0) maxUpRel = Math.max(maxUpRel, relVelLocal().y);
   for (int i = 0; i < 3; i++) {
    boolean on = r.compression()[i] > 0;
    if (touchT >= 0 && wasOn[i] && !on) lifts++;
    wasOn[i] = on;
   }
   WheelFrame rm = frame(cq);
   double rr = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, frame(q).apply(new WheelVec(1, 0, 0)).dot(rm.apply(WheelVec.UP))))));
   maxRoll = Math.max(maxRoll, Math.abs(rr));
  } else {
   for (int i = 0; i < 3; i++) wasOn[i] = r.compression()[i] > 0;
  }
 }

 /** 子类挂外力：返回 {力, 作用点}（世界系）或 null。 */
 WheelVec[] external(WheelBodyState b, WheelBodyState d, WheelStepResult r) { return null; }

 void run(double s) { int n = (int) Math.round(s / DT); for (int i = 0; i < n; i++) tick(); }

 static void out(String s, String k, double v) { System.out.println("M " + s + " " + k + " " + v); }

 void common(String s) { out(s, "pen", maxPen); out(s, "react", maxReactErr); out(s, "lift", lifts); out(s, "peakG", peakG); out(s, "roll", maxRoll); }

 /** 刹车停放：先放 2 s 落稳，再测 secs 秒相对甲板漂移。 */
 static void parked(String name, DeckSimProbe p, double secs, double brake) {
  p.brake = brake;
  p.placeOnDeck(0, 20, 0.05, WheelVec.ZERO, 0);
  p.run(2.0);
  WheelVec a = p.relLocal();
  p.measure = true; p.touchT = 0;
  double maxDrift = 0;
  int n = (int) Math.round(secs / DT);
  for (int i = 0; i < n; i++) { p.tick(); maxDrift = Math.max(maxDrift, p.relLocal().sub(a).length()); }
  out(name, "drift", maxDrift);
  out(name, "relSpeed", p.relVelLocal().length());
  p.common(name);
 }

 /** 着舰：相对甲板接地速度 40 m/s、相对下沉 sink，抬头 3°，升力 0.85 W（按空速）。 */
 static DeckSimProbe landing(double carrierU, double sink) {
  DeckSimProbe p = new DeckSimProbe(20000);
  p.U = carrierU;
  p.vRef = 40 + carrierU; p.liftAtRef = 0.85;
  p.placeOnDeck(0, 100, sink * 0.6 + 0.15, new WheelVec(0, -sink, -40), 3.0);
  p.measure = true;
  return p;
 }

 public static void main(String[] args) {
  // 1 航母 15 m/s 直航，刹车停放 30 s
  { DeckSimProbe p = new DeckSimProbe(20000); p.U = 15; parked("cruise", p, 30, 1); }
  // 2 3°/s 转弯
  { DeckSimProbe p = new DeckSimProbe(20000); p.U = 15; p.yawRate = Math.toRadians(3); parked("turn", p, 30, 1); }
  // 3 横摇 ±5°（10 s）+ 纵摇 ±2°（8 s）
  { DeckSimProbe p = new DeckSimProbe(20000); p.U = 15; p.rollAmp = Math.toRadians(5); p.pitchAmp = Math.toRadians(2); parked("seaway", p, 30, 1); }
  // 3b 三者叠加
  { DeckSimProbe p = new DeckSimProbe(20000); p.U = 15; p.yawRate = Math.toRadians(3); p.rollAmp = Math.toRadians(5); p.pitchAmp = Math.toRadians(2); parked("allMotion", p, 30, 1); }
  // 4 不刹车、航母匀速：不该相对甲板移动
  { DeckSimProbe p = new DeckSimProbe(20000); p.U = 15; parked("freeCruise", p, 10, 0); }
  // 5 不刹车、航母 0.5 m/s² 加速 6 s：飞机应相对甲板向后滚（不被锚住）；刹车时不动
  {
   DeckSimProbe p = new DeckSimProbe(20000); p.U = 10; p.accel = 0.5; p.accelFrom = 2; p.accelUntil = 8;
   p.placeOnDeck(0, 20, 0.05, WheelVec.ZERO, 0); p.run(2.0);
   p.run(6.0);
   out("accelFree", "relAft", p.relVelLocal().z);
  }
  { DeckSimProbe p = new DeckSimProbe(20000); p.U = 10; p.accel = 0.5; p.accelFrom = 2; p.accelUntil = 8; parked("accelBraked", p, 6, 1); }
  // 6 Create 驱动 5 m/s 相对滑行（航母 15 m/s）
  {
   DeckSimProbe p = new DeckSimProbe(20000); p.U = 15;
   p.placeOnDeck(0, 60, 0.05, WheelVec.ZERO, 0); p.run(2.0);
   p.driveSpeed = 5; p.accelCmd = 1.0; p.measure = true; p.touchT = 0;
   p.run(8.0);
   out("taxi", "relFwd", -p.relVelLocal().z);
   p.common("taxi");
  }
  // 7 着舰：航母 15 m/s vs 静止甲板，相对下沉 3 m/s
  {
   DeckSimProbe moving = landing(15, 3.0); moving.run(3.0);
   DeckSimProbe still = landing(0, 3.0); still.run(3.0);
   out("landMoving", "upRel", moving.maxUpRel);
   out("landMoving", "gRatio", moving.peakG / Math.max(1e-6, still.peakG));
   moving.common("landMoving");
   still.common("landStill");
  }
  // 8 10 t 驳船（自由刚体 + 浮力）停 20 t 飞机：不发散、驳船被压下且稳定、飞机不滑
  {
   DeckSimProbe p = new DeckSimProbe(20000);
   p.kinematic = false;
   p.setCarrierMass(10000, 30, 12, 4);
   p.cComShip = new WheelVec(0, 62.0, 0);
   p.deckHalfX = 6; p.deckZ0 = -15; p.deckZ1 = 15;
   p.corners = new WheelVec[]{ new WheelVec(-6, 60, -14), new WheelVec(6, 60, -14), new WheelVec(-6, 60, 14), new WheelVec(6, 60, 14) };
   p.buoyK = 10000 * WheelTuning.G / (4 * 0.5);
   p.buoyC = 2 * 0.5 * Math.sqrt(p.buoyK * 10000 / 4);
   p.cPos = new WheelVec(0, WATER + 0.5 + (62 - 60), 0);
   double y0 = p.cPos.y;
   p.brake = 1;
   p.placeOnDeck(0, 2.5, 0.05, WheelVec.ZERO, 0);
   p.run(4.0);
   WheelVec a = p.relLocal();
   p.measure = true; p.touchT = 0;
   double drift = 0, maxV = 0, maxTilt = 0;
   for (int i = 0; i < 60 * 20; i++) {
    p.tick();
    drift = Math.max(drift, p.relLocal().sub(a).length());
    maxV = Math.max(maxV, p.cVel.length() + p.cOmega.length());
    WheelVec upc = frame(p.cq).apply(WheelVec.UP);
    maxTilt = Math.max(maxTilt, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, upc.y)))));
   }
   out("barge", "drift", drift);
   out("barge", "sink", y0 - p.cPos.y);
   out("barge", "motion", maxV);
   out("barge", "tilt", maxTilt);
   p.common("barge");
  }
  System.out.println("DONE");
 }
}
'''

# (场景, 指标, 比较, 阈值, 说明)
GATES = [
    ("cruise", "drift", "<=", 0.1, "航母 15 m/s 直航：刹车停放 30 s 相对甲板漂移 ≤ 0.1 m"),
    ("turn", "drift", "<=", 0.1, "3°/s 转弯：刹车停放漂移 ≤ 0.1 m"),
    ("seaway", "drift", "<=", 0.1, "横摇 ±5° / 纵摇 ±2°：刹车停放漂移 ≤ 0.1 m"),
    ("allMotion", "drift", "<=", 0.1, "转弯 + 横摇 + 纵摇叠加：刹车停放漂移 ≤ 0.1 m"),
    ("cruise", "lift", "<=", 0, "直航停放：轮子不离地"),
    ("turn", "lift", "<=", 0, "转弯停放：轮子不离地"),
    ("seaway", "lift", "<=", 0, "摇摆停放：轮子不离地"),
    ("allMotion", "lift", "<=", 0, "叠加停放：轮子不离地"),
    ("cruise", "pen", "<=", 0.0, "直航停放：机身不擦甲板"),
    ("seaway", "pen", "<=", 0.0, "摇摆停放：机身不擦甲板"),
    ("allMotion", "pen", "<=", 0.0, "叠加停放：机身不擦甲板"),
    ("freeCruise", "drift", "<=", 0.05, "不刹车、航母匀速：相对甲板不动（≤ 0.05 m / 10 s）"),
    ("accelFree", "relAft", "range", (1.2, 3.2), "不刹车、航母 0.5 m/s² 加速 6 s：飞机相对甲板向后滚 1.2–3.2 m/s（惯性，滚阻抵掉一部分；不被锚住）"),
    ("accelBraked", "drift", "<=", 0.1, "航母加速时刹车停放：漂移 ≤ 0.1 m"),
    ("taxi", "relFwd", "range", (4.7, 5.3), "Create 驱动：相对甲板 5 ± 0.3 m/s（航母 15 m/s）"),
    ("taxi", "lift", "<=", 0, "相对滑行：不离地"),
    ("landMoving", "upRel", "<=", 0.5, "行进中的航母上着舰：相对上抛 ≤ 0.5 m/s（不弹）"),
    ("landMoving", "gRatio", "range", (0.9, 1.1), "行进中着舰峰值 g 与静止甲板同场景相差 ≤ 10%"),
    ("landMoving", "pen", "<=", 0.0, "行进中着舰：机身不擦甲板"),
    ("landMoving", "lift", "<=", 0, "行进中着舰：主轮接地后不再离地"),
    ("barge", "drift", "<=", 0.1, "10 t 驳船停 20 t 飞机：飞机相对驳船漂移 ≤ 0.1 m"),
    ("barge", "sink", ">=", 0.5, "驳船被飞机压下（吃水增加 ≥ 0.5 m）——反作用力确实作用在驳船上"),
    ("barge", "motion", "<=", 0.5, "驳船 + 飞机不发散（速度 + 角速度 ≤ 0.5）"),
    ("barge", "tilt", "<=", 5.0, "驳船姿态稳定（倾角 ≤ 5°）"),
    ("barge", "lift", "<=", 0, "驳船上停放：不离地"),
    ("cruise", "react", "<=", 1e-9, "反作用力 = −Σ 轮力（逐步，相对误差 ≤ 1e-9）"),
    ("allMotion", "react", "<=", 1e-9, "叠加运动：反作用力逐步等大反向"),
    ("landMoving", "react", "<=", 1e-9, "着舰：反作用力逐步等大反向"),
    ("barge", "react", "<=", 1e-9, "驳船：反作用力逐步等大反向"),
]

PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe", "WheelGround",
        "WheelKind", "WheelCommand", "LandingGearPose", "WheelSpec", "WheelTune", "WheelBodyState", "WheelStepResult", "WheelVehicleSolver", "TrackGearbox", "TrackPose", "TrackBogie"]


def source_contracts():
    """[src] 游戏接线（需要 VS 运行时，离线只核对源码契约）。"""
    import re
    src = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
    rd = lambda f: (src / f).read_text(encoding="utf-8")
    code = lambda t: re.sub(r"/\*.*?\*/|//[^\n]*", "", t, flags=re.S)
    be, ind, deck, reg, qos, smp, sol = (rd("vehicle/wheel/WheelBlockEntityBase.java"), rd("vs2/VsWheelInducer.java"),
                                         rd("vs2/VsDeckInducer.java"), rd("vs2/DeckRegistry.java"), rd("vs2/ShipQosManager.java"),
                                         rd("vs2/DeckGroundSampler.java"), rd("vehicle/wheel/WheelVehicleSolver.java"))
    checks = [
        # TU-1 A′: the sample anchor is `sa` (= anchor when the road wheels are not dropped)
        (("DeckGroundSampler.sample(level, id, anchor" in be or ("DeckGroundSampler.sample(level, id, sa," in be
          and "WheelVec sa = sd == 0.0 ? anchor :" in be)) and ("System.nanoTime(), deckId)" in be or "System.nanoTime(), deckId, tune())" in be
                                                             # IB-1：物理用 physicsTune()（默认 = tune()，交错大轮覆盖）
                                                             or "System.nanoTime(), deckId, physicsTune())" in be),
         "[src] 起落架/车轮：先找脚下甲板船，条带与 deckId 一起交给物理线程"),
        ("WorldShipRayClip.clip(" in smp and "ownShipId)" in smp and "VsPhysics.pointToLocal(deck" in smp
         and "VsDeckInducer.getOrCreate(deck)" in smp, "[src] 甲板采样：射线跳过本船、条带在甲板船坞坐标、给甲板船挂快照发布器"),
        ("DeckRegistry.snapshot(specs[i].deckId(), now)" in ind and "solver.step(state, specs, decks," in ind
         and "DeckRegistry.addReaction(specs[i].deckId(), wf.mul(-1), r.wheelPoint()[i])" in ind,
         "[src] 飞机物理步：用甲板快照求解，反作用力 = −轮力投给甲板船"),
        ("DeckRegistry.publish(id, s, now)" in deck and "DeckRegistry.drainReaction(id)" in deck
         and "physShip.isStatic()" in deck and "applyInvariantForce" in deck and "applyInvariantTorque" in deck,
         "[src] 甲板船物理步：发布快照、施加累计反作用力（static 船跳过）"),
        ("if (s.deckId() > 0 && deckOf[i] == null) continue;" in sol, "[src] 没有甲板快照的轮子本步不接地（不拿船坞坐标当世界坐标）"),
        ("DeckRegistry.linked(id)" in qos[qos.index("private static boolean markFrozen"):][:1500],
         "[src] QoS：有接触的船对不自动冻结（手动 / 非法隔离除外）"),
    ]
    for f in ("vs2/DeckRegistry.java", "vs2/DeckSnapshot.java", "vs2/DeckSample.java", "vs2/VsDeckInducer.java", "vs2/DeckGroundSampler.java"):
        t = code(rd(f))
        checks.append((len(re.findall(r"\b(class|interface|enum|record)\s+[A-Z]\w*", t)) == 1
                       and not re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", t), f"[src] {f}: 只有一个顶层类型、无匿名类"))
    return checks


def find_java(jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        return None, None
    return javac, str(Path(javac).with_name("java" + suffix))


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    args = ap.parse_args()
    javac, java = find_java(args.jdk or os.environ.get("JAVA_HOME"))
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    root = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
    with tempfile.TemporaryDirectory(prefix="radar-deck-sim-") as d:
        h = Path(d) / "DeckSimProbe.java"
        h.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", d, *[str(root / f"{n}.java") for n in PURE], str(h)], check=True)
        out = subprocess.run([java, "-cp", d, "com.yourname.radaraddon.vehicle.wheel.DeckSimProbe"],
                             check=True, capture_output=True, text=True).stdout
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        return 1
    metrics = {}
    for line in out.splitlines():
        parts = line.split(" ", 3)
        if len(parts) == 4 and parts[0] == "M":
            metrics.setdefault(parts[1], {})[parts[2]] = float(parts[3])
    fails = []
    for scen, key, op, thr, label in GATES:
        v = metrics.get(scen, {}).get(key)
        if v is None:
            fails.append(f"missing {scen}.{key}")
            continue
        ok = v <= thr if op == "<=" else v >= thr if op == ">=" else thr[0] <= v <= thr[1]
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{scen:12s} {key:9s} {v:.4g}  {label}")
        if not ok:
            fails.append(f"{scen}.{key}")
    for ok, label in source_contracts():
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
        if not ok:
            fails.append(label)
    if args.verbose:
        for s, m in sorted(metrics.items()):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(m.items())))
    n = len(GATES) + len(source_contracts())
    print("FAILED %d / %d" % (len(fails), n) if fails else "ALL PASSED (%d gates)" % n)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
