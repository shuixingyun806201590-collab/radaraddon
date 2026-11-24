#!/usr/bin/env python3
"""Server throughput pass 2 (FmTest srvhacc: HCOAST and HACC lines). Per place and tier, from the 16-block grid within 1024:
land area ratio = mesh land / generator land (land: height >= sea level; gate 0.95..1.05), and the coast shift: from each
generator coast point (land with a water 4-neighbour on the grid) the distance to the nearest mesh coast point of that tier,
median / p95 in blocks and in the tier's cells (gates: median <= half a cell, p95 <= one cell). From the HACC lines (the finest
tile at each column): t0 |mesh - generator| p95 (gate <= 2), columns with slope > 8 apart. Usage: srvhacc.py run_dir ..."""
import os, re, sys
from collections import defaultdict
import numpy as np

HC = re.compile(r'HCOAST (\S+) (-?\d+) (-?\d+) gen (-?\d+) sea (\d+)((?: t\d+:\d+:[\d.-]+)*)')
HA = re.compile(r'HACC (\w+) (-?\d+) (-?\d+) t(\d+) cell (\d+) frac [\d.]+ [\d.]+ slope (\d+) mesh ([\d.-]+) sample (-?\d+) at (-?\d+) (-?\d+) gen (-?\d+)')


def pct(a, q):
    a = sorted(a)
    return a[min(len(a) - 1, int(q * len(a)))] if a else float('nan')


for d in sys.argv[1:]:
    tag = os.path.basename(d.rstrip('/'))
    txt = open(os.path.join(d, 'fm.log'), errors='replace').read()
    places = defaultdict(dict)
    for m in HC.finditer(txt):
        lab, x, z, g, sea = m.group(1), int(m.group(2)), int(m.group(3)), int(m.group(4)), int(m.group(5))
        tiers = {int(t): (int(c), float(h)) for t, c, h in re.findall(r't(\d+):(\d+):([\d.-]+)', m.group(6))}
        places[lab][(x, z)] = (g, sea, tiers)
    print('== %s' % tag)
    print('| place | tier | cell | columns | land area mesh / gen | coast points | shift median (cells) | shift p95 (cells) | verdict |')
    print('|---|---|---|---|---|---|---|---|---|')
    for lab, cols in places.items():
        xs = sorted({k[0] for k in cols}); zs = sorted({k[1] for k in cols})
        xi = {x: i for i, x in enumerate(xs)}; zi = {z: i for i, z in enumerate(zs)}
        sea = next(iter(cols.values()))[1]
        G = np.zeros((len(xs), len(zs)), bool)
        for (x, z), (g, _, _) in cols.items(): G[xi[x], zi[z]] = g >= sea
        alltiers = sorted({t for v in cols.values() for t in v[2]})

        def coast(M, have):
            pts = []
            for i in range(M.shape[0]):
                for j in range(M.shape[1]):
                    if not have[i, j] or not M[i, j]: continue
                    for a, b in ((i + 1, j), (i - 1, j), (i, j + 1), (i, j - 1)):
                        if 0 <= a < M.shape[0] and 0 <= b < M.shape[1] and have[a, b] and not M[a, b]:
                            pts.append((xs[i], zs[j])); break
            return np.array(pts, float).reshape(-1, 2)
        for t in alltiers:
            have = np.zeros_like(G); Mt = np.zeros_like(G); cell = 0
            for (x, z), (g, _, tiers) in cols.items():
                if t in tiers:
                    have[xi[x], zi[z]] = True; Mt[xi[x], zi[z]] = tiers[t][1] >= sea; cell = tiers[t][0]
            n = int(have.sum())
            if n < 50: continue
            gl, ml = int((G & have).sum()), int((Mt & have).sum())
            ratio = ml / gl if gl else float('nan')
            gc, mc = coast(G, have), coast(Mt, have)
            if len(gc) and len(mc):
                dist = np.sqrt(((gc[:, None, :] - mc[None, :, :]) ** 2).sum(2)).min(1)
                med, p95 = float(np.median(dist)), pct(list(dist), 0.95)
            else:
                med = p95 = float('nan')
            ok = (0.95 <= ratio <= 1.05 if gl else True) and (not len(gc) or (med <= cell / 2 and p95 <= cell))
            print('| %s | t%d | %d | %d | %d / %d = %.3f | %d | %.0f (%.2f) | %.0f (%.2f) | %s |' % (lab, t, cell, n, ml, gl, ratio, len(gc), med, med / cell if cell else 0, p95, p95 / cell if cell else 0, 'pass' if ok else 'FAIL'))
    print('note: the grid is 16 blocks; a shift under ~16 is below its resolution (t0-t1 cells 8-16 m).')
    err = defaultdict(list)
    for m in HA.finditer(txt):
        lab, t, slope, mesh, gen = m.group(1), int(m.group(4)), int(m.group(6)), float(m.group(7)), int(m.group(11))
        if t != 0 or lab.endswith('_near'): continue
        err[(lab, slope > 8)].append(abs(mesh - gen))
    print('| place | t0 columns slope <= 8: n, p95 abs error (gate <= 2) | slope > 8: n, p95 |')
    print('|---|---|---|')
    for lab in sorted({k[0] for k in err}):
        a, b = err.get((lab, False), []), err.get((lab, True), [])
        print('| %s | %d, %.1f %s | %d, %.1f |' % (lab, len(a), pct(a, 0.95), 'pass' if a and pct(a, 0.95) <= 2 else 'FAIL', len(b), pct(b, 0.95)))
