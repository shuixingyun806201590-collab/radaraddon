"""GT-1 R3 giant-track terrain assets (test_track_giant_terrain.py): driving strips cut from a real vanilla 1.20.1 world, trees included.

Regenerate (needs the network once for the official server jar, and the Forge-mapped MC classpath for BlockProps):
  1. download the official 1.20.1 server.jar (version manifest, check its sha1) into an empty folder, eula=true, level-seed=8675309;
  2. python gen.py <server folder> <java> forest,plains,dark_forest,birch_forest,taiga,savanna,windswept_hills,meadow 72
     (locate biome + forceload 145 x 145 around each, so trees and all features are generated);
  3. javac -cp <mc classpath> BlockProps.java; python extract.py <world/region> <server.jar> "java -cp .:<mc classpath> BlockProps" <out>
     name:x:z:72 ... (the AREA lines gen.py printed).
Each strip: 32 wide (x) x up to 144 long (z, the sim drives -Z), water <= 8 %, fewest cliff steps (uphill > 2 blocks driving -Z), most tree
columns + relief; a spec ending in ':flat' takes the least relief, then most trees. GT-1 R4 plains: the plains nearest spawn (-144, 176)
sits at a mountain foot (40-block relief, no start site), so plains.bin.gz comes from `gen.py ... plains@-1200:-1200 72` (AREA plains -784 -880)
and `plains:-784:-880:72:flat` (ground 51-71, 2 cliff steps). GT-1 R5 route areas (`route_<name>.bin.gz`, 96 x 144, a player-driven route
around what a straight lane cannot pass): `route_<name>:<sx>:<sz>:96:144:box` with the boxes listed in test_track_giant_terrain.py ROUTES. File: gzip of 'GTR1', origin x y z, size nx ny nz (big-endian ints), palette (UTF name, flags air|solid<<1|fluid<<2|
blockEntity<<3|terrain<<4, hardness, collision top - vanilla values from BlockProps, terrain = TrackCrushLevel.terrain tags from the
jar's data), then nx*ny*nz palette bytes, index (y * nz + z) * nx + x.
"""
import sys, os, json, struct, gzip, zipfile, io, subprocess, collections
sys.path.insert(0, os.path.dirname(__file__))
from anvil import chunks, section_states

def tags(server_jar):
    outer = zipfile.ZipFile(server_jar)
    inner_name = [n for n in outer.namelist() if n.startswith('META-INF/versions/') and n.endswith('.jar')][0]
    z = zipfile.ZipFile(io.BytesIO(outer.read(inner_name)))
    cache = {}
    def resolve(tag):
        if tag in cache: return cache[tag]
        vals = json.loads(z.read(f'data/minecraft/tags/blocks/{tag}.json'))['values']
        out = set()
        for v in vals:
            v = v['id'] if isinstance(v, dict) else v
            if v.startswith('#'): out |= resolve(v[1:].replace('minecraft:', ''))
            else: out.add(v)
        cache[tag] = out
        return out
    t = set()
    for tag in ('dirt', 'sand', 'base_stone_overworld', 'base_stone_nether', 'nylium'):
        t |= resolve(tag)
    t |= {'minecraft:' + n for n in ('gravel', 'clay', 'mud', 'snow_block', 'soul_sand', 'soul_soil', 'end_stone', 'calcite')}
    return t

def load_area(region, x0, z0, x1, z1):
    """-> {(cx,cz): sections{Y: (pal, idx)}} for full chunks overlapping the block box."""
    out = {}
    for f in os.listdir(region):
        rx, rz = map(int, f.split('.')[1:3])
        if rx * 512 > x1 or rx * 512 + 511 < x0 or rz * 512 > z1 or rz * 512 + 511 < z0: continue
        for c in chunks(os.path.join(region, f)):
            cx, cz = c['xPos'], c['zPos']
            if cx * 16 > x1 or cx * 16 + 15 < x0 or cz * 16 > z1 or cz * 16 + 15 < z0: continue
            if not c.get('Status', '').endswith('full'): continue
            secs = {}
            for s in c.get('sections', []):
                pal, idx = section_states(s)
                if pal is not None: secs[s['Y']] = (pal, idx)
            out[(cx, cz)] = secs
    return out

def block_at(area, x, y, z):
    secs = area.get((x >> 4, z >> 4))
    if secs is None: return None
    s = secs.get(y >> 4)
    if s is None: return 'minecraft:air'
    pal, idx = s
    if idx is None: return pal[0]
    return pal[idx[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)]]

AIRY = ('minecraft:air', 'minecraft:cave_air', 'minecraft:void_air')

