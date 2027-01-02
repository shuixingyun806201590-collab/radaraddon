"""HELI-IRCM-INT: independent R4 resource, geometry and runtime-render checks.

The GLB reader below is deliberately independent of the production importer.
SamNode/SamTrack and the production BER are also executed with a tiny rendering
sink; a source-text match alone is never used as evidence for the mesh or pose.
Run with Java 17+ on PATH, JAVA_HOME set, or --jdk /path/to/jdk.
"""
import argparse
from collections import Counter
import hashlib
import json
import math
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
BASE = 'b7c1eed45b4e99f91892b61b699031463540c717'
ART_REF = '9f60861866fe1b8846483e49c34fb0a8262ce726'
ART = 'docs/ai/assets/heli_ircm_20261105/'
J = 'src/main/java/com/yourname/radaraddon/'
A = 'src/main/resources/assets/radaraddon/'
D = 'src/main/resources/data/'
ATLAS = 'src/main/resources/assets/minecraft/atlases/blocks.json'
MODELS = {
    'heli_ircm_pod': ('heli_ircm', 'heli_ircm'),
    'heli_ircm_wingtip_left': ('heli_ircm_lateral', 'heli_ircm_lateral'),
    'heli_ircm_wingtip_right': ('heli_ircm_lateral_right', 'heli_ircm_lateral'),
}
SEGMENTS = {'body': ((0, 0, 0), {'pod_fixed', 'mount_eye_1', 'mount_eye_2'}),
            'head_yaw': ((0, .19, -.52), {'head_yaw'}),
            'head_pitch': ((0, -.065, -.52), {'head_pitch'})}
ART_FILES = sorted({m + ext for m, _ in MODELS.values() for ext in ('.glb', '.bbmodel')}
                   | {t + '.png' for _, t in MODELS.values()}
                   | {'README_CN.md', 'manifest.json', 'validation.json'})
FACING = {'north': (0, 0), 'east': (90, -90), 'south': (180, -180), 'west': (270, 90)}
EPS = 2e-6


class Fail(Exception):
    pass


def check(ok, message):
    if not ok:
        raise Fail(message)


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT)


class Files:
    """Immutable disk snapshot plus isolated in-memory overrides for mutants."""
    def __init__(self, values=None, cache=None):
        self.values = values or {}
        self.cache = cache if cache is not None else {}

    def raw(self, path):
        if path in self.values:
            value = self.values[path]
        else:
            if path not in self.cache:
                p = ROOT / path
                self.cache[path] = p.read_bytes() if p.is_file() else None
            value = self.cache[path]
        check(value is not None, 'missing file: ' + path)
        return value

    def text(self, path):
        return self.raw(path).decode('utf-8')

    def json(self, path):
        return json.loads(self.text(path))

    def changed(self, path, value):
        values = dict(self.values)
        values[path] = value.encode() if isinstance(value, str) else value
        return Files(values, self.cache)


def identity():
    return [[float(i == j) for j in range(4)] for i in range(4)]


def matmul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def transform(m, p, vector=False):
    return tuple(sum(m[i][j] * p[j] for j in range(3)) + (0 if vector else m[i][3]) for i in range(3))


def trs(n):
    if 'matrix' in n:
        return [[n['matrix'][j * 4 + i] for j in range(4)] for i in range(4)]
    x, y, z, w = n.get('rotation', [0, 0, 0, 1])
    s = n.get('scale', [1, 1, 1])
    check(min(s) > 0, 'GLB has non-positive scale')
    m = [[1 - 2 * (y*y + z*z), 2 * (x*y-z*w), 2 * (x*z+y*w), 0],
         [2 * (x*y+z*w), 1 - 2 * (x*x+z*z), 2 * (y*z-x*w), 0],
         [2 * (x*z-y*w), 2 * (y*z+x*w), 1 - 2 * (x*x+y*y), 0],
         [0, 0, 0, 1]]
    for i in range(3):
        for j in range(3):
            m[i][j] *= s[j]
        m[i][3] = n.get('translation', [0, 0, 0])[i]
    return m


def rotation(axis, degrees):
    r = math.radians(degrees) / 2
    q = [0., 0., 0., math.cos(r)]
    q[axis] = math.sin(r)
    return trs({'rotation': q})


def around(pivot, axis, degrees):
    a, b = identity(), identity()
    for i in range(3):
        a[i][3], b[i][3] = pivot[i], -pivot[i]
    return matmul(matmul(a, rotation(axis, degrees)), b)


def normal(m, v):
    # R4 contains rigid nodes; reject scale so a wrong normal transform cannot
    # accidentally be accepted by this fixture's simplified rigid inverse.
    check(all(abs(sum(m[i][k] * m[j][k] for k in range(3)) - (i == j)) < 1e-6
              for i in range(3) for j in range(3)), 'non-rigid GLB node')
    n = transform(m, v, True)
    size = math.sqrt(sum(x*x for x in n))
    check(size > .99, 'missing GLB normal')
    return tuple(x / size for x in n)


