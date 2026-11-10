"""Placeholder art for telescopic_boom (PL-011): an open steel lattice section with a slightly smaller lattice of the
same steel inside that telescopes out (user 11-03: "镂空钢结构，里面有个小钢结构可以去伸缩"). 16x16 cutout textures in a Create-like
industrial-iron / brass palette (original pixels) and multi-element block models. GPT replaces the PNGs later without
touching models or block states.
Run: python tools/ai/gen_telescopic_boom_art.py
"""
from pathlib import Path
import json

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
TEX = ROOT / "src/main/resources/assets/radaraddon/textures/block"
MOD = ROOT / "src/main/resources/assets/radaraddon/models"
NAMES = ("chord", "lattice", "inner_chord", "inner_lattice", "tip", "lug")


def hx(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


OUT, D1, D2, M1, M2, M3, L1, L2, RIV = map(hx, ("#252428", "#2f2e33", "#3a393d", "#454446", "#4f4e4f", "#5a5857",
                                                 "#6b6664", "#7d7877", "#a39d99"))
R0, R1, R2, R3, R4, R5 = map(hx, ("#3c3d40", "#5d5e60", "#747577", "#8a8b8c", "#a6a7a7", "#c9caca"))
B0, B1, B2, B3, B4 = map(hx, ("#5c4526", "#7c5f35", "#a07a42", "#c09a5a", "#ddbf82"))
HOLE = hx("#18171b")
CLEAR = (0, 0, 0, 0)


def img(fill=CLEAR):
    return Image.new("RGBA", (16, 16), fill)


def chord(base, hi, lo, edge, rivet, rivet_lo):
    """Steel bar along v (rows): flat steel along the block, shaded toward its ends - a light lip on the first row,
    then the last rows darken step by step into the joint (user 11-03: flat colours, plus shadow tones; no noise).
    Every column alike, so any 1-2 px slice reads the same."""
    im = img(base)
    px = im.load()
    for x in range(16):
        px[x, 0] = hi
        px[x, 13] = M2
        px[x, 14] = lo
        px[x, 15] = D1
    for y in range(16):
        px[0, y] = edge
        px[15, y] = edge
    return im


def line(px, pts, c):
    for x, y in pts:
        if 0 <= x < 16 and 0 <= y < 16:
            px[x, y] = c


def lattice(strut, hi, lo, gusset, bolt):
    """Open side panel: top / bottom struts and an X of 2 px diagonals in one steel colour, shaded in one direction
    only - each diagonal's right-hand pixel and the row under the top strut are the shadow tone, the struts have a
    light top edge and a dark bottom edge (user 11-03: flat, plus shadow tones; no speckle)."""
    im = img()
    px = im.load()
    for y in range(2, 14):
        x = round((y - 2) * 14 / 11)
        line(px, [(x, y)], strut)
        line(px, [(x + 1, y)], lo)
        line(px, [(14 - x, y)], strut)
        line(px, [(15 - x, y)], lo)
    for x in range(16):
        px[x, 0] = hi
        px[x, 1] = strut
        px[x, 2] = lo if px[x, 2][3] == 0 else px[x, 2]
        px[x, 14] = strut
        px[x, 15] = lo
    return im


def tip():
    """Tip head frame: a 2 px guide collar - dark outline, light top / left lip, shadowed bottom / right - open in the
    middle, since the inner section (14 px) slides through it."""
    im = img()
    px = im.load()
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = OUT
    for i in range(1, 15):
        px[i, 1] = px[1, i] = L1
        px[i, 14] = px[14, i] = D2
    px[14, 1] = px[1, 14] = M3
    return im


def lug():
    """Brass lifting ear with a pin hole (two on the tip): flat brass, light top / left, dark bottom / right."""
    im = img(B2)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = OUT
        if 0 < i < 15:
            px[i, 1] = px[1, i] = B3
            px[i, 14] = px[14, i] = B1
    for x in range(6, 10):
        for y in range(6, 10):
            px[x, y] = HOLE
    return im


def hinge_plate():
    """Boom luff hinge plates (base and cheeks): flat steel, light top / left lip, shadowed bottom / right, a bolt in
    each corner. Five colours."""
    im = img(M3)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = OUT
    for i in range(1, 15):
        px[i, 1] = px[1, i] = L1
        px[i, 14] = px[14, i] = D2
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = RIV
    return im


def cable():
    """Steel wire rope along v (RIG-S1, user 11-06 "钢索的材质 感觉很脏"). Each face of the rope is 0.09 block wide, so all
    16 texels across it land in a pixel or two: the old dark diagonal strands (a pattern across x) sampled into grey-black
    noise. Now the same across x - plain dark (black-grey, user 11-06 "还是很脏 而且需要黑灰色": a light grey try was
    rejected) greased steel along v, with a faint lay groove every 4 rows (at most ~11/255 apart, so it reads as one
    colour and does not band). Three colours."""
    rows = [hx("#46494c"), hx("#46494c"), hx("#414447"), hx("#3b3e41")]
    im = img(rows[1])
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = rows[y % 4]
    return im


def drum():
    """Iron wire drum (user 11-03: iron colour): wound rope as grooves across the drum - light ridge, iron, dark
    groove - plus the dark outline at the drum's ends. Four colours."""
    im = img(M3)
    px = im.load()
    # period 4 rows (divides 16): the texture wraps seamlessly when the renderer scrolls it to turn the drum
    for y in range(16):
        c = L1 if y % 4 == 0 else M3 if y % 4 in (1, 2) else D2
        for x in range(16):
            px[x, y] = c
    for y in range(16):
        px[0, y] = px[15, y] = OUT
    return im


def steel():
    """Flat steel for continuous model surfaces: one colour inside, so neighbouring boxes read as one piece; only the
    texture's own border (light top / left, dark bottom / right) shows where a face reaches a block edge."""
    im = img(M3)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[0, i] = L1
        px[i, 15] = px[15, i] = D2
    return im


def hook_plate():
    """Crane hook cheek plates (BOOM-3): yellow / black diagonal warning stripes, period 8 (so it tiles), with a dark
    rim. Four colours."""
    Y1, Y2 = hx("#d8a72a"), hx("#b78518")
    im = img(Y1)
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = (x + y) % 8
            px[x, y] = Y1 if k < 3 else Y2 if k == 3 else OUT if k < 7 else D1
    for i in range(16):
        px[i, 0] = px[0, i] = px[i, 15] = px[15, i] = D1
    return im


def build():
    return {
        "chord": chord(M3, L1, D2, OUT, RIV, D1),
        "lattice": lattice(M3, L1, D2, L1, B3),
        "inner_chord": chord(M3, L1, D2, OUT, RIV, D1),
        "inner_lattice": lattice(M3, L1, D2, L1, B3),
        "tip": tip(),
        "lug": lug(),
        "hinge_plate": hinge_plate(),
        "drum": drum(),
        "steel": steel(),
    }


# ---- KD-1 turret drive (传动控制座): steel casing, a brass channel icon on each side, shaft holes on the axis ends ----
DRIVE_ICONS = {
    # brass pixel icons on the side plates (x, y with y down): what this drive moves
    "luff": [(3, 12), (4, 11), (5, 10), (6, 9), (7, 8), (8, 7), (9, 6), (10, 5), (11, 4), (12, 3),
             (10, 3), (11, 3), (12, 4), (12, 5), (3, 13), (4, 13), (5, 13), (6, 13), (7, 13)],
    "boom": [(x, 8) for x in range(3, 13)] + [(4, 7), (4, 9), (5, 6), (5, 10), (11, 7), (11, 9), (10, 6), (10, 10)],
    "hoist": [(8, y) for y in range(2, 10)] + [(7, 2), (9, 2), (8, 10), (7, 11), (6, 11), (5, 10), (5, 9), (9, 11),
                                                (10, 11), (11, 10), (11, 9), (11, 8)],
    "turret": [(5, 4), (6, 3), (7, 3), (8, 3), (9, 3), (10, 4), (11, 5), (12, 6), (12, 7), (12, 8), (12, 9), (11, 10),
               (10, 11), (9, 12), (8, 12), (7, 12), (6, 12), (5, 11), (4, 10), (3, 9), (3, 8), (3, 7), (3, 6),
               (2, 5), (3, 5), (4, 5)],
}


def drive_side(channel):
    """Casing side: flat steel with a light / dark rim and four corner bolts, the channel's brass icon in the middle."""
    im = steel()
    px = im.load()
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[x, y] = RIV
    for x, y in DRIVE_ICONS[channel]:
        px[x, y] = B3
        if x + 1 < 15 and y + 1 < 15 and (x + 1, y + 1) not in DRIVE_ICONS[channel]:
            px[x + 1, y + 1] = B1 if px[x + 1, y + 1] == M3 else px[x + 1, y + 1]
    return im


def drive_end():
    """Casing end: steel with a round-ish 6 px hole (the shaft shows through) and a dark bearing ring round it."""
    im = steel()
    px = im.load()
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            r = (dx * dx + dy * dy) ** 0.5
            if r < 3.2:
                px[x, y] = CLEAR
            elif r < 4.6:
                px[x, y] = D1
    return im


def drive_model(channel):
    """KD-1 turret drive, shaft along the model's Y (block states turn it): four 2 px side walls (inner faces too, seen
    through the holes) and two 2 px end plates with the shaft hole; Create's shaft is drawn through it by the BE."""
    sd, en, st = "#side", "#end", "#steel"

    def wall(name, a, b, outer):
        el = _box(name, a, b, st)
        el["faces"][outer] = f(sd, el["faces"][outer]["uv"])
        for d in ("up", "down"):
            el["faces"][d] = f(st, el["faces"][d]["uv"])
        return el
    els = [wall("wall west", [0, 2, 0], [2, 14, 16], "west"), wall("wall east", [14, 2, 0], [16, 14, 16], "east"),
           wall("wall north", [2, 2, 0], [14, 14, 2], "north"), wall("wall south", [2, 2, 14], [14, 14, 16], "south")]
    for name, y0, y1 in (("end top", 14, 16), ("end bottom", 0, 2)):
        el = _box(name, [0, y0, 0], [16, y1, 16], st)
        el["faces"]["up"] = f(en, [0, 0, 16, 16])
        el["faces"]["down"] = f(en, [0, 0, 16, 16])
        for d, outer in (("north", "north"), ("south", "south"), ("east", "east"), ("west", "west")):
            el["faces"][d] = f(sd, el["faces"][d]["uv"])
        els.append(el)
    return {"credit": "radaraddon KD-1 placeholder (tools/ai/gen_telescopic_boom_art.py)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "radaraddon:block/crane_drive_end",
                         "side": f"radaraddon:block/crane_drive_side_{channel}",
                         "end": "radaraddon:block/crane_drive_end",
                         "steel": "radaraddon:block/telescopic_boom_steel"},
            "elements": els}


