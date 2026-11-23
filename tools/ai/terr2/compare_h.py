#!/usr/bin/env python3
"""vanilla | Epic Terrain | hybrid (guide map + vanilla noise), same window, same drawing."""
import os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from render_bin import render, FONT, D

W = 1000
rows = [(f'{D}/van.bin', '原版 1.20.1'), (f'{D}/et.bin', '史诗地形数据包'), (f'{D}/hyb3.bin', '新做法：引导图 + 原版噪声（真实生成器）')]
ims = []
for p, t in rows:
    im, st, hl = render(p, t)
    big = im
    ims.append((im.resize((W, int(im.size[1] * W / im.size[0])), Image.LANCZOS), t,
                f'最高 y{int(hl.max())}，中位 y{int(np.percentile(hl, 50))}；平原 {st["plains"]}% 森林 {st["forest"]}% 草原 {st["steppe"]}% 荒漠 {st["desert"]}%'))
    if 'hyb' in p: big.save(f'{D}/hybrid-full.png')
Hh = max(i.size[1] for i, _, _ in ims)
c = Image.new('RGB', (W * 3 + 40, Hh + 90), (24, 24, 28)); d = ImageDraw.Draw(c)
f = ImageFont.truetype(FONT, 26); fs = ImageFont.truetype(FONT, 18)
for k, (im, t, note) in enumerate(ims):
    c.paste(im, (k * (W + 20), 50)); d.text((k * (W + 20) + 10, 12), t, fill='white', font=f); d.text((k * (W + 20) + 10, Hh + 58), note, fill=(200, 200, 200), font=fs)
c.save(f'{D}/compare_hybrid.png')
print('ok')
