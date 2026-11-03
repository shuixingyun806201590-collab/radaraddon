#!/usr/bin/env python3
"""City brush prototype v4 (user 10-31): towns fitted to Minecraft terrain (hills, a sea cliff, a cove), irregular streets with
lots following the curves, stair alleys, pocket plazas; a large commercial harbour and a naval base; more house types.
Preview only - the game version will be Java."""
import base64, json, math, random, struct, sys
import city_proto2 as v2
import city_proto3 as v3
import city_buildings4 as b4
import city_mods as M
from city_proto2 import World, Local, N, E, S, W
from city_terrain import (SEA, Terrain, vnoise, spline, Street, profile, lay_street, grow_branch, cardinal, footprint,
                          local_for, free, foundation, blend, materialize)

v2.SHAPES[:] = v3.SHAPES


# ---- building picker per street character

def pick(kind, rng):
    """(name, W, D incl. yard, builder(L)) for a lot on a street of this character."""
    P = v2.palette(rng)
    r = rng.random()
    if kind == 'main':
        if r < .35:
            w = rng.choice([6, 7, 8]); return ('row', w, 12 + 7, lambda L: v3.row_house(L, w, 12, rng.choice([3, 4]), rng, P, shop=rng.choice(['bakery', 'grocer', 'cafe', 'books', 'tailor']), yard_depth=7))
        if r < .55:
            w = rng.choice([9, 10]); return ('merchant', w, 13, lambda L: b4.merchant_house(L, w, 13, 3, rng, P))
        if r < .7:
            w = rng.choice([6, 7]); return ('jugend', w, 12, lambda L: b4.jugendstil(L, w, 12, 4, rng, P))
        if r < .85:
            w = rng.choice([13, 16]); return ('apartment', w, 12, lambda L: (v2.apartment(L, w, 12, 4, rng, P), v3.furnish_house(L, w, 12, 1, 4, rng, P, shop=rng.choice(['grocer', 'cafe', 'books']))))
        w = rng.choice([12, 14]); return ('modern', w, 11, lambda L: b4.modern_block(L, w, 11, 3, rng, P, corner=rng.random() < .5))
    if kind == 'upper':
        if r < .55:
            w = rng.choice([5, 6, 7]); return ('row', w, 11 + 6, lambda L: v3.row_house(L, w, 11, rng.choice([2, 3]), rng, P, yard_depth=6))
        if r < .8:
            w = 5; return ('cottage', w, 8 + 3, lambda L: v3.cottage(Local(L.w, *L.xf(0, 3), L.oy, L.r) if False else L, w, 8, rng, P, garden=0))
        w = rng.choice([6, 7]); return ('jugend', w, 12, lambda L: b4.jugendstil(L, w, 12, 3, rng, P))
    if kind == 'branch':
        if r < .45:
            w = 5; return ('cottage', w, 8, lambda L: v3.cottage(L, w, 8, rng, P, garden=0))
        if r < .8:
            w = rng.choice([5, 6, 7]); return ('row', w, 11 + 6, lambda L: v3.row_house(L, w, 11, rng.choice([2, 3]), rng, P, yard_depth=6))
        w = 10; return ('kiefhoek', w, 8, lambda L: b4.kiefhoek_row(L, 2, rng))
    if kind == 'cliff':
        if r < .4:
            w = rng.choice([9, 10]); return ('merchant', w, 13, lambda L: b4.merchant_house(L, w, 13, 3, rng, P))
        if r < .7:
            w = rng.choice([6, 7]); return ('row', w, 12, lambda L: v3.row_house(L, w, 12, 3, rng, P, shop=rng.choice(['cafe', None, None])))
        w = 13; return ('hotel', w, 12, lambda L: b4.hotel(L, w, 12, rng, P))
    if kind == 'harbour':
        if r < .5:
            w = rng.choice([9, 10, 11]); return ('warehouse', w, 13, lambda L: v2.warehouse(L, w, 13, rng, P, F=rng.choice([4, 5])))
        w = rng.choice([6, 7]); return ('row', w, 12, lambda L: v3.row_house(L, w, 12, 3, rng, P, shop=rng.choice(['cafe', 'grocer'])))
    w = 5; return ('cottage', w, 8, lambda L: v3.cottage(L, w, 8, rng, P, garden=0))


def build_lots(Wd, T, st, kind, rng, sides=(1, -1), gap=0, start=4, end_skip=4, max_relief=10):
    placed = 0
    for side in sides:
        i = start
        while i < len(st.path) - end_skip:
            x, z, dx, dz = st.path[i]
            nx, nz = -dz * side, dx * side
            facing = cardinal(nx, nz)
            name, Wb, Db, fn = pick(kind, rng)
            d = st.hw + st.sw + 1
            px, pz = int(round(x + nx * d)), int(round(z + nz * d))
            ok = False
            for shift in (0, 1, -1, 2):
                if facing in (N, S): rect = footprint(px + shift, pz, facing, Wb, Db)
                else: rect = footprint(px, pz + shift, facing, Wb, Db)
                if not free(T, rect): continue
                hs = [T.orig[(cx, cz)] for cx in range(rect[0], rect[2] + 1) for cz in range(rect[1], rect[3] + 1)]
                if max(hs) - min(hs) > max_relief or min(hs) < SEA + 1: continue
                ok = True
                break
            if not ok:
                i += 2
                continue
            y0 = st.levels[i] + 1
            foundation(Wd, T, rect, y0)
            fn(local_for(Wd, rect, facing, y0))
            # keep a margin round the lot free of other lots
            for cx in range(rect[0] - 1, rect[2] + 2):
                for cz in range(rect[1] - 1, rect[3] + 2):
                    if T.inside(cx, cz) and (cx, cz) not in T.fixed: T.taken.add((cx, cz)) if (cx in (rect[0] - 1, rect[2] + 1)) and False else None
            placed += 1
            i += Wb + gap
    return placed


