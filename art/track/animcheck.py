"""TR-2 履带动画常识检查：整排（1–4 格）× 端轮偏移（预设 + 可调范围四角 + 挡泥板上限）× 减震（静载 / 压到底 / 伸到底 /
交错 / 随机）× 行驶相位，读 geometry.py 的同一份几何与姿态公式（游戏里 TrackLoop / TrackPose 同式）。

- 环带：每个圆都在环内（圆心到环带折线距离 ≥ ρ）、环逆时针、沿弧长连续不跳；块数 = 静载环长 / 节距取整，当前节距在 0.9–1.1 倍节距。
- 穿模：各格静态方块模型（安装板 / 侧裙 / 挡泥板，按格种类、左右、装没装侧裙）+ 各格轮子（负重轮 / 诱导轮 / 主动轮，含扳手偏移）
  + 整排履带板，变成有向包围盒做分离轴测试：不同件穿入 > TOL 且不在 geometry.ALLOWED 里 → 记一条。履带板之间只查环上相邻两块。
  侧裙装着时端轮只到 geometry.fender_dy_max（再高游戏里会自动拆侧裙）。
- 轮轴都插在安装板里。
- TR-6 F 平衡肘：4 / 5 格一排按平衡肘再扫一遍（含组内一格压到底、一格伸到底的满摆角，两个方向 × 液气；F R3 再加组内两轮垂到下垂限位、
  一轮压到底另一轮垂到下垂限位）：支架 / 两臂 / 弹簧不穿履带板与负重轮。
- 闪烁：四种格 × 左右 × 默认 / 前伸，静态元素只查它画出来的面（tools/ai/zfight_lib.find）。
用法：python art/track/animcheck.py [--verbose]；tools/ai/test_track_assets.py 会调用。
"""
import math
import random
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import geometry as G  # noqa: E402
sys.path.insert(0, str(HERE.parents[1] / "tools/ai"))
from zfight_lib import find, FACE_NAME  # noqa: E402

TOL = 0.05
TOUCH = 0.05
# TR-5 下段绕方块棱时履带反弯（凹折：后一块 rotX 比前一块大）：整块刚体板的胶垫（外表面那块 link）在棱那一侧碰一点（真履带板
# 胶垫会压缩，碰的那一面贴着棱、被方块挡住）。只放宽相邻两块胶垫对胶垫到 BACKBEND_TOL；导向齿 / 连接器 / 轮子 / 凸弯照 TOL
BACKBEND_TOL, BACKBEND_TURN = 0.35, 1e-6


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


def comp_patterns(kind, n, seed):
    k = G.KINDS[kind]
    top, sc = k["travel"], G.static_comp(kind)   # TR-3：画面减震到整个物理行程（susp_px 在挡泥板处截住）
    rnd = random.Random(seed)
    return [("static", [sc] * n), ("bump", [top] * n), ("droop", [0.0] * n),
            ("zigzag", [top if i % 2 else 0.0 for i in range(n)]),
            ("random", [rnd.uniform(0.0, top) for _ in range(n)])]


def offsets(kind):
    dy0, dy1 = G.END_DY
    dz0, dz1 = G.END_DZ
    fy = G.fender_dy_max(kind)
    out = [tuple(p) for p in G.PRESETS[kind]] + [(dy0, dz0), (dy1, dz1), (dy0, dz1), (dy1, dz0), (fy, 0), (fy, dz1), (12, 6)]
    seen = []
    for o in out:
        if o not in seen:
            seen.append(o)
    return seen


