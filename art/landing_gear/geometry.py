"""起落架原创几何（前 / 主 / 尾），MC 模型空间、像素单位。

坐标：原点 = 方块底面中心，y 向上，车头 = −Z；16 px = 1 格。铰点 T = (0, 8, 0) = 方块中心 = 物理挂点。
所有部件左右对称（x ↔ −x），这样 GeckoLib/Bedrock 的 x 镜像不影响外形；内外材质不同的板拆成内外两层，
每个立方体东西两面材质相同（镜像后不会贴反）。

骨骼名是代码契约（client.LandingGearRenderer / vehicle.wheel.LandingGearPose），改模型不要改名：
  bay（静止舱体）、door_l / door_r（舱门，铰链在外侧 x=±4）、leg（支柱，绕 T 折叠）、collar（前轮转向套）、
  piston（活塞杆，随压缩上移）、steer（转向叉）、link_upper / link_lower（扭力臂）、actuator / actuator_rod（收放作动筒）、
  wheel / wheel_l / wheel_r（机轮，绕 X 滚转）。
物理尺寸来自 WheelKind（半径、行程），此处必须一致——tools/ai/test_landing_gear_assets.py 会核对。
"""
import math

PX = 16.0
T_Y = 8.0
# 与 vehicle/wheel/WheelKind.java、LandingGearPose.java 一致（测试核对）
KINDS = {
    "nose": {"radius": 0.35, "travel": 1.3, "sag": 0.30, "fold": 1.0, "link_side": -1.0, "link_len": 7.3, "retract": True},
    "main": {"radius": 0.45, "travel": 1.2, "sag": 0.30, "fold": -1.0, "link_side": 1.0, "link_len": 6.5, "retract": True},
    "tail": {"radius": 0.25, "travel": 0.8, "sag": 0.30, "fold": 0.0, "link_side": 1.0, "link_len": 5.0, "retract": False},
}
ACT_Y, ACT_Z, ACT_ATTACH = 14.5, 6.0, 6.0
DOOR_OPEN_DEG = 95.0
LINK_TOP_Y, LINK_ABOVE_HUB = 2.0, 1.5
CYL_BOTTOM = -1.0  # 外筒下端（扭力臂上铰点在外筒侧面 y = LINK_TOP_Y）
INSET = 0.25  # 舱体外壳内缩，避免和相邻机身方块的面 z-fighting

