#!/usr/bin/env python3
"""Bench B: compare two tp-hop sequences (same hops, meshComposite false vs true), frame by frame.
usage: a1_compare.py <dir_false> <dir_true> [out_montage.png]
Per frame: black pixels (max channel < 12, i.e. nothing drawn), "sky below the horizon" pixels (bright sky-blue under the
horizon row: holes that show the sky through the ground/sea), and the hop's chat reply (did it land).
"""
import sys, glob, os
import numpy as np
from PIL import Image

a, b = sys.argv[1], sys.argv[2]
out = sys.argv[3] if len(sys.argv) > 3 else None
ui = np.zeros((720, 1280), bool); ui[0:230, 0:200] = True; ui[540:690, 0:665] = True

def stats(p):
    im = np.array(Image.open(p).convert('RGB')).astype(int)
    black = ((im.max(axis=2) < 12) & ~ui).sum()
    # pitch 20 deg down, vfov 70: horizon at about row 360 - 514*tan(20 deg) = 173; look well below it (rows > 260)
    below = np.zeros_like(ui); below[260:, :] = True
    sky = ((im[..., 2] > 200) & (im[..., 1] > 170) & (im[..., 0] > 120) & below & ~ui).sum()
    return black, sky

def landed(d):
    p = os.path.join(d, 'chat.txt')
    if not os.path.exists(p): return '?'
    lines = open(p).read().splitlines()
    return f"{sum('Teleported' in l for l in lines)}/{len(lines)}"

print(f'hops landed: false {landed(a)}  true {landed(b)}')
print('hop  false:black sky-below | true:black sky-below')
tot = [0, 0, 0, 0]
fa, fb = sorted(glob.glob(a + '/hop*.png')), sorted(glob.glob(b + '/hop*.png'))
for x, y in zip(fa, fb):
    s1, s2 = stats(x), stats(y)
    tot = [tot[0] + s1[0], tot[1] + s1[1], tot[2] + s2[0], tot[3] + s2[1]]
    print(f'{os.path.basename(x)[3:5]}   {s1[0]:7d} {s1[1]:7d} | {s2[0]:7d} {s2[1]:7d}')
print(f'sum  {tot[0]:7d} {tot[1]:7d} | {tot[2]:7d} {tot[3]:7d}')
if out:
    pick = list(range(0, len(fa), 3))
    w = Image.new('RGB', (1280, 180 * len(pick)))
    for r, i in enumerate(pick):
        w.paste(Image.open(fa[i]).resize((640, 360)).crop((0, 90, 640, 270)), (0, 180 * r))
        w.paste(Image.open(fb[i]).resize((640, 360)).crop((0, 90, 640, 270)), (640, 180 * r))
    w.save(out)
