#!/usr/bin/env python3
"""PL-008 A1 操作台美术方向稿生成器（离线，PIL + numpy）。

输出（相对本目录）：
  scheme_a.png / scheme_b.png / scheme_c.png  三套方案效果图（每套一页）
  compare_distance.png                         三套在 4/8/16/32 格视距下的对比
  textures_draft/<scheme>/*.png                原生分辨率贴图草稿（不进 src）

约定：部件贴图密度 32 texel/方块（4×4 格 → 每格 8×8 texel）；
面板大面 16 texel/方块，预览时 2× 最近邻放大与部件对齐。
只出设计稿，不是游戏资源。
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FONT_PATH = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"
D = 32          # 部件 texel/方块
CELL = D // 4   # 每格 8 texel


def font(sz):
    try:
        return ImageFont.truetype(FONT_PATH, sz)
    except OSError:
        return ImageFont.load_default()


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


# ---------------------------------------------------------------- 调色板
# 每种材质 4 阶：深缝 / 暗面 / 基色 / 亮边（TK-ART-001）
SCHEMES = {
    "a": dict(
        key="a", name="方案 A「П-18 灰绿」", short="照片还原",
        blurb="照片里的浅灰绿机柜 + 黑胶木旋钮 + 镀铬拨杆；线缆一律黑橡胶，只在两端套色环、端子座圈上色。最像参考照片，安静不花。",
        panel=["#3E4840", "#5F6B61", "#8A978A", "#AEBAAB"],
        desk=["#3A443C", "#58645A", "#7F8C80", "#A3AFA1"],
        knob=["#151514", "#262521", "#3B3833", "#5E5A52"],
        bezel=["#4E5355", "#7E8587", "#AEB4B5", "#DDE2E1"],   # 镀铬
        rubber=["#161816", "#262926", "#383C38", "#4A4F4A"],
        plate=["#1B1E1B", "#A9B0A3"],
        cable_mode="band", outline=None, speckle=0,
        seat=["#3A2018", "#5A3326", "#7A4733", "#9A6248"],
    ),
    "b": dict(
        key="b", name="方案 B「舰灰黄铜」", short="接本模组现有界面",
        blurb="深海军灰机柜 + 黄铜表圈/端子圈（取 RadarGuiTheme 的 C_NAVY / C_BRASS）；线缆是整根彩色编织布套。和现有雷达 GUI 一脉相承，更'舰载'。",
        panel=["#1E262E", "#2F3B47", "#45535F", "#66778A"],
        desk=["#1B232A", "#2B3640", "#3F4C58", "#5D6E7F"],
        knob=["#121212", "#22201C", "#36322C", "#585248"],
        bezel=["#5E4820", "#9C7C3A", "#C4A35A", "#E8D5A0"],   # 黄铜
        rubber=["#141617", "#24282A", "#363B3E", "#4A5054"],
        plate=["#0E1418", "#C4A35A"],
        cable_mode="braid", outline=None, speckle=0,
        seat=["#1C2228", "#2C353E", "#3E4A55", "#56636F"],
    ),
    "c": dict(
        key="c", name="方案 C「军绿色码」", short="远看最清楚",
        blurb="橄榄锤纹漆机柜、部件一律 1 texel 黑描边、帽子放大；线缆整根饱和色 + 端子色块。16 格外仍能分清部件和线种，最'游戏'，苏式味道最淡。",
        panel=["#2A2F20", "#424A33", "#5B6645", "#78855F"],
        desk=["#262B1D", "#3C4430", "#535D40", "#6F7B58"],
        knob=["#0E0F0C", "#1E1F1A", "#34352E", "#5A5B50"],
        bezel=["#3C4040", "#6A7070", "#9AA0A0", "#CED4D2"],
        rubber=["#0E100B", "#1E211A", "#30342A", "#43483B"],
        plate=["#12140E", "#D8D2A8"],
        cable_mode="solid", outline="#0E100B", speckle=1,
        seat=["#2A2F20", "#424A33", "#5B6645", "#78855F"],
    ),
}

# 推荐版：A 柜体 + 线身改暗色整根（视频线仍黑身琥珀环）
SCHEMES["a_plus"] = dict(SCHEMES["a"], key="a_plus", name="推荐 A+「П-18 灰绿 + 暗色整根线」", short="A 的柜体，线种远看可辨",
                         blurb="与方案 A 相同，只把线身从全黑改为信号色的暗三阶（视频线保留黑身 + 琥珀色环）。接线决定功能，排错时要远看分得清线。",
                         tint_cable=True)

# 信号类型（D0 未定稿前的建议；D0 改了按 D0）
SIGNALS = {
    "PWR": dict(name="电源", col=["#5A1610", "#8E2A22", "#C4392C", "#E86A58"], w=3, solid="#D23B2A"),
    "BIT": dict(name="开关量", col=["#5E4A0C", "#9C7C16", "#C9A227", "#EDD36A"], w=2, solid="#E8B820"),
    "ANA": dict(name="模拟量", col=["#12304E", "#1F5288", "#2F6FA8", "#6EA6D8"], w=2, solid="#2E7FD6"),
    "VID": dict(name="视频", col=["#3A2408", "#8A5410", "#E0902A", "#FFC266"], w=4, solid="#1C1C1C"),
}

LAMP = {  # 关 / 开 / 热点
    "green": ["#1E3420", "#3FCF5A", "#B8FFC4"],
    "amber": ["#3A2A10", "#FFAA30", "#FFE2A8"],
    "red":   ["#3A1414", "#F0503E", "#FFC0B0"],
    "white": ["#2E2E2A", "#E8E4D0", "#FFFFFF"],
}
BTN = {
    "red":   ["#4A120E", "#8E241C", "#C4392C", "#E86A58"],
    "black": ["#0E0E0E", "#1E1E1C", "#33322E", "#56544E"],
    "grey":  ["#4A4E4E", "#6E7474", "#969C9C", "#C2C8C6"],
}
GAUGE_FACE = ["#8C8470", "#C9C1A6", "#E6DFC8", "#F6F1E2"]
NEEDLE = "#B0281E"
PHOS_PREVIEW = "#FFA826"


# ---------------------------------------------------------------- 像素工具
class Px:
    def __init__(self, w, h, bg=(0, 0, 0, 0)):
        self.im = Image.new("RGBA", (w, h), bg)
        self.p = self.im.load()
        self.w, self.h = w, h

    def set(self, x, y, c):
        x, y = int(x), int(y)
        if 0 <= x < self.w and 0 <= y < self.h:
            if isinstance(c, str):
                c = hx(c)
            if len(c) == 4 and c[3] < 255:
                o = self.p[x, y]
                a = c[3] / 255
                c = tuple(int(o[i] * (1 - a) + c[i] * a) for i in range(3)) + (max(o[3], c[3]),)
            self.p[x, y] = c

    def rect(self, x0, y0, x1, y1, c):  # 含端点
        for y in range(int(y0), int(y1) + 1):
            for x in range(int(x0), int(x1) + 1):
                self.set(x, y, c)

    def disk(self, cx, cy, r, c, shade=None):
        """cx,cy 可为 .5；shade=(暗, 亮) 给左上亮右下暗的边。"""
        for y in range(int(cy - r - 1), int(cy + r + 2)):
            for x in range(int(cx - r - 1), int(cx + r + 2)):
                dx, dy = x + 0.5 - cx, y + 0.5 - cy
                d = math.hypot(dx, dy)
                if d <= r:
                    col = c
                    if shade and d > r - 1.0:
                        col = shade[1] if (dx + dy) < 0 else shade[0]
                    self.set(x, y, col)

    def ring(self, cx, cy, r0, r1, c):
        for y in range(int(cy - r1 - 1), int(cy + r1 + 2)):
            for x in range(int(cx - r1 - 1), int(cx + r1 + 2)):
                d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
                if r0 < d <= r1:
                    self.set(x, y, c)

    def line(self, x0, y0, x1, y1, c, w=1):
        n = int(max(abs(x1 - x0), abs(y1 - y0)) * 2) + 1
        for i in range(n + 1):
            t = i / n
            x, y = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t
            if w == 1:
                self.set(math.floor(x), math.floor(y), c)
            else:
                self.rect(math.floor(x - w / 2 + .5), math.floor(y - w / 2 + .5),
                          math.floor(x - w / 2 + .5) + w - 1, math.floor(y - w / 2 + .5) + w - 1, c)

    def outline(self, c):
        """给不透明像素外圈描 1 texel 边（方案 C）。"""
        src = self.im.copy().load()
        for y in range(self.h):
            for x in range(self.w):
                if src[x, y][3] == 0:
                    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                        xx, yy = x + dx, y + dy
                        if 0 <= xx < self.w and 0 <= yy < self.h and src[xx, yy][3] > 0:
                            self.p[x, y] = hx(c)
                            break


def up(im, s):
    return im.resize((im.width * s, im.height * s), Image.NEAREST)


# ---------------------------------------------------------------- 贴图：面板
def tex_panel(S, desk=False):
    """16×16 面板大面：外框亮边/深缝 + 安静基色 + 四角螺钉。"""
    pal = S["desk" if desk else "panel"]
    c = Px(16, 16)
    c.rect(0, 0, 15, 15, pal[2])
    import random
    rnd = random.Random(8 if desk else 7)
    for y in range(1, 15):          # 竖向轻微拉丝：只用相邻色阶，低对比
        for x in range(1, 15):
            if rnd.random() < (0.10 if not S["speckle"] else 0.22):
                c.set(x, y, pal[1] if S["speckle"] and rnd.random() < .5 else pal[3] if not S["speckle"] else pal[3])
    if not S["speckle"]:
        c.rect(1, 1, 14, 14, pal[2])
        for x in (3, 7, 11):
            for y in range(2, 14):
                if rnd.random() < 0.18:
                    c.set(x, y, pal[3][:])
    c.rect(0, 0, 15, 0, pal[3]); c.rect(0, 0, 0, 15, pal[3])
    c.rect(0, 15, 15, 15, pal[0]); c.rect(15, 0, 15, 15, pal[0])
    c.rect(1, 14, 14, 14, pal[1]); c.rect(14, 1, 14, 14, pal[1])
    for x, y in ((1, 1), (13, 1), (1, 13), (13, 13)):
        c.set(x + 1, y + 1, pal[0]); c.set(x, y, pal[3])
    return c.im


def tex_panel_side(S):
    pal = S["panel"]
    c = Px(16, 16)
    c.rect(0, 0, 15, 15, pal[1])
    for y in range(3, 13, 2):   # 百叶
        c.rect(3, y, 12, y, pal[0])
        c.rect(3, y - 1, 12, y - 1, pal[2])
    c.rect(0, 0, 15, 0, pal[2]); c.rect(0, 15, 15, 15, pal[0])
    return c.im


# ---------------------------------------------------------------- 贴图：端子
def port(c, x, y, sig, S):
    """端子 2×2 texel（=1/16 块），座圈按信号色。x,y 为左上。"""
    col = SIGNALS[sig]["col"]
    if S["cable_mode"] == "braid":
        c.rect(x - 1, y - 1, x + 2, y + 2, S["bezel"][1])
        c.set(x - 1, y - 1, S["bezel"][3])
        c.rect(x, y, x + 1, y + 1, col[2]); c.set(x + 1, y + 1, "#0A0A0A")
    elif S["cable_mode"] == "solid":
        c.rect(x - 1, y - 1, x + 2, y + 2, SIGNALS[sig]["solid"] if sig != "VID" else "#E0902A")
        c.rect(x, y, x + 1, y + 1, "#0A0A0A"); c.set(x, y, "#5A5A5A")
    else:
        c.rect(x, y, x + 1, y + 1, col[2]); c.set(x + 1, y + 1, "#0A0A0A"); c.set(x, y, col[3])


# ---------------------------------------------------------------- 贴图：部件（面向玩家的正视图）
def knob(S, ang=0.0, sig="ANA"):
    """1 格 8×8。ang：-135..+135°，0=朝上。"""
    c = Px(8, 8)
    k = S["knob"]
    skirt = S["bezel"] if S["key"] == "b" else k
    c.disk(3.5, 3.5, 3.6 if S["key"] != "c" else 3.9, skirt[1], shade=(skirt[0], skirt[3] if S["key"] == "b" else skirt[2]))
    c.disk(3.5, 3.5, 2.5, k[2], shade=(k[0], k[3]))
    a = math.radians(ang)
    ex, ey = 3.5 + math.sin(a) * 3.0, 3.5 - math.cos(a) * 3.0
    c.line(3.5, 3.5, ex, ey, "#E8E4D0")
    if S["outline"]:
        c.outline(S["outline"])
    port(c, 6, 6, sig, S)
    return c.im


def toggle(S, on=True, sig="BIT"):
    c = Px(8, 8)
    b = S["bezel"]
    c.rect(2, 3, 5, 6, b[1]); c.rect(2, 3, 5, 3, b[3]); c.rect(5, 3, 5, 6, b[0]); c.rect(3, 4, 4, 5, b[0])
    if on:   # 拨上
        c.rect(3, 0, 4, 4, b[2]); c.rect(3, 0, 3, 3, b[3]); c.rect(3, 0, 4, 0, "#F2F4F2")
    else:    # 拨下
        c.rect(3, 4, 4, 7, b[2]); c.rect(3, 4, 3, 6, b[3]); c.rect(3, 7, 4, 7, "#F2F4F2")
        c.rect(3, 4, 4, 4, b[1])
    if S["outline"]:
        c.outline(S["outline"])
    port(c, 6, 6, sig, S)
    return c.im


def button(S, color="red", pressed=False, sig="BIT"):
    c = Px(8, 8)
    r = S["rubber"] if S["key"] != "b" else S["bezel"]
    c.rect(0, 0, 6, 6, r[1]); c.rect(0, 0, 6, 0, r[3]); c.rect(0, 0, 0, 6, r[2]); c.rect(6, 0, 6, 6, r[0]); c.rect(0, 6, 6, 6, r[0])
    p = BTN[color]
    if pressed:
        c.rect(1, 1, 5, 5, r[0]); c.rect(2, 2, 5, 5, p[1]); c.rect(2, 2, 2, 5, p[0])
    else:
        c.rect(1, 1, 5, 5, p[2]); c.rect(1, 1, 5, 1, p[3]); c.rect(1, 1, 1, 5, p[3]); c.rect(5, 2, 5, 5, p[1]); c.rect(2, 5, 5, 5, p[1])
        c.set(2, 2, "#FFFFFF" if color != "black" else p[3])
    if S["outline"]:
        c.outline(S["outline"])
    port(c, 6, 6, sig, S)
    return c.im


def lamp(S, color="green", on=False, sig="BIT"):
    c = Px(8, 8)
    b = S["bezel"]
    c.disk(3.5, 3.5, 3.6, b[1], shade=(b[0], b[3]))
    L = LAMP[color]
    if on:
        c.disk(3.5, 3.5, 2.2, L[1])
        c.rect(3, 2, 3, 3, L[2]); c.set(2, 2, L[2])
    else:
        c.disk(3.5, 3.5, 2.2, L[0])
        c.set(2, 2, "#6A6A62")
    if S["outline"]:
        c.outline(S["outline"])
    port(c, 6, 6, sig, S)
    return c.im


def handwheel(S, ang=0.0, sig="ANA"):
    """2×2 格 16×16。"""
    c = Px(16, 16)
    k = S["knob"]; b = S["bezel"]
    c.ring(7.5, 7.5, 5.2, 7.4, k[2])
    c.ring(7.5, 7.5, 6.6, 7.4, k[1])
    c.ring(7.5, 7.5, 5.2, 5.9, k[3])
    for i in range(3):
        a = math.radians(ang + i * 120)
        c.line(7.5, 7.5, 7.5 + math.sin(a) * 5.4, 7.5 - math.cos(a) * 5.4, b[1], w=1)
    c.disk(7.5, 7.5, 1.9, b[2], shade=(b[0], b[3]))
    a = math.radians(ang + 60)
    hxp, hyp = 7.5 + math.sin(a) * 6.3, 7.5 - math.cos(a) * 6.3
    c.disk(hxp, hyp, 1.6, "#B0281E" if S["key"] == "c" else k[3], shade=(k[0], "#E8E4D0"))
    if S["outline"]:
        c.outline(S["outline"])
    port(c, 14, 14, sig, S)
    return c.im


def gauge(S, val=0.5, sig="ANA"):
    """2×1 格 16×8。val 0..1 → 指针 -50..+50°。"""
    c = Px(16, 8)
    r = S["rubber"] if S["key"] != "b" else S["bezel"]
    c.rect(0, 0, 15, 7, r[1]); c.rect(0, 0, 15, 0, r[3]); c.rect(0, 7, 15, 7, r[0]); c.rect(15, 0, 15, 7, r[0])
    g = GAUGE_FACE
    c.rect(1, 1, 13, 6, g[2]); c.rect(1, 1, 13, 1, g[3]); c.rect(1, 6, 13, 6, g[1])
    for i in range(7):
        a = math.radians(-50 + i * 100 / 6)
        c.set(7 + math.sin(a) * 5.4, 7 - math.cos(a) * 5.0, "#2A2A26" if i % 3 else "#000000")
    c.rect(9, 2, 12, 2, "#B0281E")  # 红区
    a = math.radians(-50 + 100 * val)
    c.line(7, 6.5, 7 + math.sin(a) * 4.8, 6.5 - math.cos(a) * 4.6, NEEDLE)
    if S["outline"]:
        c.outline(S["outline"])
    port(c, 14, 6, sig, S)
    return c.im


def crt_frame(S, kind="ppi", lit=True):
    """显示部件外框。ppi=2×2 面板 64×64；b=2×2 面板 64×64；a=1 面板 32×32。"""
    n = 32 if kind == "a" else 64
    c = Px(n, n)
    b = S["bezel"] if S["key"] not in ("a", "a_plus") else S["panel"]
    rb = S["rubber"]
    if kind == "b":
        c.rect(4, 4, n - 5, n - 5, b[2]); c.rect(4, 4, n - 5, 4, b[3]); c.rect(4, 4, 4, n - 5, b[3])
        c.rect(n - 5, 4, n - 5, n - 5, b[0]); c.rect(4, n - 5, n - 5, n - 5, b[0])
        c.rect(9, 9, n - 10, n - 10, rb[1]); c.rect(10, 10, n - 11, n - 11, rb[0])
        scr = (12, 12, n - 13, n - 13)
        for x, y in ((6, 6), (n - 7, 6), (6, n - 7), (n - 7, n - 7)):
            c.set(x, y, b[0]); c.set(x - 1, y - 1, b[3])
    else:
        R = n / 2 - 1.5
        cx = n / 2
        c.disk(cx, cx, R, b[2], shade=(b[0], b[3]))
        c.ring(cx, cx, R - 1.2, R - 0.2, b[1])
        c.disk(cx, cx, R * 0.86, rb[1]); c.disk(cx, cx, R * 0.86 - 1, rb[0])
        scr = None
        for i in range(4):
            a = math.radians(45 + 90 * i)
            x, y = cx + math.cos(a) * (R - 2.6), cx + math.sin(a) * (R - 2.6)
            c.set(x, y, b[0]); c.set(x - 1, y - 1, b[3])
    # 屏幕：灭屏 / 亮屏示意（真画面由 D4 画布叠加）
    phos = hx(PHOS_PREVIEW)
    bg = hx("#0E0B07") if lit else hx("#141612")
    if kind == "b":
        x0, y0, x1, y1 = scr
        c.rect(x0, y0, x1, y1, bg)
        if lit:
            for gx in range(x0, x1 + 1, 8):
                c.rect(gx, y0, gx, y1, tuple(int(phos[i] * .18 + bg[i] * .82) for i in range(3)) + (255,))
            c.rect(x0 + 20, y0 + 14, x0 + 21, y0 + 14, phos); c.rect(x0 + 27, y0 + 25, x0 + 28, y0 + 25, phos)
        c.rect(x0, y0, x1, y0, rb[2])  # 玻璃上沿反光
    else:
        cx = n / 2; R = (n / 2 - 1.5) * 0.86 - 1.6
        c.disk(cx, cx, R, bg)
        if lit and kind == "ppi":
            for rr in (R * .33, R * .66):
                c.ring(cx, cx, rr - .5, rr + .3, tuple(int(phos[i] * .22 + bg[i] * .78) for i in range(3)) + (255,))
            for i in range(60):   # 扫描扇
                a = math.radians(140 - i * 1.0)
                t = 1 - i / 60
                col = tuple(int(phos[k] * (0.12 + 0.75 * t ** 3) + bg[k] * (1 - 0.12 - 0.75 * t ** 3)) for k in range(3)) + (255,)
                c.line(cx, cx, cx + math.cos(a) * R, cx + math.sin(a) * R, col)
            c.rect(cx + 7, cx + 5, cx + 8, cx + 5, phos)
        elif lit and kind == "a":
            base = cx + R * .35
            for x in range(int(cx - R + 2), int(cx + R - 1)):
                y = base - (9 if abs(x - cx - 3) < 1 else 2 if abs(x - cx - 3) < 2 else (1 if (x * 7) % 5 == 0 else 0))
                c.set(x, y, phos)
        # 玻璃反光：左上一小弧，低亮度
        for i in range(10):
            a = math.radians(200 + i * 5)
            c.set(cx + math.cos(a) * (R - 2), cx + math.sin(a) * (R - 2), (255, 255, 255, 46))
    p = "VID"
    port(c, n - 3, n - 3, p, S)
    return c.im


def core_front(S):
    """核心方块正面 32×32（2× 密度绘制以容纳端子排）。"""
    c = Px(32, 32)
    pal = S["panel"]
    c.im.paste(up(tex_panel(S), 2), (0, 0))
    c.rect(4, 4, 27, 9, S["plate"][0])
    for x in range(6, 22, 2):
        c.set(x, 6, S["plate"][1]); c.set(x, 7, S["plate"][1]) if x % 4 == 0 else None
    c.im.alpha_composite(lamp(S, "green", True), (21, 2))
    sigs = ["PWR", "BIT", "BIT", "ANA", "ANA", "VID"]
    for row in range(2):
        y = 14 + row * 6
        c.rect(4, y - 2, 27, y + 3, S["rubber"][1])
        c.rect(4, y - 2, 27, y - 2, S["rubber"][3])
        for i, s in enumerate(sigs):
            port(c, 6 + i * 4, y, s, S)
    c.im.alpha_composite(lamp(S, "amber", True), (22, 24))
    c.im.alpha_composite(toggle(S, True), (4, 24))
    return c.im


def seat_side(S):
    """席位椅侧视 16×24（1 格宽 1.5 高的示意；靠背到 1 块高）。"""
    c = Px(20, 28)
    s = S["seat"]; m = S["bezel"] if S["key"] == "b" else S["panel"]
    c.rect(8, 15, 9, 24, m[1]); c.rect(8, 15, 8, 24, m[3])            # 立柱
    for x0, x1 in ((2, 9), (8, 16)):
        c.line(x0, 26, x1, 24, m[0], w=2)                               # 星形脚
    c.rect(2, 26, 3, 27, S["rubber"][1]); c.rect(15, 26, 16, 27, S["rubber"][1])
    c.rect(3, 12, 15, 14, s[2]); c.rect(3, 12, 15, 12, s[3]); c.rect(3, 14, 15, 14, s[0])  # 座垫
    c.rect(1, 2, 3, 11, s[2]); c.rect(1, 2, 1, 11, s[3]); c.rect(3, 2, 3, 11, s[1])       # 靠背
    c.rect(3, 9, 5, 10, m[1])
    return c.im


def seat_front(S):
    c = Px(20, 28)
    s = S["seat"]; m = S["bezel"] if S["key"] == "b" else S["panel"]
    c.rect(9, 15, 10, 24, m[1])
    c.line(3, 26, 9, 24, m[0], w=2); c.line(16, 26, 10, 24, m[0], w=2)
    c.rect(2, 26, 3, 27, S["rubber"][1]); c.rect(16, 26, 17, 27, S["rubber"][1])
    c.rect(2, 2, 17, 10, s[2]); c.rect(2, 2, 17, 2, s[3]); c.rect(2, 10, 17, 10, s[0])
    for x in range(4, 17, 4):
        c.rect(x, 3, x, 9, s[1])     # 软包缝线
    c.rect(1, 11, 18, 14, s[2]); c.rect(1, 11, 18, 11, s[3]); c.rect(1, 14, 18, 14, s[0])
    return c.im


# ---------------------------------------------------------------- 线缆
def catenary(p0, p1, sag, n):
    pts = []
    for i in range(n + 1):
        t = i / n
        x = p0[0] + (p1[0] - p0[0]) * t
        y = p0[1] + (p1[1] - p0[1]) * t + 4 * sag * t * (1 - t)
        pts.append((x, y))
    return pts


def sag_for(L_blocks):
    """规范：中点下垂 = clamp(0.12·L + 0.06, 0.06, 0.6) 块。"""
    return max(0.06, min(0.6, 0.12 * L_blocks + 0.06))


def draw_cable(c, p0, p1, sig, S, dens=D):
    L = math.hypot(p1[0] - p0[0], p1[1] - p0[1]) / dens
    sag = sag_for(L) * dens
    n = max(4, min(24, math.ceil(L * 4)))
    pts = catenary(p0, p1, sag, n)
    spec = SIGNALS[sig]
    w = spec["w"]
    mode = S["cable_mode"]
    if mode == "band" and S.get("tint_cable") and sig != "VID":
        sh = spec["col"][0:3]
    elif mode == "band":
        sh = ["#1C1D1B", "#2E302D", "#454842"]
    elif mode == "braid":
        sh = spec["col"][1:]
    else:
        base = hx(spec["solid"])
        sh = [tuple(int(v * .55) for v in base[:3]) + (255,), base, tuple(min(255, int(v * 1.25 + 30)) for v in base[:3]) + (255,)]
    total = 0
    seglen = [math.hypot(pts[i + 1][0] - pts[i][0], pts[i + 1][1] - pts[i][1]) for i in range(n)]
    Ltot = sum(seglen)
    for i in range(n):
        (x0, y0), (x1, y1) = pts[i], pts[i + 1]
        m = int(max(abs(x1 - x0), abs(y1 - y0)) * 2) + 1
        for j in range(m + 1):
            t = j / m
            x, y = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t
            s = total + seglen[i] * t
            for k in range(w):
                yy = math.floor(y - w / 2 + .5) + k
                col = sh[1]
                if k == 0:
                    col = sh[2]
                elif k == w - 1:
                    col = sh[0]
                if mode == "braid" and (int(s) + k) % 3 == 0:
                    col = sh[0]
                if mode == "solid" and sig == "VID" and k == w // 2 and int(s) % 6 < 3:
                    col = hx("#E0902A")
                c.set(math.floor(x), yy, col)
        total += seglen[i]
    if mode == "band":   # 两端色环（各 3 texel）
        col = spec["col"][2]
        for (x, y), (xn, yn) in ((pts[0], pts[1]), (pts[-1], pts[-2])):
            d = math.hypot(xn - x, yn - y) or 1
            for j in range(1, 4):
                xx, yy = x + (xn - x) / d * j, y + (yn - y) / d * j
                for k in range(w):
                    c.set(math.floor(xx), math.floor(yy - w / 2 + .5) + k, col)
        _ = Ltot


# ---------------------------------------------------------------- 组装正视图
# 坐标单位：texel（D=32/块）。竖板 4 宽 × 2 高；台面 4 块俯视画在下面。
def build_console(S, with_cables=True):
    W, Hv, Hd = 4, 2, 1
    gap = 12   # 竖板与台面俯视之间留空（示意，不是世界距离）
    core_w = 32
    c = Px(W * D + core_w + 8, (Hv + Hd) * D + gap, (0, 0, 0, 0))
    pv = up(tex_panel(S), 2)
    pd = up(tex_panel(S, desk=True), 2)
    for bx in range(W):
        for by in range(Hv):
            c.im.paste(pv, (bx * D, by * D))
        c.im.paste(pd, (bx * D, Hv * D + gap))
    ports = []   # (x,y,sig)

    def put(im, cx, cy, block=(0, 0), desk=False):
        ox = block[0] * D + cx * CELL
        oy = (Hv * D + gap if desk else block[1] * D) + cy * CELL
        c.im.alpha_composite(im, (ox, oy))
        return ox, oy, im.width, im.height

    def reg(r, sig):
        ox, oy, w, h = r
        ports.append((ox + w - 1.5, oy + h - 1.5, sig))

    # 面板 (0,0)：A 显（整块）
    reg(put(crt_frame(S, "a"), 0, 0, (0, 0)), "VID")
    # 面板 (0,1)：接收机 3 旋钮 + 仪表 + 3 拨杆
    for i, a in enumerate((-60, 30, 110)):
        reg(put(knob(S, a), i, 0, (0, 1)), "ANA")
    reg(put(gauge(S, 0.62), 0, 2, (0, 1)), "ANA")
    put(lamp(S, "amber", True), 3, 0, (0, 1))
    for i, on in enumerate((True, False, True)):
        reg(put(toggle(S, on), i, 3, (0, 1)), "BIT")
    reg(put(lamp(S, "red", False), 3, 3, (0, 1)), "BIT")
    # 面板 (1..2, 0..1)：PPI 2×2 块
    reg(put(crt_frame(S, "ppi"), 0, 0, (1, 0)), "VID")
    # 面板 (3,0)：发射机 灯 + 拨杆
    for i, (col, on) in enumerate((("green", True), ("amber", True), ("red", False))):
        reg(put(lamp(S, col, on), i, 0, (3, 0)), "BIT")
    for i, on in enumerate((True, True)):
        reg(put(toggle(S, on), i, 2, (3, 0)), "BIT")
    reg(put(knob(S, -20), 3, 2, (3, 0)), "ANA")
    # 面板 (3,1)：目标指示
    reg(put(lamp(S, "red", True), 0, 0, (3, 1)), "BIT")
    reg(put(lamp(S, "green", False), 1, 0, (3, 1)), "BIT")
    reg(put(button(S, "black"), 0, 2, (3, 1)), "BIT")
    reg(put(button(S, "black", True), 1, 2, (3, 1)), "BIT")
    reg(put(button(S, "red"), 2, 2, (3, 1)), "BIT")
    reg(put(toggle(S, False), 3, 2, (3, 1)), "BIT")
    # 台面（俯视）
    reg(put(handwheel(S, 20), 1, 1, (1, 0), desk=True), "ANA")
    reg(put(handwheel(S, 75), 1, 1, (2, 0), desk=True), "ANA")
    reg(put(button(S, "red"), 1, 1, (0, 0), desk=True), "BIT")
    reg(put(toggle(S, True), 2, 1, (0, 0), desk=True), "BIT")
    reg(put(knob(S, -90), 0, 1, (3, 0), desk=True), "ANA")
    reg(put(knob(S, 45), 2, 1, (3, 0), desk=True), "ANA")
    reg(put(lamp(S, "amber", True), 3, 1, (3, 0), desk=True), "BIT")
    # 核心：放在右侧（竖板第二行旁）
    core = core_front(S)
    cx0, cy0 = W * D + 8, D
    c.im.alpha_composite(core, (cx0, cy0))
    core_ports = {"PWR": [], "BIT": [], "ANA": [], "VID": []}
    sigs = ["PWR", "BIT", "BIT", "ANA", "ANA", "VID"]
    for row in range(2):
        for i, s in enumerate(sigs):
            core_ports[s].append((cx0 + 6 + i * 4 + .5, cy0 + 14 + row * 6 + .5))
    if with_cables:
        # 只画一部分，示意悬垂：取每面板一根到核心的同类端子
        pick = [ports[0], ports[1], ports[4], ports[8], ports[9], ports[11], ports[15], ports[19], ports[20]]
        k = {s: 0 for s in core_ports}
        cab = Px(c.w, c.h)
        for (x, y, s) in pick:
            tgt = core_ports[s][k[s] % len(core_ports[s])]
            k[s] += 1
            draw_cable(cab, (x, y), tgt, s, S)
        c.im.alpha_composite(cab.im)
    return c.im


# ---------------------------------------------------------------- 页面
BG = (22, 24, 22, 255)
FG = (220, 224, 214, 255)
MUTE = (150, 158, 146, 255)
ACC = (255, 168, 38, 255)


def text(d, xy, s, sz=18, fill=FG):
    d.text(xy, s, font=font(sz), fill=fill)


def page(S):
    Wp, Hp = 2400, 1820
    pg = Image.new("RGBA", (Wp, Hp), BG)
    d = ImageDraw.Draw(pg)
    text(d, (40, 26), "PL-008 · A1 操作台方向稿", 22, ACC)
    text(d, (40, 58), S["name"] + " — " + S["short"], 40)
    text(d, (40, 112), S["blurb"], 20, MUTE)

    con = build_console(S)
    sc = 6
    pg.alpha_composite(up(con, sc), (40, 160))
    text(d, (40, 160 + con.height * sc + 8), "整台正视（4×2 竖板 + 右侧核心）｜下方：4 块台面俯视｜只画了部分线缆示意悬垂；原生 32 texel/块，×6 最近邻", 16, MUTE)

    tile = up(tex_panel(S), 2)

    def onpanel(im, s):
        w, h = im.width, im.height
        big = Image.new("RGBA", (w + 36, h + 36))
        for tx in range(0, w + 36, 32):
            for ty in range(0, h + 36, 32):
                big.paste(tile, (tx, ty))
        bgk = big.crop((6, 6, w + 10, h + 10))
        bgk.alpha_composite(im, (2, 2))
        return up(bgk, s)

    # 部件表
    x0, y0 = 1110, 160
    text(d, (x0, y0 - 4), "部件与状态（原生像素 ×8；右下角 2×2 为端子，色圈=信号类型）", 18, FG)
    y = y0 + 30
    rows = [
        ("旋钮 1×1 格", [knob(S, -135), knob(S, 0), knob(S, 135)], ["-135°", "0°", "+135°"]),
        ("拨杆 1×1", [toggle(S, False), toggle(S, True)], ["下/关", "上/开"]),
        ("按钮 1×1", [button(S, "red"), button(S, "red", True), button(S, "black"), button(S, "grey")], ["红·弹起", "红·按下", "黑", "灰"]),
        ("指示灯 1×1", [lamp(S, "green"), lamp(S, "green", True), lamp(S, "amber", True), lamp(S, "red", True), lamp(S, "white", True)], ["绿·灭", "绿·亮", "琥珀", "红", "白"]),
    ]
    for label, ims, caps in rows:
        text(d, (x0, y + 24), label, 18)
        for i, im in enumerate(ims):
            pg.alpha_composite(onpanel(im, 8), (x0 + 150 + i * 104, y))
            text(d, (x0 + 150 + i * 104, y + 100), caps[i], 13, MUTE)
        y += 126
    text(d, (x0, y + 40), "手轮 2×2", 18)
    for i, a in enumerate((0, 40, 80)):
        pg.alpha_composite(onpanel(handwheel(S, a), 5), (x0 + 150 + i * 106, y))
    text(d, (x0 + 150, y + 104), "连续转动（模型绕面法线转，贴图不换）", 13, MUTE)
    text(d, (x0 + 500, y + 40), "仪表 2×1", 18)
    for i, v in enumerate((0.0, 0.5, 1.0)):
        pg.alpha_composite(onpanel(gauge(S, v), 5), (x0 + 600 + i * 104, y + 10))
    text(d, (x0 + 600, y + 76), "0% / 50% / 100%（指针 -50°..+50°）", 13, MUTE)
    y += 136
    text(d, (x0, y), "显示部件外框（灭屏 / 亮屏；屏内画面由 D4 画布叠加）", 18)
    y += 28
    pg.alpha_composite(onpanel(crt_frame(S, "a", False), 4), (x0, y))
    pg.alpha_composite(onpanel(crt_frame(S, "a", True), 4), (x0 + 150, y))
    text(d, (x0, y + 146), "A 显 1 面板", 13, MUTE)
    pg.alpha_composite(onpanel(crt_frame(S, "ppi", True), 3), (x0 + 300, y))
    text(d, (x0 + 300, y + 210), "PPI 2×2 面板", 13, MUTE)
    pg.alpha_composite(onpanel(crt_frame(S, "b", True), 3), (x0 + 520, y))
    text(d, (x0 + 520, y + 210), "B 显 2×2 面板", 13, MUTE)
    pg.alpha_composite(onpanel(crt_frame(S, "b", False), 3), (x0 + 740, y))
    text(d, (x0 + 740, y + 210), "B 显 灭屏", 13, MUTE)

    # 下半：端子与线缆、核心、席位、视距
    yb = 870
    text(d, (40, yb), "端子与线缆（线宽单位 1/16 块；中点下垂 = clamp(0.12·L+0.06, 0.06, 0.6) 块）", 20)
    cab = Px(200, 70)
    pan = up(tex_panel(S), 2)
    for i in range(7):
        cab.im.paste(pan, (i * 32, 0)); cab.im.paste(pan, (i * 32, 32))
    for i, s in enumerate(SIGNALS):
        y = 8 + i * 15
        port(cab, 6, y, s, S)
        port(cab, 190, y + 4, s, S)
        draw_cable(cab, (7.5, y + 1.5), (190.5, y + 5.5), s, S)
    pg.alpha_composite(up(cab.im.crop((0, 0, 200, 70)), 5), (40, yb + 36))
    for i, (s, v) in enumerate(SIGNALS.items()):
        lab = f"{s} {v['name']}  宽 {v['w'] / 2:g}/16"
        text(d, (1110, 1130 + i * 34), lab, 18,
             hx(v["col"][2]) if S["cable_mode"] != "solid" else hx(v["solid"] if s != "VID" else "#E0902A"))
    mode_desc = {
        "band": "黑橡胶护套，两端 3 texel 色环 + 端子座圈同色；线身一律黑，靠粗细分视频/电源",
        "braid": "整根编织布套按信号上色（斜纹 1/3 暗格）；端子黄铜外圈 + 内芯信号色",
        "solid": "整根饱和色；视频线黑底琥珀间断条；端子 4×4 色块，远看也认得出",
    }[S["cable_mode"]]
    if S.get("tint_cable"):
        mode_desc = "线身按信号色暗三阶整根上色，两端 3 texel 亮色环；视频线保留黑身 + 琥珀色环、最粗"
    text(d, (1400, 1130), mode_desc, 16, MUTE)
    text(d, (1400, 1164), "悬垂：抛物线近似悬链，n = clamp(ceil(L·4), 4, 24) 段；不做碰撞", 16, MUTE)
    text(d, (1400, 1198), "近看（≤16 格）画管状 2 面十字片；16–32 格退成 1 片；>32 格不画", 16, MUTE)

    y2 = 1300
    text(d, (40, y2), "核心方块正面", 18)
    text(d, (40, y2 + 236), "铭牌·电源灯·2×6 端子排", 14, MUTE)
    text(d, (40, y2 + 256), "天线灯·总开关", 14, MUTE)
    pg.alpha_composite(up(core_front(S), 6), (40, y2 + 30))
    text(d, (300, y2), "席位椅（侧 / 正）", 18)
    text(d, (300, y2 + 236), "座面高 9/16，靠背顶 1 块；转椅", 14, MUTE)
    pg.alpha_composite(up(seat_side(S), 7), (300, y2 + 30))
    pg.alpha_composite(up(seat_front(S), 7), (460, y2 + 30))

    # 视距
    text(d, (700, y2), "视距检查（1080p、FOV70 时每块约 = 386 / 193 / 96 / 48 px）", 18)
    xx = 700
    for dist, ppb in ((4, 96), (8, 64), (16, 32), (32, 16)):
        con2 = build_console(S)
        s2 = ppb / D
        im = con2.resize((max(1, int(con2.width * s2)), max(1, int(con2.height * s2))), Image.BOX if s2 < 1 else Image.NEAREST)
        # 页面上限高 300：4 格先缩到 96 px/块 展示局部
        if dist == 4:
            im = up(con2, 3).crop((0, 0, 3 * 96 + 40, 300))
        pg.alpha_composite(im, (xx, y2 + 30))
        text(d, (xx, y2 + 30 + min(im.height, 300) + 6), f"{dist} 格" + ("（局部，×3）" if dist == 4 else f"（{ppb}px/块 示意）"), 14, MUTE)
        xx += im.width + 30
    return pg


# ---------------------------------------------------------------- 输出
def main():
    out = HERE
    for k, S in SCHEMES.items():
        page(S).convert("RGB").save(os.path.join(out, f"scheme_{k}.png"), optimize=True)
        td = os.path.join(out, "textures_draft", k)
        os.makedirs(td, exist_ok=True)
        items = {
            "console_panel_face": tex_panel(S),
            "console_desk_face": tex_panel(S, desk=True),
            "console_panel_side": tex_panel_side(S),
            "console_core_front": core_front(S),
            "part_knob": knob(S, 0),
            "part_toggle_on": toggle(S, True), "part_toggle_off": toggle(S, False),
            "part_button_red": button(S, "red"), "part_button_red_pressed": button(S, "red", True),
            "part_button_black": button(S, "black"), "part_button_black_pressed": button(S, "black", True),
            "part_lamp_green_off": lamp(S, "green"), "part_lamp_green_on": lamp(S, "green", True),
            "part_lamp_amber_off": lamp(S, "amber"), "part_lamp_amber_on": lamp(S, "amber", True),
            "part_lamp_red_off": lamp(S, "red"), "part_lamp_red_on": lamp(S, "red", True),
            "part_handwheel": handwheel(S, 0),
            "part_gauge_face": gauge(S, 0.5),
            "part_crt_a_frame": crt_frame(S, "a", False),
            "part_crt_ppi_frame": crt_frame(S, "ppi", False),
            "part_crt_b_frame": crt_frame(S, "b", False),
            "console_seat_side": seat_side(S), "console_seat_front": seat_front(S),
        }
        for n, im in items.items():
            im.save(os.path.join(td, n + ".png"))
        # 线缆条带贴图 16×w
        for s, v in SIGNALS.items():
            st = Px(16, v["w"])
            draw_cable(st, (0, v["w"] / 2), (16, v["w"] / 2), s, dict(S, cable_mode=S["cable_mode"]), dens=10 ** 6)
            st.im.save(os.path.join(td, f"cable_{s.lower()}.png"))

    # 视距对比页
    pg = Image.new("RGBA", (2000, 1100), BG)
    d = ImageDraw.Draw(pg)
    text(d, (30, 20), "A/B/C 与推荐 A+ 视距对比：8 / 16 / 32 格（BOX 缩放模拟屏幕取样）", 26)
    for row, (k, S) in enumerate(SCHEMES.items()):
        con = build_console(S)
        y = 80 + row * 250
        text(d, (30, y + 90), S["name"], 20, ACC)
        x = 330
        for ppb in (64, 32, 16):
            s2 = ppb / D
            im = con.resize((int(con.width * s2), int(con.height * s2)), Image.BOX if s2 < 1 else Image.NEAREST)
            pg.alpha_composite(im, (x, y))
            x += im.width + 40
    pg.convert("RGB").save(os.path.join(out, "compare_distance.png"), optimize=True)
    print("ok")


if __name__ == "__main__":
    sys.exit(main())
