"""FAR-MESH bench self-check table: python3 selfcheck.py <stills run dir> <motion run dir>
(the two runs selfcheck.sh makes: -Dfm.selfcheck=true without clouds, and a debug 3 motion run at h400 and terrain-following h100).
One table, then the three newer checks in detail. Criteria (all images 1280x720):
- void: the sea-level disk colour (DISK_RGB, 88,117,159) in the lower half (quarter size), as motion.py;
- pure black: all channels < 8, lower half; dark: luminance < 0.08 below the horizon (from the pitch, 70 degree FOV), as darkcheck.py;
- red: debug 3's land-the-texture-calls-water red (r > 120, g < 70, b < 70, r > 2(g+b)), whole frame, every 2nd pixel;
- tier step: the row-mean brightness (x 15..85%) below the horizon, the largest jump between two neighbouring rows and the deepest
  one-row dip (as seamcheck.py), over the level and 45-down shots at 400 and the level shot at 150;
- coast jump (colour vs geometry at a tier boundary): on the 45-down shot at 400 and the close shot at 150, every row's water/land
  edges (water: b > r + 25 and b >= g) are matched to the nearest edge on the next row (within 16 px, 5 matches at least: an island top or a new edge is not a shift); the row's median shift is
  compared with the median of the 10 rows about it: the largest excess (px) and its row. A coastline drawn at one place by one
  tier and another by the next shows as a spike there; a smooth coast does not (approximate: shading edges can count);
- bench camera: every shot/frame/still checks that the render camera's yaw is the heading within 0.5 degrees (else BENCH FAIL);
- front 1 km: as near-coarseness, only wanted tiles ahead (0..1 km, within 45 degrees of the heading), and the most with nothing on screen;
- flicker: the still frames (camera fixed, h400 level, clouds off, 0.5 s apart): the share of below-horizon pixels whose
  luminance (0..255) changes by more than 40 from one frame to the next, mean and largest;
- extremes: each CHECK view (10 above ground, straight down/up, under water, Nether, End): dark/black, the mesh's wanted/on
  screen (Nether/End: wanted should be 0), the share of the disk colour (Nether/End: should be 0), and errors or exceptions logged by anything but sound and the bench since the previous view.
Status figures are read from the mesh's /radar_farmesh status line after each motion group (cumulative over the session)."""
import glob, math, os, re, statistics, sys
from PIL import Image

A, B = sys.argv[1], sys.argv[2]
DISK = tuple(int(v) for v in os.environ.get('DISK_RGB', '88,117,159').split(','))
FOV = math.radians(70)


def lum(p):
    r, g, b = p
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def horizon_top(h, pitch):
    f = (h / 2) / math.tan(FOV / 2)
    return max(0, min(h, int(math.ceil(h / 2 - math.tan(math.radians(pitch)) * f)) + 1))


def dark_black(p, pitch):
    im = Image.open(p).convert('RGB'); w, h = im.size; px = im.load(); top = horizon_top(h, pitch)
    n = d = k = 0
    for y in range(top, h, 2):
        for x in range(0, w, 2):
            c = px[x, y]; n += 1
            if lum(c) < 0.08 * 255: d += 1
            if max(c) < 8: k += 1
    return 100 * d / max(1, n), 100 * k / max(1, n)


def disk_share(p):
    """Share of the frame within 12 of the disk colour or its fogged look (94,124,168): the sea-level disk where it should not be (Nether, End)."""
    q = Image.open(p).convert('RGB').resize((320, 180)).load(); n = 0
    for y in range(180):
        for x in range(320):
            c = q[x, y]
            if any(all(abs(c[i] - d[i]) < 12 for i in range(3)) for d in (DISK, (94, 124, 168))): n += 1
    return 100 * n / (320 * 180)


