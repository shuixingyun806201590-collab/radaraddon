"""TR-1 履带：美术资源 / 姿态公式 / 接线一致性检查（不需要 Minecraft）。

- art/track/build.py --check：资源确定性生成、与仓库（含 src/main/resources）逐字节一致、几何 / UV / 贴图校验无误；
- art/track/animcheck.py：压缩全程 × 行驶距离 × 四种格（中间 / 两端 / 单独）× 左右无穿模、相邻格不穿模、履带板等距、三种姿态无贴图闪烁；
- 物理尺寸（WheelKind.TRACK_*、CarTireMount）与美术几何（geometry.py）一致；TrackPose.java 与 geometry.pose 逐值一致；
- 正向运动学：静载负重轮心 / 接地点 = 物理；端轮外圈底 = 履带底；上段履带外表面 = 端轮顶；履带中线 = anchorSide；
- 方块状态 32 个变体（车头 × 左右 × 前后）转角正确；渲染器用到的骨骼名都存在；GeckoLib 模型资源名对得上；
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
  public static void main(String[] a) {
    WheelKind[] ks = {WheelKind.TRACK_LIGHT, WheelKind.TRACK_HEAVY};
    for (WheelKind k : ks) {
      System.out.println("K " + k.id + " " + k.radius + " " + k.travel + " " + k.sag + " " + k.anchorY + " " + k.anchorSide + " "
        + k.speedPerRpm + " " + k.driveRadius + " " + k.latGrip + " " + TrackPose.beltPx(k) + " " + TrackPose.roadRadius(k) + " "
        + TrackPose.plateFace(k) + " " + TrackPose.endOffset(k) + " " + TrackPose.shaftScale(k) + " "
        + k.steerable + " " + k.brakeable + " " + k.retractable + " " + k.frontSteer() + " " + k.isGear() + " " + k.isTire() + " " + k.isTrack());
      for (double c : new double[]{-1, 0, 0.05, 0.105, 0.14, 0.2, 0.3, 0.45})
        for (double d : new double[]{-3.7, -0.13, 0, 0.011, 0.2, 0.249, 1.7, 52.3})
          for (int r = 0; r < 2; r++) {
            TrackPose p = TrackPose.of(k, c, d, r == 1);
            StringBuilder sb = new StringBuilder("P " + k.id + " " + c + " " + d + " " + r + " " + p.suspPosY + " " + p.roadRotX + " " + p.endRotX
              + " " + p.linkBottomZ + " " + p.linkTopZ);
            for (int e = 0; e < 4; e++) {
              boolean en = (e & 1) != 0, ep = (e & 2) != 0;
              sb.append(" ").append(TrackPose.endZ(k, en, ep));
              for (int i = 0; i < 4; i++) {
                double zb = TrackPose.linkZ(i, p.linkBottomZ), zt = TrackPose.linkZ(i, p.linkTopZ);
                sb.append(" ").append(zb).append(" ").append(zt)
                  .append(" ").append(TrackPose.linkVisible(k, i, zb, en, ep) ? 1 : 0).append(" ").append(TrackPose.linkVisible(k, i, zt, en, ep) ? 1 : 0);
              }
            }
            System.out.println(sb);
          }
    }
    System.out.println("S " + TrackPose.LINK_PITCH + " " + TrackPose.LINK_LEN);
  }
}
"""
PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelKind", "CarTireMount", "TrackPose"]


