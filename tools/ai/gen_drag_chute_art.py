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
and bay sheets; r6 (user 11-16 "模型贴图有问题") the twin's own narrow door sheet, fasteners on the shell, a closed
housing (tools/ai/test_drag_chute_model.py).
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
    """The housing's panels: clean light aircraft grey, a one-pixel panel line round the edge and a row of flush fasteners
    two pixels in (r2, user 11-16 "模型贴图有问题": every big face maps the whole sheet, so each panel shows its frame)."""
    edge, fill, rivet = hx("#8f949a"), hx("#b9bdc2"), hx("#aeb2b7")
    im = Image.new("RGBA", (16, 16), fill)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[0, i] = px[i, 15] = px[15, i] = edge
    for k in RIVETS:
        px[k, 2] = px[k, 13] = px[2, k] = px[13, k] = rivet
    return im


# where the shell's fasteners sit along its edges (2 px in); SHELL_PLAIN, a patch of the sheet with none of them, for thin faces
RIVETS = (2, 6, 9, 13)
SHELL_PLAIN = [4, 4, 12, 12]
FULL = [0, 0, 16, 16]


# r7 (user 11-17 "这个尾门有点丑我说实话"): the r1 door - a red and white square target on dark grey in a dark steel picture
# frame, the riser shackle a block stuck on it - is gone. As on the fighters' tail fairings (J-10, F-16, Su-27 stinger) the
# door is a flush access panel a shade darker than the skin: a piano hinge along its hinge edge, a small red release
# latch at the other, a stencil line. Drawn at 1:1 where the model shows it (DOOR / TWIN_DOOR); round it on the sheet the
# skin and the panel gap, so the whole sheet on a box face (the demo page) reads as the housing's aft end.
DOOR = [4, 4, 12, 12]          # the single door, 8 x 8
TWIN_DOOR = [5, 5, 10, 11]     # each twin door, 4.5 x 6 in the model, 5 x 6 here


