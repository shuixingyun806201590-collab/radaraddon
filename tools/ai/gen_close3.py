"""Build the north-facing Type 3 mesh and its single-rail and inventory views."""
from collections import Counter
import json
from itertools import product
from math import cos, sin, pi, radians
from pathlib import Path

from PIL import Image, ImageDraw

ASSET = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon'
BASE = 'custom/air_rounds/closemissile_3'
TEX = 'radaraddon:block/closemissile_3'
RAIL = 'close_missile_3rack'
# block/rack's contact plate spans y=9..10, z=1..14 (in sixteenths).
CONTACT = 9 / 16
EYE = .110
R = .070
N = 8
ink = '#202733'
steel = '#647481'
metal = '#98a6ad'
paint = '#d8e0df'
edge = '#f2f5ee'
img = Image.new('RGB', (64, 64), ink)
draw = ImageDraw.Draw(img)
# The wrap is a 48 x 8 strip. One row per facet, with a little occlusion below
# the rail and a fine inspection band on either side of the casing joint.
for k in range(N):
    y = 2 + k
    draw.line((1, y, 52, y), fill=paint)
    draw.line((1, y, 14, y), fill=steel)
    draw.line((11, y, 14, y), fill=metal)
    for x, c in [(4, '#465563'), (10, '#3f4b55'), (11, '#bfcad0'), (15, '#ac803c'),
                 (16, '#f8ca54'), (17, edge), (26, '#497699'), (27, '#86b3c4'),
                 (40, '#a9b7bb'), (41, edge), (46, metal), (47, steel), (48, ink)]:
        draw.point((x, y), fill=c)
for x, y, c in [(12, 5, ink), (13, 5, edge), (19, 2, steel), (20, 2, steel),
                (19, 3, metal), (33, 6, metal), (34, 6, metal), (35, 6, '#9b5840')]:
    draw.point((x, y), fill=c)
for y in (1, 10):
    img.paste(img.crop((0, 2 if y == 1 else 9, 54, 3 if y == 1 else 10)), (0, y))
# Coated lens. The concentric recess, violet reflection and sky glints stay
# readable without alpha sorting in the solid block and entity passes.
for r, c in [(12, '#3a4551'), (10, '#adccd1'), (9, ink), (7, '#476274'),
             (6, '#182533'), (5, '#384469'), (4, '#656492'), (3, '#488f9c')]:
    draw.ellipse((15-r, 30-r, 15+r, 30+r), fill=c)
draw.rectangle((10, 24, 12, 25), fill=edge)
draw.rectangle((13, 26, 14, 27), fill='#b4f4f1')
draw.rectangle((17, 32, 19, 33), fill='#93dbdf')
# Fin section: pale tip, shaded root, discrete metal trailing edge.
draw.rectangle((32, 16, 48, 29), fill=paint)
draw.rectangle((32, 16, 48, 18), fill=edge)
draw.rectangle((32, 25, 48, 29), fill=metal)
draw.rectangle((44, 16, 48, 29), fill=steel)
draw.rectangle((42, 23, 43, 24), fill='#7b8c96')
colors = [edge, paint, metal, steel, '#414c58', ink, '#10151d', '#b05f32', '#88bbca', '#4b7589']
for i, color in enumerate(colors):
    draw.rectangle((i*6, 52, i*6+5, 59), fill=color)

verts, uvs, faces = {}, {}, []


def flat(i):
    x = i*6 + 2
    return [(x, 54), (x+1, 54), (x+1, 56), (x, 56)]


def face(points, uv):
    assert len(points) in (3, 4)
    refs = []
    for p, (u, v) in zip(points, uv):
        assert 0 < u < 64 and 0 < v < 64
        xyz = tuple(round(x+.5, 7) for x in p)
        refs.append((verts.setdefault(xyz, len(verts)+1), uvs.setdefault((u/64, 1-v/64), len(uvs)+1)))
    assert len(set(refs)) == len(points)
    faces.append(refs)


def ring(z, r):
    return [(r*cos(a)/cos(pi/N), r*sin(a)/cos(pi/N), z)
            for a in [(i+.5)*2*pi/N for i in range(N)]]


