#!/usr/bin/env python3
"""City v4 terrain engine: a height field the brush fits onto. Streets with a graded long profile (stairs where an alley is steep),
lots placed along curved streets with the front turned to the street, foundations that step with the ground (exposed basements
downhill, cuts and retaining walls uphill), and a final pass that blends the natural ground into everything at 1:1, or builds a
masonry wall where the drop is too big for a slope (cliff edges, quays). Preview only."""
import math, random
from city_proto2 import World, Local, N, E, S, W

SEA = 0


def vnoise(seed):
    def h(ix, iz):
        n = (ix * 374761393 + iz * 668265263 + seed * 1442695041) & 0xffffffff
        n = (n ^ (n >> 13)) * 1274126177 & 0xffffffff
        return ((n ^ (n >> 16)) & 0xffff) / 65535.0
    def f(x, z, s):
        x /= s; z /= s
        x0, z0 = math.floor(x), math.floor(z)
        tx, tz = x - x0, z - z0
        tx = tx * tx * (3 - 2 * tx); tz = tz * tz * (3 - 2 * tz)
        a, b, c, d = h(x0, z0), h(x0 + 1, z0), h(x0, z0 + 1), h(x0 + 1, z0 + 1)
        return a + (b - a) * tx + (c - a) * tz + (a - b - c + d) * tx * tz
    return f


class Terrain:
    def __init__(self, x0, z0, x1, z1, fn):
        self.x0, self.z0, self.x1, self.z1 = x0, z0, x1, z1
        self.h = {}
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1): self.h[(x, z)] = int(round(fn(x, z)))
        self.orig = dict(self.h)
        self.fixed = {}          # cell -> ground level a structure needs next to it (smoothing source)
        self.taken = set()       # cells a structure occupies (no other lot, no smoothing)
        self.surface = {}        # cell -> top block override (paving, sand, ...)

    def inside(self, x, z):
        return self.x0 <= x <= self.x1 and self.z0 <= z <= self.z1

    def g(self, x, z):
        x = min(max(x, self.x0), self.x1); z = min(max(z, self.z0), self.z1)
        return self.h[(x, z)]

    def water(self, x, z):
        return self.g(x, z) < SEA


# ---- streets

def spline(pts, step=1.0):
    """Catmull-Rom through the control points, resampled every step blocks: [(x, z, dx, dz)]."""
    P = [pts[0]] + pts + [pts[-1]]
    raw = []
    for i in range(1, len(P) - 2):
        p0, p1, p2, p3 = P[i - 1], P[i], P[i + 1], P[i + 2]
        n = max(2, int(math.hypot(p2[0] - p1[0], p2[1] - p1[1]) * 2))
        for k in range(n):
            t = k / n
            t2, t3 = t * t, t * t * t
            x = 0.5 * (2 * p1[0] + (-p0[0] + p2[0]) * t + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2 + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3)
            z = 0.5 * (2 * p1[1] + (-p0[1] + p2[1]) * t + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2 + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3)
            raw.append((x, z))
    raw.append(pts[-1])
    out, acc = [raw[0]], 0.0
    for a, b in zip(raw, raw[1:]):
        d = math.hypot(b[0] - a[0], b[1] - a[1])
        acc += d
        while acc >= step:
            acc -= step
            r = 1 - acc / d if d else 1
            out.append((a[0] + (b[0] - a[0]) * r, a[1] + (b[1] - a[1]) * r))
    res = []
    for i, (x, z) in enumerate(out):
        a = out[max(0, i - 2)]; b = out[min(len(out) - 1, i + 2)]
        dx, dz = b[0] - a[0], b[1] - a[1]
        L = math.hypot(dx, dz) or 1
        res.append((x, z, dx / L, dz / L))
    return res


class Street:
    def __init__(self, path, levels, hw, sw, kind, name=''):
        self.path, self.levels, self.hw, self.sw, self.kind, self.name = path, levels, hw, sw, kind, name


