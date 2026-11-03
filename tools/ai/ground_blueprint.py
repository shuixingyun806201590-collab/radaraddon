#!/usr/bin/env python3
"""GV-3 L9：程序生成战役地面 AI 坦克车体蓝图（T-72 外形），离线校验 + 预览。

用法（仓库根目录）：
  python tools/ai/ground_blueprint.py gen        # 写 src/main/resources/data/radaraddon/ground_blueprints/t72.nbt + art/ground/*.png
  python tools/ai/ground_blueprint.py check      # 只校验仓库里的 .nbt（test_ground_blueprint.py 也调用它）
  python tools/ai/ground_blueprint.py preview    # 只重画预览

坐标：
- 车体系 (r, u, f)：r 向右为正（车头朝前看），u 方块层（0 = 车体层，1 = 炮塔层），f 向前为正；原点 = 转台方块所在格。
- 米制 (r, h, f)：h 离地高。车体层方块底面离地 0.5 m（重型履带底在方块下 8 px，见 WheelKind.TRACK_HEAVY），
  所以方块 (r,u,f) 占 r∈[r-½,r+½]、h∈[0.5+u,1.5+u]、f∈[f-½,f+½]。
- 结构文件 (x, y, z)：车头 = 南（+z），右 = 西（-x）。x = R_MAX - r，y = u，z = f - F_MIN。

蓝图只放方块，不转向（转向由 VS 船生成后 teleport 带偏航完成，CBC 炮管 BE 里的 Connections 方向因此不用改写）。
质量取 VS 2.3.0-beta.10 jar 内 vs_mass 数据；表里没有的方块（本模组 / CBC / Create）按 VS DefaultBlockStateInfoProvider 的 1000 kg。
"""
from __future__ import annotations

import argparse
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jar_ai_blueprint import read_nbt, write_nbt  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
NBT_REL = Path("src/main/resources/data/radaraddon/ground_blueprints/t72.nbt")
ART_REL = Path("art/ground")
DATA_VERSION = 3465  # 1.20.1

# ---------------- 方块 id（GV-1 定的核心 id 见 PL-007 第 6 段；未合入前方块缺失时读成空气，生成器照写）----------------
CORE_ID = "radaraddon:ground_ai_core"
TEL_ID = "radaraddon:ordinance_tel"
TRACK_ID = "radaraddon:track_heavy"
MOUNT_ID = "createbigcannons:cannon_mount"
BREECH_ID = "createbigcannons:steel_quickfiring_breech"
CHAMBER_ID = "createbigcannons:steel_cannon_chamber"
BARREL_ID = "createbigcannons:steel_cannon_barrel"
HULL_ID = "minecraft:green_terracotta"
GLACIS_STAIRS = "minecraft:deepslate_tile_stairs"
GLACIS_SLAB = "minecraft:deepslate_tile_slab"
HATCH_ID = "minecraft:iron_trapdoor"
TURRET_ID = "minecraft:deepslate_tiles"
DRUM_ID = "minecraft:barrel"
# GV-9：TAOV 结构炮塔 + AI 蓝图方块（用户 10-30：炮座 + cannon_companion 贴侧面、强力胶粘炮塔与炮管、炮在炮座上方第 2 格、ai_schematic 存蓝图）
COMPANION_ID = "taov_core:cannon_companion"
SCHEMATIC_ID = "taov_core:ai_schematic"
MANAGER_ID = "taov_core:ai_manager"

# VS 2.3.0-beta.10 data/valkyrienskies/vs_mass（kg）；未列出 = 1000
VS_MASS = {
    HULL_ID: 2000.0, TURRET_ID: 2720.0, GLACIS_STAIRS: 2040.0, GLACIS_SLAB: 1360.0, HATCH_ID: 1000.0, DRUM_ID: 375.0,
}
DEFAULT_MASS = 1000.0

R_MAX, F_MIN = 2, -4
GROUND_CLEAR = 0.5

# ---------------- 主炮（CBC 5.8.2 反编译 + 数据包，见任务卡第 2 段）----------------
CARTRIDGE_POWER = 4          # big_cartridge 最大 4 级
CARTRIDGE_STRENGTH = 2.0     # munition_properties/block_propellant/big_cartridge.json strength
CARTRIDGE_STRESS = 0.5       # added_stress
CARTRIDGE_SPREAD = 2.0       # added_spread
QF_BREECH_STRENGTH = 2       # big_cannon_breech_strength/steel_quickfiring_breech.json
STEEL_MAX_STRESS = 6         # CBCBigCannonMaterials.STEEL maxSafePropellantStress
STEEL_MIN_VEL_PER_BARREL = 1.0
STEEL_SPREAD_PER_BARREL = 1.4
STEEL_MIN_SPREAD = 0.025
BARREL_HALF = 6.0 / 16.0     # cannon_barrel 模型 2..14 px
SOLID_HALF = 0.5             # 药室 / 炮闩整格
# GV-9：俯角下限 = CBC 炮座本身（cannon_mount、vertical_direction=down、big_cannon：maximum_depression 30，CBC 5.8.2
# data/createbigcannons/cannon_mounts/…/big_cannon.json），每个方位再按车体挡不挡炮管收（depression_profile）。原来 −6° 是真 T-72 的数，
# TAOV 结构炮塔炮高一层，站在车边的人要压 7° 以上 → 实机 10-31 "没开火：below depression limit"。仰角仍按 T-72 +14°。
ELEV_MIN, ELEV_MAX = -30.0, 14.0
# 每个方位至少要能压到的俯角（真 T-72），车体挡得比这还早 = 蓝图问题
ELEV_REQUIRED = -6.0
PROFILE_STEP = 5             # 俯角表方位步长（度）
CLEAR_MARGIN = 0.02          # 炮管离车体最小余量（m）


class Block:
    """一格：车体系位置 + 方块状态 + 可选 BE NBT + 质量分组。"""

    def __init__(self, r, u, f, name, props=None, nbt=None, group="hull"):
        self.r, self.u, self.f = r, u, f
        self.name = name
        self.props = dict(props or {})
        self.nbt = nbt
        self.group = group  # hull / turret / gun / mount

    def key(self):
        return (self.r, self.u, self.f)


def track_row(r, side):
    out = []
    for f in range(-3, 4):
        out.append(Block(r, 0, f, TRACK_ID, {"facing": "south", "side": side, "front": str(f < 3).lower(),
                                             "back": str(f > -3).lower(), "skirt": "true"}))
    return out


def cannon_nbt(f, f0, f1):
    conn = []
    if f > f0:
        conn.append("north")
    if f < f1:
        conn.append("south")
    return {"Connections": conn, "Welds": []}


