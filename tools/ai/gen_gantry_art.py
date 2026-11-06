"""Gantry crane art v2 (PL-015 GAN-A; user 11-05 "关于美术 你先基于目前的吊机的经验来先自己搞", 11-06 "龙门吊的相关模型
你重置一下 一堆bug 还很丑"): the trolley, the gantry base and the heavy rail, rebuilt.
v1 problems fixed here:
  - the rail was 12 px tall but a full occluding cube: the faces of blocks next to it were culled and the world showed
    through the gap (now: a real 12 px bed + rail shape in CraneRailBlock, no occlusion, cullface only on the bed);
  - the gantry base's shaft ports were painted black on a solid box, so Create's half shafts turned out of sight inside
    it (now: a hollow shell with real see-through bearing holes, as the KD-1 turret drive);
  - the trolley's wheels were boxes with a disc painted on (now: round wheels from a cross of two boxes);
  - auto UVs, mixed textures on tiny faces, dull all-dark look (now: every face's UV written out, no two elements share a
    face plane, crane-yellow paint on the trolley, warning bands on the base).
Palette and drawing rules as the telescopic boom (tools/ai/gen_telescopic_boom_art.py): flat colours plus shadow tones,
no noise; its steel / drum / warning textures are reused. Model names and block states as GAN-1 / GAN-2 registered them.
Run: python tools/ai/gen_gantry_art.py
"""
from pathlib import Path
import json

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
TEX = ROOT / "src/main/resources/assets/radaraddon/textures/block"
MOD = ROOT / "src/main/resources/assets/radaraddon/models"


