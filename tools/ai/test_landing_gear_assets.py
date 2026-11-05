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


POSE_HARNESS = r"""
package com.yourname.radaraddon.vehicle.wheel;
public class PoseParity {
  public static void main(String[] a) {
    WheelKind[] ks = {WheelKind.NOSE_GEAR, WheelKind.MAIN_GEAR, WheelKind.TAIL_WHEEL, WheelKind.FLAT_GEAR, WheelKind.TANDEM_GEAR, WheelKind.POD_GEAR,
      WheelKind.NOSE_BIG, WheelKind.MAIN_BIG, WheelKind.TAIL_BIG};
    double[] gs = {0, 0.1, 0.35, 0.5, 0.93, 1};
    double[] cs = {0, 0.2, 0.45, 0.9};
    double[] ss = {-0.8, 0, 0.5};
    double[] es = {0, 1.5, 3};
    for (WheelKind k : ks) for (double g : gs) for (double c : cs) for (double s : ss) for (double e : es) {
      LandingGearPose p = LandingGearPose.of(k, g, 0.7, c, s, 1.3, e);
      System.out.println(k.id + " " + g + " " + c + " " + s + " " + e + " " + p.extScaleY + " " + p.lowerPosY + " " + p.bogieRotX + " " + p.legRotX + " " + p.twistRotY + " " + p.pistonPosY + " " + p.steerRotY + " "
        + p.wheelRotX + " " + p.doorAngle + " " + p.linkUpperRotX + " " + p.linkLowerRotX + " " + p.actuatorRotX + " " + p.actuatorRodPosY
        + " " + p.armRotX + " " + p.yokeRotX + " " + p.shockRotX + " " + p.shockRodPosY);
    }
    for (WheelKind k : new WheelKind[]{WheelKind.NOSE_GEAR, WheelKind.NOSE_BIG}) for (double pd : new double[]{-0.1, 0, 0.07}) {
      System.out.println("LB " + k.id + " " + pd + " " + LandingGearPose.launchBarSeated(k, pd) + " " + LandingGearPose.launchBarTipAhead(k, pd)
        + " " + LandingGearPose.launchBarDrop(k) + " " + LandingGearPose.launchBarRotX(k, 0.6, pd));
    }
  }
}
"""


def java_pose_parity(G):
    import shutil
    import tempfile
    javac = shutil.which("javac")
    if not javac:
        return False
    wheel = SRC / "vehicle/wheel"
    names = ["WheelKind", "WheelTuning", "LandingGearPose", "WheelVec", "WheelFrame", "WheelLoadSplit", "WheelContact",
             "WheelHeightProbe", "WheelGround", "WheelCommand", "WheelSpec", "WheelTune", "WheelBodyState", "WheelStepResult"]
    with tempfile.TemporaryDirectory(prefix="lg-pose-") as d:
        h = Path(d) / "PoseParity.java"
        h.write_text(POSE_HARNESS, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", d, *[str(wheel / f"{n}.java") for n in names], str(h)],
                       check=True, capture_output=True)
        out = subprocess.run([str(Path(javac).with_name("java")), "-cp", d, "com.yourname.radaraddon.vehicle.wheel.PoseParity"],
                             check=True, capture_output=True, text=True).stdout
    keys = ["leg", "twist", "piston", "steer", "wheel", "door", "link_upper", "link_lower", "actuator", "actuator_rod",
            "arm", "yoke", "shock", "shock_rod"]
    worst = 0.0
    rows = lb = 0
    for line in out.split("\n"):
        f = line.split()
        if len(f) == 7 and f[0] == "LB":  # 弹射杆：两种前起落架的落座角 / 挂头前伸 / 铰点下移 / 放下转角
            kind, pd = f[1], float(f[2])
            want = (G.lb_seated(pd, kind), G.lb_tip_ahead_px(pd, kind) / 16.0, G.lb_drop(kind), -G.lb_seated(pd, kind) * G.ease(0.6))
            worst = max(worst, *(abs(a - float(b)) for a, b in zip(want, f[3:])))
            lb += 1
            continue
        if len(f) != 22:
            continue
        kind, g, c, st, e = f[0], float(f[1]), float(f[2]), float(f[3]), float(f[4])
        p = G.pose(kind, g, 0.7, c, st, 1.3, e)
        worst = max(worst, abs(G.bone_scale_y("ext", p) - float(f[5])), abs(p["lower"] - float(f[6])), abs(p["bogie"] - float(f[7])))
        for key, v in zip(keys, map(float, f[8:])):
            worst = max(worst, abs(p[key] - v))
        rows += 1
    return rows == len(G.KINDS) * 6 * 4 * 3 * 3 and lb == 6 and worst < 1e-9


