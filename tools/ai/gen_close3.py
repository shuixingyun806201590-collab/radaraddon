"""Build the north-facing Type 3 mesh and its single-rail and inventory views."""
from collections import Counter
import json
from math import cos, sin, pi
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


def prism(polygon, direction, color, tex=None):
    # Input points are counterclockwise seen from the extrusion direction.
    other = [tuple(x+d for x, d in zip(p, direction)) for p in polygon]
    uv = tex or flat(color)
    face(polygon[::-1], uv[::-1])
    face(other, uv)
    for i, p in enumerate(polygon):
        face([polygon[i-1], p, other[i], other[i-1]], flat(color))


for i in range(4):
    angle = pi/4 + i*pi/2
    x, y = cos(angle), sin(angle)
    # In the (radius, z) plane the normal points along (y, -x, 0).
    for profile, thickness, col in [
        ([(.066, -1.26), (.165, -1.152), (.066, -.974)], .014, 2),
        ([(.066, 1.115), (.22, 1.326), (.22, 1.42), (.066, 1.474)], .018, 3),
        ([(.009, 1.451), (.046, 1.451), (.046, 1.487), (.009, 1.477)], .009, 4)
    ]:
        side = [(x*r-y*thickness/2, y*r+x*thickness/2, z) for r, z in profile]
        tex = None if col == 4 else [(34+(z-profile[0][1])*32, 26-(r-.066)*50) for r, z in profile]
        prism(side, (y*thickness, -x*thickness, 0), col, tex)

for z in (-.295, .235):
    for w, lo, hi, span, c in [(.029, .068, .083, .065, 2), (.017, .083, .099, .044, 4),
                                (.031, .099, EYE, .049, 3)]:
        prism([(-w, lo, z-span), (w, lo, z-span), (w, hi, z-span), (-w, hi, z-span)],
              (0, 0, span*2), c)
# Check oriented, watertight surfaces and the complete contact footprint.
edges = Counter((f[i-1][0], ref[0]) for f in faces for i, ref in enumerate(f))
assert all(a != b and count == edges[b, a] == 1 for (a, b), count in edges.items())
assert all(1/16 < z < 14/16 for _, y, z in verts if abs(y-.5-EYE) < 1e-6)
assert all(y-.5 < EYE+1e-6 for _, y, z in verts if -10/16 < z < 24/16)
assert abs(max(v[2] for v in verts)-min(v[2] for v in verts)-3.02) < 1e-7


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
