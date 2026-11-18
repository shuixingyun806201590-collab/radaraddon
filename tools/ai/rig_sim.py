#!/usr/bin/env python3
"""SOLDIER-ANIM2 (card 3.1 / 3.2 / 3.7): offline simulations run by `build_soldier_rig.py [--check]`.

1. Loop clips: neighbouring 1/32-cycle samples turn no node more than 15 degrees (the run's knee snap).
2. Layer transitions, every possible neighbouring clip pair of every kind: the drawn layer blends from a frozen snapshot of the
   source to the target as it plays on (loops at their rated speed), over SoldierRig.blendTicks (or the MOUNT / OUT_QUAD curves of
   SOLDIER-ANIM-P). Judged on the transition's *added* angular speed per node, max(0, w_drawn - w_reference), reference = the
   target drawn at weight 1. <= 30 deg/tick; the MOUNT and OUT_QUAD pairs <= 32. A pair the formula's T fails gets the shortest T
   that passes (<= 10; entries into signal <= 6): that is SoldierRigPlan.minBlend's table, written to
   tools/ai/soldier-tests/rig_blend.txt (the offline test compares it with the Java table).
3. Lower transitions (start, stop, gait switch, other) with the body moving at the rated speed: per event the planted foot's
   accumulated world slip (card 4.4 / T1: the lower foot within 0.05 of the ground; each foot sums its own planted frames, the
   larger counts), start including the legs turning back from 55 degrees. Limits: start 0.6, stop 0.5, switch 0.9, other 0.2.
The rules here mirror the Java (SoldierRig.blendTicks / blend, SoldierBlend.weight / approachYaw, SoldierRig.ease); a change
there is a change here.
"""
import math

import numpy as np

SPEED = {'run': [0.22], 'walklow': [0.15], 'strafel': [0.16, 0.25], 'strafer': [0.16, 0.25]}
STRIDE = {'run': 1.2, 'walklow': 0.8, 'strafel': 0.64, 'strafer': 0.64}
LOOPS = ('run', 'walklow', 'strafel', 'strafer')
STATIC_LOWER = ('stand', 'crouch')
CYCLE_TICKS = 20.0
HOLD_LOOP, SHOULDERED, RELOAD_LEN, LOWER_FAST = 48.0, 36.0, 64.0, 16.0
BLEND_MIN, BLEND_MAX, TABLE_MAX, SIGNAL_MAX = 4, 8, 10, 6
LIMIT, LIMIT_CURVE = 30.0, 32.0
MOUNT_PEAK, MOUNT_PEAK_T, MOUNT_END, LEAN_IN = 1.08, 5.0, 7.0, 3.0
DT = 0.25
EVENT_LIMIT = {'start': 0.6, 'stop': 0.5, 'switch': 0.9, 'other': 0.2}


# ---------------- clip values (SamNode.sampleSoldier) ----------------

def preorder(nodes, out=None):
    out = [] if out is None else out
    for n in nodes:
        out.append(n)
        preorder(n['children'], out)
    return out


def sample(keys, t):
    if not keys:
        return None
    if t <= keys[0][0]:
        return list(keys[0][1:4])
    for a, b in zip(keys, keys[1:]):
        if t <= b[0]:
            f = (t - a[0]) / max(1e-5, b[0] - a[0])
            return [a[i] + (b[i] - a[i]) * f for i in range(1, 4)]
    return list(keys[-1][1:4])


def values(clip_nodes, tick):
    """9 floats a node (p, r, s), the clip at this tick (SamNode.sampleSoldier: empty tracks -> 0 / scale 1)."""
    out = []
    t = max(0.0, tick) / 20.0
    for n in preorder(clip_nodes):
        tr = n['launch']
        p = sample(tr.get('p', []), t) or [0.0, 0.0, 0.0]
        r = sample(tr.get('r', []), t) or [0.0, 0.0, 0.0]
        s = sample(tr.get('s', []), t) or [1.0, 1.0, 1.0]
        if not (tr.get('p') or tr.get('r') or tr.get('s')):
            p, r, s = [0.0] * 3, [0.0] * 3, [1.0] * 3
        out.append(p + r + s)
    return np.array(out, dtype=float)


def wrap(a):
    return (a + 180.0) % 360.0 - 180.0


def rot(rest, v):
    x, y, z = (math.radians(rest[i] + v[i]) for i in range(3))
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return rz @ ry @ rx


