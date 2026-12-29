#!/usr/bin/env python3
"""EM-1 电磁弹射器：资源 / 注册 / 渲染 / 通道 / 语言的静态契约（不进游戏）。

- art/emals/build.py --check：模型、贴图、方块状态、掉落表与仓库逐字节一致，几何校验（梭车在槽里、推块紧贴挂头后面、
  对正包络 × 弹射杆放下全过程 OBB 不穿模）无错；
- 数值同源：梭车前伸、对正包络、挂钩最靠后（Java ↔ build.py）、弹射杆尺寸 / 落座高度（LandingGearPose ↔ geometry.py）、
  物理杆长与模型夹角一致；
- R2（用户 10-27"弹射杆和梭车穿模、怎么保证对准"）：挂上后前轮转向锁中；弹射杆坐稳（挂头对正）才放下、才能发令（ALIGN）；
  弹射杆放下角按机体相对甲板俯仰修正；梭车画面锁到被挂前起落架画面上的挂头；
- R1（用户 10-27）：没有储能飞轮（注册 / 资源 / 代码都清掉）；弹射器本体在轨道起点段（只有起点段带方块实体）；
  控制台绑定（绝对坐标 + 相对偏移、只读已加载格子、距离上限）与界面；独立通道 radaraddon:catapult；HUD 挂钩 / 弹射 / 换档 / 脱钩；
- 离舰判定（10-27 用户"弹射到最后好像把飞机猛的往地上勾"）：inducer 按主起落架承重判断离甲板，提前脱钩 FLYOFF 有提示；
- R4（10-27 用户"飞机驾驶员不可能完全做到对准跑道……经常容易脱钩直接飞出去"）：挂上后前轮随动（没有侧向力、转角 = −机头偏航，
  弹射杆顺着轨道），导向量挂点横偏、力封顶；登记不再要求前轮承重、没登记 1 s 才脱钩；牵制杆打滑门限 3 倍机重；
  穿模扫描按随动姿态（机身偏航 ±20° × 残差 ±6° × 行程横偏 ±0.08 m），残差 / 横偏包络与仿真门限同源；
- 前起落架 geo 里有 launch_bar 骨骼（父 steer）；主通道码 12 "CAT" 仍在（协议 371）；
- Java 里用到的 radaraddon.emals.* 语言键（含按枚举拼出来的）en_us / zh_cn 都有；新类都是单一顶层类型、无匿名类、无 switch。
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
    check(all(abs(const(pose, j) - v) < 1e-9 for j, v in (("LAUNCH_BAR_LEN", LG.LB_LEN), ("LAUNCH_BAR_DROP", LG.LB_DROP),
                                                           ("LAUNCH_BAR_ZC", LG.LB_ZC), ("LAUNCH_BAR_HEAD", LG.LB_HEAD),
                                                           ("LAUNCH_BAR_SEAT", LG.LB_SEAT))),
          "弹射杆臂长 / 铰点下沉 / 铰点前移 / 挂头半厚 / 落座高度：LandingGearPose == geometry.py")
    check(abs(const(tuning, "ALIGN_LATERAL") - B.ALIGN_LATERAL_M) < 1e-9 and abs(const(tuning, "ALIGN_YAW_DEG") - B.ALIGN_YAW_DEG) < 1e-9
          and abs(const(tuning, "HOOK_BEHIND") - B.HOOK_BEHIND_M) < 1e-9 and abs(const(tuning, "SEAT_SECONDS") - LG.LB_SECONDS) < 1e-9,
          "对正包络 / 挂钩最靠后 / 落座用时：CatapultTuning == build.py / geometry.py（梭车不穿模就是在这个包络里核对的）")
    phys = math.degrees(math.asin(LG.KINDS["nose"]["radius"] / const(tuning, "LAUNCH_BAR_LENGTH")))
    vis = math.degrees(LG.LB_DEPLOY) - 90.0
    check(abs(phys - vis) < 1.5, f"物理弹射杆夹角 {phys:.1f}° 与模型放下夹角 {vis:.1f}° 一致（≤ 1.5°）")

    states = B.blockstates()
    track = states["emals_track"]["variants"]
    check(len(track) == 12 and all(f"facing={f},part={p}" in track for f in B.FACING_Y for p in ("start", "mid", "end")),
          "轨道方块状态：4 朝向 × 起点 / 中段 / 末端")
    check(len(states["emals_controller"]["variants"]) == 8 and set(states) == {"emals_track", "emals_controller"},
          "控制台 4 朝向 × 通电；没有储能飞轮（R1 用户去掉）")
    refs = {v["model"].split("/")[-1] for st in states.values() for v in st["variants"].values()}
    check(all((RES / f"assets/radaraddon/models/block/{m}.json").is_file() for m in refs), "方块状态引用的模型都存在")
    for blk in ("emals_track", "emals_controller"):
        check((RES / f"assets/radaraddon/models/item/{blk}.json").is_file() and (RES / f"data/radaraddon/loot_tables/blocks/{blk}.json").is_file(),
              f"{blk}：物品模型 + 掉落表")
    check((RES / "assets/radaraddon/models/block/emals_shuttle.json").is_file(), "partial 模型 emals_shuttle")
    gone = [f for f in ("assets/radaraddon/models/block/emals_storage.json", "assets/radaraddon/models/block/emals_rotor.json",
                        "assets/radaraddon/blockstates/emals_storage.json", "data/radaraddon/loot_tables/blocks/emals_storage.json",
                        "assets/radaraddon/models/item/emals_storage.json") if (RES / f).exists()]
    check(not gone and not (J / "vehicle/catapult/EmalsStorageBlock.java").exists(), f"储能飞轮的资源 / 代码已清掉 {gone}")

    mod = src("RadarAddonMod.java")
    for blk in ("emals_track", "emals_controller"):
        check(len(re.findall(r'"%s"' % blk, mod)) >= 3, f"注册：{blk} 方块 + 物品 + 方块实体")
    check('"emals_storage"' not in mod and "EmalsStorage" not in mod, "注册：没有储能飞轮")
    check("EmalsTrackBlockEntity::new" in mod and "EmalsControllerBlockEntity::new" in mod, "注册：弹射器本体（轨道起点段）+ 控制台方块实体")
    cs = src("client/screen/ClientSetup.java")
    check("RadarPartialModels.EMALS_SHUTTLE_RL" in cs and "EMALS_ROTOR" not in cs, "梭车 partial 在 RegisterAdditional 登记")
    check("EmalsTrackRenderer::new" in cs and "EMALS_TRACK_BE.get()" in cs, "梭车由轨道起点段渲染（在轨道自己的船坐标系里）")
    tb = src("vehicle/catapult/EmalsTrackBlock.java")
    check("state.getValue(PART) == EmalsTrackPart.START ? new EmalsTrackBlockEntity(pos, state) : null" in tb
          and "level.removeBlockEntity(pos)" in tb, "只有起点段带方块实体；起点段变中段 / 拆掉时撤掉")
    check("EmalsBindMode.take(" in tb and "console.bindTo(start, player)" in tb, "绑定：控制台绑定模式下空手右键任一轨道段")
    con = src("vehicle/catapult/EmalsControllerBlockEntity.java")
    check("boundRel" in con and "startIfLoaded(worldPosition.offset(boundRel))" in con and "level.isLoaded(p)" in con
          and "MAX_BIND_DISTANCE" in con, "控制台：绝对坐标 + 相对偏移双重绑定、只读已加载格子、距离上限")
    net = src("network/CatapultNetwork.java")
    check('new ResourceLocation("radaraddon", "catapult")' in net and 'PROTOCOL = "3"' in net
          and "registerMessage(0, CatapultActionPacket.class" in net and "registerMessage(1, TaxiInputPacket.class" in net
          and net.count("NetworkDirection.PLAY_TO_SERVER") == 2
          and "CatapultNetwork.register();" in mod, "独立弹射器通道 radaraddon:catapult 协议 3 保留弹射器包并新增滑行包")
    ap = src("network/CatapultActionPacket.java")
    check("requireNearBlock(sender, pkt.pos, CONSOLE_RANGE)" in ap and "radarActionNear(sender, pkt.pos, be)" in ap,
          "操作包：控制台须在 8 m 内；HUD 走机载雷达同一套查找 / 就近判定")
    hud = src("vehicle/catapult/CatapultHud.java")
    check("CatapultLinks.zone(id" in hud and "requestHook(id)" in hud and "requestFire()" in hud and "requestSpeedStep(1)" in hud
          and "requestUnhook()" in hud, "HUD：挂钩区里挂钩 / 挂上后弹射 / 换档 / 脱钩")
    scope = src("client/hmd/HudRadarScope.java")
    check('"CAT_SPD"' in scope and '"CAT_UNH"' in scope and "HudGearClient.catapultState(radarPos)" in scope, "HUD 弹射钮行：主钮 / 末速 / 脱钩")
    check("EmalsClientHooks.openConsole(pos)" in src("vehicle/catapult/EmalsControllerBlock.java")
          and (J / "client/screen/EmalsControllerScreen.java").is_file(), "控制台右键打开界面（客户端钩子独立顶层类）")

    geo = json.loads((RES / "assets/radaraddon/geo/landing_gear_nose.geo.json").read_text(encoding="utf-8"))
    bones = {b["name"]: b for b in geo["minecraft:geometry"][0]["bones"]}
    check("launch_bar" in bones and bones["launch_bar"].get("parent") == "steer", "前起落架 geo：launch_bar 骨骼（父 steer）")
    lgr = src("client/LandingGearRenderer.java")
    check('rotX(model, "launch_bar", LandingGearPose.launchBarRotX(' in lgr and "be.renderBarPitch()" in lgr,
          "渲染器驱动 launch_bar，放下角按机体相对甲板俯仰修正")
    wbe = src("vehicle/wheel/WheelBlockEntityBase.java")
    solver = strip(src("vehicle/wheel/WheelVehicleSolver.java"))
    check("caster = -Math.toRadians(held.yawDeg());" in wbe and "steerCmd = 0.0;" in wbe
          # GV-1：构造挪进 GroundDriveOverride.command（无覆盖时逐字段同原式，test_ground_ai baseline 门），随动角原样传入
          and "sequencer.gear(), rpm, accel, extensionNow(), caster, trackFlags());" in wbe
          and "if (cmd.castering()) lat = 0.0;" in solver and "specs[i].cmd().castering()" in solver,
          "R4：前轮挂上弹射器后断开转向、自由随动（没有侧向力，转角 = −机头偏航，弹射杆顺着轨道）")
    check("!(r.normalLoad()[i] > 0)" not in wbe, "R4：前起落架放下锁定就登记挂钩候选，不要求本 tick 承重（有人驾驶一颠就掉）")
    check("boolean bar = engaged && link.seated();" in wbe and "CAT_ALIGN" in wbe and '"CatDeck"' in wbe,
          "R2：弹射杆挂头对正坐进梭车才放下；HUD 有对正中状态；同步甲板船给画面算俯仰")
    shot = strip(src("vehicle/catapult/CatapultShot.java"))
    check('"ALIGN"' in shot and "seatReady()" in shot and "lastLateral = lateralOf(deck.toShip(air.toWorld(hookShip)));" in shot,
          "R2/R4：横向导向量弹射杆挂头（随动后与挂点同一纵线）；没坐稳发令拒绝 ALIGN")
    check("CatapultTuning.GUIDE_MAX_W" in shot and "CatapultTuning.HOLDBACK_SLIP_W" in shot
          and "h <= CatapultTuning.LAUNCH_BAR_LENGTH" in shot and '"UNHOOK_LIFT"' in shot
          and "heightOf(hl) - hookH0 <= CatapultTuning.LAUNCH_BAR_LENGTH" in shot,
          "R4：导向力封顶；牵制杆打滑看伸长、门限 3 倍机重；挂钩区看挂点离甲板高；中止 / 脱钩看挂点抬高是否超过杆长")
    check("l.notePresence(CatapultHookIndex.present(" in src("vehicle/catapult/EmalsTrackBlockEntity.java")
          and "CatapultTuning.HOOK_LOST_SECONDS" in strip(src("vehicle/catapult/CatapultLink.java")),
          "R4：挂着时前起落架连续 1 s 没登记才脱钩（原来 2 tick）")
    sys.path.insert(0, str(ROOT / "tools/ai"))
    import test_emals_sim as SIM  # noqa: E402
    lat_gates = [g[3] for g in SIM.GATES if g[0] == "wide" and g[1] == "lateral"]
    rate_gates = [g[3] for g in SIM.GATES if g[0] == "wide" and g[1] == "yawRate"]
    check(lat_gates and abs(lat_gates[0] - B.CLASH_LATERAL_M) < 1e-9 and B.CLASH_LATERAL_M >= B.ALIGN_LATERAL_M
          and rate_gates and rate_gates[0] * 0.2 <= B.CASTER_RESID_DEG + 1e-9,
          f"R4：穿模扫描包络与仿真同源（行程横偏 {B.CLASH_LATERAL_M} m = 仿真门限；偏航角速度门限 × 0.2 s ≤ 随动残差 {B.CASTER_RESID_DEG}°）")
    brain_r2 = src("vehicle/catapult/EmalsTrackBlockEntity.java")
    check("lockedS(partial)" in brain_r2 and "VsPhysics.pointToWorld(air, axle, true)" in brain_r2
          and "LandingGearPose.launchBarTipAhead(k, pitchDown)" in brain_r2 and '"HookedNose"' in brain_r2
          and "k.launchBarHubDrop()" in brain_r2 and "w.kind().hasLaunchBar()" in brain_r2 and "w.renderSteer(partial)" in brain_r2,
          "R2：梭车画面锁到被挂前起落架画面上的挂头（VS 渲染变换；VW-2 大轮前起落架按虚拟挂点；R4 杆方向含随动转角）")

    pkt = src("network/SetAirborneModePacket.java")
    check('case "CAT" -> 12;' in pkt and 'case 12 -> "CAT";' in pkt and "CatapultHud.fire(sender, radar)" in pkt, "HUD 弹射键：码 12 双向 + 服务端处理")
    main_net = src("network/RadarAddonNetwork.java")
    check('PROTOCOL_VERSION = "388"' in main_net and "TaxiInputPacket" not in main_net, "主通道维持 388，滑行不占主通道")
    check("HUD_CATAPULT" in src("client/KeyBindings.java") and "event.register(HUD_CATAPULT);" in src("client/KeyBindings.java"),
          "按键 HUD_CATAPULT 注册")

    java = "\n".join(p.read_text(encoding="utf-8") for p in sorted((J / "vehicle/catapult").glob("*.java")))
    keys = set(re.findall(r'"(radaraddon\.emals\.[a-z_.]+[a-z_])"', java))
    keys |= {f"radaraddon.emals.refused.{r}" for r in ("mass", "stroke", "accel", "force", "align")}
    keys |= {f"radaraddon.emals.reason.{r}" for r in ("ok", "mass", "stroke", "accel", "force", "align")}
    keys |= {f"radaraddon.emals.event.{e}" for e in ("abort_lateral", "abort_airborne", "abort_deck", "holdback_slip", "unhook_stale",
                                                     "unhook_lift")}
    keys |= {f"radaraddon.emals.phase.{p}" for p in ("ready", "hooked", "tension", "stroke", "retract")}
    keys |= {f"block.radaraddon.{b}" for b in ("emals_track", "emals_controller")} | {"key.radaraddon.hud_catapult"}
    screen = (J / "client/screen/EmalsControllerScreen.java").read_text(encoding="utf-8")
    keys |= set(re.findall(r'"(radaraddon\.emals\.[a-z_.]+[a-z_])"', screen))
    keys = {k for k in keys if not k.endswith(".")}
    for lang in ("en_us", "zh_cn"):
        d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
        miss = sorted(k for k in keys if k not in d)
        check(not miss, f"{lang}：EM-1 语言键齐全（{len(keys)}）" + (f" 缺 {miss[:4]}" if miss else ""))
    ev = set(re.findall(r'"([A-Z_]+)"', strip(src("vehicle/catapult/CatapultShot.java")) + strip(src("vehicle/catapult/CatapultLink.java"))))
    ev = {e for e in ev if e.startswith(("ABORT_", "HOLDBACK_", "UNHOOK_"))}
    check(ev and all(f"radaraddon.emals.event.{e.lower()}" in keys for e in ev), f"物理事件都有提示文本（{sorted(ev)}）")

    files = sorted((J / "vehicle/catapult").glob("*.java")) + [J / f"vs2/{n}.java" for n in ("CatapultLinks", "CatapultHookIndex", "CatapultHookCandidate", "CatapultZone")] \
        + [J / f"client/{n}.java" for n in ("EmalsTrackRenderer", "EmalsClientHooks")] + [J / "client/screen/EmalsControllerScreen.java"] \
        + [J / f"network/{n}.java" for n in ("CatapultNetwork", "CatapultActionPacket")]
    for f in files:
        t = strip(f.read_text(encoding="utf-8"))
        ok = (len(re.findall(r"\b(class|interface|enum|record)\s+[A-Z]\w*", t)) == 1 and not re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", t)
              and "switch" not in t)
        check(ok, f"[src] {f.relative_to(J)}：单一顶层类型、无匿名类 / switch")
    ind = src("vs2/VsWheelInducer.java")
    check("CatapultLinks.get(shipId)" in ind and "DeckRegistry.addReaction(deckId, force.mul(-1), o.point())" in ind
          and "DeckRegistry.link(shipId, deckId, now)" in ind, "飞机 inducer：弹射力在物理线程算，反力给轨道所在船，挂着就算接触（QoS）")
    check("mainLoad > CatapultTuning.FLYOFF_LOAD_W * state.mass() * CatapultTuning.G" in ind
          and "cat.stepPhysics(state, deck, nose, mains," in ind,
          "离舰判定：飞机 inducer 按主起落架承重（不是压缩量）判断主轮是否离开甲板，传给弹射器")
    check('"FLYOFF".equals(ev)' in src("vehicle/catapult/EmalsTrackBlockEntity.java"), "提前脱钩（FLYOFF）有提示")
    brain = src("vehicle/catapult/EmalsTrackBlockEntity.java")
    check("VsPhysics.deckController(ship)" in brain and "VsPhysics.wakeById(l.aircraftId())" in brain and "CatapultLinks.offerZone(" in brain,
          "弹射器本体：轨道所在船发布甲板快照；挂着的飞机保持唤醒；挂钩区登记给 HUD")
    check("CatapultPreflight.check(" in brain and "energy" not in strip(src("vehicle/catapult/CatapultPreflight.java")).lower().replace("requiredj", ""),
          "预检不再看储能（电源不设上限）")

    fails = [l for ok, l in results if not ok]
    for ok, label in results:
        if verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
    print("ALL PASSED (%d)" % len(results) if not fails else "FAILED %d / %d" % (len(fails), len(results)))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
