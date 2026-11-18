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
RHA = M + "rolledhomogeneousarmourlightgreen"
RIV = M + "rivetedrolledhomogeneousarmourlightgreen"
SPACED = M + "spacedarmourlightgreen"
NERA = M + "neralightgreen"
SLAT = M + "fencearmourlightgreen"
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
EXTERNAL = {CBC + "steel_quickfiring_breech", CBC + "steel_cannon_chamber", CBC + "steel_cannon_barrel",
            CBC + "steel_autocannon_breech", CBC + "steel_autocannon_recoil_spring", CBC + "steel_autocannon_barrel",
            CC + "copycat_slope", CC + "copycat_slope_layer", CC + "copycat_layer", CC + "copycat_slab",
            CC + "copycat_vertical_slice", CC + "copycat_beam"}

SIDES = {1: "west", -1: "east"}   # +r = 西


class B:
    def __init__(self, name, props=None, nbt=None):
        self.name, self.props, self.nbt = name, dict(props or {}), nbt


class Model:
    def __init__(self, key):
        self.key = key
        self.cells = {}   # (r,u,f) -> B
        self.glue = []    # [((r0,u0,f0),(r1,u1,f1))] 含两端格

    def put(self, r, u, f, name, props=None, nbt=None):
        self.cells[(r, u, f)] = B(name, props, nbt)

    def face(self, r, u, f, name, facing="south", **kw):
        self.put(r, u, f, name, {"facing": facing, **kw})

    def cc(self, r, u, f, kind, mat=RHA, **props):
        self.put(r, u, f, CC + kind, {k: str(v).lower() if isinstance(v, bool) else str(v) for k, v in props.items()},
                 cs.copycat_nbt(mat))

    def remove(self, r, u, f):
        self.cells.pop((r, u, f), None)


# ---------------- 车体（两台共用：T-72 系底盘） ----------------
F_REAR, F_FRONT = -6, 5      # 履带排 12 格（≈ 7.2 m）


def hull(m: Model, bmpt=False):
    for side in (1, -1):
        r = 3 * side
        for f in range(F_REAR, F_FRONT + 1):
            m.put(r, 0, f, TRACK, {"facing": "south", "side": "right" if side > 0 else "left",
                                   "front": str(f < F_FRONT).lower(), "back": str(f > F_REAR).lower(), "skirt": "true"})
        # 挡泥板（2 px 顶板）+ 车尾段储物箱（半格）
        for f in range(F_REAR, F_FRONT + 1):
            if -5 <= f <= -1:
                m.cc(r, 1, f, "copycat_slab", SPACED, facing="up", type="bottom")
            else:
                m.cc(r, 1, f, "copycat_layer", RHA, facing="up", layers=1)
        # 侧裙爆反挂板（履带外侧 4 px 竖板）：T-72B3 前段 4 格；BMPT 全长
        f0 = F_REAR + 1 if bmpt else 2
        for f in range(f0, F_FRONT + 1):
            m.cc(4 * side, 0, f, "copycat_layer", NERA, facing=SIDES[side], layers=2)
    for r in range(-2, 3):
        # u=0 下车体；车首下装甲 = 倒挂楔（后侧满高，斜面朝前下）
        for f in range(F_REAR, F_FRONT):
            m.put(r, 0, f, RHA, {"facing": "south"})
        m.cc(r, 0, F_FRONT, "copycat_slope", RHA, facing="north", half="top")
        # 推土铲（车首下方竖板）
        m.cc(r, 0, F_FRONT + 1, "copycat_layer", RIV, facing="south", layers=2)
        # u=1 上车体；车首上装甲 = 两格 26.6° 楔（2 + 6 层），覆爆反
        for f in range(F_REAR, F_FRONT - 1):
            m.put(r, 1, f, RHA, {"facing": "south"})
        m.cc(r, 1, F_FRONT, "copycat_slope_layer", NERA, facing="north", layers=2)
        m.cc(r, 1, F_FRONT - 1, "copycat_slope_layer", NERA, facing="north", layers=6)
    # 发动机舱格栅
    for r in (-1, 0, 1):
        for f in (-5, -4, -3):
            m.put(r, 1, f, GRILLE, {"facing": "south"})
    # 车尾格栅装甲（两层高）
    for r in range(-3, 4):
        for u in (0, 1):
            m.put(r, u, F_REAR - 1, SLAT, {"facing": "south"})
    # 车尾伪装网（摊在发动机舱后段）
    for r in (-2, -1, 0, 1, 2):
        m.put(r, 2, F_REAR, NET, {"face": "floor", "facing": "south"})
    m.put(0, 1, 0, RING)


