#!/usr/bin/env python3
"""Head-turn check (FmTest cloudturn: cl_turn_y<yaw>, h900, 60 down, the camera held at one place). With the camera only
turned, a ray from the eye shows the same thing in every shot that sees it, at any depth: per pair of neighbouring yaws,
rays over the overlap (a 4 px grid) are mapped into both pictures (vertical fov 70) and their colours compared: mean abs
difference (0..255), share differing by more than 20, and the same over the rays where either picture shows cloud (bright,
unsaturated: min channel >= 200, saturation < 0.15). Usage: cloudturn.py run_dir"""
import math, os, re, sys
import numpy as np
from PIL import Image

d = sys.argv[1]
tag = os.path.basename(d.rstrip('/'))
log = open(os.path.join(d, 'fm.log'), errors='replace').read()
shots = {}
for yaw in (0, 90, 180, 270):
    name = 'cl_turn_y%d' % yaw
    m = re.search(r'CHECK fm_sc_%s_%s\.png camera \S+ \S+ \S+ yaw (\S+) pitch (\S+)' % (name, tag), log)
    p = os.path.join(d, 'fm_sc_%s_%s.png' % (name, tag))
    if m and os.path.exists(p):
        shots[yaw] = (float(m.group(1)), float(m.group(2)), np.asarray(Image.open(p).convert('RGB')).astype(np.float64))


def basis(yaw, pitch):
    y, p = math.radians(yaw), math.radians(pitch)
    f = np.array([-math.sin(y) * math.cos(p), -math.sin(p), math.cos(y) * math.cos(p)])
    r = np.array([-math.cos(y), 0.0, -math.sin(y)])
    u = np.cross(r, f)
    if u[1] < 0: u = -u
    return f, r, u


print('| pair | rays in both | mean abs diff | differ > 20 | cloud rays | cloud mean abs diff | cloud differ > 20 |')
print('|---|---|---|---|---|---|---|')
for a, b in ((0, 90), (90, 180), (180, 270), (270, 0)):
    if a not in shots or b not in shots:
        print('| %d-%d | (missing) |' % (a, b)); continue
    ya, pa, A = shots[a]; yb, pb, B = shots[b]
    H, W = A.shape[:2]
    fp = (H / 2) / math.tan(math.radians(35))
    fa, ra, ua = basis(ya, pa); fb, rb, ub = basis(yb, pb)
    ys, xs = np.mgrid[0:H:4, 0:W:4]
    dirs = fa[None, None] * fp + ra[None, None] * (xs[..., None] - W / 2) + ua[None, None] * (H / 2 - ys[..., None])
    df = dirs @ fb
    ok = df > 0
    bx = W / 2 + fp * (dirs @ rb) / np.where(ok, df, 1)
    by = H / 2 - fp * (dirs @ ub) / np.where(ok, df, 1)
    ok &= (bx >= 0) & (bx < W - 1) & (by >= 0) & (by < H - 1)
    if ok.sum() < 50:
        print('| %d-%d | %d (too few) |' % (a, b, ok.sum())); continue
    ca = A[ys[ok], xs[ok]]
    cb = B[np.round(by[ok]).astype(int), np.round(bx[ok]).astype(int)]
    diff = np.abs(ca - cb).max(1)

    def cloud(c):
        mx, mn = c.max(1), c.min(1)
        return (mn >= 200) & ((mx - mn) / np.maximum(mx, 1) < 0.15)
    cl = cloud(ca) | cloud(cb)
    print('| %d-%d | %d | %.1f | %.1f%% | %d | %s | %s |' % (a, b, ok.sum(), diff.mean(), 100 * (diff > 20).mean(), cl.sum(),
          '%.1f' % diff[cl].mean() if cl.any() else '-', '%.1f%%' % (100 * (diff[cl] > 20).mean()) if cl.any() else '-'))