class Glb:
    def __init__(self, blob):
        magic, version, length = struct.unpack_from('<III', blob)
        check(magic == 0x46546c67 and version == 2 and length == len(blob), 'GLB header/length')
        chunks, offset = {}, 12
        while offset < len(blob):
            size, kind = struct.unpack_from('<II', blob, offset)
            offset += 8
            check(kind not in chunks and offset + size <= len(blob), 'GLB chunk bounds/duplicates')
            chunks[kind] = blob[offset:offset + size]
            offset += size
        self.doc = json.loads(chunks[0x4e4f534a])
        self.binary = chunks[0x004e4942]

    def accessor(self, index):
        a = self.doc['accessors'][index]
        check('sparse' not in a and not a.get('normalized'), 'unsupported GLB accessor encoding')
        width = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[a['type']]
        fmt, size = {5121: ('B', 1), 5123: ('H', 2), 5125: ('I', 4), 5126: ('f', 4)}[a['componentType']]
        view = self.doc['bufferViews'][a['bufferView']]
        check(view.get('buffer', 0) == 0, 'GLB external buffer')
        offset = view.get('byteOffset', 0) + a.get('byteOffset', 0)
        stride = view.get('byteStride', width * size)
        check(offset + (a['count'] - 1) * stride + width * size <= view.get('byteOffset', 0) + view['byteLength'], 'accessor exceeds bufferView')
        return [struct.unpack_from('<' + fmt * width, self.binary, offset + i * stride) for i in range(a['count'])]

    def image(self):
        images = self.doc['images']
        check(len(images) == 1 and images[0]['mimeType'] == 'image/png', 'single embedded PNG')
        view = self.doc['bufferViews'][images[0]['bufferView']]
        start = view.get('byteOffset', 0)
        return self.binary[start:start + view['byteLength']]

    def scene(self):
        result, seen = {}, set()

        def walk(index, parent, parent_name):
            check(index not in seen, 'GLB cycle or shared node')
            seen.add(index)
            n = self.doc['nodes'][index]
            name = n['name']
            check(name not in result, 'duplicate GLB node name ' + name)
            world = matmul(parent, trs(n))
            triangles = []
            if 'mesh' in n:
                for primitive in self.doc['meshes'][n['mesh']]['primitives']:
                    check(primitive.get('mode', 4) == 4, 'GLB non-triangle primitive')
                    attr = primitive['attributes']
                    points, normals, uv = (self.accessor(attr[k]) for k in ('POSITION', 'NORMAL', 'TEXCOORD_0'))
                    indices = [v[0] for v in self.accessor(primitive['indices'])]
                    check(len(indices) % 3 == 0 and len(points) == len(normals) == len(uv), 'GLB mesh cardinality')
                    for i in range(0, len(indices), 3):
                        triangles.append(tuple((*transform(world, points[j]), *uv[j], *normal(world, normals[j])) for j in indices[i:i+3]))
            result[name] = {'parent': parent_name, 'pivot': transform(world, (0, 0, 0)), 'triangles': triangles}
            for child in n.get('children', []):
                walk(child, world, name)
        for index in self.doc['scenes'][self.doc.get('scene', 0)]['nodes']:
            walk(index, identity(), None)
        check(len(seen) == len(self.doc['nodes']), 'unreachable GLB nodes')
        return result


def area(triangle):
    a, b, c = triangle
    u, v = [b[i]-a[i] for i in range(3)], [c[i]-a[i] for i in range(3)]
    cross = (u[1]*v[2]-u[2]*v[1], u[2]*v[0]-u[0]*v[2], u[0]*v[1]-u[1]*v[0])
    return math.sqrt(sum(n*n for n in cross)) / 2


def triangle_key(triangle):
    # Cyclic order is immaterial, reversed winding is not. Position, UV and
    # normal stay coupled; Counter retains duplicate faces, unlike a point set.
    values = tuple(tuple(round(v, 7) for v in vertex) for vertex in triangle)
    return min(values, values[1:] + values[:1], values[2:] + values[:2])


def same_mesh(actual, expected, label):
    left, right = Counter(map(triangle_key, actual)), Counter(map(triangle_key, expected))
    if left == right:
        return
    # Java SamNode stores floats, whereas glTF transforms above use doubles.
    # Match only the unmatched triangles with a small componentwise tolerance;
    # quantization boundaries must not turn float roundoff into a false failure.
    common = left & right

    def remainder(triangles):
        counts, result = common.copy(), []
        for triangle in triangles:
            key = triangle_key(triangle)
            if counts[key]:
                counts[key] -= 1
            else:
                result.append(triangle)
        return result
    extras, missing = remainder(actual), remainder(expected)
    for wanted in missing:
        found = next((i for i, candidate in enumerate(extras)
                      if any(all(abs(candidate[(v+r) % 3][axis] - wanted[v][axis]) <= EPS
                                 for v in range(3) for axis in range(8)) for r in range(3))), None)
        if found is None:
            raise Fail('%s: triangle/UV/normal/winding mismatch (actual %d, expected %d)' % (label, len(actual), len(expected)))
        extras.pop(found)
    check(not extras, label + ': unexpected extra triangles')


def sam_scene(document):
    result = {}

    def walk(node, parent):
        name = node['name']
        check(name not in result, 'duplicate Sam node ' + name)
        check(node['cell'] == -1 and node['r'] == [0, 0, 0], name + ': unexpected rotation or launch cell')
        check(all(node[k] == {'p': [], 'r': [], 's': []} for k in ('ready', 'launch')), name + ': unexpected automatic track')
        triangles = []
        for q in node['q']:
            check(len(q) == 32 and all(math.isfinite(x) for x in q), name + ': malformed Sam quad')
            vertices = [tuple(q[i:i+8]) for i in range(0, 32, 8)]
            for indices in ((0, 1, 2), (0, 2, 3)):
                tri = tuple(vertices[i] for i in indices)
                if area(tri) > 1e-12:
                    triangles.append(tri)
        result[name] = {'parent': parent, 'pivot': node['p'], 'triangles': triangles}
        for child in node['children']:
            walk(child, name)
    for root in document['nodes']:
        walk(root, None)
    return result