def glue_turret(m: Model, half_r=2, half_f=4, top=4):
    """以座圈 (0,1,0) 为中心对称的胶框：r ±half_r、u 2..top、f ±half_f。"""
    m.glue.append(((-half_r, 2, -half_f), (half_r, top, half_f)))


def cannon_line(m: Model, u, parts):
    """parts = [(f, name, props)] 朝南一列（r=0）；CBC 方块实体 Connections 按前后邻居。"""
    fs = [p[0] for p in parts]
    f0, f1 = min(fs), max(fs)
    for f, name, props in parts:
        conn = (["north"] if f > f0 else []) + (["south"] if f < f1 else [])
        m.put(0, u, f, name, {"facing": "south", **props}, {"Connections": conn, "Welds": []})


# ---------------- T-72B3 类主战坦克 ----------------

def build_mbt():
    m = Model("mbt_t72b3")
    hull(m)
    # 炮塔 u=2：5×5 去四角，前缘楔形爆反
    for r in range(-2, 3):
        for f in range(-2, 3):
            if abs(r) == 2 and abs(f) == 2:
                continue
            m.put(r, 2, f, RHA, {"facing": "south"})
    m.face(0, 2, 1, TRUNNION, carried="false", paint="green")
    for r in (-2, -1, 0, 1, 2):
        m.face(r, 2, 3, NERA)
    for r in (-1, 0, 1):
        m.cc(r, 2, 4, "copycat_slope", NERA, facing="north")
    m.cc(2, 2, -2, "copycat_slope", RHA, facing="east")
    m.cc(-2, 2, -2, "copycat_slope", RHA, facing="west")
    # 尾舱储物筐 + 卷起的伪装网
    for r in (-1, 0, 1):
        m.face(r, 2, -3, GRILLE)
        m.put(r, 3, -3, NET, {"face": "floor", "facing": "south"})
    # u=3：两颊斜面、顶板，前缘上斜爆反楔
    for f in range(-2, 2):
        for r in (-1, 1):
            m.put(r, 3, f, RHA, {"facing": "south"})
        m.cc(2, 3, f, "copycat_slope", RHA, facing="east")
        m.cc(-2, 3, f, "copycat_slope", RHA, facing="west")
    m.cc(0, 3, -2, "copycat_slope", RHA, facing="south")
    for r in (-2, -1, 1, 2):
        m.cc(r, 3, 2, "copycat_slope", NERA, facing="north")
    # 主炮：125 mm 级，耳轴 (0,2,1) 正上方起，炮管伸出车首
    parts = [(-1, CBC + "steel_quickfiring_breech", {"axis_along_first": "true"}),
             (0, CBC + "steel_cannon_chamber", {}), (1, CBC + "steel_cannon_chamber", {})]
    parts += [(f, CBC + "steel_cannon_barrel", {}) for f in range(2, 10)]
    cannon_line(m, 3, parts)
    # 炮塔顶：车长机枪、炮长瞄准镜箱、烟幕弹发射器
    m.face(-1, 4, -1, MG)
    m.face(1, 4, 0, SIGHT)
    m.face(1, 4, 1, SMOKE, pitch="0")
    m.face(-1, 4, 1, SMOKE, pitch="0")
    glue_turret(m)
    return m


# ---------------- BMPT 类火力支援车 ----------------

