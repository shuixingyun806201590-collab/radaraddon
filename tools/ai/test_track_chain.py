"""TR-5 C R14 / R15 断带链条求解器单测（生产纯 Java 类 TrackChainPbd，不需要 Minecraft）。

协调定 C R14：销距按质量精确解（三对角直接解），接触 / 摩擦 / 横向 3° / 反折上限按 XPBD 另算，速度由位置差得；C R15：反折上限 90°；C R16：
冻前试探删掉，不稳的平衡由撤冻复查（拷一份、全部解冻、2 mm 挪动、算 1 s）查；C R17：整条一起睡、静摩擦放到位置层。这里单独拿求解器跑：
- 悬空整条落（42 节椭圆环，两头不定）：2 / 5 m 高平落；竖着从 3 m 落（最下面先着地）；带车轮（两只端轮 + 四只负重轮，整圈挡、车身振 2 mm / 10 Hz、
  反折上限开着）的环 2 / 5 m 高 × 上段 / 下段正中断；
- 一头锚在地上、搭过端轮（上半圆柱）的一截；平落 2 / 5 m、竖着 3 m 落的 5 s 内整条睡着、撤冻复查 ≤ 2 cm（C R17）；
- 不稳的平衡（2 mm 初始不对称起步）：地上立着的三块（顶头自由）、Π（不限反折）要么倒了、要么撤冻复查 > 2 cm；Π（反折 90° 开着，只记数据）；
  搭过 1 m 宽深坑的下垂按物理（拉得住搭着、拉不住滑进坑），睡着后撤冻复查 ≤ 2 cm。
每 tick 量：销距（|相邻两销| / 板距，全程最大）、不相邻两块中线最近距（落地 0.5 s 以后全程最小，对板厚）、有没有往上甩（全程最高的销不高过起始
最高 + 一块板长：链头那块从轮顶滑走时绕下一个销翻起，反折 90° 最多翻到竖着）、一 tick 挪的不超过 1.1 × (√(2 g H) + 1 m/s) × dt（H = 起始最高离地；
甩鞭的链头略快）、机械能（每销 ½v² + g·y）不比起始高 1 % 以上、没有 NaN。

Run: python tools/ai/test_track_chain.py [--jdk <JDK directory>]
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WHEEL = ROOT / "src/main/java/com/yourname/radaraddon/vehicle/wheel"

PROBE = r"""
package com.yourname.radaraddon.vehicle.wheel;

public final class TrackChainProbeT {
 static final double L = 0.25, THICK = 0.11, REST = 0.078, HW = 0.25, YAW = Math.toRadians(3.0), G = 9.81;

 public static void main(String[] a) {
  run("drop2", "loop", 2.0, 0.0, false, false);
  run("drop5", "loop", 5.0, 0.0, false, false);
  run("vertical3", "vert", 3.0, 0.0, false, false);
  run("wheels2_upper", "loop", 2.0, 7.25, true, false);
  run("wheels5_upper", "loop", 5.0, 7.25, true, false);
  run("wheels2_lower", "loop", 2.0, 2.0, true, false);
  run("wheels5_lower", "loop", 5.0, 2.0, true, false);
  run("anchored_endwheel", "anchor", 1.0, 0.0, true, true);
  // C R16 ③：不稳的平衡（竖着立在地上的一截、Π，带 2 mm 初始不对称起步）要么倒了，要么撤冻复查查得出来；稳的（搭在坑上的下垂）照冻、不掉进坑
  shape("post", 0);
  shape("pi", 0);
  shape("pi_rev", -1);
  shape("gap", -1);
  System.out.println("DONE");
 }