def extra():
    """Textures outside the telescopic_boom_ prefix."""
    out = {"crane_hook_plate": hook_plate(), "crane_drive_end": drive_end()}
    for ch in DRIVE_ICONS:
        out[f"crane_drive_side_{ch}"] = drive_side(ch)
    return out


# ---- models (front = +Y; block states turn them) ------------------------------------------------------------------
def f(tex, uv):
    return {"texture": tex, "uv": uv}


def bar(name, x0, z0, w, y0, y1, tex):
    """Square bar along Y."""
    return {"name": name, "from": [x0, y0, z0], "to": [x0 + w, y1, z0 + w],
            "faces": {"north": f(tex, [7, 16 - y1, 7 + w, 16 - y0]), "south": f(tex, [7, 16 - y1, 7 + w, 16 - y0]),
                      "east": f(tex, [7, 16 - y1, 7 + w, 16 - y0]), "west": f(tex, [7, 16 - y1, 7 + w, 16 - y0]),
                      "up": f(tex, [7, 7, 7 + w, 7 + w]), "down": f(tex, [7, 7, 7 + w, 7 + w])}}


def panels(name, lo, hi, bw, y0, y1, tex):
    """Four zero-thickness lattice panels, one per side of the box [lo, hi]^2, in the plane of the bars' centres and
    spanning only between the bars (bar width bw)."""
    off = round(bw) / 2  # inside the bars, on the half-pixel grid
    a, b = lo + off, hi - off
    lo, hi = lo + bw, hi - bw
    uv = [lo, 16 - y1, hi, 16 - y0]
    return [
        {"name": name + " N", "from": [lo, y0, a], "to": [hi, y1, a],
         "faces": {"north": f(tex, uv), "south": f(tex, uv)}},
        {"name": name + " S", "from": [lo, y0, b], "to": [hi, y1, b],
         "faces": {"north": f(tex, uv), "south": f(tex, uv)}},
        {"name": name + " W", "from": [a, y0, lo], "to": [a, y1, hi],
         "faces": {"west": f(tex, uv), "east": f(tex, uv)}},
        {"name": name + " E", "from": [b, y0, lo], "to": [b, y1, hi],
         "faces": {"west": f(tex, uv), "east": f(tex, uv)}},
    ]


