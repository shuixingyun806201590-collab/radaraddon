"""CT-1 汽车轮胎：美术资源 / 姿态公式 / 接线一致性检查（不需要 Minecraft）。

- art/car_tire/build.py --check：资源确定性生成、与仓库（含 src/main/resources）逐字节一致、几何 / UV / 贴图校验无误；
- art/car_tire/animcheck.py：压缩全程 × 满舵 × 滚转无穿模、关节不脱开、三种姿态无贴图闪烁；
- 物理尺寸（WheelKind.TIRE_*、CarTireMount）与美术几何（geometry.py）一致；CarTirePose.java 与 geometry.pose 逐值一致；
- 正向运动学：静载轮心正在驱动单元中心、轮心横向 = anchorSide、轮底 = 物理接地点；转向绕轮心（轮心不动）；
- 方块状态 8 个变体（车头 × 左右）转角正确；渲染器用到的骨骼名都存在；GeckoLib 模型资源名对得上；
- 新增 Java 文件无嵌套 / 匿名类、无枚举 switch（顶层类约束）。

Run: python tools/ai/test_car_tire_assets.py [--jdk <JDK directory>]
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
ART = ROOT / "art/car_tire"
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
public class TirePoseParity {
  public static void main(String[] a) {
    WheelKind[] ks = {WheelKind.TIRE_SMALL, WheelKind.TIRE_MEDIUM, WheelKind.TIRE_LARGE};
    for (WheelKind k : ks) {
      System.out.println("K " + k.id + " " + k.radius + " " + k.travel + " " + k.sag + " " + Math.toDegrees(k.steerMaxRad) + " " + k.anchorY + " "
        + k.anchorSide + " " + k.speedPerRpm + " " + k.steerable + " " + k.brakeable + " " + k.retractable + " " + k.frontSteer() + " " + k.isGear());
      for (double c : new double[]{0, 0.1, 0.2, 0.3, 0.45, 0.7})
        for (double s : new double[]{-0.6, 0, 0.35})
          for (int r = 0; r < 2; r++) {
            CarTirePose p = CarTirePose.of(k, c, s, 1.7, r == 1);
            System.out.println("P " + k.id + " " + c + " " + s + " " + r + " " + p.carrierPosY + " " + p.springUpScaleY + " " + p.springLowScaleY
              + " " + p.steerRotY + " " + p.wheelRotX);
          }
    }
    System.out.println("S " + CarTirePose.SLOT_BOTTOM + " " + CarTirePose.SLOT_TOP + " " + CarTirePose.CARRIER_H + " " + CarTirePose.SLOT_PX + " " + CarTirePose.HUB_Y);
  }
}
"""
PURE = ["WheelVec", "WheelFrame", "WheelTuning", "WheelKind", "CarTireMount", "CarTirePose"]


def java_parity(G, jdk):
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        check(False, "javac available for CarTirePose parity")
        return
    java = str(Path(javac).with_name("java" + suffix))
    with tempfile.TemporaryDirectory(prefix="radar-tire-pose-") as folder:
        h = Path(folder) / "TirePoseParity.java"
        h.write_text(POSE_HARNESS, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *[str(WHEEL / f"{n}.java") for n in PURE], str(h)], check=True)
        out = subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.vehicle.wheel.TirePoseParity"],
                             check=True, capture_output=True, text=True).stdout
    by_id = {v["id"]: k for k, v in G.KINDS.items()}
    worst, n = 0.0, 0
    for line in out.splitlines():
        f = line.split()
        if f[0] == "K":
            kind = by_id[f[1]]
            k = G.KINDS[kind]
            r, tr, sag, st, ay, side, spr = map(float, f[2:9])
            flags = f[9:]
            check(abs(r - k["radius"]) < 1e-12 and abs(tr - k["travel"]) < 1e-12 and abs(sag - k["sag"]) < 1e-12,
                  f"{kind}: WheelKind 半径 / 行程 / 下沉比例 = geometry.py")
            check(abs(st - k["steer_deg"]) < 1e-9, f"{kind}: 满舵 {st:.1f}° = geometry.py")
            check(abs(ay - G.anchor_y(kind)) < 1e-12, f"{kind}: anchorY = 0.5 + 行程 × (1 − 下沉)（静载轮心在方块中心）")
            check(abs(side - G.anchor_side(kind)) < 1e-12, f"{kind}: anchorSide {side:.4f} = 轮心外移 x_c/16")
            check(abs(spr - 2 * math.pi * r / 60) < 1e-15, f"{kind}: 直驱 speedPerRpm = 2πr/60")
            check(flags == ["true", "true", "false", "true", "false"], f"{kind}: 可转向 / 可刹 / 不收 / 按前 40% 轴距转向 / 不是起落架")
        elif f[0] == "P":
            kind = by_id[f[1]]
            c, s, r = float(f[2]), float(f[3]), f[4] == "1"
            p = G.pose(kind, c, s, 1.7, right=r)
            jv = list(map(float, f[5:10]))
            pv = [p["carrier"], p["spring_u"], p["spring_l"], p["steer"], p["wheel"]]
            worst = max(worst, max(abs(x - y) for x, y in zip(jv, pv)))
            n += 1
        elif f[0] == "S":
            vals = list(map(float, f[1:]))
            check(vals == [G.SLOT_BOTTOM, G.SLOT_TOP, G.CARRIER_H, G.SLOT_PX, G.HUB_Y], "CarTirePose 滑槽常量 = geometry.py")
    check(n == 108 and worst < 1e-12, f"CarTirePose.of 与 geometry.pose 逐值一致（{n} 组，最大差 {worst:.1e}）")


