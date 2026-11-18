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

# SOLDIER-ANIM2 (card r8, review M4; r8-2 review: battle2w steady run median 0.193, p95 0.258, p99 0.26, max 0.307): run the
# median and p99, strafe p95 0.32, walk low 0.15; the rated speed of each loop is the last of its list
SPEED = {'run': [0.19, 0.26], 'walklow': [0.15], 'strafel': [0.16, 0.32], 'strafer': [0.16, 0.32]}
SLEW_LIMIT, CURVE_LIMIT, SLEW_DONE, SLEW_TICKS = 30.0, 32.0, 0.5, 10.0
# SoldierRigPlan.SWITCH_PHASE: the phase added when the gait switches between forward and sideways loops (review r8 S2)
SWITCH_PHASE = {'side': 0.625, 'forward': 0.0, 'reverse': 0.3125}   # SoldierRigPlan.SWITCH_SIDE / SWITCH_FORWARD / SWITCH_REVERSE
HOLD_TICKS = 2.5   # r8 (battle2): ticks an AI soldier keeps the source's speed after a gait switch
DRAG = 0.6 * 0.91   # vanilla: ground friction x air drag, the speed kept per tick


def switch_class(frm, to):
    """Which phase shift a loop -> loop switch takes: forward <-> sideways, run <-> walk low, left <-> right."""
    side = ('strafel', 'strafer')
    if (frm in side) != (to in side):
        return 'side'
    return 'reverse' if frm in side else 'forward'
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


def start_limit(turn):
    """Card r8: a start whose legs turn more than 55 degrees: min(0.9, 0.6 + 0.35 * rad(turn - 55))."""
    return EVENT_LIMIT['start'] if turn <= 55 else min(0.9, 0.6 + 0.35 * math.radians(turn - 55))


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


# ---------------- SoldierRig.slew (card r8) ----------------

def quat(rest, v):
    x, y, z = (math.radians(rest[i] + v[i]) / 2 for i in range(3))
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return np.array([cz * cy * cx + sz * sy * sx, cz * cy * sx - sz * sy * cx, cz * sy * cx + sz * cy * sx, sz * cy * cx - cz * sy * sx])


def slerp(a, b, t):
    d = float(a @ b)
    if d < 0:
        b, d = -b, -d
    if d > 0.9995:
        r = (1 - t) * a + t * b
    else:
        th = math.acos(d)
        r = (math.sin((1 - t) * th) * a + math.sin(t * th) * b) / math.sin(th)
    return r / np.linalg.norm(r)


def euler_near(q, rest, near):
    w, x, y, z = q
    r20, r21, r22 = 2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y)
    r10, r00, r01, r11 = 2 * (x * y + w * z), 1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 1 - 2 * (x * x + z * z)
    ay = math.asin(max(-1, min(1, -r20)))
    ref = [rest[i] + near[i] for i in range(3)]
    if abs(math.cos(ay)) < 1e-6:
        az = math.radians(ref[2])
        ax = az + math.atan2(r01, r11) if ay > 0 else -az + math.atan2(-r01, r11)
    else:
        ax, az = math.atan2(r21, r22), math.atan2(r10, r00)
    s1 = [math.degrees(ax), math.degrees(ay), math.degrees(az)]
    s2 = [s1[0] + 180, 180 - s1[1], s1[2] + 180]
    s1 = [ref[k] + wrap(s1[k] - ref[k]) for k in range(3)]
    s2 = [ref[k] + wrap(s2[k] - ref[k]) for k in range(3)]
    e = s1 if sum(abs(s1[k] - ref[k]) for k in range(3)) <= sum(abs(s2[k] - ref[k]) for k in range(3)) else s2
    return [e[k] - rest[k] for k in range(3)]


