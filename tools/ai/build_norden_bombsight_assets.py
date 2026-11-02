"""NB-1 诺顿投弹瞄准器资源：方块贴图、方块模型、瞄准镜 GUI 贴图。可重复生成（固定随机种子）。

    python tools/ai/build_norden_bombsight_assets.py

输出：
- assets/radaraddon/textures/block/norden_atlas.png（逐面贴图集，每个可见面一块，按面尺寸画，4 texel/模型像素）
- assets/radaraddon/models/block/norden_bombsight.json（M-9 外形，八边形零件端面错层；生成时剔除隐藏面，
  norden_model_kit.zfight 查出任何同平面重叠可见面即失败）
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


# ------------------------------------------------------------------------------------------------ block model + face atlas
# R6 (user 11-02: "方块有问题 又有贴图闪烁又不好看"). The flicker was z-fighting: the four bars of every octagonal part ended
# on one plane with different UVs (84 visible coplanar pairs). Now: bar ends are staggered by STAGGER px, hidden faces are
# culled, and norden_model_kit.zfight must find nothing or the build fails. The look: no more noise textures cut into
# sub-rectangles; every visible face gets its own region in one atlas, painted for its own size (lit top edge, shaded bottom
# edge, brushed metal, knurl along the knob axis, glass highlight, drum digits, scale ticks, name plate), 4 texels per model px.
import sys
sys.path.insert(0, str(Path(__file__).resolve().parent))
import norden_model_kit as kit  # noqa: E402

STAGGER = 0.1
DENSITY = 4
ATLAS_W = 256
MAT = {  # base colours: black paint, satin aluminium, gunmetal, knurled aluminium, smoked glass, ivory
    'body': (37, 38, 36), 'alu': (158, 161, 163), 'steel': (74, 77, 78), 'knurl': (146, 149, 151), 'glass': (21, 23, 24),
    'ivory': (230, 226, 212),
}
GLYPH = {  # 3x5 font for block faces
    '0': ['111', '101', '101', '101', '111'], '1': ['010', '110', '010', '010', '111'], '2': ['111', '001', '111', '100', '111'],
    '3': ['111', '001', '011', '001', '111'], '4': ['101', '101', '111', '001', '001'], '5': ['111', '100', '111', '001', '111'],
    '6': ['111', '100', '111', '101', '111'], '7': ['111', '001', '010', '010', '010'], '8': ['111', '101', '111', '101', '111'],
    '9': ['111', '101', '111', '001', '111'], 'M': ['101', '111', '111', '101', '101'], '-': ['000', '000', '111', '000', '000'],
}


def el(name, f, t, mat, special=None, rotation=None, axis=None, end=None, digits=None):
    """An element: mat paints its sides, end (if given) the two faces across axis, special = {face: 'drum'|'scale'|'plate'|'glass'}."""
    e = {'name': name, 'from': [round(v, 4) for v in f], 'to': [round(v, 4) for v in t], 'faces': {}}
    for d in kit.DIRS:
        e['faces'][d] = {'mat': mat}
    if axis and end:
        for d in {'x': ('west', 'east'), 'y': ('down', 'up'), 'z': ('north', 'south')}[axis]:
            e['faces'][d] = {'mat': end}
    for d, sp in (special or {}).items():
        e['faces'][d] = {'mat': mat, 'special': sp}
    if rotation:
        e['rotation'] = rotation
    if axis:
        e['axis'] = axis
    if digits:
        e['digits'] = digits
    return e


def octa(name, axis, c, a, lo, hi, mat, end='alu', stagger='hi'):
    """Octagonal prism: two crossed bars plus the same pair turned 45 degrees (their union is exactly a regular octagon).
    The visible end(s) are staggered by STAGGER px so no two end faces share a plane (that was the flicker); an end that
    meets another part is instead pushed 0.2-0.4 px into it, where the cull removes it. stagger = 'hi', 'lo' or 'both'."""
    b = a * 0.41421356
    cx, cy, cz = c
    out = []
    for k in range(4):
        hk = hi - (STAGGER * k if stagger in ('hi', 'both') else 0)
        lk = lo + (STAGGER * k if stagger in ('lo', 'both') else 0)
        wide = k % 2 == 0
        if axis == 'x':
            f, t, org = [lk, cy - (a if wide else b), cz - (b if wide else a)], [hk, cy + (a if wide else b), cz + (b if wide else a)], [(lo + hi) / 2, cy, cz]
        elif axis == 'y':
            f, t, org = [cx - (a if wide else b), lk, cz - (b if wide else a)], [cx + (a if wide else b), hk, cz + (b if wide else a)], [cx, (lo + hi) / 2, cz]
        else:
            f, t, org = [cx - (a if wide else b), cy - (b if wide else a), lk], [cx + (a if wide else b), cy + (b if wide else a), hk], [cx, cy, (lo + hi) / 2]
        rot = {'angle': 45, 'axis': axis, 'origin': [round(v, 4) for v in org]} if k >= 2 else None
        out.append(el(f'{name}_{k}', f, t, mat, rotation=rot, axis=axis, end=end))
    return out


def model_elements():
    # Facing north: nose = -z (z = 0 front), the bombardier sits behind (+z) looking forward-down through the eyepiece.
    eye = {'angle': -22.5, 'axis': 'x', 'origin': [8, 11, 14]}
    E = []
    add, ext = E.append, E.extend
    # ---- stabilizer (autopilot lower half)
    add(el('base_plate', [1, 0, 1], [15, 0.75, 15], 'steel'))
    for x, z in [(1.5, 1.5), (13.5, 1.5), (1.5, 13.5), (13.5, 13.5)]:
        add(el('bolt', [x, 0.75, z], [x + 1, 1.25, z + 1], 'alu'))
    add(el('stab_body', [2, 0.75, 3.5], [14, 4, 14], 'body'))
    add(el('stab_lip', [2.5, 4, 4], [13.5, 4.5, 13.5], 'body'))
    for x in [2.5, 3.5, 12, 13]:
        add(el('rib', [x, 1, 14], [x + 0.5, 3.75, 14.5], 'body'))
    for side, cx in [('l', 1.25), ('r', 14.75)]:
        ext(octa('motor_' + side, 'z', (cx, 2.5, 8.5), 1.2, 5.5, 11.5, 'steel', end='steel', stagger='both'))
        add(el('motor_cap_f_' + side, [cx - 0.75, 1.75, 5], [cx + 0.75, 3.25, 5.9], 'alu'))
        add(el('motor_cap_r_' + side, [cx - 0.75, 1.75, 11.1], [cx + 0.75, 3.25, 12], 'alu'))
    add(el('clutch_box', [10, 0.75, 1.5], [13.5, 3.75, 3.5], 'body'))
    add(el('clutch_rod', [11.5, 3.75, 2.25], [12, 5.5, 2.75], 'alu'))
    add(el('clutch_knob', [11.25, 5.5, 2], [12.25, 6.25, 3], 'knurl', axis='y'))
    add(el('connector', [3, 1.5, 2.75], [4.5, 3, 3.5], 'steel'))
    add(el('gyro_dome_0', [4.5, 4.5, 5.5], [11.5, 5, 12.5], 'steel'))
    add(el('gyro_dome_1', [5, 5, 6], [11, 5.5, 12], 'steel'))
    ext(octa('pivot_ring', 'y', (8, 0, 8.5), 2.8, 5.3, 6.8, 'alu'))
    add(el('cable_plug', [11, 4.5, 12], [12.5, 6, 13.5], 'alu'))
    add(el('name_plate', [5.5, 1.5, 14], [10.5, 3.5, 14.25], 'body', {'south': 'plate'}))
    # ---- sight head
    add(el('head', [3.5, 6.5, 4], [12.5, 11, 13], 'body'))
    add(el('head_step', [4, 11, 4.5], [12, 11.75, 12.5], 'body'))
    add(el('head_cover', [4.5, 11.75, 5], [11.5, 12.25, 12], 'body'))
    add(el('panel_l', [3.25, 7.25, 5], [3.5, 10.75, 12.5], 'steel'))
    add(el('panel_r', [12.5, 7.25, 5], [12.75, 10.75, 12.5], 'steel'))
    for x in [3.1, 12.65]:
        for z in [5.2, 12.05]:
            add(el('screw', [x, 10.4, z], [x + 0.25, 10.65, z + 0.25], 'alu'))
    ext(octa('gyro_hump', 'y', (8, 0, 8.5), 2, 12.0, 13.25, 'steel', end='steel'))
    add(el('caging_stem', [7.75, 12.9, 8.25], [8.25, 14.4, 8.75], 'alu'))
    ext(octa('caging_knob', 'y', (8, 0, 8.5), 0.8, 14, 14.75, 'knurl', stagger='both'))
    # ---- telescope: vertical, in front, through the stabilizer's nose
    add(el('scope_housing', [6, 6, 1.5], [10, 11.5, 4], 'body'))
    add(el('scope_cap', [6.5, 11.5, 2], [9.5, 12, 3.5], 'body'))
    add(el('scope_scale', [10, 8, 2], [10.2, 10.5, 3.5], 'body', {'east': 'scale'}))
    ext(octa('mirror_drum', 'y', (8, 0, 2.75), 1.4, 11.8, 13, 'knurl', stagger='both'))
    add(el('mirror_cap', [7.25, 12.6, 2], [8.75, 13.4, 3.5], 'alu'))
    ext(octa('scope_tube', 'y', (8, 0, 2.75), 1.05, -0.15, 6.3, 'steel', end='steel'))
    ext(octa('objective_ring', 'y', (8, 0, 2.75), 1.3, -0.6, 0, 'alu', stagger='lo'))
    add(el('objective', [7.25, -0.7, 2], [8.75, -0.5, 3.5], 'steel', {'down': 'glass'}))
    # ---- eyepiece: rear, tilted up toward the bombardier
    add(el('eyepiece_mount', [6.25, 9, 13], [9.75, 12.25, 14.5], 'body'))
    add(el('eyepiece_a', [7.1, 10.35, 14], [8.9, 11.65, 15.9], 'steel', rotation=eye))
    add(el('eyepiece_b', [7.35, 10.1, 14], [8.65, 11.9, 15.8], 'steel', rotation=eye))
    add(el('eye_ring', [6.9, 9.9, 15.5], [9.1, 12.1, 16], 'alu', rotation=eye))
    add(el('eyecup', [6.75, 9.75, 16], [9.25, 12.25, 17], 'body', {'south': 'glass'}, rotation=eye))
    # ---- right side (east): rate knob (big), displacement knob, carrying handle, release switch
    ext(octa('rate_knob', 'x', (0, 8.5, 8.5), 1.6, 12.4, 13.75, 'knurl', end='body'))
    ext(octa('rate_face', 'x', (0, 8.5, 8.5), 1.1, 13.3, 14.1, 'alu'))
    add(el('rate_hub', [13.9, 8.25, 8.25], [14.5, 8.75, 8.75], 'alu'))
    ext(octa('disp_knob', 'x', (0, 8.5, 11.5), 0.95, 12.4, 13.5, 'knurl'))
    add(el('handle_f', [12.75, 10.75, 4.5], [13.75, 11.25, 5], 'alu'))
    add(el('handle_grip', [13.25, 10.75, 5], [13.75, 11.25, 7], 'alu'))
    add(el('handle_r', [12.75, 10.75, 7], [13.75, 11.25, 7.5], 'alu'))
    add(el('switch_base', [11.5, 11, 12.5], [12.25, 11.5, 13], 'steel'))
    add(el('switch_lever', [11.75, 11.5, 12.6], [12, 12.5, 12.85], 'alu'))
    # ---- left side (west): drift and turn knobs, drift scale
    ext(octa('drift_knob', 'x', (0, 8.5, 8.5), 1.5, 2.4, 3.6, 'knurl', end='body', stagger='lo'))
    ext(octa('drift_face', 'x', (0, 8.5, 8.5), 1.0, 1.9, 2.6, 'alu', stagger='lo'))
    add(el('drift_hub', [1.5, 8.25, 8.25], [2.1, 8.75, 8.75], 'alu'))
    ext(octa('turn_knob', 'x', (0, 8.5, 11.5), 0.95, 2.5, 3.6, 'knurl', stagger='lo'))
    add(el('drift_scale', [3.25, 10.75, 6.5], [3.5, 11.25, 10.5], 'body', {'west': 'scale'}))
    # ---- rear face: disc-speed and trail drums in frames, index window, level bubbles
    for nm, x, dg in [('disc', 4.25, '25'), ('trail', 9.25, '61')]:
        add(el(nm + '_drum', [x, 7, 13], [x + 2.5, 9, 13.6], 'body', {'south': 'drum'}, digits=dg))
        add(el(nm + '_frame_l', [x - 0.25, 6.75, 13], [x, 9.25, 13.8], 'alu'))
        add(el(nm + '_frame_r', [x + 2.5, 6.75, 13], [x + 2.75, 9.25, 13.8], 'alu'))
    add(el('index_frame', [4.25, 9.5, 13], [11.75, 11, 13.3], 'alu'))
    add(el('index_glass', [4.5, 9.75, 13.3], [11.5, 10.75, 13.4], 'body', {'south': 'scale'}))
    for x in [4, 10.5]:
        add(el('bubble_frame', [x, 12.25, 11], [x + 1.5, 12.75, 12.5], 'alu'))
        add(el('bubble_glass', [x + 0.25, 12.75, 11.25], [x + 1.25, 12.85, 12.25], 'steel', {'up': 'glass'}))
    return E


def shade(c, k):
    return tuple(max(0, min(255, int(round(v + k)))) for v in c) + (255,)


def u_axis(d):
    return {'north': 'x', 'south': 'x', 'west': 'z', 'east': 'z', 'up': 'x', 'down': 'x'}[d]


def v_axis(d):
    return {'up': 'z', 'down': 'z'}.get(d, 'y')


def paint(px, x0, y0, w, h, e, d, face):
    mat = face['mat']
    base = MAT[mat]
    sp = face.get('special')
    side = d not in ('up', 'down')
    ax = e.get('axis')
    knurl_rows = ax is not None and ax == u_axis(d)   # lines along the knob axis
    knurl_cols = ax is not None and ax == v_axis(d)
    for j in range(h):
        for i in range(w):
            k = 0
            if mat in ('alu', 'steel'):
                k += 4 if ((j if w >= h else i) % 2) else -2          # brushed along the long side
            if mat == 'knurl':
                if knurl_rows:
                    k += 14 if j % 2 else -22
                elif knurl_cols:
                    k += 14 if i % 2 else -22
            if mat == 'body':
                k += 2 if ((i * 7 + j * 13) % 11 == 0) else 0          # faint wrinkle, not noise
            if side:
                if j == 0 and h > 1:
                    k += 12 if mat == 'body' else 18                 # lit top edge
                elif j == h - 1 and h > 2:
                    k -= 8 if mat == 'body' else 16                  # shaded bottom edge
            elif d == 'up':
                k += 8
                if (i in (0, w - 1) or j in (0, h - 1)) and w > 2 and h > 2:
                    k += 6 if mat == 'body' else -12
            else:
                k -= 12
            px[x0 + i, y0 + j] = shade(base, k)
    if sp == 'glass':
        for j in range(h):
            for i in range(w):
                rim = i in (0, w - 1) or j in (0, h - 1)
                px[x0 + i, y0 + j] = shade(MAT['alu'] if rim and w > 2 and h > 2 else MAT['glass'], 0)
        if w >= 3 and h >= 3:
            px[x0 + 1, y0 + 1] = shade((170, 176, 178), 0)
            if w >= 4:
                px[x0 + 2, y0 + 1] = shade((110, 116, 118), 0)
    elif sp == 'scale':
        for j in range(h):
            for i in range(w):
                px[x0 + i, y0 + j] = shade((24, 25, 24), 0)
        long_u = w >= h
        n = w if long_u else h
        for t in range(n):
            if t % 2:
                continue
            L = max(1, (h if long_u else w) // 2) if t % 8 == 0 else max(1, (h if long_u else w) // 4)
            for s in range(L):
                if long_u:
                    px[x0 + t, y0 + h - 1 - s] = shade(MAT['ivory'], 0)
                else:
                    px[x0 + w - 1 - s, y0 + t] = shade(MAT['ivory'], 0)
    elif sp == 'drum':
        for j in range(h):
            for i in range(w):
                px[x0 + i, y0 + j] = shade(MAT['alu'] if j in (0, h - 1) else (28, 29, 28), 0)  # black drum, ivory digits
        s = e.get('digits', '')
        tw = len(s) * 4 - 1
        gx, gy = x0 + (w - tw) // 2, y0 + (h - 5) // 2
        for ch in s:
            for jj, row in enumerate(GLYPH[ch]):
                for ii, bit in enumerate(row):
                    if bit == '1' and 0 <= gx + ii - x0 < w and 0 <= gy + jj - y0 < h:
                        px[gx + ii, gy + jj] = shade(MAT['ivory'], 0)
            gx += 4
    elif sp == 'plate':
        for j in range(h):
            for i in range(w):
                rim = i in (0, w - 1) or j in (0, h - 1)
                px[x0 + i, y0 + j] = shade(MAT['alu'] if rim else (30, 31, 30), 0)
        s = 'M-9'
        gx, gy = x0 + (w - (len(s) * 4 - 1)) // 2, y0 + (h - 5) // 2
        for ch in s:
            for jj, row in enumerate(GLYPH[ch]):
                for ii, bit in enumerate(row):
                    if bit == '1':
                        px[gx + ii, gy + jj] = shade(MAT['ivory'], 0)
            gx += 4


def build_model():
    E = model_elements()
    bad = kit.check_ranges(E)
    dropped = kit.cull_hidden(E)
    fights = kit.zfight(E)
    if bad or fights:
        raise SystemExit(f'model check failed: ranges {bad} z-fight {fights[:8]} (+{max(0, len(fights) - 8)})')
    # atlas: one region per visible face, sized for the face, shelf packed
    faces = []
    for e in E:
        for d, f in e['faces'].items():
            _, _, _, _, (w, h) = kit.face_frame(e, d)
            faces.append((max(1, round(w * DENSITY)), max(1, round(h * DENSITY)), e, d, f))
    faces.sort(key=lambda t: (-t[1], -t[0]))
    x = y = shelf = 0
    place = []
    for w, h, e, d, f in faces:
        if x + w > ATLAS_W:
            x, y, shelf = 0, y + shelf + 1, 0
        place.append((x, y, w, h, e, d, f))
        x += w + 1
        shelf = max(shelf, h)
    used = y + shelf
    H = 1
    while H < used:
        H *= 2
    H = max(H, 16)
    atlas = Image.new('RGBA', (ATLAS_W, H), (0, 0, 0, 0))
    apx = atlas.load()
    for x0, y0, w, h, e, d, f in place:
        paint(apx, x0, y0, w, h, e, d, f)
        f['uv'] = [round(x0 * 16 / ATLAS_W, 4), round(y0 * 16 / H, 4), round((x0 + w) * 16 / ATLAS_W, 4), round((y0 + h) * 16 / H, 4)]
    out_elements = []
    for e in E:
        o = {'name': e['name'], 'from': e['from'], 'to': e['to'],
             'faces': {d: {'uv': f['uv'], 'texture': '#atlas'} for d, f in e['faces'].items()}}
        if 'rotation' in e:
            o['rotation'] = e['rotation']
        out_elements.append(o)
    model = {
        'parent': 'minecraft:block/block',
        'ambientocclusion': False,  # rotated parts pick up blotchy vanilla AO
        'textures': {'atlas': 'radaraddon:block/norden_atlas', 'particle': 'radaraddon:block/norden_atlas'},
        'elements': out_elements,
        'display': {
            'gui': {'rotation': [30, 225, 0], 'scale': [0.75, 0.75, 0.75]},
            'ground': {'translation': [0, 3, 0], 'scale': [0.4, 0.4, 0.4]},
            'fixed': {'scale': [0.6, 0.6, 0.6]},
            'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
            'firstperson_righthand': {'rotation': [0, 45, 0], 'scale': [0.4, 0.4, 0.4]},
        },
    }
    return model, atlas, {'elements': len(E), 'faces': len(faces), 'culled': dropped, 'atlas': f'{ATLAS_W}x{H}', 'used_rows': used}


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
    model, atlas, info = build_model()
    atlas.save(BLOCK_TEX / 'norden_atlas.png')
    for old in ['crinkle', 'steel', 'brass', 'knurl', 'glass', 'scale', 'drum', 'plate']:  # R3-R5 textures, replaced by the atlas
        (BLOCK_TEX / f'norden_{old}.png').unlink(missing_ok=True)
    MODEL.write_text(json.dumps(model, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    for name, fn in [('eyepiece', eyepiece), ('index', index_scale), ('pdi', pdi), ('drift', drift), ('lamp', lamp)]:
        fn().save(GUI_TEX / f'{name}.png')
    print('model', info, 'z-fight 0')


if __name__ == '__main__':
    main()
