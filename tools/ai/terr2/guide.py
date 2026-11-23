#!/usr/bin/env python3
"""Guide map for the hybrid prototype: only the big picture (coast, mountain belts, passes, wind, trunk rivers).
The game's own noise adds every detail on top (GuideBench.java). Writes guide.bin on a 16-block grid."""
import heapq, math, struct, sys
import numpy as np
from scipy import ndimage
from scipy.spatial import cKDTree

SEED = int(sys.argv[1]) if len(sys.argv) > 1 else 12345
OUT = sys.argv[2] if len(sys.argv) > 2 else 'guide.bin'
rng = np.random.default_rng(SEED)
poly = [tuple(map(float, p.split(','))) for p in open(f'poly{SEED}.txt').read().strip().strip(';').split(';')]
PX = np.array([p[0] for p in poly]); PZ = np.array([p[1] for p in poly])
X0, Z0 = PX.min() - 1500, PZ.min() - 1500
C = 32.0                                              # coarse cell for the big picture
NX, NZ = int((PX.max() + 1500 - X0) / C), int((PZ.max() + 1500 - Z0) / C)
GX, GZ = np.meshgrid(X0 + (np.arange(NX) + 0.5) * C, Z0 + (np.arange(NZ) + 0.5) * C)

def signed_distance(gx, gz):
    d = np.full(gx.shape, 1e18); inside = np.zeros(gx.shape, bool); n = len(PX)
    for i in range(n):
        ax, az, bx, bz = PX[i], PZ[i], PX[(i + 1) % n], PZ[(i + 1) % n]
        dx, dz = bx - ax, bz - az
        t = np.clip(((gx - ax) * dx + (gz - az) * dz) / (dx * dx + dz * dz), 0, 1)
        d = np.minimum(d, np.hypot(gx - ax - t * dx, gz - az - t * dz))
        inside ^= ((az > gz) != (bz > gz)) & (gx < (bx - ax) * (gz - az) / (bz - az + 1e-12) + ax)
    return np.where(inside, -d, d)
SD = signed_distance(GX, GZ)
def octave(cell_m, shape=(NZ, NX), cell=C):
    n = rng.standard_normal((int(shape[0] * cell / cell_m) + 4, int(shape[1] * cell / cell_m) + 4))
    return ndimage.zoom(n, cell_m / cell, order=3)[:shape[0], :shape[1]]
def fbm(base_m, octaves, gain=0.5):
    s, a, tot = np.zeros((NZ, NX)), 1.0, 0.0
    for o in range(octaves):
        s += a * octave(base_m / 2 ** o); tot += a; a *= gain
    return s / tot
def warp(field, amp_m, base_m):
    wx, wz = fbm(base_m, 3), fbm(base_m, 3)
    jj, ii = np.meshgrid(np.arange(NX), np.arange(NZ))
    return ndimage.map_coordinates(field, [ii + wz * amp_m / C, jj + wx * amp_m / C], order=1, mode='nearest')
def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1); return t * t * (3 - 2 * t)
def pdist(pts): return cKDTree(pts).query(np.stack([GX.ravel(), GZ.ravel()], 1))[0].reshape(GX.shape)

# ---------------- coast (the game's continentalness noise roughens it further)
L = (-SD - 2900) / 2600.0 + 0.5 * warp(fbm(7000, 5, 0.55), 1800, 5000) / 0.25 * 0.25
c0 = np.array([GX[L > 0].mean(), GZ[L > 0].mean()])
theta_a = math.pi + rng.uniform(-0.6, 0.6)                    # active margin faces the westerlies
ua = np.array([math.cos(theta_a), math.sin(theta_a)]); perp = np.array([-ua[1], ua[0]])
s_side = np.cos(np.arctan2(GZ - c0[1], GX - c0[0]) - theta_a)
R0 = np.percentile(np.hypot(GX - c0[0], GZ - c0[1])[L > 0], 95)
for sign, amt, wid in ((+1, 1.25, 1700), (-1, -1.6, 1000)):
    a = theta_a + math.pi + sign * rng.uniform(0.9, 1.4); u = np.array([math.cos(a), math.sin(a)])
    along = (GX - c0[0]) * u[0] + (GZ - c0[1]) * u[1]; across = -(GX - c0[0]) * u[1] + (GZ - c0[1]) * u[0]
    L += amt * warp(np.exp(-(across / wid) ** 2) * np.clip((along - R0 * (0.45 if amt > 0 else 0.3)) / (R0 * 0.4), 0, 1.4) * (along < R0 + 6000), 500, 2500)
