"""Bake the head-local FM12-inspired mask into SAM quads. Run with --check for UV and resource checks."""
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
    'a': 0x101924, 'b': 0x1f303e, 'c': 0x324756, 'd': 0x637c89,
    'h': 0x202526, 'i': 0x2c312e, 'j': 0x363b37, 'k': 0x444943,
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


# The sloping bezel covers the edge of each reflected band. The two lenses share light direction.
tile('seal', 1, 1, '43455434', '32234223', '21133112', '21233212', '21344312', '11122111')
tile('rim', 11, 1, '5655', '3113', '2322')
tile('glass', 17, 1, 'cdcc', 'baaa', '0aa0')
tile('lip', 23, 1, '444', '343', '221')
tile('valve', 28, 1, '555', '232', '344')
tile('intake', 33, 1, 'CDC', 'BAB', 'ABB')
tile('port', 38, 1, '43', '32')
tile('clasp', 42, 1, '4334', '5215', '4214', '3223')
tile('rubber', 1, 9, '4444444444', '3333333333', '2222222222', '1111111111')
tile('metal', 13, 9, '5555555555', '4444444444', '3333333333', '2222222222')
tile('strap', 25, 9, '4333443334', '2233322223')
tile('inside', 37, 9, *(['1111111111'] * 9))
tile('filter', 1, 15, 'DDDD', 'CCCC', 'BBBB')
tile('olive', 7, 15, 'DDDD', 'BBBB')
tile('grille', 13, 15, '665', '323', '343')
tile('strapedge', 18, 15, '2222222222', '2222222222')
tile('cheek', 1, 20, '3434444343', '3233443323', '2123343212', '2122232212', '1112112111')
tile('liner', 14, 20, 'kkkjjjjkkk', 'ijjiijjiji', 'khhkjjkkkh', 'kijjijkjii', 'jjkijjijkk', 'hhhhihhhih',
     'iijjiiihhi', 'iijjkkikjh', 'hiiijhihii', 'hhiijhiiih')
tile('fold', 26, 20, '3443', '4334', '3223', '2122')
tile('sealant', 32, 20, '3333333333', '2222222222', '1111111111')
tile('clamp', 45, 20, '554', '432', '212')
tile('chin', 49, 1, '343343', '325523', '312213', '123321')

