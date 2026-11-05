#!/usr/bin/env python3
"""GV-15：程序生成地面 AI 步战车车体蓝图（履带 + 车顶重型机炮遥控武器站），离线校验。

用法（仓库根目录）：
  python tools/ai/ifv_blueprint.py gen      # 写 src/main/resources/data/radaraddon/ground_blueprints/ifv.nbt
  python tools/ai/ifv_blueprint.py check    # 只校验仓库里的 ifv.nbt（test_ground_blueprint.py 也调用它）

坐标同 ground_blueprint.py（车体系 r 右、u 层、f 前；结构文件 x = 2 - r、y = u、z = f + 4；车头 = 南 +z）。
- 履带：与 T-72 同两排 7 格重型履带（r = ±2，f = -3..3），GV-1 驾驶表沿用 GroundModel.T72（同履带、车更轻，偏保守）。
- 车体层 u=0：r -1..1、f -3..3，前两排楔形（台阶 + 半砖），核心在 (1,0,0) 朝南。
- 车顶 u=1：r -1..1、f -3..1，正中 (0,1,0) 是重型机炮遥控武器站（朝南，BE：GunAmmo 100、HeatAmmo 8、近炸开）。
- gv 元数据 v1：kind "rcws"；tel = 武器站正下方的车体格（放置原点规则同 T-72：车体层离地一格）；mount = 武器站；无胶、无俯角表。
"""
from __future__ import annotations

import argparse
import copy
import math
import struct
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ground_blueprint as gb  # noqa: E402
import jar_ai_blueprint as jb  # noqa: E402

REPO = gb.REPO
NBT_REL = Path("src/main/resources/data/radaraddon/ground_blueprints/ifv.nbt")
STATION_ID = "radaraddon:heavycannonweaponstation"
ROOF_ID = "minecraft:green_concrete"
STATION = (0, 1, 0)
TEL = (0, 0, 0)
CORE = (1, 0, 0)
# RcwsStationBlockEntity: CANNON_BOX 100, HEAT_CAP 8；HE 近炸对步兵
STATION_NBT = {"GunAmmo": 100, "HeatAmmo": 8, "Prox": True}
PITCH_MIN, PITCH_MAX = -60.0, 60.0
# GV-16（用户 11-03："他根本没TAOV的方块所以走不了TAOV的ai"）：同 T-72 走 TAOV 池船——蓝图里放 TAOV 的 ai_schematic（蓝图原点）
# + ai_manager（血条 / 回池 / 队伍），导出 TAOV 格式蓝图打进 jar（ai_schematics/default-IFV*.nbt + 生成池行），由 TAOV API 刷出、GV 接管驾驶。
AI_SCHEM_ID, AI_MANAGER_ID = gb.SCHEMATIC_ID, gb.MANAGER_ID
TAOV_NS, TAOV_NAME, W_TAOV_NAME = "default", "IFV", "IFVW"
SCHEM_POS, MANAGER_POS = (-1, 0, -3), (1, 0, -3)     # 履带版：车体层后排（同 T-72 的位置）
T72_TAOV = Path("src/main/resources/data/radaraddon/ai_schematics/default-T72.nbt")


def schem_nbt(name):
    """ai_schematic 方块实体（TAOV 存蓝图时写的同款：方块是 taov_core，方块实体类型是 vscontrolcraft）。"""
    return {"id": "vscontrolcraft:ai_schematic", "saveloads": {"name": {"value": name}, "namespace": {"value": TAOV_NS}}}


def taov_blocks(b, at, schem, manager, name):
    """在 at 格放 TAOV 方块就返回 True（ai_schematic 带名字；ai_manager 的设定在导出 TAOV 蓝图时照 T-72 的抄）。"""
    if at == schem:
        b.append(gb.Block(*at, AI_SCHEM_ID, {"facing": "north"}, schem_nbt(name)))
        return True
    if at == manager:
        b.append(gb.Block(*at, AI_MANAGER_ID, {"facing": "north"}))
        return True
    return False


def build_model():
    b = []
    b += gb.track_row(2, "right")
    b += gb.track_row(-2, "left")
    for r in (-1, 0, 1):
        b.append(gb.Block(r, 0, 3, gb.GLACIS_SLAB, {"type": "bottom", "waterlogged": "false"}))
        b.append(gb.Block(r, 0, 2, gb.GLACIS_STAIRS, {"facing": "north", "half": "bottom", "shape": "straight", "waterlogged": "false"}))
        for f in range(-3, 2):
            if (r, 0, f) == CORE:
                b.append(gb.Block(r, 0, f, gb.CORE_ID, {"facing": "south"}))
            elif not taov_blocks(b, (r, 0, f), SCHEM_POS, MANAGER_POS, TAOV_NAME):
                b.append(gb.Block(r, 0, f, gb.HULL_ID))
        for f in range(-3, 2):
            if (r, 1, f) == STATION:
                b.append(gb.Block(r, 1, f, STATION_ID, {"facing": "south"}, dict(STATION_NBT), group="mount"))
            else:
                b.append(gb.Block(r, 1, f, ROOF_ID))
    return b


def meta_for(blocks):
    ma, ca = gb.com(blocks)
    return {
        "version": 1, "name": "ifv", "forward": "south", "kind": "rcws",
        "tel": list(gb.to_struct(*TEL)), "mount": list(gb.to_struct(*STATION)), "core": list(gb.to_struct(*CORE)),
        "glue": [], "elevMin": PITCH_MIN, "elevMax": PITCH_MAX, "profileStep": 5, "depression": [],
        "massAllKg": float(ma), "comAll": [float(x) for x in ca],
    }


