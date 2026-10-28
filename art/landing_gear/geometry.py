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
#   ox：舱底开口半宽（舱门铰链所在 x）；shrink：收起时支柱缩短量 px（收进相邻一格不出第二格）
KINDS = {
    "nose": {"radius": 0.35, "travel": 1.3, "sag": 0.30, "fold": 1.0, "link_side": -1.0, "link_len": 7.5, "retract": True,
             "ox": 6.75, "shrink": 6.0, "cyl_bottom": 0.6, "door_dir": -1.0, "door_deg": 90.0,
             "wheel_x": 4.0, "cyl_r": 1.9, "rod_r": 1.35, "link_z": 2.9},
    "main": {"radius": 0.45, "travel": 1.2, "sag": 0.30, "fold": -1.0, "link_side": 1.0, "link_len": 7.0, "retract": True,
             "ox": 6.6, "shrink": 6.0, "cyl_bottom": 0.8, "door_dir": 1.0, "door_deg": 95.0,
             "wheel_x": 4.3, "cyl_r": 2.2, "rod_r": 1.5, "link_z": 3.0},
    "tail": {"radius": 0.25, "travel": 1.1, "sag": 0.30, "fold": 0.0, "link_side": 1.0, "link_len": 5.0, "retract": False,
             "ox": 3.4, "shrink": 0.0, "cyl_bottom": 5.5, "door_dir": 1.0, "door_deg": 0.0},
    # 半砖平收主轮：方块只占下半格（铰点 y 4），支柱向后折 90° 同时绕自身轴转 90°，双轮平躺上下叠进半砖厚度
    "flat": {"radius": 0.3, "travel": 0.8, "sag": 0.30, "fold": -1.0, "link_side": 1.0, "link_len": 5.0, "retract": True,
             "ox": 6.0, "shrink": 0.0, "cyl_bottom": -1.5, "door_dir": 1.0, "door_deg": 95.0,
             "t_y": 4.0, "act_y": 6.25, "act_z": 6.0, "lever": 2.25, "cyl_top": 5.6, "twist_deg": 90.0, "slab": True},
    # 重型串列双轮主起落架（苏-34 式）：两个轮子前后串列，挂在支柱一侧的转向架侧梁上（支柱在轮子 −X 侧）；
    # 向前收，先缩后折、转向架反转保持水平，收好时两个轮子躺在支柱旁边、在前一格里。短舱 = 本格 + 前 1 格（2 格）。
    # 轮子居中（x 0 = 物理接地线），支柱在 strut_x。
    "tandem": {"radius": 0.28, "travel": 1.4, "sag": 0.30, "fold": 1.0, "link_side": 1.0, "link_len": 7.5, "retract": True,
               "ox": 7.2, "shrink": 10.8, "cyl_bottom": -0.1, "door_dir": 1.0, "door_deg": 95.0,
               "cyl_r": 1.9, "rod_r": 1.4, "wheel_z": 5.15, "wheel_w": 3.4, "strut_x": -4.5, "nacelle": (-24.0, 8.0), "heavy": True,
               "anchor_z": -1.2, "shrink_lead": 0.6},
    # 重型侧边多轮（C-17 式）：横梁上 3 排 × 2 个小轮；整套沿竖直导轨升进 3 格长的侧面整流罩（本格 + 前后各 1 格）。
    # 挂点在方块下 1/4（t_y 4）——静载时轮底和前起落架同高。shrink = 收起时整套上升量 px。
    "pod": {"radius": 0.26, "travel": 1.0, "sag": 0.30, "fold": 0.0, "link_side": 1.0, "link_len": 5.0, "retract": True,
            "ox": 5.2, "shrink": 17.5, "cyl_bottom": -8.0, "door_dir": 1.0, "door_deg": 95.0, "t_y": 4.0,
            "wheel_x": 3.0, "wheel_w": 2.2, "axles": (-10.0, 0.0, 10.0), "nacelle": (-24.0, 24.0), "heavy": True, "lift": True},
    # VW-2 大轮三件套（摇臂式）：挂点在方块底上 3.5 px（t_y 3.5）；前倾支柱（竖直段 → 45° 段）下端铰一根向后拖的摇臂（arm px），
    # 静载时摇臂水平、轮轴在挂点正下方；向前折 90° 同时摇臂上翻 shrink px，机轮进前一格、下半露在机腹外（半埋式）。
    # shock = (上铰点 y, z, 下铰点离摇臂铰点 px)；前轮双轮中间让给弹射杆，没有减震器（铰点处扭簧筒）。door_z = 舱门 z 范围
    # （收好的机轮从舱底前段伸出去，那段不盖门）；door_w = 门宽（前轮门窄，内翻时不扫到低处的支柱，中间留支柱缝）。
    # 三种静载轮底：前 / 主在方块底下约 21.1 px，尾高 4.5 px（后三点姿态同旧尾轮）。收好后机轮顶（任意滚转角）≤ 16 px。
    "nose_big": {"radius": 0.55, "travel": 1.41, "sag": 0.30, "fold": 1.0, "retract": True, "t_y": 3.5, "big": True,
                 "arm": 9.0, "shrink": 8.3, "ox": 6.75, "door_dir": -1.0, "door_deg": 90.0, "door_z": (-4.0, 6.9), "door_w": 4.0,
                 "lever": 5.0, "act_y": 14.0, "act_z": 5.5, "lever_up": True, "wheel_x": 4.4, "wheel_w": 3.0},
    "main_big": {"radius": 0.70, "travel": 1.20, "sag": 0.30, "fold": 1.0, "retract": True, "t_y": 3.5, "big": True,
                 "arm": 10.0, "shock": (1.0, 0.0, 3.0), "shrink": 7.6, "ox": 6.7, "door_dir": 1.0, "door_deg": 95.0,
                 "door_z": (0.6, 6.9), "lever": 5.0, "act_y": 14.0, "act_z": 5.5, "lever_up": True, "wheel_x": 0.0, "wheel_w": 6.5},
    "tail_big": {"radius": 0.45, "travel": 1.15, "sag": 0.30, "fold": 0.0, "retract": False, "t_y": 3.5, "big": True,
                 "arm": 8.0, "shock": (0.5, 0.0, 3.0), "shrink": 0.0, "ox": 6.3, "door_dir": 1.0, "door_deg": 0.0,
                 "wheel_x": 0.0, "wheel_w": 3.6},
}
for _k in KINDS.values():  # 整格起落架的默认值
    _k.setdefault("t_y", 8.0)
    _k.setdefault("act_y", 14.0)
    _k.setdefault("act_z", 6.2)
    _k.setdefault("lever", 4.0)
    _k.setdefault("cyl_top", 12.1)
    _k.setdefault("twist_deg", 0.0)
    _k.setdefault("slab", False)
    _k.setdefault("heavy", False)
    _k.setdefault("lift", False)
    _k.setdefault("anchor_z", 0.0)
    _k.setdefault("shrink_lead", 1.0)  # 缩短在折叠的前 lead 比例里做完（串列 0.6：先缩后折，转向架不向前多甩）  # 铰点（= 物理挂点）在方块里沿车头方向的偏移 px（−Z 为前）
    _k.setdefault("big", False)
    _k.setdefault("arm", 0.0)
    _k.setdefault("lever_up", False)
    _k.setdefault("door_z", (-6.9, 6.9))
    _k.setdefault("link_side", 1.0)
    _k.setdefault("link_len", 5.0)
    _k.setdefault("cyl_bottom", 0.0)
STEER_KINDS = ("nose", "tail", "nose_big", "tail_big")  # 转向（姿态 steer 骨骼）；LB_KINDS 带弹射杆
LB_KINDS = ("nose", "nose_big")
BIG_EXT_DROP = 2.0  # 大轮：加长段铰点在耳轴下 px
# 收放作动筒：舱顶铰点 (ACT_Y, −fold×ACT_Z)，推拉耳轴上朝收起方向伸出的杠杆（长 LEVER px）
ACT_Y, ACT_Z, LEVER = 14.0, 6.2, 4.0
# 舱门：主轮向下外翻 95°（主轮不转向）；前轮向上内翻 90° 贴侧墙（转向的前轮和扭力臂会扫到下翻的门）
# 外筒：下端 cyl_bottom（每种不同，保证 MAX_VIS_COMP 压缩时轮轴座碰不到筒底环），上端 CYL_TOP 过铰点到曲柄
# 扭力臂：上铰点在筒底环上方的接耳（y = cyl_bottom + LINK_ABOVE_RING），下铰点在轮轴高度（LINK_ABOVE_HUB = 0）
CYL_TOP = 12.1
LINK_ABOVE_RING, LINK_ABOVE_HUB = 1.25, 0.0
# 显示上减震最多压到行程的 50%（着陆峰值约 46%；再往上是限位块区，只在坠毁级冲击出现）
MAX_VIS_COMP = 0.5
LINK_Z = 2.2  # 扭力臂所在平面离支柱轴线的距离（半砖；前/主见 KINDS link_z，外筒加粗后外移）
# 加长段：撑杆铰点在耳轴下 EXT_DROP px（耳轴铰座伸到 2.12 px 半径，这以下才能加粗）；撑杆半宽 EXT_R，加强筋到 EXT_RIB
EXT_DROP, EXT_R, EXT_RIB = 2.2, 2.6, 2.9
NECK_R = 1.85  # 耳轴下的颈部（在铰座之间，< 1.9）


def link_z(kind):
    return KINDS[kind].get("link_z", LINK_Z)


# EM-1 弹射杆（只有前起落架）：轮轴前下方的叉形杆，两臂跨在下扭力臂接耳两侧（x LB_X0..LB_X1），臂长 LB_LEN，
# 铰点在轮轴下 LB_DROP、支柱前 LB_ZC；臂端挂头向外伸到 x ±LB_PAD（半厚 LB_HEAD），梭车推块从后面顶挂头。
# 收起 = 贴支柱前面朝上；放下 = 绕 X 转 LB_DEPLOY：挂头最低棱停在甲板上方 LB_SEAT（静载；轮轴离甲板恒为轮半径），
# 不切进甲板槽两侧的甲板板。与 vehicle/wheel/LandingGearPose.LAUNCH_BAR_DEPLOY 一致（tools/ai/test_emals_assets.py 核对）。
LB_X0, LB_X1, LB_PAD = 1.3, 1.9, 2.4
LB_LEN, LB_DROP, LB_ZC, LB_T = 7.0, 1.0, -3.0, 0.8
LB_HEAD, LB_SEAT = LB_T / 2 + 0.2, 0.25


def lb_hub_drop_px(kind="nose"):
    """报给弹射器的挂点比轮轴低多少 px：大轮前起落架虚拟到标准前轮的轮轴高度（WheelKind.launchBarHubDrop）。"""
    return (KINDS[kind]["radius"] - KINDS["nose"]["radius"]) * 16.0 if kind in LB_KINDS else 0.0


