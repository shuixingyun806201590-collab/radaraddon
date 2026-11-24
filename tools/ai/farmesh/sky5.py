#!/usr/bin/env python3
"""Horizon band acceptance (FmTest sky5: shots sky_h<h>_<state>_<tag>.png, camera level).
For each height and state: the mean linear luminance (sRGB -> linear, Rec. 709 weights) of the strip 0..3 degrees over the
picture's middle row (the level camera's horizon) in the mesh-off, mesh-on and mesh-on + light runs, the ratio on / off
(gate <= 1.15), and for the light run the mean linear luminance of the lower half's land (blue-dominant water left out).
A strip image: rows the states, columns off | on | on + light. Usage: sky5.py off_dir on_dir light_dir out_prefix"""
import os, sys
import numpy as np
from PIL import Image, ImageDraw

off, on, light, out = sys.argv[1:5]
STATES = ['noon', 'dusk', 'midnight', 'rain', 'thunder']


def lin(a):
    a = a / 255.0
    return np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)


def lum(rgb):
    l = lin(rgb.astype(np.float64))
    return 0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]


def shot(d, h, s):
    tag = os.path.basename(d.rstrip('/'))
    p = os.path.join(d, 'fm_sc_sky_h%d_%s_%s.png' % (h, s, tag))
    return np.asarray(Image.open(p).convert('RGB')) if os.path.exists(p) else None


def fogof(d, h, s):
    """FOGCOLOR x255 logged right after the CHECK line of this shot (FmTest from 8c402ead4 on), else '-'."""
    p = os.path.join(d, 'fm.log')
    if not os.path.exists(p): return '-'
    L = open(p, errors='replace').read().split('\n')
    for i, l in enumerate(L):
        if l.startswith('CHECK fm_sc_sky_h%d_%s_' % (h, s)):
            for m in L[i + 1:i + 6]:
                if 'FOGCOLOR' in m:
                    return m.split('(x255 ')[1].split(')')[0].replace(' ', ',')
    return '-'


rgbrows = []
rows = []
for h in (706, 200):
    print('== h%d (strip: rows 0..3 degrees over the middle row; ratio gate <= 1.15)' % h)
    print('| state | band off | band on | on/off | band on+light | (on+light)/off | land on | land on+light |')
    print('|---|---|---|---|---|---|---|---|')
    for s in STATES:
        ims = [shot(d, h, s) for d in (off, on, light)]
        if ims[0] is None:
            print('| %s | (no shot) |' % s)
            continue
        H = ims[0].shape[0]
        f = (H / 2) / np.tan(np.radians(35))
        r0, r1 = int(H / 2 - np.tan(np.radians(3)) * f), H // 2
        band = [lum(im[r0:r1]).mean() if im is not None else float('nan') for im in ims]

        def land(im):
            if im is None: return float('nan')
            low = im[H // 2:].astype(np.int16)
            water = (low[..., 2] > low[..., 0] + 25) & (low[..., 2] >= low[..., 1])
            l = lum(im[H // 2:])
            return l[~water].mean() if (~water).any() else float('nan')
        rgb = ['%d,%d,%d' % tuple(np.round(im[r0:r1].reshape(-1, 3).mean(0))) if im is not None else '-' for im in ims]
        rgbrows.append('| %d | %s | %s | %s | %s | %s | %s |' % (h, s, rgb[0], rgb[1], rgb[2], fogof(off, h, s), fogof(on, h, s)))
        print('| %s | %.4f | %.4f | %.3f%s | %.4f | %.3f%s | %.4f | %.4f |' % (
            s, band[0], band[1], band[1] / band[0], ' FAIL' if band[1] / band[0] > 1.15 else '', band[2], band[2] / band[0], ' FAIL' if band[2] / band[0] > 1.15 else '', land(ims[1]), land(ims[2])))
        rows.append((h, s, ims))
print('== band mean sRGB (0..255) and the fog colour logged at that shot (x255; off run = vanilla fog)')
print('| height | state | band off | band on | band on+light | fog (off run) | fog (on run) |')
print('|---|---|---|---|---|---|---|')
print('\n'.join(rgbrows))
W, Hh = 480, 270
for h in (706, 200):
    rr = [r for r in rows if r[0] == h]
    if not rr: continue
    im = Image.new('RGB', (70 + 3 * (W + 4), 18 + len(rr) * (Hh + 4)), 'white')
    d = ImageDraw.Draw(im)
    for j, lab in enumerate(('mesh off (vanilla)', 'mesh on', 'mesh on + meshArtLight')):
        d.text((70 + j * (W + 4) + 4, 4), 'h%d %s' % (h, lab), fill=0)
    for i, (_, s, ims) in enumerate(rr):
        y = 18 + i * (Hh + 4)
        d.text((4, y + Hh // 2), s, fill=0)
        for j, a in enumerate(ims):
            if a is not None: im.paste(Image.fromarray(a).resize((W, Hh)), (70 + j * (W + 4), y))
    im.quantize(256).save('%s-h%d.png' % (out, h), optimize=True)
    print('strip: %s-h%d.png' % (out, h))
