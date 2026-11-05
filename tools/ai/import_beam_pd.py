"""LZ-1 small beam point-defence turret: game meshes from the art branch, textures copied unchanged.

Source: origin/art/compact-laser-defense-20261105 @2ed5dbd8, docs/ai/assets/compact_laser_20261105/ (second version; v1_rejected
is not used). compact_laser.obj is the neutral rest pose in blocks (front -Z, +Y up, origin = centre of the 2x2 base floor),
one `o` per Blockbench element; compact_laser.bbmodel gives each element's bone. Bones / pivots (build_laser.py):
  fixed_base                      -> beam_pd_base   (fixed, turned to the block facing)
  yaw                             -> beam_pd_yaw    (turns about +Y through the origin)
  pitch (pivot 0,1.53125,0)       -> beam_pd_pitch  (pitch frame; turns about +X)
  shutter_left  (hinge -.535,1.55,-.935) -> beam_pd_door_l (hinge frame; opens +105 about +Y)
  shutter_right (hinge  .535,1.55,-.935) -> beam_pd_door_r (hinge frame; opens -105 about +Y)
  emitter_glow  (origin 0,1.55,-.791)    -> beam_pd_glow   (glow frame; scale 0.001 dark / 1 lit)
Art files (main version only) are copied to docs/ai/assets/compact_laser_20261105/ by --copy-art (needs the art branch fetched).
Run: python tools/ai/import_beam_pd.py [--copy-art]
"""
from pathlib import Path
import json
import math
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'src/main/resources/assets/radaraddon'
ART = ROOT / 'docs/ai/assets/compact_laser_20261105'
ART_REF = 'origin/art/compact-laser-defense-20261105'
# Only what the import / tests read, plus the README and one preview (the GIF / demo stay on the art branch).
ART_FILES = ['README_CN.md', 'animations.json', 'compact_laser.bbmodel', 'compact_laser.mtl', 'compact_laser.obj',
             'compact_laser.png', 'compact_laser_emissive.png', 'preview.png', 'validation.json']

PIVOT = (0.0, 1.53125, 0.0)
HINGE_L = (-0.535, 1.55, -0.935)
HINGE_R = (0.535, 1.55, -0.935)
GLOW = (0.0, 1.55, -0.791)
# part -> (bone, frame origin)
PARTS = {
    'beam_pd_base': ('fixed_base', (0.0, 0.0, 0.0)),
    'beam_pd_yaw': ('yaw', (0.0, 0.0, 0.0)),
    'beam_pd_pitch': ('pitch', PIVOT),
    'beam_pd_door_l': ('shutter_left', HINGE_L),
    'beam_pd_door_r': ('shutter_right', HINGE_R),
    'beam_pd_glow': ('emitter_glow', GLOW),
}


def copy_art():
    ART.mkdir(parents=True, exist_ok=True)
    for f in ART_FILES:
        data = subprocess.run(['git', '-C', str(ROOT), 'show', f'{ART_REF}:docs/ai/assets/compact_laser_20261105/{f}'],
                              capture_output=True, check=True).stdout
        (ART / f).write_bytes(data)


def bones(bb):
    """element name -> innermost bone name."""
    uuid_name = {e['uuid']: e['name'] for e in bb['elements']}
    out = {}

    def walk(children, bone):
        for c in children:
            if isinstance(c, str):
                out[uuid_name[c]] = bone
            else:
                walk(c['children'], c['name'])
    walk(bb['outliner'], None)
    return out


def objects(obj_text):
    """name -> list of triangles [(x,y,z,u,v)*3]; OBJ v is bottom-up, flipped to top-down texture space."""
    vs, vts, out, cur = [], [], {}, None
    for line in obj_text.splitlines():
        t = line.split()
        if not t:
            continue
        if t[0] == 'o':
            cur = out.setdefault(t[1], [])
        elif t[0] == 'v':
            vs.append(tuple(float(x) for x in t[1:4]))
        elif t[0] == 'vt':
            vts.append((float(t[1]), 1.0 - float(t[2])))
        elif t[0] == 'f':
            corners = []
            for c in t[1:]:
                k = c.split('/')
                corners.append(vs[int(k[0]) - 1] + vts[int(k[1]) - 1])
            for i in range(1, len(corners) - 1):
                cur.append((corners[0], corners[i], corners[i + 1]))
    return out


def quad(tri, origin):
    pts = [(c[0] - origin[0], c[1] - origin[1], c[2] - origin[2]) for c in tri]
    u = [pts[1][k] - pts[0][k] for k in range(3)]
    v = [pts[2][k] - pts[0][k] for k in range(3)]
    n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]]
    ln = math.sqrt(sum(x * x for x in n)) or 1
    q = []
    for i in (0, 1, 2, 2):
        p, c = pts[i], tri[i]
        q += [round(p[0], 5), round(p[1], 5), round(p[2], 5), round(c[3], 6), round(c[4], 6),
              round(n[0] / ln, 4), round(n[1] / ln, 4), round(n[2] / ln, 4)]
    return q


def build():
    bb = json.loads((ART / 'compact_laser.bbmodel').read_text(encoding='utf-8'))
    of = bones(bb)
    objs = objects((ART / 'compact_laser.obj').read_text(encoding='utf-8'))
    assert set(objs) == set(of), (set(objs) ^ set(of))
    counts = {}
    (RES / 'sam_models').mkdir(parents=True, exist_ok=True)
    (RES / 'textures/sam').mkdir(parents=True, exist_ok=True)
    for part, (bone, origin) in PARTS.items():
        q = [quad(t, origin) for name, tris in objs.items() if of[name] == bone for t in tris]
        assert q, part
        counts[part] = len(q)
        node = {'name': part, 'cell': -1, 'p': [0, 0, 0], 'r': [0, 0, 0], 'q': q, 'children': [],
                'ready': {'p': [], 'r': [], 's': []}, 'launch': {'p': [], 'r': [], 's': []}}
        src = 'art/compact-laser-defense-20261105 @2ed5dbd8 compact_laser.obj, bone ' + bone
        (RES / 'sam_models' / f'{part}.json').write_text(json.dumps({'nodes': [node], 'source': src}, separators=(',', ':')),
                                                       encoding='utf-8')
        (RES / 'textures/sam' / f'{part}.png').write_bytes((ART / 'compact_laser.png').read_bytes())
    (RES / 'textures/sam/beam_pd_emissive.png').write_bytes((ART / 'compact_laser_emissive.png').read_bytes())
    return counts


if __name__ == '__main__':
    if '--copy-art' in sys.argv:
        copy_art()
    print(build())
