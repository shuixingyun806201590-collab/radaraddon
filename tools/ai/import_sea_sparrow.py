"""ART-INT-1 batch 3: RIM-7 quad box (art/sea-sparrow-quad-20261105 @ ddad3911) -> SamModels mesh for FleetLauncherKind.SEA_SPARROW_QUAD.

Source: docs/ai/assets/sea_sparrow_quad_20261105/quad_loaded.glb (blocks, +Y up, muzzles +Z, launch_box = Rx(90) root) and
sea_sparrow.png (256^2, copied unchanged). The static rest pose is baked; nodes:
  box (cell -1: rear panel + four cells), lid_i (cell i, hinge pivot, launch track = the asset's open_covers end angle,
  sampled by hatch: FleetModels passes ages = hatch * 20 so t runs 0..1), missile_i (cell i, whole round, folded wings).
Frame: FleetModels launcher frame (anchor block corner, facing north). Art (x, y, z) -> (CX - x, y, CZ - z): muzzles to -Z
(north = facing), box centred on the 2 x 2 x 4 footprint FleetFootprint(0,0,-3, 1,1,0) (z -3..1): CX = 1, CZ = 0.5 (the box root sits 0.51 off its own centre).
Writes sam_models/sea_sparrow_quad.json, textures/sam/sea_sparrow_quad.png and prints the muzzle tips (FleetLaunchGeometry).
"""
from pathlib import Path
import json
import math
import shutil
import struct

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'docs/ai/assets/sea_sparrow_quad_20261105'
RES = ROOT / 'src/main/resources/assets/radaraddon'
CX, CZ = 1.0, 0.5


def glb(path):
    f = Path(path).read_bytes()
    n = struct.unpack('<I', f[12:16])[0]
    doc = json.loads(f[20:20 + n])
    off = 20 + n
    blen = struct.unpack('<I', f[off:off + 4])[0]
    return doc, f[off + 8:off + 8 + blen]


def accessor(doc, blob, i):
    a = doc['accessors'][i]
    v = doc['bufferViews'][a['bufferView']]
    comp = {5126: ('f', 4), 5125: ('I', 4), 5123: ('H', 2), 5121: ('B', 1)}[a['componentType']]
    size = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[a['type']]
    start = v.get('byteOffset', 0) + a.get('byteOffset', 0)
    stride = v.get('byteStride', comp[1] * size)
    out = []
    for k in range(a['count']):
        p = start + k * stride
        out.append(struct.unpack('<' + comp[0] * size, blob[p:p + comp[1] * size]))
    return out


