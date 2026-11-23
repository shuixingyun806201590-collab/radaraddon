#!/usr/bin/env python3
"""Render ETRender .bin (heights + biomes) in the same style as the v4 prototype, and build the 3-way comparison."""
import os, struct, sys
import numpy as np
from scipy import ndimage
from PIL import Image, ImageDraw, ImageFont

FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
D = os.environ.get('TERR2_WORK', '.')          # work dir: guide.bin, rivpts.bin, profile.json, *.bin samples
SEED = os.environ.get('TERR2_SEED', '12345')
COL = {'plains': (150, 188, 104), 'forest': (60, 112, 56), 'taiga': (66, 98, 80), 'steppe': (200, 186, 118), 'desert': (226, 204, 148),
       'mountain': (140, 128, 114), 'snowcap': (242, 245, 248), 'snowplain': (214, 222, 214), 'marsh': (96, 136, 100), 'beach': (226, 212, 160),
       'mushroom': (190, 90, 190)}
RIVER = (36, 116, 228)
_poly = [tuple(map(float, q.split(','))) for q in open(f'{D}/poly{SEED}.txt').read().strip().strip(';').split(';')]
xs = [q[0] for q in _poly]; zs = [q[1] for q in _poly]

def cls(n):
    if 'river' in n: return 'river'
    if 'ocean' in n: return 'sea'
    if n in ('plains', 'sunflower_plains', 'meadow', 'cherry_grove'): return 'plains'
    if 'swamp' in n: return 'marsh'
    if 'beach' in n or n == 'stony_shore': return 'beach' if n != 'stony_shore' else 'mountain'
    if 'savanna' in n: return 'steppe'
    if 'desert' in n or 'badlands' in n: return 'desert'
    if n in ('snowy_slopes', 'frozen_peaks', 'jagged_peaks', 'ice_spikes'): return 'snowcap'
    if 'peaks' in n or 'windswept' in n or 'slopes' in n: return 'mountain'
    if n in ('snowy_plains',): return 'snowplain'
    if 'taiga' in n or n == 'grove': return 'taiga'
    if 'forest' in n or 'jungle' in n or 'bamboo' in n: return 'forest'
    if n == 'mushroom_fields': return 'mushroom'
    return 'plains'

def load(p):
    b = open(p, 'rb').read()
    nx, nz, x0, z0, g = struct.unpack('>5i', b[:20]); o = 20
    h = np.frombuffer(b[o:o + 2 * nx * nz], '>i2').astype(float).reshape(nx, nz).T; o += 2 * nx * nz
    bi = np.frombuffer(b[o:o + nx * nz], 'u1').reshape(nx, nz).T; o += nx * nz
    n = struct.unpack('>i', b[o:o + 4])[0]; o += 4; names = []
    for _ in range(n):
        l = struct.unpack('>H', b[o:o + 2])[0]; names.append(b[o + 2:o + 2 + l].decode()); o += 2 + l
    return h, bi, names, x0, z0, g

def render(p, title):
    h, bi, names, x0, z0, g = load(p)
    C = np.array([cls(n) for n in names], object)[bi]
    water = (h < 62)
    sea = water & (C == 'sea') | (C == 'sea')
    gz, gx = np.gradient(h, g)
    shade = np.clip(0.8 + 2.2 * (-gx * 0.6 - gz * 0.8), 0.45, 1.25)
    img = np.zeros(h.shape + (3,), float)
    for k, c in COL.items(): img[C == k] = c
    img *= shade[..., None]
    dep = np.clip(62 - h, 0, 60)
    seac = np.stack([np.interp(dep, [0, 15, 45], [70, 30, 14]), np.interp(dep, [0, 15, 45], [132, 80, 40]), np.interp(dep, [0, 15, 45], [192, 150, 96])], -1)
    img[sea] = seac[sea]
    img[(C == 'river') | (water & ~sea)] = RIVER
    im = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    d = ImageDraw.Draw(im)
    bd = [((x - x0) / g, (z - z0) / g) for x, z in zip(xs, zs)]
    d.line(bd + [bd[0]], fill=(230, 50, 50), width=2)
    land = ~sea
    stats = {k: round((C[land & (C == k)]).size / max(1, land.sum()) * 100, 1) for k in ['plains', 'forest', 'taiga', 'steppe', 'desert', 'mountain', 'snowcap', 'snowplain', 'marsh', 'river']}
    hl = h[land]
    print(title, 'land', round(land.mean() * 100), '% ; height p50/p90/max', np.percentile(hl, 50), np.percentile(hl, 90), hl.max(), stats)
    return im, stats, hl

if __name__ == '__main__':
    # python3 render_bin.py sample.bin [title]  ->  sample.png
    im, st, hl = render(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else sys.argv[1])
    im.save(sys.argv[1].rsplit('.', 1)[0] + '.png')
