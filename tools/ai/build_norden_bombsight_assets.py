"""NB-1 诺顿投弹瞄准器资源：方块贴图、方块模型、瞄准镜 GUI 贴图。可重复生成（固定随机种子）。

    python tools/ai/build_norden_bombsight_assets.py

输出：
- assets/radaraddon/textures/block/norden_{crinkle,steel,brass,knurl,glass,scale,drum,plate}.png（32×32）
- assets/radaraddon/models/block/norden_bombsight.json（M-9 外形：稳定器 + 陀螺、瞄准头、前置垂直望远镜、后置斜目镜、
  速率/位移/偏流/转向旋钮、后面板刻度鼓与指标窗、水平泡、放弹电缆）
- assets/radaraddon/textures/gui/norden/{eyepiece,index,pdi,drift,lamp}.png
"""
import json
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/radaraddon'
BLOCK_TEX = ASSETS / 'textures/block'
GUI_TEX = ASSETS / 'textures/gui/norden'
MODEL = ASSETS / 'models/block/norden_bombsight.json'
FONT = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
rnd = random.Random(1102)


def font(size):
    try:
        return ImageFont.truetype(FONT, size)
    except OSError:
        return ImageFont.load_default()


# ------------------------------------------------------------------------------------------------ block textures (32x32)
def noise_tex(base, spread, size=32, grain=1):
    im = Image.new('RGBA', (size, size))
    px = im.load()
    for y in range(size):
        for x in range(size):
            n = rnd.uniform(-spread, spread)
            px[x, y] = tuple(max(0, min(255, int(c + n))) for c in base) + (255,)
    return im


def crinkle():
    # black wrinkle finish: dark base, short bright wrinkles
    im = noise_tex((40, 41, 38), 3)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 31, 31], outline=(60, 62, 57, 255))  # worn edge: the parts read as separate pieces
    for _ in range(40):
        x, y = rnd.randrange(32), rnd.randrange(32)
        l = rnd.randrange(2, 5)
        a = rnd.uniform(0, math.pi)
        d.line([(x, y), (x + l * math.cos(a), y + l * math.sin(a))], fill=(47, 48, 45, 255))
    return im


def steel():
    im = noise_tex((70, 72, 72), 6)
    d = ImageDraw.Draw(im)
    for y in range(0, 32, 4):
        d.line([(0, y), (31, y)], fill=(82, 84, 84, 255))
    d.rectangle([0, 0, 31, 31], outline=(104, 106, 106, 255))
    return im


def brass():
    # 'brass' slot = satin aluminium fittings (user 11-02: one palette, black + aluminium)
    im = noise_tex((168, 170, 168), 6)
    d = ImageDraw.Draw(im)
    for y in range(0, 32, 3):
        d.line([(0, y), (31, y)], fill=(186, 188, 186, 255))
    d.line([(0, 0), (31, 0)], fill=(214, 216, 212, 255))
    return im


def knurl():
    im = brass()
    d = ImageDraw.Draw(im)
    for x in range(0, 32, 2):
        d.line([(x, 0), (x, 31)], fill=(110, 112, 110, 255))
    return im


def glass():
    im = Image.new('RGBA', (32, 32), (16, 17, 16, 255))
    d = ImageDraw.Draw(im)
    d.ellipse([3, 3, 28, 28], fill=(34, 36, 35, 255), outline=(160, 162, 160, 255), width=2)
    d.ellipse([8, 7, 15, 12], fill=(150, 154, 152, 255))
    return im


def scale():
    im = noise_tex((22, 22, 20), 3)
    d = ImageDraw.Draw(im)
    for i in range(0, 32, 2):
        h = 6 if i % 8 == 0 else 3
        d.line([(i, 32 - h), (i, 31)], fill=(226, 220, 196, 255))
    d.line([(0, 22), (31, 22)], fill=(226, 220, 196, 255))
    d.text((2, 4), '30 40', fill=(226, 220, 196, 255), font=font(9))
    return im


