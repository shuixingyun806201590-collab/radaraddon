"""Gantry crane art (PL-015 GAN-A; user 11-05: "关于美术 你先基于目前的吊机的经验来先自己搞"): the trolley, the gantry
base and the heavy rail in the flat crane's look - the telescopic boom's palette (dark industrial steel, brass trim,
yellow / black warning plates; flat colours plus shadow tones, no noise: user 11-03), 16x16 textures with original
pixels, multi-element cutout block models, the boom's steel / drum / warning textures reused so the pieces match.
Model names and block states stay as GAN-1 / GAN-2 registered them; only models and textures are written here.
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


# the telescopic boom's palette (tools/ai/gen_telescopic_boom_art.py)
OUT, D1, D2, M1, M2, M3, L1, L2, RIV = map(hx, ("#252428", "#2f2e33", "#3a393d", "#454446", "#4f4e4f", "#5a5857",
                                                 "#6b6664", "#7d7877", "#a39d99"))
B0, B1, B2, B3, B4 = map(hx, ("#5c4526", "#7c5f35", "#a07a42", "#c09a5a", "#ddbf82"))
Y1, Y2 = hx("#d8a72a"), hx("#b78518")
HOLE = hx("#18171b")
# concrete for the rail bed: cool grey, three tones
C0, C1, C2, C3 = map(hx, ("#6e6f72", "#808184", "#8f9093", "#a2a3a5"))
CLEAR = (0, 0, 0, 0)


def img(fill=CLEAR):
    return Image.new("RGBA", (16, 16), fill)


def rim(px, light, dark, out=OUT):
    """Dark outline, light top / left lip, shadowed bottom / right (the boom plates' framing)."""
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = out
    for i in range(1, 15):
        px[i, 1] = px[1, i] = light
        px[i, 14] = px[14, i] = dark


def trolley_frame():
    """Trolley side / end frame: flat steel, framed, a row of rivets along the middle."""
    im = img(M3)
    px = im.load()
    rim(px, L1, D2)
    for x in (3, 6, 9, 12):
        px[x, 7] = RIV
        px[x, 8] = D2
    return im


def trolley_wheel():
    """Wheel seen from the side (cutout disc): dark rim, steel web with four lightening holes, brass hub."""
    im = img()
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if d > 7.6:
                continue
            if d > 6.4:
                px[x, y] = OUT if d > 7.1 else D1
            elif d > 5.2:
                px[x, y] = M2
            elif d > 2.6:
                px[x, y] = M3
            elif d > 1.6:
                px[x, y] = B1
            else:
                px[x, y] = B3
    for (x, y) in ((7, 4), (8, 4), (11, 7), (11, 8), (7, 11), (8, 11), (4, 7), (4, 8)):
        px[x, y] = D2
    # light catch on the upper left of the rim
    for (x, y) in ((4, 2), (3, 3), (2, 4), (5, 2), (2, 5)):
        px[x, y] = L1
    return im


def trolley_tread():
    """Wheel tread / flange faces: dark steel with a light running band across the middle."""
    im = img(D2)
    px = im.load()
    for x in range(16):
        px[x, 0] = px[x, 15] = OUT
        px[x, 7] = px[x, 8] = M3
        px[x, 6] = M2
        px[x, 9] = D1
    return im


def gantry_port():
    """Gantry base shaft faces (back / left / right): framed steel, bolts in the corners, a brass collar round a dark
    port in the middle where Create's half shaft comes out."""
    im = img(M3)
    px = im.load()
    rim(px, L1, D2)
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = RIV
    for y in range(4, 12):
        for x in range(4, 12):
            px[x, y] = B2
    for i in range(4, 12):
        px[i, 4] = px[4, i] = B3
        px[i, 11] = px[11, i] = B1
    for y in range(6, 10):
        for x in range(6, 10):
            px[x, y] = HOLE
    return im


def gantry_flange():
    """Gantry base front (the gantry's foot meets it): yellow / black warning border round a steel plate carrying a
    brass mounting flange - a ring with eight bolts, "the crane is fixed on here"."""
    im = img(M3)
    px = im.load()
    for y in range(16):
        for x in range(16):
            if x < 2 or x > 13 or y < 2 or y > 13:
                k = (x + y) % 6
                px[x, y] = Y1 if k < 2 else Y2 if k == 2 else OUT if k < 5 else D1
    for i in range(2, 14):
        px[i, 2] = px[2, i] = L1
        px[i, 13] = px[13, i] = D2
    for y in range(3, 13):
        for x in range(3, 13):
            d = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if 2.6 < d <= 4.9:
                # light upper left, shadowed lower right: one light direction, as the boom plates
                px[x, y] = B3 if (x + y) < 13 else B1 if (x + y) > 17 else B2
            elif d <= 2.6:
                px[x, y] = D2
    for (x, y) in ((7, 3), (8, 12), (3, 8), (12, 7), (4, 4), (11, 11), (4, 11), (11, 4)):
        px[x, y] = RIV
    return im


def rail_bed():
    """Concrete rail bed: flat grey, a light top / left lip and a shadowed seam at the block edges (laid end to end the
    seams read as separate slabs). Four tones."""
    im = img(C1)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[0, i] = C3
        px[i, 15] = px[15, i] = C0
        px[i, 1] = C2 if i not in (0, 15) else px[i, 1]
    for (x, y) in ((4, 5), (11, 9), (7, 12)):
        px[x, y] = C2
        px[x + 1, y] = C0
    return im


def rail_plate():
    """Steel tie plate under the rail foot: framed steel, two bolts."""
    im = img(M2)
    px = im.load()
    rim(px, M3, D1)
    for (x, y) in ((3, 7), (12, 7)):
        px[x, y] = RIV
        px[x, y + 1] = D1
    return im


def rail_head():
    """Running surface of the rail: polished steel, a bright worn band along the middle (rows run along the rail)."""
    im = img(L1)
    px = im.load()
    for y in range(16):
        px[0, y] = px[15, y] = M3
        for x in range(5, 11):
            px[x, y] = L2
        px[7, y] = px[8, y] = RIV
    return im


def rail_web():
    """Rail web and foot: dark steel, a lighter top edge."""
    im = img(D2)
    px = im.load()
    for x in range(16):
        px[x, 0] = M2
        px[x, 15] = D1
    return im


TEXTURES = {
    "crane_trolley_frame": trolley_frame, "crane_trolley_wheel": trolley_wheel, "crane_trolley_tread": trolley_tread,
    "crane_gantry_port": gantry_port, "crane_gantry_flange": gantry_flange,
    "crane_rail_bed": rail_bed, "crane_rail_plate": rail_plate, "crane_rail_head": rail_head, "crane_rail_web": rail_web,
}


# ---- models ------------------------------------------------------------------------------------------------------------

DIRS = ("north", "south", "east", "west", "up", "down")


def box(name, frm, to, tex, faces=DIRS, uv=None):
    """An element; {@code tex} one texture key for every face or a dict per face; {@code uv} explicit per face (else
    Minecraft's auto UV from the element's position)."""
    out = {"name": name, "from": list(frm), "to": list(to), "faces": {}}
    for d in faces:
        t = tex[d] if isinstance(tex, dict) else tex
        if t is None:
            continue
        f = {"texture": t}
        if uv and d in uv:
            f["uv"] = uv[d]
        out["faces"][d] = f
    return out


def model(textures, elements, credit):
    return {"credit": credit, "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": textures, "elements": elements}


def trolley_model():
    """Riding on a girder below, travelling north: four wheels on the girder, two side frames, warning-striped end
    beams, a deck, and a hoist drum on the deck on the far side (where the boom head goes). Hung under a girder the
    block state turns it over: wheels up against the girder, drum below."""
    t = {"particle": "radaraddon:block/crane_trolley_frame", "frame": "radaraddon:block/crane_trolley_frame",
         "wheel": "radaraddon:block/crane_trolley_wheel", "tread": "radaraddon:block/crane_trolley_tread",
         "stripe": "radaraddon:block/crane_hook_plate", "steel": "radaraddon:block/telescopic_boom_steel",
         "plate": "radaraddon:block/telescopic_boom_hinge_plate", "drum": "radaraddon:block/telescopic_boom_drum"}
    full = [0, 0, 16, 16]
    e = []
    for x0 in (1, 13):
        for z0 in (2, 10):
            e.append(box("wheel", (x0, 0, z0), (x0 + 2, 4, z0 + 4),
                         {"east": "#wheel", "west": "#wheel", "north": "#tread", "south": "#tread", "up": "#tread",
                          "down": "#tread"}, uv={"east": full, "west": full}))
    e.append(box("side frame west", (1, 4, 1), (3, 9, 15), "#frame"))
    e.append(box("side frame east", (13, 4, 1), (15, 9, 15), "#frame"))
    e.append(box("end beam north", (3, 5, 1), (13, 9, 3),
                 {"north": "#stripe", "south": "#steel", "up": "#steel", "down": "#steel"}, faces=("north", "south", "up", "down")))
    e.append(box("end beam south", (3, 5, 13), (13, 9, 15),
                 {"south": "#stripe", "north": "#steel", "up": "#steel", "down": "#steel"}, faces=("north", "south", "up", "down")))
    e.append(box("deck", (1, 9, 1), (15, 10, 15), {"up": "#plate", "down": "#steel", "north": "#steel", "south": "#steel",
                                                  "east": "#steel", "west": "#steel"}, uv={"up": full}))
    e.append(box("drum", (3, 10, 6), (13, 14, 10),
                 {"north": "#drum", "south": "#drum", "up": "#drum", "east": "#steel", "west": "#steel"},
                 faces=("north", "south", "up", "east", "west")))
    for x0 in (2, 13):
        e.append(box("drum cheek", (x0, 10, 5), (x0 + 1, 15, 11), "#plate", faces=("north", "south", "up", "east", "west")))
    return model(t, e, "radaraddon GAN-A gantry trolley (Opus, from the flat crane's art): wheels, frames, warning ends, deck, drum")


def gantry_base_model(lamp):
    """Front (north) carries the gantry: a warning-bordered flange plate; back / left / right are shaft faces (brass
    port in the middle - Create's half shaft is drawn there); a deck on top with the redstone lamp."""
    t = {"particle": "radaraddon:block/telescopic_boom_hinge_plate", "port": "radaraddon:block/crane_gantry_port",
         "flange": "radaraddon:block/crane_gantry_flange", "steel": "radaraddon:block/telescopic_boom_steel",
         "plate": "radaraddon:block/telescopic_boom_hinge_plate", "lamp": lamp}
    full = [0, 0, 16, 16]
    e = [
        box("body", (0, 0, 1), (16, 12, 16), {"south": "#port", "east": "#port", "west": "#port", "down": "#plate"},
            faces=("south", "east", "west", "down"), uv={"south": full, "east": full, "west": full, "down": full}),
        box("flange", (0, 0, 0), (16, 12, 1), {"north": "#flange", "east": "#steel", "west": "#steel", "down": "#steel"},
            faces=("north", "east", "west", "down"), uv={"north": full}),
        box("deck", (0, 12, 0), (16, 13, 16), {"up": "#plate", "north": "#steel", "south": "#steel", "east": "#steel",
                                               "west": "#steel", "down": "#steel"}, uv={"up": full}),
        box("lamp", (4, 13, 4), (12, 16, 12), "#lamp", faces=("north", "south", "east", "west", "up")),
    ]
    return model(t, e, "radaraddon GAN-A gantry base (Opus, from the flat crane's art): flange front, shaft ports, lamp on top")


def rail_model():
    """Heavy rail along z: concrete bed, two tie plates, rail foot / web / head on top (head flush with the block top,
    so legs stand on the rail)."""
    t = {"particle": "radaraddon:block/crane_rail_bed", "bed": "radaraddon:block/crane_rail_bed",
         "plate": "radaraddon:block/crane_rail_plate", "head": "radaraddon:block/crane_rail_head",
         "web": "radaraddon:block/crane_rail_web"}
    e = [
        box("bed", (0, 0, 0), (16, 12, 16), "#bed"),
        box("tie plate", (3, 12, 1), (13, 13, 5), "#plate", faces=("north", "south", "east", "west", "up")),
        box("tie plate", (3, 12, 11), (13, 13, 15), "#plate", faces=("north", "south", "east", "west", "up")),
        box("rail foot", (5, 13, 0), (11, 14, 16), "#web"),
        box("rail web", (7, 14, 0), (9, 15, 16), "#web", faces=("north", "south", "east", "west")),
        box("rail head", (6, 15, 0), (10, 16, 16), {"up": "#head", "north": "#web", "south": "#web", "east": "#web",
                                                    "west": "#web", "down": "#web"}),
    ]
    return model(t, e, "radaraddon GAN-A heavy rail (Opus, from the flat crane's art): concrete bed, tie plates, steel rail")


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
    for name, fn in MODELS.items():
        (MOD / "block" / f"{name}.json").write_text(json.dumps(fn(), indent=2) + "\n", encoding="utf-8")
    print(f"{len(TEXTURES)} textures, {len(MODELS)} models")


if __name__ == "__main__":
    main()