# inner lattice (user 11-03: same colour as the outer one, not much thinner, and the extension does not taper):
# 14 px square (1..15) right inside 1 px outer chords, 1.5 px bars; it is what slides out (renderer stages match it)
OUTER_BAR = 1
INNER_LO, INNER_HI, INNER_BAR = 1, 15, 1.5


def model(is_tip):
    els = []
    for x0, z0 in ((0, 0), (15, 0), (0, 15), (15, 15)):
        els.append(bar("chord", x0, z0, OUTER_BAR, 0, 16, "#chord"))
    els += panels("lattice", 0, 16, OUTER_BAR, 0, 16, "#lattice")
    # the inner section is not part of the block model: it slides, so renderers draw it (TelescopicBoomRenderer in a
    # structure, TelescopicBoomBlockRenderer for loose blocks), 14 px like INNER_LO..INNER_HI
    tex = {"particle": "radaraddon:block/telescopic_boom_chord",
           "chord": "radaraddon:block/telescopic_boom_chord",
           "lattice": "radaraddon:block/telescopic_boom_lattice"}
    if is_tip:
        els.append({"name": "head frame", "from": [0, 15, 0], "to": [16, 16, 16],
                    "faces": {"up": f("#tip", [0, 0, 16, 16]), "down": f("#tip", [0, 0, 16, 16]),
                              "north": f("#chord", [0, 0, 16, 1]), "south": f("#chord", [0, 0, 16, 1]),
                              "east": f("#chord", [0, 0, 16, 1]), "west": f("#chord", [0, 0, 16, 1])}})
        for z0, z1 in ((-1, 0), (16, 17)):
            els.append({"name": "ear", "from": [6, 11, z0], "to": [10, 16, z1],
                        "faces": {"north": f("#lug", [3, 0, 13, 12]), "south": f("#lug", [3, 0, 13, 12]),
                                  "east": f("#lug", [0, 0, 1, 12]), "west": f("#lug", [0, 0, 1, 12]),
                                  "up": f("#lug", [3, 0, 13, 1]), "down": f("#lug", [3, 15, 13, 16])}})
        tex["tip"] = "radaraddon:block/telescopic_boom_tip"
        tex["lug"] = "radaraddon:block/telescopic_boom_lug"
    return {"credit": "radaraddon PL-011 placeholder (tools/ai/gen_telescopic_boom_art.py)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout", "ambientocclusion": False,
            "textures": tex, "elements": els}