def build_bmpt():
    m = Model("bmpt_terminator")
    hull(m, bmpt=True)
    # 低矮武器站：u=2 底座 5×5 去四角，u=3 中央炮座
    for r in range(-2, 3):
        for f in range(-2, 3):
            if abs(r) == 2 and abs(f) == 2:
                continue
            m.put(r, 2, f, RHA, {"facing": "south"})
    for r in (-2, 2):
        m.cc(r, 2, 3, "copycat_slope", NERA, facing="north")
    for r in (-1, 0, 1):
        m.cc(r, 2, 3, "copycat_slope_layer", NERA, facing="north", layers=6)
    for r in (-1, 1):
        for f in (-2, -1, 0, 1):
            m.put(r, 3, f, RHA, {"facing": "south"})
        m.cc(r, 3, 2, "copycat_slope", NERA, facing="north")
    m.face(0, 2, -1, TRUNNION, carried="false", paint="green")
    # 30 mm 机关炮（耳轴正上方起：炮闩、复进簧、6 节炮管）
    parts = [(-2, CBC + "steel_autocannon_breech", {"handle": "false"}),
             (-1, CBC + "steel_autocannon_recoil_spring", {})]
    parts += [(f, CBC + "steel_autocannon_barrel", {"assembled": "false", "end": "flanged" if f == 5 else "nothing"})
              for f in range(0, 6)]
    cannon_line(m, 3, parts)
    # 炮座两侧导弹发射筒（各一组双联）
    for side in (1, -1):
        m.face(2 * side, 3, 0, ATGM)
        m.face(2 * side, 3, -1, ATGM)
        m.cc(2 * side, 3, -2, "copycat_slope", RHA, facing=SIDES[-side])
    # 尾舱、观瞄、烟幕
    for r in (-1, 0, 1):
        m.face(r, 2, -3, GRILLE)
    m.face(1, 4, -1, SIGHT)
    m.face(-1, 4, 0, SMOKE, pitch="0")
    m.face(1, 4, 0, SMOKE, pitch="0")
    # 车首两侧挡泥板上的榴弹发射器
    for side in (1, -1):
        m.face(3 * side, 2, 4, AGS)
    glue_turret(m)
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
        ring = to_struct(m, 0, 1, 0)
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
    tr = [k for k, b in m.cells.items() if b.name == TRUNNION]
    gun = all(m.cells.get((k[0], k[1] + 1, k[2]), B("")).name.startswith(CBC) for k in tr)
    rows.append((len(tr) == 1 and gun, f"{m.key}:trunnion", "一个耳轴，正上方是 CBC 炮件"))
    (lo, hi), = m.glue
    inside = lambda k: all(lo[i] <= k[i] <= hi[i] for i in range(3))  # noqa: E731
    turret = [k for k, b in m.cells.items() if k[1] >= 2 and abs(k[0]) <= 2 and abs(k[2]) <= 4 and not b.name.startswith(CBC)]
    hull_in = [k for k in m.cells if k[1] <= 1 and inside(k)]
    sym = lo[0] == -hi[0] and lo[2] == -hi[2]
    rows.append((m.cells.get((0, 1, 0), B("")).name == RING and all(inside(k) for k in turret) and not hull_in and sym,
                 f"{m.key}:glue", f"座圈 (0,1,0)；胶框对称、框住炮塔 {len(turret)} 格、不含车体"))
    rmax, fmin = frame(m)
    size = [rmax - min(k[0] for k in m.cells) + 1, max(k[1] for k in m.cells) + 1, max(k[2] for k in m.cells) - fmin + 1]
    rows.append((size[0] <= 9 and size[1] <= 6 and 14 <= size[2] <= 20, f"{m.key}:size",
                 f"宽×高×长 = {size[0]}×{size[1]}×{size[2]} 格（≈ {size[0]*0.6:.1f}×{size[1]*0.6:.1f}×{size[2]*0.6:.1f} m）"))
    return rows


# ---------------- 预览（tools/ai/mc-render） ----------------

