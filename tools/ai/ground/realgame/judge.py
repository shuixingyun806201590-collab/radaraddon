#!/usr/bin/env python3
"""GV-RG judge (docs/ai/tasks/2026-11-17-gvrg-real-game-tanks.md): reads one run directory (gvreal.log, latest.log, telemetry/,
screenshots/, exit.txt) and checks the scenario's criteria - the "#! <check> <args>" lines of the scenario file, written before the run.
Prints a summary (every VS ship's track, every AI tank's telemetry) and one PASS / FAIL line per check; exit 1 when any fails.
Usage: python3 judge.py <run dir> <scenario.txt>        Self-test: python3 judge.py --selftest
Checks:
  ready                 the client got into the world and drew
  status N              at least N once-a-second status lines
  screenshots N         at least N screenshots
  end                   the scenario reached `end`, the client left the world itself (no timeout)
  no_crash              latest.log has no crash / exception in the server tick loop
  mod ID                that mod was loaded (start line)
  cmd_ok TEXT           a scenario command containing TEXT returned > 0
  cmd_says TEXT         some command output contains TEXT
  ships N               at some second at least N VS ships existed
  moved M               some ship moved at least M blocks (horizontal, first sighting to farthest point)
  speed V               some ship went at least V m/s
  telemetry N           at least N gv_tank telemetry lines
  tanks N               at least N different AI tanks in telemetry
  fired N               the tanks fired at least N rounds in all (telemetry `shots`)
  hit N                 at least N telemetry 'hit' events
  mode NAME             some tank was in mode NAME at some point
"""
import json, math, os, re, sys

STATUS = re.compile(r'^\s*\d+ S t (\d+) tick (\d+) mspt ([\d.]+) player (\S+) (\S+) (\S+) hp (\S+) (\S+) (.*)$')
SHIP = re.compile(r'ship (-?\d+) (\S+) at (\S+) (\S+) (\S+) v (\S+) yaw (\S+) up (\S+)')
CMD = re.compile(r'^\s*\d+\s+(\w+) /(.*) -> (-?\d+)$')
OUT = re.compile(r'^\s*\d+\s+\w+ > (.*)$')


def read(p):
    try:
        with open(p, encoding='utf-8', errors='replace') as f:
            return f.read().splitlines()
    except OSError:
        return []


def parse(run):
    r = {'status': [], 'ships': {}, 'maxships': 0, 'cmds': [], 'outs': [], 'ready': False, 'end': False, 'closed': False, 'fails': [], 'mods': '',
         'tel': [], 'shots': 0, 'timeout': False, 'crash': []}
    for line in read(os.path.join(run, 'gvreal.log')):
        if 'client: ready' in line: r['ready'] = True
        if ' END at ' in line: r['end'] = True
        if 'client: world closed' in line: r['closed'] = True
        if ' FAIL ' in line: r['fails'].append(line.strip())
        if ' start: tick ' in line: r['mods'] = line
        m = STATUS.match(line)
        if m:
            t = int(m.group(1))
            r['status'].append(t)
            ships = SHIP.findall(m.group(9))
            r['maxships'] = max(r['maxships'], len(ships))
            for sid, slug, x, y, z, v, yaw, up in ships:
                r['ships'].setdefault(sid, {'slug': slug, 'track': []})['track'].append((t, float(x), float(y), float(z), float(v), float(yaw), float(up)))
            continue
        m = CMD.match(line)
        if m:
            r['cmds'].append((m.group(2), int(m.group(3))))
            continue
        m = OUT.match(line)
        if m: r['outs'].append(m.group(1))
    for line in read(os.path.join(run, 'latest.log')):
        if re.search(r'Exception in server tick loop|This crash report|Encountered an unexpected exception|FATAL', line): r['crash'].append(line.strip()[:200])
    tdir = os.path.join(run, 'telemetry')
    if os.path.isdir(tdir):
        for root, _, files in os.walk(tdir):
            for fn in sorted(files):
                for line in read(os.path.join(root, fn)):
                    if '"gv_tank"' not in line: continue
                    try:
                        r['tel'].append(json.loads(line))
                    except ValueError:
                        pass
    sd = os.path.join(run, 'screenshots')
    r['shots'] = len([f for f in os.listdir(sd) if f.endswith('.png')]) if os.path.isdir(sd) else 0
    ex = read(os.path.join(run, 'exit.txt'))
    r['timeout'] = bool(ex) and ex[0].startswith('exit 124')
    return r


