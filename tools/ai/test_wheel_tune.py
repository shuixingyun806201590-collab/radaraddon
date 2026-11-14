"""TU-1 车轮调校（抓地 / 刹车力 / 硬度 / 汽车胎高度）离线测试（无 Minecraft / 无 VS）。

- WheelTune 映射：默认档位正好 1.0 / 1.0 / 1.0 / 0（乘上去逐位同）、各档位值、夹档、换行；
- 物理（借 test_car_tire_sim 的 6 自由度台架，`WheelSpec.withTune` 给四只胎同一份调校）：
  硬度 ×2 静下沉 = 默认一半；抓地 25% / 50% 时直线最大加速度、满舵侧向加速度按比例（100% 时起步卡在驱动档、满舵卡在转角，不全是抓地）；刹车力 0% 满红石不减速、50% 制动距离约 2 倍；
  汽车胎高度满档静下沉 ≈ 0.1 × 默认；默认调校与不带调校逐位同；
- 接线 / 存档 / 文案源码契约（数值框是机械动力的类，离线跑不了，只能核源码）。
旧代码（没有 WheelTune / withTune）上台架编不过 = 门红。

Run: python tools/ai/test_wheel_tune.py [--jdk <JDK>] [--src <repo root>] [--verbose]
"""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_car_tire_sim as cts  # noqa: E402

PURE = cts.PURE if "WheelTune" in cts.PURE else cts.PURE + ["WheelTune"]

