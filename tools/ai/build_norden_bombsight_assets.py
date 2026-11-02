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
    im = noise_tex((40, 41, 38), 6)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 31, 31], outline=(66, 68, 62, 255))  # worn edge: the parts read as separate pieces
    for _ in range(40):
        x, y = rnd.randrange(32), rnd.randrange(32)
        l = rnd.randrange(2, 5)
        a = rnd.uniform(0, math.pi)
        d.line([(x, y), (x + l * math.cos(a), y + l * math.sin(a))], fill=(58, 60, 55, 255))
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
    return im.filter(ImageFilter.SMOOTH)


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


def model():
    # Facing north: nose = -z (z = 0 front), the bombardier sits behind (+z) looking forward-down through the eyepiece.
    eye_rot = {'angle': -22.5, 'axis': 'x', 'origin': [8, 11, 14]}
    E = [
        # stabilizer (autopilot lower half)
        el('base_plate', [1, 0, 1], [15, 1, 15], '#steel'),
        el('stabilizer', [2, 1, 3.5], [14, 4.5, 14], '#crinkle'),
        el('stab_motor_l', [0.5, 1.5, 6], [2, 4, 11], '#steel'),
        el('stab_motor_r', [14, 1.5, 6], [15.5, 4, 11], '#steel'),
        el('clutch_box', [10, 1, 1.5], [13.5, 4, 3.5], '#crinkle'),
        el('gyro_dome', [5, 4.5, 6], [11, 5.5, 12], '#steel'),
        el('cable_plug', [11, 4.5, 12], [12.5, 6, 13.5], '#brass'),
        el('name_plate', [4, 1.5, 14], [12, 4, 14.2], '#crinkle', {'south': '#plate'}),
        # sight head
        el('pivot_ring', [5, 5.5, 5], [11, 6.5, 11], '#brass'),
        el('head', [3.5, 6.5, 4], [12.5, 11.5, 13], '#crinkle'),
        el('head_cover', [4, 11.5, 5], [12, 12.5, 12], '#crinkle'),
        el('gyro_hump', [6, 12.5, 6.5], [10, 13.5, 10.5], '#steel'),
        el('caging_knob', [7.5, 13.5, 8], [8.5, 14.5, 9], '#knurl'),
        # telescope: vertical, in front, through the stabilizer's nose
        el('scope_housing', [6, 6, 1.5], [10, 12, 4], '#crinkle'),
        el('mirror_drum', [6.5, 12, 2], [9.5, 13, 3.5], '#knurl'),
        el('scope_tube', [6.75, 0.5, 1.9], [9.25, 6, 3.6], '#steel'),
        el('objective', [7, 0, 2.25], [9, 0.5, 3.25], '#steel', {'down': '#glass'}),
        # eyepiece: rear, tilted up toward the bombardier
        el('eyepiece_mount', [6.5, 9, 13], [9.5, 12, 14.5], '#crinkle'),
        el('eyepiece', [7, 10, 14], [9, 12, 16.5], '#steel', rotation=eye_rot),
        el('eyecup', [6.75, 9.75, 16], [9.25, 12.25, 17], '#crinkle', {'south': '#glass'}, rotation=eye_rot),
        # right side (east): rate knob (big) and displacement knob
        el('rate_knob', [12.5, 7, 7], [13.5, 10, 10], '#knurl'),
        el('rate_hub', [13.5, 8, 8], [14, 9, 9], '#brass'),
        el('disp_knob', [12.5, 7.5, 10.5], [13.25, 9.5, 12.5], '#knurl'),
        # left side (west): drift and turn knobs
        el('drift_knob', [2.5, 7, 7], [3.5, 10, 10], '#knurl'),
        el('drift_hub', [2, 8, 8], [2.5, 9, 9], '#brass'),
        el('turn_knob', [2.75, 7.5, 10.5], [3.5, 9.5, 12.5], '#knurl'),
        # rear face: disc-speed and trail drums, index window, level bubbles
        el('disc_drum', [4.5, 7, 13], [6.5, 9, 13.75], '#drum'),
        el('trail_drum', [9.5, 7, 13], [11.5, 9, 13.75], '#drum'),
        el('index_window', [4.5, 9.5, 13], [11.5, 11, 13.4], '#crinkle', {'south': '#scale'}),
        el('bubble_l', [4, 12.5, 11], [5.5, 13, 12.5], '#steel', {'up': '#glass'}),
        el('bubble_r', [10.5, 12.5, 11], [12, 13, 12.5], '#steel', {'up': '#glass'}),
        el('handle', [12.5, 10.5, 4.5], [13.5, 11.5, 6.5], '#brass'),
    ]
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


