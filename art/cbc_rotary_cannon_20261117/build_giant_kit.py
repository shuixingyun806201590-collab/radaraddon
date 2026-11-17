"""Giant rotary cannon as a player-built block kit (ROT-2a, third round, art + placement rules only).

User 11-17, after the prefab second direction: "我还是比较期望玩家自己能一个一个方块放置搭建，自定义程度能更好一点，
而不是这样直接预制的".  Chosen: barrel count, length and part positions are the player's; the rotor cross-section stays
3x3; only the giant gun is built this way (ROT-1 keeps its CBC-style modules).  The look (black iron / bright steel /
bronze, exposed gears, bolts working in an open receiver) comes from the prefab round (build_giant.py, now a library).

Grid (gun-local, forward = -Z, one cell = one block): the rotor axis runs through cell column (0, 0).
  layer D (z +1)   drive bearing at the centre; power inputs on any of its four sides or straight behind it
  layer 0 (z 0)    receiver at the centre (fixed open frame + cam ring, rotating cage inside); bolts in the 8 ring slots
  layer i (z -i)   spine (or clamp spine) at the centre; barrels (or jacketed barrels) in the 8 ring slots
  outside layer 0  feeder(s) and trunnion bosses on any face of the receiver
Barrels sit on a circle (radius 0.80) at their slot's angle, not at the cell centre, so 2..8 barrels in any slots form a
proper rotor.  Muzzle rings, joint sleeves and the spine nut are chosen by neighbours (like the ammo box's frame lines).

Run:  python -X utf8 art/cbc_rotary_cannon_20261117/build_giant_kit.py [--quick]
Output: docs/ai/assets/cbc_rotary_cannon_20261117/giant/
"""
from pathlib import Path
import sys, json, copy, math, shutil
import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_giant as G                  # noqa: E402  (palette, painters, mesh helpers, ammo, big outlet, compositing)

R, s = G.R, G.s
OUT = R.ROOT / 'docs/ai/assets/cbc_rotary_cannon_20261117/giant'
R.OUT = G.OUT = OUT
G.AXG = AXG = 2.5                        # cells cy = -2..2 sit at y 0..5
P, ngon, zprism, rect_at, teeth, annulus, box = G.P, G.ngon, G.zprism, G.rect_at, G.teeth, G.annulus, G.box
G.GPAL['g_fins'] = ('#3a4046', '#5d666d', '#202428')
R.PAL['g_fins'] = G.GPAL['g_fins']
_gp = G.gpaint


def kpaint(style, w, h, p):
    name = style.partition(':')[0]
    if name != 'g_fins':
        return _gp(style, w, h, p)
    c, hi, lo = (R.px(x) for x in G.GPAL['g_fins'])
    im = Image.new('RGBA', (w, h), c)
    long_x = w >= h
    for y in range(h):
        for x in range(w):
            a = x if long_x else y
            im.putpixel((x, y), R.mix(lo, (0, 0, 0, 255), .3) if a % 3 == 0 else R.mix(c, hi, .5) if a % 3 == 1 else c)
    return im


s.paint = kpaint

# ---------------------------------------------------------------- dimensions
SLOTS = {(1, 0): 0, (1, 1): 45, (0, 1): 90, (-1, 1): 135, (-1, 0): 180, (-1, -1): 225, (0, -1): 270, (1, -1): 315}
RB, BA, JA, SA = .80, .19, .25, .235      # barrel circle, barrel / jacket / sleeve octagon apothems
SPINE, DISC = .20, 1.08                   # spine 12-gon, clamp / cage disc 16-gon
CAM = (1.15, 1.30)                        # fixed cam ring in the receiver
A = .16                                   # bolt stroke amplitude: front face z = -0.20 + A sin(angle)
BOLT_LEN = .30
GEAR = dict(n=12, pitch=.30, root=.23, tip=.34, z=(.92, 1.08))     # on the rotor, inside the drive bearing
PIN = dict(n=6, pitch=.15, root=.09, tip=.21)                       # power input pinion (2:1)
FEED_PITCH = G.FEED_PITCH


def cam_z(theta):
    """Groove centre (z) at angle theta: the bolt roller centre, roller at bolt front + 0.15, bolt front = -0.20 + A sin."""
    return -.20 + .15 + A * math.sin(theta)


def zc(layer):
    return 1.0 if layer == 'D' else 2.0 if layer == 'DR' else -float(layer)


def rot2(x, y, deg):
    a = math.radians(deg)
    return x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)


def rbox(m, name, x0, y0, z0, x1, y1, z1, g, style, deg, faces=None):
    """Axis-aligned box given in a canonical orientation, turned by a multiple of 90 deg about the rotor axis."""
    xs, ys = zip(*[rot2(x, y, deg) for x in (x0, x1) for y in (y0, y1)])
    return box(m, name, min(xs), min(ys), z0, max(xs), max(ys), z1, g, style, faces)


