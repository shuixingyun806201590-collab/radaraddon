"""ART-INT-1 batch 4 (anti-missile): game meshes from the art GLBs, textures copied unchanged.

- RIM-7 (art/sea-sparrow-quad-20261105 @ddad3911, rim7.glb: centred, nose +Y) -> sam_models/rim7_sea_sparrow.json in the
  fleet runtime frame (nose -Y): (x, y, z) -> (x, -y, -z). Texture sea_sparrow.png -> textures/sam/rim7_sea_sparrow.png.
- SeaRAM (art/searam-bread-study-20261105 @dcd4320f, searam_bread.glb: front -Z, +Y up, origin = block centre floor):
  bread_base -> searam_base (fixed), bread_yaw minus the pitch subtree -> searam_yaw (turns about +Y through the origin),
  bread_pitch subtree -> searam_pitch in the pitch pivot frame (pivot printed; turns about +X). Caps become nodes cap_i
  (cell i) so SamNode hides a fired cell's cap. Texture searam_bread.png / glow -> textures/sam/searam_*.png.
Prints the pitch pivot and the eleven tube mouths (pitch frame) used by SeaRamGeometry.
"""
from pathlib import Path
import json
import math
import shutil
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from import_sea_sparrow import glb, accessor, mat, mul, apply  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'src/main/resources/assets/radaraddon'
SS = ROOT / 'docs/ai/assets/sea_sparrow_quad_20261105'
SR = ROOT / 'docs/ai/assets/searam_bread_20261105'
IDENT = [[1, 0, 0, 0], [0, 1, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]]


def quads_of(doc, blob, node_index, m, f):
    out = []
    n = doc['nodes'][node_index]
    for prim in doc['meshes'][n['mesh']]['primitives']:
        at = prim['attributes']
        pos = accessor(doc, blob, at['POSITION'])
        uv = accessor(doc, blob, at['TEXCOORD_0'])
        idx = [t[0] for t in accessor(doc, blob, prim['indices'])] if 'indices' in prim else list(range(len(pos)))
        pts = [f(apply(m, p)) for p in pos]
        for t in range(0, len(idx), 3):
            a, b, c = idx[t:t + 3]
            u = [pts[b][k] - pts[a][k] for k in range(3)]
            v = [pts[c][k] - pts[a][k] for k in range(3)]
            nn = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
            ln = math.sqrt(sum(x * x for x in nn)) or 1
            q = []
            for k in (a, b, c, c):
                q += [round(pts[k][0], 5), round(pts[k][1], 5), round(pts[k][2], 5), round(uv[k][0], 6), round(uv[k][1], 6),
                      round(nn[0] / ln, 4), round(nn[1] / ln, 4), round(nn[2] / ln, 4)]
            out.append(q)
    return out


def node(name, cell, q):
    e = {'p': [], 'r': [], 's': []}
    return {'name': name, 'cell': cell, 'p': [0, 0, 0], 'r': [0, 0, 0], 'q': q, 'children': [], 'ready': e, 'launch': e}


def write(mid, nodes, source):
    (RES / 'sam_models' / f'{mid}.json').write_text(json.dumps({'nodes': nodes, 'source': source}, separators=(',', ':')), encoding='utf-8')


def subtree(doc, root, parent_m, f, skip=()):
    """All mesh quads under root (world matrix chain from parent_m), skipping named subtrees."""
    out = []

    def walk(i, pm):
        n = doc['nodes'][i]
        if n.get('name') in skip:
            return
        m = mul(pm, mat(n))
        if 'mesh' in n:
            out.extend(quads_of(doc, blob_ref[0], i, m, f))
        for c in n.get('children', []):
            walk(c, m)
    walk(root, parent_m)
    return out


blob_ref = [None]


def rim7():
    doc, blob = glb(SS / 'rim7.glb')
    blob_ref[0] = blob
    f = lambda p: (p[0], -p[1], -p[2])
    q = []
    for r in doc['scenes'][0]['nodes']:
        q += subtree(doc, r, IDENT, f)
    ys = [v[i + 1] for v in q for i in range(0, 32, 8)]
    write('rim7_sea_sparrow', [node('body', -1, q)], 'rim7.glb @ art/sea-sparrow-quad-20261105 ddad3911; (x,-y,-z)')
    shutil.copyfile(SS / 'sea_sparrow.png', RES / 'textures/sam/rim7_sea_sparrow.png')
    print('rim7 length %.3f (nose y %.3f)' % (max(ys) - min(ys), min(ys)))


def searam():
    doc, blob = glb(SR / 'searam_bread.glb')
    blob_ref[0] = blob
    names = {n.get('name'): i for i, n in enumerate(doc['nodes'])}
    ident = lambda p: p
    world = {}

    def chain(i, pm):
        world[i] = mul(pm, mat(doc['nodes'][i]))
        for c in doc['nodes'][i].get('children', []):
            chain(c, world[i])
    for r in doc['scenes'][0]['nodes']:
        chain(r, IDENT)
    for k in ('bread_yaw', 'bread_pitch'):
        r = doc['nodes'][names[k]].get('rotation', [0, 0, 0, 1])
        assert max(abs(x) for x in r[:3]) < 1e-9, k + ' rest pose not identity'
    base = quads_of(doc, blob, names['bread_base'], world[names['bread_base']], ident)
    # Yaw group: its own mesh and children except the pitch subtree, in the art frame (yaw pivot = origin).
    yaw = subtree(doc, names['bread_yaw'], world[names['bread_all']], ident, skip=('bread_pitch',))
    pivot = apply(world[names['bread_pitch']], (0, 0, 0))
    to_pitch = lambda p: (p[0] - pivot[0], p[1] - pivot[1], p[2] - pivot[2])
    pitch_nodes = [node('launcher', -1, [])]
    caps, mouths = {}, []
    launcher = names['searam_launcher']

    def walk(i):
        n = doc['nodes'][i]
        nm = n.get('name', '')
        if nm.startswith('cap_'):
            caps[int(nm[4:]) - 1] = quads_of(doc, blob, i, world[i], to_pitch)
        elif 'mesh' in n:
            pitch_nodes[0]['q'].extend(quads_of(doc, blob, i, world[i], to_pitch))
        if nm.startswith('tube_'):
            mouths.append((int(nm[5:]) - 1, to_pitch(apply(world[i], (0, 0, 0)))))
        for c in n.get('children', []):
            walk(c)
    walk(names['bread_pitch'])
    assert sorted(caps) == list(range(11)) and len(mouths) == 11
    for k in range(11):
        pitch_nodes.append(node('cap_%d' % k, k, caps[k]))
    write('searam_base', [node('base', -1, base)], 'searam_bread.glb @ art/searam-bread-study-20261105 dcd4320f; art frame')
    write('searam_yaw', [node('yaw', -1, yaw)], 'searam_bread.glb; art frame, yaw about +Y through origin')
    write('searam_pitch', pitch_nodes, 'searam_bread.glb; pitch pivot frame (%.4f, %.4f, %.4f)' % pivot)
    for mid in ('searam_base', 'searam_yaw', 'searam_pitch'):
        shutil.copyfile(SR / 'searam_bread.png', RES / f'textures/sam/{mid}.png')
    shutil.copyfile(SR / 'searam_bread_glow.png', RES / 'textures/sam/searam_glow.png')
    print('searam pitch pivot (%.4f, %.4f, %.4f)' % pivot)
    for k, m in sorted(mouths):
        print('  tube %2d mouth (%.4f, %.4f, %.4f)' % (k, *m))


if __name__ == '__main__':
    rim7()
    searam()
