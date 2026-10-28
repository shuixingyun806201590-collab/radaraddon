"""TR-1 履带动画常识检查：穿模 / 关节脱开 / 贴图闪烁。纯 Python，读 geometry.py 的同一份几何与姿态公式。

- 穿模：减震压缩全程（满伸长 → 0.75 行程限位）× 行驶距离 0..8 px（履带板相位 2 个周期、负重轮 8 边形 / 端轮 16 边形各过 1 个对称周期）
  × 四种格（中间格、−Z 端格、+Z 端格、单独一格）× 左右两侧，安装板 + 显示中的活动件变成有向包围盒（OBB）两两做分离轴测试：
  不同骨骼的两块穿入 > TOL 且不在 geometry.ALLOWED 里 → 记一条。
- 相邻格：端格 + 紧挨着的中间格（各自压缩独立）放在一起查跨格的件（规则同上，履带板滑进端轮允许）；
  两格中间格（同相）查 8 块履带板等距（缝 = 节距 − 板长）、每块中心在本格内（回绕）。
- 脱开：轮轴—安装板每帧都得接着；端格显示的履带板都接着端轮。
- 闪烁：静载 / 压到底 / 伸到底三种姿态 × 四种格，用 tools/ai/zfight_lib.find 查共面重叠的外露面（安装板只查它画出来的面）。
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

TOL = 0.05     # px：允许的数值贴合误差
TOUCH = 0.05   # px：小于这个间隙算"接着"
CELLS = (("mid", False, False), ("endNeg", True, False), ("endPos", False, True), ("single", True, True))


def sat_depth(a, b):
    """分离轴：最小穿入深度（负数 = 分开距离的近似下界）。"""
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
    k = G.KINDS[kind]
    top = 0.75 * k["travel"]
    return [top * ci / 4 for ci in range(5)]


def visible(mdl, cubes, p):
    return [G.bone_visible(c["bone"], p) for c in cubes]


def pair_scan(ob, parts, bones, vis, worst, name, touch=None, skip_same_bone=True):
    rad = [math.sqrt(sum(h * h for h in o[3])) for o in ob]
    for i in range(len(ob)):
        if not vis[i]:
            continue
        for j in range(i + 1, len(ob)):
            if not vis[j] or (skip_same_bone and bones[i] == bones[j]):
                continue
            if math.dist(ob[i][1], ob[j][1]) > rad[i] + rad[j] + TOUCH:
                continue
            dep = sat_depth(ob[i], ob[j])
            key = frozenset((parts[i], parts[j]))
            if touch is not None:
                touch[(i, j)] = dep
            if dep > TOL and key not in G.ALLOWED:
                w = (parts[i], parts[j])
                if dep > worst.get(w, (0, ""))[0]:
                    worst[w] = (dep, name)


def check(kind, verbose=False):
    mdl = G.build(kind)
    cubes = G.all_cubes(mdl)
    parts = [c["part"] for c in cubes]
    bones = [c["bone"] for c in cubes]
    problems = []
    worst = {}
    dists = [0.5 * i / 16 for i in range(17)]  # 0..8 px
    for right in (True, False):
        for cell, en, ep in CELLS:
            for comp in comps(kind):
                for d in dists:
                    name = f"{'R' if right else 'L'} {cell} comp={comp:.3f} d={d * 16:.1f}px"
                    p = G.pose(kind, comp, d, right, en, ep)
                    ob = G.obbs(cubes, G.bone_frames(mdl, p))
                    vis = visible(mdl, cubes, p)
                    touch = {}
                    pair_scan(ob, parts, bones, vis, worst, name, touch)
                    # 脱开：每根显示中的轮轴都插在安装板里；端格上下两段里最靠端轮的那块履带板接着端轮
                    for i, c in enumerate(cubes):
                        if not vis[i] or c["part"] != "axle":
                            continue
                        best = max((touch.get((min(i, j), max(i, j)), -1e9) for j in range(len(cubes))
                                    if vis[j] and parts[j] == "casing"), default=-1e9)
                        if best < -TOUCH:
                            problems.append(f"{kind} [{name}]: axle#{i}–casing 脱开 {-best:.2f} px")
                    if p["show_end"]:
                        for run in ("link_b", "link_t"):
                            shown = [i for i, c in enumerate(cubes) if vis[i] and c["bone"].startswith(run)]
                            if not shown:
                                continue
                            ze = p["end_z"]
                            near = min(shown, key=lambda i: abs(ob[i][1][2] - ze))
                            best = max((touch.get((min(near, j), max(near, j)), -1e9) for j in range(len(cubes))
                                        if vis[j] and parts[j] == "endw"), default=-1e9)
                            if best < -TOUCH:
                                problems.append(f"{kind} [{name}]: {run} 最靠端轮的一块没接上端轮（差 {-best:.2f} px）")
    # 相邻格：端格 + 紧挨着的中间格（−Z 外端的端格，中间格在 +16；+Z 外端的，在 −16）；各自压缩独立
    for right, en, ep, sh in ((r, e, not e, 16.0 if e else -16.0) for r in (True, False) for e in (True, False)):
        for ca in comps(kind):
            for cb in comps(kind):
                for d in dists[::2]:
                    pa = G.pose(kind, ca, d, right, en, ep)
                    pb = G.pose(kind, cb, d, right)
                    oa = G.obbs(cubes, G.bone_frames(mdl, pa))
                    obb = G.obbs(cubes, G.bone_frames(mdl, pb), (0.0, 0.0, sh))
                    va, vb = visible(mdl, cubes, pa), visible(mdl, cubes, pb)
                    ob = oa + obb
                    n = len(cubes)
                    vis = va + vb
                    pp = parts + parts
                    bb = [f"a:{b}" for b in bones] + [f"b:{b}" for b in bones]
                    name = f"{'R' if right else 'L'} {'endNeg' if en else 'endPos'}+mid compA={ca:.3f} compB={cb:.3f} d={d * 16:.1f}px"
                    # 只查跨格的对
                    rad = [math.sqrt(sum(h * h for h in o[3])) for o in ob]
                    for i in range(n):
                        if not vis[i] or pp[i] == "casing":
                            continue
                        for j in range(n, 2 * n):
                            if not vis[j] or pp[j] == "casing" or math.dist(ob[i][1], ob[j][1]) > rad[i] + rad[j] + TOUCH:
                                continue
                            dep = sat_depth(ob[i], ob[j])
                            if dep > TOL and frozenset((pp[i], pp[j])) not in G.ALLOWED:
                                w = ("相邻格 " + pp[i], pp[j])
                                if dep > worst.get(w, (0, ""))[0]:
                                    worst[w] = (dep, name)
    # 两格中间格同相：两格共 8 块履带板沿 z 排开，相邻两块的缝都 = 节距 − 板长（回绕后不重叠、不留大缝）
    for d in dists:
        p = G.pose(kind, G.static_comp(kind), d, True)
        for run in ("link_b", "link_t"):
            spans = []
            for cell in (0.0, 16.0):
                for i in range(G.LINKS):
                    z0, z1 = G.link_z(i)
                    a = G.world_point(mdl, f"{run}{i}", (0.0, 0.0, z0), p)[2] + cell
                    spans.append((a, a + (z1 - z0)))
            spans.sort()
            gaps = [spans[k + 1][0] - spans[k][1] for k in range(len(spans) - 1)]
            if any(abs(g - (G.LINK_PITCH - G.LINK_LEN)) > 1e-9 for g in gaps):
                problems.append(f"{kind} d={d * 16:.1f}px: {run} 两格履带板间隙 {[round(g, 3) for g in gaps]} 不全是 {G.LINK_PITCH - G.LINK_LEN}")
            if any(abs((a + b) / 2) > 8.0 + 1e-9 and abs((a + b) / 2 - 16.0) > 8.0 + 1e-9 for a, b in spans):
                problems.append(f"{kind} d={d * 16:.1f}px: {run} 有履带板中心不在本格内")
    for (a, b), (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}: {a} × {b} 穿入 {dep:.2f} px（最深在 {name}）")
    # 贴图闪烁：静载、压到底、伸到底 × 四种格
    face_ids = ("east", "west", "up", "down", "south", "north")  # zfight_lib 面序号：x+ x− y+ y− z+ z−
    casing_faces = {i: set(c["faces"]) for i, c in enumerate(cubes) if c["part"] == "casing"}
    sc = G.static_comp(kind)
    for pname, comp in (("static", sc), ("bump", 0.75 * G.KINDS[kind]["travel"]), ("droop", 0.0)):
        for cell, en, ep in CELLS:
            p = G.pose(kind, comp, 0.019, True, en, ep)
            vis = visible(mdl, cubes, p)
            idx = [i for i in range(len(cubes)) if vis[i]]
            ob_all = G.obbs(cubes, G.bone_frames(mdl, p))
            ob = [ob_all[i] for i in idx]

            def rendered(k, fi):
                i = idx[k]
                return i not in casing_faces or face_ids[fi] in casing_faces[i]

            for area, a, fa, b, fb, ctr in find([(k,) + tuple(o[1:]) for k, o in enumerate(ob)], rendered=rendered):
                i, j = idx[a], idx[b]
                problems.append(f"{kind} [{pname} {cell}]: ZFIGHT {parts[i]}#{i} {FACE_NAME[fa]} × {parts[j]}#{j} {FACE_NAME[fb]} "
                                f"{area:.2f} px² @ {ctr}")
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
