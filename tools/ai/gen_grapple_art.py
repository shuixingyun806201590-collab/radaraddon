"""GRP-1 grapple cannon art (钩锁炮), card docs/ai/tasks/2026-11-17-grp1-grapple-cannon.md section 3.2. v6: an old
harpoon gun with a winch, in cool greys, made to the project's modeling card (docs/ai/reference/munition-modeling.md:
outline first, every part for a reason, detail in the texture at 16 px a block, ramps of 4-5 tones, lit tops and
contact-dark bottoms) and kept in Create Big Cannons' cast-iron idiom (CBC 5.8.2's models looked at; nothing copied).
  - grapple_barrel: an 8 px cast-iron tube of octagonal section (45 degree bevels on its long edges), with two guide
    rails on top and the steel wire rope lying between them - the same in every block, so a cannon's barrels read as
    one continuous tube and the rope runs from the winch to the muzzle;
  - grapple_breech_p0..p3: the winch breech - a bevelled cast-iron body (12 px) with a hoop at its front, the winch
    drum's raised octagonal cover with its axle boss on each side and the crank on the right; on top the wire rope
    leaves a fairlead and dips into the barrel's rails; at the back a cascabel (neck and ball), a rivet ring and a name
    plate; and on top a lever beside a notched quadrant that shows the pull level as a ship's telegraph does (block
    state power 0..3: the lever at four angles);
  - grapple_hook: the four-claw hook shell (unchanged since v1).
  User 11-17 on the previews: v1 (collars on every barrel, a breech of five layers) "感觉分成太多段了"; v2 (a square
  block breech with a wooden rope drum on top) "一坨 很难看"; v3 (plain octagonal tubes) "不行 看我们的美术建模卡 或者
  面包军火库的参考"; v4 (Bread's modern autocannon idiom: framed panels, louvres, amber lamps) "感觉太现代化了"; v5 (cast
  iron and brass, crank, telegraph lever) "配色不要金色 换成冷灰色系", then in cool greys "还是很简陋".
Models are drawn along +y (the muzzle); the block state turns model +z to the top, -z to the bottom on the mount, model
+x to the right of a loader looking along the barrel. Textures are painted in model coordinates through each face's
own UV (auto UV; west faces mirrored so both sides read the same), like elevation drawings.
Every face's UV is written out; zfight_lib.fix_data before writing.
Run: python tools/ai/gen_grapple_art.py [--preview-only --out DIR]
"""
from pathlib import Path
import json
import sys

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib as Z  # noqa: E402
from gen_gantry_art import box, hx, model  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"

# cast iron, bright steel fittings and the wire rope, all cool greys (user 11-17: "配色不要金色 换成冷灰色系")
I0, I1, I2, I3, I4, I5 = (hx(c) for c in ("#16191d", "#232830", "#30363e", "#3d444d", "#4e565f", "#646d77"))
F0, F1, F2, F3 = (hx(c) for c in ("#4b535c", "#68727d", "#8b96a1", "#b3bdc7"))
W0, W1, W2, W3 = (hx(c) for c in ("#3a4047", "#59616a", "#7c858f", "#a4adb6"))
HEMP, HEMP_HI, HEMP_LO = hx("#c8a96e"), hx("#dcc391"), hx("#9b7f4b")
STEEL, STEEL_HI, STEEL_LO, TIP = hx("#838c94"), hx("#aab3bb"), hx("#5f676e"), hx("#d4dbe0")


def sheet(fill):
    return Image.new("RGBA", (16, 16), fill)


def paint(view, fn):
    """A 16 px texture painted in model coordinates: view 'side' (east face: u = 16 - z, v = 16 - y), 'top' (south
    face: u = x, v = 16 - y), 'back' (down face: u = x, v = 16 - z), 'front' (up face: u = x, v = z); fn(a, b) gets
    the pixel centre's model coordinates (side: y, z; top: x, y; back / front: x, z) and returns a colour."""
    im = sheet(I2)
    for v in range(16):
        for u in range(16):
            pu, pv = u + 0.5, v + 0.5
            a, b = {"side": (16 - pv, 16 - pu), "top": (pu, 16 - pv), "back": (pu, 16 - pv), "front": (pu, pv)}[view]
            im.putpixel((u, v), fn(a, b))
    return im


