"""Bake the head-local concept mask into SAM quads. Run with --check for UV and resource checks."""
from pathlib import Path
from math import cos, sin, radians, dist, sqrt
from itertools import combinations
import json
import sys

from PIL import Image

BASE = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon'
SIZE = (64, 32)
# Broad, quiet fields. The bevels carry most of the light, not scattered texture flecks.
COLOURS = {
    '.': None, '0': 0x101115, '1': 0x191a1e, '2': 0x23242a, '3': 0x2e2f35,
    '4': 0x38393e, '5': 0x48494e, '6': 0x5c5e61, '7': 0x767779,
    'a': 0x201f20, 'b': 0x2b2927, 'c': 0x353332, 'd': 0x414042, 'e': 0x56585a,
    'A': 0x2e3027, 'B': 0x404436, 'C': 0x535743, 'D': 0x696c51, 'E': 0x808165,
}
atlas = Image.new('RGBA', SIZE)
tiles = {}


def paint(image, x, y, rows):
    for j, row in enumerate(rows):
        assert len(row) == len(rows[0]), row
        for i, key in enumerate(row):
            c = COLOURS[key]
            if c is not None:
                image.putpixel((x + i, y + j), (c >> 16, c >> 8 & 255, c & 255, 255))


def tile(name, x, y, *rows):
    tiles[name] = (x + len(rows[0]) / 2, y + len(rows) / 2, len(rows[0]), len(rows))
    paint(atlas, x, y, rows)


# Flat swatches are sampled at native density, including sub-pixel recessed edges.
tile('rubber', 1, 1, *(['3'*10]*6))
tile('inside', 13, 1, *(['1'*10]*6))
tile('seal', 25, 1, *(['2'*10]*6))
tile('light', 37, 1, *(['4'*6]*4))
tile('frame', 45, 1, '7777', '6666', '6666', '5555')
tile('dark', 51, 1, *(['0'*4]*4))
tile('glass', 57, 1, 'edc', 'dcb', 'cba')
tile('skirt', 1, 9, *(['2'*10]*10))
tile('bridge', 13, 9, '4444', '4444', '3333', '3333')
tile('diaphragm', 19, 9, '444', '333', '333')
tile('vent', 24, 9, '55', '44')
tile('strap', 28, 9, '2222222222', '1111111111')
tile('middle_valve', 40, 9, '444', '121', '333')
tile('clasp', 53, 9, '444', '333', '333', '222')
tile('can', 13, 15, 'DDDD', 'CCCC', 'CCCC', 'BBBB')
tile('cap', 19, 15, 'CCC', 'BBB', 'BBB')
tile('socket', 24, 15, 'BB', 'AA')
tile('olive', 28, 15, *(['C'*5]*4))
tile('lip', 35, 15, *(['D'*5]*4))
tile('groove', 42, 15, *(['B'*5]*4))
tile('far', 49, 15, '4444', '3333', '2222', '1441')
tile('far_lens', 55, 15, '7666', '6dc5', '5cb5', '5555')

icon = Image.new('RGBA', (16, 16))
paint(icon, 0, 0, [
    '................',
    '...11111111.....',
    '..1222222221....',
    '.17777177771....',
    '16edc616edc61...',
    '16cbb616cbb61...',
    '16cba545cba61...',
    '1255544455521...',
    '12334333432CDEA.',
    '1252343432CDDCBA',
    '.16223032ACDCBBA',
    '..1123032ABCBBAA',
    '....15451.ABBAA.',
    '....14041..AAA..',
    '.....111........',
    '................',
])


def unit_normal(points):
    a, b, c = points[:3]
    u, v = ([k - j for k, j in zip(p[:3], a[:3])] for p in [b, c])
    n = [u[i-2]*v[i-1] - u[i-1]*v[i-2] for i in range(3)]
    mag = sqrt(sum(x*x for x in n))
    return [x/mag for x in n]


