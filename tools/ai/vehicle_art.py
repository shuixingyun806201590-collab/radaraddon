#!/usr/bin/env python3
"""VART-1：多方块载具美术资产（原版结构模板），程序生成 + 离线校验 + 预览图。

用法（仓库根目录）：
  python tools/ai/vehicle_art.py gen                      # 写 data/radaraddon/structures/vehicle_art/*.nbt
  python tools/ai/vehicle_art.py check                    # 只校验仓库里的 NBT = 当前方块表
  python tools/ai/vehicle_art.py render --jars <目录>     # 出预览到 docs/ai/previews/vart1/（目录含 client.jar、create.jar、
                                                          #   create-big-cannons.jar、copycats.jar，均不入库）
游戏内：/place template radaraddon:vehicle_art/mbt_t72b3 ~ ~ ~（车头朝南 +z）。

坐标：车体系 r 右、u 层、f 前（车头 = 南 +z，右 = 西）；比例约 1 格 ≈ 0.6 m（用户 11-18 默认）。
可动部件：u=1 车体中线 (0,1,0) 是 turret_ring；其上炮塔方块由结构里预置的一块强力胶框住（框以座圈为中心对称，转着放也不偏）；
炮塔里 turret_trunnion 朝南，正上方那格起是 CBC 炮（炮件不进炮塔构件，由耳轴自己组炮，TK-022）。
不含 AI（用户 11-18：“先做模型 不加入AI”）。
"""
from __future__ import annotations

import argparse
import json
import math
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import copycat_shapes as cs  # noqa: E402
from jar_ai_blueprint import read_nbt, write_nbt  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
OUT_REL = Path("src/main/resources/data/radaraddon/structures/vehicle_art")
PREVIEW_REL = Path("docs/ai/previews/vart1")
BS_DIR = REPO / "src/main/resources/assets/radaraddon/blockstates"
DATA_VERSION = 3465  # 1.20.1

M = "radaraddon:"
# 大面积用纯色材质（用户 11-18：装甲块边框纹理“格子感太重”）：车体深橄榄、楔块浅橄榄；本模组 / 面包方块留给爆反、格栅、伪装网、挂件
RHA = "minecraft:green_terracotta"
LIGHT = "minecraft:lime_terracotta"
BOX = "minecraft:green_concrete"
RIV = "minecraft:gray_concrete"
GUN = "minecraft:gray_concrete"
PANEL = M + "spacedarmourlightgreen"     # 带边框纹理的面板：只做凸起面板，跟纯色底子成对比（学 createmod 拼法）
LAMP = "minecraft:sea_lantern"
GRATE = "minecraft:iron_trapdoor"
LOG = "minecraft:spruce_log"
SMOKE3 = M + "smokelaunchersanxing"
PLAIN = {RHA, LIGHT, BOX, RIV}
NERA = M + "neralightgreen"
ERA_LIGHT = M + "neralightgray"
CHAIN = "minecraft:chain"
GRILLE = M + "fencearmourtoplightgreen"
NET = M + "forestcamo"
SIGHT = M + "tankperiscope_2"
MG = M + "heavymachinegunstandlow"
AGS = M + "heavymachinegun_2standlow"
SMOKE = M + "multiplesmokelauncherfuhe"
ATGM = M + "antitankmissilelaunchersixing"
TRACK = M + "track_heavy"
RING = M + "turret_ring"
TRUNNION = M + "turret_trunnion"
CBC = "createbigcannons:"
CC = "copycats:"

# 外部模组方块白名单（不在本模组 blockstates 里的 ID 只许这些）
EXTERNAL = PLAIN | {CHAIN, GRATE, "create:shaft", CBC + "steel_quickfiring_breech", CBC + "steel_cannon_chamber", CBC + "steel_cannon_barrel",
            CBC + "steel_autocannon_breech", CBC + "steel_autocannon_recoil_spring", CBC + "steel_autocannon_barrel",
            CC + "copycat_slope", CC + "copycat_slope_layer", CC + "copycat_layer", CC + "copycat_slice", CC + "copycat_beam"}

SIDES = {1: "west", -1: "east"}   # +r = 西


