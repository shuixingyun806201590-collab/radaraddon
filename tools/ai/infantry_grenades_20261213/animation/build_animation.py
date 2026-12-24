#!/usr/bin/env python3
"""Build the rifle grenade clips from its shipped skeleton; never duplicate body meshes or textures.

The legacy and layered rigs share the same authored world poses. The rifle stays in
the right hand, lowered with that arm as one rigid transform. A two-bone left arm
reaches the belt, prepares at the chest, winds up, throws and returns. Tick 6 moves
the item from the belt to the hand; tick 18 is the release in SoldierGrenadePose.

Run from any directory. --check verifies checked-in outputs without modifying them.
Requires numpy, as the existing build_soldier_rig.py does.
"""
import argparse
import copy
import json
import math
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[4]
ASSETS = ROOT / 'src/main/resources/assets/radaraddon/sam_models'
LENGTH, DRAW, RELEASE = 32, 6, 18
HAND = np.array([.375, .78, -.22])  # just beyond the palm, not buried inside the authored forearm cube
BELT = np.array([.38, .93, -.21])


def flatten(nodes):
    out = {}
    for n in nodes:
        out[n['name']] = n
        out.update(flatten(n['children']))
    return out


def trans(v):
    m = np.eye(4)
    m[:3, 3] = v
    return m


def rotate(x, y, z):
    x, y, z = np.radians([x, y, z])
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return np.array([[cz*cy, cz*sy*sx-sz*cx, cz*sy*cx+sz*sx],
                     [sz*cy, sz*sy*sx+cz*cx, sz*sy*cx-cz*sx], [-sy, cy*sx, cy*cx]])


def about(p, r):
    m = np.eye(4)
    m[:3, :3] = r
    return trans(p) @ m @ trans(-np.asarray(p))


def sample(keys, t, default=0):
    if not keys:
        return np.full(3, default, dtype=float)
    if t <= keys[0][0]:
        return np.array(keys[0][1:], dtype=float)
    for a, b in zip(keys, keys[1:]):
        if t <= b[0]:
            u = (t-a[0])/(b[0]-a[0])
            return np.array(a[1:])*(1-u)+np.array(b[1:])*u
    return np.array(keys[-1][1:], dtype=float)


def local(n, t):
    p = np.asarray(n['p'])
    tr = n['launch']
    m = about(p, rotate(*(np.asarray(n['r'])+sample(tr['r'], t))))
    m[:3, :3] = m[:3, :3] @ np.diag(sample(tr['s'], t, 1))
    m[:3, 3] += sample(tr['p'], t)
    return m


def worlds(nodes, t, parent=None, out=None):
    parent = np.eye(4) if parent is None else parent
    out = {} if out is None else out
    for n in nodes:
        w = parent @ local(n, t)
        out[n['name']] = w
        worlds(n['children'], t, w, out)
    return out


def point(m, p):
    return (m @ np.r_[p, 1])[:3]


def smooth(a):
    a = min(1., max(0., a))
    return a*a*(3-2*a)


def curve(t, keys):
    if t <= keys[0][0]:
        return np.asarray(keys[0][1], dtype=float)
    for (ta, a), (tb, b) in zip(keys, keys[1:]):
        if t <= tb:
            u = smooth((t-ta)/(tb-ta))
            return np.asarray(a)*(1-u)+np.asarray(b)*u
    return np.asarray(keys[-1][1], dtype=float)


def between(a, b):
    a, b = a/np.linalg.norm(a), b/np.linalg.norm(b)
    v, c = np.cross(a, b), float(a @ b)
    if c < -.999999:
        axis = np.cross(a, [1., 0, 0])
        if np.linalg.norm(axis) < 1e-5:
            axis = np.cross(a, [0., 0, 1])
        axis /= np.linalg.norm(axis)
        return 2*np.outer(axis, axis)-np.eye(3)
    vx = np.array([[0, -v[2], v[1]], [v[2], 0, -v[0]], [-v[1], v[0], 0]])
    return np.eye(3)+vx+vx@vx/(1+c)


def interpolate_rotation(a, b, u):
    """Rodrigues interpolation along the shortest relative rotation; no scipy dependency."""
    r = a.T @ b
    angle = math.acos(float(np.clip((np.trace(r)-1)/2, -1, 1)))
    if angle < 1e-8:
        return a
    if abs(math.pi-angle) < 1e-5:
        values, vectors = np.linalg.eig(r)
        axis = np.real(vectors[:, np.argmin(abs(values-1))])
    else:
        axis = np.array([r[2, 1]-r[1, 2], r[0, 2]-r[2, 0], r[1, 0]-r[0, 1]])
    axis /= np.linalg.norm(axis)
    k = np.array([[0, -axis[2], axis[1]], [axis[2], 0, -axis[0]], [-axis[1], axis[0], 0]])
    x = angle*u
    return a @ (np.eye(3)+math.sin(x)*k+(1-math.cos(x))*k@k)


