#!/usr/bin/env python3
"""CTAB-1 r7 art: the yellow file papers of the creative-tab category picker. Original procedural art, no references.

  python tools/ai/build_ctab_paper_assets.py

Writes (deterministic, fixed seed):
  textures/gui/ctab/paper.png     200x52  one manila sheet at 2x (drawn 100x26 GUI px): grain, darker rim, dog-ear,
                                          faint ruled lines, two punch holes
  textures/gui/ctab/sketches.png  480x36  12 cells of 40x36 at 2x (drawn 20x18): pencil sketches per category in
                                          CreativeSubTab order (ALL..OTHER), cell 11 = red check mark
Re-run after editing; the game reads only the PNGs.
"""
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/radaraddon/textures/gui/ctab"
RNG = random.Random(1118)

PAPER = (232, 204, 120)
PAPER_DARK = (196, 160, 82)
INK = (70, 72, 86)
RED = (178, 40, 32)


def paper():
    w, h = 200, 52
    im = Image.new("RGBA", (w, h), PAPER + (255,))
    px = im.load()
    for y in range(h):
        for x in range(w):
            r, g, b, _ = px[x, y]
            n = RNG.randint(-7, 7)
            # long fibres
            if (x * 7 + y * 13) % 53 == 0:
                n -= 6
            px[x, y] = (max(0, min(255, r + n)), max(0, min(255, g + n)), max(0, min(255, b + n // 2)), 255)
    d = ImageDraw.Draw(im)
    # faint ruled lines and a red margin line near the visible (left) side
    for y in range(14, h - 4, 8):
        d.line((10, y, w - 2, y), fill=(130, 150, 170, 38))
    d.line((30, 2, 30, h - 3), fill=(200, 90, 80, 90))
    # punch holes
    for cy in (18, 40):
        d.ellipse((4, cy - 3, 10, cy + 3), fill=(120, 96, 52, 255))
        d.ellipse((5, cy - 2, 9, cy + 2), fill=(40, 34, 24, 255))
    # darker rim + soft inner edge
    for i, a in enumerate((255, 120, 50)):
        c = PAPER_DARK + (a,)
        d.rectangle((i, i, w - 1 - i, h - 1 - i), outline=c)
    # dog-ear on the top-left corner
    d.polygon([(0, 0), (12, 0), (0, 12)], fill=(0, 0, 0, 0))
    d.polygon([(12, 0), (12, 12), (0, 12)], fill=(214, 182, 100, 255), outline=PAPER_DARK + (255,))
    d.line((12, 12, 0, 12), fill=(150, 120, 60, 255))
    return im


def pencil(d, pts, width=2, alpha=200, jitter=0.6, color=INK):
    """A slightly shaky graphite stroke through pts (two passes)."""
    for p in range(2):
        q = [(x + RNG.uniform(-jitter, jitter), y + RNG.uniform(-jitter, jitter)) for x, y in pts]
        d.line(q, fill=color + (alpha if p == 0 else alpha // 2,), width=width if p == 0 else 1, joint="curve")


def arc(cx, cy, r, a0, a1, n=12):
    return [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy + r * math.sin(math.radians(a0 + (a1 - a0) * i / n)))
            for i in range(n + 1)]


def sketches():
    cw, ch = 40, 36
    im = Image.new("RGBA", (cw * 12, ch), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for i in range(12):
        ox = i * cw
        P = lambda pts: [(ox + x, y) for x, y in pts]
        if i == 0:  # ALL: a stack of files
            for k in range(3):
                pencil(d, P([(6 + 3 * k, 26 - 5 * k), (30 + 3 * k, 26 - 5 * k), (30 + 3 * k, 32 - 5 * k), (6 + 3 * k, 32 - 5 * k), (6 + 3 * k, 26 - 5 * k)]))
            pencil(d, P([(14, 12), (20, 12), (22, 15)]), width=1)
        elif i == 1:  # SENSORS: radar dish on a mast, waves
            pencil(d, P(arc(16, 14, 11, 120, 300)))
            pencil(d, P([(8, 6), (24, 22)]))
            pencil(d, P([(16, 14), (16, 32), (10, 32), (22, 32)]))
            for r in (6, 10):
                pencil(d, P(arc(24, 8, r, -60, 10, 6)), width=1, alpha=160)
        elif i == 2:  # MISSILES
            pencil(d, P([(6, 26), (28, 10), (34, 6), (31, 13), (9, 29), (6, 26)]))
            pencil(d, P([(9, 24), (4, 22), (7, 29), (11, 31)]))
            pencil(d, P([(20, 16), (18, 11), (24, 13)]), width=1)
        elif i == 3:  # LAUNCHERS: three tubes on a tilted rack
            for k in range(3):
                pencil(d, P([(6, 22 - 5 * k), (30, 12 - 5 * k), (32, 17 - 5 * k), (8, 27 - 5 * k), (6, 22 - 5 * k)]), width=1)
            pencil(d, P([(14, 26), (12, 33), (26, 33), (22, 20)]))
        elif i == 4:  # GUNS: turret + long barrel
            pencil(d, P([(6, 30), (8, 22), (20, 20), (24, 30), (6, 30)]))
            pencil(d, P([(20, 22), (36, 14)]), width=2)
            pencil(d, P([(34, 12), (37, 17)]), width=1)
        elif i == 5:  # VEHICLES: helicopter
            pencil(d, P([(8, 20), (12, 15), (24, 15), (27, 20), (24, 24), (10, 24), (8, 20)]))
            pencil(d, P([(27, 19), (36, 17), (37, 13)]))
            pencil(d, P([(4, 11), (32, 9)]))
            pencil(d, P([(18, 15), (18, 10)]), width=1)
            pencil(d, P([(11, 28), (25, 28)]), width=1)
        elif i == 6:  # SHIPYARD: crane over a hull
            pencil(d, P([(4, 26), (34, 26), (30, 32), (8, 32), (4, 26)]))
            pencil(d, P([(10, 26), (10, 6), (32, 10)]))
            pencil(d, P([(28, 10), (28, 20)]), width=1)
            pencil(d, P([(26, 20), (30, 20), (28, 23), (26, 20)]), width=1)
        elif i == 7:  # ARMOR: shield
            pencil(d, P([(10, 6), (30, 6), (30, 18), (20, 32), (10, 18), (10, 6)]))
            pencil(d, P([(20, 9), (20, 28)]), width=1, alpha=150)
            pencil(d, P([(13, 15), (27, 15)]), width=1, alpha=150)
        elif i == 8:  # INFANTRY: helmet
            pencil(d, P(arc(20, 22, 12, 180, 360)))
            pencil(d, P([(6, 22), (34, 22), (34, 25), (6, 25), (6, 22)]), width=1)
            pencil(d, P([(14, 25), (14, 31), (26, 31), (26, 25)]), width=1, alpha=140)
        elif i == 9:  # DECOR: house + bricks
            pencil(d, P([(6, 16), (20, 4), (34, 16)]))
            pencil(d, P([(9, 15), (9, 32), (31, 32), (31, 15)]))
            for yy in (20, 25):
                pencil(d, P([(10, yy), (30, yy)]), width=1, alpha=120)
            pencil(d, P([(17, 32), (17, 25), (23, 25), (23, 32)]), width=1)
        elif i == 10:  # OTHER: question mark in a box
            pencil(d, P([(8, 6), (32, 6), (32, 30), (8, 30), (8, 6)]), width=1)
            pencil(d, P(arc(20, 13, 5, 180, 405, 10) + [(20, 22)]))
            pencil(d, P([(20, 25), (20, 27)]))
        else:  # red check mark for the selected sheet
            pencil(d, P([(8, 18), (16, 28), (34, 6)]), width=3, alpha=230, color=RED, jitter=0.8)
    return im


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    paper().save(OUT / "paper.png")
    sketches().save(OUT / "sketches.png")
    print("wrote", OUT / "paper.png", OUT / "sketches.png")


if __name__ == "__main__":
    main()
