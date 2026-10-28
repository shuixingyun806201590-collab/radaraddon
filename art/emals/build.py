"""电磁弹射器（EM-1）美术资源生成：一份几何 → Java 方块模型（轨道起点 / 中段 / 末端、控制台）、
梭车 partial、物品模型、方块状态、掉落表、贴图、校验报告、3D 演示网页。（R1 用户去掉了储能飞轮方块。）确定性输出（同输入同字节）。

用法（仓库根目录）：
  python art/emals/build.py            # 生成 art/emals/ 下全部资产 + 演示，并复制游戏资源到 src/main/resources
  python art/emals/build.py --check    # 只核对：重新生成到内存，与仓库里的文件逐字节比较
演示的弹射回放来自离线仿真：python tools/ai/test_emals_sim.py --dump art/emals/preview/replays.json
坐标：Java 方块模型空间（0..16 px = 1 格），模型正面 / 弹射方向 = 北（−Z），方块状态按 FACING 转 y。依赖：Pillow。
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
from texture import COLS, H, ROWS, TILES, W, paint  # noqa: E402

ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"
sys.path.insert(0, str(ROOT / "art/landing_gear"))
import geometry as LG  # noqa: E402  前起落架弹射杆尺寸（挂头落在梭车推块前面）
import animcheck as AC  # noqa: E402  OBB / 分离轴（前起落架动画检查同一套）

TEX = "radaraddon:block/emals"
FACES = ("north", "south", "east", "west", "up", "down")
LEGAL_ANGLES = (0.0, 22.5, -22.5, 45.0, -45.0)
FACING_Y = {"north": 0, "east": 90, "south": 180, "west": 270}

# ---- 关键尺寸（px；与 Java 渲染 / 物理对应的写在这里，测试核对） ----
SLOT_X0, SLOT_X1, SLOT_FLOOR = 6.0, 10.0, 12.0       # 甲板槽：宽 4 px（0.25 m），深 4 px
RAIL_W = 0.75                                        # 槽底两侧导轨
SHUTTLE_Z0, SHUTTLE_Z1 = 4.5, 11.5                   # 梭车车架（槽里）长 7 px，中心在方块中心（渲染按梭车中心放）
SHUTTLE_REACH_M = 0.40                               # 梭车中心在前轮轮轴前多少 m（静载、机体平行甲板；CatapultTuning.SHUTTLE_REACH）
# R2 推块（spreader）：弹射杆挂头落在推块**前面**，梭车从后面顶着挂头走；行程末端梭车刹停，挂头自己向前脱出、弹射杆被弹簧收起
# （真实 C-13 / EMALS 同理：飞机滑过梭车，弹射杆越过推块落到它前面）。推块是贴着杆臂下沿的阶梯楔：全宽、但整块低于杆臂，
# 靠高度间隙而不是横向间隙避让，所以飞机横向偏一点、偏航几度都不会穿模（validate 里按对正包络逐姿态核对）。
PUSH_GAP = 0.35                                      # px：推块前面离挂头后棱（R4 0.3 → 0.35：随动残差 6° 时挂头外伸角向后摆 2.4·sin6°）
PUSH_HW = 2.4                                         # 推块 / 底板半宽（= 挂头外伸 LB_PAD，罩住槽口 ±2）
SHOE_TOP = 0.3                                        # 底板高 px
PUSH_STEPS = (0.45, 0.6, 0.75)                        # 阶梯各级长 px（从前往后）
PUSH_MARGIN = 0.4                                     # px：每级顶面低于它前缘处杆臂下沿这么多（偏航 / 俯仰时杆臂下沿会移；R4 随动转角 × 俯仰让杆略侧倾）
# 对正包络（CatapultTuning.ALIGN_LATERAL / ALIGN_YAW_DEG）：挂头中心离中线 ≤ 0.05 m、机头偏航 ≤ 20°；机体相对甲板俯仰 ±6°。
# R4：挂上后前轮随动（转角 = −机头偏航），弹射杆顺着轨道，机身偏航只转支柱上半截；杆相对轨道只剩画面随动残差
# （同步 + 插值约 0.2 s × 行程中偏航角速度 ≤ 30°/s，test_emals_sim 核对）。行程中挂头横偏 ≤ CLASH_LATERAL_M（仿真最大 0.051 m）。
ALIGN_LATERAL_M, ALIGN_YAW_DEG, CLASH_PITCH_DEG = 0.05, 20.0, 6.0
CASTER_RESID_DEG, CLASH_LATERAL_M = 6.0, 0.08
HOOK_BEHIND_M = 0.10                                  # 前轮轮轴最多在起点后多少 m 挂钩（CatapultTuning.HOOK_BEHIND）：梭车车架仍在起点段槽里
CLASH_MARGIN = 0.01                                   # px：包络里任何姿态都要分开这么多


def bar_tip_ahead_px(pitch_down=0.0):
    """前起落架弹射杆放下坐稳后挂头中心在轮轴前多少 px（沿甲板）。"""
    return LG.lb_tip_ahead_px(pitch_down)


def _bar_point(a, c):
    """静载坐稳（机体平行甲板）时杆上一点：沿杆 a、垂直杆 c（px，相对铰点；c 负 = 放下后的下 / 后侧）→ (轮轴前 px, 甲板上 px)。"""
    phi = LG.LB_DEPLOY
    ahead = -LG.LB_ZC + a * math.sin(phi) - c * math.cos(phi)
    up = LG.KINDS["nose"]["radius"] * 16.0 - LG.LB_DROP + a * math.cos(phi) + c * math.sin(phi)
    return ahead, up


def tip_aft_corner_px():
    """挂头后下棱（最靠后）在挂头中心后多少 px：推块前面放在它后面 PUSH_GAP。"""
    return bar_tip_ahead_px() - _bar_point(LG.LB_LEN - 0.6, -LG.LB_HEAD)[0]


def arm_bottom_px(ahead):
    """杆臂下沿在轮轴前 ahead px 处离甲板多高（静载坐稳）。"""
    a0, a1 = -0.4, LG.LB_LEN - 0.6
    (z0, y0), (z1, y1) = _bar_point(a0, -LG.LB_T / 2), _bar_point(a1, -LG.LB_T / 2)
    return y1 + (ahead - z1) * (y0 - y1) / (z0 - z1)


def oct_bars(r):
    """正八边形截面 = 4 根宽 e 的条（0/90° 两根不转，±45° 两根绕轴转）；返回 (半长, 半宽)。"""
    return r, r * math.tan(math.pi / 8)


class Model:
    def __init__(self, name):
        self.name = name
        self.els = []  # dict(from, to, mats{face: material|None}, rot(axis, angle, origin)|None, part)

    def box(self, lo, hi, mats, rot=None, part=""):
        assert all(hi[i] - lo[i] > 0 for i in range(3)), (self.name, lo, hi)
        self.els.append({"from": [float(v) for v in lo], "to": [float(v) for v in hi], "mats": mats, "rot": rot, "part": part})

    def octagon(self, axis, c, r, a0, a1, mats, part=""):
        """沿 axis（'z' 或 'x'）的正八边形柱：中心 c=(u,v)（垂直于轴的两坐标），外接于半径 r 的内切圆，轴向 a0..a1。"""
        L, e = oct_bars(r)
        cu, cv = c
        for k, (hu, hv) in enumerate(((L, e), (e, L), (L, e), (L, e))):
            rot = None if k < 2 else (axis, 45.0 if k == 2 else -45.0, [cu, cv, (a0 + a1) / 2] if axis == "z" else [(a0 + a1) / 2, cu, cv])
            if axis == "z":
                self.box([cu - hu, cv - hv, a0], [cu + hu, cv + hv, a1], mats, rot, part)
            else:
                self.box([a0, cu - hu, cv - hv], [a1, cu + hu, cv + hv], mats, rot, part)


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

def track(part):
    """轨道段：整块、顶面 = 甲板（y 16）。中央槽 x 6..10 深 4 px，槽底两侧导轨；起点后端、末端前端封槽，末端槽里有制动缓冲块。"""
    m = Model(f"emals_track_{part}")
    deck = {"start": "deck_start", "mid": "deck_track", "end": "deck_end"}[part]
    m.box([0, 0, 0], [16, SLOT_FLOOR, 16], m_all("casing", up="slot", east="stator", west="stator"), part="base")
    m.box([0, SLOT_FLOOR, 0], [SLOT_X0, 16, 16], m_all("casing", up=deck, east="slot", down=None), part="deck")
    m.box([SLOT_X1, SLOT_FLOOR, 0], [16, 16, 16], m_all("casing", up=deck, west="slot", down=None), part="deck")
    # 导轨止于封槽块（ZF-1：原来通到方块边，端面和封槽块端面共面 → 闪）
    rz0, rz1 = (1, 16) if part == "end" else (0, 15) if part == "start" else (0, 16)
    m.box([SLOT_X0, SLOT_FLOOR, rz0], [SLOT_X0 + RAIL_W, SLOT_FLOOR + 1, rz1], m_all("rail", down=None), part="rail")
    m.box([SLOT_X1 - RAIL_W, SLOT_FLOOR, rz0], [SLOT_X1, SLOT_FLOOR + 1, rz1], m_all("rail", down=None), part="rail")
    if part == "start":
        m.box([SLOT_X0, SLOT_FLOOR, 15], [SLOT_X1, 16, 16], m_all("casing", up=deck, north="slot", down=None), part="cap")
    if part == "end":
        m.box([SLOT_X0, SLOT_FLOOR, 0], [SLOT_X1, 16, 1], m_all("casing", up=deck, south="hazard", down=None), part="cap")
        m.box([SLOT_X0 + RAIL_W, SLOT_FLOOR, 1], [SLOT_X1 - RAIL_W, 15, 4], m_all("brake", down=None), part="brake")
    return m


def controller():
    """控制台：机柜 + 斜面操作台（−22.5°，面向北）+ 显示屏罩 + 顶部三色灯。"""
    m = Model("emals_controller")
    m.box([1, 0, 1], [15, 1, 15], m_all("cabinet", up=None), part="plinth")
    m.box([1.5, 1, 3], [14.5, 9, 14.5], m_all("cabinet", north="vent", up=None, down=None), part="body")
    m.box([1.6, 8, 1.5], [14.4, 9.5, 9.5], m_all("cabinet", up="panel"), rot=("x", -22.5, [8, 9, 9]), part="desk")  # 比机柜窄 0.1（ZF-1：侧面不共面）
    m.box([1.5, 9, 9], [14.5, 14, 14.5], m_all("cabinet", down=None), part="hood")
    m.box([3, 10, 8.5], [13, 13.5, 9], m_all("cabinet", north="screen"), part="screen")
    m.box([4, 14, 10], [12, 15, 13], m_all("cabinet", north="lamp", up="panel"), part="lamps")
    m.box([12, 9.5, 4], [13.5, 10.5, 5.5], m_all("knob"), rot=("x", -22.5, [8, 9, 9]), part="knob")
    return m


def shuttle_front_z():
    """推块前面的模型 Z（模型朝北，Z 小 = 靠前）：挂头中心在梭车中心前 (挂头前伸 − 梭车前伸)，再往后挂头后棱 + 间隙。"""
    return 8.0 - (bar_tip_ahead_px() - SHUTTLE_REACH_M * 16) + tip_aft_corner_px() + PUSH_GAP


def push_steps():
    """推块阶梯 [(z0, z1, 顶高)]（模型 Z；顶高 = 该级前缘处杆臂下沿 − PUSH_MARGIN）。"""
    out, z = [], shuttle_front_z()
    for L in PUSH_STEPS:
        ahead = SHUTTLE_REACH_M * 16 + (8.0 - z)  # 模型 Z → 轮轴前 px
        out.append((z, z + L, round(arm_bottom_px(ahead) - PUSH_MARGIN, 3)))
        z += L
    return out


def shuttle():
    """梭车（partial，朝北；y 0 = 甲板顶面，车架中心在方块中心）：槽里的车架 + 罩住槽口的底板 + 贴着杆臂下沿的阶梯推块
    （前面顶弹射杆挂头）。"""
    m = Model("emals_shuttle")
    depth = 16 - SLOT_FLOOR
    steps = push_steps()
    zf, zb = steps[0][0], steps[-1][1]
    m.box([SLOT_X0 + RAIL_W + 0.05, -depth + 0.25, SHUTTLE_Z0], [SLOT_X1 - RAIL_W - 0.05, 0, SHUTTLE_Z1],
          m_all("shuttle_dark"), part="carriage")
    m.box([8 - PUSH_HW, 0, zf], [8 + PUSH_HW, SHOE_TOP, zb + 1.0], m_all("shuttle_dark"), part="shoe")
    for k, (z0, z1, top) in enumerate(steps):
        m.box([8 - PUSH_HW, SHOE_TOP, z0], [8 + PUSH_HW, top, z1],
              m_all("shuttle", north="hazard" if k == 0 else "shuttle"), part="pusher")
    return m


def all_models():
    return {"emals_track_start": track("start"), "emals_track_mid": track("mid"), "emals_track_end": track("end"),
            "emals_controller": controller(), "emals_shuttle": shuttle()}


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
    track = {"variants": {}}
    for part in ("start", "mid", "end"):
        for f, y in FACING_Y.items():
            v = {"model": f"radaraddon:block/emals_track_{part}"}
            if y:
                v["y"] = y
            track["variants"][f"facing={f},part={part}"] = v
    ctrl = {"variants": {}}
    for f, y in FACING_Y.items():
        for pw in ("false", "true"):
            v = {"model": "radaraddon:block/emals_controller"}
            if y:
                v["y"] = y
            ctrl["variants"][f"facing={f},powered={pw}"] = v
    return {"emals_track": track, "emals_controller": ctrl}


def loot(block):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0.0,
            "entries": [{"type": "minecraft:item", "name": f"radaraddon:{block}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


# ---------------- 校验 ----------------

def _mm(A, B):
    return tuple(tuple(sum(A[i][k] * B[k][j] for k in range(3)) for j in range(3)) for i in range(3))


def _mv(A, v):
    return tuple(sum(A[i][k] * v[k] for k in range(3)) for i in range(3))


def _rot_x_pitch(pd):
    """机体相对甲板低头 pd rad：前方（−z）的点往下。"""
    c, s = math.cos(pd), math.sin(pd)
    return ((1, 0, 0), (0, c, s), (0, -s, c))


def _rot_y(a):
    c, s = math.cos(a), math.sin(a)
    return ((c, 0, s), (0, 1, 0), (-s, 0, c))


_NOSE = {}
NOSE_KINDS = tuple(LG.LB_KINDS)  # 带弹射杆的前起落架：标准前轮、VW-2 大轮前起落架


def _nose_model(kind):
    if kind not in _NOSE:
        _NOSE[kind] = LG.build(kind)
    return _NOSE[kind]


def _nose_pose(kind, pitch, bar, steer=0.0):
    """静载前起落架姿态 + 轮轴（两轮轴心中点 = 转向轴上，转向不动它）。steer：转向角 rad（右正，同物理）。"""
    mdl = _nose_model(kind)
    k = LG.KINDS[kind]
    p = LG.pose(kind, 1.0, 1.0, k["sag"] * k["travel"], steer, 0.0, 0.0, bar, bar_pitch=pitch)
    pts = [LG.world_point(mdl, b["name"], b["pivot"], p) for b in mdl.bones if b["name"] in ("wheel_l", "wheel_r")]
    ax = tuple(sum(q[j] for q in pts) / len(pts) for j in range(3))
    return mdl, p, (0.0, ax[1], ax[2])


def bar_head_deck(kind, pitch):
    """模型里弹射杆放下坐稳后挂头中心相对（虚拟）挂点的 (沿甲板前伸 px, 离挂点高 px)；虚拟挂点 = 轮轴沿机体向下
    lb_hub_drop（大轮前起落架；标准前轮 = 轮轴）。两种前起落架必须一样（弹射物理只认挂点）。"""
    mdl, p, ax = _nose_pose(kind, pitch, 1.0)
    lbb = next(b for b in mdl.bones if b["name"] == "launch_bar")
    head = LG.world_point(mdl, "launch_bar", [0.0, lbb["pivot"][1] + LG.LB_LEN - 0.3, lbb["pivot"][2]], p)
    q = _mv(_rot_x_pitch(pitch), (0.0, head[1] - ax[1], head[2] - ax[2]))
    hd = LG.lb_hub_drop_px(kind)
    return -(q[2] - hd * math.sin(pitch)), q[1] + hd * math.cos(pitch)


def nose_in_deck_frame(pitch, yaw, lat_px, bar, kind="nose", resid=0.0):
    """前起落架（静载）各块 OBB 换到甲板系：原点 = 轨道中线上、梭车锁定的挂头位置下方的甲板点（x 右、y 上、z 前为负）。
    机体相对甲板低头 pitch（弹射杆按 lb_seated 修正）、绕轮轴偏航 yaw（_rot_y 正 = 向左）；R4 前轮随动：转向角 = yaw + resid，
    转向叉 / 机轮 / 弹射杆相对轨道只偏 resid（画面随动残差）。轮轴（= 物理挂点所在纵线）离中线 lat_px。前轮压在甲板上（轮轴离甲板 = 轮半径）。
    挂头在（虚拟）挂点前 lb_tip_ahead（沿杆方向，梭车按它在轨道上的投影锁定：EmalsTrackBlockEntity.lockedS）；
    虚拟挂点在轮轴沿机体向下 lb_hub_drop 处（大轮前起落架）。"""
    mdl, p, ax = _nose_pose(kind, pitch, bar, yaw + resid)
    Rp, Ry = _rot_x_pitch(pitch), _rot_y(yaw)
    R = _mm(Ry, Rp)
    shift = LG.lb_tip_ahead_px(pitch, kind) * math.cos(resid) - LG.lb_hub_drop_px(kind) * math.sin(pitch)
    out = []
    for (i, c, axes, half) in AC.obbs(mdl, p):
        q = _mv(Rp, tuple(c[j] - ax[j] for j in range(3)))
        q = _mv(Ry, (q[0], q[1] + LG.r_px(kind), q[2]))
        out.append((i, (q[0] + lat_px, q[1], q[2] + shift), tuple(_mv(R, a) for a in axes), half))
    return out


def shuttle_in_deck_frame(mdl):
    """梭车各块（不转的盒子）换到同一甲板系：渲染把梭车中心放在挂头中心后 (挂头静载前伸 − 梭车前伸)。"""
    back = bar_tip_ahead_px() - SHUTTLE_REACH_M * 16
    out = []
    for i, e in enumerate(mdl.els):
        lo, hi = e["from"], e["to"]
        c = ((lo[0] + hi[0]) / 2 - 8, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2 - 8 + back)
        out.append((i, c, ((1, 0, 0), (0, 1, 0), (0, 0, 1)), tuple((hi[j] - lo[j]) / 2 for j in range(3))))
    return out


DECK_PLATES = [(100, (s * 16.0, -2.0, 0.0), ((1, 0, 0), (0, 1, 0), (0, 0, 1)), (14.0, 2.0, 40.0)) for s in (-1, 1)]  # 槽两侧 |x| ≥ 2


def _aabb(o):
    _, c, ax, h = o
    return [tuple(c[j] - sum(abs(ax[k][j]) * h[k] for k in range(3)) for j in range(3)),
            tuple(c[j] + sum(abs(ax[k][j]) * h[k] for k in range(3)) for j in range(3))]


def clash_scan(shuttle_mdl, kind="nose"):
    """对正包络（机身偏航 ±ALIGN_YAW × 随动残差 ±CASTER_RESID、挂头横偏 ±CLASH_LATERAL、俯仰 ±CLASH_PITCH）× 弹射杆放下全过程：
    返回 (最大穿入深度, 姿态), 姿态数。"""
    mdl = _nose_model(kind)
    sh = shuttle_in_deck_frame(shuttle_mdl)
    sh_box = [_aabb(o) for o in sh]
    lat = CLASH_LATERAL_M * 16
    worst, n = (-1e9, ""), 0
    pitches = [math.radians(d) for d in (-CLASH_PITCH_DEG, -CLASH_PITCH_DEG / 2, 0.0, CLASH_PITCH_DEG / 2, CLASH_PITCH_DEG)]
    resids = [math.radians(d) for d in (-CASTER_RESID_DEG, 0.0, CASTER_RESID_DEG)]
    for pd in pitches:
      for yw in (math.radians(-ALIGN_YAW_DEG), 0.0, math.radians(ALIGN_YAW_DEG)):
        for rs in resids:
            for lx in (-lat, 0.0, lat):
                for bar in (0.0, 0.2, 0.4, 0.6, 0.8, 0.9, 1.0):
                    n += 1
                    nose = nose_in_deck_frame(pd, yw, lx, bar, kind, rs)
                    for o in nose:
                        lo, hi = _aabb(o)
                        is_bar = mdl.cubes[o[0]]["bone"] == "launch_bar"
                        # 槽里的车架顶面齐甲板：机轮压过槽口和压在甲板上一样（八角轮俯仰时棱角会略低于甲板面），只查弹射杆
                        others = [(d, b) for d, b in zip(sh, sh_box) if is_bar or shuttle_mdl.els[d[0]]["part"] != "carriage"]
                        others += [(d, _aabb(d)) for d in DECK_PLATES] if is_bar else []
                        for s, (slo, shi) in others:
                            if any(lo[j] > shi[j] + 0.5 or slo[j] > hi[j] + 0.5 for j in range(3)):
                                continue
                            d = AC.sat_depth(o, s)
                            if d > worst[0]:
                                part = mdl.cubes[o[0]].get("part") or mdl.cubes[o[0]]["bone"]
                                what = "deck" if s[0] == 100 else shuttle_mdl.els[s[0]]["part"]
                                worst = (d, f"{part}×{what} pitch {math.degrees(pd):.0f}° yaw {math.degrees(yw):.0f}° "
                                            f"resid {math.degrees(rs):.0f}° lat {lx / 16:.3f} m bar {bar}")
    return worst, n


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
    full = ("emals_track_start", "emals_track_mid", "emals_track_end", "emals_controller")
    for name in full:
        for el in models[name].els:
            if el["rot"] is None and (min(el["from"]) < 0 or max(el["to"]) > 16):
                errs.append(f"{name}: element leaves the block")
    # 轨道：顶面齐平 y 16；槽两侧甲板板与槽宽一致
    for part in ("start", "mid", "end"):
        decks = [e for e in models[f"emals_track_{part}"].els if e["part"] == "deck"]
        if not decks or any(e["to"][1] != 16 for e in decks):
            errs.append(f"track {part}: deck top not flush at y 16")
    # 梭车：车架在槽里、两条导轨之间；推块和底板在甲板上
    sh = models["emals_shuttle"].els
    car = [e for e in sh if e["part"] == "carriage"][0]
    if not (car["from"][0] >= SLOT_X0 + RAIL_W and car["to"][0] <= SLOT_X1 - RAIL_W and car["from"][1] >= -(16 - SLOT_FLOOR)):
        errs.append("shuttle carriage does not fit between the slot rails")
    if any(e["from"][1] < 0 for e in sh if e["part"] != "carriage"):
        errs.append("shuttle pusher / shoe below deck")
    # 挂钩最靠后（轮轴在起点后 HOOK_BEHIND）时梭车车架后端仍在起点段槽里（起点段后端封槽 1 px）
    rear_px = (SHUTTLE_REACH_M - HOOK_BEHIND_M) * 16 - (SHUTTLE_Z1 - 8.0)
    if rear_px < 1.0:
        errs.append(f"shuttle carriage leaves the start slot when hooked {HOOK_BEHIND_M} m behind the start ({rear_px:.2f} px)")
    # 挂头必须落在推块前面、贴得够近（看得出是推块在顶它）：静载正对时间隙 = PUSH_GAP
    gap = shuttle_front_z() - (8.0 - (bar_tip_ahead_px() - SHUTTLE_REACH_M * 16) + tip_aft_corner_px())
    if not (0.1 <= gap <= 0.35):
        errs.append(f"pusher front {gap:.3f} px behind the launch-bar head (want 0.1..0.35)")
    # 对正包络里逐姿态做 OBB 分离轴检查：两种前起落架（弹射杆 0..1 放下）× 梭车，弹射杆 × 甲板板
    worst, cfgs = clash_scan(models["emals_shuttle"])
    if worst[0] > -CLASH_MARGIN:
        errs.append(f"launch bar / nose gear clips shuttle or deck: depth {worst[0]:.3f} px at {worst[1]}")
    worst_big, _ = clash_scan(models["emals_shuttle"], "nose_big")
    if worst_big[0] > -CLASH_MARGIN:
        errs.append(f"launch bar / big nose gear clips shuttle or deck: depth {worst_big[0]:.3f} px at {worst_big[1]}")
    # VW-2：大轮前起落架的挂头相对虚拟挂点 = 标准前轮（模型实测，不只是公式），弹射物理与梭车画面不用分种类
    head_err = 0.0
    for d in (-CLASH_PITCH_DEG, -CLASH_PITCH_DEG / 2, 0.0, CLASH_PITCH_DEG / 2, CLASH_PITCH_DEG):
        heads = {kk: bar_head_deck(kk, math.radians(d)) for kk in NOSE_KINDS}
        ref = heads["nose"]
        head_err = max(head_err, abs(ref[0] - LG.lb_tip_ahead_px(math.radians(d))),
                       *(abs(h[j] - ref[j]) for h in heads.values() for j in range(2)))
    # 俯仰 ±6° 时虚拟挂点比标准轮轴高 hd·(1 − cos p) ≈ 0.02 px（机体系下移、甲板系不完全竖直），挂头前伸差同量级（约 1 mm）
    if head_err > 0.05:
        errs.append(f"launch-bar head differs between nose gears / formula by {head_err:.3f} px")
    stats["checks"] = {"barTipAheadPx": r4(bar_tip_ahead_px()), "pushGapPx": r4(gap),
                       "pushSteps": [[r4(v) for v in s] for s in push_steps()], "carriageRearAtHookBehindPx": r4(rear_px),
                       "clash": {"poses": cfgs, "minClearancePx": r4(-worst[0]), "at": worst[1]},
                       "clashBigNose": {"poses": cfgs, "minClearancePx": r4(-worst_big[0]), "at": worst_big[1]},
                       "barHeadMatchPx": r4(head_err),
                       "envelope": {"lateralM": ALIGN_LATERAL_M, "yawDeg": ALIGN_YAW_DEG, "pitchDeg": CLASH_PITCH_DEG,
                                    "casterResidDeg": CASTER_RESID_DEG, "strokeLateralM": CLASH_LATERAL_M}}
    return errs, stats


# ---------------- 演示 ----------------

def preview_payload(models, png_b64, replays):
    nose = LG.build("nose")
    lg_cubes = [{"bone": c["bone"], "min": c["min"], "size": c["size"], "rot": c["rot"], "pivot": c["pivot"]} for c in nose.cubes]
    data = {"texture": "data:image/png;base64," + png_b64, "tex": [W, H, COLS, ROWS], "tiles": TILES, "replays": replays,
            "models": {}, "nose": {"bones": nose.bones, "cubes": lg_cubes, "lbDeploy": LG.LB_DEPLOY,
                                   "hubY": LG.hub_y("nose"), "radius": LG.KINDS["nose"]["radius"], "sag": LG.KINDS["nose"]["sag"],
                                   "travel": LG.KINDS["nose"]["travel"],
                                   "lb": {"len": LG.LB_LEN, "drop": LG.LB_DROP, "zc": LG.LB_ZC, "head": LG.LB_HEAD, "seat": LG.LB_SEAT,
                                          "tip0": bar_tip_ahead_px() / 16}},
            "consts": {"slot": [SLOT_X0, SLOT_X1, SLOT_FLOOR], "reach": SHUTTLE_REACH_M}}
    k = LG.KINDS["nose"]
    data["nose"]["link"] = {"d0": LG.link_top_y("nose") - (LG.hub_y("nose") + LG.LINK_ABOVE_HUB), "len": k["link_len"],
                            "side": k["link_side"], "door": k["door_dir"] * math.radians(k["door_deg"])}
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

    files["assets/radaraddon/textures/block/emals.png"] = png
    for name, mdl in models.items():
        put_json(f"assets/radaraddon/models/block/{name}.json", to_json_model(mdl))
    put_json("assets/radaraddon/models/item/emals_track.json", {"parent": "radaraddon:block/emals_track_start"})
    put_json("assets/radaraddon/models/item/emals_controller.json", {"parent": "radaraddon:block/emals_controller"})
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
              "checks": ["Java 坐标 −16..32", "整块模型不出方块", "旋转合法（单轴 0/±22.5/±45）", "最薄 0.2 px", "UV 在贴图格内",
                         "轨道顶面齐平 y 16", "梭车车架在槽里两导轨之间", "推块紧贴弹射杆挂头后面（间隙 0.1–0.3 px）",
                         "对正包络（横偏 / 偏航 / 俯仰）× 弹射杆放下全过程：前起落架不碰梭车、挂头不碰甲板（OBB 分离轴）",
                         "挂钩最靠后时梭车车架仍在起点段槽里",
                         "贴图全不透明"],
              "replays": sorted(replays)}
    put_json("validation.json", report)
    return files, errs


GAME_PREFIXES = ("assets/radaraddon/textures/block/emals", "assets/radaraddon/models/block/emals",
                 "assets/radaraddon/models/item/emals", "assets/radaraddon/blockstates/emals", "data/radaraddon/loot_tables/blocks/emals")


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
