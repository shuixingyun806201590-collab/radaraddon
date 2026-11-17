"""Giant rotary cannon as a player-built block kit (ROT-2a, art + placement rules only).

User 11-17 rounds (full history in docs/ai/assets/cbc_rotary_cannon_20261117/giant/README_CN.md):
  1-3  scaled-up ROT-1 and the prefab gun rejected -> player-built kit: barrel count, length and part positions are the
       player's, rotor cross-section 3x3, only the giant gun
  4    loader ("装弹机") = 3x3x4 multiblock of 36 casings; bronze rails and barrels painted flat
  5    drive behind the loader (3x3x2, exposed ring gears, 1x1x2 power inputs) -> "额 不要向外凸出 最好做进3x3x4里面"
  6    (this file) the drive lives inside the 3x3x4: one 32-tooth ring gear on the rear of the cage; power inputs replace
       rear-layer corner casings (pinion on the cell centre, flush shaft port in the rear plate).  Barrels are CBCMS
       steel single-cannon barrels placed as real blocks ("要不炮管换成cbcms的标准钢制炮管吧", "不是cbc本体的"), up to 8
       ("做成8管的"): formed, each barrel is drawn on a circle r 1.0 at its slot angle, so the corner ones move 0.29 inward.

Grid (gun-local, forward = -Z, one cell = one block, rotor axis through cell column (0,0)):
  z = 0..3     loader: 36 cells = receiver casings; any of the 4 corners of the rear layer (z 3) may be a power input
               instead.  Formed: open frame, wavy cam groove, one long bolt per barrel column, case trough, rotating cage
               with the ring gear at its rear, corner pinions + motors, flush rear plate (bearing, shaft ports, lamp).
  z = -1..-n   spine (or clamp spine) at the centre; CBCMS steel single-cannon barrels (thin 6 px / wide 8 px / large
               10 px) in any of the 8 cells around it.  Formed, barrels sit on a circle r 1.0 (edge cells: their own cell
               centre; corner cells: pulled in from 1.41, axis-aligned as placed) -- a barrel left on a corner cell centre
               would sweep out of the 3x3.
  outside the loader: feeders and trunnion bosses on any face, any of its 4 layers.
Nothing but feeders / trunnions leaves the 3x3 cross-section or the back of the loader (checked in validate()).

Run:  CBCMS_JAR=... python -X utf8 art/cbc_rotary_cannon_20261117/build_giant_kit.py [--quick]
      CBCMS_JAR = a cbcmoreshells jar that has the single-cannon barrels; read only, for the barrel models and preview
      textures.  Those textures are blanked in every exported atlas (in game the CBCMS blocks render themselves).
Output: docs/ai/assets/cbc_rotary_cannon_20261117/giant/
"""
from pathlib import Path
import sys, os, io, json, copy, math, shutil, zipfile, hashlib, base64
import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_giant as G                  # noqa: E402  (palette, painters, mesh helpers, ammo, big outlet, compositing)

R, s = G.R, G.s
OUT = R.ROOT / 'docs/ai/assets/cbc_rotary_cannon_20261117/giant'
R.OUT = G.OUT = OUT
G.AXG = AXG = 2.5                        # cells cy = -2..2 sit at y 0..5
P, ngon, zprism, rect_at, box = G.P, G.ngon, G.zprism, G.rect_at, G.box
CBCMS_JAR = Path(os.environ.get('CBCMS_JAR', 'D:/5/libs/cbcmoreshells-0.2.23.jar'))

# ---------------------------------------------------------------- materials (round 4: bronze rails painted clean)
G.GPAL.update({'g_fins': ('#3c4248', '#59626a', '#262a2e'), 'g_bronze_flat': ('#94703f', '#b38c55', '#6b4f28'),
               'g_case': ('#4a4741', '#77716a', '#2b2926')})
R.PAL.update(G.GPAL)
R.NOVAR = tuple(R.NOVAR) + ('g_fins', 'g_bronze_flat')
_gp = G.gpaint


def kpaint(style, w, h, p):
    name, _, var = style.partition(':')
    if name.startswith('g_case_'):
        return paint_case(name[7:], w, h)
    if name.startswith('g_port_'):
        return paint_port(name[7:], w, h)
    if name not in ('g_fins', 'g_sleeve', 'g_bronze', 'g_bronze_flat'):
        return _gp(style, w, h, p)
    c, hi, lo = (R.px(x) for x in G.GPAL[name])
    base = R.mix(c, hi, .2) if var == 'up' else R.mix(c, lo, .45) if var == 'down' else c
    im = Image.new('RGBA', (w, h), base)
    d = ImageDraw.Draw(im)
    long_x = w >= h
    L, C = (w, h) if long_x else (h, w)

    def line(b, col):                      # one full-length line across position b of the short axis
        d.line(((0, b, w - 1, b) if long_x else (b, 0, b, h - 1)), fill=col)
    if name == 'g_fins':                   # fins: quiet ribs every 4 px (rib lit edge + shadow)
        for a in range(2, L - 1, 4):
            d.line(((a, 0, a, h - 1) if long_x else (0, a, w - 1, a)), fill=R.mix(c, lo, .55))
            d.line(((a + 1, 0, a + 1, h - 1) if long_x else (0, a + 1, w - 1, a + 1)), fill=R.mix(c, hi, .30))
        return im
    if name in ('g_sleeve', 'g_bronze') and C >= 5:   # one lit lip, one contact line, nothing else
        line(0, R.mix(base, hi, .45))
        line(C - 1, R.mix(base, lo, .55))
    return im                              # g_bronze_flat: flat (segmented rails must not show per-segment edges)


def paint_case(sides, w, h):
    """Loader casing face, 16x16: flat iron plate; a raised frame strip + rivets only on the sides where the casing
    group ends (like the ammo box: interior seams stay invisible)."""
    c, hi, lo = (R.px(x) for x in G.GPAL['g_case'])
    contact = R.mix(lo, (0, 0, 0, 255), .35)
    im = Image.new('RGBA', (w, h), c)
    d = ImageDraw.Draw(im)
    strip = {'T': [(0, 0, w - 1, 0, hi), (0, 1, w - 1, 1, R.mix(c, hi, .35)), (0, 2, w - 1, 2, R.mix(c, lo, .5))],
             'B': [(0, h - 1, w - 1, h - 1, contact), (0, h - 2, w - 1, h - 2, lo), (0, h - 3, w - 1, h - 3, R.mix(c, hi, .3))],
             'L': [(0, 0, 0, h - 1, R.mix(c, hi, .6)), (1, 0, 1, h - 1, R.mix(c, hi, .25)), (2, 0, 2, h - 1, R.mix(c, lo, .45))],
             'R': [(w - 1, 0, w - 1, h - 1, lo), (w - 2, 0, w - 2, h - 1, R.mix(c, lo, .5)), (w - 3, 0, w - 3, h - 1, R.mix(c, hi, .25))]}
    for sd in sides:
        for x0, y0, x1, y1, col in strip.get(sd, []):
            d.line((x0, y0, x1, y1), fill=col)
    for sd in sides:                       # rivets in the frame strip, 4 px apart
        for t in range(3, 14, 4):
            x, y = {'T': (t, 1), 'B': (t, h - 2), 'L': (1, t), 'R': (w - 2, t)}.get(sd, (None, None))
            if x is not None:
                d.point((x, y), fill=R.mix(c, hi, .8))
    return im


def paint_port(sides, w, h):
    """Rear face of a power input (unformed): the casing face with a flush bronze shaft port in the middle."""
    im = paint_case(sides, w, h)
    d = ImageDraw.Draw(im)
    b, bh, bl = (R.px(x) for x in G.GPAL['g_bronze_flat'])
    d.rectangle((4, 4, 11, 11), fill=b)
    d.line((4, 4, 11, 4), fill=bh)
    d.line((4, 4, 4, 11), fill=bh)
    d.line((5, 11, 11, 11), fill=bl)
    d.line((11, 5, 11, 11), fill=bl)
    d.rectangle((6, 6, 9, 9), fill=(22, 22, 24, 255))
    d.rectangle((7, 7, 8, 8), fill=R.px(G.GPAL['g_steel'][1]))
    return im


