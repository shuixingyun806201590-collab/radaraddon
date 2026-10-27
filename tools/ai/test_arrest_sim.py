#!/usr/bin/env python3
"""AG-1 舰载阻拦索离线仿真：飞机（P1 两体模型）在航母甲板上着舰，尾钩钩住阻拦索。

用游戏里同一份 `vehicle/wheel/*`（起落架、相对甲板接触）与 `vehicle/arrest/*`（尾钩运行态 `TailhookRuntime`、
钩臂 `TailhookArm`、阻拦索 `ArrestShot` / `ArrestLink`）；物理 60 Hz，"主线程"（收回 / 换索）每步跟着推进。
甲板 30 m 宽，四根索间距 12 m；飞机 20–30 t，着舰相对速度 65–90 m/s。
场景：正中、航行 + 纵横摇、偏中线 + 偏航、重载、超速崩断、满推力、硬着舰跳索、拉平飘过（BOLTER）、
收回中的索不判钩、滑行压过不挂、陆上阻拦索、菲涅尔透镜光球；逐步核对拦阻力与两滑轮座反力等大反向。
用法：python tools/ai/test_arrest_sim.py [--verbose] [--jdk PATH] [--dump art/arrest/preview/replays.json]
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

import com.yourname.radaraddon.vehicle.arrest.*;
import java.util.*;

public class ArrestSimProbe extends DeckSimProbe {
 List<ArrestLink> links = new ArrayList<>();
 TailhookSpec spec;
 TailhookRuntime hook = new TailhookRuntime();
 boolean worldDeck = false;
 List<String> events = new ArrayList<>();
 double maxReact = 0, minTip = 9, noseMax = 0, holdMaxS = -1e9, holdStartS = Double.NaN, minSAfterTrap = 1e9, trapS = Double.NaN;
 double trapLat = Double.NaN, trapComLat = Double.NaN, trapYaw = Double.NaN, forceAfterEnd = 0, firstTipTouchZ = Double.NaN;
 double peakTipAfterTouch = -1, peakTipZ = Double.NaN;
 int latSteps = 0, latToward = 0;   // 钩住、钩尖离中线 > 0.5 m 的步数；其中钢索合力横向分量指向中线的步数
 int caughtWire = 0;
 boolean ended = false;
 double thrustOnCatch = 0;   // 钩住那一刻飞行员推满油门（防 BOLTER）
 double throttleBackAfter = -1;   // 停住后这么多 s 收油门（< 0 一直顶着）
 double trapT = -1, releaseT = -1, throttleT = -1, clearT = -1, stowT = -1, releaseVertexH = 9;
 boolean releasedWhilePushing = false;
 int catches = 0;
 static boolean DUMP = false;
 StringBuilder rec;

 ArrestSimProbe(double m) {
  super(m);
  // 尾钩：机腹后部，铰点 (0.5, 64.6, 6.5)（主轮挂点后 5 m、高 0.1 m），朝后 +z、朝下 −y，臂长 2 m
  // 机头机腹抬高 0.4 m（舰载机前起落架长、机头翘：拦阻时前轮被压得很深也不擦甲板；只改本仿真的机体，不动 P1 场景）
  for (int i = 0; i < hullPts.length; i++) if (hullPts[i].z < -2.5) hullPts[i] = new WheelVec(hullPts[i].x, hullPts[i].y + 0.4, hullPts[i].z);
  spec = new TailhookSpec(99, new WheelVec(0.5, 64.6, 6.5), new WheelVec(0, 0, 1), new WheelVec(0, -1, 0), 2.0, true, -5);
 }

 /** 四根索：甲板宽 30 m（x −15..15），z = z1, z1 − 12, …；拉出 L。 */
 void wires(double z1, int n, double runout) {
  for (int k = 0; k < n; k++) {
   double z = z1 - 12 * k;
   ArrestLink l = new ArrestLink(new ArrestShot(new WheelVec(-15, DECK_Y + ArrestTuning.WIRE_HEIGHT, z),
     new WheelVec(15, DECK_Y + ArrestTuning.WIRE_HEIGHT, z)), worldDeck ? 0 : DECK_ID, worldDeck ? -5 : 0);
   l.setRunout(runout);
   l.setWireNo(k + 1);
   links.add(l);
  }
 }

 @Override
 WheelVec[] external(WheelBodyState b, WheelBodyState d, WheelStepResult r) {
  WheelBodyState dk = worldDeck ? ArrestLink.WORLD_DECK : d;
  ArrestOutput o = hook.step(1, spec, b, links, l -> dk, DT, nanos());
  String e = hook.pollEvent();
  if (!e.isEmpty()) events.add(e);
  if ("CLEAR".equals(e)) {
   // 游戏里 inducer 清 HUD 放下手柄、方块实体锁红石：尾钩自动收起
   spec = new TailhookSpec(spec.key(), spec.pivot(), spec.aft(), spec.down(), spec.armLen(), false, spec.worldKey());
   clearT = t;
  }
  if (clearT >= 0 && stowT < 0 && hook.theta() < 1e-3) stowT = t - clearT;
  if (throttleBackAfter >= 0 && trapT >= 0 && throttleT < 0 && t - trapT >= throttleBackAfter) {
   thrustW = 0;
   throttleT = t;
  }
  for (ArrestLink l : links) {
   l.stepMain(DT, nanos(), 0.5);
   for (String ev = l.pollEvent(); ev != null; ev = l.pollEvent()) {
    events.add(ev + "#" + l.wireNo());
    if ("CATCH".equals(ev)) {
     catches++;
     caughtWire = l.wireNo();
     if (thrustOnCatch > 0) thrustW = thrustOnCatch;
    }
    if ("TRAP".equals(ev)) {
     trapT = t;
     ArrestStatus st = l.status();
     trapS = st.lastRunout();
     WheelVec tipL = dk.toShip(b.toWorld(hook.tipShip()));
     trapLat = tipL.x;
     trapComLat = dk.toShip(pos).x;   // 甲板中线 x = 0
     trapYaw = yawRelDeg(this);
     holdStartS = st.lastRunout();
    }
    if ("RELEASE".equals(ev)) {
     releaseT = t;
     WheelVec vv = l.status().vertex();
     releaseVertexH = vv == null ? 9 : vv.y - DECK_Y;
     if (thrustW > 0) releasedWhilePushing = true;
    }
    if ("RELEASE".equals(ev) || "PARTED".equals(ev) || ev.startsWith("ABORT")) ended = true;
   }
  }
  if (!Double.isNaN(hook.tipHeight())) {
   minTip = Math.min(minTip, hook.tipHeight());
   if (Double.isNaN(firstTipTouchZ) && hook.tipHeight() < 1e-6) firstTipTouchZ = dk.toShip(b.toWorld(hook.tipShip())).z;
   else if (!Double.isNaN(firstTipTouchZ) && hook.tipHeight() > peakTipAfterTouch) {
    peakTipAfterTouch = hook.tipHeight();
    peakTipZ = dk.toShip(b.toWorld(hook.tipShip())).z;
   }
  }
  ArrestLink eng = hook.engaged();
  if (eng != null && r != null && r.compression().length > 0) noseMax = Math.max(noseMax, r.compression()[0]);
  if (eng != null && eng.phase() == ArrestPhase.HOLD) holdMaxS = Math.max(holdMaxS, eng.status().s());
  if (eng != null && !Double.isNaN(trapS)) minSAfterTrap = Math.min(minSAfterTrap, eng.status().s());
  if (o == null || !o.hasForce()) return null;
  if (ended) forceAfterEnd = Math.max(forceAfterEnd, o.force().length());
  WheelVec tipL = dk.toShip(o.point()), fL = dk.dirToShip(o.force());
  if (Math.abs(tipL.x) > 0.5 && o.phase() == ArrestPhase.RUNOUT) {
   latSteps++;
   if (fL.x * tipL.x < 0) latToward++;
  }
  WheelVec sum = o.force().add(o.reactA()).add(o.reactB());
  maxReact = Math.max(maxReact, sum.length() / Math.max(1.0, o.force().length()));
  return new WheelVec[]{ o.force(), o.point() };
 }

 static double yawRelDeg(DeckSimProbe p) {
  WheelVec f = p.deck().dirToShip(frame(p.q).apply(new WheelVec(0, 0, -1)));
  return Math.toDegrees(Math.atan2(-f.x, -f.z));
 }

 /** 绕甲板"上"把飞机偏航 deg（左正），质心不动。 */
 void yawBy(double deg) {
  q = qmul(qaxis(0, 1, 0, Math.toRadians(deg)), q);
  refresh();
 }

 /** 回放采样（--dump，30 Hz）：[t, 阶段(-1 没钩；钩住 / 收回 / 崩断的那根索), 拉出 s, 钩尖甲板本地 x y z, 质心甲板本地 x y z, 相对甲板俯仰°, 偏航°, 臂角°, 张力 kN, 钢索 V 顶点 x z, 几号索]。 */
 void sample() {
  if (rec == null || step % 2 != 0) return;
  WheelBodyState dk = worldDeck ? ArrestLink.WORLD_DECK : deck();
  WheelVec tl = dk.toShip(state().toWorld(hook.tipShip())), rl = dk.toShip(pos);
  WheelVec f = dk.dirToShip(frame(q).apply(new WheelVec(0, 0, -1)));
  ArrestLink eng = hook.engaged();
  ArrestLink shown = eng;
  if (shown == null) for (ArrestLink l : links) if (l.status().vertex() != null || l.phase() == ArrestPhase.PARTED) shown = l;
  ArrestStatus st = shown == null ? null : shown.status();
  WheelVec vx = st == null || st.vertex() == null ? null : st.vertex();
  if (rec.length() > 1) rec.append(',');
  rec.append(String.format(java.util.Locale.ROOT, "[%.3f,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%.2f,%.1f,%.3f,%.3f,%d]",
    t, st == null ? -1 : st.phase().ordinal(), st == null ? 0 : st.s(), tl.x, tl.y - DECK_Y, tl.z, rl.x, rl.y - DECK_Y, rl.z,
    Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, f.y)))), yawRelDeg(this), Math.toDegrees(hook.theta()),
    st == null ? 0 : st.tension() / 1000, vx == null ? 0 : vx.x, vx == null ? 0 : vx.z, shown == null ? 0 : shown.wireNo()));
 }

 @Override
 void tick() {
  super.tick();
  sample();
 }

 /** 回放用：各索在甲板本地的 z（两端 x = ±15）。 */
 String wiresJson() {
  StringBuilder s = new StringBuilder("[");
  for (ArrestLink l : links) s.append(s.length() > 1 ? "," : "").append(String.format(java.util.Locale.ROOT, "%.3f", l.a().z));
  return s.append(']').toString();
 }

 static void out(String s, String k, double v) { System.out.println("M " + s + " " + k + " " + v); }

 /** 着舰：质心在甲板本地 (offX, ·, zStart)、静载高度上方 h，相对甲板速度 vRel 向 −z、下沉 sink，抬头 pitch°，偏航 yaw°。 */
 static ArrestSimProbe approach(double mass, double U, double vRel, double sink, double h, double pitchDeg, double offX, double yawDeg) {
  ArrestSimProbe p = new ArrestSimProbe(mass);
  p.U = U;
  p.vRef = vRel + U; p.liftAtRef = 0.85;
  p.placeOnDeck(offX, 100, h, new WheelVec(0, -sink, -vRel), pitchDeg);
  if (yawDeg != 0) p.yawBy(yawDeg);
  p.measure = true;
  return p;
 }

 /** 一次拦阻：跑到松脱（或 12 s），记指标。 */
 static ArrestSimProbe trap(String name, ArrestSimProbe p, double runout, double secs) {
  if (DUMP) p.rec = new StringBuilder("[");
  double tt = 0;
  while (tt < secs && !p.ended) { p.tick(); tt += DT; }
  double after = 0;
  while (after < 2.0) { p.tick(); after += DT; }
  if (p.rec != null) {
   for (int i = 0; i < 120; i++) p.tick();
   p.rec.append(']');
   System.out.println("R " + name + " " + runout + " " + p.mass + " " + p.wiresJson() + " " + p.rec);
  }
  ArrestLink w = p.caughtWire > 0 ? p.links.get(p.caughtWire - 1) : null;
  ArrestStatus st = w == null ? null : w.status();
  out(name, "caught", p.caughtWire > 0 ? 1 : 0);
  out(name, "wire", p.caughtWire);
  out(name, "trapped", p.events.stream().anyMatch(e -> e.startsWith("TRAP")) ? 1 : 0);
  out(name, "parted", p.events.stream().anyMatch(e -> e.startsWith("PARTED")) ? 1 : 0);
  out(name, "released", p.events.stream().anyMatch(e -> e.startsWith("RELEASE")) ? 1 : 0);
  out(name, "aborts", p.events.stream().anyMatch(e -> e.startsWith("ABORT")) ? 1 : 0);
  out(name, "bolter", p.events.stream().anyMatch(e -> e.startsWith("BOLTER")) ? 1 : 0);
  out(name, "runoutErr", Double.isNaN(p.trapS) ? 1 : Math.abs(p.trapS - runout) / runout);
  out(name, "runout", Double.isNaN(p.trapS) ? -1 : p.trapS);
  out(name, "peakG", st == null ? 0 : st.lastPeakG());
  out(name, "v0", st == null ? 0 : st.lastV0());
  out(name, "minTip", p.minTip);
  out(name, "react", p.maxReact);
  out(name, "latStop", Double.isNaN(p.trapLat) ? 99 : Math.abs(p.trapLat));
  out(name, "comLatStop", Double.isNaN(p.trapComLat) ? 99 : Math.abs(p.trapComLat));
  out(name, "peakLoad", st == null ? 0 : st.lastPeakLoad());
  out(name, "latToward", p.latSteps == 0 ? 1 : (double) p.latToward / p.latSteps);
  out(name, "yawStop", Double.isNaN(p.trapYaw) ? 99 : Math.abs(p.trapYaw));
  out(name, "holdCreep", Double.isNaN(p.holdStartS) || p.holdMaxS < -1e8 ? 0 : p.holdMaxS - p.holdStartS);
  out(name, "rollback", Double.isNaN(p.holdStartS) || p.minSAfterTrap > 1e8 ? 0 : p.holdStartS - p.minSAfterTrap);
  out(name, "noseComp", p.noseMax / WheelKind.NOSE_GEAR.travel);
  out(name, "forceAfterEnd", p.forceAfterEnd);
  out(name, "releaseAfterStop", p.trapT < 0 || p.releaseT < 0 ? -1 : p.releaseT - p.trapT);
  out(name, "releaseAfterThrottle", p.throttleT < 0 || p.releaseT < 0 ? -1 : p.releaseT - p.throttleT);
  out(name, "releasedWhilePushing", p.releasedWhilePushing ? 1 : 0);
  out(name, "clear", p.clearT >= 0 ? 1 : 0);
  out(name, "hookStow", p.stowT);
  out(name, "catches", p.catches);
  out(name, "vertexStartH", p.releaseVertexH);
  System.out.println("E " + name + " " + String.join(",", p.events));
  return p;
 }

 public static void main(String[] args) {
  boolean dump = args.length > 0 && "dump".equals(args[0]);
  DUMP = dump;
  // 1 正中：20 t、相对 65 m/s、下沉 2.5 m/s、抬头 3°、拉出 60 m
  {
   ArrestSimProbe p = approach(20000, 0, 65, 2.5, 1.6, 3.0, 0, 0);
   p.wires(75, 4, 60);
   trap("center", p, 60, 12);
   // 收回：按 6 m/s 回到 READY；钢索顶点从钩尖（贴甲板）边退边升回钢索高
   if (!DUMP && p.caughtWire > 0) {
    ArrestLink lw = p.links.get(p.caughtWire - 1);
    double left = lw.status().retractLeft(), tr = 0;
    WheelVec vLast = lw.status().vertex();
    while (lw.phase() != ArrestPhase.READY && tr < 40) {
     WheelVec vv = lw.status().vertex();
     if (vv != null) vLast = vv;
     lw.stepMain(DT, 0, 0.5);
     tr += DT;
    }
    out("center", "retractTime", tr);
    out("center", "retractExpect", left / ArrestTuning.RETRACT_SPEED);
    out("center", "vertexEndErr", vLast == null ? 9 : Math.abs(vLast.y - (DECK_Y + ArrestTuning.WIRE_HEIGHT)));
   }
  }
  // 2 航母 15 m/s + 纵摇 ±2° + 横摇 ±3°
  { ArrestSimProbe p = approach(20000, 15, 65, 2.5, 1.6, 3.0, 0, 0); p.pitchAmp = Math.toRadians(2); p.rollAmp = Math.toRadians(3); p.wires(75, 4, 60); trap("sea", p, 60, 12); }
  // 3 偏中线 4 m + 偏航 3°
  { ArrestSimProbe p = approach(20000, 15, 65, 2.5, 1.6, 3.0, 4.0, 3.0); p.wires(75, 4, 60); trap("offset", p, 60, 12); }
  // 4 重载 30 t / 70 m/s / 80 m；超速 30 t / 90 m/s / 40 m → 拉到底崩断
  { ArrestSimProbe p = approach(30000, 0, 70, 2.5, 1.6, 3.0, 0, 0); p.wires(75, 4, 80); trap("heavy", p, 80, 12); }
  { ArrestSimProbe p = approach(30000, 0, 90, 2.5, 1.6, 3.0, 0, 0); p.wires(75, 4, 40); trap("overspeed", p, 40, 12); }
  // 5 着舰后满推力 0.6 W
  { ArrestSimProbe p = approach(20000, 0, 65, 2.5, 1.6, 3.0, 0, 0); p.thrustOnCatch = 0.6; p.throttleBackAfter = 3.0; p.wires(75, 4, 60); trap("thrust", p, 60, 12); }
  // 5b 停住后一直顶着满推力：阻拦机一直拉住，到保持上限才松
  { ArrestSimProbe p = approach(20000, 0, 65, 2.5, 1.6, 3.0, 0, 0); p.thrustOnCatch = 0.6; p.wires(75, 4, 60); trap("thrustHold", p, 60, 16); }
  // 6 硬着舰（下沉 4 m/s）：先空跑量出钩尖第一次碰甲板的位置，把 1 号索放在它后面 2 m（钩头还弹在空中），2 号再后 12 m
  {
   ArrestSimProbe dry = approach(20000, 0, 65, 4.0, 1.6, 3.0, 0, 0);
   dry.wires(20, 1, 60);   // 远在前面的一根索：只为给钩臂一块甲板面
   for (int i = 0; i < 60; i++) dry.tick();   // 钩头碰甲板 → 回弹最高处
   double zt = dry.peakTipZ;
   ArrestSimProbe p = approach(20000, 0, 65, 4.0, 1.6, 3.0, 0, 0);
   p.wires(zt, 4, 60);
   trap("skip", p, 60, 12);
   out("skip", "touchZ", dry.firstTipTouchZ);
   out("skip", "bounce", dry.peakTipAfterTouch);
   out("skip", "missHigh1", p.links.get(0).status().lastReason().equals("HIGH") ? 1 : 0);
  }
  // 7 拉平飘过：升力 = 机重、不下沉，钩尖离甲板约 1 m 飞过全部索 → BOLTER，零力
  {
   ArrestSimProbe p = approach(20000, 0, 65, 0.0, 2.6, 0.0, 0, 0);
   p.liftAtRef = 1.0;
   p.wires(75, 4, 60);
   if (DUMP) p.rec = new StringBuilder("[");
   p.run(3.5);
   if (p.rec != null) System.out.println("R bolter 60 " + p.mass + " " + p.wiresJson() + " " + p.rec.append(']'));
   out("bolter", "bolter", p.events.stream().anyMatch(e -> e.equals("BOLTER_HIGH")) ? 1 : 0);
   out("bolter", "caught", p.caughtWire > 0 ? 1 : 0);
   System.out.println("E bolter " + String.join(",", p.events));
  }
  // 8 甲板未就绪：第一架钩住、松脱后索在收回；第二架马上着舰，越过收回中的索（FOUL）钩住下一根
  {
   ArrestSimProbe a = approach(20000, 0, 65, 2.5, 1.6, 3.0, 0, 0);
   a.wires(75, 4, 60);
   trap("foulFirst", a, 60, 12);
   int w = a.caughtWire;
   ArrestSimProbe b = approach(20000, 0, 65, 2.5, 1.6, 3.0, 0, 0);
   b.links = a.links;
   ArrestPhase before = w > 0 ? a.links.get(w - 1).phase() : ArrestPhase.READY;
   trap("foul", b, 60, 12);
   out("foul", "firstWire", w);
   out("foul", "retractingBefore", before == ArrestPhase.RETRACT ? 1 : 0);
   out("foul", "otherWire", b.caughtWire > 0 && b.caughtWire != w ? 1 : 0);
   out("foul", "foulNoted", w > 0 && a.links.get(w - 1).status().lastReason().equals("FOUL") ? 1 : 0);
  }
  // 9 滑行（Create 驱动 5 m/s）压过钢索：不挂，原因 SLOW
  {
   ArrestSimProbe p = new ArrestSimProbe(20000);
   p.wires(70, 1, 60);
   p.placeOnDeck(0, 70 - 15, 0.05, WheelVec.ZERO, 0);
   p.run(1.5);
   p.yawBy(180);   // 机头朝 +z（尾钩朝 −z），向 +z 滑过钢索
   p.run(1.0);
   p.driveSpeed = 5; p.accelCmd = 1.0;
   p.run(8.0);
   out("taxi", "caught", p.caughtWire > 0 ? 1 : 0);
   out("taxi", "slowNoted", p.links.get(0).status().lastReason().equals("SLOW") ? 1 : 0);
   out("taxi", "crossed", p.relLocal().z > 75 ? 1 : 0);
  }
  // 10 陆上阻拦索（世界甲板）
  {
   ArrestSimProbe p = new ArrestSimProbe(20000);
   p.cPos = p.cComShip;          // 甲板船与世界重合（恒等变换、静止）
   p.worldDeck = true;
   p.vRef = 65; p.liftAtRef = 0.85;
   p.placeOnDeck(0, 100, 1.6, new WheelVec(0, -2.5, -65), 3.0);
   p.measure = true;
   p.wires(75, 4, 60);
   trap("land", p, 60, 12);
  }
  // 11 菲涅尔透镜光球（LensBall，渲染器同一份）：在下滑道上 = 正中格；偏高 0.5° = 往上 2 格；偏低 2° = 最下红格；
  //    在透镜后面 / 水平偏出 30° / 偏高 2°（出上沿）= 看不到
  {
   double g = 3.5, d = 800;
   out("lens", "onSlope", LensBall.cell(d, d * Math.tan(Math.toRadians(g)), 0, g));
   out("lens", "high05", LensBall.cell(d, d * Math.tan(Math.toRadians(g + 0.5)), 0, g));
   int low = LensBall.cell(d, d * Math.tan(Math.toRadians(g - 2)), 0, g);
   out("lens", "low2", low);
   out("lens", "lowRed", LensBall.red(low) ? 1 : 0);
   out("lens", "behind", LensBall.cell(-50, 5, 0, g));
   out("lens", "wide", LensBall.cell(100, 6, 100 * Math.tan(Math.toRadians(30)), g));
   out("lens", "tooHigh", LensBall.cell(d, d * Math.tan(Math.toRadians(g + 2)), 0, g));
  }
  System.out.println("DONE");
 }
}
'''

GATES = []
for s, label in (("center", "20 t / 65 m/s 正中"), ("sea", "航母 15 m/s + 纵摇 ±2° + 横摇 ±3°"), ("offset", "偏中线 4 m + 偏航 3°"),
                 ("land", "陆上阻拦索")):
    GATES += [
        (s, "caught", ">=", 1, f"{label}：钩住"),
        (s, "trapped", ">=", 1, f"{label}：停住"),
        (s, "aborts", "<=", 0, f"{label}：无中止"),
        (s, "parted", "<=", 0, f"{label}：钢索没断"),
        (s, "runoutErr", "<=", 0.05, f"{label}：停在拉出长度 60 m ± 5%"),
        (s, "peakG", "<=", 4.0, f"{label}：峰值（质心实测减速度）≤ 4 g"),
        (s, "peakLoad", "<=", 4.0, f"{label}：尾钩载荷（钢索沿甲板拉力 / 机重）≤ 4 g"),
        (s, "minTip", ">=", -1e-3, f"{label}：钩头最低点从不低于甲板"),
        (s, "react", "<=", 1e-9, f"{label}：拦阻力与两滑轮座反力等大反向"),
        (s, "released", ">=", 1, f"{label}：停住后回拉、松索、松脱"),
        (s, "rollback", "range", (0.2, 1.0), f"{label}：停住后回拉 0.2–1 m（松钩）"),
        (s, "forceAfterEnd", "<=", 0, f"{label}：松脱后零力"),
        (s, "noseComp", "<=", 0.95, f"{label}：前起落架没压到底"),
    ]
GATES += [
    ("offset", "comLatStop", "<=", 4.5, "偏中线 4 m + 偏航 3°：不出甲板，停住时离中线 ≤ 偏中线 + 0.5 m（第 4 段第 3 条申请改，见卡）"),
    ("offset", "latToward", ">=", 0.99, "偏中线：钢索合力横向分量始终指向中线（V 字两段不等长）"),
    ("offset", "yawStop", "<=", 6.0, "偏中线 4 m + 偏航 3°：停住时偏航 ≤ 6°（不打转）"),
    ("heavy", "caught", ">=", 1, "30 t / 70 m/s / 80 m：钩住"),
    ("heavy", "trapped", ">=", 1, "30 t / 70 m/s / 80 m：停住"),
    ("heavy", "runoutErr", "<=", 0.05, "30 t / 70 m/s / 80 m：停在 80 m ± 5%"),
    ("heavy", "peakG", "<=", 4.0, "30 t / 70 m/s / 80 m：峰值 ≤ 4 g"),
    ("heavy", "react", "<=", 1e-9, "30 t / 70 m/s / 80 m：力与反力等大反向"),
    ("overspeed", "caught", ">=", 1, "30 t / 90 m/s / 40 m：钩住"),
    ("overspeed", "parted", ">=", 1, "30 t / 90 m/s / 40 m（超出能力）：拉到底后钢索崩断并报出"),
    ("overspeed", "trapped", "<=", 0, "超速：没有假装停住"),
    ("overspeed", "forceAfterEnd", "<=", 0, "超速：崩断后零力"),
    ("overspeed", "peakG", "<=", 4.0, "超速：崩断前也不超过 4 g"),
    ("center", "releaseAfterStop", "range", (1.4, 3.0), "自动脱钩：停住 → 回拉走完 → 静止 0.3 s → 松索 → 钢索掉出（约 1.8 s）"),
    ("center", "clear", ">=", 1, "自动脱钩后发 CLEAR（要求收钩）"),
    ("center", "hookStow", "range", (0.5, 1.6), "脱钩后尾钩自动收起，按液压速度约 1.2 s 收好（收钩动画）"),
    ("center", "catches", "range", (1, 1), "脱钩后不会再钩一次"),
    ("thrust", "releasedWhilePushing", "<=", 0, "停住后飞行员还顶着油门：阻拦机一直拉住，不松"),
    ("thrust", "releaseAfterThrottle", "range", (0.2, 2.0), "收油门后才自动脱钩（≤ 2 s）"),
    ("thrust", "clear", ">=", 1, "收油门脱钩后尾钩自动收起"),
    ("thrustHold", "releaseAfterStop", "range", (10.0, 10.8), "一直顶满油门：保持到上限 10 s 才松（不无限挂着）"),
    ("thrustHold", "holdCreep", "<=", 0.7, "一直顶满油门：保持期间被推着前移 ≤ 0.7 m"),
    ("center", "vertexStartH", "<=", 0.05, "钢索从钩里掉出时顶点在钩尖处（贴着甲板），收回中边退边升"),
    ("center", "vertexEndErr", "<=", 0.01, "收回结束时钢索顶点正好回到钢索高（不跳）"),
    ("thrust", "trapped", ">=", 1, "着舰后满推力 0.6 W：仍停住"),
    ("thrust", "runoutErr", "<=", 0.05, "着舰后满推力 0.6 W：停在拉出长度 + 5% 内"),
    ("thrust", "holdCreep", "<=", 0.5, "着舰后满推力 0.6 W：保持阶段被推着前移 ≤ 0.5 m"),
    ("thrust", "peakG", "<=", 4.0, "着舰后满推力：峰值（质心实测减速度）≤ 4 g"),
    ("thrust", "peakLoad", "range", (4.0, 4.7), "着舰后满推力：尾钩载荷 = 减速度 + 推力（阻拦机把推力一起吸收）"),
    ("skip", "missHigh1", ">=", 1, "硬着舰（下沉 4 m/s）：钩头回弹，从 1 号索上面过去（HIGH）"),
    ("skip", "wire", ">=", 2, "硬着舰：跳过 1 号索、钩住后面一根"),
    ("skip", "trapped", ">=", 1, "硬着舰：仍停住"),
    ("skip", "minTip", ">=", -1e-3, "硬着舰：钩头最低点从不低于甲板"),
    ("bolter", "bolter", ">=", 1, "拉平飘过（钩尖离甲板约 1 m）：报 BOLTER（原因 HIGH）"),
    ("bolter", "caught", "<=", 0, "拉平飘过：没钩住"),
    ("foul", "retractingBefore", ">=", 1, "第一架松脱后那根索在收回（甲板未就绪）"),
    ("foul", "foulNoted", ">=", 1, "第二架越过收回中的索：不判钩，原因 FOUL"),
    ("foul", "otherWire", ">=", 1, "第二架钩住另一根 READY 的索"),
    ("foul", "trapped", ">=", 1, "第二架停住"),
    ("center", "retractTime", "<=", 1e9, "收回用时（记录）"),
    ("taxi", "crossed", ">=", 1, "滑行 5 m/s 压过钢索（场景有效）"),
    ("taxi", "caught", "<=", 0, "滑行 < 10 m/s：不挂"),
    ("taxi", "slowNoted", ">=", 1, "滑行：原因 SLOW"),
    ("lens", "onSlope", "range", (4, 4), "透镜：在下滑道上 → 光球在正中格（对齐基准灯）"),
    ("lens", "high05", "range", (6, 6), "透镜：偏高 0.5° → 往上 2 格（每格 0.25°）"),
    ("lens", "low2", "range", (0, 0), "透镜：偏低 2° → 最下一格"),
    ("lens", "lowRed", ">=", 1, "透镜：最下格是红球（太低）"),
    ("lens", "behind", "<=", -1, "透镜：在透镜后面看不到光球"),
    ("lens", "wide", "<=", -1, "透镜：水平偏出 30°（> ±25°）看不到"),
    ("lens", "tooHigh", "<=", -1, "透镜：偏高 2° 光球出上沿"),
]

PURE_ARREST = ["ArrestTuning", "ArrestPhase", "ArrestOutput", "ArrestStatus", "ArrestShot", "ArrestLink", "TailhookSpec",
               "TailhookGeom", "TailhookArm", "TailhookRuntime", "LensBall"]


def source_contracts():
    import re
    src = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/vehicle/arrest"
    out = []
    for n in PURE_ARREST:
        t = re.sub(r"/\*.*?\*/|//[^\n]*", "", (src / f"{n}.java").read_text(encoding="utf-8"), flags=re.S)
        out.append((len(re.findall(r"\b(class|interface|enum|record)\s+[A-Z]\w*", t)) == 1
                    and not re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", t) and "switch" not in t
                    and not re.search(r"\bimport\s+net\.minecraft", t),
                    f"[src] arrest/{n}.java: 纯 Java、单一顶层类型、无匿名类 / switch"))
    return out


def extra_gates(metrics):
    out = []
    f = metrics.get("center", {})
    rt, re_ = f.get("retractTime"), f.get("retractExpect")
    out.append((rt is not None and re_ is not None and abs(rt - re_) <= 0.1, f"收回按 {6} m/s：用时 ≈ 剩余距离 / 速度"))
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--dump", help="把代表性拦阻回放写成 JSON（art/arrest/build.py 生成 3D 演示用）")
    args = ap.parse_args()
    javac, java = DECK.find_java(args.jdk or os.environ.get("JAVA_HOME"))
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    root = HERE.parents[1] / "src/main/java/com/yourname/radaraddon/vehicle"
    files = [root / "wheel" / f"{n}.java" for n in DECK.PURE] + [root / "arrest" / f"{n}.java" for n in PURE_ARREST]
    with tempfile.TemporaryDirectory(prefix="radar-arrest-sim-") as d:
        (Path(d) / "DeckSimProbe.java").write_text(DECK.SOURCE, encoding="utf-8")
        (Path(d) / "ArrestSimProbe.java").write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", d, *map(str, files), str(Path(d) / "DeckSimProbe.java"),
                        str(Path(d) / "ArrestSimProbe.java")], check=True)
        if args.dump:
            dump = subprocess.run([java, "-cp", d, "com.yourname.radaraddon.vehicle.wheel.ArrestSimProbe", "dump"],
                                  check=True, capture_output=True, text=True).stdout
            import json
            reps = {}
            for line in dump.splitlines():
                if line.startswith("R "):
                    _, name, runout, mass, wires, data = line.split(" ", 5)
                    reps[name] = {"runout": float(runout), "mass": float(mass), "wires": json.loads(wires), "samples": json.loads(data)}
            Path(args.dump).parent.mkdir(parents=True, exist_ok=True)
            Path(args.dump).write_text(json.dumps(reps, separators=(",", ":")) + "\n", encoding="utf-8")
            print(f"wrote {args.dump}: {', '.join(sorted(reps))}")
        out = subprocess.run([java, "-cp", d, "com.yourname.radaraddon.vehicle.wheel.ArrestSimProbe"],
                             check=True, capture_output=True, text=True).stdout
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        return 1
    metrics, evs = {}, {}
    for line in out.splitlines():
        parts = line.split(" ", 3)
        if len(parts) == 4 and parts[0] == "M":
            metrics.setdefault(parts[1], {})[parts[2]] = float(parts[3])
        elif line.startswith("E "):
            _, name, *rest = line.split(" ", 2)
            evs[name] = rest[0] if rest else ""
    fails = []
    for scen, key, op, thr, label in GATES:
        v = metrics.get(scen, {}).get(key)
        if v is None:
            fails.append(f"missing {scen}.{key}")
            print(f"FAIL {scen:10s} {key:12s} missing  {label}")
            continue
        ok = v <= thr if op == "<=" else v >= thr if op == ">=" else thr[0] <= v <= thr[1]
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{scen:10s} {key:12s} {v:.4g}  {label}")
        if not ok:
            fails.append(f"{scen}.{key}")
    extra = source_contracts() + extra_gates(metrics)
    for ok, label in extra:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
        if not ok:
            fails.append(label)
    if args.verbose:
        for s, m in sorted(metrics.items()):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(m.items())))
        for s, e in sorted(evs.items()):
            print("events", s, e)
    n = len(GATES) + len(extra)
    print("FAILED %d / %d" % (len(fails), n) if fails else "ALL PASSED (%d gates)" % n)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
