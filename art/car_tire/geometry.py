"""CT-1 汽车轮胎原创几何（小 r 0.7 / 中 r 1.0 / 大 r 1.5），MC 模型空间、像素单位。

坐标：原点 = 方块底面中心，y 向上，车头 = −Z，外侧 = +X（按右侧轮胎做；左侧由渲染器绕 Y 转 180°）；16 px = 1 格。
- 静态机壳（方块模型，区块渲染）：Create 齿轮箱同款外形——上下 2 px 安山机壳板 + 内缩 0.95 px 的芯；内侧面（−X）是
  `create:block/gearbox` 轴孔，Create 原版半截轴从中心伸到这面；外侧面（+X）中间开一条竖滑槽（z ±3、底在 x 5）。
- 活动件（GeckoLib，骨骼名是代码契约，见 client.CarTireRenderer / vehicle.wheel.CarTirePose）：
  carrier（托架 + 上下摆臂，随减震上下）→ steer（转向立柱 + 短轴，主销在轮心）→ wheel（胎体、轮辋、轮毂、螺栓，按地速滚转）；
  spring_u / spring_l（托架上 / 下方的弹簧，按长度缩放，铰点在滑槽顶 / 底）。
- 胎体按 MC 像素画法做"像素圆"：全部是轴对齐方块（没有斜转的块），格子 (i, j) 中心离轮心 ≤ 半径就算在圆里，
  按行 / 列贪心合并成长方块（互不重叠 → 侧面共面也不闪）。三种轮胎同一张像素图：半径 8 格（格边长 = 半径 / 8：小 1.5 / 中 2 /
  大 3 px，用户 10-28 嫌 1 px 一格"太精细"），外圈胎面带（7..8 格，全宽）+ 内圈胎侧（4..7 格，两侧各窄 BEAD_STEP）+ 内凹的
  轮辋盘 + 2×2 格轮毂 + 黄铜中心盖。摆臂和立柱从环的内孔进到轮心，转动 / 转向都不碰胎。
- 物理尺寸来自 WheelKind（半径、行程、下沉比例、转角）与 CarTireMount（轮心外移 = 8 + gap + 胎宽/2 px），测试核对。
"""
import math

PX = 16.0
HUB_Y = 8.0
# ZF-1：同一平面上朝向相同、互相重叠又露在外面的面会闪；需要错开的地方至少错 ZF_STEP px
ZF_STEP = 0.06
# 外侧滑槽（CarTirePose 同值）：y 2..14（上下 2 px 机壳板），托架高 4 px，静载居中，上下各能动 SLOT_PX
SLOT_BOTTOM, SLOT_TOP, CARRIER_H = 2.0, 14.0, 4.0
SLOT_PX = (SLOT_TOP - SLOT_BOTTOM - CARRIER_H) / 2.0
SLOT_Z = 2.8        # 滑槽半宽（z）
SLOT_BACK = 4.0     # 滑槽底面 x
CORE = 8.0 - 0.95   # 芯外表面（同 Create 齿轮箱内缩 0.95 px）
# 轮拱缺口：外侧前后两角（|z| ≥ NOTCH_Z）机壳板只到 x NOTCH_X、芯再内缩 1 px——满舵时胎侧扫进来的地方
# （animcheck 扫出来：三种轮胎在 |z| ≥ 3.5 处最深到 x 5.15）；中间留一条 ±NOTCH_Z 的凸台装滑槽
NOTCH_Z, NOTCH_X = 3.5, 5.0
# 托架 / 摆臂 / 立柱 / 短轴
CARRIER_X = (4.1, 8.3)
CARRIER_Z = 2.4
ARM_Y = (0.9, 1.9)      # 上 / 下摆臂离轮心高度范围（对称）
ARM_Z = 0.7
UPRIGHT_HX, UPRIGHT_HY, UPRIGHT_HZ = 0.8, 2.6, 1.0
STUB_R = 0.9
# 弹簧：4 片 + 中心杆
SPRING_X = (4.4, 7.6)
SPRING_Z = 2.0
SPRING_COILS, COIL_H = 3, 0.8
ROD_X, ROD_Z = (5.7, 6.3), 0.3
# 胎体（像素圆，单位 = 格，格边长 = 外径 / CELLS_R）：外径 8 格、胎面带内径 7 格、内孔 4 格（轮辋盘 5 格，边缘埋进胎侧）、
# 轮毂 1.5 格（= 2×2 格）。BEAD_STEP 胎侧比胎面每边窄（px）；辋面凹进 RIM_RECESS；轮辋厚 RIM_T；轮毂凸出辋面 HUB_T；中心盖再凸 CAP_OUT
CELLS_R, CELLS_MID, CELLS_HOLE, CELLS_HUB = 8, 7, 4, 1.5
BEAD_STEP = 0.5
RIM_RECESS, RIM_T, HUB_T, CAP_OUT = 1.0, 1.0, 1.0, 0.5