class B:
    def __init__(self, name, props=None, nbt=None):
        self.name, self.props, self.nbt = name, dict(props or {}), nbt


class Model:
    def __init__(self, key):
        self.key = key
        self.cells = {}   # (r,u,f) -> B
        self.turret = set()
        self.deck_free = set()
        self.ring_f = 0

    def put(self, r, u, f, name, props=None, nbt=None):
        self.cells[(r, u, f)] = B(name, None if name in PLAIN else props, nbt)

    def face(self, r, u, f, name, facing="south", **kw):
        self.put(r, u, f, name, {"facing": facing, **kw})

    def cc(self, r, u, f, kind, mat=RHA, **props):
        self.put(r, u, f, CC + kind, {k: str(v).lower() if isinstance(v, bool) else str(v) for k, v in props.items()},
                 cs.copycat_nbt(mat))

    # 炮塔件：记进 turret，胶框按它们的外包盒自动算（座圈上方、不含车体）
    def tput(self, r, u, f, name, props=None, nbt=None):
        self.put(r, u, f, name, props, nbt)
        self.turret.add((r, u, f))

    def tface(self, r, u, f, name, facing="south", **kw):
        self.tput(r, u, f, name, {"facing": facing, **kw})

    def tc(self, r, u, f, kind, mat=RHA, **props):
        self.cc(r, u, f, kind, mat, **props)
        self.turret.add((r, u, f))

    @property
    def glue(self):
        if not self.turret:
            return []
        ks = list(self.turret)
        return [(tuple(min(k[i] for k in ks) for i in range(3)), tuple(max(k[i] for k in ks) for i in range(3)))]

    def remove(self, r, u, f):
        self.cells.pop((r, u, f), None)


# ---------------- 车体（两台共用：T-72 系底盘） ----------------
# v5（用户 11-18“你看不出来和图片的差别吗”）：按参考图实测（负重轮 ≈ 0.7 格）改为 1 格 ≈ 0.85 m；
# 每侧 8 格履带 = 诱导轮 + 6 负重轮 + 主动轮（同真车）；细节一律在格内用 copycat 薄板 / 细条 / 细梁 / 斜面拼。
F_REAR, F_FRONT = -4, 3
SHAFT = "create:shaft"           # 4 px 居中细杆：主炮 / 机炮炮管


def hull(m: Model, bmpt=False):
    """履带 = 本模组 track_heavy（关自带沙色侧裙；负重轮 / 诱导轮 / 主动轮 / 环带由 GeckoLib 画）。
    v7（用户“整体的模型就不像”）：车体压低一格——座圈在 u=0，车体顶只是 u=1 底部 4 px 甲板（离地 ≈ 1.5 m），炮塔坐在甲板上。"""
    for side in (1, -1):
        r = 2 * side
        hug = SIDES[-side]
        for f in range(F_REAR, F_FRONT + 1):
            m.put(r, 0, f, TRACK, {"facing": "south", "side": "right" if side > 0 else "left",
                                   "front": str(f < F_FRONT).lower(), "back": str(f > F_REAR).lower(), "skirt": "false"})
            # 挡泥板上一排储物箱 / 油箱（半格上下，三材质 × 三高度轮换），两头只留挡泥板
            if F_REAR + 1 <= f <= F_FRONT - 1:
                k = f % 3
                m.cc(r, 1, f, "copycat_layer", (RHA, BOX, PANEL)[k], facing="up", layers=(3, 2, 3)[k])
            else:
                m.cc(r, 1, f, "copycat_layer", RHA, facing="up", layers=1)
            # 侧裙：贴履带外侧 4 px 薄条盖上段履带；T-72B3 中前段浅灰爆反块（高低错落），BMPT 最前两格深色爆反
            if bmpt:
                mat = NERA if f >= F_FRONT - 1 else RHA
            else:
                mat = ERA_LIGHT if f >= -2 else RHA
            m.cc(3 * side, 0, f, "copycat_slice", mat, facing=hug, half="top", layers=2 if mat == RHA or f % 2 else 3)
    for r in (-1, 0, 1):
        for f in range(F_REAR, F_FRONT):
            m.put(r, 0, f, RHA)
        # 车首：上首装甲 = 下 8 px 竖直 + 上 8 px 斜面；推土铲
        m.cc(r, 0, F_FRONT, "copycat_slope_layer", NERA, facing="north", layers=6)
        m.cc(r, 0, F_FRONT + 1, "copycat_slice", RIV, facing="north", half="bottom", layers=3)
        # 车尾：竖板；上沿两侧附加油桶，中间自救木
        m.cc(r, 0, F_REAR - 1, "copycat_beam", LOG if r == 0 else BOX, axis="x")       # 贴车尾的油桶 / 自救木
    # 甲板（u=1 底部 4 px），炮塔转动范围留空；发动机舱格栅（铁活板门）
    for r in (-1, 0, 1):
        for f in range(F_REAR, F_FRONT):
            if (r, f) in m.deck_free:
                continue
            if f in (F_REAR, F_REAR + 1):
                m.put(r, 1, f, GRATE, {"facing": "north", "half": "bottom", "open": "false", "powered": "false",
                                       "waterlogged": "false"})
            else:
                m.cc(r, 1, f, "copycat_layer", RHA, facing="up", layers=2)
    m.put(0, 0, m.ring_f, RING)


