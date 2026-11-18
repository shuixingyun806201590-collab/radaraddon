"""SOLDIER-4A-S: what a soldier looks like frame by frame, from the harness client's soldier-frames.log (SoldierTestClient).

python3 frames.py <soldier-frames.log> [from_ms to_ms] [--kinds soldier-test.log]
Per line: wall ms, "F", game tick, partial tick, fps, then per soldier: id x y z bodyYaw headYaw serverPose clipModel clipTick walkSpeed.
Prints: frame rate; per frame (between two consecutive rendered frames) the soldiers' body / head yaw jumps, speed and its jitter,
stalls while walking, model swaps (each one is drawn as a snap: no blend exists), clip tick jumps inside one model, and pose
flicker (a server pose held under 5 ticks). Numbers are over all soldiers within 48 blocks of the camera.
"""
import collections
import json
import os
import statistics
import sys

KINDS = ['rifle', 'lmg', 'sniper', 'verba', 'rpg']
MODELS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../../src/main/resources/assets/radaraddon/sam_models')
_cache = {}


def _sample(track, t):
    if not track:
        return [0.0, 0.0, 0.0]
    if t <= track[0][0]:
        return track[0][1:]
    for a, b in zip(track, track[1:]):
        if t <= b[0]:
            f = (t - a[0]) / max(1e-5, b[0] - a[0])
            return [a[i] + (b[i] - a[i]) * f for i in (1, 2, 3)]
    return track[-1][1:]


def nodes(kind, pose):
    """[(name, rotation track, position track)] of a soldier model in tree order (None if the art is missing)."""
    key = (kind, pose)
    if key not in _cache:
        f = os.path.join(MODELS, 'soldier_%s_%s.json' % (KINDS[kind], POSES[pose]))
        out = []
        if os.path.exists(f):
            def walk(n):
                out.append((n['name'], n['launch']['r'], n['launch']['p']))
                for c in n['children']:
                    walk(c)
            for n in json.load(open(f))['nodes']:
                walk(n)
        _cache[key] = out or None
    return _cache[key]


def jump(kind, m0, c0, m1, c1):
    """Largest node rotation (deg) and position (model units) change between two clip frames of one kind's models."""
    a, b = nodes(kind, m0), nodes(kind, m1)
    if a is None or b is None or len(a) != len(b):
        return None
    rot = pos = 0.0
    for (_, ra, pa), (_, rb, pb) in zip(a, b):
        x, y = _sample(ra, c0 / 20), _sample(rb, c1 / 20)
        rot = max(rot, max(abs(wrap(i - j)) for i, j in zip(x, y)))
        x, y = _sample(pa, c0 / 20), _sample(pb, c1 / 20)
        pos = max(pos, max(abs(i - j) for i, j in zip(x, y)))
    return rot, pos

POSES = ['hold', 'walk', 'aim', 'reload', 'signal', 'crouch', 'rush', 'prone', 'throw', 'drag', 'downed']
LOOPS = {0: 48, 1: 24}   # clip models that loop (hold, walk): a wrap is not a jump


def parse(path, lo=None, hi=None):
    frames = []
    for line in open(path):
        parts = line.rstrip('\n').split(' | ')
        head = parts[0].split()
        ms = int(head[0])
        if lo is not None and not (lo <= ms <= hi):
            continue
        t = int(head[2]) + float(head[3])
        sol = {}
        for p in parts[1:]:
            v = p.split()
            sol[int(v[0])] = dict(x=float(v[1]), y=float(v[2]), z=float(v[3]), body=float(v[4]), head=float(v[5]),
                                  pose=int(v[6]), model=int(v[7]), clip=float(v[8]), walk=float(v[9]))
        frames.append((ms, t, int(head[4]), sol))
    return frames


def wrap(a):
    return (a + 180.0) % 360.0 - 180.0


def pct(xs, q):
    if not xs:
        return 0.0
    xs = sorted(xs)
    return xs[min(len(xs) - 1, int(q * len(xs)))]