def slew(last, out, ref_now, ref_prev, mask, rests, dt, max_add):
    """SoldierRig.slew: out limited in place; returns the largest turn left to the target."""
    left = 0.0
    for i in range(len(mask)):
        if not mask[i]:
            continue
        allowed = angle(rot(rests[i], ref_prev[i, 3:6]), rot(rests[i], ref_now[i, 3:6])) + max_add * max(0.0, dt)
        act = angle(rot(rests[i], last[i, 3:6]), rot(rests[i], out[i, 3:6]))
        if act > allowed + 1e-4:
            want = out[i].copy()
            qa, qb = quat(rests[i], last[i, 3:6]), quat(rests[i], want[3:6])
            f, ok = allowed / act, False
            for _ in range(12):
                e = euler_near(slerp(qa, qb, f), rests[i], want[3:6])
                out[i, 0:3] = last[i, 0:3] + (want[0:3] - last[i, 0:3]) * f
                out[i, 3:6] = e
                out[i, 6:9] = last[i, 6:9] + (want[6:9] - last[i, 6:9]) * f
                if angle(rot(rests[i], last[i, 3:6]), rot(rests[i], out[i, 3:6])) <= allowed + 1e-3:
                    ok = True
                    break
                f *= 0.5
            if not ok:
                out[i] = last[i]
        left = max(left, angle(rot(rests[i], out[i, 3:6]), rot(rests[i], ref_now[i, 3:6])))
    return left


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


def live_source(frm, t0, speed, to=None):
    """Card r8 (SoldierRigPlan.liveSource): a loop source keeps playing under the lower blend, advanced as the renderer does - by the
    movement along its own axis in the legs' frame (the legs turned to the target's axis: the same speed forward <-> forward and
    left <-> right; across, forward <-> sideways, none - code review S5); None - frozen (a static source, or no movement)."""
    if frm not in LOOPS or not speed or (to in LOOPS and switch_class(frm, to) == 'side'):
        return None
    rate = speed / STRIDE[frm] * CYCLE_TICKS
    return lambda t: (t0 + rate * t) % CYCLE_TICKS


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


def peak_added(clips, rests, mask, frm, to, t0, speed, T, curve, src=None):
    """Largest added angular speed over the transition (deg/tick); src: the live source's tick by time (live_source)."""
    snap = values(clips[frm]['nodes'], t0)
    tgt = player(clips, to, speed, 0.0, from_aim=(frm == 'aim'))
    span = MOUNT_END if curve == 'mount' else LEAN_IN if curve == 'outquad' else T
    worst = 0.0
    prev_d = prev_r = None
    t = 0.0
    while t <= span + DT + 1e-9:
        cur = values(clips[to]['nodes'], tgt(t))
        snap_prev = snap
        if src:
            snap = values(clips[frm]['nodes'], src(t))
        w = ease_mount(t) if curve == 'mount' else out_quad(t) if curve == 'outquad' else smooth(t / T)
        drawn = mix(snap, cur, w, mask)
        if prev_d is not None:
            # r8: a live source - the reference is both clips at this weight (SoldierRig.liveRef)
            ref_now, ref_p = (drawn, mix(snap_prev, prev_r, w, mask)) if src else (cur, prev_r)
            for i in range(len(rests)):
                if not mask[i]:
                    continue
                wd = angle(rot(rests[i], prev_d[i, 3:6]), rot(rests[i], drawn[i, 3:6])) / DT
                wr = angle(rot(rests[i], ref_p[i, 3:6]), rot(rests[i], ref_now[i, 3:6])) / DT
                worst = max(worst, wd - wr)
        prev_d, prev_r = drawn, cur
        t += DT
    return worst


def slewed_blend(clips, rests, mask, snap, to, tick_of, T, curve, limit, frm=None, src=None):
    """The renderer's blend with the slew limit (card r8): (largest added angular speed, ticks it took, ended by the time limit);
    src: a live source's tick by time (clip frm)."""
    span = MOUNT_END if curve == 'mount' else LEAN_IN if curve == 'outquad' else T
    last, ref_prev = snap.copy(), values(clips[to]['nodes'], tick_of(0.0))
    worst, t = 0.0, 0.0
    while True:
        cur = values(clips[to]['nodes'], tick_of(t))
        snap_prev = snap
        if src:
            snap = values(clips[frm]['nodes'], src(t))
        w = ease_mount(t) if curve == 'mount' else out_quad(t) if curve == 'outquad' else smooth(t / T)
        drawn = mix(snap, cur, w, mask)
        ref_now, ref_p = (drawn.copy(), mix(snap_prev, ref_prev, w, mask)) if src else (cur, ref_prev)
        left = slew(last, drawn, ref_now, ref_p, mask, rests, DT if t > 0 else 0.0, limit)
        if t > 0:
            for i in range(len(rests)):
                if mask[i]:
                    wd = angle(rot(rests[i], last[i, 3:6]), rot(rests[i], drawn[i, 3:6])) / DT
                    wr = angle(rot(rests[i], ref_p[i, 3:6]), rot(rests[i], ref_now[i, 3:6])) / DT
                    worst = max(worst, wd - wr)
        if t >= span and left <= SLEW_DONE:
            return worst, t, False
        if t > max(span, T) + SLEW_TICKS:
            return worst, t, True
        last, ref_prev = drawn, cur
        t += DT


