"""CT-1 汽车轮胎原创几何（小 r 0.7 / 中 r 1.0 / 大 r 1.5），MC 模型空间、像素单位。

坐标：原点 = 方块底面中心，y 向上，车头 = −Z，外侧 = +X（按右侧轮胎做；左侧由渲染器绕 Y 转 180°）；16 px = 1 格。
- 静态机壳（方块模型，区块渲染）：Create 齿轮箱同款外形——上下 2 px 安山机壳板 + 内缩 0.95 px 的芯；内侧面（−X）是
  `create:block/gearbox` 轴孔，Create 原版半截轴从中心伸到这面；外侧面（+X）中间凸台上一条竖滑槽，前后两角开轮拱缺口。
- 活动件（GeckoLib，骨骼名是代码契约，见 client.CarTireRenderer / vehicle.wheel.CarTirePose）：
  carrier（托架 + 轮轴，随减震上下）→ steer（主销在轮心）→ wheel（胎体 + 轮毂，按地速滚转）；
  spring_u / spring_l（托架上 / 下方的弹簧，按长度缩放，铰点在滑槽顶 / 底）。
- 胎体同起落架机轮的画法（用户 10-28：8 边形或 16 边形就行，细节别多）：小胎 8 边形（4 块）、中 / 大 16 边形（8 块），
  都是过轮心的长方块绕 X 转 0 / ±22.5 / ±45°；胎侧、轮辋、轮毂画在侧面贴图上（`disc` 贴法：整张圆图按轮径铺满侧面），
  胎面一种花纹；外侧再凸一块方形轮毂。轮轴从托架伸进轮心（只许碰胎）。
- 物理尺寸来自 WheelKind（半径、行程、下沉比例、转角）与 CarTireMount（轮心外移 = 8 + gap + 胎宽/2 px），测试核对。
"""
import math

PX = 16.0
HUB_Y = 8.0
# ZF-1：同一平面上朝向相同、互相重叠又露在外面的面会闪；需要错开的地方至少错开（胎体各块过轮心全重叠，侧面逐块错 ZF_DISC）
ZF_STEP = 0.06
ZF_DISC = 0.04
# 外侧滑槽（CarTirePose 同值）：y 2..14（上下 2 px 机壳板），托架高 4 px，静载居中，上下各能动 SLOT_PX
SLOT_BOTTOM, SLOT_TOP, CARRIER_H = 2.0, 14.0, 4.0
SLOT_PX = (SLOT_TOP - SLOT_BOTTOM - CARRIER_H) / 2.0
SLOT_Z = 2.8        # 滑槽半宽（z）
SLOT_BACK = 4.0     # 滑槽底面 x
CORE = 8.0 - 0.95   # 芯外表面（同 Create 齿轮箱内缩 0.95 px）
# 轮拱缺口：外侧前后两角（|z| ≥ NOTCH_Z）机壳板只到 x NOTCH_X、芯再内缩 0.95 px——满舵时胎侧扫进来的地方；
# 中间留一条 ±NOTCH_Z 的凸台装滑槽
NOTCH_Z, NOTCH_X = 3.5, 5.0
# 托架 / 轮轴
CARRIER_X = (4.1, 8.3)
CARRIER_Z = 2.4
AXLE_R = 1.0
# TU-1 汽车胎下移（数值框"高度" 0..50 px = 物理 extension）：整套悬挂（托架 + 上下弹簧）连同轮子整体往下平移 D px，
# 机壳（方块模型）不动、中间不画连接件（用户 10-31：不要竖臂，悬挂和轮子的模型在下面即可——方块埋在车体里）。
# D 1..15 px 时托架 / 弹簧会穿进机壳底板（藏在车体里），animcheck 只查 0 和 DROP_CHECK（≥ 16 px，整套已在方块下面）。
DROP_CHECK = (16.0, 50.0)
# 弹簧：3 片 + 中心杆
SPRING_X = (4.4, 7.6)
SPRING_Z = 2.0
SPRING_COILS, COIL_H = 3, 0.8
ROD_X, ROD_Z = (5.7, 6.3), 0.3
# 外侧方形轮毂：凸出胎侧面 HUB_T px，半边长 = HUB_K × 半径
HUB_T, HUB_K = 1.0, 0.2
# WD-1 爆胎画面（钢圈和胶皮分开，钢圈不变形，同 BeamNG / rFactor 的做法）：
#   FLAT_RADIUS = 瘪胎接地半径 / 原半径（= WheelTuning.FLAT_RADIUS，物理按它接地）；RIM_FRAC = 侧面圆图里钢圈外缘 / 原半径（texture.side_colour）
#   钢圈 flat_rim 跟轮子一起转、不变形；胶皮 flat_tire 不转：侧面 = 正常轮胎同方向的多边形，下半圈各边改距离（平底 + 圆角 + 外鼓），下面几条边加侧鼓包
FLAT_RADIUS, RIM_FRAC = 0.75, 0.62
RIM_PROUD, ZF_GROUND = 0.3, 0.05  # 钢圈外侧面比胎侧凸出 px（内侧缩进同样多：满舵不碰机壳）；有鼓包的边胎面让给鼓包的量
FLAT_ROUND = 0.3       # 接地面两头倒圆半径 × r
FLAT_SWELL = 0.05      # 侧面外鼓：30°–90° 方向的边往外挪 × r（60° 最大）
FLAT_BULGE, FLAT_BULGE_DEG = 0.15, 60.0  # 侧鼓包：正下方那条边外侧多宽 × 胎宽，离正下方 FLAT_BULGE_DEG 度降到 0
FLAT_BULGE_IN = 0.1                      # 朝机壳那侧只鼓外侧的这么多（中号满舵 + 压到底时多了会碰机壳）
FLAT_INNER, FLAT_RIM_GAP = 0.8, 0.1      # 胶皮块往里伸到 × 钢圈半径（钢圈盖住）；鼓包离钢圈外接圆 px
FLAT_BONES = ("flat_rim", "flat_tire")              # 平时不画、爆胎时画（CarTireRenderer），爆胎时不画 wheel

