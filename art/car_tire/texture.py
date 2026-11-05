"""CT-1 汽车轮胎原创像素贴图：128×128，全不透明（区域见 geometry.TILES）。

同起落架机轮的画法：胎体是 8 / 16 边形，胎侧、轮辋、轮毂都画在侧面圆图上（按轮径画，大 48 / 中 32 / 小 22 px，
1 模型像素 ≈ 1 贴图像素），侧面整张铺满；圆图只画同心圈（各块转了不同角度，同心圈转过去还是同一张图）。
按 TK-ART-001：轮胎深色块，轮辋 / 轮毂用另一套冷灰金属色阶（轮辋外缘一圈暗边），中心黄铜；不铺随机点。
其余材质（胎面、托架、弹簧……）从区域中间截取与面同样大的一块。没有拷贝任何第三方贴图。
"""
import math

from PIL import Image, ImageDraw

from geometry import TILES, TEX

C = {
    "rubber": (42, 42, 46), "rubber_l": (58, 58, 63), "rubber_d": (30, 30, 33),
    "tread": (44, 44, 48), "groove": (28, 28, 31), "tread_l": (56, 56, 61),
    "rim": (180, 184, 190), "rim_d": (140, 144, 151), "rim_l": (206, 209, 213),
    "hub": (118, 122, 128), "hub_d": (92, 96, 102), "hub_l": (146, 150, 156),
    "cap": (216, 166, 66), "cap_d": (166, 118, 40),
    "carrier": (148, 151, 144), "carrier_d": (112, 115, 109), "carrier_l": (176, 179, 172), "rivet": (92, 95, 90),
    "axle": (124, 128, 133), "axle_d": (96, 100, 105),
    "spring": (186, 108, 60), "spring_d": (140, 76, 40), "spring_l": (214, 140, 86),
    "rod": (198, 204, 208), "rod_d": (150, 156, 162),
    "slot": (44, 44, 47), "rail": (92, 94, 97), "rail_d": (66, 68, 71),
}


def side_colour(rr):
    """侧面圆图：rr = 像素中心离圆心 / 圆半径（0..1，超出 1 的角是多边形的角，画成胎）。圈数尽量少：各块转了不同角度，
    像素圈的台阶在拼缝处对不齐，圈越多锯齿越多；中间被外凸的方形轮毂盖住。"""
    if rr > 0.62:
        return "rubber"
    if rr > 0.56:
        return "rim_d"      # 轮辋外缘
    if rr > 0.24:
        return "rim"
    return "hub"


def paint():
    img = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 255))
    d = ImageDraw.Draw(img)

    def px(x, y, col):
        d.point((x, y), fill=C[col] + (255,))

    def region(name, fn):
        x, y, w, h = TILES[name]
        for j in range(h):
            for i in range(w):
                px(x + i, y + j, fn(i, j))

    def bevel(name, light, dark):
        x, y, w, h = TILES[name]
        d.line([(x, y + h - 1), (x, y), (x + w - 1, y)], fill=C[light] + (255,))
        d.line([(x + w - 1, y + 1), (x + w - 1, y + h - 1), (x + 1, y + h - 1)], fill=C[dark] + (255,))

    for name in ("side_l", "side_m", "side_s"):
        _, _, n, _ = TILES[name]
        half = n / 2.0
        region(name, lambda i, j: side_colour(math.hypot(i + 0.5 - half, j + 0.5 - half) / half))
    # 胎面：中间一道纵槽，两侧每 4 px 一道横槽、左右错开 2 px（人字块）
    def tread(i, j):
        off = 0 if i < 8 else 2
        if i in (7, 8) or (j + off) % 4 == 3:
            return "groove"
        return "tread_l" if (j + off) % 4 == 0 else "tread"
    region("tread", tread)
    # 外侧方形轮毂：暗钢 + 斜边，中间 4×4 黄铜盖
    region("hub", lambda i, j: "cap" if 6 <= i <= 9 and 6 <= j <= 9 else "hub")
    bevel("hub", "hub_l", "hub_d")
    x, y, _, _ = TILES["hub"]
    for i, j in ((6, 9), (7, 9), (8, 9), (9, 9), (9, 6), (9, 7), (9, 8)):
        px(x + i, y + j, "cap_d")
    # 托架：安山色金属块 + 斜边 + 铆钉
    region("carrier", lambda i, j: "carrier")
    bevel("carrier", "carrier_l", "carrier_d")
    x, y, _, _ = TILES["carrier"]
    for i, j in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px(x + i, y + j, "rivet")
    # 轮轴：钢，竖纹
    region("axle", lambda i, j: "axle_d" if i % 4 == 3 else "axle")
    # 弹簧：铜色，上亮下暗
    region("spring", lambda i, j: "spring_l" if j % 3 == 0 else "spring_d" if j % 3 == 2 else "spring")
    region("rod", lambda i, j: "rod_d" if i in (0, 15) else "rod")
    # WD-1 瘪胎胎侧：同正常胎侧的暗橡胶，中间一道浅褶；钢圈外缘：亮钢 + 中间一道暗线
    region("sidewall", lambda i, j: "rubber")
    region("rimband", lambda i, j: "rim_d" if j in (7, 8) else "rim_l" if j in (0, 15) else "rim")
    # 滑槽底：暗底 + 两条竖导轨
    _, _, w, _ = TILES["slot"]
    region("slot", lambda i, j: "rail" if i == 0 else "rail_d" if i == w - 1 else "slot")
    return img
