"""GV-5 战役接入与性能回归门（PL-007 L8）。

编译 GV-4 对局台的全部纯类（车轮求解器 / GV-1 驾驶员 / GV-2 寻路 / GV-3 火控 / GV-4 战术）+ `ai/ground/camp/*`（GV-5 纯规则）
+ tools/ai/ground/GroundCampBench.java，然后：
  1. unit：分排、实体 / 虚拟决策（距离 / 滞回 / 上限 / 让位 / 交战 / 被打 / 退避）、虚拟行军、本车射线裁剪与判决、出生环、生命周期账本；
  2. cycle：替身世界上的 GV-5 生命周期（生成、虚拟化往返、重载挂接（船体晚到）、建造中停服、旧静态 T-72 迁移、击杀残骸一次、
     ground_ai 开关回退、DIM-1 异维度船体不删），每步决策都来自与游戏侧 CampaignGroundTanks 相同的纯类；
  3. eight：8 辆真车（2 排 × 4，GV-1/2/3/4 全链）对 3 个脚本玩家的主线程预算：每车 ms/拍、寻路合计 ms/tick、射线 / tick 与配额；
  2b. turret（GV-8）：每辆的炮塔都装不上（环境故障）时，3 次连续失败熔断：暂停地面 AI（静态 T-72、不留船体）并加倍退避，
     不再每十几秒删船重建；故障消失后暂停到期，坦克重新实体化；
  4. static：DIM-1 / FakeLevel / 顶层类无 lambda / 不加主通道 / 不改注册 / 存档只加可选键 / 物理线程无新增工作；
  5. mutants：改坏一处，对应门必须失败。
Run: python tools/ai/test_ground_campaign.py [--verbose] [--no-mutants]
"""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / "src/main/java/com/yourname/radaraddon"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_ground_chain as chain  # noqa: E402
import test_ground_gunnery as gv3  # noqa: E402
import test_ground_tac as tac  # noqa: E402

CAMP = SRC / "ai/ground/camp"
BENCH = REPO / "tools/ai/ground/GroundCampBench.java"
BASE = "76a82f88"
# after the branch merged the integration line, shared files are compared with whichever base is closer
BASES = (BASE, "origin/integrate-20261014")
GV_TIP = "3dae80e3"   # feat/gv-int tip merged into integrate (GV-5 + GV-7)
GV_INT_BASE = "ce9f2dab"   # integrate commit GV-5 merged (RD-1 / console / GAL-2 / VSR-1 / TR-6 R1)
GAME_RAYS = 8   # GroundCampRules.raysPerTick (checked below against the source)

