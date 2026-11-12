"""PC-5 fighter drag chute art (减速伞), after the fighter reference photos in the card (user 11-12 "主要是看战斗机的"):
  - textures/entity/drag_canopy.png: the round ribbon canopy (J-10: white, a dark crown band and a dark skirt band, the
    ribbon gaps clear - cutout, the sky through them), RoundCanopyDraw's layout (a gore tile u 0..0.5, the vent at the
    top row, the skirt at the bottom; the plain corner for lines and straps at the right);
  - textures/entity/drag_canopy_cross.png: the cruciform canopy (Su-27 / Su-30 / J-11: an orange crown, cream ribbon walls
    a clear row apart with the tapes across the gaps, an orange hem band), CrossCanopyDraw's layout: an arm tile u 0..0.5,
    v from the crown's middle (row 0) to the skirt (row 63), the crown the first CrossShape.CROWN_S of it; the plain corner;
  - the housings: drag_chute, a light-grey tail container, one round door aft (the model's south face) with a red and white
    ring and the riser shackle; twin_drag_chute, the Su-27's tail-cone container, wider and lower, two doors side by side.
    Spent, the doors swung open on dark, empty bays.
Textures (user 11-12 "贴图不要做的太脏": clean flat colours, only the structure drawn): new canopy, shell, door, rim
and bay sheets.
Every face's UV written out, hidden faces left out, zfight_lib.fix_data before writing.
Run: python tools/ai/gen_drag_chute_art.py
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
TEX = RES / "textures"
MOD = RES / "models"

CLEAR = (0, 0, 0, 0)
# user 11-12 "贴图不要做的太脏": clean flat colours - no speckle, no grime; only the structure (ribbon gaps, tapes, panel lines)
WHITE, TAPE_W = hx("#f4f3ef"), hx("#dedbd3")
DARK, DARK_HEM = hx("#2a2e2d"), hx("#202423")
CREAM, TAPE_C = hx("#ece2c6"), hx("#d9caa2")
ORANGE, ORANGE_HEM = hx("#ea6a22"), hx("#d45a19")
RED = hx("#c8372f")
# CrossShape.CROWN_S = HALF / (HALF + ARM) = 1.05 / 3.35: the crown's rows of 64
CROWN_ROWS = round(64 * 1.05 / 3.35)


def canopy_tex():
    """The J-10's ribbon canopy. Rows: 0-9 the dark crown band (ribbon gaps every 3rd row), 10-52 white (a gap every 5th
    row), 53-63 the dark skirt band (solid, 63 the hem). The radial tapes (columns 0, 8, 16, 24) cross the gaps.
    Columns 32-63 plain. Flat colours."""
    im = Image.new("RGBA", (64, 64), WHITE)
    px = im.load()
    for y in range(64):
        dark = y < 10 or y >= 53
        for x in range(32):
            tape = x % 8 == 0
            c = (DARK if dark else TAPE_W) if tape else (DARK if dark else WHITE)
            gap = y % 3 == 2 if y < 10 else 10 <= y < 53 and (y - 10) % 5 == 4
            if gap and not tape:
                c = CLEAR
            if y == 63:
                c = DARK_HEM
            px[x, y] = c
    return im


def cross_tex():
    """The Su-27's cruciform canopy, down an arm. Rows 0..CROWN_ROWS-1 the crown (orange), then the wall: cream ribbons
    four rows wide a clear row apart, the tapes (every 8th column, and the free edges 0 / 31) across the gaps; the orange
    hem band from row 55, 63 its edge. Columns 32-63 plain. Flat colours."""
    im = Image.new("RGBA", (64, 64), WHITE)
    px = im.load()
    for y in range(64):
        for x in range(32):
            tape = x % 8 == 0 or x == 31
            if y < CROWN_ROWS:
                c = ORANGE
            elif y >= 55:
                c = ORANGE_HEM if y == 63 else ORANGE
            elif (y - CROWN_ROWS) % 5 == 4:
                c = TAPE_C if tape else CLEAR
            else:
                c = TAPE_C if tape else CREAM
            px[x, y] = c
    return im


def shell_tex():
    """The housing's panels: clean light aircraft grey, a one-pixel panel line round the edge."""
    edge, fill = hx("#8f949a"), hx("#b9bdc2")
    im = Image.new("RGBA", (16, 16), fill)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[0, i] = px[i, 15] = px[15, i] = edge
    return im


def door_tex():
    """The aft door: flat dark grey, a red ring with a white line inside it (the warning paint), a plain centre plate."""
    d0, d1, plate = hx("#2f3337"), hx("#3d4248"), hx("#7d838a")
    im = Image.new("RGBA", (16, 16), d1)
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = max(abs(x - 7.5), abs(y - 7.5))
            px[x, y] = d0 if r > 6.5 else RED if r > 4.5 else WHITE if r > 3.5 else d1 if r > 1.5 else plate
    return im


def rim_tex():
    """The aft rim: clean mid grey steel, a darker edge."""
    edge, fill = hx("#5d6268"), hx("#7b8086")
    im = Image.new("RGBA", (16, 16), fill)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[0, i] = px[i, 15] = px[15, i] = edge
    return im


