#!/usr/bin/env python3
"""EM-1 P2 电磁弹射器离线仿真：飞机在航母甲板上（P1 两体接触 + 反作用力），由 `vehicle/catapult/CatapultShot` 弹射。

复用 `test_deck_wheel_sim.py` 的两体模型（甲板船运动、起落架相对甲板、反作用力），外加：
- 弹射器状态机：挂钩 → 牵制杆 → 张紧 → 闭环恒拖曳力 → 行程末端脱钩 → 梭车制动回位；
- 预检：储能 / 过载 / 推力不够就拒绝（不做冷弹射）；中止：偏出 / 前轮离甲板 / 甲板丢失。
场景：20 / 30 / 45 t、末速 60–67 m/s、行程 37–87 m；航母 15 m/s + 纵摇 ±2°；牵制杆额定内 / 超额；三类拒绝；提前离地中止；梭车回位；
HUD / 控制台请求位（挂钩 / 弹射 / 脱钩 / 换档）；末速设得过高、行程内已能飞起 → 主起落架离甲板后提前脱钩（不再把机头按着往下扎）；R2 对正：挂头导向、坐稳前拒绝 ALIGN、偏中线 0.4 m 拉正、机头歪 10° 永不放行，
起落架画面弹射杆放下角 Java == geometry.py。
用法：python tools/ai/test_emals_sim.py [--verbose] [--jdk PATH] [--dump art/emals/preview/replays.json]
"""
import argparse
import os
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import test_deck_wheel_sim as DECK  # noqa: E402

SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vehicle.catapult.*;
import java.util.*;

public class EmalsSimProbe extends DeckSimProbe {
 CatapultShot cat;
 WheelVec hook, fwd = new WheelVec(0, 0, -1);
 List<String> events = new ArrayList<>();
 boolean forceAfterAbort = false;
 boolean aborted = false;
 double noseMin = 9;
 double lastTowG;
 double relQ = Double.NaN, relT = -1, minPitchAfter = 99;   // 脱钩那一步机体俯仰角速度°/s（相对甲板，抬头正）；脱钩后 1.5 s 内最低俯仰°
 static boolean DUMP = false;
 StringBuilder rec;

 EmalsSimProbe(double m) {
  super(m);
  // 弹射杆挂点：前起落架轮轴附近（挂点下方 行程 × (1 − 静下沉)）
  hook = new WheelVec(0.5, 64.5 - WheelKind.NOSE_GEAR.travel * (1 - WheelKind.NOSE_GEAR.sag), 0.5 - 6);
 }

 /** 绕甲板"上"把飞机偏航 deg（左正），再平移让前轮挂点回到原来的甲板位置。 */
 void yawInPlace(double deg) {
  WheelVec before = deck().toShip(state().toWorld(hook));
  q = qmul(cq, qaxis(0, 1, 0, Math.toRadians(deg)));
  WheelVec after = deck().toShip(state().toWorld(hook));
  pos = pos.add(deck().dirToWorld(new WheelVec(before.x - after.x, 0, before.z - after.z)));
  refresh();
 }

 @Override
 WheelVec[] external(WheelBodyState b, WheelBodyState d, WheelStepResult r) {
  if (cat == null) return null;
  boolean nose = r != null && r.compression().length > 0 && r.compression()[0] > 0;
  // 主起落架还吃力 = 还在甲板上（看承重不看压缩量；游戏 VsWheelInducer.catapult 同式）
  boolean mains = r == null || r.normalLoad().length < 3
    || r.normalLoad()[1] + r.normalLoad()[2] > CatapultTuning.FLYOFF_LOAD_W * mass * WheelTuning.G;
  if (cat.phase() == CatapultPhase.STROKE && r != null) noseMin = Math.min(noseMin, r.compression()[0]);
  CatapultOutput o = cat.step(b, d, nose, mains, DT);
  lastTowG = o.force().dot(d.dirToWorld(new WheelVec(0, 0, -1))) / (mass * WheelTuning.G);
  if (!o.event().isEmpty()) {
   events.add(o.event());
   if (o.event().startsWith("ABORT")) aborted = true;
   if ("RELEASE".equals(o.event()) || "FLYOFF".equals(o.event())) { relQ = pitchRateDeg(); relT = t; }
  }
  if (relT >= 0 && t - relT <= 1.5) minPitchAfter = Math.min(minPitchAfter, pitchDeg());
  boolean any = o.force().length() > 0;
  if (aborted && any) forceAfterAbort = true;
  return any ? new WheelVec[]{ o.force(), o.point() } : null;
 }

 static void out(String s, String k, double v) { System.out.println("M " + s + " " + k + " " + v); }

