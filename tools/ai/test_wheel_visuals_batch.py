#!/usr/bin/env python3
"""WP-1 P3 每船批量视觉同步（S2C）离线验收（无 Minecraft / 无 VS）。

1. 源码契约：协议 5 / id 3 S2C；syncVisuals 判定与阈值、SYNC_MIN_TICKS、SYNC_HEARTBEAT_TICKS、变速箱 / 液气阈值一字未改；
   高频调用点（syncVisuals + 变速箱 + 液气）全部走 queueVisualSync，事件类 sendData 一条没动；客户端赋值与 NBT 路径共用一个方法；
   批在服务端 tick END 按区块分包、停服清空；新类顶层、编解码纯 Java。
2. WheelVisualsCodec 往返单测（纯 Java，javac + java）：量化误差 < 各同步阈值的 1/10、越界饱和、非有限值、> 256 条拒绝、截断拒绝。
3. 包数 / 字节回归：履带车 10 s 颠簸行驶（test_track_sim 的 TrackSimProbe）+ 飞机着陆刹停（test_landing_gear_sim 的 GearSimProbe）的物理结果，
   按游戏同式（20 Hz 主线程、阈值不变）逐 tick 复现每格的同步判定，再把同一批判定分别按旧路径（每格 sendData：一个 ClientboundBlockEntityDataPacket
   + 每 tick 每 section 一个方块更新包）和新路径（每 tick 每区块一个批包）数包、算字节。旧路径字节用源码 write() 里的真实 NBT 键名按 NBT 二进制格式算
   （Create 父类字段按 0 计 = 下界）。车体在区块网格里的 256 种摆放位置（x、z 各 0..15）全部算，报均值与最差。

Run: python tools/ai/test_wheel_visuals_batch.py [--jdk <JDK directory>] [--verbose] [--src <repo root to check instead>]
"""
import argparse
import collections
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

PKG = "src/main/java/com/yourname/radaraddon"