# 与 vehicle/wheel/WheelKind.java（TIRE_*）、CarTireMount 一致（tools/ai/test_car_tire_assets.py 核对）
#   width：胎宽 px；gap：机壳外侧面到胎内侧面 px（满舵时胎侧在 |z| < NOTCH_Z 里不越过机壳外侧面）；
#   item_scale：物品图标缩放；像素圆格边长 = 半径 × 16 / CELLS_R
KINDS = {
    "small": {"id": "tire_s", "block": "car_tire_small", "radius": 0.75, "travel": 0.50, "sag": 0.35, "steer_deg": 35.0,
              "width": 8.0, "gap": 4.0, "item_scale": 0.8},
    "medium": {"id": "tire_m", "block": "car_tire_medium", "radius": 1.00, "travel": 0.60, "sag": 0.35, "steer_deg": 35.0,
               "width": 12.0, "gap": 4.0, "item_scale": 0.66},
    "large": {"id": "tire_l", "block": "car_tire_large", "radius": 1.50, "travel": 0.70, "sag": 0.35, "steer_deg": 30.0,
              "width": 16.0, "gap": 4.0, "item_scale": 0.5},
}

# 贴图 128×128：材质 → (u, v, w, h) 贴图像素区域（1 模型像素 = 1 贴图像素；面比区域大才拉伸）
TEX = 128
TILES = {
    "rubber": (0, 0, 32, 32), "tread": (32, 0, 32, 32), "bead": (64, 0, 32, 32), "rim": (96, 0, 32, 32),
    "hub": (0, 32, 16, 16), "cap": (16, 32, 16, 16), "carrier": (48, 32, 16, 16),
    "arm": (64, 32, 16, 16), "upright": (80, 32, 16, 16), "spring": (96, 32, 16, 16), "rod": (112, 32, 16, 16),
    "slot": (0, 48, 6, 12),
}
FACES = ("north", "south", "east", "west", "up", "down")


def mats(all=None, **kw):
    m = {f: all for f in FACES}
    for k, v in kw.items():
        if k == "sides":
            for f in ("north", "south", "east", "west"):
                m[f] = v
        elif k == "ends":
            for f in ("up", "down"):
                m[f] = v
        elif k == "x":
            m["east"] = m["west"] = v
        elif k == "z":
            m["north"] = m["south"] = v
        else:
            m[k] = v
    return m


class Model:
    def __init__(self, kind):
        self.kind = kind
        self.bones = []  # dict(name, parent, pivot)
        self.cubes = []  # dict(bone, min, size, mats, rot=(rx,ry,rz) deg, pivot, part)

    def bone(self, name, parent, pivot):
        self.bones.append({"name": name, "parent": parent, "pivot": [float(v) for v in pivot]})

    def box(self, bone, lo, hi, m, rot=None, pivot=None, part=None):
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": [float(v) for v in pivot] if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "part": part or bone})


# ---------------- 尺寸 ----------------

def r_px(kind):
    return KINDS[kind]["radius"] * PX


def x_c(kind):
    """轮心（胎宽中线）x px = 8 + gap + 胎宽/2 = WheelKind.anchorSide × 16。"""
    k = KINDS[kind]
    return 8.0 + k["gap"] + k["width"] / 2.0


def anchor_side(kind):
    return x_c(kind) / PX


def anchor_y(kind):
    """挂点高（格）：静载轮心在方块中心 → 0.5 + 行程 × (1 − 下沉比例)。"""
    k = KINDS[kind]
    return 0.5 + k["travel"] * (1.0 - k["sag"])


def static_comp(kind):
    k = KINDS[kind]
    return k["sag"] * k["travel"]


def rim_planes(kind):
    """轮辋内 / 外侧面 x（辋面比胎外侧面凹 RIM_RECESS）。"""
    k = KINDS[kind]
    out = x_c(kind) + k["width"] / 2.0 - RIM_RECESS
    return out - RIM_T, out


# ---------------- 几何 ----------------

def pixel_set(r_out, r_in=None):
    """像素圆 / 圆环：{(i, j)}，像素 (i, j) 占 z i..i+1、y j..j+1（相对轮心），中心离轮心 d：r_in < d ≤ r_out。"""
    n = int(math.ceil(r_out)) + 1
    out = set()
    for j in range(-n, n):
        for i in range(-n, n):
            d2 = (i + 0.5) ** 2 + (j + 0.5) ** 2
            if d2 <= r_out * r_out + 1e-9 and (r_in is None or d2 > r_in * r_in + 1e-9):
                out.add((i, j))
    return out


