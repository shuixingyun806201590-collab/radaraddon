#!/usr/bin/env python3
"""CREW-L1 v3: the autoloader's own textures and block models (user 11-18: "材质一眼有问题" - no vanilla textures).

Writes 16 x 16 pixel textures (four-tone ramps per material, TK-ART-001: deep seam / dark face / base / bright edge; each
material its own hue and grain direction) to textures/block/crew_autoloader/ and Blockbench-format block models to
models/block/crew_autoloader/, every element at the standard texel density (1 px = 1/16 block, faces at most 16 px, UVs
from the element's own extents). The renderer (crew/client/CrewAutoloaderRenderer) places and moves these parts; rounds
are CBC's own models. Models are passed through tools/ai/zfight_lib.fix_data before writing.

Usage: python tools/ai/crew/art/build_autoloader_art.py
"""
import json
import sys
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
sys.path.insert(0, str(ROOT / "tools" / "ai"))
import zfight_lib  # noqa: E402

ASSETS = ROOT / "src/main/resources/assets/radaraddon"
TEX = ASSETS / "textures/block/crew_autoloader"
MOD = ASSETS / "models/block/crew_autoloader"
NS = "radaraddon:block/crew_autoloader/"

# ---------------------------------------------------------------- palettes: seam, dark, base, light
GREEN = [(54, 70, 58), (100, 124, 104), (138, 162, 138), (176, 196, 170)]      # Soviet interior light green
STEEL = [(52, 56, 60), (92, 98, 104), (132, 138, 144), (178, 184, 190)]       # machined steel
GUNMETAL = [(40, 43, 46), (62, 66, 70), (84, 90, 96), (116, 122, 128)]        # oily dark metal (never black)
OLIVE = [(52, 58, 36), (82, 92, 56), (110, 122, 76), (146, 158, 104)]          # cassette trays
YELLOW = [(70, 60, 30), (150, 120, 40), (196, 164, 64), (226, 202, 120)]        # warning paint
RED = [(70, 30, 26), (130, 46, 38), (168, 64, 50), (204, 104, 86)]             # stub catcher paint


def img(fill):
    im = Image.new("RGBA", (16, 16), fill + (255,))
    return im, im.load()


def border(px, pal, light_top=True):
    for i in range(16):
        px[i, 0] = pal[3] + (255,) if light_top else pal[1] + (255,)
        px[0, i] = pal[3] + (255,) if light_top else pal[1] + (255,)
        px[i, 15] = pal[1] + (255,)
        px[15, i] = pal[1] + (255,)
    px[0, 15] = pal[0] + (255,)
    px[15, 0] = pal[0] + (255,)
    px[15, 15] = pal[0] + (255,)


def rivet(px, x, y, pal):
    px[x, y] = pal[3] + (255,)
    px[x + 1, y] = pal[2] + (255,)
    px[x, y + 1] = pal[2] + (255,)
    px[x + 1, y + 1] = pal[0] + (255,)


def shade(c, d):
    return tuple(max(0, min(255, v + d)) for v in c)


def tex_panel_green():
    im, px = img(GREEN[2])
    for x in range(16):                                    # faint vertical brushing
        for y in range(16):
            px[x, y] = shade(GREEN[2], -4 if x % 3 == 1 else (2 if x % 5 == 0 else 0)) + (255,)
    border(px, GREEN)
    for x in range(1, 15):                                  # a panel seam across the middle
        px[x, 8] = GREEN[0] + (255,)
        px[x, 9] = GREEN[3] + (255,)
    for (x, y) in ((2, 2), (12, 2), (2, 11), (12, 11)):
        rivet(px, x, y, GREEN)
    for (x, y) in ((5, 1), (6, 1), (10, 1), (1, 6)):        # wear on the top / left edges
        px[x, y] = shade(GREEN[3], 10) + (255,)
    return im


def tex_steel():
    im, px = img(STEEL[2])
    for y in range(16):                                     # machining lines (horizontal)
        d = (-5 if y % 4 == 1 else 4 if y % 4 == 3 else 0)
        for x in range(16):
            px[x, y] = shade(STEEL[2], d) + (255,)
    border(px, STEEL)
    for (x, y) in ((4, 5), (5, 6), (6, 7), (11, 10), (12, 11)):   # scratches
        px[x, y] = STEEL[3] + (255,)
    return im


