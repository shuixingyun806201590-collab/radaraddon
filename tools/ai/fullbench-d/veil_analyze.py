"""台架D V7 veil analysis over stagemark-d `veil` dumps (see docs/ai/tasks/img/farmesh/fullbench-d/1-v7-veil/CRITERIA.md).
Usage: veil_analyze.py <R0 dir> <R0' dir> <S dir> [--out prefix] [--w 1280 --h 720]
Dumps are raw GL order (row 0 = bottom). Prints the numbers each hypothesis is judged by; writes PNGs of the masks when --out.
"""
import sys, os, re, json, argparse
import numpy as np


def load(d, name, kind, w, h):
    p = os.path.join(d, name)
    if not os.path.exists(p):
        return None
    a = np.fromfile(p, dtype=np.float32 if kind == 'f' else np.uint8)
    if kind == 'f':
        if a.size != w * h:
            return None
        return a.reshape(h, w)[::-1]
    if a.size != w * h * 4:
        return None
    return a.reshape(h, w, 4)[::-1]


def size_of(d):
    m = open(os.path.join(d, 'meta.txt')).read()
    s = re.search(r'size (\d+)x(\d+)', m)
    return int(s.group(1)), int(s.group(2)), m


def dmax(a, b):
    return np.abs(a[..., :3].astype(int) - b[..., :3].astype(int)).max(-1)


def lum(c):
    c = c[..., :3].astype(float) / 255
    return c @ np.array([0.2126, 0.7152, 0.0722])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('r0'); ap.add_argument('r0b'); ap.add_argument('s')
    ap.add_argument('--out')
    a = ap.parse_args()
    w, h, _ = size_of(a.r0)
    _, _, ms = size_of(a.s)
    R = load(a.r0, 'l-last-main-rgba8.bin', 'b', w, h)
    Rb = load(a.r0b, 'l-last-main-rgba8.bin', 'b', w, h)
    Sw_depth = load(a.s, 'w-last-main-depth-f32.bin', 'f', w, h)
    R_depth = load(a.r0, 'w-last-main-depth-f32.bin', 'f', w, h)
    Sf = load(a.s, 'l-first-main-rgba8.bin', 'b', w, h)
    Sl = load(a.s, 'l-last-main-rgba8.bin', 'b', w, h)
    mesh = load(a.s, 'mod-mesh-rgba8.bin', 'b', w, h)
    scene = load(a.s, 'mod-scene-f32.bin', 'f', w, h)
    dh = load(a.s, 'iris-dh-f32.bin', 'f', w, h)
    out = {}
    T = (R_depth < 0.99999) & (Sw_depth < 0.99999)
    out['T_px'] = int(T.sum())
    eps = float(np.percentile(dmax(R, Rb)[T], 99))
    out['eps_p99'] = eps
    thr = max(eps, 6)
    d_final = dmax(Sl, R)
    brighter = lum(Sl) > lum(R)
    bluer = (Sl[..., 2].astype(int) - Sl[..., 0].astype(int)) > (R[..., 2].astype(int) - R[..., 0].astype(int))
    V = T & (d_final > thr) & brighter & bluer
    out['V_px'] = int(V.sum())
    out['V_share_of_T'] = float(V.sum() / max(1, T.sum()))
    out['any_change_in_T_share'] = float((T & (d_final > thr)).sum() / max(1, T.sum()))
    if V.sum():
        out['H1_changed_by_composite_share'] = float((dmax(Sl, Sf)[V] > eps).mean())
        out['H1_present_before_composite_share'] = float((dmax(Sf, R)[V] > eps).mean())
        if scene is not None:
            far = scene[V] >= 0.99999
            out['H5_scene_far_share'] = float(far.mean())
            if mesh is not None:
                out['H5_scene_far_and_mesh_a_share'] = float((far & (mesh[V][:, 3] >= 128)).mean())
            out['H5_scene_depth_p50_p99'] = [float(np.percentile(scene[V], 50)), float(np.percentile(scene[V], 99))]
        if dh is not None:
            out['V_dh_far_share'] = float((dh[V] >= 0.99999).mean())
        out['V_mean_rgb_S'] = Sl[V][:, :3].mean(0).round(1).tolist()
        out['V_mean_rgb_R0'] = R[V][:, :3].mean(0).round(1).tolist()
        ys, xs = np.nonzero(V)
        out['V_bbox_xy'] = [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]
        out['V_rows_quartiles_y'] = [int(np.percentile(ys, q)) for q in (5, 25, 50, 75, 95)]
    # what the composite wrote this frame, anywhere, and whether in T
    comp = dmax(Sl, Sf) > eps
    out['composite_changed_px'] = int(comp.sum())
    out['composite_changed_in_T_px'] = int((comp & T).sum())
    if scene is not None:
        out['scene_vs_wdepth_maxabs_diff'] = float(np.abs(scene - Sw_depth).max())
    print(json.dumps(out, indent=1))
    if a.out:
        from PIL import Image
        img = np.zeros((h, w, 3), np.uint8)
        img[T] = (40, 40, 40)
        img[V] = (255, 0, 255)
        img[comp] = img[comp] // 2 + np.array([0, 127, 0], np.uint8)
        Image.fromarray(img).save(a.out + '-mask.png')
        for nm, arr in (('S-final', Sl), ('S-before', Sf), ('R0-final', R)):
            Image.fromarray(arr[..., :3].copy()).save(a.out + '-' + nm + '.png')
        if mesh is not None:
            Image.fromarray(mesh[..., 3].copy()).save(a.out + '-mesh-alpha.png')


if __name__ == '__main__':
    main()
