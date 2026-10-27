"""起落架动画常识检查：穿模 / 零件悬空（没连上）/ 单帧瞬移。纯 Python，读 geometry.py 的同一份几何与姿态公式。

- 穿模：每个采样帧把所有立方体变成有向包围盒（OBB），两两做分离轴测试；穿入深度 > TOL 且这对部件不在
  `ALLOWED`（真实机构里本来就套在一起的：活塞杆进外筒、销轴进铰座……）里 → 记一条。
- 悬空：同一帧里"接触或相交"的立方体连成图，每个立方体都必须经由图连到舱体（bay）；连不上 = 飘在空中。
- 瞬移：按游戏的时序（GearSequencer 同式，60 帧/秒）连续播放收放、减震、转向、滚转，任一顶点单帧位移
  超过该帧允许值（按机构最快速度给）→ 记一条；另核对输入阶跃（例如离地瞬间压缩归零）是否被平滑。
用法：python art/landing_gear/animcheck.py [--verbose]；build.py --check 与 tools/ai/test_landing_gear_assets.py 会调用。
"""
import itertools
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import geometry as G  # noqa: E402

TOL = 0.05       # px：允许的数值贴合误差
TOUCH = 0.05     # px：小于这个间隙算"接触"


def mat_rx(a):
    c, s = math.cos(a), math.sin(a)
    return ((1, 0, 0), (0, c, -s), (0, s, c))


def mat_ry(a):
    c, s = math.cos(a), math.sin(a)
    return ((c, 0, s), (0, 1, 0), (-s, 0, c))


def mat_rz(a):
    c, s = math.cos(a), math.sin(a)
    return ((c, -s, 0), (s, c, 0), (0, 0, 1))


def mm(a, b):
    return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))


def mv(a, v):
    return tuple(sum(a[i][k] * v[k] for k in range(3)) for i in range(3))


I3 = ((1, 0, 0), (0, 1, 0), (0, 0, 1))


def bone_frames(mdl, p):
    """每根骨骼：模型空间 → 姿态后空间 的仿射 (R, t)，满足 x' = R x + t。"""
    bones = {b["name"]: b for b in mdl.bones}
    out = {}

    def get(name):
        if name in out:
            return out[name]
        b = bones[name]
        rx, ry, rz, pos_y = G.bone_rot(name, p)
        if name in ("door_l", "door_r"):
            rz = math.copysign(1.0, b["pivot"][0]) * p["door"]
        R = mm(mat_rz(rz), mm(mat_ry(ry), mat_rx(rx)))
        sy = G.bone_scale_y(name, p)
        if sy != 1.0:
            R = mm(R, ((1, 0, 0), (0, sy, 0), (0, 0, 1)))
        piv = b["pivot"]
        rp = mv(R, piv)
        t = (piv[0] - rp[0], piv[1] - rp[1] + pos_y, piv[2] - rp[2])
        if b["parent"]:
            PR, Pt = get(b["parent"])
            R2 = mm(PR, R)
            t2 = tuple(mv(PR, t)[i] + Pt[i] for i in range(3))
            out[name] = (R2, t2)
        else:
            out[name] = (R, t)
        return out[name]

    for b in mdl.bones:
        get(b["name"])
    return out


def obbs(mdl, p):
    """[(cube index, centre, axes(3 unit vectors), half sizes)]"""
    frames = bone_frames(mdl, p)
    res = []
    for i, c in enumerate(mdl.cubes):
        R, t = frames[c["bone"]]
        CR = mm(mat_rz(math.radians(c["rot"][2])), mm(mat_ry(math.radians(c["rot"][1])), mat_rx(math.radians(c["rot"][0]))))
        ctr = [c["min"][j] + c["size"][j] / 2 for j in range(3)]
        cp = c["pivot"]
        local = mv(CR, [ctr[j] - cp[j] for j in range(3)])
        local = [local[j] + cp[j] for j in range(3)]
        centre = tuple(mv(R, local)[j] + t[j] for j in range(3))
        RR = mm(R, CR)
        cols = [tuple(RR[r][col] for r in range(3)) for col in range(3)]
        norms = [math.sqrt(sum(x * x for x in cvec)) for cvec in cols]
        axes = tuple(tuple(x / max(n, 1e-12) for x in cvec) for cvec, n in zip(cols, norms))
        half = tuple(c["size"][j] / 2 * norms[j] for j in range(3))
        res.append((i, centre, axes, half))
    return res


def corners(o):
    _, c, ax, h = o
    out = []
    for sx, sy, sz in itertools.product((-1, 1), repeat=3):
        out.append(tuple(c[j] + sx * h[0] * ax[0][j] + sy * h[1] * ax[1][j] + sz * h[2] * ax[2][j] for j in range(3)))
    return out


