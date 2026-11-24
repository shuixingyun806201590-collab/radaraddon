"""Truth check summary (FmTest -Dfm.scplan=truth): python3 truthtable.py <run dir>...
Per group of lines (TRUTH: a grid about the player; SLOPE: from the highest peak near, down four ways; STONE: bare stone tops):
agreement over six kinds (snow, ice, sand, stone, green, water; ice on its own, 11-24), real -> drawn counts, the disagreeing points by biome; STONE lists every point (block, biome, real
slope, drawn kind and material, the vertex's base colour); the VIEWBIOMES line."""
import collections, os, re, sys
P = re.compile(r'(TRUTH|SLOPE|STONE) (-?\d+) (-?\d+) top (-?\d+) (\S+) -> (\w+) \| drawn (\w+) \((\w+), height (-?\d+), steep (\d+)(?:, base rgb ([\d,]+))?(?:, via (\S+))?(?:, near (\S+))?\) \| (\S+)(?: \| real slope (\d+))?')
for d in sys.argv[1:]:
    log = open(os.path.join(d, 'fm.log')).read().splitlines()
    print('== %s' % os.path.basename(d.rstrip('/')))
    for l in log:
        if l.startswith('PEAK') or l.startswith('STONES'): print('  ' + l)
    rows = [m for m in (P.match(l) for l in log) if m]
    # the screenshot colour at each SLOPE / STONE point (the peak shot straight down, render distance 2: 'mesh' past 40 blocks)
    shot = {}
    ps = next((re.match(r'PEAKSHOT (\S+)', l) for l in log if l.startswith('PEAKSHOT')), None)
    if ps and os.path.exists(os.path.join(d, ps.group(1))):
        from PIL import Image
        im = Image.open(os.path.join(d, ps.group(1))).convert('RGB'); px = im.load(); w, h = im.size
        for l in log:
            m = re.match(r'SHOTPT (-?\d+) (-?\d+) (-?[\d.]+) (-?[\d.]+) within (\w+)', l)
            if not m: continue
            sx, sy = int(float(m.group(3))), int(float(m.group(4)))
            if 1 <= sx < w - 1 and 1 <= sy < h - 1:
                c = [sum(px[sx + i, sy + j][k] for i in (-1, 0, 1) for j in (-1, 0, 1)) // 9 for k in range(3)]
                shot[(m.group(1), m.group(2))] = '%d,%d,%d (%s)' % (c[0], c[1], c[2], m.group(5))
    for tag in ('TRUTH', 'SLOPE', 'STONE'):
        rs = [r for r in rows if r.group(1) == tag]
        if not rs: continue
        ice = lambda r: r.group(5) in ('ice', 'packed_ice', 'blue_ice', 'frosted_ice')
        ok = lambda r: r.group(6) == r.group(7)
        n = len(rs); strict = sum(ok(r) for r in rs)
        print('%s: %d points; agree %d (%.0f%%)' % (tag, n, strict, 100 * strict / n))
        print('  real -> drawn: ' + ', '.join('%s->%s %d' % (a, b, c) for (a, b), c in sorted(collections.Counter((('ice' if ice(r) else r.group(6)), r.group(7)) for r in rs).items())))
        for k, c in collections.Counter('%s: real %s (%s), drawn %s (%s)' % (r.group(14), r.group(6), r.group(5), r.group(7), r.group(8)) for r in rs if not ok(r)).most_common():
            print('  not agreeing %d x %s' % (c, k))
        if tag == 'SLOPE':
            print('  by height (real top): ' + ' '.join('%s:%s/%s' % (r.group(4), r.group(6)[:2], r.group(7)[:2]) for r in sorted(rs, key=lambda r: -int(r.group(4)))))
        if tag in ('STONE', 'SLOPE'):
            print('  | x z | top | block | biome | real slope | drawn | material (via) | near() | base rgb | shot rgb |')
            for r in rs: print('  | %s %s | %s | %s | %s | %s | %s | %s (%s) | %s | %s | %s |' % (r.group(2), r.group(3), r.group(4), r.group(5), r.group(14), r.group(15), r.group(7), r.group(8), r.group(12), r.group(13), r.group(11), shot.get((r.group(2), r.group(3)), '-')))
    vb = next((l for l in log if l.startswith('VIEWBIOMES')), None)
    if vb: print('  ' + vb.strip()[:1500])
