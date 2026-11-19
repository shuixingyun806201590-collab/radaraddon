"""Giant rotary cannon as a player-built block kit (ROT-2a, art + placement rules only).

User 11-17 rounds (full history in docs/ai/assets/cbc_rotary_cannon_20261117/giant/README_CN.md):
  1-3  scaled-up ROT-1 and the prefab gun rejected -> player-built kit: barrel count, length and part positions are the
       player's, rotor cross-section 3x3, only the giant gun
  4    loader ("装弹机") = 3x3x4 multiblock of 36 casings
  5    drive behind the loader -> "额 不要向外凸出 最好做进3x3x4里面"
  6    drive inside the 3x3x4; CBCMS steel single-cannon barrels ("不是cbc本体的"), 8 of them ("做成8管的")
  7    (this file) "倾斜方向的4个炮管斜着45度更好；装弹机构没有适配；炮弹使用的是cbcms的标准炮弹":
       - every barrel turned to its slot angle (the diagonal ones 45 deg), all on one circle r 1.12;
       - the loader is a rotary breech for CBCMS standard shells (8 px square, 1 block long, no propellant, no case):
         per column a 10 px chamber in the loader's front layer, a tray, an 8 px bolt with a stroke of exactly one
         shell (1.0); the shell is rammed from the feed station (bolt fully back) into the chamber (fire, opposite side);
         nothing is extracted, so there is no case chute;
       - cam groove on a fixed drum in the middle (rollers point inward) -- the outside is full of chambers / bolts;
       - one feeder, in the middle cell of one loader face, layer z 1 (where a retracted shell lies); the cam is phased
         so the bolts are fully back at that face.
  8    "那就上面做一个弹药库 类似于刚刚的机炮弹药方块": the magazine is built on top of the gun from the same ammo-box
       blocks (they join like the ammo box); it must touch the feeder; each block holds 4 standard shells (2x2, lying
       along the gun axis) which slide sideways / down into the feeder.  No external belt any more.
  9    "在哪里通入传动轴？整个结构能被 cbc 的火炮底座激活；同时也适配 taov 的强力胶炮塔结构" /
       "能被火炮底座激活使用 也能搭建就能用只不过要通入传动轴" -> two ways to use the same gun:
       - standalone: a Create shaft goes into the flush port on the rear face of a power input (the cell right behind
         it, z = 4, along the gun axis); rotor = shaft / 4, capped at ROTOR_MAX_RPM;
       - on a CBC cannon_mount: CBC assembles the block at mount + 2 and pitches the contraption about that block's
         centre, so the gun gets a mount adapter hanging under the loader's bottom-centre column (0,-2,z); the mount
         goes two cells below it (0,-4,z) with the cell between empty for CBC's own turntable / yoke, which grips the
         adapter exactly like a 1-wide CBC cannon block (no shaft: the gun is a contraption).  A TAOV structure turret
         is the same mount plus a cannon_companion beside it, the turret shell glued to the companion's anchor.
       The trunnion bosses of rounds 6-8 are gone (the adapter is the mount interface).

Grid (gun-local, forward = -Z, one cell = one block, rotor axis through cell column (0,0)):
  z = 0..3     loader: 36 cells = casings; any of the 4 corners of the rear layer (z 3) may be a power input instead.
  z = -1..-n   spine (or clamp spine) at the centre; CBCMS steel single-cannon barrels (thin 6 / wide 8 / large 10 px)
               in any of the 8 cells around it.  Formed, each is drawn on the circle r 1.12 at its slot angle, turned to
               that angle (8 large barrels: 0.04 apart, sweep r 1.47).
  outside the loader: one feeder (middle cell of a face, z 1); a magazine of ammo-box blocks touching it (usually on
               top); optionally one mount adapter under the bottom-centre column (0,-2,z).
  world blocks (not part of the gun): Create shafts behind power inputs (z 4) / a CBC cannon_mount at (0,-4,z) /
               a TAOV cannon_companion beside that mount.
Nothing but feeder / magazine / adapter leaves the 3x3 cross-section or the back of the loader (checked in validate()).

Run:  CBCMS_JAR=... CBC_JAR=... CREATE_JAR=... python -I -X utf8 art/cbc_rotary_cannon_20261117/build_giant_kit.py [--quick]
      CBCMS_JAR = a cbcmoreshells jar with the single-cannon barrels and standard shells; read only (models + preview
      textures).  Those textures are blanked in every exported atlas (in game the CBCMS blocks / items render themselves).
      CBC_JAR / CREATE_JAR: the cannon mount / yoke models and the shaft, for previews only (a separate preview model;
      never in an exported atlas).
Output: docs/ai/assets/cbc_rotary_cannon_20261117/giant/
"""
from pathlib import Path
import sys, os, io, json, copy, math, shutil, zipfile, hashlib, base64
import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import build_giant as G                  # noqa: E402  (palette, painters, mesh helpers, big outlet, compositing)

R, s = G.R, G.s
OUT = R.ROOT / 'docs/ai/assets/cbc_rotary_cannon_20261117/giant'
R.OUT = G.OUT = OUT
G.AXG = AXG = 2.5                        # cells cy = -2..2 sit at y 0..5
P, ngon, zprism, rect_at, box = G.P, G.ngon, G.zprism, G.rect_at, G.box
CBCMS_JAR = Path(os.environ.get('CBCMS_JAR', 'D:/5/libs/cbcmoreshells-0.2.23.jar'))

# ---------------------------------------------------------------- materials
G.GPAL.update({'g_fins': ('#3c4248', '#59626a', '#262a2e'), 'g_bronze_flat': ('#94703f', '#b38c55', '#6b4f28'),
               'g_case': ('#4a4741', '#77716a', '#2b2926'), 'g_chamber': ('#4b5157', '#737b82', '#2b3034'),
               'g_taov': ('#56677a', '#7a8da3', '#36414e')})          # TAOV turret shell placeholders (previews only)
R.PAL.update(G.GPAL)
R.NOVAR = tuple(R.NOVAR) + ('g_fins', 'g_bronze_flat')
_gp = G.gpaint


def kpaint(style, w, h, p):
    name, _, var = style.partition(':')
    if name.startswith('g_case_'):
        return paint_case(name[7:], w, h)
    if name.startswith('g_port_'):
        return paint_port(name[7:], w, h)
    if name not in ('g_fins', 'g_sleeve', 'g_bronze', 'g_bronze_flat', 'g_chamber'):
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
    if name == 'g_chamber' and L >= 12:    # chamber: plain, one reinforcing band near the rear (like a breech ring)
        for a in (L - 4, L - 3):
            d.line(((a, 0, a, h - 1) if long_x else (0, a, w - 1, a)), fill=R.mix(c, hi, .35) if a == L - 4 else R.mix(c, lo, .5))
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
SHELL = ('normal_he_shell', '标准高爆弹')   # CBCMS standard shell used in the previews (all standard shells share the model)
SH = .25                                  # standard shell half width (8 px); length 1 block
RB = 1.12                                 # column circle: barrels, chambers, bolts, shells (8 large barrels just fit)
CH = .3125                                # chamber half width (10 px, the widest barrel; holds the 8 px shell)
SPINE, DISC, FR = .20, 1.48, 1.43         # spine apothem; cage front disc / clamp disc circumradius; inner edge of fixed rings
RL = 4                                    # loader length (blocks): z cells 0..3
A, BOLT_C = .50, 1.0                      # bolt head front z = BOLT_C + A cos(angle - feed angle): 1.5 at the feeder, 0.5 at fire
BOLT_LEN, ROLLER_AT = 1.0, .55            # bolt length behind the head front; roller position behind the head front
BH, BBH = .26, .22                        # bolt head / body half widths (the shell is 0.25)
DRUM, CAM, ROLLER_IN = .46, (.44, .66), .60   # fixed cam drum, its groove rails (radial band), roller inner end
TIE_R = .74                               # cage tie rods (between the columns)
GZ = RL - .5 - .64                        # ring gear plane (z 2.78..2.94), behind the bolts' rearmost point 2.50
GEAR = dict(n=32, pitch=1.131, root=1.04, tip=1.19, half=.08, w=(.065, .03), inner=.56)   # annulus on the cage
PIN = dict(n=8, pitch=.283, root=.19, tip=.35, w=(.06, .028))                             # power-input pinion (4:1)
CD = math.hypot(1, 1)                     # pinion on the corner cell centre
assert abs(GEAR['pitch'] + PIN['pitch'] - CD) < 1e-3
FEEDS = {(2, 0, 1): 0, (0, 2, 1): 90, (-2, 0, 1): 180, (0, -2, 1): 270}   # feeder cell -> feed angle (bolts fully back)
MAG_CAP = 4                               # standard shells per magazine block (2x2, each 1 block long along the gun axis)
ADAPTER_CY, MOUNT_CY = -2, -4             # mount adapter under the bottom-centre column; CBC cannon_mount two cells below it
GEAR_RATIO = GEAR['n'] // PIN['n']        # shaft rpm / rotor rpm
ROTOR_MAX_RPM = 30                        # 8 barrels x 30 rpm = 4 rounds/s (user 11-17: 每秒最多 4 发左右; was 45 = 6/s)
WORLD = ('shaft', 'cbc_mount', 'taov_companion')   # placed by the player but not part of the gun
PORT_TILES = set()


def cam_z(theta, feed_deg):
    """Groove centre at angle theta (rad) = roller centre of a bolt standing there."""
    return BOLT_C + ROLLER_AT + A * math.cos(theta - math.radians(feed_deg))


def rot2(x, y, deg):
    a = math.radians(deg)
    return x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)


def rbox(m, name, x0, y0, z0, x1, y1, z1, g, style, deg, faces=None):
    xs, ys = zip(*[rot2(x, y, deg) for x in (x0, x1) for y in (y0, y1)])
    return box(m, name, min(xs), min(ys), z0, max(xs), max(ys), z1, g, style, faces)


def slot_xy(cx, cy):
    th = math.radians(SLOTS[(cx, cy)])
    return RB * math.cos(th), RB * math.sin(th)


def ccw(poly):
    c = np.mean(poly, axis=0)
    return sorted(poly, key=lambda q: math.atan2(q[1] - c[1], q[0] - c[0]))


# ---------------------------------------------------------------- builds (what a player placed: (type, cx, cy, z))
def build(name, title, slots, length, kind, clamps=(), motors=((1, 1),), feeder=(0, 2, 1), magazine=(), adapter=None, use='shafts'):
    """motors: rear-layer corners holding a power input instead of a casing; magazine: ammo-box cells; adapter: the
    loader layer z the mount adapter hangs under (None = no adapter).  use: 'shafts' = standalone with a Create shaft
    behind every power input, 'mount' = on a CBC cannon_mount under the adapter, 'taov' = mount + TAOV companion."""
    blocks = [('power_input' if (x, y) in motors and z == RL - 1 else 'receiver_casing', x, y, z)
              for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)]
    for i in range(1, length + 1):
        blocks.append(('clamp_spine' if i in clamps else 'spine', 0, 0, -i))
        blocks += [(kind, *sl, -i) for sl in slots]
    blocks += [('feeder', *feeder)] + [('magazine', *c) for c in magazine]
    if adapter is not None:
        blocks.append(('mount_adapter', 0, ADAPTER_CY, adapter))
    world = [('shaft', cx, cy, RL) for cx, cy in motors] if use == 'shafts' else [('cbc_mount', 0, MOUNT_CY, adapter)]
    if use == 'taov':
        world.append(('taov_companion', -1, MOUNT_CY, adapter))
    return dict(name=name, title=title, kind=kind, blocks=blocks, world=world)


TOP = [(x, 2, z) for x in (-1, 0, 1) for z in range(RL) if (x, z) != (0, 1)]       # top layer around a top feeder


BUILDS = [build('A', '8 管 · 2 节 · 宽管 · 弹药库 1 层', list(SLOTS), 2, 'barrel_wide', clamps={2}, magazine=TOP),
          build('B', '8 管 · 5 节 · 超宽管 · 重型 · 弹药库 2 层', list(SLOTS), 5, 'barrel_large', clamps={2, 4, 5},
                motors=CORNERS, magazine=TOP + [(x, 3, z) for x in (-1, 0, 1) for z in range(RL)], adapter=2, use='mount'),
          build('C', '4 管 · 6 节 · 细管 · 小弹药库', [(1, 1), (-1, 1), (-1, -1), (1, -1)], 6, 'barrel_thin',
                clamps={2, 4, 6}, motors=((1, 1), (-1, -1)), magazine=[(-1, 2, 1), (1, 2, 1), (-1, 3, 1), (0, 3, 1), (1, 3, 1)])]


def mode_of(world):
    return 'mount' if any(t == 'cbc_mount' for t, *_ in world) else 'standalone'


def use_label(b):
    """How this build is used, short (for titles)."""
    if any(t == 'taov_companion' for t, *_ in b['world']):
        return 'TAOV 结构炮塔'
    if mode_of(b['world']) == 'mount':
        return '上 CBC 火炮底座'
    return f'单独搭（{sum(t == "shaft" for t, *_ in b["world"])} 根轴）'


