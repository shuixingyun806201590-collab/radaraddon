"""TR-1 履带原创几何（轻型 / 重型，R1 仿 M1 艾布拉姆斯），模型空间、像素单位。

坐标：原点 = 方块底面中心，y 向上，车头 = −Z，外侧 = +X（按右侧履带做；左侧由渲染器绕 Y 转 180°，姿态里 z 取反）；16 px = 1 格。
- 模块式：一格一个接地点；同朝向同侧排成一排连成一条履带。格的种类（按车头方向，与左右无关）：
  中间格 = 双负重轮 + 下段 / 上段履带板；**车头那一格 = 抬高的诱导轮**，**车尾那一格 = 抬高的带齿主动轮**（艾布拉姆斯后驱），
  两端的履带从下段斜着包上去；单独一格 = 主动轮外包一整圈履带。
- 静态方块模型（区块渲染）：内侧安装板（内侧面画传动轴孔）+ 外侧装甲侧裙 + 顶上挡泥板；侧裙盖住上段履带和负重轮上半，
  车头格的侧裙前下角斜切、车尾格的侧裙只留前面一截（露出主动轮）。
- 活动件（GeckoLib，骨骼名是代码契约，见 client.TrackRenderer / vehicle.wheel.TrackPose）：
  road（双负重轮 + 轮毂贴花 + 轮轴，posY = 减震，按地速滚转）、idler（诱导轮，静止位在 z −16，posZ +16 放到本格）、
  sprocket（主动轮 + 齿，静止位在 z +16，posZ −16；单独一格还要 posY）、link0..N−1（履带板池：每块按本格的履带路径放到
  弧长位置，posY / posZ 相对静止位 + rotX = 切线角）。
- 履带路径（右侧坐标，前进时履带沿路径方向走）：中间格下段 +z、上段 −z；车头格从上段入口绕诱导轮前沿下到斜段、出口在下段格界；
  车尾格从下段格界入口斜上主动轮、绕后沿上去、上段出口。下段相位在每个格界连续（各格同一个 p），上段格界藏在侧裙后面。
- 物理尺寸来自 WheelKind.TRACK_*（接地半径、主动轮半径、行程、下沉比例、挂点）与 CarTireMount，测试核对。
"""
import math

PX = 16.0
HUB_Y = 2.0        # 静载负重轮心高（方块底上 2 px）
TEX = 64           # 贴图边长（R2：每模型像素 1 个贴图像素，同 MC / 迷彩面包现代战争模组的密度）
DENS = 1.0
ZF_DISC = 0.04     # 多边形各块侧面逐块错开
LINK_PITCH = 4.0
P0 = 2.0           # 行驶距离 0 时下段履带板中心 z = −6, −2, 2, 6
SHOE_HALF = 1.6    # 履带板半长（节距 4，缝 0.8）
CONN = (1.25, 2.75, 0.5)   # 端连接器：z 范围（跨到下一块）、伸出履带边 px
AXLE_R = 1.0
GAP = 0.75         # 双轮中间缝半宽（导向齿走这里）
HORN_HALF = 0.6
SKIRT = (6.0, 8.0, 3.0)    # 侧裙 x 范围、下沿 y
FENDER_Y = 15.0
REST_Z = 16.0      # 诱导轮 / 主动轮静止位离本格中心
TOP_HIDE = 4.0     # 端格上段离格界这么近的履带板不画（侧裙盖住）

KINDS = {
    "light": {"id": "track_l", "block": "track_light", "radius": 7.0 / 16, "travel": 0.30, "sag": 0.35, "lat_grip": 0.6,
              "belt": 2.0, "x0": -3.0, "x1": 5.0, "plate": -4.0, "top_y": 11.0, "idler_rho": 6.0, "teeth": 10,
              "horn": 1.5, "tooth": 1.4, "item_scale": 0.9},
    "heavy": {"id": "track_h", "block": "track_heavy", "radius": 10.0 / 16, "travel": 0.40, "sag": 0.35, "lat_grip": 0.6,
              "belt": 3.0, "x0": -5.0, "x1": 5.0, "plate": -6.0, "top_y": 12.7, "idler_rho": 8.5, "teeth": 14,
              "horn": 2.0, "tooth": 1.8, "item_scale": 0.66},
}
MID, FRONT_END, REAR_END, SINGLE = 0, 1, 2, 3
FACES = ("north", "south", "east", "west", "up", "down")