def build_model():
    """T-72 外形：7 格车体（含楔形前装甲）+ 两侧 7 格重型履带 + 炮塔 + 8 格 CBC 速射炮。

    GV-9 炮塔按 TAOV 结构炮塔搭（参照 jar 内 default-xgetl：炮座 y、y+1 普通方块、炮在 y+2）：
    车体层炮座（垂直朝下，CBC 在其上方第 2 格组炮）、左侧贴 cannon_companion（朝上，炮塔装甲用胶粘在它上面跟着方位转），
    炮座正上方一格是炮塔地板，炮在 u=2；炮管另用一块胶粘住。车体层还有 ai_schematic（蓝图原点）与 ai_manager。"""
    b = []
    b += track_row(2, "right")    # r=+2 在车头右侧；右侧外侧 = 朝向顺时针 = 西
    b += track_row(-2, "left")
    for r in (-1, 0, 1):
        b.append(Block(r, 0, 3, GLACIS_SLAB, {"type": "bottom", "waterlogged": "false"}))
        b.append(Block(r, 0, 2, GLACIS_STAIRS, {"facing": "north", "half": "bottom", "shape": "straight",
                                                "waterlogged": "false"}))
        b.append(Block(r, 0, -2, HULL_ID))
    # 车尾一排：两侧 TAOV 蓝图原点 / AI 管理器，中间车体
    b.append(Block(-1, 0, -3, SCHEMATIC_ID, {"facing": "north"}))
    b.append(Block(0, 0, -3, HULL_ID))
    b.append(Block(1, 0, -3, MANAGER_ID, {"facing": "north"}))
    # 炮塔篮：炮座、companion、核心，其余车体填实
    for r in (-1, 0, 1):
        for f in (-1, 0, 1):
            if (r, f) == MOUNT[::2]:
                b.append(Block(0, 0, 0, MOUNT_ID, {"facing": "south", "vertical_direction": "down",
                                                   "assembly_powered": "false", "fire_powered": "false"}))
            elif (r, f) == COMPANION[::2]:
                b.append(Block(r, 0, f, COMPANION_ID, {"facing": "up", "axis_along_first": "true", "flipped": "false"}))
            elif (r, f) == CORE[::2]:
                b.append(Block(r, 0, f, CORE_ID, {"facing": "south"}))
            else:
                b.append(Block(r, 0, f, HULL_ID))
    # 车尾两个油桶（T-72 标志）
    for r in (-1, 1):
        b.append(Block(r, 0, -4, DRUM_ID, {"facing": "east", "open": "false"}))
    # 炮塔地板 u=1（含炮座正上方那格）：两侧与炮座上方实心，前颊斜面；炮闩 / 药筒室正下方留空（抬炮时炮尾下沉）
    for r in (-1, 0, 1):
        for f in (-1, 0):
            if r == 0 and f == -1:
                continue
            b.append(Block(r, 1, f, TURRET_ID, group="turret"))
        b.append(Block(r, 1, 1, GLACIS_STAIRS, {"facing": "north", "half": "bottom", "shape": "straight",
                                                "waterlogged": "false"}, group="turret"))
        if r != 0:
            b.append(Block(r, 1, -2, GLACIS_STAIRS, {"facing": "south", "half": "bottom", "shape": "straight",
                                                     "waterlogged": "false"}, group="turret"))
    # 炮塔两颊 u=2（炮两侧）
    for r in (-1, 1):
        b.append(Block(r, 2, 0, TURRET_ID, group="turret"))
        b.append(Block(r, 2, -1, TURRET_ID, group="turret"))
        b.append(Block(r, 2, 1, GLACIS_SLAB, {"type": "bottom", "waterlogged": "false"}, group="turret"))
        b.append(Block(r, 2, -2, GLACIS_SLAB, {"type": "bottom", "waterlogged": "false"}, group="turret"))
    # 主炮 u=2：炮闩 f=-2、药筒室 f=-1、弹室（耳轴，炮座正上方第 2 格）f=0、炮管 f=1..5
    f0, f1 = -2, 5
    b.append(Block(0, 2, f0, BREECH_ID, {"facing": "south", "axis_along_first": "true"}, cannon_nbt(f0, f0, f1), "gun"))
    for f in (-1, 0):
        b.append(Block(0, 2, f, CHAMBER_ID, {"facing": "south"}, cannon_nbt(f, f0, f1), "gun"))
    for f in range(1, f1 + 1):
        b.append(Block(0, 2, f, BARREL_ID, {"facing": "south"}, cannon_nbt(f, f0, f1), "gun"))
    return b


# 强力胶（车体系，含两端格）：companion 连地板、地板整层、两颊各一块（不碰炮那一列）、炮管一块。
# 地板与炮、两颊与炮都不在同一胶盒里 → companion 只带走装甲，炮由炮座单独组。
GLUE = [((-1, 0, 0), (-1, 1, 0)), ((-1, 1, -2), (1, 1, 1)), ((-1, 1, -2), (-1, 2, 1)), ((1, 1, -2), (1, 2, 1)),
        ((0, 2, -2), (0, 2, 5))]
GUN_GLUE = 4
MOUNT = (0, 0, 0)
COMPANION = (-1, 0, 0)
CORE = (1, 0, 0)
TRUNNION = (0, 2, 0)
TEL = MOUNT   # 兼容旧元数据键 tel：转台中心 = 炮座


def to_struct(r, u, f, frame=None):
    """frame = (r 最大, f 最小)：结构文件原点；默认 T-72 的 (2, -4)，更大的车（GV-15 轮式步战车）在 gv.frame 里写自己的。"""
    rmax, fmin = frame if frame else (R_MAX, F_MIN)
    return (rmax - r, u, f - fmin)


def from_struct(x, y, z, frame=None):
    rmax, fmin = frame if frame else (R_MAX, F_MIN)
    return (rmax - x, y, z + fmin)


# ---------------- NBT ----------------

def _s(v):
    return (8, v)


def _i(v):
    return (3, v)


def _f(v):
    return (5, __import__("struct").pack(">f", float(v)))


def _cmp(d):
    return (10, d)


def _list(t, items):
    return (9, (t, items))


def _nbt_value(v):
    if isinstance(v, bool):
        return (1, 1 if v else 0)
    if isinstance(v, int):
        return _i(v)
    if isinstance(v, float):
        return _f(v)
    if isinstance(v, str):
        return _s(v)
    if isinstance(v, dict):
        return _cmp({k: _nbt_value(x) for k, x in v.items()})
    if isinstance(v, list):
        if not v:
            return _list(8, [])
        inner = [_nbt_value(x) for x in v]
        return _list(inner[0][0], [x[1] for x in inner])
    raise TypeError(v)