def inside(a, b, a0, a1, b0, b1):
    return a0 <= a <= a1 and b0 <= b <= b1


def pits(a, b):
    """Casting pits: a few single pixels a shade darker, on a fixed pattern (not noise)."""
    return (int(a) * 5 + int(b) * 11 + int(a) * int(b)) % 17 == 0


def octagon(dy, dz, r):
    """Inside an 8-sided outline of half width r (corners cut at 45 degrees), pixel centres."""
    return max(abs(dy), abs(dz)) <= r and abs(dy) + abs(dz) <= r * 1.5


# ---- barrel: octagonal tube (x 4..12, z 4..12, 1 px bevels), rails x 6.25..7 / 9..9.75 z 12..13, rope between -------
def barrel_side(y, z):
    """Side flats (z 5..11): lit along the top, a soft step down, contact-dark at the bottom; no seams across."""
    if z > 10:
        return I4
    if z > 9:
        return I3
    if z < 6:
        return I1
    return I1 if pits(y, z) else I2


def barrel_top(x, y):
    """Top flat (x 5..11): the lightest iron, the groove the rope lies in darker."""
    if 7 <= x <= 9:
        return I1
    return I5 if x < 6 or x > 10 else I4


def barrel_bottom(_x, _y):
    return I1


def bevel_hi(_x, _y):
    return I5


def bevel_lo(_x, _y):
    return I1


def bore(x, z):
    """Muzzle end: the iron wall (lit above) round a dark bore."""
    if 6 < x < 10 and 6 < z < 10:
        return I0
    return I4 if z > 9.5 else I1 if z < 6 else I2


def wire(a, b):
    """Wire rope, sides: dull steel, its upper row lit."""
    return W2 if b > 12.5 else W1


def wire_top(x, y):
    """Wire rope, top (as seen from above): a lit crown line, a lay mark every 4 px on it, darker flanks."""
    if 7.5 <= x <= 8.5:
        return W3 if int(y) % 4 == 0 else W2
    return W1


# ---- breech: body x 2..14 z 2..14 y 2..15 (bevelled), hoop y 12.5..14.5 drawn -------------------------------------
DRUM_Y, DRUM_Z = 8.0, 8.0
HOOP = (12.5, 14.5)


def hoop(y):
    return HOOP[0] <= y <= HOOP[1]


def breech_side(y, z):
    """Side: iron lit along the top; the hoop; a rivet row along the lower edge; the drum cover (on its raised plate)
    an octagon rimmed in steel round a lighter iron face, four bolts and the axle boss."""
    if hoop(y):
        return F2 if z > 12 else I2 if z < 4 else F0 if y > 14 else F1
    dy, dz = y - DRUM_Y, z - DRUM_Z
    if octagon(dy, dz, 4):
        if not octagon(dy, dz, 3):
            return F3 if dz > 1 else F0 if dz < -1 else F2
        if abs(abs(dy) - 1.5) < 0.1 and abs(abs(dz) - 1.5) < 0.1:
            return I0                                       # four bolts round the boss
        return I5 if dz > 1.5 else I3
    if z < 4.5 and 3 < y < 12 and int(y) % 2 == 1 and 3.5 < z < 4.5:
        return I0                                           # rivets along the lower edge
    if z > 12:
        return I5
    if z > 11:
        return I4
    if z < 4:
        return I1
    return I1 if pits(y, z) else I3 if z > 9 else I2


