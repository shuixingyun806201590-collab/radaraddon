"""FAR-MESH (9) reach sheets: python3 reachsheet.py <out dir>
09-sky-reach.png: columns planet 150 / 300 / 600 km and curvature+sky off, rows h2000 / 8000 / 20000 level (runs
/root/bench/fm/it_reach_p150|p300|p600|flat), as 09-sky-fix.png; under each its horizon dip.
sky-climb.png: the climb (/root/bench/fm/it_reach_climb: h1500 -> 20000 at an even rate, level, z 700), a frame each 500 m,
with the dip and the mesh's status (tiers, out to, reach) of the moment.
Horizon dip: in the middle columns (x 600..680), from the top down, the first row whose luminance falls below 60% of the
sky's (the mean of rows 0..80): the ground's edge (sea and land are darker than the sky and the band of air). Its angle below
level is atan((row - 360) / f), f = 360 / tan(35 deg) (70 degree vertical field of view). Geometric dip of a planet of radius R
seen from h: acos(R / (R + h)), R = max(meshPlanetKm, (0.9 out-to)^2 / 2h) as the mesh has it (out-to from the status at the
shot); none for a flat world. Usage: reachsheet.py <out dir> ["label=run,..." [climb run [sheet.png climb.png]]]."""
import glob, math, os, re, sys
from PIL import Image, ImageDraw

F = '/root/bench/fm'; OUT = sys.argv[1]
# optional: columns "label=run,label=run,..." (planet radius from the run's config; a run with meshCurvature false is flat),
# the climb run, and the two output names (default: the reach runs, it_reach_climb, 09-sky-reach.png, sky-climb.png)
COLS = sys.argv[2] if len(sys.argv) > 2 else 'planet 150 km=it_reach_p150,planet 300 km=it_reach_p300,planet 600 km=it_reach_p600,curvature+sky off=it_reach_flat'
CLIMB = sys.argv[3] if len(sys.argv) > 3 else 'it_reach_climb'
NAMES = (sys.argv[4], sys.argv[5]) if len(sys.argv) > 5 else ('09-sky-reach.png', 'sky-climb.png')
FOCAL = 360 / math.tan(math.radians(35))


def dip(p):
    im = Image.open(p).convert('L'); px = im.load(); w, h = im.size
    sky = sum(px[x, y] for x in range(600, 680) for y in range(0, 80)) / (80 * 80)
    for y in range(80, h):
        if sum(px[x, y] for x in range(600, 680)) / 80 < 0.6 * sky:
            return y, math.degrees(math.atan((y - h / 2) / FOCAL))
    return None, None


def geo(r_km, h_m, out_km=None):
    """The geometric dip; the radius as the mesh has it (coordinator 11-24): R = max(meshPlanetKm, (0.9 * out-to)^2 / 2h)."""
    r = r_km * 1000
    if out_km: r = max(r, (0.9 * out_km * 1000) ** 2 / (2 * h_m))
    return math.degrees(math.acos(r / (r + h_m)))


def cfg(run):
    t = open(os.path.join(F, run, 'radaraddon-dhground.toml')).read()
    curv = re.search(r'meshCurvature = (\w+)', t); km = re.search(r'meshPlanetKm = (\d+)', t)
    return (int(km.group(1)) if km else 300) if not curv or curv.group(1) == 'true' else None


def out_to(run, shot):
    log = open(os.path.join(F, run, 'fm.log')).read().splitlines()
    for i, l in enumerate(log):
        if l.startswith('SHOT ' + shot) or l.startswith('CLIMB ' + shot):
            m = re.search(r'out to (\d+) km', log[i + 1] if i + 1 < len(log) else '')
            return int(m.group(1)) if m else None
    return None


W, H = 480, 270
cols = [(c.split('=')[0], c.split('=')[1], cfg(c.split('=')[1])) for c in COLS.split(',') if '=' in c]
rows = [2000, 8000, 20000]
im = Image.new('RGB', (110 + len(cols) * (W + 4), 40 + len(rows) * (H + 36)), (255, 255, 255)); d = ImageDraw.Draw(im)
d.text((4, 4), '(9) reach: %s; level; horizon dip measured, geometric with R = max(meshPlanetKm, (0.9 out-to)^2 / 2h)' % COLS, fill=(0, 0, 0))
for j, (lab, _, _) in enumerate(cols): d.text((110 + j * (W + 4) + 4, 22), lab, fill=(0, 0, 0))
for i, hh in enumerate(rows):
    y = 40 + i * (H + 36); d.text((4, y + H // 2), 'h%d level' % hh, fill=(0, 0, 0))
    for j, (lab, run, r) in enumerate(cols):
        p = os.path.join(F, run, 'fm_h%d_level_%s.png' % (hh, run))
        if not os.path.exists(p):
            d.text((110 + j * (W + 4) + 10, y + H // 2), 'missing', fill=(200, 0, 0)); continue
        im.paste(Image.open(p).convert('RGB').resize((W, H)), (110 + j * (W + 4), y))
        row, a = dip(p)
        ot = out_to(run, os.path.basename(p))
        txt = 'horizon row %s, dip %s' % (row, '%.2f deg' % a if a is not None else '-') + ('; geometric %.2f deg (R %.0f km, out to %s km)' % (geo(r, hh, ot), max(r, (0.9 * ot) ** 2 * 1000 / (2 * hh)) if ot else r, ot) if r else '; flat: 0')
        d.text((110 + j * (W + 4) + 4, y + H + 4), txt, fill=(0, 0, 0))
        print('%-24s h%-6d %s' % (lab, hh, txt))
im.quantize(256).save(os.path.join(OUT, NAMES[0]), optimize=True)
print(os.path.join(OUT, NAMES[0]))

# the climb
C = os.path.join(F, CLIMB); RC = cfg(CLIMB) if os.path.isdir(C) else 300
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
    d.text((4, 4), '(9) climb %s: h1500 -> h20000, level, x 1000, z 700, meshPlanetKm %s; dip measured / geometric (R = max(cfg, (0.9 out-to)^2 / 2h))' % (CLIMB, RC), fill=(0, 0, 0))
    for k, p in enumerate(fr):
        x, y = (k % nc) * (cw + 4), 20 + (k // nc) * (chh + 30)
        sheet.paste(Image.open(p).convert('RGB').resize((cw, chh)), (x, y))
        hh = int(re.search(r'_h(\d+)_', os.path.basename(p)).group(1)); row, a = dip(p)
        ot = out_to(CLIMB, os.path.basename(p)); g = geo(RC, hh, ot) if RC else 0
        d.text((x + 2, y + chh + 2), 'h%d dip %s / %.2f' % (hh, '%.2f' % a if a is not None else '-', g), fill=(0, 0, 0))
        d.text((x + 2, y + chh + 14), info.get(os.path.basename(p), '')[:60], fill=(0, 0, 0))
        print('climb h%-6d row %s dip %s geometric %.2f; %s' % (hh, row, '%.2f' % a if a is not None else '-', g, info.get(os.path.basename(p), '')))
    sheet.quantize(256).save(os.path.join(OUT, NAMES[1]), optimize=True)
    print(os.path.join(OUT, NAMES[1]))
