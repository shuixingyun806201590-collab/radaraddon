#!/usr/bin/env python3
"""SOLDIER-ANIM2 (card 3.7 / 4.4-4.6): per-frame metrics of the soldiers' drawing from one harness run.

python3 rig_metrics.py <soldier-frames.log> [--test soldier-test.log] [--latest latest.log] [--json out.json] [--scene anim]
Frame lines (SoldierTestClient): "<ms> F <tick> <pt> <fps> [C <ns> <calls>] [L <lod>...] | <id> x y z bodyYaw headYaw want clip
clipTick walkSpeed drawnYaw flat crouch kick dt shotAt rot pos drawn | R<id> ... | O<id> kind side death | V<id> n (p r)*n".
R: lowerClip upperClip upperW lean peek side count lowerTick pelvisYaw lowerBlending legOffset kind side flat death upperTick
lowerT upperT twist kick upperBlending lowerAt upperAt timeouts fromClip fromTick lowerW - the rig drew this frame (path 1). O: the old path drew it. V: the nodes
drawn (6 of 9 values each; scale never animated).

World points: the rig - T(feet) * Ry(180 - pelvisYaw) * [lying: T(0, 0.4f, 0.95f) Rx(-90 f)] * the kind's hold model (rests,
pivots) with V (V already holds the legs' turn and the spine's counter-turn: no legOffset added); the old path - T(feet) *
Ry(180 - drawnYaw) * [kick] * [lying] * [crouch squash] * the old pose model with V.
Excluded frames (counted by kind): a gap (dt <= 0 or > 1 tick), a teleport (> 1 block in a frame, or > 1 block a tick: the client
spreads a teleport over its 3-tick interpolation), an entity's first frame,
dying, before its kind's rig is ready (rig runs only).
1. Foot slip: the lower foot within 0.05 of the ground, its horizontal move between frames where it is the planted one in both,
   blocks / tick. Groups: the rig by lower clip (steady frames only), the old path by server pose x moving; the peek's side steps
   (rig: strafe l + r; old: AIM moving) and the reload on the move (RELOAD moving) also on their own. Lower transitions (the rig's
   lower blend running) are events: start (static -> loop), stop, switch (loop -> loop), other (static -> static); per event each
   foot sums its own planted frames, the larger counts (T1); the frame after a blend ends counts to it; a blend started inside
   another merges into one event (first source -> last target); limits per event (start: min(0.9, 0.6 + 0.35 rad(turn - 55))
   when the legs turn more than 55). In-place turns: a static lower clip, the legs' world yaw (pelvisYaw + legOffset) changing
   > 3 deg / tick, not in an event. Running turns (card r8): a loop clip, the legs' world yaw changing > 10 deg / tick, by kind.
   Blends ended by the time limit: the rig's own count (R's last field), summed over soldiers.
2. (a) a planted run (one foot planted in consecutive steady frames): that foot's accumulated world move.
   (b) AIM frames with the pelvis-frame sideways speed > 0.1: the thigh's swing (hip-to-knee axis in the pelvis frame, max - min
   over the last full stride cycle of the lower clip) and the muzzle's angle to the target (the anim scene's target).
3. Switch jumps: in a layer blend (its flag on) and the 4 ticks after a server pose change, per node the added angular speed
   max(0, w_drawn - w_reference); the reference rebuilt from the clips at the logged ticks with the same twist, lean, kick and leg
   turn (r8: a lower blend whose source plays on - both lower clips at this frame's weight, from R's fromClip / fromTick / lowerW). Raw angular speed recorded; pelvis yaw speed; |twist|.
4. Render cost: the C field per frame (ns), median and p99; the L field: LOD levels.
"""
import collections
import importlib.util
import json
import math
import pathlib
import re
import statistics
import sys

import numpy as np