def bake(lod):
    player = lod == 3
    near = player or lod == 0
    far = lod == 2
    quads = []

    def face(tile_id, points, coords=None, mirrored=False):
        # Rigid unwrap in model-pixel units. Also works for a tapered, tilted planar quad.
        tx, ty, width, height = tiles[tile_id]
        if coords is None:
            axis = [b-a for a,b in zip(points[0], points[1])]
            ex = [x/dist(points[0],points[1]) for x in axis]
            n = unit_normal(points)
            ey = [n[i-2]*ex[i-1] - n[i-1]*ex[i-2] for i in range(3)]
            coords = [[sum(a*b for a,b in zip(p,e)) for e in (ex,ey)] for p in points]
            cx, cy = [(min(vec)+max(vec))/2 for vec in zip(*coords)]
            coords = [(x-cx,y-cy) for x,y in coords]
        packed = []
        for (x,y,z), (u,v) in zip(points, coords):
            assert abs(u) <= width/2+1e-8 and abs(v) <= height/2+1e-8, (tile_id, u, v)
            packed.append([x/16, (-y if player else y)/16, z/16, (tx+u)/SIZE[0], (ty+v)/SIZE[1]])
        if player != mirrored:
            packed.reverse()
        normal = unit_normal(packed)
        quads.append([round(t, 8) for v in packed for t in v+normal])

    def prism(x, y, z, w, h, depth, front, side='rubber', bevel=0, yaw=0, pitch=0,
              back=True, outline=None, mirror=False, shift=0):
        # Pitch rotates the entire fitting including its rear socket. Never project UVs onto the head.
        c, s = cos(radians(yaw)), sin(radians(yaw))
        co, si = cos(radians(pitch)), sin(radians(pitch))

        def point(u, v, d):
            if mirror:
                u = -u
            d += shift
            return (x+u*c-(v*si+d*co)*s, y+v*co-d*si, z+u*s+(v*si+d*co)*c)

        a, b, k = w/2, h/2, bevel
        if outline:
            ring = outline
        elif k:
            assert a > k and b > k
            ring = [(-a+k,b), (a-k,b), (a,b-k), (a,-b+k), (a-k,-b), (-a+k,-b), (-a,-b+k), (-a,b-k)]
        else:
            ring = [(-a,b), (a,b), (a,-b), (-a,-b)]
        caps = [(7,0,1,2), (7,2,3,6), (6,3,4,5)] if len(ring)==8 else [(0,1,2,3)]
        for cap in caps:
            xy = [ring[i] for i in cap]
            uv = [(-u if mirror else u, -v) for u,v in xy]
            face(front, [point(u,v,0) for u,v in xy], uv, mirror)
            if back:
                face('inside', [point(u,v,depth) for u,v in reversed(xy)], uv[::-1], mirror)
        if depth:
            for p,q in zip(ring, ring[1:]+ring[:1]):
                face(side, [point(*q,0),point(*p,0),point(*p,depth),point(*q,depth)], mirrored=mirror)

    # Start at the brim. A short return on each temple ends ahead of the ear cup.
    # Keep the side panels short to leave the head visible under the straps.
    reach = 4.63 if player else 4.10
    prism(0, 3.02, -4.68, 8, 5.66, .72, 'rubber', 'seal', .65 if not far else 0, back=player)
    for sign in (-1,1):
        if player:
            prism(sign*4.12, 3.11, -4.57, 1.03, 4.88, .65, 'seal', 'rubber', .36, sign*16)
        # Dark, quiet cheek planes, set back from the centre line on either side.
        if not far:
            prism(sign*2.61, 1.36, -5.00, 3.16, 2.47, .97, 'rubber', 'seal', .48, sign*19, back=False)
        prism(sign*reach, 3.08, -3.36, 2.32, 4.95, .27, 'seal', 'rubber', .36 if near else 0,
              sign*90, back=player)

    # Distinct bevelled, almost square eye frames. Reserve the inside corner for the bridge.
    surround = [(-1.39,1.60),(1.35,1.60),(1.79,1.16),(1.79,-1.11),
                (1.33,-1.60),(-.86,-1.60),(-1.79,-.67),(-1.79,1.20)]
    rim = [(-1.32,1.47),(1.27,1.47),(1.65,1.10),(1.65,-1.03),
           (1.25,-1.46),(-.80,-1.46),(-1.65,-.61),(-1.65,1.14)]
    lens = [(-1.10,1.15),(1.03,1.15),(1.30,.91),(1.30,-.86),
            (1.02,-1.15),(-.68,-1.15),(-1.30,-.52),(-1.30,.92)]
    for sign in (-1,1):
        center = (sign*2.015,4.15,-5.13)
        rotation = dict(yaw=sign*6.5, mirror=sign<0, back=False)
        if not far:
            if near:
                prism(*center, 4, 4, .74, 'seal', 'seal', outline=surround, shift=.12, **rotation)
            prism(*center, 4, 4, .16 if near else .89, 'frame', 'light', outline=rim, **rotation)
            prism(*center, 3, 3, .056 if near else 0, 'glass', 'inside', outline=lens, shift=-.035, **rotation)
        else:
            prism(*center, 3.30, 3, .92, 'far_lens', 'seal', **rotation)

    # The bridge widens as it slopes down from between the two lenses. Each band consists
    # of a trapezoid, bevels and a pair of returns. Parallel horizontal edges keep UVs rigid.
    if not far:
        rings = []
        for y,half,z in [(3.78,.24,-5.29),(2.43,1.14,-5.98),(.21,1.31,-5.89),(-.52,.85,-5.32)]:
            rings.append([(-half-.34,y,-4.51),(-half-.34,y,z+.28),(-half,y,z),
                          (half,y,z),(half+.34,y,z+.28),(half+.34,y,-4.51)])
        for level,(above,below) in enumerate(zip(rings, rings[1:])):
            for edge,mat in enumerate(('seal','rubber','bridge' if level==0 else 'rubber','rubber','seal')):
                face(mat, [above[edge],above[edge+1],below[edge+1],below[edge]])
        for top,row in [(True,rings[0]),(False,rings[-1])]:
            for ids in [(1,2,3,4),(0,1,4,5)]:
                face('seal', [row[i] for i in ids], mirrored=top)
    else:
        prism(0, 1.44, -5.98, 3.10, 3.78, 1.45, 'far', 'seal', .67, back=False)
    if not far:
        # Octagonal speech diaphragm. The slots and the smaller square outlet are separate steps.
        prism(0, 1.46, -6.25, 2.55, 2.45, .47, 'light' if near else 'middle_valve', 'seal', .70, back=False)
        if near:
            prism(0, 1.46, -6.30, 2.15, 2.05, .085, 'diaphragm', 'inside', .57, back=False)
            for y in [1.88,1.31]:
                for x in [-.57,0,.57]:
                    prism(x, y, -6.319, .38, .29, 0, 'inside', back=False)
        prism(0, .01, -6.48, 1.72, 1.31, .91, 'vent', 'seal', .14 if near else 0, pitch=10, back=False)
        prism(0, .01, -6.48, 1.07, .69, .075 if near else 0, 'inside', 'rubber', pitch=10, shift=-.048, back=False)
        if near:
            prism(0, .01, -6.48, .60, .34, 0, 'dark', pitch=10, shift=-.06, back=False)
        prism(-2.86, 1.42, -5.46, 1.53, 1.52, .73, 'frame', 'light', .19, -19, -6, back=False)
        prism(-2.86, 1.42, -5.46, .83, .82, 0, 'inside', yaw=-19, pitch=-6, shift=-.03, back=False)

    # Concentric collars on an eight-sided canister. The longitudinal facets carry the light.
    pos = (4.92 if not player else 5.09, 1.11, -6.09)
    axis = dict(yaw=54, pitch=-16)
    if not far:
        prism(*pos, 1.88, 1.88, 1.13, 'light', 'seal', .30, shift=1.49, back=False, **axis)
    prism(*pos, 3.18, 3.18, 1.63 if not far else 2.16, 'can', 'olive', .90, **axis)
    if near:
        for shift,edge,mat,depth in [(-.11,3.26,'lip',.24),(.64,3.25,'groove',.23),(1.38,3.26,'lip',.22)]:
            prism(*pos, edge, edge, depth, 'can', mat, .92, shift=shift, **axis)
        prism(*pos, 2.57, 2.57, .10, 'cap', 'groove', .69, shift=-.18, back=False, **axis)
        prism(*pos, 1.31, 1.31, .05, 'socket', 'groove', .34, shift=-.21, back=False, **axis)

    # A short charcoal facing behind the headset. Keep the lower jaw, temple and neck
    # open to the original head colour. The player wears just the two elastic bands.
    if not player:
        for sign in (-1,1):
            x = sign*4.035
            face('skirt', [(x,4.71,-2.34),(x,4.71,4.035),(x,1.91,4.035),(x,1.91,-2.34)],
                 mirrored=sign<0)
        face('skirt', [(4.035,4.71,4.035),(-4.035,4.71,4.035),(-4.035,1.91,4.035),(4.035,1.91,4.035)])
    # The upper webbing passes under the headset. Avoid protruding through the ear pads.
    outer = reach+.13
    for sign in (-1,1):
        if far:
            x = 4.05*sign
            face('strap', [(x,1.99,-3.96),(x,1.99,4.05),(x,1.13,4.05),(x,1.13,-3.96)], mirrored=sign<0)
        else:
            prism(sign*outer, 1.56, .02, 2*outer-.04, .86, .26, 'strap', 'seal', yaw=sign*90, back=player)
        if near:
            if player:
                prism(sign*outer, 4.29, .02, 2*outer-.04, .78, .26, 'strap', 'seal', yaw=sign*90)
            else:
                prism(sign*outer, 4.29, -3.14, 2.08, .78, .26, 'strap', 'seal', yaw=sign*90, back=False)
                prism(sign*4.08, 4.29, 1.04, 6.4, .78, .1, 'strap', 'seal', yaw=sign*90, back=False)
    if far:
        face('strap', [(4.05,1.99,4.05),(-4.05,1.99,4.05),(-4.05,1.13,4.05),(4.05,1.13,4.05)])
    else:
        prism(0, 1.56, outer+.02, 2*outer-.03, .86, .26, 'strap', 'seal', yaw=180, back=player)
    if near:
        prism(0, 4.29, outer+.02, 2*(reach+.01), .78, .26, 'strap', 'seal', yaw=180, back=player)
        prism(0, 2.88, outer+.14, 2.4, 3.52, .25, 'clasp', 'seal', .45, 180, back=False)
    track = {'p': [], 'r': [], 's': []}
    return dict(name=['near', 'middle', 'far', 'player'][lod], cell=0, p=[0]*3, r=[0]*3,
                ready=track, launch=track, q=quads, children=[])


