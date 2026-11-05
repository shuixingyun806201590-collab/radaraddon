"""NB-1 诺顿瞄准器方块模型工具：几何、隐藏面剔除、闪烁（z-fighting）检查、逐面贴图集。

生成器 build_norden_bombsight_assets.py 和测试 test_norden_model.py 共用。约定（Minecraft 1.20.1 方块模型）：
- 元素 from/to 单位为模型像素（1/16 格）；rotation 绕 origin 单轴旋转，右手系（FaceBakery 用 Axis.XP/YP/ZP.rotationDegrees）。
- 面 uv 的 u0 是从外面看这个面时的左边、v0 是上边；north/south 的 u 轴是 x，east/west 是 z，up/down 是 x（v 轴 z）。
闪烁定义：两个朝向相同、位于同一平面（相距 < PLANE_EPS 像素）的面，在至少一个采样点上互相重叠且该点向外没有被其他元素挡住。
"""
import math

DIRS = {
    'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0), 'down': (0, -1, 0), 'up': (0, 1, 0),
}
PLANE_EPS = 0.05     # model px; faces closer than this count as one plane
OUT = 0.05           # sample offset outward for occlusion tests (model px)
EDGE = 0.06          # exposure samples stay this far inside a face's edges (model px)


def rot_matrix(rotation):
    if not rotation:
        return None
    a = math.radians(rotation['angle'])
    c, s = math.cos(a), math.sin(a)
    ax = rotation['axis']
    if ax == 'x':
        return ((1, 0, 0), (0, c, -s), (0, s, c))
    if ax == 'y':
        return ((c, 0, s), (0, 1, 0), (-s, 0, c))
    return ((c, -s, 0), (s, c, 0), (0, 0, 1))


def mul(m, v):
    return tuple(m[i][0] * v[0] + m[i][1] * v[1] + m[i][2] * v[2] for i in range(3))


def mul_t(m, v):  # inverse of a rotation = transpose
    return tuple(m[0][i] * v[0] + m[1][i] * v[1] + m[2][i] * v[2] for i in range(3))


def to_world(e, p):
    m = rot_matrix(e.get('rotation'))
    if m is None:
        return p
    o = e['rotation']['origin']
    d = mul(m, (p[0] - o[0], p[1] - o[1], p[2] - o[2]))
    return (d[0] + o[0], d[1] + o[1], d[2] + o[2])


def to_local(e, p):
    m = rot_matrix(e.get('rotation'))
    if m is None:
        return p
    o = e['rotation']['origin']
    d = mul_t(m, (p[0] - o[0], p[1] - o[1], p[2] - o[2]))
    return (d[0] + o[0], d[1] + o[1], d[2] + o[2])


def inside(e, p, eps=1e-6):
    q = to_local(e, p)
    f, t = e['from'], e['to']
    return all(f[i] + eps < q[i] < t[i] - eps for i in range(3))


def face_frame(e, d):
    """World corners (c0 = top-left seen from outside, eu = along u, ev = along v (down)), normal and size (w, h) in px."""
    (x0, y0, z0), (x1, y1, z1) = e['from'], e['to']
    if d == 'north':
        c0, cu, cv = (x1, y1, z0), (x0, y1, z0), (x1, y0, z0)
    elif d == 'south':
        c0, cu, cv = (x0, y1, z1), (x1, y1, z1), (x0, y0, z1)
    elif d == 'west':
        c0, cu, cv = (x0, y1, z0), (x0, y1, z1), (x0, y0, z0)
    elif d == 'east':
        c0, cu, cv = (x1, y1, z1), (x1, y1, z0), (x1, y0, z1)
    elif d == 'up':
        c0, cu, cv = (x0, y1, z0), (x1, y1, z0), (x0, y1, z1)
    else:
        c0, cu, cv = (x0, y0, z1), (x1, y0, z1), (x0, y0, z0)
    w0, wu, wv = to_world(e, c0), to_world(e, cu), to_world(e, cv)
    eu = tuple(wu[i] - w0[i] for i in range(3))
    ev = tuple(wv[i] - w0[i] for i in range(3))
    m = rot_matrix(e.get('rotation'))
    n = DIRS[d] if m is None else mul(m, DIRS[d])
    return w0, eu, ev, n, (math.dist(w0, wu), math.dist(w0, wv))