# 材质 → 贴图格（64×64，4×4 格，每格 16×16）
TILES = {
    "hull": 0, "well": 1, "door_out": 2, "door_in": 3,
    "strut": 4, "chrome": 5, "tread": 6, "tire_side": 7,
    "hub": 8, "dark": 9, "stripe": 10, "brake": 11,
    "link": 12, "pipe": 13, "lamp": 14, "rib": 15,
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
        self.cubes = []  # dict(bone, min, size, mats, rot=(rx,ry,rz) deg, pivot, uvmode)

    def bone(self, name, parent, pivot):
        self.bones.append({"name": name, "parent": parent, "pivot": list(map(float, pivot))})

    def box(self, bone, lo, hi, m, rot=None, pivot=None, uvmode="tile"):
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": list(pivot) if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "uvmode": uvmode})

    def sym(self, bone, lo, hi, m, **kw):
        """左右各一（x 镜像）。lo/hi 给 x>0 的那一个。"""
        self.box(bone, lo, hi, m, **kw)
        lo2, hi2 = [-hi[0], lo[1], lo[2]], [-lo[0], hi[1], hi[2]]
        kw2 = dict(kw)
        if "pivot" in kw2 and kw2["pivot"] is not None:
            p = kw2["pivot"]
            kw2["pivot"] = [-p[0], p[1], p[2]]
        self.box(bone, lo2, hi2, m, **kw2)


def hub_y(kind):
    return T_Y - KINDS[kind]["travel"] * PX


def r_px(kind):
    return KINDS[kind]["radius"] * PX


def add_wheel(mdl, bone, cx, cy, width, r, outer_sign):
    """八角轮：四条臂（0/45/90/135°）+ 外侧八角轮毂；中心 (cx, cy, 0)。"""
    e = 2 * r * math.tan(math.pi / 8)
    x0, x1 = cx - width / 2, cx + width / 2
    tire = mats("tread", x="tire_side")
    mdl.box(bone, [x0, cy - r, -e / 2], [x1, cy + r, e / 2], tire, uvmode="disc")
    mdl.box(bone, [x0, cy - e / 2, -r], [x1, cy + e / 2, r], tire, uvmode="disc")
    for a in (45.0, -45.0):
        mdl.box(bone, [x0, cy - r, -e / 2], [x1, cy + r, e / 2], tire, rot=(a, 0, 0), pivot=[cx, cy, 0], uvmode="disc")
    hr = r * 0.55
    he = 2 * hr * math.tan(math.pi / 8)
    sides = (1, -1) if cx == 0 else (outer_sign,)  # 居中的单轮两侧都有轮毂盖
    for sgn in sides:
        hx0 = x1 if sgn > 0 else x0 - 0.5
        hx1 = hx0 + 0.5
        for a in (0.0, 45.0):
            mdl.box(bone, [hx0, cy - hr, -he / 2], [hx1, cy + hr, he / 2], mats("hub"), rot=(a, 0, 0), pivot=[cx, cy, 0], uvmode="disc")
            mdl.box(bone, [hx0, cy - he / 2, -hr], [hx1, cy + he / 2, hr], mats("hub"), rot=(a, 0, 0), pivot=[cx, cy, 0], uvmode="disc")
    # 刹车盘（主轮内侧，铜色）
    bx0 = x0 - 0.5 if outer_sign > 0 else x1
    if mdl.kind == "main":
        mdl.box(bone, [bx0, cy - hr * 0.9, -hr * 0.9], [bx0 + 0.5, cy + hr * 0.9, hr * 0.9], mats("brake"))


def add_bay(mdl, kind):
    """舱体：外壳（内外两层）+ 底板开口 + 横梁 + 作动筒支座。收起一侧不封墙（轮子折进相邻一格）。"""
    m = mdl
    o, i = 8 - INSET, 8 - INSET - 0.25  # 外层外表面 / 外层内表面
    w = 0.5  # 内层厚
    fold = KINDS[kind]["fold"]
    m.bone("root", None, [0, 0, 0])
    m.bone("bay", "root", [0, 0, 0])
    hull, well = mats("hull"), mats("well")
    # 顶板
    m.box("bay", [-o, 16 - INSET - 0.25, -o], [o, 16 - INSET, o], hull)
    m.box("bay", [-i, 16 - INSET - 0.25 - w, -i], [i, 16 - INSET - 0.25, i], well)
    # 侧墙（东西）
    m.sym("bay", [i, INSET, -o], [o, 16 - INSET, o], hull)
    m.sym("bay", [i - w, INSET + 1.0, -i], [i, 16 - INSET - 0.25, i], well)
    # 前后墙：收起方向不封
    for zs in (-1.0, 1.0):
        if fold != 0 and zs == -fold:
            continue
        zlo, zhi = (-o, -i) if zs < 0 else (i, o)
        m.box("bay", [-i, INSET, zlo], [i, 16 - INSET, zhi], hull)
        zlo2, zhi2 = (-i, -i + w) if zs < 0 else (i - w, i)
        m.box("bay", [-i + w, INSET + 1.0, zlo2], [i - w, 16 - INSET - 0.25, zhi2], well)
    # 底板（外层），中间开口
    if kind == "tail":
        ox, z0, z1 = 2.5, -2.5, 2.5
    else:
        ox = 4.0
        z0, z1 = (-o, 2.5) if fold > 0 else (-2.5, o)
    bot = mats("hull", up="well")
    m.sym("bay", [ox, INSET, -o], [i, INSET + 0.75, o], bot)
    if z0 > -o:
        m.box("bay", [-ox, INSET, -o], [ox, INSET + 0.75, z0], bot)
    if z1 < o:
        m.box("bay", [-ox, INSET, z1], [ox, INSET + 0.75, o], bot)
    # 开口四周警示条（贴在底板下面一点）
    m.sym("bay", [ox, INSET - 0.2, z0 if z0 > -o else -i], [ox + 0.75, INSET, z1 if z1 < o else i], mats("stripe"))
    # 横梁 + 铰座
    m.box("bay", [-i + w, T_Y + 1.0, -1.0], [i - w, T_Y + 2.5, 1.0], mats("dark"))
    m.sym("bay", [2.2, T_Y - 1.5, -1.5], [3.4, T_Y + 1.0, 1.5], mats("dark"))
    # 液压管（沿舱顶）
    m.sym("bay", [5.0, 16 - INSET - 0.75 - 0.6, -6.0], [5.6, 16 - INSET - 0.75, 6.0], mats("pipe"))
    if fold != 0:
        az = -fold * ACT_Z
        m.box("bay", [-1.0, ACT_Y - 0.25, az - 1.0], [1.0, 16 - INSET - 0.75, az + 1.0], mats("dark"))
    # 舱内灯（着陆灯/滑行灯装饰）
    if kind != "tail":
        m.box("bay", [-0.75, 16 - INSET - 0.75 - 0.5, fold * 3.0 - 0.75], [0.75, 16 - INSET - 0.75, fold * 3.0 + 0.75], mats("lamp"))


def add_doors(mdl, kind):
    if not KINDS[kind]["retract"]:
        return
    o = 8 - INSET
    fold = KINDS[kind]["fold"]
    z0, z1 = (-o + 0.25, 2.5) if fold > 0 else (-2.5, o - 0.25)
    for name, sx in (("door_l", -1.0), ("door_r", 1.0)):
        hx = sx * 4.0
        mdl.bone(name, "bay", [hx, INSET + 0.375, (z0 + z1) / 2])
        lo, hi = (min(0.0, hx), INSET), (max(0.0, hx), INSET + 0.75)
        mdl.box(name, [lo[0], INSET, z0], [hi[0], INSET + 0.5, z1], mats("door_out", up="door_in"))
        # 加强筋（门内侧）
        mdl.box(name, [lo[0] + 0.5, INSET + 0.5, z0 + 1.0], [hi[0] - 0.5, INSET + 0.9, z0 + 1.5], mats("rib"))
        mdl.box(name, [lo[0] + 0.5, INSET + 0.5, z1 - 1.5], [hi[0] - 0.5, INSET + 0.9, z1 - 1.0], mats("rib"))


def build(kind):
    k = KINDS[kind]
    mdl = Model(kind)
    add_bay(mdl, kind)
    add_doors(mdl, kind)
    hy = hub_y(kind)
    r = r_px(kind)
    fold = k["fold"]
    mdl.bone("leg", "bay", [0, T_Y, 0])
    strut = mats("strut")
    if kind == "tail":
        mdl.box("leg", [-1.25, 2.0, -1.25], [1.25, T_Y + 1.0, 1.25], strut)
        mdl.box("leg", [-1.75, 1.2, -1.75], [1.75, 2.2, 1.75], mats("dark"))
    else:
        mdl.box("leg", [-3.0, T_Y - 1.0, -1.0], [3.0, T_Y + 1.0, 1.0], strut)  # 耳轴
        mdl.box("leg", [-1.75, CYL_BOTTOM, -1.75], [1.75, T_Y, 1.75], strut)  # 外筒
        mdl.box("leg", [-2.25, CYL_BOTTOM - 0.5, -2.25], [2.25, CYL_BOTTOM + 0.5, 2.25], mats("dark"))  # 筒底环
        lug = sorted((-fold * 1.75, -fold * 2.75))  # 作动筒接耳：朝作动筒一侧伸出
        mdl.box("leg", [-0.75, T_Y - ACT_ATTACH - 0.75, lug[0]], [0.75, T_Y - ACT_ATTACH + 0.75, lug[1]], mats("dark"))
        if kind == "main":
            # 侧撑杆（左右两片，随支柱折叠）
            mdl.sym("leg", [1.75, 1.0, -0.5], [2.25, T_Y - 1.0, 0.5], mats("link"))
            mdl.box("leg", [-1.0, 3.0, -1.75 - 0.4], [1.0, 3.6, -1.75], mats("pipe"))  # 刹车油管卡箍
    # 活塞杆（随压缩上移）
    mdl.bone("piston", "leg", [0, hy, 0])
    rod_top = 1.0 if kind != "tail" else 3.0
    mdl.box("piston", [-1.1, hy + 0.5, -1.1], [1.1, rod_top, 1.1], mats("chrome"))
    side = k["link_side"]
    L = k["link_len"]
    if kind == "main":
        mdl.box("piston", [-1.6, hy - 1.0, -1.6], [1.6, hy + 1.5, 1.6], strut)  # 轮轴座
        mdl.box("piston", [-5.6, hy - 0.6, -0.6], [5.6, hy + 0.6, 0.6], mats("dark"))  # 轮轴
        wheel_parent = "piston"
    elif kind == "nose":
        mdl.bone("collar", "leg", [0, LINK_TOP_Y, 0])
        mdl.box("collar", [-2.0, LINK_TOP_Y - 1.4, -2.0], [2.0, LINK_TOP_Y - 0.6, 2.0], mats("stripe"))
        mdl.bone("steer", "piston", [0, hy, 0])
        mdl.box("steer", [-1.5, hy - 0.8, -1.5], [1.5, hy + 1.5, 1.5], strut)
        mdl.box("steer", [-4.0, hy - 0.5, -0.5], [4.0, hy + 0.5, 0.5], mats("dark"))
        mdl.box("steer", [-0.6, hy + 0.8, -3.0], [0.6, hy + 1.4, -1.5], mats("dark"))  # 拖杆接头
        wheel_parent = "steer"
    else:
        mdl.bone("steer", "piston", [0, hy, 0])
        mdl.sym("steer", [1.3, hy - 0.4, -0.6], [1.8, hy + r + 1.2, 0.6], strut)  # 叉腿
        mdl.box("steer", [-1.8, hy + r + 0.6, -0.9], [1.8, hy + r + 1.4, 0.9], strut)  # 叉冠
        mdl.box("steer", [-1.9, hy - 0.4, -0.4], [1.9, hy + 0.4, 0.4], mats("dark"))
        wheel_parent = "steer"
    # 扭力臂（尾轮没有）
    if kind != "tail":
        up_parent = "collar" if kind == "nose" else "leg"
        lz = side * 2.0
        mdl.bone("link_upper", up_parent, [0, LINK_TOP_Y, lz])
        mdl.box("link_upper", [-0.6, LINK_TOP_Y - L, lz - 0.45], [0.6, LINK_TOP_Y, lz + 0.45], mats("link"))
        low_parent = "steer" if kind == "nose" else "piston"
        ly = hy + LINK_ABOVE_HUB
        mdl.bone("link_lower", low_parent, [0, ly, lz])
        mdl.box("link_lower", [-0.5, ly, lz - 0.4], [0.5, ly + L, lz + 0.4], mats("link"))
    # 作动筒（舱顶 → 支柱）
    if fold != 0:
        az = -fold * ACT_Z
        l0 = actuator_base_length(kind)
        mdl.bone("actuator", "bay", [0, ACT_Y, az])
        mdl.box("actuator", [-0.9, ACT_Y - l0, az - 0.9], [0.9, ACT_Y, az + 0.9], mats("dark"))
        mdl.bone("actuator_rod", "actuator", [0, ACT_Y, az])
        mdl.box("actuator_rod", [-0.45, ACT_Y - l0 - 0.6, az - 0.45], [0.45, ACT_Y - 1.0, az + 0.45], mats("chrome"))
    # 机轮
    if kind == "main":
        for name, cx in (("wheel_l", -3.6), ("wheel_r", 3.6)):
            mdl.bone(name, wheel_parent, [cx, hy, 0])
            add_wheel(mdl, name, cx, hy, 2.8, r, 1 if cx > 0 else -1)
    elif kind == "nose":
        for name, cx in (("wheel_l", -2.5), ("wheel_r", 2.5)):
            mdl.bone(name, wheel_parent, [cx, hy, 0])
            add_wheel(mdl, name, cx, hy, 2.2, r, 1 if cx > 0 else -1)
    else:
        mdl.bone("wheel", wheel_parent, [0, hy, 0])
        add_wheel(mdl, "wheel", 0.0, hy, 2.0, r, 1)
    return mdl


# ---------------- 程序化姿态（与 LandingGearPose.java 同式） ----------------

def ease(t):
    t = min(1.0, max(0.0, t))
    return t * t * (3 - 2 * t)


def actuator_base_length(kind):
    fold = KINDS[kind]["fold"]
    if fold == 0:
        return 0.0
    leg = fold * math.pi / 2
    ay, az = T_Y - ACT_ATTACH * math.cos(leg), -ACT_ATTACH * math.sin(leg)
    return math.hypot(ay - ACT_Y, az + fold * ACT_Z)


def pose(kind, gear, door, compression, steer, spin):
    k = KINDS[kind]
    fold = k["fold"]
    leg = fold * (math.pi / 2) * (1 - ease(gear))
    comp = min(max(compression, 0.0), k["travel"]) * PX
    steer_rot = -steer if kind in ("nose", "tail") else 0.0
    hy = hub_y(kind)
    d0 = LINK_TOP_Y - (hy + LINK_ABOVE_HUB)
    L = k["link_len"]
    d = max(0.5, d0 - comp)
    beta = math.acos(max(-1.0, min(1.0, d / (2 * L))))
    side = k["link_side"]
    act, rod = 0.0, 0.0
    if fold != 0:
        ay, az = T_Y - ACT_ATTACH * math.cos(leg), -ACT_ATTACH * math.sin(leg)
        vy, vz = ay - ACT_Y, az + fold * ACT_Z
        act = math.atan2(-vz, -vy)
        rod = -(math.hypot(vy, vz) - actuator_base_length(kind))
    return {"leg": leg, "piston": comp, "steer": steer_rot, "wheel": -spin, "door": math.radians(DOOR_OPEN_DEG) * ease(door),
            "link_upper": -side * beta, "link_lower": side * beta, "actuator": act, "actuator_rod": rod}


# ---------------- 正向运动学（测试：静载时轮底落在物理接地点） ----------------

def _rx(a, v):
    c, s = math.cos(a), math.sin(a)
    return [v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c]


def _ry(a, v):
    c, s = math.cos(a), math.sin(a)
    return [v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c]


def _rz(a, v):
    c, s = math.cos(a), math.sin(a)
    return [v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]]


