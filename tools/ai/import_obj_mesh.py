"""Convert an art-branch OBJ (free mesh, Blender Y-up export) into the runtime mesh JSON drawn by SamModels/SamNode.

Art convention (art/kh35u, art/kh32, art/vikhr mount contracts): OBJ X = missile axis with the nose at -X,
OBJ Y = up, OBJ Z = -Blender Y. Runtime frame F (the frame FleetMissileRenderer hands to FleetModels.missile):
nose -Y, dorsal +Z, so F = (oz, ox - cx, oy). Launchers keep cx = 0 and are placed by
translate(.5,-.5,.5) * YP(180) * XP(-90), which maps F back to the contract's (0.5-oz, oy-0.5, 0.5+ox).

Faces are fan-triangulated; each triangle is written as a quad with the last vertex repeated (SamNode draws quads).
UV v is flipped (OBJ origin bottom-left). Normals are the face normals in F.

Usage:
  python tools/ai/import_obj_mesh.py missile <obj> <out_id> [--center]
  python tools/ai/import_obj_mesh.py apu6 <obj> <out_id>
The texture is copied separately (textures/sam/<out_id>.png).
"""
from pathlib import Path
import json
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/radaraddon/sam_models"
# APU-6 slot parts (art/vikhr): every missile piece carries its 1-based tube number first.
SLOT = re.compile(r"^(Body|Nose|Head_tip|Aft_collar|Rear_face|Rear_dark_detail|TAIL_BLADE|CANARD_BLADE|Seam)_(\d)")
COVER = re.compile(r"^Cover_(front|rear)_(\d)$")
DROP_MATERIALS = {"Original_mod_rack"}  # drawn by the real rack block, not duplicated in the mesh


def parse(path):
    vs, vts, objs = [], [], []
    cur = None
    mtl = None
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        t = line.split()
        if not t:
            continue
        if t[0] == "v":
            vs.append(tuple(float(x) for x in t[1:4]))
        elif t[0] == "vt":
            vts.append((float(t[1]), float(t[2])))
        elif t[0] == "o":
            cur = {"name": t[1], "faces": []}
            objs.append(cur)
        elif t[0] == "usemtl":
            mtl = t[1]
        elif t[0] == "f":
            if cur is None:
                cur = {"name": "mesh", "faces": []}
                objs.append(cur)
            idx = []
            for c in t[1:]:
                parts = c.split("/")
                vi = int(parts[0])
                ti = int(parts[1]) if len(parts) > 1 and parts[1] else 0
                idx.append((vi - 1 if vi > 0 else len(vs) + vi, (ti - 1 if ti > 0 else len(vts) + ti) if ti else None))
            cur["faces"].append((mtl, idx))
    return vs, vts, objs


def to_f(v, cx):
    ox, oy, oz = v
    return (oz, ox - cx, oy)


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(a):
    l = (a[0] ** 2 + a[1] ** 2 + a[2] ** 2) ** .5
    return (0.0, 0.0, 1.0) if l < 1e-12 else (a[0] / l, a[1] / l, a[2] / l)


def quads(faces, vs, vts, cx):
    out = []
    for mtl, idx in faces:
        if mtl in DROP_MATERIALS or len(idx) < 3:
            continue
        pts = [to_f(vs[i], cx) for i, _ in idx]
        uvs = [(vts[t][0], 1 - vts[t][1]) if t is not None else (0.0, 0.0) for _, t in idx]
        tris = [(0, k, k + 1) for k in range(1, len(idx) - 1)]
        if len(idx) == 4:
            tris = [(0, 1, 2, 3)]
        for tri in tris:
            n = norm(cross(sub(pts[tri[1]], pts[tri[0]]), sub(pts[tri[2]], pts[tri[0]])))
            corners = list(tri) + ([tri[-1]] if len(tri) == 3 else [])
            q = []
            for c in corners:
                p, uv = pts[c], uvs[c]
                q += [round(p[0], 5), round(p[1], 5), round(p[2], 5), round(uv[0], 6), round(uv[1], 6),
                      round(n[0], 4), round(n[1], 4), round(n[2], 4)]
            out.append(q)
    return out


def node(name, cell, q, children=()):
    empty = {"p": [], "r": [], "s": []}
    return {"name": name, "cell": cell, "p": [0, 0, 0], "r": [0, 0, 0], "q": q, "children": list(children),
            "ready": empty, "launch": empty}


def missile(obj, out_id, center):
    vs, vts, objs = parse(obj)
    xs = [v[0] for v in vs]
    cx = (min(xs) + max(xs)) / 2 if center else 0.0
    q = []
    for o in objs:
        q += quads(o["faces"], vs, vts, cx)
    data = {"nodes": [node("body", -1, q)], "source": f"{obj} cx={cx}"}
    return data, len(q)


def apu6(obj, out_id):
    vs, vts, objs = parse(obj)
    static, slots, covers = [], {}, {}
    for o in objs:
        q = quads(o["faces"], vs, vts, 0.0)
        if not q:
            continue
        m, c = SLOT.match(o["name"]), COVER.match(o["name"])
        if m:
            slots.setdefault(int(m.group(2)), []).extend(q)
        elif c:
            covers.setdefault((c.group(1), int(c.group(2))), []).extend(q)
        else:
            static.extend(q)
    nodes = [node("housing", -1, static)]
    for s in sorted(slots):
        nodes.append(node(f"missile_{s}", s - 1, slots[s]))
    for (side, s) in sorted(covers):
        nodes.append(node(f"cover_{side}_{s}", s - 1, covers[(side, s)]))
    count = len(static) + sum(map(len, slots.values())) + sum(map(len, covers.values()))
    return {"nodes": nodes, "source": f"{obj}"}, count


def main(argv):
    mode, obj, out_id = argv[1], argv[2], argv[3]
    if mode == "missile":
        data, n = missile(obj, out_id, "--center" in argv)
    elif mode == "apu6":
        data, n = apu6(obj, out_id)
    else:
        raise SystemExit("mode: missile | apu6")
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f"{out_id}.json").write_text(json.dumps(data, separators=(",", ":")), encoding="utf-8")
    print(f"{out_id}: {n} quads, {len(data['nodes'])} nodes")


if __name__ == "__main__":
    main(sys.argv)
