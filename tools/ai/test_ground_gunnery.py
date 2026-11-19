#!/usr/bin/env python3
"""GV-3 L7 离线闭环：炮塔伺服 + 稳定器 + CBC 弹道火控（无 Minecraft / 无 VS）。

编译生产类 `ai/ground/gun/GroundGunFrame|GroundGunSpec|GroundTurretPort|GroundGunnery` 与 `firecontrol/FireControlSolver` 一族
（Vec3 用替身），本文件内的台架实现 GroundTurretPort：
- 车体：按记录的姿态序列运动（静止 / 匀速 8 m/s 小颠簸 / 10 m/s 大颠簸 + 冲击 / 蛇行转向 / 原地转向），240 Hz 预计算、插值；
  VS 异步：开炮用的车体姿态比 AI 读到的晚 0–1/60 s（随机）；
- 转台：ordinance_tel 一级方位伺服同游戏（按 slew/20 步进、最短路，下一 tick 生效）；CBC 炮座俯仰立即生效（同 drivePitch）；
- 装填：CBC 速射闩（先弹后药筒，每次 40 tick 装填冷却）；
- 炮弹：CBC 积分（pos += v + a/2，阻力 = 0.01×|v|，g = −0.05），出膛点 = 耳轴 + 4 格，速度 = 8 格/tick + VS 加的船体点速度/20，
  原版 shoot 散布（三角分布 0.0172275×0.025）；目标为有朝向的盒子（坦克 5×2.5×7 m、步兵 0.6×1.8 m），平地。

指标：首发命中率、全部命中率、首发用时、开火时瞄准误差、稳定跟踪误差、俯角表违例、每 tick 用时。
坐标：船坞↔世界专项（TK-001 类）。变异：源码替换后重编译，指定门必须失败（≥5 条）。

Run: python tools/ai/test_ground_gunnery.py [--verbose] [--no-mutations]
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
GUN = REPO / "src/main/java/com/yourname/radaraddon/ai/ground/gun"
FC = REPO / "src/main/java/com/yourname/radaraddon/firecontrol"
# CREW-P3 (card 4-2): the crew port's ammo choice is the real pure class; the harness port counts a vehicle's containers with it
CREW = REPO / "src/main/java/com/yourname/radaraddon/crew"
CREW_FILES = ["CrewAmmoRules", "CrewLoadOps", "CrewLoadStep"]
PURE = ["GroundGunFrame", "GroundGunSpec", "GroundTurretPort", "GroundGunnery", "GroundMountServo", "GroundGunHold"]
FC_FILES = ["FireControlSolver", "FireControlSolution", "FireControlPitchResult", "FireControlSimHit",
            "FireControlWarmStart", "FireControlWarmEntry"]

VEC3 = r'''package net.minecraft.world.phys;
public class Vec3 {
 public final double x, y, z; public static final Vec3 ZERO = new Vec3(0, 0, 0);
 public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
 public Vec3 add(double a, double b, double c) { return new Vec3(x + a, y + b, z + c); }
 public Vec3 add(Vec3 v) { return new Vec3(x + v.x, y + v.y, z + v.z); }
 public Vec3 subtract(Vec3 v) { return new Vec3(x - v.x, y - v.y, z - v.z); }
 public Vec3 scale(double t) { return new Vec3(x * t, y * t, z * t); }
 public double dot(Vec3 v) { return x * v.x + y * v.y + z * v.z; }
 public double lengthSqr() { return dot(this); }
 public double length() { return Math.sqrt(lengthSqr()); }
 public Vec3 normalize() { double l = length(); return l < 1e-4 ? ZERO : new Vec3(x / l, y / l, z / l); }
 public double distanceTo(Vec3 v) { return subtract(v).length(); }
 public Vec3 cross(Vec3 v) { return new Vec3(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x); }
 public double horizontalDistance() { return Math.sqrt(x * x + z * z); }
 public double horizontalDistanceSqr() { return x * x + z * z; }
}
'''

SOURCE = r'''
package com.yourname.radaraddon.ai.ground.gun;

import java.util.*;

public class GroundGunSimProbe {
 static final double DT = 0.05;
 static final int SUB = 12;              // 240 Hz pose table
 // ship-local (x = left, y = up from the ground under the TEL, z = nose) — blueprint: TEL at the origin column
 static final double[] COM = {0.02, 1.0, -0.21};
 static final double TRUNNION_Y = 2.0, TRUNNION_R = 1.0, SPAWN = 4.0, MUZZLE = 8.0;
 static final double SPREAD = 0.025;

 static void out(String s, String k, double v) { System.out.println("M " + s + " " + k + " " + v); }

 // ---------------- hull ----------------
 static final class Hull {
  final double[][] pose; final int n; final double t1;
  Hull(String kind, double seconds, long seed, double yaw0) {
   Random r = new Random(seed);
   n = (int) Math.ceil(seconds * 20 * SUB) + 2 * SUB + 2; t1 = seconds; pose = new double[n][];
   double speed = 0, ap = 0, ar = 0, heave = 0; double jolt = 0;
   switch (kind) {
    case "static": break;
    case "cruise": speed = 8; ap = 0.8; ar = 0.6; heave = 0.04; break;
    case "rough": speed = 10; ap = 2.5; ar = 1.8; heave = 0.10; jolt = 4.0; break;
    case "turning": speed = 6; ap = 0.8; ar = 0.8; heave = 0.04; break;
    case "pivot": speed = 0; ap = 0.3; ar = 0.3; break;
    default: throw new IllegalArgumentException(kind);
   }
   double p1 = r.nextDouble() * 6.28, p2 = r.nextDouble() * 6.28, p3 = r.nextDouble() * 6.28, p4 = r.nextDouble() * 6.28;
   double f1 = 0.8 + 0.3 * r.nextDouble(), f2 = 2.0 + 0.6 * r.nextDouble(), f3 = 0.6 + 0.3 * r.nextDouble();
   List<double[]> jolts = new ArrayList<>();
   if (jolt > 0) for (double tj = 1.0 + 2.0 * r.nextDouble(); tj < seconds + 1; tj += 2.0 + 2.0 * r.nextDouble())
    jolts.add(new double[] {tj, jolt * (0.6 + 0.4 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1)});
   double yaw = yaw0, x = 0, z = 0;
   double h = 1.0 / (20 * SUB);
   for (int i = 0; i < n; i++) {
    double t = i * h;
    double yawRate = 0;
    if (kind.equals("turning")) yawRate = 10.0 * Math.sin(2 * Math.PI * t / 8.0);
    if (kind.equals("pivot")) yawRate = (t > 1.0 && t < 4.0) ? 20.0 : (t >= 6.0 && t < 7.5 ? -14.0 : 0.0);
    double pitch = ap * (Math.sin(2 * Math.PI * f1 * t + p1) + 0.5 * Math.sin(2 * Math.PI * f2 * t + p2));
    double roll = ar * (Math.sin(2 * Math.PI * f3 * t + p3) + 0.4 * Math.sin(2 * Math.PI * f2 * 0.9 * t + p4));
    for (double[] j : jolts) { double dt = t - j[0]; if (dt > 0) pitch += j[1] * Math.exp(-dt / 0.4) * Math.sin(2 * Math.PI * 2.0 * dt); }
    double y = heave * Math.sin(2 * Math.PI * 1.3 * t + p2);
    pose[i] = new double[] {x, y, z, yaw, pitch, roll};
    yaw += yawRate * h;
    x += -Math.sin(Math.toRadians(yaw)) * speed * h;
    z += Math.cos(Math.toRadians(yaw)) * speed * h;
   }
  }
  double[] raw(double t) {
   double f = Math.max(0, t) * 20 * SUB; int i = Math.min(n - 2, (int) Math.floor(f)); double a = f - i;
   double[] p = pose[i], q = pose[i + 1], o = new double[6];
   for (int k = 0; k < 6; k++) o[k] = p[k] * (1 - a) + q[k] * a;
   return o;
  }
  /** ship -> world quaternion */
  double[] quat(double t) {
   double[] p = raw(t);
   double[] f = GroundGunFrame.dir(p[3], p[4]);
   double[] up0 = {0, 1, 0};
   double[] right = norm(cross(f, up0));
   double[] up = cross(right, f);
   double c = Math.cos(Math.toRadians(p[5])), s = Math.sin(Math.toRadians(p[5]));
   double[] r2 = {right[0] * c + up[0] * s, right[1] * c + up[1] * s, right[2] * c + up[2] * s};
   double[] u2 = {up[0] * c - right[0] * s, up[1] * c - right[1] * s, up[2] * c - right[2] * s};
   // columns: local x = left = -right, y = up, z = nose
   double[][] m = {{-r2[0], u2[0], f[0]}, {-r2[1], u2[1], f[1]}, {-r2[2], u2[2], f[2]}};
   return fromMatrix(m);
  }
  double[] origin(double t) { double[] p = raw(t); return new double[] {p[0], p[1], p[2]}; }
  double[] com(double t) { return GroundGunFrame.add(origin(t), GroundGunFrame.rotate(quat(t), COM), 1.0); }
  double[] omega(double t) {
   double e = 1.0 / (20 * SUB);
   double[] a = quat(t - e), b = quat(t + e);
   double[] d = GroundGunFrame.multiply(b, new double[] {-a[0], -a[1], -a[2], a[3]});
   if (d[3] < 0) d = new double[] {-d[0], -d[1], -d[2], -d[3]};
   double sn = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
   double ang = 2 * Math.atan2(sn, d[3]);
   if (sn < 1e-12) return new double[3];
   double k = ang / (2 * e) / sn;
   return new double[] {d[0] * k, d[1] * k, d[2] * k};
  }
  double[] linVel(double t) {
   double e = 1.0 / (20 * SUB);
   double[] a = com(t - e), b = com(t + e);
   return new double[] {(b[0] - a[0]) / (2 * e), (b[1] - a[1]) / (2 * e), (b[2] - a[2]) / (2 * e)};
  }
  double[] pointVel(double t, double[] p) {
   double[] w = omega(t), r = sub(p, com(t)), l = linVel(t);
   double[] c = cross(w, r);
   return new double[] {l[0] + c[0], l[1] + c[1], l[2] + c[2]};
  }
  double[] toWorld(double t, double[] local) { return GroundGunFrame.add(origin(t), GroundGunFrame.rotate(quat(t), local), 1.0); }
 }

 static double[] cross(double[] a, double[] b) { return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }
 static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
 static double[] norm(double[] a) { double l = GroundGunFrame.length(a); return new double[] {a[0] / l, a[1] / l, a[2] / l}; }
 static double[] fromMatrix(double[][] m) {
  double tr = m[0][0] + m[1][1] + m[2][2], x, y, z, w;
  if (tr > 0) { double s = Math.sqrt(tr + 1) * 2; w = s / 4; x = (m[2][1] - m[1][2]) / s; y = (m[0][2] - m[2][0]) / s; z = (m[1][0] - m[0][1]) / s; }
  else if (m[0][0] > m[1][1] && m[0][0] > m[2][2]) { double s = Math.sqrt(1 + m[0][0] - m[1][1] - m[2][2]) * 2; w = (m[2][1] - m[1][2]) / s; x = s / 4; y = (m[0][1] + m[1][0]) / s; z = (m[0][2] + m[2][0]) / s; }
  else if (m[1][1] > m[2][2]) { double s = Math.sqrt(1 + m[1][1] - m[0][0] - m[2][2]) * 2; w = (m[0][2] - m[2][0]) / s; x = (m[0][1] + m[1][0]) / s; y = s / 4; z = (m[1][2] + m[2][1]) / s; }
  else { double s = Math.sqrt(1 + m[2][2] - m[0][0] - m[1][1]) * 2; w = (m[1][0] - m[0][1]) / s; x = (m[0][2] + m[2][0]) / s; y = (m[1][2] + m[2][1]) / s; z = s / 4; }
  double l = Math.sqrt(x * x + y * y + z * z + w * w);
  return new double[] {x / l, y / l, z / l, w / l};
 }

 // ---------------- target ----------------
 static final class Target {
  double[] p0, v; double weave, period, heading; double[] half;
  double[] pos(double t) {
   double s = weave * Math.sin(2 * Math.PI * t / period);
   double[] side = {Math.cos(Math.toRadians(heading)), 0, Math.sin(Math.toRadians(heading))};
   return new double[] {p0[0] + v[0] * t + side[0] * s, p0[1] + v[1] * t, p0[2] + v[2] * t + side[2] * s};
  }
  double[] vel(double t) {
   double ds = weave * 2 * Math.PI / period * Math.cos(2 * Math.PI * t / period);
   double[] side = {Math.cos(Math.toRadians(heading)), 0, Math.sin(Math.toRadians(heading))};
   return new double[] {v[0] + side[0] * ds, v[1], v[2] + side[2] * ds};
  }
  /** distance from a point to the target box (0 = inside) */
  double dist(double t, double[] p) {
   double[] c = pos(t);
   double[] d = sub(p, c);
   double h = Math.toRadians(heading);
   double fx = -Math.sin(h), fz = Math.cos(h);
   double along = d[0] * fx + d[2] * fz, across = d[0] * fz - d[2] * fx;
   double ex = Math.max(0, Math.abs(across) - half[0]), ey = Math.max(0, Math.abs(d[1]) - half[1]), ez = Math.max(0, Math.abs(along) - half[2]);
   return Math.sqrt(ex * ex + ey * ey + ez * ez);
  }
 }

 // ---------------- turret port ----------------
 static class Sim implements GroundTurretPort {
  final Hull hull; final Random rnd; long tick; double t;
  double yaw, yawTarget, slew = 24, pitch, pitchCmd; int bore = BORE_READY; int cooldown;
  /** CBC fires with toGlobalVector(…, 0): the elevation may only take effect on the next entity tick */
  boolean pitchLag;
  boolean noSkew;
  final List<double[]> shots = new ArrayList<>(); // {x,y,z,vx,vy,vz,t0,done,hit,miss,errAtFire}
  int commands, violations; double worstViolation;
  GroundGunSpec spec;
  Sim(Hull h, long seed) { hull = h; rnd = new Random(seed); }
  void beTick() {
   t = tick * DT;
   if (pitchLag) pitch = pitchCmd;
   double diff = GroundGunFrame.wrap(yawTarget - yaw), step = slew / 20.0;
   yaw = GroundGunFrame.wrap(yaw + Math.max(-step, Math.min(step, diff)));
   if (cooldown > 0) cooldown--;
   if (pitchPending && tick - lastPacket >= 2) { packets++; lastPacket = tick; pitchPending = false; }
   double rel = GroundGunFrame.wrap(yaw - spec.hullYawLocal);
   double lo = spec.minElev(rel);
   if (pitch < lo - 0.01) { violations++; worstViolation = Math.max(worstViolation, lo - pitch); }
  }
  public boolean alive() { return true; }
  public long gameTime() { return tick; }
  public double[] shipRotation() { return hull.quat(t); }
  public double[] shipOmega() { return hull.omega(t); }
  public double[] shipWorld() { return hull.com(t); }
  public double[] pointVelocity(double[] p) { return hull.pointVel(t, p); }
  double[] trunnionLocal(double y) { double[] d = GroundGunFrame.dir(y, 0); return new double[] {d[0] * TRUNNION_R, TRUNNION_Y, d[2] * TRUNNION_R}; }
  public double[] trunnionWorld() { return hull.toWorld(t, trunnionLocal(yaw)); }
  public double gunYawLocal() { return yaw; }
  public double gunPitchLocal() { return pitch; }
  // packets as the game sends them: a TEL target change = one BE packet (setTargetAngle → sendData); a pitch change marks
  // the nest signature, sent by syncNest at most every 2 ticks unless a yaw packet already carried it
  int packets; boolean pitchPending; long lastPacket = -99;
  public void command(double y, double p, double s, boolean urgent) {
   commands++;
   if (Math.abs(GroundGunFrame.wrap(y - yawTarget)) > 1e-4) { packets++; lastPacket = tick; pitchPending = false; }
   if (Math.abs(p - pitchCmd) > 1e-6) pitchPending = true;
   yawTarget = y; pitchCmd = p; if (!pitchLag) pitch = p; slew = s;
  }
  public int bore() { return bore; }
  public boolean insert(boolean cartridge) {
   if (cooldown > 0) return false;
   if (!cartridge && bore == BORE_EMPTY) { bore = BORE_SHOT; cooldown = 40; return true; }
   if (cartridge && bore == BORE_SHOT) { bore = BORE_READY; cooldown = 40; return true; }
   return false;
  }
  public boolean fire() {
   if (bore != BORE_READY) return false;
   bore = BORE_EMPTY;
   double tf = t + (noSkew ? 0 : rnd.nextDouble() / 60.0);
   double[] q = hull.quat(tf);
   double[] dir = GroundGunFrame.rotate(q, GroundGunFrame.dir(yaw, pitch));
   double a = 0.0172275 * SPREAD;
   dir = norm(new double[] {dir[0] + tri(a), dir[1] + tri(a), dir[2] + tri(a)});
   double[] tr = hull.toWorld(tf, trunnionLocal(yaw));
   double[] sp = GroundGunFrame.add(tr, dir, SPAWN);
   double[] u = hull.pointVel(tf, sp);
   shots.add(new double[] {sp[0], sp[1], sp[2], dir[0] * MUZZLE + u[0] / 20, dir[1] * MUZZLE + u[1] / 20, dir[2] * MUZZLE + u[2] / 20,
     tick, 0, 0, 1e9, 0});
   return true;
  }
  double tri(double a) { return a * (rnd.nextDouble() - rnd.nextDouble()); }
  void flyShots(Target tg) {
   for (double[] s : shots) {
    if (s[7] != 0) continue;
    if (tick - s[6] > 200) { s[7] = 1; continue; }
    double[] p = {s[0], s[1], s[2]}, v = {s[3], s[4], s[5]};
    double sp = GroundGunFrame.length(v);
    double drag = Math.min(0.01 * sp, sp);
    double[] a = {-v[0] / sp * drag, -v[1] / sp * drag - 0.05, -v[2] / sp * drag};
    double[] np = {p[0] + v[0] + 0.5 * a[0], p[1] + v[1] + 0.5 * a[1], p[2] + v[2] + 0.5 * a[2]};
    for (int k = 1; k <= 24; k++) {
     double f = k / 24.0;
     double[] q = {p[0] + (np[0] - p[0]) * f, p[1] + (np[1] - p[1]) * f, p[2] + (np[2] - p[2]) * f};
     double d = tg.dist((tick - 1 + f) * DT, q);
     s[9] = Math.min(s[9], d);
     if (d <= 0) { s[7] = 1; s[8] = 1; break; }
     if (q[1] < 0) { s[7] = 1; break; }
    }
    s[0] = np[0]; s[1] = np[1]; s[2] = np[2];
    s[3] = v[0] + a[0]; s[4] = v[1] + a[1]; s[5] = v[2] + a[2];
   }
  }
 }

 // ---------------- engagements ----------------
 static final class Stats {
  int eng, firstHit, firstShots, shots, hits; double tFirst, errAtFire, errSum; int errN; double errP95; List<Double> errs = new ArrayList<>();
  long nanos, ticks; int violations, commands; double worstViolation;
 }

 static Target tankAt(double range, double azDeg, double h, double speed, double crossDeg, double weave) {
  Target t = new Target();
  double[] d = GroundGunFrame.dir(azDeg, 0);
  t.half = new double[] {2.5, 1.25, 3.5};
  t.p0 = new double[] {d[0] * range, h + t.half[1], d[2] * range};
  t.heading = azDeg + crossDeg;
  double[] hv = GroundGunFrame.dir(t.heading, 0);
  t.v = new double[] {hv[0] * speed, 0, hv[2] * speed};
  t.weave = weave; t.period = 9.0;
  return t;
 }

 static boolean LAG;
 static Stats engage(String hullKind, double range, double speed, double crossDeg, double weave, boolean infantry, int n, long seed0, double azSpread, int shotsPer) {
  Stats st = new Stats();
  for (int e = 0; e < n; e++) {
   long seed = seed0 * 1000 + e;
   Random r = new Random(seed);
   double yaw0 = r.nextDouble() * 360 - 180;
   Hull hull = new Hull(hullKind, 26, seed, yaw0);
   Sim sim = new Sim(hull, seed);
   GroundGunSpec spec = GroundGunSpec.t72(null);
   sim.spec = spec; sim.pitchLag = LAG;
   double az = yaw0 + (r.nextDouble() * 2 - 1) * azSpread;
   Target tg = tankAt(range, az, 0, speed, crossDeg, weave);
   if (infantry) { tg.half = new double[] {0.3, 0.9, 0.3}; tg.p0[1] = 0.9; }
   GroundGunnery g = new GroundGunnery(sim, spec, seed);
   int fired = 0; boolean first = true;
   for (int k = 0; k < 20 * 24; k++) {
    sim.tick = k; sim.beTick();
    sim.flyShots(tg);
    double t = k * DT;
    g.aimAt(tg.pos(t), tg.vel(t), infantry ? 0.4 : 2.0);
    long t0 = System.nanoTime();
    g.tick();
    st.nanos += System.nanoTime() - t0; st.ticks++;
    if (fired > 0 && k > 40 && g.blockReason().equals("reloading")) { st.errs.add(g.aimError()); }
    if (fired < shotsPer && g.ready()) {
     double err = g.aimError();
     if (g.fire()) {
      fired++; st.shots++; st.errAtFire += err;
      if (first) { st.tFirst += t; first = false; }
     }
    }
   }
   for (int k = 20 * 24; k < 20 * 34; k++) { sim.tick = k; sim.flyShots(tg); }
   for (int i = 0; i < sim.shots.size(); i++) {
    boolean hit = sim.shots.get(i)[8] > 0;
    if (hit) st.hits++;
    if (i == 0) { st.firstShots++; if (hit) st.firstHit++; }
   }
   st.eng++;
   st.violations += sim.violations; st.commands += sim.packets; st.worstViolation = Math.max(st.worstViolation, sim.worstViolation);
  }
  Collections.sort(st.errs);
  if (!st.errs.isEmpty()) {
   double sum = 0; for (double x : st.errs) sum += x;
   st.errSum = sum / st.errs.size();
   st.errP95 = st.errs.get((int) Math.floor(0.95 * (st.errs.size() - 1)));
  }
  return st;
 }

 static void report(String name, Stats s) {
  out(name, "firstHit", s.firstShots == 0 ? 0 : (double) s.firstHit / s.firstShots);
  out(name, "firstShots", s.firstShots);
  out(name, "engagements", s.eng);
  out(name, "hitRate", s.shots == 0 ? 0 : (double) s.hits / s.shots);
  out(name, "tFirst", s.firstShots == 0 ? 99 : s.tFirst / s.firstShots);
  out(name, "errAtFire", s.shots == 0 ? 99 : s.errAtFire / s.shots);
  out(name, "trackErrMean", s.errSum);
  out(name, "trackErrP95", s.errP95);
  out(name, "usPerTick", s.ticks == 0 ? 0 : s.nanos / 1000.0 / s.ticks);
  out(name, "violations", s.violations);
  out(name, "packetsPerSec", s.ticks == 0 ? 0 : s.commands * 20.0 / s.ticks);
 }

 // ---------------- stabiliser hold: fixed far point, hull moving, report error while laid ----------------
 static void stab(String name, String hullKind, int n) {
  List<Double> errs = new ArrayList<>(); int fired = 0, ready = 0, ticks = 0;
  for (int e = 0; e < n; e++) {
   Hull hull = new Hull(hullKind, 26, 77 + e, 0);
   Sim sim = new Sim(hull, 77 + e); GroundGunSpec spec = GroundGunSpec.t72(null); sim.spec = spec; sim.bore = Sim.BORE_READY;
   GroundGunnery g = new GroundGunnery(sim, spec, 77 + e);
   for (int k = 0; k < 20 * 24; k++) {
    sim.tick = k; sim.beTick();
    double t = k * DT;
    double[] o = hull.origin(t);
    double[] aim = {o[0] + 300 * Math.sin(Math.toRadians(-40)), 1.25, o[2] + 300 * Math.cos(Math.toRadians(-40))};
    g.aimAt(aim, new double[3]);
    g.tick();
    if (k > 60) { errs.add(g.aimError()); ticks++; if (g.ready()) ready++; }
   }
  }
  Collections.sort(errs);
  double sum = 0; for (double x : errs) sum += x;
  out(name, "errMean", sum / errs.size());
  out(name, "errP50", errs.get(errs.size() / 2));
  out(name, "errP95", errs.get((int) (0.95 * (errs.size() - 1))));
  out(name, "readyFrac", (double) ready / ticks);
 }

 // ---------------- depression sweep: low front target then one behind ----------------
 // GV-9: the T-72 table is flat (-6 deg all round: the gun sits two blocks over the TAOV mount), which would make the sweep clamp
 // untestable; the swing runs on a fixed uneven fixture (the GV-3 low-turret profile) because the clamp rule itself is table-agnostic.
 static final double[] SWING_TABLE = {-6.0, -6.0, -5.25, -5.25, -2.0, -2.0, -1.75, -1.75, -1.75, -2.0, -2.25, -2.5, -2.75, -3.0, -3.25,
  -3.5, -3.5, -4.0, -4.0, -4.0, -3.5, -3.5, -3.25, -3.0, -2.75, -2.5, -2.25, -2.0, -1.75, -1.75, -1.75, -1.75, -1.5, -1.5, -1.5, -1.5,
  -2.25, -1.5, -1.5, -1.5, -1.5, -1.75, -1.75, -1.75, -1.75, -2.0, -2.25, -2.5, -2.75, -3.0, -3.25, -3.5, -3.5, -4.0, -4.0, -4.0, -3.5,
  -3.5, -3.25, -3.0, -2.75, -2.5, -2.25, -2.0, -1.75, -1.75, -1.75, -2.0, -2.0, -5.25, -5.25, -6.0};

 // ---------------- GV-9: CBC mount laid by TAOV's law (GroundMountServo), integrated the way CBC's CannonMountBlockEntity.tick does ----------------
 // CBC: cannonYaw = (cannonYaw - 0.0375 * yawSpeed) % 360; cannonPitch = clamp(cannonPitch + 0.0375 * pitchSpeed * s), s = +1 when
 // (initial direction positive) == (axis X) else -1 (convertToAngular = rpm * 0.3, * 0.125). Directions: {name, stepX, stepZ, initial yaw}.
 static void mountServo() {
  Object[][] dirs = {{"south", 0, 1, 0.0}, {"west", -1, 0, 90.0}, {"north", 0, -1, 180.0}, {"east", 1, 0, 270.0}};
  for (Object[] d : dirs) {
   int sx = (Integer) d[1], sz = (Integer) d[2];
   boolean flip = GroundMountServo.pitchFlip(sx, 0, sz);
   boolean cbcFlag = (sx + sz > 0) == (sx != 0);   // CBC's own flag, written out independently of the servo
   double s = cbcFlag ? 1.0 : -1.0;
   GroundMountServo sv = new GroundMountServo();
   double[] st = {(Double) d[3], 0.0};
   sv.cmdYaw = GroundGunFrame.wrap((Double) d[3] + 60.0); sv.cmdPitch = 10.0;
   for (int k = 0; k < 120; k++) cbcMount(sv, st, flip, s);
   double yawErr = Math.abs(GroundGunFrame.wrap(sv.cmdYaw - st[0])), pitchErr = Math.abs(sv.cmdPitch - st[1]);
   sv.cmdPitch = -4.0;
   sv.cmdYaw = 170.0;
   for (int k = 0; k < 160; k++) cbcMount(sv, st, flip, s);
   yawErr = Math.max(yawErr, Math.abs(GroundGunFrame.wrap(sv.cmdYaw - st[0])));
   pitchErr = Math.max(pitchErr, Math.abs(sv.cmdPitch - st[1]));
   sv.cmdYaw = -170.0;                              // 20 deg across the wrap; the long way round is 340
   int settle = 0;
   while (settle < 400 && Math.abs(GroundGunFrame.wrap(sv.cmdYaw - st[0])) > 0.5) { cbcMount(sv, st, flip, s); settle++; }
   String n = "mount_servo_" + d[0];
   out(n, "yawErr", yawErr); out(n, "pitchErr", pitchErr); out(n, "wrapSettle", settle);
  }
 }

 static void cbcMount(GroundMountServo sv, double[] st, boolean flip, double s) {
  double[] v = sv.step(st[0], st[1], 0.0, flip);
  st[0] = (st[0] - 0.0375 * v[0]) % 360.0;
  st[1] = Math.max(-10.0, Math.min(20.0, st[1] + 0.0375 * v[1] * s));
 }

 static void swing() {
  Hull hull = new Hull("static", 30, 5, 0);
  Sim sim = new Sim(hull, 5); GroundGunSpec spec = GroundGunSpec.t72(SWING_TABLE); sim.spec = spec;
  GroundGunnery g = new GroundGunnery(sim, spec, 5);
  double worstLow = 0;
  for (int k = 0; k < 20 * 30; k++) {
   sim.tick = k; sim.beTick();
   double[] aim = k < 200 ? new double[] {0, -30, 150} : (k < 400 ? new double[] {-150, -30, 0} : new double[] {20, -30, -150});
   g.aimAt(aim, new double[3]);
   g.tick();
   if (k == 199) worstLow = sim.pitch;
  }
  out("swing", "violations", sim.violations);
  out("swing", "worstDeg", sim.worstViolation);
  out("swing", "frontPitch", worstLow);
  out("swing", "finalYaw", sim.yaw);
 }

 // ---------------- engagement limits: beyond +14 deg, below the depression ----------------
 static void limits() {
  // GV-9: below_60 is under CBC's own 30 deg floor (refused); close_low_25 is a player 25 m ahead and 4 m down (about -12 deg, refused
  // by the old T-72 -6 deg floor, 10-31 "没开火：below depression limit"; the hull ahead allows -24 deg)
  String[] names = {"beyond_600", "below_60", "close_low_25"};
  double[][] aims = {{0, 1.25, 600}, {0, -40, 60}, {0, -4, 25}};
  for (int i = 0; i < 3; i++) {
   Hull hull = new Hull("static", 20, 40 + i, 0);
   Sim sim = new Sim(hull, 40 + i); GroundGunSpec spec = GroundGunSpec.t72(null); sim.spec = spec;
   GroundGunnery g = new GroundGunnery(sim, spec, 40 + i);
   int shots = 0;
   for (int k = 0; k < 20 * 15; k++) {
    sim.tick = k; sim.beTick();
    g.aimAt(aims[i], null);
    g.tick();
    if (g.ready() && g.fire()) shots++;
   }
   out(names[i], "shots", shots);
   String why = g.blockReason();
   out(names[i], "reasonOk", (i == 2 ? !why.contains("limit") : why.equals(i == 0 ? "above elevation limit" : "below depression limit")) ? 1 : 0);
   System.out.println("R " + names[i] + " " + g.blockReason() + " pitch=" + sim.pitch);
  }
 }

 // ---------------- frames (TK-001 class) ----------------
 static int fails;
 static void check(String name, boolean ok, String info) { System.out.println("C " + (ok ? "PASS" : "FAIL") + " " + name + " " + info); if (!ok) fails++; }

 static void frames() {
  Random r = new Random(9);
  double worstInv = 0, worstDir = 0;
  for (int i = 0; i < 2000; i++) {
   double[] q = norm4(new double[] {r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextGaussian()});
   double[] v = {r.nextGaussian(), r.nextGaussian(), r.nextGaussian()};
   double[] back = GroundGunFrame.inverseRotate(q, GroundGunFrame.rotate(q, v));
   worstInv = Math.max(worstInv, GroundGunFrame.length(sub(back, v)));
   double y = r.nextDouble() * 360 - 180, p = r.nextDouble() * 170 - 85;
   double[] d = GroundGunFrame.dir(y, p);
   net.minecraft.world.phys.Vec3 fd = com.yourname.radaraddon.firecontrol.FireControlSolver.aimDirection(y, p);
   worstDir = Math.max(worstDir, GroundGunFrame.length(sub(d, new double[] {fd.x, fd.y, fd.z})));
   worstDir = Math.max(worstDir, Math.abs(GroundGunFrame.wrap(GroundGunFrame.yawDeg(d) - y)) + Math.abs(GroundGunFrame.pitchDeg(d) - p));
  }
  check("frame-inverse", worstInv < 1e-12, "max " + worstInv);
  check("frame-dir-matches-solver", worstDir < 1e-9, "max " + worstDir);
  // hull yawed 90 deg right (nose west = MC yaw 90): a target due west is straight ahead in the ship frame
  Hull h = new Hull("static", 2, 1, 90);
  double[] q = h.quat(0);
  double[] la = GroundGunFrame.localAim(q, new double[3], 0.05, new double[] {-1, 0, 0});
  check("frame-yawed-hull-ahead", Math.abs(la[0]) < 1e-6 && Math.abs(la[1]) < 1e-6, la[0] + "," + la[1]);
  la = GroundGunFrame.localAim(q, new double[3], 0.05, new double[] {0, 0, 1});
  check("frame-yawed-hull-left", Math.abs(GroundGunFrame.wrap(la[0] + 90)) < 1e-6, "south seen from a west-facing hull at local yaw " + la[0]);
  // hull pitched 10 deg nose up: a level world target is 10 deg below the ship horizon
  Hull hp = new Hull("static", 2, 1, 0);
  hp.pose[0][4] = 10; hp.pose[1][4] = 10;
  la = GroundGunFrame.localAim(hp.quat(0), new double[3], 0.0, new double[] {0, 0, 1});
  check("frame-pitched-hull", Math.abs(la[1] + 10) < 1e-6, "local pitch " + la[1]);
  // prediction: yawing at 20 deg/s, a command for the next tick leads by 1 deg
  double[] w = {0, Math.toRadians(-20), 0};
  double[] la0 = GroundGunFrame.localAim(new double[] {0, 0, 0, 1}, w, 0.05, new double[] {0, 0, 1});
  check("frame-predict-one-tick", Math.abs(Math.abs(la0[0]) - 1.0) < 1e-6, "lead " + la0[0]);
  // TK-001: shipyard coordinates are never world points
  double[] ship = {120.5, 64, -300.2};
  check("tk001-accept-near", GroundGunFrame.plausibleWorld(new double[] {121, 66, -298}, ship), "");
  check("tk001-reject-shipyard", !GroundGunFrame.plausibleWorld(new double[] {-27876473.5, 66, 11523964.5}, ship), "");
  check("tk001-reject-far", !GroundGunFrame.plausibleWorld(new double[] {421, 66, -298}, ship), "");
  check("tk001-reject-nan", !GroundGunFrame.plausibleWorld(new double[] {Double.NaN, 66, -298}, ship), "");
  // gunnery refuses to aim from a shipyard trunnion
  Hull hs = new Hull("static", 4, 3, 0);
  Sim yard = new Sim(hs, 3) {
   @Override public double[] trunnionWorld() { return new double[] {-27876473.5, 66, 11523964.5}; }
  };
  yard.spec = GroundGunSpec.t72(null);
  GroundGunnery gy = new GroundGunnery(yard, yard.spec, 3);
  for (int k = 0; k < 10; k++) { yard.tick = k; yard.beTick(); gy.aimAt(new double[] {0, 1, 200}, null); gy.tick(); }
  check("tk001-gunnery-refuses-yard", !gy.ready() && yard.commands == 0 && gy.blockReason().equals("turret position not in the world"), gy.blockReason() + " commands=" + yard.commands);
 }
 static double[] norm4(double[] q) { double l = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]); return new double[] {q[0] / l, q[1] / l, q[2] / l, q[3] / l}; }

 // ---------------- reload ----------------
 static void reload() {
  Hull hull = new Hull("static", 60, 2, 0);
  Sim sim = new Sim(hull, 2); GroundGunSpec spec = GroundGunSpec.t72(null); sim.spec = spec; sim.noSkew = true;
  GroundGunnery g = new GroundGunnery(sim, spec, 2, 3);
  List<Integer> at = new ArrayList<>();
  for (int k = 0; k < 20 * 60; k++) {
   sim.tick = k; sim.beTick();
   g.aimAt(new double[] {0, 1.25, 250}, null);
   g.tick();
   if (g.ready() && g.fire()) at.add(k);
  }
  out("reload", "shots", at.size());
  out("reload", "gap", at.size() >= 2 ? (at.get(1) - at.get(0)) / 20.0 : 0);
  out("reload", "ammoLeft", g.ammo());
  out("reload", "emptyReason", g.blockReason().equals("out of ammo") ? 1 : 0);
 }

 static void debug() {
  Hull hull = new Hull("static", 26, 1, 0);
  Sim sim = new Sim(hull, 1); GroundGunSpec spec = GroundGunSpec.t72(null); sim.spec = spec;
  long seed = 1;
  Target tg = tankAt(Double.parseDouble(System.getProperty("r", "300")), 30, 0, 0, 90, 0);
  GroundGunnery g = new GroundGunnery(sim, spec, seed);
  for (int k = 0; k < 20 * 12; k++) {
   sim.tick = k; sim.beTick(); sim.flyShots(tg);
   double t = k * DT;
   g.aimAt(tg.pos(t), tg.vel(t), 2.0);
   g.tick();
   if (k % 10 == 0) System.out.println("D k=" + k + " yaw=" + sim.yaw + " pitch=" + sim.pitch + " err=" + g.aimError() + " why=" + g.blockReason() + " solved=" + g.solved() + " range=" + g.range() + " tof=" + g.timeOfFlight() + " want=" + Arrays.toString(g.wanted()));
   if (g.ready()) g.fire();
  }
  for (int k = 240; k < 400; k++) { sim.tick = k; sim.flyShots(tg); }
  for (double[] s : sim.shots) System.out.println("D shot hit=" + s[8] + " miss=" + s[9]);
 }

 // ---------------- CREW-P3: real ammo from the vehicle (CrewAmmoRules over counted containers, as CrewAmmoPort does) ----------------
 static final int SPENT = 99;                                      // a spent cartridge case (not a round)
 /**
  * The vehicle's containers and a CBC QF breech around the real {@code CrewLoadStep} (code review r1 M2: the port's sequence
  * itself runs here, not a rewrite). Items are int[]{kind} objects (identity = "the same stack").
  */
 static class CrewSim extends Sim implements com.yourname.radaraddon.crew.CrewLoadOps<int[]> {
  int ap, he, carts, spent, lastKind = -1, cancels, takes, dryRuns;
  /** How each CrewLoadStep.load call ended (index = result code). */
  final int[] results = new int[8];
  /** CBC refuses every insert (its loading cooldown never ends); cancelLoads: a mixin cancels the load after CBC "took" it
   * (CBC hands our round back, the bore stays); cancelPushesCase: cancelled, and CBC hands back the spent case instead. */
  boolean refuseAll, cancelLoads, cancelPushesCase;
  /** A spent case sits in the breech after a shot; the next shot pushed in hands it back. */
  boolean caseInBreech;
  com.yourname.radaraddon.crew.CrewLoadStep<int[]> step = new com.yourname.radaraddon.crew.CrewLoadStep<>();
  final List<Integer> firedKinds = new ArrayList<>();               // the kind of each round that left the barrel
  CrewSim(Hull h, long seed) { super(h, seed); }
  @Override public boolean fire() { boolean f = super.fire(); if (f) { firedKinds.add(lastKind); caseInBreech = true; } return f; }
  @Override public boolean insert(boolean cartridge, boolean wantHe) {
   int r = step.load(this, cartridge, wantHe, tick);
   results[r]++;
   boolean ok = r == com.yourname.radaraddon.crew.CrewLoadStep.LOADED;
   if (ok && !cartridge) lastKind = step.lastShotKind;
   return ok;
  }
  // ---- CrewLoadOps
  public int[] counts() { return new int[] {ap, he, carts}; }
  public int[] peek(int kind) { return count(kind) > 0 ? new int[] {kind} : null; }
  public int[] take(int kind) { if (count(kind) <= 0) return null; takes++; add(kind, -1); return new int[] {kind}; }
  public int[] insert(int[] item, boolean simulate) {
   if (simulate) dryRuns++;
   if (refuseAll || cooldown > 0) return item;                      // refused: the very same stack back
   boolean cart = item[0] == com.yourname.radaraddon.crew.CrewAmmoRules.CARTRIDGE;
   if (bore != com.yourname.radaraddon.crew.CrewAmmoRules.needs(cart)) return item;
   if (simulate) return new int[0];
   if (cancelPushesCase && caseInBreech) { cancels++; caseInBreech = false; cancelPushesCase = false; return new int[] {SPENT}; }
   if (cancelLoads) { cancels++; return new int[] {item[0]}; }      // our round handed back as another stack
   super.insert(cart);
   if (!cart && caseInBreech) { caseInBreech = false; return new int[] {SPENT}; }
   return new int[0];
  }
  public boolean empty(int[] item) { return item == null || item.length == 0; }
  public boolean sameKind(int[] a, int[] b) { return a != null && b != null && a.length > 0 && b.length > 0 && a[0] == b[0]; }
  public int[] copy(int[] item) { return item.clone(); }
  public void keep(int[] item) { add(item[0], +1); }
  int count(int kind) {
   return kind == com.yourname.radaraddon.crew.CrewAmmoRules.CARTRIDGE ? carts : kind == com.yourname.radaraddon.crew.CrewAmmoRules.HE ? he
     : kind == com.yourname.radaraddon.crew.CrewAmmoRules.AP ? ap : spent;
  }
  void add(int kind, int d) {
   if (kind == com.yourname.radaraddon.crew.CrewAmmoRules.CARTRIDGE) carts += d;
   else if (kind == com.yourname.radaraddon.crew.CrewAmmoRules.HE) he += d;
   else if (kind == com.yourname.radaraddon.crew.CrewAmmoRules.AP) ap += d;
   else spent += d;
  }
 }

 /** One crew gun for {@code ticks}: steady far aim, the trigger pulled whenever ready; returns rounds fired. */
 static int crewRun(CrewSim sim, GroundGunnery g, int ticks, double azDeg) {
  int fired = 0;
  for (int k = 0; k < ticks; k++) {
   sim.tick = k; sim.beTick();
   double[] o = sim.hull.origin(k * DT);
   g.aimAt(new double[] {o[0] + 250 * Math.sin(Math.toRadians(-azDeg)), 1.25, o[2] + 250 * Math.cos(Math.toRadians(azDeg))}, new double[3]);
   g.tick();
   if (g.ready() && g.fire()) fired++;
  }
  return fired;
 }

 static void crewAmmo() {
  GroundGunSpec spec = GroundGunSpec.t72(null);
  // a: 2 AP shots + 2 cartridges in the vehicle, bore empty: exactly 2 rounds in 60 s, then out of ammo with nothing made up
  CrewSim a = new CrewSim(new Hull("static", 26, 501, 0), 501); a.spec = spec; a.bore = Sim.BORE_EMPTY; a.ap = 2; a.carts = 2;
  GroundGunnery ga = new GroundGunnery(a, spec, 501, Integer.MAX_VALUE);
  int fa = crewRun(a, ga, 20 * 60, 0);
  check("crew-real-ammo-two-rounds", fa == 2 && a.ap == 0 && a.carts == 0 && a.shots.size() == 2, "fired " + fa + ", left ap " + a.ap + " carts " + a.carts);
  check("crew-real-ammo-then-stops", !ga.ready() && a.bore == Sim.BORE_EMPTY, "ready " + ga.ready() + ", bore " + a.bore + ", reason " + ga.blockReason());
  // a2: 3 AP shots but 1 cartridge: 1 round, the cartridge is what runs out (no cartridge made up)
  CrewSim a2 = new CrewSim(new Hull("static", 26, 505, 0), 505); a2.spec = spec; a2.bore = Sim.BORE_EMPTY; a2.ap = 3; a2.carts = 1;
  GroundGunnery ga2 = new GroundGunnery(a2, spec, 505, Integer.MAX_VALUE);
  int fa2 = crewRun(a2, ga2, 20 * 60, 0);
  check("crew-real-cartridges-run-out", fa2 == 1 && a2.carts == 0 && a2.ap == 2 && a2.bore == Sim.BORE_EMPTY && a2.shots.size() == 1,
    "fired " + fa2 + ", left ap " + a2.ap + " carts " + a2.carts + ", bore " + a2.bore + " (review M1: no shot taken without a cartridge)");
  // b (review H6 / Q8a): HE chosen, none aboard, 1 AP: nothing loads - no AP in its place, no HE made up
  CrewSim b = new CrewSim(new Hull("static", 26, 502, 0), 502); b.spec = spec; b.bore = Sim.BORE_EMPTY; b.ap = 1; b.he = 0; b.carts = 1;
  GroundGunnery gb = new GroundGunnery(b, spec, 502, Integer.MAX_VALUE); gb.loadHe(true);
  int fb = crewRun(b, gb, 20 * 30, 0);
  check("crew-he-none-loads-nothing", fb == 0 && b.ap == 1 && b.carts == 1 && b.he == 0 && b.bore == Sim.BORE_EMPTY
    && b.results[com.yourname.radaraddon.crew.CrewLoadStep.NONE_ABOARD] > 0 && b.results[com.yourname.radaraddon.crew.CrewLoadStep.DRY_RUN_REFUSED] == 0,
    "fired " + b.firedKinds + ", ap " + b.ap + " carts " + b.carts + ", load results " + Arrays.toString(b.results));
  // c: HE chosen and aboard: HE goes in
  CrewSim c = new CrewSim(new Hull("static", 26, 503, 0), 503); c.spec = spec; c.bore = Sim.BORE_EMPTY; c.ap = 3; c.he = 1; c.carts = 1;
  GroundGunnery gc = new GroundGunnery(c, spec, 503, Integer.MAX_VALUE); gc.loadHe(true);
  int fc = crewRun(c, gc, 20 * 30, 0);
  check("crew-he-loads-he", fc == 1 && c.firedKinds.equals(List.of(com.yourname.radaraddon.crew.CrewAmmoRules.HE)) && c.he == 0 && c.ap == 3, "fired " + c.firedKinds + ", ap " + c.ap);
  // d: the fire gate is the AI's own: loaded, target swung 120 deg away -> no round leaves until laid and steady
  CrewSim d = new CrewSim(new Hull("static", 26, 504, 0), 504); d.spec = spec; d.bore = Sim.BORE_READY; d.ap = 0; d.carts = 0;
  GroundGunnery gd = new GroundGunnery(d, spec, 504, Integer.MAX_VALUE);
  int early = 0, firstAt = -1;
  for (int k = 0; k < 20 * 20; k++) {
   d.tick = k; d.beTick();
   double[] o = d.hull.origin(k * DT);
   gd.aimAt(new double[] {o[0] + 250 * Math.sin(Math.toRadians(-120)), 1.25, o[2] + 250 * Math.cos(Math.toRadians(120))}, new double[3]);
   gd.tick();
   double err = gd.aimError();
   boolean f = gd.fire();
   if (f && firstAt < 0) firstAt = k;
   if (f && !(err <= gd.errLimit())) early++;
  }
  check("crew-fire-gate-unchanged", early == 0 && firstAt > 20, "first round at tick " + firstAt + ", fired unlaid " + early);
  // e (review H5): CBC refuses every insert (loading cooldown): nothing leaves the containers
  CrewSim e5 = new CrewSim(new Hull("static", 26, 506, 0), 506); e5.spec = spec; e5.bore = Sim.BORE_EMPTY; e5.ap = 2; e5.carts = 2; e5.refuseAll = true;
  GroundGunnery ge5 = new GroundGunnery(e5, spec, 506, Integer.MAX_VALUE);
  int fe5 = crewRun(e5, ge5, 20 * 20, 0);
  check("crew-cbc-refuse-keeps-count", fe5 == 0 && e5.ap == 2 && e5.carts == 2 && e5.bore == Sim.BORE_EMPTY && e5.takes == 0
    && e5.dryRuns <= 400 / com.yourname.radaraddon.crew.CrewLoadStep.RETRY_TICKS + 1,
    "fired " + fe5 + ", ap " + e5.ap + " carts " + e5.carts + ", taken " + e5.takes + ", dry runs " + e5.dryRuns + " in 400 t");
  // f (review H5): a mixin cancels the load after CBC "took" it (bigCannonInsert hands back another stack, the bore stays):
  // the taken item goes back - nothing eaten, the bore unchanged
  CrewSim f6 = new CrewSim(new Hull("static", 26, 507, 0), 507); f6.spec = spec; f6.bore = Sim.BORE_EMPTY; f6.ap = 2; f6.carts = 2; f6.cancelLoads = true;
  GroundGunnery gf6 = new GroundGunnery(f6, spec, 507, Integer.MAX_VALUE);
  int ff6 = crewRun(f6, gf6, 20 * 20, 0);
  check("crew-load-cancel-keeps-count", ff6 == 0 && f6.cancels > 0 && f6.ap == 2 && f6.carts == 2 && f6.bore == Sim.BORE_EMPTY
    && f6.results[com.yourname.radaraddon.crew.CrewLoadStep.LOADED] == 0 && f6.results[com.yourname.radaraddon.crew.CrewLoadStep.NOT_TAKEN] == f6.cancels,
    "fired " + ff6 + ", cancelled " + f6.cancels + ", ap " + f6.ap + " carts " + f6.carts + ", load results " + Arrays.toString(f6.results));
  // h: a shot already seated, no cartridge aboard: it waits (no cartridge made up)
  CrewSim h8 = new CrewSim(new Hull("static", 26, 508, 0), 508); h8.spec = spec; h8.bore = Sim.BORE_SHOT; h8.ap = 0; h8.carts = 0;
  GroundGunnery gh8 = new GroundGunnery(h8, spec, 508, Integer.MAX_VALUE);
  int fh8 = crewRun(h8, gh8, 20 * 20, 0);
  // code review r1 L2: a load cancelled while CBC pushes the spent case out: our round and the case both stay aboard
  CrewSim k9 = new CrewSim(new Hull("static", 26, 509, 0), 509); k9.spec = spec; k9.bore = Sim.BORE_EMPTY; k9.ap = 2; k9.carts = 2;
  k9.caseInBreech = true; k9.cancelPushesCase = true;
  int k = 0;
  for (; k < 400 && k9.cancels == 0; k++) { k9.tick = k; k9.beTick(); k9.insert(false, false); }
  check("crew-cancel-keeps-pushed-case", k9.cancels == 1 && k9.takes == 1 && k9.ap == 2 && k9.spent == 1 && k9.bore == Sim.BORE_EMPTY,
    "cancelled " + k9.cancels + " at tick " + (k - 1) + ", taken " + k9.takes + ", ap " + k9.ap + ", spent cases aboard " + k9.spent);
  // a normal load after a shot: the case CBC pushes out stays aboard (one per shot fired before the last load)
  CrewSim m10 = new CrewSim(new Hull("static", 26, 510, 0), 510); m10.spec = spec; m10.bore = Sim.BORE_EMPTY; m10.ap = 2; m10.carts = 2;
  GroundGunnery gm10 = new GroundGunnery(m10, spec, 510, Integer.MAX_VALUE);
  int fm10 = crewRun(m10, gm10, 20 * 60, 0);
  check("crew-spent-case-stays-aboard", fm10 == 2 && m10.spent == 1 && m10.caseInBreech, "fired " + fm10 + ", cases aboard " + m10.spent + ", one in the breech " + m10.caseInBreech);
  check("crew-seated-shot-waits-for-cartridge", fh8 == 0 && h8.carts == 0 && h8.bore == Sim.BORE_SHOT
    && h8.results[com.yourname.radaraddon.crew.CrewLoadStep.NONE_ABOARD] > 0 && h8.results[com.yourname.radaraddon.crew.CrewLoadStep.DRY_RUN_REFUSED] == 0,
    "fired " + fh8 + ", carts " + h8.carts + ", bore " + h8.bore + ", load results " + Arrays.toString(h8.results));
  // g (review 8.5-A): a released mount (commands cleared) is driven at zero speed whatever its angles - a later read cannot
  // put the old command back
  GroundMountServo idle = new GroundMountServo();
  boolean zero = true;
  for (double yaw = -170; yaw <= 170; yaw += 34) for (double pitch = -20; pitch <= 30; pitch += 10) {
   double[] v = idle.step(yaw, pitch, 3.0, (int) yaw % 2 == 0);
   if (v[0] != 0 || v[1] != 0) zero = false;
  }
  check("crew-released-mount-zero-speed", zero && Double.isNaN(idle.cmdYaw) && Double.isNaN(idle.cmdPitch), "");
 }

 // CREW-P3 (user 11-18 Q9): a player gunner holds the AI's gun - the AI's fire control writes nothing; let go, it lays again
 static double FAR = 250;
 static double[] aimPointAt(Sim s, int k, double azDeg) {
  double[] o = s.hull.origin(k * DT);
  return new double[] {o[0] + FAR * Math.sin(Math.toRadians(-azDeg)), 1.25, o[2] + FAR * Math.cos(Math.toRadians(azDeg))};
 }

 static void aiHold() {
  GroundGunSpec spec = GroundGunSpec.t72(null);
  long id = 901;
  GroundGunHold.clear();
  // a far target (3 km): turning the gun 20 deg off moves its line of sight from the muzzle by less than SEND_STEP_DEG, so only
  // the resync on let-go makes the AI command again (else the TEL would stay where the crew left it)
  FAR = 3000;
  Sim s = new Sim(new Hull("static", 26, 901, 0), 901); s.spec = spec; s.bore = Sim.BORE_EMPTY;
  GroundGunnery g = new GroundGunnery(s, spec, id, 10);
  int k = 0;
  for (; k < 200; k++) { s.tick = k; s.beTick(); g.aimAt(aimPointAt(s, k, 0), new double[3]); g.tick(); if (g.ready()) g.fire(); }
  // held 300 ticks: the AI keeps getting its target (az 0) while the crew turns the same TEL to az 20 through its own port
  // (front arc: no sweep lift, so the AI's own angles are unchanged - only the resync makes it command again)
  s.bore = Sim.BORE_EMPTY;                       // the crew fired: an empty breech the AI must not reload while held
  int cmd0 = s.commands, shots0 = s.shots.size(), bore0 = s.bore; boolean readyHeld = false; String why = "";
  for (; k < 500; k++) {
   s.tick = k; s.beTick();
   GroundGunHold.hold(id, k);
   s.yawTarget = 20;
   g.aimAt(aimPointAt(s, k, 0), new double[3]); g.tick();
   if (g.ready()) readyHeld = true;
   g.fire();
   why = g.blockReason();
  }
  check("q9-ai-quiet-while-held", s.commands == cmd0 && s.shots.size() == shots0 && s.bore == bore0 && !readyHeld && "crew has the gun".equals(why),
    "commands +" + (s.commands - cmd0) + ", shots +" + (s.shots.size() - shots0) + ", bore " + bore0 + "->" + s.bore + ", ready " + readyHeld + ", reason " + why);
  // let go: the AI commands at once from the gun's own pose (az 20 now) and is laid on its target (az 0) again
  GroundGunHold.release(id);
  int firstCmd = -1, laidAt = -1, cmd1 = s.commands;
  for (; k < 900; k++) {
   s.tick = k; s.beTick(); g.aimAt(aimPointAt(s, k, 0), new double[3]); g.tick();
   if (firstCmd < 0 && s.commands > cmd1) firstCmd = k;
   if (laidAt < 0 && g.aimError() <= g.errLimit() && Math.abs(GroundGunFrame.wrap(s.yaw - 20)) > 10) laidAt = k;
  }
  check("q9-ai-resumes-after-release", firstCmd == 500 && laidAt > 500 && laidAt < 900, "first AI command at " + firstCmd + ", laid again at " + laidAt);
  // a lease not renewed lapses after LEASE_TICKS: held once at 1000 -> quiet to 1040, the AI writes again at 1041
  k = 1000; s.tick = k; s.beTick(); GroundGunHold.hold(id, k); g.aimAt(aimPointAt(s, k, 0), new double[3]); g.tick();
  int cmd2 = s.commands, backAt = -1;
  for (k = 1001; k < 1100; k++) {
   s.tick = k; s.beTick(); s.yawTarget = -20;
   g.aimAt(aimPointAt(s, k, 0), new double[3]); g.tick();
   if (backAt < 0 && s.commands > cmd2) backAt = k;
  }
  check("q9-lease-expires", backAt == 1000 + GroundGunHold.LEASE_TICKS + 1, "AI writes again at " + backAt);
  FAR = 250;
  // the crew's own fire control (crewOwned) keeps laying while held
  Sim c = new Sim(new Hull("static", 26, 902, 0), 902); c.spec = spec; c.bore = Sim.BORE_READY;
  GroundGunnery gc = new GroundGunnery(c, spec, id, 10).crewOwned();
  for (k = 0; k < 100; k++) { c.tick = k; c.beTick(); GroundGunHold.hold(id, k); gc.aimAt(aimPointAt(c, k, 90), new double[3]); gc.tick(); }
  check("q9-crew-gunnery-not-quieted", c.commands > 0 && gc.aimError() < 5, "crew commands " + c.commands + ", aim error " + gc.aimError());
  // a stamp from the future (another world's clock) does not hold
  GroundGunHold.hold(id, 5000);
  check("q9-future-stamp-not-held", !GroundGunHold.held(id, 4000) && GroundGunHold.held(id, 5040) && !GroundGunHold.held(id, 5041), "");
  GroundGunHold.clear();
 }

 /** The AI's view of the same breech: its loader fills it from its virtual magazine (Sim.insert), not from the vehicle. */
 static final class AiPort implements GroundTurretPort {
  final CrewSim s;
  AiPort(CrewSim s) { this.s = s; }
  public boolean alive() { return s.alive(); }
  public long gameTime() { return s.gameTime(); }
  public double[] shipRotation() { return s.shipRotation(); }
  public double[] shipOmega() { return s.shipOmega(); }
  public double[] shipWorld() { return s.shipWorld(); }
  public double[] pointVelocity(double[] p) { return s.pointVelocity(p); }
  public double[] trunnionWorld() { return s.trunnionWorld(); }
  public double gunYawLocal() { return s.gunYawLocal(); }
  public double gunPitchLocal() { return s.gunPitchLocal(); }
  public void command(double y, double p, double sl, boolean u) { s.command(y, p, sl, u); }
  public int bore() { return s.bore(); }
  public boolean insert(boolean cartridge) { return s.insert(cartridge); }
  public boolean insert(boolean cartridge, boolean he) { return s.insert(cartridge); }
  public boolean fire() { return s.fire(); }
 }

 // CREW-P3 code review r2 H2: the AI loads its breech from its virtual magazine; a player takes the gun, fires that round, gets
 // up, the AI loads again... every round the crew did not load is charged to the AI's magazine (GroundGunBackend.fire does
 // exactly this: CrewLoadStep.takeOwnShot false -> GroundGunnery.chargeRound), so 10 cycles fire only the 3 it holds
 static void aiMagazineCycle() {
  GroundGunSpec spec = GroundGunSpec.t72(null);
  long id = 903;
  GroundGunHold.clear();
  CrewSim s = new CrewSim(new Hull("static", 26, 903, 0), 903); s.spec = spec; s.bore = Sim.BORE_EMPTY; s.ap = 0; s.carts = 0;
  GroundGunnery ai = new GroundGunnery(new AiPort(s), spec, id, 3);
  int k = 0, charged = 0;
  for (int c = 0; c < 10; c++) {
   for (int n = 0; n < 400 && s.bore != Sim.BORE_READY; n++, k++) { s.tick = k; s.beTick(); ai.hold(); ai.tick(); }
   s.step = new com.yourname.radaraddon.crew.CrewLoadStep<>();      // a new crew fire control per takeover, as in the game
   GroundGunnery crew = new GroundGunnery(s, spec, id, Integer.MAX_VALUE).crewOwned();
   boolean shot = false;
   for (int n = 0; n < 300 && !shot; n++, k++) {
    s.tick = k; s.beTick(); GroundGunHold.hold(id, k);
    ai.hold(); ai.tick();
    crew.aimAt(aimPointAt(s, k, 0), new double[3]); crew.tick();
    if (crew.ready() && crew.fire()) {
     shot = true;
     if (!s.step.takeOwnShot()) { ai.chargeRound(); charged++; }
    }
   }
   GroundGunHold.release(id);
  }
  check("q9-ai-rounds-charged", s.shots.size() == 3 && charged == 3 && ai.ammo() == 0 && s.ap == 0 && s.carts == 0,
    "10 takeovers: rounds fired " + s.shots.size() + ", charged to the AI " + charged + ", AI magazine left " + ai.ammo());
  GroundGunHold.clear();
 }

 public static void main(String[] a) {
  if (Boolean.getBoolean("debug")) { debug(); return; }
  crewAmmo();
  aiHold();
  aiMagazineCycle();
  frames();
  reload();
  swing();
  mountServo();
  stab("stab_static", "static", 4);
  stab("stab_cruise", "cruise", 6);
  stab("stab_rough", "rough", 6);
  stab("stab_pivot", "pivot", 4);
  stab("stab_turning", "turning", 6);
  int N = Integer.getInteger("n", 60);
  limits();
  report("ss_150_tank", engage("static", 150, 0, 90, 0, false, N, 1, 90, 1));
  report("ss_350_tank", engage("static", 350, 0, 90, 0, false, N, 2, 90, 1));
  report("ss_200_inf", engage("static", 200, 0, 90, 0, true, N, 3, 90, 1));
  report("cross_250_10", engage("static", 250, 10, 90, 0, false, N, 4, 60, 1));
  report("cross_350_8", engage("static", 350, 8, 90, 0, false, N, 5, 60, 1));
  report("weave_300", engage("static", 300, 6, 90, 4, false, N, 6, 60, 1));
  report("cruise_300", engage("cruise", 300, 0, 90, 0, false, N, 7, 60, 1));
  report("cruise_cross_250", engage("cruise", 250, 8, 90, 0, false, N, 8, 60, 1));
  report("rough_250", engage("rough", 250, 0, 90, 0, false, N, 9, 60, 1));
  report("turning_250", engage("turning", 250, 0, 90, 0, false, N, 10, 60, 1));
  report("pivot_250", engage("pivot", 250, 0, 90, 0, false, N, 11, 120, 1));
  report("salvo_350", engage("static", 350, 0, 90, 0, false, Math.max(10, N / 4), 12, 30, 3));
  LAG = true;
  report("lag_ss_350", engage("static", 350, 0, 90, 0, false, N, 2, 90, 1));
  report("lag_cruise_300", engage("cruise", 300, 0, 90, 0, false, N, 7, 60, 1));
  report("lag_cross_250", engage("static", 250, 10, 90, 0, false, N, 4, 60, 1));
  report("lag_rough_250", engage("rough", 250, 0, 90, 0, false, N, 9, 60, 1));
  LAG = false;
  System.out.println("FAILS " + fails);
  System.out.println("DONE");
 }
}
'''

# 门：(场景, 指标, 比较, 阈值, 说明)
GATES = [
    ("reload", "shots", ">=", 3, "3 发装填 3 发打完"),
    ("reload", "gap", "between", (7.4, 8.6), "两发间隔 ≈ 7.5 s"),
    ("reload", "ammoLeft", "==", 0, "弹仓计数"),
    ("reload", "emptyReason", "==", 1, "打光报 out of ammo"),
    ("swing", "violations", "==", 0, "转炮塔时炮管不穿车体（俯角表 + 先抬炮）"),
    ("mount_servo_south", "yawErr", "<=", 0.5, "GV-9 炮座（炮朝南，按 CBC 积分）：方位压到目标"),
    ("mount_servo_south", "pitchErr", "<=", 0.5, "GV-9 炮座（炮朝南）：俯仰压到目标（TAOV 按初始朝向换号）"),
    ("mount_servo_south", "wrapSettle", "<=", 40, "GV-9 炮座（炮朝南）：170°→−170° 走 20° 近路"),
    ("mount_servo_west", "yawErr", "<=", 0.5, "GV-9 炮座（炮朝西，按 CBC 积分）：方位压到目标"),
    ("mount_servo_west", "pitchErr", "<=", 0.5, "GV-9 炮座（炮朝西）：俯仰压到目标（TAOV 按初始朝向换号）"),
    ("mount_servo_west", "wrapSettle", "<=", 40, "GV-9 炮座（炮朝西）：170°→−170° 走 20° 近路"),
    ("mount_servo_north", "yawErr", "<=", 0.5, "GV-9 炮座（炮朝北，按 CBC 积分）：方位压到目标"),
    ("mount_servo_north", "pitchErr", "<=", 0.5, "GV-9 炮座（炮朝北）：俯仰压到目标（TAOV 按初始朝向换号）"),
    ("mount_servo_north", "wrapSettle", "<=", 40, "GV-9 炮座（炮朝北）：170°→−170° 走 20° 近路"),
    ("mount_servo_east", "yawErr", "<=", 0.5, "GV-9 炮座（炮朝东，按 CBC 积分）：方位压到目标"),
    ("mount_servo_east", "pitchErr", "<=", 0.5, "GV-9 炮座（炮朝东）：俯仰压到目标（TAOV 按初始朝向换号）"),
    ("mount_servo_east", "wrapSettle", "<=", 40, "GV-9 炮座（炮朝东）：170°→−170° 走 20° 近路"),
    ("swing", "frontPitch", "<=", -5.9, "正前方压到 -6°"),
    ("beyond_600", "shots", "==", 0, "600 m 超出 +14° 射界：不开炮"),
    ("beyond_600", "reasonOk", "==", 1, "报 above elevation limit（给 GV-4 换位）"),
    ("below_60", "shots", "==", 0, "低于 CBC 炮座 30° 俯角：不开炮"),
    ("below_60", "reasonOk", "==", 1, "报 below depression limit"),
    ("close_low_25", "shots", ">=", 1, "GV-9 前方 25 m、低 4 m 的人（约 −12°，车体允许 −24°）：开炮（旧 −6° 下限拒射）"),
    ("close_low_25", "reasonOk", "==", 1, "GV-9 不报俯仰限制"),
    ("stab_static", "errP95", "<=", 0.01, "静止车稳瞄 p95"),
    ("stab_cruise", "errP95", "<=", 0.45, "8 m/s 小颠簸稳瞄 p95"),
    ("stab_rough", "errP50", "<=", 1.2, "10 m/s 大颠簸稳瞄 p50（俯仰驱动饱和，靠闸门等平稳瞬间）"),
    ("stab_pivot", "errP50", "<=", 0.1, "原地转向时炮口守住目标 p50"),
    ("stab_turning", "errP95", "<=", 0.7, "蛇行稳瞄 p95"),
    ("ss_150_tank", "firstHit", ">=", 0.98, "静对静 150 m 坦克首发"),
    ("ss_350_tank", "firstHit", ">=", 0.95, "静对静 350 m 坦克首发"),
    ("ss_200_inf", "firstHit", ">=", 0.9, "静对静 200 m 步兵首发"),
    ("cross_250_10", "firstHit", ">=", 0.9, "10 m/s 横穿 250 m 首发（匀速提前量）"),
    ("cross_350_8", "firstHit", ">=", 0.85, "8 m/s 横穿 350 m 首发"),
    ("weave_300", "firstHit", ">=", 0.6, "蛇形机动目标 300 m 首发（目标变向不可预知）"),
    ("cruise_300", "firstHit", ">=", 0.85, "8 m/s 行进间对静止 300 m 首发"),
    ("cruise_cross_250", "firstHit", ">=", 0.8, "行进间对横穿 250 m 首发"),
    ("rough_250", "firstHit", ">=", 0.6, "大颠簸行进间 250 m 首发"),
    ("turning_250", "firstHit", ">=", 0.8, "蛇行行进间 250 m 首发"),
    ("pivot_250", "firstHit", ">=", 0.9, "原地转向中/后 250 m 首发"),
    ("salvo_350", "hitRate", ">=", 0.95, "静对静 350 m 三发"),
    ("lag_ss_350", "firstHit", ">=", 0.95, "俯仰晚一 tick 生效时：静对静 350 m"),
    ("lag_cruise_300", "firstHit", ">=", 0.85, "俯仰晚一 tick：行进间 300 m"),
    ("lag_cross_250", "firstHit", ">=", 0.9, "俯仰晚一 tick：横穿 250 m"),
    ("lag_rough_250", "firstHit", ">=", 0.5, "俯仰晚一 tick：大颠簸 250 m"),
    ("ss_350_tank", "tFirst", "<=", 6.0, "首发用时（含随机 ±90° 转炮塔，装填已就绪）"),
    ("ss_350_tank", "usPerTick", "<=", 60.0, "每车每 tick 平均用时 µs（PL-007 整车 150 µs 预算）"),
    ("cruise_300", "usPerTick", "<=", 60.0, "行进间每 tick 平均用时 µs"),
    ("cruise_300", "violations", "==", 0, "行进中无俯角违例"),
    ("cruise_300", "packetsPerSec", "<=", 20.0, "TEL 方块实体包每秒：行进间跟踪（设计上限每 tick 1 个）"),
    ("ss_350_tank", "packetsPerSec", "<=", 2.0, "TEL 方块实体包每秒：静止"),
]

# 变异：(名, 文件, 原文, 替换, 必须失败的门（场景:指标）中至少一个)
MUTATIONS = [
    ("q9-hold-ignored-in-tick", "GroundGunnery.java", "if (!crew && GroundGunHold.held(tankId, port.gameTime())) {\n\t\t\tcrewHeld = true;",
     "if (false) {\n\t\t\tcrewHeld = true;", ["C:q9-ai-quiet-while-held"]),
    ("q9-hold-ignored-in-fire", "GroundGunnery.java", "if (!crew && GroundGunHold.held(tankId, port.gameTime())) {\n\t\t\treturn \"crew has the gun\";",
     "if (false) {\n\t\t\treturn \"crew has the gun\";", ["C:q9-ai-quiet-while-held"]),
    ("q9-no-resync-on-resume", "GroundGunnery.java", "\t\t\tsentYaw = Double.NaN;\n\t\t\tsentPitch = Double.NaN;\n\t\t\tnextSolve", "\t\t\tnextSolve",
     ["C:q9-ai-resumes-after-release", "C:q9-lease-expires"]),
    ("q9-crew-quieted-too", "GroundGunnery.java", "if (!crew && GroundGunHold.held(tankId, port.gameTime())) {\n\t\t\tcrewHeld",
     "if (GroundGunHold.held(tankId, port.gameTime())) {\n\t\t\tcrewHeld", ["C:q9-crew-gunnery-not-quieted"]),
    ("q9-ai-round-fired-free", "GroundGunnery.java", "public void chargeRound() {\n\t\tif (ammo > 0) ammo--;", "public void chargeRound() {\n\t\tif (false) ammo--;",
     ["C:q9-ai-rounds-charged"]),
    ("load-every-shot-own", "CrewLoadStep.java", "        boolean own = ownShot;", "        boolean own = true;", ["C:q9-ai-rounds-charged"]),
    ("q9-unheld-resync-every-tick", "GroundGunnery.java", "if (crewHeld) {\n\t\t\tcrewHeld = false;", "if (true) {\n\t\t\tcrewHeld = false;",
     ["static:q9-unheld-ai-bitwise-identical"]),
    ("q9-unheld-why-changed", "GroundGunnery.java", "if (!crew && GroundGunHold.held(tankId, port.gameTime())) {\n\t\t\treturn \"crew has the gun\";",
     "if (!crew && !GroundGunHold.held(tankId, port.gameTime()) && port.gameTime() % 97 == 0) {\n\t\t\treturn \"crew has the gun\";",
     ["static:q9-unheld-ai-bitwise-identical"]),
    ("q9-lease-never-expires", "GroundGunHold.java", "return age >= 0 && age <= LEASE_TICKS;", "return age >= 0;", ["C:q9-lease-expires"]),
    ("q9-future-stamp-held", "GroundGunHold.java", "return age >= 0 && age <= LEASE_TICKS;", "return age <= LEASE_TICKS;", ["C:q9-future-stamp-not-held"]),
    ("crew-port-makes-up-cartridges", "CrewAmmoRules.java", "if (cartridge) return carts > 0 ? CARTRIDGE : NONE;", "if (cartridge) return CARTRIDGE;",
     ["C:crew-real-ammo-two-rounds", "C:crew-real-cartridges-run-out", "C:crew-seated-shot-waits-for-cartridge"]),
    ("crew-port-makes-up-he", "CrewAmmoRules.java", "if (he) return heCount > 0 ? HE : NONE;", "if (he) return HE;", ["C:crew-he-none-loads-nothing"]),
    ("crew-he-falls-back-to-ap", "CrewAmmoRules.java", "if (he) return heCount > 0 ? HE : NONE;", "if (he && heCount > 0) return HE;", ["C:crew-he-none-loads-nothing"]),
    ("crew-shot-without-cartridge", "CrewAmmoRules.java", "if (carts <= 0) return NONE;", "if (false) return NONE;", ["C:crew-real-cartridges-run-out"]),
    ("load-round-and-copy-both-kept", "CrewLoadStep.java", "                ops.keep(back);                                     // CBC handed our round back",
     "                ops.keep(back);\n                ops.keep(copy);", ["C:crew-load-cancel-keeps-count"]),
    ("load-drops-pushed-case", "CrewLoadStep.java", "                if (other) ops.keep(back);                          // review r1 L2", "", ["C:crew-cancel-keeps-pushed-case"]),
    ("load-drops-spent-case", "CrewLoadStep.java", "        if (other) ops.keep(back);                                  // the spent cartridge (real) stays aboard", "",
     ["C:crew-spent-case-stays-aboard"]),
    ("load-no-dry-run", "CrewLoadStep.java", "|| ops.insert(probe, true) == probe) return retry", ") return retry", ["C:crew-cbc-refuse-keeps-count"]),
    ("load-no-retry-wait", "CrewLoadStep.java", "        if (now < retryAt) return WAIT;", "", ["C:crew-cbc-refuse-keeps-count"]),
    ("crew-accept-any-reply", "CrewAmmoRules.java",
     "return cartridge ? before == BORE_SHOT && after == BORE_READY : before == BORE_EMPTY && after == BORE_SHOT;", "return true;",
     ["C:crew-load-cancel-keeps-count"]),
    ("no-stab-prediction", "GroundGunnery.java", "static final double LEAD_S = 0.05;", "static final double LEAD_S = 0.0;",
     ["stab_pivot:errP50", "stab_turning:errP95", "stab_rough:errP50"]),
    ("world-dir-as-ship-dir", "GroundGunFrame.java",
     "double[] local = inverseRotate(predict(q, omegaWorld, lead), worldDir);", "double[] local = worldDir;",
     ["ss_350_tank:firstHit", "stab_static:errP95"]),
    ("rotation-wrong-way", "GroundGunFrame.java",
     "double[] local = inverseRotate(predict(q, omegaWorld, lead), worldDir);", "double[] local = rotate(predict(q, omegaWorld, lead), worldDir);",
     ["ss_350_tank:firstHit", "stab_static:errP95"]),
    ("ignore-own-velocity", "GroundGunnery.java",
     "new Vec3(u[0] / 20.0, u[1] / 20.0, u[2] / 20.0)", "Vec3.ZERO", ["cruise_300:firstHit"]),
    ("ignore-target-velocity", "GroundGunnery.java",
     "new Vec3(tVel[0], tVel[1], tVel[2]), Double.isNaN(balMuzzle)", "Vec3.ZERO, Double.isNaN(balMuzzle)", ["cross_250_10:firstHit", "cross_350_8:firstHit"]),
    ("constant-drag-model", "GroundGunSpec.java",
     "8.0, -0.05, 0.01, true, 200", "8.0, -0.05, 0.01, false, 200", ["ss_350_tank:firstHit", "salvo_350:hitRate"]),
    ("no-tk001-guard", "GroundGunFrame.java",
     "if (p == null || shipWorld == null) {\n\t\t\treturn false;\n\t\t}", "if (p != null) {\n\t\t\treturn true;\n\t\t}",
     ["C:tk001-reject-shipyard"]),
    ("no-sweep-clamp", "GroundGunnery.java",
     "double pathMin = sweeping ? spec.minElevAlong(curAz, relAz) : spec.minElev(curAz);", "double pathMin = -90.0;",
     ["swing:violations"]),
    ("fire-without-laying", "GroundGunnery.java", "if (stable < STABLE_TICKS) {", "if (stable < 0) {",
     ["ss_350_tank:firstHit", "cruise_300:firstHit", "rough_250:firstHit"]),
    ("t72-floor-back-to-6", "GroundGunSpec.java", "return new GroundGunSpec(24.0, 6.0, -30.0, 14.0,", "return new GroundGunSpec(24.0, 6.0, -6.0, 14.0,",
     ["close_low_25:shots", "close_low_25:reasonOk"]),
    ("mount-pitch-flip-ignored", "GroundMountServo.java", "return new double[] {yaw, pitchFlip ? -pitch : pitch};",
     "return new double[] {yaw, pitch};", ["mount_servo_east:pitchErr", "mount_servo_north:pitchErr"]),
    ("mount-flip-rule-wrong", "GroundMountServo.java", "return (sx + sy + sz > 0) == (sx != 0);", "return sx + sy + sz > 0;",
     ["mount_servo_north:pitchErr", "mount_servo_south:pitchErr"]),
    ("mount-rate-sign-flipped", "GroundMountServo.java", "double v = -ROT_SPEED * GroundGunFrame.wrap(target - current) / SMOOTH;",
     "double v = ROT_SPEED * GroundGunFrame.wrap(target - current) / SMOOTH;", ["mount_servo_south:yawErr", "mount_servo_west:yawErr"]),
    ("mount-no-wrap", "GroundMountServo.java", "double v = -ROT_SPEED * GroundGunFrame.wrap(target - current) / SMOOTH;",
     "double v = -ROT_SPEED * (target - current) / SMOOTH;", ["mount_servo_south:wrapSettle", "mount_servo_east:wrapSettle"]),
    ("yaw-sign-flipped", "GroundGunFrame.java", "return Math.toDegrees(Math.atan2(-d[0], d[2]));",
     "return Math.toDegrees(Math.atan2(d[0], d[2]));", ["C:frame-dir-matches-solver", "ss_350_tank:firstHit"]),
]


def find_javac(jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    return javac, str(Path(javac).with_name("java" + suffix))


def run(javac, java, overrides=None, n=60, extra=()):
    overrides = overrides or {}
    with tempfile.TemporaryDirectory(prefix="radar-gv3-gun-") as folder:
        src = Path(folder) / "src"
        files = []
        for name in PURE:
            p = src / "com/yourname/radaraddon/ai/ground/gun" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(overrides.get(name + ".java", (GUN / f"{name}.java").read_text(encoding="utf-8")), encoding="utf-8")
            files.append(p)
        for name in CREW_FILES:
            p = src / "com/yourname/radaraddon/crew" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(overrides.get(name + ".java", (CREW / f"{name}.java").read_text(encoding="utf-8")), encoding="utf-8")
            files.append(p)
        for name in FC_FILES:
            p = src / "com/yourname/radaraddon/firecontrol" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text((FC / f"{name}.java").read_text(encoding="utf-8"), encoding="utf-8")
            files.append(p)
        v = src / "net/minecraft/world/phys/Vec3.java"
        v.parent.mkdir(parents=True, exist_ok=True)
        v.write_text(VEC3, encoding="utf-8")
        h = src / "com/yourname/radaraddon/ai/ground/gun/GroundGunSimProbe.java"
        h.write_text(SOURCE, encoding="utf-8")
        out = Path(folder) / "out"
        cp = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(v), *map(str, files), str(h)],
                            capture_output=True, text=True)
        if cp.returncode != 0:
            return None, cp.stderr, []
        nested = [c.name for c in (out / "com/yourname/radaraddon/ai/ground/gun").glob("*$*.class")
                  if not c.name.startswith("GroundGunSimProbe")]
        r = subprocess.run([java, f"-Dn={n}", *extra, "-cp", str(out), "com.yourname.radaraddon.ai.ground.gun.GroundGunSimProbe"],
                           capture_output=True, text=True)
        return r.stdout, r.stderr, nested


# CREW-P3 (integration's condition for the R2-H1 GroundGunnery change): never held, the AI's fire control must behave
# bit for bit as before. One deterministic trajectory (yawing hull, moving target, a target jump, a spell without target,
# reloads and shots) is traced through the GroundGunnery of origin/integrate-20261014 and through this tree's; every command,
# insert, shot and the block reason every 25 ticks must be the same text. The trace main uses only the old API.
TRACE_SOURCE = r'''package com.yourname.radaraddon.ai.ground.gun;
public final class GroundGunTrace implements GroundTurretPort {
 long tick; double yaw, yawTarget, slew = 24, pitch; int bore = BORE_EMPTY, cooldown;
 final StringBuilder out = new StringBuilder();
 static final double W = Math.toRadians(4.0);
 double a() { return W * tick / 20.0; }
 public boolean alive() { return true; }
 public long gameTime() { return tick; }
 public double[] shipRotation() { double h = a() / 2; return new double[] {0, Math.sin(h), 0, Math.cos(h)}; }
 public double[] shipOmega() { return new double[] {0, W, 0}; }
 public double[] shipWorld() { return new double[] {0, 0, 0}; }
 public double[] pointVelocity(double[] p) { return new double[] {W * p[2], 0, -W * p[0]}; }
 public double[] trunnionWorld() { return GroundGunFrame.rotate(shipRotation(), new double[] {0, 2.0, 0}); }
 public double gunYawLocal() { return yaw; }
 public double gunPitchLocal() { return pitch; }
 public void command(double y, double p, double s, boolean u) { yawTarget = y; pitch = p; slew = s; out.append("C ").append(tick).append(' ').append(y).append(' ').append(p).append(' ').append(s).append(' ').append(u).append('\n'); }
 public int bore() { return bore; }
 public boolean insert(boolean cartridge) {
  out.append("I ").append(tick).append(' ').append(cartridge).append('\n');
  if (cooldown > 0) return false;
  if (!cartridge && bore == BORE_EMPTY) { bore = BORE_SHOT; cooldown = 40; return true; }
  if (cartridge && bore == BORE_SHOT) { bore = BORE_READY; cooldown = 40; return true; }
  return false;
 }
 public boolean fire() { boolean ok = bore == BORE_READY; if (ok) bore = BORE_EMPTY; out.append("F ").append(tick).append(' ').append(ok).append('\n'); return ok; }
 public static void main(String[] args) {
  GroundGunTrace port = new GroundGunTrace();
  GroundGunSpec spec = GroundGunSpec.t72(null);
  GroundGunnery g = new GroundGunnery(port, spec, 911, 6);
  for (int k = 0; k < 2400; k++) {
   port.tick = k;
   double d = GroundGunFrame.wrap(port.yawTarget - port.yaw), st = port.slew / 20.0;
   port.yaw = GroundGunFrame.wrap(port.yaw + Math.max(-st, Math.min(st, d)));
   if (port.cooldown > 0) port.cooldown--;
   double t = k / 20.0, r = k < 900 ? 280 : 420, w = k < 900 ? 0.05 : -0.08;
   if (k >= 1500 && k < 1650) g.hold();
   else g.aimAt(new double[] {r * Math.sin(w * t + 0.4), 1.25, r * Math.cos(w * t + 0.4)}, new double[] {r * w * Math.cos(w * t + 0.4), 0, -r * w * Math.sin(w * t + 0.4)}, 1.5);
   if (k == 1200) g.loadHe(true);
   g.tick();
   if (g.ready()) g.fire();
   if (k % 25 == 0) port.out.append("R ").append(k).append(' ').append(g.blockReason()).append(' ').append(g.aimError()).append(' ').append(g.ammo()).append('\n');
  }
  System.out.print(port.out);
  System.out.println("DONE");
 }
}
'''


def trace(javac, java, gunnery_src):
    """Runs the trace main against the given GroundGunnery source (the rest of PURE / FC from this tree); returns its text."""
    with tempfile.TemporaryDirectory(prefix="radar-gv3-trace-") as folder:
        src = Path(folder) / "src"
        files = []
        for name in PURE:
            p = src / "com/yourname/radaraddon/ai/ground/gun" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(gunnery_src if name == "GroundGunnery" else (GUN / f"{name}.java").read_text(encoding="utf-8"), encoding="utf-8")
            files.append(p)
        for name in FC_FILES:
            p = src / "com/yourname/radaraddon/firecontrol" / f"{name}.java"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text((FC / f"{name}.java").read_text(encoding="utf-8"), encoding="utf-8")
            files.append(p)
        v = src / "net/minecraft/world/phys/Vec3.java"
        v.parent.mkdir(parents=True, exist_ok=True)
        v.write_text(VEC3, encoding="utf-8")
        h = src / "com/yourname/radaraddon/ai/ground/gun/GroundGunTrace.java"
        h.write_text(TRACE_SOURCE, encoding="utf-8")
        out = Path(folder) / "out"
        cp = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(v), *map(str, files), str(h)], capture_output=True, text=True)
        if cp.returncode != 0:
            return None
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.ai.ground.gun.GroundGunTrace"], capture_output=True, text=True)
        return r.stdout if "DONE" in r.stdout else None


def unheld_identity_row(javac, java, gunnery_src=None):
    # pinned to the last integrate before CREW-P3 (its GroundGunnery has no Q9 gate); origin/integrate now holds P3 itself
    base = "46177db41"
    old = subprocess.run(["git", "show", base + ":src/main/java/com/yourname/radaraddon/ai/ground/gun/GroundGunnery.java"],
                         cwd=REPO, capture_output=True, text=True)
    name = "static:q9-unheld-ai-bitwise-identical"
    if old.returncode != 0:
        return (False, name, "no " + base + " to compare with: " + old.stderr.strip())
    a = trace(javac, java, old.stdout)
    b = trace(javac, java, gunnery_src if gunnery_src is not None else (GUN / "GroundGunnery.java").read_text(encoding="utf-8"))
    if a is None or b is None:
        return (False, name, "trace did not compile / run")
    la, lb = a.splitlines(), b.splitlines()
    first = next((i for i in range(min(len(la), len(lb))) if la[i] != lb[i]), None if len(la) == len(lb) else min(len(la), len(lb)))
    kinds = {k: sum(1 for l in la if l.startswith(k + " ")) for k in "CIFR"}
    return (a == b, name, f"never held: {len(la)} trace lines vs {base} (commands {kinds['C']}, inserts {kinds['I']}, shots {kinds['F']}, reasons {kinds['R']})"
            + ("" if a == b else f"; first difference at line {first}: {la[first] if first is not None and first < len(la) else '-'} | {lb[first] if first is not None and first < len(lb) else '-'}"))


def parse(out):
    metrics, checks = {}, {}
    for line in out.splitlines():
        p = line.split()
        if len(p) == 4 and p[0] == "M":
            metrics.setdefault(p[1], {})[p[2]] = float(p[3])
        elif len(p) >= 3 and p[0] == "C":
            checks[p[2]] = (p[1] == "PASS", " ".join(p[3:]))
    return metrics, checks


def gate_ok(metrics, scen, key, op, thr):
    v = metrics.get(scen, {}).get(key)
    if v is None:
        return False, None
    if op == ">=":
        return v >= thr, v
    if op == "<=":
        return v <= thr, v
    if op == "==":
        return v == thr, v
    if op == "between":
        return thr[0] <= v <= thr[1], v
    raise ValueError(op)


def evaluate(metrics, checks):
    rows = []
    for name, (ok, info) in checks.items():
        rows.append((ok, f"C:{name}", info))
    for scen, key, op, thr, label in GATES:
        ok, v = gate_ok(metrics, scen, key, op, thr)
        rows.append((ok, f"{scen}:{key}", f"{v} {op} {thr}  {label}"))
    return rows


BUILD_JAVA = REPO / "src/main/java/com/yourname/radaraddon/ai/ground/body/GroundTankBuild.java"


def gv8_gun_row(build_src):
    """GV-8：火控瞄的那门炮在建船后真的还是一门 CBC 炮。VS 逐格搬方块 → CBC onRemoveCannon 断开 Connections → 炮座从耳轴组炮
    invalidCannon（替身见 ground_blueprint.vs_relocate）；按 GroundTankBuild 源码顺序（建船后 restampData）重放，CBC 组炮须成 8 格。"""
    import ground_blueprint as gb
    import test_ground_blueprint as tb
    _, blocks = gb.decode((gb.REPO / gb.NBT_REL).read_bytes())
    gb.regroup(blocks)
    moved = gb.vs_relocate(blocks)
    final = gb.restamp(moved, blocks) if tb.build_restamps(build_src) else moved
    ok, n = gb.cbc_cannon(final)
    return (ok and n == 8, "static:gv8-gun-assembles-after-ship",
            f"建船后 CBC 从耳轴组炮 {'成' if ok else 'invalidCannon'}（{n} 格；不重写 BE 时 {gb.cbc_cannon(moved)[1]} 格）")


def static_checks():
    rows = []
    gun_dir = GUN
    for f in sorted(gun_dir.glob("*.java")):
        s = f.read_text(encoding="utf-8")
        nested = re.search(r"\n\s+(?:public |private |protected |static |final )*(?:class|record|enum|interface) \w+", s)
        anon = re.search(r"new \w+(?:<[^>]*>)?\([^;{]*\)\s*\{", s)
        rows.append((not nested and not anon, f"static:{f.name}", "顶层类、无内部/匿名类"))
        rows.append(("switch" not in s or "case " not in s, f"static:{f.name}:no-switch", "无枚举 switch"))
    for name in PURE:
        s = (GUN / f"{name}.java").read_text(encoding="utf-8")
        imports = re.findall(r"^import ([\w.]+);", s, re.M)
        bad = [i for i in imports if not (i.startswith("java.") or i.startswith("com.yourname.radaraddon.firecontrol")
                                          or i == "net.minecraft.world.phys.Vec3")]
        rows.append((not bad, f"static:{name}:pure", "只依赖 Vec3 + 火控（离线可编）" + (" " + str(bad) if bad else "")))
    # 玩家转台手感不变：TK-005 相关文件与基线逐字节相同
    base = "origin/integrate-20261014"
    paths = ["src/main/java/com/yourname/radaraddon/ordnance", "src/main/java/com/yourname/radaraddon/mixin/create",
             "src/main/java/com/yourname/radaraddon/mixin/cbc", "src/main/java/com/yourname/radaraddon/firecontrol",
             "src/main/java/com/yourname/radaraddon/client/OrdinanceTelRenderer.java"]
    d = subprocess.run(["git", "diff", "--stat", base, "--", *paths], cwd=REPO, capture_output=True, text=True)
    rows.append(gv8_gun_row(BUILD_JAVA.read_text(encoding="utf-8")))
    rows.append((d.returncode == 0 and not d.stdout.strip(), "static:tel-untouched",
                 "ordnance/、mixin/create、mixin/cbc、firecontrol/ 与 " + base + " 无差异" + (" " + d.stdout.strip() if d.stdout.strip() else "")))
    return rows


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--no-mutations", action="store_true")
    ap.add_argument("--n", type=int, default=60, help="每个场景的交战次数")
    ap.add_argument("--debug", action="store_true")
    a = ap.parse_args()
    javac, java = find_javac(a.jdk or os.environ.get("JAVA_HOME"))
    if a.debug:
        out, err, _ = run(javac, java, extra=("-Ddebug=true",))
        print(out, err)
        return 0
    out, err, nested = run(javac, java, n=a.n)
    if out is None or "DONE" not in out:
        print(err or out)
        print("FAILED: harness did not finish")
        return 1
    metrics, checks = parse(out)
    rows = evaluate(metrics, checks)
    rows.append((not nested, "static:no-nested-classes", " ".join(nested)))
    rows += static_checks()
    rows.append(unheld_identity_row(javac, java))
    fails = [r for r in rows if not r[0]]
    for ok, name, info in rows:
        if a.verbose or not ok:
            print(("PASS " if ok else "FAIL ") + name + "  " + info)
    if a.verbose:
        for scen in sorted(metrics):
            print("  " + scen + " " + " ".join(f"{k}={v:.4g}" for k, v in metrics[scen].items()))
    print(("ALL PASSED" if not fails else f"FAILED {len(fails)}") + f" ({len(rows)} gates)")
    if fails:
        return 1
    if a.no_mutations:
        return 0
    killed = 0
    for name, fname, old, new, must in MUTATIONS:
        src = ((CREW if fname[:-5] in CREW_FILES else GUN) / fname).read_text(encoding="utf-8")
        if old not in src:
            print(f"MUTATION {name}: anchor missing in {fname}")
            return 1
        mout, merr, _ = run(javac, java, {fname: src.replace(old, new, 1)}, n=max(20, a.n // 3))
        if mout is None or "DONE" not in mout:
            print(f"MUTATION {name}: killed (does not compile/run)")
            killed += 1
            continue
        mm, mc = parse(mout)
        mrows = {r[1]: r for r in evaluate(mm, mc)}
        if fname == "GroundGunnery.java" and any(m.startswith("static:q9-unheld") for m in must):
            r = unheld_identity_row(javac, java, src.replace(old, new, 1))
            mrows[r[1]] = r
        broke = [m for m in must if m in mrows and not mrows[m][0]]
        print(f"MUTATION {name}: " + ("killed by " + ", ".join(broke) if broke else "SURVIVED " + str({m: mrows.get(m) for m in must})))
        killed += 1 if broke else 0
    # GV-8 源码变异（静态门）：去掉建船后的 BE 重写 → 火控那门炮组不起来
    src = BUILD_JAVA.read_text(encoding="utf-8")
    gv8_ok = src.count("\t\trestampData();\n") == 1 and not gv8_gun_row(src.replace("\t\trestampData();\n", ""))[0]
    print("MUTATION gv8-no-restamp: " + ("killed by static:gv8-gun-assembles-after-ship" if gv8_ok else "SURVIVED"))
    killed += 1 if gv8_ok else 0
    print(f"MUTATIONS killed {killed}/{len(MUTATIONS) + 1}")
    return 0 if killed == len(MUTATIONS) + 1 else 1


if __name__ == "__main__":
    sys.exit(main())
