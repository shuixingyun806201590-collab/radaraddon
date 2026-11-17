"""Giant rotary cannon as a player-built block kit (ROT-2a, art + placement rules only).

User 11-17 rounds: scaled-up ROT-1 rejected ("巨型的得换个设计思路"); prefab exposed-machinery gun kept as the look but
"期望玩家自己能一个一个方块放置搭建，自定义程度能更好一点"; chosen: barrel count, length and part positions are the
player's, rotor cross-section 3x3, only the giant gun.  Round 4 (this file): "黄色圆环的贴图有点点脏，还有枪管的也是；
装弹机做小了，枪管前面的 3x3x1 应该做成 3x3x4 的（也可以是多方块结构）" -> the receiver ("装弹机") is now a 3x3x4
multiblock of 36 casing blocks with long bolts and a long cam; bronze rails and barrels are painted flat.

Grid (gun-local, forward = -Z, one cell = one block, rotor axis through cell column (0,0)):
  z = 4        drive bearing at the centre; power inputs on any of its four sides or straight behind it (z = 5)
  z = 0..3     receiver: 36 receiver-casing blocks (3x3x4).  Unformed they join like the ammo box (frame lines only on
               exposed edges); formed they show the loader: open frame, long wavy cam groove, one long bolt per barrel
               column, spent-case trough, rotating cage.
  z = -1..-n   spine (or clamp spine) at the centre, barrels (or jacketed barrels) in the 8 ring slots
  outside the receiver: feeders and trunnion bosses on any face, any of its 4 layers
Barrels sit on a circle (r 0.80) at their slot angle, so 2..8 barrels in any slots make a round rotor.  Muzzle rings,
joint sleeves and the spine nut are chosen by neighbours.

Run:  python -X utf8 art/cbc_rotary_cannon_20261117/build_giant_kit.py [--quick]
Output: docs/ai/assets/cbc_rotary_cannon_20261117/giant/
"""
from pathlib import Path
import sys, json, copy, math, shutil
import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_giant as G                  # noqa: E402  (palette, painters, mesh helpers, ammo, big outlet, compositing)

R, s = G.R, G.s
OUT = R.ROOT / 'docs/ai/assets/cbc_rotary_cannon_20261117/giant'
R.OUT = G.OUT = OUT
G.AXG = AXG = 2.5                        # cells cy = -2..2 sit at y 0..5
P, ngon, zprism, rect_at, teeth, box = G.P, G.ngon, G.zprism, G.rect_at, G.teeth, G.box

# ---------------------------------------------------------------- materials (round 4: bronze rails and barrels painted clean)
G.GPAL.update({'g_fins': ('#3c4248', '#59626a', '#262a2e'), 'g_bronze_flat': ('#94703f', '#b38c55', '#6b4f28'),
               'g_case': ('#4a4741', '#77716a', '#2b2926')})
R.PAL.update(G.GPAL)
R.NOVAR = tuple(R.NOVAR) + ('g_fins', 'g_bronze_flat')
_gp = G.gpaint


def kpaint(style, w, h, p):
    name, _, var = style.partition(':')
    if name.startswith('g_case_'):
        return paint_case(name[7:], w, h)
    if name.startswith('g_dcase_'):
        return paint_case(name[8:], w, h, strip_pal='g_bronze_flat')
    if name not in ('g_fins', 'g_barrel', 'g_sleeve', 'g_bronze', 'g_bronze_flat'):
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
    if name == 'g_barrel':                 # plain blued steel: one soft sheen line on wide faces only
        if C >= 5:
            line(C // 3, R.mix(base, hi, .25))
        return im
    if name in ('g_sleeve', 'g_bronze') and C >= 5:   # one lit lip, one contact line, nothing else
        line(0, R.mix(base, hi, .45))
        line(C - 1, R.mix(base, lo, .55))
    return im                              # g_bronze_flat: flat (segmented rails must not show per-segment edges)


def paint_case(sides, w, h, strip_pal='g_case'):
    """Receiver casing face, 16x16: flat iron plate; a raised frame strip + rivets only on the sides where the casing
    group ends (like the ammo box: interior seams stay invisible)."""
    c, hi, lo = (R.px(x) for x in G.GPAL['g_case'])
    contact = R.mix(lo, (0, 0, 0, 255), .35)
    im = Image.new('RGBA', (w, h), c)
    if strip_pal != 'g_case':                # drive casing: same plate, bronze frame strip (tells the two casings apart)
        c, hi, lo = (R.px(x) for x in G.GPAL[strip_pal])
        contact = R.mix(lo, (0, 0, 0, 255), .3)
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


s.paint = kpaint

# ---------------------------------------------------------------- dimensions
SLOTS = {(1, 0): 0, (1, 1): 45, (0, 1): 90, (-1, 1): 135, (-1, 0): 180, (-1, -1): 225, (0, -1): 270, (1, -1): 315}
RB, BA, JA, SA = .80, .19, .25, .235      # barrel circle, barrel / jacket / sleeve octagon apothems
SPINE, DISC = .20, 1.08
CAM = (1.15, 1.30)
RL = 4                                    # receiver length (blocks): z cells 0..3
A = .80                                   # bolt stroke amplitude: front face z = BOLT_C + A sin(angle)
BOLT_C = .44                              # -> -0.36 at the bottom (in battery, against the front disc), 1.24 at the top
BOLT_LEN, ROLLER_AT = 1.40, .85
DL = 2                                    # drive section length (blocks): z cells RL..RL+1, behind the loader
GEAR = dict(n=32, pitch=1.32, root=1.22, tip=1.40, half=.08)   # two ring gears on the rotor, one in each drive layer
PIN = dict(n=8, pitch=.33, root=.23, tip=.41)                   # power-input pinion (4:1)
CD = GEAR['pitch'] + PIN['pitch']                               # pinion centre distance from the axis (1.65)
SIDES = {'+x': ((2, 0), (3, 0), 0), '+y': ((0, 2), (0, 3), 90), '-x': ((-2, 0), (-3, 0), 180), '-y': ((0, -2), (0, -3), 270)}
FEED_PITCH = G.FEED_PITCH
RING = set(SLOTS)
OUTSIDE = {(x, y) for x in (-2, 2) for y in (-1, 0, 1)} | {(x, y) for y in (-2, 2) for x in (-1, 0, 1)}


def cam_z(theta):
    """Groove centre at angle theta = roller centre of a bolt standing there."""
    return BOLT_C + ROLLER_AT + A * math.sin(theta)


def rot2(x, y, deg):
    a = math.radians(deg)
    return x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)