 /**
  * 静止起步（地面 y = 0）：post = 地上两块 + 竖着立的三块（顶头自由、顶上几个销往 +z 偏 2 mm）；pi / pi_rev = 地上两块 + Π（两根一块高的柱 + 一块
  * 横板，顶上两个销往 +z 偏 2 mm）+ 地上两块（pi 不限反折，pi_rev 反折上限开着——Π 的两个顶角正好是反折 90°，只记数据）；gap = 地上 2 m + 搭过
  * 1 m 宽深坑的五块（预先下垂）+ 地上 2 m。5 s 后做撤冻复查（同 TrackUnwind.releaseTest：拷一份、全部解冻、2 mm 挪动、算 1 s、最远挪多少）。
  */
 static void shape(String name, double sense) {
  java.util.List<double[]> ps = new java.util.ArrayList<>();
  boolean gap = name.equals("gap");
  if (name.equals("post")) {
   for (int k = -2; k <= 0; k++) ps.add(new double[]{k * L, REST});
   for (int k = 1; k <= 3; k++) ps.add(new double[]{0.002 * k / 3.0, REST + k * L});
  } else if (gap) {
   for (int k = -8; k <= 0; k++) ps.add(new double[]{k * L, REST});
   // 弦 1 m、弧长 5 块的圆弧（sinθ / θ = 0.8）
   double th = 1.1311, rr = 0.5 / Math.sin(th), yc = REST + rr * Math.cos(th);
   for (int k = 1; k < 5; k++) { double f = -th + 2.0 * th * k / 5.0; ps.add(new double[]{0.5 + rr * Math.sin(f), yc - rr * Math.cos(f)}); }
   for (int k = 0; k <= 8; k++) ps.add(new double[]{1.0 + k * L, REST});
  } else {
   for (int k = -2; k <= 0; k++) ps.add(new double[]{k * L, REST});
   ps.add(new double[]{0.002, REST + L});
   ps.add(new double[]{L + 0.002, REST + L});
   for (int k = 1; k <= 3; k++) ps.add(new double[]{k * L, REST});
  }
  int n = ps.size();
  double[] px = new double[n], py = new double[n], pz = new double[n];
  for (int i = 0; i < n; i++) { pz[i] = ps.get(i)[0]; py[i] = ps.get(i)[1]; }
  TrackChainPbd c = new TrackChainPbd();
  c.free(true);
  c.start(px, py, pz, new double[3 * n], null, n, 0.0, 0.05);
  double[] g = new double[400 * 400];
  if (gap) for (int iz = 0; iz < 400; iz++) { double zc = -10.0 + (iz + 0.5) * 0.05; if (zc > 0.02 && zc < 0.98) for (int ix = 0; ix < 400; ix++) g[ix + 400 * iz] = -3.0; }
  c.grid(-10, -10, 0.05, 400, 400, g);
  c.wheel(0, -100, 0, 1, 0, 0.0, HW);
  c.bendSense(sense);
  c.settle(L, THICK, REST, HW, YAW);
  double e0 = energy(c), eMax = e0, linkMax = 0, yMin = 1e9;
  boolean nan = false;
  int frozen = 0, at = -1;
  for (int t = 0; t < 100; t++) {
   c.step(0.05, L, THICK, REST, HW, YAW);
   frozen = 0;
   for (int i = 0; i < n; i++) {
    nan |= !Double.isFinite(c.x(i) + c.y(i) + c.z(i));
    yMin = Math.min(yMin, c.y(i));
    if (c.frozen(i)) frozen++;
    if (i + 1 < n) linkMax = Math.max(linkMax, Math.sqrt(Math.pow(c.x(i + 1) - c.x(i), 2) + Math.pow(c.y(i + 1) - c.y(i), 2) + Math.pow(c.z(i + 1) - c.z(i), 2)) / L);
   }
   if (frozen == n && at < 0) at = t;
   eMax = Math.max(eMax, energy(c));
  }
  double yTop = -1e9;
  for (int i = 0; i < n; i++) yTop = Math.max(yTop, c.y(i));
  double scale = Math.max(1.0, Math.abs(e0));
  check(name + " 销距全程 ≤ 1.01 板距", linkMax <= 1.01, linkMax);
  check(name + " 机械能不涨（≤ 起始 + 1 %）", eMax <= e0 + 0.01 * scale, (eMax - e0) / scale);
  check(name + " 没有 NaN", !nan, nan ? 1 : 0);
  check(name + " 5 s 内整条睡着", frozen == n, frozen);
  double rel = release(c);
  if (gap) {
   // C R17 ②：物理说了算——地上那截的摩擦拉得住就搭在坑上，拉不住就滑进坑；不论哪种，静下来睡着后撤冻复查 ≤ 2 cm（不是冻在半空）
   boolean held = true;
   for (int i = 9; i < 13; i++) held &= c.y(i) < REST - 0.05 && c.y(i) > -1.0;
   check(name + " 搭在坑上的下垂按物理：睡着后撤冻复查 ≤ 2 cm（拉得住就搭着、拉不住就滑进坑）", frozen == n && rel <= 0.02, rel);
   System.out.println(String.format(java.util.Locale.ROOT, "M gap %s", held ? "拉得住：搭在坑上" : "拉不住：滑进坑"));
  }
  if (!gap && !name.equals("pi_rev")) {
   boolean fell = yTop <= REST + 2.0 * THICK + 0.005;
   check(name + " 不稳的平衡：倒了（最高的销 ≤ 板心离地 + 两层板厚）或撤冻复查查得出（> 2 cm）", fell || rel > 0.02, fell ? yTop - REST : rel);
  }
  System.out.println(String.format(java.util.Locale.ROOT, "M %s 睡着 %d / %d（%.2f s）最高 %.3f m，撤冻复查最远挪 %.3f m", name, frozen, n,
    at < 0 ? -1.0 : (at + 1) * 0.05, yTop - REST, rel));
 }