def sat_depth(a, b):
    """分离轴：返回最小穿入深度（负数 = 分开的距离的近似下界）。"""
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


def part(mdl, i):
    c = mdl.cubes[i]
    return c.get("part") or c["bone"]


def check_frame(mdl, p, allowed):
    """返回 (穿模列表, 悬空立方体列表)。"""
    ob = obbs(mdl, p)
    n = len(ob)
    # 粗筛：包围球
    rad = [math.sqrt(sum(h * h for h in o[3])) for o in ob]
    collapsed = [G.bone_scale_y(c["bone"], p) < 1e-3 for c in mdl.cubes]
    adj = [[] for _ in range(n)]
    clashes = []
    for i in range(n):
        for j in range(i + 1, n):
            ci, cj = ob[i][1], ob[j][1]
            if math.dist(ci, cj) > rad[i] + rad[j] + TOUCH:
                continue
            dep = sat_depth(ob[i], ob[j])
            pi, pj = part(mdl, i), part(mdl, j)
            if collapsed[i] or collapsed[j]:  # 缩放到 1e-4 的加长段 = 不存在（只保留连通）
                if dep > -TOUCH:
                    adj[i].append(j)
                    adj[j].append(i)
                continue
            # 连接只认同一部件内部、或真实机构关节（ALLOWED）；碰到舱门/别的零件不算挂上
            if dep > -TOUCH and (pi == pj or frozenset((pi, pj)) in allowed):
                adj[i].append(j)
                adj[j].append(i)
            if dep > TOL:
                if pi == pj or frozenset((pi, pj)) in allowed:
                    continue
                clashes.append((dep, pi, pj))
    # 连通：从舱体出发
    seen = set(i for i in range(n) if mdl.cubes[i]["bone"] == "bay")
    stack = list(seen)
    while stack:
        i = stack.pop()
        for j in adj[i]:
            if j not in seen:
                seen.add(j)
                stack.append(j)
    floating = sorted({part(mdl, i) for i in range(n) if i not in seen})
    # 关节必须一直接着：每对 (A, B) 里至少一对立方体相交或贴合
    parts = {}
    for i in range(n):
        parts.setdefault(part(mdl, i), []).append(i)
    for a, b in G.required_joints(mdl.kind):
        if a not in parts or b not in parts:
            continue
        best = max(sat_depth(ob[i], ob[j]) for i in parts[a] for j in parts[b])
        if best < -TOUCH:
            floating.append(f"{a}–{b} 脱开 {-best:.2f} px")
    return clashes, floating


def timeline(kind, fps=60, ext=0.0):
    """游戏同式时序，按真实使用分段（大压缩与大转向不在同一时刻——着陆时速度高，转向被速度限到很小）：
    0–1.5 s 地面颠簸（压缩到 1.8 倍静载）→ 1.5 s 起飞离地并收起（3.0–3.4 s 中途反向）→ 7 s 放下 → 11 s 接地（压缩按 3 m/s 增长）、颠簸
    → 12.5 s 起滑行：静载 ±10%、转向满舵来回扫。产出 (t, pose 参数)。"""
    k = G.KINDS[kind]
    gs = G.gear_seconds(kind)
    sag = k["sag"] * k["travel"]
    st = G.SeqState(kind)
    t, dt = 0.0, 1.0 / fps
    spin = 0.0
    frames = []
    total = 16.5
    steer_max = math.radians(60 if kind in G.LB_KINDS else 30) if kind in G.STEER_KINDS else 0.0
    st.ext = max(ext, 0.0)  # 开始时已伸到设定格数
    bar = 0.0
    while t <= total:
        want_down = not (1.5 <= t < 3.0 or 3.4 <= t < 7.0)  # 3.0–3.4 s 收到一半又改放下（反向）
        tgt = ext if ext >= 0 else (3.0 if 12.5 <= t < 14.5 else 0.0)  # 负数 = 滑行中液压伸到 3 格再缩回
        st.ext = G.ext_step(st.ext, dt, tgt if G.ext_ok(kind) else 0.0, want_down, st.gear)
        G.seq_step(st, dt, G.ext_hold_down(st.ext, want_down), gs if k["retract"] else 0.0)
        steer = 0.0
        if t < 1.5 or 11.0 <= t < 12.5:
            target = sag * (1 + 0.8 * math.sin(2 * math.pi * t / 1.3) ** 2)
        elif t >= 12.5:
            target = sag * (1 + 0.1 * math.sin(2 * math.pi * t / 0.9))
            steer = steer_max * math.sin(2 * math.pi * (t - 12.5) / 4.0)
        else:
            target = 0.0
        on_ground = target > 0
        if 11.0 <= t < 11.4:  # 接地：压缩按 3 m/s 增长
            target = min(target, 3.0 * (t - 11.0))
        st.comp = G.smooth_toward(st.comp, target, dt)
        spin += (8.0 if on_ground else 0.0) / k["radius"] * dt
        # EM-1 弹射杆：12–15 s 挂上弹射器（放下，0.6 s 放到位；同时滑行颠簸、满舵扫、液压伸缩都在跑），之后收起
        bar_tgt = 1.0 if kind in G.LB_KINDS and 12.0 <= t < 15.0 else 0.0
        bar = min(bar_tgt, bar + dt / G.LB_SECONDS) if bar_tgt > bar else max(bar_tgt, bar - dt / G.LB_SECONDS)
        frames.append((t, G.pose(kind, st.gear, st.door, st.comp, steer, spin, st.ext, bar)))
        t += dt
    return frames


