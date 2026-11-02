#!/usr/bin/env python3
"""Renders Minecraft 1.20.1 block states with the game's own block models and textures (CITY-7 previews).

Input: a list of blocks, one per line "x y z state" (state as the mod writes it: minecraft:oak_stairs[facing=north,half=bottom]),
plain or .gz. Output: a PNG drawn by headless Chromium (WebGL, render.cjs) from the real models: element boxes, rotations, UVs,
cull faces, tints and the game's face shading (top 1.0, N/S 0.8, E/W 0.6, bottom 0.5). Assets come from a 1.20.1 client jar
(--assets: the folder holding assets/minecraft, or the jar itself); they are not committed. Mod blocks are drawn with the vanilla
stand-ins the mod itself falls back to (CityBlocks.fallback).

  python tools/ai/mc-render/mc_render.py --assets <client.jar | dir> --blocks town.txt.gz --out town.png [--view iso|front|top]
"""
import argparse, gzip, io, json, math, os, struct, subprocess, sys, zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))

# mod blocks -> vanilla stand-ins (as CityBlocks.fallback places them without the mod)
MOD_STANDIN = {
    'create:cut_limestone': 'minecraft:calcite',
    'create:polished_cut_limestone': 'minecraft:calcite',
    'create:cut_limestone_bricks': 'minecraft:calcite',
    'create:industrial_iron_block': 'minecraft:iron_block',
}

TINT = {'grass': (0x7c, 0xb3, 0x50), 'foliage': (0x5a, 0x9e, 0x35), 'spruce': (0x61, 0x99, 0x61), 'birch': (0x80, 0xa7, 0x55),
        'water': (0x3f, 0x76, 0xe4), 'lily': (0x20, 0x80, 0x30), 'stem': (0xe0, 0xc7, 0x1c)}
DYE = {'white': 'white', 'orange': 'orange', 'magenta': 'magenta', 'light_blue': 'light_blue', 'yellow': 'yellow', 'lime': 'lime',
       'pink': 'pink', 'gray': 'gray', 'light_gray': 'light_gray', 'cyan': 'cyan', 'purple': 'purple', 'blue': 'blue',
       'brown': 'brown', 'green': 'green', 'red': 'red', 'black': 'black'}
FACES = ('down', 'up', 'north', 'south', 'west', 'east')
DIRV = {'down': (0, -1, 0), 'up': (0, 1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0)}
HORIZ = ('north', 'east', 'south', 'west')
SKIP = {'air', 'cave_air', 'void_air', 'structure_void', 'barrier', 'light'}


def parse_state(s):
    s = s.strip()
    if '[' in s:
        name, props = s[:s.index('[')], s[s.index('[') + 1:-1]
        p = dict(kv.split('=', 1) for kv in props.split(',') if '=' in kv)
    else:
        name, p = s, {}
    if ':' not in name:
        name = 'minecraft:' + name
    return name, p


class Assets:
    def __init__(self, path):
        self.zip = zipfile.ZipFile(path) if path.endswith('.jar') or path.endswith('.zip') else None
        self.root = path
        self._json, self._img, self._model = {}, {}, {}

    def read(self, rel):
        if self.zip:
            try:
                return self.zip.read(rel)
            except KeyError:
                return None
        p = os.path.join(self.root, rel)
        return open(p, 'rb').read() if os.path.exists(p) else None

    def json(self, rel):
        if rel not in self._json:
            b = self.read(rel)
            self._json[rel] = json.loads(b) if b else None
        return self._json[rel]

    def blockstate(self, name):
        return self.json('assets/minecraft/blockstates/%s.json' % name.split(':')[1])

    def model(self, ref):
        """Resolved model: textures (refs followed) and elements (from the nearest model in the parent chain that has them)."""
        ref = ref.split(':')[-1]
        if ref in self._model:
            return self._model[ref]
        chain, r = [], ref
        while r:
            m = self.json('assets/minecraft/models/%s.json' % r)
            if m is None:
                break
            chain.append(m)
            r = m.get('parent', '').split(':')[-1] or None
            if r and r.startswith('builtin/'):
                break
        tex, elements, ao = {}, None, True
        for m in reversed(chain):
            tex.update(m.get('textures', {}))
            if 'elements' in m:
                elements = m['elements']
            if 'ambientocclusion' in m:
                ao = m['ambientocclusion']

        def res(v, depth=0):
            while v.startswith('#') and depth < 10:
                v = tex.get(v[1:], 'missingno')
                depth += 1
            return v.split(':')[-1]
        textures = {k: res(v) for k, v in tex.items()}
        out = {'textures': textures, 'elements': elements or [], 'ao': ao}
        self._model[ref] = out
        return out

    def texture(self, name):
        """16x16 RGBA (first frame of an animated strip)."""
        if name not in self._img:
            b = self.read('assets/minecraft/textures/%s.png' % name)
            if b is None:
                img = Image.new('RGBA', (16, 16), (255, 0, 255, 255))
            else:
                img = Image.open(io.BytesIO(b)).convert('RGBA')
                w = img.width
                img = img.crop((0, 0, w, w)).resize((16, 16), Image.NEAREST)
            self._img[name] = img
        return self._img[name]


