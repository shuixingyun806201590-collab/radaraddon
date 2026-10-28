"""CT-1 汽车轮胎原创像素贴图：128×128，全不透明，1 模型像素 = 1 贴图像素（区域见 geometry.TILES）。

按 TK-ART-001：轮胎深色块 + 少量侧壁层次（胎面带 / 胎侧两档）、胎面有方向的花纹块；轮辋 / 轮毂用另一套冷灰金属色阶，
中心盖黄铜、弹簧铜色（与 Create 黄铜 / 铜件呼应）。模型是像素圆拼成的长方块，各块从材质区域中间截取同样大小的一块，
所以大面只用基色、胎面只有中间一道纵槽（任意截取都一样），不画只在整块上成立的大图案、不铺随机点。没有拷贝任何第三方贴图。
"""
from PIL import Image, ImageDraw

from geometry import TILES, TEX

C = {
    "rubber": (46, 46, 50), "rubber_d": (35, 35, 39), "rubber_l": (60, 60, 65),
    "tread": (44, 44, 48), "groove": (28, 28, 31), "tread_l": (54, 54, 59),
    "bead": (62, 62, 67), "bead_d": (52, 52, 57),
    "rim": (180, 184, 190), "rim_d": (156, 160, 167), "rim_l": (204, 208, 212),
    "hub": (120, 124, 130), "hub_d": (98, 102, 108), "hub_l": (146, 150, 156),
    "cap": (216, 166, 66), "cap_d": (166, 118, 40), "cap_l": (242, 206, 116),
    "carrier": (148, 151, 144), "carrier_d": (112, 115, 109), "carrier_l": (176, 179, 172), "rivet": (92, 95, 90),
    "arm": (86, 90, 95), "arm_d": (62, 65, 70), "arm_l": (112, 116, 121),
    "upright": (124, 128, 133), "upright_d": (96, 100, 105), "upright_l": (150, 154, 158),
    "spring": (186, 108, 60), "spring_d": (140, 76, 40), "spring_l": (214, 140, 86),
    "rod": (198, 204, 208), "rod_d": (150, 156, 162),
    "slot": (44, 44, 47), "rail": (92, 94, 97), "rail_d": (66, 68, 71),
}


def paint():
    img = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 255))
    d = ImageDraw.Draw(img)

    def px(x, y, col):
        d.point((x, y), fill=C[col] + (255,))

    def region(name, fn):
        """逐像素按 fn(i, j) → 颜色名 画一块材质。"""
        x, y, w, h = TILES[name]
        for j in range(h):
            for i in range(w):
                px(x + i, y + j, fn(i, j))

    def bevel(name, light, dark):
        x, y, w, h = TILES[name]
        d.line([(x, y + h - 1), (x, y), (x + w - 1, y)], fill=C[light] + (255,))
        d.line([(x + w - 1, y + 1), (x + w - 1, y + h - 1), (x + 1, y + h - 1)], fill=C[dark] + (255,))

    # 胎侧外圈 / 内圈、轮辋：大面保留基色（像素圆各块截取位置不同，随机点会拼成花斑）；层次靠几何（胎面带 / 胎侧台阶、辋面内凹）
    region("rubber", lambda i, j: "rubber")
    region("bead", lambda i, j: "bead")
    region("rim", lambda i, j: "rim")
    # 胎面：只在中间一道 2 px 纵槽（像素圆格子已经够碎，不再加横纹）
    region("tread", lambda i, j: "groove" if i in (15, 16) else "tread")
    # 轮毂：暗一档金属，竖纹
    region("hub", lambda i, j: "hub_d" if i % 3 == 0 else "hub")
    # 中心盖：黄铜，中间一点暗、左上亮
    region("cap", lambda i, j: "cap_d" if (i, j) in ((7, 7), (8, 8)) else "cap_l" if (i, j) in ((7, 8), (8, 7)) else "cap")
    # 托架：安山色金属块 + 斜边 + 铆钉
    region("carrier", lambda i, j: "carrier")
    bevel("carrier", "carrier_l", "carrier_d")
    x, y, _, _ = TILES["carrier"]
    for i, j in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px(x + i, y + j, "rivet")
    # 摆臂 / 立柱
    region("arm", lambda i, j: "arm_l" if j % 4 == 0 else "arm")
    bevel("arm", "arm_l", "arm_d")
    region("upright", lambda i, j: "upright_d" if i % 4 == 3 else "upright")
    bevel("upright", "upright_l", "upright_d")
    # 弹簧：铜色，上亮下暗
    region("spring", lambda i, j: "spring_l" if j % 3 == 0 else "spring_d" if j % 3 == 2 else "spring")
    region("rod", lambda i, j: "rod_d" if i in (0, 15) else "rod")
    # 滑槽底：暗底 + 两条竖导轨
    _, _, w, _ = TILES["slot"]
    region("slot", lambda i, j: "rail" if i == 0 else "rail_d" if i == w - 1 else "slot")
    return img