def breech_top(x, y):
    """Top: the lightest iron, the hoop, a groove where the rope runs to the fairlead."""
    if hoop(y):
        return F2 if 3 < x < 13 else F1
    if 7 <= x <= 9 and y > 9:
        return I1                                           # rope groove ahead of the fairlead
    if x < 3 or x > 13:
        return I5
    return I3 if pits(x, y) else I4


def breech_back(x, z):
    """Back: iron with eight rivets round the cascabel and a plain name plate above them."""
    if inside(x, z, 5, 11, 11.5, 13):                       # name plate: plain steel, a dark lower edge
        return I1 if z < 12 else F0
    dx, dz = x - 8, z - 8
    if (abs(dx), abs(dz)) in ((4.5, 1.5), (1.5, 4.5)):
        return I0                                           # eight rivets on a ring
    if z > 12.5:
        return I5
    if z < 3.5:
        return I1
    return I3 if z > 9 else I2


def breech_front(x, z):
    """Front: the hoop's face round the barrel."""
    return F2 if z > 12 else I2 if z < 4 else F1


def breech_bevel_hi(_x, y):
    return F2 if hoop(y) else I5


def breech_bevel_lo(_x, y):
    return I2 if hoop(y) else I1


def knob(a, b):
    """Cascabel: iron, lit on top."""
    return I4 if b > 8.5 else I2


def fitting(_a, b):
    return F2


def fitting_hi(_a, _b):
    return F3


def fitting_lo(_a, _b):
    return F1


def quadrant(y, z):
    """The telegraph's quadrant plate: iron, four light notch marks along its top for the lever's four places."""
    for k in range(4):
        if abs(y - (3.5 + k)) < 0.5 and z > 15:
            return F2
    return I3


def fairlead_front(x, z):
    """The fairlead's mouth: the rope's hole, dark, in a steel ring."""
    return I0 if 7 < x < 9 and 14 < z < 15.5 else F2


def hook_tex():
    """Hook steel: a polished highlight band, darker underside."""
    im = sheet(STEEL)
    for y in range(16):
        for x in range(16):
            c = STEEL
            if x % 8 in (2, 3):
                c = STEEL_HI
            elif x % 8 == 6:
                c = STEEL_LO
            im.putpixel((x, y), c)
    return im


def tip_tex():
    return sheet(TIP)


def rope_tex():
    """Phase C rope: three-strand twist along u (repeats every 4 px), 16x16."""
    im = sheet(HEMP)
    for y in range(16):
        for x in range(16):
            k = (x + y) % 4
            im.putpixel((x, y), HEMP_HI if k == 0 else HEMP_LO if k == 2 else HEMP)
    return im


TEXTURES = {
    "block/grapple_barrel_side": lambda: paint("side", barrel_side),
    "block/grapple_barrel_top": lambda: paint("top", barrel_top),
    "block/grapple_bottom": lambda: paint("top", barrel_bottom),
    "block/grapple_bevel_hi": lambda: paint("top", bevel_hi),
    "block/grapple_bevel_lo": lambda: paint("top", bevel_lo),
    "block/grapple_bore": lambda: paint("front", bore),
    "block/grapple_wire": lambda: paint("side", wire),
    "block/grapple_wire_top": lambda: paint("top", wire_top),
    "block/grapple_breech_side": lambda: paint("side", breech_side),
    "block/grapple_breech_top": lambda: paint("top", breech_top),
    "block/grapple_breech_back": lambda: paint("back", breech_back),
    "block/grapple_breech_front": lambda: paint("front", breech_front),
    "block/grapple_breech_bevel_hi": lambda: paint("top", breech_bevel_hi),
    "block/grapple_breech_bevel_lo": lambda: paint("top", breech_bevel_lo),
    "block/grapple_knob": lambda: paint("side", knob),
    "block/grapple_fitting": lambda: paint("side", fitting),
    "block/grapple_fitting_hi": lambda: paint("side", fitting_hi),
    "block/grapple_fitting_lo": lambda: paint("side", fitting_lo),
    "block/grapple_quadrant": lambda: paint("side", quadrant),
    "block/grapple_fairlead": lambda: paint("front", fairlead_front),
    "block/grapple_hook": hook_tex, "block/grapple_tip": tip_tex, "entity/grapple_rope": rope_tex,
}
GONE = ("block/grapple_collar.png", "block/grapple_drum.png", "block/grapple_tube.png", "block/grapple_breech.png",
        "block/grapple_plate.png", "block/grapple_lamp_on.png", "block/grapple_lamp_off.png", "block/grapple_barrel_bevel.png",
        "block/grapple_drum_cap.png", "block/grapple_brass.png", "block/grapple_brass_hi.png")
