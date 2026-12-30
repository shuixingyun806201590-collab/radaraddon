"""Export the moving cartridge paths and verify the exact, zero-based OBJ face ranges.

Use python -B tools/art/cannon_belt_paths.py [--check]. All geometry is read-only.
The file can also live in tools/art/. Set --output when moving to the Java source tree.
"""
import argparse
import json
import math
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT))
from tools.art import aircraft_cannon_feed as feed
from tools.art.aircraft_cannon import Mesh, heavy_atlas, texcoords, cannon_pixels

BLOCK = ROOT / 'src/main/resources/assets/radaraddon/models/block'
MODELS = {
    'SINGLE_20': ('s20', 'aircraft_cannon_20mm'),
    'SINGLE_30': ('s30', 'aircraft_cannon_30mm'),
    'ROTARY_20': (20, 'aircraft_cannon_rotary_20mm'),
    'HEAVY': (30, 'heavy_rotary_cannon_30mm'),
    'TWIN': ('t30', 'twin_autocannon_30mm'),
    'SINGLE_40': (40, 'aircraft_cannon_40mm'),
    'SINGLE_57': (57, 'aircraft_cannon_57mm'),
    'SINGLE_75': (75, 'aircraft_cannon_75mm'),
    'HMG_127': (127, 'aircraft_hmg_127mm'),
    'BELLY_30': ('belly', 'belly_turret_cannon_30mm_yaw'),
}


def read_obj(name):
    model = json.loads((BLOCK / f'{name}.json').read_text('utf8'))
    assert model['loader'] == 'forge:obj' and model['automatic_culling'] is False
    assert model['model'] == f'radaraddon:models/block/{name}.obj'
    vertices, uv, faces, windows = [None], [None], [], []
    material_groups = []
    tiles = heavy_atlas()[1]
    for line in (BLOCK / f'{name}.obj').read_text('ascii').splitlines():
        t = line.split()
        if not t:
            continue
        if t[0] in ('g', 'o', 'usemtl'):
            material_groups.append(line)
        if t[0] == 'v':
            vertices.append(tuple(map(float, t[1:4])))
        if t[0] == 'vt':
            uv.append(tuple(map(float, t[1:3])))
        if t[0] == 'f':
            refs = [tuple(map(int, x.split('/')[:2])) for x in t[1:]]
            assert 3 <= len(refs) <= 4
            corners = tuple(uv[u] for v, u in refs)
            points = tuple(vertices[v] for v,u in refs)
            if len(points)==4 and all(3<u*256<28 and 103<v*256<121 for u,v in corners):
                model = [tuple(16*x for x in p) for p in points]
                expected = cannon_pixels.uv(model, 'belt', texcoords('belt',tiles), 0)
                if all(math.dist((u*256,v*256), p)<1e-4 for (u,v),p in zip(corners,expected)):
                    windows.append(len(faces))
            faces.append(points)
    assert material_groups == ['o cannon', 'usemtl steel'], material_groups
    return faces, windows


def mesh_faces(mesh, key):
    # Mirror winding with the under-slung magazine and apply export_large's origin shift.
    offset = {57: 32, 75: 29}.get(key, 0)
    for points, _ in mesh.faces:
        if key == 75:
            points = [(x, 16 - y, z) for x, y, z in reversed(points)]
        yield tuple(tuple(round(float(c) / 16, 7) for c in (x, y, z - offset))
                    for x, y, z in points)


def verify_range(faces, groups, key):
    if not groups:
        return -1, -1
    stride = len(groups[0].faces)
    expected = []
    for mesh in groups:
        assert len(mesh.faces) == stride
        expected.extend(mesh_faces(mesh, key))
    candidates = [i for i, f in enumerate(faces)
                  if f == expected[0] and faces[i:i + len(expected)] == expected]
    if len(candidates) != 1:
        raise ValueError(f'Expected exactly one block of {len(expected)} faces in {key}, got {candidates}')
    return candidates[0], stride


def path(route, s):
    x, y, z, nx, ny = route.base(s)
    if route.k == 75:
        y, ny = 16 - y, -ny
    z -= {57: 32, 75: 29}.get(route.k, 0)
    return x, y, z, math.atan2(ny, nx)


def fmt(x):
    s = f'{x:.8f}'.rstrip('0').rstrip('.')
    return ('0' if s == '-0' else s) + 'f'