s.paint = kpaint

# ---------------------------------------------------------------- dimensions
SLOTS = {(1, 0): 0, (1, 1): 45, (0, 1): 90, (-1, 1): 135, (-1, 0): 180, (-1, -1): 225, (0, -1): 270, (1, -1): 315}
CORNERS = [(1, 1), (-1, 1), (-1, -1), (1, -1)]
BARRELS = {'barrel_thin': ('steel_single_cannon_barrel', '细钢单管炮管', 6),     # CBCMS ids, names, square section (px)
           'barrel_wide': ('wide_steel_single_cannon_barrel', '宽钢单管炮管', 8),
           'barrel_large': ('large_steel_single_cannon_barrel', '超宽钢单管炮管', 10)}
RB = 1.0                                  # formed barrel / bolt circle (= edge cell centre; corner barrels pulled in)
SPINE, DISC, FR = .20, 1.28, 1.34         # spine apothem, cage front disc, inner edge of the fixed frame rings
CLAMP = 1.44                              # clamp disc circumradius (16-gon): sweep stays inside the 3x3
CAM = (1.20, 1.34)                        # cam groove rails (radial band)
RL = 4                                    # loader length (blocks): z cells 0..3
A = .80                                   # bolt stroke amplitude: front face z = BOLT_C + A sin(angle)
BOLT_C = .44                              # -> -0.36 at the bottom (in battery, against the front disc), 1.24 at the top
BOLT_LEN, ROLLER_AT, ROLLER_R = 1.40, .85, 1.25
GZ = RL - .5 - .64                        # ring gear plane (z 2.78..2.94), right behind the bolts' rearmost point 2.64
GEAR = dict(n=32, pitch=1.131, root=1.04, tip=1.19, half=.08, w=(.065, .03))   # on the cage
PIN = dict(n=8, pitch=.283, root=.19, tip=.35, w=(.06, .028))                  # power-input pinion (4:1)
CD = math.hypot(1, 1)                     # pinion on the corner cell centre
assert abs(GEAR['pitch'] + PIN['pitch'] - CD) < 1e-3
FEED_PITCH = G.FEED_PITCH
OUTSIDE = {(x, y) for x in (-2, 2) for y in (-1, 0, 1)} | {(x, y) for y in (-2, 2) for x in (-1, 0, 1)}
PORT_TILES = set()


def cam_z(theta):
    """Groove centre at angle theta = roller centre of a bolt standing there."""
    return BOLT_C + ROLLER_AT + A * math.sin(theta)


def slot_xy(cx, cy):
    th = math.radians(SLOTS[(cx, cy)])
    return RB * math.cos(th), RB * math.sin(th)


def rot2(x, y, deg):
    a = math.radians(deg)
    return x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)


def rbox(m, name, x0, y0, z0, x1, y1, z1, g, style, deg, faces=None):
    xs, ys = zip(*[rot2(x, y, deg) for x in (x0, x1) for y in (y0, y1)])
    return box(m, name, min(xs), min(ys), z0, max(xs), max(ys), z1, g, style, faces)


# ---------------------------------------------------------------- builds (what a player placed: (type, cx, cy, z))
def build(name, title, slots, length, kind, clamps=(), motors=((1, 1),), feeders=((-2, 1, 2),), trunnions=((-2, 0, 1), (2, 0, 1))):
    """motors: rear-layer corners holding a power input instead of a casing."""
    blocks = [('power_input' if (x, y) in motors and z == RL - 1 else 'receiver_casing', x, y, z)
              for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)]
    for i in range(1, length + 1):
        blocks.append(('clamp_spine' if i in clamps else 'spine', 0, 0, -i))
        blocks += [(kind, *sl, -i) for sl in slots]
    blocks += [('feeder', *c) for c in feeders] + [('trunnion', *c) for c in trunnions]
    return dict(name=name, title=title, kind=kind, blocks=blocks)


BUILDS = [build('A', '8 管 · 2 节 · 宽管', list(SLOTS), 2, 'barrel_wide', clamps={2}),
          build('B', '8 管 · 5 节 · 超宽管 · 重型', list(SLOTS), 5, 'barrel_large', clamps={2, 4, 5}, motors=CORNERS,
                feeders=((-2, 1, 2), (2, 1, 2))),
          build('C', '4 管 · 6 节 · 细管', [(1, 0), (0, 1), (-1, 0), (0, -1)], 6, 'barrel_thin', clamps={2, 4, 6},
                motors=((1, 1), (-1, -1)), feeders=((2, -1, 0),))]


# ---------------------------------------------------------------- placement rules (what the game would check)
def check_build(blocks):
    at = {(cx, cy, z): t for t, cx, cy, z in blocks}
    err, warn = [], []
    missing = [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL) if at.get((x, y, z)) not in ('receiver_casing', 'power_input')]
    if missing:
        err.append(f'机匣外壳没放满 3×3×4（还缺 {len(missing)} 块），装弹机不成型')
    inputs = [c for c, t in at.items() if t == 'power_input']
    if not inputs:
        err.append('至少一个动力输入（放在装弹机最后一层的角上，替换那里的机匣外壳）')
    for cx, cy, z in inputs:
        if (cx, cy) not in CORNERS or z != RL - 1:
            err.append(f'动力输入 ({cx},{cy},{z}) 只能放在装弹机最后一层的 4 个角上')
    n = 0
    while at.get((0, 0, -n - 1)) in ('spine', 'clamp_spine'):
        n += 1
    cols = []
    for (cx, cy, z), t in at.items():
        if t in ('feeder', 'trunnion') and not ((cx, cy) in OUTSIDE and 0 <= z < RL):
            err.append(f'{"供弹器" if t == "feeder" else "耳轴座"} ({cx},{cy},{z}) 要贴在机匣外侧')
        if t not in BARRELS:
            continue
        if z > -1 or (cx, cy) not in SLOTS:
            err.append(f'炮管 ({cx},{cy},{z}) 只能放在机匣前方、主轴周围 8 个槽位')
            continue
        if -z > n:
            err.append(f'炮管 ({cx},{cy}) 第 {-z} 节超出主轴（主轴只有 {n} 节）')
        behind = at.get((cx, cy, z + 1))
        if z < -1 and behind not in BARRELS:
            err.append(f'炮管 ({cx},{cy}) 第 {-z} 节和后面不连续')
        elif z < -1 and behind != t:
            err.append(f'炮管 ({cx},{cy}) 一列要同一种粗细（第 {-z} 节是{BARRELS[t][1]}，后一节是{BARRELS[behind][1]}）')
        if z == -1:
            cols.append(((cx, cy), t))
    if len(cols) < 2:
        err.append('至少 2 列炮管')
    lean = np.sum([[math.cos(math.radians(SLOTS[c])), math.sin(math.radians(SLOTS[c]))] for c, _ in cols] or [[0, 0]], axis=0)
    if np.hypot(*lean) > .01:
        warn.append('炮管分布不对称：转子偏重')
    if len({t for _, t in cols}) > 1:
        warn.append('各列炮管粗细不同')
    if not any(t == 'feeder' for t in at.values()):
        err.append('至少一个供弹器（贴在机匣外侧）')
    run = 0
    for i in range(1, n + 1):
        run = 0 if at.get((0, 0, -i)) == 'clamp_spine' else run + 1
        if run > 3:
            warn.append(f'第 {i - 3}–{i} 节连续 4 节没有管箍（散布变大）')
            break
    return err, warn