ROOT = pathlib.Path(__file__).resolve().parents[4]
MODELS = ROOT / 'src/main/resources/assets/radaraddon/sam_models'
spec = importlib.util.spec_from_file_location('rig_sim', ROOT / 'tools/ai/rig_sim.py')
sim = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sim)
ART = ['rifle', 'lmg', 'sniper', 'verba', 'rpg']
CLIPS = ["stand", "run", "walklow", "strafel", "strafer", "crouch", "hold", "aim", "reload", "highready", "signal", "throw"]
LOOP = {1, 2, 3, 4}
STATIC = {0, 5}
POSES = ['hold', 'walk', 'aim', 'reload', 'signal', 'crouch', 'rush', 'prone', 'throw', 'drag', 'downed']
AIM, RELOAD = 2, 3
ARRIVE = 0.05
RUN_TURN = 10.0      # card r8: deg / tick of the legs' world yaw on a loop clip


def kind_of(frm, to):
    return ('start' if to in LOOP else 'other') if frm in STATIC else ('stop' if to in STATIC else 'switch')


def close_event(events, e):
    """An event closed: its group by the first source and the last target (start / stop / switch / other, start also by the
    legs' turn and kind), its slip (the larger foot's sum, T1) and its limit (card r8: start min(0.9, 0.6 + 0.35 rad(turn - 55)),
    the turn summed over the event's frames, its last included). A chain (card review r8-2 M2): each of its blends (segment)
    against its own kind's limit with its own slip and turn; the event passes when every segment does.
    Entry: (slip, label, limit, passes, segments)."""
    frm, to = e['frm'], e['to']
    kind_ev = kind_of(frm, to)
    lim = sim.start_limit(e['turn']) if kind_ev == 'start' else sim.EVENT_LIMIT[kind_ev]
    segs = [(g['kind'], round(max(g['acc']), 3), round(sim.start_limit(g['turn']) if g['kind'] == 'start' else sim.EVENT_LIMIT[g['kind']], 3),
             round(g['turn'])) for g in e['segs']]
    ok = all(v <= l for _, v, l, _ in segs) if e['chain'] else max(e['acc']) <= lim
    group = kind_ev + (' (legs turn > 55)' if kind_ev == 'start' and e['turn'] > 55 else '')
    what = f"{CLIPS[frm]}->{CLIPS[to]} {ART[e['kindId']]} turn {e['turn']:.0f}" + (f" chain {e['chain']} {segs}" if e['chain'] else '') + f" @{e['t0']} #{e['sid']}"
    entry = (max(e['acc']), what, lim, ok, segs)
    events[group].append(entry)
    events[f'{group} [{ART[e["kindId"]]}]'].append(entry)


class Tree:
    """A model's nodes in pre-order: name, pivot, rest, parent; and the clips' tracks (for reference frames)."""
    _cache = {}

    @classmethod
    def of(cls, mid):
        if mid not in cls._cache:
            p = MODELS / (mid + '.json')
            cls._cache[mid] = cls(json.loads(p.read_text())['nodes']) if p.exists() else None
        return cls._cache[mid]

    def __init__(self, nodes):
        self.nodes = sim.preorder(nodes)
        self.raw = nodes
        self.idx = {n['name']: i for i, n in enumerate(self.nodes)}
        self.parent = [None] * len(self.nodes)
        for i, n in enumerate(self.nodes):
            for c in n['children']:
                self.parent[self.nodes.index(c)] = i
        self.rest = [n['r'] for n in self.nodes]
        self.pivot = [n['p'] for n in self.nodes]

    def world(self, vals, name, cache):
        if name in cache:
            return cache[name]
        i = self.idx[name]
        par = self.parent[i]
        m = self.world(vals, self.nodes[par]['name'], cache) if par is not None else np.eye(4)
        pv = np.array(self.pivot[i], dtype=float)
        loc = np.eye(4)
        loc[:3, :3] = sim.rot(self.rest[i], vals[i][3:6])
        t1, t2 = np.eye(4), np.eye(4)
        t1[:3, 3] = pv + np.array(vals[i][0:3])
        t2[:3, 3] = -pv
        cache[name] = m @ t1 @ loc @ t2
        return cache[name]


