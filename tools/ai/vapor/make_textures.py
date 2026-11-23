"""VAPOR-2: generates the two vapour textures (no third-party art). Run from the repository root.
vapor_noise.png: 64x64 tileable soft value noise (white, alpha = density 0.25..1).
vapor_puff.png: 64x64 soft round puff (white, alpha = radial falloff x noise)."""
import numpy as np
from PIL import Image
OUT = 'src/main/resources/assets/radaraddon/textures/misc/'
rng = np.random.default_rng(20261123)

def tile_noise(n, cells):
    g = rng.random((cells, cells))
    x = np.arange(n) * cells / n
    i0 = np.floor(x).astype(int); f = x - i0; f = f * f * (3 - 2 * f); i1 = (i0 + 1) % cells
    a = g[i0][:, i0] * (1 - f)[None, :] + g[i0][:, i1] * f[None, :]
    b = g[i1][:, i0] * (1 - f)[None, :] + g[i1][:, i1] * f[None, :]
    return a * (1 - f)[:, None] + b * f[:, None]

n = 64
noise = sum(tile_noise(n, c) * w for c, w in ((4, .5), (8, .3), (16, .2)))
noise = (noise - noise.min()) / (noise.max() - noise.min())
alpha = .25 + .75 * noise ** 1.3
img = np.zeros((n, n, 4), np.uint8); img[..., :3] = 255; img[..., 3] = (alpha * 255).astype(np.uint8)
Image.fromarray(img, 'RGBA').save(OUT + 'vapor_noise.png')

y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
r = np.sqrt(x * x + y * y)
fall = np.clip(1 - r, 0, 1) ** 1.6
puff = fall * (.6 + .4 * tile_noise(n, 6))
img = np.zeros((n, n, 4), np.uint8); img[..., :3] = 255; img[..., 3] = (np.clip(puff / puff.max(), 0, 1) * 255).astype(np.uint8)
Image.fromarray(img, 'RGBA').save(OUT + 'vapor_puff.png')
for name in ('vapor_noise', 'vapor_puff'):
    open(OUT + name + '.png.mcmeta', 'w').write('{"texture": {"blur": true}}\n')
print('ok')