def java_parity(G, jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for TrackPose parity")
        return
    java = str(Path(javac).with_name("java" + suffix))
    with tempfile.TemporaryDirectory(prefix="radar-track-pose-") as folder:
        h = Path(folder) / "TrackPoseParity.java"
        h.write_text(POSE_HARNESS, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *[str(WHEEL / f"{n}.java") for n in PURE], str(h)], check=True)
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TrackPoseParity"],
                             check=True, capture_output=True, text=True).stdout
    by_id = {v["id"]: k for k, v in G.KINDS.items()}
    worst, n, vis_bad = 0.0, 0, 0
    for line in out.splitlines():
        f = line.split()
        if f[0] == "K":
            kind = by_id[f[1]]
            k = G.KINDS[kind]
            r, tr, sag, ay, side, spr, drv, lat, beltpx, roadr, plate, endoff, shs = map(float, f[2:15])
            flags = f[15:]
            check(abs(r - k["radius"]) < 1e-12 and abs(tr - k["travel"]) < 1e-12 and abs(sag - k["sag"]) < 1e-12,
                  f"{kind}: WheelKind 接地半径 / 行程 / 下沉比例 = geometry.py")
            check(abs(ay - G.anchor_y(kind)) < 1e-12, f"{kind}: anchorY = 2/16 + 行程 × (1 − 下沉)（静载负重轮心在方块底上 2 px）")
            check(abs(side - G.anchor_side(kind)) < 1e-12, f"{kind}: anchorSide {side:.4f} = 履带中线 x_c/16")
            check(abs(drv - k["drive_radius"]) < 1e-12 and abs(spr - 2 * math.pi * drv / 60) < 1e-15,
                  f"{kind}: 主动轮半径 = 端轮外圈，直驱 speedPerRpm = 2π × 主动轮半径 / 60")
            check(abs(lat - k["lat_grip"]) < 1e-12, f"{kind}: 侧向抓地 {lat} = geometry.py")
            check(beltpx == k["belt"] and abs(roadr * 16 - G.road_r(kind)) < 1e-9, f"{kind}: 履带板厚 / 负重轮半径 = geometry.py")
            check(plate == k["plate"] and endoff == k["end_offset"], f"{kind}: 安装板外侧面 / 端轮外移 = geometry.py")
            check(abs(shs - (k["plate"] - 1 + 8) / 8) < 1e-12, f"{kind}: 半截轴缩放 = (安装板外侧面 − 1 + 8) / 8")
            check(flags == ["false", "true", "false", "false", "false", "false", "true"],
                  f"{kind}: 不转向 / 可刹 / 不收 / 不按前轴转向 / 不是起落架 / 不是轮胎 / 是履带")
        elif f[0] == "P":
            kind = by_id[f[1]]
            c, d, r = float(f[2]), float(f[3]), f[4] == "1"
            jv = list(map(float, f[5:10]))
            p0 = G.pose(kind, c, d, right=r)
            pv = [p0["susp"], p0["road"], p0["endw"], p0["shift_b"], p0["shift_t"]]
            worst = max(worst, max(abs(x - y) for x, y in zip(jv, pv)))
            rest = f[10:]
            for e in range(4):
                en, ep = bool(e & 1), bool(e & 2)
                p = G.pose(kind, c, d, right=r, ext_neg=en, ext_pos=ep)
                blk = rest[e * 17:(e + 1) * 17]
                worst = max(worst, abs(float(blk[0]) - p["end_z"]))
                for i in range(4):
                    zb, zt, vb, vt = float(blk[1 + 4 * i]), float(blk[2 + 4 * i]), blk[3 + 4 * i] == "1", blk[4 + 4 * i] == "1"
                    worst = max(worst, abs(zb - p["link_b"][i]), abs(zt - p["link_t"][i]))
                    vis_bad += (vb != p["show_b"][i]) + (vt != p["show_t"][i])
            n += 1
        elif f[0] == "S":
            check([float(v) for v in f[1:]] == [G.LINK_PITCH, G.LINK_LEN], "TrackPose 履带板节距 / 板长 = geometry.py")
    check(n == 256 and worst < 1e-9 and vis_bad == 0,
          f"TrackPose（of / linkZ / endZ / linkVisible）与 geometry.pose 逐值一致（{n} 组 × 4 种格，最大差 {worst:.1e}，显隐不符 {vis_bad}）")


