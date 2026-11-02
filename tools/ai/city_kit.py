#!/usr/bin/env python3
"""CITY-7: pre-war Rotterdam (1900-1940) buildings as block templates, built directly in Minecraft 1.20.1 block states.

Replaces CITY-6's export of the Python sample-board prototype (flat walls, flush windows). Rules come from two research notes kept
in docs/ai/research/city7-*.md (card: docs/ai/tasks/2026-11-03-city7-rotterdam-facades.md): the town (haven merchant houses with cornice fronts and a warehouse floor
under a tall bel-etage, gabled canal houses, 19th-century shop-houses and upper/lower flats, harbour warehouses with loading
doors and hoist beams, Kiefhoek rows, the Witte Huis, the post office, the town hall, the Beurs) and Minecraft facade technique
(glass one block behind the wall face with sills and lintels, 5/4-block storeys, 2:1 roofs, outlined gables, plinth and string
courses, consoles under the cornice, clustered brick noise, shopfronts with awnings, shutters, chimneys, dormers).

Lot frame (as CityHouses.Local): x along the street (0..w-1, east when the lot faces north), z from the front wall (0) into the
lot, -1 is the pavement (sills, consoles, awnings, shutters only), y from the ground floor (feet level; -1 is the floor/ground).
Block states are written for a lot facing north and turned in game (CityTemplates.turn). Output format as CITY-6
(src/main/resources/radaraddon/city/rotterdam.bin), so the game side is unchanged.

  python tools/ai/city_kit.py            write the resource
  python tools/ai/city_kit.py --check    compare a fresh export with the committed one
  python tools/ai/city_kit.py --dump DIR write one block list per street character for tools/ai/mc-render (previews)
"""
import gzip, io, math, os, pathlib, random, struct, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / 'src/main/resources/radaraddon/city/rotterdam.bin'
VERSION = 1
N, E, S, WEST = 'north', 'east', 'south', 'west'
AIR = 'air'

# ------------------------------------------------------------------------------------------------ materials and their shapes
MATS = {
    #  name: (full block, stairs, slab, wall)
    'bricks': ('bricks', 'brick_stairs', 'brick_slab', 'brick_wall'),
    'granite': ('granite', 'granite_stairs', 'granite_slab', 'granite_wall'),
    'red_terracotta': ('red_terracotta', 'brick_stairs', 'brick_slab', 'brick_wall'),
    'brown_terracotta': ('brown_terracotta', 'mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall'),
    'terracotta': ('terracotta', 'brick_stairs', 'brick_slab', 'brick_wall'),
    'mud_bricks': ('mud_bricks', 'mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall'),
    'nether_bricks': ('nether_bricks', 'nether_brick_stairs', 'nether_brick_slab', 'nether_brick_wall'),
    'end_stone_bricks': ('end_stone_bricks', 'end_stone_brick_stairs', 'end_stone_brick_slab', 'end_stone_brick_wall'),
    'smooth_sandstone': ('smooth_sandstone', 'smooth_sandstone_stairs', 'smooth_sandstone_slab', 'sandstone_wall'),
    'cut_sandstone': ('cut_sandstone', 'sandstone_stairs', 'cut_sandstone_slab', 'sandstone_wall'),
    'calcite': ('calcite', 'polished_diorite_stairs', 'polished_diorite_slab', 'diorite_wall'),
    'smooth_quartz': ('smooth_quartz', 'smooth_quartz_stairs', 'smooth_quartz_slab', 'diorite_wall'),
    'quartz_bricks': ('quartz_bricks', 'quartz_stairs', 'quartz_slab', 'diorite_wall'),
    'white_concrete': ('white_concrete', 'quartz_stairs', 'quartz_slab', 'diorite_wall'),
    'stone_bricks': ('stone_bricks', 'stone_brick_stairs', 'stone_brick_slab', 'stone_brick_wall'),
    'polished_andesite': ('polished_andesite', 'polished_andesite_stairs', 'polished_andesite_slab', 'andesite_wall'),
    'smooth_stone': ('smooth_stone', 'stone_stairs', 'smooth_stone_slab', 'stone_brick_wall'),
    'polished_deepslate': ('polished_deepslate', 'polished_deepslate_stairs', 'polished_deepslate_slab', 'polished_deepslate_wall'),
    'deepslate_bricks': ('deepslate_bricks', 'deepslate_brick_stairs', 'deepslate_brick_slab', 'deepslate_brick_wall'),
    'deepslate_tiles': ('deepslate_tiles', 'deepslate_tile_stairs', 'deepslate_tile_slab', 'deepslate_tile_wall'),
    'blackstone_bricks': ('polished_blackstone_bricks', 'polished_blackstone_brick_stairs', 'polished_blackstone_brick_slab', 'polished_blackstone_brick_wall'),
    'polished_blackstone': ('polished_blackstone', 'polished_blackstone_stairs', 'polished_blackstone_slab', 'polished_blackstone_wall'),
    'red_nether_bricks': ('red_nether_bricks', 'red_nether_brick_stairs', 'red_nether_brick_slab', 'red_nether_brick_wall'),
    'packed_mud': ('packed_mud', 'mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall'),
    'mangrove': ('mangrove_planks', 'mangrove_stairs', 'mangrove_slab', 'mud_brick_wall'),
    'dark_oak': ('dark_oak_planks', 'dark_oak_stairs', 'dark_oak_slab', 'dark_oak_fence'),
    'spruce': ('spruce_planks', 'spruce_stairs', 'spruce_slab', 'spruce_fence'),
    'oak': ('oak_planks', 'oak_stairs', 'oak_slab', 'oak_fence'),
    'copper': ('waxed_oxidized_cut_copper', 'waxed_oxidized_cut_copper_stairs', 'waxed_oxidized_cut_copper_slab', 'prismarine_wall'),
}

# brick families: base, clustered secondary, rare accent, darker (plinth rows, under sills, eaves)
BRICK = {
    'red': ('bricks', 'granite', 'bricks', 'bricks'),
    'brown': ('bricks', 'granite', 'granite', 'bricks'),
    'yellow': ('end_stone_bricks', 'smooth_sandstone', 'sandstone', 'smooth_sandstone'),
    'stucco': ('smooth_quartz', 'calcite', 'white_concrete', 'calcite'),
    'white_glazed': ('quartz_bricks', 'quartz_bricks', 'smooth_quartz', 'calcite'),
    'grey_glazed': ('smooth_stone', 'polished_andesite', 'smooth_stone', 'polished_andesite'),
    'plaster': ('white_concrete', 'calcite', 'white_concrete', 'calcite'),
}
WOODS = ('dark_oak', 'spruce', 'warped', 'mangrove', 'oak')     # doors, shutters
TRIMS = ('smooth_sandstone', 'smooth_sandstone', 'calcite', 'smooth_quartz')
ROOFS = ('deepslate_tiles', 'deepslate_tiles', 'deepslate_tiles', 'blackstone_bricks', 'red_nether_bricks')


def full(m):
    return MATS[m][0] if m in MATS else m


def stairs(m, facing, half='bottom'):
    return '%s[facing=%s,half=%s]' % (MATS[m][1], facing, half)


def slab(m, t='bottom'):
    return '%s[type=%s]' % (MATS[m][2], t)


def wall_of(m):
    return MATS[m][3]


def trapdoor(wood, facing, half='bottom', open_=False):
    return '%s_trapdoor[facing=%s,half=%s,open=%s]' % (wood, facing, half, 'true' if open_ else 'false')


def door(wood, half, facing=S, hinge='left'):
    """Street doors face south in a north-facing lot (as placed from the street); back doors face north."""
    return '%s_door[facing=%s,half=%s,hinge=%s,open=false]' % (wood, facing, half, hinge)


def opposite(f):
    return {N: S, S: N, E: WEST, WEST: E}[f]


# ------------------------------------------------------------------------------------------------ the lot canvas
class Lot:
    def __init__(self, name, kind, w, d, rng, terrace=True):
        self.name, self.kind, self.w, self.d, self.rng, self.terrace = name, kind, w, d, rng, terrace
        self.c = {}
        self.door = None
        self.seed = rng.randrange(1 << 30)
        self.air_top = {}            # (x, z) -> clear terrain up to this y

    def put(self, x, y, z, s):
        if s is not None:
            self.c[(x, y, z)] = s

    def get(self, x, y, z):
        return self.c.get((x, y, z))

    def box(self, x0, y0, z0, x1, y1, z1, s):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.put(x, y, z, s(x, y, z) if callable(s) else s)

    # clustered value noise in [0, 1): blobs about 3 blocks across
    def noise(self, x, y, z, salt=0):
        def h(i, j, k):
            v = (i * 73856093) ^ (j * 19349663) ^ (k * 83492791) ^ (self.seed + salt * 7919)
            v = (v ^ (v >> 13)) * 1274126177 & 0xffffffff
            return ((v ^ (v >> 16)) & 0xffff) / 65536.0
        fx, fy, fz = x / 3.0, y / 3.0, z / 3.0
        ix, iy, iz = math.floor(fx), math.floor(fy), math.floor(fz)
        tx, ty, tz = fx - ix, fy - iy, fz - iz
        tx, ty, tz = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty), tz * tz * (3 - 2 * tz)
        acc = 0.0
        for dx in (0, 1):
            for dy in (0, 1):
                for dz in (0, 1):
                    wgt = (tx if dx else 1 - tx) * (ty if dy else 1 - ty) * (tz if dz else 1 - tz)
                    acc += wgt * h(ix + dx, iy + dy, iz + dz)
        return acc

    def jitter(self, x, y, z):
        v = (x * 668265263) ^ (y * 2246822519) ^ (z * 3266489917) ^ self.seed
        v = (v ^ (v >> 15)) * 2654435761 & 0xffffffff
        return (v & 0xffff) / 65536.0


class Style:
    """A building's materials: brick family (clustered noise), trim stone, plinth, roof, woodwork."""

    def __init__(self, lot, brick='red', trim=None, plinth='polished_deepslate', roof=None, wood=None, shutters=None):
        r = lot.rng
        self.lot = lot
        self.brick = brick
        self.trim = trim or r.choice(TRIMS)
        self.plinth = plinth
        self.roof = roof or r.choice(ROOFS)
        self.wood = wood or r.choice(WOODS)
        self.shutters = shutters if shutters is not None else (r.random() < 0.4)
        self.shutter_wood = r.choice(('spruce', 'warped', 'dark_oak', 'mangrove'))
        self.frame = 'smooth_quartz' if brick not in ('stucco', 'plaster', 'white_glazed') else 'polished_andesite'
        self.floor = r.choice(('spruce', 'oak', 'dark_oak'))

    def wall(self, x, y, z, dark=False):
        base, sec, acc, drk = BRICK[self.brick]
        n = self.lot.noise(x, y, z)
        j = self.lot.jitter(x, y, z)
        if dark and n > 0.55:
            return full(drk) if drk in MATS else drk
        if n > 0.70:
            b = sec
        elif j < 0.025:
            b = acc
        else:
            b = base
        return full(b) if b in MATS else b

    def wall_mat(self):
        return BRICK[self.brick][0]


# ------------------------------------------------------------------------------------------------ facade parts
BAYS = {
    3: ['WpW', 'WWW'], 4: ['pWWp', 'WppW'], 5: ['WWpWW', 'WpWpW'], 6: ['WpWWpW', 'WWppWW'], 7: ['WWpWpWW', 'WpWpWpW'],
    8: ['WWpWWpWW'], 9: ['pWWpWpWWp', 'WpWpWpWpW'], 10: ['WWpWWpWWpW'[::-1][:10], 'WpWWpWWpWp'[:10]],
    11: ['WWpWWpWWpWW'], 13: ['WWpWWpWpWWpWW'], 15: ['WpWWpWWpWWpWWpW'], 17: ['WpWWpWWpWpWWpWWpW'], 19: ['WpWWpWWpWWpWWpWWpWW'[:19]],
}