# ---------------------------------------------------------------- placement rules (what the game would check)
def check_build(blocks, world=()):
    """blocks: the gun as placed; world: shafts / CBC mount / TAOV companion around it (not part of the gun)."""
    at = {(cx, cy, z): t for t, cx, cy, z in blocks}
    w = {(cx, cy, z): t for t, cx, cy, z in world}
    err, warn = [], []
    missing = [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL) if at.get((x, y, z)) not in ('receiver_casing', 'power_input')]
    if missing:
        err.append(f'机匣外壳没放满 3×3×4（还缺 {len(missing)} 块），装弹机不成型')
    inputs = [c for c, t in at.items() if t == 'power_input']
    for cx, cy, z in inputs:
        if (cx, cy) not in CORNERS or z != RL - 1:
            err.append(f'动力输入 ({cx},{cy},{z}) 只能放在装弹机最后一层的 4 个角上')
    for c in [c for c, t in w.items() if t == 'shaft' and c[2] == RL and abs(c[0]) <= 1 and abs(c[1]) <= 1]:
        if at.get((c[0], c[1], RL - 1)) != 'power_input':
            warn.append(f'传动轴 {c} 接不上：后板上只有动力输入（后层四个角）有轴口')
    adapters = [c for c, t in at.items() if t == 'mount_adapter']
    for c in adapters:
        if c[:2] != (0, ADAPTER_CY) or not 0 <= c[2] < RL:
            err.append(f'炮座接口 {c} 要挂在装弹机底面正中那一列下面：(0,{ADAPTER_CY},z)，z = 0..{RL - 1}')
    if len(adapters) > 1:
        err.append(f'只能有一个炮座接口（现在 {len(adapters)} 个）：CBC 炮座只拿它上面第 2 格当俯仰中心')
    mounts = [c for c, t in w.items() if t == 'cbc_mount']
    if mounts:                                     # on a CBC cannon mount: aimed and fired through the mount, no shaft
        mz = mounts[0]
        if len(mounts) > 1:
            err.append('一门炮只能装在一个 CBC 火炮底座上')
        if not adapters:
            err.append(f'装 CBC 火炮底座要先在装弹机底面正中下面放炮座接口 (0,{ADAPTER_CY},z)，底座放在接口正下方两格')
        elif mz != (0, MOUNT_CY, adapters[0][2]):
            err.append(f'CBC 火炮底座 {mz} 要在炮座接口正下方两格 {(0, MOUNT_CY, adapters[0][2])}：CBC 只收底座上方第 2 格的方块')
        gap = (mz[0], mz[1] + 1, mz[2])
        if gap in at or gap in w:
            err.append(f'底座和炮座接口之间那一格 {gap} 要空着：CBC 自己的转台和叉架在那里')
        for c, t in w.items():
            if t == 'shaft' and c[2] == RL and abs(c[0]) <= 1 and abs(c[1]) <= 1:
                warn.append(f'装在炮座上不用接轴（炮是装配体，轴的动力传不进去）；炮一转向就会扫到 {c} 的轴，先拆掉')
        for c, t in w.items():
            if t == 'taov_companion' and not (c[1] == mz[1] and abs(c[0] - mz[0]) + abs(c[2] - mz[2]) == 1):
                err.append(f'TAOV cannon_companion {c} 要放在火炮底座旁边同一层（它的左手边对着底座）')
    else:                                          # standalone: driven through the shaft ports
        driven = [c for c in inputs if w.get((c[0], c[1], RL)) == 'shaft']
        if not inputs:
            err.append('单独搭（不上火炮底座）至少要一个动力输入（装弹机最后一层的角上，替换那里的机匣外壳）')
        elif not driven:
            err.append('单独搭要通入传动轴：Create 传动轴放在动力输入正后面那一格，顺着炮管方向插进后板的轴口')
        for c in inputs:
            if driven and c not in driven:
                warn.append(f'动力输入 {c[:2]} 后面没接轴（这个角不出力，其它角照常带）')
        if any(t == 'taov_companion' for t in w.values()):
            err.append('TAOV cannon_companion 只跟着 CBC 火炮底座走：没有底座就没有结构炮塔')
    feeders = [c for c, t in at.items() if t == 'feeder']
    if not feeders:
        err.append('需要一个供弹器（装弹机某一面正中、第 2 层）')
    elif len(feeders) > 1:
        err.append(f'只能有一个供弹器（现在 {len(feeders)} 个）：闭锁机只在一个方向退到底')
    for c in feeders:
        if c not in FEEDS:
            err.append(f'供弹器 {c} 要放在装弹机某一面正中、第 2 层（z=1）：那里正对闭锁机退到底时炮弹躺的位置')
    mags = [c for c, t in at.items() if t == 'magazine']
    for c in mags:                                            # behind the loader (z >= RL) the 3x3 is free (user 11-17)
        if abs(c[0]) <= 1 and abs(c[1]) <= 1 and c[2] < RL:
            err.append(f'弹药库 {c} 压在炮身 / 炮管的 3×3 范围里')
    if not mags:
        warn.append('没有弹药库：只能手动或用动力臂往供弹器里放炮弹')
    elif len(feeders) == 1 and feeders[0] in FEEDS:
        near = lambda a, b_: sum(abs(u - v) for u, v in zip(a, b_)) == 1
        seen, todo = set(), [c for c in mags if near(c, feeders[0])]
        while todo:
            c = todo.pop()
            if c not in seen:
                seen.add(c)
                todo += [q for q in mags if near(q, c) and q not in seen]
        if not seen:
            err.append('弹药库要贴着供弹器（外面、两边、前后哪面都行），再一块挨一块连过去')
        elif len(seen) < len(mags):
            err.append(f'有 {len(mags) - len(seen)} 块弹药库没和供弹器连在一起')
    n = 0
    while at.get((0, 0, -n - 1)) in ('spine', 'clamp_spine'):
        n += 1
    cols = []
    for (cx, cy, z), t in at.items():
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


# ---------------------------------------------------------------- CBCMS blocks (their models / textures, read from the jar)
_CBCMS = {}


def cbcms_model(name):
    """Model JSON with parents resolved; each face gets '_key' (atlas key of its texture)."""
    if name not in _CBCMS:
        with zipfile.ZipFile(CBCMS_JAR) as z:
            d = R.cbc_json(z, f'assets/cbcmoreshells/models/block/{name}.json')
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
        _CBCMS[name] = d
    return _CBCMS[name]


def tex_cuboid(m, name, centre, axes, half, faces, group):
    """Cuboid at `centre` (blocks) with unit axes (e1, e2, e3) (right-handed) and half sizes (h1, h2, h3), textured
    from texture rects: faces = {'n3': (key, rect), 'p3': (key, rect), 'side': (key, rect)}; rect = (u0, v0, u1, v1) in
    texture pixels.  On the four long faces the texture's v runs along e3 (v0 at the -e3 end), on the ends along e2."""
    e1, e2, e3 = (np.asarray(a, float) for a in axes)
    sg = [(-1, -1, -1), (1, -1, -1), (1, 1, -1), (-1, 1, -1), (-1, -1, 1), (1, -1, 1), (1, 1, 1), (-1, 1, 1)]
    loc = np.array(sg, float)
    world = np.array(centre, float) + (loc * half) @ np.stack([e1, e2, e3])
    cube = m.box(name, world.min(0), world.max(0), group, 'iron')
    cube['type'] = 'mesh'
    cube['origin'] = [0, 0, 0]
    cube['vertices'] = {str(k): list(q * 16) for k, q in enumerate(world)}
    plane = {'north': ('n3', 0, 1), 'south': ('p3', 0, 1), 'east': ('side', 1, 2), 'west': ('side', 1, 2), 'up': ('side', 0, 2), 'down': ('side', 0, 2)}
    mapped = {}
    for face, (which, ua, va) in plane.items():
        key, (u0, v0, u1, v1) = faces[which]
        im = R.TEXTURES[key]
        U, V, _, _ = m.atlas.tile(key, *im.size)
        keys = list(map(str, s.core.FACES[face]))
        uv = {}
        for kk in keys:
            a, b = (loc[int(kk), ua] + 1) / 2, (loc[int(kk), va] + 1) / 2
            uv[kk] = [U + (u0 + a * (u1 - u0)) / 16 * im.width, V + (v0 + b * (v1 - v0)) / 16 * im.height]
        mapped[face] = {'vertices': keys, 'uv': uv, 'texture': 0}
    cube['faces'] = mapped


def radial_axes(deg):
    a = math.radians(deg)
    return (math.cos(a), math.sin(a), 0), (-math.sin(a), math.cos(a), 0), (0, 0, 1)


def cbcms_barrel(m, name, kind, x, y, z, deg, group):
    """CBCMS barrel block as placed facing north, centred on (x, y), turned by deg about its own axis."""
    e = cbcms_model(BARRELS[kind][0])['elements'][0]
    f = e['faces']
    h = (np.array(e['to']) - np.array(e['from'])) / 32
    tex_cuboid(m, f'{name}:cbcms_0', (x, AXG + y, z), radial_axes(deg), h,
               {'n3': (f['north']['_key'], f['north']['uv']), 'p3': (f['south']['_key'], f['south']['uv']),
                'side': (f['east']['_key'], f['east']['uv'])}, group)


def cbcms_shell(m, name, centre, axes, group, kind=SHELL[0]):
    """CBCMS standard shell (block model: 8 px square, 1 block long) with its nose toward -e3."""
    f = cbcms_model(kind)['elements'][0]['faces']
    tex_cuboid(m, name, centre, axes, (SH, SH, .5),
               {'n3': (f['up']['_key'], f['up']['uv']), 'p3': (f['down']['_key'], f['down']['uv']),
                'side': (f['north']['_key'], f['north']['uv'])}, group)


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


def add_build(b, samples=False):
    m = s.Model()
    m.atlas = R.Atlas()
    gun = m.group('gun', origin=(0, AXG, 0))
    fixed = m.group('fixed', gun, origin=(0, AXG, 0))
    rotor = m.group('rotor', gun, origin=(0, AXG, 0))
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    meta = dict(bolts=[], pinions=[], sprockets=[], barrels=0, feed_deg=90)
    for t, cx, cy, z in b['blocks']:
        k = bid(t, cx, cy, z)
        if t in ('spine', 'clamp_spine'):
            front = at.get((0, 0, z - 1)) not in ('spine', 'clamp_spine')
            zprism(m, f'{k}:spine', ngon(12, SPINE), z - (.38 if front else .5), z + .5, rotor, 'g_steel')
            if front:
                zprism(m, f'{k}:nut', ngon(6, .28), z - .5, z - .38, rotor, 'g_iron')
            if t == 'clamp_spine':          # one clamp disc that every barrel of this layer passes through
                zprism(m, f'{k}:clamp', ngon(16, DISC, 0, 0, math.pi / 16), z - .36, z - .20, rotor, 'g_steel', 'g_disc')
        elif t in BARRELS:
            cbcms_barrel(m, k, t, *slot_xy(cx, cy), z, SLOTS[(cx, cy)], rotor)
        elif t == 'feeder' and (cx, cy, z) in FEEDS:
            meta['feed_deg'] = FEEDS[(cx, cy, z)]
            feeder(m, k, z, FEEDS[(cx, cy, z)], fixed)
        elif t == 'mount_adapter':
            mount_adapter(m, k, z, fixed)
    if not check_build(b['blocks'], b.get('world', ()))[0]:            # formed loader
        cols = sorted({(cx, cy): t for t, cx, cy, z in b['blocks'] if t in BARRELS and z == -1}.items())
        meta['barrels'] = len(cols)
        motors = sorted((cx, cy) for t, cx, cy, z in b['blocks'] if t == 'power_input')
        receiver(m, fixed, rotor, [c for c, _ in cols], motors, meta)
        for cx, cy in motors:
            power_input(m, bid('power_input', cx, cy, RL - 1), cx, cy, fixed, meta)
    if samples:                                    # loose CBCMS blocks for the kit sheet (own roots, not part of the gun)
        sg = m.group('samples', origin=(0, 0, 0))
        for i, kind in enumerate(BARRELS):
            cbcms_barrel(m, f'sample_{kind}', kind, 20 + 2 * i, -AXG + .5, 0, 0, sg)
    mg = m.group('magazine_load', origin=(0, 0, 0))   # what is inside the magazine (cutaway preview only)
    for t, cx, cy, z in b['blocks']:
        if t == 'magazine':
            for i, (dx, dy) in enumerate([(-.25, -.25), (.25, -.25), (-.25, .25), (.25, .25)][:MAG_CAP]):
                cbcms_shell(m, f'mag@{cx},{cy},{z}:s{i}', (cx + dx, AXG + cy + dy, z), radial_axes(0), mg)
    return m, meta


def feeder(m, k, z, deg, fixed):
    """Feeder in the middle cell of one loader face, layer z 1: the waiting shell lies on two cradle rails right above
    the feed station; below it two short walls form a chute into the loader (stopping outside the rotor's sweep).
    Above the chute the cell is open, so the magazine around it pushes the next shell in from the sides or from above.
    The bolt below is fully back here, so the shell drops onto the passing tray."""
    L = lambda u, v: rot2(u, v, deg)
    for sd in (-1, 1):
        nm = 'l' if sd < 0 else 'r'
        rbox(m, f'{k}:wall_{nm}', 1.45, sd * .32 - .02, z - .48, 1.80, sd * .32 + .02, z + .48, fixed, 'g_iron', deg)
        for ez in (-1, 1):                         # corner posts that hold the cell together (outside the shell's path)
            rbox(m, f'{k}:post_{nm}_{"f" if ez < 0 else "b"}', 1.80, sd * .46 - .03, z + ez * .46 - .03, 2.47, sd * .46 + .03, z + ez * .46 + .03, fixed, 'g_iron', deg)
        zprism(m, f'{k}:cradle_{nm}', ngon(8, .03, *L(1.78, sd * .19)), z - .48, z + .48, fixed, 'g_steel')
        for ez in (-1, 1):                         # cradle brackets to the walls, below the waiting shell
            ya, yb = sorted([sd * .19, sd * .32])
            rbox(m, f'{k}:bracket_{nm}_{"f" if ez < 0 else "b"}', 1.72, ya, z + ez * .44 - .04, 1.79, yb, z + ez * .44 + .04, fixed, 'g_iron', deg)
    cbcms_shell(m, f'{k}:cbcms_shell', (*map(float, np.add(L(2.06, 0), (0, AXG))), z), radial_axes(deg), fixed)


