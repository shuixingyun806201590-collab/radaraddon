#!/usr/bin/env python3
"""GT-1 巨型履带（模块化）检查：
- 环带：art/track/giant.py 的几种摆法（标准 / 前高 / 长排 / 高驱动）× 负重轮随机抬高，geometry.loop（Python）= 生产 TrackLoop.ofCircles（Java）：
  环长与沿环 64 个点逐值一致；
- 常量：GiantKind / GiantGeom / WheelKind.TRACK_GIANT 与 giant.py 同值；
- 资源：网格 json（assets/radaraddon/giant_track，四边形 + 逐顶点 uv）、贴图（像素阴影）、物品图标、方块状态、物品模型、战利品表（只根格掉）、语言键；
- GT-1 R1 损伤接线（源码契约）：巨型部件格算履带格（中弹 / 射流转 GiantArmor、爆炸 / CBC 弹丸永远护住）、负重轮物理标志、扳手修理（协议 7）、
  测试指令、甩到地上的实体注册与渲染、耐打倍数与 TrackDamage 同一套伤害。
- GT-1 R3 放置 / VS 碰撞格 / 接地外形（生产纯类 GiantSnap / GiantKind / GiantShoe，Java 直接调）：4 个朝向 × 从车尾往前 / 从车头往后接整条
  标准摆法，部件不重叠、沿履带无缝、横向对齐、高度标准；悬挂叠 / 负重轮塞下面；前后端判定；不接着摆横向居中；进 VS 碰撞的格离负重轮底 ≥ 2 格
  （1 格台阶 + 1 格余量），贴地两排一律不进；接地外形端轮圆 / 平段 / 越障高度、端轮打掉那头不连。物理（爬台阶 / 梯田坡）在 test_track_giant_sim.py。
用法：python tools/ai/test_track_giant.py [--jdk <JDK 目录>]
"""
import importlib.util
import json
import math
import os
import random
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ART = ROOT / "art/track"
SRC = ROOT / "src/main/java/com/yourname/radaraddon/vehicle/wheel"
RES = ROOT / "src/main/resources"
results = []


def check(ok, label):
    results.append((bool(ok), label))


