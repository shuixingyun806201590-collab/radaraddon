"""Truth check summary (FmTest -Dfm.scplan=truth): python3 truthtable.py <run dir>...
Per group of lines (TRUTH: a grid about the player; SLOPE: from the highest peak near, down four ways; STONE: bare stone tops):
agreement over six kinds (snow, ice, sand, stone, green, water; ice on its own, 11-24), real -> drawn counts, the disagreeing points by biome; STONE lists every point (block, biome, real
slope, drawn kind and material, the vertex's base colour); the VIEWBIOMES line.
The drawn side (b212151a3 on): the class of the colour in the tier's texture, DhGroundMeshColours.texel (truth included, no
light or air; the water face where the shape is water), classed again here (colour_class): light grey (min >= 185, spread <= 40)
snow (ice on the water face when b > r + 20); blue over red by 25 water (ice when red >= 130); on the water face otherwise water
or ice by red >= 130; grey (spread <= 22) stone; warm light (r >= 160, g >= 130, r >= g > b, b < r - 35) sand; else green.
The kind's class (the older way, without the truth) is kept in the via (kind:...) and its agreement printed after."""
import collections, os, re, sys
P = re.compile(r'(TRUTH|SLOPE|STONE|FAR) (-?\d+) (-?\d+) top (-?\d+) (\S+) -> (\w+) \| drawn (\w+) \((\w+), height (-?\d+), steep (\d+)(?:, base rgb ([\d,]+))?(?:, via (\S+))?(?:, near (\S+))?\) \| (\S+)(?: \| real slope (\d+))?')
def colour_class(rgb, water):
    # (FmTest.colourClass, kept here so that the thresholds can change without a run; 11-24 truth7: the snow colour on the
    # water face, 202,206,211, read as ice at b > r + 8: ice wants b > r + 20, the floes are 206,222,236)
    r, g, b = rgb; mx, mn = max(rgb), min(rgb)
    if mn >= 185 and mx - mn <= 40: return 'ice' if water and b > r + 20 else 'snow'
    if b > r + 25 and b >= g: return 'ice' if r >= 130 else 'water'
    if water: return 'ice' if r >= 130 else 'water'
    if mx - mn <= 22: return 'stone'
    if r >= 160 and g >= 130 and r >= g > b and b < r - 35: return 'sand'
    return 'green'


def reclass(l):
    m = re.search(r'#([0-9a-f]{6})\(kind:(\w+)\)', l)
    if not m: return l
    rgb = tuple(int(m.group(1)[i:i + 2], 16) for i in (0, 2, 4))
    return re.sub(r'\| drawn \w+ \(', '| drawn %s (' % colour_class(rgb, m.group(2) in ('WATER', 'ICE')), l, count=1)


