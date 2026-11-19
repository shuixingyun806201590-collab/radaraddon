#!/usr/bin/env python3
"""SOLDIER-ANIM-P: per-peek numbers from one `SCENE=peek` run (card 3.5 / 4.3).

python3 tools/ai/soldier/peek_stats.py <test.log> <events.log> [--json]
  test log:   the driver's lines (wall ms + text); "P <s>s | Q<id> ..." a second, "Q moved ..." at the wall-end move,
              "Q the player takes ..." at the player segment, "PH player hurt ..." for every hurt the player takes
  events log: the game's [Soldier] lines (hh:mm:ss [Soldier] ...); "peek <id> start side <s> type <S|W> n <k> slide <b>" then
              "peek <id> <out|at|seen|shot|back|home> +<ticks>" and "peek <id> wait <ticks>" (before the next start)
Segments by driver seconds: pillar (two sides) up to the move, wall end (one side) up to the player, player after. The first
peek of each segment is left out (its way in is not the cycle's). A peek without back / home is censored (exposure >= what
was seen until the next start or the end). Prints per segment and type: first round, way out (start -> at), rounds, way back (home - back),
exposure (home - out), the wait before; medians and maxima; consecutive shoulder peeks to the same side; player hurts a minute.
"""
import collections
import datetime
import json
import re
import statistics
import sys


def wall_map(test):
    wall, marks = {}, {}
    for line in open(test, encoding='utf-8'):
        ms, _, text = line.rstrip('\n').partition(' ')
        m = re.match(r'P (\d+)s', text)
        hhmmss = datetime.datetime.fromtimestamp(int(ms) / 1000, datetime.timezone.utc).strftime('%H:%M:%S')
        if m:
            wall[hhmmss] = int(m.group(1))
        if text.startswith('Q moved'):
            marks['moved'] = hhmmss
        if text.startswith('Q the player takes'):
            marks['player'] = hhmmss
    return wall, marks


def segment(t, marks):
    if 'player' in marks and t >= marks['player']:
        return 'player'
    if 'moved' in marks and t >= marks['moved']:
        return 'wallend'
    return 'pillar'


def peeks(events, marks):
    out, cur = [], None
    for line in open(events, encoding='utf-8', errors='replace'):
        m = re.match(r'(\d\d:\d\d:\d\d) \[Soldier\] peek (\d+) (.*)', line)
        if not m:
            continue
        t, rest = m.group(1), m.group(3)
        s = re.match(r'start side (-?\d+) type ([SW]) n (\d+)', rest)
        if s:
            if cur:
                out.append(cur)
            cur = {'t': t, 'seg': segment(t, marks), 'side': int(s.group(1)), 'type': s.group(2), 'n': int(s.group(3)), 'shots': []}
            continue
        w = re.match(r'wait (\d+)', rest)
        if w:
            if cur:
                cur['wait_after'] = int(w.group(1))
            continue
        e = re.match(r'(\w+) \+(\d+)', rest)
        if e and cur:
            ev, tk = e.group(1), int(e.group(2))
            if ev == 'shot':
                cur['shots'].append(tk)
            else:
                cur.setdefault(ev, tk)
    if cur:
        out.append(cur)
    # the wait before a peek is logged at its start: move it onto that peek
    for a, b in zip(out, out[1:]):
        if 'wait_after' in a:
            b['wait'] = a.pop('wait_after')
    return out


def stats(xs):
    xs = [x for x in xs if x is not None]
    return {'n': len(xs), 'median': statistics.median(xs) if xs else None, 'max': max(xs) if xs else None}


def main():
    test, events = sys.argv[1:3]
    wall, marks = wall_map(test)
    ps = peeks(events, marks)
    res = {}
    for seg in ('pillar', 'wallend', 'player'):
        seg_ps = [p for p in ps if p['seg'] == seg][1:]   # the first of a segment left out
        for typ in ('S', 'W'):
            q = [p for p in seg_ps if p['type'] == typ]
            if not q:
                continue
            first = [p['shots'][0] if p['shots'] else None for p in q]
            way_back = [p['home'] - p['back'] if 'home' in p and 'back' in p else None for p in q]
            # the way out: from the peek's start (the pose change) to entering the lean-out cell ("out" is logged by the same
            # cell test a few ticks late - the same tick as "at" - so it does not measure the slide); compared with the way back
            # (back -> re-entering the home cell, the same cell test)
            way_out = [p['at'] if 'at' in p else None for p in q]
            exposure = [p['home'] - p['out'] if 'home' in p and 'out' in p else None for p in q]
            censored = sum(1 for p in q if 'out' in p and 'home' not in p)
            res[f'{seg}/{typ}'] = {'peeks': len(q), 'first_shot': stats(first), 'rounds': stats([len(p['shots']) for p in q]),
                                   'way_out': stats(way_out), 'way_back': stats(way_back), 'exposure': stats(exposure),
                                   'exposure_censored': censored, 'wait': stats([p.get('wait') for p in q])}
        # adjacent peeks that were both shoulder peeks (card 4.3: pickSide had both sides; a wide swing between breaks the pair)
        pairs = [(a, b) for a, b in zip(seg_ps, seg_ps[1:]) if a['type'] == 'S' and b['type'] == 'S']
        if pairs:
            res[f'{seg}/same_side_pairs'] = f"{sum(1 for a, b in pairs if a['side'] == b['side'])}/{len(pairs)}"
    hurts, t0, t1 = 0, None, None
    for line in open(test, encoding='utf-8'):
        ms, _, text = line.rstrip('\n').partition(' ')
        if text.startswith('Q the player takes'):
            t0 = int(ms)
        if text.startswith('DONE'):
            t1 = int(ms)
        if text.startswith('PH player hurt') and t0:
            hurts += 1
    if t0 and t1 and t1 > t0:
        res['player_hurt_events_per_min'] = round(hurts / ((t1 - t0) / 60000), 1)
    if '--json' in sys.argv:
        print(json.dumps(res))
    else:
        for k, v in res.items():
            print(k, v)


if __name__ == '__main__':
    main()