CYCLE = "camp_cycle"
GATES = [
    (CYCLE, "hullsFar", "<=", 0, "玩家远在 3 km 外：没有实体坦克"),
    (CYCLE, "staticWhileUnloaded", ">=", 3, "旧静态 T-72 方块在区块未加载时原样不动"),
    (CYCLE, "liveNear", ">=", 5, "玩家接近：节点 5 车全部实体化（2 排）"),
    (CYCLE, "hullsNear", "<=", 5, "实体化后船体数 = 单位数（失败那次的船体已删）"),
    (CYCLE, "migrated", ">=", 3, "3 个旧静态 T-72 方块在区块加载后拆掉、换成真坦克"),
    (CYCLE, "buildsNear", ">=", 6, "一次建造失败后退避重建（5 + 1 次）"),
    (CYCLE, "buildsAfterReload", "<=", 0, "重进存档：实体单位重新挂接，不重复生成"),
    (CYCLE, "liveAfterReload", ">=", 5, "重进存档（船体晚 3 s 加载）：5 车都挂回，不丢车"),
    (CYCLE, "hullDeltaReload", "<=", 0, "重进存档后船体数不变"),
    (CYCLE, "hullsAfterLeave", "<=", 0, "玩家远离 30 s：回虚拟，船体全删"),
    (CYCLE, "liveAfterLeave", "<=", 0, "玩家远离：单位全部虚拟"),
    (CYCLE, "buildsInFlightAtStop", ">=", 1, "（场景）停服时有建造在途"),
    (CYCLE, "liveAfterCutReload", ">=", 5, "建造中停服再进：重建完成，5 车实体"),
    (CYCLE, "orphansAfterCutReload", "<=", 0, "建造中停服的半成品船体读档后删除（无孤儿）"),
    (CYCLE, "virtualMarched", ">=", 60, "节点受攻击：远处虚拟排沿路网 / 越野粗粒度行军"),
    (CYCLE, "wrecks", "<=", 1, "击杀只留一个残骸（destroy 每秒重复调用）"),
    (CYCLE, "wrecks", ">=", 1, "击杀留下残骸方块"),
    (CYCLE, "victimHull", "<=", 0, "击杀后船体删除"),
    (CYCLE, "hullsWhenOff", "<=", 0, "ground_ai=0（含建造在途）：船体全部删除"),
    (CYCLE, "hullsWhileOff", "<=", 0, "ground_ai=0 期间从不留船体（在途建造完成后也删）"),
    (CYCLE, "staticPlacedWhenOff", ">=", 4, "ground_ai=0：静态方块 T-72 重新布置（回退）"),
    (CYCLE, "unitsAtHomeWhenOff", ">=", 9, "ground_ai=0：单位回到各自的家位"),
    (CYCLE, "liveWhenBackOn", ">=", 5, "ground_ai=1 再开：静态方块拆掉、坦克重新实体化"),
    (CYCLE, "staticBesideLive", "<=", 0, "静态方块与真坦克从不并存"),
    (CYCLE, "elsewhereDeleted", "<=", 0, "DIM-1：别的维度里的船体从不删除"),
    (CYCLE, "elsewhereKept", ">=", 1, "DIM-1：异维度船体留给原主"),
    (CYCLE, "elsewhereRebuilt", ">=", 1, "DIM-1：该单位在主世界重建自己的船体"),
    (CYCLE, "maxHullsPerUnit", "<=", 1, "全程每个单位最多一条船体"),
    (CYCLE, "maxLive", "<=", 8, "全程实体 + 在建 ≤ 8 车"),
    (CYCLE, "orphansEnd", "<=", 0, "结束时无孤儿船体"),
    (CYCLE, "node0VirtualEnd", "<=", 0, "结束时节点 0 全部实体（玩家在旁）"),
    (CYCLE, "node1LiveEver", "<=", 0, "3 km 外的节点 1 从未实体化"),
]
TURRET = "camp_turret"
GATES += [
    (TURRET, "builds30min", "<=", 12, "炮塔总装不上：30 min 内建造 ≤ 12 次（熔断 10 → 20 min；不熔断 64 次）"),
    (TURRET, "trips", ">=", 2, "连续 3 次炮塔失败就熔断（30 min 内两次）"),
    (TURRET, "hullsWhilePaused", "<=", 0, "暂停期间不留船体"),
    (TURRET, "staticWhilePaused", ">=", 4, "暂停期间节点退回静态 T-72（与 ground_ai 0 同路径）"),
    (TURRET, "maxHullsPerUnit", "<=", 1, "每单位最多一条船体"),
    (TURRET, "orphansPaused", "<=", 0, "无孤儿船体"),
    (TURRET, "liveAfterFix", ">=", 5, "故障消失：暂停到期后 5 车重新实体化"),
    (TURRET, "staticBesideLive", "<=", 0, "静态方块与真坦克不并存"),
    (TURRET, "tripsAfterFix", "<=", 0, "建成一辆即清零熔断计数"),
]
EIGHT = f"camp_eight_{GAME_RAYS}"
EIGHT_CAP = f"camp_eight_{GAME_RAYS}_cap"
# 墙钟门按 GV-2 的机器校准折算（test_ground_nav.py：CALIB = 固定地形派生层构建 ms，作者机参考 38 ms；门槛 × max(1, CALIB / 38)）
CALIB_REF = 38.0
TIMING = [
    (EIGHT, "tankMsAvg", 0.15, "每车主线程（感知 + 战术 + 火控 + 导航）平均 ≤ 0.15 ms/拍（× 校准）"),
    (EIGHT, "navSumMsAvg", 1.0, "8 车寻路合计平均 ≤ 1 ms/tick（无墙钟上限的确定性跑；× 校准）"),
    (EIGHT, "allMsAvg", 3.0, "8 车主线程合计平均 ≤ 3 ms/tick（MSPT 增量门的主线程部分；× 校准）"),
    (EIGHT_CAP, "navSumMsP50", 1.0, "游戏内配置（GroundNavBudget 1 ms 墙钟上限）：寻路合计 p50 ≤ 1 ms/tick（× 校准）"),
    (EIGHT_CAP, "tankMsAvg", 0.15, "游戏内配置：每车平均 ≤ 0.15 ms/拍（× 校准）"),
]
GATES += [
    (EIGHT, "raysMax", "<=", GAME_RAYS, "射线不超全服配额"),
    (EIGHT, "raysDeniedFrac", "<=", 0.05, "配额下被拒射线 ≤ 5%"),
    (EIGHT, "shooters", ">=", 7, "8 车里 ≥ 7 车开火"),
    (EIGHT, "blockedShots", "<=", 0, "被遮挡时开火 0"),
    (EIGHT, "friendlyHits", "<=", 0, "误伤友车 0"),
    (EIGHT, "overlapTicks", "<=", 0, "车体盒从不重叠"),
    (EIGHT, "flip", "<=", 0, "翻车 0"),
    (EIGHT_CAP, "shooters", ">=", 7, "游戏内配置（1 ms 上限）：8 车里 ≥ 7 车开火"),
    (EIGHT_CAP, "blockedShots", "<=", 0, "游戏内配置：被遮挡时开火 0"),
    (EIGHT_CAP, "flip", "<=", 0, "游戏内配置：翻车 0"),
    (EIGHT + "_fixed", "overlapTicks", "<=", 0, "固定 tick 顺序（最差情形：末位车总拿不到共享局部预算）：车体盒从不重叠"),
    (EIGHT + "_starve", "movedMin", ">=", 20, "局部决策计数预算每拍 0（每次到期决策都被拒）：8 车照样开（≥ 20 m）"),
    (EIGHT + "_starve", "overlapTicks", "<=", 0, "局部预算全饿：靠 localStarveTicks 照样避撞，车体盒从不重叠（撤掉防饿死 140 拍）"),
]
# 变异：(名字, 文件, 原文, 改成, 期望失败的 (场景, 指标) 或 ("unit", 名字))
MUTANTS = [
    ("实体 / 虚拟无滞回（liveNear 外就回虚拟）", CAMP / "GroundCampPlan.java", "if (dist[p] <= r.liveFar) {", "if (dist[p] <= r.liveNear) {",
     [("unit", "plan_hysteresis")]),
    ("不限实体车数", CAMP / "GroundCampPlan.java", "if (count + members[best] > r.maxLive) {\n\t\t\t\tout[best] = -1;",
     "if (false) {\n\t\t\t\tout[best] = -1;", [("unit", "plan_cap")]),
    ("交战中也回虚拟", CAMP / "GroundCampPlan.java", "return !fighting && now - lastHit >= r.keepAfterHitTicks;", "return now - lastHit >= r.keepAfterHitTicks;",
     [("unit", "plan_fighting")]),
    ("读档不等船体（立刻回虚拟）", CAMP / "GroundCampLedger.java", "return since >= 0 && now - since >= grace ? TO_VIRTUAL : WAIT;", "return TO_VIRTUAL;",
     [("unit", "ledger_reload"), (CYCLE, "buildsAfterReload")]),
    ("不删停服半成品", CAMP / "GroundCampLedger.java", "if (gvBuild == 0 || buildInFlight || gvBuild == shipId) return 0L;", "if (true) return 0L;",
     [("unit", "ledger_orphan"), (CYCLE, "orphansAfterCutReload")]),
    ("建完不看是否还要（总是绑定）", CAMP / "GroundCampLedger.java", "if (ok && wanted) return BIND;", "if (ok) return BIND;",
     [("unit", "ledger_build_done")]),
    ("实体单位也能再建（重复生成）", CAMP / "GroundCampLedger.java", "return alive && !live && shipId == 0 && !building && !pendingMigration;",
     "return alive && !building;", [("unit", "ledger_may_build"), (CYCLE, "maxHullsPerUnit")]),
    ("不拆旧静态方块", CAMP / "GroundCampLedger.java", "return loaded && isT72Block && !wreck;", "return false;",
     [("unit", "ledger_static_block"), (CYCLE, "migrated")]),
    ("残骸不止一次", CAMP / "GroundCampLedger.java", "if (alreadyLaid) return false;", "", [("unit", "ledger_wreck"), (CYCLE, "wrecks")]),
    ("GV-8 炮塔失败不熔断（照旧删船重建）", CAMP / "GroundCampLedger.java", "return turretFailsInRow >= r.turretTripFails;", "return false;",
     [("unit", "ledger_turret_breaker"), (TURRET, "builds30min")]),
    ("GV-8 熔断不加倍", CAMP / "GroundCampLedger.java", "(long) r.turretPauseBase << Math.min(4, Math.max(0, trips))", "(long) r.turretPauseBase",
     [("unit", "ledger_turret_breaker")]),
    ("射线不跳过本车", CAMP / "GroundRayTrim.java", "\t\treturn t[1];\n", "\t\treturn 0.0;\n", [("unit", "ray_start_inside"), ("unit", "ray_sight_own_hull")]),
    ("打到目标载具自己的船体算挡住", CAMP / "GroundRayTrim.java", "if (hitShip != 0 && endInHitShip) return CLEAR;", "",
     [("unit", "ray_verdict"), ("unit", "ray_sight_own_hull")]),
    ("虚拟排不行军", CAMP / "GroundVirtualMarch.java", "s = Math.min(length, s + speed(r) * seconds);", "s = Math.min(length, s);",
     [("unit", "march_road"), (CYCLE, "virtualMarched")]),
    ("射线配额只给 2 条", BENCH, "sight.raysPerTick = raysPerTick;", "sight.raysPerTick = Math.min(raysPerTick, 2);",
     [(EIGHT, "raysDeniedFrac")]),
    ("GV-2 局部决策被共享预算饿死（撤掉 GV-5 防饿死）", chain.NAV / "GroundNavPilot.java",
     "boolean starved = deferredSince >= 0 && tick - deferredSince >= localStarveTicks;", "boolean starved = false;",
     [(EIGHT + "_fixed", "overlapTicks"), (EIGHT + "_starve", "overlapTicks")]),
]


