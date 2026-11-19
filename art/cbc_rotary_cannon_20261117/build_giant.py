"""Giant rotary cannon (ROT-2, art only), second direction: an exposed-machinery heavy-industrial design of its own.

SUPERSEDED (user 11-17: players should build it block by block): build_giant_kit.py imports this file for its palette,
painters, mesh helpers, ammo and big outlet; running this file still makes the prefab, into giant/prefab_v2/.

User 11-17: "再做一个巨型的这个" (3x3 cross-section, gun body only this round, big-calibre dedicated ammo, same ammo box
scaled up); then, on the plan to scale ROT-1 up 3x: "巨型的得换个设计思路" -> exposed machinery, heavy industrial, a
completely independent design (not a scaled ROT-1).  The scaled round-1 picture is kept as rejected_v1_scaled_up.png.

Every part has a job (shared modeling card, "结构用途、支撑与动态细节"):
  rotor     seven octagonal barrels round a through spine; per barrel segment a coupling sleeve at the rear joint and a
            clamp disc at the front; the breech cage (front disc + tie rods + ring gear) carries seven bolts that the cam
            drives back and forth (fully forward = in battery at the bottom firing position, fully back at the top).
  drive     28-tooth ring gear on the cage, 7-tooth pinion (4:1) bottom right, pinion shaft into a gearbox; power input
            shaft and a jam-clearing handwheel on the gearbox rear face.
  frame     open riveted steel frame: front / rear portals, side rails with a middle post carrying the trunnion boss (the
            future mount interface), a rear cross beam carrying the rear spine bearing; bronze front bearing ring round
            the cage's front disc.  The windows show the bolts working (and save weight).
  feed      a three-slot feeder sprocket top left, geared to the rotor (7/3 turns per rotor turn: one round per barrel),
            big rounds in its slots, a guide roller where the ground belt comes in over the left rail.
  misc      spent-case trough under the cage, warning lamp on the front portal (jam / forced cooling).
Everything stays inside the 3x3 cross-section except the 0.07 lamp lens and the input shaft stub at the back.

Run:  python -X utf8 art/cbc_rotary_cannon_20261117/build_giant.py [--quick]    (CBC_JAR / CREATE_JAR as for build_rotary.py,
      only for the normal-size comparison picture).  Output: docs/ai/assets/cbc_rotary_cannon_20261117/giant/
"""
from pathlib import Path
import sys, json, copy, math, inspect, shutil
import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_rotary as R                 # noqa: E402  (shared toolkit: mesh helpers, painters, renderer, exporters, ammo box)

s = R.s
OUT = R.ROOT / 'docs/ai/assets/cbc_rotary_cannon_20261117/giant/prefab_v2'   # superseded by build_giant_kit.py (player-built); kept as library + look reference
GSIZE = 2048                             # atlas at 16 texels per block for a 3x3x13 machine
R.OUT = OUT
s.SIZE = GSIZE
R.ATLAS_SIZE = GSIZE
for _fn in ('render_fx', 'obj', 'check_uv'):     # these hard-code the 512 normal atlas
    exec(inspect.getsource(getattr(R, _fn)).replace('512', 'ATLAS_SIZE'), R.__dict__)

# ---------------------------------------------------------------- dimensions (blocks; bore axis along Z at x=0, y=AXG)
AXG = 1.5                                # 3x3 envelope: x -1.5..1.5, y 0..3
N = 2                                    # barrel segments, 3 blocks each
NB = 7                                   # barrels
RB = .85                                 # barrel circle radius
BA = .21                                 # barrel octagon apothem (bore 0.30 drawn on the muzzle ring face)
SPINE = .22
DISC = 1.12                              # cage front disc / clamp discs (14-gon)
GEAR = dict(n=28, pitch_r=1.12, root=1.02, tip=1.20, z=(1.50, 1.72))      # ring gear on the cage (module 0.08)
PIN = dict(n=7, pitch_r=.28, root=.18, tip=.36)                             # pinion, 4:1
PIN_C = (1.40 * math.cos(math.radians(-45)), 1.40 * math.sin(math.radians(-45)))   # pinion centre (rel. axis)
FEED_C = (-1.05, 1.05)                   # feeder sprocket centre (rel. axis)
FEED_RATIO = 7 / 3                       # sprocket turns per rotor turn (3 slots, 7 barrels)
BOLT = dict(half=.13, len=.90, front_battery=-1.33, travel=.45)
FIRE_POINT = (0.0, -RB)
ROUND = dict(half=.15, case=.72, tip=.22)   # big round: case 0.30 x 0.72 (+ 0.22 tip)
FEED_PITCH = .36
BREECH_Z = (-1.5, 2.5)

# ---------------------------------------------------------------- materials (new palette: black iron, bright steel, bronze)
GPAL = {'g_iron': ('#4a4741', '#736e64', '#2a2825'), 'g_steel': ('#8b9295', '#c6cbcd', '#585f63'),
        'g_bronze': ('#8f6b3b', '#c09858', '#5a4120'), 'g_barrel': ('#2e3338', '#4f575e', '#171a1d'),
        'g_bore': ('#2e3338', '#4f575e', '#07090a'), 'g_sleeve': ('#5f6468', '#8a8f93', '#393d40'),
        'g_bolt': ('#3e454b', '#68727a', '#23282c'), 'g_disc': ('#8b9295', '#c6cbcd', '#585f63'), 'g_plain': ('#7b8084', '#9a9fa3', '#5d6266')}
R.PAL.update(GPAL)
R.NOVAR = tuple(R.NOVAR) + ('g_barrel', 'g_bore', 'g_disc', 'g_plain')
_paint = R.paint