def check(blocks, meta):
    """[(ok, name, info)] — the layout rules the game's build path and GroundTacTest rely on."""
    rows = []
    at = {b.key(): b for b in blocks}
    st = at.get(STATION)
    rows.append((st is not None and st.name == STATION_ID and st.props.get("facing") == "south", "ifv:station-roof",
                 "车顶正中 (0,1,0) 是重型机炮遥控武器站、朝南"))
    nbt = (st.nbt or {}) if st else {}
    rows.append((nbt.get("GunAmmo") == 100 and nbt.get("HeatAmmo") == 8, "ifv:station-ammo", "出厂 100 发机炮弹 + 8 枚反坦克导弹（已有存档键）"))
    under = at.get(TEL)
    rows.append((under is not None and under.name not in (STATION_ID, "minecraft:air"), "ifv:station-supported", "武器站正下方是车体（tel 格）"))
    core = at.get(CORE)
    rows.append((core is not None and core.name == gb.CORE_ID and core.props.get("facing") == "south", "ifv:core-south", "地面 AI 核心在车体层、朝南"))
    ok_tracks = True
    for r, side in ((2, "right"), (-2, "left")):
        row = sorted((b for b in blocks if b.name == gb.TRACK_ID and b.r == r), key=lambda b: b.f)
        ok_tracks &= [b.f for b in row] == list(range(-3, 4)) and all(b.props.get("side") == side and b.props.get("facing") == "south" for b in row)
        ok_tracks &= all(b.u == 0 for b in row)
    rows.append((ok_tracks, "ifv:tracks", "两排 7 格重型履带（同 T-72，r = ±2，f -3..3，朝南，侧别对）"))
    rows.append((len(at) == len(blocks), "ifv:no-overlap", "没有两块占同一格"))
    rows.append((sum(1 for b in blocks if b.name == STATION_ID) == 1 and sum(1 for b in blocks if b.name == gb.CORE_ID) == 1, "ifv:one-each",
                 "武器站、核心各一个"))
    ok_meta = (meta or {}).get("kind") == "rcws" and meta.get("tel") == list(gb.to_struct(*TEL)) and meta.get("mount") == list(gb.to_struct(*STATION)) \
        and meta.get("core") == list(gb.to_struct(*CORE)) and meta.get("version") == 1 and meta.get("forward") == "south" and meta.get("glue") == []
    rows.append((ok_meta, "ifv:meta", "gv v1：kind rcws、tel = 武器站下的车体格、mount = 武器站、无胶"))
    return rows


# ---------------- 轮式 6×6 ACV 风格（用户 11-03：「ifv用我们的那个中型轮子」「一边3个」「丑了点 你可以用copycat的伪装方块细化 反正参考现实装备ACV装甲车就行」）----------------
# CT-1 中号轮胎（CarTireBlock / WheelKind.TIRE_MEDIUM，卡 2026-10-28-car-tires）：方块 = 车身边缘的轮边驱动单元，facing = 车头、
# side = 左 / 右；轮胎挂在外侧：轮心外移 18 px、胎宽 12 px、半径 1.0、静载轮心在方块中心高度；外侧一列留空当轮拱；
# 求解器只让前 40% 轴距内的轮子转向（满舵 35°）。
# 外形参考美国海军陆战队 ACV（两栖战车）：船形楔形车首、V 形车底、贯通翼子板（轮拱上沿）、上侧倒角、平顶 + 舱盖、
# 后跳板、车尾两侧喷水推进器；细节用 Copycats+ 伪装方块（形状见 copycat_shapes.py），材质 Steam 'n' Rails 绿色铆接机车钢。
# GV-1 现在只接管履带（GroundDriveOverride.appliesTo）：这辆车 AI 还开不动，要 GV-10。
import copycat_shapes as cs  # noqa: E402

W_NBT_REL = Path("src/main/resources/data/radaraddon/ground_blueprints/ifv_wheeled.nbt")
W_FRAME = (3, -6)                      # 结构原点：r 最大 3（翼子板）、f 最小 -6（后跳板 / 喷水推进器）
TIRE_ID = "radaraddon:car_tire_medium"
TIRE_R, TIRE_W, TIRE_OUT, TIRE_STEER = 1.0, 12.0 / 16.0, 18.0 / 16.0, 35.0
WHEEL_F = (-3, 0, 3)
HULL_MAT = "railways:green_flat_riveted_locometal"
DARK_MAT = "railways:black_flat_riveted_locometal"
W_STATION = (0, 3, 0)
W_TEL = (0, 0, 0)       # 放置原点规则：tel 所在层离地一格 → 必须在车体底层（轮底和履带一样在方块下 0.5 m）
W_CORE = (1, 0, 0)
W_HATCHES = ((-1, 3, 3), (1, 3, 2), (-1, 3, -3), (1, 3, -3))   # 驾驶员、车长、两个载员舱盖
W_ANTENNAS = ((-1, 3, -5), (1, 3, -5))
W_SCHEM_POS, W_MANAGER_POS = (-1, 0, 3), (1, 0, 3)   # 轮式：车体层前隔舱（TAOV 方块）
# GV-10：轮胎方块的"加速度"设定（WheelAccel，玩家潜行右键同一档位 0.5..6）：141 t 车默认 2 m/s² 爬不上 15° 坡；4 只上得了三格升一格的
# 台阶坡（18.4°），全局寻路按 T-72 走两格升一格（26.6°）的坡 → 出厂顶档 6
TIRE_ACCEL = 6.0
TIRE_NBT = {"WheelAccel": TIRE_ACCEL}
ANTENNA_ID = "minecraft:lightning_rod"
STATION_MODEL = Path("src/main/resources/assets/radaraddon/models/custom/zhong_xing_ji_pao_wu_qi_zhan_.json")


def tire_side(r):
    return "right" if r > 0 else "left"


def out_dir(r):
    """车头朝南：右（+r）= 西。"""
    return "west" if r > 0 else "east"


def in_dir(r):
    return "east" if r > 0 else "west"


def cc(r, u, f, kind, props, mat=HULL_MAT):
    p = dict(props)
    p["waterlogged"] = "false"
    return gb.Block(r, u, f, "copycats:copycat_" + kind, p, cs.copycat_nbt(mat))