def _material_texture(assets, mc, name):
    vs = mc.variants(assets, name, {"facing": "south"}) or mc.variants(assets, name, {})
    tex = assets.model(vs[0][0])["textures"] if vs else {}
    for k in ("all", "side", "south", "north", "texture", "0", "particle"):
        if k in tex:
            return tex[k]
    return next(iter(tex.values()), "minecraft:block/stone")


def _voxel_elements(name, props, texture, res=8):
    """copycat 外形按 res³ 体素近似成模型元素（斜面成台阶；仅预览用，游戏里由 Copycats+ 画真斜面）。"""
    polys = [cs.planes(p) for p in cs.polys(name, props)]
    step = 1.0 / res
    occ = set()
    for i in range(res):
        for j in range(res):
            for k in range(res):
                c = ((i + .5) * step, (j + .5) * step, (k + .5) * step)
                if any(cs.inside(pl, c) for pl in polys):
                    occ.add((i, j, k))
    els = []
    for j in range(res):
        for k in range(res):
            i = 0
            while i < res:
                if (i, j, k) in occ:
                    i0 = i
                    while i < res and (i, j, k) in occ:
                        i += 1
                    fr = [i0 * 16 / res, j * 16 / res, k * 16 / res]
                    to = [i * 16 / res, (j + 1) * 16 / res, (k + 1) * 16 / res]
                    els.append({"from": fr, "to": to, "faces": {f: {"texture": "#t"} for f in
                                                                ("down", "up", "north", "south", "west", "east")}})
                else:
                    i += 1
    return {"textures": {"t": texture, "particle": texture}, "elements": els}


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

    def standin(model_json):
        nonlocal n
        n += 1
        (tmp / f"assets/vart/models/block/s{n}.json").write_text(json.dumps(model_json))
        (tmp / f"assets/vart/blockstates/s{n}.json").write_text(json.dumps({"variants": {"": {"model": f"vart:block/s{n}"}}}))
        return f"vart:s{n}"

    # 履带：游戏里由 GeckoLib 方块实体画环带；离线图用深色带 + 负重轮近似
    tread = "minecraft:block/polished_blackstone"
    wheel = "minecraft:block/gray_concrete"
    track_model = {"textures": {"t": tread, "w": wheel, "particle": tread}, "elements": [
        {"from": [0, 0, 0], "to": [16, 2, 16], "faces": {f: {"texture": "#t"} for f in ("down", "up", "north", "south", "west", "east")}},
        {"from": [0, 14, 0], "to": [16, 16, 16], "faces": {f: {"texture": "#t"} for f in ("down", "up", "north", "south", "west", "east")}},
        {"from": [1, 3, 3], "to": [15, 13, 13], "faces": {f: {"texture": "#w"} for f in ("down", "up", "north", "south", "west", "east")}}]}
    cache = {}
    for build in models:
        m = build()
        lines = []
        for (r, u, f), b in m.cells.items():
            x, y, z = to_struct(m, r, u, f)
            if b.name.startswith(CC):
                key = (b.name, tuple(sorted(b.props.items())), b.nbt["Material"]["Name"])
                if key not in cache:
                    cache[key] = standin(_voxel_elements(b.name, b.props, _material_texture(assets, mc, key[2])))
                st = cache[key]
            elif b.name == TRACK:
                if "track" not in cache:
                    cache["track"] = standin(track_model)
                st = cache["track"]
            else:
                st = b.name + ("[" + ",".join(f"{k}={v}" for k, v in sorted(b.props.items())) + "]" if b.props else "")
            lines.append(f"{x} {y} {z} {st}")
        bl = tmp / f"{m.key}.txt"
        bl.write_text("\n".join(lines))
        dst = out / f"{m.key}.png"
        cmd = [sys.executable, str(REPO / "tools/ai/mc-render/mc_render.py"), "--assets",
               ",".join([str(tmp)] + [str(s) for s in srcs]), "--blocks", str(bl), "--out", str(dst),
               "--view", "iso,iso2", "--size", "1400x900", "--zoom", "0.85"]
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