def ship_stats(s):
    tr = s['track']
    x0, z0 = tr[0][1], tr[0][3]
    far = max(math.hypot(p[1] - x0, p[3] - z0) for p in tr)
    vmax = max(p[4] for p in tr)
    upmin = min(p[6] for p in tr)
    return far, vmax, upmin


def tanks(tel):
    by = {}
    for e in tel:
        k = str(e.get('ship')) + '/' + str(e.get('unit', ''))
        d = by.setdefault(k, {'n': 0, 'modes': [], 'shots': 0, 'hits': 0, 'first': None, 'last': None, 'stuck': 0, 'route': set(), 'why': ''})
        d['n'] += 1
        if not d['modes'] or d['modes'][-1] != e.get('mode'): d['modes'].append(e.get('mode'))
        d['shots'] = max(d['shots'], int(e.get('shots', 0) or 0))
        if e.get('ev') == 'hit': d['hits'] += 1
        p = e.get('pos')
        if p:
            d['first'] = d['first'] or p
            d['last'] = p
        d['stuck'] = max(d['stuck'], int(e.get('stuck', 0) or 0))
        d['route'].add(str(e.get('route')))
        d['why'] = e.get('why', d['why'])
    return by


def checks_of(scen):
    out = []
    for line in read(scen):
        m = re.match(r'^#!\s*(\w+)\s*(.*)$', line.strip())
        if m: out.append((m.group(1), m.group(2).strip()))
    return out


def judge(r, checks):
    tk = tanks(r['tel'])
    res = []
    for name, arg in checks:
        ok, why = False, ''
        if name == 'ready': ok = r['ready']
        elif name == 'status': ok, why = len(r['status']) >= int(arg), f"{len(r['status'])} lines"
        elif name == 'screenshots': ok, why = r['shots'] >= int(arg), f"{r['shots']} shots"
        elif name == 'end': ok, why = r['end'] and r['closed'] and not r['timeout'], f"end {r['end']} closed {r['closed']} timeout {r['timeout']}"
        elif name == 'no_crash': ok, why = not r['crash'] and not r['fails'], '; '.join((r['crash'] + r['fails'])[:3])
        elif name == 'mod':
            m = re.search(re.escape(arg) + r' (\S+);', r['mods'])
            ok, why = bool(m) and m.group(1) != '-', m.group(1) if m else 'no start line'
        elif name == 'cmd_ok':
            hits = [c for c in r['cmds'] if arg in c[0]]
            ok, why = any(c[1] > 0 for c in hits), str(hits[:3])
        elif name == 'cmd_says':
            hits = [o for o in r['outs'] if arg in o]
            ok, why = bool(hits), (hits[0] if hits else 'never said')
        elif name == 'ships': ok, why = r['maxships'] >= int(arg), f"max {r['maxships']}"
        elif name in ('moved', 'speed'):
            st = [ship_stats(s) for s in r['ships'].values()]
            best = max((s[0] if name == 'moved' else s[1]) for s in st) if st else 0.0
            ok, why = best >= float(arg), f"best {best:.1f}"
        elif name == 'telemetry': ok, why = len(r['tel']) >= int(arg), f"{len(r['tel'])} lines"
        elif name == 'tanks': ok, why = len(tk) >= int(arg), f"{len(tk)} tanks"
        elif name == 'fired':
            n = sum(d['shots'] for d in tk.values())
            ok, why = n >= int(arg), f"{n} rounds"
        elif name == 'hit':
            n = sum(d['hits'] for d in tk.values())
            ok, why = n >= int(arg), f"{n} hits"
        elif name == 'mode': ok, why = any(arg in d['modes'] for d in tk.values()), ''
        else: why = 'unknown check'
        res.append((ok, name, arg, why))
    return res