def sources(overrides=None):
    overrides = overrides or {}
    files = [overrides.get(str(p), p) for p in tac.sources()]
    files += [overrides.get(str(p), p) for p in sorted(CAMP.glob("*.java"))]
    # CREW-P2: the shared GroundBench drives a crew run through these pure classes (as test_ground_ai compiles them)
    have = {Path(str(f)).resolve() for f in files}
    for n in ("CrewDriveIntent", "CrewDriveRules", "CrewSeatAssign", "CrewAssignSeat", "CrewAssignCrew", "CrewAssignPick", "CrewRules", "backend/CrewWheelMapping"):
        p = SRC / "crew" / f"{n}.java"
        if p.resolve() not in have:
            files.append(overrides.get(str(p), p))
    files.append(overrides.get(str(BENCH), BENCH))
    return files


def compile_and_run(javac, java, folder, mode, extra=(), overrides=None):
    folder = Path(folder)
    stub = folder / "stub/net/minecraft/world/phys"
    stub.mkdir(parents=True, exist_ok=True)
    (stub / "Vec3.java").write_text(gv3.VEC3, encoding="utf-8")
    out_dir = folder / "classes"
    out_dir.mkdir(parents=True, exist_ok=True)
    files = sources(overrides) + [stub / "Vec3.java"]
    subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(out_dir), *map(str, files)], check=True,
                   capture_output=True, text=True)
    r = subprocess.run([java, "-cp", str(out_dir), "GroundCampBench", mode, *extra], check=True, capture_output=True, text=True)
    return r.stdout


