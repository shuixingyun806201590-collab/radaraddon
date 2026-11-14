"""TR-1/TR-2 履带：美术资源 / 姿态与环带公式 / 接线一致性检查（不需要 Minecraft）。

- art/track/build.py --check：资源确定性生成、与仓库（含 src/main/resources）逐字节一致、几何 / UV / 贴图校验无误；
- art/track/animcheck.py：整排 1–4 格 × 端轮偏移 × 减震 × 相位：环带包住所有圆、节距、无穿模、轮轴入板、无贴图闪烁；
- 物理尺寸（WheelKind.TRACK_*、CarTireMount）与美术几何（geometry.py）一致；TrackPose.java 与 geometry.pose 逐值一致（含端轮偏移），
  TrackLoop.java 与 geometry.loop_links 逐值一致（随机整排：格数、各格减震、两端偏移、行驶距离）；端轮范围 / 预设 / 挡泥板上限 / 越障高度同式；
- 正向运动学：静载负重轮心 / 接地点 = 物理；默认诱导轮 / 主动轮抬离地面；轮子外缘线速度 = 履带速度；履带中线 = anchorSide；
- 方块状态 64 个变体（车头 × 左右 × 前后 × 侧裙 → 8 个静态模型 + 拆侧裙 1 个）；渲染器用到的骨骼名都存在；GeckoLib 资源名对得上；
- 新增 Java 文件无嵌套 / 匿名类、无枚举 switch（顶层类约束）；
- M1：渲染器骨骼最终姿态（生产 TrackBones，含打坏 / 掉轮 / 甩带 / 平衡肘 / 液气 / 挡泥板）= geometry.render_pose，且按模型几何每根画出来的臂
  远端都在画出来的轮轴上（≤ 0.5 px）、枢轴在安装板上；
- TR-6 E：液气目标（顶面红石 × 本格行程比例）/ 行程比例档位 / 刹车只读内侧面，纯 Java 调生产 TrackHydro；去界面 / 按键后履带通道协议 4、
  只剩修理包、删掉的类无残留引用、语言键两种齐全。

Run: python tools/ai/test_track_assets.py [--jdk <JDK directory>]
"""
import argparse
import importlib.util
import json
import math
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
ART = ROOT / "art/track"
WHEEL = SRC / "vehicle/wheel"

results = []


def check(ok, label):
    results.append((bool(ok), label))


def load(name, path):
    sys.path.insert(0, str(path.parent))
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def text_or_empty(path):
    """TR-6 E：没有这个文件（旧代码还没有 / 已删）→ 空串，检查记失败而不是整个脚本中断。"""
    return path.read_text(encoding="utf-8") if path.is_file() else ""


def method(text, head):
    """从 head 起到第一个方法结尾（换行 + 一个 Tab + 右花括号）；没有 head → 空串。"""
    return text.split(head, 1)[1].split("\n\t}", 1)[0] if head in text else ""


POSE_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class TrackPoseParity {
  public static void main(String[] a) throws Exception {
    WheelKind[] ks = {WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY};
    for (WheelKind k : ks) {
      System.out.println("K " + k.id + " " + k.radius + " " + k.travel + " " + k.sag + " " + k.anchorY + " " + k.anchorSide + " "
        + k.speedPerRpm + " " + k.driveRadius + " " + k.latGrip + " " + TrackPose.beltPx(k) + " " + TrackPose.roadRadius(k) + " "
        + TrackPose.plateFace(k) + " " + TrackPose.shaftScale(k) + " " + TrackPose.topY(k) + " " + TrackPose.idlerRho(k) + " "
        + TrackPose.teeth(k) + " " + TrackPose.contactR(k) + " " + TrackPose.suspMax(k) + " " + TrackPose.fenderDyMax(k) + " "
        + TrackPose.bottomY(k) + " " + TrackPose.beltWidth(k) + " "
        + k.steerable + " " + k.brakeable + " " + k.retractable + " " + k.frontSteer() + " " + k.isGear() + " " + k.isTire() + " " + k.isTrack());
      System.out.println("D " + k.id + " " + TrackPose.bogieDroop(k));
      StringBuilder pr = new StringBuilder("S " + k.id);
      for (int[] p : TrackPose.presets(k)) pr.append(" ").append(p[0]).append(" ").append(p[1]);
      System.out.println(pr);
      for (int dy = TrackPose.END_DY_MIN - 3; dy <= TrackPose.END_DY_MAX + 3; dy++)
        for (int dz = TrackPose.END_DZ_MIN - 3; dz <= TrackPose.END_DZ_MAX + 3; dz++)
          System.out.println("E " + k.id + " " + dy + " " + dz + " " + TrackPose.clampDy(dy) + " " + TrackPose.clampDz(dz) + " "
            + TrackPose.endRoad(k, true, TrackPose.clampDy(dy), TrackPose.clampDz(dz)) + " " + TrackPose.endRoad(k, false, TrackPose.clampDy(dy), TrackPose.clampDz(dz)) + " "
            + TrackPose.climbBlocks(k, true, dy) + " " + TrackPose.climbBlocks(k, false, dy));
      for (double c : new double[]{-1, 0, 0.03, 0.105, 0.14, 0.2, 0.3, 0.45})
        for (double d : new double[]{-3.7, -0.13, 0, 0.011, 0.07, 0.2, 0.249, 1.7, 52.3})
          for (int r = 0; r < 2; r++)
            for (int e = 0; e < 4; e++)
              for (int[] off : new int[][]{{0, 0}, {3, 7}, {32, 24}, {-2, 0}}) {
                boolean front = (e & 1) != 0, back = (e & 2) != 0;
                // TR-3：装没装挡泥板（端轮顶到挡泥板为止）、液气升高随组合轮换
                boolean skirt = ((r + e + off[0]) & 1) == 0;
                double hydro = ((e + off[1]) % 3) * 0.2;
                TrackPose p = TrackPose.of(k, c, d, r == 1, front, back, off[0], off[1], skirt, hydro);
                System.out.println("P " + k.id + " " + c + " " + d + " " + r + " " + e + " " + off[0] + " " + off[1] + " " + p.type + " " + p.road + " "
                  + p.roadPosY + " " + p.roadRotX + " " + p.idlerPosY + " " + p.idlerPosZ + " " + p.idlerRotX + " " + p.sprocketPosY + " "
                  + p.sprocketPosZ + " " + p.sprocketRotX + " " + skirt + " " + hydro + " " + p.roadArmPosZ + " " + p.roadArmRotX + " "
                  + p.roadArmScale + " " + p.idlerArmPosZ + " " + p.idlerArmRotX + " " + p.idlerArmScale + " " + p.idlerArmPosY + " " + p.roadArmPosY + " " + p.boomPosZ + " " + p.boomRotX + " " + p.boomScale
                  + " " + p.hydroPx);
              }
    }
    for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(a[0]))) {
      String[] f = line.trim().split(" ");
      WheelKind k = f[0].equals("track_h") ? WheelKind.TRACK_HEAVY : WheelKind.TRACK_LIGHT;
      int n = Integer.parseInt(f[1]);
      double[] us = new double[n];
      for (int i = 0; i < n; i++) us[i] = Double.parseDouble(f[2 + i]);
      int dyF = Integer.parseInt(f[2 + n]), dzF = Integer.parseInt(f[3 + n]), dyR = Integer.parseInt(f[4 + n]), dzR = Integer.parseInt(f[5 + n]);
      double d = Double.parseDouble(f[6 + n]), lf = Double.parseDouble(f[7 + n]), lr = Double.parseDouble(f[8 + n]);
      boolean[] lost = null;
      if (!f[9 + n].equals("-")) {
        lost = new boolean[n];
        for (int i = 0; i < n; i++) lost[i] = f[9 + n].charAt(i) == '1';
      }
      TrackLoop loop = TrackLoop.of(k, us, dyF, dzF, dyR, dzR, lf, lr, lost);
      int count = TrackLoop.linkCount(k, n, dyF, dzF, dyR, dzR);
      double[] ys = new double[count], zs = new double[count], rs = new double[count];
      loop.links(d, count, ys, zs, rs);
      StringBuilder sb = new StringBuilder("L " + loop.length + " " + count);
      for (int i = 0; i < count; i++) sb.append(" ").append(ys[i]).append(" ").append(zs[i]).append(" ").append(rs[i]);
      System.out.println(sb);
    }
  }
}
"""
PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelKind", "CarTireMount", "TrackPose", "TrackLoop", "TrackShoeChain", "TrackPegTrial", "TrackSlackEnd"]


def loop_cases(G):
    """随机整排：(kind, us, front_off, rear_off, d)；含预设、范围四角、单格、长排。"""
    import random
    rnd = random.Random(2028)
    cases = []
    for kind in G.KINDS:
        top = G.susp_max(kind)
        low = -G.static_comp(kind) * G.PX
        offs = [tuple(p) for p in G.PRESETS[kind]] + [(G.END_DY[0], G.END_DZ[0]), (G.END_DY[1], G.END_DZ[1]), (G.fender_dy_max(kind), 3)]
        for n in (1, 2, 3, 4, 5, 8, 17):
            for of in offs:
                for orr in (of, offs[0], offs[-2]):
                    for pattern in range(3):
                        us = [0.0] * n if pattern == 0 else [rnd.uniform(low, top) for _ in range(n)] if pattern == 1 \
                            else [top if i % 2 else low for i in range(n)]
                        d = rnd.choice((0.0, 0.013, 0.37, -2.6, 41.9))
                        cases.append((kind, us, of, orr, d, (us[0], us[-1]), None))
        for _ in range(200):
            # TR-5 任意偏移、液气降低、端轮被挡泥板截住（lifts）、负重轮打坏的格（lost）
            n = rnd.randint(2, 12)
            of = (rnd.randint(*G.END_DY), rnd.randint(*G.END_DZ))
            orr = (rnd.randint(*G.END_DY), rnd.randint(*G.END_DZ))
            us = [rnd.uniform(low - 4, top) if rnd.random() < 0.6 else rnd.choice((low, top, 0.0)) for _ in range(n)]
            lifts = (us[0] - rnd.uniform(0, 2), us[-1]) if rnd.random() < 0.3 else (us[0], us[-1])
            lost = tuple(rnd.random() < 0.25 for _ in range(n)) if rnd.random() < 0.4 else None
            cases.append((kind, us, of, orr, rnd.uniform(-5, 5), lifts, lost))
    return cases


def java_parity(G, jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for TrackPose parity")
        return
    java = str(Path(javac).with_name("java" + suffix))
    cases = loop_cases(G)
    with tempfile.TemporaryDirectory(prefix="radar-track-pose-") as folder:
        h = Path(folder) / "TrackPoseParity.java"
        h.write_text(POSE_HARNESS, encoding="utf-8")
        cfg = Path(folder) / "loops.txt"
        cfg.write_text("\n".join(f"{G.KINDS[k]['id']} {len(us)} " + " ".join(repr(u) for u in us) + f" {of[0]} {of[1]} {orr[0]} {orr[1]} {d!r}"
                                 f" {lf[0]!r} {lf[1]!r} " + ("".join("1" if x else "0" for x in lost) if lost else "-")
                                 for k, us, of, orr, d, lf, lost in cases) + "\n", encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *[str(WHEEL / f"{n}.java") for n in PURE], str(h)], check=True)
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackPoseParity", str(cfg)],
                             check=True, capture_output=True, text=True).stdout
    by_id = {v["id"]: k for k, v in G.KINDS.items()}
    worst, n, loop_worst, loop_bad, nloops, end_bad = 0.0, 0, 0.0, 0, 0, 0
    for line in out.splitlines():
        f = line.split()
        if f[0] == "K":
            kind = by_id[f[1]]
            k = G.KINDS[kind]
            (r, tr, sag, ay, side, spr, drv, lat, beltpx, roadr, plate, shs, topy, irho, teeth, crr, smax, fdy, yb, bw) = map(float, f[2:22])
            flags = f[22:]
            check(abs(r - k["radius"]) < 1e-12 and abs(tr - k["travel"]) < 1e-12 and abs(sag - k["sag"]) < 1e-12,
                  f"{kind}: WheelKind 接地半径 / 行程 / 下沉比例 = geometry.py")
            check(abs(ay - G.anchor_y(kind)) < 1e-12, f"{kind}: anchorY = 2/16 + 行程 × (1 − 下沉)（静载负重轮心在方块底上 2 px）")
            check(abs(side - G.anchor_side(kind)) < 1e-12, f"{kind}: anchorSide {side:.4f} = 履带中线 x_c/16")
            check(abs(drv - G.drive_radius(kind)) < 1e-12 and abs(spr - 2 * math.pi * drv / 60) < 1e-15,
                  f"{kind}: 主动轮半径 = 节圆（{k['teeth']} 齿 × 4 px / 2π），直驱 speedPerRpm = 2π × 主动轮半径 / 60")
            check(abs(lat - k["lat_grip"]) < 1e-12, f"{kind}: 侧向抓地 {lat} = geometry.py")
            check(beltpx == k["belt"] and abs(roadr * 16 - G.road_r(kind)) < 1e-9, f"{kind}: 履带板厚 / 负重轮半径 = geometry.py")
            check(plate == k["plate"] and abs(shs - (k["plate"] - 1 + 8) / 8) < 1e-12, f"{kind}: 安装板外侧面 / 半截轴缩放 = geometry.py")
            check(topy == k["top_y"] and irho == k["idler_rho"] and teeth == k["teeth"] and abs(crr - G.contact_r(kind)) < 1e-12
                  and abs(smax - G.susp_max(kind)) < 1e-12 and fdy == G.fender_dy_max(kind) and abs(yb - G.y_b0(kind)) < 1e-12
                  and abs(bw * 16 - (k["x1"] - k["x0"])) < 1e-12,
                  f"{kind}: 上段高 / 诱导轮 / 齿数 / 接地圆 / 减震上限 / 挡泥板上限 {G.fender_dy_max(kind)} px / 下段高 / 履带宽 = geometry.py")
            check(flags == ["false", "true", "false", "false", "false", "false", "true"],
                  f"{kind}: 不转向 / 可刹 / 不收 / 不按前轴转向 / 不是起落架 / 不是轮胎 / 是履带")
        elif f[0] == "D":
            kind = by_id[f[1]]
            check(abs(float(f[2]) - G.bogie_droop(kind)) < 1e-12 and float(f[2]) >= 0.5,
                  f"{kind}: TR-6 F R3 平衡肘臂下垂行程 TrackPose.bogieDroop {float(f[2]):.3f} px = geometry.bogie_droop（F R4 两型 3 px；≥ 0.5 px ≈ 3 cm）")
        elif f[0] == "S":
            kind = by_id[f[1]]
            vals = list(map(int, f[2:]))
            check([tuple(vals[i:i + 2]) for i in range(0, len(vals), 2)] == [tuple(p) for p in G.PRESETS[kind]], f"{kind}: 预设外形 = geometry.PRESETS")
        elif f[0] == "E":
            kind = by_id[f[1]]
            dy, dz, cdy, cdz = map(int, f[2:6])
            rf, rb = f[6] == "true", f[7] == "true"
            cf, cr = float(f[8]), float(f[9])
            py = G.clamp_end(dy, dz)
            end_bad += (py != (cdy, cdz) or rf != G.end_road(kind, True, cdy, cdz) or rb != G.end_road(kind, False, cdy, cdz)
                        or abs(cf - G.climb_blocks(kind, True, dy)) > 1e-12 or abs(cr - G.climb_blocks(kind, False, dy)) > 1e-12)
        elif f[0] == "P":
            kind = by_id[f[1]]
            c, d, r, e = float(f[2]), float(f[3]), f[4] == "1", int(f[5])
            off = (int(f[6]), int(f[7]))
            front, back = bool(e & 1), bool(e & 2)
            skirt, hydro = f[18] == "true", float(f[19])
            p = G.pose(kind, c, d, right=r, front=front, back=back, off=off, skirt=skirt, hydro=hydro)
            jt, jroad = int(f[8]), f[9] == "true"
            jv = list(map(float, f[10:18])) + list(map(float, f[20:32]))
            pv = [p["road"][0], p["road"][2], p["idler"][0], p["idler"][1], p["idler"][2], p["sprocket"][0], p["sprocket"][1], p["sprocket"][2],
                  p["road_arm"][1], p["road_arm"][2], p["road_arm"][4], p["idler_arm"][1], p["idler_arm"][2], p["idler_arm"][4], p["idler_arm"][0], p["road_arm"][0],
                  p["idler_boom"][1], p["idler_boom"][2], p["idler_boom"][4],
                  # TR-6 R1 液气支柱长 = 升程 px（Java hydroPx = Python 支柱骨骼的 h16）
                  max(0.0, min(G.hydro_max(kind), hydro)) * G.PX]
            if abs(G.STRUT_UP - 1.2) > 1e-12 or abs(G.STRUT_MIN - 0.05) > 1e-12:
                worst = float("inf")   # 同 TrackPose.STRUT_UP / STRUT_MIN
            worst = max(worst, max(abs(x - y) for x, y in zip(jv, pv)))
            if jt != p["type"] or jroad != p["road"][3]:
                worst = float("inf")
            n += 1
        elif f[0] == "L":
            kind, us, of, orr, d, lf, lost = cases[nloops]
            nloops += 1
            length, count = float(f[1]), int(f[2])
            lp = G.loop(G.row_circles(kind, us, of, orr, lf, lost))
            links = G.loop_links(kind, us, of, orr, d, None, lf, lost)
            if count != len(links) or abs(length - lp["len"]) > 1e-9:
                loop_bad += 1
                continue
            vals = list(map(float, f[3:]))
            for i, (y, z, a) in enumerate(links):
                da = abs(vals[3 * i + 2] - a)
                da = min(da, abs(da - 2 * math.pi))
                loop_worst = max(loop_worst, abs(vals[3 * i] - y), abs(vals[3 * i + 1] - z), da)
    check(end_bad == 0, f"端轮夹范围 / 端格负重轮 / 越障高度：TrackPose 与 geometry 同式（{(G.END_DY[1] - G.END_DY[0] + 7) * (G.END_DZ[1] - G.END_DZ[0] + 7) * 2} 组，不符 {end_bad}）")
    check(n == 2 * 8 * 9 * 2 * 4 * 4 and worst < 1e-9,
          f"TrackPose.of 与 geometry.pose 逐值一致（{n} 组：格种类 / 端格负重轮 / 轮子 / 端轮偏移 / 挡泥板 / 液气 / 扭杆臂，最大差 {worst:.1e}）")
    check(nloops == len(cases) and loop_bad == 0 and loop_worst < 1e-7,
          f"TrackLoop 与 geometry.loop_links 逐值一致（{nloops} 排：环长 / 块数 / 每块履带板 y z 角，含打坏的格 / 端轮截住，最大差 {loop_worst:.1e}，不符 {loop_bad}）")


HYDRO_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class TrackHydroCheck {
  public static void main(String[] a) {
    for (WheelKind k : new WheelKind[]{WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY}) {
      double m = TrackPose.hydroMax(k);
      for (double g : new double[]{1.0, -1.0, 0.75, 0.5, -0.25, 0.0, 3.0, -7.0, 0.6, Double.NaN})
        for (int s : new int[]{-3, 0, 1, 8, 14, 15, 20})
          System.out.println("T " + k.id + " " + m + " " + g + " " + s + " " + TrackHydro.target(m, g, s));
    }
    for (double g : new double[]{-1.0, -0.75, -0.5, -0.25, 0.0, 0.25, 0.5, 0.75, 1.0, 0.6, 9.0, -9.0, Double.NaN})
      for (int d : new int[]{-1, 1})
        System.out.println("G " + g + " " + d + " " + TrackHydro.stepGain(g, d) + " " + TrackHydro.clampGain(g) + " " + TrackHydro.gainText(g));
    for (int top : new int[]{0, 8, 15})
      for (int in : new int[]{0, 7, 15, 20})
        System.out.println("B " + top + " " + in + " " + TrackHydro.brake(top, in));
    System.out.println("D " + TrackHydro.GAIN_DEFAULT + " " + TrackHydro.GAIN_STEP + " " + TrackHydro.GAIN_MIN + " " + TrackHydro.GAIN_MAX);
  }
}
"""