# ---------------------------------------------------------------- unformed casing (ammo-box style joins)
def casing_scene(m, cells, ports=(), tag='receiver_casing'):
    """Unformed casing blocks; cells in `ports` are power inputs: same casing, shaft port on the rear (south) face."""
    cells, ports = set(cells), set(ports)
    nb = {'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0), 'south': (0, 0, 1), 'north': (0, 0, -1)}
    letter = {'top': 'T', 'bottom': 'B', 'left': 'L', 'right': 'R'}
    res = []
    for cx, cy, z in cells:
        lo = np.array([cx - .5, AXG + cy - .5, z - .5]) * 16
        hi = lo + 16
        pts = np.array([[lo[0], lo[1], lo[2]], [hi[0], lo[1], lo[2]], [hi[0], hi[1], lo[2]], [lo[0], hi[1], lo[2]],
                        [lo[0], lo[1], hi[2]], [hi[0], lo[1], hi[2]], [hi[0], hi[1], hi[2]], [lo[0], hi[1], hi[2]]], float)
        faces = {}
        for f, dv in nb.items():
            if (cx + dv[0], cy + dv[1], z + dv[2]) in cells:
                continue
            sides = ''.join(sorted(letter[side] for e, side in R.FACE_SIDE[f].items()
                                   if (cx + nb[e][0], cy + nb[e][1], z + nb[e][2]) not in cells)) or '0'
            port = f == 'south' and (cx, cy, z) in ports
            if port:
                PORT_TILES.add(sides)
            u, v, _, _ = m.atlas.tile(('g_port_' if port else 'g_case_') + sides, 16, 16)
            faces[f] = [u, v, u + 16, v + 16]
        kind = 'power_input' if (cx, cy, z) in ports else tag
        res.append(dict(name=f'{kind}@{cx},{cy},{z}', _points=pts, faces=faces, group='visual', face_indices={f: s.core.FACES[f] for f in faces}))
    return res


# ---------------------------------------------------------------- CBCMS barrels (their block model, read from the jar)
_CBCMS = {}


def cbcms_model(kind):
    if kind not in _CBCMS:
        with zipfile.ZipFile(CBCMS_JAR) as z:
            d = R.cbc_json(z, f'assets/cbcmoreshells/models/block/{BARRELS[kind][0]}.json')
            for e in d['elements']:
                for info in e['faces'].values():
                    tex = info['texture']
                    while tex.startswith('#'):
                        tex = d['textures'][tex[1:]]
                    ns, rel = tex.split(':')
                    tp = f'assets/{ns}/textures/{rel}.png'
                    if 'cbc:' + tp not in R.TEXTURES:
                        raw = z.read(tp)
                        R.SOURCES[tp] = hashlib.sha256(raw).hexdigest()
                        R.TEXTURES['cbc:' + tp] = Image.open(io.BytesIO(raw)).convert('RGBA')
                    info['_key'] = 'cbc:' + tp
        _CBCMS[kind] = d
    return _CBCMS[kind]


def cbcms_barrel(m, name, kind, cx, cy, z, group):
    """The CBCMS block model as placed facing north (its own model frame = ours: no rotation), centred on (cx, cy)."""
    for i, e in enumerate(cbcms_model(kind)['elements']):
        off = np.array([cx - .5, AXG + cy - .5, z - .5])
        lo, hi = np.array(e['from']) / 16 + off, np.array(e['to']) / 16 + off
        cube = m.box(f'{name}:cbcms_{i}', lo, hi, group, 'iron')
        x, y0, z0 = lo * 16
        X, Y, Z = hi * 16
        cube['type'] = 'mesh'
        cube['origin'] = [0, 0, 0]
        cube['vertices'] = {str(k): list(q) for k, q in enumerate([(x, y0, z0), (X, y0, z0), (X, Y, z0), (x, Y, z0),
                                                                   (x, y0, Z), (X, y0, Z), (X, Y, Z), (x, Y, Z)])}
        mapped = {}
        for face, info in e['faces'].items():
            im = R.TEXTURES[info['_key']]
            u, v, U, V = m.atlas.tile(info['_key'], *im.size)
            q = info.get('uv', [0, 0, 16, 16])
            uv4 = [u + q[0] / 16 * im.width, v + q[1] / 16 * im.height, u + q[2] / 16 * im.width, v + q[3] / 16 * im.height]
            keys = list(map(str, s.core.FACES[face]))
            uv = s.uvcoords({'faces': {face: uv4}}, face)
            shift = info.get('rotation', 0) // 90
            uv = uv[shift:] + uv[:shift]
            mapped[face] = {'vertices': keys, 'uv': dict(zip(keys, uv)), 'texture': 0}
        cube['faces'] = mapped


def public_image(img, atlas):
    """Copy of an atlas-sized image with the CBCMS tiles blanked (we do not redistribute their textures)."""
    out = img.copy()
    d = ImageDraw.Draw(out)
    for r in atlas.regions:
        if 'cbcmoreshells' in r['style']:
            u, v, U, V = r['uv']
            d.rectangle((u - 1, v - 1, U, V), fill=(128, 128, 128, 255))
    return out


# ---------------------------------------------------------------- block geometry
def bid(t, cx, cy, z):
    return f'{t}@{cx},{cy},{z}'


def gear_teeth(m, prefix, spec, cx, cy, g, phase_deg):
    wr, wt = spec['w']
    for i in range(spec['n']):
        a = math.radians(phase_deg) + 2 * math.pi * i / spec['n']
        u = np.array([math.cos(a), math.sin(a)])
        v = np.array([-u[1], u[0]])
        c = np.array([cx, cy])
        root = spec['root'] - .01
        pts = [c + u * root - v * wr, c + u * spec['tip'] - v * wt, c + u * spec['tip'] + v * wt, c + u * root + v * wr]
        zprism(m, f'{prefix}_{i}', [P(*q) for q in pts], GZ - GEAR['half'] + .01, GZ + GEAR['half'] - .01, g, 'g_steel')


def clamp(m, k, z, rotor):
    """Clamp spine: one disc through which every barrel of that layer passes (any count, any width)."""
    zprism(m, f'{k}:clamp', ngon(16, CLAMP, 0, 0, math.pi / 16), z - .36, z - .20, rotor, 'g_steel', 'g_disc')


def add_build(b, samples=False):
    m = s.Model()
    m.atlas = R.Atlas()
    gun = m.group('gun', origin=(0, AXG, 0))
    fixed = m.group('fixed', gun, origin=(0, AXG, 0))
    rotor = m.group('rotor', gun, origin=(0, AXG, 0))
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    meta = dict(bolts=[], pinions=[], sprockets=[], barrels=0)
    for t, cx, cy, z in b['blocks']:
        k = bid(t, cx, cy, z)
        if t in ('spine', 'clamp_spine'):
            front = at.get((0, 0, z - 1)) not in ('spine', 'clamp_spine')
            zprism(m, f'{k}:spine', ngon(12, SPINE), z - (.38 if front else .5), z + .5, rotor, 'g_steel')
            if front:
                zprism(m, f'{k}:nut', ngon(6, .28), z - .5, z - .38, rotor, 'g_iron')
            if t == 'clamp_spine':
                clamp(m, k, z, rotor)
        elif t in BARRELS:
            cbcms_barrel(m, k, t, *slot_xy(cx, cy), z, rotor)
        elif t == 'feeder':
            deg = 0 if cx == -2 else 180 if cx == 2 else 270 if cy == 2 else 90
            off = rot2(cx, cy, -deg)[1]
            plate = [P(*rot2(x, off + y, deg)) for x, y in [(-2.45, -.45), (-1.5, -.45), (-1.5, .45), (-2.20, .45), (-2.45, .20)]]
            zprism(m, f'{k}:plate_front', plate, z - .46, z - .40, fixed, 'g_iron')
            zprism(m, f'{k}:plate_rear', plate, z + .40, z + .46, fixed, 'g_iron')
            sc = rot2(-2.0, off, deg)
            zprism(m, f'{k}:roller', ngon(8, .07, *rot2(-2.30, off + .28, deg)), z - .40, z + .40, fixed, 'g_steel')
            rbox(m, f'{k}:tray', -1.78, off - .34, z - .38, -1.5, off - .28, z + .38, fixed, 'g_steel', deg)
            sg = m.group(f'sprocket_{cx}_{cy}_{z}', fixed, origin=(sc[0], AXG + sc[1], z))
            zprism(m, f'{k}:shaft', ngon(8, .06, *sc), z - .40, z + .40, sg, 'g_steel')
            zprism(m, f'{k}:wheel_rear', ngon(6, .30, *sc), z - .36, z - .32, sg, 'g_steel')
            zprism(m, f'{k}:wheel_front', ngon(6, .30, *sc), z + .06, z + .10, sg, 'g_steel')
            for j in range(3):
                a = math.pi / 2 + 2 * math.pi * j / 3
                zprism(m, f'{k}:round_{j}', rect_at(a, .21, .12, .12, *sc), z - .32, z + .20, sg, 'brass')
                cc = np.array(sc) + .21 * np.array([math.cos(a), math.sin(a)])
                tip = [(cc[0] + dx, AXG + cc[1] + dy, z + zz) for zz, r in [(.20, .11), (.38, .03)] for dx, dy in [(-r, -r), (r, -r), (r, r), (-r, r)]]
                R.vmesh(m, f'{k}:round_{j}_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], sg, 'tip')
            meta['sprockets'].append(f'sprocket_{cx}_{cy}_{z}')
        elif t == 'trunnion':
            deg = 0 if cx < 0 else 180
            rbox(m, f'{k}:plate', -1.62, -.45, z - .45, -1.5, .45, z + .45, fixed, 'g_iron', deg)
            xa, xb = sorted([rot2(-1.62, 0, deg)[0], rot2(-2.0, 0, deg)[0]])
            r = .30 / math.cos(math.pi / 8)
            poly = [(AXG + cy + r * math.cos(math.pi / 8 + q * math.pi / 4), z + r * math.sin(math.pi / 8 + q * math.pi / 4)) for q in range(8)]
            R.prism(m, f'{k}:boss', poly, [xa, xb], 0, fixed, 'g_bronze', 'g_bronze')
    if not check_build(b['blocks'])[0]:            # formed loader (all 36 cells present)
        cols = sorted({(cx, cy) for t, cx, cy, z in b['blocks'] if t in BARRELS and z == -1})
        meta['barrels'] = len(cols)
        motors = sorted((cx, cy) for t, cx, cy, z in b['blocks'] if t == 'power_input')
        receiver(m, fixed, rotor, cols, motors, meta)
        for cx, cy in motors:
            power_input(m, bid('power_input', cx, cy, RL - 1), cx, cy, fixed, meta)
    if samples:                                    # loose CBCMS barrels for the kit sheet (own root, not part of the gun)
        sg = m.group('samples', origin=(0, 0, 0))
        for i, kind in enumerate(BARRELS):
            cbcms_barrel(m, f'sample_{kind}', kind, 20 + 2 * i, 0, 0, sg)
    return m, meta


def power_input(m, k, cx, cy, fixed, meta):
    """Power input = a rear-layer corner cell of the loader.  Pinion on the cell centre (CD = sqrt 2, meshing the cage's
    ring gear 4:1) on a bracket from the corner post; gearbox / motor housing behind it; the shaft end sits flush in a
    hole of the rear plate, so a Create shaft (or an FE cable) connects straight from behind.  Nothing leaves the cell."""
    z1 = RL - .5
    th = math.atan2(cy, cx)
    pg = m.group(f'pinion_{cx}_{cy}', fixed, origin=(cx, AXG + cy, GZ))
    zprism(m, f'{k}:pinion_shaft', ngon(8, .07, cx, cy), GZ - .18, z1 - .08, pg, 'g_steel')
    zprism(m, f'{k}:pinion', ngon(16, PIN['root'], cx, cy), GZ - GEAR['half'], GZ + GEAR['half'], pg, 'g_steel', 'g_disc')
    gear_teeth(m, f'{k}:pinion_tooth', PIN, cx, cy, pg, math.degrees(th) + 180)
    box(m, f'{k}:shaft_end', cx - .125, cy - .125, z1 - .08, cx + .125, cy + .125, z1 - .005, pg, 'g_steel')
    zprism(m, f'{k}:bearing', ngon(8, .13, cx, cy, math.pi / 8), GZ - .20, GZ - .10, fixed, 'g_iron')
    zprism(m, f'{k}:bearing_arm', rect_at(th, (CD + 1.84) / 2, (1.84 - CD) / 2, .05), GZ - .19, GZ - .11, fixed, 'g_iron')
    zprism(m, f'{k}:motor_bell', ngon(8, .26, cx, cy, math.pi / 8), GZ + .09, GZ + .13, fixed, 'g_bronze')
    zprism(m, f'{k}:motor', ngon(8, .34 / math.cos(math.pi / 8), cx, cy, math.pi / 8), GZ + .13, z1 - .08, fixed, 'g_fins', 'g_iron')
    ya, yb = sorted([cy * 1.34, cy * 1.44])
    box(m, f'{k}:terminal_box', cx - .12, ya, GZ + .24, cx + .12, yb, GZ + .44, fixed, 'g_iron')
    meta['pinions'].append(f'pinion_{cx}_{cy}')


def receiver(m, fixed, rotor, cols, motors, meta):
    """Formed 3x3x4 loader: fixed open frame + wavy cam groove + case trough + flush rear plate; rotating cage (front
    disc, tie rods, spine, ring gear at the rear) with one long bolt per column."""
    k, z0, z1 = 'receiver', -.5, RL - .5
    zm = (z0 + z1) / 2
    for sx in (-1, 1):
        for sy in (-1, 1):
            xa, xb = sorted([sx * 1.30, sx * 1.5])
            ya, yb = sorted([sy * 1.30, sy * 1.5])
            box(m, f'{k}@frame:post_{sx}_{sy}', xa, ya, z0, xb, yb, z1 - .08, fixed, 'g_iron')
            th = math.atan2(sy, sx)
            c = cam_z(th)
            zprism(m, f'{k}@frame:cam_bracket_{sx}_{sy}', rect_at(th, (CAM[1] - .02 + 1.84) / 2, (1.84 - CAM[1] + .02) / 2, .06), c - .09, c + .09, fixed, 'g_iron')
    for ring, (za, zb) in (('front', (z0 + .04, z0 + .14)), ('mid', (zm - .05, zm + .05))):
        for nm, (x0, y0, x1, y1) in [('t', (-FR, FR, FR, 1.5)), ('b', (-FR, -1.5, FR, -FR)), ('l', (-1.5, -FR, -FR, FR)), ('r', (FR, -FR, 1.5, FR))]:
            box(m, f'{k}@frame:{ring}_{nm}', x0, y0, za, x1, y1, zb, fixed, 'g_iron')
    holes = {(0, 0): .20, **{c: .16 for c in motors}}                 # rear plate: one tile per cell, holes for the
    for x in (-1, 0, 1):                                              # bearing cap and the shaft ports (all flush)
        for y in (-1, 0, 1):
            x0, x1, y0, y1 = x - .5, x + .5, y - .5, y + .5
            if (x, y) not in holes:
                box(m, f'{k}@frame:rear_{x}_{y}', x0, y0, z1 - .08, x1, y1, z1, fixed, 'g_iron')
                continue
            h = holes[(x, y)]
            for nm, (a0, b0, a1, b1) in [('t', (x0, y + h, x1, y1)), ('b', (x0, y0, x1, y - h)), ('l', (x0, y - h, x - h, y + h)), ('r', (x + h, y - h, x1, y + h))]:
                box(m, f'{k}@frame:rear_{x}_{y}_{nm}', a0, b0, z1 - .08, a1, b1, z1, fixed, 'g_iron')
    zprism(m, f'{k}@frame:rear_bearing', ngon(12, .42), z1 - .44, z1 - .08, fixed, 'g_iron')
    zprism(m, f'{k}@frame:rear_cap', ngon(12, .19), z1 - .08, z1 - .005, fixed, 'g_bronze')
    box(m, f'{k}@frame:lamp_lens', -.09, 1.16, z1 - .03, .09, 1.34, z1 + .004, fixed, 'lamp')     # warning lamp, flush
    lit = m.group('lamp_glow', fixed, origin=(0, AXG + 1.25, z1))
    box(m, 'lamp_lit', -.095, 1.155, z1 - .035, .095, 1.345, z1 + .006, lit, 'lamp_lit')
    box(m, f'{k}@frame:case_trough', -.40, -1.48, z0 + .14, .40, -1.38, zm - .05, fixed, 'g_iron', faces={'down': 'hole'})
    nseg = 48                                      # cam: two thin bronze rails following the groove (bolt rollers run between);
    hexa = [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]]   # each segment's ends follow the
    for j in range(nseg):                                                                        # wave, so the rail is one smooth band
        a0, a1 = 2 * math.pi * j / nseg, 2 * math.pi * (j + 1) / nseg
        for side, (d0, d1) in (('front', (-.09, -.05)), ('back', (.05, .09))):
            v = [(r * math.cos(a), AXG + r * math.sin(a), cam_z(a) + dz) for dz in (d0, d1) for r, a in [(CAM[0], a0), (CAM[1], a0), (CAM[1], a1), (CAM[0], a1)]]
            R.vmesh(m, f'{k}@frame:cam_{side}_{j}', v, hexa, fixed, 'g_bronze_flat')
    zprism(m, f'{k}@cage:front_disc', ngon(16, DISC, 0, 0, math.pi / 16), z0, z0 + .10, rotor, 'g_steel', 'g_disc')
    zprism(m, f'{k}@cage:spine', ngon(12, SPINE), z0 + .10, z1 - .20, rotor, 'g_steel')
    for j in range(8):
        a = math.radians(22.5 + 45 * j)
        zprism(m, f'{k}@cage:tie_rod_{j}', ngon(8, .05, .80 * math.cos(a), .80 * math.sin(a)), z0 + .10, GZ - GEAR['half'], rotor, 'g_steel')
    zprism(m, f'{k}@cage:gear', ngon(32, GEAR['root'], 0, 0, math.pi / 32), GZ - GEAR['half'], GZ + GEAR['half'], rotor, 'g_steel', 'g_disc')
    gear_teeth(m, f'{k}@cage:gear_tooth', GEAR, 0, 0, rotor, -180 / GEAR['n'])    # gaps face the four corner pinions
    for cx, cy in cols:
        th = math.radians(SLOTS[(cx, cy)])
        bg = m.group(f'bolt_{cx}_{cy}', rotor, origin=(0, AXG, 0))
        zf = BOLT_C
        zprism(m, f'bolt@{cx},{cy}:body', rect_at(th, RB, .13, .13), zf + .10, zf + BOLT_LEN, bg, 'g_bolt')
        zprism(m, f'bolt@{cx},{cy}:head', rect_at(th, RB, .15, .15), zf, zf + .10, bg, 'g_steel')
        zprism(m, f'bolt@{cx},{cy}:roller', rect_at(th, (RB + .13 + ROLLER_R) / 2, (ROLLER_R - RB - .13) / 2, .05), zf + ROLLER_AT - .05, zf + ROLLER_AT + .05, bg, 'g_bronze')
        meta['bolts'].append((f'bolt_{cx}_{cy}', th, f'bolt@{cx},{cy}:body'))


# ---------------------------------------------------------------- animation
W = 360.0


def motion(d, meta):
    gname, th, ename = meta['bolts'][0]
    a = s.rig.clip(d, '_sg', 1, {'rotor': {'rotation': [(0, [0, 0, 30])]}})
    c = next(e for e in s.scene(d, a, 0) if e['name'] == ename)['_points'].mean(0) / 16
    d['animations'].remove(a)
    turned = math.degrees(math.atan2(c[1] - AXG, c[0])) - math.degrees(th)
    sign = 1 if abs(((turned - 30) + 180) % 360 - 180) < 2 else -1
    T = 3 * 360 / W
    times = np.round(np.arange(0, T + 1e-9, .02), 4)
    ang = lambda t: W * t
    ch = {'rotor': {'rotation': [(float(t), [0, 0, ang(t)]) for t in times]}}
    for gname, th, _ in meta['bolts']:
        ch[gname] = {'position': [(float(t), [0, 0, A * math.sin(th + math.radians(sign * ang(t))) * 16]) for t in times]}
    for p in meta['pinions']:
        ch[p] = {'rotation': [(float(t), [0, 0, -ang(t) * GEAR['n'] / PIN['n']]) for t in times]}
    for sp in meta['sprockets']:
        ch[sp] = {'rotation': [(float(t), [0, 0, -ang(t) * meta['barrels'] / 3]) for t in times]}
    ch['lamp_glow'] = {'scale': [(0, [.001] * 3)]}
    clip = s.rig.clip(d, 'fire', T, ch)
    clip['loop'] = 'loop'
    return clip


# ---------------------------------------------------------------- validation
def radial(p, cx=0., cy=0.):
    return np.hypot(p[:, 0] - cx, p[:, 1] - AXG - cy)


def validate(b, d, meta):
    rep = {'build': b['name'], 'blocks': len(b['blocks'])}
    err, warn = check_build(b['blocks'])
    rep['rule_errors'], rep['rule_warnings'] = err, warn
    assert not err, err
    sc = s.scene(d)
    groups = {g['name']: g for g in s.rig.groups(d['outliner'])}
    ids = lambda g: {c for x in s.rig.groups([g]) for c in x['children'] if isinstance(c, str)}
    rot_ids = ids(groups['rotor'])
    spin = set().union(*[ids(groups[p]) for p in meta['pinions'] + meta['sprockets']] or [set()])
    rotor = [e for e in sc if e['uuid'] in rot_ids]
    fixed = [e for e in sc if e['uuid'] not in rot_ids and e['uuid'] not in spin and e['name'] != 'lamp_lit']
    zr = np.array([[(e['_points'][:, 2] / 16).min(), (e['_points'][:, 2] / 16).max(), radial(e['_points'] / 16).max(), ':roller' in e['name']] for e in rotor])
    worst = []
    for e in fixed:
        p = R.edge_points(e)
        inside = (zr[None, :, 0] < p[:, 2:3] - 1e-3) & (zr[None, :, 1] > p[:, 2:3] + 1e-3)
        if ':cam_front' in e['name'] or ':cam_back' in e['name']:
            inside &= zr[None, :, 3] == 0              # bolt rollers run between the cam rails by design
        rmax = np.where(inside, zr[None, :, 2], 0).max(axis=1)
        gap = np.where(rmax > 0, radial(p) - rmax, np.inf)
        j = int(np.argmin(gap))
        if np.isfinite(gap[j]):
            worst.append((float(gap[j]), e['name'], round(float(p[j, 2]), 2)))
    worst.sort()
    rep['rotor_to_fixed_min_gap_blocks'] = [round(worst[0][0], 3), worst[0][1], worst[0][2]]
    assert worst[0][0] > .005, worst[:3]
    body = [e for e in sc if not e['name'].startswith(('feeder@', 'trunnion@'))]       # "不要向外凸出"
    pts = np.concatenate([e['_points'] for e in body]) / 16
    rot_pts = np.concatenate([e['_points'] for e in rotor]) / 16
    rep['envelope'] = {'max_abs_x_y_blocks': round(float(max(np.abs(pts[:, 0]).max(), np.abs(pts[:, 1] - AXG).max())), 3),
                       'rear_z': round(float(pts[:, 2].max()), 3), 'loader_rear_face_z': RL - .5,
                       'rotor_sweep_radius': round(float(radial(rot_pts).max()), 3)}
    assert rep['envelope']['max_abs_x_y_blocks'] <= 1.5 + 1e-3 and rep['envelope']['rear_z'] <= RL - .5 + .01, rep['envelope']
    assert rep['envelope']['rotor_sweep_radius'] < 1.5, rep['envelope']
    boxes = {}                                                   # formed barrels: square sections must not touch
    for e in sc:
        if ':cbcms_' in e['name'] and e['name'].endswith(',-1:cbcms_0'):
            q = e['_points'][:, :2] / 16
            boxes[e['name']] = (q.min(0), q.max(0))
    gaps = [float(np.max(np.maximum(lb - ha, la - hb)))          # largest per-axis separation of the two squares
            for i, (la, ha) in enumerate(boxes.values()) for j, (lb, hb) in enumerate(boxes.values()) if i < j]
    rep['barrel_min_gap_blocks'] = round(min(gaps), 3)
    assert min(gaps) > 0, gaps
    rep['gear_mesh'] = {'ring_gear_teeth': GEAR['n'], 'pinion_teeth': PIN['n'], 'centre_distance': round(CD, 3),
                        'tip_root_clearance': [round(CD - GEAR['tip'] - PIN['root'], 3), round(CD - PIN['tip'] - GEAR['root'], 3)]}
    assert min(rep['gear_mesh']['tip_root_clearance']) > 0
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    s0 = {e['name']: e['_points'] for e in s.scene(d, fire, 0)}
    s1 = {e['name']: e['_points'] for e in s.scene(d, fire, fire['length'])}
    moved = [q for q in s0 if not np.allclose(s0[q], s1[q], atol=2e-3)]
    assert not moved, moved[:4]
    fronts, roll, rear = [], 0.0, -9.0
    for t in np.linspace(0, fire['length'], 49):
        st = {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}
        for gname, th, ename in meta['bolts']:
            body_, head = st[ename], st[ename.replace(':body', ':head')]
            rear = max(rear, float(body_[:, 2].max()))
            assert head[:, 2].min() >= -.40 - 1e-3 and body_[:, 2].max() <= GZ - .20 + 1e-3, (ename, t)
            ang = math.atan2(body_[:, 1].mean() - AXG, body_[:, 0].mean())
            if abs(((math.degrees(ang) + 90) + 180) % 360 - 180) < 6:
                fronts.append(float(head[:, 2].min()))
            rl = st[ename.replace(':body', ':roller')]
            roll = max(roll, abs(rl[:, 2].mean() - cam_z(ang)))   # roller stays centred in the groove
    hits, near = 0, 9.0
    for t in np.linspace(0, fire['length'], 37):
        st = {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}
        gear = np.array([v.mean(0) for q, v in st.items() if '@cage:gear_tooth_' in q])
        for q, v in st.items():
            if ':pinion_tooth_' in q:
                dist = np.linalg.norm(gear - v.mean(0), axis=1)
                near = min(near, float(dist.min()))
                hits += int((dist < .06).sum())
    rep['pinion_tooth_inside_ring_tooth'] = hits
    rep['pinion_to_ring_tooth_centroid_min'] = round(near, 3)
    assert hits == 0, hits
    rep['bolt_front_z_at_bottom'] = round(min(fronts), 3)
    rep['bolt_rear_z_max'] = round(rear, 3)
    assert abs(min(fronts) + .36) < .015, fronts[:3]
    rep['roller_off_groove_centre_max_blocks'] = round(roll, 3)
    assert roll < .03, roll
    allp = np.concatenate([e['_points'] for e in sc]) / 16
    rep['size_blocks'] = (allp.max(0) - allp.min(0)).round(2).tolist()
    rep['parts'] = len(sc)
    return rep


# ---------------------------------------------------------------- exports
def export_blocks(b, d):
    """OBJs in each block's own cell frame (cell min corner = origin; parts may overhang).  The formed loader is in the
    3x3x4 multiblock frame (min corner = origin).  Barrels are CBCMS blocks: not exported."""
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    picks = {'power_input': (1, 1, RL - 1), 'spine': (0, 0, -1), 'clamp_spine': (0, 0, -2), 'spine_front': (0, 0, -5),
             'feeder': (-2, 1, 2), 'trunnion': (-2, 0, 1)}
    files = {}
    for name, (cx, cy, z) in picks.items():
        prefix = bid(at[(cx, cy, z)], cx, cy, z) + ':'
        part = R.subset(d, lambda e, p=prefix: e['name'].startswith(p))
        part['animations'] = []
        R.obj(R.translated(part, [-(cx - .5), -(AXG + cy - .5), -(z - .5)]), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj'
    mb = [1.5, -(AXG - 1.5), .5]
    for name, keep in [('receiver_formed_frame', lambda e: e['name'].startswith('receiver@frame') or e['name'] == 'lamp_lit'),
                       ('receiver_formed_cage', lambda e: e['name'].startswith('receiver@cage')),
                       ('receiver_bolt', lambda e: e['name'].startswith('bolt@0,-1:'))]:
        part = R.subset(d, keep)
        part['animations'] = []
        R.obj(R.translated(part, mb), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj (3x3x4 multiblock frame)'
    files['power_input'] += ' (rear-layer corner cell; formed look: pinion + motor, shaft end flush with the rear face)'
    files['clamp_spine'] += f' (clamp disc, 16-gon r {CLAMP})'
    return files


def export_casing_textures(m):
    """The 16 casing face textures (frame strip on the exposed sides T/B/L/R), for an ammo-box style multipart, plus the
    power input's rear faces (casing + shaft port) for the corner edge combinations in use."""
    root = OUT / 'game_json/textures/block/rotary_giant_casing'
    root.mkdir(parents=True, exist_ok=True)
    names = []
    for mask in range(16):
        sides = ''.join(sd for i, sd in enumerate('BLRT') if mask >> i & 1) or '0'
        u, v, _, _ = m.atlas.tile('g_case_' + sides, 16, 16)
        m.atlas.image.crop((u, v, u + 16, v + 16)).save(root / f'case_{sides.lower()}.png')
        names.append(f'case_{sides.lower()}.png')
    for sides in sorted(PORT_TILES):
        u, v, _, _ = m.atlas.tile('g_port_' + sides, 16, 16)
        m.atlas.image.crop((u, v, u + 16, v + 16)).save(root / f'port_{sides.lower()}.png')
        names.append(f'port_{sides.lower()}.png')
    return names


# ---------------------------------------------------------------- previews
def stand(m):
    return [G.placeholder(m, (-1.5, 0, -.5), (1.5, AXG - 1.5, RL - .5), 'stand_placeholder')]


def motor_cells(b):
    return [(cx, cy, z) for t, cx, cy, z in b['blocks'] if t == 'power_input']


def kit_sheet(m, d, b, full):
    tex = m.atlas.image
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    sub = lambda cell: R.subset(d, lambda e, p=bid(at[cell], *cell) + ':': e['name'].startswith(p))
    loader = R.subset(d, lambda e: e['name'].startswith(('receiver@', 'bolt@', 'power_input@')) or e['name'] == 'lamp_lit')
    sample = lambda kind: R.subset(full, lambda e, p=f'sample_{kind}:': e['name'].startswith(p))
    corner = (1, 1, RL - 1)
    front, back = [1, .7, -1.1], [1, .7, 1.1]
    panels = [(None, casing_scene(m, [(0, 0, 0)]), front, '机匣外壳（单块）', '放满 3×3×4 = 36 格成型'),
              (None, casing_scene(m, [corner], [corner]), back, '动力输入（单块，未成型）', '外壳一样，后面有齐平的轴口'),
              (sub(corner), [], front, '动力输入（成型后）', '后层角上：小齿轮 + 电机，轴口在后板上'),
              (loader, [], front, '装弹机（成型后）', '3×3×4：闭锁机、凸轮槽、齿圈、电机都在里面'),
              (sub((0, 0, -1)), [], front, '主轴', '中心一列，一格一节'),
              (sub((0, 0, -2)), [], front, '管箍主轴', '放在哪节由你定；一片箍盘穿过这一节所有炮管'),
              (sample('barrel_thin'), [], front, 'CBCMS 细钢单管炮管', '6 像素见方；主轴周围 8 格都能放'),
              (sample('barrel_wide'), [], front, 'CBCMS 宽钢单管炮管', '8 像素见方'),
              (sample('barrel_large'), [], front, 'CBCMS 超宽钢单管炮管', '10 像素见方'),
              (sub((-2, 1, 2)), [], front, '供弹器', '贴机匣外侧任意一面、任意一层'),
              (sub((-2, 0, 1)), [], front, '耳轴座', '贴机匣外侧，以后接炮座'),
              (R.only(full, ('giant_ammo',)), [], front, '大口径专用弹', '弹壳 0.30 × 0.72；同款弹药箱 2×2 大出弹口供弹')]
    sheet = Image.new('RGB', (6 * 360, 2 * 440))
    empty = {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}
    cell = lambda cx: np.array([[x, y, z] for x in (cx - .5, cx + .5) for y in (AXG - .5, AXG + .5) for z in (-.5, .5)]) * 16
    for i, (part, extra, view, title, sub_) in enumerate(panels):
        kw = {'bounds': cell(20 + 2 * (i - 6))} if 6 <= i <= 8 else {}          # the three barrels at one scale (one block)
        im = R.render(part if part is not None else empty, tex, view, (360, 360), extra=extra, **kw)
        sheet.paste(R.caption(im, title, sub_), ((i % 6) * 360, (i // 6) * 440))
    sheet.save(OUT / 'kit_blocks.png')


def build_steps(m, d, b):
    tex = m.atlas.image
    cells = [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)]
    casing = casing_scene(m, cells, motor_cells(b))
    allp = np.concatenate([e['_points'] for e in s.scene(d)] + [e['_points'] for e in casing])
    pick = lambda types: R.subset(d, lambda e, ty=types: e['name'].split('@')[0] in ty or (e['name'] == 'lamp_lit' and 'receiver' in ty))
    empty = {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}
    loader = ('receiver', 'bolt', 'power_input')
    steps = [('① 放满 3×3×4（后层角上放动力输入）', empty, casing),
             ('② 成型：装弹机（齿圈、电机都在里面）', pick(loader), []),
             ('③ 中心放主轴，周围 8 格放 CBCMS 钢管', pick(loader + ('spine', 'clamp_spine') + tuple(BARRELS)), []),
             ('④ 外侧装供弹器、耳轴座，组装后转起来', d, [])]
    row = Image.new('RGB', (4 * 520, 520))
    for i, (title, part, extra) in enumerate(steps):
        im = R.render(part, tex, [1, .6, .5], (520, 440), extra=extra, bounds=allp)
        row.paste(R.caption(im, title, b['title']), (i * 520, 0))
    row.save(OUT / 'build_steps.png')
    cut = R.subset(d, lambda e: (e['name'].startswith(('receiver@', 'bolt@', 'power_input@')) and not e['name'].startswith('receiver@cage:front')
                                 and ':front_' not in e['name']))
    both = Image.new('RGB', (1600, 680))
    both.paste(R.caption(R.render(empty, tex, [1, .6, -.9], (800, 600), extra=casing),
                         '放满 36 格（未成型）', '像弹药箱一样拼成一个大箱，外框线只在外露的棱上；后层角上的动力输入外观相同'), (0, 0))
    both.paste(R.caption(R.render(cut, tex, [1, .6, -.9], (800, 600)), '成型后：装弹机（去掉前面一圈看内部）',
                         '每列炮管一根长闭锁机，滚轮在青铜双导轨的波形槽里走；最后一层是齿圈和角上的电机'), (800, 0))
    both.save(OUT / 'receiver_multiblock.png')


def previews(models, quick):
    panels = []
    for b, m, d, meta, full in models:
        tex = m.atlas.image
        R.caption(R.render(d, tex, [1, .55, -1.15], (900, 620), extra=stand(m)), f'玩家搭的巨型转管机炮 · {b["title"]}',
                  f'{len(b["blocks"])} 个方块（含装弹机 36 格）· 炮管是 CBCMS {BARRELS[b["kind"]][1]} · 灰色底座只是占位').save(OUT / f'build_{b["name"]}.png')
        panels.append(R.caption(R.render(d, tex, [1, .55, -1.15], (600, 440), extra=stand(m)), b['title'], f'{len(b["blocks"])} 个方块'))
    sheet = Image.new('RGB', (1800, panels[0].height))
    for i, p in enumerate(panels):
        sheet.paste(p, (i * 600, 0))
    sheet.save(OUT / 'builds_compared.png')
    b, m, d, meta, full = models[1]
    tex = m.atlas.image
    R.caption(R.render(d, tex, [-.9, .75, .9], (1200, 820), extra=stand(m)), '后上方：后板齐平，没有东西凸出',
              '四个角是动力输入（轴口齐平在后板上，从后面接 Create 传动轴或 FE），中间是后轴承，上方是警示灯').save(OUT / 'build_B_rear.png')
    inner = R.subset(d, lambda e: e['name'].startswith(('receiver@cage:gear', 'power_input@', 'receiver@frame:rear', 'receiver@frame:lamp'))
                     or e['name'] == 'lamp_lit')
    R.caption(R.render(inner, tex, [.7, .6, -1.0], (1200, 820)), '驱动在装弹机最后一层里（剖开看）',
              '转子后端一圈 32 齿齿圈；四个角的动力输入各带一个 8 齿小齿轮（4:1），电机藏在角上，全在 3×3×4 以内').save(OUT / 'drive_inside.png')
    kit_sheet(m, d, b, full)
    build_steps(models[0][1], models[0][2], models[0][0])
    b, m, d, meta, full = models[0]
    tex = m.atlas.image
    boxes = [(x, y, z) for x in (-9, -8, -7) for y in (0, 1) for z in (1, 2)]
    crates = R.crate_scene(m, boxes, (99, 99, 99)) + G.port_big_scene(m, (-8, 2, 1))
    sc = s.scene(d)
    pts, arc = R.belt_path(np.array([-7.0, 2.03, 2.0]), np.array([-2.30, AXG + 1.30, 2.0]), np.array([-.6, .8, 0.]), R.keepout(sc))
    belt = R.belt_boxes(s.scene(R.only(full, ('belt_link',))), R.belt_frames(pts, arc, 0.0, FEED_PITCH))
    R.caption(R.render(d, tex, [-1, .6, -.8], (1200, 820), extra=crates + belt + stand(m)), '供弹：同款弹药箱 2×2 大出弹口 → 供弹器',
              '弹链从箱顶出来接到装弹机侧面的供弹器（导辊 → 拨弹轮）').save(OUT / 'feed.png')
    if quick:
        return
    b, m, d, meta, full = models[1]
    tex = m.atlas.image
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    bounds = np.concatenate([e['_points'] for e in s.scene(d)])
    frames = []
    for t in np.arange(0, 1.0, .04):
        im = R.render_fx(d, tex, [.9, .6, -.9], (900, 600), fire, t, bounds=bounds, heat=0, extra=stand(m))
        frames.append(R.caption(im, f'组装后整体转动 · {b["title"]}', '主轴、CBCMS 炮管、闭锁机、齿圈一起转；闭锁机在装弹机里往复；角上小齿轮带动齿圈'))
    frames[0].save(OUT / 'animation.gif', save_all=True, append_images=frames[1:], duration=60, loop=0, optimize=True)


def main():
    keep = {'README_CN.md', 'rejected_v1_scaled_up.png', 'v2_prefab_reference.png', 'v3_kit_receiver_3x3x1.png', 'v4_drive_1x1.png',
            'v5_drive_3x3x2_own_barrels.png'}
    if not CBCMS_JAR.exists():
        sys.exit(f'CBCMS_JAR not found: {CBCMS_JAR} (set CBCMS_JAR to a cbcmoreshells jar with the single-cannon barrels)')
    if OUT.exists():
        for p in OUT.iterdir():
            if p.name not in keep:
                shutil.rmtree(p) if p.is_dir() else p.unlink()
    OUT.mkdir(parents=True, exist_ok=True)
    quick = '--quick' in sys.argv
    models, reports = [], []
    for b in BUILDS:
        m, meta = add_build(b, samples=b['name'] == 'B')
        G.belt_link(m)
        G.ammo_item(m)
        full = copy.deepcopy(m.data(f'giant_kit_{b["name"]}'))
        d = R.only(full, ('gun',))
        motion(d, meta)
        R.check_uv(d)
        reports.append(validate(b, d, meta))
        models.append((b, m, d, meta, full))
        if b['name'] == 'B':
            casing_scene(m, [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)], motor_cells(b))   # tiles into the atlas
            case_tex = export_casing_textures(m)
            n_port = G.export_port_big_json(m)
            files = export_blocks(b, d)
            for root, name in [('giant_ammo', 'giant_ammo_item'), ('belt_link', 'giant_belt_link')]:
                R.obj(R.only(full, (root,)), name, 'giant_rotary_cannon_kit')
            buf = io.BytesIO()
            public_image(m.atlas.image, m.atlas).save(buf, 'PNG')
            saved = copy.deepcopy(d)
            saved['textures'][0]['source'] = 'data:image/png;base64,' + base64.b64encode(buf.getvalue()).decode()
            R.save(m, saved, 'giant_kit_build_B')
    b, m, d, meta, full = models[1]
    public_image(m.atlas.image, m.atlas).save(OUT / 'giant_rotary_cannon_kit.png')
    hh = G.heat_textures(m.atlas)
    public_image(hh['heat_warm'], m.atlas).save(OUT / 'giant_rotary_cannon_kit_heat_warm.png')
    public_image(hh['heat_hot'], m.atlas).save(OUT / 'giant_rotary_cannon_kit_heat_hot.png')
    R.mask(m.atlas, ('lamp_lit',)).save(OUT / 'giant_rotary_cannon_kit_emissive.png')
    (OUT / 'cbcms_reference.json').write_text(json.dumps({
        'cbcms_jar': CBCMS_JAR.name, 'note': 'barrel models and preview textures read from this jar; the textures are blanked in every '
        'exported atlas / bbmodel (in game the CBCMS barrel blocks render themselves)',
        'files_sha256': {k: v for k, v in sorted(R.SOURCES.items()) if 'cbcmoreshells' in k}}, ensure_ascii=False, indent=2), encoding='utf-8')
    bad = build('X', '错误示例', [(1, 0), (0, -1)], 2, 'barrel_wide', motors=())
    bad['blocks'] = ([x for x in bad['blocks'] if x[:4] not in (('receiver_casing', 0, 1, 3), ('receiver_casing', 0, 1, 1))]
                     + [('power_input', 0, 1, 1), ('barrel_wide', 2, 0, -1), ('barrel_thin', 0, -1, -2)])
    errs, warns = check_build(bad['blocks'])
    (OUT / 'kit_rules.json').write_text(json.dumps({
        'status': 'ART + PLACEMENT RULES ONLY (ROT-2a round 6). Nothing is registered in the game yet.',
        'grid': 'gun-local, forward -Z, one cell = one block; rotor axis through cell column (0,0); z 0..3 = loader, z -1..-n = barrels; '
                'nothing but feeders / trunnions leaves the 3x3 cross-section or the loader\'s rear face',
        'blocks': {'receiver_casing': '36 cells of the 3x3x4 loader (z 0..3), any of the 4 rear-layer corners may be a power input instead; '
                                      'unformed they join like the ammo box (frame strip only on the group\'s exposed edges, textures in '
                                      'game_json/textures/block/rotary_giant_casing); formed they show the loader',
                   'loader (formed)': f'open frame (posts, front / middle rings), wavy cam groove (two bronze rails, r {CAM[0]}..{CAM[1]}), case trough, '
                                      'flush rear plate (bearing cap, shaft ports, warning lamp); rotating cage (front disc, 8 tie rods, spine, '
                                      f'{GEAR["n"]}-tooth ring gear at z {GZ - GEAR["half"]:.2f}..{GZ + GEAR["half"]:.2f}) and one bolt per barrel column, '
                                      f'bolt 1.4 long, stroke {2 * A:.1f}, forward (in battery) at the bottom firing position',
                   'power_input': f'a rear-layer corner cell of the loader (replaces that casing; 1..4): {PIN["n"]}-tooth pinion on the cell centre '
                                  f'({GEAR["n"] // PIN["n"]}:1 on the ring gear), motor / gearbox housing behind it, shaft end flush in the rear face '
                                  '(Create shaft or FE from behind); unformed it looks like a casing with a shaft port on its rear face',
                   'spine / clamp_spine': f'centre column in front of the loader, one per layer; a clamp spine adds a clamp disc (r {CLAMP}) '
                                          'that every barrel of that layer passes through',
                   'barrels': {k: f'cbcmoreshells:{v[0]} ({v[1]}, {v[2]} px square), placed facing north' for k, v in BARRELS.items()},
                   'barrel slots': 'the 8 cells around the spine (2..8 columns). Formed, every barrel is drawn on a circle r 1.0 at its slot '
                                   'angle, axis-aligned as placed: edge barrels stay on their cell centre, corner barrels move 0.29 inward '
                                   'along x and y (left on the corner cell centre they would sweep out of the 3x3). 8 large barrels sweep r 1.44',
                   'feeder': 'any cell touching the loader from outside (12 positions x 4 layers); takes the ammo box belt; 1+',
                   'trunnion': 'cells touching the loader from outside; mount interface (mount not designed yet)'},
        'slots_deg': {f'{q[0]},{q[1]}': v for q, v in SLOTS.items()},
        'auto_by_neighbours': {'spine_nut': 'spine with no spine in front',
                               'bolts': 'one per barrel column, drawn by the formed loader', 'shaft ports': 'rear plate hole per power input'},
        'rules': ['the 3x3x4 loader must be completely filled (casings, power inputs in rear-layer corners)', '>= 1 power input, only in '
                  'rear-layer corners', 'barrels only in the 8 slots around the spine; each column starts right in front of the loader, '
                  'is continuous, one width, not longer than the spine', '>= 2 barrel columns', '>= 1 feeder touching the loader from outside',
                  'warnings: unbalanced barrel layout; mixed widths; 4 layers in a row without a clamp spine'],
        'exported': files, 'casing_textures': case_tex,
        'example_invalid_build_messages': {'errors': errs, 'warnings': warns}, 'big_outlet': f'{n_port} quarter models in game_json/',
        'builds': [{'name': q['name'], 'title': q['title'], 'barrel': BARRELS[q['kind']][0], 'blocks': len(q['blocks'])} for q in BUILDS]},
        ensure_ascii=False, indent=2), encoding='utf-8')
    (OUT / 'validation.json').write_text(json.dumps(reports, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(reports, ensure_ascii=False))
    print('invalid example ->', errs, warns)
    previews(models, quick)
    print('ASSETS', OUT)


if __name__ == '__main__':
    main()