def rbox(m, name, x0, y0, z0, x1, y1, z1, g, style, deg, faces=None):
    xs, ys = zip(*[rot2(x, y, deg) for x in (x0, x1) for y in (y0, y1)])
    return box(m, name, min(xs), min(ys), z0, max(xs), max(ys), z1, g, style, faces)


# ---------------------------------------------------------------- builds (what a player placed: (type, cx, cy, z))
def build(name, title, slots, length, clamps=(), jackets=(), inputs=(('+x', 0),), feeders=((-2, 1, 2),), trunnions=((-2, 0, 1), (2, 0, 1))):
    """inputs: (side, drive layer 0/1); each power input is a 1x1x2 module sticking out of that side (gearbox + motor)."""
    blocks = [('drive_casing', x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL, RL + DL)]
    blocks += [('receiver_casing', x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)]
    for side, layer in inputs:
        inner, outer, _ = SIDES[side]
        blocks += [('power_input', *inner, RL + layer), ('power_input_motor', *outer, RL + layer)]
    for i in range(1, length + 1):
        blocks.append(('clamp_spine' if i in clamps else 'spine', 0, 0, -i))
        for sl in slots:
            blocks.append(('jacket_barrel' if i in jackets else 'barrel', *sl, -i))
    blocks += [('feeder', *c) for c in feeders] + [('trunnion', *c) for c in trunnions]
    return dict(name=name, title=title, blocks=blocks)


BUILDS = [build('A', '4 管 · 2 节', [(1, 0), (0, 1), (-1, 0), (0, -1)], 2, clamps={2}, inputs=(('+x', 0),)),
          build('B', '8 管 · 5 节 · 重型', list(SLOTS), 5, clamps={2, 4, 5}, jackets={1, 2},
                inputs=(('+x', 0), ('+x', 1), ('-x', 0), ('-x', 1), ('+y', 0), ('+y', 1)), feeders=((-2, 1, 2), (2, 1, 2))),
          build('C', '2 管 · 6 节 · 长管', [(0, 1), (0, -1)], 6, clamps={2, 4, 6}, inputs=(('+y', 1), ('-x', 0)), feeders=((2, -1, 0),))]


# ---------------------------------------------------------------- placement rules (what the game would check)
def check_build(blocks):
    at = {(cx, cy, z): t for t, cx, cy, z in blocks}
    err, warn = [], []
    dmiss = [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL, RL + DL) if at.get((x, y, z)) != 'drive_casing']
    if dmiss:
        err.append(f'驱动外壳没放满 3×3×2（还缺 {len(dmiss)} 块），驱动段不成型')
    missing = [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL) if at.get((x, y, z)) != 'receiver_casing']
    if missing:
        err.append(f'机匣外壳没放满 3×3×4（还缺 {len(missing)} 块），装弹机不成型')
    inputs = [(cx, cy, z) for (cx, cy, z), t in at.items() if t == 'power_input']
    if not inputs:
        err.append('至少一个动力输入（挂在驱动段侧面）')
    for cx, cy, z in inputs:
        side = next((sd for sd, (inner, outer, _) in SIDES.items() if inner == (cx, cy)), None)
        if side is None or not RL <= z < RL + DL:
            err.append(f'动力输入 ({cx},{cy},{z}) 要挂在驱动段某一面的正中（上下左右 × 前后两层）')
        elif at.get((*SIDES[side][1], z)) != 'power_input_motor':
            err.append(f'动力输入 ({cx},{cy},{z}) 外侧那一格被占了（它是 1×1×2）')
    n = 0
    while at.get((0, 0, -n - 1)) in ('spine', 'clamp_spine'):
        n += 1
    cols = 0
    for (cx, cy, z), t in at.items():
        if t in ('feeder', 'trunnion') and not ((cx, cy) in OUTSIDE and 0 <= z < RL):
            err.append(f'{"供弹器" if t == "feeder" else "耳轴座"} ({cx},{cy},{z}) 要贴在机匣外侧')
        if t in ('barrel', 'jacket_barrel'):
            if (cx, cy) not in RING or z > -1:
                err.append(f'炮管 ({cx},{cy},{z}) 只能放在机匣前方、主轴周围 8 个槽位')
                continue
            if -z > n:
                err.append(f'炮管 ({cx},{cy}) 第 {-z} 节超出主轴（主轴只有 {n} 节）')
            if z < -1 and at.get((cx, cy, z + 1)) not in ('barrel', 'jacket_barrel'):
                err.append(f'炮管 ({cx},{cy}) 第 {-z} 节和后面不连续')
            cols += z == -1
    if cols < 2:
        err.append('至少 2 列炮管')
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
def casing_scene(m, cells, tag='receiver_casing', tile='g_case_'):
    cells = set(cells)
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
                                   if (cx + nb[e][0], cy + nb[e][1], z + nb[e][2]) not in cells))
            u, v, _, _ = m.atlas.tile(tile + (sides or '0'), 16, 16)
            faces[f] = [u, v, u + 16, v + 16]
        res.append(dict(name=f'{tag}@{cx},{cy},{z}', _points=pts, faces=faces, group='visual', face_indices={f: s.core.FACES[f] for f in faces}))
    return res


