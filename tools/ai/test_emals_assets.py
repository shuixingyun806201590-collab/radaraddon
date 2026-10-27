#!/usr/bin/env python3
"""EM-1 P2 电磁弹射器：资源 / 注册 / 渲染 / 协议 / 语言的静态契约（不进游戏）。

- art/emals/build.py --check：模型、贴图、方块状态、掉落表与仓库逐字节一致，几何校验（梭车在槽里、夹爪罩住弹射杆挂头、转子不扫笼）无错；
- 数值同源：梭车前伸（Java ↔ build.py）、弹射杆臂长 / 铰点下沉（LandingGearPose ↔ geometry.py）、物理杆长与模型夹角一致；
- 方块状态变体齐全且引用的模型都在；三个新 ID 的方块 / 物品 / 方块实体都注册了；partial 与渲染器登记；
- 前起落架 geo 里有 launch_bar 骨骼（父 steer）；
- HUD 弹射键：SetAirborneMode 码 12 "CAT" 双向、主通道协议 371；
- Java 里用到的 radaraddon.emals.* 语言键（含按枚举拼出来的）en_us / zh_cn 都有；
- 新类都是单一顶层类型、无匿名类、无 switch。
用法：python tools/ai/test_emals_assets.py [--verbose]
"""
import json
import math
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
sys.path.insert(0, str(ROOT / "art/landing_gear"))

results = []


def check(ok, label):
    results.append((bool(ok), label))


def src(rel):
    return (J / rel).read_text(encoding="utf-8")


def const(text, name):
    m = re.search(r"\b" + name + r"\s*=\s*([-0-9.]+)", text)
    return float(m.group(1)) if m else float("nan")


def strip(t):
    return re.sub(r"/\*.*?\*/|//[^\n]*", "", t, flags=re.S)