# ---------------- 尺寸 ----------------

def r_px(kind):
    return KINDS[kind]["radius"] * PX


def belt(kind):
    return KINDS[kind]["belt"]


def road_r(kind):
    """负重轮半径 px（16 边形外接圆，转到哪都不压进履带板）。"""
    return r_px(kind) - belt(kind)


def x_c(kind):
    k = KINDS[kind]
    return (k["x0"] + k["x1"]) / 2.0


def anchor_side(kind):
    return x_c(kind) / PX


def anchor_y(kind):
    k = KINDS[kind]
    return HUB_Y / PX + k["travel"] * (1.0 - k["sag"])


def static_comp(kind):
    k = KINDS[kind]
    return k["sag"] * k["travel"]


def y_b0(kind):
    """下段履带中心线（静载）。"""
    return HUB_Y - r_px(kind) + belt(kind) / 2.0


def sprocket_rho(kind):
    """主动轮节圆（履带中心线）半径 px：齿数 × 节距 / 2π（一圈正好整数块履带板）。= WheelKind.driveRadius × 16。"""
    return KINDS[kind]["teeth"] * LINK_PITCH / (2.0 * math.pi)


def drive_radius(kind):
    return sprocket_rho(kind) / PX


def idler_y(kind):
    k = KINDS[kind]
    return k["top_y"] - k["idler_rho"]


def sprocket_y(kind):
    return KINDS[kind]["top_y"] - sprocket_rho(kind)


def discs(kind):
    """双轮两片的 x 范围（内片、外片），中间留导向齿的缝。"""
    k = KINDS[kind]
    c = x_c(kind)
    return (k["x0"] + 0.5, c - GAP), (c + GAP, k["x1"] - 0.5)


def susp_max(kind):
    """减震画面上限 px：0.75 行程，且负重轮顶不碰上段履带（重型压到最底那 0.4 px 画面不再上移）。"""
    k = KINDS[kind]
    return min((0.75 * k["travel"] - static_comp(kind)) * PX, k["top_y"] - belt(kind) / 2.0 - road_r(kind) - HUB_Y - 0.05)


def susp_px(kind, compression):
    sc = static_comp(kind)
    return max(-sc * PX, min(susp_max(kind), (compression - sc) * PX))


# ---------------- 履带路径与姿态（vehicle/wheel/TrackPose.java 同式） ----------------

def cell_type(front, back):
    """front / back：前 / 后一格是同一条履带（方块状态 front / back）。"""
    if front and back:
        return MID
    if back:
        return FRONT_END
    if front:
        return REAR_END
    return SINGLE


def _arc_point(cy, rho, th):
    """(y, z, 切线 ty, tz)：圆心 (cy, z 0)，角 th 从 +z 量向 +y，沿角增大方向走。"""
    return cy + rho * math.sin(th), rho * math.cos(th), math.cos(th), -math.sin(th)


def _end_path(kind, ctype, u):
    """端格路径：车头（诱导轮）上段入口 (y_t, 8) → −z 到轮顶 → 绕前沿（角 90° 增到 θT）→ 直线到下段出口 B (y_b, 8)；
    车尾（主动轮）下段入口 B (y_b, −8) → 直线到切点 → 绕后沿（角 θT 增到 90°）→ −z 到上段出口 (y_t, −8)。"""
    k = KINDS[kind]
    front = ctype == FRONT_END
    rho = k["idler_rho"] if front else sprocket_rho(kind)
    cy = idler_y(kind) if front else sprocket_y(kind)
    by, bz = y_b0(kind) + u, (8.0 if front else -8.0)
    dz, dy = bz, by - cy
    dist = math.sqrt(dz * dz + dy * dy)
    beta = math.atan2(dy, dz)
    gam = math.acos(rho / dist)
    tan_len = math.sqrt(dist * dist - rho * rho)
    if front:
        th = beta - gam
        while th < math.pi / 2:
            th += 2.0 * math.pi
        return {"front": True, "yt": k["top_y"], "cy": cy, "rho": rho, "th0": math.pi / 2, "th1": th, "by": by, "bz": bz,
                "l": (8.0, rho * (th - math.pi / 2), tan_len)}
    th = beta + gam
    while th > math.pi / 2:
        th -= 2.0 * math.pi
    return {"front": False, "yt": k["top_y"], "cy": cy, "rho": rho, "th0": th, "th1": math.pi / 2, "by": by, "bz": bz,
            "l": (tan_len, rho * (math.pi / 2 - th), 8.0)}


