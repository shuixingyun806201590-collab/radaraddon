"""SOLDIER-ANIM-P card 4.4 (ANIM card 5.5's foot slip, in the peek scene) from soldier-frames.log with the rig read-back.

python3 footslip_peek.py <soldier-frames.log>
Per frame: the soldier's interpolated feet position (the log's soldier fields), the lower clip, its tick and the drawn pelvis yaw
(" | R<id> lower upper w lean peek side count lowerTick pelvisYaw blending [legOffset]": the legs are drawn turned by
legOffset more than the pelvis yaw). Each foot's world point = feet position +
Ry(180 - pelvisYaw) * (the shin's world transform at the clip tick, applied to the sole point (shin pivot x, 0, 0)) - the
renderer's own placement (SoldierRigRenderer: pose.mulPose(YP(180 - pelvisYaw)), model units are blocks). A foot is planted when it
is the lower one and within 0.05 of the ground; slip = its horizontal motion between consecutive frames, in blocks per tick.
Frames inside a lower-layer blend are left out (the clip alone does not give the drawn pose). Prints median / p95 over the loop
clips (strafe / walk low / run) and over the strafe clips alone (the peek's side steps).
"""
import importlib.util
import json
import math
import pathlib
import re
import statistics
import sys

import numpy as np

ROOT = pathlib.Path(__file__).resolve().parents[4]
spec = importlib.util.spec_from_file_location('rig', ROOT / 'tools/ai/build_soldier_rig.py')
rig = importlib.util.module_from_spec(spec)
spec.loader.exec_module(rig)
MODELS = ROOT / 'src/main/resources/assets/radaraddon/sam_models'
NAMES = ["stand", "run", "walklow", "strafel", "strafer", "crouch"]
LOOPS = {1, 2, 3, 4}
STRAFE = {3, 4}


def main():
    clips = {i: json.loads((MODELS / f'soldier_rifle_rigs_{n}.json').read_text())['nodes'] for i, n in enumerate(NAMES)}
    cache = {}

    def feet(clip, tick):
        key = (clip, round(tick, 2))
        if key not in cache:
            w = rig.worlds(clips[clip], tick / 20.0)
            cache[key] = [(w[s] @ np.array([x, 0.0, 0.0, 1.0]))[:3] for s, x in (('right_shin', -0.125), ('left_shin', 0.125))]
        return cache[key]

    prev = None
    slip_all, slip_side = [], []
    for line in open(sys.argv[1], encoding='utf-8', errors='replace'):
        m = re.match(r'\d+ F (\d+) ([\d.]+) ', line)
        r = re.search(r'\| R(\d+) (-?\d+) (-?\d+) [\d.]+ -?[\d.]+ \d -?\d+ \d+ ([\d.]+) (-?[\d.]+) (\d)(?: (-?[\d.]+))?', line)
        if not m or not r:
            prev = None
            continue
        sid, clip, tick, yaw, blending = r.group(1), int(r.group(2)), float(r.group(4)), float(r.group(5)) + float(r.group(7) or 0), r.group(6) == '1'
        e = re.search(r'\| ' + sid + r' (-?[\d.]+) (-?[\d.]+) (-?[\d.]+) ', line)
        t = int(m.group(1)) + float(m.group(2))
        if not e or clip not in LOOPS or blending:
            prev = None
            continue
        px, py, pz = (float(e.group(i)) for i in (1, 2, 3))
        a = math.radians(180 - yaw)
        c, s = math.cos(a), math.sin(a)
        pts = []
        for f in feet(clip, tick):
            wx, wz = f[0] * c + f[2] * s, -f[0] * s + f[2] * c
            pts.append((px + wx, py + f[1], pz + wz))
        low = 0 if pts[0][1] <= pts[1][1] else 1
        planted = pts[low][1] - py <= 0.05
        moved = math.hypot(px - prev[4], pz - prev[5]) / (t - prev[0]) if prev and t > prev[0] else 0
        if prev and planted and prev[2] == low and prev[3] and t > prev[0] and moved < 0.6:   # (a teleport is not a step)
            d = math.hypot(pts[low][0] - prev[1][low][0], pts[low][2] - prev[1][low][2]) / (t - prev[0])
            slip_all.append(d)
            if clip in STRAFE:
                slip_side.append(d)
        prev = (t, pts, low, planted, px, pz)

    def q(xs, p):
        xs = sorted(xs)
        return xs[min(len(xs) - 1, int(p * len(xs)))]
    for name, xs in (('loop clips', slip_all), ('strafe (peek side steps)', slip_side)):
        if xs:
            print(f'foot slip {name}: n {len(xs)}, median {statistics.median(xs):.4f}, p95 {q(xs, 0.95):.4f} blocks/tick (ANIM 5.5: p95 <= 0.03)')
        else:
            print(f'foot slip {name}: no planted frames')


if __name__ == '__main__':
    main()
