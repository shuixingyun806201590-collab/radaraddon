#!/usr/bin/env python3
"""Prototype of the campaign city brush: parametric pre-1940 Rotterdam buildings + an area brush that lays out streets, lots and
buildings. Output: voxel views (block, shape, facing) for the 3D preview page. Preview only - the game version goes to Java."""
import json, math, random, sys

# shapes: cube, slab, slabtop, stairs, stairstop, pane, plate (thin on facing side), fence, lantern, chain, carpet, leaves, door
N, E, S, W = 0, 1, 2, 3


class World:
    def __init__(self):
        self.b = {}

    def set(self, x, y, z, block, shape='cube', f=0):
        if block is None:
            self.b.pop((x, y, z), None)
        else:
            self.b[(x, y, z)] = (block, shape, f)

    def get(self, x, y, z):
        return self.b.get((x, y, z))


class Local:
    """Building frame: facade on local z=0 facing local north (-z); x along the facade; y=0 ground floor."""

    def __init__(self, world, ox, oy, oz, r):
        self.w, self.ox, self.oy, self.oz, self.r = world, ox, oy, oz, r

    def xf(self, x, z):
        r = self.r
        if r == 0: return self.ox + x, self.oz + z
        if r == 1: return self.ox - z, self.oz + x
        if r == 2: return self.ox - x, self.oz - z
        return self.ox + z, self.oz - x

    def set(self, x, y, z, block, shape='cube', f=0):
        wx, wz = self.xf(x, z)
        self.w.set(wx, self.oy + y, wz, block, shape, (f + self.r) % 4)

    def get(self, x, y, z):
        wx, wz = self.xf(x, z)
        return self.w.get(wx, self.oy + y, wz)

    def box(self, x0, y0, z0, x1, y1, z1, block, shape='cube', f=0):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.set(x, y, z, block, shape, f)


def palette(rng, kind='house'):
    brick = rng.choice(['bricks', 'bricks', 'bricks', 'red_terracotta', 'red_terracotta', 'brown_terracotta', 'mud_bricks' if kind == 'apartment' else 'bricks'])
    return {
        'brick': brick,
        'trim': rng.choice(['quartz_block', 'white_concrete', 'smooth_stone', 'calcite']),
        'band': rng.choice(['calcite', 'quartz_block', 'smooth_stone']),
        'roof': rng.choice(['deepslate_tiles', 'deepslate_tiles', 'roof_red']),
        'door': rng.choice(['dark_oak_door', 'spruce_door']),
        'shutter': rng.choice(['green_terracotta', 'dark_oak_planks', 'red_terracotta', None]),
        'frame': 'white_concrete',
    }


# ---- building parts

def window(L, x, y, w=1, h=2, P=None, shutters=False, lintel=True):
    for i in range(w):
        for j in range(h):
            L.set(x + i, y + j, 0, 'glass', 'pane', N)
        if lintel:
            L.set(x + i, y + h, 0, P['trim'])
    if shutters and P['shutter']:
        for j in range(h):
            L.set(x - 1, y + j, -1, P['shutter'], 'plate', S)
            L.set(x + w, y + j, -1, P['shutter'], 'plate', S)


def door(L, x, y, P):
    L.set(x, y, 0, P['door'] + '_lower', 'door', N)
    L.set(x, y + 1, 0, P['door'] + '_upper', 'door', N)
    L.set(x, y + 2, 0, P['trim'])
    L.set(x, y - 1, -1, 'stone_bricks', 'slab')   # step


def walls(L, W, D, H, P):
    for x in range(W):
        for z in range(D):
            L.set(x, -1, z, 'stone_bricks')                     # plinth / floor
            if x in (0, W - 1) or z in (0, D - 1):
                for y in range(0, H):
                    L.set(x, y, z, P['brick'])
    for y in range(3, H, 4):                                     # white stone floor bands (speklagen)
        for x in range(W):
            L.set(x, y, 0, P['band'])


def gable_roof(L, W, D, H, P, z0=1, z1=None):
    """Roof ridge front-to-back (gable to the street), 45 degrees from both party walls."""
    z1 = D - 2 if z1 is None else z1
    mid = (W - 1) / 2
    for x in range(W):
        d = min(x, W - 1 - x)
        y = H + d
        for z in range(z0, z1 + 1):
            if abs(x - mid) < 0.6:
                L.set(x, y, z, P['roof'], 'slab')
            else:
                L.set(x, y, z, P['roof'], 'stairs', E if x < mid else W)
            for yy in range(H, y):
                if x in (0, W - 1): L.set(x, yy, z, P['brick'])
    return mid