def hydro_unit(jdk):
    """TR-6 E2：调生产 TrackHydro（纯 Java）。顶面红石 0 / 8 / 15 → 目标 0 / 8/15 / 1 × 最大升高（g = +1），g = −1 反过来；
    行程比例 ±0.25 一档、封顶 / 封底 ±1；刹车只读内侧面、顶面不刹车。旧代码没有 TrackHydro → 编译不过 → 记失败。"""
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for TrackHydro unit test")
        return
    java = str(Path(javac).with_name("java" + suffix))
    src = [WHEEL / f"{n}.java" for n in PURE + ["TrackHydro"]]
    with tempfile.TemporaryDirectory(prefix="radar-track-hydro-") as folder:
        h = Path(folder) / "TrackHydroCheck.java"
        h.write_text(HYDRO_HARNESS, encoding="utf-8")
        missing = [p.name for p in src if not p.is_file()]
        r = None if missing else subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(h)], capture_output=True, text=True)
        if missing or r.returncode != 0:
            check(False, "E2 TrackHydro 生产函数编译（target / stepGain / brake）：" + (f"缺 {missing}" if missing else r.stderr[-600:]))
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackHydroCheck"],
                             check=True, capture_output=True, text=True).stdout
    T, Gs, B, D = {}, {}, {}, None
    for line in out.splitlines():
        f = line.split()
        if f[0] == "T":
            T[(f[1], float(f[3]) if f[3] != "NaN" else "nan", int(f[4]))] = (float(f[2]), float(f[5]))
        elif f[0] == "G":
            Gs[(f[1], int(f[2]))] = (float(f[3]), float(f[4]), f[5])
        elif f[0] == "B":
            B[(int(f[1]), int(f[2]))] = int(f[3])
        elif f[0] == "D":
            D = tuple(map(float, f[1:]))
    # E2 原文：g = +1 时 0 / 8 / 15 → 0 / ≈0.53 / 1 × hydroMax；g = −1 反过来（没信号升满、15 落回原高）
    e2, worst = [], 0.0
    for kid in ("track_l", "track_h"):
        for g, want in ((1.0, {0: 0.0, 8: 8 / 15, 15: 1.0}), (-1.0, {0: 1.0, 8: 7 / 15, 15: 0.0})):
            for s, frac in want.items():
                m, got = T[(kid, g, s)]
                e2.append(abs(got - frac * m) < 1e-12)
    ok_e2 = len(e2) == 12 and all(e2) and abs(T[("track_l", 1.0, 8)][1] / T[("track_l", 1.0, 8)][0] - 0.5333) < 1e-3
    check(ok_e2, "E2 顶面红石 0 / 8 / 15 → 目标 0 / 0.533 / 1 × 最大升高（g = +1），g = −1 → 1 / 0.467 / 0（轻 / 重，调生产 TrackHydro.target）")
    # 全表：比例取整到 0.25、夹 ±1，红石夹 0..15，非有限比例 = 默认 +1；结果都在 [0, 最大升高]
    for (kid, g, s), (m, got) in T.items():
        gg = 1.0 if g == "nan" else max(-1.0, min(1.0, round(g / 0.25) * 0.25))
        ss = max(0, min(15, s)) / 15
        want = m * gg * ss if gg >= 0 else m * -gg * (1 - ss)
        worst = max(worst, abs(got - want), 0.0 if -1e-12 <= got <= m + 1e-12 else float("inf"))
    check(len(T) == 2 * 10 * 7 and worst < 1e-12, f"液气目标全表（{len(T)} 组：比例 × 红石，含越界 / NaN）= 卡上公式，在 0..最大升高（最大差 {worst:.1e}）")
    steps = [(-1.0, -1, -1.0), (-1.0, 1, -0.75), (-0.25, 1, 0.0), (0.0, 1, 0.25), (0.75, 1, 1.0), (1.0, 1, 1.0), (1.0, -1, 0.75),
             (0.6, 1, 0.75), (9.0, 1, 1.0), (-9.0, -1, -1.0), (-9.0, 1, -0.75)]
    texts = {-1.0: "-100%", -0.25: "-25%", 0.0: "0%", 0.75: "+75%", 1.0: "+100%"}
    ok_steps = all(abs(Gs[(repr(g), d)][0] - w) < 1e-12 for g, d, w in steps) and all(Gs[(repr(g), 1)][2] == t for g, t in texts.items())
    ok_steps = ok_steps and Gs[("NaN", 1)][1] == 1.0 and D == (1.0, 0.25, -1.0, 1.0)
    check(ok_steps, "行程比例：默认 +1，±0.25 一档，封顶 +1 / 封底 −1，非整档取整、NaN = 默认；回显 +75% / -25% / 0%")
    ok_brake = all(B[(top, i)] == min(15, i) for top in (0, 8, 15) for i in (0, 7, 15, 20)) and B[(15, 0)] == 0 and B[(0, 15)] == 15
    check(ok_brake, "E2 刹车只读内侧面红石（内侧 15 → 15），顶面红石不刹车（顶面 15、内侧 0 → 0）（调生产 TrackHydro.brake）")


def js_parity(G):
    """TR-5 预览 template.html 的环带 / 履带板（JS）与 geometry 逐值一致（第三份同式；没有 node 就记一条失败）。"""
    import json
    node = shutil.which("node")
    if not node:
        check(False, "node available for preview JS loop parity")
        return
    B = load("tr_build", ART / "build.py")
    t = (ART / "preview" / "template.html").read_text(encoding="utf-8")
    js = t[t.index("// ---------- 姿态与环带"):t.index("// ---------- 贴图")]
    consts = B.preview_payload({}, "", [], "")["consts"]
    kinds = {kind: {"params": dict(k, x_c=G.x_c(kind), static=G.static_comp(kind), road_r=G.road_r(kind), r=G.r_px(kind), y_b0=G.y_b0(kind),
                                   rho_s=G.sprocket_rho(kind), y_i=G.idler_y(kind), y_s=G.sprocket_y(kind), contact_r=G.contact_r(kind),
                                   susp_max=G.susp_max(kind), fender_dy=G.fender_dy_max(kind), wheel_ri=G.end_wheel_r(kind, True),
                                   wheel_rs=G.end_wheel_r(kind, False))} for kind, k in G.KINDS.items()}
    cases = [(k, us, list(of), list(orr), d, list(lf), list(lost) if lost else None) for k, us, of, orr, d, lf, lost in loop_cases(G)]
    src = ("const PI = Math.PI, TWO_PI = 2 * Math.PI, EPS = 1e-9;\nconst DATA = " + json.dumps({"consts": consts, "kinds": kinds}) +
           ";\nconst C = DATA.consts;\n" + js + "\nconst cases = " + json.dumps(cases) +
           ";\nconsole.log(JSON.stringify(cases.map(c => { const lp = loop(rowCircles(c[0], c[1], c[2], c[3], c[5], c[6]));"
           " return [lp.len, loopLinks(c[0], c[1], c[2], c[3], c[4], c[5], c[6])]; })));\n")
    with tempfile.TemporaryDirectory(prefix="radar-track-js-") as folder:
        f = Path(folder) / "p.js"
        f.write_text(src, encoding="utf-8")
        res = json.loads(subprocess.run([node, str(f)], capture_output=True, text=True, check=True).stdout)
    worst, bad = 0.0, 0
    for (kind, us, of, orr, d, lf, lost), (ln, links) in zip(cases, res):
        lp = G.loop(G.row_circles(kind, us, tuple(of), tuple(orr), tuple(lf), lost))
        pl = G.loop_links(kind, us, tuple(of), tuple(orr), d, None, tuple(lf), lost)
        if abs(ln - lp["len"]) > 1e-9 or len(pl) != len(links):
            bad += 1
            continue
        for (y, z, a), (jy, jz, ja) in zip(pl, links):
            da = abs(ja - a)
            worst = max(worst, abs(jy - y), abs(jz - z), min(da, abs(da - 2 * math.pi)))
    check(bad == 0 and worst < 1e-7, f"预览 JS 环带 / 履带板与 geometry 逐值一致（{len(cases)} 排，最大差 {worst:.1e}，不符 {bad}）")


def kinematics(G):
    for kind, k in G.KINDS.items():
        mdl = G.build(kind)
        sc = G.static_comp(kind)
        cx = G.x_c(kind)
        R = G.r_px(kind)
        b = G.belt(kind)
        p0 = G.pose(kind, sc, 0.0)
        hub = G.world_point(mdl, "road", (cx, G.HUB_Y, 0.0), p0)
        check(max(abs(hub[0] - cx), abs(hub[1] - G.HUB_Y), abs(hub[2])) < 1e-9, f"{kind}: 静载负重轮心在 (x_c, 2, 0)")
        check(abs(G.anchor_y(kind) * 16 - (k["travel"] - sc) * 16 - hub[1]) < 1e-9, f"{kind}: 画面负重轮心 = 物理轮心（静载）")
        for comp in (sc * 0.5, sc + 0.05):
            h = G.world_point(mdl, "road", (cx, G.HUB_Y, 0.0), G.pose(kind, comp, 0.0))
            check(abs(h[1] - (G.anchor_y(kind) * 16 - (k["travel"] - comp) * 16)) < 1e-9, f"{kind}: 压缩 {comp:.3f} m 时画面负重轮心 = 物理轮心")
        # 静载整排下段履带外表面 = 物理接地点：排中线处那块（相位 0）沿环带放好后，外表面在轮心下 R
        links = G.loop_links(kind, [0.0] * 3, d=0.0)
        bottom = [lk for lk in links if abs(lk[2]) < 1e-9 and abs(lk[0] - G.y_b0(kind)) < 1e-9]
        lk = bottom[0] if bottom else links[0]
        bot = G.world_point(mdl, "link", (cx, G.y_b0(kind) - b / 2, 0.0), {"link": G.link_pose(kind, lk)})
        check(bottom and abs(bot[1] - (G.HUB_Y - R)) < 1e-9, f"{kind}: 静载下段履带外表面 = 物理接地点（轮心下 {R:g} px）")
        # 默认诱导轮 / 主动轮抬离地面（艾布拉姆斯式），上段外表面 + 连接器不碰挡泥板（挡泥板上限 ≥ 0）
        gi = G.idler_y(kind) - k["idler_rho"] - b / 2 - (G.HUB_Y - R)
        gs = G.sprocket_y(kind) - G.sprocket_rho(kind) - b / 2 - (G.HUB_Y - R)
        check(gi >= 1.0 and gs >= 1.0, f"{kind}: 诱导轮抬高 {gi:.2f} px、主动轮抬高 {gs:.2f} px（离地）")
        check(G.fender_dy_max(kind) >= 0, f"{kind}: 默认端轮 + 履带（含连接器翘角）在挡泥板下（还能抬 {G.fender_dy_max(kind)} px）")
        check(abs(cx / 16 - G.anchor_side(kind)) < 1e-12 and k["x1"] + G.CONN[2] < G.SKIRT[0] and k["x0"] - G.CONN[2] > k["plate"],
              f"{kind}: 履带中线 = anchorSide；连接器不碰侧裙 / 安装板")
        # 单独一格：一圈正好齿数块；预设：默认 = 0、马克越障 ≥ 1.8 格、前伸 / 马克端格都画负重轮、马克要拆侧裙
        check(G.link_count(kind, 1) == k["teeth"], f"{kind}: 单独一格一圈 {k['teeth']} 块（= 主动轮齿数）")
        pre = G.PRESETS[kind]
        check(tuple(pre[0]) == (0, 0) and not G.end_road(kind, True, 0, 0) and G.end_road(kind, True, *pre[1]) and G.end_road(kind, True, *pre[2])
              and pre[1][0] <= G.fender_dy_max(kind) < pre[2][0] and G.climb_blocks(kind, True, pre[2][0]) >= 1.8
              and G.climb_blocks(kind, True, 0) == 1.0,
              f"{kind}: 预设 默认 / 前伸 {tuple(pre[1])} / 马克 {tuple(pre[2])}：越障 1 → {G.climb_blocks(kind, True, pre[2][0]):.2f} 格，马克拆侧裙")
        # 多边形：负重轮外接圆 = 负重轮半径（不压进履带板）
        road = [c for c in mdl.cubes if c["part"] == "road"]
        rr = G.road_r(kind)
        check(len(road) == 8 and all(abs(max(c["size"][1], c["size"][2]) / 2 / math.cos(math.pi / 8) - rr) < 1e-9 for c in road),
              f"{kind}: 双负重轮各 8 边形（共 8 块，R2 粗块风格），外接圆 = 负重轮半径 {rr:g} px")
        check(all(c["rot"][0] in (0.0, 22.5, -22.5, 45.0, -45.0) for c in mdl.cubes if c["item"]) and not any(c["rot"][1] or c["rot"][2] for c in mdl.cubes),
              f"{kind}: 只绕 X 转；物品模型用到的块只用 0 / ±22.5 / ±45°")
        bones = {bb["name"] for bb in mdl.bones}
        check({"root", "road", "idler", "sprocket", "link"} <= bones, f"{kind}: 骨骼齐全（履带板一块骨骼 link，整排由排尾格重复画）")
        # 滚转一致：负重轮 / 诱导轮内圈 / 主动轮节圆线速度 = 履带速度（行驶 1 m）；下段履带板相对车身向后走同样距离
        p1 = G.pose(kind, sc, 1.0)
        check(abs(abs(p1["road"][2]) * rr / 16 - 1) < 1e-12 and abs(abs(p1["idler"][2]) * (k["idler_rho"] - b / 2) / 16 - 1) < 1e-12
              and abs(abs(p1["sprocket"][2]) * G.sprocket_rho(kind) / 16 - 1) < 1e-12, f"{kind}: 负重轮 / 诱导轮 / 主动轮外缘线速度 = 履带速度")
        a0 = G.loop_links(kind, [0.0] * 4, d=0.0)
        a1 = G.loop_links(kind, [0.0] * 4, d=0.01)
        moved = [(z1 - z0) for (y0, z0, r0), (y1, z1, r1) in zip(a0, a1) if abs(r0) < 1e-9 and abs(r1) < 1e-9]
        check(moved and all(abs(m - 0.16) < 1e-9 for m in moved), f"{kind}: 前进 1 cm 下段履带板相对车身向后（+z）0.16 px")


