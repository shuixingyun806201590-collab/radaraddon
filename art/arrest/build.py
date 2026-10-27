"""舰载阻拦索（AG-1）美术资源生成：一份几何 → Java 方块模型（阻拦索滑轮座、尾钩、菲涅尔透镜）、尾钩钩臂 / 钩头 partial、
物品模型、方块状态、掉落表、贴图、校验报告、3D 演示网页。确定性输出（同输入同字节）。

用法（仓库根目录）：
  python art/arrest/build.py            # 生成 art/arrest/ 下全部资产 + 演示，并复制游戏资源到 src/main/resources
  python art/arrest/build.py --check    # 只核对：重新生成到内存，与仓库里的文件逐字节比较
演示的拦阻回放来自离线仿真：python tools/ai/test_arrest_sim.py --dump art/arrest/preview/replays.json
坐标：Java 方块模型空间（0..16 px = 1 格）。滑轮座：模型北面（−Z）= 钢索伸出方向；尾钩：北 = 机头，只有铰座（安装板 + 双耳片 +
铰销，吊在方块顶面，装在机腹下面一格），钩臂根部 / 臂段 / 钩头是 partial，臂轴沿 +Z、过 (8, 8)；透镜：北面 = 灯面（迎着来机）。
方块状态按 FACING 转 y。依赖：Pillow。
"""
import argparse
import base64
import hashlib
import io
import json
import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import texture as T  # noqa: E402
from texture import COLS, H, ROWS, TILES, W, paint  # noqa: E402

ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"

TEX = "radaraddon:block/arrest"
FACES = ("north", "south", "east", "west", "up", "down")
LEGAL_ANGLES = (0.0, 22.5, -22.5, 45.0, -45.0)
FACING_Y = {"north": 0, "east": 90, "south": 180, "west": 270}

# ---- 与 Java 对应的尺寸（tools/ai/test_arrest_assets.py 核对 ArrestTuning / 渲染器常量） ----
WIRE_HEIGHT = 0.10          # ArrestTuning.WIRE_HEIGHT：钢索中心在甲板上方 m
CABLE_HALF = 0.035          # ArrestSheaveRenderer.CABLE_HALF：钢索半粗 m
HEAD_EXT, HEAD_DROP = 0.15, 0.15                 # ArrestTuning：钩尖沿臂再伸 / 垂直臂向下 m
PIVOT_Y, PIVOT_FWD = 13 / 16, 4 / 16             # ArrestTuning：铰点离方块底面 / 向机头前移 m
HOOK_MAX_DEG = 50.0                              # ArrestTuning.HOOK_MAX_DEG
ARM_HALF = 0.9                                   # 钩臂方截面半宽 px（约 11 cm 粗）
ARM_SEGMENTS_CHECK = 1                           # 摆动检查里钩头放在第几米（最短臂 1 m 时钩头离安装板最近）
EYE_HALF = (1.4, 1.2, 1.2)                       # 钩臂根部铰接眼（套在铰销上）半宽 x / 半高 y / 半长 z px
LUG_GAP = 0.2                                    # 耳片内侧离铰接眼 px
PLATE_Y0 = 15.0                                  # 安装板下表面（板厚 1 px，上表面 = 方块顶面 = 机腹）
RUNOUTS = (40, 60, 80, 100)                      # ArrestTuning.RUNOUTS
GLIDE_DEGS = (3.0, 3.5, 4.0)                     # ArrestTuning.GLIDE_DEGS
LENS_CELL_DEG = 0.25                             # ArrestTuning.LENS_CELL_DEG
# 菲涅尔透镜多方块（= Java LensLayout，tools/ai/test_arrest_assets.py 核对）：部件格 {右, 上}，下标 = 方块状态 part
LENS_CELLS_RU = ((0, 0), (0, 1), (0, 2), (-1, 1), (1, 1), (-1, 2), (1, 2), (-2, 1), (2, 1), (-3, 1), (3, 1))
LENS_CELL_HALF_W, LENS_CELL_Y0, LENS_CELL_H, LENS_FACE_Z = 5.0, 14.0, 3.0, 1.0   # 光球竖排（结构像素）
LENS_DATUM_Y, LENS_DATUM_HALF, LENS_ARM_FACE_Z = 27.5, 2.5, 3.0
LENS_DATUM_X = (16, 24, 32, 40, 48)
LENS_WAVE_X, LENS_WAVE_HALF, LENS_WAVE_FACE_Z = 10.0, 1.75, 2.0
LENS_WAVE_Y = (35, 39, 43)
LENS_N_CELLS, LENS_RED_CELLS = 9, 2                # ArrestTuning.LENS_CELLS / LENS_RED_CELLS
SOCKET = 0.4                                       # 灯座（不亮的灯罩）凸出灯箱面 px