def angle(a, b):
    c = (np.trace(a.T @ b) - 1.0) / 2.0
    return math.degrees(math.acos(max(-1.0, min(1.0, c))))


# ---------------- the Java rules ----------------

def smooth(u):
    return 0.0 if u <= 0 else 1.0 if u >= 1 else u * u * (3 - 2 * u)


def ease_mount(t):
    if t <= 0:
        return 0.0
    if t < MOUNT_PEAK_T:
        x = t / MOUNT_PEAK_T
        return MOUNT_PEAK * (1 - (1 - x) * (1 - x))
    if t < MOUNT_END:
        u = (t - MOUNT_PEAK_T) / (MOUNT_END - MOUNT_PEAK_T)
        e = 2 * u * u if u < 0.5 else 1 - 2 * (1 - u) * (1 - u)
        return MOUNT_PEAK - (MOUNT_PEAK - 1) * e
    return 1.0


def out_quad(t):
    x = min(1.0, max(0.0, t / LEAN_IN))
    return 1 - (1 - x) * (1 - x)


def blend_ticks(rests, mask, a, b):
    """SoldierRig.blendTicks: the largest turn between from and to over this layer's nodes, T = clamp(ceil(1.5 d / 30), 4, 8)."""
    d = max(angle(rot(rests[i], a[i, 3:6]), rot(rests[i], b[i, 3:6])) for i in range(len(rests)) if mask[i])
    return max(BLEND_MIN, min(BLEND_MAX, math.ceil(1.5 * d / 30.0 - 1e-9)))


def mix(frm, cur, w, mask):
    out = cur.copy()
    for i in range(len(mask)):
        if not mask[i]:
            continue
        for k in range(9):
            c, f = cur[i, k], frm[i, k]
            out[i, k] = f + wrap(c - f) * w if 3 <= k < 6 else f + (c - f) * w
    return out


def approach(cur, target, dt, max_per_tick=30.0, tau=0.5):
    diff = wrap(target - cur)
    step = diff * (1 - math.exp(-dt / tau))
    cap = max_per_tick * dt
    return cur + max(-cap, min(cap, step))


# ---------------- 1 loop clips ----------------

def loop_check(clips, rests):
    ok = True
    for name in LOOPS:
        n = 32
        worst, where = 0.0, None
        for i in range(n):
            a = values(clips[name]['nodes'], i / n * CYCLE_TICKS)
            b = values(clips[name]['nodes'], (i + 1) / n * CYCLE_TICKS)
            for j in range(len(rests)):
                d = angle(rot(rests[j], a[j, 3:6]), rot(rests[j], b[j, 3:6]))
                if d > worst:
                    worst, where = d, j
        good = worst <= 15.0 + 1e-6
        ok &= good
        print(f"  loop {name}: largest turn per 1/32 cycle {worst:.1f} deg (node {where}) (<= 15) {'ok' if good else 'FAIL'}")
    return ok


# ---------------- 2 layer transitions ----------------

def player(kind_clips, name, speed=None, start=0.0, from_aim=False):
    """The clip's tick as a function of time since the switch (ticks)."""
    if name in LOOPS:
        rate = speed / STRIDE[name] * CYCLE_TICKS
        return lambda t: (start + rate * t) % CYCLE_TICKS
    if name == 'hold':
        return lambda t: (start + t) % HOLD_LOOP
    if name == 'aim':
        return lambda t: SHOULDERED
    if name == 'reload':
        rate = RELOAD_LEN / (RELOAD_LEN - LOWER_FAST) if from_aim else 1.0
        return lambda t: min(RELOAD_LEN, start + rate * t)
    if name in ('signal', 'throw'):
        return lambda t: start + t
    return lambda t: 0.0   # stand, crouch, highready


def source_ticks(name):
    if name in LOOPS:
        return [i * CYCLE_TICKS / 8 for i in range(8)]
    if name == 'hold':
        return [i * HOLD_LOOP / 8 for i in range(8)]
    if name == 'reload':
        return [0, 8, 16, 24, 32, 40, 48, 56, 63]
    if name == 'signal':
        return [0, 4, 8, 11, 14, 17, 19]
    if name == 'throw':
        return [0, 2, 4, 5, 6, 8, 12, 17]
    if name == 'aim':
        return [SHOULDERED]
    return [0.0]


def curve_of(layer, frm, to):
    if layer == 'upper' and to == 'aim' and frm in ('hold', 'highready'):
        return 'mount'
    if layer == 'upper' and to == 'highready' and frm == 'aim':   # SOLDIER-ANIM2: the way back's curve only from the aim
        return 'outquad'
    return None