def shift_turret(m: Model, df):
    """炮塔件整体沿 f 平移 df（炮塔按座圈 f=0 搭，再挪到 ring_f）。"""
    moved = {(k[0], k[1], k[2] + df): m.cells.pop(k) for k in sorted(m.turret)}
    m.cells.update(moved)
    m.turret = set(moved)


def cannon_tube(m: Model, r, u, f0, f1, sleeve=(), mat=GUN):
    """装饰炮管：create:shaft（4 px）沿 z，sleeve 里的格用 copycat 细梁（8 px，抽烟器鼓包）。"""
    for f in range(f0, f1 + 1):
        if f in sleeve:
            m.tc(r, u, f, "copycat_beam", mat, axis="z")
        else:
            m.tput(r, u, f, SHAFT, {"axis": "z"})


# ---------------- T-72B3 类主战坦克 ----------------

def build_mbt():
    m = Model("mbt_t72b3")
    m.ring_f = -1                     # 炮塔中心在车体中部偏后一点，前面留一段平甲板（同真车）
    m.deck_free = {(r, f) for r in (-1, 0, 1) for f in range(-3, 3)}
    hull(m)
    # 炮塔（v8，用户“做得像无炮塔坦歼”）：一块独立坐在车体上的炮塔——侧面竖直、底下留 2 px 座圈缝（贴顶的厚板），
    # 四角矮一截收圆；正面是一堵高墙（楔块在炮塔顶高度向前探），炮从正面防盾伸出；尾舱略低后探
    # 圆顶：每格下 12 px 竖直、上 4 px 斜收向中心（slope_layer 7 层），四角矮一截（6 层），中心最高
    dome = {(0, 0): None, (0, 1): None,
            (1, 0): ("east", 7), (-1, 0): ("west", 7), (1, 1): ("east", 7), (-1, 1): ("west", 7),
            (0, -1): ("north", 7), (1, -1): ("east", 6), (-1, -1): ("west", 6)}
    for (r, f), sh in dome.items():
        if sh is None:
            m.tput(r, 1, f, RHA)
        else:
            m.tc(r, 1, f, "copycat_slope_layer", RHA, facing=sh[0], layers=sh[1])
    for r in (-1, 0, 1):
        m.tc(r, 1, -2, "copycat_slope_layer", BOX, facing="north", layers=6)   # 尾舱：后低前高
    for side in (1, -1):                                                        # Kontakt-5 楔块：前脸高 12 px，顶面向后抬
        m.tc(side, 1, 2, "copycat_slope_layer", LIGHT, facing="north", layers=7)
    m.tc(0, 1, 2, "copycat_beam", RHA, axis="z")                             # 防盾
    cannon_tube(m, 0, 1, 3, 8, sleeve=(5,))
    # 炮塔顶：车长机枪、炮长瞄准镜箱、舱盖、凸起面板、烟幕弹、尾舱伪装网、天线
    m.tface(-1, 2, -1, MG)
    m.tc(1, 2, 0, "copycat_slice", BOX, facing="south", half="bottom", layers=4)
    m.tc(1, 2, -1, "copycat_layer", BOX, facing="up", layers=1)
    m.tc(0, 2, 0, "copycat_layer", PANEL, facing="up", layers=1)
    for side in (1, -1):
        m.tface(side, 2, 1, SMOKE3)
    for r in (-1, 0, 1):
        m.tput(r, 2, -2, NET, {"face": "floor", "facing": "south"})
    m.tput(0, 2, -1, CHAIN, {"axis": "y"})
    m.tput(0, 3, -1, CHAIN, {"axis": "y"})
    shift_turret(m, m.ring_f)
    # 前挡泥板大灯
    for side in (1, -1):
        m.cc(2 * side, 1, F_FRONT, "copycat_slice", LAMP, facing="south", half="bottom", layers=2)
    return m


