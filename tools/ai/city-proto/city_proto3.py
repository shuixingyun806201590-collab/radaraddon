#!/usr/bin/env python3
"""City brush prototype v3 (user 10-31: interiors, lived-in details - yards, washing lines - streets and alleys, parks, more
buildings). Builds on v2 (facades) and adds: furnished floors and stairs, shops by trade, back yards with washing lines, sheds,
bikes, vegetable beds; workers' cottages with front gardens, a villa, town hall, post office, school, cafe with a terrace, factory
with a sawtooth roof and chimney, fire station; a park with a pond and bandstand; a market on the church square; alleys and back
paths. Every shape stands for vanilla blocks. Preview only."""
import json, math, random, sys
import city_proto2 as v2
from city_proto2 import World, Local, N, E, S, W

SHAPES = v2.SHAPES + ['table', 'bed', 'pot', 'cloth', 'line', 'fencel', 'walll', 'bike', 'cross', 'cake', 'lily', 'chair']
# Create / Create Big Cannons shapes: axis along z for facing north (h = horizontal), v = vertical axis
SHAPES += ['shafth', 'cog', 'cogv', 'lcog', 'lcogv', 'barrel', 'barrelh', 'chamberh', 'pipe', 'cend', 'belt', 'seat', 'basin',
           'girderh', 'carriage', 'shell']
v2.SHAPES[:] = SHAPES


# ---- windows show the rooms now: curtains in some, otherwise the glass looks into the furnished room
def window(L, x, y, w, h, P, rng, sill=True, shutters=False, box=False, arch='band'):
    for i in range(w):
        curtain = rng.random() < 0.18
        for j in range(h):
            L.set(x + i, y + j, 0, None)
            L.set(x + i, y + j, 1, P.get('win', 'glass'), 'glass', N)
            if curtain: L.set(x + i, y + j, 2, rng.choice(['white_wool', 'light_blue_wool', 'yellow_wool']), 'plate', N)
        if arch == 'band': L.set(x + i, y + h, 0, P['stone'])
        elif arch == 'arch': L.set(x + i, y + h, 0, P['stone'], 'stairstop', S if w == 1 else (E if i == 0 else W))
        if sill:
            if box: L.set(x + i, y - 1, -1, 'flowerbox', 'flowerbox', S)
            else:
                L.set(x + i, y - 1, -1, P['stone'], 'slabtop')
                if rng.random() < 0.25: L.set(x + i, y, -1, rng.choice(['pot_red', 'pot_fern', 'pot_azalea']), 'pot')
    if shutters and P['shutter']:
        for j in range(h):
            L.set(x - 1, y + j, -1, P['shutter'], 'plate', S)
            L.set(x + w, y + j, -1, P['shutter'], 'plate', S)


def door(L, x, P, rng, transom=True):
    L.set(x, 0, 0, None); L.set(x, 1, 0, None)
    L.set(x, 0, 1, P['door'] + '_lower', 'door', N)
    L.set(x, 1, 1, P['door'] + '_upper', 'door', N)
    if transom:
        L.set(x, 2, 0, None); L.set(x, 2, 1, 'glass', 'glass', N)
    L.set(x, 3, 0, P['stone'])
    L.set(x, 0, -1, P['plinth'], 'slab')
    if rng.random() < 0.5: L.set(x, 2, -1, 'lantern', 'hanging')
    if rng.random() < 0.4: L.set(x + 1, 1, -1, 'mailbox', 'button', S)


v2.window = window
v2.door = door


# ---- interiors

def close_eaves(L, W, D, y0, y1, block):
    """Fills the perimeter between the wall top and the first roof course where nothing stands (no open ring under the roof)."""
    for y in range(y0, y1 + 1):
        for x in range(W):
            for z in range(D):
                if (x in (0, W - 1) or z in (0, D - 1)) and L.get(x, y, z) is None: L.set(x, y, z, block)


def floor_layer(L, W, D, y, rng):
    wood = rng.choice(['spruce_planks', 'oak_planks', 'dark_oak_planks', 'birch_planks'])
    for x in range(1, W - 1):
        for z in range(1, D - 1): L.set(x, y, z, wood)
    return wood


def stairs_up(L, x, y0, z0, FH):
    """A straight flight against a party wall rising toward local north, with the opening in the floor above."""
    for k in range(FH):
        L.set(x, y0 + k, z0 - k, 'oak_planks', 'stairs', N)
        for yy in range(y0 + k + 1, y0 + FH + 2):
            if yy == y0 + FH - 1 and k < FH - 1: L.set(x, yy, z0 - k, None)
    for k in range(FH - 1): L.set(x, y0 + FH - 1, z0 - k, None)
    L.set(x - 1 if x > 1 else x + 1, y0 + FH, z0 - FH + 1, 'oak_planks', 'fencel', N)


def bed(L, x, y, z, rng):
    c = rng.choice(['bed_red', 'bed_blue', 'bed_green', 'bed_yellow', 'bed_white'])
    L.set(x, y, z, 'bed_head', 'bed', S); L.set(x, y, z + 1, c, 'bed', S)