def main():
    args = sys.argv[1:]
    kinds = {}
    if '--kinds' in args:
        i = args.index('--kinds')
        for line in open(args[i + 1], encoding='utf-8'):
            if ' P ' in line:
                for part in line.split(' | ')[1:]:
                    v = part.split()
                    kinds[int(v[0])] = int(v[1][1:])
        del args[i:i + 2]
    lo = hi = None
    if len(args) >= 3:
        lo, hi = int(args[1]), int(args[2])
    sys.argv = [sys.argv[0]] + args
    fr = parse(sys.argv[1], lo, hi)
    if len(fr) < 2:
        print('no frames')
        return
    gaps = [b[0] - a[0] for a, b in zip(fr, fr[1:])]
    dts = [b[1] - a[1] for a, b in zip(fr, fr[1:])]
    print(f'frames {len(fr)} over {(fr[-1][0] - fr[0][0]) / 1000:.1f} s; fps median {statistics.median([f[2] for f in fr])}, '
          f'frame gap ms median {statistics.median(gaps):.0f} p95 {pct(gaps, .95):.0f} max {max(gaps)}; game ticks per frame median {statistics.median(dts):.2f} max {max(dts):.2f}')
    body, head, bodyRate, speed, jitter = [], [], [], [], []
    swaps = collections.Counter()
    swapRot, swapPos = [], []
    swapCount = clipJumps = pairs = stalls = flatSnaps = crouchSnaps = 0
    poseRuns = collections.defaultdict(list)   # id -> [(pose, start tick)]
    for a, b in zip(fr, fr[1:]):
        dt = b[1] - a[1]
        if dt <= 0:
            continue
        for sid, s1 in b[3].items():
            s0 = a[3].get(sid)
            if s0 is None:
                continue
            pairs += 1
            db = abs(wrap(s1['body'] - s0['body']))
            body.append(db)
            bodyRate.append(db / dt)
            head.append(abs(wrap(s1['head'] - s0['head'])))
            d = ((s1['x'] - s0['x']) ** 2 + (s1['z'] - s0['z']) ** 2) ** .5 / dt
            speed.append(d)
            if s0['walk'] > 0.3 and s1['walk'] > 0.3 and d < 0.01:
                stalls += 1
            if s1['model'] != s0['model']:
                swapCount += 1
                swaps[(POSES[s0['model']], POSES[s1['model']])] += 1
                if sid in kinds:
                    j = jump(kinds[sid], s0['model'], s0['clip'], s1['model'], s1['clip'])
                    if j:
                        swapRot.append(j[0])
                        swapPos.append(j[1])
            elif s1['model'] not in LOOPS and s1['clip'] - s0['clip'] > dt + 1.5:
                clipJumps += 1
            if (s0['pose'] in (7, 10)) != (s1['pose'] in (7, 10)):
                flatSnaps += 1
            if (s0['pose'] == 5) != (s1['pose'] == 5):
                crouchSnaps += 1
        for sid, s in b[3].items():
            runs = poseRuns[sid]
            if not runs or runs[-1][0] != s['pose']:
                runs.append((s['pose'], b[1]))
    # speed jitter: frame-to-frame change of speed while moving
    moving = [abs(b - a) for a, b in zip(speed, speed[1:]) if a > 0.05 and b > 0.05]
    short = sum(1 for runs in poseRuns.values() for (p, t0), (q, t1) in zip(runs, runs[1:]) if t1 - t0 < 5)
    changes = sum(len(r) - 1 for r in poseRuns.values())
    print(f'soldier frame pairs {pairs}')
    print(f'body yaw jump per frame: median {statistics.median(body):.1f} p99 {pct(body, .99):.1f} max {max(body):.1f} deg; '
          f'over 30 deg {sum(1 for x in body if x > 30)}; rate p99 {pct(bodyRate, .99):.1f} deg/tick')
    print(f'head yaw jump per frame: median {statistics.median(head):.1f} p99 {pct(head, .99):.1f} max {max(head):.1f} deg; over 30 deg {sum(1 for x in head if x > 30)}')
    print(f'speed blocks/tick: p50 {pct(speed, .5):.3f} p95 {pct(speed, .95):.3f}; speed change per frame while moving p50 {pct(moving, .5):.3f} p95 {pct(moving, .95):.3f}; '
          f'stalls (feet animating, no motion) {stalls}')
    print(f'model swaps (drawn as snaps) {swapCount}: ' + ', '.join(f'{a}->{b} {n}' for (a, b), n in swaps.most_common(12)))
    if swapRot:
        print(f'node jump at a model swap (one frame): rotation median {statistics.median(swapRot):.0f} max {max(swapRot):.0f} deg; '
              f'position median {statistics.median(swapPos):.2f} max {max(swapPos):.2f} model units')
    print(f'clip tick jumps inside one model {clipJumps}; flat on/off snaps {flatSnaps}; crouch on/off snaps {crouchSnaps}')
    print(f'server pose changes {changes}, held under 5 ticks {short}')


if __name__ == '__main__':
    main()