# ---------------------------------------------------------------- block geometry
def bid(t, cx, cy, z):
    return f'{t}@{cx},{cy},{z}'


def add_build(b):
    m = s.Model()
    m.atlas = R.Atlas()
    gun = m.group('gun', origin=(0, AXG, 0))
    fixed = m.group('fixed', gun, origin=(0, AXG, 0))
    rotor = m.group('rotor', gun, origin=(0, AXG, 0))
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    meta = dict(bolts=[], pinions=[], sprockets=[], barrels=0)
    for t, cx, cy, z in b['blocks']:
        k = bid(t, cx, cy, z)
        if t == 'power_input':
            power_input(m, k, cx, cy, z, fixed, meta)
        elif t in ('spine', 'clamp_spine'):
            front = at.get((0, 0, z - 1)) not in ('spine', 'clamp_spine')
            zprism(m, f'{k}:spine', ngon(12, SPINE), z - (.38 if front else .5), z + .5, rotor, 'g_steel')
            if front:
                zprism(m, f'{k}:nut', ngon(6, .28), z - .5, z - .38, rotor, 'g_iron')
            if t == 'clamp_spine':
                zprism(m, f'{k}:clamp', ngon(16, DISC, 0, 0, math.pi / 16), z - .36, z - .20, rotor, 'g_steel', 'g_disc')
        elif t in ('barrel', 'jacket_barrel'):
            th = math.radians(SLOTS[(cx, cy)])
            c = (RB * math.cos(th), RB * math.sin(th))
            oct_ = lambda ap: ngon(8, ap / math.cos(math.pi / 8), *c, th + math.pi / 8)
            front = at.get((cx, cy, z - 1)) not in ('barrel', 'jacket_barrel')
            zprism(m, f'{k}:_barrel_body', oct_(BA), z - (.38 if front else .5), z + .26, rotor, 'g_barrel')
            zprism(m, f'{k}:sleeve', oct_(SA), z + .26, z + .5, rotor, 'g_sleeve')
            if front:
                zprism(m, f'{k}:muzzle_ring', oct_(.25), z - .5, z - .38, rotor, 'g_steel', 'g_bore')
            if t == 'jacket_barrel':
                zprism(m, f'{k}:_barrel_jacket', oct_(JA), z - .14, z + .22, rotor, 'g_fins')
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
    if not check_build(b['blocks'])[0]:            # formed receiver (all 36 casings present)
        cols = sorted({(cx, cy) for t, cx, cy, z in b['blocks'] if t in ('barrel', 'jacket_barrel') and z == -1})
        meta['barrels'] = len(cols)
        receiver(m, fixed, rotor, cols, meta)
        drive(m, fixed, rotor)
    return m, meta


def radial_prism(m, name, deg, n, r, d0, d1, zc_, g, style, cap=None):
    """n-gon prism along the radial direction deg (0/90/180/270) from distance d0 to d1 off the axis, centred on z = zc_."""
    ring = [(r * math.cos(math.pi / n + 2 * math.pi * q / n), r * math.sin(math.pi / n + 2 * math.pi * q / n)) for q in range(n)]
    sgn = 1 if deg in (0, 90) else -1
    if deg in (0, 180):
        return R.prism(m, name, [(AXG + a, zc_ + b) for a, b in ring], sorted([sgn * d0, sgn * d1]), 0, g, style, cap or style)
    return R.prism(m, name, [(a, zc_ + b) for a, b in ring], sorted([AXG + sgn * d0, AXG + sgn * d1]), 1, g, style, cap or style)