SIDES = ("north", "south", "east", "west")
ALL = ("north", "south", "east", "west", "up", "down")
# the level lever's tilt per pull level (Minecraft allows -45 / -22.5 / 0 / 22.5 / 45 on an element)
LEVER_ANGLE = (-45.0, -22.5, 0.0, 22.5)


def part(name, a, b, tex):
    """A box whose textures follow the views: east / west 'side' (west mirrored so both sides read the same), south
    'top', north 'bottom', down 'back', up 'front'; tex maps a face to a texture key, a face left out is not drawn."""
    el = box(name, a, b, tex, faces=tuple(tex))
    if "west" in el["faces"]:
        x0, y0, z0 = a
        x1, y1, z1 = b
        el["faces"]["west"]["uv"] = [16 - z0, 16 - y1, 16 - z1, 16 - y0]
    return el


def views(side, top, bottom_=None, back=None, front=None):
    t = {"east": side, "west": side, "south": top, "north": bottom_, "down": back, "up": front}
    return {k: v for k, v in t.items() if v}


def bevel(name, ix, iz, ox, oz, y0, y1, tex):
    """A 45 degree strip filling the corner triangle between inner corner (ix, iz) and the cut-off outer corner (ox, oz)
    of a long edge along y (a thin box turned 45 degrees about the edge's axis, as Bread and the phalanx sample do)."""
    sx, sz = ox - ix, oz - iz
    cx, cz = (ix + ox) / 2 - sx / 4, (iz + oz) / 2 - sz / 4
    w, t = 0.7071 * abs(sx), 0.3536 * abs(sx)
    # ends capped too: an open strip shows a see-through triangle at the muzzle and at the breech's corners
    el = box(name, (cx - w, y0, cz - t), (cx + w, y1, cz + t), tex, faces=ALL)
    el["rotation"] = {"angle": 45 if sx * sz > 0 else -45, "axis": "y", "origin": [cx, (y0 + y1) / 2, cz]}
    return el


def octagon_bar(name, x0, x1, z0, z1, y0, y1, b, side, top, bottom_, back, front, hi, lo):
    """A bar along y of octagonal section: two crossed boxes (corners cut by b) and four bevel strips."""
    return [
        part(f"{name}_x", (x0, y0, z0 + b), (x1, y1, z1 - b), views(side, None, None, back, front)),
        part(f"{name}_z", (x0 + b, y0, z0), (x1 - b, y1, z1), views(None, top, bottom_, back, front)),
        bevel(f"{name}_bevel_ne", x1 - b, z1 - b, x1, z1, y0, y1, hi), bevel(f"{name}_bevel_nw", x0 + b, z1 - b, x0, z1, y0, y1, hi),
        bevel(f"{name}_bevel_se", x1 - b, z0 + b, x1, z0, y0, y1, lo), bevel(f"{name}_bevel_sw", x0 + b, z0 + b, x0, z0, y0, y1, lo),
    ]