def _greedy(cells, transpose):
    """贪心合并成长方块（先沿一个方向延长、再沿另一个方向延长），返回 [(i0, j0, i1, j1)]（含端点格）。"""
    cs = {(j, i) for (i, j) in cells} if transpose else set(cells)
    left, rects = set(cs), []
    for a, b in sorted(cs, key=lambda c: (-c[1], c[0])):
        if (a, b) not in left:
            continue
        a1 = a
        while (a1 + 1, b) in left:
            a1 += 1
        b0 = b
        while all((x, b0 - 1) in left for x in range(a, a1 + 1)):
            b0 -= 1
        for x in range(a, a1 + 1):
            for y in range(b0, b + 1):
                left.discard((x, y))
        rects.append((a, b0, a1, b) if not transpose else (b0, a, b, a1))
    return rects


def pixel_boxes(cells):
    """像素集合 → 不重叠的长方块（横向、纵向两种合并取块数少的）。"""
    a, b = _greedy(cells, False), _greedy(cells, True)
    return a if len(a) <= len(b) else b


def cell_px(kind):
    """像素圆格边长 px（三种轮胎都是半径 CELLS_R 格）。"""
    return r_px(kind) / CELLS_R


def pixel_disc(mdl, bone, cells, q, x0, x1, m, part):
    """像素集合（格边长 q px）按长方块放进模型（轴 = X，轮心 y = HUB_Y、z = 0）。"""
    for i0, j0, i1, j1 in pixel_boxes(cells):
        mdl.box(bone, [x0, HUB_Y + j0 * q, i0 * q], [x1, HUB_Y + (j1 + 1) * q, (i1 + 1) * q], m, part=part)


def build(kind):
    k = KINDS[kind]
    m = Model(kind)
    cx, r, w = x_c(kind), r_px(kind), k["width"]
    m.bone("root", None, [0, 0, 0])
    m.bone("carrier", "root", [6.2, HUB_Y, 0])
    m.bone("steer", "carrier", [cx, HUB_Y, 0])
    m.bone("wheel", "steer", [cx, HUB_Y, 0])
    m.bone("spring_u", "root", [6.0, SLOT_TOP, 0])
    m.bone("spring_l", "root", [6.0, SLOT_BOTTOM, 0])

    # 托架（在滑槽里上下滑）+ 上下摆臂（球头插进立柱）
    m.box("carrier", [CARRIER_X[0], HUB_Y - CARRIER_H / 2, -CARRIER_Z], [CARRIER_X[1], HUB_Y + CARRIER_H / 2, CARRIER_Z],
          mats("carrier"), part="carrier")
    for sgn in (1, -1):
        y0, y1 = (HUB_Y + ARM_Y[0], HUB_Y + ARM_Y[1]) if sgn > 0 else (HUB_Y - ARM_Y[1], HUB_Y - ARM_Y[0])
        m.box("carrier", [CARRIER_X[1] - 0.4, y0, -ARM_Z], [cx - UPRIGHT_HX + 0.2, y1, ARM_Z], mats("arm"), part="arm")
    # 转向立柱（主销在轮心）+ 短轴（插进轮辋中心，轮子绕它转）
    rim_in, rim_out = rim_planes(kind)
    m.box("steer", [cx - UPRIGHT_HX, HUB_Y - UPRIGHT_HY, -UPRIGHT_HZ], [cx + UPRIGHT_HX, HUB_Y + UPRIGHT_HY, UPRIGHT_HZ],
          mats("upright"), part="upright")
    m.box("steer", [cx + UPRIGHT_HX - 0.2, HUB_Y - STUB_R, -STUB_R], [rim_in, HUB_Y + STUB_R, STUB_R], mats("upright"), part="stub")

    # 胎体（像素圆，半径 8 格）：外圈胎面带（全宽）+ 内圈胎侧（两侧各窄 BEAD_STEP）
    q = cell_px(kind)
    x0, x1 = cx - w / 2, cx + w / 2
    pixel_disc(m, "wheel", pixel_set(CELLS_R, CELLS_MID), q, x0, x1, mats("tread", x="rubber"), "tire")
    pixel_disc(m, "wheel", pixel_set(CELLS_MID, CELLS_HOLE), q, x0 + BEAD_STEP, x1 - BEAD_STEP, mats("bead"), "tire")
    # 轮辋盘：比内孔大 1 格（边缘埋进胎侧），辋面凹进 RIM_RECESS
    pixel_disc(m, "wheel", pixel_set(CELLS_HOLE + 1), q, rim_in, rim_out, mats("rim"), "rim")
    # 轮毂 2×2 格（凸出辋面，外面与胎侧面平）+ 黄铜中心盖 1 格
    pixel_disc(m, "wheel", pixel_set(CELLS_HUB), q, rim_out, rim_out + HUB_T, mats("hub"), "hub")
    m.box("wheel", [rim_out + HUB_T - 0.5, HUB_Y - q / 2, -q / 2], [rim_out + HUB_T + CAP_OUT, HUB_Y + q / 2, q / 2], mats("cap"), part="hub")

    # 弹簧：托架上方（滑槽顶 → 托架顶）、下方（滑槽底 → 托架底），各 4 片 + 中心杆；骨骼按长度缩放
    span = SLOT_PX  # 静载时每段弹簧长 = 滑槽余量
    for name, lo_y in (("spring_u", HUB_Y + CARRIER_H / 2), ("spring_l", SLOT_BOTTOM)):
        for i in range(SPRING_COILS):
            y0 = lo_y + i * (span - COIL_H) / (SPRING_COILS - 1)
            m.box(name, [SPRING_X[0], y0, -SPRING_Z], [SPRING_X[1], y0 + COIL_H, SPRING_Z], mats("spring"), part=name)
        m.box(name, [ROD_X[0], lo_y + 0.05, -ROD_Z], [ROD_X[1], lo_y + span - 0.05, ROD_Z], mats("rod"), part=name)
    return m