def encode(blocks, meta):
    palette, index, entries = [], {}, []
    frame = tuple(meta["frame"]) if meta and meta.get("frame") else None
    xs = [to_struct(b.r, b.u, b.f, frame) for b in blocks]
    size = [max(p[i] for p in xs) + 1 for i in range(3)]
    for b, p in zip(blocks, xs):
        key = (b.name, tuple(sorted(b.props.items())))
        if key not in index:
            index[key] = len(palette)
            entry = {"Name": _s(b.name)}
            if b.props:
                entry["Properties"] = _cmp({k: _s(v) for k, v in sorted(b.props.items())})
            palette.append(entry)
        e = {"pos": _list(3, list(p)), "state": _i(index[key])}
        if b.nbt is not None:
            e["nbt"] = _nbt_value(b.nbt)
        entries.append(e)
    root = {
        "DataVersion": _i(DATA_VERSION),
        "size": _list(3, size),
        "palette": _list(10, palette),
        "blocks": _list(10, entries),
        "entities": _list(10, []),
        "gv": _nbt_value(meta),
    }
    return write_nbt("", root)


def _plain(t, v):
    if t == 9:
        et, items = v
        return [_plain(et, x) for x in items]
    if t == 10:
        return {k: _plain(ct, cv) for k, (ct, cv) in v.items()}
    if t == 5:
        return __import__("struct").unpack(">f", v)[0]
    return v


def decode(data):
    _, root = read_nbt(data)
    plain = {k: _plain(t, v) for k, (t, v) in root.items()}
    pal = plain["palette"]
    frame = tuple(plain["gv"]["frame"]) if isinstance(plain.get("gv"), dict) and plain["gv"].get("frame") else None
    blocks = []
    for e in plain["blocks"]:
        st = pal[e["state"]]
        r, u, f = from_struct(*e["pos"], frame=frame)
        blocks.append(Block(r, u, f, st["Name"], st.get("Properties", {}), e.get("nbt")))
    return plain, blocks


# ---------------- 几何 ----------------

def shapes(b):
    """方块碰撞 / 外形盒（车体系米制，r、h、f 的 lo/hi）。"""
    r0, r1 = b.r - 0.5, b.r + 0.5
    f0, f1 = b.f - 0.5, b.f + 0.5
    h0 = GROUND_CLEAR + b.u
    h1 = h0 + 1.0
    if b.name.endswith("_slab"):
        return [(r0, h0, f0, r1, h0 + 0.5, f1)]
    if b.name.endswith("_stairs"):
        low = (r0, h0, f0, r1, h0 + 0.5, f1)
        facing = b.props.get("facing")
        if facing == "north":   # 高的一半在车尾一侧（-f）
            return [low, (r0, h0 + 0.5, f0, r1, h1, b.f)]
        if facing == "south":
            return [low, (r0, h0 + 0.5, b.f, r1, h1, f1)]
        if facing == "west":    # -x = +r
            return [low, (b.r, h0 + 0.5, f0, r1, h1, f1)]
        return [low, (r0, h0 + 0.5, f0, b.r, h1, f1)]
    if b.name == HATCH_ID:
        return [(r0, h0, f0, r1, h0 + 3.0 / 16.0, f1)]
    if b.name == TRACK_ID:
        return [(r0, h0 - 0.5, f0, r1, h1, f1)]   # 履带 + 挡泥板到方块顶，履带底在方块下 8 px
    return [(r0, h0, f0, r1, h1, f1)]


def mass_of(name):
    return VS_MASS.get(name, DEFAULT_MASS)


def com(blocks):
    m = sum(mass_of(b.name) for b in blocks)
    c = [0.0, 0.0, 0.0]
    for b in blocks:
        w = mass_of(b.name)
        c[0] += w * b.r
        c[1] += w * (GROUND_CLEAR + b.u + 0.5)
        c[2] += w * b.f
    return m, [x / m for x in c]


def rot_gun(point, az_deg, el_deg):
    """炮管上一点（相对耳轴：k 沿炮管向前，s 向右，v 向上）→ 车体系米制。az 从车头往右为正。"""
    k, s, v = point
    el = math.radians(el_deg)
    kk = k * math.cos(el) - v * math.sin(el)
    vv = k * math.sin(el) + v * math.cos(el)
    tr, th, tf = TRUNNION[0], GROUND_CLEAR + TRUNNION[1] + 0.5, TRUNNION[2]
    # 耳轴在炮塔系里的位置（r, f）= (0, 1)；先在炮塔系里求点，再绕转台轴转 az
    pr, pf = tr + s, tf + kk
    a = math.radians(az_deg)
    rr = pr * math.cos(a) + pf * math.sin(a)
    ff = -pr * math.sin(a) + pf * math.cos(a)
    return rr, th + vv, ff


def gun_samples(exposed_only=True):
    """炮身外表采样点（相对耳轴：k 沿炮管、s 向右、v 向上）。exposed_only：只取耳轴往前（弹室 + 炮管），炮闩 / 药筒室在炮塔里。"""
    import numpy as np
    pts = []
    k_lo = -0.5 if exposed_only else -2.5
    for k in np.arange(k_lo, 5.5 + 1e-9, 0.125):
        half = SOLID_HALF if k < 0.5 else BARREL_HALF
        for q in np.linspace(-half, half, 7):
            pts += [(k, q, -half), (k, q, half), (k, -half, q), (k, half, q)]
    return np.array(pts)


def rot_gun_np(pts, az_deg, el_deg):
    import numpy as np
    el, a = math.radians(el_deg), math.radians(az_deg)
    k, s, v = pts[:, 0], pts[:, 1], pts[:, 2]
    kk = k * math.cos(el) - v * math.sin(el)
    vv = k * math.sin(el) + v * math.cos(el)
    pr, pf = TRUNNION[0] + s, TRUNNION[2] + kk
    rr = pr * math.cos(a) + pf * math.sin(a)
    ff = -pr * math.sin(a) + pf * math.cos(a)
    return np.stack([rr, GROUND_CLEAR + TRUNNION[1] + 0.5 + vv, ff], axis=1)


def inside(p, box, margin):
    r, h, f = p
    return (box[0] + margin < r < box[3] - margin and box[1] + margin < h < box[4] - margin
            and box[2] + margin < f < box[5] - margin)


def penetration(p, box):
    r, h, f = p
    return min(r - box[0], box[3] - r, h - box[1], box[4] - h, f - box[2], box[5] - f)


BASKET = {(r, 0, f) for r in (-1, 0, 1) for f in (-1, 0, 1)}


def hull_boxes(blocks, skip_basket=True):
    """车体外形盒。炮塔篮（炮塔正下方 3×3 车体格）在转动的炮塔里面，耳轴下沿与炮座在那里转，不算外露干涉。"""
    out = []
    for b in blocks:
        if b.group in ("turret", "gun", "mount"):
            continue
        if skip_basket and b.key() in BASKET:
            continue
        out += shapes(b)
    return out


def turret_boxes(blocks):
    """炮塔外壳（炮塔系）。炮座正上方那格（耳轴正下方）不算：弹室绕自己中心俯仰，方块角必然扫过下面一格，CBC 炮座本来如此。"""
    under = (TRUNNION[0], TRUNNION[1] - 1, TRUNNION[2])
    out = []
    for b in blocks:
        if b.group == "turret" and b.key() != under:
            out += shapes(b)
    return out