def kinematics(G):
    for kind, k in G.KINDS.items():
        mdl = G.build(kind)
        sc = G.static_comp(kind)
        cx = G.x_c(kind)
        p0 = G.pose(kind, sc, 0.0, 0.0)
        hub = G.world_point(mdl, "wheel", (cx, G.HUB_Y, 0.0), p0)
        check(max(abs(hub[0] - cx), abs(hub[1] - 8.0), abs(hub[2])) < 1e-9, f"{kind}: 静载轮心在 (x_c, 8, 0)（传动杆高度）")
        # 物理：轮心 = 挂点 − (行程 − 压缩)；挂点 y = anchorY × 16，横向 = anchorSide × 16
        phys_hub_y = G.anchor_y(kind) * 16 - (k["travel"] - sc) * 16
        check(abs(phys_hub_y - hub[1]) < 1e-9, f"{kind}: 画面轮心 = 物理轮心（静载）")
        for comp in (0.0, sc * 0.5, sc + 0.1, sc + G.SLOT_PX / 16):
            p = G.pose(kind, comp, 0.0, 0.0)
            h = G.world_point(mdl, "wheel", (cx, G.HUB_Y, 0.0), p)
            want = G.anchor_y(kind) * 16 - (k["travel"] - comp) * 16
            check(abs(h[1] - want) < 1e-9, f"{kind}: 压缩 {comp:.3f} m 时画面轮心 = 物理轮心")
        # TU-1 下移 D px：托架 + 弹簧 + 轮子整体平移，画面轮心 = 物理轮心 − D（物理 extension = D / 16）；弹簧长短不变
        for drop in (1.0, 16.0, 50.0):
            pd = G.pose(kind, sc, 0.0, 0.0, drop=drop)
            hd = G.world_point(mdl, "wheel", (cx, G.HUB_Y, 0.0), pd)
            su = G.world_point(mdl, "spring_u", (6.0, G.SLOT_TOP, 0.0), pd)
            want = G.anchor_y(kind) * 16 - (k["travel"] - sc) * 16 - drop
            check(abs(hd[1] - want) < 1e-9 and abs(su[1] - (G.SLOT_TOP - drop)) < 1e-9,
                  f"{kind}: 下移 {drop:g} px 时画面轮心 = 物理轮心 − 下移，弹簧铰点跟着平移")
        # 转向绕轮心：满舵时轮心不动、胎面最低点仍在轮心正下方 r
        st = math.radians(k["steer_deg"])
        h = G.world_point(mdl, "wheel", (cx, G.HUB_Y, 0.0), G.pose(kind, sc, st, 0.9))
        b = G.world_point(mdl, "wheel", (cx, G.HUB_Y - G.r_px(kind), 0.0), G.pose(kind, sc, st, 0.0))
        check(math.dist(h, (cx, 8.0, 0.0)) < 1e-9 and math.dist(b, (cx, 8.0 - G.r_px(kind), 0.0)) < 1e-9,
              f"{kind}: 转向 / 滚转绕轮心（主销在轮心）：轮心不动、满舵时接地点仍在轮心正下方")
        # 多边形轮：每块都是过轮心、长 2r 的长方块 → 内切圆 = 物理半径（平边朝下时轮底正在接地点）；边数 = 2 × 块数
        tire = [c for c in mdl.cubes if c["part"] == "tire"]
        R = G.r_px(kind)
        ok = all(abs(max(c["size"][1], c["size"][2]) - 2 * R) < 1e-9 and abs((c["min"][1] + c["size"][1] / 2) - G.HUB_Y) < 1e-9
                 and abs(c["min"][2] + c["size"][2] / 2) < 1e-9 for c in tire)
        check(ok and len(tire) * 2 == k["sides"], f"{kind}: {k['sides']} 边形胎体，内切圆 = 物理半径 {R:g} px")
        check(all(c["rot"][0] in (0.0, 22.5, -22.5, 45.0, -45.0) and not c["rot"][1] and not c["rot"][2] for c in mdl.cubes),
              f"{kind}: 方块只绕 X 转 0 / ±22.5 / ±45°（物品模型合法）")
        bones = {b["name"] for b in mdl.bones}
        check({"root", "carrier", "steer", "wheel", "spring_u", "spring_l"} <= bones, f"{kind}: 骨骼齐全")
        # WD-1 B2 爆胎模型：胶皮 flat_tire 最低点 = 轮心下 FLAT_RADIUS · r（= 物理接地），最高点 = 轮心上 r（上半圈同正常轮胎）；
        # 钢圈 flat_rim 外接圆在接地线以上（转到哪个角度都不碰地）
        def ys(part):
            out = []
            for c in mdl.cubes:
                if c["part"] != part:
                    continue
                rx = G._rx(math.radians(c["rot"][0]))
                for i in range(8):
                    v = [c["min"][a] + (c["size"][a] if (i >> a) & 1 else 0.0) for a in range(3)]
                    d = G.mv(rx, [v[a] - c["pivot"][a] for a in range(3)])
                    out.append(c["pivot"][1] + d[1])
            return out
        ft, fr = ys("flat_tire"), ys("flat_rim")
        rim_out = G.RIM_FRAC * R / math.cos(math.pi / k["sides"])
        check(ft and abs(min(ft) - (G.HUB_Y - G.FLAT_RADIUS * R)) < 1e-9 and abs(max(ft) - (G.HUB_Y + R)) < 1e-9
              and fr and rim_out < G.FLAT_RADIUS * R and {"flat_rim", "flat_tire"} <= bones,
              f"{kind}: 爆胎胶皮最低点在轮心下 {G.FLAT_RADIUS:g}·r、最高点在轮心上 r；钢圈外接圆 {rim_out:.2f} px < 接地 {G.FLAT_RADIUS * R:.2f} px")


