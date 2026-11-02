#!/usr/bin/env python3
"""CITY-6: the Rotterdam sample board's buildings (tools/ai/city-proto, the Python prototype behind the "鹿特丹城市样稿" artifact)
exported as block templates for the game. Each template is one lot as the prototype builds it - row houses with stepped / bell /
neck gables, shops by trade, merchant houses with a stoop, Jugendstil, Nieuwe Bouwen blocks, Kiefhoek rows, cottages, apartment
blocks, warehouses, a hotel, and the public buildings (town hall, post office, school, fire station, chapel) - with its
furnished interior and back yard, run through the prototype's own generation checks (postfix), then translated from the
prototype's (block, shape, facing) vocabulary to Minecraft block states in the lot's frame (front = north, x along the street,
z from the front into the lot, y from the ground floor). Writes src/main/resources/radaraddon/city/rotterdam.bin (gzip):

  "RTC1" int version, int palette count, UTF palette..., int template count, then per template:
  UTF name, UTF kind, byte flags (1 = terrace), short W, short D, short H, short door x, y, z, int n, n x (short x, y, z, idx)

Usage: python tools/ai/city_art_export.py [--check]   (--check: export to a temp file and compare with the committed one)
"""
import gzip, io, os, pathlib, random, struct, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
PROTO = ROOT / "tools/ai/city-proto"
OUT = ROOT / "src/main/resources/radaraddon/city/rotterdam.bin"
sys.path.insert(0, str(PROTO))
sys.argv = sys.argv[:1] + [a for a in sys.argv[1:]]
import city_proto2 as v2          # noqa: E402
import city_proto3 as v3          # noqa: E402
import city_buildings4 as b4      # noqa: E402
import city_proto4 as p4          # noqa: E402
from city_proto2 import World, Local  # noqa: E402

VERSION = 1
VARIANTS = 24                         # lots per street character (different seeds: widths, gables, palettes, trades, rooms)
DIR = ['north', 'east', 'south', 'west']
OPP = [2, 3, 0, 1]
AIR = 'minecraft:air'

# ---------------------------------------------------------------- material families (cube -> stairs / slab / wall / fence)
FAMILY = {
    'bricks': ('brick_stairs', 'brick_slab', 'brick_wall', None),
    'stone_bricks': ('stone_brick_stairs', 'stone_brick_slab', 'stone_brick_wall', None),
    'deepslate_tiles': ('deepslate_tile_stairs', 'deepslate_tile_slab', 'deepslate_tile_wall', None),
    'quartz_block': ('quartz_stairs', 'quartz_slab', 'diorite_wall', None),
    'smooth_quartz': ('smooth_quartz_stairs', 'smooth_quartz_slab', 'diorite_wall', None),
    'calcite': ('polished_diorite_stairs', 'polished_diorite_slab', 'diorite_wall', None),       # no calcite shapes in vanilla
    'smooth_stone': ('stone_stairs', 'smooth_stone_slab', 'stone_brick_wall', None),
    'polished_andesite': ('polished_andesite_stairs', 'polished_andesite_slab', 'andesite_wall', None),
    'polished_blackstone': ('polished_blackstone_stairs', 'polished_blackstone_slab', 'polished_blackstone_wall', 'iron_bars'),
    'red_terracotta': ('brick_stairs', 'brick_slab', 'brick_wall', None),
    'brown_terracotta': ('mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall', None),
    'mud_bricks': ('mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall', None),
    'white_concrete': ('quartz_stairs', 'quartz_slab', 'diorite_wall', None),
    'light_gray_concrete': ('andesite_stairs', 'andesite_slab', 'andesite_wall', None),
    'red_concrete': ('red_nether_brick_stairs', 'red_nether_brick_slab', 'red_nether_brick_wall', None),
    'black_concrete': ('blackstone_stairs', 'blackstone_slab', 'blackstone_wall', None),
    'white_glazed_terracotta': ('quartz_stairs', 'quartz_slab', 'diorite_wall', None),
    'oxidized_cut_copper': ('oxidized_cut_copper_stairs', 'oxidized_cut_copper_slab', 'prismarine_wall', None),
    'oxidized_copper': ('oxidized_cut_copper_stairs', 'oxidized_cut_copper_slab', 'prismarine_wall', None),
    'roof_red': ('mangrove_stairs', 'mangrove_slab', 'mud_brick_wall', 'mangrove_fence'),   # the preview's roof_red is mangrove planks
    'street_sign': (None, None, 'blackstone_wall', None),
    'create:cut_limestone': ('create:cut_limestone_stairs', 'create:cut_limestone_slab', 'create:cut_limestone_wall', None),
}
for wood in ('oak', 'spruce', 'birch', 'dark_oak', 'jungle', 'warped', 'crimson', 'mangrove'):
    FAMILY[wood + '_planks'] = (wood + '_stairs', wood + '_slab', 'stone_brick_wall', wood + '_fence')
    FAMILY[wood + '_log'] = (wood + '_stairs', wood + '_slab', 'stone_brick_wall', wood + '_fence')
