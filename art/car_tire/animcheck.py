"""CT-1 汽车轮胎动画常识检查：穿模 / 关节脱开 / 贴图闪烁。纯 Python，读 geometry.py 的同一份几何与姿态公式。

- 穿模：减震压缩全程（满伸长 → 滑槽顶）× 转向（±满舵、半舵、回中）× 滚转（0..90°，覆盖 8 / 16 边形的对称周期），
  机壳 + 全部活动件变成有向包围盒（OBB）两两做分离轴测试：不同骨骼的两块穿入 > TOL 且不在 geometry.ALLOWED 里 → 记一条。
  重点是满舵时胎侧不扫进本格机壳、胎 / 轮辋不碰托架和摆臂（摆臂、立柱从环内孔进到轮心）。
- 脱开：摆臂—立柱、短轴—轮辋、托架—弹簧、弹簧—机壳每帧都得接着（相交或贴合）。
- 闪烁：静载 / 满舵 / 压到顶三种姿态，用 tools/ai/zfight_lib.find 查共面重叠的外露面（机壳只查它画出来的面）。
用法：python art/car_tire/animcheck.py [--verbose]；tools/ai/test_car_tire_assets.py 会调用。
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
JOINTS = (("axle", "tire"), ("carrier", "spring_u"), ("carrier", "spring_l"), ("casing", "spring_u"), ("casing", "spring_l"))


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


def poses(kind):
    """(名字, 压缩 m, 转角 rad, 滚转 rad, 下移 px)。压缩从满伸长（0）到托架顶到滑槽顶；滚转 0..90°（8 边形周期 45°、16 边形 22.5°）；
    TU-1 下移 0 全扫，G.DROP_CHECK（≥ 16 px，整套悬挂已在方块下面）少扫滚转。"""
    k = G.KINDS[kind]
    sc = G.static_comp(kind)
    top = sc + G.SLOT_PX / G.PX
    steer = math.radians(k["steer_deg"])
    out = []
    for ci in range(5):
        comp = top * ci / 4
        for s in (-steer, -steer / 2, 0.0, steer / 2, steer):
            for si in range(7):
                spin = math.radians(15.0 * si)
                out.append((f"comp={comp:.3f} steer={math.degrees(s):+.1f} spin={15 * si}", comp, s, spin, 0.0))
            for drop in G.DROP_CHECK:
                for si in (0, 3):
                    spin = math.radians(15.0 * si)
                    out.append((f"comp={comp:.3f} steer={math.degrees(s):+.1f} spin={15 * si} drop={drop:g}", comp, s, spin, drop))
    return out


def check(kind, verbose=False):
    """WD-1：正常 / 爆胎两种状态分开查（渲染器只画其中一套：正常不画 flat_rim / flat_tire，爆胎不画 wheel）。"""
    problems = []
    for state in ("normal", "flat"):
        problems += check_state(kind, state, verbose)
    return problems


def check_state(kind, state, verbose=False):
    mdl = G.build(kind)
    skip = set(G.FLAT_BONES) if state == "normal" else {"wheel"}
    cubes = [c for c in G.all_cubes(mdl) if c.get("bone") not in skip]
    joints = JOINTS if state == "normal" else tuple(("axle", "flat_rim") if j == ("axle", "tire") else j for j in JOINTS)
    parts = [c["part"] for c in cubes]
    bones = [c["bone"] for c in cubes]
    problems = []
    worst = {}
    for name, comp, steer, spin, drop in poses(kind):
        p = G.pose(kind, comp, steer, spin, drop=drop)
        ob = G.obbs(cubes, G.bone_frames(mdl, p))
        rad = [math.sqrt(sum(h * h for h in o[3])) for o in ob]
        hidden = [G.bone_scale_y(c["bone"], p) < 0.05 for c in cubes]  # 渲染器把压扁的弹簧藏起来
        touch = {}
        for i in range(len(ob)):
            for j in range(i + 1, len(ob)):
                if bones[i] == bones[j] or math.dist(ob[i][1], ob[j][1]) > rad[i] + rad[j] + TOUCH:
                    continue
                dep = sat_depth(ob[i], ob[j])
                key = frozenset((parts[i], parts[j]))
                touch[key] = max(touch.get(key, -1e9), dep)
                if dep > TOL and key not in G.ALLOWED and not (hidden[i] or hidden[j]):
                    w = (parts[i], parts[j])
                    if dep > worst.get(w, (0, ""))[0]:
                        worst[w] = (dep, name)
        for a, b in (joints if not drop else tuple(j for j in joints if "casing" not in j)):  # 下移后弹簧离开机壳（不画连接件）
            key = frozenset((a, b))
            ha = any(hidden[i] for i in range(len(cubes)) if parts[i] in (a, b))
            if not ha and touch.get(key, -1e9) < -TOUCH:
                problems.append(f"{kind}/{state} [{name}]: {a}–{b} 脱开 {-touch.get(key, -1e9):.2f} px")
    for (a, b), (dep, name) in sorted(worst.items()):
        problems.append(f"{kind}/{state}: {a} × {b} 穿入 {dep:.2f} px（最深在 {name}）")
    # 贴图闪烁：静载、满舵、压到顶
    sc = G.static_comp(kind)
    face_ids = ("east", "west", "up", "down", "south", "north")  # zfight_lib 面序号：x+ x− y+ y− z+ z−
    casing_faces = {i: set(c["faces"]) for i, c in enumerate(cubes) if c["part"] == "casing"}

    def rendered(i, fi):
        return i not in casing_faces or face_ids[fi] in casing_faces[i]

    for name, comp, steer, drop in (("static", sc, 0.0, 0.0), ("full_steer", sc, math.radians(G.KINDS[kind]["steer_deg"]), 0.0),
                                    ("bump", sc + G.SLOT_PX / G.PX, 0.0, 0.0), ("drop16", sc, 0.0, 16.0),
                                    ("drop50_steer", sc, math.radians(G.KINDS[kind]["steer_deg"]), 50.0)):
        p = G.pose(kind, comp, steer, 0.3, drop=drop)
        ob = G.obbs(cubes, G.bone_frames(mdl, p))
        for area, i, fi, j, fj, ctr in find(ob, rendered=rendered):
            problems.append(f"{kind}/{state} [{name}]: ZFIGHT {parts[i]}#{i} {FACE_NAME[fi]} × {parts[j]}#{j} {FACE_NAME[fj]} "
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
