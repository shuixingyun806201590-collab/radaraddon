"""台架 C ②：真实区块 / DH / 网格 交界亮度比（口径见 docs/ai/tasks/img/farmesh/fullbench-c/CRITERIA*.md）。

用法：python seam.py <网格开.png> <网格关.png> <water|land> <输出前缀> [--pitch 17] [--fov 70] [--H 39.6] [--depth 28]

像素三类（开/关两图，同机位同条件，相隔约 5 分钟）：
- 网格 M：两图 5×5 盒均值之差 > 40/255（网格盖在雾/天空上）。
- DH  D：5×5 邻域内两图逐像素完全相同（DH LOD 静止，关网格不改它）。
- 真实 R：其余（原版水面贴图动画使两图有小差）。
  陆地上真实方块也静止，R 与 D 无法由差图分开：陆地只计"外侧为网格"的列（非 M → M），R/D 交界不报。
每列（x 在 20%–80%）自下而上：遇到连续 ≥6 行的 M（或水机位的 D）即为真实区块外缘 e。
- 外侧 M：R/M —— 外侧 e-8..e-1 的网格中位 / 内侧 e+24..e+40 的真实中位；逐列比，再取全部列中位（主口径）；另报两侧合并中位之比。
- 外侧 D（仅水）：R/D 同口径；再沿 D 向上找 D→M 交界 g，报 D/M（M 侧 g-8..g-1，D 侧 g+24..g+40，只取 D 像素）。
像素类别：水 = HSV 色相 170°–260° 且饱和度 ≥ 0.20；陆 = 其余。只计本机位类别；一侧 <4 个则该列不计。网格关时近黑（各通道 <10）的"空洞"排除。
线性亮度 Y = 0.2126R + 0.7152G + 0.0722B（sRGB 线性化）。
水的"带外"口径（--H --depth，只对 R/M）：带内缘水平距离 = 边界距离 × H/(H+depth)，真实侧改取 r_in+24..r_in+40。
输出：<前缀>.json、<前缀>-overlay.png（红 = 外侧条带，绿 = 真实侧，黄 = 带外，品红/蓝 = D/M 的网格侧/DH 侧，青 = 交界行）。
"""
import argparse, json, math
import numpy as np
from PIL import Image


def lin(c):
    c = c / 255.0
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def lum(rgb):
    l = lin(rgb.astype(np.float64))
    return 0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]


def hsv(rgb):
    r, g, b = [rgb[..., i].astype(np.float64) / 255 for i in range(3)]
    mx, mn = np.maximum(np.maximum(r, g), b), np.minimum(np.minimum(r, g), b)
    d = mx - mn
    h = np.zeros_like(mx)
    m = d > 1e-9
    rm, gm = m & (mx == r), m & (mx == g) & (mx != r)
    bm = m & ~rm & ~gm
    h[rm] = (60 * ((g - b)[rm] / d[rm])) % 360
    h[gm] = 60 * ((b - r)[gm] / d[gm]) + 120
    h[bm] = 60 * ((r - g)[bm] / d[bm]) + 240
    s = np.where(mx > 0, d / np.maximum(mx, 1e-9), 0)
    return h, s


def box(a, k=2):
    """(2k+1)^2 box mean, same size."""
    a = a.astype(np.float64)
    if a.ndim == 2:
        a = a[..., None]
    H, W = a.shape[:2]
    p = np.pad(a, ((k + 1, k), (k + 1, k), (0, 0)), mode='edge')
    p[0, :, :] = 0
    p[:, 0, :] = 0
    c = p.cumsum(0).cumsum(1)
    n = 2 * k + 1
    r = (c[n:n + H, n:n + W] - c[:H, n:n + W] - c[n:n + H, :W] + c[:H, :W]) / (n * n)
    return r[..., 0] if r.shape[2] == 1 else r


def run_at(col, y, n=6):
    return y - n + 1 >= 0 and bool(col[y - n + 1:y + 1].all())


