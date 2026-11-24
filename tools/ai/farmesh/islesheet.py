#!/usr/bin/env python3
"""White-island evidence sheet: the art shots with the aimed pixels marked, then each island's standing and 60-up shots.
Usage: islesheet.py isles_dir art_dir art_tag out.png"""
import os, re, sys
from PIL import Image, ImageDraw

d, art, tag, out = sys.argv[1:5]
log = open(os.path.join(d, 'out.txt'), errors='replace').read()
hits = re.findall(r'ISLEHIT (\w+) pixel (\d+) (\d+) from h (\d+) \(fov \d+\) -> (-?\d+) (-?\d+): surface (\d+), ocean floor (\d+), sea \d+, biome (\S+)', log)
stats = {m[0]: m[1] for m in re.findall(r'ISLESTAT (\w+) at .*?columns: \{(.*?)\}', log)}
W, H = 480, 270
rows = []
# the art shots, the aimed pixels marked
top = []
for h in sorted({int(x[3]) for x in hits}):
    im = Image.open(os.path.join(art, 'fm_sc_h%d_%s.png' % (h, tag))).convert('RGB')
    dr = ImageDraw.Draw(im)
    for n, u, v, hh, x, z, *_ in hits:
        if int(hh) == h:
            u, v = int(u), int(v)
            dr.ellipse((u - 9, v - 9, u + 9, v + 9), outline=(255, 0, 0), width=3)
            dr.text((u + 12, v - 8), '%s (%s, %s)' % (n, x, z), fill=(255, 0, 0))
    top.append((im.resize((W, H)), '%s h%d: aimed pixels' % (tag, h)))
rows.append(top)
for n, u, v, hh, x, z, sf, fl, b in hits:
    r = []
    for k in ('stand', 'down'):
        p = os.path.join(d, 'fm_sc_%s_%s_isles.png' % (n, k))
        if os.path.exists(p):
            r.append((Image.open(p).convert('RGB').resize((W, H)), '%s %s at %s %s (%s); %s' % (n, 'standing, level, +x' if k == 'stand' else '60 up, straight down (+x up)', x, z, b.replace('minecraft:', ''), stats.get(n, '') if k == 'down' else '')))
    rows.append(r)
L = 16
sheet = Image.new('RGB', (2 * W + 4, len(rows) * (H + L + 4)), (255, 255, 255))
dr = ImageDraw.Draw(sheet)
for i, r in enumerate(rows):
    for j, (im, lab) in enumerate(r):
        x, y = j * (W + 4), i * (H + L + 4)
        dr.text((x + 4, y + 2), lab[:110], fill=(0, 0, 0))
        sheet.paste(im, (x, y + L))
sheet = sheet.quantize(256, method=Image.Quantize.MEDIANCUT)
sheet.save(out, optimize=True)
print(out, sheet.size, os.path.getsize(out))