def main():
    region, server_jar, props_cmd, outdir = sys.argv[1:5]
    specs = [s.split(':') for s in sys.argv[5:]]   # name:cx:cz:half[:flat]
    terrain = tags(server_jar)
    os.makedirs(outdir, exist_ok=True)
    for spec in specs:
        box = spec[-1] == 'box'
        if box:   # GT-1 R5 route areas: name:sx:sz:W:L:box = exactly that box (x sx..sx+W-1, z sz..sz+L-1)
            name, bx, bz, bw, bl = spec[0], *map(int, spec[1:5])
            x0, z0, x1, z1 = bx, bz, bx + bw - 1, bz + bl - 1
            flat = False
        else:
            name, cx, cz, half = spec[:4]
            flat = len(spec) > 4 and spec[4] == 'flat'
            cx, cz, half = int(cx), int(cz), int(half)
            x0, z0, x1, z1 = cx - half, cz - half, cx + half, cz + half
        W = bw if box else 32
        area = load_area(region, x0, z0, x1, z1)
        if not area: print('EMPTY', name); continue
        # columns: surface (top non-air, non-fluid-only) and tree/water flags
        def col(x, z):
            top = None; water = False; tree = False
            for y in range(200, -20, -1):
                b = block_at(area, x, y, z)
                if b is None: return None
                n = b.split('[')[0]
                if n in AIRY: continue
                if n in ('minecraft:water', 'minecraft:lava') or 'waterlogged=true' in b:
                    water = True; continue
                if n.endswith('_log') or n.endswith('_leaves') or n.endswith('_wood'): tree = True; continue
                if n in terrain or n.endswith('grass_block'):
                    return (y, water, tree)
            return None
        cols = {}
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                cols[(x, z)] = col(x, z)
        # pick the strip (W wide along x, L long along z): water <= 5 %, fewest cliff steps (uphill > 2 blocks while driving -Z), then most trees
        best = None
        if box:
            hs = [c[0] for c in cols.values() if c is not None]
            if len(hs) < len(cols): print('HOLES', name, len(cols) - len(hs)); continue
            best = (None, x0, z0, 0, min(hs), max(hs), 0, 0, bl)
        for L in (144, 112, 96):
          if best is not None: break
          zs_options = list(range(z0, z1 - L + 2, 8)) or [z0]
          for sx in range(x0, x1 - W + 2, 4):
            for sz in zs_options:
                trees = 0; water = 0; ok = True; hs = []; cliffs = 0
                for x in range(sx, sx + W):
                    prev = None
                    for z in range(min(sz + L, z1 + 1) - 1, sz - 1, -1):
                        c = cols.get((x, z))
                        if c is None: ok = False; break
                        trees += c[2]; water += c[1]; hs.append(c[0])
                        if prev is not None and c[0] - prev > 2: cliffs += 1
                        prev = c[0]
                    if not ok: break
                if not ok or not hs or water > 0.08 * len(hs): continue
                # default: relief counts as interest (forest / hills); flat (plains): least relief first, then trees
                key = (-cliffs, -(max(hs) - min(hs)), trees) if flat else (-cliffs, trees + (max(hs) - min(hs)))
                if best is None or key > best[0]: best = (key, sx, sz, trees, min(hs), max(hs), cliffs, water, L)
        if best is None: print('NOSTRIP', name); continue
        _, sx, sz, trees, hmin, hmax, cliffs, water, L = best
        Lr = min(L, z1 - sz + 1)
        ylo = hmin - 4
        yhi = ylo
        for x in range(sx, sx + W):
            for z in range(sz, sz + Lr):
                for y in range(hmax + 40, ylo, -1):
                    b = block_at(area, x, y, z)
                    if b.split('[')[0] not in AIRY: yhi = max(yhi, y); break
        yhi += 2
        names = {}
        vox = bytearray()
        for y in range(ylo, yhi + 1):
            for z in range(sz, sz + Lr):
                for x in range(sx, sx + W):
                    b = block_at(area, x, y, z)
                    n = b.split('[')[0]
                    if n in AIRY: b = 'minecraft:air'
                    if b not in names: names[b] = len(names)
                    vox.append(names[b])
        assert len(names) < 256, len(names)
        pal = sorted(names, key=names.get)
        lst = os.path.join(outdir, name + '.states')
        open(lst, 'w').write('\n'.join(pal) + '\n')
        props = subprocess.run(props_cmd.split() + [lst], capture_output=True, text=True).stdout.split('\n')
        props = [p for p in props if p and p[0] in '01' and len(p.split()) == 6]
        assert len(props) == len(pal), (len(props), len(pal))
        os.remove(lst)
        buf = io.BytesIO()
        buf.write(b'GTR1')
        buf.write(struct.pack('>6i', sx, ylo, sz, W, yhi - ylo + 1, Lr))
        buf.write(struct.pack('>i', len(pal)))
        for st, pr in zip(pal, props):
            air, solid, fluid, be, hard, top = pr.split()
            n = st.split('[')[0]
            fl = int(fluid) or n in ('minecraft:water', 'minecraft:lava') or 'waterlogged=true' in st
            flags = int(air) | (int(solid) << 1) | (int(fl) << 2) | (int(be) << 3) | ((n in terrain) << 4)
            enc = st.encode()
            buf.write(struct.pack('>H', len(enc))); buf.write(enc)
            buf.write(struct.pack('>Bff', flags, float(hard), float(top)))
        buf.write(bytes(vox))
        path = os.path.join(outdir, name + '.bin.gz')
        with gzip.open(path, 'wb', compresslevel=9) as f: f.write(buf.getvalue())
        logs = sum(1 for s in pal if s.split('[')[0].endswith('_log'))
        print('STRIP', name, 'x', sx, 'z', sz, 'W', W, 'L', Lr, 'y', ylo, yhi, 'ground', hmin, hmax, 'treecols', trees, 'cliffs', cliffs, 'water', water, 'pal', len(pal), 'bytes', os.path.getsize(path))

if __name__ == "__main__": main()