def gable_face(L, W, H, P, style, z, rng):
    """Front (z=0) or back gable above the cornice: stepped, bell, neck or plain triangle."""
    mid = (W - 1) / 2
    half = W // 2
    for x in range(W):
        d = min(x, W - 1 - x)
        if style == 'step':
            top = H + 2 * (d + 1) - 1
            for y in range(H, top + 1): L.set(x, y, z, P['brick'])
            L.set(x, top + 1, z, P['trim'], 'slab')
        elif style == 'bell':
            t = d / max(1, half)
            top = H + int(round((half + 2) * (0.25 + 0.75 * math.sin(t * math.pi / 2) ** 2)))
            for y in range(H, top + 1): L.set(x, y, z, P['brick'])
            L.set(x, top, z, P['trim'])
            L.set(x, top + 1, z, P['trim'], 'slab')
        elif style == 'neck':
            neck = d >= half - 1
            top = H + (half + 1 if neck else 1)
            for y in range(H, top + 1): L.set(x, y, z, P['brick'])
            if not neck:
                L.set(x, top + 1, z, P['trim'], 'stairs', E if x < mid else W)
            else:
                L.set(x, top + 1, z, P['trim'], 'slab')
        else:  # plain triangle
            top = H + d
            for y in range(H, top + 1): L.set(x, y, z, P['brick'])
    if z == 0 and style in ('step', 'bell', 'neck'):
        # hoist beam or an attic window in the gable
        cx = int(mid)
        L.set(cx, H + 1, 0, 'glass', 'pane', N)
        if W % 2 == 0: L.set(cx + 1, H + 1, 0, 'glass', 'pane', N)


def row_house(L, W, D, F, rng, P, style=None, shop=False):
    H = 4 * F
    walls(L, W, D, H, P)
    style = style or rng.choice(['step', 'bell', 'neck', 'step', 'plain'])
    # ground floor
    dx = 1 if W <= 6 else rng.choice([1, W - 2])
    if shop:
        door(L, dx, 0, P)
        for x in range(1, W - 1):
            if x != dx:
                for y in range(0, 3): L.set(x, y, 0, 'glass', 'pane', N)
        awning(L, 0, W - 1, 3, rng)
    else:
        door(L, dx, 0, P)
        for x in range(1, W - 1):
            if abs(x - dx) >= 2: window(L, x, 0, 1, 2, P, lintel=True)
    # upper floors: one window per column pair
    cols = [x for x in range(1, W - 1) if (x - 1) % 2 == 0] if W >= 7 else list(range(1, W - 1))
    for f in range(1, F):
        y = 4 * f
        for x in cols:
            window(L, x, y, 1, 2, P, shutters=(f == 1 and W <= 6))
    roof_style = style
    gable_face(L, W, H, P, roof_style, 0, rng)
    gable_face(L, W, H, P, 'plain', D - 1, rng)
    gable_roof(L, W, D, H, P)
    # back windows
    for f in range(0, F):
        for x in range(1, W - 1, 2):
            L.set(x, 4 * f + 1, D - 1, 'glass', 'pane', N)
    return H


def awning(L, x0, x1, y, rng):
    a, b = rng.choice([('red_wool', 'white_wool'), ('green_wool', 'white_wool'), ('blue_wool', 'white_wool')])
    for x in range(x0, x1 + 1):
        L.set(x, y, -1, a if x % 2 == 0 else b, 'carpet')