# ---------------- BMPT 类火力支援车 ----------------

def build_bmpt():
    m = Model("bmpt_terminator")
    m.deck_free = {(r, f) for r in (-1, 0, 1) for f in range(-3, 3)}
    hull(m, bmpt=True)
    # 紧凑武器站：独立方箱（侧面竖直、底下 2 px 缝），前脸高墙 + 浅色顶沿
    for r in (-1, 0, 1):
        for f in (-3, -2, -1, 0):
            m.tc(r, 1, f, "copycat_layer", RHA, facing="down", layers=6 if abs(r) == 1 and f in (-3, 0) else 7)
        m.tc(r, 1, 1, "copycat_slope_layer", LIGHT, facing="north", layers=7)
    # 双 30 mm 机关炮：u=2 两根 4 px 细条贴中列两边，炮架在中列
    m.tc(0, 2, -1, "copycat_slice", RHA, facing="south", half="bottom", layers=4)
    for side in (1, -1):
        for f in range(-1, 4):
            m.tc(side, 2, f, "copycat_slice", GUN, facing=SIDES[-side], half="bottom", layers=2)
    # 两侧导弹发射筒（上下两层，武器站后段两侧）
    for side in (1, -1):
        m.tface(side, 2, -2, ATGM)
        m.tface(side, 3, -2, ATGM)
    # 舱盖、车长瞄准镜（高杆）、天线
    m.tc(0, 2, -2, "copycat_layer", BOX, facing="up", layers=1)
    m.tput(0, 2, -3, CHAIN, {"axis": "y"})
    m.tc(0, 3, -3, "copycat_slice", BOX, facing="south", half="bottom", layers=4)
    # 车首两侧挡泥板上的榴弹发射器
    for side in (1, -1):
        m.face(2 * side, 1, F_FRONT, AGS)
    return m


MODELS = (build_mbt, build_bmpt)


# ---------------- 结构 NBT ----------------

def _v(v):
    if isinstance(v, bool):
        return (1, 1 if v else 0)
    if isinstance(v, int):
        return (3, v)
    if isinstance(v, float):
        return (6, __import__("struct").pack(">d", v))
    if isinstance(v, str):
        return (8, v)
    if isinstance(v, dict):
        return (10, {k: _v(x) for k, x in v.items()})
    if isinstance(v, list):
        if not v:
            return (9, (8, []))
        inner = [_v(x) for x in v]
        return (9, (inner[0][0], [x[1] for x in inner]))
    raise TypeError(v)


def frame(m):
    rs = [k[0] for k in m.cells]
    fs = [k[2] for k in m.cells]
    return max(rs), min(fs)


def to_struct(m, r, u, f):
    rmax, fmin = frame(m)
    return (rmax - r, u, f - fmin)