def profile(T, path, grade, pin_start=None, pin_end=None, smooth=6):
    """Long profile: ground along the centreline, smoothed, then held to the grade both ways (cut and fill take the rest)."""
    g = [T.g(int(round(x)), int(round(z))) for (x, z, _, _) in path]
    g = [max(v, SEA + 1) for v in g]
    n = len(g)
    s = [sum(g[max(0, i - smooth):i + smooth + 1]) / len(g[max(0, i - smooth):i + smooth + 1]) for i in range(n)]
    if pin_start is not None: s[0] = pin_start
    if pin_end is not None: s[-1] = pin_end
    for _ in range(3):
        for i in range(1, n): s[i] = min(max(s[i], s[i - 1] - grade), s[i - 1] + grade)
        for i in range(n - 2, -1, -1): s[i] = min(max(s[i], s[i + 1] - grade), s[i + 1] + grade)
        if pin_start is not None: s[0] = pin_start
        if pin_end is not None: s[-1] = pin_end
    return [int(math.floor(v + 0.5)) for v in s]


def lay_street(Wd, T, st, rng, tram=False):
    """Paves a street: carriageway (setts), kerb, pavement; levels the cells, clears what stood above, fills below with
    masonry; steps of one block get a half slab (or a stair in a stepped alley). Marks the cells taken and fixed."""
    cells = {}
    for i, (x, z, dx, dz) in enumerate(st.path):
        nx, nz = -dz, dx
        w = st.hw + st.sw
        for k in range(-w * 2, w * 2 + 1):
            l = k / 2
            cx, cz = int(round(x + nx * l)), int(round(z + nz * l))
            if not T.inside(cx, cz): continue
            c = cells.get((cx, cz))
            if c is None or abs(l) < c[0]: cells[(cx, cz)] = (abs(l), st.levels[i], i)
    for (cx, cz), (l, lev, i) in cells.items():
        if (cx, cz) in T.taken and T.fixed.get((cx, cz), lev) != lev and abs(T.fixed[(cx, cz)] - lev) <= 1:
            lev = T.fixed[(cx, cz)]
            cells[(cx, cz)] = (l, lev, i)     # report the level actually paved
        g = T.orig[(cx, cz)]
        if st.kind == 'quay':
            blk = 'stone_bricks' if l > st.hw else rng.choice(['cobblestone', 'stone_bricks_road', 'andesite'])
        elif st.kind == 'alley':
            blk = 'bricks' if (cx + cz) % 3 else 'stone_bricks_road'
        elif st.kind == 'path':
            blk = 'gravel' if rng.random() < .7 else 'coarse_dirt'
        else:
            blk = (rng.choice(['cobblestone', 'stone_bricks_road', 'cobblestone', 'andesite']) if l < st.hw - .5 else 'stone_bricks_road') if l <= st.hw else \
                  ('smooth_stone' if l <= st.hw + 1 else 'polished_andesite')
        Wd.set(cx, lev, cz, blk)
        for y in range(lev + 1, max(lev + 1, g + 1) + 6):
            b = Wd.get(cx, y, cz)
            if b is None or b[0] in ('grass_block', 'dirt', 'stone'): Wd.set(cx, y, cz, None)
        edge = any((cx + a, cz + b) not in cells for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        for y in range(g + 1, lev):      # fill under a raised street: masonry on the outside, never bare earth
            Wd.set(cx, y, cz, ('mossy_stone_bricks' if y <= SEA + 1 else 'stone_bricks') if edge else 'dirt_fill')
        T.h[(cx, cz)] = lev
        T.taken.add((cx, cz)); T.fixed[(cx, cz)] = lev
        T.surface[(cx, cz)] = blk
    # half steps / stairs where the level rises by one between neighbours
    for (cx, cz), (l, lev, i) in cells.items():
        for (ddx, ddz, f) in ((1, 0, E), (-1, 0, W), (0, 1, S), (0, -1, N)):
            nb = cells.get((cx + ddx, cz + ddz))
            if nb and nb[1] == lev + 1 and Wd.get(cx, lev + 1, cz) is None:
                if st.kind == 'alley' or st.kind == 'stairs': Wd.set(cx, lev + 1, cz, 'stone_bricks', 'stairs', f)
                else: Wd.set(cx, lev + 1, cz, 'smooth_stone' if l > st.hw else 'stone_bricks', 'slab')
                break
    if tram:
        for i, (x, z, dx, dz) in enumerate(st.path):
            if abs(dx) > .7 or abs(dz) > .7:
                f = E if abs(dx) > abs(dz) else S
                for l in (-2, 2):
                    cx, cz = int(round(x - dz * l)), int(round(z + dx * l))
                    lev = cells.get((cx, cz), (0, st.levels[i], 0))[1]
                    if Wd.get(cx, lev + 1, cz) is None: Wd.set(cx, lev + 1, cz, 'rail', 'rail', f)
    return cells


def grow_branch(T, start, heading, length, rng, avoid, max_grade=0.34, turn=0.35):
    """An organic side street: steps forward, picking among nearby headings the one that keeps the climb low, stops at water,
    the edge or another street (which it joins)."""
    x, z = start
    ang = heading
    pts = [(x, z)]
    for k in range(length):
        best = None
        for d in (-turn, -turn / 2, 0, turn / 2, turn):
            a = ang + d
            nx, nz = x + math.cos(a) * 3, z + math.sin(a) * 3
            if not T.inside(int(nx), int(nz)) or T.water(int(nx), int(nz)): continue
            climb = abs(T.g(int(nx), int(nz)) - T.g(int(x), int(z))) / 3
            cost = climb * 3 + abs(d) * 0.8 + rng.random() * 0.15
            if best is None or cost < best[0]: best = (cost, a, nx, nz)
        if best is None: break
        _, ang, x, z = best
        pts.append((x, z))
        if k > 2 and (int(round(x)), int(round(z))) in avoid: break
    return pts


# ---- lots along streets

def cardinal(nx, nz):
    """Facing (front direction) of a lot whose outward normal from the street is (nx, nz): the front looks back at the street."""
    if abs(nx) > abs(nz): return W if nx > 0 else E
    return N if nz > 0 else S


def footprint(px, pz, facing, Wd_, D):
    """Rectangle (x0, z0, x1, z1) of a W x D building whose front edge centre is (px, pz) facing the street."""
    if facing == N: return (px - Wd_ // 2, pz, px - Wd_ // 2 + Wd_ - 1, pz + D - 1)
    if facing == S: return (px - Wd_ // 2, pz - D + 1, px - Wd_ // 2 + Wd_ - 1, pz)
    if facing == W: return (px, pz - Wd_ // 2, px + D - 1, pz - Wd_ // 2 + Wd_ - 1)
    return (px - D + 1, pz - Wd_ // 2, px, pz - Wd_ // 2 + Wd_ - 1)


def local_for(Wd, rect, facing, y0):
    x0, z0, x1, z1 = rect
    r = {N: 0, E: 1, S: 2, W: 3}[facing]
    if r == 0: return Local(Wd, x0, y0, z0, 0)
    if r == 2: return Local(Wd, x1, y0, z1, 2)
    if r == 1: return Local(Wd, x1, y0, z0, 1)
    return Local(Wd, x0, y0, z1, 3)


def free(T, rect, margin=0):
    x0, z0, x1, z1 = rect
    for x in range(x0 - margin, x1 + margin + 1):
        for z in range(z0 - margin, z1 + margin + 1):
            if not T.inside(x, z) or (x, z) in T.taken or T.water(x, z): return False
    return True


def foundation(Wd, T, rect, y0, stone='stone_bricks', basement=True):
    """Levels a footprint for a floor at y0 (plinth at y0-1): masonry down to the ground (an exposed basement with small windows
    where the drop is 4 or more), ground cut away above. Marks the cells taken and fixed."""
    x0, z0, x1, z1 = rect
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            g = T.orig[(x, z)] if (x, z) not in T.taken else T.h[(x, z)]
            edge = x in (x0, x1) or z in (z0, z1)
            for y in range(g + 1, y0 - 1):
                Wd.set(x, y, z, stone if edge else 'dirt_fill')
            if edge and basement and y0 - 1 - g >= 4 and (x + z) % 3 == 0:
                Wd.set(x, y0 - 3, z, 'glass', 'glass', N if z == z0 else S if z == z1 else W if x == x0 else E)
            for y in range(y0 - 1, max(g, y0) + 8):
                b = Wd.get(x, y, z)
                if b is not None and b[0] in ('grass_block', 'dirt', 'stone'): Wd.set(x, y, z, None)
            T.h[(x, z)] = y0 - 1
            T.taken.add((x, z)); T.fixed[(x, z)] = y0 - 1


def blend(Wd, T, radius=7, max_fill=4, max_cut=5, wall='stone_bricks', rail=True):
    """Fits the natural ground to everything built: free cells within radius of a structure are pulled to 1:1 slopes; where the
    slope would need more than max_fill of fill (a cliff, the sea) or max_cut of cut, a masonry wall stands at the structure's
    edge instead (with a railing on top of a fill wall)."""
    INF = 10 ** 9
    up, dn, dist = {}, {}, {}
    from collections import deque
    q = deque()
    for c, lev in T.fixed.items():
        up[c] = lev; dn[c] = lev; dist[c] = 0; q.append(c)
    while q:
        c = q.popleft()
        if dist[c] >= radius: continue
        for d in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1)):
            n = (c[0] + d[0], c[1] + d[1])
            if not T.inside(*n) or n in T.fixed: continue
            nu, nd = up[c] + 1, dn[c] - 1
            if n not in dist or nu < up[n] or nd > dn[n]:
                if n not in dist: dist[n] = dist[c] + 1; q.append(n)
                up[n] = min(up.get(n, INF), nu); dn[n] = max(dn.get(n, -INF), nd)
    walls = []
    for n, dd in dist.items():
        if dd == 0 or n in T.fixed: continue
        g = T.h[n]
        if g < SEA: continue                   # never fill the sea
        lo, hi = dn[n], up[n]
        if g < lo:
            if lo - g > max_fill: walls.append((n, 'fill')); continue
            T.h[n] = lo
        elif g > hi:
            if g - hi > max_cut: walls.append((n, 'cut')); continue
            T.h[n] = hi
    # walls on the structure side of cells that could not be blended
    for (n, kind) in walls:
        for d in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            m = (n[0] + d[0], n[1] + d[1])
            if m in T.fixed and dist.get(n) == 1:
                lev = T.fixed[m]
                if kind == 'fill':
                    for y in range(T.h[n] + 1, lev + 1): Wd.set(n[0], y, n[1], wall if y > SEA else 'mossy_stone_bricks')
                    if rail and Wd.get(n[0], lev + 1, n[1]) is None: Wd.set(n[0], lev + 1, n[1], 'polished_blackstone', 'wallpost' if (n[0] + n[1]) % 4 == 0 else 'fence')
                    T.h[n] = lev; T.taken.add(n)
                else:
                    for y in range(lev + 1, T.h[n] + 1): Wd.set(n[0], y, n[1], wall)
                    T.taken.add(n)


def materialize(Wd, T, rng, grass='grass_block'):
    """Writes the ground (grass, dirt, stone on steep faces, sand by the water) and the sea; only what can be seen."""
    for (x, z), g in T.h.items():
        nb = [T.g(x + 1, z), T.g(x - 1, z), T.g(x, z + 1), T.g(x, z - 1)]
        low = min(nb + [g])
        bottom = max(min(low, g - 1), SEA - 4) if g >= SEA - 4 else g
        if x in (T.x0, T.x1) or z in (T.z0, T.z1): bottom = min(bottom, SEA - 6)
        steep = g - low >= 3
        nearsea = g <= SEA + 2 and any(v < SEA for v in nb)
        for y in range(bottom, g + 1):
            if Wd.get(x, y, z) is not None: continue
            if y == g:
                blk = T.surface.get((x, z)) or ('sand' if nearsea or g < SEA else 'stone' if steep and rng.random() < .7 else grass)
            elif y >= g - 3 and not steep: blk = 'dirt'
            else: blk = rng.choice(['stone', 'stone', 'andesite', 'stone', 'tuff']) if y > SEA - 3 else 'stone'
            Wd.set(x, y, z, blk)
        if g < SEA:
            for y in range(max(g + 1, SEA - 3), SEA + 1):
                if Wd.get(x, y, z) is None: Wd.set(x, y, z, 'water')
    # fill under raised streets: earth inside, masonry wherever a face shows (street edges, the drop between stair legs)
    for (x, y, z), v in list(Wd.b.items()):
        if v[0] != 'dirt_fill': continue
        shown = any(n not in Wd.b or Wd.b[n][0] == 'water' for n in ((x + 1, y, z), (x - 1, y, z), (x, y, z + 1), (x, y, z - 1), (x, y - 1, z)))
        Wd.b[(x, y, z)] = (('mossy_stone_bricks' if y <= SEA + 1 else 'stone_bricks') if shown else 'dirt', 'cube', 0)