# fjords: tapering, wandering inlets on the active coast (several, uneven)
land0 = L > 0; coast0 = land0 & ~ndimage.binary_erosion(land0)
cand = np.argwhere(coast0 & (s_side > 0.5) & (SD < -900)); picked = []; fj = np.zeros((NZ, NX))
for _ in range(80):
    if len(picked) >= rng.integers(5, 9) or len(cand) == 0: break
    zi, xi = cand[rng.integers(len(cand))]; p = np.array([X0 + (xi + 0.5) * C, Z0 + (zi + 0.5) * C])
    if any(np.hypot(*(p - q)) < rng.uniform(900, 2200) for q in picked): continue
    picked.append(p); d = (c0 - p) / np.linalg.norm(c0 - p); ang = math.atan2(d[1], d[0]); pts = []; q = p.copy()
    n = int(rng.uniform(1200, 4200) / 30)
    for k in range(n):
        ang += rng.normal(0, 0.09); q = q + 30 * np.array([math.cos(ang), math.sin(ang)]); pts.append((q.copy(), 1 - k / n))
        if k > 20 and rng.random() < 0.02:                                     # side arm
            b = ang + rng.choice([-1, 1]) * rng.uniform(0.6, 1.1); qq = q.copy()
            for kk in range(int(rng.uniform(15, 40))):
                b += rng.normal(0, 0.1); qq = qq + 30 * np.array([math.cos(b), math.sin(b)]); pts.append((qq.copy(), 0.5 * (1 - k / n)))
    P = np.array([p_ for p_, _ in pts]); T = np.array([t_ for _, t_ in pts])
    dist, idx = cKDTree(P).query(np.stack([GX.ravel(), GZ.ravel()], 1)); dist = dist.reshape(GX.shape)
    w = (60 + 180 * T[idx.reshape(GX.shape)]) * (0.8 + 0.4 * rng.random())
    fj = np.maximum(fj, 1 - smoothstep(0.6, 1.0, dist / w))
L = np.where(fj > 0.5, np.minimum(L, -0.4), L)
land = (L > 0) & (SD < -400)
lab, n = ndimage.label(land); sz = ndimage.sum(land, lab, range(1, n + 1))
keep = np.zeros(n + 1, bool); keep[1:] = sz * C * C / 1e6 >= 0.1; land = keep[lab]
# a scatter of islands off the active coast (clustered, uneven sizes)
isl = warp(fbm(1400, 5, 0.6), 400, 1500)
seaw = ndimage.distance_transform_edt(~land) * C
land |= (isl > np.percentile(isl, 93)) & (seaw > 500) & (seaw < 3500) & (s_side > 0.2) & (SD < -450)
dc = ndimage.distance_transform_edt(land) * C - ndimage.distance_transform_edt(~land) * C   # + inland, - at sea
dc = np.where(fj > 0.25, np.minimum(dc, -1400 * smoothstep(0.25, 0.7, fj)), dc)     # fjords stay open water: the game noise must not fill them

# ---------------- mountains (erosion low), passes, hills; the game makes the actual peaks
ridgy = 0.5 + 0.5 * warp(fbm(2500, 4), 600, 3000) / 0.3
coastal = smoothstep(0.3, 0.7, s_side) * np.exp(-((dc - 1800) / (900 * (0.8 + 0.4 * ridgy))) ** 2)
t = np.linspace(-0.9, 0.9, 300); off = rng.uniform(-0.25, 0.25)
belt = c0 + np.outer(t * R0 * 0.95, ua) + np.outer((off + 0.12 * np.sin(t * 3 + rng.uniform(0, 6))) * R0 * np.ones_like(t), perp)
d_belt = warp(pdist(belt), 700, 3000)
along = ((GX - c0[0]) * ua[0] + (GZ - c0[1]) * ua[1]) / R0
passm = np.ones((NZ, NX))
for pt in (rng.uniform(-0.45, -0.15), rng.uniform(0.1, 0.4)):
    passm *= 1 - 0.85 * np.exp(-((along - pt) / 0.045) ** 2)