def panel_door(rect, label):
    skin, gap, door, hinge, latch = hx("#b9bdc2"), hx("#6b7077"), hx("#a7acb2"), hx("#8f949a"), RED
    im = Image.new("RGBA", (16, 16), skin)
    px = im.load()
    u0, v0, u1, v1 = rect
    w, h = u1 - u0, v1 - v0
    for y in range(v0 - 1, v1 + 1):
        for x in range(u0 - 1, u1 + 1):
            px[x, y] = gap
    for y in range(h):
        for x in range(w):
            c = door
            if x == 0:
                c = hinge                      # the piano hinge along the hinge edge
            elif x == w - 2 and y in (h // 2 - 1, h // 2):
                c = latch                      # the release latch
            elif label and y == h - 2 and 2 <= x <= w - 4:
                c = hinge                      # a stencil line
            px[u0 + x, v0 + y] = c
    return im


def door_tex():
    """The single housing's aft door, 8 x 8 at DOOR."""
    return panel_door(DOOR, True)


def twin_door_tex():
    """Each of the twin's narrow aft doors, 5 x 6 at TWIN_DOOR."""
    return panel_door(TWIN_DOOR, False)


def rim_tex():
    """Bare metal: the inside and edges of an open door leaf (r7: lighter - the dark steel read as a hole). A darker edge."""
    edge, fill = hx("#7e838a"), hx("#989da3")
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


def ring(e, name, x0, y0, x1, y1, z1, inner):
    """A one-pixel ring of skin round x0..x1 x y0..y1, aft from the body (z 14.5) to z1: its aft face, its outer sides;
    `inner`: the sides into the ring too (the frame round the door opening). Plain skin (thin faces)."""
    bars = (((x0, y0), (x1, y0 + 1), "down", "up"), ((x0, y1 - 1), (x1, y1), "up", "down"),
            ((x0, y0 + 1), (x0 + 1, y1 - 1), "west", "east"), ((x1 - 1, y0 + 1), (x1, y1 - 1), "east", "west"))
    for k, (a, b, out, into) in enumerate(bars):
        faces = ["south", out] + ([into] if inner else []) + (["east", "west"] if k < 2 else [])
        e.append(box(name, (a[0], a[1], 14.5), (b[0], b[1], z1), "#shell", faces=tuple(faces), uv={d: SHELL_PLAIN for d in faces}))


def housing(spent, twin=False):
    """One door (12 x 12 body), or the twin (14 x 10 body, two doors side by side, a divider between).
    r2 (user 11-16 "模型贴图有问题", screenshot: a lone grey slab, the world seen through the housing): the body had no fore
    face - the fore cap, a pixel smaller all round, left a one-pixel slot into the hollow body; now the body's fore face
    rings the cap. Every big shell face maps the whole panel sheet (its frame and fasteners show; the old UVs cut the panel
    line off, flat grey), thin ones a plain patch. Every UV inside 0..16 (a door leaf's top and bottom ran past the sheet
    into its neighbours on the atlas)."""
    e = []
    x0, y0, x1, y1 = (1, 3, 15, 13) if twin else (2, 2, 14, 14)
    e.append(box("body", (x0, y0, 3), (x1, y1, 14.5), "#shell", faces=("north", "east", "west", "up", "down"),
                 uv={d: FULL for d in ("north", "east", "west", "up", "down")}))
    e.append(box("fore cap", (x0 + 1, y0 + 1, 1), (x1 - 1, y1 - 1, 3), "#shell", faces=("north", "east", "west", "up", "down"),
                 uv={"north": FULL, **{d: SHELL_PLAIN for d in ("east", "west", "up", "down")}}))
    # r7 (user 11-17 "这个尾门有点丑"): the aft end tapers in two one-pixel steps, skin all through, to the door(s) set
    # 0.3 in the frame - no dark steel picture frame, no shackle block
    ring(e, "aft bevel", x0, y0, x1, y1, 15.0, False)
    ring(e, "aft frame", x0 + 1, y0 + 1, x1 - 1, y1 - 1, 15.5, True)
    mid = (x0 + x1) / 2
    dy0, dy1 = y0 + 2, y1 - 2
    doors = [(x0 + 2, mid - 0.5), (mid + 0.5, x1 - 2)] if twin else [(x0 + 2, x1 - 2)]
    if twin:
        e.append(box("divider", (mid - 0.5, dy0, 14.5), (mid + 0.5, dy1, 15.5), "#shell", faces=("south", "east", "west"),
                     uv={d: SHELL_PLAIN for d in ("south", "east", "west")}))
    for i, (a, b) in enumerate(doors):
        outer = i == 0
        u0, v0, u1, v1 = TWIN_DOOR if twin else DOOR
        # the hinge on the outer edge: the right-hand door's sheet mirrored
        paint = [u0, v0, u1, v1] if outer else [u1, v0, u0, v1]
        if not spent:
            e.append(box("door", (a, dy0, 14.5), (b, dy1, 15.2), "#door", faces=("south",), uv={"south": paint}))
        else:
            e.append(box("empty bay", (a, dy0, 13.6), (b, dy1, 14.5), "#soot", faces=("south",), uv={"south": [3, 3, 13, 13]}))
            # the door leaf swung out aft on its outer hinge: its painted face outward, the bare steel of its inside to the
            # housing, steel edges all round (the fore edge too - open, it showed the leaf hollow)
            lx = (x0 - 1.0, x0 - 0.2) if outer else (x1 + 0.2, x1 + 1.0)
            span, h = b - a, dy1 - dy0
            out, inside = ("west", "east") if outer else ("east", "west")
            # the hinge edge now fore, at the housing: west faces run u with z, east faces against it - the same sheets
            edge = {"up": [0, 0, 0.8, span], "down": [0, 0, 0.8, span], "north": [0, 0, 0.8, h], "south": [0, 0, 0.8, h]}
            e.append(box("door leaf", (lx[0], dy0, 15.0), (lx[1], dy1, 15.0 + span),
                         {out: "#door", inside: "#steel", **{d: "#steel" for d in edge}},
                         faces=("north", "south", "east", "west", "up", "down"), uv={out: paint, inside: FULL, **edge}))
    name = ("twin " if twin else "") + ("spent" if spent else "packed")
    textures = dict(TEXTURES, door=R + "drag_chute_door_twin") if twin else dict(TEXTURES)
    m = model(textures, e, "radaraddon PC-5 drag chute housing (tools/ai/gen_drag_chute_art.py)", ao=False)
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
    twin_door_tex().save(TEX / "block/drag_chute_door_twin.png")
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