def power_input(m, k, cx, cy, z, fixed, meta):
    """1x1x2 module on one side of a drive layer: gearbox (two cheeks with the pinion between them, open towards the ring
    gear) in the inner cell, finned motor with a shaft end (Create shaft / FE terminal box) in the outer cell."""
    deg = next(d for inner, outer, d in SIDES.values() if inner == (cx, cy))
    for nm, (z0, z1) in (('cheek_front', (z - .46, z - .12)), ('cheek_rear', (z + .12, z + .46))):
        rbox(m, f'{k}:{nm}', 1.50, -.48, z0, 2.45, .48, z1, fixed, 'g_iron', deg)
    for nm, (y0, y1) in (('bridge_top', (.42, .48)), ('bridge_bottom', (-.48, -.42))):
        rbox(m, f'{k}:{nm}', 1.50, y0, z - .12, 2.45, y1, z + .12, fixed, 'g_iron', deg)
    rbox(m, f'{k}:back_wall', 2.38, -.42, z - .12, 2.45, .42, z + .12, fixed, 'g_iron', deg)
    pc = rot2(CD, 0, deg)
    pg = m.group(f'pinion_{cx}_{cy}_{z}', fixed, origin=(pc[0], AXG + pc[1], z))
    zprism(m, f'{k}:pinion_shaft', ngon(8, .07, *pc), z - .46, z + .46, pg, 'g_steel')
    zprism(m, f'{k}:pinion', ngon(16, PIN['root'], *pc), z - GEAR['half'], z + GEAR['half'], pg, 'g_steel', 'g_disc')
    teeth(m, f'{k}:pinion_tooth', PIN['n'], PIN['root'] - .01, PIN['tip'], *pc, z - GEAR['half'] + .01, z + GEAR['half'] - .01, pg, deg + 180)
    radial_prism(m, f'{k}:coupling', deg, 8, .18, 2.45, 2.52, z, fixed, 'g_bronze')
    radial_prism(m, f'{k}:motor', deg, 8, .44, 2.52, 3.30, z, fixed, 'g_fins', 'g_iron')
    radial_prism(m, f'{k}:motor_bell', deg, 8, .32, 3.30, 3.40, z, fixed, 'g_bronze')
    rbox(m, f'{k}:shaft_end', 3.40, -.125, z - .125, 3.50, .125, z + .125, fixed, 'g_steel', deg)
    tb = rot2(2.86, .44, deg)
    rbox(m, f'{k}:terminal_box', 2.70, .40, z - .16, 3.02, .56, z + .16, fixed, 'g_iron', deg)
    meta['pinions'].append(f'pinion_{cx}_{cy}_{z}')


def drive(m, fixed, rotor):
    """Formed 3x3x2 drive section behind the loader: open frame, rear bearing on an X brace, warning beacon; on the rotor two
    32-tooth ring gears (one per layer, nearly the whole 3x3) on a gear carrier drum."""
    k, z0, z1 = 'drive', RL - .5, RL + DL - .5
    for sx in (-1, 1):
        for sy in (-1, 1):
            xa, xb = sorted([sx * 1.30, sx * 1.5])
            ya, yb = sorted([sy * 1.30, sy * 1.5])
            box(m, f'{k}@frame:post_{sx}_{sy}', xa, ya, z0, xb, yb, z1, fixed, 'g_iron')
            zprism(m, f'{k}@frame:brace_{sx}_{sy}', rect_at(math.atan2(sy, sx), (.40 + 1.84) / 2, (1.84 - .40) / 2, .08), z1 - .10, z1, fixed, 'g_iron')
    for ring, (za, zb) in (('front', (z0, z0 + .10)), ('mid', (RL + .45, RL + .55))):
        for nm, (x0, y0, x1, y1) in [('t', (-1.3, 1.3, 1.3, 1.5)), ('b', (-1.3, -1.5, 1.3, -1.3)), ('l', (-1.5, -1.3, -1.3, 1.3)), ('r', (1.3, -1.3, 1.5, 1.3))]:
            box(m, f'{k}@frame:{ring}_{nm}', x0, y0, za, x1, y1, zb, fixed, 'g_iron')
    for nm, (x0, y0, x1, y1) in [('t', (-1.3, 1.3, 1.3, 1.5)), ('b', (-1.3, -1.5, 1.3, -1.3)), ('l', (-1.5, -1.3, -1.3, 1.3)), ('r', (1.3, -1.3, 1.5, 1.3))]:
        box(m, f'{k}@frame:rear_{nm}', x0, y0, z1 - .10, x1, y1, z1, fixed, 'g_iron')
    zprism(m, f'{k}@frame:rear_bearing', ngon(12, .42), z1 - .22, z1, fixed, 'g_iron')
    zprism(m, f'{k}@frame:rear_cap', ngon(12, .28), z1, z1 + .06, fixed, 'g_bronze')
    box(m, f'{k}@frame:beacon_base', -.14, 1.50, RL + .40, .14, 1.54, RL + .60, fixed, 'g_iron')
    box(m, f'{k}@frame:beacon_lens', -.09, 1.54, RL + .43, .09, 1.68, RL + .57, fixed, 'lamp')
    lit = m.group('lamp_glow', fixed, origin=(0, AXG + 1.61, RL + .5))
    box(m, 'lamp_lit', -.095, 1.535, RL + .425, .095, 1.685, RL + .575, lit, 'lamp_lit')
    zprism(m, f'{k}@rotor:spine', ngon(12, SPINE), z0, z1 - .22, rotor, 'g_steel')
    zprism(m, f'{k}@rotor:carrier', ngon(16, .62), RL + GEAR['half'], RL + 1 - GEAR['half'], rotor, 'g_steel', 'g_disc')
    for layer in range(DL):
        zl = RL + layer
        zprism(m, f'{k}@rotor:gear_{layer}', ngon(32, GEAR['root'], 0, 0, math.pi / 32), zl - GEAR['half'], zl + GEAR['half'], rotor, 'g_steel', 'g_disc')
        teeth(m, f'{k}@rotor:gear_{layer}_tooth', GEAR['n'], GEAR['root'] - .01, GEAR['tip'], 0, 0, zl - GEAR['half'] + .01, zl + GEAR['half'] - .01, rotor, -180 / GEAR['n'])