def barrel_model():
    t = {"particle": "radaraddon:block/grapple_barrel_side", "side": "radaraddon:block/grapple_barrel_side",
         "top": "radaraddon:block/grapple_barrel_top", "bottom": "radaraddon:block/grapple_bottom",
         "bore": "radaraddon:block/grapple_bore", "hi": "radaraddon:block/grapple_bevel_hi",
         "lo": "radaraddon:block/grapple_bevel_lo", "wire": "radaraddon:block/grapple_wire",
         "wire_top": "radaraddon:block/grapple_wire_top"}
    e = octagon_bar("tube", 4, 12, 4, 12, 0, 16, 1, "side", "top", "bottom", "bore", "bore", "hi", "lo")
    # the wire rope lying in the groove along the top, the length of the block
    e.append(part("wire", (7.25, 0, 11.5), (8.75, 16, 12.75), {"east": "wire", "west": "wire", "south": "wire_top"}))
    return model(t, e, "GRP-1 grapple cannon barrel (tools/ai/gen_grapple_art.py)")


def breech_model(power):
    t = {"particle": "radaraddon:block/grapple_breech_side", "side": "radaraddon:block/grapple_breech_side",
         "top": "radaraddon:block/grapple_breech_top", "back": "radaraddon:block/grapple_breech_back",
         "front": "radaraddon:block/grapple_breech_front", "bottom": "radaraddon:block/grapple_bottom",
         "hi": "radaraddon:block/grapple_breech_bevel_hi", "lo": "radaraddon:block/grapple_breech_bevel_lo",
         "knob": "radaraddon:block/grapple_knob", "fitting": "radaraddon:block/grapple_fitting",
         "fitting_hi": "radaraddon:block/grapple_fitting_hi", "fitting_lo": "radaraddon:block/grapple_fitting_lo",
         "quadrant": "radaraddon:block/grapple_quadrant", "fairlead": "radaraddon:block/grapple_fairlead",
         "wire": "radaraddon:block/grapple_wire", "wire_top": "radaraddon:block/grapple_wire_top"}
    e = octagon_bar("body", 2, 14, 2, 14, 2, 15, 1, "side", "top", "bottom", "back", "front", "hi", "lo")
    # the winch drum's covers: raised octagonal plates on both sides (8 px, 0.75 px proud), the axle boss on each
    for side, p0, p1, b0, b1 in (("e", 14, 14.75, 14.75, 15.5), ("w", 1.25, 2, 0.5, 1.25)):
        f = "east" if side == "e" else "west"
        e.append(part(f"cover_{side}_y", (p0, 4, 5), (p1, 12, 11), {f: "side", "up": "fitting", "down": "fitting_lo"}))
        # the crossing plate's outer face 0.05 px under the first's, so no two faces share a plane (no flicker)
        q0, q1 = (p0, p1 - 0.05) if side == "e" else (p0 + 0.05, p1)
        e.append(part(f"cover_{side}_z", (q0, 5, 4), (q1, 11, 12), {f: "side", "north": "fitting_lo", "south": "fitting_hi"}))
        e.append(part(f"boss_{side}", (b0, 7, 7), (b1, 9, 9), {f: "fitting_hi", "north": "fitting_lo", "south": "fitting_hi",
                                                               "up": "fitting", "down": "fitting"}))
    e += [
        # the crank on the right boss: arm down, handle out
        part("crank_arm", (15.5, 7.5, 3.5), (16.25, 8.5, 8.5), {d: "fitting" for d in ("east", "west", "north", "south", "up", "down")}),
        part("crank_handle", (16.25, 7.4, 3.25), (17.75, 8.6, 4.75), {d: "fitting_hi" for d in ("east", "north", "south", "up", "down")}),
        # cascabel: neck and ball behind the back face
        part("cascabel_neck", (6, 0.5, 6), (10, 2, 10), {d: "knob" for d in ("east", "west", "north", "south")}),
        # the ball round in section: two crossed boxes (the second 0.05 px shorter, no shared plane)
        part("cascabel_ball_x", (5.5, -1, 6.5), (10.5, 0.5, 9.5), {d: "knob" for d in ("east", "west", "down")}),
        part("cascabel_ball_z", (6.5, -0.95, 5.5), (9.5, 0.5, 10.5), {d: "knob" for d in ("north", "south", "down")}),
        # the wire rope: out of the fairlead on top, along its groove, dipping into the barrel's rails
        part("fairlead", (6.5, 8.5, 14), (9.5, 10, 15.25), {"east": "fitting_lo", "west": "fitting_lo", "south": "fitting",
                                                            "up": "fairlead", "down": "fitting_lo"}),
        part("wire_top", (7.25, 10, 13.5), (8.75, 12.5, 14.75), {"east": "wire", "west": "wire", "south": "wire_top"}),
    ]
    dip = part("wire_dip", (7.25, 12.3, 12.5), (8.75, 16.2, 13.75), {"east": "wire", "west": "wire", "south": "wire_top", "up": "wire"})
    dip["rotation"] = {"angle": -22.5, "axis": "x", "origin": [8, 14.25, 13.125]}
    e.append(dip)
    # the telegraph: a quadrant plate beside the lever, the lever at the pull level's angle
    e.append(part("quadrant", (9.25, 2.5, 14), (9.75, 7.5, 16), {"east": "quadrant", "west": "quadrant", "south": "fitting",
                                                                 "up": "fitting_lo", "down": "fitting_lo"}))
    rot = {"angle": LEVER_ANGLE[max(0, min(3, power))], "axis": "x", "origin": [8.5, 5, 14]}
    lever = part("lever", (8.25, 4.5, 14), (9, 5.25, 17.5), {d: "fitting_lo" for d in ("east", "west", "north", "south")})
    grip = part("lever_grip", (8, 4.25, 17.5), (9.25, 5.5, 18.75), {d: "fitting" for d in ALL})
    for el in (lever, grip):
        el["rotation"] = dict(rot)
    e += [lever, grip]
    return model(t, e, f"GRP-1 grapple cannon winch breech, pull level {power} (tools/ai/gen_grapple_art.py)")


