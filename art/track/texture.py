"""TR-1 履带原创像素贴图：64×64，全不透明（区域见 geometry.TILES）。

同 CT-1 轮胎的画法：负重轮 / 端轮是 8 / 16 边形，侧面整张圆图按轮径铺（1 模型像素 ≈ 1 贴图像素），圆图只画少数同心圈
（各块转了不同角度，同心圈转过去还是同一张图）。端轮圆图最外一圈是包过去的履带（与履带板侧面同色），里面是主动轮辐板 + 黄铜轮毂；
负重轮是胶圈 + 钢轮。履带板：外表面一道横筋（抓地齿），内表面中间一道导向齿，侧面中间一颗销钉。
按 TK-ART-001：钢件冷灰色阶、胶圈深色块，不铺随机点。没有拷贝任何第三方贴图。
"""
import math

from PIL import Image, ImageDraw

from geometry import TILES, TEX, KINDS, end_r, road_r, belt, END_ZF

C = {
    "link": (78, 80, 86), "link_d": (52, 54, 58), "link_l": (104, 107, 113), "pin": (150, 154, 160),
    "wheel": (148, 151, 144), "wheel_d": (112, 115, 109), "wheel_l": (176, 179, 172),
    "rubber": (42, 42, 46), "rubber_d": (30, 30, 33), "rubber_l": (58, 58, 63),
    "brass": (214, 166, 72), "brass_d": (164, 118, 42),
    "hub": (118, 122, 128), "hub_d": (92, 96, 102), "hub_l": (146, 150, 156),
    "axle": (124, 128, 133), "axle_d": (96, 100, 105),
}


def end_colour(rr, ring):
    """端轮侧面：rr = 离圆心 / 外接圆半径；ring = 履带内圈位置（同口径）。"""
    if rr > ring:
        return "link_d" if rr > ring + (1 - ring) * 0.55 else "link"
    if rr > ring - 0.08:
        return "wheel_d"     # 辐板外缘
    if rr > 0.26:
        return "wheel"
    return "brass"


def road_colour(rr):
    if rr > 0.74:
        return "rubber"
    if rr > 0.66:
        return "wheel_d"
    if rr > 0.24:
        return "wheel"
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

    for kind, k in KINDS.items():
        # 端轮：外接圆半径 = (端轮外圈 − END_ZF) / cos(11.25°)，履带内圈 = 端轮外圈 − 板厚
        circ = (end_r(kind) - END_ZF) / math.cos(math.pi / 16)
        ring = (end_r(kind) - belt(kind)) / circ
        _, _, n, _ = TILES[k["end"]]
        half = n / 2.0
        region(k["end"], lambda i, j, ring=ring, half=half: end_colour(math.hypot(i + 0.5 - half, j + 0.5 - half) / half, ring))
        _, _, n, _ = TILES[k["road"]]
        half = n / 2.0
        region(k["road"], lambda i, j, half=half: road_colour(math.hypot(i + 0.5 - half, j + 0.5 - half) / half))
    # 端轮端面（包过去的履带）：中间截取的一块 ≈ 一节履带板，上下两行暗缝
    region("wrap", lambda i, j: "link_d" if j in (5, 10) else "link_l" if j == 7 else "link")
    # 履带板外表面：一道横筋（v 方向中间一行亮、下一行暗）
    region("grouser", lambda i, j: "link_l" if j == 7 else "link_d" if j == 8 else "link")
    # 内表面：中间两列导向齿
    region("link_in", lambda i, j: "link_l" if i in (7, 8) else "link_d" if i in (6, 9) else "link")
    # 侧面：中间一颗销钉
    region("link_side", lambda i, j: "pin" if i in (7, 8) and j in (7, 8) else "link")
    # 负重轮胶圈端面：深色，每 2 px 一道细纹
    region("rtread", lambda i, j: "rubber_l" if j % 2 == 0 else "rubber")
    # 外侧方形轮毂：暗钢 + 斜边，中间 4×4 黄铜盖
    region("hub", lambda i, j: "brass" if 6 <= i <= 9 and 6 <= j <= 9 else "hub")
    bevel("hub", "hub_l", "hub_d")
    x, y, _, _ = TILES["hub"]
    for i, j in ((6, 9), (7, 9), (8, 9), (9, 9), (9, 6), (9, 7), (9, 8)):
        px(x + i, y + j, "brass_d")
    # 轮轴：钢，竖纹
    region("axle", lambda i, j: "axle_d" if i % 4 == 3 else "axle")
    return img
