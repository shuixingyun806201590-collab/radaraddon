"""PC-4 retro-rocket parachute pack art (火箭反推伞包): the block on a tank's deck, after the packed canopy systems lashed
on top of airborne vehicles -
  - an olive painted steel tray with a steel deck (bolted down on the tank);
  - packed: the canvas bundle of the canopies (folded, stitched), two webbing straps crossed over it, and on top the
    retro-rocket pack: a ribbed dark drum with a warning band and four nozzles;
  - spent: the empty tray, the straps lying loose, a scrap of canvas, the deck sooted.
Textures: new canvas, webbing and soot sheets; the rappel anchor's olive paint, the crane's steel / motor / stripe reused.
Every face's UV written out, hidden faces left out, zfight_lib.fix_data before writing.
Run: python tools/ai/gen_retro_chute_art.py
"""
from pathlib import Path
import json
import sys

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib as Z  # noqa: E402
from gen_gantry_art import FULL, box, hx, model  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
TEX = RES / "textures/block"
MOD = RES / "models"

CV0, CV1, CV2, CV3, CV4 = map(hx, ("#2a2f1d", "#3d4429", "#4d5535", "#5c6541", "#6d774f"))
WB0, WB1, WB2, WB3 = map(hx, ("#4a4532", "#6b6447", "#857c58", "#9c936b"))
SOOT = map(hx, ("#2b2a2a", "#363534", "#43413f"))


def canvas_tex():
    """The folded canopy bundle: olive canvas, a sparse weave (a texel a tone up every fifth along a diagonal), two folds across (a lit
    crown over a shadowed crease) and a stitched seam down the middle; a dark outline."""
    im = Image.new("RGBA", (16, 16), CV2)
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = CV3 if (x + 2 * y) % 5 == 0 else CV2
    for fy in (5, 10):
        for x in range(16):
            px[x, fy - 1] = CV4
            px[x, fy] = CV1
    for y in range(16):
        if y % 3 != 2:
            px[8, y] = CV1
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = CV0
    return im


def strap_tex():
    """Webbing: khaki, lengthwise ribs (columns a tone apart), a stitched bar tack every 8 rows, dark edges."""
    im = Image.new("RGBA", (16, 16), WB2)
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = WB3 if x % 3 == 1 else WB2 if x % 3 == 0 else WB1
        if y % 8 == 3:
            for x in range(2, 14):
                px[x, y] = WB0
    for y in range(16):
        px[0, y] = px[15, y] = WB0
    return im


def soot_tex():
    """The spent tray's deck: the steel deck sooted by the rockets (dark, blotched lighter where the canvas lay)."""
    s0, s1, s2 = SOOT
    im = Image.new("RGBA", (16, 16), s1)
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = (x * 7 + y * 13 + (x * y) % 5) % 9
            px[x, y] = s0 if k < 3 else s2 if k > 6 else s1
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = s0
    return im


R = "radaraddon:block/"
TEXTURES = {"particle": R + "retro_chute_canvas", "canvas": R + "retro_chute_canvas", "strap": R + "retro_chute_strap",
            "soot": R + "retro_chute_soot", "paint": R + "rappel_anchor", "steel": R + "telescopic_boom_steel",
            "motor": R + "crane_trolley_motor", "stripe": R + "crane_trolley_stripe"}
SIDES = ("north", "south", "east", "west")


def tray(e, spent):
    """The tray: olive sides, a steel (spent: sooted) deck, four corner bolts."""
    e.append(box("tray", (1, 0, 1), (15, 3, 15), {"up": "#soot" if spent else "#steel", "down": "#steel", "north": "#paint",
                                                 "south": "#paint", "east": "#paint", "west": "#paint"},
                 uv={"up": [1, 1, 15, 15], "down": [1, 1, 15, 15], "north": [1, 13, 15, 16], "south": [1, 13, 15, 16],
                     "east": [1, 13, 15, 16], "west": [1, 13, 15, 16]}, cull=("down",)))
    for x in (1.5, 13.5):
        for z in (1.5, 13.5):
            e.append(box("bolt", (x, 3, z), (x + 1, 3.6, z + 1), "#steel", faces=SIDES + ("up",)))


