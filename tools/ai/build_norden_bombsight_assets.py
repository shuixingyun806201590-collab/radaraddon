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

STAGGER = 0.25
DENSITY = 4
ATLAS_W = 256
MAT = {  # base colours: black paint, satin aluminium, gunmetal, knurled aluminium, smoked glass, ivory
    'body': (38, 39, 37), 'panel': (50, 51, 49), 'alu': (150, 153, 155), 'steel': (72, 75, 76), 'knurl': (138, 141, 143), 'glass': (20, 22, 23),
    'ivory': (230, 226, 212),
    'alu_flat': (176, 179, 181), 'knurl_flat': (118, 121, 123),  # knob ends: one flat colour each (see poly)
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


def poly(name, axis, c, a, lo, hi, side, end, sides=8):
    """Regular polygon prism around an axis (R9, user 11-02: knobs "不要那么多方块 而是成多边形"; R10: "顶多12边"). Thin bars of
    half-length a and half-width a*tan(180/sides deg), one per pair of opposite sides; each covers its two opposite sectors,
    so the union is exactly the regular polygon with apothem a. Minecraft rotates an element about one axis in 22.5-degree
    steps only, so the regular polygons it can build are the octagon (4 bars: 0 and 45 along each cross axis) and the
    16-gon (8 bars); a regular 12-gon would need 30-degree steps. sides = 8. The bars' end faces share a plane: they all paint
    one flat colour swatch (flat = end), so whichever the depth test picks looks the same and nothing flickers (kit.same_flat)."""
    if sides not in (8, 16):
        raise ValueError('Minecraft element rotations (22.5-degree steps) build regular 8- or 16-gons only')
    b = a * math.tan(math.radians(180.0 / sides))
    cx, cy, cz = c
    out = []
    bars = [(True, 0), (True, 45), (False, 0), (False, 45)] if sides == 8 else \
        [(True, 0), (True, 22.5), (True, -22.5), (True, 45), (True, -45), (False, 0), (False, 22.5), (False, -22.5)]
    for k, (along_u, ang) in enumerate(bars):
        hu, hv = (a, b) if along_u else (b, a)
        if axis == 'x':
            f, t, org = [lo, cy - hu, cz - hv], [hi, cy + hu, cz + hv], [(lo + hi) / 2, cy, cz]
        elif axis == 'y':
            f, t, org = [cx - hu, lo, cz - hv], [cx + hu, hi, cz + hv], [cx, (lo + hi) / 2, cz]
        else:
            f, t, org = [cx - hu, cy - hv, lo], [cx + hu, cy + hv, hi], [cx, cy, (lo + hi) / 2]
        rot = {'angle': ang, 'axis': axis, 'origin': [round(v, 4) for v in org]} if ang else None
        e = el(f'{name}_{k}', f, t, side, rotation=rot, axis=axis)
        for d in {'x': ('west', 'east'), 'y': ('down', 'up'), 'z': ('north', 'south')}[axis]:
            e['faces'][d] = {'mat': end, 'flat': end}
        out.append(e)
    return out


def model_elements():
    """R7 (user 11-02, a top view: "换几个视角就能看出问题一大堆"): fewer, larger parts. Black body carries the form; aluminium only
    on the knobs, the mirror drum, the caging knob and the objective ring; gunmetal for the base, pivot, motors and tubes. No thin
    strips or rods, no white frames, no bubbles or handle; the counter drums sit below the eyepiece where nothing hides them.
    Facing north: nose = -z (z = 0 front); the bombardier sits behind (+z) and looks forward-down through the eyepiece."""
    eye = {'angle': -22.5, 'axis': 'x', 'origin': [8, 10.4, 14]}
    E = []
    add, ext = E.append, E.extend
    # ---- stabilizer (autopilot lower half)
    add(el('base_plate', [1, 0, 1], [15, 1, 15], 'steel'))
    for x, z in [(1.5, 1.5), (13.5, 1.5), (1.5, 13.5), (13.5, 13.5)]:
        add(el('bolt', [x, 1, z], [x + 1, 1.5, z + 1], 'steel'))
    add(el('stab_body', [2, 1, 3], [14, 5, 14], 'body'))
    add(el('stab_belt', [1.75, 4.25, 2.75], [14.25, 4.75, 14.25], 'steel'))  # R8 layering: gunmetal belt under the stabilizer top
    add(el('motor_l', [0.75, 1.5, 5], [2, 4, 12], 'steel', axis='z'))
    add(el('motor_r', [14, 1.5, 5], [15.25, 4, 12], 'steel', axis='z'))
    add(el('clutch_box', [10, 1, 1.5], [13.5, 4, 3], 'body'))
    add(el('cable_plug', [11.5, 1.75, 14], [13, 3.25, 14.75], 'steel'))
    add(el('name_plate', [5, 1.75, 14], [10.5, 3.75, 14.25], 'body', {'south': 'plate'}))
    # ---- sight head on its pivot
    add(el('pivot', [5, 5, 5.5], [11, 5.75, 11.5], 'steel'))
    add(el('head', [3.5, 5.75, 4], [12.5, 11, 13], 'body'))
    add(el('head_trim', [3.25, 10.6, 3.75], [12.75, 10.85, 13.25], 'steel'))  # R8: thin trim under the top cover
    add(el('side_plate_l', [3.25, 6.5, 5], [3.5, 10.25, 12.25], 'panel'))  # R8: side covers carrying the knobs
    add(el('side_plate_r', [12.5, 6.5, 5], [12.75, 10.25, 12.25], 'panel'))
    add(el('head_top', [4, 11, 4.5], [12, 11.75, 12.5], 'body'))
    add(el('dome_0', [5.5, 11.75, 6], [10.5, 12.75, 11], 'body'))
    add(el('dome_1', [6.25, 12.75, 6.75], [9.75, 13.25, 10.25], 'body'))
    ext(poly('caging_knob', 'y', (8, 0, 8.5), 0.7, 13.1, 13.9, 'knurl', 'alu_flat'))
    add(el('index_strip', [5.5, 11.75, 11.25], [10.5, 12, 12.25], 'body', {'up': 'scale'}))
    # ---- telescope: vertical, in front, down through the base; mirror drum on top
    add(el('scope_housing', [6, 5, 1], [10, 11.5, 4], 'body'))
    add(el('scope_tube', [6.75, -0.5, 1.75], [9.25, 5, 3.25], 'steel'))
    add(el('objective_ring', [6.5, -0.75, 1.5], [9.5, -0.25, 3.5], 'alu'))
    add(el('objective', [7, -0.85, 2], [9, -0.75, 3], 'steel', {'down': 'glass'}))
    ext(poly('mirror_drum', 'y', (8, 0, 2.5), 1.4, 11.3, 12.6, 'knurl', 'knurl_flat'))
    ext(poly('mirror_cap', 'y', (8, 0, 2.5), 0.95, 12.3, 12.85, 'alu', 'alu_flat'))
    # ---- eyepiece: rear, tilted up toward the bombardier
    add(el('eye_mount', [6.5, 8.75, 13], [9.5, 11.5, 14.5], 'body'))
    add(el('eye_tube', [7.1, 9.5, 14], [8.9, 11.25, 16.25], 'steel', rotation=eye))
    add(el('eyecup', [6.75, 9.2, 16], [9.25, 11.55, 17.25], 'body', {'south': 'glass'}, rotation=eye))
    # ---- right side (east): rate knob with its cap, displacement knob
    ext(poly('rate_knob', 'x', (0, 8.5, 8.5), 1.6, 12.25, 13.75, 'knurl', 'knurl_flat'))
    ext(poly('rate_cap', 'x', (0, 8.5, 8.5), 1.05, 13.5, 14.1, 'alu', 'alu_flat'))
    ext(poly('disp_knob', 'x', (0, 8.5, 11.75), 0.8, 12.5, 13.5, 'knurl', 'alu_flat'))
    # ---- left side (west): drift knob with its cap, turn knob
    ext(poly('drift_knob', 'x', (0, 8.5, 8.5), 1.5, 2.0, 3.75, 'knurl', 'knurl_flat'))
    ext(poly('drift_cap', 'x', (0, 8.5, 8.5), 1.0, 1.6, 2.25, 'alu', 'alu_flat'))
    ext(poly('turn_knob', 'x', (0, 8.5, 11.75), 0.8, 2.5, 3.5, 'knurl', 'alu_flat'))
    # ---- rear face: disc-speed and trail drums, below the eyepiece
    add(el('disc_drum', [4.5, 6.25, 13], [7.25, 8.25, 13.25], 'body', {'south': 'drum'}, digits='25'))
    add(el('trail_drum', [8.75, 6.25, 13], [11.5, 8.25, 13.25], 'body', {'south': 'drum'}, digits='61'))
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
                k += 3 if ((j if w >= h else i) % 2) else -1          # brushed along the long side
            if mat == 'knurl':
                if knurl_rows:
                    k += 6 if j % 2 else -10
                elif knurl_cols:
                    k += 6 if i % 2 else -10
            if mat == 'body':
                k += 2 if ((i * 7 + j * 13) % 11 == 0) else 0          # faint wrinkle, not noise
            if side:
                if j == 0 and h > 1:
                    k += 5 if mat in ('body', 'panel') else 14        # lit top edge (soft: a hard line read as a crack)
                elif j == h - 1 and h > 2:
                    k -= 5 if mat in ('body', 'panel') else 12        # shaded bottom edge
            elif d == 'up':
                k += 6
                if (i in (0, w - 1) or j in (0, h - 1)) and w > 2 and h > 2:
                    k += 4 if mat == 'body' else -10
            else:
                k -= 8
            px[x0 + i, y0 + j] = shade(base, k)
    if sp == 'glass':
        for j in range(h):
            for i in range(w):
                rim = i in (0, w - 1) or j in (0, h - 1)
                px[x0 + i, y0 + j] = shade((58, 60, 60) if rim and w > 2 and h > 2 else MAT['glass'], 0)
        if w >= 3 and h >= 3:
            px[x0 + 1, y0 + 1] = shade((128, 134, 136), 0)
            if w >= 4:
                px[x0 + 2, y0 + 1] = shade((84, 90, 92), 0)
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
                px[x0 + i, y0 + j] = shade((60, 62, 62) if j in (0, h - 1) else (26, 27, 26), 0)  # black drum, ivory digits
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
                px[x0 + i, y0 + j] = shade((92, 96, 98) if rim else (30, 31, 30), 0)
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
    gaps = kit.holes(E)
    if bad or fights or gaps:
        raise SystemExit(f'model check failed: ranges {bad} z-fight {fights[:8]} (+{max(0, len(fights) - 8)}) holes {gaps}')
    # atlas: one region per visible face, sized for the face, shelf packed
    faces = []
    for e in E:
        for d, f in e['faces'].items():
            _, _, _, _, (w, h) = kit.face_frame(e, d)
            faces.append((max(1, round(w * DENSITY)), max(1, round(h * DENSITY)), e, d, f))
    # every face with the same flat key shares ONE uniform region (identical pixels, so coplanar ends cannot flicker)
    flat_keys = sorted({f['flat'] for _, _, _, _, f in faces if f.get('flat')})
    faces = [t for t in faces if not t[4].get('flat')] + [(4, 4, None, key, {'mat': key, 'swatch': key}) for key in flat_keys]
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
    swatch_uv = {}
    for x0, y0, w, h, e, d, f in place:
        uv = [round(x0 * 16 / ATLAS_W, 4), round(y0 * 16 / H, 4), round((x0 + w) * 16 / ATLAS_W, 4), round((y0 + h) * 16 / H, 4)]
        if f.get('swatch'):
            for j in range(h):
                for i in range(w):
                    apx[x0 + i, y0 + j] = MAT[f['swatch']] + (255,)
            swatch_uv[f['swatch']] = uv
            continue
        paint(apx, x0, y0, w, h, e, d, f)
        f['uv'] = uv
    for e in E:
        for f in e['faces'].values():
            if f.get('flat'):
                f['uv'] = swatch_uv[f['flat']]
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
        'textures': {'atlas': 'radaraddon:block/norden_atlas', 'particle': 'radaraddon:block/norden_particle'},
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
    part = Image.new('RGBA', (16, 16))
    pp = part.load()
    for y in range(16):
        for x in range(16):
            pp[x, y] = shade(MAT['body'], 6 if (x * 5 + y * 3) % 7 == 0 else 0)  # breaking particles: black paint only
    part.save(BLOCK_TEX / 'norden_particle.png')
    for old in ['crinkle', 'steel', 'brass', 'knurl', 'glass', 'scale', 'drum', 'plate']:  # R3-R5 textures, replaced by the atlas
        (BLOCK_TEX / f'norden_{old}.png').unlink(missing_ok=True)
    MODEL.write_text(json.dumps(model, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    (GUI_TEX / 'pdi.png').unlink(missing_ok=True)  # R11: the sight has no target, so no PDI meter
    for name, fn in [('eyepiece', eyepiece), ('index', index_scale), ('drift', drift), ('lamp', lamp)]:
        fn().save(GUI_TEX / f'{name}.png')
    print('model', info, 'z-fight 0, holes 0')


if __name__ == '__main__':
    main()