def shifted(triangles, offset):
    return [tuple(tuple(v[i] + offset[i] for i in range(3)) + v[3:] for v in tri) for tri in triangles]


def verify_art(files, authority):
    for name, expected in authority.items():
        check(files.raw(ART + name) == expected, 'R4 source bytes changed: ' + name)
    for runtime, (source, texture) in MODELS.items():
        raw_png = files.raw(ART + texture + '.png')
        check(raw_png.startswith(b'\x89PNG\r\n\x1a\n') and struct.unpack_from('>II', raw_png, 16) == (256, 256), '256px PNG ' + runtime)
        check(files.raw(A + 'textures/sam/' + runtime + '.png') == raw_png, 'runtime PNG differs from R4: ' + runtime)
        check(Glb(files.raw(ART + source + '.glb')).image() == raw_png, 'embedded GLB PNG differs: ' + runtime)


def verify_geometry(files):
    scenes = {}
    for runtime, (source, _) in MODELS.items():
        glb = Glb(files.raw(ART + source + '.glb')).scene()
        sam = sam_scene(files.json(A + 'sam_models/' + runtime + '.json'))
        check(set(sam) == set(glb), runtime + ': GLB/Sam node names')
        for name, expected in glb.items():
            actual = sam[name]
            check(actual['parent'] == expected['parent'], runtime + '/' + name + ': parent mismatch')
            check(all(abs(a-b) <= EPS for a, b in zip(actual['pivot'], expected['pivot'])), runtime + '/' + name + ': absolute pivot mismatch')
            same_mesh(actual['triangles'], expected['triangles'], runtime + '/' + name)
        scenes[runtime] = glb
    sphere = scenes['heli_ircm_pod']
    for segment, (origin, names) in SEGMENTS.items():
        sid = 'heli_ircm_pod_' + segment
        sam = sam_scene(files.json(A + 'sam_models/' + sid + '.json'))
        check(set(sam) == names, sid + ': split ownership')
        check(files.raw(A + 'textures/sam/' + sid + '.png') == files.raw(ART + 'heli_ircm.png'), sid + ': split PNG')
        for name, actual in sam.items():
            expected = sphere[name]
            expected_parent = expected['parent'] if expected['parent'] in names else None
            check(actual['parent'] == expected_parent, sid + '/' + name + ': split parent')
            check(all(abs(actual['pivot'][i] + origin[i] - expected['pivot'][i]) <= EPS for i in range(3)), sid + '/' + name + ': rebased pivot')
            same_mesh(shifted(actual['triangles'], origin), expected['triangles'], sid + '/' + name)
    # Outer window skin only: the inward face of each thin window is valid too.
    # Region comes from the fixed R4 atlas; no material-name heuristic is used.
    for runtime, side in (('heli_ircm_wingtip_left', -1), ('heli_ircm_wingtip_right', 1)):
        triangles = [t for n in sam_scene(files.json(A + 'sam_models/' + runtime + '.json')).values() for t in n['triangles']]
        windows = [t for t in triangles if all(26/256-EPS <= v[3] <= 33/256+EPS and 2/256-EPS <= v[4] <= 5/256+EPS and abs(v[5]) > .99 for v in t)]
        check(len(windows) == 8, runtime + ': side-window skin cardinality')
        outer_x = max(side*v[0] for t in windows for v in t)
        outer = [t for t in windows if all(abs(side*v[0]-outer_x) <= EPS for v in t)]
        check(len(outer) == 4 and abs(outer_x-.354) <= EPS and all(side*v[5] > .99 for t in outer for v in t), runtime + ': windows do not face outboard')
        check(abs(sum(area(t) for t in outer) - .046656) < EPS, runtime + ': outer window area')
    return scenes


def obj_mesh(text):
    positions, uv, normals, triangles, materials = [], [], [], [], set()
    current = None
    for line in text.splitlines():
        fields = line.split()
        if not fields or fields[0].startswith('#'):
            continue
        kind, values = fields[0], fields[1:]
        if kind == 'v':
            positions.append(tuple(map(float, values)))
        elif kind == 'vt':
            uv.append(tuple(map(float, values)))
        elif kind == 'vn':
            normals.append(tuple(map(float, values)))
        elif kind == 'usemtl':
            current = values[0]
        elif kind == 'f':
            check(current is not None, 'OBJ face without material')
            materials.add(current)
            face = []
            for corner in values:
                p, t, n = map(int, corner.split('/'))
                check(p > 0 and t > 0 and n > 0, 'OBJ positive complete indices')
                face.append((*positions[p-1], *uv[t-1], *normals[n-1]))
            for i in range(1, len(face)-1):
                triangles.append((face[0], face[i], face[i+1]))
    return triangles, materials