def verify(nodes):
    edges = 0
    for node in nodes:
        player = node['name'] == 'player'
        xyz = [(q[i]*16, q[i+1]*(-16 if player else 16), q[i+2]*16)
               for q in node['q'] for i in range(0,32,8)]
        assert 5.75 < max(x for x,y,z in xyz) < 6.85, 'check the cheek filter silhouette'
        assert max(y for x,y,z in xyz) < 5.91, 'brim clearance'
        if node['name'] != 'far':
            projection = max(-z-4 for x,y,z in xyz if abs(x)<1.4 and y<2.4)
            assert 2.0 < projection < 2.9, 'check the sloping nose and the exhaust step'
        err = 0.0
        for face in node['q']:
            vertices = [face[k:k+8] for k in range(0,32,8)]
            assert len(face) == 32
            normal = unit_normal(vertices)
            assert dist(normal, unit_normal(vertices[2:]+vertices[:2])) < .00001, 'folded quad'
            for v in vertices:
                assert dist(v[5:],normal) < 1e-5
                assert 0 <= v[3] <= 1 and 0 <= v[4] <= 1
            for a, b in combinations(vertices, 2):
                edges += 1
                length = dist(a[:3],b[:3])*16
                uv = dist((a[3]*SIZE[0],a[4]*SIZE[1]), (b[3]*SIZE[0],b[4]*SIZE[1]))
                err = max(err, abs(uv-length))
                assert length > 0 and err < .000002
        print(node['name'],len(node['q']), 'quads, 16 texels/block, max edge/diagonal error',err)
    print(edges, 'edge and diagonal measurements, all layers')
    for file in (BASE/'sam_models').glob('soldier_*_rigs_hold.json'):
        def walk(nodes):
            for n in nodes:
                yield n
                yield from walk(n['children'])
        rig = {n['name']: n for n in walk(json.loads(file.read_bytes())['nodes'])}
        assert rig['head']['p'] == [0, 1.5, 0]
        assert 'nose' in rig  # hidden by the renderer only while a usable mask is attached


if __name__ == '__main__':
    target = BASE/'sam_models/gas_mask.json'
    models = {'nodes': [bake(i) for i in range(4)]}
    textures = {'entity': atlas, 'item': icon}
    verify(models['nodes'])
    if '--check' not in sys.argv:
        target.write_bytes((json.dumps(models, separators=(',', ':'))+'\n').encode())
        for folder, im in textures.items():
            im.save(BASE/'textures'/folder/'gas_mask.png')
    baked = json.loads(target.read_bytes())
    assert baked == models
    for folder, im in textures.items():
        actual = Image.open(BASE/'textures'/folder/'gas_mask.png')
        assert im.size == actual.size and im.tobytes() == actual.tobytes()
        print(folder, im.size, len(im.getcolors()), 'colors including transparency')
