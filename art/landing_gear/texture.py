"""起落架原创像素贴图：64×64，4×4 格材质，每格 16×16，全不透明。

风格参照本仓库车辆美术（1 模型像素 = 1 贴图像素，暗边/亮边做体积），颜色为常见军机起落架配色：
浅灰支柱、镀铬活塞杆、锌铬黄绿舱内、红边舱门、黑色轮胎。没有拷贝任何第三方贴图。
"""
import math
from PIL import Image, ImageDraw

from geometry import TILES

C = {
    "hull": (150, 156, 160), "hull_d": (118, 124, 129), "hull_l": (176, 181, 184), "rivet": (98, 103, 108),
    "well": (126, 138, 92), "well_d": (98, 108, 70), "well_l": (150, 160, 112),
    "red": (178, 42, 38), "red_d": (130, 28, 26),
    "strut": (200, 203, 205), "strut_d": (160, 164, 168), "strut_l": (226, 228, 230),
    "chrome": (214, 222, 228), "chrome_d": (150, 160, 170), "chrome_l": (250, 252, 255),
    "rubber": (38, 38, 40), "rubber_d": (24, 24, 26), "rubber_l": (64, 64, 66),
    "rim": (180, 184, 188), "rim_d": (120, 124, 128),
    "dark": (70, 74, 78), "dark_d": (48, 50, 54), "dark_l": (96, 100, 104),
    "yellow": (220, 180, 40), "black": (28, 28, 30),
    "copper": (168, 104, 60), "copper_d": (120, 70, 40),
    "pipe": (60, 110, 160), "pipe_d": (40, 76, 112),
    "lamp": (250, 244, 210), "lamp_d": (200, 190, 140),
}


def tile_origin(name):
    idx = TILES[name]
    return (idx % 4) * 16, (idx // 4) * 16


def paint():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 255))
    d = ImageDraw.Draw(img)

    def fill(name, col):
        x, y = tile_origin(name)
        d.rectangle((x, y, x + 15, y + 15), fill=C[col] + (255,))
        return x, y

    def px(x, y, col):
        d.point((x, y), fill=C[col] + (255,))

    def bevel(x, y, light, dark):
        d.line([(x, y + 15), (x, y), (x + 15, y)], fill=C[light] + (255,))
        d.line([(x + 15, y + 1), (x + 15, y + 15), (x + 1, y + 15)], fill=C[dark] + (255,))

    # 机身蒙皮：面板线 + 铆钉
    x, y = fill("hull", "hull")
    bevel(x, y, "hull_l", "hull_d")
    d.line([(x + 1, y + 7), (x + 14, y + 7)], fill=C["hull_d"] + (255,))
    for i in range(2, 15, 3):
        px(x + i, y + 2, "rivet")
        px(x + i, y + 12, "rivet")
    # 舱内（锌铬底漆）：框条
    x, y = fill("well", "well")
    for i in (3, 8, 13):
        d.line([(x + i, y), (x + i, y + 15)], fill=C["well_d"] + (255,))
        d.line([(x + i + 1, y), (x + i + 1, y + 15)], fill=C["well_l"] + (255,))
    # 舱门外侧：机身色 + 红边
    x, y = fill("door_out", "hull")
    d.rectangle((x, y, x + 15, y + 1), fill=C["red"] + (255,))
    d.rectangle((x, y + 14, x + 15, y + 15), fill=C["red"] + (255,))
    d.rectangle((x, y, x + 1, y + 15), fill=C["red"] + (255,))
    d.rectangle((x + 14, y, x + 15, y + 15), fill=C["red"] + (255,))
    d.line([(x + 2, y + 2), (x + 13, y + 2)], fill=C["hull_l"] + (255,))
    for i in range(3, 14, 3):
        px(x + i, y + 4, "rivet")
        px(x + i, y + 11, "rivet")
    # 舱门内侧：红色（起落架舱门内侧常涂红）+ 减重孔
    x, y = fill("door_in", "red")
    for cx in (4, 11):
        for cy in (4, 11):
            d.ellipse((x + cx - 2, y + cy - 2, x + cx + 1, y + cy + 1), fill=C["red_d"] + (255,))
    # 支柱：竖向明暗
    x, y = fill("strut", "strut")
    for i in range(16):
        col = "strut_l" if i in (3, 4) else ("strut_d" if i in (0, 13, 14, 15) else "strut")
        d.line([(x + i, y), (x + i, y + 15)], fill=C[col] + (255,))
    d.line([(x, y + 15), (x + 15, y + 15)], fill=C["strut_d"] + (255,))
    # 镀铬：中间高光条
    x, y = fill("chrome", "chrome")
    for i in range(16):
        col = "chrome_l" if 6 <= i <= 8 else ("chrome_d" if i in (0, 1, 14, 15) else "chrome")
        d.line([(x + i, y), (x + i, y + 15)], fill=C[col] + (255,))
    # 胎面：横纹
    x, y = fill("tread", "rubber")
    for j in range(0, 16, 4):
        d.line([(x, y + j), (x + 15, y + j)], fill=C["rubber_d"] + (255,))
    d.line([(x + 7, y), (x + 7, y + 15)], fill=C["rubber_l"] + (255,))
    d.line([(x + 8, y), (x + 8, y + 15)], fill=C["rubber_d"] + (255,))
    # 胎侧：圆盘（胎 → 轮辋 → 轮毂）
    x, y = fill("tire_side", "rubber")
    for j in range(16):
        for i in range(16):
            r = math.hypot(i - 7.5, j - 7.5)
            if r > 7.6:
                col = "rubber_d"
            elif r > 6.3:
                col = "rubber" if r < 7.0 else "rubber_l"
            elif r > 4.8:
                col = "rim" if (i + j) % 5 else "rim_d"
            elif r > 2.2:
                col = "rim_d" if r > 4.2 else "rim"
            else:
                col = "dark"
            px(x + i, y + j, col)
    # 轮毂盖：螺栓圈
    x, y = fill("hub", "rim")
    for k in range(6):
        a = k * math.pi / 3
        px(x + int(round(7.5 + 4.2 * math.cos(a))), y + int(round(7.5 + 4.2 * math.sin(a))), "dark")
    d.ellipse((x + 6, y + 6, x + 9, y + 9), fill=C["chrome_l"] + (255,))
    # 深色金属
    x, y = fill("dark", "dark")
    bevel(x, y, "dark_l", "dark_d")
    # 黄黑警示条
    x, y = fill("stripe", "yellow")
    for j in range(16):
        for i in range(16):
            if ((i + j) // 3) % 2 == 0:
                px(x + i, y + j, "black")
    # 刹车盘
    x, y = fill("brake", "copper")
    for j in range(0, 16, 2):
        d.line([(x, y + j), (x + 15, y + j)], fill=C["copper_d"] + (255,))
    # 扭力臂：深一点的漆
    x, y = fill("link", "strut_d")
    bevel(x, y, "strut", "dark")
    # 液压管：蓝色
    x, y = fill("pipe", "pipe")
    for i in range(0, 16, 4):
        d.line([(x + i, y), (x + i, y + 15)], fill=C["pipe_d"] + (255,))
    # 灯
    x, y = fill("lamp", "lamp")
    d.ellipse((x + 3, y + 3, x + 12, y + 12), fill=C["lamp_d"] + (255,))
    d.ellipse((x + 5, y + 5, x + 10, y + 10), fill=C["lamp"] + (255,))
    # 加强筋
    x, y = fill("rib", "red_d")
    bevel(x, y, "red", "black")
    return img