def apartment(L, W, D, F, rng, P):
    """Late-19th-century block (Oude Noorden): flat facade, shops, cornice, mansard roof with dormers."""
    H = 4 * F
    walls(L, W, D, H, P)
    for x in range(W):
        if x % 4 == 1:
            door(L, x, 0, P)
        elif 0 < x < W - 1:
            for y in range(0, 3): L.set(x, y, 0, 'glass', 'pane', N)
    awning(L, 0, W - 1, 3, rng)
    for f in range(1, F):
        y = 4 * f
        for x in range(1, W - 1):
            if x % 4 != 0: window(L, x, y, 1, 2, P)
        if f == 2:
            for x in range(W // 2 - 1, W // 2 + 2):
                L.set(x, y - 1, -1, P['trim'], 'slab')
                L.set(x, y, -1, 'iron_bars', 'fence')
    # cornice
    for x in range(W):
        L.set(x, H, -1, P['trim'], 'stairstop', S)
        L.set(x, H, 0, P['trim'])
    # mansard: steep lower part with dormers, then a shallow slope to the ridge
    for x in range(W):
        for y in range(H + 1, H + 3):
            L.set(x, y, 1, P['roof'])
        L.set(x, H + 1, 0, P['roof'], 'stairs', S)
    for x in range(2, W - 2, 3):
        L.set(x, H + 1, 1, 'glass', 'pane', N)
        L.set(x, H + 2, 1, 'glass', 'pane', N)
        L.set(x, H + 3, 1, P['roof'], 'slab')
    rise = (D - 2) // 2
    for k in range(rise):
        y = H + 3 + k
        for x in range(W):
            L.set(x, y, 2 + k, P['roof'], 'stairs', S)
            L.set(x, y, D - 3 - k, P['roof'], 'stairs', N)
    for z in range(1, D - 1):
        for y in range(H, H + 3 + rise):
            pass
    for z in range(2, D - 2):
        for y in range(H, H + 3 + min(z - 2, D - 3 - z)):
            L.set(0, y, z, P['brick']); L.set(W - 1, y, z, P['brick'])
    # chimneys
    for x in (1, W - 2):
        for y in range(H + 3, H + 3 + rise + 2):
            L.set(x, y, D // 2, P['brick'])
    return H


def corner_house(L, W, rng, P, F=4):
    """Corner building: facades on local north and west, a turret with a copper roof on the corner, shops below."""
    H = 4 * F
    D = W
    walls(L, W, D, H, P)
    # second facade on x=0 (west): mirror openings
    for z in range(1, D - 1):
        for y in range(0, 3): L.set(0, y, z, 'glass', 'pane', W)
        for f in range(1, F):
            if z % 2 == 1:
                L.set(0, 4 * f, z, 'glass', 'pane', W); L.set(0, 4 * f + 1, z, 'glass', 'pane', W); L.set(0, 4 * f + 2, z, P['trim'])
    for y in range(3, H, 4):
        for z in range(D): L.set(0, y, z, P['band'])
    for x in range(1, W - 1):
        for y in range(0, 3): L.set(x, y, 0, 'glass', 'pane', N)
        for f in range(1, F):
            if x % 2 == 1: window(L, x, 4 * f, 1, 2, P)
    door(L, 2, 0, P)
    awning(L, 0, W - 1, 3, rng)
    for z in range(D):
        L.set(-1, 3, z, 'red_wool' if z % 2 == 0 else 'white_wool', 'carpet')
    # hipped roof
    for k in range(W // 2 + 1):
        y = H + k
        for i in range(k, W - k):
            for (x, z, f) in ((i, k, S), (i, W - 1 - k, N), (k, i, E), (W - 1 - k, i, W)):
                if L.get(x, y, z) is None: L.set(x, y, z, P['roof'], 'stairs', f)
    # turret on the corner, two floors higher, copper roof
    for y in range(0, H + 6):
        for (x, z) in ((-1, -1), (0, -1), (1, -1), (-1, 0), (-1, 1)):
            L.set(x, y, z, P['brick'] if y < 3 or y % 4 != 3 else P['band'])
    for f in range(1, F + 1):
        L.set(0, 4 * f, -1, 'glass', 'pane', N); L.set(-1, 4 * f, 0, 'glass', 'pane', W)
    for k, rr in enumerate([1, 1, 0, 0]):
        y = H + 6 + k
        for dx in range(-1 - rr, 2 + rr):
            for dz in range(-1 - rr, 2 + rr):
                if k < 2:
                    if abs(dx) == 1 + rr or abs(dz) == 1 + rr: L.set(dx - 0, y, dz - 0, 'oxidized_cut_copper')
                else:
                    L.set(dx, y, dz, 'oxidized_cut_copper')
    L.set(0, H + 10, 0, 'oxidized_cut_copper', 'fence')
    L.set(0, H + 11, 0, 'lightning', 'chain')
    return H


def warehouse(L, W, D, rng, P, F=5):
    """Harbour warehouse (pakhuis): stacked loading doors in the middle, small shuttered windows, hoist beam under the gable."""
    H = 3 * F + 1
    P = dict(P, brick=rng.choice(['brown_terracotta', 'bricks', 'red_terracotta']))
    for x in range(W):
        for z in range(D):
            L.set(x, -1, z, 'stone_bricks')
            if x in (0, W - 1) or z in (0, D - 1):
                for y in range(H): L.set(x, y, z, P['brick'])
    mid = W // 2
    for f in range(F):
        y = 3 * f
        for x in (mid - 1, mid):
            L.set(x, y, 0, 'spruce_planks', 'plate', N); L.set(x, y + 1, 0, 'spruce_planks', 'plate', N)
            L.set(x, y + 2, 0, 'stone_bricks')
        for x in (1, 2, W - 3, W - 2):
            if f > 0:
                L.set(x, y + 1, 0, 'iron_bars', 'pane', N)
                if P['shutter']: L.set(x, y + 1, -1, 'green_terracotta', 'plate', S)
    gable_face(L, W, H, P, rng.choice(['step', 'plain']), 0, rng)
    gable_face(L, W, H, P, 'plain', D - 1, rng)
    gable_roof(L, W, D, H, dict(P, roof='deepslate_tiles'))
    # hoist beam and chain
    top = H + W // 2 - 1
    L.set(mid, top, -1, 'spruce_log', 'cube')
    L.set(mid, top, -2, 'spruce_log', 'cube')
    for y in range(top - 6, top):
        L.set(mid, y, -2, 'chain', 'chain')
    return H


def church(L, rng):
    """Laurenskerk-like: brick hall church with stone buttresses and tall windows, square tower with a small copper top."""
    P = {'brick': 'bricks', 'trim': 'smooth_stone', 'band': 'calcite', 'roof': 'deepslate_tiles'}
    W, D, Hn = 15, 34, 13
    for x in range(W):
        for z in range(D):
            L.set(x, -1, z, 'stone_bricks')
            if x in (0, W - 1) or z in (0, D - 1):
                for y in range(Hn): L.set(x, y, z, P['brick'])
    for z in range(2, D - 1, 4):
        for side in (-1, W):
            for y in range(0, Hn - 2): L.set(side, y, z, 'stone_bricks')
            L.set(side, Hn - 2, z, 'stone_bricks', 'slab')
        for x in (0, W - 1):
            for y in range(3, 11):
                L.set(x, y, z + 2, 'glass', 'pane', W if x == 0 else E) if z + 2 < D - 1 else None
            L.set(x, 11, z + 2, 'smooth_stone') if z + 2 < D - 1 else None
    mid = (W - 1) / 2
    for x in range(W):
        d = min(x, W - 1 - x)
        y = Hn + d
        for z in range(0, D):
            L.set(x, y, z, P['roof'], 'slab' if abs(x - mid) < .6 else 'stairs', E if x < mid else W)
        for zz in (0, D - 1):
            for yy in range(Hn, y): L.set(x, yy, zz, P['brick'])
    # apse windows on the back
    for x in range(4, W - 4, 3):
        for y in range(3, 11): L.set(x, y, D - 1, 'glass', 'pane', S)
    # tower at the front, 11 wide, 46 high, stone corners and bands
    T, Ht = 11, 46
    tx0, tz0 = (W - T) // 2, -T + 1
    for x in range(T):
        for z in range(T):
            L.set(tx0 + x, -1, tz0 + z, 'stone_bricks')
            if x in (0, T - 1) or z in (0, T - 1):
                for y in range(Ht):
                    corner = x in (0, T - 1) and z in (0, T - 1)
                    L.set(tx0 + x, y, tz0 + z, 'stone_bricks' if corner or y % 10 == 9 else P['brick'])
    for y0 in (6, 16, 26, 36):
        for x in range(3, T - 3):
            for y in range(y0, y0 + (6 if y0 == 36 else 5)):
                L.set(tx0 + x, y, tz0, 'iron_bars' if y0 == 36 else 'glass', 'pane', N)
                L.set(tx0, y, tz0 + x, 'iron_bars' if y0 == 36 else 'glass', 'pane', W)
                L.set(tx0 + T - 1, y, tz0 + x, 'iron_bars' if y0 == 36 else 'glass', 'pane', E)
    for x in range(1, 3): pass
    L.set(tx0 + T // 2, 0, tz0, 'dark_oak_door_lower', 'door', N); L.set(tx0 + T // 2, 1, tz0, 'dark_oak_door_upper', 'door', N)
    for x in range(T):
        for z in range(T):
            if x in (0, T - 1) or z in (0, T - 1):
                L.set(tx0 + x, Ht, tz0 + z, 'stone_bricks', 'slab' if (x + z) % 2 else 'cube')
    for k, r in enumerate([3, 3, 2, 2, 1, 1, 0, 0, 0]):
        y = Ht + 1 + k
        c = T // 2
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if k < 2 and max(abs(dx), abs(dz)) == r or k >= 2:
                    L.set(tx0 + c + dx, y, tz0 + c + dz, 'oxidized_cut_copper')
    L.set(tx0 + T // 2, Ht + 10, tz0 + T // 2, 'oxidized_cut_copper', 'fence')
    return Ht + 10


def windmill(L, rng):
    """Brick tower mill with a staging, a thatch-dark cap and four lattice sails."""
    cx, cz = 0, 0
    for y in range(-1, 16):
        r = 4.6 - y * 0.09
        for x in range(-6, 7):
            for z in range(-6, 7):
                d = math.hypot(x, z)
                if y == -1 and d <= r: L.set(x, y, z, 'stone_bricks')
                elif r - 1 <= d <= r: L.set(x, y, z, 'bricks' if y > 0 else 'stone_bricks')
    for x in range(-6, 7):
        for z in range(-6, 7):
            d = math.hypot(x, z)
            if 4.2 < d <= 6.3: L.set(x, 6, z, 'dark_oak_planks', 'slab')
            if 5.6 < d <= 6.3: L.set(x, 7, z, 'dark_oak_planks', 'fence')
    L.set(0, 0, -4, 'dark_oak_door_lower', 'door', N); L.set(0, 1, -4, 'dark_oak_door_upper', 'door', N)
    L.set(0, 7, -4, 'dark_oak_door_lower', 'door', N); L.set(0, 8, -4, 'dark_oak_door_upper', 'door', N)
    for y in (3, 10, 13):
        L.set(-3, y, -2, 'glass', 'pane', W); L.set(3, y, 2, 'glass', 'pane', E)
    for k, r in enumerate([3.6, 3.4, 2.9, 2.2, 1.2]):
        for x in range(-4, 5):
            for z in range(-4, 5):
                if math.hypot(x, z * 1.15) <= r: L.set(x, 16 + k, z, 'dark_oak_planks')
    L.set(0, 18, -4, 'dark_oak_log'); L.set(0, 18, -5, 'dark_oak_log')
    hub = (0, 18, -6)
    for a in range(4):
        ang = a * math.pi / 2 + 0.35
        for t in range(1, 13):
            x = int(round(math.cos(ang) * t)); y = int(round(math.sin(ang) * t))
            L.set(x, 18 + y, -6, 'dark_oak_planks', 'fence')
            if t >= 3:
                px, py = int(round(-math.sin(ang))), int(round(math.cos(ang)))
                for s in (1, 2):
                    L.set(x + px * s, 18 + y + py * s, -6, 'white_wool' if t % 4 else 'dark_oak_planks', 'fence' if t % 4 == 0 else 'plate', N)
    L.set(*hub, 'dark_oak_log')
    return 23


def ruin(L, W, D, F, rng, P):
    """A row house after the 14 May 1940 bombing: burnt shell, jagged walls, rubble in front."""
    row_house(L, W, D, F, rng, P)
    H = 4 * F
    for x in range(-1, W + 1):
        cut = H - rng.randint(2, H) + (2 if x in (0, W - 1) else 0)
        for z in range(-2, D + 1):
            for y in range(max(0, cut), H + W):
                if L.get(x, y, z) is not None: L.set(x, y, z, None)
    for x in range(W):
        for z in range(1, D - 1):
            for y in range(0, H):
                b = L.get(x, y, z)
                if b and b[0] in ('glass',): L.set(x, y, z, None)
    for x in range(W):
        for z in range(0, D):
            b = L.get(x, 0, z)
            for y in range(0, H):
                b = L.get(x, y, z)
                if b and b[1] == 'pane': L.set(x, y, z, None)
                if b and b[0] == P['brick'] and rng.random() < 0.25: L.set(x, y, z, 'coal_block' if rng.random() < 0.3 else 'cracked_stone_bricks' if rng.random() < 0.2 else P['brick'])
    for x in range(-1, W + 1):
        for z in range(-3, 2):
            h = max(0, 2 - abs(z + 1) - (0 if rng.random() < .6 else 1))
            for y in range(0, h):
                L.set(x, y, z, rng.choice(['cobblestone', 'gravel', P['brick'], 'bricks']))
    for z in range(1, D - 1):
        for x in range(1, W - 1):
            if rng.random() < 0.5: L.set(x, 0, z, rng.choice(['gravel', 'cobblestone', 'coal_block']))


def tree(Wd, x, y, z, rng):
    h = rng.randint(4, 6)
    for k in range(h): Wd.set(x, y + k, z, 'oak_log')
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for dy in range(h - 2, h + 2):
                if abs(dx) + abs(dz) + max(0, dy - h) <= 3 and (dx, dz) != (0, 0) or dy >= h:
                    if abs(dx) + abs(dz) <= (2 if dy < h + 1 else 1) and Wd.get(x + dx, y + dy, z + dz) is None:
                        Wd.set(x + dx, y + dy, z + dz, 'oak_leaves', 'leaves')


# ---- the brush

def street(Wd, x0, z0, x1, z1, paving='cobblestone'):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            Wd.set(x, -1, z, paving)
            for y in range(-4, -1): Wd.set(x, y, z, 'dirt')


def brush(Wd, X0, Z0, X1, Z1, seed, bombed=0.0):
    """Lay out a quarter in the rectangle: main street along x (the campaign road), a cross street, a canal on the south edge
    with warehouses facing it, closed perimeter blocks of narrow lots, corner buildings, a church square and courtyard gardens."""
    rng = random.Random(seed)
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            Wd.set(x, -1, z, 'grass_block')
            for y in range(-4, -1): Wd.set(x, y, z, 'dirt')
    mz = (Z0 + Z1) // 2 - 6
    cx = (X0 + X1) // 2 + 4
    canal_z = Z1 - 9
    street(Wd, X0, mz - 4, X1, mz + 4, 'stone_bricks_road')        # main street (the campaign road, town paving)
    street(Wd, cx - 3, Z0, cx + 3, canal_z - 4, 'cobblestone')    # cross street
    street(Wd, X0, canal_z - 3, X1, canal_z - 1, 'cobblestone')   # quay
    # canal: quay walls, water, a bascule bridge on the cross street
    for x in range(X0, X1 + 1):
        for z in range(canal_z, canal_z + 6):
            for y in range(-4, 0): Wd.set(x, y, z, 'water' if y < -1 else None)
            Wd.set(x, -5, z, 'dirt')
        for y in range(-4, 0):
            Wd.set(x, y, canal_z - 1, 'stone_bricks'); Wd.set(x, y, canal_z + 6, 'stone_bricks')
        Wd.set(x, 0, canal_z - 1, 'stone_bricks', 'slab') if x % 6 else Wd.set(x, 0, canal_z - 1, 'dark_oak_planks', 'fence')
    for x in range(cx - 3, cx + 4):
        for z in range(canal_z - 1, canal_z + 7):
            Wd.set(x, -1, z, 'dark_oak_planks')
            if x in (cx - 3, cx + 3): Wd.set(x, 0, z, 'white_concrete', 'fence')
    for x in (cx - 3, cx + 3):
        for y in range(0, 7): Wd.set(x, y, canal_z - 2, 'white_concrete')
        Wd.set(x, 7, canal_z - 2, 'white_concrete');
    for x in range(cx - 3, cx + 4): Wd.set(x, 7, canal_z - 2, 'white_concrete')
    # lots along the main street (north and south sides) and the cross street
    def frontage(xa, xb, z_face, facing, depth, floors, kind_bias):
        x = xa
        while x <= xb:
            corner = x == xa or False
            w = rng.choice([5, 6, 6, 7, 7, 8]) if kind_bias != 'apartment' else rng.choice([12, 13, 16])
            if x + w - 1 > xb:
                w = xb - x + 1
                if w < 5: break
            P = palette(rng, kind_bias)
            if facing == N:
                L = Local(Wd, x, 0, z_face, 0)
            else:
                L = Local(Wd, x + w - 1, 0, z_face, 2)
            f = max(2, floors + rng.choice([-1, 0, 0, 1]))
            if bombed and rng.random() < bombed:
                ruin(L, w, depth, f, rng, P)
            elif kind_bias == 'apartment' and w >= 12:
                apartment(L, w, depth, f, rng, P)
            else:
                row_house(L, w, depth, f, rng, P, shop=rng.random() < 0.3)
            x += w
    # north side of main street: lots facing south (front on z = mz-5)
    frontage(X0 + 10, cx - 4, mz - 5, S, 11, 4, 'house')
    frontage(cx + 4, X1 - 10, mz - 5, S, 11, 4, 'apartment')
    # south side, facing north
    frontage(X0 + 10, cx - 4, mz + 5, N, 11, 3, 'house')
    frontage(cx + 4, X1 - 10, mz + 5, N, 11, 3, 'house')
    # corner buildings at the main crossing
    for (ox, oz, r) in ((cx - 4 - 9 + 1 + 9 - 1, mz - 5, 2), ):
        pass
    for (ox, oz, r) in ((X0 + 1, mz - 5, 2), (X1 - 1, mz + 5, 0)):
        pass
    # corner houses at the ends of the main street frontages
    Lc = Local(Wd, X0 + 9 - 8 + 0, 0, mz + 5, 0); corner_house(Lc, 9, rng, palette(rng))
    Lc2 = Local(Wd, X1 - 1, 0, mz - 5, 2); corner_house(Lc2, 9, rng, palette(rng))
    # warehouses facing the canal (front on the quay, facing south)
    x = X0 + 2
    while x + 9 < X1 - 2:
        if abs(x + 5 - cx) < 9: x += 9; continue
        w = rng.choice([9, 10, 11])
        L = Local(Wd, x + w - 1, 0, canal_z - 4, 2)
        if bombed and rng.random() < bombed:
            ruin(L, w, 12, 4, rng, palette(rng))
        else:
            warehouse(L, w, 12, rng, palette(rng), F=rng.choice([4, 5, 6]))
        x += w + 1
    # church square north-west with the church and trees
    sq_x, sq_z = X0 + 6, Z0 + 4
    for x in range(sq_x - 2, sq_x + 30):
        for z in range(sq_z - 2, mz - 6):
            Wd.set(x, -1, z, 'polished_andesite' if (x + z) % 2 else 'andesite')
    Lch = Local(Wd, sq_x + 34, 0, sq_z + 1, 1)
    church(Lch, rng)
    for k in range(4): tree(Wd, sq_x + 2 + k * 7, 0, mz - 9, rng)
    # courtyard gardens behind the south frontage
    for k in range(6):
        tree(Wd, X0 + 16 + k * 9, 0, mz + 18, rng)
    # street lamps
    for x in range(X0 + 4, X1, 10):
        for z in (mz - 4, mz + 4):
            for y in range(0, 3): Wd.set(x, y, z, 'dark_oak_planks', 'fence')
            Wd.set(x, 3, z, 'lantern', 'lantern')


def export(Wd, name, note, cams=None):
    xs = [k[0] for k in Wd.b]; ys = [k[1] for k in Wd.b]; zs = [k[2] for k in Wd.b]
    cx, cz, y0 = (min(xs) + max(xs)) // 2, (min(zs) + max(zs)) // 2, min(ys)
    blocks, shapes = [], ['cube', 'slab', 'slabtop', 'stairs', 'stairstop', 'pane', 'plate', 'fence', 'lantern', 'chain', 'carpet', 'leaves', 'door']
    bidx = {}
    out = []
    for (x, y, z), (b, s, f) in Wd.b.items():
        if b not in bidx: bidx[b] = len(blocks); blocks.append(b)
        out += [x - cx, y - y0, z - cz, bidx[b], shapes.index(s), f]
    v = {'name': name, 'note': note, 'blocks': blocks, 'v': out, 'size': [max(xs) - min(xs) + 1, max(ys) - y0 + 1, max(zs) - min(zs) + 1]}
    if cams:
        v['cams'] = {k: [[p[0] - cx, p[1] - y0, p[2] - cz], [t[0] - cx, t[1] - y0, t[2] - cz]] for k, (p, t) in cams.items()}
    return v


def base_plot(Wd, x0, z0, x1, z1, paving='cobblestone'):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            Wd.set(x, -1, z, paving if z < 0 else 'grass_block')
            Wd.set(x, -2, z, 'dirt')


def main(out):
    views = []
    rng = random.Random(7)
    # catalogue sheets: each type in a few variants side by side on a street
    def sheet(name, note, builders, gap=2, depth=11):
        Wd = World()
        x = 0
        items = []
        for bld in builders:
            items.append((x, bld))
            x += bld[0] + gap
        base_plot(Wd, -3, -6, x + 1, depth + 3)
        for (x0, (w, fn)) in items:
            fn(Local(Wd, x0, 0, 0, 0))
        views.append(export(Wd, name, note))
    P = lambda s: palette(random.Random(s))
    sheet('联排山墙屋', '窄面宽砖砌联排住宅（5–8 格面宽，3–4 层）：阶梯山墙、钟形山墙、颈形山墙、普通三角山墙；白色石带、白窗楣、木百叶窗',
          [(6, lambda L: row_house(L, 6, 11, 3, random.Random(1), P(11), 'step')),
           (7, lambda L: row_house(L, 7, 11, 4, random.Random(2), P(12), 'bell')),
           (6, lambda L: row_house(L, 6, 11, 4, random.Random(3), P(13), 'neck')),
           (5, lambda L: row_house(L, 5, 11, 3, random.Random(4), P(14), 'plain', shop=True)),
           (8, lambda L: row_house(L, 8, 11, 4, random.Random(5), P(15), 'step', shop=True)),
           (7, lambda L: row_house(L, 7, 11, 3, random.Random(6), P(16), 'bell'))], gap=0)
    sheet('公寓街区与街角楼', '19 世纪末公寓楼（底层商铺 + 遮阳篷、檐口、曼萨德屋顶带老虎窗、铁艺阳台）和带铜顶角楼的街角商住楼',
          [(13, lambda L: apartment(L, 13, 12, 4, random.Random(21), P(21))),
           (16, lambda L: apartment(L, 16, 12, 5, random.Random(22), P(22))),
           (10, lambda L: corner_house(Local(L.w, L.ox + 1, 0, 0, 0), 9, random.Random(23), P(23)))], gap=3, depth=12)
    sheet('码头仓库', '港口货栈（pakhuis）：中间一列层层叠叠的装卸门、小百叶窗、山墙下的吊货横梁和铁链',
          [(10, lambda L: warehouse(L, 10, 14, random.Random(31), P(31), 5)),
           (9, lambda L: warehouse(L, 9, 14, random.Random(32), P(32), 6)),
           (11, lambda L: warehouse(L, 11, 14, random.Random(33), P(33), 4))], gap=1, depth=14)
    # landmarks
    Wd = World(); base_plot(Wd, -16, -16, 30, 40, 'polished_andesite'); church(Local(Wd, 0, 0, 0, 0), random.Random(41))
    views.append(export(Wd, '大教堂', '参照劳伦斯教堂（Laurenskerk，1940 年轰炸后唯一残存的中世纪建筑）：砖砌厅堂、石扶壁、高窗、46 格方塔与铜顶'))
    Wd = World(); base_plot(Wd, -12, -12, 12, 12, 'grass_block'); windmill(Local(Wd, 0, 0, 0, 0), random.Random(51))
    views.append(export(Wd, '风车', '城郊塔式风车：砖塔、木平台和栏杆、深色木帽、四片格栅风帆'))
    Wd = World(); base_plot(Wd, -3, -6, 30, 14)
    for k, (w, f) in enumerate([(6, 3), (7, 4), (6, 4), (6, 3)]):
        ruin(Local(Wd, k * 7, 0, 0, 0), w, 11, f, random.Random(60 + k), P(60 + k))
    views.append(export(Wd, '轰炸后废墟', '1940 年 5 月 14 日轰炸后的样子（可选）：烧空的外壳、参差的断墙、焦黑砖块、街上瓦砾'))
    # the brush: one quarter, intact and after the bombing
    mz = 92 // 2 - 6
    cams = {'over': ((96, 70, 150), (58, 4, 40)), 'street': ((4, 6, mz + 1), (60, 8, mz)), 'canal': ((40, 7, 92 - 9 + 3), (90, 5, 92 - 9 - 6))}
    Wd = World(); brush(Wd, 0, 0, 120, 92, seed=3)
    views.append(export(Wd, '笔刷生成街区', '笔刷在 120×92 的范围里自动排版：主街（战役道路，石铺）、十字街、南侧运河与码头仓库、白色吊桥、窄地块联排屋、公寓楼、街角楼、教堂广场、路灯和行道树', cams))
    Wd = World(); brush(Wd, 0, 0, 120, 92, seed=3, bombed=0.55)
    views.append(export(Wd, '同一街区（轰炸后）', '同一份排版，约一半建筑换成废墟：战役前线附近的城市可以用这一档', cams))
    json.dump({'views': views}, open(out, 'w'), separators=(',', ':'))
    for v in views: print(v['name'], len(v['v']) // 6, 'blocks', v['size'])


if __name__ == '__main__':
    main(sys.argv[1])