 /** 撤冻复查（同 TrackUnwind.releaseTest）：拷一份、全部解冻、2 mm 确定性挪动、算 1 s，任一销离此刻最远挪多少 m。 */
 static double release(TrackChainPbd c) {
  TrackChainPbd r = new TrackChainPbd();
  r.copyFrom(c);
  r.release();
  double worst = 0;
  for (int t = 0; t < 20; t++) {
   r.step(0.05, L, THICK, REST, HW, YAW);
   for (int i = 0; i < c.pins(); i++) worst = Math.max(worst, Math.sqrt(Math.pow(r.x(i) - c.x(i), 2) + Math.pow(r.y(i) - c.y(i), 2) + Math.pow(r.z(i) - c.z(i), 2)));
  }
  return worst;
 }

 /** 场景：mode = loop（椭圆环，off = 断口沿环的位置 m）/ vert / anchor；wheels = 带车轮；anchored = 销 0 锚在地上。 */
 static void run(String name, String mode, double h, double off, boolean wheels, boolean anchored) {
  int n = mode.equals("anchor") ? 16 : 42;
  double[] px = new double[n], py = new double[n], pz = new double[n], v = new double[3 * n];
  double straight = 4.0, r = (n * L - 2 * straight) / (2 * Math.PI);
  double[][] wl = null;
  if (mode.equals("vert")) {
   for (int i = 0; i < n; i++) { py[i] = h + L * i; pz[i] = 0.01 * i; }
  } else if (mode.equals("anchor")) {
   // 锚在地上，斜着上到轮心高 0.8、半径 0.35 的端轮左边，绕过上半圈，从右边竖着往下挂：沿这条折线按板距取销
   double cx = 1.5, cy = 0.8, rr = 0.36;
   wl = new double[][]{{cy, cx, rr - 0.01}};
   int m = 0;
   double[] qy = new double[200], qz = new double[200];
   qy[m] = REST; qz[m++] = 0.4;
   for (int k = 0; k <= 36; k++) { double t = Math.PI - Math.PI * k / 36.0; qy[m] = cy + rr * Math.sin(t); qz[m++] = cx + rr * Math.cos(t); }
   qy[m] = 0.15; qz[m++] = cx + rr;
   qy[m] = REST + 0.05; qz[m++] = cx + rr + 3.0;
   double acc = 0.0;
   int seg = 0, i = 0;
   py[0] = qy[0]; pz[0] = qz[0];
   for (i = 1; i < n; i++) {
    double need = L;
    double yy = py[i - 1], zz = pz[i - 1];
    while (seg + 1 < m) {
     double dy = qy[seg + 1] - yy, dz = qz[seg + 1] - zz, d = Math.sqrt(dy * dy + dz * dz);
     if (d >= need) { yy += dy / d * need; zz += dz / d * need; need = 0; break; }
     need -= d; yy = qy[seg + 1]; zz = qz[seg + 1]; seg++;
    }
    py[i] = yy; pz[i] = zz;
   }
  } else {
   for (int i = 0; i < n; i++) {
    double s = ((i * L + 0.5 * L + off) % (n * L) + n * L) % (n * L), y, zz;
    if (s < straight) { zz = -straight / 2 + s; y = h; }
    else if (s < straight + Math.PI * r) { double t = (s - straight) / r; zz = straight / 2 + r * Math.sin(t); y = h + r - r * Math.cos(t); }
    else if (s < 2 * straight + Math.PI * r) { zz = straight / 2 - (s - straight - Math.PI * r); y = h + 2 * r; }
    else { double t = (s - 2 * straight - Math.PI * r) / r; zz = -straight / 2 - r * Math.sin(t); y = h + r + r * Math.cos(t); }
    py[i] = y; pz[i] = zz;
   }
   if (wheels) wl = new double[][]{{h + r, -straight / 2, r - 0.01}, {h + r, straight / 2, r - 0.01}, {h + 0.3, -1.5, 0.28}, {h + 0.3, -0.5, 0.28}, {h + 0.3, 0.5, 0.28}, {h + 0.3, 1.5, 0.28}};
  }
  TrackChainPbd c = new TrackChainPbd();
  c.free(!anchored);
  c.start(px, py, pz, v, null, n, 0.0, 0.05);
  double[] g = new double[400 * 400];
  c.grid(-10, -10, 0.05, 400, 400, g);
  setWheels(c, wl, anchored);
  c.bendSense(-1);
  c.settle(L, THICK, REST, HW, YAW);
  double y0max = -1e9, e0 = energy(c);
  for (int i = 0; i < n; i++) y0max = Math.max(y0max, c.y(i));
  double bound = (Math.sqrt(2.0 * G * Math.max(0.0, y0max)) + 1.0) * 0.05, linkMax = 0, segMin = 9, yMax = -1e9, mvMax = 0, eMax = e0;
  boolean nan = false;
  int frozen = 0;
  for (int t = 0; t < 100; t++) {
   if (anchored) c.anchor(px[0], py[0], pz[0], px[0], py[0], pz[0] - L, true);
   setWheels(c, wl, anchored);
   c.step(0.05, L, THICK, REST, HW, YAW);
   for (int i = 0; i + 1 < n; i++) {
    double dx = c.x(i + 1) - c.x(i), dy = c.y(i + 1) - c.y(i), dz = c.z(i + 1) - c.z(i);
    linkMax = Math.max(linkMax, Math.sqrt(dx * dx + dy * dy + dz * dz) / L);
   }
   if (t >= 10) for (int i = 0; i + 1 < n; i++) for (int j = i + 2; j + 1 < n; j++) segMin = Math.min(segMin, segDist(c, i, j));
   frozen = 0;
   for (int i = 0; i < n; i++) {
    nan |= !Double.isFinite(c.x(i) + c.y(i) + c.z(i));
    yMax = Math.max(yMax, c.y(i));
    mvMax = Math.max(mvMax, c.movedPin(i));
    if (c.frozen(i)) frozen++;
   }
   eMax = Math.max(eMax, energy(c));
  }
  double scale = Math.max(1.0, Math.abs(e0));
  check(name + " 销距全程 ≤ 1.01 板距", linkMax <= 1.01, linkMax);
  check(name + " 不相邻两块不互插（中线最近 ≥ 0.9 × 板厚）", segMin >= 0.9 * THICK, segMin);
  // 链头那块从轮顶滑走时绕着下一个销往上翻（反折上限 C R15 放到 90°：最多翻到竖着，高出一块板长 × sin 90°）；整条不往上甩
  check(name + " 没往上甩（最高不过起始最高 + 一块板长 × sin(反折上限 90°)：链头那块从轮顶滑走时翻起来）", yMax <= y0max + L * Math.sin(Math.toRadians(90.0)), yMax - y0max);
  check(name + " 一 tick 挪的 ≤ 1.1 × (√(2gH) + 1 m/s)·dt（甩鞭的链头比自由落体略快）", mvMax <= 1.1 * bound, mvMax / bound);
  check(name + " 机械能不涨（≤ 起始 + 1 %）", eMax <= e0 + 0.01 * scale, (eMax - e0) / scale);
  check(name + " 没有 NaN", !nan, nan ? 1 : 0);
  double rel = release(c);
  // C R17：平落一摊 / 竖着 3 m 落，5 s 内整条睡着、撤冻复查 ≤ 2 cm
  if (name.startsWith("drop") || name.equals("vertical3")) check(name + " 5 s 内整条睡着（每个销冻住）、撤冻复查 ≤ 2 cm", frozen == n && rel <= 0.02, frozen == n ? rel : -frozen);
  System.out.println(String.format(java.util.Locale.ROOT, "M %s 5 s 后睡着 %d / %d，最高比起始高 %.3f m，撤冻复查最远挪 %.3f m", name, frozen, n, yMax - y0max, rel));
 }

