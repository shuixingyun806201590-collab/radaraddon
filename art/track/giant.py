"""GT-1 巨型履带（模块化）概念模型：玩家自己摆部件，自动识别后履带自动连上。

部件（都 4 格宽，x 0..64 px；16 px = 1 格；z 沿履带、y 向上；一个物品放下占满整个部件）：
- 主动轮 sprocket 3×3：轮心在部件中心，履带中线半径 SPR_R（外表面正好到部件边）；两片齿圈 + 中间鼓 + 轮毂
- 诱导轮 idler 3×3：同大小，两片光轮盘 + 中间鼓
- 负重轮 road 2×2：两只宽滚轮（中间留导向齿槽），外表面 + 履带厚正好到部件底
- 悬挂 susp 2×1：必须正好在每只负重轮上方；两头竖直液压支柱 + 弹簧接负重轮轴两端，顶上一根横梁
摆法：同一竖直面（同一组 4 格宽）里随便摆，沿履带方向两头必须一个诱导轮（车头）一个主动轮（车尾），中间是负重轮；
环带用 geometry.loop（同游戏里的 TrackLoop：下段压在每只负重轮下面、上段沿外圈凸包）。
只出概念预览（art/track/preview/giant.html）；方块 / 物理在用户看过 3D 后接（docs/ai/tasks/2026-11-12-track-giant.md）。
"""
import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import geometry as G  # noqa: E402

B = 16.0                       # 1 格 px
W = 64.0                       # 履带宽（4 格）
T = 4.0                        # 履带板厚（板 2.5 + 接地筋 1.5）
PITCH = 8.0                    # 板节距
SPR_R = 1.5 * B - T / 2        # 主动轮 / 诱导轮履带中线半径 22（外表面到 3×3 部件边）
ROAD_R = 1.0 * B - T / 2       # 负重轮履带中线半径 14（外表面到 2×2 部件底）
ROLL_X = ((6.0, 27.0), (37.0, 58.0))   # 负重轮两侧各一对（中间 27..37 让导向齿过）
ROAD_DISCS = ((6.0, 14.5), (18.5, 27.0), (37.0, 45.5), (49.5, 58.0))   # 四片窄轮（每侧两片一对，片间 4 px）
ROAD_BOLTS = 8
RING_X = ((6.0, 20.0), (44.0, 58.0))   # 主动轮 / 诱导轮两片轮盘横向
COL = {"pad": "#4d4a44", "pad_lt": "#5f5c55", "grouser": "#3c3934", "horn": "#6e6b63",
       "spr": "#6f6c64", "spr_lt": "#86837a", "tooth": "#5a5751", "idl": "#7b786f", "idl_lt": "#929087",
       "road": "#77746b", "road_lt": "#8d8a81", "rubber": "#2e2d2a", "axle": "#55534d", "hub": "#a39f93",
       "disc": "#b4b0a3", "disc_dk": "#99958a", "tyre": "#34322e", "bolt": "#4a4842",
       "susp": "#b8b5aa", "susp_dk": "#9a978d", "rod": "#c9c7bf", "spring": "#c08a3a", "beam": "#a8a59b"}
FOOT = {"sprocket": (3, 3), "idler": (3, 3), "road": (2, 2), "susp": (2, 1)}   # 部件占格（z, y）
FOOT_COL = {"sprocket": 0xc0392b, "idler": 0x2e86c1, "road": 0x27ae60, "susp": 0xd4ac0d}


def box(out, lo, hi, col, rx=0.0, pv=None, rz=0.0):
    assert all(h > l for l, h in zip(lo, hi)), (lo, hi)
    out.append({"lo": [round(v, 4) for v in lo], "hi": [round(v, 4) for v in hi], "c": COL[col], "m": col, "rx": round(rx, 4), "rz": round(rz, 4),
                "pv": [round(v, 4) for v in (pv or [(lo[i] + hi[i]) / 2 for i in range(3)])]})


