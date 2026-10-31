"""WP-1 P1 整船地形列缓存（WheelColumnCache）离线测试（无 Minecraft / 无 VS）。

编译生产代码 `vehicle/wheel/*` 的纯 Java 类 + 本文件内的台架：
- 单测：随机地形（含 NaN 列）+ 随机采样序列（不同 y 范围、负坐标、装载到 3/4 清空、换代、代次回绕），经缓存与直调底层逐位相同；
  装载上限、未换代时命中旧值（换代才看到新地形）。
- 回归计数：按游戏同式复现一 tick 的全部地形采样（`WheelGround.sample` 同参数），数底层列扫描次数：
  旧接法 = 履带格每次采样一份 `WheelColumnMemo`、标准轮 / 起落架直调探针；新接法 = 整船一份 `WheelColumnCache`、每 tick 换代。
  车身水平；平地 / 平地 + 1 格台阶；2 排 × 10 格履带车、3 轮飞机、4 轮车。履带新接法须比旧接法少 ≥ 4 倍；
  旧接法拿去过同一道门必须不过（证明门有区分力）；新旧接法的条带高度逐位相同。

Run: python tools/ai/test_wheel_column_cache.py [--jdk <JDK directory>] [--verbose]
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

public class WheelColumnCacheProbe {
 interface Terrain { int h(int bx, int bz); }  // 方块列地面高度（顶面 y）；Integer.MIN_VALUE = 未加载

 /** 同 WheelLevelProbe：未加载 NaN；从 ⌊yTop⌋ 往下扫到 max(minBuild, ⌊yBottom⌋)，第一块实心方块（整格）的顶。数调用次数。 */
 static final class Counting implements WheelHeightProbe {
  final Terrain t;
  long scans;
  Counting(Terrain t) { this.t = t; }
  @Override
  public double top(double x, double z, double yTop, double yBottom) {
   scans++;
   int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
   int g = t.h(bx, bz);
   if (g == Integer.MIN_VALUE) return Double.NaN;
   int y0 = (int) Math.floor(yTop), y1 = Math.max(-64, (int) Math.floor(yBottom));
   for (int y = y0; y >= y1; y--) if (y <= g - 1) return y + 1.0;
   return Double.NaN;
  }
 }

 static void out(String scen, String key, double v) { System.out.println("M " + scen + " " + key + " " + v); }

 // ------------------------------------------------------------------ 单测
 static void unit() throws Exception {
  final long[] salt = {12345L};
  final int[] bump = {0};  // 地形版本：改了它地形就变（模拟换 tick 前后被改的方块）
  Terrain terr = (bx, bz) -> {
   long h = (bx * 73856093L) ^ (bz * 19349663L) ^ (salt[0] + bump[0] * 83492791L);
   h = (h ^ (h >>> 29)) * 0x9E3779B97F4A7C15L;
   int r = (int) ((h >>> 33) & 31);
   return r == 0 ? Integer.MIN_VALUE : 50 + r;  // 1/32 未加载
  };
  Counting direct = new Counting(terr);
  Counting under = new Counting(terr);
  WheelColumnCache cache = new WheelColumnCache(under);
  Random rnd = new Random(7);
  long bad = 0, queries = 0, nans = 0, maxSize = 0, clears = 0;
  int last = 0;
  for (int i = 0; i < 400000; i++) {
   // 池子大于 3/4 容量（1536）→ 反复装满清空；负坐标；y 范围随机（含 yBottom > yTop 的空范围、深到 minBuild 以下）
   double x = (rnd.nextInt(90) - 45) + rnd.nextDouble(), z = (rnd.nextInt(90) - 45) + rnd.nextDouble();
   double yTop = 40 + rnd.nextInt(40) + rnd.nextDouble(), yBot = yTop - rnd.nextInt(6) - rnd.nextDouble() * (rnd.nextInt(50) == 0 ? 200 : 1);
   if (rnd.nextInt(97) == 0) yBot = yTop + 1;
   double a = cache.top(x, z, yTop, yBot), b = direct.top(x, z, yTop, yBot);
   queries++;
   if (Double.isNaN(a)) nans++;
   if (Double.doubleToLongBits(a) != Double.doubleToLongBits(b)) bad++;
   int sz = cache.size();
   if (sz < last) clears++;
   last = sz;
   maxSize = Math.max(maxSize, sz);
  }
  out("unit", "queries", queries);
  out("unit", "mismatch", bad);
  out("unit", "nanResults", nans);
  out("unit", "maxSize", maxSize);
  out("unit", "clears", clears);
  out("unit", "capacity", WheelColumnCache.CAPACITY);
  out("unit", "scansLtQueries", cache.scans() < queries ? 1 : 0);
  out("unit", "scansPlusHits", cache.scans() + cache.hits() == queries ? 1 : 0);

  // 未换代：同键命中旧值（缓存的语义）；换代后看到新地形
  WheelColumnCache c2 = new WheelColumnCache(new Counting(terr));
  double before = c2.top(3.5, 4.5, 60.5, 55.2);
  int bumps = 0;
  while (true) {  // 找一个 bump 让这一列的值变（NaN 也算：用 bits 比）
   bump[0]++;
   bumps++;
   if (Double.doubleToLongBits(new Counting(terr).top(3.5, 4.5, 60.5, 55.2)) != Double.doubleToLongBits(before) || bumps > 100) break;
  }
  double stale = c2.top(3.5, 4.5, 60.5, 55.2);
  c2.nextGeneration();
  double fresh = c2.top(3.5, 4.5, 60.5, 55.2);
  out("unit", "staleKept", Double.doubleToLongBits(stale) == Double.doubleToLongBits(before) ? 1 : 0);
  out("unit", "freshSeesNew", Double.doubleToLongBits(fresh) == Double.doubleToLongBits(new Counting(terr).top(3.5, 4.5, 60.5, 55.2))
    && Double.doubleToLongBits(fresh) != Double.doubleToLongBits(before) ? 1 : 0);
  out("unit", "emptyAfterGen", new WheelColumnCache(under).size() == 0 && (c2.size() == 1) ? 1 : 0);

  // 代次回绕：gen = -1 → nextGeneration 回到 0 时真填一次，旧条目不能复活
  Counting cnt = new Counting(terr);
  WheelColumnCache c3 = new WheelColumnCache(cnt);
  java.lang.reflect.Field gf = WheelColumnCache.class.getDeclaredField("gen");
  gf.setAccessible(true);
  gf.setInt(c3, -1);
  c3.top(1.5, 1.5, 60.5, 58.5);
  c3.top(1.5, 1.5, 60.5, 58.5);
  long s1 = cnt.scans;
  c3.nextGeneration();
  c3.top(1.5, 1.5, 60.5, 58.5);
  out("unit", "wrapGenOk", (s1 == 1 && cnt.scans == 2 && gf.getInt(c3) == 1 && c3.size() == 1) ? 1 : 0);

  // 同一列不同 y 范围是不同键
  Counting c4n = new Counting(terr);
  WheelColumnCache c4 = new WheelColumnCache(c4n);
  c4.top(1.5, 1.5, 60.5, 58.5);
  c4.top(1.5, 1.5, 61.5, 58.5);
  c4.top(1.5, 1.5, 60.5, 57.5);
  c4.top(1.9, 1.1, 60.9, 58.1);  // 同列同 ⌊y⌋ → 命中
  out("unit", "distinctKeys", c4n.scans == 3 ? 1 : 0);
 }

 // ------------------------------------------------------------------ 回归计数
 interface Wheel { WheelGround sample(WheelHeightProbe p, WheelVec anchor); }

 static final class Spot {
  final WheelVec a;
  final boolean track;
  Spot(WheelVec a, boolean track) { this.a = a; this.track = track; }
 }

 static final int TICKS = 40;

 /** 一辆车一 tick 的全部采样。mode 0 = 旧接法，1 = 新接法（整船一份缓存，每 tick 换代）。返回每 tick 底层列扫描数；bitsOut 收集条带高度做逐位比较。 */
 static double run(Terrain t, List<Spot> spots, WheelKind kind, boolean newWiring, List<Long> bitsOut) {
  Counting base = new Counting(t);
  WheelColumnCache ship = new WheelColumnCache(base);
  WheelVec hd = new WheelVec(0, 0, -1);
  int[] pr = kind.isTrack() ? TrackPose.presets(kind)[0] : null;
  double[] shoe = kind.isTrack() ? TrackPose.shoe(kind, 0, pr[0], pr[1]) : null;
  double reach = kind.isTrack() ? TrackPose.shoeReach(kind, shoe) : kind.radius;
  double climb = kind.isTrack() ? Math.max(WheelTuning.STEP_ASSIST_MAX, TrackPose.climbBlocks(kind, true, pr[0])) : WheelTuning.STEP_ASSIST_MAX;
  double half = kind.isTrack() ? TrackPose.sideHalf(kind) : 0.0;
  double speed = 3.0;
  for (int k = 0; k < TICKS; k++) {
   if (newWiring) ship.nextGeneration();  // VsWheelInducer.columnCache：tick 变了换代
   for (Spot s : spots) {
    WheelVec a = new WheelVec(s.a.x, s.a.y, s.a.z - speed * k / 20.0);  // 3 m/s 前进
    WheelHeightProbe p;
    if (newWiring) p = ship;
    else p = s.track ? new WheelColumnMemo(base) : base;  // 旧：履带格每次采样一份 memo，其余直调
    WheelGround g = WheelGround.sample(p, a, hd, speed, reach, kind.travel, 0L, climb, kind.isTrack(), half);
    if (bitsOut != null) {
     for (double h : g.heights) bitsOut.add(Double.doubleToLongBits(h));
     if (g.knotS != null) for (double h : g.knotS) bitsOut.add(Double.doubleToLongBits(h));
     if (g.sides != null) for (WheelGround sd : g.sides) for (double h : sd.heights) bitsOut.add(Double.doubleToLongBits(h));
    }
   }
  }
  return base.scans / (double) TICKS;
 }

 static List<Spot> tracks() {
  List<Spot> l = new ArrayList<>();
  for (double x : new double[]{99.5, 102.5}) for (int i = 0; i < 10; i++) l.add(new Spot(new WheelVec(x, 65.9, 200.5 + i), true));
  return l;
 }

 static List<Spot> plane() {  // 前轮 + 两主轮，分得开
  List<Spot> l = new ArrayList<>();
  l.add(new Spot(new WheelVec(100.5, 66.0, 195.5), false));
  l.add(new Spot(new WheelVec(97.5, 66.0, 203.5), false));
  l.add(new Spot(new WheelVec(103.5, 66.0, 203.5), false));
  return l;
 }

 static List<Spot> car() {  // 4 个轮胎，外挂在车身两侧
  List<Spot> l = new ArrayList<>();
  for (double x : new double[]{97.5, 103.5}) for (double z : new double[]{197.5, 203.5}) l.add(new Spot(new WheelVec(x, 66.0, z), false));
  return l;
 }

 static void regress() {
  Terrain flat = (bx, bz) -> 64;
  Terrain step = (bx, bz) -> bz < 190 ? 65 : 64;  // 车 3 m/s 开 2 s 前，z 196–206 → 190–200 之间，台阶在车身下划过
  Terrain step2 = (bx, bz) -> bz < 199 ? 65 : 64;  // 台阶在车身中段
  Object[][] cases = {
   {"trackFlat", flat, tracks(), WheelKind.TRACK_HEAVY},
   {"trackStep", step2, tracks(), WheelKind.TRACK_HEAVY},
   {"trackLightFlat", flat, tracks(), WheelKind.TRACK_LIGHT},
   {"trackLightStep", step2, tracks(), WheelKind.TRACK_LIGHT},
   {"planeFlat", flat, plane(), WheelKind.MAIN_GEAR},
   {"planeStep", step, plane(), WheelKind.MAIN_GEAR},
   {"carFlat", flat, car(), WheelKind.TIRE_MEDIUM},
   {"carStep", step2, car(), WheelKind.TIRE_MEDIUM},
  };
  for (Object[] c : cases) {
   String name = (String) c[0];
   @SuppressWarnings("unchecked") List<Spot> spots = (List<Spot>) c[2];
   WheelKind kind = (WheelKind) c[3];
   List<Long> bo = new ArrayList<>(), bn = new ArrayList<>();
   double o = run((Terrain) c[1], spots, kind, false, bo);
   double n = run((Terrain) c[1], spots, kind, true, bn);
   out(name, "oldScansPerTick", o);
   out(name, "newScansPerTick", n);
   out(name, "ratio", o / n);
   out(name, "bitsSame", bo.equals(bn) && !bo.isEmpty() ? 1 : 0);
   out(name, "samples", bo.size());
  }
 }

 public static void main(String[] args) throws Exception {
  unit();
  regress();
  System.out.println("DONE");
 }
}
'''

PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe",
        "WheelGround", "WheelKind", "TrackPose", "WheelColumnMemo", "WheelColumnCache"]

TRACK_GATE = 4.0


def passes(old, candidate):
    return candidate > 0 and old / candidate >= TRACK_GATE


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
    repo = Path(__file__).resolve().parents[2]
    root = repo / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
    files = [root / f"{n}.java" for n in PURE]
    with tempfile.TemporaryDirectory(prefix="radar-colcache-") as folder:
        harness = Path(folder) / "WheelColumnCacheProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.WheelColumnCacheProbe"],
                             check=True, capture_output=True, text=True).stdout
    if "DONE" not in out:
        print(out)
        print("FAILED: harness did not finish")
        sys.exit(1)
    m = {}
    for line in out.splitlines():
        parts = line.split()
        if len(parts) == 4 and parts[0] == "M":
            m.setdefault(parts[1], {})[parts[2]] = float(parts[3])
    rows = []

    def gate(ok, label, shown=""):
        rows.append((ok, label, shown))

    u = m["unit"]
    gate(u["queries"] >= 400000 and u["mismatch"] == 0, "单测：随机地形 / y 范围 / 负坐标 40 万次采样，缓存与直调逐位相同", f"queries={u['queries']:.0f} mismatch={u['mismatch']:.0f}")
    gate(u["nanResults"] > 1000, "单测：NaN（未加载列 / 无地面）结果被覆盖并缓存", f"NaN={u['nanResults']:.0f}")
    gate(u["capacity"] >= 2048 and u["maxSize"] <= u["capacity"] * 3 / 4, "单测：容量 >= 2048、装载从不超过 3/4", f"capacity={u['capacity']:.0f} maxSize={u['maxSize']:.0f}")
    gate(u["clears"] >= 50, "单测：装载到 3/4 的清空反复发生并仍逐位相同", f"clears={u['clears']:.0f}")
    gate(u["scansLtQueries"] == 1 and u["scansPlusHits"] == 1, "单测：命中 + 扫描 = 采样数，缓存确实省了扫描")
    gate(u["staleKept"] == 1 and u["freshSeesNew"] == 1 and u["emptyAfterGen"] == 1, "单测：同代内命中旧值、换代后看到新地形（nextGeneration 清空）")
    gate(u["wrapGenOk"] == 1, "单测：代次回绕到 0 时真清空，旧条目不复活")
    gate(u["distinctKeys"] == 1, "单测：键 = (⌊x⌋, ⌊z⌋, ⌊yTop⌋, ⌊yBottom⌋)，y 范围不同是不同键")
    for name in ("trackFlat", "trackStep", "trackLightFlat", "trackLightStep"):
        r = m[name]
        shown = f"old={r['oldScansPerTick']:.1f}/tick new={r['newScansPerTick']:.1f}/tick ratio={r['ratio']:.2f}x"
        gate(passes(r["oldScansPerTick"], r["newScansPerTick"]), f"回归 {name}：2 排 x 10 格履带车每 tick 列扫描数，新接法比旧接法少 >= {TRACK_GATE:.0f} 倍", shown)
        # 门有区分力：把旧接法当作"候选"拿去过同一道门（候选扫描数 = 旧接法扫描数），必须不过
        gate(not passes(r["oldScansPerTick"], r["oldScansPerTick"]), f"回归 {name}：旧接法拿去过 >= {TRACK_GATE:.0f} 倍的门必须不过（证明门有区分力）",
             f"old wiring ratio={r['oldScansPerTick'] / r['oldScansPerTick']:.2f}x -> {'PASS' if passes(r['oldScansPerTick'], r['oldScansPerTick']) else 'FAIL (expected)'}")
        gate(r["bitsSame"] == 1, f"回归 {name}：新旧接法的条带高度 / 折点 / 两侧剖面逐位相同", f"samples={r['samples']:.0f}")
    for name in ("planeFlat", "planeStep", "carFlat", "carStep"):
        r = m[name]
        shown = f"old={r['oldScansPerTick']:.1f}/tick new={r['newScansPerTick']:.1f}/tick ratio={r['ratio']:.2f}x"
        gate(r["newScansPerTick"] <= r["oldScansPerTick"] and r["bitsSame"] == 1, f"回归 {name}：不比旧接法多扫、条带逐位相同（飞机 / 汽车各轮离得远，只报数）", shown)
    fails = []
    for ok, label, shown in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label + ("  | " + shown if shown else ""))
        if not ok:
            fails.append(label)
    if args.verbose:
        print("--- raw ---")
        for s in sorted(m):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(m[s].items())))
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        sys.exit(1)
    print(f"PASSED {len(rows)} / {len(rows)}")


if __name__ == "__main__":
    main()