def verify_resources(files):
    languages = {name: files.json(A + 'lang/' + name + '.json') for name in ('en_us', 'zh_cn')}
    atlas = files.json(ATLAS)['sources']
    for runtime in MODELS:
        texture = 'radaraddon:sam/' + runtime
        matches = [entry for entry in atlas if entry.get('type') == 'minecraft:single' and entry.get('resource') == texture
                   and entry.get('sprite', texture) == texture]
        check(len(matches) == 1, runtime + ': texture missing or duplicated in the block atlas')
    for runtime, (source, _) in MODELS.items():
        blockstate = files.json(A + 'blockstates/' + runtime + '.json')
        variants = blockstate['variants']
        check(set(variants) == {'facing=' + f for f in FACING}, runtime + ': all four facings')
        for facing, (angle, _) in FACING.items():
            v = variants['facing=' + facing]
            check(v['model'] == 'radaraddon:block/' + runtime and v.get('y', 0) == angle and v.get('x', 0) == 0, runtime + ': facing ' + facing)
        model = files.json(A + 'models/block/' + runtime + '.json')
        item = files.json(A + 'models/item/' + runtime + '.json')
        for document in (model, item):
            particle = document.get('textures', {}).get('particle')
            if particle is not None:
                check(particle == 'radaraddon:sam/' + runtime, runtime + ': particle texture')
                files.raw(A + 'textures/' + particle.split(':', 1)[1] + '.png')
        if runtime == 'heli_ircm_pod':
            check(item['parent'] == 'builtin/entity', 'pod item uses the custom renderer')
            check(not model.get('elements', []), 'pod block has no duplicate baked mesh')
        else:
            check(model.get('loader') == 'forge:obj' and model['model'] == 'radaraddon:models/block/' + runtime + '.obj', runtime + ': OBJ model routing')
            check(model.get('flip_v') is False and model.get('automatic_culling') is False, runtime + ': OBJ UV/culling contract')
            check(item.get('parent') == 'radaraddon:block/' + runtime, runtime + ': static item inherits its own model')
            obj = files.text(A + 'models/block/' + runtime + '.obj')
            check(re.findall(r'^mtllib (.+)$', obj, re.M) == ['radaraddon:models/block/' + runtime + '.mtl'], runtime + ': OBJ material library')
            triangles, materials = obj_mesh(obj)
            mtl = files.text(A + 'models/block/' + runtime + '.mtl')
            check(re.findall(r'^newmtl (.+)$', mtl, re.M) == [runtime] and materials == {runtime}, runtime + ': OBJ material ownership')
            check(re.findall(r'^map_Kd (.+)$', mtl, re.M) == ['radaraddon:sam/' + runtime], runtime + ': OBJ texture routing')
            expected = [t for n in Glb(files.raw(ART + source + '.glb')).scene().values() for t in n['triangles']]
            same_mesh(triangles, shifted(expected, (.5, .3, .5)), runtime + ': production OBJ')
        display = item.get('display', {})
        for context in ('gui', 'ground', 'fixed', 'thirdperson_righthand', 'firstperson_righthand'):
            check(context in display and all(0 < v <= 1 for v in display[context]['scale']), runtime + ': item display ' + context)
        loot = files.json(D + 'radaraddon/loot_tables/blocks/' + runtime + '.json')
        entries = [(entry.get('type'), entry.get('name')) for pool in loot['pools'] for entry in pool['entries']]
        check(loot['type'] == 'minecraft:block' and entries == [('minecraft:item', 'radaraddon:' + runtime)], runtime + ': self loot only')
        check(len(loot['pools']) == 1 and loot['pools'][0]['rolls'] == 1, runtime + ': one item drop')
        for lang, values in languages.items():
            check(isinstance(values.get('block.radaraddon.' + runtime), str) and values['block.radaraddon.' + runtime].strip(), runtime + ': ' + lang + ' name')
            check(values.get('block.radaraddon.heli_ircm_pod.appearance'), lang + ': appearance-only tooltip')
    recipes = {p.relative_to(ROOT).as_posix() for p in (ROOT / D).rglob('recipes/*.json')}
    recipes |= {p for p in files.values if p.startswith(D) and '/recipes/' in p and p.endswith('.json')}
    for path in recipes:
        check(not any('radaraddon:' + name in files.text(path) for name in MODELS), 'appearance items must not add recipes: ' + path)


def java_tokens(text):
    # Preserve strings while removing comments; an ordered token subsequence
    # allows an added registration/import without hiding changed old code.
    pattern = r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|//[^\n]*|/\*[\s\S]*?\*/|[A-Za-z_$][\w$]*|\d+(?:\.\d+)?|[^\s]'
    return [m for m in re.findall(pattern, text) if not m.startswith(('//', '/*'))]


def subsequence(before, after):
    cursor = iter(after)
    return all(any(old == new for new in cursor) for old in before)


def preservation_reference():
    tracked = set(filter(None, git('ls-tree', '-r', '-z', '--name-only', BASE).decode().split('\0')))
    changed = set(filter(None, git('diff', '-z', '--name-only', BASE).decode().split('\0')))
    anchors = {J + 'RadarAddonMod.java', J + 'RadarAddonCreativeTabs.java', A + 'lang/en_us.json', A + 'lang/zh_cn.json',
               J + 'fleet/client/SamNode.java', J + 'fleet/client/SamModels.java'}
    before = {p: git('show', BASE + ':' + p) for p in (changed | anchors) & tracked}
    return tracked, before


def remove_java_method(tokens, name):
    """Ignore only the authorized new method, preserving every other existing token."""
    hits = [i for i, value in enumerate(tokens) if value == name and tokens[i-3:i-1] == ['public', 'static']]
    check(len(hits) == 1, 'effect method identity: ' + name)
    i = hits[0]
    start = tokens.index('{', i)
    depth = 1
    end = start + 1
    while depth:
        depth += (tokens[end] == '{') - (tokens[end] == '}')
        end += 1
    return tokens[:i-3] + tokens[end:]