CABLE_Y = 16 + WIRE_HEIGHT * 16                  # 钢索中心高 px（滑轮座顶面 = 甲板 = y 16）
CABLE_R = CABLE_HALF * 16
PIVOT = (8.0, PIVOT_Y * 16, 8.0 - PIVOT_FWD * 16)        # 尾钩方块模型里的铰点 px
TIP = (8.0, 8.0 - HEAD_DROP * 16, HEAD_EXT * 16)          # 钩头 partial 里的钩尖 px（臂端 = (8, 8, 0)）


class Model:
    def __init__(self, name):
        self.name = name
        self.els = []  # dict(from, to, mats{face: material|None}, rot, part)

    def box(self, lo, hi, mats, rot=None, part=""):
        assert all(hi[i] - lo[i] > 0 for i in range(3)), (self.name, lo, hi)
        self.els.append({"from": [float(v) for v in lo], "to": [float(v) for v in hi], "mats": mats, "rot": rot, "part": part})


def m_all(mat, **kw):
    m = {f: mat for f in FACES}
    for k, v in kw.items():
        if k == "sides":
            for f in ("north", "south", "east", "west"):
                m[f] = v
        else:
            m[k] = v
    return m


# ---------------- 几何 ----------------

def sheave():
    """滑轮座：整块、顶面 = 甲板（y 16），朝索一侧（北）顶上一对导缆器侧板夹着辊子，钢索从辊子上伸出（中心 y = CABLE_Y、
    出口 z 0），往后一截钻进甲板槽口通往甲板下的阻拦机。"""
    m = Model("arrest_sheave")
    m.box([0, 0, 0], [16, 16, 16], m_all("steel", up="deck_sheave"), part="base")
    for x0 in (4.5, 9.5):
        m.box([x0, 16, 0], [x0 + 2, 18.8, 4.5], m_all("fairlead", down=None), part="cheek")
    m.box([6.5, 16, 1.0], [9.5, 17.0, 2.5], m_all("sheave", down=None), part="roller")
    m.box([6.5, 18.4, 0.5], [9.5, 18.8, 4.0], m_all("fairlead"), part="keeper")
    m.box([8 - CABLE_R, CABLE_Y - CABLE_R, 0], [8 + CABLE_R, CABLE_Y + CABLE_R, 4.6], m_all("cable"), part="cable")
    m.box([8 - CABLE_R, 16, 4.6 - 2 * CABLE_R], [8 + CABLE_R, CABLE_Y - CABLE_R, 4.6], m_all("cable", down=None), part="cable")
    return m


def lug_x():
    """两片耳片的 x 范围（夹着钩臂根部铰接眼，内侧留 LUG_GAP）。"""
    e = EYE_HALF[0]
    return ((8 - e - LUG_GAP - 1.0, 8 - e - LUG_GAP), (8 + e + LUG_GAP, 8 + e + LUG_GAP + 1.0))


def tailhook():
    """尾钩铰座（只有铰链部分）：吊在方块顶面（= 上方机身的机腹）的安装板 + 两片带加强筋的耳片 + 铰销（中心 = PIVOT）。
    整块其余是空的：装在机腹下面一格，钩臂收起时贴着机腹朝后。"""
    m = Model("tailhook")
    px, py, pz = PIVOT
    m.box([5.0, PLATE_Y0, 1.0], [11.0, 16, 9.0], m_all("steel"), part="plate")
    for (x0, x1) in lug_x():
        m.box([x0, PLATE_Y0 - 1.0, pz - 2.4], [x1, PLATE_Y0, pz + 2.4], m_all("fairlead", up=None), part="gusset")
        m.box([x0, py - 1.6, pz - 1.6], [x1, PLATE_Y0 - 1.0, pz + 1.6], m_all("fairlead", up=None), part="lug")
    (l0, _), (_, l1) = lug_x()
    m.box([l0 - 0.5, py - 0.4, pz - 0.4], [l1 + 0.5, py + 0.4, pz + 0.4], m_all("sheave"), part="pin")
    return m


def tailhook_root():
    """钩臂根部 partial（铰点 = (8, 8, 0)，臂轴沿 +Z）：套在铰销上的铰接眼 + 过渡到臂身的锥段。只画一次（第 0 段）。"""
    m = Model("tailhook_root")
    ex, ey, ez = EYE_HALF
    m.box([8 - ex, 8 - ey, -ez], [8 + ex, 8 + ey, ez], m_all("steel"), part="eye")
    m.box([8 - ARM_HALF - 0.2, 8 - ARM_HALF - 0.2, ez], [8 + ARM_HALF + 0.2, 8 + ARM_HALF + 0.2, ez + 2.0], m_all("steel"), part="taper")
    return m