def lb_drop(kind="nose"):
    """弹射杆铰点在轮轴下多少 px（大轮前起落架再低 r 差，离甲板与标准前轮同高）。LandingGearPose.launchBarDrop 同式。"""
    return LB_DROP + lb_hub_drop_px(kind)


def lb_seated(pitch_down=0.0, kind="nose"):
    """挂头坐稳（最低棱在甲板上方 LB_SEAT）时弹射杆相对机体的放下角 rad；pitch_down = 机体相对甲板低头角 rad。
    前轮压在甲板上 → 轮轴离甲板恒为轮半径，铰点随机体转。LandingGearPose.launchBarSeated 同式。"""
    piv_h = KINDS[kind]["radius"] * 16.0 - lb_drop(kind) * math.cos(pitch_down) + LB_ZC * math.sin(pitch_down)
    c = max(-1.0, min(1.0, (LB_SEAT - piv_h) / math.hypot(LB_LEN, LB_HEAD)))
    return math.acos(c) - math.atan2(LB_HEAD, LB_LEN) - pitch_down


def lb_tip_ahead_px(pitch_down=0.0, kind="nose"):
    """坐稳时挂头中心在（虚拟）挂点前多少 px（沿甲板）。LandingGearPose.launchBarTipAhead 同式（那边是 m）。"""
    phi = lb_seated(pitch_down, kind) + pitch_down
    return -LB_ZC * math.cos(pitch_down) - LB_DROP * math.sin(pitch_down) + (LB_LEN - 0.3) * math.sin(phi)


LB_DEPLOY = lb_seated(0.0)
LB_SECONDS = 0.6  # 放下 / 收起用时（WheelBlockEntityBase.LAUNCH_BAR_SECONDS）
INSET = 0.25  # 舱体外壳内缩，避免和相邻机身方块的面 z-fighting
# ZF-1：同一平面上朝向相同、互相重叠又露在外面的面会闪（深度缓冲分不清）；需要错开的地方至少错 ZF_STEP px
# （24 位深度、近裁面 0.05 格时 0.06 px ≈ 40 格外才开始分不清）。zfight.py 逐面检查。
ZF_STEP = 0.06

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

    def box(self, bone, lo, hi, m, rot=None, pivot=None, uvmode="tile", part=None):
        """part：检查用的部件名（默认 = 骨骼名）；舱体里与活动件有真实接触的件单独命名。"""
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": list(pivot) if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "uvmode": uvmode, "part": part or bone})

    def sym(self, bone, lo, hi, m, **kw):
        """左右各一（x 镜像）。lo/hi 给 x>0 的那一个。"""
        self.box(bone, lo, hi, m, **kw)
        lo2, hi2 = [-hi[0], lo[1], lo[2]], [-lo[0], hi[1], hi[2]]
        kw2 = dict(kw)
        if "pivot" in kw2 and kw2["pivot"] is not None:
            p = kw2["pivot"]
            kw2["pivot"] = [-p[0], p[1], p[2]]
        self.box(bone, lo2, hi2, m, **kw2)


def link_top_y(kind):
    return KINDS[kind]["cyl_bottom"] + LINK_ABOVE_RING


def t_y(kind):
    """铰点高度 px（= 物理挂点；整格 8，半砖 4）。"""
    return KINDS[kind]["t_y"]


def hub_y(kind):
    return t_y(kind) - KINDS[kind]["travel"] * PX


def r_px(kind):
    return KINDS[kind]["radius"] * PX


def add_wheel(mdl, bone, cx, cy, width, r, outer_sign, hub=True, cz=0.0, hub_sides=None):
    """八角轮：四条臂（0/45/90/135°）+ 外侧八角轮毂；中心 (cx, cy, cz)。
    ZF-1：四条臂在中心重叠，侧面原来同在 x0 / x1 一个平面上 → 贴图闪烁；每条臂两端各缩进 k × ZF_STEP，侧面错开。"""
    e = 2 * r * math.tan(math.pi / 8)
    x0, x1 = cx - width / 2, cx + width / 2
    tire = mats("tread", x="tire_side")
    for k, (a, wide) in enumerate(((0.0, False), (0.0, True), (45.0, False), (-45.0, False))):
        d = k * ZF_STEP
        lo = [x0 + d, cy - e / 2, cz - r] if wide else [x0 + d, cy - r, cz - e / 2]
        hi = [x1 - d, cy + e / 2, cz + r] if wide else [x1 - d, cy + r, cz + e / 2]
        mdl.box(bone, lo, hi, tire, rot=(a, 0, 0) if a else None, pivot=[cx, cy, cz] if a else None, uvmode="disc")
    hr = r * 0.55
    he = 2 * hr * math.tan(math.pi / 8)
    sides = () if not hub else ((1, -1) if cx == 0 else (outer_sign,))  # 居中的单轮两侧都有轮毂盖
    if hub and hub_sides is not None:
        sides = hub_sides
    for sgn in sides:
        hx0 = x1 if sgn > 0 else x0 - 0.5
        hx1 = hx0 + 0.5
        for k, a in enumerate((0.0, 45.0)):
            for j, wide in enumerate((False, True)):
                d = (2 * k + j) * ZF_STEP / 2  # 轮毂四块同样错开（外端面差 0.03 px 一级；内端贴着胎侧，只往外缩）
                lo = [hx0, cy - he / 2, cz - hr] if wide else [hx0, cy - hr, cz - he / 2]
                hi = [hx1, cy + he / 2, cz + hr] if wide else [hx1, cy + hr, cz + he / 2]
                if sgn > 0:
                    hi[0] -= d
                else:
                    lo[0] += d
                mdl.box(bone, lo, hi, mats("hub"), rot=(a, 0, 0), pivot=[cx, cy, cz], uvmode="disc")
    # 刹车盘（主轮内侧，铜色）
    bx0 = x0 - 0.5 if outer_sign > 0 else x1
    if mdl.kind == "main":
        mdl.box(bone, [bx0, cy - hr * 0.9, -hr * 0.9], [bx0 + 0.5, cy + hr * 0.9, hr * 0.9], mats("brake"))


def add_bay(mdl, kind):
    """舱体：外壳（内外两层）+ 底板开口 + 铰座 + 作动筒支座。收起一侧不封墙（轮子折进相邻一格）。"""
    m = mdl
    k = KINDS[kind]
    o, i = 8 - INSET, 8 - INSET - 0.25  # 外层外表面 / 外层内表面
    w = 0.5  # 内层厚
    fold = k["fold"]
    m.bone("root", None, [0, 0, 0])
    m.bone("bay", "root", [0, 0, 0])
    hull, well = mats("hull"), mats("well")
    top_in = 16 - INSET - 0.25 - w  # 舱顶内表面
    # 顶板
    m.box("bay", [-o, 16 - INSET - 0.25, -o], [o, 16 - INSET, o], hull)
    m.box("bay", [-i, top_in, -i], [i, 16 - INSET - 0.25, i], well)
    # 侧墙（东西）
    m.sym("bay", [i, INSET, -o], [o, 16 - INSET - 0.25, o], hull)
    m.sym("bay", [i - w, INSET + 0.75, -i], [i, top_in, i], well)
    # 前后墙：收起方向不封
    for zs in (-1.0, 1.0):
        if fold != 0 and zs == -fold:
            continue
        zlo, zhi = (-o, -i) if zs < 0 else (i, o)
        m.box("bay", [-i, INSET, zlo], [i, 16 - INSET - 0.25, zhi], hull)
        zlo2, zhi2 = (-i, -i + w) if zs < 0 else (i - w, i)
        m.box("bay", [-i + w, 3.0, zlo2], [i - w, top_in, zhi2], well)  # 内衬从 3 px 起（压缩时机轮会顶进舱底）
    # 底板：收放式全长开口（两侧窄条）；尾轮小方口
    ox = k["ox"]
    bot = mats("hull", up="well")
    if kind == "tail":
        oz = 4.6
        m.sym("bay", [ox, INSET, -i], [i, INSET + 0.75, i], bot)
        m.box("bay", [-ox, INSET, -i], [ox, INSET + 0.75, -oz], bot)
        m.box("bay", [-ox, INSET, oz], [ox, INSET + 0.75, i], bot)
        # 尾轮外筒从舱顶垂下：顶部安装环（中间留外筒的孔）
        m.sym("bay", [1.25, top_in - 1.0, -2.0], [2.0, top_in, 2.0], mats("dark"), part="leg_mount")
        m.box("bay", [-1.25, top_in - 1.0, -2.0], [1.25, top_in, -1.25], mats("dark"), part="leg_mount")
        m.box("bay", [-1.25, top_in - 1.0, 1.25], [1.25, top_in, 2.0], mats("dark"), part="leg_mount")
        return
    if ox < i - 0.05:
        m.sym("bay", [ox + ZF_STEP, INSET, -i], [i, INSET + 0.75, i], bot, part="door_frame")
        m.sym("bay", [ox + ZF_STEP, INSET - 0.2, -i], [min(ox + 0.6, i), INSET, i], mats("stripe"), part="door_frame")  # 开口边警示条
    # 铰座（左右）+ 连到侧墙的横撑
    m.sym("bay", [1.9, T_Y - 1.2, -1.5], [2.5, T_Y + 1.5, 1.5], mats("dark"), part="leg_mount")
    m.sym("bay", [1.9, T_Y + 1.5, -1.0], [i - w, T_Y + 2.3, 1.0], mats("dark"))  # 横撑（在机轮最高点之上）
    # 液压管（沿舱顶两侧，避开机轮）
    m.sym("bay", [6.2, top_in - 0.6, -6.0], [6.8, top_in, 6.0], mats("pipe"))
    # 作动筒支座：从舱顶垂下
    pz = -fold * ACT_Z
    m.box("bay", [-1.0, ACT_Y - 0.6, pz - 0.6], [1.0, top_in, pz + 0.6], mats("dark"), part="act_mount")
    # 舱内灯（滑行灯装饰，贴舱顶，在作动筒对面）
    m.box("bay", [-0.75, top_in - 0.5, -pz * 0.4 - 0.75], [0.75, top_in, -pz * 0.4 + 0.75], mats("lamp"))