for d in sys.argv[1:]:
    log = open(os.path.join(d, 'fm.log')).read().splitlines()
    print('== %s' % os.path.basename(d.rstrip('/')))
    for l in log:
        if l.startswith('PEAK') or l.startswith('STONES'): print('  ' + l)
    rows = [m for m in (P.match(reclass(l)) for l in log) if m]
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
    CL = {'ICE': 'ice', 'WATER': 'water', 'SNOW': 'snow', 'SAND': 'sand', 'STONE': 'stone', 'TERRACOTTA': 'stone'}
    for tag in ('TRUTH', 'SLOPE', 'STONE', 'FAR'):
        rs = [r for r in rows if r.group(1) == tag]
        if not rs: continue
        ice = lambda r: r.group(5) in ('ice', 'packed_ice', 'blue_ice', 'frosted_ice')
        ok = lambda r: r.group(6) == r.group(7)
        # (Fable 11-24) real ice drawn as water and real water drawn as ice: the floes are laid by a rule, not point for point:
        # out of the agreement, on a line of their own; the mesh too low (real land drawn as water) stays in
        floe = lambda r: {('ice' if ice(r) else r.group(6)), r.group(7)} == {'ice', 'water'}
        fl = [r for r in rs if floe(r)]
        rs = [r for r in rs if not floe(r)]
        n = len(rs); strict = sum(ok(r) for r in rs)
        print('%s: %d points; agree %d (%.0f%%)' % (tag, n, strict, 100 * strict / n))
        print('  floes (real ice drawn as water, real water drawn as ice: laid by rule, cannot match point for point): %d points left out' % len(fl))
        if tag == 'FAR':
            nf = [r for r in rs if r.group(14) not in ('minecraft:frozen_ocean', 'minecraft:deep_frozen_ocean')]
            if nf: print('  without the frozen oceans (frozen_ocean, deep_frozen_ocean): %d points; agree %d (%.0f%%)' % (len(nf), sum(ok(r) for r in nf), 100 * sum(ok(r) for r in nf) / len(nf)))
        kd = [(r, re.search(r'\(kind:(\w+)\)', r.group(12) or '')) for r in rs]
        kd = [(r, CL.get(m.group(1), 'green')) for r, m in kd if m]
        if kd: print('  by colour %d of %d points; the kind instead (no truth) would agree %d (%.0f%%)' % (len(kd), n, sum(r.group(6) == k for r, k in kd), 100 * sum(r.group(6) == k for r, k in kd) / len(kd)))
        if kd:
            # (coordinator 11-24) a disagreement is the rule's class being wrong (the kind already not the real class) or the
            # colour's: the kind right but its colour read as another class (an overlap); and how many the truth put right
            wk = sum(r.group(6) != r.group(7) and r.group(6) != k for r, k in kd)
            ov = sum(r.group(6) != r.group(7) and r.group(6) == k for r, k in kd)
            fx = sum(r.group(6) == r.group(7) and r.group(6) != k for r, k in kd)
            print('  not agreeing by colour: class wrong (the kind not the real class either) %d, colour overlap (the kind right) %d; put right past the kind (the truth) %d' % (wk, ov, fx))
            for c2, k2 in collections.Counter(('overlap: real %s, kind %s, drawn %s' if r.group(6) == k else 'class wrong: real %s, kind %s, drawn %s') % (r.group(6), k, r.group(7)) for r, k in kd if r.group(6) != r.group(7)).most_common(8):
                print('    %d x %s' % (k2, c2))
        print('  real -> drawn: ' + ', '.join('%s->%s %d' % (a, b, c) for (a, b), c in sorted(collections.Counter((('ice' if ice(r) else r.group(6)), r.group(7)) for r in rs).items())))
        for k, c in collections.Counter('%s: real %s (%s), drawn %s (%s)' % (r.group(14), r.group(6), r.group(5), r.group(7), r.group(8)) for r in rs if not ok(r)).most_common():
            print('  not agreeing %d x %s' % (c, k))
        if tag == 'SLOPE':
            print('  by height (real top): ' + ' '.join('%s:%s/%s' % (r.group(4), r.group(6)[:2], r.group(7)[:2]) for r in sorted(rs, key=lambda r: -int(r.group(4)))))
        if tag in ('STONE', 'SLOPE'):
            print('  | x z | top | block | biome | real slope | drawn | material (via) | near() | base rgb | drawn rgb | shot rgb |')
            for r in rs: print('  | %s %s | %s | %s | %s | %s | %s | %s (%s) | %s | %s | %s | %s |' % (r.group(2), r.group(3), r.group(4), r.group(5), r.group(14), r.group(15), r.group(7), r.group(8), r.group(12), r.group(13), r.group(11), (lambda m: ','.join(str(int(m.group(1)[i:i + 2], 16)) for i in (0, 2, 4)) if m else '-')(re.search(r'#([0-9a-f]{6})', r.group(12) or '')), shot.get((r.group(2), r.group(3)), '-')))
    vb = next((l for l in log if l.startswith('VIEWBIOMES')), None)
    if vb: print('  ' + vb.strip()[:1500])