def mount_adapter(m, k, z, fixed):
    """Mount adapter, cell (0,-2,z) under the loader's bottom-centre column.  CBC pitches the mounted contraption about
    the centre of the block at mount + 2 = this cell; CBC's own yoke arms (x 16..18 / -2..0 px of the cell) grip its
    sides, as they grip a 1-wide CBC cannon block.  So everything stays inside x +-0.5: a plate bolted to the loader's
    bottom, a saddle body with two gussets, and a bronze pivot pin through the cell centre, its ends flush with the
    sides where the arms hold it."""
    yc = AXG + ADAPTER_CY                          # pivot height (cell centre)
    box(m, f'{k}:plate', -.5, yc + .375 - AXG, z - .5, .5, yc + .5 - AXG, z + .5, fixed, 'g_iron')
    box(m, f'{k}:saddle', -.4375, yc - .38 - AXG, z - .34, .4375, yc + .375 - AXG, z + .34, fixed, 'g_iron')
    for sd, nm in ((-1, 'f'), (1, 'b')):
        poly = [(yc + .375, z + sd * .5), (yc + .375, z + sd * .34), (yc - .05, z + sd * .34)]
        R.prism(m, f'{k}:gusset_{nm}', poly, (-.30, .30), 0, fixed, 'g_iron', 'g_iron')
    r = .21
    pin = [(yc + r * math.cos(math.pi / 8 + q * math.pi / 4), z + r * math.sin(math.pi / 8 + q * math.pi / 4)) for q in range(8)]
    R.prism(m, f'{k}:pivot_pin', pin, (-.5, .5), 0, fixed, 'g_bronze', 'g_bronze')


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
    """Formed 3x3x4 loader = rotary breech for CBCMS standard shells.
    Rotor (cage): front disc + hub, 8 tie rods, ring gear at the rear; per barrel column a 10 px chamber (front layer),
    a tray (two rails, z 0.5..2.5), an 8 px bolt with an inward roller, and the shell it is ramming.
    Fixed: corner posts, front corner gussets, two rings behind the feed opening, cam drum in the middle with the
    groove rails (bolts fully back at the feed angle), flush rear plate (drum cap, shaft ports, lamp)."""
    k, z0, z1 = 'receiver', -.5, RL - .5
    fd = meta['feed_deg']
    for sx in (-1, 1):
        for sy in (-1, 1):
            xa, xb = sorted([sx * 1.30, sx * 1.5])
            ya, yb = sorted([sy * 1.30, sy * 1.5])
            box(m, f'{k}@frame:post_{sx}_{sy}', xa, ya, z0, xb, yb, z1 - .08, fixed, 'g_iron')
            gus = ccw([(sx * 1.5, sy * 1.5), (sx * 1.5, sy * .65), (sx * .65, sy * 1.5)])
            zprism(m, f'{k}@frame:gusset_{sx}_{sy}', [P(*q) for q in gus], z0, z0 + .10, fixed, 'g_iron')
    for ring, (za, zb) in (('ring_a', (1.55, 1.65)), ('ring_b', (2.45, 2.55))):
        for nm, (x0, y0, x1, y1) in [('t', (-FR, FR, FR, 1.5)), ('b', (-FR, -1.5, FR, -FR)), ('l', (-1.5, -FR, -FR, FR)), ('r', (FR, -FR, 1.5, FR))]:
            box(m, f'{k}@frame:{ring}_{nm}', x0, y0, za, x1, y1, zb, fixed, 'g_iron')
    holes = {(0, 0): .20, **{c: .16 for c in motors}}                 # rear plate: one tile per cell, holes for the
    for x in (-1, 0, 1):                                              # drum cap and the shaft ports (all flush)
        for y in (-1, 0, 1):
            x0, x1, y0, y1 = x - .5, x + .5, y - .5, y + .5
            if (x, y) not in holes:
                box(m, f'{k}@frame:rear_{x}_{y}', x0, y0, z1 - .08, x1, y1, z1, fixed, 'g_iron')
                continue
            h = holes[(x, y)]
            for nm, (a0, b0, a1, b1) in [('t', (x0, y + h, x1, y1)), ('b', (x0, y0, x1, y - h)), ('l', (x0, y - h, x - h, y + h)), ('r', (x + h, y - h, x1, y + h))]:
                box(m, f'{k}@frame:rear_{x}_{y}_{nm}', a0, b0, z1 - .08, a1, b1, z1, fixed, 'g_iron')
    zprism(m, f'{k}@frame:drum', ngon(16, DRUM), .70, z1 - .08, fixed, 'g_iron')
    zprism(m, f'{k}@frame:drum_cap', ngon(12, .19), z1 - .08, z1 - .005, fixed, 'g_bronze')
    box(m, f'{k}@frame:lamp_lens', -.09, 1.16, z1 - .03, .09, 1.34, z1 + .004, fixed, 'lamp')     # warning lamp, flush
    lit = m.group('lamp_glow', fixed, origin=(0, AXG + 1.25, z1))
    box(m, 'lamp_lit', -.095, 1.155, z1 - .035, .095, 1.345, z1 + .006, lit, 'lamp_lit')
    nseg = 48                                      # cam groove on the drum: two bronze rails, the rollers run between
    hexa = [[3, 2, 1, 0], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]]
    for j in range(nseg):
        a0, a1 = 2 * math.pi * j / nseg, 2 * math.pi * (j + 1) / nseg
        for side, (d0, d1) in (('front', (-.09, -.05)), ('back', (.05, .09))):
            v = [(r * math.cos(a), AXG + r * math.sin(a), cam_z(a, fd) + dz) for dz in (d0, d1) for r, a in [(CAM[0], a0), (CAM[1], a0), (CAM[1], a1), (CAM[0], a1)]]
            R.vmesh(m, f'{k}@frame:cam_{side}_{j}', v, hexa, fixed, 'g_bronze_flat')
    zprism(m, f'{k}@cage:front_disc', ngon(16, DISC, 0, 0, math.pi / 16), z0 + .05, z0 + .15, rotor, 'g_steel', 'g_disc')
    zprism(m, f'{k}@cage:hub', ngon(12, .30), z0 + .15, .62, rotor, 'g_steel')
    for j in range(8):
        a = math.radians(22.5 + 45 * j)
        zprism(m, f'{k}@cage:tie_rod_{j}', ngon(8, .05, TIE_R * math.cos(a), TIE_R * math.sin(a)), z0 + .15, GZ - GEAR['half'], rotor, 'g_steel')
    G.annulus(m, f'{k}@cage:gear', GEAR['n'], GEAR['inner'], GEAR['root'], GZ - GEAR['half'], GZ + GEAR['half'], rotor, 'g_steel')
    gear_teeth(m, f'{k}@cage:gear_tooth', GEAR, 0, 0, rotor, -180 / GEAR['n'])    # gaps face the four corner pinions
    for cx, cy in cols:
        th = math.radians(SLOTS[(cx, cy)])
        c = np.array(slot_xy(cx, cy))
        tn = np.array([-math.sin(th), math.cos(th)])
        zprism(m, f'column@{cx},{cy}:chamber', rect_at(th, RB, CH, CH), z0, .5, rotor, 'g_chamber')
        for sd in (-1, 1):
            zprism(m, f'column@{cx},{cy}:rail_{"l" if sd < 0 else "r"}', rect_at(th, RB, .20, .02, *(tn * sd * .29)), .5, 2.5, rotor, 'g_iron')
        bg = m.group(f'bolt_{cx}_{cy}', rotor, origin=(0, AXG, 0))
        zf = BOLT_C                                 # rest pose: mid stroke; the clip moves it by A cos(angle - feed)
        zprism(m, f'bolt@{cx},{cy}:head', rect_at(th, RB, BH, BH), zf, zf + .10, bg, 'g_steel')
        zprism(m, f'bolt@{cx},{cy}:body', rect_at(th, RB, BBH, BBH), zf + .10, zf + BOLT_LEN, bg, 'g_bolt')
        zprism(m, f'bolt@{cx},{cy}:roller', rect_at(th, (ROLLER_IN + RB - BBH) / 2, (RB - BBH - ROLLER_IN) / 2, .05), zf + ROLLER_AT - .05, zf + ROLLER_AT + .05, bg, 'g_bronze')
        sg = m.group(f'shell_{cx}_{cy}', bg, origin=(c[0], AXG + c[1], zf - .5))
        cbcms_shell(m, f'shell@{cx},{cy}:cbcms_shell', (c[0], AXG + c[1], zf - .5), radial_axes(SLOTS[(cx, cy)]), sg)
        meta['bolts'].append((f'bolt_{cx}_{cy}', th, f'bolt@{cx},{cy}:body', f'shell_{cx}_{cy}'))


# ---------------------------------------------------------------- animation
W = 360.0


def rotor_sign(d, meta):
    gname, th, ename, _ = meta['bolts'][0]
    a = s.rig.clip(d, '_sg', 1, {'rotor': {'rotation': [(0, [0, 0, 30])]}})
    c = next(e for e in s.scene(d, a, 0) if e['name'] == ename)['_points'].mean(0) / 16
    d['animations'].remove(a)
    turned = math.degrees(math.atan2(c[1] - AXG, c[0])) - math.degrees(th)
    return 1 if abs(((turned - 30) + 180) % 360 - 180) < 2 else -1


def progress(th_deg, t, sign, fd):
    """Degrees travelled since the feed station (0 = at the feeder, 180 = at the firing position)."""
    return (sign * (th_deg - fd) + W * t) % 360


def motion(d, meta):
    sign = meta['sign'] = rotor_sign(d, meta)
    fd = meta['feed_deg']
    T = 3 * 360 / W
    times = np.round(np.arange(0, T + 1e-9, .02), 4)
    ang = lambda t: W * t
    ch = {'rotor': {'rotation': [(float(t), [0, 0, ang(t)]) for t in times]}}
    for gname, th, _, shell in meta['bolts']:
        thd = math.degrees(th)
        ch[gname] = {'position': [(float(t), [0, 0, A * math.cos(math.radians(thd + sign * ang(t) - fd)) * 16]) for t in times]}
        edges = sorted({0.0, T} | {round(tb + e, 6) for k in range(-1, 8) for p in (0, 180)
                                     for tb in [((p - sign * (thd - fd)) % 360 + 360 * k) / W] if 0 < tb < T for e in (-1e-4, 1e-4)})
        ch[shell] = {'scale': [(float(t), [1.0] * 3 if progress(thd, t, sign, fd) < 180 else [.001] * 3) for t in edges]}
    for p in meta['pinions']:
        ch[p] = {'rotation': [(float(t), [0, 0, -ang(t) * GEAR['n'] / PIN['n']]) for t in times]}
    ch['lamp_glow'] = {'scale': [(0, [.001] * 3)]}
    clip = s.rig.clip(d, 'fire', T, ch)
    clip['loop'] = 'loop'
    return clip


def pose(d):
    return dict(clip=next(a for a in d['animations'] if a['name'] == 'fire'), t=0)


# ---------------------------------------------------------------- validation
def radial(p, cx=0., cy=0.):
    return np.hypot(p[:, 0] - cx, p[:, 1] - AXG - cy)


def rinterval(e):
    """z range and radial range [rmin, rmax] of an element (blocks); rmin 0 if it covers the axis."""
    p = R.edge_points(e)
    r = radial(p)
    lo, hi = p[:, :2].min(0), p[:, :2].max(0)
    covers = lo[0] < 0 < hi[0] and lo[1] < AXG < hi[1]
    return p[:, 2].min(), p[:, 2].max(), 0.0 if covers else float(r.min()), float(r.max())


def hull2(points):
    q = np.unique(np.round(points[:, :2] / 16, 6), axis=0)
    c = q.mean(0)
    return q[np.argsort(np.arctan2(q[:, 1] - c[1], q[:, 0] - c[0]))]


def sat_gap(A_, B_):
    """Largest separation of two convex polygons along their edge normals (> 0: apart)."""
    best = -np.inf
    for poly in (A_, B_):
        for i in range(len(poly)):
            e = poly[(i + 1) % len(poly)] - poly[i]
            n = np.array([-e[1], e[0]]) / np.linalg.norm(e)
            pa, pb = A_ @ n, B_ @ n
            best = max(best, pb.min() - pa.max(), pa.min() - pb.max())
    return best