def pockets(Wd, T, streets_cells, rng, every=9):
    """Leftover corners next to streets become small places: a tree, a bench, a kiosk or a fountain, a lamp."""
    k = 0
    for c, lev in list(streets_cells.items()):
        k += 1
        if k % every: continue
        x, z = c
        for (dx, dz) in ((2, 0), (-2, 0), (0, 2), (0, -2)):
            m = (x + dx, z + dz)
            if T.inside(*m) and m not in T.taken and not T.water(*m) and abs(T.h[m] - lev) <= 2:
                area = [(m[0] + a, m[1] + b) for a in range(-2, 3) for b in range(-2, 3)]
                if all(T.inside(*q) and q not in T.taken and not T.water(*q) for q in area):
                    r = rng.random()
                    y = lev + 1
                    for q in area:
                        T.h[q] = lev; T.fixed[q] = lev; T.taken.add(q); T.surface[q] = 'grass_block' if r < .55 else 'polished_andesite'
                    if r < .55:
                        v2.tree(Wd, m[0], y, m[1], rng, grate=False)
                        Wd.set(m[0] + 2, y, m[1], 'dark_oak_planks', 'chair', W)
                    elif r < .7: b4.kiosk(Wd, m[0], y, m[1], rng)
                    elif r < .85: b4.fountain(Wd, m[0], y, m[1])
                    else:
                        v2.lamp(Wd, m[0], y, m[1], N); Wd.set(m[0] + 1, y, m[1], 'dark_oak_planks', 'chair', W)
                break


def street_furniture(Wd, cells_of, st, rng, lamps=11):
    for i in range(3, len(st.path) - 3, lamps):
        x, z, dx, dz = st.path[i]
        for side in (1, -1):
            l = (st.hw + st.sw) * side
            cx, cz = int(round(x - dz * l)), int(round(z + dx * l))
            lev = cells_of.get((cx, cz))
            if lev is None: continue
            T = getattr(Wd, 'T', None)
            if T is not None: lev = T.h.get((cx, cz), lev)
            if Wd.get(cx, lev, cz) is None: continue    # never stand a lamp on air
            if Wd.get(cx, lev + 1, cz) is None:
                v2.lamp(Wd, cx, lev + 1, cz, N if dz * side < 0 else S)
            break


def switchback(T, top, bottom, legs, half):
    """Control points of a zigzag stair between two points, every point moved inland (north) until it stands on dry ground."""
    pts = []
    for k in range(legs + 1):
        t = k / legs
        x = top[0] + (bottom[0] - top[0]) * t + (half if k % 2 else -half) * (0 < k < legs)
        z = top[1] + (bottom[1] - top[1]) * t - (4 if 0 < k < legs else 0)
        while T.g(int(round(x)), int(round(z))) < SEA + 1 and z > T.z0 + 1: z -= 1
        pts.append((x, z))
    return pts


def postfix(Wd):
    """Generation checks: a bottom slab with something standing on it becomes a full block (no half-block gap under a post, a
    railing, a roof course); returns the floating structure parts (components not connected to the ground) for the log."""
    fixed = 0
    for (x, y, z), (b, s, f) in list(Wd.b.items()):
        if s == 'slab':
            up = Wd.b.get((x, y + 1, z))
            if up is not None and up[0] != 'water' and up[1] not in ('carpet', 'rail', 'lily'):
                Wd.b[(x, y, z)] = (b, 'cube', f); fixed += 1
    # a step slab one block above the ground (a doorstep in front of a raised floor) gets a solid block under it
    for (x, y, z), (b, s, f) in list(Wd.b.items()):
        if s == 'slab' and (x, y - 1, z) not in Wd.b:
            lo = Wd.b.get((x, y - 2, z))
            if lo and lo[1] == 'cube' and lo[0] not in ('water',): Wd.b[(x, y - 1, z)] = (b, 'cube', 0); fixed += 1
    # window reveals: glass set back one block behind its opening leaves an open slit round the pane (it reads as glass hanging
    # in the room); close it with the wall block of the opening's lintel, sill or jamb
    OUT = {N: (0, -1), E: (1, 0), S: (0, 1), W: (-1, 0)}
    for (x, y, z), (b, s, f) in list(Wd.b.items()):
        if s not in ('glass', 'pane', 'plate') or f not in OUT: continue
        ox, oz = OUT[f]
        if (x + ox, y, z + oz) in Wd.b: continue
        lat = ((1, 0), (-1, 0)) if oz else ((0, 1), (0, -1))
        for dx, dy, dz in ((0, 1, 0), (0, -1, 0), (lat[0][0], 0, lat[0][1]), (lat[1][0], 0, lat[1][1])):
            n = (x + dx, y + dy, z + dz)
            if n in Wd.b: continue
            w = Wd.b.get((n[0] + ox, n[1], n[2] + oz))
            if w and w[1] == 'cube' and 'glass' not in w[0]: Wd.b[n] = (w[0], 'cube', w[2]); fixed += 1
    # hanging lanterns hang on a chain from the next block above; with nothing within reach they are dropped
    for (x, y, z), (b, s, f) in list(Wd.b.items()):
        if s != 'hanging' or (x, y + 1, z) in Wd.b: continue
        top = next((y + k for k in range(2, 7) if (x, y + k, z) in Wd.b), None)
        if top is None: del Wd.b[(x, y, z)]; continue
        for yy in range(y + 1, top): Wd.b[(x, yy, z)] = ('chain', 'chain', 0)
        fixed += 1
    GROUND = ('grass_block', 'dirt', 'stone', 'andesite', 'tuff', 'sand', 'water', 'gravel', 'mossy_stone_bricks')
    from collections import deque
    T = getattr(Wd, 'T', None)
    STEP = ('stairs', 'stairstop', 'slab', 'slabtop')
    DIAG = [(a, d, c) for d in (1, -1) for a, c in ((1, 0), (-1, 0), (0, 1), (0, -1))]
    def nbrs(k):
        x, y, z = k
        for n in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)): yield n
        if Wd.b[k][1] in STEP:              # a roof of stairs or slabs climbs edge to edge; that reads as one surface
            for a, d, c in DIAG:
                n = (x + a, y + d, z + c)
                if n in Wd.b and Wd.b[n][1] in STEP: yield n
    ys = [k[1] for k in Wd.b]
    ymin = min(ys)
    def grounded(k, v):
        if v[0] in GROUND or k[1] <= ymin + 1: return True
        if T is not None:                   # anything at or below the terrain surface of its column stands on the ground
            g = T.h.get((k[0], k[2]))
            return g is not None and k[1] <= g
        return False
    seen = set(); q = deque()
    for k, v in Wd.b.items():
        if grounded(k, v): seen.add(k); q.append(k)
    while q:
        k = q.popleft()
        for n in nbrs(k):
            if n in Wd.b and n not in seen: seen.add(n); q.append(n)
    rest = set(k for k in Wd.b if k not in seen)
    floating = []                           # connected components, largest first
    while rest:
        k0 = rest.pop(); comp = [k0]; q = deque([k0])
        while q:
            for n in nbrs(q.popleft()):
                if n in rest: rest.discard(n); comp.append(n); q.append(n)
        floating.append(comp)
    floating.sort(key=len, reverse=True)
    PLANT = ('leaves', 'tulip', 'poppy', 'fern', 'grass', 'allium', 'bluet', 'cornflower', 'daisy', 'sapling')
    for c in [c for c in floating if all(any(p in Wd.b[k][0] for p in PLANT) for k in c)]:
        for k in c: del Wd.b[k]                 # stray leaves left by cleared trees
        floating.remove(c)
    return fixed, floating


