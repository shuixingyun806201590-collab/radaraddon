"""TR-1/TR-2 履带：美术资源 / 姿态与环带公式 / 接线一致性检查（不需要 Minecraft）。

- art/track/build.py --check：资源确定性生成、与仓库（含 src/main/resources）逐字节一致、几何 / UV / 贴图校验无误；
- art/track/animcheck.py：整排 1–4 格 × 端轮偏移 × 减震 × 相位：环带包住所有圆、节距、无穿模、轮轴入板、无贴图闪烁；
- 物理尺寸（WheelKind.TRACK_*、CarTireMount）与美术几何（geometry.py）一致；TrackPose.java 与 geometry.pose 逐值一致（含端轮偏移），
  TrackLoop.java 与 geometry.loop_links 逐值一致（随机整排：格数、各格减震、两端偏移、行驶距离）；端轮范围 / 预设 / 挡泥板上限 / 越障高度同式；
- 正向运动学：静载负重轮心 / 接地点 = 物理；默认诱导轮 / 主动轮抬离地面；轮子外缘线速度 = 履带速度；履带中线 = anchorSide；
- 方块状态 64 个变体（车头 × 左右 × 前后 × 侧裙 → 8 个静态模型 + 拆侧裙 1 个）；渲染器用到的骨骼名都存在；GeckoLib 资源名对得上；
- 新增 Java 文件无嵌套 / 匿名类、无枚举 switch（顶层类约束）。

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
                  + p.roadArmScale + " " + p.idlerArmPosZ + " " + p.idlerArmRotX + " " + p.idlerArmScale + " " + p.idlerArmPosY + " " + p.roadArmPosY + " " + p.boomPosZ + " " + p.boomRotX + " " + p.boomScale);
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
PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelKind", "CarTireMount", "TrackPose", "TrackLoop", "TrackShoeChain", "TrackPegTrial"]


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
            jv = list(map(float, f[10:18])) + list(map(float, f[20:31]))
            pv = [p["road"][0], p["road"][2], p["idler"][0], p["idler"][1], p["idler"][2], p["sprocket"][0], p["sprocket"][1], p["sprocket"][2],
                  p["road_arm"][1], p["road_arm"][2], p["road_arm"][4], p["idler_arm"][1], p["idler_arm"][2], p["idler_arm"][4], p["idler_arm"][0], p["road_arm"][0],
                  p["idler_boom"][1], p["idler_boom"][2], p["idler_boom"][4]]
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
    for kind, k in G.KINDS.items():
        name = k["block"]
        geo = json.loads((RES / f"assets/radaraddon/geo/{name}.geo.json").read_text(encoding="utf-8"))
        names = {b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
        used = set(re.findall(r'(?:bone|armBone)\(model, "([a-z_]+)"', rend)) | set(re.findall(r'"([a-z_]+)"\.equals\(bone\.getName\(\)\)', rend))
        # TR-3 加扭杆摆臂 / 端头（负重轮 road_arm / road_tbar，诱导轮 idler_arm / idler_tbar / 内侧撑臂 idler_boom）
        check(used == {"road", "idler", "sprocket", "link", "road_arm", "road_tbar", "idler_arm", "idler_tbar", "idler_boom"} and used <= names,
              f"{name}: 渲染器用到的骨骼 {sorted(used)} 都在 geo 里")
        check(f'"geo/{name}.geo.json"' in geo_model, f"{name}: TrackGeoModel 引用这份 geo")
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


def wiring():
    for name in ("TrackBlock", "TrackBlockEntity", "TrackPose", "TrackLoop", "TrackAdjust", "TrackWrenchEvents"):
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
    check('BooleanProperty.create("skirt")' in blk and "setValue(SKIRT, true)" in blk, "方块状态 skirt（默认装着）")
    base = (WHEEL / "WheelBlockEntityBase.java").read_text(encoding="utf-8")
    ground = (WHEEL / "WheelGround.java").read_text(encoding="utf-8")
    check("stepAssistMax(speedAlong)" in base and "return sample(probe, anchor, heading, speedAlong, radius, travel, stampNanos, WheelTuning.STEP_ASSIST_MAX);" in ground,
          "台阶辅助高度可按轮子覆盖，默认仍是 STEP_ASSIST_MAX（其他轮子不变）")
    ignore = (ROOT / ".gitignore").read_text(encoding="utf-8")
    check("!/art/track/" in ignore, ".gitignore 放行 art/track/")
    # TR-3 液气悬挂 / 悬挂界面：独立通道、新 NBT 键、按键与界面文字两种语言齐全、顶层类
    hydro = (WHEEL / "TrackHydroControl.java").read_text(encoding="utf-8")
    net = (SRC / "network/TrackNetwork.java").read_text(encoding="utf-8")
    keys = (SRC / "client/TrackHydroKeys.java").read_text(encoding="utf-8")
    scr = (SRC / "client/screen/TrackConfigScreen.java").read_text(encoding="utf-8")
    mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
    # TR-4 加修理包（编号 2）按规矩升到协议 2（原 TR-3 写的是协议 1 / 2 个包，见 TR-4 卡修改申请）；
    # TR-5 C 包不变、双端语义变了（甩掉履带实体的生成数据改逐块、排尾格新同步键）→ 协议 3
    check('new ResourceLocation("radaraddon", "track")' in net and 'PROTOCOL = "3"' in net and net.count("registerMessage(") == 3
          and "TrackRepairPacket::handle" in net and "TrackNetwork.register();" in mod,
          "液气 / 界面 / 修履带走独立通道 radaraddon:track 协议 3（3 个 C2S 包），主通道不动")
    check('putDouble("TrackHydroTarget"' in be and 'putDouble("TrackHydroNow"' in be and 'putByteArray("TrackHydroCh"' in be
          and "protected double extensionNow()" in be and "protected double extensionNow()" in base,
          "液气升高：新 NBT 键 TrackHydro*，交给物理当支柱伸出量（起落架默认仍是加长）")
    check("public static long shipOf(" in hydro and "HOLD_TICKS" in hydro and "gameTime - h[1] > HOLD_TICKS" in hydro, "按键按车记、几 tick 收不到算松开")
    lang = {n: json.loads((RES / f"assets/radaraddon/lang/{n}.json").read_text(encoding="utf-8")) for n in ("zh_cn", "en_us")}
    need = set(re.findall(r'"((?:key|radaraddon)\.[a-z0-9_.]*track[a-z0-9_.]*)"', keys + scr))
    need |= {f"key.radaraddon.track_hydro_{c}_{d}" for c in range(1, 5) for d in ("up", "down")}
    miss = [f"{n}:{k}" for n, d in lang.items() for k in sorted(need) if not k.endswith((".", "_")) and k not in d]
    check(not miss, f"液气按键 / 悬挂界面文字两种语言齐全（{len(need)} 项）" + (f"：缺 {miss[:6]}" if miss else ""))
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
          and "if (t.rowState() != TrackDamage.OK) return false;" in sscope and "TrackArmor.hit(level, pos" in sscope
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
          and "TrackArmor.isTrack(cell.state)" in wds and "if(cell.bored)com.yourname.radaraddon.vehicle.wheel.TrackArmor.heat(level,pos);" in wds,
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
    check("ModParticles.ROTOR_SAND" in fx and "ModParticles.ROTOR_DUST" in fx and "SSMOKE_6SMALL" in fx and "setColor(" in fx,
          "扬尘：本模组 ROTOR_SAND / ROTOR_DUST 染地面色、打滑冒面包 SSMOKE_6SMALL")
    sounds = json.loads((RES / "assets/radaraddon/sounds.json").read_text(encoding="utf-8"))
    ogg = RES / "assets/radaraddon/sounds/wu_ren_che_xing_zou_.ogg"
    check("drone_track_walk" in sounds and ogg.is_file() and ogg.read_bytes()[:4] == b"OggS",
          "履带哗啦声：面包 drone_track_walk 的 .ogg 已进仓库（OggS）")
    rend = (SRC / "client/TrackRenderer.java").read_text(encoding="utf-8")
    check("linkHide[k]" in rend and "sag(kind" in rend and "breakAt(" in rend and "tilt(model" in rend and "if (off)" in rend,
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
    for name, path in (("TrackHydroControl", WHEEL / "TrackHydroControl.java"), ("TrackConfigScreen", SRC / "client/screen/TrackConfigScreen.java"),
                       ("TrackHydroKeys", SRC / "client/TrackHydroKeys.java"), ("TrackHydroClient", SRC / "client/TrackHydroClient.java"),
                       ("TrackConfigPacket", SRC / "network/TrackConfigPacket.java"), ("TrackHydroPacket", SRC / "network/TrackHydroPacket.java")):
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", path.read_text(encoding="utf-8"), flags=re.S)
        check(body.count("class ") == 1 and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body), f"{name}: 只有一个顶层类、无匿名类")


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
    js_parity(G)
    kinematics(G)
    resources(G)
    wiring()
    # TR-6 G 碾压薄墙：判定函数 G1 / 线程边界 G2 / 仿真（tools/ai/test_track_crush.py）
    for ok, label in load("tr_crush", ROOT / "tools/ai/test_track_crush.py").run(args.jdk or os.environ.get("JAVA_HOME")):
        check(ok, "TR-6 G " + label)
    fails = [l for ok, l in results if not ok]
    for ok, l in results:
        if not ok:
            print("FAIL", l)
    print(f"track assets: {len(results) - len(fails)}/{len(results)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