def export(profile, key, name):
    route = feed.Route(key)
    d = {}
    route.fill(d)
    faces, windows = read_obj(name)
    shells = [d[f'cartridge_{i + 1}'] for i in range(route.count)]
    clips = []
    if 'feed_clips' in d:
        for i in range(route.open):
            mesh = Mesh()
            route.catches(mesh, i)
            clips.append(mesh)
        assert [face for m in clips for face in m.faces] == d['feed_clips'].faces
    first, stride = verify_range(faces, shells, key)
    clip, per = verify_range(faces, clips, key)
    points = []
    for i in range(route.count * 4 + 1):
        x, y, z, angle = path(route, i / 4)
        if points:
            angle += math.tau * round((points[-1][-1] - angle) / math.tau)
            assert abs(angle - points[-1][-1]) < math.pi / 2
        points.append((x, y, z, angle))
    # Validate complete case length and the local centre of every round in the ship's block frame.
    for i in range(route.count):
        pts = [p for f in faces[first+i*stride:first+(i+1)*stride] for p in f]
        x, y, z, _ = points[4*i+2]
        bounds = [(min(col)*16, max(col)*16) for col in zip(*pts)]
        assert math.dist((x, y, z), tuple((a+b)/2 for a,b in bounds)) < 2e-6
        assert abs(bounds[2][1]-bounds[2][0]-route.L) < 2e-6
    print(f'{profile:10} faces={len(faces):5}  shells=[{first},{first + stride*route.count})'
          f' {route.count}x{stride}  clips=' +
          (f'[{clip},{clip+per*route.open}) {route.open}x{per}' if clips else 'none') +
          f'  window decals={windows}')
    lines = [f'    private static final BeltPath {profile} = new BeltPath(',
             f'            {route.open}, {route.count}, {fmt(route.L)}, {fmt(route.pitch)}, '
             f'{first}, {stride}, {clip}, {per}, {len(faces)}, new float[] {{']
    for n in range(0, len(points), 2):
        lines.append('                ' + ',   '.join(', '.join(map(fmt, p)) for p in points[n:n+2]) + ',')
    lines.append('            });\n')
    return '\n'.join(lines)


JAVA = """package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;

/** Generated by tools/art/cannon_belt_paths.py from the fixed OBJ files. Positions use model pixels, angles are radians. */
final class BeltPath {
    final int open, count;
    final float length, pitch;
    final int firstShell, facesPerShell, firstClip, facesPerClip, totalFaces;
    private final float[] samples;

    private BeltPath(int open, int count, float length, float pitch, int firstShell, int facesPerShell,
                     int firstClip, int facesPerClip, int totalFaces, float[] samples) {
        this.open = open;
        this.count = count;
        this.length = length;
        this.pitch = pitch;
        this.firstShell = firstShell;
        this.facesPerShell = facesPerShell;
        this.firstClip = firstClip;
        this.facesPerClip = facesPerClip;
        this.totalFaces = totalFaces;
        this.samples = samples;
    }

    static BeltPath of(AircraftCannonProfile gun) {
        return switch (gun) {
__CASES__
        };
    }

    // Pitch coordinate increases from the magazine to the breech. Round i rests at i + 0.5.
    float x(float s) { return value(s, 0); }
    float y(float s) { return value(s, 1); }
    float z(float s) { return value(s, 2); }
    float angle(float s) { return value(s, 3); }

    private float value(float s, int axis) {
        if (!(s > 0)) return samples[axis];
        if (s >= count) return samples[samples.length - 4 + axis];
        float t = s * 4;
        int i = (int)t;
        int j = 4 * i + axis;
        return samples[j] + (samples[j + 4] - samples[j]) * (t - i);
    }

__PATHS__}
"""


def generate():
    paths = [export(profile, key, name) for profile, (key, name) in MODELS.items()]
    cases = '\n'.join(f'            case {profile} -> BeltPath.{profile};' for profile in MODELS)
    return JAVA.replace('__CASES__', cases).replace('__PATHS__', '\n'.join(paths))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    parser.add_argument('--output', type=Path, default=ROOT/'src/main/java/com/yourname/radaraddon/cannon/client/BeltPath.java')
    args = parser.parse_args()
    data = generate()
    if args.check:
        if args.output.read_text('utf8') != data:
            raise SystemExit(f'{args.output} is stale')
    else:
        args.output.write_text(data, encoding='utf8', newline='\n')