def main():
    verbose = "--verbose" in sys.argv
    r = subprocess.run([sys.executable, str(ROOT / "art/emals/build.py"), "--check"], capture_output=True, text=True, cwd=ROOT)
    check(r.returncode == 0 and r.stdout.strip().endswith("OK"), "art/emals/build.py --check：资源与仓库一致、几何校验无错")
    import importlib.util
    spec = importlib.util.spec_from_file_location("emals_build", ROOT / "art/emals/build.py")
    B = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(B)
    import geometry as LG  # noqa: E402  art/landing_gear/geometry.py

    tuning = src("vehicle/catapult/CatapultTuning.java")
    pose = src("vehicle/wheel/LandingGearPose.java")
    check(abs(const(tuning, "SHUTTLE_REACH") - B.SHUTTLE_REACH_M) < 1e-9, "梭车前伸：CatapultTuning.SHUTTLE_REACH == build.py")
    check(abs(const(pose, "LAUNCH_BAR_LEN") - LG.LB_LEN) < 1e-9 and abs(const(pose, "LAUNCH_BAR_DROP") - LG.LB_DROP) < 1e-9,
          "弹射杆臂长 / 铰点下沉：LandingGearPose == geometry.py")
    phys = math.degrees(math.asin(LG.KINDS["nose"]["radius"] / const(tuning, "LAUNCH_BAR_LENGTH")))
    vis = math.degrees(LG.LB_DEPLOY) - 90.0
    check(abs(phys - vis) < 1.5, f"物理弹射杆夹角 {phys:.1f}° 与模型放下夹角 {vis:.1f}° 一致（≤ 1.5°）")

    states = B.blockstates()
    track = states["emals_track"]["variants"]
    check(len(track) == 12 and all(f"facing={f},part={p}" in track for f in B.FACING_Y for p in ("start", "mid", "end")),
          "轨道方块状态：4 朝向 × 起点 / 中段 / 末端")
    check(len(states["emals_controller"]["variants"]) == 8 and set(states["emals_storage"]["variants"]) == {"axis=x", "axis=y", "axis=z"},
          "控制台 4 朝向 × 通电；飞轮 3 轴")
    refs = {v["model"].split("/")[-1] for st in states.values() for v in st["variants"].values()}
    check(all((RES / f"assets/radaraddon/models/block/{m}.json").is_file() for m in refs), "方块状态引用的模型都存在")
    for blk in ("emals_track", "emals_controller", "emals_storage"):
        check((RES / f"assets/radaraddon/models/item/{blk}.json").is_file() and (RES / f"data/radaraddon/loot_tables/blocks/{blk}.json").is_file(),
              f"{blk}：物品模型 + 掉落表")
    for part in ("emals_shuttle", "emals_rotor"):
        check((RES / f"assets/radaraddon/models/block/{part}.json").is_file(), f"partial 模型 {part}")

    mod = src("RadarAddonMod.java")
    for blk in ("emals_track", "emals_controller", "emals_storage"):
        check(len(re.findall(r'"%s"' % blk, mod)) >= 2, f"注册：{blk} 方块 + 物品")
    check('"emals_controller",\n      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(' in mod
          and '"emals_storage",\n      () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(' in mod, "注册：两个方块实体类型")
    cs = src("client/screen/ClientSetup.java")
    check("RadarPartialModels.EMALS_SHUTTLE_RL" in cs and "RadarPartialModels.EMALS_ROTOR_RL" in cs, "partial 在 RegisterAdditional 登记")
    check("EmalsControllerRenderer::new" in cs and "EmalsStorageRenderer::new" in cs and "EMALS_STORAGE_BE.get())" in cs
          and "ShaftInstance::new" in cs, "渲染器 + 飞轮贯通轴实例化登记")

    geo = json.loads((RES / "assets/radaraddon/geo/landing_gear_nose.geo.json").read_text(encoding="utf-8"))
    bones = {b["name"]: b for b in geo["minecraft:geometry"][0]["bones"]}
    check("launch_bar" in bones and bones["launch_bar"].get("parent") == "steer", "前起落架 geo：launch_bar 骨骼（父 steer）")
    check('rotX(model, "launch_bar", LandingGearPose.launchBarRotX(' in src("client/LandingGearRenderer.java"), "渲染器驱动 launch_bar")

    pkt = src("network/SetAirborneModePacket.java")
    check('case "CAT" -> 12;' in pkt and 'case 12 -> "CAT";' in pkt and "CatapultHud.fire(sender, radar)" in pkt, "HUD 弹射键：码 12 双向 + 服务端处理")
    check('PROTOCOL_VERSION = "371"' in src("network/RadarAddonNetwork.java"), "主通道协议 371")
    check("HUD_CATAPULT" in src("client/KeyBindings.java") and "event.register(HUD_CATAPULT);" in src("client/KeyBindings.java"),
          "按键 HUD_CATAPULT 注册")

    java = "\n".join(p.read_text(encoding="utf-8") for p in list((J / "vehicle/catapult").glob("*.java")) + [J / "vehicle/catapult/../wheel/WheelBlockEntityBase.java"])
    keys = set(re.findall(r'"(radaraddon\.emals\.[a-z_.]+[a-z_])"', java))
    keys |= {f"radaraddon.emals.refused.{r}" for r in ("mass", "stroke", "accel", "force", "energy")}
    keys |= {f"radaraddon.emals.reason.{r}" for r in ("ok", "mass", "stroke", "accel", "force", "energy")}
    keys |= {f"radaraddon.emals.event.{e}" for e in ("abort_lateral", "abort_airborne", "abort_deck", "holdback_slip", "unhook_stale")}
    keys |= {f"radaraddon.emals.phase.{p}" for p in ("ready", "hooked", "tension", "stroke", "retract")}
    keys |= {f"block.radaraddon.{b}" for b in ("emals_track", "emals_controller", "emals_storage")} | {"key.radaraddon.hud_catapult"}
    keys = {k for k in keys if not k.endswith(".")}
    for lang in ("en_us", "zh_cn"):
        d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
        miss = sorted(k for k in keys if k not in d)
        check(not miss, f"{lang}：EM-1 语言键齐全（{len(keys)}）" + (f" 缺 {miss[:4]}" if miss else ""))
    ev = set(re.findall(r'"([A-Z_]+)"', strip(src("vehicle/catapult/CatapultShot.java")) + strip(src("vehicle/catapult/CatapultLink.java"))))
    ev = {e for e in ev if e.startswith(("ABORT_", "HOLDBACK_", "UNHOOK_"))}
    check(ev and all(f"radaraddon.emals.event.{e.lower()}" in keys for e in ev), f"物理事件都有提示文本（{sorted(ev)}）")

    files = sorted((J / "vehicle/catapult").glob("*.java")) + [J / f"vs2/{n}.java" for n in ("CatapultLinks", "CatapultHookIndex", "CatapultHookCandidate")] \
        + [J / f"client/{n}.java" for n in ("EmalsControllerRenderer", "EmalsStorageRenderer")]
    for f in files:
        t = strip(f.read_text(encoding="utf-8"))
        ok = (len(re.findall(r"\b(class|interface|enum|record)\s+[A-Z]\w*", t)) == 1 and not re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", t)
              and "switch" not in t)
        check(ok, f"[src] {f.relative_to(J)}：单一顶层类型、无匿名类 / switch")
    ind = src("vs2/VsWheelInducer.java")
    check("CatapultLinks.get(shipId)" in ind and "DeckRegistry.addReaction(deckId, force.mul(-1), o.point())" in ind
          and "DeckRegistry.link(shipId, deckId, now)" in ind, "飞机 inducer：弹射力在物理线程算，反力给轨道所在船，挂着就算接触（QoS）")
    ctrl = src("vehicle/catapult/EmalsControllerBlockEntity.java")
    check("VsPhysics.deckController(ship)" in ctrl and "VsPhysics.wakeById(l.aircraftId())" in ctrl,
          "控制台：轨道所在船发布甲板快照；挂着的飞机保持唤醒")

    fails = [l for ok, l in results if not ok]
    for ok, label in results:
        if verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
    print("ALL PASSED (%d)" % len(results) if not fails else "FAILED %d / %d" % (len(fails), len(results)))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
