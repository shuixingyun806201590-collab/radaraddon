"""Convert an art-branch Blockbench vehicle (generic model, per-face UV) into a runtime vehicle mesh.

Same output as import_gltf_vehicle.py: assets/radaraddon/vehicle_models/<id>.json = {"nodes":[{name, p, t, children}]},
t = packed triangles (13 bytes per vertex, see VehicleNode). Used for the BM-30 Smerch (user 10-26, GPT art on
art/smerch-models-20261026, docs/ai/assets/smerch).

- Blockbench units are 1/16 block; the art's front is -Z, left +X (its README); the runtime's front is +Z, so the model
  is turned 180 degrees about Y (x -> -x, z -> -z).
- Transforms follow the art's own rig (docs/ai/assets/smerch/source/rig_support.py): rotation matrix Rz.Ry.Rx in
  degrees about the group/cube origin; animation keys stored with x negated for position and rotation and y negated
  for rotation (Blockbench 4 convention); scale about the group origin.
- --pose anim@time[,anim@time...] bakes animation frames into the rest pose (the Smerch stands deployed: pack raised,
  rams extended, transport covers gone). Cubes scaled to (near) zero are dropped.
- --pivot group=node keeps a group (and everything under it) as its own runtime node named node, pivot at the group
  origin, so VehiclePose can turn it (the Smerch turntable becomes "turret").
- Faces use the art's corner order (render_support.FACES) and uv [u0,v0,u1,v1] in atlas pixels / resolution.

Usage: python tools/ai/import_bbmodel_vehicle.py <model.bbmodel> <out_id> [--pose deploy@3,remove_transport_covers@1] [--pivot turntable=turret]
Texture: copy the model's atlas PNG to textures/vehicle/<out_id>.png (wrecks: <id>_wreck.png).
"""
from pathlib import Path
import json
import sys

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from import_gltf_vehicle import pack, OUT  # noqa: E402

FACES = {"north": [1, 0, 3, 2], "south": [4, 5, 6, 7], "east": [5, 1, 2, 6], "west": [0, 4, 7, 3], "up": [3, 7, 6, 2], "down": [0, 1, 5, 4]}
FLIP = np.diag([-1.0, 1.0, -1.0])  # art front -Z -> runtime front +Z
TINY = 1e-3


def rot(angles):
    x, y, z = np.radians(angles)
    cx, sx, cy, sy, cz, sz = np.cos(x), np.sin(x), np.cos(y), np.sin(y), np.cos(z), np.sin(z)
    return (np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
            @ np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]]))


def sample(anims, ident, channel):
    """The posed value of one channel: the first given animation that keys it, linear between keys."""
    for anim, t in anims:
        keys = sorted([k for k in anim.get("animators", {}).get(ident, {}).get("keyframes", []) if k["channel"] == channel], key=lambda k: k["time"])
        if not keys:
            continue

        def val(k):
            v = np.array([float(k["data_points"][0][a]) for a in "xyz"])
            if channel in ("position", "rotation"):
                v[0] *= -1
            if channel == "rotation":
                v[1] *= -1
            return v
        if t <= keys[0]["time"]:
            return val(keys[0])
        for a, b in zip(keys, keys[1:]):
            if t <= b["time"]:
                return val(a) + (val(b) - val(a)) * (t - a["time"]) / (b["time"] - a["time"])
        return val(keys[-1])
    return np.array([1.0, 1.0, 1.0] if channel == "scale" else [0.0, 0.0, 0.0])


def convert(path, pose, pivots):
    d = json.loads(Path(path).read_text(encoding="utf-8"))
    res = np.array([d["resolution"]["width"], d["resolution"]["height"]], float)
    by_name = {a["name"]: a for a in d.get("animations", [])}
    anims = [(by_name[n], t) for n, t in pose]
    elems = {e["uuid"]: e for e in d["elements"]}

    def to_runtime(pts):
        return (pts / 16.0) @ FLIP.T

    def cube_tris(e, m):
        x, y, z = e["from"]
        X, Y, Z = e["to"]
        pts = np.array([[x, y, z], [X, y, z], [X, Y, z], [x, Y, z], [x, y, Z], [X, y, Z], [X, Y, Z], [x, Y, Z]], float)
        o = np.array(e.get("origin", [0, 0, 0]), float)
        pts = (pts - o) @ rot(e.get("rotation", [0, 0, 0])).T + o
        pts = pts @ m[:3, :3].T + m[:3, 3]
        if np.ptp(pts, axis=0).max() < TINY * 16:
            return []
        w = to_runtime(pts)
        out = []
        for face, ids in FACES.items():
            f = e["faces"].get(face)
            if not f or f.get("texture") is None or "uv" not in f:
                continue
            u0, v0, u1, v1 = f["uv"]
            uv = np.array([[u0, v1], [u1, v1], [u1, v0], [u0, v0]]) / res
            c = w[ids]
            n = np.cross(c[1] - c[0], c[2] - c[0])
            ln = np.linalg.norm(n)
            if ln < 1e-12:
                continue  # a face collapsed by a zero scale
            n = n / ln
            for tri in ((0, 1, 2), (0, 2, 3)):
                out.append([(*c[k], *uv[k], *n) for k in tri])
        return out

    def walk(children, parent, node):
        for c in children:
            if not isinstance(c, dict):
                node["q"] += cube_tris(elems[c], parent)
                continue
            p = np.array(c.get("origin", [0, 0, 0]), float)
            r = rot(np.array(c.get("rotation", [0, 0, 0])) + sample(anims, c["uuid"], "rotation")) @ np.diag(sample(anims, c["uuid"], "scale"))
            m = np.eye(4)
            m[:3, :3] = r
            m[:3, 3] = p - r @ p + sample(anims, c["uuid"], "position")
            world = parent @ m
            if c["name"] in pivots:
                piv = to_runtime((world[:3, :3] @ p + world[:3, 3])[None, :])[0]
                sub = {"name": pivots[c["name"]], "p": [round(float(v), 5) for v in piv], "q": [], "children": []}
                walk(c["children"], world, sub)
                node["children"].append(sub)
            else:
                walk(c["children"], world, node)

    root = {"name": "body", "p": [0, 0, 0], "q": [], "children": []}
    walk(d["outliner"], np.eye(4), root)

    def finish(n):
        n["n"] = len(n["q"])
        n["t"] = pack(n.pop("q"))
        for c in n["children"]:
            finish(c)
        return n
    return {"nodes": [finish(root)]}


def stats(nodes):
    count = 0
    for n in nodes:
        count += n["n"] + stats(n["children"])
    return count


def main(argv):
    pose, pivots, args = [], {}, []
    it = iter(argv[1:])
    for a in it:
        if a == "--pose":
            pose = [(s.split("@")[0], float(s.split("@")[1])) for s in next(it).split(",")]
        elif a == "--pivot":
            pivots.update(dict(s.split("=") for s in next(it).split(",")))
        else:
            args.append(a)
    data = convert(args[0], pose, pivots)
    data["source"] = args[0].replace("\\", "/").split("/assets/")[-1]
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f"{args[1]}.json").write_text(json.dumps(data, separators=(",", ":")), encoding="utf-8")
    print(f"{args[1]}: {stats(data['nodes'])} triangles")


if __name__ == "__main__":
    main(sys.argv)