# 与 vehicle/wheel/WheelKind.java（TIRE_*）、CarTireMount 一致（tools/ai/test_car_tire_assets.py 核对）
#   width：胎宽 px；gap：机壳外侧面到胎内侧面 px（满舵时胎侧在 |z| < NOTCH_Z 里不越过机壳外侧面）；sides：边数；
#   side：侧面圆图的贴图区域名；item_scale：物品图标缩放
KINDS = {
    "small": {"id": "tire_s", "block": "car_tire_small", "radius": 0.70, "travel": 0.50, "sag": 0.35, "steer_deg": 35.0,
              "width": 8.0, "gap": 4.0, "sides": 8, "side": "side_s", "item_scale": 0.8},
    "medium": {"id": "tire_m", "block": "car_tire_medium", "radius": 1.00, "travel": 0.60, "sag": 0.35, "steer_deg": 35.0,
               "width": 12.0, "gap": 4.0, "sides": 16, "side": "side_m", "item_scale": 0.66},
    "large": {"id": "tire_l", "block": "car_tire_large", "radius": 1.50, "travel": 0.70, "sag": 0.35, "steer_deg": 30.0,
              "width": 16.0, "gap": 4.0, "sides": 16, "side": "side_l", "item_scale": 0.5},
}

# 贴图 128×128：材质 → (u, v, w, h) 贴图像素区域。侧面圆图按轮径画（大 48 / 中 32 / 小 22 px，1 模型像素 ≈ 1 贴图像素），
# 其余材质从区域中间截取与面同样大的一块
TEX = 128
TILES = {
    "side_l": (0, 0, 48, 48), "side_m": (48, 0, 32, 32), "side_s": (80, 0, 22, 22), "tread": (104, 0, 16, 16),
    "hub": (0, 48, 16, 16), "carrier": (16, 48, 16, 16), "axle": (32, 48, 16, 16),
    "spring": (48, 48, 16, 16), "rod": (64, 48, 16, 16), "slot": (80, 48, 6, 12),
    "sidewall": (96, 48, 16, 16), "rimband": (112, 48, 16, 16),   # WD-1 瘪胎胎侧（暗橡胶 + 褶）/ 钢圈外缘（亮钢）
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

    def box(self, bone, lo, hi, m, rot=None, pivot=None, part=None, uvmode="tile", diam=None):
        """uvmode "disc"：东 / 西面按整张圆图铺（圆图直径 = diam px），其余同 tile（从材质区域中间截取）。"""
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": [float(v) for v in pivot] if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "part": part or bone, "uvmode": uvmode, "diam": diam})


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


# ---------------- 几何 ----------------

def polygon(mdl, bone, cx, r, x0, x1, sides, side_mat, part, diam=None, ends="tread"):
    """正多边形轮（内切圆 = r，平边朝下时轮底正在轮心下 r）：sides / 2 块过轮心的长方块（长 2r、宽 = 边长），
    第 k 块转 φ = 180°k / (sides/2) = 90°q + ψ（ψ ∈ 0 / ±22.5 / ±45，合法转角）。q = 1、3 的块直接横放（不转）。
    侧面（东 / 西）和沿长边的两面用 disc 贴法（按轮径铺圆图：错开后露出的细边也是圆图的颜色，不出黑缝）；两端是胎面。
    ZF-1：各块侧面共面且都过轮心重叠 → 第 k 块两侧各缩 k × ZF_DISC。"""
    n = sides // 2
    e = 2 * r * math.tan(math.pi / sides)
    for k in range(n):
        phi = 180.0 * k / n
        q = int(round(phi / 90.0)) % 2
        psi = phi - 90.0 * round(phi / 90.0)
        d = k * ZF_DISC
        if q == 0:
            lo, hi = [x0 + d, HUB_Y - r, -e / 2], [x1 - d, HUB_Y + r, e / 2]
            m = mats(side_mat, ends=ends)
        else:
            lo, hi = [x0 + d, HUB_Y - e / 2, -r], [x1 - d, HUB_Y + e / 2, r]
            m = mats(side_mat, z=ends)
        mdl.box(bone, lo, hi, m, rot=(psi, 0, 0) if psi else None,
                pivot=[cx, HUB_Y, 0.0] if psi else None, part=part, uvmode="disc", diam=diam or 2 * r)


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

    # 托架（在滑槽里上下滑）+ 轮轴（从托架伸进轮心；转向时轮子绕轮心转，轴只许碰胎）
    m.box("carrier", [CARRIER_X[0], HUB_Y - CARRIER_H / 2, -CARRIER_Z], [CARRIER_X[1], HUB_Y + CARRIER_H / 2, CARRIER_Z],
          mats("carrier"), part="carrier")
    m.box("carrier", [CARRIER_X[1] - 0.4, HUB_Y - AXLE_R, -AXLE_R], [cx, HUB_Y + AXLE_R, AXLE_R], mats("axle"), part="axle")
    # 胎体：多边形（侧面圆图画胎侧 / 轮辋 / 轮毂）+ 外侧凸出的方形轮毂
    x0, x1 = cx - w / 2, cx + w / 2
    polygon(m, "wheel", cx, r, x0, x1, k["sides"], k["side"], "tire")
    h = HUB_K * r
    m.box("wheel", [x1 - 0.5, HUB_Y - h, -h], [x1 + HUB_T, HUB_Y + h, h], mats("hub"), part="hub")
    flat_parts(m, kind)

    # 弹簧：托架上方（滑槽顶 → 托架顶）、下方（滑槽底 → 托架底），各 3 片 + 中心杆；骨骼按长度缩放
    span = SLOT_PX  # 静载时每段弹簧长 = 滑槽余量
    for name, lo_y in (("spring_u", HUB_Y + CARRIER_H / 2), ("spring_l", SLOT_BOTTOM)):
        for i in range(SPRING_COILS):
            y0 = lo_y + i * (span - COIL_H) / (SPRING_COILS - 1)
            m.box(name, [SPRING_X[0], y0, -SPRING_Z], [SPRING_X[1], y0 + COIL_H, SPRING_Z], mats("spring"), part=name)
        m.box(name, [ROD_X[0], lo_y + 0.05, -ROD_Z], [ROD_X[1], lo_y + span - 0.05, ROD_Z], mats("rod"), part=name)
    return m


def flat_rho(theta_deg, r):
    """瘪胎侧面轮廓：法线离正下方 theta_deg 度那条边离轮心多远 px（= 目标外形在该方向的支撑距离）。
    目标外形 = 半径 r 的圆被接地线（轮心下 FLAT_RADIUS·r）切平、切口两角倒圆（半径 FLAT_ROUND·r），再在 30°–90° 往外鼓 FLAT_SWELL·r（正弦包络，60° 最大）：
    胶皮被压扁后往两边挤，接地面两头的胎壁比原来的圆还外凸（实拍爆胎的样子）。"""
    t = abs(theta_deg) % 360.0
    t = 360.0 - t if t > 180.0 else t
    rc = FLAT_ROUND * r                       # 圆角 = (缩小 rc 的切平圆) ⊕ 半径 rc 的圆：支撑距离直接加 rc
    big, cut = r - rc, FLAT_RADIUS * r - rc
    a = math.degrees(math.acos(cut / big))
    d = math.radians(t)
    h = rc + (big if t >= a else big * math.sin(math.radians(a)) * math.sin(d) + cut * math.cos(d))
    if 30.0 < t < 90.0:
        h += FLAT_SWELL * r * math.sin(math.pi * (t - 30.0) / 60.0)
    return h


def flat_outline(kind):
    """瘪胎侧面多边形：与正常轮胎同 sides 个边方向（法线 θ_j = 360°·j / sides，0 = 朝下），各边离轮心 flat_rho(θ_j)。
    返回 [(θ_j, ρ_j, (y_a, z_a), (y_b, z_b))]：两端点（轮心系，y 上 z 前）= 与前 / 后一条边的交点。"""
    r, sides = r_px(kind), KINDS[kind]["sides"]
    th = [360.0 * j / sides for j in range(sides)]
    rho = [flat_rho(t, r) for t in th]

    def nrm(t):  # 朝外法线（y, z）
        d = math.radians(t)
        return -math.cos(d), math.sin(d)

    def cross(i, j):
        (ay, az), (by, bz) = nrm(th[i]), nrm(th[j])
        det = ay * bz - az * by
        return (rho[i] * bz - az * rho[j]) / det, (ay * rho[j] - rho[i] * by) / det

    vs = [cross(j, (j + 1) % sides) for j in range(sides)]
    return [(th[j], rho[j], vs[j - 1], vs[j]) for j in range(sides)]


def _flat_frame(theta):
    """边法线 θ（离正下方）→ (轴 "y" / "z", 正负号, 绕 X 转角 ψ ∈ 0 / ±22.5 / ±45)：局部 ±轴 经 _rx(ψ) 转到法线方向。
    _rx(ψ) 把 −y 转到 θ = −ψ，+z 到 90 − ψ，+y 到 180 − ψ，−z 到 270 − ψ。"""
    for base, axis, sign in ((0.0, "y", -1), (90.0, "z", 1), (180.0, "y", 1), (270.0, "z", -1), (360.0, "y", -1)):
        psi = base - theta
        if -45.0 - 1e-9 <= psi <= 45.0 + 1e-9:
            return axis, sign, round(psi, 6)
    raise ValueError(theta)


def flat_parts(m, kind):
    """WD-1 爆胎画面（钢圈、胶皮分开，钢圈不变形——同 BeamNG / rFactor / GTA 的做法；外形照实拍爆胎）：
    - flat_rim：跟轮子一起转的钢圈，半径 RIM_FRAC·r，侧面取圆图中间那一圈（只有钢圈和轮毂），外侧比胎侧凸出 RIM_PROUD px 盖住胶皮内圈（内侧缩进，满舵不碰机壳）；
    - flat_tire：不转的胶皮，侧面是 flat_outline 多边形（上半圈 = 正常轮胎，下半圈平底 + 圆角 + 外鼓）。
      每条边一块：外面 = 那条边（胎面），往轮心伸到钢圈里（FLAT_INNER·钢圈半径）；相邻块在顶点处重叠（内角 > 90°，不缺口）。
      下面几条边再加一层侧鼓包（外侧鼓，朝机壳那侧只鼓一点）：只从钢圈外接圆外到边，不盖钢圈。
    平时两根骨骼都不画（渲染器按状态切），爆胎时不画 wheel。"""
    k = KINDS[kind]
    cx, r, w, sides = x_c(kind), r_px(kind), k["width"], k["sides"]
    m.bone("flat_rim", "steer", [cx, HUB_Y, 0])
    m.bone("flat_tire", "steer", [cx, HUB_Y, 0])
    x0, x1 = cx - w / 2, cx + w / 2
    rr = RIM_FRAC * r
    polygon(m, "flat_rim", cx, rr, x0 + RIM_PROUD, x1 + RIM_PROUD, sides, k["side"], "flat_rim", diam=2 * r, ends="rimband")
    hb = HUB_K * r
    m.box("flat_rim", [x1 + RIM_PROUD - 0.5, HUB_Y - hb, -hb], [x1 + RIM_PROUD + HUB_T, HUB_Y + hb, hb], mats("hub"), part="flat_rim")
    rim_out = rr / math.cos(math.pi / sides) + FLAT_RIM_GAP  # 钢圈外接圆 + 余量：鼓包不盖钢圈
    for j, (th, rho, va, vb) in enumerate(flat_outline(kind)):
        axis, sign, psi = _flat_frame(th)
        inv = _rx(math.radians(-psi))
        la, lb = mv(inv, (0.0, va[0], va[1])), mv(inv, (0.0, vb[0], vb[1]))
        ti = 2 if axis == "y" else 1  # 切向分量（局部 z 或 y）
        t0, t1 = sorted((la[ti], lb[ti]))
        bulge = FLAT_BULGE * flat_bulge(th)
        d = (j % 4) * ZF_DISC  # ZF-1：相邻 / 隔一块在顶点、内端重叠，侧面共面 → 四档错开
        out = rho - (ZF_GROUND if bulge > 0.0 else 0.0)  # 有鼓包的边，胎面让给鼓包（不共面）
        inner = FLAT_INNER * rr

        def slab(r0, r1, xa, xb, ta, tb):
            mt = mats("sidewall")  # 只有朝外那面是胎面；朝轮心那面（鼓包顶上露出来）是胶皮
            if axis == "y":
                lo, hi = [xa, HUB_Y + (r0 if sign > 0 else -r1), ta], [xb, HUB_Y + (r1 if sign > 0 else -r0), tb]
                mt["up" if sign > 0 else "down"] = "tread"
            else:
                lo, hi = [xa, HUB_Y + ta, (r0 if sign > 0 else -r1)], [xb, HUB_Y + tb, (r1 if sign > 0 else -r0)]
                mt["south" if sign > 0 else "north"] = "tread"
            m.box("flat_tire", lo, hi, mt, rot=(psi, 0, 0) if psi else None, pivot=[cx, HUB_Y, 0.0] if psi else None, part="flat_tire")

        slab(inner, out, x0 + d, x1 - d, t0, t1)
        if bulge > 0.0:
            slab(rim_out, rho, x0 - bulge * w * FLAT_BULGE_IN, x1 + bulge * w, t0 + ZF_GROUND, t1 - ZF_GROUND)


def flat_bulge(theta_deg):
    """侧鼓包比例（× FLAT_BULGE）：正下方 1，到 FLAT_BULGE_DEG 线性降到 0。"""
    t = abs(theta_deg) % 360.0
    t = 360.0 - t if t > 180.0 else t
    return max(0.0, 1.0 - t / FLAT_BULGE_DEG)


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


def pose(kind, compression, steer, spin, right=True, drop=0.0):
    """drop：TU-1 下移 px（≥ 0）：托架 + 上下弹簧（连轮子）整体往下平移（CarTirePose.dropPx）。"""
    off = hub_offset_px(kind, compression)
    return {"carrier": off, "spring_u": (SLOT_PX - off) / SLOT_PX, "spring_l": (SLOT_PX + off) / SLOT_PX,
            "steer": -steer, "wheel": -spin if right else spin, "drop": max(0.0, drop)}


def bone_rot(name, p):
    """(rx, ry, rz, posY px)：GeckoLib 骨骼约定（模型空间右手）。"""
    if name == "carrier":
        return 0.0, 0.0, 0.0, p["carrier"] - p.get("drop", 0.0)
    if name in ("spring_u", "spring_l"):
        return 0.0, 0.0, 0.0, -p.get("drop", 0.0)
    if name == "steer":
        return 0.0, p["steer"], 0.0, 0.0
    if name in ("wheel", "flat_rim"):  # WD-1 爆胎钢圈跟轮子同转；胶皮 flat_tire 不转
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


# 允许相交（真实机构里套在一起的）：轮轴插进轮心（同起落架"轮子只许碰轴"）。托架 / 弹簧 / 机壳之间只许贴合（穿入 ≤ TOL）。
ALLOWED = {frozenset(("axle", "tire")), frozenset(("axle", "flat_rim")), frozenset(("axle", "flat_tire")),
           frozenset(("flat_rim", "flat_tire"))}   # WD-1 瘪胎胶皮的内缘塞在钢圈边下（胎圈套在钢圈上）