def add_doors(mdl, kind):
    if not KINDS[kind]["retract"]:
        return
    i = 8 - INSET - 0.25
    ox = KINDS[kind]["ox"]
    z0, z1 = KINDS[kind]["door_z"]  # 比墙内衬（|z| 7.0）短，内翻时不蹭墙；大轮只盖支柱那段
    if KINDS[kind]["heavy"]:  # 重型：整条短舱的长门
        z0, z1 = KINDS[kind]["nacelle"][0] + 1.1, KINDS[kind]["nacelle"][1] - 1.1
    dw = KINDS[kind].get("door_w", ox)  # 门宽（默认盖到中线）
    for name, sx in (("door_l", -1.0), ("door_r", 1.0)):
        hx = sx * ox
        mdl.bone(name, "bay", [hx, INSET + 0.25, 0.0])
        lo, hi = min(hx - sx * dw, hx), max(hx - sx * dw, hx)
        mdl.box(name, [lo, INSET, z0], [hi, INSET + 0.5, z1], mats("door_out", up="door_in"))
        if KINDS[kind]["door_dir"] > 0:
            # 加强筋（门内侧，两端）；内翻的门内侧贴墙，不加
            mdl.box(name, [lo + 0.5, INSET + 0.5, z0 + 1.0], [hi - 0.5, INSET + 0.9, z0 + 1.5], mats("rib"))
            mdl.box(name, [lo + 0.5, INSET + 0.5, z1 - 1.5], [hi - 0.5, INSET + 0.9, z1 - 1.0], mats("rib"))
        # 铰链（贴开口边）
        hz = min(3.0, (z1 - z0) / 2 - 0.5) if not KINDS[kind]["heavy"] else (z1 - z0) / 2 - 3.0
        hc = (z0 + z1) / 2
        mdl.box(name, [hx - 0.25, INSET + 0.25, hc - hz], [hx + 0.25, INSET + 0.6, hc + hz], mats("dark"))  # 紧贴铰轴，转动时不扫到侧墙


def build(kind):
    if KINDS[kind]["slab"]:
        return build_flat(kind)
    if kind == "tandem":
        return build_tandem(kind)
    if kind == "pod":
        return build_pod(kind)
    if KINDS[kind]["big"]:
        return build_big(kind)
    k = KINDS[kind]
    mdl = Model(kind)
    add_bay(mdl, kind)
    add_doors(mdl, kind)
    hy = hub_y(kind)
    r = r_px(kind)
    fold = k["fold"]
    side = k["link_side"]
    L = k["link_len"]
    strut = mats("strut")
    mdl.bone("leg", "bay", [0, T_Y, 0])
    if kind == "tail":
        top_in = 16 - INSET - 0.25 - 0.5
        cyl_bot = k["cyl_bottom"]
        mdl.box("leg", [-1.25, cyl_bot, -1.25], [1.25, top_in, 1.25], strut)
        mdl.box("leg", [-1.6, cyl_bot - 0.5, -1.6], [1.6, cyl_bot + 0.5, 1.6], mats("dark"))
        mdl.bone("piston", "leg", [0, hy, 0])
        crown = hy + r + 0.6
        # 活塞杆：叉冠 → 外筒；最大压缩时杆顶不出舱顶
        mdl.box("piston", [-0.8, crown + 0.5, -0.8], [0.8, cyl_bot + 0.5, 0.8], mats("chrome"))
        mdl.bone("steer", "piston", [0, hy, 0])
        mdl.sym("steer", [1.55, hy - 0.4 - ZF_STEP, -0.6], [2.05, crown + 1.0, 0.6], strut)  # 叉腿（在轮毂盖外侧）
        mdl.box("steer", [-1.8, crown, -0.9], [1.8, crown + 1.0 + ZF_STEP, 0.9], strut)  # 叉冠
        mdl.box("steer", [-2.05 + ZF_STEP, hy - 0.4, -0.4], [2.05 - ZF_STEP, hy + 0.4, 0.4], mats("dark"), part="axle")  # 轮轴（端头藏在叉腿里）
        mdl.bone("wheel", "steer", [0, hy, 0])
        add_wheel(mdl, "wheel", 0.0, hy, 2.0, r, 1)
        return mdl
    # ---- 收放式：耳轴 + 外筒（上端过铰点到曲柄）----
    cb = k["cyl_bottom"]
    lt = link_top_y(kind)
    mdl.box("leg", [-2.4, T_Y - 1.0, -1.0], [2.4, T_Y + 1.0, 1.0], strut)  # 耳轴（两端插进铰座）
    lz = -fold * LEVER
    mdl.box("leg", [-0.6, T_Y - 0.6, min(-fold * 1.75, lz - fold * 0.6)], [0.6, T_Y + 0.6, max(-fold * 1.75, lz - fold * 0.6)], mats("dark"))  # 收放杠杆
    # 颈部：耳轴下到加长段铰点（在铰座之间，细）
    pe = T_Y - EXT_DROP
    mdl.box("leg", [-NECK_R, pe, -NECK_R], [NECK_R, T_Y - 1.0, NECK_R], strut)
    # 加长撑杆（主承力筒）：一节 16 px 的粗方管 + 四面加强筋，按加长格数沿 Y 缩放（0 = 没有）；下面整套油气柱（lower）随之下移
    mdl.bone("ext", "leg", [0, pe, 0])
    mdl.box("ext", [-EXT_R, pe - 16.0, -EXT_R], [EXT_R, pe, EXT_R], strut)
    mdl.sym("ext", [EXT_R, pe - 15.0, -0.6], [EXT_RIB, pe - 1.0, 0.6], mats("dark"))  # 加强筋只在法兰之间（ZF-1）
    for zs in (-1.0, 1.0):
        mdl.box("ext", [-0.6, pe - 15.0, min(zs * EXT_R, zs * EXT_RIB)], [0.6, pe - 1.0, max(zs * EXT_R, zs * EXT_RIB)], mats("dark"))
    # 上下法兰（随加长缩放；不加长时没有——收起只在加长为 0 时发生，粗法兰不会扫到前轮舱门）
    mdl.box("ext", [-EXT_RIB - 0.2, pe - 16.0, -EXT_RIB - 0.2], [EXT_RIB + 0.2, pe - 15.0, EXT_RIB + 0.2], mats("dark"))
    mdl.box("ext", [-EXT_RIB - 0.2, pe - 1.0, -EXT_RIB - 0.2], [EXT_RIB + 0.2, pe, EXT_RIB + 0.2], mats("dark"))
    cr, rr, lzk = k["cyl_r"], k["rod_r"], link_z(kind)
    mdl.bone("lower", "leg", [0, T_Y, 0])
    # 外筒：下段粗（cyl_r，加长时插进撑杆下口），上段在铰座之间要细（1.75）
    mdl.box("lower", [-cr, cb, -cr], [cr, pe, cr], strut)
    mdl.box("lower", [-1.75, pe, -1.75], [1.75, CYL_TOP, 1.75], strut)
    mdl.box("lower", [-cr - 0.3, cb - 0.5, -cr - 0.3], [cr + 0.3, cb + 0.5, cr + 0.3], mats("dark"))  # 筒底环
    mdl.box("lower", [-1.75, CYL_TOP, -1.75], [1.75, CYL_TOP + 0.4, 1.75], mats("dark"))  # 筒顶盖
    if kind == "main":
        mdl.box("lower", [-0.4, cb + 0.5, -cr - 1.25], [0.4, pe - 1.2, -cr], mats("link"))  # 前撑板
        mdl.box("lower", [-1.0, 3.0, cr], [1.0, 3.6, cr + 0.4], mats("pipe"))  # 刹车油管卡箍（后侧）
        # 扭力臂上接耳（外筒侧面）
        mdl.box("lower", [-0.5, lt - 0.5, min(side * cr, side * (lzk + 0.45))], [0.5, lt + 0.5, max(side * cr, side * (lzk + 0.45))], mats("dark"))
    # 活塞杆
    mdl.bone("piston", "lower", [0, hy, 0])
    rod_top = cb + 1.0  # 全伸长时仍插在外筒里 1 px；最大压缩时杆顶仍低于筒顶
    mdl.box("piston", [-rr, hy + 0.5, -rr], [rr, rod_top, rr], mats("chrome"))
    lz = side * lzk
    wx = k["wheel_x"]
    if kind == "main":
        mdl.box("piston", [-2.0, hy - 1.0, -2.0], [2.0, hy + 0.8, 2.0], strut)  # 轮轴座
        mdl.box("piston", [-wx - 1.5, hy - 0.6, -0.6], [wx + 1.5, hy + 0.6, 0.6], mats("dark"), part="axle")  # 轮轴
        mdl.box("piston", [-0.5, hy - 0.5, min(side * 2.0, side * (lzk + 0.45))], [0.5, hy + 0.5, max(side * 2.0, side * (lzk + 0.45))], mats("dark"))  # 下接耳
        wheel_parent, low_parent, up_parent = "piston", "piston", "lower"
    else:
        # 前轮：转向套（随转向转）在外筒下端，带上接耳
        mdl.bone("collar", "lower", [0, lt, 0])
        mdl.box("collar", [-cr - 0.45, lt - 0.5, -cr - 0.45], [cr + 0.45, lt + 0.5, cr + 0.45], mats("stripe"))
        mdl.box("collar", [-0.5, lt - 0.5, min(side * (cr + 0.45), side * (lzk + 0.45))], [0.5, lt + 0.5, max(side * (cr + 0.45), side * (lzk + 0.45))], mats("dark"))
        mdl.bone("steer", "piston", [0, hy, 0])
        mdl.box("steer", [-1.8, hy - 0.8, -1.8], [1.8, hy + 0.8, 1.8], strut)
        mdl.box("steer", [-wx - 1.0, hy - 0.5, -0.5], [wx + 1.0, hy + 0.5, 0.5], mats("dark"), part="axle")  # 轮轴
        mdl.box("steer", [-0.5, hy - 0.5, min(side * 1.8, side * (lzk + 0.45))], [0.5, hy + 0.5, max(side * 1.8, side * (lzk + 0.45))], mats("dark"))  # 下接耳
        add_launch_bar(mdl, hy)
        wheel_parent, low_parent, up_parent = "steer", "steer", "collar"
    # 扭力臂
    mdl.bone("link_upper", up_parent, [0, lt, lz])
    mdl.box("link_upper", [-0.6, lt - L, lz - 0.45], [0.6, lt, lz + 0.45], mats("link"))
    ly = hy + LINK_ABOVE_HUB
    mdl.bone("link_lower", low_parent, [0, ly, lz])
    mdl.box("link_lower", [-0.45, ly, lz - 0.4], [0.45, ly + L, lz + 0.4], mats("link"))
    # 作动筒：舱顶支座铰点 → 曲柄端；外筒长 Lb，活塞杆长 Lr（最短时杆藏在筒里，最长时仍插入 1 px）
    add_actuator(mdl, kind, 0.7, 0.35)
    # 机轮（在支柱外侧，最大压缩时也碰不到外筒）
    if kind == "main":
        for name, cx in (("wheel_l", -wx), ("wheel_r", wx)):
            mdl.bone(name, wheel_parent, [cx, hy, 0])
            add_wheel(mdl, name, cx, hy, 2.4, r, 1 if cx > 0 else -1)
    else:
        for name, cx in (("wheel_l", -wx), ("wheel_r", wx)):
            mdl.bone(name, wheel_parent, [cx, hy, 0])
            add_wheel(mdl, name, cx, hy, 1.8, r, 1 if cx > 0 else -1)
    return mdl