def validate(b, d, meta):
    rep = {'build': b['name'], 'blocks': len(b['blocks']), 'feed_angle_deg': meta['feed_deg'], 'fire_angle_deg': (meta['feed_deg'] + 180) % 360}
    err, warn = check_build(b['blocks'], b['world'])
    rep['mode'] = mode_of(b['world'])
    rep['rule_errors'], rep['rule_warnings'] = err, warn
    assert not err, err
    sc = s.scene(d)
    groups = {g['name']: g for g in s.rig.groups(d['outliner'])}
    ids = lambda g: {c for x in s.rig.groups([g]) for c in x['children'] if isinstance(c, str)}
    rot_ids = ids(groups['rotor'])
    spin = set().union(*[ids(groups[p]) for p in meta['pinions']] or [set()])
    rotor = [(e['name'], rinterval(e)) for e in sc if e['uuid'] in rot_ids]
    fixed = [(e['name'], rinterval(e)) for e in sc if e['uuid'] not in rot_ids and e['uuid'] not in spin and e['name'] != 'lamp_lit']
    worst = (9.0, '', '')
    for fn, (fz0, fz1, fr0, fr1) in fixed:
        for rn, (rz0, rz1, rr0, rr1) in rotor:
            if rz1 <= fz0 + 1e-3 or rz0 >= fz1 - 1e-3:
                continue
            if ':roller' in rn and (':cam_front' in fn or ':cam_back' in fn):
                continue                                # bolt rollers run between the cam rails by design
            gap = max(fr0 - rr1, rr0 - fr1)
            if gap < worst[0]:
                worst = (gap, fn, rn)
    rep['rotor_to_fixed_min_gap_blocks'] = [round(worst[0], 3), worst[1], worst[2]]
    assert worst[0] > .005, worst
    body = [e for e in sc if not e['name'].startswith(('feeder@', 'mount_adapter@'))]   # "不要向外凸出"
    pts = np.concatenate([e['_points'] for e in body]) / 16
    rot_pts = np.concatenate([e['_points'] for e in sc if e['uuid'] in rot_ids]) / 16
    rep['envelope'] = {'max_abs_x_y_blocks': round(float(max(np.abs(pts[:, 0]).max(), np.abs(pts[:, 1] - AXG).max())), 3),
                       'rear_z': round(float(pts[:, 2].max()), 3), 'loader_rear_face_z': RL - .5,
                       'rotor_sweep_radius': round(float(radial(rot_pts).max()), 3)}
    assert rep['envelope']['max_abs_x_y_blocks'] <= 1.5 + 1e-3 and rep['envelope']['rear_z'] <= RL - .5 + .01, rep['envelope']
    assert rep['envelope']['rotor_sweep_radius'] < 1.5, rep['envelope']
    for label, pick in (('barrels', lambda q: q.endswith(',-1:cbcms_0')), ('chambers', lambda q: q.endswith(':chamber')),
                        ('bolt_heads', lambda q: q.endswith(':head') and q.startswith('bolt@'))):
        polys = [hull2(e['_points']) for e in sc if pick(e['name'])]
        gaps = [sat_gap(p, q) for i, p in enumerate(polys) for q in polys[i + 1:]]
        rep[f'{label}_min_gap_blocks'] = round(min(gaps), 3)
        assert min(gaps) > 0, (label, min(gaps))
    off = 0.0                                                   # barrel, chamber, bolt and shell of a column share one axis
    byname = {e['name']: e for e in sc}
    for gname, th, ename, shell in meta['bolts']:
        key = ename.split('@')[1].split(':')[0]
        want = np.array([*slot_xy(*map(int, key.split(','))), ]) + [0, AXG]
        bar = next(q for q in byname if q.endswith(f'@{key},-1:cbcms_0'))
        for q in (f'column@{key}:chamber', f'bolt@{key}:head', f'shell@{key}:cbcms_shell', bar):
            off = max(off, float(np.linalg.norm(byname[q]['_points'][:, :2].mean(0) / 16 - want)))
    rep['column_axis_offset_max_blocks'] = round(off, 4)
    assert off < 1e-3, off
    rep['gear_mesh'] = {'ring_gear_teeth': GEAR['n'], 'pinion_teeth': PIN['n'], 'centre_distance': round(CD, 3),
                        'tip_root_clearance': [round(CD - GEAR['tip'] - PIN['root'], 3), round(CD - PIN['tip'] - GEAR['root'], 3)]}
    assert min(rep['gear_mesh']['tip_root_clearance']) > 0
    fire = next(a for a in d['animations'] if a['name'] == 'fire')
    s0 = {e['name']: e['_points'] for e in s.scene(d, fire, 0)}
    s1 = {e['name']: e['_points'] for e in s.scene(d, fire, fire['length'])}
    moved = [q for q in s0 if not np.allclose(s0[q], s1[q], atol=2e-3)]
    assert not moved, moved[:4]
    fd, sign = meta['feed_deg'], meta['sign']
    roll, rear, shells = 0.0, -9.0, {}
    for t in np.linspace(0, fire['length'], 49):
        st = {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}
        for gname, th, ename, shell in meta['bolts']:
            body_ = st[ename]
            rear = max(rear, float(body_[:, 2].max()))
            assert body_[:, 2].max() <= GZ - .20 + 1e-3, (ename, t)
            ang = math.atan2(body_[:, 1].mean() - AXG, body_[:, 0].mean())
            rl = st[ename.replace(':body', ':roller')]
            roll = max(roll, abs(rl[:, 2].mean() - cam_z(ang, fd)))   # roller stays centred in the groove
    for gname, th, ename, shell in meta['bolts']:                      # the shell at the feeder and at the firing point
        thd = math.degrees(th)
        for p, where in ((1.0, 'feed'), (179.0, 'fire')):
            t = ((p - sign * (thd - fd)) % 360) / W
            st = {e['name']: e['_points'] / 16 for e in s.scene(d, fire, t)}
            sh = st[ename.replace('bolt@', 'shell@').replace(':body', ':cbcms_shell')]
            ch_ = st[ename.replace('bolt@', 'column@').replace(':body', ':chamber')]
            shells.setdefault(where, []).append([round(float(sh[:, 2].min()), 3), round(float(sh[:, 2].max()), 3)])
            if where == 'fire':                                         # whole shell inside the chamber, bolt in battery
                assert sh[:, 2].min() >= ch_[:, 2].min() - .01 and sh[:, 2].max() <= ch_[:, 2].max() + .01, (shell, sh[:, 2].min(), sh[:, 2].max())
                assert abs(st[ename.replace(':body', ':head')][:, 2].min() - ch_[:, 2].max()) < .01
            else:                                                       # clear of the chamber, in the feeder's layer
                assert sh[:, 2].min() >= ch_[:, 2].max() - .01 and sh[:, 2].max() <= 1.5 + .01, (shell, sh[:, 2].min())
    rep['shell_z_at_feed'] = shells['feed'][0]
    rep['shell_z_at_fire'] = shells['fire'][0]
    rep['bolt_rear_z_max'] = round(rear, 3)
    rep['roller_off_groove_centre_max_blocks'] = round(roll, 3)
    assert roll < .03, roll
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
    mags = [(cx, cy, z) for t_, cx, cy, z in b['blocks'] if t_ == 'magazine']
    if mags:
        dmin = min(math.hypot(max(abs(cx) - .5, 0), max(abs(cy) - .5, 0)) for cx, cy, z in mags)
        rep['magazine'] = {'blocks': len(mags), 'shells': len(mags) * MAG_CAP, 'nearest_to_axis_blocks': round(dmin, 3)}
        assert dmin > rep['envelope']['rotor_sweep_radius'], dmin
    allp = np.concatenate([e['_points'] for e in sc]) / 16
    rep['size_blocks'] = (allp.max(0) - allp.min(0)).round(2).tolist()
    rep['parts'] = len(sc)
    inputs = [(cx, cy) for t_, cx, cy, z in b['blocks'] if t_ == 'power_input']
    if rep['mode'] == 'standalone':
        rep['drive'] = {'shafts': [list(c[:3]) for t_, *c in b['world'] if t_ == 'shaft'], 'shaft_to_rotor': f'{GEAR_RATIO}:1',
                        'rotor_cap_rpm': ROTOR_MAX_RPM, 'shaft_rpm_at_cap': ROTOR_MAX_RPM * GEAR_RATIO,
                        'rounds_per_s_at_cap': round(ROTOR_MAX_RPM * meta['barrels'] / 60, 2), 'power_inputs': len(inputs)}
    else:
        rep['mount'] = mount_report(b, d)
    return rep


def convex2(p):
    """Convex hull of 2D points (monotone chain), counter-clockwise."""
    p = sorted(set(map(tuple, np.round(p, 6))))
    cross = lambda o, a, b_: (a[0] - o[0]) * (b_[1] - o[1]) - (a[1] - o[1]) * (b_[0] - o[0])
    lo, hi = [], []
    for q in p:
        while len(lo) >= 2 and cross(lo[-2], lo[-1], q) <= 0:
            lo.pop()
        lo.append(q)
    for q in reversed(p):
        while len(hi) >= 2 and cross(hi[-2], hi[-1], q) <= 0:
            hi.pop()
        hi.append(q)
    return np.array(lo[:-1] + hi[:-1])


def cbc_yoke_boxes():
    """CBC's rotating mount (turntable + yoke, rendered at mount + 1, yaws with the gun), read from the CBC jar, in the
    pivot's frame (pivot = centre of the block at mount + 2): list of (lo, hi) in blocks."""
    with zipfile.ZipFile(R.CBC_JAR) as z:
        d = R.cbc_json(z, 'assets/createbigcannons/models/block/cannon_mount/rotating_mount.json')
    return [(np.array(e['from']) / 16 - [.5, 1.5, .5], np.array(e['to']) / 16 - [.5, 1.5, .5]) for e in d['elements']]


def pitch_yz(p, deg):
    """Rotate (z, y) points about the pivot by deg (+ = muzzle up; forward is -z)."""
    a = math.radians(deg)
    z, y = p[:, 0], p[:, 1]
    return np.stack([z * math.cos(a) + y * math.sin(a), y * math.cos(a) - z * math.sin(a)], axis=1)


def gun_points_rel_pivot(b, d):
    """Every point of the gun (elements + magazine cells) relative to the pivot, without the adapter itself."""
    mz = next(z for t, cx, cy, z in b['blocks'] if t == 'mount_adapter')
    piv = np.array([0, AXG + ADAPTER_CY, mz])
    sc = s.scene(d)
    pts = [e['_points'] / 16 for e in sc if not e['name'].startswith('mount_adapter@')]
    for t, cx, cy, z in b['blocks']:
        if t == 'magazine':
            pts.append(np.array([[cx + dx, AXG + cy + dy, z + dz] for dx in (-.5, .5) for dy in (-.5, .5) for dz in (-.5, .5)]))
    ad = np.concatenate([e['_points'] / 16 for e in sc if e['name'].startswith('mount_adapter@')]) - piv
    return np.concatenate(pts) - piv, ad, mz


def mount_report(b, d):
    """On a CBC cannon_mount: the gun pitches about the adapter's centre.  (1) the adapter stays between CBC's yoke arms;
    (2) the rest of the gun never touches CBC's turntable / yoke at any pitch (convex hull of the gun's side view against
    each yoke part, conservative); (3) the pitch range over a flat deck level with the mount's top face."""
    pts, ad, mz = gun_points_rel_pivot(b, d)
    yoke = cbc_yoke_boxes()
    anchors = [(np.array([cx - .5, MOUNT_CY + 1 - ADAPTER_CY - .5, z - mz - .5]), np.array([cx + .5, MOUNT_CY + 1 - ADAPTER_CY + .5, z - mz + .5]))
               for t, cx, cy, z in b['world'] if t == 'taov_companion']          # TAOV turret anchor = companion + up
    arm_inner = min(min(abs(lo[0]), abs(hi[0])) for lo, hi in yoke if hi[0] <= 0 or lo[0] >= 0)
    assert np.abs(ad[:, 0]).max() <= arm_inner + 1e-6, 'adapter wider than the gap between CBC yoke arms'
    side = convex2(pts[:, [2, 1]])
    worst, worst_anchor = (9.0, 0), (9.0, 0)
    for deg in range(-85, 86):
        hull = pitch_yz(side, deg)
        for k, (lo, hi) in enumerate(yoke + anchors):
            rect = np.array([(lo[2], lo[1]), (hi[2], lo[1]), (hi[2], hi[1]), (lo[2], hi[1])])
            g = sat_gap(hull, rect)
            if k < len(yoke) and g < worst[0]:
                worst = (g, deg)
            elif k >= len(yoke) and g < worst_anchor[0]:
                worst_anchor = (g, deg)
    assert worst[0] > 0 and worst_anchor[0] >= 0, (worst, worst_anchor)
    deck = -1.5                                         # top face of the mount block (mount + 1 bottom) relative to the pivot
    lim = {}
    for sign, key in ((1, 'elevation_deg'), (-1, 'depression_deg')):
        a = 0
        while a < 90 and pitch_yz(pts[:, [2, 1]], sign * (a + 1))[:, 1].min() >= deck:
            a += 1
        lim[key] = a
    lowest = float(pts[:, 1].min())
    return {'adapter_cell': [0, ADAPTER_CY, mz], 'cbc_mount_cell': [0, MOUNT_CY, mz], 'empty_cell_for_cbc_yoke': [0, MOUNT_CY + 1, mz],
            'pivot_below_bore_axis_blocks': -ADAPTER_CY, 'gun_bottom_above_pivot_blocks': round(lowest, 3),
            'adapter_half_width': round(float(np.abs(ad[:, 0]).max()), 3), 'cbc_yoke_arm_inner_x': round(arm_inner, 3),
            'cbc_yoke_min_gap_over_pitch_-85_85': [round(worst[0], 3), worst[1]],
            **({'taov_anchor_min_gap_over_pitch_-85_85': [round(worst_anchor[0], 3), worst_anchor[1]]} if anchors else {}),
            'gun_half_width_x': round(float(np.abs(pts[:, 0]).max()), 3),
            'pitch_over_flat_deck_at_mount_top': lim}