def drum():
    im = Image.new('RGBA', (32, 32), (230, 224, 204, 255))
    d = ImageDraw.Draw(im)
    for i, s in enumerate(['7', '8', '9']):
        d.text((11, -2 + i * 11), s, fill=(20, 20, 20, 255), font=font(10))
    d.line([(0, 0), (0, 31)], fill=(60, 62, 60, 255), width=2)
    d.line([(31, 0), (31, 31)], fill=(60, 62, 60, 255), width=2)
    return im


def plate():
    im = noise_tex((36, 36, 33), 4)
    d = ImageDraw.Draw(im)
    d.rectangle([1, 1, 30, 30], outline=(160, 162, 160, 255))
    d.text((4, 9), 'M-9', fill=(220, 214, 190, 255), font=font(10))
    for x, y in [(3, 3), (28, 3), (3, 28), (28, 28)]:
        d.point((x, y), fill=(190, 192, 190, 255))
    return im


# ------------------------------------------------------------------------------------------------ model
def faces_for(f, t, tex, overrides=None):
    """Per-face UV taken from the element's own extent (no stretching), vanilla convention."""
    x0, y0, z0 = f
    x1, y1, z1 = t
    c = lambda v: max(0.0, min(16.0, v))
    uv = {
        'north': [c(16 - x1), c(16 - y1), c(16 - x0), c(16 - y0)],
        'south': [c(x0), c(16 - y1), c(x1), c(16 - y0)],
        'west': [c(z0), c(16 - y1), c(z1), c(16 - y0)],
        'east': [c(16 - z1), c(16 - y1), c(16 - z0), c(16 - y0)],
        'up': [c(x0), c(z0), c(x1), c(z1)],
        'down': [c(x0), c(16 - z1), c(x1), c(16 - z0)],
    }
    out = {}
    for k, v in uv.items():
        if v[0] == v[2]:
            v[2] = min(16, v[0] + 1)
        if v[1] == v[3]:
            v[3] = min(16, v[1] + 1)
        out[k] = {'uv': [round(a, 3) for a in v], 'texture': (overrides or {}).get(k, tex)}
    return out


def el(name, f, t, tex, overrides=None, rotation=None):
    e = {'name': name, 'from': f, 'to': t, 'faces': faces_for(f, t, tex, overrides)}
    if rotation:
        e['rotation'] = rotation
    return e


def octa(name, axis, c, a, lo, hi, tex, overrides=None):
    """Octagonal prism around an axis: the union of two crossed bars and the same pair turned 45 degrees is exactly a
    regular octagon (each bar covers its 45-degree sector), within Minecraft's one-axis +-45 element rotation."""
    b = a * 0.41421356
    cx, cy, cz = c
    if axis == 'x':
        bars = [([lo, cy - a, cz - b], [hi, cy + a, cz + b]), ([lo, cy - b, cz - a], [hi, cy + b, cz + a])]
        org = [(lo + hi) / 2, cy, cz]
    elif axis == 'y':
        bars = [([cx - a, lo, cz - b], [cx + a, hi, cz + b]), ([cx - b, lo, cz - a], [cx + b, hi, cz + a])]
        org = [cx, (lo + hi) / 2, cz]
    else:
        bars = [([cx - a, cy - b, lo], [cx + a, cy + b, hi]), ([cx - b, cy - a, lo], [cx + b, cy + a, hi])]
        org = [cx, cy, (lo + hi) / 2]
    r = lambda v: [round(x, 4) for x in v]
    out = []
    for k, (f, t) in enumerate(bars):
        out.append(el(f'{name}_{k}', r(f), r(t), tex, overrides))
        out.append(el(f'{name}_{k}d', r(f), r(t), tex, overrides, rotation={'angle': 45, 'axis': axis, 'origin': r(org)}))
    return out