# ------------------------------------------------------------------------------------------------ GUI textures
CREAM = (232, 227, 212, 255)  # ivory engraving


def eyepiece():
    S, R, ring = 512, 236, 10
    im = Image.new('RGBA', (S, S), (21, 22, 21, 255))  # = NordenSightHud.BODY
    px = im.load()
    c = S / 2
    for y in range(S):
        for x in range(S):
            r = math.hypot(x + .5 - c, y + .5 - c)
            if r < R:
                # optical vignette: clear centre, darkening over the outer fifth of the field
                k = max(0.0, (r - R * 0.78) / (R * 0.22))
                px[x, y] = (6, 7, 5, int(235 * k ** 1.8))
            elif r < R + ring:
                t = (r - R) / ring
                b = int(70 + 70 * math.sin(t * math.pi))
                knurl = (int((math.degrees(math.atan2(y - c, x - c)) + 360) / 3) % 2) and t > 0.6
                b = b - 30 if knurl else b
                px[x, y] = (b, b + 2, b + 3, 255)  # satin aluminium bezel
    return im


def index_scale():
    W, H = 256, 160
    im = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    cx, cy, r = 128, 150, 132
    # 0..70 degrees spread over an arc from -60 to +60 around the top
    for a in range(0, 71):
        t = math.radians(-60 + a * 120 / 70)
        L = 14 if a % 10 == 0 else (9 if a % 5 == 0 else 5)
        x0, y0 = cx + r * math.sin(t), cy - r * math.cos(t)
        x1, y1 = cx + (r - L) * math.sin(t), cy - (r - L) * math.cos(t)
        d.line([(x0, y0), (x1, y1)], fill=CREAM, width=2 if a % 10 == 0 else 1)
        if a % 10 == 0:
            xt, yt = cx + (r - 26) * math.sin(t), cy - (r - 26) * math.cos(t)
            d.text((xt, yt), str(a), fill=CREAM, font=font(12), anchor='mm')
    d.arc([cx - r, cy - r, cx + r, cy + r], start=-150, end=-30, fill=CREAM, width=1)
    return im


def pdi():
    S = 128
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([2, 2, S - 3, S - 3], fill=(91, 95, 97, 255))
    d.ellipse([7, 7, S - 8, S - 8], fill=(18, 19, 18, 255))
    c, r = S / 2, 50
    for i in range(-5, 6):
        t = math.radians(i * 12)
        L = 10 if i % 5 == 0 else 6
        d.line([(c + r * math.sin(t), c + 10 - r * math.cos(t)), (c + (r - L) * math.sin(t), c + 10 - (r - L) * math.cos(t))],
               fill=CREAM, width=2 if i == 0 else 1)
    d.text((22, 50), 'L', fill=CREAM, font=font(14), anchor='mm')
    d.text((106, 50), 'R', fill=CREAM, font=font(14), anchor='mm')
    d.text((64, 96), 'PDI', fill=(170, 164, 140, 255), font=font(11), anchor='mm')
    return im


def drift():
    W, H = 192, 40
    im = Image.new('RGBA', (W, H), (18, 19, 18, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, W - 1, H - 1], outline=(91, 95, 97, 255))
    for i in range(-30, 31):
        x = W / 2 + i * 2.8
        L = 10 if i % 10 == 0 else (6 if i % 5 == 0 else 3)
        d.line([(x, H - 4 - L), (x, H - 4)], fill=CREAM)
        if i % 10 == 0:
            d.text((x, 10), str(abs(i)), fill=CREAM, font=font(10), anchor='mm')
    return im


def lamp():
    S = 32
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([0, 0, S - 1, S - 1], fill=(91, 95, 97, 255))
    d.ellipse([3, 3, S - 4, S - 4], fill=(230, 230, 230, 255))
    d.ellipse([8, 6, 15, 12], fill=(255, 255, 255, 255))
    return im.filter(ImageFilter.SMOOTH)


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