def row_items(mdl, kind, comps, offs_f, offs_r, d, right, by_bone, hydro=0.0, bogie=False):
    """[(obb, cube, 标签)]：各格静态 + 轮子 + 整排履带板（模型坐标，相对排尾格）。
    bogie：TR-6 F 平衡肘（成组的两格不画扭杆臂，组内车头格画支架 / 两臂 / 弹簧，渲染器同式）。"""
    n = len(comps)
    mz = 1.0 if right else -1.0
    skirt = max(offs_f[0] if n > 1 else 0, offs_r[0] if n > 1 else 0) <= G.fender_dy_max(kind)
    items = []
    for i in range(n):
        front, back = i > 0, i < n - 1
        ctype = G.cell_type(front, back)
        off = offs_f if ctype == G.FRONT_END else offs_r if ctype == G.REAR_END else (0, 0)
        p = G.pose(kind, comps[i], d, right, front, back, off, skirt, hydro)
        mate = G.bogie_mate(i, n) if bogie else -1
        if mate >= 0:
            p = dict(p, road_arm=p["road_arm"][:3] + (False,) + p["road_arm"][4:], road_tbar=p["road_tbar"][:3] + (False,),
                     road_strut=p["road_strut"][:3] + (False,) + p["road_strut"][4:])
            if mate > i:
                p.update(G.bogie_pose(kind, G.lift_px(kind, comps[i], hydro), G.lift_px(kind, comps[mate], hydro), hydro, hydro, right))
        shift = (0.0, 0.0, mz * -16.0 * (n - 1 - i))
        tag = f"c{i}"
        statics = G.static_boxes(kind, G.variant_of(ctype, skirt), not right)
        frames = G.bone_frames(mdl, p)
        for o, c in zip(G.obbs(statics, frames, shift), statics):
            items.append((o, c, tag))
        for bone in ("road", "idler", "sprocket", "road_arm", "road_tbar", "idler_arm", "idler_tbar", "idler_boom") + G.STRUT_BONES + G.BOGIE_BONES:
            if bone not in p or not p[bone][3]:
                continue
            cubes = by_bone[bone]
            for o, c in zip(G.obbs(cubes, frames, shift), cubes):
                items.append((o, c, tag + bone))
    us = [G.lift_px(kind, c, hydro) for c in comps]
    # TR-3 端轮随本格上下（装着挡泥板时顶到挡泥板为止），与渲染器 / 轮子骨骼同一个 end_lift
    lifts = (G.end_lift(kind, offs_f[0], us[0], skirt), G.end_lift(kind, offs_r[0], us[-1], skirt)) if n > 1 else None
    links = G.loop_links(kind, us, offs_f, offs_r, d, lifts=lifts)
    cubes = by_bone["link"]
    for k, lk in enumerate(links):
        frames = G.bone_frames(mdl, {"link": G.link_pose(kind, lk, right)})
        for o, c in zip(G.obbs(cubes, frames), cubes):
            items.append((o, c, f"L{k}"))
    return items, links, skirt


def scan(items, nlinks, worst, name, rots=None):
    """两两分离轴测试（按 z 排序扫窗口剪枝）；同一标签（同一格同一件 / 同一块履带板）不查，履带板之间只查环上相邻两块。"""
    order = sorted(range(len(items)), key=lambda i: items[i][0][1][2])
    rad = [math.sqrt(sum(h * h for h in o[3])) for o, _, _ in items]
    rmax = max(rad) if rad else 0.0
    for a in range(len(order)):
        i = order[a]
        oi, ci, ti = items[i]
        zi = oi[1][2]
        for b in range(a + 1, len(order)):
            j = order[b]
            oj, cj, tj = items[j]
            if oj[1][2] - zi > rad[i] + rmax + TOUCH:
                break
            if ti == tj:
                continue
            if ti[0] == "L" and tj[0] == "L":
                ka, kb = int(ti[1:]), int(tj[1:])
                if min((ka - kb) % nlinks, (kb - ka) % nlinks) != 1:
                    continue
            if ci["bone"] == "root" and cj["bone"] == "root":
                continue
            if math.dist(oi[1], oj[1]) > rad[i] + rad[j] + TOUCH:
                continue
            dep = sat_depth(oi, oj)
            key = frozenset((ci["part"], cj["part"]))
            tol = TOL
            if rots is not None and ti[0] == "L" and tj[0] == "L" and key == frozenset(("link",)):
                ka, kb = int(ti[1:]), int(tj[1:])
                if (kb - ka) % nlinks != 1:
                    ka, kb = kb, ka
                back = math.remainder(rots[kb] - rots[ka], 2 * math.pi)   # 反弯（凹折）：后一块的 rotX 比前一块大
                if back >= BACKBEND_TURN:
                    tol = BACKBEND_TOL
            if dep > tol and key not in G.ALLOWED:
                w = " × ".join(sorted((ci["part"], cj["part"])))
                if dep > worst.get(w, (0, ""))[0]:
                    worst[w] = (dep, name)