def model():
    # Facing north: nose = -z (z = 0 front), the bombardier sits behind (+z) looking forward-down through the eyepiece.
    eye = {'angle': -22.5, 'axis': 'x', 'origin': [8, 11, 14]}
    E = []
    add = E.append
    ext = E.extend
    # ---- stabilizer (autopilot lower half)
    add(el('base_plate', [1, 0, 1], [15, 0.75, 15], '#steel'))
    for x, z in [(1.5, 1.5), (13.5, 1.5), (1.5, 13.5), (13.5, 13.5)]:
        add(el('bolt', [x, 0.75, z], [x + 1, 1.25, z + 1], '#brass'))
    add(el('stab_body', [2, 0.75, 3.5], [14, 4, 14], '#crinkle'))
    add(el('stab_lip', [2.5, 4, 4], [13.5, 4.5, 13.5], '#crinkle'))
    for x in [2.5, 3.5, 12, 13]:
        add(el('rib', [x, 1, 14], [x + 0.5, 3.75, 14.5], '#crinkle'))
    for side, cx in [('l', 1.25), ('r', 14.75)]:
        ext(octa('motor_' + side, 'z', (cx, 2.5, 8.5), 1.2, 5.5, 11.5, '#steel'))
        add(el('motor_cap_f', [cx - 0.75, 1.75, 5], [cx + 0.75, 3.25, 5.5], '#brass'))
        add(el('motor_cap_r', [cx - 0.75, 1.75, 11.5], [cx + 0.75, 3.25, 12], '#brass'))
    add(el('clutch_box', [10, 0.75, 1.5], [13.5, 3.75, 3.5], '#crinkle'))
    add(el('clutch_rod', [11.5, 3.75, 2.25], [12, 5.5, 2.75], '#brass'))
    add(el('clutch_knob', [11.25, 5.5, 2], [12.25, 6.25, 3], '#knurl'))
    add(el('connector', [3, 1.5, 2.75], [4.5, 3, 3.5], '#steel'))
    add(el('gyro_dome_0', [4.5, 4.5, 5.5], [11.5, 5, 12.5], '#steel'))
    add(el('gyro_dome_1', [5, 5, 6], [11, 5.5, 12], '#steel'))
    ext(octa('pivot_ring', 'y', (8, 0, 8.5), 3, 5.5, 6.5, '#brass'))
    add(el('cable_plug', [11, 4.5, 12], [12.5, 6, 13.5], '#brass'))
    add(el('name_plate', [5.5, 1.5, 14], [10.5, 3.5, 14.25], '#crinkle', {'south': '#plate'}))
    # ---- sight head
    add(el('head', [3.5, 6.5, 4], [12.5, 11, 13], '#crinkle'))
    add(el('head_step', [4, 11, 4.5], [12, 11.75, 12.5], '#crinkle'))
    add(el('head_cover', [4.5, 11.75, 5], [11.5, 12.25, 12], '#crinkle'))
    add(el('panel_l', [3.25, 7.25, 5], [3.5, 10.75, 12.5], '#steel'))
    add(el('panel_r', [12.5, 7.25, 5], [12.75, 10.75, 12.5], '#steel'))
    for x in [3.1, 12.65]:
        for z in [5.2, 12.05]:
            add(el('screw', [x, 10.4, z], [x + 0.25, 10.65, z + 0.25], '#brass'))
    ext(octa('gyro_hump', 'y', (8, 0, 8.5), 2, 12.25, 13.25, '#steel'))
    add(el('caging_stem', [7.75, 13.25, 8.25], [8.25, 14, 8.75], '#brass'))
    ext(octa('caging_knob', 'y', (8, 0, 8.5), 0.8, 14, 14.75, '#knurl'))
    # ---- telescope: vertical, in front, through the stabilizer's nose
    add(el('scope_housing', [6, 6, 1.5], [10, 11.5, 4], '#crinkle'))
    add(el('scope_cap', [6.5, 11.5, 2], [9.5, 12, 3.5], '#crinkle'))
    add(el('scope_scale', [10, 8, 2], [10.2, 10.5, 3.5], '#crinkle', {'east': '#scale'}))
    ext(octa('mirror_drum', 'y', (8, 0, 2.75), 1.4, 12, 13, '#knurl'))
    add(el('mirror_cap', [7.25, 13, 2], [8.75, 13.4, 3.5], '#brass'))
    ext(octa('scope_tube', 'y', (8, 0, 2.75), 1.05, 0.5, 6, '#steel'))
    ext(octa('objective_ring', 'y', (8, 0, 2.75), 1.3, 0.2, 0.7, '#brass'))
    add(el('objective', [7.25, 0, 2], [8.75, 0.2, 3.5], '#steel', {'down': '#glass'}))
    # ---- eyepiece: rear, tilted up toward the bombardier
    add(el('eyepiece_mount', [6.25, 9, 13], [9.75, 12.25, 14.5], '#crinkle'))
    add(el('eyepiece_a', [7.1, 10.35, 14], [8.9, 11.65, 16], '#steel', rotation=eye))
    add(el('eyepiece_b', [7.35, 10.1, 14], [8.65, 11.9, 16], '#steel', rotation=eye))
    add(el('eye_ring', [6.9, 9.9, 15.5], [9.1, 12.1, 16], '#brass', rotation=eye))
    add(el('eyecup', [6.75, 9.75, 16], [9.25, 12.25, 17], '#crinkle', {'south': '#glass'}, rotation=eye))
    # ---- right side (east): rate knob (big), displacement knob, carrying handle, release switch
    ext(octa('rate_knob', 'x', (0, 8.5, 8.5), 1.6, 12.75, 13.75, '#knurl'))
    ext(octa('rate_face', 'x', (0, 8.5, 8.5), 1.1, 13.75, 14.1, '#brass'))
    add(el('rate_hub', [14.1, 8.25, 8.25], [14.5, 8.75, 8.75], '#brass'))
    ext(octa('disp_knob', 'x', (0, 8.5, 11.5), 0.95, 12.75, 13.5, '#knurl'))
    add(el('handle_f', [12.5, 10.75, 4.5], [13.75, 11.25, 5], '#brass'))
    add(el('handle_grip', [13.25, 10.75, 5], [13.75, 11.25, 7], '#brass'))
    add(el('handle_r', [12.5, 10.75, 7], [13.75, 11.25, 7.5], '#brass'))
    add(el('switch_base', [11.5, 11, 12.5], [12.25, 11.5, 13], '#steel'))
    add(el('switch_lever', [11.75, 11.5, 12.6], [12, 12.5, 12.85], '#brass'))
    # ---- left side (west): drift and turn knobs, drift scale
    ext(octa('drift_knob', 'x', (0, 8.5, 8.5), 1.5, 2.25, 3.25, '#knurl'))
    ext(octa('drift_face', 'x', (0, 8.5, 8.5), 1.0, 1.9, 2.25, '#brass'))
    add(el('drift_hub', [1.5, 8.25, 8.25], [1.9, 8.75, 8.75], '#brass'))
    ext(octa('turn_knob', 'x', (0, 8.5, 11.5), 0.95, 2.5, 3.25, '#knurl'))
    add(el('drift_scale', [3.25, 10.75, 6.5], [3.5, 11.25, 10.5], '#crinkle', {'west': '#scale'}))
    # ---- rear face: disc-speed and trail drums in frames, index window, level bubbles
    for nm, x in [('disc', 4.25), ('trail', 9.25)]:
        add(el(nm + '_drum', [x, 7, 13], [x + 2.5, 9, 13.6], '#crinkle', {'south': '#drum'}))
        add(el(nm + '_frame_l', [x - 0.25, 6.75, 13], [x, 9.25, 13.8], '#brass'))
        add(el(nm + '_frame_r', [x + 2.5, 6.75, 13], [x + 2.75, 9.25, 13.8], '#brass'))
    add(el('index_frame', [4.25, 9.5, 13], [11.75, 11, 13.3], '#brass'))
    add(el('index_glass', [4.5, 9.75, 13.3], [11.5, 10.75, 13.35], '#crinkle', {'south': '#scale'}))
    for x in [4, 10.5]:
        add(el('bubble_frame', [x, 12.25, 11], [x + 1.5, 12.75, 12.5], '#brass'))
        add(el('bubble_glass', [x + 0.25, 12.75, 11.25], [x + 1.25, 12.85, 12.25], '#steel', {'up': '#glass'}))
    return {
        'parent': 'minecraft:block/block',
        'ambientocclusion': True,
        'textures': {k: 'radaraddon:block/norden_' + k for k in
                     ['crinkle', 'steel', 'brass', 'knurl', 'glass', 'scale', 'drum', 'plate']} | {'particle': 'radaraddon:block/norden_crinkle'},
        'elements': E,
        'display': {
            'gui': {'rotation': [30, 225, 0], 'scale': [0.75, 0.75, 0.75]},
            'ground': {'translation': [0, 3, 0], 'scale': [0.4, 0.4, 0.4]},
            'fixed': {'scale': [0.6, 0.6, 0.6]},
            'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
            'firstperson_righthand': {'rotation': [0, 45, 0], 'scale': [0.4, 0.4, 0.4]},
        },
    }