def _box(name, a, b, tex):
    def uv(d):
        if d in ("north", "south"):
            return [a[0], 16 - b[1], b[0], 16 - a[1]]
        if d in ("east", "west"):
            return [a[2], 16 - b[1], b[2], 16 - a[1]]
        return [a[0], a[2], b[0], b[2]]
    return {"name": name, "from": a, "to": b,
            "faces": {d: f(tex, [min(16, max(0, v)) for v in uv(d)])
                      for d in ("north", "south", "east", "west", "up", "down")}}


def hinge_model():
    """Boom luff hinge, facing north (the boom runs out of the north face). Its middle is the boom's foot section -
    drawn by the renderers, turning with the boom about the pin - so the block model holds only the fixed parts, all
    outside the boom's width so nothing turning can cut into them (user 11-03: "a boom block inside, linked on both
    sides"): a bracket on each side (foot plate, upright, pin boss) and the brass pin across through the centre."""
    pl, lg = "#plate", "#pin"
    els = []
    # big brackets (user 11-03: "the fixed brackets can be bigger"): 5 px thick plates the full depth of the block,
    # up past the pin, on wide foot plates, with a large brass boss round the pin
    for side, x0, x1, fx0, fx1 in (("west", -5, 0, -8, 0), ("east", 16, 21, 16, 24)):
        els += [_box("foot " + side, [fx0, 0, 0], [fx1, 3, 16], pl),
                _box("upright " + side, [x0, 3, 1], [x1, 14, 15], pl),
                _box("cap " + side, [x0, 14, 4], [x1, 16, 12], pl),
                _box("boss " + side, [x0 - (1 if side == "west" else 0), 4, 4], [x1 + (1 if side == "east" else 0), 12, 12], lg)]
    els.append(_box("pin", [-7, 7, 7], [23, 9, 9], lg))
    return {"credit": "radaraddon PL-011 placeholder (tools/ai/gen_telescopic_boom_art.py)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "radaraddon:block/telescopic_boom_hinge_plate",
                         "plate": "radaraddon:block/telescopic_boom_hinge_plate",
                         "pin": "radaraddon:block/telescopic_boom_lug"},
            "elements": els}