def add_launch_bar(mdl, hy):
    """前起落架弹射杆：转向叉前面两块铰座（lb_mount，夹在下扭力臂接耳和杆臂之间）+ 两条杆臂 + 臂端向外伸的挂头。
    两臂之间不能加横梁：减震压缩时转向套接耳和上扭力臂会扫过收起杆端这一整片（R2 逐格扫描过）。
    骨骼 launch_bar（父 steer，绕 X 转）；静止姿态 = 收起朝上。"""
    lb_y = hy - LB_DROP
    z0, z1 = LB_ZC - LB_T / 2, LB_ZC + LB_T / 2
    mdl.sym("steer", [0.7, lb_y - 0.6, z0 - 0.0], [LB_X0, hy + 0.5, -1.8], mats("dark"), part="lb_mount")
    mdl.bone("launch_bar", "steer", [0, lb_y, LB_ZC])
    mdl.sym("launch_bar", [LB_X0, lb_y - 0.4, z0], [LB_X1, lb_y + LB_LEN - 0.6, z1], mats("stripe"))
    mdl.sym("launch_bar", [LB_X0, lb_y + LB_LEN - 0.6, LB_ZC - LB_HEAD], [LB_PAD, lb_y + LB_LEN, LB_ZC + LB_HEAD], mats("dark"))  # 挂头


def add_actuator(mdl, kind, body_r, rod_r, x0=0.0, xs=None):
    """作动筒：舱顶支座铰点 → 杠杆端；外筒长 Lb，活塞杆长 Lr（最短时杆藏在筒里，最长时仍插入 0.6 px）。
    xs：同一对骨骼里放几根（大轮主起落架两侧各一根，绕同一 x 轴转）。"""
    k = KINDS[kind]
    lmin, lmax = actuator_range(kind)
    lr = lmin - 0.8  # 最短时杆顶在铰点下 0.8 px（不顶到支座）
    lb = lmax - lr + 0.6
    ay, pz = k["act_y"], act_mount_z(kind)
    xs = xs or (x0,)
    mdl.bone("actuator", "bay", [xs[0] if len(xs) == 1 else 0.0, ay, pz])
    for x in xs:
        mdl.box("actuator", [x - body_r, ay - lb, pz - body_r], [x + body_r, ay + 0.4, pz + body_r], mats("dark"))
    mdl.bone("actuator_rod", "actuator", [xs[0] if len(xs) == 1 else 0.0, ay, pz])
    for x in xs:
        mdl.box("actuator_rod", [x - rod_r, ay - lmin, pz - rod_r], [x + rod_r, ay - lmin + lr, pz + rod_r], mats("chrome"))


def build_flat(kind):
    """半砖平收主轮：下半格舱体（y 0..8），铰点 y 4；支柱 = 耳轴/杠杆（leg）+ 可绕自身轴转 90° 的下半部（twist：外筒、
    扭力臂、活塞、双轮）。收起时向后折 90° 并转 90°，两轮轴竖直、上下叠放，正好在半砖厚度里。"""
    k = KINDS[kind]
    mdl = Model(kind)
    o, i = 8 - INSET, 8 - INSET - 0.25
    w = 0.5
    H = 8.0
    top_out, top_in = H - INSET, H - INSET - 0.25 - w
    T = t_y(kind)
    fold = k["fold"]
    mdl.bone("root", None, [0, 0, 0])
    mdl.bone("bay", "root", [0, 0, 0])
    hull, well = mats("hull"), mats("well")
    mdl.box("bay", [-o, top_out - 0.25, -o], [o, top_out, o], hull)
    mdl.box("bay", [-i, top_in, -i], [i, top_out - 0.25, i], well)
    mdl.sym("bay", [i, INSET, -o], [o, top_out - 0.25, o], hull)
    mdl.sym("bay", [i - w, INSET + 0.75, -i], [i, top_in, i], well)
    # 前墙（后面开口：机轮收进后一格）
    mdl.box("bay", [-i, INSET, -o], [i, top_out - 0.25, -i], hull)
    mdl.box("bay", [-i + w, 3.0, -i], [i - w, top_in, -i + w], well)
    ox = k["ox"]
    bot = mats("hull", up="well")
    mdl.sym("bay", [ox + ZF_STEP, INSET, -i], [i, INSET + 0.75, i], bot, part="door_frame")
    mdl.sym("bay", [ox + ZF_STEP, INSET - 0.2, -i], [min(ox + 0.6, i), INSET, i], mats("stripe"), part="door_frame")
    mdl.sym("bay", [1.9, T - 1.2, -1.5], [2.5, T + 1.5, 1.5], mats("dark"), part="leg_mount")  # 铰座
    mdl.sym("bay", [2.5, T - 0.5, -1.0], [i - w, T + 0.5, 1.0], mats("dark"))  # 横撑（与铰座同高，接侧墙）
    mdl.sym("bay", [6.2, top_in - 0.5, -6.0], [6.8, top_in, 6.0], mats("pipe"))
    pz = -fold * k["act_z"]
    mdl.box("bay", [-0.9, k["act_y"] - 0.5, pz - 0.5], [0.9, top_in, pz + 0.5], mats("dark"), part="act_mount")
    add_doors(mdl, kind)
    hy, r = hub_y(kind), r_px(kind)
    side, L = k["link_side"], k["link_len"]
    strut = mats("strut")
    rc = 1.3  # 外筒半径（半砖里更细）
    cb, ct = k["cyl_bottom"], k["cyl_top"]
    lt = link_top_y(kind)
    mdl.bone("leg", "bay", [0, T, 0])
    mdl.box("leg", [-2.4, T - 0.9, -0.9], [2.4, T + 0.9, 0.9], strut)  # 耳轴
    lz = -fold * k["lever"]
    mdl.box("leg", [-0.5, T - 0.5, min(-fold * 0.9, lz - fold * 0.5)], [0.5, T + 0.5, max(-fold * 0.9, lz - fold * 0.5)], mats("dark"))  # 收放杠杆
    # 加长段（R4）：铰点在耳轴下 1.2 px（不加长时缩没了；只在放下锁定时伸出，不折叠，所以可以比铰座间距粗）
    pe = T - 1.2  # 正好在铰座下沿（放下时不碰铰座；最大压缩时轮顶在撑杆下口之下）
    mdl.box("leg", [-rc + 0.05, pe, -rc + 0.05], [rc - 0.05, T - 0.9, rc - 0.05], strut)  # 颈部（比外筒细一点，不加长时藏在筒里）
    er, eb = 2.1, 2.4
    mdl.bone("ext", "leg", [0, pe, 0])
    mdl.box("ext", [-er, pe - 16.0, -er], [er, pe, er], strut)
    mdl.sym("ext", [er, pe - 15.0, -0.5], [eb, pe - 1.0, 0.5], mats("dark"))  # 加强筋只在法兰之间（ZF-1）
    for zs in (-1.0, 1.0):
        mdl.box("ext", [-0.5, pe - 15.0, min(zs * er, zs * eb)], [0.5, pe - 1.0, max(zs * er, zs * eb)], mats("dark"))
    mdl.box("ext", [-eb - 0.2, pe - 16.0, -eb - 0.2], [eb + 0.2, pe - 15.0, eb + 0.2], mats("dark"))
    mdl.box("ext", [-eb - 0.2, pe - 1.0, -eb - 0.2], [eb + 0.2, pe, eb + 0.2], mats("dark"))
    mdl.bone("lower", "leg", [0, T, 0])  # 加长时整套油气柱（含可转的下半支柱）沿支柱下移
    mdl.bone("twist", "lower", [0, T, 0])  # 绕支柱轴转 90°（P-40 式）
    mdl.box("twist", [-rc, cb, -rc], [rc, ct, rc], strut)  # 外筒
    mdl.box("twist", [-rc - 0.2, cb - 0.4, -rc - 0.2], [rc + 0.2, cb + 0.4, rc + 0.2], mats("dark"))  # 筒底环
    mdl.box("twist", [-rc, ct, -rc], [rc, ct + 0.3, rc], mats("dark"))  # 筒顶盖
    mdl.box("twist", [-0.45, lt - 0.45, min(side * rc, side * 2.45)], [0.45, lt + 0.45, max(side * rc, side * 2.45)], mats("dark"))  # 上接耳
    mdl.bone("piston", "twist", [0, hy, 0])
    mdl.box("piston", [-0.9, hy + 0.3, -0.9], [0.9, cb + 0.6, 0.9], mats("chrome"))  # 最大压缩时杆顶仍低于筒顶
    mdl.box("piston", [-1.3, hy - 0.8, -1.3], [1.3, hy + 0.4, 1.3], strut)  # 轮轴座
    mdl.box("piston", [-3.0 + ZF_STEP, hy - 0.45, -0.45], [3.0 - ZF_STEP, hy + 0.45, 0.45], mats("dark"), part="axle")  # 轮轴（端头藏进轮子外侧面）
    lz2 = side * LINK_Z
    mdl.box("piston", [-0.45, hy - 0.45, min(side * 1.3, side * 2.45)], [0.45, hy + 0.45, max(side * 1.3, side * 2.45)], mats("dark"))  # 下接耳
    mdl.bone("link_upper", "twist", [0, lt, lz2])
    mdl.box("link_upper", [-0.5, lt - L, lz2 - 0.4], [0.5, lt, lz2 + 0.4], mats("link"))
    mdl.bone("link_lower", "piston", [0, hy + LINK_ABOVE_HUB, lz2])
    mdl.box("link_lower", [-0.4, hy, lz2 - 0.35], [0.4, hy + L, lz2 + 0.35], mats("link"))
    add_actuator(mdl, kind, 0.55, 0.28)
    # 双轮：薄胎（收起后轴竖直，两轮上下叠在 y 1..7 之间），无轮毂盖
    for name, cx in (("wheel_l", -2.35), ("wheel_r", 2.35)):
        mdl.bone(name, "piston", [cx, hy, 0])
        add_wheel(mdl, name, cx, hy, 1.3, r, 1 if cx > 0 else -1, hub=False)
    return mdl


