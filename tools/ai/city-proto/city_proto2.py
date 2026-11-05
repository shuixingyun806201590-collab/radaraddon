#!/usr/bin/env python3
"""City brush prototype v2 (user 10-31 "细节不够 太粗糙了"): pre-1940 Rotterdam buildings at detail-build fidelity - recessed
windows with sills, shutters and flower boxes, quoins, anchors, pilasters, bay windows, balconies, bracketed cornices, coped and
finialed gables, dormers, chimneys, shopfronts with striped awnings; streets with kerbs, tram rails and poles, trees, benches;
a canal with quay walls, bollards, chains and boats. Every shape is a vanilla block (stairs, slabs, walls, trapdoors, panes,
fences, chains, buttons, lanterns, leaves). Preview only: the game version is Java."""
import json, math, random, sys

N, E, S, W = 0, 1, 2, 3
SHAPES = ['cube', 'slab', 'slabtop', 'stairs', 'stairstop', 'pane', 'plate', 'fence', 'lantern', 'chain', 'carpet', 'leaves', 'door',
          'wallpost', 'button', 'trapdoor_top', 'rail', 'chainx', 'hanging', 'glass', 'flowerbox', 'trapdoor_bottom']


class World:
    def __init__(self):
        self.b = {}

    def set(self, x, y, z, block, shape='cube', f=0):
        if block is None: self.b.pop((x, y, z), None)
        else: self.b[(x, y, z)] = (block, shape, f)

    def get(self, x, y, z):
        return self.b.get((x, y, z))


class Local:
    """Building frame: facade plane local z=0 facing local north (-z), x along the facade, y=0 ground floor."""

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

    def fill(self, x0, y0, z0, x1, y1, z1, block, shape='cube', f=0):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1): self.set(x, y, z, block, shape, f)


def _palette(rng, kind='house'):
    brick = rng.choice(['bricks', 'bricks', 'bricks', 'red_terracotta', 'red_terracotta', 'brown_terracotta'] + (['mud_bricks'] if kind == 'apartment' else ['bricks']))
    return {
        'brick': brick,
        'stone': rng.choice(['calcite', 'smooth_stone', 'quartz_block']),
        'plinth': rng.choice(['stone_bricks', 'polished_andesite']),
        'roof': rng.choice(['deepslate_tiles', 'deepslate_tiles', 'roof_red']),
        'door': rng.choice(['dark_oak_door', 'spruce_door', 'jungle_door']),
        'shutter': rng.choice(['warped_trapdoor', 'crimson_trapdoor', 'dark_oak_trapdoor', None]),
        'inside': rng.random(),
        'flowers': rng.random() < 0.45,
        'awning': rng.choice([('crimson_trapdoor', 'birch_trapdoor'), ('warped_trapdoor', 'birch_trapdoor'), ('dark_oak_trapdoor', 'birch_trapdoor')]),
    }


def palette(rng, kind='house'):
    # Create's framed wooden windows and cut limestone dressings for many houses, picked from an existing draw so the
    # random sequence (and every layout built from it) stays the same
    P = _palette(rng, kind)
    k = int(P['inside'] * 1000) % 5
    P['win'] = ['glass', 'create:oak_window', 'create:spruce_window', 'create:dark_oak_window', 'create:oak_window'][k]
    if P['stone'] == 'smooth_stone' and k in (1, 3): P['stone'] = 'create:cut_limestone'
    return P


def inside(rng, P):
    r = rng.random()
    return 'white_wool' if r < 0.22 else 'interior_lit' if r < 0.3 else 'interior'


# ---- facade modules

def window(L, x, y, w, h, P, rng, sill=True, shutters=False, box=False, arch='band'):
    """Recessed sash window: opening x..x+w-1, y..y+h-1; glass one block in, a dark room or curtains behind it."""
    for i in range(w):
        back = inside(rng, P)
        for j in range(h):
            L.set(x + i, y + j, 0, None)
            L.set(x + i, y + j, 1, P.get('win', 'glass'), 'glass', N)
            L.set(x + i, y + j, 2, back)
        if arch == 'band':
            L.set(x + i, y + h, 0, P['stone'])
        elif arch == 'arch':
            L.set(x + i, y + h, 0, P['stone'], 'stairstop', S if w == 1 else (E if i == 0 else W) if w == 2 else S)
        if sill:
            L.set(x + i, y - 1, -1, 'flowerbox' if box else P['stone'], 'flowerbox' if box else 'slabtop', S)
    if shutters and P['shutter']:
        for j in range(h):
            L.set(x - 1, y + j, -1, P['shutter'], 'plate', S)
            L.set(x + w, y + j, -1, P['shutter'], 'plate', S)


def door(L, x, P, rng, transom=True):
    L.set(x, 0, 0, None); L.set(x, 1, 0, None)
    L.set(x, 0, 1, P['door'] + '_lower', 'door', N)
    L.set(x, 1, 1, P['door'] + '_upper', 'door', N)
    L.set(x, 0, 2, 'interior'); L.set(x, 1, 2, 'interior')
    if transom:
        L.set(x, 2, 0, None); L.set(x, 2, 1, 'glass', 'glass', N); L.set(x, 2, 2, 'interior_lit')
    L.set(x, 3, 0, P['stone'])
    L.set(x, 0, -1, P['plinth'], 'slab')          # door step
    L.set(x, 2, -1, 'lantern', 'hanging') if rng.random() < 0.4 else None


def shopfront(L, x0, x1, P, rng, door_x):
    """Ground-floor shop: dark oak frame and pilasters, three-high display glass, a fascia, a striped trapdoor awning."""
    for x in range(x0, x1 + 1):
        for y in range(0, 3):
            L.set(x, y, 0, None)
            L.set(x, y, 1, 'glass', 'glass', N)
            L.set(x, y, 2, 'interior_lit' if y > 0 else 'dark_oak_planks')
        L.set(x, 0, 1, 'dark_oak_planks', 'slab')      # stall riser behind the glass
        L.set(x, 3, 0, 'dark_oak_planks')               # fascia
        a, b = P['awning']
        L.set(x, 3, -1, a if (x - x0) % 2 == 0 else b, 'trapdoor_top', S)
    for x in (x0 - 1, x1 + 1):
        for y in range(0, 4): L.set(x, y, 0, 'stripped_dark_oak_log')
    L.set(door_x, 0, 1, P['door'] + '_lower', 'door', N); L.set(door_x, 1, 1, P['door'] + '_upper', 'door', N)
    L.set(door_x, 0, 0, None); L.set(door_x, 1, 0, None)