def peak_added(clips, rests, mask, frm, to, t0, speed, T, curve):
    """Largest added angular speed over the transition (deg/tick)."""
    snap = values(clips[frm]['nodes'], t0)
    tgt = player(clips, to, speed, 0.0, from_aim=(frm == 'aim'))
    span = MOUNT_END if curve == 'mount' else LEAN_IN if curve == 'outquad' else T
    worst = 0.0
    prev_d = prev_r = None
    t = 0.0
    while t <= span + DT + 1e-9:
        cur = values(clips[to]['nodes'], tgt(t))
        w = ease_mount(t) if curve == 'mount' else out_quad(t) if curve == 'outquad' else smooth(t / T)
        drawn = mix(snap, cur, w, mask)
        if prev_d is not None:
            for i in range(len(rests)):
                if not mask[i]:
                    continue
                wd = angle(rot(rests[i], prev_d[i, 3:6]), rot(rests[i], drawn[i, 3:6])) / DT
                wr = angle(rot(rests[i], prev_r[i, 3:6]), rot(rests[i], cur[i, 3:6])) / DT
                worst = max(worst, wd - wr)
        prev_d, prev_r = drawn, cur
        t += DT
    return worst


def pairs(kind_has, layer):
    names = [c for c in (('stand', 'run', 'walklow', 'strafel', 'strafer', 'crouch') if layer == 'lower'
                         else ('hold', 'aim', 'reload', 'highready', 'signal', 'throw')) if kind_has(c)]
    return [(a, b) for a in names for b in names if a != b]


def transitions(kind, clips, rests, masks, kind_has):
    ok, table = True, []
    for layer in ('lower', 'upper'):
        mask = masks[layer]
        for frm, to in pairs(kind_has, layer):
            curve = curve_of(layer, frm, to)
            need, worst_seen, formula_max = 0, 0.0, 0
            for t0 in source_ticks(frm):
                for speed in SPEED.get(to, [None]):
                    snap = values(clips[frm]['nodes'], t0)
                    first = values(clips[to]['nodes'], player(clips, to, speed, 0.0, frm == 'aim')(0.0))
                    T = blend_ticks(rests, mask, snap, first)
                    if to == 'signal':
                        T = min(T, SIGNAL_MAX)   # the renderer caps a blend into the sign (SoldierRigPlan.SIGNAL_BLEND_MAX)
                    formula_max = max(formula_max, T)
                    limit = LIMIT_CURVE if curve else LIMIT
                    cap = SIGNAL_MAX if to == 'signal' else TABLE_MAX
                    use = T
                    while True:
                        pk = peak_added(clips, rests, mask, frm, to, t0, speed, use, curve)
                        if pk <= limit or curve or use >= cap:
                            break
                        use += 1
                    worst_seen = max(worst_seen, pk)
                    if pk > limit:
                        ok = False
                        print(f"  {kind} {layer} {frm}->{to} from {t0:.0f} speed {speed}: added {pk:.1f} deg/tick at T {use} FAIL")
                    if use > T:
                        need = max(need, use)
            if need:
                table.append(f"{kind} {layer} {frm} {to} {need}")
    print(f"  {kind}: transitions checked; {len(table)} pairs need a longer blend")
    return ok, table


# ---------------- 3 lower transitions: the planted foot ----------------

def feet(rests, pivots, parents, idx, vals, leg_yaw):
    """World (model frame, legs turned by leg_yaw - Minecraft degrees, the model turns the other way) of both soles."""
    out = []
    for side in ('right', 'left'):
        m = np.eye(4)
        chain = []
        j = idx[f'{side}_shin']
        while j is not None:
            chain.append(j)
            j = parents[j]
        for j in reversed(chain):
            pv = np.array(pivots[j])
            loc = np.eye(4)
            loc[:3, :3] = rot(rests[j], vals[j, 3:6])
            t1 = np.eye(4)
            t1[:3, 3] = pv + vals[j, 0:3]
            t2 = np.eye(4)
            t2[:3, 3] = -pv
            m = m @ t1 @ loc @ t2
        sole = m @ np.array([pivots[idx[f'{side}_shin']][0], 0.0, pivots[idx[f'{side}_shin']][2], 1.0])
        a = math.radians(-leg_yaw)
        ry = np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
        out.append(ry @ sole[:3])
    return out