def pick(rows, sel):
    rows = rows[(rows >= 0) & (rows < len(sel))]
    return rows[sel[rows]]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('on'); ap.add_argument('off'); ap.add_argument('kind', choices=['water', 'land']); ap.add_argument('out')
    ap.add_argument('--pitch', type=float, default=17); ap.add_argument('--fov', type=float, default=70)
    ap.add_argument('--top', type=int, default=40); ap.add_argument('--H', type=float, default=None); ap.add_argument('--depth', type=float, default=None)
    a = ap.parse_args()
    on8 = np.asarray(Image.open(a.on).convert('RGB'))
    on = on8.astype(np.int16)
    off = np.asarray(Image.open(a.off).convert('RGB')).astype(np.int16)
    Hh, W = on.shape[:2]
    diff = np.abs(on - off).max(axis=2)
    M = np.abs(box(on) - box(off)).max(axis=2) > 40
    D = (box((diff > 0).astype(float)) == 0) & ~M
    R = ~M & ~D
    Y = lum(on)
    hole = off.max(axis=2) < 10      # nothing drawn with the mesh off (unbuilt/unloaded section, near-black)
    Yoff = lum(off)
    h, s = hsv(on8)
    water = (h >= 170) & (h <= 260) & (s >= 0.20)
    cls = (water if a.kind == 'water' else ~water) & ~hole
    f = (Hh / 2) / math.tan(math.radians(a.fov / 2))
    cy = (Hh - 1) / 2
    ov = on8.copy()
    paint = np.zeros((Hh, W), np.int8)
    val = {k: [] for k in ('RM', 'RD', 'DM', 'RMb')}
    pool = {k: ([], []) for k in val}
    seam = {k: [] for k in ('RM', 'RD', 'DM')}
    inner_off = {'RM': [], 'RD': []}
    inner_ok = (R if a.kind == 'water' else ~M) & cls
    for x in range(int(W * 0.2), int(W * 0.8)):
        e = kind = None
        for y in range(Hh - 1, a.top + 6, -1):
            if run_at(M[:, x], y):
                e, kind = y + 1, 'RM'
                break
            if a.kind == 'water' and run_at(D[:, x], y):
                e, kind = y + 1, 'RD'
                break
        if e is None or e + 40 >= Hh or e - 8 < 0:
            continue
        outer = pick(np.arange(e - 8, e), ((M if kind == 'RM' else D)[:, x]) & cls[:, x])
        inner = pick(np.arange(e + 24, e + 41), inner_ok[:, x])
        if len(outer) >= 4 and len(inner) >= 4:
            yo, yi = np.median(Y[outer, x]), np.median(Y[inner, x])
            val[kind].append(yo / yi); pool[kind][0].extend(Y[outer, x]); pool[kind][1].extend(Y[inner, x]); seam[kind].append(e); inner_off[kind].extend(Yoff[inner, x])
            paint[outer, x] = 1; paint[inner, x] = 2; paint[e, x] = 9
            if kind == 'RM' and a.kind == 'water' and a.H and a.depth:
                dep = math.radians(a.pitch) + math.atan((e - cy) / f)
                if dep > 0:
                    Db = a.H / math.tan(dep)
                    rin = cy + f * math.tan(math.atan((a.H + a.depth) / Db) - math.radians(a.pitch))
                    bb = pick(np.arange(int(round(rin)) + 24, int(round(rin)) + 41), R[:, x] & cls[:, x])
                    if len(bb) >= 4:
                        val['RMb'].append(yo / np.median(Y[bb, x])); pool['RMb'][0].extend(Y[outer, x]); pool['RMb'][1].extend(Y[bb, x])
                        paint[bb, x] = 3
        if kind == 'RD':
            g = None
            for y in range(e - 1, a.top + 6, -1):
                if run_at(M[:, x], y):
                    g = y + 1
                    break
            if g is not None and g - 8 >= 0 and g + 40 < Hh:
                m2 = pick(np.arange(g - 8, g), M[:, x] & cls[:, x])
                d2 = pick(np.arange(g + 24, g + 41), D[:, x] & cls[:, x])
                if len(m2) >= 4 and len(d2) >= 4:
                    val['DM'].append(np.median(Y[m2, x]) / np.median(Y[d2, x])); pool['DM'][0].extend(Y[m2, x]); pool['DM'][1].extend(Y[d2, x]); seam['DM'].append(g)
                    paint[m2, x] = 4; paint[d2, x] = 5; paint[g, x] = 9
    res = {'kind': a.kind, 'columns_scanned': int(W * 0.8) - int(W * 0.2), 'hole_px_in_view': int(hole[:, int(W * 0.2):int(W * 0.8)].sum())}
    for k in ('RM', 'RD', 'DM', 'RMb'):
        v = val[k]
        res[k + '_columns'] = len(v)
        if v:
            res[k + '_ratio_col_median'] = round(float(np.median(v)), 3)
            res[k + '_ratio_col_p10_p90'] = [round(float(np.percentile(v, 10)), 3), round(float(np.percentile(v, 90)), 3)]
            res[k + '_ratio_pooled'] = round(float(np.median(pool[k][0]) / np.median(pool[k][1])), 3)
            res[k + '_Y_outer_inner'] = [round(float(np.median(pool[k][0])), 4), round(float(np.median(pool[k][1])), 4)]
        if k in inner_off and inner_off[k]:
            res[k + '_Y_inner_meshoff'] = round(float(np.median(inner_off[k])), 4)   # same inner pixels in the mesh-off shot (mesh seen through water?)
        if k in seam and seam[k]:
            res[k + '_seam_row_median'] = float(np.median(seam[k]))
    for code, nm in [(1, 'outer'), (2, 'inner'), (3, 'inner_beyond_band'), (4, 'DM_mesh'), (5, 'DM_dh')]:
        sel = paint == code
        if sel.any():
            res['srgb_' + nm] = [int(np.median(on8[..., i][sel])) for i in range(3)]
    colours = {1: (255, 0, 0), 2: (0, 255, 0), 3: (255, 255, 0), 4: (255, 0, 255), 5: (0, 0, 255), 9: (0, 255, 255)}
    for code, c in colours.items():
        ov[paint == code] = c
    json.dump(res, open(a.out + '.json', 'w'), indent=1)
    Image.fromarray(ov).save(a.out + '-overlay.png')
    print(json.dumps(res))


if __name__ == '__main__':
    main()
