"""舰载阻拦索（AG-1）原创像素贴图：128×64，8×4 格材质，每格 16×16（1 模型像素 = 1 贴图像素），全不透明。

配色参照航母飞行甲板（深灰防滑涂层、黄黑警示）、阻拦索（涂油钢丝绳）、尾钩（舰载机浅灰机身、钩臂钢件、磨亮的钩头）
与菲涅尔透镜（黑色灯箱，琥珀 / 红色竖排光格、绿色基准灯、红色复飞灯）；画法按 TK-ART-001。没有拷贝任何第三方贴图。
透镜灯座位置与 Java 渲染器 LandingLensRenderer 的灯位常量一致（tools/ai/test_arrest_assets.py 核对）。
"""
import random

from PIL import Image, ImageDraw

COLS, ROWS = 8, 4
W, H = COLS * 16, ROWS * 16
# 材质 → 贴图格（行主序）。cable / support / light 三格被 Java 渲染器直接引用（ArrestQuads.TILE_*），改号要同步。
TILES = {
    "deck": 0, "steel": 1, "sheave": 2, "cable": 3, "support": 4, "hook_arm": 5, "hook_point": 6, "hull": 7,
    "hull_well": 8, "lens_frame": 9, "lens_face": 10, "light": 11, "deck_sheave": 12, "hazard": 13, "fairlead": 14,
}

# 透镜正面灯位（px；横 h：−8..8 向右为正，竖 y：0..16），= LandingLensRenderer 常量
LENS_CELL_HALF_W, LENS_CELL_Y0, LENS_CELL_H, LENS_CELLS, LENS_RED_CELLS = 2.0, 3.0, 1.0, 9, 2
LENS_DATUM_Y, LENS_DATUM_H = 7.5, (3.5, 5.5)
LENS_WAVE_H0, LENS_WAVE_H1, LENS_WAVE_Y0, LENS_WAVE_Y1 = 5.0, 7.0, 9.0, 13.0

C = {
    "deck": (70, 74, 80), "deck_d": (62, 65, 70), "deck_grit": (84, 88, 94),
    "yellow": (226, 186, 40), "yellow_d": (178, 146, 34), "black": (30, 30, 32),
    "steel": (112, 118, 124), "steel_d": (88, 93, 99), "steel_l": (136, 142, 148), "rivet": (74, 78, 84),
    "polish": (196, 200, 204), "polish_d": (150, 154, 158), "groove": (58, 60, 64),
    # 钢丝绳：涂油的镀锌钢，股线斜纹
    "rope": (148, 150, 146), "rope_d": (98, 100, 96), "rope_l": (188, 190, 184),
    # 索支架（弓形弹簧板）：黄漆
    "sup": (214, 176, 48), "sup_d": (160, 128, 30), "sup_l": (236, 206, 98),
    # 尾钩：钩臂钢件 + 黑白警示段，钩头磨亮
    "arm": (150, 156, 162), "arm_l": (178, 184, 190), "arm_w": (206, 210, 214),
    "point": (84, 86, 90), "point_d": (56, 58, 62), "point_l": (176, 178, 180),
    # 舰载机机身：浅灰低可视涂装
    "hull": (150, 158, 166), "hull_d": (128, 136, 144), "hull_l": (168, 176, 184), "hull_well": (64, 68, 74),
    # 透镜：黑色灯箱、不亮的灯座
    "frame": (46, 50, 52), "frame_d": (32, 34, 36), "frame_l": (66, 70, 74), "face": (18, 19, 20),
    "amber_off": (92, 62, 18), "red_off": (96, 26, 22), "green_off": (24, 80, 34), "sep": (10, 10, 11),
    "white": (255, 255, 255),
}