def _worst(points, boxes):
    import numpy as np
    if not boxes:
        return -1e9
    B = np.array(boxes)
    P = points[:, None, :]
    d = np.minimum.reduce([P[..., 0] - B[None, :, 0], B[None, :, 3] - P[..., 0],
                           P[..., 1] - B[None, :, 1], B[None, :, 4] - P[..., 1],
                           P[..., 2] - B[None, :, 2], B[None, :, 5] - P[..., 2]])
    return float(d.max())


_SAMPLES = {}


def worst_clearance(blocks, az, el, exposed_only=True, turret=True):
    """炮身采样点穿进车体（炮塔外壳在炮塔系里比）的最大深度；< -CLEAR_MARGIN 表示有余量。
    炮管（耳轴往前）要离车体 ≥ CLEAR_MARGIN；耳轴那格（防盾，下沿与车体顶同高、两侧贴着炮塔两颊）只要求不穿入。"""
    pts = _SAMPLES.setdefault(exposed_only, gun_samples(exposed_only))
    barrel = pts[pts[:, 0] >= 0.5 - 1e-9]
    mantlet = pts[pts[:, 0] < 0.5 - 1e-9]
    hull = hull_boxes(blocks)
    tur = turret_boxes(blocks)
    touch = CLEAR_MARGIN + 1e-6
    worst = max(_worst(rot_gun_np(barrel, az, el), hull), _worst(rot_gun_np(mantlet, az, el), hull) - touch)
    return max(worst, _worst(rot_gun_np(pts, 0.0, el), tur) - touch) if turret else worst


def depression_profile(blocks):
    """每 5° 方位允许的最低俯仰：从 +14° 往下按 0.25° 扫到第一次碰车体，取上一档（不低于 CBC 炮座的 −30°）。
    GV-9：炮塔外壳不算——它是 cannon_companion 的装配体，和 CBC 炮的装配体互不碰撞，炮弹从炮口（5.5 m 外）出膛；压到外壳以下只是画面上
    炮管插进炮塔前沿（用户蓝图 −7.25° 起）。"""
    prof = []
    for az in range(0, 360, PROFILE_STEP):
        lo = None
        e = ELEV_MAX
        while e >= ELEV_MIN - 1e-9:
            if worst_clearance(blocks, az, e, turret=False) >= -CLEAR_MARGIN:
                break
            lo = e
            e -= 0.25
        prof.append(round(lo if lo is not None else 99.0, 2))
    return prof


def spawn_point(az, el):
    """CBC MountedBigCannonContraption.fireShot：炮口外一格中心往回 2 格 = 最后一节炮管往后一格的中心。"""
    return rot_gun((4.0, 0.0, 0.0), az, el)


def muzzle_point(az, el):
    return rot_gun((5.5, 0.0, 0.0), az, el)


def gun_physics(blocks):
    """CBC MountedBigCannonContraption.fireShot 的规则，按蓝图里的炮身算：药筒在炮闩前一格（startPos），弹在下一格，
    弹所在的药室 + 弹前每节空炮管各减一次散布（REDUCES_SPREAD），弹前空炮管数 = barrelTravelled。"""
    gun = sorted([b for b in blocks if b.name in (BREECH_ID, CHAMBER_ID, BARREL_ID)], key=lambda x: x.f)
    charges = CARTRIDGE_POWER * CARTRIDGE_STRENGTH
    stress = CARTRIDGE_POWER * CARTRIDGE_STRESS
    spread = CARTRIDGE_POWER * CARTRIDGE_SPREAD
    barrels = max(0, len(gun) - 3)          # 炮闩、药筒室、弹室之后的空炮管
    reductions = (1 if len(gun) >= 3 and gun[2].name in (CHAMBER_ID, BARREL_ID) else 0) + barrels
    final_spread = max(STEEL_MIN_SPREAD, spread - STEEL_SPREAD_PER_BARREL * reductions)
    squib = barrels > 0 and STEEL_MIN_VEL_PER_BARREL > charges / barrels
    return {"muzzle_bpt": charges, "stress": stress, "spread": final_spread, "squib": squib, "barrels": barrels,
            "safe": stress <= min(QF_BREECH_STRENGTH, STEEL_MAX_STRESS)}


def meta_for(blocks, profile):
    mh, ch = com([b for b in blocks if b.group == "hull"])
    ma, ca = com(blocks)
    gp = gun_physics(blocks)
    return {
        "version": 1, "name": "t72", "forward": "south",
        "tel": list(to_struct(*TEL)), "mount": list(to_struct(*MOUNT)), "core": list(to_struct(*CORE)),
        "trunnion": list(to_struct(*TRUNNION)),
        "glue": [[R_MAX - b[0], a[1], a[2] - F_MIN, R_MAX - a[0], b[1], b[2] - F_MIN] for a, b in GLUE],
        "elevMin": float(ELEV_MIN), "elevMax": float(ELEV_MAX), "profileStep": PROFILE_STEP,
        "depression": [float(x) for x in profile],
        "cartridgePower": CARTRIDGE_POWER, "muzzleBpt": float(gp["muzzle_bpt"]),
        "massHullKg": float(mh), "massAllKg": float(ma),
        "comHull": [float(x) for x in ch], "comAll": [float(x) for x in ca],
    }


# ---------------- 校验 ----------------

def is_cannon(b):
    return b.name in (BREECH_ID, CHAMBER_ID, BARREL_ID)


def conn(b, face):
    return face in ((b.nbt or {}).get("Connections") or [])


def linked(a, c, df):
    """CBC CBCChecks.attachedCheckCannons / isConnectedToCannon：两块炮身沿轴相邻且 BE Connections 互相朝对方（df = c.f − a.f）。"""
    fa, fc = ("south", "north") if df > 0 else ("north", "south")
    return is_cannon(a) and is_cannon(c) and conn(a, fa) and conn(c, fc)


def create_capture(blocks):
    """模拟 TAOV cannon_companion（Create 轴承式）组装：从它正上方一格起，只按强力胶（两格同在一个胶盒里）泛洪；
    炮身另由炮座组，这里不吃（所以胶盒不能把炮和装甲放在一起）。"""
    by = {b.key(): b for b in blocks}
    start = (COMPANION[0], COMPANION[1] + 1, COMPANION[2])

    def glued(a, c):
        for i, (lo, hi) in enumerate(GLUE):
            if i == GUN_GLUE:
                continue
            if all(lo[i2] <= a[i2] <= hi[i2] for i2 in range(3)) and all(lo[i2] <= c[i2] <= hi[i2] for i2 in range(3)):
                return True
        return False

    if start not in by:
        return set()
    seen, q = {start}, [start]
    while q:
        cur = q.pop()
        for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            n = (cur[0] + d[0], cur[1] + d[1], cur[2] + d[2])
            if n in seen or n not in by or n == COMPANION or n == MOUNT:
                continue
            if glued(cur, n):
                seen.add(n)
                q.append(n)
    return seen


# ---------------- GV-8：VS 建船搬方块 × CBC 拆块回调 ----------------