def verify_effect_exception(path, old, new):
    """Stage 2 authorization is narrow: strip the hooks, then require the old code intact.

    Actual new behavior is exercised by test_heli_ircm_effect, not exempted here.
    Legacy test changes are restricted to dependency fixtures; no assertion can disappear.
    """
    if path == J + 'guidance/ir/IrSeekerFlight.java':
        anchor = 'if(s.outcome==IrSeekerStep.TRACK&&s.aimRange>0)'
        original = next(line.strip() for line in old.splitlines() if line.strip().startswith(anchor))
        start = new.index(anchor + '{')
        brace = new.index('{', start)
        depth, end = 1, brace + 1
        while depth:
            depth += (new[end] == '{') - (new[end] == '}')
            end += 1
        restored = java_tokens(new[:start] + original + new[end:])
        for method in ('ircmTargetShip', 'ircmDirection'):
            restored = remove_java_method(restored, method)
        check(restored == java_tokens(old), path + ': non-IRCM flight behavior changed')
    elif path == J + 'munition/runtime/CloseMissileCommand.java':
        check(remove_java_method(java_tokens(new), 'consumeIrcm') == java_tokens(old), path + ': existing command behavior changed')
    elif path == J + 'munition/runtime/MunitionRuntime.java':
        hook = 'CloseMissileCommand.consumeIrcm(level,r);'
        cleanup = 'if(r.kind==CloseMissileCommand.KIND)com.yourname.radaraddon.heliircm.HeliIrcmAutoDispense.release(level,r.id);'
        check(new.count(hook) == new.count(cleanup) == 1 and
              java_tokens(new.replace(hook, '').replace(cleanup, '')) == java_tokens(old), path + ': existing runtime behavior changed')
    elif path == 'tools/ai/test_munition_runtime.py':
        restored = re.sub(r' # HELI-IRCM:[\s\S]*?(?=    # Diagnostics)', '', new, count=1)
        for addition in ('public static final Vec3 ZERO=new Vec3(0,0,0);',
                         'public Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);}',
                         'public boolean isAlive(){return !removed;} '):
            restored = restored.replace(addition, '', 1)
        check(restored == old, path + ': existing runtime test or assertion changed')
    elif path == 'tools/ai/test_munition_farflight_runtime.py':
        check(new.replace(' public boolean isPickable()', ' public boolean isAlive(){return !isRemoved();} public boolean isPickable()', 1) == old,
              path + ': existing farflight test or assertion changed')
    elif path == 'tools/ai/test_munition_kernel.py':
        restored = re.sub(r'        # The kernel\'s diagnostic sink[\s\S]*?(?=        subprocess.run\(\[javac)', '', new, count=1)
        check(restored == old, path + ': existing kernel test or assertion changed')
    else:
        return False
    return True


def verify_preservation(files, reference):
    tracked, before = reference
    java_allowed = {J + 'RadarAddonMod.java', J + 'RadarAddonCreativeTabs.java'}
    lang_allowed = {A + 'lang/en_us.json', A + 'lang/zh_cn.json'}
    tag_allowed = D + 'minecraft/tags/blocks/mineable/pickaxe.json'
    for path, old in before.items():
        new = files.raw(path)
        if old == new:
            continue
        if path in java_allowed:
            check(subsequence(java_tokens(old.decode()), java_tokens(new.decode())), path + ': existing Java tokens removed or changed')
        elif path in lang_allowed:
            a, b = json.loads(old), json.loads(new)
            check(all(k in b and b[k] == value for k, value in a.items()), path + ': existing translation changed/deleted')
            check(all(any(name in k for name in MODELS) for k in set(b)-set(a)), path + ': unrelated translation added')
        elif path == tag_allowed:
            a, b = json.loads(old), json.loads(new)
            check(a.get('replace', False) == b.get('replace', False) and subsequence(a['values'], b['values']), path + ': old tag entries changed/deleted')
            check(set(b['values']) - set(a['values']) <= {'radaraddon:' + n for n in MODELS}, path + ': unrelated tag entry')
        elif path == ATLAS:
            a, b = json.loads(old), json.loads(new)
            check(subsequence(a['sources'], b['sources']), path + ': existing atlas source removed or changed')
            extras = [x for x in b['sources'] if x not in a['sources']]
            wanted = [{'type': 'minecraft:single', 'resource': 'radaraddon:sam/' + name} for name in MODELS]
            check(Counter(json.dumps(x, sort_keys=True) for x in extras) == Counter(json.dumps(x, sort_keys=True) for x in wanted), path + ': unrelated atlas source')
        elif path == 'AGENTS_HANDOFF.md':
            navigation = ('- 动共享文件', '- 三包身份', '- 构建/双端', '- `D:/5-hot352`', '- 经验：')
            task_lines = [line for line in old.decode().splitlines() if line.startswith('- ') and not line.startswith(navigation)]
            check(subsequence(task_lines, new.decode().splitlines()), 'handoff: another task was removed or rewritten')
        elif path == '工作经验/INDEX.md':
            check(new.decode().replace('[原创/吊舱]', '[原创]') == old.decode(), 'index: unexpected existing content edit')
        elif path == '工作经验/lessons/art-bombs.md':
            check(subsequence(old.decode().splitlines(), new.decode().splitlines()), 'existing lesson text removed')
        elif verify_effect_exception(path, old.decode(), new.decode()):
            pass
        else:
            raise Fail('existing file modified outside whitelist: ' + path)
    for runtime in MODELS:
        for suffix in ('blockstates/' + runtime + '.json', 'models/item/' + runtime + '.json'):
            check(A + suffix not in tracked, runtime + ': ID already exists in base resources')