def bone_rot(name, p):
    """骨骼本地旋转 (rx, ry, rz) 与位移 posY（与渲染器同一映射）。舱门方向按铰点符号。"""
    rx = ry = rz = 0.0
    pos_y = 0.0
    if name == "leg":
        rx = p["leg"]
    elif name == "piston":
        pos_y = p["piston"]
    elif name in ("steer", "collar"):
        ry = p["steer"]
    elif name in ("wheel", "wheel_l", "wheel_r"):
        rx = p["wheel"]
    elif name in ("link_upper", "link_lower", "actuator"):
        rx = p[name]
    elif name == "actuator_rod":
        pos_y = p["actuator_rod"]
    return rx, ry, rz, pos_y


def world_point(mdl, bone_name, point, p):
    """模型空间点（在 bone_name 的静止位置给出）经姿态变换后的位置。GeckoLib：T(pos)·T(pivot)·Rz·Ry·Rx·T(−pivot)。"""
    bones = {b["name"]: b for b in mdl.bones}
    chain = []
    b = bones[bone_name]
    while b is not None:
        chain.append(b)
        b = bones.get(b["parent"]) if b["parent"] else None
    v = list(point)
    for b in chain:  # 从子到父逐级施加
        rx, ry, rz, pos_y = bone_rot(b["name"], p)
        if b["name"] in ("door_l", "door_r"):
            rz = math.copysign(p["door"], b["pivot"][0])
        piv = b["pivot"]
        w = [v[i] - piv[i] for i in range(3)]
        w = _rx(rx, w)
        w = _ry(ry, w)
        w = _rz(rz, w)
        v = [w[0] + piv[0], w[1] + piv[1] + pos_y, w[2] + piv[2]]
    return v