def encode(m: Model) -> bytes:
    palette, index, entries = [], {}, []
    cells = sorted(m.cells.items(), key=lambda kv: to_struct(m, *kv[0]))
    xs = [to_struct(m, *k) for k, _ in cells]
    size = [max(p[i] for p in xs) + 1 for i in range(3)]
    for (k, b), p in zip(cells, xs):
        key = (b.name, tuple(sorted(b.props.items())))
        if key not in index:
            index[key] = len(palette)
            e = {"Name": (8, b.name)}
            if b.props:
                e["Properties"] = (10, {a: (8, v) for a, v in sorted(b.props.items())})
            palette.append(e)
        e = {"pos": (9, (3, list(p))), "state": (3, index[key])}
        if b.nbt is not None:
            e["nbt"] = _v(b.nbt)
        entries.append(e)
    ents = []
    for lo, hi in m.glue:
        a, c = to_struct(m, *lo), to_struct(m, *hi)
        mn = [min(a[i], c[i]) for i in range(3)]
        mx = [max(a[i], c[i]) + 1 for i in range(3)]
        ring = to_struct(m, 0, 0, m.ring_f)
        pos = [ring[0] + 0.5, float(mn[1]), ring[2] + 0.5]
        nbt = {"id": "create:super_glue", "Pos": [float(x) for x in pos],
               "From": [float(mn[i] - pos[i]) for i in range(3)], "To": [float(mx[i] - pos[i]) for i in range(3)]}
        ents.append({"pos": _v([float(x) for x in pos]), "blockPos": (9, (3, [int(math.floor(x)) for x in pos])),
                     "nbt": _v(nbt)})
    root = {"DataVersion": (3, DATA_VERSION), "size": (9, (3, size)), "palette": (9, (10, palette)),
            "blocks": (9, (10, entries)), "entities": (9, (10, ents))}
    return write_nbt("", root)


# ---------------- 校验 ----------------

def check(m: Model):
    rows = []
    path = REPO / OUT_REL / (m.key + ".nbt")
    rows.append((path.is_file() and path.read_bytes() == encode(m), f"{m.key}:file", "NBT = 当前方块表（gen 重写）"))
    bad = sorted({b.name for b in m.cells.values()
                  if not ((b.name.startswith(M) and (BS_DIR / (b.name[len(M):] + ".json")).is_file()) or b.name in EXTERNAL)})
    rows.append((not bad, f"{m.key}:ids", "全是已注册方块（本模组 blockstates / 白名单）" + (f"；未知 {bad}" if bad else "")))
    ccs = [b for b in m.cells.values() if b.name.startswith(CC)]
    ok = all(b.nbt and b.nbt["Item"]["id"] == b.nbt["Material"]["Name"] for b in ccs)
    rows.append((ok, f"{m.key}:copycat-item", f"copycat {len(ccs)} 个都带同材质 Item"))
    (lo, hi), = m.glue
    inside = lambda k: all(lo[i] <= k[i] <= hi[i] for i in range(3))  # noqa: E731
    stray = [k for k in m.cells if inside(k) and k not in m.turret]
    rows.append((m.cells.get((0, 0, m.ring_f), B("")).name == RING and lo[1] >= 1 and not stray, f"{m.key}:glue",
                 f"座圈 (0,0,{m.ring_f})；胶框 {lo}–{hi} 框住炮塔 {len(m.turret)} 格，不含车体 / 别的方块" + (f"；混入 {stray}" if stray else "")))
    rmax, fmin = frame(m)
    size = [rmax - min(k[0] for k in m.cells) + 1, max(k[1] for k in m.cells) + 1, max(k[2] for k in m.cells) - fmin + 1]
    rows.append((size[0] <= 7 and size[1] <= 5 and 10 <= size[2] <= 14, f"{m.key}:size",
                 f"宽×高×长 = {size[0]}×{size[1]}×{size[2]} 格（≈ {size[0]*0.85:.1f}×{size[1]*0.85:.1f}×{size[2]*0.85:.1f} m）"))
    return rows


# ---------------- 预览（tools/ai/mc-render） ----------------

def _material_texture(assets, mc, name):
    vs = mc.variants(assets, name, {"facing": "south"}) or mc.variants(assets, name, {})
    tex = assets.model(vs[0][0])["textures"] if vs else {}
    for k in ("all", "side", "south", "north", "texture", "0", "particle"):
        if k in tex:
            return tex[k]
    return next(iter(tex.values()), "minecraft:block/stone")


