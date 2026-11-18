#!/usr/bin/env python3
"""SOLDIER-ANIM (stage 1, sample): derives the rifleman's new-skeleton models from the delivered ones.

New skeleton (card 4.2): root -> pelvis -> {right_leg (thigh) -> right_shin, left_leg -> left_shin, spine -> torso (body, head,
arms as before) -> weapon -> magazine}. The legs' boxes are cut at the knee (half the leg height); pelvis and spine are empty
pivots with no keys; the weapon moves from root to under torso and its rest rotation and every key are re-expressed in torso's
frame (world = torso_world * local), so that it is drawn where it was. The other nodes keep their pivots, rests and keys.
Writes src/main/resources/assets/radaraddon/sam_models/soldier_rifle_rigs_<pose>.json and textures/sam/soldier_rifle_rigs_<pose>.png
(a copy of the rifleman's texture: the four delivered ones are the same file).

SamNode's transform (SamNode.draw / drawSoldier): T(pivot + pos) * Rz(rz) * Ry(ry) * Rx(rx) * S * T(-pivot), rotation = rest + key
(degrees), keys linear in time per axis ([t, x, y, z]; before the first / after the last: held).
Usage: python3 tools/ai/build_soldier_rig.py [--check]
  --check: rebuild in memory, compare with the files on disk, and verify the weapon's world transform against the old models
  at every key time (<= 1e-3) and every key midpoint (<= 1e-2): max element difference of the 4x4 world matrices (blocks).
"""
import copy
import json
import math
import pathlib
import shutil
import sys

import numpy as np

ROOT = pathlib.Path(__file__).resolve().parents[2]
MODELS = ROOT / "src/main/resources/assets/radaraddon/sam_models"
TEX = ROOT / "src/main/resources/assets/radaraddon/textures/sam"
POSES = ["hold", "walk", "aim", "reload"]
KIND = "rifle"
OUT = "soldier_rifle_rigs_{}"
KEY_TOL, MID_TOL = 1e-3, 1e-2


# ---------------- math (SamNode's convention) ----------------

