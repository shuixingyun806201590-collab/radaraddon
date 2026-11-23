"""Motion check for FAR-MESH: python3 motion.py <run dir> <height> <out contact sheet png> (env SPEED_TAG=s250_ for one speed of a multi-speed run)
Contact sheet (8 x 5) of the frames fm_h<height>_motion_NN_*.png, and the row-mean brightness profile (Rec.709, 0..255, over
x 15%..85%) of each frame below the horizon (row 361 on: level frames), frame to frame: the largest change of one row and
where, and the largest change of the whole profile's mean (sudden popping shows as an outlier among the frame pairs)."""
import glob, os, re, sys
from PIL import Image
d, h, out = sys.argv[1], sys.argv[2], sys.argv[3]
frames = sorted(glob.glob(os.path.join(d, 'fm_h%s_motion_%s*.png' % (h, os.environ.get('SPEED_TAG', '')))))
times = {}
for line in open(os.path.join(d, 'fm.log')):
    m = re.match(r'FRAME (\S+) t ([\d.]+)', line)
    if m: times[m.group(1)] = float(m.group(2))
W, H, cols = 320, 180, 8
sheet = Image.new('RGB', (cols * W, ((len(frames) + cols - 1) // cols) * H), (0, 0, 0))
profiles = []
voids = []
blacks = []
reds = []
DISK = tuple(int(v) for v in os.environ.get('DISK_RGB', '88,117,159').split(','))
for i, p in enumerate(frames):
    im = Image.open(p).convert('RGB')
    sheet.paste(im.resize((W, H)), ((i % cols) * W, (i // cols) * H))
    w, hh = im.size
    small = im.resize((w // 2, hh // 2))
    px = small.load(); sw, sh = small.size
    rows = []
    for y in range(sh // 2 + 1, sh):
        s = 0
        for x in range(int(sw * .15), int(sw * .85)):
            r, g, b = px[x, y]; s += 0.2126 * r + 0.7152 * g + 0.0722 * b
        rows.append(s / (int(sw * .85) - int(sw * .15)))
    profiles.append(rows)
    # void: the flat sea-level disk colour showing where no ground is drawn (lower half of the frame, at a quarter size)
    q = im.resize((320, 180)).load(); n = 0
    for y in range(95, 180):
        for x in range(320):
            r, g, b = q[x, y]
            if abs(r - DISK[0]) < 6 and abs(g - DISK[1]) < 6 and abs(b - DISK[2]) < 6: n += 1
    voids.append(100.0 * n / (85 * 320))
    # red: ground the texture calls water, painted #FF0000 by /radar_farmesh debug 3 (whole frame, every 2nd pixel at full size)
    nr = 0; fp = im.load()
    for y in range(0, hh, 2):
        for x in range(0, w, 2):
            r, g, b = fp[x, y]
            if r > 120 and g < 70 and b < 70 and r > 2 * (g + b): nr += 1
    reds.append(100.0 * nr / ((hh // 2) * (w // 2)))
    nb = 0
    for y in range(90, 180):
        for x in range(320):
            r, g, b = q[x, y]
            if r < 8 and g < 8 and b < 8: nb += 1
    blacks.append(100.0 * nb / (90 * 320))
sheet.save(out, optimize=True)
best = (0, 0, 0); means = []
for i in range(1, len(profiles)):
    a, b = profiles[i - 1], profiles[i]
    for y in range(len(a)):
        dlt = abs(b[y] - a[y])
        if dlt > best[0]: best = (dlt, i, y)
    means.append((abs(sum(b) / len(b) - sum(a) / len(a)), i))
means.sort(reverse=True)
med = sorted(m[0] for m in means)[len(means) // 2]
print('h%s: %d frames; largest change of one row between frames %.1f (frames %d->%d, row %d of the full image); profile mean change median %.2f, largest %s' % (
    h, len(frames), best[0], best[1] - 1, best[1], 2 * (best[2] + len(profiles[0]) and best[2]) + 2 * (H and 0) + 362, med, ', '.join('%.2f (%d->%d)' % (m, i - 1, i) for m, i in means[:3])))
print('void share per frame (%% of the lower half in the disk colour %s): max %.1f%%; %s' % (DISK, max(voids), ' '.join('%.1f' % v for v in voids)))
print('pure black share per frame (%% of the lower half, all channels < 8): max %.1f%%; %s' % (max(blacks), ' '.join('%.1f' % v for v in blacks)))
print('red (debug 3 water ground) share per frame (whole frame): max %.2f%%; %s' % (max(reds), ' '.join('%.2f' % v for v in reds)))
print('frame times (s):', ' '.join('%.1f' % times.get(os.path.basename(f), -1) for f in frames))
