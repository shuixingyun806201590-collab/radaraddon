"""A meshArt switch compared: python3 artpair.py <N> <off run> <suffix> <views,...> <label off> <label on> [cmp name]
Copies /root/bench/fm/<off run> shots to art-rN-<suffix>-<view>.png and makes art-rN-<cmp name or suffix>-cmp.png: left the off run,
right round N (/root/bench/fm/art_rN), one row a view."""
import os, sys
from PIL import Image, ImageDraw
n, off, suf, views, lo, ln = int(sys.argv[1]), sys.argv[2], sys.argv[3], sys.argv[4].split(','), sys.argv[5], sys.argv[6]
here = os.path.dirname(os.path.abspath(__file__)); D = os.path.join(here, '../../../docs/ai/tasks/img/farmesh'); F = '/root/bench/fm'
for v in views:
    Image.open('%s/%s/fm_sc_%s_%s.png' % (F, off, v, off)).convert('RGB').quantize(256).save('%s/art-r%d-%s-%s.png' % (D, n, suf, v), optimize=True)
W, H = 640, 360
im = Image.new('RGB', (90 + 2 * (W + 4), 20 + len(views) * (H + 4)), (255, 255, 255)); d = ImageDraw.Draw(im)
d.text((94, 4), lo, fill=0); d.text((94 + W + 4, 4), ln, fill=0)
for i, v in enumerate(views):
    y = 20 + i * (H + 4); d.text((4, y + H // 2), v, fill=0)
    for j, (r) in enumerate((off, 'art_r%d' % n)): im.paste(Image.open('%s/%s/fm_sc_%s_%s.png' % (F, r, v, r)).convert('RGB').resize((W, H)), (90 + j * (W + 4), y))
out = '%s/art-r%d-%s-cmp.png' % (D, n, sys.argv[7] if len(sys.argv) > 7 else suf)
im.quantize(256).save(out, optimize=True); print(out)