 static void setWheels(TrackChainPbd c, double[][] wl, boolean anchored) {
  c.wheel(0, -100, 0, 1, 0, 0.0, HW);
  if (wl == null) return;
  if (!anchored) c.vibration(0.002, 10.0);
  for (double[] w : wl) c.addWheel(0, w[0], w[1], 1, 0, w[2], HW, !anchored);
 }

 static double energy(TrackChainPbd c) {
  double e = 0;
  for (int i = 0; i < c.pins(); i++) {
   double vx = c.velocity(i, 0), vy = c.velocity(i, 1), vz = c.velocity(i, 2);
   e += 0.5 * (vx * vx + vy * vy + vz * vz) + G * c.y(i);
  }
  return e;
 }

 static void check(String label, boolean ok, double v) {
  System.out.println(String.format(java.util.Locale.ROOT, "C %s %s（%.4g）", ok ? "OK" : "FAIL", label, v));
 }

 static double segDist(TrackChainPbd c, int i, int j) {
  double best = 9;
  for (int a = 0; a <= 4; a++) for (int b = 0; b <= 4; b++) {
   double s = a / 4.0, t = b / 4.0;
   double x1 = c.x(i) + (c.x(i + 1) - c.x(i)) * s, y1 = c.y(i) + (c.y(i + 1) - c.y(i)) * s, z1 = c.z(i) + (c.z(i + 1) - c.z(i)) * s;
   double x2 = c.x(j) + (c.x(j + 1) - c.x(j)) * t, y2 = c.y(j) + (c.y(j + 1) - c.y(j)) * t, z2 = c.z(j) + (c.z(j + 1) - c.z(j)) * t;
   best = Math.min(best, Math.sqrt((x1 - x2) * (x1 - x2) + (y1 - y2) * (y1 - y2) + (z1 - z2) * (z1 - z2)));
  }
  return best;
 }
}
"""


def run(jdk=None):
    """返回 [(ok, label)]：求解器单测。"""
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        return [(False, "javac available for TrackChainPbd tests")]
    java = str(Path(javac).with_name("java" + suffix))
    results = []
    with tempfile.TemporaryDirectory(prefix="radar-track-chain-") as folder:
        probe = Path(folder) / "TrackChainProbeT.java"
        probe.write_text(PROBE, encoding="utf-8")
        cp = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", folder, str(WHEEL / "TrackChainPbd.java"), str(probe)],
                            capture_output=True, text=True)
        if cp.returncode != 0:
            return [(False, "TrackChainPbd 测试编译失败：\n" + (cp.stdout + cp.stderr)[-3000:])]
        compiled = Path(folder) / "com/yourname/radaraddon/vehicle/wheel"
        nested = [c.name for c in compiled.glob("TrackChainPbd$*.class")]
        results.append((not nested, "TrackChainPbd 编译后无嵌套类" + (f"：{nested}" if nested else "")))
        rr = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackChainProbeT"], capture_output=True, text=True)
    out = rr.stdout
    for line in out.splitlines():
        if line.startswith("C OK "):
            results.append((True, line[5:]))
        elif line.startswith("C FAIL "):
            results.append((False, line[7:]))
        elif line.startswith("M "):
            results.append((True, "（数据）" + line[2:]))
    if rr.returncode != 0 or "DONE" not in out:
        results.append((False, "TrackChainProbeT 没跑完：\n" + (rr.stdout + rr.stderr)[-3000:]))
    return results


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    args = ap.parse_args()
    res = run(args.jdk or os.environ.get("JAVA_HOME"))
    for ok, label in res:
        print(("OK   " if ok else "FAIL ") + label)
    fails = [l for ok, l in res if not ok]
    print(f"track chain solver: {len(res) - len(fails)}/{len(res)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