def drop_render_same(G):
    rend = (SRC / "client/CarTireRenderer.java").read_text(encoding="utf-8")
    check('posY(model, "carrier", p.carrierPosY - p.dropPx);' in rend and 'posY(model, "spring_u", -p.dropPx);' in rend
          and 'posY(model, "spring_l", -p.dropPx);' in rend and "drop_arm" not in rend,
          "渲染器下移 = geometry.bone_rot：托架 posY − 下移、上下弹簧 posY = −下移；没有竖臂（用户 10-31）")


def flat_radius_same(G):
    tun = (SRC / "vehicle/wheel/WheelTuning.java").read_text(encoding="utf-8")
    m = re.search(r"public static final double FLAT_RADIUS = ([0-9.]+)", tun)
    check(m is not None and float(m.group(1)) == G.FLAT_RADIUS, "art/car_tire/geometry.py FLAT_RADIUS = WheelTuning.FLAT_RADIUS（画面接地 = 物理接地）")


def resources(G):
    rend = (SRC / "client/CarTireRenderer.java").read_text(encoding="utf-8")
    geo_model = (SRC / "client/CarTireGeoModel.java").read_text(encoding="utf-8")
    for kind, k in G.KINDS.items():
        name = k["block"]
        geo = json.loads((RES / f"assets/radaraddon/geo/{name}.geo.json").read_text(encoding="utf-8"))
        names = {b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
        used = set(re.findall(r'(?:posY|rotX|rotY|scaleY)\(model, "([a-z_]+)"', rend))
        check(used and used <= names, f"{name}: 渲染器用到的骨骼 {sorted(used)} 都在 geo 里")
        check(f'"geo/{name}.geo.json"' in geo_model and f'case "{k["id"]}"' in geo_model or (kind == "medium" and f'"geo/{name}.geo.json"' in geo_model),
              f"{name}: CarTireGeoModel 按 kind id 选到这份 geo")
        bs = json.loads((RES / f"assets/radaraddon/blockstates/{name}.json").read_text(encoding="utf-8"))["variants"]
        rot = {"north": 0, "east": 90, "south": 180, "west": 270}
        ok = len(bs) == 8
        for f, base in rot.items():
            for side in ("left", "right"):
                v = bs.get(f"facing={f},side={side}")
                want = (base + (180 if side == "left" else 0)) % 360
                ok = ok and v is not None and v.get("y", 0) == want and v["model"] == "radaraddon:block/car_tire_unit"
        check(ok, f"{name}: 方块状态 8 个变体（左侧 = 右侧绕 Y 转 180°）")
        loot = json.loads((ROOT / f"src/main/resources/data/radaraddon/loot_tables/blocks/{name}.json").read_text(encoding="utf-8"))
        check(loot["pools"][0]["entries"][0]["name"] == f"radaraddon:{name}", f"{name}: 掉落自己")
        item = json.loads((RES / f"assets/radaraddon/models/item/{name}.json").read_text(encoding="utf-8"))
        check(all(-16 <= v <= 32 for e in item["elements"] for v in e["from"] + e["to"]), f"{name}: 物品模型坐标在 −16..32")
    block = json.loads((RES / "assets/radaraddon/models/block/car_tire_unit.json").read_text(encoding="utf-8"))
    check(block["textures"]["casing"] == "create:block/andesite_casing" and block["textures"]["opening"] == "create:block/gearbox",
          "机壳用 Create 安山机壳 / 齿轮箱轴孔贴图")
    west = [e for e in block["elements"] if "west" in e["faces"] and e["faces"]["west"]["texture"] == "#opening"]
    zs = sorted((e["from"][2], e["to"][2]) for e in west)
    check(zs and abs(zs[0][0] - 0.95) < 1e-9 and abs(zs[-1][1] - 15.05) < 1e-9 and all(abs(zs[i][1] - zs[i + 1][0]) < 1e-9 for i in range(len(zs) - 1)),
          "内侧面轴孔贴图连成一整面（内缩 0.95 px，同 Create 齿轮箱）")
    # 外侧缺口：满舵扫过的前后两角
    out_els = [e for e in block["elements"] if e["to"][0] > 13.0 + 1e-9]
    check(all(abs(e["from"][2] - 8) <= G.NOTCH_Z + 1e-9 and abs(e["to"][2] - 8) <= G.NOTCH_Z + 1e-9 for e in out_els),
          f"机壳 x > {G.NOTCH_X + 8:.0f}（方块坐标）的部分只在中间 ±{G.NOTCH_Z} px（轮拱缺口）")


def wiring():
    for name in ("CarTireBlock", "CarTireBlockEntity", "CarTireMount", "CarTirePose", "TireSide"):
        t = (WHEEL / f"{name}.java").read_text(encoding="utf-8")
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", t, flags=re.S)
        top = body.count("class ") + body.count("enum ") + body.count("interface ") + body.count("record ")
        check(top == 1 and "new " + "Object() {" not in body, f"{name}: 只有一个顶层类型、无匿名类")
        check(not re.search(r"switch\s*\(\s*\w*(kind|side|TireSide|WheelKind)", body, re.I), f"{name}: 无枚举 switch")
    for name in ("CarTireRenderer", "CarTireGeoModel"):
        t = (SRC / f"client/{name}.java").read_text(encoding="utf-8")
        body = re.sub(r"//.*|/\*.*?\*/|\"(?:\\.|[^\"])*\"", "", t, flags=re.S)
        check(body.count("class ") == 1, f"{name}: 只有一个顶层类")


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    args = ap.parse_args()
    G = load("ct_geometry", ART / "geometry.py")
    r = subprocess.run([sys.executable, str(ART / "build.py"), "--check"], capture_output=True, text=True)
    check(r.returncode == 0, "art/car_tire/build.py --check（确定性、与仓库一致、几何 / UV / 贴图校验）" + ("" if r.returncode == 0 else "\n" + r.stdout[-2000:]))
    AC = load("ct_animcheck", ART / "animcheck.py")
    probs = AC.run(False)
    check(not probs, f"animcheck：穿模 / 脱开 / 闪烁 {len(probs)} 条")
    java_parity(G, args.jdk or os.environ.get("JAVA_HOME"))
    kinematics(G)
    flat_radius_same(G)
    drop_render_same(G)
    resources(G)
    wiring()
    fails = [l for ok, l in results if not ok]
    for ok, l in results:
        if not ok:
            print("FAIL", l)
    print(f"car tire assets: {len(results) - len(fails)}/{len(results)} checks passed")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
