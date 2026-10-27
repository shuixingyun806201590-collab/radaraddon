"""电磁弹射器原创像素贴图：128×64，8×4 格材质，每格 16×16（1 模型像素 = 1 贴图像素），全不透明。

配色参照航母飞行甲板（深灰防滑涂层、白色虚线、黄黑警示）与舰船机电设备（铜绕组、海军灰机壳）；
画法按 TK-ART-001：每种材质自己的色阶，大面安静、边角与功能件承担对比，纹理方向表达材质。没有拷贝任何第三方贴图。
"""
import math
import random

from PIL import Image, ImageDraw

COLS, ROWS = 8, 4
W, H = COLS * 16, ROWS * 16
# 材质 → 贴图格（行主序）
TILES = {
    "deck": 0, "deck_track": 1, "deck_start": 2, "deck_end": 3, "slot": 4, "rail": 5, "stator": 6, "casing": 7,
    "hazard": 8, "brake": 9, "panel": 10, "screen": 11, "lamp": 12, "cabinet": 13, "vent": 14, "knob": 15,
    "housing": 16, "endplate": 17, "fins": 18, "cage": 19, "rotor": 20, "rotor_rim": 21, "hub": 22, "shuttle": 23,
    "shuttle_dark": 24, "grease": 25,
}

C = {
    # 飞行甲板：深灰防滑涂层（偏冷）
    "deck": (70, 74, 80), "deck_d": (62, 65, 70), "deck_l": (84, 88, 94), "deck_grit": (84, 88, 94),
    "paint_w": (214, 216, 210), "paint_w_d": (176, 178, 172), "paint_y": (222, 184, 46), "paint_y_d": (178, 146, 34),
    "light_a": (255, 196, 92), "light_rim": (40, 42, 46),
    # 槽 / 导轨
    "slot": (30, 32, 36), "slot_d": (20, 21, 24), "slot_l": (46, 48, 54),
    "rail": (168, 174, 180), "rail_d": (120, 126, 132), "rail_l": (210, 214, 218),
    # 直线电机定子：铜绕组 + 硅钢片
    "copper": (184, 112, 58), "copper_d": (138, 80, 40), "copper_l": (214, 146, 86),
    "lam": (88, 92, 100), "lam_d": (64, 68, 74),
    # 槽体机壳：海军灰
    "steel": (112, 118, 124), "steel_d": (88, 93, 99), "steel_l": (136, 142, 148), "rivet": (74, 78, 84),
    # 警示 / 制动
    "yellow": (226, 186, 40), "black": (30, 30, 32), "red": (168, 40, 36), "red_d": (118, 26, 24),
    # 控制台
    "cab": (82, 92, 104), "cab_d": (64, 72, 82), "cab_l": (104, 114, 126),
    "panel": (54, 60, 68), "panel_d": (40, 44, 50), "panel_l": (72, 80, 90),
    "scr": (16, 34, 26), "scr_l": (110, 230, 140), "scr_m": (48, 132, 76), "bezel": (34, 38, 44),
    "g_on": (90, 230, 110), "a_on": (250, 180, 50), "r_on": (236, 64, 54), "off": (60, 62, 66),
    # 储能飞轮
    "house": (78, 92, 104), "house_d": (60, 72, 82), "house_l": (100, 114, 126),
    "fin": (52, 58, 64), "fin_l": (76, 84, 92),
    "rotor_cu": (190, 120, 64), "rotor_st": (150, 156, 162), "rotor_d": (96, 100, 106), "magnet": (52, 54, 60),
    # 梭车：安全黄 + 油污
    "shut": (228, 184, 36), "shut_d": (176, 138, 24), "shut_l": (246, 214, 96), "grease": (62, 56, 44),
}