def samples(e, d, k):
    c0, eu, ev, n, _ = face_frame(e, d)
    pts = []
    for i in range(k):
        for j in range(k):
            a, b = (i + 0.5) / k, (j + 0.5) / k
            pts.append(tuple(c0[t] + eu[t] * a + ev[t] * b for t in range(3)))
    return pts, n


def occluded(elements, p, n, skip):
    q = tuple(p[i] + n[i] * OUT for i in range(3))
    return any(inside(o, q) for idx, o in enumerate(elements) if idx not in skip)


def face_points(e, d, fracs):
    c0, eu, ev, n, _ = face_frame(e, d)
    return [tuple(c0[t] + eu[t] * a + ev[t] * b for t in range(3)) for a in fracs for b in fracs], n


def world_box(e):
    """World AABB of an element (corners through its rotation)."""
    pts = [to_world(e, (x, y, z)) for x in (e['from'][0], e['to'][0]) for y in (e['from'][1], e['to'][1]) for z in (e['from'][2], e['to'][2])]
    return [min(p[i] for p in pts) for i in range(3)], [max(p[i] for p in pts) for i in range(3)]


def near_face(elements, idx, d):
    """Indices of the other elements whose box reaches the slab just outside this face (the only possible occluders)."""
    c0, eu, ev, n, _ = face_frame(elements[idx], d)
    corners = [tuple(c0[t] + eu[t] * a + ev[t] * b + n[t] * OUT for t in range(3)) for a in (0, 1) for b in (0, 1)]
    lo = [min(p[i] for p in corners) - 1e-6 for i in range(3)]
    hi = [max(p[i] for p in corners) + 1e-6 for i in range(3)]
    out = []
    for j, o in enumerate(elements):
        if j == idx:
            continue
        bl, bh = world_box(o)
        if all(bl[i] <= hi[i] and bh[i] >= lo[i] for i in range(3)):
            out.append(j)
    return out


def cut_fracs(elements, idx, d, cand, base=24):
    """Sample fractions along the face that hit every strip an occluder can leave: a fine grid and the midpoints between
    every occluder boundary projected on the face (exact for axis-aligned occluders), kept EDGE px inside the face edges."""
    e = elements[idx]
    c0, eu, ev, n, (w, h) = face_frame(e, d)
    us, vs = {0.0, 1.0}, {0.0, 1.0}
    for j in cand:
        o = elements[j]
        for corner in [(x, y, z) for x in (o['from'][0], o['to'][0]) for y in (o['from'][1], o['to'][1]) for z in (o['from'][2], o['to'][2])]:
            p = to_world(o, corner)
            r = tuple(p[t] - c0[t] for t in range(3))
            a = sum(r[t] * eu[t] for t in range(3)) / max(1e-12, w * w)
            b = sum(r[t] * ev[t] for t in range(3)) / max(1e-12, h * h)
            if 0 < a < 1:
                us.add(a)
            if 0 < b < 1:
                vs.add(b)
    grid = [(i + 0.5) / base for i in range(base)]

    def mids(cuts, size):
        # points EDGE px inside the face edges: strips narrower than that are a vertex touching, not a visible surface
        lo, hi = min(0.5, EDGE / max(size, 1e-9)), max(0.5, 1 - EDGE / max(size, 1e-9))
        c = sorted(cuts)
        m = [(c[i] + c[i + 1]) / 2 for i in range(len(c) - 1) if c[i + 1] - c[i] > 1e-6]
        return sorted(min(hi, max(lo, x)) for x in set(grid) | set(m) | {0.0, 1.0})
    return mids(us, w), mids(vs, h)