def hx(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


OUT, D1, D2, M1, M2, M3, L1, L2, RIV = map(hx, ("#252428", "#2f2e33", "#3a393d", "#454446", "#4f4e4f", "#5a5857",
                                                 "#6b6664", "#7d7877", "#a39d99"))
B0, B1, B2, B3, B4 = map(hx, ("#5c4526", "#7c5f35", "#a07a42", "#c09a5a", "#ddbf82"))
# crane paint (the hook's warning yellow, three tones) and its dark edge
P0, P1, P2, P3 = map(hx, ("#7d5a12", "#b78518", "#d8a72a", "#efc75a"))
C0, C1, C2, C3 = map(hx, ("#7a7b7e", "#8c8d90", "#9b9c9f", "#b0b1b3"))
CLEAR = (0, 0, 0, 0)


def img(fill=CLEAR):
    return Image.new("RGBA", (16, 16), fill)


def frame(px, light, dark, out=OUT):
    """Dark outline, light top / left lip, shadowed bottom / right."""
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = out
    for i in range(1, 15):
        px[i, 1] = px[1, i] = light
        px[i, 14] = px[14, i] = dark


def paint():
    """Crane-yellow painted steel: flat paint, light top / left lip, shadowed bottom / right, rivets in the corners."""
    im = img(P2)
    px = im.load()
    frame(px, P3, P1, P0)
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = P0
    return im


def stripes():
    """Yellow / black warning band (period 8, tiles), dark rim at top and bottom only (it runs along a beam)."""
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = (x + y) % 8
            px[x, y] = P2 if k < 3 else P1 if k == 3 else OUT if k < 7 else D1
    for x in range(16):
        px[x, 0] = px[x, 15] = OUT
    return im


# pixel circles as nested boxes: (half width, half height) of each box, widest last; R = the circle's radius
DISC7 = ((1.5, 3.5), (2.5, 2.5), (3.5, 1.5))
DISC6 = ((1, 3), (2, 2), (3, 1))
SHEET_DISC7 = (0, 0)     # wheel sheet: the 7 px flanged wheel face at 1 texel per model pixel
SHEET_DISC6 = (8, 0)     # the 6 px trolley wheel face
SHEET_CAP = (0, 8)       # a 2 px axle-box cap


def disc_mask(shape):
    r = max(h for h, _ in shape)
    n = int(2 * r)
    return {(x, y) for x in range(n) for y in range(n)
            if any(abs(x + 0.5 - r) < hw and abs(y + 0.5 - r) < hh for hw, hh in shape)}, n


def wheel():
    """Wheel sheet (v3, user 11-06 "这轮子都没建模好啊"): wheel faces drawn at one texel per model pixel, so a wheel has
    the block's own pixel size - the 7 px flanged wheel of the bogie, the 6 px trolley wheel, an axle-box cap. Each face:
    dark rim on the round outline (the model's nested boxes make the outline), steel web lit top-left, brass hub, axle."""
    im = img(D1)
    px = im.load()
    for shape, (ox, oy) in ((DISC7, SHEET_DISC7), (DISC6, SHEET_DISC6)):
        mask, n = disc_mask(shape)
        c = (n - 1) / 2
        for (x, y) in mask:
            rim = any((x + dx, y + dy) not in mask for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            dx, dy = x - c, y - c
            hub = abs(dx) <= 1 and abs(dy) <= 1
            # light web inside a dark rim, so the round outline reads at a distance
            if rim:
                col = M2 if dx + dy < -1 else D1
            elif hub:
                col = D1 if dx == 0 and dy == 0 else B4 if dx + dy < 0 else B2 if dx + dy > 0 else B3
            else:
                col = RIV if dx + dy < -1.5 else L2 if dx + dy < 1.5 else L1
            px[ox + x, oy + y] = col
    ox, oy = SHEET_CAP
    for (x, y), col in {(0, 0): B4, (1, 0): B3, (0, 1): B3, (1, 1): B1}.items():
        px[ox + x, oy + y] = col
    return im


def tread():
    """Wheel tread and flanges: dark steel, a lighter running band."""
    im = img(D2)
    px = im.load()
    for x in range(16):
        px[x, 0] = px[x, 15] = OUT
        for y in (6, 7, 8, 9):
            px[x, y] = M3 if y in (7, 8) else M2
    return im


def motor():
    """Hoist motor casing: dark steel with cooling fins (light ridge / dark groove every 3 rows), brass name plate."""
    im = img(M2)
    px = im.load()
    for y in range(1, 15):
        c = L1 if y % 3 == 1 else M2 if y % 3 == 2 else D1
        for x in range(1, 15):
            px[x, y] = c
    frame(px, M3, D2)
    for y in range(6, 10):
        for x in range(5, 11):
            px[x, y] = B3 if y == 6 or x == 5 else B1 if y == 9 or x == 10 else B2
    return im


def shell():
    """Gantry base shell: dark steel plate, light top / left lip, shadowed bottom / right, a bolt in each corner."""
    im = img(M3)
    px = im.load()
    frame(px, L1, D2)
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = RIV
    return im


def port():
    """Shaft face: the shell plate with a see-through bearing hole (Create's half shaft turns in it), a dark bearing ring
    and a brass collar round it, as the turret drive's ends."""
    im = shell()
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if d < 3.2:
                px[x, y] = CLEAR
            elif d < 4.4:
                px[x, y] = D1
            elif d < 5.6:
                px[x, y] = B3 if (x + y) < 15 else B1
    return im


def flange():
    """Gantry base front (the gantry's foot meets it): warning border round a steel plate carrying a brass mounting
    flange - a ring with eight bolts."""
    im = img(M3)
    px = im.load()
    for y in range(16):
        for x in range(16):
            if x < 2 or x > 13 or y < 2 or y > 13:
                k = (x + y) % 6
                px[x, y] = P2 if k < 2 else P1 if k == 2 else OUT if k < 5 else D1
    for i in range(2, 14):
        px[i, 2] = px[2, i] = L1
        px[i, 13] = px[13, i] = D2
    for y in range(3, 13):
        for x in range(3, 13):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if 2.6 < d <= 4.9:
                px[x, y] = B3 if (x + y) < 13 else B1 if (x + y) > 17 else B2
            elif d <= 2.6:
                px[x, y] = D2
    for (x, y) in ((7, 3), (8, 12), (3, 8), (12, 7), (4, 4), (11, 11), (4, 11), (11, 4)):
        px[x, y] = RIV
    return im


def bed():
    """Concrete rail bed: flat light grey, light top / left lip and a shadowed seam at the edges (slabs laid end to end)."""
    im = img(C2)
    px = im.load()
    frame(px, C3, C0, C0)
    for (x, y) in ((5, 5), (10, 10), (11, 4)):
        px[x, y] = C1
    return im


def tie():
    """Steel tie plate: framed dark steel, two bolts."""
    im = img(M2)
    px = im.load()
    frame(px, M3, D1)
    for (x, y) in ((3, 7), (12, 7), (3, 8), (12, 8)):
        px[x, y] = RIV if y == 7 else D1
    return im


def rail_head():
    """Running surface: bright steel, polished band along the rail (rows run along it)."""
    im = img(L1)
    px = im.load()
    for y in range(16):
        px[0, y] = px[15, y] = M3
        for x in range(4, 12):
            px[x, y] = L2 if x not in (7, 8) else RIV
    return im


def rail_steel():
    """Rail web / foot: dark steel, light upper edge."""
    im = img(M1)
    px = im.load()
    for x in range(16):
        px[x, 0] = M3
        px[x, 15] = D1
    return im


TEXTURES = {
    "crane_trolley_paint": paint, "crane_trolley_stripe": stripes, "crane_trolley_wheel": wheel,
    "crane_trolley_tread": tread, "crane_trolley_motor": motor,
    "crane_gantry_shell": shell, "crane_gantry_port": port, "crane_gantry_flange": flange,
    "crane_rail_bed": bed, "crane_rail_plate": tie, "crane_rail_head": rail_head, "crane_rail_web": rail_steel,
}
# v1 textures no longer used
OLD = ("crane_trolley_frame", "crane_rail_web_old")


# ---- models ------------------------------------------------------------------------------------------------------------

DIRS = ("north", "south", "east", "west", "up", "down")


def auto_uv(d, a, b):
    """Minecraft's own UV for face d of an element a..b (FaceBakery), written out so every face is explicit."""
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {"up": [x0, z0, x1, z1], "down": [x0, 16 - z1, x1, 16 - z0],
            "north": [16 - x1, 16 - y1, 16 - x0, 16 - y0], "south": [x0, 16 - y1, x1, 16 - y0],
            "west": [z0, 16 - y1, z1, 16 - y0], "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0]}[d]


def box(name, a, b, tex, faces=DIRS, uv=None, cull=()):
    """An element; tex: one texture key, or {face: key} (a face missing from the dict is left out); uv: {face: uv}
    overrides; cull: faces on the block boundary that a full neighbour hides."""
    el = {"name": name, "from": list(a), "to": list(b), "faces": {}}
    for d in faces:
        t = tex.get(d) if isinstance(tex, dict) else tex
        if t is None:
            continue
        f = {"texture": t, "uv": (uv or {}).get(d, auto_uv(d, a, b))}
        if d in cull:
            f["cullface"] = d
        el["faces"][d] = f
    return el


def disc(name, x0, x1, cy, cz, shape, sheet, side, edge, sides=("east", "west"), edges=("north", "south", "up", "down"),
         inset=0.05):
    """A round part on an axle along x (a wheel, a flange): nested boxes making a pixel circle (shape: half width / half
    height per box) centred at (cy, cz). Each box's side faces map its own part of the wheel sheet at one texel per pixel
    (sheet: where the face sits on the sheet), so the boxes show the same pixels where they overlap; each next box is
    `inset` narrower in x so no two side faces share a plane (test_model_zfight)."""
    r = max(h for h, _ in shape)
    ou, ov = sheet
    out = []
    for k, (hz, hy) in enumerate(shape):
        tex = {d: side for d in sides}
        tex.update({d: edge for d in edges})
        uv = [ou + r - hz, ov + r - hy, ou + r + hz, ov + r + hy]
        out.append(box(name, (x0 + k * inset, cy - hy, cz - hz), (x1 - k * inset, cy + hy, cz + hz), tex,
                       faces=tuple(sides) + tuple(edges), uv={d: uv for d in sides}))
    return out


def model(textures, elements, credit, ao=True):
    m = {"credit": credit, "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
         "textures": textures, "elements": elements}
    if not ao:
        m["ambientocclusion"] = False
    return m


FULL = [0, 0, 16, 16]


def trolley_model():
    """Riding on a girder below, travelling north. Two yellow side frames on four round wheels, warning-striped end
    beams, a deck, and on it the hoist: a drum between two cheeks and its motor - the far side, where the boom head goes.
    Hung under a girder the block state turns it over (wheels up against the girder, hoist below)."""
    t = {"particle": "radaraddon:block/crane_trolley_paint", "paint": "radaraddon:block/crane_trolley_paint",
         "stripe": "radaraddon:block/crane_trolley_stripe", "wheel": "radaraddon:block/crane_trolley_wheel",
         "tread": "radaraddon:block/crane_trolley_tread", "motor": "radaraddon:block/crane_trolley_motor",
         "steel": "radaraddon:block/telescopic_boom_steel", "plate": "radaraddon:block/telescopic_boom_hinge_plate",
         "drum": "radaraddon:block/telescopic_boom_drum"}
    e = []
    # wheels (v3, user 11-06 "这轮子都没建模好啊"): 6 px round, 2 px wide, a pixel circle of three nested boxes, on the
    # girder (y 0); the wheel face at the block's own pixel size (wheel sheet), under the side frames
    for x0 in (1, 13):
        for zc in (4, 12):
            e += disc("wheel", x0, x0 + 2, 3, zc, DISC6, SHEET_DISC6, "#wheel", "#tread")
    for x0, x1 in ((1, 4), (12, 15)):
        e.append(box("side frame", (x0, 6, 1), (x1, 10, 15), "#paint",
                     uv={"east": [1, 0, 15, 16], "west": [1, 0, 15, 16]}))
    for z0, z1, out in ((1, 3, "north"), (13, 15, "south")):
        e.append(box("end beam", (4, 7, z0), (12, 10, z1), {out: "#stripe", "up": "#paint", "down": "#paint"},
                     faces=(out, "up", "down"), uv={out: [0, 4, 16, 10]}))
    e.append(box("deck", (2, 10, 2), (14, 11, 14), {"up": "#plate", "down": "#steel", "north": "#paint", "south": "#paint",
                                                    "east": "#paint", "west": "#paint"}, uv={"up": FULL}))
    # hoist on the deck: drum (along x) between cheeks, motor beside it
    e.append(box("drum", (4, 11, 3.5), (11, 15, 7.5), {"north": "#drum", "south": "#drum", "up": "#drum"},
                 faces=("north", "south", "up"), uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16], "up": [0, 0, 16, 16]}))
    for xa, xb in ((3, 4), (11, 12)):
        e.append(box("drum cheek", (xa, 11, 3), (xb, 16, 8), "#paint", faces=("north", "south", "east", "west", "up")))
    e.append(box("motor", (5, 11, 9), (11, 15, 13), {"north": "#motor", "south": "#motor", "east": "#motor",
                                                      "west": "#motor", "up": "#steel"},
                 faces=("north", "south", "east", "west", "up"),
                 uv={"north": FULL, "south": FULL, "east": FULL, "west": FULL}))
    e.append(box("coupling", (7, 12, 7.5), (9, 14, 9), "#steel", faces=("east", "west", "up")))
    return model(t, e, "radaraddon GAN-A v3 gantry trolley (tools/ai/gen_gantry_art.py)", ao=False)


def bogie_model():
    """Gantry travel bogie (v3, user 11-06 "这轮子都没建模好啊", the dock-crane references): the foot of a gantry leg on
    the heavy rail, rolling along z. Two 7 px double-flanged wheels on the rail head (treads x 6..10 = the head, y 0 = its
    top; the flanges reach half a pixel down beside the head), axle boxes hung from a crane-yellow end carriage, a travel
    gear motor on one axle, a pedestal and a bolted seat plate for the leg on top."""
    t = {"particle": "radaraddon:block/crane_trolley_paint", "paint": "radaraddon:block/crane_trolley_paint",
         "stripe": "radaraddon:block/crane_trolley_stripe", "wheel": "radaraddon:block/crane_trolley_wheel",
         "tread": "radaraddon:block/crane_trolley_tread", "motor": "radaraddon:block/crane_trolley_motor",
         "steel": "radaraddon:block/telescopic_boom_steel", "plate": "radaraddon:block/telescopic_boom_hinge_plate"}
    e = []
    cy = 3
    for zc in (3.5, 12.5):
        # tread between the flanges: no side faces (the flanges cover them)
        e += disc("tread", 6, 10, cy, zc, DISC6, SHEET_DISC6, "#wheel", "#tread", sides=(), inset=0)
        e += disc("flange", 5, 6, cy, zc, DISC7, SHEET_DISC7, "#wheel", "#tread")
        e += disc("flange", 10, 11, cy, zc, DISC7, SHEET_DISC7, "#wheel", "#tread")
        # a small brass-capped axle box on the wheel's hub (the light web stays seen round it), hung from the carriage
        cap = [SHEET_CAP[0], SHEET_CAP[1], SHEET_CAP[0] + 2, SHEET_CAP[1] + 2]
        for xa, xb, out in ((4, 5, "west"), (11, 12, "east")):
            e.append(box("axle box", (xa, cy - 1, zc - 1), (xb, cy + 1, zc + 1),
                         {out: "#wheel", "north": "#steel", "south": "#steel", "up": "#steel", "down": "#steel"},
                         faces=(out, "north", "south", "up", "down"), uv={out: cap}))
            e.append(box("hanger", (xa + 0.2, cy + 1, zc - 0.5), (xb - 0.2, 6.5, zc + 0.5), "#steel",
                         faces=("north", "south", "east", "west")))
    # travel drive: a gear motor on the east axle box of the north wheel
    e.append(box("travel motor", (12, 1, 1), (14.5, 6, 6), {"north": "#motor", "south": "#motor", "east": "#motor",
                                                            "up": "#steel", "down": "#steel"},
                 faces=("north", "south", "east", "up", "down"), uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16],
                                                                     "east": [0, 0, 16, 16]}))
    e.append(box("end carriage", (3, 6.5, 0.5), (13, 11, 15.5), {"north": "#stripe", "south": "#stripe", "east": "#paint",
                                                                 "west": "#paint", "up": "#paint", "down": "#steel"},
                 uv={"north": [0, 3, 16, 12], "south": [0, 3, 16, 12], "east": [0, 2, 16, 11], "west": [0, 2, 16, 11]}))
    e.append(box("pedestal", (4, 11, 4), (12, 14, 12), "#steel", faces=("north", "south", "east", "west")))
    e.append(box("seat plate", (1, 14, 1), (15, 16, 15), {"up": "#plate", "down": "#steel", "north": "#paint",
                                                          "south": "#paint", "east": "#paint", "west": "#paint"},
                 uv={"up": FULL, "north": [1, 0, 15, 2], "south": [1, 0, 15, 2], "east": [1, 0, 15, 2],
                     "west": [1, 0, 15, 2]}))
    return model(t, e, "radaraddon GAN-A v3 gantry bogie (tools/ai/gen_gantry_art.py)", ao=False)