def verify_registration(files):
    path = J + 'heliircm/HeliIrcmRegistry.java'
    registry = files.text(path)
    records = re.findall(r'(BLOCKS|ITEMS|BES)\.register\(\s*"([a-z0-9_]+)"', registry)
    counts = Counter(records)
    expected = Counter({(kind, name): 1 for kind in ('BLOCKS', 'ITEMS') for name in MODELS})
    expected[('BES', 'heli_ircm_pod')] = 1
    check(counts == expected, 'new registry identities/cardinality: ' + str(counts))
    # Check the entire production source tree, including files a mutant adds.
    source_paths = {p.relative_to(ROOT).as_posix() for p in (ROOT / J).rglob('*.java')}
    source_paths |= {p for p in files.values if p.startswith(J) and p.endswith('.java')}
    for p in source_paths - {path}:
        text = files.text(p)
        collision = set(re.findall(r'\bregister\(\s*"([a-z0-9_]+)"', text)) & MODELS.keys()
        check(not collision, p + ': registry ID collision ' + str(collision))
    mod = files.text(J + 'RadarAddonMod.java')
    call = 'HeliIrcmRegistry.register(bus)'
    check(mod.count(call) == 1 and mod.index('BLOCK_ENTITIES.register(bus)') < mod.index(call), 'existing registries must register before dependent appearance registry')
    creative = files.text(J + 'RadarAddonCreativeTabs.java')
    for name in ('POD_ITEM', 'WINGTIP_LEFT_ITEM', 'WINGTIP_RIGHT_ITEM'):
        check(creative.count('HeliIrcmRegistry.' + name) == 1, 'creative tab entry ' + name)


def transformed(triangles, matrix):
    return [tuple((*transform(matrix, v[:3]), *v[3:5], *transform(matrix, v[5:], True)) for v in t) for t in triangles]


def emitted_triangles(vertices):
    result = []
    for i in range(0, len(vertices), 4):
        for indices in ((0, 1, 2), (0, 2, 3)):
            t = tuple(vertices[i+j] for j in indices)
            if area(t) > 1e-12:
                result.append(t)
    return result


def verify_render(files, scene, harness):
    triangles = [t for n in scene.values() for t in n['triangles']]
    same_mesh(emitted_triangles(harness.draw('item')), shifted(triangles, (.5, .27, .5)), 'real Item constructor -> extension -> item renderer')
    for facing, (_, degrees) in FACING.items():
        expected = shifted(transformed(triangles, rotation(1, degrees)), (.5, .27, .5))
        same_mesh(emitted_triangles(harness.draw('renderer', facing.upper(), 'live', 'present')), expected, 'real BER ' + facing)
    for level, status in (('null', 'present'), ('preview', 'present'), ('live', 'removed')):
        check(not harness.draw('renderer', 'NORTH', level, status), 'real BER guard: ' + level + '/' + status)
    for yaw, pitch in ((0, 0), (37, -43), (90, -90), (180, -20), (-65, -75)):
        expected = []
        for name, node in scene.items():
            matrix = identity()
            if name in ('head_yaw', 'head_pitch'):
                matrix = around(scene['head_yaw']['pivot'], 1, yaw)
            if name == 'head_pitch':
                matrix = matmul(matrix, around(scene['head_pitch']['pivot'], 0, pitch))
            expected.extend(transformed(node['triangles'], matrix))
        same_mesh(emitted_triangles(harness.draw('nodes', yaw, pitch)), expected, 'real SamNode pose yaw=%s pitch=%s' % (yaw, pitch))


