#!/usr/bin/env python3
"""Light lance OBJ z-fighting fix (user 11-06: "光矛的部分方块材质有闪烁问题").

The art OBJ boxes touch flush: e.g. the receiver's radiator fins share their top/bottom faces with the radiator
upper/lower plates, the muzzle plates share faces with the front tubes. Two faces in the same plane, facing the same way
and overlapping, flicker (z-fighting). For every such pair the smaller box's face is pushed outward by EPS (0.004 block
= 0.064 px, invisible), computed once on each module's *_full.obj (every object) and applied by object name to the
full, static (*_module.obj) and moving-part (parts/*.obj) files so they stay consistent.

Idempotent: after one run no pair is left, so a second run changes nothing. Standard library only.
Usage: python tools/ai/lance_obj_zfix.py [--check]   (--check: exit 1 if any z-fighting pair is left)
"""
import collections
import itertools
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
DIR = ROOT / "src/main/resources/assets/radaraddon/models/block/light_lance"
EPS = 0.004
MODULES = {"receiver": ["receiver_lever", "receiver_fan"], "muzzle": ["muzzle_focus_seats", "muzzle_focus_lens", "muzzle_charge"],
           "radiator": [], "guide": []}


def parse(text):
    """objects: name -> list of vertex indices (0-based, global) ; faces: list of (name, [vertex indices])."""
    verts, objects, faces, cur = [], collections.OrderedDict(), [], None
    for line in text.splitlines():
        p = line.split()
        if not p:
            continue
        if p[0] == "o":
            cur = p[1]
            objects.setdefault(cur, [])
        elif p[0] == "v":
            verts.append([float(x) for x in p[1:4]])
            objects[cur].append(len(verts) - 1)
        elif p[0] == "f":
            faces.append((cur, [int(c.split("/")[0]) - 1 for c in p[1:]]))
    return verts, objects, faces


def plane(pts):
    a, b, c = pts[0], pts[1], pts[2]
    u = [b[i] - a[i] for i in range(3)]
    w = [c[i] - a[i] for i in range(3)]
    n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]
    for ax in range(3):
        if max(abs(q[ax] - a[ax]) for q in pts) < 1e-6 and abs(n[ax]) > 1e-12:
            return ax, round(a[ax], 5), 1 if n[ax] > 0 else -1
    return None


def poly2d(pts, ax):
    o = [k for k in range(3) if k != ax]
    P = [(q[o[0]], q[o[1]]) for q in pts]
    return P if area(P) >= 0 else P[::-1]


def area(P):
    return sum(P[i][0] * P[(i + 1) % len(P)][1] - P[(i + 1) % len(P)][0] * P[i][1] for i in range(len(P))) / 2


def clip(subj, clipp):
    out = subj
    for i in range(len(clipp)):
        a, b = clipp[i], clipp[(i + 1) % len(clipp)]
        inp, out = out, []
        if not inp:
            break
        side = lambda p: (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])
        for j in range(len(inp)):
            p, q = inp[j], inp[(j + 1) % len(inp)]
            sp, sq = side(p), side(q)
            if sp >= 0:
                out.append(p)
            if (sp >= 0) != (sq >= 0):
                t = sp / (sp - sq)
                out.append((p[0] + t * (q[0] - p[0]), p[1] + t * (q[1] - p[1])))
    return out


def conflicts(verts, faces):
    """Pairs of faces of different objects in the same plane, same facing, overlapping area > 1e-5."""
    groups = collections.defaultdict(list)
    for name, idx in faces:
        pts = [verts[i] for i in idx]
        pl = plane(pts)
        if pl:
            groups[pl].append((name, poly2d(pts, pl[0])))
    out = []
    for pl, lst in groups.items():
        for (n1, p1), (n2, p2) in itertools.combinations(lst, 2):
            if n1 == n2:
                continue
            c = clip(p1, p2)
            if len(c) >= 3 and abs(area(c)) > 1e-5:
                out.append((pl, n1, n2))
    return out


def volume(verts, idx):
    lo = [min(verts[i][k] for i in idx) for k in range(3)]
    hi = [max(verts[i][k] for i in idx) for k in range(3)]
    return (hi[0] - lo[0]) * (hi[1] - lo[1]) * (hi[2] - lo[2])


def nudges_for(text):
    """(object, axis, coord, sign) moves that clear every pair; computed on a full OBJ."""
    verts, objects, faces = parse(text)
    moves = []
    for _ in range(12):
        found = conflicts(verts, faces)
        if not found:
            return moves, 0
        done = set()
        for (ax, coord, sign), n1, n2 in found:
            v1, v2 = volume(verts, objects[n1]), volume(verts, objects[n2])
            small = n1 if (v1, n1) < (v2, n2) else n2
            key = (small, ax, coord, sign)
            if key in done:
                continue
            done.add(key)
            # a free spot: crossed parts of one size (fan blades) would land on each other at +EPS, so try +2EPS, +3EPS ...
            taken = {round(verts[i][ax], 5) for nm, idx in faces for i in idx}
            k = 1
            while round(coord + sign * k * EPS, 5) in taken and k < 8:
                k += 1
            moves.append((small, ax, coord, sign * k * EPS))
            for i in objects[small]:
                if abs(verts[i][ax] - coord) < 1e-6:
                    verts[i][ax] += sign * k * EPS
    return moves, len(conflicts(verts, faces))


def apply(text, moves):
    lines, cur, changed = text.splitlines(keepends=True), None, 0
    by_obj = collections.defaultdict(list)
    for name, ax, coord, delta in moves:
        by_obj[name].append((ax, coord, delta))
    for i, line in enumerate(lines):
        p = line.split()
        if not p:
            continue
        if p[0] == "o":
            cur = p[1]
        elif p[0] == "v" and cur in by_obj:
            v = [float(x) for x in p[1:4]]
            orig = list(v)
            for ax, coord, delta in by_obj[cur]:     # moves are in order; later ones see earlier coords like nudges_for did
                if abs(v[ax] - coord) < 1e-6:
                    v[ax] += delta
            if v != orig:
                end = "\r\n" if line.endswith("\r\n") else "\n"
                lines[i] = "v " + " ".join(f"{x:.6f}" for x in v) + (" " + " ".join(p[4:]) if len(p) > 4 else "") + end
                changed += 1
    return "".join(lines), changed


def main():
    check_only = "--check" in sys.argv
    left_total = 0
    for mod, parts in MODULES.items():
        full_path = DIR / f"{mod}_full.obj"
        moves, left = nudges_for(full_path.read_text(encoding="utf-8"))
        left_total += left
        files = [full_path, DIR / f"{mod}_module.obj"] + [DIR / "parts" / f"{p}.obj" for p in parts]
        if check_only:
            print(f"{mod}: {len(moves)} faces would move, {left} pairs left after")
            left_total += len(moves)
            continue
        for f in files:
            new, n = apply(f.read_text(encoding="utf-8"), moves)
            if n:
                f.write_text(new, encoding="utf-8", newline="")
            print(f"{f.relative_to(ROOT)}: {n} vertices nudged")
        print(f"{mod}: {len(moves)} faces moved outward by {EPS}..{max([abs(m[3]) for m in moves] or [0]):.3f}; pairs left {left}")
    return 1 if left_total else 0


if __name__ == "__main__":
    sys.exit(main())