def kinematics(G):
    for kind, k in G.KINDS.items():
        mdl = G.build(kind)
        sc = G.static_comp(kind)
        cx = G.x_c(kind)
        R = G.r_px(kind)
        p0 = G.pose(kind, sc, 0.0)
        hub = G.world_point(mdl, "road", (cx, G.HUB_Y, 0.0), p0)
        check(max(abs(hub[0] - cx), abs(hub[1] - G.HUB_Y), abs(hub[2])) < 1e-9, f"{kind}: 静载负重轮心在 (x_c, 2, 0)")
        phys_hub_y = G.anchor_y(kind) * 16 - (k["travel"] - sc) * 16
        check(abs(phys_hub_y - hub[1]) < 1e-9, f"{kind}: 画面负重轮心 = 物理轮心（静载）")
        for comp in (sc * 0.5, sc + 0.05, 0.75 * k["travel"]):
            p = G.pose(kind, comp, 0.0)
            h = G.world_point(mdl, "road", (cx, G.HUB_Y, 0.0), p)
            want = G.anchor_y(kind) * 16 - (k["travel"] - comp) * 16
            check(abs(h[1] - want) < 1e-9, f"{kind}: 压缩 {comp:.3f} m 时画面负重轮心 = 物理轮心")
        # 接地点：下段履带板外表面 = 轮心下 R（物理接地半径）
        b0, _ = G.bottom_run(kind)
        bot = G.world_point(mdl, "link_b0", (cx, b0, -6.5), p0)
        check(abs(bot[1] - (G.HUB_Y - R)) < 1e-9, f"{kind}: 静载下段履带外表面 = 物理接地点（轮心下 {R:g} px）")
        # 端轮：外圈底 = 履带底、外圈顶 = 上段外表面；履带中线 = anchorSide
        er = G.end_r(kind)
        check(abs(G.end_y(kind) - er - (G.HUB_Y - R)) < 1e-12 and abs(G.end_y(kind) + er - G.top_run(kind)[1]) < 1e-12,
              f"{kind}: 端轮外圈（主动轮半径 {er:g} px）底 = 履带底、顶 = 上段履带外表面")
        check(abs(cx / 16 - G.anchor_side(kind)) < 1e-12 and k["x1"] <= 8.0 and k["x0"] - k["plate"] == 1.0,
              f"{kind}: 履带中线 = anchorSide、外侧不出方块、安装板与履带之间 1 px")
        # 多边形：负重轮 8 边形外接圆 = 负重轮半径（不压进履带板）；端轮 16 边形
        road = [c for c in mdl.cubes if c["part"] == "road"]
        endw = [c for c in mdl.cubes if c["part"] == "endw"]
        rr = G.road_r(kind)
        check(len(road) == 4 and all(abs(max(c["size"][1], c["size"][2]) / 2 / math.cos(math.pi / 8) - rr) < 1e-9 for c in road),
              f"{kind}: 负重轮 8 边形（4 块），外接圆 = 负重轮半径 {rr:g} px")
        check(len(endw) == 8 and all(abs(max(c["size"][1], c["size"][2]) / 2 - (er - G.END_ZF)) < 1e-9 for c in endw),
              f"{kind}: 端轮 16 边形（8 块），内切圆 = 主动轮半径 − {G.END_ZF} px")
        check(all(c["rot"][0] in (0.0, 22.5, -22.5, 45.0, -45.0) and not c["rot"][1] and not c["rot"][2] for c in mdl.cubes),
              f"{kind}: 方块只绕 X 转 0 / ±22.5 / ±45°（物品模型合法）")
        check(len(mdl.cubes) <= 30, f"{kind}: 活动件 {len(mdl.cubes)} 块（面数少）")
        bones = {b["name"] for b in mdl.bones}
        want = {"root", "susp", "road", "endw"} | {f"link_b{i}" for i in range(4)} | {f"link_t{i}" for i in range(4)}
        check(want <= bones, f"{kind}: 骨骼齐全")
        # 滚转一致：负重轮 / 端轮外缘线速度 = 履带速度（行驶 1 m）
        p1 = G.pose(kind, sc, 1.0)
        check(abs(abs(p1["road"]) * rr / 16 - 1.0) < 1e-12 and abs(abs(p1["endw"]) * er / 16 - 1.0) < 1e-12,
              f"{kind}: 负重轮 / 端轮外圈线速度 = 履带速度")


