#!/usr/bin/env python3
"""FmTest profile runs: mesh and server sample against the generator's OCEAN_FLOOR_WG (at the sample's grid point), mean and
largest, overall and by tier; the status's tile time (ms each) and the column cache check. Usage: profilesum.py <run dir>..."""
import os, re, sys
from collections import defaultdict

L = re.compile(r'PROFILE (-?\d+) (-?\d+) real (-?\d+) \((\w+)\) \| mesh ([\d.-]+) \(t(\d+) cell (\d+)\) \| sample (-?\d+) at (-?\d+) (-?\d+) \(generator there (-?\d+)\)')
for d in sys.argv[1:]:
    txt = open(os.path.join(d, 'out.txt'), errors='replace').read()
    rows = [m for m in L.finditer(txt)]
    print('== %s: %d points' % (os.path.basename(d.rstrip('/')), len(rows)))
    by = defaultdict(list)
    for m in rows:
        gen, mesh, samp = int(m.group(11)), float(m.group(5)), int(m.group(8))
        for k in ('all', 't%s' % m.group(6)):
            by[k].append((mesh - gen, samp - gen))
    for k, v in sorted(by.items()):
        md = [a for a, _ in v]; sd = [b for _, b in v]
        print('  %-4s %3d points: mesh - generator mean %+.1f, most below %+.1f, most above %+.1f; sample - generator mean %+.1f, most below %+d, most above %+d'
              % (k, len(v), sum(md) / len(md), min(md), max(md), sum(sd) / len(sd), min(sd), max(sd)))
    srv = re.findall(r'SERVER .*', txt)
    if srv:
        s = srv[-1]
        t = re.search(r'tiles worked out (\d+) \(([\d.]+) ms each', s)
        if t: print('  tiles worked out %s, %s ms each' % (t.group(1), t.group(2)))
        c = re.search(r'[^;]*column[^;]*', s)
        if c: print('  ' + c.group(0).strip())
