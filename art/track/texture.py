"""TR-1 履带原创贴图（R2：参照用户给的“迷彩面包现代战争”模组的美术风格）：64×64，每模型像素 1 个贴图像素（MC 密度），全不透明。

风格要点（只学风格，没有拷贝该模组任何贴图）：
- 浅沙色装甲配色（底色约 (205,193,156)，±4 的柔和噪点），暗处用灰橄榄 / 近黑点缀；
- 面板是“内嵌板”：外圈 1 px 左上亮、右下暗，内圈 1 px 左上暗、右下亮（凹进去的板），角上一颗螺栓；
- 圆形件是 8 边形叠层（黑胶轮 + 凸出的沙色轮盘 + 八角轮毂盖），面是纯色——转了 45° 的块上像素圈对不齐，细节靠几何叠层；
- 履带板暗灰，胶垫近黑，连接器 / 导向齿钢灰。
区域位置由 layout() 按固定顺序货架排布（确定性）。
"""
import math
import random

from PIL import Image, ImageDraw

from geometry import TEX

C = {
    "hi": (242, 226, 191), "lt": (223, 210, 173), "base": (205, 193, 156), "md": (190, 177, 140), "dk": (168, 153, 111),
    "dd": (132, 122, 95), "olive": (53, 56, 39), "black": (30, 29, 25),
    "rubber": (40, 40, 36), "rubber_lt": (60, 59, 53),
    "steel": (112, 110, 102), "steel_lt": (150, 147, 137), "steel_dk": (80, 78, 72), "steel_dd": (58, 57, 52),
}


def regions():
    return [("skirt", 17, 11), ("skirt_plain", 8, 8), ("plate_in", 16, 16), ("plate_out", 16, 16), ("tan_top", 16, 16), ("tan_dark", 16, 16),
            ("tan_edge", 16, 16), ("fender", 16, 16), ("rail", 16, 4), ("lip", 16, 4),
            ("pad", 12, 4), ("shoe_in", 12, 4), ("shoe_side", 12, 4), ("axle", 12, 4),
            ("rubber", 4, 4), ("rubber_flat", 4, 4), ("rim_road", 4, 4), ("rim_idler", 4, 4), ("spr_root", 4, 4),
            ("steel", 4, 4), ("tooth", 4, 4), ("conn", 4, 4), ("horn", 4, 4), ("hub", 8, 8), ("hub_dark", 8, 8),
            ("arm", 12, 4), ("arm_end", 4, 4), ("tbar", 4, 4),
            ("vv_cast", 4, 4)]   # VV-3 名字排最后：图集里接在最后一格后面，别的区域位置不变


def layout():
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
DECALS = set()


