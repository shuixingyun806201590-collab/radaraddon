"""TR-1 履带原创贴图（R1 仿 M1 艾布拉姆斯）：512×512，每模型像素 4 个贴图像素，圆形 4× 超采样抗锯齿；贴花区域带透明（cutout）。

配色：沙色装甲（CARC 686A 一类的沙黄）+ 黑色胶圈 / 胶垫 + 暗钢履带板。
- 负重轮 / 诱导轮 / 主动轮侧面圆图只画同心圈（多边形各块转了不同角度，同心圈转过去还是同一张图）：胶圈、轮缘、碟形轮辐（径向明暗）、轮毂；
- 不是同心的细节（螺栓圈、减重孔）画在随轮转的贴花上（圆外透明）；
- 侧裙：整块装甲板（按侧裙的 z / y 坐标贴，车头在左）：上下两排螺栓、一道横加强筋、上亮下暗；挡泥板防滑菱纹；安装板内侧面画传动轴孔。
没有拷贝任何第三方贴图。区域位置由 layout() 按固定顺序排出（确定性）。
"""
import math
import random

from PIL import Image, ImageDraw

from geometry import TEX, DENS, KINDS, road_r, belt, sprocket_rho, SKIRT

C = {
    "tan": (186, 164, 120), "tan_l": (206, 186, 142), "tan_d": (152, 132, 95), "tan_dd": (118, 101, 72),
    "rubber": (36, 35, 34), "rubber_l": (56, 54, 51), "rubber_d": (24, 23, 23),
    "steel": (92, 90, 86), "steel_d": (64, 62, 59), "steel_l": (128, 125, 118), "steel_dd": (44, 43, 41),
    "hole": (20, 19, 18),
}
SS = 4  # 超采样


def _disc_px(kind, circ_px):
    return int(math.ceil(2 * circ_px * DENS / 8.0)) * 8


def regions():
    """[(名字, 宽, 高)]，固定顺序。"""
    out = []
    for kind, k in KINDS.items():
        s = kind[0]
        b = belt(kind)
        rho = sprocket_rho(kind)
        root = rho - b / 2 - 0.05 - k["tooth"]
        out += [(f"road_{s}", _disc_px(kind, road_r(kind)), _disc_px(kind, road_r(kind))),
                (f"idler_{s}", _disc_px(kind, k["idler_rho"] - b / 2 - 0.05), _disc_px(kind, k["idler_rho"] - b / 2 - 0.05)),
                (f"spr_{s}", _disc_px(kind, root), _disc_px(kind, root)),
                (f"hub_road_{s}", 48, 48), (f"hub_idler_{s}", 48, 48), (f"hub_spr_{s}", 48, 48)]
    out += [("skirt", 17 * 4, 13 * 4), ("plate_in", 64, 64), ("plate_out", 64, 64), ("tan_top", 64, 64), ("tan_dark", 64, 64),
            ("tan_edge", 64, 64), ("fender", 64, 64),
            ("pad", 48, 16), ("shoe_in", 48, 16), ("shoe_side", 48, 16), ("axle", 48, 16),
            ("rubber", 16, 16), ("steel", 16, 16), ("tooth", 16, 16), ("conn", 16, 16), ("horn", 16, 16), ("clear", 8, 8)]
    return out


def layout():
    """货架排布：按高度从大到小（同高按名字），从左到右、从上到下。返回 {名字: (u, v, w, h)}。"""
    items = sorted(regions(), key=lambda r: (-r[2], r[0]))
    tiles, x, y, row_h = {}, 0, 0, 0
    for name, w, h in items:
        if x + w > TEX:
            x, y, row_h = 0, y + row_h, 0
        tiles[name] = (x, y, w, h)
        x += w
        row_h = max(row_h, h)
    assert y + row_h <= TEX, "texture full"
    return tiles


TILES = layout()


def _lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def _paint_radial(img, name, fn):
    """圆图：fn(r) → 颜色或 None（透明），r = 离圆心 / 半径（0..1+）；超采样后缩小。"""
    x0, y0, w, h = TILES[name]
    big = Image.new("RGBA", (w * SS, h * SS), (0, 0, 0, 0))
    px = big.load()
    half = w * SS / 2.0
    for j in range(h * SS):
        for i in range(w * SS):
            r = math.hypot(i + 0.5 - half, j + 0.5 - half) / half
            col = fn(r, math.atan2(j + 0.5 - half, i + 0.5 - half))
            if col is not None:
                px[i, j] = col + (255,)
    img.alpha_composite(big.resize((w, h), Image.LANCZOS), (x0, y0))