def chains(clips, rests, mask):
    """Lower chains (review r8 M4): standing -> loop B for t1 ticks -> loop C, the second blend from the first's middle, the phase
    carried (and shifted) as the renderer does; slewed. Largest added angular speed and blends ended by the time limit."""
    worst, timeouts, n = 0.0, 0, 0
    for a in STATIC_LOWER:
        for b in LOOPS:
            for c in LOOPS:
                if b == c:
                    continue
                for t1 in (0.5, 1.0, 1.5):
                    vb, vc = SPEED[b][-1], SPEED[c][-1]
                    snap = values(clips[a]['nodes'], 0.0)
                    Tb = blend_ticks(rests, mask, snap, values(clips[b]['nodes'], 0.0))
                    rate_b = vb / STRIDE[b] * CYCLE_TICKS
                    last, ref_prev, t = snap.copy(), values(clips[b]['nodes'], 0.0), 0.0
                    while t < t1 - 1e-9:   # the first blend, slewed, for t1 ticks
                        t += DT
                        cur = values(clips[b]['nodes'], rate_b * t % CYCLE_TICKS)
                        drawn = mix(snap, cur, smooth(t / Tb), mask)
                        slew(last, drawn, cur, ref_prev, mask, rests, DT, SLEW_LIMIT)
                        last, ref_prev = drawn, cur
                    phase_b = rate_b * t1 / CYCLE_TICKS % 1.0
                    shift = SWITCH_PHASE[switch_class(b, c)]
                    start = (phase_b + shift) % 1.0 * CYCLE_TICKS
                    rate_c = vc / STRIDE[c] * CYCLE_TICKS
                    Tc = blend_ticks(rests, mask, last, values(clips[c]['nodes'], start))
                    pk, _, out = slewed_blend(clips, rests, mask, last, c, lambda tt: (start + rate_c * tt) % CYCLE_TICKS, Tc, None, SLEW_LIMIT)
                    worst, timeouts, n = max(worst, pk), timeouts + out, n + 1
    return worst, timeouts, n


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
                    src = live_source(frm, t0, speed, to) if layer == 'lower' else None
                    while True:
                        pk = peak_added(clips, rests, mask, frm, to, t0, speed, use, curve, src)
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
    # with the slew limit (card r8): every pair at its final length, and the lower chains - added speed within the limit, no
    # blend ended by the time limit
    worst_s, outs = 0.0, 0
    for layer in ('lower', 'upper'):
        mask = masks[layer]
        need = {(r.split()[2], r.split()[3]): int(r.split()[4]) for r in table if r.split()[1] == layer}
        for frm, to in pairs(kind_has, layer):
            curve = curve_of(layer, frm, to)
            for t0 in source_ticks(frm):
                for speed in SPEED.get(to, [None]):
                    snap = values(clips[frm]['nodes'], t0)
                    tick_of = (lambda pl: (lambda tt: pl(tt)))(player(clips, to, speed, 0.0, frm == 'aim'))
                    T = max(blend_ticks(rests, mask, snap, values(clips[to]['nodes'], tick_of(0.0))), need.get((frm, to), 0))
                    if to == 'signal':
                        T = min(T, SIGNAL_MAX)
                    src = live_source(frm, t0, speed, to) if layer == 'lower' else None
                    pk, _, out = slewed_blend(clips, rests, mask, snap, to, tick_of, T, curve, LIMIT_CURVE if curve else LIMIT, frm, src)
                    worst_s, outs = max(worst_s, pk), outs + out
    cw, cout, cn = chains(clips, rests, masks['lower']) if kind == 'rifle' else (0.0, 0, 0)
    good = worst_s <= LIMIT_CURVE + 0.05 and cw <= LIMIT + 0.05 and outs == 0 and cout == 0
    ok &= good
    print(f"  {kind}: transitions checked; {len(table)} pairs need a longer blend; slewed: largest added {worst_s:.1f}, chains ({cn}) "
          f"{cw:.1f}, ended by the time limit {outs + cout} {'ok' if good else 'FAIL'}")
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