def sheave_model():
    """Crane cable sheave as a round iron wire drum (user 11-03: like the reference's drums, iron coloured), facing
    north = the cable runs north-south, so the drum's axle lies east-west: a drum wound with rope (an octagon from three
    boxes), iron end flanges, two side brackets on a base plate."""
    drum_t, pl = "#drum", "#plate"
    els = [_box("base", [1, 0, 3], [15, 2, 13], pl),
           _box("bracket west", [1, 2, 5], [3, 12, 11], pl),
           _box("bracket east", [13, 2, 5], [15, 12, 11], pl),
           _box("drum a", [4, 3, 5], [12, 13, 11], drum_t),
           _box("drum b", [4, 4, 4], [12, 12, 12], drum_t),
           _box("drum c", [4, 5, 3], [12, 11, 13], drum_t),
           _box("flange west", [3, 2, 3], [4, 14, 13], pl),
           _box("flange west 2", [3, 3, 2], [4, 13, 14], pl),
           _box("flange east", [12, 2, 3], [13, 14, 13], pl),
           _box("flange east 2", [12, 3, 2], [13, 13, 14], pl),
           _box("axle", [0, 7, 7], [16, 9, 9], pl)]
    return {"credit": "radaraddon PL-011 placeholder (tools/ai/gen_telescopic_boom_art.py)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "radaraddon:block/telescopic_boom_hinge_plate",
                         "plate": "radaraddon:block/telescopic_boom_hinge_plate",
                         "drum": "radaraddon:block/telescopic_boom_drum"},
            "elements": els}


