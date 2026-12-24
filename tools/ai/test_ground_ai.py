"""GV-1 地面 AI 驱动层回归门（PL-007 L0/L1；离线，无 Minecraft / VS）。

编译生产代码 `vehicle/wheel/*` 纯 Java 类（真实 WheelVehicleSolver / WheelGround / TrackGearbox / GroundDriveOverride）+ `ai/ground` 纯 Java 类
（GroundModel / GroundState / GroundDriveIntent / GroundDriver）+ Java 闭环台 `tools/ai/ground/GroundBench.java`
（6 自由度刚体、体素 / 坡面合成地形、物理 60 Hz / AI 20 Hz，车轮方块实体用上一拍 AI 写的驱动覆盖）。

- identify：辨识 GroundModel 表（各档最高速、加速度、刹车减速度、原地 / 行进转向角速度与半径、等效轮距、直上坡 / 楼梯坡、台阶、侧坡、
  侧翻边界），与 `GroundModel.T72`（GENERATED 段）比；`--write` 用辨识结果改写 GENERATED 段；
- scenarios：≥ 12 个场景（平地 / 身后 / 倒车 / 斜向 / 急停 / 上坡 / 下坡 / 1 格台阶 / 2 格墙 / 横坡 / 沟 / 坑 / 树桩 / 拐角 / 窄门 / 涉水 / 颠簸 /
  坡上掉头 / 心跳丢失）：到点误差、用时、过冲、翻车 0、卡住率 0、2 格墙上报卡住、心跳丢失刹停；
- baseline：20 万组随机输入，没有覆盖 / 覆盖过期 / 非履带（车轮 / 轮胎 / 起落架）/ 驻车遇玩家输入时 WheelCommand 与原式逐字段相同；
- perf：主线程一车一拍微基准（≤ 0.15 ms）；
- static：接线（WheelBlockEntityBase 原参数原顺序、物理线程不读覆盖、经 VsPhysics、核心注册 / 资源 / 语言、无 lambda tick、
  OP 权限 2、无刷物品指令、纯类只依赖纯类、无嵌套类）；
- mutants：变异检查（改坏驾驶员 / 覆盖的关键一处，对应的门必须失败）。

Run: python tools/ai/test_ground_ai.py [--jdk <JDK>] [--verbose] [--identify] [--write] [--no-mutants]
"""
import argparse
import os
from pathlib import Path
import re
import shutil
import statistics
import subprocess
import sys
import tempfile
import math

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / "src/main/java/com/yourname/radaraddon"
WHEEL = SRC / "vehicle/wheel"
GROUND = SRC / "ai/ground"
BENCH = REPO / "tools/ai/ground/GroundBench.java"
PURE_WHEEL = ["WheelVec", "WheelFrame", "WheelTuning", "WheelLoadSplit", "WheelContact", "WheelHeightProbe", "WheelGround", "WheelKind",
              "WheelCommand", "WheelControls", "WheelControlBus", "GearSequencer", "LandingGearPose", "WheelSpec", "WheelTune", "WheelBodyState",
              "WheelStepResult", "WheelVehicleSolver", "TrackGearbox", "CarTireMount", "TrackPose", "TrackLoop", "TrackShoeChain", "TrackPegTrial", "TrackBogie", "TrackSlackEnd",
              "TrackDamage", "GroundDriveOverride"]
PURE_GROUND = ["GroundState", "GroundDriveIntent", "GroundDriveOutput", "GroundModel", "GroundDriver"]
# CREW-P2：车组驾驶的纯规则与映射（游戏后端同一份），台架上用真求解器开
CREW = SRC / "crew"
PURE_CREW = ["CrewDriveIntent", "CrewDriveRules", "CrewSeatAssign", "CrewAssignSeat", "CrewAssignCrew", "CrewAssignPick", "CrewRules", "backend/CrewWheelMapping"]
# GV-INT：GV-3 真蓝图的车体表（ground_blueprint.py gen 生成，test_ground_blueprint.py 查一致），台架坦克按它建
HULL = REPO / "tools/ai/ground/T72Hull.java"
# GV-10：轮式步战车（ifv_blueprint.py gen 生成）——汽车台
CAR_HULL = REPO / "tools/ai/ground/IfvWHull.java"

# ---------- 辨识 → 模型表 ----------
SPEEDS = [0.0, 2.0, 4.0, 6.0, 8.0, 10.0, 12.0, 14.0]
LAT_MARGIN = 0.8      # 行进转向用侧滑（甩尾）极限的 80%
SIDE_MARGIN = 0.75    # 侧坡规划极限 = 静态侧翻角的 75%（求解器横坡法线竖直、不侧滑，极限只看侧翻）
FORD_DEPTH = 1.0      # 规则值：台架只验到 1 m 深水能过（水阻近似；VS 浮力 / 进水不建模）