def vs_order(blocks):
    """VS 2.3.0-beta.10 createNewShipWithBlocks 的搬运顺序（同一区块段内）：下标 x + 16y + 256z，字节升序、字节内位 7→0。
    顺序只影响谁先谁后；任何顺序下每对相邻炮身块都会断一侧。"""
    def idx(b):
        x, y, z = to_struct(b.r, b.u, b.f)
        i = x + 16 * y + 256 * z
        return (i // 8, -(i % 8))
    return sorted(blocks, key=idx)


def vs_relocate(blocks):
    """模拟 VS RelocationUtilKt.relocateBlock 逐格：先存 BE NBT、removeBlockEntity，再 LevelChunk.setBlockState(from, AIR) →
    服务端 onRemove → CBC BigCannonBaseBlock.onRemoveCannon：沿炮轴两侧、仍在世界里的同材质炮身块，把朝这一格的 Connections
    清掉（setConnectedFace(·, false)）。搬到船坞的是各自被存下时的 NBT。返回船坞里的方块（新 Block，nbt 深拷贝）。"""
    import copy
    world = {b.key(): copy.deepcopy(b) for b in blocks}
    yard = {}
    for b in vs_order(blocks):
        w = world.pop(b.key())
        yard[b.key()] = copy.deepcopy(w)
        if not is_cannon(w):
            continue
        for df, face in ((1, "north"), (-1, "south")):   # 邻块朝这一格的面
            n = world.get((w.r, w.u, w.f + df))
            if n is not None and is_cannon(n) and conn(n, face):
                n.nbt = dict(n.nbt)
                n.nbt["Connections"] = [x for x in n.nbt["Connections"] if x != face]
    return [yard[b.key()] for b in blocks]


def restamp(moved, blueprint):
    """GroundTankBuild.restampData：建船后按蓝图把 BE 数据在船坞里再写一遍（此后不再有方块被移出世界）。"""
    import copy
    src = {b.key(): b for b in blueprint}
    out = []
    for b in moved:
        b = copy.deepcopy(b)
        if src[b.key()].nbt is not None:
            b.nbt = copy.deepcopy(src[b.key()].nbt)
        out.append(b)
    return out


def broken_links(blocks):
    """炮身相邻对里 Connections 不互指的对数。"""
    by = {b.key(): b for b in blocks}
    n = 0
    for b in blocks:
        c = by.get((b.r, b.u, b.f + 1))
        if is_cannon(b) and c is not None and is_cannon(c) and not linked(b, c, 1):
            n += 1
    return n


def cbc_cannon(blocks):
    """CBC MountedBigCannonContraption.collectCannonBlocks（炮座组炮，TK-005 assemblyPos = 耳轴格）：从耳轴沿炮轴两头走，
    只走 Connections 互指的炮身块；两头开口类型相同（都 OPEN）→ invalidCannon。返回 (组成, 炮长)。"""
    by = {b.key(): b for b in blocks}
    start = by.get(TRUNNION)
    if start is None or not is_cannon(start):
        return False, 0
    length, ends = 1, []
    for df in (1, -1):
        cur, end = start, "OPEN"
        while True:
            nxt = by.get((cur.r, cur.u, cur.f + df))
            if nxt is None or not linked(cur, nxt, df):
                break
            cur, length = nxt, length + 1
            end = "CLOSED" if cur.name == BREECH_ID else "OPEN"
            if end != "OPEN":
                break
        ends.append(end)
    return ends[0] != ends[1], length


def check(blocks, meta=None, verbose=False):
    """返回 [(ok, 名称, 说明)]。"""
    res = []

    def add(ok, name, info=""):
        res.append((bool(ok), name, info))

    by = {}
    dup = 0
    for b in blocks:
        if b.key() in by:
            dup += 1
        by[b.key()] = b
    add(dup == 0, "no-overlap", f"重复格 {dup}")
    # 履带：两侧同数、连续、朝前、侧别、端格标志、侧裙
    rows = {}
    for b in blocks:
        if b.name == TRACK_ID:
            rows.setdefault(b.r, []).append(b)
    sides_ok = set(rows) == {2, -2}
    add(sides_ok, "tracks-two-sides", f"履带列 r={sorted(rows)}")
    if sides_ok:
        L, R = sorted(x.f for x in rows[-2]), sorted(x.f for x in rows[2])
        add(L == R and L == list(range(L[0], L[-1] + 1)), "tracks-symmetric-contiguous", f"左 {L} 右 {R}")
        add(all(x.props.get("facing") == "south" for x in rows[2] + rows[-2]), "tracks-face-forward")
        add(all(x.props.get("side") == "right" for x in rows[2]) and all(x.props.get("side") == "left" for x in rows[-2]),
            "tracks-side-outward", "r>0 = 右")
        okf = all(x.props.get("front") == str(x.f < max(L)).lower() and x.props.get("back") == str(x.f > min(L)).lower()
                  for x in rows[2] + rows[-2])
        add(okf, "tracks-end-flags")
        add(all(x.props.get("skirt") == "true" for x in rows[2] + rows[-2]), "tracks-skirts")
        add(all(x.u == 0 for x in rows[2] + rows[-2]), "tracks-one-layer")
    cores = [b for b in blocks if b.name == CORE_ID]
    add(len(cores) == 1 and cores[0].props.get("facing") == "south" and cores[0].key() == CORE and cores[0].u == 0,
        "core-forward", f"核心 {[c.key() for c in cores]}")
    comps = [b for b in blocks if b.name == COMPANION_ID]
    beside = len(comps) == 1 and comps[0].u == MOUNT[1] and abs(comps[0].r - MOUNT[0]) + abs(comps[0].f - MOUNT[2]) == 1
    add(beside and comps[0].props.get("facing") == "up" and not any(b.name == TEL_ID for b in blocks), "companion-beside-mount",
        f"cannon_companion 朝上、水平贴炮座 {[c.key() for c in comps]}（不再用 ordinance_tel）")
    add(sum(b.name == SCHEMATIC_ID for b in blocks) == 1 and sum(b.name == MANAGER_ID for b in blocks) == 1
        and all(b.u == 0 for b in blocks if b.name in (SCHEMATIC_ID, MANAGER_ID)), "taov-ai-blocks",
        "车体层各一个 ai_schematic（蓝图原点）与 ai_manager")
    mount = by.get(MOUNT)
    add(mount is not None and mount.name == MOUNT_ID and mount.props.get("vertical_direction") == "down"
        and mount.props.get("facing") == "south", "mount-floor-facing")
    above2 = (MOUNT[0], MOUNT[1] + 2, MOUNT[2])
    above1 = (MOUNT[0], MOUNT[1] + 1, MOUNT[2])
    add(above1 in by and not is_cannon(by[above1]) and above2 == TRUNNION and above2 in by and by[above2].name == CHAMBER_ID,
        "mount-assembles-trunnion", "CBC 炮座在上方第 2 格组炮（上 1 格是炮塔地板，上 2 格弹室 = 耳轴）")
    # 炮身
    gun = sorted([b for b in blocks if b.name in (BREECH_ID, CHAMBER_ID, BARREL_ID)], key=lambda x: x.f)
    fs = [g.f for g in gun]
    line = all(g.r == 0 and g.u == TRUNNION[1] for g in gun) and fs == list(range(fs[0], fs[-1] + 1))
    add(line and gun[0].name == BREECH_ID and gun[-1].name == BARREL_ID
        and [g.name for g in gun[1:3]] == [CHAMBER_ID, CHAMBER_ID] and all(g.name == BARREL_ID for g in gun[3:]),
        "gun-layout", " ".join(g.name.split(":")[1] for g in gun))
    conn_ok = True
    for g in gun:
        want = (["north"] if g.f > fs[0] else []) + (["south"] if g.f < fs[-1] else [])
        have = (g.nbt or {}).get("Connections")
        conn_ok &= have == want and g.props.get("facing") == "south"
    add(conn_ok, "gun-connections", "BE Connections 两两对称（钢炮生存放置不自动连，蓝图必须带）")
    gp = gun_physics(blocks)
    add(gp["safe"] and not gp["squib"] and gp["spread"] <= STEEL_MIN_SPREAD + 1e-9 and gp["muzzle_bpt"] == 8.0,
        "gun-cbc-rules", f"初速 {gp['muzzle_bpt']} 格/tick、应力 {gp['stress']}≤{QF_BREECH_STRENGTH}、散布 {gp['spread']}、卡膛 {gp['squib']}")
    # 组装：companion 泛洪只吃炮塔装甲；炮由炮座单独组成 8 格；炮管胶盒正好盖住炮身、不碰装甲
    cap = create_capture(blocks)
    want = {b.key() for b in blocks if b.group == "turret"}
    add(cap == want, "turret-capture-exact", f"多吃 {sorted(cap - want)} 少吃 {sorted(want - cap)}")
    ok_c, n_c = cbc_cannon(blocks)
    add(ok_c and n_c == len(gun), "cbc-gun-from-mount", f"炮座从耳轴组炮 {'成' if ok_c else '失败'} {n_c} 格")
    lo, hi = GLUE[GUN_GLUE]
    in_gun_box = {b.key() for b in blocks if all(lo[i] <= b.key()[i] <= hi[i] for i in range(3))}
    add(in_gun_box == {g.key() for g in gun}, "gun-glued", f"炮管胶盒 {lo}..{hi} 只含炮身 {len(in_gun_box)}/{len(gun)} 格")
    # 质量 / 重心
    m_hull, c_hull = com([b for b in blocks if b.group == "hull"])
    m_all, c_all = com(blocks)
    tr = [b for b in blocks if b.name == TRACK_ID]
    track_f = (min(b.f for b in tr), max(b.f for b in tr)) if tr else (0, 0)
    for tag, m, c in (("组装后（炮塔是结构实体，不计入 VS 质量）", m_hull, c_hull), ("组装前", m_all, c_all)):
        add(abs(c[0]) <= 0.05, f"com-lateral[{tag[:3]}]", f"r={c[0]:+.3f} m")
        add(track_f[0] - 0.5 + 1.0 <= c[2] <= track_f[1] + 0.5 - 1.0, f"com-between-wheels[{tag[:3]}]",
            f"f={c[2]:+.2f} m（接地 {track_f[0] - 0.5}..{track_f[1] + 0.5}）")
        add(c[1] <= (1.6 if tag.startswith("组装后") else 2.0), f"com-low[{tag[:3]}]", f"h={c[1]:.2f} m，质量 {m / 1000:.1f} t")
    add(35000 <= m_hull <= 60000, "mass-hull-range", f"{m_hull / 1000:.1f} t（TR 仿真重型已验 30–60 t；T-72 41.5 t）")
    # 尺寸（BlueprintIO 内置蓝图上限；BOUNDARIES：玩家船无尺寸上限，这里不放宽任何上限）
    keys = [b.key() for b in blocks]
    ext = [max(k[i] for k in keys) - min(k[i] for k in keys) + 1 for i in range(3)]
    add(len(blocks) <= 2500 and ext[2] <= 64 and ext[0] <= 48 and ext[1] <= 24, "size-within-limits",
        f"{len(blocks)} 格，宽 {ext[0]} 高 {ext[1]} 长 {ext[2]}")
    hmax = max(s[4] for b in blocks if b.group != "gun" for s in shapes(b))
    add(2.4 <= hmax <= 3.6, "low-turret", f"车高 {hmax:.2f} m（TAOV 炮在炮座上 2 格，比 T-72 2.23 m 高一层）")
    width = ext[0]
    length_hull = max(b.f for b in blocks if b.group == "hull" and b.name != DRUM_ID) - min(
        b.f for b in blocks if b.group == "hull" and b.name != DRUM_ID) + 1
    add(width == 5 and length_hull == 7, "hull-size", f"车体 {length_hull}×{width} m")
    # 楔形前装甲：车头两格逐级降低
    front = [max(s[4] for s in shapes(by[(0, 0, f)])) for f in (1, 2, 3)] if all((0, 0, f) in by for f in (1, 2, 3)) else []
    add(len(front) == 3 and (by[(0, 0, 2)].name == GLACIS_STAIRS and by[(0, 0, 3)].name == GLACIS_SLAB), "glacis-wedge",
        "f=2 台阶（后高前低）、f=3 下半砖")
    # 炮塔全向 × 俯仰
    prof = depression_profile(blocks)
    add(max(prof) <= ELEV_REQUIRED + 1e-9 and min(prof) >= ELEV_MIN - 1e-9, "depression-profile",
        f"正前 {prof[0]}°，侧面 {prof[90 // PROFILE_STEP]}°，正后 {prof[180 // PROFILE_STEP]}°，最差 {max(prof)}°")
    worst_up = max(worst_clearance(blocks, az, ELEV_MAX) for az in range(0, 360, PROFILE_STEP))
    add(worst_up < -CLEAR_MARGIN, "elevation-max-clear", f"+{ELEV_MAX}° 最近 {-worst_up:.3f} m")
    if meta is not None:
        add(meta.get("depression") == [float(x) for x in prof], "meta-profile-matches", "蓝图里存的俯角表 = 重算")
    # 出膛点与第一 tick 弹道段在车体外
    hull = hull_boxes(blocks)
    bad = 0
    for az in range(0, 360, PROFILE_STEP):
        lo = prof[az // PROFILE_STEP]
        for el in (lo, 0.0, ELEV_MAX):
            if el > ELEV_MAX:
                continue
            p0 = spawn_point(az, el)
            m1 = muzzle_point(az, el)
            d = [m1[i] - p0[i] for i in range(3)]
            n = math.sqrt(sum(x * x for x in d))
            for t in range(0, 33):
                q = [p0[i] + d[i] / n * (8.0 * t / 32.0) for i in range(3)]
                if any(inside(q, box, 0.0) for box in hull):
                    bad += 1
                    break
    add(bad == 0, "spawn-clear-of-hull", f"出膛点 + 首 tick 8 m 段落在车体里 {bad} 次")
    mz = muzzle_point(0, 0)
    add(abs(mz[1] - (GROUND_CLEAR + TRUNNION[1] + 0.5)) < 1e-6 and 5.0 <= mz[2] <= 6.0, "muzzle-height-reach",
        f"炮口高 {mz[1]:.2f} m，炮口在转台前 {mz[2]:.2f} m")
    if verbose:
        for ok, n, info in res:
            print(("PASS " if ok else "FAIL ") + n + ("  " + info if info else ""))
    return res, prof


# ---------------- 预览（离线渲染）----------------

COLORS = {
    HULL_ID: (86, 92, 50), TURRET_ID: (60, 62, 58), GLACIS_STAIRS: (60, 62, 58), GLACIS_SLAB: (60, 62, 58), HATCH_ID: (120, 122, 118),
    DRUM_ID: (92, 74, 46), TRACK_ID: (52, 50, 44), TEL_ID: (110, 110, 100), CORE_ID: (180, 60, 40),
    MOUNT_ID: (90, 90, 96), BREECH_ID: (70, 72, 78), CHAMBER_ID: (78, 82, 70), BARREL_ID: (82, 86, 72),
}


def gun_boxes(az, el):
    out = []
    for k in range(-2, 6):
        half = SOLID_HALF if k <= 0 else BARREL_HALF
        name = BREECH_ID if k == -2 else CHAMBER_ID if k <= 0 else BARREL_ID
        corners = [rot_gun((k + dk, ds, dv), az, el) for dk in (-0.5, 0.5) for ds in (-half, half) for dv in (-half, half)]
        out.append((name, corners))
    return out


def box_corners(box):
    r0, h0, f0, r1, h1, f1 = box
    return [(r, h, f) for r in (r0, r1) for h in (h0, h1) for f in (f0, f1)]


def rot_turret_box(box, az):
    a = math.radians(az)
    return [(r * math.cos(a) + f * math.sin(a), h, -r * math.sin(a) + f * math.cos(a)) for r, h, f in box_corners(box)]


FACES_IDX = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]


def preview_solids(blocks, az, el):
    """预览用实体：履带画成黑色行走部分 + 橄榄色挡泥板；炮塔 / 炮座随 az 转；炮身随 az、el。"""
    solids = []
    for b in blocks:
        if b.group == "gun":
            continue
        for s in shapes(b):
            if b.name == TRACK_ID:
                lo = (s[0], s[1], s[2], s[3], s[4] - 0.12, s[5])
                top = (s[0], s[4] - 0.12, s[2], s[3], s[4], s[5])
                solids.append((TRACK_ID, box_corners(lo)))
                solids.append((HULL_ID, box_corners(top)))
                continue
            pts = rot_turret_box(s, az) if b.group in ("turret", "mount") else box_corners(s)
            solids.append((b.name, pts))
    return solids + gun_boxes(az, el)


def render(blocks, path, view, az=0.0, el=0.0, size=(900, 560), title="", solids=None):
    """z 缓冲光栅化（2× 超采样）+ 按面编号描边。view = (偏航, 俯仰, 像素/米, 光照方向)。

    solids：可选的实体表，替代 preview_solids(blocks, az, el)；每项 (颜色名, 顶点) = 8 角盒，或 (颜色名, 顶点, 面表) = 凸多面体
    （面 = 顶点序号的凸多边形，如 16 边形轮胎侧面），GV-15 轮式步战车预览用。"""
    import numpy as np
    from PIL import Image, ImageDraw
    ss = 2
    W, H = size[0] * ss, size[1] * ss
    yaw, pitch, scale, light = view
    scale *= ss
    cy, sy = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))
    ll = math.sqrt(sum(x * x for x in light))
    ld = [x / ll for x in light]

    def cam(p):
        r, h, f = p
        x = r * cy - f * sy
        z = r * sy + f * cy
        return x, h * cp + z * sp, -h * sp + z * cp

    zbuf = np.full((H, W), np.inf)
    col = np.zeros((H, W, 3))
    col[:] = (236, 238, 232)
    fid = np.full((H, W), -1, dtype=np.int64)
    face_no = 0
    for item in (preview_solids(blocks, az, el) if solids is None else solids):
        name, corners = item[0], item[1]
        faces = item[2] if len(item) > 2 else FACES_IDX
        base = np.array(COLORS.get(name, (150, 150, 150)), dtype=float)
        ctr = [sum(p[i] for p in corners) / len(corners) for i in range(3)]
        for idx in faces:
            q = [corners[i] for i in idx]
            u = [q[1][i] - q[0][i] for i in range(3)]
            v = [q[-1][i] - q[0][i] for i in range(3)]
            n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
            fc = [sum(p[i] for p in q) / 4 for i in range(3)]
            if sum(n[i] * (fc[i] - ctr[i]) for i in range(3)) < 0:
                n = [-x for x in n]
            nl = math.sqrt(sum(x * x for x in n)) or 1.0
            n = [x / nl for x in n]
            if cam(n)[2] > 1e-9:
                continue
            shade = 0.5 + 0.5 * max(0.0, sum(n[i] * ld[i] for i in range(3)))
            c = base * shade
            pts = [cam(x) for x in q]
            sc = [(W / 2 + x * scale, H * 0.62 - y * scale, d) for x, y, d in pts]
            face_no += 1
            for tri in [(sc[0], sc[k], sc[k + 1]) for k in range(1, len(sc) - 1)]:
                (x0, y0, d0), (x1, y1, d1), (x2, y2, d2) = tri
                den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
                if abs(den) < 1e-9:
                    continue
                xa, xb = int(max(0, math.floor(min(x0, x1, x2)))), int(min(W - 1, math.ceil(max(x0, x1, x2))))
                ya, yb = int(max(0, math.floor(min(y0, y1, y2)))), int(min(H - 1, math.ceil(max(y0, y1, y2))))
                if xa > xb or ya > yb:
                    continue
                X, Y = np.meshgrid(np.arange(xa, xb + 1) + 0.5, np.arange(ya, yb + 1) + 0.5)
                w0 = ((y1 - y2) * (X - x2) + (x2 - x1) * (Y - y2)) / den
                w1 = ((y2 - y0) * (X - x2) + (x0 - x2) * (Y - y2)) / den
                w2 = 1 - w0 - w1
                m = (w0 >= -1e-6) & (w1 >= -1e-6) & (w2 >= -1e-6)
                d = w0 * d0 + w1 * d1 + w2 * d2
                zb = zbuf[ya:yb + 1, xa:xb + 1]
                upd = m & (d < zb - 1e-6)
                zb[upd] = d[upd]
                col[ya:yb + 1, xa:xb + 1][upd] = c
                fid[ya:yb + 1, xa:xb + 1][upd] = face_no
    edge = np.zeros((H, W), dtype=bool)
    edge[:, 1:] |= fid[:, 1:] != fid[:, :-1]
    edge[1:, :] |= fid[1:, :] != fid[:-1, :]
    col[edge] = (34, 36, 30)
    img = Image.fromarray(col.clip(0, 255).astype("uint8")).resize(size, Image.LANCZOS)
    dr = ImageDraw.Draw(img)
    if abs(pitch) < 1e-9:
        gy = size[1] * 0.62 - 0.0
        dr.line([(20, gy), (size[0] - 20, gy)], fill=(150, 150, 140))
    if title:
        dr.text((14, 10), title, fill=(30, 30, 30))
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


