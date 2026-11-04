#!/usr/bin/env python3
"""CITY-15 interiors for tools/ai/city_kit.py (user 11-03: "建筑物内内饰缺少和单一 有些结构都有点问题 楼梯卡墙或者门后就是堵墙").

Run on each building once city_kit has built it (Lot.c, block states without the minecraft: prefix, lot frame of city_kit):

1. structure(L): every door gets through - the inner layer of a double front wall behind a street door is opened (the door stood
   in the outer layer only), furniture in a door's way goes; every staircase is climbable - a floor plank over a flight is cut
   away (stairwell), anything else in its headroom, at its top landing or at its foot makes it unusable, and such a flight is
   taken out and the floor closed over it (a staircase into the roof of a low attic);
2. furnish_all(L): the floors city_kit recorded (furnish() calls) furnished by role - shop (one of ten trades), living room and
   kitchen, bedrooms and study, store, office - from varied pieces set against the walls (beds, wardrobes, sofas, tables with
   chairs, desks, dressers, fireplaces, counters, stoves, sinks, bookcases, shelves, plants, rugs, lamps), never on a door's way,
   a stair's foot or landing, never two high in front of a window, and only where every door and stair on the floor can still
   be reached from every other (checked after each piece; a piece that would cut a way is not placed);
3. problems(L): what is still wrong (a door that does not get through, a flight that cannot be climbed, a key cell cut off) - the
   export refuses a building with any.
"""
N, E, S, WEST = 'north', 'east', 'south', 'west'
AIR = 'air'
DIRS = {N: (0, -1), S: (0, 1), E: (1, 0), WEST: (-1, 0)}
LEFT = {N: WEST, WEST: S, S: E, E: N}
OPP = {N: S, S: N, E: WEST, WEST: E}
WOOD_STAIRS = tuple(w + '_stairs' for w in ('oak', 'spruce', 'dark_oak', 'birch', 'jungle', 'mangrove', 'warped', 'crimson', 'acacia', 'cherry'))
PASS_END = ('_carpet', '_pressure_plate', 'torch', '_sign', '_banner', 'rail', '_button', 'lever', 'ladder', 'vine', 'tripwire', '_door')
FLOWERS = ('dandelion', 'poppy', 'orchid', 'allium', 'azure_bluet', 'tulip', 'oxeye_daisy', 'cornflower', 'lily_of_the_valley', 'grass', 'fern')
FURN = {'barrel', 'bookshelf', 'chiseled_bookshelf', 'smoker', 'furnace', 'blast_furnace', 'cauldron', 'water_cauldron', 'crafting_table', 'loom',
        'composter', 'hay_block', 'chest', 'trapped_chest', 'lectern', 'brewing_stand', 'anvil', 'grindstone', 'stonecutter', 'smithing_table',
        'fletching_table', 'cartography_table', 'flower_pot', 'cake', 'note_block', 'jukebox', 'campfire', 'candle', 'pumpkin', 'melon',
        'carved_pumpkin', 'decorated_pot', 'white_wool', 'brown_wool', 'light_gray_wool', 'red_wool', 'yellow_wool', 'light_blue_wool', 'green_wool'}


def base(s):
    return s.split('[', 1)[0] if s else ''


def prop(s, k):
    if not s or '[' not in s:
        return ''
    for kv in s[s.index('[') + 1:-1].split(','):
        a, _, b = kv.partition('=')
        if a == k:
            return b
    return ''


def passable(s):
    """Feet or head can be in it: air, nothing (outside the lot), carpets, plates, torches, signs, doors, open trapdoors, plants."""
    if s is None or s == AIR:
        return True
    b = base(s)
    if b.endswith(PASS_END) and not b.endswith('_trapdoor'):
        return True
    if b.endswith('_trapdoor'):
        return 'open=true' in s
    if b == 'lantern' and 'hanging=true' in s:
        return True
    return any(b.endswith(f) for f in FLOWERS) and not b.startswith('potted_')


def furniture(s):
    b = base(s)
    return b in FURN or b.endswith('_bed') or b.startswith('potted_')


def solid(s):
    return s is not None and s != AIR and not passable(s)


