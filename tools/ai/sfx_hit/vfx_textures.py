"""VFX-HIT-1 particle textures (card 3.6), generated, not drawn: run to (re)write them, --check to verify the committed ones.

  hit_spark.png  32x8  white streak: solid core with soft edges across (v), bright head at u=0 fading to the tail at u=1
  hit_glow.png   32x32 white soft disc (gaussian), for flash / glow / hot spot / fire (additive)
  hit_dust.png   32x32 lumpy puff (seeded value noise under a radial falloff), for dust (translucent, tinted)

White RGB everywhere: the particle's vertex colour tints it. Deterministic (fixed seed, pure math).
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


TEXTURES = {"hit_spark.png": spark, "hit_glow.png": glow, "hit_dust.png": dust}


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