def main():
    G = load_geometry()
    # 1 生成确定、无校验错误
    r = subprocess.run([sys.executable, str(ART / "build.py"), "--check"], capture_output=True, text=True)
    check(r.returncode == 0, "build.py --check: assets reproducible and valid " + (r.stdout.strip().splitlines() or [""])[-1])
    val = json.loads((ART / "validation.json").read_text(encoding="utf-8"))
    check(not val["errors"] and val["texture"]["opaque"], "validation.json: no errors, texture opaque")

    # 2 物理尺寸一致
    kind_src = (SRC / "vehicle/wheel/WheelKind.java").read_text(encoding="utf-8")
    ids = {"nose": "NOSE_GEAR", "main": "MAIN_GEAR", "tail": "TAIL_WHEEL", "flat": "FLAT_GEAR", "tandem": "TANDEM_GEAR", "pod": "POD_GEAR",
           "nose_big": "NOSE_BIG", "main_big": "MAIN_BIG", "tail_big": "TAIL_BIG"}
    for k, enum in ids.items():
        m = re.search(enum + r'\("' + k + r'",\s*([\d.]+),\s*([\d.]+),\s*([\d.]+),', kind_src)
        ok = m and abs(float(m.group(1)) - G.KINDS[k]["radius"]) < 1e-9 and abs(float(m.group(2)) - G.KINDS[k]["travel"]) < 1e-9 \
            and abs(float(m.group(3)) - G.KINDS[k]["sag"]) < 1e-9
        check(ok, f"WheelKind.{enum} radius/travel/sag == geometry.py")
    pose_src = (SRC / "vehicle/wheel/LandingGearPose.java").read_text(encoding="utf-8")
    for name, val_ in (("ACT_Y", G.ACT_Y), ("ACT_Z", G.ACT_Z), ("LEVER", G.LEVER), ("TRUNNION_Y", G.T_Y),
                       ("LINK_ABOVE_RING", G.LINK_ABOVE_RING), ("LINK_ABOVE_HUB", G.LINK_ABOVE_HUB),
                       ("MAX_VIS_COMP", G.MAX_VIS_COMP), ("SHRINK_PX", G.KINDS["main"]["shrink"]),
                       ("FLAT_ACT_Y", G.KINDS["flat"]["act_y"]), ("FLAT_ACT_Z", G.KINDS["flat"]["act_z"]),
                       ("FLAT_LEVER", G.KINDS["flat"]["lever"]), ("FLAT_TWIST_DEG", G.KINDS["flat"]["twist_deg"]),
                       ("TANDEM_SHRINK_PX", G.KINDS["tandem"]["shrink"]), ("POD_LIFT_PX", G.KINDS["pod"]["shrink"]),
                       ("NOSE_BIG_ARM", G.KINDS["nose_big"]["arm"]), ("MAIN_BIG_ARM", G.KINDS["main_big"]["arm"]),
                       ("TAIL_BIG_ARM", G.KINDS["tail_big"]["arm"]), ("NOSE_BIG_SHRINK_PX", G.KINDS["nose_big"]["shrink"]),
                       ("MAIN_BIG_SHRINK_PX", G.KINDS["main_big"]["shrink"]),
                       ("MAIN_BIG_SHOCK_Y", G.KINDS["main_big"]["shock"][0]), ("MAIN_BIG_SHOCK_Z", G.KINDS["main_big"]["shock"][1]),
                       ("MAIN_BIG_SHOCK_ARM", G.KINDS["main_big"]["shock"][2]), ("TAIL_BIG_SHOCK_Y", G.KINDS["tail_big"]["shock"][0]),
                       ("TAIL_BIG_SHOCK_Z", G.KINDS["tail_big"]["shock"][1]), ("TAIL_BIG_SHOCK_ARM", G.KINDS["tail_big"]["shock"][2]),
                       ("BIG_LEVER", G.KINDS["main_big"]["lever"]), ("BIG_ACT_Y", G.KINDS["main_big"]["act_y"]),
                       ("BIG_ACT_Z", G.KINDS["main_big"]["act_z"])):
        m = re.search(r"\b" + name + r"\s*=\s*(-?[\d.]+)", pose_src)
        check(m and abs(float(m.group(1)) - val_) < 1e-9, f"LandingGearPose.{name} == geometry.py ({val_})")
    check(G.KINDS["nose"]["shrink"] == G.KINDS["main"]["shrink"] and G.KINDS["tail"]["shrink"] == 0 == G.KINDS["flat"]["shrink"],
          "shrink: nose = main, tail/flat 0")
    m = re.search(r'FLAT_GEAR\("flat"(?:,[^,()]+){13},\s*([\d.]+)\)[,;]', kind_src)
    check(m and abs(float(m.group(1)) * 16 - G.KINDS["flat"]["t_y"]) < 1e-9, "FLAT_GEAR anchorY × 16 == geometry t_y (half slab)")
    for enum, k in (("NOSE_BIG", "nose_big"), ("MAIN_BIG", "main_big"), ("TAIL_BIG", "tail_big")):
        m = re.search(enum + r'\("' + k + r'"(?:,[^,()]+){13},\s*([\d.]+)\s*/\s*16\.0\)[,;]', kind_src)
        check(m and abs(float(m.group(1)) - G.KINDS[k]["t_y"]) < 1e-9 and G.KINDS[k]["big"],
              f"{enum} anchorY × 16 == geometry t_y ({G.KINDS[k]['t_y']} px, trunnion low so the stowed big wheel fits under the block top)")
    for enum, k in (("TANDEM_GEAR", "tandem"), ("POD_GEAR", "pod")):
        m = re.search(enum + r'\("' + k + r'"((?:,\s*[^,()]+){14})(?:,\s*([\d.]+)\s*/\s*16\.0)?\)[,;]', kind_src)
        args = [a.strip() for a in m.group(1).split(",")[1:]] if m else []
        fwd = float(m.group(2)) if m and m.group(2) else 0.0
        check(m and abs(float(args[-1]) * 16 - G.KINDS[k]["t_y"]) < 1e-9 and abs(fwd + G.KINDS[k]["anchor_z"]) < 1e-9,
              f"{enum} anchorY × 16 == geometry t_y and anchorFwd × 16 == −anchor_z")
    # Java 与 Python 姿态逐值一致（编译纯 Java 的 LandingGearPose + WheelKind 跑一遍网格）
    check(java_pose_parity(G), "LandingGearPose.java == geometry.pose on a 6×6×4×3×3 grid (all bones incl. twist, bogie, lift + strut extension, |Δ| < 1e-9)")
    tun = (SRC / "vehicle/wheel/WheelTuning.java").read_text(encoding="utf-8")
    for name, v in (("STRUT_EXT_SPEED", G.EXT_SPEED), ("STRUT_STOW_SPEED", G.EXT_STOW_SPEED)):
        m = re.search(r"\b" + name + r"\s*=\s*([\d.]+)", tun)
        check(m and abs(float(m.group(1)) - v) < 1e-9, f"WheelTuning.{name} == geometry.py ({v})")
    be = (SRC / "vehicle/wheel/WheelBlockEntityBase.java").read_text(encoding="utf-8")
    check("sequencer.step(TICK, ext.holdDown(down)" in be and "dispExtender.holdDown(wantDown)" in be,
          "server + client sequencer wait for the extension to collapse before folding (StrutExtender.holdDown)")
    html = (ART / "preview/index.html").read_text(encoding="utf-8")
    check("function pose(" in html and "p.lever" in html and "p.twist_deg" in html and "k.actMin" in html and "smoothComp" in html and "B.ext.scale.y" in html and "p.lower" in html,
          "preview uses the same pose formula, sequencer and smoothing")

    # 3 正向运动学
    def arm_dz(k, eff_px):
        """摇臂式：有效压缩 eff_px 时轮轴相对挂点竖线的前后偏差（−La(1 − cos θ)，负 = 向前）；其余 0。"""
        la = G.KINDS[k]["arm"]
        return -la * (1 - math.cos(G.arm_angle(k, eff_px))) if la > 0 else 0.0

    def hub_in_transit(k, g, comp_m, e):
        """物理同式的轮心：挂点 + 绕挂点折叠 a 的（竖直 −(travel + ext − 有效压缩)，摇臂前后偏差）。"""
        kk = G.KINDS[k]
        eff = comp_m * G.PX + G.shrink_px(k, g)
        if not kk["lift"]:  # 活塞 / 摇臂按最大显示压缩封顶；侧边多轮整套上升不封顶（pose 同式）
            eff = min(eff, G.MAX_VIS_COMP * kk["travel"] * G.PX)
        dy, dz = -(kk["travel"] * G.PX + e * G.PX - eff), arm_dz(k, eff)
        a = G.fold_angle(k, g)
        return G.t_y(k) + dy * math.cos(a) - dz * math.sin(a), kk["anchor_z"] + dy * math.sin(a) + dz * math.cos(a)

    for k in G.KINDS:
        mdl = G.build(k)
        kk = G.KINDS[k]
        hy, rpx = G.hub_y(k), G.r_px(k)
        # 轮轴中心：串列 = 转向架铰点（两轮轴同高），侧边多轮 = 横梁中点（三根轮轴同高）；摇臂式 = 静载轮轴（模型静止姿态）
        wheel = "wheel" if k in ("tail", "main_big", "tail_big") else "bogie" if k == "tandem" else "lower" if k == "pod" else "wheel_r"
        wb = next((b for b in mdl.bones if b["name"] == wheel), None)
        cx = wb["pivot"][0] if wheel.startswith("wheel") else 0.0
        za = kk["anchor_z"]  # 铰点 / 物理挂点沿 z 的偏移（串列前移）
        hub_rest = list(wb["pivot"]) if kk["big"] else [cx, hy, za]
        worst = 0.0
        for frac in (0.0, kk["sag"], 0.4, G.MAX_VIS_COMP):
            x = frac * kk["travel"]
            p = G.pose(k, 1.0, 1.0, x, 0.0, 0.7)
            hub = G.world_point(mdl, wheel, hub_rest, p)
            want = G.t_y(k) - (kk["travel"] - x) * G.PX
            worst = max(worst, abs(hub[1] - want), abs(hub[2] - za - arm_dz(k, x * G.PX)))
        check(worst < 1e-6, f"{k}: hub sits exactly (travel − x) below the anchor up to {G.MAX_VIS_COMP:.0%} compression (err {worst:.2e} px)")
        if kk["arm"] > 0:
            # VW-2 摇臂：静载时轮轴正在挂点下方；接地范围（压缩 ≥ 静载一半）前后偏差 ≤ 2 px；全伸长（离地）≤ 3.1 px
            sag_px = kk["sag"] * kk["travel"] * G.PX
            ground = max(abs(arm_dz(k, c)) for c in [sag_px * 0.5 + (G.MAX_VIS_COMP * kk["travel"] * G.PX - sag_px * 0.5) * n / 50 for n in range(51)])
            check(abs(arm_dz(k, sag_px)) < 1e-9 and ground <= 2.0 and abs(arm_dz(k, 0.0)) <= 3.1,
                  f"{k}: trailing arm level at static load, hub fore/aft offset ≤ 2 px on the ground ({ground:.2f}) and {abs(arm_dz(k, 0.0)):.2f} px fully extended")
        if G.ext_ok(k):
            # 支柱加长：轮心 = 挂点 − (ext + travel − x)（WheelVehicleSolver 的 root = anchor + strut·extension），收放途中沿折叠方向
            err = 0.0
            for e in (0.5, 1.0, 2.0, 3.0):
                for x in (0.0, kk["sag"] * kk["travel"]):
                    p = G.pose(k, 1.0, 1.0, x, 0.0, 0.7, e)
                    hub = G.world_point(mdl, wheel, hub_rest, p)
                    err = max(err, abs(hub[1] - (G.t_y(k) - (e + kk["travel"] - x) * G.PX)), abs(hub[2] - za - arm_dz(k, x * G.PX)))
                for g in (0.0, 0.5):
                    p = G.pose(k, g, 1.0, 0.0, 0.0, 0.0, e)
                    hub = G.world_point(mdl, wheel if kk["big"] else "piston", hub_rest if kk["big"] else [0.0, hy, za], p)
                    wy, wz = hub_in_transit(k, g, 0.0, e)
                    err = max(err, abs(hub[1] - wy), abs(hub[2] - wz))
            check(err < 1e-6, f"{k}: extended strut puts the hub (ext + travel − x) below the anchor, also mid-fold (err {err:.2e} px)")
            sys.path.insert(0, str(ART))
            import animcheck as _A
            probs = [q for e in (1.0, 3.0) for q in _A.stow_check(k, e)]
            check(not probs, f"{k}: retracting from 1/3-block extension collapses it first, stowed gear stays in 2 cells " + "; ".join(probs))
        if kk["retract"]:
            # 收放途中：画面轮心 = 物理用的折叠角 + 缩短量（WheelVehicleSolver 同式）
            err = 0.0
            for g in (0.0, 0.2, 0.5, 0.8, 1.0):
                p = G.pose(k, g, 1.0, 0.0, 0.0, 0.0)
                if kk["big"]:  # 摇臂式：轮轴 = 物理折叠角 + 收短量，外加摇臂前后偏差（随折叠转）
                    hub = G.world_point(mdl, wheel, hub_rest, p)
                else:
                    hub = G.world_point(mdl, "lower" if kk["lift"] else "piston", [0.0, hy, za], p)  # 轮轴中心（在支柱轴线上；半砖转 90° 时轮心会离轴）
                want = hub_in_transit(k, g, 0.0, 0.0)
                err = max(err, abs(hub[1] - want[0]), abs(hub[2] - want[1]))
            check(err < 1e-6, f"{k}: in-transit hub = fold angle + shrink used by the physics (err {err:.2e} px)")
            p = G.pose(k, 0.0, 0.0, 0.0, 0.0, 0.0)
            hub = G.world_point(mdl, wheel, hub_rest, p)
            if kk["big"]:
                # VW-2 半埋：收好后机轮顶（任意滚转角，八角轮外接圆 1.083 r）≤ 方块顶；露出机腹 = 设计量；其余件都在两格里
                import animcheck as _A
                semi = rpx * 1.0825 - hub[1]
                check(hub[1] + rpx * 1.0825 <= 16.0 and 0.0 < semi <= rpx, f"{k}: stowed big wheel top {hub[1] + rpx * 1.0825:.2f} ≤ 16 px at any spin, "
                      f"half-exposed below the belly ({semi:.2f} px)")
                probs = _A.stow_check(k, 0.0)
                check(not probs, f"{k}: stowed gear in its cell + the forward cell, only the wheel below the belly " + "; ".join(probs))
            if kk["heavy"]:
                # 重型：收好后整套在自带短舱里（串列另核对转向架水平、向前收）
                sys.path.insert(0, str(ART))
                import animcheck as _A
                probs = _A.stow_check(k, 0.0)
                check(not probs, f"{k}: stowed gear inside its own nacelle z {kk['nacelle']} " + "; ".join(probs))
                if k == "tandem":
                    wz = kk["wheel_z"]
                    a = G.world_point(mdl, "wheel_1", [0.0, hy, za - wz], p)  # 前轮
                    b2 = G.world_point(mdl, "wheel_2", [0.0, hy, za + wz], p)  # 后轮
                    check(abs(a[1] - b2[1]) < 1e-6 and a[2] < b2[2] < 0, f"{k}: stowed bogie level, folded forward (axles y {a[1]:.2f}/{b2[1]:.2f})")
                    lvl = max(abs(G.world_point(mdl, "wheel_1", [0.0, hy, za - wz], G.pose(k, g, 1, 0, 0, 0))[1]
                                  - G.world_point(mdl, "wheel_2", [0.0, hy, za + wz], G.pose(k, g, 1, 0, 0, 0))[1]) for g in (0.2, 0.5, 0.8))
                    check(len([b for b in mdl.bones if b["name"].startswith("wheel_")]) == 2, f"{k}: exactly two wheels (in tandem)")
                    check(lvl < 1e-6, f"{k}: bogie stays level through the fold (Δy {lvl:.1e} px)")
                else:
                    check(abs(hub[2]) < 1e-6 and hub[1] - rpx * 1.083 >= G.INSET + 0.5 - 1e-6,
                          f"{k}: lifts straight up, stowed wheels above the closed doors (lowest y {hub[1] - rpx * 1.083:.2f})")
            if not kk["slab"] and not kk["heavy"] and not kk["big"]:  # 半砖平收：机轮平躺，下面单独核对；大轮半埋上面核对
                check(hub[1] - rpx >= 0.0, f"{k}: stowed wheel above block bottom (lowest y {hub[1] - rpx:.2f} px)")
            if not kk["heavy"]:
                check(abs(hub[2]) + rpx * 1.083 <= 24.0, f"{k}: stowed wheel stays inside the first neighbour cell (|z| + r = {abs(hub[2]) + rpx * 1.083:.1f} ≤ 24)")
                check((hub[2] < 0) == (kk["fold"] > 0), f"{k}: folds {'forward (−Z)' if kk['fold'] > 0 else 'aft (+Z)'}")
            if kk["slab"]:
                # 半砖平收：收起后两轮轴竖直（平躺），整个机轮在半砖厚度里，且在相邻一格
                import animcheck as _A
                ob = _A.obbs(mdl, p)
                pts = [pt for i, c in enumerate(mdl.cubes) if c["bone"] in ("wheel_l", "wheel_r") for pt in _A.corners(ob[i])]
                ys = [q[1] for q in pts]
                zs = [q[2] for q in pts]
                check(min(ys) >= G.INSET + 0.5 - 1e-6 and max(ys) <= 8 - G.INSET - 0.75 + 1e-6,
                      f"{k}: stowed wheels lie flat inside the half slab (y {min(ys):.2f}..{max(ys):.2f})")
                check(min(zs) >= 8.0 - 1e-6 and max(zs) <= 24.0, f"{k}: stowed wheels fully in the next cell (z {min(zs):.1f}..{max(zs):.1f})")
                axle = G.world_point(mdl, "wheel_r", [1.0, hy, 0.0], p)
                c0 = G.world_point(mdl, "wheel_r", [0.0, hy, 0.0], p)
                check(abs(abs(axle[1] - c0[1]) - 1.0) < 1e-6, f"{k}: stowed axle is vertical (twist 90° + fold 90°)")
        # 扭力臂接得上
        if k not in ("tail", "tandem", "pod") and kk["arm"] <= 0:
            L = kk["link_len"]
            lz = kk["link_side"] * G.link_z(k)
            lt = G.link_top_y(k)
            gap = 0.0
            for frac in (0.0, 0.2, kk["sag"], 0.4, G.MAX_VIS_COMP):
                for g in (1.0, 0.5, 0.0):
                    p = G.pose(k, g, 1.0, frac * kk["travel"], 0.6 if k == "nose" else 0.0, 0.0)
                    tip_u = G.world_point(mdl, "link_upper", [0.0, lt - L, lz], p)
                    tip_l = G.world_point(mdl, "link_lower", [0.0, hy + G.LINK_ABOVE_HUB + L, lz], p)
                    gap = max(gap, math.dist(tip_u, tip_l))
            check(gap < 1e-6, f"{k}: torque links meet at every compression/steer/fold (gap {gap:.2e} px)")
        # 作动筒端点 = 杠杆端
        if kk["fold"] != 0:
            lmin = G.actuator_range(k)[0]
            pz = G.act_mount_z(k)
            ly, lz = (kk["lever"], 0.0) if kk["lever_up"] else (0.0, -kk["fold"] * kk["lever"])  # 大轮杠杆朝上
            err = 0.0
            for g in (0.0, 0.25, 0.5, 0.75, 1.0):
                p = G.pose(k, g, 1.0, 0.0, 0.0, 0.0)
                rod_tip = G.world_point(mdl, "actuator_rod", [0.0, kk["act_y"] - lmin, pz + za], p)
                lever = G.world_point(mdl, "leg", [0.0, G.t_y(k) + ly, za + lz], p)
                err = max(err, math.dist(rod_tip, lever))
            check(err < 1e-6, f"{k}: actuator rod end stays on the lever tip through the fold (err {err:.2e} px)")
        # 舱门：主轮向下外翻、前轮向上内翻
        if kk["retract"]:
            p = G.pose(k, 1.0, 1.0, 0.0, 0.0, 0.0)
            ok = True
            for name in ("door_l", "door_r"):
                b = next(b for b in mdl.bones if b["name"] == name)
                dw = kk.get("door_w", kk["ox"])
                free_edge = G.world_point(mdl, name, [b["pivot"][0] - math.copysign(dw, b["pivot"][0]), G.INSET + 0.25, b["pivot"][2]], p)
                ok &= (free_edge[1] < b["pivot"][1] - 3.0) if kk["door_dir"] > 0 else (free_edge[1] > b["pivot"][1] + 3.0)
                ok &= abs(free_edge[0]) >= kk["ox"] - 0.3  # 门打开后贴着开口边，让出中间
            check(ok, f"{k}: doors open {'down/outward' if kk['door_dir'] > 0 else 'up/inward against the side walls'}")

    # 3b 动画常识：穿模 / 脱开 / 瞬移（时序 + 6 段物理回放）
    sys.path.insert(0, str(ART))
    import animcheck  # noqa: E402
    probs, stats = animcheck.run()
    rp = ART / "preview/replays.json"
    check(rp.is_file(), "preview replays present")
    if rp.is_file():
        animcheck.check_replays(rp, probs, stats)
    for pr in probs[:20]:
        print("  ", pr)
    check(not probs, f"animcheck: no clipping / detached joints / teleports ({len(probs)} problems; "
          + ", ".join(f"{k} step {v.get('maxVertexStepPx', v.get('maxStepVsLimit'))}" for k, v in sorted(stats.items())[:3]) + ")")

    # 4 渲染器骨骼名存在
    rnd = (SRC / "client/LandingGearRenderer.java").read_text(encoding="utf-8")
    used = set(re.findall(r'\(model, "([a-z_]+)"', rnd))
    names = set()
    for k in G.KINDS:
        geo = json.loads((RES / f"assets/radaraddon/geo/landing_gear_{k}.geo.json").read_text(encoding="utf-8"))
        names |= {b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
    check(used and used <= names, f"renderer bones exist in geo files: {sorted(used - names) or 'all'}")
    check("launchBarRotX(be.kind(), bar" in rnd and all(f'"{n}"' in rnd for n in ("arm", "yoke", "shock", "shock_rod")),
          "renderer drives VW-2 trailing-arm bones and the kind-aware launch-bar seat")
    wb = (SRC / "vehicle/wheel/WheelBlockEntityBase.java").read_text(encoding="utf-8")
    ci = (SRC / "vehicle/wheel/LandingGearClientIndex.java").read_text(encoding="utf-8")
    emt = (SRC / "vehicle/catapult/EmalsTrackBlockEntity.java").read_text(encoding="utf-8")
    check("kind.hasLaunchBar()" in wb and "kind().launchBarHubDrop()" in wb and "hasLaunchBar()" in ci and "WheelKind.NOSE_GEAR" not in wb + ci
          and "k.launchBarHubDrop()" in emt, "VW-2: both nose gears hook the catapult; the big one reports a hook point at the standard nose axle height")
    gm = (SRC / "client/LandingGearGeoModel.java").read_text(encoding="utf-8")
    for path in re.findall(r'"radaraddon", "([^"]+)"', gm):
        check((RES / "assets/radaraddon" / path).is_file(), f"GeckoLib resource exists: {path}")

    # 5 注册 / 资源 / 语言
    mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
    for b in ("landing_gear_nose", "landing_gear_main", "landing_gear_tail", "landing_gear_flat", "landing_gear_tandem", "landing_gear_pod",
              "landing_gear_nose_big", "landing_gear_main_big", "landing_gear_tail_big"):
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

    # 5b VW-3（用户 10-27）：大轮支柱加粗；支柱加长精确到 0.1 格；半砖起落架上 / 下半两种装法
    def strut_depth(kind, bone, rotated):
        cubes = [c for c in G.build(kind).cubes if c["bone"] == bone and (abs(c["rot"][0]) > 1e-9) == rotated and c["mats"] == G.mats("strut")]
        return max((c["size"][2] for c in cubes), default=0.0)
    for kind, bone, rot, need in (("main_big", "lower", True, 4.0), ("tail_big", "steer", True, 3.5), ("nose_big", "steer", False, 3.6),
                                  ("nose_big", "steer", True, 3.6)):
        d = strut_depth(kind, bone, rot)
        check(d >= need, f"VW-3 {kind}: {'45° beam' if rot else 'vertical strut'} {d:.1f} px deep (≥ {need}; VW-2 was 1.6–2.4)")
    bs = json.loads((RES / "assets/radaraddon/blockstates/landing_gear_flat.json").read_text(encoding="utf-8"))["variants"]
    check(len(bs) == 8 and all(f"facing={f},half={h}" in bs for f in ("north", "east", "south", "west") for h in ("bottom", "top")),
          "VW-3 landing_gear_flat blockstate: 4 facings × half bottom/top")
    flat = (SRC / "vehicle/wheel/FlatLandingGearBlock.java").read_text(encoding="utf-8")
    check("new com.yourname.radaraddon.vehicle.wheel.FlatLandingGearBlock(" in mod and "setValue(HALF, Half.BOTTOM)" in flat
          and "builder.add(HALF)" in flat and "Block.box(0, 8, 0, 16, 16, 16)" in flat and "face == Direction.UP || y <= 0.5" in flat,
          "VW-3 half-slab gear: same ID, half property (old saves default to bottom), slab-style placement, upper/lower shapes")
    rnd2 = (SRC / "client/LandingGearRenderer.java").read_text(encoding="utf-8")
    check("kind.anchorY + FlatLandingGearBlock.offsetY(getBlockState())" in wb
          and 'posY(model, "root", FlatLandingGearBlock.offsetY(be.getBlockState()) * 16.0)' in rnd2,
          "VW-3 upper-half gear: physics anchor and model both move up half a block")
    use = (SRC / "vehicle/wheel/WheelBlockUse.java").read_text(encoding="utf-8")
    check('tag.putInt("StrutExtTenths", extTenths)' in wb and 'tag.putInt("StrutExt", Math.round(extTenths / 10.0f))' in wb
          and 'tag.getInt("StrutExt") * 10' in wb and "extTenths / 10.0" in wb and "stepExtension(player, lowerHalf(level, pos, hit) ? 1 : -1)" in use,
          "VW-3 strut extension in 0.1-block steps (lower half +0.1 / upper half −0.1); new NBT key, old whole-block key still written / read")

    # 6 顶层类：新增/改动的 Java 文件无嵌套类、匿名类
    files = ["vehicle/wheel/" + n + ".java" for n in (
        "WheelKind", "WheelCommand", "WheelControls", "WheelControlBus", "GearSequencer", "LandingGearPose", "WheelSpec", "WheelTune",
        "WheelStepResult", "WheelVehicleSolver", "TrackGearbox", "WheelBlockEntityBase", "StandardWheelBlockEntity", "LandingGearBlockEntity",
        "StandardWheelBlock", "LandingGearBlock", "FlatLandingGearBlock", "WheelBlockUse")] + ["client/LandingGearRenderer.java", "client/LandingGearGeoModel.java",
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