def step(s):
    """A half step a player walks onto: a bottom slab or a bottom stair."""
    return s is not None and (('_slab[' in s and 'type=bottom' in s) or ('_stairs[' in s and 'half=bottom' in s))


def off(p, f, n=1):
    dx, dz = DIRS[f]
    return (p[0] + dx * n, p[1], p[2] + dz * n)


def up(p, n=1):
    return (p[0], p[1] + n, p[2])


# ------------------------------------------------------------------------------------------------------------ structure
def doors(L):
    return sorted((k, prop(s, 'facing')) for k, s in L.c.items() if '_door[' in s and 'half=lower' in s and '_trapdoor' not in s)


def remove(L, p):
    """Takes a piece of furniture out (a bed with its other half)."""
    s = L.c.get(p)
    if s and base(s).endswith('_bed'):
        f = prop(s, 'facing')
        other = off(p, f if prop(s, 'part') == 'foot' else OPP[f])
        if base(L.c.get(other, '')).endswith('_bed'):
            L.c[other] = AIR
    L.c[p] = AIR


def through(L, p, f):
    """Door p (lower half) facing f: the cells on both sides, feet and head, can be stood in."""
    for side in (f, OPP[f]):
        a = off(p, side)
        if not ((passable(L.c.get(a)) or step(L.c.get(a))) and passable(L.c.get(up(a)))):
            return False
    return True


def open_doors(L, log):
    for p, f in doors(L):
        for side in (f, OPP[f]):
            a = off(p, side)
            for c in (a, up(a)):
                s = L.c.get(c)
                if passable(s) or (c == a and step(s)):
                    continue
                if furniture(s):
                    remove(L, c)
                    log['furniture out of a doorway'] = log.get('furniture out of a doorway', 0) + 1
                    continue
                beyond = L.c.get(off(a, side))
                if beyond is not None and (passable(beyond) or step(beyond)) and solid(L.c.get((a[0], a[1] - 1, a[2]))):
                    L.c[c] = AIR                       # the inner layer of a thick wall behind the door
                    log['wall opened behind a door'] = log.get('wall opened behind a door', 0) + 1


def flights(L):
    """Staircases: two or more bottom wooden stairs of one facing, each a step up in its direction, with something over them."""
    st = {k: prop(s, 'facing') for k, s in L.c.items() if base(s) in WOOD_STAIRS and 'half=bottom' in s}
    out = []
    for p, f in st.items():
        if f not in DIRS:
            continue
        prev = up(off(p, OPP[f]), -1)
        if st.get(prev) == f:
            continue
        fl = [p]
        while st.get(up(off(fl[-1], f))) == f:
            fl.append(up(off(fl[-1], f)))
        if len(fl) < 2:
            continue
        if not any(solid(L.c.get(up(p, k))) for k in range(3, 13)):
            continue                                   # a roof, an outside step: nothing over it
        out.append((fl, f))
    return sorted(out)


def feet(L, fl, f):
    """Cells a flight is walked onto from: in front of its first stair or beside it, with room for a player and a floor."""
    p0 = fl[0]
    return [a for a in (off(p0, OPP[f]), off(p0, LEFT[f]), off(p0, OPP[LEFT[f]]))
            if (passable(L.c.get(a)) or step(L.c.get(a))) and passable(L.c.get(up(a))) and solid(L.c.get(up(a, -1)))]


def landing(fl, f):
    return up(off(fl[-1], f))


def climbable(L, fl, f):
    for p in fl:
        for k in (1, 2):
            c = up(p, k)
            if c not in fl and not passable(L.c.get(c)):
                return False
    lc = landing(fl, f)
    if not (passable(L.c.get(lc)) and passable(L.c.get(up(lc))) and solid(L.c.get(up(lc, -1)))):
        return False
    return bool(feet(L, fl, f))


