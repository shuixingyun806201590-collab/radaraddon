#!/usr/bin/env python3
"""Temperate camera places from FmTest's fm_bgrid.txt (x z ground biome, every 128 blocks).

The view is what the bench camera sees: from (cx, cz) looking +x, the window
x in [cx, cx + 3072], z in [cz - 1280, cz + 1280]. Wanted: plains, forest,
hills, a river, a coast (beach + unfrozen ocean) and a mountain; nothing snowy.
Usage: bgrid.py fm_bgrid.txt [top]
"""
import sys
from collections import Counter

PLAINS = {'plains', 'sunflower_plains', 'meadow'}
FOREST = {'forest', 'birch_forest', 'old_growth_birch_forest', 'flower_forest', 'dark_forest'}
HILLS = {'windswept_hills', 'windswept_forest', 'windswept_gravelly_hills'}
PEAKS = {'stony_peaks', 'jagged_peaks'}
RIVER = {'river'}
COAST = {'beach', 'stony_shore'}
OCEAN = {'ocean', 'deep_ocean', 'lukewarm_ocean', 'deep_lukewarm_ocean', 'warm_ocean'}
COLD = lambda b: b.startswith('snowy') or b.startswith('frozen') or b.startswith('deep_frozen') or b.startswith('cold') or b.startswith('deep_cold') or b in ('grove', 'ice_spikes', 'jagged_peaks')
HOT = lambda b: b in ('desert', 'badlands', 'eroded_badlands', 'wooded_badlands', 'jungle', 'bamboo_jungle', 'sparse_jungle', 'mangrove_swamp', 'savanna', 'savanna_plateau', 'windswept_savanna')

g = {}
for line in open(sys.argv[1]):
    p = line.split()
    if len(p) == 4:
        g[(int(p[0]), int(p[1]))] = (int(p[2]), p[3])
top = int(sys.argv[2]) if len(sys.argv) > 2 else 5
step = 128
xs = sorted({k[0] for k in g})
res = []
for cx in range(xs[0], xs[-1] - 3072 + 1, 256):
    for cz in range(xs[0] + 1280, xs[-1] - 1280 + 1, 256):
        cells = [g[(x, z)] for x in range(cx, cx + 3073, step) for z in range(cz - 1280, cz + 1281, step) if (x, z) in g]
        if not cells:
            continue
        n = len(cells)
        c = Counter(b for _, b in cells)
        f = lambda s: sum(c[b] for b in s) / n
        cold = sum(v for b, v in c.items() if COLD(b)) / n
        hot = sum(v for b, v in c.items() if HOT(b)) / n
        hi = max(h for h, _ in cells)
        hilly = sum(1 for h, _ in cells if 90 <= h < 140) / n
        ocean = f(OCEAN)
        s = 2 * min(f(PLAINS), .25) / .25 + 2 * min(f(FOREST), .25) / .25
        s += 1.0 if c['river'] >= 3 else c['river'] / 3
        s += 1.0 if f(COAST) > 0 and .08 <= ocean <= .5 else 0
        s += 1.0 if hi >= 150 or f(PEAKS) > 0 else 0
        s += 1.0 if f(HILLS) > .03 or hilly > .08 else 0
        s -= 6 * cold + 2 * hot
        here = g.get((cx, cz), (0, '?'))
        res.append((s, cx, cz, here, hi, c, n, cold, hot))
res.sort(key=lambda r: -r[0])
picked = []
for r in res:
    if all(abs(r[1] - q[1]) > 2500 or abs(r[2] - q[2]) > 2500 for q in picked):
        picked.append(r)
    if len(picked) >= top:
        break
for s, cx, cz, here, hi, c, n, cold, hot in picked:
    comp = ', '.join('%s %.0f%%' % (b, 100 * v / n) for b, v in c.most_common(9))
    print('score %.2f  camera %d %d (ground %d, %s)  view x %d..%d z %d..%d: highest %d, cold %.0f%%, hot %.0f%%, rivers %d cells\n  %s' % (s, cx, cz, here[0], here[1], cx, cx + 3072, cz - 1280, cz + 1280, hi, 100 * cold, 100 * hot, c['river'], comp))