def git_show(rev, rel):
    r = subprocess.run(["git", "-C", str(REPO), "show", f"{rev}:{rel}"], capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else None


def closest_base(rel, now):
    """The base version of a shared file closest to the working copy (fewest differing lines), and its rev."""
    best = (None, None, 10 ** 9)
    for rev in BASES:
        old = git_show(rev, rel)
        if old is None:
            continue
        a, b = old.splitlines(), now.splitlines()
        d = len(set(a) ^ set(b))
        if d < best[2]:
            best = (old, rev, d)
    return best[0], best[1]


def static_checks():
    """(name, ok, detail) rows."""
    rows = []
    rel = lambda p: str(p.relative_to(REPO)).replace("\\", "/")  # noqa: E731
    tanks = (SRC / "campaign/CampaignGroundTanks.java").read_text(encoding="utf-8")
    runtime = (SRC / "campaign/CampaignRuntime.java").read_text(encoding="utf-8")
    sight = (SRC / "ai/ground/GroundTacSight.java").read_text(encoding="utf-8")
    build = (SRC / "ai/ground/body/GroundTankBuild.java").read_text(encoding="utf-8")
    rows.append(("dim:overworld-live", "l.dimension() != Level.OVERWORLD || !VS2ReflectionHelper.isLiveMinecraftLevel(l)" in tanks,
                 "CampaignGroundTanks.tick 只在主世界、真实 VS 世界运行"))
    run_body = runtime[runtime.index("private static void run("):]
    rows.append(("dim:runtime-hook", "CampaignGroundTanks.tick(l,d);" in run_body and "l.dimension()!=Level.OVERWORLD" in runtime,
                 "由 CampaignRuntime.run（主世界、战役开启、未暂停）每 tick 调用"))
    rows.append(("dim:fakelevel-sight", "isLiveMinecraftLevel(level)" in sight, "GroundTacSight.of 对 FakeLevel 返回 null"))
    rows.append(("dim:build-overworld", "level.dimension() != Level.OVERWORLD" in build, "GV-3 建造只在主世界"))
    rows.append(("dim:elsewhere", tanks.count("knownElsewhere") >= 4, "异维度船体：读档 / 每拍 / 删除前都检查（DIM-1），从不删"))
    new_files = sorted(CAMP.glob("*.java")) + [SRC / f"campaign/{n}.java" for n in ("CampaignGroundTanks", "CampaignGroundTank", "CampaignGroundPlatoon", "CampaignGroundOrder")] + [SRC / "vehicle/wheel/TrackRowWatch.java"]
    lam = [rel(p) for p in new_files if "->" in p.read_text(encoding="utf-8")]
    rows.append(("toplevel:no-lambda", not lam, "新文件无 lambda（tick 路径，CNF 约束）" + (": " + ", ".join(lam) if lam else "")))
    inner = [rel(p) for p in new_files if re.search(r"^\s+(public |private |protected )?(static )?(final )?(class|enum|interface|record) ", p.read_text(encoding="utf-8"), re.M)]
    rows.append(("toplevel:no-inner", not inner, "新文件无内部类 / 枚举" + (": " + ", ".join(inner) if inner else "")))
    pure = [rel(p) for p in sorted(CAMP.glob("*.java")) if re.search(r"import net\.minecraft|import org\.valkyrienskies|import com\.mojang", p.read_text(encoding="utf-8"))]
    rows.append(("pure:camp", not pure, "ai/ground/camp 零 MC / VS 引用" + (": " + ", ".join(pure) if pure else "")))
    vs = [rel(p) for p in new_files if "org.valkyrienskies" in p.read_text(encoding="utf-8")]
    rows.append(("vs:via-vsphysics", not vs, "VS 业务只经 VsPhysics / VS2ShipOps / VS2ReflectionHelper"))
    phys = [rel(p) for p in new_files if re.search(r"VsWheelInducer|WheelVehicleSolver|setGroundDrive|physTick", p.read_text(encoding="utf-8"))]
    rows.append(("physics:no-new-work", not phys, "新代码不碰物理线程（驱动覆盖仍只由 GV-1 主线程写）"))
    net = [rel(p) for p in new_files if "RadarAddonNetwork" in p.read_text(encoding="utf-8")]
    rows.append(("net:no-main-channel", not net, "不往主通道加包"))
    mod_now = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
    rel_mod = "src/main/java/com/yourname/radaraddon/RadarAddonMod.java"
    known = set()
    for rev in BASES:
        known |= set((git_show(rev, rel_mod) or "").splitlines())
    novel = [l for l in mod_now.splitlines() if l not in known]
    rows.append(("registry:untouched", bool(known) and not novel, "RadarAddonMod（注册）每一行都来自基线 76a82f88 或整合线：GV-5 不加注册"
                 + (": " + novel[0].strip()[:80] if novel else "")))
    unit_now = (SRC / "campaign/CampaignUnit.java").read_text(encoding="utf-8")
    unit_base = git_show(BASE, "src/main/java/com/yourname/radaraddon/campaign/CampaignUnit.java") or ""
    added = [l for l in unit_now.splitlines() if l not in unit_base.splitlines()]
    saves = "".join(added)
    # PL-016 S5 adds one more optional key (a town defender's sector: -1 not written, old saves read -1) and its field (2 lines)
    s5 = "if(siegeSector>=0)t.putInt(\"siegeSector\",siegeSector);" in saves and "u.siegeSector=t.contains(\"siegeSector\")?t.getInt(\"siegeSector\"):-1;" in saves
    rows.append(("save:optional-keys", "if(gvTel!=0)t.putLong(\"gvTel\",gvTel);if(gvBuild!=0)t.putLong(\"gvBuild\",gvBuild);" in saves
                 and "u.gvTel=t.getLong(\"gvTel\");u.gvBuild=t.getLong(\"gvBuild\");" in saves and len(added) <= (8 if s5 else 6),
                 "CampaignUnit 只加可选键（GV-5 两个：为 0 不写、旧档读成 0；S5 siegeSector：-1 不写、旧档读成 -1）"))
    cfg = (SRC / "campaign/CampaignConfig.java").read_text(encoding="utf-8")
    rows.append(("config:switch", 'Map.entry("ground_ai",0d)' in cfg and 'values.put("ground_ai",0d)' in cfg,
                 "配置开关 ground_ai（10-31 用户：默认 0 防卡服、老档 cfg_ver<2 迁成 0；1 = 新坦克，0 = 静态 T-72）"))
    track_rel = "src/main/java/com/yourname/radaraddon/vehicle/wheel/TrackBlockEntity.java"
    track_live = (SRC / "vehicle/wheel/TrackBlockEntity.java").read_text(encoding="utf-8")
    # scope is GV-5's own edit: once the track line keeps changing this file on integrate, check the version GV delivered
    # (feat/gv-int@GV_TIP) against its closer base (GV-5's own base or the integrate commit it merged), and that the hook is still wired in the live file
    track = git_show(GV_TIP, track_rel) or track_live
    track_base = min((git_show(r, track_rel) or "" for r in (BASE, GV_INT_BASE)),
                     key=lambda old: len(set(old.splitlines()) ^ set(track.splitlines())))
    t_added = [l for l in track.splitlines() if l not in track_base.splitlines()]
    t_removed = [l for l in track_base.splitlines() if l not in track.splitlines()]
    rows.append(("tr4:hook-only", not t_removed and len(t_added) <= 8 and any("TrackRowWatch.report" in l for l in t_added)
                 and "TrackRowWatch.report" in track_live,
                 "TR-4 履带：只加一个排状态钩子（不改物理）"))
    rules = (CAMP / "GroundCampRules.java").read_text(encoding="utf-8")
    m = re.search(r"public int raysPerTick = (\d+)", rules)
    rows.append(("rules:rays", m is not None and int(m.group(1)) == GAME_RAYS, f"GroundCampRules.raysPerTick = {GAME_RAYS}（由 eight 台的配额对比选定）"))
    rows.append(("rules:nav-1ms", "navNanosPerTick = 1_000_000L" in rules and "navBudget.nanosPerTick = RULES.navNanosPerTick" in tanks,
                 "游戏内 GroundNavBudget.nanosPerTick = 1 ms"))
    rows.append(("gv8:breaker-wired", "GroundCampLedger.turretTrips(RULES, turretFailsInRow)" in tanks
                 and "d.config.get(\"ground_ai\") >= 0.5 && d.clock >= pauseUntil" in tanks
                 and "if (GroundTankSpawner.turretFailed(b)) turretFailed(d, rt, GroundTankSpawner.turretWhy(b));" in tanks
                 and "turretFailsInRow = 0;\n\t\t\tturretTrips = 0;" in tanks,
                 "GV-8：游戏侧熔断与替身同一条规则（失败计数、enabled 暂停、建成清零）"))
    rows.append(("gv8:why-in-result", "turret did not assemble after \" + tries + \" attempts: \" + why[0]" in build
                 and "GroundTurretProbe.explain(this, yard)" in build,
                 "GV-8：炮塔失败结果写出具体返回路径与证据（不再是一句 turret did not assemble）"))
    spawner = (SRC / "ai/ground/body/GroundTankSpawner.java").read_text(encoding="utf-8")
    rows.append(("gv9:campaign-builds-taov-t72", 'public static final String BLUEPRINT = "t72";' in tanks
                 and "GroundTankSpawner.request(l, BLUEPRINT, ground, 0.0)" in tanks
                 and "b.taovKey = key != null && GroundTaovSpawn.available(key) ? key : null;" in spawner
                 and "b.taov = b.taovKey != null;" in spawner
                 and 'case "t72" -> T72;' in (SRC / "ai/ground/body/GroundTaovSpawn.java").read_text(encoding="utf-8"),
                 "GV-9：战役 T-72 由 GroundTankSpawner 走 TAOV 路径（default:T72 → 找 CBC 炮座组装），不再在 bp.tel 找 ordinance_tel（实机 tel-missing）"))
    rows.append(("gv9:campaign-mount-hooks", "instanceof com.verr1.taov.mixinduck.ICannonAccess) return p.immutable();" in tanks
                 and "instanceof com.verr1.taov.mixinduck.ICannonAccess t && t.taov$isAssembled()" in tanks,
                 "GV-9：读档找炮（findTel）与删船前拆炮（deleteHull）认 CBC 炮座"))
    hits = (SRC / "campaign/CampaignCbcHits.java").read_text(encoding="utf-8")
    rows.append(("kill:kinetic-ledger", "CampaignGroundTanks.hullUnit(l,pos)" in hits and "TrackArmor.isTrack" in hits,
                 "真坦克车体吃 CBC 动能弹 = 旧 T-72 同一伤害式；履带格交给 TR-4"))
    return rows


def run_mutant(javac, java, mut):
    name, path, old, new, expect = mut
    text = path.read_text(encoding="utf-8")
    if text.count(old) != 1:
        return False, f"mutation anchor not found once ({text.count(old)})"
    modes = sorted({"unit" if s == "unit" else "cycle" if s == CYCLE else "turret" if s == TURRET else "eight" for s, _ in expect})
    with tempfile.TemporaryDirectory(prefix="radar-camp-mut-") as folder:
        mf = Path(folder) / path.name
        mf.write_text(text.replace(old, new), encoding="utf-8")
        out = ""
        try:
            for mode in modes:
                runs = sorted({s.replace("camp_eight_", "").replace("_fixed", "f").replace("_starve", "s") for s, _ in expect if s.startswith("camp_eight_")})
                out += compile_and_run(javac, java, folder, mode, [",".join(runs)] if mode == "eight" else [], {str(path): mf})
        except subprocess.CalledProcessError as e:
            return True, "compile/run failed (counts as caught): " + (e.stderr or "")[-200:]
    metrics, conv = chain.parse(out)
    fails = []
    for s, k in expect:
        if s == "unit":
            if conv.get(k) != 1:
                fails.append(f"unit.{k}={conv.get(k)}")
        else:
            gates = [g for g in GATES if g[0] == s and g[1] == k]
            _, f = chain.check(metrics, gates, limit_time=False)
            fails += f
    return bool(fails), "; ".join(fails[:3]) if fails else "NOT CAUGHT"


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--no-mutants", action="store_true")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    with tempfile.TemporaryDirectory(prefix="radar-camp-") as folder:
        try:
            out = compile_and_run(javac, java, folder, "all")
        except subprocess.CalledProcessError as e:
            print(e.stdout or "")
            print(e.stderr or "")
            print("FAILED: compile/run")
            sys.exit(1)
    if "DONE" not in out:
        print(out)
        print("FAILED: bench did not finish")
        sys.exit(1)
    metrics, conv = chain.parse(out)
    calib = metrics.get("camp_calib", {}).get("ms")
    factor = max(1.0, calib / CALIB_REF) if calib else 1.0
    cap = metrics.get(EIGHT_CAP, {})
    if cap:   # wall-clock cap = nondeterministic: reported, not gated (the deterministic runs carry the zero gates)
        print("INFO in-game config run (1 ms wall-clock cap, nondeterministic): overlapTicks=%.0f friendlyHits=%.0f" % (cap.get("overlapTicks", -1), cap.get("friendlyHits", -1)))
    print("INFO machine calibration %s ms (reference %.1f) -> wall-clock gates x %.2f" % ("%.1f" % calib if calib else "n/a", CALIB_REF, factor))
    gates = GATES + [(sc, k, "<=", thr * factor, label) for sc, k, thr, label in TIMING]
    rows, fails = chain.check(metrics, gates, limit_time=False)
    # quota sufficiency: the game quota against an unlimited one (same scenario)
    g, u = metrics.get(EIGHT, {}), metrics.get("camp_eight_1000", {})
    if g and u:
        ok = g["shots"] >= 0.9 * u["shots"] and g["firstShotMean"] <= u["firstShotMean"] + 1.5
        shown = f"{g['shots']:.0f}/{u['shots']:.0f} 发, 首发均值 {g['firstShotMean']:.1f}/{u['firstShotMean']:.1f} s"
        rows.append((ok, EIGHT, "vsUnlimited", shown, f"配额 {GAME_RAYS} 与不限射线：开火数 ≥ 90%、首发均值 ≤ +1.5 s（配额够用）"))
        if not ok:
            fails.append(f"{EIGHT}.vsUnlimited: {shown}")
    else:
        fails.append("eight: missing quota runs")
    for k, v in sorted(conv.items()):
        rows.append((v == 1, "unit", k, str(v), "单元检查"))
        if v != 1:
            fails.append(f"unit.{k}")
    if not conv:
        fails.append("no unit checks")
    for name, ok, label in static_checks():
        rows.append((ok, "static", name, "", label))
        if not ok:
            fails.append(f"static.{name}: {label}")
    if not args.no_mutants:
        for mut in MUTANTS:
            caught, why = run_mutant(javac, java, mut)
            rows.append((caught, "mutant", mut[0], "", why))
            if not caught:
                fails.append(f"mutant not caught: {mut[0]}: {why}")
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:18s} {key:24s} {shown:30s} {label}")
    if args.verbose:
        print("--- raw ---")
        for s in sorted(metrics):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(metrics[s].items())))
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        for f in fails:
            print("  " + f)
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} gates)")


if __name__ == "__main__":
    main()