def _path_point(path, s):
    """路径弧长 s 处的 (y, z, ty, tz)。"""
    l1, l2, l3 = path["l"]
    if path["front"]:
        if s < l1:
            return path["yt"], 8.0 - s, 0.0, -1.0
        if s < l1 + l2:
            return _arc_point(path["cy"], path["rho"], path["th0"] + (s - l1) / path["rho"])
        y0, z0, _, _ = _arc_point(path["cy"], path["rho"], path["th1"])
        ty, tz = (path["by"] - y0) / l3, (path["bz"] - z0) / l3
        f = s - l1 - l2
        return y0 + ty * f, z0 + tz * f, ty, tz
    if s < l1:
        y1, z1, _, _ = _arc_point(path["cy"], path["rho"], path["th0"])
        ty, tz = (y1 - path["by"]) / l1, (z1 - path["bz"]) / l1
        return path["by"] + ty * s, path["bz"] + tz * s, ty, tz
    if s < l1 + l2:
        return _arc_point(path["cy"], path["rho"], path["th0"] + (s - l1) / path["rho"])
    return path["yt"], -(s - l1 - l2), 0.0, -1.0


def link_angle(ty, tz):
    """履带板 rotX：本地 +z → 切线、本地 −y（外表面）→ 外法线 (−tz, ty)。"""
    return math.atan2(-ty, tz)


def link_pool(kind):
    """每格履带板骨骼数（各种格、各档压缩下最多要的块数；test_track_assets 核对够用）。"""
    return 14 if kind == "heavy" else 11


