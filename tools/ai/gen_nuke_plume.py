"""Small original RGBA material atlas for the billboard plume. No external images."""
from math import floor, hypot, sqrt
from pathlib import Path
from random import Random
import struct
import zlib

SIZE = 128
TARGET = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon/textures/particle/nuclear_front.png'
random = Random(1226)
GRID = [random.uniform(-1., 1.) for _ in range(256 * 256)]


def clamp(x):
    return min(1., max(0., x))


def smooth(x):
    return x * x * (3 - 2 * x)


def noise(x, y):
    i, j = floor(x), floor(y)
    u, v = smooth(x-i), smooth(y-j)
    l = (i & 255) + ((j & 255) << 8)
    r = ((i + 1) & 255) + ((j & 255) << 8)
    return ((GRID[l] * (1-u) + GRID[r] * u) * (1-v)
            + (GRID[(l+256) & 65535] * (1-u) + GRID[(r+256) & 65535] * u) * v)


def fbm(x, y):
    n, amp = 0., .55
    for _ in range(5):
        n += amp * noise(x, y)
        x, y = 1.48*x + 1.44*y, 1.48*y - 1.44*x
        amp *= .53
    return n


def sample(tile, x, y):
    if tile == 7:  # A seamless mist patch for wrapping the dome and pressure ridge.
        a = .91 + .08 * noise(x * 4, y * 4) + .04 * noise(x * 8, y * 8)
        return (255, 255, 255, round(255*clamp(a)))
    r = hypot(x, y)
    if r >= 1:
        return (0, 0, 0, 0)
    if tile == 6:
        return (255, 255, 255, round(255 * (1-r*r)**3))
    u = 9.5*tile + 4 + x*4
    v = 10.5*tile + 2 + y*4
    n = fbm(u, v)
    curl = fbm(u * 2 + n, v * 2 + n)
    height = sqrt(clamp(1-r*r))
    a = smooth(clamp((.87 + .24*n + .13*curl - r) * 5.2)) * smooth(clamp((1-r)*8))
    if tile in (3, 4):
        t = clamp(.95 - .56 * r + .78 * n + .45 * curl + (tile-3)*.26)
        return (round(135 + 120*clamp(2.8*t)), round(28 + 220*clamp(1.4*t-.24)),
                round(6 + 204*clamp(1.6*t-.68)**1.7), round(255*a))
    # Shallow hand-stepped highlights. Light comes from the crown, with a warm bounce on the lower lip.
    relief = .52*height + .38*n + .22*curl - .21*y + .11*x
    l = round(23 * clamp(.29 + relief))/23
    c = round(255*(.76+.24*l if tile == 5 else .36+.64*l))
    if tile < 3 and r > .28:
        # The plume's warm vertex tint multiplies this texture. Cool the
        # thinning ash and let sky light through its turbulent outer wisps.
        rim = smooth(clamp((r - .28) / (.48 + .11*n + .06*curl)))
        ash = c + (255 - c) * .79 * rim
        return (round(ash * (1 - .22*rim)), round(ash * (1 - .10*rim)), round(ash),
                round(255 * a * (1 - .88*rim*rim)))
    return (c, c, c, round(255*a))


def chunk(tag, buffer):
    return (struct.pack('>I', len(buffer)) + tag + buffer
            + struct.pack('>I', zlib.crc32(tag+buffer)))


def atlas():
    w, h = SIZE*4, SIZE*2
    raw = bytearray()
    for row in range(h):
        raw.append(0)
        for col in range(w):
            raw.extend(sample((row//SIZE)*4+col//SIZE, (col%SIZE+.5)*2/SIZE-1, (row%SIZE+.5)*2/SIZE-1))
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w,h,8,6,0,0,0))
            + chunk(b'IDAT',zlib.compress(raw,9)) + chunk(b'IEND',b''))


if __name__ == '__main__':
    TARGET.write_bytes(atlas())
