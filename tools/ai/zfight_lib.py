#!/usr/bin/env python3
"""ZF-1 贴图闪烁（z-fighting）检查与修复：模型里两个块的面共面、朝向相同、有重叠面积、且重叠处露在外面
（往外挪 0.02 px 不在任何块里）→ 深度缓冲分不清谁在前，看起来就是"衔接处贴图闪"。

- 检查：Java 方块 / 物品模型（elements，含零厚度贴片）、GeckoLib geo（静止姿态，含 inflate）；
  起落架这类有姿态的模型由 art/landing_gear/zfight.py 按实际姿态查（同一个 find）。
- 修复（--fix）：每对冲突里**面积小的那个面往外挪 STEP px**（有厚度的块把那一面往外长，零厚度贴片整体往外平移），
  小件（条纹、面板、贴花）从此稳定压在大面上面；反复扫到没有冲突（最多 MAX_PASSES 轮）。只改坐标，不动贴图 / UV。
  0.05 px 在 24 位深度缓冲、近裁面 0.05 格下大约 50 格内都分得开，肉眼看不出凸起。

用法：python tools/ai/zfight_lib.py [--fix] [--verbose] 路径...（默认 src/main/resources/assets/radaraddon/{models,geo}）
"""
import json
import math
import re
import sys
from pathlib import Path

PLANE_EPS = 2e-3   # px：共面判定
AREA_MIN = 1e-3    # px²：重叠面积下限
COVER_EPS = 0.02   # px：重叠处往外挪这么多还在别的块里 = 被挡住
STEP = 0.05        # px：修复时小面往外挪多少
MAX_PASSES = 24

FACE_NAME = ("+x", "-x", "+y", "-y", "+z", "-z")
JAVA_FACE = {"east": 0, "west": 1, "up": 2, "down": 3, "south": 4, "north": 5}


def _dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def faces(obbs):
    """[(块, 面序号, 法线, 面心, u 轴, v 轴, u 半长, v 半长)]；面序号 = 轴 × 2 + (正向 0 / 负向 1)。"""
    out = []
    for (i, c, ax, h) in obbs:
        for k in range(3):
            u, v = (k + 1) % 3, (k + 2) % 3
            for s in (1.0, -1.0):
                n = tuple(s * x for x in ax[k])
                fc = tuple(c[j] + n[j] * h[k] for j in range(3))
                out.append((i, k * 2 + (0 if s > 0 else 1), n, fc, ax[u], ax[v], h[u], h[v]))
    return out


def _clip(poly, edge_n, edge_d):
    out = []
    for a, b in zip(poly, poly[1:] + poly[:1]):
        da, db = a[0] * edge_n[0] + a[1] * edge_n[1] - edge_d, b[0] * edge_n[0] + b[1] * edge_n[1] - edge_d
        if da <= 0:
            out.append(a)
        if (da < 0) != (db < 0) and abs(da - db) > 1e-12:
            t = da / (da - db)
            out.append((a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])))
    return out


def _area(poly):
    return abs(sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(poly, poly[1:] + poly[:1]))) / 2.0


def _inside(o, p, eps=1e-6):
    _, c, ax, h = o
    d = [p[j] - c[j] for j in range(3)]
    return all(abs(_dot(d, ax[k])) < h[k] - eps for k in range(3))


def find(obbs, rendered=None, skip=None, skip_degenerate=True):
    """返回 [(重叠面积, 块 a, 面 a, 块 b, 面 b, 重叠中心)]，按面积从大到小。
    rendered(i, 面序号) → 这个面画不画；skip(i, j) → 这对不查；skip_degenerate：缩到没厚度的块（缩放到 ~0 的骨骼）不算，
    方块模型里零厚度贴片是真的要画的，查它们时传 False。"""
    if skip_degenerate:
        obbs = [o for o in obbs if min(o[3]) > 0.005]
    solid = [o for o in obbs if min(o[3]) > 0.005]  # 能挡住别的面的块（贴片挡不住）
    fs = faces(obbs)
    buckets = {}
    for f in fs:
        if rendered and not rendered(f[0], f[1]):
            continue
        n, fc = f[2], f[3]
        key = (round(n[0], 3), round(n[1], 3), round(n[2], 3), round(_dot(n, fc) / PLANE_EPS / 4))
        buckets.setdefault(key, []).append(f)
    seen, out = set(), []
    for key, group in buckets.items():
        near = []
        for dk in (-1, 0, 1):
            near += buckets.get((key[0], key[1], key[2], key[3] + dk), [])
        for a in group:
            for b in near:
                if a[0] >= b[0] or (a[0], a[1], b[0], b[1]) in seen:
                    continue
                if skip and skip(a[0], b[0]):
                    continue
                if _dot(a[2], b[2]) < 0.99999 or abs(_dot([b[3][j] - a[3][j] for j in range(3)], a[2])) > PLANE_EPS:
                    continue
                seen.add((a[0], a[1], b[0], b[1]))
                poly = []
                for su, sv in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                    p = [b[3][j] + su * b[6] * b[4][j] + sv * b[7] * b[5][j] - a[3][j] for j in range(3)]
                    poly.append((_dot(p, a[4]), _dot(p, a[5])))
                for en, ed in (((1, 0), a[6]), ((-1, 0), a[6]), ((0, 1), a[7]), ((0, -1), a[7])):
                    poly = _clip(poly, en, ed)
                    if not poly:
                        break
                if len(poly) < 3:
                    continue
                area = _area(poly)
                if area < AREA_MIN:
                    continue
                cu = sum(p[0] for p in poly) / len(poly)
                cv = sum(p[1] for p in poly) / len(poly)
                ctr = [a[3][j] + cu * a[4][j] + cv * a[5][j] for j in range(3)]
                q = [ctr[j] + a[2][j] * COVER_EPS for j in range(3)]
                if any(_inside(o, q) for o in solid):
                    continue
                out.append((area, a[0], a[1], b[0], b[1], tuple(round(x, 2) for x in ctr)))
    out.sort(reverse=True)
    return out


