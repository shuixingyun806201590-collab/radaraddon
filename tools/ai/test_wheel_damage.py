#!/usr/bin/env python3
"""WD-1 车轮 / 汽车轮胎 / 起落架机轮中弹（爆胎 / 打飞）与扳手修理离线验收（无 Minecraft / 无 VS）。

A（损伤、物理标志、钩子、修理、存档、语言）
1. 纯类单测（javac + java，编译生产代码）：WheelDamage（大炮 / 射流一发打飞；机炮 3 发爆胎、6 发打飞，高速 3 / 5；机枪 / 破片 / 认不出不伤；
   状态与交给物理的标志）、WheelRepair（600 tick 清零、首包 0.2 s、min(0.25, Δtick × 0.05)、需时变了清零、8 / 16 s、6 m 内收回 8 s）、
   WheelCommand / WheelSpec 爆胎半径；
2. 存档单测：把 WheelBlockEntityBase 里真实的 writeWheelDamage / readWheelDamage 方法体抠出来，配一个只有 put/get 的 CompoundTag 替身编译运行：
   写 → 读一致、旧档没键 = 满耐久在车上、UUID 只存盘、同步包带修理进度；
3. 源码契约：九处履带分流点并列按 WheelArmor.protects 分流（打飞那一 tick 仍保护、外部 Mixin 只按类名反射、MPBD 反射失败按保护、履带分支原文在）；
   新 NBT 键只在非履带写；履带通道协议 6；修理包 / 客户端 / 扳手右键认车轮；/wheelbreak 三个动作；语言键两种语言齐全；新类顶层、无吞异常、
   FakeLevel 先判活。
B（画面与打飞，见下面 B 段）

Run: python tools/ai/test_wheel_damage.py [--jdk <JDK directory>] [--verbose] [--src <repo root to check instead>]
旧代码上跑（--src 指向基线树）新契约 / 单测应当红。
"""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

PKG = "src/main/java/com/yourname/radaraddon"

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


def method4(src, head):
    """四空格缩进的源（Mixin）：方法体以 '\\n    }\\n' 结束。"""
    i = src.find(head)
    if i < 0:
        return ""
    j = src.find("\n    }\n", i)
    return src[i:j + 6] if j > 0 else src[i:]


def strip(t):
    return re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", t, flags=re.S)