FAMILY['iron_bars'] = (None, None, None, 'iron_bars')

PSEUDO = {'interior': AIR, 'interior_lit': AIR, 'roof_red': 'minecraft:mangrove_planks', 'stone_bricks_road': 'minecraft:stone_bricks',
          'mailbox': 'minecraft:red_concrete', 'street_sign': 'minecraft:blue_concrete', 'poster': 'minecraft:yellow_terracotta',
          'cauldron_water': 'minecraft:water_cauldron[level=3]', 'candle_gold': 'minecraft:candle[candles=3,lit=false]',
          'lightning': 'minecraft:lightning_rod[facing=up]', 'water': 'minecraft:water'}
CROPS = {'wheat': 7, 'carrots': 7, 'potatoes': 7, 'beetroots': 3}
POTS = {'pot_red': 'potted_poppy', 'pot_fern': 'potted_fern', 'pot_azalea': 'potted_azalea_bush'}
FACING_CUBES = ('smoker', 'furnace', 'loom', 'blast_furnace', 'carved_pumpkin')
COLOURS = ('white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black')
MOD_PANE = {'create:oak_window', 'create:spruce_window', 'create:dark_oak_window', 'create:birch_window', 'create:jungle_window', 'create:acacia_window',
            'create:ornate_iron_window', 'create:framed_glass', 'create:horizontal_framed_glass', 'create:vertical_framed_glass', 'create:tiled_glass'}

missing = {}


def ns(b):
    return b if ':' in b else 'minecraft:' + b


def colour_of(b):
    for c in sorted(COLOURS, key=len, reverse=True):
        if b.startswith(c + '_'): return c
    return 'white'


def fam(b, k):
    f = FAMILY.get(b)
    v = f[k] if f else None
    if v is None:
        missing[(b, k)] = missing.get((b, k), 0) + 1
        v = ('stone_brick_stairs', 'stone_brick_slab', 'stone_brick_wall', 'oak_fence')[k]
    return ns(v)


