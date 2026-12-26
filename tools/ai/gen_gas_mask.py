"""Bake the head-local S10-inspired mask into SAM quads. Run with --check for UV and resource checks."""
from pathlib import Path
from math import cos, sin, radians, dist, sqrt
from itertools import combinations
import json
import sys

from PIL import Image

BASE = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon'
SIZE = (64, 32)
# Rubber, blued steel, smoky glass, olive enamel and the recessed filter grille.
COLOURS = {
    '.': None, '0': 0x12161a, '1': 0x1d2124, '2': 0x292b2d, '3': 0x37393a,
    '4': 0x494b49, '5': 0x616360, '6': 0x787d79, '7': 0xa5aaa3,
    'a': 0x151d24, 'b': 0x24303c, 'c': 0x384552, 'd': 0x586973, 'e': 0x909c9c,
    'A': 0x282b21, 'B': 0x40422f, 'C': 0x555941, 'D': 0x70734f,
    'E': 0x90946a, 'F': 0xb6b386,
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


# The distant face reads both lenses even after the rim geometry drops out.
tile('seal', 1, 1, '45544554', '5db22db5', '3aa33aa3', '22344322', '13211231', '12100121')
tile('rim', 11, 1, '665', '402', '332')
tile('glass', 16, 1, 'db', 'aa')
tile('hood', 20, 1, '3443', '4334', '3113', '2022', '1111')
tile('valve', 26, 1, '454', '302', '222')
tile('intake', 31, 1, 'DED', 'CAC', 'BBC')
tile('port', 36, 1, '64', '31')
tile('join', 40, 1, '43', '21')
tile('clasp', 44, 1, '6446', '5235', '3223')
tile('rubber', 1, 9, '4444444444', '3333333333', '2222222222', '1111111111')
tile('metal', 13, 9, '5555555555', '4444444444', '3333333333', '2222222222')
tile('strap', 25, 9, '4333443334', '2333322223')
tile('inside', 37, 9, *(['2222222222'] * 8))
tile('filter', 1, 15, 'EEEE', 'CCCC', 'BBBB')
tile('olive', 7, 15, 'DDDD', 'BBBB')
tile('grille', 13, 15, '01', '10')
tile('strapedge', 17, 15, '2222222222', '2222222222')

icon = Image.new('RGBA', (16, 16))
paint(icon, 0, 0, [
    '................',
    '....111111......',
    '..1145555411....',
    '.156661166651...',
    '146edb45edb541..',
    '153caa34caa341..',
    '144aaa23aaa331..',
    '.1322133122210..',
    '.1243444311BDEA.',
    '..15145341DFEDCA',
    '..1213011CECABCA',
    '...111211BDCAABA',
    '....122001BCDCA.',
    '.....1111.AAAA..',
    '................',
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

    def prism(x, y, z, w, h, depth, front, side='rubber', bevel=0, yaw=0, back=True):
        # Z is the front plane, Y is measured up from the 24/16 neck joint.
        c, s = cos(radians(yaw)), sin(radians(yaw))

        def point(u, v, d):
            return [(x+u*c-d*s)/16, (y+v)*(-1 if player else 1)/16, (z+u*s+d*c)/16]

        def quad(tile_id, vertices, uv):
            if player:  # vanilla armor Y points down. Reverse winding, preserving the per-vertex UVs.
                vertices, uv = vertices[::-1], uv[::-1]
            normal = unit_normal(vertices)
            tx, ty, width, height = tiles[tile_id]
            flat = []
            for p, (u, v) in zip(vertices, uv):
                assert abs(u) <= width/2+1e-8 and abs(v) <= height/2+1e-8, (tile_id, u, v)
                flat.extend([*p, (tx+u)/SIZE[0], (ty+v)/SIZE[1], *normal])
            quads.append([round(t, 8) for t in flat])

        a, b, k = w/2, h/2, bevel
        assert a > k and b > k
        if k:
            ring = [(-a+k,b), (a-k,b), (a,b-k), (a,-b+k), (a-k,-b), (-a+k,-b), (-a,-b+k), (-a,b-k)]
            caps = [(7,0,1,2), (7,2,3,6), (6,3,4,5)]
        else:
            ring, caps = [(-a,b), (a,b), (a,-b), (-a,-b)], [(0,1,2,3)]
        for cap in caps:
            xy = [ring[i] for i in cap]
            quad(front, [point(u,v,0) for u,v in xy], [(u,-v) for u,v in xy])
            if back:
                quad('inside', [point(u,v,depth) for u,v in reversed(xy)], [(u,-v) for u,v in reversed(xy)])
        for p, q in zip(ring, ring[1:] + ring[:1]):
            # Measure the true sloped edge. No front projection or palette stretching.
            u, v = dist(p,q)/2, depth/2
            quad(side, [point(*q,0), point(*p,0), point(*p,depth), point(*q,depth)],
                 [(u,-v), (-u,-v), (-u,v), (u,v)])

    # Tight, tapered seal. Leave room under all ten helmet brims, including the night optics.
    prism(0, 2.82, -4.92, 8, 6, 1, 'seal', bevel=0 if far else .57)
    # Extend the lower facepiece around the existing villager nose on *both* infantry rigs.
    prism(0, 1.28 if player else .99, -6.23, 3.7, 3.5 if player else 4.5, 1.52, 'hood',
          bevel=0 if far else .78)
    if not far:
        for sign in [-1, 1]:
            prism(sign*2, 4.31, -5.48, 3, 2.6, .64, 'rim', 'metal', .54 if near else 0, back=False)
            prism(sign*2, 4.31, -5.57, 2, 1.82, .12, 'glass', bevel=.34 if near else 0, back=False)
        prism(0, 1.26, -6.69, 2.58, 2.56, .5, 'valve', 'metal', .69 if near else 0, back=False)
    if near:
        prism(0, 1.25, -6.76, 1.55, 1.52, .13, 'grille', 'rubber', .32, back=False)
        prism(-2.85, 1.18, -5.49, 1.44, 1.42, .62, 'port', 'metal', .19, back=False)
    # Filter slants out of the left cheek and stays below the lens. Preserve its silhouette at distance.
    prism(4.10, 1.12, -5.35, 1.88, 1.86, 1.45, 'join', 'rubber', yaw=50)
    prism(5.54, 1.12, -6.55, 3, 3, 2.10, 'intake', 'filter', 0 if far else .83, 50)
    if near:
        prism(5.66, 1.12, -6.65, 1.27, 1.27, .2, 'grille', 'olive', .34, 50, back=False)
        # Elastic upper and lower bands meet the back yoke. The player has a second skin layer.
        reach = 4.59 if player else 4.33
        for y in [1.55, 4.28]:
            for sign in [-1, 1]:
                prism(sign*reach, y, -.09, 9.16, .79, reach-3.94, 'strap', 'strapedge', yaw=sign*90)
            prism(0, y, reach, reach*2-.06, .81, reach-3.98, 'strap', 'strapedge', yaw=180)
        prism(0, 2.88, reach+.18, 2.94, 2.98, .27, 'clasp', 'metal', .51, 180, back=False)
    track = {'p': [], 'r': [], 's': []}
    return dict(name=['near', 'middle', 'far', 'player'][lod], cell=0, p=[0]*3, r=[0]*3,
                ready=track, launch=track, q=quads, children=[])


def verify(nodes):
    for node in nodes:
        err = 0.0
        for face in node['q']:
            vertices = [face[k:k+8] for k in range(0,32,8)]
            normal = unit_normal(vertices)
            for v in vertices:
                assert dist(v[5:],normal) < 1e-5
                assert 0 <= v[3] <= 1 and 0 <= v[4] <= 1
            for a, b in combinations(vertices, 2):
                length = dist(a[:3],b[:3])*16
                uv = dist((a[3]*SIZE[0],a[4]*SIZE[1]), (b[3]*SIZE[0],b[4]*SIZE[1]))
                err = max(err, abs(uv-length))
                assert length > 0 and err < .000002
        print(node['name'],len(node['q']), 'quads, 16 texels/block, max edge/diagonal error',err)
    for file in (BASE/'sam_models').glob('soldier_*_rigs_hold.json'):
        def walk(nodes):
            for n in nodes:
                yield n
                yield from walk(n['children'])
        rig = {n['name']: n for n in walk(json.loads(file.read_bytes())['nodes'])}
        assert rig['head']['p'] == [0, 1.5, 0]
        for q in rig['nose']['q']:
            for i in range(0,32,8):
                x, y, z = (t*16 for t in q[i:i+3])
                # The nose is tucked inside the hood + seal, including the beveled ends.
                assert abs(x) <= 1 and 23 <= y <= 27 and -6 <= z <= -4
                assert abs(x)+abs(y-24.99) < 1.85+2.25-.78


if __name__ == '__main__':
    target = BASE/'sam_models/gas_mask.json'
    models = {'nodes': [bake(i) for i in range(4)]}
    textures = {'entity': atlas, 'item': icon}
    if '--check' not in sys.argv:
        target.write_bytes((json.dumps(models, separators=(',', ':'))+'\n').encode())
        for folder, im in textures.items():
            im.save(BASE/'textures'/folder/'gas_mask.png')
    baked = json.loads(target.read_bytes())
    assert baked == models
    verify(baked['nodes'])
    for folder, im in textures.items():
        actual = Image.open(BASE/'textures'/folder/'gas_mask.png')
        assert im.size == actual.size and im.tobytes() == actual.tobytes()
        print(folder, im.size, len(im.getcolors()), 'colors including transparency')