def event_slip(clips, rests, pivots, parents, idx, mask, frm, to, t0, v_from, v_to, kind, leg0=0.0, shift=0.0, hold=0.0):
    """Accumulated planted-foot slip over one lower transition (card 4.4 / T1, r8): the body's velocity goes from the source's
    (its axis at v_from; none standing) to the target's over the blend; the drawn pose blends and slews as the renderer does;
    a start's legs turn back from leg0. Returns (slip, ticks the blend took)."""
    snap = values(clips[frm]['nodes'], t0)
    src_tick = t0   # card r8: a loop source keeps playing, advanced by the body's speed (SoldierRigPlan.liveSource)
    v0 = AXIS[frm] * v_from if frm in LOOPS else np.zeros(3)
    v1 = AXIS[to] * v_to if to in LOOPS else np.zeros(3)
    if to in LOOPS and frm in LOOPS:
        phase_tick = (t0 + shift * CYCLE_TICKS) % CYCLE_TICKS
    else:
        phase_tick = 0.0
    first = values(clips[to]['nodes'], phase_tick)
    T = blend_ticks(rests, mask, snap, first)
    leg = leg0
    body = np.zeros(3)
    acc = [0.0, 0.0]
    prev = None
    last = snap.copy()
    ref_prev = first
    t = 0.0
    while True:
        cur = values(clips[to]['nodes'], phase_tick)
        snap_prev = snap
        if frm in LOOPS:
            snap = values(clips[frm]['nodes'], src_tick)
        w = smooth(t / T)
        drawn = mix(snap, cur, w, mask)
        ref_now, ref_p = (drawn.copy(), mix(snap_prev, ref_prev, w, mask)) if frm in LOOPS else (cur, ref_prev)
        left = slew(last, drawn, ref_now, ref_p, mask, rests, DT if t > 0 else 0.0, SLEW_LIMIT)
        pts = [body + f for f in feet(rests, pivots, parents, idx, drawn, leg)]
        low = 0 if pts[0][1] <= pts[1][1] else 1
        planted = pts[low][1] <= 0.05
        if prev is not None and planted and prev[1] == low and prev[2]:
            acc[low] += float(np.hypot(*(pts[low] - prev[0][low])[[0, 2]]))
        prev = (pts, low, planted)
        if t >= T and left <= SLEW_DONE or t > T + SLEW_TICKS:
            break
        last, ref_prev = drawn, cur
        # vanilla's own inertia: the speed closes in on the new one by x0.546 a tick; r8 (battle2): an AI soldier often keeps the
        # source's speed for a few ticks after the switch (hold)
        vel = v1 + (v0 - v1) * DRAG ** max(0.0, t - hold)
        body = body + vel * DT
        if to in LOOPS:
            phase_tick = (phase_tick + float(np.linalg.norm(vel)) * DT / STRIDE[to] * CYCLE_TICKS) % CYCLE_TICKS
        if frm in LOOPS:   # the renderer: the movement along the source's own axis in the legs' frame (code review S5)
            along = float(np.dot(vel, AXIS[frm]))
            src_tick = (src_tick + (abs(along) if frm in ('strafel', 'strafer') else along) * DT / STRIDE[frm] * CYCLE_TICKS) % CYCLE_TICKS
        if kind == 'start':
            leg = approach(leg, 0.0, DT)
        t += DT
    return max(acc), t > T + SLEW_TICKS