main = np.exp(-(d_belt / (1500 * (0.7 + 0.6 * ridgy))) ** 2) * passm * smoothstep(-0.95, -0.6, along) * (1 - smoothstep(0.55, 0.85, along))
massif = np.clip(warp(fbm(3000, 4), 500, 2000) - 0.55, 0, None) * 2.5 * (np.abs(along) < 0.5) * (d_belt > 3500)   # a few uneven hill massifs
mount = np.clip(np.maximum(np.maximum(main, coastal), massif), 0, 1)
ero = 0.38 - 1.3 * mount + 0.12 * fbm(4000, 3) * (1 - mount)   # 0.38 plains .. -0.92 in the range cores
mountd = mount
# ---------------- wind and climate biases (westerlies -> wet windward, dry lee)
relief = 150 * main + 95 * coastal
lee = np.zeros_like(relief)
for sft in range(1, int(9000 / C), 3): lee[:, sft:] = np.maximum(lee[:, sft:], relief[:, :-sft])
shadow = np.clip((lee - relief) / 120, 0, 1)
lat = (GZ - GZ[land].min()) / (np.ptp(GZ[land]) + 1)
tbias = -0.22 + 0.45 * lat
vbias = -0.18 + 0.28 * smoothstep(5, 60, relief) - 0.32 * shadow + 0.08 * np.exp(-np.clip(dc, 0, None) / 3000)
dry = smoothstep(-0.22, -0.38, vbias)                          # dry ground stays temperate: plains / steppe, not savanna (user 11-23)
tbias = tbias * (1 - dry) + np.minimum(tbias, -0.12) * dry

# ---------------- an inland plateau in the lee (Deccan / Iberian Meseta like): lifted ground with an escarpment, so rivers run high
pl_core = warp(((shadow > 0.25) & (dc > 2600)).astype(float), 900, 4000)
pl_core = ndimage.gaussian_filter(pl_core, 6)
plateau = smoothstep(0.35, 0.6, pl_core + 0.15 * fbm(2500, 3)) * (1 - mount)
LIFT = 34 * plateau                                         # blocks
# ---------------- trunk rivers on a guide elevation (tilt to the passive coast + mountains), widths from catchment
proj = ((GX - c0[0]) * ua[0] + (GZ - c0[1]) * ua[1]) / R0
gel = 4 + 30 * smoothstep(-1.0, 0.9, proj) + 150 * mount + 6 * (1 - np.exp(-np.clip(dc, 0, None) / 1500)) + 3 * fbm(1200, 4) + LIFT
DIRS = [(-1, 0), (1, 0), (0, -1), (0, 1), (-1, -1), (-1, 1), (1, -1), (1, 1)]
N = NX * NZ; down = np.full(N, -1, np.int64); hv = gel.ravel(); lv = land.ravel(); vis = ~lv.copy(); heap = []
for i in np.nonzero(lv)[0]:
    zz, xx = divmod(i, NX)
    for dz, dx in DIRS:
        z2, x2 = zz + dz, xx + dx
        if 0 <= z2 < NZ and 0 <= x2 < NX and not lv[z2 * NX + x2]:
            heapq.heappush(heap, (hv[i], i)); vis[i] = True; down[i] = z2 * NX + x2; break
order = []
while heap:
    e, i = heapq.heappop(heap); order.append(i); zz, xx = divmod(i, NX)
    for dz, dx in DIRS:
        z2, x2 = zz + dz, xx + dx
        if 0 <= z2 < NZ and 0 <= x2 < NX:
            j = z2 * NX + x2
            if not vis[j]: vis[j] = True; down[j] = i; heapq.heappush(heap, (max(hv[j], e + 1e-3), j))
rain = (1 + 1.4 * smoothstep(5, 60, relief) - 0.7 * shadow).ravel() * (C * C / 1e6)
acc = rain.copy()
for i in reversed(order):
    j = down[i]
    if j >= 0 and lv[j]: acc[j] += acc[i]