def quoins(L, x, y0, y1, P):
    for y in range(y0, y1 + 1):
        L.set(x, y, 0, P['stone'] if (y // 2) % 2 == 0 else P['brick'])


def anchors(L, W, y, P):
    for x in (1, W - 2):
        if L.get(x, y, 0) and L.get(x, y, 0)[0] == P['brick']:
            L.set(x, y, -1, 'polished_blackstone_button', 'button', S)


def shell(L, W, D, H, P):
    for x in range(W):
        for z in range(D):
            L.set(x, -1, z, P['plinth'])
            if x in (0, W - 1) or z in (0, D - 1):
                for y in range(0, H): L.set(x, y, z, P['brick'])
    for x in range(W):
        L.set(x, 0, 0, P['plinth'])                    # stone plinth course
        L.set(x, 0, D - 1, P['plinth'])


def gable(L, W, H, P, style, z, front, rng):
    """Front or back gable over the eaves line H: stepped (trap), bell (klok), neck (hals) or a plain triangle with eaves."""
    mid = (W - 1) / 2
    half = W // 2
    tops = []
    for x in range(W):
        d = min(x, W - 1 - x)
        if style == 'step':
            top = H + 2 * (d + 1) - 1
        elif style == 'bell':
            t = d / max(1, half)
            top = H + int(round((half + 2) * (0.3 + 0.7 * math.sin(t * math.pi / 2) ** 2)))
        elif style == 'neck':
            top = H + (half + 2 if d >= half - 1 else 1)
        else:
            top = H + d
        tops.append(top)
        for y in range(H, top + 1): L.set(x, y, z, P['brick'])
    if not front:
        return tops
    for x in range(W):
        d = min(x, W - 1 - x)
        top = tops[x]
        if style == 'step':
            L.set(x, top + 1, z, P['stone'], 'slab')
            outer = x == 0 or x == W - 1 or tops[x - 1] != top if 0 < x < W - 1 else True
            if d < half - 1 and (x == 0 or x == W - 1 or tops[x - (1 if x < mid else -1)] < top):
                L.set(x, top + 1, z, P['stone'], 'wallpost')
            L.set(x, top, z - 1 if False else z, P['brick'])
        elif style == 'bell':
            L.set(x, top, z, P['stone'])
            L.set(x, top + 1, z, P['stone'], 'slab')
            if d == 0:
                L.set(x, top + 1, z, P['stone'], 'wallpost')
        elif style == 'neck':
            neck = d >= half - 1
            if not neck:
                L.set(x, top + 1, z, P['stone'], 'stairs', E if x < mid else W)   # scroll shoulders
            else:
                L.set(x, top, z, P['stone'])
                L.set(x, top + 1, z, P['stone'], 'slab')
        else:
            L.set(x, top + 1, z, P['roof'], 'stairs', E if x < mid else W)
            L.set(x, top + 1, z - 1, P['roof'], 'stairs', E if x < mid else W)    # eaves overhang over the gable
    # attic window, hoist beam and hook, crowning finial
    cx = int(mid)
    ws = 2 if W % 2 == 0 else 1
    for i in range(ws):
        L.set(cx + i, H + 1, 0, None); L.set(cx + i, H + 1, 1, 'glass', 'glass', N); L.set(cx + i, H + 1, 2, 'interior')
        L.set(cx + i, H + 2, 0, P['stone'], 'stairstop', S)
    peak = max(tops)
    if style in ('step', 'bell', 'neck'):
        L.set(cx, peak - 1, -1, 'spruce_log'); L.set(cx, peak - 1, -2, 'spruce_log', 'fence')
        L.set(cx, peak - 2, -2, 'chain', 'chain'); L.set(cx, peak - 3, -2, 'chain', 'chain')
    if style == 'neck':
        L.set(cx, peak + 2, z, P['stone'], 'wallpost')
    return tops


def gable_roof(L, W, D, H, P, tops_front):
    """Ridge front-to-back between party walls, a ridge cap, two chimneys on the party walls."""
    mid = (W - 1) / 2
    for x in range(W):
        d = min(x, W - 1 - x)
        y = H + d
        for z in range(1, D):
            L.set(x, y, z, P['roof'], 'slab' if abs(x - mid) < .6 else 'stairs', E if x < mid else W)
            for yy in range(H, y):
                if x in (0, W - 1): L.set(x, yy, z, P['brick'])
        for z in (0, D - 1):                # close both gable ends under the slope (the street gable is built over this)
            for yy in range(H, y):
                if L.get(x, yy, z) is None: L.set(x, yy, z, P['brick'])
        if W % 2 == 0 and abs(x - mid) < 1:
            for z in range(1, D): L.set(x, y + 1, z, P['roof'], 'slab')
    for (x, z) in ((0, D // 2 + 1), (W - 1, 3)):
        top = H + 3
        for y in range(H, top + 1): L.set(x, y, z, P['brick'])
        L.set(x, top + 1, z, P['plinth'], 'slab')


def row_house(L, W, D, F, rng, P, style=None, shop=False):
    H = 4 * F
    shell(L, W, D, H, P)
    style = style or rng.choice(['step', 'bell', 'neck', 'step', 'plain'])
    dx = 1 if rng.random() < 0.5 or W <= 5 else W - 2
    if shop and W >= 6:
        shopfront(L, 1, W - 2, P, rng, dx)
    else:
        door(L, dx, P, rng)
        wx = 3 if dx == 1 else 1
        ww = 2 if W - 3 >= 4 else 1
        window(L, wx, 1, ww, 2, P, rng, sill=True, box=P['flowers'])
    for y in range(3, H, 4):                                   # white speklagen bands at every floor line
        for x in range(W):
            b = L.get(x, y, 0)
            if b and b[0] == P['brick']: L.set(x, y, 0, P['stone'])
    # upper floors: 2 windows (or 3 on wide fronts), shutters on the first floor, flower boxes on some
    cols = [(1, 1), (W - 2, 1)] if W in (5, 6) else [(1, 2), (W - 3, 2)] if W in (7, 8) else [(1, 2), (W // 2 - 1, 2), (W - 3, 2)]
    if W == 7: cols = [(1, 1), (3, 1), (5, 1)]
    for f in range(1, F):
        base = 4 * f
        for (x, w) in cols:
            window(L, x, base, w, 2, P, rng, sill=True, shutters=(f == 1 and w == 1), box=(f == 1 and P['flowers']), arch='arch' if f == F - 1 and style == 'plain' else 'band')
        anchors(L, W, base + 2, P)
    quoins(L, 0, 1, H - 1, P); quoins(L, W - 1, 1, H - 1, P)
    tops = gable(L, W, H, P, style, 0, True, rng)
    gable(L, W, H, P, 'plain', D - 1, False, rng)
    gable_roof(L, W, D, H, P, tops)
    for f in range(0, F):                                      # rear windows
        for x in range(1, W - 1, 3):
            L.set(x, 4 * f + 1, D - 1, P.get('win', 'glass'), 'glass', N); L.set(x, 4 * f + 2, D - 1, P.get('win', 'glass'), 'glass', N)
    return H


def rear_windows(L, D, rows, xs, block='glass'):
    """Windows in the back wall (z = D - 1); only where that wall is plain masonry."""
    for (y0, y1) in rows:
        for x in xs:
            for y in range(y0, y1 + 1):
                b = L.get(x, y, D - 1)
                if b and b[1] == 'cube' and 'glass' not in b[0]: L.set(x, y, D - 1, block, 'glass', S)


def apartment(L, W, D, F, rng, P):
    """Late-19th-century block (Oude Noorden): shops below, stone pilasters, a bay window, balconies, a bracketed cornice, a mansard
    with pedimented dormers and chimneys."""
    FH = 5
    H = 4 + FH * (F - 1)
    shell(L, W, D, H, P)
    bays = [x for x in range(1, W - 1, 3)]
    # ground floor shops between stone piers
    for i, x in enumerate(bays):
        x1 = min(x + 1, W - 2)
        shopfront(L, x, x1, P, rng, x if i % 2 == 0 else x1)
        if x + 2 < W - 1:
            for y in range(0, 4): L.set(x + 2, y, 0, P['plinth'])
    for x in range(W): L.set(x, 4, 0, P['stone'])                  # string course over the shops
    # upper floors
    for f in range(1, F):
        base = 4 + FH * (f - 1)
        for x in range(1, W - 1):
            if (x - 1) % 3 != 2:
                window(L, x, base + 1, 1, 3, P, rng, sill=True, arch='arch' if f == 1 else 'band', box=(f == 2 and P['flowers'] and x % 2))
        for x in range(0, W, 3):
            for y in range(base, base + FH):
                L.set(x, y, -1, P['stone'], 'wallpost')               # pilasters
        for x in range(W):
            if L.get(x, base + FH - 1, 0) and L.get(x, base + FH - 1, 0)[0] == P['brick'] and (f % 2 == 0):
                L.set(x, base + FH - 1, 0, P['stone'])
    # bay window (erker) over the middle shops, floors 1-2, with its own lead roof
    mx = W // 2 - 1
    top_bay = 4 + FH * 2
    for x in range(mx, mx + 3):
        for y in range(5, top_bay):
            L.set(x, y, -1, 'glass', 'glass', N) if x == mx + 1 or (y - 5) % FH in (1, 2, 3) else L.set(x, y, -1, P['stone'])
            L.set(x, y, 0, None) if x == mx + 1 else None
        L.set(x, 4, -1, P['stone'], 'stairstop', N)
        L.set(x, top_bay, -1, 'deepslate_tiles', 'stairs', S)
    for y in range(5, top_bay):
        L.set(mx + 1, y, 0, 'interior') if (y - 5) % FH in (1, 2, 3) else None
    # balconies on floor 3 at the ends
    if F >= 4:
        base = 4 + FH * 2
        for x0 in (1, W - 3):
            for x in range(x0, x0 + 2):
                L.set(x, base, -1, P['stone'], 'slab')
                L.set(x, base + 1, -1, 'iron_bars', 'pane', N)
            L.set(x0 - 1 if x0 > 1 else x0, base, -2, None)
    # bracketed cornice
    for x in range(W):
        L.set(x, H, -1, P['stone'], 'stairstop', S)
        L.set(x, H + 1, -1, P['stone'], 'slab')
        L.set(x, H, 0, P['stone']); L.set(x, H + 1, 0, P['stone'])
        if x % 2 == 0: L.set(x, H - 1, -1, P['stone'], 'stairstop', S)
    # mansard: steep tiled face with pedimented dormers, then a shallow slope to the ridge
    for x in range(W):
        for y in range(H + 2, H + 5): L.set(x, y, 1, P['roof'])
        L.set(x, H + 2, 0, P['roof'], 'stairs', S)
    for x in range(2, W - 2, 3):
        L.set(x, H + 3, 0, P['roof'] if False else 'glass', 'glass', N); L.set(x, H + 3, 1, 'interior')
        L.set(x - 1, H + 3, 0, P['stone']); L.set(x + 1, H + 3, 0, P['stone'])
        L.set(x - 1, H + 4, 0, P['stone'], 'stairs', E); L.set(x + 1, H + 4, 0, P['stone'], 'stairs', W); L.set(x, H + 4, 0, P['stone'])
        L.set(x, H + 5, 0, P['stone'], 'slab')
    # rear: the wall rises to the cornice line, a steep tiled face and an eave mirror the front (no open box behind)
    for x in range(W):
        for y in range(H, H + 2): L.set(x, y, D - 1, P['brick'])
        for y in range(H + 2, H + 5): L.set(x, y, D - 2, P['roof'])
        L.set(x, H + 2, D - 1, P['roof'], 'stairs', N)
    for z in range(1, D - 1):
        for y in range(H, H + 2):
            L.set(0, y, z, P['brick']); L.set(W - 1, y, z, P['brick'])
    rise = (D - 2) // 2 - 1
    for k in range(rise):
        y = H + 5 + k
        for x in range(W):
            L.set(x, y, 2 + k, P['roof'], 'stairs', S)
            L.set(x, y, D - 3 - k, P['roof'], 'stairs', N)
    if (D - 4) % 2 == 1:
        for x in range(W): L.set(x, H + 5 + rise, 2 + rise, P['roof'], 'slab')
    for z in range(1, D - 1):
        for y in range(H + 2, H + 5 + max(0, min(z - 2, D - 3 - z))):
            L.set(0, y, z, P['brick']); L.set(W - 1, y, z, P['brick'])
    for x in (2, W - 3):
        for y in range(H + 4, H + 7 + rise): L.set(x, y, D // 2, P['brick'])
        L.set(x, H + 7 + rise, D // 2, P['plinth'], 'slab')
    rear_windows(L, D, [(1, 2)] + [(4 + FH * k + 1, 4 + FH * k + 3) for k in range(F - 1)], range(2, W - 2, 3), P.get('win', 'glass'))
    return H


def corner_house(L, W, rng, P, F=4):
    """Corner shop-house: facades on local north and west, shops on both, a three-sided turret with a copper cap on the corner."""
    H = 4 * F
    D = W
    shell(L, W, D, H, P)
    # north facade
    shopfront(L, 2, W - 3, P, rng, 3)
    for f in range(1, F):
        for x in range(2, W - 1, 2): window(L, x, 4 * f, 1, 2, P, rng, shutters=False, box=(f == 1 and P['flowers']))
    for y in range(3, H, 4):
        for x in range(W):
            b = L.get(x, y, 0)
            if b and b[0] == P['brick']: L.set(x, y, 0, P['stone'])
    # west facade through a rotated frame
    Lw = Local(L.w, *L.xf(0, D - 1), L.oy, 0); Lw.oy = L.oy; Lw.r = (L.r + 3) % 4
    Lw.ox, Lw.oz = L.xf(0, D - 1)
    shopfront(Lw, 2, D - 3, P, rng, D - 4)
    for f in range(1, F):
        for x in range(2, D - 1, 2): window(Lw, x, 4 * f, 1, 2, P, rng)
    for y in range(3, H, 4):
        for x in range(D):
            b = Lw.get(x, y, 0)
            if b and b[0] == P['brick']: Lw.set(x, y, 0, P['stone'])
    # hipped roof with an overhang: the eave ring and the first course both sit on the wall top
    for k in range(-1, W // 2 + 1):
        y = H + max(k, 0)
        for i in range(k, W - k):
            for (x, z, f) in ((i, k, S), (i, W - 1 - k, N), (k, i, E), (W - 1 - k, i, W)):
                if 0 <= k or True:
                    if L.get(x, y, z) is None or k == -1: L.set(x, y, z, P['roof'], 'stairs', f)
    # turret on the corner
    T = [(-1, -1), (0, -1), (1, -1), (-1, 0), (-1, 1)]
    for y in range(0, H + 4):
        for (x, z) in T:
            if y in (1, 2) and (x, z) == (-1, -1):
                L.set(x, y, z, 'glass', 'glass', N)
            else:
                L.set(x, y, z, P['stone'] if y % 4 == 3 else P['brick'])
    for f in range(1, F + 1):
        for (x, z, ff) in ((0, -1, N), (-1, 0, W), (-1, -1, N)):
            L.set(x, 4 * f + 1, z, 'glass', 'glass', ff); L.set(x, 4 * f + 2, z, 'glass', 'glass', ff)
    for k, r in enumerate([2, 2, 1, 1, 0]):
        y = H + 4 + k
        for dx in range(-1 - r, 2 + r - 1):
            for dz in range(-1 - r, 2 + r - 1):
                if max(abs(dx), abs(dz)) <= r + 0:
                    L.set(dx, y, dz, 'oxidized_cut_copper', 'stairs' if max(abs(dx), abs(dz)) == r and k % 2 == 1 and r > 0 else 'cube',
                          N if dz == -r else S if dz == r else W if dx == -r else E)
    L.set(0, H + 9, 0, 'oxidized_cut_copper', 'wallpost'); L.set(0, H + 10, 0, 'lightning', 'chain')
    return H


def warehouse(L, W, D, rng, P, F=5):
    """Harbour warehouse (pakhuis): arched loading doors stacked in the middle bay, barred windows with shutters, stone quoins,
    a stepped or plain gable, the hoist beam with chain and hook under the peak."""
    FH = 3
    H = FH * F + 1
    P = dict(P, brick=rng.choice(['brown_terracotta', 'bricks', 'red_terracotta', 'bricks']))
    shell(L, W, D, H, P)
    mid = W // 2
    for f in range(F):
        y = FH * f
        for x in (mid - 1, mid):
            for yy in (y, y + 1):
                L.set(x, yy, 0, None)
                L.set(x, yy, 1, 'spruce_trapdoor' if f else 'spruce_planks', 'plate', N)
                L.set(x, yy, 2, 'interior')
            L.set(x, y + 2, 0, P['stone'], 'stairstop', E if x == mid - 1 else W)
        for x in (1, 2, W - 3, W - 2):
            if f > 0 and x not in (mid - 1, mid):
                L.set(x, y + 1, 0, None); L.set(x, y + 1, 1, 'iron_bars', 'pane', N); L.set(x, y + 1, 2, 'interior')
                L.set(x, y + 2, 0, P['stone'])
                if P['shutter']: L.set(x, y + 1, -1, P['shutter'], 'plate', S)
    quoins(L, 0, 0, H - 1, P); quoins(L, W - 1, 0, H - 1, P)
    for x in range(W): L.set(x, H - 1, 0, P['stone'])
    style = rng.choice(['step', 'plain', 'step'])
    tops = gable(L, W, H, P, style, 0, True, rng)
    gable(L, W, H, P, 'plain', D - 1, False, rng)
    gable_roof(L, W, D, H, dict(P, roof='deepslate_tiles'), tops)
    for f in range(1, F):
        for x in range(1, W - 1, 3): L.set(x, FH * f + 1, D - 1, 'iron_bars', 'pane', N)
    return H


def church(L, rng):
    """Laurenskerk-like: brick hall church with stepped stone buttresses and tall tracery windows, a square tower with stone corner
    piers, belfry louvres, clock faces and a small copper lantern."""
    P = {'brick': 'bricks', 'stone': 'smooth_stone', 'plinth': 'stone_bricks', 'roof': 'deepslate_tiles'}
    W, D, Hn = 17, 36, 14
    for x in range(W):
        for z in range(D):
            L.set(x, -1, z, 'stone_bricks')
            if x in (0, W - 1) or z in (0, D - 1):
                for y in range(Hn): L.set(x, y, z, 'bricks' if y > 0 else 'stone_bricks')
    for z in range(2, D - 2, 4):
        for side, ff in ((-1, E), (W, W)):
            for y in range(0, Hn - 1):
                L.set(side, y, z, 'stone_bricks')
            for y in range(0, 5): L.set(side + (-1 if side < 0 else 1), y, z, 'stone_bricks')
            L.set(side + (-1 if side < 0 else 1), 5, z, 'stone_bricks', 'stairs', ff)
            L.set(side, Hn - 1, z, 'stone_bricks', 'wallpost'); L.set(side, Hn, z, 'stone_bricks', 'wallpost')
        for x, ff in ((0, W), (W - 1, E)):
            zz = z + 2
            if zz < D - 1:
                for y in range(3, 12):
                    L.set(x, y, zz, 'glass', 'glass', ff)
                L.set(x, 12, zz, 'smooth_stone', 'stairstop', ff)
                L.set(x, 2, zz, 'smooth_stone', 'slabtop')
                for y in (6, 9): L.set(x, y, zz, 'smooth_stone')
    mid = (W - 1) / 2
    for x in range(-1, W + 1):
        d = min(x, W - 1 - x) + 1
        y = Hn + d - 1
        for z in range(0, D):
            L.set(x, y, z, P['roof'], 'slab' if abs(x - mid) < .6 else 'stairs', E if x < mid else W)
        for zz in (0, D - 1):
            for yy in range(Hn, y):
                if 0 <= x < W: L.set(x, yy, zz, P['brick'])
    for x in range(5, W - 5, 3):
        for y in range(3, 12): L.set(x, y, D - 1, 'glass', 'glass', S)
        L.set(x, 12, D - 1, 'smooth_stone', 'stairstop', S)
    for z in range(4, D - 2, 6):
        L.set(int(mid), Hn + W // 2 + 1, z, 'stone_bricks', 'wallpost')
    # tower
    T, Ht = 13, 50
    tx0, tz0 = (W - T) // 2, -T + 1
    for x in range(T):
        for z in range(T):
            L.set(tx0 + x, -1, tz0 + z, 'stone_bricks')
            if x in (0, T - 1) or z in (0, T - 1):
                for y in range(Ht):
                    corner = (x in (0, 1, T - 2, T - 1)) and (z in (0, 1, T - 2, T - 1))
                    L.set(tx0 + x, y, tz0 + z, 'stone_bricks' if corner or y % 12 == 11 else P['brick'])
    for x in range(T):
        for y in range(Ht):
            if x in (0, T - 1) and y % 12 == 11:
                pass
    for y0, h in ((6, 6), (18, 6), (30, 7)):
        for i in range(4, T - 4):
            for y in range(y0, y0 + h):
                for (xx, zz, ff) in ((tx0 + i, tz0, N), (tx0, tz0 + i, W), (tx0 + T - 1, tz0 + i, E)):
                    L.set(xx, y, zz, 'glass' if y0 < 30 else 'spruce_trapdoor', 'glass' if y0 < 30 else 'plate', ff)
            L.set(tx0 + i, y0 + h, tz0, 'smooth_stone', 'stairstop', N)
    for (xx, zz, ff) in ((tx0 + T // 2, tz0 - 1, N), (tx0 - 1, tz0 + T // 2, W), (tx0 + T, tz0 + T // 2, E)):
        L.set(xx, 41, zz, 'white_concrete', 'plate', (ff + 2) % 4)
        L.set(xx, 42, zz, 'black_concrete', 'button', (ff + 2) % 4)
    L.set(tx0 + T // 2, 0, tz0, None); L.set(tx0 + T // 2, 1, tz0, None)
    L.set(tx0 + T // 2, 0, tz0 + 1, 'dark_oak_door_lower', 'door', N); L.set(tx0 + T // 2, 1, tz0 + 1, 'dark_oak_door_upper', 'door', N)
    for x in range(T):
        for z in range(T):
            if x in (0, T - 1) or z in (0, T - 1):
                L.set(tx0 + x, Ht, tz0 + z, 'stone_bricks', 'wallpost' if (x + z) % 2 else 'cube')
    for (x, z) in ((0, 0), (0, T - 1), (T - 1, 0), (T - 1, T - 1)):
        for y in range(Ht + 1, Ht + 4): L.set(tx0 + x, y, tz0 + z, 'stone_bricks', 'wallpost')
    c = T // 2
    for x in range(1, T - 1):               # lead-covered roof deck behind the parapet, a stone plinth under the lantern
        for z in range(1, T - 1):
            L.set(tx0 + x, Ht - 1, tz0 + z, 'polished_andesite')
            if max(abs(x - c), abs(z - c)) <= 3: L.set(tx0 + x, Ht, tz0 + z, 'stone_bricks')
    for k, r in enumerate([3, 3, 2, 2, 1, 1, 0, 0]):
        y = Ht + 1 + k
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                L.set(tx0 + c + dx, y, tz0 + c + dz, 'oxidized_cut_copper')
    L.set(tx0 + c, Ht + 9, tz0 + c, 'oxidized_cut_copper', 'wallpost'); L.set(tx0 + c, Ht + 10, tz0 + c, 'lightning', 'chain')


def windmill(L, rng):
    for y in range(-1, 17):
        r = 4.8 - y * 0.1
        for x in range(-6, 7):
            for z in range(-6, 7):
                d = math.hypot(x, z)
                if y == -1 and d <= r: L.set(x, y, z, 'stone_bricks')
                elif r - 1 <= d <= r: L.set(x, y, z, 'bricks' if y > 0 else 'stone_bricks')
    for x in range(-7, 8):
        for z in range(-7, 8):
            d = math.hypot(x, z)
            if 4.2 < d <= 6.6: L.set(x, 6, z, 'dark_oak_planks', 'slab')
            if 5.9 < d <= 6.6: L.set(x, 7, z, 'dark_oak_planks', 'fence')
            if 5.9 < d <= 6.6 and int(round(math.atan2(z, x) * 4)) % 3 == 0:
                for y in range(1, 6): L.set(x, y, z, 'dark_oak_planks', 'fence')
    for y0 in (0, 7):
        L.set(0, y0, -4, None); L.set(0, y0 + 1, -4, None)
        L.set(0, y0, -3, 'dark_oak_door_lower', 'door', N); L.set(0, y0 + 1, -3, 'dark_oak_door_upper', 'door', N)
    for y in (3, 10, 14):
        L.set(-4, y, 0, 'glass', 'glass', W); L.set(4, y, 0, 'glass', 'glass', E)
    for k, r in enumerate([3.8, 3.6, 3.1, 2.4, 1.4]):
        for x in range(-4, 5):
            for z in range(-4, 5):
                if math.hypot(x, z * 1.15) <= r: L.set(x, 17 + k, z, 'dark_oak_planks' if k < 4 else 'dark_oak_log')
    for z in (-3, -4, -5): L.set(0, 19, z, 'dark_oak_log')        # the wind shaft out of the cap
    # Create windmill: a windmill bearing on the cap, four sail arms (frames down the middle and at the tips, canvas beside)
    L.set(0, 19, -6, 'create:windmill_bearing', 'chamberh', N); L.set(0, 19, -7, 'create:sail_frame', 'pane', N)
    for k in range(1, 9):
        for (u, v) in ((k, 0), (-k, 0), (0, k), (0, -k)):
            for off in (-1, 0, 1):
                uu, vv = (u, v + off) if u else (u + off, v)
                L.set(uu, 19 + vv, -7, 'create:' + ('sail_frame' if off == 0 or k == 8 else 'white_sail'), 'pane', N)


def ruin(L, W, D, F, rng, P):
    """A row house after 14 May 1940: burnt shell, jagged walls, blackened brick, rubble spilling over the pavement."""
    row_house(L, W, D, F, rng, P)
    H = 4 * F
    for x in range(-1, W + 1):
        cut = H - rng.randint(2, H) + (3 if x in (0, W - 1) else 0)
        for z in range(-2, D + 1):
            for y in range(max(1, cut), H + W + 4):
                if L.get(x, y, z) is not None: L.set(x, y, z, None)
    for x in range(W):
        for z in range(-2, D):
            for y in range(0, H + 2):
                b = L.get(x, y, z)
                if not b: continue
                if b[1] in ('glass', 'pane', 'plate', 'door', 'flowerbox', 'trapdoor_top', 'hanging') or b[0] in ('interior', 'interior_lit', 'white_wool'):
                    L.set(x, y, z, None)
                elif b[0] == P['brick'] and rng.random() < 0.3:
                    L.set(x, y, z, 'coal_block' if rng.random() < 0.35 else 'cracked_stone_bricks' if rng.random() < 0.2 else P['brick'])
    for x in range(-1, W + 1):
        for z in range(-4, 2):
            h = max(0, 2 - abs(z + 1) - (0 if rng.random() < .6 else 1))
            for y in range(0, h): L.set(x, y, z, rng.choice(['cobblestone', 'gravel', P['brick'], 'bricks', 'cobblestone']))
            if h and rng.random() < .3: L.set(x, h, z, P['brick'], 'slab')
    for z in range(1, D - 1):
        for x in range(1, W - 1):
            r = rng.random()
            if r < 0.5: L.set(x, 0, z, rng.choice(['gravel', 'cobblestone', 'coal_block']))
            elif r < 0.6: L.set(x, 0, z, 'spruce_planks', 'slab')


def tree(Wd, x, y, z, rng, grate=True):
    h = rng.randint(5, 7)
    for k in range(h): Wd.set(x, y + k, z, 'oak_log')
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            for dy in range(h - 3, h + 2):
                r = 3 if dy < h else 2 if dy == h else 1
                if dx * dx + dz * dz <= r * r + 1 and (dx, dz) != (0, 0) or dy >= h:
                    if dx * dx + dz * dz <= r * r + 1 and Wd.get(x + dx, y + dy, z + dz) is None and rng.random() < 0.9:
                        Wd.set(x + dx, y + dy, z + dz, 'oak_leaves', 'leaves')
    if grate:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if (dx, dz) != (0, 0): Wd.set(x + dx, y - 1, z + dz, 'iron_trapdoor', 'trapdoor_bottom')


def lamp(Wd, x, y, z, f):
    for k in range(0, 4): Wd.set(x, y + k, z, 'polished_blackstone', 'wallpost')
    dx, dz = [(0, -1), (1, 0), (0, 1), (-1, 0)][f]
    Wd.set(x + dx, y + 4, z + dz, 'polished_blackstone', 'fence')
    Wd.set(x, y + 4, z, 'polished_blackstone', 'wallpost')
    Wd.set(x + dx, y + 3, z + dz, 'lantern', 'hanging')


def bench(Wd, x, y, z, f, along_x=True):
    for k in range(2):
        if along_x: Wd.set(x + k, y, z, 'dark_oak_stairs' if False else 'dark_oak_planks', 'stairs', f)
        else: Wd.set(x, y, z + k, 'dark_oak_planks', 'stairs', f)


def boat(Wd, x, y, z, length, rng):
    c = rng.choice(['spruce_planks', 'dark_oak_planks', 'oak_planks'])
    for i in range(length):
        Wd.set(x + i, y, z, c, 'slab'); Wd.set(x + i, y, z + 1, c, 'slab')
        if 0 < i < length - 1:
            Wd.set(x + i, y + 1, z, c, 'trapdoor_bottom'); Wd.set(x + i, y + 1, z + 1, c, 'trapdoor_bottom')
    Wd.set(x - 1, y, z, c, 'stairs', W); Wd.set(x - 1, y, z + 1, c, 'stairs', W)
    Wd.set(x + length, y, z, c, 'stairs', E); Wd.set(x + length, y, z + 1, c, 'stairs', E)
    if rng.random() < 0.5:
        Wd.set(x + length // 2, y + 1, z, 'white_wool'); Wd.set(x + length // 2, y + 1, z + 1, 'white_wool')


# ---- streets and the brush

def ground(Wd, x0, z0, x1, z1, block='grass_block'):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            Wd.set(x, -1, z, block)
            Wd.set(x, -2, z, 'dirt')


def road_x(Wd, x0, x1, zc, half, walk, rng, tram=False):
    """Street along x centred on zc: setts with a worn middle, a kerb of stone slabs, pavements of andesite."""
    for x in range(x0, x1 + 1):
        for dz in range(-half - walk, half + walk + 1):
            z = zc + dz
            if abs(dz) <= half:
                Wd.set(x, -1, z, rng.choice(['cobblestone', 'stone_bricks_road', 'cobblestone', 'andesite']) if abs(dz) < half else 'stone_bricks_road')
            elif abs(dz) == half + 1:
                Wd.set(x, -1, z, 'smooth_stone'); Wd.set(x, 0, z, 'smooth_stone', 'slab')
            else:
                Wd.set(x, -1, z, 'polished_andesite'); Wd.set(x, 0, z, 'polished_andesite' if (x + z) % 3 else 'andesite', 'slab')
            Wd.set(x, -2, z, 'dirt')
        if tram:
            for dz in (-2, -1, 1, 2):
                Wd.set(x, 0, zc + dz, 'rail', 'rail', E)


def road_z(Wd, z0, z1, xc, half, walk, rng):
    for z in range(z0, z1 + 1):
        for dx in range(-half - walk, half + walk + 1):
            x = xc + dx
            if Wd.get(x, 0, z) and Wd.get(x, 0, z)[0] == 'rail': continue
            if abs(dx) <= half:
                Wd.set(x, -1, z, rng.choice(['cobblestone', 'stone_bricks_road', 'cobblestone', 'andesite'])); Wd.set(x, 0, z, None)
            elif abs(dx) == half + 1:
                Wd.set(x, -1, z, 'smooth_stone'); Wd.set(x, 0, z, 'smooth_stone', 'slab')
            else:
                Wd.set(x, -1, z, 'polished_andesite'); Wd.set(x, 0, z, 'polished_andesite', 'slab')
            Wd.set(x, -2, z, 'dirt')


def frontage(Wd, rng, xa, xb, z_face, facing, depth, floors, kind, bombed, y0=1):
    """Narrow lots along one street front: widths 5-8 for houses, 12-16 for apartment blocks, 4 floors near the main street."""
    x = xa
    while x <= xb:
        w = rng.choice([5, 6, 6, 7, 7, 8]) if kind != 'apartment' else rng.choice([13, 16])
        if x + w - 1 > xb:
            w = xb - x + 1
            if w < 5: break
        P = palette(rng, kind)
        L = Local(Wd, x, y0, z_face, 0) if facing == N else Local(Wd, x + w - 1, y0, z_face, 2)
        f = max(2, floors + rng.choice([-1, 0, 0, 0, 1]))
        if bombed and rng.random() < bombed: ruin(L, w, depth, f, rng, P)
        elif kind == 'apartment' and w >= 12: apartment(L, w, depth, max(3, f), rng, P)
        else: row_house(L, w, depth, f, rng, P, shop=rng.random() < 0.35)
        x += w


def brush(Wd, X0, Z0, X1, Z1, seed, bombed=0.0):
    """One quarter in the drawn rectangle: the campaign road as the main street (tram), a cross street, closed blocks of narrow lots
    with corner buildings, a church square, courtyard gardens, a canal with quays, warehouses, boats and a bascule bridge."""
    rng = random.Random(seed)
    ground(Wd, X0, Z0, X1, Z1)
    mz = (Z0 + Z1) // 2 - 6
    cx = (X0 + X1) // 2 + 4
    canal_z = Z1 - 10
    road_x(Wd, X0, X1, mz, 4, 2, rng, tram=True)
    road_z(Wd, Z0, canal_z - 5, cx, 3, 2, rng)
    road_x(Wd, X0, X1, canal_z - 3, 1, 1, rng)
    # canal
    for x in range(X0, X1 + 1):
        for z in range(canal_z, canal_z + 7):
            Wd.set(x, 0, z, None)
            for y in range(-4, 0): Wd.set(x, y, z, 'water' if y < -1 else None)
            Wd.set(x, -5, z, 'dirt')
        for zz in (canal_z - 1, canal_z + 7):
            for y in range(-4, 0): Wd.set(x, y, zz, 'mossy_stone_bricks' if y < -2 else 'stone_bricks')
            Wd.set(x, 0, zz, 'stone_bricks', 'slab')
            if x % 5 == 0: Wd.set(x, 1, zz, 'polished_blackstone', 'wallpost')
            elif x % 5 in (1, 2, 3, 4): Wd.set(x, 1, zz, 'chain', 'chainx', E)
    ground(Wd, X0, canal_z + 8, X1, Z1, 'grass_block')
    for k, bx in enumerate(range(X0 + 6, X1 - 10, 23)):
        if abs(bx - cx) > 8: boat(Wd, bx, -2, canal_z + 1 + (k % 2) * 3, rng.randint(5, 8), rng)
    # bascule bridge on the cross street: deck, white railings, the lifting frame and counterweight
    for x in range(cx - 3, cx + 4):
        for z in range(canal_z - 1, canal_z + 8):
            Wd.set(x, 0, z, 'spruce_planks' if x not in (cx - 3, cx + 3) else 'white_concrete', 'slab' if x not in (cx - 3, cx + 3) else 'cube')
            if x in (cx - 3, cx + 3): Wd.set(x, 1, z, 'white_concrete', 'fence')
    for x in (cx - 3, cx + 3):
        for y in range(1, 9): Wd.set(x, y, canal_z - 2, 'white_concrete', 'wallpost')
    for x in range(cx - 3, cx + 4):
        Wd.set(x, 9, canal_z - 2, 'white_concrete')
        Wd.set(x, 9, canal_z - 1, 'white_concrete', 'slab'); Wd.set(x, 9, canal_z - 3, 'black_concrete')
    for y in range(4, 9): Wd.set(cx, y, canal_z - 2, 'chain', 'chain')
    # main-street frontages
    frontage(Wd, rng, X0 + 11, cx - 5, mz - 7, S, 12, 4, 'house', bombed)
    frontage(Wd, rng, cx + 5, X1 - 11, mz - 7, S, 12, 4, 'apartment', bombed)
    frontage(Wd, rng, X0 + 11, cx - 5, mz + 7, N, 12, 3, 'house', bombed)
    frontage(Wd, rng, cx + 5, X1 - 11, mz + 7, N, 12, 3, 'house', bombed)
    corner_house(Local(Wd, X0 + 1, 1, mz + 7, 0), 10, rng, palette(rng))
    corner_house(Local(Wd, X1 - 1, 1, mz - 7, 2), 10, rng, palette(rng))
    # warehouses on the quay
    x = X0 + 2
    while x + 9 < X1 - 2:
        if abs(x + 5 - cx) < 10: x += 10; continue
        w = rng.choice([9, 10, 11])
        L = Local(Wd, x + w - 1, 1, canal_z - 5, 2)
        if bombed and rng.random() < bombed: ruin(L, w, 13, 4, rng, palette(rng))
        else: warehouse(L, w, 13, rng, palette(rng), F=rng.choice([4, 5, 6]))
        x += w + 1
    # church square north-west
    sq_x, sq_z = X0 + 4, Z0 + 2
    for x in range(sq_x - 2, sq_x + 40):
        for z in range(sq_z - 2, mz - 8):
            Wd.set(x, -1, z, 'polished_andesite' if (x // 2 + z // 2) % 2 else 'stone_bricks_road'); Wd.set(x, 0, z, None)
    church(Local(Wd, sq_x + 38, 1, sq_z + 1, 1), rng)
    for k in range(4): tree(Wd, sq_x + 3 + k * 7, 0, mz - 11, rng)
    for k in range(3): bench(Wd, sq_x + 6 + k * 7, 0, mz - 13, S)
    # courtyard gardens with low walls behind the south frontage
    for k in range(7): tree(Wd, X0 + 16 + k * 9, 0, mz + 22, rng, grate=False)
    # street lamps, trees and benches along the main street, tram poles with the overhead wire
    for x in range(X0 + 4, X1, 12):
        lamp(Wd, x, 1, mz - 6, S); lamp(Wd, x + 6, 1, mz + 6, N)
    for x in range(X0 + 2, X1, 16):
        for y in range(1, 9): Wd.set(x, y, mz, 'polished_blackstone', 'wallpost')
        for dz in (-2, -1, 1, 2): Wd.set(x, 8, mz + dz, 'polished_blackstone', 'fence')
    for x in range(X0, X1 + 1):
        if Wd.get(x, 8, mz - 2) is None: Wd.set(x, 8, mz - 2, 'chain', 'chainx', E)
        if Wd.get(x, 8, mz + 2) is None: Wd.set(x, 8, mz + 2, 'chain', 'chainx', E)


def export(Wd, name, note, cams=None):
    xs = [k[0] for k in Wd.b]; ys = [k[1] for k in Wd.b]; zs = [k[2] for k in Wd.b]
    cx, cz, y0 = (min(xs) + max(xs)) // 2, (min(zs) + max(zs)) // 2, min(ys)
    blocks, bidx, out = [], {}, []
    for (x, y, z), (b, s, f) in Wd.b.items():
        if b not in bidx: bidx[b] = len(blocks); blocks.append(b)
        out += [x - cx, y - y0, z - cz, bidx[b], SHAPES.index(s), f]
    v = {'name': name, 'note': note, 'blocks': blocks, 'v': out, 'size': [max(xs) - min(xs) + 1, max(ys) - y0 + 1, max(zs) - min(zs) + 1]}
    if cams:
        v['cams'] = {k: [[p[0] - cx, p[1] - y0, p[2] - cz], [t[0] - cx, t[1] - y0, t[2] - cz]] for k, (p, t) in cams.items()}
    return v


def street_sheet(builders, depth, rng, gap=0):
    Wd = World()
    total = sum(b[0] for b in builders) + gap * (len(builders) - 1)
    ground(Wd, -4, -10, total + 3, depth + 3)
    road_x(Wd, -4, total + 3, -6, 2, 2, rng)
    x = 0
    for w, fn in builders:
        fn(Local(Wd, x, 1, 0, 0))
        x += w + gap
    for x in range(1, total, 9): lamp(Wd, x, 1, -2, S)
    return Wd, total


def main(out):
    views = []
    P = lambda s: palette(random.Random(s))
    R = random.Random
    def sheet_cams(total, depth, h):
        return {'front': ((total / 2, 7, -26 - total * .25), (total / 2, h * .45, 0)), 'over': ((total * 1.05, h + 18, -30), (total / 2, h * .4, depth / 2))}
    Wd, t = street_sheet([(6, lambda L: row_house(L, 6, 12, 3, R(1), P(11), 'step')),
                          (7, lambda L: row_house(L, 7, 12, 4, R(2), P(12), 'bell')),
                          (6, lambda L: row_house(L, 6, 12, 4, R(3), P(13), 'neck', shop=True)),
                          (5, lambda L: row_house(L, 5, 12, 3, R(4), P(14), 'plain')),
                          (8, lambda L: row_house(L, 8, 12, 4, R(5), P(15), 'step', shop=True)),
                          (7, lambda L: row_house(L, 7, 12, 3, R(6), P(16), 'bell'))], 12, R(1))
    views.append(export(Wd, '联排山墙屋', '窄面宽砖砌联排住宅（5–8 格面宽，3–4 层）：阶梯 / 钟形 / 颈形 / 三角山墙，石压顶与尖饰、吊货梁与铁钩、拱形阁楼窗；内凹窗洞、石窗台、活板门百叶窗、花箱、墙角石、铁锚钉、白石腰线；部分底层是带条纹遮阳篷的店面。', sheet_cams(t, 12, 26)))
    Wd, t = street_sheet([(13, lambda L: apartment(L, 13, 12, 4, R(21), P(21))),
                          (16, lambda L: apartment(L, 16, 12, 5, R(22), P(22)))], 12, R(2), gap=0)
    corner_house(Local(Wd, t + 4, 1, 0, 0), 10, R(23), P(23)); t += 14
    views.append(export(Wd, '公寓与街角楼', '19 世纪末公寓楼：石墩之间的店面、壁柱、贯通两层的凸窗、铁艺阳台、带托架的檐口、曼萨德屋顶上带山花的老虎窗与烟囱；右边是两面临街、角上带铜顶塔楼的商住楼。', sheet_cams(t, 12, 34)))
    Wd, t = street_sheet([(10, lambda L: warehouse(L, 10, 14, R(31), P(31), 5)),
                          (9, lambda L: warehouse(L, 9, 14, R(32), P(32), 6)),
                          (11, lambda L: warehouse(L, 11, 14, R(33), P(33), 4))], 14, R(3), gap=1)
    views.append(export(Wd, '码头仓库', '港口货栈（pakhuis）：中间一列拱形装卸门层层叠起、铁栅小窗配百叶、墙角石、阶梯或三角山墙、山墙下吊货横梁与铁链。', sheet_cams(t, 14, 28)))
    Wd = World(); ground(Wd, -18, -18, 34, 42, 'polished_andesite'); church(Local(Wd, 0, 0, 0, 0), R(41))
    views.append(export(Wd, '大教堂', '参照劳伦斯教堂（1940 年轰炸后唯一残存的中世纪建筑）：砖砌厅堂、阶梯状石扶壁与尖塔、高窗石窗棂、50 格方塔、钟楼百叶、钟面、铜顶小灯亭。'))
    Wd = World(); ground(Wd, -14, -14, 14, 14); windmill(Local(Wd, 0, 0, 0, 0), R(51))
    views.append(export(Wd, '风车', '城郊塔式风车：砖塔、带支撑的木平台和栏杆、深色木帽、四片格栅帆布风帆。'))
    Wd, t = street_sheet([], 12, R(6))
    Wd = World(); ground(Wd, -4, -10, 34, 15); road_x(Wd, -4, 34, -6, 2, 2, R(6))
    for k, (w, f) in enumerate([(6, 3), (7, 4), (6, 4), (6, 3), (5, 3)]):
        ruin(Local(Wd, k * 6 + (1 if k > 1 else 0), 1, 0, 0), w, 12, f, R(60 + k), P(60 + k))
    views.append(export(Wd, '轰炸后废墟', '1940 年 5 月 14 日轰炸后的样子（可选档位）：烧空的外壳、参差的断墙、焦黑砖块、街上的瓦砾和碎木。', sheet_cams(32, 12, 22)))
    mz = 92 // 2 - 6
    cams = {'over': ((100, 72, 152), (58, 4, 40)), 'street': ((4, 6, mz + 1), (60, 9, mz)), 'canal': ((36, 7, 92 - 10 + 3), (90, 6, 92 - 10 - 6))}
    Wd = World(); brush(Wd, 0, 0, 120, 92, seed=3)
    views.append(export(Wd, '笔刷生成街区', '笔刷在 120×92 的范围里自动排版：主街（战役道路）铺石带路缘、电车轨道与架线杆、路灯；十字街；窄地块联排屋、公寓、两端街角楼；教堂广场带树和长椅；南侧运河：石砌码头、系船桩与铁链、小船、白色吊桥；码头仓库。', cams))
    Wd = World(); brush(Wd, 0, 0, 120, 92, seed=3, bombed=0.55)
    views.append(export(Wd, '同一街区（轰炸后）', '同一份排版，约一半建筑换成废墟：靠近前线的城市可以用这一档。', cams))
    json.dump({'views': views}, open(out, 'w'), separators=(',', ':'))
    for v in views: print(v['name'], len(v['v']) // 6, 'blocks', v['size'])


if __name__ == '__main__':
    main(sys.argv[1])