def model_from(ident):
    """辨识输出 → GroundModel 构造参数（dict）与说明行。"""
    I = ident
    gear_top = [I[f"gearTop{g}"] for g in range(1, 7)]
    # 行进转向：每个目标速度 × 差速比例的稳态 (速度, 角速度, 侧倾, 离地)
    runs = []
    for k, v in I.items():
        m = re.match(r"turn_v(\d+)_f([\d.]+)_rate", k)
        if m:
            pre = k[:-len("rate")]
            runs.append(dict(v=float(m.group(1)), f=float(m.group(2)), rate=v, speed=I[pre + "speed"], roll=I[pre + "roll"],
                             lift=I[pre + "lift"], delta=I[pre + "delta"]))
    held = [r for r in runs if r["speed"] >= 0.9 * r["v"] and r["roll"] <= 8.0 and r["lift"] == 0 and r["rate"] > 0]
    a_lat = max(r["speed"] * r["rate"] for r in held)  # 保住速度时做到过的最大横向加速度（再大就甩尾掉速）
    pivot = [I["pivot0"]]
    radius = [0.0]
    for s in SPEEDS[1:]:
        cand = [r["rate"] for r in held if r["speed"] >= 0.9 * s]
        meas = max(cand) if cand else 0.0
        rate = min(meas, LAT_MARGIN * a_lat / s)
        pivot.append(rate)
        radius.append(s / rate if rate > 1e-6 else 999.0)
    lin = [2 * r["delta"] / r["rate"] for r in held if r["f"] <= 0.1 and r["rate"] > 0.01 and r["v"] <= 8]
    eff = statistics.median(lin)
    # 坡：光滑坡（坡上最低速度 ≥ 0.5 m/s）与楼梯坡（到顶、不熄火 ≤ 1 s）取小
    smooth = max([float(k.split("_")[1]) for k, v in I.items() if k.startswith("climb_") and v >= 1
                  and I["climbMinV_" + k.split("_")[1]] >= 0.5] or [0])
    stairs = max([I["stairsDeg_" + k.split("_")[1]] for k, v in I.items() if re.match(r"stairs_\d+$", k) and v >= 1
                  and I["stairsStall_" + k.split("_")[1]] <= 1.0] or [0])
    climb = min(smooth, stairs)
    step = max([float(k.split("_")[1]) for k, v in I.items() if k.startswith("step_") and v >= 1
                and I["stepStall_" + k.split("_")[1]] <= 1.0] or [0])
    half = I["gauge"] / 2 + I["sideHalf"]
    tip = math.degrees(math.atan(half / I["comHeight"]))
    tip_g = half / I["comHeight"]
    side_ok = max([float(k.split("_")[1]) for k in I if re.match(r"side_\d+_slide$", k)
                   if I[k] <= 0.1 and I[k.replace("slide", "drift")] <= 1.0
                   and I[k.replace("slide", "parkRoll")] <= float(k.split("_")[1]) + 3] or [0])
    side = math.floor(min(side_ok, SIDE_MARGIN * tip))
    p = dict(length=I["length"], width=I["width"], height=round(I["height"], 2), mass=round(I["mass"], 1),
             gearTop=[round(x, 3) for x in gear_top], accel=round(I["accel"], 3), accel10=round(I["accel10"], 3),
             brakeDecel=round(I["brakeDecel"], 2), speeds=SPEEDS, pivot=[round(x, 3) for x in pivot],
             radius=[round(x, 2) for x in radius], effTrack=round(eff, 2), maxClimbSlopeDeg=round(climb, 1),
             maxStepBlocks=step, maxSideSlopeDeg=float(side), fordDepth=FORD_DEPTH, tipSlopeDeg=round(tip, 1), tipLatG=round(tip_g, 3))
    notes = dict(aLat=a_lat, smooth=smooth, stairs=stairs, sideOk=side_ok, top=I["top"])
    return p, notes


def java_literal(p):
    arr = lambda xs: "new double[]{" + ", ".join(repr(float(x)) for x in xs) + "}"
    return ("\tpublic static final GroundModel T72 = new GroundModel({length!r}, {width!r}, {height!r}, {mass!r},\n"
            "\t\t\t{gt}, {accel!r}, {accel10!r}, {brakeDecel!r},\n"
            "\t\t\t{sp},\n\t\t\t{pv},\n\t\t\t{rd},\n"
            "\t\t\t{effTrack!r}, {maxClimbSlopeDeg!r}, {maxStepBlocks!r}, {maxSideSlopeDeg!r}, {fordDepth!r}, {tipSlopeDeg!r}, {tipLatG!r});\n"
            ).format(gt=arr(p["gearTop"]), sp=arr(p["speeds"]), pv=arr(p["pivot"]), rd=arr(p["radius"]),
                     **{k: float(v) for k, v in p.items() if not isinstance(v, list)})


def parse_java_model(text):
    body = text.split("// GENERATED BEGIN", 1)[1].split("// GENERATED END", 1)[0]
    body = body.split("new GroundModel(", 1)[1].rsplit(");", 1)[0]
    arrays = [[float(x) for x in a.split(",")] for a in re.findall(r"new double\[\]\{([^}]*)\}", body)]
    scalars = [float(x) for x in re.sub(r"new double\[\]\{[^}]*\}", "A", body).replace("\n", " ").split(",") if x.strip() != "A"]
    keys = ["length", "width", "height", "mass", "accel", "accel10", "brakeDecel", "effTrack", "maxClimbSlopeDeg", "maxStepBlocks",
            "maxSideSlopeDeg", "fordDepth", "tipSlopeDeg", "tipLatG"]
    p = dict(zip(keys, scalars))
    p["gearTop"], p["speeds"], p["pivot"], p["radius"] = arrays
    return p


def compare_model(java, ident):
    """表与重新辨识的结果一致（相对 3% 或绝对 0.02；离散量相等）。"""
    bad = []
    for k, v in ident.items():
        j = java.get(k)
        vs = v if isinstance(v, list) else [v]
        js = j if isinstance(j, list) else [j]
        if j is None or len(vs) != len(js):
            bad.append(f"{k}: missing")
            continue
        for a, b in zip(vs, js):
            if abs(a - b) > max(0.02, 0.03 * abs(a)):
                bad.append(f"{k}: table {js} vs identified {vs}")
                break
    return bad


# ---------- GV-10 汽车台（轮式步战车）----------
CAR_SPEEDS = [0.0, 2.0, 4.0, 6.0, 8.0, 10.0, 12.0, 14.0, 16.0]
CAR_REVERSE = 4.0     # 规则值：汽车倒车最高 4 m/s


