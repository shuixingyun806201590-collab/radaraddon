#!/usr/bin/env python3
"""A map of fm_bgrid.txt (biome classes, shaded by ground) with view windows marked.
Usage: bgridmap.py fm_bgrid.txt out.png cx,cz[,label] ...   (window: x cx..cx+3072, z cz-1280..cz+1280)"""
import sys
from PIL import Image, ImageDraw

COL = [
    (lambda b: b.startswith(('frozen', 'deep_frozen')), (200, 225, 245)),
    (lambda b: b.endswith('ocean'), (40, 80, 150)),
    (lambda b: b in ('river',), (70, 140, 230)),
    (lambda b: b.startswith('frozen_river'), (170, 210, 240)),
    (lambda b: b.startswith('snowy') or b in ('grove', 'ice_spikes', 'jagged_peaks', 'frozen_peaks'), (245, 245, 250)),
    (lambda b: b in ('beach', 'desert') or 'badlands' in b, (225, 205, 140)),
    (lambda b: b in ('stony_shore', 'stony_peaks') or b.startswith('windswept'), (140, 140, 135)),
    (lambda b: b in ('plains', 'sunflower_plains', 'meadow'), (140, 200, 90)),
    (lambda b: 'forest' in b, (40, 120, 50)),
    (lambda b: b == 'cherry_grove', (240, 160, 200)),
    (lambda b: 'taiga' in b, (60, 100, 80)),
    (lambda b: 'savanna' in b, (180, 175, 90)),
    (lambda b: 'jungle' in b or 'swamp' in b, (60, 150, 40)),
]
g = {}
for line in open(sys.argv[1]):
    p = line.split()
    if len(p) == 4:
        g[(int(p[0]), int(p[1]))] = (int(p[2]), p[3])
xs = sorted({k[0] for k in g})
n, st, x0 = len(xs), xs[1] - xs[0], xs[0]
S = 4
im = Image.new('RGB', (n * S, n * S + 40), (255, 255, 255))
d = ImageDraw.Draw(im)
for (x, z), (h, b) in g.items():
    c = next((c for f, c in COL if f(b)), (120, 120, 120))
    k = max(.6, min(1.3, .8 + (h - 63) / 250))
    c = tuple(min(255, int(v * k)) for v in c)
    i, j = (x - x0) // st, (z - x0) // st
    d.rectangle((i * S, j * S, i * S + S - 1, j * S + S - 1), fill=c)
for a in sys.argv[3:]:
    p = a.split(',')
    cx, cz = int(p[0]), int(p[1])
    i, j = (cx - x0) // st * S, (cz - x0) // st * S
    d.rectangle((i, j - 1280 // st * S, i + 3072 // st * S, j + 1280 // st * S), outline=(255, 0, 0), width=2)
    d.ellipse((i - 4, j - 4, i + 4, j + 4), fill=(255, 0, 0))
    if len(p) > 2:
        d.text((i + 6, j - 1280 // st * S + 4), p[2], fill=(255, 0, 0))
d.text((4, n * S + 4), 'x right z down %d..%d /%d; red: camera looking +x, 3x2.5 km view' % (x0, xs[-1], st), fill=(0, 0, 0))
im.save(sys.argv[2], optimize=True)