def tile_origin(name):
    i = TILES[name]
    return (i % COLS) * 16, (i // COLS) * 16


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

    def grit(x, y, n=18):
        """防滑涂层：成组的小颗粒（不是满屏噪点）；甲板钢板缝在每格上边。"""
        for _ in range(n):
            i, j = rnd.randrange(16), rnd.randrange(1, 16)
            px(x + i, y + j, "deck_grit" if rnd.random() < 0.6 else "deck_d")
        d.line([(x, y), (x + 15, y)], fill=C["deck_d"] + (255,))

    def deck_lights(x, y):
        """弹射轨道两侧的嵌入式中线灯（槽在 x 6..9）：每格两盏，琥珀色，带暗边。"""
        for cz in (3, 11):
            for cx in (4, 11):
                rect(x + cx - 0, y + cz - 1, x + cx, y + cz + 1, "light_rim")
                px(x + cx, y + cz, "light_a")

    def dashes(x, y):
        """槽边白色虚线（x 5、x 10）：4 px 实 4 px 空。"""
        for j in range(16):
            if (j // 4) % 2 == 0:
                px(x + 5, y + j, "paint_w")
                px(x + 10, y + j, "paint_w")

    # ---- 甲板 ----
    x, y = fill("deck", "deck")
    grit(x, y, 14)
    x, y = fill("deck_track", "deck")
    grit(x, y, 10)
    dashes(x, y)
    deck_lights(x, y)
    # 起点：后缘黄色横线（挂钩线）+ 牵制杆座（暗方块 + 螺栓）+ 指向弹射方向的白色箭头
    x, y = fill("deck_start", "deck")
    grit(x, y, 8)
    dashes(x, y)
    rect(x, y + 13, x + 15, y + 14, "paint_y")
    d.line([(x, y + 15), (x + 15, y + 15)], fill=C["paint_y_d"] + (255,))
    for cx in (1, 12):
        rect(x + cx, y + 8, x + cx + 2, y + 11, "deck_d")
        px(x + cx, y + 8, "rivet")
        px(x + cx + 2, y + 11, "rivet")
    for ax in (2, 13):  # 槽两侧白色人字箭头，尖朝 −Z（贴图上方）= 弹射方向
        for k, dy in ((-2, 5), (-1, 4), (0, 3), (1, 4), (2, 5)):
            px(x + ax + k, y + dy, "paint_w")
    # 末端：前半黄黑斜纹（梭车制动区），后半甲板
    x, y = fill("deck_end", "deck")
    grit(x, y, 6)
    dashes(x, y)
    for j in range(8):
        for i in range(16):
            px(x + i, y + j, "yellow" if ((i + j) // 3) % 2 == 0 else "black")
    d.line([(x, y + 8), (x + 15, y + 8)], fill=C["paint_y_d"] + (255,))
    # ---- 槽内 ----
    x, y = fill("slot", "slot")
    for i in (0, 15):
        d.line([(x + i, y), (x + i, y + 15)], fill=C["slot_l"] + (255,))
    d.line([(x + 7, y), (x + 7, y + 15)], fill=C["slot_d"] + (255,))
    d.line([(x + 8, y), (x + 8, y + 15)], fill=C["slot_d"] + (255,))
    for j in range(2, 16, 6):
        px(x + 3, y + j, "slot_l")
        px(x + 12, y + j, "slot_l")
    # 导轨：抛光钢，纵向高光
    x, y = fill("rail", "rail")
    for j in range(16):
        col = "rail_l" if j in (3, 4) else ("rail_d" if j in (0, 13, 14, 15) else "rail")
        d.line([(x, y + j), (x + 15, y + j)], fill=C[col] + (255,))
    # 定子（槽体侧面剖面）：硅钢片框 + 竖向铜绕组端部
    x, y = fill("stator", "lam")
    rect(x, y, x + 15, y + 2, "lam_d")
    rect(x, y + 13, x + 15, y + 15, "lam_d")
    for i in range(0, 16, 3):
        rect(x + i, y + 4, x + i + 1, y + 11, "copper")
        px(x + i, y + 4, "copper_l")
        px(x + i + 1, y + 11, "copper_d")
    d.line([(x, y + 3), (x + 15, y + 3)], fill=C["lam"] + (255,))
    # 槽体机壳：横筋 + 铆钉
    x, y = fill("casing", "steel")
    bevel(x, y, "steel_l", "steel_d")
    for j in (5, 10):
        d.line([(x + 1, y + j), (x + 14, y + j)], fill=C["steel_d"] + (255,))
        d.line([(x + 1, y + j + 1), (x + 14, y + j + 1)], fill=C["steel_l"] + (255,))
    for i in range(2, 15, 4):
        px(x + i, y + 2, "rivet")
        px(x + i, y + 13, "rivet")
    # 警示条
    x, y = fill("hazard", "yellow")
    for j in range(16):
        for i in range(16):
            if ((i + j) // 3) % 2 == 0:
                px(x + i, y + j, "black")
    # 制动缓冲块：暗红 + 黑色压条
    x, y = fill("brake", "red")
    bevel(x, y, "red", "red_d")
    for j in range(2, 16, 4):
        d.line([(x + 1, y + j), (x + 14, y + j)], fill=C["red_d"] + (255,))
    rect(x + 6, y, x + 9, y + 15, "black")
    # ---- 控制台 ----
    x, y = fill("panel", "panel")
    bevel(x, y, "panel_l", "panel_d")
    for i, col in ((2, "g_on"), (4, "off"), (6, "a_on"), (8, "off"), (10, "off"), (12, "r_on")):
        rect(x + i, y + 2, x + i + 1, y + 3, col)
    for i in range(2, 14, 3):  # 一排按键
        rect(x + i, y + 6, x + i + 1, y + 7, "panel_l")
        px(x + i + 1, y + 7, "panel_d")
    rect(x + 2, y + 10, x + 5, y + 13, "bezel")  # 末速选择旋钮座
    px(x + 3, y + 11, "rail_l")
    rect(x + 10, y + 10, x + 13, y + 13, "red")  # 红色"暂停"T 柄
    rect(x + 11, y + 9, x + 12, y + 10, "red_d")
    x, y = fill("screen", "bezel")
    rect(x + 1, y + 1, x + 14, y + 14, "scr")
    for i in range(2, 14):  # 速度—行程曲线 v ∝ √s（屏上画的是弹射剖面）
        j = int(round(12 - 9 * math.sqrt((i - 2) / 11)))
        px(x + i, y + j, "scr_l")
        px(x + i, y + 13, "scr_m")
    for j in range(3, 13, 3):
        px(x + 2, y + j, "scr_m")
    x, y = fill("lamp", "panel_d")
    for k, col in enumerate(("g_on", "a_on", "r_on")):
        rect(x + 2 + 4 * k, y + 5, x + 4 + 4 * k, y + 10, "bezel")
        rect(x + 3 + 4 * k - 1, y + 6, x + 3 + 4 * k, y + 9, col)
    x, y = fill("cabinet", "cab")
    bevel(x, y, "cab_l", "cab_d")
    d.line([(x + 1, y + 8), (x + 14, y + 8)], fill=C["cab_d"] + (255,))
    for (i, j) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px(x + i, y + j, "rivet")
    rect(x + 6, y + 4, x + 9, y + 5, "cab_l")  # 把手
    x, y = fill("vent", "cab_d")
    for j in range(2, 15, 2):
        d.line([(x + 2, y + j), (x + 13, y + j)], fill=C["panel_d"] + (255,))
    bevel(x, y, "cab_l", "panel_d")
    x, y = fill("knob", "bezel")
    d.ellipse((x + 3, y + 3, x + 12, y + 12), fill=C["rail_d"] + (255,))
    d.ellipse((x + 5, y + 5, x + 10, y + 10), fill=C["rail"] + (255,))
    rect(x + 7, y + 3, x + 8, y + 7, "black")
    # ---- 储能飞轮 ----
    x, y = fill("housing", "house")
    bevel(x, y, "house_l", "house_d")
    for k in range(8):  # 螺栓圈
        a = k * math.pi / 4
        px(x + int(round(7.5 + 5.5 * math.cos(a))), y + int(round(7.5 + 5.5 * math.sin(a))), "rivet")
    d.ellipse((x + 5, y + 5, x + 10, y + 10), fill=C["house_d"] + (255,))
    x, y = fill("endplate", "fin")
    bevel(x, y, "fin_l", "black")
    for (i, j) in ((2, 2), (13, 2), (2, 13), (13, 13), (7, 1), (1, 7), (14, 8), (8, 14)):
        px(x + i, y + j, "rail_d")
    x, y = fill("fins", "fin")
    for i in range(0, 16, 2):
        d.line([(x + i, y), (x + i, y + 15)], fill=C["fin_l"] + (255,))
    x, y = fill("cage", "yellow")  # 防护笼：黄色（转动件警示）
    for j in range(16):
        if j % 4 == 0:
            d.line([(x, y + j), (x + 15, y + j)], fill=C["paint_y_d"] + (255,))
    # 转子端面：8 个扇区铜 / 钢交替（转起来看得出），外圈永磁体，内圈轮毂
    x, y = fill("rotor", "rotor_st")
    for j in range(16):
        for i in range(16):
            dx, dy = i - 7.5, j - 7.5
            r = math.hypot(dx, dy)
            sector = int(((math.atan2(dy, dx) + math.pi) / (2 * math.pi)) * 8) % 8
            if r > 6.6:
                col = "magnet" if (sector % 2 == 0) else "rotor_d"
            elif r > 2.4:
                col = "rotor_cu" if sector % 2 == 0 else "rotor_st"
            else:
                col = "rotor_d"
            px(x + i, y + j, col)
    x, y = fill("rotor_rim", "magnet")
    for i in range(0, 16, 4):
        rect(x + i, y + 1, x + i + 1, y + 14, "rotor_st")
    d.line([(x, y), (x + 15, y)], fill=C["rotor_d"] + (255,))
    d.line([(x, y + 15), (x + 15, y + 15)], fill=C["rotor_d"] + (255,))
    x, y = fill("hub", "rotor_d")
    d.ellipse((x + 4, y + 4, x + 11, y + 11), fill=C["rail"] + (255,))
    d.ellipse((x + 6, y + 6, x + 9, y + 9), fill=C["rotor_d"] + (255,))
    # ---- 梭车 ----
    x, y = fill("shuttle", "shut")
    bevel(x, y, "shut_l", "shut_d")
    for i in (4, 11):
        px(x + i, y + 4, "grease")
        px(x + i, y + 11, "grease")
    d.line([(x + 1, y + 8), (x + 14, y + 8)], fill=C["shut_d"] + (255,))
    x, y = fill("shuttle_dark", "lam_d")
    bevel(x, y, "lam", "black")
    for i in range(2, 15, 4):
        px(x + i, y + 7, "rail")
    x, y = fill("grease", "grease")
    for _ in range(12):
        px(x + rnd.randrange(16), y + rnd.randrange(16), "black")
    return img