# ---------------------------------------------------------------- builds (what a player placed)
def build(name, title, slots, length, clamps=(), jackets=(), inputs=('+x',), feeders=((-2, 1),), trunnions=((-2, 0), (2, 0))):
    """Blocks as {(type, cx, cy, layer)}; jackets = set of (slot, layer) or 'all:<layers>'."""
    blocks = [('drive_bearing', 0, 0, 'D'), ('receiver', 0, 0, 0)]
    for side in inputs:
        cx, cy, layer = {'+x': (1, 0, 'D'), '-x': (-1, 0, 'D'), '+y': (0, 1, 'D'), '-y': (0, -1, 'D'), 'rear': (0, 0, 'DR')}[side]
        blocks.append(('power_input', cx, cy, layer))
    for sl in slots:
        blocks.append(('bolt', *sl, 0))
    for i in range(1, length + 1):
        blocks.append(('clamp_spine' if i in clamps else 'spine', 0, 0, i))
        for sl in slots:
            blocks.append(('jacket_barrel' if (sl, i) in jackets or i in jackets else 'barrel', *sl, i))
    blocks += [('feeder', *c, 0) for c in feeders] + [('trunnion', *c, 0) for c in trunnions]
    return dict(name=name, title=title, blocks=blocks)


BUILDS = [build('A', '4 管 · 2 节', [(1, 0), (0, 1), (-1, 0), (0, -1)], 2, clamps={2}, inputs=('+x',)),
          build('B', '8 管 · 5 节 · 重型', list(SLOTS), 5, clamps={2, 4, 5}, jackets={1, 2}, inputs=('+x', '-x', 'rear'), feeders=((-2, 1), (2, 1))),
          build('C', '2 管 · 6 节 · 长管', [(0, 1), (0, -1)], 6, clamps={2, 4, 6}, inputs=('rear',), feeders=((2, -1),))]


# ---------------------------------------------------------------- placement rules (what the game would check)
RING = set(SLOTS)
OUTSIDE = {(x, y) for x in (-2, 2) for y in (-1, 0, 1)} | {(x, y) for y in (-2, 2) for x in (-1, 0, 1)}


def check_build(blocks):
    """Returns (errors, warnings) in Chinese, as a player would see them."""
    at = {(cx, cy, L): t for t, cx, cy, L in blocks}
    err, warn = [], []
    if list(at.values()).count('drive_bearing') != 1 or at.get((0, 0, 'D')) != 'drive_bearing':
        err.append('需要正好一个驱动轴承，在机匣正后方')
    if at.get((0, 0, 0)) != 'receiver':
        err.append('驱动轴承正前方必须是机匣')
    if not any(t == 'power_input' for t in at.values()):
        err.append('至少一个动力输入（贴在驱动轴承四周或正后方）')
    n = 0
    while at.get((0, 0, n + 1)) in ('spine', 'clamp_spine'):
        n += 1
    cols = 0
    for (cx, cy, L), t in at.items():
        if t == 'power_input' and not ((L == 'D' and abs(cx) + abs(cy) == 1) or (cx, cy, L) == (0, 0, 'DR')):
            err.append(f'动力输入 ({cx},{cy}) 没贴在驱动轴承上')
        if t in ('feeder', 'trunnion') and not (L == 0 and (cx, cy) in OUTSIDE):
            err.append(f'{"供弹器" if t == "feeder" else "耳轴座"} ({cx},{cy},{L}) 要贴在机匣外侧')
        if t == 'bolt' and not (L == 0 and (cx, cy) in RING):
            err.append(f'闭锁机 ({cx},{cy}) 只能放在机匣周围 8 个槽位')
        if t in ('barrel', 'jacket_barrel'):
            if (cx, cy) not in RING or not isinstance(L, int) or L < 1:
                err.append(f'炮管 ({cx},{cy},{L}) 只能放在主轴周围 8 个槽位、机匣前方')
                continue
            if L > n:
                err.append(f'炮管 ({cx},{cy}) 第 {L} 节超出主轴（主轴只有 {n} 节）')
            if L > 1 and at.get((cx, cy, L - 1)) not in ('barrel', 'jacket_barrel'):
                err.append(f'炮管 ({cx},{cy}) 第 {L} 节前后不连续')
            if L == 1:
                cols += 1
                if at.get((cx, cy, 0)) != 'bolt':
                    err.append(f'炮管列 ({cx},{cy}) 后面缺闭锁机')
    for (cx, cy, L), t in at.items():
        if t == 'bolt' and at.get((cx, cy, 1)) not in ('barrel', 'jacket_barrel'):
            warn.append(f'闭锁机 ({cx},{cy}) 前面没有炮管（空转）')
    if cols < 2:
        err.append('至少 2 列炮管')
    if not any(t == 'feeder' for t in at.values()):
        err.append('至少一个供弹器（贴在机匣外侧）')
    run = 0
    for i in range(1, n + 1):
        run = 0 if at.get((0, 0, i)) == 'clamp_spine' else run + 1
        if run > 3:
            warn.append(f'第 {i - 3}–{i} 节连续 4 节没有管箍（散布变大）')
            break
    return err, warn


# ---------------------------------------------------------------- block geometry (each block adds its own parts)
def bid(t, cx, cy, L):
    return f'{t}@{cx},{cy},{L}'