# ---------------- 静态机壳（Java 方块模型元素，模型坐标；贴图键：casing / opening / tire） ----------------

def casing():
    """[{"from","to","faces": {面: (贴图键, uv 或 None=按位置自动)}, "part"}]。uv 用 0..16（tire 贴图 128 px → 贴图像素 / 8）。
    外形 = Create 齿轮箱（上下板 + 内缩 0.95 px 的芯，内侧面轴孔）+ 外侧轮拱缺口 + 中间凸台上的滑槽（两条导轨夹着）。"""
    c = "casing"
    els = []

    def el(lo, hi, faces):
        els.append({"from": list(lo), "to": list(hi), "faces": faces, "part": "casing"})

    allf = {f: (c, None) for f in FACES}
    for y0, y1 in ((0, 2), (14, 16)):
        el([-8, y0, -8], [NOTCH_X, y1, 8], dict(allf))
        el([NOTCH_X, y0, -NOTCH_Z], [8, y1, NOTCH_Z], {f: (c, None) for f in FACES if f != "west"})
    su, sv, sw, sh = TILES["slot"]
    floor = NOTCH_X - 0.95
    # 芯中段：内侧轴孔，外侧是滑槽底（暗色导轨）
    el([-CORE, 2, -SLOT_Z], [SLOT_BACK, 14, SLOT_Z],
       {"west": ("opening", None), "east": ("tire", [su / 8, sv / 8, (su + sw) / 8, (sv + sh) / 8])})
    for zs in (-1, 1):
        # 芯前 / 后段：内侧轴孔贴图其余部分，前后面安山机壳，外侧面 = 缺口底（比板再凹 0.95 px）
        z0, z1 = (-CORE, -SLOT_Z) if zs < 0 else (SLOT_Z, CORE)
        el([-CORE, 2, z0], [floor, 14, z1], {"west": ("opening", None), "east": (c, None), ("north" if zs < 0 else "south"): (c, None)})
        # 导轨：夹着滑槽，朝外 / 朝缺口 / 朝槽三面
        r0, r1 = (-NOTCH_Z, -SLOT_Z) if zs < 0 else (SLOT_Z, NOTCH_Z)
        el([floor, 2, r0], [CORE, 14, r1], {"east": (c, None), "north": (c, None), "south": (c, None)})
    return els


def casing_boxes():
    """检查用：机壳元素 → 立方体（与 Model.cubes 同格式，骨骼 root、部件 casing）。"""
    out = []
    for e in casing():
        lo, hi = e["from"], e["to"]
        out.append({"bone": "root", "min": [float(v) for v in lo], "size": [float(hi[i] - lo[i]) for i in range(3)],
                    "mats": None, "rot": [0.0, 0.0, 0.0], "pivot": [0.0, 0.0, 0.0], "part": "casing",
                    "faces": set(e["faces"])})
    return out


# ---------------- 姿态（vehicle/wheel/CarTirePose.java 同式） ----------------

def hub_offset_px(kind, compression):
    off = (compression - static_comp(kind)) * PX
    return max(-SLOT_PX, min(SLOT_PX, off))


