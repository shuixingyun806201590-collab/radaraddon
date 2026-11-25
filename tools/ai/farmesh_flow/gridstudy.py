"""FM2-1b grid study (11-25, AIRC): with every sample exact (the full chunks' ground), how far is the mesh off the ground at
cell sizes 8 / 4 / 2 (and 16 / 32 for the far tiers), and with 8-block cells refined where they are off (adaptive)?

Input: the files FmFm22 writes with -Dfmb.dump=<dir> (int R, int margin, int sea, then R+2M squared shorts, x-major: the full
chunks' ground, FmFm22.groundTop). The mesh is rebuilt the way DhGroundMeshMath.surfaceAt draws it (v7): the corners and
cells' middles sampled where they are, a cell as two triangles (a-d-e, e-b-a) or, where its middle is more than
FAN_EPS * cell / 8 off its corners' mean and not all five are under the sea, four about the middle. Errors in blocks on land
and on what is drawn as land (as FmFm22's C); shore shift as FmFm22's (every 4th shore column, to the nearest of the other).

Usage: python3 gridstudy.py <dump dir>
"""
import glob
import os
import sys

import numpy as np

FAN_EPS = 0.5
FACE_OVER = 0.05
T0_SIZE = 64


def load(path):
    raw = open(path, "rb").read()
    r, m, sea = np.frombuffer(raw[:12], "<i4")
    w = r + 2 * m
    h = np.frombuffer(raw[12:], "<i2").astype(np.float64).reshape(w, w)
    return int(r), int(m), int(sea), h


