#!/usr/bin/env python3
"""A top-down map of a column grid ("x z y block" lines, gz; first line "# name cx cz radius"), as a minimap mod draws it: each
column the average colour of its top block's top texture (grass and leaves tinted), shaded by the step to its north neighbour.
User 11-12 ("现在看地图城市是很明显的规整圆形"). Usage: map_view.py --assets client.jar grid.txt.gz out.png [--circle] [--scale 2]"""
import argparse, gzip, io, zipfile
from PIL import Image, ImageDraw

TINT = {'grass_block': (0x91, 0xBD, 0x59), 'oak_leaves': (0x48, 0xB5, 0x18), 'dark_oak_leaves': (0x48, 0xB5, 0x18), 'jungle_leaves': (0x48, 0xB5, 0x18),
        'acacia_leaves': (0x48, 0xB5, 0x18), 'mangrove_leaves': (0x92, 0xC8, 0x48), 'spruce_leaves': (0x61, 0x99, 0x61), 'birch_leaves': (0x80, 0xA7, 0x55),
        'vine': (0x48, 0xB5, 0x18), 'grass': (0x91, 0xBD, 0x59), 'tall_grass': (0x91, 0xBD, 0x59), 'fern': (0x91, 0xBD, 0x59), 'lily_pad': (0x20, 0x80, 0x30)}
FIXED = {'water': (0x3F, 0x76, 0xE4), 'air': (0, 0, 0)}


class Colours:
    def __init__(self, jars):
        self.z = [zipfile.ZipFile(j) for j in jars]
        self.cache = {}

    def tex(self, name):
        p = 'assets/minecraft/textures/block/%s.png' % name
        for z in self.z:
            try:
                im = Image.open(io.BytesIO(z.read(p))).convert('RGBA')
            except KeyError:
                continue
            im = im.crop((0, 0, im.width, im.width))     # animated strips: the first frame
            px = [c for c in im.getdata() if c[3] > 100]
            if not px:
                return None
            return tuple(sum(c[i] for c in px) // len(px) for i in range(3))
        return None

    def __call__(self, block):
        name = block.split('[')[0].split(':')[-1]
        if name in self.cache:
            return self.cache[name]
        c = FIXED.get(name)
        if c is None:
            base = name
            for suf in ('_stairs', '_slab', '_wall', '_fence_gate', '_fence', '_pressure_plate', '_button', '_trapdoor'):
                if base.endswith(suf):
                    base = base[:-len(suf)]
            cands = [name + '_top', name, base + '_top', base, base + 's', base + '_planks', base.replace('brick', 'bricks'), base + '_block', base.replace('_log', '_log_top'),
                     name + '_stage7', name + '_stage3', name + '_stage_3', 'farmland_moist' if name == 'farmland' else name]
            if base.startswith('waxed_'):
                cands += [base[6:]]
            for cand in cands:
                c = self.tex(cand)
                if c:
                    break
            if c is None:
                c = (128, 128, 128)
            t = TINT.get(name)
            if t:
                c = tuple(c[i] * t[i] // 255 for i in range(3))
        self.cache[name] = c
        return c


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--assets', required=True)
    ap.add_argument('grid')
    ap.add_argument('out')
    ap.add_argument('--circle', action='store_true', help='draw the town radius')
    ap.add_argument('--scale', type=int, default=2)
    a = ap.parse_args()
    col = Colours(a.assets.split(','))
    cells, meta = {}, None
    with gzip.open(a.grid, 'rt', encoding='utf-8') as f:
        for line in f:
            if line.startswith('#'):
                meta = line.split()
                continue
            x, z, y, b = line.split(' ', 3)
            cells[(int(x), int(z))] = (int(y), b.strip())
    xs = [k[0] for k in cells]; zs = [k[1] for k in cells]
    x0, z0, x1, z1 = min(xs), min(zs), max(xs), max(zs)
    s = a.scale
    im = Image.new('RGB', ((x1 - x0 + 1) * s, (z1 - z0 + 1) * s), (24, 24, 28))
    px = im.load()
    for (x, z), (y, b) in cells.items():
        c = col(b)
        n = cells.get((x, z - 1))
        if n and not b.endswith('water'):
            d = y - n[0]
            k = 1.12 if d > 0 else 0.86 if d < 0 else 1.0
            c = tuple(min(255, int(v * k)) for v in c)
        elif b.endswith('water'):
            k = 1.0
        for i in range(s):
            for j in range(s):
                px[(x - x0) * s + i, (z - z0) * s + j] = c
    if a.circle and meta:
        cx, cz, r = int(meta[2]), int(meta[3]), int(meta[4])
        d = ImageDraw.Draw(im)
        d.ellipse([((cx - r) - x0) * s, ((cz - r) - z0) * s, ((cx + r) - x0) * s, ((cz + r) - z0) * s], outline=(255, 60, 60), width=2)
    im.save(a.out)
    print(a.out, im.size)


if __name__ == '__main__':
    main()