def claw(name, sx, sz):
    """One claw on the +x (sx=1) / -x / +z (sz=1) / -z side, 1.5 px thick: out from the shaft below the spearhead,
    leaning out, a barb swept back toward the eye, its point turned in (a grapnel's fluke)."""
    def b(n, y0, y1, r0, r1, tex="hook"):
        if sx:
            a, c = (8 + sx * r0, y0, 7.25), (8 + sx * r1, y1, 8.75)
        else:
            a, c = (7.25, y0, 8 + sz * r0), (8.75, y1, 8 + sz * r1)
        lo = tuple(min(p, q) for p, q in zip(a, c))
        hi = tuple(max(p, q) for p, q in zip(a, c))
        return box(f"{name}_{n}", lo, hi, tex)
    return [b("root", 9, 10.5, 1, 3), b("arm", 8, 9.5, 2.75, 4.5), b("bend", 6.5, 8.25, 4.25, 5.75),
            b("barb", 4.25, 6.75, 5, 6.25), b("point", 3.25, 4.5, 4, 5.75, "tip")]


def hook_model():
    e = [
        box("shaft", (7, 3, 7), (9, 11, 9), "hook"),
        box("head_1", (6, 11, 6), (10, 12, 10), "hook"),
        box("head_2", (6.5, 12, 6.5), (9.5, 13, 9.5), "hook"),
        box("head_3", (7, 13, 7), (9, 14.5, 9), "tip"),
        box("tip", (7.5, 14.5, 7.5), (8.5, 16, 8.5), "tip"),
        box("eye_bottom", (6, 0, 7.5), (10, 1, 8.5), "hook"),
        box("eye_w", (6, 1, 7.5), (7, 3, 8.5), "hook"),
        box("eye_e", (9, 1, 7.5), (10, 3, 8.5), "hook"),
    ]
    for name, sx, sz in (("claw_e", 1, 0), ("claw_w", -1, 0), ("claw_s", 0, 1), ("claw_n", 0, -1)):
        e += claw(name, sx, sz)
    return model({"particle": "radaraddon:block/grapple_hook", "hook": "radaraddon:block/grapple_hook",
                  "tip": "radaraddon:block/grapple_tip"}, e, "GRP-1 grapple hook shell, four claws (tools/ai/gen_grapple_art.py)")