def render_all(blocks, prof, out_dir):
    out_dir = Path(out_dir)
    iso = (135.0, 26.0, 46.0, (-0.45, 0.8, 0.5))
    render(blocks, out_dir / "t72_iso.png", iso, title="GV-3 T-72 blueprint  iso (turret 0, gun 0)")
    render(blocks, out_dir / "t72_iso_turret.png", iso, az=40.0, el=8.0, title="turret +40 deg, gun +8 deg")
    render(blocks, out_dir / "t72_side.png", (90.0, 0.0, 56.0, (-0.5, 0.8, 0.3)), title="side (left)")
    render(blocks, out_dir / "t72_front.png", (180.0, 0.0, 80.0, (-0.3, 0.8, 0.5)), size=(600, 420), title="front")
    render(blocks, out_dir / "t72_top.png", (0.0, 90.0, 46.0, (0.3, 0.9, -0.2)), size=(600, 700), title="top")
    render(blocks, out_dir / "t72_rear_depressed.png", (30.0, 20.0, 50.0, (-0.3, 0.8, -0.5)), az=180.0,
           el=prof[180 // PROFILE_STEP], title=f"turret 180 deg at its lowest ({prof[180 // PROFILE_STEP]} deg)")
    try:
        from PIL import Image
        names = ["t72_iso.png", "t72_iso_turret.png", "t72_side.png", "t72_rear_depressed.png"]
        ims = [Image.open(out_dir / n) for n in names]
        w, h = ims[0].size
        sheet = Image.new("RGB", (w * 2, h * 2), (255, 255, 255))
        for i, im in enumerate(ims):
            sheet.paste(im.resize((w, h)), ((i % 2) * w, (i // 2) * h))
        sheet.save(out_dir / "t72_preview.png")
    except Exception as e:  # 预览拼图失败不影响蓝图
        print("preview sheet:", e)


# ---------------- GV-1 闭环台用的车体表（GV-INT：按真蓝图辨识 GroundModel）----------------
HULL_JAVA_REL = Path("tools/ai/ground/T72Hull.java")


def hull_java(blocks):
    """组装后 VS 船里剩下的方块（hull 组：履带 / 车体 / 转台方块 / 核心 / 油桶；炮塔 + 炮 + 炮座是结构实体不计入）→ Java 表。
    车体系 (r, u, f)：r 向右、u 方块层、f 向前；质量 = VS vs_mass；履带格单列（侧别 = r 的符号）。"""
    hull = sorted([b for b in blocks if b.group == "hull"], key=lambda b: (b.u, b.f, b.r))
    rows = [f"\t\t\t{{{b.r}, {b.u}, {b.f}, {mass_of(b.name):.1f}}}" for b in hull]
    tracks = sorted([b for b in blocks if b.name == TRACK_ID], key=lambda b: (b.r, b.f))
    trows = [f"\t\t\t{{{b.r}, {b.f}}}" for b in tracks]
    m, c = com(hull)
    return (
        "package com.yourname.radaraddon.ai.ground;\n\n"
        "/**\n"
        " * GV-3 真蓝图 t72.nbt 组装后留在 VS 船里的方块（hull 组：炮塔 / 炮 / 炮座是结构实体，VS 不计其质量），给 GV-1 闭环台 {@code GroundBench}\n"
        " * 辨识 {@link GroundModel#T72}。由 {@code python tools/ai/ground_blueprint.py gen} 生成（{@code test_ground_blueprint.py} 检查与蓝图一致），勿手改。\n"
        " * 车体系：r 向右（+）、u 方块层（0 = 车体层，方块底面离地 0.5 m）、f 向前（+）；质量 kg 取 VS 2.3.0-beta.10 vs_mass。顶层类，纯 Java。\n"
        " */\n"
        "public final class T72Hull {\n"
        "\tprivate T72Hull() {\n\t}\n\n"
        f"\t/** 组装后质量 kg 与质心（车体系 r / 离地 h / f，m）。 */\n"
        f"\tpublic static final double MASS = {m:.1f}, COM_R = {c[0]:.4f}, COM_H = {c[1]:.4f}, COM_F = {c[2]:.4f};\n"
        "\t/** 每行 {r, u, f, 质量 kg}。 */\n"
        "\tpublic static final double[][] BLOCKS = {\n" + ",\n".join(rows) + "\n\t};\n"
        "\t/** 履带格 {r, f}（侧别 = r 的符号，右 = +）。 */\n"
        "\tpublic static final int[][] TRACKS = {\n" + ",\n".join(trows) + "\n\t};\n"
        "}\n")


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cmd", choices=("gen", "check", "preview"))
    a = ap.parse_args(argv)
    nbt_path = REPO / NBT_REL
    if a.cmd == "gen":
        blocks = build_model()
        res, prof = check(blocks)
        meta = meta_for(blocks, prof)
        data = encode(blocks, meta)
        nbt_path.parent.mkdir(parents=True, exist_ok=True)
        nbt_path.write_bytes(data)
        (REPO / HULL_JAVA_REL).write_text(hull_java(blocks), encoding="utf-8", newline="\n")
        render_all(blocks, prof, REPO / ART_REL)
        print(f"wrote {NBT_REL} ({len(data)} B, {len(blocks)} blocks), {HULL_JAVA_REL}")
    plain, blocks = decode(nbt_path.read_bytes())
    for b in blocks:   # 读回来时按 id 还原分组
        pass
    regroup(blocks)
    res, prof = check(blocks, plain.get("gv"), verbose=True)
    if a.cmd == "preview":
        render_all(blocks, prof, REPO / ART_REL)
    bad = [n for ok, n, _ in res if not ok]
    print(("ALL PASSED" if not bad else f"FAILED {len(bad)}") + f" ({len(res)} checks)")
    return 1 if bad else 0


def regroup(blocks):
    """从 .nbt 读回的方块按模型规则还原质量分组（炮塔 = 胶盒里炮塔层以上；炮座；炮身）。"""
    for b in blocks:
        if b.name in (BREECH_ID, CHAMBER_ID, BARREL_ID):
            b.group = "gun"
        elif b.u >= 1:
            b.group = "turret"
        else:
            b.group = "hull"


if __name__ == "__main__":
    sys.exit(main())