def packed_model():
    e = []
    tray(e, False)
    # the canopies' bundle: canvas, folded
    e.append(box("bundle", (2, 3, 2), (14, 11, 14), "#canvas", faces=SIDES + ("up",),
                 uv={"up": FULL, **{d: [2, 4, 14, 12] for d in SIDES}}))
    # two webbing straps crossed over it, down to the tray
    e.append(box("strap", (7, 3, 1.7), (9, 11.25, 14.3), "#strap", faces=SIDES + ("up",),
                 uv={"up": [5, 1.7, 7, 14.3], "north": [5, 0, 7, 8.25], "south": [5, 0, 7, 8.25],
                     "east": [1.7, 0, 14.3, 8.25], "west": [1.7, 0, 14.3, 8.25]}))
    e.append(box("strap", (1.7, 3, 7), (14.3, 11.35, 9), "#strap", faces=SIDES + ("up",),
                 uv={"up": [1.7, 9, 14.3, 11], "north": [1.7, 0, 14.3, 8.35], "south": [1.7, 0, 14.3, 8.35],
                     "east": [9, 0, 11, 8.35], "west": [9, 0, 11, 8.35]}))
    # the retro-rocket pack on top: a ribbed drum (two crossed boxes, an octagon), a warning band, four nozzles
    e.append(box("rocket drum", (5, 11.35, 6), (11, 14.5, 10), {"up": "#steel", "north": "#motor", "south": "#motor",
                                                              "east": "#motor", "west": "#motor"},
                 uv={"up": [5, 6, 11, 10], "north": [5, 1.5, 11, 4.65], "south": [5, 1.5, 11, 4.65],
                     "east": [6, 1.5, 10, 4.65], "west": [6, 1.5, 10, 4.65]}))
    e.append(box("rocket drum", (6, 11.35, 5), (10, 14.4, 11), {"up": "#steel", "north": "#motor", "south": "#motor",
                                                              "east": "#motor", "west": "#motor"},
                 uv={"up": [6, 5, 10, 11], "north": [6, 1.5, 10, 4.55], "south": [6, 1.5, 10, 4.55],
                     "east": [5, 1.5, 11, 4.55], "west": [5, 1.5, 11, 4.55]}))
    e.append(box("warning band", (4.9, 12.4, 5.9), (11.1, 13.2, 10.1), "#stripe", faces=SIDES,
                 uv={d: [0, 4, 16, 4.8] for d in SIDES}))
    e.append(box("warning band", (5.9, 12.4, 4.9), (10.1, 13.1, 11.1), "#stripe", faces=SIDES,
                 uv={d: [0, 4, 16, 4.7] for d in SIDES}))
    for x in (6, 8.6):
        for z in (6, 8.6):
            e.append(box("nozzle", (x, 14.5, z), (x + 1.4, 15.4, z + 1.4), "#steel", faces=SIDES + ("up",),
                         uv={"up": [1, 1, 2.4, 2.4], **{d: [1, 14, 2.4, 14.9] for d in SIDES}}))
    return finish(e, "packed")


def spent_model():
    e = []
    tray(e, True)
    # the straps lying loose, a scrap of canvas left
    e.append(box("loose strap", (7, 3, 1.7), (9, 3.35, 14.3), "#strap", faces=SIDES + ("up",),
                 uv={"up": [5, 1.7, 7, 14.3], **{d: [5, 0, 7, 0.35] for d in SIDES}}))
    e.append(box("loose strap", (1.7, 3, 4), (12, 3.3, 6), "#strap", faces=SIDES + ("up",),
                 uv={"up": [1.7, 9, 12, 11], **{d: [1.7, 0, 12, 0.3] for d in SIDES}}))
    e.append(box("canvas scrap", (9.5, 3, 9), (13.5, 3.8, 12.5), "#canvas", faces=SIDES + ("up",),
                 uv={"up": [3, 3, 7, 6.5], **{d: [3, 6, 7, 6.8] for d in SIDES}}))
    return finish(e, "spent")


def finish(e, what):
    m = model(dict(TEXTURES), e, "radaraddon PC-4 retro-rocket parachute pack (tools/ai/gen_retro_chute_art.py)", ao=False)
    moves, left = Z.fix_data(m)
    if left:
        raise SystemExit(f"z-fighting left in the {what} model: {left}")
    return m


def blockstate():
    return {"variants": {"packed=true": {"model": "radaraddon:block/retro_chute"},
                         "packed=false": {"model": "radaraddon:block/retro_chute_spent"}}}


def main():
    canvas_tex().save(TEX / "retro_chute_canvas.png")
    strap_tex().save(TEX / "retro_chute_strap.png")
    soot_tex().save(TEX / "retro_chute_soot.png")
    for name, m in (("retro_chute", packed_model()), ("retro_chute_spent", spent_model())):
        (MOD / "block" / f"{name}.json").write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "retro_chute.json").write_text(json.dumps({"parent": "radaraddon:block/retro_chute"}, indent=2) + "\n",
                                                   encoding="utf-8")
    (RES / "blockstates" / "retro_chute.json").write_text(json.dumps(blockstate(), indent=2) + "\n", encoding="utf-8")
    print("retro chute art written")


if __name__ == "__main__":
    main()