def tailhook_arm():
    """钩臂 partial：1 m 一段，方截面，臂轴沿 +Z 过 (8, 8)。渲染器按臂长画几段。"""
    m = Model("tailhook_arm")
    m.box([8 - ARM_HALF, 8 - ARM_HALF, 0], [8 + ARM_HALF, 8 + ARM_HALF, 16], m_all("hook_arm"), part="arm")
    return m


def tailhook_head():
    """钩头 partial（臂端 = (8, 8, 0)，臂轴沿 +Z）：J 形钩点——套在臂端的套筒 → 往下弯的钩跟（后端）→ 朝前伸的钩趾。
    钩趾上面、套筒下面是朝前的喉口（钢索沿臂下滑进来，卡在钩跟前）；钩跟后下棱 = 钩尖（TIP，物理同一点，贴甲板 / 回弹 / 判钩）。"""
    m = Model("tailhook_head")
    tx, ty, tz = TIP
    m.box([6.9, 6.9, -2.0], [9.1, 9.1, 0.6], m_all("steel"), part="sleeve")
    m.box([6.6, ty, 0.6], [9.4, 8.6, tz], m_all("hook_point"), part="heel")
    m.box([6.9, ty, -1.0], [9.1, ty + 0.6, 0.6], m_all("hook_point"), part="toe")
    return m


def tailhook_item():
    """物品栏图标：铰座 + 放下 45° 的 1 m 钩臂（根部 + 臂段 + 钩头，绕铰点转，合法单轴 45°）。"""
    m = Model("tailhook_item")
    m.els = [dict(e) for e in tailhook().els]
    px, py, pz = PIVOT
    rot = ("x", 45.0, [px, py, pz])
    for name, dz in (("tailhook_root", 0.0), ("tailhook_arm", 0.0), ("tailhook_head", 16.0)):
        for e in globals()[name]().els:
            lo = [e["from"][0], e["from"][1] + py - 8, e["from"][2] + pz + dz]
            hi = [e["to"][0], e["to"][1] + py - 8, e["to"][2] + pz + dz]
            m.box(lo, hi, e["mats"], rot=rot, part="item_" + e["part"])
    return m


def lens_structure():
    """菲涅尔透镜整体（结构像素：x 向右 = 迎面看的右手，0 = 根格中线；y 向上，0 = 根格底面；z = 离正面深度，0 = 方块正面）。
    返回 [(lo, hi, mats, part)]，mats 用模型朝向的面名（north = 正面）。左右对称件按 ±x 各一份。"""
    els = []

    def add(lo, hi, mats, part):
        els.append((list(lo), list(hi), mats, part))

    def both(x0, x1, y0, y1, z0, z1, mats, part):
        add([x0, y0, z0], [x1, y1, z1], mats, part)
        add([-x1, y0, z0], [-x0, y1, z1], mats, part)

    # 底座：底板 + 立柱 + 稳定平台
    add([-7, 0, 2], [7, 2, 14], m_all("steel"), "pedestal")
    add([-4, 2, 4], [4, 9, 12], m_all("steel"), "pedestal")
    add([-6, 9, 3], [6, 12, 13], m_all("steel", up=None), "pedestal")
    # 透镜灯箱（两格高）+ 光格背板 + 遮光檐
    add([-7, 12, 1.8], [7, 46, 14], m_all("lens_frame"), "lens_box")
    add([-LENS_CELL_HALF_W - 0.5, LENS_CELL_Y0 - 0.5, 1.4], [LENS_CELL_HALF_W + 0.5, LENS_CELL_Y0 + LENS_N_CELLS * LENS_CELL_H + 0.5, 1.8],
        m_all("lens_face", south=None), "lens_window")
    add([-8, 46, 0], [8, 47, 13], m_all("lens_frame"), "hood")
    # 光格灯座（最下两格红）：每格之间留 0.4 px 黑缝
    for k in range(LENS_N_CELLS):
        y0 = LENS_CELL_Y0 + k * LENS_CELL_H
        mat = "lamp_red" if k < LENS_RED_CELLS else "lamp_amber"
        add([-LENS_CELL_HALF_W, y0 + 0.2, LENS_FACE_Z], [LENS_CELL_HALF_W, y0 + LENS_CELL_H - 0.2, LENS_FACE_Z + SOCKET],
            m_all(mat, south=None), "lamp_cell")
    # 复飞灯竖排（灯箱两侧上方）
    both(7, 13, 32, 46, LENS_WAVE_FACE_Z + SOCKET, 11, m_all("lens_frame"), "wave_box")
    for y in LENS_WAVE_Y:
        both(LENS_WAVE_X - LENS_WAVE_HALF, LENS_WAVE_X + LENS_WAVE_HALF, y - LENS_WAVE_HALF, y + LENS_WAVE_HALF,
             LENS_WAVE_FACE_Z, LENS_WAVE_FACE_Z + SOCKET, m_all("lamp_red", south=None), "lamp_wave")
    # 基准灯臂：灯箱两侧各一条三格长的灯排 + 下弦杆 + 竖撑 + 端板
    both(7, 52, LENS_DATUM_Y - 3.5, LENS_DATUM_Y + 3.5, LENS_ARM_FACE_Z + SOCKET, 10, m_all("lens_frame"), "arm")
    both(13, 52, 20, 21.5, 5, 9, m_all("steel"), "truss")
    for x in (23.5, 39.5):
        both(x, x + 1.5, 21.5, LENS_DATUM_Y - 3.5, 5.5, 8.5, m_all("steel", up=None, down=None), "truss")
    both(52, 53, 20, LENS_DATUM_Y + 3.5, 4, 10, m_all("lens_frame"), "arm_end")
    for x in LENS_DATUM_X:
        both(x - LENS_DATUM_HALF, x + LENS_DATUM_HALF, LENS_DATUM_Y - LENS_DATUM_HALF, LENS_DATUM_Y + LENS_DATUM_HALF,
             LENS_ARM_FACE_Z, LENS_ARM_FACE_Z + SOCKET, m_all("lamp_green", south=None), "lamp_datum")
    return els