def build_wheeled():
    b = []
    hull = lambda r, u, f: b.append(gb.Block(r, u, f, HULL_MAT))  # noqa: E731
    # u=0 车体底层：中间三列（载员舱下面掏空，留 tel / 核心），两侧轮胎 / 前轮轮拱 / V 形底倒角；
    # GV-10 越障：前后轮外侧不留低于 1.25 m 的车体（台阶先碰轮子）——f 4 / -4 是只占上半格的斜楔（底面 1.0 → 1.5 m），f ±5 底层不放
    for f in range(-4, 5):
        for r in (-1, 0, 1):
            if (r, 0, f) == W_CORE:
                b.append(gb.Block(r, 0, f, gb.CORE_ID, {"facing": "south"}))
            elif f == 4:
                b.append(cc(r, 0, f, "slope_layer", {"facing": "north", "half": "top", "layers": "2"}))
            elif f == -4:
                b.append(cc(r, 0, f, "slope_layer", {"facing": "south", "half": "top", "layers": "2"}))
            elif taov_blocks(b, (r, 0, f), W_SCHEM_POS, W_MANAGER_POS, W_TAOV_NAME):
                pass
            elif (r, 0, f) == W_TEL or f == 3 or abs(r) == 1 and f == 2:
                hull(r, 0, f)
        for r in (-2, 2):
            if f in WHEEL_F:
                b.append(gb.Block(r, 0, f, TIRE_ID, {"facing": "south", "side": tire_side(r)}, dict(TIRE_NBT)))
            elif f == 2:               # 前轮满舵胎角扫到离方块外侧面 4.1 px：外侧 6 px 留空（轮拱凹槽）
                b.append(cc(r, 0, f, "layer", {"facing": out_dir(r), "layers": "5"}))
            elif f in (-2, -1, 1):     # V 形底：下沿朝外斜上去（f ±4 是前后轮拱口，空）
                b.append(cc(r, 0, f, "slope", {"facing": in_dir(r), "half": "top"}))
    for r in range(-2, 3):
        b.append(cc(r, 1, 5, "slope", {"facing": "north", "half": "bottom"}))     # 车首楔：底面平在 1.5 m
        if abs(r) < 2:
            b.append(cc(r, 2, 4, "slope", {"facing": "north", "half": "bottom"}))     # 首上装甲 45°
        else:                          # 两角压低到 0.5 格：接上侧倒角的外沿高度，角上不翘起来
            b.append(cc(r, 2, 4, "slope_layer", {"facing": "north", "half": "bottom", "layers": "2"}))
    # u=1 侧壁：两侧整列（前轮处凹槽），中间载员舱掏空，前隔舱 / 后跳板墙实心；外侧一列贯通翼子板（轮拱上沿，2 px 顶板）
    for f in range(-5, 5):
        for r in (-2, 2):
            if f in (2, 3, 4):
                b.append(cc(r, 1, f, "layer", {"facing": out_dir(r), "layers": "6"}))
            else:
                hull(r, 1, f)
        for r in (-1, 0, 1):
            if f in (-5, 3, 4):
                hull(r, 1, f)
        if -4 <= f <= 4:
            for r in (-3, 3):
                b.append(cc(r, 1, f, "layer", {"facing": "down", "layers": "1"}))
    # u=2 车顶层：中间平顶，两侧上沿倒角（外侧 0.5 格竖壁再斜上去）
    for f in range(-5, 4):
        for r in (-1, 0, 1):
            hull(r, 2, f)
        for r in (-2, 2):
            b.append(cc(r, 2, f, "slope_layer", {"facing": in_dir(r), "half": "bottom", "layers": "6"}))
    # 车尾：后跳板（贴在后墙外 2 px 的板）、两侧喷水推进器（都在 1.5 m 以上，倒车上台阶不顶）
    for r in (-1, 0, 1):
        b.append(cc(r, 1, -6, "layer", {"facing": "north", "layers": "1"}))
    for r in (-2, 2):
        b.append(cc(r, 1, -6, "beam", {"axis": "z"}, DARK_MAT))
    # u=3 车顶：武器站 + 舱盖
    b.append(gb.Block(*W_STATION, STATION_ID, {"facing": "south"}, dict(STATION_NBT), group="mount"))
    for p in W_HATCHES:
        b.append(cc(*p, "trapdoor", {"facing": "south", "half": "bottom", "open": "false", "powered": "false"}))
    for p in W_ANTENNAS:               # 车尾两根鞭状天线（避雷针当天线杆）
        b.append(gb.Block(*p, ANTENNA_ID, {"facing": "up", "powered": "false", "waterlogged": "false"}))
    return b


def wheeled_meta(blocks):
    ma, ca = gb.com(blocks)
    ts = lambda p: list(gb.to_struct(*p, frame=W_FRAME))  # noqa: E731
    return {
        "version": 1, "name": "ifv_wheeled", "forward": "south", "kind": "rcws", "drive": "tire_m", "frame": list(W_FRAME),
        "tel": ts(W_TEL), "mount": ts(W_STATION), "core": ts(W_CORE),
        "glue": [], "elevMin": PITCH_MIN, "elevMax": PITCH_MAX, "profileStep": 5, "depression": [],
        "massAllKg": float(ma), "comAll": [float(x) for x in ca],
    }


def block_polys(b):
    """方块外形（车体系凸多面体）；武器站另画。"""
    if b.name.startswith("copycats:") or b.name.endswith("_trapdoor"):
        return [cs.to_vehicle(p, b.r, b.u, b.f, gb.GROUND_CLEAR) for p in cs.polys(b.name, b.props)]
    if b.name == STATION_ID:
        return []
    if b.name == ANTENNA_ID:           # 避雷针：2 px 杆 + 顶上 4 px 头
        return [cs.to_vehicle(cs.box(7 / 16, 0, 7 / 16, 9 / 16, 12 / 16, 9 / 16), b.r, b.u, b.f, gb.GROUND_CLEAR),
                cs.to_vehicle(cs.box(6 / 16, 12 / 16, 6 / 16, 10 / 16, 1, 10 / 16), b.r, b.u, b.f, gb.GROUND_CLEAR)]
    return [(gb.box_corners(s), [list(x) for x in cs.BOX_FACES]) for s in gb.shapes(b)]


def material_of(b):
    if b.nbt and isinstance(b.nbt.get("Material"), dict):
        return b.nbt["Material"].get("Name", b.name)
    return b.name


def wheel_center(b):
    """轮心（车体系米制 r、h、f）：方块中心高度，往外侧移 18 px。"""
    side = 1.0 if b.props.get("side") == "right" else -1.0
    return (b.r + side * TIRE_OUT, gb.GROUND_CLEAR + b.u + 0.5, float(b.f))


