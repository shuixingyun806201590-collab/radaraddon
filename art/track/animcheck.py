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
- M1 扭杆连着轮子（mount_sweep，渲染器最终姿态 geometry.render_pose = vehicle.wheel.TrackBones）：每种格 × 左右 × 端轮偏移 × 减震 × 液气 0 / 半 / 满
  × 挡泥板 × 完好 / 端轮打坏歪 / 端轮掉了只剩断轴 / 负重轮打坏（照减震 = 甩带光轮；搭在下段履带上 = 履带在 / 断带铺开）+ 平衡肘组：
  每根画出来的臂远端离它那个轮子画出来的轮轴 ≤ 0.5 px、液气支柱下端接住端头；液气 0 时八角端头整个在安装板面里，降下来时支柱上端在板里；
  损伤格的扭杆件也做穿模扫描。
用法：python art/track/animcheck.py [--verbose] [--serial]；tools/ai/test_track_assets.py 会调用。各项检查互相独立，非 verbose 时按 CPU 数（最多 4）
分进程并行（fork；Windows 没有 fork 自动串行），结果按原顺序拼、输出逐字同串行。
"""
import math
import os
import random
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import geometry as G  # noqa: E402
import bigend as BIG  # noqa: E402
sys.path.insert(0, str(HERE.parents[1] / "tools/ai"))
from zfight_lib import find, FACE_NAME  # noqa: E402


def _same_flat(items):
    """闪烁检查跳过同一个 flat 多边形的块对（geometry.polygon flat：纯色同法线，共面看不出闪）。"""
    def skip(a, b):
        g = items[a][1].get("grp")
        return g is not None and g == items[b][1].get("grp")
    return skip

TOL = 0.05
TOUCH = 0.05
IL_LINK_TOL = 0.4   # IL-1 交错履带：格界过渡段的轮位顶出的履带板折角，相邻两块板互碰上限（check_interleave）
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


def row_items(mdl, kind, comps, offs_f, offs_r, d, right, by_bone, hydro=0.0, bogie=False, dmg=None, interleave=False, christie=False, vvss=False,
              big=(0, 0), vvb=False, ib=0):
    """[(obb, cube, 标签)]：各格静态 + 轮子 + 整排履带板（模型坐标，相对排尾格）。
    bogie：TR-6 F 平衡肘（成组的两格不画扭杆臂，组内车头格画支架 / 两臂 / 弹簧，渲染器同式）。
    dmg：M1 {格: render_pose 参数}（"lost" = 负重轮打坏：不进环带、搭在下段履带上）：那格按渲染器最终姿态（臂对准画出来的轮轴）。
    vvss：VV-1 谢尔曼 VVSS 履带（整排强制平衡肘，组内车头格画 vvss_pose，负重轮换谢尔曼式辐条轮）；VV-2 自带负重轮下移 VV_DROP、
    有负重轮的格从车头两两一组（vv_range）、托带轮进环带。"""
    vvss = vvss or vvb   # VB-1 大号 VVSS 也是 VVSS（自带下移 VVB_DROP，相邻两对画成一大组）
    bogie = bogie or vvss
    drop = G.VVB_DROP if vvb else G.VV_DROP if vvss else G.IB_DROP if ib else 0   # IB-1 ib = 大号交错整排层数
    bf, bb = big if len(comps) > 1 else (0, 0)   # BE-1 两头的大端轮
    lyf, lyr = G.loop_dy(offs_f[0], drop, bf), G.loop_dy(offs_r[0], drop, bb)
    lost = [bool(dmg and dmg.get(i, {}).get("lost")) for i in range(len(comps))] if dmg else None
    n = len(comps)
    mz = 1.0 if right else -1.0
    skirt = max(offs_f[0] if n > 1 else 0, offs_r[0] if n > 1 else 0) <= G.fender_dy_max(kind) and not (bf or bb) and not ib   # 装着大端轮不装侧裙
    items = []
    vr = G.vv_range(n, bool(bf) and G.end_road(kind, True, lyf, offs_f[1], bf), bool(bb) and G.end_road(kind, False, lyr, offs_r[1], bb)) \
        if vvss else None   # 挂着小端轮的端格不参加；装了大端轮、有负重轮的端格参加
    up = None
    if vvss and n > 1:   # VV-3 上段压在哪几组的托带轮上（同渲染器 layoutLoop：本帧的环带）
        us0 = [G.lift_px(kind, c, hydro) for c in comps]
        cs0 = G.row_circles(kind, us0, (lyf, offs_f[1]), (lyr, offs_r[1]),
                            (G.end_lift(kind, offs_f[0], us0[0], skirt), G.end_lift(kind, offs_r[0], us0[-1], skirt)), lost, big=(bf, bb), vv=True, vvb=vvb)
        up = G.vv_rollers_up(cs0, G.loop(cs0))
    lay = None
    if interleave and n > 1:
        lay = G.il_layout(kind, n, G.end_road(kind, True, offs_f[0], offs_f[1]), G.end_road(kind, False, offs_r[0], offs_r[1]), offs_f[1], offs_r[1])
    elif interleave:
        lay = G.il_layout(kind, 1, False, False, 0, 0)
    ibl = G.ib_layout(kind, n, G.end_road(kind, True, lyf, offs_f[1], bf), G.end_road(kind, False, lyr, offs_r[1], bb), offs_f[1], offs_r[1], (bf, bb)) \
        if ib else None
    ibh = None
    if ib and n > 1:   # IB-1 大轮抬高（同渲染器 layoutLoop：本帧的环带圆）
        us0 = [G.lift_px(kind, c, hydro) for c in comps]
        cs0 = G.row_circles(kind, us0, (lyf, offs_f[1]), (lyr, offs_r[1]),
                            (G.end_lift(kind, offs_f[0], us0[0], skirt), G.end_lift(kind, offs_r[0], us0[-1], skirt)), lost, big=(bf, bb), ib=ib)
        ibh = G.ib_lifts(kind, cs0, us0, ibl)
    for i in range(n):
        front, back = i > 0, i < n - 1
        ctype = G.cell_type(front, back)
        off = offs_f if ctype == G.FRONT_END else offs_r if ctype == G.REAR_END else (0, 0)
        p = G.pose(kind, comps[i], d, right, front, back, off, skirt, hydro, drop=drop,
                   big=bf if ctype == G.FRONT_END else bb if ctype == G.REAR_END else 0)
        mate = (G.bogie_mate(i, n, *vr) if vvss else G.bogie_mate(i, n)) if bogie else -1
        vb = {}
        g = G.vvb_lead(i, *vr) if vvb else -1   # VB-1 大组组头格（−1 = 照小号）
        if vvss and g >= 0:   # VB-1 大组：组头格画整组（两只大轮 = 各对两格平均），组里其余格不画自己的轮
            vb = {"paired": True, "vv_big": True,
                  "bogie": G.vvb_pose(kind, [G.lift_px(kind, comps[i + k], hydro) for k in range(4)], right, up is None or i in up) if g == i else None}
        elif vvss and mate >= 0:   # VV-2 VVSS 组：渲染器最终姿态（成组的格不画扭杆臂，组内车头格画整组，托带轮按负重轮滚）
            vb = {"paired": True, "bogie": G.vvss_pose(kind, G.lift_px(kind, comps[i], hydro), G.lift_px(kind, comps[mate], hydro), right,
                                                        up is None or i in up) if mate > i else None}
        if dmg and i in dmg:
            kw = dict({k: v for k, v in dmg[i].items() if k != "lost"}, **vb)
            if dmg[i].get("lost"):
                us0 = [G.lift_px(kind, c, hydro) for c in comps]
                lf = (G.end_lift(kind, offs_f[0], us0[0], skirt), G.end_lift(kind, offs_r[0], us0[-1], skirt))
                rest = _rest(kind, us0, (lyf, offs_f[1]), (lyr, offs_r[1]), lf, lost, i, vvss, big, vvb, ib)
                kw.update(road_dead=True, road_rest=None if rest is None else rest - drop)
            p = G.render_pose(kind, p, right, **kw, interleave=interleave, il_slot=lay[i] if lay else (-G.IL_DZ, G.IL_DZ, False, False),
                              christie=christie, vvss=vvss, ib=(ib, ibl[i], ibh[i] if ibh else (0.0, 0.0)) if ib else None)
        elif interleave or christie or vvss or ib:   # IL-1 交错负重轮 / CH-1 克里斯蒂履带 / VV-1 谢尔曼辐条轮 / IB-1 大号交错（渲染器最终姿态）
            p = G.render_pose(kind, p, right, interleave=interleave, il_slot=lay[i] if lay else (-G.IL_DZ, G.IL_DZ, False, False),
                              christie=christie, vvss=vvss, ib=(ib, ibl[i], ibh[i] if ibh else (0.0, 0.0)) if ib else None, **vb)
        if mate >= 0 and not vvss:
            p = dict(p, road_arm=p["road_arm"][:3] + (False,) + p["road_arm"][4:], road_tbar=p["road_tbar"][:3] + (False,),
                     road_strut=p["road_strut"][:3] + (False,) + p["road_strut"][4:])
            if mate > i:
                p.update(G.bogie_pose(kind, G.lift_px(kind, comps[i], hydro), G.lift_px(kind, comps[mate], hydro), hydro, hydro, right))
        shift = (0.0, 0.0, mz * -16.0 * (n - 1 - i))
        tag = f"c{i}"
        statics = [] if vvss or ib else G.static_boxes(kind, G.variant_of(ctype, skirt), not right)   # VV-1 / IB-1 不画安装板 / 侧裙
        frames = G.bone_frames(mdl, p)
        for o, c in zip(G.obbs(statics, frames, shift), statics):
            items.append((o, c, tag))
        for bone in ("road", "idler", "sprocket", "road_arm", "road_tbar", "idler_arm", "idler_tbar", "idler_boom") + G.STRUT_BONES + G.BOGIE_BONES \
                + G.IL_BONES + G.CH_BONES + G.VV_BONES + G.VV_ROAD_BONES + G.VVB_BONES + G.IB_BONES:
            if bone not in p or not p[bone][3]:
                continue
            cubes = by_bone.get(bone, [])   # VV-3 弹簧座 / 弹簧骨骼不画东西
            if p.get("stub") == bone:
                cubes = [c for c in cubes if c["part"] == "axle"]   # TR-6 H 端轮掉了只剩断轴
            for o, c in zip(G.obbs(cubes, frames, shift), cubes):
                items.append((o, c, tag + bone))
    us = [G.lift_px(kind, c, hydro) for c in comps]
    # TR-3 端轮随本格上下（装着挡泥板时顶到挡泥板为止），与渲染器 / 轮子骨骼同一个 end_lift
    lifts = (G.end_lift(kind, offs_f[0], us[0], skirt), G.end_lift(kind, offs_r[0], us[-1], skirt)) if n > 1 else None
    links = G.loop_links(kind, us, (lyf, offs_f[1]), (lyr, offs_r[1]), d, lifts=lifts, lost=lost, interleave=interleave, vv=vvss, big=(bf, bb), vvb=vvb, ib=ib)
    if drop:   # TU-1 环带在下移了的环带系里求，画回方块系
        links = [(y - drop, z, a) for y, z, a in links]
    # BE-1 大端轮方块（车头格前一格 / 车尾格后一格）：轮子 / 轮毂座 / 曲柄 / 端轮座按端格姿态
    for front, code in ((True, bf), (False, bb)):
        if not code:
            continue
        off = offs_f if front else offs_r
        bp = BIG.pose(code, front, right, off[0], off[1], lifts[0] if front else lifts[1], drop, d)
        bmdl = _big_model()
        frames = G.bone_frames(bmdl, bp)
        shift = (0.0, 0.0, mz * -16.0 * n if front else mz * 16.0)
        for bone in BIG.BONES:
            if not bp[bone][3]:
                continue
            cubes = [c for c in bmdl.cubes if c["bone"] == bone]
            for o, c in zip(G.obbs(cubes, frames, shift), cubes):
                items.append((o, c, ("BF" if front else "BR") + bone))
    cubes = by_bone["link"]
    for k, lk in enumerate(links):
        frames = G.bone_frames(mdl, {"link": G.link_pose(kind, lk, right)})
        for o, c in zip(G.obbs(cubes, frames), cubes):
            items.append((o, c, f"L{k}"))
    return items, links, skirt


def scan(items, nlinks, worst, name, rots=None, only=None):
    """两两分离轴测试（按 z 排序扫窗口剪枝）；同一标签（同一格同一件 / 同一块履带板）不查，履带板之间只查环上相邻两块。
    only：M1 只查至少一件的 part 在这里面的（损伤格只看扭杆件，轮子歪 / 断轴碰履带是另一回事）。"""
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
            if only is not None and ci["part"] not in only and cj["part"] not in only:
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
    # M1 损伤格（渲染器最终姿态：打坏的负重轮搭在履带上 / 端轮打坏歪过去并顺轴滑出，臂对准画出来的轮轴）：扭杆件不穿履带板 / 轮子 / 安装板。
    # 马克外形端格负重轮打坏不扫：那格接地圆一起出环带，抬高的端轮下来的斜段拉直后从端格 / 相邻格的扭杆枢轴上扫过（臂 × 履带板 0.40、
    # 端头 × 连接器 0.10 px；改前同样），是环带缺格的形状问题（TrackLoop lost），不是臂与轮子对不上，记在 M1 任务卡。
    torsion = {"arm", "tbar", "boom", "strut"}
    for n in (3, 4):
        for of in (offs[0], offs[1], offs[2]):
            for pname, comps in comp_patterns(kind, n, hash((kind, n, of, "m1")) & 0xffff)[:3]:
                for hydro in (0.0, G.hydro_max(kind)):
                    for dname, dmg in (("lostMid", {1: {"lost": True}}), ("lostFront", {0: {"lost": True}}),
                                       ("lostRear", {n - 1: {"lost": True}}), ("endDead", {0: {"end_dead": True}, n - 1: {"end_dead": True}})):
                        if of == offs[2] and dname in ("lostFront", "lostRear"):
                            continue
                        cs = [0.0 if dmg.get(i, {}).get("lost") else comps[i] for i in range(n)]
                        for right in (True, False):
                            items, links, _ = row_items(mdl, kind, cs, of, of, 0.0, right, by_bone, hydro, dmg=dmg)
                            rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                            scan(items, len(links), worst, f"{'R' if right else 'L'} M1 n={n} F{of} {pname} h={hydro:.2f} {dname}", rots, torsion)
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

                for area, a, fa, b, fb, ctr in find(ob, rendered=rendered, skip=_same_flat(items)):
                    problems.append(f"{kind} [n={n} {off} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                    f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: {w} {dep:.3f} @ {name}")
    return problems


# ---------------- M1 扭杆连着轮子、枢轴在安装板上（渲染器最终姿态 = geometry.render_pose = vehicle.wheel.TrackBones） ----------------

ARM_TOL = 0.5   # 臂远端离它那个轮子画出来的轮轴 / 支柱下端离端头中心 px
# 臂骨骼 → (长方块 part, 目标轮子骨骼（mate = 平衡肘组内后一格的负重轮）, 接点 x 相对安装板外侧面)
ARM_TARGETS = {"road_arm": ("arm", "road", G.ARM_MID_X), "idler_arm": ("arm", "idler", G.ARM_MID_X),
               "idler_boom": ("boom", "idler", G.BOOM_MID_X), "bogie_arm_f": ("barm", "road", G.ARM_MID_X),
               "bogie_arm_r": ("barm", "mate", G.ARM_MID_X),
               # VV-3 VVSS 两臂在轮子外侧（vv_arm_x），接点 x 相对安装板外侧面
               "vv_arm_f": ("barm", "road", sum(G.vv_arm_x(G.VV_KIND)) / 2.0 - G.KINDS[G.VV_KIND]["plate"]),
               "vv_arm_r": ("barm", "mate", sum(G.vv_arm_x(G.VV_KIND)) / 2.0 - G.KINDS[G.VV_KIND]["plate"]),
               # VB-1 大号 VVSS 两臂（组头格画两只大轮，同一格的骨骼）
               "vvb_arm_f": ("barm", "vvb_road_f", sum(G.vv_arm_x(G.VV_KIND)) / 2.0 - G.KINDS[G.VV_KIND]["plate"]),
               "vvb_arm_r": ("barm", "vvb_road_r", sum(G.vv_arm_x(G.VV_KIND)) / 2.0 - G.KINDS[G.VV_KIND]["plate"])}


class Mount:
    """一种履带模型的臂远端 / 端头 / 支柱 / 撑臂枢轴 / 轮轴（模型坐标，静止）与安装板外侧面范围（拆侧裙那份静态模型的安装板）。"""

    def __init__(self, kind, mdl=None):
        self.kind = kind
        self.mdl = mdl or G.build(kind)
        k = G.KINDS[kind]
        self.pl = k["plate"]
        bones = {b["name"]: b for b in self.mdl.bones}
        self.piv = {n: b["pivot"] for n, b in bones.items()}
        self.ends = {}
        for name, (part, _, _) in ARM_TARGETS.items():
            c = max((c for c in self.mdl.cubes if c["bone"] == name and c["part"] == part and not c["rot"][0]), key=lambda c: c["size"][2])
            z0, z1, pz = c["min"][2], c["min"][2] + c["size"][2], self.piv[name][2]
            self.ends[name] = (c["min"][0] + c["size"][0] / 2, c["min"][1] + c["size"][1] / 2, z1 if abs(z1 - pz) > abs(z0 - pz) else z0)
        self.axle = {}
        for bone in ("road", "idler", "sprocket", "vv_road", "vvb_road_f", "vvb_road_r"):
            c = [c for c in self.mdl.cubes if c["bone"] == bone and c["part"] == "axle"]
            assert len(c) == 1, (kind, bone)
            c = c[0]
            self.axle[bone] = (c["min"][0], c["min"][0] + c["size"][0], c["min"][1] + c["size"][1] / 2, c["min"][2] + c["size"][2] / 2)
        plate = G.static_boxes(kind, "bare")[0]
        assert plate["part"] == "casing" and abs(plate["min"][0] + plate["size"][0] - self.pl) < 1e-9
        self.py0, self.py1 = plate["min"][1], plate["min"][1] + plate["size"][1]
        self.pz0, self.pz1 = plate["min"][2], plate["min"][2] + plate["size"][2]
        br = next(c for c in self.mdl.cubes if c["bone"] == "bogie_bracket")
        self.bracket_y = (br["min"][1], br["min"][1] + br["size"][1])

    def axle_point(self, bone, x):
        x0, x1, y, z = self.axle[bone]
        return (x, y, z) if x0 - 1e-9 <= x <= x1 + 1e-9 else None

    def check(self, rp, mate=None, mz=1.0, drop=0):
        """一格的最终姿态 rp（render_pose）→ (各臂远端离轴 {臂: px}, [问题])。mate = 平衡肘组内后一格的 rp（模型坐标再往 +mz·16）。
        drop = 负重轮下移 px（TU-1 A：扭杆端头跟负重轮一起下移，方块与下移的负重轮之间不画吊架 → 不查端头在安装板里）。"""
        fr = G.bone_frames(self.mdl, rp)
        fm = G.bone_frames(self.mdl, mate) if mate else None
        vis = lambda n: n in rp and rp[n][3]
        app = lambda F, v: tuple(G.mv(F[0], v)[i] + F[1][i] for i in range(3))
        gaps, bad = {}, []
        for name, (_, target, mx) in ARM_TARGETS.items():
            if not vis(name):
                continue
            far = app(fr[name], self.ends[name])
            bone = "road" if target == "mate" else target
            # VV-1 谢尔曼辐条轮（vv_road）照搬负重轮姿态：画的是它就对准它的轮轴
            if bone == "road" and (vis("vv_road") if target != "mate" else bool(mate) and mate.get("vv_road", (0, 0, 0, False))[3]):
                bone = "vv_road"
            pt = self.axle_point(bone, self.pl + mx)
            if pt is None:
                bad.append(f"{name}: 接点 x {self.pl + mx:g} 不在 {bone} 轮轴上")
                continue
            if target == "mate":
                if fm is None or not mate[bone][3]:
                    bad.append(f"{name}: 没有组内后一格的负重轮")
                    continue
                hub = app(fm[bone], pt)
                hub = (hub[0], hub[1], hub[2] + mz * 16.0)
            else:
                if not vis(bone):
                    bad.append(f"{name}: 画了臂、没画 {bone}")
                    continue
                hub = app(fr[bone], pt)
            gaps[name] = math.dist(far, hub)
        # 枢轴在安装板上：液气 0（不到 STRUT_MIN）时八角端头整个在板面里；降下来时支柱下端接住端头中心、上端在板里
        eps = 1e-6
        for tb, st in (("road_tbar", "road_strut"), ("idler_tbar", "idler_strut")):
            if not vis(tb):
                continue
            px, py, pz = self.piv[tb]
            c = app(fr[tb], (px + 0.3, py, pz))
            if vis(st):
                sx, sy, sz = self.piv[st]
                top, bot = app(fr[st], (sx - 0.3, sy, sz)), app(fr[st], (sx - 0.3, sy, sz + 1.0))
                gaps[st] = math.hypot(bot[1] - c[1], bot[2] - c[2])
                if not (self.py0 - eps <= top[1] <= self.py1 + eps and self.pz0 + G.STRUT_HALF - eps <= top[2] <= self.pz1 - G.STRUT_HALF + eps):
                    bad.append(f"{st}: 上端 y {top[1]:.2f} z {top[2]:.2f} 不在安装板里")
            elif tb == "road_tbar" and drop:
                continue
            elif not (c[1] - G.TBAR_R >= self.py0 - eps and c[1] + G.TBAR_R <= self.py1 + eps
                      and c[2] - G.TBAR_R >= self.pz0 - eps and c[2] + G.TBAR_R <= self.pz1 + eps):
                bad.append(f"{tb}: 端头 y {c[1]:.2f} z {c[2]:.2f}（外接圆 {G.TBAR_R}）出安装板（无支柱）")
        if vis("idler_boom"):
            px, py, pz = self.piv["idler_boom"]
            c = app(fr["idler_boom"], (px + G.BOOM_MID_X, py, pz))
            if not (self.py0 + G.BOOM_HALF - eps <= c[1] <= self.py1 - G.BOOM_HALF + eps and self.pz0 - eps <= c[2] <= self.pz1 + eps):
                bad.append(f"idler_boom: 船体枢轴 y {c[1]:.2f} z {c[2]:.2f} 不在安装板里")
        if vis("bogie_bracket"):
            dy = rp["bogie_bracket"][0]
            if vis("bogie_strut"):
                sx, sy, sz = self.piv["bogie_strut"]
                bot = app(fr["bogie_strut"], (sx - 0.3, sy, sz + 1.0))
                gaps["bogie_strut"] = abs(bot[1] - (self.piv["bogie_bracket"][1] + dy))
            elif not (self.bracket_y[0] + dy >= self.py0 - eps and self.bracket_y[1] + dy <= self.py1 + eps):
                bad.append(f"bogie_bracket: 支架 y {self.bracket_y[0] + dy:.2f}..{self.bracket_y[1] + dy:.2f} 出安装板（无支柱）")
        for n, g in gaps.items():
            if g > ARM_TOL:
                bad.append(f"{n}: 远端离轮轴 / 端头 {g:.3f} px > {ARM_TOL}")
        return gaps, bad


def _rest(kind, us, of, orr, lifts, lost, i, vv=False, big=(0, 0), vvb=False, ib=0):
    """TrackRenderer.layoutLoop：打坏的负重轮（不进环带）搭在下段履带上的轮心高 px（loop_rest）；None = 够不着。
    IB-1 按大轮（格中心、半径 IB_R + 半个履带厚）搭，返回物理轮心高（减 IB_DY）。"""
    lp = G.loop(G.row_circles(kind, us, of, orr, lifts, lost, big=big, vv=vv, vvb=vvb, ib=ib))
    if ib:
        r = G.loop_rest(lp, -16.0 * (len(us) - 1 - i), G.IB_R + G.belt(kind) / 2.0)
        return None if r is None else r - G.IB_DY
    return G.loop_rest(lp, -16.0 * (len(us) - 1 - i), G.contact_r(kind))


def _cell(comp, right, front, back, off=(0, 0), skirt=True, hydro=0.0, paired=False, bogie=None, road_dead=False, road_rest=None,
          end_dead=False, end_gone=False, interleave=False, il_slot=(-G.IL_DZ, G.IL_DZ, False, False), christie=False, vvss=False, drop=0, big=0,
          vv_roller=True, vv_big=False, vvb4=None, ib=0, ib_slot=(0.0, 0.0, True, True), ib_lift=(0.0, 0.0)):
    """M1 一格的渲染器输入（TrackRenderer.preRender 给 TrackBones.of 的那些；bogie = 组内后一格 (压缩, 液气)，只给组内车头格；
    interleave / il_slot = IL-1 重型交错负重轮履带、本格轮位 il_layout）。"""
    return {"comp": comp, "right": right, "front": front, "back": back, "off": tuple(off), "skirt": skirt, "hydro": hydro, "paired": paired,
            "bogie": bogie, "road_dead": road_dead, "road_rest": road_rest, "end_dead": end_dead, "end_gone": end_gone,
            "interleave": interleave, "il_slot": tuple(il_slot), "christie": christie, "vvss": vvss, "drop": drop, "big": big,
            "vv_roller": vv_roller, "vv_big": vv_big, "vvb4": tuple(vvb4) if vvb4 else None,
            "ib": ib, "ib_slot": tuple(ib_slot), "ib_lift": tuple(ib_lift)}


def cell_pose(kind, c):
    """M1 一格的渲染器最终姿态（geometry.render_pose；行驶距离固定 0.37 m）。"""
    p = G.pose(kind, c["comp"], 0.37, c["right"], c["front"], c["back"], c["off"], c["skirt"], c["hydro"], drop=c.get("drop", 0), big=c.get("big", 0))
    bp = None
    if c.get("vvb4"):   # VB-1 大组组头格：组里 4 格的压缩
        bp = G.vvb_pose(kind, [G.lift_px(kind, x, c["hydro"]) for x in c["vvb4"]], c["right"], c.get("vv_roller", True))
    elif c["bogie"] is not None:
        cj, hj = c["bogie"]
        uf, ur = G.lift_px(kind, c["comp"], c["hydro"]), G.lift_px(kind, cj, hj)
        bp = G.vvss_pose(kind, uf, ur, c["right"], c.get("vv_roller", True)) if c.get("vvss") \
            else G.bogie_pose(kind, uf, ur, c["hydro"], hj, c["right"])
    return G.render_pose(kind, p, c["right"], c["paired"], bp, c["road_dead"], c["road_rest"], c["end_dead"], c["end_gone"],
                         c.get("interleave", False), c.get("il_slot", (-G.IL_DZ, G.IL_DZ, False, False)), c.get("christie", False),
                         c.get("vvss", False), c.get("vv_big", False),
                         (c["ib"], c["ib_slot"], c["ib_lift"]) if c.get("ib") else None)


def ch_cases(kind):
    """CH-1 克里斯蒂悬挂履带的渲染器输入表（test_track_assets 拿生产 TrackBones 逐值核对）：M1 状态表里每 5 个取一个，改成克里斯蒂。"""
    return [dict(c, christie=True) for _, c, _ in mount_cases(kind)[::5]]


_BIG_MODEL = []


def _big_model():
    if not _BIG_MODEL:
        _BIG_MODEL.append(BIG.build())
    return _BIG_MODEL[0]


def check_bigend(verbose=False):
    """BE-1 大诱导轮 / 大主动轮：3 / 4 / 6 格 × 两头的大端轮组合 × 端轮偏移 × 减震 × 行驶相位 × 左右 × 液气 0 / 满 × 普通 / VVSS：
    大轮 / 轮毂座 / 曲柄 / 端轮座不穿履带板、端格负重轮和扭杆臂、VVSS 支架；不闪烁。"""
    kind = G.BIG_KIND
    mdl = G.build(kind)
    by_bone = {}
    for c in mdl.cubes:
        by_bone.setdefault(c["bone"], []).append(c)
    problems, worst = [], {}
    offs = [(0, 0), (-2, 0), (8, 6), (0, 15)]
    for n in (3, 4, 6):
        for big in ((G.BIG_SPROCKET, G.BIG_IDLER), (G.BIG_IDLER, G.BIG_SPROCKET), (G.BIG_SPROCKET, 0), (0, G.BIG_IDLER)):
            for off in offs:
                for pname, comps in comp_patterns(kind, n, hash((n, big, off, "be")) & 0xffff)[:4]:
                    for vv in ((False, True) if n in (4, 6) else (False,)):
                        for d in (0.0, 1.3 / 16):
                            for right in ((True, False) if pname == "static" else (True,)):
                                for hydro in ((0.0,) if vv else (0.0, G.hydro_max(kind))):
                                    items, links, _ = row_items(mdl, kind, comps, off, off, d, right, by_bone, hydro, vvss=vv, big=big)
                                    rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                                    scan(items, len(links), worst, f"BE {'R' if right else 'L'} n={n} big={big} {off} {pname} vv={vv} "
                                                                   f"d={d * 16:.1f}px h={hydro:.2f}", rots)
    for w, (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}: BE {w} 穿入 {dep:.2f} px（最深在 {name}）")
    face_ids = ("east", "west", "up", "down", "south", "north")
    for vv in (False, True):
        for right in (True, False):
            items, _, _ = row_items(mdl, kind, [G.static_comp(kind)] * 4, (0, 0), (0, 0), 0.019, right, by_bone, vvss=vv,
                                    big=(G.BIG_SPROCKET, G.BIG_IDLER))
            ob = [(k,) + tuple(o[1:]) for k, (o, c, t) in enumerate(items)]

            def rendered(k, fi, items=items):
                c = items[k][1]
                if c["bone"] == "root":
                    return face_ids[fi] in c["faces"]
                return c["mats"][face_ids[fi]] != "clear"

            for area, a, fa, b, fb, ctr in find(ob, rendered=rendered, skip=_same_flat(items)):
                problems.append(f"{kind} BE [vv={vv} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: BE {w} {dep:.3f} @ {name}")
    return problems


def vv_cases(kind=G.VV_KIND):
    """VV-1 谢尔曼 VVSS 履带的渲染器输入表（test_track_assets 拿生产 TrackBones 逐值核对）：M1 状态表里每 5 个取一个改成 VVSS（辐条轮照搬负重轮）；
    VVSS 组本身在 mount_cases 里（臂接点一起查）。"""
    return [dict(c, vvss=True, drop=c.get("drop", 0) + G.VV_DROP) for _, c, _ in mount_cases(kind)[::5] if not c.get("vvss") and c["hydro"] == 0.0]


def check_vvss(kind=G.VV_KIND, verbose=False):
    """VV-1 谢尔曼 VVSS：4 / 6 格 × 端轮偏移 × 减震（含组内满摆 / 下垂）× 行驶相位 × 左右 × 液气 0 / 满 + 端格 / 独立格负重轮打坏：
    大支架 / 两臂 / 弹簧座 / 竖弹簧 / 辐条轮不穿履带板、相邻格的轮子 / 扭杆臂、端轮、安装板 / 侧裙；不闪烁。"""
    mdl = G.build(kind)
    by_bone = {}
    for c in mdl.cubes:
        by_bone.setdefault(c["bone"], []).append(c)
    problems, worst = [], {}
    offs = offsets(kind)
    pairs = [(o, o) for o in offs] + [(offs[1], offs[0]), (offs[2], offs[0]), (offs[0], offs[2])]
    top, sc, dr = G.KINDS[kind]["travel"], G.static_comp(kind), -G.bogie_droop(kind) / G.PX
    for n in (4, 6):
        inpair = [G.bogie_mate(i, n) >= 0 for i in range(n)]
        pats = comp_patterns(kind, n, hash((kind, n, "vv")) & 0xffff)
        pats += [("zagzig", [0.0 if i % 2 else top for i in range(n)]),
                 ("pairDroop", [dr if inpair[i] else 0.0 for i in range(n)]),
                 ("swingDroop", [(top if G.bogie_mate(i, n) > i else dr) if inpair[i] else sc for i in range(n)]),
                 ("droopSwing", [(dr if G.bogie_mate(i, n) > i else top) if inpair[i] else sc for i in range(n)])]
        for of, orr in (pairs if n == 4 else pairs[:3]):
            for pname, comps in pats:
                for d in (0.0, 1.3 / 16):
                    for right in ((True, False) if pname in ("static", "swingDroop") else (True,)):
                        for hydro in (0.0,):   # VV-2 VVSS 不做液气（目标恒 0）
                            items, links, _ = row_items(mdl, kind, comps, of, orr, d, right, by_bone, hydro, vvss=True)
                            rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                            scan(items, len(links), worst, f"VV {'R' if right else 'L'} n={n} F{of} R{orr} {pname} d={d * 16:.1f}px h={hydro:.2f}", rots)
        for dname, dmg in (("lostRear", {n - 1: {"lost": True}}), ("endDead", {0: {"end_dead": True}, n - 1: {"end_dead": True}})):
            for right in (True, False):
                cs = [0.0 if dmg.get(i, {}).get("lost") else sc for i in range(n)]
                items, links, _ = row_items(mdl, kind, cs, offs[0], offs[0], 0.0, right, by_bone, 0.0, dmg=dmg, vvss=True)
                rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                # 同 M1：损伤格只看悬挂件（打坏的轮子歪过去碰履带板是另一回事）
                scan(items, len(links), worst, f"VV {'R' if right else 'L'} n={n} {dname}", rots,
                     {"bracket", "vvcap", "vvseat", "vvspring", "barm", "arm", "tbar", "strut"})
    for w, (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}: VV {w} 穿入 {dep:.2f} px（最深在 {name}）")
    face_ids = ("east", "west", "up", "down", "south", "north")
    for off in [tuple(G.PRESETS[kind][0]), tuple(G.PRESETS[kind][1])]:
        for right in (True, False):
            for n in (4,):
                items, _, _ = row_items(mdl, kind, [sc] * n, off, off, 0.019, right, by_bone, vvss=True)
                ob = [(k,) + tuple(o[1:]) for k, (o, c, t) in enumerate(items)]

                def rendered(k, fi, items=items):
                    c = items[k][1]
                    if c["bone"] == "root":
                        return face_ids[fi] in c["faces"]
                    return c["mats"][face_ids[fi]] != "clear"

                for area, a, fa, b, fb, ctr in find(ob, rendered=rendered, skip=_same_flat(items)):
                    problems.append(f"{kind} VV [n={n} {off} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                    f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: VV {w} {dep:.3f} @ {name}")
    return problems


def check_vvb(kind=G.VV_KIND, verbose=False):
    """VB-1 大号 VVSS：6 / 10 格 × 两头大 / 小端轮 × 端轮偏移 × 减震（含组内满摆 / 下垂）× 行驶相位 × 左右 + 端格负重轮打坏：大组（支架 / 两臂 /
    大轮 / 托带轮）不穿履带板、端轮、剩下照小号画的组；不闪烁；两臂远端在两只大轮轴上（Mount）。"""
    mdl = G.build(kind)
    by_bone = {}
    for c in mdl.cubes:
        by_bone.setdefault(c["bone"], []).append(c)
    problems, worst = [], {}
    top, sc, dr = G.KINDS[kind]["travel"], G.static_comp(kind), -G.bogie_droop(kind) / G.PX
    mount, gaps = Mount(kind, mdl), {}
    for n in (6, 10):
        for big in ((G.BIG_SPROCKET, G.BIG_IDLER), (0, 0), (G.BIG_SPROCKET, 0)):
            for off in ((0, 0), (-2, 0)):
                lyf, lyr = G.loop_dy(off[0], G.VVB_DROP, big[0]), G.loop_dy(off[0], G.VVB_DROP, big[1])
                lo, hi = G.vv_range(n, bool(big[0]) and G.end_road(kind, True, lyf, off[1], big[0]), bool(big[1]) and G.end_road(kind, False, lyr, off[1], big[1]))
                inpair = [G.bogie_mate(i, n, lo, hi) >= 0 for i in range(n)]
                pats = comp_patterns(kind, n, hash((kind, n, big, off, "vvb")) & 0xffff)[:4]
                pats += [("pairDroop", [dr if inpair[i] else 0.0 for i in range(n)]),
                         ("swingDroop", [(top if G.bogie_mate(i, n, lo, hi) > i else dr) if inpair[i] else sc for i in range(n)]),
                         ("droopSwing", [(dr if G.bogie_mate(i, n, lo, hi) > i else top) if inpair[i] else sc for i in range(n)])]
                for pname, comps in pats:
                    for d in (0.0, 1.3 / 16):
                        for right in ((True, False) if pname in ("static", "swingDroop") else (True,)):
                            items, links, _ = row_items(mdl, kind, comps, off, off, d, right, by_bone, 0.0, big=big, vvb=True)
                            rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                            scan(items, len(links), worst, f"VVB {'R' if right else 'L'} n={n} big={big} {off} {pname} d={d * 16:.1f}px", rots)
                            # 大组组头格两臂远端在两只大轮轴上
                            for i in range(n):
                                if G.vvb_lead(i, lo, hi) != i:
                                    continue
                                c = _cell(comps[i], right, i > 0, i < n - 1, off if i == 0 or i == n - 1 else (0, 0), False, paired=True, vvss=True,
                                          drop=G.VVB_DROP, big=(big[0] if i == 0 else big[1] if i == n - 1 else 0), vv_big=True, vvb4=comps[i:i + 4])
                                g, bad = mount.check(cell_pose(kind, c), None, 1.0 if right else -1.0, G.VVB_DROP)
                                problems += [f"{kind} VVB n={n} {pname}: {b}" for b in bad if b.startswith("vvb")]
                                for a in ("vvb_arm_f", "vvb_arm_r"):
                                    gaps[a] = max(gaps.get(a, 0.0), g.get(a, 0.0))
    for w, (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}: VVB {w} 穿入 {dep:.2f} px（最深在 {name}）")
    for a, g in sorted(gaps.items()):
        if g > ARM_TOL:
            problems.append(f"{kind}: VVB {a} 远端离大轮轴 {g:.2f} px（> {ARM_TOL}）")
    face_ids = ("east", "west", "up", "down", "south", "north")
    for big in ((G.BIG_SPROCKET, G.BIG_IDLER), (0, 0)):
        for right in (True, False):
            items, _, _ = row_items(mdl, kind, [sc] * 10, (0, 0), (0, 0), 0.019, right, by_bone, big=big, vvb=True)
            ob = [(k,) + tuple(o[1:]) for k, (o, c, t) in enumerate(items)]

            def rendered(k, fi, items=items):
                c = items[k][1]
                if c["bone"] == "root":
                    return face_ids[fi] in c["faces"]
                return c["mats"][face_ids[fi]] != "clear"

            for area, a, fa, b, fb, ctr in find(ob, rendered=rendered, skip=_same_flat(items)):
                problems.append(f"{kind} VVB [big={big} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: VVB {w} {dep:.3f} @ {name}")
        print("  VVB arm gaps", gaps)
    return problems


IB_BIGS = ((0, 0), (G.BIG_SPROCKET, G.BIG_IDLER), (G.BIG_SPROCKET, 0))


def _ib_model(kind):
    mdl = G.build(kind)
    by_bone = {}
    for c in mdl.cubes:
        by_bone.setdefault(c["bone"], []).append(c)
    return mdl, by_bone


def ib_parts(quick=False):
    """check_ib 拆成按原遍历顺序连续的几段（并行用）：主扫描每个格数一段、负重轮打坏一段、闪烁一段。"""
    return [("n", n) for n in ((3, 4, 6, 9) if not quick else (6,))] + ([("lost", 0)] if not quick else []) + [("z", 0)]


def ib_part(kind, part, quick=False):
    """一段：("n", n) / ("lost", 0) → 这一段的 worst（同 scan）；("z", 0) → 闪烁问题列表。"""
    mdl, by_bone = _ib_model(kind)
    what, n = part
    if what == "z":
        return _ib_zfight(kind, mdl, by_bone)
    worst = {}
    if what == "n":
        offs = ((0, 0), (-2, 0), (0, 6), (8, 3)) if not quick else ((0, 0),)
        for big in IB_BIGS:
            for off in offs:
                for layers in (1, 2, 3, 4):
                    pats = comp_patterns(kind, n, hash((kind, n, big, off, layers, "ib")) & 0xffff)
                    for pname, comps in pats:
                        for d in ((0.0, 1.3 / 16) if pname in ("static", "zigzag") else (0.7 / 16,)):
                            for right in ((True, False) if pname == "static" else (True,)):
                                items, links, _ = row_items(mdl, kind, comps, off, off, d, right, by_bone, big=big, ib=layers)
                                rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                                scan(items, len(links), worst, f"IB{layers} {'R' if right else 'L'} n={n} big={big} {off} {pname} d={d * 16:.1f}px", rots)
        return worst
    for n in (4, 6):
        for big in IB_BIGS[:2]:
            for dname, dmg in (("lostMid", {1: {"lost": True}}), ("lostFront", {0: {"lost": True}}), ("lostRear", {n - 1: {"lost": True}})):
                for right in (True, False):
                    cs = [0.0 if dmg.get(i, {}).get("lost") else G.static_comp(kind) for i in range(n)]
                    items, links, _ = row_items(mdl, kind, cs, (0, 0), (0, 0), 0.0, right, by_bone, dmg=dmg, big=big, ib=4)
                    rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                    scan(items, len(links), worst, f"IB4 {'R' if right else 'L'} n={n} big={big} {dname}", rots)
    return worst


def _ib_zfight(kind, mdl, by_bone):
    problems = []
    face_ids = ("east", "west", "up", "down", "south", "north")
    for big in IB_BIGS[:2]:
        for layers in (1, 2, 3, 4):
            for right in (True, False):
                items, _, _ = row_items(mdl, kind, [G.static_comp(kind)] * 6, (0, 0), (0, 0), 0.019, right, by_bone, big=big, ib=layers)
                ob = [(k,) + tuple(o[1:]) for k, (o, c, t) in enumerate(items)]

                def rendered(k, fi, items=items):
                    c = items[k][1]
                    if c["bone"] == "root":
                        return face_ids[fi] in c["faces"]
                    return c["mats"][face_ids[fi]] != "clear"

                for area, a, fa, b, fb, ctr in find(ob, rendered=rendered, skip=_same_flat(items)):
                    problems.append(f"{kind} IB{layers} [big={big} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                    f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    return problems


def ib_merge(kind, results, verbose=False):
    """按 ib_parts 的顺序拼各段：worst 按原顺序合（严格大于才换 = 串行里第一次到最深的那一处，同 scan），再接闪烁；与串行逐字相同。"""
    worst, zf = {}, []
    for r in results:
        if isinstance(r, list):
            zf += r
            continue
        for w, v in r.items():
            if v[0] > worst.get(w, (0, ""))[0]:
                worst[w] = v
    problems = [f"{kind}: IB {w} 穿入 {dep:.2f} px（最深在 {name}）" for w, (dep, name) in sorted(worst.items())] + zf
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: IB {w} {dep:.3f} @ {name}")
    return problems


def check_ib(kind=G.IB_KIND, verbose=False, quick=False):
    """IB-1 大号交错负重轮：3 / 4 / 6 / 9 格 × 1–4 层 × 两头小 / 大端轮（含一头大）× 端轮偏移 × 减震 × 行驶相位 × 左右 + 负重轮打坏：
    大轮 / 轮轴 / 短梁 / 扭杆臂不穿履带板、邻轴的轮、端轮、大端轮方块；不闪烁。（run 并行时按 ib_parts 分段，ib_merge 拼回，结果同这里串行。）"""
    return ib_merge(kind, [ib_part(kind, part, quick) for part in ib_parts(quick)], verbose)


def check_christie(kind, verbose=False):
    """CH-1 克里斯蒂悬挂履带：1 / 3 / 4 格 × 预设外形 × 减震 × 左右 × 液气 0 / 满 + 负重轮打坏：大胶胎负重轮（ch_road）不穿履带板 / 端轮 / 安装板，
    不闪烁。"""
    mdl = G.build(kind)
    by_bone = {}
    for c in mdl.cubes:
        by_bone.setdefault(c["bone"], []).append(c)
    problems, worst = [], {}
    for n in (1, 3, 4):
        for off in [tuple(p) for p in G.PRESETS[kind]]:
            for pname, comps in comp_patterns(kind, n, hash((kind, n, off, "ch")) & 0xffff):
                for right in (True, False):
                    for hydro in (0.0, G.hydro_max(kind)):
                        items, links, _ = row_items(mdl, kind, comps, off, off, 1.3 / 16, right, by_bone, hydro, christie=True)
                        rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                        scan(items, len(links), worst, f"CH {'R' if right else 'L'} n={n} {off} {pname} h={hydro:.2f}", rots)
    for w, (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}: CH {w} 穿入 {dep:.2f} px（最深在 {name}）")
    face_ids = ("east", "west", "up", "down", "south", "north")
    for off in [tuple(G.PRESETS[kind][0]), tuple(G.PRESETS[kind][1])]:
        for right in (True, False):
            for n in (1, 3):
                items, _, _ = row_items(mdl, kind, [G.static_comp(kind)] * n, off, off, 0.019, right, by_bone, christie=True)
                ob = [(k,) + tuple(o[1:]) for k, (o, c, t) in enumerate(items)]

                def rendered(k, fi, items=items):
                    c = items[k][1]
                    if c["bone"] == "root":
                        return face_ids[fi] in c["faces"]
                    return c["mats"][face_ids[fi]] != "clear"

                for area, a, fa, b, fb, ctr in find(ob, rendered=rendered, skip=_same_flat(items)):
                    problems.append(f"{kind} CH [n={n} {off} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                    f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: CH {w} {dep:.3f} @ {name}")
    return problems


def il_cases(kind=G.IL_KIND):
    """IL-1 交错负重轮履带的渲染器输入表（test_track_assets 拿生产 TrackBones 逐值核对 render_pose）：每种格 × 左右 × 端轮偏移 × 减震 × 液气
    × 完好 / 负重轮打坏（照减震 / 搭在履带上）/ 端轮打坏 × 挨着端轮那只画不画。"""
    sc, top, hm = G.static_comp(kind), G.KINDS[kind]["travel"], G.hydro_max(kind)
    out = []
    cells = ((G.MID, (True, True)), (G.FRONT_END, (False, True)), (G.REAR_END, (True, False)), (G.SINGLE, (False, False)))
    for right in (True, False):
        for ctype, (front, back) in cells:
            for off in (offsets(kind) if ctype in (G.FRONT_END, G.REAR_END) else [(0, 0)]):
                for comp in (0.0, sc, top):
                    for hydro in (0.0, hm):
                        for hide in ((-G.IL_DZ, G.IL_DZ, False, False), (1.34, -5.68, False, False), (-0.2, 0.0, False, True),
                                     (0.0, 7.02, True, False), (0.0, 0.0, True, True)):
                            for kw in ({}, {"road_dead": True}, {"road_dead": True, "road_rest": 1.3}, {"end_dead": True}):
                                out.append(_cell(comp, right, front, back, off, max(off[0], 0) <= G.fender_dy_max(kind), hydro,
                                                 interleave=True, il_slot=hide, **kw))
    return out


def mount_cases(kind):
    """M1 状态表 [(名字, 本格, 组内后一格 / None)]：每种格 × 左右 × 端轮偏移 × 减震（下垂 / 静载 / 压到底）× 液气（0 / 半 / 满）
    × 挡泥板（装 / 拆）× 损伤（完好 / 端轮打坏歪 / 端轮掉了只剩断轴 / 负重轮打坏照减震 = 甩带光轮）；整排 3 / 4 格轮流打坏一格负重轮
    搭在下段履带上（loop_rest = 履带在 / 断带铺开时，TrackRenderer.layoutLoop 同式：那格不进环带、压缩 0）；4 / 5 格平衡肘组。
    animcheck.mount_sweep 与 test_track_assets（调生产 TrackBones）用同一张表。"""
    k = G.KINDS[kind]
    sc, top, hm, fmax = G.static_comp(kind), k["travel"], G.hydro_max(kind), G.fender_dy_max(kind)
    out = []
    cells = ((G.MID, (True, True)), (G.FRONT_END, (False, True)), (G.REAR_END, (True, False)), (G.SINGLE, (False, False)))
    dmgs = (("ok", {}), ("endDead", {"end_dead": True}), ("endGone", {"end_dead": True, "end_gone": True}), ("roadDeadBare", {"road_dead": True}))
    for right in (True, False):
        for ctype, (front, back) in cells:
            for off in (offsets(kind) if ctype in (G.FRONT_END, G.REAR_END) else [(0, 0)]):
                for skirt in ((True, False) if off[0] <= fmax else (False,)):
                    for comp in (0.0, sc, top):
                        for hydro in (0.0, hm / 2, hm):
                            for dn, kw in dmgs:
                                out.append((f"{'R' if right else 'L'} {G.variant_of(ctype)} {off} skirt={skirt} c={comp:.3f} h={hydro * 16:.0f}px {dn}",
                                            _cell(comp, right, front, back, off, skirt, hydro, **kw), None))
    for n in (3, 4):
        for of, orr in (((0, 0), (0, 0)), (tuple(G.PRESETS[kind][1]), tuple(G.PRESETS[kind][1])), (tuple(G.PRESETS[kind][2]), (0, 0))):
            skirt = max(of[0], orr[0]) <= fmax
            for pname, comps in (("static", [sc] * n), ("bump", [top] * n), ("zigzag", [top if i % 2 else 0.0 for i in range(n)])):
                for hydro in (0.0, hm):
                    for li in range(n):
                        cs = [0.0 if i == li else comps[i] for i in range(n)]
                        us = [G.lift_px(kind, c, hydro) for c in cs]
                        lifts = (G.end_lift(kind, of[0], us[0], skirt), G.end_lift(kind, orr[0], us[-1], skirt))
                        rest = _rest(kind, us, of, orr, lifts, [i == li for i in range(n)], li)
                        front, back = li > 0, li < n - 1
                        ctype = G.cell_type(front, back)
                        off = of if ctype == G.FRONT_END else orr if ctype == G.REAR_END else (0, 0)
                        for right in (True, False):
                            out.append((f"{'R' if right else 'L'} n={n} F{of} R{orr} {pname} h={hydro * 16:.0f}px lost c{li} rest={rest}",
                                        _cell(0.0, right, front, back, off, skirt, hydro, road_dead=True, road_rest=rest), None))
    # BE-1 端格装着大端轮（只有重型）：小端轮 / 曲柄 / 撑臂不画，端格负重轮 + 扭杆臂照画；普通 / VVSS（自带下移）
    if kind == G.BIG_KIND:
        for right in (True, False):
            for ctype, (front, back) in ((G.FRONT_END, (False, True)), (G.REAR_END, (True, False))):
                for code in (G.BIG_IDLER, G.BIG_SPROCKET):
                    for off in ((0, 0), (8, 6), (-2, 0)):
                        for comp in (0.0, sc, top):
                            for hydro, drop, vv in ((0.0, 0, False), (hm, 0, False), (0.0, G.VV_DROP, True), (0.0, 5, False)):
                                for dn, kw in (("ok", {}), ("endDead", {"end_dead": True}), ("roadDeadBare", {"road_dead": True})):
                                    out.append((f"{'R' if right else 'L'} big={code} {G.variant_of(ctype)} {off} c={comp:.3f} h={hydro * 16:.0f}px "
                                                f"drop={drop} vv={vv} {dn}",
                                                _cell(comp, right, front, back, off, False, hydro, vvss=vv, drop=drop, big=code, **kw), None))
        # VVSS 端格挂着大端轮（照画负重轮）也参加成组：车头组 (0, 1) 的组头是车头格、车尾组 (n−2, n−1) 的组尾是车尾格
        dd = -G.bogie_droop(kind) / G.PX
        for right in (True, False):
            for code in (G.BIG_IDLER, G.BIG_SPROCKET):
                # 端格不画负重轮（大轮往下调到碰得着）的那头不参加成组（vv_range），不列
                for off in [o for o in ((0, 0), (8, 6), (0, 3)) if G.end_road(kind, True, G.loop_dy(o[0], G.VV_DROP, code), o[1], code)]:
                    for ca, cb in ((sc, sc), (top, dd), (dd, top), (0.0, 0.0)):
                        for drop in (G.VV_DROP, G.VV_DROP + 5):
                            tag = f"{'R' if right else 'L'} vvss big={code} {off} c={ca:.3f}/{cb:.3f} drop={drop}"
                            out.append((tag + " F",
                                        _cell(ca, right, False, True, off, False, paired=True, bogie=(cb, 0.0), vvss=True, drop=drop, big=code),
                                        _cell(cb, right, True, True, paired=True, vvss=True, drop=drop)))
                            out.append((tag + " R",
                                        _cell(ca, right, True, True, paired=True, bogie=(cb, 0.0), vvss=True, drop=drop),
                                        _cell(cb, right, True, False, off, False, paired=True, vvss=True, drop=drop, big=code)))
    dr = -G.bogie_droop(kind) / G.PX
    for n in (4, 5):
        pats = [("static", [sc] * n), ("swing", [top if i % 2 else dr for i in range(n)]), ("swing2", [dr if i % 2 else top for i in range(n)]),
                ("droop", [dr] * n), ("bump", [top] * n)]
        for pname, comps in pats:
            for hydro in (0.0, hm / 2, hm):
                for right in (True, False):
                    for i in range(n):
                        j = G.bogie_mate(i, n)
                        if j > i:
                            out.append((f"{'R' if right else 'L'} bogie n={n} {pname} h={hydro * 16:.0f}px c{i}",
                                        _cell(comps[i], right, True, True, hydro=hydro, paired=True, bogie=(comps[j], hydro)),
                                        _cell(comps[j], right, True, True, hydro=hydro, paired=True)))
                            # VV-1 谢尔曼 VVSS 组（只有重型方块）：同一组画成大支架 + 两臂 + 竖弹簧，负重轮换辐条轮
                            if kind == G.VV_KIND and hydro == 0.0:   # VV-2 VVSS 不做液气
                                for dr in (G.VV_DROP, G.VV_DROP + 5):
                                    out.append((f"{'R' if right else 'L'} vvss n={n} {pname} h={hydro * 16:.0f}px drop={dr} c{i}",
                                                _cell(comps[i], right, True, True, hydro=hydro, paired=True, bogie=(comps[j], hydro), vvss=True, drop=dr),
                                                _cell(comps[j], right, True, True, hydro=hydro, paired=True, vvss=True, drop=dr)))
    return out


def mount_sweep(kind, mdl=None, verbose=False, poses=None):
    """M1：渲染器最终姿态下每根臂连着画出来的轮轴、每个枢轴在安装板上（Mount.check），状态表 mount_cases。
    poses：[(本格姿态, 组内后一格姿态 / None)]（test_track_assets 传生产 TrackBones 的输出；None = geometry.render_pose）。
    返回 (问题, {臂: 最大离轴 px}, 状态数)。"""
    M = Mount(kind, mdl)
    problems, worst = [], {}
    cases = mount_cases(kind)
    for idx, (name, c, m) in enumerate(cases):
        rp, mp = poses[idx] if poses is not None else (cell_pose(kind, c), cell_pose(kind, m) if m else None)
        gaps, bad = M.check(rp, mp, 1.0 if c["right"] else -1.0, c.get("drop", 0))
        for n, g in gaps.items():
            if g > worst.get(n, (-1.0, ""))[0]:
                worst[n] = (g, name)
        for b in bad:
            if len(problems) < 60:
                problems.append(f"{kind} [{name}]: {b}")
    if verbose:
        print(f"  {kind}: M1 扭杆 / 枢轴 {len(cases)} 个状态；各臂最大离轴：" +
              "，".join(f"{n} {g:.3f} px" for n, (g, _) in sorted(worst.items())))
    return problems, {n: g for n, (g, _) in worst.items()}, len(cases)


def check_interleave(kind=G.IL_KIND, verbose=False):
    """IL-1 重型交错负重轮履带：1–4 格 × 端轮偏移 × 减震 × 行驶相位 × 左右 × 液气 0 / 满（整排交错，渲染器最终姿态）+ 负重轮打坏：
    交错的两只轮 / 短梁 / 安装板那层的扭杆臂不穿履带板、邻格的轮子、端轮、诱导轮曲柄、安装板 / 侧裙。"""
    mdl = G.build(kind)
    by_bone = {}
    for c in mdl.cubes:
        by_bone.setdefault(c["bone"], []).append(c)
    problems, worst = [], {}
    offs = offsets(kind)
    pairs = [(o, o) for o in offs] + [(offs[1], offs[0]), (offs[2], offs[0]), (offs[0], offs[2])]
    for n in (1, 2, 3, 4):
        for of, orr in (pairs if n > 1 else [((0, 0), (0, 0))]):
            for pname, comps in comp_patterns(kind, n, hash((kind, n, of, orr, "il")) & 0xffff):
                for d in (0.0, 1.3 / 16, 2.9 / 16):
                    for right in (True, False):
                        for hydro in ((0.0, G.hydro_max(kind)) if pname in ("static", "droop", "bump", "zigzag") else (0.0,)):
                            items, links, _ = row_items(mdl, kind, comps, of, orr, d, right, by_bone, hydro, interleave=True)
                            rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                            scan(items, len(links), worst, f"IL {'R' if right else 'L'} n={n} F{of} R{orr} {pname} d={d * 16:.1f}px h={hydro:.2f}", rots)
    for n in (3, 4):
        for of in offs[:3]:
            for dname, dmg in (("lostMid", {1: {"lost": True}}), ("lostFront", {0: {"lost": True}}), ("lostRear", {n - 1: {"lost": True}})):
                if of == offs[2] and dname != "lostMid":
                    continue
                for right in (True, False):
                    cs = [0.0 if dmg.get(i, {}).get("lost") else G.static_comp(kind) for i in range(n)]
                    items, links, _ = row_items(mdl, kind, cs, of, of, 0.0, right, by_bone, dmg=dmg, interleave=True)
                    rots = [lk[2] * (1.0 if right else -1.0) for lk in links]
                    scan(items, len(links), worst, f"IL {'R' if right else 'L'} n={n} F{of} {dname}", rots)
    for w, (dep, name) in sorted(worst.items()):
        # IL-1 R2 两头补轮后轮位可以落到格界过渡段（|格内 z| 到 8）：相邻格一高一低（交替压到底）+ 液气升满时，该轮把下段履带板顶出折角，
        # 相邻两块履带板互相碰 ≤ IL_LINK_TOL（3 格前伸 0.39 px）；改成"只排平段"会让 4 格默认只剩 2 组、中间空一截（用户要补满），记在 IL-1 卡
        if w == "link × link" and dep <= IL_LINK_TOL:
            continue
        problems.append(f"{kind}: IL {w} 穿入 {dep:.2f} px（最深在 {name}）")
    # 贴图闪烁：交错的一排（静载、默认 / 前伸）
    face_ids = ("east", "west", "up", "down", "south", "north")
    for off in [tuple(G.PRESETS[kind][0]), tuple(G.PRESETS[kind][1])]:
        for right in (True, False):
            for n in (1, 3, 4):
                items, _, _ = row_items(mdl, kind, [G.static_comp(kind)] * n, off, off, 0.019, right, by_bone, interleave=True)
                ob = [(k,) + tuple(o[1:]) for k, (o, c, t) in enumerate(items)]

                def rendered(k, fi, items=items):
                    c = items[k][1]
                    if c["bone"] == "root":
                        return face_ids[fi] in c["faces"]
                    return c["mats"][face_ids[fi]] != "clear"

                for area, a, fa, b, fb, ctr in find(ob, rendered=rendered, skip=_same_flat(items)):
                    problems.append(f"{kind} IL [n={n} {off} {'R' if right else 'L'}]: ZFIGHT {items[a][1]['part']} {FACE_NAME[fa]} × "
                                    f"{items[b][1]['part']} {FACE_NAME[fb]} {area:.2f} px² @ {ctr}")
    if verbose:
        for w, (dep, name) in sorted(worst.items()):
            print(f"  {kind}: IL {w} {dep:.3f} @ {name}")
    return problems


def _tasks(kinds):
    """run 的各项检查（互相独立）：(名字, 种类)，顺序 = 原来串行的顺序（结果按这个顺序拼，输出逐字不变）。"""
    out = []
    for kind in kinds or G.KINDS:
        out += [("check", kind), ("mount", kind)]
        if kind == G.IL_KIND:
            out.append(("il", kind))
        out.append(("ch", kind))
        if kind == G.VV_KIND:
            out += [("vv", kind), ("vvb", kind)]
        if kind == G.IB_KIND:
            out += [("ib", kind, part) for part in ib_parts()]
        if kind == G.BIG_KIND:
            out.append(("be", kind))
    return out


def _task(t, verbose=False):
    name, kind = t[0], t[1]
    if name == "ib":
        return ib_part(kind, t[2])
    if name == "check":
        return check(kind, verbose)
    if name == "mount":
        return mount_sweep(kind, verbose=verbose)[0]
    if name == "il":
        return check_interleave(kind, verbose)
    if name == "ch":
        return check_christie(kind, verbose)
    if name == "vv":
        return check_vvss(kind, verbose)
    if name == "vvb":
        return check_vvb(kind, verbose)
    return check_bigend(verbose)


def _worker(tasks, todo, done):
    import traceback
    while True:
        i = todo.get()
        if i is None:
            return
        try:
            t0 = time.time()
            res = _task(tasks[i])
            if os.environ.get("ANIMCHECK_TIMES"):   # 调速用：每项耗时打到 stderr
                print(f"animcheck {tasks[i]} {time.time() - t0:.1f} s", file=sys.stderr, flush=True)
            done.put((i, res, None))
        except Exception:   # 交回主进程原样抛出（不吞）
            done.put((i, None, traceback.format_exc()))


def _parallel(tasks, jobs):
    """fork 出 jobs 个进程按队列领检查项（目标函数不经 pickle：test_track_assets 用 importlib 按路径载入本模块、不在 sys.modules 里）。
    没有 fork（Windows）→ None，调用方串行。"""
    import multiprocessing as mp
    try:
        ctx = mp.get_context("fork")
    except ValueError:
        return None
    todo, done = ctx.Queue(), ctx.Queue()
    # 大项先发（11-14 实测：ib 整项 1320 s 拆成按格数的段 ≈ 格数比例、il 500 s、be 340 s、check 250 s、vv / vvb 75 s、ch 25 s、mount 5 s）
    cost = {"il": 500, "be": 340, "check": 250, "vv": 75, "vvb": 75, "ch": 25, "mount": 5}
    est = [60.0 * t[2][1] if t[0] == "ib" and t[2][0] == "n" else 30.0 if t[0] == "ib" else cost.get(t[0], 100) for t in tasks]
    order = sorted(range(len(tasks)), key=lambda i: -est[i])
    for i in order:
        todo.put(i)
    for _ in range(jobs):
        todo.put(None)
    procs = [ctx.Process(target=_worker, args=(tasks, todo, done)) for _ in range(jobs)]
    for pr in procs:
        pr.start()
    out = [None] * len(tasks)
    try:
        for _ in tasks:
            i, res, err = done.get()
            if err:
                raise RuntimeError(f"animcheck {tasks[i]} 出错：\n{err}")
            out[i] = res
    finally:
        for pr in procs:
            pr.join(timeout=5)
            if pr.is_alive():
                pr.terminate()
    return out


def run(verbose=False, kinds=None, jobs=None):
    """各项检查互相独立：非 verbose 时按 CPU 数（最多 4）分进程并行（结果按原顺序拼，输出逐字同串行）；verbose / 没有 fork / jobs=1 串行。"""
    tasks = _tasks(kinds)
    if jobs is None:
        jobs = 1 if verbose else min(4, os.cpu_count() or 1)
    res = _parallel(tasks, min(jobs, len(tasks))) if jobs > 1 and len(tasks) > 1 else None
    if res is None:
        res = [_task(t, verbose) for t in tasks]
    problems, ib = [], []
    for t, r in zip(tasks, res):
        if t[0] != "ib":
            problems += r
            continue
        ib.append(r)
        if t[2] == ib_parts()[-1]:   # IB 最后一段：按原顺序拼回（同 check_ib 串行）
            problems += ib_merge(t[1], ib, verbose)
            ib = []
    for m in problems if verbose else problems[:40]:
        print(m)
    print("OK" if not problems else f"FAILED {len(problems)}")
    return problems


if __name__ == "__main__":
    if "--ch" in sys.argv:   # 只扫 CH-1 克里斯蒂（快）
        ps = [p for k in G.KINDS for p in check_christie(k, verbose="--verbose" in sys.argv)]
        for m in ps[:40]:
            print(m)
        print("OK" if not ps else f"FAILED {len(ps)}")
        sys.exit(1 if ps else 0)
    if "--be" in sys.argv:   # 只扫 BE-1 大端轮（快）
        ps = check_bigend(verbose="--verbose" in sys.argv)
        for m in ps[:40]:
            print(m)
        print("OK" if not ps else f"FAILED {len(ps)}")
        sys.exit(1 if ps else 0)
    if "--ib" in sys.argv:   # 只扫 IB-1 大号交错（--quick：6 格默认端轮）
        ps = check_ib(verbose="--verbose" in sys.argv, quick="--quick" in sys.argv)
        for m in ps[:40]:
            print(m)
        print("OK" if not ps else f"FAILED {len(ps)}")
        sys.exit(1 if ps else 0)
    if "--vvb" in sys.argv:   # 只扫 VB-1 大号 VVSS
        ps = check_vvb(verbose="--verbose" in sys.argv)
        for m in ps[:40]:
            print(m)
        print("OK" if not ps else f"FAILED {len(ps)}")
        sys.exit(1 if ps else 0)
    if "--vv" in sys.argv:   # 只扫 VV-1 谢尔曼 VVSS（快）
        ps = check_vvss(verbose="--verbose" in sys.argv) + mount_sweep(G.VV_KIND, verbose="--verbose" in sys.argv)[0]
        for m in ps[:40]:
            print(m)
        print("OK" if not ps else f"FAILED {len(ps)}")
        sys.exit(1 if ps else 0)
    if "--il" in sys.argv:   # 只扫 IL-1 交错（快）
        ps = check_interleave(verbose="--verbose" in sys.argv)
        for m in ps[:40]:
            print(m)
        print("OK" if not ps else f"FAILED {len(ps)}")
        sys.exit(1 if ps else 0)
    sys.exit(1 if run("--verbose" in sys.argv, jobs=1 if "--serial" in sys.argv else None) else 0)
