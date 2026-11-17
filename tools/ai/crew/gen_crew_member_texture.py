#!/usr/bin/env python3
"""CREW-P1: paints the crew member's own 128x64 texture (vehicle crewman: padded crew helmet, goggles,
headset, olive coverall). The face is not here: the head is the game's own villager head (CrewVillagerHeadLayer).

The UV map must match crew/client/CrewMemberModel.java (box at texOffs u,v with size w,h,d unwraps as vanilla does: top at
(u+d, v), bottom at (u+d+w, v), then the side strip at row v+d: right (u), front (u+d), left (u+d+w), back (u+2d+w); "right" is
the character's own right). Deterministic (fixed seed). Usage:
    python tools/ai/crew/gen_crew_member_texture.py [out.png]
default out: src/main/resources/assets/radaraddon/textures/entity/crew_member.png
"""
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
OUT = os.path.join(ROOT, "src/main/resources/assets/radaraddon/textures/entity/crew_member.png")

rnd = random.Random(1117)
img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
px = img.load()


def hexc(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def jitter(c, amt=6):
    if c[3] == 0:
        return c
    d = rnd.randint(-amt, amt)
    return tuple(max(0, min(255, c[i] + d)) for i in range(3)) + (255,)


def put(x, y, c, amt=5):
    px[x, y] = jitter(hexc(c) if isinstance(c, str) else c, amt)


def fill(x0, y0, w, h, c, amt=5):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            put(x, y, c, amt)


def faces(u, v, w, h, d):
    """Rects (x, y, width, height) of each face of a box at texOffs(u, v)."""
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h),
    }


def fill_box(u, v, w, h, d, c, amt=5):
    for (x, y, fw, fh) in faces(u, v, w, h, d).values():
        fill(x, y, fw, fh, c, amt)


# ---------------------------------------------------------------- palette
SKIN_SH = "#9e7a5e"   # open collar (close to the villager skin)
CLOTH, CLOTH_SH, CLOTH_DK, CLOTH_HI = "#66673f", "#585934", "#47482b", "#77784b"
LEATHER, LEATHER_HI, LEATHER_DK, STITCH = "#2e2620", "#43372e", "#1f1a16", "#57483b"
STRAP, FRAME, LENS, GLINT = "#3b2d22", "#6b5a45", "#86b3c0", "#d9f0f4"
CUP, CUP_HI = "#1c1c1e", "#3a3a3e"
GLOVE, GLOVE_DK = "#3a2d24", "#2b211b"
BOOT, BOOT_DK = "#28231f", "#181513"
BELT, BUCKLE = "#4b3b2b", "#b9a565"
RADIO, RADIO_DK = "#3d4334", "#26291f"
PATCH, PATCH_RIM, PATCH_MARK = "#2f3a2a", "#a49464", "#c8b878"

# ---------------------------------------------------------------- helmet shell = hat layer (96,0) 8x10x8, face left open
f = faces(96, 0, 8, 10, 8)
x, y, w, h = f["top"]
fill(x, y, w, h, LEATHER)
for r in range(1, 8, 2):
    for c in range(w):
        put(x + c, y + r, LEATHER_DK, 3)         # quilted padding seams
x, y, w, h = f["back"]
fill(x, y, w, h, LEATHER)
fill(x, y + 2, w, 1, STITCH, 3)
fill(x, y + 8, w, 2, LEATHER_HI, 3)              # neck flap
for k in ("right", "left"):
    x, y, w, h = f[k]
    fill(x, y, w, h, LEATHER)
    fill(x, y + 2, w, 1, STITCH, 3)
    front_col = x + w - 1 if k == "right" else x   # column next to the face
    for r in range(3, 10):
        px[front_col, y + r] = (0, 0, 0, 0)        # cheek shows
    for c in range(w):
        put(x + c, y + 9, LEATHER_HI, 3)           # ear-flap hem
x, y, w, h = f["front"]
fill(x, y, w, 1, LEATHER_HI, 3)                    # brow roll; the rest of the front stays open

# ribs (0,32) 1x1x9
fill_box(0, 32, 1, 1, 9, LEATHER_HI, 4)
x, y, w, h = faces(0, 32, 1, 1, 9)["top"]
for r in range(0, h, 2):
    put(x, y + r, STITCH, 3)

# headset cups (24,32) 1x3x3
fill_box(24, 32, 1, 3, 3, CUP, 3)
for k in ("right", "left"):
    x, y, w, h = faces(24, 32, 1, 3, 3)[k]
    put(x + 1, y + 1, CUP_HI, 2)

# goggles (32,32) 8x2x1: strap, frames, two lenses on the front
fill_box(32, 32, 8, 2, 1, STRAP, 4)
x, y, w, h = faces(32, 32, 8, 2, 1)["front"]
for c0 in (1, 5):
    fill(x + c0 - 1, y, 4, 2, FRAME, 3)
    fill(x + c0, y, 2, 2, LENS, 3)
    put(x + c0, y, GLINT, 2)

