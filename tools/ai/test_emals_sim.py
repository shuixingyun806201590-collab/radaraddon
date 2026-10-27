#!/usr/bin/env python3
"""EM-1 P2 电磁弹射器离线仿真：飞机在航母甲板上（P1 两体接触 + 反作用力），由 `vehicle/catapult/CatapultShot` 弹射。

复用 `test_deck_wheel_sim.py` 的两体模型（甲板船运动、起落架相对甲板、反作用力），外加：
- 弹射器状态机：挂钩 → 牵制杆 → 张紧 → 闭环恒拖曳力 → 行程末端脱钩 → 梭车制动回位；
- 预检：储能 / 过载 / 推力不够就拒绝（不做冷弹射）；中止：偏出 / 前轮离甲板 / 甲板丢失。
场景：20 / 30 / 45 t、末速 60–67 m/s、行程 37–87 m；航母 15 m/s + 纵摇 ±2°；牵制杆额定内 / 超额；三类拒绝；提前离地中止；梭车回位；
HUD / 控制台请求位（挂钩 / 弹射 / 脱钩 / 换档）。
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
 WheelVec hook;
 List<String> events = new ArrayList<>();
 boolean forceAfterAbort = false;
 boolean aborted = false;
 double noseMin = 9;
 double lastTowG;
 static boolean DUMP = false;
 StringBuilder rec;

 EmalsSimProbe(double m) {
  super(m);
  // 弹射杆挂点：前起落架轮轴附近（挂点下方 行程 × (1 − 静下沉)）
  hook = new WheelVec(0.5, 64.5 - WheelKind.NOSE_GEAR.travel * (1 - WheelKind.NOSE_GEAR.sag), 0.5 - 6);
 }

 @Override
 WheelVec[] external(WheelBodyState b, WheelBodyState d, WheelStepResult r) {
  if (cat == null) return null;
  boolean nose = r != null && r.compression().length > 0 && r.compression()[0] > 0;
  if (cat.phase() == CatapultPhase.STROKE && r != null) noseMin = Math.min(noseMin, r.compression()[0]);
  CatapultOutput o = cat.step(b, d, nose, DT);
  lastTowG = o.force().dot(d.dirToWorld(new WheelVec(0, 0, -1))) / (mass * WheelTuning.G);
  if (!o.event().isEmpty()) {
   events.add(o.event());
   if (o.event().startsWith("ABORT")) aborted = true;
  }
  boolean any = o.force().length() > 0;
  if (aborted && any) forceAfterAbort = true;
  return any ? new WheelVec[]{ o.force(), o.point() } : null;
 }

 static void out(String s, String k, double v) { System.out.println("M " + s + " " + k + " " + v); }

 /** 摆到轨道起点（前轮挂点对准起点），刹车落稳，挂钩。 */
 static double offX = 0, rollDeg = 0;   // 偏心挂钩 / 甲板横摇（鲁棒性场景）

 static EmalsSimProbe setup(double mass, double trackLen, double U, double pitchDeg) {
  EmalsSimProbe p = new EmalsSimProbe(mass);
  p.U = U;
  p.pitchAmp = Math.toRadians(pitchDeg);
  p.rollAmp = Math.toRadians(rollDeg);
  double zStart = 40;
  p.cat = new CatapultShot(new WheelVec(0, DECK_Y, zStart), new WheelVec(0, 0, -1), WheelVec.UP, trackLen - CatapultTuning.BRAKE_ZONE);
  p.brake = 1;
  p.placeOnDeck(offX, zStart + 6 + 0.3, 0.05, WheelVec.ZERO, 0);
  p.run(1.5);
  return p;
 }

 static double yawRelDeg(EmalsSimProbe p) {
  WheelVec f = p.deck().dirToShip(frame(p.q).apply(new WheelVec(0, 0, -1)));
  return Math.toDegrees(Math.atan2(-f.x, -f.z));
 }

 /** 回放采样（--dump，30 Hz）：[t, 阶段, s, v, 拖曳 g, 横偏, 前轮压缩, 机身质心甲板本地 x y z, 相对甲板俯仰°, 甲板俯仰°, 梭车 s]。 */
 void sample(double tt) {
  if (rec == null || step % 2 != 0) return;
  WheelVec rl = relLocal();
  WheelVec f = deck().dirToShip(frame(q).apply(new WheelVec(0, 0, -1)));
  double dp = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, frame(cq).apply(new WheelVec(0, 0, -1)).y))));
  double comp = last != null && last.compression().length > 0 ? last.compression()[0] : 0;
  if (rec.length() > 1) rec.append(',');
  rec.append(String.format(java.util.Locale.ROOT, "[%.3f,%d,%.3f,%.3f,%.3f,%.4f,%.4f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f]", tt,
    cat.phase().ordinal(), cat.lastS(), cat.lastSpeed(), lastTowG, cat.lastLateral(), comp, rl.x, rl.y, rl.z,
    Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, f.y)))), dp, cat.shuttleS()));
 }

 /** 一次完整弹射。 */
 static void launch(String name, double mass, double vEnd, double trackLen, double U, double pitchDeg, double thrustW) {
  EmalsSimProbe p = setup(mass, trackLen, U, pitchDeg);
  boolean hooked = p.cat.tryHook(p.state(), p.deck(), p.hook);
  p.thrustW = thrustW;
  p.vRef = vEnd + U + 8; p.liftAtRef = 1.0;   // 末端升力 < 机重：飞机在行程内不离地
  if (DUMP) p.rec = new StringBuilder("[");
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
  out(name, "released", p.events.contains("RELEASE") ? 1 : 0);
  out(name, "aborts", p.aborted ? 1 : 0);
  // 诊断：1 = 前轮离甲板，2 = 偏出中线，3 = 甲板丢失
  out(name, "abortKind", p.events.contains("ABORT_AIRBORNE") ? 1 : p.events.contains("ABORT_LATERAL") ? 2 : p.events.contains("ABORT_DECK") ? 3 : 0);
  out(name, "noseLoadMin", p.noseMin);
  out(name, "launchTime", t);
  if (p.rec != null) return;  // 回放模式只要轨迹
  // 梭车回位：回位前不能再挂钩
  boolean rehookEarly = p.cat.tryHook(p.state(), p.deck(), p.hook);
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
  // 牵制杆：额定内（推力 0.9 W）不动；超额定（1.6 W）提前脱开
  {
   EmalsSimProbe p = setup(20000, 60, 0, 0);
   p.cat.tryHook(p.state(), p.deck(), p.hook);
   p.brake = 0; p.thrustW = 0.9;
   p.run(0.5);
   double s0 = p.cat.lastS();
   p.run(3.0);
   out("hold", "drift", Math.abs(p.cat.lastS() - s0));
   out("hold", "still", p.cat.phase() == CatapultPhase.HOOKED ? 1 : 0);
  }
  {
   EmalsSimProbe p = setup(20000, 60, 0, 0);
   p.cat.tryHook(p.state(), p.deck(), p.hook);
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
   p.cat.tryHook(p.state(), p.deck(), p.hook);
   CatapultPreflight r = p.cat.fire(80);   // 57 m 行程到 80 m/s 要 5.7 g
   out("refuseAccel", "stillHooked", !r.ok() && "ACCEL".equals(r.reason()) && p.cat.phase() == CatapultPhase.HOOKED ? 1 : 0);
  }
  // 提前离地 → 中止，之后不再有推力
  {
   EmalsSimProbe p = setup(20000, 90, 0, 0);
   p.cat.tryHook(p.state(), p.deck(), p.hook);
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
   c.tryHook(p.state(), p.deck(), p.hook);
   c.fire(55);
   for (int i = 0; i < 30; i++) c.step(p.state(), p.deck(), true, DT);
   CatapultOutput o = c.step(p.state(), null, true, DT);
   out("abortDeck", "aborted", "ABORT_DECK".equals(o.event()) && o.force().length() == 0 ? 1 : 0);
  }
  // 跨线程外壳 CatapultLink：物理线程停了 → HOOKED 脱钩（UNHOOK_STALE）；行程中轨道断了 → abort 停力（ABORT_DECK）
  {
   EmalsSimProbe p = setup(20000, 60, 0, 0);
   CatapultLink l = new CatapultLink(new CatapultShot(new WheelVec(0, DECK_Y, 40), new WheelVec(0, 0, -1), WheelVec.UP, 57), 7);
   boolean hooked = l.tryHook(11, 22, p.state(), p.deck(), p.hook, 0L);
   CatapultOutput o1 = l.stepPhysics(p.state(), p.deck(), true, DT, 100_000_000L);
   l.stepMain(0.05, 300_000_000L, 0.5);
   boolean stillHooked = l.phase() == CatapultPhase.HOOKED;
   l.stepMain(0.05, 700_000_000L, 0.5);
   out("link", "hooked", hooked && o1 != null && l.aircraftId() == 11 && l.noseKey() == 22 ? 1 : 0);
   out("link", "staleUnhook", stillHooked && l.phase() == CatapultPhase.READY && "UNHOOK_STALE".equals(l.pollEvent()) ? 1 : 0);
   l.tryHook(11, 22, p.state(), p.deck(), p.hook, 800_000_000L);
   CatapultPreflight pre = l.fire(55);
   for (int i = 0; i < 40; i++) l.stepPhysics(p.state(), p.deck(), true, DT, 800_000_000L + i * 16_000_000L);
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
   out("hookOff", "hooked", p.cat.tryHook(p.state(), p.deck(), p.hook) ? 1 : 0);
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
        (s, "lateral", "<=", 0.3, f"{label}：离中线 ≤ 0.3 m"),
        (s, "yaw", "<=", 2.0, f"{label}：机头相对甲板偏转 ≤ 2°"),
        (s, "rehookEarly", "<=", 0, f"{label}：梭车回位前不能再挂钩"),
    ]
GATES += [
    ("offset", "hooked", ">=", 1, "偏中线 0.4 m + 横摇 ±3°：仍能挂上"),
    ("offset", "released", ">=", 1, "偏中线 0.4 m + 横摇 ±3°：行程末端脱钩"),
    ("offset", "aborts", "<=", 0, "偏中线 0.4 m + 横摇 ±3°：无中止"),
    ("offset", "endErr", "<=", 0.02, "偏中线 0.4 m + 横摇 ±3°：末速误差 ≤ 2%"),
    ("offset", "lateral", "<=", 0.6, "偏中线 0.4 m + 横摇 ±3°：行程中离中线 ≤ 0.6 m"),
    ("offset", "endLateral", "<=", 0.1, "偏中线 0.4 m + 横摇 ±3°：脱钩时已被导向拉回中线（≤ 0.1 m）"),
    ("offset", "yaw", "<=", 3.0, "偏中线 0.4 m + 横摇 ±3°：机头相对甲板偏转 ≤ 3°"),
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
    ("link", "hooked", ">=", 1, "跨线程外壳：主线程挂钩，物理线程推进"),
    ("link", "staleUnhook", ">=", 1, "跨线程外壳：物理线程停 0.5 s 以上 → 脱钩并报 UNHOOK_STALE"),
    ("link", "abort", ">=", 1, "跨线程外壳：行程中 abort → ABORT_DECK、之后物理线程不再出力"),
    ("link", "fireReq", ">=", 1, "跨线程外壳：HUD 发令请求取一次就清"),
    ("link", "requests", ">=", 1, "跨线程外壳：HUD / 控制台挂钩（指定 / 任意）、脱钩、换档请求取一次就清，末速设定可读"),
    ("link", "retract", ">=", 1, "跨线程外壳：中止后主线程推进梭车回到 READY"),
]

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
    for ok, label in source_contracts():
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
        if not ok:
            fails.append(label)
    if args.verbose:
        for s, m in sorted(metrics.items()):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(m.items())))
    n = len(GATES) + len(PURE_CATAPULT)
    print("FAILED %d / %d" % (len(fails), n) if fails else "ALL PASSED (%d gates)" % n)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