def lens_cell_of(right, up):
    """部件格在结构像素里的范围：x [16·右 − 8, 16·右 + 8]，y [16·上, 16·上 + 16]。"""
    return (16 * right - 8, 16 * right + 8), (16 * up, 16 * up + 16)


def to_cell_local(x, y, right, up):
    """结构像素 → 该格模型坐标（模型朝北：向右 = −x，所以 x 取镜像）。"""
    return 8 - (x - 16 * right), y - 16 * up


def lens_part(part):
    """第 part 格的方块模型：把整体几何裁到这一格；裁开的切面（整体在那边还连着）不出面。"""
    right, up = LENS_CELLS_RU[part]
    (cx0, cx1), (cy0, cy1) = lens_cell_of(right, up)
    m = Model(f"landing_lens_{part}")
    for lo, hi, mats, name in lens_structure():
        x0, x1 = max(lo[0], cx0), min(hi[0], cx1)
        y0, y1 = max(lo[1], cy0), min(hi[1], cy1)
        if x1 - x0 <= 1e-9 or y1 - y0 <= 1e-9:
            continue
        mm = dict(mats)
        # 结构 x 向右 = 模型 −x：结构左边界（x0）在模型的东面，右边界在西面
        if x0 > lo[0] + 1e-9:
            mm["east"] = None
        if x1 < hi[0] - 1e-9:
            mm["west"] = None
        if y0 > lo[1] + 1e-9:
            mm["down"] = None
        if y1 < hi[1] - 1e-9:
            mm["up"] = None
        lx1, ly0 = to_cell_local(x0, y0, right, up)
        lx0, ly1 = to_cell_local(x1, y1, right, up)
        m.box([lx0, ly0, lo[2]], [lx1, ly1, hi[2]], mm, part=name)
    return m


def lens_item():
    """物品栏图标：整座透镜缩到 1/4（灯座最薄也留 0.25 px）。"""
    m = Model("landing_lens_item")
    for lo, hi, mats, name in lens_structure():
        x0, x1 = 8 - hi[0] / 4, 8 - lo[0] / 4
        y0, y1 = 2 + lo[1] / 4, 2 + hi[1] / 4
        z0, z1 = 6 + lo[2] / 4, 6 + hi[2] / 4
        if z1 - z0 < 0.25:
            z1 = z0 + 0.25
        if y1 - y0 < 0.25:
            y1 = y0 + 0.25
        if x1 - x0 < 0.25:
            x1 = x0 + 0.25
        m.box([x0, y0, z0], [x1, y1, z1], dict(mats), part=name)
    return m


def lens_part_bounds():
    """每格模型包围盒（模型朝北、格本地 px）：Java LensLayout.SHAPES 要与它一致（选择 / 碰撞框）。"""
    out = []
    for i in range(len(LENS_CELLS_RU)):
        els = lens_part(i).els
        lo = [min(e["from"][k] for e in els) for k in range(3)]
        hi = [max(e["to"][k] for e in els) for k in range(3)]
        out.append((lo, hi))
    return out


def all_models():
    return {"arrest_sheave": sheave(), "tailhook": tailhook(), "tailhook_root": tailhook_root(), "tailhook_arm": tailhook_arm(),
            "tailhook_head": tailhook_head(), **{f"landing_lens_{i}": lens_part(i) for i in range(len(LENS_CELLS_RU))}}


def tailhook_bounds():
    """尾钩铰座模型的包围盒 px（Java 选择框 TailhookBlock.SHAPE 要罩住它；tools/ai/test_arrest_assets.py 核对）。"""
    els = tailhook().els
    return ([min(e["from"][i] for e in els) for i in range(3)], [max(e["to"][i] for e in els) for i in range(3)])


# ---------------- 导出 ----------------