def receiver(m, fixed, rotor, cols, meta):
    """Formed 3x3x4 loader: fixed open frame + wavy cam groove + case trough; rotating cage with one long bolt per column."""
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
    for ring, (za, zb) in (('front', (z0, z0 + .10)), ('mid', (zm - .05, zm + .05))):
        for nm, (x0, y0, x1, y1) in [('t', (-1.3, 1.3, 1.3, 1.5)), ('b', (-1.3, -1.5, 1.3, -1.3)), ('l', (-1.5, -1.3, -1.3, 1.3)), ('r', (1.3, -1.3, 1.5, 1.3))]:
            box(m, f'{k}@frame:{ring}_{nm}', x0, y0, za, x1, y1, zb, fixed, 'g_iron')
    for nm, (x0, y0, x1, y1) in [('t', (-1.5, .26, 1.5, 1.5)), ('b', (-1.5, -1.5, 1.5, -.26)), ('l', (-1.5, -.26, -.26, .26)), ('r', (.26, -.26, 1.5, .26))]:
        box(m, f'{k}@frame:rear_{nm}', x0, y0, z1 - .08, x1, y1, z1, fixed, 'g_iron')
    box(m, f'{k}@frame:case_trough', -.40, -1.45, z0 + .10, .40, -1.32, zm - .05, fixed, 'g_iron', faces={'down': 'hole'})
    nseg = 48                                      # cam: two thin bronze rails following the groove (bolt rollers run between);
    hexa = [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]]   # each segment's ends follow the
    for j in range(nseg):                                                                        # wave, so the rail is one smooth band
        a0, a1 = 2 * math.pi * j / nseg, 2 * math.pi * (j + 1) / nseg
        for side, (d0, d1) in (('front', (-.09, -.05)), ('back', (.05, .09))):
            v = [(r * math.cos(a), AXG + r * math.sin(a), cam_z(a) + dz) for dz in (d0, d1) for r, a in [(CAM[0], a0), (CAM[1], a0), (CAM[1], a1), (CAM[0], a1)]]
            R.vmesh(m, f'{k}@frame:cam_{side}_{j}', v, hexa, fixed, 'g_bronze_flat')
    zprism(m, f'{k}@cage:front_disc', ngon(16, DISC, 0, 0, math.pi / 16), z0, z0 + .10, rotor, 'g_steel', 'g_disc')
    zprism(m, f'{k}@cage:rear_disc', ngon(16, DISC, 0, 0, math.pi / 16), z1 - .24, z1 - .14, rotor, 'g_steel', 'g_disc')
    zprism(m, f'{k}@cage:spine', ngon(12, SPINE), z0 + .10, z1, rotor, 'g_steel')
    for j in range(8):
        a = math.radians(22.5 + 45 * j)
        zprism(m, f'{k}@cage:tie_rod_{j}', ngon(8, .05, RB * math.cos(a), RB * math.sin(a)), z0 + .10, z1 - .24, rotor, 'g_steel')
    for cx, cy in cols:
        th = math.radians(SLOTS[(cx, cy)])
        bg = m.group(f'bolt_{cx}_{cy}', rotor, origin=(0, AXG, 0))
        zf = BOLT_C
        zprism(m, f'bolt@{cx},{cy}:body', rect_at(th, RB, .13, .13), zf + .10, zf + BOLT_LEN, bg, 'g_bolt')
        zprism(m, f'bolt@{cx},{cy}:head', rect_at(th, RB, .15, .15), zf, zf + .10, bg, 'g_steel')
        zprism(m, f'bolt@{cx},{cy}:roller', rect_at(th, (RB + .13 + 1.19) / 2, (1.19 - RB - .13) / 2, .05), zf + ROLLER_AT - .05, zf + ROLLER_AT + .05, bg, 'g_bronze')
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
    rep['gear_mesh'] = {'ring_gear_teeth': GEAR['n'], 'pinion_teeth': PIN['n'], 'centre_distance': CD,
                        'tip_root_clearance': [round(CD - GEAR['tip'] - PIN['root'], 3), round(CD - PIN['tip'] - GEAR['root'], 3)]}
    assert min(rep['gear_mesh']['tip_root_clearance']) > 0
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    s0 = {e['name']: e['_points'] for e in s.scene(d, fire, 0)}
    s1 = {e['name']: e['_points'] for e in s.scene(d, fire, fire['length'])}
    moved = [q for q in s0 if not np.allclose(s0[q], s1[q], atol=2e-3)]
    assert not moved, moved[:4]
    fronts, roll = [], 0.0
    for t in np.linspace(0, fire['length'], 49):
        st = {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}
        for gname, th, ename in meta['bolts']:
            body, head = st[ename], st[ename.replace(':body', ':head')]
            assert head[:, 2].min() >= -.40 - 1e-3 and body[:, 2].max() <= RL - .5 - .24 + 1e-3, (ename, t)
            ang = math.atan2(body[:, 1].mean() - AXG, body[:, 0].mean())
            if abs(((math.degrees(ang) + 90) + 180) % 360 - 180) < 6:
                fronts.append(float(head[:, 2].min()))
            rl = st[ename.replace(':body', ':roller')]
            roll = max(roll, abs(rl[:, 2].mean() - cam_z(ang)))   # roller stays centred in the groove
    hits = 0
    for t in np.linspace(0, fire['length'], 37):
        st = {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}
        gear = np.array([v.mean(0) for q, v in st.items() if '@rotor:gear_' in q and '_tooth_' in q])
        for q, v in st.items():
            if ':pinion_tooth_' in q:
                hits += int((np.linalg.norm(gear - v.mean(0), axis=1) < .10).sum())
    rep['pinion_tooth_inside_ring_tooth'] = hits
    assert hits == 0, hits
    rep['bolt_front_z_at_bottom'] = round(min(fronts), 3)
    assert abs(min(fronts) + .36) < .015, fronts[:3]
    rep['roller_off_groove_centre_max_blocks'] = round(roll, 3)
    assert roll < .03, roll
    pts = np.concatenate([e['_points'] for e in sc]) / 16
    rep['size_blocks'] = (pts.max(0) - pts.min(0)).round(2).tolist()
    rep['parts'] = len(sc)
    return rep