def ry(deg):
    a = math.radians(deg)
    m = np.eye(4)
    m[0, 0], m[0, 2], m[2, 0], m[2, 2] = math.cos(a), math.sin(a), -math.sin(a), math.cos(a)
    return m


def rx(deg):
    a = math.radians(deg)
    m = np.eye(4)
    m[1, 1], m[1, 2], m[2, 1], m[2, 2] = math.cos(a), -math.sin(a), math.sin(a), math.cos(a)
    return m


def tr(x, y, z):
    m = np.eye(4)
    m[:3, 3] = [x, y, z]
    return m


def place(pos, yaw, flat=0.0, kick=0.0, crouch=0.0, old=False):
    m = tr(*pos) @ ry(180 - yaw)
    if old and kick > 0:
        m = m @ tr(0, 0, 0.04 * kick) @ rx(4 * kick)
    if flat > 0:
        m = m @ tr(0, 0.4 * flat, 0.95 * flat) @ rx(-90 * flat)
    if old and crouch > 0:
        s = np.eye(4)
        s[1, 1] = 1 - 0.2 * crouch * (1 - flat)
        m = m @ s
    return m


def soles(tree, vals, root, rig):
    cache = {}
    out = []
    for side in ('right', 'left'):
        name = f'{side}_shin' if rig else f'{side}_leg'
        m = tree.world(vals, name, cache)
        pv = tree.pivot[tree.idx[name]]
        out.append((root @ m @ np.array([pv[0], 0.0, pv[2] if rig else 0.0, 1.0]))[:3])
    return out, cache


def q(xs, p):
    xs = sorted(xs)
    return xs[min(len(xs) - 1, int(p * len(xs)))] if xs else None


def summary(xs):
    return {'n': len(xs), 'median': round(statistics.median(xs), 4) if xs else None, 'p95': round(q(xs, 0.95), 4) if xs else None,
            'max': round(max(xs), 4) if xs else None}


def wrap(a):
    return (a + 180.0) % 360.0 - 180.0


def reference(tree_l, tree_u, r, kind, rests, w=None):
    """The frame the rig would draw at weight 1 (card 3.7, Q1): lower / upper clips at their ticks, then lean, twist, kick, legs.
    r8: a lower blend whose source plays on (fromClip >= 0) - both lower clips mixed at the weight (w, else the frame's own), as
    the renderer's slew reference (SoldierRig.liveRef)."""
    low = sim.values(tree_l.raw, r['lowerTick'])
    up = sim.values(tree_u.raw, r['upperTick'])
    hold = Tree.of(f'soldier_{ART[kind]}_rigs_hold')
    upper = [False] * len(hold.nodes)

    def mark(n, inside):
        inside = inside or n['name'] == 'spine'
        upper[hold.idx[n['name']]] = inside
        for c in n['children']:
            mark(c, inside)
    for n in hold.raw:
        mark(n, False)
    if r.get('fromClip', -1) >= 0:
        src = Tree.of(f'soldier_{ART[kind]}_rigs_{CLIPS[int(r["fromClip"])]}')
        low = sim.mix(sim.values(src.raw, r['fromTick']), low, r['lowerW'] if w is None else w, [not u for u in upper])
    v = np.array([up[i] if upper[i] else low[i] for i in range(len(upper))])
    sp, to, pe = hold.idx['spine'], hold.idx['torso'], hold.idx['pelvis']
    v[sp, 5] += -r['lean']
    v[sp, 4] += -r['twist']
    v[sp, 3] += r['kick'] * 4
    v[to, 3] += r['kick'] * 6
    v[to, 2] += r['kick'] * 0.06
    leg = r['legOffset']
    if leg:
        v[pe, 4] += -leg
        m = sim.rot([0, 0, 0], [0, leg, 0]) @ sim.rot([0, 0, 0], v[sp, 3:6])
        y = math.asin(max(-1, min(1, -m[2, 0])))
        x, z = math.atan2(m[2, 1], m[2, 2]), math.atan2(m[1, 0], m[0, 0])
        v[sp, 3:6] = [math.degrees(x), math.degrees(y), math.degrees(z)]
    return v