def r4(v):
    return float(f"{v:.4f}") + 0.0


def face_px(el, face):
    """原版"自动 UV"约定下该面在 16 px 贴图格里的 (u0, v0, u1, v1)，跨格时平移进 0..16。"""
    (x0, y0, z0), (x1, y1, z1) = el["from"], el["to"]
    u = {"up": (x0, x1), "down": (x0, x1), "north": (16 - x1, 16 - x0), "south": (x0, x1),
         "west": (z0, z1), "east": (16 - z1, 16 - z0)}[face]
    v = {"up": (z0, z1), "down": (16 - z1, 16 - z0)}.get(face, (16 - y1, 16 - y0))

    def fold(a, b):
        span = min(b - a, 16.0)
        lo = a % 16.0
        if lo + span > 16.0 + 1e-9:
            lo = 16.0 - span
        return lo, lo + span

    (u0, u1), (v0, v1) = fold(*u), fold(*v)
    return u0, v0, u1, v1


def to_json_model(mdl, item=False):
    els = []
    for el in mdl.els:
        faces = {}
        for f in FACES:
            mat = el["mats"].get(f)
            if mat is None:
                continue
            tx, ty = (TILES[mat] % COLS) * 16, (TILES[mat] // COLS) * 16
            u0, v0, u1, v1 = face_px(el, f)
            uv = [r4((tx + u0) * 16 / W), r4((ty + v0) * 16 / H), r4((tx + u1) * 16 / W), r4((ty + v1) * 16 / H)]
            fd = {"uv": uv, "texture": "#t"}
            on_edge = {"north": el["from"][2] == 0, "south": el["to"][2] == 16, "west": el["from"][0] == 0,
                       "east": el["to"][0] == 16, "down": el["from"][1] == 0, "up": el["to"][1] == 16}[f]
            if on_edge and el["rot"] is None and not item:
                fd["cullface"] = f
            faces[f] = fd
        e = {"from": [r4(v) for v in el["from"]], "to": [r4(v) for v in el["to"]], "faces": faces}
        if el["rot"] is not None:
            ax, ang, org = el["rot"]
            e["rotation"] = {"angle": ang, "axis": ax, "origin": [r4(v) for v in org]}
        els.append(e)
    return {"parent": "block/block", "textures": {"t": TEX, "particle": TEX}, "elements": els}


def blockstates():
    out = {}
    lens = {"variants": {}}
    for f, y in FACING_Y.items():
        for i in range(len(LENS_CELLS_RU)):
            v = {"model": f"radaraddon:block/landing_lens_{i}"}
            if y:
                v["y"] = y
            lens["variants"][f"facing={f},part={i}"] = v
    out["landing_lens"] = lens
    for block in ("arrest_sheave", "tailhook"):
        st = {"variants": {}}
        for f, y in FACING_Y.items():
            v = {"model": f"radaraddon:block/{block}"}
            if y:
                v["y"] = y
            st["variants"][f"facing={f}"] = v
        out[block] = st
    return out


def loot(block):
    conds = [{"condition": "minecraft:survives_explosion"}]
    if block == "landing_lens":   # 多方块：只有根格掉落（同原版门只认下半），拆其他格时根格跟着拆并掉落
        conds.append({"condition": "minecraft:block_state_property", "block": "radaraddon:landing_lens", "properties": {"part": "0"}})
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}"}], "conditions": conds}]}


# ---------------- 校验 ----------------

def head_lowest(models, theta):
    """臂角 θ 时钩头 + 臂端那段的最低角点，相对臂端、沿甲板法向向上为正（px）；以及该点。模型 +Z 绕 X 向下转 θ。"""
    best = (1e9, None)
    for name in ("tailhook_head", "tailhook_arm"):
        for e in models[name].els:
            for x in (e["from"][0], e["to"][0]):
                for y in (e["from"][1], e["to"][1]):
                    for z in (e["from"][2], e["to"][2]):
                        zz = z - 16 if name == "tailhook_arm" else z   # 最后一段臂：臂端在 z 16
                        h = (y - 8) * math.cos(theta) - zz * math.sin(theta)
                        if h < best[0] - 1e-9:
                            best = (h, (x, y, zz))
    return best