def replay_frames(replay, kinds=("nose", "main", "main")):
    """把仿真回放（test_landing_gear_sim.py --dump）转成每只起落架的姿态序列。"""
    out = {i: [] for i in range(len(kinds))}
    spins = [0.0] * len(kinds)
    prev_t = None
    for r in replay:
        t = r[0]
        for i, kind in enumerate(kinds):
            o = 8 + i * 5
            if prev_t is not None:
                spins[i] += r[o + 2] / G.KINDS[kind]["radius"] * (t - prev_t)
            out[i].append((t, G.pose(kind, r[o + 3], r[o + 4], r[o], r[o + 1], spins[i])))
        prev_t = t
    return out


def check_replays(path, problems, stats):
    import json
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    kinds = ("nose", "main", "main")
    models = {k: G.build(k) for k in set(kinds)}
    for name, rep in sorted(data.items()):
        frames = replay_frames(rep, kinds)
        for i, kind in enumerate(kinds):
            if i == 2:
                continue  # 两只主轮同一几何同一数据，查一只
            mdl, allowed = models[kind], G.allowed_contacts(kind)
            seq = frames[i]
            for t, p in seq[::2]:
                clashes, floating = check_frame(mdl, p, allowed)
                for dep, a, b in clashes:
                    problems.append(f"回放 {name}/{kind}: 穿模 {a} × {b} 深 {dep:.2f} px @ t={t:.2f}s")
                for f in floating:
                    problems.append(f"回放 {name}/{kind}: 悬空 {f} @ t={t:.2f}s")
            prev, prev_t = None, None
            worst = 0.0
            for t, p in seq:
                pts = [pt for o in obbs(mdl, dict(p, wheel=0.0)) for pt in corners(o)]
                if prev is not None:
                    step = max(math.dist(a, b) for a, b in zip(pts, prev))
                    lim = G.max_vertex_step_px(kind, t - prev_t)
                    worst = max(worst, step / max(lim, 1e-9))
                    if step > lim:
                        problems.append(f"回放 {name}/{kind}: 瞬移 {step:.2f} px @ t={t:.2f}s（允许 {lim:.2f}）")
                prev, prev_t = pts, t
            stats[f"replay:{name}:{kind}"] = {"frames": len(seq), "maxStepVsLimit": round(worst, 3)}


KNEE_UP = 1.5
POST_UP = 3.1


def semi_px(kind):
    """大轮半埋：收好后机轮露出机腹的设计量 px（= 半径 − 收好时轮轴离方块底面高度）。"""
    k = G.KINDS[kind]
    if not k["big"] or not k["retract"]:
        return 0.0
    mdl = G.build(kind)
    name = "wheel" if any(b["name"] == "wheel" for b in mdl.bones) else "wheel_r"
    piv = next(b["pivot"] for b in mdl.bones if b["name"] == name)
    hub = G.world_point(mdl, name, piv, G.pose(kind, 0.0, 0.0, 0.0, 0.0, 0.0))
    return G.r_px(kind) - hub[1]