def verify_block_transforms(scenes, harness):
    rows = [line.split() for line in harness.execute('blocks').splitlines()]
    check(len(rows) == 96, 'real mount block: 3 variants x 4 directions x (3 mirrors + 4 rotations + placement)')
    names = list(FACING)
    offsets = {'heli_ircm_pod': (.5, .27, .5), 'heli_ircm_wingtip_left': (.5, .3, .5), 'heli_ircm_wingtip_right': (.5, .3, .5)}
    meshes = {name: [t for node in scene.values() for t in node['triangles']] for name, scene in scenes.items()}

    def world(name, facing):
        return shifted(transformed(meshes[name], rotation(1, FACING[facing][1])), offsets[name])

    def point_set(triangles, fields):
        return {tuple(round(v[i], 5) for i in fields) for t in triangles for v in t}

    def surfaces(name, facing):
        side = -1 if name.endswith('_left') else 1
        selected = {}
        for label in ('window', 'connector'):
            if label == 'window':
                selected[label] = [t for t in meshes[name] if all(abs(v[0] - side*.354) < EPS and side*v[5] > .99
                    and 26/256-EPS <= v[3] <= 33/256+EPS and 2/256-EPS <= v[4] <= 5/256+EPS for v in t)]
            else:
                selected[label] = [t for t in meshes[name] if all(abs(v[0] + side*.51) < EPS and -side*v[5] > .99 for v in t)]
            check(selected[label], name + ': authored ' + label + ' surface')
            selected[label] = shifted(transformed(selected[label], rotation(1, FACING[facing][1])), offsets[name])
        return selected

    for operation, name, facing, action, result_name, result_facing in rows:
        facing, result_facing = facing.lower(), result_facing.lower()
        check(name in MODELS and result_name in MODELS, 'mount block returned unknown type')
        actual = world(result_name, result_facing)
        expected_name = name
        if operation == 'place':
            check(result_name == name and result_facing == names[(names.index(facing)+2) % 4], name + ': placement must face the builder')
            continue
        if operation == 'rotate':
            angle = {'NONE': 0, 'CLOCKWISE_90': -90, 'CLOCKWISE_180': -180, 'COUNTERCLOCKWISE_90': 90}[action]
            matrix = around((.5, 0, .5), 1, angle)
            expected = transformed(world(name, facing), matrix)
        else:
            check(operation == 'mirror', 'unknown mount test operation')
            matrix = identity()
            if action != 'NONE':
                axis = {'LEFT_RIGHT': 2, 'FRONT_BACK': 0}[action]
                matrix[axis][axis], matrix[axis][3] = -1, 1
                if name != 'heli_ircm_pod':
                    expected_name = 'heli_ircm_wingtip_right' if name.endswith('_left') else 'heli_ircm_wingtip_left'
            expected = transformed(world(name, facing), matrix)
            if action != 'NONE':
                expected = [(t[0], t[2], t[1]) for t in expected]
        check(result_name == expected_name, name + ': ' + operation + ' handedness ' + action)
        expected_front = transform(matrix, transform(rotation(1, FACING[facing][1]), (0, 0, -1), True), True)
        actual_front = transform(rotation(1, FACING[result_facing][1]), (0, 0, -1), True)
        check(all(abs(a-b) < EPS for a, b in zip(expected_front, actual_front)), name + ': ' + operation + ' facing ' + action)
        if operation != 'mirror' or action == 'NONE':
            same_mesh(actual, expected, 'real mount ' + name + '/' + facing + '/' + operation + '/' + action)
        elif name != 'heli_ircm_pod':
            # R4's right-hand source has separately authored UVs and some face
            # normals. Import fidelity is checked against each original above;
            # a world mirror must preserve positions and the functional window
            # / attachment surface normals, not repaint the mirrored artwork.
            check(point_set(actual, (0, 1, 2)) == point_set(expected, (0, 1, 2)), name + ': mirrored world geometry')
            before, after = surfaces(name, facing), surfaces(result_name, result_facing)
            for label in before:
                reflected = transformed(before[label], matrix)
                check(point_set(after[label], (0, 1, 2, 5, 6, 7)) == point_set(reflected, (0, 1, 2, 5, 6, 7)), name + ': mirrored ' + label + ' positions/normals')
                check(abs(sum(map(area, after[label])) - sum(map(area, reflected))) < EPS, name + ': mirrored ' + label + ' area')


class GitFiles(Files):
    def raw(self, path):
        if path not in self.cache:
            result = subprocess.run(['git', 'show', BASE + ':' + path], cwd=ROOT, capture_output=True)
            self.cache[path] = result.stdout if result.returncode == 0 else None
        check(self.cache[path] is not None, 'baseline missing file: ' + path)
        return self.cache[path]


def java_tools(requested):
    homes = [Path(p) for p in (requested, os.environ.get('JAVA_HOME')) if p]
    for home in homes:
        for folder in (home / 'bin', home):
            exe = '.exe' if os.name == 'nt' else ''
            java, javac = folder / ('java' + exe), folder / ('javac' + exe)
            if java.is_file() and javac.is_file():
                return str(java), str(javac)
    java, javac = shutil.which('java'), shutil.which('javac')
    check(java and javac, 'Java 17+ required: put java/javac on PATH, set JAVA_HOME, or pass --jdk')
    return java, javac


def runtime_mutants(real):
    changes = [
        ('BER uses the opposite facing rotation', 'heliircm/client/HeliIrcmPodRenderer.java', '180 - facing.toYRot()', 'facing.toYRot()', 'render'),
        ('BER loses the live-level guard', 'heliircm/client/HeliIrcmPodRenderer.java',
         '!VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel()) || be.isRemoved()', 'be.isRemoved()', 'render'),
        ('BER split pitch origin is wrong', 'heliircm/HeliIrcmGeometry.java', 'PITCH_Y = -.065', 'PITCH_Y = -.255', 'render'),
        ('SamNode ignores yaw track', 'fleet/client/SamNode.java', 'rotation[1]+a[1].sample(t,1,0)', 'rotation[1]', 'render'),
        ('item renderer draws only the housing', 'heliircm/client/HeliIrcmItemRenderer.java', 'SamModels.raw("heli_ircm_pod",', 'SamModels.raw("heli_ircm_pod_body",', 'render'),
        ('placement does not invalidate same-tick empty cache', 'heliircm/HeliIrcmMountBlock.java',
         'public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {',
         'public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) { super.onPlace(state,level,pos,oldState,moving); if (true) return;', 'lifecycle'),
        ('removal does not invalidate cache', 'heliircm/HeliIrcmMountBlock.java',
         'public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {',
         'public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) { super.onRemove(state,level,pos,newState,moving); if (true) return;', 'lifecycle'),
        ('placement touches service for FakeLevel', 'heliircm/HeliIrcmMountBlock.java',
         'VsPhysics.isLiveLevel(level) && !level.isClientSide', '!level.isClientSide', 'lifecycle'),
        ('removal skips parent block cleanup', 'heliircm/HeliIrcmMountBlock.java',
         'super.onRemove(state, level, pos, newState, moving);', ';', 'lifecycle'),
    ]
    result = []
    for name, path, old, new, category in changes:
        source = real.text(J + path)
        check(old in source, 'runtime mutant anchor missing: ' + name)
        result.append((name, real.changed(J + path, source.replace(old, new, 1)), category))
    path = J + 'heliircm/HeliIrcmMountBlock.java'
    source = real.text(path)
    check(source.count('if (this == HeliIrcmRegistry.WINGTIP_') == 2, 'mirror mutant anchors')
    source = re.sub(r'if \(this == HeliIrcmRegistry\.WINGTIP_(?:LEFT|RIGHT)\.get\(\)\)', 'if (false)', source)
    result.append(('mount mirror loses the left/right swap', real.changed(path, source), 'block'))
    return result


