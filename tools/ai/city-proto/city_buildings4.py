#!/usr/bin/env python3
"""City v4 buildings: more house types (merchant house with a stoop, Jugendstil, 1930s Nieuwe Bouwen, Kiefhoek-style rows,
hotel, chapel) and small facilities (kiosk, fountain, tram shelter); harbour (quay crane, silo, oil tanks, harbour office, fish
hall, lighthouse, breakwater, dry dock, ships) and naval base (U-boat pen, flak tower, coastal battery, barracks, fuel depot,
fences, gatehouse, watch tower, slipway). Local frames: facade on local z=0 facing local north, y=0 floor. Preview only."""
import math, random
import city_proto2 as v2
import city_proto3 as v3
import city_mods as M
from city_proto2 import World, Local, N, E, S, W

window, door = v3.window, v3.door


def cyl(Wd, cx, cz, r, y0, y1, block, hollow=True, shape='cube'):
    for x in range(int(cx - r - 1), int(cx + r + 2)):
        for z in range(int(cz - r - 1), int(cz + r + 2)):
            d = math.hypot(x - cx, z - cz)
            if d <= r + .5 and (not hollow or d >= r - .6):
                for y in range(y0, y1 + 1): Wd.set(x, y, z, block, shape)


# ---- houses

def merchant_house(L, W, D, F, rng, P):
    """Koopmanshuis: a wide flat front with a raised stoop (stairs up to the door with iron railings), tall windows with
    keystones, a cornice and an attic balustrade with a central pedimented dormer."""
    FH = 5
    H = FH * F
    v2.shell(L, W, D, H, P)
    cx = W // 2
    for x in range(W):
        for y in range(0, 2): L.set(x, y, 0, P['plinth'])
    for x in range(1, W - 1):
        if x == cx: continue
        window(L, x, 1, 1, 2, P, rng, sill=False, arch='band') if x % 2 == 1 else None
    for f in range(1, F):
        base = FH * f
        for x in range(1, W - 1):
            if x % 2 == 1 or x == cx: window(L, x, base, 1, 3, P, rng, arch='arch' if f == 1 else 'band', box=(f == 1 and P['flowers'] and x != cx))
        L.set(cx, base + 3, -1, P['stone'], 'button', S)
    # raised door and stoop with railings
    L.set(cx, 2, 0, None); L.set(cx, 3, 0, None)
    L.set(cx, 2, 1, P['door'] + '_lower', 'door', N); L.set(cx, 3, 1, P['door'] + '_upper', 'door', N)
    L.set(cx, 4, 0, P['stone'])
    for k in range(3):                      # steps on a solid stoop, stepped stone cheek walls carrying the railings
        z = -1 - (2 - k)
        L.set(cx, k, z, P['plinth'], 'stairs', S)
        for y in range(0, k): L.set(cx, y, z, P['plinth'])
        for x in (cx - 1, cx + 1):
            for y in range(0, k + 1): L.set(x, y, z, P['stone'] if y == k else P['plinth'])
            L.set(x, k + 1, z, 'iron_bars', 'fence')
    if L.get(cx, 1, 0) is None: L.set(cx, 1, 0, P['plinth'])
    # cornice and balustrade on the front; the roof starts on the wall top (front slope from z=1, rear from the back wall)
    for x in range(W):
        L.set(x, H, -1, P['stone'], 'stairstop', S); L.set(x, H, 0, P['stone'])
        L.set(x, H + 1, 0, P['stone'], 'wallpost' if x % 2 else 'cube')
    half = (D - 1) // 2
    for k in range(half + 1):
        for x in range(W):
            if 1 + k <= D - 1 - k:
                L.set(x, H + k, 1 + k, P['roof'], 'stairs', S)
                L.set(x, H + k, D - 1 - k, P['roof'], 'stairs', N)
    for z in range(1, D - 1):
        top = H + min(z - 1, D - 1 - z)
        for y in range(H, top): L.set(0, y, z, P['brick']); L.set(W - 1, y, z, P['brick'])
    for x in range(W): L.set(x, H - 0, D - 1, P['roof'], 'stairs', N)
    # pedimented dormer on the front slope
    for x in range(cx - 1, cx + 2):
        for y in range(H + 1, H + 3): L.set(x, y, 1, P['stone'])
    L.set(cx, H + 1, 1, 'glass', 'glass', N); L.set(cx, H + 2, 1, 'glass', 'glass', N)
    L.set(cx - 1, H + 3, 1, P['stone'], 'stairs', E); L.set(cx + 1, H + 3, 1, P['stone'], 'stairs', W); L.set(cx, H + 3, 1, P['stone'])
    for z in (2, 3):
        for x in range(cx - 1, cx + 2): L.set(x, H + 3, z, P['roof'], 'slab') if L.get(x, H + 3, z) is None else None
    v3.furnish_house(L, W, D, F, FH, rng, P)
    return H


def jugendstil(L, W, D, F, rng, P):
    """Jugendstil (c. 1905): glazed tile bands, a horseshoe-arched shop or door, a curved gable built from stairs with a round
    window, an iron balcony."""
    P = dict(P, stone=rng.choice(['white_glazed_terracotta', 'calcite', 'quartz_block']))
    tile = rng.choice(['cyan_glazed_terracotta', 'light_blue_glazed_terracotta', 'lime_glazed_terracotta', 'yellow_glazed_terracotta'])
    H = 4 * F
    v2.shell(L, W, D, H, P)
    v2.shopfront(L, 1, W - 2, P, rng, 1) if rng.random() < .6 else door(L, 1, P, rng)
    for y in range(3, H, 4):
        for x in range(W): L.set(x, y, 0, tile)
    for f in range(1, F):
        base = 4 * f
        for x in range(1, W - 1):
            window(L, x, base, 1, 2, P, rng, arch='arch' if x in (1, W - 2) else 'band')
        if f == 2:
            for x in range(1, W - 1): L.set(x, base - 1, -1, P['stone'], 'slab'); L.set(x, base, -1, 'iron_bars', 'pane', N)
    mid = (W - 1) / 2
    half = W // 2
    for x in range(W):
        d = min(x, W - 1 - x)
        top = H + int(round(2 + (half + 1) * math.sin(min(1, (d + .5) / half) * math.pi / 2)))
        for y in range(H, top): L.set(x, y, 0, P['brick'])
        L.set(x, top, 0, P['stone'], 'stairs', E if x < mid else W) if abs(x - mid) > .6 else L.set(x, top, 0, P['stone'])
    L.set(int(mid), H + 2, 0, 'create:ornate_iron_window', 'glass', N); L.set(int(mid), H + 3, 0, P['stone'])
    v3.gable_roof = getattr(v3, 'gable_roof', None)
    v2.gable_roof(L, W, D, H, P, None)
    v3.furnish_house(L, W, D, F, 4, rng, P)
    return H


