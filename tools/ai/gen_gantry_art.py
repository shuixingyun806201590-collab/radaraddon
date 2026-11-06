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


def wheel():
    """Wheel side, full 16 px (mapped onto a 4 px wheel): dark tyre ring, steel web, brass hub. Opaque - the model's cross
    of two boxes makes the round outline, so no cut-out corners."""
    im = img(D1)
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            px[x, y] = OUT if d > 6.6 else D1 if d > 5.4 else M3 if d > 2.8 else B2 if d > 1.4 else B4
    for (x, y) in ((5, 3), (4, 4), (3, 5)):
        px[x, y] = L1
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
    # wheels: 4 px round, a cross of a tall and a wide box (x 1.5..3.5 / 12.5..14.5), on the girder (y 0)
    for x0 in (1.5, 12.5):
        for zc in (4, 12):
            e.append(box("wheel tall", (x0, 0, zc - 1), (x0 + 2, 4, zc + 1),
                         {"east": "#wheel", "west": "#wheel", "north": "#tread", "south": "#tread", "down": "#tread"},
                         faces=("east", "west", "north", "south", "down"),
                         uv={"east": [4, 0, 12, 16], "west": [4, 0, 12, 16]}))
            # the wide box 0.05 px narrower: its sides sit just inside the tall box's, not on them (zfight lesson: the
            # same pixels on one plane still fight in test_model_zfight); its top / bottom closed (hung under a girder)
            e.append(box("wheel wide", (x0 + 0.05, 1, zc - 2), (x0 + 1.95, 3, zc + 2),
                         {"east": "#wheel", "west": "#wheel", "north": "#tread", "south": "#tread", "up": "#tread",
                          "down": "#tread"},
                         faces=("east", "west", "north", "south", "up", "down"),
                         uv={"east": [0, 4, 16, 12], "west": [0, 4, 16, 12]}))
    # side frames (outside the wheels' planes: x 0..1.5 / 14.5..16 skirts would z-fight, so the frames sit above them)
    for x0, x1 in ((1, 4), (12, 15)):
        e.append(box("side frame", (x0, 4, 1), (x1, 8, 15), "#paint",
                     uv={"east": [1, 0, 15, 16], "west": [1, 0, 15, 16]}))
    for z0, z1, out in ((1, 3, "north"), (13, 15, "south")):
        e.append(box("end beam", (4, 5, z0), (12, 8, z1), {out: "#stripe", "up": "#paint", "down": "#paint"},
                     faces=(out, "up", "down"), uv={out: [0, 4, 16, 10]}))
    e.append(box("deck", (2, 8, 2), (14, 9, 14), {"up": "#plate", "down": "#steel", "north": "#paint", "south": "#paint",
                                                  "east": "#paint", "west": "#paint"}, uv={"up": FULL}))
    # hoist on the deck: drum (along x) between cheeks, motor beside it
    e.append(box("drum", (4, 9, 3.5), (11, 13, 7.5), {"north": "#drum", "south": "#drum", "up": "#drum"},
                 faces=("north", "south", "up"), uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16], "up": [0, 0, 16, 16]}))
    for xa, xb in ((3, 4), (11, 12)):
        e.append(box("drum cheek", (xa, 9, 3), (xb, 14, 8), "#paint", faces=("north", "south", "east", "west", "up")))
    e.append(box("motor", (5, 9, 9), (11, 13, 13), {"north": "#motor", "south": "#motor", "east": "#motor",
                                                     "west": "#motor", "up": "#steel"},
                 faces=("north", "south", "east", "west", "up"),
                 uv={"north": FULL, "south": FULL, "east": FULL, "west": FULL}))
    e.append(box("coupling", (7, 10, 7.5), (9, 12, 9), "#steel", faces=("east", "west", "up")))
    return model(t, e, "radaraddon GAN-A v2 gantry trolley (tools/ai/gen_gantry_art.py)", ao=False)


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