def elbow_ik(shoulder, elbow, hand, target):
    l1, l2 = np.linalg.norm(elbow-shoulder), np.linalg.norm(hand-elbow)
    delta = target-shoulder
    distance = np.linalg.norm(delta)
    direction = delta/max(distance, 1e-8)
    distance = min(l1+l2-.001, max(abs(l1-l2)+.001, distance))
    target = shoulder+direction*distance
    a = (l1*l1-l2*l2+distance*distance)/(2*distance)
    h = math.sqrt(max(0., l1*l1-a*a))
    hint = np.array([1., .05, 0.])
    bend = hint-direction*float(hint @ direction)
    if np.linalg.norm(bend) < 1e-6:
        bend = np.cross(direction, [0., 0, 1])
    bend /= np.linalg.norm(bend)
    joint = shoulder+a*direction+h*bend
    # Fix roll by the elbow plane. Independent shortest-arc segment rotations can
    # spin the wrist near 180 degrees as the hand crosses above the shoulder.
    normal = np.cross(joint-shoulder, target-joint)
    normal /= np.linalg.norm(normal)
    rest_normal = np.cross(elbow-shoulder, hand-elbow)
    rest_normal /= np.linalg.norm(rest_normal)
    def basis(v, n):
        u = v/np.linalg.norm(v)
        return np.column_stack([u, n, np.cross(u, n)])
    upper = basis(joint-shoulder, normal) @ basis(elbow-shoulder, rest_normal).T
    lower = basis(upper.T @ (target-joint), rest_normal) @ basis(hand-elbow, rest_normal).T
    return upper, lower


def euler(r, near):
    y = math.asin(float(np.clip(-r[2, 0], -1, 1)))
    if abs(math.cos(y)) > 1e-7:
        x, z = math.atan2(r[2, 1], r[2, 2]), math.atan2(r[1, 0], r[0, 0])
    else:
        z = math.radians(near[2])
        x = z+math.atan2(r[0, 1], r[1, 1]) if y > 0 else -z+math.atan2(-r[0, 1], r[1, 1])
    a = np.degrees([x, y, z])
    b = np.array([a[0]+180, 180-a[1], a[2]+180])
    candidates = [v+360*np.round((near-v)/360) for v in [a, b]]
    return min(candidates, key=lambda v: np.linalg.norm(v-near))


def desired(t, refs, bones):
    torso = bones['torso']
    right = bones['right_arm']
    left, fore = bones['left_arm'], bones['left_forearm']
    sp, ep = np.asarray(left['p']), np.asarray(fore['p'])
    src_torso = refs['torso']
    arm_ref = np.linalg.inv(src_torso) @ refs['left_arm']
    fore_ref = np.linalg.inv(refs['left_arm']) @ refs['left_forearm']
    start_hand = point(np.linalg.inv(src_torso) @ refs['left_forearm'], HAND)
    wind, follow = np.array([.48, 1.85, .08]), np.array([.24, 1.15, -.56])
    if 10 <= t < 15:
        # Sweep around the shoulder, never through it (a straight chest-to-back
        # path brings the hand too close to the shoulder and snaps the elbow).
        u = .25*((t-10)/5) + .75*smooth((t-10)/5)
        target = (1-u)**2*np.array([.21, 1.32, -.37])+2*u*(1-u)*np.array([.67, 1.68, -.42])+u*u*wind
    elif 15 <= t <= 21:
        # Keep the shared world release anchor. Slow at the top, accelerate through
        # release and carry the hand across the body before recovering the weapon.
        progress = (t-15)/6
        u = .65*progress + .35*smooth(progress)
        target = (1-u)**2*wind + 2*u*(1-u)*np.array([.37, 1.80, -.60]) + u*u*follow
    else:
        target = curve(t, [(0, start_hand), (6, BELT), (10, [.21, 1.32, -.37]),
                           (15, wind), (21, follow), (23, [.24, 1.16, -.46]), (26, [.33, 1.24, -.32]), (32, start_hand)])
    ar, fr = elbow_ik(sp, ep, HAND, target)
    if t < DRAW:
        u = t/DRAW   # the renderer supplies the eased entry; do not accelerate two easing curves together
        ar = interpolate_rotation(arm_ref[:3, :3], ar, u)
        fr = interpolate_rotation(fore_ref[:3, :3], fr, u)
    if t > 26:
        u = (t-26)/6
        ar = interpolate_rotation(ar, arm_ref[:3, :3], u)
        fr = interpolate_rotation(fr, fore_ref[:3, :3], u)
    body = curve(t, [(0, [0, 55, 0]), (6, [0, 45, 0]), (10, [-2, 30, -2]),
                     (15, [-8, 47, -4]), (18, [7, 12, 2]), (21, [13, -7, 4]),
                     (26, [2, 30, 0]), (32, [0, 55, 0])])
    torso_w = about(torso['p'], rotate(*body))
    down = float(curve(t, [(0, 0), (6, 1), (14, 1.06), (19, .94), (22, 1), (26, .6), (32, 0)]))
    lower = about(right['p'], rotate(-32*down, 0, 0))
    right_local = lower @ np.linalg.inv(src_torso) @ refs['right_arm']
    weapon_local = lower @ np.linalg.inv(src_torso) @ refs['weapon']
    head = bones['head']
    head_local = about(head['p'], torso_w[:3, :3].T @ refs['head'][:3, :3])
    return {'torso': torso_w, 'left_arm': torso_w @ about(sp, ar),
            'left_forearm': torso_w @ about(sp, ar) @ about(ep, fr),
            'right_arm': torso_w @ right_local,
            'right_forearm': torso_w @ right_local @ np.linalg.inv(refs['right_arm']) @ refs['right_forearm'],
            'weapon': torso_w @ weapon_local, 'head': torso_w @ head_local}


