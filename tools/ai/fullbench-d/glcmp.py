"""台架D: compare /stagemark glstate CSVs (mesh on vs off) at AFTER_LEVEL/last and the next frame's AFTER_SKY/first (4-glstate/CRITERIA.md)."""
import sys, csv, collections
def load(p):
    rows = list(csv.reader(open(p)))[1:]
    out = collections.OrderedDict()
    frames = sorted({int(r[0]) for r in rows})
    for r in rows:
        f, st, pr, s = int(r[0]), r[1], r[2], ','.join(r[3:])
        kv = dict(x.split('=', 1) for x in s.split())
        if st.endswith('after_level') and pr == 'last': out[('level_last', f)] = kv
        if st.endswith('after_sky') and pr == 'first': out[('sky_first', f)] = kv
    # next frame's sky_first pairs with this frame's level_last
    pts = []
    for f in frames:
        if ('level_last', f) in out: pts.append(('AFTER_LEVEL/last f%d' % f, out[('level_last', f)]))
        if ('sky_first', f + 1) in out: pts.append(('next AFTER_SKY/first f%d' % (f + 1), out[('sky_first', f + 1)]))
    return pts, rows
on, ron = load(sys.argv[1]); off, roff = load(sys.argv[2])
errs = [r for r in ron + roff if 'err=0x0' not in ','.join(r[3:])]
print('rows on/off', len(ron), len(roff), '| rows with glError != 0:', len(errs))
for e in errs[:5]: print('  ERR', e[:3], [x for x in ','.join(e[3:]).split() if x.startswith('err')])
def vary(pts, kind):
    vals = [kv for n, kv in pts if n.startswith(kind)]
    return {k for k in vals[0] if len({v.get(k) for v in vals}) > 1} if vals else set()
for kind in ('AFTER_LEVEL/last', 'next AFTER_SKY/first'):
    a = [kv for n, kv in on if n.startswith(kind)]; b = [kv for n, kv in off if n.startswith(kind)]
    vv = vary(on, kind) | vary(off, kind)
    print('==', kind, 'samples on/off', len(a), len(b), '| varies within a state:', sorted(vv) or '-')
    if not a or not b: continue
    keys = sorted(set(a[0]) | set(b[0]))
    diffs = [(k, sorted({x.get(k) for x in a}), sorted({x.get(k) for x in b})) for k in keys if k not in vv and {x.get(k) for x in a} != {x.get(k) for x in b}]
    print('   on/off differences:', diffs or 'none')
    print('   on  sample:', ' '.join('%s=%s' % (k, a[0][k]) for k in keys))
