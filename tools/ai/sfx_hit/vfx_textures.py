"""VFX-HIT-1 particle textures (card 3.6), generated, not drawn: run to (re)write them, --check to verify the committed ones.

  hit_spark.png  32x8  white streak: solid core with soft edges across (v), bright head at u=0 fading to the tail at u=1
  hit_glow.png   32x32 white soft disc (gaussian), for flash / glow / hot spot / fire (additive)
  hit_dust.png   32x32 lumpy puff (seeded value noise under a radial falloff), for dust (translucent, tinted)
  hit_decal_*.png (VFX-HIT-2) marks: scrape 32x16 gouge along u; dent, hole, chip, splinter 32x32 round marks with
                 their colours baked in (vertex colour stays white)

White RGB for the effect textures (the vertex colour tints them); the marks carry their own colours. Deterministic.
"""
import math
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "radaraddon", "textures", "particle")


def spark():
    w, h = 32, 8
    im = Image.new("RGBA", (w, h))
    for x in range(w):
        u = (x + 0.5) / w
        along = (1.0 - u) ** 0.8 if u > 0.06 else u / 0.06   # short soft head, long fading tail
        for y in range(h):
            v = abs((y + 0.5) / h * 2 - 1)
            across = 1.0 if v < 0.3 else max(0.0, 1 - (v - 0.3) / 0.7) ** 1.5   # solid core, soft edge (run 2: too faint)
            a = max(0.0, min(1.0, along * across))
            im.putpixel((x, y), (255, 255, 255, int(round(a * 255))))
    return im


def glow():
    n = 32
    im = Image.new("RGBA", (n, n))
    for x in range(n):
        for y in range(n):
            dx, dy = (x + 0.5) / n * 2 - 1, (y + 0.5) / n * 2 - 1
            r2 = dx * dx + dy * dy
            a = math.exp(-r2 / 0.16) if r2 < 1 else 0.0
            a = a * (1 - r2) if r2 < 1 else 0.0
            im.putpixel((x, y), (255, 255, 255, int(round(max(0.0, min(1.0, a)) * 255))))
    return im


def dust():
    n = 32
    rnd = random.Random(1118)
    g = 6
    grid = [[rnd.random() for _ in range(g + 1)] for _ in range(g + 1)]

    def noise(x, y):
        fx, fy = x * g, y * g
        ix, iy = min(g - 1, int(fx)), min(g - 1, int(fy))
        tx, ty = fx - ix, fy - iy
        tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
        a = grid[iy][ix] * (1 - tx) + grid[iy][ix + 1] * tx
        b = grid[iy + 1][ix] * (1 - tx) + grid[iy + 1][ix + 1] * tx
        return a * (1 - ty) + b * ty

    im = Image.new("RGBA", (n, n))
    for x in range(n):
        for y in range(n):
            u, v = (x + 0.5) / n, (y + 0.5) / n
            dx, dy = u * 2 - 1, v * 2 - 1
            r = math.sqrt(dx * dx + dy * dy)
            fall = max(0.0, 1 - r) ** 1.2
            a = fall * (0.55 + 0.6 * noise(u, v))
            shade = int(round(215 + 40 * noise(v, u)))
            im.putpixel((x, y), (shade, shade, shade, int(round(max(0.0, min(1.0, a)) * 255))))
    return im


def _noise(seed, g=6):
    rnd = random.Random(seed)
    grid = [[rnd.random() for _ in range(g + 1)] for _ in range(g + 1)]

    def f(x, y):
        fx, fy = min(0.9999, max(0.0, x)) * g, min(0.9999, max(0.0, y)) * g
        ix, iy = int(fx), int(fy)
        tx, ty = fx - ix, fy - iy
        tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
        a = grid[iy][ix] * (1 - tx) + grid[iy][ix + 1] * tx
        b = grid[iy + 1][ix] * (1 - tx) + grid[iy + 1][ix + 1] * tx
        return a * (1 - ty) + b * ty
    return f


