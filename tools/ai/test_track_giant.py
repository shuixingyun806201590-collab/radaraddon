#!/usr/bin/env python3
"""GT-1 巨型履带（模块化）检查：
- 环带：art/track/giant.py 的几种摆法（标准 / 前高 / 长排 / 高驱动）× 负重轮随机抬高，geometry.loop（Python）= 生产 TrackLoop.ofCircles（Java）：
  环长与沿环 64 个点逐值一致；
- 常量：GiantKind / GiantGeom / WheelKind.TRACK_GIANT 与 giant.py 同值；
- 资源：网格 json（assets/radaraddon/giant_track，四边形 + 逐顶点 uv）、贴图（像素阴影）、物品图标、方块状态、物品模型、战利品表（只根格掉）、语言键。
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


def main():
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    G = load("tr_geometry", ART / "geometry.py")
    GT = load("tr_giant", ART / "giant.py")
    loop_checks(G, GT, jdk)
    const_checks(GT)
    resource_checks(GT)
    bad = [l for ok, l in results if not ok]
    for ok, l in results:
        if not ok or "--verbose" in sys.argv:
            print(("PASS " if ok else "FAIL ") + l)
    print(f"track giant: {len(results) - len(bad)}/{len(results)} checks passed")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