def gantry_base_model(lamp):
    """Front (north) carries the gantry: a warning-bordered flange plate. A hollow shell: back / left / right walls have
    see-through bearing holes, so Create's half shafts (drawn by CraneBaseRenderer) are seen turning in them, as on the
    turret drive. Bottom plate, a deck on top and the redstone lamp."""
    t = {"particle": "radaraddon:block/crane_gantry_shell", "shell": "radaraddon:block/crane_gantry_shell",
         "port": "radaraddon:block/crane_gantry_port", "flange": "radaraddon:block/crane_gantry_flange",
         "steel": "radaraddon:block/telescopic_boom_steel", "plate": "radaraddon:block/telescopic_boom_hinge_plate",
         "stripe": "radaraddon:block/crane_trolley_stripe", "lamp": lamp}
    wall_uv = [0, 0, 16, 16]
    e = [
        box("bottom", (0, 0, 0), (16, 2, 16), {"down": "#plate", "north": "#stripe", "south": "#stripe",
                                               "east": "#stripe", "west": "#stripe", "up": "#steel"},
            uv={"down": FULL, "north": [0, 0, 16, 2], "south": [0, 0, 16, 2], "east": [0, 0, 16, 2],
                "west": [0, 0, 16, 2]}, cull=("down",)),
        # walls y 2..12; the shaft centre (y 8) is the middle of the 10 px port face (uv rows 3..13)
        # the front / back walls run the full width, so their ends are the corners of the side faces
        box("front wall", (0, 2, 0), (16, 12, 2), {"north": "#flange", "south": "#shell", "east": "#shell", "west": "#shell"},
            faces=("north", "south", "east", "west"), uv={"north": [0, 3, 16, 13], "east": [14, 3, 16, 13],
                                                          "west": [0, 3, 2, 13]}, cull=("north",)),
        box("back wall", (0, 2, 14), (16, 12, 16), {"south": "#port", "north": "#shell", "east": "#shell", "west": "#shell"},
            faces=("north", "south", "east", "west"), uv={"south": [0, 3, 16, 13], "east": [0, 3, 2, 13],
                                                          "west": [14, 3, 16, 13]}),
        box("west wall", (0, 2, 2), (2, 12, 14), {"west": "#port", "east": "#shell"},
            faces=("west", "east"), uv={"west": [2, 3, 14, 13]}),
        box("east wall", (14, 2, 2), (16, 12, 14), {"east": "#port", "west": "#shell"},
            faces=("east", "west"), uv={"east": [2, 3, 14, 13]}),
        box("deck", (0, 12, 0), (16, 14, 16), {"up": "#plate", "down": "#steel", "north": "#steel", "south": "#steel",
                                               "east": "#steel", "west": "#steel"},
            uv={"up": FULL, "north": [0, 2, 16, 4], "south": [0, 2, 16, 4], "east": [0, 2, 16, 4],
                "west": [0, 2, 16, 4]}),
        box("lamp", (5, 14, 5), (11, 16, 11), "#lamp", faces=("north", "south", "east", "west", "up"),
            uv={"up": [5, 5, 11, 11]}),
    ]
    return model(t, e, "radaraddon GAN-A v2 gantry base (tools/ai/gen_gantry_art.py)", ao=False)