# ---------------------------------------------------------------- body (16,16) 8x12x4: coverall
f = faces(16, 16, 8, 12, 4)
for k in f:
    fill(*f[k], CLOTH)
x, y, w, h = f["top"]
fill(x, y, w, 1, CLOTH_HI)
x, y, w, h = f["front"]
for r in range(h):
    put(x + 3, y + r, CLOTH_SH, 3); put(x + 4, y + r, CLOTH_DK, 3)   # zip
put(x + 3, y, SKIN_SH, 2); put(x + 4, y, SKIN_SH, 2)                 # open collar
put(x + 2, y, CLOTH_DK, 3); put(x + 5, y, CLOTH_DK, 3)
fill(x + 0, y + 2, 3, 1, CLOTH_DK, 3)                                # chest pocket flap (character's right)
fill(x + 0, y + 3, 3, 2, CLOTH_SH, 3)
fill(x + 5, y + 6, 3, 1, "#2a2b1d", 3)                               # name tape (blank)
fill(x, y + 11, w, 1, CLOTH_SH, 3)
x, y, w, h = f["back"]
fill(x, y + 1, w, 1, CLOTH_DK, 3)                                    # yoke seam
for r in range(3, 9):
    put(x + 3, y + r, CLOTH_SH, 3)
for k in ("right", "left"):
    x, y, w, h = f[k]
    for r in range(h):
        put(x + 1, y + r, CLOTH_SH, 3)                               # side seam

# belt (0,42) 8x2x4, holster (52,32) 2x3x1, chest radio (24,40) 3x3x1
fill_box(0, 42, 8, 2, 4, BELT, 4)
x, y, w, h = faces(0, 42, 8, 2, 4)["front"]
fill(x + 3, y, 2, 2, BUCKLE, 3)
fill_box(52, 32, 2, 3, 1, LEATHER, 4)
x, y, w, h = faces(52, 32, 2, 3, 1)["front"]
fill(x, y, 2, 1, LEATHER_HI, 3)
put(x + 1, y + 1, BUCKLE, 2)
fill_box(24, 40, 3, 3, 1, RADIO, 4)
x, y, w, h = faces(24, 40, 3, 3, 1)["front"]
for c in range(3):
    put(x + c, y + 1, RADIO_DK, 2)
put(x + 2, y, "#1a1a1a", 2)
x, y, w, h = faces(24, 40, 3, 3, 1)["top"]
put(x + 2, y, "#151515", 2)


# ---------------------------------------------------------------- arms
def arm(u, v, outer, patch):
    f = faces(u, v, 4, 12, 4)
    for k in f:
        fill(*f[k], CLOTH)
    fill(*f["top"], CLOTH_HI)
    fill(*f["bottom"], GLOVE_DK)
    for k in ("right", "front", "left", "back"):
        x, y, w, h = f[k]
        fill(x, y + 8, w, 1, CLOTH_DK, 3)      # cuff
        fill(x, y + 9, w, 3, GLOVE, 4)         # glove
        fill(x, y + 4, w, 1, CLOTH_SH, 3)      # elbow crease
    if patch:
        x, y, w, h = f[outer]
        fill(x, y + 1, 4, 3, PATCH_RIM, 3)
        fill(x + 1, y + 1, 2, 2, PATCH, 3)
        put(x + 1, y + 2, PATCH_MARK, 2); put(x + 2, y + 1, PATCH_MARK, 2)   # plain chevron, no real insignia


arm(40, 16, "right", True)     # right arm, outer face = its right side
arm(32, 48, "left", False)     # left arm


# ---------------------------------------------------------------- legs
def leg(u, v, outer):
    f = faces(u, v, 4, 12, 4)
    for k in f:
        fill(*f[k], CLOTH)
    fill(*f["top"], CLOTH_SH)
    fill(*f["bottom"], BOOT_DK)
    for k in ("right", "front", "left", "back"):
        x, y, w, h = f[k]
        fill(x, y + 8, w, 1, CLOTH_DK, 3)      # trouser tuck
        fill(x, y + 9, w, 3, BOOT, 4)
        fill(x, y + 11, w, 1, BOOT_DK, 3)      # sole
    x, y, w, h = f["front"]
    fill(x, y + 4, w, 2, CLOTH_SH, 3)          # knee pad
    x, y, w, h = f[outer]
    fill(x, y + 2, w, 3, CLOTH_SH, 3)          # cargo pocket
    fill(x, y + 2, w, 1, CLOTH_DK, 3)


leg(0, 16, "right")
leg(16, 48, "left")

if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else OUT
    os.makedirs(os.path.dirname(out), exist_ok=True)
    img.save(out)
    print("wrote", out)