def report(r, res):
    lines = []
    lines.append(f"status lines {len(r['status'])}, screenshots {r['shots']}, ready {r['ready']}, end {r['end']}, timeout {r['timeout']}")
    if r['mods']: lines.append('mods: ' + r['mods'].split('mods ', 1)[-1])
    for sid, s in sorted(r['ships'].items()):
        far, vmax, upmin = ship_stats(s)
        a, b = s['track'][0], s['track'][-1]
        lines.append(f"ship {sid} {s['slug']}: seen {a[0]}-{b[0]} s, from {a[1]:.0f} {a[2]:.0f} {a[3]:.0f} to {b[1]:.0f} {b[2]:.0f} {b[3]:.0f}, farthest {far:.1f} m, "
                     f"top {vmax:.1f} m/s, least up {upmin:.2f}")
    for k, d in sorted(tanks(r['tel']).items()):
        lines.append(f"tank {k}: {d['n']} lines, modes {'>'.join(str(m) for m in d['modes'][:12])}, rounds {d['shots']}, hits {d['hits']}, stuck {d['stuck']}, "
                     f"routes {sorted(d['route'])}, from {d['first']} to {d['last']}")
    for line in (r['crash'] + r['fails'])[:5]: lines.append('! ' + line)
    for ok, name, arg, why in res: lines.append(f"{'PASS' if ok else 'FAIL'} {name} {arg}  ({why})")
    bad = sum(1 for x in res if not x[0])
    lines.append(f"{'ALL PASSED' if not bad else 'FAILED'}: {len(res) - bad}/{len(res)}")
    return lines, bad


def selftest():
    import tempfile
    d = tempfile.mkdtemp(prefix='gvjudge-')
    os.makedirs(os.path.join(d, 'telemetry'))
    os.makedirs(os.path.join(d, 'screenshots'))
    open(os.path.join(d, 'screenshots', 'a.png'), 'w').close()
    g = ['     10 client: ready (99 frames)', '     11 start: tick 5, mods radaraddon 0.1.6.3; valkyrienskies 2.3.0-beta.10; taov_core -; ']
    for t in range(30):
        x = 100 + 2.0 * t
        g.append(f'   {1000 + t} S t {t} tick {t * 20} mspt 30.0 player 0.0 -60.0 0.0 hp 20.0 survival ships 2 | ship 7 tank at {x:.1f} -59.0 0.0 v 2.00 yaw 90 up 1.00 box 4x3x7'
                 f' | ship 8 still at 50.0 -59.0 50.0 v 0.00 yaw 0 up 1.00 box 4x3x7')
    g += ['   2000 step 5.0 (line 3) cmd x', '   2001   cmd /radar_gv3 spawn tac -> 1', '   2002   cmd > GV-11：前方造 T-72', '   3000 END at 30.0 s',
          '   3001 client: world closed, quitting']
    open(os.path.join(d, 'gvreal.log'), 'w').write('\n'.join(g) + '\n')
    tel = [{'t': 'gv_tank', 'ev': 'tick', 'ship': 7, 'unit': 'A', 'pos': [100, -59, 0], 'mode': 'ADVANCE', 'shots': 0, 'stuck': 0, 'route': 2},
           {'t': 'gv_tank', 'ev': 'shot', 'ship': 7, 'unit': 'A', 'pos': [140, -59, 0], 'mode': 'ENGAGE', 'shots': 2, 'stuck': 0, 'route': 2}]
    open(os.path.join(d, 'telemetry', 't.ndjson'), 'w').write('\n'.join(json.dumps(x) for x in tel) + '\n')
    open(os.path.join(d, 'exit.txt'), 'w').write('exit 0 after 300 s\n')
    good = [('ready', ''), ('status', '25'), ('end', ''), ('mod', 'radaraddon'), ('cmd_ok', 'radar_gv3'), ('cmd_says', 'T-72'), ('ships', '2'),
            ('moved', '30'), ('telemetry', '2'), ('tanks', '1'), ('fired', '1'), ('mode', 'ENGAGE'), ('screenshots', '1'), ('no_crash', '')]
    r = parse(d)
    res = judge(r, good)
    fails = [x for x in res if not x[0]]
    # counter-examples: a tank that never moved, a mod that is not there, too few rounds, a timeout
    bad = judge(r, [('moved', '100'), ('mod', 'taov_core'), ('fired', '3'), ('hit', '1')])
    open(os.path.join(d, 'exit.txt'), 'w').write('exit 124 after 600 s\n')
    timeout = judge(parse(d), [('end', '')])
    ok = not fails and not any(x[0] for x in bad) and not timeout[0][0]
    print('judge selftest:', 'OK' if ok else 'FAILED', [x for x in fails], [x for x in bad if x[0]], timeout)
    return 0 if ok else 1


def main():
    if len(sys.argv) > 1 and sys.argv[1] == '--selftest':
        return selftest()
    run, scen = sys.argv[1], sys.argv[2]
    r = parse(run)
    res = judge(r, checks_of(scen))
    lines, bad = report(r, res)
    print('\n'.join(lines))
    return 1 if bad else 0


if __name__ == '__main__':
    sys.exit(main())
