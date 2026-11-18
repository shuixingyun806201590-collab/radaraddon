#!/usr/bin/env python3
"""CTAB-1 r7 art: the yellow file papers of the creative-tab category picker. Original procedural art, no references.

  python tools/ai/build_ctab_paper_assets.py

Writes (deterministic, fixed seed):
  textures/gui/ctab/folder.png    300x264 three manila file folders at 2x (each 150x44 GUI px, 10 px tab on top),
                                          tab at three positions (rows 0..2) so a pile looks like a real file drawer
  textures/gui/ctab/doc.png       200x84  a pale document (a section = sub-page of a category) at 2x (100x42 GUI px):
                                          header band for the section name, paperclip, photo frame, typed lines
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

INK = (70, 72, 86)
RED = (178, 40, 32)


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


FOLDER = (228, 202, 140)
FOLDER_DARK = (186, 154, 96)


def grain(im, amount=6, seed_mod=53):
    px = im.load()
    w, h = im.size
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            n = RNG.randint(-amount, amount) - (5 if (x * 7 + y * 13) % seed_mod == 0 else 0)
            px[x, y] = (max(0, min(255, r + n)), max(0, min(255, g + n)), max(0, min(255, b + n // 2)), a)


def folder():
    fw, fh, tab_h, tab_w = 300, 88, 20, 92
    im = Image.new("RGBA", (fw, fh * 3), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for v in range(3):
        oy = v * fh
        tx = 8 + v * 28
        # tab with rounded top corners
        d.rounded_rectangle((tx, oy, tx + tab_w, oy + tab_h + 6), radius=6, fill=FOLDER + (255,), outline=FOLDER_DARK + (255,), width=2)
        # body
        d.rectangle((0, oy + tab_h, fw - 1, oy + fh - 1), fill=FOLDER + (255,), outline=FOLDER_DARK + (255,), width=2)
        # cover the body's top outline under the tab so tab and body are one piece
        d.rectangle((tx + 2, oy + tab_h - 1, tx + tab_w - 2, oy + tab_h + 3), fill=FOLDER + (255,))
        # crease line, a printed form block and a string-tie disc on the visible (left) part
        d.line((4, oy + tab_h + 8, fw - 4, oy + tab_h + 8), fill=FOLDER_DARK + (110,), width=1)
        d.rectangle((10, oy + tab_h + 14, 120, oy + fh - 10), outline=(120, 90, 50, 150), width=1)
        # underlines for the two typed rows the game prints into the block (file number, item count)
        for yy in (oy + tab_h + 31, oy + tab_h + 47):
            d.line((14, yy, 116, yy), fill=(120, 90, 50, 90), width=1)
        d.ellipse((128, oy + tab_h + 18, 142, oy + tab_h + 32), outline=FOLDER_DARK + (220,), width=2)
        d.line((135, oy + tab_h + 32, 150, oy + fh - 8), fill=(110, 70, 40, 200), width=1)
        # worn darker bottom edge
        d.rectangle((2, oy + fh - 5, fw - 3, oy + fh - 3), fill=FOLDER_DARK + (90,))
    grain(im, 6)
    return im


def doc():
    """A pale document sheet: blank header band on top (the game writes the section name there), clip top-right,
    photo frame for the sketch, light typed lines."""
    w, h = 200, 84
    im = Image.new("RGBA", (w, h), (251, 249, 242, 255))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, w - 1, h - 1), outline=(214, 208, 192, 255), width=2)
    d.line((4, 22, w - 5, 22), fill=(205, 196, 176, 255), width=1)       # under the header band
    d.rectangle((8, 28, 52, 74), fill=(244, 239, 224, 255), outline=(196, 188, 170, 255), width=2)
    d.rounded_rectangle((w - 30, 2, w - 22, 26), radius=4, outline=(150, 154, 162, 255), width=2)
    d.rounded_rectangle((w - 28, 6, w - 23, 22), radius=3, outline=(178, 182, 188, 255), width=1)
    for yy in range(32, h - 8, 8):
        x1 = w - 10 - RNG.randint(0, 40)
        for xx in range(62, x1, 6):
            if RNG.random() < 0.85:
                d.line((xx, yy, xx + RNG.randint(2, 4), yy), fill=(120, 120, 132, 120), width=2)
    grain(im, 3)
    return im


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    sketches().save(OUT / "sketches.png")
    folder().save(OUT / "folder.png")
    doc().save(OUT / "doc.png")
    print("wrote", OUT)


if __name__ == "__main__":
    main()
