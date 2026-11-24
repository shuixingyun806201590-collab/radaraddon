"""FAR-MESH with a shader pack, lighting sheets (Fable 11-24): python3 lightsheet.py <out dir>
For each time (noon 6000, sunset 12500, night 18000, rain at noon): one sheet, rows h400 level / h400 45 down / h150 level /
h150 level middle (enlarged: where Distant Horizons' far terrain meets the mesh), columns (1) no pack (spb10), (2) BSL flat
(spb9, after), (3) BSL lit (spb13 = shaderpack-b@0dbc06314, after). Runs /root/bench/fm/lt_<time>_<1off|2flat|3lit>.
Also: python3 lightsheet.py --cmp <out png> <run A> <run B> [<run C>]: the no-pack shots pixel by pixel (identical share,
share differing by more than 8 in any channel, largest difference), with a difference image (A vs each other)."""
import os, sys
from PIL import Image, ImageDraw, ImageChops

F = '/root/bench/fm'
VIEWS = [('h400 level', 'fm_h400_level_%s.png', None), ('h400 45 down', 'fm_h400_down45_%s.png', None), ('h150 level', 'fm_h150_level_%s.png', None),
         ('h150 level, middle x2', 'fm_h150_level_%s.png', (320, 250, 960, 470))]
W, H = 560, 315


def sheet(time, out):
    cols = [('(1) no pack, spb10', 'lt_%s_1off' % time), ('(2) BSL flat, spb9 after', 'lt_%s_2flat' % time), ('(3) BSL lit, spb13 after', 'lt_%s_3lit' % time)]
    im = Image.new('RGB', (150 + 3 * (W + 4), 40 + len(VIEWS) * (H + 4)), (255, 255, 255)); d = ImageDraw.Draw(im)
    d.text((4, 4), 'FAR-MESH with BSL, lighting: %s' % time, fill=(0, 0, 0))
    for j, (lab, _) in enumerate(cols): d.text((150 + j * (W + 4) + 4, 22), lab, fill=(0, 0, 0))
    for i, (lab, pat, crop) in enumerate(VIEWS):
        y = 40 + i * (H + 4); d.text((4, y + H // 2), lab, fill=(0, 0, 0))
        for j, (_, run) in enumerate(cols):
            p = os.path.join(F, run, pat % run)
            if not os.path.exists(p):
                d.text((150 + j * (W + 4) + 10, y + H // 2), 'missing ' + os.path.basename(p), fill=(200, 0, 0)); continue
            s = Image.open(p).convert('RGB')
            if crop: s = s.crop(crop)
            im.paste(s.resize((W, H)), (150 + j * (W + 4), y))
    im.quantize(256).save(out, optimize=True); print(out, os.path.getsize(out) // 1024, 'KB')


def cmp(out, runs):
    base = runs[0]; rows = []
    for lab, pat, _ in VIEWS[:3] + [('h400 back', 'fm_h400_back_%s.png', None), ('h150 45 down', 'fm_h150_down45_%s.png', None)]:
        a = Image.open(os.path.join(F, base, pat % base)).convert('RGB')
        for other in runs[1:]:
            b = Image.open(os.path.join(F, other, pat % other)).convert('RGB')
            dif = ImageChops.difference(a, b); px = dif.load(); w, h = dif.size
            same = big = 0; most = 0
            for yy in range(h):
                for xx in range(w):
                    m = max(px[xx, yy]); most = max(most, m)
                    if m == 0: same += 1
                    if m > 8: big += 1
            print('%-12s %s vs %s: identical %.2f%%, differing > 8: %.3f%%, largest difference %d' % (lab, base, other, 100 * same / (w * h), 100 * big / (w * h), most))
            rows.append((lab + ': ' + other, a, b, dif.point(lambda v: min(255, v * 8))))
    im = Image.new('RGB', (3 * (W + 4), len(rows) * (H + 18)), (255, 255, 255)); d = ImageDraw.Draw(im)
    for i, (lab, a, b, dd) in enumerate(rows):
        y = i * (H + 18)
        for j, (l2, s) in enumerate(((base, a), (lab, b), ('difference x8', dd))):
            d.text((j * (W + 4) + 4, y + 2), l2, fill=(0, 0, 0)); im.paste(s.resize((W, H)), (j * (W + 4), y + 16))
    im.quantize(256).save(out, optimize=True); print(out, os.path.getsize(out) // 1024, 'KB')


if sys.argv[1] == '--cmp':
    cmp(sys.argv[2], sys.argv[3:])
else:
    for t in ('noon', 'sunset', 'night', 'rain'):
        sheet(t, os.path.join(sys.argv[1], 'sp-b-light-%s.png' % t))
