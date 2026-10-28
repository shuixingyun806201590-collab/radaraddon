"""TR-1 履带动画常识检查（R1）：穿模 / 关节脱开 / 履带板接缝 / 贴图闪烁。纯 Python，读 geometry.py 的同一份几何与姿态公式。

- 穿模：四种格（中间 / 车头诱导轮 / 车尾主动轮 / 单独）× 左右 × 减震 5 档（满伸长 → 0.75 行程）× 行驶距离 0..8 px（履带板相位两个周期），
  静态方块模型（安装板 / 侧裙 / 挡泥板，按格种类与左右的变体）+ 显示中的活动件变成有向包围盒，两两做分离轴测试：
  不同骨骼的两块穿入 > TOL 且不在 geometry.ALLOWED 里 → 记一条（履带板之间、履带板与轮子、齿与履带板都不许）。
- 相邻格：端格 + 紧挨着的中间格。压缩相同（平地）时跨格的件同样规则；压缩不同（各格独立减震，下段在格界有台阶）时
  不查履带板之间，其余跨格的件允许 TOL_STEP。
- 接缝：中间格 + 中间格（同相）下段 8 块等距；中间格 / 端格之间，下段格界两侧最近两块的间距 = 节距。
- 脱开：轮轴都插在安装板里；端格履带板沿路径首尾相接（相邻两块中心距 = 节距）。
- 闪烁：静载 / 压到底 / 伸到底 × 四种格，用 tools/ai/zfight_lib.find 查共面重叠的外露面（静态元素只查它画出来的面）。
用法：python art/track/animcheck.py [--verbose]；tools/ai/test_track_assets.py 会调用。
"""
import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import geometry as G  # noqa: E402
sys.path.insert(0, str(HERE.parents[1] / "tools/ai"))
from zfight_lib import find, FACE_NAME  # noqa: E402

TOL = 0.05
TOL_STEP = 0.25   # px：相邻两格压缩不同（台阶处）时跨格的件允许的贴合误差
TOUCH = 0.05
CELLS = ((True, True), (False, True), (True, False), (False, False))  # (front, back) → 中间 / 车头格 / 车尾格 / 单独