def boom_head_model():
    """Crane boom head, facing north (forward = -z; its back face z 16 meets the end of the boom's 14 px inner section).
    Built around how the parts join (user 11-03: "no continuity"):
    - back: an end plate the size of the inner section with four corner sockets round its chord ends;
    - side plates in line with the inner section's sides (x 1-3 and 13-15), running from the sockets forward and
      rounding off round the drum (radius ~7 about the drum axle);
    - the rope drum between the plates (axle y 9 / z 2, radius 5) with axle bosses on the plates' outer faces;
    - a hood over the drum's front and top only: the luffing cable comes in over the drum's rear-top, the hook rope
      drops from its front, below the hood lip;
    - two cross ties behind the drum, low, clear of the cable path.
    Flat steel texture, so the boxes of one part read as one surface."""
    st, dr = "#steel", "#drum"
    yc, zc = 9, 2
    els = [_box("end plate", [1, 1, 15], [15, 15, 16], st)]
    for x0, y0 in ((1, 1), (12, 1), (1, 12), (12, 12)):
        els.append(_box(f"socket {x0} {y0}", [x0, y0, 12], [x0 + 3, y0 + 3, 15], st))
    for side, x0, x1 in (("west", 1, 3), ("east", 13, 15)):
        els += [_box(f"plate {side}", [x0, 1, 4], [x1, 15, 15], st),
                _box(f"plate {side} arc 1", [x0, 2, -1], [x1, 15, 4], st),
                _box(f"plate {side} arc 2", [x0, 3, -3], [x1, 14, -1], st),
                _box(f"plate {side} arc 3", [x0, 5, -4], [x1, 12, -3], st)]
    els += [_box("drum a", [3, yc - 5, zc - 2], [13, yc + 5, zc + 2], dr),
            _box("drum b", [3, yc - 4, zc - 4], [13, yc + 4, zc + 4], dr),
            _box("drum c", [3, yc - 2, zc - 5], [13, yc + 2, zc + 5], dr),
            _box("boss west", [0, yc - 2, zc - 2], [1, yc + 2, zc + 2], st),
            _box("boss east", [15, yc - 2, zc - 2], [16, yc + 2, zc + 2], st),
            _box("hood crown", [3, 15, -1], [13, 16, 2], st),
            _box("hood shoulder", [3, 14, -3], [13, 15, -1], st),
            _box("hood lip", [3, 12, -4], [13, 14, -3], st),
            _box("tie low", [3, 1, 10], [13, 3, 14], st),
            _box("tie mid", [3, 7, 12], [13, 9, 14], st),
            # BOOM-3 hoist: the rope leaves the drum's underside, runs back under a guide sheave low under the head's
            # centre (centre y 1.5 / z 8, radius 2: CraneHoistMath.PIVOT_DOWN / SHEAVE_RADIUS; low, so the plumb rope
            # clears the boom behind the head at high luff) and drops plumb to the hook; the axle pin spans the side
            # plates' bottom edges
            _box("guide sheave a", [6, -0.5, 7], [10, 3.5, 9], dr),
            _box("guide sheave b", [6, 0.5, 6], [10, 2.5, 10], dr),
            _box("guide axle", [3, 1, 7.5], [13, 2, 8.5], st),
            _box("hoist rope", [7.5, 3.5, 2.5], [8.5, 4.5, 7.5], "#cable")]
    # bolt rows on the side plates' outer faces, along the top and bottom edges where the ties and sockets join them
    for side, x0, x1 in (("west", 0, 1), ("east", 15, 16)):
        for z in (6, 9, 12):
            for y in (2, 11):
                els.append(_box(f"bolt {side} {z} {y}", [x0, y, z], [x1, y + 1, z + 1], st))
    return {"credit": "radaraddon PL-011 placeholder (tools/ai/gen_telescopic_boom_art.py)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "radaraddon:block/telescopic_boom_steel",
                         "steel": "radaraddon:block/telescopic_boom_steel",
                         "drum": "radaraddon:block/telescopic_boom_drum",
                         "cable": "radaraddon:block/crane_cable"},
            "elements": els}


def hook_model():
    """Crane hook (吊钩, BOOM-3), facing north: a sheave block - two striped cheek plates round a grooved sheave, a
    crosshead on top where the hoist rope's socket sits (y 15 = CraneHoistMath.HOOK_TOP above the centre), a bottom
    crossbar - and below it a forged J hook (shank, bowl, tip; open between tip and shank)."""
    st, dr, pl = "#steel", "#drum", "#plate"
    els = [_box("cheek west", [4, 7, 4], [5, 15, 12], pl),
           _box("cheek east", [11, 7, 4], [12, 15, 12], pl),
           _box("sheave", [5, 9, 6], [11, 14, 10], dr),
           _box("sheave pin", [3.5, 11, 7.5], [12.5, 12, 8.5], st),
           _box("crosshead", [5, 14, 6], [11, 15, 10], st),
           _box("crossbar", [4, 7, 5], [12, 8, 11], st),
           _box("shank", [7, 3, 7], [9, 7, 9], st),
           _box("bowl", [7, 1, 4], [9, 3, 9], st),
           _box("tip", [7, 3, 4], [9, 5, 6], st)]
    return {"credit": "radaraddon BOOM-3 placeholder (tools/ai/gen_telescopic_boom_art.py)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "radaraddon:block/crane_hook_plate",
                         "plate": "radaraddon:block/crane_hook_plate",
                         "steel": "radaraddon:block/telescopic_boom_steel",
                         "drum": "radaraddon:block/telescopic_boom_drum"},
            "elements": els}