def find_java(jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    return javac, (str(Path(javac).with_name("java" + suffix)) if javac else None)


def run_java(javac, java, sources, main_class, folder, sourcepath=None):
    sp = ["-sourcepath", str(sourcepath), "-implicit:class"] if sourcepath else []
    r = subprocess.run([javac, "-encoding", "UTF-8", "-proc:none", *sp, "-d", folder, *map(str, sources)], capture_output=True, text=True)
    if r.returncode != 0:
        return None, r.stderr
    o = subprocess.run([java, "-cp", folder, main_class], capture_output=True, text=True)
    return o.stdout, o.stderr


# ----------------------------------------------------------------------------------------------------------------- 1. 纯类单测
PURE_SOURCE = r'''
package com.yourname.radaraddon.vehicle.wheel;

public class WheelDamageProbe {
 static void p(String k, boolean ok) { System.out.println("P " + k + " " + (ok ? 1 : 0)); }
 static void m(String k, double v) { System.out.println("M " + k + " " + v); }

 /** 满耐久开始，同一种弹打到状态 ≥ target 要几发（50 发内到不了 = −1）。 */
 static int shotsTo(int round, boolean fast, int target) {
  double t = WheelDamage.FULL, h = WheelDamage.FULL;
  for (int n = 1; n <= 50; n++) {
   double[] r = WheelDamage.hit(t, h, round, fast); t = r[0]; h = r[1];
   if (WheelDamage.state(t, h) >= target) return n;
  }
  return -1;
 }

 public static void main(String[] a) {
  int BIG = TrackDamage.BIG_AP, AUTO = TrackDamage.AUTO_AP, HEAT = TrackDamage.HEAT;
  // ---- WheelDamage ----
  p("bigOneGone", shotsTo(BIG, false, WheelDamage.GONE) == 1);
  p("heatOneGone", shotsTo(HEAT, false, WheelDamage.GONE) == 1);
  double[] b = WheelDamage.hit(100, 100, BIG, false), j = WheelDamage.hit(100, 100, HEAT, false);
  p("bigHeatBothZero", b[0] == 0 && b[1] == 0 && j[0] == 0 && j[1] == 0);
  p("autoFlat3", shotsTo(AUTO, false, WheelDamage.FLAT) == 3);
  p("autoGone6", shotsTo(AUTO, false, WheelDamage.GONE) == 6);
  p("fastFlat3", shotsTo(AUTO, true, WheelDamage.FLAT) == 3);
  p("fastGone5", shotsTo(AUTO, true, WheelDamage.GONE) == 5);
  double[] one = WheelDamage.hit(100, 100, AUTO, false);
  p("autoSplit", one[0] == 100 - 38 && one[1] == 100 - 19 && WheelDamage.state(one[0], one[1]) == WheelDamage.OK);
  boolean none = true;
  for (int r : new int[]{-1, 3, 7, 99, Integer.MIN_VALUE}) {
   double[] x = WheelDamage.hit(55, 77, r, false), y = WheelDamage.hit(55, 77, r, true);
   none &= x[0] == 55 && x[1] == 77 && y[0] == 55 && y[1] == 77 && !WheelDamage.harms(r);
  }
  p("otherRoundsHarmless", none && WheelDamage.harms(BIG) && WheelDamage.harms(AUTO) && WheelDamage.harms(HEAT));
  p("state", WheelDamage.state(100, 100) == WheelDamage.OK && WheelDamage.state(0, 50) == WheelDamage.FLAT && WheelDamage.state(50, 0) == WheelDamage.GONE
    && WheelDamage.state(0, 0) == WheelDamage.GONE && WheelDamage.state(Double.NaN, 50) == WheelDamage.FLAT && WheelDamage.state(50, Double.NaN) == WheelDamage.GONE
    && WheelDamage.state(0.001, 0.001) == WheelDamage.OK);
  p("flags", WheelDamage.flags(WheelDamage.OK) == 0 && WheelDamage.flags(WheelDamage.FLAT) == 32 && WheelDamage.flags(WheelDamage.GONE) == 4
    && WheelCommand.WHEEL_FLAT == 32 && WheelCommand.TRACK_LOST == 4);
  p("clampHp", WheelDamage.clampHp(Double.NaN) == 100 && WheelDamage.clampHp(150) == 100 && WheelDamage.clampHp(-3) == 0 && WheelDamage.clampHp(42.5) == 42.5);
  // 物理标志：爆胎半径（WheelSpec.radius）、打飞 = 不接地；没受损半径逐位 = kind.radius
  boolean radii = true;
  for (WheelKind k : WheelKind.values()) {
   WheelSpec ok = new WheelSpec(1, WheelVec.ZERO, new WheelVec(0, 0, -1), k, null, new WheelCommand(0, 0, 1, Double.NaN, 0, 0, Double.NaN, 0), 0);
   WheelSpec fl = new WheelSpec(1, WheelVec.ZERO, new WheelVec(0, 0, -1), k, null, new WheelCommand(0, 0, 1, Double.NaN, 0, 0, Double.NaN, 32), 0);
   radii &= Double.doubleToRawLongBits(ok.radius()) == Double.doubleToRawLongBits(k.radius) && fl.radius() == k.radius * 0.75 && fl.cmd().flat() && !ok.cmd().flat();
  }
  p("flatRadius", radii && WheelTuning.FLAT_RADIUS == 0.75 && WheelTuning.FLAT_LAT == 0.5 && WheelTuning.FLAT_LON == 0.7 && WheelTuning.ROLLING_FLAT == 0.08);
  WheelCommand gone = new WheelCommand(0.5, 0.2, 1, 3.0, 2.0, 0, Double.NaN, WheelDamage.flags(WheelDamage.GONE));
  p("goneStowed", gone.stowed() && gone.deployed() == 0.0);
  // ---- WheelRepair ----
  p("need", WheelRepair.need(WheelDamage.FLAT, false) == 8 && WheelRepair.need(WheelDamage.FLAT, true) == 8 && WheelRepair.need(WheelDamage.GONE, false) == 16
    && WheelRepair.need(WheelDamage.GONE, true) == 8 && WheelRepair.need(WheelDamage.OK, false) == 8 && WheelRepair.RANGE == 6.0 && WheelRepair.KEEP_TICKS == 600);
  WheelRepair r = new WheelRepair();
  boolean st0 = r.starting(1000);
  boolean d1 = r.step(1000, 8);
  p("firstPacket02", st0 && !d1 && r.done() == 0.2 && r.need() == 8 && r.last() == 1000);
  r.step(1004, 8);
  double after4 = r.done();
  r.step(1014, 8);
  double after10 = r.done();
  p("dtRule", Math.abs(after4 - 0.4) < 1e-12 && Math.abs(after10 - 0.65) < 1e-12 && !r.starting(1020) && r.starting(1025));
  // 600 tick 不修清零：Δ = 600 还接着（+0.25），Δ = 601 清零、按首包 +0.2
  r.step(1614, 8);
  double at600 = r.done();
  r.step(2215, 8);
  p("keep600", Math.abs(at600 - 0.9) < 1e-12 && r.done() == 0.2);
  // 需时变了清零（打飞的轮子滚出 / 回到 6 m 内）
  WheelRepair c = new WheelRepair();
  for (int i = 0; i < 10; i++) c.step(5000 + 4 * i, 16);
  double before = c.done();
  c.step(5040, 8);
  p("needChangeResets", Math.abs(before - 2.0) < 1e-9 && Math.abs(c.done() - 0.2) < 1e-12 && c.need() == 8);
  // 按住（每 4 tick 一包）修好要多久：8 s / 16 s / 收回 8 s；修好那包返回 true、进度清零
  for (double need : new double[]{8, 16, WheelRepair.need(WheelDamage.GONE, true)}) {
   WheelRepair q = new WheelRepair();
   int n = 0; long now = 10000; boolean done = false;
   while (!done && n < 1000) { done = q.step(now, need); now += 4; n++; }
   double secs = n * 4 / 20.0;
   m("repairSeconds_" + (int) need, secs);
   p("repairTime_" + (int) need, done && secs >= need - 1e-9 && secs <= need + 0.25 && q.done() == 0 && q.last() == Long.MIN_VALUE && q.need() == need);
  }
  System.out.println("DONE");
 }
}
'''

# 直接编译的生产类；其余纯 Java 依赖（TrackDamage / TrackPose / WheelGround …）由 javac 按 -sourcepath 自己找（引到 MC 类就编译失败 = 不纯）
PURE = ["WheelDamage", "WheelRepair", "WheelSpec", "WheelCommand", "WheelTuning"]


# ----------------------------------------------------------------------------------------------------------------- 2. 存档单测（真实方法体 + CompoundTag 替身）
NBT_TEMPLATE = r'''
package com.yourname.radaraddon.vehicle.wheel;

import java.util.*;

public class WheelNbtProbe {
 /** 原版 CompoundTag 的替身：只有方法体用到的 put / get；缺键返回 0 / false（同原版）。 */
 static class CompoundTag {
  final Map<String, Object> m = new LinkedHashMap<>();
  void putDouble(String k, double v) { m.put(k, v); }
  void putBoolean(String k, boolean v) { m.put(k, v); }
  void putUUID(String k, UUID v) { m.put(k, v); }
  boolean contains(String k) { return m.containsKey(k); }
  double getDouble(String k) { Object o = m.get(k); return o instanceof Double d ? d : 0.0; }
  boolean getBoolean(String k) { Object o = m.get(k); return o instanceof Boolean b && b; }
  boolean hasUUID(String k) { return m.get(k) instanceof UUID; }
  UUID getUUID(String k) { return (UUID) m.get(k); }
 }
 static class Lvl { long getGameTime() { return 777L; } }
 static class VsPhysics { static boolean isLiveLevel(Lvl l) { return l != null; } }

 static class Be {
  double tireHp = WheelDamage.FULL, hubHp = WheelDamage.FULL;
  boolean wheelGone;
  UUID goneWheelId;
  final WheelRepair repair = new WheelRepair();
  Lvl level;
  int hits;
  void noteClientHit() { hits++; }
//WRITE
//READ
 }

 static void p(String k, boolean ok) { System.out.println("P " + k + " " + (ok ? 1 : 0)); }

 public static void main(String[] a) {
  UUID id = UUID.randomUUID();
  Be s = new Be();
  s.tireHp = 0.0; s.hubHp = 61.5; s.wheelGone = false; s.goneWheelId = id;
  s.repair.step(100, 8); s.repair.step(104, 8);
  CompoundTag disk = new CompoundTag(), sync = new CompoundTag();
  s.writeWheelDamage(disk, false); s.writeWheelDamage(sync, true);
  p("diskKeys", disk.m.keySet().equals(new LinkedHashSet<>(List.of("WheelTireHp", "WheelHubHp", "WheelGone", "WheelGoneId"))));
  p("syncKeys", sync.m.keySet().equals(new LinkedHashSet<>(List.of("WheelTireHp", "WheelHubHp", "WheelGone", "WheelRepairDone", "WheelRepairNeed"))));
  Be r = new Be(); r.readWheelDamage(disk, false);
  p("roundTripDisk", r.tireHp == 0.0 && r.hubHp == 61.5 && !r.wheelGone && id.equals(r.goneWheelId));
  Be c = new Be(); c.level = new Lvl(); c.readWheelDamage(sync, true);
  p("roundTripSync", c.tireHp == 0.0 && c.hubHp == 61.5 && !c.wheelGone && c.goneWheelId == null && Math.abs(c.repair.done() - 0.4) < 1e-12
    && c.repair.need() == 8 && c.repair.last() == 777L);
  Be old = new Be(); old.tireHp = 3; old.hubHp = 4; old.wheelGone = true; old.goneWheelId = id;
  old.readWheelDamage(new CompoundTag(), false);
  p("oldSaveFull", old.tireHp == WheelDamage.FULL && old.hubHp == WheelDamage.FULL && !old.wheelGone && old.goneWheelId == null);
  Be g = new Be(); g.tireHp = 0; g.hubHp = 0; g.wheelGone = true;
  CompoundTag gt = new CompoundTag(); g.writeWheelDamage(gt, false);
  Be g2 = new Be(); g2.readWheelDamage(gt, false);
  CompoundTag odd = new CompoundTag(); odd.putDouble("WheelTireHp", 50); odd.putDouble("WheelHubHp", 0); odd.putBoolean("WheelGone", false);
  Be g3 = new Be(); g3.readWheelDamage(odd, false);
  CompoundTag odd2 = new CompoundTag(); odd2.putDouble("WheelTireHp", 50); odd2.putDouble("WheelHubHp", 40); odd2.putBoolean("WheelGone", true);
  Be g4 = new Be(); g4.readWheelDamage(odd2, false);
  CompoundTag bad = new CompoundTag(); bad.putDouble("WheelTireHp", Double.NaN); bad.putDouble("WheelHubHp", 1e9);
  Be g5 = new Be(); g5.readWheelDamage(bad, false);
  p("goneConsistent", g2.wheelGone && g2.hubHp == 0 && g3.wheelGone && g4.wheelGone && g4.hubHp == 0 && g5.tireHp == 100 && g5.hubHp == 100 && !g5.wheelGone);
  System.out.println("DONE");
 }
}
'''


def unit_tests(root, javac, java, verbose):
    wheel = root / PKG / "vehicle/wheel"
    missing = [n for n in PURE if not (wheel / f"{n}.java").is_file()]
    if missing:
        check(False, f"单测：生产类缺 {missing}")
        return
    with tempfile.TemporaryDirectory(prefix="radar-wd1-") as d:
        h = Path(d) / "WheelDamageProbe.java"
        h.write_text(PURE_SOURCE, encoding="utf-8")
        out, err = run_java(javac, java, [*(wheel / f"{n}.java" for n in PURE), h], "com.yourname.radaraddon.vehicle.wheel.WheelDamageProbe", d,
                            root / "src/main/java")
        nested = sorted(c.name for c in (Path(d) / "com/yourname/radaraddon/vehicle/wheel").glob("*$*.class")
                        if c.name.split("$")[0] in ("WheelDamage", "WheelRepair"))
    if out is None or "DONE" not in out:
        check(False, "纯类单测编译 / 运行：" + (err or "")[-800:])
        return
    p = {}
    for line in out.splitlines():
        parts = line.split()
        if len(parts) == 3 and parts[0] in ("P", "M"):
            p[parts[1]] = float(parts[2])
    if verbose:
        print("  修理用时（每 4 tick 一包）：" + "  ".join(f"{k}={v:g}s" for k, v in p.items() if k.startswith("repairSeconds_")))
    check(p.get("bigOneGone") == 1 and p.get("heatOneGone") == 1 and p.get("bigHeatBothZero") == 1, "WheelDamage：大炮穿甲 / 破甲射流一发打飞（轮胎、轮毂都到 0）")
    check(p.get("autoFlat3") == 1 and p.get("autoGone6") == 1 and p.get("autoSplit") == 1, "WheelDamage：机炮穿甲 38 全打轮胎、轮毂吃 50% → 3 发爆胎、6 发打飞")
    check(p.get("fastFlat3") == 1 and p.get("fastGone5") == 1, "WheelDamage：高速穿甲（45）3 发爆胎、5 发打飞")
    check(p.get("otherRoundsHarmless") == 1, "WheelDamage：机枪 / 破片 / 认不出（round −1 / 其他）不伤")
    check(p.get("state") == 1 and p.get("flags") == 1 and p.get("clampHp") == 1,
          "WheelDamage：状态（轮毂 ≤ 0 → 打飞，否则轮胎 ≤ 0 → 爆胎，NaN 按 0）与标志（爆胎 32 / 打飞 4）、读档夹取")
    check(p.get("flatRadius") == 1 and p.get("goneStowed") == 1,
          "物理标志：爆胎 WheelSpec.radius = 0.75 r（没受损逐位 = kind.radius，13 + 2 种），打飞 = 不接地（同 TRACK_LOST）")
    check(p.get("need") == 1, "WheelRepair：需时 爆胎 8 s、打飞 16 s、6 m 内找到打飞的轮子 8 s")
    check(p.get("firstPacket02") == 1 and p.get("dtRule") == 1, "WheelRepair：首包 +0.2 s、之后 min(0.25, Δtick × 0.05)；开修声按 10 tick 间隔判")
    check(p.get("keep600") == 1 and p.get("needChangeResets") == 1, "WheelRepair：600 tick 不修清零（600 照接、601 清零）、需时变了清零")
    check(all(p.get(f"repairTime_{n}") == 1 for n in (8, 16)) and p.get("repairTime_8") == 1,
          f"WheelRepair：按住每 4 tick 一包修好 = 8 / 16 s（实测 {p.get('repairSeconds_8')} / {p.get('repairSeconds_16')} s，修好那包返回 true 并清零）")
    check(not nested, "WheelDamage / WheelRepair：编译后无嵌套类" + (f"：{nested}" if nested else ""))


def nbt_tests(root, javac, java):
    base = read(root, "vehicle/wheel/WheelBlockEntityBase.java")
    w = method(base, "private void writeWheelDamage(CompoundTag tag, boolean clientPacket)")
    r = method(base, "private void readWheelDamage(CompoundTag tag, boolean clientPacket)")
    if not w or not r:
        check(False, "存档单测：WheelBlockEntityBase 里没有 writeWheelDamage / readWheelDamage")
        return
    wheel = root / PKG / "vehicle/wheel"
    src = NBT_TEMPLATE.replace("//WRITE", w.replace("private void", "void")).replace("//READ", r.replace("private void", "void"))
    with tempfile.TemporaryDirectory(prefix="radar-wd1-nbt-") as d:
        h = Path(d) / "WheelNbtProbe.java"
        h.write_text(src, encoding="utf-8")
        out, err = run_java(javac, java, [*(wheel / f"{n}.java" for n in PURE), h], "com.yourname.radaraddon.vehicle.wheel.WheelNbtProbe", d,
                            root / "src/main/java")
    if out is None or "DONE" not in out:
        check(False, "存档单测编译 / 运行：" + (err or "")[-800:])
        return
    p = {l.split()[1]: l.split()[2] == "1" for l in out.splitlines() if l.startswith("P ")}
    check(p.get("diskKeys") and p.get("syncKeys"), "存档：存盘写 WheelTireHp / WheelHubHp / WheelGone / WheelGoneId（UUID 只存盘），同步包写前三个 + WheelRepairDone / WheelRepairNeed")
    check(p.get("roundTripDisk") and p.get("roundTripSync"), "存档：写 → 读一致（存盘 / 同步两条路；同步包把修理进度给进度条）")
    check(p.get("oldSaveFull"), "存档：旧档没键 = 满耐久、在车上、没有地上那只轮子")
    check(p.get("goneConsistent"), "存档：打飞与轮毂耐久对齐（WheelGone ⇔ 轮毂 0）、非有限 / 越界耐久夹回")


# ----------------------------------------------------------------------------------------------------------------- 3. 源码契约
WHEEL_NAMES = ("standard_wheel", "car_tire_small", "car_tire_medium", "car_tire_large", "landing_gear_nose", "landing_gear_main",
               "landing_gear_tail", "landing_gear_flat", "landing_gear_tandem", "landing_gear_pod", "landing_gear_nose_big",
               "landing_gear_main_big", "landing_gear_tail_big")


def contracts(root):
    W = "vehicle/wheel/"
    armor = read(root, W + "WheelArmor.java")
    bridge = read(root, W + "TrackArmorBridge.java")
    scope = read(root, W + "TrackShellScope.java")
    guard = read(root, W + "TrackExplosionGuard.java")
    hooks = read(root, "strike/CbcExplosionHooks.java")
    wds = read(root, "destruction/WeaponDestructionService.java")
    nap = read(root, "munitions/big_cannon/NavalApImpact.java")
    rcws = read(root, "rcws/RcwsShellFlight.java")
    camp = read(root, "campaign/CampaignCbcHits.java")
    pbd = read(root, "mixin/cbc/MixinPartialBlockDamageManager.java")
    base = read(root, W + "WheelBlockEntityBase.java")
    track = read(root, W + "TrackBlockEntity.java")
    mod = read(root, "RadarAddonMod.java")

    # --- WheelArmor：13 个注册名、保护条件（打飞那一 tick 仍保护）、FakeLevel 先判活
    names = re.findall(r'"([a-z_]+)"', method(armor, "private static final Set<String> NAMES") or armor.split("private WheelArmor()")[0])
    reg = set(re.findall(r'BLOCKS\.register\(\s*"([a-z_]+)"', mod))
    check(sorted(set(names) & set(WHEEL_NAMES)) == sorted(WHEEL_NAMES) and len(set(names)) == 13 and set(WHEEL_NAMES) <= reg
          and "track_light" not in names and "RadarAddonMod.MOD_ID.equals(id.getNamespace())" in armor,
          "WheelArmor.isWheelBlock：13 个车轮注册名（都在 RadarAddonMod 注册过；不含履带）")
    prot = method(armor, "public static boolean protects(")
    check("VS2ReflectionHelper.isLiveMinecraftLevel(level)" in prot and "level.isLoaded(pos)" in prot
          and prot.find("isLiveMinecraftLevel") < prot.find("getGameTime") and "instanceof WheelBlockEntityBase w && !w.kind().isTrack()" in prot
          and "(!w.wheelGone() || level.getGameTime() == w.goneAtTick())" in prot and "isWheelBlock(level.getBlockState(pos))" in prot,
          "WheelArmor.protects：真实世界先判活（FakeLevel）、已加载、车轮方块、非履带 BE，轮子还在或正是打飞那一 tick（同一发不拆支柱）")
    hit = method(armor, "public static boolean hit(")
    check("protects(level, pos)" in hit and "VsPhysics.pointToLocal(ship, p, false)" in hit and "p.distanceToSqr(c) > 4.0" in hit
          and "w.applyWheelHit(round, fast, p, vel);" in hit and "return true;" in hit,
          "WheelArmor.hit：只打受保护的格；命中点世界 → 船坞坐标换算同 TrackArmor.hit；扣车轮耐久")
    after = method(base, "private void afterDamage(")
    check("goneAtTick = level.getGameTime();" in after and "dropWheel(sl, shellVel);" in after and "wheelGone = true;" in after
          and after.find("goneAtTick =") < after.find("dropWheel(") and "damageChanged();" in after
          and "WheelDamageFx.hit(" in after,
          "applyWheelHit：扣耐久 → 变成打飞那一下记 goneAtTick、dropWheel → 存盘 + 同步 + 特效 + 叫醒船")
    awh = method(base, "public boolean applyWheelHit(")
    check("kind().isTrack() || wheelGone" in awh and "WheelDamage.harms(round)" in awh and "WheelDamage.hit(tireHp, hubHp, round, fast)" in awh
          and "VsPhysics.wakeById(ship)" in method(base, "private void damageChanged()"),
          "applyWheelHit：履带 / 已打飞 / 不伤的弹不动；打完叫醒船（物理换标志）")

    # --- 九处分流（履带分支原文在，车轮并列按 protects）
    cbc = method(bridge, "public static int cbc(")
    wb = method(bridge, "private static int wheel(")
    check("if (WheelArmor.isWheelBlock(projectile.level().getBlockState(pos))) return wheel(projectile, pos, at, big);" in cbc
          and "if (!TrackArmor.isTrack(projectile.level().getBlockState(pos))) return NOT_TRACK;" in cbc
          and "t.rowState() != TrackDamage.OK) return NOT_TRACK;" in cbc
          and "if (!WheelArmor.protects(projectile.level(), pos)) return NOT_TRACK;" in wb and "if (round < 0) return IMMUNE;" in wb
          and "WheelArmor.hit(projectile.level(), pos, at, round, !big && TrackArmor.fast(projectile), projectile.getDeltaMovement().scale(20.0));" in wb
          and "return AP_THROUGH;" in wb,
          "① TrackArmorBridge.cbc：车轮格按 protects 分流（不保护 = NOT_TRACK 照 CBC 原样、非穿甲 IMMUNE、穿甲 AP_THROUGH），履带分支原文在")
    blk = method(scope, "public static boolean blocks(")
    wbl = method(scope, "private static boolean wheelBlocks(")
    order = [wbl.find(x) for x in ("if (key == lastKey) return true;", "if (!WheelArmor.protects(level, pos)) return false;", "lastKey = key;",
                                   "WheelArmor.hit(level, pos, p.position(), round", "return true;\n\t}")]
    check("if (WheelArmor.isWheelBlock(cur)) return wheelBlocks(level, pos, next, p);" in blk
          and "if (!TrackArmor.isTrack(cur) || TrackArmor.isTrack(next)) return false;" in blk and "if (t.rowState() != TrackDamage.OK) {" in blk
          and all(i >= 0 for i in order) and order == sorted(order) and "if (WheelArmor.isWheelBlock(next)) return false;" in wbl,
          "② TrackShellScope.blocks：车轮分支顺序照履带（同发护格 → 不保护放行 → 打一次返回 true），履带分支原文在")
    flt = method(guard, "public static void filter(")
    check("blocks.removeIf(p -> TrackArmor.isTrack(level.getBlockState(p)));" in flt and "blocks.removeIf(p -> WheelArmor.protects(level, p));" in flt
          and "ExplosionEvent.Detonate" in guard and "filter(event.getLevel(), event.getAffectedBlocks());" in guard,
          "③ TrackExplosionGuard（Forge Detonate）：剔除受保护的车轮格（打飞后剩下的支柱照常拆），履带那行原文在")
    check("com.yourname.radaraddon.vehicle.wheel.TrackExplosionGuard.filter(level, explosion.getToBlow());" in hooks,
          "④ CbcExplosionHooks（不发 Detonate 的 CBC 爆炸）走同一个 filter（车轮一并剔除）")
    ti = wds.find("if(com.yourname.radaraddon.vehicle.wheel.TrackArmor.isTrack(cell.state)){")
    wi = wds.find("if(com.yourname.radaraddon.vehicle.wheel.WheelArmor.protects(level,pos)){")
    di = wds.find("CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos,added,cell.state,level,")
    check(0 <= ti < wi < di and "if(cell.bored)com.yourname.radaraddon.vehicle.wheel.WheelArmor.heat(level,pos,job.jetEntry(cell));" in wds
          and "if(cell.bored)com.yourname.radaraddon.vehicle.wheel.TrackArmor.heat(level,pos,job.jetEntry(cell));" in wds,
          "⑤ WeaponDestructionService.commit：受保护车轮格不拆（在 CBC damageBlock 之前分流），射流按破甲 applyWheelHit(HEAT)，履带分支原文在")
    ni = nap.find("if (!level.isClientSide && (com.yourname.radaraddon.vehicle.wheel.TrackArmor.isTrack(state)\n"
                  "\t\t\t\t|| com.yourname.radaraddon.vehicle.wheel.WheelArmor.hit(level, pos, hitLoc,\n"
                  "\t\t\t\t\t\tcom.yourname.radaraddon.vehicle.wheel.TrackDamage.BIG_AP, false, self.getDeltaMovement().add(accel).scale(20.0)))) {\n"
                  "\t\t\tcom.yourname.radaraddon.vehicle.wheel.TrackArmor.hit(level, pos, hitLoc,\n")
    check(0 <= ni < nap.find("KinematicOutcome.PENETRATE, false);") < nap.find("BlockArmorPropertiesHandler.getProperties(state)")
          and "public static boolean hit(" in armor and "if (level == null || level.isClientSide || !protects(level, pos)) return false;" in armor,
          "⑥ NavalApImpact：受保护车轮格巨口径穿甲打一发（WheelArmor.hit 只对受保护格返回 true，履带短路在前）、走同一个 PENETRATE 返回（CBC 护甲计算前）")
    check("} else if (com.yourname.radaraddon.vehicle.wheel.WheelArmor.protects(level, pos)) {" in rcws and "WheelArmor.hit(level, pos, at," in rcws
          and rcws.find("TrackArmor.isTrack(state)") < rcws.find("WheelArmor.protects(level, pos)") < rcws.find("chip(level, pos, state);"),
          "⑦ RcwsShellFlight：受保护车轮格按机炮穿甲扣车轮耐久、不 chip()")
    check("TrackArmor.isTrack(l.getBlockState(pos))||com.yourname.radaraddon.vehicle.wheel.WheelArmor.protects(l,pos))return false;" in camp,
          "⑧ CampaignCbcHits：战役车体上的受保护车轮格交给 WheelArmor（同履带）")
    pw = method4(pbd, "private static boolean radar$wheelProtected(")
    pi = method4(pbd, "private static boolean radar$isWheel(")
    ab = method4(pbd, "private static void absorb(")
    code = strip(pbd)
    check(all(f'"{n}".equals(p)' in pi for n in WHEEL_NAMES) and '"radaraddon".equals(id.getNamespace())' in pi
          and 'Class.forName("com.yourname.radaraddon.vehicle.wheel.TrackArmorBridge", true, cl)' in pw
          and '.getMethod("wheelProtected", Level.class, BlockPos.class);' in pw and "if (m == null) return true;" in pw
          and pw.count("catch (Throwable t) {") == 2 and pw.count(".warn(") == 2 and pw.count("return true;") == 2
          and "radar$isWheel(state) && radar$wheelProtected(level, pos)" in ab
          and ab.find("radar$isTrack(state)") < ab.find("radar$isWheel(state)")
          and "radar$isTrack(state)" in pbd and '"track_light".equals(id.getPath())' in pbd and '"track_heavy".equals(id.getPath())' in pbd
          and not re.search(r"\b(WheelArmor|WheelBlockEntityBase|TrackArmorBridge)\b", code),
          "⑨ MixinPartialBlockDamageManager：注册名命中后按类名反射 TrackArmorBridge.wheelProtected(Level, BlockPos)，反射失败按保护（记日志）；"
          "radar$isTrack 与两处 track_* 原文保留；不硬引本模组实现")
    wp = method(bridge, "public static boolean wheelProtected(")
    check("public static boolean wheelProtected(Level level, BlockPos pos)" in bridge and "return WheelArmor.protects(level, pos);" in wp,
          "桥：wheelProtected 签名只用原版类型")
    mixdir = root / PKG / "mixin"
    hard = [p.name for p in mixdir.rglob("*.java")
            if re.search(r"\b(WheelArmor|WheelDamage|WheelRepair|WheelDamageFx|WheelDebugCommands|WheelHitFx)\b", strip(p.read_text(encoding="utf-8")))]
    check(not hard, "外部 Mixin 不硬引 WD-1 新类" + (f"：{hard}" if hard else ""))

    # --- 存档键：只在非履带写；履带格 NBT 不变
    wr = method(base, "protected void write(CompoundTag tag, boolean clientPacket)")
    rd = method(base, "protected void read(CompoundTag tag, boolean clientPacket)")
    wkeys = re.findall(r'tag\.put\w+\("(\w+)"', wr)
    check("if (!kind().isTrack()) writeWheelDamage(tag, clientPacket);" in wr and "if (!kind().isTrack()) readWheelDamage(tag, clientPacket);" in rd
          and not [k for k in wkeys if k.startswith("Wheel") and k != "WheelAccel"]
          and wkeys == ["WheelAccel", "StrutExt", "StrutExtTenths", "StrutExtNow", "GearPos", "GearDoor", "WantDown", "VisComp", "VisSteer",
                        "VisRoll", "VisContact", "CatBar", "CatState", "CatSpeed", "CatDeck"],
          "存档：WD-1 新键只经 writeWheelDamage / readWheelDamage、只在非履带；基类 write 原有 15 个键一个不少、次序不变（履带格 NBT / 包逐字节不变）")
    twr = method(track, "protected void write(CompoundTag tag, boolean clientPacket)")
    check(not [k for k in re.findall(r'tag\.put\w+\("(\w+)"', twr) if k.startswith("Wheel")] and "WheelDamage" not in track and "readWheelDamage" not in track,
          "存档：TrackBlockEntity 不写 / 读任何 WD-1 键")

    # --- 物理：基类 trackFlags 按损伤、履带覆盖不动；画面转速按瘪半径
    tf = method(base, "protected int trackFlags()")
    check("return WheelDamage.flags(wheelState());" in tf and "| goneLost(l) | bogieRole();" in method(track, "protected int trackFlags()")
          and "spinRate = visRoll / (wheelState() == WheelDamage.FLAT ? kind.radius * WheelTuning.FLAT_RADIUS : kind.radius);" in base
          and "if (kind().isTrack()) return WheelDamage.OK;" in method(base, "public int wheelState()"),
          "物理：基类 trackFlags = WheelDamage.flags(state)（履带覆盖原样）；画面转速爆胎按瘪半径除")
    spec = read(root, W + "WheelSpec.java")
    solver = read(root, W + "WheelVehicleSolver.java")
    check("(cmd.track() & WheelCommand.WHEEL_FLAT) != 0 ? kind.radius * WheelTuning.FLAT_RADIUS : kind.radius" in spec
          and "double gripLon = flat ? grip * WheelTuning.FLAT_LON : grip;" in solver
          and "double gripLat = flat ? grip * latGrip * WheelTuning.FLAT_LAT : grip * latGrip;" in solver
          and "double cap = brake * gripLon;" in solver
          and "if (flat && vl != 0) lon += -Math.signum(vl) * Math.min(WheelTuning.ROLLING_FLAT * load, meLon * Math.abs(vl) * ko);" in solver
          and "double mag = flat ? (gripLat == gripLon || !(gripLon > 0) ? Math.hypot(lon, lat) : gripLon * Math.hypot(lon / gripLon, lat / gripLat))" in solver
          and ": latGrip == 1.0 || !(grip > 0) ? Math.hypot(lon, lat) : grip * Math.hypot(lon / grip, lat / gripLat);" in solver
          and "if (mag > gripLon && mag > 0) {" in solver and "public static final int WHEEL_FLAT = 32;" in read(root, W + "WheelCommand.java")
          and "FLAT_RADIUS = 0.75, FLAT_LAT = 0.5, FLAT_LON = 0.7, ROLLING_FLAT = 0.08;" in read(root, W + "WheelTuning.java")
          and not re.search(r"^import ", spec, re.M),
          "物理：WheelSpec.radius 爆胎 × FLAT_RADIUS；求解器 gripLon / gripLat、刹车上限、椭圆快路径爆胎按 gripLat == gripLon（没爆胎原式原文，"
          "test_track_sim 的 latGrip 契约照过）、拖拽叠在三个分支之外；常量在 WheelTuning / WheelCommand")

    # --- 修理：协议 6、包 / 客户端 / 扳手认车轮，履带 5 个提示键由覆盖原文给
    net = read(root, "network/TrackNetwork.java")
    rp = read(root, "network/TrackRepairPacket.java")
    rc = read(root, "client/TrackRepairClient.java")
    ev = read(root, W + "TrackWrenchEvents.java")
    check('PROTOCOL = "6"' in net and "协议 6（WD-1" in net and net.count("registerMessage(") == 2, "协议：履带通道 radaraddon:track 协议 6（id 2 语义扩到车轮），注释记一行，包数不变")
    check("instanceof WheelBlockEntityBase t)) return;" in rp and "TrackBlockEntity.REPAIR_REACH" in rp and "t.repairTick(p)" in rp
          and '"radaraddon.track.repair.seated"' in rp and '"radaraddon.wheel.repair.seated"' in rp,
          "修理包：服务端接受 WheelBlockEntityBase（变量名 t、REPAIR_REACH 字面保留），坐着的提示按履带 / 车轮分")
    check("instanceof WheelBlockEntityBase t && t.damaged() ? p : null;" in rc and "String key = t.repairHudKey(need);" in rc
          and "TrackBlockEntity" not in strip(rc),
          "修理客户端：目标认 damaged()（履带 / 车轮同一个虚方法），提示键改调 repairHudKey(need)")
    ov = method(track, "public String repairHudKey(double need)")
    check('"radaraddon.track.repair.hud_splice"' in ov and '"radaraddon.track.repair.hud_relay"' in ov and '"radaraddon.track.repair.hud_wheel_new"' in ov
          and '"radaraddon.track.repair.hud_wheel"' in ov and '"radaraddon.track.repair.hud"' in ov and "beltOff() ? (need > TrackBlockEntity.REPAIR_SECONDS" in ov
          and "@Override" in track[track.find("public String repairHudKey(double need)") - 40:track.find("public String repairHudKey(double need)")],
          "履带格覆盖 repairHudKey：原来 5 个键原文")
    bk = method(base, "public String repairHudKey(double need)")
    check('"radaraddon.wheel.repair.hud"' in bk and '"radaraddon.wheel.repair.hud_new"' in bk and '"radaraddon.wheel.repair.hud_refit"' in bk,
          "车轮提示键：修理车轮 / 装回轮子 / 现场换新轮子")
    rt = method(base, "public String repairTick(ServerPlayer player)")
    check('"radaraddon.wheel.repair.fine"' in rt and '"radaraddon.wheel.repair.moving"' in rt and '"radaraddon.wheel.repair.far"' in rt
          and '"radaraddon.wheel.repair.done"' in rt and '"radaraddon.wheel.repair.wheel"' in rt and "repair.step(now, need)" in rt
          and "WheelRepair.need(wheelState(), wheel != null)" in rt and "wheel.position().distanceTo(here) > WheelRepair.RANGE" in rt
          and "TrackBlockEntity.REPAIR_MAX_SPEED" in rt and "if (wheel != null) wheel.discard();" in rt,
          "repairTick（车轮）：返回 fine / moving / far / done / wheel 键，进度只经 WheelRepair；6 m 内的打飞轮子修好时收回")
    sigs = ("public String repairTick(ServerPlayer player)", "public boolean damaged()", "public double repairDone()", "public double repairNeed()",
            "public String repairHudKey(double need)")
    lines = {sig: [l for l in base.split("\n") if sig in l] for sig in sigs}
    check(all(len(v) == 1 and "final" not in v[0] and "static" not in v[0] for v in lines.values()) and all(sig in track for sig in sigs),
          "基类声明非 final 的 repairTick / damaged / repairDone / repairNeed / repairHudKey，TrackBlockEntity 同签名方法即覆盖")
    check("instanceof WheelBlockEntityBase t) || !t.damaged()) return;" in method(ev, "public static void onRightClick("),
          "扳手右键：受损车轮格同样取消原有转向 / 拆走")
    dbg = read(root, W + "WheelDebugCommands.java")
    run = method(dbg, "private static int run(")
    near = method(dbg, "private static WheelBlockEntityBase nearest(")
    check('Commands.literal("wheelbreak")' in dbg and 'Commands.literal("打坏车轮")' in dbg and dbg.count(".requires(s -> s.hasPermission(2))") == 2
          and '{"tire", "hub", "repair"}' in dbg and "w.repairWheelNow();" in run and "w.breakWheelNow(hub)" in run
          and "getChunkNow(" in near and "w.kind().isTrack()" in near and "RANGE = 24.0" in dbg and "VsPhysics.pointToLocal(ship, world, false)" in near,
          "/wheelbreak [tire|hub|repair] + /打坏车轮（OP 2；最近 24 格非履带车轮，只读已加载区块已有 BE、按船坞坐标比）")
    bwn = method(base, "public boolean breakWheelNow(boolean hub)")
    rwn = method(base, "public void repairWheelNow()")
    check("tireHp = 0.0;" in bwn and "if (hub) hubHp = 0.0;" in bwn and "afterDamage(sl, before, null, null, false, false);" in bwn
          and "restoreWheel();" in rwn and "wheel.discard()" in rwn, "/wheelbreak tire = 爆胎、hub = 打飞（同中弹那条路）、repair = 立即修好（地上那只消失）")

    # --- 语言键（新代码里用到的 radaraddon.wheel.* 两种语言齐全）
    lang = {n: json.loads((root / f"src/main/resources/assets/radaraddon/lang/{n}.json").read_text(encoding="utf-8")) for n in ("zh_cn", "en_us")}
    used = set()
    for rel in (W + "WheelBlockEntityBase.java", W + "WheelDebugCommands.java", "network/TrackRepairPacket.java", W + "TrackBlockEntity.java"):
        used |= set(re.findall(r'"(radaraddon\.wheel\.(?:repair|goggle\.(?:gone|damage)|cmd)[a-z0-9_.]*)"', read(root, rel)))
    used |= {f"radaraddon.wheel.cmd.part.{p}" for p in ("tire", "hub", "repair")}
    used.discard("radaraddon.wheel.cmd.part.")
    miss = [f"{n}:{k}" for n, d in lang.items() for k in sorted(used) if k not in d]
    check(len(used) >= 18 and not miss, f"语言键 zh_cn / en_us 齐全（护目镜 2、修理提示 6、HUD 3、指令 7：共 {len(used)} 项）" + (f"：缺 {miss[:6]}" if miss else ""))

    # --- 新类顶层、无吞异常、静态状态
    new_files = [W + n + ".java" for n in ("WheelDamage", "WheelRepair", "WheelArmor", "WheelDamageFx", "WheelDebugCommands")]
    bad = []
    for rel in new_files:
        t = read(root, rel)
        body = strip(t)
        top = len(re.findall(r"^(?:public\s+)?(?:final\s+)?(?:abstract\s+)?(?:class|record|interface|enum)\s", body, re.M))
        nested = len(re.findall(r"\b(?:class|record|interface|enum)\s+\w+", body)) - top
        anon = re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body)
        if not t or top != 1 or nested or anon or re.search(r"switch\s*\(", body):
            bad.append(Path(rel).name)
    check(not bad, "新类（WheelDamage / WheelRepair / WheelArmor / WheelDamageFx / WheelDebugCommands）都是顶层类、无嵌套 / 匿名类、无 switch" + (f"：{bad}" if bad else ""))
    swallow = []
    for rel in new_files + [W + "WheelBlockEntityBase.java", W + "TrackArmorBridge.java", W + "TrackShellScope.java", "mixin/cbc/MixinPartialBlockDamageManager.java"]:
        t = read(root, rel)
        if rel.endswith("MixinPartialBlockDamageManager.java"):
            t = method4(t, "private static boolean radar$wheelProtected(") + method4(t, "private static boolean radar$isWheel(")
        if re.search(r"catch\s*\([^)]*\)\s*\{\s*\}", t):
            swallow.append(Path(rel).name)
    check(not swallow, "WD-1 新代码无空 catch（MPBD 反射失败记日志后按保护）" + (f"：{swallow}" if swallow else ""))
    statics = []
    for rel in new_files:
        for m in re.finditer(r"private static (?!final)[\w<>\[\], ]+ \w+\s*[;=]", strip(read(root, rel))):
            statics.append(f"{Path(rel).name}:{m.group(0)}")
    check(not statics, "A 新类没有可变静态状态（只有常量），无需停服清理" + (f"：{statics}" if statics else ""))
    rwd = method(base, "private void readWheelDamage(")
    check("VsPhysics.isLiveLevel(level) ? level.getGameTime() : 0L" in rwd, "读档：客户端进度时间戳先判活（FakeLevel / 蓝图世界没有 levelData）")


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--src", help="检查另一个仓库根（例：基线树，演示旧代码上红）")
    args = ap.parse_args()
    root = Path(args.src).resolve() if args.src else Path(__file__).resolve().parents[2]
    javac, java = find_java(args.jdk or os.environ.get("JAVA_HOME"))
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    print("== 1. 纯类单测（WheelDamage / WheelRepair / 爆胎半径）")
    unit_tests(root, javac, java, args.verbose)
    print("== 2. 存档单测（真实 writeWheelDamage / readWheelDamage）")
    nbt_tests(root, javac, java)
    print("== 3. 源码契约")
    contracts(root)
    fails = [label for ok, label in results if not ok]
    if fails:
        print(f"FAILED {len(fails)} / {len(results)}")
        sys.exit(1)
    print(f"ALL PASSED ({len(results)} checks)")


if __name__ == "__main__":
    main()