def modern_block(L, W, D, F, rng, P, corner=True):
    """Nieuwe Bouwen (Rotterdam, 1930s): white rendered walls, long horizontal strip windows in steel frames, a flat roof with
    a tubular railing and a roof terrace, a rounded glazed stair tower at the corner, balconies with tube railings."""
    H = 3 + 3 * F
    wall = rng.choice(['white_concrete', 'white_concrete', 'light_gray_concrete', 'smooth_quartz'])
    for x in range(W):
        for z in range(D):
            L.set(x, -1, z, 'smooth_stone')
            if x in (0, W - 1) or z in (0, D - 1):
                for y in range(0, H): L.set(x, y, z, wall)
    # ground floor: shop glazing and a black plinth band
    for x in range(1, W - 1):
        for y in range(0, 3): L.set(x, y, 0, None); L.set(x, y, 1, 'glass', 'glass', N)
        L.set(x, 0, 0, 'black_concrete', 'slab')
    L.set(W // 2, 0, 1, 'iron_door_lower', 'door', N); L.set(W // 2, 1, 1, 'iron_door_upper', 'door', N)
    for x in range(-1, W + 1): L.set(x, 3, -1, 'smooth_stone', 'slab')
    # strip windows per floor
    for f in range(1, F + 1):
        y = 3 * f + 1
        for x in range(1, W - 1):
            L.set(x, y, 0, None); L.set(x, y, 1, 'create:horizontal_framed_glass', 'glass', N)
            L.set(x, y + 1, 0, None); L.set(x, y + 1, 1, 'create:horizontal_framed_glass', 'glass', N)
        if f % 2 == 0:
            for x in range(W - 5, W - 1):
                L.set(x, y - 1, -1, 'smooth_stone', 'slab'); L.set(x, y, -1, 'iron_bars', 'pane', N)
    # flat roof, railing, roof terrace, a little roof house
    for x in range(W):
        for z in range(D): L.set(x, H, z, 'smooth_stone')
        L.set(x, H + 1, 0, 'iron_bars', 'pane', N)
    for z in range(D): L.set(0, H + 1, z, 'iron_bars', 'pane', W); L.set(W - 1, H + 1, z, 'iron_bars', 'pane', E)
    for x in range(W - 4, W - 1):
        for z in range(D - 4, D - 1):
            for y in range(H + 1, H + 3):
                if x in (W - 4, W - 2) or z in (D - 4, D - 2): L.set(x, y, z, wall)
            L.set(x, H + 3, z, 'smooth_stone')
    # rounded glazed stair tower on the corner
    if corner:
        for y in range(0, H + 2):
            for (x, z) in ((-1, 1), (-1, 2), (0, -1), (1, -1), (-1, 0), (0, 0)):
                if (x, z) == (0, 0): continue
                L.set(x, y, z, 'create:framed_glass' if 1 <= y % 3 <= 2 and y > 2 else wall, 'glass' if 1 <= y % 3 <= 2 and y > 2 else 'cube', N if z < 0 else W)
            L.set(-1, y, -1, wall, 'wallpost')
    v2.rear_windows(L, D, [(1, 2)] + [(3 * f + 1, 3 * f + 2) for f in range(1, F + 1)], range(1, W - 1), 'create:horizontal_framed_glass')
    v3.floor_layer(L, W, D, -1, rng)
    for f in range(1, F + 1):
        v3.floor_layer(L, W, D, 3 * f, rng)
        for x in range(2, W - 2, 3): L.set(x, 3 * f + 1, 3, 'white_wool' if rng.random() < .5 else 'oak_planks', 'table')
    return H


def kiefhoek_row(L, n, rng):
    """Kiefhoek-style workers' row (Oud, 1930): low two-storey white houses with yellow window bands, red doors, flat roofs and
    small front gardens behind low walls."""
    W1, D = 5, 8
    for k in range(n):
        x0 = k * W1
        for x in range(x0, x0 + W1):
            for z in range(D):
                L.set(x, -1, z, 'smooth_stone')
                if x in (x0, x0 + W1 - 1) or z in (0, D - 1):
                    for y in range(0, 6): L.set(x, y, z, 'white_concrete')
            L.set(x, 6, 0, 'smooth_stone', 'slab')
            for z in range(D): L.set(x, 6, z, 'smooth_stone', 'slab')
            for y in (1, 4):
                if x not in (x0, x0 + W1 - 1): L.set(x, y, 0, None); L.set(x, y, 1, 'glass', 'glass', N)
            L.set(x, 3, 0, 'yellow_concrete')
            L.set(x, -1, -1, 'grass_block'); L.set(x, -1, -2, 'grass_block')
            L.set(x, 0, -3, 'white_concrete', 'walll', N); L.set(x, -1, -3, 'smooth_stone')
        L.set(x0 + 1, 0, 0, None); L.set(x0 + 1, 1, 0, None)
        L.set(x0 + 1, 0, 1, 'crimson_door_lower', 'door', N); L.set(x0 + 1, 1, 1, 'crimson_door_upper', 'door', N)
        L.set(x0 + 1, -1, -1, 'smooth_stone'); L.set(x0 + 1, -1, -2, 'smooth_stone'); L.set(x0 + 1, 0, -3, None)
        L.set(x0 + 3, 0, -2, rng.choice(['red_tulip', 'pink_tulip', 'poppy', 'cornflower']), 'cross')
        v2.rear_windows(L, D, [(1, 1), (4, 4)], range(x0 + 1, x0 + W1 - 1))
        v3.floor_layer(L, W1, D, -1, rng); v3.room(L, 'living', x0 + 1, x0 + 3, 2, D - 2, 0, rng, {})


def hotel(L, W, D, rng, P):
    """Harbour hotel: five floors, a corner turret, balconies, a lit name band, a cafe on the ground floor with a terrace."""
    P = dict(P, brick=rng.choice(['bricks', 'red_terracotta']), stone='calcite')
    H = v2.apartment(L, W, D, 5, rng, P)
    for x in range(1, W - 1): L.set(x, 4, -1, 'interior_lit' if x % 2 else 'yellow_concrete', 'plate', S)
    v3.furnish_house(L, W, D, 1, 4, rng, P, shop='cafe')
    return H


def chapel(L, rng):
    W, D, H = 9, 15, 7
    P = {'brick': 'bricks', 'stone': 'calcite', 'plinth': 'stone_bricks', 'roof': 'deepslate_tiles', 'door': 'dark_oak_door', 'shutter': None, 'flowers': False}
    v2.shell(L, W, D, H, P)
    door(L, W // 2, P, rng)
    for z in range(3, D - 2, 3):
        for x, f in ((0, W), (W - 1, E)):
            for y in range(2, 6): L.set(x, y, z, 'glass', 'glass', f)
            L.set(x, 6, z, 'calcite', 'stairstop', f)
    for x in range(W):
        d = min(x, W - 1 - x)
        for z in range(-1, D + 1): L.set(x, H + d, z, P['roof'], 'slab' if d == W // 2 else 'stairs', E if x < W / 2 else W)
        for zz in (0, D - 1):
            for y in range(H, H + d): L.set(x, y, zz, P['brick'])
    L.set(W // 2, H + 3, 0, 'glass', 'glass', N)
    for y in range(H + W // 2, H + W // 2 + 5): L.set(W // 2, y, 1, 'calcite', 'wallpost')
    L.set(W // 2, H + W // 2 + 5, 1, 'lightning', 'chain')
    v3.floor_layer(L, W, D, -1, rng)
    for z in range(3, D - 3):
        for x in (1, 2, W - 3, W - 2): L.set(x, 0, z, 'spruce_planks', 'chair', N) if z % 2 else None
    L.set(W // 2, 0, D - 2, 'calcite'); L.set(W // 2, 1, D - 2, 'candle_gold', 'lantern')


def kiosk(Wd, x, y, z, rng):
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            Wd.set(x + dx, y - 1, z + dz, 'smooth_stone')
            if (dx, dz) != (0, 0):
                Wd.set(x + dx, y, z + dz, 'warped_planks' if abs(dx) + abs(dz) == 1 else 'warped_planks', 'cube')
                Wd.set(x + dx, y + 1, z + dz, 'glass', 'glass', N if dz < 0 else S if dz > 0 else W if dx < 0 else E)
            Wd.set(x + dx, y + 2, z + dz, 'oxidized_cut_copper', 'stairs' if (dx, dz) != (0, 0) else 'cube', N if dz < 0 else S if dz > 0 else W if dx < 0 else E)
    Wd.set(x, y, z, 'warped_planks'); Wd.set(x, y + 3, z, 'oxidized_cut_copper', 'wallpost')
    Wd.set(x, y, z - 2, 'poster', 'plate', S)


def fountain(Wd, x, y, z):
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            d = max(abs(dx), abs(dz))
            if d == 3: Wd.set(x + dx, y, z + dz, 'stone_bricks', 'slab')
            elif d <= 2: Wd.set(x + dx, y - 1, z + dz, 'water'); Wd.set(x + dx, y, z + dz, None)
    for k in range(3): Wd.set(x, y + k, z, 'stone_bricks', 'wallpost')
    Wd.set(x, y + 3, z, 'chiseled_stone_bricks'); Wd.set(x, y + 4, z, 'oxidized_copper', 'wallpost')


def tram_shelter(Wd, x, y, z, f):
    for k in range(4):
        for yy in range(0, 3): Wd.set(x + k, y + yy, z, 'polished_blackstone', 'wallpost') if k in (0, 3) and yy < 3 else None
        Wd.set(x + k, y + 3, z, 'oxidized_cut_copper', 'slab')
        Wd.set(x + k, y + 3, z + (1 if f == N else -1), 'oxidized_cut_copper', 'slab')
        Wd.set(x + k, y + 1, z + (1 if f == N else -1), 'glass', 'pane', N)
    Wd.set(x + 1, y, z, 'create:blue_seat', 'seat'); Wd.set(x + 2, y, z, 'create:blue_seat', 'seat')
    Wd.set(x + 4, y, z, 'street_sign', 'wallpost'); Wd.set(x + 4, y + 1, z, 'street_sign', 'wallpost'); Wd.set(x + 4, y + 2, z, 'yellow_concrete', 'plate', N)


# ---- harbour

def quay_crane(Wd, x, y, z, rng, boom_dir=S, tall=12):
    """Portal crane on rails: four legs straddling the quay tracks, a machinery house with a cab, a lattice jib over the water
    with a hook on a chain."""
    col = 'create:metal_girder'
    for dx in (0, 5):
        for dz in (0, 4):
            for yy in range(0, tall): Wd.set(x + dx, y + yy, z + dz, col, 'wallpost')
    for dx in range(0, 6):
        for dz in (0, 4): Wd.set(x + dx, y + tall, z + dz, 'create:industrial_iron_block')
    for dz in range(0, 5):
        for dx in (0, 5): Wd.set(x + dx, y + tall, z + dz, 'create:industrial_iron_block')
    for dx in range(1, 5):
        for dz in range(0, 5):
            for yy in range(tall + 1, tall + 5):
                edge = dx in (1, 4) or dz in (0, 4)
                Wd.set(x + dx, y + yy, z + dz, ('red_concrete' if yy < tall + 4 else 'gray_concrete') if edge else None)
            Wd.set(x + dx, y + tall + 5, z + dz, 'iron_block', 'slab')
    Wd.set(x + 2, y + tall + 2, z + (4 if boom_dir == S else 0), 'glass', 'glass', boom_dir)
    sgn = 1 if boom_dir == S else -1
    zs = z + (4 if boom_dir == S else 0)
    for k in range(1, 18):
        yy = y + tall + 3 + k // 3
        Wd.set(x + 2, yy, zs + sgn * k, col, 'fencel', S if boom_dir in (N, S) else E)
        Wd.set(x + 3, yy, zs + sgn * k, col, 'fencel', S if boom_dir in (N, S) else E)
        if k % 3 == 0:
            Wd.set(x + 2, yy - 1, zs + sgn * k, 'iron_bars', 'pane', E); Wd.set(x + 3, yy - 1, zs + sgn * k, 'iron_bars', 'pane', E)
    tip = zs + sgn * 17
    Wd.set(x + 2, y + tall + 7, tip, 'create:rope_pulley')
    for yy in range(y + 4, y + tall + 7): Wd.set(x + 2, yy, tip, 'create:rope', 'chain')
    Wd.set(x + 2, y + 3, tip, 'create:pulley_magnet', 'slabtop')


def wagon(Wd, x, y, z, kind, rng):
    for k in range(5):
        Wd.set(x + k, y, z, 'rail', 'rail', E)
        if kind == 'box':
            Wd.set(x + k, y + 1, z, 'spruce_planks' if k not in (0, 4) else 'dark_oak_planks'); Wd.set(x + k, y + 2, z, 'spruce_planks')
            Wd.set(x + k, y + 3, z, 'dark_oak_planks', 'slab')
        elif kind == 'coal':
            Wd.set(x + k, y + 1, z, 'dark_oak_planks'); Wd.set(x + k, y + 2, z, 'coal_block', 'slab')
        else:
            Wd.set(x + k, y + 1, z, 'iron_block' if k in (0, 4) else 'barrel')


def silo(Wd, x, y, z, rng):
    for i in range(3):
        for j in range(2):
            cyl(Wd, x + i * 6 + 3, z + j * 6 + 3, 2.6, y, y + 26, 'light_gray_concrete', hollow=False)
    for xx in range(x, x + 19):
        for zz in range(z, z + 13):
            for yy in range(y + 27, y + 32):
                edge = xx in (x, x + 18) or zz in (z, z + 12)
                if edge or yy == y + 31: Wd.set(xx, yy, zz, 'light_gray_concrete')
            if (xx - x) % 3 == 1: Wd.set(xx, y + 29, z, 'glass', 'glass', N)
    for yy in range(y + 2, y + 27, 6): Wd.set(x + 9, yy, z - 1, 'iron_trapdoor', 'plate', S)
    for k in range(0, 14): Wd.set(x + 9, y + 31 - k // 1, z - 2 - k, 'gray_concrete', 'fencel', S) if k < 0 else None


def oil_tank(Wd, cx, y, cz, r, h):
    cyl(Wd, cx, cz, r, y, y + h, 'white_concrete', hollow=True)
    cyl(Wd, cx, cz, r, y + h + 1, y + h + 1, 'light_gray_concrete', hollow=False, shape='slab')
    for k in range(h + 1):
        a = k * 0.35
        sx, sz = int(round(cx + math.cos(a) * (r + 1))), int(round(cz + math.sin(a) * (r + 1)))
        if not any(Wd.get(sx + a2, y + k, sz + b2) for a2, b2 in ((1, 0), (-1, 0), (0, 1), (0, -1))):   # keep the step on the shell
            if abs(sx - cx) >= abs(sz - cz): sx -= 1 if sx > cx else -1
            else: sz -= 1 if sz > cz else -1
        Wd.set(sx, y + k, sz, 'iron_block', 'slab')
    for x in range(int(cx - r - 3), int(cx + r + 4)):
        for z in range(int(cz - r - 3), int(cz + r + 4)):
            if max(abs(x - cx), abs(z - cz)) == r + 3: Wd.set(x, y, z, 'smooth_stone', 'walll', N if abs(z - cz) == r + 3 else E)


def lighthouse(Wd, x, y, z, h=18):
    for yy in range(0, h):
        cyl(Wd, x, z, 2.2, y + yy, y + yy, 'white_concrete' if (yy // 3) % 2 == 0 else 'red_concrete', hollow=False)
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            if math.hypot(dx, dz) <= 3.6: Wd.set(x + dx, y + h, z + dz, 'iron_block')
            if 3 < math.hypot(dx, dz) <= 3.6: Wd.set(x + dx, y + h + 1, z + dz, 'iron_bars', 'fence')
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            Wd.set(x + dx, y + h + 1, z + dz, 'glass', 'glass', N) if (dx, dz) != (0, 0) else Wd.set(x, y + h + 1, z, 'sea_lantern')
            Wd.set(x + dx, y + h + 2, z + dz, 'glass', 'glass', N) if (dx, dz) != (0, 0) else Wd.set(x, y + h + 2, z, 'sea_lantern')
            Wd.set(x + dx, y + h + 3, z + dz, 'red_concrete', 'slab')
    Wd.set(x, y + h + 4, z, 'lightning', 'chain')
    Wd.set(x, y, z - 2, None); Wd.set(x, y + 1, z - 2, None)
    Wd.set(x, y, z - 2, 'iron_door_lower', 'door', N); Wd.set(x, y + 1, z - 2, 'iron_door_upper', 'door', N)


def fish_hall(L, rng):
    W, D = 15, 24
    for x in range(W):
        for z in range(D):
            L.set(x, -1, z, 'smooth_stone')
            if x in (0, W - 1) and z % 4 == 0:
                for y in range(0, 6): L.set(x, y, z, 'polished_blackstone', 'wallpost')
    for x in range(-1, W + 1):
        d = min(x + 1, W - x)
        for z in range(-1, D + 1): L.set(x, 6 + d // 2, z, 'oxidized_cut_copper' if d < W // 2 else 'oxidized_cut_copper', 'stairs' if x < W // 2 or x > W // 2 else 'slab', E if x < W // 2 else W)
    for z in range(2, D - 2, 3):
        for x in (3, W - 4):
            L.set(x, 0, z, 'spruce_planks', 'table'); L.set(x, 1, z, rng.choice(['barrel', 'cod', 'cake', 'salmon']), 'cube' if rng.random() < .5 else 'cake')
    for z in range(0, D, 6): L.set(W // 2, 5, z, 'lantern', 'hanging')


def ship(Wd, x0, z0, L, B, kind, rng, ylev=0, along=E):
    """A moored ship along +x: hull from the keel to the deck (bottom paint under the waterline), a deck, and the kind's
    superstructure: 'cargo' steamer, 'tug', 'destroyer', 'sub' (submarine), 'frame' (hull ribs on a slipway)."""
    draft = {'cargo': 5, 'tug': 2, 'destroyer': 4, 'sub': 3, 'frame': 5}[kind]
    free = {'cargo': 4, 'tug': 2, 'destroyer': 3, 'sub': 1, 'frame': 4}[kind]
    hull = {'cargo': 'black_concrete', 'tug': 'black_concrete', 'destroyer': 'light_gray_concrete', 'sub': 'gray_concrete', 'frame': 'iron_bars'}[kind]
    deck = {'cargo': 'spruce_planks', 'tug': 'spruce_planks', 'destroyer': 'gray_concrete', 'sub': 'gray_concrete', 'frame': None}[kind]
    for i in range(L):
        t = i / (L - 1)
        bow = max(0.0, (t - 0.72) / 0.28)
        stern = max(0.0, (0.12 - t) / 0.12)
        half = B / 2 * math.sqrt(max(0.0, 1 - bow ** 1.6)) * (1 - 0.35 * stern)
        hw = int(round(half))
        for zz in range(-hw, hw + 1):
            for y in range(ylev - draft, ylev + free):
                k = abs(zz)
                lift = int(round(bow * 3))
                ky = y - lift if bow > 0 else y
                if kind == 'frame':
                    if (k == hw or y == ylev - draft) and i % 3 == 0: Wd.set(x0 + i, y + 6, z0 + zz, 'iron_bars', 'fence')
                    continue
                shell = k == hw or y == ylev - draft
                if not shell and y < ylev + free - 1: continue
                blk = ('red_terracotta' if kind in ('cargo', 'tug') else 'gray_concrete') if y < ylev else hull
                if y == ylev + free - 1 and not shell: blk = deck
                Wd.set(x0 + i, y + (lift if bow > 0 and y >= ylev else 0), z0 + zz, blk)
                if shell and bow > 0 and y == ylev:   # the bow sheer rises: close the side up to the lifted topside
                    for yy in range(ylev, ylev + lift): Wd.set(x0 + i, yy, z0 + zz, hull)
            if kind != 'frame' and k == hw if False else False: pass
        if kind in ('cargo', 'destroyer') and hw > 0:
            Wd.set(x0 + i, ylev + free, z0 - hw, 'iron_bars' if kind == 'destroyer' else hull, 'fence'); Wd.set(x0 + i, ylev + free, z0 + hw, 'iron_bars' if kind == 'destroyer' else hull, 'fence')
    yd = ylev + free
    if kind == 'cargo':
        mid = int(L * 0.55)
        for i in range(mid - 4, mid + 4):
            for zz in range(-B // 2 + 2, B // 2 - 1):
                for y in range(yd, yd + 5):
                    edge = i in (mid - 4, mid + 3) or abs(zz) == B // 2 - 2
                    if edge or y == yd + 4: Wd.set(x0 + i, y, z0 + zz, 'white_concrete' if y < yd + 4 else 'white_concrete')
                if (i - mid) % 2 == 0: Wd.set(x0 + mid + 3, yd + 3, z0 + zz, 'glass', 'glass', E)
        cyl(Wd, x0 + mid - 1, z0, 1.4, yd + 5, yd + 9, 'black_concrete', hollow=False)
        cyl(Wd, x0 + mid - 1, z0, 1.4, yd + 8, yd + 8, 'red_concrete', hollow=False)
        for hx in (int(L * 0.2), int(L * 0.35), int(L * 0.75)):
            for i in range(hx, hx + 4):
                for zz in range(-2, 3): Wd.set(x0 + i, yd, z0 + zz, 'dark_oak_trapdoor', 'trapdoor_bottom')
        for mx in (int(L * 0.28), int(L * 0.82)):
            for y in range(yd, yd + 12): Wd.set(x0 + mx, y, z0, 'dark_oak_planks', 'fence')
            for k in range(1, 6): Wd.set(x0 + mx + k, yd + 4, z0, 'dark_oak_planks', 'fencel', E)   # derrick boom
            Wd.set(x0 + mx + 5, yd + 3, z0, 'chain', 'chain'); Wd.set(x0 + mx + 5, yd + 2, z0, 'chain', 'chain')
    elif kind == 'tug':
        for i in range(L // 3, L // 3 + 4):
            for zz in (-1, 0, 1):
                for y in range(yd, yd + 3): Wd.set(x0 + i, y, z0 + zz, 'white_concrete' if y < yd + 2 else 'red_concrete')
        Wd.set(x0 + L // 3 + 3, yd + 1, z0, 'glass', 'glass', E)
        cyl(Wd, x0 + L // 3 + 1, z0, 0.6, yd + 3, yd + 5, 'black_concrete', hollow=False)
        for i in range(L):
            Wd.set(x0 + i, ylev, z0 - B // 2 - 1, 'black_wool', 'button', N) if i % 3 == 0 else None
    elif kind == 'destroyer':
        def turret(i, d, lift=0):
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    for y in range(yd, yd + 1 + lift): Wd.set(x0 + i + dx, y, z0 + dz, 'light_gray_concrete')
            M.big_cannon(Wd, x0 + i, yd + 1 + lift, z0, d, material='steel', chambers=1, barrels=2, breech='steel_sliding_breech')
        turret(int(L * 0.78), E); turret(int(L * 0.68), E, lift=1); turret(int(L * 0.12), W)
        for zz, d in ((-2, N), (2, S)): M.autocannon(Wd, x0 + int(L * 0.5), yd, z0 + zz, d, barrels=1)
        for i in range(int(L * 0.55), int(L * 0.64)):
            for zz in (-2, -1, 0, 1, 2):
                for y in range(yd, yd + 6 - (int(L * 0.64) - i) // 3): Wd.set(x0 + i, y, z0 + zz, 'light_gray_concrete')
            Wd.set(x0 + i, yd + 4, z0 - 2, 'glass', 'glass', N); Wd.set(x0 + i, yd + 4, z0 + 2, 'glass', 'glass', S)
        for y in range(yd + 5, yd + 15): Wd.set(x0 + int(L * 0.58), y, z0, 'gray_concrete', 'fence')
        for zz in (-2, -1, 1, 2): Wd.set(x0 + int(L * 0.58), yd + 12, z0 + zz, 'gray_concrete', 'fencel', S)
        for fx in (int(L * 0.42), int(L * 0.32)):
            cyl(Wd, x0 + fx, z0, 1.2, yd, yd + 5, 'gray_concrete', hollow=False)
            cyl(Wd, x0 + fx, z0, 1.2, yd + 5, yd + 5, 'black_concrete', hollow=False)
        for i in range(int(L * 0.2), int(L * 0.28)):
            Wd.set(x0 + i, yd, z0 - 1, 'gray_concrete', 'chainx', E); Wd.set(x0 + i, yd, z0 + 1, 'gray_concrete', 'chainx', E)
    elif kind == 'sub':
        for i in range(int(L * 0.4), int(L * 0.55)):
            for zz in (-1, 0, 1):
                for y in range(yd, yd + 3): Wd.set(x0 + i, y, z0 + zz, 'gray_concrete') if abs(zz) < 1 or y < yd + 2 else None
        Wd.set(x0 + int(L * 0.47), yd + 3, z0, 'gray_concrete', 'fence'); Wd.set(x0 + int(L * 0.47), yd + 4, z0, 'gray_concrete', 'fence')
        M.big_cannon(Wd, x0 + int(L * 0.62), yd, z0, E, material='cast_iron', chambers=1, barrels=2, breech='cast_iron_sliding_breech')


def dry_dock(Wd, x0, z0, L, B, depth, rng):
    for i in range(L + 2):
        for j in range(-B // 2 - depth, B // 2 + depth + 1):
            k = abs(j) - B // 2
            if i == 0 or i == L + 1:
                for y in range(-depth, 1): Wd.set(x0 + i, y, z0 + j, 'stone_bricks')
                continue
            if k <= 0:
                Wd.set(x0 + i, -depth - 1, z0 + j, 'stone_bricks')
                for y in range(-depth, 2): Wd.set(x0 + i, y, z0 + j, None)
                if j == 0 and i % 4 == 2: Wd.set(x0 + i, -depth, z0 + j, 'spruce_planks', 'slab')
            else:
                top = -depth + k
                for y in range(-depth - 1, min(top, 0) + 1): Wd.set(x0 + i, y, z0 + j, 'stone_bricks')
                if top <= 0: Wd.set(x0 + i, top + 1, z0 + j, 'stone_bricks', 'stairs', N if j > 0 else S) if top + 1 <= 0 else None
    for j in range(-B // 2 - depth, B // 2 + depth + 1):
        for y in range(-depth, 1): Wd.set(x0 + L + 1, y, z0 + j, 'iron_block' if abs(j) <= B // 2 else 'stone_bricks')


# ---- naval base

def uboat_pen(Wd, x0, z0, y0, bays, rng):
    """U-boat pen: a reinforced concrete bunker over wet berths opening to the sea (local +z), walls three thick, a thick
    ribbed roof, catwalks, two boats inside."""
    BW, D, H = 9, 40, 12
    W = bays * (BW + 3) + 3
    conc = 'light_gray_concrete'
    for x in range(x0, x0 + W):
        for z in range(z0, z0 + D):
            bi = (x - x0) % (BW + 3)
            wall = bi < 3
            for y in range(y0 - 6, y0 + H + 4):
                if y >= y0 + H: Wd.set(x, y, z, conc if y < y0 + H + 3 else ('smooth_stone' if (z - z0) % 4 else conc))
                elif wall or z < z0 + 3: Wd.set(x, y, z, conc)
                elif y < y0 - 1 + 1 and y >= y0 - 6:
                    Wd.set(x, y, z, 'water' if y <= y0 - 1 else None) if y <= y0 - 1 else None
                else: Wd.set(x, y, z, None)
            if wall and (z - z0) % 6 == 3 and z > z0 + 3:
                Wd.set(x, y0 + 2, z, None); Wd.set(x, y0 + 3, z, None)
            if not wall and z >= z0 + 3 and (bi == 3 or bi == BW + 2):
                Wd.set(x, y0, z, 'iron_trapdoor', 'trapdoor_bottom')
        if (x - x0) % (BW + 3) < 3:
            for y in range(y0 - 6, y0 + H + 3): Wd.set(x, y, z0 + D, conc)
    for b in range(bays):
        bx = x0 + 3 + b * (BW + 3) + BW // 2
        if b % 2 == 0: ship(Wd, bx - 0, z0 + 6, 28, 4, 'sub', rng, ylev=y0 - 1, along=S) if False else None
    for b in range(bays):
        for z in range(z0 + 5, z0 + 33, 1):
            pass
    # boats lie along z: build sub hulls manually
    for b in range(0, bays, 2):
        bx = x0 + 3 + b * (BW + 3) + BW // 2
        for z in range(z0 + 8, z0 + 34):
            t = (z - z0 - 8) / 26
            hw = 1 if 0.1 < t < 0.9 else 0
            for dx in range(-hw, hw + 1):
                Wd.set(bx + dx, y0 - 2, z, 'gray_concrete'); Wd.set(bx + dx, y0 - 1, z, 'gray_concrete')
            if 0.4 < t < 0.55:
                Wd.set(bx, y0, z, 'gray_concrete'); Wd.set(bx, y0 + 1, z, 'gray_concrete')
    for b in range(bays):
        bx = x0 + 3 + b * (BW + 3)
        M.gantry_crane(Wd, bx, bx + BW - 1, y0 + H - 1, z0 + 14, rng, hooks=1)
        M.gantry_crane(Wd, bx, bx + BW - 1, y0 + H - 1, z0 + 26, rng, hooks=2)
        Wd.set(bx + BW // 2, y0 + 10, z0 + 10, 'lantern', 'hanging')


def flak_tower(Wd, x0, z0, y0):
    S_ = 14
    for y in range(y0 - 1, y0 + 24):
        for x in range(x0, x0 + S_):
            for z in range(z0, z0 + S_):
                if x in (x0, x0 + S_ - 1) or z in (z0, z0 + S_ - 1) or y in (y0 - 1, y0 + 23):
                    Wd.set(x, y, z, 'light_gray_concrete')
        if y % 6 == 3:
            for i in range(3, S_ - 3, 3):
                Wd.set(x0 + i, y, z0, 'iron_bars', 'pane', N); Wd.set(x0, y, z0 + i, 'iron_bars', 'pane', W)
    for (cx, cz) in ((x0 - 1, z0 - 1), (x0 + S_ - 4, z0 - 1), (x0 - 1, z0 + S_ - 4), (x0 + S_ - 4, z0 + S_ - 4)):
        for x in range(cx, cx + 5):
            for z in range(cz, cz + 5):
                Wd.set(x, y0 + 24, z, 'light_gray_concrete')
                if x in (cx, cx + 4) or z in (cz, cz + 4): Wd.set(x, y0 + 25, z, 'light_gray_concrete', 'walll', N)
        gx, gz = cx + 2, cz + 2
        M.autocannon(Wd, gx, y0 + 25, gz, E if cx > x0 else W, barrels=2)
    Wd.set(x0 + 7, y0 + 24, z0 + 7, 'sea_lantern'); Wd.set(x0 + 7, y0 + 25, z0 + 7, 'iron_block', 'lantern')
    Wd.set(x0 + 6, y0, z0, None); Wd.set(x0 + 6, y0 + 1, z0, None)
    Wd.set(x0 + 6, y0, z0, 'iron_door_lower', 'door', N); Wd.set(x0 + 6, y0 + 1, z0, 'iron_door_upper', 'door', N)


def coastal_battery(Wd, x0, z0, y0, facing_sea=S):
    """Casemate on the cliff: a concrete box half under earth, an embrasure to the sea with the gun barrel, grass on the roof,
    an ammunition store and an observation post behind."""
    for x in range(x0, x0 + 11):
        for z in range(z0, z0 + 9):
            for y in range(y0 - 1, y0 + 5):
                edge = x in (x0, x0 + 10) or z in (z0, z0 + 8) or y in (y0 - 1, y0 + 4)
                Wd.set(x, y, z, 'light_gray_concrete' if edge else None)
            Wd.set(x, y0 + 5, z, 'grass_block'); Wd.set(x, y0 + 6, z, 'moss_carpet', 'carpet') if (x + z) % 3 == 0 else None
    for x in range(x0 + 3, x0 + 8):
        for y in range(y0 + 1, y0 + 3): Wd.set(x, y, z0 + 8, None)
    M.big_cannon(Wd, x0 + 5, y0, z0 + 4, S, material='built_up_steel', chambers=2, barrels=6)   # through the embrasure
    rng = __import__('random').Random(x0 * 31 + z0)
    M.ammo_rack(Wd, x0 + 1, y0, z0 + 1, 4, E, rng); M.ammo_rack(Wd, x0 + 6, y0, z0 + 1, 4, E, rng)
    gx, gz = x0 + 17, z0 + 7                   # open gun pit: a concrete parapet ring, the gun on its mount in the middle
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            d = max(abs(dx), abs(dz))
            Wd.set(gx + dx, y0 - 1, gz + dz, 'smooth_stone')
            if d == 3 and not (dz == 3 and abs(dx) <= 1): Wd.set(gx + dx, y0, gz + dz, 'light_gray_concrete', 'walll', N if abs(dz) == 3 else E)
    M.big_cannon(Wd, gx, y0, gz, S, material='steel', chambers=1, barrels=5, breech='steel_sliding_breech')
    M.ammo_rack(Wd, gx - 2, y0, gz - 2, 3, E, rng)
    for x in range(x0 + 2, x0 + 9): Wd.set(x, y0 + 3, z0 + 9, 'green_carpet' if x % 2 else 'lime_carpet', 'carpet')
    Wd.set(x0 + 5, y0, z0, None); Wd.set(x0 + 5, y0 + 1, z0, None)
    Wd.set(x0 + 5, y0, z0, 'iron_door_lower', 'door', N); Wd.set(x0 + 5, y0 + 1, z0, 'iron_door_upper', 'door', N)
    for x in range(x0 + 13, x0 + 17):
        for z in range(z0 - 1, z0 + 3):
            for y in range(y0, y0 + 3): Wd.set(x, y, z, 'light_gray_concrete') if x in (x0 + 13, x0 + 16) or z in (z0 - 1, z0 + 2) else None
            Wd.set(x, y0 + 3, z, 'light_gray_concrete')
        Wd.set(x, y0 + 1, z0 + 2, 'iron_bars', 'pane', S) if x in (x0 + 14, x0 + 15) else None


def barracks(L, W, rng):
    D, FH = 11, 4
    P = dict(v2.palette(rng), brick='bricks', stone='calcite', shutter=None, flowers=False)
    H = FH * 2
    v2.shell(L, W, D, H, P)
    door(L, W // 2, P, rng)
    for f in range(2):
        for x in range(1, W - 1):
            if x != W // 2 and x % 2: window(L, x, FH * f + 1, 1, 2, P, rng)
    for x in range(W): L.set(x, 3, 0, 'calcite')
    for k in range(-1, D // 2 + 1):
        for x in range(-1, W + 1):
            L.set(x, H + 1 + k, max(k, -1), P['roof'], 'stairs', S); L.set(x, H + 1 + k, D - 1 - k if k >= 0 else D, P['roof'], 'stairs', N)
    v3.close_eaves(L, W, D, H, H, P['brick'])
    v3.floor_layer(L, W, D, -1, rng); v3.floor_layer(L, W, D, FH - 1, rng)
    for f in range(2):
        for x in range(1, W - 2, 2):
            L.set(x, FH * f, D - 3, 'bed_blue', 'bed', N); L.set(x, FH * f, D - 2, 'bed_head', 'bed', N)
            L.set(x, FH * f, 2, 'barrel')
        for x in range(2, W - 2, 5): L.set(x, FH * f + 3, 5, 'lantern', 'hanging')


def fence_line(Wd, pts, y_of, wire=True):
    for (x0, z0), (x1, z1) in zip(pts, pts[1:]):
        n = max(abs(x1 - x0), abs(z1 - z0))
        for k in range(n + 1):
            x = int(round(x0 + (x1 - x0) * k / n)); z = int(round(z0 + (z1 - z0) * k / n))
            y = y_of(x, z)
            post = k % 4 == 0
            Wd.set(x, y, z, 'polished_blackstone' if post else 'iron_bars', 'wallpost' if post else 'pane', N if abs(x1 - x0) > abs(z1 - z0) else E)
            Wd.set(x, y + 1, z, 'polished_blackstone' if post else 'iron_bars', 'wallpost' if post else 'pane', N if abs(x1 - x0) > abs(z1 - z0) else E)
            if wire: Wd.set(x, y + 2, z, 'chain', 'chainx', E if abs(x1 - x0) > abs(z1 - z0) else S)


def watch_tower(Wd, x, y, z):
    for dx in (0, 2):
        for dz in (0, 2):
            for yy in range(0, 6): Wd.set(x + dx, y + yy, z + dz, 'spruce_log', 'wallpost')
    for dx in range(-1, 4):
        for dz in range(-1, 4):
            Wd.set(x + dx, y + 6, z + dz, 'spruce_planks', 'slab')
            if dx in (-1, 3) or dz in (-1, 3): Wd.set(x + dx, y + 7, z + dz, 'spruce_planks', 'fence')
            Wd.set(x + dx, y + 9, z + dz, 'spruce_planks', 'slab')
    for (dx, dz) in ((-1, -1), (3, -1), (-1, 3), (3, 3)): Wd.set(x + dx, y + 8, z + dz, 'spruce_planks', 'fence')
    Wd.set(x + 1, y + 7, z + 1, 'iron_block'); Wd.set(x + 1, y + 8, z + 1, 'sea_lantern', 'lantern')


def gatehouse(Wd, x, y, z, rng):
    for dx in range(0, 4):
        for dz in range(0, 4):
            for yy in range(0, 3):
                if dx in (0, 3) or dz in (0, 3): Wd.set(x + dx, y + yy, z + dz, 'white_concrete' if yy < 2 else 'glass', 'cube' if yy < 2 else 'glass', N)
            Wd.set(x + dx, y + 3, z + dz, 'dark_oak_planks', 'slab')
    Wd.set(x + 1, y, z, None); Wd.set(x + 1, y + 1, z, None)
    for k in range(1, 9):
        Wd.set(x + 3 + k, y + 1, z + 1, 'red_concrete' if (k // 2) % 2 == 0 else 'white_concrete', 'chainx', E)
    Wd.set(x + 4, y, z + 1, 'polished_blackstone', 'wallpost')


def slipway(Wd, x0, z0, L, rng):
    for i in range(L):
        for j in range(-6, 7):
            y = -3 + i // 6
            Wd.set(x0 + i, y, z0 + j, 'stone_bricks' if abs(j) > 3 else 'spruce_planks')
            for yy in range(y + 1, 3): Wd.set(x0 + i, yy, z0 + j, None) if Wd.get(x0 + i, yy, z0 + j) and Wd.get(x0 + i, yy, z0 + j)[0] in ('grass_block', 'dirt', 'stone', 'sand') else None
        if i % 5 == 0:
            for side in (-7, 7):
                for yy in range(0, 14): Wd.set(x0 + i, yy, z0 + side, 'spruce_planks', 'wallpost' if yy % 4 else 'cube')
    ship(Wd, x0 + 4, z0, L - 8, 9, 'frame', rng, ylev=0)
    for i in range(6, L - 6, 2):
        for j in (-6, 6):
            for yy in range(2, 10, 3): Wd.set(x0 + i, yy, z0 + j, 'spruce_planks', 'fencel', E)