def car_model_from(I):
    """汽车台辨识 → GroundModel.IFV_W 构造参数：速度表按"该速度保速打舵做得到的最大偏航角速度"（侧倾 ≤ 8°、不离地），
    再按横向加速度极限 × 0.8 封顶；半径 = 速度 / 角速度；原地 0（不能原地转），0 速半径取 2 m/s 的。"""
    runs = []
    for k, v in I.items():
        m = re.match(r"turn_v(\d+)_f([\d.]+)_rate", k)
        if m:
            pre = k[:-len("rate")]
            runs.append(dict(v=float(m.group(1)), f=float(m.group(2)), rate=v, speed=I[pre + "speed"], roll=I[pre + "roll"],
                             lift=I[pre + "lift"]))
    held = [r for r in runs if r["speed"] >= 0.9 * r["v"] and r["roll"] <= 8.0 and r["lift"] == 0 and r["rate"] > 0]
    a_lat = max(r["speed"] * r["rate"] for r in held)
    pivot, radius = [0.0], []
    for s in CAR_SPEEDS[1:]:
        cand = [r["rate"] for r in held if r["v"] == s]
        rate = min(max(cand) if cand else 0.0, LAT_MARGIN * a_lat / s)
        pivot.append(rate)
        radius.append(s / rate if rate > 1e-6 else 999.0)
    radius = [radius[0]] + radius
    smooth = max([float(k.split("_")[1]) for k, v in I.items() if k.startswith("climb_") and v >= 1
                  and I["climbMinV_" + k.split("_")[1]] >= 0.5] or [0])
    stairs = max([I["stairsDeg_" + k.split("_")[1]] for k, v in I.items() if re.match(r"stairs_\d+$", k) and v >= 1
                  and I["stairsStall_" + k.split("_")[1]] <= 1.0] or [0])
    climb = min(smooth, stairs)
    step = max([float(k.split("_")[1]) for k, v in I.items() if k.startswith("step_") and v >= 1
                and I["stepStall_" + k.split("_")[1]] <= 1.0] or [0])
    half = I["gauge"] / 2 + I["sideHalf"]
    tip = math.degrees(math.atan(half / I["comHeight"]))
    tip_g = half / I["comHeight"]
    side_ok = max([float(k.split("_")[1]) for k in I if re.match(r"side_\d+_slide$", k)
                   if I[k] <= 0.1 and I[k.replace("slide", "drift")] <= 1.0
                   and I[k.replace("slide", "parkRoll")] <= float(k.split("_")[1]) + 3] or [0])
    side = math.floor(min(side_ok, SIDE_MARGIN * tip))
    p = dict(length=I["length"], width=I["width"], height=round(I["height"], 2), mass=round(I["mass"], 1),
             gearTop=[round(min(I["carTop"], I["top"]), 3)], accel=round(I["accel"], 3), accel10=round(I["accel10"], 3),
             brakeDecel=round(I["brakeDecel"], 2), speeds=CAR_SPEEDS, pivot=[round(x, 3) for x in pivot],
             radius=[round(x, 2) for x in radius], effTrack=round(I["gauge"], 2), maxClimbSlopeDeg=round(climb, 1),
             maxStepBlocks=step, maxSideSlopeDeg=float(side), fordDepth=FORD_DEPTH, tipSlopeDeg=round(tip, 1), tipLatG=round(tip_g, 3),
             wheelbase=round(I["steerArm"], 3), steerMax=round(I["steerMax"], 4), steerLatAccel=round(I["steerLatAccel"], 3),
             reverseTop=CAR_REVERSE)
    notes = dict(aLat=a_lat, smooth=smooth, stairs=stairs, sideOk=side_ok, top=I["top"], rMinGeom=I["steerArm"] / math.tan(I["steerMax"]))
    return p, notes


def java_literal_car(p):
    arr = lambda xs: "new double[]{" + ", ".join(repr(float(x)) for x in xs) + "}"
    return ("\tpublic static final GroundModel IFV_W = new GroundModel({length!r}, {width!r}, {height!r}, {mass!r},\n"
            "\t\t\t{gt}, {accel!r}, {accel10!r}, {brakeDecel!r},\n"
            "\t\t\t{sp},\n\t\t\t{pv},\n\t\t\t{rd},\n"
            "\t\t\t{effTrack!r}, {maxClimbSlopeDeg!r}, {maxStepBlocks!r}, {maxSideSlopeDeg!r}, {fordDepth!r}, {tipSlopeDeg!r}, {tipLatG!r}, "
            "{wheelbase!r}, {steerMax!r}, {steerLatAccel!r}, {reverseTop!r});\n"
            ).format(gt=arr(p["gearTop"]), sp=arr(p["speeds"]), pv=arr(p["pivot"]), rd=arr(p["radius"]),
                     **{k: float(v) for k, v in p.items() if not isinstance(v, list)})


CAR_BEGIN = "// GENERATED IFV_W BEGIN (tools/ai/test_ground_ai.py --car --identify --write)\n"
CAR_END = "\t// GENERATED IFV_W END"


def parse_java_car(text):
    body = text.split(CAR_BEGIN, 1)[1].split(CAR_END, 1)[0]
    body = body.split("new GroundModel(", 1)[1].rsplit(");", 1)[0]
    arrays = [[float(x) for x in a.split(",")] for a in re.findall(r"new double\[\]\{([^}]*)\}", body)]
    scalars = [float(x) for x in re.sub(r"new double\[\]\{[^}]*\}", "A", body).replace("\n", " ").split(",") if x.strip() != "A"]
    keys = ["length", "width", "height", "mass", "accel", "accel10", "brakeDecel", "effTrack", "maxClimbSlopeDeg", "maxStepBlocks",
            "maxSideSlopeDeg", "fordDepth", "tipSlopeDeg", "tipLatG", "wheelbase", "steerMax", "steerLatAccel", "reverseTop"]
    p = dict(zip(keys, scalars))
    p["gearTop"], p["speeds"], p["pivot"], p["radius"] = arrays
    return p


CAR_ARRIVE = ["car_flat", "car_behind", "car_diag", "car_corner90", "car_reverse", "car_near_behind", "car_tight", "car_slope_up", "car_step1",
              "car_gate"]
CAR_TIME = {"car_flat": 14, "car_behind": 40, "car_diag": 16, "car_corner90": 32, "car_reverse": 12, "car_near_behind": 20, "car_tight": 20,
            "car_slope_up": 24, "car_step1": 18, "car_gate": 34}
CAR_GATES = [
    *[(s, "arrived", ">=", 1, "汽车到点（停车点 ARRIVED）") for s in CAR_ARRIVE],
    *[(s, "err", "<=", 1.6, "汽车到点误差 ≤ 1.6 m（到点 1.0 / 错过 1.5 m：不能原地修正）") for s in CAR_ARRIVE],
    *[(s, "time", "<=", CAR_TIME[s], "用时 ≤ 限值 s") for s in CAR_ARRIVE],
    *[(s, "stuck", "<=", 0, "不上报卡住") for s in CAR_ARRIVE],
    *[(s, "pivots", "<=", 0, "汽车从不原地转向（驾驶员不出 PIVOT）") for s in CAR_ARRIVE + ["car_heartbeat"]],
    *[(s, "flip", "<=", 0, "翻车 0") for s in CAR_ARRIVE + ["car_heartbeat"]],
    *[(s, "maxLat", "<=", 6.0, "横向加速度 ≤ 6 m/s²（不甩不翻）") for s in CAR_ARRIVE],
    ("car_flat", "maxV", ">=", 9.5, "平地跑到 ≥ 9.5 m/s"),
    ("car_flat", "attempts", "<=", 0, "平地不触发脱困"),
    ("car_behind", "maxSteer", ">=", 0.9, "身后远点：打满舵圈过去（不原地转）"),
    ("car_near_behind", "minSpeed", "<=", -0.5, "身后近点（< 2 × 最小转弯半径）：倒过去"),
    ("car_tight", "reversals", ">=", 1, "满舵转弯圆里的点：先倒再走（换向 ≥ 1 次）"),
    ("car_reverse", "minSpeed", "<=", -1.0, "直倒 15 m"),
    ("car_gate", "wall", "<=", 0.0, "10 m 窄门（车宽 7 m）不碰门框"),
    ("car_heartbeat", "endStatus", "range", (6, 6), "心跳丢失 → NO_HEARTBEAT"),
    ("car_heartbeat", "stopT", "<=", 4.0, "8 m/s 时意图停更：停更起 4 s 内停住"),
    ("car_baseline", "tireOk", "range", (1.0, 1.0), "汽车覆盖：轮胎目标地速 = 均值、转向 = steer（反装取反）、刹车 = AI（20 万组）"),
    ("car_baseline", "otherDiff", "<=", 0, "汽车覆盖：标准车轮 / 起落架不受影响"),
    ("car_baseline", "staleDiff", "<=", 0, "汽车覆盖过期：轮胎与原式逐字段相同"),
    ("car_baseline", "parkInputDiff", "<=", 0, "核心拆后驻车：玩家给轮胎车 Create 转速 / 红石 → 原式"),
    ("car_baseline", "parkBrake", "range", (1.0, 1.0), "核心拆后驻车：轮胎刹死、不驱动、不转向"),
    ("car_baseline", "frontSteer", ">=", 1, "求解器：最前一轴两侧都转（右转为正）"),
    ("car_baseline", "rearNoSteer", ">=", 1, "求解器：后两轴不转"),
]
CAR_IDENT_GATES = [
    ("top", ">=", 15.5, "平地跑到 ≥ 15.5 m/s（汽车目标极速 16）"),
    ("brakeDecel", ">=", 5.0, "满刹 ≥ 5 m/s²"),
    ("step_1.00", ">=", 1, "开上 1 格台阶（中号轮胎半径 1 格）"),
]