def bay_tex():
    """The empty bay, spent: flat dark grey, a lighter lip."""
    lip, fill = hx("#4a4f55"), hx("#2c3034")
    im = Image.new("RGBA", (16, 16), fill)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[0, i] = px[i, 15] = px[15, i] = lip
    return im


R = "radaraddon:block/"
TEXTURES = {"particle": R + "drag_chute_shell", "shell": R + "drag_chute_shell", "door": R + "drag_chute_door",
            "steel": R + "drag_chute_rim", "soot": R + "drag_chute_bay"}


def rim(e, x0, y0, x1, y1, z0=14.5, z1=15.5):
    """The aft rim round a door opening, steel."""
    e.append(box("aft rim", (x0, y0, z0), (x1, y1, z1), "#steel", faces=("south", "east", "west", "up", "down")))


def housing(spent, twin=False):
    """One door (12 x 12 body), or the twin (14 x 10 body, two doors side by side, a divider between)."""
    e = []
    x0, y0, x1, y1 = (1, 3, 15, 13) if twin else (2, 2, 14, 14)
    e.append(box("body", (x0, y0, 3), (x1, y1, 14.5), "#shell", faces=("east", "west", "up", "down"),
                 uv={d: [x0, y0, x1, 13.5] if d in ("east", "west") else [x0, 2, x1, 13.5] for d in ("east", "west", "up", "down")}))
    e.append(box("fore cap", (x0 + 1, y0 + 1, 1), (x1 - 1, y1 - 1, 3), "#shell", faces=("north", "east", "west", "up", "down"),
                 uv={"north": [x0 + 1, y0 + 1, x1 - 1, y1 - 1], **{d: [3, 1, 13, 3] for d in ("east", "west", "up", "down")}}))
    w = 1.2
    rim(e, x0, y0, x1, y0 + w)
    rim(e, x0, y1 - w, x1, y1)
    rim(e, x0, y0 + w, x0 + w, y1 - w)
    rim(e, x1 - w, y0 + w, x1, y1 - w)
    mid = (x0 + x1) / 2
    doors = [(x0 + w, mid - 0.6), (mid + 0.6, x1 - w)] if twin else [(x0 + w, x1 - w)]
    if twin:
        rim(e, mid - 0.6, y0 + w, mid + 0.6, y1 - w)
    for i, (a, b) in enumerate(doors):
        c = (a + b) / 2
        if not spent:
            e.append(box("door", (a, y0 + w, 14.5), (b, y1 - w, 15.2), "#door", faces=("south",), uv={"south": [0.8, 0.8, 15.2, 15.2]}))
            e.append(box("shackle", (c - 0.8, 7.2, 15.2), (c + 0.8, 8.8, 16), "#steel", faces=("south", "east", "west", "up", "down")))
        else:
            e.append(box("empty bay", (a, y0 + w, 13.6), (b, y1 - w, 14.5), "#soot", faces=("south",), uv={"south": [3, 3, 13, 13]}))
            # the door leaf swung out aft on its outer hinge
            outer = i == 0
            lx = (x0 - 1.0, x0 - 0.2) if outer else (x1 + 0.2, x1 + 1.0)
            span = b - a
            e.append(box("door leaf", (lx[0], y0 + w, 14.6), (lx[1], y1 - w, 14.6 + span), "#door", faces=("east", "west", "south", "up", "down"),
                         uv={"east": [0, 0.8, min(16, span), 15.2], "west": [16 - min(16, span), 0.8, 16, 15.2]}))
    name = ("twin " if twin else "") + ("spent" if spent else "packed")
    m = model(dict(TEXTURES), e, "radaraddon PC-5 drag chute housing (tools/ai/gen_drag_chute_art.py)", ao=False)
    moves, left = Z.fix_data(m)
    if left:
        raise SystemExit(f"z-fighting left in the {name} model: {left}")
    return m


ROT = {"south": 0, "west": 90, "north": 180, "east": 270}


def blockstate(name):
    v = {}
    for f, y in ROT.items():
        for packed, model_name in (("true", name), ("false", name + "_spent")):
            entry = {"model": "radaraddon:block/" + model_name}
            if y:
                entry["y"] = y
            v[f"facing={f},packed={packed}"] = entry
    return {"variants": v}


def main():
    canopy_tex().save(TEX / "entity/drag_canopy.png")
    cross_tex().save(TEX / "entity/drag_canopy_cross.png")
    shell_tex().save(TEX / "block/drag_chute_shell.png")
    door_tex().save(TEX / "block/drag_chute_door.png")
    rim_tex().save(TEX / "block/drag_chute_rim.png")
    bay_tex().save(TEX / "block/drag_chute_bay.png")
    for name, twin in (("drag_chute", False), ("twin_drag_chute", True)):
        for suffix, spent in (("", False), ("_spent", True)):
            (MOD / "block" / f"{name}{suffix}.json").write_text(json.dumps(housing(spent, twin), indent=2) + "\n", encoding="utf-8")
        (MOD / "item" / f"{name}.json").write_text(json.dumps({"parent": "radaraddon:block/" + name}, indent=2) + "\n", encoding="utf-8")
        (RES / "blockstates" / f"{name}.json").write_text(json.dumps(blockstate(name), indent=2) + "\n", encoding="utf-8")
    print("drag chute art written")


if __name__ == "__main__":
    main()