def rail_model():
    """Heavy rail along z: a 12 px concrete bed, two tie plates, rail foot / web / head; the head is flush with the block
    top (legs stand on the rail). CraneRailBlock's collision shape is the same bed + rail."""
    t = {"particle": "radaraddon:block/crane_rail_bed", "bed": "radaraddon:block/crane_rail_bed",
         "plate": "radaraddon:block/crane_rail_plate", "head": "radaraddon:block/crane_rail_head",
         "web": "radaraddon:block/crane_rail_web"}
    e = [
        box("bed", (0, 0, 0), (16, 12, 16), "#bed", uv={"up": FULL, "down": FULL},
            cull=("down", "north", "south", "east", "west")),
        box("tie plate", (3, 12, 2), (13, 13, 6), "#plate", faces=("north", "south", "east", "west", "up")),
        box("tie plate", (3, 12, 10), (13, 13, 14), "#plate", faces=("north", "south", "east", "west", "up")),
        box("rail foot", (5, 13, 0), (11, 14, 16), "#web", faces=("north", "south", "east", "west", "up", "down")),
        box("rail web", (7, 14, 0), (9, 15, 16), "#web", faces=("north", "south", "east", "west")),
        box("rail head", (6, 15, 0), (10, 16, 16), {"up": "#head", "north": "#web", "south": "#web", "east": "#web",
                                                    "west": "#web", "down": "#web"}),
    ]
    return model(t, e, "radaraddon GAN-A v2 heavy rail (tools/ai/gen_gantry_art.py)")


MODELS = {
    "crane_trolley": trolley_model,
    "crane_gantry_base": lambda: gantry_base_model("minecraft:block/redstone_lamp"),
    "crane_gantry_base_powered": lambda: gantry_base_model("minecraft:block/redstone_lamp_on"),
    "crane_rail": rail_model,
    "crane_gantry_bogie": bogie_model,
}


def main():
    TEX.mkdir(parents=True, exist_ok=True)
    for name, fn in TEXTURES.items():
        fn().save(TEX / f"{name}.png")
    for name in OLD:
        p = TEX / f"{name}.png"
        if p.exists():
            p.unlink()
    for name, fn in MODELS.items():
        (MOD / "block" / f"{name}.json").write_text(json.dumps(fn(), indent=2) + "\n", encoding="utf-8")
    print(f"{len(TEXTURES)} textures, {len(MODELS)} models")


if __name__ == "__main__":
    main()