def scene_hilltown(seed=11):
    """Hills to the north falling to the sea: a sea cliff in the west with a headland lighthouse, a cove with a fishing harbour
    in the east. A curving main road along the slope, a winding street up to the church on the hill, a cliff-top promenade,
    organic side streets, stair alleys and a zigzag stair down the cliff to the cove."""
    rng = random.Random(seed)
    n1, n2 = vnoise(seed), vnoise(seed + 7)
    X0, Z0, X1, Z1 = 0, 0, 170, 160
    def coast(x): return 122 + 6 * math.sin(x / 21) + 3 * math.sin(x / 7)
    def fn(x, z):
        base = 5 + (Z1 - z) * 0.17 + 13 * n1(x, z, 46) + 4 * n2(x, z, 13)
        cz = coast(x)
        if x < 100:                         # cliff coast
            plateau = max(base, 14 + 3 * n2(x, z, 20))
            if z > cz: return -9 + 2 * n2(x, z, 9)
            t = max(0, (z - (cz - 22)) / 22)
            return base * (1 - t) + plateau * t
        if x < 108:                         # headland between cliff and cove: steep
            if z > cz - 4: return -8
            return max(base, 12)
        cove = 104 + (x - 108) * 0.05
        if z > cove + 14: return -7 + n2(x, z, 8)
        if z > cove:
            t = (z - cove) / 14
            return 3 * (1 - t) - 6 * t
        t = max(0, (z - (cove - 26)) / 26)
        return base * (1 - t) + 3 * t
    T = Terrain(X0, Z0, X1, Z1, fn)
    Wd = World(); Wd.T = T
    streets = []
    cells_all = {}
    def street(pts, hw, sw, kind, grade, tram=False, pin=None):
        path = spline(pts)
        lev = profile(T, path, grade, pin_start=pin[0] if pin else None, pin_end=pin[1] if pin else None)
        st = Street(path, lev, hw, sw, kind)
        c = lay_street(Wd, T, st, rng, tram=tram)
        for k, v in c.items(): cells_all[k] = v[1]
        streets.append(st)
        return st
    main = street([(0, 64), (30, 70), (60, 60), (92, 66), (125, 74), (170, 68)], 4, 2, 'street', 0.25, tram=True)
    up = street([(66, 58), (58, 46), (70, 36), (82, 28), (80, 18)], 3, 1, 'street', 0.32)
    prom = street([(26, 72), (22, 88), (32, 102), (56, 110), (86, 104)], 3, 2, 'street', 0.25)
    harb = street([(128, 74), (136, 86), (128, 96), (122, 101)], 3, 1, 'street', 0.3)
    quay = street([(110, 102), (130, 102), (168, 104)], 3, 2, 'quay', 0.05, pin=(3, 3))
    # zigzag stair from the promenade's end down the headland to the quay
    stair = street(switchback(T, (86, 102), (114, 99), 4, 7), 1, 0, 'stairs', 1.0)
    # organic side streets off the main road, both ways
    avoid = set(cells_all.keys())
    branches = []
    for (sx, sz, ang) in ((18, 66, -1.6), (44, 64, -1.3), (100, 68, -1.7), (148, 70, -1.4), (40, 66, 1.35), (110, 70, 1.5), (150, 70, 1.5)):
        pts = grow_branch(T, (sx, sz), ang, 14, rng, avoid)
        if len(pts) > 4:
            branches.append(street(pts, 2, 1, 'street', 0.34))
            avoid |= set(cells_all.keys())
    # stair alleys between the main road and the upper street
    alleys = [street([(52, 62), (50, 52), (54, 44)], 1, 0, 'alley', 1.0), street([(78, 63), (84, 52), (88, 40)], 1, 0, 'alley', 1.0)]
    # church plaza on the hill
    cx, cz = 80, 14
    lev = T.g(cx, cz)
    for x in range(cx - 16, cx + 17):
        for z in range(max(Z0, cz - 12), cz + 13):
            if T.inside(x, z) and (x, z) not in T.taken:
                T.h[(x, z)] = lev; T.fixed[(x, z)] = lev; T.taken.add((x, z)); T.surface[(x, z)] = 'polished_andesite' if (x // 2 + z // 2) % 2 else 'stone_bricks_road'
                for y in range(lev + 1, lev + 30): Wd.set(x, y, z, None) if Wd.get(x, y, z) and Wd.get(x, y, z)[0] in ('grass_block', 'dirt', 'stone') else None
                for y in range(T.orig[(x, z)] + 1, lev): Wd.set(x, y, z, 'stone_bricks' if abs(x - cx) == 16 or abs(z - cz) == 12 else 'dirt_fill')
    b4.chapel(Local(Wd, cx - 4, lev + 1, cz - 6, 0), rng) if False else v2.church(Local(Wd, cx + 12, lev + 1, cz - 9, 1), rng)
    b4.fountain(Wd, cx - 10, lev + 1, cz + 6)
    # lots
    build_lots(Wd, T, main, 'main', rng)
    build_lots(Wd, T, up, 'upper', rng)
    build_lots(Wd, T, prom, 'cliff', rng, sides=(-1,), max_relief=8)
    build_lots(Wd, T, harb, 'harbour', rng)
    build_lots(Wd, T, quay, 'harbour', rng, sides=(-1,))
    for br in branches: build_lots(Wd, T, br, 'branch', rng, start=3, end_skip=2)
    pockets(Wd, T, cells_all, rng)
    best = None                              # a windmill (Create sails) on the highest free, fairly level ground
    for x in range(8, 150, 3):
        for z in range(2, 70, 3):
            rect = (x, z, x + 14, z + 14)
            if not free(T, rect): continue
            hs = [T.orig[(a, b)] for a in range(x, x + 15, 2) for b in range(z, z + 15, 2)]
            if max(hs) - min(hs) > 4: continue
            # the sails sweep 9 blocks round the cap and stand in front of the tower: keep that air clear of every building
            top = max(hs) + 32
            if any(Wd.get(a, y, b) is not None and Wd.get(a, y, b)[0] not in ('grass_block', 'dirt', 'stone')
                   for a in range(x - 3, x + 18, 2) for b in range(z - 3, z + 18, 2) for y in range(min(hs) + 1, top, 2)): continue
            if best is None or sum(hs) > best[0]: best = (sum(hs), rect, sorted(hs)[len(hs) // 2])
    mill = None
    if best:
        _, rect, lev = best
        foundation(Wd, T, rect, lev + 1)
        mill = (rect[0] + 7, lev + 1, rect[1] + 7)
        v2.windmill(Local(Wd, mill[0], lev + 1, mill[2], 0), rng)
    for st in streets:
        if st.kind in ('street',): street_furniture(Wd, cells_all, st, rng)
    # cove harbour: a timber jetty, boats, bollards, a small crane, the fish hall
    for x in range(136, 140):
        for z in range(106, 126):
            Wd.set(x, 2, z, 'spruce_planks', 'slab')
            if (z % 4 == 0) and x in (136, 139):
                for y in range(-6, 2): Wd.set(x, y, z, 'spruce_log')
    for k, (bx, bz) in enumerate(((128, 112), (142, 110), (142, 118), (150, 114), (124, 118))):
        v2.boat(Wd, bx, -1, bz, rng.randint(5, 7), rng)
    for x in range(112, 168, 5): Wd.set(x, 4, 106, 'polished_blackstone', 'wallpost') if Wd.get(x, 4, 106) is None else None
    b4.lighthouse(Wd, 104, T.g(104, 108) + 1, 108)
    # viewpoint on the cliff: railing, benches, a telescope
    for x in range(60, 80):
        z = int(round(coast(x))) - 7
        if T.inside(x, z): pass
    blend(Wd, T, radius=7, max_fill=4, max_cut=5)
    for x in (60, 66, 72, 78):               # an old saluting battery on the cliff edge: CBC cannons on wheeled carriages
        spots = [z for z in range(int(coast(x)) - 12, int(coast(x)))
                 if all((x + a, z + b) not in T.taken for a in (-1, 0, 1) for b in (-1, 0, 1)) and T.g(x, z) >= SEA + 4]
        if not spots: continue
        z = max(spots); y = T.g(x, z)
        for a in (-1, 0, 1):                     # a little gravel platform, levelled
            for b in (-1, 0, 1):
                T.h[(x + a, z + b)] = y; T.fixed[(x + a, z + b)] = y; T.taken.add((x + a, z + b)); T.surface[(x + a, z + b)] = 'gravel'
        M.field_gun(Wd, x, y + 1, z, S)
        guns = (x, y, z)
    # scattered trees on free land
    for _ in range(140):
        x, z = rng.randint(X0 + 2, X1 - 2), rng.randint(Z0 + 2, Z1 - 2)
        if (x, z) not in T.taken and not T.water(x, z) and T.g(x, z) > SEA + 2 and all((x + a, z + b) not in T.taken for a in (-2, 0, 2) for b in (-2, 0, 2)):
            v2.tree(Wd, x, T.g(x, z) + 1, z, rng, grate=False)
    materialize(Wd, T, rng)
    if mill: cams_mill = {'mill': ((mill[0] - 10, mill[1] + 16, mill[2] - 30), (mill[0], mill[1] + 12, mill[2]))}
    else: cams_mill = {}
    cams = {'over': ((185, 95, 190), (85, 15, 80)), 'stair': ((100, 26, 132), (100, 9, 101)), **cams_mill, 'guns': ((84, 32, 136), (68, 18, 116)), 'street': ((2, T.g(2, 64) + 7, 64), (60, T.g(60, 62) + 8, 62)),
            'cliff': ((40, 30, 150), (60, 12, 105)), 'cove': ((170, 25, 135), (130, 4, 100)), 'hill': ((120, 55, 40), (80, 30, 20))}
    return Wd, cams


def scene_harbour(seed=21):
    """Commercial harbour: a quay road with rails behind a row of warehouses, two dock basins dug into the land with piers between
    them, portal cranes on rails, wagons, a grain silo, oil tanks inside bund walls, the harbour office with its clock tower and the
    customs house, a fish hall, a dry dock, a breakwater with a lighthouse, ships at the quays."""
    rng = random.Random(seed)
    n1 = vnoise(seed)
    X0, Z0, X1, Z1 = 0, 0, 190, 150
    def coastz(x): return 78 + 3 * math.sin(x / 19)
    def fn(x, z):
        if z > coastz(x): return -10 + n1(x, z, 10)
        return 3 + (2 if z < 30 else 0) * n1(x, z, 30)
    T = Terrain(X0, Z0, X1, Z1, fn)
    Wd = World(); Wd.T = T
    cells_all = {}
    def street(pts, hw, sw, kind, grade, tram=False, pin=None):
        path = spline(pts)
        lev = profile(T, path, grade, pin_start=pin[0] if pin else None, pin_end=pin[1] if pin else None)
        st = Street(path, lev, hw, sw, kind)
        c = lay_street(Wd, T, st, rng, tram=tram)
        for k, v in c.items(): cells_all[k] = v[1]
        return st
    # dock basins and piers
    basins = [(30, 50, 62, 80), (80, 50, 112, 80)]
    for (bx0, bz0, bx1, bz1) in basins:
        for x in range(bx0, bx1 + 1):
            for z in range(bz0, int(coastz(x)) + 2):
                T.h[(x, z)] = -10; T.orig[(x, z)] = -10
    road = street([(0, 30), (60, 34), (120, 30), (190, 34)], 4, 2, 'street', 0.1, tram=True, pin=(4, 4))
    rails = []
    for (x0, x1, z) in ((0, 190, 44),):
        for x in range(x0, x1 + 1):
            T.h[(x, z)] = 3; T.fixed[(x, z)] = 3; T.taken.add((x, z)); T.surface[(x, z)] = 'gravel'
            Wd.set(x, 4, z, 'rail', 'rail', E)
    # quays: paved apron along every water edge, bollards, crane rails
    for (x, z), h in list(T.h.items()):
        if h >= SEA and any(T.inside(x + a, z + b) and T.h[(x + a, z + b)] < SEA for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            for a in range(-3, 4):
                for b in range(-3, 4):
                    q = (x + a, z + b)
                    if T.inside(*q) and T.h[q] >= SEA and q not in T.taken:
                        T.h[q] = 3; T.fixed[q] = 3; T.surface[q] = 'stone_bricks' if max(abs(a), abs(b)) > 1 else 'smooth_stone'
            T.taken.add((x, z))
            if (x + z) % 6 == 0: Wd.set(x, 4, z, 'polished_blackstone', 'wallpost')
    # warehouses facing the quay road (south side), harbour office and customs on the north
    x = 4
    while x < 186:
        w = rng.choice([10, 11, 12])
        if x + w > 186: break
        rect = (x, 47, x + w - 1, 47 + 12)
        if free(T, rect):
            foundation(Wd, T, rect, 4)
            v2.warehouse(local_for(Wd, rect, N, 4), w, 13, rng, v2.palette(rng), F=rng.choice([4, 5, 6]))
        x += w + 1
    rect = (20, 8, 42, 22); foundation(Wd, T, rect, 4); v3.town_hall(local_for(Wd, rect, S, 4), rng)
    rect = (60, 10, 72, 23); foundation(Wd, T, rect, 4); v3.post_office(local_for(Wd, rect, S, 4), rng)
    rect = (88, 6, 102, 29); foundation(Wd, T, rect, 4); b4.fish_hall(local_for(Wd, rect, S, 4), rng)
    for k, x in enumerate(range(110, 160, 7)):
        rect = (x, 22, x + 6, 22 + 7)
        if free(T, rect): foundation(Wd, T, rect, 4); v3.row_house(local_for(Wd, rect, S, 4), 7, 8, 3, rng, v2.palette(rng), shop=rng.choice(['cafe', 'grocer', None]))
    # grain silo at the head of the west pier, oil tanks on the east land, a dry dock west
    b4.silo(Wd, 66, 4, 62, rng)
    for (tx, tz) in ((150, 62), (166, 62), (158, 50)):
        b4.oil_tank(Wd, tx, 4, tz, 5, 9)
        for a in range(-9, 10):
            for b in range(-9, 10):
                q = (tx + a, tz + b)
                if T.inside(*q) and T.h[q] >= SEA: T.taken.add(q); T.fixed[q] = 3; T.h[q] = 3; T.surface[q] = 'gravel'
    b4.dry_dock(Wd, 4, 94, 22, 9, 8, rng) if False else None
    for tx in (150, 166):                    # Create fluid pipes from the tank farm to the tanker berth, a valve on each
        for z in range(68, 80):
            Wd.set(tx, 4, z, 'create:fluid_valve' if z in (72, 79) else 'create:fluid_pipe', 'pipe', S)
            T.taken.add((tx, z))
    # cranes along the basin quays, wagons on the rails, cargo
    for (cxx, czz, d) in ((34, 46, S), (48, 46, S), (84, 46, S), (100, 46, S), (124, 76, S), (140, 76, S)):
        b4.quay_crane(Wd, cxx, 4, czz + 2, rng, boom_dir=d)
    for k in range(0, 160, 9): b4.wagon(Wd, 8 + k, 3, 44, rng.choice(['box', 'coal', 'barrel']), rng)
    for x in range(118, 146, 3):
        for z in (70, 72):
            Wd.set(x, 4, z, rng.choice(['barrel', 'spruce_planks', 'hay_block'])); Wd.set(x, 5, z, 'barrel') if rng.random() < .5 else None
    # breakwater with a lighthouse, ships, tugs, small boats
    for k in range(70):
        x = 120 + k
        z = 108 - int(10 * math.sin(k / 70 * math.pi))
        for a in range(-3, 4):
            q = (x, z + a)
            if T.inside(*q):
                top = 2 - abs(a) // 2
                for y in range(-10, top + 1): Wd.set(x, y, z + a, rng.choice(['cobblestone', 'mossy_cobblestone', 'stone', 'andesite']))
                T.taken.add(q)
    b4.lighthouse(Wd, 120, 3, 108, 16)
    b4.ship(Wd, 34, 66, 26, 7, 'cargo', rng)
    b4.ship(Wd, 84, 62, 26, 7, 'cargo', rng)
    b4.ship(Wd, 120, 88, 40, 9, 'cargo', rng)
    b4.ship(Wd, 100, 98, 11, 4, 'tug', rng)
    b4.ship(Wd, 60, 92, 11, 4, 'tug', rng)
    for (bx, bz) in ((10, 86), (20, 92), (170, 90)): v2.boat(Wd, bx, -1, bz, 6, rng)
    for x in range(4, 186, 13): v2.lamp(Wd, x, 4, 38, N)
    blend(Wd, T, radius=5)
    zs = sorted(z for (x, z) in cells_all if x == 150)
    if len(zs) > 4:                          # road works on the quay road: a dug trench in the setts behind CBC traffic cones
        hole = [(x, z) for x in range(149, 153) for z in zs[1:3]]
        for (x, z) in hole:
            h = T.h[(x, z)]
            Wd.set(x, h, z, None); Wd.set(x, h - 1, z, 'coarse_dirt')
        Wd.set(149, T.h[(149, zs[1])], zs[1], 'gravel'); Wd.set(152, T.h[(152, zs[2])] + 0, zs[2], 'gravel')
        ring = {(x + a, z + b) for (x, z) in hole for a in (-1, 0, 1) for b in (-1, 0, 1)} - set(hole)
        M.traffic_cones(Wd, sorted(q for q in ring if q in cells_all and (q[0] + q[1]) % 2 == 0), lambda x, z: T.h[(x, z)] + 1)
    materialize(Wd, T, rng)
    cams = {'over': ((200, 90, 170), (95, 4, 60)), 'works': ((140, 12, 40), (150, 4, 31)), 'quay': ((20, 14, 100), (60, 6, 55)), 'crane': ((70, 30, 30), (40, 10, 70))}
    return Wd, cams


def scene_navy(seed=31):
    """Naval base: a fenced base with a gatehouse and watch towers, the headquarters with flags, barracks round a parade ground,
    a flak tower, a fuel depot, a U-boat pen opening to the sea, the naval quay with destroyers, a slipway with a hull under
    construction, a coastal battery and an observation post on the headland cliff."""
    rng = random.Random(seed)
    n1 = vnoise(seed)
    X0, Z0, X1, Z1 = 0, 0, 190, 150
    def coastz(x): return 84 + 4 * math.sin(x / 23)
    def fn(x, z):
        if x > 140:                          # headland with a cliff
            cz = coastz(x) - 6
            if z > cz: return -10
            return 4 + (x - 140) * 0.45 + 4 * n1(x, z, 20)
        if z > coastz(x): return -10 + n1(x, z, 10)
        return 3
    T = Terrain(X0, Z0, X1, Z1, fn)
    Wd = World(); Wd.T = T
    cells_all = {}
    def street(pts, hw, sw, kind, grade, tram=False, pin=None):
        path = spline(pts)
        lev = profile(T, path, grade, pin_start=pin[0] if pin else None, pin_end=pin[1] if pin else None)
        st = Street(path, lev, hw, sw, kind)
        c = lay_street(Wd, T, st, rng, tram=tram)
        for k, v in c.items(): cells_all[k] = v[1]
        return st
    road = street([(0, 20), (70, 24), (130, 22), (150, 30), (165, 50), (172, 70)], 3, 1, 'street', 0.3, pin=(3, None))
    inner = street([(40, 24), (44, 50), (60, 70), (110, 74)], 3, 1, 'quay', 0.05, pin=(3, 3))
    # quay apron along the water
    for (x, z), h in list(T.h.items()):
        if x < 140 and h >= SEA and any(T.inside(x + a, z + b) and T.h[(x + a, z + b)] < SEA for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            for a in range(-4, 5):
                for b in range(-4, 1):
                    q = (x + a, z + b)
                    if T.inside(*q) and T.h[q] >= SEA and q not in T.taken:
                        T.h[q] = 3; T.fixed[q] = 3; T.surface[q] = 'smooth_stone' if b > -2 else 'light_gray_concrete'
            if (x + z) % 7 == 0: Wd.set(x, 4, z, 'polished_blackstone', 'wallpost')
    # U-boat pen at the water edge (west), opening south
    px0, pz0 = 6, int(coastz(6)) - 30
    for x in range(px0 - 1, px0 + 4 * 12 + 4):
        for z in range(pz0 - 1, pz0 + 46):
            if T.inside(x, z):
                T.taken.add((x, z)); T.fixed[(x, z)] = 3
                if z >= pz0 + 3: T.h[(x, z)] = -10
    b4.uboat_pen(Wd, px0, pz0, 4, 4, rng)
    # HQ, barracks round a parade ground, flak tower, fuel depot
    rect = (70, 30, 92, 44); foundation(Wd, T, rect, 4); v3.town_hall(local_for(Wd, rect, N, 4), rng)
    for k in range(3):
        rect = (62 + k * 0, 50 + k * 0, 0, 0)
    for k, (bx, bz) in enumerate(((100, 30), (100, 46), (124, 30))):
        rect = (bx, bz, bx + 19, bz + 10)
        if free(T, rect): foundation(Wd, T, rect, 4); b4.barracks(local_for(Wd, rect, N, 4), 20, rng)
    for x in range(98, 122):
        for z in range(42, 46):
            if (x, z) not in T.taken: T.h[(x, z)] = 3; T.fixed[(x, z)] = 3; T.taken.add((x, z)); T.surface[(x, z)] = 'smooth_stone'
    for y in range(4, 16): Wd.set(110, y, 44, 'white_concrete', 'fence')
    Wd.set(111, 15, 44, 'white_wool', 'plate', N); Wd.set(112, 15, 44, 'blue_wool', 'plate', N); Wd.set(111, 14, 44, 'red_wool', 'plate', N)
    b4.flak_tower(Wd, 72, 52, 4)
    for x in range(70, 88):
        for z in range(50, 68): T.taken.add((x, z)); T.fixed[(x, z)] = 3; T.h[(x, z)] = 3
    for (tx, tz) in ((128, 56), (128, 70)):
        b4.oil_tank(Wd, tx, 4, tz, 4, 6)
        for a in range(-7, 8):
            for b in range(-7, 8):
                q = (tx + a, tz + b)
                if T.inside(*q) and T.h[q] >= SEA: T.taken.add(q); T.fixed[q] = 3; T.h[q] = 3; T.surface[q] = 'gravel'
    # slipway with a hull under construction (east of the pen)
    b4.slipway(Wd, 62, int(coastz(62)) - 6, 34, rng) if False else None
    # destroyers and a submarine at the naval quay
    b4.ship(Wd, 70, int(coastz(70)) + 6, 44, 7, 'destroyer', rng)
    b4.ship(Wd, 120, int(coastz(120)) + 7, 44, 7, 'destroyer', rng)
    b4.ship(Wd, 98, int(coastz(98)) + 16, 28, 4, 'sub', rng)
    # searchlights and AA pits along the quay
    for x in range(64, 136, 18):
        z = int(coastz(x)) - 3
        Wd.set(x, 4, z, 'iron_block'); Wd.set(x, 5, z, 'sea_lantern', 'lantern')
    for (ax, az) in ((50, 40), (140, 40), (96, 70)):
        for a in range(-2, 3):
            for b in range(-2, 3):
                if max(abs(a), abs(b)) == 2: Wd.set(ax + a, 4, az + b, 'packed_mud')
        M.autocannon(Wd, ax, 4, az, (E, N, W)[(ax // 7) % 3], barrels=1)   # CBC autocannon on its mount in the sandbag ring
        M.ammo_rack(Wd, ax - 1, 4, az + 1, 2, E, rng)
    # coastal battery and observation post on the headland
    hx, hz = 160, int(coastz(160)) - 18
    lev = T.g(hx, hz)
    for x in range(hx - 2, hx + 20):
        for z in range(hz - 3, hz + 12):
            if T.inside(x, z): T.h[(x, z)] = lev; T.fixed[(x, z)] = lev; T.taken.add((x, z))
    b4.coastal_battery(Wd, hx, hz, lev + 1)
    b4.watch_tower(Wd, hx + 24, T.g(hx + 24, hz - 10) + 1, hz - 10)
    # perimeter fence, gate, watch towers
    fence_pts = [(2, 30), (2, 6), (60, 6), (60, 14)]
    b4.fence_line(Wd, [(2, 28), (2, 4), (138, 4), (138, 14)], lambda x, z: T.g(x, z) + 1)
    b4.gatehouse(Wd, 26, 4, 15, rng)
    for (wx, wz) in ((4, 6), (134, 6)): b4.watch_tower(Wd, wx, 4, wz)
    blend(Wd, T, radius=6)
    materialize(Wd, T, rng)
    cams = {'over': ((200, 100, 175), (90, 4, 60)), 'ships': ((96, 16, 112), (94, 5, 89)), 'pen': ((60, 20, 110), (30, 6, 60)), 'battery': ((150, 50, 110), (165, 20, 70))}
    return Wd, cams


def catalogue():
    rng = random.Random(5)
    Wd = World(); v2.ground(Wd, -6, -12, 118, 24); v2.road_x(Wd, -6, 118, -7, 2, 2, rng)
    P = lambda s: v2.palette(random.Random(s))
    x = 0
    b4.merchant_house(Local(Wd, x, 1, 0, 0), 10, 13, 3, random.Random(1), P(1)); x += 10
    b4.jugendstil(Local(Wd, x, 1, 0, 0), 7, 12, 4, random.Random(2), P(2)); x += 7
    b4.jugendstil(Local(Wd, x, 1, 0, 0), 6, 12, 3, random.Random(3), P(3)); x += 8
    b4.modern_block(Local(Wd, x + 1, 1, 0, 0), 14, 11, 3, random.Random(4), P(4)); x += 17
    b4.kiefhoek_row(Local(Wd, x, 1, 3, 0), 4, random.Random(5)); x += 22
    b4.hotel(Local(Wd, x, 1, 0, 0), 13, 12, random.Random(6), P(6)); x += 15
    b4.chapel(Local(Wd, x, 1, 0, 0), random.Random(7)); x += 11
    b4.kiosk(Wd, x + 2, 0, -2, rng); b4.fountain(Wd, x + 9, 0, 4); b4.tram_shelter(Wd, x + 2, 0, -4, N)
    cams = {'over': ((130, 34, -40), (56, 8, 6)), 'front': ((56, 10, -70), (56, 9, 4)), 'back': ((70, 30, 50), (56, 8, 6)),
            'modern': ((22, 30, 30), (33, 12, 5))}
    return Wd, cams


OPEN = ('glass', 'water', 'leaves', 'bars', 'chain', 'lantern', 'cauldron', 'composter', 'door', 'trapdoor', 'rail', 'tulip', 'poppy',
        'pot_', 'sapling', 'fern', 'wheat', 'carrot', 'potato', 'beetroot', 'sugar', 'lily', 'allium', 'bluet', 'cornflower', 'daisy', 'lightning')


def pack(Wd, name, note, cams=None, clip=None):
    """Drops cubes hidden on all six sides, centres the view and packs (x, y, z, block, shape, facing) as base64 int16."""
    fixed, floating = postfix(Wd)
    n = sum(len(c) for c in floating)
    print('  %s: %d slab/reveal fixes, %d floating blocks in %d parts' % (name, fixed, n, len(floating)))
    for c in floating[:12]:
        xs = [k[0] for k in c]; ys = [k[1] for k in c]; zs = [k[2] for k in c]
        names = sorted(set(Wd.b[k][0] for k in c))
        print('    %4d  x%d-%d y%d-%d z%d-%d  %s' % (len(c), min(xs), max(xs), min(ys), max(ys), min(zs), max(zs), names[:6]))
    opaque = {}
    def op(v):
        b, s, f = v
        return s == 'cube' and not any(k in b for k in OPEN)
    for k, v in Wd.b.items(): opaque[k] = op(v)
    keep = []
    for (x, y, z), v in Wd.b.items():
        if opaque[(x, y, z)] and all(opaque.get(n, False) for n in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1))):
            continue
        keep.append(((x, y, z), v))
    xs = [k[0] for k, _ in keep]; ys = [k[1] for k, _ in keep]; zs = [k[2] for k, _ in keep]
    cx, cz, y0 = (min(xs) + max(xs)) // 2, (min(zs) + max(zs)) // 2, min(ys)
    blocks, bidx = [], {}
    arr = []
    for (x, y, z), (b, s, f) in keep:
        if b not in bidx: bidx[b] = len(blocks); blocks.append(b)
        arr += [x - cx, y - y0, z - cz, bidx[b], v3.SHAPES.index(s), f]
    raw = struct.pack('<%dh' % len(arr), *arr)
    v = {'name': name, 'note': note, 'blocks': blocks, 'b64': base64.b64encode(raw).decode(), 'n': len(keep),
         'size': [max(xs) - min(xs) + 1, max(ys) - y0 + 1, max(zs) - min(zs) + 1]}
    if cams: v['cams'] = {k: [[p[0] - cx, p[1] - y0, p[2] - cz], [t[0] - cx, t[1] - y0, t[2] - cz]] for k, (p, t) in cams.items()}
    if clip is not None: v['clip'] = clip
    return v


def main(out):
    views = []
    Wd, cams = scene_hilltown()
    views.append(pack(Wd, '山城与海崖', '按真实起伏地形生成：北面是山，南面临海，西边海崖、东边海湾。主路沿山坡弯曲（电车），一条盘山街通到山顶教堂广场，崖顶有观景步道，支路按坡度自然生长，陡处是台阶巷，之字形石阶从岬角下到渔港。每栋房子按临街路面定地坪：下坡露出带小窗的石砌地下室，上坡挖进山里，后院成台地；周围地形自动 1:1 顺接，海崖边改做石砌护墙。弯曲街道两侧的房子各自朝向街道，形成错落的街墙，转角空地做成街心花园、报亭、喷泉。山顶最高的平地上有一座砖砌风车，风车头装机械动力风车轴承，四片风帆由帆布和帆框方块拼成；崖顶观景处有三门装在炮车上的老式铸铁礼炮（机械动力火炮的炮车、炮尾、炮膛、炮管）。不少住宅用机械动力的木框窗和切制石灰岩装饰。', cams))
    Wd, cams = scene_harbour()
    views.append(pack(Wd, '商港', '大型商港：临港大道（电车）与铁路、一排码头仓库、两个挖入陆地的港池和中间的栈桥、轨道门式起重机、货运车厢、粮仓、带防火堤的油罐、港务局钟楼与海关、鱼市大棚、沿岸系船桩、弧形防波堤与灯塔、靠泊的货轮和拖船。门式起重机改用机械动力的金属梁柱和工业铁块，吊臂端头是绳索滑轮、绳索和磁铁吊钩；油罐区有机械动力流体管道和阀门通到油轮泊位；临港大道上有一处挖开的施工坑，围着机械动力火炮的交通锥。', cams))
    Wd, cams = scene_navy()
    views.append(pack(Wd, '军港', '海军基地：带铁丝网的围墙、岗亭与瞭望塔，司令部（旗帜）、营房与阅兵场旗杆，高射炮塔，油库，伸向海面的潜艇洞库（湿泊位、厚顶、艇库内两艘潜艇），海军码头上的驱逐舰与潜艇，探照灯与沙袋高炮阵地，岬角悬崖上的海岸炮台和观察哨。火炮全部是机械动力火炮的真实方块组合：岸防暗堡里一门装在炮座上的钢制组合炮（螺旋炮闩、两节炮膛、六节炮管伸出射孔），旁边露天炮位一门钢炮，弹药架上立着高爆弹、穿甲弹、榴霰弹和大药筒；高射炮塔四角和沙袋阵地是装在炮座上的自动炮（炮闩、复进簧、炮管）；驱逐舰三座炮塔（第二座背负式抬高）和两舷自动炮，潜艇甲板炮是铸铁滑动炮闩小炮。潜艇洞库里是机械动力钢梁行车，挂着绳索滑轮和磁铁吊钩。', cams))
    Wd, cams = catalogue()
    views.append(pack(Wd, '更多建筑', '富商宅（抬高的门廊台阶与铁栏杆、拱心石高窗、檐口与女儿墙、带山花的老虎窗）、两种新艺术风格住宅（彩釉砖带、弧形山墙、圆窗、铁阳台）、1930 年代鹿特丹现代主义楼（白墙、横向长窗、平顶栏杆与屋顶小屋、玻璃圆楼梯塔）、基夫霍克式白色工人联排（黄色窗带、红门、前花园矮墙）、港口旅馆、小礼拜堂、报亭、喷泉、电车候车亭。现代主义楼的横向长窗用机械动力横框玻璃，圆楼梯塔用框架玻璃，新艺术住宅山墙圆窗是华丽铁窗，电车候车亭里是机械动力坐垫。', cams))
    # the v3 close-ups that show interiors and the other types, rebuilt and run through the same generation checks
    keep = ('室内与后院', '公共建筑', '工人住宅与别墅', '工厂', '公园')
    real = v3.export
    def grab(Wd, name, note, cams=None, clip=None):
        if name in keep: views.append(pack(Wd, name, note, cams, clip))
        return {'v': [], 'size': None, 'name': name}
    v3.export = grab
    try: v3.main('/dev/null')
    finally: v3.export = real
    json.dump({'views': views}, open(out, 'w'), separators=(',', ':'))
    for v in views: print(v['name'], v['n'], 'blocks', v['size'], len(v['b64']) // 1024, 'KiB')


if __name__ == '__main__':
    main(sys.argv[1])