def add_nacelle(mdl, kind, hole=0.0):
    """重型起落架短舱：沿 z 的长舱（KINDS nacelle 给前后端），外壳内外两层、两侧窄底条 + 长舱门开口；
    hole > 0 时舱顶中间留方孔（侧边多轮的导轨立柱收起时从这里探进上一格机身）。"""
    k = KINDS[kind]
    za, zb = k["nacelle"]
    o, i = 8 - INSET, 8 - INSET - 0.25
    w = 0.5
    top_in = 16 - INSET - 0.25 - w
    hull, well = mats("hull"), mats("well")
    mdl.bone("root", None, [0, 0, 0])
    mdl.bone("bay", "root", [0, 0, 0])
    za_o, zb_o = za + INSET, zb - INSET
    za_i, zb_i = za_o + 0.25, zb_o - 0.25
    # 顶板（hole：中间留孔，拆成四块）
    if hole > 0:
        for z0, z1 in ((za_o, -hole), (hole, zb_o)):
            mdl.box("bay", [-o, 16 - INSET - 0.25, z0], [o, 16 - INSET, z1], hull)
            mdl.box("bay", [-i, top_in, max(z0, za_i)], [i, 16 - INSET - 0.25, min(z1, zb_i)], well)
        mdl.sym("bay", [hole, 16 - INSET - 0.25, -hole], [o, 16 - INSET, hole], hull)
        mdl.sym("bay", [hole, top_in, -hole], [i, 16 - INSET - 0.25, hole], well)
    else:
        mdl.box("bay", [-o, 16 - INSET - 0.25, za_o], [o, 16 - INSET, zb_o], hull)
        mdl.box("bay", [-i, top_in, za_i], [i, 16 - INSET - 0.25, zb_i], well)
    # 侧墙
    mdl.sym("bay", [i, INSET, za_o], [o, 16 - INSET - 0.25, zb_o], hull)
    mdl.sym("bay", [i - w, INSET + 0.75, za_i], [i, top_in, zb_i], well)
    # 端墙
    for z0, z1, zw0, zw1 in ((za_o, za_i, za_i, za_i + w), (zb_i, zb_o, zb_i - w, zb_i)):
        mdl.box("bay", [-i, INSET, z0], [i, 16 - INSET - 0.25, z1], hull)
        mdl.box("bay", [-i + w, 3.0, zw0], [i - w, top_in, zw1], well)
    # 底条 + 开口警示边
    ox = k["ox"]
    bot = mats("hull", up="well")
    mdl.sym("bay", [ox + ZF_STEP, INSET, za_i], [i, INSET + 0.75, zb_i], bot, part="door_frame")
    mdl.sym("bay", [ox + ZF_STEP, INSET - 0.2, za_i], [min(ox + 0.6, i), INSET, zb_i], mats("stripe"), part="door_frame")
    # 液压管（沿舱顶两侧）
    mdl.sym("bay", [6.2, top_in - 0.6, za_i + 1.0], [6.8, top_in, zb_i - 1.0], mats("pipe"))
    return top_in


def add_ext(mdl, k, pe, er, eb, neck_r, x0=0.0):
    """加长段：耳轴下的颈部（leg）+ 按格数缩放的粗方管（ext，含四面加强筋和上下法兰）；x0 = 支柱轴线 x。"""
    strut = mats("strut")
    mdl.box("leg", [x0 - neck_r, pe, -neck_r], [x0 + neck_r, T_Y - 1.0, neck_r], strut)
    mdl.bone("ext", "leg", [x0, pe, 0])
    mdl.box("ext", [x0 - er, pe - 16.0, -er], [x0 + er, pe, er], strut)
    # 加强筋只在上下法兰之间（ZF-1：原来通长，两端端面和法兰端面共面 → 闪）
    for xs in (-1.0, 1.0):
        mdl.box("ext", [x0 + min(xs * er, xs * eb), pe - 15.0, -0.6], [x0 + max(xs * er, xs * eb), pe - 1.0, 0.6], mats("dark"))
    for zs in (-1.0, 1.0):
        mdl.box("ext", [x0 - 0.6, pe - 15.0, min(zs * er, zs * eb)], [x0 + 0.6, pe - 1.0, max(zs * er, zs * eb)], mats("dark"))
    mdl.box("ext", [x0 - eb - 0.2, pe - 16.0, -eb - 0.2], [x0 + eb + 0.2, pe - 15.0, eb + 0.2], mats("dark"))
    mdl.box("ext", [x0 - eb - 0.2, pe - 1.0, -eb - 0.2], [x0 + eb + 0.2, pe, eb + 0.2], mats("dark"))


def build_tandem(kind):
    """串列双轮（苏-34 式）：两个轮子前后串列、居中（x 0），支柱在轮子 −X 侧（strut_x）：耳轴 + 加长段 + 油气柱 +
    转向架（bogie：铰座下的横销 + 轮子内侧的侧梁 + 往外伸的短轮轴），轮毂盖只在外侧。收起时转向架反转保持水平、
    与支柱平行，两个轮子躺在支柱旁边（x 方向错开，不压支柱）。"""
    k = KINDS[kind]
    mdl = Model(kind)
    top_in = add_nacelle(mdl, kind)
    i = 8 - INSET - 0.25
    fold = k["fold"]
    sx = k["strut_x"]
    first = len(mdl.cubes)  # 从这里起的件（铰座、支柱、作动筒……）整体前移 anchor_z
    # 铰座（夹着耳轴两端）+ 外侧横撑到侧墙；内侧铰座竖撑抬到收起的轮子之上再横到另一侧墙
    th, b0, b1 = 2.3, 1.85, 2.45  # 耳轴半长；铰座内/外 |x − sx|（同整格起落架：油气筒上段 1.7 在铰座之间）
    mdl.box("bay", [sx - b1, T_Y - 1.2, -1.5], [sx - b0, T_Y + 1.5, 1.5], mats("dark"), part="leg_mount")
    mdl.box("bay", [sx + b0, T_Y - 1.2, -1.5], [sx + b1, T_Y + 1.5, 1.5], mats("dark"), part="leg_mount")
    mdl.box("bay", [-(i - 0.5), T_Y + 1.5, -1.0], [sx - b0, T_Y + 2.3, 1.0], mats("dark"), part="leg_mount")
    mdl.box("bay", [sx + b0, T_Y + 1.5, -1.0], [sx + b1, 13.2, 1.0], mats("dark"), part="leg_mount")
    mdl.box("bay", [sx + b0, 13.2, -1.0], [i - 0.5, 14.0, 1.0], mats("dark"), part="leg_mount")
    pz = -fold * k["act_z"]
    mdl.box("bay", [sx - 1.0, k["act_y"] - 0.6, pz - 0.6], [sx + 1.0, top_in, pz + 0.6], mats("dark"), part="act_mount")
    hy, r = hub_y(kind), r_px(kind)
    strut = mats("strut")
    cb, cr, rr = k["cyl_bottom"], k["cyl_r"], k["rod_r"]
    mdl.bone("leg", "bay", [sx, T_Y, 0])
    mdl.box("leg", [sx - th, T_Y - 1.0, -1.0], [sx + th, T_Y + 1.0, 1.0], strut)  # 耳轴
    lz = -fold * k["lever"]
    mdl.box("leg", [sx - 0.6, T_Y - 0.6, min(-fold * 1.75, lz - fold * 0.6)], [sx + 0.6, T_Y + 0.6, max(-fold * 1.75, lz - fold * 0.6)], mats("dark"))  # 收放杠杆
    pe = T_Y - EXT_DROP
    add_ext(mdl, k, pe, 1.9, 2.15, 1.75, x0=sx)  # 支柱在侧边：加长段略细，放下时不碰侧墙与舱门
    mdl.bone("lower", "leg", [sx, T_Y, 0])
    mdl.box("lower", [sx - cr, cb, -cr], [sx + cr, pe, cr], strut)  # 外筒（粗）
    mdl.box("lower", [sx - 1.7, pe, -1.7], [sx + 1.7, CYL_TOP, 1.7], strut)  # 外筒上段（铰座之间）
    mdl.box("lower", [sx - cr - 0.3, cb - 0.5, -cr - 0.3], [sx + cr + 0.3, cb + 0.5, cr + 0.3], mats("dark"))  # 筒底环
    mdl.box("lower", [sx - 1.7, CYL_TOP, -1.7], [sx + 1.7, CYL_TOP + 0.4, 1.7], mats("dark"))  # 筒顶盖
    mdl.box("lower", [sx - 1.0, 3.0, cr], [sx + 1.0, 3.6, cr + 0.4], mats("pipe"))  # 刹车油管卡箍
    mdl.bone("piston", "lower", [sx, hy, 0])
    mdl.box("piston", [sx - rr, hy + 0.9, -rr], [sx + rr, cb + 1.0, rr], mats("chrome"))  # 活塞杆
    mdl.box("piston", [sx - 1.6, hy + 0.6, -1.6], [sx + 1.6, hy + 2.2, 1.6], strut)  # 转向架铰座
    # 转向架：横销（铰座下，沿 x 到侧梁）+ 侧梁（轮子内侧）+ 短轮轴（part axle，端头藏在外侧轮毂盖里）
    wz, ww = k["wheel_z"], k["wheel_w"]
    bi, bo = -ww / 2 - 0.45, -ww / 2 - 0.15  # 侧梁内/外 x（与轮内侧面留 0.15）
    mdl.bone("bogie", "piston", [0, hy, 0])
    mdl.box("bogie", [sx - 1.0, hy - 0.6, -0.6], [bo - ZF_STEP, hy + 0.7, 0.6], strut)  # 横销（顶进铰座 0.1 px，端头藏进侧梁）
    mdl.box("bogie", [bi, hy - 0.9, -wz - 0.9], [bo, hy + 0.6, wz + 0.9], strut)  # 侧梁
    for zc in (-wz, wz):
        mdl.box("bogie", [bo, hy - 0.45, zc - 0.45], [ww / 2 + 0.25, hy + 0.45, zc + 0.45], mats("dark"), part="axle")
    add_actuator(mdl, kind, 0.7, 0.35, x0=sx)
    for name, zc in (("wheel_1", -wz), ("wheel_2", wz)):
        mdl.bone(name, "bogie", [0, hy, zc])
        add_wheel(mdl, name, 0.0, hy, ww, r, 1, cz=zc, hub_sides=(1,))
    # 整套（铰座、支柱、作动筒）前移 anchor_z：短舱只占本格 + 前一格，后轮压缩时不顶后端墙
    za = k["anchor_z"]
    for c in mdl.cubes[first:]:
        c["min"][2] += za
        c["pivot"][2] += za
    for b in mdl.bones:
        if b["name"] not in ("root", "bay"):
            b["pivot"][2] += za
    add_doors(mdl, kind)
    return mdl


def build_pod(kind):
    """侧边多轮（C-17 式）：舱里一根竖直导轨套（bay，part guide）；lower = 立柱 + 横梁 + 三根轮轴 + 6 轮，
    减震压缩与收起都让整套沿导轨上升（没有可见的活塞）。"""
    k = KINDS[kind]
    mdl = Model(kind)
    gi, go = 1.4, 1.85  # 导轨套内/外半宽（立柱半宽 = gi，贴合）
    top_in = add_nacelle(mdl, kind, hole=go + 0.1)
    T = t_y(kind)
    hy, r = hub_y(kind), r_px(kind)
    guide = mats("dark")
    y0, y1 = INSET + 0.8, top_in  # 导轨套底在关着的舱门之上
    # 前后两条导轨（夹着立柱的 ±z 面）；左右不封，中间那根轮轴升起时从两条导轨之间过
    for zs in (-1.0, 1.0):
        mdl.box("bay", [-gi, y0, min(zs * gi, zs * go)], [gi, y1, max(zs * gi, zs * go)], guide, part="guide")
        mdl.sym("bay", [gi, y1 - 1.2, min(zs * gi, zs * go)], [8 - INSET - 0.75, y1, max(zs * gi, zs * go)], guide)  # 导轨顶到侧墙的横撑
    add_doors(mdl, kind)
    strut = mats("strut")
    top = y0 + 0.5  # 放下时立柱顶插在导轨套里 0.5 px
    mdl.bone("lower", "bay", [0, T, 0])
    mdl.box("lower", [-gi, hy + 0.8, -gi], [gi, top, gi], strut, part="lower")  # 立柱
    mdl.box("lower", [-gi - 0.3, hy + 2.0, -gi - 0.3], [gi + 0.3, hy + 3.0, gi + 0.3], mats("dark"))  # 立柱底箍
    ax = k["axles"]
    mdl.box("lower", [-0.9, hy - 0.8, ax[0] - 1.2], [0.9, hy + 0.9, ax[-1] + 1.2], strut)  # 横梁
    wx, ww = k["wheel_x"], k["wheel_w"]
    n = 0
    for zc in ax:
        mdl.box("lower", [-wx - ww / 2 - 0.25, hy - 0.45, zc - 0.45], [wx + ww / 2 + 0.25, hy + 0.45, zc + 0.45], mats("dark"), part="axle")
        for cx in (-wx, wx):
            n += 1
            name = f"wheel_{n}"
            mdl.bone(name, "lower", [cx, hy, zc])
            add_wheel(mdl, name, cx, hy, ww, r, 1 if cx > 0 else -1, cz=zc)
    return mdl