def _wheel(r, a, rubber=0.80):
    """负重轮侧面：胶圈 / 轮缘 / 碟形轮辐（外亮内暗）/ 轮毂。"""
    if r > 1.0:
        return C["rubber"]
    if r > rubber:
        return _lerp(C["rubber_l"], C["rubber_d"], (r - rubber) / (1 - rubber))
    if r > rubber - 0.05:
        return C["tan_dd"]
    if r > 0.42:
        return _lerp(C["tan_d"], C["tan_l"], (r - 0.42) / (rubber - 0.47))
    if r > 0.38:
        return C["tan_dd"]
    return C["tan"]


def _sprocket(r, a):
    if r > 0.9:
        return C["steel_d"]
    if r > 0.55:
        return _lerp(C["steel"], C["steel_l"], (r - 0.55) / 0.35)
    if r > 0.5:
        return C["steel_dd"]
    return C["tan_d"]


def _hub_road(r, a):
    """负重轮轮毂贴花：外圈法兰 + 10 颗螺栓 + 中心盖。"""
    if r > 1.0:
        return None
    for n in range(10):
        bx, by = 0.78 * math.cos(2 * math.pi * n / 10), 0.78 * math.sin(2 * math.pi * n / 10)
        dx, dy = r * math.cos(a) - bx, r * math.sin(a) - by
        if math.hypot(dx, dy) < 0.09:
            return C["steel_l"] if dx + dy < 0 else C["steel"]
    if r > 0.93:
        return C["tan_dd"]
    if r > 0.45:
        return C["tan"]
    if r > 0.4:
        return C["tan_dd"]
    return _lerp(C["tan_l"], C["tan_d"], r / 0.4)


def _hub_idler(r, a):
    """诱导轮轮毂贴花：6 个减重孔 + 中心盖。"""
    if r > 1.0:
        return None
    for n in range(6):
        bx, by = 0.62 * math.cos(2 * math.pi * n / 6 + 0.5), 0.62 * math.sin(2 * math.pi * n / 6 + 0.5)
        d = math.hypot(r * math.cos(a) - bx, r * math.sin(a) - by)
        if d < 0.2:
            return C["hole"]
        if d < 0.24:
            return C["tan_dd"]
    if r > 0.94:
        return C["tan_dd"]
    if r > 0.32:
        return C["tan"]
    return _lerp(C["tan_l"], C["tan_d"], r / 0.32)


def _hub_spr(r, a):
    """主动轮轮毂贴花：12 颗螺栓 + 中心。"""
    if r > 1.0:
        return None
    for n in range(12):
        bx, by = 0.7 * math.cos(2 * math.pi * n / 12), 0.7 * math.sin(2 * math.pi * n / 12)
        if math.hypot(r * math.cos(a) - bx, r * math.sin(a) - by) < 0.08:
            return C["steel_l"]
    if r > 0.9:
        return C["steel_dd"]
    if r > 0.35:
        return C["tan_d"]
    return _lerp(C["tan"], C["tan_dd"], r / 0.35)