PROBE = r'''
package com.yourname.radaraddon.vehicle.wheel;

public class TuneProbe {
 static final double BY = 64.0;
 static void out(String s, String k, double v) { System.out.println("M " + s + " " + k + " " + v); }

 static CarTireSimProbe car(WheelKind kind, WheelTune t) {
  CarTireSimProbe p = new CarTireSimProbe(kind, 1200, 3, 3, CarTireSimProbe.flat(), kind.travel * kind.sag);
  p.tune = t;
  p.refresh();
  return p;
 }

 /** 静置 3 s 后车身质心世界 y（下移按生产的 dropPx / 16 走 extension；出生高度跟着抬）。 */
 static double rideY(WheelKind kind, WheelTune t) {
  CarTireSimProbe p = new CarTireSimProbe(kind, 1200, 3, 3, CarTireSimProbe.flat(), kind.travel * kind.sag + t.dropPx(kind) / 16.0);
  p.tune = t;
  p.refresh();
  p.run(3.0);
  return p.pos.y;
 }

 static double sag(WheelKind kind, WheelTune t) {
  CarTireSimProbe p = car(kind, t);
  p.run(3.0);
  double s = 0;
  for (int k = 0; k < 4; k++) s += p.last.compression()[k] / 4;
  return s;
 }

 /** 直线起步：前 1.5 s 水平加速度大小的最大值（m/s²，每步速度差）。 */
 static double accel(WheelKind kind, WheelTune t) {
  CarTireSimProbe p = car(kind, t);
  p.run(2.0);
  p.rpm = 256; p.accel = 6.0;
  double best = 0;
  WheelVec v0 = p.vel;
  int n = (int) Math.round(1.5 / CarTireSimProbe.DT);
  for (int i = 0; i < n; i++) {
   p.tick();
   WheelVec dv = p.vel.sub(v0);
   best = Math.max(best, Math.hypot(dv.x, dv.z) / CarTireSimProbe.DT);
   v0 = p.vel;
  }
  return best;
 }

 /** 15 m/s 满舵：后 1 s 平均侧向加速度（m/s²，水平加速度里垂直于速度的那一份）。 */
 static double lateral(WheelKind kind, WheelTune t) {
  CarTireSimProbe p = car(kind, t);
  p.run(2.0); p.vel = new WheelVec(0, 0, -15); p.steerIn = 1; p.run(1.0);
  double sum = 0; int n = (int) Math.round(1.0 / CarTireSimProbe.DT);
  WheelVec v0 = p.vel;
  for (int i = 0; i < n; i++) {
   p.tick();
   WheelVec v = p.vel;
   double ax = (v.x - v0.x) / CarTireSimProbe.DT, az = (v.z - v0.z) / CarTireSimProbe.DT, vh = Math.hypot(v.x, v.z);
   if (vh > 1e-6) sum += Math.abs(ax * (-v.z / vh) + az * (v.x / vh));
   v0 = v;
  }
  return sum / n;
 }

 /** 10 m/s 满红石刹车：停下来的距离（m）；3 s 没停 = 3 s 走的距离，另报末速。 */
 static double[] brake(WheelKind kind, WheelTune t) {
  CarTireSimProbe p = car(kind, t);
  p.run(2.0); p.vel = new WheelVec(0, 0, -10); p.brake = 1.0;
  WheelVec start = p.pos;
  int n = (int) Math.round(3.0 / CarTireSimProbe.DT);
  for (int i = 0; i < n && p.speed() > 0.05; i++) p.tick();
  WheelVec d = p.pos.sub(start);
  return new double[]{Math.hypot(d.x, d.z), p.speed()};
 }

 /** 默认调校 = 不带调校（老构造）逐位同：同一场景 5 s，比位置 / 速度的位。 */
 static boolean identical(WheelKind kind) {
  CarTireSimProbe a = car(kind, WheelTune.DEFAULT), b = new CarTireSimProbe(kind, 1200, 3, 3, CarTireSimProbe.flat(), kind.travel * kind.sag);
  b.tune = null;
  b.refresh();
  for (CarTireSimProbe p : new CarTireSimProbe[]{a, b}) { p.run(1.0); p.rpm = 128; p.accel = 4.0; p.steerIn = 0.5; p.run(2.0); p.rpm = 0; p.brake = 1.0; p.run(2.0); }
  return Double.doubleToRawLongBits(a.pos.x) == Double.doubleToRawLongBits(b.pos.x) && Double.doubleToRawLongBits(a.pos.y) == Double.doubleToRawLongBits(b.pos.y)
   && Double.doubleToRawLongBits(a.pos.z) == Double.doubleToRawLongBits(b.pos.z) && Double.doubleToRawLongBits(a.vel.x) == Double.doubleToRawLongBits(b.vel.x)
   && Double.doubleToRawLongBits(a.omega.y) == Double.doubleToRawLongBits(b.omega.y);
 }

 public static void main(String[] args) {
  WheelTune d = WheelTune.DEFAULT;
  out("map", "defGrip", d.grip()); out("map", "defBrake", d.brake()); out("map", "defStiff", d.stiff()); out("map", "defHeight", d.height());
  out("map", "grip0", d.with(WheelTune.GRIP, 0).grip()); out("map", "grip50", d.with(WheelTune.GRIP, 50).grip());
  out("map", "brake25", d.with(WheelTune.BRAKE, 25).brake()); out("map", "stiff0", d.with(WheelTune.STIFF, 0).stiff());
  out("map", "stiff50", d.with(WheelTune.STIFF, 50).stiff()); out("map", "clampHi", d.with(WheelTune.HEIGHT, 99).height());
  out("map", "clampLo", d.with(WheelTune.GRIP, -5).step(WheelTune.GRIP)); out("map", "badRow", d.with(7, 3).equals(d) ? 1 : 0);
  out("map", "isDefault", d.isDefault() && !d.with(WheelTune.STIFF, 11).isDefault() ? 1 : 0);
  out("map", "dropTrack", d.with(WheelTune.HEIGHT, 50).dropPx(WheelKind.TRACK_HEAVY));
  out("map", "dropTire", d.with(WheelTune.HEIGHT, 50).dropPx(WheelKind.TIRE_MEDIUM));
  // 履带刹车力单调（审查 10-31：滑刹按乘后的量判，98% 反比 100% 刹得快）：重型履带借汽车胎台架，10 m/s 满红石
  double prev = 0; boolean mono = true;
  for (int b : new int[]{50, 49, 45, 43, 25}) {
   double dist = brake(WheelKind.TRACK_HEAVY, d.with(WheelTune.BRAKE, b))[0];
   out("track", "brakeDist" + b, dist);
   if (dist < prev - 1e-9) mono = false;
   prev = dist;
  }
  out("track", "brakeMonotonic", mono ? 1 : 0);
  for (WheelKind kind : new WheelKind[]{WheelKind.TIRE_SMALL, WheelKind.TIRE_MEDIUM, WheelKind.TIRE_LARGE}) {
   String s = kind.name().toLowerCase();
   double s0 = sag(kind, d), s2 = sag(kind, d.with(WheelTune.STIFF, 20));
   out(s, "sagDefault", s0); out(s, "sagStiff2Ratio", s2 / s0);
   double y0 = rideY(kind, d), y50 = rideY(kind, d.with(WheelTune.HEIGHT, 50));
   out(s, "dropRaise50", y50 - y0); out(s, "dropRaiseErr", Math.abs(y50 - y0 - 50.0 / 16.0));
   double a25 = accel(kind, d.with(WheelTune.GRIP, 5)), a50 = accel(kind, d.with(WheelTune.GRIP, 10));
   out(s, "accelGrip25", a25); out(s, "accelGrip50", a50); out(s, "accelRatio", a25 / a50);
   double l25 = lateral(kind, d.with(WheelTune.GRIP, 5)), l50 = lateral(kind, d.with(WheelTune.GRIP, 10)), l100 = lateral(kind, d);
   out(s, "latGrip25", l25); out(s, "latGrip50", l50); out(s, "latGrip100", l100); out(s, "latRatio", l25 / l50);
   double[] b100 = brake(kind, d), b50 = brake(kind, d.with(WheelTune.BRAKE, 25)), b0 = brake(kind, d.with(WheelTune.BRAKE, 0));
   out(s, "brakeDist100", b100[0]); out(s, "brakeDist50", b50[0]); out(s, "brakeRatio50", b50[0] / b100[0]); out(s, "brake0EndSpeed", b0[1]);
   out(s, "identical", identical(kind) ? 1 : 0);
  }
  System.out.println("DONE");
 }
}
'''