def gpaint(style, w, h, p):
    """New materials on top of the shared shading rules (lit lip above, contact dark below, details in pixels)."""
    name, _, var = style.partition(':')
    if name not in GPAL:
        return _paint(style, w, h, p)
    c, hi, lo = (R.px(x) for x in GPAL[name])
    contact = R.mix(lo, (0, 0, 0, 255), .38)
    if name == 'g_barrel':                 # long faces: dark edges, lit middle band, a machining ring every 1.5 blocks
        im = Image.new('RGBA', (w, h), c)
        cross, along = (w, h) if w <= h else (h, w)
        for y in range(h):
            for x in range(w):
                q, a = (x, y) if w <= h else (y, x)
                e = min(q, cross - 1 - q) / max(1, cross)
                col = R.mix(lo, c, min(1, e * 4)) if e < .25 else R.mix(c, hi, .45) if e > .4 else c
                if a % 24 in (0, 1) and along > 30:
                    col = contact if a % 24 == 0 else R.mix(c, hi, .3)
                im.putpixel((x, y), col)
        return im
    if name == 'g_bore':                   # muzzle ring face: steel rim, dark bore, lit lower rim
        im = Image.new('RGBA', (w, h), R.mix(R.px(GPAL['g_steel'][0]), c, .3))
        d = ImageDraw.Draw(im)
        m = max(1, min(w, h) // 5)
        d.ellipse((m, m, w - 1 - m, h - 1 - m), fill=contact)
        d.arc((m, m, w - 1 - m, h - 1 - m), 200, 340, fill=lo)
        return im
    if name == 'g_plain':                  # placeholder stand: flat, so it does not read as part of the design
        im = Image.new('RGBA', (w, h), c)
        ImageDraw.Draw(im).rectangle((0, 0, w - 1, h - 1), outline=lo)
        return im
    if name == 'g_disc':                   # disc / gear face (polygon cap; the tile spans its bounding box): bolt circle + hub
        im = Image.new('RGBA', (w, h), c)
        d = ImageDraw.Draw(im)
        cx, cy, r = (w - 1) / 2, (h - 1) / 2, min(w, h) / 2
        d.ellipse((cx - r * .30, cy - r * .30, cx + r * .30, cy + r * .30), outline=lo)
        d.arc((cx - r * .30 + 1, cy - r * .30 + 1, cx + r * .30 + 1, cy + r * .30 + 1), 200, 340, fill=hi)
        nb = max(6, int(2 * math.pi * r * .80 / 7))
        for k in range(nb):
            a = 2 * math.pi * k / nb
            x, y = int(round(cx + r * .80 * math.cos(a))), int(round(cy + r * .80 * math.sin(a)))
            d.point((x, y), fill=R.mix(c, hi, .7))
            d.point((x, y + 1), fill=contact)
        return im
    im = _paint(style, w, h, p)            # generic raised plate for the variant
    d = ImageDraw.Draw(im)
    base = im.getpixel((w // 2, h // 2))
    long_x = w >= h
    L, C = (w, h) if long_x else (h, w)

    def pt(a, b, col):                     # a along the long axis, b across
        if 0 <= a < L and 0 <= b < C:
            d.point((a, b) if long_x else (b, a), fill=col)
    if name == 'g_iron' and C >= 8 and L >= 10:          # riveted plate: rivet rows along both long edges
        for a in range(4, L - 3, 6):
            for b in (2, C - 4):
                pt(a, b, R.mix(base, hi, .7))
                pt(a, b + 1, contact)
    elif name in ('g_steel', 'g_bolt') and C >= 6:                    # machined: one sheen line a third of the way down
        for a in range(1, L - 1):
            pt(a, C // 3, R.mix(base, hi, .45))
    elif name == 'g_bronze' and C >= 6:                   # bushing: one groove (dark over light)
        for a in range(1, L - 1):
            pt(a, C // 2, contact)
            pt(a, C // 2 + 1, R.mix(base, hi, .5))
    elif name == 'g_sleeve' and C >= 6 and L >= 8:        # coupling sleeve: two bolt rings
        for a in (L // 4, 3 * L // 4):
            for b in range(2, C - 2, 3):
                pt(a, b, R.mix(base, hi, .6))
                pt(a + 1, b, contact)
    return im


s.paint = gpaint                         # the toolkit Atlas calls s.paint


# ---------------------------------------------------------------- mesh helpers (cross-section prisms along Z)
def P(x, y):
    return (x, AXG + y)


def ngon(n, r, cx=0., cy=0., phase=0.):
    return [P(cx + r * math.cos(phase + 2 * math.pi * k / n), cy + r * math.sin(phase + 2 * math.pi * k / n)) for k in range(n)]


def zprism(m, name, poly, z0, z1, g, style, cap=None):
    return R.prism(m, name, poly, [z0, z1], 2, g, style, cap or style)


def rect_at(theta, radius, half_r, half_t, cx=0., cy=0.):
    """Rectangle centred at polar (radius, theta) about (cx, cy), sides radial / tangential."""
    u = np.array([math.cos(theta), math.sin(theta)])
    v = np.array([-u[1], u[0]])
    c = np.array([cx, cy]) + u * radius
    return [P(*(c + a * u * half_r + b * v * half_t)) for a, b in [(-1, -1), (1, -1), (1, 1), (-1, 1)]]


def teeth(m, prefix, n, root, tip, cx, cy, z0, z1, g, phase_deg, style='g_steel'):
    for i in range(n):
        a = math.radians(phase_deg) + 2 * math.pi * i / n
        u = np.array([math.cos(a), math.sin(a)])
        v = np.array([-u[1], u[0]])
        c = np.array([cx, cy])
        pts = [c + u * root - v * .075, c + u * tip - v * .035, c + u * tip + v * .035, c + u * root + v * .075]
        zprism(m, f'{prefix}_{i}', [P(*q) for q in pts], z0, z1, g, style)


def annulus(m, prefix, n, r0, r1, z0, z1, g, style):
    for i in range(n):
        a0, a1 = 2 * math.pi * i / n, 2 * math.pi * (i + 1) / n
        pts = [(r0 * math.cos(a0), r0 * math.sin(a0)), (r1 * math.cos(a0), r1 * math.sin(a0)), (r1 * math.cos(a1), r1 * math.sin(a1)), (r0 * math.cos(a1), r0 * math.sin(a1))]
        zprism(m, f'{prefix}_{i}', [P(*q) for q in pts], z0, z1, g, style)


def xprism(m, name, r, n, x0, x1, g, style):
    """Polygon prism along X centred on the bore axis height at z = 0 (trunnion boss)."""
    poly = [(AXG + r * math.cos(math.pi / n + 2 * math.pi * k / n), r * math.sin(math.pi / n + 2 * math.pi * k / n)) for k in range(n)]
    return R.prism(m, name, poly, [x0, x1], 0, g, style, style)


def box(m, name, x0, y0, z0, x1, y1, z1, g, style, faces=None):
    return R.box(m, name, (x0, AXG + y0, z0), (x1, AXG + y1, z1), g, style, faces=faces)


def barrel_angles():
    return [-math.pi / 2 + 2 * math.pi * k / NB for k in range(NB)]      # barrel 0 at the bottom = firing position


# ---------------------------------------------------------------- model
def breech(m, gun):
    br = m.group('breech_module', gun, origin=(0, AXG, 0))
    # Frame: front / rear portals (posts + top / bottom beams), side rails, middle posts with trunnion bosses.
    for side, sx in (('l', -1), ('r', 1)):
        x0, x1 = sorted([sx * 1.36, sx * 1.5])
        box(m, f'frame_{side}_top_rail', x0, .55, -1.5, x1, .75, 2.3, br, 'g_iron')
        box(m, f'frame_{side}_bottom_rail', x0, -1.45, -1.5, x1, -1.25, 2.3, br, 'g_iron')
        box(m, f'frame_{side}_front_post', x0, -1.25, -1.5, x1, 1.45, -1.3, br, 'g_iron')
        box(m, f'frame_{side}_rear_post', x0, -1.25, 1.25, x1, 1.45, 1.45, br, 'g_iron')
        box(m, f'frame_{side}_mid_post', x0, -1.25, -.15, x1, .55, .15, br, 'g_iron')
        box(m, f'frame_{side}_beam_post', x0, -1.25, 1.95, x1, .55, 2.25, br, 'g_iron')
        b0, b1 = sorted([sx * 1.30, sx * 1.5])
        xprism(m, f'trunnion_boss_{side}', .28 / math.cos(math.pi / 8), 8, b0, b1, br, 'g_bronze')
    for end, (z0, z1) in (('front', (-1.5, -1.3)), ('rear', (1.25, 1.45))):
        box(m, f'portal_{end}_top', -1.36, 1.25, z0, 1.36, 1.45, z1, br, 'g_iron')
        box(m, f'portal_{end}_bottom', -1.36, -1.45, z0, 1.36, -1.25, z1, br, 'g_iron')
    annulus(m, 'front_bearing', 16, 1.15, 1.40, -1.5, -1.3, br, 'g_bronze')
    box(m, 'rear_beam', -1.36, -.18, 1.95, 1.36, .18, 2.25, br, 'g_iron')
    zprism(m, 'rear_bearing', ngon(12, .36), 1.72, 2.30, br, 'g_iron')
    zprism(m, 'rear_bearing_cap', ngon(12, .26), 2.30, 2.36, br, 'g_bronze')
    box(m, 'case_trough', -.35, -1.45, -1.3, .35, -1.2, 1.25, br, 'g_iron', faces={'down': 'hole'})
    # Drive: gearbox bottom right, pinion shaft out of its front face, power input + jam handwheel on its rear face.
    box(m, 'gearbox', .62, -1.45, 1.80, 1.36, -.50, 2.45, br, 'g_iron')
    zprism(m, 'pinion_shaft', ngon(8, .07, *PIN_C), 1.72, 1.80, br, 'g_steel')
    zprism(m, 'input_collar', ngon(8, .12, *PIN_C), 2.45, 2.50, br, 'g_bronze')
    box(m, 'input_shaft', PIN_C[0] - .08, PIN_C[1] - .08, 2.50, PIN_C[0] + .08, PIN_C[1] + .08, 2.65, br, 'g_steel')
    hw = m.group('handwheel', br, origin=(.80, AXG - .72, 2.47))
    zprism(m, 'handwheel_hub', ngon(8, .05, .80, -.72), 2.45, 2.52, hw, 'g_steel')
    zprism(m, 'handwheel_rim', ngon(8, .13, .80, -.72), 2.52, 2.55, hw, 'g_bronze')
    box(m, 'handwheel_knob', .80 + .07, -.72 - .02, 2.55, .80 + .11, -.72 + .02, 2.62, hw, 'g_iron')
    pin = m.group('pinion', br, origin=(PIN_C[0], AXG + PIN_C[1], 1.61))
    zprism(m, 'pinion_body', ngon(14, PIN['root'], *PIN_C), GEAR['z'][0], GEAR['z'][1], pin, 'g_steel', 'g_disc')
    teeth(m, 'pinion_tooth', PIN['n'], PIN['root'] - .01, PIN['tip'], *PIN_C, GEAR['z'][0] + .01, GEAR['z'][1] - .01, pin, 135)
    # Feed: end plates on the left top rail, sprocket with three big rounds, guide roller for the incoming belt.
    plate = [P(x, y) for x, y in [(-1.45, .75), (-1.0, .75), (-.78, .97), (-.78, 1.33), (-.90, 1.45), (-1.45, 1.45)]]
    zprism(m, 'feeder_plate_rear', plate, .46, .52, br, 'g_iron')
    zprism(m, 'feeder_plate_front', plate, -.62, -.56, br, 'g_iron')
    zprism(m, 'guide_roller', ngon(8, .07, -1.33, 1.33), -.56, .46, br, 'g_steel')
    sp = m.group('feeder_sprocket', br, origin=(FEED_C[0], AXG + FEED_C[1], 0))
    zprism(m, 'sprocket_shaft', ngon(8, .06, *FEED_C), -.56, .46, sp, 'g_steel')
    zprism(m, 'sprocket_plate_rear', ngon(6, .30, *FEED_C), -.54, -.50, sp, 'g_steel')
    zprism(m, 'sprocket_plate_front', ngon(6, .30, *FEED_C), .08, .12, sp, 'g_steel')
    for k in range(3):
        a = math.pi / 2 + 2 * math.pi * k / 3
        zprism(m, f'feed_round_{k}_case', rect_at(a, .21, ROUND['half'] - .02, ROUND['half'] - .02, *FEED_C), -.50, .22, sp, 'brass')
        c = np.array(FEED_C) + .21 * np.array([math.cos(a), math.sin(a)])
        tip = [(c[0] + dx, AXG + c[1] + dy, z) for z, r in [(.22, .12), (.44, .03)] for dx, dy in [(-r, -r), (r, -r), (r, r), (-r, r)]]
        R.vmesh(m, f'feed_round_{k}_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], sp, 'tip')
    # Warning lamp (jam / forced cooling) on the front portal.
    box(m, 'lamp_base', .95, 1.45, -1.48, 1.20, 1.48, -1.32, br, 'g_iron')
    box(m, 'lamp_lens', 1.00, 1.48, -1.45, 1.15, 1.57, -1.35, br, 'lamp')
    lit = m.group('lamp_glow', br, origin=(1.075, AXG + 1.525, -1.40))
    box(m, 'lamp_lit', .995, 1.475, -1.455, 1.155, 1.575, -1.345, lit, 'lamp_lit')
    # Rotating cage: front disc, tie rods, ring gear, spine, seven bolts.
    rot = m.group('rotor_breech', br, origin=(0, AXG, 0))
    zprism(m, 'cage_front_disc', ngon(14, DISC, 0, 0, math.pi / 14), -1.5, -1.35, rot, 'g_steel', 'g_disc')
    zprism(m, 'breech_spine', ngon(12, SPINE), -1.35, 1.50, rot, 'g_steel')
    zprism(m, 'gear_body', ngon(28, GEAR['root'], 0, 0, math.pi / 28), GEAR['z'][0], GEAR['z'][1], rot, 'g_steel', 'g_disc')
    teeth(m, 'gear_tooth', GEAR['n'], GEAR['root'] - .01, GEAR['tip'], 0, 0, GEAR['z'][0] + .01, GEAR['z'][1] - .01, rot, 0)
    for k, a in enumerate(barrel_angles()):
        mid = a + math.pi / NB
        zprism(m, f'tie_rod_{k}', ngon(8, .05, RB * math.cos(mid), RB * math.sin(mid)), -1.35, GEAR['z'][0], rot, 'g_steel')
        bg = m.group(f'bolt_{k}', rot, origin=(0, AXG, 0))
        zf = BOLT['front_battery'] + BOLT['travel']            # rest = mid stroke; the cam keys move it +-travel
        zprism(m, f'bolt_{k}_body', rect_at(a, RB, BOLT['half'], BOLT['half']), zf, zf + BOLT['len'], bg, 'g_bolt')
        zprism(m, f'bolt_{k}_roller', rect_at(a, RB + BOLT['half'] + .03, .03, .05), zf + .5, zf + .62, bg, 'g_bronze')
    return br


def segment(m, gun, i):
    zr, zf = -1.5 - 3 * i, -4.5 - 3 * i
    grp = m.group(f'barrel_module_{i}', gun, origin=(0, AXG, (zr + zf) / 2))
    rot = m.group(f'rotor_segment_{i}', grp, origin=(0, AXG, 0))
    for k, a in enumerate(barrel_angles()):
        c = (RB * math.cos(a), RB * math.sin(a))
        zprism(m, f'seg{i}_barrel_{k}', ngon(8, BA / math.cos(math.pi / 8), *c, a + math.pi / 8), zf, zr, rot, 'g_barrel')
        zprism(m, f'seg{i}_sleeve_{k}', ngon(8, .25 / math.cos(math.pi / 8), *c, a + math.pi / 8), zr - .55, zr, rot, 'g_sleeve')
    zprism(m, f'seg{i}_spine', ngon(12, SPINE), zf, zr, rot, 'g_steel')
    zprism(m, f'seg{i}_clamp', ngon(14, DISC, 0, 0, math.pi / 14), zf, zf + .18, rot, 'g_steel', 'g_disc')
    return grp


def muzzle(m, gun, n):
    zr, zf = -1.5 - 3 * n, -4.5 - 3 * n
    grp = m.group('muzzle_module', gun, origin=(0, AXG, (zr + zf) / 2))
    rot = m.group('rotor_muzzle', grp, origin=(0, AXG, 0))
    for k, a in enumerate(barrel_angles()):
        c = (RB * math.cos(a), RB * math.sin(a))
        zprism(m, f'muz_barrel_{k}', ngon(8, BA / math.cos(math.pi / 8), *c, a + math.pi / 8), zf + .18, zr, rot, 'g_barrel')
        zprism(m, f'muz_sleeve_{k}', ngon(8, .25 / math.cos(math.pi / 8), *c, a + math.pi / 8), zr - .55, zr, rot, 'g_sleeve')
        zprism(m, f'muz_ring_{k}', ngon(8, .26 / math.cos(math.pi / 8), *c, a + math.pi / 8), zf, zf + .18, rot, 'g_steel', 'g_bore')
    zprism(m, 'muz_spine', ngon(12, SPINE), zf + .40, zr, rot, 'g_steel')
    zprism(m, 'muz_clamp', ngon(14, DISC, 0, 0, math.pi / 14), zf + .55, zf + .73, rot, 'g_steel', 'g_disc')
    zprism(m, 'spine_nut', ngon(6, .30), zf + .22, zf + .40, rot, 'g_iron')
    return grp


def belt_link(m):
    """Ground-belt link: one big round + clip; round axis = local X (belt width), travel = local Z, centred."""
    g = m.group('belt_link')
    hb, L, T = ROUND['half'], ROUND['case'], ROUND['tip']
    R.box(m, 'blink_case', (-L / 2 - .05, -hb, -hb), (L / 2 - .05, hb, hb), g, 'brass')
    tip = [(xx, yy, zz) for xx, r in [(L / 2 - .05, hb - .02), (L / 2 - .05 + T, .03)] for yy, zz in [(-r, -r), (-r, r), (r, r), (r, -r)]]
    R.vmesh(m, 'blink_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], g, 'tip')
    R.box(m, 'blink_clip', (-.10, -hb - .03, -FEED_PITCH / 2 + .01), (.02, hb + .03, FEED_PITCH / 2 - .01), g, 'link')
    return g


def ammo_item(m):
    """Item: one big round with its link (item-local 0..1 block)."""
    g = m.group('giant_ammo')
    R.box(m, 'gammo_case', (.35, .26, .06), (.65, .56, .62), g, 'brass')
    R.box(m, 'gammo_rim', (.33, .24, .04), (.67, .58, .08), g, 'brass')
    tip = [(x, y, z) for z, r in [(.62, .15), (.92, .03)] for x, y in [(.5 - r, .41 - r), (.5 + r, .41 - r), (.5 + r, .41 + r), (.5 - r, .41 + r)]]
    R.vmesh(m, 'gammo_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], g, 'tip')
    R.box(m, 'gammo_link', (.30, .21, .26), (.70, .61, .36), g, 'link')
    return g


def model(n=N):
    m = s.Model()
    m.atlas = R.Atlas()
    gun = m.group('gun', origin=(0, AXG, 0))
    breech(m, gun)
    for i in range(n):
        segment(m, gun, i)
    muzzle(m, gun, n)
    belt_link(m)
    ammo_item(m)
    return m


# ---------------------------------------------------------------- animation
W_DEMO = 360.0                            # preview rotor speed (deg/s); the game draws its own speed


def rot_sign(d):
    """+1 if a rotation key of +a turns parts counter-clockwise (seen from +Z) in the toolkit rig."""
    a = s.rig.clip(d, '_sg', 1, {'rotor_breech': {'rotation': [(0, [0, 0, 30])]}})
    c = next(e for e in s.scene(d, a, 0) if e['name'] == 'bolt_0_body')['_points'].mean(0) / 16
    d['animations'].remove(a)
    ang = math.degrees(math.atan2(c[1] - AXG, c[0]))
    return 1 if abs(((ang + 60) + 180) % 360 - 180) < 1 else -1


def channels_for(angle, times, sign, crank=None):
    """Keys for every moving group from the rotor angle function (degrees of rotation key)."""
    rot = ['rotor_breech'] + [f'rotor_segment_{i}' for i in range(N)] + ['rotor_muzzle']
    ch = {r: {'rotation': [(float(t), [0, 0, angle(t)]) for t in times]} for r in rot}
    ch['pinion'] = {'rotation': [(float(t), [0, 0, -angle(t) * GEAR['n'] / PIN['n']]) for t in times]}
    ch['feeder_sprocket'] = {'rotation': [(float(t), [0, 0, -angle(t) * FEED_RATIO]) for t in times]}
    for k, a0 in enumerate(barrel_angles()):
        keys = []
        for t in times:
            th = a0 + math.radians(sign * angle(t))
            keys.append((float(t), [0, 0, BOLT['travel'] * math.sin(th) * 16]))   # -travel (forward) at the bottom
        ch[f'bolt_{k}'] = {'position': keys}
    if crank is not None:
        ch['handwheel'] = {'rotation': [(float(t), [0, 0, crank(t)]) for t in times]}
    return ch


def motion(d, demo_len=10.0):
    clip = s.rig.clip
    sign = rot_sign(d)
    hide = {'lamp_glow': {'scale': [(0, [.001] * 3)]}}
    turns = 3                                                          # 3 rotor turns = 12 pinion turns = 7 sprocket turns
    fire_len = turns * 360 / W_DEMO
    times = np.round(np.arange(0, fire_len + 1e-9, .02), 4)
    clip(d, 'fire', fire_len, {**channels_for(lambda t: W_DEMO * t, times, sign), **hide})['loop'] = 'loop'
    up = [(0, 1, 0, W_DEMO)]
    t1 = np.round(np.arange(0, 1 + 1e-9, .02), 4)
    clip(d, 'spin_up', 1, {**channels_for(lambda t: R.profile(t, up), t1, sign), **hide})
    # Demonstration: idle 0-1.5, spin up 1.5-2.5, fire 2.5-5.5, jam at 5.5 (stops short), handwheel turns the cage on to the
    # next barrel position while the lamp is lit (6.5-8.5), cool, idle.  The cage ends on a whole barrel step (360/7 deg),
    # where every part looks the same as at the start, so the GIF loops without a jump.
    phases = [(1.5, 2.5, 0, W_DEMO), (2.5, 5.5, W_DEMO, W_DEMO), (5.5, 5.75, W_DEMO, 0)]
    step = 360 / NB
    extra = (step - R.profile(10, phases) % step) % step
    phases.append((6.5, 8.5, extra / 2, extra / 2))
    td = np.round(np.arange(0, demo_len + 1e-9, .05), 3)
    angle = lambda t: R.profile(t, phases)
    crank = lambda t: -4.0 * (R.profile(t, phases) - R.profile(6.5, phases)) * (6.5 <= t)   # handwheel turns with the pinion train
    ch = channels_for(angle, td, sign, crank)
    ch['lamp_glow'] = {'scale': [(0, [.001] * 3), (5.49, [.001] * 3), (5.5, [1] * 3), (8.5, [1] * 3), (8.51, [.001] * 3), (10, [.001] * 3)]}
    a = clip(d, 'demonstration', demo_len, ch)
    a['loop'] = 'loop'
    return a


def heat_textures(atlas):
    base = np.array(atlas.image, dtype=float)
    out = {}
    for name, tint, gain in [('heat_warm', np.array([150, 52, 30]), .55), ('heat_hot', np.array([255, 120, 52]), .85)]:
        a = base.copy()
        for region in atlas.regions:
            if region['style'].split(':')[0] not in ('g_barrel', 'g_bore'):
                continue
            u, v, U, V = region['uv']
            block = a[v - 1:V + 1, u - 1:U + 1]
            lum = block[:, :, :3].mean(axis=2, keepdims=True) / 255
            block[:, :, :3] = block[:, :, :3] * (1 - gain) + tint * gain * (.55 + lum)
        out[name] = Image.fromarray(np.clip(a, 0, 255).astype('uint8'))
    return out


# ---------------------------------------------------------------- validation
def radial(points, cx=0., cy=0.):
    return np.hypot(points[:, 0] - cx, points[:, 1] - AXG - cy)


def validate(d, n):
    rep = {}
    sc = s.scene(d)
    rest = {e['name']: e for e in sc}
    pairs = []
    for side in 'lr':
        pairs += [(f'frame_{side}_{p}', f'frame_{side}_top_rail') for p in ('front_post', 'rear_post', 'mid_post', 'beam_post')]
        pairs += [(f'frame_{side}_{p}', f'frame_{side}_bottom_rail') for p in ('front_post', 'rear_post', 'mid_post', 'beam_post')]
        pairs += [(f'trunnion_boss_{side}', f'frame_{side}_mid_post'), ('portal_front_top', f'frame_{side}_front_post'),
                  ('portal_rear_top', f'frame_{side}_rear_post'), ('portal_front_bottom', f'frame_{side}_front_post'),
                  ('portal_rear_bottom', f'frame_{side}_rear_post'), ('rear_beam', f'frame_{side}_beam_post')]
    pairs += [('front_bearing_0', 'frame_r_front_post'), ('front_bearing_4', 'portal_front_top'), ('front_bearing_8', 'frame_l_front_post'),
              ('front_bearing_12', 'portal_front_bottom'), ('rear_bearing', 'rear_beam'), ('rear_bearing_cap', 'rear_bearing'),
              ('rear_bearing', 'gear_body'), ('case_trough', 'portal_front_bottom'), ('case_trough', 'portal_rear_bottom'),
              ('gearbox', 'frame_r_bottom_rail'), ('gearbox', 'frame_r_beam_post'), ('pinion_shaft', 'gearbox'), ('pinion_shaft', 'pinion_body'),
              ('input_collar', 'gearbox'), ('input_shaft', 'input_collar'), ('handwheel_hub', 'gearbox'), ('handwheel_rim', 'handwheel_hub'),
              ('handwheel_knob', 'handwheel_rim'), ('feeder_plate_rear', 'frame_l_top_rail'), ('feeder_plate_front', 'frame_l_top_rail'),
              ('guide_roller', 'feeder_plate_rear'), ('guide_roller', 'feeder_plate_front'), ('sprocket_shaft', 'feeder_plate_rear'),
              ('sprocket_shaft', 'feeder_plate_front'), ('sprocket_plate_rear', 'sprocket_shaft'), ('sprocket_plate_front', 'sprocket_shaft'),
              ('feed_round_0_case', 'sprocket_plate_rear'), ('feed_round_0_tip', 'feed_round_0_case'),
              ('lamp_base', 'portal_front_top'), ('lamp_lens', 'lamp_base'), ('breech_spine', 'cage_front_disc'), ('breech_spine', 'gear_body'),
              ('gear_tooth_0', 'gear_body'), ('pinion_tooth_0', 'pinion_body'), ('tie_rod_0', 'cage_front_disc'), ('tie_rod_0', 'gear_body'),
              ('seg0_barrel_0', 'cage_front_disc'), ('seg0_sleeve_0', 'cage_front_disc'), ('seg0_spine', 'cage_front_disc'),
              ('muz_clamp', 'muz_barrel_3'), ('muz_ring_0', 'muz_barrel_0'), ('spine_nut', 'muz_spine')]
    for i in range(n):
        pairs += [(f'seg{i}_clamp', f'seg{i}_barrel_2'), (f'seg{i}_sleeve_3', f'seg{i}_barrel_3'), (f'seg{i}_spine', f'seg{i}_clamp')]
        nxt = f'seg{i + 1}' if i + 1 < n else 'muz'
        pairs += [(f'seg{i}_barrel_4', f'{nxt}_barrel_4'), (f'seg{i}_clamp', f'{nxt}_sleeve_4')]
    bad = [p for p in pairs if not R.touching(R.aabb(rest[p[0]]), R.aabb(rest[p[1]]))]
    assert not bad, bad
    rep['contacts_checked'] = len(pairs)
    pts = np.concatenate([e['_points'] for e in sc]) / 16
    rep['bounds_blocks'] = [pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()]
    rep['size_blocks'] = (pts.max(0) - pts.min(0)).round(3).tolist()
    inner = np.concatenate([e['_points'] for e in sc if not e['name'].startswith(('lamp_', 'input_shaft'))]) / 16
    rep['inside_3x3'] = bool(abs(inner[:, 0]).max() <= 1.5 + 1e-6 and inner[:, 1].min() >= -1e-6 and inner[:, 1].max() <= 3 + 1e-6)
    assert rep['inside_3x3'], (inner.min(0), inner.max(0))
    # Rotor sweep vs fixed parts, slab by slab along the bore: fixed parts stay outside the radius the rotor sweeps there.
    groups = {g['name']: g for g in s.rig.groups(d['outliner'])}
    ids = lambda g: {c for x in s.rig.groups([g]) for c in x['children'] if isinstance(c, str)}
    moving = ids(groups['rotor_breech']) | {i for k in range(n) for i in ids(groups[f'rotor_segment_{k}'])} | ids(groups['rotor_muzzle'])
    spin = ids(groups['feeder_sprocket']) | ids(groups['pinion']) | ids(groups['handwheel'])
    rotor = [e for e in sc if e['uuid'] in moving]
    fixed = [e for e in sc if e['uuid'] not in moving and e['uuid'] not in spin]
    zr = np.array([[(e['_points'][:, 2] / 16).min(), (e['_points'][:, 2] / 16).max(), radial(e['_points'] / 16).max()] for e in rotor])
    worst = []
    for e in fixed:                                   # every sampled point vs the rotor parts whose z span strictly contains it
        p = R.edge_points(e)
        inside_z = (zr[None, :, 0] < p[:, 2:3] - 1e-3) & (zr[None, :, 1] > p[:, 2:3] + 1e-3)
        rmax = np.where(inside_z, zr[None, :, 2], 0).max(axis=1)
        gap = radial(p) - rmax
        j = int(np.argmin(np.where(rmax > 0, gap, np.inf)))
        if rmax[j] > 0:
            worst.append((float(gap[j]), e['name'], round(float(p[j, 2]), 2)))
    worst.sort()
    rep['rotor_to_fixed_min_gap_blocks'] = [round(float(worst[0][0]), 3), worst[0][1], worst[0][2]]
    assert worst[0][0] > .005, worst[:3]
    # Feeder sprocket sweep vs the rotor sweep where they share z (both turn): centre distance minus both radii.
    sp = [e for e in sc if e['uuid'] in ids(groups['feeder_sprocket'])]
    sp_r = max(radial(e['_points'] / 16, *FEED_C).max() for e in sp)
    zlo, zhi = min((e['_points'][:, 2] / 16).min() for e in sp), max((e['_points'][:, 2] / 16).max() for e in sp)
    cage_r = max(radial(e['_points'] / 16).max() for e in rotor if (e['_points'][:, 2] / 16).min() < zhi and (e['_points'][:, 2] / 16).max() > zlo)
    rep['feeder_to_rotor_gap_blocks'] = round(float(math.hypot(*FEED_C) - sp_r - cage_r), 3)
    assert rep['feeder_to_rotor_gap_blocks'] > 0
    cd = math.hypot(*PIN_C)
    rep['gear_mesh'] = {'centre_distance': round(cd, 4), 'pitch_radius_sum': GEAR['pitch_r'] + PIN['pitch_r'], 'ratio': GEAR['n'] / PIN['n'],
                        'tip_to_root_clearance': [round(cd - GEAR['tip'] - PIN['root'], 3), round(cd - PIN['tip'] - GEAR['root'], 3)]}
    assert abs(cd - GEAR['pitch_r'] - PIN['pitch_r']) < 1e-6 and min(rep['gear_mesh']['tip_to_root_clearance']) > 0
    # Loops, seams, bolt stroke, pinion teeth never inside gear teeth during the fire clip.
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    s0 = {e['name']: e['_points'] for e in s.scene(d, fire, 0)}
    s1 = {e['name']: e['_points'] for e in s.scene(d, fire, fire['length'])}
    moved = [k for k in s0 if not np.allclose(s0[k], s1[k], atol=2e-3)]
    assert not moved, moved[:5]
    demo = next(a for a in d['animations'] if a['name'] == 'demonstration')
    a0 = np.sort(np.concatenate([e['_points'] for e in s.scene(d, demo, 0) if e['name'] != 'lamp_lit']).round(1), axis=0)
    a1 = np.sort(np.concatenate([e['_points'] for e in s.scene(d, demo, demo['length']) if e['name'] != 'lamp_lit']).round(1), axis=0)
    rep['demo_loop_visual_max_offset_px'] = round(float(np.abs(a0 - a1).max()), 3)
    worst_seam, stroke, mesh_hits = 0.0, [], 0
    for t in np.linspace(0, fire['length'], 109):
        st = {e['name']: e for e in s.scene(d, fire, t)}
        for k in range(NB):
            chain = [f'seg{i}_barrel_{k}' for i in range(n)] + [f'muz_barrel_{k}']
            for a_, b_ in zip(chain, chain[1:]):
                pa = st[a_]['_points'][np.argsort(st[a_]['_points'][:, 2])[:8]]
                pb = st[b_]['_points'][np.argsort(st[b_]['_points'][:, 2])[-8:]]
                worst_seam = max(worst_seam, float(np.abs(np.sort(pa[:, :2], axis=0) - np.sort(pb[:, :2], axis=0)).max()) / 16)
            b = st[f'bolt_{k}_body']['_points'] / 16
            ang = math.degrees(math.atan2(b[:, 1].mean() - AXG, b[:, 0].mean()))
            stroke.append((ang, float(b[:, 2].min())))
        for j in range(PIN['n']):
            c = st[f'pinion_tooth_{j}']['_points'].mean(0)
            for i in range(GEAR['n']):
                g = st[f'gear_tooth_{i}']['_points']
                if np.linalg.norm(g.mean(0) - c) < .12 * 16:
                    mesh_hits += 1
    rep['barrel_seam_max_offset_blocks'] = round(worst_seam, 5)
    assert worst_seam < 1e-3, worst_seam
    bottom = [z for a, z in stroke if abs(((a + 90) + 180) % 360 - 180) < 4]
    top = [z for a, z in stroke if abs(((a - 90) + 180) % 360 - 180) < 4]
    rep['bolt_front_z_at_bottom_and_top'] = [round(min(bottom), 3), round(max(top), 3)]
    assert abs(min(bottom) - BOLT['front_battery']) < .01, bottom[:3]
    rep['pinion_gear_tooth_centre_collisions'] = mesh_hits
    assert mesh_hits == 0
    rep['parts'] = len(sc)
    rep['clips'] = [a['name'] for a in d['animations']]
    return rep


# ---------------------------------------------------------------- big outlet on the ammo box (2x2 box tops), kept from round 1
QUAD = {'nw': (0, 0), 'ne': (1, 0), 'sw': (0, 1), 'se': (1, 1)}


def port_big_scene(m, corner):
    u0, v0, _, _ = m.atlas.tile('crate_port', 32, 32)
    res = []
    for q, (qx, qz) in QUAD.items():
        x, y, z = corner[0] + qx, corner[1], corner[2] + qz
        lo, hi = np.array([x, y, z]) * 16, np.array([x + 1, y + R.OVER * 1.5, z + 1]) * 16
        pts = np.array([[lo[0], lo[1], lo[2]], [hi[0], lo[1], lo[2]], [hi[0], hi[1], lo[2]], [lo[0], hi[1], lo[2]],
                        [lo[0], lo[1], hi[2]], [hi[0], lo[1], hi[2]], [hi[0], hi[1], hi[2]], [lo[0], hi[1], hi[2]]], float)
        res.append(dict(name=f'crate_port_big_{q}', _points=pts, faces={'up': [u0 + 16 * qx, v0 + 16 * qz, u0 + 16 * qx + 16, v0 + 16 * qz + 16]},
                        group='visual', face_indices={'up': s.core.FACES['up']}))
    return res


def export_port_big_json(m):
    root = OUT / 'game_json'
    tex_dir, mod_dir = root / 'textures/block/rotary_ammo_box', root / 'models/block/rotary_ammo_box'
    tex_dir.mkdir(parents=True, exist_ok=True)
    mod_dir.mkdir(parents=True, exist_ok=True)
    u, v, _, _ = m.atlas.tile('crate_port', 32, 32)
    m.atlas.image.crop((u, v, u + 32, v + 32)).save(tex_dir / 'port_big.png')
    lines = []
    for q, (qx, qz) in QUAD.items():
        model_ = {'textures': {'particle': 'radaraddon:block/rotary_ammo_box/side', 'port_big': 'radaraddon:block/rotary_ammo_box/port_big'},
                  'render_type': 'minecraft:cutout',
                  'elements': [{'from': [0, 16, 0], 'to': [16, 16 + round(R.OVER * 1.5 * 16, 4), 16],
                                'faces': {'up': {'uv': [8 * qx, 8 * qz, 8 * qx + 8, 8 * qz + 8], 'texture': '#port_big', 'cullface': 'up'}}}]}
        (mod_dir / f'port_big_{q}.json').write_text(json.dumps(model_, indent=1), encoding='utf-8')
        lines.append({'when': {'up': 'false', 'big_port': q}, 'apply': {'model': f'radaraddon:block/rotary_ammo_box/port_big_{q}'}})
    (root / 'blockstate_multipart_additions.json').write_text(json.dumps({
        'note': 'PROPOSAL, art only: append these entries to blockstates/rotary_ammo_box.json multipart and add property big_port '
                '(none/nw/ne/sw/se). The game picks a 2x2 of exposed tops in the group nearest the giant gun and sets the four quarters.',
        'multipart_additions': lines}, ensure_ascii=False, indent=1), encoding='utf-8')
    return len(lines)


# ---------------------------------------------------------------- exports
def export(m, full, d):
    groups = {g['name']: g for g in s.rig.groups(d['outliner'])}
    ids_of = lambda grp: {c for g in s.rig.groups([grp]) for c in g['children'] if isinstance(c, str)}
    moving = {'breech_module': ['rotor_breech', 'pinion', 'feeder_sprocket', 'handwheel', 'lamp_glow'],
              'barrel_module_0': ['rotor_segment_0'], 'muzzle_module': ['rotor_muzzle']}
    dy = -(AXG - 1.5)
    deltas = {'breech_module': [1.5, dy, -BREECH_Z[0]], 'barrel_module_0': [1.5, dy, 4.5], 'muzzle_module': [1.5, dy, 4.5 + 3 * N]}
    files = {'breech_module': 'breech', 'barrel_module_0': 'barrel', 'muzzle_module': 'muzzle'}
    layout, tex = {}, 'giant_rotary_cannon'
    for gname, short in files.items():
        all_ids, mov_ids = ids_of(groups[gname]), set()
        for mv in moving[gname]:
            sub = R.subset(d, lambda e, ids=ids_of(groups[mv]): e['uuid'] in ids)
            sub['animations'] = []
            R.obj(R.translated(sub, deltas[gname]), f'giant_{short}_{mv}', tex)
            mov_ids |= ids_of(groups[mv])
            pivot = (np.array(groups[mv]['origin']) / 16 + deltas[gname]).round(5).tolist()
            layout.setdefault(short, {}).setdefault('moving', {})[mv] = {'obj': f'giant_{short}_{mv}.obj', 'pivot_module_local': pivot}
        if gname == 'breech_module':
            layout[short]['bolts'] = (f'{NB} bolt_k groups are inside rotor_breech and also slide along Z by '
                                      f'{BOLT["travel"]} x sin(angular position): fully forward at the bottom (firing) position')
        static = R.translated(R.subset(d, lambda e: e['uuid'] in all_ids - mov_ids), deltas[gname])
        if static['elements']:
            R.obj(static, f'giant_{short}_static', tex)
            layout[short]['static'] = f'giant_{short}_static.obj'
        whole = R.translated(R.subset(d, lambda e: e['uuid'] in all_ids and e['name'] != 'lamp_lit'), deltas[gname])
        p = np.concatenate([e['_points'] for e in s.scene(whole)]) / 16
        layout[short].update({'translation_blocks': deltas[gname], 'bounds_module_local': [p.min(0).round(3).tolist(), p.max(0).round(3).tolist()],
                              'parts': len(whole['elements'])})
    for root, name in [('giant_ammo', 'giant_ammo_item'), ('belt_link', 'giant_belt_link')]:
        part = R.only(full, (root,))
        R.obj(part, name, tex)
        R.save(m, part, name)
    n_port = export_port_big_json(m)
    (OUT / 'giant_modular_layout.json').write_text(json.dumps({
        'status': 'ART ONLY (ROT-2a, second direction). No mount, registration, assembly, feed, firing or heat in the game yet.',
        'design': 'exposed-machinery heavy-industrial, independent of ROT-1 (user 11-17)',
        'axis': 'forward -Z; bore axis through the centre of the 3x3 cross-section',
        'chain_rear_to_front': ['breech (frame, cage, drive, feeder; 3x3x4)', 'barrel segment x N (3x3x3, repeatable)', 'muzzle (3x3x3)'],
        'module_local': 'each OBJ is in its own module frame (x 0..3, y 0..3, z 0..length), bore axis at x=y=1.5',
        'rotor': f'{NB} barrels; every rotor_* part turns together about the bore axis; visually periodic every {360 / NB:.3f} deg',
        'drive': f'ring gear {GEAR["n"]} teeth on the cage, pinion {PIN["n"]} teeth bottom right (pinion angle = -{GEAR["n"] / PIN["n"]:g} x rotor)',
        'feeder': f'3-slot sprocket top left, angle = -{FEED_RATIO:.4f} x rotor (one round per barrel)',
        'fire_point': {'offset_from_bore_axis_blocks': list(FIRE_POINT), 'muzzle_module_local_front': [1.5 + FIRE_POINT[0], 1.5 + FIRE_POINT[1], 0.0]},
        'ammo': {'round': f'case {2 * ROUND["half"]:.2f} x {ROUND["case"]:.2f} (+{ROUND["tip"]:.2f} tip); item giant_ammo_item.obj',
                 'ground_belt_link': f'giant_belt_link.obj (round axis = local X, travel = local Z, centred), pitch {FEED_PITCH}',
                 'belt_entry': 'over the guide roller at the top left of the breech (rel. axis x -1.33, y +1.33), rounds lying along Z',
                 'ammo_box': f'same rotary_ammo_box block; a 2x2 big outlet ({n_port} quarter models in game_json/)'},
        'mount': 'not modelled this round; trunnion bosses on both side frames (rel. axis y 0, z 0) are the interface',
        'modules': layout,
        'textures': {'base': 'giant_rotary_cannon.png (2048, 16 texels/block)', 'heat_warm': 'giant_rotary_cannon_heat_warm.png',
                     'heat_hot': 'giant_rotary_cannon_heat_hot.png', 'emissive': 'giant_rotary_cannon_emissive.png (lamp only)'}},
        ensure_ascii=False, indent=2), encoding='utf-8')


# ---------------------------------------------------------------- previews
LIFT = 2.0                                # previews: gun raised as if on a 2-block mount (mount not modelled)


def bg_of(im):
    w, h = im.size
    yy = np.arange(h)[:, None]
    g = np.stack([220 - (12 * yy // h), 227 - (12 * yy // h), 230 - (12 * yy // h)], axis=-1) + np.zeros((1, w, 1), int)
    return g.astype('uint8')


def composite(images):
    base = np.asarray(images[0].convert('RGB')).copy()
    bg = bg_of(images[0])
    for im in images[1:]:
        a = np.asarray(im.convert('RGB'))
        fg = np.any(a != bg, axis=-1)
        base[fg] = a[fg]
    return Image.fromarray(base)


def placeholder(m, lo, hi, name, style='g_plain'):
    u, v, U, V = m.atlas.tile(style if style == 'g_plain' else style + ':side', 16, 16)
    lo, hi = np.array(lo) * 16, np.array(hi) * 16
    pts = np.array([[lo[0], lo[1], lo[2]], [hi[0], lo[1], lo[2]], [hi[0], hi[1], lo[2]], [lo[0], hi[1], lo[2]],
                    [lo[0], lo[1], hi[2]], [hi[0], lo[1], hi[2]], [hi[0], hi[1], hi[2]], [lo[0], hi[1], hi[2]]], float)
    return dict(name=name, _points=pts, faces={f: [u, v, U, V] for f in R.DIRS}, group='visual', face_indices=dict(s.core.FACES))


def mannequin(m, x, z):
    return [placeholder(m, (x - .3, 0, z - .15), (x + .3, .75, z + .15), 'ref_legs'),
            placeholder(m, (x - .3, .75, z - .15), (x + .3, 1.4, z + .15), 'ref_body'),
            placeholder(m, (x - .25, 1.4, z - .25), (x + .25, 1.8, z + .25), 'ref_head')]


def previews(m, full, d, heat, quick):
    tex = m.atlas.image
    gun = R.translated(d, [0, LIFT, 0])
    stand = [placeholder(m, (-1.5, 0, -1.5), (1.5, LIFT, 1.45), 'stand_placeholder')]
    R.caption(R.render(gun, tex, [1, .55, -1.2], (1400, 900), extra=stand), '巨型转管机炮 · 外露机械重工业式（第二方向）',
              '3×3 截面 · 7 管 · 开放式铆接钢架：看得见 7 个闭锁机往复、大齿圈 + 小齿轮驱动、左上拨弹轮 · 灰色立柱只是占位，炮座下一轮再做').save(OUT / 'preview.png')
    R.caption(R.render(gun, tex, [-.9, .75, .9], (1400, 900), extra=stand), '后上方：传动与供弹',
              '28 齿大齿圈（转子后端）← 7 齿小齿轮 ← 齿轮箱 ← 动力输入轴；箱后手轮用于卡壳时手动盘车；左上拨弹轮与转子联动').save(OUT / 'preview_drive.png')
    sheet = Image.new('RGB', (1600, 1320))
    for i, (view, title, sub) in enumerate([([0, .001, -1], '正面', '7 管 + 管口加强环 + 主轴螺母'), ([1, .001, 0], '右侧', '侧窗里的闭锁机 · 耳轴座 · 齿轮箱'),
                                             ([-1, .001, 0], '左侧', '拨弹轮与导辊 · 侧窗 · 抛壳槽'), ([.001, 1, .0005], '顶视', '顶部开口看到转子笼与闭锁机')]):
        sheet.paste(R.caption(R.render(d, tex, view, (800, 580)), title, sub), ((i % 2) * 800, (i // 2) * 660))
    sheet.save(OUT / 'multiview.png')
    br = R.subset(d, lambda e: not e['name'].startswith(('seg', 'muz', 'spine_nut')) and e['name'] != 'lamp_lit')
    R.caption(R.render(br, tex, [.9, .8, -.7], (1200, 800)), '机匣（去掉炮管看内部）',
              '转子笼：前盘 + 7 根拉杆 + 大齿圈；7 个闭锁机在笼里沿炮轴往复（底部击发位最靠前）；前盘外圈是青铜轴承环').save(OUT / 'breech_detail.png')
    row = Image.new('RGB', (1800, 520))
    for i, (h, title) in enumerate([(0, '冷'), (.5, '连射发热'), (1, '过热卡壳')]):
        im = R.render_fx(d, tex, [1, .55, -1.1], (600, 440), heat=h, hot_image=heat['heat_hot'])
        row.paste(R.caption(im, title, '只有炮管与管口换色'), (i * 600, 0))
    row.save(OUT / 'heat_states.png')
    # Feed: box group with the 2x2 big outlet, belt over the guide roller (same curve rule as ROT-1).
    boxes = [(x, y, z) for x in (-7, -6, -5) for y in (0, 1) for z in (-1, 0)]
    crates = R.crate_scene(m, boxes, (99, 99, 99)) + port_big_scene(m, (-6, 2, -1))
    p0 = np.array([-5.0, 2.03, 0.0])
    p3 = np.array([-1.40, AXG + LIFT + 1.40, -.05])
    sc = s.scene(gun)
    pts, arc = R.belt_path(p0, p3, np.array([-.6, .8, 0.]), R.keepout(sc))
    belt = R.belt_boxes(s.scene(R.only(full, ('belt_link',))), R.belt_frames(pts, arc, 0.0, FEED_PITCH))
    R.caption(R.render(gun, tex, [-1.0, .55, -.75], (1400, 900), extra=crates + belt + stand), '大口径专用弹 · 同款弹药箱',
              '多方块弹药箱顶上 2×2 大出弹口 → 弹链（节距 0.36）→ 左上导辊 → 拨弹轮；弹壳 0.30 × 0.72').save(OUT / 'preview_feed.png')
    nm = R.model(R.N_DEFAULT)
    nd = R.translated(R.only(copy.deepcopy(nm.data('normal')), R.GUN_ROOTS), [5.0, 0, -1.0])
    ref = mannequin(m, 3.2, -1.0)
    allpts = np.concatenate([e['_points'] for e in s.scene(gun) + stand + ref + s.scene(nd)])
    view = [1, .35, -1.0]
    a = R.render(gun, tex, view, (1600, 760), extra=stand + ref, bounds=allpts)
    b = R.render(nd, nm.atlas.image, view, (1600, 760), bounds=allpts)
    R.caption(composite([a, b]), '尺寸对比', '左前：普通版在 CBC 炮座上 · 中：1.8 格高的人形参照 · 右后：巨型版（3×3 截面，约 13 格长，灰色立柱只是占位）').save(OUT / 'scale_comparison.png')
    items = Image.new('RGB', (1280, 560))
    items.paste(R.caption(R.render(R.only(full, ('giant_ammo',)), tex, [1, .8, -1.1], (640, 480)), '大口径专用弹（物品）', '一发弹 + 链节'), (0, 0))
    items.paste(R.caption(R.render(R.only(full, ('belt_link',)), tex, [1, .8, -1.1], (640, 480)), '弹链节（地面弹链用）', '弹壳 0.30 × 0.72 格，节距 0.36'), (640, 0))
    items.save(OUT / 'ammo_item_and_link.png')
    R.caption(R.render(crates, tex, [1, .8, -1.1], (1000, 700)), '弹药箱 · 2×2 大出弹口', '同一个多方块弹药箱；巨型炮用顶上 2×2 的大出弹口（4 块各画四分之一）').save(OUT / 'ammo_box_big_port.png')
    if quick:
        return
    demo = next(x for x in d['animations'] if x['name'] == 'demonstration')
    times = np.arange(0, 10, .1)
    bounds = np.concatenate([e['_points'] for e in s.scene(d)])
    frames = []
    for t in times:
        state = '待机' if t < 1.5 else '预转' if t < 2.5 else '射击：闭锁机往复、齿轮带转、拨弹轮送弹、炮管发热' if t < 5.5 else '卡壳：转管停住、警示灯亮，手轮盘车到下一管位' if t < 8.5 else '冷却复位'
        im = R.render_fx(d, tex, [.85, .62, -.9], (1000, 640), demo, t, bounds=bounds, heat=R.heat_at(t), hot_image=heat['heat_hot'])
        frames.append(R.caption(im, '巨型转管机炮 · 动作演示', state))
    frames[0].save(OUT / 'animation.gif', save_all=True, append_images=frames[1:], duration=100, loop=0, optimize=True)
    contact = Image.new('RGB', (1500, 720))
    for i, k in enumerate([5, 20, 30, 45, 70, 92]):
        contact.paste(frames[k].resize((500, 360)), ((i % 3) * 500, (i // 3) * 360))
    contact.save(OUT / 'animation_contact_sheet.png')


def main():
    if OUT.exists():                                     # round-1 (scaled ROT-1) outputs are replaced; its picture is kept once
        for p in OUT.iterdir():
            if p.name != 'README_CN.md':
                shutil.rmtree(p) if p.is_dir() else p.unlink()
    OUT.mkdir(parents=True, exist_ok=True)
    quick = '--quick' in sys.argv
    m = model()
    full = copy.deepcopy(m.data('giant_rotary_cannon'))
    d = R.only(full, ('gun',))
    motion(d)
    R.check_uv(d)
    report = validate(d, N)
    m.atlas.image.save(OUT / 'giant_rotary_cannon.png')
    heat = heat_textures(m.atlas)
    heat['heat_warm'].save(OUT / 'giant_rotary_cannon_heat_warm.png')
    heat['heat_hot'].save(OUT / 'giant_rotary_cannon_heat_hot.png')
    R.mask(m.atlas, ('lamp_lit',)).save(OUT / 'giant_rotary_cannon_emissive.png')
    R.save(m, d, 'giant_rotary_cannon')
    export(m, full, d)
    (OUT / 'validation.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False))
    previews(m, full, d, heat, quick)
    print('ASSETS', OUT)


if __name__ == '__main__':
    main()
