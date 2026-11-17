#!/usr/bin/env python3
"""PA-1: paints the paratrooper's own 128x64 texture (WW2 airborne look: steel pot helmet with chin straps, tan jump jacket
with slanted chest pockets, olive web belt with pouches, trousers with cargo pockets, brown laced jump boots). The face is not
here: the head is the game's own villager head (ParaVillagerHeadLayer); the T-5 pack is the PC-7 layer.

The UV map must match para/client/ParatrooperModel.java (box at texOffs u,v with size w,h,d unwraps as vanilla does: top at
(u+d, v), bottom at (u+d+w, v), then the side strip at row v+d: right (u), front (u+d), left (u+d+w), back (u+2d+w)).
Deterministic (fixed seed). Usage:
    python tools/ai/para/gen_paratrooper_texture.py [out.png]
default out: src/main/resources/assets/radaraddon/textures/entity/paratrooper.png
"""
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
OUT = os.path.join(ROOT, "src/main/resources/assets/radaraddon/textures/entity/paratrooper.png")

rnd = random.Random(1942)
img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
px = img.load()


def hexc(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def put(x, y, c, amt=5):
    c = hexc(c) if isinstance(c, str) else c
    d = rnd.randint(-amt, amt)
    px[x, y] = tuple(max(0, min(255, c[i] + d)) for i in range(3)) + (255,)


def fill(x0, y0, w, h, c, amt=5):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            put(x, y, c, amt)


def faces(u, v, w, h, d):
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h),
    }


def fill_box(u, v, w, h, d, c, amt=5):
    for f in faces(u, v, w, h, d).values():
        fill(*f, c, amt)


# ---------------------------------------------------------------- palette
HELM, HELM_HI, HELM_DK, NET = "#4f5434", "#62673f", "#3b3f27", "#33361f"
STRAP, BUCKLE = "#5a4630", "#a89a6a"
JACKET, JACKET_SH, JACKET_DK, JACKET_HI = "#8d8158", "#7b704b", "#655c3c", "#9c9066"
TROUSER, TROUSER_SH, TROUSER_DK = "#7f7552", "#6d6446", "#575038"
WEB, WEB_DK = "#6b6a45", "#53532f"
BOOT, BOOT_DK, LACE = "#5b3a24", "#3e2717", "#2a1a10"
SKIN_SH = "#9e7a5e"
FLAG_RIM, FLAG = "#c9c1a2", "#6f7a5a"

# ---------------------------------------------------------------- helmet shell = hat (96,0) 8x10x8: dome painted, face open
f = faces(96, 0, 8, 10, 8)
fill(*f["top"], HELM)
x, y, w, h = f["top"]
for c in range(0, w, 3):
    for r in range(h):
        put(x + c, y + r, NET, 3)                   # helmet net
for k in ("right", "left", "back"):
    x, y, w, h = f[k]
    fill(x, y, w, 4, HELM)                          # dome down to the brim (brim at -7.4)
    fill(x, y + 3, w, 1, HELM_DK, 3)
    for r in range(4, h):
        for c in range(w):
            px[x + c, y + r] = (0, 0, 0, 0)
    if k != "back":                                 # chin strap down the cheek
        sc = x + (w - 2 if k == "right" else 1)
        for r in range(4, h):
            put(sc, y + r, STRAP, 3)
        put(sc, y + 6, BUCKLE, 2)
x, y, w, h = f["front"]
fill(x, y, w, 3, HELM)                              # brow of the pot; the face below stays open
fill(x, y + 2, w, 1, HELM_DK, 3)
x, y, w, h = f["bottom"]
for r in range(h):
    for c in range(w):
        px[x + c, y + r] = (0, 0, 0, 0)

# brim (0,32) 10x1x10 and crown (88,20) 7x1x7
fill_box(0, 32, 10, 1, 10, HELM_DK, 4)
x, y, w, h = faces(0, 32, 10, 1, 10)["top"]
fill(x, y, w, h, HELM, 4)
fill_box(88, 20, 7, 1, 7, HELM_HI, 4)

# ---------------------------------------------------------------- body (16,16) 8x12x4: jump jacket
f = faces(16, 16, 8, 12, 4)
for k in f:
    fill(*f[k], JACKET)
fill(*f["top"], JACKET_HI)
x, y, w, h = f["front"]
put(x + 3, y, SKIN_SH, 2); put(x + 4, y, SKIN_SH, 2)       # open collar
put(x + 2, y, JACKET_DK, 3); put(x + 5, y, JACKET_DK, 3)
for r in range(1, h):
    put(x + 4, y + r, JACKET_DK, 3)                         # zip