def validate(models, img):
    errs = []
    if img.size != (W, H):
        errs.append("texture size")
    if img.getchannel("A").getextrema() != (255, 255):
        errs.append("texture not fully opaque")
    stats = {}
    for name, mdl in models.items():
        for el in mdl.els:
            if min(el["from"]) < -16 or max(el["to"]) > 32:
                errs.append(f"{name}: element outside java range -16..32")
            if el["rot"] is not None and el["rot"][1] not in LEGAL_ANGLES:
                errs.append(f"{name}: illegal rotation {el['rot'][1]}")
            if min(el["to"][i] - el["from"][i] for i in range(3)) < 0.2:
                errs.append(f"{name}: element thinner than 0.2 px")
            for f in FACES:
                if el["mats"].get(f) is not None:
                    u0, v0, u1, v1 = face_px(el, f)
                    if not (0 <= u0 <= u1 <= 16 and 0 <= v0 <= v1 <= 16):
                        errs.append(f"{name}: uv outside tile")
        stats[name] = {"elements": len(mdl.els)}
    # 方块模型只许规定的部件出方块：滑轮座导缆器在甲板上（≤ 0.2 m）、尾钩耳片在机腹下
    allowed = {"arrest_sheave": ("cheek", "roller", "keeper", "cable"), "tailhook": (),
               **{f"landing_lens_{i}": () for i in range(len(LENS_CELLS_RU))}}
    for name, parts in allowed.items():
        for el in models[name].els:
            out = min(el["from"]) < 0 or max(el["to"]) > 16
            if out and el["part"] not in parts:
                errs.append(f"{name}: {el['part']} leaves the block")
            if name == "arrest_sheave" and el["to"][1] > 16 + 3.2:
                errs.append("arrest_sheave: fairlead hump taller than 0.2 m above deck")
    # 滑轮座：顶面齐平甲板；钢索出口 = ArrestWireGeom.endA（方块北面中心、甲板上 WIRE_HEIGHT）；钢索搁在辊子上、辊子不顶出
    sh = models["arrest_sheave"].els
    base = [e for e in sh if e["part"] == "base"][0]
    if base["to"][1] != 16 or base["mats"]["up"] != "deck_sheave":
        errs.append("arrest_sheave: base top not flush deck at y 16")
    cab = [e for e in sh if e["part"] == "cable"][0]
    cc = ((cab["from"][0] + cab["to"][0]) / 2, (cab["from"][1] + cab["to"][1]) / 2)
    if abs(cc[0] - 8) > 1e-6 or abs(cc[1] - CABLE_Y) > 1e-6 or cab["from"][2] != 0:
        errs.append(f"arrest_sheave: cable exit {cc} not at (8, {CABLE_Y}) on the north face")
    roller = [e for e in sh if e["part"] == "roller"][0]
    keeper = [e for e in sh if e["part"] == "keeper"][0]
    if not (roller["to"][1] <= CABLE_Y - CABLE_R + 1e-6 and keeper["from"][1] >= CABLE_Y + CABLE_R - 1e-6):
        errs.append("arrest_sheave: cable not between roller and keeper")
    # 尾钩铰座：只剩铰链（安装板贴方块顶面 = 机腹，其余空着）；铰销中心 = 铰点；耳片夹住铰接眼（不碰）
    th = models["tailhook"].els
    plate = [e for e in th if e["part"] == "plate"][0]
    if plate["to"][1] != 16 or plate["from"][1] != PLATE_Y0:
        errs.append("tailhook: mount plate not flush with the block top (belly)")
    lo, hi = tailhook_bounds()
    if lo[1] < PIVOT[1] - 3.0:
        errs.append(f"tailhook: fitting hangs {16 - lo[1]:.1f} px below the belly (want hinge only)")
    pin = [e for e in th if e["part"] == "pin"][0]
    pc = tuple((pin["from"][i] + pin["to"][i]) / 2 for i in range(3))
    if any(abs(pc[i] - PIVOT[i]) > 1e-6 for i in range(3)):
        errs.append(f"tailhook: pin centre {pc} != pivot {PIVOT}")
    lugs = sorted([e for e in th if e["part"] in ("lug", "gusset")], key=lambda e: e["from"][0])
    eye = [e for e in models["tailhook_root"].els if e["part"] == "eye"][0]
    inner_l = max(e["to"][0] for e in lugs if e["to"][0] <= 8)
    inner_r = min(e["from"][0] for e in lugs if e["from"][0] >= 8)
    if not (inner_l <= eye["from"][0] - 0.2 + 1e-9 and inner_r >= eye["to"][0] + 0.2 - 1e-9):
        errs.append("tailhook: lugs do not clear the arm eye")
    # 钩臂（根部 + 第一段 + 钩头）绕铰点 0..最大下垂角：任何角点都不碰安装板（≤ 板下 0.2 px）；收起时整根臂 / 钩头在机腹下
    swing = 0.0
    for k in range(0, int(HOOK_MAX_DEG) + 1):
        a = math.radians(k)
        for name in ("tailhook_root", "tailhook_arm", "tailhook_head"):
            for e in models[name].els:
                for y in (e["from"][1], e["to"][1]):
                    for z in (e["from"][2], e["to"][2]):
                        zz = z + (16.0 * ARM_SEGMENTS_CHECK if name == "tailhook_head" else 0.0)
                        swing = max(swing, PIVOT[1] + (y - 8) * math.cos(a) - zz * math.sin(a))
    if swing > PLATE_Y0 - 0.2 + 1e-9:
        errs.append(f"tailhook: arm reaches y {swing:.2f} px, into the mount plate (bottom {PLATE_Y0})")
    arm = models["tailhook_arm"].els[0]
    if (arm["from"][0] + arm["to"][0]) / 2 != 8 or (arm["from"][1] + arm["to"][1]) / 2 != 8 or arm["to"][2] - arm["from"][2] != 16:
        errs.append("tailhook_arm: axis not through (8, 8) along +Z, 16 px per segment")
    # 钩头最低点 = 物理钩尖（TailhookGeom.tip）：臂角 0..最大下垂角逐度核对，甲板接触 / 回弹判定与画面同一点
    tip_h = lambda t: (TIP[1] - 8) * math.cos(t) - TIP[2] * math.sin(t)  # noqa: E731
    worst = 0.0
    for k in range(0, int(HOOK_MAX_DEG) + 1):
        t = math.radians(k)
        low, pt = head_lowest(models, t)
        worst = max(worst, tip_h(t) - low)
    if worst > 1e-6:
        errs.append(f"tailhook_head: a corner hangs {worst:.4f} px below the physics tip")
    # 透镜多方块：每个部件格都有东西、整体没有落在部件格外的部分（裁开后体积守恒）；光心 = 正中光格中心 = 基准灯高；
    # 灯座面就在渲染器画灯的那一层（LENS_FACE_Z / ARM_FACE_Z / WAVE_FACE_Z）
    vol = lambda lo, hi: (hi[0] - lo[0]) * (hi[1] - lo[1]) * (hi[2] - lo[2])  # noqa: E731
    whole = sum(vol(lo, hi) for lo, hi, _, _ in lens_structure())
    sliced = 0.0
    for i in range(len(LENS_CELLS_RU)):
        els = models[f"landing_lens_{i}"].els
        if not els:
            errs.append(f"landing_lens_{i}: empty part cell")
        sliced += sum(vol(e["from"], e["to"]) for e in els)
    if abs(whole - sliced) > 1e-6:
        errs.append(f"landing_lens: {whole - sliced:.3f} px³ of the structure falls outside the part cells")
    if abs(LENS_CELL_Y0 + (LENS_N_CELLS / 2) * LENS_CELL_H - LENS_DATUM_Y) > 1e-9:
        errs.append("landing_lens: datum lights not level with the centre cell")
    faces = {"lamp_cell": LENS_FACE_Z, "lamp_datum": LENS_ARM_FACE_Z, "lamp_wave": LENS_WAVE_FACE_Z}
    for lo, hi, _, name in lens_structure():
        if name in faces and abs(lo[2] - faces[name]) > 1e-9:
            errs.append(f"landing_lens: {name} socket face z {lo[2]} != lamp plane {faces[name]}")
    stats["checks"] = {"cableY": r4(CABLE_Y), "pivot": [r4(v) for v in PIVOT], "tip": [r4(v) for v in TIP],
                       "tipBelowLowestCornerPx": r4(-worst), "armHighestPx": r4(swing), "tailhookBounds": [[r4(v) for v in lo], [r4(v) for v in hi]],
                       "lensParts": len(LENS_CELLS_RU), "lensPartBounds": [[[r4(v) for v in b0], [r4(v) for v in b1]] for b0, b1 in lens_part_bounds()]}
    return errs, stats


