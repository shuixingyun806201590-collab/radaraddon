#!/usr/bin/env python3
"""Writes rotterdam.bin templates as block lists for mc_render.py: one template, or a row of them side by side on a street."""
import gzip, struct, sys

def load(path='src/main/resources/radaraddon/city/rotterdam.bin'):
    d = gzip.open(path).read()
    i = 8
    def rd(fmt):
        nonlocal i
        v = struct.unpack_from(fmt, d, i); i += struct.calcsize(fmt); return v
    def utf():
        nonlocal i
        n, = rd('>H'); s = d[i:i + n].decode(); i += n; return s
    pal = [utf() for _ in range(rd('>i')[0])]
    ts = []
    for _ in range(rd('>i')[0]):
        name, kind = utf(), utf()
        terrace, = rd('>b')
        w, dd, h, dx, dy, dz = rd('>6h')
        n, = rd('>i')
        cells = rd('>%dh' % (4 * n))
        ts.append(dict(name=name, kind=kind, terrace=terrace, w=w, d=dd, h=h, door=(dx, dy, dz), cells=cells))
    return pal, ts

if __name__ == '__main__':
    pal, ts = load()
    out = sys.argv[1]
    pick = sys.argv[2:] or ['0']
    x0 = 0
    with gzip.open(out, 'wt') as f:
        for p in pick:
            t = ts[int(p)]
            for k in range(0, len(t['cells']), 4):
                x, y, z, s = t['cells'][k:k + 4]
                f.write('%d %d %d %s\n' % (x0 + x, y, z, pal[s]))
            for x in range(t['w']):
                for z in range(-4, 0):
                    f.write('%d -1 %d minecraft:%s\n' % (x0 + x, z, 'stone_bricks' if z < -1 else 'smooth_stone'))
            x0 += t['w']
    for p in pick:
        t = ts[int(p)]; print(p, t['name'], t['kind'], t['w'], t['d'], t['h'])
