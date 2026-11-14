"""RP-1 rappel anchor art, v2 (user 11-10 "建模有点粗糙"; v1 was a plate, a box and a stub). Modelled on a helicopter
rescue / fast-rope hoist hung under a door beam:
  - a bolted mount plate with a yellow-black warning edge;
  - two olive cheek plates holding a round drum (a pixel circle of nested boxes, as the gantry wheels) with the rope
    coiled on it - a fat coil stowed, a few turns left deployed;
  - the hoist motor (a round can with a finned body) outside one cheek, an axle cap outside the other;
  - under the drum a fairlead: a cross bar, two rollers either side of the rope and an exit eye at the bottom face,
    where the rope leaves (RappelAnchorRenderer draws it on from the centre of the bottom face). v3 (user 11-14 "下半截零件像
    飘着"): the fairlead one closed piece - every part flush against the next.
Textures: a new olive paint sheet and a wound-rope sheet; the crane's steel / plate / drum / motor / stripe / wheel sheets and the black-grey
crane_cable reused. Every face's UV written out, hidden faces left out, zfight_lib.fix_data before writing.
Run: python tools/ai/gen_rappel_art.py
"""
from pathlib import Path
import json
import sys

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib as Z  # noqa: E402
from gen_gantry_art import (DISC6, DISC7, FULL, SHEET_DISC6, SHEET_DISC7, box, disc, hx, model)  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
TEX = RES / "textures/block"
MOD = RES / "models"

OUT, O0, O1, O2, O3, O4 = map(hx, ("#1f2318", "#2f3424", "#3f4530", "#4e5539", "#606846", "#747d57"))


def paint_tex():
    """Olive-drab painted steel: flat paint, a light top / left lip, a shadowed bottom / right, rivets inset from the
    corners and a faint stencil dash (no noise: these faces are small)."""
    im = Image.new("RGBA", (16, 16), O2)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = OUT
    for i in range(1, 15):
        px[i, 1] = px[1, i] = O4
        px[i, 14] = px[14, i] = O1
    for i in range(2, 14):
        px[i, 2] = px[2, i] = O3
        px[i, 13] = px[13, i] = O1
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = O0
        px[x + 1, y + 1 if y < 8 else y - 1] = O3
    for x in range(6, 10):
        px[x, 8] = O3
    return im


