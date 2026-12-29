"""Generate the LMUR game meshes, atlas and rack block states. Requires Pillow and NumPy.

Coordinates are in sixteenths, +Y up and -Z towards the window. The hinge offsets
and stowed angles are also used by the entity renderer. Only the OBJ exporter
converts the coordinates to blocks. No second mounted-ordnance scale is applied.
"""
from pathlib import Path
from math import sin, cos, radians, sqrt, pi

import json

import numpy as np
from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon'
MESH = ASSETS / 'models/custom'
ID = 'lmur_305'
SKIN = 'radaraddon:block/' + ID
ATLAS = 128
SIGNS = ((1, 1), (-1, 1), (-1, -1), (1, -1))
SINGLE = (8, 7.4, 7.75)
SLOTS = [(14, 7.9, 7.75), (2, 7.9, 7.75), (14, -2.1, 7.75), (2, -2.1, 7.75)]
FACING = ('north', 'east', 'south', 'west')
RADIUS = 1.6
HINGE = 2.50


def atlas():
    """Paint one seamless longitudinal band per facet. All UVs use top-left V."""
    img = Image.new('RGBA', (ATLAS, ATLAS))
    d = ImageDraw.Draw(img)
    gray = ['#5e7079', '#82949d', '#9dafb6', '#b7c7ce', '#cbd8dc', '#dce8eb', '#ebf4f3']
    ink = ['#161e25', '#232e36', '#37434e', '#45545f']
    gold = ['#211422', '#38212a', '#613626', '#985126', '#c07a2f', '#e8b655', '#fff1b8']

    def strip(x, y, w, h, col):
        d.rectangle((x, y, x + w - 1, y + h - 1), fill=col)

    def pad(x, y, w, h, margin=2):
        for a in range(1, margin + 1):
            img.paste(img.crop((x, y, x+1, y+h)), (x-a, y))
            img.paste(img.crop((x+w-1, y, x+w, y+h)), (x+w-1+a, y))
            img.paste(img.crop((x-margin, y, x+w+margin, y+1)), (x-margin, y-a))
            img.paste(img.crop((x-margin, y+h-1, x+w+margin, y+h)), (x-margin, y+h-1+a))

    # Main shell, 56 pixels over 29.51 units. The two collars flanking the
    # broad band are distinct from the narrower aft motor joint.
    for i, col in enumerate((4, 4, 5, 4, 4, 3, 3, 3)):
        y = 2 + i * 8
        strip(4, y, 56, 4, gray[col])
        strip(4, y, 1, 4, gray[col + 1])
        strip(55, y, 4, 4, gray[col - 1])
        strip(59, y, 1, 4, gray[1])
        for x in (19, 33, 46):
            strip(x, y, 1, 4, ink[2 if i < 5 else 1])
            strip(x+1, y, 1, 4, gray[col+1])
        strip(25, y, 2, 4, ink[2 if i in (1, 2, 3) else 1])
        strip(26, y, 1, 4, ink[1 if i in (1, 2, 3) else 0])
        if i in (0, 4):
            strip(39, y+1, 3, 1, gray[1])
            strip(39, y+2, 2, 1, gray[2])
            strip(48, y+1, 5, 2, gray[2])
            strip(48, y+1, 5, 1, gray[5])
        if i % 2:
            strip(12, y+1, 6, 2, gray[col-1])
            strip(17, y+1, 1, 2, gray[1])
            strip(29, y+1, 2, 1, gray[col-1])
            strip(31, y+1, 1, 1, gray[1])
        pad(4, y, 56, 4)

    # Optical window: one continuous reflection across all three bevels.
    for dy in range(-12, 12):
        for dx in range(-12, 12):
            r = (dx+.5)**2 + (dy+.5)**2
            c = 1 if dy < -5 else 2 if dy < -2 else 0 if dy < 3 else 3 if dy < 8 else 5
            if r >= 92:
                c = 2 if dy < 0 else 4
            if r >= 128:
                c = 5 if dy < 0 else 3
            d.point((80+dx, 16+dy), gold[c])
    strip(72, 10, 5, 2, gold[5])
    strip(74, 9, 5, 2, gold[6])
    strip(81, 10, 2, 2, gold[5])
    strip(83, 19, 5, 1, gold[4])
    strip(83, 21, 3, 1, gold[5])
    pad(68, 4, 24, 24)

    # Small padded material chips are only sampled on thin edge faces.
    chips = [*gray, *ink, gold[2], gold[4], gold[5]]
    for i, color in enumerate(chips):
        strip(66 + 8*(i%7), 34 + 8*(i//7), 8, 8, color)

    # Wing UVs follow the actual chord. A hinge line and one inset on the
    # outer panel replace separate bolts or raised decal geometry.
    for y, w, h, base in ((70, 24, 12, 4), (90, 12, 8, 4)):
        strip(4, y, w, h, gray[base])
        strip(4, y, w, 1, gray[base+1])
        strip(4, y+h-1, w, 1, gray[1])
        strip(4+w-2, y+1, 1, h-2, gray[2])
        strip(4+w-1, y+1, 1, h-2, gray[5])
        if w == 24:
            strip(7, y+8, 20, 1, gray[1])
            strip(7, y+7, 20, 1, gray[5])
            strip(20, y+4, 3, 1, gray[2])
        pad(4, y, w, h)
    img.save(ASSETS / 'textures/block/lmur_305.png', optimize=True)


def chip(index):
    return (70 + 8*(index % 7), 38 + 8*(index // 7))


def rect(x, y, w, h):
    return [(x, y), (x+w, y), (x+w, y+h), (x, y+h)]


def face(mesh, xyz, uv, outward):
    xyz = np.asarray(xyz, dtype=float)
    if isinstance(uv, int):
        x, y = chip(uv)
        uv = rect(x-1, y-1, 2, 2)[:len(xyz)]
    uv = np.array(uv, dtype=float)
    normal = np.cross(xyz[1]-xyz[0], xyz[2]-xyz[0])
    assert len(xyz) in (3, 4) and len(xyz) == len(uv)
    assert abs(np.dot(normal, outward)) > 1e-8
    if np.dot(normal, outward) < 0:
        xyz, uv = xyz[::-1], uv[::-1]
    mesh.append((xyz, uv))


def ring(z, apothem, center=(0, 0), sides=8):
    r = apothem / cos(pi/sides)
    return np.array([(center[0]+r*cos((2*i-1)*pi/sides),
                      center[1]+r*sin((2*i-1)*pi/sides), z) for i in range(sides)])


def band(mesh, a, b, paint, inside=False):
    for i in range(len(a)):
        j = (i+1) % len(a)
        q = np.array([a[i], b[i], b[j], a[j]])
        angle = 2*pi*i/len(a)
        n = np.array([cos(angle), sin(angle), 0])
        if a[0, 0] == b[0, 0] and a[0, 2] == b[0, 2]:
            raise ValueError('empty section')
        if a[0, 2] == b[0, 2]:
            n = np.array([0, 0, 1])
        face(mesh, q, paint(i, q) if callable(paint) else paint, -n if inside else n)


def cap(mesh, a, paint, front):
    center = np.mean(a, axis=0)
    for i in range(len(a)):
        q = np.array([a[i], a[(i+1)%len(a)], center])
        face(mesh, q, paint(i, q) if callable(paint) else paint, (0, 0, -1 if front else 1))


def hull():
    mesh = []

    def glass(i, q):
        return [(80+x*8.4, 16-y*8.4) for x, y, _ in q]

    nose = [ring(z, r) for z, r in ((-15.56, .40), (-15.38, .87), (-15.02, 1.20), (-14.63, 1.36))]
    cap(mesh, nose[0], glass, True)
    for a, b in zip(nose, nose[1:]):
        band(mesh, a, b, glass)
    lip = ring(-14.58, 1.43)
    collar = ring(-14.44, 1.44)
    shell = ring(-14.18, RADIUS)
    tail = ring(15.33, RADIUS)
    band(mesh, nose[-1], lip, 13)
    band(mesh, lip, collar, 8)
    band(mesh, collar, shell, 4)
    band(mesh, shell, tail, lambda i, q: rect(4, 2+i*8, 56, 4))
    end = ring(15.56, 1.49)
    rim = ring(15.56, 1.11)
    bore = ring(14.85, .83)
    band(mesh, tail, end, 2)
    band(mesh, end, rim, 4)
    band(mesh, rim, bore, 9, inside=True)
    cap(mesh, bore, 7, False)
    return mesh


def panel(mesh, sx, sy, root, tip, thickness, canard=False):
    # Each station is (radial distance, leading Z, trailing Z).
    u = np.array((sx, sy, 0)) / sqrt(2)
    v = np.array((-sy, sx, 0)) / sqrt(2)
    coords = [(root[0], root[1]), (root[0], root[2]), (tip[0], tip[2]), (tip[0], tip[1])]
    middle = np.array([r*u + [0, 0, z] for r, z in coords])
    uv = ([(4+(z+10.1)*3.75, 98-(r-1.57)*4) for r, z in coords] if canard else
          [(4+(z-8.96)*4, 82-(r-1.57)*4.2) for r, z in coords])
    a, b = middle-v*thickness/2, middle+v*thickness/2
    face(mesh, a, uv, -v)
    face(mesh, b, uv, v)
    for i, color in enumerate((1, 2, 5, 5)):
        j = (i+1) % 4
        face(mesh, [a[i], b[i], b[j], a[j]], color, (middle[i]+middle[j])/2-middle.mean(axis=0))


def build():
    body, fins = hull(), []
    for sx, sy in SIGNS:
        panel(body, sx, sy, (1.57, -10.1, -6.95), (3.29, -8.67, -7.16), .115, True)
        panel(body, sx, sy, (1.57, 8.96, 14.51), (HINGE, 9.86, 14.63), .21)
        wing = []
        panel(wing, sx, sy, (HINGE-.04, 9.85, 14.62), (4.36, 11.86, 14.94), .135)
        fins.append(wing)
    return body, fins


def fold(fin, signs, degrees):
    sx, sy = signs
    pivot = np.array((sx, sy, 0))*HINGE/sqrt(2)
    a = radians(-sx*sy*degrees)
    matrix = np.array(((cos(a), -sin(a), 0), (sin(a), cos(a), 0), (0, 0, 1)))
    return [((xyz-pivot) @ matrix.T + pivot, uv) for xyz, uv in fin]


def write_obj(name, mesh):
    # Keep hard edges. Forge calculates one normal per triangle or quad.
    vertices, uvs, faces = {}, {}, []
    for xyz, uv in mesh:
        refs = []
        for p, t in zip(xyz, uv):
            vertex = tuple(np.round(p / 16 + .5, 7))
            sampler = tuple(np.round(t / ATLAS, 7))
            assert all(0 < a < 1 for a in sampler)
            vi = vertices.setdefault(vertex, len(vertices)+1)
            ti = uvs.setdefault(sampler, len(uvs)+1)
            refs.append(f'{vi}/{ti}')
        faces.append('f ' + ' '.join(refs))
    lines = ['# Generated by tools/ai/gen_lmur_305.py',
             'mtllib radaraddon:models/custom/lmur_305.mtl', 'usemtl lmur']
    lines += ['v %.7f %.7f %.7f' % p for p in vertices]
    lines += ['vt %.7f %.7f' % t for t in uvs]
    (MESH / (name+'.obj')).write_text('\n'.join(lines + faces)+'\n', encoding='utf-8', newline='\n')


def write(path, data):
    (ASSETS / (path+'.json')).write_text(json.dumps(data, indent=2)+'\n', encoding='utf-8', newline='\n')


def model(name, center=None):
    data = {'loader': 'forge:obj', 'model': f'radaraddon:models/custom/{name}.obj',
            'automatic_culling': False, 'flip_v': False, 'shade_quads': True,
            'ambientocclusion': False, 'render_type': 'minecraft:cutout',
            'textures': {'particle': SKIN}}
    if center:
        data['transform'] = {'translation': [(v-8)/16 for v in center]}
    return data


def display(scale):
    def pose(rot, factor, y=0):
        return {'rotation': rot, 'translation': [0, y, 0], 'scale': [factor]*3}

    return {'gui': pose([26, 232, 0], scale),
            'ground': pose([0, 90, 0], .32, 2),
            'fixed': pose([0, 90, 0], .43),
            **{f'firstperson_{hand}hand': pose([0, 50, 0], .39, 1) for hand in ('left', 'right')},
            **{f'thirdperson_{hand}hand': pose([70, 45, 0], .30, 2) for hand in ('left', 'right')}}


def racks():
    # The 42-element file is a one-round rail. The actual four-round assembly
    # has 36 rail elements. Inherit both empty meshes including the original UVs.
    for quad, name, rail in ((False, ID+'_rack', 'rack'), (True, ID+'_quad_rack', 'mixedrack')):
        children = {'rail': {'parent': 'radaraddon:block/'+rail, 'ambientocclusion': False}}
        for i, ctr in enumerate(SLOTS if quad else [SINGLE], 1):
            slot = ID + ('_slot_'+str(i) if quad else '_single')
            write('models/block/'+slot, model(ID, ctr))
            children[f'round_{i}'] = {'parent': 'radaraddon:block/'+slot, 'ambientocclusion': False}
        write('models/block/'+name, {'loader': 'forge:composite', 'ambientocclusion': False,
                                    'render_type': 'minecraft:cutout', 'textures': {'particle': SKIN},
                                    'children': children, 'display': display(.40 if quad else .49)})
        write('models/item/'+name, {'parent': 'radaraddon:block/'+name, 'ambientocclusion': False})
        if not quad:
            write('blockstates/'+name, {'variants': {'facing='+f: {'model': 'radaraddon:block/'+name,
                                                                   'y': 90*j} for j, f in enumerate(FACING)}})
            continue
        write('models/block/'+ID+'_rail', children['rail'])
        parts = []
        for j, f in enumerate(FACING):
            for i in range(5):
                when = {'facing': f}
                if i:
                    when['count'] = '|'.join(map(str, range(i, 5)))
                part = ID + ('_slot_'+str(i) if i else '_rail')
                parts.append({'when': when, 'apply': {'model': 'radaraddon:block/'+part, 'y': 90*j}})
        write('blockstates/'+name, {'multipart': parts})


def rail_boxes(name, loaded, start, count):
    def source(key):
        cfg = json.loads((ASSETS / f'models/block/{key}.json').read_text(encoding='utf-8'))
        src = cfg['parent'].split(':')[1]
        return json.loads((ASSETS / f'models/{src}.json').read_text(encoding='utf-8'))['elements']

    bare = source(name)
    ref = source(loaded)[start:start+count]
    assert len(bare) == len(ref) == count
    for empty, full in zip(bare, ref):
        for k in ('from', 'to', 'rotation'):
            assert empty.get(k) == full.get(k), (name, k, empty, full)
        lo, hi = np.array(empty['from']), np.array(empty['to'])
        center, radius = (lo+hi)/2, (hi-lo)/2
        rot = empty.get('rotation')
        axes = np.eye(3)
        if rot and rot['angle']:
            axis = 'xyz'.index(rot['axis'])
            origin = np.array(rot['origin'])
            i, j = (axis+1)%3, (axis+2)%3
            angle = radians(rot['angle'])
            axes[i,i] = axes[j,j] = cos(angle)
            axes[j,i], axes[i,j] = sin(angle), -sin(angle)
            center = (center-origin) @ axes.T + origin
        yield center, radius, axes


def verify_rail(mesh, ctr, boxes):
    """Test each convex face against every original rail cuboid.

    Project into the box frame, allowing common boundaries at actual contact.
    SAT axes are the three box axes, the face normal and each edge x box axis.
    """
    xyz = np.array([np.vstack([q, q[-1]]) if len(q)==3 else q for q, _ in mesh])+ctr
    for index, (center, radius, axes) in enumerate(boxes):
        q = (xyz-center) @ axes
        possible = np.all((q.max(axis=1) > -radius+1e-6) & (q.min(axis=1) < radius-1e-6), axis=1)
        for face_index in np.nonzero(possible)[0]:
            poly = q[face_index]
            edges = np.roll(poly, -1, axis=0)-poly
            cross = np.cross(edges[:, None, :], np.eye(3)[None, :, :]).reshape(-1, 3)
            tests = np.vstack([cross, np.cross(edges[0], edges[1])])
            tests = tests[np.linalg.norm(tests, axis=1)>1e-8]
            # Original rotated rail coordinates are rounded to 5 decimal places.
            tests /= np.linalg.norm(tests, axis=1)[:, None]
            extent = np.abs(tests) @ radius
            projected = tests @ poly.T
            assert np.any((projected.min(axis=1) >= extent-1e-5) |
                          (projected.max(axis=1) <= -extent+1e-5)), (ctr, index, face_index, poly)


def validate(body, fins, folded):
    # Four plain trapezoids, without the earlier pair of trailing cylinders.
    assert len(fins) == 4 and all(len(fin) == 6 for fin in fins)
    single = list(rail_boxes('rack', 'laser_guided_missile_rack', 21, 21))
    quad = list(rail_boxes('mixedrack', 'mixedracklasermissile_4', 0, 36))
    verify_rail(folded, SINGLE, single)
    for ctr in SLOTS:
        verify_rail(folded, ctr, quad)
    # The original rail has an uninterrupted bottom face at each seat.
    for ctr, boxes, index in zip([SINGLE]+SLOTS, [single]+[quad]*4, (2,31,25,30,32)):
        c, r, axes = boxes[index]
        assert abs(c[1]-r[1]-ctr[1]-RADIUS) < 1e-6 and abs(c[0]-ctr[0]) < r[0]
        assert np.allclose(axes, np.eye(3)) and abs(c[2]-ctr[2]) < r[2]
    stowed = np.concatenate([q for q, _ in folded])
    assert np.isclose(np.ptp(stowed[:,2]), 31.12)
    print('Stowed spans (x,y,z) in 1/16 block:', np.ptp(stowed, axis=0))
    # Upper bound all four payloads in the original grid of 12 x 10 units.
    maximum = np.zeros(3)
    for degrees in range(91):
        mesh = body.copy()
        for fin, sign in zip(fins, SIGNS):
            wing = fold(fin, sign, degrees)
            q = np.concatenate([x for x, _ in wing])
            assert np.all(q[:, :2] * sign > 0), (sign, degrees)
            mesh.extend(wing)
        maximum = np.maximum(maximum, np.ptp(np.concatenate([q for q, _ in mesh]), axis=0))
    gaps = np.array([12, 10])-maximum[:2]
    assert np.all(gaps > 0)
    print('Full sweep minimum grid separation, X/Y (1/16 block):', gaps)
    print('Rail contact, static SAT, original rack geometry, UV and 91 fold angles passed.')


def main():
    body, fins = build()
    folded = body.copy()
    for fin, signs in zip(fins, SIGNS):
        folded.extend(fold(fin, signs, 90))
    validate(body, fins, folded)
    atlas()
    (MESH / (ID+'.mtl')).write_text(f'newmtl lmur\nKd 1 1 1\nd 1\nmap_Kd {SKIN}\n',
                                    encoding='utf-8', newline='\n')
    write_obj(ID, folded)
    write('models/item/'+ID, {**model(ID), 'display': display(.57)})
    for suffix, mesh in [('body', body)] + [(f'fin_{i}', f) for i, f in enumerate(fins, 1)]:
        name = ID+'_'+suffix
        write_obj(name, mesh)
        write('models/item/'+name, model(name))
    racks()


if __name__ == '__main__':
    main()