def load(name, path):
    sys.path.insert(0, str(path.parent))
    spec = importlib.util.spec_from_file_location(name, path)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class GiantLoopCheck {
  public static void main(String[] a) throws Exception {
    for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(a[0]))) {
      String[] f = line.trim().split(" ");
      int n = Integer.parseInt(f[0]);
      double[] z = new double[n], y = new double[n], r = new double[n];
      for (int i = 0; i < n; i++) { z[i] = Double.parseDouble(f[1 + 3 * i]); y[i] = Double.parseDouble(f[2 + 3 * i]); r[i] = Double.parseDouble(f[3 + 3 * i]); }
      TrackLoop lp = TrackLoop.ofCircles(z, y, r);
      StringBuilder sb = new StringBuilder("L " + lp.length);
      double[] o = new double[4];
      for (int k = 0; k < 64; k++) {
        lp.point(lp.length * k / 64.0, o);
        sb.append(" ").append(o[0]).append(" ").append(o[1]);
      }
      System.out.println(sb);
    }
  }
}
"""


def py_point(els, total, s):
    s %= total
    e = els[-1]
    for x in els:
        if x[1] <= s < x[1] + x[2]:
            e = x
            break
    u = min(max(s - e[1], 0.0), e[2])
    if e[0] == "seg":
        return e[4] + e[6] * u, e[3] + e[5] * u
    a = e[6] + u / e[5]
    return e[4] + e[5] * math.sin(a), e[3] + e[5] * math.cos(a)


def loop_checks(G, GT, jdk):
    rnd = random.Random(1113)
    cases = []
    for name in GT.LAYOUTS:
        lay = GT.layout(name)
        base = sorted([list(c) for c in lay["circles"]], key=lambda c: c[0])
        for trial in range(6):
            cs = [c[:] for c in base]
            if trial:
                for c in cs:
                    if c[3] == "road":
                        c[1] += rnd.uniform(-3.0, 5.0)   # 负重轮随减震上下（−静载下垂 .. +压缩）
            cases.append(cs)
    want = []
    for cs in cases:
        lp = G.loop([(c[0], c[1], c[2], c[3], i) for i, c in enumerate(cs)])
        pts = [py_point(lp["els"], lp["len"], lp["len"] * k / 64.0) for k in range(64)]
        want.append((lp["len"], pts))
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for GT-1 loop checks")
        return
    java = str(Path(javac).with_name("java" + suffix))
    tta = load("tta", ROOT / "tools/ai/test_track_assets.py")
    with tempfile.TemporaryDirectory(prefix="radar-track-giant-") as folder:
        h = Path(folder) / "GiantLoopCheck.java"
        h.write_text(HARNESS, encoding="utf-8")
        cfg = Path(folder) / "cases.txt"
        cfg.write_text("\n".join(f"{len(cs)} " + " ".join(f"{c[0]!r} {c[1]!r} {c[2]!r}" for c in cs) for cs in cases) + "\n", encoding="utf-8")
        src = [SRC / f"{x}.java" for x in tta.PURE]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(h)], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "GT-1 TrackLoop 编译：" + r.stderr[-600:])
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.GiantLoopCheck", str(cfg)],
                             check=True, capture_output=True, text=True).stdout.splitlines()
    worst, bad = 0.0, 0
    for (plen, pts), line in zip(want, out):
        v = [float(x) for x in line.split()[1:]]
        if len(v) != 1 + 128:
            bad += 1
            continue
        worst = max(worst, abs(v[0] - plen), *(abs(v[1 + 2 * k] - pts[k][0]) + abs(v[2 + 2 * k] - pts[k][1]) for k in range(64)))
    check(bad == 0 and len(out) == len(want) and worst < 1e-6,
          f"GT-1 环带 TrackLoop.ofCircles = geometry.loop（{len(want)} 排 × 64 点，最大差 {worst:.2e}）")


PLACE = r"""
package com.yourname.radaraddon.vehicle.wheel;
import java.util.*;
public class GiantPlaceCheck {
  static int bad = 0;
  static void ok(boolean c, String label) { System.out.println((c ? "OK " : "BAD ") + label); if (!c) bad++; }
  static final int[][] DIRS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};   // 北 东 南 西（Direction.getStepX / getStepZ）
  static final String[] DN = {"N", "E", "S", "W"};
  static String key(int[] p) { return p[0] + "," + p[1] + "," + p[2]; }
  static int dot(int[] p, int fx, int fz) { return p[0] * fx + p[2] * fz; }
  /** 一件部件：种类 + 根格。 */
  static final class Part { final GiantKind k; final int[] r; Part(GiantKind k, int[] r) { this.k = k; this.r = r; } }
  static List<int[]> cells(Part q, int fx, int fz) {
    List<int[]> out = new ArrayList<>();
    for (int i = 0; i < q.k.parts(); i++) { int[] o = GiantSnap.offset(q.k, fx, fz, i); out.add(new int[]{q.r[0] + o[0], q.r[1] + o[1], q.r[2] + o[2], i}); }
    return out;
  }
  /** 从车尾主动轮往前接：主动轮 → 负重轮 × n → 诱导轮，每只负重轮上叠悬挂。 */
  static List<Part> forward(int fx, int fz, int n) {
    List<Part> ps = new ArrayList<>();
    Part prev = new Part(GiantKind.SPROCKET, new int[]{0, 1, 0});
    ps.add(prev);
    for (int i = 0; i <= n; i++) {
      GiantKind k = i < n ? GiantKind.ROAD : GiantKind.IDLER;
      Part q = new Part(k, GiantSnap.along(prev.k, fx, fz, prev.r[0], prev.r[1], prev.r[2], true, k));
      ps.add(q);
      if (k == GiantKind.ROAD) ps.add(new Part(GiantKind.SUSP, GiantSnap.stack(GiantKind.ROAD, q.r[0], q.r[1], q.r[2], GiantKind.SUSP)));
      prev = q;
    }
    return ps;
  }
  /** 从车头诱导轮往后接（点各件的后端面）：同一条履带。 */
  static List<Part> backward(int fx, int fz, int n, int[] idlerRoot) {
    List<Part> ps = new ArrayList<>();
    Part prev = new Part(GiantKind.IDLER, idlerRoot);
    ps.add(prev);
    for (int i = 0; i <= n; i++) {
      GiantKind k = i < n ? GiantKind.ROAD : GiantKind.SPROCKET;
      Part q = new Part(k, GiantSnap.along(prev.k, fx, fz, prev.r[0], prev.r[1], prev.r[2], false, k));
      ps.add(q);
      if (k == GiantKind.ROAD) ps.add(new Part(GiantKind.SUSP, GiantSnap.stack(GiantKind.ROAD, q.r[0], q.r[1], q.r[2], GiantKind.SUSP)));
      prev = q;
    }
    return ps;
  }
  static Set<String> sig(List<Part> ps) { Set<String> s = new TreeSet<>(); for (Part q : ps) s.add(q.k + "@" + key(q.r)); return s; }

  public static void main(String[] a) {
    // 1 部件格偏移：根格 = 第 0 格、各格不同、a 沿朝向 / b 向上 / c 沿朝向顺时针那侧（北 → 东）
    for (int d = 0; d < 4; d++) {
      int fx = DIRS[d][0], fz = DIRS[d][1];
      for (GiantKind k : GiantKind.values()) {
        Set<String> seen = new HashSet<>();
        boolean form = true;
        for (int i = 0; i < k.parts(); i++) {
          int[] o = GiantSnap.offset(k, fx, fz, i);
          seen.add(key(o));
          int lx = -fz, lz = fx;
          form &= o[0] == fx * k.a(i) + lx * k.c(i) && o[1] == k.b(i) && o[2] == fz * k.a(i) + lz * k.c(i);
        }
        ok(seen.size() == k.parts() && key(GiantSnap.offset(k, fx, fz, 0)).equals("0,0,0") && form, "offset " + DN[d] + " " + k + "：格数 / 根格 / a·b·c 方向");
      }
    }
    int[] eastOfNorth = GiantSnap.offset(GiantKind.ROAD, 0, -1, GiantKind.ROAD.part(0, 0, 1));
    ok(eastOfNorth[0] == 1 && eastOfNorth[2] == 0, "朝北时宽度方向 = 东（同 Direction.getClockWise）");

    int n = 5;
    for (int d = 0; d < 4; d++) {
      int fx = DIRS[d][0], fz = DIRS[d][1], lx = -fz, lz = fx;
      List<Part> ps = forward(fx, fz, n);
      // 2 不重叠
      Map<String, Integer> occ = new HashMap<>();
      boolean overlap = false;
      for (int qi = 0; qi < ps.size(); qi++) for (int[] c : cells(ps.get(qi), fx, fz)) overlap |= occ.put(key(c), qi) != null;
      ok(!overlap, DN[d] + " 整条标准摆法（主动轮 + 5 负重轮 + 5 悬挂 + 诱导轮）部件不重叠");
      // 3 沿履带无缝、横向对齐、高度标准
      boolean seam = true, lat = true, hgt = true;
      int lat0 = ps.get(0).r[0] * lx + ps.get(0).r[2] * lz;
      Part prev = null;
      for (Part q : ps) {
        lat &= q.r[0] * lx + q.r[2] * lz == lat0;
        int want = q.k == GiantKind.ROAD ? 0 : q.k == GiantKind.SUSP ? 2 : 1;
        hgt &= q.r[1] == want;
        if (q.k == GiantKind.SUSP) continue;
        if (prev != null) seam &= dot(q.r, fx, fz) == dot(prev.r, fx, fz) + prev.k.along;
        prev = q;
      }
      ok(seam, DN[d] + " 沿履带一件接一件、没有缝也没有重叠");
      ok(lat, DN[d] + " 所有部件横向对齐（同一列 4 格宽）");
      ok(hgt, DN[d] + " 高度标准：负重轮底 0、主动轮 / 诱导轮 1、悬挂 2");
      // 4 从车头往后接 = 同一条
      Part idler = ps.get(ps.size() - 1);
      ok(sig(backward(fx, fz, n, idler.r)).equals(sig(ps)), DN[d] + " 从诱导轮往后接（点后端面）= 从主动轮往前接的同一条");
      // 5 悬挂行接悬挂 = 下一只负重轮上面；负重轮塞悬挂下面 = 原负重轮
      Part r1 = ps.get(1), s1 = ps.get(2), r2 = ps.get(3);
      ok(key(GiantSnap.along(GiantKind.SUSP, fx, fz, s1.r[0], s1.r[1], s1.r[2], true, GiantKind.SUSP))
          .equals(key(GiantSnap.stack(GiantKind.ROAD, r2.r[0], r2.r[1], r2.r[2], GiantKind.SUSP))), DN[d] + " 悬挂往前接悬挂 = 正好在下一只负重轮上");
      ok(key(GiantSnap.stack(GiantKind.SUSP, s1.r[0], s1.r[1], s1.r[2], GiantKind.ROAD)).equals(key(r1.r)), DN[d] + " 拿负重轮点悬挂 = 塞回它下面那只负重轮的位置");
      ok(key(GiantSnap.along(GiantKind.SUSP, fx, fz, s1.r[0], s1.r[1], s1.r[2], true, GiantKind.ROAD)).equals(key(r2.r)), DN[d] + " 拿负重轮点悬挂前端 = 下一只负重轮的位置");
      ok(GiantSnap.stack(GiantKind.ROAD, 0, 0, 0, GiantKind.ROAD) == null && GiantSnap.stack(GiantKind.IDLER, 0, 0, 0, GiantKind.SUSP) == null,
          DN[d] + " 只有悬挂 / 负重轮互相叠，别的组合不叠");
      // 6 不接着摆：点的那格 = 第 0 排、第 0 层、宽度第 CENTRE_C 格
      int[] c = {7, 70, -3};
      int[] root = GiantSnap.free(c[0], c[1], c[2], fx, fz);
      for (GiantKind k : GiantKind.values()) {
        int[] o = GiantSnap.offset(k, fx, fz, k.part(0, 0, GiantSnap.CENTRE_C));
        ok(root[0] + o[0] == c[0] && root[1] + o[1] == c[1] && root[2] + o[2] == c[2], DN[d] + " " + k + " 不接着摆：点的那格在第 0 排、横向居中");
      }
      // 7 VS 碰撞格：进碰撞的格离负重轮底 ≥ 2 格，低于 2 格的一律不进；悬挂 / 端轮各留有碰撞格
      boolean high = true, low = true;
      Set<GiantKind> solid = EnumSet.noneOf(GiantKind.class);
      for (Part q : ps) for (int[] cc : cells(q, fx, fz)) {
        boolean sh = !q.k.noShipCollision(cc[3]);
        if (sh) { solid.add(q.k); high &= cc[1] >= 2; } else low &= true;
        if (cc[1] < 2) low &= !sh;
      }
      ok(high && low, DN[d] + " 进 VS 碰撞的巨型格底都 ≥ 负重轮底 + 2 格（1 格台阶上还有 1 格余量），底 < 2 格的都不进");
      ok(solid.containsAll(EnumSet.of(GiantKind.SUSP, GiantKind.IDLER, GiantKind.SPROCKET)) && !solid.contains(GiantKind.ROAD),
          DN[d] + " 悬挂 / 诱导轮 / 主动轮仍有 VS 碰撞格（侧面挡墙），负重轮整格不进");
    }
    // 8 前后端：点前 / 后端面就是那头；侧面 / 顶面按点中位置过半
    ok(GiantSnap.front(true, false, 0.0) && !GiantSnap.front(false, true, 1.0) && !GiantSnap.front(false, false, 0.49) && GiantSnap.front(false, false, 0.5),
        "前后端判定：端面优先，侧面按点中位置过半");
    boolean rows = true;
    for (GiantKind k : GiantKind.values()) for (int r = 0; r < k.along; r++) {
      double inCell = GiantSnap.frac(r + 0.5, true, r, k), byRow = GiantSnap.frac(0.0, false, r, k);
      rows &= Math.abs(inCell - byRow) < 1e-12 && (GiantSnap.front(false, false, inCell) == (2 * r + 1 >= k.along));
    }
    ok(rows, "点中某排中间 = 按那排算（VS 给世界坐标时的退路一致）；前半排接前头、后半排接后头");

    // 9 接地外形（GiantShoe）：标准摆法（同 test_track_giant_sim）
    GiantKind[] ks = new GiantKind[2 + 2 * n]; int[] al = new int[ks.length], y = new int[ks.length];
    int m = 0;
    ks[m] = GiantKind.IDLER; al[m] = 0; y[m++] = 1;
    for (int i = 0; i < n; i++) { ks[m] = GiantKind.ROAD; al[m] = 3 + 2 * i; y[m++] = 0; }
    ks[m] = GiantKind.SPROCKET; al[m] = 3 + 2 * n; y[m++] = 1;
    for (int i = 0; i < n; i++) { ks[m] = GiantKind.SUSP; al[m] = 3 + 2 * i; y[m++] = 2; }
    WheelKind wk = WheelKind.TRACK_GIANT;
    boolean[] none = new boolean[ks.length];
    GiantShoe fr = GiantShoe.of(ks, al, y, none, 1, wk), mid = GiantShoe.of(ks, al, y, none, 3, wk), rear = GiantShoe.of(ks, al, y, none, n, wk);
    double endR = (GiantKind.IDLER.beltR() + GiantGeom.T / 2.0) / 16.0, sc = wk.sag * wk.travel;
    int fl = fr.shoe.length / 3;
    ok(fr.shoe[3 * (fl - 1)] > 0 && Math.abs(fr.shoe[3 * (fl - 1) + 2] - endR) < 1e-9 && Math.abs(fr.caps[fl - 1] - sc) < 1e-12,
        "最前负重轮外形连诱导轮圆（车头、半径 = 端轮外缘、只压到静载）");
    ok(Math.abs(fr.shoe[3 * (fl - 1)] - 2.5) < 1e-9 && Math.abs(fr.shoe[3 * (fl - 1) + 1] - 1.5) < 1e-9, "诱导轮圆心在最前负重轮中心前 2.5 m、高 1.5 m（标准摆法：离地 2.5 m）");
    ok(rear.shoe[0] < 0 && Math.abs(rear.shoe[2] - endR) < 1e-9, "最后负重轮外形连主动轮圆（车尾）");
    ok(mid.shoe.length == 6 && mid.shoe[0] == -GiantShoe.SHOE_FLAT && mid.shoe[3] == GiantShoe.SHOE_FLAT && mid.caps[0] == wk.travel,
        "中间负重轮 = ±0.5 m 平段两个圆、能压满行程");
    boolean sorted = true;
    for (GiantShoe g : new GiantShoe[]{fr, mid, rear}) for (int j = 1; j < g.shoe.length / 3; j++) sorted &= g.shoe[3 * j] > g.shoe[3 * (j - 1)];
    ok(sorted, "外形圆按从车尾到车头排（WheelGround.withShoe 要求）");
    double climb = Math.min(GiantShoe.CLIMB_MAX, TrackPose.CLIMB_GAIN * 2.5);
    ok(Math.abs(fr.climbFwd - climb) < 1e-9 && Math.abs(fr.climbBack - climb) < 1e-9 && Math.abs(mid.climbFwd - climb) < 1e-9,
        "越障高度 = 0.9 × 端轮中心离地 2.5 m = 2.25 格（整条、前进 / 倒车）");
    ok(fr.reach >= fr.shoe[3 * (fl - 1)] + endR - 1e-9, "地形条带采到诱导轮圆最前缘");
    boolean[] goneIdler = new boolean[ks.length]; goneIdler[0] = true;
    GiantShoe fg = GiantShoe.of(ks, al, y, goneIdler, 1, wk);
    ok(fg.shoe[3 * (fg.shoe.length / 3 - 1)] <= GiantShoe.SHOE_FLAT + 1e-12 && fg.climbFwd == WheelTuning.STEP_ASSIST_MAX && fg.climbBack == climb,
        "诱导轮打掉：最前负重轮不连它、前进越障退回 1 格（倒车照旧）");
    GiantShoe rd = GiantShoe.of(ks, al, y, none, -1, wk), notRoad = GiantShoe.of(ks, al, y, none, 0, wk);
    ok(rd.shoe == null && notRoad.shoe == null && rd.reach == wk.radius && rd.climbFwd == WheelTuning.STEP_ASSIST_MAX, "不在摆法里 / 不是负重轮 = 圆轮");
    // 10 负重轮打坏 = 方块底托着（GiantShoe.skid）：三个圆 −0.5 / 0 / +0.5、半径 = 接地半径、只能压到静载；静载时圆底 = 部件方块底
    GiantShoe sk = GiantShoe.skid(wk);
    boolean skOk = sk.shoe.length == 9 && sk.caps.length == 3;
    for (int j = 0; skOk && j < 3; j++) skOk = Math.abs(sk.shoe[3 * j] - (j - 1) * GiantShoe.SHOE_FLAT) < 1e-12 && sk.shoe[3 * j + 1] == 0.0
        && sk.shoe[3 * j + 2] == wk.radius && Math.abs(sk.caps[j] - wk.sag * wk.travel) < 1e-12;
    ok(skOk, "负重轮打坏：外形 = 整段平底三个圆、减震只能压到静载（不是纯硬底：纯硬底一侧全坏时车身弹跳）");
    double staticHub = wk.anchorY - wk.travel + wk.sag * wk.travel;
    ok(Math.abs(staticHub - wk.radius) < 1e-9 && Math.abs(staticHub - 1.0) < 1e-9, "负重轮打坏：压到静载时圆底 = 部件方块底（轮心在部件底上 1 格、半径 1 格）");
    // 11 推平软方块（TrackFoliage）：树叶硬度是原版 float 0.2f（变 double 0.2000000030）也算软；玻璃 0.3、天然地形、方块实体、受保护的不算
    TrackCrushBlock leaf = TrackCrushBlock.of((double) 0.2f, 1), glass = TrackCrushBlock.of(0.3, 1), dirt = TrackCrushBlock.of(0.2, 1, true);
    TrackCrushBlock nest = new TrackCrushBlock(true, false, false, false, true, true, 0.3, 1, false, false);
    TrackCrushBlock guarded = new TrackCrushBlock(true, false, false, false, false, true, 0.2, 1, false, true);
    ok(TrackFoliage.soft(leaf) && !TrackFoliage.soft(glass) && !TrackFoliage.soft(dirt) && !TrackFoliage.soft(nest) && !TrackFoliage.soft(guarded),
        "推平软方块：树叶（0.2f）算，玻璃 / 天然地形 / 方块实体 / 保护区不算");
    ok(TrackFoliage.ahead(0.3) == 0.0 && TrackFoliage.ahead(5.0) > TrackFoliage.AHEAD_BASE && TrackFoliage.ahead(100.0) == TrackFoliage.AHEAD_MAX,
        "推平软方块：停着只拆贴着的，开起来往前扫、封顶");
    TrackCrushWorld allLeaves = new TrackCrushWorld() {
      public boolean loaded(int x, int y, int z) { return true; }
      public boolean solid(int x, int y, int z) { return true; }
      public double top(int x, int y, int z) { return 1.0; }
      public TrackCrushBlock block(int x, int y, int z, int thick) { return leaf; }
    };
    WheelBodyState still = new WheelBodyState(new WheelVec(0.5, 64.0, 0.5), new WheelVec(0.5, 64.0, 0.5), WheelFrame.IDENTITY, WheelVec.ZERO, WheelVec.ZERO, 1000.0);
    int[] noBlocks = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    int[] huge = {-4000, 0, -4000, 4000, 255, 4000};
    java.util.List<int[]> one = TrackFoliage.cells(allLeaves, new int[]{0, 64, 0, 0, 64, 0}, 1, 0, still);
    ok(TrackFoliage.cells(allLeaves, noBlocks, 1, 0, still).isEmpty() && TrackFoliage.cells(allLeaves, huge, 1, 0, still).isEmpty()
        && !one.isEmpty() && one.size() <= TrackFoliage.MAX_PER_TICK,
        "推平软方块：船形没方块 / 外框过大不扫（不在主线程扫一大片）；正常船形贴着的树叶拆、每 tick 封顶");
    // 12 碾压补速度四参：往前补不把重心补过 target；减速照原式
    double up3 = TrackCrush.restore(7.62, 0.19, 7.66), up4 = TrackCrush.restore(7.62, 0.19, 7.66, 2.69);
    ok(Math.abs(up3 - 7.43) < 1e-9 && Math.abs(up4 - (7.62 - 2.69)) < 1e-9 && TrackCrush.restore(2.0, 3.0, 3.0, 3.0) == TrackCrush.restore(2.0, 3.0, 3.0),
        "碾压补速度：接触点被顶住、重心还在走时只补到 target（三参会多补 " + String.format("%.2f", 2.69 + up3 - 7.62) + " m/s）；减速同三参");
    // 13 GT-1 R4 推倒树：树干（#logs）/ 天然蜂巢（带方块实体）碰到车身盒整棵推倒（连同上下连续的树干）；箱子、保护区、天然地形不算；往前扫的那段不推树
    TrackCrushBlock log = new TrackCrushBlock(true, false, false, false, false, true, 2.0, 1, false, false, true);
    TrackCrushBlock beeNest = new TrackCrushBlock(true, false, false, false, true, true, 0.3, 1, false, false, true);
    TrackCrushBlock chest = new TrackCrushBlock(true, false, false, false, true, true, 2.5, 1, false, false);
    TrackCrushBlock guardedLog = new TrackCrushBlock(true, false, false, false, false, true, 2.0, 1, false, true, true);
    ok(TrackFoliage.trunk(log) && TrackFoliage.trunk(beeNest) && !TrackFoliage.trunk(chest) && !TrackFoliage.trunk(guardedLog) && !TrackFoliage.trunk(dirt)
        && !TrackFoliage.trunk(leaf) && !new TrackCrushBlock(true, false, false, false, false, true, 1.5, 1, false, false).tree(),
        "推倒树：树干 / 天然蜂巢算，箱子（方块实体）/ 保护区 / 天然地形 / 树叶不算（树叶走软方块）；原十项构造 = 不是树");
    // 车身 1 格（船坞 (0,64,0)，位姿同世界）；x = 1 那一列 y 60–75 是树干（碰着车身盒）、x = 3 那一列（车身盒外、在往前扫的那段里）也是树干
    TrackCrushWorld forest = new TrackCrushWorld() {
      boolean trunkAt(int x, int y, int z) { return z == 0 && (x == 1 || x == 3) && y >= 60 && y <= 75; }
      public boolean loaded(int x, int y, int z) { return true; }
      public boolean solid(int x, int y, int z) { return trunkAt(x, y, z); }
      public double top(int x, int y, int z) { return trunkAt(x, y, z) ? 1.0 : 0.0; }
      public TrackCrushBlock block(int x, int y, int z, int thick) { return trunkAt(x, y, z) ? log : new TrackCrushBlock(true, false, true, false, false, false, 0.0, 1, false, false); }
    };
    WheelBodyState moving = new WheelBodyState(new WheelVec(0.5, 64.5, 0.5), new WheelVec(0.5, 64.5, 0.5), WheelFrame.IDENTITY, new WheelVec(5.0, 0, 0), WheelVec.ZERO, 1000.0);
    java.util.List<int[]> felled = TrackFoliage.cells(forest, new int[]{0, 64, 0, 0, 64, 0}, 1, 0, moving);
    boolean col1 = felled.size() == 16, none3 = true;
    for (int[] c : felled) { col1 &= c[0] == 1 && c[2] == 0; none3 &= c[0] != 3; }
    ok(col1 && none3, "推倒树：碰着车身盒的那棵整根推倒（16 格，上下连续的树干一起）；只在往前扫那段里的树不提前推（照碾压规则）");
    // 14 GT-1 R4 条带开头一段没地面（陡坎外）：那段不算埋进地里（原来按第一个有地面的采样点水平延伸，接地点落在世界原点、满压缩）
    double[] hs = new double[33];
    for (int i = 0; i < hs.length; i++) hs[i] = i < 20 ? Double.NaN : 70.0;
    WheelGround cliff = new WheelGround(0, 0, 0, -1, -4.0, hs, 0L, new double[]{-0.5, 0.0, 1.0, 0.5, 0.0, 1.0}, null, 0.0, new double[]{0.5, 0.5});
    WheelContact over = cliff.contact(new WheelVec(0.5, 66.0, 0.0), new WheelVec(0, -1, 0), new WheelVec(0, 0, -1), 0.5, 1.0);
    WheelGround tail = new WheelGround(0, 0, 0, -1, -4.0, hs, 0L, null);
    ok(cliff.heightAt(0.0) == Double.NEGATIVE_INFINITY && tail.heightAt(-5.0) == Double.NEGATIVE_INFINITY && tail.heightAt(5.0) == 70.0 && tail.heightAt(10.0) == 70.0
        && !over.hit(),
        "条带开头一段没地面：那段高度 −∞（不按第一个有地面的点延伸），悬在陡坎外的外形不接地（原来接地点在世界原点、满压缩）");
    System.out.println("END " + bad);
  }
}
"""


def place_checks(jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for GT-1 R3 placement checks")
        return
    java = str(Path(javac).with_name("java" + suffix))
    tta = load("tta", ROOT / "tools/ai/test_track_assets.py")
    # GiantGeom 带 Minecraft 引用：只把 GiantKind / GiantShoe 要的履带板厚 T 抄成桩（值从源码读）
    t = re.search(r"static final double T = ([0-9.]+)", (SRC / "GiantGeom.java").read_text(encoding="utf-8")).group(1)
    with tempfile.TemporaryDirectory(prefix="radar-giant-place-") as folder:
        stub = Path(folder) / "GiantGeom.java"
        stub.write_text("package com.yourname.radaraddon.vehicle.wheel;\nfinal class GiantGeom {\n static final double T = %s;\n}\n" % t, encoding="utf-8")
        h = Path(folder) / "GiantPlaceCheck.java"
        h.write_text(PLACE, encoding="utf-8")
        names = list(dict.fromkeys(list(tta.PURE) + ["GiantKind", "GiantSnap", "GiantShoe", "TrackFoliage", "WheelBodyState", "TrackCrush",
                                                     "TrackCrushTier", "TrackCrushBlock", "TrackCrushVerdict", "TrackCrushWorld", "TrackCrushCandidate",
                                                     "WheelGround", "WheelContact", "WheelHeightProbe", "WheelColumnMemo"]))
        src = [SRC / f"{x}.java" for x in names]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(stub), str(h)], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "GT-1 R3 放置检查编译：" + r.stderr[-800:])
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.GiantPlaceCheck"], capture_output=True, text=True).stdout.splitlines()
    end = [l for l in out if l.startswith("END ")]
    check(bool(end), "GT-1 R3 放置检查跑完")
    for l in out:
        if l.startswith("OK "):
            check(True, "GT-1 R3 " + l[3:])
        elif l.startswith("BAD "):
            check(False, "GT-1 R3 " + l[4:])
    # 生产接线（源码契约）：放置一律走算好的根格 / 朝向；预览与服务端同一个 plan；VS 碰撞格注册
    rd = lambda n: (SRC / f"{n}.java").read_text(encoding="utf-8")
    item, pl, parts = rd("GiantPartItem"), rd("GiantPlacement"), rd("GiantParts")
    prev = (ROOT / "src/main/java/com/yourname/radaraddon/client/GiantPlacePreview.java").read_text(encoding="utf-8")
    mod = (ROOT / "src/main/java/com/yourname/radaraddon/RadarAddonMod.java").read_text(encoding="utf-8")
    check("GiantPlacement.plan(ctx, kind)" in item and "new GiantPlaceContext(ctx, plan)" in item and "if (!plan.fits)" in item,
          "GT-1 R3 服务端放置：同一个 plan，框红不放，一律按算好的根格 / 朝向放")
    check("GiantPlacement.plan(new BlockPlaceContext(mc.player, hand, stack, hit), kind)" in prev, "GT-1 R3 预览框用同一份放置上下文、同一个 plan")
    check("VsPhysics.directionToLocal" in pl and "VsPhysics.shipAt(ctx.getLevel(), ctx.getClickedPos())" in pl, "GT-1 R3 不接着摆时朝向按船坐标定")
    check("GiantSnap.offset" in parts, "GT-1 R3 GiantParts.partPos 用 GiantSnap.offset（离线检查的同一份）")
    check("gk.noShipCollision(" in mod and "registerBlockMass(\"track_giant_\"" in mod, "GT-1 R3 巨型部件 VS 碰撞格经方块信息提供器注册")
    check("getAir()" in (ROOT / "src/main/java/com/yourname/radaraddon/vs2/VsBlockMass.java").read_text(encoding="utf-8"), "GT-1 R3 VsBlockMass 命中格给 VS 空气类型")
    road = rd("GiantRoadBlockEntity")
    check("if (gone) f = (f & ~WheelCommand.TRACK_LOST) | WheelCommand.TRACK_NO_DRIVE;" in road and "if (destroyed) return SKID;" in road,
          "GT-1 R3 负重轮打坏：不驱动、仍接地（方块底托着，GiantShoe.skid），不再 TRACK_LOST 不接地")
    check("mc.player.getMainHandItem().isEmpty() && GiantPlacement.kindOf(mc.player.getOffhandItem()) != null" in prev,
          "GT-1 R3 预览框只画右键真会放的那只手（主手拿别的东西时不画副手的框）")
    samp = rd("TrackHullSampler")
    ind = (ROOT / "src/main/java/com/yourname/radaraddon/vs2/VsWheelInducer.java").read_text(encoding="utf-8")
    svc = rd("TrackCrushService")
    check("ind.giantTrack()" in samp and "TrackFoliage.cells(new TrackCrushLevel(sl), shape.extent, shape.fx, shape.fz, pose)" in samp
          and "sl.destroyBlock(new BlockPos(c[0], c[1], c[2]), false)" in samp and "giantTrack = hasGiantTrack(specs);" in ind,
          "GT-1 R3 主线程推平软方块：只给装着巨型履带的车，拆法同碾压（不掉落）")
    check("TrackCrush.restore(imp[5], v.x * dx + v.z * dz, imp[6], com == null ? Double.NaN : com.x * dx + com.z * dz)" in svc,
          "GT-1 R3 碾压补速度给重心速度（四参，不越补越快）")
    lvl, plan, solver, tun = rd("TrackCrushLevel"), rd("TrackCrushPlan"), rd("WheelVehicleSolver"), rd("WheelTuning")
    check("if (c.giant() && v.count() > 0 && up[v.count() - 1].tree()) fell(" in plan
          and "if (!part.tree() ||" in plan and "if (!up.tree() ||" in plan,
          "GT-1 R3 巨型档仅延伸连续立木，同硬度建筑与楼板不能整列直删")
    check("st.is(BlockTags.LOGS) || st.is(Blocks.BEE_NEST)" in lvl, "GT-1 R4 树 = 原版 #logs + 天然蜂巢（TrackCrushLevel 读世界）")
    check("if (!base.terrain() || TrackCrush.eligible(base, TrackCrushTier.GIANT)) {" in plan,
          "GT-1 R4 巨型档：墙脚是碾不动的天然地形的那几列是地面，不否决整段（不补速度）")
    check("if (specs[i].kind() == WheelKind.TRACK_GIANT && g < 0 && -WheelTuning.HARD_BETA * g > WheelTuning.HARD_PUSH_MAX * dt)" in solver
          and "need = WheelTuning.HARD_PUSH_MAX * dt + vn * dt;" in solver and "HARD_PUSH_MAX = 1.0;" in tun,
          "GT-1 R4 巨型履带硬接触推出已压进深度封 1 m/s（其他车轮逐位同原式）")
    for n in ("GiantSnap", "GiantShoe", "TrackFoliage"):
        body = rd(n)
        check("import net.minecraft" not in body and not re.search(r"^\s+(public |private |protected )?(static )?(final )?(class|record|enum) ", body, re.M),
              f"{n} 纯类（不碰 Minecraft）、无嵌套类型")


def const_checks(GT):
    kind = (SRC / "GiantKind.java").read_text(encoding="utf-8")
    geom = (SRC / "GiantGeom.java").read_text(encoding="utf-8")
    wk = (SRC / "WheelKind.java").read_text(encoding="utf-8")
    foot = {k: tuple(map(int, m)) for k, *m in re.findall(r'(\w+)\("\w+", (\d), (\d), [\d.]+\)', kind)}
    check(foot == {"SPROCKET": GT.FOOT["sprocket"], "IDLER": GT.FOOT["idler"], "ROAD": GT.FOOT["road"], "SUSP": GT.FOOT["susp"]},
          f"GiantKind 占格 = giant.py FOOT（{foot}）")
    check(re.search(r"T = 4\.0, PITCH = 8\.0", geom) and GT.T == 4.0 and GT.PITCH == 8.0, "GiantGeom 板厚 / 节距 = giant.py")
    m = re.search(r'TRACK_GIANT\("track_g", ([\d.]+), ([\d.]+), ([\d.]+),', wk)
    check(m and float(m.group(1)) * 16 == GT.ROAD_R + GT.T / 2, "WheelKind.TRACK_GIANT 半径 = 负重轮履带中线 + 半板厚（1 格）")
    check(m and re.search(r"STATIC_COMP = ([\d.]+) \* ([\d.]+)", geom).groups() == (m.group(2), m.group(3)), "GiantGeom.STATIC_COMP = 行程 × sag")
    check("|| this == TRACK_GIANT" in wk, "TRACK_GIANT 算履带（isTrack）")


def resource_checks(GT):
    meshes = GT.meshes()
    for name, cubes in meshes.items():
        p = RES / f"assets/radaraddon/giant_track/{name}.json"
        ok = p.is_file()
        if ok:
            d = json.loads(p.read_text(encoding="utf-8"))
            q = d["quads"]
            ok = len(q) == 23 * 6 * len(cubes) and d["tex"] == [256, d["tex"][1]] and all(0.0 <= q[k * 23 + c * 5 + j] <= 1.0
                                                                                        for k in range(len(q) // 23) for c in range(4) for j in (3, 4))
        check(ok, f"网格 {name}.json（{len(cubes)} 块 × 6 面，uv 在贴图集里，giant.py 导出一致）")
    check((RES / "assets/radaraddon/textures/block/giant_track.png").is_file(), "贴图 giant_track.png")
    en = json.loads((RES / "assets/radaraddon/lang/en_us.json").read_text(encoding="utf-8"))
    zh = json.loads((RES / "assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))
    for n in ("sprocket", "idler", "road", "suspension"):
        b = f"track_giant_{n}"
        check((RES / f"assets/radaraddon/textures/item/{b}.png").is_file(), f"{b} 物品图标")
        check((RES / f"assets/radaraddon/blockstates/{b}.json").is_file() and (RES / f"assets/radaraddon/models/item/{b}.json").is_file(),
              f"{b} 方块状态 / 物品模型")
        loot = RES / f"data/radaraddon/loot_tables/blocks/{b}.json"
        check(loot.is_file() and '"part": "0"' in loot.read_text(encoding="utf-8"), f"{b} 战利品表只根格掉")
        check(f"block.radaraddon.{b}" in en and f"block.radaraddon.{b}" in zh, f"{b} 语言键")
    check("radaraddon.track.giant.no_room" in en and "radaraddon.track.giant.no_room" in zh, "放不下提示语言键")
    mod = (ROOT / "src/main/java/com/yourname/radaraddon/RadarAddonMod.java").read_text(encoding="utf-8")
    check(all(f'"track_giant_{n}"' in mod for n in ("sprocket", "idler", "road", "suspension")) and "TRACK_GIANT_PART_BE" in mod,
          "注册方块 / 物品 / 方块实体")
    setup = (ROOT / "src/main/java/com/yourname/radaraddon/client/screen/ClientSetup.java").read_text(encoding="utf-8")
    check(setup.count("GiantTrackRenderer::new") == 3, "三种方块实体都挂 GiantTrackRenderer")


def damage_checks():
    W = SRC
    rd = lambda n: (W / f"{n}.java").read_text(encoding="utf-8")
    armor, scope, guard, bridge = rd("TrackArmor"), rd("TrackShellScope"), rd("TrackExplosionGuard"), rd("TrackArmorBridge")
    check("s.getBlock() instanceof TrackBlock || GiantArmor.isGiant(s)" in armor
          and "if (GiantArmor.isGiant(s)) return GiantArmor.hit(level, pos, at, round, fast);" in armor
          and "return warhead(level, pos, entry, true);" in armor
          and "if (GiantArmor.isGiant(s)) return GiantArmor.rpgImpact(level, pos, entry, heat);" in armor,
          "巨型部件格算履带格：穿甲 / 射流转 GiantArmor（爆炸剔除、WeaponDestructionService / NavalAp / RCWS 走 isTrack 自动带上）")
    check("if (GiantArmor.isGiant(cur)) return giantBlocks(level, pos, p);" in scope and "TrackArmor.isTrack(level.getBlockState(p))" in guard
          and "TrackArmor.isTrack(projectile.level().getBlockState(pos))" in bridge,
          "CBC 弹丸 tick 期间巨型部件格永远不拆（giantBlocks），爆炸列表剔除，弹丸桥认作履带格")
    ga, gd, sp, rb = rd("GiantArmor"), rd("GiantDamage"), rd("GiantSprocketBlockEntity"), rd("GiantRoadBlockEntity")
    check("TrackDamage.damage(round, fast, false)" in ga and "TrackDamage.damage(TrackDamage.HEAT, false, false)" in ga,
          "巨型同一套伤害（TrackDamage.damage，没有侧裙）")
    check(re.search(r"PLATE_TOUGH = 2\.0, WHEEL_TOUGH = 3\.0", gd) and "THROW_AFTER = 3.0" in gd
          and "TrackDamage.flags(state, sprocketDead, wheelHp(i), false)" in gd,
          "耐打倍数（板 ÷2、轮 ÷3）、断带走 3 m 甩掉、物理标志同 TrackDamage.flags")
    check("protected int trackFlags() {\n\t\treturn sprocket == null || front == null || sprocketBe() == null ? WheelCommand.TRACK_NO_DRIVE : giantFlags;" in rb and "rb.setGiantFlags(damage.roadFlags(l, i));" in sp,
          "负重轮的物理损伤标志由主块推下来（trackFlags 覆盖）")
    check("dmg / GiantDamage.PLATE_TOUGH" in sp and "dmg / GiantDamage.WHEEL_TOUGH" in sp and "SAME_SHOT_PX" in sp
          and "GiantThrownTrackEntity.create(" in sp and "TrackBlockEntity.SPLICE_SECONDS" in sp,
          "主块：挨打（同一发横穿去重）、甩带生成地上实体、修理时间同普通履带")
    net = (ROOT / "src/main/java/com/yourname/radaraddon/network/TrackNetwork.java").read_text(encoding="utf-8")
    pkt = (ROOT / "src/main/java/com/yourname/radaraddon/network/TrackRepairPacket.java").read_text(encoding="utf-8")
    cli = (ROOT / "src/main/java/com/yourname/radaraddon/client/TrackRepairClient.java").read_text(encoding="utf-8")
    ev, dbg = rd("TrackWrenchEvents"), rd("TrackDebugCommands")
    check('PROTOCOL = "7"' in net and "协议 7（GT-1 R1" in net and "giant(p, pkt.pos);" in pkt and "GiantParts.master(mc.level, p)" in cli
          and "GiantArmor.isGiant(level.getBlockState(pos))" in ev and "return runGiant(src, g, part);" in dbg,
          "扳手修理（包语义扩到巨型 → 协议 7）、扳手右键不转向、/trackbreak 认最近的巨型履带")
    mod = (ROOT / "src/main/java/com/yourname/radaraddon/RadarAddonMod.java").read_text(encoding="utf-8")
    setup = (ROOT / "src/main/java/com/yourname/radaraddon/client/screen/ClientSetup.java").read_text(encoding="utf-8")
    check('"giant_thrown_track"' in mod and "GiantThrownTrackRenderer::new" in setup, "甩到地上的巨型履带：实体注册（新增 ID）+ 渲染器")
    for n in ("GiantDamage", "GiantArmor", "GiantThrownTrackEntity"):
        body = rd(n)
        check(not re.search(r"^\s+(public |private |protected )?(static )?(final )?(class|record|enum) ", body, re.M),
              f"{n} 无嵌套类型（顶层类约束）")


def sound_checks():
    """GT-1 R6（用户 11-16「巨型履带好像没加音效」）：巨型履带接上普通履带那套发动机 / 履带 / 换档声、驾驶 HUD、镜头抖动（client.TrackDriveFx）。"""
    rd = lambda n: (SRC / f"{n}.java").read_text(encoding="utf-8")
    cl = lambda n: (ROOT / f"src/main/java/com/yourname/radaraddon/client/{n}.java").read_text(encoding="utf-8")
    sp, rb, fx, ds, ls = rd("GiantSprocketBlockEntity"), rd("GiantRoadBlockEntity"), cl("TrackDriveFx"), cl("TrackDriveState"), cl("TrackLoopSound")
    ct = sp[sp.index("private void clientTick() {"):]
    ct = ct[:ct.index("\n\t}\n")]
    check("if (layout == null) return;" in ct and "com.yourname.radaraddon.client.TrackDriveFx.tickGiant(this);" in ct
          and ct.index("if (layout == null) return;") < ct.index("TrackDriveFx.tickGiant(this)"),
          "GT-1 R6 主动轮主块（客户端、成形了才）每 tick 报到 TrackDriveFx.tickGiant")
    check("double[] g = ind.gearboxState();" in rb and "if (sprocket != null && gearLead) syncGearbox();" in rb
          and "if (!gearLead) return;\n\t\te.hasGearbox = true;" in rb and "if (e.hasGearbox) applyClientGearbox(" in rb
          and "if (clientPacket && gearLead) {" in rb and "for (int i = 0; i < l.size(); i++) if (l.kinds[i] == GiantKind.ROAD) return l.roots[i].equals(worldPosition);" in rb,
          "GT-1 R6 领头负重轮（摆法里第一只）把车轮控制器的变速箱快照同步给客户端（批同步 + 客户端包，不存盘）")
    gt = fx[fx.index("public static void tickGiant(GiantSprocketBlockEntity master) {"):]
    gt = gt[:gt.index("\n\t}\n")]
    check("!VS2ReflectionHelper.isLiveMinecraftLevel(level)" in gt and "if (lead == null) lead = rb;" in gt and "st.reportGiant(" in gt
          and fx.count("reported(mc, level, st, world, before);") == 2 and "(st.giant ? GIANT_PITCH : 1.0f)" in fx,
          "GT-1 R6 TrackDriveFx.tickGiant：只在真世界、取第一只负重轮的变速箱快照（同服务端领头）、跟普通履带同一段放声 / 换档声")
    check("heavy = true;\n\t\tgiant = true;" in ds and "if (state.giant) pit *= TrackDriveFx.GIANT_PITCH;" in ls and "GIANT_PITCH = 0.8f" in fx,
          "GT-1 R6 巨型履带用重型那套录音、音调整体 × 0.8")
    check("com.yourname.radaraddon.client.TrackDriveFx.hit(level, worldPosition);" in sp and "seenHp = -1;" in sp,
          "GT-1 R6 同步来的耐久掉了 = 中弹镜头抖（摆法变了不算）")


def main():
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    G = load("tr_geometry", ART / "geometry.py")
    GT = load("tr_giant", ART / "giant.py")
    loop_checks(G, GT, jdk)
    const_checks(GT)
    resource_checks(GT)
    damage_checks()
    sound_checks()
    place_checks(jdk)
    bad = [l for ok, l in results if not ok]
    for ok, l in results:
        if not ok or "--verbose" in sys.argv:
            print(("PASS " if ok else "FAIL ") + l)
    print(f"track giant: {len(results) - len(bad)}/{len(results)} checks passed")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