def coil_tex():
    """Rope wound on the drum: turns across the sheet's u (the face's rotation puts them across the drum's axis), each
    turn a lit crown and a groove, the turns stepping one texel every 4 rows (the helix); the rope's black-grey."""
    crown, body, groove = hx("#5a5e63"), hx("#46494c"), hx("#2c2f32")
    im = Image.new("RGBA", (16, 16), body)
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = (x + y // 4) % 3
            px[x, y] = crown if k == 0 else body if k == 1 else groove
    return im


R = "radaraddon:block/"
TEXTURES = {"particle": R + "rappel_anchor", "paint": R + "rappel_anchor", "steel": R + "telescopic_boom_steel",
            "plate": R + "telescopic_boom_hinge_plate", "drum": R + "telescopic_boom_drum", "motor": R + "crane_trolley_motor",
            "stripe": R + "crane_trolley_stripe", "wheel": R + "crane_trolley_wheel", "tread": R + "crane_trolley_tread",
            "rope": R + "crane_cable", "coil": R + "rappel_anchor_coil"}

# the drum's axle: along x at y 10, z 8 (block pixels)
AY, AZ = 10, 8
COIL_STOWED = ((2.5, 4.5), (3.5, 3.5), (4.5, 2.5))     # a fat coil: 9 px across
COIL_DEPLOYED = ((1.9, 3.9), (2.9, 2.9), (3.9, 1.9))   # a few turns left on the 7 px drum
ROPE_HALF = 0.72                                        # the rope is 0.09 block = 1.44 px wide (CraneCableMath.HALF_WIDTH)


def anchor_model(stowed):
    e = []
    # mount plate: bolted under the beam, warning-striped edge
    e.append(box("mount plate", (1, 14.5, 1), (15, 16, 15), {"up": "#plate", "down": "#plate", "north": "#stripe",
                                                            "south": "#stripe", "east": "#stripe", "west": "#stripe"},
                 uv={"up": FULL, "down": FULL, "north": [1, 4, 15, 5.5], "south": [1, 4, 15, 5.5],
                     "east": [1, 4, 15, 5.5], "west": [1, 4, 15, 5.5]}))
    for x in (2, 13):
        for z in (2, 13):
            e.append(box("bolt", (x, 14, z), (x + 1, 14.5, z + 1), "#steel", faces=("north", "south", "east", "west", "down")))
    # cheek plates (their tops against the plate), a narrower foot under each
    for x0, x1 in ((2, 3.5), (12.5, 14)):
        e.append(box("cheek", (x0, 6, 4), (x1, 14.5, 12), "#paint", faces=("north", "south", "east", "west", "down"),
                     uv={"east": [4, 1.5, 12, 10], "west": [4, 1.5, 12, 10]}))
        e.append(box("cheek foot", (x0 + 0.1, 4.5, 5.5), (x1 - 0.1, 6, 10.5), "#paint",
                     faces=("north", "south", "east", "west", "down"), uv={"east": [5.5, 10, 10.5, 11.5], "west": [5.5, 10, 10.5, 11.5]}))
    # axle cap outside the west cheek; the hoist motor (a round can, finned body) outside the east cheek
    e += disc("axle cap", 1.4, 2, AY, AZ, DISC6, SHEET_DISC6, "#wheel", "#tread", sides=("west",), inset=0.05)
    e += disc("motor", 14, 15.6, AY, AZ, DISC7, SHEET_DISC7, "#wheel", "#motor", sides=("east",), inset=0.05)
    # the drum between the cheeks (no end faces: inside the cheeks), the rope coiled on it
    e += disc("drum", 3.5, 12.5, AY, AZ, DISC7, SHEET_DISC7, "#drum", "#drum", sides=(), inset=0)
    coil = COIL_STOWED if stowed else COIL_DEPLOYED
    x0, x1 = (4.2, 11.8) if stowed else (5.2, 10.8)
    for el in disc("rope coil", x0, x1, AY, AZ, coil, (3, 2), "#rope", "#coil", inset=0.05):
        for d in ("north", "south", "up", "down"):
            if d in el["faces"]:
                el["faces"][d]["rotation"] = 90  # turns across the drum's axis
        e.append(el)
    # fairlead under the drum, one closed piece (user 11-14: the old bars, rollers, straps and eye had gaps between them
    # and read as floating): a cross plate bridging the two cheek feet flush, two side plates from it down to the bottom,
    # the two rollers spanning between the side plates, and the exit eye a full ring closing the bottom - the rope
    # leaves through its hole at the bottom face's centre
    e.append(box("fairlead bar", (3.4, 4.4, 5.5), (12.6, 5.6, 10.5), "#steel", faces=("north", "south", "up", "down")))
    for xa, xb in ((5.3, 6.3), (9.7, 10.7)):
        e.append(box("fairlead strap", (xa, 1.4, 5.6), (xb, 4.4, 10.4), "#paint", faces=("north", "south", "east", "west")))
    for z0, z1 in ((6.0, 7.1), (8.9, 10.0)):
        e.append(box("roller", (6.3, 2.4, z0), (9.7, 3.6, z1), "#steel", faces=("north", "south", "up", "down")))
    eye = [((5.3, 0, 5.6), (10.7, 1.4, 7.25)), ((5.3, 0, 8.75), (10.7, 1.4, 10.4)),
           ((5.3, 0, 7.25), (7.25, 1.4, 8.75)), ((8.75, 0, 7.25), (10.7, 1.4, 8.75))]
    for a, b in eye:
        e.append(box("exit eye", a, b, "#steel", faces=("north", "south", "east", "west", "up", "down")))
    # the rope from under the coil down through the fairlead to the eye (the block entity draws it on below)
    lo = 0.6 if stowed else 0.0
    rope_top = AY - coil[1][1] + 0.2
    e.append(box("rope", (8 - ROPE_HALF, lo, 8 - ROPE_HALF), (8 + ROPE_HALF, rope_top, 8 + ROPE_HALF), "#rope",
                 faces=("north", "south", "east", "west") + (("down",) if stowed else ()),
                 uv={d: [7, 0, 8.5, rope_top - lo] for d in ("north", "south", "east", "west")}))
    if stowed:
        # the rope's end stopped at the eye: a ferrule
        e.append(box("rope end", (7.0, 0.1, 7.0), (9.0, 0.9, 9.0), "#steel", faces=("north", "south", "east", "west", "down")))
    m = model(dict(TEXTURES), e, "radaraddon RP-1 rappel anchor v3 (tools/ai/gen_rappel_art.py)", ao=False)
    moves, left = Z.fix_data(m)
    if left:
        raise SystemExit(f"z-fighting left in the {'stowed' if stowed else 'deployed'} model: {left}")
    return m


def blockstate():
    return {"variants": {"deployed=false": {"model": "radaraddon:block/rappel_anchor_stowed"},
                         "deployed=true": {"model": "radaraddon:block/rappel_anchor"}}}


def main():
    paint_tex().save(TEX / "rappel_anchor.png")
    coil_tex().save(TEX / "rappel_anchor_coil.png")
    for name, stowed in (("rappel_anchor", False), ("rappel_anchor_stowed", True)):
        (MOD / "block" / f"{name}.json").write_text(json.dumps(anchor_model(stowed), indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "rappel_anchor.json").write_text(
        json.dumps({"parent": "radaraddon:block/rappel_anchor_stowed"}, indent=2) + "\n", encoding="utf-8")
    (RES / "blockstates" / "rappel_anchor.json").write_text(json.dumps(blockstate(), indent=2) + "\n", encoding="utf-8")
    print("rappel art v3 written")


if __name__ == "__main__":
    main()
