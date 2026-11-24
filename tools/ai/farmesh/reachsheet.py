"""FAR-MESH (9) reach sheets: python3 reachsheet.py <out dir>
09-sky-reach.png: columns planet 150 / 300 / 600 km and curvature+sky off, rows h2000 / 8000 / 20000 level (runs
/root/bench/fm/it_reach_p150|p300|p600|flat), as 09-sky-fix.png; under each its horizon dip.
sky-climb.png: the climb (/root/bench/fm/it_reach_climb: h1500 -> 20000 at an even rate, level, z 700), a frame each 500 m,
with the dip and the mesh's status (tiers, out to, reach) of the moment.
Horizon dip: in the middle columns (x 600..680), from the top down, the first row whose luminance falls below 60% of the
sky's (the mean of rows 0..80): the ground's edge (sea and land are darker than the sky and the band of air). Its angle below
level is atan((row - 360) / f), f = 360 / tan(35 deg) (70 degree vertical field of view). Geometric dip of a planet of radius R
seen from h: acos(R / (R + h)); none for a flat world."""
import glob, math, os, re, sys
from PIL import Image, ImageDraw

F = '/root/bench/fm'; OUT = sys.argv[1]
FOCAL = 360 / math.tan(math.radians(35))


def dip(p):
    im = Image.open(p).convert('L'); px = im.load(); w, h = im.size
    sky = sum(px[x, y] for x in range(600, 680) for y in range(0, 80)) / (80 * 80)
    for y in range(80, h):
        if sum(px[x, y] for x in range(600, 680)) / 80 < 0.6 * sky:
            return y, math.degrees(math.atan((y - h / 2) / FOCAL))
    return None, None


def geo(r_km, h_m):
    return math.degrees(math.acos(r_km * 1000 / (r_km * 1000 + h_m)))


W, H = 480, 270
cols = [('planet 150 km', 'it_reach_p150', 150), ('planet 300 km', 'it_reach_p300', 300), ('planet 600 km', 'it_reach_p600', 600), ('curvature off, sky off', 'it_reach_flat', None)]
rows = [2000, 8000, 20000]
im = Image.new('RGB', (110 + len(cols) * (W + 4), 40 + len(rows) * (H + 36)), (255, 255, 255)); d = ImageDraw.Draw(im)
d.text((4, 4), '(9) reach feat/farmesh-sky@00aac91fd: meshPlanetKm x height, level; horizon dip measured (geometric for the planet)', fill=(0, 0, 0))
for j, (lab, _, _) in enumerate(cols): d.text((110 + j * (W + 4) + 4, 22), lab, fill=(0, 0, 0))
for i, hh in enumerate(rows):
    y = 40 + i * (H + 36); d.text((4, y + H // 2), 'h%d level' % hh, fill=(0, 0, 0))
    for j, (lab, run, r) in enumerate(cols):
        p = os.path.join(F, run, 'fm_h%d_level_%s.png' % (hh, run))
        if not os.path.exists(p):
            d.text((110 + j * (W + 4) + 10, y + H // 2), 'missing', fill=(200, 0, 0)); continue
        im.paste(Image.open(p).convert('RGB').resize((W, H)), (110 + j * (W + 4), y))
        row, a = dip(p)
        txt = 'horizon row %s, dip %s' % (row, '%.2f deg' % a if a is not None else '-') + ('; geometric %.2f deg' % geo(r, hh) if r else '; flat: 0')
        d.text((110 + j * (W + 4) + 4, y + H + 4), txt, fill=(0, 0, 0))
        print('%-24s h%-6d %s' % (lab, hh, txt))
im.quantize(256).save(os.path.join(OUT, '09-sky-reach.png'), optimize=True)
print(os.path.join(OUT, '09-sky-reach.png'))

# the climb
C = os.path.join(F, 'it_reach_climb')
if os.path.isdir(C):
    log = open(os.path.join(C, 'fm.log')).read().splitlines()
    info = {}
    for i, l in enumerate(log):
        m = re.match(r'CLIMB (\S+) camera y (\d+)', l)
        if m:
            st = log[i + 1] if i + 1 < len(log) else ''; rc = log[i + 2] if i + 2 < len(log) else ''
            t = re.search(r'tiers (\d+)\.\.(\d+)', st); o = re.search(r'out to (\d+) km', st); r = re.search(r'reach ([\d.]+) km', rc)
            info[m.group(1)] = 'tiers %s..%s, out to %s km, tiles reach %s km' % (t.group(1) if t else '?', t.group(2) if t else '?', o.group(1) if o else '?', r.group(1) if r else '?')
    fr = sorted(glob.glob(os.path.join(C, 'fm_climb_h*.png')))
    cw, chh, nc = 320, 180, 5
    sheet = Image.new('RGB', (nc * (cw + 4), ((len(fr) + nc - 1) // nc) * (chh + 30) + 20), (255, 255, 255)); d = ImageDraw.Draw(sheet)
    d.text((4, 4), '(9) reach climb h1500 -> h20000, level, x 1000, z 700, planet 300 km; dip measured / geometric', fill=(0, 0, 0))
    for k, p in enumerate(fr):
        x, y = (k % nc) * (cw + 4), 20 + (k // nc) * (chh + 30)
        sheet.paste(Image.open(p).convert('RGB').resize((cw, chh)), (x, y))
        hh = int(re.search(r'_h(\d+)_', os.path.basename(p)).group(1)); row, a = dip(p)
        d.text((x + 2, y + chh + 2), 'h%d dip %s / %.2f' % (hh, '%.2f' % a if a is not None else '-', geo(300, hh)), fill=(0, 0, 0))
        d.text((x + 2, y + chh + 14), info.get(os.path.basename(p), '')[:60], fill=(0, 0, 0))
        print('climb h%-6d row %s dip %s geometric %.2f; %s' % (hh, row, '%.2f' % a if a is not None else '-', geo(300, hh), info.get(os.path.basename(p), '')))
    sheet.quantize(256).save(os.path.join(OUT, 'sky-climb.png'), optimize=True)
    print(os.path.join(OUT, 'sky-climb.png'))