GATES = [
    ("map", "defGrip", "eq", 1.0, "默认抓地正好 1.0"),
    ("map", "defBrake", "eq", 1.0, "默认刹车力正好 1.0"),
    ("map", "defStiff", "eq", 1.0, "默认硬度正好 1.0"),
    ("map", "defHeight", "eq", 0.0, "默认高度 0"),
    ("map", "grip0", "eq", 0.05, "抓地 0 档 = 下限 5%"),
    ("map", "grip50", "eq", 2.5, "抓地满档 250%"),
    ("map", "brake25", "eq", 0.5, "刹车力 25 档 = 50%"),
    ("map", "stiff0", "eq", 0.2, "硬度 0 档 = 下限 ×0.2"),
    ("map", "stiff50", "eq", 5.0, "硬度满档 ×5"),
    ("map", "clampHi", "eq", 50.0, "档位夹到 0..50（上）"),
    ("map", "clampLo", "eq", 0.0, "档位夹到 0..50（下）"),
    ("map", "badRow", "eq", 1.0, "认不出的行原样返回"),
    ("map", "isDefault", "eq", 1.0, "isDefault 只认四项都是默认"),
    ("map", "dropTrack", "eq", 0.0, "履带没有数值框下移（负重轮上下移走扳手，TU-1 A′）"),
    ("map", "dropTire", "eq", 50.0, "汽车胎高度满档 = 下移 50 px"),
    ("track", "brakeMonotonic", "eq", 1.0, "履带刹车力 100 / 98 / 90 / 86 / 50%：制动距离单调不减（滑刹按红石满不满判）"),
]
for k in ("tire_small", "tire_medium", "tire_large"):
    GATES += [
        (k, "sagStiff2Ratio", "range", (0.48, 0.52), "硬度 ×2：静下沉 = 默认的一半 ± 2%"),
        (k, "dropRaiseErr", "<=", 0.01, "汽车胎下移 50 px：车身比 0 高 50/16 m ± 1 cm"),
        (k, "accelRatio", "range", (0.4, 0.6), "抓地 25% / 50%：直线最大加速度约一半（都卡在抓地上）"),
        (k, "latRatio", "range", (0.4, 0.6), "抓地 25% / 50%：满舵侧向加速度约一半（都卡在抓地上）"),
        (k, "brakeRatio50", "range", (1.6, 2.4), "刹车力 50%：制动距离约 2 倍"),
        (k, "brake0EndSpeed", ">=", 8.0, "刹车力 0%：满红石 3 s 后仍 ≥ 8 m/s（只剩滚阻）"),
        (k, "identical", "eq", 1.0, "默认调校与不带调校（老构造）逐位同"),
    ]


