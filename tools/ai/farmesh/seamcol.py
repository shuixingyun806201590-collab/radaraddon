"""Middle-column seam check: python3 seamcol.py <png>... [--step 6]
For each image: the share of rows whose luminance (Rec.709, 0..255) jumps by more than STEP between column 639 and 640 (the
screen's middle, where the z = 0 tile edge lands with the camera on z = 0 heading +x), against the mean of the same share
over every other neighbouring column pair (x, x+1), x = 1..1277 (the baseline: texture and coast edges)."""
import sys
from PIL import Image

args = sys.argv[1:]
step = 6.0
if '--step' in args:
    i = args.index('--step'); step = float(args[i + 1]); args = args[:i] + args[i + 2:]
for p in args:
    im = Image.open(p).convert('RGB'); w, h = im.size; px = im.load()
    lum = [[0.2126 * px[x, y][0] + 0.7152 * px[x, y][1] + 0.0722 * px[x, y][2] for x in range(w)] for y in range(h)]
    share = lambda x: sum(1 for y in range(h) if abs(lum[y][x + 1] - lum[y][x]) > step) / h
    mid = share(w // 2 - 1)
    others = [share(x) for x in range(1, w - 2) if abs(x - (w // 2 - 1)) > 2]
    base = sum(others) / len(others)
    print('%s: rows jumping > %.0f across columns %d|%d: %.1f%%; other column pairs, mean %.1f%% (largest %.1f%%)' % (p.split('/')[-1], step, w // 2 - 1, w // 2, 100 * mid, 100 * base, 100 * max(others)))
