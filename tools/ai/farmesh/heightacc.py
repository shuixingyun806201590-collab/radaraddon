#!/usr/bin/env python3
"""Height accuracy (FmTest heightacc: HACC lines): errors against the generator's OCEAN_FLOOR_WG top, mean / p95 of |error| /
largest, by place (snow, coast, mountain) and tier, for the mesh (at the column), the server sample (at its cell middle) and,
in loaded chunks, the mesh against the real top (MOTION_BLOCKING_NO_LEAVES - 1); the status's tile times.
Usage: heightacc.py <run dir>...   (target: p95 of |error| <= 2)"""
import os, re, sys
from collections import defaultdict

L = re.compile(r'HACC (\w+) (-?\d+) (-?\d+) t(\d+) cell (\d+)(?: frac ([\d.]+) ([\d.]+) slope (\d+))? mesh ([\d.-]+) sample (-?\d+) at (-?\d+) (-?\d+) gen (-?\d+) gen_mid (-?\d+) real (\S+) sea (\d+)')


def stats(v):
    if not v: return '-'
    a = sorted(abs(x) for x in v)
    return 'n %4d mean %+5.1f |mean| %4.1f p95 %4.1f max %5.1f' % (len(v), sum(v) / len(v), sum(a) / len(a), a[min(len(a) - 1, int(0.95 * len(a)))], a[-1])


for d in sys.argv[1:]:
    txt = open(os.path.join(d, 'out.txt'), errors='replace').read()
    rows = L.findall(txt)
    print('== %s: %d columns' % (os.path.basename(d.rstrip('/')), len(rows)))
    g = defaultdict(lambda: defaultdict(list))
    for lab, x, z, t, cell, fu, fv, slope, mesh, samp, mx, mz, gen, gm, real, sea in rows:
        for k in ('all', lab, '%s t%s' % (lab, t), 'all t%s' % t):
            g[k]['mesh-gen'].append(float(mesh) - int(gen))
            g[k]['sample-gen_mid'].append(int(samp) - int(gm))
            # (ChunkAccess.getHeight is the top block itself; NO_LEAVES counts water, so columns under the sea are left out)
            if real != '-' and int(gen) >= int(sea) - 1: g[k]['mesh-real'].append(float(mesh) - int(real))
        # (Fable 11-24) t0 by where the column is: at a cell's middle (the sample, within a block) or elsewhere; and by the
        # slope (the largest generator top difference to the columns 8 blocks off): < 2, 2..8, > 8
        if fu and t == '0':
            c = int(cell)
            mid = abs(float(fu) - 0.5) * c <= 1 and abs(float(fv) - 0.5) * c <= 1
            sl = int(slope)
            band = 'slope <2' if sl < 2 else 'slope 2..8' if sl <= 8 else 'slope >8'
            for k in ('t0 ' + ('at the middle' if mid else 'elsewhere'), 't0 ' + band, 't0 %s, %s' % ('middle' if mid else 'elsewhere', band)):
                g['split ' + k]['mesh-gen'].append(float(mesh) - int(gen))
                if real != '-' and int(gen) >= int(sea) - 1: g['split ' + k]['mesh-real'].append(float(mesh) - int(real))
    for k in sorted(g, key=lambda k: (k.split()[0] != 'all', k)):
        print('  %-14s' % k)
        for m in ('mesh-gen', 'sample-gen_mid', 'mesh-real'):
            if g[k][m]: print('      %-15s %s' % (m, stats(g[k][m])))
    srv = re.findall(r'SERVER .*', txt)
    if srv:
        for part in srv[-1].split(';'):
            if re.search(r'tiles worked out|CPU|column', part): print('  ' + part.strip()[:300])