def pose(kind, compression, steer, spin, right=True):
    off = hub_offset_px(kind, compression)
    return {"carrier": off, "spring_u": (SLOT_PX - off) / SLOT_PX, "spring_l": (SLOT_PX + off) / SLOT_PX,
            "steer": -steer, "wheel": -spin if right else spin}


def bone_rot(name, p):
    """(rx, ry, rz, posY px)：GeckoLib 骨骼约定（模型空间右手）。"""
    if name == "carrier":
        return 0.0, 0.0, 0.0, p["carrier"]
    if name == "steer":
        return 0.0, p["steer"], 0.0, 0.0
    if name == "wheel":
        return p["wheel"], 0.0, 0.0, 0.0
    return 0.0, 0.0, 0.0, 0.0


def bone_scale_y(name, p):
    return p[name] if name in ("spring_u", "spring_l") else 1.0


# ---------------- 正向运动学（animcheck / 测试 / 网页同式） ----------------

def _rx(a):
    c, s = math.cos(a), math.sin(a)
    return ((1, 0, 0), (0, c, -s), (0, s, c))


def _ry(a):
    c, s = math.cos(a), math.sin(a)
    return ((c, 0, s), (0, 1, 0), (-s, 0, c))


def _rz(a):
    c, s = math.cos(a), math.sin(a)
    return ((c, -s, 0), (s, c, 0), (0, 0, 1))


def mm(a, b):
    return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))


def mv(a, v):
    return tuple(sum(a[i][k] * v[k] for k in range(3)) for i in range(3))


def bone_frames(mdl, p):
    """每根骨骼：模型空间 → 姿态后空间 的仿射 (R, t)，x' = R x + t（GeckoLib：父 × 平移 × 绕铰点 Z·Y·X × 缩放）。"""
    bones = {b["name"]: b for b in mdl.bones}
    out = {}

    def get(name):
        if name in out:
            return out[name]
        b = bones[name]
        rx, ry, rz, pos_y = bone_rot(name, p)
        R = mm(_rz(rz), mm(_ry(ry), _rx(rx)))
        sy = bone_scale_y(name, p)
        if sy != 1.0:
            R = mm(R, ((1, 0, 0), (0, sy, 0), (0, 0, 1)))
        piv = b["pivot"]
        rp = mv(R, piv)
        t = (piv[0] - rp[0], piv[1] - rp[1] + pos_y, piv[2] - rp[2])
        if b["parent"]:
            PR, Pt = get(b["parent"])
            out[name] = (mm(PR, R), tuple(mv(PR, t)[i] + Pt[i] for i in range(3)))
        else:
            out[name] = (R, t)
        return out[name]

    for b in mdl.bones:
        get(b["name"])
    return out


def world_point(mdl, bone, point, p):
    R, t = bone_frames(mdl, p)[bone]
    return tuple(mv(R, point)[i] + t[i] for i in range(3))


def obbs(cubes, frames):
    """[(序号, 中心, 三轴单位向量, 半长)]：cubes 里每块按所属骨骼的姿态变换。"""
    res = []
    for i, c in enumerate(cubes):
        R, t = frames[c["bone"]]
        CR = mm(_rz(math.radians(c["rot"][2])), mm(_ry(math.radians(c["rot"][1])), _rx(math.radians(c["rot"][0]))))
        ctr = [c["min"][j] + c["size"][j] / 2 for j in range(3)]
        cp = c["pivot"]
        local = mv(CR, [ctr[j] - cp[j] for j in range(3)])
        local = [local[j] + cp[j] for j in range(3)]
        centre = tuple(mv(R, local)[j] + t[j] for j in range(3))
        RR = mm(R, CR)
        cols = [tuple(RR[r][col] for r in range(3)) for col in range(3)]
        norms = [math.sqrt(sum(x * x for x in cvec)) for cvec in cols]
        axes = tuple(tuple(x / max(n, 1e-12) for x in cvec) for cvec, n in zip(cols, norms))
        half = tuple(c["size"][j] / 2 * norms[j] for j in range(3))
        res.append((i, centre, axes, half))
    return res


def all_cubes(mdl):
    """机壳 + 活动件（检查用，机壳在前）。"""
    return casing_boxes() + mdl.cubes


# 允许相交（真实机构里套在一起的）：摆臂球头插进立柱（满舵时立柱绕自身转，球头陷进去）、短轴顶在辋内侧面。
# 托架 / 弹簧 / 机壳之间只许贴合（穿入 ≤ TOL），不在这里。
ALLOWED = {frozenset(p) for p in (("arm", "upright"), ("stub", "rim"))}