def verify_mount_lifecycle(harness):
    lines = harness.execute('lifecycle').splitlines()
    expected = [f'{action} {name} {mode} {int(mode == 0)}'
                for name in MODELS for mode in range(3) for action in ('place', 'remove')]
    expected.append('super 9 9')
    check(lines == expected, 'actual MountBlock lifecycle: server/live guard, cache invalidation and parent cleanup')


def effect_preservation_mutants(real):
    changes = [
        ('effect exception cannot change old steering', J + 'guidance/ir/IrSeekerFlight.java', 'speed*2.0,8.0', 'speed*2.0,9.0'),
        ('effect exception cannot skip existing impact handling', J + 'munition/runtime/MunitionRuntime.java',
         'if(r.pendingImpact) { commitImpact(r); continue; }', 'if(false) { commitImpact(r); continue; }'),
        ('fixture exception cannot weaken existing assertions', 'tools/ai/test_munition_runtime.py',
         'require(bomb.flightProfile(4,4)==bomb.profile,', 'require(true,'),
    ]
    result = []
    for name, path, old, new in changes:
        source = real.text(path)
        check(source.count(old) == 1, 'preservation mutant anchor: ' + name)
        result.append((name, real.changed(path, source.replace(old, new, 1)), 'preservation'))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jdk', help='JDK home or bin directory (default JAVA_HOME/PATH)')
    parser.add_argument('--against-base', action='store_true', help='run resource acceptance against the real fixed baseline; must fail')
    args = parser.parse_args()
    if args.against_base:
        verify_resources(GitFiles())
        raise Fail('baseline unexpectedly meets new resource requirements')
    java, javac = java_tools(args.jdk)
    from fixtures.heli_ircm_render import RenderHarness
    from fixtures.heli_ircm_mutants import build
    real = Files()
    authority = {name: git('show', ART_REF + ':' + ART + name) for name in ART_FILES}
    reference = preservation_reference()
    validators = {
        'art': lambda files: verify_art(files, authority),
        'geometry': verify_geometry,
        'resources': verify_resources,
        'registration': verify_registration,
        'preservation': lambda files: verify_preservation(files, reference),
    }
    for category, validate in validators.items():
        validate(real)
        print('PASS', category, flush=True)
    scenes = {name: Glb(real.raw(ART + source + '.glb')).scene() for name, (source, _) in MODELS.items()}
    with tempfile.TemporaryDirectory(prefix='heli-ircm-real-') as tmp:
        harness = RenderHarness(tmp, real, java, javac)
        verify_render(real, scenes['heli_ircm_pod'], harness)
        print('PASS real Item constructor/extension/renderer; BER 4 facings + 3 guards; SamNode 5 joint poses', flush=True)
        verify_block_transforms(scenes, harness)
        print('PASS real MountBlock 96 placement/rotation/mirror cases, including window and attachment surfaces', flush=True)
        verify_mount_lifecycle(harness)
        print('PASS real MountBlock 18 place/remove cases: live server, preview, client and parent cleanup', flush=True)
    try:
        verify_resources(GitFiles())
    except Fail as error:
        print('PASS fixed baseline rejected:', error, flush=True)
    else:
        raise Fail('fixed baseline unexpectedly passes new resource acceptance')
    caught = 0
    data_mutants = build(sys.modules[__name__], real) + effect_preservation_mutants(real)
    for name, mutant, category in data_mutants:
        try:
            validators[category](mutant)
        except Fail as error:
            caught += 1
            print('CAUGHT', name, '->', error, flush=True)
        else:
            raise Fail('MUTANT SURVIVED: ' + name)
    live_mutants = runtime_mutants(real)
    for name, mutant, category in live_mutants:
        with tempfile.TemporaryDirectory(prefix='heli-ircm-mutant-') as tmp:
            # A compilation error is not counted as a caught behavior mutant.
            # Each counterexample is valid Java and must fail a result check.
            harness = RenderHarness(tmp, mutant, java, javac)
            try:
                if category == 'block':
                    verify_block_transforms(scenes, harness)
                elif category == 'lifecycle':
                    verify_mount_lifecycle(harness)
                else:
                    verify_render(mutant, scenes['heli_ircm_pod'], harness)
            except Fail as error:
                caught += 1
                print('CAUGHT', name, '->', error, flush=True)
            else:
                raise Fail('MUTANT SURVIVED: ' + name)
    total = len(data_mutants) + len(live_mutants)
    print('PASS heli ircm: 3 IDs, 1188 source triangles, 96 block transforms; %d/%d mutants caught' % (caught, total))


if __name__ == '__main__':
    try:
        main()
    except (Fail, RuntimeError) as error:
        print('FAIL heli ircm:', error, file=sys.stderr)
        sys.exit(1)