AXIS = {'run': np.array([0.0, 0.0, -1.0]), 'walklow': np.array([0.0, 0.0, -1.0]),
        'strafer': np.array([1.0, 0.0, 0.0]), 'strafel': np.array([-1.0, 0.0, 0.0])}


def event_slip(clips, rests, pivots, parents, idx, mask, frm, to, t0, speed, kind):
    """Accumulated planted-foot slip over one lower transition (T1)."""
    snap = values(clips[frm]['nodes'], t0)
    vel = AXIS[to] * speed if to in LOOPS else np.zeros(3)
    phase_tick = t0 if (to in LOOPS and frm in LOOPS) else 0.0
    first = values(clips[to]['nodes'], phase_tick)
    T = blend_ticks(rests, mask, snap, first)
    leg = 55.0 if kind == 'start' else 0.0
    body = np.zeros(3)
    acc = [0.0, 0.0]
    prev = None
    t = 0.0
    while t <= T + 1e-9:
        cur = values(clips[to]['nodes'], phase_tick)
        drawn = mix(snap, cur, smooth(t / T), mask)
        pts = [body + f for f in feet(rests, pivots, parents, idx, drawn, leg)]
        low = 0 if pts[0][1] <= pts[1][1] else 1
        planted = pts[low][1] <= 0.05
        if prev is not None and planted and prev[1] == low and prev[2]:
            acc[low] += float(np.hypot(*(pts[low] - prev[0][low])[[0, 2]]))
        prev = (pts, low, planted)
        body = body + vel * DT
        if to in LOOPS:
            phase_tick = (phase_tick + speed * DT / STRIDE[to] * CYCLE_TICKS) % CYCLE_TICKS
        if kind == 'start':
            leg = approach(leg, 0.0, DT)
        t += DT
    return max(acc)


def lower_events(clips, rests, pivots, parents, idx, mask):
    ok = True
    worst = {k: (0.0, '') for k in EVENT_LIMIT}
    for frm in ('stand', 'crouch', *LOOPS):
        for to in ('stand', 'crouch', *LOOPS):
            if frm == to:
                continue
            kind = ('start' if to in LOOPS else 'other') if frm in STATIC_LOWER else ('stop' if to in STATIC_LOWER else 'switch')
            for t0 in source_ticks(frm):
                for speed in SPEED.get(to, [0.0]):
                    v = event_slip(clips, rests, pivots, parents, idx, mask, frm, to, t0, speed, kind)
                    if v > worst[kind][0]:
                        worst[kind] = (v, f"{frm}->{to} from {t0:.1f} at {speed}")
    for k, (v, where) in worst.items():
        good = v <= EVENT_LIMIT[k]
        ok &= good
        print(f"  lower {k}: largest planted-foot slip per event {v:.3f} ({where}) (<= {EVENT_LIMIT[k]}) {'ok' if good else 'FAIL'}")
    return ok


def run(every, rig):
    good = True
    table = []
    for kind, clips in every.items():
        nodes = preorder(clips['hold']['nodes'])
        rests = [n['r'] for n in nodes]
        pivots = [n['p'] for n in nodes]
        idx = {n['name']: i for i, n in enumerate(nodes)}
        parents = [None] * len(nodes)
        for i, n in enumerate(nodes):
            for c in n['children']:
                parents[nodes.index(c)] = i
        upper = [False] * len(nodes)

        def mark(n, inside):
            inside = inside or n['name'] == 'spine'
            upper[idx[n['name']]] = inside
            for c in n['children']:
                mark(c, inside)
        for n in clips['hold']['nodes']:
            mark(n, False)
        masks = {'upper': upper, 'lower': [not u for u in upper]}
        print(f"{kind} (simulation):")
        if kind == 'rifle':   # the lower clips are the same for every kind (same legs)
            good &= loop_check(clips, rests)
            good &= lower_events(clips, rests, pivots, parents, idx, masks['lower'])
        ok, t = transitions(kind, clips, rests, masks, lambda c, k=kind: rig.has(k, c))
        good &= ok
        table += t
    text = ''.join(line + '\n' for line in table)
    path = rig.ROOT / 'tools/ai/soldier-tests/rig_blend.txt'
    if '--check' in __import__('sys').argv:
        same = path.exists() and path.read_text() == text
        print(f"rig_blend.txt: {'same' if same else 'DIFFERS / missing'}")
        good &= same
    else:
        path.write_text(text)
        print(f"rig_blend.txt: {len(table)} entries written")
    return good
