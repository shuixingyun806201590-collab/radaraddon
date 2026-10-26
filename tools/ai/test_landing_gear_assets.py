"""VW-1 起落架：美术资源 / 动画公式 / 接线一致性检查（不需要 Minecraft）。

- art/landing_gear/build.py --check：资源确定性生成、与仓库（含 src/main/resources）逐字节一致、几何/UV/贴图校验无误；
- 物理尺寸（WheelKind.java）与美术几何（geometry.py）一致；姿态常量（LandingGearPose.java）与 Python/网页版一致；
- 正向运动学：放下且压缩 x 时轮心正好在挂点下方 (travel − x)，轮底 = 物理接地点；收起时机轮整个藏进机身格（y ≥ 0）；
  扭力臂两节在任意压缩下接得上；作动筒杆端始终落在支柱接耳上；
- 渲染器用到的骨骼名都存在；注册 ID、方块实体、渲染器注册、语言键、掉落表、方块状态、物品模型齐全；
- 新增 Java 文件无嵌套/匿名类（顶层类约束）。

Run: python tools/ai/test_landing_gear_assets.py
"""
import importlib.util
import json
import math
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
ART = ROOT / "art/landing_gear"

results = []


def check(ok, label):
    results.append((bool(ok), label))


def load_geometry():
    sys.path.insert(0, str(ART))
    spec = importlib.util.spec_from_file_location("lg_geometry", ART / "geometry.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def main():
    G = load_geometry()
    # 1 生成确定、无校验错误
    r = subprocess.run([sys.executable, str(ART / "build.py"), "--check"], capture_output=True, text=True)
    check(r.returncode == 0, "build.py --check: assets reproducible and valid " + (r.stdout.strip().splitlines() or [""])[-1])
    val = json.loads((ART / "validation.json").read_text(encoding="utf-8"))
    check(not val["errors"] and val["texture"]["opaque"], "validation.json: no errors, texture opaque")

    # 2 物理尺寸一致
    kind_src = (SRC / "vehicle/wheel/WheelKind.java").read_text(encoding="utf-8")
    ids = {"nose": "NOSE_GEAR", "main": "MAIN_GEAR", "tail": "TAIL_WHEEL"}
    for k, enum in ids.items():
        m = re.search(enum + r'\("' + k + r'",\s*([\d.]+),\s*([\d.]+),\s*([\d.]+),', kind_src)
        ok = m and abs(float(m.group(1)) - G.KINDS[k]["radius"]) < 1e-9 and abs(float(m.group(2)) - G.KINDS[k]["travel"]) < 1e-9 \
            and abs(float(m.group(3)) - G.KINDS[k]["sag"]) < 1e-9
        check(ok, f"WheelKind.{enum} radius/travel/sag == geometry.py")
    pose_src = (SRC / "vehicle/wheel/LandingGearPose.java").read_text(encoding="utf-8")
    for name, val_ in (("ACT_Y", G.ACT_Y), ("ACT_Z", G.ACT_Z), ("ACT_ATTACH", G.ACT_ATTACH), ("DOOR_OPEN_DEG", G.DOOR_OPEN_DEG),
                       ("TRUNNION_Y", G.T_Y), ("LINK_TOP_Y", G.LINK_TOP_Y), ("LINK_ABOVE_HUB", G.LINK_ABOVE_HUB)):
        m = re.search(name + r"\s*=\s*(-?[\d.]+)", pose_src)
        check(m and abs(float(m.group(1)) - val_) < 1e-9, f"LandingGearPose.{name} == geometry.py ({val_})")
    check(f"NOSE_GEAR ? {G.KINDS['nose']['link_len']} : {G.KINDS['main']['link_len']}" in pose_src,
          "link lengths match")
    html = (ART / "preview/index.html").read_text(encoding="utf-8")
    check("function pose(" in html and "C.DOOR_OPEN_DEG" in html and "k.actBase" in html, "preview uses the same pose formula + constants")

    # 3 正向运动学
    for k in G.KINDS:
        mdl = G.build(k)
        kk = G.KINDS[k]
        hy, rpx = G.hub_y(k), G.r_px(k)
        wheel = "wheel" if k == "tail" else "wheel_r"
        cx = 0.0 if k == "tail" else (3.6 if k == "main" else 2.5)
        worst = 0.0
        for frac in (0.0, kk["sag"], 0.5, 0.74):
            x = frac * kk["travel"]
            p = G.pose(k, 1.0, 0.0, x, 0.0, 0.7)
            hub = G.world_point(mdl, wheel, [cx, hy, 0.0], p)
            want = G.T_Y - (kk["travel"] - x) * G.PX
            worst = max(worst, abs(hub[1] - want), abs(hub[2]))
        check(worst < 1e-6, f"{k}: hub sits exactly (travel − x) below the anchor for all compressions (err {worst:.2e} px)")
        if kk["retract"]:
            p = G.pose(k, 0.0, 0.0, 0.0, 0.0, 0.0)
            hub = G.world_point(mdl, wheel, [cx, hy, 0.0], p)
            check(hub[1] - rpx >= 0.0, f"{k}: stowed wheel above block bottom (lowest y {hub[1] - rpx:.2f} px)")
            check(abs(hub[2]) - rpx >= 8.0 - 1e-6 or (hub[2] * kk['fold'] < 0 and abs(hub[2]) > 8.0),
                  f"{k}: stowed wheel folds into the {'front' if kk['fold'] > 0 else 'rear'} neighbour cell (z {hub[2]:.1f})")
            check((hub[2] < 0) == (kk["fold"] > 0), f"{k}: folds {'forward (−Z)' if kk['fold'] > 0 else 'aft (+Z)'}")
        # 扭力臂接得上
        if k != "tail":
            L = kk["link_len"]
            lz = kk["link_side"] * 2.0
            gap = 0.0
            for frac in (0.0, 0.2, kk["sag"], 0.45, 0.55):
                p = G.pose(k, 1.0, 0.0, frac * kk["travel"], 0.3 if k == "nose" else 0.0, 0.0)
                up = "link_upper"
                tip_u = G.world_point(mdl, up, [0.0, G.LINK_TOP_Y - L, lz], p)
                ly = hy + G.LINK_ABOVE_HUB
                tip_l = G.world_point(mdl, "link_lower", [0.0, ly + L, lz], p)
                gap = max(gap, math.dist(tip_u, tip_l))
            check(gap < 1e-6, f"{k}: torque links meet at every compression/steer (gap {gap:.2e} px)")
        # 作动筒端点 = 支柱接耳
        if kk["fold"] != 0:
            l0 = G.actuator_base_length(k)
            az = -kk["fold"] * G.ACT_Z
            err = 0.0
            for g in (0.0, 0.25, 0.5, 0.75, 1.0):
                p = G.pose(k, g, 1.0, 0.0, 0.0, 0.0)
                rod_tip = G.world_point(mdl, "actuator_rod", [0.0, G.ACT_Y - l0, az], p)
                lug = G.world_point(mdl, "leg", [0.0, G.T_Y - G.ACT_ATTACH, 0.0], p)
                err = max(err, math.dist(rod_tip, lug))
            check(err < 1e-6, f"{k}: actuator rod end stays on the leg lug through the fold (err {err:.2e} px)")
        # 舱门向下翻开（不翻进舱里）
        if kk["retract"]:
            p = G.pose(k, 1.0, 1.0, 0.0, 0.0, 0.0)
            ok = True
            for name in ("door_l", "door_r"):
                b = next(b for b in mdl.bones if b["name"] == name)
                free_edge = G.world_point(mdl, name, [0.0, G.INSET + 0.25, b["pivot"][2]], p)
                ok &= free_edge[1] < b["pivot"][1] - 3.0
            check(ok, f"{k}: doors swing down/outward when open")

    # 4 渲染器骨骼名存在
    rnd = (SRC / "client/LandingGearRenderer.java").read_text(encoding="utf-8")
    used = set(re.findall(r'\(model, "([a-z_]+)"', rnd))
    names = set()
    for k in G.KINDS:
        geo = json.loads((RES / f"assets/radaraddon/geo/landing_gear_{k}.geo.json").read_text(encoding="utf-8"))
        names |= {b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
    check(used and used <= names, f"renderer bones exist in geo files: {sorted(used - names) or 'all'}")
    gm = (SRC / "client/LandingGearGeoModel.java").read_text(encoding="utf-8")
    for path in re.findall(r'"radaraddon", "([^"]+)"', gm):
        check((RES / "assets/radaraddon" / path).is_file(), f"GeckoLib resource exists: {path}")

    # 5 注册 / 资源 / 语言
    mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
    for b in ("landing_gear_nose", "landing_gear_main", "landing_gear_tail"):
        check(mod.count(f'"{b}"') == 2, f"{b}: block + item registered")
        check((RES / f"assets/radaraddon/blockstates/{b}.json").is_file(), f"{b}: blockstate")
        check((RES / f"assets/radaraddon/models/item/{b}.json").is_file(), f"{b}: item model")
        check((RES / f"data/radaraddon/loot_tables/blocks/{b}.json").is_file(), f"{b}: loot table")
        for lang in ("en_us", "zh_cn"):
            check(f'"block.radaraddon.{b}"' in (RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"), f"{b}: lang {lang}")
    check(mod.count('"landing_gear"') == 1 and "LandingGearBlockEntity::new" in mod, "landing_gear block entity registered once for all three blocks")
    cs = (SRC / "client/screen/ClientSetup.java").read_text(encoding="utf-8")
    check("LANDING_GEAR_BE.get()" in cs and "LandingGearRenderer::new" in cs, "renderer registered")
    for lang in ("en_us", "zh_cn"):
        data = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
        keys = set(re.findall(r'"(radaraddon\.wheel\.[a-z_.]+)"', (SRC / "vehicle/wheel/WheelBlockEntityBase.java").read_text(encoding="utf-8")))
        check(keys and keys <= set(data), f"wheel UI lang keys present ({lang})")

    # 6 顶层类：新增/改动的 Java 文件无嵌套类、匿名类
    files = ["vehicle/wheel/" + n + ".java" for n in (
        "WheelKind", "WheelCommand", "WheelControls", "WheelControlBus", "GearSequencer", "LandingGearPose", "WheelSpec",
        "WheelStepResult", "WheelVehicleSolver", "WheelBlockEntityBase", "StandardWheelBlockEntity", "LandingGearBlockEntity",
        "StandardWheelBlock", "LandingGearBlock", "WheelBlockUse")] + ["client/LandingGearRenderer.java", "client/LandingGearGeoModel.java",
                                                                       "vs2/VsWheelInducer.java"]
    bad = []
    for f in files:
        text = (SRC / f).read_text(encoding="utf-8")
        code = re.sub(r"/\*.*?\*/|//[^\n]*", "", text, flags=re.S)
        code = re.sub(r'"(?:\\.|[^"\\])*"', '""', code)
        decls = re.findall(r"\b(?:class|interface|enum|record)\s+[A-Z]\w*", code)
        if len(decls) != 1 or re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", code):
            bad.append(f)
        if re.search(r"switch\s*\([^)]*kind\(\)\)", text) or re.search(r"case\s+(NOSE_GEAR|MAIN_GEAR|TAIL_WHEEL|STANDARD)\b", text):
            bad.append(f + " (enum switch → synthetic $1 class)")
    check(not bad, "no nested/anonymous classes in wheel/landing-gear sources " + " ".join(bad))

    fails = [l for ok, l in results if not ok]
    for ok, label in results:
        if not ok or "--verbose" in sys.argv:
            print(("OK   " if ok else "FAIL ") + label)
    if fails:
        print(f"FAILED {len(fails)} / {len(results)}")
        sys.exit(1)
    print(f"landing gear assets: {len(results)} checks passed")


if __name__ == "__main__":
    main()