def _obj(name, props):
    """copycat 外形 → OBJ 文本（真斜面；每面按主法向平面投影取贴图坐标）。"""
    out, vi = ["usemtl #t"], 1
    for v, faces in cs.polys(name, props):
        c = [sum(p[i] for p in v) / len(v) for i in range(3)]
        for f in faces:
            pts = [v[i] for i in f]
            a = [pts[1][i] - pts[0][i] for i in range(3)]
            b = [pts[2][i] - pts[0][i] for i in range(3)]
            n = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
            if sum(n[i] * (pts[0][i] - c[i]) for i in range(3)) < 0:
                pts = pts[::-1]
                n = [-x for x in n]
            ax = max(range(3), key=lambda i: abs(n[i]))
            uax = [k for k in range(3) if k != ax]
            for q in pts:
                out.append("v %.4f %.4f %.4f" % tuple(q))
                out.append("vt %.4f %.4f" % (q[uax[0]], 1 - q[uax[1]] if uax[1] == 1 else q[uax[1]]))
            out.append("f " + " ".join(f"{vi + k}/{vi + k}" for k in range(len(pts))))
            vi += len(pts)
    return "\n".join(out) + "\n"


GEO = REPO / "src/main/resources/assets/radaraddon/geo/track_heavy.geo.json"
FACE_FLIP = {"north": "south", "south": "north", "east": "west", "west": "east", "up": "up", "down": "down"}


def _geo_bones():
    g = json.loads(GEO.read_text())["minecraft:geometry"][0]
    return {b["name"]: b for b in g["bones"]}


def track_parts(bones, kind, right):
    """本模组履带活动件的静止姿态 → 预览模型元素（朝南）：中间格双负重轮，车头格诱导轮，车尾格主动轮；每格下段 / 上段各 4 块履带板。
    GeckoLib 约定：车头 = −Z、外侧 = +X、原点 = 方块底面中心；诱导轮静止位 z −16、主动轮 +16（渲染器 posZ ∓16 放进本格）。"""
    def cubes(name, dz=0.0, dy=0.0):
        for c in bones[name].get("cubes", []):
            yield c, dz, dy
    parts = []
    if kind == "front":
        parts += list(cubes("idler", 16.0))
    elif kind == "rear":
        parts += list(cubes("sprocket", -16.0))
    else:
        parts += list(cubes("road"))
    for z in (-6.0, -2.0, 2.0, 6.0):                       # 下段履带板（节距 4 px）
        parts += list(cubes("link", z))
    if kind == "mid":
        for z in (-6.0, -2.0, 2.0, 6.0):                   # 上段（压在负重轮顶上）
            parts += list(cubes("link", z, 16.5))
    sx = -1 if right else 1                                 # 右侧外侧 = 西（−x）
    els = []
    for c, dz, dy in parts:
        ox, oy, oz = c["origin"]
        w, h, d = c["size"]
        xs = sorted((8 + sx * ox, 8 + sx * (ox + w)))
        zs = sorted((8 - (oz + dz), 8 - (oz + d + dz)))
        el = {"from": [xs[0], oy + dy, zs[0]], "to": [xs[1], oy + h + dy, zs[1]], "faces": {}}
        for fn, fv in c["uv"].items():
            u, v = fv["uv"]
            uw, vh = fv["uv_size"]
            key = fn if not (fn in ("east", "west") and sx < 0) else FACE_FLIP[fn]
            key = FACE_FLIP[key] if key in ("north", "south") else key
            el["faces"][key] = {"texture": "#t", "uv": [u / 4, v / 4, (u + uw) / 4, (v + vh) / 4]}
        rot = c.get("rotation")
        if rot and rot[0]:
            px, py, pz = c["pivot"]
            el["rotation"] = {"origin": [8 + sx * px, py + dy, 8 - (pz + dz)], "axis": "x", "angle": -rot[0]}
        els.append(el)
    return {"textures": {"t": "radaraddon:block/track", "particle": "radaraddon:block/track"}, "elements": els}