def match_when(when, props):
    if 'OR' in when:
        return any(match_when(w, props) for w in when['OR'])
    if 'AND' in when:
        return all(match_when(w, props) for w in when['AND'])
    for k, v in when.items():
        if str(props.get(k, '')) not in str(v).split('|'):
            return False
    return True


def variants(assets, name, props):
    """[(model ref, x, y, uvlock)] for a state; props missing from the state match any value."""
    bs = assets.blockstate(name)
    if bs is None:
        return []
    out = []
    if 'variants' in bs:
        best, bestScore = None, -1
        for key, v in bs['variants'].items():
            ok, score = True, 0
            if key:
                for kv in key.split(','):
                    k, val = kv.split('=')
                    if k in props:
                        if props[k] != val:
                            ok = False
                            break
                        score += 1
            if ok and score > bestScore:
                best, bestScore = v, score
        if best is not None:
            v = best[0] if isinstance(best, list) else best
            out.append((v['model'], v.get('x', 0), v.get('y', 0), v.get('uvlock', False)))
    else:
        for part in bs.get('multipart', []):
            if 'when' not in part or match_when(part['when'], props):
                v = part['apply'][0] if isinstance(part['apply'], list) else part['apply']
                out.append((v['model'], v.get('x', 0), v.get('y', 0), v.get('uvlock', False)))
    return out


