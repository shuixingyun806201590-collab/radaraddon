"""Build and verify the eight static turret ring appearances. Units here are texels."""
import json
import math
import sys
from itertools import product
from pathlib import Path

import numpy as np
from PIL import Image, ImageColor

ROOT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon'
BLOCK = ROOT / 'models/block'
SIZE = 256
SPECS = {2: (.88, .56), 3: (1.34, .90), 4: (1.80, 1.24), 5: (2.26, 1.58)}
HEIGHTS = {'half': 8, 'full': 16}
SIDE = {7: 210, 15: 231}
PAINT = {
    'green': ('626c4b', '3b422c', '89936d', '50593c', '747f5a'),
    'tan': ('c2a77a', '866f4a', 'dfc89f', 'a18961', 'd6bb8d'),
}
STEEL = {
    'plate': '4b5057', 'lip': '7b828b', 'dark': '212428', 'bolt': '5e646c',
    'tooth': '393e45', 'brass': 'c8a24a', 'shine': 'e2c06a', 'liner': '2c3036',
    'mark': 'e8c438', 'edge': '393d44', 'rim': '626872', 'tip': 'f6d854',
}
PATCH = {k: (8 + 60 * (i % 4), 104 + 45 * (i // 4)) for i, k in enumerate(STEEL)}


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(text.encode('utf8'))


def declare(path, obj):
    write(path, json.dumps(obj, indent=2) + '\n')


def texture(paint):
    image = Image.new('RGB', (SIZE, SIZE))
    base, seam, stud, shadow, edge = PAINT[paint]

    def pixel(x, y, color, d=0):
        image.putpixel((x, y), tuple(v + d for v in ImageColor.getrgb('#' + color)))

    def grain(x, y):
        return (0, 2, 1, -2, -1, 1, 3, 1, -2, -3, 0)[(x // 2 + 3 * y + y // 3) % 11]

    # Flat armour. The bevel and four stud shadows remain inside each tile.
    for height, v in [(16, 8), *SIDE.items()]:
        for y in range(-4, (80 if height == 16 else height) + 4):
            for x in range(-4, 84 if height == 16 else 20):
                i, j = x % 16, y % height
                color = base
                if i == 15 or j == height - 1:
                    color = seam
                elif i == 0 or j == 0:
                    color = edge
                elif i == 14 or j == height - 2:
                    color = shadow
                if i in (2, 12) and j in (2, height - 3):
                    color = stud
                elif i in (2, 12) and j in (3, height - 2):
                    color = seam
                elif i in (3, 13) and j in (2, height - 3):
                    color = shadow
                pixel(x + 8, y + v, color, grain(x, y))
    for k, (u, v) in PATCH.items():
        for y in range(-4, 11):
            for x in range(-4, 52):
                d = grain(x, y) if k not in ('mark', 'tip') else 0
                if k == 'plate':
                    d += (0, 2, 0, 0, -2, 1)[x // 4 % 6]
                pixel(u + x, v + y, STEEL[k], d)
    image.save(ROOT / f'textures/block/turret_ring_{paint}.png')


UP = np.array([0, 1, 0])
TAU = math.tau


def radial(a):
    return np.array([math.sin(a), 0, -math.cos(a)])


class Mesh:
    def __init__(self):
        self.lines = ['mtllib turret_ring_green.mtl', 'usemtl plate']
        self.index = {'v': {}, 'vt': {}, 'vn': {}}

    def vertex(self, kind, values):
        key = ' '.join(f'{0 if abs(x) < 1e-9 else x:.9f}'.rstrip('0').rstrip('.') for x in values)
        table = self.index[kind]
        if key not in table:
            table[key] = len(table) + 1
            self.lines.append(f'{kind} {key}')
        return table[key]

    def face(self, points, towards, material, uv=None):
        p = np.array(points)
        n = np.cross(p[1] - p[0], p[2] - p[0])
        n /= np.linalg.norm(n)
        if uv is None:
            # Unfold each flat face in its own plane, one atlas pixel per model pixel.
            tangent = p[1] - p[0]
            tangent /= np.linalg.norm(tangent)
            uv = p @ np.array([tangent, np.cross(n, tangent)]).T
            uv += PATCH[material] - uv.min(axis=0)
        if n @ towards < 0:
            n, p, uv = -n, p[::-1], uv[::-1]
        assert n @ towards > 0
        ni = self.vertex('vn', n)
        ids = [f'{self.vertex("v", v/16)}/{self.vertex("vt", t/SIZE)}/{ni}'
               for v, t in zip(p, np.array(uv))]
        self.lines.append('f ' + ' '.join(ids))

    def band(self, group, section):
        self.lines.append('g ' + group)
        for i in range(16):
            a, b = radial(i*TAU/16), radial((i+1)*TAU/16)
            for (r, y, _), (s, h, mat) in zip(section, section[1:]):
                normal = (h-y)*(a+b)*.5 + (r-s)*UP
                self.face([a*r+y*UP, b*r+y*UP, b*s+h*UP, a*s+h*UP], normal, mat)

    def outer_base(self, n, radius, bore, top):
        """Outer stationary hull ring: bolted armor frame, recessed circular raceway, and brass slip-ring lining."""
        deck = top - 1
        v0 = SIDE[deck]
        half = 8 * n
        c = math.cos(TAU / 32)
        inner = bore / c
        root = (bore + min(2.25, .8 + .36 * n)) / c
        seat = deck - 4

        self.lines.append('g armor')
        for i in range(4):
            out, right = radial(i * TAU/4), radial((i+1) * TAU/4)
            for j in range(n):
                p = out * half + right * (16*j-half)
                q = p + 16*right
                self.face([p + deck*UP, q + deck*UP, q, p], out, None,
                          [(8, v0), (24, v0), (24, v0+deck), (8, v0+deck)])

        self.lines.append('g frame')
        # Top armor deck stops at outer raceway lip (radius); bottom deck stops at clear bore (inner).
        for i in range(16):
            a, b = radial(i*TAU/16), radial((i+1)*TAU/16)
            x, z = a * half / max(abs(a)), b * half / max(abs(b))
            for h, r, side in ((deck, radius, UP), (0, inner, -UP)):
                p = np.array([x, z, b*r, a*r]) + h*UP
                self.face(p, side, None, p[:, [0, 2]] + half + 8)

        # Machined recessed raceway shelf (radius -> inner) + brass lining down to y=0.
        raceway = [
            (radius, deck, None),
            (radius, top-.52, 'dark'),
            (radius-.24, top-.30, 'rim'),
            (radius-.24, seat, 'edge'),
            (root, seat, 'dark'),
            (inner+.18, seat, 'rim'),
            (inner, seat-.2, 'lip'),
            (inner, seat-.54, 'shine'),
            (inner, seat-1.88, 'brass'),
            (inner, seat-2.2, 'edge'),
            (inner, .5, 'liner'),
            (inner, 0, 'dark'),
        ]
        self.band('lining', raceway)

    def inner_rotor(self, n, radius, bore):
        """Inner rotating turret ring: steel toothed flange, bolts, and north index arrow (y=11.02..16px)."""
        top = 16
        deck = top - 1
        seat = deck - 4 + 0.02  # 11.02px: seats flush on both full (11px) and half (3px @ dy=-0.5) raceways
        c = math.cos(TAU / 32)
        root = (bore + min(2.25, .8 + .36 * n)) / c
        r_out = (radius - .24) * c - .06  # Keep every moving corner inside the fixed flats.

        # Upper rotor flange profile + flat dark steel underside
        rotor_profile = [
            (r_out, seat, None),
            (r_out, top-.52, 'dark'),
            (r_out-.22, top-.27, 'rim'),
            (root+1.23, top-.27, 'plate'),
            (root+1.08, top-.39, 'edge'),
            (root+.93, top-.39, 'dark'),
            (root+.72, top-.27, 'rim'),
            (root+.19, top-.27, 'lip'),
            (root, top-.46, 'rim'),
            (root, deck, 'tooth'),
            (root, seat, 'dark'),
            (r_out, seat, 'dark'),
        ]
        self.band('rotor', rotor_profile)

        # Inner gear teeth (8*n teeth) with clean top, front, side, and bottom faces
        self.lines.append('g teeth')
        for i in range(8*n):
            a = (i+.5)*TAU/(8*n)
            out, right = radial(a), radial(a+TAU/4)
            w = .85 if n == 2 else .97
            p, q = bore*out - w*right, bore*out + w*right
            u, v = root*out - w*right, root*out + w*right
            self.face([p+(deck-.16)*UP, q+(deck-.16)*UP, v+(deck-.16)*UP, u+(deck-.16)*UP], UP, 'plate')
            self.face([p+seat*UP, u+seat*UP, v+seat*UP, q+seat*UP], -UP, 'dark')
            for l, r, normal, mat in ((p, q, -out, 'liner'), (p, u, -right, 'tooth'),
                                      (q, v, right, 'edge')):
                self.face([l+seat*UP, r+seat*UP, r+(deck-.16)*UP, l+(deck-.16)*UP], normal, mat)

        # Fasteners + yellow north index arrow
        self.lines.append('g bolts')
        for i in range(4*n):
            a = i*TAU/(4*n)
            out, right = radial(a), radial(a+TAU/4)
            scale = c / math.cos((a % (TAU/16))-TAU/32)
            center = (r_out+root+1)*.5*scale*out
            size = min(1.55, (r_out-root-1.55)*.41)
            if not i:
                step = min(1, (r_out-root-1.65)/5.3)
                for row, width in enumerate((1, 3, 5, 1, 1)):
                    p = center + step*((2.5-row)*out - width*.5*right) + (top-.235)*UP
                    q = p + step*width*right
                    self.face([p, q, q-step*out, p-step*out], UP, 'tip' if row == 1 else 'mark')
                continue
            last = None
            for k, h, mat in ((1, top-.27, ''), (.92, top-.15, 'dark'),
                              (.72, top-.15, 'edge'), (.6, top, 'rim')):
                pts = [center + k*size*(x*right+y*out) + h*UP for x,y in
                       [(-1,-1), (1,-1), (1,1), (-1,1)]]
                if last:
                    for j in range(4):
                        self.face([last[j-1], last[j], pts[j], pts[j-1]], UP, mat)
                last = pts
            self.face(last, UP, 'bolt')


def facing_blockstate(model):
    return {
        'variants': {
            'facing=north': {'model': model},
            'facing=east': {'model': model, 'y': 90},
            'facing=south': {'model': model, 'y': 180},
            'facing=west': {'model': model, 'y': 270},
        }
    }


def item_display(n):
    def pose(rotation, span, y=0):
        return {'rotation': rotation, 'translation': [0, y, 0],
                'scale': [round(span/n, 5)] * 3}
    display = {'gui': pose([30, 45, 0], .66), 'fixed': pose([90, 0, 0], .88),
               'ground': pose([0, 0, 0], .56, 2)}
    for hand in ('right', 'left'):
        display['firstperson_' + hand + 'hand'] = pose([0, 25, 0], .52, 2)
        display['thirdperson_' + hand + 'hand'] = pose([65, 45, 0], .44, 2)
    return display


def generate():
    for paint in PAINT:
        texture(paint)
        write(BLOCK / f'turret_ring_{paint}.mtl',
              f'newmtl plate\nKa 0 0 0\nKd 1 1 1\nd 1\nmap_Kd radaraddon:block/turret_ring_{paint}\n')

    # 1. 16 Outer Hull Base Rings
    for n, style in product(SPECS, HEIGHTS):
        radius, bore = SPECS[n]
        top = HEIGHTS[style]
        name = f'turret_ring_{n}x{n}_{style}'
        mesh = Mesh()
        mesh.outer_base(n, radius*16, bore*16, top)
        write(BLOCK / (name + '.obj'), '\n'.join(mesh.lines) + '\n')
        for paint in PAINT:
            key = name + '_' + paint
            model = 'radaraddon:block/' + key
            declare(ROOT / f'blockstates/{key}.json', facing_blockstate(model))
            wrapper = {
                'loader': 'forge:obj', 'automatic_culling': False, 'flip_v': False,
                'shade_quads': True, 'ambientocclusion': False,
                'model': f'radaraddon:models/block/{name}.obj',
                'mtl_override': f'radaraddon:models/block/turret_ring_{paint}.mtl',
                'textures': {'particle': f'radaraddon:block/turret_ring_{paint}'}
            }
            if n in (3, 5):
                wrapper['transform'] = {'translation': [0.5, 0.0, 0.5]}
            declare(BLOCK / (key + '.json'), wrapper)
            item_tx = [0.5, .5 - top/32, 0.5]
            declare(ROOT / f'models/item/{key}.json', {
                'parent': model, 'transform': {'translation': item_tx}, 'display': item_display(n)
            })

    # 2. 4 Inner Rotating Turret Rings (Steel toothed rotor + north index arrow)
    for n, (radius, bore) in SPECS.items():
        name = f'turret_rotor_{n}x{n}'
        mesh = Mesh()
        mesh.inner_rotor(n, radius*16, bore*16)
        write(BLOCK / (name + '.obj'), '\n'.join(mesh.lines) + '\n')
        model = 'radaraddon:block/' + name
        declare(ROOT / f'blockstates/{name}.json', facing_blockstate(model))
        wrapper = {
            'loader': 'forge:obj', 'automatic_culling': False, 'flip_v': False,
            'shade_quads': True, 'ambientocclusion': False,
            'model': f'radaraddon:models/block/{name}.obj',
            'mtl_override': 'radaraddon:models/block/turret_ring_green.mtl',
            'textures': {'particle': 'radaraddon:block/turret_ring_green'}
        }
        if n in (3, 5):
            wrapper['transform'] = {'translation': [0.5, 0.0, 0.5]}
        declare(BLOCK / (name + '.json'), wrapper)
        item_tx = [0.5, -.34, 0.5]
        declare(ROOT / f'models/item/{name}.json', {
            'parent': model, 'transform': {'translation': item_tx}, 'display': item_display(n)
        })


def check_obj(obj_path, bore):
    arrays = {'v': [], 'vt': [], 'vn': []}
    faces = {}
    clearance = 99.0
    group = ''
    for line in obj_path.read_text().splitlines():
        kind, *fields = line.split()
        if kind in arrays:
            arrays[kind].append([float(x) for x in fields])
        elif kind == 'g':
            group = fields[0]
            faces[group] = 0
        elif kind == 'mtllib':
            assert (BLOCK / fields[0]).is_file()
        elif kind == 'f':
            faces[group] += 1
            refs = [[int(x)-1 for x in f.split('/')] for f in fields]
            p = np.array([arrays['v'][v] for v, _, _ in refs])
            assert len(p) == 4
            normal = np.array([arrays['vn'][k] for _, _, k in refs])
            edges = np.roll(p, -1, axis=0) - p
            cross = np.cross(edges, np.roll(edges, -1, axis=0))
            assert np.all((cross * normal).sum(axis=1) > 1e-10), f'{obj_path.name}: {line}'
            assert np.max(abs(edges @ normal.T)) < 1e-7
            assert abs(np.linalg.norm(normal[0])-1) < 1e-7
            uv = np.array([arrays['vt'][j] for _, j, _ in refs])
            assert np.all((uv >= 0) & (uv <= 1))
            assert np.allclose(np.linalg.norm(edges, axis=1)*16,
                               SIZE*np.linalg.norm(np.roll(uv, -1, axis=0)-uv, axis=1), atol=1e-5)
            xz = p[:, [0, 2]]
            e = edges[:, [0, 2]]
            t = -(xz*e).sum(axis=1) / np.maximum(1e-15, (e*e).sum(axis=1))
            clearance = min(clearance, np.linalg.norm(xz+np.clip(t, 0, 1)[:, None]*e, axis=1).min())
    points = np.array(arrays['v'])
    assert abs(clearance - bore) < 1e-5, f'{obj_path.name}: clearance {clearance} != bore {bore}'
    return points, faces, clearance


def check():
    for n, style in product(SPECS, HEIGHTS):
        radius, bore = SPECS[n]
        top = HEIGHTS[style]
        name = f'turret_ring_{n}x{n}_{style}'
        points, faces, clearance = check_obj(BLOCK / (name + '.obj'), bore)
        assert np.allclose(points.min(axis=0), [-n/2, 0, -n/2])
        assert np.allclose(points.max(axis=0), [n/2, (top-.30)/16, n/2])
        assert faces['armor'] == 4*n
        print(f'[OUTER] {name}: +/-{n/2:g}, y=0..{points[:,1].max():.3f}, clear={clearance:.2f}, {sum(faces.values())} quads OK')

    for n, (radius, bore) in SPECS.items():
        name = f'turret_rotor_{n}x{n}'
        points, faces, clearance = check_obj(BLOCK / (name + '.obj'), bore)
        assert faces['teeth'] == 5*8*n
        assert points[:, 1].min() >= 11.0/16 - 1e-6 and points[:, 1].max() <= 1.0 + 1e-6
        print(f'[INNER] {name}: R={np.linalg.norm(points[:,[0,2]],axis=1).max():.3f}, y={points[:,1].min():.3f}..{points[:,1].max():.3f}, clear={clearance:.2f}, {n*8} teeth, {sum(faces.values())} quads OK')


if __name__ == '__main__':
    if '--check' not in sys.argv:
        generate()
    check()
