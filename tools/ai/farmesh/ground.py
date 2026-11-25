#!/usr/bin/env python3
"""No-pack ground brightness at the loaded chunks' edge (FmTest sky5s seam shots: seam_h<h>_<state>_<tag>.png).
The mesh's pixels: where the mesh-on shot differs from the mesh-off run's same shot by more than 12/255 on 8 x 8 means (as seam.py).
Per picture column, the seam is the topmost place with 16+ mesh rows over it and 16+ non-mesh rows (the real chunks) under it;
the 12 px over it (mesh side) and the 12 px under it (chunk side) are the two strips, land only: water left out (blue the
largest channel and HSV saturation > 0.3; snow and grey rock stay in). Ratio = mean linear luminance mesh side / chunk side,
target 0.9..1.1, for every state x height, for each mesh-on run given. Usage: ground.py off_dir on_dir [light_dir ...]
Env: FM_SHOTS (comma list of shot names, default the sky5s seam_h<706|200>_<state>), FM_STRIP (px each side, 12),
FM_CLASS (land: water left out; water: only water; all), FM_YMIN (first row searched, 16), FM_INNER (a,b: the real side as rows a..b under the edge and both sides by their median), FM_COLMED=1 (each column's
medians, class pixels only, then the median over the columns; sRGB median triples)."""
import os, sys
import numpy as np

from PIL import Image

off, ons = sys.argv[1], sys.argv[2:]
STATES = ['noon', 'dusk', 'midnight', 'rain', 'thunder']
S = int(os.environ.get('FM_STRIP', '12'))
CLASS = os.environ.get('FM_CLASS', 'land')
INNER = [int(v) for v in os.environ['FM_INNER'].split(',')] if os.environ.get('FM_INNER') else None  # e.g. 24,40: the real side as rows 24..40 under the edge, both sides by the median
YMIN = int(os.environ.get('FM_YMIN', '16'))  # rows above it not searched (the graded sky over the horizon counts as mesh)
SHOTS = os.environ['FM_SHOTS'].split(',') if os.environ.get('FM_SHOTS') else ['seam_h%d_%s' % (h, s) for h in (706, 200) for s in STATES]


def load(d, name):
    tag = os.path.basename(d.rstrip('/'))
    p = os.path.join(d, 'fm_sc_%s_%s.png' % (name, tag))
    return np.asarray(Image.open(p).convert('RGB')).astype(np.float64) if os.path.exists(p) else None


def lum(px):
    a = px / 255.0
    l = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return 0.2126 * l[:, 0] + 0.7152 * l[:, 1] + 0.0722 * l[:, 2]


def lum_px(px):
    a = px / 255.0
    l = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return 0.2126 * l[:, 0] + 0.7152 * l[:, 1] + 0.0722 * l[:, 2]


def land(px):
    mx, mn = px.max(1), px.min(1)
    sat = np.where(mx > 0, (mx - mn) / np.maximum(mx, 1e-9), 0)
    water = (px[:, 2] >= mx) & (sat > 0.3)
    return px if CLASS == 'all' else px[water] if CLASS == 'water' else px[~water]


print('class %s, mesh side %d px over the edge, real side %s, %s' % (CLASS, S, 'rows %d..%d under it' % tuple(INNER) if INNER else '%d px under it' % S, 'medians' if INNER else 'means'))
print('| run | shot | seam columns | land px mesh / chunks | luminance mesh | luminance chunks | ratio | target 0.9..1.1 |')
print('|---|---|---|---|---|---|---|---|')
for on in ons:
    run = os.path.basename(on.rstrip('/'))
    for shot in SHOTS:
        if True:
            a, b = load(on, shot), load(off, shot)
            if a is None or b is None:
                print('| %s | %s | (no shot) |||||| ' % (run, shot)); continue
            H, W = a.shape[:2]
            dm = np.abs(a - b).max(2)
            bm = dm[:H // 8 * 8, :W // 8 * 8].reshape(H // 8, 8, W // 8, 8).mean((1, 3)) > 12
            mask = np.repeat(np.repeat(bm, 8, 0), 8, 1)
            up, lo, n = [], [], 0
            for x in range(0, mask.shape[1], 2):
                col = mask[:, x]
                for y in range(max(16, YMIN), mask.shape[0] - 16):
                    if col[y - 16:y].all() and not col[y:y + (INNER[1] if INNER else 16)].any():
                        up.append(a[y - S:y, x]); lo.append(a[y + INNER[0]:y + INNER[1], x] if INNER else a[y:y + S, x]); n += 1
                        break
            if n < 20:
                print('| %s | %s | %d | (no seam found) |||| ? |' % (run, shot, n)); continue
            if os.environ.get('FM_COLMED'):
                # per column: each side's median (class pixels only), then the median over the columns (water session 11-25)
                cu, cl, ru, rl = [], [], [], []
                for u, l in zip(up, lo):
                    u, l = land(u), land(l)
                    if len(u) < 3 or len(l) < 3: continue
                    cu.append(np.median(lum_px(u))); cl.append(np.median(lum_px(l))); ru.append(np.median(u, 0)); rl.append(np.median(l, 0))
                if len(cu) < 20:
                    print('| %s | %s | %d | %d columns with both sides (too few) |||| ? |' % (run, shot, n, len(cu))); continue
                lu, ll = float(np.median(cu)), float(np.median(cl))
                r = lu / max(ll, 1e-9)
                mu, ml = np.median(np.array(ru), 0), np.median(np.array(rl), 0)
                print('| %s | %s | %d | %d columns | %.4f (%d,%d,%d) | %.4f (%d,%d,%d) | %.3f | %s |' % (run, shot, n, len(cu), lu, *mu, ll, *ml, r, 'pass' if 0.9 <= r <= 1.1 else 'FAIL'))
                continue
            U, L = land(np.concatenate(up)), land(np.concatenate(lo))
            if len(U) < 100 or len(L) < 100:
                print('| %s | %s | %d | %d / %d (too little land) |||| ? |' % (run, shot, n, len(U), len(L))); continue
            lu, ll = (np.median(lum_px(U)), np.median(lum_px(L))) if INNER else (lum(U).mean(), lum(L).mean())
            r = lu / max(ll, 1e-9)
            print('| %s | %s | %d | %d / %d | %.4f | %.4f | %.3f | %s |' % (run, shot, n, len(U), len(L), lu, ll, r, 'pass' if 0.9 <= r <= 1.1 else 'FAIL'))