def add_build(b):
    """Model for one build: fixed parts under 'fixed', rotor parts under 'rotor' (+ bolt / pinion / sprocket groups)."""
    m = s.Model()
    m.atlas = R.Atlas()
    gun = m.group('gun', origin=(0, AXG, 0))
    fixed = m.group('fixed', gun, origin=(0, AXG, 0))
    rotor = m.group('rotor', gun, origin=(0, AXG, 0))
    at = {(cx, cy, L): t for t, cx, cy, L in b['blocks']}
    n = max(L for t, cx, cy, L in b['blocks'] if isinstance(L, int))
    meta = dict(bolts=[], pinions=[], sprockets=[], barrels=0)
    for t, cx, cy, L in b['blocks']:
        k = bid(t, cx, cy, L)
        z = zc(L)
        if t == 'drive_bearing':
            for nm, (x0, y0, x1, y1) in [('front_t', (-.46, .22, .46, .46)), ('front_b', (-.46, -.46, .46, -.22)), ('front_l', (-.46, -.22, -.22, .22)), ('front_r', (.22, -.22, .46, .22))]:
                box(m, f'{k}:{nm}', x0, y0, .5, x1, y1, .58, fixed, 'g_iron')
            for sx in (-1, 1):
                for sy in (-1, 1):
                    xa, xb = sorted([sx * .36, sx * .46])
                    ya, yb = sorted([sy * .36, sy * .46])
                    box(m, f'{k}:post_{sx}_{sy}', xa, ya, .58, xb, yb, 1.42, fixed, 'g_iron')
            box(m, f'{k}:rear_plate', -.46, -.46, 1.42, .46, .46, 1.5, fixed, 'g_iron')
            zprism(m, f'{k}:cap', ngon(12, .18), 1.36, 1.42, fixed, 'g_bronze')
            box(m, f'{k}:lamp_base', -.10, .46, 1.30, .10, .50, 1.46, fixed, 'g_iron')
            box(m, f'{k}:lamp_lens', -.06, .50, 1.33, .06, .58, 1.43, fixed, 'lamp')
            lit = m.group('lamp_glow', fixed, origin=(0, AXG + .54, 1.38))
            box(m, 'lamp_lit', -.065, .495, 1.325, .065, .585, 1.435, lit, 'lamp_lit')
            zprism(m, f'{k}:spine', ngon(12, SPINE), .5, 1.36, rotor, 'g_steel')
            zprism(m, f'{k}:gear', ngon(16, GEAR['root']), *GEAR['z'], rotor, 'g_steel', 'g_disc')
            teeth(m, f'{k}:gear_tooth', GEAR['n'], GEAR['root'] - .01, GEAR['tip'], 0, 0, GEAR['z'][0] + .01, GEAR['z'][1] - .01, rotor, 15)   # gaps face the 4 sides
        elif t == 'power_input' and L == 'D':
            deg = {(1, 0): 0, (0, 1): 90, (-1, 0): 180, (0, -1): 270}[(cx, cy)]
            rbox(m, f'{k}:gearbox', .68, -.38, .62, 1.40, .38, 1.38, fixed, 'g_iron', deg)
            rbox(m, f'{k}:output', 1.40, -.125, .875, 1.5, .125, 1.125, fixed, 'g_steel', deg)
            rbox(m, f'{k}:bracket', .45, -.05, 1.22, .68, .05, 1.32, fixed, 'g_iron', deg)
            pc = rot2(.45, 0, deg)
            zprism(m, f'{k}:pinion_shaft', ngon(8, .04, *pc), GEAR['z'][1], 1.36, fixed, 'g_steel')
            pg = m.group(f'pinion_{cx}_{cy}', fixed, origin=(pc[0], AXG + pc[1], 1.0))
            zprism(m, f'{k}:pinion', ngon(12, PIN['root'], *pc), *GEAR['z'], pg, 'g_steel', 'g_disc')
            phase = deg + 180               # a pinion tooth points at the gear centre, into a gear gap
            teeth(m, f'{k}:pinion_tooth', PIN['n'], PIN['root'] - .01, PIN['tip'], *pc, GEAR['z'][0] + .01, GEAR['z'][1] - .01, pg, phase)
            meta['pinions'].append(f'pinion_{cx}_{cy}')
        elif t == 'power_input':                      # straight behind the bearing
            box(m, f'{k}:gearbox', -.38, -.38, 1.62, .38, .38, 2.38, fixed, 'g_iron')
            zprism(m, f'{k}:shaft', ngon(8, .06), 1.5, 1.62, fixed, 'g_steel')
            box(m, f'{k}:output', -.125, -.125, 2.38, .125, .125, 2.5, fixed, 'g_steel')
        elif t == 'receiver':
            for sx in (-1, 1):
                for sy in (-1, 1):
                    xa, xb = sorted([sx * 1.30, sx * 1.5])
                    ya, yb = sorted([sy * 1.30, sy * 1.5])
                    box(m, f'{k}:post_{sx}_{sy}', xa, ya, -.5, xb, yb, .42, fixed, 'g_iron')
                    th = math.atan2(sy, sx)
                    zc_ = cam_z(th)
                    zprism(m, f'{k}:cam_bracket_{sx}_{sy}', rect_at(th, (CAM[1] - .02 + 1.84) / 2, (1.84 - CAM[1] + .02) / 2, .06), zc_ - .09, zc_ + .09, fixed, 'g_iron')
            for nm, (x0, y0, x1, y1) in [('front_t', (-1.3, 1.3, 1.3, 1.5)), ('front_b', (-1.3, -1.5, 1.3, -1.3)), ('front_l', (-1.5, -1.3, -1.3, 1.3)), ('front_r', (1.3, -1.3, 1.5, 1.3))]:
                box(m, f'{k}:{nm}', x0, y0, -.5, x1, y1, -.40, fixed, 'g_iron')
            for nm, (x0, y0, x1, y1) in [('rear_t', (-1.5, .26, 1.5, 1.5)), ('rear_b', (-1.5, -1.5, 1.5, -.26)), ('rear_l', (-1.5, -.26, -.26, .26)), ('rear_r', (.26, -.26, 1.5, .26))]:
                box(m, f'{k}:{nm}', x0, y0, .42, x1, y1, .5, fixed, 'g_iron')
            # Cam = a wavy groove (two thin rails) that the bolt rollers run in: forward at the bottom, back at the top.
            # Rails, not a solid ring, so the bolts stay visible through the receiver windows.
            nseg = 32
            for j in range(nseg):
                a0, a1 = 2 * math.pi * j / nseg, 2 * math.pi * (j + 1) / nseg
                zc_ = cam_z((a0 + a1) / 2)
                quad = [P(r * math.cos(a), r * math.sin(a)) for r, a in [(CAM[0], a0), (CAM[1], a0), (CAM[1], a1), (CAM[0], a1)]]
                zprism(m, f'{k}:cam_front_{j}', quad, zc_ - .09, zc_ - .05, fixed, 'g_bronze')
                zprism(m, f'{k}:cam_back_{j}', quad, zc_ + .05, zc_ + .09, fixed, 'g_bronze')
            zprism(m, f'{k}:cage_front', ngon(16, DISC, 0, 0, math.pi / 16), -.5, -.40, rotor, 'g_steel', 'g_disc')
            zprism(m, f'{k}:cage_rear', ngon(16, .88, 0, 0, math.pi / 16), .28, .36, rotor, 'g_steel', 'g_disc')
            zprism(m, f'{k}:spine', ngon(12, SPINE), -.40, .5, rotor, 'g_steel')
            for j in range(8):
                a = math.radians(22.5 + 45 * j)
                zprism(m, f'{k}:tie_rod_{j}', ngon(8, .05, RB * math.cos(a), RB * math.sin(a)), -.40, .28, rotor, 'g_steel')
        elif t == 'bolt':
            th = math.radians(SLOTS[(cx, cy)])
            bg = m.group(f'bolt_{cx}_{cy}', rotor, origin=(0, AXG, 0))
            zf = -.20                                  # mid stroke; keys add A sin(angle)
            zprism(m, f'{k}:body', rect_at(th, RB, .13, .12), zf, zf + BOLT_LEN, bg, 'g_bolt')
            zprism(m, f'{k}:roller', rect_at(th, (RB + .13 + 1.19) / 2, (1.19 - RB - .13) / 2, .05), zf + .10, zf + .20, bg, 'g_bronze')
            meta['bolts'].append((f'bolt_{cx}_{cy}', th))
        elif t in ('spine', 'clamp_spine'):
            front = at.get((0, 0, L + 1)) not in ('spine', 'clamp_spine')
            zprism(m, f'{k}:spine', ngon(12, SPINE), z - (.38 if front else .5), z + .5, rotor, 'g_steel')
            if front:
                zprism(m, f'{k}:nut', ngon(6, .28), z - .5, z - .38, rotor, 'g_iron')
            if t == 'clamp_spine':
                zprism(m, f'{k}:clamp', ngon(16, DISC, 0, 0, math.pi / 16), z - .36, z - .20, rotor, 'g_steel', 'g_disc')
        elif t in ('barrel', 'jacket_barrel'):
            th = math.radians(SLOTS[(cx, cy)])
            c = (RB * math.cos(th), RB * math.sin(th))
            oct_ = lambda ap: ngon(8, ap / math.cos(math.pi / 8), *c, th + math.pi / 8)
            front = at.get((cx, cy, L + 1)) not in ('barrel', 'jacket_barrel')
            zprism(m, f'{k}:_barrel_body', oct_(BA), z - (.38 if front else .5), z + .26, rotor, 'g_barrel')
            zprism(m, f'{k}:sleeve', oct_(SA), z + .26, z + .5, rotor, 'g_sleeve')
            if front:
                zprism(m, f'{k}:muzzle_ring', oct_(.25), z - .5, z - .38, rotor, 'g_steel', 'g_bore')
            if t == 'jacket_barrel':
                zprism(m, f'{k}:_barrel_jacket', oct_(JA), z - .14, z + .22, rotor, 'g_fins')
            meta['barrels'] += L == 1
        elif t == 'feeder':
            deg = {(-2, 0): 0, (-2, 1): 0, (-2, -1): 0, (2, 0): 180, (2, 1): 180, (2, -1): 180, (0, 2): 270, (1, 2): 270, (-1, 2): 270,
                   (0, -2): 90, (1, -2): 90, (-1, -2): 90}[(cx, cy)]
            off = rot2(cx, cy, -deg)[1]                # position along the receiver face, canonical frame
            plate = [(x, off + y) for x, y in [(-2.45, -.45), (-1.5, -.45), (-1.5, .45), (-2.20, .45), (-2.45, .20)]]
            plate = [P(*rot2(x, y, deg)) for x, y in plate]
            zprism(m, f'{k}:plate_front', plate, -.46, -.40, fixed, 'g_iron')
            zprism(m, f'{k}:plate_rear', plate, .40, .46, fixed, 'g_iron')
            sc = rot2(-2.0, off, deg)
            zprism(m, f'{k}:roller', ngon(8, .07, *rot2(-2.30, off + .28, deg)), -.40, .40, fixed, 'g_steel')
            rbox(m, f'{k}:tray', -1.78, off - .34, -.38, -1.5, off - .28, .38, fixed, 'g_steel', deg)
            sg = m.group(f'sprocket_{cx}_{cy}', fixed, origin=(sc[0], AXG + sc[1], 0))
            zprism(m, f'{k}:shaft', ngon(8, .06, *sc), -.40, .40, sg, 'g_steel')
            zprism(m, f'{k}:wheel_rear', ngon(6, .30, *sc), -.36, -.32, sg, 'g_steel')
            zprism(m, f'{k}:wheel_front', ngon(6, .30, *sc), .06, .10, sg, 'g_steel')
            for j in range(3):
                a = math.pi / 2 + 2 * math.pi * j / 3
                zprism(m, f'{k}:round_{j}', rect_at(a, .21, .12, .12, *sc), -.32, .20, sg, 'brass')
                cc = np.array(sc) + .21 * np.array([math.cos(a), math.sin(a)])
                tip = [(cc[0] + dx, AXG + cc[1] + dy, zz) for zz, r in [(.20, .11), (.38, .03)] for dx, dy in [(-r, -r), (r, -r), (r, r), (-r, r)]]
                R.vmesh(m, f'{k}:round_{j}_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], sg, 'tip')
            meta['sprockets'].append(f'sprocket_{cx}_{cy}')
        elif t == 'trunnion':
            deg = 0 if cx < 0 else 180
            rbox(m, f'{k}:plate', -1.62, -.45, -.45, -1.5, .45, .45, fixed, 'g_iron', deg)
            xa, xb = sorted([rot2(-1.62, 0, deg)[0], rot2(-2.0, 0, deg)[0]])
            r = .30 / math.cos(math.pi / 8)
            poly = [(AXG + cy + r * math.cos(math.pi / 8 + k_ * math.pi / 4), r * math.sin(math.pi / 8 + k_ * math.pi / 4)) for k_ in range(8)]
            R.prism(m, f'{k}:boss', poly, [xa, xb], 0, fixed, 'g_bronze', 'g_bronze')
    return m, meta


# ---------------------------------------------------------------- animation
W = 360.0


def rot_sign(d, meta):
    gname, th = meta['bolts'][0]
    _, cx, cy = gname.split('_')
    a = s.rig.clip(d, '_sg', 1, {'rotor': {'rotation': [(0, [0, 0, 30])]}})
    e = next(e for e in s.scene(d, a, 0) if e['name'] == f'bolt@{cx},{cy},0:body')
    c = e['_points'].mean(0) / 16
    d['animations'].remove(a)
    turned = math.degrees(math.atan2(c[1] - AXG, c[0])) - math.degrees(th)
    return 1 if abs(((turned - 30) + 180) % 360 - 180) < 2 else -1


def motion(d, meta):
    sign = rot_sign(d, meta)
    turns = 3
    T = turns * 360 / W
    times = np.round(np.arange(0, T + 1e-9, .02), 4)
    ang = lambda t: W * t
    ch = {'rotor': {'rotation': [(float(t), [0, 0, ang(t)]) for t in times]}}
    for gname, th in meta['bolts']:
        ch[gname] = {'position': [(float(t), [0, 0, A * math.sin(th + math.radians(sign * ang(t))) * 16]) for t in times]}
    for p in meta['pinions']:
        ch[p] = {'rotation': [(float(t), [0, 0, -ang(t) * GEAR['n'] / PIN['n']]) for t in times]}
    for sp in meta['sprockets']:
        ch[sp] = {'rotation': [(float(t), [0, 0, -ang(t) * meta['barrels'] / 3]) for t in times]}
    ch['lamp_glow'] = {'scale': [(0, [.001] * 3)]}
    a = s.rig.clip(d, 'fire', T, ch)
    a['loop'] = 'loop'
    return a, sign


# ---------------------------------------------------------------- validation (per build)
def radial(p, cx=0., cy=0.):
    return np.hypot(p[:, 0] - cx, p[:, 1] - AXG - cy)


def validate(b, d, meta, sign):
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
        if ':cam_' in e['name'] or e['name'].split(':')[1].startswith('cam'):
            inside &= zr[None, :, 3] == 0                # bolt rollers run in the cam groove by design
        rmax = np.where(inside, zr[None, :, 2], 0).max(axis=1)
        gap = np.where(rmax > 0, radial(p) - rmax, np.inf)
        j = int(np.argmin(gap))
        if np.isfinite(gap[j]):
            worst.append((float(gap[j]), e['name'], round(float(p[j, 2]), 2)))
    worst.sort()
    rep['rotor_to_fixed_min_gap_blocks'] = [round(worst[0][0], 3), worst[0][1], worst[0][2]]
    assert worst[0][0] > .005, worst[:3]
    rep['gear_mesh'] = {'centre_distance': .45, 'pitch_sum': GEAR['pitch'] + PIN['pitch'],
                        'tip_root_clearance': [round(.45 - GEAR['tip'] - PIN['root'], 3), round(.45 - PIN['tip'] - GEAR['root'], 3)]}
    assert min(rep['gear_mesh']['tip_root_clearance']) > 0
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    s0 = {e['name']: e['_points'] for e in s.scene(d, fire, 0)}
    s1 = {e['name']: e['_points'] for e in s.scene(d, fire, fire['length'])}
    moved = [k for k in s0 if not np.allclose(s0[k], s1[k], atol=2e-3)]
    assert not moved, moved[:4]
    fronts = []
    for t in np.linspace(0, fire['length'], 49):
        for e in s.scene(d, fire, t):
            if e['name'].startswith('bolt@') and e['name'].endswith(':body'):
                p = e['_points'] / 16
                assert p[:, 2].min() >= -.40 - 1e-3 and p[:, 2].max() <= .28 + 1e-3, (e['name'], t)
                ang = math.degrees(math.atan2(p[:, 1].mean() - AXG, p[:, 0].mean()))
                if abs(((ang + 90) + 180) % 360 - 180) < 6:
                    fronts.append(float(p[:, 2].min()))
    if fronts:
        rep['bolt_front_z_at_bottom'] = round(min(fronts), 3)
        assert abs(min(fronts) + .36) < .015, fronts[:3]
    pts = np.concatenate([e['_points'] for e in sc]) / 16
    rep['size_blocks'] = (pts.max(0) - pts.min(0)).round(2).tolist()
    rep['parts'] = len(sc)
    return rep


# ---------------------------------------------------------------- exports (canonical blocks, block-local 0..1 + overhang)
def export_blocks(b, d):
    """One OBJ per block type in its own cell frame (cell min corner = origin), rotor / fixed parts separate.
    Slot blocks are exported at the bottom slot (0,-1): other slots are the same mesh turned about the rotor axis."""
    pick = {'drive_bearing': (0, 0, 'D'), 'power_input_side': (1, 0, 'D'), 'power_input_rear': (0, 0, 'DR'), 'receiver': (0, 0, 0),
            'bolt': (0, -1, 0), 'spine': (0, 0, 1), 'clamp_spine': (0, 0, 2), 'barrel': (0, -1, 3), 'jacket_barrel': (0, -1, 1),
            'barrel_front': (0, -1, 5), 'spine_front': (0, 0, 5), 'feeder': (-2, 1, 0), 'trunnion': (-2, 0, 0)}
    at = {(cx, cy, L): t for t, cx, cy, L in b['blocks']}
    files = {}
    for name, cell in pick.items():
        t = at.get(cell)
        if t is None:
            continue
        cx, cy, L = cell
        prefix = bid(t, cx, cy, L) + ':'
        delta = [-(cx - .5), -(AXG + cy - .5), -(zc(L) - .5)]
        part = R.subset(d, lambda e, p=prefix: e['name'].startswith(p) or (name == 'drive_bearing' and e['name'] == 'lamp_lit'))
        part['animations'] = []
        R.obj(R.translated(part, delta), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj'
    return files


# ---------------------------------------------------------------- previews
def stand(m, b):
    return [G.placeholder(m, (-1.5, 0, -.5), (1.5, AXG - 1.5, 1.5), 'stand_placeholder')]


def kit_sheet(m, d, b):
    tex = m.atlas.image
    at = {(cx, cy, L): t for t, cx, cy, L in b['blocks']}
    panels = [('drive_bearing', (0, 0, 'D'), '驱动轴承', '机匣正后方；外露大齿轮 + 警示灯'),
              ('power_input', (1, 0, 'D'), '动力输入', '贴驱动轴承四周或正后方，外侧接传动'),
              ('receiver', (0, 0, 0), '机匣', '开窗钢框 + 凸轮环（固定）+ 转子笼'),
              ('bolt', (0, -1, 0), '闭锁机', '机匣四周 8 个槽位，一列炮管一个'),
              ('spine', (0, 0, 1), '主轴', '中心一列，一格一节'),
              ('clamp_spine', (0, 0, 2), '管箍主轴', '放在哪节由你定，管箍夹住所有炮管'),
              ('barrel', (0, -1, 3), '炮管', '主轴周围 8 个槽位，放几列就是几管'),
              ('jacket_barrel', (0, -1, 1), '散热套炮管', '同上，带散热鳍片'),
              ('feeder', (-2, 1, 0), '供弹器', '贴机匣外侧任意一面，接弹药箱弹链'),
              ('trunnion', (-2, 0, 0), '耳轴座', '贴机匣两侧，以后接炮座')]
    sheet = Image.new('RGB', (1800, 2 * 440))
    for i, (t, cell, title, sub) in enumerate(panels):
        prefix = bid(at[cell], *cell) + ':'
        part = R.subset(d, lambda e, p=prefix: e['name'].startswith(p))
        im = R.render(part, tex, [1, .7, -1.1], (360, 360))
        sheet.paste(R.caption(im, title, sub), ((i % 5) * 360, (i // 5) * 440))
    sheet.save(OUT / 'kit_blocks.png')


def build_steps(m, d, b):
    tex = m.atlas.image
    steps = [('① 驱动轴承 + 机匣 + 动力输入', ('drive_bearing', 'receiver', 'power_input', 'lamp_lit')),
             ('② 机匣四周放闭锁机（几管放几个）', ('bolt',)),
             ('③ 中心放主轴，周围放炮管，想多长放多长', ('spine', 'clamp_spine', 'barrel', 'jacket_barrel')),
             ('④ 外侧装供弹器、耳轴座，组装后转起来', ('feeder', 'trunnion'))]
    allp = np.concatenate([e['_points'] for e in s.scene(d)])
    row = Image.new('RGB', (4 * 520, 520))
    shown = ()
    for i, (title, types) in enumerate(steps):
        shown = shown + types
        part = R.subset(d, lambda e, ty=shown: e['name'].split('@')[0] in ty or e['name'] == 'lamp_lit')
        im = R.render(part, tex, [1, .6, .45], (520, 440), bounds=allp)          # right side, from behind: bolts through the window
        row.paste(R.caption(im, title, f'{b["title"]}'), (i * 520, 0))
    row.save(OUT / 'build_steps.png')


def previews(models, quick):
    panels = []
    for b, m, d, meta, full in models:
        tex = m.atlas.image
        gun = d
        im = R.render(gun, tex, [1, .55, -1.15], (900, 620), extra=stand(m, b))
        R.caption(im, f'玩家搭的巨型转管机炮 · {b["title"]}', f'{len(b["blocks"])} 个方块 · 灰色底座只是占位').save(OUT / f'build_{b["name"]}.png')
        panels.append(R.caption(R.render(gun, tex, [1, .55, -1.15], (600, 440), extra=stand(m, b)), b['title'], f'{len(b["blocks"])} 个方块'))
    sheet = Image.new('RGB', (1800, panels[0].height))
    for i, p in enumerate(panels):
        sheet.paste(p, (i * 600, 0))
    sheet.save(OUT / 'builds_compared.png')
    b, m, d, meta, full = models[1]
    tex = m.atlas.image
    R.caption(R.render(d, tex, [-.9, .75, .9], (1200, 820), extra=stand(m, b)), '后上方：驱动层',
              '驱动轴承里的大齿轮由两侧动力输入的小齿轮带（2:1），正后方也可以接一个；供弹器在机匣两侧上方').save(OUT / 'build_B_rear.png')
    kit_sheet(m, d, b)
    cut = R.subset(d, lambda e: (e['name'].startswith(('receiver@', 'bolt@', 'drive_bearing@')) and ':cage_front' not in e['name']
                                 and ':front_' not in e['name'].split('@')[1].split(':', 1)[1][:6]) or e['name'] == 'lamp_lit')
    R.caption(R.render(cut, tex, [.75, .55, -.8], (1200, 820)), '机匣特写（拿掉前盘）',
              '8 个闭锁机（深色）随转子转，滚轮在青铜双导轨的波形槽里走：转到下方击发位最靠前，转到上方最靠后；外圈是固定的开窗钢框').save(OUT / 'receiver_cutaway.png')
    build_steps(models[0][1], models[0][2], models[0][0])
    # feed: the same ammo box group with the 2x2 big outlet, belt to the left feeder of build A
    b, m, d, meta, full = models[0]
    tex = m.atlas.image
    boxes = [(x, y, z) for x in (-8, -7, -6) for y in (0, 1) for z in (-1, 0)]
    crates = R.crate_scene(m, boxes, (99, 99, 99)) + G.port_big_scene(m, (-7, 2, -1))
    sc = s.scene(d)
    pts, arc = R.belt_path(np.array([-6.0, 2.03, 0.0]), np.array([-2.30, AXG + 1.30, 0.0]), np.array([-.6, .8, 0.]), R.keepout(sc))
    belt = R.belt_boxes(s.scene(R.only(full, ('belt_link',))), R.belt_frames(pts, arc, 0.0, FEED_PITCH))
    R.caption(R.render(d, tex, [-1, .6, -.8], (1200, 820), extra=crates + belt + stand(m, b)), '供弹：同款弹药箱 2×2 大出弹口 → 供弹器',
              '弹链从箱顶出来接到机匣侧面的供弹器（导辊 → 拨弹轮）').save(OUT / 'feed.png')
    if quick:
        return
    b, m, d, meta, full = models[1]
    tex = m.atlas.image
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    bounds = np.concatenate([e['_points'] for e in s.scene(d)])
    frames = []
    heat = G.heat_textures(m.atlas)['heat_hot']
    for t in np.arange(0, 1.0, .04):
        im = R.render_fx(d, tex, [.9, .6, -.9], (900, 600), fire, t, bounds=bounds, heat=.35, hot_image=heat, extra=stand(m, b))
        frames.append(R.caption(im, '组装后整体转动 · 8 管 · 5 节', '转子（主轴、炮管、闭锁机、齿轮）一起转；闭锁机随转动往复；两侧小齿轮带动'))
    frames[0].save(OUT / 'animation.gif', save_all=True, append_images=frames[1:], duration=60, loop=0, optimize=True)


def main():
    keep = {'README_CN.md', 'rejected_v1_scaled_up.png', 'v2_prefab_reference.png'}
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
        _, sign = motion(d, meta)
        R.check_uv(d)
        reports.append(validate(b, d, meta, sign))
        models.append((b, m, d, meta, full))
        if b['name'] == 'B':
            m.atlas.image.save(OUT / 'giant_rotary_cannon_kit.png')
            hh = G.heat_textures(m.atlas)
            hh['heat_warm'].save(OUT / 'giant_rotary_cannon_kit_heat_warm.png')
            hh['heat_hot'].save(OUT / 'giant_rotary_cannon_kit_heat_hot.png')
            R.mask(m.atlas, ('lamp_lit',)).save(OUT / 'giant_rotary_cannon_kit_emissive.png')
            R.save(m, d, 'giant_kit_build_B')
            files = export_blocks(b, d)
            for root, name in [('giant_ammo', 'giant_ammo_item'), ('belt_link', 'giant_belt_link')]:
                part = R.only(full, (root,))
                R.obj(part, name, 'giant_rotary_cannon_kit')
            n_port = G.export_port_big_json(m)
    bad = build('X', '错误示例', [(1, 0), (0, -1)], 2, inputs=())
    bad['blocks'] += [('barrel', 1, 1, 1), ('barrel', 0, -1, 4)]
    errs, warns = check_build(bad['blocks'])
    (OUT / 'kit_rules.json').write_text(json.dumps({
        'status': 'ART + PLACEMENT RULES ONLY (ROT-2a round 3). Nothing is registered in the game yet.',
        'grid': 'gun-local, forward -Z, one cell = one block; rotor axis through cell column (0,0); layer D = drive (behind), 0 = receiver, 1..n = barrels',
        'blocks': {'drive_bearing': 'centre of layer D (directly behind the receiver); fixed housing + rotating gear (12 teeth)',
                   'power_input': 'on any of the drive bearing\'s 4 sides (pinion 6 teeth, 2:1) or straight behind it; output face outward for a shaft / motor; 1..5',
                   'receiver': 'centre of layer 0; fixed open frame + cam ring (r 1.15..1.30); rotating cage (front disc, rear disc, tie rods, spine)',
                   'bolt': 'any of the 8 ring slots of layer 0; one per barrel column; slides +-0.16 along the axis with the cam (forward at the bottom)',
                   'spine / clamp_spine': 'centre column in front of the receiver, one per layer; clamp disc r 1.08 holds every barrel of that layer',
                   'barrel / jacket_barrel': 'ring slots of layers 1..n; drawn on a circle r 0.80 at the slot angle (not at the cell centre)',
                   'feeder': 'any cell touching the receiver from outside (12 cells); takes the belt from the ammo box group; 1+',
                   'trunnion': 'cells touching the receiver from outside; mount interface (mount not designed yet)'},
        'slots_deg': {f'{k[0]},{k[1]}': v for k, v in SLOTS.items()},
        'auto_by_neighbours': {'muzzle_ring': 'barrel with no barrel in front', 'sleeve': 'every barrel at its rear joint',
                               'spine_nut': 'spine with no spine in front'},
        'rules': ['exactly one drive bearing, receiver directly in front of it', '>= 1 power input touching the drive bearing',
                  'bolts only in the 8 ring slots of the receiver layer', 'each barrel column starts right in front of the receiver, is continuous, '
                  'has a bolt behind it and is not longer than the spine', '>= 2 barrel columns', '>= 1 feeder touching the receiver from outside',
                  'nothing else in the ring slots (they turn)', 'warning: 4 layers in a row without a clamp spine'],
        'exported_blocks': files, 'slot_rule': 'slot meshes are exported at the bottom slot (0,-1); slot k = that mesh turned about the rotor axis',
        'example_invalid_build_messages': {'errors': errs, 'warnings': warns},
        'big_outlet': f'{n_port} quarter models in game_json/ (same as round 1/2)',
        'builds': [{'name': b['name'], 'title': b['title'], 'blocks': len(b['blocks'])} for b in BUILDS]}, ensure_ascii=False, indent=2), encoding='utf-8')
    (OUT / 'validation.json').write_text(json.dumps(reports, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(reports, ensure_ascii=False))
    print('invalid example ->', errs, warns)
    previews(models, quick)
    print('ASSETS', OUT)


if __name__ == '__main__':
    main()
