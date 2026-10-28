"""TR-1 履带原创几何（轻型 / 重型），MC 模型空间、像素单位。

坐标：原点 = 方块底面中心，y 向上，车头 = −Z，外侧 = +X（按右侧履带做；左侧由渲染器绕 Y 转 180°）；16 px = 1 格。
- 模块式：一格 = 一个负重轮；同朝向同侧排成一排就连成一条履带。中间格画负重轮 + 上下各 4 块履带板；端格不画负重轮，
  画端轮（主动轮 / 诱导轮），端轮外圈就是包过去的履带（侧面圆图外圈画成履带、多边形的端面贴履带板），外半边的履带板藏起来。
- 静态内侧安装板（方块模型，区块渲染）：Create 齿轮箱同款外形（上下 2 px 安山机壳板 + 内缩 0.95 px 的芯），内侧面
  `create:block/gearbox` 轴孔；Create 原版半截轴从内侧面画到板里 1 px（渲染器沿轴向缩放，不伸出板外碰负重轮）。
- 活动件（GeckoLib，骨骼名是代码契约，见 client.TrackRenderer / vehicle.wheel.TrackPose）：
  susp（整套随减震上下）→ road（负重轮 8 边形 + 轮毂 + 轮轴，按地速 / 负重轮半径滚转）、endw（端轮 16 边形 + 轮毂 + 轮轴，
  按地速 / 主动轮半径滚转，端格才显示，posZ = 端轮外移）、link_b0..3 / link_t0..3（下 / 上履带板，整段移 ±(行驶距离 mod 4 px)，每块中心回绕到本格内）。
- 物理尺寸来自 WheelKind.TRACK_*（接地半径、主动轮半径、行程、下沉比例、挂点）与 CarTireMount，测试核对。
"""
import math

PX = 16.0
HUB_Y = 2.0        # 静载负重轮心高（方块底上 2 px）
# ZF-1：同一平面上朝向相同、互相重叠又露在外面的面会闪
ZF_DISC = 0.04     # 多边形各块侧面逐块错开
END_IN = 0.06      # 端轮两侧比履带板缩进（履带板滑进端轮时侧面不共面）
END_ZF = 0.1       # 端轮内切圆比履带外表面小（顶 / 底平边不与履带板外表面共面）
LINK_PITCH, LINK_LEN, LINKS = 4.0, 3.0, 4
CORE_IN = 0.95     # 安装板芯内缩（同 Create 齿轮箱）
AXLE_R = 1.0
ROAD_IN = 1.0      # 负重轮两侧比履带缩进
HUB_T, HUB_K = 0.75, 0.2   # 外侧方形轮毂：凸出 HUB_T px，半边长 = HUB_K × 半径

# 与 vehicle/wheel/WheelKind.java（TRACK_*）、TrackPose 一致（tools/ai/test_track_assets.py 核对）
#   radius：接地半径（负重轮 + 履带板）；drive_radius：主动轮半径（= 端轮外圈 = 履带外表面）；belt：履带板厚 px；
#   x0 / x1：履带宽度 px（中线 = anchorSide × 16）；plate：安装板外侧面 x；end_offset：端格端轮中心外移 px
KINDS = {
    "light": {"id": "track_l", "block": "track_light", "radius": 7.0 / 16, "drive_radius": 8.5 / 16, "travel": 0.30, "sag": 0.35,
              "lat_grip": 0.6, "belt": 2.0, "x0": 0.0, "x1": 8.0, "plate": -1.0, "end_offset": 0.0,
              "road": "road_l", "end": "end_l", "item_scale": 0.8},
    "heavy": {"id": "track_h", "block": "track_heavy", "radius": 10.0 / 16, "drive_radius": 12.0 / 16, "travel": 0.40, "sag": 0.35,
              "lat_grip": 0.6, "belt": 3.0, "x0": -2.0, "x1": 8.0, "plate": -3.0, "end_offset": 4.0,
              "road": "road_h", "end": "end_h", "item_scale": 0.62},
}