def exposed_points(elements, idx, d):
    """Points of the face (on its cut grid) not covered by another element just outside it."""
    e = elements[idx]
    cand = near_face(elements, idx, d)
    fu, fv = cut_fracs(elements, idx, d, cand)
    c0, eu, ev, n, _ = face_frame(e, d)
    occ = [elements[j] for j in cand]
    out = []
    for a in fu:
        for b in fv:
            p = tuple(c0[t] + eu[t] * a + ev[t] * b for t in range(3))
            q = tuple(p[t] + n[t] * OUT for t in range(3))
            if not any(inside(o, q) for o in occ):
                out.append(p)
    return out


def cull_hidden(elements):
    """Drops a face only when no point of it is exposed (R8: the old 6x6 sampling missed a 0.5 px rim around the head top
    and dropped a visible face, which showed as a gap). Returns the count dropped."""
    dropped = 0
    for idx, e in enumerate(elements):
        for d in list(e['faces']):
            if not exposed_points(elements, idx, d):
                del e['faces'][d]
                dropped += 1
    return dropped


def holes(elements):
    """Visible surface with no face: a face missing from the model whose geometry is exposed. [(element, face)]."""
    out = []
    for idx, e in enumerate(elements):
        for d in DIRS:
            if d in e['faces']:
                continue
            if exposed_points(elements, idx, d):
                out.append((e['name'], d))
    return out


def in_face(e, d, p):
    c0, eu, ev, n, (w, h) = face_frame(e, d)
    r = tuple(p[i] - c0[i] for i in range(3))
    if abs(sum(r[i] * n[i] for i in range(3))) > PLANE_EPS:
        return False
    a = sum(r[i] * eu[i] for i in range(3)) / max(1e-12, w * w)
    b = sum(r[i] * ev[i] for i in range(3)) / max(1e-12, h * h)
    return 1e-6 < a < 1 - 1e-6 and 1e-6 < b < 1 - 1e-6


def same_flat(fa, fb):
    """Generator-side rule: both faces paint the same single flat colour swatch (key 'flat')."""
    return bool(fa.get('flat')) and fa.get('flat') == fb.get('flat')


def zfight(elements, k=9, allow=same_flat):
    """Visible coplanar same-facing overlaps: [(name a, face, name b, face)]. allow(face a, face b) may excuse a pair whose
    two faces show one identical flat colour: the depth test may pick either, and either looks the same (R9, polygon knob
    ends). Anything else coplanar and visible is a flicker."""
    faces = [(i, d) for i, e in enumerate(elements) for d in e['faces']]
    frames = {(i, d): face_frame(elements[i], d) for i, d in faces}
    out = []
    for x in range(len(faces)):
        ia, da = faces[x]
        c0a, _, _, na, _ = frames[faces[x]]
        for y in range(x + 1, len(faces)):
            ib, db = faces[y]
            if ia == ib:
                continue
            c0b, _, _, nb, _ = frames[faces[y]]
            if sum(na[i] * nb[i] for i in range(3)) < 0.9999:
                continue
            if abs(sum((c0a[i] - c0b[i]) * na[i] for i in range(3))) > PLANE_EPS:
                continue
            if allow and allow(elements[ia]['faces'][da], elements[ib]['faces'][db]):
                continue
            pts, n = samples(elements[ia], da, k)
            if any(in_face(elements[ib], db, p) and not occluded(elements, p, n, {ia, ib}) for p in pts):
                out.append((elements[ia]['name'], da, elements[ib]['name'], db))
    return out


def check_ranges(elements):
    bad = []
    for e in elements:
        if any(v < -16 or v > 32 for v in e['from'] + e['to']):
            bad.append(e['name'] + ' out of -16..32')
        r = e.get('rotation')
        if r and (r['angle'] not in (-45, -22.5, 0, 22.5, 45) or r['axis'] not in 'xyz'):
            bad.append(e['name'] + ' bad rotation')
    return bad
