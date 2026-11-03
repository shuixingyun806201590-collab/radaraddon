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
    """Steel bar along v (rows): every row alike across u, so any 1-2 px slice of it reads the same.
    Light lip at the top of each 4-row segment, dark joint below, a rivet row in between."""
    im = img()
    px = im.load()
    for y in range(16):
        r = y % 8
        c = hi if r == 0 else lo if r == 7 else base
        for x in range(16):
            px[x, y] = c
        if r == 3:
            for x in range(16):
                px[x, y] = rivet if x % 4 == 1 else base
    for y in range(16):
        px[0, y] = edge
        px[15, y] = edge
    return im


def line(px, pts, c):
    for x, y in pts:
        if 0 <= x < 16 and 0 <= y < 16:
            px[x, y] = c


def lattice(strut, hi, lo, gusset, bolt):
    """Open side panel: top / bottom struts (2 px, light over dark), an X of 2 px diagonals, gusset plates with a bolt
    where they meet the chords. Everything else transparent."""
    im = img()
    px = im.load()
    diag = []
    for y in range(2, 14):
        x = round((y - 2) * 15 / 11)
        diag.append((x, y))
    for x, y in diag:
        line(px, [(x, y), (x + 1, y)], strut)
        line(px, [(15 - x, y), (14 - x, y)], strut)
        line(px, [(x, y + 1)], lo)
        line(px, [(15 - x, y + 1)], lo)
    for x in range(16):
        px[x, 0] = hi
        px[x, 1] = strut
        px[x, 14] = hi
        px[x, 15] = lo
    # crossing plate
    for x in range(6, 10):
        for y in range(6, 10):
            px[x, y] = gusset
    px[6, 6] = hi
    px[9, 9] = lo
    px[7, 7] = bolt
    return im


def tip():
    """Tip head frame: 3 px riveted ring with brass corner bolts, open middle (the inner lattice runs through)."""
    im = img()
    px = im.load()
    for x in range(16):
        for y in range(16):
            if x < 3 or x > 12 or y < 3 or y > 12:
                px[x, y] = M3
    for i in range(16):
        px[i, 0] = OUT
        px[i, 15] = OUT
        px[0, i] = OUT
        px[15, i] = OUT
        if 0 < i < 15:
            px[i, 1] = L2
            px[1, i] = L2
            px[i, 14] = D1
            px[14, i] = D1
    for i in range(3, 13):
        px[i, 3] = D1 if 3 < i < 12 else px[i, 3]
        px[3, i] = D1 if 3 < i < 12 else px[3, i]
        px[i, 12] = L1 if 3 < i < 12 else px[i, 12]
        px[12, i] = L1 if 3 < i < 12 else px[12, i]
    for (x, y) in ((1, 1), (13, 1), (1, 13), (13, 13)):
        px[x, y] = B3
        px[x + 1, y] = B2
        px[x, y + 1] = B2
        px[x + 1, y + 1] = B0
    for x in (6, 9):
        px[x, 1] = RIV
        px[x, 14] = RIV
        px[1, x] = RIV
        px[14, x] = RIV
    return im


def lug():
    """Brass lifting ear with a pin hole (two on the tip)."""
    im = img(B2)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = OUT
        if 0 < i < 15:
            px[i, 1] = px[1, i] = B4
            px[i, 14] = px[14, i] = B0
    for x in range(5, 11):
        for y in range(5, 11):
            px[x, y] = B1 if (x in (5, 10) or y in (5, 10)) else HOLE
    return im


def build():
    return {
        "chord": chord(M3, L1, D1, OUT, RIV, D1),
        "lattice": lattice(M3, L2, D1, L1, B3),
        "inner_chord": chord(M3, L1, D1, OUT, RIV, D1),
        "inner_lattice": lattice(M3, L2, D1, L1, B3),
        "tip": tip(),
        "lug": lug(),
    }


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


# inner lattice (user 11-03: same colour as the outer one, not much thinner): 12 px square (2..14) right inside the
# outer chords, 1.5 px bars; it is what slides out (renderer stage 1 matches it)
INNER_LO, INNER_HI, INNER_BAR = 2, 14, 1.5


def model(is_tip):
    els = []
    for x0, z0 in ((0, 0), (14, 0), (0, 14), (14, 14)):
        els.append(bar("chord", x0, z0, 2, 0, 16, "#chord"))
    els += panels("lattice", 0, 16, 2, 0, 16, "#lattice")
    hi = INNER_HI - INNER_BAR
    for x0, z0 in ((INNER_LO, INNER_LO), (hi, INNER_LO), (INNER_LO, hi), (hi, hi)):
        els.append(bar("inner chord", x0, z0, INNER_BAR, 0, 16, "#inner_chord"))
    els += panels("inner lattice", INNER_LO, INNER_HI, INNER_BAR, 0, 16, "#inner_lattice")
    tex = {"particle": "radaraddon:block/telescopic_boom_chord",
           "chord": "radaraddon:block/telescopic_boom_chord",
           "lattice": "radaraddon:block/telescopic_boom_lattice",
           "inner_chord": "radaraddon:block/telescopic_boom_inner_chord",
           "inner_lattice": "radaraddon:block/telescopic_boom_inner_lattice"}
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


def main():
    for old in ("side", "flange", "end", "sleeve"):
        p = TEX / f"telescopic_boom_{old}.png"
        if p.exists():
            p.unlink()
    for name, im in build().items():
        im.save(TEX / f"telescopic_boom_{name}.png")
    for tip_ in (False, True):
        p = MOD / "block" / ("telescopic_boom_tip.json" if tip_ else "telescopic_boom.json")
        p.write_text(json.dumps(model(tip_), indent=2) + "\n", encoding="utf-8")
    print("written")


if __name__ == "__main__":
    main()