# ---------------- 模型 → OBB ----------------

def _rot(axis, ang, v):
    c, s = math.cos(ang), math.sin(ang)
    x, y, z = v
    if axis == "x":
        return (x, c * y - s * z, s * y + c * z)
    if axis == "y":
        return (c * x + s * z, y, -s * x + c * z)
    return (c * x - s * y, s * x + c * y, z)


def block_obbs(elements):
    """Java 方块模型 elements → (OBB 列表, {块: 画的面序号集合})。"""
    out, drawn = [], {}
    for i, e in enumerate(elements):
        lo, hi = e["from"], e["to"]
        c = [(lo[j] + hi[j]) / 2 for j in range(3)]
        h = tuple(abs(hi[j] - lo[j]) / 2 for j in range(3))
        ax = [(1.0, 0.0, 0.0), (0.0, 1.0, 0.0), (0.0, 0.0, 1.0)]
        r = e.get("rotation")
        if r and r.get("angle"):
            a, o = math.radians(r["angle"]), r.get("origin", [8, 8, 8])
            c = list(_rot(r["axis"], a, [c[j] - o[j] for j in range(3)]))
            c = [c[j] + o[j] for j in range(3)]
            ax = [_rot(r["axis"], a, v) for v in ax]
        out.append((i, tuple(c), tuple(ax), h))
        drawn[i] = {JAVA_FACE[f] for f in e.get("faces", {}) if f in JAVA_FACE}
    return out, drawn


def _geo_apply(rot, pivot, v, point=True):
    v = list(v)
    if point:
        v = [v[j] - pivot[j] for j in range(3)]
    # Bedrock：绕 Z、Y、X 依次（与 GeckoLib 一致）；坐标系手性对共面判定无影响
    for k, axis in ((2, "z"), (1, "y"), (0, "x")):
        if rot[k]:
            v = list(_rot(axis, math.radians(rot[k]), v))
    if point:
        v = [v[j] + pivot[j] for j in range(3)]
    return tuple(v)


def geo_cubes(geo):
    """GeckoLib geo → [(骨骼名, 骨骼里第几块, cube dict)]（文件顺序）。"""
    out = []
    for g in geo.get("minecraft:geometry", []):
        for b in g.get("bones", []):
            for n, cu in enumerate(b.get("cubes", [])):
                out.append((b["name"], n, cu))
    return out


def geo_obbs(geo):
    """静止姿态（骨骼自身 rotation 计入，父骨骼链也计入）。"""
    out = []
    for g in geo.get("minecraft:geometry", []):
        bones = {b["name"]: b for b in g.get("bones", [])}
        for b in g.get("bones", []):
            chain, nm = [], b["name"]
            while nm in bones:
                chain.append(bones[nm])
                nm = bones[nm].get("parent")
            for cu in b.get("cubes", []):
                o, s = cu.get("origin", [0, 0, 0]), cu.get("size", [0, 0, 0])
                inf = cu.get("inflate", 0.0) or 0.0
                c = [o[j] + s[j] / 2 for j in range(3)]
                h = tuple(abs(s[j]) / 2 + inf for j in range(3))
                ax = [(1.0, 0.0, 0.0), (0.0, 1.0, 0.0), (0.0, 0.0, 1.0)]
                if any(cu.get("rotation", [0, 0, 0])):
                    p, rr = cu.get("pivot", c), cu["rotation"]
                    c = _geo_apply(rr, p, c)
                    ax = [_geo_apply(rr, p, v, False) for v in ax]
                for bb in chain:
                    rr = bb.get("rotation", [0, 0, 0])
                    if any(rr):
                        p = bb.get("pivot", [0, 0, 0])
                        c = _geo_apply(rr, p, c)
                        ax = [_geo_apply(rr, p, v, False) for v in ax]
                out.append((len(out), tuple(c), tuple(ax), h))
    return out