def bays(inner, rng):
    """Window runs [(x0, width)] across the inner facade x = 1 .. inner (party walls at 0 and inner + 1)."""
    pats = BAYS.get(inner)
    if not pats:
        pats = ['p'.join(['WW'] * ((inner + 1) // 3))[:inner].ljust(inner, 'p')]
    pat = rng.choice(pats)
    runs, x = [], 1
    while x <= inner:
        if pat[x - 1] == 'W':
            x0 = x
            while x <= inner and pat[x - 1] == 'W':
                x += 1
            runs.append((x0, x - x0))
        else:
            x += 1
    return runs


def window(L, st, x0, w, y0, h, lintel='stone', sill=True, shutters=False, pots=False, deep=True, z=0, bars=False):
    """A window w x h at x0..x0+w-1, y0..y0+h-1 in the front wall at z (0 = street face): glass one block in (z+1) with a white
    frame reveal, a projecting stone sill under it and a lintel (stone with ears / brick arch / none) over it."""
    zi = z + 1 if deep else z
    for x in range(x0, x0 + w):
        for y in range(y0, y0 + h):
            if deep:
                L.put(x, y, z, AIR)
            L.put(x, y, zi, 'iron_bars' if bars and y < y0 + h else 'glass_pane')
    if deep:   # white frame in the reveal's back corners above and beside the glass
        for y in range(y0, y0 + h):
            for x in (x0 - 1, x0 + w):
                if L.get(x, y, zi) not in (None, AIR, 'glass_pane'):
                    L.put(x, y, zi, full(st.frame))
        for x in range(x0 - 1, x0 + w + 1):
            if L.get(x, y0 + h, zi) not in (None, AIR):
                L.put(x, y0 + h, zi, full(st.frame))
    if sill:
        for x in range(x0, x0 + w):
            L.put(x, y0 - 1, z, full(st.trim))
            L.put(x, y0 - 1, z - 1, slab(st.trim, 'top'))
        if pots and w >= 1 and L.rng.random() < 0.7:
            for x in range(x0, x0 + w):
                if L.rng.random() < 0.6:
                    L.put(x, y0, z - 1, L.rng.choice(('potted_red_tulip', 'potted_poppy', 'potted_pink_tulip', 'potted_azalea_bush', 'potted_white_tulip')))
    if lintel == 'stone':
        for x in range(x0 - 1, x0 + w + 1):
            if L.get(x, y0 + h, z) is not None:
                L.put(x, y0 + h, z, full(st.trim))
    elif lintel == 'arch' and w >= 2:
        L.put(x0, y0 + h - 1, z, stairs(st.wall_mat(), E, 'top'))
        L.put(x0 + w - 1, y0 + h - 1, z, stairs(st.wall_mat(), WEST, 'top'))
        for x in range(x0 - 1, x0 + w + 1):
            L.put(x, y0 + h, z, full(st.trim) if x in (x0 + (w - 1) // 2, x0 + w // 2) else st.wall(x, y0 + h, z))
    elif lintel == 'keystone':
        key = {'smooth_sandstone': 'chiseled_sandstone', 'cut_sandstone': 'chiseled_sandstone', 'stone_bricks': 'chiseled_stone_bricks'}.get(st.trim, 'chiseled_quartz_block')
        for x in range(x0 - 1, x0 + w + 1):
            L.put(x, y0 + h, z, key if (w % 2 == 1 and x == x0 + w // 2) else full(st.trim))
    if shutters:
        for x in (x0 - 1, x0 + w):
            for y in range(y0, y0 + h):
                L.put(x, y, z - 1, trapdoor(st.shutter_wood, N, 'bottom', True))


def front_door(L, st, x, y=0, z=0, wood=None, fanlight=True, recess=0):
    """A street door at (x, y, z + recess) with a fanlight over it; the opening in front of a recessed door stays open."""
    wood = wood or st.wood
    zd = z + recess
    for k in range(recess):
        L.put(x, y, z + k, AIR)
        L.put(x, y + 1, z + k, AIR)
    L.put(x, y, zd, door(wood, 'lower'))
    L.put(x, y + 1, zd, door(wood, 'upper'))
    if fanlight:
        L.put(x, y + 2, z, AIR if recess == 0 else AIR)
        L.put(x, y + 2, zd + (0 if recess else 1), 'glass_pane')
        if recess == 0:
            L.put(x, y + 2, z, AIR)
    if L.door is None:
        L.door = (x, y, zd)


def side_bands(L, st, W, D, ys, top):
    """Trim bands round the party walls at the floor lines and a coping row at the eave: a side wall left bare by a gap in the
    row still reads as part of the facade."""
    for y in list(ys) + [top - 1]:
        for x in (0, W - 1):
            for z in range(0, D):
                cur = L.get(x, y, z)
                if cur is not None and cur != AIR and 'glass' not in cur and 'door' not in cur:
                    L.put(x, y, z, full(st.trim))


def string_course(L, st, y, x0, x1, z=0):
    for x in range(x0, x1 + 1):
        if L.get(x, y, z) not in (AIR, 'glass_pane'):
            L.put(x, y, z, full(st.trim))


def cornice(L, st, y, x0, x1, consoles=True, parapet=True, z=0):
    """Frieze at y (trim), consoles under a row of upside-down stairs at y + 1 (projecting), a slab cap at y + 2."""
    for x in range(x0, x1 + 1):
        L.put(x, y, z, full(st.trim))
        if consoles and (x - x0) % 2 == 0:
            L.put(x, y, z - 1, stairs(st.trim, S, 'top'))
        L.put(x, y + 1, z, full(st.trim))
        L.put(x, y + 1, z - 1, stairs(st.trim, S, 'top'))
        if parapet:
            L.put(x, y + 2, z, slab(st.trim, 'bottom'))
            L.put(x, y + 2, z - 1, slab(st.trim, 'bottom'))


def plinth(L, st, x0, x1, rows=1, z=0):
    for x in range(x0, x1 + 1):
        for y in range(0, rows):
            if L.get(x, y, z) not in (AIR, 'glass_pane') and 'door' not in (L.get(x, y, z) or ''):
                L.put(x, y, z, full(st.plinth))
        L.put(x, -1, z, full(st.plinth))


def shopfront(L, st, x0, x1, h=5, z=0, awning=True):
    """A shop ground floor across x0..x1: dark wood piers, glass on a dark riser, a recessed door, a fascia with a sign, an
    awning of top-half trapdoors under striped carpet."""
    wood = 'dark_oak' if L.rng.random() < 0.6 else 'spruce'
    mid = (x0 + x1) // 2 if L.rng.random() < 0.5 else (x1 - 1 if x1 - x0 >= 3 else x1)
    for x in range(x0, x1 + 1):
        pier = x in (x0, x1)
        for y in range(0, h):
            for zz in (z, z + 1):
                L.put(x, y, zz, AIR)
        if pier:
            for y in range(0, h - 1):
                L.put(x, y, z, 'stripped_%s_log[axis=y]' % wood)
            continue
        L.put(x, 0, z, full('polished_deepslate'))
        for y in range(1, h - 2):
            L.put(x, y, z, 'glass_pane')
        L.put(x, h - 2, z, 'glass_pane' if h > 4 else full(wood))
        L.put(x, h - 1, z, full(wood))
    for x in range(x0, x1 + 1):
        L.put(x, h - 1, z, full(wood))
    front_door(L, st, mid, 0, z, wood=wood, fanlight=False, recess=1)
    L.put(mid, 2, z, 'glass_pane')
    # sign on the fascia, awning
    sx = x0 + 1 if mid != x0 + 1 else x1 - 1
    L.put(sx, h - 1, z - 1, '%s_wall_sign[facing=north]' % wood)
    if awning:
        colours = L.rng.choice((('white', 'red'), ('white', 'green'), ('white', 'blue'), ('yellow', 'brown'), ('white', 'orange')))
        for x in range(x0, x1 + 1):
            L.put(x, h - 2, z - 1, trapdoor(wood, S, 'top'))
            L.put(x, h - 1, z - 1, '%s_carpet' % colours[(x - x0) % 2])
    else:
        L.put(x0, h - 2, z - 1, 'lantern[hanging=true]') if False else None


def hoist(L, x, y, z=-1):
    L.put(x, y, z, 'dark_oak_fence')
    L.put(x, y - 1, z, 'chain[axis=y]')


def chimney(L, st, x, z, y0, y1):
    """A brick stack through the roof at the ridge, two pots on top."""
    for y in range(y0, y1 + 1):
        L.put(x, y, z, full('bricks') if L.jitter(x, y, z) > 0.2 else full('granite'))
    L.put(x, y1, z, full(st.trim))
    L.put(x, y1 + 1, z, wall_of('bricks'))


# ------------------------------------------------------------------------------------------------ shells, roofs, gables
def shell(L, st, W, D, top, front_thick=True, side_windows=False):
    """Party walls x = 0 and W - 1, back wall z = D - 1, front wall z = 0 (and its inner layer z = 1) from y = 0 to top - 1;
    floor at y = -1; everything inside is air (cleared terrain)."""
    for y in range(-1, top):
        for x in range(W):
            for z in range(D):
                edge = x in (0, W - 1) or z in (0, D - 1) or (front_thick and z == 1)
                if y == -1:
                    L.put(x, y, z, full(st.plinth) if edge else full(st.floor))
                elif edge:
                    L.put(x, y, z, st.wall(x, y, z, dark=y < 2))
                else:
                    L.put(x, y, z, AIR)


def floors_at(L, st, W, D, ys, stair_x=None, stair_z=2):
    """Plank floors at each y in ys (the walking level is y + 1), with a stair run up the side wall from the floor below."""
    sx = W - 2 if stair_x is None else stair_x
    prev = 0
    for fy in ys:
        rise = fy + 1 - prev
        run = list(range(stair_z, stair_z + rise))
        for x in range(1, W - 1):
            for z in range(2, D - 1):
                L.put(x, fy, z, full(st.floor))
        # stair from prev up to fy + 1
        for i, z in enumerate(run):
            if z >= D - 1:
                break
            L.put(sx, prev + i, z, stairs(st.floor, S))
            for k in range(prev + i + 1, prev + i + 4):
                if k <= fy:
                    L.put(sx, k, z, AIR)
        prev = fy + 1


def gable_roof(L, st, W, D, eave, z0=1, z1=None, roof=None, ridge_cap=True):
    """Saddle roof, ridge front to back, 2:1 pitch (a stair on a block per step) from the party walls up; returns the roof height
    function h(x) (top cell y)."""
    roof = roof or st.roof
    z1 = D - 1 if z1 is None else z1
    half = (W - 1) / 2.0

    def h(x):
        return eave + 2 * int(min(x, W - 1 - x))
    for x in range(W):
        top = h(x)
        for z in range(z0, z1 + 1):
            ridge = (W % 2 == 1 and x == W // 2) or (W % 2 == 0 and x in (W // 2 - 1, W // 2))
            if ridge:
                L.put(x, top, z, full(roof))
                L.put(x, top + 1, z, slab(roof) if not ridge_cap else wall_of(roof) if MATS[roof][3] and 'fence' not in MATS[roof][3] else slab(roof))
            else:
                L.put(x, top, z, stairs(roof, E if x < half else WEST))
                L.put(x, top - 1, z, full(roof))
            for y in range(eave, top - (0 if ridge else 1)):
                if L.get(x, y, z) is None or z not in (z1,):
                    if x not in (0, W - 1) and z != z1:
                        L.put(x, y, z, AIR)
        # back gable wall under the roof
        for y in range(eave, top - 1 if not ((W % 2 == 1 and x == W // 2)) else top):
            L.put(x, y, z1, st.wall(x, y, z1))
    if W % 2 == 0:
        for z in range(z0, z1 + 1):
            for x in (W // 2 - 1, W // 2):
                L.put(x, h(x) + 1, z, slab(roof))
    return h


def step_gable(L, st, W, eave, h, z=0):
    """Front wall above the eave in steps two rows high, one column in per step: a trim slab on each tread, a finial on top."""
    top = 0
    for x in range(W):
        t = h(x) + 2
        top = max(top, t)
        for y in range(eave, t):
            L.put(x, y, z, st.wall(x, y, z))
        L.put(x, t - 1, z, full(st.trim))
        L.put(x, t, z, slab(st.trim))
    mid = W // 2
    L.put(mid, top + 1, z, 'lightning_rod[facing=up]') if W % 2 else None
    return top


def spout_gable(L, st, W, eave, h, z=0):
    """Gable following the roof one block above it, coping stairs on the slopes, a 1-3 wide spout two rows high with a slab cap."""
    mid_lo, mid_hi = (W - 1) // 2, W // 2
    top = 0
    for x in range(W):
        t = h(x) + 1
        if mid_lo - 1 <= x <= mid_hi + 1 and W >= 7:
            t = h(mid_lo) + 3
        top = max(top, t)
        for y in range(eave, t):
            L.put(x, y, z, st.wall(x, y, z))
        if t == top or (W >= 7 and mid_lo - 1 <= x <= mid_hi + 1):
            L.put(x, t, z, slab(st.trim))
        else:
            L.put(x, t, z, stairs(st.trim, E if x < mid_lo else WEST))
    return top


def neck_gable(L, st, W, eave, h, z=0):
    """Shoulders at ~40 % of the gable, then a neck W - 4 wide straight up; stair 'claws' at the shoulders, a pediment on top."""
    mid_lo, mid_hi = (W - 1) // 2, W // 2
    gh = h(mid_lo) - eave + 3
    sh = eave + max(2, int(gh * 0.4))
    n0, n1 = 2, W - 3
    top = eave + gh
    for x in range(W):
        t = sh if x < n0 or x > n1 else top
        for y in range(eave, t):
            L.put(x, y, z, st.wall(x, y, z))
        if x < n0 or x > n1:
            L.put(x, t, z, slab(st.trim))
    for x in (n0 - 1, n1 + 1):         # claws
        L.put(x, sh, z, stairs(st.trim, E if x < n0 else WEST))
        L.put(x, sh + 1, z, stairs(st.trim, WEST if x < n0 else E, 'top'))
    for x in range(n0, n1 + 1):         # pediment
        L.put(x, top, z, stairs(st.trim, E, 'bottom') if x == n0 else stairs(st.trim, WEST) if x == n1 else full(st.trim))
    for x in range(n0 + 1, n1):
        L.put(x, top + 1, z, slab(st.trim))
    # roof behind the shoulders must stay hidden: no roof cell may rise above the shoulder outside the neck
    return top + 1


def bell_gable(L, st, W, eave, h, z=0):
    """Curved outline: insets 0, 0, 1, 1, 1, 1, 2, 3 per side from the bottom, stairs at each change, a slab arc on top."""
    ins = [0, 0, 1, 1, 1, 1, 2, 2, 3, 3]
    rows = max(6, min(len(ins), h((W - 1) // 2) - eave + 3))
    for r in range(rows):
        i = ins[min(r, len(ins) - 1)] if W >= 7 else min(ins[min(r, len(ins) - 1)], (W - 3) // 2)
        y = eave + r
        for x in range(i, W - i):
            L.put(x, y, z, st.wall(x, y, z))
        nxt = ins[min(r + 1, len(ins) - 1)] if r + 1 < rows else W
        if r + 1 < rows and nxt > i:
            L.put(i, y + 1, z, stairs(st.trim, E))
            L.put(W - 1 - i, y + 1, z, stairs(st.trim, WEST))
    ytop = eave + rows
    i = ins[min(rows - 1, len(ins) - 1)]
    for x in range(i, W - i):
        L.put(x, ytop, z, slab(st.trim) if x not in (i, W - 1 - i) else stairs(st.trim, E if x == i else WEST))
    # an oculus or hoist door in the bell
    return ytop


def clip_roof(L, W, z0, z1, y_max_at):
    """Removes roof cells that would show over a gable outline (y above y_max_at(x)) in the first rows behind the front."""
    for (x, y, z) in list(L.c):
        if z0 <= z <= z1 and y > y_max_at(x) and x not in (0, W - 1):
            del L.c[(x, y, z)]


# ------------------------------------------------------------------------------------------------ interiors and yards
def furnish(L, st, W, D, y0, fh, role, z0=2, stair_x=None):
    """Furniture on a floor whose walking level is y0 (rooms from z0 to D - 2), and a hanging lantern."""
    r = L.rng
    sx = W - 2 if stair_x is None else stair_x
    x0, x1 = 1, W - 3 if sx == W - 2 else W - 2
    zb = D - 2
    free = lambda x, z: L.get(x, y0, z) == AIR and L.get(x, y0 - 1, z) not in (None, AIR)
    if role == 'shop':
        for z in range(z0 + 2, min(zb, z0 + 6)):
            if free(x0, z):
                L.put(x0, y0, z, r.choice(('barrel[facing=up]', 'bookshelf', 'barrel[facing=east]')))
                L.put(x0, y0 + 1, z, r.choice(('barrel[facing=up]', 'bookshelf', 'flower_pot', 'cake[bites=0]')) if r.random() < 0.6 else AIR)
        cz = min(zb - 1, z0 + 4)
        for x in range(x0 + 1, x1 + 1):
            if free(x, cz):
                L.put(x, y0, cz, slab(st.floor, 'top') if x != x1 else '%s_trapdoor[facing=north,half=top,open=false]' % ('spruce'))
    elif role == 'living':
        tx, tz = (x0 + x1) // 2, min(zb - 1, z0 + 3)
        if free(tx, tz):
            L.put(tx, y0, tz, 'dark_oak_fence')
            L.put(tx, y0 + 1, tz, 'oak_pressure_plate') if False else L.put(tx, y0 + 1, tz, 'potted_red_tulip' if r.random() < 0.5 else AIR)
            for (dx, dz, f) in ((0, -1, S), (0, 1, N)):
                if free(tx + dx, tz + dz):
                    L.put(tx + dx, y0, tz + dz, stairs(st.floor, f))
        if free(x0, zb):
            L.put(x0, y0, zb, r.choice(('smoker[facing=east]', 'furnace[facing=east]', 'bookshelf')))
        if free(x0, zb - 1):
            L.put(x0, y0, zb - 1, 'bookshelf')
        for x in range(x0, x1 + 1):
            for z in range(z0 + 1, zb):
                if free(x, z) and r.random() < 0.15 and L.get(x, y0, z) == AIR:
                    pass
    elif role == 'bed':
        bx, bz = x0, zb - 1
        if free(bx, bz) and free(bx, bz + 1):
            col = r.choice(('red', 'white', 'blue', 'green', 'yellow'))
            L.put(bx, y0, bz + 1, '%s_bed[facing=south,part=head]' % col)
            L.put(bx, y0, bz, '%s_bed[facing=south,part=foot]' % col)
        if free(bx, bz - 1):
            L.put(bx, y0, bz - 1, 'barrel[facing=up]')
        for x in range(x0 + 1, x1 + 1):
            if free(x, zb) and r.random() < 0.5:
                L.put(x, y0, zb, r.choice(('bookshelf', 'barrel[facing=up]', 'chiseled_bookshelf[facing=north]')))
    elif role == 'store':
        for x in range(x0, x1 + 1):
            for z in range(z0 + 1, zb + 1):
                if free(x, z) and r.random() < 0.35:
                    L.put(x, y0, z, r.choice(('barrel[facing=up]', 'hay_block[axis=y]', 'barrel[facing=up]', 'spruce_planks')))
                    if r.random() < 0.3 and L.get(x, y0 + 1, z) == AIR:
                        L.put(x, y0 + 1, z, 'barrel[facing=up]')
    # lantern under the ceiling, away from the stair
    lx, lz = (x0 + x1) // 2, (z0 + zb) // 2
    if L.get(lx, y0 + fh - 2, lz) == AIR and L.get(lx, y0 + fh - 1, lz) not in (None, AIR):
        L.put(lx, y0 + fh - 2, lz, 'lantern[hanging=true]')
    for x in range(x0, x1 + 1):
        for z in range(z0, zb + 1):
            if free(x, z) and (x + z) % 3 == 0 and role in ('living', 'bed') and r.random() < 0.5:
                L.put(x, y0, z, '%s_carpet' % r.choice(('red', 'brown', 'blue', 'green', 'white')))


def back_door(L, st, x, D):
    L.put(x, 0, D - 1, door(st.wood, 'lower', N))
    L.put(x, 1, D - 1, door(st.wood, 'upper', N))


def back_windows(L, st, W, D, ys, h=2):
    for y in ys:
        for (x0, w) in bays(W - 2, L.rng):
            for x in range(x0, x0 + w):
                for yy in range(y, y + h):
                    L.put(x, yy, D - 1, 'glass_pane')
            for x in range(x0, x0 + w):
                L.put(x, y - 1, D - 1, full(st.trim) if L.rng.random() < 0.5 else L.get(x, y - 1, D - 1))


def yard(L, st, W, z0, z1, terrace=True):
    """Back yard z0..z1: grass and a path, a low brick wall round it, a washing line on fence posts, a shed or a vegetable bed,
    a rain barrel by the back door."""
    r = L.rng
    if z1 < z0:
        return
    for x in range(W):
        for z in range(z0, z1 + 1):
            L.put(x, -1, z, 'grass_block[snowy=false]')
            for y in range(0, 5):
                L.put(x, y, z, AIR)
    px = r.randrange(1, W - 1)
    for z in range(z0, z1 + 1):
        L.put(px, -1, z, 'dirt_path')
    for z in range(z0, z1 + 1):
        for x in (0, W - 1):
            L.put(x, 0, z, wall_of('bricks') if terrace else 'spruce_fence')
            if terrace:
                L.put(x, 1, z, wall_of('bricks') if z % 3 == 0 else AIR)
    for x in range(W):
        L.put(x, 0, z1, wall_of('bricks'))
    L.put(px, 0, z1, 'spruce_fence_gate[facing=south,open=false]')
    if z1 - z0 >= 3 and W >= 5:
        lz = (z0 + z1) // 2
        a, b = 1, W - 2
        for x in (a, b):
            if x != px:
                L.put(x, 0, lz, 'spruce_fence')
                L.put(x, 1, lz, 'spruce_fence')
                L.put(x, 2, lz, 'spruce_fence')
        for x in range(a + 1, b):
            L.put(x, 2, lz, 'tripwire[east=true,west=true,north=false,south=false,attached=false,powered=false,disarmed=false]')
            if r.random() < 0.4:
                L.put(x, 1, lz, '%s_wall_banner[facing=north]' % r.choice(('white', 'light_blue', 'pink', 'yellow', 'white')))
    corner = W - 2 if px < W // 2 else 1
    zc = z1 - 1
    choice = r.random()
    if choice < 0.4 and z1 - z0 >= 3:
        for x in range(1, W - 1):
            if x == px:
                continue
            L.put(x, -1, zc, 'farmland[moisture=7]')
            L.put(x, 0, zc, r.choice(('wheat[age=7]', 'carrots[age=7]', 'potatoes[age=7]', 'beetroots[age=3]')))
    elif choice < 0.75:
        for x in range(1, W - 1):
            if x != px and r.random() < 0.6:
                L.put(x, 0, zc, r.choice(('red_tulip', 'orange_tulip', 'white_tulip', 'pink_tulip', 'cornflower', 'poppy', 'azure_bluet')))
    else:
        L.put(corner, 0, zc, 'spruce_planks')
        L.put(corner, 1, zc, 'spruce_planks')
        L.put(corner, 2, zc, slab('spruce'))
    if L.get(1, 0, z0) == AIR:
        L.put(1, 0, z0, 'barrel[facing=up]')


def finish(L, top_at):
    """Clears terrain inside the lot: air from the floor up to the building's top (or 5 over the yard) where nothing is set."""
    for x in range(L.w):
        for z in range(L.d):
            t = top_at(x, z)
            for y in range(0, t + 1):
                if (x, y, z) not in L.c:
                    L.put(x, y, z, AIR)


# ------------------------------------------------------------------------------------------------ building types
def storeys(rng, n, ground=5, upper=4, top=4):
    hs = [ground] + [upper] * (n - 2) + [top] if n >= 2 else [ground]
    if rng.random() < 0.3 and n >= 3:
        hs[1] += 1      # a taller bel-etage
    return hs


def gabled(rng, kind, gable=None, shop=False, warehouse=False, width=None, brick=None):
    """Canal / Hoogstraat house: gable to the street (step, spout, neck, bell), saddle roof front to back, 3-5 storeys."""
    gable = gable or rng.choice(('step', 'spout', 'neck', 'bell'))
    W = width or rng.choice((5, 6, 7, 7, 7, 8, 9))
    if gable == 'neck':
        W = max(W, 7)
    if gable == 'bell':
        W = max(W, 6)
    Db = rng.choice((10, 11, 12))
    yardD = rng.choice((4, 5, 6)) if not warehouse else 0
    L = Lot('%s_%s' % ('warehouse' if warehouse else 'shop' if shop else 'house', gable), kind, W, Db + yardD, rng)
    st = Style(L, brick=brick or rng.choice(('red', 'red', 'brown', 'red', 'brown', 'yellow')), roof=rng.choice(ROOFS))
    n = rng.choice((3, 4, 4, 5)) if not warehouse else rng.choice((4, 5))
    hs = storeys(rng, n, ground=6 if shop else 5)
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    eave = y
    shell(L, st, W, Db, eave)
    floors_at(L, st, W, Db, [fy - 1 for fy in ys[1:]] + [eave - 1])
    side_bands(L, st, W, Db, ys[1:], eave)
    # front
    inner = W - 2
    runs = bays(inner, rng)
    lint = rng.choice(('stone', 'stone', 'arch', 'keystone'))
    if warehouse:
        mid = W // 2
        for i, fy in enumerate(ys):
            for x in (mid - 1, mid) if W % 2 == 0 else (mid,):
                for yy in range(fy + (0 if i == 0 else 1), fy + hs[i] - 1):
                    L.put(x, yy, 0, trapdoor('spruce', N, 'bottom', True) if i else AIR)
                    L.put(x, yy, 1, 'spruce_planks' if i else AIR)
            for x in range(1, W - 1):
                if abs(x - mid) >= 2 and rng.random() < 0.8:
                    window(L, st, x, 1, fy + 2, 2, lintel='arch' if False else 'stone', shutters=False, bars=(i == 0))
        front_door(L, st, mid, 0, 0, wood='spruce', fanlight=False)
        if W % 2 == 0:
            L.put(mid - 1, 0, 0, door('spruce', 'lower', S, 'right'))
            L.put(mid - 1, 1, 0, door('spruce', 'upper', S, 'right'))
    else:
        for i, fy in enumerate(ys):
            if i == 0 and shop:
                shopfront(L, st, 1, W - 2, h=hs[0])
                continue
            wh = 3 if hs[i] >= 5 or i == 0 else (3 if hs[i] == 4 and i == 1 else 2)
            for (x0, w) in runs:
                if i == 0 and L.door is None and (w == 1 or rng.random() < 0.5):
                    dx = x0 if w == 1 else x0 + rng.randrange(w)
                    front_door(L, st, dx, 0, 0)
                    for x in range(x0, x0 + w):
                        if x != dx:
                            window(L, st, x, 1, 1, 3, lintel=lint, shutters=st.shutters)
                    continue
                window(L, st, x0, w, fy + 1, wh, lintel=lint, shutters=st.shutters and i > 0, pots=i == 1)
            if i > 0:
                string_course(L, st, fy, 1, W - 2)
        if L.door is None:
            x0, w = runs[0]
            for y in range(0, 4):
                L.put(x0, y, 0, st.wall(x0, y, 0))
                L.put(x0, y, 1, st.wall(x0, y, 1))
            front_door(L, st, x0, 0, 0)
        plinth(L, st, 0, W - 1, rows=1 if not shop else 0)
    # roof and gable
    h = gable_roof(L, st, W, Db, eave)
    gtop = {'step': step_gable, 'spout': spout_gable, 'neck': neck_gable, 'bell': bell_gable}[gable](L, st, W, eave, h)
    # attic window or hoist door in the gable, hoist beam on top
    ax = W // 2
    if gable in ('spout', 'bell') or warehouse:
        L.put(ax, eave + 1, 0, trapdoor('spruce', N, 'bottom', True) if warehouse else 'glass_pane')
        L.put(ax, eave + 2, 0, trapdoor('spruce', N, 'bottom', True) if warehouse else 'glass_pane')
    else:
        window(L, st, ax, 1, eave + 1, 2, lintel='stone' if gable != 'neck' else None, sill=True)
    hoist(L, ax, gtop - 1)
    # string course at the eave
    string_course(L, st, eave, 0, W - 1)
    # chimney on a party wall
    chimney(L, st, W // 2, Db - 3, eave, h(W // 2) + 2)
    # back
    back_windows(L, st, W, Db, [fy + 1 for fy in ys[1:]])
    back_door(L, st, 1 if W > 5 else 1, Db)
    # inside
    roles = ['shop' if shop else 'store' if warehouse else 'living'] + ['bed' if not warehouse else 'store'] * (n - 1)
    for i, fy in enumerate(ys):
        furnish(L, st, W, Db, fy, hs[i], roles[i] if i < len(roles) else 'bed')
    furnish(L, st, W, Db, eave, 4, 'store')
    yard(L, st, W, Db, L.d - 1)
    finish(L, lambda x, z: (h(x) if z < Db else 4))
    return L


def cornice_house(rng, kind, shop=False, merchant=True, width=None):
    """Rotterdam 'magazijnhuis' / Haringvliet front: flat cornice facade, stone ground floor with a warehouse door, a house door
    and a barred office window, a tall bel-etage with French balconies, a bedroom floor, an attic over the cornice; or (shop) a
    19th-century eclectic shop-house with a shopfront and plastered window surrounds."""
    W = width or rng.choice((7, 7, 8, 9) if merchant else (6, 7, 8, 9))
    Db = rng.choice((11, 12, 13))
    yardD = rng.choice((4, 5, 6))
    L = Lot('merchant_cornice' if merchant else 'shop_cornice' if shop else 'house_cornice', kind, W, Db + yardD, rng)
    st = Style(L, brick=rng.choice(('red', 'brown', 'yellow', 'stucco')) if not merchant else rng.choice(('red', 'brown', 'red', 'brown')),
               trim=rng.choice(('smooth_sandstone', 'calcite', 'smooth_quartz')), roof=rng.choice(('deepslate_tiles', 'blackstone_bricks')))
    hs = [5, 6 if merchant else 5, 4] + ([4] if rng.random() < 0.5 else [])
    if shop:
        hs[0] = 6
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    top = y
    shell(L, st, W, Db, top)
    floors_at(L, st, W, Db, [fy - 1 for fy in ys[1:]] + [top - 1])
    side_bands(L, st, W, Db, ys[1:2], top)
    inner = W - 2
    runs = bays(inner, rng)
    if merchant:
        # natural stone ground floor: warehouse doors (2), house door, barred window between
        stone = rng.choice(('stone_bricks', 'polished_andesite', 'smooth_stone'))
        for x in range(W):
            for yy in range(0, hs[0]):
                L.put(x, yy, 0, full(stone))
        wx = 1
        for x in (wx, wx + 1):
            for yy in range(0, 3):
                L.put(x, yy, 0, AIR)
                L.put(x, yy, 1, AIR)
        L.put(wx, 0, 1, door('spruce', 'lower', S, 'left'))
        L.put(wx, 1, 1, door('spruce', 'upper', S, 'left'))
        L.put(wx + 1, 0, 1, door('spruce', 'lower', S, 'right'))
        L.put(wx + 1, 1, 1, door('spruce', 'upper', S, 'right'))
        L.put(wx, 2, 1, trapdoor('spruce', N, 'bottom', True))
        L.put(wx + 1, 2, 1, trapdoor('spruce', N, 'bottom', True))
        hx = W - 2
        front_door(L, st, hx, 0, 0, wood=st.wood, fanlight=True)
        bx = (wx + 2 + hx - 1) // 2
        if bx < hx and bx > wx + 1:
            window(L, st, bx, 1, 1, 3, lintel='keystone', bars=True)
        L.door = (hx, 0, 0)
        for x in range(W):
            L.put(x, hs[0] - 1, 0, full(st.trim))
    elif shop:
        shopfront(L, st, 1, W - 2, h=hs[0])
        for x in (0, W - 1):
            for yy in range(0, hs[0]):
                L.put(x, yy, 0, full(st.trim) if yy % 2 == 0 else st.wall(x, yy, 0))
    else:
        dx = runs[0][0]
        front_door(L, st, dx, 0, 0)
        for (x0, w) in runs:
            for x in range(x0, x0 + w):
                if x != dx:
                    window(L, st, x, 1, 1, 3, lintel='stone')
        plinth(L, st, 0, W - 1)
    lint = rng.choice(('keystone', 'stone', 'arch'))
    balcony = merchant and rng.random() < 0.6
    for i, fy in enumerate(ys[1:], 1):
        last = i == len(hs) - 1
        wh = hs[i] - 2 if i == 1 else hs[i] - 2 - (1 if last else 0)
        for (x0, w) in runs:
            window(L, st, x0, w, fy + 1, wh, lintel=lint if not last else None, shutters=st.shutters and i > 1, pots=i == 2)
            if i == 1 and balcony:     # French balcony in the tall bel-etage window
                for x in range(x0, x0 + w):
                    L.put(x, fy + 1, 0, 'iron_bars')
        if i == 1:
            string_course(L, st, fy, 0, W - 1)
    # quoins on the corners of the upper floors
    if st.brick in ('red', 'brown') and rng.random() < 0.6:
        for x in (0, W - 1):
            for yy in range(ys[1], top):
                if (yy - ys[1]) % 3 != 2:
                    L.put(x, yy, 0, full(st.trim))
    cornice(L, st, top, 0, W - 1)
    # roof: hipped toward the street behind the cornice, gable at the back, 2:1, plus an attic dormer
    roof = st.roof
    eave = top + 1
    hz = lambda x, z: eave + min(2 * int(min(x, W - 1 - x)), 2 * (z - 1))
    for x in range(1, W - 1):
        for z in range(1, Db):
            t = hz(x, z)
            sideways = 2 * int(min(x, W - 1 - x)) <= 2 * (z - 1)
            fac = (E if x < (W - 1) / 2.0 else WEST) if sideways else S
            ridge = t >= eave + 2 * int((W - 1) // 2) and sideways and ((W % 2 == 1 and x == W // 2) or (W % 2 == 0 and x in (W // 2 - 1, W // 2)))
            L.put(x, t, z, full(roof) if ridge else stairs(roof, fac))
            if t - 1 >= eave and not ridge:
                L.put(x, t - 1, z, full(roof))
            for yy in range(top + 2 if z <= 1 else top, t - 1):
                if L.get(x, yy, z) is None or z > 1:
                    if z != Db - 1:
                        L.put(x, yy, z, AIR)
            if z == Db - 1:
                for yy in range(top, t - 1):
                    L.put(x, yy, z, st.wall(x, yy, z))
    for z in range(1, Db):                       # party walls up to the roof
        for x in (0, W - 1):
            for yy in range(top, eave + 1):
                L.put(x, yy, z, st.wall(x, yy, z))
    # dormer with a hoist door over the warehouse doors (merchant) or a window
    dx = W // 2
    dz = 2
    dy = hz(dx, dz)
    for yy in range(eave, eave + 3):
        for x in (dx - 1, dx + 1):
            L.put(x, yy, dz, st.wall(x, yy, dz))
        L.put(dx, yy, dz + 1, AIR)
    L.put(dx, eave, dz, trapdoor('spruce', N, 'bottom', True) if merchant else 'glass_pane')
    L.put(dx, eave + 1, dz, trapdoor('spruce', N, 'bottom', True) if merchant else 'glass_pane')
    L.put(dx, eave + 2, dz, full(st.trim))
    L.put(dx - 1, eave + 3, dz, stairs(roof, E))
    L.put(dx, eave + 3, dz, full(roof))
    L.put(dx + 1, eave + 3, dz, stairs(roof, WEST))
    L.put(dx, eave + 4, dz, slab(roof))
    if merchant:
        hoist(L, dx, eave + 3, dz - 1)
    chimney(L, st, W // 2, Db - 3, eave, hz(W // 2, Db - 3) + 2)
    back_windows(L, st, W, Db, [fy + 1 for fy in ys[1:]])
    back_door(L, st, 1, Db)
    roles = ['shop' if shop else 'store' if merchant else 'living', 'living'] + ['bed'] * (len(hs) - 2)
    for i, fy in enumerate(ys):
        furnish(L, st, W, Db, fy, hs[i], roles[i])
    yard(L, st, W, Db, L.d - 1)
    finish(L, lambda x, z: (hz(x, max(z, 1)) + 1 if z < Db else 4))
    return L


def flats(rng, kind):
    """19th-century belt upper/lower flats (Oude Westen, Saftlevenstraat type): ~9 wide, 3 street doors (one lower flat, two
    upper flats), 4 levels, brick with stone bands, a cornice, balconies on the first floor."""
    W = rng.choice((9, 9, 10, 11))
    Db = rng.choice((11, 12))
    L = Lot('flats', kind, W, Db + rng.choice((4, 5)), rng)
    st = Style(L, brick=rng.choice(('red', 'brown', 'yellow', 'red')), trim=rng.choice(('smooth_sandstone', 'calcite', 'stone_bricks')),
               roof=rng.choice(ROOFS))
    hs = [5, 4, 4, 4]
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    top = y
    shell(L, st, W, Db, top)
    floors_at(L, st, W, Db, [fy - 1 for fy in ys[1:]] + [top - 1])
    # three doors grouped in the middle, windows either side
    mid = W // 2
    doors = (mid - 1, mid, mid + 1)
    for dx in doors:
        front_door(L, st, dx, 0, 0, wood=rng.choice(('dark_oak', 'spruce', 'warped')))
    L.door = (mid, 0, 0)
    for x in range(1, W - 1):
        if x not in doors and abs(x - mid) >= 3:
            window(L, st, x, 1, 1, 3, lintel='arch' if False else 'stone')
    if W >= 10:
        for x in (1, W - 2):
            window(L, st, x, 1, 1, 3, lintel='stone')
    runs = bays(W - 2, rng)
    for i, fy in enumerate(ys[1:], 1):
        for (x0, w) in runs:
            window(L, st, x0, w, fy + 1, 2 if i > 1 else 3, lintel=rng.choice(('stone', 'arch')) if i == 1 else 'stone', shutters=False, pots=i == 1)
        string_course(L, st, fy, 0, W - 1)
        if i == 1:      # balcony slab with iron railing across the middle bay
            for x in range(mid - 1, mid + 2):
                L.put(x, fy, -1, slab(st.trim, 'top'))
                L.put(x, fy + 1, -1, 'iron_bars')
    plinth(L, st, 0, W - 1)
    cornice(L, st, top, 0, W - 1, parapet=False)
    h = gable_roof(L, st, W, Db, top + 2, z0=1)
    for x in range(W):           # front roof end hipped behind the cornice: a slab row
        L.put(x, top + 2, 0, slab(st.roof)) if L.get(x, top + 2, 0) is None else None
    for z in range(1, Db):
        for x in (0, W - 1):
            for yy in range(top, top + 2):
                L.put(x, yy, z, st.wall(x, yy, z))
    for x in range(1, W - 1):
        for yy in range(top, top + 2):
            if L.get(x, yy, 1) is None:
                L.put(x, yy, 1, st.wall(x, yy, 1))
    chimney(L, st, W // 2, 3, top + 2, h(W // 2) + 2)
    chimney(L, st, W // 2, Db - 3, top + 2, h(W // 2) + 2)
    back_windows(L, st, W, Db, [fy + 1 for fy in ys[1:]])
    back_door(L, st, 1, Db)
    for i, fy in enumerate(ys):
        furnish(L, st, W, Db, fy, hs[i], 'living' if i % 2 == 0 else 'bed')
    yard(L, st, W, Db, L.d - 1)
    finish(L, lambda x, z: (h(x) if z < Db else 4))
    return L


def kiefhoek(rng, kind):
    """Kiefhoek / Nieuwe Bouwen worker row (J.J.P. Oud 1928-30): 2 storeys, flat roof, high yellow-brick plinth, white plaster,
    a continuous window band with yellow frames above and grey below, a red door, a front garden behind a low wall."""
    W = rng.choice((5, 5, 6))
    Db = 8
    front = 2                       # front garden depth: the house front stands at z = 2
    L = Lot('kiefhoek', kind, W, Db + front + rng.choice((3, 4)), rng)
    st = Style(L, brick='plaster', trim='smooth_stone', plinth='end_stone_bricks', roof='smooth_stone', wood='mangrove')
    off = front

    class Shift:      # draw the house shifted back by the garden
        def __init__(s, L):
            s.L = L
            s.rng, s.door = L.rng, None

        def put(s, x, y, z, v):
            s.L.put(x, y, z + off, v)

        def get(s, x, y, z):
            return s.L.get(x, y, z + off)
    H = Shift(L)
    top = 8
    for y in range(-1, top):
        for x in range(W):
            for z in range(Db):
                edge = x in (0, W - 1) or z in (0, Db - 1)
                if y == -1:
                    H.put(x, y, z, full('end_stone_bricks') if edge else full(st.floor))
                elif edge:
                    H.put(x, y, z, full('end_stone_bricks') if y < 2 else full('white_concrete'))
                else:
                    H.put(x, y, z, AIR)
    for x in range(1, W - 1):
        for z in range(1, Db - 1):
            H.put(x, 3, z, full(st.floor))
    # upper window band: yellow frame ends, glass across
    for x in range(1, W - 1):
        for yy in (5, 6):
            H.put(x, yy, 0, 'glass_pane')
        H.put(x, 4, 0, full('white_concrete'))
    H.put(0, 5, 0, full('yellow_concrete'))
    H.put(0, 6, 0, full('yellow_concrete'))
    H.put(W - 1, 5, 0, full('yellow_concrete'))
    H.put(W - 1, 6, 0, full('yellow_concrete'))
    # ground floor: red door at one end, grey-framed window
    dx = 1 if rng.random() < 0.5 else W - 2
    H.put(dx, 0, 0, door('mangrove', 'lower'))
    H.put(dx, 1, 0, door('mangrove', 'upper'))
    H.put(dx, 2, 0, 'glass_pane')
    L.door = (dx, 0, off)
    for x in range(1, W - 1):
        if x != dx:
            for yy in (1, 2):
                H.put(x, yy, 0, 'glass_pane')
    H.put(dx - 1 if dx > 1 else dx + 1, 0, -1, AIR)
    for yy in (1, 2):
        xg = W - 1 if dx == 1 else 0
        H.put(xg, yy, 0, full('light_gray_concrete'))
    # flat roof with coping, small stair to the roof
    for x in range(W):
        for z in range(Db):
            H.put(x, top, z, full('smooth_stone'))
            if x in (0, W - 1) or z in (0, Db - 1):
                H.put(x, top + 1, z, slab('smooth_stone', 'bottom'))
    for x in range(1, W - 1):
        for z in range(1, Db - 1):
            H.put(x, 7, z, AIR)
    for x in range(1, W - 1):
        for z in range(1, Db - 1):
            H.put(x, 7, z, AIR)
    H.put(W // 2, top - 1, Db // 2, 'lantern[hanging=true]')
    H.put(1, 0, Db - 2, 'smoker[facing=east]')
    H.put(W - 2, 4, Db - 2, 'white_bed[facing=south,part=head]')
    H.put(W - 2, 4, Db - 3, 'white_bed[facing=south,part=foot]')
    for z, y in zip(range(2, 5), range(0, 3)):
        H.put(W - 2 if dx == 1 else 1, y, z, stairs('oak', S))
        H.put(W - 2 if dx == 1 else 1, 3, z, AIR)
    # back door
    H.put(1, 0, Db - 1, door('mangrove', 'lower', N))
    H.put(1, 1, Db - 1, door('mangrove', 'upper', N))
    for x in range(1, W - 1):
        H.put(x, 5, Db - 1, 'glass_pane')
    # front garden: low wall (blue steel gate), flowers, path to the door
    for x in range(W):
        L.put(x, -1, 0, 'grass_block[snowy=false]')
        L.put(x, -1, 1, 'grass_block[snowy=false]')
        L.put(x, 0, 0, wall_of('end_stone_bricks') if x != dx else 'warped_fence_gate[facing=north,open=false]')
        L.put(x, 0, 1, rng.choice(('red_tulip', 'white_tulip', 'oxeye_daisy', 'allium', AIR)) if x != dx else AIR)
        for yy in range(1, 4):
            L.put(x, yy, 0, AIR)
            L.put(x, yy, 1, AIR)
    L.put(dx, -1, 0, full('smooth_stone'))
    L.put(dx, -1, 1, full('smooth_stone'))
    L.door = (dx, 0, off)
    yard(L, st, W, off + Db, L.d - 1)
    finish(L, lambda x, z: (top if off <= z < off + Db else 4))
    return L


def warehouse_big(rng, kind):
    """Harbour warehouse: 5-6 floors under twin saddle roofs with truncated gables, a central column of loading doors on every
    floor, hoist beam on top, small barred windows on the ground floor."""
    W = rng.choice((10, 11, 12, 13))
    Db = rng.choice((12, 14))
    L = Lot('warehouse', kind, W, Db + 2, rng, terrace=True)
    st = Style(L, brick=rng.choice(('red', 'brown', 'red')), trim='stone_bricks', roof=rng.choice(('dark_oak', 'deepslate_tiles', 'blackstone_bricks')))
    n = rng.choice((4, 5, 5))
    hs = [5] + [4] * (n - 1)
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    eave = y
    shell(L, st, W, Db, eave)
    floors_at(L, st, W, Db, [fy - 1 for fy in ys[1:]] + [eave - 1])
    cols = [W // 2] if W < 12 else [W // 4, W - 1 - W // 4]
    for cx in cols:
        for i, fy in enumerate(ys):
            if i == 0:
                for x in (cx, cx + 1) if cx + 1 < W - 1 else (cx,):
                    L.put(x, 0, 1, door('spruce', 'lower', S, 'left' if x == cx else 'right'))
                    L.put(x, 1, 1, door('spruce', 'upper', S, 'left' if x == cx else 'right'))
                    L.put(x, 0, 0, AIR)
                    L.put(x, 1, 0, AIR)
                    L.put(x, 2, 0, full(st.trim))
                continue
            for x in (cx, cx + 1) if cx + 1 < W - 1 else (cx,):
                for yy in (fy, fy + 1, fy + 2):
                    L.put(x, yy, 0, AIR)
                    L.put(x, yy, 1, trapdoor('spruce', N, 'bottom', True) if False else 'spruce_planks')
                    L.put(x, yy, 0, trapdoor('spruce', N, 'bottom', True))
                L.put(x, fy + 3, 0, full(st.trim))
    L.door = (cols[0], 0, 1)
    for i, fy in enumerate(ys):
        for x in range(2, W - 2, 2):
            if all(abs(x - c) > 1 and abs(x - (c + 1)) > 1 for c in cols):
                window(L, st, x, 1, fy + 2, 2, lintel='arch' if False else 'stone', bars=i == 0, sill=i > 0)
    # pilaster strips every 3-4 blocks
    for x in range(0, W, 3):
        if all(abs(x - c) > 1 and abs(x - (c + 1)) > 1 for c in cols):
            for yy in range(0, eave):
                if L.get(x, yy, 0) not in (AIR, 'glass_pane', 'iron_bars'):
                    L.put(x, yy, -1, stairs(st.wall_mat(), S, 'top') if yy == eave - 1 else full(BRICK[st.brick][0]) if False else L.get(x, yy, -1))
    plinth(L, st, 0, W - 1, rows=2)
    for x in range(W):
        for k in range(2):
            if L.get(x, k, 0) and 'door' in L.get(x, k, 0):
                continue
    # twin saddle roofs (two gables side by side) or one
    if W >= 12:
        halves = [(0, W // 2), (W // 2, W - W // 2)]
    else:
        halves = [(0, W)]
    tops = []
    for (x0, ww) in halves:
        sub = {}

        def hh(x, x0=x0, ww=ww):
            return eave + 2 * int(min(x - x0, x0 + ww - 1 - x))
        for x in range(x0, x0 + ww):
            t = hh(x)
            for z in range(1, Db):
                mid = (ww % 2 == 1 and x - x0 == ww // 2) or (ww % 2 == 0 and x - x0 in (ww // 2 - 1, ww // 2))
                L.put(x, t, z, full(st.roof) if mid else stairs(st.roof, E if x - x0 < (ww - 1) / 2.0 else WEST))
                if not mid:
                    L.put(x, t - 1, z, full(st.roof))
                for yy in range(eave, t - (0 if mid else 1)):
                    if x not in (0, W - 1) and z != Db - 1:
                        L.put(x, yy, z, AIR)
            for yy in range(eave, t + 1):
                L.put(x, yy, 0, st.wall(x, yy, 0))
                L.put(x, yy, Db - 1, st.wall(x, yy, Db - 1))
            L.put(x, t + 1, 0, slab(st.trim) if mid else stairs(st.trim, E if x - x0 < (ww - 1) / 2.0 else WEST))
        tops.append(hh(x0 + ww // 2))
        hoist(L, x0 + ww // 2, hh(x0 + ww // 2))
        L.put(x0 + ww // 2, eave + 1, 0, trapdoor('spruce', N, 'bottom', True))
        L.put(x0 + ww // 2, eave + 2, 0, trapdoor('spruce', N, 'bottom', True))
    string_course(L, st, eave, 0, W - 1)
    # name band over the ground floor
    for x in range(1, W - 1):
        if L.get(x, 4, 0) not in (AIR,) and 'trapdoor' not in (L.get(x, 4, 0) or ''):
            L.put(x, 4, 0, full(st.trim))
    for i, fy in enumerate(ys):
        furnish(L, st, W, Db, fy, hs[i], 'store')
    back_door(L, st, 1, Db)
    for x in range(W):
        L.put(x, -1, Db, full('cobblestone'))
        L.put(x, -1, Db + 1, full('cobblestone'))
        for yy in range(0, 4):
            L.put(x, yy, Db, AIR)
            L.put(x, yy, Db + 1, AIR)
    L.put(1, 0, Db, 'barrel[facing=up]')
    L.put(2, 0, Db, 'barrel[facing=up]')
    L.put(1, 1, Db, 'barrel[facing=up]')
    top = max(tops) + 2
    finish(L, lambda x, z: (top if z < Db else 4))
    return L


def witte_huis(rng, kind):
    """Witte Huis (1898) type: near-square office tower, natural stone on the two lower floors, white-glazed brick above with
    coloured inlay bands, a slate hipped roof, round corner turrets with spires, a central gable with a clock on the front."""
    W = rng.choice((13, 15))
    D = W
    L = Lot('witte_huis', kind, W, D + 2, rng, terrace=False)
    st = Style(L, brick='white_glazed', trim='smooth_quartz', plinth='polished_andesite', roof='deepslate_tiles', wood='dark_oak')
    hs = [5, 4] + [4] * rng.choice((5, 6))
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    top = y
    for yy in range(-1, top):
        for x in range(W):
            for z in range(D):
                edge = x in (0, W - 1) or z in (0, D - 1)
                if yy == -1:
                    L.put(x, yy, z, full('polished_andesite') if edge else full('dark_oak_planks'))
                elif edge:
                    L.put(x, yy, z, full('stone_bricks') if yy < ys[2] else st.wall(x, yy, z))
                else:
                    L.put(x, yy, z, AIR)
    floors_at(L, st, W, D, [fy - 1 for fy in ys[1:]] + [top - 1])
    # windows on all four sides, inlay bands of yellow, red and blue at each floor line
    inlay = ['yellow_glazed_terracotta', 'red_concrete', 'blue_concrete']
    for i, fy in enumerate(ys):
        for side in range(4):
            for k in range(2, W - 2, 2):
                x, z, fz = ((k, 0, N), (W - 1, k, E), (W - 1 - k, D - 1, S), (0, W - 1 - k, WEST))[side]
                h = 3 if i < 2 else 2
                for yy in range(fy + 1, fy + 1 + h):
                    L.put(x, yy, z, 'glass_pane')
                if i >= 2:
                    L.put(x, fy, z, full('smooth_quartz'))
        if i >= 2:
            for k in range(W):
                for (x, z) in ((k, 0), (W - 1, k), (k, D - 1), (0, k)):
                    if L.get(x, fy, z) not in ('glass_pane',) and (k % 4 == 1):
                        L.put(x, fy, z, full(inlay[(i + k) % 3]) if 'glazed' not in inlay[(i + k) % 3] else '%s[facing=north]' % inlay[(i + k) % 3])
    mid = W // 2
    for x in (mid - 1, mid, mid + 1):
        for yy in range(0, 4):
            L.put(x, yy, 0, AIR)
    L.put(mid, 0, 1, door('dark_oak', 'lower', S, 'left'))
    L.put(mid, 1, 1, door('dark_oak', 'upper', S, 'left'))
    L.put(mid - 1, 0, 1, 'polished_andesite')
    L.put(mid + 1, 0, 1, 'polished_andesite')
    L.put(mid, 2, 1, 'glass_pane')
    L.put(mid - 1, 3, 0, stairs('polished_andesite', E, 'top'))
    L.put(mid + 1, 3, 0, stairs('polished_andesite', WEST, 'top'))
    L.door = (mid, 0, 1)
    cornice(L, st, top, 0, W - 1, parapet=False)
    for (x, z) in ((k, -0) for k in range(W)):
        pass
    for k in range(W):
        for (x, z, f) in ((W - 1, k, E), (0, k, WEST)):
            L.put(x, top, z, full('smooth_quartz'))
            L.put(x, top + 1, z, full('smooth_quartz'))
        for (x, z) in ((k, D - 1),):
            L.put(x, top, z, full('smooth_quartz'))
            L.put(x, top + 1, z, full('smooth_quartz'))
    # flattened hipped slate roof
    eave = top + 2
    rise = 0
    for ring in range(0, W // 2 + 1):
        yy = eave + ring // 2 + (ring // 2)
        for x in range(ring, W - ring):
            for z in range(ring, D - ring):
                if x in (ring, W - 1 - ring) or z in (ring, D - 1 - ring):
                    if ring < 4:
                        fac = N if z == ring else S if z == D - 1 - ring else WEST if x == ring else E
                        fac = opposite(fac)
                        L.put(x, eave + ring, z, stairs('deepslate_tiles', fac))
                    elif ring == 4:
                        L.put(x, eave + ring, z, full('deepslate_tiles'))
        rise = ring
        if ring >= 4:
            break
    for x in range(4, W - 4):
        for z in range(4, D - 4):
            L.put(x, eave + 4, z, full('deepslate_tiles'))
            L.put(x, eave + 5, z, slab('deepslate_tiles'))
    for x in range(1, W - 1):
        for z in range(1, D - 1):
            for yy in range(top, eave + 4):
                if L.get(x, yy, z) is None:
                    L.put(x, yy, z, AIR)
    # front gable with clock
    for x in range(mid - 2, mid + 3):
        for yy in range(eave, eave + 5 - abs(x - mid)):
            L.put(x, yy, 0, full('quartz_bricks'))
        L.put(x, eave + 5 - abs(x - mid), 0, stairs('smooth_quartz', E if x < mid else WEST) if x != mid else full('smooth_quartz'))
    L.put(mid, eave + 6, 0, 'lightning_rod[facing=up]')
    L.put(mid, eave + 2, -1, 'gold_block' if False else 'yellow_glazed_terracotta[facing=north]')
    # corner turrets (round oriels approximated 2x2 inside the corner) with copper spires
    for (cx, cz) in ((0, 0), (W - 2, 0), (0, D - 2), (W - 2, D - 2)):
        for yy in range(ys[2], top + 3):
            for (x, z) in ((cx, cz), (cx + 1, cz), (cx, cz + 1), (cx + 1, cz + 1)):
                L.put(x, yy, z, full('quartz_bricks') if (yy % 4) else full('smooth_quartz'))
        for (x, z) in ((cx, cz), (cx + 1, cz), (cx, cz + 1), (cx + 1, cz + 1)):
            L.put(x, top + 3, z, stairs('copper', N if z == cz else S))
        L.put(cx, top + 4, cz, full('copper'))
        L.put(cx + 1, top + 4, cz + 1, full('copper'))
        L.put(cx + 1, top + 4, cz, full('copper'))
        L.put(cx, top + 4, cz + 1, full('copper'))
        L.put(cx, top + 5, cz, 'lightning_rod[facing=up]')
    for i, fy in enumerate(ys):
        furnish(L, st, W, D, fy, hs[i], 'living' if i else 'shop')
    for x in range(W):
        for z in (D, D + 1):
            L.put(x, -1, z, full('cobblestone'))
            for yy in range(0, 4):
                L.put(x, yy, z, AIR)
    finish(L, lambda x, z: top + 6 if z < D else 4)
    return L


def post_office(rng, kind):
    """Post office / bank (Postkantoor 1915-23 type): rusticated granite ground floor with three round-arched entrances, light
    stone above with giant pilasters, small-paned windows, a mansard roof in red tiles with dormers, a red mailbox outside."""
    W = rng.choice((15, 17))
    D = 13
    L = Lot('post_office', kind, W, D + 3, rng, terrace=False)
    st = Style(L, brick='stucco', trim='smooth_sandstone', plinth='polished_andesite', roof='bricks', wood='dark_oak')
    hs = [6, 5, 5]
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    top = y
    for yy in range(-1, top):
        for x in range(W):
            for z in range(D):
                edge = x in (0, W - 1) or z in (0, D - 1) or z == 1
                if yy == -1:
                    L.put(x, yy, z, full('polished_andesite') if edge else full('polished_blackstone_bricks' if (x + z) % 2 else 'calcite'))
                elif edge:
                    if yy < hs[0]:
                        L.put(x, yy, z, full('polished_andesite') if yy % 2 == 0 else full('stone_bricks'))
                    else:
                        L.put(x, yy, z, full('smooth_sandstone') if L.noise(x, yy, z) < 0.75 else full('cut_sandstone'))
                else:
                    L.put(x, yy, z, AIR)
    floors_at(L, st, W, D, [ys[1] - 1, ys[2] - 1, top - 1])
    mid = W // 2
    for ex in (mid - 4, mid, mid + 4):
        for x in (ex - 1, ex, ex + 1):
            for yy in range(0, 4):
                L.put(x, yy, 0, AIR)
                L.put(x, yy, 1, AIR)
        L.put(ex - 1, 3, 0, stairs('polished_andesite', E, 'top'))
        L.put(ex + 1, 3, 0, stairs('polished_andesite', WEST, 'top'))
        L.put(ex, 4, 0, 'chiseled_stone_bricks')
        L.put(ex, 0, 1, door('dark_oak', 'lower', S, 'left'))
        L.put(ex, 1, 1, door('dark_oak', 'upper', S, 'left'))
        L.put(ex, 2, 1, 'glass_pane')
        L.put(ex - 1, 0, 1, 'glass_pane' if False else 'polished_andesite')
        L.put(ex + 1, 0, 1, 'polished_andesite')
        L.put(ex - 1, 1, 1, 'glass_pane')
        L.put(ex + 1, 1, 1, 'glass_pane')
        L.put(ex - 1, 2, 1, 'glass_pane')
        L.put(ex + 1, 2, 1, 'glass_pane')
    L.door = (mid, 0, 1)
    for i, fy in enumerate(ys[1:], 1):
        for x in range(2, W - 2):
            if (x - mid) % 2 == 0:
                window(L, st, x, 1, fy + 1, hs[i] - 2, lintel='keystone' if i == 1 else 'stone', pots=False)
            else:
                for yy in range(fy, fy + hs[i]):
                    L.put(x, yy, -1, full('smooth_sandstone') if yy < fy + hs[i] - 1 else stairs('smooth_sandstone', S, 'top'))
    string_course(L, st, hs[0] - 1, 0, W - 1)
    cornice(L, st, top, 0, W - 1, parapet=False)
    # mansard: steep lower slope (stairs on blocks), dormers, flat top
    eave = top + 2
    for ring in range(0, 3):
        for x in range(ring, W - ring):
            for z in range(ring, D - ring):
                if x in (ring, W - 1 - ring) or z in (ring, D - 1 - ring):
                    fac = S if z == ring else N if z == D - 1 - ring else E if x == ring else WEST
                    for k in range(2):
                        yy = eave + ring * 2 + k
                        L.put(x, yy, z, stairs('bricks', fac) if k == 1 else full('bricks'))
    for x in range(3, W - 3):
        for z in range(3, D - 3):
            L.put(x, eave + 5, z, full('bricks'))
            L.put(x, eave + 6, z, slab('bricks'))
    for x in range(1, W - 1):
        for z in range(1, D - 1):
            for yy in range(top, eave + 5):
                if L.get(x, yy, z) is None:
                    L.put(x, yy, z, AIR)
    for x in range(W):
        for yy in (top, top + 1):
            for z in (0, D - 1):
                if L.get(x, yy, z) is None:
                    L.put(x, yy, z, full('smooth_sandstone'))
    for dx in range(2, W - 2, 4):
        L.put(dx, eave, 0, 'glass_pane')
        L.put(dx, eave + 1, 0, 'glass_pane')
        L.put(dx, eave + 2, 0, stairs('smooth_sandstone', E))
        L.put(dx + 1, eave + 2, 0, stairs('smooth_sandstone', WEST)) if False else None
        L.put(dx, eave + 3, 0, AIR)
    L.put(mid + 6 if W > 15 else mid + 5, 0, -1, 'red_concrete')
    L.put(mid + 6 if W > 15 else mid + 5, 1, -1, 'red_concrete') if False else None
    for i, fy in enumerate(ys):
        furnish(L, st, W, D, fy, hs[i], 'shop' if i == 0 else 'living')
    for x in range(W):
        for z in range(D, L.d):
            L.put(x, -1, z, full('cobblestone'))
            for yy in range(0, 4):
                L.put(x, yy, z, AIR)
    finish(L, lambda x, z: eave + 7 if z < D else 4)
    return L


def town_hall(rng, kind):
    """Town hall (Stadhuis 1914-20 type, much reduced): sandstone over a hard-stone plinth, a tall slate saddle roof, a stepped
    centre gable, a square tower rising behind it to an octagonal-looking lantern with a copper crown, a flagpole."""
    W = 19
    D = 15
    L = Lot('town_hall', kind, W, D + 2, rng, terrace=False)
    st = Style(L, brick='stucco', trim='smooth_sandstone', plinth='polished_deepslate', roof='deepslate_tiles', wood='dark_oak')
    hs = [6, 5, 5]
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    top = y
    for yy in range(-1, top):
        for x in range(W):
            for z in range(D):
                edge = x in (0, W - 1) or z in (0, D - 1) or z == 1
                if yy == -1:
                    L.put(x, yy, z, full('polished_deepslate') if edge else full('dark_oak_planks'))
                elif edge:
                    L.put(x, yy, z, full('polished_deepslate') if yy < 2 else (full('smooth_sandstone') if L.noise(x, yy, z) < 0.7 else full('sandstone')))
                else:
                    L.put(x, yy, z, AIR)
    floors_at(L, st, W, D, [ys[1] - 1, ys[2] - 1, top - 1])
    mid = W // 2
    for i, fy in enumerate(ys):
        for x in range(2, W - 2, 2):
            if i == 0 and abs(x - mid) <= 2:
                continue
            window(L, st, x, 1, fy + 2, hs[i] - 3, lintel='keystone', pots=False)
        if i:
            string_course(L, st, fy, 0, W - 1)
    # portico: three arches
    for x in range(mid - 2, mid + 3):
        for yy in range(0, 4):
            L.put(x, yy, 0, AIR)
            L.put(x, yy, 1, AIR)
    for x in (mid - 1, mid + 1):
        for yy in range(0, 4):
            L.put(x, yy, 0, 'quartz_pillar[axis=y]')
    for x in range(mid - 2, mid + 3):
        L.put(x, 4, 0, full('smooth_sandstone'))
        L.put(x, 4, -1, stairs('smooth_sandstone', S, 'top'))
    L.put(mid, 0, 2, door('dark_oak', 'lower', S, 'left'))
    L.put(mid, 1, 2, door('dark_oak', 'upper', S, 'left'))
    L.put(mid - 1, 0, 2, door('dark_oak', 'lower', S, 'right')) if False else None
    for x in range(mid - 2, mid + 3):
        if x != mid:
            for yy in range(0, 3):
                L.put(x, yy, 2, full('smooth_sandstone'))
    L.door = (mid, 0, 2)
    cornice(L, st, top, 0, W - 1, parapet=False)
    # slate saddle roof, ridge along the street (1:1 steep with blocks), hipped ends
    eave = top + 2
    rz = (D - 1) // 2
    for z in range(D):
        for x in range(W):
            d = min(z, D - 1 - z, x, W - 1 - x)
            yy = eave + d
            fac = S if z == d else N if D - 1 - z == d else E if x == d else WEST
            if d < rz:
                L.put(x, yy, z, stairs('deepslate_tiles', opposite(fac)))
            else:
                L.put(x, yy, z, full('deepslate_tiles'))
            for k in range(top, yy):
                if L.get(x, k, z) is None and 0 < x < W - 1 and 0 < z < D - 1:
                    L.put(x, k, z, AIR)
    # stepped centre gable on the front
    for x in range(mid - 3, mid + 4):
        t = eave + 2 * (3 - abs(x - mid)) + 1
        for yy in range(eave - 2, t):
            L.put(x, yy, 0, full('smooth_sandstone'))
        L.put(x, t, 0, slab('smooth_sandstone'))
    window(L, st, mid, 1, eave + 1, 3, lintel='keystone')
    # tower
    tx0, tz0 = mid - 2, 4
    ttop = eave + 16
    for yy in range(top, ttop):
        for x in range(tx0, tx0 + 5):
            for z in range(tz0, tz0 + 5):
                edge = x in (tx0, tx0 + 4) or z in (tz0, tz0 + 4)
                L.put(x, yy, z, (full('smooth_sandstone') if yy % 6 else full('cut_sandstone')) if edge else AIR)
    for yy in (ttop - 5, ttop - 4, ttop - 3):
        for (x, z) in ((tx0 + 2, tz0), (tx0 + 2, tz0 + 4), (tx0, tz0 + 2), (tx0 + 4, tz0 + 2)):
            L.put(x, yy, z, 'iron_bars')
    L.put(tx0 + 2, ttop - 8, tz0, 'yellow_glazed_terracotta[facing=north]')
    for x in range(tx0, tx0 + 5):
        L.put(x, ttop, tz0, stairs('smooth_sandstone', S, 'top'))
        L.put(x, ttop, tz0 + 4, stairs('smooth_sandstone', N, 'top'))
    for z in range(tz0, tz0 + 5):
        L.put(tx0, ttop, z, stairs('smooth_sandstone', E, 'top'))
        L.put(tx0 + 4, ttop, z, stairs('smooth_sandstone', WEST, 'top'))
    for x in range(tx0 + 1, tx0 + 4):           # lantern
        for z in range(tz0 + 1, tz0 + 4):
            for yy in range(ttop + 1, ttop + 4):
                edge = x in (tx0 + 1, tx0 + 3) or z in (tz0 + 1, tz0 + 3)
                L.put(x, yy, z, ('quartz_pillar[axis=y]' if (x + z) % 2 == 0 else 'glass_pane') if edge else AIR)
    for x in range(tx0 + 1, tx0 + 4):
        for z in range(tz0 + 1, tz0 + 4):
            L.put(x, ttop + 4, z, stairs('copper', N if z == tz0 + 1 else S if z == tz0 + 3 else E if x == tx0 + 1 else WEST) if (x, z) != (tx0 + 2, tz0 + 2) else full('copper'))
    L.put(tx0 + 2, ttop + 5, tz0 + 2, full('copper'))
    L.put(tx0 + 2, ttop + 6, tz0 + 2, 'lightning_rod[facing=up]')
    # flag
    L.put(mid + 6, top + 2, 0, 'dark_oak_fence')
    L.put(mid + 6, top + 3, 0, 'dark_oak_fence')
    L.put(mid + 6, top + 4, 0, 'dark_oak_fence')
    L.put(mid + 6, top + 4, -1, 'red_wall_banner[facing=north]')
    for i, fy in enumerate(ys):
        furnish(L, st, W, D, fy, hs[i], 'living')
    for x in range(W):
        for z in range(D, L.d):
            L.put(x, -1, z, full('cobblestone'))
            for yy in range(0, 4):
                L.put(x, yy, z, AIR)
    finish(L, lambda x, z: ttop + 7 if z < D else 4)
    return L


def beurs(rng, kind):
    """Nieuwe Bouwen office block (Beurs 1936-40 / Erasmushuis 1939 type): flat roof, strongly horizontal light glazed brick,
    continuous steel window bands with dark spandrels, a black plinth, a glazed stair tower."""
    W = rng.choice((13, 15, 17))
    D = 12
    L = Lot('beurs', kind, W, D + 2, rng, terrace=True)
    st = Style(L, brick=rng.choice(('grey_glazed', 'white_glazed')), trim='smooth_stone', plinth='polished_blackstone', roof='smooth_stone', wood='dark_oak')
    n = rng.choice((5, 6, 7))
    hs = [5] + [4] * (n - 1)
    ys, y = [], 0
    for hh in hs:
        ys.append(y)
        y += hh
    top = y
    shell(L, st, W, D, top)
    floors_at(L, st, W, D, [fy - 1 for fy in ys[1:]] + [top - 1])
    for x in range(W):
        for yy in range(0, 2):
            L.put(x, yy, 0, full('polished_blackstone'))
    for i, fy in enumerate(ys[1:], 1):
        for x in range(1, W - 1):
            L.put(x, fy + 1, 1, 'glass_pane')
            L.put(x, fy + 2, 1, 'glass_pane')
            L.put(x, fy + 1, 0, AIR)
            L.put(x, fy + 2, 0, AIR)
            L.put(x, fy + 3, 0, full('gray_concrete') if st.brick == 'white_glazed' else full('light_gray_concrete'))
            L.put(x, fy, -1, slab('smooth_stone', 'top'))
    # ground floor shop windows and entrance
    for x in range(1, W - 1):
        for yy in range(1, 4):
            L.put(x, yy, 0, 'glass_pane')
        L.put(x, 4, 0, full(BRICK[st.brick][0]))
    mid = W // 2
    for yy in range(0, 3):
        L.put(mid, yy, 0, AIR)
    L.put(mid, 0, 1, door('iron', 'lower') if False else door('dark_oak', 'lower'))
    L.put(mid, 1, 1, door('dark_oak', 'upper'))
    L.put(mid, 2, 1, 'glass_pane')
    L.door = (mid, 0, 1)
    for x in range(W):
        L.put(x, 4, -1, slab('smooth_stone', 'top'))
    # stair tower glazed full height at one end
    tx = 1 if rng.random() < 0.5 else W - 2
    for yy in range(5, top + 3):
        L.put(tx, yy, 0, 'glass_pane')
        L.put(tx, yy, -1, AIR) if False else None
    for x in range(W):
        L.put(x, top, 0, full('smooth_stone'))
        L.put(x, top + 1, 0, slab('smooth_stone'))
        for z in range(1, D):
            L.put(x, top, z, full('smooth_stone') if 0 < x < W - 1 and 0 < z < D - 1 else full(BRICK[st.brick][0]))
            if x in (0, W - 1) or z == D - 1:
                L.put(x, top + 1, z, slab('smooth_stone'))
    # roof letters / rooftop pavilion
    for x in range(mid - 2, mid + 3):
        for z in range(3, 6):
            for yy in range(top + 1, top + 4):
                edge = x in (mid - 2, mid + 2) or z in (3, 5)
                L.put(x, yy, z, ('glass_pane' if yy < top + 3 else full('white_concrete')) if edge else AIR)
            L.put(x, top + 4, z, slab('smooth_stone'))
    for i, fy in enumerate(ys):
        furnish(L, st, W, D, fy, hs[i], 'shop' if i == 0 else 'living')
    back_windows(L, st, W, D, [fy + 1 for fy in ys[1:]])
    for x in range(W):
        for z in range(D, L.d):
            L.put(x, -1, z, full('cobblestone'))
            for yy in range(0, 4):
                L.put(x, yy, z, AIR)
    finish(L, lambda x, z: top + 5 if z < D else 4)
    return L


def hotel(rng, kind):
    """Harbour hotel: corner-ish 5-storey brick and stucco block with a cornice, a lettered fascia, a café on the ground floor."""
    L = cornice_house(rng, kind, shop=True, merchant=False, width=rng.choice((11, 13)))
    L.name = 'hotel'
    return L



# ------------------------------------------------------------------------------------------------ CITY-7 landmarks and infrastructure
def oak_tree(L, x, z, rng, y0=0, kind='oak'):
    """A broad lime-like town tree: a 4-6 trunk, a leaf crown of radius 2-3 (persistent leaves)."""
    th = rng.choice((4, 5, 6))
    for y in range(y0, y0 + th):
        L.put(x, y, z, '%s_log[axis=y]' % kind)
    r = 3 if th >= 5 else 2
    cy = y0 + th
    for dx in range(-r, r + 1):
        for dz in range(-r, r + 1):
            for dy in range(-2, 3):
                d = dx * dx + dz * dz + (dy * 1.5) ** 2
                if d <= r * r + 1 and L.jitter(x + dx, cy + dy, z + dz) > 0.12 and (x + dx, cy + dy, z + dz) not in L.c:
                    if 0 <= x + dx < L.w and 0 <= z + dz < L.d:
                        L.put(x + dx, cy + dy, z + dz, '%s_leaves[persistent=true,distance=1]' % kind)
    L.put(x, cy, z, '%s_log[axis=y]' % kind)


def lamp_post(L, x, z, y0=0):
    L.put(x, y0, z, 'polished_blackstone_wall')
    L.put(x, y0 + 1, z, 'polished_blackstone_wall')
    L.put(x, y0 + 2, z, 'lantern[hanging=false]')


def church(rng, kind):
    """Landmark church after the Laurenskerk (1449-1525): a late-Gothic brick hall church with buttresses and tall pointed windows
    under a steep slate roof, a square west tower of brick with a lighter stone top stage, louvred belfry and a copper lantern,
    a porch with a pointed portal on the street side; inside pews toward the altar, chandeliers, a stone floor."""
    W, D = 37, 15
    L = Lot('church', kind, W, D, rng, terrace=False)
    st = Style(L, brick='red', trim='smooth_sandstone', plinth='polished_deepslate', roof='deepslate_tiles', wood='dark_oak')
    z0, z1 = 2, 12                     # nave walls (the lot stays within half a block: 15 deep)
    x0, x1 = 9, W - 1
    eave = 14
    for y in range(-1, eave):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                edge = x in (x0, x1) or z in (z0, z1)
                if y == -1:
                    L.put(x, y, z, full('polished_andesite') if (x + z) % 2 else full('calcite'))
                elif edge:
                    L.put(x, y, z, full('polished_deepslate') if y == 0 else st.wall(x, y, z))
                else:
                    L.put(x, y, z, AIR)
    # buttresses every 4 along both long walls, pointed windows between them
    for x in range(x0, x1 + 1, 4):
        for (z, f) in ((z0 - 1, S), (z1 + 1, N)):
            for y in range(0, eave - 2):
                L.put(x, y, z, st.wall(x, y, z) if y < eave - 5 else stairs('bricks', f) if y == eave - 5 else AIR)
            L.put(x, eave - 5, z, stairs(st.trim, f))
            if z == z0 - 1:
                L.put(x, 0, z, full('polished_deepslate'))
    for xa in range(x0 + 1, x1 - 1, 4):
        for z in (z0, z1):
            for x in (xa + 1, xa + 2):
                for y in range(3, 11):
                    L.put(x, y, z, 'glass_pane' if y < 10 else AIR)
            L.put(xa + 1, 10, z, stairs('bricks', E if True else W, 'top'))
            L.put(xa + 2, 10, z, stairs('bricks', WEST, 'top'))
            L.put(xa + 1, 11, z, full(st.trim)) if False else None
            for x in (xa + 1, xa + 2):
                L.put(x, 2, z, full(st.trim))
                L.put(x, 6, z, 'iron_bars')
    # steep slate roof, ridge along the nave (2:1), stepped gable at the east end
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            d = min(z - z0, z1 - z)
            t = eave + 2 * d
            mid = z == (z0 + z1) // 2
            L.put(x, t, z, full('deepslate_tiles') if mid else stairs('deepslate_tiles', S if z < (z0 + z1) / 2 else N))
            if not mid:
                L.put(x, t - 1, z, full('deepslate_tiles'))
            if mid:
                L.put(x, t + 1, z, slab('deepslate_tiles'))
            for y in range(eave, t - (0 if mid else 1)):
                if x not in (x0, x1):
                    L.put(x, y, z, AIR)
                else:
                    L.put(x, y, z, st.wall(x, y, z))
    for z in range(z0, z1 + 1):          # east gable steps
        d = min(z - z0, z1 - z)
        top = eave + 2 * d + 2
        for y in range(eave, top):
            L.put(x1, y, z, st.wall(x1, y, z))
        L.put(x1, top, z, slab(st.trim))
    for z in range((z0 + z1) // 2 - 1, (z0 + z1) // 2 + 2):    # east window
        for y in range(3, 12):
            L.put(x1, y, z, 'glass_pane')
    # porch with a pointed portal facing the street
    px = (x0 + x1) // 2
    for x in range(px - 3, px + 4):
        for z in range(0, z0 + 1):
            for y in range(-1, 9):
                edge = x in (px - 3, px + 3) or z == 0
                if y == -1:
                    L.put(x, y, z, full('polished_andesite'))
                elif edge:
                    L.put(x, y, z, full(st.trim) if y in (0, 8) or x in (px - 3, px + 3) and y % 3 == 0 else st.wall(x, y, z))
                else:
                    L.put(x, y, z, AIR)
        g = 9 + 3 - abs(x - px)
        for y in range(9, g):
            L.put(x, y, 0, st.wall(x, y, 0))
        L.put(x, g, 0, stairs(st.trim, E if x < px else WEST) if x != px else full(st.trim))
    for y in range(0, 4):
        for x in (px - 1, px, px + 1):
            L.put(x, y, 0, AIR)
            L.put(x, y, 1, AIR)
    L.put(px - 1, 3, 0, stairs(st.trim, E, 'top'))
    L.put(px + 1, 3, 0, stairs(st.trim, WEST, 'top'))
    L.put(px, 0, 1, door('dark_oak', 'lower', S, 'left'))
    L.put(px, 1, 1, door('dark_oak', 'upper', S, 'left'))
    L.put(px - 1, 0, 1, door('dark_oak', 'lower', S, 'right')) if False else None
    for y in range(0, 3):
        L.put(px - 1, y, 1, full(st.trim))
        L.put(px + 1, y, 1, full(st.trim))
    L.put(px, 2, 1, 'glass_pane')
    for y in range(0, 3):
        L.put(px, y, z0, AIR)
    L.door = (px, 0, 1)
    window(L, st, px, 1, 5, 3, lintel='keystone', sill=True)
    # tower at the west end, flush with the street front
    tx0, tx1, tz0, tz1 = 0, 8, 0, 8
    ttop = 30
    for y in range(-1, ttop):
        for x in range(tx0, tx1 + 1):
            for z in range(tz0, tz1 + 1):
                edge = x in (tx0, tx1) or z in (tz0, tz1)
                corner = x in (tx0, tx1) and z in (tz0, tz1)
                if y == -1:
                    L.put(x, y, z, full('polished_andesite'))
                elif edge:
                    L.put(x, y, z, full(st.trim) if (y % 8 == 7) else st.wall(x, y, z))
                else:
                    L.put(x, y, z, AIR)
        if y % 8 == 7:
            for x in range(tx0, tx1 + 1):
                L.put(x, y, -1, stairs(st.trim, S, 'top'))
    for y in range(4, 26, 8):           # tall tower windows on the street face
        for x in (3, 4, 5):
            for yy in range(y, y + 4):
                L.put(x, yy, 0, 'glass_pane' if x == 4 or yy < y + 3 else AIR)
        L.put(3, y + 3, 0, stairs('bricks', E, 'top'))
        L.put(5, y + 3, 0, stairs('bricks', WEST, 'top'))
    for y in range(0, 26):              # stair inside the tower
        a = y % 4
        sx, sz = ((1, 1 + a), (1 + a, 7), (7, 7 - a), (7 - a, 1))[(y // 4) % 4] if False else (1, 1)
    # stone top stage (1645-46) with louvred belfry, balustrade, lantern and copper crown
    s0 = ttop
    for y in range(s0, s0 + 9):
        for x in range(1, 8):
            for z in range(1, 8):
                edge = x in (1, 7) or z in (1, 7)
                L.put(x, y, z, (full('cut_sandstone') if (y - s0) % 4 else full('smooth_sandstone')) if edge else AIR)
    for (fx, fz) in ((4, 1), (4, 7), (1, 4), (7, 4)):
        for y in range(s0 + 2, s0 + 7):
            L.put(fx, y, fz, trapdoor('spruce', N, 'bottom', True) if fz == 1 else trapdoor('spruce', S, 'bottom', True) if fz == 7 else trapdoor('spruce', WEST, 'bottom', True) if fx == 1 else trapdoor('spruce', E, 'bottom', True))
    L.put(4, s0 + 4, 4, 'bell[attachment=ceiling,facing=north]') if False else None
    for x in range(0, 9):
        for z in range(0, 9):
            if x in (0, 8) or z in (0, 8):
                L.put(x, s0, z, 'sandstone_wall')
    for (x, z) in ((0, 0), (8, 0), (0, 8), (8, 8)):
        L.put(x, s0 + 1, z, 'sandstone_wall')
        L.put(x, s0 + 2, z, 'lightning_rod[facing=up]')
    c0 = s0 + 9
    for x in range(2, 7):
        for z in range(2, 7):
            edge = x in (2, 6) or z in (2, 6)
            L.put(x, c0, z, slab('cut_sandstone', 'bottom') if edge else full('cut_sandstone'))
            for y in range(c0 + 1, c0 + 4):
                L.put(x, y, z, ('quartz_pillar[axis=y]' if (x + z) % 2 == 0 else 'glass_pane') if edge and 2 < x + z < 12 else AIR if not edge else full('cut_sandstone'))
    for x in range(2, 7):
        for z in range(2, 7):
            d = max(abs(x - 4), abs(z - 4))
            L.put(x, c0 + 4 + (2 - d), z, full('copper') if d < 2 else stairs('copper', S if z == 2 else N if z == 6 else E if x == 2 else WEST))
    L.put(4, c0 + 7, 4, full('copper'))
    L.put(4, c0 + 8, 4, 'lightning_rod[facing=up]')
    # interior: pews, aisles of columns, altar, chandeliers
    for x in range(x0 + 4, x1 - 4):
        for z in range(z0 + 2, z1 - 1):
            if z in (z0 + 4, z1 - 4) and (x - x0) % 4 == 0:
                for y in range(0, eave):
                    L.put(x, y, z, 'stone_brick_wall' if y < eave - 1 else full('stone_bricks'))
            elif z != (z0 + z1) // 2 and (x - x0) % 2 == 0 and z0 + 2 <= z <= z1 - 2:
                L.put(x, 0, z, stairs('dark_oak', E))
    L.put(x1 - 2, 0, (z0 + z1) // 2, full('smooth_quartz'))
    L.put(x1 - 2, 1, (z0 + z1) // 2, 'candle[candles=3,lit=false]')
    L.put(x1 - 2, 0, (z0 + z1) // 2 - 1, full('smooth_quartz'))
    L.put(x1 - 2, 0, (z0 + z1) // 2 + 1, full('smooth_quartz'))
    for x in range(x0 + 6, x1 - 2, 8):
        for y in range(eave - 2, eave + 10):
            L.put(x, y, (z0 + z1) // 2, 'chain[axis=y]')
        L.put(x, eave - 3, (z0 + z1) // 2, 'lantern[hanging=true]')
    # churchyard: grass, a lime tree, lamps
    for x in range(x0, W):
        for z in range(0, z0 - 1):
            if L.get(x, 0, z) is None and L.get(x, -1, z) is None:
                L.put(x, -1, z, 'grass_block[snowy=false]')
    for z in (z1 + 1, z1 + 2):
        for x in range(0, W):
            if z >= D:
                continue
            if L.get(x, -1, z) is None:
                L.put(x, -1, z, 'grass_block[snowy=false]')
    finish(L, lambda x, z: c0 + 9 if x <= 8 else eave + 16)
    return L


def park(rng, kind):
    """Town park (Het Park type): hedge round it, low wall with railings and two entrances on the street, a kiosk with its door on
    the pavement, gravel paths to an octagonal bandstand with a copper roof, a pond with lily pads and reeds, big trees, tulip
    beds, benches, lamps, a memorial column."""
    W, D = 25, 15
    L = Lot('park', kind, W, D, rng, terrace=False)
    st = Style(L, brick='red', trim='smooth_sandstone', plinth='polished_deepslate', roof='copper', wood='dark_oak')
    for x in range(W):
        for z in range(D):
            L.put(x, -1, z, 'grass_block[snowy=false]')
    cx, cz = W // 2, D // 2
    # paths: the main axis from the entrances, a ring round the bandstand, a cross path
    for z in range(0, D - 1):
        for x in (cx - 1, cx, cx + 1):
            L.put(x, -1, z, 'gravel' if False else 'dirt_path')
    for x in range(1, W - 1):
        L.put(x, -1, cz, 'dirt_path')
    for x in range(W):
        for z in range(D):
            r = math.hypot(x - cx, z - cz)
            if 4.5 <= r <= 5.6:
                L.put(x, -1, z, 'dirt_path')
    # bandstand: octagon radius 3, raised floor, posts, copper roof
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 3, cz + 4):
            if abs(x - cx) + abs(z - cz) <= 4:
                L.put(x, 0, z, slab('smooth_stone', 'bottom') if abs(x - cx) + abs(z - cz) <= 4 else None)
    for (x, z) in ((cx - 3, cz - 1), (cx - 3, cz + 1), (cx + 3, cz - 1), (cx + 3, cz + 1), (cx - 1, cz - 3), (cx + 1, cz - 3), (cx - 1, cz + 3), (cx + 1, cz + 3)):
        for y in (1, 2, 3):
            L.put(x, y, z, 'dark_oak_fence' if y < 3 else 'white_concrete')
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 3, cz + 4):
            m = abs(x - cx) + abs(z - cz)
            if m <= 4:
                lvl = 4 + (4 - m) // 2
                L.put(x, lvl, z, full('copper') if m <= 1 else stairs('copper', S if z < cz and abs(z - cz) >= abs(x - cx) else N if z > cz and abs(z - cz) >= abs(x - cx) else E if x < cx else WEST))
    L.put(cx, 7, cz, 'lightning_rod[facing=up]')
    for (x, z, f) in ((cx - 1, cz, E), (cx + 1, cz, WEST), (cx, cz + 1, N)):
        L.put(x, 1, z, stairs('spruce', f))
    # pond with lily pads and reeds in the back corner
    px, pz = W - 5, D - 4
    for x in range(px - 3, px + 4):
        for z in range(pz - 2, pz + 3):
            if ((x - px) / 3.2) ** 2 + ((z - pz) / 2.2) ** 2 <= 1:
                L.put(x, -2, z, 'mud')
                L.put(x, -1, z, 'water')
                if L.jitter(x, 0, z) < 0.25:
                    L.put(x, 0, z, 'lily_pad')
            elif ((x - px) / 4.2) ** 2 + ((z - pz) / 3.2) ** 2 <= 1 and L.jitter(x, 1, z) < 0.35:
                L.put(x, 0, z, 'tall_grass[half=lower]') if False else L.put(x, 0, z, 'fern')
    # memorial column on the other side
    mx, mz = 4, D - 5
    L.put(mx, 0, mz, full('polished_andesite'))
    L.put(mx, 1, mz, 'chiseled_stone_bricks')
    for y in range(2, 6):
        L.put(mx, y, mz, 'quartz_pillar[axis=y]')
    L.put(mx, 6, mz, full('copper'))
    L.put(mx, 7, mz, 'lightning_rod[facing=up]')
    for (dx, dz, f) in ((-1, 0, E), (1, 0, WEST), (0, -1, S), (0, 1, N)):
        L.put(mx + dx, 0, mz + dz, stairs('polished_andesite', f))
    # trees, tulip beds, benches, lamps
    for (x, z) in ((3, 4), (W - 4, 4), (2, 10), (W - 3, 9), (7, D - 3), (W - 9, D - 2)):
        if L.get(x, -1, z) == 'grass_block[snowy=false]':
            oak_tree(L, x, z, rng, kind=rng.choice(('oak', 'oak', 'birch')))
    for (x0b, z0b) in ((cx - 7, 2), (cx + 3, 2), (cx - 9, cz + 4), (cx + 6, cz + 3)):
        col = rng.choice(('red_tulip', 'orange_tulip', 'white_tulip', 'pink_tulip'))
        for x in range(x0b, x0b + 4):
            for z in range(z0b, z0b + 2):
                if 0 < x < W - 1 and 0 < z < D - 1 and L.get(x, -1, z) == 'grass_block[snowy=false]' and L.get(x, 0, z) is None:
                    L.put(x, 0, z, col)
    for z in (2, 12):
        for (x, f) in ((cx - 2, E), (cx + 2, WEST)):
            if L.get(x, 0, z) is None:
                L.put(x, 0, z, stairs('spruce', f))
    for (x, z) in ((cx - 2, 3), (cx + 2, 3), (cx - 2, D - 4), (cx + 2, D - 4)):
        if L.get(x, 0, z) is None:
            lamp_post(L, x, z)
    # hedges round three sides, wall with railings on the street side, kiosk at the front corner
    for x in range(W):
        for z in range(D):
            if x in (0, W - 1) or z == D - 1:
                L.put(x, 0, z, 'oak_leaves[persistent=true,distance=1]')
                L.put(x, 1, z, 'oak_leaves[persistent=true,distance=1]')
    for x in range(W):
        if abs(x - cx) > 1:
            L.put(x, 0, 0, full('bricks'))
            L.put(x, 1, 0, 'iron_bars')
        else:
            L.put(x, -1, 0, full('polished_andesite'))
    for x in (cx - 2, cx + 2):
        L.put(x, 0, 0, full('stone_bricks'))
        L.put(x, 1, 0, full('stone_bricks'))
        L.put(x, 2, 0, 'lantern[hanging=false]')
    kx = 2
    for x in range(kx - 1, kx + 3):
        for z in range(0, 3):
            for y in range(-1, 4):
                edge = x in (kx - 1, kx + 2) or z in (0, 2)
                L.put(x, y, z, full('spruce_planks') if y == -1 else (full('warped_planks') if edge else AIR) if y < 3 else slab('copper') if y == 3 else AIR)
    L.put(kx, 0, 0, door('spruce', 'lower', S))
    L.put(kx, 1, 0, door('spruce', 'upper', S))
    L.put(kx + 1, 1, 0, 'glass_pane')
    L.put(kx + 1, 2, -1, 'yellow_wall_banner[facing=north]') if False else L.put(kx + 1, 2, 0, full('yellow_concrete'))
    L.put(kx, 0, 1, AIR)
    L.door = (kx, 0, 0)
    finish(L, lambda x, z: 9)
    return L


def tram_stop(rng, kind):
    """Tram stop on the main street: an iron-and-glass shelter open to the street with benches and an enamel sign, beside a small
    ticket and newspaper kiosk (its door on the pavement), a lamp and a bicycle rack."""
    W, D = 9, 6
    L = Lot('tram_stop', kind, W, D, rng, terrace=False)
    st = Style(L, brick='red', trim='smooth_stone', plinth='polished_deepslate', roof='copper', wood='spruce')
    for x in range(W):
        for z in range(D):
            L.put(x, -1, z, full('polished_andesite') if z < 4 else 'grass_block[snowy=false]')
    for x in range(0, 5):
        for z in (0, 3):
            if x in (0, 4):
                for y in range(0, 3):
                    L.put(x, y, z, 'polished_blackstone_wall')
        for z in range(0, 4):
            L.put(x, 3, z, 'glass' if 0 < x < 4 and 0 < z < 3 else slab('smooth_stone', 'bottom'))
    for x in range(1, 4):
        L.put(x, 0, 3, stairs('spruce', N))
        L.put(x, 1, 4, 'glass_pane')
        L.put(x, 0, 4, full('polished_deepslate'))
        L.put(x, 2, 4, 'glass_pane')
    L.put(0, 2, 4, full('yellow_concrete'))
    L.put(4, 2, 4, full('blue_concrete'))
    L.put(2, 3, -1, 'yellow_wall_banner[facing=north]') if False else None
    L.put(2, 4, 0, full('yellow_concrete'))
    L.put(1, 4, 0, full('blue_concrete'))
    L.put(3, 4, 0, full('blue_concrete'))
    # kiosk
    for x in range(5, 9):
        for z in range(0, 4):
            for y in range(0, 4):
                edge = x in (5, 8) or z in (0, 3)
                L.put(x, y, z, (full('warped_planks') if edge else AIR) if y < 3 else full('copper'))
    for x in range(5, 9):
        L.put(x, 4, 1, stairs('copper', S)) if False else None
        L.put(x, 4, 0, slab('copper'))
    L.put(6, 0, 0, door('spruce', 'lower', S))
    L.put(6, 1, 0, door('spruce', 'upper', S))
    L.put(7, 1, 0, 'glass_pane')
    L.put(7, 2, 0, full('yellow_concrete'))
    L.put(7, 0, 2, 'barrel[facing=up]')
    L.put(6, 0, 2, slab('spruce', 'top'))
    L.door = (6, 0, 0)
    lamp_post(L, 4, 5)
    finish(L, lambda x, z: 5)
    return L


def factory(rng, kind):
    """Factory (Rotterdam port industry, brick type of c. 1900-1930): a three-storey office front with a name band, a works hall
    behind it under a sawtooth roof whose glazed faces look north, a tall brick chimney with stone bands, machines inside."""
    W, D = rng.choice((21, 23)), 16
    L = Lot('factory', kind, W, D, rng, terrace=False)
    st = Style(L, brick=rng.choice(('red', 'brown')), trim='smooth_stone', plinth='polished_deepslate', roof='deepslate_tiles', wood='spruce')
    fd = 5                                   # office block depth
    hs = [5, 4, 4]
    top = sum(hs)
    shell(L, st, W, fd, top)
    floors_at(L, st, W, fd, [4, 8, top - 1], stair_z=1)
    for i, fy in enumerate([0, 5, 9]):
        for x in range(1, W - 1):
            if (x - 1) % 3 != 2 and not (i == 0 and abs(x - W // 2) <= 1):
                window(L, st, x, 1, fy + 1, 3 if i == 0 else 2, lintel='stone', sill=i > 0)
        if i:
            string_course(L, st, fy, 0, W - 1)
    mid = W // 2
    front_door(L, st, mid, 0, 0, wood='dark_oak', fanlight=True)
    for x in (mid - 1, mid + 1):
        for y in range(0, 3):
            L.put(x, y, 0, full(st.trim))
    for x in range(2, W - 2):                # name band
        L.put(x, top, 0, full('white_concrete') if 3 < x < W - 4 else full(st.trim))
        L.put(x, top + 1, 0, slab(st.trim))
    for x in range(W):
        for z in range(0, fd):
            if x in (0, W - 1) or z in (0, fd - 1):
                L.put(x, top, z, full(st.trim) if L.get(x, top, z) is None else L.get(x, top, z))
            elif L.get(x, top, z) is None:
                L.put(x, top, z, full('smooth_stone'))
    # works hall: brick walls 9 high, sawtooth roof (teeth 4 deep along z, glass faces north)
    hz0, hz1, hh = fd, D - 1, 9
    for y in range(-1, hh):
        for x in range(W):
            for z in range(hz0, hz1 + 1):
                edge = x in (0, W - 1) or z == hz1
                if y == -1:
                    L.put(x, y, z, full('stone_bricks') if not edge else full('polished_deepslate'))
                elif edge:
                    L.put(x, y, z, st.wall(x, y, z, dark=y < 2))
                elif z > hz0:
                    L.put(x, y, z, AIR)
    for x in range(2, W - 2, 3):
        for y in (3, 4, 5):
            L.put(x, y, hz1, 'glass_pane')
    for t0 in range(hz0, hz1, 4):
        for x in range(W):
            for k in range(4):
                z = t0 + k
                if z > hz1:
                    continue
                if k == 0:                      # glazed north face
                    for y in range(hh, hh + 3):
                        L.put(x, y, z, 'glass_pane' if 0 < x < W - 1 else st.wall(x, y, z))
                    L.put(x, hh + 3, z, full('deepslate_tiles'))
                else:
                    y = hh + 3 - k
                    L.put(x, y, z, stairs('deepslate_tiles', N))
                    if x in (0, W - 1):
                        for yy in range(hh, y):
                            L.put(x, yy, z, st.wall(x, yy, z))
    # chimney
    chx, chz = W - 4, D - 4
    for y in range(0, 34):
        for x in range(chx - 1, chx + 2):
            for z in range(chz - 1, chz + 2):
                edge = x != chx or z != chz
                L.put(x, y, z, (full(st.trim) if y % 9 == 8 else full('bricks') if L.jitter(x, y, z) > 0.15 else full('granite')) if edge else AIR)
    for x in range(chx - 2, chx + 3):
        for z in range(chz - 2, chz + 3):
            if max(abs(x - chx), abs(z - chz)) == 2:
                L.put(x, 32, z, stairs('bricks', S if z < chz - 1 else N if z > chz + 1 else E if x < chx else WEST, 'top'))
    # machines, a travelling crane beam, stacked goods
    for x in range(2, W - 2, 4):
        for z in (hz0 + 3, hz0 + 7):
            if z < hz1 - 1:
                L.put(x, 0, z, rng.choice(('blast_furnace[facing=north,lit=false]', 'smoker[facing=north,lit=false]', 'furnace[facing=north,lit=false]')))
                L.put(x + 1, 0, z, rng.choice(('anvil[facing=north]', 'grindstone[face=floor,facing=north]', 'cauldron', 'stonecutter[facing=north]')))
    for x in range(1, W - 1):
        L.put(x, hh - 1, hz0 + 5, stairs('dark_oak', N, 'top'))
    for y in range(4, hh - 1):
        L.put(W // 2, y, hz0 + 5, 'chain[axis=y]')
    for x in range(1, 5):
        for z in range(hz1 - 3, hz1):
            if L.get(x, 0, z) == AIR:
                L.put(x, 0, z, 'barrel[facing=up]')
                if rng.random() < 0.5:
                    L.put(x, 1, z, 'barrel[facing=up]')
    for x in range(1, W - 1, 6):
        L.put(x, hh - 2, hz0 + 3, 'lantern[hanging=true]')
    finish(L, lambda x, z: 36)
    return L

# ------------------------------------------------------------------------------------------------ catalogue
def catalogue():
    ts = []

    def make(fn, kind, count, seed0, **kw):
        for i in range(count):
            r = random.Random(seed0 * 1000 + i)
            L = fn(r, kind, **kw)
            ts.append(L)
    # main streets (Hoogstraat, Coolsingel side streets): shop-houses with gables or cornices, merchant houses
    make(lambda r, k: gabled(r, k, shop=True), 'main', 14, 1)
    make(lambda r, k: cornice_house(r, k, shop=True, merchant=False), 'main', 10, 2)
    make(lambda r, k: gabled(r, k), 'main', 4, 3)
    # side streets near the centre: gabled houses, cornice houses, flats
    make(lambda r, k: gabled(r, k), 'upper', 14, 4)
    make(lambda r, k: cornice_house(r, k, shop=False, merchant=False), 'upper', 6, 5)
    make(flats, 'upper', 4, 6)
    # outer side streets: 19th-century flats, Kiefhoek rows
    make(flats, 'branch', 10, 7)
    make(kiefhoek, 'branch', 12, 8)
    make(lambda r, k: gabled(r, k, gable='spout'), 'branch', 4, 9)
    # hill / dike streets: gabled houses and flats
    make(lambda r, k: gabled(r, k), 'cliff', 10, 10)
    make(flats, 'cliff', 4, 11)
    # haven fronts: merchant houses (cornice), warehouses, gabled warehouses, a hotel
    make(lambda r, k: cornice_house(r, k, merchant=True), 'harbour', 14, 12)
    make(warehouse_big, 'harbour', 8, 13)
    make(lambda r, k: gabled(r, k, warehouse=True, gable=r.choice(('spout', 'step'))), 'harbour', 6, 14)
    make(hotel, 'harbour', 2, 15)
    # CITY-7 infill: narrow houses (4 wide, one bay) that close the last gaps in the street walls
    for k, n0 in (('main', 20), ('upper', 21), ('branch', 22), ('cliff', 23), ('harbour', 24)):
        make(lambda r, kk: gabled(r, kk, gable=r.choice(('step', 'spout')), width=4, shop=kk == 'main' and r.random() < 0.5), k, 3, n0)
    # CITY-7 landmarks and infrastructure, placed by the planner (CityPlanner.landmarks)
    make(church, 'church', 1, 30)
    make(park, 'park', 2, 31)
    make(tram_stop, 'tram', 2, 32)
    make(factory, 'industry', 3, 33)
    # by the square: civic buildings
    make(witte_huis, 'plaza', 2, 16)
    make(post_office, 'plaza', 2, 17)
    make(town_hall, 'plaza', 1, 18)
    make(beurs, 'plaza', 3, 19)
    return ts


# ------------------------------------------------------------------------------------------------ export
def ns(s):
    return s if ':' in s else 'minecraft:' + s


def encode(ts):
    pal, idx = [], {}
    body = io.BytesIO()
    for L in ts:
        cells = sorted(L.c.items())
        if L.door is None:
            raise SystemExit('no street door: ' + L.name)
        dx, dy, dz = L.door
        lo, up = L.c.get((dx, dy, dz), ''), L.c.get((dx, dy + 1, dz), '')
        if '_door[' not in lo or 'half=lower' not in lo or 'half=upper' not in up:
            raise SystemExit('street door broken in %s at %s: %s / %s' % (L.name, L.door, lo, up))
        H = max(y for (x, y, z) in L.c) + 1
        name = L.name.encode('utf-8')
        kind = L.kind.encode('utf-8')
        body.write(struct.pack('>H', len(name)) + name + struct.pack('>H', len(kind)) + kind)
        body.write(struct.pack('>b', 1 if L.terrace else 0))
        body.write(struct.pack('>6h', L.w, L.d, H, dx, dy, dz))
        body.write(struct.pack('>i', len(cells)))
        for (x, y, z), s in cells:
            s = ns(s)
            if s not in idx:
                idx[s] = len(pal)
                pal.append(s)
            body.write(struct.pack('>4h', x, y, z, idx[s]))
    out = io.BytesIO()
    out.write(b'RTC1' + struct.pack('>i', VERSION) + struct.pack('>i', len(pal)))
    for s in pal:
        b = s.encode('utf-8')
        out.write(struct.pack('>H', len(b)) + b)
    out.write(struct.pack('>i', len(ts)))
    out.write(body.getvalue())
    raw = out.getvalue()
    buf = io.BytesIO()
    with gzip.GzipFile(fileobj=buf, mode='wb', mtime=0) as g:
        g.write(raw)
    return buf.getvalue(), pal


def validate(ts):
    bad = []
    for L in ts:
        for (x, y, z) in L.c:
            if z < -1:
                bad.append('%s: z %d < -1' % (L.name, z))
                break
            if L.terrace and (x < 0 or x >= L.w):
                bad.append('%s: x %d outside 0..%d' % (L.name, x, L.w - 1))
                break
    return bad


def dump(ts, out_dir):
    os.makedirs(out_dir, exist_ok=True)
    kinds = {}
    for L in ts:
        kinds.setdefault(L.kind, []).append(L)
    pick = None
    if '--pick' in sys.argv:
        k, a, b = sys.argv[sys.argv.index('--pick') + 1].split(':')
        pick = (k, int(a), int(b))
    for k, ls in kinds.items():
        if pick:
            if k != pick[0]:
                continue
            ls = ls[pick[1]:pick[2]]
        x0 = 0
        with gzip.open(os.path.join(out_dir, 'street-%s.txt.gz' % k), 'wt') as f:
            for L in ls:
                for (x, y, z), s in L.c.items():
                    if s != AIR:
                        f.write('%d %d %d %s\n' % (x0 + x, y, z, ns(s)))
                for x in range(L.w):
                    for z in range(-5, -1):
                        f.write('%d -1 %d minecraft:%s\n' % (x0 + x, z, 'bricks' if z < -2 else 'polished_andesite'))
                    f.write('%d -1 -1 minecraft:smooth_stone\n' % (x0 + x))
                x0 += L.w + (0 if L.terrace else 2)
    return kinds


def main():
    ts = catalogue()
    bad = validate(ts)
    if bad:
        raise SystemExit('\n'.join(bad[:20]))
    data, pal = encode(ts)
    if '--dump' in sys.argv:
        d = sys.argv[sys.argv.index('--dump') + 1]
        kinds = dump(ts, d)
        print('dumped', {k: len(v) for k, v in kinds.items()}, 'to', d)
        return
    if '--check' in sys.argv:
        old = OUT.read_bytes() if OUT.exists() else b''
        if old != data:
            print('committed templates differ from city_kit.py output: run python tools/ai/city_kit.py')
            sys.exit(1)
        print('committed templates up to date (%d templates, %d states)' % (len(ts), len(pal)))
        return
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(data)
    print('wrote %s: %d templates, %d states, %d KiB' % (OUT.relative_to(ROOT), len(ts), len(pal), len(data) // 1024))


if __name__ == '__main__':
    main()