def rot(axis, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    m = np.eye(4)
    if axis == 'x':
        m[1:3, 1:3] = [[c, -s], [s, c]]
    elif axis == 'y':
        m[0, 0], m[0, 2], m[2, 0], m[2, 2] = c, s, -s, c
    else:
        m[0:2, 0:2] = [[c, -s], [s, c]]
    return m


def trans(v):
    m = np.eye(4)
    m[0:3, 3] = v
    return m


def sample(keys, t):
    """SamTrack.sample for the three axes; None for an empty track."""
    if not keys:
        return None
    if t <= keys[0][0]:
        return list(keys[0][1:4])
    for a, b in zip(keys, keys[1:]):
        if t <= b[0]:
            f = (t - a[0]) / max(1e-5, b[0] - a[0])
            return [a[i] + (b[i] - a[i]) * f for i in range(1, 4)]
    return list(keys[-1][1:4])


def local(node, t):
    tr = node.get('launch', {})
    p = sample(tr.get('p', []), t) or [0, 0, 0]
    r = sample(tr.get('r', []), t) or [0, 0, 0]
    s = sample(tr.get('s', []), t) or [1, 1, 1]
    pv = node['p']
    rx, ry, rz = (node['r'][i] + r[i] for i in range(3))
    return (trans([pv[i] + p[i] for i in range(3)]) @ rot('z', rz) @ rot('y', ry) @ rot('x', rx)
            @ np.diag([s[0], s[1], s[2], 1.0]) @ trans([-v for v in pv]))


def worlds(nodes, t, parent=np.eye(4), out=None):
    out = {} if out is None else out
    for n in nodes:
        m = parent @ local(n, t)
        out[n['name']] = m
        worlds(n['children'], t, m, out)
    return out


def euler_zyx(r):
    """Angles (x, y, z) degrees with r = Rz * Ry * Rx."""
    sy = -r[2, 0]
    sy = max(-1.0, min(1.0, sy))
    y = math.asin(sy)
    if abs(sy) < 0.999999:
        x = math.atan2(r[2, 1], r[2, 2])
        z = math.atan2(r[1, 0], r[0, 0])
    else:   # gimbal lock: put it all in x
        x = math.atan2(-r[1, 2], r[1, 1])
        z = 0.0
    return [math.degrees(x), math.degrees(y), math.degrees(z)]


def unwrap(prev, cur):
    return [c + 360.0 * round((p - c) / 360.0) for p, c in zip(prev, cur)]


# ---------------- tree edits ----------------

def find(nodes, name):
    for n in nodes:
        if n['name'] == name:
            return n
        f = find(n['children'], name)
        if f:
            return f
    return None


def empty_node(name, pivot, children):
    return {'name': name, 'cell': 0, 'p': list(pivot), 'r': [0, 0, 0], 'ready': {'p': [], 'r': [], 's': []},
            'launch': {'p': [], 'r': [], 's': []}, 'q': [], 'children': children}


def cut_leg(leg, knee):
    """Thigh keeps the leg's keys and the faces above the knee; a new shin child (no keys) takes those below; caps at the cut."""
    above, below = [], []
    for q in leg['q']:
        ys = [q[i * 8 + 1] for i in range(4)]
        ny = q[6]
        if abs(ny - 1) < 1e-6:
            above.append(q)
            cap = list(q)
            for i in range(4):
                cap[i * 8 + 1] = knee
            below.append(cap)   # shin top cap, the top face's look
        elif abs(ny + 1) < 1e-6:
            below.append(q)
            cap = list(q)
            for i in range(4):
                cap[i * 8 + 1] = knee
            above.append(cap)   # thigh bottom cap, the sole's look
        else:
            lo, hi = min(ys), max(ys)
            if hi <= knee + 1e-6:
                below.append(q)
                continue
            if lo >= knee - 1e-6:
                above.append(q)
                continue
            for part, (a, b) in ((above, (knee, hi)), (below, (lo, knee))):
                nq = list(q)
                for i in range(4):
                    y = q[i * 8 + 1]
                    # this vertex moves to the part's edge on its side; u, v follow along the face's height
                    ny_ = b if abs(y - hi) < 1e-6 else a if abs(y - lo) < 1e-6 else y
                    f = (ny_ - y) / (hi - lo)
                    # the matching vertex at the other height on the same edge
                    j = next(k for k in range(4) if k != i and abs(q[k * 8] - q[i * 8]) < 1e-6 and abs(q[k * 8 + 2] - q[i * 8 + 2]) < 1e-6)
                    du, dv = q[j * 8 + 3] - q[i * 8 + 3], q[j * 8 + 4] - q[i * 8 + 4]
                    dy = q[j * 8 + 1] - y
                    nq[i * 8 + 1] = ny_
                    if abs(dy) > 1e-9:
                        nq[i * 8 + 3] = q[i * 8 + 3] + du * (ny_ - y) / dy
                        nq[i * 8 + 4] = q[i * 8 + 4] + dv * (ny_ - y) / dy
                part.append(nq)
    shin_name = leg['name'].replace('_leg', '_shin')
    shin = empty_node(shin_name, [leg['p'][0], knee, leg['p'][2]], [])
    shin['q'] = below
    leg['q'] = above
    leg['children'] = leg['children'] + [shin]
    return leg


def reparent_weapon(old_nodes, torso_new, weapon):
    """weapon world (old: under root) == torso_world * new_local; rest = local at the first key time, keys = the rest."""
    times = sorted({k[0] for tr in ('p', 'r') for k in weapon['launch'][tr]} | {k[0] for tr in ('p', 'r') for k in torso_new['launch'][tr]})
    if not times:
        times = [0.0]
    pv = np.array(weapon['p'])
    eul, pos, prev = [], [], None
    for t in times:
        w = worlds(old_nodes, t)
        loc = np.linalg.inv(w['torso']) @ w['weapon']
        r = loc[0:3, 0:3]
        e = euler_zyx(r)
        if prev is not None:
            e = unwrap(prev, e)
        prev = e
        tpos = loc[0:3, 3] - pv + r @ pv   # T(pv + pos) R T(-pv): translation = pv + pos - R pv
        eul.append(e)
        pos.append(list(tpos))
    rest = eul[0]
    weapon['r'] = rest
    weapon['launch']['r'] = [[t] + [e[i] - rest[i] for i in range(3)] for t, e in zip(times, eul)]
    weapon['launch']['p'] = [[t] + list(p) for t, p in zip(times, pos)]
    return weapon


def build(pose):
    src = json.loads((MODELS / f"soldier_{KIND}_{pose}.json").read_text())
    old = src['nodes']
    nodes = copy.deepcopy(old)
    root = nodes[0]
    kids = {c['name']: c for c in root['children']}
    torso, weapon = kids['torso'], kids['weapon']
    legs = [kids['right_leg'], kids['left_leg']]
    leg_top = legs[0]['p'][1]
    knee = leg_top / 2
    for leg in legs:
        cut_leg(leg, knee)
    weapon = reparent_weapon(old, torso, weapon)
    torso['children'].append(weapon)
    spine = empty_node('spine', [0, leg_top, 0], [torso])
    pelvis = empty_node('pelvis', [0, leg_top, 0], legs + [spine])
    root['children'] = [pelvis]
    return {'nodes': nodes}, old



# ---------------- placeholder lower-layer clips (card 4.3) ----------------
# Each loop clip is one full stride cycle over CYCLE seconds of clip time (phase 0..1 -> t = phase * CYCLE); the left foot goes
# down at phase 0, the right at 0.5. A foot on the ground slides back in a straight line at the body's speed (no foot slide by
# construction: stride = 4 * reach per cycle), then swings forward lifted. Hip and knee from the same two-bone IK as SoldierIk.
CYCLE = 1.0
KEYS = 32
LOWER_CLIPS = {
    # name: (kind, reach (blocks, half a step), lift, pelvis drop, crouch foot offsets)
    'stand': ('still', 0.0, 0.0, 0.0),
    'run': ('forward', 0.30, 0.18, 0.06),
    'walklow': ('forward', 0.20, 0.08, 0.14),
    'strafel': ('side', 0.16, 0.08, 0.10),
    'strafer': ('side', 0.16, 0.08, 0.10),
    'crouch': ('crouch', 0.0, 0.0, 0.30),
}
STRIDE = {name: 4 * v[1] for name, v in LOWER_CLIPS.items()}   # blocks per cycle (SoldierGait.advance)


def ik(thigh, shin, forward, down):
    """SoldierIk.twoBone: (hipX, kneeX) degrees; kneeX <= 0."""
    d = math.hypot(forward, down)
    phi = math.atan2(forward, down)
    if d >= thigh + shin - 1e-9 or d < 1e-9:
        return math.degrees(phi), 0.0
    d = max(d, abs(thigh - shin) + 1e-9)
    alpha = math.acos(max(-1, min(1, (thigh * thigh + d * d - shin * shin) / (2 * thigh * d))))
    inner = math.acos(max(-1, min(1, (thigh * thigh + shin * shin - d * d) / (2 * thigh * shin))))
    return math.degrees(phi + alpha), -math.degrees(math.pi - inner)


def foot_path(phase, reach, lift):
    """(along, up) of one foot at this phase (0: just down, forward); stance 0..0.5 slides back, swing 0.5..1 comes forward."""
    if phase < 0.5:
        return reach - 4 * reach * phase, 0.0
    u = (phase - 0.5) * 2
    return -reach + 2 * reach * u, lift * math.sin(math.pi * u)


def lower_keys(name, hip_y, thigh, shin):
    kind, reach, lift, drop = LOWER_CLIPS[name]
    keys = {k: {'p': [], 'r': []} for k in ('pelvis', 'right_leg', 'left_leg', 'right_shin', 'left_shin')}
    n = KEYS if kind in ('forward', 'side') else 1
    for i in range(n + (1 if n > 1 else 0)):
        ph = i / KEYS if n > 1 else 0.0
        t = round(ph * CYCLE, 5)
        bob = -drop - (0.02 * abs(math.cos(2 * math.pi * ph)) if kind in ('forward', 'side') else 0.0)
        keys['pelvis']['p'].append([t, 0.0, bob, 0.0])
        keys['pelvis']['r'].append([t, 0.0, 0.0, 0.0])
        down0 = hip_y + bob
        for side, off in (('left', 0.0), ('right', 0.5)):
            if kind == 'still':
                hx, kx, rz = 0.0, 0.0, 0.0
            elif kind == 'crouch':
                fwd = 0.12 if side == 'left' else -0.08
                hx, kx = ik(thigh, shin, fwd, down0)
                rz = 0.0
            else:
                along, up = foot_path((ph + off) % 1.0, reach, lift)
                if kind == 'forward':
                    hx, kx = ik(thigh, shin, along, down0 - up)
                    rz = 0.0
                else:
                    # sideways: the leg tilts in the frontal plane (Rz: + moves the foot to +x, the model's right);
                    # strafing right (+x) the planted foot slides to -x relative to the hip
                    lat = along if name == 'strafer' else -along
                    # the leg's length to the foot in the tilted plane, then the tilt: the foot lands exactly (lat, -(down - up))
                    hx, kx = ik(thigh, shin, 0.0, math.hypot(down0 - up, lat))
                    rz = math.degrees(math.atan2(lat, down0 - up))
            # the thigh node's rest is 0; tracks carry the whole rotation (x for swing, z for the side step)
            keys[f'{side}_leg']['r'].append([t, hx, 0.0, rz])
            keys[f'{side}_leg']['p'].append([t, 0.0, 0.0, 0.0])
            keys[f'{side}_shin']['r'].append([t, kx, 0.0, 0.0])
            keys[f'{side}_shin']['p'].append([t, 0.0, 0.0, 0.0])
    return keys


def build_lower(name, base_nodes):
    nodes = copy.deepcopy(base_nodes)
    leg = find(nodes, 'right_leg')
    hip_y = leg['p'][1]
    thigh, shin = hip_y - find(nodes, 'right_shin')['p'][1], find(nodes, 'right_shin')['p'][1]
    for node, tr in lower_keys(name, hip_y, thigh, shin).items():
        nd = find(nodes, node)
        nd['launch'] = {'p': tr['p'], 'r': tr['r'], 's': []}
    return {'nodes': nodes}


def foot_world(nodes, side, t):
    """The sole's centre (x, y, z) in model space: the shin's pivot carried down by its length."""
    w = worlds(nodes, t)
    shin = find(nodes, f'{side}_shin')
    v = np.array([shin['p'][0], 0.0, shin['p'][2], 1.0])
    return (w[f'{side}_shin'] @ v)[0:3]


def check_lower(name, clip):
    """Foot slide in clip space: the lowest foot's horizontal speed against the body's (blocks per cycle = STRIDE)."""
    kind = LOWER_CLIPS[name][0]
    if kind not in ('forward', 'side'):
        return True
    nodes = clip['nodes']
    worst, n = 0.0, 64
    body_step = STRIDE[name] / n   # the body moves this far per sample; a planted foot moves back as far
    axis = 2 if kind == 'forward' else 0
    sign = 1.0 if kind == 'forward' else (-1.0 if name == 'strafer' else 1.0)
    for i in range(n):
        t0, t1 = i / n * CYCLE, (i + 1) / n * CYCLE
        for side in ('left', 'right'):
            a, b = foot_world(nodes, side, t0), foot_world(nodes, side, t1)
            if max(a[1], b[1]) > 0.003:
                continue   # swinging (or lifting off / touching down)
            # planted: in the body's frame the foot moves back by body_step (model forward is -z; right is +x)
            moved = (b[axis] - a[axis]) * (1 if kind == 'forward' else -sign)
            slip = abs(moved - body_step) if kind == 'forward' else abs(abs(b[axis] - a[axis]) - body_step)
            worst = max(worst, slip)
    ok = worst <= 0.01
    print(f"{name}: planted-foot slip per sample max {worst:.4f} (body step {body_step:.4f}) {'ok' if ok else 'FAIL'}")
    return ok


def check_weapon(old, new, pose):
    """The weapon's world matrix, old vs new, at key times and midpoints."""
    w = find(new['nodes'], 'weapon')
    times = sorted({k[0] for k in w['launch']['r']}) or [0.0]
    worst_key = worst_mid = 0.0
    for t in times:
        worst_key = max(worst_key, float(np.abs(worlds(old, t)['weapon'] - worlds(new['nodes'], t)['weapon']).max()))
    for a, b in zip(times, times[1:]):
        t = (a + b) / 2
        worst_mid = max(worst_mid, float(np.abs(worlds(old, t)['weapon'] - worlds(new['nodes'], t)['weapon']).max()))
    ok = worst_key <= KEY_TOL and worst_mid <= MID_TOL
    print(f"{pose}: weapon world max diff at keys {worst_key:.2e} (<= {KEY_TOL}), midpoints {worst_mid:.2e} (<= {MID_TOL}) {'ok' if ok else 'FAIL'}")
    # every other node keeps its world transform at key times (legs: thigh = old leg; shin rides the thigh)
    for t in times[::12]:
        wo, wn = worlds(old, t), worlds(new['nodes'], t)
        for name in wo:
            if name in ('weapon', 'magazine'):
                continue
            d = float(np.abs(wo[name] - wn[name]).max())
            if d > KEY_TOL:
                print(f"{pose}: node {name} moved at t={t}: {d:.2e} FAIL")
                ok = False
    return ok


# ---------------- SOLDIER-ANIM-P: high ready (card 3.3-5) ----------------
# The aim pose at the shouldered time, with both arms (and their forearms) and the weapon (and its magazine) turned together
# HIGH_DEG muzzle-up about one horizontal axis through the shoulders (perpendicular to the weapon's line): the hands stay on the
# weapon. A static clip (one key per track).
HIGH_DEG = 35.0
SHOULDERED_S = 36 / 20.0   # SoldierPose.SHOULDERED ticks, in clip seconds
HIGH_NODES = ('right_arm', 'left_arm', 'weapon')


def decompose(m, node, near):
    """Keys (p, r) for a local matrix m = T(pv + p) Rz Ry Rx T(-pv) of this node; r unwrapped toward near (rest + key)."""
    pv = np.array(node['p'], dtype=float)
    r_tot = unwrap(near, euler_zyx(m[:3, :3]))
    p = m[:3, 3] + m[:3, :3] @ pv - pv
    return [float(v) for v in p], [r_tot[i] - node['r'][i] for i in range(3)]


def build_high(aim_nodes):
    nodes = copy.deepcopy(aim_nodes)
    t = SHOULDERED_S
    w = worlds(nodes, t)
    torso = find(nodes, 'torso')
    tw = w['torso']
    shoulder = tw @ np.array([0.0, find(nodes, 'right_arm')['p'][1], 0.0, 1.0])
    d = w['weapon'][:3, :3] @ np.array([0.0, 0.0, -1.0])
    axis = np.cross(d, [0.0, 1.0, 0.0])
    axis /= np.linalg.norm(axis)

    def about(deg):
        a, c, s_ = axis, math.cos(math.radians(deg)), math.sin(math.radians(deg))
        k = np.array([[0, -a[2], a[1]], [a[2], 0, -a[0]], [-a[1], a[0], 0]])
        r = np.eye(3) + s_ * k + (1 - c) * (k @ k)
        m = np.eye(4)
        m[:3, :3] = r
        return trans(shoulder[:3]) @ m @ trans(-shoulder[:3])
    rw = about(HIGH_DEG)
    if (rw[:3, :3] @ d)[1] < d[1]:   # the turn must lift the muzzle
        rw = about(-HIGH_DEG)
    # every track to one key at t (a static pose)
    def freeze(n):
        tr = n.get('launch', {})
        for k in ('p', 'r', 's'):
            v = sample(tr.get(k, []), t)
            tr[k] = [] if v is None else [[0.0] + [float(x) for x in v]]
        n['launch'] = tr
        for c in n['children']:
            freeze(c)
    for n in nodes:
        freeze(n)
    for name in HIGH_NODES:
        n = find(torso['children'], name)
        old_local = np.linalg.inv(tw) @ w[name]
        new_local = np.linalg.inv(tw) @ rw @ w[name]
        near = [n['r'][i] + (n['launch']['r'][0][i + 1] if n['launch']['r'] else 0) for i in range(3)]
        p, r = decompose(new_local, n, near)
        n['launch']['p'] = [[0.0] + p]
        n['launch']['r'] = [[0.0] + r]
        assert np.allclose(local(n, 0.0), new_local, atol=1e-6), name
        _ = old_local
    return {'nodes': nodes}, rw, d


def check_high(clip, aim_nodes, rw, d):
    """The hands stay on the weapon: forearm tips and the weapon move by the same rigid turn; the muzzle rises HIGH_DEG."""
    old = worlds(aim_nodes, SHOULDERED_S)
    new = worlds(clip['nodes'], 0.0)
    err = max(float(np.abs(new[n] - rw @ old[n]).max()) for n in ('right_forearm', 'left_forearm', 'weapon', 'magazine'))
    nd = new['weapon'][:3, :3] @ np.array([0.0, 0.0, -1.0])
    lift = math.degrees(math.asin(max(-1.0, min(1.0, nd[1])))) - math.degrees(math.asin(max(-1.0, min(1.0, d[1]))))
    ok = err <= KEY_TOL and abs(lift - HIGH_DEG) <= 1.0
    print(f"highready: rigid error {err:.2e}, muzzle lift {lift:.1f} deg -> {'ok' if ok else 'FAIL'}")
    return ok


def main():
    check = '--check' in sys.argv
    good = True
    for pose in POSES:
        new, old = build(pose)
        out = MODELS / (OUT.format(pose) + '.json')
        text = json.dumps(new, separators=(',', ':'))
        good &= check_weapon(old, new, pose)
        if check:
            same = out.exists() and out.read_text() == text
            print(f"{out.name}: {'same' if same else 'DIFFERS / missing'}")
            good &= same
        else:
            out.write_text(text)
            shutil.copyfile(TEX / f"soldier_{KIND}_{pose}.png", TEX / (OUT.format(pose) + '.png'))
    base = json.loads((MODELS / (OUT.format('hold') + '.json')).read_text())['nodes'] if not check else build('hold')[0]['nodes']
    for name in LOWER_CLIPS:
        clip = build_lower(name, base)
        good &= check_lower(name, clip)
        out = MODELS / (OUT.format(name) + '.json')
        text = json.dumps(clip, separators=(',', ':'))
        if check:
            same = out.exists() and out.read_text() == text
            print(f"{out.name}: {'same' if same else 'DIFFERS / missing'}")
            good &= same
        else:
            out.write_text(text)
            shutil.copyfile(TEX / f"soldier_{KIND}_hold.png", TEX / (OUT.format(name) + '.png'))
    aim_nodes = json.loads((MODELS / (OUT.format('aim') + '.json')).read_text())['nodes'] if not check else build('aim')[0]['nodes']
    clip, rw, d = build_high(aim_nodes)
    good &= check_high(clip, aim_nodes, rw, d)
    out = MODELS / (OUT.format('highready') + '.json')
    text = json.dumps(clip, separators=(',', ':'))
    if check:
        same = out.exists() and out.read_text() == text
        print(f"{out.name}: {'same' if same else 'DIFFERS / missing'}")
        good &= same
    else:
        out.write_text(text)
        shutil.copyfile(TEX / f"soldier_{KIND}_aim.png", TEX / (OUT.format('highready') + '.png'))
    # SOLDIER-ANIM-P (review r2 S1): SoldierRig.turnLegs turns the pelvis and gives the spine the exact opposite turn - exact only
    # while pelvis and spine share a pivot, the pelvis has no rest turn and no rotation keys, the spine no rest turn and no moves
    names = [OUT.format(p) for p in POSES] + [OUT.format(n) for n in LOWER_CLIPS] + [OUT.format('highready')]
    for name in names:
        nodes = json.loads((MODELS / (name + '.json')).read_text())['nodes']
        pel, spi = find(nodes, 'pelvis'), find(nodes, 'spine')
        ok = (pel['p'] == spi['p'] and all(v == 0 for v in pel['r']) and all(v == 0 for v in spi['r'])
              and all(all(v == 0 for v in k[1:]) for k in pel['launch']['r']) and all(all(v == 0 for v in k[1:]) for k in spi['launch']['p']))
        if not ok:
            print(f"{name}: turnLegs precondition FAILS (pelvis / spine pivot, rests, pelvis rotation keys, spine position keys)")
        good &= ok
    print(f"turnLegs preconditions (shared pivot, no pelvis turn, no spine move) on {len(names)} models: {'ok' if good else 'see above'}")
    sys.exit(0 if good else 1)


if __name__ == '__main__':
    main()