# ---------------- 演示 ----------------

def preview_payload(models, png_b64, replays):
    data = {"texture": "data:image/png;base64," + png_b64, "tex": [W, H, COLS, ROWS], "tiles": TILES, "replays": replays, "models": {},
            "consts": {"wireH": WIRE_HEIGHT, "cableHalf": CABLE_HALF, "headExt": HEAD_EXT, "headDrop": HEAD_DROP,
                       "pivotY": PIVOT_Y, "pivotFwd": PIVOT_FWD, "hookMaxDeg": HOOK_MAX_DEG, "runouts": list(RUNOUTS),
                       "glides": list(GLIDE_DEGS), "cellDeg": LENS_CELL_DEG,
                       "lens": {"cells": [list(c) for c in LENS_CELLS_RU], "cellHalfW": LENS_CELL_HALF_W, "cellY0": LENS_CELL_Y0,
                                "cellH": LENS_CELL_H, "n": LENS_N_CELLS, "red": LENS_RED_CELLS, "faceZ": LENS_FACE_Z,
                                "datumY": LENS_DATUM_Y, "datumHalf": LENS_DATUM_HALF, "datumX": list(LENS_DATUM_X), "armZ": LENS_ARM_FACE_Z,
                                "waveX": LENS_WAVE_X, "waveHalf": LENS_WAVE_HALF, "waveY": list(LENS_WAVE_Y), "waveZ": LENS_WAVE_FACE_Z}}}
    for name, mdl in models.items():
        data["models"][name] = [{"from": e["from"], "to": e["to"], "rot": e["rot"],
                                 "uv": {f: (list(face_px(e, f)), e["mats"][f]) for f in FACES if e["mats"].get(f)}} for e in mdl.els]
    return data