icon = Image.new('RGBA', (16, 16))
paint(icon, 0, 0, [
    '................',
    '....111111......',
    '..1145555411....',
    '.155543345551...',
    '15dcc3133dcc51..',
    '14baa2122baa41..',
    '13aaa3233aaa31..',
    '.132243342231...',
    '.1343344333BDEA.',
    '..14245542BDCDCA',
    '..11223322CCABCA',
    '...1233321BBAABA',
    '....13231ABBDCA.',
    '.....111..AAAA..',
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

    # A cloth fire hood is part of the soldier attachment, so bare skin never returns at a LOD cut.
    # Vanilla players have a half-pixel outer skin. Leave that head visible between the webbing.
    reach = 4.61 if player else 4.10
    if not player:
        # Side and neck cloth. Extend the temples up to the brim, clear of the lower rear skirt.
        face('liner', [(4.1,4.77,4.1),(-4.1,4.77,4.1),(-4.1,-.15,4.1),(4.1,-.15,4.1)])
        for sign in (-1,1):
            x = sign*4.10
            for start,end,top in [(-4.1,2.97,5.905),(2.97,4.1,4.77)]:
                face('liner', [(x,top,start),(x,top,end),(x,-.15,end),(x,-.15,start)], mirrored=sign<0)
        face('inside', [(-4.1,5.905,-4.1),(4.1,5.905,-4.1),(4.1,.0,-4.1),(-4.1,.0,-4.1)])
        face('inside', [(-4.1,-.15,-4.1),(4.1,-.15,-4.1),(4.1,-.15,4.1),(-4.1,-.15,4.1)])
    # Sloping eye surround and continuous lower skirt. Straps anchor behind the hard side returns.
    front_z = -4.66
    prism(0, 2.8, front_z, 8.0, 5.67, .68, 'seal', 'sealant', .43 if near else 0, back=player)
    # The slanted eye cut rises towards each temple. Link the lower inner corners to the nose bridge.
    frame = [(-1.41,1.03), (1.18,1.36), (1.87,.91), (1.82,-.61),
             (1.15,-1.25), (-.83,-1.25), (-1.86,-.39), (-1.86,.58)]
    glass = [(-1.25,.73), (1.12,1.04), (1.55,.77), (1.51,-.49),
             (1.03,-.94), (-.71,-.94), (-1.54,-.24), (-1.54,.46)]
    for sign in (-1,1):
        center = (sign*2.09, 4.25, -5.065)
        rotation = dict(yaw=sign*8, mirror=sign<0, back=False)
        if player:
            # Back-raked, load-bearing hinge bridges the strap to the lens surround.
            prism(sign*4.23, 4.17, -4.57, 1.22, 2.14, .76, 'clamp', 'rubber', .30, sign*23)
        if not far:
            prism(*center, 4, 3, .76, 'rim', 'rubber', outline=frame, **rotation)
        simple = [(-1.75,.96),(1.74,1.22),(1.74,-1.14),(-1.22,-1.14)]
        prism(*center, 4, 3, .08 if near else (.84 if far else 0), 'glass', 'sealant',
              outline=glass if not far else simple, shift=-.045, **rotation)
    # Cross-sections share the actual sloped surfaces, including the turn under the chin.
    # The stock nose is suppressed on mask-equipped infantry. Only 1.38 px project past the head.
    # Closing the section under the chin narrows the silhouette without stretching a single UV.
    # Parallel edges on adjacent rings give planar trapezoids, even at the lower jaw corners.
    if far:
        prism(0, 1.42, -5.12, 5.38, 3.06, .53, 'chin', bevel=.60, back=False)
    else:
        sections = [(3.20,-4.77,1), (1.98,-5.11,1), (.40,-5.01,1), (-.32,-4.61,.73)]
        shape = [(-reach-.06,.78),(-3.28,.32),(-1.35,0),(1.35,0),(3.28,.32),(reach+.06,.78)]
        def loop(y,z,k):
            outline = [(k*x,y,z+k*dz) for x,dz in shape]
            return [(-k*(reach+.06),y,-2.32)] + outline + [(k*(reach+.06),y,-2.32)]
        rings = [loop(*section) for section in sections]
        for upper,lower in zip(rings,rings[1:]):
            for i in range(7):
                face('fold' if i==3 else 'cheek', [upper[i],upper[i+1],lower[i+1],lower[i]])
        for index in (0,-1):
            # The upper face returns just behind the facial seal, the lower one folds below the chin.
            ring = rings[index][1:-1]
            for a,b in zip(ring,ring[1:]):
                end = -2.32
                face('inside', [a,b,(b[0],b[1],end),(a[0],a[1],end)], mirrored=index==0)
    if player:
        prism(0, 1.50, -4.55, 9.10, 3.24, .60, 'cheek', 'rubber', .79)
    # Thin diaphragm housing follows the rake of the rubber. No protruding central tube.
    if not far:
        prism(0, 1.12, -5.29, 2.34, 1.85, .255, 'lip' if near else 'valve', 'rubber', .52, pitch=-4, back=False)
        if near:
            prism(0, 1.12, -5.325, 2.04, 1.54, .07, 'valve', 'sealant', .37, pitch=-4, back=False)
            prism(-3.13, 1.24, -5.0, 1.24, 1.26, .49, 'port', 'rubber', .34, -20, -8, back=False)
    # FM12 side-mounted canister. Socket, rolled joint, painted shell and low intake use one axis.
    # Offsets measured along the canister axis avoid a stair-step at the slanted joint.
    pos = (4.65 if not player else 4.91, .95, -5.41 if not player else -5.61)
    axis = dict(yaw=55, pitch=-15)
    if not far:
        prism(*pos, 1.76, 1.76, 1.15, 'port', 'rubber', shift=.81, back=False, **axis)
    if near:
        prism(*pos, 2.24, 2.24, .29, 'lip', 'metal', .62, shift=.78, **axis)
    prism(*pos, 2.62, 2.62, .91 if not far else 1.43, 'intake', 'filter', .74, **axis)
    if near:
        prism(*pos, 2.29, 2.29, .14, 'intake', 'olive', .61, shift=-.105, back=False, **axis)
        prism(*pos, 1.93, 1.93, .08, 'grille', 'rubber', .46, shift=-.155, back=False, **axis)
    if near:
        outer = reach+.17
        for y in [1.16, 4.12]:
            for sign in (-1,1):
                start = -outer+.12 if player else -outer-.13
                end = -2.08 if y > 3 and not player else outer-.02
                prism(sign*outer, y, (start+end)/2, end-start, .73, .29, 'strap', 'strapedge', yaw=sign*90)
            width = 8.24 if y > 3 and not player else outer*2-.04
            prism(0, y, outer+.02, width, .75, .30, 'strap', 'strapedge', yaw=180)
        prism(0, 2.67, outer+.16, 2.63, 3.78, .22, 'clasp', 'rubber', .41, 180, back=False)
    track = {'p': [], 'r': [], 's': []}
    return dict(name=['near', 'middle', 'far', 'player'][lod], cell=0, p=[0]*3, r=[0]*3,
                ready=track, launch=track, q=quads, children=[])


def verify(nodes):
    for node in nodes:
        player = node['name'] == 'player'
        xyz = [(q[i]*16, q[i+1]*(-16 if player else 16), q[i+2]*16)
               for q in node['q'] for i in range(0,32,8)]
        assert max(x for x,y,z in xyz) <= (5.8 if player else 5.55), 'filter too far outboard'
        if node['name'] != 'far':
            projection = max(-z-4 for x,y,z in xyz if abs(x)<1.33 and y<2.4)
            assert 1.25 < projection <= 2.76/2, 'valve no longer low-profile'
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
        assert 'nose' in rig  # hidden by the renderer only while a usable mask is attached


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