def paint():
    img = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    rnd = random.Random(686)

    def rect(name, fn):
        x0, y0, w, h = TILES[name]
        for j in range(h):
            for i in range(w):
                col = fn(i, j, w, h)
                if col is not None:
                    d.point((x0 + i, y0 + j), fill=col + (255,))

    for kind in KINDS:
        s = kind[0]
        _paint_radial(img, f"road_{s}", _wheel)
        _paint_radial(img, f"idler_{s}", lambda r, a: _wheel(r, a, rubber=0.86))
        _paint_radial(img, f"spr_{s}", _sprocket)
        _paint_radial(img, f"hub_road_{s}", _hub_road)
        _paint_radial(img, f"hub_idler_{s}", _hub_idler)
        _paint_radial(img, f"hub_spr_{s}", _hub_spr)

    def tan_noise(base, amp=6):
        return lambda i, j, w, h: tuple(max(0, min(255, c + rnd.randint(-amp, amp))) for c in C[base])

    # 侧裙：u = 离车头前沿（z −9）的距离 × 4，v = (16 − y) × 4；上亮下暗、边框、上下两排螺栓、横加强筋、格界接缝
    def skirt(i, j, w, h):
        z = -9.0 + (i + 0.5) / DENS
        y = 16.0 - (j + 0.5) / DENS
        t = (y - SKIRT[2]) / (16.0 - SKIRT[2])
        col = _lerp(C["tan_d"], C["tan_l"], 0.25 + 0.6 * t)
        for zb in (-8.0, 8.0):
            if abs(z - zb) < 0.3:
                return C["tan_dd"]
        if i < 2 or j < 2 or j >= h - 2:
            return C["tan_dd"]
        for yb in (15.0, SKIRT[2] + 1.0):
            for zb in [-8.0 + 1.0 + 2.0 * n for n in range(8)]:
                if math.hypot(z - zb, y - yb) < 0.3:
                    return C["tan_l"] if (z - zb) + (y - yb) > 0 else C["tan_dd"]
        if abs(y - 11.0) < 0.35:
            return C["tan_l"] if y > 11.0 else C["tan_dd"]
        n = rnd.randint(-4, 4)
        return tuple(max(0, min(255, c + n)) for c in col)
    rect("skirt", skirt)

    # 安装板内侧面：中心传动轴孔 + 法兰 + 8 颗螺栓（方块坐标 z、y 各 0..16）
    def plate_in(i, j, w, h):
        z, y = (i + 0.5) / DENS, 16.0 - (j + 0.5) / DENS
        r = math.hypot(z - 8.0, y - 8.0)
        for n in range(8):
            bz, by = 8 + 3.6 * math.cos(math.pi * n / 4), 8 + 3.6 * math.sin(math.pi * n / 4)
            if math.hypot(z - bz, y - by) < 0.35:
                return C["steel_l"]
        if r < 2.2:
            return C["hole"]
        if r < 2.6:
            return C["steel_d"]
        if r < 4.4:
            return C["tan_d"]
        if i < 2 or j < 2 or i >= w - 2 or j >= h - 2:
            return C["tan_dd"]
        return tan_noise("tan", 4)(i, j, w, h)
    rect("plate_in", plate_in)
    rect("plate_out", tan_noise("tan_d", 4))
    rect("tan_top", lambda i, j, w, h: C["tan_dd"] if j < 2 or i < 2 else tan_noise("tan_l", 4)(i, j, w, h))
    rect("tan_dark", tan_noise("tan_dd", 3))
    rect("tan_edge", tan_noise("tan_d", 4))
    # 挡泥板：防滑菱纹
    rect("fender", lambda i, j, w, h: C["tan_l"] if (i + j) % 8 == 0 or (i - j) % 8 == 0 else tan_noise("tan", 4)(i, j, w, h))

    # 履带板外表面：两块胶垫（中间钢条），四周暗边
    def pad(i, j, w, h):
        cx = w / 2.0
        if abs(i + 0.5 - cx) < 2.5:
            return C["steel_d"]
        if j < 2 or j >= h - 2 or i < 2 or i >= w - 2:
            return C["steel_dd"]
        return C["rubber_l"] if j == 2 else C["rubber"]
    rect("pad", pad)
    rect("shoe_in", lambda i, j, w, h: C["steel_l"] if j in (3, h - 4) else C["steel_d"] if abs(i + 0.5 - w / 2) < 3 else C["steel"])
    rect("shoe_side", lambda i, j, w, h: C["steel_l"] if (i - 6) ** 2 + (j - 8) ** 2 < 6 else C["steel_d"] if j < 2 else C["steel"])
    rect("axle", lambda i, j, w, h: C["steel_l"] if j < 4 else C["steel_d"] if j > 11 else C["steel"])
    rect("rubber", lambda i, j, w, h: C["rubber_l"] if j % 4 == 0 else C["rubber"])
    rect("steel", lambda i, j, w, h: C["steel_l"] if i < 2 else C["steel"])
    rect("tooth", lambda i, j, w, h: C["steel_l"] if i < 3 else C["steel"] if i < 12 else C["steel_d"])
    rect("conn", lambda i, j, w, h: C["steel_l"] if (i - 8) ** 2 + (j - 8) ** 2 < 12 else C["steel"])
    rect("horn", lambda i, j, w, h: C["steel_l"] if j < 3 else C["steel_d"])
    # clear：全透明（贴花盒子其他五个面）
    return img


# 必须全不透明的区域（贴花与 clear 以外）
DECALS = {n for n in TILES if n.startswith("hub_") or n == "clear"}