def poly_x(out, cy, cz, circ, x0, x1, col, sides=16, phase=0.0):
    """绕 x 轴的正多边形柱（外接圆 circ），sides/2 块过中心的长方块，整面平（纯色，同 geometry.polygon flat）。"""
    ins = circ * math.cos(math.pi / sides)
    e = 2 * ins * math.tan(math.pi / sides)
    for k in range(sides // 2):
        box(out, [x0, cy - ins, cz - e / 2], [x1, cy + ins, cz + e / 2], col, rx=phase + 180.0 * k / (sides // 2), pv=[(x0 + x1) / 2, cy, cz])
        out[-1]["poly"] = {"ax": "x", "a": cy, "b": cz, "r": circ}   # 轮面（±x 面）按位置贴同一张圆图


def poly_y(out, cx, cz, circ, y0, y1, col, sides=12):
    """竖直正多边形柱（支柱 / 弹簧圈）。"""
    ins = circ * math.cos(math.pi / sides)
    e = 2 * ins * math.tan(math.pi / sides)
    for k in range(sides // 2):
        ang = 180.0 * k / (sides // 2)
        out.append({"lo": [cx - ins, y0, cz - e / 2], "hi": [cx + ins, y1, cz + e / 2], "c": COL[col], "m": col, "rx": 0.0, "rz": 0.0, "ry": round(ang, 4),
                    "pv": [cx, (y0 + y1) / 2, cz], "poly": {"ax": "y", "a": cx, "b": cz, "r": circ}})


# ---------------- 部件模板（局部：轮子以轮心为原点；悬挂以部件左下前角为原点） ----------------

def sprocket_tpl(teeth=18):
    out = []
    root = SPR_R - T / 2 - 0.3                       # 齿根 = 履带内面
    for x0, x1 in RING_X:
        poly_x(out, 0.0, 0.0, root, x0, x1, "spr", sides=16)
        for k in range(teeth):                       # 齿伸进板间
            box(out, [x0 + 1.5, root - 1.0, -1.6], [x1 - 1.5, root + 2.6, 1.6], "tooth", rx=360.0 * k / teeth, pv=[(x0 + x1) / 2, 0.0, 0.0])
    poly_x(out, 0.0, 0.0, 13.0, RING_X[0][1], RING_X[1][0], "spr_lt", sides=16)    # 中间鼓
    for x0, x1 in ((1.0, RING_X[0][0]), (RING_X[1][1], 63.0)):                     # 两头轮毂
        poly_x(out, 0.0, 0.0, 7.0, x0, x1, "hub", sides=12)
    poly_x(out, 0.0, 0.0, 3.0, 0.5, 63.5, "axle", sides=8)
    return out


def idler_tpl():
    out = []
    r = SPR_R - T / 2 - 0.3
    for x0, x1 in RING_X:
        poly_x(out, 0.0, 0.0, r, x0, x1, "idl", sides=16)
        poly_x(out, 0.0, 0.0, r * 0.62, x0 - 0.5, x0, "idl_lt", sides=16)           # 轮盘外侧凸台
        poly_x(out, 0.0, 0.0, r * 0.62, x1, x1 + 0.5, "idl_lt", sides=16)
        for k in range(6):                                                          # 减重孔（暗块）
            a = 2 * math.pi * k / 6
            cz, cy = 0.78 * r * math.cos(a), 0.78 * r * math.sin(a)
            for xa, xb in ((x0 - 0.2, x0 + 0.01), (x1 - 0.01, x1 + 0.2)):
                box(out, [xa, cy - 1.6, cz - 1.6], [xb, cy + 1.6, cz + 1.6], "axle")
    poly_x(out, 0.0, 0.0, 12.0, RING_X[0][1], RING_X[1][0], "idl_lt", sides=16)
    for x0, x1 in ((1.0, RING_X[0][0] - 0.5), (RING_X[1][1] + 0.5, 63.0)):
        poly_x(out, 0.0, 0.0, 7.0, x0, x1, "hub", sides=12)
    poly_x(out, 0.0, 0.0, 3.0, 0.5, 63.5, "axle", sides=8)
    return out


def road_tpl():
    """负重轮（局部：轮心为原点）：四片窄轮，每侧两片一对、中间让导向齿；每片 = 深色轮缘（外接圆 = 履带内面）+ 浅色轮盘
    （外接圆 0.8，两面比轮缘凸出 0.6）+ 一圈 8 颗螺栓 + 凸出的轮毂和轮毂盖；轴贯通。"""
    out = []
    r = ROAD_R - T / 2 - 0.2                         # 轮缘外圈 = 履带内面
    for k, (x0, x1) in enumerate(ROAD_DISCS):
        poly_x(out, 0.0, 0.0, r, x0 + 0.6, x1 - 0.6, "tyre", sides=16)
        poly_x(out, 0.0, 0.0, 0.8 * r, x0, x1, "disc", sides=16)
        outer = x0 if k % 2 == 0 else x1             # 一对里朝外的那面（对着外侧 / 对着导向齿）
        sgn = -1.0 if k % 2 == 0 else 1.0
        for kb in range(ROAD_BOLTS):
            a = 2 * math.pi * (kb + 0.5) / ROAD_BOLTS
            bz, by = 0.55 * r * math.cos(a), 0.55 * r * math.sin(a)
            xa, xb = (outer - 0.4, outer) if sgn < 0 else (outer, outer + 0.4)
            box(out, [xa, by - 0.7, bz - 0.7], [xb, by + 0.7, bz + 0.7], "bolt")
        hx = (outer - 1.4, outer) if sgn < 0 else (outer, outer + 1.4)
        poly_x(out, 0.0, 0.0, 0.32 * r, hx[0], hx[1], "disc_dk", sides=12)        # 轮毂
        cx = (hx[0] - 0.8, hx[0]) if sgn < 0 else (hx[1], hx[1] + 0.8)
        poly_x(out, 0.0, 0.0, 0.18 * r, cx[0], cx[1], "hub", sides=8)             # 轮毂盖
    poly_x(out, 0.0, 0.0, 2.2, 0.4, 63.6, "axle", sides=8)
    return out


def susp_tpl(rod=None):
    """悬挂（局部原点 = 部件前下角；z 0..32、y 0..16）：负重轮轴在 y = −16、z 16。
    R2（用户 11-14「只有一个细杆子，看着承受不了什么」）：每侧一副轴箱导框（照铁路转向架）——前后两块厚立板从顶横梁一直伸到轴下，
    轴箱夹在中间随负重轮上下滑，轴箱上一根粗减震缸 + 粗活塞杆 + 粗弹簧；顶横梁几乎通长。全在最外那片轮毂盖外面
    （x 0..3.8 / 60.2..64，只有轴穿过），立板下沿 −21 离负重轮压到底时的履带内面（−28 + 5.2）还有 1.8 px。
    相贴的面都错开 0.05–0.2 px（巨型件用不剔背面的渲染类型，共面会闪）。rod：随负重轮上下的件（轴箱、活塞杆、弹簧）另放进这个表。"""
    out = []
    mv = out if rod is None else rod
    # 顶横梁贴到部件顶（11-14「悬挂顶部有一条缝」）：差 0.1 px 不跟上面方块的底面共面（巨型部件方块 noOcclusion，上面方块的底面照画）
    zc, top = 16.0, 15.9
    box(out, [0.5, top - 3.0, 1.0], [63.5, top, 31.0], "beam")                     # 顶横梁（接车体），几乎通长
    box(out, [0.5, top - 5.0, 9.0], [63.5, top - 3.0, 23.0], "susp_dk")            # 横梁下的加强板
    for side in (0, 1):
        def xs(a, b, side=side):
            return (a, b) if side == 0 else (64.0 - b, 64.0 - a)
        cx = 2.9 if side == 0 else 64.0 - 2.9
        x0, x1 = xs(0.3, 3.6)
        for z0, z1 in ((6.5, 10.5), (21.5, 25.5)):                                  # 导框立板（前后各一块，顶插进横梁）
            box(out, [x0, -21.0, z0], [x1, top - 1.0, z1], "susp")
        poly_y(out, cx, zc, 2.8, 1.0, top - 4.0, "susp", sides=12)                 # 减震缸（顶插进加强板）
        poly_y(out, cx, zc, 3.1, 0.8, 2.2, "susp_dk", sides=12)                    # 缸口压盖
        bx0, bx1 = xs(0.25, 3.7)                                                    # 轴箱（盖住轴端；不碰 x 3.8 起的轮毂盖）
        box(mv, [bx0, -19.5, 11.0], [bx1, -11.8, 21.0], "susp_dk")
        poly_y(mv, cx, zc, 1.7, -11.9, 6.0, "rod", sides=8)                        # 活塞杆（底插进轴箱，顶在缸里）
        for k in range(4):                                                          # 弹簧（轴箱到缸口）
            y0 = -11.75 + 3.0 * k
            poly_y(mv, cx, zc, 2.75, y0, y0 + 1.6, "spring", sides=10)
    return out


def pad_tpl():
    """一块履带板（局部：沿 z 0..PITCH，内面 y = 0，接地面朝 −y）。"""
    out = []
    g = 0.2
    box(out, [1.0, -2.5, g], [63.0, 0.0, PITCH - g], "pad")
    box(out, [2.0, -T, PITCH / 2 - 1.5], [62.0, -2.5, PITCH / 2 + 1.5], "grouser")          # 接地横筋
    box(out, [28.0, 0.0, 1.5], [36.0, 3.2, PITCH - 1.5], "horn")                            # 导向齿（在两只滚轮之间、两片轮盘之间）
    for x0, x1 in ((2.0, 6.0), (58.0, 62.0)):
        box(out, [x0, -1.8, -0.6], [x1, 0.8, 1.6], "pad_lt")                                # 铰接耳
    return out


# ---------------- 摆法（部件左下前角，单位：格） ----------------

LAYOUTS = {
    "标准": [("idler", 0, 1), ("road", 3, 0), ("road", 5, 0), ("road", 7, 0), ("road", 9, 0), ("sprocket", 11, 1)],
    "前高": [("idler", 0, 2), ("road", 3, 0), ("road", 5, 0), ("road", 7, 0), ("road", 9, 0), ("sprocket", 11, 1)],
    "长排": [("idler", 0, 1), ("road", 3, 0), ("road", 5, 0), ("road", 7, 0), ("road", 9, 0), ("road", 11, 0), ("road", 13, 0),
             ("sprocket", 15, 1)],
    "高驱动": [("idler", 0, 1), ("road", 3, 0), ("road", 5, 0), ("road", 7, 0), ("road", 9, 0), ("sprocket", 11, 3)],
}


def layout(name):
    parts = LAYOUTS[name]
    comps, circles = [], []
    for kind, gz, gy in parts:
        fz, fy = FOOT[kind]
        comps.append({"kind": kind, "z": gz * B, "y": gy * B, "fz": fz * B, "fy": fy * B})
        if kind == "road":                                                          # 每只负重轮上方必须有悬挂
            comps.append({"kind": "susp", "z": gz * B, "y": (gy + fy) * B, "fz": 2 * B, "fy": B})
    for c in comps:
        if c["kind"] == "susp":
            continue
        cz, cy = c["z"] + c["fz"] / 2, c["y"] + c["fy"] / 2
        r = ROAD_R if c["kind"] == "road" else SPR_R
        circles.append((cz, cy, r, c["kind"], len(circles)))
    circles.sort(key=lambda c: c[0])
    assert circles[0][3] == "idler" and circles[-1][3] == "sprocket"
    lp = G.loop(circles)
    # GT-1 R1 预览「打坏负重轮」：第二只负重轮拿掉后的环带（同 Java GiantLayout.circles(lift, skip)）
    roads = [i for i, c in enumerate(comps) if c["kind"] == "road"]
    gone = roads[1]
    skip = [c for c in circles if not (c[3] == "road" and c[0] == comps[gone]["z"] + comps[gone]["fz"] / 2)]
    return {"comps": comps, "circles": [list(c[:4]) for c in circles], "loop": lp, "len": max(c["z"] + c["fz"] for c in comps),
            "gone": gone, "loop_gone": G.loop([(c[0], c[1], c[2], c[3], i) for i, c in enumerate(skip)])}


def build():
    import base64
    import io
    atlas, quads = bake()
    buf = io.BytesIO()
    atlas.save(buf, format="PNG")
    return {"pitch": PITCH, "tex": [atlas.width, atlas.height], "atlas": base64.b64encode(buf.getvalue()).decode("ascii"),
            "tpl": quads, "foot_col": FOOT_COL, "layouts": {k: layout(k) for k in LAYOUTS}}


# ---------------- 贴图（像素阴影）+ 四边形 ----------------
# GT-1 用户「贴图还需要添加一点像素阴影」：每个四边形自带 uv（client/GiantMesh 逐顶点读），1 贴图像素 = 1 模型 px：
# - 轮面（多边形柱的端面：poly_x 的 ±x、poly_y 的 ±y）：同一个多边形各块按位置贴同一张圆图（外圈上亮下暗两圈 + 噪点）——各块叠在同一平面上
#   取到的是同一个像素，共面也看不出闪 / 不出缝线（ZF-1 / IB-1 的白线教训）；
# - 普通方块面：MC 风格斜面阴影（上 / 左 1 px 亮、下 / 右 1 px 暗）+ 噪点，按面的实际尺寸各一张（同材质同尺寸共用）；
# - 多边形柱的侧面（轮缘 / 胎面）：噪点。
ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
ATLAS_W = 256
CORNER_FACES = [[0, 4, 6, 2], [1, 3, 7, 5], [0, 1, 5, 4], [2, 6, 7, 3], [0, 2, 3, 1], [4, 5, 7, 6]]   # 同 GiantMesh.FACES
FACE_N = [(-1, 0, 0), (1, 0, 0), (0, -1, 0), (0, 1, 0), (0, 0, -1), (0, 0, 1)]
FACE_UV = [(2, 1, -1), (2, 1, -1), (0, 2, 1), (0, 2, 1), (0, 1, -1), (0, 1, -1)]   # 面上 u 轴、v 轴（v 向下：-1 = 取 −y）


def meshes():
    rod = []
    susp = susp_tpl(rod)
    return {"sprocket": sprocket_tpl(), "idler": idler_tpl(), "road": road_tpl(), "susp": susp, "susp_rod": rod, "pad": pad_tpl()}


def _rot(p, pv, r):
    """绕枢轴依次转 x、y、z（度，右手；同 GiantMesh / three.js）。"""
    x, y, z = p[0] - pv[0], p[1] - pv[1], p[2] - pv[2]
    if r[0]:
        a = math.radians(r[0]); c, s_ = math.cos(a), math.sin(a)
        y, z = y * c - z * s_, y * s_ + z * c
    if r[1]:
        a = math.radians(r[1]); c, s_ = math.cos(a), math.sin(a)
        x, z = x * c + z * s_, -x * s_ + z * c
    if r[2]:
        a = math.radians(r[2]); c, s_ = math.cos(a), math.sin(a)
        x, y = x * c - y * s_, x * s_ + y * c
    return [x + pv[0], y + pv[1], z + pv[2]]


def _rgb(col, d=0):
    c = COL[col].lstrip("#")
    return tuple(max(0, min(255, int(c[i:i + 2], 16) + d)) for i in (0, 2, 4)) + (255,)


def _img_disc(col, r):
    """轮面圆图：直径 ceil(2r)+2；最外 1 px 上亮下暗 ±18、第二圈 ±7，里面噪点 ±4。"""
    import random
    from PIL import Image
    n = int(math.ceil(2 * r)) + 2
    rnd = random.Random(f"disc/{col}/{r:.3f}")
    im = Image.new("RGBA", (n, n))
    for j in range(n):
        for i in range(n):
            dz, dy = i + 0.5 - n / 2, n / 2 - (j + 0.5)
            dist = math.hypot(dz, dy)
            up = dy / dist if dist > 1e-6 else 0.0
            d = rnd.randint(-4, 4)
            if dist > r - 1.0:
                d += int(round(18 * up))
            elif dist > r - 2.0:
                d += int(round(7 * up))
            im.putpixel((i, j), _rgb(col, d))
    return im


def _img_bevel(col, w, h):
    """方块面：上 / 左 1 px 亮、下 / 右 1 px 暗（面太窄就只有噪点）+ 噪点 ±4。"""
    import random
    from PIL import Image
    rnd = random.Random(f"bevel/{col}/{w}x{h}")
    im = Image.new("RGBA", (w, h))
    for j in range(h):
        for i in range(w):
            d = rnd.randint(-4, 4)
            if w >= 3 and h >= 3:
                if j == 0:
                    d += 14
                elif j == h - 1:
                    d -= 16
                if i == 0:
                    d += 8
                elif i == w - 1:
                    d -= 10
            im.putpixel((i, j), _rgb(col, d))
    return im


def _img_noise(col):
    import random
    from PIL import Image
    rnd = random.Random(f"noise/{col}")
    im = Image.new("RGBA", (32, 32))
    for j in range(32):
        for i in range(32):
            im.putpixel((i, j), _rgb(col, rnd.randint(-5, 5)))
    return im


def bake():
    """所有网格 → (贴图集 PIL, {名: 四边形扁平数组：每个 23 个数 = 4 × (x, y, z, u, v) + 法线})。"""
    from PIL import Image
    ms = meshes()
    want, plan = {}, {}
    for name, cubes in ms.items():
        for ci, b in enumerate(cubes):
            rot = [b.get("rx", 0.0), b.get("ry", 0.0), b.get("rz", 0.0)]
            lo, hi, poly = b["lo"], b["hi"], b.get("poly")
            for f in range(6):
                if poly and ((poly["ax"] == "x" and f < 2) or (poly["ax"] == "y" and f in (2, 3))):
                    key = ("disc", b["m"], round(poly["r"], 3))
                    if key not in want:
                        want[key] = _img_disc(b["m"], poly["r"])
                elif poly:
                    key = ("noise", b["m"])
                    if key not in want:
                        want[key] = _img_noise(b["m"])
                else:
                    ua, va, _ = FACE_UV[f]
                    w = max(1, int(round(hi[ua] - lo[ua])))
                    h = max(1, int(round(hi[va] - lo[va])))
                    key = ("bevel", b["m"], w, h)
                    if key not in want:
                        want[key] = _img_bevel(b["m"], w, h)
                plan[(name, ci, f)] = key
    # 货架排布（按高度从大到小）
    place, x, y, row = {}, 0, 0, 0
    for key, im in sorted(want.items(), key=lambda kv: (-kv[1].height, -kv[1].width, str(kv[0]))):
        if x + im.width > ATLAS_W:
            x, y, row = 0, y + row, 0
        place[key] = (x, y)
        x += im.width
        row = max(row, im.height)
    ah = 1
    while ah < y + row:
        ah *= 2
    atlas = Image.new("RGBA", (ATLAS_W, ah), (0, 0, 0, 255))
    for key, im in want.items():
        atlas.paste(im, place[key])
    out = {}
    for name, cubes in ms.items():
        q = []
        for ci, b in enumerate(cubes):
            rot = [b.get("rx", 0.0), b.get("ry", 0.0), b.get("rz", 0.0)]
            lo, hi, pv, poly = b["lo"], b["hi"], b["pv"], b.get("poly")
            corner = [[hi[0] if i & 1 else lo[0], hi[1] if i & 2 else lo[1], hi[2] if i & 4 else lo[2]] for i in range(8)]
            rc = [_rot(c, pv, rot) for c in corner]
            for f in range(6):
                key = plan[(name, ci, f)]
                px, py = place[key]
                im = want[key]
                nrm = _rot(list(FACE_N[f]), [0, 0, 0], rot)
                for k in CORNER_FACES[f]:
                    p = rc[k]
                    if key[0] == "disc":
                        n2 = im.width / 2
                        if poly["ax"] == "x":
                            u, v = px + n2 + (p[2] - poly["b"]), py + n2 - (p[1] - poly["a"])
                        else:
                            u, v = px + n2 + (p[0] - poly["a"]), py + n2 + (p[2] - poly["b"])
                    else:
                        ua, va, vs = FACE_UV[f]
                        c = corner[k]
                        fu = (c[ua] - lo[ua]) / max(hi[ua] - lo[ua], 1e-9)
                        fv = (c[va] - lo[va]) / max(hi[va] - lo[va], 1e-9)
                        if vs < 0:
                            fv = 1.0 - fv
                        u, v = px + fu * im.width, py + fv * im.height
                    q += [round(p[0], 4), round(p[1], 4), round(p[2], 4), round(u / ATLAS_W, 6), round(v / ah, 6)]
                q += [round(nrm[0], 5), round(nrm[1], 5), round(nrm[2], 5)]
        out[name] = q
    return atlas, out


def export():
    atlas, quads = bake()
    (RES / "textures/block").mkdir(parents=True, exist_ok=True)
    atlas.save(RES / "textures/block/giant_track.png")
    out_dir = RES / "giant_track"   # 不放 models/（1.20 会把 models/ 下所有 json 当方块模型读）
    out_dir.mkdir(parents=True, exist_ok=True)
    for name, q in quads.items():
        (out_dir / f"{name}.json").write_text(json.dumps({"tex": [atlas.width, atlas.height], "quads": q}, separators=(",", ":")), encoding="utf-8")
    icons()
    return {k: len(v) // 23 for k, v in quads.items()}, atlas.size


def icons():
    """16×16 物品图标（侧视剪影）。"""
    from PIL import Image, ImageDraw
    (RES / "textures/item").mkdir(parents=True, exist_ok=True)

    def rgb(n):
        c = COL[n].lstrip("#")
        return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) + (255,)

    def disc(d, cx, cy, r, col):
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=rgb(col))

    for name in ("sprocket", "idler", "road", "suspension"):
        img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        if name == "sprocket":
            for k in range(12):
                a = 2 * math.pi * k / 12
                x, y = 7.5 + 6.6 * math.cos(a), 7.5 + 6.6 * math.sin(a)
                d.rectangle([x - 1, y - 1, x + 1, y + 1], fill=rgb("tooth"))
            disc(d, 7.5, 7.5, 6, "spr")
            disc(d, 7.5, 7.5, 3, "spr_lt")
            disc(d, 7.5, 7.5, 1.2, "axle")
        elif name == "idler":
            disc(d, 7.5, 7.5, 7, "idl")
            disc(d, 7.5, 7.5, 4.3, "idl_lt")
            disc(d, 7.5, 7.5, 1.6, "hub")
        elif name == "road":
            disc(d, 7.5, 7.5, 7, "tyre")
            disc(d, 7.5, 7.5, 5.4, "disc")
            disc(d, 7.5, 7.5, 2.2, "disc_dk")
            disc(d, 7.5, 7.5, 1.0, "hub")
        else:
            d.rectangle([1, 1, 14, 3], fill=rgb("beam"))
            for x in (3, 11):
                d.rectangle([x, 3, x + 2, 8], fill=rgb("susp"))
                d.rectangle([x + 0.5, 8, x + 1.5, 14], fill=rgb("rod"))
                for y in (9, 11, 13):
                    d.rectangle([x - 0.5, y, x + 2.5, y], fill=rgb("spring"))
        img.save(RES / f"textures/item/track_giant_{name}.png")


if __name__ == "__main__":
    print("export", export())
    here = Path(__file__).resolve().parent
    data = build()
    tpl = (here / "preview" / "giant_template.html").read_text(encoding="utf-8")
    (here / "preview" / "giant.html").write_text(tpl.replace("/*DATA*/null", json.dumps(data, separators=(",", ":"), ensure_ascii=False)),
                                                 encoding="utf-8")
    print("wrote giant.html", {k: (round(v["loop"]["len"], 1), len(v["loop"]["els"])) for k, v in data["layouts"].items()},
          {k: len(v) for k, v in data["tpl"].items()})