def build_big(kind):
    """VW-2 大轮（摇臂式）：舱体（收放的前面不封、舱底前段让给收好的机轮）+ 耳轴 / 朝上杠杆（leg）+ 加长段（ext）+
    前倾支柱（竖直段到弯折点 K，再 45° 前下到摇臂铰点 P）+ 摇臂（arm，铰在 P、轮轴在臂端）+ 机轮；主 / 尾在摇臂外侧另有
    油气减震器（shock / shock_rod，上端铰在支柱、杆端铰在摇臂）；前轮是扭簧筒，转向件 steer 在转向套下，弹射杆挂在轮轴上
    保持水平的吊架（yoke）上，铰点离甲板与标准前轮同高。静载时摇臂水平、轮轴在挂点正下方。"""
    k = KINDS[kind]
    mdl = Model(kind)
    T = t_y(kind)
    La = k["arm"]
    ys, ky = big_static_y(kind)
    r = r_px(kind)
    pz = -La                                  # 摇臂铰点 z（静载）
    L45 = La * math.sqrt(2.0)                 # 45° 段长
    o, i = 8 - INSET, 8 - INSET - 0.25
    w = 0.5
    top_in = 16 - INSET - 0.25 - w
    retract = k["retract"]
    strut, dark = mats("strut"), mats("dark")
    hull, well = mats("hull"), mats("well")
    mdl.bone("root", None, [0, 0, 0])
    mdl.bone("bay", "root", [0, 0, 0])
    # ---- 舱体 ----
    mdl.box("bay", [-o, 16 - INSET - 0.25, -o], [o, 16 - INSET, o], hull)
    mdl.box("bay", [-i, top_in, -i], [i, 16 - INSET - 0.25, i], well)
    mdl.sym("bay", [i, INSET, -o], [o, 16 - INSET - 0.25, o], hull)
    mdl.sym("bay", [i - w, INSET + 0.75, -i], [i, top_in, i], well)
    for zs in (-1.0, 1.0):
        if retract and zs < 0:
            continue  # 向前收：前面不封
        zlo, zhi = (-o, -i) if zs < 0 else (i, o)
        notch = kind == "main_big" and zs > 0
        if notch:
            # 大轮压缩很深时胎面会碰到后墙下沿：后墙中间下部开口（压到底时胎面探进后一格下沿 ≤ 1.5 px，被机身方块遮住）
            mdl.box("bay", [-i, 4.5, zlo], [i, 16 - INSET - 0.25, zhi], hull)
            mdl.sym("bay", [4.2, INSET, zlo], [i, 4.5, zhi], hull)
        else:
            mdl.box("bay", [-i, INSET, zlo], [i, 16 - INSET - 0.25, zhi], hull)
        zlo2, zhi2 = (-i, -i + w) if zs < 0 else (i - w, i)
        mdl.box("bay", [-i + w, 4.5 if notch else 3.0, zlo2], [i - w, top_in, zhi2], well)
    bot = mats("hull", up="well")
    ox = k["ox"]
    if retract:
        mdl.sym("bay", [ox + ZF_STEP, INSET, -i], [i, INSET + 0.75, i], bot, part="door_frame")
        mdl.sym("bay", [ox + ZF_STEP, INSET - 0.2, -i], [min(ox + 0.6, i), INSET, i], mats("stripe"), part="door_frame")
    else:  # 尾轮：中间方口（转向时叉子扫过）
        mdl.sym("bay", [ox, INSET, -i], [i, INSET + 0.75, i], bot)
        mdl.box("bay", [-ox, INSET, -i], [ox, INSET + 0.75, -ox], bot)
        mdl.box("bay", [-ox, INSET, ox], [ox, INSET + 0.75, i], bot)
    pe = T - BIG_EXT_DROP
    ext = ext_ok(kind)
    # ---- 支柱：叉在轮子两侧的侧板（主 / 尾）或中间单柱（前） ----
    if kind == "nose_big":
        mdl.sym("bay", [2.4, T - 1.4, -1.4], [3.0, top_in, 1.4], dark, part="leg_mount")  # 耳轴座（从舱顶垂下）
        mdl.sym("bay", [6.2, top_in - 0.6, -6.0], [6.8, top_in, 6.0], mats("pipe"))
        mz = act_mount_z(kind)
        mdl.box("bay", [-1.0, k["act_y"] - 0.6, mz - 0.6], [1.0, top_in, mz + 0.6], dark, part="act_mount")
        mdl.bone("leg", "bay", [0, T, 0])
        mdl.box("leg", [-2.4, T - 0.9, -0.9], [2.4, T + 0.9, 0.9], strut)  # 耳轴
        mdl.box("leg", [-1.8, pe, -1.8], [1.8, T - 0.9, 1.8], strut)  # 支柱上段（VW-3 加粗 2.4 → 3.6 px）
        mdl.box("leg", [-0.6, T + 0.9, -0.6], [0.6, T + k["lever"] + 0.6, 0.6], dark)  # 收放杠杆（朝上）
        mdl.bone("ext", "leg", [0, pe, 0])
        mdl.box("ext", [-2.0, pe - 16.0, -2.0], [2.0, pe, 2.0], strut)
        mdl.box("ext", [-2.3, pe - 16.0, -2.3], [2.3, pe - 15.0, 2.3], dark)
        mdl.bone("lower", "leg", [0, T, 0])
        mdl.box("lower", [-2.4, pe - 1.5, -2.4], [2.4, pe, 2.4], mats("stripe"))  # 转向套
        mdl.bone("steer", "lower", [0, pe, 0])
        mdl.box("steer", [-1.9, ky, -1.9], [1.9, pe - 1.5, 1.9], strut)  # 竖直段（VW-3 加粗 2.4 → 3.8 px）
        # 45° 段（刀形：两片摇臂夹着它，x 只能 ±0.6；VW-3 截面加深 1.8 → 3.0 px）
        mdl.box("steer", [-0.45, ky - L45 - 0.6, -1.9], [0.45, ky + 1.9, 1.9], strut, rot=(45.0, 0, 0), pivot=[0, ky, 0])
        tr, te = 2.0, 2.0 * math.tan(math.pi / 8)
        for k_, (a, wide) in enumerate(((0.0, False), (0.0, True), (45.0, False), (45.0, True))):  # 扭簧筒（八角，四块侧面错开）
            hx = 0.64 - 0.04 * k_
            lo = [-hx, ys - te, pz - tr] if wide else [-hx, ys - tr, pz - te]
            hi = [hx, ys + te, pz + tr] if wide else [hx, ys + tr, pz + te]
            mdl.box("steer", lo, hi, dark, rot=(a, 0, 0) if a else None, pivot=[0, ys, pz] if a else None)
        parent = "steer"
        mdl.bone("arm", parent, [0, ys, pz])
        mdl.sym("arm", [0.65, ys - 1.0, pz - 1.0], [1.25, ys + 1.0, 0.8], mats("link"))  # 摇臂（两片夹着刀形支柱）
        mdl.box("arm", [-1.25 + ZF_STEP, ys - 0.5, pz - 0.5], [1.25 - ZF_STEP, ys + 0.5, pz + 0.5], dark)  # 铰销（端头藏在摇臂片里）
        mdl.box("arm", [-6.0, ys - 0.5, -0.5], [6.0, ys + 0.5, 0.5], dark, part="axle")
        # 弹射杆吊架：挂在轮轴上、反转摇臂角保持水平；铰点在轮轴下 lb_drop、前 −LB_ZC（离甲板与标准前轮同高）
        lb_y = ys - lb_drop(kind)
        mdl.bone("yoke", "arm", [0, ys, 0])
        mdl.box("yoke", [-0.6, lb_y - 0.7, LB_ZC - 0.7], [0.6, ys + 0.5 - ZF_STEP, 0.6], dark, part="lb_mount")
        mdl.box("yoke", [-LB_X0, lb_y - 0.5, LB_ZC - 0.5], [LB_X0, lb_y + 0.5, LB_ZC + 0.5], dark, part="lb_mount")
        z0, z1 = LB_ZC - LB_T / 2, LB_ZC + LB_T / 2
        mdl.bone("launch_bar", "yoke", [0, lb_y, LB_ZC])
        mdl.sym("launch_bar", [LB_X0, lb_y - 0.4, z0], [LB_X1, lb_y + LB_LEN - 0.6, z1], mats("stripe"))
        mdl.sym("launch_bar", [LB_X0, lb_y + LB_LEN - 0.6, LB_ZC - LB_HEAD], [LB_PAD, lb_y + LB_LEN, LB_ZC + LB_HEAD], dark)
        wx, ww = k["wheel_x"], k["wheel_w"]
        for name, cx in (("wheel_l", -wx), ("wheel_r", wx)):
            mdl.bone(name, "arm", [cx, ys, 0])
            add_wheel(mdl, name, cx, ys, ww, r, 1 if cx > 0 else -1)
        add_actuator(mdl, kind, 0.7, 0.35)
        add_doors(mdl, kind)
        return mdl
    # 主 / 尾：两侧侧板
    # 支柱侧板（主轮夹在摇臂层 4.0..4.8 与放下的舱门加强筋 x 6.05 之间，只能加深；尾轮 VW-3 加厚 1.0 → 1.4 px）
    x0, x1 = (4.9, 5.9) if kind == "main_big" else (3.4, 4.8)
    hz = 2.2 if kind == "main_big" else 1.8                           # 侧板截面半深（VW-3 0.8 → 2.2 / 1.8）
    a0, a1 = (4.0, 4.8) if kind == "main_big" else (2.5, 3.3)        # 摇臂 / 减震器所在的那一层
    if kind == "main_big":
        mdl.sym("bay", [6.4, T - 1.4, -1.4], [i - w, T + 1.4, 1.4], dark, part="leg_mount")  # 耳轴座（侧墙上）
        mz = act_mount_z(kind)
        mdl.sym("bay", [4.7, k["act_y"] - 0.6, mz - 0.7], [6.1, top_in, mz + 0.7], dark, part="act_mount")
        mdl.bone("leg", "bay", [0, T, 0])
        mdl.sym("leg", [x1, T - 0.9, -0.9], [6.9, T + 0.9, 0.9], dark)  # 耳轴销
        mdl.sym("leg", [x0, pe, -hz], [x1, T + 1.0, hz], strut)  # 侧板上段
        mdl.sym("leg", [x0 + 0.15, T + 1.0, -0.6], [x1 - 0.15, T + k["lever"] + 0.6, 0.6], dark)  # 收放杠杆（朝上；侧面不与作动筒杆共面）
        mdl.bone("ext", "leg", [0, pe, 0])
        mdl.sym("ext", [x0, pe - 16.0, -hz - 0.2], [x1, pe, hz + 0.2], strut)
        mdl.sym("ext", [x0 - 0.05, pe - 16.0, -hz - 0.4], [x1 + 0.1, pe - 15.0, hz + 0.4], dark)  # 下法兰（内侧不探进减震器那一层、外侧不碰舱门筋）
        mdl.bone("lower", "leg", [0, T, 0])
        top = pe
        parent = "lower"
    else:  # 尾轮：舱顶轴承 + 主销（leg，不动）→ 叉冠与侧板（steer，转向）
        mdl.box("bay", [-2.2, top_in - 1.5, -2.2], [2.2, top_in, 2.2], dark, part="leg_mount")
        mdl.bone("leg", "bay", [0, T, 0])
        mdl.box("leg", [-1.4, T - 0.5, -1.4], [1.4, top_in - 1.5, 1.4], strut)  # 主销
        mdl.bone("steer", "leg", [0, T, 0])
        mdl.box("steer", [-x1, T - 1.2, -hz - 0.3], [x1, T, hz + 0.3], strut)  # 叉冠（主销下端插进来）
        top = T - 1.2
        parent = "steer"
    cx = (x0 + x1) / 2
    mdl.sym(parent, [x0, ky, -hz], [x1, top, hz], strut)  # 竖直段
    # 同一层板里接头处侧面错开（ZF-1）：45° 段比竖直段窄一级、铰座凸出一级、铰销端头藏进板里
    mdl.sym(parent, [x0 + ZF_STEP, ky - L45 - 0.6, -hz], [x1 - ZF_STEP, ky + hz, hz], strut, rot=(45.0, 0, 0), pivot=[cx, ky, 0])  # 45° 段
    mdl.sym(parent, [x0 - ZF_STEP, ys - hz - 0.3, pz - hz - 0.3], [x1 + ZF_STEP, ys + hz + 0.3, pz + hz + 0.3], dark)  # 摇臂铰座
    uy, uz, da = k["shock"]
    mdl.sym(parent, [a0 + ZF_STEP, uy - 0.5, uz - 0.5], [x1 - ZF_STEP, uy + 0.5, uz + 0.5], dark)  # 减震器上铰销
    mdl.bone("arm", parent, [0, ys, pz])
    mdl.sym("arm", [a0, ys - 1.1, pz - 1.1], [a1, ys + 1.1, 1.0], mats("link"))  # 摇臂（VW-3 1.6 → 2.2 px 高）
    mdl.sym("arm", [a0 - 0.1, ys - 0.6, pz - 0.6], [x0 + 0.1, ys + 0.6, pz + 0.6], dark)  # 铰销
    mdl.box("arm", [-a1 + ZF_STEP, ys - 0.6, -0.6], [a1 - ZF_STEP, ys + 0.6, 0.6], dark, part="axle")
    mdl.bone("wheel", "arm", [0, ys, 0])
    add_wheel(mdl, "wheel", 0.0, ys, k["wheel_w"], r, 1)
    # 油气减震器：上铰点 U → 摇臂上离铰点 da 的下铰点；外筒从 U 朝下（姿态里整体转到指向下铰点），杆随长度伸缩
    lmin, lmax = shock_range(kind)
    lb = lmin - 3.2  # 压到底时外筒下端离摇臂还有距离（减震器约 30° 斜着靠近摇臂，外筒截面宽；VW-3 摇臂加高后 2.8 → 3.2）
    lr = lmax - lb + 0.6
    mdl.bone("shock", parent, [0, uy, uz])
    mdl.sym("shock", [a0, uy - lb, uz - 0.55], [a1, uy + 0.5, uz + 0.55], dark)
    mdl.bone("shock_rod", "shock", [0, uy, uz])
    mdl.sym("shock_rod", [a0 + 0.15, uy - lmin - 0.4, uz - 0.3], [a1 - 0.15, uy - lmin + lr, uz + 0.3], mats("chrome"))
    if retract:
        add_actuator(mdl, kind, 0.6, 0.3, xs=(-5.4, 5.4))
        add_doors(mdl, kind)
    return mdl

