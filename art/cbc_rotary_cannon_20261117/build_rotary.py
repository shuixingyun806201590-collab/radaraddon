"""CBC heavy rotary cannon (ROT-1 art): GAU-8-style layout on the original CBC cannon mount.

Modules along the bore (forward -Z, one module = one CBC block):
  drum (closed end, behind the trunnion block) | receiver (trunnion block) | barrel segment x N | muzzle
Mounted coordinates: origin = cannon mount block bottom centre, pitch pivot (0, 2.5, 0) = carriage axle.
One block = 16 model units, ~16 texels per block on a 512 atlas, cuboids + a few closed hex/oct prisms.
Game art only: no real weapon dimensions. Reuses the shared art/phalanx_20261104 toolkit; the CBC import,
atlas, paint bands, OBJ export and subset/localize helpers follow the light-lance art builder (art/cbc-light-lance branch).
Run: python -X utf8 art/cbc_rotary_cannon_20261117/build_rotary.py [--quick]   (env CBC_JAR / CREATE_JAR for the reference jars)
"""
from pathlib import Path
import sys, os, json, copy, io, zipfile, hashlib, math
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / 'art/phalanx_20261104'))
sys.path.insert(0, str(ROOT / 'tools/ai'))
import build as s                      # phalanx toolkit: Model, Atlas, scene, render, rig, uvcoords
import structure_parts as parts       # mesh / prism helpers
from polygon_triangles import triangles

OUT = ROOT / 'docs/ai/assets/cbc_rotary_cannon_20261117'
s.SIZE = 512
AX = 2.5                               # bore axis height (mounted)
N_DEFAULT = 2                          # barrel segments in the default assembly
DRUM_END = float(os.environ.get('ROT_DRUM_END', '1.32'))   # drum rear face (mounted z); bounded by the 60 deg turntable clearance
BARREL_R, BARREL_HALF = .27, .10       # six barrels on a .27 circle, .20 square section
CBC_JAR = Path(os.environ.get('CBC_JAR', 'D:/5/libs/createbigcannons-5.8.3edited.jar'))
CREATE_JAR = Path(os.environ.get('CREATE_JAR', 'D:/5/libs/create-1.20.1-0.5.1.j.jar'))
SOURCES = {}
TEXTURES = {}
FONT = None
for f in ['C:/Windows/Fonts/msyh.ttc', '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc']:
    if Path(f).exists():
        FONT = f
        break

# ---------------------------------------------------------------- palette and pixel painting
# Same cold grey/navy family as the light lance (one weapon series); brass only on ammunition.
PAL = {'armor': ('#aab5c0', '#d5dce1', '#697987'), 'iron': ('#465461', '#70818d', '#283440'),
       'dark': ('#1c242e', '#3a4756', '#101820'), 'cast': ('#63717d', '#929fa8', '#37444f'),
       'steel': ('#8c9aa4', '#b3bec5', '#5d6b75'), 'pipe': ('#394958', '#55677a', '#24303c'),
       'dial': ('#b9c3c3', '#e2e5df', '#303b44'), 'drum': ('#4d5a63', '#6f7d86', '#2f3a43'),
       'motor': ('#56636e', '#83919b', '#2e3a45'), 'clamp': ('#7d8b95', '#a7b3ba', '#46535d'),
       'clamp_face': ('#7d8b95', '#a7b3ba', '#46535d'), 'barrel': ('#2b3743', '#46535f', '#151e27'),
       'bore': ('#2b3743', '#46535f', '#06090c'), 'hole': ('#0d1318', '#26313b', '#05080b'),
       'brass': ('#b08d45', '#d9b864', '#7a5f2c'), 'tip': ('#4a545c', '#727e86', '#2a3238'),
       'link': ('#2f3840', '#4c5862', '#1b2228'), 'lamp': ('#a8382c', '#e7765a', '#6d211b'),
       'lamp_lit': ('#ff6a3d', '#ffd0a8', '#d23a22'), 'hatch': ('#aab5c0', '#d5dce1', '#697987'),
       'tracer': ('#ffcf6e', '#fff4d2', '#ff9a3c'), 'flash': ('#ffe7a6', '#fffbe9', '#ffb35c'),
       'ammo': ('#4f5a3a', '#727e55', '#313823'), 'stencil': ('#4f5a3a', '#727e55', '#313823'),
       'crate_side': ('#5d6c46', '#7a8a5c', '#45512f'), 'crate_top': ('#66764d', '#85956a', '#4c5838'),
       'crate_bottom': ('#4a5636', '#5d6c46', '#3a442a'), 'crate_rim': ('#8c9aa4', '#c2ccd2', '#5d6b75'),
       'crate_port': ('#1b2229', '#5d6b75', '#0d1216'), 'crate_band': ('#454c15', '#6a7046', '#303509'),
       'crate_skid': ('#303509', '#50562a', '#282d06'), 'crate_bracket': ('#5c6037', '#6a7046', '#282d06')}


def px(c):
    return tuple(int(c[k:k + 2], 16) for k in (1, 3, 5)) + (255,)


def mix(a, b, t):
    return tuple(int(round(a[i] * (1 - t) + b[i] * t)) for i in range(3)) + (255,)


NOVAR = ('barrel', 'bore', 'brass', 'tip', 'link', 'lamp', 'lamp_lit', 'dial', 'tracer', 'flash', 'hole', 'stencil',
         'crate_side', 'crate_top', 'crate_bottom', 'crate_rim', 'crate_port', 'crate_band', 'crate_skid', 'crate_bracket')
PANELLED = ('cast', 'armor', 'hatch', 'ammo')


CRATE_STYLE = os.environ.get('ROT_CRATE_STYLE', 'J')
# Colours sampled from CBC's own autocannon ammo container (5.8.2 textures): warm olive steps + brass. Green/yellow only.
CP = {'d0': (40, 45, 6), 'd1': (48, 53, 9), 'd2': (55, 62, 13), 'd3': (64, 71, 22), 'd4': (69, 76, 21), 'm1': (80, 86, 42),
      'm2': (92, 96, 55), 'm3': (98, 102, 62), 'm4': (106, 112, 70), 'b0': (161, 122, 46), 'b1': (193, 149, 62), 'b2': (211, 172, 74),
      'b3': (234, 206, 103)}
RIM_PX = {'A': 2, 'B': 3, 'C': 3, 'D': 2, 'E': 2, 'F': 0, 'G': 0, 'H': 3, 'I': 2, 'J': 2}
J_BEAD = 'd4'                         # J frame outer edge = face colour: the edge keeps only its dark seam, no light line
NO_YELLOW = ('I', 'J')                # user 11-17: "尝试之前的方案然后去除黄线" (E / D without any yellow line)
NO_FRAME = ('F', 'G')                 # user 11-17: "主要是边框的线条，内部的线条还行"


def paint_crate_e(style, w, h, solid_frame=False, yellow=True):
    """E (user 11-17: D is "dirty, with meaningless lines"): every line must be a physical feature.
    Faces are ONE flat colour (MC face shading gives the volume); the only lines are the crate frame on exposed edges
    (lit top/left, shaded bottom/right), the yellow marking band round the top layer, and the belt outlet."""
    E = {'face': (92, 108, 54, 255), 'lid': (102, 119, 61, 255), 'under': (74, 87, 43, 255),
         'f_hi': (128, 146, 82, 255), 'f': (80, 95, 46, 255), 'f_lo': (60, 72, 34, 255),
         'y_hi': (232, 204, 98, 255), 'y': (214, 180, 72, 255), 'y_lo': (176, 144, 52, 255), 'hole': (34, 41, 20, 255)}
    if style == 'crate_side':
        return Image.new('RGBA', (w, h), E['face'])
    if style == 'crate_top':
        return Image.new('RGBA', (w, h), E['lid'])
    if style == 'crate_bottom':
        return Image.new('RGBA', (w, h), E['under'])
    im = Image.new('RGBA', (w, h), E['f'])
    d = ImageDraw.Draw(im)
    if style == 'crate_rim' and solid_frame:       # H: frame is a plain darker bar, no bevel lines at all
        pass
    elif style == 'crate_rim':                     # 2 px frame bar: light outer bead / dark outer edge
        d.line((0, 0, w - 1, 0), fill=E['f_hi'])
        d.line((0, 2, 0, h - 3), fill=E['f_hi'])
        d.line((0, h - 1, w - 1, h - 1), fill=E['f_lo'])
        d.line((w - 1, 2, w - 1, h - 3), fill=E['f_lo'])
    elif style == 'crate_band':                    # 2 px marking band: lit upper row, shaded lower row
        d.line((0, 0, w - 1, 0), fill=E['y_hi'])
        d.line((0, 1, w - 1, 1), fill=E['y_lo'])
    elif style == 'crate_port':
        im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        if yellow:
            d.rectangle((4, 4, w - 5, h - 5), fill=E['y'])
        else:                                      # same green frame as the crate edges: lit far lip, shaded near lip
            d.rectangle((4, 4, w - 5, h - 5), fill=E['f'])
            d.line((4, 4, w - 5, 4), fill=E['f_hi'])
            d.line((4, h - 5, w - 5, h - 5), fill=E['f_lo'])
        d.rectangle((5, 5, w - 6, h - 6), fill=E['hole'])
    return im