def fix_flights(L, log):
    tops = {}                                          # CITY-18: the highest solid block of each column, to tell a roof from a floor
    for (x, y, z), s in L.c.items():
        if solid(s) and y > tops.get((x, z), -999):
            tops[(x, z)] = y

    def sky(c):
        return c[1] > tops.get((c[0], c[2]), -999)
    for fl, f in flights(L):
        cells = set(fl)
        for p in fl:                                   # stairwell: cut the floor over the flight, clear furniture
            for k in (1, 2):
                c = up(p, k)
                s = L.c.get(c)
                if c in cells or passable(s):
                    continue
                if furniture(s):
                    remove(L, c)
                elif sky(up(c)) or sky(up(c, 2)):
                    continue                           # a plank roof (user 11-04 "屋顶缺一层 有缝"): never cut through to the sky
                elif base(s).endswith('_planks') or ('_slab[' in (s or '') and base(s).split('_slab')[0] in ('oak', 'spruce', 'dark_oak', 'birch')):
                    L.c[c] = AIR
                    log['stairwell cut'] = log.get('stairwell cut', 0) + 1
        lc = landing(fl, f)
        for c in (lc, up(lc)):
            if furniture(L.c.get(c)):
                remove(L, c)
        if not feet(L, fl, f):
            for a in (off(fl[0], OPP[f]), off(fl[0], LEFT[f]), off(fl[0], OPP[LEFT[f]])):
                for c in (a, up(a)):
                    if furniture(L.c.get(c)):
                        remove(L, c)
        if climbable(L, fl, f):
            continue
        # cannot be climbed where it stands (into the low eaves of an attic, against a window): moved sideways toward the middle
        # of the house where there is room; else taken out. Either way the floor it led to is closed where it was.
        top = fl[-1]
        floor = next((L.c[c] for c in (off(top, LEFT[f]), off(top, OPP[LEFT[f]]), off(top, f), off(top, OPP[f])) if base(L.c.get(c, '')).endswith('_planks')), None)
        states = [L.c[p] for p in fl]
        moved = relocate(L, fl, f, floor)
        for p in fl:
            if moved and p in moved:
                continue
            L.c[p] = AIR
            c = (p[0], top[1], p[2])
            if floor and L.c.get(c, AIR) == AIR and (not moved or c not in moved):
                L.c[c] = floor                         # the floor of the level the flight led to
        if floor and (not moved or top not in moved):
            L.c[top] = floor
        if moved:
            for q, st in zip(moved, states):
                L.c[q] = st
            for q in moved[:-1]:
                c = (q[0], top[1], q[2])
                if base(L.c.get(c, '')).endswith('_planks'):
                    L.c[c] = AIR                       # the stairwell in its new place
            log['flight moved sideways'] = log.get('flight moved sideways', 0) + 1
        else:
            log['flight taken out'] = log.get('flight taken out', 0) + 1


def relocate(L, fl, f, floor):
    """The flight's cells moved 1-4 blocks to either side where it can be climbed: every stair cell free (the top one may be the
    floor it reaches), headroom free or floor planks of the level reached, a floor under the first, a landing and a way on."""
    top = fl[-1][1]
    for n in (1, -1, 2, -2, 3, -3, 4, -4):
        g = LEFT[f] if n > 0 else OPP[LEFT[f]]
        new = [off(p, g, abs(n)) for p in fl]
        cells = set(new)
        ok = solid(L.c.get(up(new[0], -1)))
        for q in new:
            for k in (0, 1, 2):
                c = up(q, k)
                if k and c in cells:
                    continue
                s = L.c.get(c)
                if s == AIR or (c[1] == top and base(s or '').endswith('_planks')):
                    continue
                if c in fl:
                    continue                           # the flight's own old cells are cleared
                ok = False
                break
            if not ok:
                break
        if not ok:
            continue
        lc = up(off(new[-1], f))
        if not (L.c.get(lc) == AIR and L.c.get(up(lc)) == AIR and solid(L.c.get(up(lc, -1)))):
            continue
        p0 = new[0]
        if not any(L.c.get(a) in (AIR,) and L.c.get(up(a)) == AIR and solid(L.c.get(up(a, -1))) and a not in fl
                   for a in (off(p0, OPP[f]), off(p0, LEFT[f]), off(p0, OPP[LEFT[f]]))):
            continue
        return new
    return None


def structure(L, log=None):
    log = {} if log is None else log
    open_doors(L, log)
    fix_flights(L, log)
    open_doors(L, log)
    return log