def translate(b, s, f, world, key):
    """(block, shape, local facing 0 N front / 1 E / 2 S back / 3 W) -> block state string in the lot frame, or AIR."""
    f %= 4
    x, y, z = key
    if b in ('interior', 'interior_lit'): return AIR
    if s == 'cube':
        if b in PSEUDO: return PSEUDO[b]
        if b in FACING_CUBES: return ns(b) + '[facing=%s]' % DIR[f]
        if b == 'barrel': return 'minecraft:barrel[facing=up]'
        return ns(b)
    if s == 'leaves': return ns(b) + '[persistent=true]'
    if s in ('slab', 'slabtop'):
        if b == 'interior_lit': return AIR
        return fam(b, 1) + '[type=%s]' % ('bottom' if s == 'slab' else 'top')
    if s in ('stairs', 'stairstop', 'chair'):
        return fam(b, 0) + '[facing=%s,half=%s]' % (DIR[f], 'top' if s == 'stairstop' else 'bottom')
    if s in ('glass', 'pane'):
        if b == 'glass': return 'minecraft:glass_pane'
        if b in MOD_PANE: return b + '_pane'
        if b == 'iron_bars': return 'minecraft:iron_bars'
        if b == 'create:white_sail': return 'create:white_sail[facing=%s]' % DIR[f]
        if b == 'create:sail_frame': return 'create:sail_frame[facing=%s]' % DIR[f]
        if b.endswith('_stained_glass'): return ns(b) + '_pane'
        missing[(b, s)] = 1
        return 'minecraft:glass_pane'
    if s == 'plate':
        if b == 'interior_lit': return AIR
        if b.endswith('_trapdoor'): return ns(b) + '[facing=%s,half=bottom,open=true]' % DIR[OPP[f]]
        if b.endswith('_planks'): return 'minecraft:%s_trapdoor[facing=%s,half=bottom,open=true]' % (b[:-7], DIR[OPP[f]])   # door leaves, panels
        if b == 'poster': return 'minecraft:yellow_wall_banner[facing=%s]' % DIR[OPP[f]]
        return 'minecraft:%s_wall_banner[facing=%s]' % (colour_of(b), DIR[OPP[f]])   # curtains, cloth and signboards
    if s == 'door':
        base, half = b.rsplit('_', 1)
        return ns(base) + '[facing=%s,half=%s,hinge=left,open=false]' % (DIR[OPP[f]], half)
    if s == 'fence' or s == 'fencel':
        return fam(b, 3)
    if s == 'wallpost' or s == 'walll':
        return fam(b, 2)
    if s == 'lantern':
        if b == 'bell': return 'minecraft:bell[attachment=floor,facing=north]'
        if b == 'candle_gold': return PSEUDO['candle_gold']
        return ns(b) + '[hanging=false]'
    if s == 'hanging': return ns(b) + '[hanging=true]'
    if s == 'chain':
        if b == 'lightning': return PSEUDO['lightning']
        return 'minecraft:chain[axis=y]'
    if s == 'chainx': return 'minecraft:chain[axis=%s]' % ('x' if f % 2 == 0 else 'z')
    if s == 'carpet': return ns(b)
    if s == 'button':
        btn = {'black_concrete': 'polished_blackstone_button', 'mailbox': 'crimson_button'}.get(b, 'stone_button')
        return 'minecraft:%s[face=wall,facing=%s]' % (btn, DIR[OPP[f]])
    if s in ('trapdoor_top', 'trapdoor_bottom'):
        return ns(b) + '[facing=%s,half=%s,open=false]' % (DIR[f], 'top' if s == 'trapdoor_top' else 'bottom')
    if s == 'rail': return 'minecraft:rail[shape=%s]' % ('north_south' if f % 2 == 0 else 'east_west')
    if s == 'flowerbox': return 'minecraft:flowering_azalea_leaves[persistent=true]'
    if s == 'table':
        if b.endswith('_planks'): return fam(b, 1) + '[type=top]'
        return ns(b)
    if s == 'bed':
        # head at this cell, foot one step toward facing f (prototype: bed_head at z, the coloured foot at z + 1 with S)
        dx, dz = ((0, -1), (1, 0), (0, 1), (-1, 0))[f]
        if b == 'bed_head':
            foot = world.get((x + dx, y, z + dz))
            colour = foot[0][4:] if foot and foot[0].startswith('bed_') and foot[0] != 'bed_head' else 'white'
            return 'minecraft:%s_bed[facing=%s,part=head]' % (colour, DIR[OPP[f]])
        return 'minecraft:%s_bed[facing=%s,part=foot]' % (b[4:], DIR[OPP[f]])
    if s == 'pot' or (s == 'cake' and b in POTS):
        return 'minecraft:' + POTS.get(b, 'potted_poppy') if b in POTS else 'minecraft:cake'
    if s == 'cake': return 'minecraft:cake' if b == 'cake' else ns(b)
    if s == 'cross':
        if b in CROPS: return 'minecraft:%s[age=%d]' % (b, CROPS[b])
        return ns(b)
    if s == 'cloth':   # laundry on the line: a banner hanging in the line's plane
        return 'minecraft:%s_banner[rotation=%d]' % (colour_of(b), 4 if f % 2 == 0 else 0)
    if s == 'line':
        return 'minecraft:tripwire[%s]' % ('east=true,west=true,north=false,south=false' if f % 2 == 0 else 'north=true,south=true,east=false,west=false')
    if s == 'seat': return b
    if s == 'chamberh': return b + '[facing=%s]' % DIR[f]
    if s == 'lily': return 'minecraft:lily_pad'
    missing[(b, s)] = missing.get((b, s), 0) + 1
    return 'minecraft:stone_bricks'


