#!/usr/bin/env python3
"""Frame-to-frame jumps in a stepped flight (FmTest stepfly: fm_sf_h<h>_v<v>_<i>_<tag>.png, one shot a rendered frame).

Each pair of frames, each 32 x 32 block (of the full picture): the block of frame i+1 against frame i shifted by up to
+-SHIFT pixels either way (the parallax of v/60 blocks a frame), the shift with the least mean difference kept; the block's
jump is that mean |difference| (the largest of r, g, b, 0..255). Worked out at half size (16 x 16 there, shifts doubled).
Reports per height / speed: blocks, the share over 8/255, p99 and largest; the worst five over the run with a crop
(frame i | frame i+1 | |difference| x4) into <out>-worst.png.
Usage: framejump.py <run dir> [out prefix] [threshold 8]
Bench approximation (llvmpipe, about 1 fps; the camera v/60 a rendered frame, the fade clock per frame with
-Dradaraddon.fadeFrameClock): arrivals come about 60 x faster than at 60 fps: reference only."""
import glob, os, re, sys
import numpy as np
from PIL import Image, ImageDraw

d = sys.argv[1].rstrip('/')
out = sys.argv[2] if len(sys.argv) > 2 else d
TH = float(sys.argv[3]) if len(sys.argv) > 3 else 8.0
SHIFT = 4  # at half size (8 px at full size)
B = 16     # at half size (32 px at full size)

groups = {}
for f in glob.glob(os.path.join(d, 'fm_sf_h*_v*_*.png')):
    m = re.search(r'fm_sf_h(\d+)_v(\d+)_(\d+)_', os.path.basename(f))
    groups.setdefault((int(m.group(1)), int(m.group(2))), []).append((int(m.group(3)), f))


def load(f):
    return np.asarray(Image.open(f).convert('RGB').resize((640, 360), Image.BILINEAR), dtype=np.float32)


worst = []
print('== %s (blocks of 32 x 32, shifts up to +-8 px; threshold %g/255)' % (os.path.basename(d), TH))
print('| height | speed | pairs | blocks | share > %g | p99 | largest |' % TH)
print('|---|---|---|---|---|---|---|')
alljumps = []
for (h, v) in sorted(groups):
    fr = [f for _, f in sorted(groups[(h, v)])]
    jumps = []
    prev = load(fr[0])
    H, W = prev.shape[0] // B * B, prev.shape[1] // B * B
    for i in range(1, len(fr)):
        cur = load(fr[i])
        best = None
        for dy in range(-SHIFT, SHIFT + 1):
            for dx in range(-SHIFT, SHIFT + 1):
                sh = np.roll(np.roll(prev, dy, 0), dx, 1)
                diff = np.abs(cur - sh).max(2)[:H, :W]
                bm = diff.reshape(H // B, B, W // B, B).mean((1, 3))
                best = bm if best is None else np.minimum(best, bm)
        # the picture's edge blocks see the rolled-in border: left out
        core = best[1:-1, 1:-1]
        jumps.append(core.ravel())
        k = np.argmax(core)
        by, bx = np.unravel_index(k, core.shape)
        worst.append((float(core.max()), h, v, i, int(by) + 1, int(bx) + 1, fr[i - 1], fr[i]))
        prev = cur
    j = np.concatenate(jumps) if jumps else np.zeros(1)
    alljumps.append(j)
    print('| %d | %d | %d | %d | %.2f%% | %.1f | %.1f |' % (h, v, len(fr) - 1, j.size, 100 * (j > TH).mean(), np.percentile(j, 99), j.max()))
a = np.concatenate(alljumps) if alljumps else np.zeros(1)
print('| all | | | %d | %.2f%% | %.1f | %.1f |' % (a.size, 100 * (a > TH).mean(), np.percentile(a, 99), a.max()))
worst.sort(key=lambda w: -w[0])
# (SFLIVE lines, fm-art50 bench on: the tiles gone live by each shot, their middle on the screen)
live = {}
lp = os.path.join(d, 'fm.log')
if os.path.exists(lp):
    for l in open(lp, errors='replace'):
        m = re.match(r'SFLIVE h(\d+) v(\d+) (\d+) t(\d+) (-?[\d.]+) (-?[\d.]+) ([\d.]+) size (\d+)', l)
        if m: live.setdefault((int(m.group(1)), int(m.group(2)), int(m.group(3))), []).append((int(m.group(4)), float(m.group(5)), float(m.group(6)), float(m.group(7)), int(m.group(8))))


def near_live(h, v, i, x0, y0):
    # tiles gone live by shot i (or i - 1) whose middle is within a tile's half size on the screen of the block, roughly:
    # within 96 px, or the block inside the tile's projected square
    out = []
    for k in (i - 1, i):
        for t, sx, sy, dist, size in live.get((h, v, k), []):
            half = size / 2 / max(dist, 1) * 1100
            if abs(sx - (x0 + 16)) <= max(96, half) and abs(sy - (y0 + 16)) <= max(96, half):
                out.append('t%d gone live by shot %d at %.0f %.0f (%.0f m)' % (t, k, sx, sy, dist))
    return out


print('worst five:')
rows = []
for w in worst[:5]:
    val, h, v, i, by, bx, f0, f1 = w
    x0, y0 = bx * 32, by * 32
    print('  %.1f/255 at h %d v %d, frames %d -> %d, block x %d..%d y %d..%d (full size)' % (val, h, v, i - 1, i, x0, x0 + 32, y0, y0 + 32))
    if live:
        nl = near_live(h, v, i, x0, y0)
        print('      new tiles there: ' + ('; '.join(nl[:4]) if nl else 'none (not a tile coming: parallax / aliasing, or a tier swap)'))
    box = (max(0, x0 - 32), max(0, y0 - 32), min(1280, x0 + 64), min(720, y0 + 64))
    a0 = Image.open(f0).convert('RGB').crop(box); a1 = Image.open(f1).convert('RGB').crop(box)
    df = Image.fromarray(np.clip(np.abs(np.asarray(a1, np.int16) - np.asarray(a0, np.int16)).max(2) * 4, 0, 255).astype(np.uint8)).convert('RGB')
    rows.append(('%.1f/255 h%d v%d frames %d->%d at x %d y %d' % (val, h, v, i - 1, i, x0, y0), [a0, a1, df]))
if rows:
    S = 3
    im = Image.new('RGB', (3 * (96 * S + 4), len(rows) * (96 * S + 16)), 'white')
    dr = ImageDraw.Draw(im)
    for r, (lab, ims) in enumerate(rows):
        y = r * (96 * S + 16)
        dr.text((4, y + 2), lab + '   (frame i | frame i+1 | |difference| x4; the block in the middle)', fill=0)
        for c, x in enumerate(ims):
            im.paste(x.resize((96 * S, 96 * S), Image.NEAREST), (c * (96 * S + 4), y + 16))
    im.save(out + '-worst.png', optimize=True)
    print('crops: ' + out + '-worst.png')