def check(metrics):
    rows, fails = [], []
    for scen, key, op, lim, label in GATES:
        v = metrics.get(scen, {}).get(key)
        if v is None:
            ok = False
        elif op == "eq":
            ok = v == lim
        elif op == ">=":
            ok = v >= lim
        elif op == "<=":
            ok = v <= lim
        else:
            ok = lim[0] <= v <= lim[1]
        rows.append((ok, scen, key, "missing" if v is None else f"{v:.6g}", label))
        if not ok:
            fails.append(f"{scen} {key}={v} ({label})")
    return rows, fails


def static_checks(repo):
    w = repo / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
    rd = lambda n: (w / n).read_text(encoding="utf-8")
    beh, base, track, tire, spec, solver = (rd("WheelTuneBehaviour.java"), rd("WheelBlockEntityBase.java"), rd("TrackBlockEntity.java"),
                                            rd("CarTireBlockEntity.java"), rd("WheelSpec.java"), rd("WheelVehicleSolver.java"))
    tune = rd("WheelTune.java")
    out = []
    out.append(("public class WheelTuneBehaviour extends ScrollValueBehaviour" in beh and "TYPE" not in re.sub(r"\{@link [^}]*\}", "", beh.split("public class", 1)[1]),
                "数值框继承机械动力 ScrollValueBehaviour、保留它的 TYPE（机械动力自己画框 / 开面板 / 发包；一个方块实体只放一个）"))
    wr = beh[beh.find("public void write(CompoundTag nbt"):beh.find("public void read(CompoundTag nbt")]
    out.append(('"ScrollValue"' not in beh and "super.write" not in wr and all(f'"{k}"' in beh for k in ("TuneGrip", "TuneBrake", "TuneStiff", "TuneHeight"))
                and "if (tune.step(r) != WheelTune.defaultStep(r)) nbt.putInt(KEYS[r], tune.step(r));" in wr
                and "nbt.contains(KEYS[r]) ? nbt.getInt(KEYS[r]) : WheelTune.defaultStep(r)" in beh,
                "存档：只写 TuneGrip / TuneBrake / TuneStiff / TuneHeight（不是默认才写），不写 ScrollValue；没有键 = 默认"))
    out.append(("new ValueSettingsBoard(label, WheelTune.STEPS, WheelTune.MILESTONE, rows" in beh and "w.onTuneChanged(row, next)" in beh
                and "return new ValueSettings(lastRow, tune.step(lastRow));" in beh and "if (row < 0 || row >= rows()) return;" in beh
                and "return kind().isTrack() ? WheelTune.HEIGHT : WheelTune.ROWS;" in beh,
                "面板 0..50 档：汽车胎 4 行、履带 3 行（没有高度：负重轮上下移走扳手，量程不封顶）；改哪行交方块实体落地、当前值 = 上次改的那行"))
    out.append(("behaviours.add(new WheelTuneBehaviour(this, slot));" in base and "ValueBoxTransform tuneSlot()" in base
                and "deckId, physicsTune()));" in base and "protected WheelTune physicsTune() {\n\t\treturn tune();" in base
                and "return t == null ? WheelTune.DEFAULT : t.tune();" in base,
                "基类：tuneSlot 非 null 才挂数值框；每 tick 的 WheelSpec 带 physicsTune()（默认 = tune()，IB-1 大号交错按层数另乘阻尼）；不能调的种类 = 默认"))
    out.append(("protected ValueBoxTransform tuneSlot()" in track and "TrackAdjust.row(level, worldPosition)" in track
                and "t.applyTune(t.tune().with(row, step))" in track and "if (src != null && !src.tune().equals(tune())) applyTune(src.tune());" in track
                and "protected ValueBoxTransform tuneSlot()" in tire,
                "履带格 / 汽车胎挂数值框；履带改一格 = 整排只改那一行（别的行各格不动），新补的格照邻格抄调校"))
    out.append(("requiresWrench();" in beh and "public void newSettingHovered(ValueSettings settings)" in beh,
                "数值框只拿扳手时出 / 响应（顶面放车体方块不被拦）；客户端记面板停在哪行"))
    rend = (repo / "src/main/java/com/yourname/radaraddon/client/CarTireRenderer.java").read_text(encoding="utf-8")
    out.append(("return super.extensionNow() + dropPx() / 16.0;" in tire and "return tune().dropPx(kind);" in tire
                and 'posY(model, "carrier", p.carrierPosY - p.dropPx);' in rend and "be.rightSide(), be.dropPx());" in rend,
                "汽车胎下移：物理 extension = 下移 px / 16，画面托架 + 弹簧 + 轮子同一个下移"))
    others = [n for n in ("StandardWheelBlockEntity.java", "LandingGearBlockEntity.java") if "tuneSlot" in rd(n)]
    out.append((not others, "起落架 / 标准车轮不挂数值框（卡：明确不做）" + (f"：{others}" if others else "")))
    out.append(("WheelTune tune) {" in spec and "if (tune == null) tune = WheelTune.DEFAULT;" in spec
                and "return new WheelSpec(key, anchorShip, forwardShip, kind, ground, next, refreshNanos, deckId, tune);" in spec,
                "WheelSpec 加 tune（null = 默认，换控制量时保留）"))
    for frag, label in (("WheelTuning.springRate(w, k.sag * s.travel()) * s.tune().stiff()", "刚度 × 硬度"),
                        ("WheelTuning.springRate(w, kind.sag * specs[i].travel()) * specs[i].tune().stiff()", "平衡肘刚度 × 硬度"),
                        ("WheelTuning.MU * load * s.tune().grip()", "抓地上限 × 抓地"),
                        ("WheelTuning.MU * spring[i] * err * s.tune().grip()", "履带牵引 × 抓地"),
                        ("cmd.brake() * s.tune().brake()", "刹车量 × 刹车力"),
                        ("cmd.brake() * specs[i].tune().brake() >= WheelTuning.HOLD_BRAKE", "驻车判断用乘后的刹车量"),
                        ("kk * x[i] + c * v, xz = pair", "弹簧原式（没有预载：汽车胎高度改走下移 extension）"),
                        ("s.kind().isTrack() && cmd.brake() >= 1.0 && Math.abs(vl) > WheelTuning.TRACK_SLIDE_SPEED", "履带滑刹按红石满不满判（刹车力单调）")):
        out.append((frag in solver, f"求解器：{label}"))
    out.append(("simibubi" not in tune and "net.minecraft" not in tune, "WheelTune 纯 Java（无 MC / 机械动力依赖）"))
    lang = {}
    for f in ("zh_cn.json", "en_us.json"):
        lang[f] = json.loads((repo / "src/main/resources/assets/radaraddon/lang" / f).read_text(encoding="utf-8"))
    keys = ["radaraddon.tune." + k for k in ("title", "summary", "summary_track", "grip", "brake", "stiff", "height")]
    out.append((all(k in lang[f] for k in keys for f in lang) and all(lang[f]["radaraddon.tune.summary"].count("%s") == 4 and lang[f]["radaraddon.tune.summary_track"].count("%s") == 3 for f in lang),
                "中英文案：标题、摘要（4 个值）、4 行"))
    nested = [n for n in ("WheelTune.java", "WheelTuneBehaviour.java") if re.search(r"\n\s+(?:static\s+|private\s+|public\s+|protected\s+)*(?:class|record|interface|enum)\s", rd(n))]
    out.append((not nested and "catch" not in beh and "catch" not in tune, "新类顶层、无嵌套类型、无 catch" + (f"：{nested}" if nested else "")))
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk")
    parser.add_argument("--src", help="被测仓库根（默认本文件所在仓库）")
    parser.add_argument("--verbose", action="store_true")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    java = str(Path(javac).with_name("java" + suffix))
    repo = Path(args.src).resolve() if args.src else Path(__file__).resolve().parents[2]
    root = repo / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
    harness_src = cts.SOURCE
    # 台架补一份调校：每只胎同一份（null = 老构造，不带调校）
    a = "   specs[i] = new WheelSpec(i, anchors[i], new WheelVec(0, 0, -1), kind, g, cmd(i), nanos());"
    assert harness_src.count(a) == 1
    harness_src = harness_src.replace(a, a[:-1] + (";\n   if (tune != null) specs[i] = specs[i].withTune(tune);"))
    harness_src = harness_src.replace(" WheelStepResult last;", " WheelStepResult last;\n WheelTune tune = null;", 1)
    # 下移 = 生产同式：extension = dropPx / 16（CarTireBlockEntity.extensionNow），地形条带往下多探 extension（WheelBlockEntityBase 同）
    c0 = "new WheelCommand(brake, steerIn, 1, driveSpeed(), accel, 0.0, Double.NaN, flags[i])"
    assert harness_src.count(c0) == 1
    harness_src = harness_src.replace(c0, "new WheelCommand(brake, steerIn, 1, driveSpeed(), accel, ext(), Double.NaN, flags[i])")
    g0 = "b.pointVelocity(a).dot(fwd), R, TRAVEL, nanos());"
    assert harness_src.count(g0) == 1
    harness_src = harness_src.replace(g0, "b.pointVelocity(a).dot(fwd), R, TRAVEL + ext(), nanos());")
    harness_src = harness_src.replace(" WheelTune tune = null;", " WheelTune tune = null;\n double ext() { return tune == null ? 0.0 : tune.dropPx(kind) / 16.0; }", 1)
    with tempfile.TemporaryDirectory(prefix="radar-tune-") as folder:
        (Path(folder) / "CarTireSimProbe.java").write_text(harness_src, encoding="utf-8")
        (Path(folder) / "TuneProbe.java").write_text(PROBE, encoding="utf-8")
        files = [root / f"{n}.java" for n in PURE]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", folder, *map(str, [f for f in files if f.is_file()]),
                            str(Path(folder) / "CarTireSimProbe.java"), str(Path(folder) / "TuneProbe.java")], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stdout[-3000:] + r.stderr[-3000:])
            print("FAILED: 台架编不过（旧代码没有 WheelTune / withTune 时就是这样）")
            sys.exit(1)
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TuneProbe"], check=True, capture_output=True, text=True).stdout
    metrics = {}
    for line in out.splitlines():
        p = line.split()
        if len(p) == 4 and p[0] == "M":
            metrics.setdefault(p[1], {})[p[2]] = float(p[3])
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        sys.exit(1)
    rows, fails = check(metrics)
    for ok, label in static_checks(repo):
        rows.append((ok, "static", "wiring", "", label))
        if not ok:
            fails.append("static: " + label)
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:12s} {key:20s} {shown:14s} {label}")
    if args.verbose:
        print("--- raw ---")
        for scen, kv in metrics.items():
            print(scen, " ".join(f"{k}={v:.6g}" for k, v in kv.items()))
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} checks)")


if __name__ == "__main__":
    main()