def resources(G):
    rend = (SRC / "client/TrackRenderer.java").read_text(encoding="utf-8")
    geo_model = (SRC / "client/TrackGeoModel.java").read_text(encoding="utf-8")
    for kind, k in G.KINDS.items():
        name = k["block"]
        geo = json.loads((RES / f"assets/radaraddon/geo/{name}.geo.json").read_text(encoding="utf-8"))
        names = {b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
        used = set(re.findall(r'(?:posY|posZ|rotX|hide)\(model, "([a-z_]+)"', rend))
        used |= {f"link_{r}{i}" for r in "bt" for i in range(4)} if '"link_b" + i' in rend and '"link_t" + i' in rend else set()
        check(used and used <= names, f"{name}: 渲染器用到的骨骼 {sorted(used)} 都在 geo 里")
        check(f'"geo/{name}.geo.json"' in geo_model, f"{name}: TrackGeoModel 引用这份 geo")
        bs = json.loads((RES / f"assets/radaraddon/blockstates/{name}.json").read_text(encoding="utf-8"))["variants"]
        rot = {"north": 0, "east": 90, "south": 180, "west": 270}
        ok = len(bs) == 32
        for f, base in rot.items():
            for side in ("left", "right"):
                for fr in ("false", "true"):
                    for bk in ("false", "true"):
                        v = bs.get(f"back={bk},facing={f},front={fr},side={side}")
                        want = (base + (180 if side == "left" else 0)) % 360
                        ok = ok and v is not None and v.get("y", 0) == want and v["model"] == f"radaraddon:block/{name}_plate"
        check(ok, f"{name}: 方块状态 32 个变体（左侧 = 右侧绕 Y 转 180°，前后连接不换模型）")
        loot = json.loads((RES / f"data/radaraddon/loot_tables/blocks/{name}.json").read_text(encoding="utf-8"))
        check(loot["pools"][0]["entries"][0]["name"] == f"radaraddon:{name}", f"{name}: 掉落自己")
        item = json.loads((RES / f"assets/radaraddon/models/item/{name}.json").read_text(encoding="utf-8"))
        check(all(-16 <= v <= 32 for e in item["elements"] for v in e["from"] + e["to"]), f"{name}: 物品模型坐标在 −16..32")
        block = json.loads((RES / f"assets/radaraddon/models/block/{name}_plate.json").read_text(encoding="utf-8"))
        check(block["textures"]["casing"] == "create:block/andesite_casing" and block["textures"]["opening"] == "create:block/gearbox",
              f"{name}: 安装板用 Create 安山机壳 / 齿轮箱轴孔贴图")
        west = [e for e in block["elements"] if "west" in e["faces"] and e["faces"]["west"]["texture"] == "#opening"]
        check(len(west) == 1 and abs(west[0]["from"][0] - 0.95) < 0.06 and abs(west[0]["from"][1] - 2) < 1e-9,
              f"{name}: 内侧面轴孔（内缩 0.95 px，同 Create 齿轮箱）")
        xmax = max(e["to"][0] for e in block["elements"])
        check(abs(xmax - (k["plate"] + 8)) < 0.06, f"{name}: 安装板外侧面在方块 x {k['plate'] + 8:g}")
    check('"textures/block/track.png"' in geo_model and '"animations/track.animation.json"' in geo_model,
          "TrackGeoModel：共用贴图 / 动画资源名对得上")
    check('"track_h".equals(be.kind().id)' in geo_model, "TrackGeoModel 按 kind id 选重型 geo")


def wiring():
    for name in ("TrackBlock", "TrackBlockEntity", "TrackPose"):
        t = (WHEEL / f"{name}.java").read_text(encoding="utf-8")
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", t, flags=re.S)
        top = body.count("class ") + body.count("enum ") + body.count("interface ") + body.count("record ")
        check(top == 1 and "new " + "Object() {" not in body and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body),
              f"{name}: 只有一个顶层类型、无匿名类")
        check(not re.search(r"switch\s*\(\s*\w*(kind|side|TireSide|WheelKind|Direction|facing)", body, re.I), f"{name}: 无枚举 switch")
    for name in ("TrackRenderer", "TrackGeoModel"):
        t = (SRC / f"client/{name}.java").read_text(encoding="utf-8")
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", t, flags=re.S)
        check(body.count("class ") == 1 and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body), f"{name}: 只有一个顶层类、无匿名类")
    solver = (WHEEL / "WheelVehicleSolver.java").read_text(encoding="utf-8")
    body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", solver, flags=re.S)
    check(not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{]*\)\s*\{", body), "WheelVehicleSolver：无匿名类")
    ignore = (ROOT / ".gitignore").read_text(encoding="utf-8")
    check("!/art/track/" in ignore, ".gitignore 放行 art/track/")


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
    kinematics(G)
    resources(G)
    wiring()
    fails = [l for ok, l in results if not ok]
    for ok, l in results:
        if not ok:
            print("FAIL", l)
    print(f"track assets: {len(results) - len(fails)}/{len(results)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