# ---------- 门 ----------
ARRIVE = ["flat", "behind", "reverse", "diag", "fast_stop", "slope_up", "slope_down", "step1", "side15", "ditch", "pit", "stump", "corner",
          "gate", "ford", "bumpy", "hill_pivot", "launch_turn", "slalom", "alley_uturn"]
TIME_LIMIT = {"flat": 13, "behind": 18, "reverse": 11, "diag": 11, "fast_stop": 12, "slope_up": 19, "slope_down": 12, "step1": 11,
              "side15": 16, "ditch": 10, "pit": 13, "stump": 35, "corner": 27, "gate": 22, "ford": 17, "bumpy": 20, "hill_pivot": 26,
              "launch_turn": 12, "slalom": 26, "alley_uturn": 22}
GATES = [
    # (场景, 指标, 比较, 阈值, 说明)
    *[(s, "arrived", ">=", 1, "到点（停车点状态 ARRIVED）") for s in ARRIVE],
    *[(s, "err", "<=", 0.5, "到点误差 ≤ 0.5 m") for s in ARRIVE],
    *[(s, "overshoot", "<=", 0.5, "过冲 ≤ 0.5 m") for s in ARRIVE],
    *[(s, "time", "<=", TIME_LIMIT[s], "用时 ≤ 限值 s") for s in ARRIVE],
    *[(s, "stuck", "<=", 0, "不上报卡住") for s in ARRIVE],
    ("*", "flip", "<=", 0, "翻车 0（侧倾 / 俯仰不过 60°）"),
    ("gate", "wall", "<=", 0.0, "窄门（7 m 宽、车宽 5 m）车体不碰门框"),
    ("corner", "wall", "<=", 0.0, "拐角不蹭墙"),
    ("alley_uturn", "wall", "<=", 0.0, "11 m 宽巷道原地掉头（车体 8 × 5 m 含油桶，对角线 9.43 m）不蹭墙"),
    ("flat", "attempts", "<=", 0, "平地不触发脱困"),
    ("launch_turn", "xtrack", "<=", 1.5, "起步就转 27°（巡航 10 m/s）：离直线 ≤ 1.5 m（边加速边转得过来）"),
    ("slalom", "xtrack", "<=", 4.0, "8 m/s 蛇形（±8 m、每 20 m 换向）：离折线 ≤ 4 m（纯追踪前视 6 m 切角 + 8 m/s 最小转弯半径 13 m）"),
    ("gate", "xtrack", "<=", 1.0, "窄门：离路线 ≤ 1 m"),
    ("stump", "attempts", ">=", 1, "树桩挡在车体正前：触发脱困（倒车 → 偏开）后绕过去"),
    ("step2", "stuck", ">=", 1, "2 格墙（越障 1 格）：脱困 3 次后上报 STUCK（给 GV-2 标高代价）"),
    ("step2", "rise", "<=", 0.3, "2 格墙：没被顶上去"),
    ("step2", "endV", "<=", 0.1, "上报卡住后刹停"),
    ("slope_down", "downLate", "<=", 5.5, "陡坡（25°）直下：上坡 2 s 后车速 ≤ 下坡限速 4 + 1.5 m/s"),
    ("slope_down", "maxRoll", "<=", 3.0, "陡坡直下不打横（侧倾 ≤ 3°）"),
    ("slope_up", "maxRoll", "<=", 3.0, "陡坡直上不打横（侧倾 ≤ 3°）"),
    ("side15", "maxRoll", "<=", 18.0, "15° 横坡侧倾 ≤ 18°"),
    ("heartbeat", "endStatus", "range", (6, 6), "心跳丢失 → NO_HEARTBEAT"),
    ("heartbeat", "stopT", "<=", 3.5, "8 m/s 时意图停更：2 s 心跳超时后刹车，停更起 3.5 s 内停住"),
    ("baseline", "diffNull", "<=", 0, "没有覆盖：WheelCommand 与原式逐字段相同（20 万组随机）"),
    ("baseline", "diffStale", "<=", 0, "覆盖过期（> 2 tick 或时间倒退）：与原式逐字段相同"),
    ("baseline", "diffGear", "<=", 0, "非履带（标准车轮 / 汽车轮胎 / 起落架）遇到新鲜覆盖：不受影响"),
    ("baseline", "diffParkInput", "<=", 0, "核心拆后驻车，玩家接上 Create 转速 / 红石：原逻辑"),
    ("baseline", "freshUsed", ">=", 1000, "新鲜覆盖确实生效（履带）"),
    ("baseline", "flagsKept", "range", (1.0, 1.0), "TR-4 损伤标志照常：断 / 甩掉 / 主动轮坏不驱动不刹、负重轮没了不接地"),
    ("baseline", "sideOk", "range", (1.0, 1.0), "履带按挂点在质心哪侧取左 / 右速度，反装取反"),
    ("baseline", "parkBrakes", ">=", 1, "驻车：刹死不驱动"),
    ("baseline", "crewStdWheel", ">=", 1, "CREW-P2：标准车轮跟车组汽车覆盖（驱动 + 转向、不带 AI_DRIVE），AI 覆盖不动它；起落架都不动"),
    # CREW-P2：车组 WASD 在真求解器上（履带坦克 T72 蓝图 / 轮式车 IFV 蓝图）
    ("crew_tank", "vW", ">=", 8.0, "W 6 s：坦克提到 8 m/s 以上"),
    ("crew_tank", "turnDeg", ">=", 20.0, "W+D 4 s：向右转 ≥ 20°"),
    ("crew_tank", "turnRightM", ">=", 3.0, "W+D：轨迹偏向起始航向右侧"),
    ("crew_tank", "coastV", "<=", 6.0, "松开 4 s：减速"),
    ("crew_tank", "stopV", "<=", 0.3, "空格 3 s：停住"),
    ("crew_tank", "pivotDeg", ">=", 15.0, "原地按 D 3 s：原地右转 ≥ 15°"),
    ("crew_tank", "pivotMoveM", "<=", 1.5, "原地转向：位移 ≤ 1.5 m"),
    ("crew_tank", "vS", "<=", -1.0, "S 5 s：倒车"),
    ("crew_tank", "stopV2", "<=", 0.3, "倒车中空格：停住"),
    ("crew_car", "vW", ">=", 8.0, "W 6 s：轮式车提到 8 m/s 以上"),
    ("crew_car", "turnDeg", ">=", 20.0, "W+D 4 s：向右转 ≥ 20°"),
    ("crew_car", "turnRightM", ">=", 3.0, "W+D：轨迹偏向右侧"),
    ("crew_car", "stopV", "<=", 0.3, "空格 3 s：停住"),
    ("crew_car", "pivotDeg", "range", (-3.0, 3.0), "轮式车原地按 D：不能原地转（只打方向）"),
    ("crew_car", "vS", "<=", -1.0, "S 5 s：倒车"),
    ("crew_car", "stopV2", "<=", 0.3, "倒车中空格：停住"),
    ("baseline", "crewManualRb1", ">=", 1, "CREW-P2：车组（玩家经驾驶员）覆盖不带 AI_DRIVE（吃 RB-1），默认 AI 覆盖仍带；速度 / 转向不变"),
    ("perf", "nsPerVehicleTick", "<=", 150000, "主线程一车一拍 ≤ 0.15 ms（驾驶员 + 状态 + 14 格覆盖构造）"),
]

