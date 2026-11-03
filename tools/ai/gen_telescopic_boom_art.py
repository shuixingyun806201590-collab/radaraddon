"""Placeholder art for telescopic_boom (PL-011 C4): 16x16 textures in the Create industrial-iron / brass style and the
multi-element block models. Original pixels (palette studied from Create 0.5.1.j girder / press pole / industrial iron,
nothing copied). Re-run after editing; GPT replaces the PNGs later without touching models or block states.
Run: python tools/ai/gen_telescopic_boom_art.py
"""
from pathlib import Path
import json

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
TEX = ROOT / "src/main/resources/assets/radaraddon/textures/block"
MOD = ROOT / "src/main/resources/assets/radaraddon/models"


def hx(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


# industrial iron (warm grey), andesite steel (rod), brass
OUT, D1, D2, M1, M2, M3, L1, L2, RIV = map(hx, ("#252428", "#2f2e33", "#3a393d", "#454446", "#4f4e4f", "#5a5857",
                                                 "#6b6664", "#7d7877", "#a39d99"))
HOLE, HOLE2 = hx("#18171b"), hx("#211f24")
R0, R1, R2, R3, R4, R5 = map(hx, ("#3c3d40", "#5d5e60", "#747577", "#8a8b8c", "#a6a7a7", "#c9caca"))
B0, B1, B2, B3, B4 = map(hx, ("#5c4526", "#7c5f35", "#a07a42", "#c09a5a", "#ddbf82"))
CLEAR = (0, 0, 0, 0)


def img(fill=CLEAR):
    return Image.new("RGBA", (16, 16), fill)


def rect(px, x0, y0, x1, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            px[x, y] = c


def frame(px, x0, y0, x1, y1, hi, lo):
    """Bevel: light top / left, dark bottom / right."""
    for x in range(x0, x1 + 1):
        px[x, y0] = hi
        px[x, y1] = lo
    for y in range(y0, y1 + 1):
        px[x0, y] = hi
        px[x1, y] = lo


def rivet(px, x, y, head=RIV, shade=OUT):
    px[x, y] = head
    px[x + 1, y + 1] = shade


def side():
    """Outer sleeve wall (v runs along the boom, row 0 = front): riveted plate with a slot showing the inner tube."""
    im = img(M2)
    px = im.load()
    for x in range(16):
        for y in range(16):
            px[x, y] = M2 if (x // 2) % 2 == 0 else M1
    frame(px, 0, 0, 15, 15, L1, D1)
    for y in range(16):
        px[0, y] = OUT
        px[15, y] = OUT
    for x in (1,):
        for y in range(1, 15):
            px[x, y] = L1
    for y in range(1, 15):
        px[14, y] = D2
    # long slot with the inner tube seen through it
    rect(px, 6, 3, 9, 12, HOLE)
    for y in range(4, 12):
        px[7, y] = R3
        px[8, y] = R2
    px[7, 4] = R4
    for x in range(6, 10):
        px[x, 3] = OUT
        px[x, 12] = L1
    # rivets down both edges
    for y in (3, 7, 11):
        rivet(px, 3, y)
        rivet(px, 11, y)
    return im


def flange():
    """Flange band (used on the 3 px collars at both ends): bright lip, bolt row, dark seat."""
    im = img(M3)
    px = im.load()
    for x in range(16):
        px[x, 0] = L2
        px[x, 1] = L1 if x % 2 else M3
        px[x, 2] = D1
        for y in range(3, 16):
            px[x, y] = M3
    for x in (2, 7, 12):
        px[x, 1] = B3
        px[x + 1, 1] = B1
    px[0, 0] = px[15, 0] = OUT
    for y in range(16):
        px[0, y] = OUT if y > 0 else px[0, y]
        px[15, y] = OUT
    return im


def end():
    """Sleeve mouth: flange plate with corner bolts, tube opening, the inner tube's ring inside."""
    im = img(M3)
    px = im.load()
    frame(px, 0, 0, 15, 15, OUT, OUT)
    frame(px, 1, 1, 14, 14, L2, D1)
    for (x, y) in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(px, x, y, B3, B0)
    rect(px, 3, 3, 12, 12, HOLE)
    frame(px, 3, 3, 12, 12, OUT, M1)
    # inner tube cross-section
    frame(px, 5, 5, 10, 10, R4, R1)
    frame(px, 6, 6, 9, 9, R2, R3)
    rect(px, 7, 7, 8, 8, HOLE2)
    return im


def tip():
    """Tip head plate: thick plate, four bolts, brass lifting eye in the middle."""
    im = img(M3)
    px = im.load()
    for x in range(16):
        for y in range(16):
            px[x, y] = M3 if (x + y) % 5 else M2
    frame(px, 0, 0, 15, 15, OUT, OUT)
    frame(px, 1, 1, 14, 14, L2, D1)
    for (x, y) in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(px, x, y)
    # hazard corners (brass / dark), small, so the tip reads at a glance
    for i in range(3):
        px[1 + i, 1] = B3 if i % 2 == 0 else OUT
    # lifting eye
    rect(px, 5, 5, 10, 10, B2)
    frame(px, 5, 5, 10, 10, B4, B0)
    frame(px, 6, 6, 9, 9, B3, B1)
    rect(px, 7, 7, 8, 8, HOLE)
    return im


def lug():
    """Brass side ear with a pin hole (tip only)."""
    im = img(B2)
    px = im.load()
    frame(px, 0, 0, 15, 15, OUT, OUT)
    frame(px, 1, 1, 14, 14, B4, B0)
    frame(px, 2, 2, 13, 13, B3, B1)
    rect(px, 6, 6, 9, 9, HOLE)
    frame(px, 5, 5, 10, 10, B1, B4)
    return im


def sleeve():
    """Inner sleeve (the telescoping rod), stretched over one stage: bright steel, two slide grooves, brass end collar
    at the outer end (bottom rows)."""
    im = img(R3)
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = R3
        px[0, y] = R0
        px[15, y] = R0
        px[1, y] = R5
        px[2, y] = R4
        px[13, y] = R2
        px[14, y] = R1
        for g in (5, 10):
            px[g, y] = R1
            px[g + 1, y] = R4
    for x in range(16):
        px[x, 0] = R1
    # collar
    for x in range(16):
        px[x, 12] = B4
        px[x, 13] = B3
        px[x, 14] = B2
        px[x, 15] = B0
    for x in (3, 8, 12):
        px[x, 13] = RIV
        px[x + 1, 14] = B0
    px[0, 12] = px[0, 13] = px[0, 14] = px[0, 15] = B0
    px[15, 12] = px[15, 13] = px[15, 14] = px[15, 15] = B0
    return im


def face(tex, uv):
    return {"texture": tex, "uv": uv}


def sides(tex, uv):
    return {d: face(tex, uv) for d in ("north", "south", "east", "west")}


def model(is_tip):
    """Facing up (front = +Y); block states turn it. Outer sleeve: two flanges, a riveted tube between them, the
    inner tube's end showing in both mouths. Tip: thick head plate (lifting eye) and two brass side ears."""
    els = [
        {"name": "back flange", "from": [0, 0, 0], "to": [16, 3, 16],
         "faces": dict(sides("#flange", [0, 0, 16, 3]), down=face("#end", [0, 0, 16, 16]),
                       up=face("#end", [0, 0, 16, 16]))},
        {"name": "tube", "from": [1, 3, 1], "to": [15, 13, 15],
         "faces": sides("#side", [1, 3, 15, 13])},
        {"name": "front flange", "from": [0, 13, 0], "to": [16, 16, 16],
         "faces": dict(sides("#flange", [0, 0, 16, 3]), up=face("#front", [0, 0, 16, 16]),
                       down=face("#end", [0, 0, 16, 16]))},
    ]
    if is_tip:
        els[2]["from"] = [0, 12, 0]
        els[2]["faces"] = dict(sides("#flange", [0, 0, 16, 4]), up=face("#front", [0, 0, 16, 16]),
                               down=face("#end", [0, 0, 16, 16]))
        els[1]["to"] = [15, 12, 15]
        els[1]["faces"] = sides("#side", [1, 4, 15, 13])
        for z0, z1 in ((-1, 0), (16, 17)):
            els.append({"name": "ear", "from": [5, 8, z0], "to": [11, 16, z1],
                        "faces": dict(sides("#lug", [5, 0, 11, 8]), up=face("#lug", [5, 0, 11, 1]),
                                      down=face("#lug", [5, 15, 11, 16]))})
    tex = {"particle": "radaraddon:block/telescopic_boom_side",
           "side": "radaraddon:block/telescopic_boom_side",
           "flange": "radaraddon:block/telescopic_boom_flange",
           "end": "radaraddon:block/telescopic_boom_end",
           "front": "radaraddon:block/telescopic_boom_" + ("tip" if is_tip else "end")}
    if is_tip:
        tex["lug"] = "radaraddon:block/telescopic_boom_lug"
    return {"credit": "radaraddon PL-011 placeholder (tools/ai/gen_telescopic_boom_art.py)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": tex,
            "elements": els}


def main():
    for name, fn in (("side", side), ("flange", flange), ("end", end), ("tip", tip), ("lug", lug),
                     ("sleeve", sleeve)):
        fn().save(TEX / f"telescopic_boom_{name}.png")
    for tip_ in (False, True):
        p = MOD / "block" / ("telescopic_boom_tip.json" if tip_ else "telescopic_boom.json")
        p.write_text(json.dumps(model(tip_), indent=2) + "\n", encoding="utf-8")
    print("written")


if __name__ == "__main__":
    main()
