#!/usr/bin/env python3
"""CREW-P1: paints the crew seat's own 16x16 block textures (models/block/crew_seat.json):
crew_seat_frame (olive-drab painted steel, rivets, worn edges), crew_seat_pad (dark quilted leather) and the role markers
crew_seat_mark_{driver,gunner,commander} (green / red / blue). Deterministic. Usage:
    python tools/ai/crew/gen_crew_seat_textures.py [out_dir]
default out_dir: src/main/resources/assets/radaraddon/textures/block
"""
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
OUT = os.path.join(ROOT, "src/main/resources/assets/radaraddon/textures/block")


def hexc(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def shade(c, d):
    return tuple(max(0, min(255, v + d)) for v in c) + (255,)


def frame(rnd):
    im = Image.new("RGBA", (16, 16))
    p = im.load()
    base, metal = hexc("#555a3a"), hexc("#7c7d74")
    for y in range(16):
        for x in range(16):
            p[x, y] = shade(base, rnd.randint(-6, 6))
    for i in range(16):                       # edge highlight / shadow
        p[i, 0] = shade(base, 18); p[0, i] = shade(base, 12)
        p[i, 15] = shade(base, -22); p[15, i] = shade(base, -16)
    for (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):   # rivets
        p[x, y] = shade(base, 30); p[x + 1, y + 1] = shade(base, -25)
    for _ in range(7):                        # chipped paint showing steel
        x, y = rnd.randint(1, 14), rnd.randint(1, 14)
        p[x, y] = shade(metal, rnd.randint(-8, 8))
    return im


def pad(rnd):
    im = Image.new("RGBA", (16, 16))
    p = im.load()
    base = hexc("#3a3129")
    for y in range(16):
        for x in range(16):
            p[x, y] = shade(base, rnd.randint(-5, 5))
    for y in (0, 5, 10, 15):                  # quilting seams
        for x in range(16):
            p[x, y] = shade(base, -16)
    for y in (1, 6, 11):                      # puff highlight under each seam
        for x in range(1, 15):
            p[x, y] = shade(base, 12 + rnd.randint(-3, 3))
    for y in range(16):
        p[0, y] = shade(base, -12); p[15, y] = shade(base, -12)
    return im


def mark(rnd, colour):
    im = Image.new("RGBA", (16, 16))
    p = im.load()
    base = hexc(colour)
    for y in range(16):
        for x in range(16):
            edge = x in (0, 15) or y in (0, 15)
            p[x, y] = shade(base, -30 if edge else rnd.randint(-7, 7))
    for x in range(1, 15):
        p[x, 1] = shade(base, 20)
    return im


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else OUT
    os.makedirs(out, exist_ok=True)
    rnd = random.Random(1117)
    images = {"crew_seat_frame": frame(rnd), "crew_seat_pad": pad(rnd),
              "crew_seat_mark_driver": mark(rnd, "#3d8a36"), "crew_seat_mark_gunner": mark(rnd, "#a3332b"),
              "crew_seat_mark_commander": mark(rnd, "#2e55a3")}
    for name, im in images.items():
        im.save(os.path.join(out, name + ".png"))
        print("wrote", name)
