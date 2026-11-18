"""SOLDIER-ANIM-P card 4.6: the raise's overshoot and the recoil's weapon / arm motion measured on the clips, by the card's own
definition (positions in the world, not the blend weight), with build_soldier_rig.py's math (SamNode's transform).

python3 overshoot_check.py
The upper layer blends low ready (the hold clip at t = 0) -> aim (at the shouldered time) per node and channel, linearly in the
weight w (SoldierRig.blend; rotations the short way), w following SoldierRig.ease(MOUNT) (peak 1.08). Overshoot = (peak - end) /
(end - start) of the muzzle tip's height and of the right hand's position along the raise. Recoil: the chest node moved back by
KICK_BACK; the weapon, both forearms and the magazine must move by the same vector (difference <= 0.01).
"""
import importlib.util
import json
import pathlib
import numpy as np

ROOT = pathlib.Path(__file__).resolve().parents[4]
spec = importlib.util.spec_from_file_location('rig', ROOT / 'tools/ai/build_soldier_rig.py')
rig = importlib.util.module_from_spec(spec)
spec.loader.exec_module(rig)
MODELS = ROOT / 'src/main/resources/assets/radaraddon/sam_models'
PEAK, PEAK_T, END = 1.08, 5.0, 7.0


def ease_mount(t):
    if t <= 0:
        return 0.0
    if t < PEAK_T:
        x = t / PEAK_T
        return PEAK * (1 - (1 - x) ** 2)
    if t < END:
        x = (t - PEAK_T) / (END - PEAK_T)
        e = 2 * x * x if x < 0.5 else 1 - 2 * (1 - x) ** 2
        return PEAK - (PEAK - 1) * e
    return 1.0


def params(nodes, t):
    """name -> (p[3], r[3]) track values at t (added to the rest), like SamModels.sampleSoldier."""
    out = {}
    def walk(n):
        tr = n.get('launch', {})
        out[n['name']] = (rig.sample(tr.get('p', []), t) or [0, 0, 0], rig.sample(tr.get('r', []), t) or [0, 0, 0])
        for c in n['children']:
            walk(c)
    for n in nodes:
        walk(n)
    return out


def posed(nodes, vals, torso_back=0.0):
    """A copy of the tree with each node's track set to the given (p, r) as one key (and the chest moved back)."""
    import copy
    nodes = copy.deepcopy(nodes)
    def walk(n):
        p, r = vals[n['name']]
        p = list(p)
        if n['name'] == 'torso':
            p[2] += torso_back
        n['launch'] = {'p': [[0.0] + list(p)], 'r': [[0.0] + list(r)], 's': []}
        for c in n['children']:
            walk(c)
    for n in nodes:
        walk(n)
    return nodes


def wrap(d):
    return (d + 180) % 360 - 180


def main():
    hold = json.loads((MODELS / 'soldier_rifle_rigs_hold.json').read_text())['nodes']
    aim = json.loads((MODELS / 'soldier_rifle_rigs_aim.json').read_text())['nodes']
    a, b = params(hold, 0.0), params(aim, 36 / 20.0)
    def at(w):
        vals = {k: ([a[k][0][i] + (b[k][0][i] - a[k][0][i]) * w for i in range(3)],
                    [a[k][1][i] + wrap(b[k][1][i] - a[k][1][i]) * w for i in range(3)]) for k in a}
        ws = rig.worlds(posed(aim, vals), 0.0)
        muzzle = ws['weapon'] @ np.array([-0.2, 1.2375, -0.25 - 0.6, 1.0])   # a point 0.6 ahead of the weapon's pivot along -z
        hand = ws['right_forearm'] @ np.array([-0.375, 0.75, 0.0, 1.0])
        return muzzle[:3], hand[:3]
    ts = [k / 20 for k in range(0, 8 * 20 + 1)]
    mz = [at(ease_mount(t))[0][1] for t in ts]
    hd = [at(ease_mount(t))[1] for t in ts]
    start, end = mz[0], mz[-1]
    peak = max(mz) if end > start else min(mz)
    over_m = (peak - end) / (end - start)
    hstart, hend = hd[0], hd[-1]
    dist = [np.dot(h - hstart, hend - hstart) / np.dot(hend - hstart, hend - hstart) for h in hd]
    over_h = max(dist) - 1
    print(f'raise: muzzle height overshoot {100 * over_m:.1f}%, right hand overshoot along its path {100 * over_h:.1f}% (card 4.6: 5-12%)')
    base = rig.worlds(posed(aim, b), 0.0)
    kick = rig.worlds(posed(aim, b, torso_back=0.06), 0.0)
    moves = {n: kick[n][:3, 3] - base[n][:3, 3] for n in ('weapon', 'magazine', 'right_forearm', 'left_forearm', 'right_arm', 'left_arm')}
    ref = moves['weapon']
    diff = max(float(np.abs(v - ref).max()) for v in moves.values())
    print(f'recoil: chest back 0.06 - weapon moves {np.round(ref, 4).tolist()}, largest difference to arms / magazine {diff:.2e} blocks (card 4.6: <= 0.01)')


if __name__ == '__main__':
    main()