def tile_origin(name):
    i = TILES[name]
    return (i % COLS) * 16, (i // COLS) * 16


def lens_pixels():
    """透镜正面（模型朝北，灯箱正面 x 1..15、y 2..16）不亮灯座占的贴图像素 {(列, 行): 颜色名}。
    北面 UV：列 u = 16 − x（迎面看从左到右 = h + 8），行 v = 16 − y。"""
    out = {}

    def rect(h0, h1, y0, y1, col):
        for c in range(int(round(8 + h0)), int(round(8 + h1))):
            for r in range(int(round(16 - y1)), int(round(16 - y0))):
                out[(c, r)] = col

    for k in range(LENS_CELLS):
        y0 = LENS_CELL_Y0 + k * LENS_CELL_H
        rect(-LENS_CELL_HALF_W, LENS_CELL_HALF_W, y0, y0 + LENS_CELL_H, "red_off" if k < LENS_RED_CELLS else "amber_off")
    for h in LENS_DATUM_H:
        rect(-h - 0.5, -h + 0.5, LENS_DATUM_Y - 0.5, LENS_DATUM_Y + 0.5, "green_off")
        rect(h - 0.5, h + 0.5, LENS_DATUM_Y - 0.5, LENS_DATUM_Y + 0.5, "green_off")
    rect(-LENS_WAVE_H1, -LENS_WAVE_H0, LENS_WAVE_Y0, LENS_WAVE_Y1, "red_off")
    rect(LENS_WAVE_H0, LENS_WAVE_H1, LENS_WAVE_Y0, LENS_WAVE_Y1, "red_off")
    return out


def paint():
    img = Image.new("RGBA", (W, H), (0, 0, 0, 255))
    d = ImageDraw.Draw(img)
    rnd = random.Random(20261027)  # 确定性：同输入同字节

    def fill(name, col):
        x, y = tile_origin(name)
        d.rectangle((x, y, x + 15, y + 15), fill=C[col] + (255,))
        return x, y

    def px(x, y, col):
        d.point((x, y), fill=C[col] + (255,))

    def rect(x0, y0, x1, y1, col):
        d.rectangle((x0, y0, x1, y1), fill=C[col] + (255,))

    def bevel(x, y, light, dark):
        d.line([(x, y + 15), (x, y), (x + 15, y)], fill=C[light] + (255,))
        d.line([(x + 15, y + 1), (x + 15, y + 15), (x + 1, y + 15)], fill=C[dark] + (255,))

    def grit(x, y, n):
        for _ in range(n):
            i, j = rnd.randrange(16), rnd.randrange(1, 16)
            px(x + i, y + j, "deck_grit" if rnd.random() < 0.6 else "deck_d")
        d.line([(x, y), (x + 15, y)], fill=C["deck_d"] + (255,))

    # ---- 甲板 ----
    x, y = fill("deck", "deck")
    grit(x, y, 14)
    # 滑轮座顶面：朝索一侧（北，贴图上方）黄黑警示带 + 钢索入甲板的槽口
    x, y = fill("deck_sheave", "deck")
    grit(x, y, 8)
    for j in range(4):
        for i in range(16):
            px(x + i, y + j, "yellow" if ((i + j) // 2) % 2 == 0 else "black")
    d.line([(x, y + 4), (x + 15, y + 4)], fill=C["yellow_d"] + (255,))
    rect(x + 7, y + 4, x + 8, y + 6, "groove")
    # ---- 钢件 ----
    x, y = fill("steel", "steel")
    bevel(x, y, "steel_l", "steel_d")
    for i in range(2, 15, 4):
        px(x + i, y + 2, "rivet")
        px(x + i, y + 13, "rivet")
    d.line([(x + 1, y + 8), (x + 14, y + 8)], fill=C["steel_d"] + (255,))
    # 导缆滑轮：磨亮的辊子，绳槽两道
    x, y = fill("sheave", "polish")
    for j in range(16):
        col = "polish_d" if j in (0, 1, 14, 15) else ("polish" if j not in (6, 9) else "groove")
        d.line([(x, y + j), (x + 15, y + j)], fill=C[col] + (255,))
    for i in range(0, 16, 4):
        px(x + i, y + 3, "polish_d")
        px(x + i + 2, y + 12, "polish_d")
    # 钢丝绳：股线斜纹（沿 v 是索长方向，Java 渲染器按长度拉 v）
    x, y = fill("cable", "rope")
    for j in range(16):
        for i in range(16):
            k = (i + j) % 4
            px(x + i, y + j, "rope_l" if k == 0 else ("rope_d" if k == 3 else "rope"))
    # 索支架：黄漆弹簧板
    x, y = fill("support", "sup")
    bevel(x, y, "sup_l", "sup_d")
    for j in (5, 10):
        d.line([(x + 1, y + j), (x + 14, y + j)], fill=C["sup_d"] + (255,))
    # 导缆器铸件
    x, y = fill("fairlead", "steel_d")
    bevel(x, y, "steel", "rivet")
    for (i, j) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px(x + i, y + j, "polish_d")
    d.line([(x + 2, y + 8), (x + 13, y + 8)], fill=C["groove"] + (255,))
    # 警示
    x, y = fill("hazard", "yellow")
    for j in range(16):
        for i in range(16):
            if ((i + j) // 3) % 2 == 0:
                px(x + i, y + j, "black")
    # ---- 尾钩 ----
    # 钩臂：浅灰涂装的钢管臂身。臂只有 1.8 px 粗，侧面取第 7–8 行、顶 / 底面取第 7–8 列：上沿一道高光、其余素面，
    # 不画花纹（细杆上的斜纹会碎成锯齿）
    x, y = fill("hook_arm", "arm_l")
    d.line([(x, y + 7), (x + 15, y + 7)], fill=C["arm_w"] + (255,))
    d.line([(x + 7, y), (x + 7, y + 15)], fill=C["arm_w"] + (255,))
    for i in (0, 15):
        d.line([(x, y + i), (x + 15, y + i)], fill=C["arm"] + (255,))
    x, y = fill("hook_point", "point")
    bevel(x, y, "point_l", "point_d")
    for i in range(16):  # 下沿（钩尖、拖甲板那一面）磨亮
        px(x + i, y + 14, "point_l")
        px(x + i, y + 15, "polish")
    for (i, j) in ((4, 5), (11, 5), (4, 10), (11, 10)):
        px(x + i, y + j, "point_d")
    x, y = fill("hull", "hull")
    bevel(x, y, "hull_l", "hull_d")
    for i in (5, 10):
        d.line([(x + i, y + 1), (x + i, y + 14)], fill=C["hull_d"] + (255,))
    for j in range(2, 15, 3):
        px(x + 2, y + j, "hull_d")
        px(x + 13, y + j, "hull_d")
    x, y = fill("hull_well", "hull")
    bevel(x, y, "hull_l", "hull_d")
    rect(x + 6, y + 3, x + 9, y + 15, "hull_well")   # 钩臂收纳槽（沿 z 往后）
    d.line([(x + 5, y + 3), (x + 5, y + 15)], fill=C["hull_d"] + (255,))
    d.line([(x + 10, y + 3), (x + 10, y + 15)], fill=C["hull_l"] + (255,))
    # ---- 菲涅尔透镜 ----
    x, y = fill("lens_frame", "frame")
    bevel(x, y, "frame_l", "frame_d")
    for (i, j) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px(x + i, y + j, "frame_l")
    x, y = fill("lens_face", "face")
    for (c, r), col in sorted(lens_pixels().items()):
        px(x + c, y + r, col)
    for k in range(LENS_CELLS):  # 光格之间的黑隔条（竖排的上下分界不画，像素已一格一行，隔条画在左右）
        r = int(round(16 - LENS_CELL_Y0 - (k + 1) * LENS_CELL_H))
        px(x + 5, y + r, "sep")
        px(x + 10, y + r, "sep")
    x, y = fill("light", "white")
    return img