for r in range(6, 9):                                       # slanted lower pockets
    put(x + 1 + (r - 6), y + r, JACKET_DK, 3)
    put(x + 6 - (r - 6), y + r, JACKET_DK, 3)
fill(x, y + 11, w, 1, JACKET_SH, 3)
x, y, w, h = f["back"]
fill(x, y + 1, w, 1, JACKET_SH, 3)
for r in range(2, 10):
    put(x + 3, y + r, JACKET_SH, 3)
for k in ("right", "left"):
    x, y, w, h = f[k]
    for r in range(h):
        put(x + 1, y + r, JACKET_SH, 3)

# chest pockets (40,32) 3x3x1: slanted flaps
fill_box(40, 32, 3, 3, 1, JACKET_SH, 4)
x, y, w, h = faces(40, 32, 3, 3, 1)["front"]
fill(x, y, w, 1, JACKET_DK, 3)
put(x + 1, y + 1, BUCKLE, 2)

# web belt (88,30) 8x2x4 + pouches (72,32) 2x2x1
fill_box(88, 30, 8, 2, 4, WEB, 4)
x, y, w, h = faces(88, 30, 8, 2, 4)["front"]
fill(x + 3, y, 2, 2, BUCKLE, 3)
for k in ("right", "front", "left", "back"):
    x, y, w, h = faces(88, 30, 8, 2, 4)[k]
    fill(x, y + 1, w, 1, WEB_DK, 3)
fill_box(72, 32, 2, 2, 1, WEB_DK, 4)
x, y, w, h = faces(72, 32, 2, 2, 1)["front"]
fill(x, y, w, 1, WEB, 3)


# ---------------------------------------------------------------- arms
def arm(u, v, outer, flag):
    f = faces(u, v, 4, 12, 4)
    for k in f:
        fill(*f[k], JACKET)
    fill(*f["top"], JACKET_HI)
    fill(*f["bottom"], SKIN_SH)
    for k in ("right", "front", "left", "back"):
        x, y, w, h = f[k]
        fill(x, y + 4, w, 1, JACKET_SH, 3)        # elbow
        fill(x, y + 9, w, 1, JACKET_DK, 3)        # cuff
        fill(x, y + 10, w, 2, SKIN_SH, 4)         # bare hand
    if flag:                                      # plain shoulder patch (no real insignia)
        x, y, w, h = f[outer]
        fill(x, y + 1, 4, 2, FLAG_RIM, 3)
        fill(x + 1, y + 1, 2, 2, FLAG, 3)


arm(40, 16, "right", True)
arm(32, 48, "left", False)


# ---------------------------------------------------------------- legs (+ cargo pockets (48,32) 1x3x3, boots (56,32) 4x4x4)
def leg(u, v):
    f = faces(u, v, 4, 12, 4)
    for k in f:
        fill(*f[k], TROUSER)
    fill(*f["top"], TROUSER_SH)
    fill(*f["bottom"], BOOT_DK)
    for k in ("right", "front", "left", "back"):
        x, y, w, h = f[k]
        fill(x, y + 7, w, 1, TROUSER_SH, 3)       # bloused over the boots
        fill(x, y + 8, w, 4, BOOT, 4)
    x, y, w, h = f["front"]
    fill(x, y + 4, w, 1, TROUSER_SH, 3)           # knee


leg(0, 16)
leg(16, 48)
fill_box(48, 32, 1, 3, 3, TROUSER_SH, 4)
for k in ("right", "left"):
    x, y, w, h = faces(48, 32, 1, 3, 3)[k]
    fill(x, y, w, 1, TROUSER_DK, 3)
fill_box(56, 32, 4, 4, 4, BOOT, 4)
fb = faces(56, 32, 4, 4, 4)
fill(*fb["bottom"], BOOT_DK, 3)
x, y, w, h = fb["front"]
for r in range(0, 3):
    put(x + 1, y + r, LACE, 2); put(x + 2, y + r, LACE, 2)   # laces
for k in ("right", "front", "left", "back"):
    x, y, w, h = fb[k]
    fill(x, y + 3, w, 1, BOOT_DK, 3)              # sole

if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else OUT
    os.makedirs(os.path.dirname(out), exist_ok=True)
    img.save(out)
    print("wrote", out)