A_MIN = 10.0                                                 # km2: main rivers and a few big tributaries only (user 11-23)
riv = lv & (acc >= A_MIN) & (gel.ravel() < 140)              # from the uplands down to the sea
import os, json
RC = np.nonzero(riv)[0]
LEVELS = os.path.exists('rivt.bin')
if not LEVELS:                                               # stage 1: the generator samples the ground along the rivers
    with open('rivcells.bin', 'wb') as f:
        f.write(struct.pack('>i', len(RC)))
        for c in RC: f.write(struct.pack('>ff', X0 + (c % NX + 0.5) * C, Z0 + (c // NX + 0.5) * C))
    Wc = np.zeros(N)
else:                                                        # stage 2: water level per river cell, never rising downstream
    T = np.frombuffer(open('rivt.bin', 'rb').read(), '>i2').astype(float)
    Tc = np.full(N, 1e9)
    # ground along the river, smoothed: the 30th percentile within 400 m, so one noise dip does not drop the whole river to the sea
    rxy = np.stack([X0 + (RC % NX + 0.5) * C, Z0 + (RC // NX + 0.5) * C], 1); kt = cKDTree(rxy)
    Tc[RC] = [np.percentile(T[nb], 30) for nb in kt.query_ball_point(rxy, 400)]
    Wc = np.zeros(N); Win = np.full(N, 1e9)
    for i in reversed(order):
        if not riv[i]: continue
        Wc[i] = max(63.0, math.floor(min(Tc[i] - 2, Win[i])))
        j = down[i]
        if j >= 0 and riv[j]: Win[j] = min(Win[j], Wc[i])
    # profile of the longest river: from its mouth up the biggest branch
    heads = [i for i in RC if kids[i] == 0] if 'kids' in dir() else []
    hasup = set(down[i] for i in RC if down[i] >= 0)
    heads = [i for i in RC if i not in hasup]
    h0 = max(heads, key=lambda i: Wc[i])                    # the river that starts highest
    path = [h0]
    while down[path[-1]] >= 0 and riv[down[path[-1]]]: path.append(down[path[-1]])
    Tc_raw = np.full(N, np.nan); Tc_raw[RC] = T
    prof = [dict(x=float(X0 + (c % NX + 0.5) * C), z=float(Z0 + (c // NX + 0.5) * C), t=float(Tc_raw[c]), w=float(Wc[c]), a=float(acc[c])) for c in path]
    json.dump(prof, open('profile.json', 'w'))
    print(f'levels: river cells {len(RC)}, water level range {Wc[RC].min():.0f}..{Wc[RC].max():.0f}; highest river {len(path)*C/1000:.1f} km long, from y{int(Wc[path[0]])} to y{int(Wc[path[-1]])}; rivers above y70: {(Wc[RC] > 70).mean()*100:.0f}% of river cells')
kids = np.zeros(N, int)
for i in np.nonzero(riv)[0]:
    if down[i] >= 0 and riv[down[i]]: kids[down[i]] += 1
pts, wid, pw = [], [], []
wx_, wz_ = fbm(1500, 2), fbm(1500, 2)                       # meander warp field: long, gentle bends
for i in np.nonzero(riv & (kids != 1))[0]:
    chain = [i]; j = down[i]
    while j >= 0 and riv[j]:
        chain.append(j)
        if kids[j] != 1: break
        j = down[j]
    else:
        if j >= 0: chain.append(j)
    P = np.array([[X0 + (c % NX + 0.5) * C, Z0 + (c // NX + 0.5) * C] for c in chain], float)
    if len(P) >= 5:
        k = 7; pad = np.vstack([np.repeat(P[:1], 3, 0), P, np.repeat(P[-1:], 3, 0)])
        raw0, raw1 = P[0].copy(), P[-1].copy()
        P = np.stack([np.convolve(pad[:, 0], np.ones(k) / k, 'valid'), np.convolve(pad[:, 1], np.ones(k) / k, 'valid')], 1)
        P[0], P[-1] = raw0, raw1                                   # ends pinned: reaches meet exactly at confluences
    for a_, b_, ca, cb in zip(P[:-1], P[1:], chain[:-1], chain[1:]):
        seg = np.linspace(0, 1, max(2, int(np.hypot(*(b_ - a_)) / 4)))
        for s in seg:
            q = a_ + (b_ - a_) * s
            gi, gj = int((q[1] - Z0) / C), int((q[0] - X0) / C)
            if 0 <= gi < NZ and 0 <= gj < NX:
                aa = acc[ca]; w = 6 + 3.2 * math.sqrt(aa)
                pts.append(q); wid.append(w); pw.append(Wc[ca])
pts = np.array(pts); wid = np.array(wid); pw = np.array(pw)
# meanders: offset from smooth fields sampled continuously (a per-cell lookup jumped at cell edges and broke the river into dashes)
fi = (pts[:, 1] - Z0) / C - 0.5; fj = (pts[:, 0] - X0) / C - 0.5
mc = lambda a: ndimage.map_coordinates(a, [fi, fj], order=1, mode='nearest')
amp = 70 * (1 - smoothstep(30, 60, mc(gel)))                 # by position only: rivers meeting at a point bend together
pts = pts + (amp / 0.3)[:, None] * np.stack([mc(wx_), mc(wz_)], 1)
# re-densify after the warp: no two neighbours on a reach more than 4 blocks apart
P2, W2, L2 = [pts[0]], [wid[0]], [pw[0]]
for k in range(1, len(pts)):
    gk = float(np.hypot(*(pts[k] - pts[k - 1])))
    if 4 < gk < 80:
        for t in np.linspace(0, 1, int(gk // 4) + 2)[1:-1]:
            P2.append(pts[k - 1] + (pts[k] - pts[k - 1]) * t); W2.append(wid[k]); L2.append(max(pw[k], pw[k - 1]) if t < 0.5 else pw[k])
    P2.append(pts[k]); W2.append(wid[k]); L2.append(pw[k])
pts, wid, pw = np.array(P2), np.array(W2), np.array(L2)
# folding check: the bent course must not turn back on itself (heading change per 4 blocks)
seg = np.diff(pts, axis=0); hd = np.arctan2(seg[:, 1], seg[:, 0]); dh = np.abs((np.diff(hd) + np.pi) % (2 * np.pi) - np.pi)
sl = np.hypot(*seg.T); ok = (sl[:-1] < 8) & (sl[1:] < 8) & (sl[:-1] > 1) & (sl[1:] > 1)
print('sharpest turn within a reach (deg per step): p99', round(float(np.degrees(np.percentile(dh[ok], 99))), 1), 'max', round(float(np.degrees(dh[ok].max())), 1))
gap = np.hypot(*np.diff(pts, axis=0).T); print('river point spacing p99', round(float(np.percentile(gap, 99)), 1), 'max within chains (<20)', round(float(gap[gap < 20].max()), 1))
print(f'grid {NX}x{NZ}; land {land.sum()*C*C/1e6:.0f} km2; river points {len(pts)}; widest {wid.max():.0f}')

# ---------------- write on a 16-block grid
F = 16.0; FX, FZ = NX * 2, NZ * 2
fx, fz = np.meshgrid(X0 + (np.arange(FX) + 0.5) * F, Z0 + (np.arange(FZ) + 0.5) * F)
up = lambda a: ndimage.zoom(a, 2, order=1)[:FZ, :FX].astype(np.float32)
rd, ri = cKDTree(pts).query(np.stack([fx.ravel(), fz.ravel()], 1))
dc_out = dc + 2500 * mountd * (dc > 300)   # ranges sit far 'inland' in continentalness: higher peaks
with open(OUT, 'wb') as f:
    f.write(struct.pack('>ffiif', X0, Z0, FX, FZ, F))
    for arr in (up(dc_out), up(ero), rd.reshape(FZ, FX).astype(np.float32), wid[ri].reshape(FZ, FX).astype(np.float32), up(vbias), up(tbias), pw[ri].reshape(FZ, FX).astype(np.float32), up(LIFT)):
        f.write(arr.astype('>f4').tobytes())
print('wrote', OUT, FX, FZ)
with open('rivpts.bin', 'wb') as f:                            # exact river course: a point every 4 blocks with width and water level
    f.write(struct.pack('>i', len(pts)))
    for q, w_, l_ in zip(pts, wid, pw): f.write(struct.pack('>ffff', q[0], q[1], w_, l_))
print('river points', len(pts))