def steering(tires):
    """同 WheelVehicleSolver.steerableMask：前 40% 轴距内的轮胎转向。"""
    fs = [t.f for t in tires]
    rear, base = min(fs), max(fs) - min(fs)
    return {t.key(): base >= 0.75 and t.f - rear >= 0.6 * base for t in tires}


def wheel_points(c, steer_deg, n_rho=5, n_th=24, n_w=3):
    """轮胎（圆柱）里的采样点，绕过轮心的竖直线转 steer_deg。"""
    out = []
    a = math.radians(steer_deg)
    for i in range(1, n_rho + 1):
        rho = TIRE_R * i / n_rho
        for k in range(n_th):
            th = 2.0 * math.pi * k / n_th
            df, dh = rho * math.cos(th), rho * math.sin(th)
            for j in range(n_w):
                dr = TIRE_W * (j / (n_w - 1) - 0.5)
                out.append((c[0] + dr * math.cos(a) + df * math.sin(a), c[1] + dh, c[2] - dr * math.sin(a) + df * math.cos(a)))
    return out


def station_elements():
    """武器站方块模型的长方体（模型 px，已含元素自身旋转）：[(8 角), ...]。"""
    import json
    m = json.loads((REPO / STATION_MODEL).read_text(encoding="utf-8"))
    out = []
    for e in m.get("elements", []):
        (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
        pts = [(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
        rot = e.get("rotation")
        if rot and rot.get("angle", 0):
            a = math.radians(rot["angle"])
            ox, oy, oz = rot.get("origin", (8, 8, 8))
            ca, sa = math.cos(a), math.sin(a)
            res = []
            for x, y, z in pts:
                x, y, z = x - ox, y - oy, z - oz
                if rot["axis"] == "x":
                    y, z = y * ca - z * sa, y * sa + z * ca
                elif rot["axis"] == "y":
                    x, z = x * ca + z * sa, -x * sa + z * ca
                else:
                    x, y = x * ca - y * sa, x * sa + y * ca
                res.append((x + ox, y + oy, z + oz))
            pts = res
        out.append(pts)
    return out


def station_solids(st, az):
    """模型 px → 车体系：模型 −Z 是炮口（朝北的模型，方块状态转到车头），+X 是右；az 从车头往右转。"""
    a = math.radians(az)
    h0 = gb.GROUND_CLEAR + st.u
    out = []
    for pts in station_elements():
        res = []
        for x, y, z in pts:
            r, f = (x - 8.0) / 16.0, -(z - 8.0) / 16.0
            res.append((st.r + r * math.cos(a) + f * math.sin(a), h0 + y / 16.0, st.f - r * math.sin(a) + f * math.cos(a)))
        out.append(res)
    return out


def check_wheeled(blocks, meta):
    rows = []
    at = {b.key(): b for b in blocks}
    st = at.get(W_STATION)
    rows.append((st is not None and st.name == STATION_ID and st.props.get("facing") == "south", "ifvw:station-roof",
                 "车顶 (0,3,0) 是重型机炮遥控武器站、朝南"))
    nbt = (st.nbt or {}) if st else {}
    rows.append((nbt.get("GunAmmo") == 100 and nbt.get("HeatAmmo") == 8, "ifvw:station-ammo", "出厂 100 发机炮弹 + 8 枚导弹"))
    under = at.get((W_STATION[0], W_STATION[1] - 1, W_STATION[2]))
    rows.append((under is not None and under.name == HULL_MAT, "ifvw:station-supported", "武器站正下方是整格车顶"))
    core = at.get(W_CORE)
    tel = at.get(W_TEL)
    rows.append((core is not None and core.name == gb.CORE_ID and core.props.get("facing") == "south" and tel is not None and tel.name == HULL_MAT,
                 "ifvw:core-tel", "核心在车体底层朝南；tel 格（底层中心）是整格车体"))
    tires = sorted((b for b in blocks if b.name == TIRE_ID), key=lambda b: (b.r, b.f))
    ok = len(tires) == 6 and all(b.u == 0 and abs(b.r) == 2 and b.f in WHEEL_F and b.props.get("facing") == "south"
                                 and b.props.get("side") == tire_side(b.r) for b in tires)
    ok &= sorted((b.r, b.f) for b in tires) == sorted((r, f) for r in (-2, 2) for f in WHEEL_F)
    rows.append((ok, "ifvw:tires", "6 个中号轮胎：一边 3 个（r = ±2，f -3 / 0 / 3），朝南，右侧 side=right、左侧 side=left"))
    rows.append((all((t.nbt or {}).get("WheelAccel") == TIRE_ACCEL for t in tires) and len(tires) == 6, "ifvw:tire-accel",
                 f"轮胎出厂加速度设定 {TIRE_ACCEL} m/s²（WheelAccel 顶档；141 t 默认 2 爬不上 15° 坡）"))
    lows = [(p[1], p[2]) for b in blocks if b.name != TIRE_ID for poly in block_polys(b) for p in poly[0]]
    front = max(t.f for t in tires) + TIRE_R
    rear = min(t.f for t in tires) - TIRE_R
    ahead = min((h for h, f in lows if f > front + 1e-6), default=9.0)
    behind = min((h for h, f in lows if f < rear - 1e-6), default=9.0)
    at_front = min((h for h, f in lows if f >= front - 1e-6), default=9.0)
    rows.append((ahead >= 1.25 - 1e-6 and behind >= 1.25 - 1e-6 and at_front >= 1.0 - 1e-6, "ifvw:step-clear",
                 f"前轮前沿外 / 后轮后沿外的车体都在 1.25 m 以上（前 {ahead:.2f}、后 {behind:.2f} m）：1 格台阶先碰轮子"))
    cc_ok = all(b.nbt and b.nbt.get("id") == "copycats:copycat" and b.nbt.get("EnableCT") in (True, 1) and isinstance(b.nbt.get("Material"), dict)
                and isinstance(b.nbt.get("Item"), dict) and b.nbt["Item"].get("id") == b.nbt["Material"].get("Name") and b.nbt["Item"].get("Count") in (True, 1)
                and b.props.get("waterlogged") == "false" for b in blocks if b.name.startswith("copycats:"))
    kinds = sorted({b.name for b in blocks if b.name.startswith("copycats:")})
    known = {"copycats:copycat_" + k for k in ("slope", "slope_layer", "layer", "beam", "trapdoor")}
    rows.append((cc_ok and set(kinds) <= known, "ifvw:copycat-nbt", f"伪装方块 {len(kinds)} 种都是单材质 copycat（Material + 同材质 Item + EnableCT：Create 按 Item 校验材质，缺了变空框）"))
    blocks_polys = [(b, cs.planes(p)) for b in blocks for p in block_polys(b)]
    steer = steering(tires)
    hits = []
    for t in tires:
        c = wheel_center(t)
        angles = range(-int(TIRE_STEER), int(TIRE_STEER) + 1, 5) if steer[t.key()] else (0,)
        for ang in angles:
            for p in wheel_points(c, ang):
                for b, pl in blocks_polys:
                    if b is t:
                        continue          # 自己的机壳按满舵开了轮拱缺口（CT-1）
                    if cs.inside(pl, p):
                        hits.append((t.key(), ang, b.key()))
                        break
    rows.append((not hits, "ifvw:wheel-clear", "轮胎（前轮含 ±35° 满舵扫掠）不碰车上任何方块（按伪装方块真实外形）"
                 + (f"；碰 {sorted(set(h[2] for h in hits))[:4]}" if hits else "")))
    tops = [max(p[1] for p in wheel_points(wheel_center(t), 0)) for t in tires]
    guard = [b for b in blocks if b.name == "copycats:copycat_layer" and b.props.get("facing") == "down" and abs(b.r) == 3]
    gap = min((min(p[1] for p in cs.to_vehicle(cs.polys(g.name, g.props)[0], g.r, g.u, g.f, gb.GROUND_CLEAR)[0]) for g in guard), default=0.0) - max(tops)
    rows.append((len(guard) == 18 and gap >= 0.3, "ifvw:fenders", f"两侧贯通翼子板盖住三个轮（f -4..4），离轮顶 {gap:.2f} m"))
    steered = sorted(t.f for t in tires if steer[t.key()])
    rows.append((steered == [3, 3], "ifvw:front-steer", "按求解器规则只有最前一轴（f 3）转向"))
    bottoms = {round(wheel_center(t)[1] - TIRE_R, 6) for t in tires}
    hull_low = min(min(p[1] for p in poly[0]) for b in blocks if b.name != TIRE_ID for poly in block_polys(b))
    rows.append((bottoms == {0.0} and hull_low >= 0.5 - 1e-9, "ifvw:ground", f"六个轮底同高（同履带：方块下 0.5 m），车底离地 {hull_low:.2f} m"))
    lim = gb.GROUND_CLEAR + st.u + 6.0 / 16.0 if st else 0.0
    sweep = max(math.hypot(p[0] - st.r, p[2] - st.f) for pts in station_solids(st, 0.0) for p in pts if p[1] > lim) if st else 9.0
    near = []
    for b, pl in blocks_polys:
        if b is st:
            continue
        for poly in block_polys(b):
            if max(p[1] for p in poly[0]) > lim and min(math.hypot(p[0] - st.r, p[2] - st.f) for p in poly[0]) < sweep:
                near.append(b.key())
    rows.append((not near, "ifvw:station-sweep", f"武器站转一圈（半径 {sweep:.2f} m）不碰舱盖 / 车体" + (f"；碰 {sorted(set(near))[:4]}" if near else "")))
    rows.append((len(at) == len(blocks), "ifvw:no-overlap", "没有两块占同一格"))
    rows.append((sum(1 for b in blocks if b.name == STATION_ID) == 1 and sum(1 for b in blocks if b.name == gb.CORE_ID) == 1, "ifvw:one-each",
                 "武器站、核心各一个"))
    ts = lambda p: list(gb.to_struct(*p, frame=W_FRAME))  # noqa: E731
    ok_meta = (meta or {}).get("kind") == "rcws" and meta.get("drive") == "tire_m" and meta.get("frame") == list(W_FRAME) \
        and meta.get("tel") == ts(W_TEL) and meta.get("mount") == ts(W_STATION) and meta.get("core") == ts(W_CORE) and meta.get("glue") == []
    xs = [gb.to_struct(b.r, b.u, b.f, frame=W_FRAME) for b in blocks]
    ok_meta &= min(min(p) for p in xs) >= 0
    rows.append((ok_meta, "ifvw:meta", "gv v1：kind rcws、drive tire_m、frame (3,-6)、tel = 车体底层中心、mount = 武器站、无胶；结构坐标都 ≥ 0"))
    return rows


def prism(c, radius, w0, w1, n=16):
    """沿 r 轴的正 n 棱柱（轮胎 / 轮毂）：c = (h, f) 圆心，r 从 w0 到 w1。返回 (顶点, 面表)。"""
    pts = []
    for r in (w0, w1):
        for k in range(n):
            th = 2.0 * math.pi * (k + 0.5) / n
            pts.append((r, c[0] + radius * math.sin(th), c[1] + radius * math.cos(th)))
    faces = [list(range(n)), list(range(2 * n - 1, n - 1, -1))]
    faces += [[k, (k + 1) % n, n + (k + 1) % n, n + k] for k in range(n)]
    return pts, faces


def wheeled_solids(blocks, az=0.0, steer=0.0):
    gb.COLORS.update({HULL_MAT: (90, 106, 54), DARK_MAT: (46, 48, 46), ANTENNA_ID: (150, 96, 70), TIRE_ID: (128, 122, 108), "tire": (40, 40, 38),
                      "hub": (132, 132, 124), "hub_c": (176, 140, 60), STATION_ID: (104, 110, 92)})
    tires = [b for b in blocks if b.name == TIRE_ID]
    st_mask = steering(tires)
    out = []
    for b in blocks:
        if b.name == STATION_ID:
            out += [(STATION_ID, pts) for pts in station_solids(b, az)]
            continue
        mat = material_of(b)
        for v, faces in block_polys(b):
            out.append((mat, v, faces))
        if b.name == TIRE_ID:
            c = wheel_center(b)
            side = 1.0 if c[0] > b.r else -1.0
            ang = steer if st_mask[b.key()] else 0.0
            for name, rad, w0, w1 in (("tire", TIRE_R, -TIRE_W / 2, TIRE_W / 2), ("hub", 0.42, side * TIRE_W / 2 - 0.02, side * (TIRE_W / 2 + 0.06)),
                                      ("hub_c", 0.14, side * (TIRE_W / 2 + 0.06) - 0.01, side * (TIRE_W / 2 + 0.11))):
                pts, faces = prism((c[1], 0.0), rad, min(w0, w1), max(w0, w1))
                a = math.radians(ang)
                pts = [(c[0] + r * math.cos(a) + f * math.sin(a), h, c[2] - r * math.sin(a) + f * math.cos(a)) for r, h, f in pts]
                out.append((name, pts, faces))
    return out


def render_wheeled(blocks, out_dir):
    out_dir = Path(out_dir)
    views = [
        ("ifv_wheeled_iso.png", (135.0, 24.0, 36.0, (-0.45, 0.8, 0.5)), 0.0, 0.0, (900, 560), "GV-15 wheeled IFV 6x6, ACV style (copycat hull, car_tire_medium x6, heavy RCWS)"),
        ("ifv_wheeled_iso_turret.png", (225.0, 22.0, 36.0, (0.45, 0.8, 0.5)), 50.0, 25.0, (900, 560), "rear 3/4: station +50 deg, front wheels steered 25 deg"),
        ("ifv_wheeled_side.png", (90.0, 0.0, 44.0, (-0.5, 0.8, 0.3)), 0.0, 0.0, (900, 420), "side (left)"),
        ("ifv_wheeled_front.png", (180.0, 0.0, 60.0, (-0.3, 0.8, 0.5)), 0.0, 0.0, (700, 460), "front"),
        ("ifv_wheeled_top.png", (0.0, 90.0, 36.0, (0.3, 0.9, -0.2)), 0.0, 35.0, (600, 700), "top (front wheels at full lock 35 deg)"),
    ]
    for name, view, az, steer, size, title in views:
        gb.render(blocks, out_dir / name, view, size=size, title=title, solids=wheeled_solids(blocks, az, steer))
    from PIL import Image
    names = ["ifv_wheeled_iso.png", "ifv_wheeled_iso_turret.png", "ifv_wheeled_side.png", "ifv_wheeled_front.png"]
    ims = [Image.open(out_dir / n) for n in names]
    w, h = 900, 560
    sheet = Image.new("RGB", (w * 2, h * 2), (255, 255, 255))
    for i, im in enumerate(ims):
        im.thumbnail((w, h))
        sheet.paste(im, ((i % 2) * w + (w - im.size[0]) // 2, (i // 2) * h + (h - im.size[1]) // 2))
    sheet.save(out_dir / "ifv_wheeled_preview.png")
    return [out_dir / n for n in names + ["ifv_wheeled_top.png", "ifv_wheeled_preview.png"]]


HULL_JAVA_REL = Path("tools/ai/ground/IfvWHull.java")
STATION_TOP = 27.0 / 16.0   # 武器站模型最高 27 px


def steer_arm(tires):
    """求解器转向臂：最前转向轮到不转向轮平均纵向位置的距离（WheelVehicleSolver 转向几何段）。"""
    st = steering(tires)
    fixed = [t.f for t in tires if not st[t.key()]]
    ref = sum(fixed) / len(fixed)
    return max(abs(t.f - ref) for t in tires if st[t.key()])


def hull_java_wheeled(blocks):
    """GV-10：轮式步战车组装后的 VS 船方块表（全部方块；VS 默认 1 t）+ 轮胎 {r, f} + 车高 → Java，给 GroundBench 汽车台。"""
    rows = [f"\t\t\t{{{b.r}, {b.u}, {b.f}, {gb.mass_of(b.name):.1f}}}" for b in sorted(blocks, key=lambda b: (b.u, b.f, b.r))]
    tires = sorted([b for b in blocks if b.name == TIRE_ID], key=lambda b: (b.r, b.f))
    trows = [f"\t\t\t{{{b.r}, {b.f}}}" for b in tires]
    m, c = gb.com(blocks)
    top = max(b.u for b in blocks if b.name != STATION_ID) + 1.0
    st = [b for b in blocks if b.name == STATION_ID]
    if st:
        top = max(top, st[0].u + STATION_TOP)
    pts = hull_points(blocks)
    prow = [f"\t\t\t{{{p[0]:.4f}, {p[1]:.4f}, {p[2]:.4f}}}" for p in pts]
    return (
        "package com.yourname.radaraddon.ai.ground;\n\n"
        "/**\n"
        " * GV-10 轮式步战车 ifv_wheeled.nbt 组装后的 VS 船方块（伪装方块 / 机车钢 / 轮胎 / 核心 / 武器站，VS 默认每块 1 t），给 GV-1 闭环台\n"
        " * {@code GroundBench} 的汽车台辨识 {@link GroundModel#IFV_W}。由 {@code python tools/ai/ifv_blueprint.py gen} 生成（{@code test_ground_blueprint.py}\n"
        " * 检查与蓝图一致），勿手改。车体系同 {@link T72Hull}；车体碰撞点按伪装方块真实外形（HULL_PTS）。顶层类，纯 Java。\n"
        " */\n"
        "public final class IfvWHull {\n"
        "\tprivate IfvWHull() {\n\t}\n\n"
        f"\t/** 组装后质量 kg 与质心（车体系 r / 离地 h / f，m）；车高 = 武器站顶离车体层底面 m；转向臂 m（求解器同式）。 */\n"
        f"\tpublic static final double MASS = {m:.1f}, COM_R = {c[0]:.4f}, COM_H = {c[1]:.4f}, COM_F = {c[2]:.4f}, HEIGHT = {top:.4f}, "
        f"STEER_ARM = {steer_arm(tires):.4f};\n"
        "\t/** 每行 {r, u, f, 质量 kg}。 */\n"
        "\tpublic static final double[][] BLOCKS = {\n" + ",\n".join(rows) + "\n\t};\n"
        "\t/** CT-1 中号轮胎 {r, f}（侧别 = r 的符号，右 = +；轮胎挂在外侧）；方块的加速度设定 m/s²（WheelAccel）。 */\n"
        "\tpublic static final int[][] TIRES = {\n" + ",\n".join(trows) + "\n\t};\n"
        f"\tpublic static final double TIRE_ACCEL = {TIRE_ACCEL};\n"
        "\t/** 车体碰撞点 {r, y, f}（m；y = 离车体层底面）：按伪装方块真实外形采的外表面点（斜楔 / 薄层不按整格）。 */\n"
        "\tpublic static final double[][] HULL_PTS = {\n" + ",\n".join(prow) + "\n\t};\n"
        "}\n")


def hull_points(blocks):
    """台架车体碰撞点：每块外形多面体每个面的顶点 + 边中点 + 面心（武器站 / 轮胎 / 天线 / 舱盖不算），落在别的整格里面的去掉，1/16 格去重。"""
    solid = {b.key() for b in blocks if b.name == HULL_MAT or b.name == gb.CORE_ID}
    seen, out = set(), []
    for b in blocks:
        if b.name in (STATION_ID, TIRE_ID, ANTENNA_ID) or b.name.endswith("trapdoor"):
            continue
        for v, faces in cs.polys(b.name, b.props) if b.name.startswith("copycats:") else [cs.box(0, 0, 0, 1, 1, 1)]:
            vv = cs.to_vehicle((v, faces), b.r, b.u, b.f, 0.0)[0]
            for f in faces:
                q = [vv[i] for i in f]
                cand = list(q) + [tuple((q[i][k] + q[(i + 1) % len(q)][k]) / 2 for k in range(3)) for i in range(len(q))]
                cand.append(tuple(sum(p[k] for p in q) / len(q) for k in range(3)))
                for p in cand:
                    key = tuple(round(x * 16) for x in p)
                    if key in seen:
                        continue
                    seen.add(key)
                    # 埋在别的整格里（离格边 > 1/32）不要
                    cell = (math.floor(p[0] + 0.5), math.floor(p[1]), math.floor(p[2] + 0.5))
                    inner = all(abs(x - round(x)) > 1 / 32 for x in (p[0] + 0.5, p[1], p[2] + 0.5))
                    if cell in solid and inner and cell != b.key():
                        continue
                    out.append(p)
    return sorted(out)


# ---------------- GV-16：导出 TAOV 池船蓝图（ai_schematics/<ns>-<name>.nbt，格式同 TAOV AISchematic.serialize）----------------
TAOV_POOL_ROW = {"vehicleType": "taov_core:ship", "profession": "taov_core:normal", "strengthReference": 80, "weight": 0, "generateDistance": 400}


def _typed(v):
    """普通 Python NBT → jar_ai_blueprint 的带类型树（浮点写 double：方块实体都是 putDouble）。"""
    if isinstance(v, bool):
        return (1, 1 if v else 0)
    if isinstance(v, int):
        return (3, v)
    if isinstance(v, float):
        return (6, struct.pack(">d", v))
    if isinstance(v, str):
        return (8, v)
    if isinstance(v, dict):
        return (10, {k: _typed(x) for k, x in v.items()})
    if isinstance(v, list):
        inner = [_typed(x) for x in v]
        return (9, (inner[0][0] if inner else 10, [x[1] for x in inner]))
    raise TypeError(v)


def _t72_manager_tag():
    """随包 T-72 TAOV 蓝图里 ai_manager 的方块实体（质量线 0.75、伤害线、回收距离等设定），去掉坐标。"""
    _, root = jb.read_nbt((REPO / T72_TAOV).read_bytes())
    c = root["schematicsContent"][1]
    pal, bd, be = c["offset_palette"][1], c["block_data"][1], c["saved_be_tags"][1]
    for k, (t, v) in bd.items():
        if t == 10 and pal[str(v["paletteId"][1])][1]["Name"][1] == AI_MANAGER_ID:
            tag = copy.deepcopy(be["element_%d" % v["extraDataId"][1]][1])
            for key in ("x", "y", "z"):
                tag.pop(key, None)
            return tag
    raise RuntimeError("default-T72.nbt 里没有 ai_manager")


def _pack(off):
    x, y, z = off
    v = ((x & 0x3FFFFFF) << 38) | ((z & 0x3FFFFFF) << 12) | (y & 0xFFF)
    return v - (1 << 64) if v >> 63 else v


def taov_schematic(blocks, frame, name, mass):
    """方块表 → TAOV AISchematic（原点 = ai_schematic 方块；船坞里方块不转，车头朝南同 GV 蓝图）。"""
    ts = lambda b: gb.to_struct(b.r, b.u, b.f, frame)  # noqa: E731
    center = ts(next(b for b in blocks if b.name == AI_SCHEM_ID))
    mgr = _t72_manager_tag()
    pal, pal_idx, bd, bes, ys = {}, {}, {}, {}, []
    for i, b in enumerate(sorted(blocks, key=lambda b: ts(b))):
        off = tuple(ts(b)[k] - center[k] for k in range(3))
        ys.append(off[1])
        key = (b.name, tuple(sorted(b.props.items())))
        if key not in pal_idx:
            pal_idx[key] = len(pal_idx)
            e = {"Name": (8, b.name)}
            if b.props:
                e["Properties"] = (10, {k: (8, v) for k, v in sorted(b.props.items())})
            pal[str(pal_idx[key])] = (10, e)
        tag = copy.deepcopy(mgr) if b.name == AI_MANAGER_ID else (_typed(dict(b.nbt))[1] if b.nbt is not None else None)
        extra = -1
        if tag is not None:
            tag["x"], tag["y"], tag["z"] = (3, off[0]), (3, off[1]), (3, off[2])
            extra = sum(1 for k in bes if k.startswith("element_"))
            bes["element_%d" % extra] = (10, tag)
        bd[str(i)] = (10, {"pos": (4, _pack(off)), "paletteId": (3, pal_idx[key]), "extraDataId": (3, extra)})
    pal["size"] = (3, len(pal_idx))
    bd["size"] = (3, len(blocks))
    bes["count"] = (4, sum(1 for k in bes if k.startswith("element_")))
    content = {
        "saved_be_tags": (10, bes), "block_data": (10, bd), "super_glue": (10, {"count": (4, 0)}), "offset_palette": (10, pal),
        "y_bound": (10, {"first": (10, {"value": (3, min(ys) - 1)}), "second": (10, {"value": (3, max(ys) + 2)})}),
        "old": (10, {"value": (4, 0)}), "oldChunkCenter": (10, {"value": (4, 0)}), "mass": (10, {"value": (6, struct.pack(">d", float(mass)))}),
    }
    root = {"schematicsContent": (10, content), "schematicsKey": (10, {"name": (8, name), "namespace": (8, TAOV_NS)})}
    return jb.write_nbt("", root)


def taov_outputs():
    """[(TAOV 名, 文件名, 字节)]：履带版与轮式两份。"""
    tb, wb = build_model(), build_wheeled()
    return [(TAOV_NAME, jb.file_name(TAOV_NS, TAOV_NAME), taov_schematic(tb, None, TAOV_NAME, gb.com(tb)[0])),
            (W_TAOV_NAME, jb.file_name(TAOV_NS, W_TAOV_NAME), taov_schematic(wb, W_FRAME, W_TAOV_NAME, gb.com(wb)[0]))]


def write_taov():
    """写进 jar 的 TAOV 蓝图目录 + index.txt + 生成池（权重 0：只由 GV 点名刷，不进 TAOV 随机生成），原有行原位更新。"""
    repo = jb.Repo(REPO)
    rows = repo.pool_rows()
    files = repo.index()
    for name, fn, data in taov_outputs():
        (repo.dir / fn).write_bytes(data)
        if fn not in files:
            files.append(fn)
        row = dict(namespace=TAOV_NS, name=name, **TAOV_POOL_ROW)
        at = [i for i, r in enumerate(rows) if r.get("namespace") == TAOV_NS and r.get("name") == name]
        if at:
            rows[at[0]] = row
        else:
            rows.append(row)
        print(f"wrote {jb.SCHEM_REL / fn} ({len(data)} bytes)")
    repo.write_index(files)
    repo.write_pool(rows)


def check_taov():
    """jar 里的 TAOV 蓝图 = 现在的方块表导出；原点是 ai_schematic、有 ai_manager（T-72 的设定）、copycat 带 Item、登记了 index 与生成池。"""
    rows = []
    repo = jb.Repo(REPO)
    pool = {(r.get("namespace"), r.get("name")): r for r in repo.pool_rows()}
    for name, fn, data in taov_outputs():
        path = repo.dir / fn
        same = path.is_file() and path.read_bytes() == data
        rows.append((same, f"taov:{name}:file", f"{fn} = 方块表导出（ifv_blueprint.py gen 重写）"))
        if not path.is_file():
            continue
        _, root = jb.read_nbt(path.read_bytes())
        c = root["schematicsContent"][1]
        pal, bd, be = c["offset_palette"][1], c["block_data"][1], c["saved_be_tags"][1]
        cells = {}
        for k, (t, v) in bd.items():
            if t == 10:
                cells[v["pos"][1]] = (pal[str(v["paletteId"][1])][1]["Name"][1], v["extraDataId"][1])
        origin = cells.get(_pack((0, 0, 0)), ("", -1))
        mgr = [x for x in cells.values() if x[0] == AI_MANAGER_ID]
        mgr_tag = be.get("element_%d" % mgr[0][1], (10, {}))[1] if len(mgr) == 1 else {}
        cc = [be.get("element_%d" % x[1], (10, {}))[1] for x in cells.values() if x[0].startswith("copycats:")]
        cc_ok = all("Item" in t and "Material" in t and t["Item"][1]["id"][1] == t["Material"][1]["Name"][1] for t in cc)
        rows.append((origin[0] == AI_SCHEM_ID and len(mgr) == 1 and "saveloads" in mgr_tag and "mass_deadline" in mgr_tag["saveloads"][1],
                     f"taov:{name}:blocks", "原点 (0,0,0) 是 ai_schematic；一个 ai_manager，设定抄 T-72（质量线 0.75 等）"))
        rows.append((cc_ok, f"taov:{name}:copycat-item",
                     f"伪装方块 {len(cc)} 个的方块实体都带同材质 Item（不然刷出来是空框）" if cc else "没有伪装方块"))
        rows.append((fn in repo.index() and pool.get((TAOV_NS, name), {}).get("vehicleType") == "taov_core:ship"
                     and pool[(TAOV_NS, name)].get("weight") == 0, f"taov:{name}:registered",
                     f"index.txt 有 {fn}；生成池 {TAOV_NS}:{name} 船、权重 0"))
    return rows


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cmd", choices=["gen", "check", "render"])
    a = ap.parse_args(argv)
    if a.cmd == "gen":
        for build, meta_fn, rel in ((build_model, meta_for, NBT_REL), (build_wheeled, wheeled_meta, W_NBT_REL)):
            blocks = build()
            data = gb.encode(blocks, meta_fn(blocks))
            (REPO / rel).write_bytes(data)
            print(f"wrote {rel} ({len(data)} bytes, {len(blocks)} blocks, {meta_fn(blocks)['massAllKg'] / 1000:.1f} t)")
        (REPO / HULL_JAVA_REL).write_text(hull_java_wheeled(build_wheeled()), encoding="utf-8")
        print(f"wrote {HULL_JAVA_REL}")
        write_taov()
    rows = []
    plain, blocks = gb.decode((REPO / NBT_REL).read_bytes())
    rows += check(blocks, plain.get("gv"))
    wplain, wblocks = gb.decode((REPO / W_NBT_REL).read_bytes())
    rows += check_wheeled(wblocks, wplain.get("gv"))
    rows += check_taov()
    for ok, n, info in rows:
        print(("PASS " if ok else "FAIL ") + n + "  " + info)
    if a.cmd == "render":
        for p in render_wheeled(wblocks, REPO / gb.ART_REL):
            print("wrote", p.relative_to(REPO))
    return 0 if all(r[0] for r in rows) else 1


if __name__ == "__main__":
    sys.exit(main())