def render(models, jars: Path, out: Path):
    sys.path.insert(0, str(REPO / "tools/ai/mc-render"))
    import mc_render as mc  # noqa: E402
    srcs = [jars / "client.jar", REPO / "src/main/resources", jars / "create.jar", jars / "create-big-cannons.jar",
            jars / "copycats.jar"]
    assets = mc.Assets(",".join(str(s) for s in srcs))
    tmp = Path(tempfile.mkdtemp(prefix="vart1-"))
    (tmp / "assets/vart/blockstates").mkdir(parents=True)
    (tmp / "assets/vart/models/block").mkdir(parents=True)
    out.mkdir(parents=True, exist_ok=True)
    written = []
    n = 0

    def standin(model_json, obj=None):
        nonlocal n
        n += 1
        if obj is not None:
            (tmp / f"assets/vart/models/block/s{n}.obj").write_text(obj)
            model_json = {"loader": "forge:obj", "model": f"vart:models/block/s{n}.obj", "textures": model_json}
        (tmp / f"assets/vart/models/block/s{n}.json").write_text(json.dumps(model_json))
        (tmp / f"assets/vart/blockstates/s{n}.json").write_text(json.dumps({"variants": {"": {"model": f"vart:block/s{n}"}}}))
        return f"vart:s{n}"

    bones = _geo_bones()

    def track_state(b):
        """多部件：履带方块自己的静态模型（侧裙 / 安装板）+ 活动件静止姿态。"""
        right = b.props["side"] == "right"
        kind = "front" if b.props["front"] == "false" else "rear" if b.props["back"] == "false" else "mid"
        key = ("track", right, kind, b.props["skirt"])
        if key not in cache:
            nonlocal n
            n += 1
            (tmp / f"assets/vart/models/block/s{n}.json").write_text(json.dumps(track_parts(bones, kind, right)))
            ref, rx, ry, _ = mc.variants(assets, TRACK, b.props)[0]
            (tmp / f"assets/vart/blockstates/s{n}.json").write_text(json.dumps({"multipart": [
                {"apply": {"model": ref, "x": rx, "y": ry}}, {"apply": {"model": f"vart:block/s{n}"}}]}))
            cache[key] = f"vart:s{n}"
        return cache[key]

    cache = {}
    for build in models:
        m = build()
        lines = []
        for (r, u, f), b in m.cells.items():
            x, y, z = to_struct(m, r, u, f)
            if b.name.startswith(CC):
                key = (b.name, tuple(sorted(b.props.items())), b.nbt["Material"]["Name"])
                if key not in cache:
                    tex = _material_texture(assets, mc, key[2])
                    cache[key] = standin({"t": tex, "particle": tex}, _obj(b.name, b.props))
                st = cache[key]
            elif b.name == TRACK:
                st = track_state(b)
            else:
                st = b.name + ("[" + ",".join(f"{k}={v}" for k, v in sorted(b.props.items())) + "]" if b.props else "")
            lines.append(f"{x} {y} {z} {st}")
        bl = tmp / f"{m.key}.txt"
        bl.write_text("\n".join(lines))
        dst = out / f"{m.key}.png"
        cmd = [sys.executable, str(REPO / "tools/ai/mc-render/mc_render.py"), "--assets",
               ",".join([str(tmp)] + [str(s) for s in srcs]), "--blocks", str(bl), "--out", str(dst),
               "--view", "iso,side", "--size", "1400x900", "--zoom", "1.05"]
        subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        shutil.rmtree(out / f"{m.key}.scene", ignore_errors=True)   # 渲染器中间文件，不入库
        written += sorted(out.glob(m.key + "*.png"))
    shutil.rmtree(tmp, ignore_errors=True)
    return written


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cmd", choices=["gen", "check", "render"])
    ap.add_argument("--jars", type=Path, help="render：client.jar / create.jar / create-big-cannons.jar / copycats.jar 所在目录")
    a = ap.parse_args(argv)
    models = [b() for b in MODELS]
    if a.cmd == "gen":
        (REPO / OUT_REL).mkdir(parents=True, exist_ok=True)
        for m in models:
            data = encode(m)
            (REPO / OUT_REL / (m.key + ".nbt")).write_bytes(data)
            print(f"wrote {OUT_REL / (m.key + '.nbt')} ({len(data)} B, {len(m.cells)} blocks)")
    rows = [r for m in models for r in check(m)]
    for ok, n, info in rows:
        print(("PASS " if ok else "FAIL ") + n + "  " + info)
    if a.cmd == "render":
        if not a.jars:
            ap.error("render 需要 --jars")
        for p in render(MODELS, a.jars, REPO / PREVIEW_REL):
            print("wrote", p.relative_to(REPO))
    return 0 if all(r[0] for r in rows) else 1


if __name__ == "__main__":
    sys.exit(main())
