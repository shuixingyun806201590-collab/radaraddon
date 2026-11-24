#!/usr/bin/env python3
"""Luminance outward from the loaded square's west edge (v3v8 duskprof shots: yaw 90 = west, pitch from the CHECK line).
Edge: the west side of the render-distance square about the camera's chunk, x = (floor(camX / 16) - RD) * 16 (FM_RD, 8).
For each distance past it (0, 128, 256, 512, 1024 by default; FM_DIST), the picture row where the surface at FM_GROUND (63, the sea)
lies on the middle column (vertical fov 70), and the mean linear luminance and sRGB of a 9 x 81 px patch there.
Usage: edgeprof.py shot run_dir [run_dir ...]"""
import os, re, sys
import numpy as np
from PIL import Image

shot, runs = sys.argv[1], sys.argv[2:]
RD = int(os.environ.get('FM_RD', '8'))
G = float(os.environ.get('FM_GROUND', '63'))
DIST = [int(x) for x in os.environ.get('FM_DIST', '0,128,256,512,1024').split(',')]


def lum(px):
    a = px / 255.0
    l = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return (0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]).mean()


print('surface y %.0f, render distance %d; columns: distance past the edge (blocks)' % (G, RD))
print('| run | camera | edge x | ' + ' | '.join('%d' % d for d in DIST) + ' |')
print('|---|---|---|' + '---|' * len(DIST))
for d in runs:
    tag = os.path.basename(d.rstrip('/'))
    log = open(os.path.join(d, 'fm.log'), errors='replace').read()
    m = re.search(r'CHECK fm_sc_%s_%s\.png camera (\S+) (\S+) (\S+) yaw (\S+) pitch (\S+)' % (shot, tag), log)
    p = os.path.join(d, 'fm_sc_%s_%s.png' % (shot, tag))
    if not m or not os.path.exists(p):
        print('| %s | (no shot) |' % tag); continue
    cx, cy, cz, yaw, pitch = map(float, m.groups())
    a = np.asarray(Image.open(p).convert('RGB')).astype(np.float64)
    H, W = a.shape[:2]
    f = (H / 2) / np.tan(np.radians(35))
    ex = (np.floor(cx / 16) - RD) * 16
    cells = []
    for dd in DIST:
        D = cx - ex + dd
        dep = np.degrees(np.arctan((cy - G) / D))
        y = int(round(H / 2 + f * np.tan(np.radians(dep - pitch))))
        if y < 4 or y > H - 5:
            cells.append('(out of frame)'); continue
        patch = a[y - 4:y + 5, W // 2 - 40:W // 2 + 41]
        cells.append('%.4f (%s) row %d' % (lum(patch), ','.join('%d' % v for v in patch.reshape(-1, 3).mean(0)), y))
    print('| %s | %.0f %.0f %.0f pitch %.0f | %.0f | %s |' % (tag, cx, cy, cz, pitch, ex, ' | '.join(cells)))