# ------------------------------------------------------------------------------------------------ GUI textures (pixel art)
# User 11-02: "投弹镜子像素化一点". Every GUI texture is low-resolution pixel art drawn 1:1 on its grid, no smoothing, no
# gradients (vignette by ordered dither); NordenSightHud scales them by whole numbers only, so every art pixel stays square.
CREAM = (232, 227, 212, 255)  # ivory engraving
DIM = (143, 140, 132, 255)
ALU = (157, 161, 163, 255)
ALU_HI = (206, 209, 210, 255)
ALU_LO = (91, 95, 97, 255)
FACE = (24, 25, 24, 255)
BODY = (21, 22, 21, 255)  # = NordenSightHud.BODY
BAYER = [[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]
DIGITS = {  # 3x5 pixel font
    '0': ['111', '101', '101', '101', '111'], '1': ['010', '110', '010', '010', '111'], '2': ['111', '001', '111', '100', '111'],
    '3': ['111', '001', '011', '001', '111'], '4': ['101', '101', '111', '001', '001'], '5': ['111', '100', '111', '001', '111'],
    '6': ['111', '100', '111', '101', '111'], '7': ['111', '001', '010', '010', '010'], '8': ['111', '101', '111', '101', '111'],
    '9': ['111', '101', '111', '001', '111'], 'L': ['100', '100', '100', '100', '111'], 'R': ['110', '101', '110', '101', '101'],
    'P': ['110', '101', '110', '100', '100'], 'D': ['110', '101', '101', '101', '110'], 'I': ['111', '010', '010', '010', '111'],
}


def text3x5(px, x, y, s, col):
    for ch in s:
        g = DIGITS.get(ch)
        if g:
            for j, row in enumerate(g):
                for i, b in enumerate(row):
                    if b == '1':
                        try:
                            px[x + i, y + j] = col
                        except IndexError:
                            raise ValueError(f'glyph {ch!r} at {x + i},{y + j} is off the texture')
        x += 4


def line(px, x0, y0, x1, y1, col, w=None, h=None):
    x0, y0, x1, y1 = round(x0), round(y0), round(x1), round(y1)
    dx, dy = abs(x1 - x0), -abs(y1 - y0)
    sx, sy = (1 if x0 < x1 else -1), (1 if y0 < y1 else -1)
    err = dx + dy
    while True:
        if (w is None or 0 <= x0 < w) and (h is None or 0 <= y0 < h):
            px[x0, y0] = col
        if x0 == x1 and y0 == y1:
            break
        e2 = 2 * err
        if e2 >= dy:
            err += dy; x0 += sx
        if e2 <= dx:
            err += dx; y0 += sy


def ring_px(px, S, c, r0, r1, colfn):
    for y in range(S):
        for x in range(S):
            r = math.hypot(x + .5 - c, y + .5 - c)
            if r0 <= r < r1:
                px[x, y] = colfn(x, y, r)


def metal_ring(x, y, r, c, r0, r1):
    """Aluminium bezel lit from the top left: light rim, mid body, dark rim, knurled outer band."""
    ang = math.atan2(y + .5 - c, x + .5 - c)
    lit = -math.cos(ang + math.pi / 4)  # top-left = +1
    t = (r - r0) / (r1 - r0)
    if t < 0.2:
        return ALU_LO
    if t > 0.75:
        return ALU_LO if int((math.degrees(ang) + 360) / 6) % 2 else ALU
    return ALU_HI if lit > 0.45 else (ALU_LO if lit < -0.55 else ALU)


def eyepiece():
    S, R, B = 112, 50, 5
    c = S / 2
    im = Image.new('RGBA', (S, S), BODY)
    px = im.load()
    for y in range(S):
        for x in range(S):
            r = math.hypot(x + .5 - c, y + .5 - c)
            if r < R:
                k = max(0.0, (r - R * 0.78) / (R * 0.22))  # vignette over the outer fifth, by ordered dither
                px[x, y] = (8, 8, 8, 255) if k ** 1.4 * 17 > BAYER[y % 4][x % 4] + 1.5 else (0, 0, 0, 0)
            elif r < R + B:
                px[x, y] = metal_ring(x, y, r, c, R, R + B)
    return im


def index_scale():
    W, H = 96, 56
    im = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    px = im.load()
    cx, cy, R = 48, 52, 44
    for y in range(H):
        for x in range(W):
            r = math.hypot(x + .5 - cx, y + .5 - cy)
            if y + .5 <= cy + 2:
                if r < R:
                    px[x, y] = FACE
                elif r < R + 3:
                    px[x, y] = metal_ring(x, y, r, cx, R, R + 3)
    for x in range(cx - R - 3, cx + R + 3):
        px[x, cy + 2] = ALU_LO
        px[x, cy + 3] = ALU_LO
    for a in range(0, 71, 2):
        t = math.radians(-60 + a * 120 / 70)
        L = 6 if a % 10 == 0 else 3
        line(px, cx + (R - 1) * math.sin(t), cy - (R - 1) * math.cos(t), cx + (R - L) * math.sin(t), cy - (R - L) * math.cos(t),
             CREAM if a % 10 == 0 else DIM)
        if a % 20 == 0:
            s = str(a)
            tx, ty = cx + (R - 12) * math.sin(t), cy - (R - 12) * math.cos(t)
            text3x5(px, round(tx - len(s) * 2 + 0.5), round(ty - 2), s, CREAM)
    return im


def pdi():
    S = 40
    c = S / 2
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = im.load()
    ring_px(px, S, c, 0, 16, lambda x, y, r: FACE)
    ring_px(px, S, c, 16, 19, lambda x, y, r: metal_ring(x, y, r, c, 16, 19))
    for i in range(-5, 6):
        t = math.radians(i * 12)
        L = 4 if i % 5 == 0 else 2
        line(px, c + 14 * math.sin(t), c + 3 - 14 * math.cos(t), c + (14 - L) * math.sin(t), c + 3 - (14 - L) * math.cos(t),
             CREAM if i % 5 == 0 else DIM)
    text3x5(px, 9, 20, 'L', DIM)
    text3x5(px, 28, 20, 'R', DIM)
    text3x5(px, 14, 27, 'PDI', DIM)
    return im


def drift():
    W, H = 72, 13
    im = Image.new('RGBA', (W, H), FACE)
    px = im.load()
    for x in range(W):
        px[x, 0] = ALU_HI
        px[x, H - 1] = ALU_LO
    for y in range(H):
        px[0, y] = ALU_HI
        px[W - 1, y] = ALU_LO
    for i in range(-30, 31, 2):
        x = W // 2 + i
        L = 4 if i % 10 == 0 else 2
        for y in range(H - 2 - L, H - 2):
            px[x, y] = CREAM if i % 10 == 0 else DIM
        if i % 10 == 0 and i != 0:
            s = str(abs(i))
            text3x5(px, x - 3, 2, s, DIM)
    text3x5(px, W // 2 - 1, 2, '0', CREAM)
    return im


def lamp():
    S = 11
    c = S / 2
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = im.load()
    ring_px(px, S, c, 3.6, 5.6, lambda x, y, r: metal_ring(x, y, r, c, 3.6, 5.6))
    return im


def main():
    BLOCK_TEX.mkdir(parents=True, exist_ok=True)
    GUI_TEX.mkdir(parents=True, exist_ok=True)
    for name, fn in [('crinkle', crinkle), ('steel', steel), ('brass', brass), ('knurl', knurl), ('glass', glass),
                     ('scale', scale), ('drum', drum), ('plate', plate)]:
        fn().save(BLOCK_TEX / f'norden_{name}.png')
    MODEL.write_text(json.dumps(model(), indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    for name, fn in [('eyepiece', eyepiece), ('index', index_scale), ('pdi', pdi), ('drift', drift), ('lamp', lamp)]:
        fn().save(GUI_TEX / f'{name}.png')
    print('model elements:', len(model()['elements']))


if __name__ == '__main__':
    main()
