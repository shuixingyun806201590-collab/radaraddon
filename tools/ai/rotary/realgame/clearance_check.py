"""Offline clearance check for the ROT-1 real-game showcase (user 11-17: "有穿模和渲染问题").

Uses the exact art geometry (art/cbc_rotary_cannon_20261117/build_rotary.py, incl. the CBC mount / yoke / axle JSON) and the
showcase's own maths (RotaryShowTimeline, ShowcaseRenderer.belt, RotaryShowFx.casings) to check, over the 12 s timeline:
  1. gun vs a yoke that stays facing north (what the first video showed: the CBC mount is not assembled)
  2. ground belt links (as the renderer orients them) vs mount, yoke, gun and the feeding box group, yoke turning with the gun
  3. spent cases (new forward-down throw) vs mount, yoke and gun until they reach the ground

Run: CBC_JAR=... CREATE_JAR=... python3 -X utf8 tools/ai/rotary/realgame/clearance_check.py
Frames: showcase frame = mount + (0, 1, 0) block-local; art 'mounted' coords = showcase + (-0.5, +1, -0.5).
"""
import sys, copy, math
from pathlib import Path
import numpy as np

ROOT = Path(__file__).resolve().parents[4]
sys.path.insert(0, str(ROOT / 'art/cbc_rotary_cannon_20261117'))
import build_rotary as R  # noqa: E402

s = R.s
FEED = [(-3, 0, 1), (-2, 0, 1), (-3, 0, 2), (-2, 0, 2), (-3, 1, 2)]       # RotaryShowDriver feed group (offsets from the mount)
PORT = (-2, 0, 1)
CRATES = [(np.array([x - .5, y, z - .5]), np.array([x + .5, y + 1, z + .5])) for x, y, z in FEED]
SKIP = ('round_', 'belt_inlet', 'demo_', 'cbc_carriage')


def smooth(a):
    a = max(0, min(1, a))
    return a * a * (3 - 2 * a)


def timeline(t):                                   # RotaryShowTimeline yaw / pitch
    p = t % 12
    return -35 + 30 * smooth(p / 2) - 30 * smooth(p - 11), 14 * smooth(p / 2) - 14 * smooth(p - 11)


m = R.model()
R.ammo_model(m)
D = R.only(copy.deepcopy(m.data('rotary_cannon')), R.GUN_ROOTS)


def scene(yaw, pit):                               # art rig: same signs as ShowcaseRenderer.gunAt (checked on the muzzle)
    a = s.rig.clip(D, '_c', 1, {'yaw': {'rotation': [(0, [0, yaw, 0])]}, 'pitch': {'rotation': [(0, [pit, 0, 0])]}})
    sc = s.scene(D, a, 0)
    D['animations'].remove(a)
    return sc


def gun_dir(yaw, pit, v):
    y, p = math.radians(yaw), math.radians(pit)
    rx = np.array([[1, 0, 0], [0, math.cos(p), -math.sin(p)], [0, math.sin(p), math.cos(p)]])
    ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    return ry @ rx @ np.asarray(v, float)


def hulls(sc):
    out = []
    for e in sc:
        if e['name'].startswith(SKIP):
            continue
        pl = R.convex_planes(e)
        p = e['_points'] / 16
        out.append((e['name'], p.min(0), p.max(0), np.array([n for n, _ in pl]), np.array([d for _, d in pl])))
    return out


def inside(H, q, margin):
    for name, lo, hi, N, Dd in H:
        qq = q[np.all((q > lo - margin) & (q < hi + margin), axis=1)]
        if len(qq) and np.any(np.all(qq @ N.T < Dd + margin, axis=1)):
            return name
    return None


def belt(yaw, pit):                                # ShowcaseRenderer.belt in mounted coords
    p0 = np.array([PORT[0], PORT[1] + 1.03, PORT[2]], float)
    p3 = gun_dir(yaw, pit, [0.0975 - .5, 0.025 - .5, 1.315 - .5]) + [0, 2.5, 0]
    out = gun_dir(yaw, pit, [-.45, -1, 0])
    out /= np.linalg.norm(out)
    span = np.linalg.norm(p3 - p0)
    return R.bezier(np.linspace(0, 1, 121), p0, p0 + [0, .45 + .25 * span, 0], p3 + out * (.35 + .25 * span), p3)


GRID = np.array([[x, y, z] for x in np.linspace(-.16, .17, 5) for y in (-.06, .06) for z in (-.065, .065)])   # belt_link box


def main():
    # 1) gun vs a north-facing yoke
    rest = [e for e in scene(0, 0) if e['name'].startswith('cbc_rotating_mount')]
    Y = hulls(rest)
    hit1 = []
    for t in np.arange(0, 12, .5):
        yaw, pit = timeline(t)
        for e in scene(yaw, pit):
            if not e['name'].startswith('cbc_') and inside(Y, e['_points'] / 16, -.01):
                hit1.append((float(t), round(yaw)))
                break
    print(f'1) gun through a north-facing yoke: {len(hit1)}/24 samples {hit1}')
    # 2) belt links, yoke turning with the gun
    hit2 = []
    for t in np.arange(0, 12, .25):
        yaw, pit = timeline(t)
        H = hulls(scene(yaw, pit))
        frames = R.belt_frames(*(lambda p: (p, np.r_[0, np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))]))(belt(yaw, pit)), 0.0)
        for i, (p, a, b, tg) in enumerate(frames[1:-3]):
            q = p + GRID[:, :1] * a + GRID[:, 1:2] * b + GRID[:, 2:] * tg
            what = inside(H, q, -.005) or ('crate' if any(np.any(np.all((q > lo + .005) & (q < hi - .005), axis=1)) for lo, hi in CRATES) else None)
            if what:
                hit2.append((float(t), what))
                break
    print(f'2) ground belt links in contact: {len(hit2)}/48 poses {hit2[:6]}')
    # 3) spent cases (RotaryShowFx.casings flight), mounted coords; contacts with the chute itself in the first 0.05 s ignored
    def h(k):
        x = (k * 0x9E3779B97F4A7C15) & (2 ** 64 - 1)
        x ^= x >> 31
        x = (x * 0xBF58476D1CE4E5B9) & (2 ** 64 - 1)
        x ^= x >> 29
        return (x >> 11) * 2.0 ** -53
    dt, hit3, lands = 60 / 420.0, [], []
    for t in np.arange(3, 7, dt):
        k = round(t / dt)
        yaw, pit = timeline(t)
        H = hulls(scene(yaw, pit))
        p0 = gun_dir(yaw, pit, np.array([.5, -.02, .27]) - .5) + [0, 2.5, 0]
        v0 = gun_dir(yaw, pit, [(h(k) - .5) * .5, -.8 - .4 * h(k + 1), -1.5 - .6 * h(k + 5)])
        for a in np.arange(0, 1.2, .005):
            p = p0 + v0 * a + [0, -4.9 * a * a, 0]
            if p[1] < .05:
                lands.append(p)
                break
            what = inside(H, p[None], .05)
            if what and (a > .05 or not what.startswith(('receiver', 'eject'))):
                hit3.append((round(float(t), 2), what))
                break
    L = np.array(lands)
    print(f'3) spent cases in contact: {len(hit3)}/{len(L) + len(hit3)} {hit3[:4]}; land x {L[:, 0].min():.2f}..{L[:, 0].max():.2f}, '
          f'z {L[:, 2].min():.2f}..{L[:, 2].max():.2f} (mount block |x|,|z| <= 0.5)')
    return 0 if not hit2 and not hit3 else 1


if __name__ == '__main__':
    sys.exit(main())