def skin(start, end, color):
    for i in range(N):
        j = (i+1) % N
        quad = [start[i], start[j], end[j], end[i]]
        if color == 'wrap':
            a, b = (2 + (q[2]+1.51)*48/3.02 for q in (start[i], end[i]))
            y = i + 2.12
            uv = [(a, y), (a, y+.76), (b, y+.76), (b, y)]
        elif color == 'lens':
            uv = [(15.5+x*268, 30.5-y*268) for x, y, z in quad]
        else:
            uv = flat(color)
        face(quad, uv)


def disk(loop, front):
    for i in range(N):
        tri = [loop[i-1], loop[i], (0, 0, loop[i][2])]
        if front:
            tri.reverse()
        face(tri, [(15.5+x*268, 30.5-y*268) for x, y, z in tri] if front else flat(6))


# Profile runs continuously from the rounded nose to the inset exhaust floor.
section = ring(-1.51, .018)
disk(section, True)
for z, radius, c in [(-1.502, .032, 'lens'), (-1.481, .041, 'lens'), (-1.466, .041, 5),
                     (-1.46, .045, 2), (-1.423, .057, 4), (-1.355, R, 'wrap'),
                     (1.406, R, 'wrap'), (1.45, .067, 3), (1.498, .063, 4),
                     (1.51, .057, 2), (1.51, .048, 4), (1.472, .045, 5), (1.453, .039, 7)]:
    nxt = ring(z, radius)
    skin(section, nxt, c)
    section = nxt
disk(section, False)


def solid(polygon, other, color, tex=None):
    # Corresponding loops, counterclockwise seen from the second side.
    uv = tex or flat(color)
    face(polygon[::-1], uv[::-1])
    face(other, uv)
    for i, p in enumerate(polygon):
        face([polygon[i-1], p, other[i], other[i-1]], flat(color))


# Fig. 2, measured from the nose toward the tail. Tip near the aft root,
# long swept leading edge, short trailing edge. Fig. 3 shows a thin tip.
# (radius, axial position, thickness) in blocks.
front = [(.066, -1.260, .014), (.203, -1.030, .004), (.066, -1.004, .014)]
tail = [(.066, 1.115, .018), (.22, 1.326, .018), (.22, 1.42, .018), (.066, 1.474, .018)]
vane = [(.009, 1.451, .009), (.046, 1.451, .009), (.046, 1.487, .009), (.009, 1.477, .009)]


def fin_side(profile, x, y, sign):
    return [(x*r+y*sign*w/2, y*r-x*sign*w/2, z) for r, z, w in profile]


for i in range(4):
    angle = pi/4 + i*pi/2
    x, y = cos(angle), sin(angle)
    # In the (radius, z) plane the normal points along (y, -x, 0).
    for profile, col in [(front, 2), (tail, 3), (vane, 4)]:
        tex = None if col == 4 else [(34+(z-profile[0][1])*32, 26-(r-.066)*50) for r, z, _ in profile]
        solid(fin_side(profile, x, y, -1), fin_side(profile, x, y, 1), col, tex)

for z in (-.295, .235):
    for w, lo, hi, span, c in [(.029, .068, .083, .065, 2), (.017, .083, .099, .044, 4),
                                (.031, .099, EYE, .049, 3)]:
        outline = [(-w, lo), (w, lo), (w, hi), (-w, hi)]
        solid([(x, y, z-span) for x, y in outline], [(x, y, z+span) for x, y in outline], c)
# Check oriented, watertight surfaces and the complete contact footprint.
edges = Counter((f[i-1][0], ref[0]) for f in faces for i, ref in enumerate(f))
assert all(a != b and count == edges[b, a] == 1 for (a, b), count in edges.items())
assert all(1/16 < z < 14/16 for _, y, z in verts if abs(y-.5-EYE) < 1e-6)
# The tip passes below the forward extension (y=10/16), outside the contact
# plate (y=9/16). Check the entire surface against the actual rack geometry.
def rack_bounds(part):
    rot = part.get('rotation', {})
    assert not rot.get('rescale')
    i = ('xyz'.index(rot.get('axis', 'x')) + 1) % 3
    j = (i + 1) % 3
    origin = rot.get('origin', (0, 0, 0))
    angle = radians(rot.get('angle', 0))
    corners = []
    for point in product(*zip(part['from'], part['to'])):
        q = list(point)
        x, y = q[i]-origin[i], q[j]-origin[j]
        q[i] = origin[i] + x*cos(angle) - y*sin(angle)
        q[j] = origin[j] + x*sin(angle) + y*cos(angle)
        corners.append(q)
    return [(min(axis)/16, max(axis)/16) for axis in zip(*corners)]