def surface(h, m, r, sea, cell, refine=None):
    """The mesh over the region's columns (r x r): corners every `cell` from the dump's origin (x0 - m, a multiple of 64), each
    cell two or four triangles. refine (a boolean grid, cells of `cell`): those cells drawn from cells half as big (recursively
    by refine[cell // 2] when given)."""
    out = np.empty((r, r))
    fans = cells = 0
    sea_face = sea + FACE_OVER
    for ci in range(m // cell, (m + r) // cell):
        for cj in range(m // cell, (m + r) // cell):
            X, Z = ci * cell, cj * cell
            f, c = cell_surface(h, X, Z, cell, sea_face, refine)
            out[X - m:X + cell - m, Z - m:Z + cell - m] = f
            fans += c[0]
            cells += c[1]
    return out, fans, cells


def cell_surface(h, X, Z, cell, sea_face, refine):
    if refine is not None and refine.get(cell) is not None:
        # (refine[cell]: cells of `cell` from the dump's origin, True: drawn as four of half the size)
        if refine[cell][X // cell, Z // cell]:
            sub = cell // 2
            out = np.empty((cell, cell))
            fans = cells = 0
            for di in (0, 1):
                for dj in (0, 1):
                    f, c = cell_surface(h, X + di * sub, Z + dj * sub, sub, sea_face, refine)
                    out[di * sub:(di + 1) * sub, dj * sub:(dj + 1) * sub] = f
                    fans += c[0]
                    cells += c[1]
            return out, (fans, cells)
    a, b, d, e = h[X, Z] + 1, h[X + cell, Z] + 1, h[X, Z + cell] + 1, h[X + cell, Z + cell] + 1
    k = np.arange(cell)
    u = ((k + 0.5) / cell)[:, None] * np.ones((1, cell))
    v = np.ones((cell, 1)) * ((k + 0.5) / cell)[None, :]
    fan = False
    if cell >= 2:
        mm = h[X + cell // 2, Z + cell // 2] + 1
        under = all(p < sea_face for p in (a, b, d, e, mm))
        fan = not under and abs(mm - (a + b + d + e) / 4) > FAN_EPS * cell / 8.0
    if fan:
        s = np.where((v <= u) & (u + v <= 1), a + (b - a) * (u - v) + (mm - a) * 2 * v,
            np.where(v <= u, b + (e - b) * (u + v - 1) + (mm - b) * 2 * (1 - u),
            np.where(u + v > 1, e + (d - e) * (v - u) + (mm - e) * 2 * (1 - v),
            d + (a - d) * (1 - u - v) + (mm - d) * 2 * u)))
    else:
        s = np.where(v >= u, a + u * (e - d) + v * (d - a), a + u * (b - a) + v * (e - b))
    return s - 1, (1 if fan else 0, 1)


def shore(land):
    s = np.zeros_like(land)
    s[1:, :] |= land[1:, :] != land[:-1, :]
    s[:-1, :] |= land[:-1, :] != land[1:, :]
    s[:, 1:] |= land[:, 1:] != land[:, :-1]
    s[:, :-1] |= land[:, :-1] != land[:, 1:]
    return np.argwhere(s)


def nearest(p, q):
    if len(p) == 0:
        return np.zeros(0)
    if len(q) == 0:
        return np.full(len(p), float(T0_SIZE))
    out = np.empty(len(p))
    for i in range(0, len(p), 512):
        d = np.sqrt(((p[i:i + 512, None, :] - q[None, :, :]) ** 2).sum(-1)).min(1)
        out[i:i + 512] = np.minimum(d, T0_SIZE)
    return out


def measure(h, m, r, sea, mesh):
    real = h[m:m + r, m:m + r]
    real_land = real >= sea
    drawn_land = ~(mesh + 1 < sea + FACE_OVER)
    err = (mesh - real)[real_land | drawn_land]
    sl = slope(h, m, r)[real_land | drawn_land]
    rs, ds = shore(real_land), shore(drawn_land)
    shift = np.concatenate([nearest(ds[::4], rs), nearest(rs[::4], ds)])
    return err, err[sl > 8], shift


def slope(h, m, r):
    c = h[m:m + r, m:m + r]
    s = np.zeros_like(c)
    for dx, dz in ((8, 0), (-8, 0), (0, 8), (0, -8)):
        s = np.maximum(s, np.abs(h[m + dx:m + dx + r, m + dz:m + dz + r] - c))
    return s


def cell_err(h, m, r, sea, mesh, cell, test):
    """Per cell of `cell` over the region: the largest |mesh - ground| at the test points ('all': every column; 'half': the
    corners and middles of cells half as big, what the server would sample to decide)."""
    n = r // cell
    real = h[m:m + r, m:m + r]
    d = np.abs(mesh - real)
    if test == "all":
        return d.reshape(n, cell, n, cell).max(axis=(1, 3))
    # (the half cells' corners (multiples of cell / 2) and middles (cell / 4 off those), not the cell's own corner)
    sub = cell // 2
    q = max(1, sub // 2)
    pts = [(i, j) for i in range(0, cell, sub) for j in range(0, cell, sub) if i or j]
    pts += [(i + q, j + q) for i in range(0, cell, sub) for j in range(0, cell, sub)]
    out = np.zeros((n, n))
    for oi, oj in pts:
        out = np.maximum(out, d[oi::cell, oj::cell][:n, :n])
    return out


def pct(v, p):
    return float(np.percentile(np.abs(v), p)) if len(v) else float("nan")


def main():
    files = sorted(glob.glob(os.path.join(sys.argv[1], "*.bin")))
    data = [(os.path.basename(f).split("_")[0], *load(f)) for f in files]
    kinds = [k for k in ("lowflat", "desert", "river", "ridge") if any(d[0] == k for d in data)]
    print("regions", len(data), {k: sum(1 for d in data if d[0] == k) for k in kinds})
    rows = {}
    for cell in (2, 4, 8, 16, 32, 64):
        for kind, r, m, sea, h in data:
            mesh, fans, cells = surface(h, m, r, sea, cell)
            e, es, sh = measure(h, m, r, sea, mesh)
            g = rows.setdefault((kind, cell), [[], [], [], 0, 0])
            g[0].append(e)
            g[1].append(es)
            g[2].append(sh)
            g[3] += fans
            g[4] += cells
    print("\n# uniform cells: p95|err| all / slope>8 (n), shore shift median / p95, four-triangle cells")
    for cell in (2, 4, 8, 16, 32, 64):
        for kind in kinds:
            g = rows[(kind, cell)]
            e, es, sh = np.concatenate(g[0]), np.concatenate(g[1]), np.concatenate(g[2])
            print(f"cell {cell:2d} {kind:8s} p95 {pct(e, 95):5.1f}  steep {pct(es, 95):5.1f} (n {len(es):6d})  shore {np.median(sh):4.1f} / {np.percentile(sh, 95):4.1f}  fans {100 * g[3] / g[4]:4.1f}%")
    # adaptive, one level: 8-block cells over T split to 4 only (the cost of deciding: the 4-block grid's samples)
    print("\n# adaptive 8 -> 4 only (one level)")
    for test in ("half", "all"):
        for T in (2.0,):
            res = {}
            for kind, r, m, sea, h in data:
                base, _, _ = surface(h, m, r, sea, 8)
                ref8 = cell_err(h, m, r, sea, base, 8, test) > T
                refine = {8: np.zeros(((r + 2 * m) // 8, (r + 2 * m) // 8), bool)}
                refine[8][m // 8:(m + r) // 8, m // 8:(m + r) // 8] = ref8
                fin, _, _ = surface(h, m, r, sea, 8, refine)
                e, es, sh = measure(h, m, r, sea, fin)
                g = res.setdefault(kind, [[], [], [], 0, 0])
                g[0].append(e)
                g[1].append(es)
                g[2].append(sh)
                g[3] += ref8.size
                g[4] += ref8.sum()
            for kind in kinds:
                g = res[kind]
                e, es, sh = np.concatenate(g[0]), np.concatenate(g[1]), np.concatenate(g[2])
                print(f"{test:4s} T {T:.0f} {kind:8s} p95 {pct(e, 95):5.1f}  steep {pct(es, 95):5.1f}  shore {np.median(sh):4.1f} / {np.percentile(sh, 95):4.1f}  8-cells split {100 * g[4] / g[3]:5.1f}%  samples x{(2 * g[3] + 6 * g[4]) / (2 * g[3]):.2f} of uniform 8")
    # adaptive: 8-block cells, refined to 4 where off by more than T at the test points, those to 2 the same way
    print("\n# adaptive from 8: cells over T at the test points split to 4, those again to 2 (test 'half': the server samples the half cells' corners and middles to decide; 'all': every column known, as L0/DH)")
    for test in ("half", "all"):
        for T in (1.0, 2.0, 3.0):
            res = {}
            for kind, r, m, sea, h in data:
                base, _, _ = surface(h, m, r, sea, 8)
                ref8 = cell_err(h, m, r, sea, base, 8, test) > T
                refine = {8: np.zeros(((r + 2 * m) // 8, (r + 2 * m) // 8), bool)}
                refine[8][m // 8:(m + r) // 8, m // 8:(m + r) // 8] = ref8
                mid, _, _ = surface(h, m, r, sea, 8, refine)
                ref4 = (cell_err(h, m, r, sea, mid, 4, test) > T) & np.repeat(np.repeat(ref8, 2, 0), 2, 1)
                refine[4] = np.zeros(((r + 2 * m) // 4, (r + 2 * m) // 4), bool)
                refine[4][m // 4:(m + r) // 4, m // 4:(m + r) // 4] = ref4
                fin, fans, cells = surface(h, m, r, sea, 8, refine)
                e, es, sh = measure(h, m, r, sea, fin)
                n8 = ref8.size
                # samples: a cell of 8 has a corner and a middle (2); split once: 3 cells' worth more of 4 (each 2) = +6 net of
                # the shared; counted plainly as sample points: 8-cell 2, a split 8 -> 4 adds 3 corners + 4 middles - 1 = 6, a 4 -> 2 adds 6 more
                pts = 2 * n8 + 6 * ref8.sum() + 6 * ref4.sum()
                g = res.setdefault(kind, [[], [], [], 0, 0, 0, 0])
                g[0].append(e)
                g[1].append(es)
                g[2].append(sh)
                g[3] += n8
                g[4] += ref8.sum()
                g[5] += ref4.sum()
                g[6] += pts
            for kind in kinds:
                g = res[kind]
                e, es, sh = np.concatenate(g[0]), np.concatenate(g[1]), np.concatenate(g[2])
                print(f"{test:4s} T {T:.0f} {kind:8s} p95 {pct(e, 95):5.1f}  steep {pct(es, 95):5.1f}  shore {np.median(sh):4.1f} / {np.percentile(sh, 95):4.1f}  8-cells split {100 * g[4] / g[3]:5.1f}%  4-cells split {100 * g[5] / (4 * g[3]):5.1f}%  samples x{g[6] / (2 * g[3]):.2f} of uniform 8 (uniform 4 x4, 2 x16)")


if __name__ == "__main__" and not os.environ.get("PROTO"):
    main()


# ---- FM2-1b prototype rule (DhGroundSplit, card §3h): one level 8 -> 4, edge middles where either cell is split, a cell not
# split with edge middles drawn as a fan about its middle over its boundary
def split_flags(h, m, r, sea, cell, T, shore, test):
    """Split flags over the dump's cells (W/cell squared): 'half' the sub-cells' corners and middles off by more than T (what
    DhGroundSplit.split does), 'all' any column; shore: land and sea both among corners, middle, edge middles, sub-middles."""
    W = h.shape[0]
    n = W // cell
    flags = np.zeros((n, n), bool)
    sea_face = sea + FACE_OVER
    for ci in range(n - 1):
        for cj in range(n - 1):
            X, Z = ci * cell, cj * cell
            plain, _ = cell_surface(h, X, Z, cell, sea_face, None)
            real = h[X:X + cell, Z:Z + cell]
            if test == "all":
                off = np.abs(plain - real).max()
            else:
                q = cell // 4
                pts = [(u, v) for u in range(0, 4) for v in range(0, 4) if (u % 2 == v % 2) and (u or v)]
                off = max(abs(plain[u * q, v * q] - real[u * q, v * q]) for u, v in pts)
            s = off > T
            if shore and not s:
                q = cell // 4
                vals = [h[X + u * q, Z + v * q] for u in range(5) for v in range(5) if (u % 2 == v % 2)]
                s = min(vals) < sea <= max(vals)
            flags[ci, cj] = s
    return flags


def fan_loop(h, X, Z, cell, mask):
    q = cell // 4
    at = [(0, 0), (2, 0), (4, 0), (4, 2), (4, 4), (2, 4), (0, 4), (0, 2)]
    bit = [0, 1, 0, 2, 0, 4, 0, 8]
    loop = [p for p, b in zip(at, bit) if b == 0 or mask & b]
    k = np.arange(cell)
    U = ((k + 0.5) / q)[:, None] * np.ones((1, cell))
    V = np.ones((cell, 1)) * ((k + 0.5) / q)[None, :]
    out = np.full((cell, cell), np.nan)
    hv = lambda p: h[X + p[0] * q, Z + p[1] * q] + 1
    c = (2, 2)
    hc = hv(c)
    for i in range(len(loop)):
        p1, p2 = loop[i], loop[(i + 1) % len(loop)]
        # barycentric in (centre, p1, p2)
        x1, y1, x2, y2 = p1[0] - 2, p1[1] - 2, p2[0] - 2, p2[1] - 2
        det = x1 * y2 - x2 * y1
        du, dv = U - 2, V - 2
        l1 = (du * y2 - dv * x2) / det
        l2 = (x1 * dv - y1 * du) / det
        l0 = 1 - l1 - l2
        inside = (l0 >= -1e-9) & (l1 >= -1e-9) & (l2 >= -1e-9) & np.isnan(out)
        out = np.where(inside, l0 * hc + l1 * hv(p1) + l2 * hv(p2), out)
    return out - 1


def proto_surface(h, m, r, sea, cell, flags):
    out = np.empty((r, r))
    sea_face = sea + FACE_OVER
    refine = {cell: flags}
    for ci in range(m // cell, (m + r) // cell):
        for cj in range(m // cell, (m + r) // cell):
            X, Z = ci * cell, cj * cell
            if flags[ci, cj]:
                f, _ = cell_surface(h, X, Z, cell, sea_face, refine)
            else:
                mask = (1 if flags[ci, cj - 1] else 0) | (2 if flags[ci + 1, cj] else 0) | (4 if flags[ci, cj + 1] else 0) | (8 if flags[ci - 1, cj] else 0)
                f = fan_loop(h, X, Z, cell, mask) if mask else cell_surface(h, X, Z, cell, sea_face, None)[0]
            out[X - m:X + cell - m, Z - m:Z + cell - m] = f
    return out


def proto_main(dump):
    files = sorted(glob.glob(os.path.join(dump, "*.bin")))
    data = [(os.path.basename(f).split("_")[0], *load(f)) for f in files]
    kinds = [k for k in ("lowflat", "desert", "river", "ridge") if any(d[0] == k for d in data)]
    print("# prototype DhGroundSplit rule, one level 8 -> 4, T 2 (stitched: edge middles, fans on unsplit neighbours)")
    for test in ("half", "all"):
        for shore in (False, True):
            res = {}
            for kind, r, m, sea, h in data:
                flags = split_flags(h, m, r, sea, 8, 2.0, shore, test)
                mesh = proto_surface(h, m, r, sea, 8, flags)
                e, es, sh = measure(h, m, r, sea, mesh)
                inner = flags[m // 8:(m + r) // 8, m // 8:(m + r) // 8]
                g = res.setdefault(kind, [[], [], [], 0, 0])
                g[0].append(e); g[1].append(es); g[2].append(sh); g[3] += inner.size; g[4] += inner.sum()
            for kind in kinds:
                g = res[kind]
                e, es, sh = np.concatenate(g[0]), np.concatenate(g[1]), np.concatenate(g[2])
                print(f"{test:4s} shore {int(shore)} {kind:8s} p95 {pct(e, 95):4.1f} ({pct(e, 95) / 192 * 1080 / np.radians(70):4.1f} px @192)  steep {pct(es, 95):4.1f}  shore {np.median(sh):4.1f} / {np.percentile(sh, 95):4.1f} ({np.percentile(sh, 95) / 192 * 1080 / np.radians(70):4.0f} px)  split {100 * g[4] / g[3]:4.1f}%  samples x{(2 * g[3] + 6 * g[4]) / (2 * g[3]):.2f}")


if __name__ == "__main__" and os.environ.get("PROTO"):
    proto_main(sys.argv[1])
