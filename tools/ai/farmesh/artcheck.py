"""FAR-MESH far-view air and colour check (meshArt, Fable 11-24): python3 artcheck.py <run dir>... [-o out.txt]
For each shot fm_sc_<view>_<tag>.png of an art run (views h100, h400, h400d30, h2000, h8000: the camera y and the pitch from
the name; 1280x720, vertical FOV 70) one line:
- the horizon row: in the middle strip (x 620..660), from 30 rows above the geometric horizon row (360 - tan(pitch) f,
  f = 360 / tan 35 deg) down, the first row darker than 75% of the sky just above (sea and land are darker than the sky);
- from the bottom of the frame up to 3 rows under the horizon, each row of the strip turned into a ground distance (camera
  height over the sea, y - 63, over tan of the angle below level) and put into one of 10 bins by its share of the distance at
  the horizon row (bin 0 = near, bin 9 = at the horizon);
- per bin: the mean HSV saturation (0..1) and the local contrast (the 7x7 window's luminance standard deviation, 0..255);
- the ratios: bin 5 (half way) and bin 9 (near the horizon) against the nearest bin with pixels;
- the luminance step across the horizon: the mean luminance 1 degree above against 1 degree below (relative to the larger), in
  the strip and (round 9 on) with each row's median over the whole width.
Targets: half way <= 40% of near (saturation and contrast), near the horizon <= 10%, the step <= 5%."""
import colorsys, math, os, re, statistics, sys
from PIL import Image

args = sys.argv[1:]; out = None
if '-o' in args:
    i = args.index('-o'); out = args[i + 1]; args = args[:i] + args[i + 2:]
F = 360 / math.tan(math.radians(35)); X0, X1 = 620, 661; SEA = 63
lines = ['%-34s %5s %7s | %s | %s | %s' % ('shot', 'hrow', 'horizD', 'saturation by distance bin 0..9', 'contrast by bin 0..9', 'half/near sat con, horizon/near sat con, step')]


def lum(c):
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]


for d in args:
    tag = os.path.basename(d.rstrip('/'))
    for v in ('h100', 'h100u10', 'h150', 'h400', 'h400d30', 'h2000', 'h8000'):
        p = os.path.join(d, 'fm_sc_%s_%s.png' % (v, tag))
        if not os.path.exists(p): continue
        m = re.match(r'h(\d+)(?:([du])(\d+))?', v); y = int(m.group(1)); pitch = (float(m.group(3)) * (1 if m.group(2) == 'd' else -1)) if m.group(2) else 0.0; hgt = max(1.0, y - SEA)
        im = Image.open(p).convert('RGB'); px = im.load(); w, h = im.size
        L = [[lum(px[x, yy]) for x in range(w)] for yy in range(h)]
        geo = int(h / 2 - math.tan(math.radians(pitch)) * F)
        # the horizon: the first row (from 30 above the geometric one down) whose strip luminance falls below 75% of the sky's
        # (the mean of the 30 rows ending 10 above the geometric horizon, or the top rows when that is out of the frame)
        rm = lambda yy: sum(L[yy][X0:X1]) / (X1 - X0)
        top = max(0, geo - 40); bot = max(top + 5, geo - 10)
        sky = statistics.mean(rm(yy) for yy in range(top, min(h, bot)))
        hrow = next((yy for yy in range(max(0, geo - 30), h) if rm(yy) < 0.75 * sky), geo)
        def dist(yy):
            a = math.radians(pitch) + math.atan((yy - h / 2) / F)
            return hgt / math.tan(a) if a > 1e-4 else float('inf')
        dh = dist(hrow + 1)
        bins = [[[], []] for _ in range(10)]
        for yy in range(h - 4, hrow + 3, -1):
            dd = dist(yy)
            if dd == float('inf'): continue
            b = min(9, int(10 * dd / dh))
            for x in range(X0, X1, 2):
                r, g, bl = px[x, yy]
                bins[b][0].append(colorsys.rgb_to_hsv(r / 255, g / 255, bl / 255)[1])
                win = [L[j][i] for j in range(yy - 3, yy + 4) for i in range(x - 3, x + 4)]
                bins[b][1].append(statistics.pstdev(win))
        sat = [statistics.mean(b[0]) if b[0] else None for b in bins]
        con = [statistics.mean(b[1]) if b[1] else None for b in bins]
        near = next((i for i in range(10) if sat[i] is not None), None)
        ratio = lambda a, i: (a[i] / a[near]) if near is not None and a[i] is not None and a[near] else None
        dy = int(round(F * math.tan(math.radians(1))))
        up = sum(L[max(0, hrow - dy)][X0:X1]) / (X1 - X0); dn = sum(L[min(h - 1, hrow + dy)][X0:X1]) / (X1 - X0)
        stepr = abs(up - dn) / max(up, dn, 1e-6)
        # (round 9 on, the coordinator's: each row's median over the whole width, so a far island's dark outline in the strip
        # does not decide it)
        med = lambda yy: statistics.median(L[min(h - 1, max(0, yy))])
        mu, md = med(hrow - dy), med(hrow + dy)
        stepm = abs(mu - md) / max(mu, md, 1e-6)
        f2 = lambda a: ' '.join('%.2f' % v if v is not None else '  - ' for v in a)
        f1 = lambda a: ' '.join('%4.1f' % v if v is not None else '  - ' for v in a)
        fr = lambda v: '%3.0f%%' % (100 * v) if v is not None else '  - '
        rs = [ratio(sat, 5), ratio(con, 5), ratio(sat, 9), ratio(con, 9)]
        ok = all(v is not None for v in rs) and rs[0] <= 0.4 and rs[1] <= 0.4 and rs[2] <= 0.1 and rs[3] <= 0.1 and stepr <= 0.05
        lines.append('%-34s %5d %6.0fm | %s | %s | half %s %s, horizon %s %s, step %4.1f%% (row medians %4.1f%%) %s' % (
            os.path.basename(p), hrow, dh, f2(sat), f1(con), fr(rs[0]), fr(rs[1]), fr(rs[2]), fr(rs[3]), 100 * stepr, 100 * stepm, 'MEETS' if ok else 'misses'))
txt = '\n'.join(lines)
print(txt)
if out:
    open(out, 'w').write(__doc__.split('\n')[0] + '\n' + txt + '\n')