 /** 机体相对甲板俯仰°（抬头正）与俯仰角速度°/s。 */
 double pitchDeg() {
  WheelVec f = deck().dirToShip(frame(q).apply(new WheelVec(0, 0, -1)));
  return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, f.y))));
 }
 double pitchRateDeg() { return Math.toDegrees(frame(q).unapply(omega.sub(cOmega)).x); }

 /** 摆到轨道起点（前轮挂点对准起点），刹车落稳，挂钩。 */
 static double offX = 0, rollDeg = 0, yawDeg = 0;   // 偏心挂钩 / 甲板横摇 / 机头偏航（鲁棒性场景）
 static double liftAtEnd = 1.0, vRefOff = 8;          // 升力：空速 = 末速 + vRefOff 时 = liftAtEnd 倍机重（默认末端升力 < 机重）

 static EmalsSimProbe setup(double mass, double trackLen, double U, double pitchDeg) {
  EmalsSimProbe p = new EmalsSimProbe(mass);
  p.U = U;
  p.pitchAmp = Math.toRadians(pitchDeg);
  p.rollAmp = Math.toRadians(rollDeg);
  double zStart = 40;
  p.cat = new CatapultShot(new WheelVec(0, DECK_Y, zStart), new WheelVec(0, 0, -1), WheelVec.UP, trackLen - CatapultTuning.BRAKE_ZONE);
  p.brake = 1;
  p.placeOnDeck(offX, zStart + 6 - 0.3, 0.05, WheelVec.ZERO, 0);   // 前轮轮轴停在起点前 0.3 m（起点段上）
  if (yawDeg != 0) p.yawInPlace(yawDeg);
  p.run(1.5);
  return p;
 }

 static double yawRelDeg(EmalsSimProbe p) {
  WheelVec f = p.deck().dirToShip(frame(p.q).apply(new WheelVec(0, 0, -1)));
  return Math.toDegrees(Math.atan2(-f.x, -f.z));
 }

 /** 回放采样（--dump，30 Hz）：[t, 阶段, s, v, 拖曳 g, 挂头横偏, 前轮压缩, 机身质心甲板本地 x y z, 相对甲板俯仰°, 甲板俯仰°, 梭车 s,
  *  相对甲板偏航°（左正）, 弹射杆坐稳 0/1]。 */
 void sample(double tt) {
  if (rec == null || step % 2 != 0) return;
  WheelVec rl = relLocal();
  WheelVec f = deck().dirToShip(frame(q).apply(new WheelVec(0, 0, -1)));
  double dp = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, frame(cq).apply(new WheelVec(0, 0, -1)).y))));
  double comp = last != null && last.compression().length > 0 ? last.compression()[0] : 0;
  if (rec.length() > 1) rec.append(',');
  rec.append(String.format(java.util.Locale.ROOT, "[%.3f,%d,%.3f,%.3f,%.3f,%.4f,%.4f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%d]", tt,
    cat.phase().ordinal(), cat.lastS(), cat.lastSpeed(), lastTowG, cat.lastLateral(), comp, rl.x, rl.y, rl.z,
    Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, f.y)))), dp, cat.shuttleS(), yawRelDeg(this), cat.seated() ? 1 : 0));
 }

 /** 回放用：与 launch 同样摆放、挂钩，返回等到坐稳的步数（仿真是确定的）。 */
 static int seatTicks(double mass, double trackLen, double U, double pitchDeg, double thrustW, double vEnd) {
  EmalsSimProbe p = setup(mass, trackLen, U, pitchDeg);
  p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
  p.thrustW = thrustW;
  p.vRef = vEnd + U + 8; p.liftAtRef = 1.0;
  p.cat.fire(vEnd);
  int wait = 0;
  while (wait < 600 && (wait < 60 || !p.cat.seatReady())) { p.tick(); wait++; }
  return wait;
 }

 /** 一次完整弹射。 */
 static void launch(String name, double mass, double vEnd, double trackLen, double U, double pitchDeg, double thrustW) {
  EmalsSimProbe p = setup(mass, trackLen, U, pitchDeg);
  boolean hooked = p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
  p.thrustW = thrustW;
  p.vRef = vEnd + U + vRefOff; p.liftAtRef = liftAtEnd;   // 默认末端升力 < 机重：飞机在行程内不离地
  if (DUMP) p.rec = new StringBuilder("[");
  // 挂上立刻发令：弹射杆还没坐进梭车 → 拒绝 ALIGN，状态不变
  CatapultPreflight early = p.cat.fire(vEnd);
  out(name, "earlyAlign", !early.ok() && "ALIGN".equals(early.reason()) && p.cat.phase() == CatapultPhase.HOOKED ? 1 : 0);
  out(name, "hookLateral", Math.abs(p.cat.lastLateral()));
  // 等导向把挂头拉到中线、弹射杆坐稳（至少 1 s，回放好看）；回放模式先空跑一遍量出等了几步，好把这段记成负时间
  int waitN = DUMP ? seatTicks(mass, trackLen, U, pitchDeg, thrustW, vEnd) : 0;
  int wait = 0;
  while (wait < 600 && (wait < 60 || !p.cat.seatReady())) { p.tick(); wait++; p.sample(-1.0 - (waitN - wait + 1) * DT); }
  out(name, "seatTime", p.cat.seatReady() ? wait * DT : 99);
  out(name, "fireLateral", Math.abs(p.cat.lastLateral()));
  out(name, "fireYaw", Math.abs(p.cat.lastYawDeg()));
  for (int i = 0; i < 60; i++) { p.tick(); p.sample(-1.0 + i * DT); }
  double yaw0 = yawRelDeg(p);
  p.brake = 0;
  CatapultPreflight pre = p.cat.fire(vEnd);
  double maxYaw = 0, t = 0;
  while (t < 8 && p.cat.phase() != CatapultPhase.RETRACT && p.cat.phase() != CatapultPhase.READY) {
   p.tick(); t += DT;
   p.sample(t);
   maxYaw = Math.max(maxYaw, Math.abs(yawRelDeg(p) - yaw0));
  }
  if (p.rec != null) {
   for (int i = 0; i < 45; i++) { p.tick(); p.sample(t + (i + 1) * DT); }
   p.rec.append(']');
   System.out.println("R " + name + " " + trackLen + " " + vEnd + " " + mass + " " + p.rec);
  }
  out(name, "hooked", hooked ? 1 : 0);
  out(name, "preOk", pre.ok() ? 1 : 0);
  out(name, "endErr", Math.abs(p.cat.releaseSpeed() - vEnd) / vEnd);
  out(name, "p2m", p.cat.peakForce() / Math.max(1, p.cat.meanForce()));
  out(name, "peakTowG", p.cat.peakForce() / mass / CatapultTuning.G);
  out(name, "energyRatio", p.cat.energyUsedJ() / Math.max(1, pre.requiredJ()));
  out(name, "lateral", p.cat.maxLateral());
  out(name, "endLateral", Math.abs(p.cat.lastLateral()));
  out(name, "yaw", maxYaw);
  out(name, "strokeYaw", p.cat.maxYawDeg());
  out(name, "released", p.events.contains("RELEASE") ? 1 : 0);
  out(name, "aborts", p.aborted ? 1 : 0);
  // 诊断：1 = 前轮离甲板，2 = 偏出中线，3 = 甲板丢失
  out(name, "abortKind", p.events.contains("ABORT_AIRBORNE") ? 1 : p.events.contains("ABORT_LATERAL") ? 2 : p.events.contains("ABORT_DECK") ? 3 : 0);
  out(name, "noseLoadMin", p.noseMin);
  out(name, "flyoff", p.events.contains("FLYOFF") ? 1 : 0);
  out(name, "relQ", Double.isNaN(p.relQ) ? -99 : p.relQ);
  out(name, "minPitchAfter", p.minPitchAfter);
  out(name, "relSpeedFrac", p.cat.releaseSpeed() / vEnd);
  out(name, "launchTime", t);
  if (p.rec != null) return;  // 回放模式只要轨迹
  // 梭车回位：回位前不能再挂钩
  boolean rehookEarly = p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
  double tr = 0;
  while (tr < 60 && p.cat.phase() != CatapultPhase.READY) { p.tick(); tr += DT; }
  out(name, "rehookEarly", rehookEarly ? 1 : 0);
  out(name, "retractTime", tr);
  out(name, "retractExpect", trackLen / CatapultTuning.RETRACT_SPEED + 1.0);
 }

 public static void main(String[] args) {
  if (args.length > 0 && "dump".equals(args[0])) {
   DUMP = true;
   launch("l20", 20000, 60, 40, 0, 0, 0.4);
   launch("l45", 45000, 67, 90, 0, 0, 0.4);
   launch("sea30", 30000, 60, 60, 15, 2.0, 0.4);
   offX = 0.4; rollDeg = 3.0;
   launch("offset", 30000, 60, 60, 15, 2.0, 0.4);
   System.out.println("DONE");
   return;
  }
  launch("l20", 20000, 60, 40, 0, 0, 0.4);
  launch("l30", 30000, 60, 60, 0, 0, 0.4);
  launch("l45", 45000, 67, 90, 0, 0, 0.4);
  launch("sea30", 30000, 60, 60, 15, 2.0, 0.4);
  launch("sea45", 45000, 67, 90, 15, 2.0, 0.4);
  // 前轮偏中线 0.4 m 挂钩 + 甲板横摇 ±3°：导向把弹射杆拉回中线，不中止
  offX = 0.4; rollDeg = 3.0;
  launch("offset", 30000, 60, 60, 15, 2.0, 0.4);
  offX = 0; rollDeg = 0;
  // 2026-10-27 用户"弹射到最后好像把飞机猛的往地上勾"：末速设得远高于这架飞机的起飞速度（末端升力 3 / 4 倍机重）。
  // 主起落架先离甲板、弹射杆还把机头按着 → 绕前轮低头；离舰判定（主起落架不吃力 0.05 s）提前脱钩
  liftAtEnd = 4.0; vRefOff = 0;
  launch("flyoff", 20000, 60, 40, 0, 0, 0.4);
  liftAtEnd = 3.0;
  launch("flyoff30", 30000, 60, 60, 0, 0, 0.4);
  liftAtEnd = 1.0; vRefOff = 8;
  // 机头歪 10°（> 对正 6°）挂上：导向拉不正偏航 → 一直不放行（ALIGN），挂着不出推力
  yawDeg = 10;
  {
   EmalsSimProbe p = setup(30000, 60, 0, 0);
   boolean hooked = p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
   p.run(0.5);
   double s0 = p.cat.lastS();
   p.run(2.5);
   CatapultPreflight r = p.cat.fire(60);
   p.run(0.5);
   out("crooked", "hooked", hooked ? 1 : 0);
   out("crooked", "refused", !r.ok() && "ALIGN".equals(r.reason()) && p.cat.phase() == CatapultPhase.HOOKED && !p.cat.seated() ? 1 : 0);
   out("crooked", "yaw", Math.abs(p.cat.lastYawDeg()));
   out("crooked", "drift", Math.abs(p.cat.lastS() - s0));
  }
  yawDeg = 0;
  // 起落架画面：Java 与 geometry.py 的弹射杆放下角 / 挂头前伸同式（俯仰 −3° / 0 / +3°）
  for (int k = -1; k <= 1; k++) {
   out("pose", "seated" + (k + 1), LandingGearPose.launchBarSeated(Math.toRadians(3.0 * k)));
   out("pose", "tip" + (k + 1), LandingGearPose.launchBarTipAhead(Math.toRadians(3.0 * k)));
  }
  out("pose", "tipConst", CatapultTuning.LAUNCH_BAR_TIP_AHEAD);
  // 牵制杆：额定内（推力 0.9 W）不动；超额定（1.6 W）提前脱开
  {
   EmalsSimProbe p = setup(20000, 60, 0, 0);
   p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
   p.brake = 0; p.thrustW = 0.9;
   p.run(0.5);
   double s0 = p.cat.lastS();
   p.run(3.0);
   out("hold", "drift", Math.abs(p.cat.lastS() - s0));
   out("hold", "still", p.cat.phase() == CatapultPhase.HOOKED ? 1 : 0);
  }
  {
   EmalsSimProbe p = setup(20000, 60, 0, 0);
   p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
   p.brake = 0; p.thrustW = 1.6;
   p.run(3.0);
   out("holdSlip", "slip", p.events.contains("HOLDBACK_SLIP") ? 1 : 0);
  }
  // 预检拒绝
  {
   CatapultPreflight a = CatapultPreflight.check(45000, 0, 80, 37);
   out("refuseAccel", "refused", !a.ok() && "ACCEL".equals(a.reason()) ? 1 : 0);
   out("refuseAccel", "feasible", a.feasibleSpeed());
   // 可行末速正好是过载 / 推力上限在这段行程里能给的：v² = 2·a上限·行程
   double aMax = Math.min(CatapultTuning.MAX_ACCEL_G * CatapultTuning.G, CatapultTuning.FORCE_MARGIN * CatapultTuning.MAX_FORCE / 45000);
   out("refuseAccel", "feasibleCheck", Math.abs(a.feasibleSpeed() * a.feasibleSpeed() - 2 * aMax * 37) / (2 * aMax * 37));
   CatapultPreflight sh = CatapultPreflight.check(20000, 0, 60, 4);
   out("refuseShort", "refused", !sh.ok() && "STROKE".equals(sh.reason()) ? 1 : 0);
   CatapultPreflight ok = CatapultPreflight.check(30000, 0, 60, 57);
   out("energy", "formula", ok.ok() ? Math.abs(ok.requiredJ() - 0.5 * 30000 * 60 * 60 / CatapultTuning.EFFICIENCY) / ok.requiredJ() : 1);
   CatapultPreflight f = CatapultPreflight.check(80000, 0, 50, 27);
   out("refuseForce", "refused", !f.ok() && "FORCE".equals(f.reason()) ? 1 : 0);
   // 拒绝时状态不变（仍挂着，没有推力）
   EmalsSimProbe p = setup(30000, 60, 0, 0);
   p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
   CatapultPreflight r = p.cat.fire(80);   // 57 m 行程到 80 m/s 要 5.7 g
   out("refuseAccel", "stillHooked", !r.ok() && "ACCEL".equals(r.reason()) && p.cat.phase() == CatapultPhase.HOOKED ? 1 : 0);
  }
  // 提前离地 → 中止，之后不再有推力
  {
   EmalsSimProbe p = setup(20000, 90, 0, 0);
   p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd);
   p.run(0.7);                       // 弹射杆坐稳
   p.vRef = 25; p.liftAtRef = 4.0;   // 升力远超机重 + 弹射杆下压：整机被抬离甲板
   p.brake = 0;
   p.cat.fire(60);
   p.run(5.0);
   out("abortAir", "aborted", p.events.contains("ABORT_AIRBORNE") ? 1 : 0);
   out("abortAir", "forceAfter", p.forceAfterAbort ? 1 : 0);
  }
  // 甲板快照丢失 → 中止
  {
   CatapultShot c = new CatapultShot(new WheelVec(0, DECK_Y, 40), new WheelVec(0, 0, -1), WheelVec.UP, 57);
   EmalsSimProbe p = setup(20000, 60, 0, 0);
   c.tryHook(p.state(), p.deck(), p.hook, p.fwd);
   for (int i = 0; i < 40; i++) c.step(p.state(), p.deck(), true, DT);  // 坐稳
   c.fire(55);
   for (int i = 0; i < 30; i++) c.step(p.state(), p.deck(), true, DT);
   CatapultOutput o = c.step(p.state(), null, true, DT);
   out("abortDeck", "aborted", "ABORT_DECK".equals(o.event()) && o.force().length() == 0 ? 1 : 0);
  }
  // 跨线程外壳 CatapultLink：物理线程停了 → HOOKED 脱钩（UNHOOK_STALE）；行程中轨道断了 → abort 停力（ABORT_DECK）
  {
   EmalsSimProbe p = setup(20000, 60, 0, 0);
   CatapultLink l = new CatapultLink(new CatapultShot(new WheelVec(0, DECK_Y, 40), new WheelVec(0, 0, -1), WheelVec.UP, 57), 7);
   boolean hooked = l.tryHook(11, 22, p.state(), p.deck(), p.hook, p.fwd, 0L);
   CatapultOutput o1 = l.stepPhysics(p.state(), p.deck(), true, DT, 100_000_000L);
   l.stepMain(0.05, 300_000_000L, 0.5);
   boolean stillHooked = l.phase() == CatapultPhase.HOOKED;
   l.stepMain(0.05, 700_000_000L, 0.5);
   out("link", "hooked", hooked && o1 != null && l.aircraftId() == 11 && l.noseKey() == 22 ? 1 : 0);
   out("link", "staleUnhook", stillHooked && l.phase() == CatapultPhase.READY && "UNHOOK_STALE".equals(l.pollEvent()) ? 1 : 0);
   l.tryHook(11, 22, p.state(), p.deck(), p.hook, p.fwd, 800_000_000L);
   for (int i = 0; i < 40; i++) l.stepPhysics(p.state(), p.deck(), true, DT, 800_000_000L + i * 16_000_000L);  // 坐稳 0.6 s
   CatapultPreflight pre = l.fire(55);
   for (int i = 40; i < 80; i++) l.stepPhysics(p.state(), p.deck(), true, DT, 800_000_000L + i * 16_000_000L);
   CatapultPhase before = l.phase();
   l.abort();
   boolean aborted = "ABORT_DECK".equals(l.pollEvent()) && l.phase() == CatapultPhase.RETRACT;
   out("link", "abort", pre.ok() && before == CatapultPhase.STROKE && aborted && l.stepPhysics(p.state(), p.deck(), true, DT, 2_000_000_000L) == null ? 1 : 0);
   l.requestFire();
   out("link", "fireReq", l.consumeFireRequest() && !l.consumeFireRequest() ? 1 : 0);
   // HUD / 控制台的其它请求位：挂钩（指定飞机 / 任意）、脱钩、换档累加，取一次就清
   l.requestHook(11);
   boolean hk = l.consumeHookRequest() == 11 && l.consumeHookRequest() == -1;
   l.requestHook(0);
   hk &= l.consumeHookRequest() == 0;
   l.requestUnhook();
   boolean uh = l.consumeUnhookRequest() && !l.consumeUnhookRequest();
   l.requestSpeedStep(1); l.requestSpeedStep(1); l.requestSpeedStep(-1);
   boolean sp = l.consumeSpeedSteps() == 1 && l.consumeSpeedSteps() == 0;
   l.setEndSpeed(70);
   out("link", "requests", hk && uh && sp && l.endSpeed() == 70 ? 1 : 0);
   // 回位：主线程推进梭车，回到 READY
   for (int i = 0; i < 400 && l.phase() != CatapultPhase.READY; i++) l.stepMain(0.05, 3_000_000_000L, 0.5);
   out("link", "retract", l.phase() == CatapultPhase.READY ? 1 : 0);
  }
  // 挂钩条件：偏离中线 1 m 挂不上
  {
   EmalsSimProbe p = new EmalsSimProbe(20000);
   p.cat = new CatapultShot(new WheelVec(0, DECK_Y, 40), new WheelVec(0, 0, -1), WheelVec.UP, 57);
   p.brake = 1;
   p.placeOnDeck(1.0, 40 + 6, 0.05, WheelVec.ZERO, 0);
   p.run(1.5);
   out("hookOff", "hooked", p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd) ? 1 : 0);
  }
  // 前轮停在起点后 0.3 m（> HOOK_BEHIND）：梭车不能再往后退，弹射杆够不着推块 → 挂不上
  {
   EmalsSimProbe p = new EmalsSimProbe(20000);
   p.cat = new CatapultShot(new WheelVec(0, DECK_Y, 40), new WheelVec(0, 0, -1), WheelVec.UP, 57);
   p.brake = 1;
   p.placeOnDeck(0, 40 + 6 + 0.3, 0.05, WheelVec.ZERO, 0);
   p.run(1.5);
   out("hookBehind", "hooked", p.cat.tryHook(p.state(), p.deck(), p.hook, p.fwd) ? 1 : 0);
  }
  System.out.println("DONE");
 }
}
'''

GATES = []
for s, label in (("l20", "20 t / 60 m/s / 轨道 40"), ("l30", "30 t / 60 m/s / 轨道 60"), ("l45", "45 t / 67 m/s / 轨道 90"),
                 ("sea30", "航母 15 m/s + 纵摇 ±2°：30 t / 60 m/s"), ("sea45", "航母 15 m/s + 纵摇 ±2°：45 t / 67 m/s")):
    GATES += [
        (s, "hooked", ">=", 1, f"{label}：前轮在起点挂上"),
        (s, "preOk", ">=", 1, f"{label}：预检通过"),
        (s, "released", ">=", 1, f"{label}：行程末端脱钩"),
        (s, "aborts", "<=", 0, f"{label}：无中止"),
        (s, "endErr", "<=", 0.02, f"{label}：末速（相对甲板）误差 ≤ 2%"),
        (s, "p2m", "<=", 1.10, f"{label}：峰均比 ≤ 1.10（恒拖曳力）"),
        (s, "peakTowG", "<=", 5.0, f"{label}：拖曳峰值 ≤ 5 g"),
        (s, "energyRatio", "<=", 1.05, f"{label}：实际用能 ≤ 预检能量 × 1.05"),
        (s, "lateral", "<=", 0.03, f"{label}：行程中弹射杆挂头离中线 ≤ 0.03 m（梭车画面核对过的对正包络）"),
        (s, "yaw", "<=", 2.0, f"{label}：机头相对甲板偏转 ≤ 2°"),
        (s, "earlyAlign", ">=", 1, f"{label}：挂上立刻发令 → 拒绝 ALIGN（弹射杆还在落），仍挂着"),
        (s, "seatTime", "<=", 1.05, f"{label}：正对挂上 → 0.6 s 坐稳，1 s 内可发令"),
        (s, "rehookEarly", "<=", 0, f"{label}：梭车回位前不能再挂钩"),
        (s, "flyoff", "<=", 0, f"{label}：正常弹射不会提前脱钩（主起落架一直吃力）"),
        (s, "relQ", ">=", -2.0, f"{label}：脱钩那一刻不低头（俯仰角速度 ≥ −2°/s）"),
    ]
GATES += [
    ("flyoff", "flyoff", ">=", 1, "末端升力 4 倍机重（末速设得过高）：主起落架离甲板后提前脱钩（FLYOFF）"),
    ("flyoff", "relSpeedFrac", ">=", 0.7, "提前脱钩时速度已到设定末速的 70% 以上（飞得起来）"),
    ("flyoff", "relQ", ">=", -6.0, "提前脱钩：离舰时低头角速度 ≥ −6°/s（不脱钩时 −18°/s，往下扎）"),
    ("flyoff", "minPitchAfter", ">=", -1.5, "提前脱钩：离舰后 1.5 s 内机头最低 ≥ −1.5°（不脱钩时 −2.5° 且还在往下转）"),
    ("flyoff", "aborts", "<=", 0, "提前脱钩：不算中止"),
    ("flyoff30", "flyoff", ">=", 1, "30 t、末端升力 3 倍机重：提前脱钩"),
    ("flyoff30", "relQ", ">=", -6.0, "30 t：离舰时低头角速度 ≥ −6°/s（不脱钩时 −15°/s）"),
    ("flyoff30", "minPitchAfter", ">=", -1.5, "30 t：离舰后机头最低 ≥ −1.5°（不脱钩时 −3.9°）"),
    ("offset", "flyoff", "<=", 0, "偏中线 + 横摇：不会提前脱钩"),
    ("offset", "hooked", ">=", 1, "偏中线 0.4 m + 横摇 ±3°：仍能挂上"),
    ("offset", "released", ">=", 1, "偏中线 0.4 m + 横摇 ±3°：行程末端脱钩"),
    ("offset", "aborts", "<=", 0, "偏中线 0.4 m + 横摇 ±3°：无中止"),
    ("offset", "endErr", "<=", 0.02, "偏中线 0.4 m + 横摇 ±3°：末速误差 ≤ 2%"),
    ("offset", "earlyAlign", ">=", 1, "偏中线 0.4 m：挂上立刻发令 → 拒绝 ALIGN（挂头还没拉到中线）"),
    ("offset", "hookLateral", ">=", 0.3, "偏中线 0.4 m：挂上时挂头确实偏（场景有效）"),
    ("offset", "seatTime", "<=", 3.0, "偏中线 0.4 m + 横摇 ±3°：导向 3 s 内把挂头拉到中线 ±0.03 m、弹射杆坐稳"),
    ("offset", "fireLateral", "<=", 0.03, "偏中线 0.4 m：发令时挂头离中线 ≤ 0.03 m"),
    ("offset", "fireYaw", "<=", 6.0, "偏中线 0.4 m：发令时机头偏航 ≤ 6°（飞机绕主轮转了一点，轮轴留在一侧）"),
    ("offset", "lateral", "<=", 0.03, "偏中线 0.4 m + 横摇 ±3°：行程中挂头离中线 ≤ 0.03 m（对正包络）"),
    ("offset", "strokeYaw", "<=", 6.0, "偏中线 0.4 m + 横摇 ±3°：行程中机头偏航 ≤ 6°（对正包络）"),
    ("offset", "endLateral", "<=", 0.01, "偏中线 0.4 m + 横摇 ±3°：脱钩时挂头在中线（≤ 0.01 m）"),
    ("crooked", "hooked", ">=", 1, "机头歪 10° 进挂钩区：能挂上（挂钩区只看前轮位置）"),
    ("crooked", "refused", ">=", 1, "机头歪 10°（> 6°）：导向拉不正偏航 → 一直不落杆、发令拒绝 ALIGN"),
    ("crooked", "yaw", ">=", 6.0, "机头歪 10°：偏航仍超对正包络（场景有效）"),
    ("crooked", "drift", "<=", 0.05, "机头歪 10°：被拒后仍挂着、不出推力（3 s 前移 ≤ 0.05 m）"),
    ("l45", "launchTime", "range", (2.0, 3.5), "45 t / 67 m/s / 87 m 行程：弹射历时 2–3.5 s（公开资料 2–3 s）"),
    ("l20", "retractTime", "<=", 40 / 4.0 + 1.5, "梭车制动后 4 m/s 回位"),
    ("hold", "drift", "<=", 0.05, "牵制杆：挂钩后发动机推力 0.9 倍机重，3 s 前移 ≤ 0.05 m"),
    ("hold", "still", ">=", 1, "牵制杆：额定内保持挂钩"),
    ("holdSlip", "slip", ">=", 1, "牵制杆：推力 1.6 倍机重（超额定 1.5）→ 提前脱开并报出"),
    ("refuseAccel", "refused", ">=", 1, "预检：45 t 在 37 m 行程要到 80 m/s（> 5 g）→ 拒绝"),
    ("refuseAccel", "feasible", "range", (40, 70), "拒绝时给出可行末速"),
    ("refuseAccel", "feasibleCheck", "<=", 1e-9, "拒绝时的可行末速正好是过载 / 推力上限在这段行程里能给的（v² = 2·a上限·行程）"),
    ("refuseAccel", "stillHooked", ">=", 1, "拒绝时状态不变：仍挂着、没有推力（不冷弹射）"),
    ("refuseShort", "refused", ">=", 1, "预检：轨道太短（行程 4 m）→ 拒绝"),
    ("energy", "formula", "<=", 1e-9, "用电记录：½mv²/η（R1 去掉储能方块后电源不设上限，只记录）"),
    ("refuseForce", "refused", ">=", 1, "预检：80 t 要 1.9 MN 以上（超推力余量）→ 拒绝"),
    ("abortAir", "aborted", ">=", 1, "行程中前轮离甲板 > 0.15 s → 中止"),
    ("abortAir", "forceAfter", "<=", 0, "中止后不再施力"),
    ("abortDeck", "aborted", ">=", 1, "甲板快照丢失 → 立即中止、零推力"),
    ("hookOff", "hooked", "<=", 0, "前轮偏离中线 1 m（> 0.6）挂不上"),
    ("hookBehind", "hooked", "<=", 0, "前轮在起点后 0.3 m（> 0.1，梭车退不到）挂不上"),
    ("link", "hooked", ">=", 1, "跨线程外壳：主线程挂钩，物理线程推进"),
    ("link", "staleUnhook", ">=", 1, "跨线程外壳：物理线程停 0.5 s 以上 → 脱钩并报 UNHOOK_STALE"),
    ("link", "abort", ">=", 1, "跨线程外壳：行程中 abort → ABORT_DECK、之后物理线程不再出力"),
    ("link", "fireReq", ">=", 1, "跨线程外壳：HUD 发令请求取一次就清"),
    ("link", "requests", ">=", 1, "跨线程外壳：HUD / 控制台挂钩（指定 / 任意）、脱钩、换档请求取一次就清，末速设定可读"),
    ("link", "retract", ">=", 1, "跨线程外壳：中止后主线程推进梭车回到 READY"),
]

def pose_gates(metrics):
    """Java LandingGearPose 与 art/landing_gear/geometry.py 的弹射杆放下角 / 挂头前伸同式（俯仰 −3° / 0 / +3°）。"""
    import math
    sys.path.insert(0, str(HERE.parents[1] / "art/landing_gear"))
    import geometry as LG  # noqa: E402
    m = metrics.get("pose", {})
    out = []
    for k in (-1, 0, 1):
        pd = math.radians(3.0 * k)
        a, b = m.get(f"seated{k + 1}"), m.get(f"tip{k + 1}")
        out.append((a is not None and abs(a - LG.lb_seated(pd)) < 1e-3 and b is not None and abs(b - LG.lb_tip_ahead_px(pd) / 16) < 1e-4,
                    f"弹射杆放下角 / 挂头前伸：Java == geometry.py（俯仰 {3 * k:+d}°）"))
    out.append((abs(m.get("tipConst", 0) - LG.lb_tip_ahead_px(0.0) / 16) < 1e-4, "CatapultTuning.LAUNCH_BAR_TIP_AHEAD == 静载挂头前伸"))
    return out


PURE_CATAPULT = ["CatapultTuning", "CatapultPreflight", "CatapultPhase", "CatapultOutput", "CatapultShot", "CatapultStatus", "CatapultLink"]


def source_contracts():
    import re
    src = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/vehicle/catapult"
    out = []
    for n in PURE_CATAPULT:
        t = re.sub(r"/\*.*?\*/|//[^\n]*", "", (src / f"{n}.java").read_text(encoding="utf-8"), flags=re.S)
        out.append((len(re.findall(r"\b(class|interface|enum|record)\s+[A-Z]\w*", t)) == 1
                    and not re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", t) and "switch" not in t
                    and not re.search(r"\bimport\s+net\.minecraft", t),
                    f"[src] catapult/{n}.java: 纯 Java、单一顶层类型、无匿名类 / switch"))
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--dump", help="把代表性弹射回放写成 JSON（art/emals/build.py 生成 3D 演示用）")
    args = ap.parse_args()
    javac, java = DECK.find_java(args.jdk or os.environ.get("JAVA_HOME"))
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    root = HERE.parents[1] / "src/main/java/com/yourname/radaraddon/vehicle"
    files = [root / "wheel" / f"{n}.java" for n in DECK.PURE] + [root / "catapult" / f"{n}.java" for n in PURE_CATAPULT]
    with tempfile.TemporaryDirectory(prefix="radar-emals-sim-") as d:
        (Path(d) / "DeckSimProbe.java").write_text(DECK.SOURCE, encoding="utf-8")
        (Path(d) / "EmalsSimProbe.java").write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", d, *map(str, files), str(Path(d) / "DeckSimProbe.java"),
                        str(Path(d) / "EmalsSimProbe.java")], check=True)
        if args.dump:
            dump = subprocess.run([java, "-cp", d, "com.yourname.radaraddon.vehicle.wheel.EmalsSimProbe", "dump"],
                                  check=True, capture_output=True, text=True).stdout
            import json
            reps = {}
            for line in dump.splitlines():
                if line.startswith("R "):
                    _, name, track, vend, mass, data = line.split(" ", 5)
                    reps[name] = {"track": float(track), "vEnd": float(vend), "mass": float(mass), "samples": json.loads(data)}
            Path(args.dump).write_text(json.dumps(reps, separators=(",", ":")) + "\n", encoding="utf-8")
            print(f"wrote {args.dump}: {', '.join(sorted(reps))}")
        out = subprocess.run([java, "-cp", d, "com.yourname.radaraddon.vehicle.wheel.EmalsSimProbe"],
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
            print(("OK   " if ok else "FAIL ") + f"{scen:12s} {key:12s} {v:.4g}  {label}")
        if not ok:
            fails.append(f"{scen}.{key}")
    extra = source_contracts() + pose_gates(metrics)
    for ok, label in extra:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
        if not ok:
            fails.append(label)
    if args.verbose:
        for s, m in sorted(metrics.items()):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(m.items())))
    n = len(GATES) + len(extra)
    print("FAILED %d / %d" % (len(fails), n) if fails else "ALL PASSED (%d gates)" % n)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
