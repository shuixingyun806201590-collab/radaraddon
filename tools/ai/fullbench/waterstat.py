"""Median sRGB and linear luminance of water-like pixels in a box of a screenshot.
Usage: waterstat.py <png> <x0> <y0> <x1> <y1>   (box in pixels; water-like = blue is the largest channel)"""
import sys, statistics as st, subprocess

png, x0, y0, x1, y1 = sys.argv[1], *map(int, sys.argv[2:6])
w, h = x1 - x0, y1 - y0
raw = subprocess.run(['convert', png, '-crop', f'{w}x{h}+{x0}+{y0}', '+repage', '-depth', '8', 'rgb:-'], capture_output=True, check=True).stdout
px = [tuple(raw[i:i + 3]) for i in range(0, len(raw), 3)]
water = [p for p in px if p[2] > p[0] + 10 and p[2] >= p[1]]


def lin(c):
    c /= 255; return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


if not water: print(f'{png}: no water-like pixels in box'); sys.exit()
med = tuple(st.median(p[k] for p in water) for k in range(3))
lum = st.median(0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b) for r, g, b in water)
print(f'{png}: box {x0},{y0}-{x1},{y1}; water-like {len(water)}/{len(px)} px; median sRGB {med[0]:.0f},{med[1]:.0f},{med[2]:.0f}; median linear luminance {lum:.4f}')