def parse(path):
    for line in open(path, encoding='utf-8', errors='replace'):
        parts = line.rstrip('\n').split(' | ')
        head = parts[0].split()
        if len(head) < 5 or head[1] != 'F':
            continue
        fr = {'ms': int(head[0]), 't': int(head[2]) + float(head[3]), 'cost': None, 'lod': None, 'sold': {}}
        if 'C' in head:
            i = head.index('C')
            fr['cost'] = (int(head[i + 1]), int(head[i + 2]))
        if 'L' in head:
            fr['lod'] = [int(x) for x in head[head.index('L') + 1:]]
        for seg in parts[1:]:
            w = seg.split()
            if not w:
                continue
            tag = w[0]
            if tag[0] == 'R':
                sid = int(tag[1:])
                f = [float(x) for x in w[1:]]
                keys = ['lowerClip', 'upperClip', 'w', 'lean', 'peek', 'side', 'count', 'lowerTick', 'pelvisYaw', 'lowerBlend', 'legOffset', 'kind',
                        'team', 'flat', 'death', 'upperTick', 'lowerT', 'upperT', 'twist', 'kick', 'upperBlend', 'lowerAt', 'upperAt', 'timeouts', 'fromClip', 'fromTick', 'lowerW']
                fr['sold'].setdefault(sid, {})['R'] = dict(zip(keys, f))
            elif tag[0] == 'O':
                sid = int(tag[1:])
                f = [float(x) for x in w[1:]]
                fr['sold'].setdefault(sid, {})['O'] = {'kind': int(f[0]), 'team': int(f[1]), 'death': f[2]}
            elif tag[0] == 'V':
                sid = int(tag[1:])
                n = int(w[1])
                vals = [float(x) for x in w[2:2 + 6 * n]]
                fr['sold'].setdefault(sid, {})['V'] = np.array(vals).reshape(n, 6)
            elif tag.lstrip('-').isdigit():
                sid = int(tag)
                f = w[1:]
                fr['sold'].setdefault(sid, {})['base'] = {'x': float(f[0]), 'y': float(f[1]), 'z': float(f[2]), 'want': int(f[5]), 'clip': int(f[6]),
                                                          'walk': float(f[8]), 'drawnYaw': float(f[9]), 'flat': float(f[10]), 'crouch': float(f[11]),
                                                          'kick': float(f[12])}
        yield fr


