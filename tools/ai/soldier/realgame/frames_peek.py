"""SOLDIER-ANIM-P: the card's 4.6 picture checks from soldier-frames.log of a `SCENE=peek ANIMSAMPLE=1` run.

python3 frames_peek.py <soldier-frames.log>
Reads each frame's clock (game tick + partial) and the rig read-back " | R<id> <lower> <upper> <upperW> <lean> <peek> <side> <count>"
(SoldierTestClient). Per peek (peek flag 0 -> 1): the raise's overshoot = the largest upper weight in the AIM blend minus 1 (the
blend is linear in its weight: (peak - end) / (end - start)); the largest |lean| in the 3 ticks after the step starts; on the way
back (upper clip high ready) the weight 3 ticks after it begins -> muzzle lift = 35 deg x weight; at the spot (peek, static) the lower
clip per same-side count (stand 0 / kneel 5). The recoil moves the chest node with the weapon and both arms under it (one node
translation, SoldierRig.apply): equal by construction, not measured here.
"""
import re
import statistics
import sys

AIM, HIGH = 7, 9
STAND, CROUCH = 0, 5


def main():
    rows = []
    for line in open(sys.argv[1], encoding='utf-8', errors='replace'):
        m = re.match(r'\d+ F (\d+) ([\d.]+) ', line)
        r = re.search(r'\| R\d+ (-?\d+) (-?\d+) ([\d.]+) (-?[\d.]+) (\d) (-?\d+) (\d+)', line)
        if m and r:
            rows.append((int(m.group(1)) + float(m.group(2)), int(r.group(1)), int(r.group(2)), float(r.group(3)), float(r.group(4)),
                         int(r.group(5)), int(r.group(6)), int(r.group(7))))
    over, lean, lift, kneel = [], [], [], {}
    for i in range(1, len(rows)):
        t, lo, up, w, ln, pk, sd, n = rows[i]
        if pk and not rows[i - 1][5]:
            seg = [r for r in rows[i:] if r[0] - t <= 3]
            lean.append(max(abs(r[4]) for r in seg))
            raise_ = [r[3] for r in rows[max(0, i - 40):i + 60] if r[2] == AIM and abs(r[0] - t) <= 10]
            if raise_:
                over.append(max(raise_) - 1)
        if up == HIGH and rows[i - 1][2] != HIGH:
            later = [r for r in rows[i:] if r[0] - t >= 3]
            if later and later[0][2] == HIGH:
                lift.append(35 * later[0][3])
        if pk and lo in (STAND, CROUCH):
            kneel.setdefault(n % 2, set()).add(lo)
    def s(xs, f='{:.3f}'):
        return 'n 0' if not xs else f'n {len(xs)}, median ' + f.format(statistics.median(xs)) + ', min ' + f.format(min(xs)) + ', max ' + f.format(max(xs))
    print('raise overshoot (peak weight - 1):', s(over))
    print('lean within 3 ticks of the step (deg):', s(lean, '{:.1f}'))
    print('muzzle lift 3 ticks into the way back (deg):', s(lift, '{:.1f}'))
    print('lower clip at the spot by same-side count parity (0 = even: kneel 5 expected; 1 = odd: stand 0):', {k: sorted(v) for k, v in kneel.items()})


if __name__ == '__main__':
    main()
