"""meshArt round images: python3 artround.py <N> [label of N] [previous round, N-1] ; copies /root/bench/fm/art_rN shots to
docs/ai/tasks/img/farmesh/art-rN-<view>.png, the strip art-rN-cmp.png (previous round | round N) and art-rN-check.txt (artcheck)."""
import os, subprocess, sys
from PIL import Image, ImageDraw
# SITE (env): a second camera's runs, art_rN<SITE> (t: temperate 4288 192, m: mountain 4544 3264), images art-rN<SITE>-*
S = os.environ.get('SITE', '')
n = int(sys.argv[1]); lab = sys.argv[2] if len(sys.argv) > 2 else ''; pv = int(sys.argv[3]) if len(sys.argv) > 3 else n - 1
here = os.path.dirname(os.path.abspath(__file__)); D = os.path.join(here, '../../../docs/ai/tasks/img/farmesh'); F = '/root/bench/fm'
views = [v for v in ['h100', 'h100u10', 'h150', 'h400', 'h400d30', 'h2000', 'h8000'] if os.path.exists('%s/art_r%d%s/fm_sc_%s_art_r%d%s.png' % (F, n, S, v, n, S))]
for v in views:
    Image.open('%s/art_r%d%s/fm_sc_%s_art_r%d%s.png' % (F, n, S, v, n, S)).convert('RGB').quantize(256).save('%s/art-r%d%s-%s.png' % (D, n, S, v), optimize=True)
W, H = 640, 360
im = Image.new('RGB', (90 + 2 * (W + 4), 20 + len(views) * (H + 4)), (255, 255, 255)); d = ImageDraw.Draw(im)
d.text((94, 4), 'r%d' % pv, fill=0); d.text((94 + W + 4, 4), 'r%d %s' % (n, lab), fill=0)
for i, v in enumerate(views):
    y = 20 + i * (H + 4); d.text((4, y + H // 2), v, fill=0)
    for j, r in enumerate((pv, n)):
        q = '%s/art_r%d%s/fm_sc_%s_art_r%d%s.png' % (F, r, S, v, r, S)
        if os.path.exists(q): im.paste(Image.open(q).convert('RGB').resize((W, H)), (90 + j * (W + 4), y))
        else: d.text((90 + j * (W + 4) + 10, y + H // 2), 'not shot in r%d' % r, fill=(200, 0, 0))
im.quantize(256).save('%s/art-r%d%s-cmp.png' % (D, n, S), optimize=True)
if os.path.isdir('%s/art_r%d%s' % (F, pv, S)): subprocess.run([sys.executable, os.path.join(here, 'artcheck.py'), '%s/art_r%d%s' % (F, pv, S), '%s/art_r%d%s' % (F, n, S), '-o', '%s/art-r%d%s-check.txt' % (D, n, S)], check=True)
else: print('no r%d%s to check against' % (pv, S))