def build(rig):
    suffix = '_rigs' if rig else ''
    source = json.loads((ASSETS/f'soldier_rifle{suffix}_hold.json').read_text())
    aim = json.loads((ASSETS/'soldier_rifle_rigs_aim.json').read_text())
    aim_bones = flatten(aim['nodes'])
    refs = worlds(aim['nodes'], 1.8)
    out = copy.deepcopy(source)
    flat = flatten(out['nodes'])
    for n in flat.values():
        n['q'] = []
        n['ready'] = {'p': [], 'r': [], 's': []}
        n['launch'] = {'p': [], 'r': [], 's': []}
    last = {name: np.asarray(n['r'], dtype=float) for name, n in flat.items()}
    parents = {}
    def parent_names(nodes, parent=None):
        for n in nodes:
            parents[n['name']] = parent
            parent_names(n['children'], n['name'])
    parent_names(out['nodes'])
    for tick in np.arange(0., LENGTH+.25, .25):
        wanted = desired(float(tick), refs, aim_bones)
        resolved = {}
        for name, n in flat.items():
            parent = parents[name]
            parent_w = np.eye(4) if parent is None else resolved[parent]
            if name in wanted:
                m = np.linalg.inv(parent_w) @ wanted[name]
            elif name == 'magazine':
                m = np.linalg.inv(refs['weapon']) @ refs['magazine']
            else:
                m = about(n['p'], rotate(*n['r']))
            resolved[name] = parent_w @ m
            total_r = euler(m[:3, :3], last[name])
            last[name] = total_r
            pivot = np.asarray(n['p'])
            p = m[:3, 3]-pivot+m[:3, :3] @ pivot
            tr = n['launch']
            tr['p'].append([float(tick/20), *map(float, p)])
            tr['r'].append([float(tick/20), *map(float, total_r-np.asarray(n['r']))])
    for n in flat.values():
        for channel in ['p', 'r']:
            keys = n['launch'][channel]
            if all(np.max(abs(np.asarray(k[1:])-np.asarray(keys[0][1:]))) < 1e-9 for k in keys):
                n['launch'][channel] = keys[:1] if np.max(abs(np.asarray(keys[0][1:]))) > 1e-9 else []
            for key in n['launch'][channel]:
                key[:] = [round(x, 8) for x in key]
    return out


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for rig in [False, True]:
        name = 'soldier_rifle_grenade_rig' if rig else 'soldier_rifle_grenade'
        data = json.dumps(build(rig), separators=(',', ':'), ensure_ascii=False)+'\n'
        path = ASSETS/(name+'.json')
        if args.check:
            assert path.read_text() == data, f'{path.name}: generated output differs'
        else:
            path.write_text(data, encoding='utf-8', newline='\n')
        print(f'{path.name}: {len(data)} bytes, {"verified" if args.check else "written"}')


if __name__ == '__main__':
    main()