def sat_depth(a, b):
    _, ca, aa, ha = a
    _, cb, ab, hb = b
    d = [cb[j] - ca[j] for j in range(3)]
    axes = list(aa) + list(ab)
    for u in aa:
        for v in ab:
            cr = (u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
            n = math.sqrt(sum(x * x for x in cr))
            if n > 1e-6:
                axes.append(tuple(x / n for x in cr))
    best = float("inf")
    for L in axes:
        ra = sum(ha[k] * abs(sum(aa[k][j] * L[j] for j in range(3))) for k in range(3))
        rb = sum(hb[k] * abs(sum(ab[k][j] * L[j] for j in range(3))) for k in range(3))
        dist = abs(sum(d[j] * L[j] for j in range(3)))
        best = min(best, ra + rb - dist)
    return best


def comps(kind):
    top = 0.75 * G.KINDS[kind]["travel"]
    return [top * ci / 4 for ci in range(5)]


def cell_cubes(mdl, kind, front, back, right):
    v = G.variant_of(G.cell_type(front, back))
    return G.static_boxes(kind, v, not right) + mdl.cubes


def visible_obbs(mdl, cubes, p, shift=(0.0, 0.0, 0.0)):
    ob = G.obbs(cubes, G.bone_frames(mdl, p), shift)
    return [(o, c) for o, c in zip(ob, cubes) if G.bone_visible(c["bone"], p)]


def scan(items, worst, name, touch=None, cross=None, skip=None, tol=TOL):
    """items：[(obb, cube, 标签)]；cross = 只查标签不同的对（相邻格）；skip(cube, cube) → 这对不查。"""
    rad = [math.sqrt(sum(h * h for h in o[3])) for o, _, _ in items]
    for i in range(len(items)):
        oi, ci, ti = items[i]
        for j in range(i + 1, len(items)):
            oj, cj, tj = items[j]
            if cross is not None and ti == tj:
                continue
            if skip is not None and skip(ci, cj):
                continue
            if cross is None and ci["bone"] == cj["bone"] and ci["bone"] != "root":
                continue
            if cross is None and ci["bone"] == "root" and cj["bone"] == "root":
                continue
            if math.dist(oi[1], oj[1]) > rad[i] + rad[j] + TOUCH:
                continue
            dep = sat_depth(oi, oj)
            key = frozenset((ci["part"], cj["part"]))
            if touch is not None:
                touch.setdefault((i, ci["part"]), []).append((cj["part"], dep))
                touch.setdefault((j, cj["part"]), []).append((ci["part"], dep))
            if dep > tol and key not in G.ALLOWED:
                w = ((cross + " ") if cross else "") + " × ".join(sorted((ci["part"], cj["part"])))
                if dep > worst.get(w, (0, ""))[0]:
                    worst[w] = (dep, name)


def link_centres(kind, p):
    """显示中的履带板中心（模型坐标 y, z），按池序号。"""
    out = []
    for i in range(G.link_pool(kind)):
        v = p[f"link{i}"]
        if v[3]:
            ry, rz = G.link_rest(kind, i)
            out.append((ry + v[0], rz + v[1]))
    return out


def check(kind, verbose=False):
    mdl = G.build(kind)
    problems, worst = [], {}
    dists = [0.5 * i / 16 for i in range(17)]
    for right in (True, False):
        for front, back in CELLS:
            cubes = cell_cubes(mdl, kind, front, back, right)
            cname = G.variant_of(G.cell_type(front, back))
            for comp in comps(kind):
                for d in dists:
                    name = f"{'R' if right else 'L'} {cname} comp={comp:.3f} d={d * 16:.1f}px"
                    p = G.pose(kind, comp, d, right, front, back)
                    items = [(o, c, "a") for o, c in visible_obbs(mdl, cubes, p)]
                    touch = {}
                    scan(items, worst, name, touch)
                    for (i, part), lst in touch.items():
                        if part == "axle" and max((dep for q, dep in lst if q == "casing"), default=-1e9) < -TOUCH:
                            problems.append(f"{kind} [{name}]: 轮轴没插进安装板")
                    # 端格 / 单独：沿路径相邻两块中心距 = 节距（首尾相接，不重叠不留大缝）
                    cs = link_centres(kind, p)
                    if G.cell_type(front, back) != G.MID:
                        gaps = [math.dist(cs[i], cs[i + 1]) for i in range(len(cs) - 1)]
                        if any(g > G.LINK_PITCH + 1e-6 or g < 0.8 * G.LINK_PITCH for g in gaps):
                            problems.append(f"{kind} [{name}]: 端格履带板间距 {[round(g, 2) for g in gaps]}")
    # 相邻格：端格 + 紧挨着的中间格，各自压缩独立；以及两格之间下段接缝
    for right in (True, False):
        for front, back in ((False, True), (True, False)):
            # 右侧：车头格在 −Z（中间格在 +16），车尾格在 +Z（中间格在 −16）；左侧反过来
            sh = (16.0 if not front else -16.0) * (1 if right else -1)
            ce = cell_cubes(mdl, kind, front, back, right)
            cm = cell_cubes(mdl, kind, True, True, right)
            for ca in comps(kind):
                for cb in comps(kind):
                    for d in dists[::2]:
                        name = f"{'R' if right else 'L'} {'front' if not front else 'rear'}+mid compE={ca:.3f} compM={cb:.3f} d={d * 16:.1f}px"
                        pe = G.pose(kind, ca, d, right, front, back)
                        pm = G.pose(kind, cb, d, right, True, True)
                        items = [(o, c, "e") for o, c in visible_obbs(mdl, ce, pe)]
                        items += [(o, c, "m") for o, c in visible_obbs(mdl, cm, pm, (0.0, 0.0, sh))]
                        if abs(ca - cb) < 1e-12:
                            scan(items, worst, name, cross="相邻格")
                            # 下段格界：端格离 B 最近那块沿斜段到 B 的距离 + 中间格离格界最近那块到格界的距离 = 节距
                            u = G.susp_px(kind, ca)
                            bz = 8.0 * (1 if not front else -1) * (1 if right else -1)
                            by = G.y_b0(kind) + u
                            e_c = link_centres(kind, pe)
                            m_c = [(y, z + sh) for y, z in link_centres(kind, pm) if abs(y - by) < 1e-9]
                            de = min(math.dist(c, (by, bz)) for c in e_c)
                            dm = min(abs(z - bz) for y, z in m_c)
                            if abs(de + dm - G.LINK_PITCH) > 1e-6:
                                problems.append(f"{kind} [{name}]: 下段格界两侧最近两块沿履带距离 {de:.3f} + {dm:.3f} ≠ {G.LINK_PITCH}")
                        else:
                            # 压缩不同：两格下段高度不同（各格独立减震），履带板之间跨格允许错开，只查轮子 / 静态件
                            belt = {"link", "conn", "horn"}
                            scan(items, worst, name, cross="相邻格", tol=TOL_STEP,
                                 skip=lambda a, b: a["part"] in belt and b["part"] in belt)
    # 两格中间格：下段 8 块等距
    for d in dists:
        p = G.pose(kind, G.static_comp(kind), d, True)
        zs = sorted([z for y, z in link_centres(kind, p) if abs(y - G.y_b0(kind)) < 1e-9] +
                    [z + 16 for y, z in link_centres(kind, p) if abs(y - G.y_b0(kind)) < 1e-9])
        gaps = [zs[i + 1] - zs[i] for i in range(len(zs) - 1)]
        if len(zs) != 8 or any(abs(g - G.LINK_PITCH) > 1e-9 for g in gaps):
            problems.append(f"{kind} d={d * 16:.1f}px: 两格下段履带板 {len(zs)} 块，间距 {[round(g, 3) for g in gaps]}")
    for w, (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}: {w} 穿入 {dep:.2f} px（最深在 {name}）")
    # 贴图闪烁
    face_ids = ("east", "west", "up", "down", "south", "north")
    for pname, comp in (("static", G.static_comp(kind)), ("bump", 0.75 * G.KINDS[kind]["travel"]), ("droop", 0.0)):
        for right in (True, False):
            for front, back in CELLS:
                cubes = cell_cubes(mdl, kind, front, back, right)
                p = G.pose(kind, comp, 0.019, right, front, back)
                vis = [(o, c) for o, c in visible_obbs(mdl, cubes, p)]
                ob = [(k,) + tuple(o[1:]) for k, (o, c) in enumerate(vis)]

                def rendered(k, fi, vis=vis):
                    c = vis[k][1]
                    if c["bone"] == "root":
                        return face_ids[fi] in c["faces"]
                    return c["mats"][face_ids[fi]] != "clear"

                for area, a, fa, b, fb, ctr in find(ob, rendered=rendered):
                    problems.append(f"{kind} [{pname} {'R' if right else 'L'} {G.variant_of(G.cell_type(front, back))}]: ZFIGHT "
                                    f"{vis[a][1]['part']} {FACE_NAME[fa]} × {vis[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: {w} {dep:.3f} @ {name}")
    return problems


def run(verbose=False, kinds=None):
    problems = []
    for kind in kinds or G.KINDS:
        problems += check(kind, verbose)
    for m in problems if verbose else problems[:40]:
        print(m)
    print("OK" if not problems else f"FAILED {len(problems)}")
    return problems


if __name__ == "__main__":
    sys.exit(1 if run("--verbose" in sys.argv) else 0)