def link_rest(kind, i):
    """第 i 块静止位 (y, z)：下段一排（0..3 在本格，其余向两边排开）。"""
    if i < 4:
        z = -6.0 + 4.0 * i
    else:
        j = i - 4
        z = (10.0 + 4.0 * (j // 2)) * (1 if j % 2 == 0 else -1)
    return y_b0(kind), z


def links(kind, ctype, u, d):
    """[(y, z, rotX)]（右侧坐标）。d：行驶距离 m（前进为正）；u：减震 px。"""
    k = KINDS[kind]
    p = math.fmod(P0 + d * PX, LINK_PITCH)
    if p < 0:
        p += LINK_PITCH
    yb = y_b0(kind) + u
    out = []
    if ctype == MID:
        for i in range(4):
            out.append((yb, -8.0 + p + LINK_PITCH * i, 0.0))
        for i in range(4):
            out.append((k["top_y"], 8.0 - p - LINK_PITCH * i, math.pi))
        return out
    if ctype == SINGLE:
        rho = sprocket_rho(kind)
        cy = single_centre(kind, u)
        for m in range(k["teeth"]):
            y, z, ty, tz = _arc_point(cy, rho, -math.pi / 2 + (p + LINK_PITCH * m) / rho)
            out.append((y, z, link_angle(ty, tz)))
        return out
    path = _end_path(kind, ctype, u)
    total = sum(path["l"])
    s = (total - (LINK_PITCH - p)) if ctype == FRONT_END else p
    step = -LINK_PITCH if ctype == FRONT_END else LINK_PITCH
    l1, l2, _ = path["l"]
    while 0.0 < s < total or (ctype != FRONT_END and s == 0.0):
        y, z, ty, tz = _path_point(path, s)
        # 上段离格界 4 px 以内的不画：那里是隔壁中间格上段履带板的位置（上段相位各格不连续，接缝藏在侧裙后面）
        top = s < l1 if ctype == FRONT_END else s >= l1 + l2
        if not (top and abs(z) >= 8.0 - TOP_HIDE):
            out.append((y, z, link_angle(ty, tz)))
        s += step
    return out


def single_centre(kind, u):
    """单独一格：主动轮外包一圈，圈底贴地（随减震），圈顶不碰挡泥板（压到底时整圈封顶）。"""
    rho = sprocket_rho(kind)
    return min(y_b0(kind) + u + rho, FENDER_Y - 0.8 - belt(kind) / 2.0 - rho)


def pose(kind, compression, distance, right=True, front=True, back=True):
    """渲染器同式：各骨骼 (posY, posZ, rotX, 显示)。"""
    k = KINDS[kind]
    ctype = cell_type(front, back)
    u = susp_px(kind, compression)
    sign = -1.0 if right else 1.0
    mz = 1.0 if right else -1.0
    d16 = distance * PX
    p = {"type": ctype, "u": u,
         "road": (u, 0.0, sign * d16 / road_r(kind), ctype == MID),
         "idler": (0.0, REST_Z, sign * d16 / (k["idler_rho"] - belt(kind) / 2.0), ctype == FRONT_END),
         "sprocket": ((single_centre(kind, u) - sprocket_y(kind)) if ctype == SINGLE else 0.0, -REST_Z,
                      sign * d16 / sprocket_rho(kind), ctype in (REAR_END, SINGLE))}
    lk = links(kind, ctype, u, distance)
    for i in range(link_pool(kind)):
        ry, rz = link_rest(kind, i)
        if i < len(lk):
            y, z, a = lk[i]
            p[f"link{i}"] = (y - ry, mz * z - rz, mz * a, True)
        else:
            p[f"link{i}"] = (0.0, 0.0, 0.0, False)
    return p


def bone_xform(name, p):
    """(rx, posY, posZ)：GeckoLib 骨骼约定（模型空间右手）。"""
    v = p.get(name)
    if isinstance(v, tuple):
        return v[2], v[0], v[1]
    return 0.0, 0.0, 0.0


def bone_visible(name, p):
    v = p.get(name)
    return v[3] if isinstance(v, tuple) else True


# ---------------- 模型 ----------------

def mats(all=None, **kw):
    m = {f: all for f in FACES}
    for key, v in kw.items():
        if key == "ends":
            for f in ("up", "down"):
                m[f] = v
        elif key == "z":
            m["north"] = m["south"] = v
        else:
            m[key] = v
    return m


class Model:
    def __init__(self, kind):
        self.kind = kind
        self.bones = []
        self.cubes = []

    def bone(self, name, parent, pivot):
        self.bones.append({"name": name, "parent": parent, "pivot": [float(v) for v in pivot]})

    def box(self, bone, lo, hi, m, rot=None, pivot=None, part=None, uvmode="tile", diam=None, item=False):
        """uvmode：tile（从材质区域中间截取，每 px 4 贴图像素）/ disc（东西面按整张圆图铺，圆图直径 = diam px）/ decal（整张贴满）。
        item = True：物品模型也画这一块（只能绕 X 转 0 / ±22.5 / ±45）。"""
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": [float(v) for v in pivot] if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "part": part or bone, "uvmode": uvmode, "diam": diam, "item": item})


def polygon(mdl, bone, cy, cz, circ, x0, x1, side_mat, tread_mat, part, item=False, sides=8):
    """正多边形（外接圆 circ，中心 (·, cy, cz)）：sides/2 块过中心的长方块，第 k 块转 180°k/(sides/2)（q = 1 的块横放 + ψ）。
    东西面和沿长边两面用 disc 贴法；两端是胎面。ZF-1：第 k 块两侧各缩 k × ZF_DISC。R2 默认 8 边形（粗块风格）。"""
    ins = circ * math.cos(math.pi / sides)
    e = 2 * ins * math.tan(math.pi / sides)
    cx = (x0 + x1) / 2.0
    for k in range(sides // 2):
        phi = 180.0 * k / (sides // 2)
        q = int(round(phi / 90.0)) % 2
        psi = phi - 90.0 * round(phi / 90.0)
        dd = k * ZF_DISC
        if q == 0:
            lo, hi = [x0 + dd, cy - ins, cz - e / 2], [x1 - dd, cy + ins, cz + e / 2]
            m = mats(side_mat, ends=tread_mat)
        else:
            lo, hi = [x0 + dd, cy - e / 2, cz - ins], [x1 - dd, cy + e / 2, cz + ins]
            m = mats(side_mat, z=tread_mat)
        mdl.box(bone, lo, hi, m, rot=(psi, 0, 0) if psi else None, pivot=[cx, cy, cz] if psi else None,
                part=part, uvmode="disc", diam=2 * circ, item=item)


def hub_cap(mdl, bone, x0, cy, cz, h, mat, cx, item=False):
    """八角轮毂盖：方块 + 转 45° 的方块（后一块薄 0.05，外表面不共面），凸出外片 0.75 px。"""
    mdl.box(bone, [x0, cy - h, cz - h], [x0 + 0.75, cy + h, cz + h], mats(mat), part="hub", item=item)
    mdl.box(bone, [x0, cy - h, cz - h], [x0 + 0.7, cy + h, cz + h], mats(mat), rot=(45.0, 0, 0), pivot=[cx, cy, cz],
            part="hub", item=item)


def dual_wheel(mdl, bone, kind, cy, cz, circ, rim_mat, hub_mat, part, item=False):
    """双轮（R2 叠层风格）：两片黑胶 8 边形 + 外片外侧凸 0.3 px 的沙色轮盘 8 边形（外接圆 0.74）+ 八角轮毂盖 + 轮轴。纯色面，不画同心圈。"""
    k = KINDS[kind]
    (a0, a1), (b0, b1) = discs(kind)
    polygon(mdl, bone, cy, cz, circ, a0, a1, "rubber_flat", "rubber", part, item)
    polygon(mdl, bone, cy, cz, circ, b0, b1, "rubber_flat", "rubber", part, item)
    polygon(mdl, bone, cy, cz, 0.74 * circ, b1 - 0.1, b1 + 0.3, rim_mat, rim_mat, "rim", item)
    hub_cap(mdl, bone, b1 + 0.2, cy, cz, 0.3 * circ, hub_mat, x_c(kind), item)
    mdl.box(bone, [k["plate"] - 1.0, cy - AXLE_R, cz - AXLE_R], [x_c(kind), cy + AXLE_R, cz + AXLE_R], mats("axle"),
            part="axle", item=item)


def build(kind):
    k = KINDS[kind]
    m = Model(kind)
    cx = x_c(kind)
    b = belt(kind)
    s = kind[0]
    m.bone("root", None, [0, 0, 0])
    m.bone("road", "root", [cx, HUB_Y, 0])
    m.bone("idler", "root", [cx, idler_y(kind), -REST_Z])
    m.bone("sprocket", "root", [cx, sprocket_y(kind), REST_Z])
    for i in range(link_pool(kind)):
        ry, rz = link_rest(kind, i)
        m.bone(f"link{i}", "root", [cx, ry, rz])

    # 负重轮：双片 16 边形（外接圆 = 负重轮半径），胶圈 + 碟形轮毂画在侧面圆图上，外片外侧贴轮毂螺栓贴花
    dual_wheel(m, "road", kind, HUB_Y, 0.0, road_r(kind), "rim_road", "hub", "road", item=True)
    # 诱导轮：外接圆比履带内表面小 0.05，抬高
    dual_wheel(m, "idler", kind, idler_y(kind), -REST_Z, k["idler_rho"] - b / 2 - 0.05, "rim_idler", "hub_dark", "idler")
    # 主动轮：双片齿盘（根圆 16 边形 + 每片 teeth 个齿，齿尖不碰履带板）+ 轮毂贴花
    rho = sprocket_rho(kind)
    tip = rho - b / 2 - 0.05
    root = tip - k["tooth"]
    sy = sprocket_y(kind)
    (a0, a1), (b0_, b1_) = discs(kind)
    polygon(m, "sprocket", sy, REST_Z, root, a0, a1, "spr_root", "steel", "sprocket")
    polygon(m, "sprocket", sy, REST_Z, root, b0_, b1_, "spr_root", "steel", "sprocket")
    tw = 2.0 * rho * math.sin(math.pi / k["teeth"]) * 0.45
    for x0d, x1d in ((a0, a1), (b0_, b1_)):
        for t in range(k["teeth"]):
            m.box("sprocket", [x0d + 0.3, sy + root - 0.3, REST_Z - tw / 2], [x1d - 0.3, sy + tip, REST_Z + tw / 2],
                  mats("tooth"), rot=(360.0 * t / k["teeth"], 0, 0), pivot=[cx, sy, REST_Z], part="tooth")
    hub_cap(m, "sprocket", b1_ - 0.1, sy, REST_Z, 0.55 * root, "hub_dark", cx)
    m.box("sprocket", [k["plate"] - 1.0, sy - AXLE_R, REST_Z - AXLE_R], [cx, sy + AXLE_R, REST_Z + AXLE_R], mats("axle"),
          part="axle")
    # 履带板：板（外表面胶垫）+ 两侧端连接器（跨到下一块）+ 内侧导向齿；本地朝向 = 下段（外表面朝 −y）
    c0, c1, co = CONN
    for i in range(link_pool(kind)):
        ry, rz = link_rest(kind, i)
        bone = f"link{i}"
        item = i < 4
        m.box(bone, [k["x0"], ry - b / 2, rz - SHOE_HALF], [k["x1"], ry + b / 2, rz + SHOE_HALF],
              mats("shoe_side", up="shoe_in", down="pad"), part="link", item=item)
        for xa, xb in ((k["x0"] - co, k["x0"] - 0.02), (k["x1"] + 0.02, k["x1"] + co)):
            m.box(bone, [xa, ry - b / 2 - 0.25, rz + c0], [xb, ry + b / 2 + 0.25, rz + c1], mats("conn"), part="conn", item=item)
        m.box(bone, [cx - HORN_HALF, ry + b / 2, rz - 1.0], [cx + HORN_HALF, ry + b / 2 + k["horn"], rz + 1.0], mats("horn"),
              part="horn", item=item)
    return m


# ---------------- 静态方块模型（安装板 / 侧裙 / 挡泥板；右侧坐标，左侧 z 镜像） ----------------

BLOCK_VARIANTS = ("mid", "front", "rear", "single")


def statics(kind, variant, mirror=False):
    """[{"from","to","faces": {面: 材质}, "rot": 绕 X 角度, "origin", "part"}]（模型坐标）。"""
    k = KINDS[kind]
    p = k["plate"]
    sx0, sx1, sy0 = SKIRT
    els = []

    def el(lo, hi, faces, part, rot=0.0, origin=None):
        els.append({"from": list(lo), "to": list(hi), "faces": faces, "part": part, "rot": rot,
                    "origin": origin or [(lo[i] + hi[i]) / 2 for i in range(3)]})

    # 安装板：内侧面画轴孔（Create 传动杆从这里进来）
    el([-8, 0, -8], [p, 16, 8], {"west": "plate_in", "east": "plate_out", "up": "tan_top", "down": "tan_dark",
                                  "north": "tan_edge", "south": "tan_edge"}, "casing")
    # 挡泥板兼侧裙顶边：从安装板一直盖到方块外侧（比侧裙面凸 0.5 px，叠层感）
    fz0 = -9.0 if variant in ("front", "single") else -8.0
    el([p, FENDER_Y, fz0], [sx1, 16, 8], {"up": "fender", "east": "rail", "down": "tan_dark", "north": "tan_edge", "south": "tan_edge"},
       "casing")
    pan = {"east": "skirt", "west": "tan_dark", "down": "tan_edge", "north": "tan_edge", "south": "tan_edge"}
    lip = {"east": "lip", "west": "tan_dark", "up": "tan_top", "down": "tan_dark", "north": "tan_edge", "south": "tan_edge"}
    px1 = sx1 - 0.5   # 侧裙面
    if variant == "mid":
        el([sx0, sy0 + 1, -8], [px1, FENDER_Y, 8], dict(pan), "skirt")
        el([sx0, sy0, -8], [sx1 - 0.25, sy0 + 1, 8], dict(lip), "skirt")
    elif variant == "rear":
        el([sx0, sy0 + 1, -8], [px1, FENDER_Y, -8.0 + TOP_HIDE], dict(pan), "skirt")
        el([sx0, sy0, -8], [sx1 - 0.25, sy0 + 1, -8.0 + TOP_HIDE], dict(lip), "skirt")
    else:
        el([sx0, 8, -9], [px1, FENDER_Y, 8.0 if variant == "front" else -6.0], dict(pan), "skirt")
        if variant == "front":
            el([sx0, sy0 + 1, -3], [px1, 8, 8], {f: v for f, v in pan.items()}, "skirt")
            el([sx0, sy0, -3], [sx1 - 0.25, sy0 + 1, 8], dict(lip), "skirt")
            # 前下角斜切：45° 斜板（斜边 (z −3, y 3) — (z −8, y 8)），比侧裙面薄 0.05 不与它共面
            h = 5.0 * math.sqrt(2.0)
            mz, my = -5.5, 5.5
            el([sx0 + 0.05, my, mz - h / 2], [px1 - 0.05, my + h / 2, mz + h / 2],
               {"east": "skirt", "west": "tan_dark", "down": "lip"}, "skirt", rot=45.0, origin=[(sx0 + px1) / 2, my, mz])
    if mirror:
        swap = {"north": "south", "south": "north"}
        for e in els:
            lo, hi = e["from"], e["to"]
            e["from"], e["to"] = [lo[0], lo[1], -hi[2]], [hi[0], hi[1], -lo[2]]
            e["faces"] = {swap.get(f, f): v for f, v in e["faces"].items()}
            e["origin"] = [e["origin"][0], e["origin"][1], -e["origin"][2]]
            e["rot"] = -e["rot"]
    return els


def static_boxes(kind, variant, mirror=False):
    """检查用：方块模型元素 → 立方体（与 Model.cubes 同格式，骨骼 root）。"""
    out = []
    for e in statics(kind, variant, mirror):
        lo, hi = e["from"], e["to"]
        out.append({"bone": "root", "min": [float(v) for v in lo], "size": [float(hi[i] - lo[i]) for i in range(3)],
                    "mats": None, "rot": [e["rot"], 0.0, 0.0], "pivot": [float(v) for v in e["origin"]],
                    "part": e["part"], "faces": set(e["faces"])})
    return out


def variant_of(ctype):
    return {MID: "mid", FRONT_END: "front", REAR_END: "rear", SINGLE: "single"}[ctype]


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
    bones = {b["name"]: b for b in mdl.bones}
    out = {}

    def get(name):
        if name in out:
            return out[name]
        b = bones[name]
        rx, py, pz = bone_xform(name, p)
        R = _rx(rx)
        piv = b["pivot"]
        rp = mv(R, piv)
        t = (piv[0] - rp[0], piv[1] - rp[1] + py, piv[2] - rp[2] + pz)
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


def obbs(cubes, frames, shift=(0.0, 0.0, 0.0)):
    res = []
    for i, c in enumerate(cubes):
        R, t = frames[c["bone"]]
        CR = mm(_rz(math.radians(c["rot"][2])), mm(_ry(math.radians(c["rot"][1])), _rx(math.radians(c["rot"][0]))))
        ctr = [c["min"][j] + c["size"][j] / 2 for j in range(3)]
        cp = c["pivot"]
        local = mv(CR, [ctr[j] - cp[j] for j in range(3)])
        local = [local[j] + cp[j] for j in range(3)]
        centre = tuple(mv(R, local)[j] + t[j] + shift[j] for j in range(3))
        RR = mm(R, CR)
        cols = [tuple(RR[r][col] for r in range(3)) for col in range(3)]
        norms = [math.sqrt(sum(x * x for x in cvec)) for cvec in cols]
        axes = tuple(tuple(x / max(n, 1e-12) for x in cvec) for cvec, n in zip(cols, norms))
        half = tuple(c["size"][j] / 2 * norms[j] for j in range(3))
        res.append((i, centre, axes, half))
    return res


# 允许相交：轮轴插进安装板
ALLOWED = {frozenset(("axle", "casing"))}
