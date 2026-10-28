"""TR-1 履带（R1 仿 M1 艾布拉姆斯）：美术资源 / 姿态公式 / 接线一致性检查（不需要 Minecraft）。

- art/track/build.py --check：资源确定性生成、与仓库（含 src/main/resources）逐字节一致、几何 / UV / 贴图校验无误；
- art/track/animcheck.py：四种格 × 左右 × 压缩 × 履带板相位无穿模、相邻格、下段格界相位、三种姿态无贴图闪烁；
- 物理尺寸（WheelKind.TRACK_*、CarTireMount）与美术几何（geometry.py）一致；TrackPose.java 与 geometry.pose 逐值一致（含履带板池）；
- 正向运动学：静载负重轮心 / 接地点 = 物理；诱导轮 / 主动轮抬离地面；轮子外缘线速度 = 履带速度；履带中线 = anchorSide；
- 方块状态 32 个变体（车头 × 左右 × 前后 → 8 个静态模型）；渲染器用到的骨骼名都存在；GeckoLib 模型资源名对得上；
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
        + TrackPose.plateFace(k) + " " + TrackPose.shaftScale(k) + " " + TrackPose.topY(k) + " " + TrackPose.idlerRho(k) + " "
        + TrackPose.teeth(k) + " " + TrackPose.linkPool(k) + " " + TrackPose.suspMax(k) + " "
        + k.steerable + " " + k.brakeable + " " + k.retractable + " " + k.frontSteer() + " " + k.isGear() + " " + k.isTire() + " " + k.isTrack());
      for (int i = 0; i < TrackPose.linkPool(k); i++) System.out.println("R " + k.id + " " + i + " " + TrackPose.linkRestY(k, i) + " " + TrackPose.linkRestZ(i));
      for (double c : new double[]{-1, 0, 0.03, 0.105, 0.14, 0.2, 0.3, 0.45})
        for (double d : new double[]{-3.7, -0.13, 0, 0.011, 0.07, 0.2, 0.249, 1.7, 52.3})
          for (int r = 0; r < 2; r++)
            for (int e = 0; e < 4; e++) {
              boolean front = (e & 1) != 0, back = (e & 2) != 0;
              TrackPose p = TrackPose.of(k, c, d, r == 1, front, back);
              StringBuilder sb = new StringBuilder("P " + k.id + " " + c + " " + d + " " + r + " " + e + " " + p.type + " " + p.roadPosY + " "
                + p.roadRotX + " " + p.idlerRotX + " " + p.sprocketPosY + " " + p.sprocketRotX + " " + p.links);
              for (int i = 0; i < p.links; i++) sb.append(" ").append(p.linkPosY[i]).append(" ").append(p.linkPosZ[i]).append(" ").append(p.linkRotX[i]);
              System.out.println(sb);
            }
    }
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
    worst, n, count_bad, rest_bad = 0.0, 0, 0, 0
    for line in out.splitlines():
        f = line.split()
        if f[0] == "K":
            kind = by_id[f[1]]
            k = G.KINDS[kind]
            (r, tr, sag, ay, side, spr, drv, lat, beltpx, roadr, plate, shs, topy, irho, teeth, pool, smax) = map(float, f[2:19])
            flags = f[19:]
            check(abs(r - k["radius"]) < 1e-12 and abs(tr - k["travel"]) < 1e-12 and abs(sag - k["sag"]) < 1e-12,
                  f"{kind}: WheelKind 接地半径 / 行程 / 下沉比例 = geometry.py")
            check(abs(ay - G.anchor_y(kind)) < 1e-12, f"{kind}: anchorY = 2/16 + 行程 × (1 − 下沉)（静载负重轮心在方块底上 2 px）")
            check(abs(side - G.anchor_side(kind)) < 1e-12, f"{kind}: anchorSide {side:.4f} = 履带中线 x_c/16")
            check(abs(drv - G.drive_radius(kind)) < 1e-12 and abs(spr - 2 * math.pi * drv / 60) < 1e-15,
                  f"{kind}: 主动轮半径 = 节圆（{k['teeth']} 齿 × 4 px / 2π），直驱 speedPerRpm = 2π × 主动轮半径 / 60")
            check(abs(lat - k["lat_grip"]) < 1e-12, f"{kind}: 侧向抓地 {lat} = geometry.py")
            check(beltpx == k["belt"] and abs(roadr * 16 - G.road_r(kind)) < 1e-9, f"{kind}: 履带板厚 / 负重轮半径 = geometry.py")
            check(plate == k["plate"] and abs(shs - (k["plate"] - 1 + 8) / 8) < 1e-12, f"{kind}: 安装板外侧面 / 半截轴缩放 = geometry.py")
            check(topy == k["top_y"] and irho == k["idler_rho"] and teeth == k["teeth"] and pool == G.link_pool(kind)
                  and abs(smax - G.susp_max(kind)) < 1e-12, f"{kind}: 上段高 / 诱导轮 / 齿数 / 履带板池 / 减震上限 = geometry.py")
            check(flags == ["false", "true", "false", "false", "false", "false", "true"],
                  f"{kind}: 不转向 / 可刹 / 不收 / 不按前轴转向 / 不是起落架 / 不是轮胎 / 是履带")
        elif f[0] == "R":
            kind = by_id[f[1]]
            ry, rz = G.link_rest(kind, int(f[2]))
            rest_bad += abs(float(f[3]) - ry) > 1e-12 or abs(float(f[4]) - rz) > 1e-12
        elif f[0] == "P":
            kind = by_id[f[1]]
            c, d, r, e = float(f[2]), float(f[3]), f[4] == "1", int(f[5])
            front, back = bool(e & 1), bool(e & 2)
            p = G.pose(kind, c, d, right=r, front=front, back=back)
            jt = int(f[6])
            jv = list(map(float, f[7:12]))
            pv = [p["road"][0], p["road"][2], p["idler"][2], p["sprocket"][0], p["sprocket"][2]]
            worst = max(worst, max(abs(x - y) for x, y in zip(jv, pv)))
            nl = int(f[12])
            py_links = [p[f"link{i}"] for i in range(G.link_pool(kind)) if p[f"link{i}"][3]]
            if jt != p["type"] or nl != len(py_links):
                count_bad += 1
            else:
                vals = list(map(float, f[13:]))
                for i in range(nl):
                    y, z, a, _ = py_links[i]
                    worst = max(worst, abs(vals[3 * i] - y), abs(vals[3 * i + 1] - z), abs(vals[3 * i + 2] - a))
            n += 1
    check(rest_bad == 0, "TrackPose 履带板静止位 = geometry.link_rest")
    check(n == 2 * 8 * 9 * 2 * 4 and worst < 1e-9 and count_bad == 0,
          f"TrackPose.of 与 geometry.pose 逐值一致（{n} 组：格种类 / 轮子 / 每块履带板，最大差 {worst:.1e}，块数不符 {count_bad}）")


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
        bot = G.world_point(mdl, "link0", (cx, G.y_b0(kind) - b / 2, G.link_rest(kind, 0)[1]), p0)
        check(abs(bot[1] - (G.HUB_Y - R)) < 1e-9, f"{kind}: 静载下段履带外表面 = 物理接地点（轮心下 {R:g} px）")
        # 诱导轮 / 主动轮抬离地面（艾布拉姆斯式），上段外表面 + 连接器不碰挡泥板
        gi = G.idler_y(kind) - k["idler_rho"] - b / 2 - (G.HUB_Y - R)
        gs = G.sprocket_y(kind) - G.sprocket_rho(kind) - b / 2 - (G.HUB_Y - R)
        check(gi >= 1.0 and gs >= 1.0, f"{kind}: 诱导轮抬高 {gi:.2f} px、主动轮抬高 {gs:.2f} px（离地）")
        check(k["top_y"] + b / 2 + 0.25 < G.FENDER_Y, f"{kind}: 上段履带（含连接器）在挡泥板下")
        check(abs(cx / 16 - G.anchor_side(kind)) < 1e-12 and k["x1"] + G.CONN[2] < G.SKIRT[0] and k["x0"] - G.CONN[2] > k["plate"],
              f"{kind}: 履带中线 = anchorSide；连接器不碰侧裙 / 安装板")
        # 多边形：负重轮外接圆 = 负重轮半径（不压进履带板）
        road = [c for c in mdl.cubes if c["part"] == "road"]
        rr = G.road_r(kind)
        check(len(road) == 8 and all(abs(max(c["size"][1], c["size"][2]) / 2 / math.cos(math.pi / 8) - rr) < 1e-9 for c in road),
              f"{kind}: 双负重轮各 8 边形（共 8 块，R2 粗块风格），外接圆 = 负重轮半径 {rr:g} px")
        check(all(c["rot"][0] in (0.0, 22.5, -22.5, 45.0, -45.0) for c in mdl.cubes if c["item"]) and not any(c["rot"][1] or c["rot"][2] for c in mdl.cubes),
              f"{kind}: 只绕 X 转；物品模型用到的块只用 0 / ±22.5 / ±45°")
        bones = {bb["name"] for bb in mdl.bones}
        want = {"root", "road", "idler", "sprocket"} | {f"link{i}" for i in range(G.link_pool(kind))}
        check(want <= bones, f"{kind}: 骨骼齐全（履带板池 {G.link_pool(kind)}）")
        # 滚转一致：负重轮 / 诱导轮内圈 / 主动轮节圆线速度 = 履带速度（行驶 1 m）
        p1 = G.pose(kind, sc, 1.0)
        check(abs(abs(p1["road"][2]) * rr / 16 - 1) < 1e-12 and abs(abs(p1["idler"][2]) * (k["idler_rho"] - b / 2) / 16 - 1) < 1e-12
              and abs(abs(p1["sprocket"][2]) * G.sprocket_rho(kind) / 16 - 1) < 1e-12, f"{kind}: 负重轮 / 诱导轮 / 主动轮外缘线速度 = 履带速度")
        # 履带板池够用：四种格 × 压缩 41 档 × 相位 64 档
        most = 0
        for front, back in ((True, True), (False, True), (True, False), (False, False)):
            for ci in range(41):
                u = G.susp_px(kind, 0.75 * k["travel"] * ci / 40)
                for di in range(64):
                    most = max(most, len(G.links(kind, G.cell_type(front, back), u, di / 16 / 16)))
        check(most <= G.link_pool(kind), f"{kind}: 每格最多 {most} 块履带板 ≤ 骨骼池 {G.link_pool(kind)}")


def resources(G):
    rend = (SRC / "client/TrackRenderer.java").read_text(encoding="utf-8")
    geo_model = (SRC / "client/TrackGeoModel.java").read_text(encoding="utf-8")
    for kind, k in G.KINDS.items():
        name = k["block"]
        geo = json.loads((RES / f"assets/radaraddon/geo/{name}.geo.json").read_text(encoding="utf-8"))
        names = {b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
        used = (set(re.findall(r'bone\(model, "([a-z_]+)"', rend)) - {"link"}) | {f"link{i}" for i in range(G.link_pool(kind))}
        check(used and used <= names and '"link" + i' in rend, f"{name}: 渲染器用到的骨骼 {sorted(used)[:4]}… 都在 geo 里")
        check(f'"geo/{name}.geo.json"' in geo_model, f"{name}: TrackGeoModel 引用这份 geo")
        bs = json.loads((RES / f"assets/radaraddon/blockstates/{name}.json").read_text(encoding="utf-8"))["variants"]
        rot = {"north": 0, "east": 90, "south": 180, "west": 270}
        want_v = {(True, True): "mid", (False, True): "front", (True, False): "rear", (False, False): "single"}
        ok = len(bs) == 32
        for f, base in rot.items():
            for side in ("left", "right"):
                for fr in (False, True):
                    for bk in (False, True):
                        v = bs.get(f"back={str(bk).lower()},facing={f},front={str(fr).lower()},side={side}")
                        want = (base + (180 if side == "left" else 0)) % 360
                        model = f"radaraddon:block/{name}_{want_v[(fr, bk)]}" + ("_m" if side == "left" else "")
                        ok = ok and v is not None and v.get("y", 0) == want and v["model"] == model
        check(ok, f"{name}: 方块状态 32 个变体（车头格 / 车尾格 / 中间 / 单独 × 左右，左侧 = 绕 Y 转 180° + z 镜像模型）")
        loot = json.loads((RES / f"data/radaraddon/loot_tables/blocks/{name}.json").read_text(encoding="utf-8"))
        check(loot["pools"][0]["entries"][0]["name"] == f"radaraddon:{name}", f"{name}: 掉落自己")
        item = json.loads((RES / f"assets/radaraddon/models/item/{name}.json").read_text(encoding="utf-8"))
        check(all(-16 <= v <= 32 for e in item["elements"] for v in e["from"] + e["to"]), f"{name}: 物品模型坐标在 −16..32")
        for v in G.BLOCK_VARIANTS:
            for m in ("", "_m"):
                block = json.loads((RES / f"assets/radaraddon/models/block/{name}_{v}{m}.json").read_text(encoding="utf-8"))
                check(block["textures"]["track"] == "radaraddon:block/track" and all(e["from"][0] >= -0.06 and e["to"][0] <= 16.06
                      for e in block["elements"]), f"{name}_{v}{m}: 静态模型贴本 mod 贴图、x 不出方块")
                west = [e for e in block["elements"] if "west" in e["faces"] and e["from"][0] < 0.1]
                check(len(west) == 1 and abs(west[0]["to"][0] - (k["plate"] + 8)) < 0.06, f"{name}_{v}{m}: 安装板内侧面（轴孔）+ 外侧面在 x {k['plate'] + 8:g}")
                skirt = [e for e in block["elements"] if e["from"][0] > 13.9]
                check(skirt, f"{name}_{v}{m}: 有外侧侧裙")
    check('"textures/block/track.png"' in geo_model and '"animations/track.animation.json"' in geo_model,
          "TrackGeoModel：共用贴图 / 动画资源名对得上")
    check('"track_h".equals(be.kind().id)' in geo_model, "TrackGeoModel 按 kind id 选重型 geo")
    png = RES / "assets/radaraddon/textures/block/track.png"
    from PIL import Image
    im = Image.open(png).convert("RGBA")
    check(im.size == (G.TEX, G.TEX) and im.getchannel("A").getextrema()[0] == 255, f"贴图 {G.TEX}×{G.TEX}（每模型像素 1 个贴图像素）、全不透明")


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
