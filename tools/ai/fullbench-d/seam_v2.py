"""台架D 光影第一组: V2 seam numbers + V7 overlay per CRITERIA-v2.md (3-v2-bsl-seam).
Usage: seam_v2.py <S dir> <R0 dir> <R0' dir> [--out prefix]   (stagemark-d veil dumps)"""
import os, sys, json, argparse, re
import numpy as np


def load(d, name, kind, w, h):
    p = os.path.join(d, name)
    if not os.path.exists(p):
        return None
    a = np.fromfile(p, dtype=np.float32 if kind == 'f' else np.uint8)
    return (a.reshape(h, w) if kind == 'f' else a.reshape(h, w, 4))[::-1]


def dil(m, n):
    r = m.copy()
    for _ in range(n):
        s = r.copy()
        s[1:] |= r[:-1]; s[:-1] |= r[1:]; s[:, 1:] |= r[:, :-1]; s[:, :-1] |= r[:, 1:]
        r = s
    return r


def lsh(c):
    hi, lo = c.max(), c.min(); ch = hi - lo; hue = 0.0
    if ch > 1e-6:
        r, g, b = c
        hue = 60 * (((g - b) / ch) % 6) if hi == r else 60 * ((b - r) / ch + 2) if hi == g else 60 * ((r - g) / ch + 4)
    return hue % 360


def stats(img, m8, p8):
    if m8.sum() < 200 or p8.sum() < 200:
        return {'n_mesh': int(m8.sum()), 'n_pack': int(p8.sum()), 'note': 'too few'}
    c = img[..., :3].astype(float) / 255
    L = c @ np.array([0.2126, 0.7152, 0.0722])
    hi, lo = c.max(-1), c.min(-1)
    S = np.where(hi > 0, (hi - lo) / np.maximum(hi, 1e-9), 0)
    lm, lp = L[m8].mean(), L[p8].mean()
    sm, sp = S[m8].mean(), S[p8].mean()
    dh = abs(lsh(c[m8].mean(0)) - lsh(c[p8].mean(0))); dh = min(dh, 360 - dh)
    ok = 0.9 <= lm / max(lp, 1e-9) <= 1.1 and dh <= 10 and 0.85 <= sm / max(sp, 1e-9) <= 1.15
    return {'n_mesh': int(m8.sum()), 'n_pack': int(p8.sum()), 'lum_ratio': round(lm / max(lp, 1e-9), 3), 'hue_diff': round(dh, 1),
            'sat_ratio': round(sm / max(sp, 1e-9), 3), 'pass': bool(ok)}


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('s'); ap.add_argument('r0'); ap.add_argument('r0b'); ap.add_argument('--out')
    a = ap.parse_args()
    m = open(os.path.join(a.s, 'meta.txt')).read()
    w, h = map(int, re.search(r'size (\d+)x(\d+)', m).groups())
    Sf, Sl = load(a.s, 'l-first-main-rgba8.bin', 'b', w, h), load(a.s, 'l-last-main-rgba8.bin', 'b', w, h)
    scene, dh = load(a.s, 'mod-scene-f32.bin', 'f', w, h), load(a.s, 'iris-dh-f32.bin', 'f', w, h)
    Sw = load(a.s, 'w-last-main-depth-f32.bin', 'f', w, h)
    R, Rb = load(a.r0, 'l-last-main-rgba8.bin', 'b', w, h), load(a.r0b, 'l-last-main-rgba8.bin', 'b', w, h)
    Rw = load(a.r0, 'w-last-main-depth-f32.bin', 'f', w, h)
    M = (Sf[..., :3] != Sl[..., :3]).any(-1)
    far = np.ones((h, w), bool)
    if scene is not None: far &= scene >= 0.99999
    if dh is not None: far &= dh >= 0.99999
    P = ~M & ~far
    M8, P8 = M & dil(P, 8), P & dil(M, 8)
    out = {'M_px': int(M.sum()), 'P_px': int(P.sum()), 'all': stats(Sl, M8, P8)}
    for i, nm in enumerate(('left', 'mid', 'right')):
        cols = np.zeros((h, w), bool); cols[:, i * w // 3:(i + 1) * w // 3] = True
        out[nm] = stats(Sl, M8 & cols, P8 & cols)
    # V7 overlay
    T = (Rw < 0.99999) & (Sw < 0.99999)
    d = lambda x, y: np.abs(x[..., :3].astype(int) - y[..., :3].astype(int)).max(-1)
    eps = float(np.percentile(d(R, Rb)[T], 99)) if T.any() else -1
    thr = max(eps, 6)
    lum = lambda x: x[..., :3].astype(float) @ [0.2126, 0.7152, 0.0722]
    V = T & (d(Sl, R) > thr) & (lum(Sl) > lum(R)) & ((Sl[..., 2].astype(int) - Sl[..., 0]) > (R[..., 2].astype(int) - R[..., 0]))
    MT = M & T
    out['v7'] = {'T_px': int(T.sum()), 'eps': eps, 'V_px': int(V.sum()), 'V_share_T': round(float(V.sum() / max(1, T.sum())), 5),
                 'MT_px': int(MT.sum()), 'MT_share_T': round(float(MT.sum() / max(1, T.sum())), 5),
                 'MT_within_eps_share': round(float((d(Sl, R)[MT] <= eps).mean()), 4) if MT.any() else None}
    v = out['v7']
    v['verdict'] = 'eps>12: numbers only' if eps > 12 else ('no overlay' if v['V_share_T'] < 0.005 and (v['MT_within_eps_share'] is None or v['MT_within_eps_share'] >= 0.99) else 'OVERLAY')
    print(json.dumps(out, indent=1))
    if a.out:
        from PIL import Image
        img = np.zeros((h, w, 3), np.uint8); img[P] = (60, 60, 60); img[M] = (0, 90, 160); img[M8] = (0, 200, 255); img[P8] = (255, 200, 0); img[V] = (255, 0, 255)
        Image.fromarray(img).save(a.out + '-class.png')
        Image.fromarray(Sl[..., :3].copy()).convert('RGB').save(a.out + '-S.jpg', quality=88)
        Image.fromarray(R[..., :3].copy()).convert('RGB').save(a.out + '-R0.jpg', quality=88)


if __name__ == '__main__':
    main()