def live_ref_bound(clips, rests, mask, n_ticks=40):
    """Card review r8-2 M1: the live source's reference (SoldierRig.liveRef: both lower clips mixed at a fixed weight) must not
    itself jump - for every loop source and other lower target over a tick grid: no Euler component of a lower node differs by
    150 degrees or more (the per-component mix would flip), and the fixed-weight mix's own turn between neighbouring frames is at
    most the larger of the two clips' own turns (+0.05). Returns (ok, largest difference, largest excess)."""
    lower = ('stand', 'run', 'walklow', 'strafel', 'strafer', 'crouch')
    low = [i for i in range(len(mask)) if mask[i]]
    cache = {c: [values(clips[c]['nodes'], k * CYCLE_TICKS / n_ticks) for k in range(n_ticks)] for c in lower}
    diff = excess = 0.0
    for a in LOOPS:
        for b in lower:
            if a == b:
                continue
            for i in range(n_ticks):
                a0, a1 = cache[a][i], cache[a][(i + 1) % n_ticks]
                for j in range(0, n_ticks, 2):
                    b0, b1 = cache[b][j], cache[b][(j + 1) % n_ticks] if b in LOOPS else cache[b][j]
                    for n in low:
                        diff = max(diff, max(abs(wrap(b0[n, k] - a0[n, k])) for k in range(3, 6)))
                    for w in (0.25, 0.5, 0.75):
                        m0, m1 = mix(a0, b0, w, mask), mix(a1, b1, w, mask)
                        for n in low:
                            own = angle(rot(rests[n], m0[n, 3:6]), rot(rests[n], m1[n, 3:6]))
                            sa = angle(rot(rests[n], a0[n, 3:6]), rot(rests[n], a1[n, 3:6]))
                            sb = angle(rot(rests[n], b0[n, 3:6]), rot(rests[n], b1[n, 3:6]))
                            excess = max(excess, own - max(sa, sb))
    return diff < 150 and excess <= 0.05, diff, excess


def lower_events(clips, rests, pivots, parents, idx, mask, shift=None, quiet=False):
    """Every lower transition at the rated speeds; starts with the legs turning back from 0..180 degrees."""
    shift = SWITCH_PHASE if shift is None else shift
    ok = True
    worst = {k: (0.0, '', 0.0) for k in EVENT_LIMIT}
    long_blends = 0
    for frm in ('stand', 'crouch', *LOOPS):
        for to in ('stand', 'crouch', *LOOPS):
            if frm == to:
                continue
            kind = ('start' if to in LOOPS else 'other') if frm in STATIC_LOWER else ('stop' if to in STATIC_LOWER else 'switch')
            sh = shift[switch_class(frm, to)] if kind == 'switch' else 0.0
            for t0 in source_ticks(frm):
                for v_to in SPEED.get(to, [0.0]):
                    # a stop shows only once the walk animation has settled (the renderer's 'moving' is off): the body is still
                    v_from = SPEED[frm][-1] if frm in LOOPS and kind != 'stop' else 0.0
                    for leg0, hold in [(lg, 0.0) for lg in ((0.0, 55.0, 90.0, 135.0, 180.0) if kind == 'start' else (0.0,))] \
                            + ([(0.0, HOLD_TICKS)] if kind == 'switch' else []):
                        v, took = event_slip(clips, rests, pivots, parents, idx, mask, frm, to, t0, v_from, v_to, kind, leg0, sh, hold)
                        lim = start_limit(leg0) if kind == 'start' else EVENT_LIMIT[kind]
                        long_blends += took
                        if v / lim > worst[kind][0] / max(1e-9, worst[kind][2] or 1):
                            worst[kind] = (v, f"{frm}->{to} from {t0:.1f} at {v_to} legs {leg0:.0f} hold {hold}", lim)
    for k, (v, where, lim) in worst.items():
        lim = lim or EVENT_LIMIT[k]
        good = v <= lim
        ok &= good
        if not quiet:
            print(f"  lower {k}: worst planted-foot slip per event against its limit {v:.3f} ({where}) (<= {lim:.2f}) {'ok' if good else 'FAIL'}")
    if not quiet:
        print(f"  lower transitions ended by the time limit: {long_blends} (0 expected)")
    return ok and long_blends == 0, worst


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
        if kind == 'rifle':   # the lower clips are the same for every kind (same legs); the chains run with the rifle's transitions
            good &= loop_check(clips, rests)
            good &= lower_events(clips, rests, pivots, parents, idx, masks['lower'])[0]
            lr_ok, lr_diff, lr_excess = live_ref_bound(clips, rests, masks['lower'])
            print(f"  live source reference: largest component difference {lr_diff:.1f} (< 150), fixed-weight mix's own turn over the "
                  f"larger clip's {lr_excess:.2f} (<= 0.05) {'ok' if lr_ok else 'FAIL'}")
            good &= lr_ok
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
