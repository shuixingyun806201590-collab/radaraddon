"""VAPOR-2: generates the two vapour textures (no third-party art). Run from the repository root.
vapor_noise.png: 64x64 tileable soft value noise streaked along v (white, alpha = density 0.55..1).
vapor_puff.png: 64x64 soft round puff (white, alpha = gaussian falloff x light noise)."""
import numpy as np
from PIL import Image
OUT = 'src/main/resources/assets/radaraddon/textures/misc/'
rng = np.random.default_rng(20261123)

def tile_noise(n, cells, rows=None):
    """Tileable value noise: `cells` across (u), `rows` down (v); fewer rows = streaks along v (the flow)."""
    rows = rows or cells
    g = rng.random((rows, cells))
    def axis(k):
        x = np.arange(n) * k / n
        i0 = np.floor(x).astype(int); f = x - i0; f = f * f * (3 - 2 * f)
        return i0, (i0 + 1) % k, f
    c0, c1, fc = axis(cells)
    r0, r1, fr = axis(rows)
    a = g[r0][:, c0] * (1 - fc)[None, :] + g[r0][:, c1] * fc[None, :]
    b = g[r1][:, c0] * (1 - fc)[None, :] + g[r1][:, c1] * fc[None, :]
    return a * (1 - fr)[:, None] + b * fr[:, None]

n = 64
# streaks along v (the sheet's chord / flow direction): many cells across, few down
noise = sum(tile_noise(n, c, r) * w for c, r, w in ((8, 2, .45), (16, 4, .35), (32, 8, .2)))
noise = (noise - noise.min()) / (noise.max() - noise.min())
alpha = .55 + .45 * noise
img = np.zeros((n, n, 4), np.uint8); img[..., :3] = 255; img[..., 3] = (alpha * 255).astype(np.uint8)
Image.fromarray(img, 'RGBA').save(OUT + 'vapor_noise.png')

y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
r = np.sqrt(x * x + y * y)
fall = np.exp(-r * r * 4.5) * np.clip((1 - r) * 4, 0, 1)
puff = fall * (.75 + .25 * tile_noise(n, 6))
img = np.zeros((n, n, 4), np.uint8); img[..., :3] = 255; img[..., 3] = (np.clip(puff / puff.max(), 0, 1) * 255).astype(np.uint8)
Image.fromarray(img, 'RGBA').save(OUT + 'vapor_puff.png')
for name in ('vapor_noise', 'vapor_puff'):
    open(OUT + name + '.png.mcmeta', 'w').write('{"texture": {"blur": true}}\n')
print('ok')