def room(L, kind, x0, x1, z0, z1, y, rng, P):
    """Furnish one room inside x0..x1, z0..z1 at floor height y (the floor block is at y-1)."""
    wood = rng.choice(['spruce_planks', 'dark_oak_planks', 'oak_planks'])
    if kind == 'living':
        tx, tz = x0, (z0 + z1) // 2
        L.set(tx, y, tz, wood, 'table', N)
        if x0 + 1 <= x1: L.set(x0 + 1, y, tz, wood, 'chair', W)
        L.set(tx, y, tz - 1, wood, 'chair', S) if tz - 1 >= z0 else None
        L.set(tx, y + 1, tz, rng.choice(['pot_red', 'pot_fern', 'cake']), 'pot' if rng.random() < .7 else 'cake')
        for zz in range(z0, z1 + 1):
            if x1 > x0 and zz != tz: L.set(x1, y - 0, zz, rng.choice(['red_carpet', 'blue_carpet', 'brown_carpet']), 'carpet')
        L.set(x0, y, z1, 'bookshelf'); L.set(x0, y + 1, z1, 'bookshelf')
        L.set(x1, y, z0, 'smoker', 'cube', E if x1 > x0 else N)
        L.set(x1, y + 2, (z0 + z1) // 2, 'lantern', 'hanging')
    elif kind == 'kitchen':
        L.set(x0, y, z1, 'cauldron'); L.set(x0, y, z1 - 1, 'smoker', 'cube', E)
        if x0 + 1 <= x1: L.set(x0 + 1, y, z1, 'barrel', 'cube'); L.set(x0 + 1, y + 1, z1, 'barrel')
        L.set(x0, y, z0, 'crafting_table', 'cube', E)
        L.set(x0, y + 2, (z0 + z1) // 2, 'lantern', 'hanging')
    elif kind == 'bedroom':
        bed(L, x0, y, z0, rng)
        L.set(x0, y, z0 + 2, 'barrel') if z0 + 2 <= z1 else None
        L.set(x0, y + 1, z0 + 2, 'pot_azalea', 'pot') if z0 + 2 <= z1 else None
        if x1 > x0:
            L.set(x1, y, z1, 'dark_oak_planks'); L.set(x1, y + 1, z1, 'dark_oak_planks')     # wardrobe
            L.set(x1 - 1, y, z1, 'dark_oak_trapdoor', 'plate', E) if x1 - 1 > x0 else None
            L.set(x1, y, z0, rng.choice(['white_carpet', 'red_carpet', 'light_blue_carpet']), 'carpet')
        L.set(x0 + (1 if x1 > x0 else 0), y + 2, (z0 + z1) // 2, 'lantern', 'hanging')
    elif kind == 'attic':
        for z in range(z0, z1 + 1, 2): L.set(x0, y, z, rng.choice(['barrel', 'hay_block', 'barrel']))
        bed(L, x1, y, z0, rng) if x1 > x0 else None
    elif kind in ('bakery', 'grocer', 'cafe', 'books', 'tailor'):
        # counter across the shop, goods behind and in front
        cz = z0 + 2
        for x in range(x0, x1):
            L.set(x, y, cz, 'spruce_planks', 'stairstop', S)
        if kind == 'bakery':
            for x in range(x0, x1 + 1): L.set(x, y, z1, 'furnace', 'cube', N); L.set(x, y + 1, z1, 'bricks')
            for x in range(x0, x1): L.set(x, y + 1, cz, 'cake', 'cake') if rng.random() < .6 else None
            L.set(x1, y, z1 - 1, 'hay_block'); L.set(x1, y, z1 - 2, 'hay_block') if z1 - 2 > cz else None
        elif kind == 'grocer':
            for x in range(x0, x1 + 1):
                L.set(x, y, z1, 'barrel'); L.set(x, y + 1, z1, rng.choice(['pumpkin', 'melon', 'barrel']))
            L.set(x0, y, cz + 1, 'composter')
        elif kind == 'cafe':
            for x in range(x0, x1 + 1): L.set(x, y, z1, 'barrel', 'cube')
            for zz in range(cz + 2, z1 - 1, 2):
                L.set(x0, y, zz, 'dark_oak_planks', 'table'); L.set(x0 + 1, y, zz, 'dark_oak_planks', 'chair', W) if x0 + 1 <= x1 else None
        elif kind == 'books':
            for zz in range(cz + 1, z1 + 1):
                L.set(x0, y, zz, 'bookshelf'); L.set(x0, y + 1, zz, 'bookshelf'); L.set(x1, y, zz, 'bookshelf'); L.set(x1, y + 1, zz, 'bookshelf')
        else:
            for zz in range(cz + 1, z1 + 1, 2): L.set(x1, y, zz, rng.choice(['white_wool', 'light_blue_wool', 'red_wool', 'yellow_wool']))
            L.set(x0, y, z1, 'loom', 'cube', E)
        L.set((x0 + x1) // 2, y + 2, cz + 1, 'lantern', 'hanging')
        L.set(x0, y + 2, z0, 'lantern', 'hanging')


def furnish_house(L, W, D, F, FH, rng, P, shop=None):
    """Floors, a staircase and rooms for a narrow house: front room and kitchen (or the shop) downstairs, bedrooms above, an attic."""
    sx = W - 2                         # staircase against the right party wall, at the back
    xi0, xi1 = 1, W - 3 if W >= 6 else W - 3
    for f in range(F):
        y = FH * f
        floor_layer(L, W, D, y - 1, rng)
    for f in range(F):
        y = FH * f
        stairs_up(L, sx, y, D - 3, FH)
        if f == 0:
            if shop:
                room(L, shop, 1, W - 2 if W > 5 else W - 2, 2, D - 6, y, rng, P)
                room(L, 'kitchen', xi0, max(xi0, xi1), D - 4, D - 2, y, rng, P)
            else:
                room(L, 'living', xi0, max(xi0, xi1), 2, D - 6, y, rng, P)
                room(L, 'kitchen', xi0, max(xi0, xi1), D - 4, D - 2, y, rng, P)
        else:
            room(L, 'bedroom', xi0, max(xi0, xi1), 2, 5, y, rng, P)
            room(L, 'bedroom' if f % 2 else 'living', xi0, max(xi0, xi1), 6, D - 3, y, rng, P)
    room(L, 'attic', xi0, max(xi0, xi1), 2, D - 3, FH * F, rng, P)
    floor_layer(L, W, D, FH * F - 1, rng)


# ---- back yards

def yard(L, W, D, Y, rng, P, back_door_x=1):
    """Behind the house: a paved strip at the back door, grass, a washing line with laundry, a shed, a bike, a rain barrel,
    a vegetable or tulip bed, walls or fences on the plot lines and a gate to the back path."""
    z0, z1 = D, D + Y - 1
    for x in range(W):
        for z in range(z0, z1 + 1):
            L.set(x, -1, z, 'grass_block'); L.set(x, -2, z, 'dirt')
            for y in range(0, 6): L.set(x, y, z, None)
    for x in range(W):
        L.set(x, -1, z0, 'stone_bricks'); L.set(x, 0, z0, 'smooth_stone', 'slab')
    for z in range(z0 + 1, z1 + 1): L.set(back_door_x, -1, z, 'dirt_path')
    # back door
    L.set(back_door_x, 0, D - 1, None); L.set(back_door_x, 1, D - 1, None)
    L.set(back_door_x, 0, D - 1, 'oak_door_lower', 'door', S); L.set(back_door_x, 1, D - 1, 'oak_door_upper', 'door', S)
    # plot walls / fences
    fence = rng.random() < 0.55
    for z in range(z0 + 1, z1 + 1):
        for x in (0, W - 1):
            if fence: L.set(x, 0, z, 'spruce_planks', 'fencel', E)
            else: L.set(x, 0, z, P['brick'], 'walll', E); L.set(x, 1, z, P['brick'], 'walll', E) if z < z1 - 1 else None
    for x in range(W):
        if x == back_door_x: continue
        L.set(x, 0, z1, 'spruce_planks' if fence else P['brick'], 'fencel' if fence else 'walll', N)
    # washing line along the plot with laundry
    lx = W // 2 if W > 5 else 3
    for zz in (z0 + 1, z1 - 1):
        for y in range(0, 3): L.set(lx, y, zz, 'spruce_planks', 'fence')
    for zz in range(z0 + 2, z1 - 1):
        L.set(lx, 2, zz, 'string', 'line', N)
        if rng.random() < 0.8:
            c = rng.choice(['white_wool', 'white_wool', 'light_blue_wool', 'red_wool', 'yellow_wool', 'pink_wool', 'lime_wool', 'blue_wool'])
            L.set(lx, 1, zz, c, 'cloth', N)
    # shed in the far corner, a bike at the back wall, rain barrel, bed of vegetables or tulips
    if W >= 6 and Y >= 7:
        sx0 = W - 3
        for x in range(sx0, W - 1):
            for z in range(z1 - 3, z1):
                edge = x in (sx0, W - 2) or z in (z1 - 3, z1 - 1)
                for y in range(0, 2):
                    if edge: L.set(x, y, z, 'spruce_planks')
                L.set(x, 2, z, 'spruce_planks', 'slab')
        L.set(sx0, 0, z1 - 2, 'spruce_door_lower', 'door', W); L.set(sx0, 1, z1 - 2, 'spruce_door_upper', 'door', W)
    L.set(W - 2, 0, z0 + 1, 'bike', 'bike', E if rng.random() < .5 else W)
    L.set(1 if back_door_x != 1 else W - 2, 0, z0 + 1, 'cauldron_water')
    crop = rng.choice(['wheat', 'carrots', 'potatoes', 'beetroots', 'tulips', 'tulips'])
    for z in range(z0 + 2, min(z1 - 1, z0 + 5)):
        x = 1 if back_door_x != 1 else 2
        if x == lx: continue
        L.set(x, -1, z, 'farmland' if crop != 'tulips' else 'grass_block')
        L.set(x, 0, z, crop if crop != 'tulips' else rng.choice(['red_tulip', 'orange_tulip', 'pink_tulip', 'white_tulip']), 'cross')
    if rng.random() < 0.5:
        L.set(back_door_x + 1 if back_door_x + 1 < W - 1 else back_door_x - 1, 0, z0 + 1, 'oak_planks', 'chair', S)


# ---- houses (v2 facades + interiors + yards)

def row_house(L, W, D, F, rng, P, style=None, shop=None, yard_depth=0):
    H = v2.row_house(L, W, D, F, rng, P, style=style, shop=bool(shop))
    furnish_house(L, W, D, F, 4, rng, P, shop=shop if shop else None)
    if yard_depth: yard(L, W, D, yard_depth, rng, P)
    return H


def cottage(L, W, D, rng, P, garden=3):
    """Workers' cottage (arbeiderswoning), two floors under a roof parallel to the street with a dormer; a front garden behind a
    low hedge and gate, a bench by the door."""
    H = 4
    v2.shell(L, W, D, H, P)
    door(L, 1, P, rng)
    window(L, 3, 1, min(2, W - 4), 2, P, rng, box=P['flowers'], shutters=True)
    for x in range(W): L.set(x, 3, 0, P['stone'])
    # roof parallel to the street, eaves overhang, a dormer and a chimney
    for k in range(-1, D // 2 + 1):
        y = H + k + 1
        for x in range(-1, W + 1):
            if 0 <= k < D // 2 or k == -1:
                L.set(x, y, k, P['roof'], 'stairs', S)
                L.set(x, y, D - 1 - k, P['roof'], 'stairs', N)
        for zz in (k, D - 1 - k):
            for x in (0, W - 1):
                for yy in range(H, y): L.set(x, yy, zz, P['brick'])
    close_eaves(L, W, D, H, H, P['brick'])
    dx = W // 2
    L.set(dx, H + 1, 0, P['stone']); L.set(dx, H + 2, 0, 'glass', 'glass', N); L.set(dx, H + 2, 1, None)
    L.set(dx - 1, H + 2, 0, P['stone']); L.set(dx + 1, H + 2, 0, P['stone'])
    L.set(dx - 1, H + 3, 0, P['roof'], 'stairs', E); L.set(dx + 1, H + 3, 0, P['roof'], 'stairs', W); L.set(dx, H + 3, 0, P['roof'], 'slab')
    for y in range(H + 2, H + D // 2 + 3): L.set(0, y, D // 2, P['brick'])
    L.set(0, H + D // 2 + 3, D // 2, P['plinth'], 'slab')
    furnish_house(L, W, D, 1, 4, rng, P)
    room(L, 'bedroom', 1, W - 3, 2, D - 3, 4, rng, P)
    # front garden
    for x in range(W):
        for z in range(-garden, 0):
            L.set(x, -1, z, 'grass_block'); L.set(x, 0, z, None)
        L.set(x, 0, -garden, 'azalea_leaves' if x != 1 else None, 'leaves')
    L.set(1, -1, -1, 'dirt_path'); L.set(1, -1, -2, 'dirt_path')
    L.set(1, 0, -garden, 'oak_planks', 'fencel', N)
    for x in range(2, W - 1):
        L.set(x, 0, -1, rng.choice(['red_tulip', 'orange_tulip', 'pink_tulip', 'white_tulip', 'poppy', 'cornflower']), 'cross')
    L.set(W - 2, 0, -2, 'oak_planks', 'chair', N) if W > 4 else None
    return H


def villa(Wd, x0, z0, rng):
    """Detached villa: two floors and a hipped roof, a porch on posts, a bay window, a garden with hedges, beds, a path and trees."""
    P = v2.palette(rng)
    P['brick'] = rng.choice(['bricks', 'white_terracotta'])
    L = Local(Wd, x0 + 4, 1, z0 + 6, 0)
    Wv, Dv, H = 11, 10, 8
    v2.shell(L, Wv, Dv, H, P)
    door(L, 5, P, rng)
    for x in (1, 2, 8, 9): window(L, x, 1, 1, 2, P, rng, shutters=True)
    for x in (1, 2, 5, 8, 9): window(L, x, 5, 1, 2, P, rng, box=True)
    for y in (3, 7):
        for x in range(Wv): L.set(x, y, 0, P['stone'])
    for k in range(-1, Wv // 2 + 1):
        y = H + k + 1
        for i in range(k, Wv - k):
            for (x, z, f) in ((i, k, S), (i, Dv - 1 - k, N)):
                if L.get(x, y, z) is None or k == -1: L.set(x, y, z, P['roof'], 'stairs', f)
        for i in range(k, Dv - k):
            for (x, z, f) in ((k, i, E), (Wv - 1 - k, i, W)):
                if L.get(x, y, z) is None or k == -1: L.set(x, y, z, P['roof'], 'stairs', f)
    close_eaves(L, Wv, Dv, H, H, P['brick'])
    # porch
    for x in range(3, 8):
        L.set(x, 0, -1, P['plinth'], 'slab'); L.set(x, 0, -2, P['plinth'], 'slab')
        L.set(x, 3, -2, P['roof'], 'stairs', S); L.set(x, 3, -1, P['roof'], 'stairs', S)
    for x in (3, 7):
        for y in range(1, 3): L.set(x, y, -2, P['stone'], 'wallpost')
    furnish_house(L, Wv, Dv, 2, 4, rng, P)
    # garden
    for x in range(x0, x0 + 19):
        for z in range(z0, z0 + 22):
            if Wd.get(x, 1, z) is None and Wd.get(x, 0, z) is None or True:
                if not (x0 + 4 <= x < x0 + 15 and z0 + 6 <= z < z0 + 16):
                    Wd.set(x, -1, z, 'grass_block')
            edge = x in (x0, x0 + 18) or z in (z0, z0 + 21)
            if edge and not (x0 + 8 <= x <= x0 + 10 and z == z0):
                Wd.set(x, 0, z, 'oak_leaves', 'leaves')
    for z in range(z0, z0 + 4): Wd.set(x0 + 9, -1, z, 'dirt_path')
    for x in range(x0 + 2, x0 + 7):
        Wd.set(x, -1, z0 + 2, 'farmland' if False else 'grass_block'); Wd.set(x, 0, z0 + 2, rng.choice(['red_tulip', 'pink_tulip', 'allium', 'azure_bluet']), 'cross')
    v2.tree(Wd, x0 + 15, 0, z0 + 3, rng, grate=False)
    v2.tree(Wd, x0 + 3, 0, z0 + 18, rng, grate=False)


def town_hall(L, rng):
    """Town hall: rusticated stone ground floor, brick above with stone pilasters, a central clock tower with a copper spire,
    steps and a columned entrance, flags; a council hall with chandeliers inside."""
    P = {'brick': 'bricks', 'stone': 'calcite', 'plinth': 'stone_bricks', 'roof': 'deepslate_tiles', 'door': 'dark_oak_door', 'shutter': None, 'flowers': False}
    W, D, FH, F = 23, 15, 5, 3
    H = FH * F
    v2.shell(L, W, D, H, P)
    for x in range(W):
        for y in range(0, FH): L.set(x, y, 0, 'stone_bricks' if (y + x) % 3 else 'polished_andesite')
    for f in range(F):
        base = FH * f
        for x in range(1, W - 1, 2):
            if f == 0 and abs(x - W // 2) <= 2: continue
            window(L, x, base + 1, 1, 3, P, rng, arch='arch')
        if f > 0:
            for x in range(0, W, 4):
                for y in range(base, base + FH): L.set(x, y, -1, 'calcite', 'wallpost')
    for x in range(W // 2 - 1, W // 2 + 2):
        L.set(x, 0, 0, None); L.set(x, 1, 0, None); L.set(x, 2, 0, None)
        L.set(x, 0, 1, 'dark_oak_door_lower' if x != W // 2 else 'dark_oak_door_lower', 'door', N); L.set(x, 1, 1, 'dark_oak_door_upper', 'door', N)
        L.set(x, 2, 1, 'glass', 'glass', N)
    for x in range(W // 2 - 3, W // 2 + 4):
        L.set(x, 0, -1, 'stone_bricks', 'slab'); L.set(x, -1, -2, 'stone_bricks'); L.set(x, 0, -2, None)
    for x in (W // 2 - 3, W // 2 + 3):
        for y in range(0, 4): L.set(x, y, -2, 'quartz_pillar')
    for x in range(W // 2 - 3, W // 2 + 4):
        L.set(x, 4, -2, 'calcite', 'slab'); L.set(x, 4, -1, 'calcite')
        L.set(x, 5, -2, 'iron_bars', 'pane', N)
    for x in range(W):
        L.set(x, H, -1, 'calcite', 'stairstop', S); L.set(x, H, 0, 'calcite'); L.set(x, H + 1, -1, 'calcite', 'slab')
    for k in range(D // 2 + 1):
        y = H + 1 + k
        for x in range(-1 + k, W + 1 - k):
            L.set(x, y, k, P['roof'], 'stairs', S); L.set(x, y, D - 1 - k, P['roof'], 'stairs', N)
    close_eaves(L, W, D, H, H, P['brick'])
    for x in range(1, W - 1):              # attic floor: the clock tower stands on it
        for z in range(1, D - 1):
            if L.get(x, H, z) is None: L.set(x, H, z, 'spruce_planks')
    # tower
    tx, tz, T = W // 2 - 2, 3, 5
    for y in range(H, H + 18):
        for x in range(tx, tx + T):
            for z in range(tz, tz + T):
                if x in (tx, tx + T - 1) or z in (tz, tz + T - 1):
                    L.set(x, y, z, 'calcite' if (x in (tx, tx + T - 1) and z in (tz, tz + T - 1)) or y % 6 == 5 else 'bricks')
    for y in range(H + 12, H + 16):
        for i in range(1, T - 1):
            L.set(tx + i, y, tz, 'iron_bars', 'pane', N); L.set(tx, y, tz + i, 'iron_bars', 'pane', W)
            L.set(tx + T - 1, y, tz + i, 'iron_bars', 'pane', E); L.set(tx + i, y, tz + T - 1, 'iron_bars', 'pane', S)
    L.set(tx + 2, H + 8, tz - 1, 'white_concrete', 'plate', S); L.set(tx + 2, H + 8, tz - 2, 'black_concrete', 'button', S)
    for k, r in enumerate([3, 2, 2, 1, 1, 0, 0, 0]):
        y = H + 18 + k
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                L.set(tx + 2 + dx, y, tz + 2 + dz, 'oxidized_cut_copper', 'stairs' if k == 0 and max(abs(dx), abs(dz)) == r else 'cube',
                      (N if dz == -r else S if dz == r else W if dx == -r else E) if k == 0 else 0)
    L.set(tx + 2, H + 26, tz + 2, 'oxidized_cut_copper', 'wallpost')
    for x in (1, W - 2):
        for y in range(H + 1, H + 6): L.set(x, y, -1, 'polished_blackstone', 'fence')
        L.set(x + (1 if x == 1 else -1), H + 5, -1, 'red_wool', 'plate', N); L.set(x + (1 if x == 1 else -1), H + 4, -1, 'white_wool', 'plate', N)
    # council hall inside
    for f in range(F):
        floor_layer(L, W, D, FH * f - 1, random.Random(5))
    for x in range(2, W - 2):
        L.set(x, 0, 6, 'red_carpet', 'carpet'); L.set(x, FH, 6, 'red_carpet', 'carpet')
    for x in range(4, W - 4, 3):
        L.set(x, FH, 9, 'dark_oak_planks', 'table'); L.set(x, FH, 10, 'dark_oak_planks', 'chair', S); L.set(x, FH, 8, 'dark_oak_planks', 'chair', N)
        L.set(x, FH * 2 - 1, 9, 'lantern', 'hanging')
    for z in range(2, D - 2, 3):
        L.set(1, 0, z, 'bookshelf'); L.set(1, 1, z, 'bookshelf'); L.set(W - 2, 0, z, 'bookshelf'); L.set(W - 2, 1, z, 'bookshelf')


def post_office(L, rng):
    """Post office / bank: a stone neo-classical front with quartz columns and a pediment, a counter hall inside, a post box."""
    W, D, H = 13, 14, 11
    P = {'brick': 'calcite', 'stone': 'quartz_block', 'plinth': 'stone_bricks', 'roof': 'deepslate_tiles', 'door': 'dark_oak_door', 'shutter': None, 'flowers': False}
    v2.shell(L, W, D, H, P)
    for x in range(1, W - 1, 2):
        if x == W // 2: continue
        window(L, x, 1, 1, 3, P, rng, arch='arch'); window(L, x, 6, 1, 3, P, rng, arch='band')
    for x in (2, 4, 8, 10):
        for y in range(0, H): L.set(x, y, -1, 'quartz_pillar')
    door(L, W // 2, P, rng)
    L.set(W // 2, 0, -1, None)
    for x in range(1, W - 1): L.set(x, 0, -1, 'stone_bricks', 'slab') if L.get(x, 0, -1) is None else None
    for x in range(W):
        L.set(x, H, -1, 'quartz_block', 'stairstop', S); L.set(x, H, 0, 'quartz_block')
    for k in range(W // 2 + 1):
        for x in range(k, W - k): L.set(x, H + 1 + k, -1, 'quartz_block', 'slab' if x in (k, W - 1 - k) else 'cube')
    for k in range(D // 2 + 1):
        for x in range(-1, W + 1): L.set(x, H + 1 + k, k, 'deepslate_tiles', 'stairs', S); L.set(x, H + 1 + k, D - 1 - k, 'deepslate_tiles', 'stairs', N)
    close_eaves(L, W, D, H, H, 'calcite')
    L.set(W // 2 + 2, 0, -2, 'red_concrete', 'wallpost'); L.set(W // 2 + 2, 1, -2, 'red_concrete')
    floor_layer(L, W, D, -1, rng); floor_layer(L, W, D, 4, rng)
    for x in range(2, W - 2): L.set(x, 0, 6, 'dark_oak_planks', 'stairstop', S)
    for x in range(2, W - 2, 2): L.set(x, 1, 6, 'iron_bars', 'pane', N)
    for x in range(2, W - 2, 3): L.set(x, 0, 10, 'barrel'); L.set(x, 3, 3, 'lantern', 'hanging')


def school(L, rng):
    W, D, FH = 21, 11, 5
    P = dict(v2.palette(rng), brick='bricks', stone='calcite')
    H = FH * 2
    v2.shell(L, W, D, H, P)
    for f in range(2):
        for x in range(1, W - 1):
            if x % 3: window(L, x, FH * f + 1, 1, 3, P, rng, arch='band')
    door(L, W // 2, P, rng)
    for k in range(-1, D // 2 + 1):
        for x in range(-1 + max(k, 0), W + 1 - max(k, 0)):
            L.set(x, H + 1 + k, k, P['roof'], 'stairs', S); L.set(x, H + 1 + k, D - 1 - k, P['roof'], 'stairs', N)
    close_eaves(L, W, D, H, H, P['brick'])
    bx = W // 2
    for y in range(H + D // 2 + 1, H + D // 2 + 4): L.set(bx, y, D // 2, 'white_concrete', 'wallpost')
    L.set(bx, H + D // 2 + 2, D // 2, 'bell', 'lantern')
    L.set(bx, H + D // 2 + 4, D // 2, 'oxidized_cut_copper')
    floor_layer(L, W, D, -1, rng); floor_layer(L, W, D, FH - 1, rng)
    for f in range(2):
        y = FH * f
        for x in range(2, W - 3, 2):
            for z in (3, 5, 7):
                L.set(x, y, z, 'oak_planks', 'table'); L.set(x, y, z + 1, 'oak_planks', 'chair', S)
        for x in range(3, W - 3, 4): L.set(x, y + 3, 5, 'lantern', 'hanging')
        L.set(1, y, D - 2, 'black_concrete') ; L.set(1, y + 1, D - 2, 'black_concrete')


def factory(Wd, x0, z0, rng):
    """Factory hall with a sawtooth roof (glazing facing north), arched windows, a tall chimney with stone bands, a yard with
    crates and barrels and a rail siding."""
    L = Local(Wd, x0, 1, z0, 0)
    W, D, H = 24, 22, 7
    P = dict(v2.palette(rng), brick='bricks', stone='smooth_stone')
    v2.shell(L, W, D, H, P)
    for x in range(1, W - 1):
        if x % 3: window(L, x, 1, 1, 4, P, rng, arch='arch', sill=False)
    for x in range(10, 14):
        for y in range(0, 5): L.set(x, y, 0, None)
        for y in range(0, 5): L.set(x, y, 1, 'spruce_trapdoor', 'plate', N)
    for k in range(0, D, 6):
        for s in range(6):
            y = H + s
            for x in range(W):
                if k + s < D: L.set(x, y, k + s, P['roof'], 'stairs', S)
                if s == 5 and k + 6 <= D:
                    for yy in range(H, H + 6): L.set(x, yy, k + 6 - 1 + 0, 'create:framed_glass' if 0 < x < W - 1 else P['brick'], 'glass' if 0 < x < W - 1 else 'cube', N)
    for y in range(-1, 34):
        for dx in range(3):
            for dz in range(3):
                if dx in (0, 2) or dz in (0, 2) or y < 0:
                    L.set(W + 2 + dx, y, D - 5 + dz, 'stone_bricks' if y % 8 == 7 or y < 2 else 'bricks')
    L.set(W + 3, 34, D - 4, None)
    floor_layer(L, W, D, -1, rng)
    # Create machinery: a press line under its line shaft, a conveyor belt to the loading door, mixers over basins,
    # a steam boiler (fluid tank over blaze burners) with engines turning a large cogwheel, a travelling girder crane
    import city_mods as M
    wx, wy, wz = x0, 1, z0                  # world origin of the local frame (no rotation)
    M.press_line(Wd, wx + 3, wy, wz + 5, E, 9, rng)
    M.shaft_line(Wd, wx + 1, wy + 3, wz + 5, E, 2, cog_at=(0,))
    M.shaft_line(Wd, wx + 12, wy + 3, wz + 5, E, 4, cog_at=(1,))
    M.belt(Wd, wx + 11, wy, wz + 13, N, 12, rng, items=('barrel', 'spruce_planks', 'hay_block', None))
    M.belt(Wd, wx + 2, wy, wz + 9, E, 9, rng)
    for x in (3, 7):
        M.mixer_station(Wd, wx + x, wy, wz + 16)
    M.shaft_line(Wd, wx + 2, wy + 4, wz + 16, E, 7, cog_at=(1, 5))
    M.boiler(Wd, wx + W - 6, wy, wz + D - 6, 3, 3, engine_side=M.W)
    M.gantry_crane(Wd, wx + 1, wx + W - 2, wy + H - 1, wz + 11, rng, hooks=2)
    for x in range(3, W - 3, 6):
        for z in (3, 19): L.set(x, H - 1, z, 'lantern', 'hanging')
    for x in range(-4, W + 6):
        for z in range(-8, -1):
            Wd.set(x0 + x, 0, z0 + z, 'gravel'.replace('gravel', 'gravel'), 'slab') if False else Wd.set(x0 + x, -1, z0 + z, 'gravel')
    for k in range(8):
        Wd.set(x0 + 2 + k * 2, 0, z0 - 4, rng.choice(['barrel', 'spruce_planks', 'barrel', 'hay_block']))
        if k % 2: Wd.set(x0 + 2 + k * 2, 1, z0 - 4, 'barrel')
    for x in range(-4, W + 6): Wd.set(x0 + x, 0, z0 - 7, 'rail', 'rail', E)


def fire_station(L, rng):
    W, D, H = 12, 14, 9
    P = dict(v2.palette(rng), brick='bricks', stone='calcite')
    v2.shell(L, W, D, H, P)
    for x0 in (1, 6):
        for x in range(x0, x0 + 4):
            for y in range(0, 4): L.set(x, y, 0, None); L.set(x, y, 1, 'crimson_trapdoor', 'plate', N)
        L.set(x0 + 1, 4, 0, 'calcite'); L.set(x0 + 2, 4, 0, 'calcite')
    for x in range(1, W - 1, 2): window(L, x, 5, 1, 2, P, rng)
    for x in range(W):
        L.set(x, H, -1, 'calcite', 'stairstop', S); L.set(x, H, 0, 'calcite')
    for k in range(D // 2 + 1):
        for x in range(-1, W + 1): L.set(x, H + 1 + k, k, P['roof'], 'stairs', S); L.set(x, H + 1 + k, D - 1 - k, P['roof'], 'stairs', N)
    close_eaves(L, W, D, H, H, 'bricks')
    for y in range(0, H + 12):
        for x in range(W, W + 3):
            for z in range(D - 4, D - 1):
                if x in (W, W + 2) or z in (D - 4, D - 2): L.set(x, y, z, 'bricks' if y % 5 else 'calcite')
    for k, r in enumerate([1, 1, 0]):
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1): L.set(W + 1 + dx, H + 12 + k, D - 3 + dz, P['roof'])
    floor_layer(L, W, D, -1, rng)
    L.set(3, 0, 6, 'red_concrete'); L.set(3, 0, 7, 'red_concrete'); L.set(3, 0, 8, 'red_concrete'); L.set(3, 1, 7, 'red_concrete', 'slab')
    L.set(8, 0, 6, 'red_concrete'); L.set(8, 0, 7, 'red_concrete'); L.set(8, 0, 8, 'red_concrete'); L.set(8, 1, 7, 'red_concrete', 'slab')


# ---- park, market, street furniture

def park(Wd, x0, z0, x1, z1, rng):
    """A park: hedge border with gates, gravel paths crossing at a bandstand, lawns, tulip beds, trees, a pond with lily pads and
    reeds, a statue, benches, lamps."""
    cx, cz = (x0 + x1) // 2, (z0 + z1) // 2
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            Wd.set(x, -1, z, 'grass_block'); Wd.set(x, 0, z, None)
            edge = x in (x0, x1) or z in (z0, z1)
            if edge and abs(x - cx) > 1 and abs(z - cz) > 1: Wd.set(x, 0, z, 'oak_leaves', 'leaves')
            if abs(x - cx) <= 1 or abs(z - cz) <= 1: Wd.set(x, -1, z, 'gravel')
            d = math.hypot(x - cx, z - cz)
            if 6 <= d <= 7.5: Wd.set(x, -1, z, 'gravel')
    # bandstand: octagonal stone base, a plank floor, eight white posts with railings between them, a tiered copper roof
    # built from stairs over full blocks (no half-block gaps), a finial on the top block
    def oct_d(x, z): return max(abs(x - cx), abs(z - cz), (abs(x - cx) + abs(z - cz)) * 0.72)
    for x in range(cx - 6, cx + 7):
        for z in range(cz - 6, cz + 7):
            d = oct_d(x, z)
            if d <= 4.3:
                Wd.set(x, 0, z, 'stone_bricks'); Wd.set(x, 1, z, 'spruce_planks')
                if d > 3.4:
                    dx, dz = x - cx, z - cz
                    post = (abs(dx) == 4 and abs(dz) in (0, 2)) or (abs(dz) == 4 and abs(dx) in (0, 2)) or (abs(dx) == 3 and abs(dz) == 3)
                    post = (abs(dx) >= 3 and abs(dz) >= 3) or (dx == 0 or dz == 0) and max(abs(dx), abs(dz)) >= 4
                    if post:
                        for y in range(2, 5): Wd.set(x, y, z, 'white_concrete', 'wallpost')
                    elif not (dz == 4 and abs(dx) <= 1):           # the entrance on the south side
                        Wd.set(x, 2, z, 'white_concrete', 'fencel', E if abs(dx) > abs(dz) else N)
            out = E if abs(x - cx) >= abs(z - cz) and x > cx else W if abs(x - cx) >= abs(z - cz) else S if z > cz else N
            if d <= 5.1:
                if d > 4.3: Wd.set(x, 5, z, 'oxidized_cut_copper', 'stairs', (out + 2) % 4)
                else: Wd.set(x, 5, z, 'oxidized_cut_copper')
            if d <= 3.6:
                Wd.set(x, 6, z, 'oxidized_cut_copper', 'stairs', (out + 2) % 4) if d > 2.4 else Wd.set(x, 6, z, 'oxidized_cut_copper')
            if d <= 2.0:
                Wd.set(x, 7, z, 'oxidized_cut_copper', 'stairs', (out + 2) % 4) if d > 0.6 else Wd.set(x, 7, z, 'oxidized_cut_copper')
    for k in range(3): Wd.set(cx, 4 - k, cz, 'lantern', 'hanging') if k == 0 else None
    Wd.set(cx, 8, cz, 'oxidized_cut_copper', 'wallpost')
    Wd.set(cx - 1, 2, cz, 'oak_planks', 'chair', E); Wd.set(cx + 1, 2, cz, 'oak_planks', 'chair', W); Wd.set(cx, 2, cz - 1, 'note_block')
    for k in range(-1, 2): Wd.set(cx + k, 1, cz + 5, 'stone_bricks', 'stairs', N); Wd.set(cx + k, 0, cz + 5, 'stone_bricks')
    # pond with lily pads and reeds in one quarter
    px, pz = x0 + (x1 - x0) // 4, z1 - (z1 - z0) // 4
    for x in range(px - 6, px + 7):
        for z in range(pz - 4, pz + 5):
            d = math.hypot((x - px) / 6.5, (z - pz) / 4.5)
            if d <= 1:
                Wd.set(x, -1, z, 'water'); Wd.set(x, -2, z, 'water'); Wd.set(x, -3, z, 'dirt'); Wd.set(x, 0, z, None)
                if rng.random() < 0.12: Wd.set(x, 0, z, 'lily_pad', 'lily')
            elif d <= 1.18:
                Wd.set(x, -1, z, 'grass_block')
                if rng.random() < 0.35: Wd.set(x, 0, z, 'sugar_cane', 'cross'); Wd.set(x, 1, z, 'sugar_cane', 'cross') if rng.random() < .5 else None
    # tulip beds and trees in the other quarters, statue, benches, lamps
    for qx, qz in ((1, -1), (-1, -1), (1, 1)):
        bx, bz = cx + qx * (x1 - x0) // 4, cz + qz * (z1 - z0) // 4
        colours = rng.sample(['red_tulip', 'orange_tulip', 'pink_tulip', 'white_tulip', 'allium', 'cornflower'], 3)
        for x in range(bx - 4, bx + 5):
            for z in range(bz - 1, bz + 2):
                Wd.set(x, 0, z, colours[(x - bx + 4) // 3], 'cross')
        v2.tree(Wd, bx - 6 * qx, 0, bz + 3 * qz, rng, grate=False)
        v2.tree(Wd, bx + 5 * qx, 0, bz - 4 * qz, rng, grate=False)
    sx, sz = cx + 9, cz
    Wd.set(sx, 0, sz, 'stone_bricks'); Wd.set(sx, 1, sz, 'chiseled_stone_bricks'); Wd.set(sx, 2, sz, 'stone_bricks')
    Wd.set(sx, 3, sz, 'oxidized_copper', 'wallpost'); Wd.set(sx, 4, sz, 'oxidized_copper', 'wallpost'); Wd.set(sx, 5, sz, 'oxidized_copper')
    for (bx, bz, f) in ((cx - 3, z0 + 3, S), (cx + 3, z0 + 3, S), (x0 + 3, cz - 3, E), (x1 - 3, cz + 3, W), (cx + 3, z1 - 3, N)):
        Wd.set(bx, 0, bz, 'dark_oak_planks', 'chair', f); Wd.set(bx + (1 if f in (N, S) else 0), 0, bz + (1 if f in (E, W) else 0), 'dark_oak_planks', 'chair', f)
    for (lx, lz) in ((cx - 2, z0 + 6), (cx + 2, z1 - 6), (x0 + 6, cz + 2), (x1 - 6, cz - 2)):
        v2.lamp(Wd, lx, 0, lz, N)


def market(Wd, x0, z0, n, rng):
    """Market stalls on a square: posts, a striped canopy, a counter of barrels and slabs, goods."""
    goods = ['pumpkin', 'melon', 'hay_block', 'cake', 'pot_red', 'barrel', 'pot_azalea']
    for k in range(n):
        sx = x0 + k * 5
        a, b = rng.choice([('red_wool', 'white_wool'), ('blue_wool', 'white_wool'), ('yellow_wool', 'white_wool'), ('lime_wool', 'white_wool')])
        for x in (sx, sx + 3):
            for z in (z0, z0 + 2):
                for y in range(0, 3): Wd.set(x, y, z, 'spruce_planks', 'fence')
        for x in range(sx, sx + 4):
            for z in range(z0, z0 + 3): Wd.set(x, 3, z, a if (x - sx) % 2 == 0 else b, 'carpet')
            Wd.set(x, 0, z0, 'spruce_planks', 'stairstop', N) if x not in (sx, sx + 3) else None
        for x in (sx + 1, sx + 2):
            g = rng.choice(goods)
            Wd.set(x, 1, z0, g, 'pot' if g.startswith('pot') else 'cake' if g == 'cake' else 'cube')
            Wd.set(x, 0, z0 + 2, 'barrel') if rng.random() < .5 else None


def ad_column(Wd, x, z):
    for y in range(0, 4): Wd.set(x, y, z, 'white_terracotta' if y % 2 else 'poster')
    Wd.set(x, 4, z, 'dark_oak_planks', 'slab'); Wd.set(x, 5, z, 'oxidized_copper', 'wallpost')


def bike_rack(Wd, x, z, n, f, rng):
    for k in range(n):
        if rng.random() < 0.8: Wd.set(x + k, 0, z, 'bike', 'bike', f)


def cafe_terrace(Wd, x0, z0, n, f, rng):
    for k in range(n):
        x = x0 + k * 3
        Wd.set(x, 0, z0, 'dark_oak_planks', 'table')
        Wd.set(x - 1, 0, z0, 'dark_oak_planks', 'chair', E); Wd.set(x + 1, 0, z0, 'dark_oak_planks', 'chair', W)
        Wd.set(x, 1, z0, 'pot_red', 'pot') if rng.random() < .5 else None
        c = rng.choice(['crimson_trapdoor', 'warped_trapdoor', 'birch_trapdoor'])
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                Wd.set(x + dx, 3, z0 + dz, c, 'trapdoor_top', N)
        Wd.set(x, 1, z0, 'spruce_planks', 'fence') if Wd.get(x, 1, z0) is None else None
        Wd.set(x, 2, z0, 'spruce_planks', 'fence')


# ---- the brush v3

def frontage(Wd, rng, xa, xb, z_face, facing, depth, floors, kind, bombed, yard_depth, y0=1, shops=0.35):
    x = xa
    built = []
    while x <= xb:
        w = rng.choice([5, 6, 6, 7, 7, 8]) if kind != 'apartment' else rng.choice([13, 16])
        if x + w - 1 > xb:
            w = xb - x + 1
            if w < 5: break
        P = v2.palette(rng, kind)
        L = Local(Wd, x, y0, z_face, 0) if facing == N else Local(Wd, x + w - 1, y0, z_face, 2)
        f = max(2, floors + rng.choice([-1, 0, 0, 0, 1]))
        if bombed and rng.random() < bombed:
            v2.ruin(L, w, depth, f, rng, P)
        elif kind == 'apartment' and w >= 12:
            v2.apartment(L, w, depth, max(3, f), rng, P)
            furnish_house(L, w, depth, 1, 4, rng, P, shop=rng.choice(['grocer', 'books', 'tailor', 'cafe']))
        elif kind == 'cottage':
            cottage(L, w, depth, rng, P)
        else:
            shop = rng.choice(['bakery', 'grocer', 'cafe', 'books', 'tailor']) if rng.random() < shops and w >= 6 else None
            row_house(L, w, depth, f, rng, P, shop=shop, yard_depth=yard_depth)
        built.append((x, w))
        x += w
    return built


def alley(Wd, x0, z0, x1, z1, rng):
    """A narrow brick alley (steeg) with a lamp on a bracket and crates by the doors."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            Wd.set(x, -1, z, 'bricks' if (x + z) % 3 else 'stone_bricks_road')
            for y in range(0, 14): Wd.set(x, y, z, None)
    for z in range(z0 + 2, z1, 7):
        Wd.set(x0, 3, z, 'lantern', 'hanging'); Wd.set(x0, 4, z, 'polished_blackstone', 'fence')
        Wd.set(x1, 0, z + 2, rng.choice(['barrel', 'spruce_planks', 'composter']))


def back_path(Wd, x0, x1, z, rng):
    for x in range(x0, x1 + 1):
        Wd.set(x, -1, z, 'coarse_dirt' if rng.random() < .5 else 'gravel'); Wd.set(x, -1, z + 1, 'gravel' if rng.random() < .6 else 'coarse_dirt')
        for y in range(0, 6):
            Wd.set(x, y, z, None); Wd.set(x, y, z + 1, None)


def brush(Wd, X0, Z0, X1, Z1, seed, bombed=0.0):
    """A quarter in the drawn rectangle. North: church square with a market, town hall and post office on the main street.
    Middle: closed blocks of narrow houses with back yards and a shared back path, cut by an alley, a cafe with a terrace on the
    corner. South-west: a park. South: workers' cottages with front gardens and a school; the canal with quays, warehouses, boats
    and a bascule bridge on the south edge."""
    rng = random.Random(seed)
    v2.ground(Wd, X0, Z0, X1, Z1)
    mz = Z0 + 44                     # main street (the campaign road)
    cx = X0 + 70                     # cross street
    sz = Z0 + 88                     # south street (cottages)
    canal_z = Z1 - 11
    v2.road_x(Wd, X0, X1, mz, 4, 2, rng, tram=True)
    v2.road_z(Wd, Z0, canal_z - 5, cx, 3, 2, rng)
    v2.road_x(Wd, X0 + 40, X1, sz, 2, 2, rng)
    v2.road_x(Wd, X0, X1, canal_z - 3, 1, 1, rng)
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
            else: Wd.set(x, 1, zz, 'chain', 'chainx', E)
    v2.ground(Wd, X0, canal_z + 8, X1, Z1)
    for k, bx in enumerate(range(X0 + 6, X1 - 10, 21)):
        if abs(bx - cx) > 9: v2.boat(Wd, bx, -2, canal_z + 1 + (k % 2) * 3, rng.randint(5, 8), rng)
    for x in range(cx - 3, cx + 4):
        for z in range(canal_z - 1, canal_z + 8):
            Wd.set(x, 0, z, 'spruce_planks' if x not in (cx - 3, cx + 3) else 'white_concrete', 'slab' if x not in (cx - 3, cx + 3) else 'cube')
            if x in (cx - 3, cx + 3): Wd.set(x, 1, z, 'white_concrete', 'fence')
    for x in (cx - 3, cx + 3):
        for y in range(1, 9): Wd.set(x, y, canal_z - 2, 'white_concrete', 'wallpost')
    for x in range(cx - 3, cx + 4):
        Wd.set(x, 9, canal_z - 2, 'white_concrete'); Wd.set(x, 9, canal_z - 3, 'black_concrete')
    # warehouses on the quay, east of the bridge
    x = cx + 6
    while x + 9 < X1 - 1:
        w = rng.choice([9, 10, 11])
        L = Local(Wd, x + w - 1, 1, canal_z - 5, 2)
        if bombed and rng.random() < bombed: v2.ruin(L, w, 12, 4, rng, v2.palette(rng))
        else: v2.warehouse(L, w, 12, rng, v2.palette(rng), F=rng.choice([4, 5, 6]))
        x += w + 1
    # north of the main street: church square + market (west), town hall and post office (east)
    for x in range(X0 + 2, cx - 6):
        for z in range(Z0 + 2, mz - 7):
            Wd.set(x, -1, z, 'polished_andesite' if (x // 2 + z // 2) % 2 else 'stone_bricks_road'); Wd.set(x, 0, z, None)
    v2.church(Local(Wd, X0 + 40, 1, Z0 + 5, 1), rng)
    market(Wd, X0 + 6, mz - 15, 4, rng)
    for k in range(3): v2.tree(Wd, X0 + 8 + k * 9, 0, mz - 9, rng)
    ad_column(Wd, cx - 7, mz - 7)
    town_hall(Local(Wd, cx + 6, 1, mz - 22, 0), rng) if False else town_hall(Local(Wd, cx + 28, 1, mz - 7, 2), rng)
    post_office(Local(Wd, X1 - 2, 1, mz - 7, 2), rng)
    # south of the main street: houses with yards backing onto a shared back path, an alley, a cafe on the corner
    bp = mz + 7 + 12 + 8                      # back path z
    west = frontage(Wd, rng, X0 + 2, cx - 6, mz + 7, N, 12, 3, 'house', bombed, 8)
    alley(Wd, X0 + 30, mz + 7, X0 + 32, bp, rng)
    back_path(Wd, X0 + 2, cx - 6, bp, rng)
    east = frontage(Wd, rng, cx + 5, X1 - 2, mz + 7, N, 12, 4, 'house', bombed, 8, shops=0.6)
    back_path(Wd, cx + 5, X1 - 2, bp, rng)
    cafe_terrace(Wd, cx + 7, mz + 5, 3, N, rng)
    bike_rack(Wd, cx + 17, mz + 5, 5, E, rng)
    # park south-west, cottages along the south street (both sides), school at the end
    park(Wd, X0 + 2, bp + 3, X0 + 38, canal_z - 6, rng)
    frontage(Wd, rng, X0 + 42, cx - 6, sz - 7, S, 8, 2, 'cottage', bombed, 0)
    frontage(Wd, rng, cx + 5, X1 - 24, sz - 7, S, 8, 2, 'cottage', bombed, 0)
    school(Local(Wd, X1 - 2, 1, sz - 7, 2), rng)
    frontage(Wd, rng, X0 + 42, cx - 6, sz + 6, N, 8, 2, 'cottage', bombed, 0)
    # street furniture
    for x in range(X0 + 4, X1, 12):
        v2.lamp(Wd, x, 1, mz - 6, S); v2.lamp(Wd, x + 6, 1, mz + 6, N)
    for x in range(X0 + 2, X1, 16):
        for y in range(1, 9): Wd.set(x, y, mz, 'polished_blackstone', 'wallpost')
        for dz in (-2, -1, 1, 2): Wd.set(x, 8, mz + dz, 'polished_blackstone', 'fence')
    for x in range(X0, X1 + 1):
        for dz in (-2, 2):
            if Wd.get(x, 8, mz + dz) is None: Wd.set(x, 8, mz + dz, 'chain', 'chainx', E)
    for x in range(X0 + 44, X1 - 20, 14):
        v2.lamp(Wd, x, 1, sz - 4, S)
        v2.tree(Wd, x + 7, 1, sz + 4, rng)
    ad_column(Wd, cx + 6, mz + 6)
    Wd.set(cx - 5, 1, mz + 6, 'spruce_planks', 'fence'); Wd.set(cx - 5, 2, mz + 6, 'spruce_planks', 'fence'); Wd.set(cx - 5, 3, mz + 6, 'street_sign', 'plate', N)
    return mz, cx, canal_z, sz, bp


def export(Wd, name, note, cams=None, clip=None):
    v = v2.export(Wd, name, note, cams)
    if clip is not None: v['clip'] = clip
    return v


def main(out):
    views = []
    P = lambda s: v2.palette(random.Random(s))
    R = random.Random
    # interiors: three houses with yards, cut open
    Wd = World(); v2.ground(Wd, -4, -10, 30, 24); v2.road_x(Wd, -4, 30, -6, 2, 2, R(9))
    specs = [(6, 3, 'step', 'bakery'), (7, 3, 'bell', None), (6, 3, 'neck', 'cafe'), (7, 3, 'step', None)]
    x = 0
    for k, (w, f, st, shop) in enumerate(specs):
        row_house(Local(Wd, x, 1, 0, 0), w, 12, f, R(70 + k), P(70 + k), style=st, shop=shop, yard_depth=9)
        x += w
    cafe_terrace(Wd, 15, -2, 1, N, R(3))
    for x in range(1, 26, 9): v2.lamp(Wd, x, 1, -2, S)
    views.append(export(Wd, '室内与后院', '把楼一层层剖开看：底层是面包房 / 起居室 / 咖啡馆（柜台、烤炉、蛋糕、桌椅、书架、火炉、厨房的水槽与橱柜），楼上卧室（床、衣柜、床头柜、地毯、吊灯），阁楼堆木桶干草；楼梯贯通各层。后院有晾衣绳和衣服、棚屋、自行车、雨水桶、菜畦或郁金香、篱笆或砖墙、后门。拖动右上角滑块改变剖切高度。',
                        {'over': ((44, 30, 38), (14, 4, 10)), 'front': ((14, 8, -28), (14, 6, 4)), 'yard': ((14, 18, 44), (14, 2, 14))}, clip=5))
    # more buildings
    Wd = World(); v2.ground(Wd, -6, -12, 92, 22); v2.road_x(Wd, -6, 92, -7, 2, 2, R(8))
    town_hall(Local(Wd, 0, 1, 0, 0), R(81))
    post_office(Local(Wd, 27, 1, 0, 0), R(82))
    fire_station(Local(Wd, 44, 1, 0, 0), R(83))
    school(Local(Wd, 62, 1, 0, 0), R(84))
    views.append(export(Wd, '公共建筑', '市政厅（石砌底层、砖墙壁柱、中央钟楼与铜尖顶、柱廊大门、旗杆，内部议事厅）、邮局/银行（石英柱廊与山花、柜台大厅、红色邮筒）、消防站（两扇红色车库门、晾水带塔、消防车）、学校（长窗、钟楼、课桌椅与黑板）。',
                        {'over': ((70, 40, -50), (42, 8, 6)), 'front': ((42, 10, -70), (42, 8, 6))}))
    Wd = World(); v2.ground(Wd, -4, -6, 62, 30)
    for k in range(5): cottage(Local(Wd, k * 5, 1, 4, 0), 5, 8, R(90 + k), P(90 + k))
    villa(Wd, 30, -4, R(95))
    factory(Wd, 4, 40, R(96)) if False else None
    views.append(export(Wd, '工人住宅与别墅', '两层工人住宅（屋脊平行街道、老虎窗、烟囱、前花园的矮树篱、花和长椅）和带花园的独栋别墅（门廊、凸窗、四坡顶、树篱、花坛、小径、树）。',
                        {'over': ((60, 26, -26), (28, 4, 6))}))
    Wd = World(); v2.ground(Wd, -10, -12, 34, 26); factory(Wd, 0, 0, R(97))
    views.append(export(Wd, '工厂', '锯齿屋顶的厂房（机械动力框架玻璃朝北）、拱形窗、装卸大门、带石带的高烟囱，厂区堆木桶与货箱，铁路专用线。厂房里是机械动力的生产线：传动轴与齿轮、动力辊压机配置物台、传送带运货到装卸门、搅拌器配工作盆、蒸汽锅炉（流体储罐坐在烈焰人燃烧室上，侧面蒸汽引擎带动大齿轮）、带绳索滑轮和磁铁吊钩的行车。“工厂内部”视角把屋顶剖开。',
                        {'over': ((46, 34, -28), (12, 8, 10)), 'factory': ((34, 26, 34), (12, 1, 11))}))
    Wd = World(); park(Wd, 0, 0, 48, 40, R(98))
    views.append(export(Wd, '公园', '树篱围合的公园：十字碎石路通向八角音乐亭（铜顶、白栏杆、乐手座椅），环形小路、郁金香花坛、池塘睡莲芦苇、铜像、长椅、路灯、大树。', {'over': ((50, 34, -12), (24, 2, 20)), 'band': ((36, 10, 6), (24, 3, 20))}))
    cams = {'over': ((150, 80, 160), (70, 4, 70)), 'street': ((4, 6, 45), (60, 9, 44)), 'yard': ((50, 24, 88), (40, 3, 70)), 'park': ((10, 22, 140), (20, 2, 110))}
    Wd = World(); brush(Wd, 0, 0, 140, 150, seed=4)
    views.append(export(Wd, '笔刷生成街区', '140×150 的范围自动排版：主街（战役道路，电车轨道与架线、路灯、行道树）、十字街和南街；北侧教堂广场与集市摊位、市政厅、邮局；中间是带后院的联排屋街区（后院晾衣绳、棚屋、自行车，后巷相通），一条小巷穿过街区，街角咖啡馆露天座和自行车架；西南公园；南街两侧工人住宅与学校；南缘运河、码头仓库、小船、吊桥。可以用剖切滑块看室内。', cams))
    Wd = World(); brush(Wd, 0, 0, 140, 150, seed=4, bombed=0.5)
    views.append(export(Wd, '同一街区（轰炸后）', '同一份排版约一半建筑成了废墟：靠近前线的城市可用这一档。', cams))
    json.dump({'views': views}, open(out, 'w'), separators=(',', ':'))
    for v in views: print(v['name'], len(v['v']) // 6, 'blocks', v['size'])


if __name__ == '__main__':
    main(sys.argv[1])