# ---------------------------------------------------------------- catalogue

def build(fn):
    Wd = World()
    fn(Local(Wd, 0, 0, 0, 0), Wd)
    p4.postfix(Wd)
    return Wd


def catalogue():
    """(name, kind, W, D, terrace, builder) - street lots by the prototype's own picker, then the public buildings."""
    out = []
    for kind in ('main', 'upper', 'branch', 'cliff', 'harbour'):
        seen = 0
        for seed in range(400):
            if seen >= VARIANTS: break
            rng = random.Random(10_000 * (1 + ('main', 'upper', 'branch', 'cliff', 'harbour').index(kind)) + seed)
            name, Wb, Db, fn = p4.pick(kind, rng)
            if kind == 'harbour' and name != 'warehouse' and seen % 3: continue     # harbour fronts: mostly warehouses
            terrace = name in ('row', 'merchant', 'jugend', 'apartment', 'warehouse')
            out.append((name, kind, Wb, Db, terrace, (lambda f: lambda L, Wd: f(L))(fn)))
            seen += 1
    R = random.Random
    public = [('town_hall', lambda L, Wd: v3.town_hall(L, R(1))), ('post_office', lambda L, Wd: v3.post_office(L, R(2))),
              ('school', lambda L, Wd: v3.school(L, R(3))), ('fire_station', lambda L, Wd: v3.fire_station(L, R(4))),
              ('chapel', lambda L, Wd: b4.chapel(L, R(5))), ('hotel', lambda L, Wd: b4.hotel(L, 13, 12, R(6), v2.palette(R(6))))]
    for name, fn in public: out.append((name, 'plaza', None, None, False, fn))
    return out