# ---------------- 程序化姿态（与 LandingGearPose.java 同式） ----------------

def ease(t):
    t = min(1.0, max(0.0, t))
    return t * t * (3 - 2 * t)


def act_mount_z(kind):
    """作动筒舱顶铰点 z：普通的在收起方向一侧（−fold × act_z），大轮在后方（+act_z）。LandingGearPose.actMountZ 同式。"""
    k = KINDS[kind]
    return k["act_z"] if k["lever_up"] else -k["fold"] * k["act_z"]


def _lever_tip(kind, leg):
    """杠杆端（模型空间 y, z）：耳轴处朝收起方向（大轮：朝上）伸出 lever，随支柱转角 leg 绕 X 转。"""
    k = KINDS[kind]
    ly, lz = (k["lever"], 0.0) if k["lever_up"] else (0.0, -k["fold"] * k["lever"])
    return t_y(kind) + ly * math.cos(leg) - lz * math.sin(leg), ly * math.sin(leg) + lz * math.cos(leg)


def actuator_range(kind):
    """作动筒在整个收放行程里的最短/最长长度（采样 900 份，与 Java 同式）。"""
    fold = KINDS[kind]["fold"]
    if fold == 0:
        return 0.0, 0.0
    k = KINDS[kind]
    pz = act_mount_z(kind)
    lo, hi = float("inf"), 0.0
    for n in range(901):
        y, z = _lever_tip(kind, fold * (math.pi / 2) * n / 900)
        l = math.hypot(y - k["act_y"], z - pz)
        lo, hi = min(lo, l), max(hi, l)
    return lo, hi


# ---- VW-2 摇臂（LandingGearPose.armAngle / shockVector / shockRange 同式） ----

def big_static_y(kind):
    """静载轮轴 y（= 摇臂铰点 y；静载时摇臂水平）与支柱弯折点 K 的 y（45° 段上端）。"""
    k = KINDS[kind]
    ys = t_y(kind) - k["travel"] * PX * (1 - k["sag"])
    return ys, ys + k["arm"]


def arm_angle(kind, comp_px):
    """摇臂转角 rad（绕 X，正 = 轮轴端向下）：sin θ = (静载压缩 − 有效压缩) / 摇臂长。"""
    k = KINDS[kind]
    la = k["arm"]
    if la <= 0:
        return 0.0
    return math.asin(max(-1.0, min(1.0, (k["sag"] * k["travel"] * PX - comp_px) / la)))


def shock_vector(kind, arm):
    """减震器上铰点 → 下铰点（摇臂上离铰点 shock[2]）向量 (y, z)。"""
    k = KINDS[kind]
    ys, _ = big_static_y(kind)
    uy, uz, da = k["shock"]
    ay, az = ys - da * math.sin(arm), -k["arm"] + da * math.cos(arm)
    return ay - uy, az - uz


def shock_range(kind):
    """减震器在 0..最大显示压缩里的最短/最长长度（采样 900 份）。"""
    k = KINDS[kind]
    if not k.get("shock"):
        return 0.0, 0.0
    mx = MAX_VIS_COMP * k["travel"] * PX
    lo, hi = float("inf"), 0.0
    for n in range(901):
        vy, vz = shock_vector(kind, arm_angle(kind, mx * n / 900))
        l = math.hypot(vy, vz)
        lo, hi = min(lo, l), max(hi, l)
    return lo, hi


def fold_angle(kind, gear):
    return KINDS[kind]["fold"] * (math.pi / 2) * (1 - ease(gear))


def shrink_px(kind, gear):
    k = KINDS[kind]
    return k["shrink"] * min(1.0, (1 - ease(gear)) / k["shrink_lead"])


def steer_factor(gear):
    """没放到底时前轮回中（真飞机的回中凸轮），放下最后 10% 才放开转向。"""
    return ease((gear - 0.9) / 0.1)


def ext_ok(kind):
    """哪些起落架能加长支柱（前/主/半砖平收/串列/两种大轮；收起前先缩回 0）；尾轮固定。"""
    return kind in ("nose", "main", "flat", "tandem", "nose_big", "main_big")


def pose(kind, gear, door, compression, steer, spin, ext=0.0, bar=0.0, bar_pitch=0.0):
    """ext：支柱加长（格，0..3）；bar：弹射杆放下程度 0..1（只有前起落架）；bar_pitch：机体相对甲板低头角 rad（弹射杆随之修正）。"""
    k = KINDS[kind]
    ext = min(max(ext, 0.0), 3.0) if ext_ok(kind) else 0.0
    fold = k["fold"]
    leg = fold_angle(kind, gear)
    comp = min(max(compression, 0.0), MAX_VIS_COMP * k["travel"]) * PX
    lift = k["lift"]
    piston = 0.0 if lift else min(comp + shrink_px(kind, gear), MAX_VIS_COMP * k["travel"] * PX)
    lower = -ext * PX + ((shrink_px(kind, gear) + comp) if lift else 0.0)  # 侧边多轮：收起/压缩都是整套沿导轨上升
    steer_rot = (-steer * steer_factor(gear)) if kind in STEER_KINDS else 0.0
    hy = hub_y(kind)
    d0 = link_top_y(kind) - (hy + LINK_ABOVE_HUB)
    L = k["link_len"]
    d = max(0.5, d0 - piston)
    beta = math.acos(max(-1.0, min(1.0, d / (2 * L))))
    side = k["link_side"]
    act, rod = 0.0, 0.0
    if fold != 0:
        y, z = _lever_tip(kind, leg)
        vy, vz = y - k["act_y"], z - act_mount_z(kind)
        act = math.atan2(-vz, -vy)
        rod = -(math.hypot(vy, vz) - actuator_range(kind)[0])
    twist = math.radians(k["twist_deg"]) * (1 - ease(gear))
    bogie = -leg if kind == "tandem" else 0.0  # 转向架反转：收放全程保持水平
    lu, ll = -side * beta, side * beta
    arm = shock = shock_rod = 0.0
    if k["arm"] > 0:  # VW-2 摇臂式：活塞位移换成摇臂转角，减震器跟着转、伸缩；没有活塞 / 扭力臂
        arm = arm_angle(kind, piston)
        if k.get("shock"):
            vy, vz = shock_vector(kind, arm)
            shock = math.atan2(-vz, -vy)
            shock_rod = -(math.hypot(vy, vz) - shock_range(kind)[0])
        piston, lu, ll = 0.0, 0.0, 0.0
        spin = spin + arm  # 机轮挂在摇臂上：反转摇臂角，只按滚转转
    return {"leg": leg, "twist": twist, "ext": ext, "lower": lower, "bogie": bogie, "piston": piston, "steer": steer_rot, "wheel": -spin, "door": k["door_dir"] * math.radians(k["door_deg"]) * ease(door),
            "link_upper": lu, "link_lower": ll, "actuator": act, "actuator_rod": rod,
            "arm": arm, "yoke": -arm, "shock": shock, "shock_rod": shock_rod,
            "launch_bar": -lb_seated(bar_pitch, kind) * ease(bar) if kind in LB_KINDS else 0.0}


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