def problems(L):
    out = []
    for p, f in doors(L):
        if not through(L, p, f):
            out.append('%s: door at %s does not get through (%s / %s)' % (L.name, p, L.c.get(off(p, f)), L.c.get(off(p, OPP[f]))))
    for fl, f in flights(L):
        if not climbable(L, fl, f):
            out.append('%s: flight from %s facing %s cannot be climbed' % (L.name, fl[0], f))
    for (y0, cells, keys) in getattr(L, 'checked', []):
        missing = keys - reach(L, y0, cells, keys)
        if missing:
            out.append('%s: floor %d: %s cut off' % (L.name, y0, sorted(missing)))
    return out


# ------------------------------------------------------------------------------------------------------------ furnishing
COLOURS = ('red', 'white', 'blue', 'green', 'yellow', 'light_blue', 'brown', 'cyan', 'orange', 'gray', 'lime', 'pink', 'purple', 'black')
WOODS = ('oak', 'spruce', 'dark_oak', 'birch', 'mangrove', 'cherry', 'jungle')
POTS = ('potted_red_tulip', 'potted_fern', 'potted_azalea_bush', 'potted_flowering_azalea_bush', 'potted_poppy', 'potted_cornflower',
        'potted_white_tulip', 'potted_spruce_sapling', 'potted_cactus', 'potted_lily_of_the_valley', 'potted_bamboo')
TRADES = ('bakery', 'grocer', 'books', 'tailor', 'cafe', 'butcher', 'florist', 'apothecary', 'hardware', 'cheese')


def walkable(L, c):
    below = L.c.get(up(c, -1))
    return (passable(L.c.get(c)) or step(L.c.get(c))) and passable(L.c.get(up(c))) and (solid(below) or base(below) == 'ladder')


def reach(L, y0, cells, keys):
    """Keys reached from the first key over walkable cells of the floor (doors and stairs pass)."""
    keys = sorted(keys)
    if not keys:
        return set()
    seen, todo = {keys[0]}, [keys[0]]
    allowed = set(cells) | set(keys)
    while todo:
        x, z = todo.pop()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = (x + dx, z + dz)
            if n in seen or n not in allowed:
                continue
            c = (n[0], y0, n[1])
            s = L.c.get(c)
            if walkable(L, c) or (s and '_door[' in s):
                seen.add(n)
                todo.append(n)
    return seen & set(keys)


class Room:
    def __init__(self, L, st, y0, fh, x0, x1, z0, z1, role, keep):
        self.L, self.st, self.y0, self.fh, self.role, self.keep = L, st, y0, fh, role, keep
        self.x0, self.x1, self.z0, self.z1 = x0, x1, z0, z1

    def free(self, x, z, high=1):
        if not (self.x0 <= x <= self.x1 and self.z0 <= z <= self.z1) or (x, z) in self.keep:
            return False
        L, y = self.L, self.y0
        return all(L.c.get((x, y + k, z)) == AIR for k in range(high)) and solid(L.c.get((x, y - 1, z))) and L.c.get((x, y + 1, z)) == AIR

    def walls(self):
        """(x, z, wall direction) for free cells beside a wall, shuffled."""
        out = []
        for x in range(self.x0, self.x1 + 1):
            for z in range(self.z0, self.z1 + 1):
                if not self.free(x, z):
                    continue
                for f, (dx, dz) in DIRS.items():
                    w = self.L.c.get((x + dx, self.y0, z + dz))
                    if solid(w) and not furniture(w) and '_door' not in w and '_stairs' not in w:
                        out.append((x, z, f))
        self.L.rng.shuffle(out)
        return out

    def window(self, x, z, f):
        """The wall behind (x, z) holds glass at head height (a two-high piece would stand in front of the window)."""
        dx, dz = DIRS[f]
        w = self.L.c.get((x + dx, self.y0 + 1, z + dz)) or ''
        return 'glass' in w or 'bars' in w or 'window' in w


def place(room, cells, keys, floor_cells):
    """Puts cells {(x, y, z): state} if all free, then keeps them only if every key cell is still reached."""
    L = room.L
    for (x, y, z), s in cells.items():
        if y == room.y0 and not room.free(x, z):
            return False
        if y != room.y0 and L.c.get((x, y, z)) != AIR:
            return False
    old = {k: L.c.get(k) for k in cells}
    for k, s in cells.items():
        L.c[k] = s
    if keys and reach(L, room.y0, floor_cells, keys) != keys:
        for k, s in old.items():
            L.c[k] = s
        return False
    return True