def resources(G):
    rend = (SRC / "client/TrackRenderer.java").read_text(encoding="utf-8")
    geo_model = (SRC / "client/TrackGeoModel.java").read_text(encoding="utf-8")
    # M1 活动件骨骼由 TrackBones 算、渲染器按 TrackBones.NAMES 逐个照搬
    tb = re.search(r"NAMES = \{([^}]*)\}", (WHEEL / "TrackBones.java").read_text(encoding="utf-8"))
    tb_names = set(re.findall(r'"([a-z0-9_]+)"', tb.group(1))) if tb and "TrackBones.NAMES.length; i++) apply(model, b, i);" in rend else set()
    for kind, k in G.KINDS.items():
        name = k["block"]
        geo = json.loads((RES / f"assets/radaraddon/geo/{name}.geo.json").read_text(encoding="utf-8"))
        names = {b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
        used = set(re.findall(r'(?:bone|armBone)\(model, "([a-z_]+)"', rend)) | set(re.findall(r'"([a-z_]+)"\.equals\(bone\.getName\(\)\)', rend)) | tb_names
        # TR-3 加扭杆摆臂 / 端头（负重轮 road_arm / road_tbar，诱导轮 idler_arm / idler_tbar / 内侧撑臂 idler_boom）
        check(used == {"road", "idler", "sprocket", "link", "road_arm", "road_tbar", "idler_arm", "idler_tbar", "idler_boom",
                       "bogie_bracket", "bogie_arm_f", "bogie_arm_r", "bogie_spring", "road_strut", "idler_strut", "bogie_strut"} | set(G.IL_BONES) | set(G.CH_BONES)
                       | set(G.VV_BONES) | set(G.VV_ROAD_BONES) | set(G.VVB_BONES) | set(G.IB_BONES) | set(G.IB_ARM_BONES)
              and used <= names, f"{name}: 渲染器用到的骨骼 {sorted(used)} 都在 geo 里")
        check(f'"geo/{name}.geo.json"' in geo_model, f"{name}: TrackGeoModel 引用这份 geo")
        cb = G.CH_BLOCKS[kind]
        ch_item = json.loads((RES / f"assets/radaraddon/models/item/{cb}.json").read_text(encoding="utf-8"))
        ch_langs = [json.loads((RES / f"assets/radaraddon/lang/{lg}.json").read_text(encoding="utf-8")) for lg in ("zh_cn", "en_us")]
        check((RES / f"assets/radaraddon/blockstates/{cb}.json").is_file() and (RES / f"data/radaraddon/loot_tables/blocks/{cb}.json").is_file()
              and len(ch_item["elements"]) > 0 and all(f"block.radaraddon.{cb}" in lg and "radaraddon.track.bogie.christie" in lg for lg in ch_langs)
              and f'"{cb}"' in (SRC / "RadarAddonMod.java").read_text(encoding="utf-8"),
              f"{cb}: CH-1 新方块注册 / 方块状态 / 物品模型 / 掉落 / 语言齐全")
        for vb, sty in (((G.VV_BLOCK, "TrackStyle.VVSS"), (G.VVB_BLOCK, "TrackStyle.VVSS_BIG")) if kind == G.VV_KIND else ()):
            # VV-1 谢尔曼 VVSS 重型履带（VB-1 大号同）：新方块注册 / 掉落 / 语言；不画安装板（所有方块状态 → 空方块模型）；物品图标画一整组 VVSS
            item = json.loads((RES / f"assets/radaraddon/models/item/{vb}.json").read_text(encoding="utf-8"))
            bm = json.loads((RES / f"assets/radaraddon/models/block/{vb}.json").read_text(encoding="utf-8"))
            vbs = json.loads((RES / f"assets/radaraddon/blockstates/{vb}.json").read_text(encoding="utf-8"))["variants"]
            langs = [json.loads((RES / f"assets/radaraddon/lang/{lg}.json").read_text(encoding="utf-8")) for lg in ("zh_cn", "en_us")]
            mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
            check(len(vbs) == 64 and all(v["model"] == f"radaraddon:block/{vb}" for v in vbs.values()) and bm["elements"] == []
                  and (RES / f"data/radaraddon/loot_tables/blocks/{vb}.json").is_file() and len(item["elements"]) > 0
                  and all(f"block.radaraddon.{vb}" in lg and "radaraddon.track.bogie.vvss" in lg and "radaraddon.track.skirt_vvss" in lg for lg in langs)
                  and f'"{vb}"' in mod and sty in mod and f'"{vb}".equals(id.getPath())' in
                  (SRC / "mixin/cbc/MixinPartialBlockDamageManager.java").read_text(encoding="utf-8"),
                  f"{vb}: VV-1 / VB-1 新方块注册 / 方块状态（空模型，不画安装板）/ 物品模型 / 掉落 / 语言 / CBC 不打坏完好履带齐全")
        if kind == G.IB_KIND:
            # IB-1 大号交错负重轮：新方块注册（TrackIbBlock）/ 方块状态（空模型、不写 layers = 每层同一份）/ 物品模型 / 按层数掉落 / 语言 / CBC 不打坏
            ib = G.IB_BLOCK
            item = json.loads((RES / f"assets/radaraddon/models/item/{ib}.json").read_text(encoding="utf-8"))
            bm = json.loads((RES / f"assets/radaraddon/models/block/{ib}.json").read_text(encoding="utf-8"))
            ibs = json.loads((RES / f"assets/radaraddon/blockstates/{ib}.json").read_text(encoding="utf-8"))["variants"]
            loot = json.loads((RES / f"data/radaraddon/loot_tables/blocks/{ib}.json").read_text(encoding="utf-8"))
            fns = loot["pools"][0]["entries"][0].get("functions", [])
            langs = [json.loads((RES / f"assets/radaraddon/lang/{lg}.json").read_text(encoding="utf-8")) for lg in ("zh_cn", "en_us")]
            mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
            check(len(ibs) == 64 and all(v["model"] == f"radaraddon:block/{ib}" for v in ibs.values()) and bm["elements"] == []
                  and all("layers" not in key for key in ibs) and len(item["elements"]) > 0
                  and [(int(f["count"]), f["conditions"][0]["properties"]["layers"]) for f in fns] == [(k, str(k)) for k in range(2, G.IB_MAX + 1)]
                  and all(f"block.radaraddon.{ib}" in lg and "radaraddon.track.layers_full" in lg and "radaraddon.track.skirt_ib" in lg for lg in langs)
                  and f'"{ib}"' in mod and "TrackIbBlock(" in mod and f'"{ib}".equals(id.getPath())' in
                  (SRC / "mixin/cbc/MixinPartialBlockDamageManager.java").read_text(encoding="utf-8"),
                  f"{ib}: IB-1 新方块注册 / 方块状态（空模型，不画安装板）/ 物品模型 / 按层数掉落（2–{G.IB_MAX}）/ 语言 / CBC 不打坏完好履带齐全")
        if kind == G.BIG_KIND:
            # BE-1 大诱导轮 / 大主动轮：新方块注册 / 方块实体 / 渲染器 / 方块状态（空模型）/ 物品模型 / 掉落 / 语言 / CBC 不打坏；geo 骨骼 = bigend
            BEm = load("tr_bigend", ART / "bigend.py")
            mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
            setup = (SRC / "client/screen/ClientSetup.java").read_text(encoding="utf-8")
            mix = (SRC / "mixin/cbc/MixinPartialBlockDamageManager.java").read_text(encoding="utf-8")
            bgeo = json.loads((RES / "assets/radaraddon/geo/track_big_end.geo.json").read_text(encoding="utf-8"))
            bnames = {b["name"] for b in bgeo["minecraft:geometry"][0]["bones"]}
            tbe = (WHEEL / "TrackBigEnd.java").read_text(encoding="utf-8")
            jn = set(re.findall(r'"([a-z_]+)"', re.search(r"NAMES = \{([^}]*)\}", tbe).group(1)))
            bm = json.loads((RES / "assets/radaraddon/models/block/track_big_end.json").read_text(encoding="utf-8"))
            ok = jn == set(BEm.BONES) and jn <= bnames and bm["elements"] == [] and "TrackBigEndRenderer::new" in setup and '"track_big_end"' in mod
            for code, bname in G.BIG_BLOCKS.items():
                bbs = json.loads((RES / f"assets/radaraddon/blockstates/{bname}.json").read_text(encoding="utf-8"))["variants"]
                item = json.loads((RES / f"assets/radaraddon/models/item/{bname}.json").read_text(encoding="utf-8"))
                langs = [json.loads((RES / f"assets/radaraddon/lang/{lg}.json").read_text(encoding="utf-8")) for lg in ("zh_cn", "en_us")]
                ok = ok and len(bbs) == 8 and all(v["model"] == "radaraddon:block/track_big_end" for v in bbs.values()) and len(item["elements"]) > 0 \
                    and (RES / f"data/radaraddon/loot_tables/blocks/{bname}.json").is_file() and f'"{bname}"' in mod \
                    and f'"{bname}".equals(id.getPath())' in mix and all(f"block.radaraddon.{bname}" in lg and "radaraddon.track.skirt_big" in lg for lg in langs)
            check(ok, "BE-1 大诱导轮 / 大主动轮：注册 / 方块实体 / 渲染器 / 方块状态（空模型）/ 物品模型 / 掉落 / 语言 / CBC 不打坏齐全，骨骼表 Java = bigend = geo")
        if kind == G.IL_KIND:
            # IL-1 重型交错负重轮履带：新方块的方块状态 / 物品模型 / 掉落 / 语言都在，物品图标画交错轮（没有原来那组双负重轮）
            ilb = G.IL_BLOCK
            item = json.loads((RES / f"assets/radaraddon/models/item/{ilb}.json").read_text(encoding="utf-8"))
            langs = [json.loads((RES / f"assets/radaraddon/lang/{lg}.json").read_text(encoding="utf-8")) for lg in ("zh_cn", "en_us")]
            check((RES / f"assets/radaraddon/blockstates/{ilb}.json").is_file() and (RES / f"data/radaraddon/loot_tables/blocks/{ilb}.json").is_file()
                  and len(item["elements"]) > 0 and all(f"block.radaraddon.{ilb}" in lg and "radaraddon.track.bogie.interleave" in lg for lg in langs)
                  and f'"{ilb}"' in (SRC / "RadarAddonMod.java").read_text(encoding="utf-8"),
                  f"{ilb}: 新方块注册 / 方块状态 / 物品模型 / 掉落 / 语言齐全")
        bs = json.loads((RES / f"assets/radaraddon/blockstates/{name}.json").read_text(encoding="utf-8"))["variants"]
        rot = {"north": 0, "east": 90, "south": 180, "west": 270}
        want_v = {(True, True): "mid", (False, True): "front", (True, False): "rear", (False, False): "single"}
        ok = len(bs) == 64
        for f, base in rot.items():
            for side in ("left", "right"):
                for fr in (False, True):
                    for bk in (False, True):
                        for sk in (False, True):
                            v = bs.get(f"back={str(bk).lower()},facing={f},front={str(fr).lower()},side={side},skirt={str(sk).lower()}")
                            want = (base + (180 if side == "left" else 0)) % 360
                            model = (f"radaraddon:block/{name}_{want_v[(fr, bk)]}" + ("_m" if side == "left" else "")) if sk \
                                else f"radaraddon:block/{name}_bare"
                            ok = ok and v is not None and v.get("y", 0) == want and v["model"] == model
        check(ok, f"{name}: 方块状态 64 个变体（车头格 / 车尾格 / 中间 / 单独 × 左右 × 侧裙；左侧 = 绕 Y 转 180° + z 镜像模型；拆侧裙 = bare）")
        loot = json.loads((RES / f"data/radaraddon/loot_tables/blocks/{name}.json").read_text(encoding="utf-8"))
        check(loot["pools"][0]["entries"][0]["name"] == f"radaraddon:{name}", f"{name}: 掉落自己")
        item = json.loads((RES / f"assets/radaraddon/models/item/{name}.json").read_text(encoding="utf-8"))
        check(all(-16 <= v <= 32 for e in item["elements"] for v in e["from"] + e["to"]), f"{name}: 物品模型坐标在 −16..32")
        for v in G.BLOCK_VARIANTS:
            for m in (("",) if v == "bare" else ("", "_m")):
                block = json.loads((RES / f"assets/radaraddon/models/block/{name}_{v}{m}.json").read_text(encoding="utf-8"))
                check(block["textures"]["track"] == "radaraddon:block/track" and all(e["from"][0] >= -0.06 and e["to"][0] <= 16.06
                      for e in block["elements"]), f"{name}_{v}{m}: 静态模型贴本 mod 贴图、x 不出方块")
                west = [e for e in block["elements"] if "west" in e["faces"] and e["from"][0] < 0.1]
                check(len(west) == 1 and abs(west[0]["to"][0] - (k["plate"] + 8)) < 0.06, f"{name}_{v}{m}: 安装板内侧面（轴孔）+ 外侧面在 x {k['plate'] + 8:g}")
                skirt = [e for e in block["elements"] if e["from"][0] > 13.9]
                check(bool(skirt) == (v != "bare"), f"{name}_{v}{m}: " + ("拆侧裙只剩安装板" if v == "bare" else "有外侧侧裙"))
        # 车头格斜切：斜边下端接下半截侧裙前沿（z −4, y 3），上端接上半截前下角（z −9, y 8），外侧面用素板
        bevel = [e for e in G.statics(kind, "front") if e["rot"]]
        ok = len(bevel) == 1
        if ok:
            e = bevel[0]
            a = math.radians(e["rot"])
            ends = []
            for zz in (e["from"][2], e["to"][2]):
                dz, dy = zz - e["origin"][2], e["from"][1] - e["origin"][1]
                ends.append((e["origin"][1] + dy * math.cos(a) - dz * math.sin(a), e["origin"][2] + dy * math.sin(a) + dz * math.cos(a)))
            ends.sort()
            ok = (abs(ends[0][0] - 3) < 1e-9 and abs(ends[0][1] - G.BEVEL_Z) < 1e-9 and abs(ends[1][0] - 8) < 1e-9
                  and abs(ends[1][1] + 9) < 1e-9 and e["faces"]["east"] == "skirt_plain")
        check(ok, f"{name}: 车头斜切板两端正好接上下两块侧裙（无缺口），外侧素板")
    check('"textures/block/track.png"' in geo_model and '"animations/track.animation.json"' in geo_model,
          "TrackGeoModel：共用贴图 / 动画资源名对得上")
    check('"track_h".equals(be.kind().id)' in geo_model, "TrackGeoModel 按 kind id 选重型 geo")
    png = RES / "assets/radaraddon/textures/block/track.png"
    from PIL import Image
    im = Image.open(png).convert("RGBA")
    check(im.size == (G.TEX, G.TEX) and im.getchannel("A").getextrema()[0] == 255, f"贴图 {G.TEX}×{G.TEX}（每模型像素 1 个贴图像素）、全不透明")
    mk = Image.open(RES / "assets/radaraddon/textures/block/track_mark.png").convert("RGBA")
    lo, hi = mk.getchannel("A").getextrema()
    check(mk.size == (32, 16) and lo < 64 and hi > 150, "履带印贴图 32×16（压痕 + 拖痕），半透明")
    fx = (SRC / "client/TrackEffects.java").read_text(encoding="utf-8")
    check('"textures/block/track_mark.png"' in fx and "MultiBufferSource.immediate(new BufferBuilder(" in fx and "AFTER_ENTITIES" in fx
          and "isLiveMinecraftLevel" in fx, "履带印：自有缓冲、AFTER_ENTITIES 画、真实世界才出（FakeLevel 不出）")
    mrt = (SRC / "client/TrackMarkRenderType.java").read_text(encoding="utf-8")
    check("BUFFERS.getBuffer(TrackMarkRenderType.get(MARK))" in fx and "entityTranslucent(MARK)" not in fx
          and ".setWriteMaskState(COLOR_WRITE)" in mrt and "COLOR_DEPTH_WRITE" not in mrt and ".setTransparencyState(TRANSLUCENT_TRANSPARENCY)" in mrt
          and "public final class TrackMarkRenderType extends RenderType" in mrt,
          "履带印只写颜色不写深度（用户 10-31：冰面上的印把冰挖成洞、透出海底；冰 / 水在 AFTER_ENTITIES 之后才画）")


BOGIE_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class TrackBogieCheck {
  static WheelSpec spec(int cell, int side, int flags, long nanos) {
    WheelVec a = new WheelVec(side == 0 ? 0.0 : 4.0, 64.6, cell + 0.5);
    WheelCommand c = new WheelCommand(0, 0, 1, Double.NaN, 0, 0, Double.NaN, flags);
    return new WheelSpec(side * 100 + cell, a, new WheelVec(0, 0, -1), WheelKind.TRACK_LIGHT,
      new WheelGround(0, 0, 0, -1, 0, new double[]{63, 63}, nanos), c, nanos);
  }
  static String mates(int n, boolean[] lost, int stale, boolean stickyBits) {
    WheelSpec[] s = new WheelSpec[2 * n];
    boolean[] bearing = new boolean[2 * n];
    long now = 2_000_000_000L;
    for (int side = 0; side < 2; side++) for (int i = 0; i < n; i++) {
      int j = TrackBogie.mate(i, n);
      // stickyBits：没按负重轮打坏重算角色（旧标志还挂着），求解器也要配不上
      int role = j < 0 ? 0 : TrackBogie.role(i, n, !stickyBits && lost[i], !stickyBits && lost[j]);
      int f = role | (lost[i] ? WheelCommand.TRACK_LOST : 0);
      WheelSpec sp = spec(i, side, f, side * n + i == stale ? 0L : now);
      s[side * n + i] = sp;
      bearing[side * n + i] = !sp.cmd().stowed();
    }
    int[] m = TrackBogie.mates(s, bearing, now);
    return m == null ? "null" : java.util.Arrays.toString(m).replace(" ", "");
  }
  public static void main(String[] a) {
    WheelKind[] kinds = {WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY};
    double[] us = {-9.4, -2.24, -1.68, 0.0, 0.7, 2.338, 3.12};
    for (WheelKind k : kinds) for (double uf : us) for (double ur : us) for (int h = 0; h < 3; h++) for (int r = 0; r < 2; r++) {
      double hf = 0.2 * h, hr = (0.2 * h + 0.13 * r) % 0.5;
      double[] g = TrackPose.bogie(k, uf, ur, hf, hr, r == 1);
      StringBuilder sb = new StringBuilder("P " + k.id + " " + uf + " " + ur + " " + hf + " " + hr + " " + r);
      for (double v : g) sb.append(" ").append(v);
      System.out.println(sb);
    }
    for (int n = 1; n <= 9; n++) for (int i = 0; i < n; i++)
      System.out.println("M " + n + " " + i + " " + TrackBogie.mate(i, n) + " " + TrackBogie.role(i, n, false, false) + " "
        + TrackBogie.role(i, n, true, false) + " " + TrackBogie.role(i, n, false, true) + " " + TrackBogie.pairs(n));
    boolean[] none = new boolean[6], lost2 = new boolean[6];
    lost2[2] = true;
    System.out.println("X all " + mates(6, none, -1, false));
    System.out.println("X lost2 " + mates(6, lost2, -1, false));
    System.out.println("X sticky " + mates(6, lost2, -1, true));
    System.out.println("X stale3 " + mates(6, none, 3, false));
    System.out.println("X five " + mates(5, new boolean[5], -1, false));
    WheelCommand lc = new WheelCommand(0, 0, 1, Double.NaN, 0, 0, Double.NaN, WheelCommand.TRACK_LOST | WheelCommand.TRACK_BOGIE_FRONT);
    System.out.println("C " + lc.track() + " " + lc.stowed());
    // 软限位 D 是 springs 的入参：固定 0.75 px（R1–R3 轻型 D）。F R4 起轻型 D 0.5 px，下面"越限仍两轮着地"的几组输入另一轮会卸到 0，测不到两轮式
    double k = 1000.0, cc = 40.0, cr = 90.0, d = 0.75 / 16.0, ks = TrackBogie.STOP * k;
    double[] o = new double[4], o2 = new double[4];
    int r1 = TrackBogie.springs(true, true, 0.12, 0.09, 0, 0, k, cc, cr, d, 9, 0, false, o);
    System.out.println("S inLimit " + r1 + " " + o[0] + " " + o[1] + " " + k * 0.105);
    int r2 = TrackBogie.springs(true, true, 0.20, 0.05, 0, 0, k, cc, cr, d, 9, 0, false, o);
    double e = 0.075 - d;
    System.out.println("S beyond " + r2 + " " + o[0] + " " + o[1] + " " + (k * 0.125 + 0.5 * ks * e) + " " + (k * 0.125 - 0.5 * ks * e));
    int r3 = TrackBogie.springs(true, false, 0.20, 0, 0, 0, k, cc, cr, d, 9, 0, false, o);
    System.out.println("S single " + r3 + " " + o[0] + " " + o[1] + " " + 2 * k * ks * (0.20 - d) / (2 * k + ks));
    int r4 = TrackBogie.springs(true, false, 0.5 * d, 0, 0, 0, k, cc, cr, d, 9, 0, false, o);
    System.out.println("S slack " + r4 + " " + o[0]);
    // 两轮式 Fb = k·P − ks·e/2 正好 0 的那一点：k(xa + xb) = ks((xa − xb)/2 − D) → xb；两轮式与单轮式的 Fa 在这里连续
    double xa = 0.25, xb = (ks * (xa / 2 - d) - k * xa) / (k + ks / 2);
    TrackBogie.springs(true, true, xa, xb, 0, 0, k, cc, cr, d, 9, 0, false, o);
    TrackBogie.springs(true, false, xa, 0, 0, 0, k, cc, cr, d, 9, 0, false, o2);
    System.out.println("S switch " + xb + " " + o[0] + " " + o[1] + " " + o2[0]);
    TrackBogie.springs(true, true, 0.12, 0.09, 0.1, 0.3, k, cc, cr, d, 9, 0, false, o);
    System.out.println("S dampSame " + (o[0] - k * 0.105) + " " + (o[1] - k * 0.105) + " " + cc * 0.2 + " " + o[3]);
    TrackBogie.springs(true, true, 0.12, 0.09, 0.3, -0.1, k, cc, cr, d, 9, 0, false, o);
    System.out.println("S dampMixed " + (o[0] - k * 0.105) + " " + (o[1] - k * 0.105) + " " + 0.5 * (cc * 0.3 - cr * 0.1) + " " + o[3]);
    TrackBogie.springs(true, true, 0.30, 0.26, 0, 0, k, cc, cr, d, 0.2, 4.0, false, o);
    System.out.println("S bump " + o[0] + " " + o[1] + " " + (k * 0.28 + 4.0 * k * 0.08) + " " + o[2]);
    // F R2 重型限位块挂在每只臂上：一臂过 bumpAt、支点没过 → 两臂的限位块力平均后平分；只一轮着地 → 那只臂自己的
    double ea = 0.10 - d, fa0 = k * 0.20 + 0.5 * ks * ea, fb0 = k * 0.20 - 0.5 * ks * ea;
    TrackBogie.springs(true, true, 0.30, 0.10, 0, 0, k, cc, cr, d, 0.2, 4.0, true, o);
    TrackBogie.springs(true, true, 0.30, 0.10, 0, 0, k, cc, cr, d, 0.2, 4.0, false, o2);
    System.out.println("S armBump " + (o[0] - fa0) + " " + (o[1] - fb0) + " " + 0.5 * 4.0 * k * 0.10 + " " + (o2[0] - fa0) + " " + (o2[1] - fb0));
    TrackBogie.springs(true, false, 0.30, 0, 0, 0, k, cc, cr, d, 0.2, 4.0, true, o);
    System.out.println("S armSingle " + o[0] + " " + (2 * k * ks * (0.30 - d) / (2 * k + ks) + 4.0 * k * 0.10));
    System.out.println("S armKinds " + (TrackBogie.armStops(WheelKind.TRACK_HEAVY) ? 1 : 0) + " " + (TrackBogie.armStops(WheelKind.TRACK_LIGHT) ? 1 : 0));
    // F R4 摆角限位刚度按车型（轻 16k、重 6k）：越限那段 Fa / Fb = k·P ± stop·k·e/2
    TrackBogie.springs(true, true, 0.12, 0.02, 0, 0, k, cc, cr, d, 9, 0, false, TrackBogie.stop(WheelKind.TRACK_LIGHT), o);
    System.out.println("S stopRate " + o[0] + " " + o[1] + " " + (k * 0.07 + 0.5 * 16.0 * k * (0.05 - d)) + " " + (k * 0.07 - 0.5 * 16.0 * k * (0.05 - d))
      + " " + TrackBogie.stop(WheelKind.TRACK_LIGHT) + " " + TrackBogie.stop(WheelKind.TRACK_HEAVY));
  }
}
"""


BONES_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class TrackBonesCheck {
  public static void main(String[] a) throws Exception {
    System.out.println("C " + TrackBones.DEAD_TILT + " " + TrackBones.DEAD_SLIDE + " " + TrackBones.ARM_MID_X + " " + TrackBones.BOOM_MID_X + " "
      + TrackPose.TBAR_R + " " + TrackPose.PLATE_TOP + " " + TrackPose.PLATE_HALF + " " + String.join(",", TrackBones.NAMES));
    for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(a[0]))) {
      String[] f = line.trim().split(" ");
      WheelKind k = f[0].equals("track_h") ? WheelKind.TRACK_HEAVY : WheelKind.TRACK_LIGHT;
      boolean right = f[2].equals("1"), front = f[3].equals("1"), back = f[4].equals("1"), skirt = f[7].equals("1"), paired = f[9].equals("1");
      double comp = Double.parseDouble(f[1]), hydro = Double.parseDouble(f[8]), bc = Double.parseDouble(f[10]), bh = Double.parseDouble(f[11]);
      TrackPose p = TrackPose.of(k, comp, 0.37, right, front, back, Integer.parseInt(f[5]), Integer.parseInt(f[6]), skirt, hydro, Integer.parseInt(f[23]),
          Integer.parseInt(f[24]));
      // 同 TrackRenderer.preRender：组内车头格的平衡肘按后一格自己的画面减震 / 液气（TU-1 A 按本格减震：p.roadPosY 加回下移）
      boolean vv = f[22].equals("1");
      double uf = p.roadDrop == 0.0 ? p.roadPosY : p.roadPosY + p.roadDrop;
      double[] bg = Double.isNaN(bc) ? null : vv ? TrackPose.vvss(k, uf, TrackPose.lift(k, bc, bh), right)
          : TrackPose.bogie(k, uf, TrackPose.lift(k, bc, bh), hydro, bh, right);
      // VB-1 大号 VVSS：本格在大组里 / 组头格 4 格压缩（同 TrackRenderer.vvbPose：本格 = uf，后 3 格按 TrackPose.lift）
      boolean vvBig = f.length > 26 && f[26].equals("1");
      double[] vvb = f.length > 27 && !f[27].equals("NaN") ? TrackPose.vvb(uf, TrackPose.lift(k, Double.parseDouble(f[28]), hydro),
          TrackPose.lift(k, Double.parseDouble(f[29]), hydro), TrackPose.lift(k, Double.parseDouble(f[30]), hydro), right) : null;
      // IB-1 大号交错：整排层数、本格大轮轴（ibLayout 那份）、两根轴的抬高
      int ib = f.length > 31 ? Integer.parseInt(f[31]) : 0;
      double[] ibSlot = ib > 0 ? new double[]{Double.parseDouble(f[32]), Double.parseDouble(f[33]), Double.parseDouble(f[34]), Double.parseDouble(f[35])} : null;
      double[] ibLift = ib > 0 ? new double[]{Double.parseDouble(f[36]), Double.parseDouble(f[37])} : null;
      TrackBones b = TrackBones.of(k, p, right, paired, bg, f[12].equals("1"), Double.parseDouble(f[13]), f[14].equals("1"), f[15].equals("1"), Double.NaN,
          f[16].equals("1"), new double[]{Double.parseDouble(f[17]), Double.parseDouble(f[18]), Double.parseDouble(f[19]), Double.parseDouble(f[20])},
          f[21].equals("1"), vv, f.length <= 25 || f[25].equals("1"), vvb, vvBig, ib, ibSlot, ibLift);
      StringBuilder sb = new StringBuilder("B " + b.stub);
      for (int i = 0; i < TrackBones.NAMES.length; i++)
        sb.append(" ").append(b.posY[i]).append(" ").append(b.posZ[i]).append(" ").append(b.rotX[i]).append(" ").append(b.hidden[i] ? 0 : 1)
          .append(" ").append(b.scaleZ[i]).append(" ").append(b.rotY[i]).append(" ").append(b.rotZ[i]).append(" ").append(b.posX[i]);
      System.out.println(sb);
    }
  }
}
"""


def bones_checks(AC, jdk):
    """M1 渲染器骨骼最终姿态（调生产 TrackBones，纯 Java；TrackRenderer 逐骨骼照搬它）：animcheck.mount_cases 全表（每种格 × 左右 × 端轮偏移
    × 减震 × 液气 0 / 半 / 满 × 挡泥板 × 完好 / 端轮打坏歪 / 端轮掉了断轴 / 负重轮打坏（甩带光轮 / 搭在履带上）+ 平衡肘组）逐值 = geometry.render_pose；
    再拿 Java 的输出按模型几何（animcheck.Mount）断言：每根画出来的臂远端离它那个轮子画出来的轮轴 ≤ 0.5 px、液气支柱接住端头、枢轴在安装板上。"""
    G = AC.G
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for TrackBones checks")
        return
    java = str(Path(javac).with_name("java" + suffix))
    cells, index = [], []
    for kind in G.KINDS:
        for name, c, m in AC.mount_cases(kind):
            index.append((kind, name, len(cells), len(cells) + 1 if m else None))
            cells.append((kind, c))
            if m:
                cells.append((kind, m))
    # IL-1 重型交错负重轮履带：只核对逐值一致（不进 mount_sweep 的臂接点表，交错的扭杆臂对准梁中点 = 负重轮心）
    cells += [(G.IL_KIND, c) for c in AC.il_cases()]
    # CH-1 克里斯蒂悬挂履带：大胶胎负重轮照搬负重轮姿态（只核对逐值一致）
    cells += [(kind, c) for kind in G.KINDS for c in AC.ch_cases(kind)]
    # VV-1 谢尔曼 VVSS：辐条轮照搬负重轮姿态（VVSS 组本身在 mount_cases 里，臂接点一起查）
    cells += [(G.VV_KIND, c) for c in AC.vv_cases()]
    # VV-3 托带轮不画（上段从上面过）的 VVSS 组头格：托带轮 / 支臂藏起来、不转
    cells += [(kind, dict(c, vv_roller=False)) for kind, c in list(cells) if c.get("vvss") and c["bogie"] is not None]
    # VB-1 大号 VVSS 大组：组头格（4 格压缩、托带轮画 / 不画）+ 组里其余格（不画自己的轮），左右 × 自带 / 再加下移
    sc, top, dr = G.static_comp(G.VV_KIND), G.KINDS[G.VV_KIND]["travel"], -G.bogie_droop(G.VV_KIND) / G.PX
    for right in (True, False):
        for drop in (G.VVB_DROP, G.VVB_DROP + 5):
            for c4 in ([sc] * 4, [top, dr, top, dr], [dr, top, sc, 0.0]):
                for roller in (True, False):
                    cells.append((G.VV_KIND, AC._cell(c4[0], right, True, True, (0, 0), False, paired=True, vvss=True, drop=drop, vv_big=True,
                                                      vvb4=c4, vv_roller=roller)))
                cells.append((G.VV_KIND, AC._cell(c4[1], right, True, True, (0, 0), False, paired=True, vvss=True, drop=drop, vv_big=True)))
    # IB-1 大号交错：1–4 层 × 左右 × 自带 / 再加下移 × 减震 × 两根轴的格内 z / 有没有 × 抬高 × 中间格 / 端格（含大端轮）+ 负重轮打坏搭在履带上
    top_h = G.KINDS[G.IB_KIND]["travel"]
    for layers in (1, 2, 3, 4):
        for right in (True, False):
            for drop in (G.IB_DROP, G.IB_DROP + 5):
                for comp in (G.static_comp(G.IB_KIND), top_h, 0.0):
                    for slot in ((-3.0, 5.5, False, False), (2.0, 0.0, False, True), (0.0, -6.0, True, False), (0.0, 0.0, True, True)):
                        for lift in ((0.0, 0.0), (0.7, 1.3)):
                            cells.append((G.IB_KIND, AC._cell(comp, right, True, True, (0, 0), False, drop=drop, ib=layers, ib_slot=slot, ib_lift=lift)))
                    cells.append((G.IB_KIND, AC._cell(comp, right, False, True, (0, 6), False, drop=drop, big=1, ib=layers,
                                                      ib_slot=(4.0, 0.0, False, True), ib_lift=(0.2, 0.0))))
                cells.append((G.IB_KIND, AC._cell(0.0, right, True, True, (0, 0), False, drop=drop, road_dead=True, road_rest=-9.0, ib=layers,
                                                  ib_slot=(-3.0, 5.5, False, False))))
    b01 = lambda v: "1" if v else "0"
    lines = []
    for kind, c in cells:
        bc, bh = c["bogie"] if c["bogie"] is not None else (float("nan"), float("nan"))
        rest = c["road_rest"] if c["road_rest"] is not None else float("nan")
        lines.append(f"{G.KINDS[kind]['id']} {c['comp']!r} {b01(c['right'])} {b01(c['front'])} {b01(c['back'])} {c['off'][0]} {c['off'][1]} "
                     f"{b01(c['skirt'])} {c['hydro']!r} {b01(c['paired'])} {bc!r} {bh!r} {b01(c['road_dead'])} {rest!r} {b01(c['end_dead'])} "
                     f"{b01(c['end_gone'])} {b01(c.get('interleave'))} {c['il_slot'][0]!r} {c['il_slot'][1]!r} "
                     f"{1.0 if c['il_slot'][2] else 0.0} {1.0 if c['il_slot'][3] else 0.0} {b01(c.get('christie'))} {b01(c.get('vvss'))} {c.get('drop', 0)} {c.get('big', 0)} {b01(c.get('vv_roller', True))} {b01(c.get('vv_big'))} "
                     f"{' '.join(repr(x) for x in c['vvb4']) if c.get('vvb4') else 'NaN NaN NaN NaN'} "
                     f"{c.get('ib', 0)} {c['ib_slot'][0]!r} {c['ib_slot'][1]!r} {1.0 if c['ib_slot'][2] else 0.0} {1.0 if c['ib_slot'][3] else 0.0} "
                     f"{c['ib_lift'][0]!r} {c['ib_lift'][1]!r}".replace("nan", "NaN"))
    src = [WHEEL / f"{n}.java" for n in PURE + ["TrackBones"]]
    with tempfile.TemporaryDirectory(prefix="radar-track-bones-") as folder:
        h = Path(folder) / "TrackBonesCheck.java"
        h.write_text(BONES_HARNESS, encoding="utf-8")
        cfg = Path(folder) / "cells.txt"
        cfg.write_text("\n".join(lines) + "\n", encoding="utf-8")
        missing = [str(p) for p in src if not p.is_file()]
        r = None if missing else subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(h)], capture_output=True, text=True)
        if r is None or r.returncode != 0:
            check(False, "M1 TrackBones 编译：" + (f"缺 {missing}" if missing else r.stderr[-600:]))
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackBonesCheck", str(cfg)],
                             check=True, capture_output=True, text=True).stdout.splitlines()
    f = out[0].split()
    names = f[8].split(",")
    check(abs(float(f[1]) - G.DEAD_TILT) < 1e-12 and abs(float(f[2]) - G.DEAD_SLIDE) < 1e-12 and abs(float(f[3]) - G.ARM_MID_X) < 1e-12
          and abs(float(f[4]) - G.BOOM_MID_X) < 1e-12 and abs(float(f[5]) - G.TBAR_R) < 1e-12 and float(f[6]) == G.PLATE_TOP
          and float(f[7]) == G.PLATE_HALF and tuple(names) == G.RENDER_BONES,
          "M1 TrackBones 常数 = geometry（打坏歪多少 / 顺轴滑出、臂 / 撑臂接点层、八角端头、安装板范围、骨骼表）")
    poses, worst, bad = [], 0.0, 0
    for (kind, c), line in zip(cells, out[1:]):
        v = line.split()
        stub = int(v[1])
        rp = {"stub": names[stub] if stub >= 0 else None}
        for i, n in enumerate(names):
            y, z, rx, vis, sc, ry, rz, px = v[2 + 8 * i: 10 + 8 * i]
            rp[n] = (float(y), float(z), float(rx), vis == "1", float(sc), float(ry), float(rz), float(px))
        poses.append(rp)
        pp = AC.cell_pose(kind, c)
        if pp["stub"] != rp["stub"] or any(pp[n][3] != rp[n][3] for n in names):
            bad += 1
            continue
        for n in names:
            a, b = pp[n], rp[n]
            worst = max(worst, *(abs(a[j] - b[j]) for j in (0, 1, 2, 4, 5, 6, 7)))
    check(len(out) == len(cells) + 1 and bad == 0 and worst < 1e-9,
          f"M1 TrackBones 与 geometry.render_pose 逐值一致（{len(cells)} 格：骨骼位置 / 转角 / 歪 / 拉伸 / 显隐 / 断轴，最大差 {worst:.1e}，不符 {bad}）")
    for kind in G.KINDS:
        rows = [(poses[ic], poses[im] if im is not None else None) for k, _, ic, im in index if k == kind]
        probs, gaps, n = AC.mount_sweep(kind, poses=rows)
        g = "，".join(f"{a} {gaps[a]:.2f}" for a in ("road_arm", "idler_arm", "idler_boom", "bogie_arm_f", "bogie_arm_r") if a in gaps)
        check(not probs and n == len(rows) and all(x <= AC.ARM_TOL for x in gaps.values()),
              f"M1 {kind}: 生产 TrackBones {n} 个状态每根画出来的臂远端都在画出来的轮轴上（最大 px：{g}；≤ {AC.ARM_TOL}）、"
              f"支柱接住端头、扭杆 / 曲柄端头 / 撑臂枢轴 / 平衡肘支架在安装板上" + ("" if not probs else "：" + "；".join(probs[:4])))