def paint():
    img = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 255))
    d = ImageDraw.Draw(img)
    rnd = random.Random(193)

    def jit(col, amp=4):
        return tuple(max(0, min(255, c + rnd.randint(-amp, amp))) for c in C[col])

    def rect(name, fn):
        x0, y0, w, h = TILES[name]
        for j in range(h):
            for i in range(w):
                col = fn(i, j, w, h)
                d.point((x0 + i, y0 + j), fill=(col if isinstance(col, tuple) else C[col]) + (255,))

    def inset(i, j, w, h, fill="base", bolts=True):
        """内嵌板：外圈左上亮 / 右下暗，内圈左上暗 / 右下亮，角上螺栓。"""
        if i == 0 or j == 0:
            return "hi" if i + j < (w + h) // 2 else "lt"
        if i == w - 1 or j == h - 1:
            return "md"
        if w > 4 and h > 4:
            if i == 1 or j == 1:
                return "md"
            if i == w - 2 or j == h - 2:
                return "lt"
            if bolts and (i, j) in ((2, 2), (w - 3, 2), (2, h - 3), (w - 3, h - 3)):
                return "dd"
        return jit(fill)

    # 轮子：纯色（8 边形各块转了不同角度，像素圈对不齐；细节靠叠层几何）
    rect("rubber_flat", lambda i, j, w, h: "rubber")
    rect("rim_road", lambda i, j, w, h: "lt")
    rect("rim_idler", lambda i, j, w, h: "md")
    rect("spr_root", lambda i, j, w, h: "steel_dk")

    # 侧裙：u = 离车头前沿（z −9）的距离，v = 15 − y；每格一块内嵌板（格界 z −8 / 8），上下各一排螺栓
    def skirt(i, j, w, h):
        z = -9.0 + i + 0.5
        k = int(math.floor(z + 8.0)) if z >= -8.0 else -1   # 本格内 0..15
        if k < 0:
            return "hi" if j == 0 else "lt" if j < h - 1 else "md"
        return inset(k, j, 16, h, bolts=False) if not (j == 2 and k % 3 == 1) else "dd"
    rect("skirt", skirt)
    # 安装板内侧面：内嵌板 + 中心轴孔（暗圈 + 黑孔）
    def plate_in(i, j, w, h):
        r = math.hypot(i + 0.5 - 8, j + 0.5 - 8)
        if r < 2.2:
            return "black"
        if r < 3.2:
            return "olive"
        if r < 4.2:
            return "dk"
        return inset(i, j, w, h)
    rect("plate_in", plate_in)
    rect("plate_out", lambda i, j, w, h: inset(i, j, w, h, "md", False))
    # 顶面（俯视成片相接）：素色底 + 柔和噪点，不画内嵌框（R2 的框 / 横纹在一排格子上连成“梯子”，TR-2 去掉）
    rect("tan_top", lambda i, j, w, h: jit("base", 3))
    rect("tan_dark", lambda i, j, w, h: jit("dk", 3))
    rect("tan_edge", lambda i, j, w, h: "lt" if j == 0 else "dk" if j == h - 1 else jit("md", 3))
    rect("fender", lambda i, j, w, h: jit("base", 3))
    # 车头斜切板：素板（斜着贴内嵌框会断成一道亮线）
    rect("skirt_plain", lambda i, j, w, h: jit("base", 4))
    rect("rail", lambda i, j, w, h: "hi" if j == 0 else "md" if j == h - 1 else jit("lt", 3))
    rect("lip", lambda i, j, w, h: "lt" if j == 0 else "dd" if j == h - 1 else jit("dk", 3))
    # 履带板：外表面两块胶垫（中间钢条），内表面钢，侧面暗钢 + 销
    rect("pad", lambda i, j, w, h: "steel_dk" if abs(i + 0.5 - w / 2) < 1.5 else "rubber_lt" if j == 0 else "rubber")
    rect("shoe_in", lambda i, j, w, h: "steel_lt" if j == 0 else "steel_dk" if j == h - 1 else "steel")
    rect("shoe_side", lambda i, j, w, h: "steel_lt" if (i, j) in ((5, 1), (6, 1)) else "steel_dd" if j == h - 1 else "steel_dk")
    rect("axle", lambda i, j, w, h: "steel_lt" if j == 0 else "steel_dk" if j == h - 1 else "steel")
    rect("rubber", lambda i, j, w, h: "rubber_lt" if j == 0 else "rubber")
    rect("steel", lambda i, j, w, h: "steel_lt" if j == 0 else "steel")
    rect("tooth", lambda i, j, w, h: "steel_lt" if i == 0 else "steel" if i < 3 else "steel_dk")
    rect("conn", lambda i, j, w, h: "steel_lt" if (i + j) % 3 == 0 else "steel")
    rect("horn", lambda i, j, w, h: "steel_lt" if j == 0 else "steel_dk")
    # TR-3 扭杆摆臂：暗钢锻件（上亮下暗、两颗螺栓）；臂端暗；扭杆端头：钢灰花键（亮暗相间）
    rect("arm", lambda i, j, w, h: "steel_lt" if j == 0 else "steel_dd" if j == h - 1 else "steel" if i in (2, w - 3) and j == 1 else "steel_dk")
    rect("arm_end", lambda i, j, w, h: "steel_dd")
    rect("tbar", lambda i, j, w, h: "steel_lt" if (i + j) % 2 == 0 else "steel_dk")
    # VV-3 谢尔曼 VVSS 两臂：素色暗钢铸件（用户「太脏了」：不用花键 / 端面花纹）
    rect("vv_cast", lambda i, j, w, h: "steel_dk")
    # 八角轮毂盖：沙色，外圈亮、中心一颗暗螺母
    rect("hub", lambda i, j, w, h: "dd" if 3 <= i <= 4 and 3 <= j <= 4 else "hi" if i == 0 or j == 0 else "md" if i == w - 1 or j == h - 1 else "lt")
    rect("hub_dark", lambda i, j, w, h: "black" if 3 <= i <= 4 and 3 <= j <= 4 else "lt" if i == 0 or j == 0 else "dd" if i == w - 1 or j == h - 1 else "dk")
    return img


MARK_W, MARK_H = 32, 16


def paint_mark():
    """履带印贴图（灰度 + 透明度，颜色由渲染时按地面方块的地图色染）：左半 16 列 = 履带板压痕（一块板 = 16 行 = 0.25 m，
    两块胶垫中间一道浅的钢条、板缝浅）；右半 = 急刹 / 打滑的拖痕（沿行进方向的条纹）。"""
    img = Image.new("RGBA", (MARK_W, MARK_H), (0, 0, 0, 0))
    rnd = random.Random(77)
    for j in range(MARK_H):
        for i in range(16):
            if j >= 13:
                a = 30
            elif 7 <= i <= 8:
                a = 105
            elif i in (0, 15):
                a = 120
            else:
                a = 175 + rnd.randint(-12, 12)
            v = 34 + rnd.randint(-6, 6)
            img.putpixel((i, j), (v, v, v, a))
        for i in range(16):
            streak = (i * 7 + 3) % 5
            a = 0 if i in (0, 15) else 120 + 18 * streak + rnd.randint(-6, 6)
            v = 30 + 4 * streak
            img.putpixel((16 + i, j), (v, v, v, max(0, min(255, a))))
    return img