IDENT_GATES = [
    ("gearSeen6", ">=", 14.0, "平地极速 ≥ 14 m/s（最高档直驱 256 RPM ≈ 14.9 m/s）"),
    ("pivot0", ">=", 0.3, "原地转向 ≥ 0.3 rad/s（1 档内）"),
    ("brakeDecel", ">=", 6.0, "满刹 ≥ 6 m/s²"),
    ("step_1.00", ">=", 1, "默认外形开上 1 格台阶（TR-2 越障 1 格）"),
    ("stepStall_1.00", "<=", 1.0, "1 格台阶不顶住熄火"),
    ("step_2.00", "<=", 0, "开不上 2 格"),
    ("stairs_2", ">=", 1, "26.6° 楼梯坡（每 2 格升 1）爬得上"),
]


def check(metrics, gates):
    rows, fails = [], []
    for scen, key, op, thr, label in gates:
        scens = sorted(s for s in metrics if s != "baseline" and s != "perf") if scen == "*" else [scen]
        for s in scens:
            m = metrics.get(s, {})
            if key not in m:
                fails.append(f"missing {s}.{key}")
                rows.append((False, s, key, "missing", label))
                continue
            v = m[key]
            if op == "<=":
                ok, shown = v <= thr, f"{v:.4g} ≤ {thr}"
            elif op == ">=":
                ok, shown = v >= thr, f"{v:.4g} ≥ {thr}"
            else:
                ok, shown = thr[0] <= v <= thr[1], f"{v:.4g} ∈ [{thr[0]}, {thr[1]}]"
            rows.append((ok, s, key, shown, label))
            if not ok:
                fails.append(f"{s}.{key}: {shown} ({label})")
    return rows, fails


# ---------- 静态 ----------
def method_body(text, sig):
    i = text.index(sig)
    j = text.index("{", i)
    depth = 0
    for k in range(j, len(text)):
        if text[k] == "{":
            depth += 1
        elif text[k] == "}":
            depth -= 1
            if depth == 0:
                return text[j:k + 1]
    return text[j:]