def opposite_face(f):
    return {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east', 'up': 'down', 'down': 'up'}[f]


def rot_point(p, axis, ang, origin):
    if ang == 0:
        return p
    a = math.radians(ang)
    c, s = math.cos(a), math.sin(a)
    x, y, z = p[0] - origin[0], p[1] - origin[1], p[2] - origin[2]
    if axis == 'x':
        y, z = y * c - z * s, y * s + z * c
    elif axis == 'y':
        x, z = x * c + z * s, -x * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return (x + origin[0], y + origin[1], z + origin[2])


def block_rot(p, rx, ry):
    x, y, z = p
    for _ in range((rx // 90) % 4):          # up -> north (x=90 turns a north front down)
        y, z = z, 16 - y
    for _ in range((ry // 90) % 4):          # north -> east, clockwise from above
        x, z = 16 - z, x
    return (x, y, z)


def dir_rot(d, rx, ry):
    v = DIRV[d]
    p = block_rot((8 + v[0], 8 + v[1], 8 + v[2]), rx, ry)
    w = (round(p[0] - 8), round(p[1] - 8), round(p[2] - 8))
    for k, vv in DIRV.items():
        if vv == w:
            return k
    return d


def face_quad(f, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {
        'north': [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)],
        'south': [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
        'west': [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
        'east': [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
        'up': [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        'down': [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
    }[f]


def default_uv(f, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {'north': [16 - x1, 16 - y1, 16 - x0, 16 - y0], 'south': [x0, 16 - y1, x1, 16 - y0],
            'west': [z0, 16 - y1, z1, 16 - y0], 'east': [16 - z1, 16 - y1, 16 - z0, 16 - y0],
            'up': [x0, z0, x1, z1], 'down': [x0, 16 - z1, x1, 16 - z0]}[f]


def tint_for(name, tex):
    n = name.split(':')[1]
    if n in ('grass_block', 'grass', 'tall_grass', 'fern', 'large_fern', 'vine', 'sugar_cane'):
        return TINT['grass']
    if n == 'spruce_leaves':
        return TINT['spruce']
    if n == 'birch_leaves':
        return TINT['birch']
    if n.endswith('_leaves') and n not in ('azalea_leaves', 'flowering_azalea_leaves', 'cherry_leaves'):
        return TINT['foliage']
    if n == 'lily_pad':
        return TINT['lily']
    if 'stem' in n:
        return TINT['stem']
    return (255, 255, 255)


class Scene:
    def __init__(self, assets):
        self.a = assets
        self.blocks = {}
        self.tex_index = {}
        self.opaque_cache = {}
        self.geo = {'solid': [], 'blend': []}

    def tex(self, name):
        if name not in self.tex_index:
            self.tex_index[name] = len(self.tex_index)
        return self.tex_index[name]

    def add(self, x, y, z, state):
        name, props = parse_state(state)
        if name in MOD_STANDIN:
            name, props = MOD_STANDIN[name], {}
        elif name.startswith('create:') or name.startswith('createbigcannons:'):
            n = name.split(':')[1]
            if 'window_pane' in n:
                name, props = 'minecraft:glass_pane', {}
            elif 'window' in n:
                name, props = 'minecraft:glass', {}
            else:
                name, props = 'minecraft:iron_block', {}
        if name.split(':')[1] in SKIP:
            self.blocks.pop((x, y, z), None)
            return
        self.blocks[(x, y, z)] = (name, props)

    def family(self, name):
        n = name.split(':')[1]
        if n.endswith('_pane') or n == 'iron_bars':
            return 'pane'
        if n.endswith('_fence') or n.endswith('_fence_gate'):
            return 'fence'
        if n.endswith('_wall') and not n.endswith('_banner') and not n.endswith('_sign') and 'torch' not in n:
            return 'wall'
        return None

    def full(self, pos):
        b = self.blocks.get(pos)
        if b is None:
            return False
        name = b[0]
        if name not in self.opaque_cache:
            n = name.split(':')[1]
            ok = False
            vs = variants(self.a, name, {})
            if len(vs) == 1:
                m = self.a.model(vs[0][0])
                els = m['elements']
                if len(els) == 1 and els[0]['from'] == [0, 0, 0] and els[0]['to'] == [16, 16, 16] and 'rotation' not in els[0]:
                    ok = not any(t in n for t in ('glass', 'leaves', 'ice', 'slime', 'honey', 'spawner', 'barrier', 'water', 'lava'))
            self.opaque_cache[name] = ok
        return self.opaque_cache[name]

    def connect(self, pos, name, props):
        fam = self.family(name)
        if fam is None:
            return props
        props = dict(props)
        x, y, z = pos
        for d in HORIZ:
            v = DIRV[d]
            nb = self.blocks.get((x + v[0], y, z + v[2]))
            c = nb is not None and (self.family(nb[0]) == fam or self.full((x + v[0], y, z + v[2])) or
                                    (fam == 'pane' and self.family(nb[0]) == 'pane'))
            if fam == 'wall':
                props[d] = 'low' if c else 'none'
            else:
                props[d] = 'true' if c else 'false'
        if fam == 'wall':
            straight = (props['north'] != 'none' and props['south'] != 'none' and props['east'] == 'none' and props['west'] == 'none') or \
                       (props['east'] != 'none' and props['west'] != 'none' and props['north'] == 'none' and props['south'] == 'none')
            props['up'] = 'false' if straight and (x, y + 1, z) not in self.blocks else 'true'
        return props

    # blocks the outside air flows through (exterior mode): small or open shapes, not glass, doors or full blocks
    PASS = ('carpet', 'flower', 'tulip', 'poppy', 'daisy', 'allium', 'bluet', 'cornflower', 'fern', 'grass', 'sapling', 'lantern',
            'chain', 'tripwire', 'banner', 'sign', 'rod', 'button', 'pressure_plate', 'rail', 'fence', 'wall', 'iron_bars', 'trapdoor',
            'slab', 'stairs', 'potted', 'flower_pot', 'wheat', 'carrots', 'potatoes', 'beetroots', 'torch', 'leaves', 'campfire', 'lily')

    def exterior(self):
        """Positions whose air is reachable from outside the scene's box without passing glass, doors or solid blocks."""
        from collections import deque
        xs = [p[0] for p in self.blocks]; ys = [p[1] for p in self.blocks]; zs = [p[2] for p in self.blocks]
        x0, x1, y0, y1, z0, z1 = min(xs) - 1, max(xs) + 1, min(ys) - 1, max(ys) + 1, min(zs) - 1, max(zs) + 1
        def passable(p):
            b = self.blocks.get(p)
            if b is None:
                return True
            n = b[0].split(':')[1]
            if 'glass' in n or 'door' in n and 'trapdoor' not in n:
                return False
            return any(k in n for k in self.PASS) and not self.full(p)
        seen = set()
        q = deque()
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                q.append((x, y1, z))
                seen.add((x, y1, z))
        while q:
            x, y, z = q.popleft()
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                p = (x + dx, y + dy, z + dz)
                if p in seen or not (x0 <= p[0] <= x1 and y0 <= p[1] <= y1 and z0 <= p[2] <= z1):
                    continue
                if passable(p):
                    seen.add(p)
                    q.append(p)
        return seen

    def build(self, exterior=False):
        out = self.exterior() if exterior else None
        for pos, (name, props) in self.blocks.items():
            if out is not None:
                x, y, z = pos
                if pos not in out and not any((x + d[0], y + d[1], z + d[2]) in out for d in DIRV.values()):
                    continue
                n = name.split(':')[1]
                if n.endswith('glass_pane') or n == 'glass':     # dark rooms behind the glass
                    for f, d in DIRV.items():
                        if d[1] == 0 and (x - d[0], y, z - d[2]) not in out and (x - d[0], y, z - d[2]) not in self.blocks:
                            el = {'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {opposite_face(f): {'texture': '#t'}}}
                            back = (x - d[0], y, z - d[2])
                            self.element(back, el, {'t': 'block/gray_concrete'}, 0, 0, (90, 90, 95), 'minecraft:x')
            self.emit(pos, name, props)

    def emit(self, pos, name, props):
        n = name.split(':')[1]
        if n in ('water', 'bubble_column'):
            return self.fluid(pos, 'block/water_still', TINT['water'])
        if n == 'lava':
            return self.fluid(pos, 'block/lava_still', (255, 255, 255))
        props = self.connect(pos, name, props)
        vs = variants(self.a, name, props)
        if props.get('waterlogged') == 'true':
            self.fluid(pos, 'block/water_still', TINT['water'])
        if not vs or all(not self.a.model(v[0])['elements'] for v in vs):
            return self.entity_block(pos, name, props, vs)
        tint = tint_for(name, None)
        for ref, rx, ry, _ in vs:
            m = self.a.model(ref)
            for el in m['elements']:
                self.element(pos, el, m['textures'], rx, ry, tint, name)

    def element(self, pos, el, textures, rx, ry, tint, name):
        a, b = el['from'], el['to']
        r = el.get('rotation')
        shade = el.get('shade', True)
        for f, face in el.get('faces', {}).items():
            cf = face.get('cullface')
            if cf:
                cf = dir_rot(cf, rx, ry)
                v = DIRV[cf]
                nb = (pos[0] + v[0], pos[1] + v[1], pos[2] + v[2])
                if self.full(nb):
                    continue
                other = self.blocks.get(nb)
                if other is not None and other[0] == name and ('glass' in name or 'leaves' in name or 'ice' in name):
                    continue
            quad = face_quad(f, a, b)
            if r:
                quad = [rot_point(p, r['axis'], r['angle'], r['origin']) for p in quad]
            quad = [block_rot(p, rx, ry) for p in quad]
            uv = face.get('uv') or default_uv(f, a, b)
            corners = [(uv[0], uv[1]), (uv[2], uv[1]), (uv[2], uv[3]), (uv[0], uv[3])]
            k = (face.get('rotation', 0) // 90) % 4
            corners = [corners[(i + k) % 4] for i in range(4)]
            t = face.get('texture', '#missing')
            tname = textures.get(t[1:], 'block/stone') if t.startswith('#') else t.split(':')[-1]
            # normal for shading
            e1 = [quad[1][i] - quad[0][i] for i in range(3)]
            e2 = [quad[3][i] - quad[0][i] for i in range(3)]
            nx, ny, nz = e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0]
            ln = math.sqrt(nx * nx + ny * ny + nz * nz) or 1
            nx, ny, nz = nx / ln, ny / ln, nz / ln
            if not shade:
                s = 1.0
            else:
                s = 0.5 * nx * nx + 0.8 * nz * nz + 0.6 * nx * nx * 0 + (1.0 if ny > 0 else 0.5) * ny * ny
                s = 0.6 * nx * nx + 0.8 * nz * nz + (1.0 if ny > 0 else 0.5) * ny * ny
            col = tint if 'tintindex' in face else (255, 255, 255)
            col = (int(col[0] * s), int(col[1] * s), int(col[2] * s))
            layer = 'blend' if self.translucent(tname) else 'solid'
            ti = self.tex(tname)
            g = self.geo[layer]
            for i in (0, 1, 2, 0, 2, 3):
                p = quad[i]
                u, v = corners[i]
                g.append((pos[0] + p[0] / 16, pos[1] + p[1] / 16, pos[2] + p[2] / 16, ti, u, v, col))

    def translucent(self, tname):
        n = tname.split('/')[-1]
        return n in ('water_still', 'water_flow', 'ice', 'slime_block', 'honey_block_side', 'honey_block_top') or \
            n.endswith('stained_glass') or n.endswith('stained_glass_pane_top')

    def fluid(self, pos, tex, tint):
        x, y, z = pos
        top = 14 if self.blocks.get((x, y + 1, z), ('', {}))[0].split(':')[-1] != 'water' else 16
        el = {'from': [0, 0, 0], 'to': [16, top, 16], 'faces': {}}
        for f in FACES:
            v = DIRV[f]
            nb = self.blocks.get((x + v[0], y + v[1], z + v[2]))
            if nb is not None and (nb[0].split(':')[1] == 'water' or self.full((x + v[0], y + v[1], z + v[2]))):
                continue
            el['faces'][f] = {'texture': '#t', 'tintindex': 0}
        self.element(pos, el, {'t': tex.split(':')[-1]}, 0, 0, tint, 'minecraft:water')

    def entity_block(self, pos, name, props, vs):
        """Blocks the game draws with a block-entity renderer (beds, banners, signs, chests, heads): plain boxes."""
        n = name.split(':')[1]
        facing = props.get('facing', 'north')
        ry = {'north': 0, 'east': 90, 'south': 180, 'west': 270}.get(facing, 0)
        dye = next((d for d in sorted(DYE, key=len, reverse=True) if n.startswith(d + '_')), 'white')
        wool = {'t': 'block/%s_wool' % dye, 'p': 'block/oak_planks'}
        if n.endswith('_bed'):
            el = {'from': [0, 3, 0], 'to': [16, 9, 16], 'faces': {f: {'texture': '#t' if f == 'up' else '#p'} for f in FACES}}
            if props.get('part') == 'head':
                wool['t'] = 'block/white_wool'
            return self.element(pos, el, wool, 0, ry, (255, 255, 255), name)
        if n.endswith('_wall_banner'):
            el = {'from': [1, -14, 15], 'to': [15, 14, 16], 'faces': {f: {'texture': '#t'} for f in FACES}}
            return self.element(pos, el, wool, 0, (ry + 180) % 360, (255, 255, 255), name)
        if n.endswith('_banner'):
            rot = int(props.get('rotation', 0)) * 22.5
            el = {'from': [1, 2, 7.5], 'to': [15, 30, 8.5], 'faces': {f: {'texture': '#t'} for f in FACES},
                  'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': 0}}
            self.element(pos, el, wool, 0, int(round(rot / 90.0)) * 90 % 360, (255, 255, 255), name)
            pole = {'from': [7, 0, 7], 'to': [9, 30, 9], 'faces': {f: {'texture': '#p'} for f in FACES}}
            return self.element(pos, pole, wool, 0, 0, (255, 255, 255), name)
        wood = next((w for w in ('dark_oak', 'oak', 'spruce', 'birch', 'jungle', 'acacia', 'mangrove', 'cherry', 'crimson', 'warped', 'bamboo') if n.startswith(w)), 'oak')
        planks = {'t': 'block/%s_planks' % wood}
        if n.endswith('_wall_sign') or n.endswith('_wall_hanging_sign'):
            el = {'from': [0, 4.5, 14], 'to': [16, 12.5, 16], 'faces': {f: {'texture': '#t'} for f in FACES}}
            return self.element(pos, el, planks, 0, (ry + 180) % 360, (255, 255, 255), name)
        if n.endswith('_sign') or n.endswith('_hanging_sign'):
            el = {'from': [0, 7, 7.25], 'to': [16, 15, 8.75], 'faces': {f: {'texture': '#t'} for f in FACES}}
            self.element(pos, el, planks, 0, 0, (255, 255, 255), name)
            post = {'from': [7.25, 0, 7.25], 'to': [8.75, 7, 8.75], 'faces': {f: {'texture': '#t'} for f in FACES}}
            return self.element(pos, post, planks, 0, 0, (255, 255, 255), name)
        if 'chest' in n or 'shulker' in n:
            el = {'from': [1, 0, 1], 'to': [15, 14, 15], 'faces': {f: {'texture': '#t'} for f in FACES}}
            return self.element(pos, el, {'t': 'block/oak_planks' if 'chest' in n else 'block/purpur_block'}, 0, 0, (255, 255, 255), name)
        if 'head' in n or 'skull' in n:
            el = {'from': [4, 0, 4], 'to': [12, 8, 12], 'faces': {f: {'texture': '#t'} for f in FACES}}
            return self.element(pos, el, {'t': 'block/bone_block_side'}, 0, 0, (255, 255, 255), name)
        if n == 'decorated_pot':
            el = {'from': [1, 0, 1], 'to': [15, 16, 15], 'faces': {f: {'texture': '#t'} for f in FACES}}
            return self.element(pos, el, {'t': 'block/terracotta'}, 0, 0, (255, 255, 255), name)
        # anything else without elements: its particle texture on a full box
        tex = 'block/' + n
        if vs:
            tex = self.a.model(vs[0][0])['textures'].get('particle', tex)
        el = {'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': {f: {'texture': '#t'} for f in FACES}}
        self.element(pos, el, {'t': tex}, 0, 0, (255, 255, 255), name)

    def write(self, out_dir):
        os.makedirs(out_dir, exist_ok=True)
        n = len(self.tex_index)
        cols = max(1, int(math.ceil(math.sqrt(n))))
        size = 16 * cols
        atlas = Image.new('RGBA', (size, size), (0, 0, 0, 0))
        for name, i in self.tex_index.items():
            atlas.paste(self.a.texture(name), ((i % cols) * 16, (i // cols) * 16))
        atlas.save(os.path.join(out_dir, 'atlas.png'))
        mins = [min(v[k] for g in self.geo.values() for v in g) for k in range(3)] if any(self.geo.values()) else [0, 0, 0]
        maxs = [max(v[k] for g in self.geo.values() for v in g) for k in range(3)] if any(self.geo.values()) else [1, 1, 1]
        meta = {'bounds': [mins, maxs], 'layers': {}}
        CHUNK = 600000                 # vertices per file: the browser draws one file at a time
        for old in os.listdir(out_dir):
            if old.startswith('scene'):
                os.remove(os.path.join(out_dir, old))
        for layer, verts in self.geo.items():
            files = []
            for c0 in range(0, len(verts), CHUNK):
                buf = bytearray()
                for (x, y, z, ti, u, v, col) in verts[c0:c0 + CHUNK]:
                    tu = ((ti % cols) * 16 + u) / size
                    tv = ((ti // cols) * 16 + v) / size
                    buf += struct.pack('<5f4B', x, y, z, tu, tv, col[0], col[1], col[2], 255)
                name = 'scene-%s-%d.bin' % (layer, len(files))
                with open(os.path.join(out_dir, name), 'wb') as f:
                    f.write(buf)
                files.append({'file': name, 'count': min(CHUNK, len(verts) - c0)})
            meta['layers'][layer] = files
        with open(os.path.join(out_dir, 'meta.json'), 'w') as f:
            json.dump(meta, f)
        return meta


def read_blocks(path):
    op = gzip.open if path.endswith('.gz') else open
    with op(path, 'rt', encoding='utf-8') as f:
        for line in f:
            p = line.split(None, 3)
            if len(p) == 4:
                yield int(p[0]), int(p[1]), int(p[2]), p[3].strip()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--assets', required=True)
    ap.add_argument('--blocks', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--view', default='iso', help='iso | iso2 | front | top, comma separated for several images')
    ap.add_argument('--size', default='1600x1000')
    ap.add_argument('--zoom', type=float, default=1.0)
    ap.add_argument('--sky', default='#b9cfe4')
    ap.add_argument('--exterior', action='store_true', help='skip what cannot be seen from outside (towns)')
    a = ap.parse_args()
    sc = Scene(Assets(a.assets))
    for x, y, z, s in read_blocks(a.blocks):
        sc.add(x, y, z, s)
    sc.build(a.exterior)
    work = os.path.splitext(a.out)[0] + '.scene'
    meta = sc.write(work)
    w, h = a.size.split('x')
    cmd = ['node', os.path.join(HERE, 'render.cjs'), work, a.out, a.view, w, h, str(a.zoom), a.sky]
    subprocess.run(cmd, check=True)
    print('rendered %s: %d blocks, %d faces, %d textures' % (a.out, len(sc.blocks), sum(c['count'] for l in meta['layers'].values() for c in l) // 6, len(sc.tex_index)))


if __name__ == '__main__':
    main()