def pieces(room):
    """Candidate pieces for the room's role, most important first: lists of (name, builder(x, z, f) -> cells)."""
    r, y, L, st = room.L.rng, room.y0, room.L, room.st
    wood = r.choice(WOODS)
    planks = '%s_planks' % wood

    def one(state, high=False):
        def b(x, z, f):
            c = {(x, y, z): state(f) if callable(state) else state}
            if high:
                c[(x, y + 1, z)] = state(f) if callable(state) else state
            return c
        b.high = high
        return b

    def topped(state, top):
        def b(x, z, f):
            return {(x, y, z): state(f) if callable(state) else state, (x, y + 1, z): top() if callable(top) else top}
        b.high = False      # the top is low (a pot, a candle, a cake)
        return b

    def bed(x, z, f):
        col = r.choice(COLOURS)
        fx, fz = DIRS[OPP[f]]
        return {(x, y, z): '%s_bed[facing=%s,part=head]' % (col, f), (x + fx, y, z + fz): '%s_bed[facing=%s,part=foot]' % (col, f)}

    def double_bed(x, z, f):
        c = bed(x, z, f)
        lx, lz = DIRS[LEFT[f]]
        col = base(c[(x, y, z)]).replace('_bed', '')
        fx, fz = DIRS[OPP[f]]
        c[(x + lx, y, z + lz)] = '%s_bed[facing=%s,part=head]' % (col, f)
        c[(x + lx + fx, y, z + lz + fz)] = '%s_bed[facing=%s,part=foot]' % (col, f)
        return c

    def row(states, n=None):
        """Along the wall to the left: states[i] (a state, or a function of the wall direction)."""
        def b(x, z, f):
            lx, lz = DIRS[LEFT[f]]
            c = {}
            for i, s in enumerate(states):
                c[(x + lx * i, y, z + lz * i)] = s(f) if callable(s) else s
            return c
        return b

    def sofa(x, z, f):
        lx, lz = DIRS[LEFT[f]]
        n = r.choice((2, 3))
        m = r.choice(('%s_stairs' % wood, 'dark_oak_stairs', 'spruce_stairs'))
        c = {(x + lx * i, y, z + lz * i): '%s[facing=%s,half=bottom,shape=straight,waterlogged=false]' % (m, f) for i in range(n)}
        return c

    def table_chairs(x, z, f):
        """A table off the wall with a chair on each free side (chairs' backs away from the table)."""
        fx, fz = DIRS[OPP[f]]
        tx, tz = x + fx, z + fz
        top = r.choice(('%s_fence' % wood, 'spruce_fence', 'dark_oak_fence'))
        c = {(tx, y, tz): top, (tx, y + 1, tz): r.choice(('%s_carpet' % r.choice(COLOURS), r.choice(POTS), 'candle[candles=3,lit=false]', 'cake[bites=0]'))}
        m = r.choice(('%s_stairs' % wood, 'spruce_stairs', 'dark_oak_stairs'))
        for g in (LEFT[f], OPP[LEFT[f]], OPP[f]):
            gx, gz = DIRS[g]
            if room.free(tx + gx, tz + gz) and r.random() < 0.85:
                c[(tx + gx, y, tz + gz)] = '%s[facing=%s,half=bottom,shape=straight,waterlogged=false]' % (m, g)
        return c

    def desk(x, z, f):
        fx, fz = DIRS[OPP[f]]
        c = {(x, y, z): '%s_slab[type=top]' % wood if r.random() < 0.6 else 'spruce_trapdoor[facing=%s,half=top,open=false]' % f,
             (x, y + 1, z): r.choice(('candle[candles=1,lit=false]', 'lantern[hanging=false]', r.choice(POTS)))}
        c[(x + fx, y, z + fz)] = '%s_stairs[facing=%s,half=bottom,shape=straight,waterlogged=false]' % (r.choice(('spruce', 'dark_oak', wood)), OPP[f])
        return c

    def fireplace(x, z, f):
        lx, lz = DIRS[LEFT[f]]
        brick = r.choice(('bricks', 'stone_bricks', 'polished_blackstone_bricks', 'mud_bricks'))
        c = {(x, y, z): brick, (x, y + 1, z): brick, (x + 2 * lx, y, z + 2 * lz): brick, (x + 2 * lx, y + 1, z + 2 * lz): brick,
             (x + lx, y, z + lz): 'campfire[facing=%s,lit=false,signal_fire=false,waterlogged=false]' % OPP[f], (x + lx, y + 1, z + lz): brick}
        return c

    def counter(n, extra):
        def b(x, z, f):
            lx, lz = DIRS[LEFT[f]]
            c = {}
            top = r.choice(('smooth_stone_slab[type=top]', '%s_slab[type=top]' % wood, 'polished_andesite_slab[type=top]', 'smooth_quartz_slab[type=top]'))
            for i in range(n):
                c[(x + lx * i, y, z + lz * i)] = extra[i] if i < len(extra) and extra[i] else top
            return c
        return b

    def stack(states, hmax=2):
        def b(x, z, f):
            h = r.randint(1, hmax)
            return {(x, y + k, z): (r.choice(states) if not callable(states) else states(f)) for k in range(h)}
        b.high = hmax > 1
        return b

    shelf = lambda f: r.choice(('bookshelf', 'bookshelf', 'chiseled_bookshelf[facing=%s,slot_0_occupied=true,slot_1_occupied=true,slot_2_occupied=false,slot_3_occupied=true,slot_4_occupied=false,slot_5_occupied=true]' % OPP[f]))
    pot = lambda f=None: r.choice(POTS)
    out = []
    role = room.role
    if role == 'living':
        if r.random() < 0.5:
            out.append(('fireplace', fireplace))
        out += [('sofa', sofa), ('table', table_chairs), ('bookcase', one(shelf, True)), ('cabinet', topped('barrel[facing=up,open=false]', pot)),
                ('plant', one(pot)), ('armchair', one(lambda f: '%s[facing=%s,half=bottom,shape=straight,waterlogged=false]' % (r.choice(('%s_stairs' % wood, 'dark_oak_stairs')), f))),
                ('bookcase', one(shelf, True)), ('clock', one('note_block' if r.random() < 0.5 else 'jukebox')), ('plant', one(pot))]
    elif role == 'kitchen':
        sink = 'water_cauldron[level=3]' if r.random() < 0.5 else 'cauldron'
        out += [('counter', counter(r.choice((3, 4)), [None, 'smoker[facing=%s,lit=false]' % 'north', sink])), ('table', table_chairs),
                ('cupboard', stack(('barrel[facing=up,open=false]',), 2)), ('stove', one(lambda f: 'furnace[facing=%s,lit=false]' % OPP[f])),
                ('worktop', one('crafting_table')), ('pantry', stack(('barrel[facing=up,open=false]', 'hay_block[axis=y]', 'melon', 'pumpkin'), 1))]
    elif role == 'bed':
        out += [('bed', double_bed if r.random() < 0.4 else bed), ('wardrobe', one(lambda f: '%s_planks' % r.choice(('spruce', 'dark_oak', wood)), True)),
                ('nightstand', topped('barrel[facing=up,open=false]', lambda: r.choice(('candle[candles=1,lit=false]', pot(), 'lantern[hanging=false]')))),
                ('desk', desk), ('chest', one(lambda f: 'chest[facing=%s,type=single,waterlogged=false]' % OPP[f])), ('bookcase', one(shelf, True)),
                ('bed', bed), ('plant', one(pot))]
    elif role == 'study':
        out += [('desk', desk), ('bookcase', one(shelf, True)), ('bookcase', one(shelf, True)), ('lectern', one(lambda f: 'lectern[facing=%s,has_book=false,powered=false]' % OPP[f])),
                ('armchair', one(lambda f: 'dark_oak_stairs[facing=%s,half=bottom,shape=straight,waterlogged=false]' % f)), ('globe', one('cartography_table')), ('plant', one(pot))]
    elif role == 'office':
        out += [('desk', desk), ('desk', desk), ('bookcase', one(shelf, True)), ('cabinet', stack(('barrel[facing=up,open=false]', 'chiseled_bookshelf[facing=north,slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=false,slot_4_occupied=true,slot_5_occupied=false]'), 2)),
                ('lectern', one(lambda f: 'lectern[facing=%s,has_book=false,powered=false]' % OPP[f])), ('table', table_chairs), ('plant', one(pot))]
    elif role == 'store':
        goods = r.choice((('barrel[facing=up,open=false]', 'spruce_planks', 'hay_block[axis=y]'), ('barrel[facing=up,open=false]', 'brown_wool', 'white_wool'),
                          ('chest[facing=north,type=single,waterlogged=false]', 'barrel[facing=up,open=false]', 'oak_planks'), ('barrel[facing=up,open=false]', 'composter', 'melon', 'pumpkin')))
        for i in range(10):
            out.append(('goods', stack(goods, 3 if room.fh >= 5 else 2)))
    elif role == 'shop':
        trade = r.choice(TRADES)
        room.trade = trade
        wares = {
            'bakery': [('oven', one(lambda f: 'furnace[facing=%s,lit=true]' % OPP[f])), ('oven', one(lambda f: 'smoker[facing=%s,lit=false]' % OPP[f])), ('flour', one('hay_block[axis=y]')), ('cake', topped('%s_slab[type=top]' % wood, 'cake[bites=0]'))],
            'grocer': [('crate', topped('barrel[facing=up,open=false]', lambda: r.choice(('melon', 'pumpkin', 'potted_cactus')))), ('crate', one('composter')), ('fruit', one(lambda f: r.choice(('melon', 'pumpkin', 'hay_block[axis=y]'))))],
            'books': [('shelf', one(shelf, True)), ('shelf', one(shelf, True)), ('shelf', one(shelf, True)), ('lectern', one(lambda f: 'lectern[facing=%s,has_book=false,powered=false]' % OPP[f]))],
            'tailor': [('loom', one(lambda f: 'loom[facing=%s]' % OPP[f])), ('cloth', stack(['%s_wool' % c for c in COLOURS[:8]], 2)), ('mirror', one('glass', True))],
            'cafe': [('table', table_chairs), ('table', table_chairs), ('bar', counter(3, [None, 'brewing_stand[has_bottle_0=true,has_bottle_1=false,has_bottle_2=true]'])), ('cask', one('barrel[facing=east,open=false]'))],
            'butcher': [('block', one('smoker[facing=north,lit=true]')), ('hook', one('chain[axis=y]')), ('ice', one('packed_ice')), ('cask', one('barrel[facing=up,open=false]'))],
            'florist': [('pots', one(pot)), ('pots', one(pot)), ('pots', topped('%s_slab[type=top]' % wood, pot)), ('soil', one('moss_block'))],
            'apothecary': [('stand', topped('%s_slab[type=top]' % wood, 'brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]')), ('jars', one(shelf, True)), ('cauldron', one('cauldron'))],
            'hardware': [('anvil', one(lambda f: 'anvil[facing=%s]' % LEFT[f])), ('grind', one(lambda f: 'grindstone[face=floor,facing=%s]' % f)), ('cutter', one(lambda f: 'stonecutter[facing=%s]' % OPP[f])), ('chain', one('chain[axis=y]'))],
            'cheese': [('wheel', one('yellow_terracotta')), ('wheel', one('yellow_terracotta')), ('cask', stack(('barrel[facing=up,open=false]',), 2))],
        }[trade]
        out += [('counter', counter(r.choice((2, 3)), []))] + wares + wares
        out += [('plant', one(pot))]
    return out


