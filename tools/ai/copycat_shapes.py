#!/usr/bin/env python3
"""Copycats+（mod id copycats，1.20.1）方块外形：离线拼车 / 预览 / 净空检查用。

几何照抄 Copycats+ `CCShapes`（multiloader 分支源码，与 3.0.10 jar 同）：每种形状先按"朝南"定义（MC 方块内坐标 0..1，
x 东、y 上、z 南），再按 facing 变换：水平方向 rotateY(toYRot)（南 0、西 90、北 180、东 270，`MutableAABB.rotateY`：
90 → (1−z, y, x)）；UP = rotateX(90)（(x, z, 1−y)）、DOWN = rotateX(270)；half=top = flipY。
- slope：朝 facing 升高的 45° 楔（facing 一侧满高）；
- slope_layer（layers 1..8）：layers ≤ 4 从 0 升到 layers/4 格；> 4 从 (layers−4)/4 升到 1 格；
- layer（layers 1..8）：厚 layers×2 px，贴在 facing 的反面、朝 facing 长；
- slice：沿 x 的方条，宽高 layers×2 px，贴在 facing 一侧的底边（top 贴顶边）；
- vertical_slice：竖条，贴 facing 一侧、facing 顺时针侧的竖边；
- beam：8×8 px 方梁沿 axis。
方块实体：单材质 copycat = {"Item": {"id": 材质, "Count": 1b}, "Material": {"Name": 材质}, "EnableCT": 1b, "id": "copycats:copycat"}
（项目里 AI 蓝图同格式）。**必须带 Item**：Create `CopycatBlockEntity.read` 在服务端按"消耗掉的物品能换出的方块"校验材质，对不上就把材质重置成
copycat 底座（游戏里是空的 X 框）——GV-15 第一版不写 Item，实机整车都是 X 框（用户 11-03 截图）。
"""
from __future__ import annotations

YROT = {"south": 0, "west": 90, "north": 180, "east": 270}
BOX_FACES = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]


def copycat_nbt(material):
    # Count 用 True 写成 TAG_Byte 1（ItemStack 的 Count 是 byte）
    return {"Item": {"id": material, "Count": True}, "Material": {"Name": material}, "EnableCT": True, "id": "copycats:copycat"}


def _rot_y(p, a):
    x, y, z = p
    a %= 360
    if a == 90:
        return (1 - z, y, x)
    if a == 180:
        return (1 - x, y, 1 - z)
    if a == 270:
        return (z, y, 1 - x)
    return p


def _rot_x(p, a):
    x, y, z = p
    a %= 360
    if a == 90:
        return (x, z, 1 - y)
    if a == 180:
        return (x, 1 - y, 1 - z)
    if a == 270:
        return (x, 1 - z, y)
    return p


def box(x0, y0, z0, x1, y1, z1):
    """8 角（顺序同 ground_blueprint.box_corners：x 外层、y、z 内层）+ 六个面。"""
    return [(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)], [list(f) for f in BOX_FACES]


def wedge(a, b):
    """朝南的斜面柱：底满、北边高 a、南边高 b（格）。"""
    v = [(0, 0, 0), (0, 0, 1), (0, b, 1), (0, a, 0), (1, 0, 0), (1, 0, 1), (1, b, 1), (1, a, 0)]
    faces = [[0, 3, 2, 1], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [3, 7, 6, 2]]
    if a > 1e-9:
        faces.append([0, 4, 7, 3])
    return v, faces


def _apply(poly, fn):
    v, faces = poly
    return [fn(p) for p in v], faces


def _dedupe(poly):
    """去掉面里重合的顶点（a = 0 的楔两侧是三角形）。"""
    v, faces = poly
    out = []
    for f in faces:
        g = []
        for i in f:
            if not g or v[i] != v[g[-1]]:
                g.append(i)
        if len(g) > 1 and v[g[0]] == v[g[-1]]:
            g.pop()
        if len(g) >= 3:
            out.append(g)
    return v, out


def _facing(poly, facing):
    if facing in YROT:
        return _apply(poly, lambda p: _rot_y(p, YROT[facing]))
    if facing == "up":
        return _apply(poly, lambda p: _rot_x(p, 90))
    if facing == "down":
        return _apply(poly, lambda p: _rot_x(p, 270))
    raise ValueError(facing)


def _half(poly, half):
    return _apply(poly, lambda p: (p[0], 1 - p[1], p[2])) if half == "top" else poly


def polys(name, props):
    """方块外形（MC 方块内坐标）的凸多面体表 [(顶点, 面)]；不认识的方块按整格。"""
    kind = name.split(":", 1)[1] if ":" in name else name
    facing = props.get("facing", "south")
    half = props.get("half", "bottom")
    n = int(props.get("layers", 8))
    if kind == "copycat_slope":
        return [_dedupe(_facing(_half(wedge(0.0, 1.0), half), facing))]
    if kind == "copycat_slope_layer":
        a, b = (0.0, n / 4.0) if n <= 4 else ((n - 4) / 4.0, 1.0)
        return [_dedupe(_facing(_half(wedge(a, b), half), facing))]
    if kind == "copycat_layer":
        return [_facing(box(0, 0, 0, 1, 1, n * 2 / 16.0), facing)]
    if kind == "copycat_slice":
        t = n * 2 / 16.0
        return [_facing(_half(box(0, 0, 1 - t, 1, t, 1), half), facing)]
    if kind == "copycat_vertical_slice":
        t = n * 2 / 16.0
        return [_facing(box(1 - t, 0, 1 - t, 1, 1, 1), facing)]
    if kind == "copycat_beam":
        poly = box(4 / 16, 4 / 16, 0, 12 / 16, 12 / 16, 1)
        axis = props.get("axis", "z")
        if axis == "y":
            poly = _apply(poly, lambda p: _rot_x(p, 90))
        elif axis == "x":
            poly = _apply(poly, lambda p: _rot_y(p, 270))
        return [poly]
    if kind.endswith("trapdoor") and props.get("open") != "true":
        y0 = 13 / 16 if half == "top" else 0.0
        return [box(0, y0, 0, 1, y0 + 3 / 16, 1)]
    return [box(0, 0, 0, 1, 1, 1)]


def to_vehicle(poly, r, u, f, ground_clear):
    """方块内坐标 → 车体系（车头朝南：+f = +z，右 +r = −x）。"""
    v, faces = poly
    return [(r - (x - 0.5), ground_clear + u + y, f + (z - 0.5)) for x, y, z in v], faces


def planes(poly):
    """凸多面体的外法向平面 [(n, d)]（n·p ≤ d 为内）。"""
    v, faces = poly
    c = [sum(p[i] for p in v) / len(v) for i in range(3)]
    out = []
    for f in faces:
        p0, p1, p2 = v[f[0]], v[f[1]], v[f[2]]
        a = [p1[i] - p0[i] for i in range(3)]
        b = [p2[i] - p0[i] for i in range(3)]
        n = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]
        d = sum(n[i] * p0[i] for i in range(3))
        if sum(n[i] * c[i] for i in range(3)) > d:
            n, d = [-x for x in n], -d
        out.append((n, d))
    return out


def inside(pl, p, eps=1e-6):
    for n, d in pl:
        ln = (n[0] * n[0] + n[1] * n[1] + n[2] * n[2]) ** 0.5 or 1.0
        if n[0] * p[0] + n[1] * p[1] + n[2] * p[2] > d - eps * ln:
            return False
    return True