# ---------------------------------------------------------------- exports
def export_blocks(b, d):
    """OBJs in each block's own cell frame (cell min corner = origin; parts may overhang).  The formed loader is in the
    3x3x4 multiblock frame (min corner = origin).  Slot meshes at the bottom slot (0,-1); other slots = turned about the axis."""
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    picks = {'power_input': (2, 0, RL), 'spine': (0, 0, -1),
             'clamp_spine': (0, 0, -2), 'spine_front': (0, 0, -5), 'barrel': (0, -1, -3), 'jacket_barrel': (0, -1, -1),
             'barrel_front': (0, -1, -5), 'feeder': (-2, 1, 2), 'trunnion': (-2, 0, 1)}
    files = {}
    for name, (cx, cy, z) in picks.items():
        prefix = bid(at[(cx, cy, z)], cx, cy, z) + ':'
        part = R.subset(d, lambda e, p=prefix: e['name'].startswith(p))
        part['animations'] = []
        R.obj(R.translated(part, [-(cx - .5), -(AXG + cy - .5), -(z - .5)]), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj'
    mb = [1.5, -(AXG - 1.5), .5]
    for name, keep in [('receiver_formed_frame', lambda e: e['name'].startswith('receiver@frame')),
                       ('receiver_formed_cage', lambda e: e['name'].startswith('receiver@cage')),
                       ('receiver_bolt', lambda e: e['name'].startswith('bolt@0,-1:'))]:
        part = R.subset(d, keep)
        part['animations'] = []
        R.obj(R.translated(part, mb), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj (3x3x4 multiblock frame)'
    for name, keep in [('drive_formed_frame', lambda e: e['name'].startswith('drive@frame') or e['name'] == 'lamp_lit'),
                       ('drive_formed_rotor', lambda e: e['name'].startswith('drive@rotor'))]:
        part = R.subset(d, keep)
        part['animations'] = []
        R.obj(R.translated(part, [1.5, -(AXG - 1.5), -(RL - .5)]), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj (3x3x2 multiblock frame)'
    files['power_input'] += ' (1x1x2: inner cell frame, the motor overhangs into the outer cell)'
    return files


def export_casing_textures(m, tile='g_case_', folder='rotary_giant_casing'):
    """The 16 casing face textures (frame strip on the exposed sides T/B/L/R), for an ammo-box style multipart."""
    root = OUT / f'game_json/textures/block/{folder}'
    root.mkdir(parents=True, exist_ok=True)
    names = []
    for mask in range(16):
        sides = ''.join(sd for i, sd in enumerate('BLRT') if mask >> i & 1) or '0'
        u, v, _, _ = m.atlas.tile(tile + sides, 16, 16)
        m.atlas.image.crop((u, v, u + 16, v + 16)).save(root / f'case_{sides.lower()}.png')
        names.append(f'case_{sides.lower()}.png')
    return names


# ---------------------------------------------------------------- previews
def stand(m):
    return [G.placeholder(m, (-1.5, 0, -.5), (1.5, AXG - 1.5, RL + DL - .5), 'stand_placeholder')]


def kit_sheet(m, d, b, full=None):
    tex = m.atlas.image
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    sub = lambda cell: R.subset(d, lambda e, p=bid(at[cell], *cell) + ':': e['name'].startswith(p))
    loader = R.subset(d, lambda e: e['name'].startswith(('receiver@', 'bolt@')))
    drive_ = R.subset(d, lambda e: e['name'].startswith('drive@') or e['name'] == 'lamp_lit')
    panels = [(None, casing_scene(m, [(0, 0, RL)], 'drive_casing', 'g_dcase_'), '驱动外壳（单块）', '放满 3×3×2 = 18 块成型（青铜框）'),
              (drive_, [], '驱动段（成型后）', '两圈 32 齿大齿圈外露 + 后轴承 + 警示灯'),
              (sub((2, 0, RL)), [], '动力输入（1×1×2）', '齿轮箱 + 大电机，挂驱动段侧面'),
              (None, casing_scene(m, [(0, 0, 0)]), '机匣外壳（单块）', '放满 3×3×4 = 36 块成型'),
              (loader, [], '装弹机（成型后）', '3×3×4：开窗钢框 + 波形凸轮槽 + 长闭锁机'),
              (sub((0, 0, -1)), [], '主轴', '中心一列，一格一节'),
              (sub((0, 0, -2)), [], '管箍主轴', '放在哪节由你定'),
              (sub((0, -1, -3)), [], '炮管', '8 个槽位，放几列就是几管'),
              (sub((0, -1, -1)), [], '散热套炮管', '同上，带散热鳍片'),
              (sub((-2, 1, 2)), [], '供弹器', '贴机匣外侧任意一面、任意一层'),
              (sub((-2, 0, 1)), [], '耳轴座', '贴机匣外侧，以后接炮座'),
              (R.only(full, ('giant_ammo',)), [], '大口径专用弹', '弹壳 0.30 × 0.72；同款弹药箱 2×2 大出弹口供弹')]
    sheet = Image.new('RGB', (6 * 360, 2 * 440))
    empty = {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}
    for i, (part, extra, title, sub_) in enumerate(panels):
        im = R.render(part if part is not None else empty, tex, [1, .7, -1.1], (360, 360), extra=extra)
        sheet.paste(R.caption(im, title, sub_), ((i % 6) * 360, (i // 6) * 440))
    sheet.save(OUT / 'kit_blocks.png')


def build_steps(m, d, b):
    tex = m.atlas.image
    cells = [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)]
    casing = casing_scene(m, cells)
    dcasing = casing_scene(m, [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL, RL + DL)], 'drive_casing', 'g_dcase_')
    allp = np.concatenate([e['_points'] for e in s.scene(d)] + [e['_points'] for e in casing + dcasing])
    pick = lambda types: R.subset(d, lambda e, ty=types: e['name'].split('@')[0] in ty or (e['name'] == 'lamp_lit' and 'drive' in ty))
    empty = {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}
    steps = [('① 放满 3×3×2 驱动外壳 + 3×3×4 机匣外壳', empty, dcasing + casing),
             ('② 成型：驱动段（大齿圈）+ 装弹机', pick(('drive', 'receiver', 'bolt')), []),
             ('③ 侧面挂动力输入；放主轴和炮管', pick(('drive', 'receiver', 'bolt', 'power_input', 'spine', 'clamp_spine', 'barrel', 'jacket_barrel')), []),
             ('④ 外侧装供弹器、耳轴座，组装后转起来', d, [])]
    row = Image.new('RGB', (4 * 520, 520))
    for i, (title, part, extra) in enumerate(steps):
        im = R.render(part, tex, [1, .6, .5], (520, 440), extra=extra, bounds=allp)
        row.paste(R.caption(im, title, b['title']), (i * 520, 0))
    row.save(OUT / 'build_steps.png')
    loader = R.subset(d, lambda e: (e['name'].startswith(('receiver@', 'bolt@')) and not e['name'].startswith('receiver@cage:front')
                                    and ':front_' not in e['name']))
    both = Image.new('RGB', (1600, 680))
    both.paste(R.caption(R.render({'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}, tex, [1, .6, -.9], (800, 600), extra=casing),
                         '放满 36 块（未成型）', '像弹药箱一样拼成一个大箱，外框线只在外露的棱上'), (0, 0))
    both.paste(R.caption(R.render(loader, tex, [1, .6, -.9], (800, 600)), '成型后：装弹机（去掉前面一圈看内部）',
                         '每列炮管一根长闭锁机，滚轮在青铜双导轨的波形槽里走：下方最靠前（击发），上方最靠后'), (800, 0))
    both.save(OUT / 'receiver_multiblock.png')


def previews(models, quick):
    panels = []
    for b, m, d, meta, full in models:
        tex = m.atlas.image
        R.caption(R.render(d, tex, [1, .55, -1.15], (900, 620), extra=stand(m)), f'玩家搭的巨型转管机炮 · {b["title"]}',
                  f'{len(b["blocks"])} 个方块（含 36 块机匣外壳）· 灰色底座只是占位').save(OUT / f'build_{b["name"]}.png')
        panels.append(R.caption(R.render(d, tex, [1, .55, -1.15], (600, 440), extra=stand(m)), b['title'], f'{len(b["blocks"])} 个方块'))
    sheet = Image.new('RGB', (1800, panels[0].height))
    for i, p in enumerate(panels):
        sheet.paste(p, (i * 600, 0))
    sheet.save(OUT / 'builds_compared.png')
    b, m, d, meta, full = models[1]
    tex = m.atlas.image
    R.caption(R.render(d, tex, [-.9, .75, .9], (1200, 820), extra=stand(m)), '后上方：驱动段与动力输入',
              '两圈 32 齿大齿圈外露；6 个动力输入（左右上 × 前后两层），每个是齿轮箱 + 大电机，8 齿小齿轮咬齿圈（4:1）').save(OUT / 'build_B_rear.png')
    R.caption(R.render(R.subset(d, lambda e: e['name'].startswith(('drive@', 'power_input@')) or e['name'] == 'lamp_lit'), tex, [.8, .55, .9], (1200, 820)),
              '驱动段特写（成型后 + 动力输入）', '开放钢框里前后两圈大齿圈装在同一个齿轮架上；侧面挂的动力输入：齿轮箱两片侧板夹着小齿轮，外面是带散热鳍片的电机').save(OUT / 'drive_detail.png')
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
    heat = G.heat_textures(m.atlas)['heat_hot']
    frames = []
    for t in np.arange(0, 1.0, .04):
        im = R.render_fx(d, tex, [.9, .6, -.9], (900, 600), fire, t, bounds=bounds, heat=.35, hot_image=heat, extra=stand(m))
        frames.append(R.caption(im, '组装后整体转动 · 8 管 · 5 节', '转子（主轴、炮管、闭锁机、齿轮）一起转；闭锁机在装弹机里往复；两侧小齿轮带动'))
    frames[0].save(OUT / 'animation.gif', save_all=True, append_images=frames[1:], duration=60, loop=0, optimize=True)


def main():
    keep = {'README_CN.md', 'rejected_v1_scaled_up.png', 'v2_prefab_reference.png', 'v3_kit_receiver_3x3x1.png', 'v4_drive_1x1.png'}
    if OUT.exists():
        for p in OUT.iterdir():
            if p.name not in keep:
                shutil.rmtree(p) if p.is_dir() else p.unlink()
    OUT.mkdir(parents=True, exist_ok=True)
    quick = '--quick' in sys.argv
    models, reports = [], []
    for b in BUILDS:
        m, meta = add_build(b)
        G.belt_link(m)
        G.ammo_item(m)
        full = copy.deepcopy(m.data(f'giant_kit_{b["name"]}'))
        d = R.only(full, ('gun',))
        motion(d, meta)
        R.check_uv(d)
        reports.append(validate(b, d, meta))
        models.append((b, m, d, meta, full))
        if b['name'] == 'B':
            casing_scene(m, [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)])   # casing tiles into the atlas
            case_tex = export_casing_textures(m) + export_casing_textures(m, 'g_dcase_', 'rotary_giant_drive_casing')
            n_port = G.export_port_big_json(m)
            files = export_blocks(b, d)
            for root, name in [('giant_ammo', 'giant_ammo_item'), ('belt_link', 'giant_belt_link')]:
                R.obj(R.only(full, (root,)), name, 'giant_rotary_cannon_kit')
            R.save(m, d, 'giant_kit_build_B')
    b, m, d, meta, full = models[1]
    m.atlas.image.save(OUT / 'giant_rotary_cannon_kit.png')
    hh = G.heat_textures(m.atlas)
    hh['heat_warm'].save(OUT / 'giant_rotary_cannon_kit_heat_warm.png')
    hh['heat_hot'].save(OUT / 'giant_rotary_cannon_kit_heat_hot.png')
    R.mask(m.atlas, ('lamp_lit',)).save(OUT / 'giant_rotary_cannon_kit_emissive.png')
    bad = build('X', '错误示例', [(1, 0), (0, -1)], 2, inputs=())
    bad['blocks'] = [x for x in bad['blocks'] if x[:4] not in (('receiver_casing', 0, 1, 3), ('drive_casing', 1, 1, RL))] + [('barrel', 1, 1, -2), ('barrel', 0, -1, -4)]
    errs, warns = check_build(bad['blocks'])
    (OUT / 'kit_rules.json').write_text(json.dumps({
        'status': 'ART + PLACEMENT RULES ONLY (ROT-2a round 5). Nothing is registered in the game yet.',
        'grid': 'gun-local, forward -Z, one cell = one block; rotor axis through cell column (0,0); z 4..5 = drive section, z 0..3 = loader, z -1..-n = barrels',
        'blocks': {'drive_casing': f'18 of them fill the 3x3x2 drive section right behind the loader (z {RL}..{RL + DL - 1}); unformed: ammo-box style joins '
                                   'with a bronze frame strip (textures in game_json/textures/block/rotary_giant_drive_casing)',
                   'drive (formed)': f'open frame + X brace + rear bearing + warning beacon; on the rotor two {GEAR["n"]}-tooth ring gears '
                                     f'(pitch r {GEAR["pitch"]}, tip {GEAR["tip"]}) on one carrier drum, one per drive layer',
                   'power_input': f'1x1x2 module sticking out of the middle of any side of either drive layer (4 sides x 2 layers = 8 places): '
                                  f'gearbox with a {PIN["n"]}-tooth pinion ({GEAR["n"] // PIN["n"]}:1) meshing that layer\'s ring gear, finned motor, '
                                  'shaft end outward (Create shaft or FE); 1..8',
                   'receiver_casing': '36 of them fill the 3x3x4 loader (z 0..3); unformed they join like the ammo box (frame strip only on the '
                                      'group\'s exposed edges, 16 face textures in game_json/textures/block/rotary_giant_casing); formed they show the loader',
                   'loader (formed)': 'open frame (posts, front / middle rings, rear plate), wavy cam groove (two bronze rails, r 1.15..1.30), '
                                      'case trough; rotating cage (front / rear discs, 8 tie rods, spine) and one bolt per barrel column, '
                                      f'bolt 1.4 long, stroke {2 * A:.1f}, forward (in battery) at the bottom firing position',
                   'spine / clamp_spine': 'centre column in front of the loader, one per layer; clamp disc r 1.08 holds every barrel of that layer',
                   'barrel / jacket_barrel': 'ring slots of the layers in front; drawn on a circle r 0.80 at the slot angle',
                   'feeder': 'any cell touching the loader from outside (12 positions x 4 layers); takes the ammo box belt; 1+',
                   'trunnion': 'cells touching the loader from outside; mount interface (mount not designed yet)'},
        'slots_deg': {f'{q[0]},{q[1]}': v for q, v in SLOTS.items()},
        'auto_by_neighbours': {'muzzle_ring': 'barrel with no barrel in front', 'sleeve': 'every barrel at its rear joint',
                               'spine_nut': 'spine with no spine in front', 'bolts': 'one per barrel column, drawn by the formed loader'},
        'rules': ['the 3x3x2 drive section right behind the loader must be completely filled with drive casings',
                  'the 3x3x4 loader must be completely filled with casings', '>= 1 power input (1x1x2) in the middle of a drive-section side', 'each barrel column starts right in front of the loader, is continuous and '
                  'not longer than the spine', '>= 2 barrel columns', '>= 1 feeder touching the loader from outside',
                  'warning: 4 layers in a row without a clamp spine'],
        'exported': files, 'casing_textures': case_tex, 'slot_rule': 'slot meshes at the bottom slot (0,-1); slot k = that mesh turned about the axis',
        'example_invalid_build_messages': {'errors': errs, 'warnings': warns}, 'big_outlet': f'{n_port} quarter models in game_json/',
        'builds': [{'name': q['name'], 'title': q['title'], 'blocks': len(q['blocks'])} for q in BUILDS]}, ensure_ascii=False, indent=2), encoding='utf-8')
    (OUT / 'validation.json').write_text(json.dumps(reports, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(reports, ensure_ascii=False))
    print('invalid example ->', errs, warns)
    previews(models, quick)
    print('ASSETS', OUT)


if __name__ == '__main__':
    main()