def furnish_floor(L, st, W, D, y0, fh, role, z0, stair_x):
    """One floor (walking level y0, rooms x 1..W-2, z z0..D-2): split into rooms by role, furnished piece by piece."""
    r = L.rng
    zb = D - 2
    xa, xb = 1, W - 2
    # key cells: doors on this floor (their inner approaches), stair feet and landings
    keys, keep = set(), set()
    for p, f in doors(L):
        if p[1] != y0:
            continue
        for side in (f, OPP[f]):
            for n in (1, 2):
                a = off(p, side, n)
                keep.add((a[0], a[2]))
                if n == 1 and xa <= a[0] <= xb and z0 - 1 <= a[2] <= zb + 1 and walkable(L, a):
                    keys.add((a[0], a[2]))
    for fl, f in flights(L):
        if fl[0][1] == y0:
            fs = feet(L, fl, f)
            for a in fs:
                keep.add((a[0], a[2]))
            if fs:
                keys.add((fs[0][0], fs[0][2]))
            for p in fl:                               # under the flight: low, left open
                keep.add((p[0], p[2]))
        if fl[-1][1] + 1 == y0:
            for p in fl:                               # over the flight coming up: the climber's head
                keep.add((p[0], p[2]))
            lc = landing(fl, f)
            for n in (0, 1):
                a = off(lc, f, n)
                keep.add((a[0], a[2]))
            for g in (LEFT[f], OPP[LEFT[f]]):
                a = off(lc, g)
                keep.add((a[0], a[2]))
            if walkable(L, lc):
                keys.add((lc[0], lc[2]))
    for (x, y, z), s in L.c.items():                     # a ladder through this floor, or ending at it: its foot and top kept free
        if base(s) == 'ladder' and y in (y0, y0 - 1):
            for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
                keep.add((x + dx, z + dz))
            if walkable(L, (x, y0, z)):
                keys.add((x, z))
    cells = [(x, z) for x in range(xa - 1, xb + 2) for z in range(z0 - 1, zb + 2)]
    L.checked = getattr(L, 'checked', [])
    reached = reach(L, y0, cells, keys)
    keys = reached                                     # keys already apart before furnishing stay a structure question
    # rooms: front and back halves of a deep floor
    split = zb - z0 >= 7
    zm = (z0 + zb) // 2
    roles = {'living': ('living', 'kitchen'), 'shop': ('shop', 'kitchen' if r.random() < 0.5 else 'store'), 'bed': ('bed', r.choice(('bed', 'study'))),
             'store': ('store', 'store'), 'office': ('office', 'office')}.get(role, (role, role))
    rooms = [Room(L, st, y0, fh, xa, xb, z0, zm if split else zb, roles[0], keep)]
    if split:
        rooms.append(Room(L, st, y0, fh, xa, xb, zm + 1, zb, roles[1], keep))
    for room in rooms:
        area = sum(1 for x in range(room.x0, room.x1 + 1) for z in range(room.z0, room.z1 + 1) if room.free(x, z))
        budget = max(3, int(area * (0.45 if room.role == 'store' else 0.36)))
        used = 0
        for name, build in pieces(room) + pieces(room):   # a second round of the role's pieces fills a large room
            if used >= budget:
                break
            for (x, z, f) in room.walls():
                cells_ = build(x, z, f)
                if getattr(build, 'high', False) and room.window(x, z, f):
                    continue
                if place(room, cells_, keys, cells):
                    used += sum(1 for (cx, cy, cz) in cells_ if cy == y0)
                    break
        # a rug in the middle, a lamp under the ceiling
        if room.role in ('living', 'bed', 'study', 'office', 'shop') and r.random() < 0.8:
            col = r.choice(COLOURS)
            mx, mz = (room.x0 + room.x1) // 2, (room.z0 + room.z1) // 2
            for x in range(mx - 1, mx + 1):
                for z in range(mz - 1, mz + 2):
                    if room.free(x, z):
                        L.c[(x, y0, z)] = '%s_carpet' % col
        lx, lz = (room.x0 + room.x1) // 2, (room.z0 + room.z1) // 2
        for (x, z) in ((lx, lz), (lx + 1, lz), (lx, lz + 1)):
            if L.c.get((x, y0 + fh - 2, z)) == AIR and solid(L.c.get((x, y0 + fh - 1, z))) and fh >= 4 and L.c.get((x, y0 + fh - 3, z)) == AIR:
                L.c[(x, y0 + fh - 2, z)] = 'lantern[hanging=true,waterlogged=false]'
                break
    L.checked.append((y0, cells, keys))


def furnish_all(L):
    for (st, W, D, y0, fh, role, z0, stair_x) in getattr(L, 'floors', []):
        furnish_floor(L, st, W, D, y0, fh, role, z0, stair_x)


def complete(L, log=None):
    """structure, then the recorded floors furnished, then structure again (a door or stair furniture crept into)."""
    log = structure(L, log)
    furnish_all(L)
    structure(L, log)
    return log