def tex_gunmetal():
    im, px = img(GUNMETAL[2])
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(GUNMETAL[2], -3 if (x + 2 * y) % 7 == 0 else (3 if (x + y) % 9 == 0 else 0)) + (255,)
    for i in range(16):
        px[i, 0] = GUNMETAL[3] + (255,)
        px[i, 15] = GUNMETAL[0] + (255,)
        px[0, i] = GUNMETAL[1] + (255,)
        px[15, i] = GUNMETAL[0] + (255,)
    for (x, y) in ((2, 2), (12, 2), (2, 12), (12, 12)):
        rivet(px, x, y, GUNMETAL)
    return im


def tex_olive():
    im, px = img(OLIVE[2])
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(OLIVE[2], 3 if x % 4 == 0 else 0) + (255,)
    for x in range(16):                                     # stiffeners every 5 px, along the tray
        for y in (4, 9, 14):
            px[x, y] = OLIVE[1] + (255,)
            px[x, y - 1] = OLIVE[3] + (255,)
    border(px, OLIVE)
    return im


def tex_chain():
    im, px = img(GUNMETAL[0])
    for y in range(2, 14):                                  # a link plate, rounded
        for x in range(3, 13):
            if (x in (3, 12)) and (y in (2, 13)):
                continue
            px[x, y] = STEEL[2] + (255,)
    for y in range(2, 14):
        px[3, y] = STEEL[3] + (255,)
        px[12, y] = STEEL[1] + (255,)
    for x in range(3, 13):
        px[x, 2] = STEEL[3] + (255,)
        px[x, 13] = STEEL[1] + (255,)
    for (cx, cy) in ((7, 5), (7, 10)):                      # the two pins
        px[cx, cy] = STEEL[0] + (255,)
        px[cx + 1, cy] = STEEL[0] + (255,)
        px[cx, cy - 1] = STEEL[3] + (255,)
        px[cx + 1, cy + 1] = STEEL[1] + (255,)
    return im