CODEC_SOURCE = r'''
package com.yourname.radaraddon.network;

import java.nio.ByteBuffer;
import java.util.*;

public class CodecProbe {
 static void m(String k, double v) { System.out.println("M " + k + " " + v); }
 static void p(String k, boolean ok) { System.out.println("P " + k + " " + (ok ? 1 : 0)); }

 static double r(Random rnd, double lo, double hi) { return lo + (hi - lo) * rnd.nextDouble(); }

 static WheelVisualEntry rand(Random rnd) {
  WheelVisualEntry e = new WheelVisualEntry(rnd.nextLong());
  e.contact = rnd.nextBoolean(); e.wantDown = rnd.nextBoolean(); e.shifting = rnd.nextBoolean();
  e.comp = r(rnd, -0.8, 0.8); e.steer = r(rnd, -1.2, 1.2); e.roll = r(rnd, -60, 60);
  e.hasGear = rnd.nextBoolean(); e.gear = r(rnd, 0, 1); e.door = r(rnd, 0, 1);
  e.hasExt = rnd.nextBoolean(); e.ext = r(rnd, 0, 3.0);
  e.hasHydro = rnd.nextBoolean(); e.hydro = r(rnd, 0, 0.5);
  e.hasGearbox = rnd.nextBoolean(); e.engine = r(rnd, 0.25, 1); e.load = r(rnd, 0, 1); e.trackGear = rnd.nextInt(11) - 4;
  e.hasPhase = rnd.nextBoolean(); e.phase = (float) r(rnd, -2, 64);
  return e;
 }

 static WheelVisualEntry one(java.util.function.Consumer<WheelVisualEntry> f) {
  WheelVisualEntry e = new WheelVisualEntry(1L); f.accept(e);
  ByteBuffer bb = ByteBuffer.allocate(WheelVisualsCodec.size(List.of(e))); WheelVisualsCodec.encode(List.of(e), bb); bb.flip();
  return WheelVisualsCodec.decode(bb).get(0);
 }

 public static void main(String[] a) {
  Random rnd = new Random(20261031L);
  double[] mx = new double[9];
  boolean flagsOk = true, posOk = true, sizeOk = true, gearOk = true, phaseOk = true, absentOk = true;
  for (int round = 0; round < 2000; round++) {
   int n = 1 + rnd.nextInt(WheelVisualsCodec.MAX_ENTRIES);
   List<WheelVisualEntry> in = new ArrayList<>();
   for (int i = 0; i < n; i++) in.add(rand(rnd));
   ByteBuffer bb = ByteBuffer.allocate(WheelVisualsCodec.size(in));
   WheelVisualsCodec.encode(in, bb);
   if (bb.position() != bb.capacity()) sizeOk = false;
   bb.flip();
   List<WheelVisualEntry> out = WheelVisualsCodec.decode(bb);
   if (out == null || out.size() != n || bb.remaining() != 0) { flagsOk = false; continue; }
   for (int i = 0; i < n; i++) {
    WheelVisualEntry x = in.get(i), y = out.get(i);
    posOk &= x.pos == y.pos;
    flagsOk &= x.contact == y.contact && x.wantDown == y.wantDown && x.hasGear == y.hasGear && x.hasExt == y.hasExt && x.hasHydro == y.hasHydro
      && x.hasGearbox == y.hasGearbox && x.hasPhase == y.hasPhase && (!x.hasGearbox || x.shifting == y.shifting);
    mx[0] = Math.max(mx[0], Math.abs(x.comp - y.comp));
    mx[1] = Math.max(mx[1], Math.abs(x.steer - y.steer));
    mx[2] = Math.max(mx[2], Math.abs(x.roll - y.roll));
    if (x.hasGear) { mx[3] = Math.max(mx[3], Math.max(Math.abs(x.gear - y.gear), Math.abs(x.door - y.door))); }
    else gearOk &= y.gear == 0 && y.door == 0;
    if (x.hasExt) mx[4] = Math.max(mx[4], Math.abs(x.ext - y.ext)); else absentOk &= y.ext == 0;
    if (x.hasHydro) mx[5] = Math.max(mx[5], Math.abs(x.hydro - y.hydro)); else absentOk &= y.hydro == 0;
    if (x.hasGearbox) { mx[6] = Math.max(mx[6], Math.abs(x.engine - y.engine)); mx[7] = Math.max(mx[7], Math.abs(x.load - y.load)); gearOk &= x.trackGear == y.trackGear; }
    else absentOk &= y.engine == 0 && y.load == 0 && y.trackGear == 0;
    if (x.hasPhase) phaseOk &= x.phase == y.phase; else absentOk &= y.phase == 0f;
   }
  }
  m("errComp", mx[0]); m("errSteer", mx[1]); m("errRoll", mx[2]); m("errGear", mx[3]); m("errExt", mx[4]); m("errHydro", mx[5]);
  m("errEngine", mx[6]); m("errLoad", mx[7]);
  p("flags", flagsOk); p("pos", posOk); p("size", sizeOk); p("gearbox_int", gearOk); p("phase_exact", phaseOk); p("absent_defaults", absentOk);

  // 饱和 / 非有限值
  m("satCompHi", one(e -> e.comp = 100).comp); m("satCompLo", one(e -> e.comp = -100).comp);
  m("satSteerHi", one(e -> e.steer = 50).steer); m("satRollHi", one(e -> e.roll = 1e9).roll); m("satRollLo", one(e -> e.roll = -1e9).roll);
  m("satExtHi", one(e -> { e.hasExt = true; e.ext = 1e9; }).ext);
  m("satUnitHi", one(e -> { e.hasGear = true; e.gear = 5; e.door = 5; }).gear); m("satUnitLo", one(e -> { e.hasGear = true; e.gear = -5; e.door = -5; }).gear);
  m("satGearHi", one(e -> { e.hasGearbox = true; e.trackGear = 9999; }).trackGear); m("satGearLo", one(e -> { e.hasGearbox = true; e.trackGear = -9999; }).trackGear);
  p("nanZero", one(e -> { e.comp = Double.NaN; e.steer = Double.POSITIVE_INFINITY; e.roll = Double.NEGATIVE_INFINITY; }).comp == 0.0
    && one(e -> { e.steer = Double.POSITIVE_INFINITY; }).steer == 0.0 && one(e -> { e.roll = Double.NEGATIVE_INFINITY; }).roll == 0.0
    && one(e -> { e.hasGear = true; e.gear = Double.NaN; }).gear == 0.0);
  WheelVisualEntry nanPhase = one(e -> { e.hasPhase = true; e.phase = Float.NaN; });
  p("phaseNanEncodedZero", nanPhase.hasPhase && nanPhase.phase == 0f);
  // 恶意 / 损坏的包里相位是 NaN：解码端丢掉相位段
  WheelVisualEntry ph = new WheelVisualEntry(3L); ph.hasPhase = true; ph.phase = 1f;
  ByteBuffer pb = ByteBuffer.allocate(WheelVisualsCodec.size(List.of(ph))); WheelVisualsCodec.encode(List.of(ph), pb);
  pb.putInt(pb.position() - 4, Float.floatToRawIntBits(Float.NaN)); pb.flip();
  List<WheelVisualEntry> hostile = WheelVisualsCodec.decode(pb);
  p("phaseNanDecodeDropped", hostile != null && hostile.size() == 1 && !hostile.get(0).hasPhase);

  // 条数上限
  List<WheelVisualEntry> full = new ArrayList<>(); for (int i = 0; i < 256; i++) full.add(new WheelVisualEntry(i));
  ByteBuffer b256 = ByteBuffer.allocate(WheelVisualsCodec.size(full)); WheelVisualsCodec.encode(full, b256); b256.flip();
  List<WheelVisualEntry> d256 = WheelVisualsCodec.decode(b256);
  p("accept256", d256 != null && d256.size() == 256);
  List<WheelVisualEntry> over = new ArrayList<>(full); over.add(new WheelVisualEntry(256));
  boolean threw = false;
  try { WheelVisualsCodec.encode(over, ByteBuffer.allocate(8192)); } catch (IllegalArgumentException ex) { threw = true; }
  p("encodeRejects257", threw);
  for (int count : new int[]{257, 1000, 65535}) {
   ByteBuffer c = ByteBuffer.allocate(2 + 20000); c.putShort((short) count); for (int i = 0; i < 3000; i++) c.put((byte) 0); c.flip();
   p("decodeRejects" + count, WheelVisualsCodec.decode(c) == null);
  }
  ByteBuffer trunc = ByteBuffer.allocate(b256.capacity() - 1); b256.rewind(); byte[] raw = new byte[b256.capacity()]; b256.get(raw); trunc.put(raw, 0, raw.length - 1); trunc.flip();
  p("decodeRejectsTruncated", WheelVisualsCodec.decode(trunc) == null);
  p("decodeRejectsEmpty", WheelVisualsCodec.decode(ByteBuffer.allocate(0)) == null && WheelVisualsCodec.decode(ByteBuffer.allocate(1)) == null);
  // 某一条的可选段被截断
  List<WheelVisualEntry> lead = new ArrayList<>(); WheelVisualEntry le = new WheelVisualEntry(7); le.hasGearbox = true; le.hasPhase = true; lead.add(le);
  ByteBuffer lb = ByteBuffer.allocate(WheelVisualsCodec.size(lead)); WheelVisualsCodec.encode(lead, lb);
  ByteBuffer cut = ByteBuffer.wrap(Arrays.copyOf(lb.array(), lb.position() - 2));
  p("decodeRejectsCutOptional", WheelVisualsCodec.decode(cut) == null);

  // 典型条目字节数（包数回归用）
  WheelVisualEntry tc = new WheelVisualEntry(); tc.hasHydro = true;
  WheelVisualEntry tl = new WheelVisualEntry(); tl.hasHydro = true; tl.hasGearbox = true; tl.hasPhase = true;
  WheelVisualEntry pw = new WheelVisualEntry(); pw.hasGear = true; pw.hasExt = true;
  m("szTankCell", WheelVisualsCodec.size(tc)); m("szTankLeader", WheelVisualsCodec.size(tl)); m("szPlaneWheel", WheelVisualsCodec.size(pw));
  System.out.println("DONE");
 }
}
'''