def static_checks():
    rd = lambda p: p.read_text(encoding="utf-8")
    base = rd(WHEEL / "WheelBlockEntityBase.java")
    ovr = rd(WHEEL / "GroundDriveOverride.java")
    ind = rd(SRC / "vs2/VsWheelInducer.java")
    vsp = rd(SRC / "vs2/VsPhysics.java")
    mod = rd(SRC / "RadarAddonMod.java")
    reg = rd(GROUND / "core/GroundCoreRegistry.java")
    blk = rd(GROUND / "core/GroundCoreBlock.java")
    be = rd(GROUND / "core/GroundCoreBlockEntity.java")
    tick = rd(GROUND / "core/GroundCoreTicker.java")
    pilots = rd(GROUND / "GroundPilots.java")
    pilot = rd(GROUND / "GroundPilot.java")
    cmds = rd(GROUND / "GroundCommands.java")
    plan = rd(REPO / "docs/ai/plans/PL-007-ground-ai-tank-20261029.md")
    res = REPO / "src/main/resources"
    base_old = subprocess.run(["git", "show", "9de4c203:src/main/java/com/yourname/radaraddon/vehicle/wheel/WheelBlockEntityBase.java"],
                              cwd=REPO, capture_output=True, text=True, encoding="utf-8").stdout
    old_expr = "new WheelCommand(controls.brake(), steerCmd, sequencer.gear(),\n\t\t\t\tWheelTuning.driveSpeed(kind, rpm), accel, extensionNow(), caster, trackFlags());"
    apply_forces = method_body(ind, "public void applyForces(PhysShip physShip)")
    pure_ok = True
    for n in PURE_GROUND:
        t = rd(GROUND / f"{n}.java")
        imports = re.findall(r"^import ([\w.]+);", t, re.M)
        if any(not (i.startswith("java.") or i.startswith("com.yourname.radaraddon.vehicle.wheel.")) for i in imports):
            pure_ok = False
    tick_files = [be, tick, pilots, pilot]
    lang_ok = True
    import json
    for l in ("en_us", "zh_cn"):
        d = json.loads((res / f"assets/radaraddon/lang/{l}.json").read_text(encoding="utf-8"))
        lang_ok &= "block.radaraddon.ground_ai_core" in d and "block.radaraddon.ground_ai_core.tooltip" in d
    checks = [
        ("baseline source had exactly the old WheelCommand expression", old_expr in base_old),
        ("WheelBlockEntityBase: GroundDriveOverride.command with the old arguments in the old order (rpm in place of driveSpeed(kind, rpm))",
         "GroundDriveOverride manualDrive = ind.groundDrive();" in base and "!manualDrive.ai()" in base and
         "GroundDriveOverride.command(manualDrive, gameTime, kind, anchorShip, forward, controls.brake(), steerCmd,\n\t\t\t\tsequencer.gear(), rpm, accel, extensionNow(), caster, trackFlags());" in base and old_expr not in base),
        ("GroundDriveOverride fallback = the old expression", ovr.count(
            "return new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track);") >= 2),
        ("fresh window = 2 ticks", "FRESH_TICKS = 2;" in ovr and "age >= 0 && age <= FRESH_TICKS" in ovr),
        ("physics thread never reads the override (VsWheelInducer.applyForces)", "groundDrive" not in apply_forces),
        ("override stored on the wheel controller, written via VsPhysics.groundDrive", "setGroundDrive" in ind and "public static boolean groundDrive(" in vsp
         and "ind.setGroundDrive(" in vsp),
        ("pilot reads the physics state read-only (lastState) and writes the override", "ind.lastState()" in pilots and "ind.setGroundDrive(" in pilots
         and "VsPhysics.wheelControllerIfPresent(ship)" in pilots),
        ("core broken → park; unload → forget only", "GroundDriveOverride.park(" in pilots and "coreBroken" in be and "unloading" in be
         and "coreUnloaded" in be),
        ("registry: new id ground_ai_core (block / item / BE) registered from RadarAddonMod", 'ID = "ground_ai_core"' in reg
         and "BLOCKS.register(ID" in reg and "ITEMS.register(ID" in reg and "BES.register(ID" in reg and "GroundCoreRegistry.register(bus)" in mod),
        ("block: horizontal FACING = front, server-only top-level ticker", "HorizontalDirectionalBlock" in blk and "GroundCoreTicker.INSTANCE" in blk
         and "level.isClientSide" in blk),
        ("tick path has no lambdas / method refs", all("->" not in t and "::" not in t for t in tick_files)),
        ("resources: blockstate / models / 3 textures / loot table", all((res / p).is_file() for p in (
            "assets/radaraddon/blockstates/ground_ai_core.json", "assets/radaraddon/models/block/ground_ai_core.json",
            "assets/radaraddon/models/item/ground_ai_core.json", "assets/radaraddon/textures/block/ground_ai_core_top.png",
            "assets/radaraddon/textures/block/ground_ai_core_side.png", "assets/radaraddon/textures/block/ground_ai_core_front.png",
            "data/radaraddon/loot_tables/blocks/ground_ai_core.json"))),
        ("lang en/zh: name + tooltip", lang_ok),
        ("OP command: permission 2, goto / stop / status only (no item commands)", "s.hasPermission(2)" in cmds
         and all(w in cmds for w in ('"goto"', '"stop"', '"status"'))
         and not re.search(r"give|ItemStack|addItem|getInventory", cmds)),
        ("pure ground classes import only java.* and vehicle.wheel", pure_ok),
        ("no main-channel packets from the ground AI", all("RadarAddonNetwork" not in rd(p) for p in GROUND.rglob("*.java"))),
        ("PL-007 section 6 names the block id ground_ai_core (GV-1 registered)", "ground_ai_core" in plan.split("## 6", 1)[1].split("## 7", 1)[0]),
    ]
    return [(ok, "static", name) for name, ok in checks]


# ---------- 编译 / 运行 ----------
def compile_and_run(javac, java, folder, mode, only=None, sources=None):
    srcs = sources or {}
    files = []
    for n in PURE_WHEEL:
        files.append(srcs.get(f"wheel/{n}", WHEEL / f"{n}.java"))
    for n in PURE_GROUND:
        files.append(srcs.get(f"ground/{n}", GROUND / f"{n}.java"))
    for n in PURE_CREW:
        files.append(srcs.get(f"crew/{n}", CREW / f"{n}.java"))
    files.append(HULL)
    files.append(CAR_HULL)
    files.append(BENCH)
    out_dir = Path(folder) / "classes"
    out_dir.mkdir(parents=True, exist_ok=True)
    subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out_dir), *map(str, files)], check=True, capture_output=True, text=True)
    cmd = [java, "-cp", str(out_dir), "com.yourname.radaraddon.ai.ground.GroundBench", mode] + ([only] if only else [])
    out = subprocess.run(cmd, check=True, capture_output=True, text=True).stdout
    nested = [c.name for c in (out_dir / "com/yourname/radaraddon").rglob("*$*.class") if not c.name.startswith("GroundBench")]
    return out, nested


def parse(out):
    metrics, ident = {}, {}
    for line in out.splitlines():
        p = line.split()
        if len(p) == 4 and p[0] == "M":
            metrics.setdefault(p[1], {})[p[2]] = float(p[3])
        elif len(p) == 3 and p[0] == "I":
            ident[p[1]] = float(p[2])
    return metrics, ident


