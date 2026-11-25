#!/usr/bin/env python3
"""Per-pixel diff of the band and sky (rows from the top down to 3 degrees under the horizon; vertical fov 70, pitch from the
name: 'd10' = 10 down) between a reference run and a test run, for named shots. Per shot: the test / reference linear
luminance per pixel (median, p5, p95), the share of pixels darker by more than 2% / 5% and brighter by more than 5%, the
largest per-channel sRGB difference, and a diff image (grey = equal, blue = test darker, red = test brighter, x4).
Usage: pixdiff.py out_prefix shot1,shot2 ref_dir test_dir"""
import os, sys
import numpy as np
from PIL import Image

out, shots, ref, test = sys.argv[1], sys.argv[2].split(','), sys.argv[3], sys.argv[4]


def lin(a):
    a = a / 255.0
    l = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return 0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]


def load(d, s):
    tag = os.path.basename(d.rstrip('/'))
    return np.asarray(Image.open(os.path.join(d, 'fm_sc_%s_%s.png' % (s, tag))).convert('RGB')).astype(np.float64)


print('| shot | rows | ratio median | p5 | p95 | darker >2% | darker >5% | brighter >5% | max channel diff |')
print('|---|---|---|---|---|---|---|---|---|')
for s in shots:
    a, b = load(ref, s), load(test, s)
    H = a.shape[0]
    f = (H / 2) / np.tan(np.radians(35))
    hz = H / 2 - f * np.tan(np.radians(10 if 'd10' in s else 0))
    r1 = int(round(hz + f * np.tan(np.radians(3))))
    A, B = a[:r1], b[:r1]
    la, lb = lin(A), lin(B)
    r = lb / np.maximum(la, 1e-6)
    print('| %s | 0..%d | %.3f | %.3f | %.3f | %.1f%% | %.1f%% | %.1f%% | %d |' % (s, r1, np.median(r), np.percentile(r, 5), np.percentile(r, 95),
          100 * (r < 0.98).mean(), 100 * (r < 0.95).mean(), 100 * (r > 1.05).mean(), np.abs(B - A).max()))
    d = np.clip(128 + 4 * (lb - la)[..., None] * 255 * np.array([1, 0, -1]) + 0, 0, 255)
    g = np.full_like(A, 128.0)
    g[..., 0] = np.clip(128 + 4 * 255 * (lb - la), 0, 255)
    g[..., 2] = np.clip(128 - 4 * 255 * (lb - la), 0, 255)
    Image.fromarray(g.astype(np.uint8)).save('%s-%s.png' % (out, s), optimize=True)
