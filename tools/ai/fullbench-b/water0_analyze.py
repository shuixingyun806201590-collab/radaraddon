#!/usr/bin/env python3
"""Bench B WATER-0 analysis of one group (same camera): pixel classes from mesh-off / waterdiag 0,1,2,3 shots, and the
geometric prediction of the light band (ray through vanilla water reaches the loaded boundary before the sea bed).

usage: water0_analyze.py <dir> --cam x,y,z --yaw Y --pitch P --water 62 --depth 28 --chunk-lo cx0,cz0 --chunk-hi cx1,cz1
       [--prefix p17] [--fov 70]
Writes <dir>/<prefix>-classes.png (overlay) and prints the numbers used for the criteria in CRITERIA.md.
Classes (linear luminance L, sRGB decoded):
  hole     : mesh-off L < 0.01 (nothing drawn there without the mesh)
  through  : not hole, |L(diag2) - L(off)| <= 3% of L(off) and L(diag0) > 1.10 * L(off)   (the mesh shows through)
  magenta  : diag1 R>=180, G<=80, B>=180 (the criterion's strict magenta)
  tinted   : diag1 R - diag0 R >= 30 and diag1 B - diag0 B >= 10 (mesh water seen through vanilla water, blended)
  predicted: pixel's ray meets the water plane inside the loaded square and the sea-bed plane (water - depth) outside it
"""
import argparse, math
import numpy as np
from PIL import Image

ap = argparse.ArgumentParser()
ap.add_argument('dir'); ap.add_argument('--prefix', default='p17')
ap.add_argument('--cam', required=True); ap.add_argument('--yaw', type=float, required=True); ap.add_argument('--pitch', type=float, required=True)
ap.add_argument('--water', type=float, default=62.0); ap.add_argument('--depth', type=float, required=True)
ap.add_argument('--chunk-lo', required=True); ap.add_argument('--chunk-hi', required=True)
ap.add_argument('--fov', type=float, default=70.0); ap.add_argument('--eye', type=float, default=1.62)
ap.add_argument('--off', default=None, help='mesh-off image name (default <prefix>-mesh-off)')
a = ap.parse_args()

def lin(c):
    c = c / 255.0
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
def lum(img):
    l = lin(img.astype(float)); return 0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]
def load(n): return np.array(Image.open(f'{a.dir}/{n}.png').convert('RGB')).astype(int)

off = load(a.off or f'{a.prefix}-mesh-off'); d0 = load(f'{a.prefix}-diag0'); d1 = load(f'{a.prefix}-diag1'); d2 = load(f'{a.prefix}-diag2')
H, W, _ = off.shape
Loff, L0, L2 = lum(off), lum(d0), lum(d2)
mask_ui = np.zeros((H, W), bool); mask_ui[0:230, 0:200] = True; mask_ui[540:645, 0:665] = True  # minimap, chat box
hole = (Loff < 0.01) & ~mask_ui
through = (~hole) & (np.abs(L2 - Loff) <= 0.03 * Loff + 1e-4) & (L0 > 1.10 * Loff) & ~mask_ui
magenta = (d1[..., 0] >= 180) & (d1[..., 1] <= 80) & (d1[..., 2] >= 180) & ~mask_ui
tinted = ((d1[..., 0] - d0[..., 0]) >= 30) & ((d1[..., 2] - d0[..., 2]) >= 10) & ~magenta & ~mask_ui