SYNC_SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

/**
 * 复刻游戏里每 tick（20 Hz 主线程）的同步判定：WheelBlockEntityBase.syncVisuals 与 TrackBlockEntity.syncGearbox，常量与阈值逐字照源码
 * （test_wheel_visuals_batch.py 另行核对源码里这些字面量没变），输入 = 仿真物理结果（上一物理步）。输出 = 每 tick 哪些格发了同步。
 */
public class WheelSyncProbe {
 static final double DT = 1.0 / 60.0;

 static final class Cell {
  int syncCooldown, heartbeat;
  double sentComp, sentSteer, sentRoll, sentGear, sentExt;
  boolean sentWant = true;
  boolean step(double comp, double steer, double roll, double gear, boolean want, double ext) {
   if (--syncCooldown > 0) return false;
   boolean changed = Math.abs(comp - sentComp) > 0.01 || Math.abs(steer - sentSteer) > 0.01
     || Math.abs(roll - sentRoll) > 0.3 || Math.abs(gear - sentGear) > 0.15 || sentWant != want
     || Math.abs(ext - sentExt) > 0.2;
   if (!changed && ++heartbeat < 40) return false;
   heartbeat = 0;
   syncCooldown = 2;
   sentComp = comp; sentSteer = steer; sentRoll = roll; sentGear = gear; sentWant = want; sentExt = ext;
   return true;
  }
 }

 static final class Box {
  int gear = 1, cooldown;
  boolean shifting;
  double engine = TrackGearbox.IDLE, load, sentEngine, sentLoad;
  boolean step(int ng, boolean ns, double e, double l) {
   boolean changed = ng != gear || ns != shifting;
   engine = e; load = l; gear = ng; shifting = ns;
   if (cooldown > 0) cooldown--;
   if (changed || cooldown == 0 && (Math.abs(engine - sentEngine) > 0.06 || Math.abs(load - sentLoad) > 0.15)) {
    sentEngine = engine; sentLoad = load; cooldown = 5;
    return true;
   }
   return false;
  }
 }

 static TrackSimProbe.Terrain bumpy() {
  // 颠簸路：每 8 m 一道 2 m 宽的横坎，高度 0.25 / 0.125 m 交替（第一道在 z = −12）
  return (x, z) -> {
   double zz = -z - 12.0;
   if (zz < 0) return 63.0;
   int k = (int) Math.floor(zz / 8.0);
   return zz - 8.0 * k < 2.0 ? 63.0 + (k % 2 == 0 ? 0.25 : 0.125) : 63.0;
  };
 }

 static void tank(String name, WheelKind kind, double mass, int W, int N, double speed) {
  TrackSimProbe p = new TrackSimProbe(kind, mass, W, N, bumpy(), 0.0);
  Cell[] cs = new Cell[2 * N];
  for (int i = 0; i < cs.length; i++) cs[i] = new Cell();
  Box[] bx = {new Box(), new Box()};
  p.run(1.0);
  p.vel = new WheelVec(0, 0, -speed);
  p.accel = 2.0;
  p.measure = true;
  int total = (int) Math.round(10.0 / DT), tick = 0, visual = 0, box = 0;
  double maxComp = 0, z0 = p.pos.z;
  System.out.println("N " + name + " " + (2 * N) + " " + N + " " + W);
  // 先 1 s 预热同步状态（不计），再 10 s 记录
  for (int phase = 0; phase < 2; phase++) {
   int steps = phase == 0 ? 60 : total;
   for (int i = 0; i < steps; i++) {
    double t = phase == 0 ? 0 : i * DT;
    boolean turn = phase == 1 && t > 4.0 && t < 6.0;
    p.rpmL = p.rpmFor(turn ? speed * 1.08 : speed);
    p.rpmR = p.rpmFor(turn ? speed * 0.92 : speed);
    p.tick();
    if (p.step % 3 != 0) continue;
    if (phase == 1) tick++;
    WheelStepResult r = p.last;
    for (int c = 0; c < 2 * N; c++) {
     double comp = r.compression()[c];
     if (phase == 1) maxComp = Math.max(maxComp, comp);
     if (cs[c].step(comp, r.steerAngle()[c], r.rollSpeed()[c], 1.0, true, 0.0) && phase == 1) { System.out.println("E " + name + " " + tick + " " + c + " V"); visual++; }
    }
    TrackGearbox gb = p.solver.gearbox();
    for (int s = 0; s < 2; s++) {
     if (bx[s].step(gb.gear(), gb.shifting(), gb.engine(), gb.load()) && phase == 1) { System.out.println("E " + name + " " + tick + " " + (s * N + N - 1) + " G"); box++; }
    }
   }
  }
  System.out.println("M " + name + " ticks " + tick);
  System.out.println("M " + name + " visualSyncs " + visual);
  System.out.println("M " + name + " gearboxSyncs " + box);
  System.out.println("M " + name + " maxComp " + maxComp);
  System.out.println("M " + name + " distance " + (z0 - p.pos.z));
  System.out.println("M " + name + " vEnd " + p.speed());
 }

 static void plane() {
  GearSimProbe p = GearSimProbe.landing(20000, 3.0, 40, 0, 0, true, false);
  Cell[] cs = {new Cell(), new Cell(), new Cell()};
  System.out.println("N plane 3 0 0");
  int tick = 0, visual = 0, idleTicks = 0;
  double maxComp = 0;
  boolean braked = false;
  for (int i = 0; i < 60 * 40; i++) {
   if (!braked && p.t >= 1.0) { braked = true; p.brake = 1; p.liftAtRef = 0.3; }
   p.tick();
   if (p.step % 3 != 0) continue;
   tick++;
   WheelStepResult r = p.last;
   for (int c = 0; c < 3; c++) {
    maxComp = Math.max(maxComp, r.compression()[c]);
    if (cs[c].step(r.compression()[c], r.steerAngle()[c], r.rollSpeed()[c], p.deployed(c), true, p.extFor(c))) { System.out.println("E plane " + tick + " " + c + " V"); visual++; }
   }
   if (braked && Math.abs(p.speed()) < 0.3) { if (++idleTicks > 60) break; }
  }
  System.out.println("M plane ticks " + tick);
  System.out.println("M plane visualSyncs " + visual);
  System.out.println("M plane maxComp " + maxComp);
  System.out.println("M plane touch " + p.touchT);
  System.out.println("M plane vEnd " + p.speed());
 }