def quat_mat(q):
    x, y, z, w = q
    return [[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
            [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
            [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]


def mat(node):
    r = quat_mat(node.get('rotation', [0, 0, 0, 1]))
    s = node.get('scale', [1, 1, 1])
    t = node.get('translation', [0, 0, 0])
    return [[r[i][j] * s[j] for j in range(3)] + [t[i]] for i in range(3)] + [[0, 0, 0, 1]]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def apply(m, p, w=1):
    return tuple(sum(m[i][k] * (p[k] if k < 3 else w) for k in range(4)) for i in range(3))


def final(p):
    return (CX - p[0], p[1], CZ - p[2])


def final_n(n):
    return (-n[0], n[1], -n[2])


def collect(doc, blob):
    nodes = doc['nodes']
    world, cat = {}, {}

    def walk(i, parent, c):
        n = nodes[i]
        world[i] = mul(parent, mat(n))
        name = n['name']
        if name.startswith('lid_'):
            c = name
        elif name.startswith('round_') and name.count('_') == 1:
            c = name
        cat[i] = c
        for ch in n.get('children', []):
            walk(ch, world[i], c)

    ident = [[1, 0, 0, 0], [0, 1, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]]
    for r in doc['scenes'][0]['nodes']:
        walk(r, ident, 'box')
    quads = {}
    for i, n in enumerate(nodes):
        if 'mesh' not in n:
            continue
        m = world[i]
        for prim in doc['meshes'][n['mesh']]['primitives']:
            at = prim['attributes']
            pos = accessor(doc, blob, at['POSITION'])
            uv = accessor(doc, blob, at['TEXCOORD_0'])
            idx = [t[0] for t in accessor(doc, blob, prim['indices'])] if 'indices' in prim else list(range(len(pos)))
            pts = [final(apply(m, p)) for p in pos]
            for t in range(0, len(idx), 3):
                a, b, c = idx[t:t + 3]
                u = [pts[b][k] - pts[a][k] for k in range(3)]
                v = [pts[c][k] - pts[a][k] for k in range(3)]
                nn = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
                ln = math.sqrt(sum(x * x for x in nn)) or 1
                nn = [x / ln for x in nn]
                q = []
                for k in (a, b, c, c):
                    q += [round(pts[k][0], 5), round(pts[k][1], 5), round(pts[k][2], 5), round(uv[k][0], 6), round(uv[k][1], 6),
                          round(nn[0], 4), round(nn[1], 4), round(nn[2], 4)]
                quads.setdefault(cat[i], []).append(q)
    return world, quads


def lid_open_degrees(doc, blob, lid_index):
    """End angle of the asset's open_covers clip about the lid's local Z (signed, degrees)."""
    anim = next(a for a in doc['animations'] if a['name'] == 'open_covers')
    for ch in anim['channels']:
        if doc['nodes'][ch['target']['node']]['name'] == f'lid_{lid_index}' and ch['target']['path'] == 'rotation':
            q = accessor(doc, blob, anim['samplers'][ch['sampler']]['output'])[-1]
            x, y, z, w = q
            assert abs(x) < 1e-6 and abs(y) < 1e-6, 'lid hinge is local Z'
            return math.degrees(2 * math.atan2(z, w))
    raise SystemExit('no lid track')


def main():
    doc, blob = glb(SRC / 'quad_loaded.glb')
    world, quads = collect(doc, blob)
    names = {n['name']: i for i, n in enumerate(doc['nodes'])}
    # Hinge axis: lid local Z in the final frame must be vertical (launch_box Rx(90) turns it to -Y).
    nodes = [{'name': 'box', 'cell': -1, 'p': [0, 0, 0], 'r': [0, 0, 0], 'q': quads['box'], 'children': [],
              'ready': {'p': [], 'r': [], 's': []}, 'launch': {'p': [], 'r': [], 's': []}}]
    tips = []
    for k in range(1, 5):
        m = world[names[f'lid_{k}']]
        axis = final_n(apply(m, (0, 0, 1), 0))
        assert abs(abs(axis[1]) - 1) < 1e-6, axis
        pivot = final(apply(m, (0, 0, 0)))
        deg = lid_open_degrees(doc, blob, k) * (1 if axis[1] > 0 else -1)   # rotation about final +Y
        nodes.append({'name': f'lid_{k - 1}', 'cell': k - 1, 'p': [round(x, 5) for x in pivot], 'r': [0, 0, 0], 'q': quads[f'lid_{k}'],
                      'children': [], 'ready': {'p': [], 'r': [], 's': []},
                      'launch': {'p': [], 'r': [[0, 0, 0, 0], [1, 0, round(deg, 4), 0]], 's': []}})
        nodes.append({'name': f'missile_{k - 1}', 'cell': k - 1, 'p': [0, 0, 0], 'r': [0, 0, 0], 'q': quads[f'round_{k}'],
                      'children': [], 'ready': {'p': [], 'r': [], 's': []}, 'launch': {'p': [], 'r': [], 's': []}})
        pts = [(q[i], q[i + 1], q[i + 2]) for q in quads[f'round_{k}'] for i in range(0, 32, 8)]
        zmin = min(p[2] for p in pts)
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        tips.append(((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2, zmin, max(p[2] for p in pts) - zmin))
    assert set(quads) == {'box', 'lid_1', 'lid_2', 'lid_3', 'lid_4', 'round_1', 'round_2', 'round_3', 'round_4'}, set(quads)
    (RES / 'sam_models/sea_sparrow_quad.json').write_text(json.dumps(
        {'nodes': nodes, 'source': 'quad_loaded.glb @ art/sea-sparrow-quad-20261105 ddad3911; frame (1-x, y, 0.5-z)'},
        separators=(',', ':')), encoding='utf-8')
    shutil.copyfile(SRC / 'sea_sparrow.png', RES / 'textures/sam/sea_sparrow_quad.png')
    for k, t in enumerate(tips):
        # FleetLaunchGeometry offsets are the nose tip relative to the anchor block centre.
        print('cell %d tip offset (%.4f, %.4f, %.4f) round length %.3f' % (k, t[0] - .5, t[1] - .5, t[2] - .5, t[3]))


if __name__ == '__main__':
    main()