def bogie_checks(G, jdk):
    """TR-6 F 平衡肘（调生产 TrackPose.bogie / TrackBogie，纯 Java）：画面姿态 Java = geometry.bogie_pose 逐值；配对 / 角色（F2：负重轮打坏的格
    不配、同组那格回独立；求解器按挂点配对、负重轮没了 / 没刷新的配不上）；软限位 LCP（限位内平分、越限、单轮式、两式连续、阻尼、支架限位块）。"""
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for TrackBogie checks")
        return
    java = str(Path(javac).with_name("java" + suffix))
    src = [WHEEL / f"{n}.java" for n in PURE + ["TrackBogie", "WheelSpec", "WheelTune", "WheelCommand", "WheelGround", "WheelContact", "WheelHeightProbe"]]
    with tempfile.TemporaryDirectory(prefix="radar-track-bogie-") as folder:
        h = Path(folder) / "TrackBogieCheck.java"
        h.write_text(BOGIE_HARNESS, encoding="utf-8")
        missing = [p.name for p in src if not p.is_file()]
        r = None if missing else subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(h)], capture_output=True, text=True)
        if missing or r.returncode != 0:
            check(False, "F TrackBogie / TrackPose.bogie 编译：" + (f"缺 {missing}" if missing else r.stderr[-600:]))
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackBogieCheck"],
                             check=True, capture_output=True, text=True).stdout
    by_id = {v["id"]: k for k, v in G.KINDS.items()}
    worst, npose, mate_bad, nm, X, S, C = 0.0, 0, 0, 0, {}, {}, None
    keys = ("bogie_bracket", "bogie_arm_f", "bogie_arm_r", "bogie_spring")
    for line in out.splitlines():
        f = line.split()
        if f[0] == "P":
            kind, uf, ur, hf, hr, r = by_id[f[1]], float(f[2]), float(f[3]), float(f[4]), float(f[5]), f[6] == "1"
            jv = list(map(float, f[7:]))
            p = G.bogie_pose(kind, uf, ur, hf, hr, r)
            pv = [p[keys[0]][0], p[keys[0]][1]] + [v for b in keys[1:] for v in (p[b][0], p[b][1], p[b][2], p[b][4])]
            worst = max(worst, max(abs(x - y) for x, y in zip(jv, pv)))
            npose += 1
        elif f[0] == "M":
            n, i, j, ro, rl, rm, pairs = map(int, f[1:])
            want = G.bogie_mate(i, n)
            role = 0 if want < 0 else (8 if want > i else 16)
            mate_bad += j != want or ro != role or rl != 0 or rm != 0 or pairs != max(0, (n - 2) // 2)
            nm += 1
        elif f[0] == "X":
            X[f[1]] = f[2]
        elif f[0] == "S":
            S[f[1]] = [float(v) for v in f[2:]]
        elif f[0] == "C":
            C = (int(f[1]), f[2] == "true")
    check(npose == 2 * 7 * 7 * 3 * 2 and worst < 1e-9,
          f"F 平衡肘画面姿态 TrackPose.bogie 与 geometry.bogie_pose 逐值一致（{npose} 组：两轮减震 / 液气 / 左右，最大差 {worst:.1e}）")
    check(nm == 45 and mate_bad == 0, f"F 配对 TrackBogie.mate / role 与 geometry.bogie_mate 同式：中间格从车头两两一组、奇数剩一格独立、负重轮打坏的格和同组格不配（{nm} 组，不符 {mate_bad}）")
    check(X.get("all") == "[-1,2,1,4,3,-1,-1,8,7,10,9,-1]" and X.get("five") == "[-1,2,1,-1,-1,-1,7,6,-1,-1]",
          f"F 求解器按标志 + 挂点配对（6 格两组、5 格一组 + 一格独立，两侧各配各的）：{X.get('all')} / {X.get('five')}")
    check(X.get("lost2") == "[-1,-1,-1,4,3,-1,-1,-1,-1,10,9,-1]" and X.get("sticky") == X.get("lost2") and C == (4, True),
          f"F2 负重轮打坏（TRACK_LOST）的格不配、同组那格回独立（标志没重算也配不上：TRACK_LOST 清掉平衡肘位、本格不承重）：{X.get('lost2')} / {X.get('sticky')}")
    check(X.get("stale3") == "[-1,2,1,-1,-1,-1,-1,8,7,10,9,-1]", f"F 同组那格没刷新（过期）→ 另一格独立：{X.get('stale3')}")
    ok = (S["inLimit"][0] == 0 and abs(S["inLimit"][1] - S["inLimit"][3]) < 1e-9 and abs(S["inLimit"][2] - S["inLimit"][3]) < 1e-9
          and S["beyond"][0] == 0 and abs(S["beyond"][1] - S["beyond"][3]) < 1e-9 and abs(S["beyond"][2] - S["beyond"][4]) < 1e-9
          and S["single"][0] == 1 and abs(S["single"][1] - S["single"][3]) < 1e-9 and S["single"][2] == 0
          and S["slack"][0] == 1 and S["slack"][1] == 0
          and abs(S["switch"][2]) < 1e-9 and abs(S["switch"][1] - S["switch"][3]) < 1e-9)
    check(ok, "F 软限位 LCP（调生产 TrackBogie.springs）：限位内两轮平分 k·P；越限 Fa / Fb = k·P ± ks·e/2；只一轮着地 Fa = 2k·ks(xa−D)/(2k+ks)、"
              "xa ≤ D 为 0；两轮式另一轮正好卸到 0 处与单轮式连续")
    ok = (abs(S["dampSame"][0] - S["dampSame"][2]) < 1e-9 and abs(S["dampSame"][1] - S["dampSame"][2]) < 1e-9 and abs(S["dampSame"][3] - 0.2) < 1e-12
          and abs(S["dampMixed"][0] - S["dampMixed"][2]) < 1e-9 and abs(S["dampMixed"][1] - S["dampMixed"][2]) < 1e-9
          and abs(S["bump"][0] - S["bump"][2]) < 1e-9 and abs(S["bump"][1] - S["bump"][2]) < 1e-9 and abs(S["bump"][3] - 0.28) < 1e-12)
    check(ok, "F 阻尼按两轮压缩速度的平均（同向 = c·(va+vb)/2；一压一伸各按自己的压缩 / 回弹系数再平均）两轮各一份；限位块挂在支架上（按支点压缩），两轮平分")
    ok = (abs(S["armBump"][0] - S["armBump"][2]) < 1e-9 and abs(S["armBump"][1] - S["armBump"][2]) < 1e-9
          and abs(S["armBump"][3]) < 1e-9 and abs(S["armBump"][4]) < 1e-9
          and abs(S["armSingle"][0] - S["armSingle"][1]) < 1e-9 and S["armKinds"] == [1.0, 0.0])
    check(ok, "F R2 重型限位块挂在每只臂上（TrackBogie.armStops：重型是、轻型否）：一臂过限位块起点、支点没过时两臂的限位块力平均后平分"
              "（按支点为 0）；只一轮着地时那只臂自己的限位块")
    sr = S.get("stopRate", [])
    check(len(sr) == 6 and abs(sr[0] - sr[2]) < 1e-9 and abs(sr[1] - sr[3]) < 1e-9 and sr[4:] == [16.0, 6.0],
          f"F R4 支架摆角限位刚度按车型（TrackBogie.stop：轻 16k、重 6k）：越限 Fa / Fb = k·P ± stop·k·e/2（调生产 springs 带 stop 的重载）：{sr}")


ROLLER_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class TrackRollerCheck {
  public static void main(String[] a) throws Exception {
    for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(a[0]))) {
      String[] f = line.trim().split(" ");
      int n = Integer.parseInt(f[0]);
      double[] us = new double[n];
      for (int i = 0; i < n; i++) us[i] = Double.parseDouble(f[1 + i]);
      int dyF = Integer.parseInt(f[1 + n]), dzF = Integer.parseInt(f[2 + n]), dyR = Integer.parseInt(f[3 + n]), dzR = Integer.parseInt(f[4 + n]);
      double lf = Double.parseDouble(f[5 + n]), lr = Double.parseDouble(f[6 + n]);
      int bf = Integer.parseInt(f[7 + n]), bb = Integer.parseInt(f[8 + n]);
      boolean vvb = f[9 + n].equals("1");
      int opts = TrackLoop.opts(bf, bb, true, vvb);
      TrackLoop lp = TrackLoop.of(WheelKind.TRACK_HEAVY, us, dyF, dzF, dyR, dzR, lf, lr, null, opts);
      StringBuilder sb = new StringBuilder("R");
      for (int i = 0; i < n; i++) sb.append(" ").append(lp.rollerUp(i) ? 1 : 0);
      System.out.println(sb);
      int count = TrackLoop.linkCount(WheelKind.TRACK_HEAVY, n, dyF, dzF, dyR, dzR, opts);
      double[] ys = new double[count], zs = new double[count], rs = new double[count];
      lp.links(0.37, count, ys, zs, rs);
      StringBuilder lb = new StringBuilder("L " + lp.length + " " + count);
      for (int i = 0; i < count; i++) lb.append(" ").append(ys[i]).append(" ").append(zs[i]).append(" ").append(rs[i]);
      System.out.println(lb);
    }
  }
}
"""


def vv_roller_checks(G, jdk):
    """VV-3 托带轮画不画（上段压在这组的托带轮圆上才画，两端端轮比悬挂高、上段从上面过就不画）：geometry.vv_rollers_up =
    生产 TrackLoop.rollerUp（渲染器 layoutLoop 用它）= 预览 JS vvRollersUp，逐组一致，且两种都出现（小端轮压、大端轮不压）。"""
    import json
    kind = G.VV_KIND
    sc, top, dr = G.static_comp(kind), G.KINDS[kind]["travel"], -G.bogie_droop(kind) / G.PX
    cases = []
    # VB-1 大号 VVSS 排（vvb）同一套：托带轮显隐 + 整排履带板（大托带轮 / 一对按平均高 / 画出来的大轮）
    for vvb, ns in ((False, (3, 4, 6)), (True, (6, 10))):
        drop = G.VVB_DROP if vvb else G.VV_DROP
        for n in ns:
            for pat in ([sc] * n, [top if i % 2 else dr for i in range(n)], [dr] * n, [top if i % 4 < 2 else dr for i in range(n)]):
                us = [G.lift_px(kind, c, 0.0) for c in pat]
                for big in ((0, 0), (2, 1), (1, 0), (0, 2)):
                    for (dyf, dzf), (dyr, dzr) in (((0, 0), (0, 0)), ((-2, 0), (-2, 0)), ((8, 6), (0, 0)), ((0, 0), (22, 20)), ((-2, 3), (12, 6))):
                        lyf, lyr = G.loop_dy(dyf, drop, big[0]), G.loop_dy(dyr, drop, big[1])
                        lifts = (G.end_lift(kind, dyf, us[0], False), G.end_lift(kind, dyr, us[-1], False))
                        cases.append((n, us, lyf, dzf, lyr, dzr, lifts, big, vvb))
    want, plinks = [], []
    for n, us, lyf, dzf, lyr, dzr, lifts, big, vvb in cases:
        cs = G.row_circles(kind, us, (lyf, dzf), (lyr, dzr), lifts, None, big=big, vv=True, vvb=vvb)
        lp = G.loop(cs)
        up = G.vv_rollers_up(cs, lp)
        want.append([1 if i in up else 0 for i in range(n)])
        plinks.append((lp["len"], G.loop_links(kind, us, (lyf, dzf), (lyr, dzr), 0.37, lifts=lifts, big=big, vv=True, vvb=vvb)))
    rollers = [{c[4] for c in G.row_circles(kind, us, (lyf, dzf), (lyr, dzr), lifts, None, big=big, vv=True, vvb=vvb) if c[3] == "roller"}
               for n, us, lyf, dzf, lyr, dzr, lifts, big, vvb in cases]
    n_up = sum(sum(w) for w in want)
    n_down = sum(len(r) for r in rollers) - n_up
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    node = shutil.which("node")
    if not javac or not node:
        check(False, "javac / node available for VV-3 roller checks")
        return
    java = str(Path(javac).with_name("java" + suffix))
    with tempfile.TemporaryDirectory(prefix="radar-track-roller-") as folder:
        h = Path(folder) / "TrackRollerCheck.java"
        h.write_text(ROLLER_HARNESS, encoding="utf-8")
        cfg = Path(folder) / "cases.txt"
        cfg.write_text("\n".join(f"{n} {' '.join(repr(u) for u in us)} {lyf} {dzf} {lyr} {dzr} {lifts[0]!r} {lifts[1]!r} {big[0]} {big[1]} {1 if vvb else 0}"
                                  for n, us, lyf, dzf, lyr, dzr, lifts, big, vvb in cases) + "\n", encoding="utf-8")
        src = [WHEEL / f"{x}.java" for x in PURE]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(h)], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "VV-3 TrackLoop.rollerUp 编译：" + r.stderr[-600:])
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackRollerCheck", str(cfg)],
                             check=True, capture_output=True, text=True).stdout.splitlines()
    jv = [[int(v) for v in line.split()[1:]] for line in out if line.startswith("R")]
    jl = [[float(v) for v in line.split()[1:]] for line in out if line.startswith("L")]
    B = load("tr_build", ART / "build.py")
    t = (ART / "preview" / "template.html").read_text(encoding="utf-8")
    js = t[t.index("// ---------- 姿态与环带"):t.index("// ---------- 贴图")]
    consts = B.preview_payload({}, "", [], "")["consts"]
    kinds = {k: {"params": dict(v, x_c=G.x_c(k), static=G.static_comp(k), road_r=G.road_r(k), r=G.r_px(k), y_b0=G.y_b0(k),
                                rho_s=G.sprocket_rho(k), y_i=G.idler_y(k), y_s=G.sprocket_y(k), contact_r=G.contact_r(k),
                                susp_max=G.susp_max(k), fender_dy=G.fender_dy_max(k), wheel_ri=G.end_wheel_r(k, True),
                                wheel_rs=G.end_wheel_r(k, False), bogie_droop=G.bogie_droop(k))} for k, v in G.KINDS.items()}
    jc = [(kind, us, [lyf, dzf], [lyr, dzr], list(lifts), list(big), n, vvb) for n, us, lyf, dzf, lyr, dzr, lifts, big, vvb in cases]
    srcj = ("const PI = Math.PI, TWO_PI = 2 * Math.PI, EPS = 1e-9;\nconst DATA = " + json.dumps({"consts": consts, "kinds": kinds}) +
            ";\nconst C = DATA.consts;\n" + js + "\nconst cases = " + json.dumps(jc) +
            ";\nconsole.log(JSON.stringify(cases.map(c => { const cs = rowCircles(c[0], c[1], c[2], c[3], c[4], undefined, true, c[5], c[7]);"
            " const up = vvRollersUp(cs, loop(cs)); return [[...Array(c[6]).keys()].map(i => up.has(i) ? 1 : 0),"
            " loopLinks(c[0], c[1], c[2], c[3], 0.37, c[4], undefined, false, true, c[5], c[7])]; })));\n")
    with tempfile.TemporaryDirectory(prefix="radar-track-js-roller-") as folder:
        f = Path(folder) / "r.js"
        f.write_text(srcj, encoding="utf-8")
        js_all = json.loads(subprocess.run([node, str(f)], capture_output=True, text=True, check=True).stdout)
    js_out, js_links = [r[0] for r in js_all], [r[1] for r in js_all]
    check(jv == want and js_out == want and n_up > 0 and n_down > 0,
          f"VV-3 托带轮画不画（上段压在托带轮圆上 ≤ {G.VV_ROLLER_TOUCH} px）：geometry.vv_rollers_up = TrackLoop.rollerUp = JS vvRollersUp"
          f"（{len(cases)} 排：3 / 4 / 6 格 + 大号 6 / 10 格 × 减震 × 大小端轮 × 端轮偏移；压 {n_up} 组、不压 {n_down} 组；"
          f"Java 不符 {sum(a != b for a, b in zip(jv, want))}、JS 不符 {sum(a != b for a, b in zip(js_out, want))}）")
    lw, jlw, cnt_bad = 0.0, 0.0, 0
    for (plen, pl), jrow, jsl in zip(plinks, jl, js_links):
        cnt_bad += int(jrow[1]) != len(pl) or len(jsl) != len(pl)
        lw = max(lw, abs(jrow[0] - plen), *(abs(jrow[2 + 3 * k + q] - pl[k][q]) for k in range(min(len(pl), int(jrow[1]))) for q in range(3)))
        jlw = max(jlw, *(abs(a - b) for k in range(min(len(pl), len(jsl))) for a, b in zip(jsl[k], pl[k])))
    nvb = sum(1 for c in cases if c[-1])
    check(len(jl) == len(cases) and cnt_bad == 0 and lw < 1e-9 and jlw < 1e-9,
          f"VV-2 / VB-1 VVSS 排（含大号 {nvb} 排：大托带轮、一对按平均高、画出来的大轮）环长 + 整排履带板 Java = Python = JS"
          f"（{len(cases)} 排，块数不符 {cnt_bad}，Java 最大差 {lw:.1e}，JS 最大差 {jlw:.1e}）")
    rend = (ROOT / "src/main/java/com/yourname/radaraddon/client/TrackRenderer.java").read_text(encoding="utf-8")
    check("c.setVvRollerUp(loop.rollerUp(i))" in rend and "christie(s), vv, be.vvRollerUp(), vvb, bigLead >= 0," in rend
          and "int bigLead = vv ? be.vvbLead() : -1;" in rend and "TrackPose.vvb(u[0], u[1], u[2], u[3], be.rightSide())" in rend,
          "VV-3 / VB-1 渲染器：排尾格 layoutLoop 按本帧环带给每组写托带轮压不压（TrackLoop.rollerUp），组头格 TrackBones 按它藏托带轮 / 支臂；"
          "大号 VVSS 大组组头格按 4 格画面减震画整组（TrackPose.vvb），组里格不画自己的轮")


IB_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class TrackIbCheck {
  public static void main(String[] a) throws Exception {
    for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(a[0]))) {
      String[] f = line.trim().split(" ");
      int n = Integer.parseInt(f[0]);
      double[] us = new double[n];
      for (int i = 0; i < n; i++) us[i] = Double.parseDouble(f[1 + i]);
      int dyF = Integer.parseInt(f[1 + n]), dzF = Integer.parseInt(f[2 + n]), dyR = Integer.parseInt(f[3 + n]), dzR = Integer.parseInt(f[4 + n]);
      double lf = Double.parseDouble(f[5 + n]), lr = Double.parseDouble(f[6 + n]);
      int bf = Integer.parseInt(f[7 + n]), bb = Integer.parseInt(f[8 + n]), ib = Integer.parseInt(f[9 + n]);
      int opts = TrackLoop.opts(bf, bb, false, false, ib);
      WheelKind k = WheelKind.TRACK_HEAVY;
      double[][] c = TrackLoop.circles(k, us, dyF, dzF, dyR, dzR, lf, lr, null, opts);
      StringBuilder cb = new StringBuilder("C");
      for (int i = 0; i < c[0].length; i++) cb.append(" ").append(c[0][i]).append(" ").append(c[1][i]).append(" ").append(c[2][i]).append(" ").append((int) c[3][i]).append(" ").append((int) c[4][i]);
      System.out.println(cb);
      double[][] lay = TrackPose.ibLayout(k, n, TrackPose.endRoad(k, true, dyF, dzF, bf), TrackPose.endRoad(k, false, dyR, dzR, bb), dzF, dzR, bf, bb);
      TrackLoop lp = TrackLoop.of(k, us, dyF, dzF, dyR, dzR, lf, lr, null, opts);
      StringBuilder yb = new StringBuilder("Y");
      for (int i = 0; i < n; i++) yb.append(" ").append(lay[i][0]).append(" ").append(lay[i][1]).append(" ").append(lay[i][2]).append(" ").append(lay[i][3])
          .append(" ").append(lp.ibLift(i)[0]).append(" ").append(lp.ibLift(i)[1]);
      System.out.println(yb);
      int count = TrackLoop.linkCount(k, n, dyF, dzF, dyR, dzR, opts);
      double[] ys = new double[count], zs = new double[count], rs = new double[count];
      lp.links(0.37, count, ys, zs, rs);
      StringBuilder lb = new StringBuilder("L " + lp.length + " " + count);
      for (int i = 0; i < count; i++) lb.append(" ").append(ys[i]).append(" ").append(zs[i]).append(" ").append(rs[i]);
      System.out.println(lb);
    }
  }
}
"""


