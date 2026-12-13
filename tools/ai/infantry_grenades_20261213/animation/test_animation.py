#!/usr/bin/env python3
"""Check generated clip geometry plus production Java clocks and the actual old-code counterexample.

This is asset/kinematic verification, not Minecraft rendering or a gameplay claim.
The separate verification agent runs the true SamNode / PoseStack attachment path.
"""
import argparse
import copy
import hashlib
import json
import re
import subprocess
import tempfile
from pathlib import Path

import numpy as np

import build_animation as animation

HERE = Path(__file__).resolve().parent
ROOT, ASSETS = animation.ROOT, animation.ASSETS
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/soldier'
checks = 0


def check(condition, message):
    global checks
    checks += 1
    if not condition:
        raise AssertionError(message)


def load(name):
    return json.loads((ASSETS/(name+'.json')).read_text())


def shape(nodes, parent=None):
    out = []
    for n in nodes:
        out.append((n['name'], parent, n['p'], n['r']))
        out.extend(shape(n['children'], n['name']))
    return out


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def java_checks(javac, baseline):
    with tempfile.TemporaryDirectory(prefix='grenade-animation-') as td:
        work = Path(td)
        outcomes = {}
        for name, pose in [('candidate', JAVA/'SoldierPose.java'),
                           ('baseline', baseline/'src/main/java/com/yourname/radaraddon/campaign/soldier/SoldierPose.java')]:
            out = work/name
            out.mkdir()
            sources = [pose, JAVA/'SoldierBlend.java', JAVA/'SoldierGrenadePose.java', HERE/'AnimationRulesChecks.java']
            compile = subprocess.run([str(javac), '--release', '17', '-d', str(out), *map(str, sources)],
                                     capture_output=True, text=True)
            check(compile.returncode == 0, compile.stdout+compile.stderr)
            run = subprocess.run([str(javac.with_name('java')), '-cp', str(out), 'grenadechecks.AnimationRulesChecks'],
                                 capture_output=True, text=True)
            outcomes[name] = {'exit': run.returncode, 'output': run.stdout+run.stderr}
            if name == 'candidate':
                check(run.returncode == 0, outcomes[name]['output'])
            else:
                check(run.returncode != 0 and 'AIM lowering swallowed THROW at 0.0' in outcomes[name]['output'],
                      'old source must reproduce the actual animation ordering bug')
        return outcomes


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--javac', type=Path, required=True)
    parser.add_argument('--baseline', type=Path, required=True)
    args = parser.parse_args()
    legacy, rig = load('soldier_rifle_grenade'), load('soldier_rifle_grenade_rig')
    for is_rig, model in [(False, legacy), (True, rig)]:
        name = 'soldier_rifle_grenade_rig' if is_rig else 'soldier_rifle_grenade'
        expected = json.dumps(animation.build(is_rig), separators=(',', ':'), ensure_ascii=False)+'\n'
        check((ASSETS/(name+'.json')).read_text() == expected, 'generator output reproducible: '+name)
        base = load('soldier_rifle_rigs_hold' if is_rig else 'soldier_rifle_hold')
        check(shape(model['nodes']) == shape(base['nodes']), 'tracks preserve exact mesh skeleton: '+name)
        for bone in animation.flatten(model['nodes']).values():
            check(not bone['q'], 'clip must not duplicate the body mesh')
            for channel in bone['launch'].values():
                check(all(np.isfinite(k).all() for k in channel), 'finite keyframes')
                check(all(a[0] < b[0] for a, b in zip(channel, channel[1:])), 'strictly ordered keyframes')

    # Actual lower STAND data and the renderer's spine mask. This includes the
    # pelvis/root that a full-clip-only test could accidentally ignore.
    mixed = copy.deepcopy(rig)
    stand = animation.flatten(load('soldier_rifle_rigs_stand')['nodes'])
    def merge(nodes, upper=False):
        for n in nodes:
            inside = upper or n['name'] == 'spine'
            if not inside:
                n['launch'] = copy.deepcopy(stand[n['name']]['launch'])
            merge(n['children'], inside)
    merge(mixed['nodes'])
    release_source = (JAVA/'SoldierGrenadePose.java').read_text()
    release = np.array([float(re.search(r'RELEASE_HAND_'+axis+r'\s*=\s*(-?[\d.]+)', release_source)[1]) for axis in 'XYZ'])
    points = {}
    for name, model in [('legacy', legacy), ('rig', rig), ('standing_mixed_rig', mixed)]:
        at_pickup = animation.worlds(model['nodes'], .3)
        error = np.linalg.norm(animation.point(at_pickup['body'], animation.BELT)
                               - animation.point(at_pickup['left_forearm'], animation.HAND))
        check(error < 1e-6, name+' belt/hand transfer continuity')
        at_release = animation.worlds(model['nodes'], .9)
        hand = animation.point(at_release['left_forearm'], animation.HAND)
        check(np.linalg.norm(hand-release) < 1e-4, name+' hand equals shared server release anchor')
        points[name] = {'pickupError': float(error), 'release': hand.tolist(), 'releaseError': float(np.linalg.norm(hand-release))}

    max_difference, max_turn, last = 0., 0., None
    for tick in np.arange(0, 32.001, .125):
        a, b = animation.worlds(legacy['nodes'], tick/20), animation.worlds(mixed['nodes'], tick/20)
        for name in a.keys() & b.keys():
            difference = float(np.max(abs(a[name]-b[name])))
            max_difference = max(max_difference, difference)
            check(difference < .001, f'legacy/rig authored worlds differ: {tick} {name}')
        if last is not None:
            for name in b:
                relative = last[name][:3, :3].T @ b[name][:3, :3]
                speed = float(np.degrees(np.arccos(np.clip((np.trace(relative)-1)/2, -1, 1)))/.125)
                max_turn = max(max_turn, speed)
                check(speed < 35, f'arm/elbow singularity or abrupt turn: {tick} {name} {speed}')
        last = b
    # Both endpoints return to the actual shouldered pose. The gun/right hand stay
    # related by the same rigid matrix throughout the action.
    aimed = animation.worlds(load('soldier_rifle_rigs_aim')['nodes'], 1.8)
    for tick in [0, 32]:
        w = animation.worlds(rig['nodes'], tick/20)
        for name in ['torso', 'head', 'left_arm', 'left_forearm', 'right_arm', 'right_forearm', 'weapon']:
            check(np.max(abs(w[name]-aimed[name])) < 1e-6, f'recovery endpoint {tick} {name}')
    grip = np.linalg.inv(aimed['weapon']) @ aimed['right_forearm']
    max_grip = 0.
    for tick in np.arange(0, 32.001, .125):
        w = animation.worlds(rig['nodes'], tick/20)
        difference = float(np.max(abs(np.linalg.inv(w['weapon']) @ w['right_forearm']-grip)))
        max_grip = max(max_grip, difference)
        check(difference < .001, 'rifle remains rigidly held by right hand')
    result = {'assetChecks': checks, 'attachmentPoints': points, 'maxLegacyRigMatrixDifference': max_difference,
              'maxBoneDegreesPerTick': max_turn, 'maxRightHandGunMatrixDifference': max_grip,
              'rules': java_checks(args.javac, args.baseline),
              'sources': {str(p.relative_to(ROOT)): sha(p) for p in
                          [JAVA/'SoldierGrenadePose.java', JAVA/'SoldierPose.java', HERE/'build_animation.py',
                           ASSETS/'soldier_rifle_grenade.json', ASSETS/'soldier_rifle_grenade_rig.json']},
              'notValidated': ['GPU rendering', 'Minecraft gameplay', 'network timing under packet loss', 'client resource-pack overrides']}
    result['totalAssetAndHarnessChecks'] = checks
    evidence = HERE/'evidence'
    evidence.mkdir(exist_ok=True)
    (evidence/'animation-result.json').write_text(json.dumps(result, indent=2)+'\n')
    print(json.dumps({k: result[k] for k in ['totalAssetAndHarnessChecks', 'maxLegacyRigMatrixDifference', 'maxBoneDegreesPerTick',
                                           'maxRightHandGunMatrixDifference']}, indent=2))
    print(result['rules']['candidate']['output'].strip())
    print('baseline AIM->THROW counterexample: reproduced')


if __name__ == '__main__':
    main()