# geometry: Minecraft camera, yaw 0 = +Z (south), 90 = -X (west), 180 = -Z (north); pitch + = looking down
cx, cy, cz = [float(v) for v in a.cam.split(',')]; cy += a.eye
yaw, pitch = math.radians(a.yaw), math.radians(a.pitch)
fwd = np.array([-math.sin(yaw) * math.cos(pitch), -math.sin(pitch), math.cos(yaw) * math.cos(pitch)])
right = np.array([-math.cos(yaw), 0.0, -math.sin(yaw)])
up = np.cross(right, fwd)
f = (H / 2) / math.tan(math.radians(a.fov) / 2)
ys, xs = np.mgrid[0:H, 0:W]
dirs = fwd[None, None, :] * f + right[None, None, :] * (xs - W / 2 + 0.5)[..., None] - up[None, None, :] * (ys - H / 2 + 0.5)[..., None]
lo = [int(v) * 16 for v in a.chunk_lo.split(',')]; hi = [(int(v) + 1) * 16 for v in a.chunk_hi.split(',')]
def hit(yplane):
    t = (yplane - cy) / dirs[..., 1]
    ok = t > 0
    x = cx + t * dirs[..., 0]; z = cz + t * dirs[..., 2]
    inside = (x >= lo[0]) & (x < hi[0]) & (z >= lo[1]) & (z < hi[1])
    return ok, inside, np.hypot(x - cx, z - cz)
oks, ins, ds = hit(a.water); okb, inb, db = hit(a.water - a.depth)
predicted = oks & ins & ~inb & ~mask_ui

def dil(m, r=2):
    out = m.copy()
    for dy in range(-r, r + 1):
        for dx in range(-r, r + 1):
            out |= np.roll(np.roll(m, dy, 0), dx, 1)
    return out
def pct(n, d): return 100.0 * n / d if d else float('nan')
band = through
nb, nm, nt = band.sum(), magenta.sum(), tinted.sum()
water_in = oks & ins & ~mask_ui                       # vanilla-water pixels by geometry (inside the loaded square)
print(f'pixels: through(band) {nb}, hole {hole.sum()}, magenta {nm}, tinted {nt}, predicted {predicted.sum()}')
print(f'd (as written): magenta in band(+2px) {pct((magenta & dil(band)).sum(), nm):.1f}% of magenta; band covered by magenta {pct((band & magenta).sum(), nb):.1f}%')
print(f'   magenta by place: in band {pct((magenta & dil(band)).sum(), nm):.1f}%, in holes {pct((magenta & dil(hole)).sum(), nm):.1f}%, '
      f'outside the loaded square (geometry) {pct((magenta & ~water_in).sum(), nm):.1f}%')
print(f'   magenta+tinted inside the loaded square: {(water_in & (magenta | tinted)).sum()} px; of those in band(+2px) {pct((water_in & (magenta | tinted) & dil(band)).sum(), (water_in & (magenta | tinted)).sum()):.1f}%, in holes {pct((water_in & (magenta | tinted) & dil(hole)).sum(), (water_in & (magenta | tinted)).sum()):.1f}%')
print(f'   band covered by magenta or tinted: {pct((band & (magenta | tinted)).sum(), nb):.1f}%')
print(f'a (place): band pixels inside predicted {pct((band & predicted).sum(), nb):.1f}%; predicted covered by band {pct((predicted & band).sum(), predicted.sum()):.1f}%')
# band width along the centre column (world blocks), measured vs predicted
col = W // 2
def runs(m):
    r, s = [], None
    for y in range(H):
        if m[y, col] and s is None: s = y
        if not m[y, col] and s is not None: r.append((s, y - 1)); s = None
    if s is not None: r.append((s, H - 1))
    return r
for name, m in (('band', band), ('predicted', predicted), ('hole', hole)):
    rr = runs(m)
    print(f'centre column {name}: ' + ', '.join(f'rows {s}-{e} = {ds[e, col]:.0f}..{ds[s, col]:.0f} m along ground ({ds[s, col]-ds[e, col]:.0f} m)' for s, e in rr if oks[s, col]))
ov = (0.45 * d0).astype(float)
ov[through] = [255, 60, 60]; ov[hole] = [255, 220, 0]; ov[magenta] = [255, 0, 255]; ov[tinted & ~through] = [170, 0, 170]
edge = predicted ^ np.roll(predicted, 1, 0) | predicted ^ np.roll(predicted, 1, 1)
ov[edge] = [0, 255, 255]
Image.fromarray(ov.clip(0, 255).astype(np.uint8)).save(f'{a.dir}/{a.prefix}-classes.png')
print(f'overlay: {a.dir}/{a.prefix}-classes.png (red = band (mesh shows through), yellow = hole, magenta = strict magenta, purple = tinted, cyan = predicted band outline)')
