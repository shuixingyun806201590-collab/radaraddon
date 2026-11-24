#!/usr/bin/env python3
"""Horizon band of named shots across runs (sunset / midnight, 11-24). For each shot fm_sc_<name>_<tag>.png (pitch from the name:
'd10' = 10 down, else level; vertical fov 70) and each run: the band 0..3 degrees over the horizon row, and the sky 6..9 degrees
over it in the same frame: mean sRGB and mean linear luminance (Rec. 709). A side-by-side jpg per shot, runs in the order given.
Also the ground: the lower 40% of the frame, water (blue the largest, saturation > 0.3) and land (the rest) apart.
Usage: horizon.py out_prefix shot1,shot2,... run_dir1 run_dir2 ..."""
import os, sys
import numpy as np
from PIL import Image, ImageDraw

out, shots, runs = sys.argv[1], sys.argv[2].split(','), sys.argv[3:]


def lum(px):
    a = px / 255.0
    l = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return (0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]).mean()


gl = []
print('| shot | run | band 0..3 deg RGB | band lum | sky 6..9 deg RGB | sky lum | band / sky |')
print('|---|---|---|---|---|---|---|')
for s in shots:
    ims = []
    for d in runs:
        tag = os.path.basename(d.rstrip('/'))
        p = os.path.join(d, 'fm_sc_%s_%s.png' % (s, tag))
        if not os.path.exists(p):
            print('| %s | %s | (no shot) |||||' % (s, tag)); ims.append(None); continue
        a = np.asarray(Image.open(p).convert('RGB')).astype(np.float64)
        H = a.shape[0]
        f = (H / 2) / np.tan(np.radians(35))
        pitch = 10 if 'd10' in s else 0
        hz = H / 2 - f * np.tan(np.radians(pitch))

        def rows(d0, d1):
            return int(round(hz - f * np.tan(np.radians(d1)))), int(round(hz - f * np.tan(np.radians(d0))))
        b0, b1 = rows(0, 3); k0, k1 = rows(6, 9)
        band, sky = a[max(b0, 0):b1], a[max(k0, 0):k1]
        bl, kl = lum(band), lum(sky)
        print('| %s | %s | %s | %.4f | %s | %.4f | %.2f |' % (s, tag, ','.join('%d' % v for v in band.reshape(-1, 3).mean(0)), bl,
                                                       ','.join('%d' % v for v in sky.reshape(-1, 3).mean(0)), kl, bl / max(kl, 1e-9)))
        low = a[a.shape[0] * 6 // 10:].reshape(-1, 3)
        mx, mn = low.max(1), low.min(1)
        w = (low[:, 2] >= mx) & ((mx - mn) / np.maximum(mx, 1e-9) > 0.3)
        gl.append('| %s | %s | %s | %s |' % (s, tag, '%.3f (%s)' % (lum(low[w]), ','.join('%d' % v for v in low[w].mean(0))) if w.any() else '-',
                                           '%.3f (%s)' % (lum(low[~w]), ','.join('%d' % v for v in low[~w].mean(0))) if (~w).any() else '-'))
        ims.append((tag, a.astype(np.uint8)))
    W, Hh = 640, 360
    im = Image.new('RGB', (len(runs) * (W + 4), Hh + 18), 'white')
    dr = ImageDraw.Draw(im)
    for i, x in enumerate(ims):
        if x is None: continue
        dr.text((i * (W + 4) + 4, 3), '%s  %s' % (s, x[0]), fill=0)
        im.paste(Image.fromarray(x[1]).resize((W, Hh)), (i * (W + 4), 18))
    im.save('%s-%s.jpg' % (out, s), quality=85)
print()
print('| shot | run | ground water lum (RGB), lower 40% | ground land lum (RGB) |')
print('|---|---|---|---|')
print('\n'.join(gl))