# 变异：(名字, 文件键, 原文, 改成, 跑哪些场景 / 基线, 期望失败的门的 (场景, 指标))
MUTANTS = [
    ("航向误差符号反了", "ground/GroundDriver", "double w = Double.isNaN(omegaFF) ? K_HEADING * err : omegaFF;",
     "double w = Double.isNaN(omegaFF) ? -K_HEADING * err : omegaFF;", "scenarios", "diag,corner", [("diag", "arrived"), ("corner", "arrived")]),
    ("不按停车距离减速", "ground/GroundDriver", "vCmd = Math.min(vMax, Math.max(CREEP, vStop));", "vCmd = vMax;", "scenarios", "fast_stop,flat",
     [("fast_stop", "overshoot"), ("flat", "overshoot")]),
    ("关掉卡住判定 / 脱困", "ground/GroundDriver", "private boolean stuckNow() {", "private boolean stuckNow() {\n\t\tif (slowTime >= 0) return false;", "scenarios",
     "stump,step2", [("stump", "attempts"), ("step2", "stuck")]),
    ("忽略心跳", "ground/GroundDriver", "!(intentAge <= HEARTBEAT_SECONDS)", "false", "scenarios", "heartbeat", [("heartbeat", "endStatus")]),
    ("两侧均值不贴实际速度（差速饱和）", "ground/GroundDriver", "return clamp(mean, s.speed() - RAMP, s.speed() + RAMP);", "return mean;", "scenarios",
     "launch_turn,slalom", [("launch_turn", "xtrack"), ("slalom", "xtrack"), ("launch_turn", "time"), ("slalom", "time")]),
    ("不用刹车减速", "ground/GroundDriver", "return b < BRAKE_MIN ? 0.0 : b;", "return 0.0;", "scenarios",
     "fast_stop,slope_down,heartbeat", [("fast_stop", "overshoot"), ("slope_down", "downLate"), ("heartbeat", "stopT")]),
    ("没有原地转向", "ground/GroundDriver", "Math.abs(err) > PIVOT_ENTER)) {", "Math.abs(err) > 99)) {", "scenarios", "alley_uturn",
     [("alley_uturn", "wall"), ("alley_uturn", "arrived"), ("alley_uturn", "time")]),
    ("刹车不设下限（一丁点刹车 = 不驱动）", "ground/GroundDriver", "return b < BRAKE_MIN ? 0.0 : b;", "return b;", "scenarios", "slalom,corner,fast_stop",
     [("slalom", "overshoot"), ("slalom", "err"), ("slalom", "time"), ("corner", "time"), ("corner", "err"), ("fast_stop", "err"), ("fast_stop", "overshoot")]),
    ("车轮不读覆盖（= 改前的 WheelBlockEntityBase）", "wheel/GroundDriveOverride", "if (o == null || !appliesTo(kind) || anchorShip == null || forwardShip == null) {",
     "if (o == null || o != null || !appliesTo(kind) || anchorShip == null || forwardShip == null) {", "scenarios", "flat,behind",
     [("flat", "arrived"), ("behind", "arrived")]),
    ("覆盖不看新鲜度", "wheel/GroundDriveOverride", "return age >= 0 && age <= FRESH_TICKS;", "return true;", "baseline", None,
     [("baseline", "diffStale")]),
    ("覆盖左右侧反了", "wheel/GroundDriveOverride", "return lat > 0.05 ? 1 : lat < -0.05 ? -1 : 0;", "return lat > 0.05 ? -1 : lat < -0.05 ? 1 : 0;",
     "baseline", None, [("baseline", "sideOk")]),
    ("无覆盖时丢了随动角", "wheel/GroundDriveOverride",
     "if (o == null || !appliesTo(kind) || anchorShip == null || forwardShip == null) {\n\t\t\treturn new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track);",
     "if (o == null || !appliesTo(kind) || anchorShip == null || forwardShip == null) {\n\t\t\treturn new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, Double.NaN, track);",
     "baseline", None, [("baseline", "diffNull")]),
    ("CREW-P2：车组覆盖也带 AI_DRIVE（不吃 RB-1）", "wheel/GroundDriveOverride", "return ai ? track | WheelCommand.AI_DRIVE : track;",
     "return track | WheelCommand.AI_DRIVE;", "baseline", None, [("baseline", "crewManualRb1")]),
    ("CREW-P2：AI 覆盖丢了 AI_DRIVE", "wheel/GroundDriveOverride", "return ai ? track | WheelCommand.AI_DRIVE : track;",
     "return track;", "baseline", None, [("baseline", "crewManualRb1")]),
    ("非履带也吃覆盖", "wheel/GroundDriveOverride", "return kind != null && kind.isTrack();", "return kind != null;", "baseline", None,
     [("baseline", "diffGear")]),
    # ---- GV-10 汽车（验收 2 / 3）----
    ("轮胎不读汽车覆盖（= GV-10 之前：车不动）", "wheel/GroundDriveOverride",
     "if (o != null && kind != null && (kind.isTire() || crewRoadWheel(o, kind)) && (o.car() || o.parking) && anchorShip != null && forwardShip != null) {",
     "if (o == null && o != null) {", "car", "car_flat,car_behind,car_corner90", [("car_flat", "arrived"), ("car_behind", "arrived"), ("car_corner90", "arrived")]),
    ("汽车转向号反", "wheel/GroundDriveOverride", "return new WheelCommand(o.brake, sgn * o.steer, deployed,", "return new WheelCommand(o.brake, -sgn * o.steer, deployed,",
     "car", "car_diag,car_corner90,car_baseline", [("car_diag", "arrived"), ("car_diag", "time"), ("car_corner90", "arrived"), ("car_corner90", "time"),
                                                  ("car_baseline", "tireOk")]),
    ("后轮也转（求解器转向掩码）", "wheel/WheelVehicleSolver", "m[i] = base >= 0.75 && longs[i] - rear >= 0.6 * base;", "m[i] = base >= 0.75;",
     "car", "car_baseline", [("car_baseline", "rearNoSteer")]),
    ("倒车转向不反号", "ground/GroundDriver", "return m.steerCmd(w / v, Math.abs(s.speed()));", "return m.steerCmd(w / Math.abs(v), Math.abs(s.speed()));",
     "car", "car_near_behind,car_tight", [("car_near_behind", "arrived"), ("car_near_behind", "err"), ("car_near_behind", "time"),
                                         ("car_tight", "arrived"), ("car_tight", "err"), ("car_tight", "time")]),
    ("汽车也原地转向", "ground/GroundDriver", "if (!car && !Double.isNaN(hDes) && (pivoting", "if (!Double.isNaN(hDes) && (pivoting",
     "car", "car_behind,car_diag", [("car_behind", "pivots"), ("car_diag", "pivots")]),
    ("锁死差速（轮胎两侧同速）", "wheel/GroundDriveOverride", "double sgn = Math.signum(align), v = side > 0 ? o.right : side < 0 ? o.left : 0.5 * (o.left + o.right);",
     "double sgn = Math.signum(align), v = 0.5 * (o.left + o.right);", "car", "car_behind,car_corner90,car_tight",
     [("car_behind", "time"), ("car_corner90", "time"), ("car_tight", "time"), ("car_behind", "arrived"), ("car_corner90", "arrived"), ("car_tight", "arrived")]),
]