def main():
    for old in ("side", "flange", "end", "sleeve"):
        p = TEX / f"telescopic_boom_{old}.png"
        if p.exists():
            p.unlink()
    for name, im in build().items():
        im.save(TEX / f"telescopic_boom_{name}.png")
    for name, im in extra().items():
        im.save(TEX / f"{name}.png")
    for tip_ in (False, True):
        p = MOD / "block" / ("telescopic_boom_tip.json" if tip_ else "telescopic_boom.json")
        p.write_text(json.dumps(model(tip_), indent=2) + "\n", encoding="utf-8")
    (TEX / "crane_cable.png").parent.mkdir(parents=True, exist_ok=True)
    cable().save(TEX / "crane_cable.png")
    (MOD / "block" / "crane_cable_sheave.json").write_text(json.dumps(sheave_model(), indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "crane_cable_sheave.json").write_text(
        json.dumps({"parent": "radaraddon:block/crane_cable_sheave"}, indent=2) + "\n", encoding="utf-8")
    rots = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}}
    (MOD.parent / "blockstates" / "crane_cable_sheave.json").write_text(json.dumps(
        {"variants": {f"facing={d}": dict({"model": "radaraddon:block/crane_cable_sheave"}, **r) for d, r in rots.items()}},
        indent=2) + "\n", encoding="utf-8")
    (MOD / "block" / "crane_boom_head.json").write_text(json.dumps(boom_head_model(), indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "crane_boom_head.json").write_text(
        json.dumps({"parent": "radaraddon:block/crane_boom_head"}, indent=2) + "\n", encoding="utf-8")
    # full keys (facing and hook): hook=true only marks a hook below it (BOOM-3), same model
    (MOD.parent / "blockstates" / "crane_boom_head.json").write_text(json.dumps(
        {"variants": {f"facing={d},hook={h}": dict({"model": "radaraddon:block/crane_boom_head"}, **r)
                      for d, r in rots.items() for h in ("false", "true")}},
        indent=2) + "\n", encoding="utf-8")
    (MOD / "block" / "crane_hook.json").write_text(json.dumps(hook_model(), indent=2) + "\n", encoding="utf-8")
    # KD-1 turret drive: one model per channel, shaft axis like Create's (y: as is, z: x 90, x: x 90 y 90)
    for ch in DRIVE_ICONS:
        (MOD / "block" / f"crane_drive_{ch}.json").write_text(json.dumps(drive_model(ch), indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "crane_drive.json").write_text(
        json.dumps({"parent": "radaraddon:block/crane_drive_luff"}, indent=2) + "\n", encoding="utf-8")
    axes = {"y": {}, "z": {"x": 90}, "x": {"x": 90, "y": 90}}
    (MOD.parent / "blockstates" / "crane_drive.json").write_text(json.dumps(
        {"variants": {f"axis={a},channel={ch}": dict({"model": f"radaraddon:block/crane_drive_{ch}"}, **r)
                      for a, r in axes.items() for ch in DRIVE_ICONS}}, indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "crane_hook.json").write_text(
        json.dumps({"parent": "radaraddon:block/crane_hook"}, indent=2) + "\n", encoding="utf-8")
    (MOD.parent / "blockstates" / "crane_hook.json").write_text(json.dumps(
        {"variants": {f"facing={d}": dict({"model": "radaraddon:block/crane_hook"}, **r) for d, r in rots.items()}},
        indent=2) + "\n", encoding="utf-8")
    (MOD / "block" / "boom_luff_hinge.json").write_text(json.dumps(hinge_model(), indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "boom_luff_hinge.json").write_text(
        json.dumps({"parent": "radaraddon:block/boom_luff_hinge"}, indent=2) + "\n", encoding="utf-8")
    bs = MOD.parent / "blockstates" / "boom_luff_hinge.json"
    bs.write_text(json.dumps({"variants": {f"facing={d}": ({"model": "radaraddon:block/boom_luff_hinge", "y": y}
                                                            if y else {"model": "radaraddon:block/boom_luff_hinge"})
                                           for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}},
                             indent=2) + "\n", encoding="utf-8")
    print("written")


if __name__ == "__main__":
    main()