def loop_checks(kind, n, of, orr, comps, name, problems):
    us = [G.susp_px(kind, c) for c in comps]
    circles = G.row_circles(kind, us, of, orr)
    lp = G.loop(circles)
    total = lp["len"]
    pts = [G.loop_point(lp, total * t / 600.0) for t in range(600)]
    area = sum(pts[i][1] * pts[(i + 1) % 600][0] - pts[(i + 1) % 600][1] * pts[i][0] for i in range(600)) / 2.0
    if area <= 0:
        problems.append(f"{kind} [{name}]: 环带不是逆时针（面积 {area:.2f}）")
    gaps = [math.dist(pts[i][:2], pts[(i + 1) % 600][:2]) for i in range(600)]
    if max(gaps) > total / 600.0 + 1e-6:
        problems.append(f"{kind} [{name}]: 环带沿弧长跳变 {max(gaps):.4f}")
    # TR-5 画出来的压着履带的圆（诱导轮 / 负重轮 / 主动轮）都在环内；接地圆没有轮子，下段可以从它里面斜着垂过去
    for ci in G.loop_presses(circles):
        z, y, r, role = circles[ci][:4]
        if role == "contact":
            continue   # 端格压地接地圆没画轮子：过棱反弯时履带从它里面斜着搭过去（geometry._round_pegs）
        dmin = min(_seg_dist((y, z), pts[i][:2], pts[(i + 1) % 600][:2]) for i in range(600))
        if dmin < r - 0.02:
            problems.append(f"{kind} [{name}]: {role} 圆伸出环带 {r - dmin:.3f} px")
    count = G.link_count(kind, n, of, orr)
    step = total / count
    if not (0.9 * G.LINK_PITCH <= step <= 1.1 * G.LINK_PITCH):
        problems.append(f"{kind} [{name}]: 节距 {step:.3f}（块数 {count}）")


def _seg_dist(p, a, b):
    ax, ay = b[0] - a[0], b[1] - a[1]
    t = max(0.0, min(1.0, ((p[0] - a[0]) * ax + (p[1] - a[1]) * ay) / max(ax * ax + ay * ay, 1e-12)))
    return math.dist(p, (a[0] + t * ax, a[1] + t * ay))