def _round_mark(seed, core_r, core_rgb, ring_rgb, edge_rgb, ring_a, rough):
    """Round mark (VFX-HIT-2 decals): opaque core, a ring fading out, a ragged edge; colours baked in (vertex colour white)."""
    n = 32
    nz = _noise(seed, 7)
    im = Image.new("RGBA", (n, n))
    for x in range(n):
        for y in range(n):
            u, v = (x + 0.5) / n, (y + 0.5) / n
            dx, dy = u * 2 - 1, v * 2 - 1
            r = math.sqrt(dx * dx + dy * dy) * (1 + rough * (nz(u, v) - 0.5))
            if r < core_r:
                rgb, a = core_rgb, 1.0
            elif r < 1:
                t = (r - core_r) / (1 - core_r)
                rgb = tuple(int(round(ring_rgb[i] * (1 - t) + edge_rgb[i] * t)) for i in range(3))
                a = ring_a * (1 - t) ** 0.7   # run 4: a faster fade left the marks too faint on white iron
            else:
                rgb, a = edge_rgb, 0.0
            k = 0.8 + 0.4 * nz(v, u)
            rgb = tuple(max(0, min(255, int(c * k))) for c in rgb)
            im.putpixel((x, y), rgb + (int(round(max(0.0, min(1.0, a)) * 255)),))
    return im


def decal_scrape():
    """Gouge along u: dark bright-edged groove with scratches, tapering at both ends."""
    w, h = 32, 16
    nz = _noise(31, 8)
    im = Image.new("RGBA", (w, h))
    for x in range(w):
        u = (x + 0.5) / w
        taper = math.sin(math.pi * u) ** 0.6
        for y in range(h):
            v = abs((y + 0.5) / h * 2 - 1)
            width = 0.85 * taper + 0.05
            if v > width:
                im.putpixel((x, y), (60, 58, 55, 0))
                continue
            t = v / max(width, 1e-6)
            groove = 1 - t
            shade = int(40 + 70 * t + 40 * nz(u, v))                 # dark bottom, lighter torn edges
            a = min(1.0, 0.95 * (1 - t ** 3) + 0.1)
            im.putpixel((x, y), (shade, shade - 3, shade - 6, int(round(a * 255 * (0.8 + 0.2 * groove)))))
    return im


def decal_dent():
    return _round_mark(41, 0.25, (38, 36, 34), (70, 66, 62), (95, 90, 85), 0.85, 0.35)


def decal_hole():
    return _round_mark(53, 0.42, (8, 8, 8), (45, 38, 32), (70, 62, 55), 0.9, 0.45)


def decal_chip():
    return _round_mark(67, 0.3, (60, 58, 56), (150, 148, 144), (120, 118, 114), 0.75, 0.6)


def decal_splinter():
    return _round_mark(79, 0.38, (25, 18, 12), (120, 90, 60), (90, 68, 45), 0.8, 0.7)


TEXTURES = {"hit_spark.png": spark, "hit_glow.png": glow, "hit_dust.png": dust,
            "hit_decal_scrape.png": decal_scrape, "hit_decal_dent.png": decal_dent, "hit_decal_hole.png": decal_hole,
            "hit_decal_chip.png": decal_chip, "hit_decal_splinter.png": decal_splinter}


def main():
    check = "--check" in sys.argv[1:]
    bad = []
    for name, make in TEXTURES.items():
        im = make()
        path = os.path.join(OUT, name)
        if check:
            try:
                cur = Image.open(path).convert("RGBA")
            except FileNotFoundError:
                bad.append(name + " missing")
                continue
            if cur.size != im.size or cur.tobytes() != im.tobytes():
                bad.append(name + " differs from the generator")
        else:
            os.makedirs(OUT, exist_ok=True)
            im.save(path, optimize=True)
            print("wrote", path)
    if check:
        print("VFX textures: " + ("ok" if not bad else "; ".join(bad)))
        sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
