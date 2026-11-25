#!/usr/bin/env python3
"""Cloud / shadow alignment (FmTest cloudalign: cl_<time>_d90, straight down looking north: right = east, up = north).
Cloud mask: bright, unsaturated pixels (min channel >= FM_CLOUDMIN, 200; saturation < 0.15). Shadow mask: other pixels whose
luminance is under 0.8 x their 61 px box mean (cloud pixels left out of the mean). The cloud mask is scaled about the middle by
(camera - cloud) / (camera - ground) onto the ground's scale, then cross-correlated with the shadow mask (FFT); the peak is the
shadow's offset from its cloud, in px and in blocks ((camera - ground) / f per px). Expected: (cloudY - ground) / tan(sun
elevation) toward the east, the sun's elevation from the time (noon 90, 10000: 30 degrees in the west).
Usage: cloudalign.py run_dir camera_y cloud_y ground_y"""
import math, os, sys
import numpy as np
from PIL import Image

d, cam, cy, gy = sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), float(sys.argv[4])
tag = os.path.basename(d.rstrip('/'))
CMIN = int(os.environ.get('FM_CLOUDMIN', '200'))


def box(a, r):
    c = np.cumsum(np.cumsum(np.pad(a, ((r + 1, r), (r + 1, r)), mode='edge'), 0), 1)
    return (c[2 * r + 1:, 2 * r + 1:] - c[:-2 * r - 1, 2 * r + 1:] - c[2 * r + 1:, :-2 * r - 1] + c[:-2 * r - 1, :-2 * r - 1]) / (2 * r + 1) ** 2


print('| shot | sun elevation | cloud px | shadow px | offset px (x east, y north) | offset blocks | expected blocks east | peak / mean |')
print('|---|---|---|---|---|---|---|---|')
for name, elev in (('cl_noon_d90', 90.0), ('cl_t10000_d90', 30.0)):
    p = os.path.join(d, 'fm_sc_%s_%s.png' % (name, tag))
    if not os.path.exists(p):
        print('| %s | (no shot) |' % name); continue
    a = np.asarray(Image.open(p).convert('RGB')).astype(np.float64)
    H, W = a.shape[:2]
    f = (H / 2) / math.tan(math.radians(35))
    mx, mn = a.max(2), a.min(2)
    sat = (mx - mn) / np.maximum(mx, 1)
    cloud = (mn >= CMIN) & (sat < 0.15)
    lum = a.mean(2)
    w = (~cloud).astype(float)
    mean = box(lum * w, 30) / np.maximum(box(w, 30), 1e-6)
    shadow = (~cloud) & (lum < 0.8 * mean)
    k = (cam - cy) / (cam - gy)
    ys, xs = np.nonzero(cloud)
    cs = np.zeros((H, W))
    ny = np.round(H / 2 + (ys - H / 2) * k).astype(int); nx = np.round(W / 2 + (xs - W / 2) * k).astype(int)
    ok = (ny >= 0) & (ny < H) & (nx >= 0) & (nx < W)
    cs[ny[ok], nx[ok]] = 1
    A = cs - cs.mean(); B = shadow.astype(float) - shadow.mean()
    c = np.real(np.fft.ifft2(np.fft.fft2(B) * np.conj(np.fft.fft2(A))))
    c = np.fft.fftshift(c)
    py, px = np.unravel_index(np.argmax(c), c.shape)
    oy, ox = py - H // 2, px - W // 2
    bpp = (cam - gy) / f
    exp = (cy - gy) / math.tan(math.radians(elev)) if elev < 90 else 0.0
    print('| %s | %.0f | %d | %d | %+d, %+d | %+.0f east, %+.0f north | %+.0f | %.1f |' % (name, elev, cloud.sum(), shadow.sum(), ox, -oy, ox * bpp, -oy * bpp, exp, c.max() / max(np.abs(c).mean(), 1e-9)))