WHEEL_BONES = ("wheel", "wheel_l", "wheel_r", "wheel_1", "wheel_2", "wheel_3", "wheel_4", "wheel_5", "wheel_6")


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
    elif name == "twist":
        ry = p.get("twist", 0.0)
    elif name == "lower":
        pos_y = p.get("lower", 0.0)
    elif name in WHEEL_BONES:
        rx = p["wheel"]
    elif name == "bogie":
        rx = p.get("bogie", 0.0)
    elif name in ("link_upper", "link_lower", "actuator"):
        rx = p[name]
    elif name == "launch_bar":
        rx = p.get("launch_bar", 0.0)
    elif name == "actuator_rod":
        pos_y = p["actuator_rod"]
    elif name in ("arm", "yoke", "shock"):
        rx = p.get(name, 0.0)
    elif name == "shock_rod":
        pos_y = p.get("shock_rod", 0.0)
    return rx, ry, rz, pos_y


def bone_scale_y(name, p):
    """骨骼 Y 缩放（只有加长撑杆 ext 用；0 格时取极小值，画面上等于没有）。"""
    return max(1e-4, p.get("ext", 0.0)) if name == "ext" else 1.0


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
            rz = math.copysign(1.0, b["pivot"][0]) * p["door"]
        piv = b["pivot"]
        w = [v[i] - piv[i] for i in range(3)]
        w[1] *= bone_scale_y(b["name"], p)
        w = _rx(rx, w)
        w = _ry(ry, w)
        w = _rz(rz, w)
        v = [w[0] + piv[0], w[1] + piv[1] + pos_y, w[2] + piv[2]]
    return v


# ---------------- 时序与检查辅助（animcheck.py 用；与 GearSequencer.java 同式） ----------------

def gear_seconds(kind):
    return {"nose": 2.4, "main": 3.0, "tail": 0.0, "flat": 2.6, "tandem": 3.4, "pod": 3.6, "nose_big": 2.4, "main_big": 3.0, "tail_big": 0.0}[kind]


class SeqState:
    def __init__(self, kind="main"):
        k = KINDS[kind]
        self.gear, self.door = 1.0, (1.0 if k["retract"] else 0.0)
        self.comp = k["sag"] * k["travel"]


DOOR_SECONDS = 0.6
EXT_SPEED, EXT_STOW_SPEED = 0.5, 1.5  # WheelTuning.STRUT_EXT_SPEED / STRUT_STOW_SPEED


def ext_step(now, dt, target, want_down, gear):
    """支柱加长（StrutExtender.step 同式）：放下锁定才伸到目标；要收起先快缩回 0。"""
    goal = min(max(target, 0.0), 3.0) if want_down and gear >= 1.0 else 0.0
    d = (EXT_SPEED if want_down else EXT_STOW_SPEED) * dt
    return min(goal, now + d) if goal > now else max(goal, now - d)


def ext_hold_down(now, want_down):
    """StrutExtender.holdDown：加长段没缩完不许折叠。"""
    return want_down or now > 0.0


def seq_step(s, dt, want_down, gear_sec):
    if gear_sec <= 0:
        s.gear, s.door = 1.0, 0.0
        return
    target = 1.0 if want_down else 0.0
    if s.gear != target:
        if s.door < 1:
            s.door = min(1.0, s.door + dt / DOOR_SECONDS)
        else:
            s.gear = min(target, s.gear + dt / gear_sec) if target > s.gear else max(target, s.gear - dt / gear_sec)
    elif target > 0:
        # 放下后舱门保持打开（机轮压缩时会顶进舱里，关门必然穿模）
        s.door = min(1.0, s.door + dt / DOOR_SECONDS)
    else:
        s.door = max(0.0, s.door - dt / DOOR_SECONDS)


EXTEND_SPEED = 1.5  # m/s：显示上减震最快伸长速度（离地时不一帧弹回）
COMPRESS_SPEED = 5.0  # m/s：显示上最快压缩速度（4.5 m/s 下沉着陆也跟得上）


def smooth_toward(x, target, dt):
    """客户端显示平滑（WheelBlockEntityBase.clientTick 同式）：压缩跟得快（每 tick 走一半），伸长限速。"""
    if target < x:
        return max(target, x - EXTEND_SPEED * dt)
    return x + min((target - x) * (1 - 0.5 ** (dt / 0.05)), COMPRESS_SPEED * dt)


def allowed_contacts(kind):
    pairs = [("leg", "piston"), ("leg", "leg_mount"), ("link_upper", "leg"), ("link_upper", "collar"), ("collar", "leg"),
             ("link_lower", "piston"), ("link_lower", "steer"), ("link_upper", "link_lower"), ("actuator", "actuator_rod"),
             ("actuator", "act_mount"), ("actuator_rod", "leg"), ("steer", "piston"), ("door_l", "door_frame"),
             ("door_r", "door_frame"), ("collar", "piston"),  # 活塞杆穿过转向套
             ("leg_mount", "bay"), ("act_mount", "bay"), ("door_frame", "bay"),  # 舱体内部件互相连接
             ("twist", "leg"), ("twist", "piston"), ("link_upper", "twist"),  # 半砖平收：可转下半支柱
             ("ext", "leg"), ("ext", "lower"), ("lower", "leg"), ("lower", "piston"), ("link_upper", "lower"),
             ("collar", "lower"), ("ext", "piston"), ("twist", "ext"),  # 加长撑杆是空心管：活塞杆压缩时可伸进去
             ("lb_mount", "steer"), ("launch_bar", "lb_mount")]  # 弹射杆铰座焊在转向叉上，杆臂绕铰座转
    pairs += [("bogie", "piston"), ("lower", "guide"), ("guide", "bay"),
              ("axle", "piston"), ("axle", "steer"), ("axle", "bogie"), ("axle", "lower")]
    # VW-2 摇臂式：摇臂铰在支柱下端、轮轴在臂端；减震器上端铰在支柱、杆端铰在摇臂；弹射杆吊架挂在轮轴上
    pairs += [("arm", "lower"), ("arm", "steer"), ("axle", "arm"), ("steer", "lower"), ("shock", "lower"), ("shock", "steer"),
              ("shock", "shock_rod"), ("shock_rod", "arm"), ("lb_mount", "axle"), ("lb_mount", "arm"), ("ext", "steer"), ("steer", "leg")]
    for w in WHEEL_BONES:
        pairs += [(w, "axle")]  # 轮子只许套在自己的轮轴上：碰梁 / 叉 / 轴座 / 支柱都算穿模
    return {frozenset(p) for p in pairs}


def max_vertex_step_px(kind, dt):
    """最快的真实动作 = 着陆压缩（5 m/s）；其余机构都更慢（滚转单独不计）。摇臂式轮轴走圆弧：竖直 5 m/s 时
    沿弧速度 = 竖直 / cos θ（θ 取全伸长时的摇臂角，最大）。"""
    k = KINDS[kind]
    arc = 1.0 / math.cos(arm_angle(kind, 0.0)) if k["arm"] > 0 else 1.0
    return (COMPRESS_SPEED * PX * arc + 4.0) * dt


def required_joints(kind):
    """真实机构里必须一直连着的部件对（animcheck 逐帧核对）。"""
    j = [("leg", "leg_mount"), ("piston", "leg")]
    if kind in ("nose", "main"):
        j = [("leg", "leg_mount"), ("ext", "leg"), ("lower", "ext"), ("piston", "lower")]
    if kind == "main":
        j += [("link_upper", "lower"), ("link_lower", "piston"), ("link_upper", "link_lower"),
              ("axle", "piston"), ("wheel_l", "axle"), ("wheel_r", "axle")]
    if kind == "nose":
        j += [("collar", "lower"), ("link_upper", "collar"), ("link_lower", "steer"), ("link_upper", "link_lower"),
              ("steer", "piston"), ("axle", "steer"), ("wheel_l", "axle"), ("wheel_r", "axle"),
              ("lb_mount", "steer"), ("launch_bar", "lb_mount")]
    if kind == "tail":
        j += [("steer", "piston"), ("axle", "steer"), ("wheel", "axle")]
    if kind == "tandem":
        j = [("leg", "leg_mount"), ("ext", "leg"), ("lower", "ext"), ("piston", "lower"), ("bogie", "piston"),
             ("axle", "bogie"), ("wheel_1", "axle"), ("wheel_2", "axle")]
    if kind == "pod":
        j = [("lower", "guide"), ("axle", "lower")] + [(f"wheel_{n}", "axle") for n in range(1, 7)]
    if kind == "flat":
        j = [("leg", "leg_mount"), ("ext", "leg"), ("twist", "ext"), ("piston", "twist"), ("link_upper", "twist"), ("link_lower", "piston"),
             ("link_upper", "link_lower"), ("axle", "piston"), ("wheel_l", "axle"), ("wheel_r", "axle")]
    if kind == "nose_big":
        j = [("leg", "leg_mount"), ("ext", "leg"), ("lower", "ext"), ("steer", "lower"), ("arm", "steer"), ("axle", "arm"),
             ("wheel_l", "axle"), ("wheel_r", "axle"), ("lb_mount", "axle"), ("launch_bar", "lb_mount")]
    if kind == "main_big":
        j = [("leg", "leg_mount"), ("ext", "leg"), ("lower", "ext"), ("arm", "lower"), ("axle", "arm"), ("wheel", "axle"),
             ("shock", "lower"), ("shock", "shock_rod"), ("shock_rod", "arm")]
    if kind == "tail_big":
        j = [("leg", "leg_mount"), ("steer", "leg"), ("arm", "steer"), ("axle", "arm"), ("wheel", "axle"),
             ("shock", "steer"), ("shock", "shock_rod"), ("shock_rod", "arm")]
    if KINDS[kind]["fold"] != 0:
        j += [("actuator", "act_mount"), ("actuator", "actuator_rod"), ("actuator_rod", "leg")]
    if KINDS[kind]["retract"]:
        j += [("door_l", "door_frame"), ("door_r", "door_frame")]
    return j