def void_black_red(p):
    im = Image.open(p).convert('RGB'); w, h = im.size
    q = im.resize((320, 180)).load(); nv = nb = 0
    for y in range(90, 180):
        for x in range(320):
            r, g, b = q[x, y]
            if abs(r - DISK[0]) < 6 and abs(g - DISK[1]) < 6 and abs(b - DISK[2]) < 6: nv += 1
            if r < 8 and g < 8 and b < 8: nb += 1
    fp = im.load(); nr = 0
    for y in range(0, h, 2):
        for x in range(0, w, 2):
            r, g, b = fp[x, y]
            if r > 120 and g < 70 and b < 70 and r > 2 * (g + b): nr += 1
    return 100 * nv / (90 * 320), 100 * nb / (90 * 320), 100 * nr / ((h // 2) * (w // 2))


def rows_profile(p, pitch):
    im = Image.open(p).convert('RGB'); w, h = im.size; px = im.load()
    top = max(2, horizon_top(h, pitch) + 12)  # (not the horizon's own edge)
    rows = {y: sum(lum(px[x, y]) for x in range(int(w * .15), int(w * .85), 2)) / len(range(int(w * .15), int(w * .85), 2)) for y in range(top - 2, h)}
    step = max(((abs(rows[y + 1] - rows[y]), y) for y in range(top, h - 1)), default=(0, 0))
    dip = max(((((rows[y - 2] + rows[y + 2]) / 2) - rows[y], y) for y in range(top, h - 2)), default=(0, 0))
    return step, dip


def coast_jump(p, pitch):
    im = Image.open(p).convert('RGB'); w, h = im.size; px = im.load(); top = horizon_top(h, pitch) + 30  # (edges crowd at the horizon)

    def edges(y):
        cls = [1 if (lambda c: c[2] > c[0] + 25 and c[2] >= c[1])(px[x, y]) else 0 for x in range(w)]
        sm = [1 if sum(cls[max(0, x - 2):x + 3]) >= 3 else 0 for x in range(w)]
        return [x for x in range(1, w) if sm[x] != sm[x - 1]]
    meds = {}
    prev = edges(top)
    for y in range(top + 1, h):
        cur = edges(y)
        shifts = [min(abs(a - b) for b in cur) for a in prev if cur and min(abs(a - b) for b in cur) <= 16]
        if len(shifts) >= 5: meds[y] = statistics.median(shifts)
        prev = cur
    best = (0.0, 0, 0)
    ys = sorted(meds)
    for i, y in enumerate(ys):
        around = [meds[v] for v in ys[max(0, i - 5):i + 6] if v != y]
        if len(around) < 4: continue
        ex = meds[y] - statistics.median(around)
        if ex > best[0]: best = (ex, y, meds[y])
    return best, len(meds)


def flicker(d):
    fr = sorted(glob.glob(os.path.join(d, 'fm_sc_still*.png')))
    shares = []
    for a, b in zip(fr, fr[1:]):
        ia, ib = Image.open(a).convert('L'), Image.open(b).convert('L'); w, h = ia.size
        pa, pb = ia.load(), ib.load(); n = k = 0
        for y in range(h // 2 + 2, h, 2):
            for x in range(0, w, 2):
                n += 1
                if abs(pa[x, y] - pb[x, y]) > 40: k += 1
        shares.append(100 * k / n)
    return shares


def grab(pat, s, cast=float):
    m = re.search(pat, s)
    return tuple(cast(v) for v in m.groups()) if m else None


# --- stills run
checks, mesh_after, errs_before, server_a = [], {}, 0, ''
log = open(os.path.join(A, 'fm.log')).read().splitlines()
for i, line in enumerate(log):
    m = re.match(r'CHECK (\S+) camera (\S+) (\S+) (\S+) yaw \S+ pitch (\S+) in (\S+); in water (\S+); errors so far (\d+)', line)
    if m:
        st = log[i + 1] if i + 1 < len(log) else ''
        checks.append(dict(name=m.group(1), y=m.group(3), pitch=float(m.group(5)), dim=m.group(6).split(':')[-1], water=m.group(7), errors=int(m.group(8)),
                           wanted=grab(r'wanted (\d+): come (\d+), on screen \(live\) (\d+)', st, int), state=grab(r'FAR-MESH (\w+);', st, str)))
    if line.startswith('  SERVER'): server_a = line
    if line.startswith('EXIT'): exit_line = line
views = {c['name'].split('_')[2]: c for c in checks}
# --- motion run
groups = []
mlog = open(os.path.join(B, 'fm.log')).read().splitlines()
mesh = ''
front = {}
for line in mlog:
    m = re.match(r'FRONT h (-?\d+) at (\d+) b/s: front 1 km coarser than wanted by ([\d.]+) tiers on average \(\d+ frames\), ([\d.]+) at most; holes there at most (\d+)', line)
    if m: front[(m.group(1), m.group(2))] = (float(m.group(3)), float(m.group(4)), int(m.group(5)))
for line in mlog:
    if line.startswith('  MESH'): mesh = line
    if line.startswith('  SERVER'): server = line
    m = re.match(r'MSPT h (-?\d+) at (\d+) b/s: mean of the frames\' 100-tick averages ([\d.]+) ms, longest tick ([\d.]+)', line)
    if m:
        h, sp = m.group(1), m.group(2)
        frames = sorted(glob.glob(os.path.join(B, 'fm_h%s_motion_s%s_*.png' % (h, sp)))) or sorted(glob.glob(os.path.join(B, 'fm_h%s_motion_*.png' % h)))
        vbr = [void_black_red(f) for f in frames]
        groups.append(dict(h=h, sp=sp, mspt=(float(m.group(3)), float(m.group(4))), frames=len(frames),
                           void=max(v[0] for v in vbr) if vbr else -1, black=max(v[1] for v in vbr) if vbr else -1, red=max(v[2] for v in vbr) if vbr else -1,
                           coarse=grab(r'coarser than wanted by [\d.]+ tiers now, ([\d.]+) on average \(\d+ looks\), ([\d.]+) at most', mesh),
                           come=grab(r'come -> on screen median (\d+) ms, p95 (\d+) ms', mesh),
                           upload=grab(r'uploaded on it \d+ \([\d.]+ ms each, ([\d.]+) ms at most', mesh),
                           swap=grab(r'tiers swapped \d+ \([\d.]+ ms each, ([\d.]+) ms at most', mesh),
                           drawn=grab(r'on the render thread [\d.]+ ms each, ([\d.]+) ms at most; off it [\d.]+ ms each, ([\d.]+) ms at most', mesh),
                           tile=grab(r'tiles worked out \d+ \(([\d.]+) ms each', server)))

stills = [c for c in checks if c['dim'] == 'overworld']
db = {c['name']: dark_black(os.path.join(A, c['name']), c['pitch']) for c in checks if os.path.exists(os.path.join(A, c['name']))}
tier = {}
for v in ('level400', 'down45', 'level150'):
    if v in views and os.path.exists(os.path.join(A, views[v]['name'])): tier[v] = rows_profile(os.path.join(A, views[v]['name']), views[v]['pitch'])
coast = {}
for v in ('down45', 'close150'):
    if v in views and os.path.exists(os.path.join(A, views[v]['name'])): coast[v] = coast_jump(os.path.join(A, views[v]['name']), views[v]['pitch'])
fl = flicker(A)


def f(t, fmt='%.2f'):
    return '-' if t is None else '/'.join(fmt % v for v in t)


print('FAR-MESH self-check: stills %s, motion %s' % (os.path.basename(A.rstrip('/')), os.path.basename(B.rstrip('/'))))
print('| check | ' + ' | '.join('h%s %s m/s' % (g['h'].replace('-', 'terrain+'), g['sp']) for g in groups) + ' |')
print('|---|' + '---|' * len(groups))
rows = [('void max %', lambda g: '%.2f' % g['void']), ('pure black max %', lambda g: '%.2f' % g['black']), ('red max % (debug 3)', lambda g: '%.2f' % g['red']),
        ('near-coarseness mean/most (tiers)', lambda g: f(g['coarse'])), ('front 1 km coarseness mean/most, holes at most', lambda g: f(front.get((g['h'], g['sp'])), '%.2f')), ('come->on screen median/p95 ms', lambda g: f(g['come'], '%.0f')),
        ('upload max ms (render thread)', lambda g: f(g['upload'])), ('tier swap max ms', lambda g: f(g['swap'])),
        ('drawn tiles max ms on/off render thread', lambda g: f(g['drawn'])), ('server ms per tile (cumulative)', lambda g: f(g['tile'], '%.1f')),
        ('server MSPT mean/longest', lambda g: f(g['mspt'], '%.1f'))]
for name, fn in rows:
    print('| %s | %s |' % (name, ' | '.join(fn(g) for g in groups)))
print()
print('| still view | camera y | dim | dark % | pure black % | disk colour % | mesh | wanted/come/on screen | new errors |')
print('|---|---|---|---|---|---|---|---|---|')
prev = 0
others = []
for c in checks:
    d = db.get(c['name'], (-1, -1))
    pth = os.path.join(A, c['name'])
    ds = disk_share(pth) if os.path.exists(pth) else -1
    if c['dim'] != 'overworld':
        # (user 11-24: no tests of their own for the Nether and End; one row: the mesh quit there and left nothing)
        others.append((c, ds, c['errors'] - prev))
        prev = c['errors']
        continue
    print('| %s | %s | %s%s | %.3f | %.3f | %.2f | %s | %s | %d |' % (c['name'].split('_')[2], c['y'], c['dim'], ' (in water)' if c['water'] == 'true' else '', d[0], d[1],
                                                         ds, c['state'][0] if c['state'] else '?', f(c['wanted'], '%d'), c['errors'] - prev))
    prev = c['errors']
if others:
    ok = all(c['wanted'] is not None and c['wanted'][0] == 0 and ds <= 0.5 and e == 0 for c, ds, e in others)
    print('| %s | - | - | - | - | %.2f max | - | wanted %d at most | %d | quit, nothing left: %s |' % ('/'.join(c['dim'].replace('the_', '') for c, _, _ in others), max(ds for _, ds, _ in others),
                                                                     max((c['wanted'] or (0,))[0] for c, _, _ in others), sum(e for _, _, e in others), 'yes' if ok else 'NO'))
print()
for v, ((st, sy), (dp, dy)) in tier.items():
    print('tier step %-9s largest row-to-row jump %.1f (row %d), deepest one-row dip %.1f (row %d)' % (v, st, sy, dp, dy))
for v, ((ex, y, med), n) in coast.items():
    print('coast jump %-9s largest excess %.1f px at row %d (that row\'s median edge shift %.1f px; %d rows with 5+ matched edges)' % (v, ex, y, med, n))
print('flicker (%d still pairs, |dL| > 40): mean %.3f%%, largest %.3f%%; per pair %s' % (len(fl), statistics.mean(fl) if fl else -1, max(fl) if fl else -1, ' '.join('%.3f' % s for s in fl)))
fails = sum(l.count('BENCH FAIL') for l in log + mlog)
checks_n = sum(('render yaw' in l) for l in log + mlog)
print('bench camera: %s' % ('no yaw checks in the logs (a bench from before the check)' if checks_n == 0 else 'OK, render yaw = heading within 0.5 degrees at all %d checks' % checks_n if fails == 0 else 'BENCH FAIL at %d of %d checks (render yaw off the heading): the figures above are not valid' % (fails, checks_n)))
print('stills run server: %s' % (grab(r'tiles worked out (\d+) \(([\d.]+) ms each', server_a, str) or '-',))
try:
    print(exit_line[:600])
except NameError:
    print('EXIT line missing (the stills run did not finish)')

# --- with a shader pack (optional third run dir: -Dfm.scplan=pack with PACK=on, MESA_DEBUG=1; Fable 11-24)
if len(sys.argv) > 3:
    P = sys.argv[3]
    plog = open(os.path.join(P, 'fm.log')).read().splitlines()
    out = open(os.path.join(P, 'out.txt'), errors='replace').read().splitlines() if os.path.exists(os.path.join(P, 'out.txt')) else []
    gl = [l for l in out if 'Mesa: error' in l or 'Mesa: User error' in l]
    gl_ours = [l for l in gl if 'glBindFramebuffer(non-gen name)' not in l]
    print()
    print('With the shader pack (%s): | view | dark %% | pure black %% | mesh | wanted/come/on screen |' % os.path.basename(P.rstrip('/')))
    print('|---|---|---|---|---|')
    skips = '-'
    for i, line in enumerate(plog):
        m = re.match(r'CHECK (\S+) camera \S+ (\S+) \S+ yaw \S+ pitch (\S+)', line)
        if not m: continue
        st = plog[i + 1] if i + 1 < len(plog) else ''
        sk = re.search(r'(\d+) shadow-pass skips', st)
        if sk: skips = sk.group(1)
        pth = os.path.join(P, m.group(1))
        d = dark_black(pth, float(m.group(3))) if os.path.exists(pth) else (-1, -1)
        print('| %s | %.3f | %.3f | %s | %s |' % (m.group(1).split('_')[2], d[0], d[1], (grab(r'FAR-MESH (\w+);', st, str) or ('?',))[0], f(grab(r'wanted (\d+): come (\d+), on screen \(live\) (\d+)', st, int), '%d')))
    print('GL errors (MESA_DEBUG, out.txt): %d, not counting "glBindFramebuffer(non-gen name)" (Distant Horizons after the pack goes off): %d%s' % (len(gl), len(gl_ours), ('; first: ' + gl_ours[0]) if gl_ours else ''))
    print('shadow-pass skips (status, last): %s; errors/exceptions logged: %s' % (skips, next((l for l in plog if l.startswith('EXIT')), 'EXIT line missing')[:200]))
