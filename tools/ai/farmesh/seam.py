#!/usr/bin/env python3
"""SP-B seam (FmTest sky5s with a shader pack: seam_h<h>_<state>_<tag>.png, the player looking down at its loaded chunks' edge).
The mesh's pixels: where the mesh-on shot differs from the same view with the mesh not drawn (meshWithShaders off), by more
than 12/255 on 8 x 8 means. Per picture column, the seam is the topmost place with 16+ mesh rows over it and 16+ non-mesh
(the real chunks) under it; the 8 px over it (mesh) and the 8 px under it (chunks) are the two strips.
Per height and state: the mean linear luminance ratio mesh / chunks (gate 0.9..1.1), the hue difference in degrees (gate
<= 10; a strip with mean saturation < 0.08 counts as grey, left out of the hue check), the saturation ratio (0.85..1.15).
A side-by-side crop (mesh on | mesh not drawn) of the seam's middle for each state. Usage: seam.py on_dir off_dir out_prefix"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw

on, off, out = sys.argv[1:4]
STATES = ['noon', 'dusk', 'midnight', 'rain', 'thunder']


def load(d, name):
    tag = os.path.basename(d.rstrip('/'))
    p = os.path.join(d, 'fm_sc_%s_%s.png' % (name, tag))
    return np.asarray(Image.open(p).convert('RGB')).astype(np.float64) if os.path.exists(p) else None


def lin(a):
    a = a / 255.0
    return np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)


def hsv(px):
    r, g, b = (px[:, 0] / 255, px[:, 1] / 255, px[:, 2] / 255)
    mx, mn = np.maximum(np.maximum(r, g), b), np.minimum(np.minimum(r, g), b)
    d = mx - mn
    s = np.where(mx > 0, d / np.maximum(mx, 1e-9), 0)
    h = np.zeros_like(mx)
    m = d > 1e-9
    rr = m & (mx == r); gg = m & (mx == g) & ~rr; bb = m & ~rr & ~gg
    h[rr] = ((g - b)[rr] / d[rr]) % 6
    h[gg] = (b - r)[gg] / d[gg] + 2
    h[bb] = (r - g)[bb] / d[bb] + 4
    return h * 60, s


def circ_mean(h):
    a = np.radians(h)
    return np.degrees(np.arctan2(np.sin(a).mean(), np.cos(a).mean())) % 360


allpass = True
crops = []
print('| height | state | seam columns | luminance mesh / chunks | hue mesh, chunks (difference) | saturation mesh / chunks | verdict |')
print('|---|---|---|---|---|---|---|')
for h in (706, 200):
    for s in STATES:
        a, b = load(on, 'seam_h%d_%s' % (h, s)), load(off, 'seam_h%d_%s' % (h, s))
        if a is None or b is None:
            print('| %d | %s | (no shot) |' % (h, s)); allpass = False
            continue
        H, W = a.shape[:2]
        dm = np.abs(a - b).max(2)
        bm = dm[:H // 8 * 8, :W // 8 * 8].reshape(H // 8, 8, W // 8, 8).mean((1, 3)) > 12
        mask = np.repeat(np.repeat(bm, 8, 0), 8, 1)
        up, lo, n = [], [], 0
        for x in range(0, mask.shape[1], 2):
            col = mask[:, x]
            for y in range(16, mask.shape[0] - 16):
                if col[y - 16:y].all() and not col[y:y + 16].any():
                    up.append(a[y - 8:y, x]); lo.append(a[y:y + 8, x]); n += 1
                    break
        if n < 20:
            print('| %d | %s | %d | (no seam found) | | | ? |' % (h, s, n)); allpass = False
            continue
        U, L = np.concatenate(up), np.concatenate(lo)
        lu = (0.2126 * lin(U[:, 0]) + 0.7152 * lin(U[:, 1]) + 0.0722 * lin(U[:, 2])).mean()
        ll = (0.2126 * lin(L[:, 0]) + 0.7152 * lin(L[:, 1]) + 0.0722 * lin(L[:, 2])).mean()
        hu, su = hsv(U); hl, sl = hsv(L)
        grey = su.mean() < 0.08 or sl.mean() < 0.08
        hm, hc = circ_mean(hu[su >= 0.08]) if (su >= 0.08).any() else float('nan'), circ_mean(hl[sl >= 0.08]) if (sl >= 0.08).any() else float('nan')
        dh = abs((hm - hc + 180) % 360 - 180)
        lr, sr = lu / max(ll, 1e-9), su.mean() / max(sl.mean(), 1e-9)
        ok = 0.9 <= lr <= 1.1 and (grey or dh <= 10) and 0.85 <= sr <= 1.15
        allpass &= ok
        print('| %d | %s | %d | %.3f | %.0f, %.0f (%s) | %.3f | %s |' % (h, s, n, lr, hm, hc, 'grey: not checked' if grey else '%.1f' % dh, sr, 'pass' if ok else 'FAIL'))
        crops.append((h, s, a, b))
print('all five states x h706 / h200: %s' % ('PASS' if allpass else 'FAIL'))
if crops:
    Wc, Hc = 640, 360
    im = Image.new('RGB', (2 * (Wc + 4), len(crops) * (Hc + 16)), 'white')
    d = ImageDraw.Draw(im)
    for i, (h, s, a, b) in enumerate(crops):
        y = i * (Hc + 16)
        d.text((4, y + 2), 'h%d %s: mesh on (meshWithShaders after)' % (h, s), fill=0)
        d.text((Wc + 8, y + 2), 'mesh not drawn (meshWithShaders off)', fill=0)
        im.paste(Image.fromarray(a.astype(np.uint8)).resize((Wc, Hc)), (0, y + 16))
        im.paste(Image.fromarray(b.astype(np.uint8)).resize((Wc, Hc)), (Wc + 4, y + 16))
    im.quantize(256).save(out + '-seam.png', optimize=True)
    print('side by side: %s-seam.png' % out)