def ib_checks(G, jdk):
    """IB-1 大号交错负重轮：环带圆（大轮圆 + 抬到峰上方）、轮轴排法（ib_layout）、每格两根轴的抬高、整排履带板（块数 / 环长 / 每块）
    geometry = 生产 TrackLoop / TrackPose = 预览 JS，3 / 4 / 6 / 9 格 × 1–4 层 × 减震（含交替高低、台阶）× 大小端轮 × 端轮偏移。"""
    import json
    kind = G.IB_KIND
    sc, top = G.static_comp(kind), G.KINDS[kind]["travel"]
    rnd = __import__("random").Random(1112)
    cases = []
    for n in (3, 4, 6, 9):
        pats = ([sc] * n, [top if i % 2 else 0.0 for i in range(n)], [top if i < n // 2 else 0.0 for i in range(n)],
                [rnd.uniform(0.0, top) for _ in range(n)])
        for pat in pats:
            us = [G.lift_px(kind, c, 0.0) for c in pat]
            for big in ((0, 0), (2, 1), (1, 0)):
                for (dyf, dzf), (dyr, dzr) in (((0, 0), (0, 0)), ((-2, 0), (-2, 0)), ((8, 6), (0, 0)), ((0, 0), (12, 20))):
                    for layers in (1, 2, 3, 4):
                        lyf, lyr = G.loop_dy(dyf, G.IB_DROP, big[0]), G.loop_dy(dyr, G.IB_DROP, big[1])
                        lifts = (us[0], us[-1])
                        cases.append((n, us, lyf, dzf, lyr, dzr, lifts, big, layers))
    want = []
    for n, us, lyf, dzf, lyr, dzr, lifts, big, layers in cases:
        cs = G.row_circles(kind, us, (lyf, dzf), (lyr, dzr), lifts, None, big=big, ib=layers)
        lp = G.loop(cs)
        lay = G.ib_layout(kind, n, G.end_road(kind, True, lyf, dzf, big[0]), G.end_road(kind, False, lyr, dzr, big[1]), dzf, dzr, big)
        want.append((cs, lay, G.ib_lifts(kind, cs, us, lay), lp["len"],
                     G.loop_links(kind, us, (lyf, dzf), (lyr, dzr), 0.37, lifts=lifts, big=big, ib=layers)))
    lifted = sum(1 for w in want for v in w[2] for x in v if x > G.IB_PEG_GAP + 1e-9)   # 底边本来就比本格高 IB_PEG_GAP；这里数骑在台阶上抬的
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    node = shutil.which("node")
    if not javac or not node:
        check(False, "javac / node available for IB-1 checks")
        return
    java = str(Path(javac).with_name("java" + suffix))
    with tempfile.TemporaryDirectory(prefix="radar-track-ib-") as folder:
        h = Path(folder) / "TrackIbCheck.java"
        h.write_text(IB_HARNESS, encoding="utf-8")
        cfg = Path(folder) / "cases.txt"
        cfg.write_text("\n".join(f"{n} {' '.join(repr(u) for u in us)} {lyf} {dzf} {lyr} {dzr} {lifts[0]!r} {lifts[1]!r} {big[0]} {big[1]} {layers}"
                                  for n, us, lyf, dzf, lyr, dzr, lifts, big, layers in cases) + "\n", encoding="utf-8")
        src = [WHEEL / f"{x}.java" for x in PURE]
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(h)], capture_output=True, text=True)
        if r.returncode != 0:
            check(False, "IB-1 TrackLoop 编译：" + r.stderr[-600:])
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackIbCheck", str(cfg)],
                             check=True, capture_output=True, text=True).stdout.splitlines()
    jc = [line.split()[1:] for line in out if line.startswith("C")]
    jy = [[float(v) for v in line.split()[1:]] for line in out if line.startswith("Y")]
    jl = [[float(v) for v in line.split()[1:]] for line in out if line.startswith("L")]
    roles = {"idler": 0, "sprocket": 1, "contact": 2, "road": 3, "wheel": 4, "roller": 5}
    cw, yw, lw, bad = 0.0, 0.0, 0.0, 0
    for (cs, lay, lf, plen, pl), jcr, jyr, jlr in zip(want, jc, jy, jl):
        if len(jcr) != 5 * len(cs) or int(jlr[1]) != len(pl):
            bad += 1
            continue
        for q, c in enumerate(cs):
            cw = max(cw, *(abs(float(jcr[5 * q + j]) - c[j]) for j in range(3)))
            bad += int(jcr[5 * q + 3]) != roles[c[3]] or int(jcr[5 * q + 4]) != c[4]
        for i, (sl, li) in enumerate(zip(lay, lf)):
            exp = [sl[0], sl[1], 1.0 if sl[2] else 0.0, 1.0 if sl[3] else 0.0, li[0], li[1]]
            yw = max(yw, *(abs(jyr[6 * i + j] - exp[j]) for j in range(6)))
        lw = max(lw, abs(jlr[0] - plen), *(abs(jlr[2 + 3 * k + q] - pl[k][q]) for k in range(len(pl)) for q in range(3)))
    B = load("tr_build", ART / "build.py")
    t = (ART / "preview" / "template.html").read_text(encoding="utf-8")
    js = t[t.index("// ---------- 姿态与环带"):t.index("// ---------- 贴图")]
    consts = B.preview_payload({}, "", [], "")["consts"]
    kinds = {k: {"params": dict(v, x_c=G.x_c(k), static=G.static_comp(k), road_r=G.road_r(k), r=G.r_px(k), y_b0=G.y_b0(k),
                                rho_s=G.sprocket_rho(k), y_i=G.idler_y(k), y_s=G.sprocket_y(k), contact_r=G.contact_r(k),
                                susp_max=G.susp_max(k), fender_dy=G.fender_dy_max(k), wheel_ri=G.end_wheel_r(k, True),
                                wheel_rs=G.end_wheel_r(k, False), bogie_droop=G.bogie_droop(k))} for k, v in G.KINDS.items()}
    jsc = [(kind, us, [lyf, dzf], [lyr, dzr], list(lifts), list(big), n, layers) for n, us, lyf, dzf, lyr, dzr, lifts, big, layers in cases]
    srcj = ("const PI = Math.PI, TWO_PI = 2 * Math.PI, EPS = 1e-9;\nconst DATA = " + json.dumps({"consts": consts, "kinds": kinds}) +
            ";\nconst C = DATA.consts;\n" + js + "\nconst cases = " + json.dumps(jsc) +
            ";\nconsole.log(JSON.stringify(cases.map(c => { const cs = rowCircles(c[0], c[1], c[2], c[3], c[4], undefined, false, c[5], false, c[7]);"
            " const lay = ibLayout(c[0], c[6], endRoad(c[0], true, c[2][0], c[2][1], c[5][0]), endRoad(c[0], false, c[3][0], c[3][1], c[5][1]), c[2][1], c[3][1], c[5]);"
            " return [cs, lay, ibLifts(c[0], cs, c[1], lay), loop(cs).len, loopLinks(c[0], c[1], c[2], c[3], 0.37, c[4], undefined, false, false, c[5], false, c[7])]; })));\n")
    with tempfile.TemporaryDirectory(prefix="radar-track-js-ib-") as folder:
        f = Path(folder) / "r.js"
        f.write_text(srcj, encoding="utf-8")
        js_all = json.loads(subprocess.run([node, str(f)], capture_output=True, text=True, check=True).stdout)
    jsw, jsbad = 0.0, 0
    for (cs, lay, lf, plen, pl), (jcs, jlay, jlf, jlen, jlk) in zip(want, js_all):
        if len(jcs) != len(cs) or len(jlk) != len(pl):
            jsbad += 1
            continue
        jsbad += sum(a[3] != b[3] or a[4] != b[4] for a, b in zip(jcs, cs))
        jsw = max(jsw, abs(jlen - plen), *(abs(a[j] - b[j]) for a, b in zip(jcs, cs) for j in range(3)),
                  *(abs(a[q] - b[q]) for a, b in zip(jlk, pl) for q in range(3)),
                  *(abs((1.0 if a[j] is True else 0.0 if a[j] is False else a[j]) - (1.0 if b[j] is True else 0.0 if b[j] is False else b[j]))
                    for a, b in zip(jlay, lay) for j in range(4)),
                  *(abs(a[j] - b[j]) for a, b in zip(jlf, lf) for j in range(2)))
    check(len(jc) == len(cases) and bad == 0 and cw < 1e-9 and yw < 1e-9 and lw < 1e-9 and jsbad == 0 and jsw < 1e-9 and lifted > 0,
          f"IB-1 大号交错：环带圆（含大轮抬到峰上方，抬了 {lifted} 根）/ 轮轴排法 / 抬高 / 环长 / 整排履带板 geometry = TrackLoop / TrackPose = JS"
          f"（{len(cases)} 排，不符 Java {bad} / JS {jsbad}，Java 最大差 圆 {cw:.1e} / 排法+抬高 {yw:.1e} / 板 {lw:.1e}，JS {jsw:.1e}）")
    # 生产接线：方块叠层 / 物理阻尼 / VS 质量 / 环带选项 / 渲染器
    ibb = (WHEEL / "TrackIbBlock.java").read_text(encoding="utf-8")
    be = (WHEEL / "TrackBlockEntity.java").read_text(encoding="utf-8")
    sol = (WHEEL / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    rend = (ROOT / "src/main/java/com/yourname/radaraddon/client/TrackRenderer.java").read_text(encoding="utf-8")
    mod = (ROOT / "src/main/java/com/yourname/radaraddon/RadarAddonMod.java").read_text(encoding="utf-8")
    vsp = (ROOT / "src/main/java/com/yourname/radaraddon/vs2/VsPhysics.java").read_text(encoding="utf-8")
    check('IntegerProperty.create("layers", 1, TrackPose.IB_MAX)' in ibb and "canBeReplaced" in ibb and "here.setValue(LAYERS, Math.min(TrackPose.IB_MAX, here.getValue(LAYERS) + 1))" in ibb
          and "t.withDamp(TrackPose.ibDamp(TrackIbBlock.layers(getBlockState())))" in be and "dropPx + TrackPose.IB_DROP" in be
          and "vvssBlock() || ibBlock() ? 0.0" in be and "vvssBigBlock(), ibLayers());" in be
          and "* s.tune().damp()" in sol and "deckId, physicsTune()));" in (WHEEL / "WheelBlockEntityBase.java").read_text(encoding="utf-8")
          and "c.setIbLift(lf[0], lf[1]);" in rend and "ibL, ibL > 0 ? ibSlot(be) : null, be.ibLift());" in rend
          and 'VsPhysics.registerBlockMass("track_heavy_interleave_big"' in mod and "TrackPose.ibMass(" in mod and "VsBlockMass.register(id, mass)" in vsp
          and G.IB_DAMP == 0.35 and G.IB_MASS == 1000.0 and G.IB_MASS_LAYER == 400.0,
          "IB-1 接线：点一下加一层（canBeReplaced + layers+1，满了提示）/ 本格阻尼 × ibDamp（physicsTune → WheelVehicleSolver）/ VS 质量按层数"
          "（VsPhysics.registerBlockMass）/ 自带下移、不做液气 / 环带选项带整排层数 / 渲染器按本帧环带写大轮抬高、本格大轮轴")


def js_bogie(G):
    """TR-6 F 预览 template.html 的平衡肘姿态（JS bogiePose / bogieMate）与 geometry 逐值一致（第三份同式；预览不演示液气）。"""
    import json
    node = shutil.which("node")
    if not node:
        check(False, "node available for preview JS bogie parity")
        return
    B = load("tr_build", ART / "build.py")
    t = (ART / "preview" / "template.html").read_text(encoding="utf-8")
    js = t[t.index("// ---------- 姿态与环带"):t.index("// ---------- 贴图")]
    consts = B.preview_payload({}, "", [], "")["consts"]
    kinds = {kind: {"params": dict(k, static=G.static_comp(kind), susp_max=G.susp_max(kind), bogie_droop=G.bogie_droop(kind))}
             for kind, k in G.KINDS.items()}
    # F R3：满下垂（−静载 − 下垂行程）也查
    us = [-2.24 - 0.5, -1.68 - 1.44, -2.24, -1.68, 0.0, 0.7, 2.338, 3.12]
    cases = [(kind, uf, ur, r) for kind in G.KINDS for uf in us for ur in us for r in (True, False)]
    comps = [(kind, c) for kind in G.KINDS for c in (-1.0, -0.1, -0.09, -0.03, -0.01, 0.0, 0.05, 0.2, 0.3, 0.45)]
    src = ("const PI = Math.PI, TWO_PI = 2 * Math.PI, EPS = 1e-9;\nconst DATA = " + json.dumps({"consts": consts, "kinds": kinds}) +
           ";\nconst C = DATA.consts;\n" + js + "\nconst cases = " + json.dumps(cases) +
           ";\nconst mates = []; for (let n = 1; n <= 9; n++) for (let i = 0; i < n; i++) mates.push(bogieMate(i, n));"
           "\nconst comps = " + json.dumps(comps) + ";"
           "\nconsole.log(JSON.stringify([cases.map(c => bogiePose(c[0], c[1], c[2], c[3])), mates, comps.map(c => susp(c[0], c[1])),"
           " cases.map(c => vvssPose(c[0], c[1], c[2], c[3])), cases.map(c => vvbPose(c[0], [c[1], c[2], c[2], c[1]], c[3]))]));\n")
    with tempfile.TemporaryDirectory(prefix="radar-track-js-bogie-") as folder:
        f = Path(folder) / "b.js"
        f.write_text(src, encoding="utf-8")
        res, mates, susps, vvs, vvbs = json.loads(subprocess.run([node, str(f)], capture_output=True, text=True, check=True).stdout)
    worst = 0.0
    for (kind, uf, ur, r), jp in zip(cases, res):
        p = G.bogie_pose(kind, uf, ur, 0.0, 0.0, r)
        for b, v in p.items():
            worst = max(worst, max(abs(x - y) for x, y in zip(jp[b], v) if not isinstance(y, bool)))
    want = [G.bogie_mate(i, n) for n in range(1, 10) for i in range(n)]
    check(worst < 1e-9 and mates == want, f"F 预览 JS 平衡肘姿态 / 配对与 geometry 逐值一致（{len(cases)} 组，最大差 {worst:.1e}）")
    vw = 0.0
    for (kind, uf, ur, r), jp in zip(cases, vvs):
        for b, v in G.vvss_pose(kind, uf, ur, r).items():
            vw = max(vw, max(abs(x - y) for x, y in zip(jp[b], v) if not isinstance(y, bool)))
    check(vw < 1e-9, f"VV-1 预览 JS 谢尔曼 VVSS 姿态（vvssPose）与 geometry.vvss_pose 逐值一致（{len(cases)} 组，最大差 {vw:.1e}）")
    bw = 0.0
    for (kind, uf, ur, r), jp in zip(cases, vvbs):
        for b, v in G.vvb_pose(kind, [uf, ur, ur, uf], r).items():
            if b in jp:
                bw = max(bw, max(abs(x - y) for x, y in zip(jp[b], v) if not isinstance(y, bool)))
    check(bw < 1e-9 and len(vvbs) == len(cases), f"VB-1 预览 JS 大号 VVSS 姿态（vvbPose）与 geometry.vvb_pose 逐值一致（{len(cases)} 组，最大差 {bw:.1e}）")
    sw = max(abs(js - G.susp_px(kind, c)) for (kind, c), js in zip(comps, susps))
    check(sw < 1e-9, f"F R3 预览 JS 减震（含平衡肘臂下垂到 −静载 − 下垂行程）与 geometry.susp_px 逐值一致（{len(comps)} 个，最大差 {sw:.1e}）")


def js_bones(G):
    """M1 预览 template.html 的扭杆姿态（JS pose + deadPose：诱导轮座夹在安装板上、打坏的轮子绕沿臂的轴歪 + 顺轴滑出、臂对准歪后的轮轴）
    与 geometry.render_pose 逐值一致（第三份同式；预览不演示液气，打坏的负重轮照本格减震）。"""
    import json
    node = shutil.which("node")
    if not node:
        check(False, "node available for preview JS torsion parity")
        return
    B = load("tr_build", ART / "build.py")
    t = (ART / "preview" / "template.html").read_text(encoding="utf-8")
    js = t[t.index("// ---------- 姿态与环带"):t.index("// ---------- 贴图")]
    data = B.preview_payload({kind: G.build(kind) for kind in G.KINDS}, "", [], "")
    cases = []
    for kind in G.KINDS:
        offs = [tuple(p) for p in G.PRESETS[kind]] + [(G.END_DY[0], G.END_DZ[0]), (G.END_DY[1], G.END_DZ[1]), (G.END_DY[1], 0), (8, 6)]
        for front, back in ((True, True), (False, True), (True, False), (False, False)):
            for off in offs if front != back else [(0, 0)]:
                for comp in (0.0, G.static_comp(kind), G.KINDS[kind]["travel"]):
                    for right in (True, False):
                        for rd, ed in ((False, False), (True, False), (False, True), (True, True)):
                            cases.append((kind, comp, right, front, back, list(off), off[0] <= G.fender_dy_max(kind), rd, ed))
    src = ("const PI = Math.PI, TWO_PI = 2 * Math.PI, EPS = 1e-9;\nconst DATA = " + json.dumps({"consts": data["consts"], "kinds": data["kinds"]}) +
           ";\nconst C = DATA.consts;\n" + js + "\nconst cases = " + json.dumps(cases) +
           ";\nconsole.log(JSON.stringify(cases.map(c => { const q = pose(c[0], c[1], 0.37, c[2], c[3], c[4], c[5], c[6]);"
           " deadPose(c[0], q, c[7], q.type !== MID && c[8]); return q; })));\n")
    with tempfile.TemporaryDirectory(prefix="radar-track-js-bones-") as folder:
        f = Path(folder) / "t.js"
        f.write_text(src, encoding="utf-8")
        res = json.loads(subprocess.run([node, str(f)], capture_output=True, text=True, check=True).stdout)
    worst, bad = 0.0, 0
    for (kind, comp, right, front, back, off, skirt, rd, ed), q in zip(cases, res):
        p = G.pose(kind, comp, 0.37, right, front, back, tuple(off), skirt)
        rp = G.render_pose(kind, p, right, road_dead=rd, end_dead=ed)
        for n in ("road", "road_arm", "road_tbar", "idler", "idler_arm", "idler_tbar", "idler_boom", "sprocket"):
            v, w = q[n], rp[n]
            if bool(v[3]) != bool(w[3]):
                bad += 1
                continue
            jv = [v[0], v[1], v[2]] + ([v[4]] if len(v) > 4 else [w[4]]) + (list(v[5:8]) if len(v) > 7 else [0.0, 0.0, 0.0])
            worst = max(worst, max(abs(a - b) for a, b in zip(jv, [w[0], w[1], w[2], w[4], w[5], w[6], w[7]])))
    check(bad == 0 and worst < 1e-9, f"M1 预览 JS 扭杆姿态（座夹板、打坏歪 + 滑出、臂对准歪后的轮轴）与 geometry.render_pose 逐值一致"
                                     f"（{len(cases)} 格，最大差 {worst:.1e}，显隐不符 {bad}）")


def bogie_wiring():
    """TR-6 F 接线：NBT 键 TrackBogie 存盘 + 同步、整排切换、新格抄相邻格；交给物理的角色走损伤标志；求解器 / 渲染 / 回显 / 语言键。"""
    be = (WHEEL / "TrackBlockEntity.java").read_text(encoding="utf-8")
    adj = (WHEEL / "TrackAdjust.java").read_text(encoding="utf-8")
    cmd = (WHEEL / "WheelCommand.java").read_text(encoding="utf-8")
    solver = (WHEEL / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    rend = (SRC / "client/TrackRenderer.java").read_text(encoding="utf-8")
    check("TrackBogie.armStops(specs[a].kind()), TrackBogie.stop(specs[a].kind()), f);" in solver,
          "F R4 求解器按车型取支架摆角限位刚度（TrackBogie.stop）")
    clicks = text_or_empty(WHEEL / "TrackHydroClicks.java")
    w = method(be, "protected void write(")
    rd = method(be, "protected void read(")
    check('tag.putByte("TrackBogie", (byte) (bogie ? 1 : 0));' in w and w.index('tag.putByte("TrackBogie"') < w.index("if (clientPacket)")
          and 'bogie = tag.getByte("TrackBogie") != 0;' in rd and 'if (tag.contains("TrackBogie")) bogieKnown = true;' in rd,
          "F2 新 NBT 键 TrackBogie：每格都存、存盘 + 同步包都写（不在 clientPacket 分支里），老档没有 = 扭杆独立")
    tog = method(adj, "private static void toggleBogie(")
    check("if (type == TrackPose.MID && face == Direction.UP) {" in adj and "toggleBogie(level, pos, be, player);" in adj
          and "boolean on = !be.rowBogie();" in tog and "for (BlockPos p : row) {" in tog and "t.setBogie(on);" in tog
          and "if (!bogieKnown) inheritBogie();" in be and "return leader().bogie;" in be,
          "F2 扳手左键中间格顶面整排切换（每格都设、同步；样式按排尾格读）；新放的格第一 tick 抄同排相邻格")
    check("| bogieRole();" in method(be, "protected int trackFlags()") and "TrackBogie.role(i, n, !(roadHp > 0), !(m.roadHp > 0), r[0], r[1])" in be
          and "track &= ~(TRACK_BOGIE_FRONT | TRACK_BOGIE_REAR);" in cmd and "TRACK_BOGIE_FRONT = 8, TRACK_BOGIE_REAR = 16" in cmd,
          "F2 本格角色随损伤标志交给物理（WheelCommand.track 同一条路）；负重轮打坏的格不配、同组格回独立")
    check("TrackBogie.mates(specs, bearing, nowNanos)" in solver and "TrackBogie.springs(on[a], on[b]" in solver
          and "double f = pair ? bogie[3 * i] : kk * x[i] + c * v" in solver,
          "F 求解器：同组两轮的弹簧按软限位 LCP 替换，其余车轮照原式")
    bones = (WHEEL / "TrackBones.java").read_text(encoding="utf-8")
    check("be.bogieMate()" in rend and "TrackPose.bogie(be.kind()" in rend and "TrackBones.of(be.kind(), p, be.rightSide(), mate != null, bg," in rend
          and "boolean noArm = !p.road || paired;" in bones
          and all(f'"{b}"' in bones for b in ("bogie_bracket", "bogie_arm_f", "bogie_arm_r", "bogie_spring")),
          "F3 渲染：成组的两格不画扭杆臂，组内车头格画支架 / 两臂 / 弹簧（TrackPose.bogie 实时）")
    lang = {n: json.loads((RES / f"assets/radaraddon/lang/{n}.json").read_text(encoding="utf-8")) for n in ("zh_cn", "en_us")}
    need = ("radaraddon.track.bogie.on", "radaraddon.track.bogie.off", "radaraddon.track.bogie.none", "radaraddon.track.bogie.style.0",
            "radaraddon.track.bogie.style.1")
    check(all(k in d for d in lang.values() for k in need) and all("%6$s" in d["radaraddon.track.hydro.status"] for d in lang.values())
          and "t.rowBogie()" in method(clicks, "private static Component status("),
          "F 动作栏：切换回显、空手右键读数带本排悬挂样式（扭杆独立 / 平衡肘），两种语言齐全")


def wiring():
    for name in ("TrackBlock", "TrackBlockEntity", "TrackPose", "TrackLoop", "TrackAdjust", "TrackWrenchEvents", "TrackBones"):
        t = (WHEEL / f"{name}.java").read_text(encoding="utf-8")
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", t, flags=re.S)
        top = body.count("class ") + body.count("enum ") + body.count("interface ") + body.count("record ")
        check(top == 1 and "new " + "Object() {" not in body and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body),
              f"{name}: 只有一个顶层类型、无匿名类")
        check(not re.search(r"switch\s*\(\s*\w*(kind|side|TireSide|WheelKind|Direction|facing)", body, re.I), f"{name}: 无枚举 switch")
    for name in ("TrackRenderer", "TrackGeoModel", "TrackEffects", "TrackMark", "TrackFxState"):
        t = (SRC / f"client/{name}.java").read_text(encoding="utf-8")
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", t, flags=re.S)
        check(body.count("class ") == 1 and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body), f"{name}: 只有一个顶层类、无匿名类")
    solver = (WHEEL / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", solver, flags=re.S)
    check(not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body), "WheelVehicleSolver：无匿名类")
    be = (WHEEL / "TrackBlockEntity.java").read_text(encoding="utf-8")
    adj = (WHEEL / "TrackAdjust.java").read_text(encoding="utf-8")
    ev = (WHEEL / "TrackWrenchEvents.java").read_text(encoding="utf-8")
    blk = (WHEEL / "TrackBlock.java").read_text(encoding="utf-8")
    check('tag.putInt("TrackEndDy"' in be and 'tag.putInt("TrackEndDz"' in be and "TrackPose.clampDy(tag.getInt" in be,
          "端轮偏移：新 NBT 键 TrackEndDy / TrackEndDz，读入夹范围")
    check("protected double stepAssistMax(double speedAlong)" in be and "TrackPose.climbBlocks(" in be,
          "越障高度按端轮抬高（前进诱导轮、倒车主动轮）")
    check("SensorDisplayWrench.held(" in ev and "Action.START" in ev and "level.isClientSide" in ev and "TrackAdjust.apply(" in ev
          and "setNewSpeed(0.0F)" in ev, "扳手左键：只认 Create 扳手、服务端 START 才调、扳手不挖履带")
    check("isLiveMinecraftLevel" in adj and "fenderDyMax" in adj and "TrackPose.presets(" in adj, "调整：真实世界才改、挡泥板上限自动拆侧裙、预设外形")
    check('BooleanProperty.create("skirt")' in blk and "setValue(SKIRT, !noSkirt())" in blk
          and "style == TrackStyle.VVSS || style == TrackStyle.VVSS_BIG" in blk,
          "方块状态 skirt（默认装着；VV-1 谢尔曼 VVSS / VB-1 大号没有侧裙，默认不装）")
    base = (WHEEL / "WheelBlockEntityBase.java").read_text(encoding="utf-8")
    ground = (WHEEL / "WheelGround.java").read_text(encoding="utf-8")
    check("stepAssistMax(speedAlong)" in base and "return sample(probe, anchor, heading, speedAlong, radius, travel, stampNanos, WheelTuning.STEP_ASSIST_MAX);" in ground,
          "台阶辅助高度可按轮子覆盖，默认仍是 STEP_ASSIST_MAX（其他轮子不变）")
    ignore = (ROOT / ".gitignore").read_text(encoding="utf-8")
    check("!/art/track/" in ignore, ".gitignore 放行 art/track/")
    # TR-3 液气悬挂 / 悬挂界面：独立通道、新 NBT 键、按键与界面文字两种语言齐全、顶层类
    # → TR-6 E 用户要求去界面 / 按键：界面包 / 液气按键包删掉（协议 4，只剩修理包）；液气目标 = 顶面红石 × 本格行程比例（新 NBT 键 TrackHydroGain），
    #   刹车只读内侧面；空手右键动作栏看本格、潜行空手右 / 左键顶面 ±25%（左键双端取消挖掘，同扳手左键）；删掉的类无残留引用；语言键两种齐全
    net = (SRC / "network/TrackNetwork.java").read_text(encoding="utf-8")
    mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
    hy = text_or_empty(WHEEL / "TrackHydro.java")
    clicks = text_or_empty(WHEEL / "TrackHydroClicks.java")
    # TR-4 加修理包（编号 2）按规矩升到协议 2（原 TR-3 写的是协议 1 / 2 个包，见 TR-4 卡修改申请）；
    # TR-5 C 包不变、双端语义变了（甩掉履带实体的生成数据改逐块、排尾格新同步键）→ 协议 3；
    # TR-6 E 删界面（0）/ 液气按键（1）两个包 → 协议 4，只剩 1 个 C2S 包（修理，编号 2 不变）；
    # WP-1 P3 每船批量视觉同步 → 协议 5，加 3 = WheelVisualsPacket（S2C）：registerMessage( 2 个、PLAY_TO_SERVER / PLAY_TO_CLIENT 各 1 个；
    # WD-1 修理包（2）语义扩到车轮 → 协议 6（包不变，只改协议值）；GT-1 R1 再扩到巨型履带部件格 → 协议 7（同样只改协议值）
    check('new ResourceLocation("radaraddon", "track")' in net and 'PROTOCOL = "7"' in net and net.count("registerMessage(") == 2
          and "registerMessage(2, TrackRepairPacket.class" in net and "TrackRepairPacket::handle" in net
          and "registerMessage(3, WheelVisualsPacket.class" in net and "WheelVisualsPacket::handle" in net
          and net.count("NetworkDirection.PLAY_TO_SERVER") == 1 and net.count("NetworkDirection.PLAY_TO_CLIENT") == 1 and "TrackNetwork.register();" in mod,
          "修履带 / 批量视觉走独立通道 radaraddon:track 协议 7（C2S 修理包 2 + S2C 批量视觉包 3），主通道不动")
    check('putDouble("TrackHydroTarget"' in be and 'putDouble("TrackHydroNow"' in be and 'putByteArray("TrackHydroCh"' in be
          and 'tag.putDouble("TrackHydroGain", hydroGain);' in be
          and 'hydroGain = tag.contains("TrackHydroGain") ? TrackHydro.clampGain(tag.getDouble("TrackHydroGain")) : TrackHydro.GAIN_DEFAULT;' in be
          and "protected double extensionNow()" in be and "protected double extensionNow()" in base,
          "液气升高：NBT 键 TrackHydro*（新 TrackHydroGain 存盘 + 同步、老档默认 +1；TrackHydroCh 照读照存），交给物理当支柱伸出量（起落架默认仍是加长）")
    step = method(be, "private void stepHydro()")
    check("TrackHydro.target(TrackPose.hydroMax(kind), hydroGain, hydroSignal())" in step and "isLiveLevel(level)" in step
          and "return signal(Direction.UP);" in be and "approach(hydroNow, hydroTarget, TrackPose.HYDRO_SPEED * HYDRO_TICK)" in step
          and "TrackHydro.brake(signal(Direction.UP), signal(CarTireBlock.inboard(getBlockState())))" in be and "Math.max(signal(Direction.UP)" not in be
          and "import " not in re.sub(r"//.*|/\*.*?\*/", "", hy, flags=re.S),
          "液气目标 = 顶面红石 × 本格行程比例（服务端每 tick、真实世界，当前值按液压速度跟）；刹车只读内侧面；TrackHydro 纯 Java")
    use = method(blk, "public InteractionResult use(")
    cuse = method(clicks, "public static InteractionResult use(")
    check("TrackHydroClicks.use(level, pos, player, hand, hit)" in use and "WheelBlockUse.cycleAccel(" in use and "Screen" not in use
          and "Hooks" not in use and "hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()" in cuse
          and "hit.getDirection() != Direction.UP" in cuse and "step(t, 1, player)" in cuse and "displayClientMessage(status(t), true)" in cuse
          and "!level.isClientSide" in cuse and "if (!t.stepGain(dir)) return;" in clicks and "TrackHydro.GAIN_REPEAT_TICKS" in be,
          "E1 空手右键不开界面（服务端动作栏看本格）；潜行空手右键顶面 +25% 回显、按住限速；潜行点其他面仍是加速度档")
    lc = method(clicks, "public static void onLeftClick(")
    order = [lc.find(s) for s in ("event.setCanceled(true);", "Action.START || level.isClientSide) return;", "step(t, -1, player)")]
    check("@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)" in clicks and "@SubscribeEvent(priority = EventPriority.HIGH)" in clicks
          and "!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || event.getFace() != Direction.UP" in lc
          and "instanceof TrackBlock" in lc and 0 <= order[0] < order[1] < order[2],
          "E1 潜行空手左键顶面 −25%：双端（客户端 + 服务端事件）先取消挖掘再判 START / 服务端（同扳手左键写法），创造模式不拆；其余左键照常")
    gone = ("TrackConfigScreen", "TrackHydroKeys", "TrackHydroClient", "TrackHydroPacket", "TrackConfigPacket", "TrackHydroControl", "TrackClientHooks")
    files = [p.name for p in SRC.rglob("*.java") if p.stem in gone]
    refs = []
    for p in SRC.rglob("*.java"):
        code = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", p.read_text(encoding="utf-8"), flags=re.S)
        refs += [f"{p.stem}:{n}" for n in gone if re.search(r"\b" + n + r"\b", code)]
    tools = [f"{p.name}:{n}" for p in (ROOT / "tools/ai").glob("*.py") if p.name != Path(__file__).name
             for n in gone if n in p.read_text(encoding="utf-8")]
    check(not files and not refs and not tools, "E3 删掉的类（界面 / 按键 / 两个包 / 液气按键服务端 / 开屏钩子）文件已删、代码与工具脚本无残留引用"
          + (f"：{(files + refs + tools)[:6]}" if files or refs or tools else ""))
    lang = {n: json.loads((RES / f"assets/radaraddon/lang/{n}.json").read_text(encoding="utf-8")) for n in ("zh_cn", "en_us")}
    need = set(re.findall(r'"(radaraddon\.track\.[a-z0-9_.]+)"', clicks)) | {"radaraddon.track.goggle.faces"}
    miss = [f"{n}:{k}" for n, d in lang.items() for k in sorted(need) if k not in d]
    dead = [f"{n}:{k}" for n, d in lang.items() for k in d
            if k.startswith(("radaraddon.track.ui.", "key.radaraddon.track_hydro", "key.categories.radaraddon.track"))]
    faces = all("顶面" not in d["radaraddon.track.goggle.faces"].split("刹车")[0] if n == "zh_cn" else "top or inner face: brake" not in d["radaraddon.track.goggle.faces"]
                for n, d in lang.items())
    check(len(need) >= 9 and not miss and not dead and faces,
          f"E3 悬挂提示文字两种语言齐全（{len(need)} 项）、界面 / 按键死键已删、护目镜说明改成内侧面刹车"
          + (f"：缺 {miss[:6]}" if miss else "") + (f"：死键 {dead[:6]}" if dead else ""))
    # TR-4 B：只吃穿甲（验收 5）——CBC 大炮 / 机炮 HEAD 钩子按类名字符串反射找桥（不硬引履带实现）、穿甲穿过不拆方块；
    # 我们自己的穿甲路径同样施伤；爆炸三条路都不拆履带（Detonate 剔除、CBC 旧爆炸钩子剔除、自有爆炸逐格跳过，射流按破甲扣）；部分伤害兜底
    mixdir = SRC / "mixin/cbc"
    for name in ("MixinAbstractBigCannonProjectile", "MixinAbstractAutocannonProjectile"):
        t = (mixdir / f"{name}.java").read_text(encoding="utf-8")
        check('Class.forName("com.yourname.radaraddon.vehicle.wheel.TrackArmorBridge"' in t and "import com.yourname.radaraddon.vehicle.wheel" not in t
              and "radar$trackHit(self, blockHitResult.getBlockPos(), blockHitResult.getLocation()" in t and "KinematicOutcome.PENETRATE" in t,
              f"{name}：履带命中走字符串桥，穿甲 = 穿过不拆方块")
    # TR-5 R1 CBCMS 等自己重写穿甲的弹一发拆格：任何 CBC 弹丸 tick 期间（反射进出作用域）Level.setBlock 开头拦完好排的履带格；
    # 断带 / 甩掉的排照常拆（先打断，再打中才拆）
    scope = (mixdir / "MixinCannonProjectileTrackScope.java").read_text(encoding="utf-8")
    sguard = (SRC / "mixin/MixinTrackShellGuard.java").read_text(encoding="utf-8")
    sscope = (WHEEL / "TrackShellScope.java").read_text(encoding="utf-8")
    bridge = (WHEEL / "TrackArmorBridge.java").read_text(encoding="utf-8")
    mixcfg = json.loads((RES / "mixins.radaraddon.json").read_text(encoding="utf-8"))
    mixall = mixcfg.get("mixins", []) + mixcfg.get("server", []) + mixcfg.get("client", [])
    check('Class.forName("com.yourname.radaraddon.vehicle.wheel.TrackShellScope"' in scope and "import com.yourname.radaraddon" not in scope
          and '"m_8119_"' in scope and '@At("HEAD")' in scope and '@At("RETURN")' in scope
          and '"m_6933_(' in sguard and "cir.setReturnValue(false)" in sguard
          and "if (t.rowState() != TrackDamage.OK) {" in sscope and "return false;\n\t\t}" in sscope and "TrackArmor.hit(level, pos" in sscope
          and "t.rowState() != TrackDamage.OK) return NOT_TRACK;" in bridge
          and "MixinTrackShellGuard" in mixall and "cbc.MixinCannonProjectileTrackScope" in mixall,
          "CBC 弹丸 tick 期间完好排履带格不被拆（按穿甲扣耐久）；断带 / 甩掉的排照常拆")
    pbd = (mixdir / "MixinPartialBlockDamageManager.java").read_text(encoding="utf-8")
    check("radar$isTrack(state)" in pbd and '"track_light".equals(id.getPath())' in pbd and '"track_heavy".equals(id.getPath())' in pbd,
          "部分伤害兜底：履带格不攒 CBC 裂纹（按注册名判）")
    guard = (WHEEL / "TrackExplosionGuard.java").read_text(encoding="utf-8")
    hooks = (SRC / "strike/CbcExplosionHooks.java").read_text(encoding="utf-8")
    wds = (SRC / "destruction/WeaponDestructionService.java").read_text(encoding="utf-8")
    check("ExplosionEvent.Detonate" in guard and "instanceof com.yourname.radaraddon.destruction.DestructionExplosion) return;" in guard
          and "TrackExplosionGuard.filter(level, explosion.getToBlow())" in hooks
          and "TrackArmor.isTrack(cell.state)" in wds and "if(cell.bored)com.yourname.radaraddon.vehicle.wheel.TrackArmor.heat(level,pos,job.jetEntry(cell));" in wds,
          "爆炸不拆履带：Detonate / CBC 爆炸钩子剔除、自有爆炸逐格跳过、破甲射流按破甲扣")
    nap = (SRC / "munitions/big_cannon/NavalApImpact.java").read_text(encoding="utf-8")
    rcws = (SRC / "rcws/RcwsShellFlight.java").read_text(encoding="utf-8")
    check("TrackArmor.hit(level, pos, hitLoc," in nap and "TrackDamage.BIG_AP" in nap and "TrackArmor.hit(level, pos, at," in rcws
          and "TrackDamage.AUTO_AP" in rcws, "本模组舰炮穿甲 / RCWS 机炮命中履带按穿甲施伤")
    # TR-4 B：修理（验收 6）与断带 / 甩带
    rp = (SRC / "network/TrackRepairPacket.java").read_text(encoding="utf-8")
    check("p.isPassenger()" in rp and '"radaraddon.track.repair.seated"' in rp and "SensorDisplayWrench.held(p)" in rp
          and "TrackBlockEntity.REPAIR_REACH" in rp and "t.repairTick(p)" in rp, "修理包：坐着 / 没扳手 / 够不着修不了，服务端校验")
    check("REPAIR_SECONDS = 8.0, SPLICE_SECONDS = 16.0, RELAY_RANGE = 6.0" in be and "REPAIR_KEEP_TICKS = 600" in be
          and '"radaraddon.track.repair.moving"' in be and '"radaraddon.track.repair.far"' in be and "thrown.discard()" in be,
          "修理：8 s、找不到地上那条 16 s、离地上那条 ≤ 6 m、车在动修不了、松手保留 30 s、接回去删实体")
    dbg = (WHEEL / "TrackDebugCommands.java").read_text(encoding="utf-8")
    check('Commands.literal("trackbreak")' in dbg and dbg.count(".requires(s -> s.hasPermission(2))") == 2
          and "getChunkNow(" in dbg and "public void repairRowNow()" in be,
          "测试指令 /trackbreak（OP）：只扫已加载区块已有方块实体，打断 / 打坏 / 整排修好最近一排")
    # TR-5 C 取代 TR-4 的"断带开 1.5 m 整条甩掉"：断带边开边铺（TrackUnwind），全部铺完才甩；诱导轮坏开 4 m 甩带不变
    check("if (unwind != null && unwind.state() == TrackUnwind.DONE) throwTrack(unwind);" in be
          and "else if (slackMove >= TrackDamage.SLACK_THROW) throwTrack(null);" in be
          and 'tag.putDouble("TrackBeltHp"' in be and 'tag.putBoolean("TrackBeltOff"' in be and 'tag.putUUID("TrackThrownId"' in be,
          "断带边开边铺、铺完甩掉（TR-5）/ 诱导轮坏开 4 m 甩带；NBT 键 TrackBeltHp / RoadHp / EndHp / BeltOff / ThrownId")
    thrown = (WHEEL / "ThrownTrackEntity.java").read_text(encoding="utf-8")
    check('tag.putByte("TrackUnwindState"' in be and 'tag.putFloat("TrackBreakAt"' in be and 'tag.putShort("TrackLaid"' in be
          and 'tag.putLongArray("TrackUnwindData"' in be and 'tag.contains("Plates", Tag.TAG_LIST)' in thrown
          and 'tag.getList("Links", Tag.TAG_FLOAT)' in thrown and "protected WheelHeightProbe groundProbe(" in be
          and "return new WheelLevelProbe(level);" in base and "TrackChainProbe.wrap(base, layers" in be,
          "TR-5 断带链条：新 NBT 键 TrackUnwindState / BreakAt / Laid / UnwindData；甩掉的履带逐块存（旧直链照读）；履带格接地采样叠链条（其他车轮仍只看方块）")
    check("THROWN_TRACK = ENTITIES.register(" in mod and '"thrown_track"' in mod, "新实体 radaraddon:thrown_track 已注册")
    # TR-4 C：扬尘 / 打滑烟 / 水花 / 雪 / 排气烟 / 命中 / 修理效果不用原版粒子和方块贴图（验收 7）；驾驶反馈各类顶层类
    for name, path in (("TrackEffects", SRC / "client/TrackEffects.java"), ("TrackDriveFx", SRC / "client/TrackDriveFx.java"),
                       ("TrackDamageFx", WHEEL / "TrackDamageFx.java"), ("TrackRepairClient", SRC / "client/TrackRepairClient.java")):
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", path.read_text(encoding="utf-8"), flags=re.S)
        vanilla = re.findall(r"\bParticleTypes\.\w+|\bBlockParticleOption\b|\bDustParticleOptions\b|\bItemParticleOption\b", body)
        check(not vanilla, f"{name}：不用原版粒子 / 方块贴图粒子" + (f"：{sorted(set(vanilla))[:4]}" if vanilla else ""))
    fx = (SRC / "client/TrackEffects.java").read_text(encoding="utf-8")
    # TR-5 R1 用户 10-29 截图"这团白的不要"：尘云 ROTOR_DUST、急刹灰烟、排气烟都去掉，只留地面色土粒（原 TR-4 验收 7 这条随之改，见 TR-5 卡 R1）
    dfx0 = (SRC / "client/TrackDriveFx.java").read_text(encoding="utf-8")
    check("ModParticles.ROTOR_SAND" in fx and "setColor(" in fx and "ROTOR_DUST.get()" not in fx and "SSMOKE_6SMALL.get()" not in fx
          and "exhaust(" not in dfx0 and "addParticle(" not in dfx0,
          "扬尘：只留本模组 ROTOR_SAND 地面色土粒；白色尘云 / 急刹灰烟 / 排气烟去掉")
    sounds = json.loads((RES / "assets/radaraddon/sounds.json").read_text(encoding="utf-8"))
    ogg = RES / "assets/radaraddon/sounds/wu_ren_che_xing_zou_.ogg"
    check("drone_track_walk" in sounds and ogg.is_file() and ogg.read_bytes()[:4] == b"OggS",
          "履带哗啦声：面包 drone_track_walk 的 .ogg 已进仓库（OggS）")
    # TR-5 R1 履带声换成用户 10-29 给的录音（重型 = 轴心国、轻型 = 法国；车外单声道按距离衰减，车内立体声贴着听者）
    # 发动机同样换成用户录音（重型 Pershing / 轻型 Vickers；启动一下 + 怠速 / 高转两条循环，全单声道按距离衰减）
    bad = []
    clips = [(f"track_clatter_{n}", c) for n, c in (("heavy_ext", 1), ("heavy_int", 2), ("light_ext", 1), ("light_int", 2))]
    clips += [(f"track_engine_{p}_{k}", 1) for p in ("start", "idle", "throttle") for k in ("heavy", "light")]
    clips += [(f"track_gear_{d}", 1) for d in ("up", "down")] + [(f"track_repair_{p}", 1) for p in ("start", "use", "end")]
    hits = {"track_hit_small": 4, "track_ricochet": 4, "track_hit_big": 4, "track_snap": 7, "track_destroyed": 4}
    for ev, n in hits.items():
        if ev not in sounds or [x["name"] for x in sounds[ev]["sounds"]] != [f"radaraddon:{ev}_{i}" for i in range(1, n + 1)]:
            bad.append(ev)
        clips += [(f"{ev}_{i}", 1) for i in range(1, n + 1)]
    for ev, chans in clips:
        f = RES / f"assets/radaraddon/sounds/{ev}.ogg"
        raw = f.read_bytes() if f.is_file() else b""
        i = raw.find(b"\x01vorbis")
        grouped = any(ev.startswith(g + "_") for g in hits)
        if not ((grouped or (ev in sounds and sounds[ev]["sounds"][0]["name"] == f"radaraddon:{ev}")) and raw[:4] == b"OggS" and i >= 0 and raw[i + 11] == chans):
            bad.append(ev)
    dfx = (SRC / "client/TrackDriveFx.java").read_text(encoding="utf-8")
    lsnd = (SRC / "client/TrackLoopSound.java").read_text(encoding="utf-8")
    dfx2 = (WHEEL / "TrackDamageFx.java").read_text(encoding="utf-8")
    check(not bad and "ModSounds.TRACK_CLATTER_HEAVY_INT" in dfx and "ModSounds.TRACK_CLATTER_LIGHT_EXT" in dfx
          and "loop(mc, st, st.clatterSound, clatter, TrackLoopSound.CLATTER, inside, now)" in dfx
          and "new TrackLoopSound(sound, st, mode, interior)" in dfx
          and "this.relative = interior;" in lsnd and "Attenuation.NONE" in lsnd
          and "ModSounds.TRACK_ENGINE_START_HEAVY" not in dfx and "ModSounds.TRACK_ENGINE_START_LIGHT" not in dfx and "ModSounds.TRACK_ENGINE_THROTTLE_LIGHT" in dfx and "ModSounds.ENGINE_LOOP" not in dfx
          and "START_SETTLE_TICKS" not in dfx and "cranking" not in dfx and "static double throttleMix(" in lsnd
          and "ModSounds.TRACK_GEAR_UP : ModSounds.TRACK_GEAR_DOWN" in dfx and "ModSounds.NUKE_FALL_TICK" not in dfx
          and "TrackDamageFx.repairStart(sl, here)" in be and "ModSounds.TRACK_REPAIR_USE" in dfx2 and "ModSounds.TRACK_REPAIR_END" in dfx2
          and "ModSounds.TRACK_SNAP" in dfx2 and "ModSounds.TRACK_HIT_SMALL" in dfx2 and "TrackDamageFx.destroyed(sl" in sscope
          and "round == TrackDamage.AUTO_AP, vel, round);" in (WHEEL / "TrackArmor.java").read_text(encoding="utf-8"),
          "履带车声：用户录音 38 段（履带 4 段车外单声道 / 车内立体声，发动机启动 + 怠速 + 高转，升 / 降档，扳手开修 / 拧动 / 收起，"
          "中弹小 / 大口径 + 跳弹、打断、打烂各组随机），"
          "按车型 / 坐没坐车上选，发动机从停到响先放启动声、点着火再起循环" + (f"：{bad}" if bad else ""))
    rend = (SRC / "client/TrackRenderer.java").read_text(encoding="utf-8")
    # M1 打坏的轮子歪在轴上挪进 TrackBones（渲染器照搬它的骨骼）
    tilt_ok = "TrackBones.of(" in rend and "private double[] tilt(int i, double dz, double dy)" in (WHEEL / "TrackBones.java").read_text(encoding="utf-8")
    check("linkHide[k]" in rend and "sag(kind" in rend and "breakAt(" in rend and tilt_ok and "if (off)" in rend,
          "损坏画面：断口跟着履带走、上段塌、打坏的轮子歪 / 黑、甩掉不画环带")
    for name, path in (("TrackDriveFx", SRC / "client/TrackDriveFx.java"), ("TrackDriveState", SRC / "client/TrackDriveState.java"),
                       ("TrackLoopSound", SRC / "client/TrackLoopSound.java"), ("TrackRepairClient", SRC / "client/TrackRepairClient.java"),
                       ("ThrownTrackRenderer", SRC / "client/ThrownTrackRenderer.java"), ("ThrownTrackGeoModel", SRC / "client/ThrownTrackGeoModel.java"),
                       ("TrackUnwindView", SRC / "client/TrackUnwindView.java"),
                       ("ThrownTrackEntity", WHEEL / "ThrownTrackEntity.java"), ("TrackArmor", WHEEL / "TrackArmor.java"),
                       ("TrackDamageFx", WHEEL / "TrackDamageFx.java"), ("TrackRepairPacket", SRC / "network/TrackRepairPacket.java")):
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", path.read_text(encoding="utf-8"), flags=re.S)
        check(body.count("class ") == 1 and "enum " not in body and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body),
              f"{name}: 只有一个顶层类、无枚举、无匿名类")
    # TR-3 液气 / 界面类的顶层类约束 → TR-6 E 用户要求去界面 / 按键：那几个类删了，改查液气新类（事件订阅 / 纯函数）与履带通道
    for name, path in (("TrackHydro", WHEEL / "TrackHydro.java"), ("TrackHydroClicks", WHEEL / "TrackHydroClicks.java"),
                       ("TrackNetwork", SRC / "network/TrackNetwork.java")):
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", text_or_empty(path), flags=re.S)
        check(body.count("class ") == 1 and "enum " not in body and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body),
              f"{name}: 只有一个顶层类、无枚举、无匿名类")