# models are drawn along +y (the muzzle / flight direction); CBC blocks face along FACING (as naval_cannon_barrel.json)
ROT = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180}, "east": {"x": 90, "y": 90},
       "west": {"x": 90, "y": 270}}


def blockstate(name, model_for):
    return {"variants": {f"facing={f}": {"model": "radaraddon:block/" + model_for(f), **r} for f, r in ROT.items()}}


def breech_blockstate():
    v = {}
    for f, r in ROT.items():
        for p in range(4):
            v[f"facing={f},power={p}"] = {"model": f"radaraddon:block/grapple_breech_p{p}", **r}
    return {"variants": v}


def fit_uv(el):
    """Slide each face's UV window back inside 0..16: a part reaching past the block (the cascabel, the crank's handle,
    the lever) gets an auto UV outside the sprite, and Minecraft then samples the neighbouring sprite in the atlas (a
    white patch on the cascabel in the game, 11-17). The window keeps its size and direction."""
    for f in el["faces"].values():
        u0, v0, u1, v1 = f["uv"]
        for i, (a, b) in enumerate(((u0, u1), (v0, v1))):
            lo, hi = min(a, b), max(a, b)
            shift = -lo if lo < 0 else 16 - hi if hi > 16 else 0
            if i == 0:
                u0, u1 = u0 + shift, u1 + shift
            else:
                v0, v1 = v0 + shift, v1 + shift
        f["uv"] = [u0, v0, u1, v1]


def models():
    out = {"grapple_barrel": barrel_model(), "grapple_hook": hook_model()}
    for p in range(4):
        out[f"grapple_breech_p{p}"] = breech_model(p)
    for m in out.values():                              # face textures refer to the model's keys as "#key"
        for el in m["elements"]:
            fit_uv(el)
            for f in el["faces"].values():
                if not f["texture"].startswith("#"):
                    f["texture"] = "#" + f["texture"]
    return out


def main():
    preview = "--preview-only" in sys.argv
    base = Path(sys.argv[sys.argv.index("--out") + 1]) if "--out" in sys.argv else RES
    tex_dir, mod_dir = base / "textures", base / "models"
    for key, fn in TEXTURES.items():
        p = tex_dir / f"{key}.png"
        p.parent.mkdir(parents=True, exist_ok=True)
        fn().save(p)
    for gone in GONE:                                   # textures of the earlier versions (user 11-17)
        old = tex_dir / gone
        if old.exists():
            old.unlink()
    (mod_dir / "block").mkdir(parents=True, exist_ok=True)
    for name, m in models().items():
        Z.fix_data(m)
        (mod_dir / "block" / f"{name}.json").write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    if not preview:
        bs = base / "blockstates"
        for name, model_for in (("grapple_barrel", lambda f: "grapple_barrel"), ("grapple_hook", lambda f: "grapple_hook")):
            (bs / f"{name}.json").write_text(json.dumps(blockstate(name, model_for), indent=2) + "\n", encoding="utf-8")
        (bs / "grapple_breech.json").write_text(json.dumps(breech_blockstate(), indent=2) + "\n", encoding="utf-8")
        for item, parent in (("grapple_barrel", "grapple_barrel"), ("grapple_breech", "grapple_breech_p1"), ("grapple_hook", "grapple_hook")):
            (mod_dir / "item" / f"{item}.json").write_text(json.dumps({"parent": "radaraddon:block/" + parent}, indent=2) + "\n", encoding="utf-8")
    print("grapple art written to", base, "(preview only)" if preview else "")


if __name__ == "__main__":
    main()
