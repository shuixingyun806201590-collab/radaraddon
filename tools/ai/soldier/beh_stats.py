#!/usr/bin/env python3
"""SOLDIER-BEH: statistics behind the "dumb behaviour" review, from one 4D2a battle run (SCENE=battle).

python3 tools/ai/soldier/beh_stats.py <test.log.txt> <events.log.txt>
  test log:   the driver's log (wall ms + text; "P <s>s | E<id> k<kind> p<pose> x,z h<health> | F... | alive E.. F..")
  events log: the game's [Soldier] lines (hh:mm:ss [Soldier] ...); "npc hit A side a -> B side b dmg D hurt T health H"
Time base: the driver seconds of the P lines (0 = the friendly squad spawned + 1 tick). Events are put on it through the wall
clock of the P lines (the log's ms -> UTC hh:mm:ss).
Prints: first aim per side; pose shares (whole run and from the first aim to the end); spacing (two measures, named apart);
per-soldier spans in front of the own lines; deaths; NPC hits and how many land in the vanilla hurt cooldown, and of those how
many have a counted hit of the same shooter on the same target within the second before (wall-clock seconds: a burst
into one cooldown window).
"""
import collections
import datetime
import math
import re
import statistics
import sys

POSE = {0: 'hold', 1: 'walk', 2: 'aim', 3: 'reload', 4: 'signal', 5: 'crouch', 6: 'rush', 7: 'prone'}


def load(test):
    rows, wall = [], {}
    for line in open(test, encoding='utf-8'):
        ms, _, text = line.rstrip('\n').partition(' ')
        m = re.match(r'P (\d+)s', text)
        if not m:
            continue
        sec = int(m.group(1))
        wall[datetime.datetime.fromtimestamp(int(ms) / 1000, datetime.timezone.utc).strftime('%H:%M:%S')] = sec
        units = []
        for q in text.split(' | ')[1:]:
            u = re.match(r'([EF])(\d+) k(\d) p(\d+) (-?[\d.]+),(-?[\d.]+) h([\d.]+)', q)
            if u:
                side, i, k, p, x, z, h = u.groups()
                units.append((side, int(i), int(k), int(p), float(x), float(z), float(h)))
        rows.append((sec, units))
    return rows, wall


def main():
    test, events = sys.argv[1:3]
    rows, wall = load(test)
    # a soldier is in the P lines while its entity is in the town's set (health printed rounded: 0.03 reads h0); it is taken
    # as alive up to its last P line but one (the death animation keeps it one more second)
    seen = collections.defaultdict(list)
    for s, us in rows:
        for u in us:
            seen[(u[0], u[1])].append(s)
    end = rows[-1][0]
    gone = {k: (v[-1] - 1 if v[-1] < end else end) for k, v in seen.items()}
    alive_rows = [(s, [u for u in us if s <= gone[(u[0], u[1])]]) for s, us in rows]
    first_aim = {}
    for s, us in alive_rows:
        for u in us:
            if u[3] == 2 and u[0] not in first_aim:
                first_aim[u[0]] = s
    print('first aim (driver s):', first_aim)
    t0, t1 = min(first_aim.values()), alive_rows[-1][0]
    for label, lo in (('whole run', 0), (f'from first aim {t0}s to {t1}s', t0)):
        for side in 'EF':
            c = collections.Counter(u[3] for s, us in alive_rows if s >= lo for u in us if u[0] == side)
            n = sum(c.values())
            print(f'pose share {side} {label}:', {POSE.get(p, p): f'{100 * v / n:.0f}%' for p, v in sorted(c.items())})
    for side in 'EF':
        own, pair = [], []
        for s, us in alive_rows:
            pts = [(u[4], u[5]) for u in us if u[0] == side]
            if len(pts) < 2:
                continue
            for i, a in enumerate(pts):
                own.append(min(math.dist(a, b) for j, b in enumerate(pts) if j != i))
            pair.append(min(math.dist(a, b) for i, a in enumerate(pts) for b in pts[i + 1:]))
        print(f'spacing {side}: each soldier to its nearest mate median {statistics.median(own):.1f} (p10 {sorted(own)[len(own) // 10]:.1f});'
              f' closest pair per second median {statistics.median(pair):.1f}, min {min(pair):.1f}')
    # in front of the own lines: the campaign's north line z=+15 (front = z < 15 is toward the player's side), the player's
    # south line z=-15 (front = z > -15); the driver's setup wall at z=-9 (x -6..6, 3 high) stands in the player's half
    spans = collections.defaultdict(list)
    for s, us in alive_rows:
        for u in us:
            front = u[5] > -15 if u[0] == 'F' else u[5] < 15
            if front:
                spans[(u[0], u[1])].append(s)
    for key, secs in sorted(spans.items()):
        print(f'in front of own line {key[0]}{key[1]}: {len(secs)} s, first {secs[0]}s, last {secs[-1]}s')
    print('last second alive (last P line but one; at the end: still alive):', {f'{k[0]}{k[1]}': v for k, v in sorted(gone.items())})
    hits = []
    for line in open(events, encoding='utf-8', errors='replace'):
        m = re.match(r'(\d\d:\d\d:\d\d) \[Soldier\] npc hit (\d+) side \d -> (\d+) side \d dmg [\d.]+ hurt (\w+)', line)
        if m:
            hits.append((m.group(1), int(m.group(2)), int(m.group(3)), m.group(4) == 'true'))
    if hits:
        def sec(h):
            return wall.get(h, None)
        lost = [i for i, h in enumerate(hits) if not h[3]]
        burst = 0
        for i in lost:
            b = hits[i]
            tb = sec(b[0])
            for j in range(i - 1, -1, -1):
                a = hits[j]
                ta = sec(a[0])
                if ta is None or tb is None or tb - ta > 1:
                    break
                if a[1] == b[1] and a[2] == b[2] and a[3]:
                    burst += 1
                    break
        print(f'npc hits {len(hits)}: hurt=false {len(lost)} ({100 * len(lost) / len(hits):.0f}%);'
              f' of those {burst} have a counted hit of the same shooter on the same target within the second before')


if __name__ == '__main__':
    main()