def outputs():
    models = all_models()
    img = paint()
    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=False)
    png = buf.getvalue()
    png_b64 = base64.b64encode(png).decode()
    errs, stats = validate(models, img)
    files = {}

    def put_json(rel, obj):
        files[rel] = (json.dumps(obj, ensure_ascii=False, indent=1) + "\n").encode("utf-8")

    files["assets/radaraddon/textures/block/arrest.png"] = png
    for name, mdl in models.items():
        put_json(f"assets/radaraddon/models/block/{name}.json", to_json_model(mdl))
    put_json("assets/radaraddon/models/item/arrest_sheave.json", {"parent": "radaraddon:block/arrest_sheave"})
    item = to_json_model(lens_item(), item=True)
    item["display"] = {"gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.42, 0.42, 0.42]},
                       "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
                       "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
                       "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3, 0.3, 0.3]},
                       "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]}}
    put_json("assets/radaraddon/models/item/landing_lens.json", item)
    put_json("assets/radaraddon/models/item/tailhook.json", to_json_model(tailhook_item(), item=True))
    for block, state in blockstates().items():
        put_json(f"assets/radaraddon/blockstates/{block}.json", state)
        put_json(f"data/radaraddon/loot_tables/blocks/{block}.json", loot(block))
    replay_path = HERE / "preview/replays.json"
    replays = json.loads(replay_path.read_text(encoding="utf-8")) if replay_path.is_file() else {}
    template = (HERE / "preview/template.html").read_text(encoding="utf-8")
    payload = json.dumps(preview_payload(models, png_b64, replays), separators=(",", ":"))
    files["preview/index.html"] = template.replace("/*__DATA__*/null", payload).encode("utf-8")
    report = {"errors": errs, "models": stats,
              "texture": {"size": [W, H], "opaque": "texture not fully opaque" not in errs, "sha256": hashlib.sha256(png).hexdigest()},
              "checks": ["Java 坐标 −16..32", "方块模型只有导缆器 / 耳片出方块", "导缆器高出甲板 ≤ 0.2 m", "旋转合法", "最薄 0.2 px",
                         "UV 在贴图格内", "滑轮座顶面齐平甲板、钢索出口 = 北面中心甲板上 WIRE_HEIGHT、钢索夹在辊子和压板之间",
                         "尾钩只剩铰座（安装板贴机腹，不是整块）", "铰销中心 = 物理铰点", "耳片不碰铰接眼",
                         "钩臂 0..最大下垂角不碰安装板、收起时在机腹下",
                         "钩头最低点 = 物理钩尖（臂角 0..最大下垂角逐度）", "透镜多方块 11 格：每格有件、整体没有落在部件格外、灯座面 = 渲染灯面、基准灯与正中光格同高",
                         "贴图全不透明"],
              "replays": sorted(replays)}
    put_json("validation.json", report)
    return files, errs


GAME_PREFIXES = ("assets/radaraddon/textures/block/arrest", "assets/radaraddon/models/block/arrest_sheave",
                 "assets/radaraddon/models/block/tailhook", "assets/radaraddon/models/block/landing_lens",
                 "assets/radaraddon/models/item/arrest_sheave", "assets/radaraddon/models/item/tailhook",
                 "assets/radaraddon/models/item/landing_lens", "assets/radaraddon/blockstates/arrest_sheave",
                 "assets/radaraddon/blockstates/tailhook", "assets/radaraddon/blockstates/landing_lens",
                 "data/radaraddon/loot_tables/blocks/arrest_sheave", "data/radaraddon/loot_tables/blocks/tailhook",
                 "data/radaraddon/loot_tables/blocks/landing_lens")


def game_files(files):
    return {rel: data for rel, data in files.items() if rel.startswith(GAME_PREFIXES)}


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
    files, errs = outputs()
    targets = {HERE / rel: data for rel, data in files.items()}
    targets.update({RES / rel: data for rel, data in game_files(files).items()})
    if args.check:
        stale = [str(p.relative_to(ROOT)) for p, d in targets.items() if not p.is_file() or p.read_bytes() != d]
        for s in stale:
            print("STALE", s)
        for e in errs:
            print("ERROR", e)
        print("OK" if not stale and not errs else f"FAILED stale={len(stale)} errors={len(errs)}")
        sys.exit(1 if stale or errs else 0)
    for p, d in targets.items():
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(d)
    for e in errs:
        print("ERROR", e)
    print(f"wrote {len(targets)} files; errors={len(errs)}")
    sys.exit(1 if errs else 0)


if __name__ == "__main__":
    main()
