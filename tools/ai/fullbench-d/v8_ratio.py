#!/usr/bin/env python3
"""台架D V8: band ratio = band(version, mesh on) / band(V0, mesh off) for every shot, the band exactly as horizon.py
(geometric horizon row from pitch, vertical fov 70; band 0..3 deg over it; linear Rec.709 luminance mean).
Usage: v8_ratio.py <V0 dir> <run dir> [<run dir> ...]   (files fm_sc_<shot>_<tag>.png, tag = dir basename)"""
import os, sys, glob, re
import numpy as np
from PIL import Image


def lum(px):
    a = px / 255.0
    l = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return (0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]).mean()


def band(p, shot):
    a = np.asarray(Image.open(p).convert('RGB')).astype(np.float64)
    H = a.shape[0]
    f = (H / 2) / np.tan(np.radians(35))
    hz = H / 2 - f * np.tan(np.radians(10 if 'd10' in shot else 0))
    b0, b1 = int(round(hz - f * np.tan(np.radians(3)))), int(round(hz))
    return lum(a[max(b0, 0):b1])


ref, runs = sys.argv[1], sys.argv[2:]
rt = os.path.basename(ref.rstrip('/'))
shots = sorted(re.sub(r'^fm_sc_|_%s\.png$' % rt, '', os.path.basename(p)) for p in glob.glob(os.path.join(ref, 'fm_sc_*_%s.png' % rt)))
print('| shot | V0 band lum | ' + ' | '.join('%s ratio' % os.path.basename(r.rstrip('/')) for r in runs) + ' |')
print('|---|---|' + '---|' * len(runs))
for s in shots:
    r0 = band(os.path.join(ref, 'fm_sc_%s_%s.png' % (s, rt)), s)
    cells = []
    for r in runs:
        t = os.path.basename(r.rstrip('/'))
        p = os.path.join(r, 'fm_sc_%s_%s.png' % (s, t))
        if not os.path.exists(p):
            cells.append('-'); continue
        q = band(p, s) / max(r0, 1e-9)
        cells.append('%.3f%s' % (q, '' if 0.9 <= q <= 1.1 else (' (>1.1, ≤1.15)' if q <= 1.15 else ' (>1.15)' if q > 1 else ' (<0.9)')))
    print('| %s | %.4f | %s |' % (s, r0, ' | '.join(cells)))