def paint_crate_d(style, w, h, P):
    """D (user 11-17 "主要是方块可组成多方块"): the GROUP reads as one big ammo crate. Faces are quiet and seamless;
    lid seam + yellow band (top layer), skid (bottom layer), frame (outer edges) and corner plates (outer corners) are
    multipart overlays that only appear at the group's boundary, so 1 block and 2x2x2 both look like a single crate."""
    im = Image.new('RGBA', (w, h), P['d4'])
    d = ImageDraw.Draw(im)
    L = lambda x0, y0, x1, y1, k: d.line((x0, y0, x1, y1), fill=P[k])
    if style == 'crate_side':
        for x in (3, 11):                                   # faint plank joints, period 8: same rhythm across blocks
            L(x, 0, x, h - 1, 'd2')
            L(x + 1, 0, x + 1, h - 1, 'm1')
    elif style == 'crate_top':
        im = Image.new('RGBA', (w, h), P['m1'])             # lid: one step lighter than the walls
        d = ImageDraw.Draw(im)
        for y in (3, 11):
            d.line((0, y, w - 1, y), fill=P['m3'])
            d.line((0, y + 1, w - 1, y + 1), fill=P['d4'])
    elif style == 'crate_bottom':
        im = Image.new('RGBA', (w, h), P['d1'])
    elif style == 'crate_rim':                              # 2 px frame: bead outside, shadow inside
        im = Image.new('RGBA', (w, h), P['m2'])
        d = ImageDraw.Draw(im)
        bead = J_BEAD if CRATE_STYLE == 'J' else 'm4'        # J: user 11-17 dislikes the bright line on the corner edges
        for i, k in enumerate([bead, 'd1']):
            L(i, 2, i, h - 3, k)
            L(0, i, w - 1, i, k)
        for i, k in enumerate(['d2', 'd0']):
            L(w - 2 + i, 2, w - 2 + i, h - 3, k)
            L(0, h - 2 + i, w - 1, h - 2 + i, k)
    elif style == 'crate_band':                             # rows 0-1 lid seam, rows 2-5 yellow band with its shadow
        im = Image.new('RGBA', (w, h), P['d4'])
        d = ImageDraw.Draw(im)
        for y, k in enumerate(['d0', 'm2', 'b3', 'b2', 'b0', 'd2']):
            L(0, y, w - 1, y, k)
    elif style == 'crate_skid':                             # bottom skid: lit top lip, dark body
        im = Image.new('RGBA', (w, h), P['d1'])
        d = ImageDraw.Draw(im)
        for y, k in enumerate(['m1', 'd2', 'd1']):
            L(0, y, w - 1, y, k)
    elif style == 'crate_bracket':                          # 4x4 corner plate with a rivet
        im = Image.new('RGBA', (w, h), P['m2'])
        d = ImageDraw.Draw(im)
        L(0, 0, w - 1, 0, 'm4')
        L(0, 0, 0, h - 1, 'm4')
        L(0, h - 1, w - 1, h - 1, 'd0')
        L(w - 1, 0, w - 1, h - 1, 'd0')
        d.rectangle((w // 2 - 1, h // 2 - 1, w // 2, h // 2), fill=P['m4'])
        d.point((w // 2, h // 2), fill=P['d1'])
    elif style == 'crate_port':
        im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        d.rectangle((3, 3, w - 4, h - 4), fill=P['b2'])
        L(3, 3, w - 4, 3, 'b3')
        L(3, h - 4, w - 4, h - 4, 'b0')
        d.rectangle((4, 4, w - 5, h - 5), fill=P['d0'])
        L(4, h - 5, w - 5, h - 5, 'd2')
    return im


def paint_crate(style, w, h, c, hi, lo, contact):
    """16x16 multi-block ammo box textures (user 11-17: army green + yellow only, shaded, not dirty, not ugly).
    Three directions after studying CBC's autocannon ammo container and Create's connected casings:
      A  CBC container look: flat olive fields, two recessed slots, thin 2 px frame, brass rounds in the port.
      B  Create casing look: bevelled frame with an inner shadow line, olive plank panel, one yellow band.
      C  Open-top ammo crate: B's frame and plain slotted sides, the whole lid is a tray of brass cartridge heads.
    Faces tile seamlessly; the frame strips (rim) are overlays on exposed edges only."""
    P = {k: v + (255,) for k, v in CP.items()}
    st = CRATE_STYLE
    im = Image.new('RGBA', (w, h), P['d4'])
    d = ImageDraw.Draw(im)
    L = lambda x0, y0, x1, y1, k: d.line((x0, y0, x1, y1), fill=P[k])

    def slots(rows):
        for y in rows:                                     # recessed slot: dark under the upper lip, lit lower lip
            L(0, y, w - 1, y, 'd0')
            L(0, y + 1, w - 1, y + 1, 'd1')
            L(0, y + 2, w - 1, y + 2, 'm1')

    def planks(vertical):
        for k in range(16):                                 # 4 px planks: lit edge, field, groove
            ph = k % 4
            col = 'm1' if ph == 0 else 'd1' if ph == 3 else ('d4' if (k // 4) % 2 else 'd3')
            if vertical:
                L(k, 0, k, h - 1, col)
            else:
                L(0, k, w - 1, k, col)

    def brass_tray():
        im2 = Image.new('RGBA', (w, h), P['d1'])
        d2 = ImageDraw.Draw(im2)
        for gy in range(0, 16, 4):                          # 4x4 grid of cartridge heads (primer centre), seamless period 4
            for gx in range(0, 16, 4):
                d2.rectangle((gx, gy, gx + 2, gy + 2), fill=P['b1'])
                d2.point((gx, gy), fill=P['b3'])
                d2.point((gx + 1, gy), fill=P['b2'])
                d2.point((gx, gy + 1), fill=P['b2'])
                d2.point((gx + 2, gy + 2), fill=P['b0'])
                d2.point((gx + 1, gy + 1), fill=P['b0'])
        return im2

    if st in ('D', 'F', 'J'):
        if st == 'J' and style == 'crate_port':
            return paint_crate_e(style, w, h, yellow=False)
        return paint_crate_d(style, w, h, P)
    if st in ('E', 'G', 'H', 'I'):
        return paint_crate_e(style, w, h, solid_frame=(st == 'H'), yellow=(st != 'I'))
    if style == 'crate_side':
        if st == 'B':
            planks(True)
            L(0, 7, w - 1, 7, 'b3')
            L(0, 8, w - 1, 8, 'b1')
            L(0, 9, w - 1, 9, 'd0')
        else:
            for x in range(0, 16, 8):                       # broad, quiet two-tone fields (CBC side)
                d.rectangle((x, 0, x + 3, h - 1), fill=P['d3'])
            slots((3, 11))
            if st == 'A':
                L(0, 7, w - 1, 7, 'b2')
                L(0, 8, w - 1, 8, 'b0')
    elif style == 'crate_top':
        if st == 'C':
            return brass_tray()
        if st == 'B':
            im = Image.new('RGBA', (w, h), P['d4'])
            d = ImageDraw.Draw(im)
            planks(False)
        else:
            im = Image.new('RGBA', (w, h), P['m3'])          # CBC lid top: lighter olive, two seams
            d = ImageDraw.Draw(im)
            for x0 in (4, 11):
                L(x0, 0, x0, h - 1, 'm4')
                L(x0 + 1, 0, x0 + 1, h - 1, 'm1')
    elif style == 'crate_bottom':
        im = Image.new('RGBA', (w, h), P['d1'])
    elif style == 'crate_rim':
        r = RIM_PX[st]
        im = Image.new('RGBA', (w, h), P['m2'])
        d = ImageDraw.Draw(im)
        if r == 2:                                          # A: thin CBC frame: light outer line, shadow inner line
            top, bot = ['m3', 'd1'], ['d1', 'd0']
        else:                                               # B/C: Create bevel: lit bevel, frame, inner shadow
            top, bot = ['m4', 'm2', 'd0'], ['d1', 'm1', 'd0']
        for i, k in enumerate(top):
            L(i, r, i, h - 1 - r, k)
            L(0, i, w - 1, i, k)
        for i, k in enumerate(bot):
            L(w - r + i, r, w - r + i, h - 1 - r, k)
            L(0, h - r + i, w - 1, h - r + i, k)
    elif style == 'crate_port':
        im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        d.rectangle((3, 3, w - 4, h - 4), fill=P['b2'])      # yellow lip ring around the outlet
        L(3, 3, w - 4, 3, 'b3')
        L(3, h - 4, w - 4, h - 4, 'b0')
        if st == 'A':                                       # brass rounds visible in the outlet (CBC "filled" top)
            d.rectangle((4, 4, w - 5, h - 5), fill=P['d0'])
            for gx in range(5, w - 6, 3):
                d.rectangle((gx, 5, gx + 1, h - 6), fill=P['b1'])
                d.point((gx, 5), fill=P['b3'])
        else:
            d.rectangle((4, 4, w - 5, h - 5), fill=P['d0'])
            L(4, h - 5, w - 5, h - 5, 'd2')
    return im


def paint(style, w, h, p):
    """Pixel shading per the shared modeling card (\"贴图的阴影与材质\"): material ramp, raised lip light above / contact dark
    below, recessed seams dark-over-light, sparse purposeful clusters. Face variants: ':up' lighter base, ':side' lip +
    contact band, ':down' darker. No baked sun shadow; MC directional face shading is applied by the game on top."""
    if style.startswith('cbc:'):
        return TEXTURES[style].resize((w, h), Image.Resampling.NEAREST)
    style, _, var = style.partition(':')
    c, hi, lo = (px(x) for x in PAL[style])
    contact = mix(lo, (0, 0, 0, 255), .38)
    base = mix(c, hi, .28) if var == 'up' else mix(c, lo, .50) if var == 'down' else c
    im = Image.new('RGBA', (w, h), base)
    d = ImageDraw.Draw(im)

    def line(a, b, col):
        d.line(a + b, fill=col)
    if style in ('tracer', 'flash', 'lamp_lit'):
        if min(w, h) >= 3:
            d.rectangle((1, 1, w - 2, h - 2), fill=hi)
        return im
    if style == 'barrel':
        # Broad bands across the narrow axis: darkest at the edges, a lit middle, block-scale patches; long faces keep
        # one darker contact line on one edge so neighbouring barrels separate.
        bands = [(10, 15, 21, 255), (21, 30, 39, 255), (36, 47, 58, 255), (58, 72, 85, 255)]
        cross = min(w, h)
        for y in range(h):
            for x in range(w):
                q = x if w <= h else y
                edge = min(q, cross - 1 - q)
                idx = min(3, int(edge / max(1, cross * .22)))
                along = y if w <= h else x
                if idx >= 2 and (along // 4) % 6 == 3:
                    idx -= 1
                im.putpixel((x, y), bands[idx])
        return im
    if style == 'bore':
        d.rectangle((0, 0, w - 1, h - 1), fill=mix(hi, c, .3))
        if min(w, h) >= 3:
            d.rectangle((1, 1, w - 2, h - 2), fill=contact)
            d.point((1, 1), fill=lo)
        return im
    if style == 'hole':
        d.rectangle((0, 0, w - 1, h - 1), fill=contact)
        line((0, 0), (w - 1, 0), lo)
        line((0, h - 1), (w - 1, h - 1), hi)
        return im
    if style == 'brass':
        line((0, 0), (w - 1, 0), hi)
        line((0, h - 1), (w - 1, h - 1), lo)
        if w > 4:
            line((w - 2, 0), (w - 2, h - 1), contact)      # extractor groove near the case head
        return im
    if style in ('tip', 'link'):
        if min(w, h) >= 2:
            line((0, 0), (w - 1, 0), hi)
            line((0, h - 1), (w - 1, h - 1), contact)
        return im
    if style == 'dial':
        d.rectangle((0, 0, w - 1, h - 1), outline=contact)
        for x, y in [(w // 2, 1), (1, h // 2), (w - 2, h // 2)]:
            d.point((x, y), fill=lo)
        d.point((w - 3, 2), fill=(168, 56, 44, 255))       # red "empty" mark
        return im
    if style == 'lamp':
        if min(w, h) >= 3:
            d.point((1, 1), fill=hi)
            line((1, h - 1), (w - 1, h - 1), lo)
        return im
    if style.startswith('crate_'):
        return paint_crate(style, w, h, c, hi, lo, contact)
    if style == 'stencil':
        # Olive plate with a yellow band and a short block of stencil marks (no real-world model names).
        y0 = max(1, h // 2 - 1)
        line((0, 0), (w - 1, 0), hi)
        line((0, h - 1), (w - 1, h - 1), contact)
        line((1, y0 - 2), (w - 2, y0 - 2), (196, 170, 64, 255))
        for k, x in enumerate(range(2, max(3, w - 3), 2)):
            if k % 4 != 3:
                d.point((x, y0), fill=(214, 190, 86, 255))
                if k % 2 == 0:
                    d.point((x, y0 + 1), fill=(214, 190, 86, 255))
        return im
    if min(w, h) < 3:
        return im
    if var == 'down':
        d.rectangle((0, 0, w - 1, h - 1), outline=contact)
        return im
    # Raised plate: light outer lip on the upper/left, dark return and a contact band at the lower edge.
    line((0, 0), (w - 1, 0), hi)
    line((0, 1), (0, h - 1), mix(base, hi, .55))
    line((w - 1, 1), (w - 1, h - 1), lo)
    line((1, h - 1), (w - 1, h - 1), contact)
    if h > 6:
        line((1, 1), (w - 2, 1), mix(base, hi, .35))
        line((1, h - 2), (w - 2, h - 2), lo)
    if var == 'up' and min(w, h) > 8:
        # Top surface: a recessed seam ring (dark far edge, light near edge) and corner bolts.
        d.line((2, 2, w - 3, 2), fill=lo)
        d.line((2, 2, 2, h - 3), fill=mix(base, lo, .6))
        d.line((3, h - 3, w - 3, h - 3), fill=mix(base, hi, .6))
        d.line((w - 3, 3, w - 3, h - 3), fill=mix(base, hi, .3))
    if var != 'up' and style in PANELLED and w >= 12 and h >= 12:
        # Recessed access panel: dark under the upper lip, light lower receiving edge; bolts in the corners.
        x0, y0, x1, y1 = 3, 3, w - 4, h - 4
        d.line((x0, y0, x1, y0), fill=contact)
        d.line((x0, y0 + 1, x0, y1), fill=lo)
        d.line((x0 + 1, y1, x1, y1), fill=mix(base, hi, .65))
        d.line((x1, y0 + 1, x1, y1 - 1), fill=mix(base, hi, .3))
        if w > 20 and h > 16:
            d.line((x0 + 2, y0 + 1, x0 + 5, y0 + 1), fill=lo)
    if style in PANELLED and min(w, h) > 7:
        for x, y in [(1, 2), (w - 2, 2), (1, h - 3), (w - 2, h - 3)]:
            d.point((x, y), fill=contact)
            d.point((x, y - 1), fill=hi)
    if style == 'drum' and w > 6:
        # Painted magazine shell: circumferential weld seams (dark seam, lit lower bead), quiet middle.
        for x in range(w // 3, w - 2, max(4, w // 3)):
            d.line((x, 1, x, h - 3), fill=contact)
            d.line((x + 1, 1, x + 1, h - 3), fill=mix(base, hi, .45))
    if style == 'motor' and min(w, h) > 4:
        for y in range(3, h - 3, 3):
            d.line((2, y, w - 3, y), fill=contact)
            d.line((2, y + 1, w - 3, y + 1), fill=mix(base, hi, .55))
    if style in ('clamp', 'clamp_face') and min(w, h) > 5:
        for x in range(2, w - 2, 5):
            d.point((x, h // 2), fill=contact)
            d.point((x, h // 2 - 1), fill=hi)
    if style == 'hatch' and min(w, h) > 6:
        d.rectangle((2, 2, w - 3, h - 3), outline=lo)
        d.line((3, 3, w - 4, 3), fill=contact)
    if style == 'ammo' and w > 10 and h > 8:
        # Sparse paint wear clusters at handles/edges only (positioned, not random).
        for x, y in [(2, h - 4), (3, h - 4), (w - 4, 3)]:
            d.point((x, y), fill=mix(base, hi, .5))
    return im

s.paint = paint


class Atlas(s.Atlas):
    def tile(self, style, w, h):
        if style.startswith('dial'):
            w, h = max(8, w), max(8, h)
        return super().tile(style, w, h)


# ---------------------------------------------------------------- CBC reference import (fixed, not our asset)
def cbc_json(z, name):
    raw = z.read(name)
    SOURCES[name] = hashlib.sha256(raw).hexdigest()
    d = json.loads(raw)
    if 'parent' in d and not d['parent'].startswith('minecraft:'):
        ns, path = d['parent'].split(':')
        parent = cbc_json(z, f'assets/{ns}/models/{path}.json')
        d['textures'] = {**parent.get('textures', {}), **d.get('textures', {})}
        d.setdefault('elements', parent.get('elements', []))
    return d


def import_cbc(m, z, path, group, y):
    d = cbc_json(z, path)
    for i, e in enumerate(d['elements']):
        name = 'cbc_' + Path(path).stem + '_' + str(i)
        lo = np.array(e['from']) / 16 + [-.5, y, -.5]
        hi = np.array(e['to']) / 16 + [-.5, y, -.5]
        cube = m.box(name, lo, hi, group, 'iron')
        faces = {}
        for face, info in e['faces'].items():
            tex = info['texture']
            while tex.startswith('#'):
                tex = d['textures'][tex[1:]]
            ns, rel = tex.split(':')
            tp = f'assets/{ns}/textures/{rel}.png'
            key = 'cbc:' + tp
            if key not in TEXTURES:
                if ns == 'create':
                    with zipfile.ZipFile(CREATE_JAR) as cz:
                        raw = cz.read(tp)
                else:
                    raw = z.read(tp)
                SOURCES[tp] = hashlib.sha256(raw).hexdigest()
                TEXTURES[key] = Image.open(io.BytesIO(raw)).convert('RGBA')
            im = TEXTURES[key]
            u, v, U, V = m.atlas.tile(key, *im.size)
            uv = info.get('uv', [0, 0, 16, 16])
            faces[face] = {'texture': 0, 'uv': [u + uv[0] / 16 * im.width, v + uv[1] / 16 * im.height,
                                                 u + uv[2] / 16 * im.width, v + uv[3] / 16 * im.height]}
            if info.get('rotation'):
                faces[face]['rotation'] = info['rotation']
        x, y0, z0 = lo * 16
        X, Y, Z = hi * 16
        cube['type'] = 'mesh'
        cube['origin'] = [0, 0, 0]
        cube['vertices'] = {str(k): list(q) for k, q in enumerate([(x, y0, z0), (X, y0, z0), (X, Y, z0), (x, Y, z0),
                                                                   (x, y0, Z), (X, y0, Z), (X, Y, Z), (x, Y, Z)])}
        mapped = {}
        for face, info in faces.items():
            keys = list(map(str, s.core.FACES[face]))
            uv = s.uvcoords({'faces': {face: info['uv']}}, face)
            shift = info.get('rotation', 0) // 90
            uv = uv[shift:] + uv[:shift]
            mapped[face] = {'vertices': keys, 'uv': dict(zip(keys, uv)), 'texture': 0}
        cube['faces'] = mapped


# ---------------------------------------------------------------- geometry
def polygon(n, r, cx, cy, phase):
    return [(cx + r * math.cos(phase + 2 * math.pi * k / n), cy + r * math.sin(phase + 2 * math.pi * k / n)) for k in range(n)]


def box(m, name, lo, hi, parent, style, rotation=(0, 0, 0), origin=None, faces=None):
    """m.box with per-face shading variants (up / side / down) unless the material is variant-free."""
    full = {}
    for key in ('north', 'south', 'east', 'west', 'up', 'down'):
        st = (faces or {}).get(key, style)
        if st.split(':')[0] in NOVAR or ':' in st:
            full[key] = st
        else:
            full[key] = st + (':up' if key == 'up' else ':down' if key == 'down' else ':side')
    return m.box(name, lo, hi, parent, style, rotation, origin, full)


def vmesh(m, name, vertices, polygons, parent, style, capstyle=None):
    """Closed mesh (structure_parts.mesh layout) with per-face variants by normal and texture v pointing down-slope,
    so a side face's upper edge is the lit lip and its lower edge the contact band."""
    import uuid as _uuid
    verts = {str(i): list(q) for i, q in enumerate(np.asarray(vertices) * 16)}
    center = np.mean(list(verts.values()), axis=0)
    faces = {}
    for i, keys in enumerate(polygons):
        keys = [str(k) for k in keys]
        pts = np.array([verts[k] for k in keys])
        normal = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        normal /= np.linalg.norm(normal)
        if np.dot(normal, pts.mean(0) - center) < 0:
            normal = -normal
            keys.reverse()
            pts = pts[::-1]
        if abs(normal[1]) > .9:
            u = np.array([1., 0, 0])
            u -= normal * np.dot(u, normal)
        else:
            u = np.cross([0, 1., 0], normal)
        u /= np.linalg.norm(u)
        v = np.cross(normal, u)
        if v[1] > 1e-6:
            v = -v
        xy = np.stack([(pts - pts[0]) @ u, (pts - pts[0]) @ v], axis=1)
        lo, sz = xy.min(0), xy.max(0) - xy.min(0)
        st = capstyle if capstyle and i < 2 else style
        if st.split(':')[0] not in NOVAR and ':' not in st:
            st += ':up' if normal[1] > .7 else ':down' if normal[1] < -.7 else ':side'
        x, y, X, Y = m.atlas.tile(st, *sz)
        uv = (xy - lo) * [(X - x) / max(sz[0], 1e-6), (Y - y) / max(sz[1], 1e-6)] + [x, y]
        faces[str(i)] = {'vertices': keys, 'uv': {k: uv[j].tolist() for j, k in enumerate(keys)}, 'texture': 0}
    ident = str(_uuid.uuid5(_uuid.NAMESPACE_URL, 'radaraddon:phalanx:20261104:' + name))
    e = dict(name=name, uuid=ident, type='mesh', origin=[0, 0, 0], rotation=[0, 0, 0], vertices=verts, faces=faces, visibility=True, export=True, color=0)
    m.elements.append(e)
    parent['children'].append(ident)
    return e


def prism(m, name, poly, span, axis, parent, style, capstyle=None):
    cross = [i for i in range(3) if i != axis]
    verts = []
    n = len(poly)
    for end in span:
        for q in poly:
            v = [0., 0., 0.]
            v[axis] = end
            for ax, value in zip(cross, q):
                v[ax] = value
            verts.append(v)
    polys = [list(reversed(range(n))), list(range(n, 2 * n))] + [[i, (i + 1) % n, (i + 1) % n + n, i + n] for i in range(n)]
    return vmesh(m, name, verts, polys, parent, style, capstyle)


def hexagon(m, name, r, z0, z1, parent, style='clamp', cap='clamp_face'):
    # Flat-topped hexagon (vertices at 0/60/...): barrels at 30+60k pass through the middle of each side.
    return prism(m, name, polygon(6, r, 0, AX, 0), [z0, z1], 2, parent, style, cap)


def octagon(m, name, apothem, z0, z1, parent, style, cap=None, cy=AX):
    r = apothem / math.cos(math.pi / 8)
    return prism(m, name, polygon(8, r, 0, cy, math.pi / 8), [z0, z1], 2, parent, style, cap)


def frustum8(m, name, a0, a1, z0, z1, parent, style, cap=None):
    # Octagonal frustum along Z (apothem a0 at z0 -> a1 at z1): a tapered drum end, closed caps.
    r0, r1 = a0 / math.cos(math.pi / 8), a1 / math.cos(math.pi / 8)
    ring0 = [(x, y, z0) for x, y in polygon(8, r0, 0, AX, math.pi / 8)]
    ring1 = [(x, y, z1) for x, y in polygon(8, r1, 0, AX, math.pi / 8)]
    polys = [list(reversed(range(8))), list(range(8, 16))] + [[i, (i + 1) % 8, (i + 1) % 8 + 8, i + 8] for i in range(8)]
    return vmesh(m, name, ring0 + ring1, polys, parent, style, cap)


def barrels(m, prefix, z0, z1, rotor, crown=False):
    # Six square barrels around the bore axis, each turned to face the axis (rotation about Z through the axis).
    for k in range(6):
        angle = 60 * k          # barrel centres face the middle of each hex flat
        e = box(m, f'{prefix}_barrel_{k}', (-BARREL_HALF, AX + BARREL_R - BARREL_HALF, z0), (BARREL_HALF, AX + BARREL_R + BARREL_HALF, z1),
                  rotor, 'barrel', rotation=(0, 0, angle), origin=(0, AX, (z0 + z1) / 2), faces={'north': 'bore', 'south': 'bore'} if crown else None)


def receiver(m, g):
    rec = m.group('receiver_module', g, origin=(0, AX, 0))
    # Trunnion block: encloses the original CBC carriage axle (x +-.75 drawn by CBC), stays inside the yoke arms (|x| < .5).
    box(m, 'receiver_case', (-.46, 2.04, -.38), (.46, 2.96, .50), rec, 'cast')
    box(m, 'receiver_lid', (-.47, 2.94, -.38), (.47, 3.03, .50), rec, 'armor')
    for side in [-1, 1]:
        x0, x1 = sorted([side * .46, side * .49])
        box(m, f'trunnion_cap_{side}', (x0, 2.34, -.17), (x1, 2.66, .17), rec, 'steel')
    octagon(m, 'rotor_bearing', .44, -.50, -.37, rec, 'steel', 'clamp_face')
    # Spent cases leave through a short downward chute under the bearing.
    box(m, 'eject_chute', (-.17, 1.98, -.36), (.17, 2.05, -.10), rec, 'iron', faces={'down': 'hole'})
    # Drive motor on top-right, geared into the rotor through a case on top of the bearing.
    box(m, 'drive_motor', (.08, 3.03, -.30), (.44, 3.31, .28), rec, 'motor', faces={'north': 'cast', 'south': 'cast'})
    box(m, 'motor_end_cap', (.10, 3.05, .28), (.42, 3.29, .34), rec, 'steel')
    box(m, 'gear_case', (.06, 2.82, -.50), (.42, 3.25, -.30), rec, 'cast')
    # Power: from the motor down the right flank into the right trunnion cap (FE arrives through the mount).
    box(m, 'power_conduit', (.46, 2.66, .06), (.49, 3.04, .14), rec, 'pipe')
    box(m, 'power_elbow', (.40, 3.00, .04), (.49, 3.08, .16), rec, 'pipe')
    # Feed: open-top chute on the left of the lid, from the drum conveyor housing into the feeder housing.
    box(m, 'feeder_housing', (-.48, 3.03, -.38), (-.07, 3.21, -.06), rec, 'cast')
    box(m, 'chute_floor', (-.46, 3.03, -.06), (-.10, 3.045, .50), rec, 'steel')
    for side, (x0, x1) in [('l', (-.48, -.46)), ('r', (-.10, -.08))]:
        box(m, f'chute_wall_{side}', (x0, 3.03, -.06), (x1, 3.17, .50), rec, 'steel')
    # Jam-clear lever (manual rotor release), between chute and motor.
    box(m, 'lever_base', (-.06, 3.03, .26), (.05, 3.07, .42), rec, 'steel')
    lever = m.group('clear_lever', rec, origin=(0, 3.07, .34))
    box(m, 'lever_arm', (-.025, 3.07, .32), (.025, 3.28, .36), lever, 'iron')
    box(m, 'lever_grip', (-.04, 3.26, .30), (.04, 3.32, .38), lever, 'dark')
    # Warning lamp on the motor end: lit while jammed / force-cooling.
    box(m, 'lamp_base', (.18, 3.31, .14), (.32, 3.34, .26), rec, 'steel')
    box(m, 'lamp_lens', (.21, 3.34, .17), (.29, 3.40, .23), rec, 'lamp')
    lit = m.group('lamp_glow', rec, origin=(.25, 3.37, .20))
    box(m, 'lamp_lit', (.205, 3.335, .165), (.295, 3.405, .235), lit, 'lamp_lit')
    # Rotating parts inside the receiver: front rotor flange (barrels start in the next block).
    rotor = m.group('rotor_receiver', rec, origin=(0, AX, 0))
    hexagon(m, 'rotor_flange', .47, -.54, -.47, rotor)
    # Linked rounds in the chute (moved by the feed clip); ends hide inside the drum housing and feeder housing.
    belt = m.group('feed_belt', rec, origin=(0, 3.10, 0))
    for i in range(BELT_ROUNDS):
        z = BELT_ZMIN + FEED_PITCH * (i + .5)
        name = f'round_{i:02d}'
        rg = m.group(name, belt, origin=(-.3, 3.10, z))
        box(m, name + '_case', (-.44, 3.05, z - .05), (-.18, 3.15, z + .05), rg, 'brass')
        tip = [(xx, yy, z + dz) for xx, ry in [(-.18, .05), (-.11, .014)] for yy, dz in [(3.10 - ry, -ry), (3.10 - ry, ry), (3.10 + ry, ry), (3.10 + ry, -ry)]]
        vmesh(m, name + '_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], rg, 'tip')
        box(m, name + '_link', (-.36, 3.04, z - .065), (-.31, 3.16, z + .065), rg, 'link')
    return rec


def drum(m, g):
    grp = m.group('drum_module', g, origin=(0, AX, 1.0))
    # Short drum: rear swing must clear the CBC turntable deck up to 60 deg elevation (see validation.json).
    e = DRUM_END
    cyl = e - .24
    octagon(m, 'drum_shell', .47, .55, cyl, grp, 'drum', 'cast')
    octagon(m, 'drum_front_ring', .48, .50, .56, grp, 'steel')
    # Tapered rear: keeps the bottom-rear corner above the CBC turntable deck at 60 deg elevation.
    frustum8(m, 'drum_rear_cone', .47, .27, cyl, e - .04, grp, 'drum', 'cast')
    octagon(m, 'drum_rear_ring', .28, e - .05, e, grp, 'steel', 'hatch')
    # Loading door (ammo goes in here), hinge on top, handle bar.
    box(m, 'loading_door', (-.18, 2.34, e), (.18, 2.66, e + .04), grp, 'hatch')
    box(m, 'door_hinge', (-.14, 2.66, e - .01), (.14, 2.72, e + .05), grp, 'steel')
    box(m, 'door_handle', (-.10, 2.42, e + .04), (.10, 2.48, e + .08), grp, 'dark')
    # Conveyor housing along the drum top: covers the hidden part of the belt up to the receiver chute.
    box(m, 'conveyor_housing', (-.48, 2.72, .50), (-.07, 3.21, cyl), grp, 'cast')
    box(m, 'conveyor_end_cap', (-.46, 2.74, cyl), (-.09, 3.17, cyl + .05), grp, 'steel')
    # Rounds-left gauge on the left flank; needle turns as the drum empties.
    gz = (.55 + cyl) / 2
    box(m, 'gauge_case', (-.49, 2.36, gz - .14), (-.46, 2.64, gz + .14), grp, 'steel')
    box(m, 'gauge_face', (-.495, 2.38, gz - .12), (-.49, 2.62, gz + .12), grp, 'dial')
    # Belt inlet on the lower left of the drum: the ground ammo box's belt enters here (mouth points down-left).
    box(m, 'belt_inlet', (-.49, 2.04, gz - .17), (-.30, 2.24, gz + .17), grp, 'cast')
    box(m, 'belt_inlet_lip', (-.495, 2.00, gz - .15), (-.31, 2.05, gz + .15), grp, 'steel', faces={'down': 'hole'})
    needle = m.group('gauge_needle', grp, origin=(-.497, 2.50, gz))
    box(m, 'needle', (-.499, 2.495, gz - .10), (-.496, 2.505, gz), needle, 'dark')
    return grp


def barrel_segment(m, g, i):
    lo, hi = -1.5 - i, -.5 - i
    grp = m.group(f'barrel_module_{i}', g, origin=(0, AX, (lo + hi) / 2))
    rotor = m.group(f'rotor_segment_{i}', grp, origin=(0, AX, 0))
    barrels(m, f'seg{i}', lo, hi, rotor)
    hexagon(m, f'seg{i}_clamp', .45, lo, lo + .09, rotor)
    return grp


def muzzle(m, g, n):
    lo, hi = -1.5 - n, -.5 - n
    grp = m.group('muzzle_module', g, origin=(0, AX, (lo + hi) / 2))
    rotor = m.group('rotor_muzzle', grp, origin=(0, AX, 0))
    barrels(m, 'muz', lo, hi, rotor, crown=True)
    hexagon(m, 'muzzle_clamp', .47, lo + .05, lo + .20, rotor)
    return grp


def model(n=N_DEFAULT):
    m = s.Model()
    m.atlas = Atlas()
    base = m.group('cbc_fixed_reference')
    yaw = m.group('yaw', origin=(0, AX, 0))
    pitch = m.group('pitch', yaw, origin=(0, AX, 0))
    with zipfile.ZipFile(CBC_JAR) as z:
        import_cbc(m, z, 'assets/createbigcannons/models/block/cannon_mount/cannon_mount.json', base, 0)
        import_cbc(m, z, 'assets/createbigcannons/models/block/cannon_mount/rotating_mount.json', yaw, 1)
        import_cbc(m, z, 'assets/createbigcannons/models/block/cannon_carriage/carriage_axle.json', pitch, 2)
    receiver(m, pitch)
    drum(m, pitch)
    for i in range(n):
        barrel_segment(m, pitch, i)
    muzzle(m, pitch, n)
    crate_tiles(m)
    belt_link_model(m)
    return m


CRATES = [(-3, 0, 1), (-2, 0, 1), (-3, 0, 2), (-2, 0, 2), (-3, 1, 2)]   # preview group (block min corners, mounted coords)
CRATE_PORT = (-2, 0, 1)              # the box of the group that feeds (top face exposed); chosen by the game
LINK_RANGE = 3                       # proposal: a box group links to a rotary cannon whose mount is within 3 blocks of any member


CRATE_STYLES = ('crate_side', 'crate_top', 'crate_bottom', 'crate_rim', 'crate_port', 'crate_band', 'crate_skid', 'crate_bracket')
OVER = .002                          # overlay lift above the face (game JSON: 0.032 units)
DIRS = {'north': (2, -1), 'south': (2, 1), 'west': (0, -1), 'east': (0, 1), 'down': (1, -1), 'up': (1, 1)}
# Face-relative side (as seen from outside, texture u right / v down) of each in-plane world direction.
FACE_SIDE = {'north': {'up': 'top', 'down': 'bottom', 'east': 'left', 'west': 'right'},
             'south': {'up': 'top', 'down': 'bottom', 'west': 'left', 'east': 'right'},
             'east': {'up': 'top', 'down': 'bottom', 'south': 'left', 'north': 'right'},
             'west': {'up': 'top', 'down': 'bottom', 'north': 'left', 'south': 'right'},
             'up': {'north': 'top', 'south': 'bottom', 'west': 'left', 'east': 'right'},
             'down': {'north': 'top', 'south': 'bottom', 'west': 'left', 'east': 'right'}}
PORT_EXIT = (.5, 1.03, .5)           # box-local: belt leaves the port straight up over the guide roller


def crate_parts():
    """Every multipart piece as (name, condition, from, to, face, texture, uv16). condition: dict of blockstate values."""
    r = RIM_PX[CRATE_STYLE]
    RIM = r / 16
    SIDE_UV = {'top': (0, 0, 16, r), 'bottom': (0, 16 - r, 16, 16), 'left': (0, r, r, 16 - r), 'right': (16 - r, r, 16, 16 - r)}
    out = [('core', {}, (0, 0, 0), (1, 1, 1), None, None, None)]
    for face, (ax, sg) in (DIRS.items() if CRATE_STYLE not in NO_FRAME else ()):
        for edge, side in FACE_SIDE[face].items():
            eax, esg = DIRS[edge]
            lo, hi = [0., 0., 0.], [1., 1., 1.]
            lo[ax], hi[ax] = (1., 1. + OVER) if sg > 0 else (-OVER, 0.)
            lo[eax], hi[eax] = (1 - RIM, 1.) if esg > 0 else (0., RIM)
            out.append((f'rim_{face}_{edge}', {face: 'false', edge: 'false'}, tuple(lo), tuple(hi), face, 'crate_rim', SIDE_UV[side]))
    if CRATE_STYLE in ('D', 'E', 'F', 'G', 'H', 'J'):
        sides = ('north', 'south', 'east', 'west')
        strips = [('band', {'up': 'false'}, 1 - (r + 6) / 16, 1 - r / 16, 'crate_band', (0, 0, 16, 6)),
                  ('skid', {'down': 'false'}, r / 16, (r + 3) / 16, 'crate_skid', (0, 0, 16, 3))]
        if CRATE_STYLE == 'J':                      # D without the yellow band (skid kept)
            strips = strips[1:]
        if CRATE_STYLE in ('E', 'G', 'H'):          # one 2 px marking band, one texel below the frame; nothing else
            strips = [('band', {'up': 'false'}, 1 - (r + 3) / 16, 1 - (r + 1) / 16, 'crate_band', (0, 0, 16, 2))]
        for face in sides:
            ax, sg = DIRS[face]
            for name, cond, y0, y1, tex, uv in strips:
                lo, hi = [0., y0, 0.], [1., y1, 1.]
                lo[ax], hi[ax] = (1., 1. + OVER / 2) if sg > 0 else (-OVER / 2, 0.)   # under the frame strips
                out.append((f'{name}_{face}', {face: 'false', **cond}, tuple(lo), tuple(hi), face, tex, uv))
        q = 4 / 16
        for face, (ax, sg) in (DIRS.items() if CRATE_STYLE in ('D', 'J') else ()):   # corner plates: D/J only
            edges = list(FACE_SIDE[face])
            for i, e1 in enumerate(edges):
                for e2 in edges[i + 1:]:
                    a1, s1 = DIRS[e1]
                    a2, s2 = DIRS[e2]
                    if a1 == a2:
                        continue
                    lo, hi = [0., 0., 0.], [1., 1., 1.]
                    lo[ax], hi[ax] = (1. + OVER, 1. + 2 * OVER) if sg > 0 else (-2 * OVER, -OVER)
                    for aa, ss in ((a1, s1), (a2, s2)):
                        lo[aa], hi[aa] = (1 - q, 1.) if ss > 0 else (0., q)
                    out.append((f'corner_{face}_{e1}_{e2}', {face: 'false', e1: 'false', e2: 'false'}, tuple(lo), tuple(hi), face, 'crate_bracket', (0, 0, 16, 16)))
    out.append(('port', {'port': 'true'}, (0, 1., 0), (1, 1. + 1.5 * OVER, 1), 'up', 'crate_port', (0, 0, 16, 16)))
    if CRATE_STYLE not in ('E', 'G', 'H', 'I', 'J'):   # flush outlet, no protruding roller
        out.append(('port_roller', {'port': 'true'}, (.30, .97, .44), (.70, 1.03, .56), 'all', 'crate_rim', (0, 0, 16, 2)))
    return out


def crate_tiles(m):
    return {st: m.atlas.tile(st, 16, 16) for st in CRATE_STYLES}


def crate_scene(m, boxes, port):
    """Render dicts for a group of ammo boxes (block min corners, mounted coords) exactly as the multipart rules draw them."""
    tiles = crate_tiles(m)
    occupied = {tuple(b) for b in boxes}
    res = []
    for bx in boxes:
        bx = tuple(bx)
        flags = {}
        for face, (ax, sg) in DIRS.items():
            nb = list(bx)
            nb[ax] += sg
            flags[face] = 'true' if tuple(nb) in occupied else 'false'
        flags['port'] = 'true' if bx == tuple(port) else 'false'
        for name, cond, lo, hi, face, tex, uv in crate_parts():
            if any(flags[k] != v for k, v in cond.items()):
                continue
            lo3, hi3 = np.array(lo) + bx, np.array(hi) + bx
            x, y, z = lo3 * 16
            X, Y, Z = hi3 * 16
            pts = np.array([[x, y, z], [X, y, z], [X, Y, z], [x, Y, z], [x, y, Z], [X, y, Z], [X, Y, Z], [x, Y, Z]], float)
            if name == 'core':
                faces = {}
                for f in DIRS:
                    if flags[f] == 'true':
                        continue                      # culled against the neighbouring box, like MC cullface
                    tu, tv, _, _ = tiles['crate_side' if f not in ('up', 'down') else 'crate_top' if f == 'up' else 'crate_bottom']
                    faces[f] = [tu, tv, tu + 16, tv + 16]
            elif face == 'all':
                tu, tv, _, _ = tiles[tex]
                faces = {f: [tu + uv[0], tv + uv[1], tu + uv[2], tv + uv[3]] for f in DIRS}
            else:
                tu, tv, _, _ = tiles[tex]
                faces = {face: [tu + uv[0], tv + uv[1], tu + uv[2], tv + uv[3]]}
            res.append(dict(name=f'crate_{name}_{bx}', _points=pts, faces=faces, group='visual',
                            face_indices={f: s.core.FACES[f] for f in faces}))
    return res


def export_crate_json(m):
    """Art handoff in vanilla/Forge JSON: multipart blockstate (6 connection booleans + port) and one model per piece."""
    root = OUT / 'game_json'
    tex_dir = root / 'textures/block/rotary_ammo_box'
    mod_dir = root / 'models/block/rotary_ammo_box'
    for d_ in (tex_dir, mod_dir, root / 'blockstates'):
        d_.mkdir(parents=True, exist_ok=True)
    tiles = crate_tiles(m)
    names = {k: k.replace('crate_', '') for k in CRATE_STYLES}
    used = {'crate_side', 'crate_top', 'crate_bottom'} | {tex for _, _, _, _, _, tex, _ in crate_parts() if tex}
    for st, (u, v, _, _) in tiles.items():
        if st in used:                                  # export only the textures this direction's parts use
            m.atlas.image.crop((u, v, u + 16, v + 16)).save(tex_dir / (names[st] + '.png'))
    ref = lambda n: 'radaraddon:block/rotary_ammo_box/' + n
    multipart = []
    for name, cond, lo, hi, face, tex, uv in crate_parts():
        frm = [round(v * 16, 4) for v in lo]
        to = [round(v * 16, 4) for v in hi]
        if name == 'core':
            faces = {f: {'uv': [0, 0, 16, 16], 'texture': '#side' if f not in ('up', 'down') else '#' + f.replace('up', 'top').replace('down', 'bottom'), 'cullface': f} for f in DIRS}
            model = {'parent': 'minecraft:block/block', 'textures': {'particle': ref('side'), 'side': ref('side'), 'top': ref('top'), 'bottom': ref('bottom')},
                     'elements': [{'from': frm, 'to': to, 'faces': faces}]}
        else:
            fs = list(DIRS) if face == 'all' else [face]
            key = names[tex]
            faces = {f: {'uv': list(uv), 'texture': '#' + key} for f in fs}
            if face != 'all':
                faces[face]['cullface'] = face
            model = {'textures': {'particle': ref('side'), key: ref(names[tex])}, 'elements': [{'from': frm, 'to': to, 'faces': faces}]}
            if tex == 'crate_port':
                model['render_type'] = 'minecraft:cutout'
        (mod_dir / (name + '.json')).write_text(json.dumps(model, indent=1), encoding='utf-8')
        entry = {'apply': {'model': 'radaraddon:block/rotary_ammo_box/' + name}}
        if cond:
            entry = {'when': dict(cond), **entry}
        multipart.append(entry)
    (root / 'blockstates/rotary_ammo_box.json').write_text(json.dumps({'multipart': multipart}, indent=1), encoding='utf-8')
    item = {'parent': 'radaraddon:block/rotary_ammo_box/core'}
    (root / 'models/item').mkdir(parents=True, exist_ok=True)
    (root / 'models/item/rotary_ammo_box.json').write_text(json.dumps(item, indent=1), encoding='utf-8')
    return len(multipart)


def belt_link_model(m):
    """One belt link for runtime instancing: round axis = local X (belt width), travel = local Z, thickness = local Y; centred."""
    g = m.group('belt_link')
    box(m, 'blink_case', (-.16, -.05, -.05), (.10, .05, .05), g, 'brass')
    tip = [(xx, yy, zz) for xx, r in [(.10, .05), (.17, .014)] for yy, zz in [(-r, -r), (-r, r), (r, r), (r, -r)]]
    vmesh(m, 'blink_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], g, 'tip')
    box(m, 'blink_clip', (-.08, -.06, -.065), (-.03, .06, .065), g, 'link')
    return g


def bezier(t, a, b, c, d):
    t = np.asarray(t)[:, None]
    return (1 - t) ** 3 * a + 3 * (1 - t) ** 2 * t * b + 3 * (1 - t) * t * t * c + t ** 3 * d


def hermite(p0, m0, p1, m1, n):
    t = np.linspace(0, 1, n)[:, None]
    return (2 * t ** 3 - 3 * t ** 2 + 1) * p0 + (t ** 3 - 2 * t ** 2 + t) * m0 + (-2 * t ** 3 + 3 * t ** 2) * p1 + (t ** 3 - t ** 2) * m1


def belt_path(p0, p3, out3, blocked=None):
    """Belt from the box exit (leaves straight up) to the drum inlet mouth (enters against out3).
    Direct sagging cubic first; if it would pass through the mount or gun (blocked(points) -> bool), route through a
    waypoint beside the mount (8 directions x radius 1.0/1.35 x height 1.35/1.9) and keep the shortest clear one.  The runtime belt
    renderer does the same against the mount keep-out column and the module boxes."""
    p0, p3, out3 = (np.asarray(x, float) for x in (p0, p3, out3))
    span = np.linalg.norm(p3 - p0)
    cands = [bezier(np.linspace(0, 1, 241), p0, p0 + [0, .45 + .25 * span, 0], p3 + out3 * (.35 + .25 * span), p3)]
    if blocked is not None and blocked(cands[0][8:-8]):
        up = np.array([0, 1., 0])
        for rad, hgt, j in [(r_, h_, j_) for r_ in (1.0, 1.35) for h_ in (1.35, 1.9) for j_ in range(8)]:
            a = 2 * math.pi * j / 8
            w = np.array([rad * math.cos(a), hgt, rad * math.sin(a)])
            tw = p3 - p0
            tw[1] = 0
            tw = tw / max(np.linalg.norm(tw), 1e-6) * (np.linalg.norm(w - p0) + np.linalg.norm(p3 - w)) * .5
            first = hermite(p0, up * 1.2 * np.linalg.norm(w - p0), w, tw, 121)
            second = hermite(w, tw, p3, -out3 * 1.2 * np.linalg.norm(p3 - w), 121)
            cands.append(np.concatenate([first, second[1:]]))
        clear = [c for c in cands[1:] if not blocked(c[8:-8])]
        pool = clear or cands[1:]
        cands = [min(pool, key=lambda c: np.linalg.norm(np.diff(c, axis=0), axis=1).sum())]
    pts = cands[0]
    seg = np.linalg.norm(np.diff(pts, axis=0), axis=1)
    return pts, np.r_[0, np.cumsum(seg)]


def convex_planes(e):
    """Outward face planes (n, d) of a convex element in blocks: inside <=> n.p < d for every plane."""
    pts = e['_points'] / 16
    c = pts.mean(0)
    planes = []
    for f in e.get('face_indices', s.core.FACES).values():
        q = pts[list(f)]
        n = np.cross(q[1] - q[0], q[2] - q[0])
        if np.linalg.norm(n) < 1e-9:
            continue
        n /= np.linalg.norm(n)
        if np.dot(n, q[0] - c) < 0:
            n = -n
        planes.append((n, float(np.dot(n, q[0]))))
    return planes


def keepout(scene_list, margin=.02):
    """Blocking test for belt routing: exact convex test against the CBC mount parts and every gun part (all parts are
    convex cuboids/prisms), shrunk by 2 cm so a belt may touch but not enter."""
    hulls = []
    for e in scene_list:
        if e['name'].startswith(('round_', 'belt_inlet', 'demo_', 'cbc_carriage')):
            continue
        pl = convex_planes(e)
        lo, hi = e['_points'].min(0) / 16, e['_points'].max(0) / 16
        hulls.append((lo, hi, np.array([n for n, _ in pl]), np.array([dd for _, dd in pl])))

    def blocked(pts):
        for lo, hi, N, D in hulls:
            near = np.all((pts > lo - .01) & (pts < hi + .01), axis=1)
            if not near.any():
                continue
            q = pts[near]
            if np.any(np.all(q @ N.T < D - margin, axis=1)):
                return True
        return False
    return blocked


def belt_frames(pts, arc, offset, pitch=None):
    """Round centres/frames every FEED_PITCH along the arc, advanced by offset toward the gun; returns (P, A, B, T) list."""
    pitch = pitch or FEED_PITCH
    plane = np.cross(pts[-1] - pts[0], [0, 1., 0])
    plane = plane / np.linalg.norm(plane) if np.linalg.norm(plane) > 1e-6 else np.array([1., 0, 0])
    out = []
    for sk in np.arange(offset % pitch, arc[-1] - 1e-6, pitch):
        i = min(len(arc) - 2, int(np.searchsorted(arc, sk, side='right') - 1))
        f = (sk - arc[i]) / max(arc[i + 1] - arc[i], 1e-9)
        p = pts[i] * (1 - f) + pts[i + 1] * f
        tng = pts[i + 1] - pts[i]
        tng /= np.linalg.norm(tng)
        b = np.cross(tng, plane)
        b /= np.linalg.norm(b)
        a = np.cross(b, tng)
        out.append((p, a, b, tng))
    return out


def belt_boxes(link_local, frames):
    """Render boxes for a belt: the exported link elements placed in each frame (model units)."""
    res = []
    for k, (p, a, b, tng) in enumerate(frames):
        rot = np.stack([a, b, tng], axis=1)
        for e in link_local:
            q = dict(e)
            q['_points'] = (e['_points'] / 16) @ rot.T * 16 + p * 16
            q['name'] = f'belt_{k}_' + e['name']
            res.append(q)
    return res


def ammo_model(m):
    """Item: a short belt of three rounds (dedicated rotary-cannon ammunition), item-local 0..1 block."""
    g = m.group('ammo_belt')
    for i, x in enumerate([.24, .50, .76]):
        name = f'ammo_{i}'
        box(m, name + '_case', (x - .10, .28, .06), (x + .10, .48, .60), g, 'brass')
        tip = [(x + dx, .38 + dy, zz) for zz, r in [(.60, .10), (.90, .028)] for dx, dy in [(-r, -r), (r, -r), (r, r), (-r, r)]]
        vmesh(m, name + '_tip', tip, [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], g, 'tip')
    for j, zc in enumerate([.22, .46]):
        box(m, f'ammo_link_{j}', (.12, .26, zc - .05), (.88, .50, zc + .05), g, 'link')
    return g


# ---------------------------------------------------------------- animation
ROTORS = ['rotor_receiver', 'rotor_muzzle']
SPIN_DEG_S = 360.0          # preview speed (1 rev/s): game speed is drawn per frame by the renderer, not baked here
FEED_PITCH = .13            # one round per barrel per revolution -> 6 pitches per revolution (rounds enlarged 11-17)
BELT_ROUNDS = 10            # closed loop 1.30 block; 5 revolutions = 30 pitches = 3 loops, so clips close exactly
BELT_ZMIN = -.30            # wrap point inside the feeder housing; re-enters at z=1.00 inside the drum conveyor housing
FIRE_POINT = (0.0, -BARREL_R)   # rounds leave (and the flash sits at) the bottom barrel position, not the rotor centre


def belt_keys(offset, times, name_index):
    """Per-round z keys for a belt advanced by offset(t) blocks; the wrap is a key pair inside a housing (never a visible sweep)."""
    length = BELT_ROUNDS * FEED_PITCH
    z0 = BELT_ZMIN + FEED_PITCH * (name_index + .5)

    def z(t):
        return BELT_ZMIN + ((z0 - BELT_ZMIN - offset(t)) % length)
    keys = []
    fine = np.linspace(times[0], times[-1], int((times[-1] - times[0]) / .002) + 1)
    prev = z(fine[0])
    keys.append((round(float(fine[0]), 4), [0, 0, (prev - z0) * 16]))
    for t in fine[1:]:
        cur = z(t)
        if cur > prev + length / 2:                  # wrapped this step: hold at the wrap point, then jump
            keys.append((round(float(t) - .001, 4), [0, 0, (BELT_ZMIN - z0) * 16]))
            keys.append((round(float(t), 4), [0, 0, (cur - z0) * 16]))
        elif abs(t * 20 - round(t * 20)) < 1e-6:
            keys.append((round(float(t), 4), [0, 0, (cur - z0) * 16]))
        prev = cur
    keys.append((round(float(fine[-1]), 4), [0, 0, (z(fine[-1]) - z0) * 16]))
    return keys


def rotor_names(d):
    return [g['name'] for g in s.rig.groups(d['outliner']) if g['name'].startswith('rotor_')]


def profile(t, phases):
    """Piecewise angular speed (deg/s) from (t0,t1,v0,v1) ramps; returns integrated angle."""
    angle = 0.0
    for t0, t1, v0, v1 in phases:
        if t <= t0:
            break
        tt = min(t, t1) - t0
        angle += v0 * tt + (v1 - v0) * tt * tt / (2 * (t1 - t0))
    return angle


def motion(d, demo_len=10.0):
    clip = s.rig.clip
    rot = rotor_names(d)
    hide = {'lamp_glow': {'scale': [(0, [.001] * 3)]}}
    yaw_aim = {'yaw': {'rotation': [(0, [0, -25, 0]), (3, [0, 25, 0]), (6, [0, -25, 0])]},
               'pitch': {'rotation': [(0, [0, 0, 0]), (3, [25, 0, 0]), (6, [0, 0, 0])]}}
    clip(d, 'aim', 6, {**yaw_aim, **hide})['loop'] = 'loop'
    spin = {r: {'rotation': [(0, [0, 0, 0]), (5, [0, 0, 5 * SPIN_DEG_S])]} for r in rot}
    feed = {f'round_{i:02d}': {'position': belt_keys(lambda t: 6 * FEED_PITCH * t * SPIN_DEG_S / 360, [0, 5], i)} for i in range(BELT_ROUNDS)}
    clip(d, 'fire', 5, {**spin, **feed, **hide})['loop'] = 'loop'
    up = [(0, 1, 0, SPIN_DEG_S)]
    clip(d, 'spin_up', 1, {**{r: {'rotation': [(t, [0, 0, profile(t, up)]) for t in np.linspace(0, 1, 11)]} for r in rot}, **hide})
    clip(d, 'jam_clear', 2, {'clear_lever': {'rotation': [(0, [0, 0, 0]), (.5, [-40, 0, 0]), (1, [0, 0, 0]), (1.5, [-40, 0, 0]), (2, [0, 0, 0])]},
                             'lamp_glow': {'scale': [(0, [1] * 3), (2, [1] * 3)]}})['loop'] = 'loop'
    # Demonstration: aim 0-1.5, spin up 1.5-2.5, fire 2.5-5.5 (barrels heat), jam at 5.5 (rotor stops short),
    # lamp + lever cycles during forced cooling 5.5-8.5, settle 8.5-10.  Total rotor angle is a whole number of turns.
    phases = [(1.5, 2.5, 0, SPIN_DEG_S), (2.5, 5.5, SPIN_DEG_S, SPIN_DEG_S), (5.5, 5.75, SPIN_DEG_S, 0)]
    total = profile(10, phases)
    extra = (1800 - total % 1800) % 1800       # hand-turn while clearing closes the loop: whole turns AND whole belt loops (5 turns)
    phases.append((6.5, 8.5, extra / 2, extra / 2))
    times = np.round(np.arange(0, demo_len + 1e-9, .05), 3)
    rotor_keys = [(float(t), [0, 0, profile(t, phases)]) for t in times]
    channels = {r: {'rotation': rotor_keys} for r in rot}
    # Belt advance follows the rotor: one round per barrel, six per turn (the hand-turn while clearing also feeds).
    for i in range(BELT_ROUNDS):
        channels[f'round_{i:02d}'] = {'position': belt_keys(lambda t: profile(t, phases) / 360 * 6 * FEED_PITCH, [0, demo_len], i)}
    channels['yaw'] = {'rotation': [(0, [0, -15, 0]), (1.5, [0, 10, 0]), (8.5, [0, 10, 0]), (10, [0, -15, 0])]}
    channels['pitch'] = {'rotation': [(0, [0, 0, 0]), (1.5, [14, 0, 0]), (8.5, [14, 0, 0]), (10, [0, 0, 0])]}
    channels['clear_lever'] = {'rotation': [(0, [0, 0, 0]), (6.0, [0, 0, 0]), (6.5, [-40, 0, 0]), (7.0, [0, 0, 0]), (7.5, [-40, 0, 0]), (8.0, [0, 0, 0]), (10, [0, 0, 0])]}
    channels['lamp_glow'] = {'scale': [(0, [.001] * 3), (5.49, [.001] * 3), (5.5, [1] * 3), (8.5, [1] * 3), (8.51, [.001] * 3), (10, [.001] * 3)]}
    a = clip(d, 'demonstration', demo_len, channels)
    a['loop'] = 'loop'
    return a


def heat_at(t):
    """Preview-only barrel heat 0..1 for the demonstration clip (not gameplay values)."""
    if t < 2.5:
        return 0.0
    if t < 5.5:
        return (t - 2.5) / 3.0
    return max(0.0, 1 - (t - 5.5) / 4.0)


# ---------------------------------------------------------------- export helpers
def subset(d, keep):
    out = copy.deepcopy(d)
    out['elements'] = [e for e in out['elements'] if keep(e)]
    ids = {e['uuid'] for e in out['elements']}

    def prune(nodes):
        return [dict(n, children=prune(n['children'])) if isinstance(n, dict) else n for n in nodes if isinstance(n, dict) or n in ids]
    out['outliner'] = prune(out['outliner'])
    return out


def translated(d, delta):
    d = copy.deepcopy(d)
    delta = np.array(delta) * 16
    for g in s.rig.groups(d['outliner']):
        g['origin'] = (np.array(g['origin']) + delta).tolist()
    for e in d['elements']:
        e['origin'] = (np.array(e['origin']) + delta).tolist()
        if e['type'] == 'mesh':
            e['vertices'] = {k: (np.array(q) + delta).tolist() for k, q in e['vertices'].items()}
        else:
            for key in ['from', 'to']:
                e[key] = (np.array(e[key]) + delta).tolist()
    return d


def save(m, d, name):
    d['name'] = name
    for key in ['name', 'path', 'relative_path']:
        d['textures'][0][key] = name + '.png'
    (OUT / (name + '.bbmodel')).write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding='utf-8')


def obj(d, name, texture='rotary_cannon'):
    lines = ['mtllib ' + name + '.mtl', 'usemtl surface']
    idx = 1
    for e in s.scene(d):
        lines.append('o ' + e['name'])
        for key, face in e.get('face_indices', s.core.FACES).items():
            if key not in e['faces']:
                continue
            pts = e['_points'][list(face)]
            uv = s.uvcoords(e, key)
            lines += ['v ' + ' '.join(f'{v / 16:.6f}' for v in q) for q in pts]
            lines += [f'vt {u / 512:.7f} {1 - v / 512:.7f}' for u, v in uv]
            for tri in triangles(pts.tolist()):
                lines.append('f ' + ' '.join(f'{idx + j}/{idx + j}' for j in tri))
            idx += len(face)
    (OUT / (name + '.obj')).write_text('\n'.join(lines) + '\n', encoding='utf-8')
    (OUT / (name + '.mtl')).write_text(f'newmtl surface\nKd 1 1 1\nmap_Kd {texture}.png\n', encoding='utf-8')


def caption(im, title, sub):
    out = Image.new('RGB', (im.width, im.height + 80), '#dfe6e8')
    out.paste(im, (0, 80))
    d = ImageDraw.Draw(out)
    f1 = ImageFont.truetype(FONT, 25) if FONT else ImageFont.load_default()
    f2 = ImageFont.truetype(FONT, 16) if FONT else ImageFont.load_default()
    d.text((22, 9), title, font=f1, fill='#283b42')
    d.text((22, 46), sub, font=f2, fill='#536b70')
    return out


def heat_textures(atlas):
    """Warm/hot barrel atlases: only 'barrel' and 'bore' regions recolour, the rest of the atlas stays identical."""
    base = np.array(atlas.image, dtype=float)
    out = {}
    for name, tint, gain in [('heat_warm', np.array([150, 52, 30]), .55), ('heat_hot', np.array([255, 120, 52]), .85)]:
        a = base.copy()
        for region in atlas.regions:
            if region['style'].split(':')[0] not in ('barrel', 'bore'):
                continue
            u, v, U, V = region['uv']
            block = a[v - 1:V + 1, u - 1:U + 1]
            lum = block[:, :, :3].mean(axis=2, keepdims=True) / 255
            block[:, :, :3] = block[:, :, :3] * (1 - gain) + tint * gain * (.55 + lum)
        out[name] = Image.fromarray(np.clip(a, 0, 255).astype('uint8'))
    return out


def mask(atlas, styles):
    im = Image.new('RGBA', atlas.image.size)
    for region in atlas.regions:
        if region['style'].split(':')[0] in styles:
            u, v, U, V = region['uv']
            im.paste(atlas.image.crop((u - 1, v - 1, U + 1, V + 1)), (u - 1, v - 1))
    return im


# ---------------------------------------------------------------- preview renderer with heat / glow (preview only)
def render_fx(d, im, view, size, clip=None, t=0, bounds=None, heat=0.0, hot_image=None, extra=(), grey=False):
    """Preview raster with Minecraft's fixed face shading (up 1.0, N/S 0.8, E/W 0.6, down 0.5), no texture filtering."""
    import inspect
    src = inspect.getsource(s.core.render).replace('def render(', 'def raster(')
    src = src.replace('if abs(direction[1])<.95:right,up=up,-right', 'if False:right,up=up,-right')
    src = src.replace('pts=np.concatenate([world_points(b)@basis.T for b in active])', 'pts=CAMERA_POINTS@basis.T')
    src = src.replace('[18+int(5*yy/height),28+int(5*yy/height),37+int(7*yy/height)]', '[220-int(12*yy/height),227-int(12*yy/height),230-int(12*yy/height)]')
    src = src.replace('for face,ids in FACES.items():', "for face,ids in b.get('face_indices',FACES).items():")
    src = src.replace('uv=np.array([[u0,v1],[u1,v1],[u1,v0],[u0,v0]])', 'uv=np.array(uvcoords(b,face))')
    src = src.replace('for ids3 in [(0,1,2),(0,2,3)]:', 'for ids3 in [(0,i,i+1) for i in range(1,len(ids)-1)]:')
    src = src.replace('shade=.62+.38*max(0,np.dot(normal,light))', "shade=1.0 if GLOW(b['name']) else MC(normal)")
    src = src.replace('depth=np.full((height,width),-np.inf);tex=np.asarray(im)', 'emission=np.zeros_like(pixels)\n    depth=np.full((height,width),-np.inf)')
    src = src.replace('color=tex[v,u];mask &=color[:,:,3]>0', "texb=HOT if (HEAT>0 and '_barrel_' in b['name']) else BASE\n                color=texb[v,u];mask &=color[:,:,3]>0")
    src = src.replace('depth[y0:y1+1,x0:x1+1][mask]=z[mask]', "emission[y0:y1+1,x0:x1+1][mask]=color[:,:,:3][mask] if GLOW(b['name']) else color[:,:,:3][mask]*HEAT*.45 if '_barrel_' in b['name'] else 0\n                depth[y0:y1+1,x0:x1+1][mask]=z[mask]")
    src = src.replace('return Image.fromarray(pixels)', 'return bloom(pixels,emission)')
    boxes = s.scene(d, clip, t) + list(extra)
    if grey:
        im = Image.new('RGBA', im.size, (160, 170, 173, 255))
    base = np.asarray(im)
    hot = base if hot_image is None else (np.asarray(im).astype(float) * (1 - heat) + np.asarray(hot_image).astype(float) * heat).astype('uint8')
    env = dict(s.core.__dict__)
    env.update(SIZE=512, BOXES=boxes, world_points=lambda b: b['_points'], uvcoords=s.uvcoords, HEAT=heat, BASE=base, HOT=hot,
               GLOW=lambda n: n.startswith('demo_') or n == 'lamp_lit', MC=mc_shade,
               CAMERA_POINTS=np.concatenate([b['_points'] for b in boxes]) if bounds is None else bounds, bloom=bloom)
    exec(src, env)
    return env['raster'](im, view, *size)


def mc_shade(n):
    n = np.asarray(n, float)
    n = n / np.linalg.norm(n)
    return float(n[0] ** 2 * .6 + n[2] ** 2 * .8 + n[1] ** 2 * (1.0 if n[1] > 0 else .5))


def bloom(pixels, emission):
    if not emission.any():
        return Image.fromarray(pixels)
    h, w = pixels.shape[:2]
    small = Image.fromarray(emission.astype('uint8')).resize((max(1, w // 4), max(1, h // 4)), Image.Resampling.BOX)
    halo = small.filter(ImageFilter.BoxBlur(2)).resize((w, h), Image.Resampling.NEAREST)
    bright = np.asarray(halo, dtype=float) * np.array([.34, .24, .14])
    return Image.fromarray(np.clip(pixels.astype(float) + bright, 0, 255).astype('uint8'))


def with_demo(m, d, n):
    """Preview-only muzzle flash and tracers at the moved muzzle (never part of the game meshes)."""
    preview = copy.deepcopy(d)
    first = len(m.elements)
    front = -1.5 - n
    fx, fy = FIRE_POINT[0], AX + FIRE_POINT[1]          # the bottom (firing) barrel's muzzle, not the rotor centre
    flash = m.group('demo_flash', origin=(fx, fy, front - .05))
    r1, r0 = .42, .10
    star = [(fx, fy + r1), (fx + r0, fy + r0), (fx + r1, fy), (fx + r0, fy - r0), (fx, fy - r1), (fx - r0, fy - r0), (fx - r1, fy), (fx - r0, fy + r0)]
    for i in range(8):
        parts.prism(m, f'demo_flash_{i}', [(fx, fy), star[i], star[(i + 1) % 8]], [front - .10, front - .02], 2, flash, 'flash', 'flash')
    tr = m.group('demo_tracers', origin=(fx, fy, front))
    for k in range(4):
        z0 = front - .6 - 1.6 * k
        m.box(f'demo_tracer_{k}', (fx - .035, fy - .035, z0 - .7), (fx + .035, fy + .035, z0), tr, 'tracer')
    pitch = next(g for g in s.rig.groups(preview['outliner']) if g['name'] == 'pitch')
    preview['elements'] += copy.deepcopy(m.elements[first:])
    pitch['children'] += [flash, tr]
    preview['textures'] = m.data('demo')['textures']
    flash_keys = [(0, [.001] * 3), (2.49, [.001] * 3)]
    for k, t in enumerate(np.arange(2.5, 5.5, .1)):
        flash_keys.append((round(float(t), 3), [1.0 if k % 2 == 0 else .55] * 3))
    flash_keys += [(5.5, [.001] * 3), (10, [.001] * 3)]
    tracer_keys = [(0, [.001, .001, .001]), (2.49, [.001] * 3), (2.5, [1, 1, 1]), (5.5, [1, 1, 1]), (5.51, [.001] * 3), (10, [.001] * 3)]
    pos = [(0, [0, 0, 0])]
    for t in np.arange(2.5, 5.5, .25):
        pos += [(round(float(t), 3), [0, 0, 0]), (round(float(t) + .249, 3), [0, 0, -1.6 * 16])]
    pos += [(10, [0, 0, 0])]
    a = s.rig.clip(preview, 'fx', 10, {'demo_flash': {'scale': flash_keys}, 'demo_tracers': {'scale': tracer_keys, 'position': pos}})
    demo = next(x for x in preview['animations'] if x['name'] == 'demonstration')
    demo['animators'].update(a['animators'])
    preview['animations'].remove(a)
    return preview, demo


# ---------------------------------------------------------------- validation
def aabb(e):
    return e['_points'].min(0) / 16, e['_points'].max(0) / 16


def touching(a, b, eps=.011):
    (alo, ahi), (blo, bhi) = a, b
    return bool(np.all(alo <= bhi + eps) and np.all(blo <= ahi + eps))


def edge_points(e):
    """Vertices plus 13 samples along every face edge (blocks): exact enough to catch a corner entering a CBC box."""
    pts = e['_points'] / 16
    out = [pts]
    for f in e.get('face_indices', s.core.FACES).values():
        q = pts[list(f)]
        for i in range(len(q)):
            out.append(q[i] + (q[(i + 1) % len(q)] - q[i]) * np.linspace(0, 1, 13)[:, None])
    return np.concatenate(out)


def overlap_volume(a, b):
    (alo, ahi), (blo, bhi) = a, b
    d = np.minimum(ahi, bhi) - np.maximum(alo, blo)
    return float(np.prod(np.clip(d, 0, None)))


def validate(d, n):
    report = {}
    ids = [e['uuid'] for e in d['elements']]
    assert len(ids) == len(set(ids)), 'duplicate element ids'
    rest = {e['name']: e for e in s.scene(d)}
    # 1) required contacts (named load paths), at rest
    pairs = [('receiver_lid', 'receiver_case'), ('drum_front_ring', 'receiver_case'), ('drum_shell', 'drum_front_ring'), ('drum_rear_cone', 'drum_shell'), ('drum_rear_ring', 'drum_rear_cone'), ('conveyor_end_cap', 'conveyor_housing'),
             ('loading_door', 'drum_rear_ring'), ('door_hinge', 'loading_door'), ('door_handle', 'loading_door'), ('conveyor_housing', 'drum_shell'),
             ('conveyor_housing', 'chute_floor'), ('chute_floor', 'receiver_lid'), ('feeder_housing', 'receiver_lid'), ('chute_wall_l', 'chute_floor'),
             ('chute_wall_r', 'chute_floor'), ('drive_motor', 'receiver_lid'), ('motor_end_cap', 'drive_motor'), ('gear_case', 'drive_motor'),
             ('gear_case', 'rotor_bearing'), ('power_elbow', 'drive_motor'), ('power_conduit', 'power_elbow'), ('power_conduit', 'trunnion_cap_1'),
             ('trunnion_cap_1', 'receiver_case'), ('trunnion_cap_-1', 'receiver_case'), ('rotor_bearing', 'receiver_case'), ('rotor_flange', 'rotor_bearing'),
             ('eject_chute', 'receiver_case'), ('lever_base', 'receiver_lid'), ('lever_arm', 'lever_base'), ('lever_grip', 'lever_arm'),
             ('lamp_base', 'drive_motor'), ('lamp_lens', 'lamp_base'), ('gauge_case', 'drum_shell'), ('belt_inlet', 'drum_shell'), ('belt_inlet_lip', 'belt_inlet'), ('gauge_face', 'gauge_case'),
             ('seg0_barrel_0', 'rotor_flange'), ('muzzle_clamp', 'muz_barrel_0')]
    for i in range(n):
        pairs.append((f'seg{i}_clamp', f'seg{i}_barrel_2'))
        pairs.append((f'seg{i}_barrel_4', f'seg{i + 1}_barrel_4' if i + 1 < n else 'muz_barrel_4'))
    bad = [p for p in pairs if not touching(aabb(rest[p[0]]), aabb(rest[p[1]]))]
    assert not bad, bad
    report['contacts_checked'] = len(pairs)
    # 2) everything that turns with pitch stays inside the yoke arms (|x| < .5) where the arms can sweep it
    weapon = [e for e in s.scene(d) if not e['name'].startswith('cbc_')]
    xmax = max(abs(e['_points'][:, 0]).max() for e in weapon) / 16
    report['weapon_half_width_blocks'] = round(xmax, 4)
    assert xmax < .5, xmax
    # 3) elevation sweep against the CBC turntable/arms (pitch group parts vs yaw-frame CBC parts), 0..60 and -30..0 deg,
    #    sampled points on every edge tested inside each CBC box (CBC boxes are axis-aligned in the yaw frame)
    yaw_parts = [e for e in s.scene(d) if e['name'].startswith('cbc_rotating_mount') or e['name'].startswith('cbc_cannon_mount')]
    clear = {}
    for deg in list(range(0, 61, 2)) + list(range(-30, 0, 2)):
        a = s.rig.clip(d, f'_sweep{deg}', 1, {'pitch': {'rotation': [(0, [deg, 0, 0])]}})
        sc = [e for e in s.scene(d, a, 0) if not e['name'].startswith('cbc_')]
        d['animations'].remove(a)
        hit = []
        for e in sc:
            p = edge_points(e)
            for c in yaw_parts:
                lo, hi = aabb(c)
                if overlap_volume(aabb(e), (lo, hi)) > 1e-6 and np.any(np.all((p > lo + 1e-4) & (p < hi - 1e-4), axis=1)):
                    hit.append((e['name'], c['name']))
        clear[deg] = hit
    up_ok = max([deg for deg in range(0, 61, 2) if all(not clear[k] for k in range(0, deg + 1, 2))])
    down_ok = min([deg for deg in range(-30, 1, 2) if all(not clear.get(k) for k in range(deg, 1, 2))])
    report['elevation_clear_up_to_deg'] = up_ok
    report['depression_clear_down_to_deg'] = down_ok
    report['first_contacts_above'] = clear.get(up_ok + 2, [])[:4]
    # 4) loops close; rotor groups stay synchronised (barrel tips continuous across every seam at all samples)
    for a in d['animations']:
        if a.get('loop') == 'loop':
            s0 = {e['name']: e['_points'] for e in s.scene(d, a, 0)}
            s1 = {e['name']: e['_points'] for e in s.scene(d, a, a['length'])}
            moved = [k for k in s0 if not np.allclose(s0[k], s1[k], atol=1e-3)]
            assert not moved, (a['name'], moved[:5])
    demo = next(a for a in d['animations'] if a['name'] == 'demonstration')
    worst = 0.0
    for t in np.linspace(0, demo['length'], 81):
        sc = {e['name']: e['_points'] for e in s.scene(d, demo, t)}
        for k in range(6):
            chain = [f'seg{i}_barrel_{k}' for i in range(n)] + [f'muz_barrel_{k}']
            for a_, b_ in zip(chain, chain[1:]):
                # front face of a (min z) must meet rear face of b (max z) at the same xy
                pa = sc[a_][np.argsort(sc[a_][:, 2])[:4]]
                pb = sc[b_][np.argsort(sc[b_][:, 2])[-4:]]
                worst = max(worst, float(np.abs(np.sort(pa[:, :2], axis=0) - np.sort(pb[:, :2], axis=0)).max()) / 16)
    report['barrel_seam_max_offset_blocks'] = round(worst, 5)
    assert worst < 1e-3, worst
    # 5) belt: every round stays inside the chute floor/walls envelope or inside a housing at all fire samples
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    vis = []
    for t in np.linspace(0, 5, 101):
        sc = {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}
        for name, p in sc.items():
            if name.startswith('round_') and name.endswith('_case'):
                lo, hi = p.min(0), p.max(0)
                assert lo[2] >= -.38 - 1e-6 and hi[2] <= DRUM_END - .24 + 1e-6, ('round outside chute+housings', name, t)
                assert lo[0] >= -.46 - 1e-6 and hi[0] <= -.10 + 1e-6, (name, t)
                assert lo[1] >= 3.045 - 1e-6, (name, t)
                if -.06 < hi[2] and lo[2] < .50:
                    vis.append(round((lo[2] + hi[2]) / 2, 3))
    report['belt_visible_rounds_per_frame'] = round(len(vis) / 101, 2)
    pts = np.concatenate([e['_points'] for e in weapon]) / 16
    report['weapon_bounds_mounted'] = [pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()]
    report['weapon_size_blocks'] = (pts.max(0) - pts.min(0)).round(3).tolist()
    report['parts'] = {'weapon': len(weapon), 'cbc_reference': sum(e['name'].startswith('cbc_') for e in d['elements'])}
    report['clips'] = [a['name'] for a in d['animations']]
    return report


def check_uv(d):
    bad = []
    for e in d['elements']:
        for k, f in e['faces'].items():
            uv = f['uv'].values() if isinstance(f['uv'], dict) else [f['uv'][:2], f['uv'][2:]]
            for u, v in uv:
                if not (0 <= u <= 512 and 0 <= v <= 512):
                    bad.append((e['name'], k))
    assert not bad, bad[:5]


# ---------------------------------------------------------------- main
def only(d, roots):
    """Copy of d keeping the named outliner roots and the elements under them."""
    keep = [g for g in d['outliner'] if isinstance(g, dict) and g['name'] in roots]
    ids = {c for g in s.rig.groups(keep) for c in g['children'] if isinstance(c, str)}
    out = subset(d, lambda e: e['uuid'] in ids)
    out['outliner'] = [g for g in out['outliner'] if isinstance(g, dict) and g['name'] in roots]
    return out


GUN_ROOTS = ('cbc_fixed_reference', 'yaw')


def render(d, tex, view, size, **kw):
    if isinstance(d, list):                       # bare render dicts (e.g. an ammo-box group)
        kw['extra'] = list(d) + list(kw.get('extra', ()))
        d = {'elements': [], 'outliner': [], 'animations': []}
    return render_fx(d, tex, view, size, **kw)


def inlet_mouth(scene_list):
    sc = {e['name']: e['_points'] / 16 for e in scene_list}
    lip, body = sc['belt_inlet_lip'].mean(0), sc['belt_inlet'].mean(0)
    out = lip - body
    out /= np.linalg.norm(out)
    return lip + out * .025, out


BELT_START = np.array(CRATE_PORT, float) + PORT_EXIT


def box_scene(m, boxes=None, port=None):
    return crate_scene(m, boxes or CRATES, port or CRATE_PORT)


def link_scene(full):
    return s.scene(only(full, ('belt_link',)))


def belt_for(d, full, clip=None, t=0, offset=0.0):
    sc = s.scene(d, clip, t)
    p3, out = inlet_mouth(sc)
    p0 = BELT_START
    pts, arc = belt_path(p0, p3, out, keepout(sc))
    return belt_boxes(link_scene(full), belt_frames(pts, arc, offset)), pts, arc


def validate_belt(d, full):
    """Belt reach over yaw/pitch with the preview box placement: path length range, and where the curve passes through
    the CBC mount or the gun (the runtime renderer may need to route those yaws around)."""
    pass_through = []
    lengths = []
    for yaw in range(-180, 180, 15):
        for pit in (-30, 0, 30, 60):
            a = s.rig.clip(d, '_b', 1, {'yaw': {'rotation': [(0, [0, yaw, 0])]}, 'pitch': {'rotation': [(0, [pit, 0, 0])]}})
            sc = s.scene(d, a, 0)
            d['animations'].remove(a)
            p3, out = inlet_mouth(sc)
            pts, arc = belt_path(BELT_START, p3, out, keepout(sc))
            lengths.append(arc[-1])
            if keepout(sc)(pts[8:-8]):
                pass_through.append((yaw, pit))
    clear_yaws = sorted({y for y in range(-180, 180, 15)} - {y for y, _ in pass_through})
    return {'crate_group_mounted': [list(c) for c in CRATES], 'port_box': list(CRATE_PORT), 'belt_length_blocks': [round(min(lengths), 2), round(max(lengths), 2)],
            'rounds_on_belt': [int(min(lengths) / FEED_PITCH), int(max(lengths) / FEED_PITCH)],
            'yaws_without_any_pass_through_deg': clear_yaws, 'pass_through_poses': len(pass_through), 'poses_checked': 24 * 4}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    quick = '--quick' in sys.argv
    m = model()
    ammo_model(m)                                  # shares the atlas; exported separately
    full = copy.deepcopy(m.data('rotary_cannon'))
    d = only(full, GUN_ROOTS)
    demo = motion(d)
    check_uv(d)
    report = validate(d, N_DEFAULT)
    report['belt'] = validate_belt(d, full)
    m.atlas.image.save(OUT / 'rotary_cannon.png')
    heat = heat_textures(m.atlas)
    heat['heat_warm'].save(OUT / 'rotary_cannon_heat_warm.png')
    heat['heat_hot'].save(OUT / 'rotary_cannon_heat_hot.png')
    mask(m.atlas, ('lamp_lit',)).save(OUT / 'rotary_cannon_emissive.png')
    save(m, d, 'rotary_cannon_mounted')
    gun = subset(d, lambda e: not e['name'].startswith('cbc_'))
    local = translated(gun, [.5, -2, .5])
    save(m, local, 'rotary_cannon')
    obj(local, 'rotary_cannon')
    groups = {g['name']: g for g in s.rig.groups(d['outliner'])}

    def ids_of(group):
        return {c for g in s.rig.groups([group]) for c in g['children'] if isinstance(c, str)}
    moving = {'receiver_module': ['rotor_receiver', 'feed_belt', 'clear_lever', 'lamp_glow'], 'drum_module': ['gauge_needle'],
              'barrel_module_0': ['rotor_segment_0'], 'muzzle_module': ['rotor_muzzle']}
    deltas = {'receiver_module': [.5, -2, .5], 'drum_module': [.5, -2, -.5], 'barrel_module_0': [.5, -2, 1.5], 'muzzle_module': [.5, -2, 1.5 + N_DEFAULT]}
    files = {'receiver_module': 'receiver', 'drum_module': 'drum', 'barrel_module_0': 'barrel', 'muzzle_module': 'muzzle'}
    layout = {}
    for gname, short in files.items():
        root = groups[gname]
        all_ids = ids_of(root)
        mov_ids = set()
        for mv in moving[gname]:
            sub = subset(d, lambda e, ids=ids_of(groups[mv]): e['uuid'] in ids)
            sub['animations'] = []
            part = translated(sub, deltas[gname])
            obj(part, f'{short}_{mv}')
            mov_ids |= ids_of(groups[mv])
            pivot = (np.array(groups[mv]['origin']) / 16 + deltas[gname]).round(5).tolist()
            layout.setdefault(short, {}).setdefault('moving', {})[mv] = {'obj': f'{short}_{mv}.obj', 'pivot_block_local': pivot}
        static = translated(subset(d, lambda e: e['uuid'] in all_ids - mov_ids), deltas[gname])
        if static['elements']:
            obj(static, f'{short}_static')
            layout[short]['static'] = f'{short}_static.obj'
        whole = translated(subset(d, lambda e: e['uuid'] in all_ids and not e['name'] == 'lamp_lit'), deltas[gname])
        whole['animations'] = [a for a in whole['animations'] if a['name'] == 'demonstration']
        keep = {g['uuid'] for g in s.rig.groups(whole['outliner'])}
        for a in whole['animations']:
            a['animators'] = {k: v for k, v in a['animators'].items() if k in keep}
        obj(whole, f'{short}_full')
        save(m, whole, f'{short}_module')
        pts = np.concatenate([e['_points'] for e in s.scene(whole)]) / 16
        layout[short].update({'full': f'{short}_full.obj', 'translation_blocks': deltas[gname], 'bounds_block_local': [pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()],
                              'parts': len(whole['elements'])})
    report_crate = export_crate_json(m)
    for root, name in [('ammo_belt', 'ammo_belt_item'), ('belt_link', 'belt_link')]:
        part = only(full, (root,))
        obj(part, name)
        save(m, part, name)
    inlet = {e['name']: e['_points'] / 16 for e in s.scene(translated(only(d, GUN_ROOTS), deltas['drum_module']))}
    lip_local = (inlet['belt_inlet_lip'].mean(0)).round(4).tolist()
    (OUT / 'modular_layout.json').write_text(json.dumps({
        'status': 'ART ONLY (ROT-1a). Game registration, CBC assembly, feed, firing and heat are NOT implemented by these files.',
        'axis': 'forward -Z; bore axis = carriage axle height (mounted y 2.5); one module = one CBC block',
        'chain_rear_to_front': ['drum (closed end)', 'receiver (trunnion block, at mount + 2)', 'barrel segment x N (repeatable)', 'muzzle (open end)'],
        'module_local': 'each OBJ is in its own block-local frame (0..1), pivot (0.5,0.5,0.5) = bore axis; parts larger than one voxel are not collision boxes',
        'rotor': 'all rotor_* parts turn together about the bore axis (local Z through (0.5,0.5)); six barrels -> visually periodic every 60 deg',
        'feed_belt': f'{BELT_ROUNDS} rounds, pitch {FEED_PITCH}; each round advances -Z and wraps from z={BELT_ZMIN} (inside feeder housing) back by {BELT_ROUNDS * FEED_PITCH} (inside drum conveyor housing)',
        'fire_point': {'what': 'muzzle flash and round origin = the bottom barrel position (rotor turns past it), not the bore centre',
                       'offset_from_bore_axis_blocks': [FIRE_POINT[0], FIRE_POINT[1]], 'muzzle_block_local_front': [.5 + FIRE_POINT[0], .5 + FIRE_POINT[1], 0.0]},
        'ground_belt': {'ammo_box': f'rotary_ammo_box: full block, multipart (north/south/east/west/up/down connected + port), {report_crate} parts; game_json/ holds blockstate, models, 16x16 textures',
                        'ammo_box_rules': 'touching boxes form one crate (seamless faces, frame only on exposed edges); one box per group shows the port and feeds the belt; port exit box-local ' + str(list(PORT_EXIT)),
                        'drum_inlet_mouth_drum_local': lip_local, 'link_mesh': 'belt_link.obj (round axis = local X = belt width, travel = local Z, centred)',
                        'curve': 'cubic: exit + up*(.45+.25*span) ... inlet + mouth_out*(.35+.25*span); one link every %.2f block along the arc, advanced toward the gun while firing' % FEED_PITCH,
                        'link_rule_proposal': f'box links to the nearest assembled rotary cannon whose mount is within {LINK_RANGE} blocks; one box per gun'},
        'modules': layout,
        'textures': {'base': 'rotary_cannon.png', 'heat_warm': 'rotary_cannon_heat_warm.png', 'heat_hot': 'rotary_cannon_heat_hot.png',
                     'emissive': 'rotary_cannon_emissive.png (lamp only)'},
        'ammo_item': 'ammo_belt_item.obj (item-local 0..1, three linked rounds)'}, ensure_ascii=False, indent=2), encoding='utf-8')
    (OUT / 'cbc_reference.json').write_text(json.dumps({'cbc_jar': CBC_JAR.name, 'create_jar': CREATE_JAR.name, 'files': SOURCES,
                                                        'note': 'CBC mount/turntable/axle are reference only; the game keeps drawing them with CBC.'}, ensure_ascii=False, indent=2), encoding='utf-8')
    (OUT / 'validation.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False))
    previews(m, full, d, demo, heat, quick)


def previews(m, full, d, demo, heat, quick):
    tex = m.atlas.image
    abox = box_scene(m)
    belt0, _, _ = belt_for(d, full)
    world = abox + belt0
    render(d, tex, [1, .62, -1.25], (1280, 900), extra=world).save(OUT / '_tmp.png')
    caption(render(d, tex, [1, .62, -1.25], (1280, 900)), '重型转管机炮 · CBC 炮座',
            '弹鼓 / 机匣 / 2 节炮管段 / 炮口 · 6 管 · 每格 16 像素 · 预览按 MC 原版面光照').save(OUT / 'preview.png')
    caption(render(d, tex, [-1.0, .78, -.42], (1280, 900), extra=world), '地面弹药箱 · 弹链自动接炮',
            '弹链从箱顶出弹口直上，垂成弧线接进弹鼓左下进弹口；炮转动时按姿态重算，穿模时从炮座侧面绕').save(OUT / 'preview_ammo_box.png')
    (OUT / '_tmp.png').unlink()
    sheet = Image.new('RGB', (1600, 1320))
    for i, (view, title, sub) in enumerate([([0, .001, -1], '正面', '六管转管 + 炮口六角箍'), ([1, .001, 0], '右侧', '顶部驱动电机 / 齿轮箱 / 电缆进右耳轴'),
                                             ([-1, .001, 0], '左侧', '供弹槽 / 余弹表 / 弹鼓下侧进弹口 + 地面弹药箱'), ([.6, .9, 1], '后上方', '装弹门 / 输弹罩 / 解卡拨杆 / 警示灯')]):
        sheet.paste(caption(render(d, tex, view, (800, 580), extra=world), title, sub), ((i % 2) * 800, (i // 2) * 660))
    sheet.save(OUT / 'multiview.png')
    gun = subset(d, lambda e: not e['name'].startswith('cbc_'))
    both = Image.new('RGB', (1600, 620))
    both.paste(caption(render(gun, tex, [1, .6, -1.3], (800, 540)), '贴图版', '独立炮身（不含 CBC 原底座）'), (0, 0))
    both.paste(caption(render(gun, tex, [1, .6, -1.3], (800, 540), grey=True), '灰模', '只看轮廓与比例'), (800, 0))
    both.save(OUT / 'textured_vs_grey.png')
    unlit = Image.new('RGB', (1600, 620))
    unlit.paste(caption(render(gun, tex, [1, .6, -1.3], (800, 540)), 'MC 面光照', '顶 1.0 / 南北 0.8 / 东西 0.6 / 底 0.5'), (0, 0))
    unlit.paste(caption(s.render(gun, tex, [1, .6, -1.3], (800, 540), unlit=True), '无光照', '只看贴图本身的明暗层次'), (800, 0))
    unlit.save(OUT / 'lit_vs_unlit.png')
    rec = subset(d, lambda e: not e['name'].startswith(('cbc_', 'seg', 'muz')) and e['name'] != 'lamp_lit')
    caption(render(rec, tex, [-.9, .9, .5], (1100, 760)), '机匣与供弹', '弹从弹鼓顶部输弹罩出来，经左侧敞口槽进入供弹口；空壳从机匣下方抛出；左下为地面弹链进弹口').save(OUT / 'receiver_detail.png')
    row = Image.new('RGB', (1800, 520))
    for i, (h, title) in enumerate([(0, '冷'), (.5, '连射发热'), (1, '过热卡壳')]):
        im = render_fx(gun, tex, [1, .55, -1.1], (600, 440), heat=h, hot_image=heat['heat_hot'])
        row.paste(caption(im, title, '只有炮管与管口换色'), (i * 600, 0))
    row.save(OUT / 'heat_states.png')
    items = Image.new('RGB', (1280, 560))
    items.paste(caption(render(only(full, ('ammo_belt',)), tex, [1, .8, -1.1], (640, 480)), '专用弹药（物品）', '三发弹链 · 黄铜弹壳 + 钢弹头 + 链节'), (0, 0))
    single = crate_scene(m, [(0, 0, 0)], (0, 0, 0))
    items.paste(caption(render(single, tex, [1, .7, -1.2], (640, 480)), '弹药箱（单块）', '满格方块 · 外露棱边铆接框 · 顶部出弹口 + 导轮'), (640, 0))
    items.save(OUT / 'ammo_item_and_box.png')
    groups_ = [('单块', [(0, 0, 0)], (0, 0, 0)), ('一排 3 块', [(0, 0, 0), (1, 0, 0), (2, 0, 0)], (1, 0, 0)),
               ('2x2 + 叠 1 块', [(0, 0, 0), (1, 0, 0), (0, 0, 1), (1, 0, 1), (0, 1, 0)], (1, 0, 0)),
               ('2x2x2', [(x, y, z) for x in (0, 1) for y in (0, 1) for z in (0, 1)], (1, 1, 0))]
    sheet = Image.new('RGB', (1600, 560))
    for i, (title, bxs, port) in enumerate(groups_):
        im = render(crate_scene(m, bxs, port), tex, [1, .75, -1.15], (400, 480))
        sheet.paste(caption(im, title, '贴在一起=一个大箱；框只在外露棱边'), (i * 400, 0))
    sheet.save(OUT / 'ammo_box_multiblock.png')
    # Belt follows yaw/pitch.
    poses = [(-60, 0), (0, 30), (120, 55)]
    allp = []
    imgs = []
    for yaw, pit in poses:
        a = s.rig.clip(d, '_p', 1, {'yaw': {'rotation': [(0, [0, yaw, 0])]}, 'pitch': {'rotation': [(0, [pit, 0, 0])]}})
        belt, _, _ = belt_for(d, full, a, 0)
        imgs.append((a, belt))
        allp.append(np.concatenate([e['_points'] for e in s.scene(d, a, 0) + abox + belt]))
    bounds = np.concatenate(allp)
    sheet = Image.new('RGB', (1800, 600))
    for i, ((yaw, pit), (a, belt)) in enumerate(zip(poses, imgs)):
        im = render(d, tex, [-1.0, .7, -.42], (600, 520), clip=a, extra=abox + belt, bounds=bounds)
        sheet.paste(caption(im, f'方位 {yaw:+d}° / 仰角 {pit}°', '弹链按炮的当前姿态重算曲线'), (i * 600, 0))
        d['animations'].remove(a)
    sheet.save(OUT / 'belt_follow.png')
    layouts = {}
    for n in [1, 3, 6]:
        mm = model(n)
        dd = only(copy.deepcopy(mm.data(f'segments_{n}')), GUN_ROOTS)
        motion(dd)
        layouts[n] = (mm, dd)
        if n == 6:
            (OUT / 'validation_6_segments.json').write_text(json.dumps(validate(dd, n), ensure_ascii=False, indent=2), encoding='utf-8')
    common = np.concatenate([e['_points'] for e in s.scene(layouts[6][1])])
    sheet = Image.new('RGB', (1600, 1140))
    for i, n in enumerate([1, 3, 6]):
        mm, dd = layouts[n]
        row = render(dd, mm.atlas.image, [1, .24, -.16], (1600, 300), bounds=common)
        sheet.paste(caption(row, f'{n} 节炮管段', '同一显示比例 / 炮管段每节 1 格 / 炮口位置随节数前移'), (0, i * 380))
    sheet.save(OUT / 'modular_comparison.png')
    if quick:
        return
    preview, pd = with_demo(m, d, N_DEFAULT)
    save(m, preview, 'rotary_cannon_demo')
    times = np.arange(0, 10, .1)
    belts = []
    for t in times:
        rot = s.rig.sample(pd, next(g['uuid'] for g in s.rig.groups(preview['outliner']) if g['name'] == 'rotor_muzzle'), 'rotation', t)
        offset = abs(rot[2]) / 360 * 6 * FEED_PITCH
        belts.append(belt_for(preview, full, pd, t, offset)[0])
    bounds = np.concatenate([e['_points'] for t, b in zip(times[::5], belts[::5]) for e in s.scene(preview, pd, t) + abox + b if not e['name'].startswith('demo_tracer')])
    frames = []
    for i, t in enumerate(times):
        state = '转向瞄准' if t < 1.5 else '电机预转' if t < 2.5 else '射击（炮管发热，地面弹链跟着走）' if t < 5.5 else '过热卡壳：转管停住、警示灯亮、拨杆解卡、强制冷却' if t < 8.5 else '复位'
        im = render_fx(preview, tex, [-.55, .5, -1.0], (1000, 600), pd, t, bounds=bounds, heat=heat_at(t), hot_image=heat['heat_hot'], extra=abox + belts[i])
        frames.append(caption(im, '重型转管机炮 · 动作演示', state + ' / 炮口焰与曳光只是预览'))
    frames[0].save(OUT / 'animation.gif', save_all=True, append_images=frames[1:], duration=100, loop=0, optimize=True)
    contact = Image.new('RGB', (1500, 680))
    for i, k in enumerate([5, 20, 35, 52, 70, 95]):
        contact.paste(frames[k].resize((500, 340)), ((i % 3) * 500, (i // 3) * 340))
    contact.save(OUT / 'animation_contact_sheet.png')
    print('ASSETS', OUT)


if __name__ == '__main__':
    main()
