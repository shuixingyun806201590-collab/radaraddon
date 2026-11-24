"""meshArt round images: python3 artround.py <N> [label of N] ; copies /root/bench/fm/art_rN shots to
docs/ai/tasks/img/farmesh/art-rN-<view>.png, the strip art-rN-cmp.png (round N-1 | round N) and art-rN-check.txt (artcheck)."""
import os, subprocess, sys
from PIL import Image, ImageDraw
n = int(sys.argv[1]); lab = sys.argv[2] if len(sys.argv) > 2 else ''
here = os.path.dirname(os.path.abspath(__file__)); D = os.path.join(here, '../../../docs/ai/tasks/img/farmesh'); F = '/root/bench/fm'
views = ['h100', 'h400', 'h400d30', 'h2000', 'h8000']
for v in views:
    Image.open('%s/art_r%d/fm_sc_%s_art_r%d.png' % (F, n, v, n)).convert('RGB').quantize(256).save('%s/art-r%d-%s.png' % (D, n, v), optimize=True)
W, H = 640, 360
im = Image.new('RGB', (90 + 2 * (W + 4), 20 + len(views) * (H + 4)), (255, 255, 255)); d = ImageDraw.Draw(im)
d.text((94, 4), 'r%d' % (n - 1), fill=0); d.text((94 + W + 4, 4), 'r%d %s' % (n, lab), fill=0)
for i, v in enumerate(views):
    y = 20 + i * (H + 4); d.text((4, y + H // 2), v, fill=0)
    for j, r in enumerate((n - 1, n)): im.paste(Image.open('%s/art_r%d/fm_sc_%s_art_r%d.png' % (F, r, v, r)).convert('RGB').resize((W, H)), (90 + j * (W + 4), y))
im.quantize(256).save('%s/art-r%d-cmp.png' % (D, n), optimize=True)
subprocess.run([sys.executable, os.path.join(here, 'artcheck.py'), '%s/art_r%d' % (F, n - 1), '%s/art_r%d' % (F, n), '-o', '%s/art-r%d-check.txt' % (D, n)], check=True)
