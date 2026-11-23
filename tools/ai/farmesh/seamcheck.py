"""Tier-boundary check for FAR-MESH shots: python3 seamcheck.py <png>... [--band y0 y1 x0 x1]
For each image: the row-mean brightness (Rec.709, 0..255) over x 15%..85%, and the rows where it dips or steps:
a thin line = a row darker than the mean of the rows 2 above and 2 below by > 2.5; a step = a jump of > 6 between two rows.
Only rows below the sky (the first row whose mean differs from the top row's by > 12 is taken as the horizon).
--band: also the mean of each row y0..y1 over x0..x1 (for a known line)."""
import sys
from PIL import Image
args = sys.argv[1:]
band = None
if '--band' in args:
    i = args.index('--band'); band = [int(v) for v in args[i + 1:i + 5]]; args = args[:i] + args[i + 5:]
for p in args:
    im = Image.open(p).convert('RGB'); w, h = im.size; px = im.load()
    def rowmean(y, x0, x1):
        s = 0
        for x in range(x0, x1): r, g, b = px[x, y]; s += 0.2126 * r + 0.7152 * g + 0.0722 * b
        return s / (x1 - x0)
    rows = [rowmean(y, int(w * .15), int(w * .85)) for y in range(h)]
    top = next((y for y in range(h) if abs(rows[y] - rows[0]) > 12), 0)
    lines = [(y, round(((rows[y - 2] + rows[y + 2]) / 2) - rows[y], 1)) for y in range(max(top, 2), h - 2) if ((rows[y - 2] + rows[y + 2]) / 2) - rows[y] > 2.5]
    steps = [(y, round(rows[y + 1] - rows[y], 1)) for y in range(max(top, 0), h - 1) if abs(rows[y + 1] - rows[y]) > 6]
    out = '%s: ground from row %d; thin dark lines %s; steps %s' % (p.split('/')[-1], top, lines[:8] or 'none', steps[:8] or 'none')
    if band:
        y0, y1, x0, x1 = band
        out += '\n  band rows %d..%d over x %d..%d: %s' % (y0, y1, x0, x1, ' '.join('%d:%.1f' % (y, rowmean(y, x0, x1)) for y in range(y0, y1 + 1)))
    print(out)