# ---------------------------------------------------------------- exports
def export_blocks(b, d, full):
    """OBJs in each block's own cell frame (cell min corner = origin; parts may overhang).  The formed loader is in the
    3x3x4 multiblock frame (min corner = origin).  CBCMS barrels / shells are not exported (their blocks render)."""
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    ours = lambda e: 'cbcms' not in e['name']
    picks = {'power_input': (1, 1, RL - 1), 'spine': (0, 0, -1), 'clamp_spine': (0, 0, -2), 'spine_front': (0, 0, -5),
             'feeder': (0, 2, 1), 'mount_adapter': (0, ADAPTER_CY, 2)}
    files = {}
    for name, (cx, cy, z) in picks.items():
        prefix = bid(at[(cx, cy, z)], cx, cy, z) + ':'
        part = R.subset(d, lambda e, p=prefix: e['name'].startswith(p) and ours(e))
        part['animations'] = []
        R.obj(R.translated(part, [-(cx - .5), -(AXG + cy - .5), -(z - .5)]), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj'
    mb = [1.5, -(AXG - 1.5), .5]
    for name, keep in [('receiver_formed_frame', lambda e: e['name'].startswith('receiver@frame') or e['name'] == 'lamp_lit'),
                       ('receiver_formed_cage', lambda e: e['name'].startswith('receiver@cage')),
                       ('receiver_column', lambda e: e['name'].startswith('column@0,-1:')),
                       ('receiver_bolt', lambda e: e['name'].startswith('bolt@0,-1:'))]:
        part = R.subset(d, keep)
        part['animations'] = []
        R.obj(R.translated(part, mb), f'kit_{name}', 'giant_rotary_cannon_kit')
        files[name] = f'kit_{name}.obj (3x3x4 multiblock frame)'
    files['power_input'] += ' (rear-layer corner cell; formed look: pinion + motor, shaft end flush with the rear face)'
    files['clamp_spine'] += f' (clamp disc, 16-gon r {DISC})'
    files['receiver_column'] += '; per barrel column at slot (0,-1): chamber + tray rails; other slots = turned about the axis'
    files['receiver_bolt'] += '; at mid stroke (z 1.0); moves by 0.5 cos(angle - feed angle)'
    files['feeder'] += ' (top-face feeder; chute walls, corner posts, cradle; the waiting shell is the CBCMS block model)'
    files['mount_adapter'] += ' (cell (0,-2,z) under the loader; plate, saddle, gussets, pivot pin through the cell centre; within x +-0.5)'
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


LOADER = ('receiver@', 'bolt@', 'column@', 'shell@', 'power_input@')


def magazine_scene(m, b):
    """The magazine: ammo-box blocks (block min corners), joined exactly like the ammo box multipart."""
    return R.crate_scene(m, [(cx - .5, AXG + cy - .5, z - .5) for t, cx, cy, z in b['blocks'] if t == 'magazine'], (99, 99, 99))


# ---------------------------------------------------------------- world blocks for previews (CBC mount, Create shaft, TAOV)
def create_tex(rel):
    key = f'cbc:assets/create/textures/{rel}.png'
    if key not in R.TEXTURES:
        with zipfile.ZipFile(R.CREATE_JAR) as z:
            raw = z.read(f'assets/create/textures/{rel}.png')
        R.SOURCES[f'assets/create/textures/{rel}.png'] = hashlib.sha256(raw).hexdigest()
        im = Image.open(io.BytesIO(raw)).convert('RGBA')
        R.TEXTURES[key] = im.crop((0, 0, im.width, im.width))        # first frame if animated
    return key


def create_shaft(m, name, cx, cy, z, g):
    """Create shaft block lying along the gun axis (4 px square, its own axis textures)."""
    side, end = create_tex('block/axis'), create_tex('block/axis_top')
    tex_cuboid(m, name, (cx, AXG + cy, z), radial_axes(0), (.125, .125, .5),
               {'n3': (end, (6, 6, 10, 10)), 'p3': (end, (6, 6, 10, 10)), 'side': (side, (6, 0, 10, 16))}, g)


def cbc_mount_models(m, mz, g, ga):
    """What CBC's CannonMountBlockEntityRenderer draws, from the CBC jar: the cannon_mount block at (0,-4,mz), the
    rotating mount (turntable + yoke, yaw only) at mount + 1 and the carriage axle at mount + 2 (yaw + pitch; group ga:
    it runs through the adapter's pivot pin and out through the yoke arms, |x| <= 0.75, r 0.125)."""
    with zipfile.ZipFile(R.CBC_JAR) as z:
        for path, cy, grp in (('cannon_mount/cannon_mount', MOUNT_CY, g), ('cannon_mount/rotating_mount', MOUNT_CY + 1, g),
                              ('cannon_carriage/carriage_axle', MOUNT_CY + 2, ga)):
            n0 = len(m.elements)
            R.import_cbc(m, z, f'assets/createbigcannons/models/block/{path}.json', grp, AXG + cy - .5)
            for e in m.elements[n0:]:
                e['vertices'] = {k: [v[0], v[1], v[2] + mz * 16] for k, v in e['vertices'].items()}
                for key in ('from', 'to'):
                    if key in e:
                        e[key][2] += mz * 16


def preview_model(b, samples=False):
    """The same gun as add_build plus the world blocks around it (own model / atlas, never exported: CBC and Create
    textures stay out of our atlas)."""
    m, meta = add_build(b, samples=samples)
    wg = m.group('world', origin=(0, 0, 0))
    for t, cx, cy, z in b['world']:
        if t == 'shaft':
            for k in range(2):                                     # the required cell right behind + one more
                create_shaft(m, f'shaft@{cx},{cy},{z + k}', cx, cy, z + k, wg)
        elif t == 'cbc_mount':
            cbc_mount_models(m, z, wg, m.group('cbc_axle', origin=(0, 0, 0)))
    full = copy.deepcopy(m.data(f'giant_kit_{b["name"]}_preview'))
    d = R.only(full, ('gun',))
    motion(d, meta)
    return b, m, d, meta, full


def caption2(im, title, sub):
    """R.caption with the subtitle wrapped to the image width."""
    from PIL import ImageFont
    f1, f2 = (ImageFont.truetype(R.FONT, n) if R.FONT else ImageFont.load_default() for n in (25, 16))
    lines, cur = [], ''
    for ch in sub:
        if f2.getlength(cur + ch) > im.width - 44:
            lines.append(cur)
            cur = ch.lstrip()
        else:
            cur += ch
    lines.append(cur)
    head = 58 + 22 * len(lines)
    out = Image.new('RGB', (im.width, im.height + head), '#dfe6e8')
    out.paste(im, (0, head))
    d = ImageDraw.Draw(out)
    d.text((22, 9), title, font=f1, fill='#283b42')
    for i, line in enumerate(lines):
        d.text((22, 46 + 22 * i), line, font=f2, fill='#536b70')
    return out


def blank(d):
    return {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}


def cell_box(m, cx, cy, z, name, style, inset=0.0):
    return G.placeholder(m, (cx - .5 + inset, AXG + cy - .5 + inset, z - .5 + inset), (cx + .5 - inset, AXG + cy + .5 - inset, z + .5 - inset), name, style)


def world_scene(m, b, full, axle=True):
    """Around the gun: shafts / CBC mount (models), TAOV companion (placeholder); a grey stand when standalone."""
    out = s.scene(R.only(full, ('world',)))
    if axle and mode_of(b['world']) == 'mount':
        out += s.scene(R.only(full, ('cbc_axle',)))
    for t, cx, cy, z in b['world']:
        if t == 'taov_companion':
            out.append(cell_box(m, cx, cy, z, 'taov_companion', 'g_bronze'))
    if mode_of(b['world']) == 'standalone':
        out += stand(m)
    return out


def pitched(els, deg, pivot):
    """Scene elements rotated about the x axis through pivot (blocks); + = muzzle up."""
    out = []
    for e in els:
        p = e['_points'] / 16 - pivot
        q = pitch_yz(p[:, [2, 1]], deg)
        p[:, 2], p[:, 1] = q[:, 0], q[:, 1]
        out.append(dict(e, _points=(p + pivot) * 16))
    return out


def mounted_scene(m, d, b, full, deg):
    """Gun + magazine pitched about the adapter's centre, on the (unpitched) CBC mount and yoke."""
    mz = next(z for t, cx, cy, z in b['blocks'] if t == 'mount_adapter')
    gun = s.scene(d, **pose(d)) + magazine_scene(m, b) + s.scene(R.only(full, ('cbc_axle',)))
    return pitched(gun, deg, np.array([0, AXG + ADAPTER_CY, mz])) + world_scene(m, b, full, axle=False)


def taov_shell(m, mz):
    """TAOV structure turret sketch, cut away on the near side: the anchor (companion + up, x -1) and a shell glued to
    it on the gun's sides only (|x| >= 2 never meets the 3-wide gun at any pitch); under the gun a 3-wide slot stays
    open (its loader / barrels swing through there).  Placeholders only: the player builds the shell."""
    out = [cell_box(m, -1, MOUNT_CY + 1, mz, 'taov_anchor', 'g_taov')]
    side = [(-2, y, z) for y in range(MOUNT_CY + 1, 2) for z in range(mz - 3, mz + 2)]
    for i, c in enumerate(side):
        out.append(cell_box(m, *c, f'taov_shell_{i}', 'g_taov', .01))
    return out


def mode_views(pm):
    """modes.png: the same gun used standalone (shafts) / on a CBC cannon mount / in a TAOV structure turret."""
    alone, mount, taov = pm['alone'], pm['B'], pm['taov']
    panels = []
    b, m, d, meta, full = alone
    ext = magazine_scene(m, b) + world_scene(m, b, full)
    panels.append((R.render(d, m.atlas.image, [-.95, .6, 1.0], (640, 560), extra=ext, **pose(d)),
                   '① 单独搭：传动轴从后面插进动力输入',
                   f'后层四个角的轴口；Create 传动轴放在正后面那格、顺炮管方向；轴:转子 = {GEAR_RATIO}:1，'
                   f'轴 {ROTOR_MAX_RPM * GEAR_RATIO} rpm 封顶 = 每秒 {ROTOR_MAX_RPM * 8 // 60} 发'))
    b, m, d, meta, full = mount
    panels.append((R.render(blank(d), m.atlas.image, [1, .5, -1.1], (640, 560),
                            extra=mounted_scene(m, d, b, full, 25)),
                   '② 装上 CBC 火炮底座（仰 25°）',
                   '从下往上：CBC 火炮底座 → 空一格（CBC 自己的转台和叉架）→ 炮座接口 → 装弹机。红石 / TAOV / 控制器激活，'
                   '整门炮连弹药库一起变成底座的装配体；不接轴'))
    b, m, d, meta, full = taov
    mz = next(z for t, cx, cy, z in b['blocks'] if t == 'mount_adapter')
    panels.append((R.render(blank(d), m.atlas.image, [1, .65, -.75], (640, 560),
                            extra=mounted_scene(m, d, b, full, 0) + taov_shell(m, mz)),
                   '③ TAOV 结构炮塔（近侧剖开）',
                   '底座旁边放 cannon_companion（铜色），炮塔外壳（蓝灰）全用强力胶粘在它上面那格（锚点）。外壳只放在炮的两侧'
                   '和俯仰扫不到的地方，炮下面 3 格宽的槽留空；不要粘到炮上'))
    cards = [caption2(im, title, sub_) for im, title, sub_ in panels]
    sheet = Image.new('RGB', (3 * 640, max(c.height for c in cards)), '#dfe6e8')
    for i, c in enumerate(cards):
        sheet.paste(c, (i * 640, 0))
    sheet.save(OUT / 'modes.png')


def mount_pitch(pm, rep):
    """mount_pitch.png: side views on the CBC mount at depression, level and high elevation (CBC's yoke never touches)."""
    b, m, d, meta, full = pm['B']
    lim = rep['mount']['pitch_over_flat_deck_at_mount_top']
    angles = [-lim['depression_deg'], 0, 45, min(80, lim['elevation_deg'])]
    mz = rep['mount']['adapter_cell'][2]
    top = AXG + MOUNT_CY + .5                                   # deck level with the mount's top face (thin slab)
    deck = [G.placeholder(m, lo, hi, f'deck_{i}') for i, (lo, hi) in enumerate([
        ((-2, top - .12, mz - 9), (2, top, mz - .5)), ((-2, top - .12, mz + .5), (2, top, mz + 4)),
        ((-2, top - .12, mz - .5), (-.5, top, mz + .5)), ((.5, top - .12, mz - .5), (2, top, mz + .5))])]
    sets = [(deg, mounted_scene(m, d, b, full, deg) + deck) for deg in angles]
    bounds = np.concatenate([e['_points'] for _, els in sets for e in els])
    empty = blank(d)
    strip = Image.new('RGB', (4 * 480, 620), '#dfe6e8')
    for i, (deg, els) in enumerate(sets):
        im = R.render(empty, m.atlas.image, [1, .12, -.05], (480, 520), extra=els, bounds=bounds)
        sub_ = {0: '俯仰中心 = 炮座接口中心（炮膛轴线下 2 格）'}.get(deg, '炮身离 CBC 叉架最近 '
                                                                f'{rep["mount"]["cbc_yoke_min_gap_over_pitch_-85_85"][0]:.2f} 格（±85° 内）')
        if deg < 0:
            sub_ = f'俯角到 {-deg}° 炮口碰到和底座顶面齐平的平台'
        elif deg == angles[-1]:
            sub_ = f'这个平台上最大仰 {lim["elevation_deg"]}°（再往上炮尾碰平台）；叉架始终碰不到'
        strip.paste(caption2(im, f'{"仰" if deg > 0 else "俯" if deg < 0 else "平"} {abs(deg)}°', sub_), (i * 480, 0))
    strip.save(OUT / 'mount_pitch.png')


def kit_sheet(m, d, b, full):
    tex = m.atlas.image
    at = {(cx, cy, z): t for t, cx, cy, z in b['blocks']}
    sub = lambda cell: R.subset(d, lambda e, p=bid(at[cell], *cell) + ':': e['name'].startswith(p))
    loader = R.subset(d, lambda e: e['name'].startswith(LOADER) or e['name'] == 'lamp_lit')
    sample = lambda kind: R.subset(full, lambda e, p=f'sample_{kind}:': e['name'].startswith(p))
    column = R.subset(d, lambda e: e['name'].startswith(('column@0,1:', 'bolt@0,1:', 'shell@0,1:')))   # the column at the feeder
    corner = (1, 1, RL - 1)
    front, back = [1, .7, -1.1], [1, .7, 1.1]
    panels = [(None, casing_scene(m, [(0, 0, 0)]), front, '机匣外壳（单块）', '放满 3×3×4 = 36 格成型'),
              (None, casing_scene(m, [corner], [corner]), back, '动力输入（单块，未成型）', '外壳一样，后面有齐平的轴口'),
              (sub(corner), [], front, '动力输入（成型后）', '后层角上：小齿轮 + 电机，轴口在后板上'),
              (loader, [], front, '装弹机（成型后）', '每列：炮腔 + 托弹槽 + 闭锁机'),
              (sub((0, 0, -2)), [], front, '主轴 / 管箍主轴', '中心一列一格一节；管箍是一片箍盘'),
              (sub((0, 2, 1)), [], front, '供弹器', '装弹机某一面正中、第 2 层；只放一个'),
              (sample('barrel_thin'), [], front, 'CBCMS 细钢单管炮管', '6 像素见方；主轴周围 8 格都能放'),
              (sample('barrel_wide'), [], front, 'CBCMS 宽钢单管炮管', '8 像素见方'),
              (sample('barrel_large'), [], front, 'CBCMS 超宽钢单管炮管', '10 像素见方'),
              (None, R.crate_scene(m, [(30, 0, 0)], (99, 99, 99)), front, '弹药库（单块）', f'同款弹药箱方块；每块装 {MAG_CAP} 发标准炮弹'),
              (sub((0, ADAPTER_CY, 2)), [], front, '炮座接口（上炮座用）', '挂在装弹机底面正中下面；CBC 叉架夹它'),
              (column, [], [1, .5, -.6], '装弹机里的一列（自动）', '供弹位：炮腔 + 托弹槽上的炮弹 + 闭锁机')]
    sheet = Image.new('RGB', (6 * 360, 2 * 440), (232, 236, 238))
    empty = {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}
    cell = lambda cx: np.array([[x, y, z] for x in (cx - .5, cx + .5) for y in (0, 1) for z in (-.5, .5)]) * 16
    for i, (part, extra, view, title, sub_) in enumerate(panels):
        if not title:
            continue
        kw = {'bounds': cell(20 + 2 * (i - 6))} if 6 <= i <= 8 else {}          # the three barrels at one scale (one block)
        if part is not None and (part is loader or part is column):
            kw.update(pose(d))
        im = R.render(part if part is not None else empty, tex, view, (360, 360), extra=extra, **kw)
        sheet.paste(R.caption(im, title, sub_), ((i % 6) * 360, (i // 6) * 440))
    sheet.save(OUT / 'kit_blocks.png')


def build_steps(m, d, b, full):
    tex = m.atlas.image
    world = [e for e in world_scene(m, b, full) if e['name'] != 'stand_placeholder']
    cells = [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)]
    casing = casing_scene(m, cells, motor_cells(b))
    allp = np.concatenate([e['_points'] for e in s.scene(d)] + [e['_points'] for e in casing])
    pick = lambda types: R.subset(d, lambda e, ty=types: e['name'].split('@')[0] in ty or (e['name'] == 'lamp_lit' and 'receiver' in ty))
    empty = {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}
    loader = ('receiver', 'bolt', 'column', 'shell', 'power_input')
    mag = magazine_scene(m, b)
    allp = np.concatenate([allp] + [e['_points'] for e in mag + world])
    steps = [('① 放满 3×3×4（后层角上放动力输入）', empty, casing),
             ('② 成型：装弹机（炮腔、闭锁机、齿圈在里面）', pick(loader), []),
             ('③ 中心放主轴，周围 8 格放 CBCMS 钢管', pick(loader + ('spine', 'clamp_spine') + tuple(BARRELS)), []),
             ('④ 装供弹器，上面拼弹药库，后面接传动轴', d, mag + world)]
    row = Image.new('RGB', (4 * 520, 520))
    for i, (title, part, extra) in enumerate(steps):
        im = R.render(part, tex, [1, .6, .5], (520, 440), extra=extra, bounds=allp, **pose(d))
        row.paste(caption2(im, title, f'{b["title"]} · {use_label(b)}'), (i * 520, 0))
    row.save(OUT / 'build_steps.png')
    cut = R.subset(d, lambda e: e['name'].startswith(LOADER) and not e['name'].startswith((
        'receiver@frame:gusset', 'receiver@frame:ring_', 'receiver@frame:post', 'receiver@frame:rear', 'receiver@frame:lamp', 'receiver@frame:drum_cap')))
    both = Image.new('RGB', (1600, 680))
    both.paste(R.caption(R.render(empty, tex, [1, .6, -.9], (800, 600), extra=casing),
                         '放满 36 格（未成型）', '像弹药箱一样拼成一个大箱，外框线只在外露的棱上；后层角上的动力输入外观相同'), (0, 0))
    both.paste(R.caption(R.render(cut, tex, [.8, .55, .9], (800, 600), **pose(d)), '成型后：装弹机（去掉后板和框架，从后面看）',
                         '每列：炮腔（最前）→ 托弹槽 → 闭锁机；顶部那列在供弹位，底部那列在击发位；中间是固定凸轮鼓'), (800, 0))
    both.save(OUT / 'receiver_multiblock.png')


def magazine_views(m, d, b, full):
    """The magazine closed, and cut open (blocks removed, the shells they hold shown, 4 per block)."""
    tex = m.atlas.image
    mag = magazine_scene(m, b)
    ground = world_scene(m, b, full)
    load = s.scene(R.only(full, ('magazine_load',)))
    nm = sum(t == 'magazine' for t, *_ in b['blocks'])
    bounds = np.concatenate([e['_points'] for e in s.scene(d)] + [e['_points'] for e in mag])
    view = [-1, .75, -.7]
    both = Image.new('RGB', (2 * 800, 680))
    both.paste(R.caption(R.render(d, tex, view, (800, 600), extra=ground + mag, bounds=bounds, **pose(d)), '炮身上面拼弹药库（同款弹药箱方块）',
                         f'{nm} 块 = {nm * MAG_CAP} 发；要贴着供弹器，形状、层数由你定'), (0, 0))
    both.paste(R.caption(R.render(d, tex, view, (800, 600), extra=ground + load, bounds=bounds, **pose(d)), f'剖开：每块 {MAG_CAP} 发（2×2，顺着炮轴放）',
                         '炮弹从两边、上面滑进中间的供弹器，供弹器把它放上转到顶部的托弹槽'), (800, 0))
    both.save(OUT / 'magazine.png')


def loading_cycle(d, meta, b):
    """One barrel column at three points of its turn, each rotated back to the feeder's side so the same camera sees it
    side-on; the cam groove is rotated with it (so the part of the groove under the roller is the one shown)."""
    fire = pose(d)['clip']
    fd, sign = meta['feed_deg'], meta['sign']
    key = next(c for c, a in SLOTS.items() if a == fd)
    kind = b['kind']
    tex_ = None
    phases = [(0, '① 供弹位：闭锁机退到底', '供弹器把一发标准炮弹放上托弹槽，炮弹前端离炮腔还有一点'),
              (90, '② 转过 90°：推进一半', '凸轮槽带着滚轮往前，闭锁机把炮弹往炮腔里推'),
              (179, '③ 转到对面：击发位', '炮弹整发在炮腔里，闭锁机顶住炮腔后端击发；不退弹壳')]
    prefixes = (f'column@{key[0]},{key[1]}:', f'bolt@{key[0]},{key[1]}:', f'shell@{key[0]},{key[1]}:', f'{kind}@{key[0]},{key[1]},-1:',
                'receiver@frame:drum', 'receiver@frame:cam_')
    sets = []
    for p, title, sub_ in phases:
        t = ((p - sign * (SLOTS[key] - fd)) % 360) / W
        phi = math.radians(-sign * p)                       # rotate the column back to the feed angle
        rm = np.array([[math.cos(phi), -math.sin(phi)], [math.sin(phi), math.cos(phi)]])
        els = []
        for e in s.scene(d, fire, t):
            if not (e['name'].startswith(prefixes) or (p == 0 and e['name'].startswith('feeder@'))):
                continue
            q = dict(e)
            pts = e['_points'].copy()
            xy = pts[:, :2] / 16 - [0, AXG]
            if not e['name'].startswith('feeder@'):
                xy = xy @ rm.T
            pts[:, :2] = (xy + [0, AXG]) * 16
            q['_points'] = pts
            els.append(q)
        sets.append((els, title, sub_))
    bounds = np.concatenate([e['_points'] for els, _, _ in sets for e in els])
    view = [-math.sin(math.radians(fd)) * 1.0 + .25, math.cos(math.radians(fd)) + .35, -.35]
    strip = Image.new('RGB', (1500, 560))
    empty = {'elements': [], 'outliner': [], 'animations': [], 'textures': d['textures']}
    for i, (els, title, sub_) in enumerate(sets):
        strip.paste(R.caption(R.render(empty, LOADING_TEX[0], view, (500, 480), extra=els, bounds=bounds), title, sub_), (i * 500, 0))
    strip.save(OUT / 'loading_cycle.png')


LOADING_TEX = [None]


def previews(pm, reports, quick):
    """pm: preview models (gun + world blocks) by name: A, B, C, alone (B standalone), taov (B in a TAOV turret)."""
    panels = []
    for key in ('A', 'B', 'C'):
        b, m, d, meta, full = pm[key]
        tex = m.atlas.image
        nm = sum(t == 'magazine' for t, *_ in b['blocks'])
        ext = world_scene(m, b, full) + magazine_scene(m, b)
        how = '后面接 Create 传动轴，灰色底座只是占位' if mode_of(b['world']) == 'standalone' else '下面是 CBC 自己的火炮底座、转台和叉架'
        caption2(R.render(d, tex, [1, .55, -1.15], (900, 620), extra=ext, **pose(d)), f'巨型转管机炮 {b["name"]} · {use_label(b)}',
                 f'{b["title"]} · {len(b["blocks"])} 个方块（含装弹机 36 格、弹药库 {nm} 块 = {nm * MAG_CAP} 发）· '
                 f'炮管 CBCMS {BARRELS[b["kind"]][1]} · {how}').save(OUT / f'build_{b["name"]}.png')
        panels.append(caption2(R.render(d, tex, [1, .55, -1.15], (600, 440), extra=ext, **pose(d)), f'{b["name"]} · {use_label(b)}',
                               f'{b["title"]} · {len(b["blocks"])} 个方块 · 弹药库 {nm * MAG_CAP} 发'))
    sheet = Image.new('RGB', (1800, max(q.height for q in panels)), '#dfe6e8')
    for i, p in enumerate(panels):
        sheet.paste(p, (i * 600, 0))
    sheet.save(OUT / 'builds_compared.png')
    mode_views(pm)
    mount_pitch(pm, next(r for r in reports if r['build'] == 'B'))
    b, m, d, meta, full = pm['alone']
    tex = m.atlas.image
    R.caption(R.render(d, tex, [-.9, .75, .9], (1200, 820), extra=world_scene(m, b, full) + magazine_scene(m, b), **pose(d)),
              '后上方：上面是 2 层弹药库，后板齐平；传动轴从后面插进四个角',
              '弹药库包住顶面正中的供弹器；四个角是动力输入，单独搭时 Create 传动轴顺炮管方向插进后板的轴口（装上火炮底座就不用轴）').save(OUT / 'build_B_rear.png')
    b, m, d, meta, full = pm['B']
    tex = m.atlas.image
    LOADING_TEX[0] = tex
    magazine_views(m, d, b, full)
    inner = R.subset(d, lambda e: e['name'].startswith(('receiver@cage:gear', 'power_input@', 'receiver@frame:rear', 'receiver@frame:lamp',
                                                           'receiver@frame:drum')) or e['name'] == 'lamp_lit')
    R.caption(R.render(inner, tex, [.7, .6, -1.0], (1200, 820), **pose(d)), '驱动在装弹机最后一层里（剖开看）',
              '转子后端一圈 32 齿齿圈；四个角的动力输入各带一个 8 齿小齿轮（4:1），轴口在后板上；中间固定的凸轮鼓穿过齿圈固定在后板上').save(OUT / 'drive_inside.png')
    loading_cycle(d, meta, b)
    kit_sheet(m, d, b, full)
    build_steps(pm['A'][1], pm['A'][2], pm['A'][0], pm['A'][4])
    if quick:
        return
    fire = pose(d)['clip']
    ext = magazine_scene(m, b) + world_scene(m, b, full)
    bounds = np.concatenate([e['_points'] for e in s.scene(d)] + [e['_points'] for e in ext])
    frames = []
    for t in np.arange(0, 1.0, .04):
        im = R.render_fx(d, tex, [1, .4, -.25], (900, 600), fire, t, bounds=bounds, heat=0, extra=ext)
        frames.append(R.caption(im, f'组装后整体转动 · {b["name"]} · {use_label(b)}', '弹药库把炮弹送进供弹器，顶部放上托弹槽，转半圈推进炮腔，在底部击发；不退弹壳'))
    frames[0].save(OUT / 'animation.gif', save_all=True, append_images=frames[1:], duration=60, loop=0, optimize=True)


# ---------------------------------------------------------------- game assets (ROT-2b)
GAME = R.ROOT / 'src/main/resources/assets/radaraddon'
GTEX = 'radaraddon:block/rotary_giant/kit'


def write_obj(els, name, xf):
    """OBJ from scene elements (points in blocks after xf), sharing kit.mtl; plus its forge:obj model JSON.  Same vertex /
    uv conventions as R.obj (the showcase rendered these correctly in the real game)."""
    mdir = GAME / 'models/block/rotary_giant'
    mdir.mkdir(parents=True, exist_ok=True)
    lines = ['mtllib radaraddon:models/block/rotary_giant/kit.mtl', 'usemtl surface']
    idx = 1
    for e in els:
        lines.append('o ' + e['name'].replace(' ', '_'))
        for key, face in e.get('face_indices', s.core.FACES).items():
            if key not in e['faces']:
                continue
            pts = xf(e['_points'][list(face)] / 16)
            uv = s.uvcoords(e, key)
            lines += ['v ' + ' '.join(f'{v:.6f}' for v in q) for q in pts]
            lines += [f'vt {u / R.ATLAS_SIZE:.7f} {1 - v / R.ATLAS_SIZE:.7f}' for u, v in uv]
            for tri in R.triangles((pts * 16).tolist()):
                lines.append('f ' + ' '.join(f'{idx + j}/{idx + j}' for j in tri))
            idx += len(face)
    (mdir / f'{name}.obj').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    (mdir / f'{name}.json').write_text(json.dumps({
        'parent': 'minecraft:block/block', 'loader': 'forge:obj', 'model': f'radaraddon:models/block/rotary_giant/{name}.obj',
        'automatic_culling': False, 'flip_v': True, 'shade_quads': True, 'render_type': 'minecraft:cutout',
        'textures': {'tex': GTEX, 'particle': GTEX}}, indent=1), encoding='utf-8')
    return name


def rot_z(deg, cx=0.0, cy=0.0):
    a = math.radians(deg)
    m = np.array([[math.cos(a), -math.sin(a)], [math.sin(a), math.cos(a)]])

    def f(p):
        q = p.copy()
        q[:, :2] = (p[:, :2] - [cx, cy]) @ m.T + [cx, cy]
        return q
    return f


def shift(dx, dy, dz):
    return lambda p: p + [dx, dy, dz]


def export_game(models):
    """Everything the game needs, written into src/main/resources/assets/radaraddon (ROT-2b):
    formed parts (rendered by the loader's block entity) in the AXIS frame: gun facing north, x right, y up, rotor axis
    along z through (0, 0), the loader's front-centre cell (0,0,0) centred on the origin; unformed block models in their
    cell frame (min corner = origin, gun facing north); the kit atlas (CBCMS tiles grey); casing / power-input faces;
    blockstates and item models.  Returns the numbers the renderer hardcodes (GiantParts.java)."""
    byname = {b['name']: (b, d) for b, m, d, meta, full in models}
    (bB, dB), (bC, dC) = byname['B'], byname['C']
    mB = next(m for b, m, *_ in models if b['name'] == 'B')
    scB, scC = s.scene(dB), s.scene(dC)
    axis = shift(0, -AXG, 0)
    pick = lambda sc, f: [e for e in sc if f(e['name'])]
    corner = lambda n, x, y: n == f'receiver@frame:rear_{x}_{y}' or n.startswith(f'receiver@frame:rear_{x}_{y}_')
    is_corner = lambda n: any(corner(n, x, y) for x in (-1, 1) for y in (-1, 1))
    groups = {g['name']: g for g in s.rig.groups(dB['outliner'])}
    pin = {c for x in s.rig.groups([groups['pinion_1_1']]) for c in x['children'] if isinstance(c, str)}
    for sides_mask in range(16):                                   # all casing / power-input face tiles before anything is saved
        sides = ''.join(sd for i, sd in enumerate('BLRT') if sides_mask >> i & 1) or '0'
        for kind in ('case', 'port'):
            mB.atlas.tile(f'g_{kind}_' + sides, 16, 16)
    out = {}
    out['frame'] = write_obj(pick(scB, lambda n: (n.startswith('receiver@frame') and not is_corner(n)) or n == 'lamp_lit'), 'formed_frame', axis)
    out['rear_port'] = write_obj(pick(scB, lambda n: corner(n, 1, 1)), 'formed_rear_port', axis)
    out['rear_plain'] = write_obj(pick(scC, lambda n: corner(n, 1, -1)), 'formed_rear_plain', lambda p: rot_z(90)(axis(p)))
    drive = [e for e in scB if e['name'].startswith('power_input@1,1,3:')]
    out['drive_fixed'] = write_obj([e for e in drive if e['uuid'] not in pin], 'formed_drive_fixed', axis)
    out['drive_pinion'] = write_obj([e for e in drive if e['uuid'] in pin], 'formed_drive_pinion', axis)
    out['cage'] = write_obj(pick(scB, lambda n: n.startswith('receiver@cage')), 'formed_cage', axis)
    out['column'] = write_obj(pick(scB, lambda n: n.startswith('column@0,-1:')), 'formed_column', axis)
    bolt = pick(scB, lambda n: n.startswith('bolt@0,-1:'))
    out['bolt'] = write_obj(bolt, 'formed_bolt', axis)
    head = next(e for e in bolt if e['name'] == 'bolt@0,-1:head')
    out['spine_mid'] = write_obj(pick(scB, lambda n: n == 'spine@0,0,-1:spine'), 'formed_spine_mid', lambda p: axis(p) + [0, 0, 1])
    out['spine_front'] = write_obj(pick(scB, lambda n: n in ('clamp_spine@0,0,-5:spine', 'clamp_spine@0,0,-5:nut')), 'formed_spine_front',
                                   lambda p: axis(p) + [0, 0, 5])
    out['clamp_disc'] = write_obj(pick(scB, lambda n: n == 'clamp_spine@0,0,-2:clamp'), 'formed_clamp_disc', lambda p: axis(p) + [0, 0, 2])
    cell = lambda cx, cy, z: shift(-(cx - .5), -(AXG + cy - .5), -(z - .5))
    write_obj(pick(scB, lambda n: n == 'spine@0,0,-1:spine'), 'spine', cell(0, 0, -1))
    write_obj(pick(scB, lambda n: n in ('clamp_spine@0,0,-2:spine', 'clamp_spine@0,0,-2:clamp')), 'clamp_spine', cell(0, 0, -2))
    feeder = pick(scB, lambda n: n.startswith('feeder@0,2,1:') and 'cbcms' not in n)
    write_obj(feeder, 'feeder_top', cell(0, 2, 1))
    write_obj(feeder, 'feeder_side', lambda p: rot_z(-90, .5, .5)(cell(0, 2, 1)(p)))
    write_obj(pick(scB, lambda n: n.startswith('mount_adapter@0,-2,2:')), 'mount_adapter', cell(0, ADAPTER_CY, 2))
    mdir = GAME / 'models/block/rotary_giant'
    (mdir / 'kit.mtl').write_text('newmtl surface\nKd 1 1 1\nd 1\nmap_Kd #tex\n')
    tdir = GAME / 'textures/block/rotary_giant'
    (tdir / 'casing').mkdir(parents=True, exist_ok=True)
    public_image(mB.atlas.image, mB.atlas).save(tdir / 'kit.png')
    for sides_mask in range(16):                                   # casing / power-input faces, every exposed-edge combination
        sides = ''.join(sd for i, sd in enumerate('BLRT') if sides_mask >> i & 1) or '0'
        for kind in ('case', 'port'):
            u, v, _, _ = mB.atlas.tile(f'g_{kind}_' + sides, 16, 16)
            mB.atlas.image.crop((u, v, u + 16, v + 16)).save(tdir / 'casing' / f'{kind}_{sides.lower()}.png')
    casing_blockstates()
    simple = {'rotary_giant_spine': 'spine', 'rotary_giant_clamp_spine': 'clamp_spine'}
    bs = GAME / 'blockstates'
    for block, model in simple.items():
        (bs / f'{block}.json').write_text(json.dumps({'variants': {
            'axis=z,formed=false': {'model': f'radaraddon:block/rotary_giant/{model}'},
            'axis=x,formed=false': {'model': f'radaraddon:block/rotary_giant/{model}', 'y': 90},
            'axis=z,formed=true': {'model': 'radaraddon:block/rotary_giant/empty'},
            'axis=x,formed=true': {'model': 'radaraddon:block/rotary_giant/empty'}}}, indent=1))
    feed = {}
    for ax in ('x', 'z'):
        y = 90 if ax == 'x' else 0
        feed[f'axis={ax},facing=up'] = {'model': 'radaraddon:block/rotary_giant/feeder_top', **({'y': y} if y else {})}
        feed[f'axis={ax},facing=down'] = {'model': 'radaraddon:block/rotary_giant/feeder_top', 'x': 180, **({'y': y} if y else {})}
        for f, yy in (('east', 0), ('south', 90), ('west', 180), ('north', 270)):
            feed[f'axis={ax},facing={f}'] = {'model': 'radaraddon:block/rotary_giant/feeder_side', **({'y': yy} if yy else {})}
    (bs / 'rotary_giant_feeder.json').write_text(json.dumps({'variants': feed}, indent=1))
    (bs / 'rotary_giant_mount_adapter.json').write_text(json.dumps({'variants': {
        'axis=z': {'model': 'radaraddon:block/rotary_giant/mount_adapter'},
        'axis=x': {'model': 'radaraddon:block/rotary_giant/mount_adapter', 'y': 90}}}, indent=1))
    (bs / 'rotary_giant_barrel_slot.json').write_text(json.dumps({'variants': {'': {'model': 'radaraddon:block/rotary_giant/empty'}}}))
    (mdir / 'empty.json').write_text(json.dumps({'textures': {'particle': 'radaraddon:block/rotary_giant/casing/case_blrt'}, 'elements': []}))
    idir = GAME / 'models/item'
    for item, model in (('rotary_giant_spine', 'spine'), ('rotary_giant_clamp_spine', 'clamp_spine'), ('rotary_giant_feeder', 'feeder_top'),
                        ('rotary_giant_mount_adapter', 'mount_adapter')):
        (idir / f'{item}.json').write_text(json.dumps({'parent': f'radaraddon:block/rotary_giant/{model}'}))
    for item, face in (('rotary_giant_casing', 'case_blrt'), ('rotary_giant_drive', 'port_blrt')):
        (mdir / f'{item}_item.json').write_text(json.dumps({'parent': 'minecraft:block/cube', 'textures': {
            'particle': 'radaraddon:block/rotary_giant/casing/case_blrt', 'down': 'radaraddon:block/rotary_giant/casing/case_blrt',
            'up': 'radaraddon:block/rotary_giant/casing/case_blrt', 'east': 'radaraddon:block/rotary_giant/casing/case_blrt',
            'west': 'radaraddon:block/rotary_giant/casing/case_blrt', 'north': f'radaraddon:block/rotary_giant/casing/{face}',
            'south': 'radaraddon:block/rotary_giant/casing/case_blrt'}}))
        (idir / f'{item}.json').write_text(json.dumps({'parent': f'radaraddon:block/rotary_giant/{item}_item'}))
    src = OUT.parent / 'game_json'                                   # the ammo box: ROT-1's multipart, as is
    for sub in ('blockstates', 'models', 'textures'):
        for f in (src / sub).rglob('*'):
            if f.is_file():
                dst = GAME / f.relative_to(src)
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy(f, dst)
    nums = {'bolt_head_front_z_exported': round(float(head['_points'][:, 2].min() / 16), 4), 'BOLT_C': BOLT_C, 'A': A,
            'RB': RB, 'GZ': GZ, 'CD': round(CD, 4), 'PIN_ratio': GEAR['n'] / PIN['n'], 'frame_feed_deg': 90,
            'rear_corner_deg': 45, 'drive_corner': [1, 1], 'spine_cells': 'mid/front at cell z 0, clamp disc at cell z 0'}
    (OUT / 'game_parts.json').write_text(json.dumps({'parts': out, 'numbers': nums}, indent=1))
    return nums


def casing_blockstates():
    """Unformed casing / power input: ammo-box style multipart (frame strip only on exposed edges); formed: nothing (the
    loader's renderer draws the formed gun).  The power input's FACING face (its rear) carries the shaft port."""
    bs, mdir = GAME / 'blockstates', GAME / 'models/block/rotary_giant/casing'
    mdir.mkdir(parents=True, exist_ok=True)
    letter = {'top': 'T', 'bottom': 'B', 'left': 'L', 'right': 'R'}
    for block in ('rotary_giant_casing', 'rotary_giant_drive'):
        parts = []
        for face in ('north', 'south', 'east', 'west', 'up', 'down'):
            edges = R.FACE_SIDE[face]
            for mask in range(16):
                exposed = {e for i, e in enumerate(sorted(edges)) if mask >> i & 1}
                sides = (''.join(sorted(letter[edges[e]] for e in exposed)) or '0').lower()
                when = {'formed': 'false', face: 'false', **{e: 'false' if e in exposed else 'true' for e in edges}}
                ports = (False, True) if block == 'rotary_giant_drive' and face in ('north', 'south', 'east', 'west') else (False,)
                for port in ports:
                    tex = f'{"port" if port else "case"}_{sides}'
                    mname = f'{face}_{tex}'
                    (mdir / f'{mname}.json').write_text(json.dumps({
                        'parent': 'minecraft:block/block', 'textures': {'t': f'radaraddon:block/rotary_giant/casing/{tex}',
                                                                        'particle': 'radaraddon:block/rotary_giant/casing/case_blrt'},
                        'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {face: {'uv': [0, 0, 16, 16], 'texture': '#t', 'cullface': face}}}]}))
                    w = dict(when)
                    if block == 'rotary_giant_drive' and face in ('north', 'south', 'east', 'west'):
                        others = '|'.join(f for f in ('north', 'south', 'east', 'west') if f != face)
                        w['facing'] = face if port else others
                    parts.append({'when': w, 'apply': {'model': f'radaraddon:block/rotary_giant/casing/{mname}'}})
        (bs / f'{block}.json').write_text(json.dumps({'multipart': parts}, indent=1))


def main():
    keep = {'README_CN.md', 'rejected_v1_scaled_up.png', 'v2_prefab_reference.png', 'v3_kit_receiver_3x3x1.png', 'v4_drive_1x1.png',
            'v5_drive_3x3x2_own_barrels.png', 'v6_axis_aligned_no_shells.png',
            'realgame_showcase.mp4', 'realgame_showcase_frames.png',          # recorded by tools/ai/rotary/realgame/giant
            'ingame_p1_test.mp4', 'ingame_p1_test.png',                       # ROT-2b real code, tools/ai/rotary/realgame/giantimpl
            'ingame_p2_mount.mp4', 'ingame_p2_mount.png',                     # ROT-2b P2 on a CBC cannon mount (GIANT_MOUNT=1)
            'ingame_magazine_side_back.mp4', 'ingame_magazine_side_back.png'}  # GIANT_LAYOUT=side_back (user 11-17)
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
        full = copy.deepcopy(m.data(f'giant_kit_{b["name"]}'))
        d = R.only(full, ('gun',))
        motion(d, meta)
        R.check_uv(d)
        reports.append(validate(b, d, meta))
        models.append((b, m, d, meta, full))
        print('validated', b['name'], flush=True)
        if b['name'] == 'B':
            casing_scene(m, [(x, y, z) for x in (-1, 0, 1) for y in (-1, 0, 1) for z in range(RL)], motor_cells(b))   # tiles into the atlas
            case_tex = export_casing_textures(m)
            files = export_blocks(b, d, full)
            buf = io.BytesIO()
            public_image(m.atlas.image, m.atlas).save(buf, 'PNG')
            saved = copy.deepcopy(d)
            saved['textures'][0]['source'] = 'data:image/png;base64,' + base64.b64encode(buf.getvalue()).decode()
            R.save(m, saved, 'giant_kit_build_B')
    b, m, d, meta, full = models[1]
    public_image(m.atlas.image, m.atlas).save(OUT / 'giant_rotary_cannon_kit.png')
    R.mask(m.atlas, ('lamp_lit',)).save(OUT / 'giant_rotary_cannon_kit_emissive.png')
    (OUT / 'cbcms_reference.json').write_text(json.dumps({
        'cbcms_jar': CBCMS_JAR.name, 'note': 'barrel / standard shell models and preview textures read from this jar; the textures are '
        'blanked in every exported atlas / bbmodel (in game the CBCMS blocks render themselves)',
        'files_sha256': {k: v for k, v in sorted(R.SOURCES.items()) if 'cbcmoreshells' in k or 'projectile' in k}}, ensure_ascii=False, indent=2), encoding='utf-8')
    bad = build('X', '错误示例', [(1, 0), (0, -1), (1, 1)], 2, 'barrel_wide', motors=(), feeder=(-2, 1, 2))
    bad['blocks'] = ([x for x in bad['blocks'] if x[:4] not in (('receiver_casing', 0, 1, 3), ('receiver_casing', 0, 1, 1))]
                     + [('power_input', 0, 1, 1), ('barrel_wide', 2, 0, -1), ('barrel_thin', 0, -1, -2), ('feeder', 0, 2, 1), ('magazine', 1, 1, -3),
                        ('mount_adapter', 1, ADAPTER_CY, 2)])
    errs, warns = check_build(bad['blocks'], [('shaft', 0, 0, RL)])
    B = BUILDS[1]
    no_shaft = check_build(BUILDS[0]['blocks'], [])
    bad_mount = check_build(B['blocks'], [('cbc_mount', 0, MOUNT_CY + 1, 2), ('taov_companion', 2, MOUNT_CY, 2), ('shaft', 1, 1, RL)])
    variants = {'alone': dict(B, name='B_alone',
                              blocks=[x for x in B['blocks'] if x[0] != 'mount_adapter'], world=[('shaft', cx, cy, RL) for cx, cy in CORNERS]),
                'taov': dict(B, name='B_taov', world=B['world'] + [('taov_companion', -1, MOUNT_CY, 2)])}
    pm = {b['name']: preview_model(b, samples=b['name'] == 'B') for b in BUILDS}
    for key, vb in variants.items():
        pm[key] = preview_model(vb)
        reports.append(validate(vb, pm[key][2], pm[key][3]))
        print('validated', vb['name'], flush=True)
    (OUT / 'kit_rules.json').write_text(json.dumps({
        'status': 'ART + PLACEMENT RULES ONLY (ROT-2a round 9). Nothing is registered in the game yet.',
        'grid': 'gun-local, forward -Z, one cell = one block; rotor axis through cell column (0,0); z 0..3 = loader, z -1..-n = barrels; '
                'nothing but the feeder / magazine / mount adapter leaves the 3x3 cross-section or the loader\'s rear face',
        'ammunition': f'CBCMS standard shells (cbcmoreshells:normal_*; block model 8 px square, 1 block long; no propellant, no case), '
                      f'stored in the magazine ({MAG_CAP} per block, 2x2 lying along the gun axis); no external belt',
        'blocks': {'receiver_casing': '36 cells of the 3x3x4 loader (z 0..3), any of the 4 rear-layer corners may be a power input instead; '
                                      'unformed they join like the ammo box (textures in game_json/textures/block/rotary_giant_casing); formed: the loader',
                   'loader (formed)': f'rotary breech. Per barrel column (on the circle r {RB}, turned to the slot angle): a 10 px chamber in the '
                                      f'front layer (z -0.5..0.5), a tray (z 0.5..2.5), an 8 px bolt whose head front is at {BOLT_C} + {A} cos(angle - '
                                      'feed angle): 1.5 at the feeder (a 1-block shell lies in front of it, clear of the chamber), 0.5 opposite '
                                      '(shell fully in the chamber = firing position). Cam groove on a fixed drum in the middle (rollers point '
                                      f'inward). Cage: front disc, 8 tie rods, {GEAR["n"]}-tooth ring gear at z {GZ - GEAR["half"]:.2f}..{GZ + GEAR["half"]:.2f}. '
                                      'Fixed: corner posts, front corner gussets, two rings behind the feed opening, flush rear plate. No case chute',
                   'power_input': f'a rear-layer corner cell of the loader (replaces that casing; 1..4): {PIN["n"]}-tooth pinion on the cell centre '
                                  f'({GEAR_RATIO}:1 on the ring gear), gearbox housing behind it, shaft end flush in the rear face: this is where a Create '
                                  f'shaft goes in (the cell right behind, z {RL}, along the gun axis)',
                   'spine / clamp_spine': f'centre column in front of the loader, one per layer; a clamp spine adds a clamp disc (r {DISC})',
                   'barrels': {k: f'cbcmoreshells:{v[0]} ({v[1]}, {v[2]} px square), placed facing north' for k, v in BARRELS.items()},
                   'barrel slots': f'the 8 cells around the spine (2..8 columns). Formed, every barrel is drawn on the circle r {RB} at its slot '
                                   'angle and turned to it (diagonal ones 45 deg), in line with its chamber and bolt',
                   'feeder': 'exactly one, in the middle cell of one loader face at layer z 1 (4 choices); the formed loader phases its cam so the '
                             'bolts are fully back at that face; firing happens on the opposite face',
                   'magazine': f'ammo-box blocks (same look and joins as the ammo box), all connected face to face and touching the feeder '
                               f'on any face; outside the 3x3 beside / around the loader, or anywhere behind it (z >= {RL}, the 3x3 there '
                               f'included; user 11-17: top, sides or back). Any shape and number of layers; {MAG_CAP} standard shells each; '
                               'shells slide sideways / down into the feeder',
                   'mount_adapter': f'optional, one: cell (0,{ADAPTER_CY},z), z 0..{RL - 1}, under the loader\'s bottom-centre column. Needed only '
                                    f'on a CBC cannon_mount: CBC assembles the block at mount + 2 and pitches the contraption about that block\'s '
                                    f'centre, so the mount goes at (0,{MOUNT_CY},z) with (0,{MOUNT_CY + 1},z) empty for CBC\'s own turntable / yoke, '
                                    'whose arms (x -2..0 / 16..18 px) grip the adapter like a 1-wide CBC cannon block. Pivot = 2 blocks below the '
                                    'bore axis, the gun\'s bottom 0.5 above it'},
        'world_blocks (not part of the gun)': {
            'shaft': f'Create shaft (or anything that ends in one: encased shaft, gearbox, motor...) in the cell right behind a power input, '
                     f'z {RL}, axis along the gun. Rotor rpm = shaft rpm / {GEAR_RATIO}, capped at {ROTOR_MAX_RPM} '
                     f'({ROTOR_MAX_RPM * GEAR_RATIO} shaft rpm = {ROTOR_MAX_RPM * 8 // 60} rounds/s with 8 barrels). Several inputs: same speed '
                     'and direction (a mismatch jams, like a Create speed conflict); stress shared',
            'cbc_mount': f'createbigcannons:cannon_mount at (0,{MOUNT_CY},z) under the adapter, horizontal facing on the gun\'s axis (CBC skips '
                         'assembly otherwise). Activated like any CBC cannon (redstone on the mount / TAOV taov$assemble / ai_big_cannon_controller): '
                         'the whole formed gun (casings, spine, CBCMS barrels, feeder, magazine with its shells, adapter, blocks super-glued to the '
                         'gun) becomes the mount\'s contraption. Aim = the mount\'s yaw / pitch inputs (stress by the gun\'s weight); fire = the '
                         'mount\'s fire signal / TAOV ICannonAccess: the rotor spins itself up and fires at the cap rate; no shaft (a contraption '
                         'carries no Create rotation); power inputs may stay, unused',
            'taov_companion': 'TAOV cannon_companion beside the mount on the same layer (its left side faces the mount, TK-010); the turret '
                              'shell is super-glued to its anchor (companion + up) and yaws with the mount. Keep the shell off the gun (never '
                              'glue it to the gun) and out of its pitch sweep: anything at |x| >= 2 never meets the 3-wide gun; under the gun '
                              'leave the 3-wide slot open (loader / barrels swing through it)'},
        'modes': {'standalone': 'no mount: >= 1 power input with a shaft behind it; fires along the build direction (on a VS ship it aims '
                                'with the ship); redstone on the loader = trigger (no signal: spins without feeding)',
                  'cbc_mount': 'adapter + mount as above; no shaft needed',
                  'taov_turret': 'cbc_mount + companion + glued shell'},
        'slots_deg': {f'{q[0]},{q[1]}': v for q, v in SLOTS.items()},
        'feeder_cells': {f'{q[0]},{q[1]},{q[2]}': f'feed {v} deg, fire {(v + 180) % 360} deg' for q, v in FEEDS.items()},
        'auto_by_neighbours': {'spine_nut': 'spine with no spine in front', 'columns': 'chamber + tray + bolt per barrel column',
                               'shaft ports': 'rear plate hole per power input'},
        'rules': ['the 3x3x4 loader must be completely filled (casings, power inputs in rear-layer corners)', 'power inputs only in '
                  'rear-layer corners', 'standalone (no CBC mount): >= 1 power input with a Create shaft right behind it',
                  f'on a CBC mount: one mount adapter at (0,{ADAPTER_CY},z), the mount at (0,{MOUNT_CY},z), the cell between empty; power inputs optional',
                  'TAOV companion only beside the CBC mount, same layer',
                  'exactly one feeder, middle cell of a loader face, layer z 1', 'barrels only in the 8 slots around the '
                  'spine; each column starts right in front of the loader, is continuous, one width, not longer than the spine', '>= 2 barrel columns',
                  'magazine blocks outside the 3x3, all connected to the feeder',
                  'warnings: no magazine (hand / deployer feeding only); unbalanced barrel layout; mixed widths; 4 layers in a row without a clamp spine; '
                  'a power input without a shaft (standalone); a shaft behind a casing (no port); shafts behind a mounted gun (they get swept)'],
        'exported': files, 'casing_textures': case_tex,
        'example_invalid_build_messages': {'errors': errs, 'warnings': warns},
        'example_standalone_without_shaft': {'errors': no_shaft[0], 'warnings': no_shaft[1]},
        'example_invalid_mount_messages': {'errors': bad_mount[0], 'warnings': bad_mount[1]},
        'builds': [{'name': q['name'], 'title': q['title'], 'use': use_label(q), 'mode': mode_of(q['world']), 'barrel': BARRELS[q['kind']][0], 'blocks': len(q['blocks']),
                    'world_blocks': [list(w_) for w_ in q['world']],
                    'magazine_shells': MAG_CAP * sum(t == 'magazine' for t, *_ in q['blocks'])} for q in BUILDS + list(variants.values())]},
        ensure_ascii=False, indent=2), encoding='utf-8')
    (OUT / 'validation.json').write_text(json.dumps(reports, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(reports, ensure_ascii=False))
    print('invalid example ->', errs, warns)
    print('no shaft ->', no_shaft, '\nbad mount ->', bad_mount)
    print('game parts', export_game(models))
    previews(pm, reports, quick)
    (OUT / 'preview_reference.json').write_text(json.dumps({
        'cbc_jar': R.CBC_JAR.name, 'create_jar': R.CREATE_JAR.name,
        'note': 'CBC cannon_mount / rotating_mount and the Create shaft: previews only (separate preview model); never in an exported atlas. '
                'The yoke clearance in validation.json is computed from this rotating_mount model',
        'files_sha256': {k: v for k, v in sorted(R.SOURCES.items()) if 'cannon_mount' in k or 'create/textures/block/axis' in k}},
        ensure_ascii=False, indent=2), encoding='utf-8')
    print('ASSETS', OUT)


if __name__ == '__main__':
    main()
