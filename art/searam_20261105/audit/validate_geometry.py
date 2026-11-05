"""Independent read-only SeaRAM BB geometry/rig checks; writes its own report only."""
import collections
import hashlib
import json
import math
from pathlib import Path

import numpy as np
from shapely.geometry import Polygon, Point
from shapely.ops import unary_union

ROOT = Path(__file__).resolve().parents[1]
MODEL = ROOT / 'output/searam.bbmodel'
data = json.loads(MODEL.read_text())
contract = json.loads((ROOT / 'output/integration_contract.json').read_text())
elements = {e['uuid']: e for e in data['elements']}
by_name = {e['name']: e for e in data['elements']}
groups, parents = {}, {}


def walk(nodes, parent=None):
    for node in nodes:
        if isinstance(node, dict):
            groups[node['name']] = node
            parents[node['uuid']] = parent
            walk(node['children'], node['uuid'])
        else:
            parents[node] = parent


walk(data['outliner'])


def under(ident, group):
    while ident is not None:
        if ident == groups[group]['uuid']:
            return True
        ident = parents[ident]
    return False


def points(e):
    return np.array(list(e['vertices'].values()), dtype=float)


def triangle_indices(e):
    keys = list(e['vertices'])
    out = []
    for face in e['faces'].values():
        face = [keys.index(v) for v in face['vertices']]
        out.extend((face[0], face[i], face[i + 1]) for i in range(1, len(face) - 1))
    return out


def rotation_x(deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])


# SAT triangle vs unit cube, after the original oriented cube's inverse transform.
def triangle_box_intersection(tri):
    tri = tri - 0.5
    basis = np.eye(3)
    edges = [tri[1] - tri[0], tri[2] - tri[1], tri[0] - tri[2]]
    axes = [*basis, np.cross(edges[0], edges[1])]
    axes.extend(np.cross(edge, axis) for edge in edges for axis in basis)
    for axis in axes:
        if axis @ axis < 1e-20:
            continue
        projection = tri @ axis
        radius = 0.5 * np.abs(axis).sum()
        if projection.min() > radius + 1e-9 or projection.max() < -radius - 1e-9:
            return False
    return True


checks = {}
front = by_name['front_plate_11_openings']
tris = [Polygon([front['vertices'][key][:2] for key in f['vertices']]) for f in front['faces'].values()]
outline = [(-10, 17), (10, 17), (11.5, 18.5), (11.5, 30.5), (10, 32), (-10, 32), (-11.5, 30.5), (-11.5, 18.5)]
centers = [(x, y) for y, xs in [(29, [-8.1, -2.7, 2.7, 8.1]), (24.5, [-5.4, 0, 5.4]), (20, [-8.1, -2.7, 2.7, 8.1])] for x in xs]
holes = [[(x + 2.25 * math.cos(i * math.pi / 6), y + 2.25 * math.sin(i * math.pi / 6)) for i in range(12)] for x, y in centers]
expected = Polygon(outline, holes)
union = unary_union(tris)
area_sum = sum(t.area for t in tris)
checks['front_160_triangles'] = len(tris) == 160
checks['front_expected_area_173_4375'] = abs(expected.area - 173.4375) < 1e-9
checks['front_triangle_sum_matches'] = abs(area_sum - expected.area) < 1e-9
checks['front_no_triangle_outside_or_across_hole'] = all(expected.buffer(1e-10).covers(t) for t in tris)
checks['front_no_overlap_or_missing_area'] = union.symmetric_difference(expected).area < 1e-9 and abs(union.area - area_sum) < 1e-9
checks['front_11_distinct_real_holes'] = len(union.interiors) == 11 and all(not union.covers(Point(x, y)) for x, y in centers)
checks['front_normals_face_negative_z'] = all(np.cross(*(np.array([front['vertices'][k] for k in f['vertices']])[1:] - np.array(front['vertices'][f['vertices'][0]])))[2] < 0 for f in front['faces'].values())
checks['slot_positions_rows_4_3_4'] = [s['local_asset_position'] for s in contract['slots']] == [[x, y, -42] for x, y in centers]
checks['caps_and_slots_follow_pitch'] = all(under(groups[s[k]]['uuid'], 'launcher_pitch') for s in contract['slots'] for k in ('name', 'cap'))
checks['radar_does_not_follow_pitch'] = not under(groups['radar']['uuid'], 'launcher_pitch') and under(groups['radar']['uuid'], 'yaw')
checks['base_does_not_follow_yaw'] = not under(groups['base']['uuid'], 'yaw')
pivot = np.array(groups['launcher_pitch']['origin'], dtype=float)
checks['pitch_pivot_matches_contract'] = list(pivot) == [0, 24.5, -24] == contract['groups']['launcher_pitch']['pivot']

fixed = [e for e in data['elements'] if e.get('original_source_cube')]
moving = [e for e in data['elements'] if under(e['uuid'], 'launcher_pitch')]
fixed_cubes = []
for e in fixed:
    p = points(e)
    inverse = np.linalg.inv(np.column_stack((p[1] - p[0], p[3] - p[0], p[4] - p[0])))
    fixed_cubes.append((e['name'], p[0], inverse, p.min(0), p.max(0)))

intersections = []
for deg in range(61):
    rot = rotation_x(deg)
    for e in moving:
        p = (points(e) - pivot) @ rot.T + pivot
        lo, hi = p.min(0), p.max(0)
        for name, origin, inv, boxlo, boxhi in fixed_cubes:
            if np.any(hi < boxlo) or np.any(lo > boxhi):
                continue
            local = (p - origin) @ inv.T
            if any(triangle_box_intersection(local[list(idx)]) for idx in triangle_indices(e)):
                intersections.append([deg, e['name'], name])
checks['no_surface_intersections_with_original_0_to_60_every_degree'] = not intersections

# BB 4.10 stores animated X/Y with the opposite sign of physical pose.
# This is independent of the Blender export's hand-created animation.
clip = next(a for a in data['animations'] if a['name'] == 'aim_demo')
channel = clip['animators'][groups['launcher_pitch']['uuid']]['keyframes']
physical = [(k['time'], -float(k['data_points'][0]['x'])) for k in channel]
checks['bb410_pitch_animation_agrees_with_glb_contract'] = physical == [(0, 0), (2, 35), (4, 55), (6, 0)]
yawkeys = clip['animators'][groups['yaw']['uuid']]['keyframes']
checks['bb410_yaw_animation_agrees_with_glb_demo'] = [(k['time'], -float(k['data_points'][0]['y'])) for k in yawkeys] == [(0, 0), (2, -35), (4, 35), (6, 0)]

report = {'checks': checks, 'passed': sum(checks.values()), 'failed': sum(not v for v in checks.values()),
          'front_polygon_area': expected.area, 'front_triangle_area_sum': area_sum, 'real_holes': len(union.interiors),
          'samples_degrees': list(range(61)), 'intersections': intersections, 'bb_physical_pitch_frames': physical,
          'model_sha256': hashlib.sha256(MODEL.read_bytes()).hexdigest(),
          'scope': 'Static BB geometry, source-cube SAT intersections, contract hierarchy and BB4 animation signs; not Minecraft runtime.'}
(ROOT / 'audit/geometry_report.json').write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps(report, indent=2))
raise SystemExit(bool(report['failed']))