def stow_check(kind, ext, fps=60):
    """加长 ext 格停在放下位，给收起指令 10 s：折叠时加长必须已是 0；收好后整套（舱体之外的件）只在本格 + 收起方向相邻一格里。"""
    k = G.KINDS[kind]
    mdl = G.build(kind)
    st = G.SeqState(kind)
    st.ext = ext
    st.comp = 0.0
    dt = 1.0 / fps
    probs, t = [], 0.0
    worst_ext = 0.0
    while t < 10.0:
        st.ext = G.ext_step(st.ext, dt, ext, False, st.gear)
        G.seq_step(st, dt, G.ext_hold_down(st.ext, False), G.gear_seconds(kind))
        if st.gear < 1.0:
            worst_ext = max(worst_ext, st.ext)
        t += dt
    if worst_ext > 0:
        probs.append(f"{kind}+{ext} 收起：折叠时加长还剩 {worst_ext:.2f} 格")
    if st.gear > 0 or st.door > 0:
        probs.append(f"{kind}+{ext} 收起：10 s 没收好（gear {st.gear:.2f}）")
    p = G.pose(kind, st.gear, st.door, 0.0, 0.0, 0.0, st.ext)
    zlo, zhi = (-24.0, 8.0) if k["fold"] > 0 else (-8.0, 24.0)
    if k["heavy"]:
        zlo, zhi = k["nacelle"]  # 重型：在自带的短舱里
    semi = semi_px(kind) + 0.1 if k["big"] else 0.0
    out = []
    for i, o in enumerate(obbs(mdl, p)):
        bone = mdl.cubes[i]["bone"]
        if bone == "bay":
            continue
        # 扭力臂膝部收起时朝上（压缩 6 px 后张开），允许探进上方机身方块 ≤ KNEE_UP px（被不透明方块遮住）
        ytop = (8.0 if k.get("slab") else 16.0) + (KNEE_UP if bone in ("link_upper", "link_lower") else 0.0)
        if k["lift"] and bone == "lower":
            ytop += POST_UP  # 侧边多轮：收起时导轨立柱顶从舱顶孔探进上一格机身
        ybot = -semi if bone in G.WHEEL_BONES else 0.0  # 大轮半埋：只有机轮可以露出机腹（不超过设计露出量）
        out += [q for q in corners(o) if not (-8.0 - 1e-6 <= q[0] <= 8.0 + 1e-6 and ybot - 1e-6 <= q[1] <= ytop + 1e-6 and zlo - 1e-6 <= q[2] <= zhi + 1e-6)]
    if out:
        probs.append(f"{kind}+{ext} 收起后超出两格：{len(out)} 个顶点，例 {[round(v, 2) for v in out[0]]}")
    return probs


def run(verbose=False, kinds=None):
    problems = []
    stats = {}
    cases = []
    for kind in kinds or G.KINDS:
        cases.append((kind, 0.0))
        if G.ext_ok(kind):
            cases += [(kind, 1.5), (kind, 3.0), (kind, -1.0)]  # 加长 1.5 / 3 格；-1 = 滑行中液压伸缩
    for kind in kinds or G.KINDS:
        if G.ext_ok(kind):
            for e in (0.0, 1.0, 3.0):
                problems += stow_check(kind, e)
    for kind, ext in cases:
        mdl = G.build(kind)
        allowed = G.allowed_contacts(kind)
        frames = timeline(kind, ext=ext)
        tag = kind if ext == 0 else f"{kind}+{'变' if ext < 0 else ext}"
        # 穿模/悬空：每 0.05 s（游戏 1 tick）取一帧
        worst = {}
        float_hits = {}
        for t, p in frames[::3]:
            clashes, floating = check_frame(mdl, p, allowed)
            for dep, a, b in clashes:
                key = tuple(sorted((a, b)))
                if dep > worst.get(key, (0, 0))[0]:
                    worst[key] = (dep, t)
            for f in floating:
                float_hits.setdefault(f, t)
        for (a, b), (dep, t) in sorted(worst.items(), key=lambda kv: -kv[1][0]):
            problems.append(f"{tag}: 穿模 {a} × {b} 深 {dep:.2f} px @ t={t:.2f}s")
        for f, t in float_hits.items():
            problems.append(f"{tag}: 悬空 {f} @ t={t:.2f}s")
        # 瞬移：逐帧顶点位移
        prev = None
        max_step = 0.0
        jumps = []
        limit = G.max_vertex_step_px(kind, 1.0 / 60)
        for t, p in frames:
            p = dict(p, wheel=0.0)  # 滚转本身是连续旋转，单独不计
            pts = [pt for o in obbs(mdl, p) for pt in corners(o)]
            if prev is not None:
                step = max(math.dist(a, b) for a, b in zip(pts, prev))
                max_step = max(max_step, step)
                if step > limit:
                    jumps.append((t, step))
            prev = pts
        if jumps:
            problems.append(f"{tag}: 瞬移 {len(jumps)} 帧，最大 {max(s for _, s in jumps):.2f} px/帧 @ t={jumps[0][0]:.2f}s（允许 {limit:.2f}）")
        stats[tag] = {"frames": len(frames), "maxVertexStepPx": round(max_step, 3), "limitPx": round(limit, 3),
                       "clashPairs": len(worst), "floating": len(float_hits)}
        if verbose:
            print(tag, stats[tag])
    return problems, stats


if __name__ == "__main__":
    probs, st = run(verbose="--verbose" in sys.argv)
    rp = Path(__file__).resolve().parent / "preview/replays.json"
    if rp.is_file():
        check_replays(rp, probs, st)
        if "--verbose" in sys.argv:
            for k, v in st.items():
                if k.startswith("replay:"):
                    print(k, v)
    for p in probs:
        print("PROBLEM", p)
    print("OK" if not probs else f"FAILED {len(probs)}")
    sys.exit(1 if probs else 0)
