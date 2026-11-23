#!/usr/bin/env python3
"""Terrain audit of the hybrid samples: cliffs, gorges, embankments, leaks, biome oddities, limits."""
import os, struct, sys
import numpy as np
from scipy import ndimage
from scipy.spatial import cKDTree
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from render_bin import load, cls, D

b = open(f'{D}/rivpts.bin', 'rb').read(); n = struct.unpack('>i', b[:4])[0]
P = np.frombuffer(b[4:4 + 16 * n], '>f4').reshape(n, 4); KT = cKDTree(P[:, :2])

def audit(path, label, natural=None):
    h, bi, names, x0, z0, g = load(path)
    NZ, NX = h.shape
    C = np.array([cls(x) for x in names], object)[bi]
    raw = np.array(names, object)[bi]
    land = C != 'sea'
    XX, ZZ = np.meshgrid(x0 + np.arange(NX) * g, z0 + np.arange(NZ) * g)
    dist, idx = KT.query(np.stack([XX.ravel(), ZZ.ravel()], 1)); dist = dist.reshape(NZ, NX)
    W = P[idx, 2].reshape(NZ, NX); L = np.maximum(63, P[idx, 3].reshape(NZ, NX))
    chan = dist < W / 2; bank = (dist >= W / 2) & (dist < W / 2 + 1.2 * W + 20)
    out = {}
    # 1 cliffs: height step between neighbouring samples, per block of horizontal distance
    dx = np.abs(np.diff(h, axis=1)) / g; dz = np.abs(np.diff(h, axis=0)) / g
    steep = np.zeros_like(h, bool); steep[:, 1:] |= dx > 1.5; steep[1:, :] |= dz > 1.5
    out['steep (>56 deg) land %'] = round(steep[land].mean() * 100, 2)
    out['steep near river banks %'] = round(steep[bank & land].mean() * 100, 2) if (bank & land).any() else None
    # 2 gorges: the ground right beside the channel far above the water
    if (bank & land).any():
        rim = bank & (dist < W / 2 + 12)
        gorge = (h - L)[rim]
        out['river rim > 25 above water %'] = round((gorge > 25).mean() * 100, 1)
        out['river rim max above water'] = int(gorge.max())
        # 3 leaks: a bank sample lower than the water next to the channel
        leak = rim & (h < L)
        out['rim lower than water (leak) %'] = round(leak[rim].mean() * 100, 1)
        hi = rim & (L > 64)                                   # rivers above sea level: water there would really run out
        out['  ... on rivers above y64 %'] = round((leak & hi)[hi].mean() * 100, 1) if hi.any() else None
        out['  ... lowest rim below water (blocks)'] = int((L - h)[leak & hi].max()) if (leak & hi).any() else 0
    # 4 biomes
    snowy = np.isin(raw, ['snowy_plains', 'snowy_taiga', 'snowy_slopes', 'frozen_peaks', 'jagged_peaks', 'grove', 'ice_spikes', 'snowy_beach', 'frozen_river'])
    out['snow biome below y80 (land) %'] = round((snowy & land & (h < 80)).sum() / max(1, land.sum()) * 100, 2)
    hot = np.isin(raw, ['desert', 'badlands', 'eroded_badlands', 'wooded_badlands', 'savanna', 'savanna_plateau', 'windswept_savanna'])
    near_hot = ndimage.binary_dilation(hot, iterations=max(1, int(200 / g)))
    out['snow within 200 m of hot biome (land) %'] = round((snowy & near_hot & land).sum() / max(1, land.sum()) * 100, 2)
    out['mushroom fields cells'] = int((raw == 'mushroom_fields').sum())
    out['max height'] = int(h.max()); out['min land height'] = int(h[land].min())
    # 5 lone single-sample spikes/pits (noise artefacts)
    med = ndimage.median_filter(h, 3)
    out['spikes/pits > 20 vs neighbours (land) %'] = round((np.abs(h - med) > 20)[land].mean() * 100, 3)
    # 6 land islands in the sea band / tiny islets
    lab, k = ndimage.label(land); sz = ndimage.sum(land, lab, range(1, k + 1)) * g * g
    out['islets < 0.01 km2'] = int((sz < 1e4).sum())
    print(f'== {label} (grid {g}):')
    for kk, vv in out.items(): print(f'   {kk}: {vv}')
    return out

if __name__ == '__main__':
    # python3 audit.py sample.bin [more.bin ...]   (needs rivpts.bin in TERR2_WORK)
    for p in sys.argv[1:]: audit(p, p)