rack = json.loads((ASSET/'models/block/rack.json').read_text())
parent = rack['parent'].split(':')[1]
parts = json.loads((ASSET/f'models/{parent}.json').read_text())['elements']
mounted = [(x, y+CONTACT-EYE-.5, z) for x, y, z in verts]
for idx, part in enumerate(parts):
    bounds = rack_bounds(part)
    for f in faces:
        axes = zip(*(mounted[v-1] for v, _ in f))
        assert any(max(axis) <= low+1e-6 or min(axis) >= high-1e-6
                   for axis, (low, high) in zip(axes, bounds)), (idx, f)
assert abs(max(v[2] for v in verts)-min(v[2] for v in verts)-3.02) < 1e-7


# Side-view landmarks of the actual mesh, independent of which way the camera looks.
# The four tips occupy about 16% of body length aft of the nose and 4.8% off axis.
nose = min(p[2] for p in verts)
canards = [(x-.5, y-.5, z-nose) for x, y, z in verts if .20 < z-nose < .60]
tips = [(x, y, s) for x, y, s in canards if abs(y) > .10]
assert len(canards) == 24 and len(tips) == 8
assert len({(x > 0, y > 0) for x, y, _ in tips}) == 4
start, end = min(p[2] for p in canards), max(p[2] for p in canards)
for x, y, s in tips:
    assert .87 < (s-start)/(end-start) < .94 and .155 < s/3.02 < .165
    assert .046 < abs(y)/3.02 < .050
    assert .002 < abs(abs(x)-abs(y)) < .004  # taper at the tip


def save(rel, data):
    out = ASSET / rel
    out.parent.mkdir(parents=True, exist_ok=True)
    if not isinstance(data, str):
        data = json.dumps(data, indent=2) + '\n'
    out.write_bytes(data.encode())


mesh = [f'mtllib radaraddon:models/{BASE}.mtl', 'o round', 'usemtl shell']
mesh += ['v %.7f %.7f %.7f' % p for p in verts]
mesh += ['vt %.7f %.7f' % uv for uv in uvs]
mesh += ['f ' + ' '.join('%d/%d' % ref for ref in f) for f in faces]
save(f'models/{BASE}.obj', '\n'.join(mesh)+'\n')
save(f'models/{BASE}.mtl', f'newmtl shell\nKd 1 1 1\nd 1\nmap_Kd {TEX}\n')
img.save(ASSET/'textures/block/closemissile_3.png')
save(f'models/{BASE}.json', dict(loader='forge:obj', model=f'radaraddon:models/{BASE}.obj',
     automatic_culling=False, flip_v=True, shade_quads=True, ambientocclusion=False, textures=dict(particle=TEX)))
display = json.loads((ASSET/'models/item/light_ir_c.json').read_text())['display']
display['gui'] = dict(rotation=[52, 50, 0], scale=[.39]*3)
save('models/item/closemissile_3.json', dict(parent='radaraddon:'+BASE, display=display))
save(f'models/block/{RAIL}.json', dict(loader='forge:composite', ambientocclusion=False,
     textures=dict(particle='radaraddon:block/gua_jia_'), children=dict(pylon=dict(parent='radaraddon:block/rack'),
     round=dict(parent='radaraddon:'+BASE, transform=dict(translation=[0, CONTACT-EYE-.5, 0])))))
save(f'models/item/{RAIL}.json', dict(parent='radaraddon:block/'+RAIL,
     display=dict(display, gui=dict(rotation=[15, 65, 25], scale=[.32]*3, translation=[0, -1, 0]))))
save(f'blockstates/{RAIL}.json', dict(variants={'facing='+d: dict(model='radaraddon:block/'+RAIL, y=i*90)
     for i, d in enumerate(('north', 'east', 'south', 'west'))}))
print(f'{len(verts)} vertices, {len(faces)} faces, sealed, contacts y={CONTACT}, length 3.02')