BELT_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class TrackBeltCheck {
  public static void main(String[] a) {
    System.out.println("R " + TrackBeltSpeed.row(new double[]{2.0, 2.0, 2.0, 2.0, 0.0}, 5) + " " + TrackBeltSpeed.row(new double[]{0, 0, 0}, 3)
      + " " + TrackBeltSpeed.row(new double[]{-1.5, 0.2, -3.0, Double.NaN}, 4) + " " + TrackBeltSpeed.pick(2.0, -2.0));
    // 2 m/s 走 100 tick，排尾格（主动轮，排里最后一格）第 20..79 tick 悬空（例：车尾挂在方块边外）、其余格着地：
    // 履带声门关了几 tick、板相位走了多远（同 TrackBlockEntity.stepPlates：每 tick 带速 × 0.05 s）
    long movingAt = Long.MIN_VALUE; int closed = 0; double travel = 0;
    for (long t = 1000; t < 1100; t++) {
      boolean rearOff = t >= 1020 && t < 1080;
      double[] r = {2.0, 2.0, 2.0, 2.0, rearOff ? 0.0 : 2.0};
      double belt = TrackBeltSpeed.row(r, 5);
      travel += belt * 0.05;
      if (Math.abs(belt) > TrackBeltSpeed.MOVING) movingAt = t;
      if (!TrackBeltSpeed.clatterOn(t, movingAt)) closed++;
    }
    System.out.println("G " + closed + " " + travel + " " + (TrackBeltSpeed.clatterOn(5000, Long.MIN_VALUE) ? 1 : 0)
      + " " + (TrackBeltSpeed.clatterOn(5000, 4960) ? 1 : 0) + " " + (TrackBeltSpeed.clatterOn(5000, 4959) ? 1 : 0));
    System.out.println("V " + TrackBeltSpeed.clatterVolume(0) + " " + TrackBeltSpeed.clatterVolume(1.33) + " " + TrackBeltSpeed.clatterVolume(6.0)
      + " " + TrackBeltSpeed.clatterVolume(-20) + " " + TrackBeltSpeed.clatterPitch(1.0) + " " + TrackBeltSpeed.clatterPitch(30));
  }
}
"""


def belt_unit(jdk):
    """S1 履带声 / 板相位的带速（调生产 TrackBeltSpeed，纯 Java）：整排各格取绝对值最大（排尾格一格悬空不算停）；履带声门从没走过 = 关
    （旧式 now − Long.MIN_VALUE 溢出算成刚走过）、停 40 tick 内开；音量开方（1.33 m/s ≥ 0.4，旧式 v / 6 只有 0.2）。
    旧代码只看排尾格（visRoll）、没有 TrackBeltSpeed → 编译不过 → 记失败。"""
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for TrackBeltSpeed unit test")
        return
    java = str(Path(javac).with_name("java" + suffix))
    src = [WHEEL / f"{n}.java" for n in ["TrackBeltSpeed"]]
    with tempfile.TemporaryDirectory(prefix="radar-track-belt-") as folder:
        h = Path(folder) / "TrackBeltCheck.java"
        h.write_text(BELT_HARNESS, encoding="utf-8")
        missing = [p.name for p in src if not p.is_file()]
        r = None if missing else subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, src), str(h)], capture_output=True, text=True)
        if missing or r.returncode != 0:
            check(False, "S1 TrackBeltSpeed 生产函数编译（row / clatterOn / clatterVolume）：" + (f"缺 {missing}" if missing else r.stderr[-600:]))
            return
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackBeltCheck"],
                             check=True, capture_output=True, text=True).stdout
    L = {line.split()[0]: [float(x) for x in line.split()[1:]] for line in out.splitlines() if line.strip()}
    check(L["R"] == [2.0, 0.0, -3.0, 2.0], f"S1 一排带速 = 各格取绝对值最大（排尾格悬空 0、其余 2.0 → 2.0；全排 0 → 0；NaN 不算）：{L['R']}")
    g = L["G"]
    check(g[0] == 0 and abs(g[1] - 10.0) < 1e-9,
          f"S1 排尾格悬空 60 tick、其余格着地 2 m/s：履带声门一直开（关 {g[0]:.0f} tick；旧式只看排尾格关 20 tick）、板相位走 {g[1]:.2f} m（= 10；旧式 4）")
    check(g[2:] == [0.0, 1.0, 0.0], f"S1 履带声门：从没走过 = 关（旧式 now − Long.MIN_VALUE 溢出 = 开）、停 40 tick 内开、41 tick 关：{g[2:]}")
    v = L["V"]
    check(v[0] == 0.0 and v[1] >= 0.4 and abs(v[2] - 0.9) < 1e-12 and abs(v[3] - 0.9) < 1e-12 and abs(v[4] - 0.75) < 1e-12 and abs(v[5] - 1.35) < 1e-12,
          f"S1 履带声音量按带速开方：0 → 0、1.33 m/s → {v[1]:.3f}（≥ 0.4；旧式 v / 6 × 0.9 = 0.20、车内 0.17）、≥ 6 m/s → 0.9；音调 0.7 + 0.05 v 夹 1.35")


def belt_wiring():
    """S1 接线：板相位（服务端 / 客户端）、履带声、HUD 车速都用整排带速；履带声门用 clatterOn；声音引擎丢掉的那份会换新的。"""
    be = (WHEEL / "TrackBlockEntity.java").read_text(encoding="utf-8")
    ds = text_or_empty(ROOT / "src/main/java/com/yourname/radaraddon/client/TrackDriveState.java")
    fx = text_or_empty(ROOT / "src/main/java/com/yourname/radaraddon/client/TrackDriveFx.java")
    ls = text_or_empty(ROOT / "src/main/java/com/yourname/radaraddon/client/TrackLoopSound.java")
    check(be.count("p.advance(rowBelt() * HYDRO_TICK, restStepPx);") == 2 and "p.advance(visRoll" not in be and "public double rowBelt()" in be
          and "TrackBeltSpeed.pick(v, c.visRoll)" in be,
          "S1 板相位（服务端 stepPlates / 客户端 clientPlates）按整排带速 rowBelt 走，不再只看排尾格 visRoll（排尾格悬空时板不停）")
    check("speed = Math.max(speed, Math.abs(lead.rowBelt()));" in ds and "speed > TrackBeltSpeed.MOVING" in ds
          and "TrackBeltSpeed.clatterOn(now, st.movingAt)" in fx and "now - st.movingAt" not in fx,
          "S1 履带声 / HUD 车速按整排带速，履带声门用 TrackBeltSpeed.clatterOn（不再 now − movingAt 溢出）")
    check("!mc.getSoundManager().isActive(cur)" in fx and "TrackBeltSpeed.clatterVolume(state.speed)" in ls,
          "S1 循环声：声音引擎没接 / 丢掉的那份（自己的 stopped 不会置）换新的；履带声音量按带速开方")


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    args = ap.parse_args()
    G = load("tr_geometry", ART / "geometry.py")
    r = subprocess.run([sys.executable, str(ART / "build.py"), "--check"], capture_output=True, text=True)
    check(r.returncode == 0, "art/track/build.py --check（确定性、与仓库一致、几何 / UV / 贴图校验）" + ("" if r.returncode == 0 else "\n" + r.stdout[-2000:]))
    AC = load("tr_animcheck", ART / "animcheck.py")
    probs = AC.run(False)
    check(not probs, f"animcheck：穿模 / 脱开 / 相邻格 / 闪烁 {len(probs)} 条")
    java_parity(G, args.jdk or os.environ.get("JAVA_HOME"))
    hydro_unit(args.jdk or os.environ.get("JAVA_HOME"))
    belt_unit(args.jdk or os.environ.get("JAVA_HOME"))
    bogie_checks(G, args.jdk or os.environ.get("JAVA_HOME"))
    bones_checks(AC, args.jdk or os.environ.get("JAVA_HOME"))
    vv_roller_checks(G, args.jdk or os.environ.get("JAVA_HOME"))
    ib_checks(G, args.jdk or os.environ.get("JAVA_HOME"))
    js_parity(G)
    js_bogie(G)
    js_bones(G)
    kinematics(G)
    resources(G)
    wiring()
    bogie_wiring()
    belt_wiring()
    # TR-6 G 碾压薄墙：判定函数 G1 / 线程边界 G2 / 仿真（tools/ai/test_track_crush.py）
    for ok, label in load("tr_crush", ROOT / "tools/ai/test_track_crush.py").run(args.jdk or os.environ.get("JAVA_HOME")):
        check(ok, "TR-6 G " + label)
    # TR-6 H 端轮打坏后脱落：掉下的轮子物理 H1 / 缺端轮环带与接线 H2（tools/ai/test_track_wheel_debris.py）
    for ok, label in load("tr_debris", ROOT / "tools/ai/test_track_wheel_debris.py").run(args.jdk or os.environ.get("JAVA_HOME")):
        check(ok, "TR-6 H " + label)
    fails = [l for ok, l in results if not ok]
    for ok, l in results:
        if not ok:
            print("FAIL", l)
    print(f"track assets: {len(results) - len(fails)}/{len(results)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