def main():
    args = sys.argv[1:]
    frames_path = args[0]
    opt = {args[i]: args[i + 1] for i in range(1, len(args) - 1) if args[i].startswith('--')}
    target = None
    if '--test' in opt:
        for line in open(opt['--test'], encoding='utf-8', errors='replace'):
            m = re.search(r'target (-?[\d.]+) (-?[\d.]+)', line)
            if m:
                target = (float(m.group(1)), float(m.group(2)))
    excl = collections.Counter()
    slip = collections.defaultdict(list)       # group -> blocks/tick
    gframes = collections.Counter()            # group -> steady frames (planted or not)
    changes = collections.Counter()            # server pose changes into a pose (switch windows)
    events = collections.defaultdict(list)     # start / stop / switch / other -> per-event slip
    turns = []                                 # in-place turns' slip
    run_turns = collections.defaultdict(list)  # card r8: loop-clip steady frames, the legs' world yaw turning > 10 / tick; by kind
    timeouts = {}                              # card r8: blends ended by the time limit (T + 10 ticks), the last count per soldier
    runs = []                                  # (a)
    swing, muzzle = [], []                     # (b)
    added, raw, pelvis_rate, twist = [], [], [], []
    added_worst = []
    cost, lod = [], collections.Counter()
    rig_frames = old_frames = 0
    prev = {}
    open_events = {}
    run_acc = {}
    swing_win = collections.defaultdict(lambda: collections.deque())
    pose_change = {}
    for fr in parse(frames_path):
        if fr['cost']:
            cost.append(fr['cost'][0])
        if fr['lod']:
            lod.update(fr['lod'])
        for sid, s in fr['sold'].items():
            b = s.get('base')
            if b is None or 'V' not in s:
                continue
            rig = 'R' in s
            r = s.get('R')
            kind = int(r['kind']) if rig else s['O']['kind'] if 'O' in s else 0
            death = (r['death'] if rig else s['O']['death'] if 'O' in s else 0)
            if rig:
                rig_frames += 1
                tree = Tree.of(f'soldier_{ART[kind]}_rigs_hold')
                root = place((b['x'], b['y'], b['z']), r['pelvisYaw'], r['flat'])
            else:
                old_frames += 1
                tree = Tree.of(f'soldier_{ART[kind]}_{POSES[b["clip"]] if b["clip"] < 4 else "hold"}') or Tree.of(f'soldier_{ART[kind]}_hold')
                root = place((b['x'], b['y'], b['z']), b['drawnYaw'], b['flat'], b['kick'], b['crouch'], old=True)
            vals = [list(v) + [1, 1, 1] for v in s['V']]
            feet, cache = soles(tree, vals, root, rig)
            p = prev.get(sid)
            prev[sid] = {'t': fr['t'], 'feet': feet, 'x': b['x'], 'z': b['z'], 'rig': rig, 'r': r, 'b': b, 'vals': vals, 'tree': tree, 'kind': kind}
            if b['want'] != (p['b']['want'] if p else None):
                pose_change[sid] = fr['t']
                if p:
                    changes[POSES[b['want']]] += 1
            if p is None:
                excl['first frame'] += 1
                continue
            dt = fr['t'] - p['t']
            if not (0 < dt <= 1.0):
                excl['gap'] += 1
                continue
            # a teleport: over 1 block a tick (the client spreads a teleport over its 3-tick interpolation: a frame alone moves < 1)
            if math.hypot(b['x'] - p['x'], b['z'] - p['z']) > 1.0 * max(dt, 1.0) or math.hypot(b['x'] - p['x'], b['z'] - p['z']) / dt > 1.0:
                excl['teleport'] += 1
                continue
            if death > 0:
                excl['dying'] += 1
                continue
            if p['rig'] != rig:
                excl['path switch'] += 1
                continue
            ground = b['y']
            low = 0 if feet[0][1] <= feet[1][1] else 1
            plow = 0 if p['feet'][0][1] <= p['feet'][1][1] else 1
            planted = feet[low][1] - ground <= ARRIVE and p['feet'][low][1] - ground <= ARRIVE and low == plow
            d = float(np.hypot(*(feet[low] - p['feet'][low])[[0, 2]])) if planted else None
            moving = b['walk'] >= 0.01
            # ---- foot slip, events, turns, planted runs
            if rig:
                lc = int(r['lowerClip'])
                timeouts[sid] = int(r.get('timeouts', 0))
                # card r8: the frame after a blend ends still belongs to it (the last step to the clip)
                in_event = r['lowerBlend'] > 0 or (p['r'] is not None and p['r']['lowerBlend'] > 0)
                key = (sid, r['lowerAt'])
                if in_event:
                    if key not in open_events:
                        frm = int(p['r']['lowerClip']) if p['r'] is not None else lc
                        chained = [k for k in open_events if k[0] == sid]
                        if chained and p['r'] is not None and p['r']['lowerBlend'] > 0:
                            # card r8: a blend started inside another is one event, the first source to the last target
                            open_events[key] = open_events.pop(chained[0])
                            open_events[key]['chain'] += 1
                            open_events[key]['segs'].append({'kind': kind_of(frm, lc), 'acc': [0.0, 0.0], 'turn': 0.0})
                        else:
                            open_events[key] = {'frm': frm, 'acc': [0.0, 0.0], 't0': round(fr['t'], 1), 'turn': 0.0, 'chain': 0, 'kindId': kind, 'sid': sid,
                                                 'segs': [{'kind': kind_of(frm, lc), 'acc': [0.0, 0.0], 'turn': 0.0}]}
                    open_events[key]['to'] = lc
                    if d is not None:
                        open_events[key]['acc'][low] += d
                        open_events[key]['segs'][-1]['acc'][low] += d
                    if p['r'] is not None:
                        dturn = abs(wrap(r['pelvisYaw'] + r['legOffset'] - p['r']['pelvisYaw'] - p['r']['legOffset']))
                        open_events[key]['turn'] += dturn
                        open_events[key]['segs'][-1]['turn'] += dturn
                for k2 in [k for k in open_events if k[0] == sid and k != key or (k == key and not in_event)]:
                    close_event(events, open_events.pop(k2))
                legyaw = r['pelvisYaw'] + r['legOffset']
                plegyaw = p['r']['pelvisYaw'] + p['r']['legOffset'] if p['r'] else legyaw
                turning = lc in STATIC and not in_event and abs(wrap(legyaw - plegyaw)) / dt > 3
                run_turning = lc in LOOP and not in_event and abs(wrap(legyaw - plegyaw)) / dt > RUN_TURN
                if not in_event and run_turning and d is not None:
                    run_turns['all'].append(d / dt)
                    run_turns[ART[kind]].append(d / dt)
                if not in_event and not turning and not run_turning:
                    gframes['rig ' + ('strafe' if lc in (3, 4) else CLIPS[lc])] += 1
                    if b['want'] == RELOAD and moving:
                        gframes['rig reload moving'] += 1
                    if b['want'] == 5 and moving:
                        gframes['rig crouch moving'] += 1
                if d is not None and not in_event and not run_turning:
                    if turning:
                        turns.append(d / dt)
                    else:
                        g = CLIPS[lc]
                        slip['rig ' + ('strafe' if lc in (3, 4) else g)].append(d / dt)
                        if b['want'] == RELOAD and moving:
                            slip['rig reload moving'].append(d / dt)
                        if b['want'] == 5 and moving:
                            slip['rig crouch moving'].append(d / dt)
                if not in_event and not turning and not run_turning:
                    acc = run_acc.get(sid)
                    if d is not None:
                        if acc and acc[0] == low:
                            acc[1] += d
                        else:
                            if acc:
                                runs.append(acc[1])
                            run_acc[sid] = [low, d]
                    elif acc:
                        runs.append(acc[1])
                        run_acc.pop(sid, None)
            else:
                gframes[f'old {POSES[b["want"]]}{" moving" if moving else ""}'] += 1
                if b['want'] == AIM and moving:
                    gframes['old strafe (aim moving)'] += 1
                if b['want'] == RELOAD and moving:
                    gframes['old reload moving'] += 1
                if b['want'] == 5 and moving:
                    gframes['old crouch moving'] += 1
                if d is not None:
                    slip[f'old {POSES[b["want"]]}{" moving" if moving else ""}'].append(d / dt)
                    if b['want'] == AIM and moving:
                        slip['old strafe (aim moving)'].append(d / dt)
                    if b['want'] == RELOAD and moving:
                        slip['old reload moving'].append(d / dt)
                    if b['want'] == 5 and moving:
                        slip['old crouch moving'].append(d / dt)
            # ---- (b) separation: AIM, sideways > 0.1 in the pelvis frame
            if rig and b['want'] == AIM:
                yaw = math.radians(r['pelvisYaw'])
                dx, dz = b['x'] - p['x'], b['z'] - p['z']
                side = (-dx * math.cos(yaw) - dz * math.sin(yaw)) / dt
                win = swing_win[sid]
                if abs(side) > 0.1:
                    i = tree.idx['right_leg']
                    th = sim.rot(tree.rest[i], vals[i][3:6]) @ np.array([0.0, -1.0, 0.0])
                    ang = math.degrees(math.atan2(th[0], -th[1])) if int(r['lowerClip']) in (3, 4) else math.degrees(math.atan2(th[2], -th[1]))
                    adv = (r['lowerTick'] - p['r']['lowerTick']) % 20 if p['r'] else 0
                    win.append((adv, ang))
                    tot = sum(a for a, _ in win)
                    while win and tot - win[0][0] >= 20:
                        tot -= win.popleft()[0]
                    if tot >= 20:
                        angs = [a for _, a in win]
                        swing.append(max(angs) - min(angs))
                    if target:
                        wm = root @ tree.world(vals, 'weapon', cache)
                        mv = wm[:3, :3] @ np.array([0.0, 0.0, -1.0])
                        tv = np.array([target[0] - b['x'], target[1] - b['z']])
                        a1, a2 = math.atan2(mv[2], mv[0]), math.atan2(tv[1], tv[0])
                        muzzle.append(abs(wrap(math.degrees(a1 - a2))))
                else:
                    win.clear()
            # ---- switch jumps
            # card r8: a blend's window includes the frame after it ends
            window = (rig and (r['lowerBlend'] > 0 or r['upperBlend'] > 0
                               or (p['r'] is not None and (p['r']['lowerBlend'] > 0 or p['r']['upperBlend'] > 0)))) \
                or fr['t'] - pose_change.get(sid, -99) <= 4
            if window:
                rests = tree.rest
                worst_a, worst_r = 0.0, 0.0
                if rig and p['r'] is not None:
                    tl = Tree.of(f'soldier_{ART[kind]}_rigs_{CLIPS[int(r["lowerClip"])]}')
                    tu = Tree.of(f'soldier_{ART[kind]}_rigs_{CLIPS[int(r["upperClip"])]}')
                    ptl = Tree.of(f'soldier_{ART[kind]}_rigs_{CLIPS[int(p["r"]["lowerClip"])]}')
                    ptu = Tree.of(f'soldier_{ART[kind]}_rigs_{CLIPS[int(p["r"]["upperClip"])]}')
                    same = r.get('fromClip', -1) >= 0 and p['r'].get('fromClip', -1) == r['fromClip'] and p['r']['lowerAt'] == r['lowerAt']
                    # card review r8-2 S4: on the frame a layer's clip changes, the reference's frame before is the renderer's - the new
                    # target at this frame's tick (no own turn), a live source at the tick it was drawn at, mixed at this frame's weight;
                    # the extras (twist, lean, kick, legs) the frame before's
                    rp = dict(p['r'])
                    if int(r['lowerClip']) != int(p['r']['lowerClip']):
                        rp.update(lowerClip=r['lowerClip'], lowerTick=r['lowerTick'], lowerW=r.get('lowerW', 1.0),
                                  fromClip=p['r']['lowerClip'] if r.get('fromClip', -1) >= 0 else -1, fromTick=p['r']['lowerTick'])
                        ptl, same = tl, True
                    if int(r['upperClip']) != int(p['r']['upperClip']):
                        rp.update(upperClip=r['upperClip'], upperTick=r['upperTick'])
                        ptu = tu
                    ref, pref = reference(tl, tu, r, kind, rests), reference(ptl, ptu, rp, kind, rests, r.get('lowerW', 1.0) if same else None)
                    for i in range(len(rests)):
                        wd = sim.angle(sim.rot(rests[i], p['vals'][i][3:6]), sim.rot(rests[i], vals[i][3:6])) / dt
                        wr = sim.angle(sim.rot(rests[i], pref[i][3:6]), sim.rot(rests[i], ref[i][3:6])) / dt
                        worst_r = max(worst_r, wd)
                        if wd - wr > worst_a:
                            worst_a = wd - wr
                    added.append(worst_a)
                    if worst_a > 32:
                        added_worst.append((round(worst_a, 1), fr['ms'], sid, CLIPS[int(p['r']['lowerClip'])] + '>' + CLIPS[int(r['lowerClip'])], CLIPS[int(p['r']['upperClip'])] + '>' + CLIPS[int(r['upperClip'])]))
                    pelvis_rate.append(abs(wrap(r['pelvisYaw'] - p['r']['pelvisYaw'])) / dt)
                    twist.append(abs(r['twist']))
                elif not rig and not p['rig']:
                    for i in range(min(len(rests), len(p['vals']))):
                        worst_r = max(worst_r, sim.angle(sim.rot(rests[i], p['vals'][i][3:6]), sim.rot(rests[i], vals[i][3:6])) / dt)
                raw.append(worst_r)
    for e in open_events.values():
        close_event(events, e)
    res = {'frames': {'rig': rig_frames, 'old': old_frames}, 'excluded': dict(excl),
           'foot slip (blocks/tick)': {g: dict(summary(v), frames=gframes[g]) for g, v in sorted(slip.items())},
           'pose changes (switch windows)': dict(changes),
           'lower transitions (blocks per event)': {k: dict(summary([x[0] for x in v]), worst=max(v)[1] if v else None,
                                                         over_limit=[(round(x[0], 3), x[1], round(x[2], 3)) for x in v if not x[3]])
                                                    for k, v in sorted(events.items())},
           'lower transitions merged from chains': sum(1 for k, v in events.items() if '[' not in k for x in v if x[4] and len(x[4]) > 1),
           'in-place turns (blocks/tick)': summary(turns),
           f'running turns > {RUN_TURN} deg/tick (blocks/tick)': {k: summary(v) for k, v in sorted(run_turns.items())},
           'blends ended by the time limit': sum(timeouts.values()),
           '(a) planted runs (blocks)': summary(runs),
           '(b) thigh swing (deg)': summary(swing), '(b) muzzle to target (deg)': summary(muzzle),
           'switch: added angular speed (deg/tick)': summary(added), 'switch: over 32': len([x for x in added if x > 32]),
           'switch: worst frames': sorted(added_worst, reverse=True)[:10],
           'switch: raw angular speed (deg/tick)': summary(raw), 'pelvis yaw speed in switches (deg/tick)': summary(pelvis_rate),
           'pelvis over 30 (+0.05 float tolerance)': len([x for x in pelvis_rate if x > 30.05]),
           '|twist| (deg)': summary(twist), 'twist over 60 (+0.05)': len([x for x in twist if x > 60.05])}
    if cost:
        res['render cost per frame (ns)'] = {'n': len(cost), 'median': statistics.median(cost), 'p99': q(cost, 0.99)}
    if lod:
        res['LOD levels (soldier-frames)'] = dict(lod)
    if '--json' in opt:   # card 4: every event's value too
        full = dict(res, **{'lower transitions, every event': {k: [(round(x[0], 4), x[1], round(x[2], 3), x[3]) for x in v]
                                                                for k, v in sorted(events.items()) if '[' not in k}})
        pathlib.Path(opt['--json']).write_text(json.dumps(full, indent=1, default=str))
    for k, v in res.items():
        if isinstance(v, dict) and all(isinstance(x, dict) for x in v.values()):
            print(k)
            for g, x in v.items():
                print('   ', g, x)
        else:
            print(k, v)


if __name__ == '__main__':
    main()