def check(kind, verbose=False):
    mdl = G.build(kind)
    by_bone = {}
    for c in mdl.cubes:
        by_bone.setdefault(c["bone"], []).append(c)
    problems, worst = [], {}
    offs = offsets(kind)
    pairs = [(o, o) for o in offs] + [(offs[1], offs[0]), (offs[2], offs[0]), (offs[0], offs[2])]
    for n in (1, 2, 3, 4):
        for of, orr in (pairs if n > 1 else [((0, 0), (0, 0))]):
            for pname, comps in comp_patterns(kind, n, hash((kind, n, of, orr)) & 0xffff):
                name = f"n={n} F{of} R{orr} {pname}"
                loop_checks(kind, n, of, orr, comps, name, problems)
                for d in (0.0, 1.3 / 16):
                    for right in ((True, False) if (pname == "static" and of == orr) else (True,)):
                        # TR-3 液气升到最高（轮心再往下 6 / 8 px，扭杆摆臂摆得最斜）只扫静载 / 下垂 / 压到底三种
                        for hydro in ((0.0, G.hydro_max(kind)) if pname in ("static", "droop", "bump") else (0.0,)):
                            items, links, _ = row_items(mdl, kind, comps, of, orr, d, right, by_bone, hydro)
                            rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                            scan(items, len(links), worst, f"{'R' if right else 'L'} {name} d={d * 16:.1f}px h={hydro:.2f}", rots)
    # TR-6 F 平衡肘：4 / 5 格一排（组 (1, 2)；5 格时第 3 格独立）× 端轮偏移 × 减震（含组内一格压到底、一格伸到底 = 满摆角，两个方向）
    # × 液气 × 左右：支架 / 两臂 / 弹簧不穿履带板、负重轮、安装板 / 侧裙，不碰相邻格的扭杆臂
    for n in (4, 5):
        for of, orr in (pairs if n == 4 else pairs[:3]):
            pats = comp_patterns(kind, n, hash((kind, n, of, orr, "bogie")) & 0xffff)
            top = G.KINDS[kind]["travel"]
            pats.append(("zagzig", [0.0 if i % 2 else top for i in range(n)]))
            # TR-6 F R3 平衡肘臂下垂行程：组内两轮都垂到下垂限位（压缩 −bogie_droop）、一轮压到底另一轮垂到底（满摆 + 满下垂，两个方向）
            dr, sc = -G.bogie_droop(kind) / G.PX, G.static_comp(kind)
            inpair = [G.bogie_mate(i, n) >= 0 for i in range(n)]
            pats.append(("pairDroop", [dr if inpair[i] else 0.0 for i in range(n)]))
            pats.append(("swingDroop", [(top if G.bogie_mate(i, n) > i else dr) if inpair[i] else sc for i in range(n)]))
            pats.append(("droopSwing", [(dr if G.bogie_mate(i, n) > i else top) if inpair[i] else sc for i in range(n)]))
            for pname, comps in pats:
                name = f"bogie n={n} F{of} R{orr} {pname}"
                for d in (0.0, 1.3 / 16):
                    for right in ((True, False) if pname in ("static", "zigzag", "swingDroop") else (True,)):
                        for hydro in ((0.0, G.hydro_max(kind)) if pname in ("static", "droop", "bump", "zigzag", "zagzig", "pairDroop", "swingDroop",
                                                                             "droopSwing") else (0.0,)):
                            items, links, _ = row_items(mdl, kind, comps, of, orr, d, right, by_bone, hydro, bogie=True)
                            rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                            scan(items, len(links), worst, f"{'R' if right else 'L'} {name} d={d * 16:.1f}px h={hydro:.2f}", rots)
    # 轮轴插进安装板（各种格、端轮各种偏移）
    for ctype, (front, back) in ((G.MID, (True, True)), (G.FRONT_END, (False, True)), (G.REAR_END, (True, False)), (G.SINGLE, (False, False))):
        for off in offs:
            p = G.pose(kind, G.static_comp(kind), 0.0, True, front, back, off)
            frames = G.bone_frames(mdl, p)
            plate = G.obbs(G.static_boxes(kind, "bare"), frames)[0]
            for bone in ("road", "idler", "sprocket"):
                if not p[bone][3]:
                    continue
                # TR-3 负重轮 / 诱导轮的轮轴插进各自的扭杆摆臂（摆臂随减震摆）；主动轮照旧插进安装板
                arm = G.obbs(by_bone[bone + "_arm"], frames)[0] if bone + "_arm" in by_bone else None
                for o, c in zip(G.obbs(by_bone[bone], frames), by_bone[bone]):
                    if c["part"] != "axle":
                        continue
                    if arm is not None:
                        if sat_depth(o, arm) < -TOUCH:
                            problems.append(f"{kind} [{G.variant_of(ctype)} {off}]: {bone} 轮轴没插进扭杆摆臂")
                        continue
                    # 只查轮心还在安装板范围里的（端轮挪出方块 / 抬到方块上面后挂在玩家搭的车体侧面）
                    inside = abs(o[1][2]) <= 8.0 - 1.0 and 1.0 <= o[1][1] <= 15.0
                    if inside and sat_depth(o, plate) < -TOUCH:
                        problems.append(f"{kind} [{G.variant_of(ctype)} {off}]: {bone} 轮轴没插进安装板")
    for w, (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}: {w} 穿入 {dep:.2f} px（最深在 {name}）")
    # 贴图闪烁：每格的静态元素 + 本格轮子 + （排尾格 / 单独一格）整排履带板
    face_ids = ("east", "west", "up", "down", "south", "north")
    for off in [tuple(G.PRESETS[kind][0]), tuple(G.PRESETS[kind][1])]:
        for right in (True, False):
            for n in (1, 3, 4):
                comps = [G.static_comp(kind)] * n
                # TR-6 F：4 格一排按平衡肘查（组内车头格画支架 / 两臂 / 弹簧）
                items, _, _ = row_items(mdl, kind, comps, off, off, 0.019, right, by_bone, bogie=n == 4)
                ob = [(k,) + tuple(o[1:]) for k, (o, c, t) in enumerate(items)]

                def rendered(k, fi, items=items):
                    c = items[k][1]
                    if c["bone"] == "root":
                        return face_ids[fi] in c["faces"]
                    return c["mats"][face_ids[fi]] != "clear"

                for area, a, fa, b, fb, ctr in find(ob, rendered=rendered):
                    problems.append(f"{kind} [n={n} {off} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                    f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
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