def tex_stripe(pal_a, pal_b):
    im, px = img(pal_a[2])
    for y in range(16):
        for x in range(16):
            band = ((x + y) // 4) % 2
            px[x, y] = (pal_a[2] if band == 0 else pal_b[1]) + (255,)
    for i in range(16):
        px[i, 0] = shade(pal_a[3], 0) + (255,)
        px[i, 15] = pal_a[0] + (255,)
    return im


def tex_rail():
    im, px = img(STEEL[1])
    for y in range(16):
        for x in range(16):
            c = STEEL[2]
            if x in (0, 15):
                c = STEEL[3]
            elif x in (7, 8):
                c = STEEL[0]                                # the guide groove (runs along v)
            elif x in (6, 9):
                c = STEEL[1]
            px[x, y] = c + (255,)
        if y % 4 == 0:                                      # rack teeth
            for x in (1, 2, 13, 14):
                px[x, y] = GUNMETAL[1] + (255,)
    return im


def tex_red():
    im, px = img(RED[2])
    for y in range(16):
        for x in range(16):
            px[x, y] = shade(RED[2], -4 if y % 3 == 0 else 0) + (255,)
    border(px, RED)
    return im


TEXTURES = {
    "panel_green": tex_panel_green, "steel": tex_steel, "gunmetal": tex_gunmetal, "olive": tex_olive,
    "chain": tex_chain, "stripe": lambda: tex_stripe(YELLOW, GUNMETAL), "rail": tex_rail, "red": tex_red,
}


# ---------------------------------------------------------------- model helpers

def uv(face, f, t):
    """A face's UV from the element's own extents (px): standard texel density, wrapped into 0..16."""
    x0, y0, z0 = f
    x1, y1, z1 = t
    if face in ("north", "south"):
        a, b, c, d = x0, 16 - y1, x1, 16 - y0
    elif face in ("east", "west"):
        a, b, c, d = z0, 16 - y1, z1, 16 - y0
    else:
        a, b, c, d = x0, z0, x1, z1
    w, h = c - a, d - b
    a = a % 16
    b = b % 16
    c, d = a + w, b + h
    if c > 16:
        a, c = 16 - w, 16
    if d > 16:
        b, d = 16 - h, 16
    return [round(a, 3), round(b, 3), round(c, 3), round(d, 3)]


def box(f, t, tex, rot=None, faces=None):
    """One element. {@code tex}: a texture key for all faces, or {face: key}. {@code rot}: (angle, axis, origin)."""
    for i in range(3):
        if t[i] - f[i] > 16.0001:
            raise ValueError(f"element longer than 16 px: {f} {t}")
    e = {"from": [round(v, 3) for v in f], "to": [round(v, 3) for v in t], "faces": {}}
    for face in faces or ("north", "south", "east", "west", "up", "down"):
        k = tex[face] if isinstance(tex, dict) else tex
        e["faces"][face] = {"uv": uv(face, f, t), "texture": "#" + k}
    if rot:
        e["rotation"] = {"angle": rot[0], "axis": rot[1], "origin": rot[2]}
    return e


def model(elements, textures):
    tx = {k: NS + k for k in textures}
    tx["particle"] = NS + textures[0]
    return {"credit": "radaraddon CREW-L1 v3 (tools/ai/crew/art/build_autoloader_art.py)", "textures": tx, "elements": elements}


def long_box(f, t, tex, axis=2, step=16.0):
    """A box split along {@code axis} into pieces of at most 16 px."""
    out = []
    a = f[axis]
    while a < t[axis] - 1e-6:
        b = min(t[axis], a + step)
        ff, tt = list(f), list(t)
        ff[axis], tt[axis] = a, b
        out.append(box(ff, tt, tex))
        a = b
    return out


# ---------------------------------------------------------------- parts (px; conventions in each docstring)

def m_base_tile():
    """One footprint cell's floor plate (the carousel's fixed base): 1 px thick."""
    return model([box([0, 0, 0], [16, 1, 16], {"up": "panel_green", "down": "gunmetal", "north": "gunmetal", "south": "gunmetal",
                                                  "east": "gunmetal", "west": "gunmetal"})], ["panel_green", "gunmetal"])


def m_hub():
    """The centre drum under the ring, origin = its bottom centre (8, 0, 8): an octagon 9 px across, 15 px high, steel cap."""
    els = [box([3.5, 0, 3.5], [12.5, 15, 12.5], {"north": "panel_green", "south": "panel_green", "east": "panel_green",
                                                  "west": "panel_green", "up": "steel", "down": "gunmetal"}),
           box([3.5, 0, 3.5], [12.5, 14.9, 12.5], {"north": "panel_green", "south": "panel_green", "east": "panel_green",
                                                   "west": "panel_green", "up": "steel", "down": "gunmetal"}, rot=(45, "y", [8, 0, 8])),
           box([5, 15, 5], [11, 16, 11], "steel")]
    return model(els, ["panel_green", "steel", "gunmetal"])


def m_arm(length_px):
    """A turntable spoke, origin = its inner end at the axis side (8, 0, 0): runs +z for {@code length_px}; a roller at the end."""
    els = long_box([7, 0, 0], [9, 1.5, length_px], "gunmetal")
    els.append(box([6.5, 0, length_px - 3], [9.5, 2.2, length_px], "steel"))
    return model(els, ["gunmetal", "steel"])


def m_rim(width_px):
    """The turntable's outer rail, one sector: centred on (8, 0, 8) along x, {@code width_px} long, 3 px high."""
    w = width_px / 2
    return model([box([8 - w, 0, 7.25], [8 + w, 3, 8.75], {"north": "stripe", "south": "gunmetal", "east": "gunmetal", "west": "gunmetal",
                                                            "up": "steel", "down": "gunmetal"})], ["stripe", "gunmetal", "steel"])


def m_cassette(w):
    """A two-tray cassette, origin = its bottom centre (8, 0, 8); nose end toward -z (z = -0.5), open end frame at +z (16.5).
    Lower tray: the charge (y 1..11), upper tray floor at y 11 (the projectile y 12..22). User 11-19: the frame ends at the
    upper tray's lips (y 14.5) - no top bar, so the emptied cassette stays under the breech's top."""
    h = w / 2
    x0, x1 = 8 - h, 8 + h
    els = []
    for fy in (0, 11):
        els += long_box([x0, fy, -0.5], [x1, fy + 1, 16.5], "olive")                    # tray floor
        els += long_box([x0, fy + 1, -0.5], [x0 + 1, fy + 2.5, 15.5], "olive")          # side lips
        els += long_box([x1 - 1, fy + 1, -0.5], [x1, fy + 2.5, 15.5], "olive")
        els.append(box([x0 + 1, fy + 1, -0.5], [x1 - 1, fy + 3, 0.5], "steel"))          # nose stop
    els += long_box([x0, 0, 15], [x0 + 1.5, 14.5, 16.5], "gunmetal", axis=1, step=11.5)   # open end frame: posts (to the lips)
    els += long_box([x1 - 1.5, 0, 15], [x1, 14.5, 16.5], "gunmetal", axis=1, step=11.5)
    els.append(box([x0 + 1.5, 13, 15], [x1 - 1.5, 14.5, 16.5], "gunmetal"))             # end bar at the upper lips
    els.append(box([x0, 9, 16.5], [x0 + 1.5, 13, 17.5], "steel"))                      # grip lugs (the hoist holds these)
    els.append(box([x1 - 1.5, 9, 16.5], [x1, 13, 17.5], "steel"))
    return model(els, ["olive", "steel", "gunmetal"])


def m_rail():
    """One block of a hoist rail, origin (8, 0, 8), running +y: a 1.5 px square bar with a rack strip."""
    return model([box([7.25, 0, 7.25], [8.75, 16, 8.75], "rail"),
                  box([7.5, 0, 8.75], [8.5, 16, 9.25], "gunmetal")], ["rail", "gunmetal"])


def m_carriage(rail_half_px):
    """The hoist's carriage, origin = the grip point (8, 0, 8) at the cassette's bottom level: sliders round the two rails
    (x = 8 +- rail_half_px), crossbeams, claws reaching -z to the cassette's lugs."""
    r = rail_half_px
    els = []
    for sx in (-1, 1):
        cx = 8 + sx * r
        els += long_box([cx - 1.5, 0, 6.5], [cx + 1.5, 14.5, 9.5], "gunmetal", axis=1, step=11.5)   # slider (frame height)
        els.append(box([cx - 1.0 * sx - 0.75, 9, 6.0], [cx - 1.0 * sx + 0.75, 13, 8.0], "steel"))   # claw
    els.append(box([8 - r + 1.5, 0, 7.25], [8 + r - 1.5, 1.5, 8.75], "steel"))           # bottom beam
    els.append(box([8 - r + 1.5, 13, 7.25], [8 + r - 1.5, 14.5, 8.75], "steel"))         # top beam
    return model(els, ["gunmetal", "steel"])


def m_housing():
    """The chain rammer's housing, origin = its centre on the bore line (8, 8, 8); the mouth at -z (toward the breech)."""
    els = [box([4, 3.5, 1.6], [12, 12.5, 14.4], "gunmetal"),
           box([5, 12.5, 8], [11, 16, 14], "steel"),                                       # sprocket case
           box([5.2, 12.5, 8.2], [10.8, 15.8, 13.8], "steel", rot=(45, "x", [8, 14, 11])),
           box([12, 4.5, 4], [15, 10, 12], "panel_green"),                                 # motor
           box([6, 6, 0], [10, 10, 1.6], "steel")]                                         # mouth guide
    return model(els, ["gunmetal", "steel", "panel_green"])


def m_link():
    """One chain link, origin (8, 8, 8): 2.6 px plates with pins."""
    return model([box([6.7, 6.7, 6.6], [9.3, 9.3, 9.4], "chain"),
                  box([6.3, 7.6, 7.6], [9.7, 8.4, 8.4], "steel")], ["chain", "steel"])


def m_head():
    """The rammer head (the chain's tip), origin (8, 8, 8): a 5 px pad facing -z and its neck."""
    return model([box([5.5, 5.5, 6.5], [10.5, 10.5, 8], "steel"),
                  box([7, 7, 8], [9, 9, 10], "gunmetal")], ["steel", "gunmetal"])


def m_catcher():
    """The stub catcher, origin = its bottom centre (8, 0, 8): an open bin 9 x 7 x 11 px, warning lip."""
    els = [box([3.5, 0, 2.5], [12.5, 1, 13.5], "red"),
           box([3.5, 1, 2.5], [4.5, 7, 13.5], "red"), box([11.5, 1, 2.5], [12.5, 7, 13.5], "red"),
           box([4.5, 1, 2.5], [11.5, 7, 3.5], "red"), box([4.5, 1, 12.5], [11.5, 7, 13.5], "red"),
           box([3.5, 7, 2.5], [12.5, 7.6, 13.5], "stripe", faces=("up", "north", "south", "east", "west"))]
    return model(els, ["red", "stripe"])


def m_chute():
    """One block of the ejection chute, origin (8, 0, 8): a square duct 7.4 px across, 0.6 px walls."""
    a, b = 4.3, 11.7
    els = [box([a, 0, a], [b, 16, a + 0.6], "gunmetal"), box([a, 0, b - 0.6], [b, 16, b], "gunmetal"),
           box([a, 0, a + 0.6], [a + 0.6, 16, b - 0.6], "gunmetal"), box([b - 0.6, 0, a + 0.6], [b, 16, b - 0.6], "gunmetal")]
    return model(els, ["gunmetal"])


def m_hatch_frame():
    """The roof hatch's frame, origin (8, 0, 8): a 10 px square ring, 1.5 px high, warning paint on top."""
    t = {"up": "stripe", "down": "gunmetal", "north": "gunmetal", "south": "gunmetal", "east": "gunmetal", "west": "gunmetal"}
    els = [box([3, 0, 3], [13, 1.5, 4.2], t), box([3, 0, 11.8], [13, 1.5, 13], t),
           box([3, 0, 4.2], [4.2, 1.5, 11.8], t), box([11.8, 0, 4.2], [13, 1.5, 11.8], t)]
    return model(els, ["stripe", "gunmetal"])


def m_hatch_lid():
    """The hatch lid, origin = its hinge (8, 0, 13): a 9 px plate lying -z from the hinge, a handle."""
    return model([box([3.5, 0, 4], [12.5, 1, 13], {"up": "panel_green", "down": "gunmetal", "north": "gunmetal", "south": "gunmetal",
                                                  "east": "gunmetal", "west": "gunmetal"}),
                  box([7, 1, 5], [9, 2, 7], "steel"),
                  box([4, 0, 12.5], [12, 1.4, 13.6], "steel")], ["panel_green", "gunmetal", "steel"])


def m_icon():
    """The item icon (and the block's particle): a small carousel - base, rim, four cassettes, hub."""
    els = [box([0, 0, 0], [16, 1, 16], {"up": "panel_green", "down": "gunmetal", "north": "gunmetal", "south": "gunmetal",
                                          "east": "gunmetal", "west": "gunmetal"})]
    for (f, t) in (([1, 1, 1], [15, 3, 2]), ([1, 1, 14], [15, 3, 15]), ([1, 1, 2], [2, 3, 14]), ([14, 1, 2], [15, 3, 14])):
        els.append(box(f, t, {"up": "steel", "down": "gunmetal", "north": "stripe", "south": "stripe", "east": "stripe", "west": "stripe"}))
    for (f, t) in (([6.5, 1, 2.5], [9.5, 6, 6]), ([6.5, 1, 10], [9.5, 6, 13.5]), ([2.5, 1, 6.5], [6, 6, 9.5]), ([10, 1, 6.5], [13.5, 6, 9.5])):
        els.append(box(f, t, "olive"))
    els.append(box([6.5, 1, 6.5], [9.5, 8, 9.5], {"up": "steel", "down": "gunmetal", "north": "panel_green", "south": "panel_green",
                                                   "east": "panel_green", "west": "panel_green"}))
    d = model(els, ["panel_green", "gunmetal", "steel", "stripe", "olive"])
    d["parent"] = "minecraft:block/block"
    return d


def main():
    TEX.mkdir(parents=True, exist_ok=True)
    MOD.mkdir(parents=True, exist_ok=True)
    for k, f in TEXTURES.items():
        f().save(TEX / f"{k}.png")
    edge_s, edge_l = 1.75, 2.25
    import math
    models = {
        "base_tile": m_base_tile(), "hub": m_hub(),
        "arm_s": m_arm((edge_s - 0.45) * 16), "arm_l": m_arm((edge_l - 0.45) * 16),
        "rim_s": m_rim(2 * edge_s * math.sin(math.pi / 16) * 16 + 0.6), "rim_l": m_rim(2 * edge_l * math.sin(math.pi / 16) * 16 + 0.6),
        "cassette_big": m_cassette(11), "cassette_std": m_cassette(7),
        "rail": m_rail(), "carriage": m_carriage(0.30 * 16), "housing": m_housing(), "link": m_link(), "head": m_head(),
        "catcher": m_catcher(), "hatch_frame": m_hatch_frame(), "hatch_lid": m_hatch_lid(),
    }
    for k, d in models.items():
        zfight_lib.fix_data(d)
        (MOD / f"{k}.json").write_text(json.dumps(d, indent=1) + "\n", encoding="utf-8")
    icon = m_icon()
    zfight_lib.fix_data(icon)
    (ASSETS / "models/item/crew_autoloader.json").write_text(json.dumps(icon, indent=1) + "\n", encoding="utf-8")
    (ASSETS / "models/block/crew_autoloader.json").write_text(json.dumps({"textures": {"particle": NS + "steel"}}, indent=1) + "\n", encoding="utf-8")
    print(f"textures {len(TEXTURES)}, models {len(models)} -> {MOD.relative_to(ROOT)}")
    return list(models)


if __name__ == "__main__":
    main()