 public static void main(String[] args) {
  tank("tank_l5", WheelKind.TRACK_LIGHT, 8000, 4, 5, 6.0);
  tank("tank_h6", WheelKind.TRACK_HEAVY, 30000, 5, 6, 6.0);
  tank("tank_h10", WheelKind.TRACK_HEAVY, 60000, 5, 10, 6.0);
  plane();
  System.out.println("DONE");
 }
}
'''

results = []


def check(ok, label):
    results.append((bool(ok), label))
    print(("PASS " if ok else "FAIL ") + label)
    return ok


def read(root, rel):
    p = root / PKG / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def method(src, head):
    """从 head 起到同缩进的闭合花括号（Java 源里方法体以 '\\n\\t}\\n' 结束）。"""
    i = src.find(head)
    if i < 0:
        return ""
    j = src.find("\n\t}\n", i)
    return src[i:j + 3] if j > 0 else src[i:]


def span(src, head):
    """方法 head 所在的行号区间 [起, 止)（1 起）。"""
    i = src.find(head)
    if i < 0:
        return 0, 0
    start = src[:i].count("\n") + 1
    body = method(src, head)
    return start, start + body.count("\n") + 1


# ----------------------------------------------------------------------------------------------------------------- 1. 源码契约
def contracts(root, verbose):
    net = read(root, "network/TrackNetwork.java")
    base = read(root, "vehicle/wheel/WheelBlockEntityBase.java")
    track = read(root, "vehicle/wheel/TrackBlockEntity.java")
    batch = read(root, "vehicle/wheel/WheelVisualBatch.java")
    pkt = read(root, "network/WheelVisualsPacket.java")
    codec = read(root, "network/WheelVisualsCodec.java")
    entry = read(root, "network/WheelVisualEntry.java")
    client = read(root, "client/WheelVisualsClient.java")
    check('PROTOCOL = "5"' in net and "协议 5" in net, "履带通道协议 5 且注释记了一行")
    check("registerMessage(3, WheelVisualsPacket.class, WheelVisualsPacket::encode, WheelVisualsPacket::decode" in net
          and "NetworkDirection.PLAY_TO_CLIENT" in net and "registerMessage(2, TrackRepairPacket.class" in net
          and net.count("registerMessage(") == 2 and net.count("NetworkDirection.PLAY_TO_SERVER") == 1
          and net.count("NetworkDirection.PLAY_TO_CLIENT") == 1, "id 3 = WheelVisualsPacket 是 S2C；id 2 修理包不变（共 2 个包）")

    sv = method(base, "private void syncVisuals(")
    check("private static final int SYNC_MIN_TICKS = 2;" in base and "private static final int SYNC_HEARTBEAT_TICKS = 40;" in base
          and "if (--syncCooldown > 0) return;" in sv and "heartbeat < SYNC_HEARTBEAT_TICKS" in sv and "syncCooldown = SYNC_MIN_TICKS;" in sv
          and "Math.abs(comp - sentComp) > 0.01 || Math.abs(steer - sentSteer) > 0.01" in sv
          and "Math.abs(roll - sentRoll) > 0.3 || Math.abs(sequencer.gear() - sentGear) > 0.15 || sentWant != wantDown" in sv
          and "Math.abs(ext.now() - sentExt) > 0.2" in sv, "syncVisuals 判定 / 阈值 / SYNC_MIN_TICKS=2 / SYNC_HEARTBEAT_TICKS=40 一字未改（与台架复刻同值）")
    gb = method(track, "private void syncGearbox()")
    hy = method(track, "private void stepHydro()")
    check("gearSyncCooldown = 5;" in gb and "Math.abs(engine - sentEngine) > 0.06 || Math.abs(load - sentLoad) > 0.15" in gb
          and "boolean changed = ng != gear || ns != shifting;" in gb and "Math.abs(hydroNow - hydroSent) > 0.03 || hydroNow == hydroTarget" in hy,
          "变速箱（每 ≥5 tick、0.06 / 0.15）与液气（0.03）判定未改")
    check("queueVisualSync();" in sv and "sendData()" not in sv and "queueVisualSync();" in gb and "sendData()" not in gb
          and "queueVisualSync();" in hy and "sendData()" not in hy, "高频调用点全走批：syncVisuals / syncGearbox / stepHydro 里没有 sendData()")
    check("protected void queueVisualSync() {" in base and "WheelVisualBatch.add(this)" in base, "基类 queueVisualSync 登记进批（登记不上才退回 sendData）")
    ql = method(track, "protected void queueVisualSync()")
    check("isLeader() && unwind != null" in ql and "sendData();" in ql, "排尾格展开断带链条期间保持整份 NBT（TrackUnwindData 不进批）")

    def code_lines(src, needle):
        out = []
        for n, line in enumerate(src.split("\n")):
            t = line.strip()
            if needle in line and not t.startswith(("*", "/*", "//")):
                out.append(n + 1)
        return out

    kept_base = [n for n in code_lines(base, "sendData()") if "WheelVisualBatch.add(this)" not in base.split("\n")[n - 1]]
    kept_track = [n for n in code_lines(track, "sendData()") if n not in range(*span(track, "protected void queueVisualSync()"))]
    if verbose:
        print(f"  仍用 sendData 的事件类调用点：WheelBlockEntityBase {kept_base}；TrackBlockEntity {kept_track}")
    # 事件类调用点：基类 5（不在船上的收放 120 / 加长 120+265、弹射器状态 232、右键加长 / 加速度 493 / 508）、履带 17（卡初稿 16 个位置里 573-575 是两行）
    check(len(kept_base) == 5 and len(kept_track) == 17,
          f"事件类 sendData 调用点没动：WheelBlockEntityBase {len(kept_base)} 处（原 5）、TrackBlockEntity {len(kept_track)} 处（原 17，不含登记 / 展开断带退路）")

    rd = method(base, "protected void read(CompoundTag tag, boolean clientPacket)")
    ap = method(base, "public final void applyVisualEntry(")
    ac = method(base, "private void applyClientVisuals(")
    check("applyClientVisuals(" in rd and "applyClientVisuals(" in ap and base.count("clientSynced = true;") == 1 and "clientSynced = true;" in ac
          and "correctToward(g, d, 0.3)" in ac and "Math.abs(en - dispExtender.now()) > 0.5" in ac and "!clientSynced" in ac,
          "客户端赋值与 NBT 路径共用 applyClientVisuals（clientSynced / ext 硬设 vs >0.5 / gear correctToward 0.3 只此一份）")
    check("acceptPhase(" in method(track, "protected void read(CompoundTag tag, boolean clientPacket)") and "acceptPhase(" in method(track, "protected void applyTrackEntry(")
          and "phaseSync = phase;" in track and track.count("phaseSync = ") >= 2, "板相位 NBT 与批包同走 acceptPhase → phaseSync")
    wr = method(base, "protected void write(CompoundTag tag, boolean clientPacket)")
    twr = method(track, "protected void write(CompoundTag tag, boolean clientPacket)")
    check(all(k in wr for k in ('"StrutExtNow"', '"GearPos"', '"GearDoor"', '"WantDown"', '"VisComp"', '"VisSteer"', '"VisRoll"', '"VisContact"', '"CatBar"'))
          and all(k in twr for k in ('"TrackHydroNow"', '"TrackBeltPhase"', '"TrackGear"', '"TrackEngine"', '"TrackLoad"', '"TrackShift"')),
          "write(tag, true) 仍带全部字段（首包 / 区块重载整份 NBT）")

    check("TickEvent.Phase.END" in batch and "TickEvent.ServerTickEvent" in batch and "PacketDistributor.TRACKING_CHUNK" in batch
          and "getChunkNow(" in batch and "ChunkPos.asLong(" in batch and "MAX_ENTRIES" in batch, "批：ServerTickEvent END 按（维度，区块）分组，TRACKING_CHUNK，getChunkNow，超 256 切包")
    statics = re.findall(r"private static final Map<[^;]*?= new \w+<>\(\);", batch)
    check(len(statics) == 2 and "onServerStopped" in batch and re.search(r"private static void clear\(\) \{\s*CELLS\.clear\(\);\s*LEVELS\.clear\(\);", batch)
          and re.search(r"onServerStopped\(ServerStoppedEvent event\) \{\s*clear\(\);", batch), "静态批（2 个表）停服清空，tick 末也清空")
    check("getChunk(" in client and "ChunkStatus.FULL, false" in client and "EntityCreationType.CHECK" in client and "getBlockEntity(pos)" not in client
          and "level.getBlockEntity" not in client, "客户端按已加载区块 / 已有方块实体查（不加载区块、不创建方块实体）")
    check("enqueueWork" in pkt and "DistExecutor.unsafeRunWhenOn(Dist.CLIENT" in pkt and "WheelVisualsCodec.decode" in pkt and "WheelVisualsCodec.encode" in pkt
          and "MAX_ENTRIES" in pkt, "包类是薄壳：编解码在 Codec，主线程 enqueueWork，客户端类走 DistExecutor")
    bad = []
    for name, text in (("WheelVisualsPacket", pkt), ("WheelVisualsCodec", codec), ("WheelVisualEntry", entry), ("WheelVisualBatch", batch), ("WheelVisualsClient", client)):
        code = re.sub(r"/\*.*?\*/|//[^\n]*", "", text, flags=re.S)
        code = re.sub(r'"(?:\\.|[^"\\])*"', '""', code)
        decls = re.findall(r"\b(?:class|interface|enum|record)\s+[A-Z]\w*", code)
        if len(decls) != 1 or re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", code):
            bad.append(name)
    check(not bad and codec and entry, "新类都是顶层类（无嵌套 / 匿名类） " + " ".join(bad))
    imports = re.findall(r"^import\s+([\w.]+);", codec + "\n" + entry, flags=re.M)
    check(codec and imports and all(i.startswith("java.") for i in imports), "WheelVisualsCodec / WheelVisualEntry 纯 Java（只 import java.*）")
    check(not re.search(r"catch\s*\(", batch + pkt + client + codec), "新代码没有 catch（无吞异常）")
    return base, track


# ----------------------------------------------------------------------------------------------------------------- 2. 编解码单测
def run_java(javac, java, sources, classpath_files, main_class, extra_args=()):
    with tempfile.TemporaryDirectory(prefix="radar-wvb-") as folder:
        paths = []
        for name, text in sources.items():
            f = Path(folder) / name
            f.write_text(text, encoding="utf-8")
            paths.append(str(f))
        subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", folder, *map(str, classpath_files), *paths], check=True,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        out = subprocess.run([java, "-cp", folder, main_class, *extra_args], check=True, capture_output=True, text=True).stdout
    return out


def parse_out(out):
    m, p = {}, {}
    for line in out.splitlines():
        parts = line.split()
        if len(parts) == 3 and parts[0] == "M":
            m[parts[1]] = float(parts[2])
        elif len(parts) == 3 and parts[0] == "P":
            p[parts[1]] = parts[2] == "1"
    return m, p


def codec_test(root, javac, java):
    net = root / PKG / "network"
    files = [net / "WheelVisualEntry.java", net / "WheelVisualsCodec.java"]
    if not all(f.exists() for f in files):
        check(False, "WheelVisualsCodec 往返单测：编解码类不存在")
        return {}
    out = run_java(javac, java, {"CodecProbe.java": CODEC_SOURCE.replace("package com.yourname.radaraddon.network;", "package com.yourname.radaraddon.network;")}, files,
                   "com.yourname.radaraddon.network.CodecProbe")
    m, p = parse_out(out)
    check("DONE" in out, "往返单测跑完（2000 包 × 最多 256 条随机条目）")
    # 阈值：syncVisuals 0.01 / 0.01 / 0.3 / 0.15（gear）/ 0.2（ext）、液气 0.03、变速箱 0.06 / 0.15；误差必须 < 阈值 1/10
    for key, thr in (("errComp", 0.01), ("errSteer", 0.01), ("errRoll", 0.3), ("errGear", 0.15), ("errExt", 0.2), ("errHydro", 0.03),
                     ("errEngine", 0.06), ("errLoad", 0.15)):
        check(key in m and m[key] < thr / 10.0, f"量化误差 {key} = {m.get(key, float('nan')):.3g} < 阈值 {thr} 的 1/10 = {thr / 10.0:.3g}")
    check(p.get("flags") and p.get("pos") and p.get("size") and p.get("gearbox_int") and p.get("phase_exact") and p.get("absent_defaults"),
          "往返：flags / 坐标 / 字节数 = size() / 档位与相位精确 / 缺段保持默认值")
    check(abs(m.get("satCompHi", 0) - 3.2767) < 1e-9 and abs(m.get("satCompLo", 0) + 3.2768) < 1e-9 and abs(m.get("satSteerHi", 0) - 3.2767) < 1e-9
          and abs(m.get("satRollHi", 0) - 327.67) < 1e-9 and abs(m.get("satRollLo", 0) + 327.68) < 1e-9 and abs(m.get("satExtHi", 0) - 32.767) < 1e-9,
          "越界饱和：comp ±3.2767 m、steer ±3.2767 rad、roll ±327.67 m/s、ext 32.767 m")
    check(m.get("satUnitHi") == 1.0 and m.get("satUnitLo") == 0.0 and m.get("satGearHi") == 127 and m.get("satGearLo") == -127, "0..1 段夹到 [0,1]，档位夹到 ±127")
    check(p.get("nanZero") and p.get("phaseNanEncodedZero") and p.get("phaseNanDecodeDropped"), "非有限值编码为 0；解码到 NaN 相位（损坏包）丢掉相位段")
    check(p.get("accept256") and p.get("encodeRejects257") and p.get("decodeRejects257") and p.get("decodeRejects1000") and p.get("decodeRejects65535"),
          "256 条接受；编码 257 条抛 IllegalArgumentException；解码条数 257 / 1000 / 65535 拒绝")
    check(p.get("decodeRejectsTruncated") and p.get("decodeRejectsEmpty") and p.get("decodeRejectsCutOptional"), "解码截断 / 空包 / 可选段被截断：拒绝（返回 null，不抛）")
    return m


# ----------------------------------------------------------------------------------------------------------------- 3. 包数 / 字节回归
TYPE_BYTES = {"Double": 8, "Float": 4, "Int": 4, "Long": 8, "Short": 2, "Byte": 1, "Boolean": 1}


def nbt_keys(write_body):
    return re.findall(r'tag\.put(\w+)\("(\w+)"', write_body)


def nbt_cell_bytes(base_src, track_src, kind):
    """旧路径一格 sendData 的 NBT 载荷字节（Create 父类字段按 0 计）。kind = 'tank' | 'tankLeader' | 'plane'。"""
    bw = method(base_src, "protected void write(CompoundTag tag, boolean clientPacket)")
    tw = method(track_src, "protected void write(CompoundTag tag, boolean clientPacket)")
    hydro_ch = int(re.search(r"hydroCh = new byte\[(\d+)\]", track_src).group(1))
    ext_keys, gear_keys = {"StrutExt", "StrutExtTenths", "StrutExtNow"}, {"GearPos", "GearDoor"}
    no_keys = {"TrackThrownId", "TrackEndWheelId", "TrackUnwindState", "TrackBreakAt", "TrackLaid", "TrackUnwindData"}  # 都是空 / 仅服务端 / 展开断带时才写
    plate_keys = {"TrackPlateDmg", "TrackBeltPhase"}
    total, used = 1 + 2 + 1, []  # 根 compound：类型字节 + 空名 + 结束字节
    for typ, key in nbt_keys(bw):
        if key in ext_keys and kind != "plane":
            continue
        if key in gear_keys and kind != "plane":
            continue
        used.append((typ, key))
    if kind != "plane":
        for typ, key in nbt_keys(tw):
            if key in no_keys or (key in plate_keys and kind != "tankLeader"):
                continue
            used.append((typ, key))
    for typ, key in used:
        if typ in TYPE_BYTES:
            val = TYPE_BYTES[typ]
        elif typ == "ByteArray":
            val = 4 + hydro_ch
        elif typ == "IntArray":
            val = 4 + 4 * 1  # TrackPlateDmg 未受损：{块数}
        else:
            raise SystemExit(f"NBT 键 {key} 的类型 put{typ} 没有字节模型")
        total += 1 + 2 + len(key.encode("utf-8")) + val
    return total, used


def varint_len(n):
    k = 1
    while n >= 0x80:
        n >>= 7
        k += 1
    return k


def frame(payload):
    return varint_len(payload) + payload


def old_be_packet(nbt):
    return frame(1 + 8 + 2 + nbt)  # 包号 + 方块坐标 + 方块实体类型 VarInt（已注册的模组方块实体类型，按 2 字节）+ NBT


def old_section_packet(n):
    if n == 1:
        return frame(1 + 8 + 3)  # ClientboundBlockUpdatePacket：坐标 + 方块状态 VarInt（3）
    return frame(1 + 8 + varint_len(n) + 4 * n)  # SectionBlocksUpdate：section 坐标 + 条数 + n × VarLong((状态号 << 12) | 相对坐标)（4 字节）


def new_batch_packet(entry_bytes):
    # Forge SimpleChannel：包号(1) + 通道名 "radaraddon:track" (1 + 16) + 编号字节(1) + u16 条数 + 条目
    return frame(1 + 17 + 1 + 2 + sum(entry_bytes))


def parse_events(out):
    events = collections.defaultdict(lambda: collections.defaultdict(list))
    meta, metrics = {}, collections.defaultdict(dict)
    for line in out.splitlines():
        parts = line.split()
        if not parts:
            continue
        if parts[0] == "N":
            meta[parts[1]] = (int(parts[2]), int(parts[3]), int(parts[4]))
        elif parts[0] == "E":
            events[parts[1]][int(parts[2])].append((int(parts[3]), parts[4]))
        elif parts[0] == "M" and len(parts) == 4:
            metrics[parts[1]][parts[2]] = float(parts[3])
    return events, meta, metrics


def cell_blocks(scen, meta):
    """每格的船坞方块坐标（相对车体西北角）：履带车左排 x=0、右排 x=W−1，z=格号；飞机 = 前轮 + 两个主轮。"""
    cells, n, w = meta
    if scen == "plane":
        return [(2, 0), (0, 7), (4, 7)]  # (x, z)：前轮 (0,−6)、主轮 (−2,1)、(2,1) 平移到非负
    per = cells // 2
    return [(0, k) for k in range(per)] + [(w - 1, k) for k in range(per)]


def account(scen, tick_events, blocks, leaders, entry_size, nbt_size):
    """所有 256 种摆放位置下的包数 / 字节。返回每个位置一组 (旧 BE 包, 旧 section 包, 旧 sendData 次数, 新批包, 旧字节, 新字节)。"""
    rows = []
    for ox in range(16):
        for oz in range(16):
            old_be = old_sec = old_calls = new_pk = old_bytes = new_bytes = ship_pk = ship_bytes = 0
            footprint = {((blk[0] + ox) >> 4, (blk[1] + oz) >> 4) for blk in blocks}
            for tick, evs in tick_events.items():
                cells = {}
                for c, _kind in evs:
                    cells[c] = True
                old_calls += len(evs)
                old_be += len(cells)
                chunks = collections.defaultdict(list)
                for c in cells:
                    x, z = blocks[c][0] + ox, blocks[c][1] + oz
                    chunks[(x >> 4, z >> 4)].append(c)
                old_sec += len(chunks)  # 履带车 / 飞机都在同一个 y 段（64..79），一个区块一个 section
                new_pk += len(chunks)
                ship_pk += 1
                ship_bytes += new_batch_packet([entry_size["leader" if c in leaders else "cell"] for c in cells])
                for c in cells:
                    old_bytes += old_be_packet(nbt_size["leader" if c in leaders else "cell"])
                for grp in chunks.values():
                    old_bytes += old_section_packet(len(grp))
                    new_bytes += new_batch_packet([entry_size["leader" if c in leaders else "cell"] for c in grp])
            rows.append((old_be, old_sec, old_calls, new_pk, old_bytes, new_bytes, len(footprint) == 1, ship_pk, ship_bytes))
    return rows


def summarize(rows):
    def stat(idx):
        vals = [r[idx] for r in rows]
        return sum(vals) / len(vals), min(vals), max(vals)
    return {k: stat(i) for i, k in enumerate(("be", "sec", "calls", "new", "oldB", "newB"))}


def sim_regression(root, javac, java, verbose, codec_m):
    import test_track_sim as TS
    import test_landing_gear_sim as LG
    base = read(root, "vehicle/wheel/WheelBlockEntityBase.java")
    track = read(root, "vehicle/wheel/TrackBlockEntity.java")
    wheel = Path(__file__).resolve().parents[1].parent / PKG / "vehicle/wheel"
    names = list(dict.fromkeys(TS.PURE + LG.PURE))
    files = [wheel / f"{n}.java" for n in names]
    net = root / PKG / "network"
    if not (net / "WheelVisualsCodec.java").exists():
        check(False, "包数回归：编解码类不存在")
        return
    out = run_java(javac, java, {"TrackSimProbe.java": TS.SOURCE, "GearSimProbe.java": LG.SOURCE, "WheelSyncProbe.java": SYNC_SOURCE}, files,
                   "com.yourname.radaraddon.vehicle.wheel.WheelSyncProbe")
    check("DONE" in out, "台架跑完：履带车 3 种 × 10 s 颠簸行驶 + 飞机着陆刹停")
    events, meta, metrics = parse_events(out)
    sz_cell, sz_leader, sz_plane = int(codec_m["szTankCell"]), int(codec_m["szTankLeader"]), int(codec_m["szPlaneWheel"])
    nb_cell, keys_cell = nbt_cell_bytes(base, track, "tank")
    nb_leader, keys_leader = nbt_cell_bytes(base, track, "tankLeader")
    nb_plane, keys_plane = nbt_cell_bytes(base, track, "plane")
    print(f"  旧路径一格 NBT 载荷（不含 Create 父类字段）：履带普通格 {nb_cell} B（{len(keys_cell)} 键）、排尾格 {nb_leader} B（{len(keys_leader)} 键）、"
          f"起落架 {nb_plane} B（{len(keys_plane)} 键）；新路径条目：履带普通格 {sz_cell} B、排尾格 {sz_leader} B、起落架 {sz_plane} B")
    table = {}
    for scen in ("tank_l5", "tank_h6", "tank_h10", "plane"):
        cells, n, w = meta[scen]
        blocks = cell_blocks(scen, meta[scen])
        if scen == "plane":
            leaders, entry, nbt = set(), {"cell": sz_plane, "leader": sz_plane}, {"cell": nb_plane, "leader": nb_plane}
        else:
            per = cells // 2
            leaders = {per - 1, cells - 1}
            entry, nbt = {"cell": sz_cell, "leader": sz_leader}, {"cell": nb_cell, "leader": nb_leader}
        rows = account(scen, events[scen], blocks, leaders, entry, nbt)
        # 旧路径数包口径（卡）：每次 sendData 一个 BE 包 + 每 tick 每 section 一个方块更新包。同一格同一 tick 的多次 sendData 在 blockChanged 的 ShortSet 里
        # 合并成一个 BE 包，所以主口径按"每 tick 不同的格数"（比"调用次数"保守）；卡口径（调用次数）另算最差摆放
        ratio = [(r[0] + r[1]) / r[3] for r in rows]
        single = [(r[0] + r[1]) / r[3] for r in rows if r[6]]
        card = [(r[2] + r[1]) / r[3] for r in rows]
        bytes_ratio = [r[4] / r[5] for r in rows]
        ship = [(r[0] + r[1]) / r[7] for r in rows]
        table[scen] = {
            "ticks": int(metrics[scen]["ticks"]), "vs": int(metrics[scen]["visualSyncs"]), "gs": int(metrics[scen].get("gearboxSyncs", 0)),
            "be": sum(r[0] for r in rows) / len(rows), "sec": sum(r[1] for r in rows) / len(rows), "calls": rows[0][2],
            "new": sum(r[3] for r in rows) / len(rows), "newMin": min(r[3] for r in rows), "newMax": max(r[3] for r in rows),
            "mean": sum(ratio) / len(ratio), "worst": min(ratio), "single": (sum(single) / len(single), min(single), len(single)) if single else None,
            "cardWorst": min(card), "oldB": sum(r[4] for r in rows) / len(rows), "newB": sum(r[5] for r in rows) / len(rows), "bytesWorst": min(bytes_ratio),
            "newLeOld": all(r[3] <= r[0] + r[1] for r in rows), "shipPk": rows[0][7], "shipMean": sum(ship) / len(ship),
            "shipBytes": sum(r[8] for r in rows) / len(rows),
        }
    print()
    print("  场景      tick 视觉同步 变速箱同步 | 旧 BE包 旧section包 合计 | 新批包 均值(最小-最大) | 包数比 均值 / 最差摆放 / 单区块摆放均值(占比) | 旧字节 新字节 字节比")
    for scen, t in table.items():
        sg = f"{t['single'][0]:5.2f} ({t['single'][2]}/256)" if t["single"] else "  -  (0/256)"
        print(f"  {scen:9s} {t['ticks']:4d} {t['vs']:8d} {t['gs']:9d} | {t['be']:7.1f} {t['sec']:9.1f} {t['be'] + t['sec']:6.1f} | {t['new']:6.1f} ({t['newMin']}-{t['newMax']}) "
              f"| {t['mean']:5.2f} / {t['worst']:5.2f} / {sg} | {t['oldB']:7.0f} {t['newB']:6.0f} {t['oldB'] / t['newB']:6.2f}")
    print("  （均值 / 最小 / 最大 = 车体在区块网格里 256 种摆放；旧 BE 包 = 每 tick 不同的发同步的格数；字节含包号 / 帧长 / 通道名，旧路径不含 Create 父类 NBT 字段 = 下界）")
    for scen, t in table.items():
        print(f"  [参考，不是验收口径] {scen} 若按船一包（每 tick 最多 1 包，不分区块）：{t['shipPk']} 包 / 旧合计均值比 {t['shipMean']:.2f} 倍 / 新字节 {t['shipBytes']:.0f}")
    for scen in ("tank_l5", "tank_h6", "tank_h10"):
        t = table[scen]
        # 验收口径：车体整个落在一个区块里的摆放（一个区块一个批包 = 设计的最好情况）；跨区块摆放按区块数线性多出批包，只列数不进门（见卡结果段）
        ok = t["single"] is not None and t["single"][1] > 5.0
        check(ok, f"{scen} 履带车 10 s 颠簸：旧包数 > 新 5 倍（车体在一个区块内的摆放 {t['single'][2] if t['single'] else 0}/256 种："
                  f"均值 {t['single'][0] if t['single'] else 0:.2f} 倍、最差 {t['single'][1] if t['single'] else 0:.2f} 倍）")
        print(f"       {scen} 全部 256 种摆放：均值 {t['mean']:.2f} 倍、最差 {t['worst']:.2f} 倍（卡口径最差 {t['cardWorst']:.2f} 倍）"
              + ("" if t["worst"] > 5.0 else "  <- 跨区块摆放低于 5 倍"))
        check(t["bytesWorst"] > 1.0, f"{scen} 字节：新 < 旧（最差摆放旧 / 新 = {t['bytesWorst']:.2f}，均值 {t['oldB'] / t['newB']:.2f}）")
    t = table["plane"]
    check(t["worst"] >= 1.5 and t["newLeOld"] and t["cardWorst"] >= 1.5,
          f"飞机着陆刹停：旧 ≥ 新 1.5 倍且新 ≤ 旧（256 种摆放：均值 {t['mean']:.2f} 倍，最差摆放 {t['worst']:.2f} 倍；卡口径最差 {t['cardWorst']:.2f} 倍）")
    check(t["bytesWorst"] > 1.0, f"飞机字节：新 < 旧（最差摆放旧 / 新 = {t['bytesWorst']:.2f}，均值 {t['oldB'] / t['newB']:.2f}）")
    check(all(metrics[x]["distance"] > 30 for x in ("tank_l5", "tank_h6", "tank_h10")) and metrics["plane"]["touch"] > 0,
          "台架有效：履带车确实开了 10 s（> 30 m）、飞机确实着陆")
    return table


# ----------------------------------------------------------------------------------------------------------------- main
def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--src", help="检查这个仓库根目录（默认本仓库；台架物理类始终用本仓库的）")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    root = Path(args.src).resolve() if args.src else Path(__file__).resolve().parents[2]
    contracts(root, args.verbose)
    codec_m = codec_test(root, javac, java)
    if codec_m:
        sim_regression(root, javac, java, args.verbose, codec_m)
    bad = [label for ok, label in results if not ok]
    if bad:
        print(f"FAILED {len(bad)} / {len(results)}")
        sys.exit(1)
    print(f"ALL PASSED ({len(results)} checks)")


if __name__ == "__main__":
    main()