def run_mutant(javac, java, mut):
    name, key, old, new, mode, only, expect = mut
    path = (WHEEL if key.startswith("wheel/") else GROUND) / (key.split("/", 1)[1] + ".java")
    text = path.read_text(encoding="utf-8")
    if text.count(old) != 1:
        return False, f"mutation anchor not found once ({text.count(old)})"
    with tempfile.TemporaryDirectory(prefix="radar-ground-mut-") as folder:
        mf = Path(folder) / path.name
        mf.write_text(text.replace(old, new), encoding="utf-8")
        try:
            out, _ = compile_and_run(javac, java, folder, mode, only, {key: mf})
        except subprocess.CalledProcessError as e:
            return True, "compile/run failed (counts as caught)"
    metrics, _ = parse(out)
    gates = [g for g in (CAR_GATES if mode == "car" else GATES) if (g[0], g[1]) in expect]
    _, fails = check(metrics, gates)
    return bool(fails), "; ".join(fails[:3]) if fails else "NOT CAUGHT: " + ", ".join(f"{s}.{k}={metrics.get(s, {}).get(k)}" for s, k in expect)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--identify", action="store_true", help="打印辨识出来的模型表（Java 字面量）")
    ap.add_argument("--write", action="store_true", help="把辨识结果写进 GroundModel.java 的 GENERATED 段")
    ap.add_argument("--no-mutants", action="store_true")
    ap.add_argument("--car", action="store_true", help="GV-10：配 --identify / --write 时只辨识汽车台、改写 IFV_W 段")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    model_path = GROUND / "GroundModel.java"
    # GV-10 汽车台（轮式步战车）：单独跑一趟（辨识键与履带台同名）
    with tempfile.TemporaryDirectory(prefix="radar-ground-car-") as folder:
        cout, _ = compile_and_run(javac, java, folder, "car")
    if "DONE" not in cout:
        print(cout)
        print("FAILED: car bench did not finish")
        sys.exit(1)
    cmetrics, cident = parse(cout)
    ctable, cnotes = car_model_from(cident)
    if args.car and (args.identify or args.write):
        print(java_literal_car(ctable))
        print("notes:", {k: round(v, 3) for k, v in cnotes.items()})
        if args.write:
            text = model_path.read_text(encoding="utf-8")
            head, rest = text.split(CAR_BEGIN, 1)
            _, tail = rest.split(CAR_END, 1)
            model_path.write_text(head + CAR_BEGIN + java_literal_car(ctable) + CAR_END + tail, encoding="utf-8")
            print("wrote", model_path)
        return
    with tempfile.TemporaryDirectory(prefix="radar-ground-") as folder:
        out, nested = compile_and_run(javac, java, folder, "all")
    if "DONE" not in out:
        print(out)
        print("FAILED: bench did not finish")
        sys.exit(1)
    metrics, ident = parse(out)
    table, notes = model_from(ident)
    if args.identify or args.write:
        print(java_literal(table))
        print("notes:", {k: round(v, 3) for k, v in notes.items()})
    if args.write:
        text = model_path.read_text(encoding="utf-8")
        head, rest = text.split("// GENERATED BEGIN (tools/ai/test_ground_ai.py --identify --write)\n", 1)
        _, tail = rest.split("\t// GENERATED END", 1)
        model_path.write_text(head + "// GENERATED BEGIN (tools/ai/test_ground_ai.py --identify --write)\n" + java_literal(table)
                              + "\t// GENERATED END" + tail, encoding="utf-8")
        print("wrote", model_path)
        return
    rows, fails = check(metrics, GATES)
    for key, op, thr, label in IDENT_GATES:
        v = ident.get(key)
        ok = v is not None and (v >= thr if op == ">=" else v <= thr)
        rows.append((ok, "identify", key, f"{v}", label))
        if not ok:
            fails.append(f"identify.{key}: {v} ({label})")
    bad = compare_model(parse_java_model(model_path.read_text(encoding="utf-8")), table)
    rows.append((not bad, "identify", "table", "", "GroundModel.T72 与重新辨识一致（改求解器后跑 --write 重生成）" + ("; " + "; ".join(bad[:4]) if bad else "")))
    if bad:
        fails.append("identify: GroundModel.T72 differs from the identification: " + "; ".join(bad[:4]))
    # ---- GV-10 汽车台 ----
    crows, cfails = check(cmetrics, CAR_GATES)
    rows += crows
    fails += cfails
    for key, op, thr, label in CAR_IDENT_GATES:
        v = cident.get(key)
        ok = v is not None and (v >= thr if op == ">=" else v <= thr)
        rows.append((ok, "car_identify", key, f"{v}", label))
        if not ok:
            fails.append(f"car_identify.{key}: {v} ({label})")
    cbad = compare_model(parse_java_car(model_path.read_text(encoding="utf-8")), ctable)
    rows.append((not cbad, "car_identify", "table", "", "GroundModel.IFV_W 与汽车台重新辨识一致（--car --write 重生成）" + ("; " + "; ".join(cbad[:4]) if cbad else "")))
    if cbad:
        fails.append("car_identify: GroundModel.IFV_W differs: " + "; ".join(cbad[:4]))
    rows.append((ctable["radius"][1] < 12.0, "car_identify", "turnRadius2", f"{ctable['radius'][1]}",
                 "2 m/s 满舵转弯半径 < 12 m（电子差速；锁死差速器时约 17 m）"))
    if not ctable["radius"][1] < 12.0:
        fails.append(f"car turn radius at 2 m/s {ctable['radius'][1]}")
    n_scen = len([s for s in metrics if s not in ("baseline", "perf")])
    rows.append((n_scen >= 12, "scenarios", "count", str(n_scen), "场景 ≥ 12"))
    stuck_rate = sum(metrics[s].get("stuck", 0) for s in ARRIVE) / len(ARRIVE)
    rows.append((stuck_rate == 0, "scenarios", "stuckRate", f"{stuck_rate:.3f}", "卡住率（该到点的场景里上报 STUCK 的比例）= 0"))
    if stuck_rate:
        fails.append(f"stuck rate {stuck_rate}")
    rows.append((not nested, "static", "nested", " ".join(nested), "纯类无嵌套类（顶层类约束）"))
    if nested:
        fails.append("nested classes " + " ".join(nested))
    for ok, scen, name in static_checks():
        rows.append((ok, scen, "wiring", "", name))
        if not ok:
            fails.append(f"static: {name}")
    if not args.no_mutants:
        for mut in MUTANTS:
            caught, why = run_mutant(javac, java, mut)
            rows.append((caught, "mutant", mut[0], "", why))
            if not caught:
                fails.append(f"mutant not caught: {mut[0]}: {why}")
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:12s} {key:18s} {shown:26s} {label}")
    if args.verbose:
        print("--- car model ---")
        print(java_literal_car(ctable))
        print("notes:", {k: round(v, 3) for k, v in cnotes.items()})
        for sc in sorted(cmetrics):
            print(sc, " ".join(f"{k}={v:.4g}" for k, v in sorted(cmetrics[sc].items())))
        print("--- model ---")
        print(java_literal(table))
        print("notes:", {k: round(v, 3) for k, v in notes.items()})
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
