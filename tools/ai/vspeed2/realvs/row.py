"""One line a run: python3 row.py results/<tag>... (phases 1 = OUT, 3 = BACK; the first 3 s of a leg dropped)."""
import re, sys, statistics as st, os

def num(line, key, d=None):
    m = re.search(r'\b' + re.escape(key) + r' (-?[\d.]+)', line)
    return float(m.group(1)) if m else d

for path in sys.argv[1:]:
    log = os.path.join(path, 'vspeed.log')
    if not os.path.exists(log):
        print(os.path.basename(path), 'NO LOG'); continue
    rows, ph_start, stalls, drops = [], {}, 0, {}
    ph = 0
    for line in open(log, errors='replace'):
        m = re.match(r'phase (\d+) at ([\d.]+)', line)
        if m: ph = int(m.group(1)); ph_start[ph] = float(m.group(2))
        if line.startswith('STALL'): stalls += 1
        if line.startswith('ship0 drop'): drops[ph] = drops.get(ph, 0) + 1
        if not line.startswith('S '): continue
        t = num(line, ' t'); p = num(line, 'ph')
        m = re.search(r' all ([-\d !]+) \|', line)
        speeds, marks = [], 0
        if m:
            for tok in m.group(1).split():
                a, _, b = tok.partition('!')
                speeds.append(float(a)); marks += int(b) if b else 0
        light = re.search(r'light=(\d+)', line); c2 = re.search(r'c2me_no_tick_vd=(\d+)', line)
        held = re.search(r'held back now (\d+) \(ever (\d+), handed back (\d+)\)(?:, of other mods\' view tickets (\d+) \(ever (\d+), handed back (\d+)\))?', line)
        rows.append(dict(t=t, ph=int(p), tps=num(line, 'tps'), mspt=num(line, 'mspt'), mx=num(line, 'max'), holders=num(line, 'holders'), heap=num(line, 'heap', 0),
                         speeds=speeds, marks=marks, light=int(light.group(1)) if light else 0, c2=int(c2.group(1)) if c2 else 0,
                         held=[int(x) if x else 0 for x in held.groups()] if held else [0] * 6, new=num(line, 'new', 0), load=num(line, 'load', 0)))
    out = [os.path.basename(path)]
    for leg, name in ((1, 'OUT'), (3, 'BACK')):
        r = [x for x in rows if x['ph'] == leg and x['t'] - ph_start.get(leg, 0) >= 3]
        if not r: out.append(name + ' -'); continue
        cruise = [x for x in rows if x['ph'] == leg and x['t'] - ph_start.get(leg, 0) >= 9]
        least = min((min(x['speeds']) for x in cruise if x['speeds']), default=0)
        v0 = st.mean(x['speeds'][0] for x in r if x['speeds'])
        ms = sorted(x['mspt'] for x in r)
        out.append('%s v0 %.0f least-of-all %.0f stops %d+%d | tps %.1f min %.1f | mspt %.1f p95 %.1f max %.0f' % (
            name, v0, least, drops.get(leg, 0), sum(x['marks'] for x in r), st.mean(x['tps'] for x in r), min(x['tps'] for x in r), st.mean(ms), ms[int(len(ms) * 0.95) - 1], max(x['mx'] for x in r)))
    if rows:
        fl = [x for x in rows if x['ph'] in (1, 2, 3)]
        out.append('holders %d -> max %d | light max %d c2me max %d | heap max %d | held ever %d back %d, view %d back %d | new %d load %d | stalls %d' % (
            rows[0]['holders'], max(x['holders'] for x in rows), max(x['light'] for x in rows), max(x['c2'] for x in rows), max(x['heap'] for x in rows),
            rows[-1]['held'][1], rows[-1]['held'][2], rows[-1]['held'][4], rows[-1]['held'][5], sum(x['new'] for x in fl), sum(x['load'] for x in fl), stalls))
    j = [l.strip() for l in open(log, errors='replace') if l.startswith('JUMP') or l.startswith('GATECHECK')]
    print('\n  '.join(out + j))