# 贴图 64×64：材质 → (u, v, w, h) 贴图像素区域。侧面圆图按轮径画（端轮 24 / 17，负重轮 14 / 10 px），其余材质从区域中间截取
TEX = 64
TILES = {
    "end_h": (0, 0, 24, 24), "end_l": (24, 0, 17, 17), "road_h": (41, 0, 14, 14), "road_l": (41, 14, 10, 10),
    "wrap": (0, 24, 16, 16), "grouser": (16, 24, 16, 16), "link_in": (32, 24, 16, 16), "link_side": (48, 24, 16, 16),
    "rtread": (0, 40, 16, 16), "hub": (16, 40, 16, 16), "axle": (32, 40, 16, 16),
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

    def box(self, bone, lo, hi, m, rot=None, pivot=None, part=None, uvmode="tile", diam=None, tread=("rtread", "wrap")):
        """uvmode "disc"：除 tread 材质外的面按整张圆图铺（圆图直径 = diam px），其余同 tile（从材质区域中间截取）。"""
        size = [hi[i] - lo[i] for i in range(3)]
        assert all(s > 0 for s in size), (bone, lo, hi)
        self.cubes.append({"bone": bone, "min": [float(v) for v in lo], "size": [float(s) for s in size],
                           "mats": m, "rot": list(rot) if rot else [0.0, 0.0, 0.0],
                           "pivot": [float(v) for v in pivot] if pivot else [(lo[i] + hi[i]) / 2 for i in range(3)],
                           "part": part or bone, "uvmode": uvmode, "diam": diam, "tread": tread})


# ---------------- 尺寸 ----------------

def r_px(kind):
    """接地半径 px（负重轮 + 履带板）。"""
    return KINDS[kind]["radius"] * PX


def belt(kind):
    return KINDS[kind]["belt"]


def road_r(kind):
    """负重轮半径 px（= TrackPose.roadRadius × 16）：8 边形外接圆，转到哪个角度都不压进下履带板。"""
    return r_px(kind) - belt(kind)


def end_r(kind):
    """端轮外圈半径 px = 主动轮半径（履带外表面）。"""
    return KINDS[kind]["drive_radius"] * PX


def x_c(kind):
    k = KINDS[kind]
    return (k["x0"] + k["x1"]) / 2.0


def anchor_side(kind):
    return x_c(kind) / PX


def anchor_y(kind):
    """挂点高（格）：静载负重轮心在方块底上 HUB_Y px → HUB_Y/16 + 行程 × (1 − 下沉比例)。"""
    k = KINDS[kind]
    return HUB_Y / PX + k["travel"] * (1.0 - k["sag"])


def static_comp(kind):
    k = KINDS[kind]
    return k["sag"] * k["travel"]


def end_y(kind):
    """端轮中心高：端轮外圈底 = 履带底（静载 = 物理接地点）。"""
    return HUB_Y - r_px(kind) + end_r(kind)


def bottom_run(kind):
    y0 = HUB_Y - r_px(kind)
    return y0, y0 + belt(kind)


def top_run(kind):
    y1 = end_y(kind) + end_r(kind)
    return y1 - belt(kind), y1


def link_z(i):
    """第 i 块履带板静止时的 z 范围。"""
    z0 = -8.0 + LINK_PITCH * i
    return z0, z0 + LINK_LEN


def link_offset(i, shift):
    """第 i 块的 posZ（TrackPose.linkZ 同式）：整段移动 shift 后中心按格长 16 px 回绕到本格 [−8, 8)。"""
    rest = -8.0 + LINK_PITCH * i + LINK_LEN / 2.0
    z = math.fmod(rest + shift + 8.0, 16.0)
    if z < 0:
        z += 16.0
    return z - 8.0 - rest


# ---------------- 几何 ----------------

def polygon(mdl, bone, cy, inscribed, x0, x1, sides, side_mat, tread_mat, part, base_in=0.0):
    """正多边形轮（内切圆 = inscribed，中心 (·, cy, 0)）：sides / 2 块过中心的长方块（长 2·内切、宽 = 边长），
    第 k 块转 φ = 180°k / (sides/2) = 90°q + ψ（ψ ∈ 0 / ±22.5 / ±45，合法转角），q = 1 的块横放。
    侧面和沿长边的两面用 disc 贴法（按外径铺圆图）；两端是 tread_mat。ZF-1：第 k 块两侧各缩 base_in + k × ZF_DISC。"""
    n = sides // 2
    e = 2 * inscribed * math.tan(math.pi / sides)
    cx = (x0 + x1) / 2.0
    diam = 2 * inscribed / math.cos(math.pi / sides)
    for k in range(n):
        phi = 180.0 * k / n
        q = int(round(phi / 90.0)) % 2
        psi = phi - 90.0 * round(phi / 90.0)
        d = base_in + k * ZF_DISC
        if q == 0:
            lo, hi = [x0 + d, cy - inscribed, -e / 2], [x1 - d, cy + inscribed, e / 2]
            m = mats(side_mat, ends=tread_mat)
        else:
            lo, hi = [x0 + d, cy - e / 2, -inscribed], [x1 - d, cy + e / 2, inscribed]
            m = mats(side_mat, z=tread_mat)
        mdl.box(bone, lo, hi, m, rot=(psi, 0, 0) if psi else None,
                pivot=[cx, cy, 0.0] if psi else None, part=part, uvmode="disc", diam=diam)


def build(kind):
    k = KINDS[kind]
    m = Model(kind)
    cx, x0, x1 = x_c(kind), k["x0"], k["x1"]
    ye = end_y(kind)
    m.bone("root", None, [0, 0, 0])
    m.bone("susp", "root", [cx, HUB_Y, 0])
    m.bone("road", "susp", [cx, HUB_Y, 0])
    m.bone("endw", "susp", [cx, ye, 0])
    b0, b1 = bottom_run(kind)
    t0, t1 = top_run(kind)
    for i in range(LINKS):
        z0, z1 = link_z(i)
        m.bone(f"link_b{i}", "susp", [cx, b0, (z0 + z1) / 2])
        m.bone(f"link_t{i}", "susp", [cx, t1, (z0 + z1) / 2])

    # 负重轮：8 边形，外接圆 = 负重轮半径（转到角朝下时正好贴履带板内表面）；外侧方形轮毂；轮轴从安装板伸进轮心
    rr = road_r(kind)
    rx0, rx1 = x0 + ROAD_IN, x1 - ROAD_IN
    polygon(m, "road", HUB_Y, rr * math.cos(math.pi / 8), rx0, rx1, 8, k["road"], "rtread", "road")
    h = HUB_K * rr
    m.box("road", [rx1 - 0.5, HUB_Y - h, -h], [rx1 + HUB_T, HUB_Y + h, h], mats("hub"), part="hub")
    m.box("road", [k["plate"] - 1.0, HUB_Y - AXLE_R, -AXLE_R], [cx, HUB_Y + AXLE_R, AXLE_R], mats("axle"), part="axle")
    # 端轮：16 边形，外圈 = 履带（侧面圆图外圈画履带、端面贴履带板）；内切圆比履带外表面小 END_ZF，两侧缩 END_IN
    er = end_r(kind)
    polygon(m, "endw", ye, er - END_ZF, x0, x1, 16, k["end"], "wrap", "endw", base_in=END_IN)
    h = HUB_K * er
    m.box("endw", [x1 - 0.5, ye - h, -h], [x1 + HUB_T, ye + h, h], mats("hub"), part="hub")
    # 端轮轴插得比负重轮轴深 0.5 px：静止姿态（两者都画）里两根轴的内端面不共面（ZF-1 全仓扫描）
    m.box("endw", [k["plate"] - 1.5, ye - AXLE_R, -AXLE_R], [cx, ye + AXLE_R, AXLE_R], mats("axle"), part="axle")
    # 履带板：下面一段外表面朝下，上面一段外表面朝上
    for i in range(LINKS):
        z0, z1 = link_z(i)
        m.box(f"link_b{i}", [x0, b0, z0], [x1, b1, z1], mats("link_side", up="link_in", down="grouser"), part="link")
        m.box(f"link_t{i}", [x0, t0, z0], [x1, t1, z1], mats("link_side", up="grouser", down="link_in"), part="link")
    return m


# ---------------- 静态安装板（Java 方块模型元素，模型坐标；贴图键：casing / opening） ----------------

def plate(kind):
    """[{"from","to","faces": {面: (贴图键, None=按位置自动)}, "part"}]。Create 齿轮箱外形：上下 2 px 板（全宽）+ 四面内缩 0.95 px 的芯，
    芯内侧面（−X）是齿轮箱轴孔。只列画出来的面。"""
    p = KINDS[kind]["plate"]
    c = "casing"
    els = []

    def el(lo, hi, faces):
        els.append({"from": list(lo), "to": list(hi), "faces": faces, "part": "casing"})

    el([-8, 0, -8], [p, 2, 8], {f: (c, None) for f in FACES})
    el([-8, 14, -8], [p, 16, 8], {f: (c, None) for f in FACES})
    el([-8 + CORE_IN, 2, -8 + CORE_IN], [p - CORE_IN, 14, 8 - CORE_IN],
       {"west": ("opening", None), "east": (c, None), "north": (c, None), "south": (c, None)})
    return els


def plate_boxes(kind):
    """检查用：安装板元素 → 立方体（与 Model.cubes 同格式，骨骼 root、部件 casing）。"""
    out = []
    for e in plate(kind):
        lo, hi = e["from"], e["to"]
        out.append({"bone": "root", "min": [float(v) for v in lo], "size": [float(hi[i] - lo[i]) for i in range(3)],
                    "mats": None, "rot": [0.0, 0.0, 0.0], "pivot": [0.0, 0.0, 0.0], "part": "casing",
                    "faces": set(e["faces"])})
    return out


# ---------------- 姿态（vehicle/wheel/TrackPose.java 同式） ----------------

def susp_px(kind, compression):
    k = KINDS[kind]
    sc = static_comp(kind)
    off = (compression - sc) * PX
    return max(-sc * PX, min((0.75 * k["travel"] - sc) * PX, off))


def end_z(kind, ext_neg, ext_pos):
    if ext_neg == ext_pos:
        return 0.0
    off = KINDS[kind]["end_offset"]
    return -off if ext_neg else off


def link_visible(kind, i, pos_z, ext_neg, ext_pos):
    zc = -8.0 + LINK_PITCH * i + LINK_LEN / 2.0 + pos_z
    ze = end_z(kind, ext_neg, ext_pos)
    return not (ext_neg and zc < ze) and not (ext_pos and zc > ze)


def pose(kind, compression, distance, right=True, ext_neg=False, ext_pos=False):
    """distance：行驶距离 m（前进为正）。ext_neg / ext_pos：模型 −Z / +Z 端是履带外端（渲染器按 front / back 与左右算）。"""
    k = KINDS[kind]
    sign = -1.0 if right else 1.0
    shift = math.fmod(distance * PX, LINK_PITCH)
    if shift < 0:
        shift += LINK_PITCH
    bottom = shift if right else -shift
    end = ext_neg or ext_pos
    zb = [link_offset(i, bottom) for i in range(LINKS)]
    zt = [link_offset(i, -bottom) for i in range(LINKS)]
    return {"susp": susp_px(kind, compression), "road": sign * distance / (road_r(kind) / PX),
            "endw": sign * distance / k["drive_radius"], "shift_b": bottom, "shift_t": -bottom, "link_b": zb, "link_t": zt,
            "end_z": end_z(kind, ext_neg, ext_pos), "show_road": not end, "show_end": end,
            "show_b": [link_visible(kind, i, zb[i], ext_neg, ext_pos) for i in range(LINKS)],
            "show_t": [link_visible(kind, i, zt[i], ext_neg, ext_pos) for i in range(LINKS)]}


def bone_xform(name, p):
    """(rx, posY, posZ)：GeckoLib 骨骼约定（模型空间右手）。"""
    if name == "susp":
        return 0.0, p["susp"], 0.0
    if name == "road":
        return p["road"], 0.0, 0.0
    if name == "endw":
        return p["endw"], 0.0, p["end_z"]
    if name.startswith("link_b"):
        return 0.0, 0.0, p["link_b"][int(name[-1])]
    if name.startswith("link_t"):
        return 0.0, 0.0, p["link_t"][int(name[-1])]
    return 0.0, 0.0, 0.0


def bone_visible(name, p):
    if name == "road":
        return p["show_road"]
    if name == "endw":
        return p["show_end"]
    if name.startswith("link_b"):
        return p["show_b"][int(name[-1])]
    if name.startswith("link_t"):
        return p["show_t"][int(name[-1])]
    return True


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
    """每根骨骼：模型空间 → 姿态后空间 的仿射 (R, t)，x' = R x + t（GeckoLib：父 × 平移 × 绕铰点旋转）。"""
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
    """[(序号, 中心, 三轴单位向量, 半长)]：cubes 里每块按所属骨骼的姿态变换（再整体平移 shift，查相邻格用）。"""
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


def all_cubes(mdl):
    """安装板 + 活动件（检查用，安装板在前）。"""
    return plate_boxes(mdl.kind) + mdl.cubes


# 允许相交（真实机构里套在一起的）：轮轴插进安装板、履带板滑进端轮（端轮外圈就是包过去的履带）。其余只许贴合（穿入 ≤ TOL）。
ALLOWED = {frozenset(("axle", "casing")), frozenset(("link", "endw"))}