def template(name, kind, W, D, terrace, fn):
    Wd = build(fn)
    blocks = {}
    for k, (b, s, f) in Wd.b.items():
        st = translate(b, s, f, Wd.b, k)
        blocks[k] = st
    solid = {k: v for k, v in blocks.items() if v != AIR}
    xs = [k[0] for k in solid]; zs = [k[2] for k in solid]
    if W is None:                       # a public building: its own footprint
        W = max(xs) + 1
        D = max(zs) + 1
    if terrace:                         # wall to wall: nothing past the party walls
        solid = {k: v for k, v in solid.items() if 0 <= k[0] < W}
    else:
        lo = min(k[0] for k in solid)
        if lo < 0:                      # eaves past the side: the lot grows to hold them
            solid = {(k[0] - lo, k[1], k[2]): v for k, v in solid.items()}
            W += -lo
        W = max(W, max(k[0] for k in solid) + 1)
    # nothing beyond the pavement in front (z = -1): a stoop or a front garden pushes the house back into its lot
    shift = max(0, -min(k[2] for k in solid) - 1)
    solid = {(k[0], k[1], k[2] + shift): v for k, v in solid.items()}
    D = max(D + shift, max(k[2] for k in solid) + 1)
    # the door: the lowest street-side door, nearest the middle of the front
    doors = [k for k, v in solid.items() if '_door[' in v and 'half=lower' in v and k[1] <= 3]
    if not doors:
        # loading arches and garage bays are closed by trapdoor leaves: the ground-floor leaf nearest the middle becomes a door
        fz = min(k[2] for k in solid if k[1] == 0 and 0 <= k[0] < W) if solid else 0
        leaves = [k for k, v in solid.items() if k[1] == 0 and '_trapdoor[' in v and 'open=true' in v and (k[0], 1, k[2]) in solid and k[2] <= fz + 2]
        if not leaves: return None, 'no door'
        k = min(leaves, key=lambda k: (k[2], abs(k[0] - W // 2), k[0]))
        wood = solid[k].split(':')[1].split('_trapdoor')[0]
        for y, half in ((0, 'lower'), (1, 'upper')): solid[(k[0], y, k[2])] = 'minecraft:%s_door[facing=south,half=%s,hinge=left,open=false]' % (wood, half)
        doors = [k]
    dz = min(k[2] for k in doors)
    door = min((k for k in doors if k[2] == dz), key=lambda k: (abs(k[0] - W // 2), k[0]))
    # the house's own air: every column it stands in is cleared from the ground floor to its top (terrain in a hillside lot)
    tops = {}
    for (x, y, z) in solid: tops[(x, z)] = max(tops.get((x, z), -99), y)
    cells = dict(solid)
    for (x, z), top in tops.items():
        for y in range(0, top + 1):
            if (x, y, z) not in cells: cells[(x, y, z)] = AIR
    H = max(k[1] for k in solid) + 1
    return {'name': name, 'kind': kind, 'terrace': terrace, 'W': W, 'D': D, 'H': H, 'door': door, 'cells': cells}, None


def export(path):
    palette, index, temps, skipped = [], {}, [], []
    for (name, kind, W, D, terrace, fn) in catalogue():
        t, why = template(name, kind, W, D, terrace, fn)
        if t is None: skipped.append((name, kind, why)); continue
        temps.append(t)
        for v in t['cells'].values():
            if v not in index: index[v] = len(palette); palette.append(v)
    buf = io.BytesIO()
    w = lambda fmt, *a: buf.write(struct.pack('>' + fmt, *a))
    def utf(s):
        b = s.encode('utf-8'); w('H', len(b)); buf.write(b)
    buf.write(b'RTC1'); w('i', VERSION); w('i', len(palette))
    for p in palette: utf(p)
    w('i', len(temps))
    for t in temps:
        utf(t['name']); utf(t['kind']); w('b', 1 if t['terrace'] else 0)
        w('hhh', t['W'], t['D'], t['H']); w('hhh', *t['door'])
        cells = sorted(t['cells'].items())
        w('i', len(cells))
        for (x, y, z), v in cells: w('hhhh', x, y, z, index[v])
    path.parent.mkdir(parents=True, exist_ok=True)
    with gzip.GzipFile(filename='', mode='wb', fileobj=open(path, 'wb'), mtime=0) as g: g.write(buf.getvalue())
    return temps, palette, skipped


def main():
    check = '--check' in sys.argv
    path = pathlib.Path(tempfile.mkdtemp()) / 'rotterdam.bin' if check else OUT
    temps, palette, skipped = export(path)
    from collections import Counter
    print('templates %d, palette %d, %d KiB' % (len(temps), len(palette), path.stat().st_size // 1024))
    for (name, kind), n in sorted(Counter((t['name'], t['kind']) for t in temps).items()): print('  %-12s %-8s %d' % (name, kind, n))
    for s in skipped: print('  skipped', s)
    if missing:
        print('UNTRANSLATED (block, shape):', sorted(missing.items()))
        return 1
    mods = sorted(set(p.split('[')[0] for p in palette if not p.startswith('minecraft:')))
    print('mod blocks:', mods)
    if check:
        same = path.read_bytes() == OUT.read_bytes()
        print('committed templates', 'up to date' if same else 'DIFFER from the prototype export')
        return 0 if same else 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