def scan_data(d):
    """一份已解析的模型 → 冲突列表；不是带几何的模型返回 None。"""
    if isinstance(d, dict) and isinstance(d.get("elements"), list) and d["elements"]:
        obbs, drawn = block_obbs(d["elements"])
        return find(obbs, rendered=lambda i, k: k in drawn[i], skip_degenerate=False)
    if isinstance(d, dict) and "minecraft:geometry" in d:
        return find(geo_obbs(d), skip_degenerate=False)
    return None


# ---------------- 修复 ----------------

def _r(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def _face_area(h, k):
    return 4.0 * h[(k + 1) % 3] * h[(k + 2) % 3]


JAVA_MIN, JAVA_MAX = -16.0, 32.0  # 原版方块模型元素坐标上下限（越界整个模型加载失败）


def _move_java(e, k, positive, step, sign=None):
    """把元素朝 positive 那一面往外（sign = −1 时往里）挪 step；返回实际方向（+1 外 / −1 里）。"""
    lo, hi = list(e["from"]), list(e["to"])
    flip = lo[k] > hi[k]  # from > to 的元素（少见）按实际正负侧改
    lo_i, hi_i = (lo, hi) if not flip else (hi, lo)
    plane = abs(hi[k] - lo[k]) < 1e-9
    out = (step if positive else -step) * (sign or 1)
    edge = hi_i[k] if positive else lo_i[k]
    if JAVA_MIN <= edge <= JAVA_MAX and not (JAVA_MIN <= edge + out <= JAVA_MAX):
        # 往外会越过 −16..32：改成往里（贴片 / 薄片整体往里平移、厚块那一面往里缩），让大面压在上面
        out = -out
        if not plane and abs(hi[k] - lo[k]) <= 2 * step + 1e-6:
            plane = True
    if not plane and out * (1 if positive else -1) < 0 and abs(hi[k] - lo[k]) <= 2 * step + 1e-6:
        plane = True  # 往里缩会缩没：整体平移
    if plane:   # 零厚度贴片（或贴着边界的薄片）：整体平移
        lo[k] = _r(lo[k] + out)
        hi[k] = _r(hi[k] + out)
    elif positive:
        hi_i[k] = _r(hi_i[k] + out)
    else:
        lo_i[k] = _r(lo_i[k] + out)
    e["from"], e["to"] = lo, hi  # 只改动过的那个坐标取整，其余原样（生成器重算时逐值相等）
    return 1 if out * (1 if positive else -1) > 0 else -1


def _move_geo(cu, k, positive, step):
    o, s = list(cu.get("origin", [0, 0, 0])), list(cu.get("size", [0, 0, 0]))
    if abs(s[k]) < 1e-9:
        o[k] = _r(o[k] + (step if positive else -step))
    elif positive:
        s[k] = _r(s[k] + step)
    else:
        o[k] = _r(o[k] - step)
        s[k] = _r(s[k] + step)
    cu["origin"], cu["size"] = o, s


def fix_data(d, step=STEP):
    """原地修复；返回 (挪动次数, 剩余冲突数)。同一个面第一次往哪挪（往外，贴边界时往里）以后一直往那边挪，
    几个面挤在一个平面上时一层层错开，不会来回弹。"""
    is_geo = "minecraft:geometry" in d
    cubes = [c for _, _, c in geo_cubes(d)] if is_geo else d["elements"]
    moves = 0
    sticky = {}
    for _ in range(MAX_PASSES):
        res = scan_data(d)
        if not res:
            return moves, 0
        obbs = geo_obbs(d) if is_geo else block_obbs(d["elements"])[0]
        half = {o[0]: o[3] for o in obbs}
        done = set()
        for area, i, fi, j, fj, ctr in res:
            # 面积小的那个面往外挪（小件压在大面上）；同面积挑序号大的（后画的件，一般是细节）
            ai, aj = _face_area(half[i], fi // 2), _face_area(half[j], fj // 2)
            who, f = (i, fi) if (ai < aj or (ai == aj and i > j)) else (j, fj)
            if (who, f // 2) in done:  # 每轮每个块每个轴只挪一次（贴片两面都冲突时别一正一反抵消）
                continue
            done.add((who, f // 2))
            if is_geo:
                _move_geo(cubes[who], f // 2, f % 2 == 0, step)
            else:
                sticky[(who, f)] = _move_java(cubes[who], f // 2, f % 2 == 0, step, sticky.get((who, f)))
            moves += 1
    res = scan_data(d)
    return moves, len(res or [])


_NUM = re.compile(r"-?\d+(?:\.\d+)?(?:[eE][-+]?\d+)?")


def _fmt(v):
    v = _r(v)
    return str(v)


def dump_like(path, d, original):
    """写回：只替换原文里改过的 from/to（方块模型）或 origin/size（geo）数组里的数字，别的字节一个不动
    （各模型格式五花八门：两空格缩进、制表符、单行压缩的 cube）。对不上号时退回按原缩进整份重写。"""
    is_geo = "minecraft:geometry" in d
    keys = ("origin", "size") if is_geo else ("from", "to")
    seq = []
    if is_geo:
        for _, _, cu in geo_cubes(d):
            seq += [cu.get("origin"), cu.get("size")]
    else:
        for e in d["elements"]:
            seq += [e["from"], e["to"]]
    pat = re.compile(r'"(%s)"\s*:\s*\[[^\[\]]*\]' % "|".join(keys))
    hits = [m for m in pat.finditer(original)]
    # geo 里只有 cube 有 origin/size（骨骼用 pivot）；方块模型里 rotation.origin 不在匹配里（键是 from/to）
    if len(hits) == len(seq):
        out, last = [], 0
        for m, new in zip(hits, seq):
            frag = m.group(0)
            nums = list(_NUM.finditer(frag[frag.index("["):]))
            if len(nums) != len(new):
                break
            base = frag.index("[")
            olds = [float(x.group(0)) for x in nums]
            if all(abs(a - b) < 1e-9 for a, b in zip(olds, new)):
                continue
            pieces, pos = [], 0
            for x, v in zip(nums, new):
                a, b = base + x.start(), base + x.end()
                pieces.append(frag[pos:a])
                old_v = float(x.group(0))
                pieces.append(x.group(0) if abs(old_v - v) < 1e-9 else _fmt(v))
                pos = b
            pieces.append(frag[pos:])
            out.append(original[last:m.start()])
            out.append("".join(pieces))
            last = m.end()
        else:
            out.append(original[last:])
            text = "".join(out)
            if json.loads(text) == json.loads(json.dumps(d)):
                path.write_text(text, encoding="utf-8")
                return True
    ascii_only = all(ord(ch) < 128 for ch in original)
    m = re.match(r"\{\r?\n([ \t]+)", original)
    indent = m.group(1) if m else None
    text = json.dumps(d, indent=indent, ensure_ascii=ascii_only) if indent else json.dumps(d, ensure_ascii=ascii_only, separators=(",", ":"))
    if original.endswith("\n"):
        text += "\n"
    path.write_text(text, encoding="utf-8")
    return False


DEFAULT_ROOTS = ("src/main/resources/assets/radaraddon/models", "src/main/resources/assets/radaraddon/geo")


def run(paths, do_fix=False, verbose=False):
    root = Path(__file__).resolve().parents[2]
    files = []
    for p in paths or DEFAULT_ROOTS:
        p = Path(p)
        p = p if p.is_absolute() else root / p
        files += [p] if p.is_file() else sorted(p.rglob("*.json"))
    bad, fixed, left = [], 0, 0
    for f in files:
        try:
            text = f.read_text(encoding="utf-8")
            d = json.loads(text)
        except (ValueError, UnicodeDecodeError):
            continue
        res = scan_data(d)
        if not res:
            continue
        rel = f.relative_to(root) if f.is_relative_to(root) else f
        if do_fix:
            moves, rest = fix_data(d)
            dump_like(f, d, text)
            fixed += 1
            left += rest
            if verbose or rest:
                print(f"fixed {rel}: {len(res)} → {rest} ({moves} moves)")
        else:
            bad.append((rel, res))
            if verbose:
                for area, i, fi, j, fj, ctr in res[:6]:
                    print(f"ZFIGHT {rel}: #{i} {FACE_NAME[fi]} × #{j} {FACE_NAME[fj]} {area:.2f} px² @ {ctr}")
    if do_fix:
        print(f"fixed {fixed} files; {left} conflicts left")
        return left
    total = sum(len(r) for _, r in bad)
    print("OK" if not bad else f"FAILED {len(bad)} files, {total} coplanar overlaps")
    return len(bad)


if __name__ == "__main__":
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    sys.exit(1 if run(args, "--fix" in sys.argv, "--verbose" in sys.argv) else 0)
